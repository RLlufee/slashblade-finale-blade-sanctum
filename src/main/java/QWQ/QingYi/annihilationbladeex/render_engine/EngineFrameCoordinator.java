package QWQ.QingYi.annihilationbladeex.render_engine;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationbladeex.render_engine.world.WorldSliceController;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.joml.Matrix4f;

/**
 * 客户端统一帧阶段协调器。
 * <p>
 * 负责监听 NeoForge 客户端 Tick、世界渲染阶段（{@code AFTER_SKY} ~ {@code AFTER_LEVEL}）与登出事件，
 * 并行协调通用星穹引擎（{@link EngineManager}）与旧版特效管线参与者，消除旧管理器对新引擎的反向主导。
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = AnnihilationBladeEX.MODID, value = Dist.CLIENT)
public final class EngineFrameCoordinator {
   /** 旧版特效管线参与者契约：使协调器无需反向依赖 {@code render.client.*} 具体类。 */
   @OnlyIn(Dist.CLIENT)
   public interface LegacyParticipant {
      void onClientTick(ClientLevel level, boolean paused);

      boolean hasRenderableWork(Vec3 cameraPos);

      void beginWorldFrame();

      void captureDepthIfNeeded(Vec3 cameraPos, boolean allowWhenLegacyFailed);

      void ensureFallbackDepthIfNeeded(Vec3 cameraPos, boolean allowWhenLegacyFailed);

      void renderFrame(FxFrame frame);

      void endWorldFrame();

      void onLoggingOut();
   }

   private static final Matrix4f VIEW = new Matrix4f();
   private static final Matrix4f PROJECTION = new Matrix4f();
   private static Vec3 lastCameraPos = Vec3.ZERO;
   private static boolean matricesCaptured;
   private static boolean inLevelRender;
   @Nullable
   private static volatile LegacyParticipant legacyParticipant;

   private EngineFrameCoordinator() {
   }

   public static void registerLegacyParticipant(@Nullable LegacyParticipant participant) {
      legacyParticipant = participant;
   }

   /** 当前是否正处于 3D 世界主场景渲染阶段（AFTER_SKY ~ AFTER_LEVEL 之间）。 */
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

   @SubscribeEvent
   public static void onClientTick(ClientTickEvent.Post event) {
      Minecraft minecraft = Minecraft.getInstance();
      ClientLevel level = minecraft.level;
      boolean paused = minecraft.isPaused();
      EngineManager.onClientTick(level, paused);
      LegacyParticipant legacy = legacyParticipant;
      if (legacy != null) {
         legacy.onClientTick(level, paused);
      }
   }

   @SubscribeEvent
   public static void onRenderStage(RenderLevelStageEvent event) {
      RenderLevelStageEvent.Stage stage = event.getStage();
      float partialTick = event.getPartialTick().getGameTimeDeltaPartialTick(false);
      LegacyParticipant legacy = legacyParticipant;
      if (stage == RenderLevelStageEvent.Stage.AFTER_SKY || stage == RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
         if (stage == RenderLevelStageEvent.Stage.AFTER_SKY || !matricesCaptured) {
            if (FxCompat.shadowPass()) {
               return;
            }
            // NeoForge 1.21.1 在 Stage.AFTER_SKY 传入 poseStack == null，必须直接读取 getModelViewMatrix()
            VIEW.set(event.getModelViewMatrix());
            PROJECTION.set(event.getProjectionMatrix());
            lastCameraPos = event.getCamera().getPosition();
            matricesCaptured = true;
            inLevelRender = true;
            WorldSliceController.beginWorldFrame();
            EngineManager.prepareWorldSlice(lastCameraPos, partialTick);
            for (RenderModule module : EngineManager.modules()) {
               module.onBeginWorldFrame();
            }
            if (legacy != null) {
               legacy.beginWorldFrame();
            }
         }
      } else if (stage == RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
         Vec3 camPos = event.getCamera().getPosition();
         boolean needStellarisDepth = EngineManager.hasWorkToRender(camPos);
         boolean needLegacyDepth = legacy != null && legacy.hasRenderableWork(camPos);
         if ((needLegacyDepth || needStellarisDepth) && matricesCaptured && !FxCompat.shadowPass() && !FxCompat.shaderPackActive()) {
            // 提前冲刷滞留在 Entity MultiBufferSource 中的自定义 RenderType（如刀挂台/第三人称手持拔刀剑本体与刀鞘），
            // 使其硬件深度（COLOR_DEPTH_WRITE）及时写入共享 R32F 深度；此时水/遮光玻璃等 translucent 区块层尚未绘制，
            // 既根治四维空间/天穹裂界前无实体背墙时拔刀剑被当成天空覆盖的 Bug，又不影响遮光玻璃透视下方深渊！
            Minecraft flushMc = Minecraft.getInstance();
            if (flushMc.renderBuffers() != null) {
               try {
                  flushMc.renderBuffers().bufferSource().endBatch();
                  flushMc.getMainRenderTarget().bindWrite(false);
               } catch (Throwable ignored) {
               }
            }
            if (legacy != null) {
               legacy.captureDepthIfNeeded(camPos, needStellarisDepth);
            }
            if (needStellarisDepth) {
               Minecraft mc = Minecraft.getInstance();
               if (mc.level != null) {
                  float time = ((mc.level.getGameTime() % 72000L) + partialTick) / 20.0F;
                  FxFrame earlyFrame = new FxFrame(
                     mc.level, camPos, partialTick, time, VIEW, PROJECTION,
                     event.getCamera().getLeftVector(), event.getCamera().getUpVector(),
                     mc.getMainRenderTarget().width, mc.getMainRenderTarget().height
                  );
                  EngineManager.renderPreTranslucent(earlyFrame);
               }
            }
         }
      } else if (stage == RenderLevelStageEvent.Stage.AFTER_WEATHER) {
         Vec3 camPos = event.getCamera().getPosition();
         boolean needStellarisDepth = EngineManager.hasWorkToRender(camPos);
         boolean needLegacyDepth = legacy != null && legacy.hasRenderableWork(camPos);
         if ((needLegacyDepth || needStellarisDepth) && matricesCaptured && !FxCompat.shadowPass() && !FxCompat.shaderPackActive() && legacy != null) {
            legacy.ensureFallbackDepthIfNeeded(camPos, needStellarisDepth);
         }
      } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
         try {
            renderFrame(event.getCamera(), partialTick, legacy);
         } finally {
            matricesCaptured = false;
            inLevelRender = false;
            WorldSliceController.endWorldFrame();
            if (legacy != null) {
               legacy.endWorldFrame();
            }
         }
      }
   }

   private static void renderFrame(Camera camera, float partialTick, @Nullable LegacyParticipant legacy) {
      if (!matricesCaptured) {
         return;
      }
      Minecraft minecraft = Minecraft.getInstance();
      ClientLevel level = minecraft.level;
      if (level == null) {
         return;
      }
      Vec3 cameraPos = camera.getPosition();
      boolean runLegacy = legacy != null && legacy.hasRenderableWork(cameraPos);
      boolean runStellaris = EngineManager.hasWorkToRender(cameraPos);
      if (!runLegacy && !runStellaris) {
         EngineManager.markIdleFrame();
         EnginePipeline.INSTANCE.tickWarmupIfIdle();
         return;
      }

      float time = ((level.getGameTime() % 72000L) + partialTick) / 20.0F;
      FxFrame frame = new FxFrame(
         level, cameraPos, partialTick, time, VIEW, PROJECTION, camera.getLeftVector(), camera.getUpVector(),
         minecraft.getMainRenderTarget().width, minecraft.getMainRenderTarget().height
      );

      if (runLegacy) {
         legacy.renderFrame(frame);
      }

      if (runStellaris) {
         EngineManager.renderFrame(frame);
      } else {
         EngineManager.markIdleFrame();
      }
   }

   @SubscribeEvent
   public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
      LegacyParticipant legacy = legacyParticipant;
      if (legacy != null) {
         legacy.onLoggingOut();
      }
      EngineManager.onLoggingOut();
   }
}
