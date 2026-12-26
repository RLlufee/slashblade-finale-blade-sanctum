package QWQ.QingYi.annihilationblade.render_engine;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxGeometry;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationblade.render_engine.target.SceneTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

/**
 * 现代渲染引擎（{@code render_engine}）的武器/业务模块核心扩展接口。
 * <p>
 * 仅保留通用生命周期与帧级协调方法；手部 HDR、天空云洞、过场导演与诊断统计等
 * 扩展能力通过独立的能力接口按需提供，避免单一接口持续膨胀。
 */
@OnlyIn(Dist.CLIENT)
public interface RenderModule {

   default String moduleId() {
      return this.getClass().getSimpleName();
   }

   /** 模块注册回调；若抛出异常，{@link EngineManager#registerModule(RenderModule)} 会自动回滚。 */
   default void onRegister() {
   }

   default void onClientTick(ClientLevel level, boolean paused) {
   }

   /** 客户端退出世界/断开连接时调用，用于释放会话级状态。 */
   default void onLoggingOut() {
   }

   /** 世界切换或诊断重置时调用，用于清空诊断计数与视觉缓存。 */
   default void onResetDiagnostics() {
   }

   default void onShadersReloaded() {
   }

   default void onDestroyGpuResources() {
   }

   default boolean hasWorkToRender(Vec3 cameraPos) {
      return false;
   }

   /** 每帧渲染开始时调用，返回本帧需要叠加到相机上的额外震屏强度。 */
   default float onBeginRenderFrame(FxFrame frame, int frameSeq, OpticsState optics) {
      return 0.0F;
   }

   default void onEndRenderFrame() {
   }

   /** 每帧世界渲染（AFTER_SKY / AFTER_SOLID_BLOCKS）开始时调用。 */
   default void onBeginWorldFrame() {
   }

   /** 返回当前激活武器相位（0..1），用于驱动共享着色器色调插值。 */
   default float activeBladePhase() {
      return 0.0F;
   }

   /**
    * 本地玩家第一人称手持该模块自定义着色器武器时返回 {@code true}，
    * 使 Iris/Oculus 光影下延迟至 {@code AFTER_LEVEL} 之后重绘手部，避免被 GBuffer 锁死隐形。
    */
   default boolean needsDeferredIrisHand(LocalPlayer player) {
      return false;
   }

   @Nullable
   default HandHdrCapability handHdrCapability() {
      return null;
   }

   @Nullable
   default SkyCapability skyCapability() {
      return null;
   }

   @Nullable
   default CutsceneCapability cutsceneCapability() {
      return null;
   }

   @Nullable
   default ProfilerCapability profilerCapability() {
      return null;
   }

   /** 手部/武器 HDR 与光影延迟本体几何合批能力。 */
   @OnlyIn(Dist.CLIENT)
   interface HandHdrCapability {
      boolean hasPendingHandHdr();

      /** 当前帧是否存在需要于 {@code EngineTargets.body} 延迟补绘的 3D 世界刀体（光影包兼容通道）。 */
      default boolean hasPendingDeferredBody() {
         return false;
      }

      /** 于 Stage 2a 的 {@code EngineTargets.body}（带共享 D24 硬件深度）补绘光影下被拦截的 3D 世界刀体本体与发光层。 */
      default boolean flushDeferredBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
         return false;
      }

      boolean flushIntoHdrGeo(FxFrame frame, EnginePipeline.RenderContext ctx);
   }

   /** 天空穹顶与体积云洞渲染能力。 */
   @OnlyIn(Dist.CLIENT)
   interface SkyCapability {
      @Nullable
      EnginePass buildSkyDomePass(FxFrame frame, EngineQuality.Spec spec, SkyRequest skyReq);

      /** 解析当前云洞请求使用的体积追踪着色器；返回 {@code null} 时由管线回退默认着色器。 */
      @Nullable
      default ShaderInstance resolveCloudTraceShader(SkyRequest.CloudHoleEntry hole) {
         return null;
      }

      /** 解析当前云洞请求使用的合成着色器；返回 {@code null} 时由管线回退默认着色器。 */
      @Nullable
      default ShaderInstance resolveCloudCompositeShader(SkyRequest.CloudHoleEntry hole) {
         return null;
      }

      void resetSkyDiagnostics();

      boolean applyCloudHoleTraceUniforms(
         ShaderInstance shader,
         FxFrame frame,
         EngineQuality.Spec spec,
         SkyRequest.CloudHoleEntry hole,
         int traceW,
         int traceH,
         int frameCounter,
         boolean historyOk,
         Matrix4f prevViewProj,
         float dCamX,
         float dCamY,
         float dCamZ
      );

      boolean applyCloudHoleCompositeUniforms(
         ShaderInstance shader,
         FxFrame frame,
         SkyRequest.CloudHoleEntry hole,
         int traceW,
         int traceH
      );
   }

   /** 过场导演舞台与满屏过场渲染能力。 */
   @OnlyIn(Dist.CLIENT)
   interface CutsceneCapability {
      /** 校验该模块专属过场着色器是否已加载就绪（避免被其他武器着色器门禁阻挡）。 */
      default boolean isCutsceneShaderReady() {
         return true;
      }

      /** 返回该模块最近一次过场激活序号，用于在多导演并存时择优选择最新过场。 */
      default long cutsceneActivationOrder() {
         return 0L;
      }

      @Nullable
      EngineCutsceneBridge.CutsceneSnapshot latestCutsceneSnapshot();

      boolean hasCutsceneStageFx();

      void renderCutsceneStageBody(FxGeometry out, FxFrame frame);

      void renderCutsceneStageHdr(FxGeometry out, FxFrame frame);

      /** 导演实景舞台是否需要自定义 VBO / 共享 D24 / Noise3D 通道（如湮灭之刃 SA 3D 机械双环炮与碎屏转场）。 */
      default boolean hasCutsceneStageCustomFx() {
         return false;
      }

      default boolean renderCutsceneStageCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
         return false;
      }

      default boolean renderCutsceneStageCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
         return false;
      }

      default boolean renderCutsceneStageWarp(FxFrame frame, EnginePipeline.RenderContext ctx) {
         return false;
      }

      boolean renderCutscene(
         EnginePipeline pipe,
         EnginePipelineFrameState st,
         EngineCutsceneBridge.CutsceneSnapshot snap,
         EngineQuality.Spec spec,
         SceneTarget primary,
         @Nullable SceneTarget secondary,
         boolean crossfadeMode
      );

      /** 可选的专属电影合成器覆盖（返回 {@code true} 接管 C4 合成，返回 {@code false} 使用默认 {@code st_cinematic_composite}）。 */
      default boolean renderCustomCutsceneComposite(
         EnginePipeline pipe,
         EnginePipelineFrameState st,
         EngineCutsceneBridge.CutsceneSnapshot snap,
         EngineCutsceneBridge.CinemaPostSpec post,
         EngineQuality.Spec spec,
         EngineConfigSnapshot cfgSnap,
         OpticsState optics,
         int sceneTex,
         int bloomTex,
         int streakTex,
         float bloomStrength,
         float effectiveStreak,
         RenderTarget main
      ) {
         return false;
      }

      void renderCutsceneLetterboxBars(int width, int height, float amount);

      void onCutsceneError();
   }

   /** 诊断性能分析统计采集能力。 */
   @OnlyIn(Dist.CLIENT)
   interface ProfilerCapability {
      void collectProfilerStats(float[] outNearestCamDist, int[] outCounts);
   }
}
