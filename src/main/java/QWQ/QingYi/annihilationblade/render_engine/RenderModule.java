package QWQ.QingYi.annihilationblade.render_engine;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxGeometry;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationblade.render_engine.target.SceneTarget;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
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

   /** 手部/武器 HDR 几何合批能力。 */
   @OnlyIn(Dist.CLIENT)
   interface HandHdrCapability {
      boolean hasPendingHandHdr();

      boolean flushIntoHdrGeo(FxFrame frame, EnginePipeline.RenderContext ctx);
   }

   /** 天空穹顶与体积云洞渲染能力。 */
   @OnlyIn(Dist.CLIENT)
   interface SkyCapability {
      @Nullable
      EnginePass buildSkyDomePass(FxFrame frame, EngineQuality.Spec spec, SkyRequest skyReq);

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

      boolean renderCutscene(
         EnginePipeline pipe,
         EnginePipelineFrameState st,
         EngineCutsceneBridge.CutsceneSnapshot snap,
         EngineQuality.Spec spec,
         SceneTarget primary,
         @Nullable SceneTarget secondary,
         boolean crossfadeMode
      );

      void renderCutsceneLetterboxBars(int width, int height, float amount);

      void onCutsceneError();
   }

   /** 诊断性能分析统计采集能力。 */
   @OnlyIn(Dist.CLIENT)
   interface ProfilerCapability {
      void collectProfilerStats(float[] outNearestCamDist, int[] outCounts);
   }
}
