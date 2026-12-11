package QWQ.QingYi.annihilationblade.render_engine;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.geometry.FxGeometry;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.render.network.FxSustainPacket;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationblade.render_engine.target.SceneTarget;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 现代渲染引擎（{@code render_engine}）的武器/业务模块扩展接口。
 * <p>
 * 每把独立刀或视觉子系统通过 {@link EngineManager#registerModule(RenderModule)} 注册自身实现，
 * 引擎核心管线仅通过本接口调度各阶段，不反向依赖任何具体武器包。
 */
@OnlyIn(Dist.CLIENT)
public interface RenderModule {

   default String moduleId() {
      return this.getClass().getSimpleName();
   }

   default void onRegister() {
   }

   default void onClientTick(ClientLevel level, boolean paused) {
   }

   default void onLoggingOut() {
   }

   default void onResetDiagnostics() {
   }

   default void onShadersReloaded() {
   }

   default void onDestroyGpuResources() {
   }

   default boolean hasWorkToRender(Vec3 cameraPos) {
      return false;
   }

   default void onPreTranslucent(FxFrame frame, int frameSeq) {
   }

   /** 每帧渲染开始时调用，返回本帧需要叠加到相机上的额外 FOV 冲击强度（度）。 */
   default float onBeginRenderFrame(FxFrame frame, int frameSeq, OpticsState optics) {
      return 0.0F;
   }

   default void onEndRenderFrame() {
   }

   /** 返回当前激活武器相位（0..1），用于驱动共享着色器色调插值。 */
   default float activeBladePhase() {
      return 0.0F;
   }

   default boolean hasPendingHandHdr() {
      return false;
   }

   default boolean flushIntoHdrGeo(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return false;
   }

   default void renderHandHdr(EnginePipeline pipe, int width, int height, boolean useDepthSlice) {
   }

   @Nullable
   default EnginePass buildSkyDomePass(FxFrame frame, EngineQuality.Spec spec, SkyRequest skyReq) {
      return null;
   }

   default void resetSkyDiagnostics() {
   }

   default boolean applyCloudHoleTraceUniforms(
      ShaderInstance shader,
      FxFrame frame,
      EngineQuality.Spec spec,
      SkyRequest.CloudHoleEntry hole,
      int traceW,
      int traceH,
      int frameCounter,
      boolean historyOk,
      org.joml.Matrix4f prevViewProj,
      float dCamX,
      float dCamY,
      float dCamZ
   ) {
      return false;
   }

   default boolean applyCloudHoleCompositeUniforms(
      ShaderInstance shader,
      FxFrame frame,
      SkyRequest.CloudHoleEntry hole,
      int traceW,
      int traceH
   ) {
      return false;
   }

   default void collectProfilerStats(float[] outNearestCamDist, int[] outCounts) {
   }

   @Nullable
   default EngineCutsceneBridge.CutsceneSnapshot latestCutsceneSnapshot() {
      return null;
   }

   default boolean hasCutsceneStageFx() {
      return false;
   }

   default void renderCutsceneStageBody(FxGeometry out, FxFrame frame) {
   }

   default void renderCutsceneStageHdr(FxGeometry out, FxFrame frame) {
   }

   default boolean renderCutscene(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      EngineCutsceneBridge.CutsceneSnapshot snap,
      EngineQuality.Spec spec,
      SceneTarget primary,
      @Nullable SceneTarget secondary,
      boolean crossfadeMode
   ) {
      return false;
   }

   default void renderCutsceneLetterboxBars(int width, int height, float amount) {
   }

   default void onCutsceneError() {
   }

   default boolean handleEventPacket(int fxType, FxEventPacket packet) {
      return false;
   }

   default boolean handleSustainPacket(int fxType, FxSustainPacket packet) {
      return false;
   }
}
