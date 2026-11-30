package QWQ.QingYi.annihilationblade.render.client.core;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisBladeRenderQueue;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.joml.Matrix4f;

/**
 * 客户端特效调度中心：持有活跃实例、驱动 tick、挂接渲染阶段事件、换算镜头震动。
 * <p>
 * 渲染时序（均为 Forge 原生事件，不需要额外 Mixin）：
 * <ul>
 *   <li>AFTER_SKY：记录本帧视图/投影矩阵。</li>
 *   <li>AFTER_WEATHER：复制场景深度（早于 Fabulous 透明度后处理改写主深度）。</li>
 *   <li>AFTER_LEVEL：在 LevelRenderer.renderLevel 返回之后执行完整管线（光影包此时已完成合成）。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class FxManager {
   private static final int MAX_ACTIVE = 64;
   private static final List<FxInstance> ACTIVE = new ArrayList<>();
   /** tick 遍历期间衍生的新特效暂存队列，避免遍历 ACTIVE 时直接 add 触发 ConcurrentModificationException。 */
   private static final List<FxInstance> PENDING_ADD = new ArrayList<>();
   private static final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<FxInstance> SUSTAINED = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
   private static boolean ticking;
   private static ClientLevel lastLevel;
   private static final FxScreenState SCREEN = new FxScreenState();
   private static final Matrix4f VIEW = new Matrix4f();
   private static final Matrix4f PROJECTION = new Matrix4f();
   private static Vec3 lastCameraPos = Vec3.ZERO;
   private static boolean matricesCaptured;
   private static boolean inLevelRender;
   private static float shake;
   private static float fovKick;

   private FxManager() {
   }

   /** 当前是否正处于 3D 世界主场景渲染阶段（AFTER_SKY ~ AFTER_LEVEL 之间；供 0 Mixin 精准区分第一人称手部与 3D 实体）。 */
   public static boolean isInLevelRender() {
      return inLevelRender;
   }

   /** 返回本帧最近捕获的世界视图矩阵（只读引用，调用方切勿原地修改）。 */
   public static Matrix4f capturedView() {
      return VIEW;
   }

   /** 返回本帧最近捕获的世界投影矩阵（只读引用，调用方切勿原地修改）。 */
   public static Matrix4f capturedProjection() {
      return PROJECTION;
   }

   /** 返回本帧最近捕获的相机世界坐标。 */
   public static Vec3 capturedCameraPos() {
      return lastCameraPos;
   }

   public static void add(FxInstance instance) {
      if (instance == null) {
         return;
      }
      if (ticking) {
         PENDING_ADD.add(instance);
         return;
      }
      addNow(instance);
   }

   private static void addNow(FxInstance instance) {
      ClientLevel level = Minecraft.getInstance().level;
      if (level != lastLevel) {
         // 新世界的第一个特效包可能早于本 tick 的世界切换检测到达，先清理旧世界再加入
         lastLevel = level;
         clear();
      }
      while (ACTIVE.size() >= MAX_ACTIVE) {
         // 优先淘汰最旧的一次性特效；持续特效（领域/结界）承载服务端时间轴与终幕，尽量保留
         int victim = 0;
         for (int i = 0; i < ACTIVE.size(); i++) {
            if (ACTIVE.get(i).handle() < 0) {
               victim = i;
               break;
            }
         }
         remove(ACTIVE.remove(victim));
      }
      ACTIVE.add(instance);
      if (instance.handle() >= 0) {
         FxInstance previous = SUSTAINED.put(instance.handle(), instance);
         if (previous != null && previous != instance) {
            ACTIVE.remove(previous);
            previous.onRemoved();
         }
      }
   }

   /** 持续特效：按句柄查找（UPDATE / STOP 使用）。 */
   public static FxInstance sustained(int handle) {
      return SUSTAINED.get(handle);
   }

   private static void remove(FxInstance instance) {
      if (instance.handle() >= 0) {
         SUSTAINED.remove(instance.handle(), instance);
      }
      instance.onRemoved();
   }

   public static void clear() {
      for (FxInstance instance : ACTIVE) {
         instance.onRemoved();
      }
      ACTIVE.clear();
      PENDING_ADD.clear();
      SUSTAINED.clear();
      shake = 0.0F;
      fovKick = 0.0F;
   }

   private static boolean hasVisible(Vec3 cameraPos) {
      for (FxInstance instance : ACTIVE) {
         if (instance.focus().distanceTo(cameraPos) <= instance.cullDistance()) {
            return true;
         }
      }
      return false;
   }

   @SubscribeEvent
   public static void onClientTick(TickEvent.ClientTickEvent event) {
      if (event.phase != TickEvent.Phase.END) {
         return;
      }
      Minecraft minecraft = Minecraft.getInstance();
      ClientLevel level = minecraft.level;
      StellarisManager.onClientTick(level, minecraft.isPaused());
      if (level != lastLevel) {
         // 换维度/重进世界：旧世界的特效全部作废
         lastLevel = level;
         if (!ACTIVE.isEmpty()) {
            clear();
         }
      }
      if (level == null || minecraft.isPaused() || ACTIVE.isEmpty()) {
         return;
      }
      boolean rendererActive = FxPipeline.INSTANCE.active();
      ticking = true;
      try {
         Iterator<FxInstance> iterator = ACTIVE.iterator();
         while (iterator.hasNext()) {
            FxInstance instance = iterator.next();
            try {
               instance.advance(level, rendererActive);
            } catch (RuntimeException exception) {
               Annihilationblade.LOGGER.error("[AnnihilationBlade FX] Effect tick failed, removing {}", instance.getClass().getSimpleName(), exception);
               iterator.remove();
               remove(instance);
               continue;
            }
            if (instance.finished()) {
               iterator.remove();
               remove(instance);
            }
         }
      } finally {
         ticking = false;
         if (!PENDING_ADD.isEmpty()) {
            List<FxInstance> spawned = new ArrayList<>(PENDING_ADD);
            PENDING_ADD.clear();
            for (FxInstance child : spawned) {
               addNow(child);
            }
         }
      }
   }

   @SubscribeEvent
   public static void onRenderStage(RenderLevelStageEvent event) {
      RenderLevelStageEvent.Stage stage = event.getStage();
      if (stage == RenderLevelStageEvent.Stage.AFTER_SKY || stage == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
         if (stage == RenderLevelStageEvent.Stage.AFTER_SKY || !matricesCaptured) {
            if (FxCompat.shadowPass()) {
               return;
            }
            VIEW.set(event.getPoseStack().last().pose());
            PROJECTION.set(event.getProjectionMatrix());
            lastCameraPos = event.getCamera().getPosition();
            matricesCaptured = true;
            inLevelRender = true;
            StellarisBladeRenderQueue.beginWorldFrame();
            FxPipeline.INSTANCE.beginFrame();
         }
      } else if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
         // 在原版半透明水体/冰块/彩色玻璃写入深度之前抢先抓取纯净不透明世界深度，
         // 避免隔水或隔玻璃观察地表遥测、重力漏斗、黑洞与焦痕时被水面一刀截断；
         // 光影包启用时此刻仍在光影内部 G-Buffer 中，需跳至 AFTER_LEVEL 再抓取已回写的主深度。
         Vec3 camPos = event.getCamera().getPosition();
         boolean needFxDepth = !ACTIVE.isEmpty() && FxPipeline.INSTANCE.active() && hasVisible(camPos);
         boolean needStellarisDepth = StellarisManager.hasWorkToRender(camPos);
         if ((needFxDepth || needStellarisDepth) && matricesCaptured && !FxCompat.shadowPass() && !FxCompat.shaderPackActive()) {
            FxPipeline.INSTANCE.captureDepth(needStellarisDepth);
            if (needStellarisDepth) {
               Minecraft mc = Minecraft.getInstance();
               if (mc.level != null) {
                  float time = ((mc.level.getGameTime() % 72000L) + event.getPartialTick()) / 20.0F;
                  FxFrame earlyFrame = new FxFrame(
                     mc.level, camPos, event.getPartialTick(), time, VIEW, PROJECTION,
                     event.getCamera().getLeftVector(), event.getCamera().getUpVector(),
                     mc.getMainRenderTarget().width, mc.getMainRenderTarget().height
                  );
                  StellarisManager.renderPreTranslucent(earlyFrame);
               }
            }
         }
      } else if (stage == RenderLevelStageEvent.Stage.AFTER_WEATHER) {
         // 兜底补抓：若第三方模组跳过 AFTER_BLOCK_ENTITIES，则在 AFTER_WEATHER 补抓深度
         if (!FxPipeline.INSTANCE.isDepthCaptured()) {
            Vec3 camPos = event.getCamera().getPosition();
            boolean needFxDepth = !ACTIVE.isEmpty() && FxPipeline.INSTANCE.active() && hasVisible(camPos);
            boolean needStellarisDepth = StellarisManager.hasWorkToRender(camPos);
            if ((needFxDepth || needStellarisDepth) && matricesCaptured && !FxCompat.shadowPass() && !FxCompat.shaderPackActive()) {
               FxPipeline.INSTANCE.captureDepth(needStellarisDepth);
            }
         }
      } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
         try {
            renderFrame(event.getCamera(), event.getPartialTick());
         } finally {
            matricesCaptured = false;
            inLevelRender = false;
            FxPipeline.INSTANCE.endFrame();
         }
      }
   }

   private static void renderFrame(Camera camera, float partialTick) {
      shake = 0.0F;
      fovKick = 0.0F;
      if (!matricesCaptured) {
         return;
      }
      Minecraft minecraft = Minecraft.getInstance();
      ClientLevel level = minecraft.level;
      if (level == null) {
         return;
      }
      boolean runOld = !ACTIVE.isEmpty() && FxPipeline.INSTANCE.active();
      boolean runStellaris = StellarisManager.hasWorkToRender(camera.getPosition());
      if (!runOld && !runStellaris) {
         StellarisManager.markIdleFrame();
         // 零星穹特效时允许在空闲帧分摊 1×1 着色器预热
         QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline.INSTANCE.tickWarmupIfIdle();
         return;
      }

      Vec3 cameraPos = camera.getPosition();
      float time = ((level.getGameTime() % 72000L) + partialTick) / 20.0F;
      FxFrame frame = new FxFrame(
         level, cameraPos, partialTick, time, VIEW, PROJECTION, camera.getLeftVector(), camera.getUpVector(),
         minecraft.getMainRenderTarget().width, minecraft.getMainRenderTarget().height
      );

      if (runOld) {
         List<FxInstance> visible = new ArrayList<>();
         SCREEN.reset();
         float strongestShake = 0.0F;
         for (FxInstance instance : ACTIVE) {
            if (instance.isRenderFailed()) {
               continue;
            }
            if (instance.focus().distanceTo(cameraPos) <= instance.cullDistance()) {
               visible.add(instance);
               try {
                  instance.screen(frame, SCREEN);
                  strongestShake = Math.max(strongestShake, instance.shake(frame));
               } catch (RuntimeException ex) {
                  instance.markRenderFailed();
                  Annihilationblade.LOGGER.error("[AnnihilationBlade FX] Isolated screen/shake failure in {}; keeping pipeline active.", instance.getClass().getSimpleName(), ex);
               }
            }
         }
         shake = strongestShake;
         fovKick = SCREEN.fovKick;
         if (!visible.isEmpty()) {
            FxPipeline.INSTANCE.render(frame, visible, SCREEN);
         }
      }

      if (runStellaris) {
         StellarisManager.renderFrame(frame);
      } else {
         StellarisManager.markIdleFrame();
      }
   }

   /**
    * 本管理器的镜头震动来源（由 {@link FxCameraShake} 统一乘倍率并截断上限）。
    * 多频正弦抖动，强度按平方衰减更自然。
    */
   static void contributeShake(float partialTick, float[] out) {
      float amount = shake * shake;
      if (amount <= 1.0E-4F) {
         return;
      }
      double t = (System.nanoTime() % 100_000_000_000L) / 1.0E9;
      out[0] += (float)(Math.sin(t * 37.0) * 0.6 + Math.sin(t * 61.0) * 0.4) * 2.4F * amount;
      out[1] += (float)(Math.sin(t * 43.0 + 1.3) * 0.6 + Math.sin(t * 71.0) * 0.4) * 2.0F * amount;
      out[2] += (float)Math.sin(t * 29.0 + 0.7) * 2.6F * amount;
   }

   /** 上一帧特效给出的视野冲击比例（合并旧管线与星穹引擎）。 */
   static float fovKick() {
      float sKick = StellarisManager.fovKick();
      return Math.abs(sKick) > Math.abs(fovKick) ? sKick : fovKick;
   }

   @SubscribeEvent
   public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
      clear();
      FxPipeline.INSTANCE.release();
      StellarisManager.onLoggingOut();
   }
}
