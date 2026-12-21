package QWQ.QingYi.annihilationbladeex.render_engine;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.AudioEngine;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.AudioSilencer;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.DimensionAcousticDirector;
import QWQ.QingYi.annihilationbladeex.render_engine.world.WorldSliceController;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.RibbonParticles;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import QWQ.QingYi.annihilationbladeex.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.target.ShadowProxy;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.SkyRenderBudget;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.CloudSuppression;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineConfigSnapshot;
/**
 * 星穹引擎（Stellaris Engine）客户端调度中心。
 * <p>
 * <ul>
 *   <li>支持持续句柄替换时的平滑取消淡出剥离（{@link EngineEffect#detachHandleForFade(int)}），绝不 1 帧硬切；</li>
 *   <li>新增 {@link #renderPreTranslucent(FxFrame)} 钩子，于 {@code AFTER_BLOCK_ENTITIES} 执行前透明星穹绘制；</li>
 *   <li>新增暂停安全震屏时钟（单人 ESC 暂停时画面稳如泰山不抽搐）；</li>
 *   <li>统一托管万级 GPU 实例化粒子池 {@link GpuParticles} 与 3D 能量丝带池 {@link RibbonParticles}。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class EngineManager {
   private static final int MAX_ACTIVE = 32;
   private static final List<EngineEffect> ACTIVE = new ArrayList<>();
   private static final List<EngineEffect> PENDING_ADD = new ArrayList<>();
   private static final Int2ObjectOpenHashMap<EngineEffect> SUSTAINED = new Int2ObjectOpenHashMap<>();
   private static final OpticsState OPTICS = new OpticsState();
   private static final GpuParticles PARTICLES = new GpuParticles();
   private static final RibbonParticles RIBBONS = new RibbonParticles();

   private static boolean ticking;
   private static ClientLevel lastLevel;
   private static float shake;
   private static float fovKick;
   private static float rollKickDeg;
   private static double shakeClockSec;
   private static long lastShakeNs;
   private static boolean shakeRegistered;
   private static int renderFrameSeq;

   private EngineManager() {
   }

   public static void ensureShakeRegistered() {
      if (!shakeRegistered) {
         shakeRegistered = true;
         EngineCameraShake.addSource(EngineManager::contributeShake);
      }
   }

   public static void add(EngineEffect effect) {
      if (effect == null) {
         return;
      }
      ensureShakeRegistered();
      if (ticking) {
         PENDING_ADD.add(effect);
         return;
      }
      addNow(effect);
   }

   private static void addNow(EngineEffect effect) {
      ClientLevel level = Minecraft.getInstance().level;
      if (level != lastLevel) {
         lastLevel = level;
         clear();
      }
      while (ACTIVE.size() >= MAX_ACTIVE) {
         // 优先淘汰正在取消淡出或最旧的一次性特效，保护持续大招不中断
         int victim = 0;
         for (int i = 0; i < ACTIVE.size(); i++) {
            EngineEffect cand = ACTIVE.get(i);
            if (cand.isCancelling() || cand.handle() < 0) {
               victim = i;
               break;
            }
         }
         remove(ACTIVE.remove(victim));
      }
      ACTIVE.add(effect);
      if (effect.handle() >= 0) {
         EngineEffect previous = SUSTAINED.put(effect.handle(), effect);
         if (previous != null && previous != effect) {
            // 剥离旧句柄进入平滑取消淡出，而非生硬删帧
            previous.detachHandleForFade(10);
         }
      }
   }

   /** 按服务端同步句柄查找持续星穹特效（UPDATE / STOP 使用）。 */
   @Nullable
   public static EngineEffect sustained(int handle) {
      return SUSTAINED.get(handle);
   }

   /** 查找当前活跃列表（含本 tick 待入队队列）中首个未取消的指定类型星穹特效，供池化单例吸收使用。 */
   @Nullable
   public static <T extends EngineEffect> T findActive(Class<T> type) {
      for (EngineEffect effect : ACTIVE) {
         if (type.isInstance(effect) && !effect.isCancelling() && !effect.finished()) {
            return type.cast(effect);
         }
      }
      for (EngineEffect effect : PENDING_ADD) {
         if (type.isInstance(effect) && !effect.isCancelling() && !effect.finished()) {
            return type.cast(effect);
         }
      }
      return null;
   }

   /** 收集当前全部未结束的指定类型活跃星穹特效（供同帧单次合批 SCENE Pass 如多热寂泡复用）。 */
   public static <T extends EngineEffect> void collectActive(Class<T> type, List<T> out) {
      for (EngineEffect effect : ACTIVE) {
         if (type.isInstance(effect) && !effect.finished()) {
            out.add(type.cast(effect));
         }
      }
   }

   /** 返回单调递增的星穹渲染帧序号（用于同帧去重提交合批 Pass）。 */
   public static int renderFrameSeq() {
      return renderFrameSeq;
   }

   private static void remove(EngineEffect effect) {
      if (effect.handle() >= 0) {
         SUSTAINED.remove(effect.handle(), effect);
      }
      effect.onRemoved();
   }

   public static GpuParticles particles() {
      return PARTICLES;
   }

   public static RibbonParticles ribbons() {
      return RIBBONS;
   }

   public static int activeEffectCount() {
      return ACTIVE.size();
   }

   /** 诊断辅助：拼装当前活跃特效摘要（仅诊断模式开启时按需调用，常态零分配）。 */
   public static String summarizeActiveEffects() {
      if (ACTIVE.isEmpty()) {
         return "none";
      }
      StringBuilder sb = new StringBuilder(96);
      int shown = 0;
      for (EngineEffect effect : ACTIVE) {
         if (shown >= 6) {
            sb.append(",+").append(ACTIVE.size() - shown);
            break;
         }
         if (shown > 0) {
            sb.append(',');
         }
         sb.append(effect.getClass().getSimpleName())
            .append('(')
            .append(effect.age)
            .append('/')
            .append(effect.isIndefiniteSustained() ? "inf" : effect.lifetime);
         if (effect.isCancelling()) {
            sb.append('C');
         }
         if (effect.isVisuallyIdle()) {
            sb.append('I');
         }
         sb.append(')');
         shown++;
      }
      return sb.toString();
   }

   private static final Object MODULE_LOCK = new Object();
   private static final List<RenderModule> MODULES = new CopyOnWriteArrayList<>();

   public static void registerModule(RenderModule module) {
      if (module == null) {
         return;
      }
      synchronized (MODULE_LOCK) {
         for (RenderModule existing : MODULES) {
            if (existing.getClass() == module.getClass()) {
               return;
            }
         }
         MODULES.add(module);
         try {
            module.onRegister();
         } catch (RuntimeException | Error throwable) {
            MODULES.remove(module);
            throw throwable;
         }
      }
   }

   public static List<RenderModule> modules() {
      return MODULES;
   }

   public static float activeBladePhase() {
      float phase = 0.0F;
      for (RenderModule module : MODULES) {
         phase = Math.max(phase, module.activeBladePhase());
      }
      return phase;
   }

   public static void clear() {
      for (EngineEffect effect : ACTIVE) {
         effect.onRemoved();
      }
      ACTIVE.clear();
      PENDING_ADD.clear();
      SUSTAINED.clear();
      PARTICLES.clear();
      RIBBONS.resetFrame();
      SkyRenderBudget.reset();
      EnginePipeline.INSTANCE.resetTemporalHistory();
      EnginePipeline.INSTANCE.resetRippleSim();
      EnginePipeline.INSTANCE.resetCloudHistory();
      EngineClock.resetRenderTime();
      CloudSuppression.clear();
      WorldCapture.INSTANCE.destroy();
      AudioSilencer.restoreNow();
      DimensionAcousticDirector.resetState();
      WorldSliceController.clear();
      AudioEngine.stopAllLoops();
      for (RenderModule module : MODULES) {
         module.onResetDiagnostics();
      }
      shake = 0.0F;
      fovKick = 0.0F;
      rollKickDeg = 0.0F;
      CameraShakeImpulse.INSTANCE.clear();
   }

   public static boolean hasWorkToRender(Vec3 cameraPos) {
      if (!EnginePipeline.INSTANCE.active()) {
         return false;
      }
      if (!PARTICLES.isEmpty() || EnginePipeline.INSTANCE.isRippleSimActive()) {
         return true;
      }
      for (RenderModule module : MODULES) {
         if (module.hasWorkToRender(cameraPos)) {
            return true;
         }
      }
      for (EngineEffect effect : ACTIVE) {
         if (!effect.isVisuallyIdle() && effect.focus().distanceTo(cameraPos) <= effect.cullDistance()) {
            return true;
         }
      }
      return false;
   }

   public static void onClientTick(ClientLevel level, boolean paused) {
      ensureShakeRegistered();
      EngineConfigSnapshot.refresh();
      if (level != lastLevel) {
         lastLevel = level;
         clear();
      }
      AudioSilencer.tick();
      DimensionAcousticDirector.tickClient(paused);
      ShadowProxy.INSTANCE.beginFrameSession(-1 - (int)(level != null ? level.getGameTime() : 0L));
      try {
         for (RenderModule module : MODULES) {
            module.onClientTick(level, paused);
         }
      } finally {
         ShadowProxy.INSTANCE.commitFrameSession();
      }
      if (level == null || paused) {
         return;
      }

      CloudSuppression.tick();
      EnginePipeline.INSTANCE.quality().tick();
      WorldCapture.INSTANCE.tickIdle();
      PARTICLES.setQualityLimit(EnginePipeline.INSTANCE.quality().effectiveSpec().maxParticles());
      PARTICLES.tick();

      if (ACTIVE.isEmpty()) {
         return;
      }

      boolean engineActive = EnginePipeline.INSTANCE.active();
      ticking = true;
      try {
         Iterator<EngineEffect> it = ACTIVE.iterator();
         while (it.hasNext()) {
            EngineEffect effect = it.next();
            try {
               effect.advance(level, engineActive, PARTICLES);
            } catch (RuntimeException exception) {
               AnnihilationBladeEX.LOGGER.error("[Stellaris Engine] Effect tick failed, removing {}", effect.getClass().getSimpleName(), exception);
               it.remove();
               remove(effect);
               continue;
            }
            if (effect.finished()) {
               it.remove();
               remove(effect);
            }
         }
      } finally {
         ticking = false;
         if (!PENDING_ADD.isEmpty()) {
            List<EngineEffect> spawned = new ArrayList<>(PENDING_ADD);
            PENDING_ADD.clear();
            for (EngineEffect child : spawned) {
               addNow(child);
            }
         }
      }
   }

   /** 于 {@code AFTER_SKY}（区块层渲染前）汇总全部活跃特效的 真实世界 3D 空间切片状态。 */
   public static void prepareWorldSlice(Vec3 cameraPos, float partialTicks) {
      if (ACTIVE.isEmpty() || !EnginePipeline.INSTANCE.active()) {
         return;
      }
      for (EngineEffect effect : ACTIVE) {
         if (effect.focus().distanceTo(cameraPos) <= effect.cullDistance()) {
            effect.prepareWorldSlice(cameraPos, partialTicks);
         }
      }
   }

   /** 于 {@code AFTER_BLOCK_ENTITIES}（不透明方块/实体刚渲染完毕、水体与透明玻璃之前）执行可选前置绘制钩子。 */
   public static void renderPreTranslucent(FxFrame frame) {
      if (ACTIVE.isEmpty() || !EnginePipeline.INSTANCE.active()) {
         return;
      }
      for (EngineEffect effect : ACTIVE) {
         if (effect.focus().distanceTo(frame.camera) <= effect.cullDistance()) {
            effect.renderPreTranslucent(frame);
         }
      }
   }

   public static void renderFrame(FxFrame frame) {
      shake = 0.0F;
      fovKick = 0.0F;
      rollKickDeg = 0.0F;
      if (!EnginePipeline.INSTANCE.active()) {
         for (RenderModule module : MODULES) {
            module.onEndRenderFrame();
         }
         EnginePipeline.INSTANCE.gpuTimer().recordIdleFrame();
         return;
      }

      if (!hasWorkToRender(frame.camera)) {
         for (RenderModule module : MODULES) {
            module.onEndRenderFrame();
         }
         EnginePipeline.INSTANCE.gpuTimer().recordIdleFrame();
         EnginePipeline.INSTANCE.tickWarmupIfIdle();
         return;
      }

      renderFrameSeq++;
      List<EngineEffect> visible = new ArrayList<>(ACTIVE.size());
      OPTICS.reset();
      float strongestShake = 0.0F;
      for (RenderModule module : MODULES) {
         strongestShake = Math.max(strongestShake, module.onBeginRenderFrame(frame, renderFrameSeq, OPTICS));
      }
      for (EngineEffect effect : ACTIVE) {
         if (effect.focus().distanceTo(frame.camera) <= effect.cullDistance()) {
            visible.add(effect);
            effect.contributeOptics(frame, OPTICS);
            strongestShake = Math.max(strongestShake, effect.shake(frame) * effect.cancelAlpha(frame.partialTick));
         }
      }
      shake = strongestShake;
      fovKick = OPTICS.fovKick;
      rollKickDeg = OPTICS.rollKickDeg;

      ShadowProxy.INSTANCE.beginFrameSession(renderFrameSeq);
      try {
         EnginePipeline.INSTANCE.render(frame, visible, OPTICS, PARTICLES, RIBBONS);
      } finally {
         ShadowProxy.INSTANCE.commitFrameSession();
      }
   }

   private static void contributeShake(float partialTick, float[] out) {
      Minecraft mc = Minecraft.getInstance();
      long now = System.nanoTime();
      if (!mc.isPaused()) {
         if (lastShakeNs != 0L) {
            double dt = Math.max(0.0, Math.min(0.1, (now - lastShakeNs) / 1.0E9));
            shakeClockSec += dt;
         }
      }
      lastShakeNs = now;

      float screenScale = (float)Math.max(0.0, Math.min(1.0, mc.options.screenEffectScale().get()));
      if (mc.isPaused() || screenScale <= 1.0E-4F) {
         return;
      }
      if (Math.abs(rollKickDeg) > 1.0E-4F && EngineConfigSnapshot.current().stringCutCameraRollEnabled()) {
         out[2] += rollKickDeg * screenScale;
      }
      float amount = shake * shake * screenScale;
      if (amount <= 1.0E-4F) {
         return;
      }
      double t = shakeClockSec;
      out[0] += (float)(Math.sin(t * 41.0) * 0.6 + Math.sin(t * 67.0) * 0.4) * 2.4F * amount;
      out[1] += (float)(Math.sin(t * 47.0 + 1.1) * 0.6 + Math.sin(t * 73.0) * 0.4) * 2.0F * amount;
      out[2] += (float)Math.sin(t * 31.0 + 0.5) * 2.6F * amount;
   }

   public static float fovKick() {
      return fovKick;
   }

   public static void markIdleFrame() {
      shake = 0.0F;
      fovKick = 0.0F;
      rollKickDeg = 0.0F;
      for (RenderModule module : MODULES) {
         module.onEndRenderFrame();
      }
      EnginePipeline.INSTANCE.gpuTimer().recordIdleFrame();
   }

   public static void onLoggingOut() {
      clear();
      for (RenderModule module : MODULES) {
         module.onLoggingOut();
      }
      EnginePipeline.INSTANCE.release();
   }

   public static String probeViewAreaAccess() {
      try {
         LevelRenderer lr = Minecraft.getInstance().levelRenderer;
         if (lr == null) {
            return "LevelRenderer=null";
         }
         ViewArea area = lr.viewArea;
         if (area == null) {
            return "AT OK (viewArea=null, not in world)";
         }
         int count = area.sections == null ? 0 : area.sections.length;
         return "AT OK (sections=" + count + ")";
      } catch (Throwable throwable) {
         return "AT FAIL: " + throwable.getClass().getSimpleName() + ": " + throwable.getMessage();
      }
   }
}
