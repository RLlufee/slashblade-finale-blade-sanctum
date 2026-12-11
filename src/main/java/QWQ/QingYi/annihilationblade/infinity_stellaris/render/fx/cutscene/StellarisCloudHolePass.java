package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.cutscene;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.SkyRequest;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.render_engine.gl.SkyRenderBudget;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.vacuum.VacuumAftermathFx;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.vacuum.VacuumCollapseFx;
/**
 * 球壳双尺度 3 八度 Beer-Powder 体积云洞（2×2 棋盘时域分摊 + 5-tap Catmull-Rom 重投影）参数与诊断中心（Step 7.1）。
 * <p>
 * 严格运行于帧图 {@code Stage 2e SKY} 内、紧随 {@code st_celestial_dome} 之后且早于 {@code Stage 3 HEAVY_MRT}（黑洞），
 * 使洞内袒露立体星海穹顶、洞外堆起受奇点照亮的银边积雨云墙，且随后的史瓦西黑洞可直接将云洞银边墙与星海穹顶一并弯入爱因斯坦环！
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisCloudHolePass {
   /** 球壳双尺度体积云洞描述符（由 SA {@code VacuumCollapseFx} 与余韵 {@code VacuumAftermathFx} 在 {@code collectSkyRequests} 提交）。 */
   public record CloudHoleDesc(
      Vec3 center,
      float holeRadius,
      float wallOuterRadius,
      float cloudBaseRelY,
      float cloudThickness,
      float openProgress,
      float wallIntensity,
      float alpha,
      Vec3 lightWorldPos,
      int lightRgb,
      float lightStrength,
      float seed01,
      float redrawRadius,
      float redrawFeather,
      int maxStepsOverride
   ) implements SkyRequest.CloudHoleEntry {
      /** 兼容既有 14 参数构造（默认遵循画质档步数）。 */
      public CloudHoleDesc(
         Vec3 center,
         float holeRadius,
         float wallOuterRadius,
         float cloudBaseRelY,
         float cloudThickness,
         float openProgress,
         float wallIntensity,
         float alpha,
         Vec3 lightWorldPos,
         int lightRgb,
         float lightStrength,
         float seed01,
         float redrawRadius,
         float redrawFeather
      ) {
         this(center, holeRadius, wallOuterRadius, cloudBaseRelY, cloudThickness, openProgress, wallIntensity, alpha, lightWorldPos, lightRgb, lightStrength, seed01, redrawRadius, redrawFeather, 0);
      }
   }

   private static boolean lastActive;
   private static boolean lastCheckerboard;
   private static int lastSteps;
   private static int lastTraceW;
   private static int lastTraceH;

   private StellarisCloudHolePass() {
   }

   public static boolean lastActive() {
      return lastActive;
   }

   public static boolean lastCheckerboard() {
      return lastCheckerboard;
   }

   public static int lastSteps() {
      return lastSteps;
   }

   public static int lastTraceW() {
      return lastTraceW;
   }

   public static int lastTraceH() {
      return lastTraceH;
   }

   public static void resetDiagnostics() {
      lastActive = false;
      lastCheckerboard = false;
      lastSteps = 0;
      lastTraceW = 0;
      lastTraceH = 0;
   }

   public static void recordDiagnostics(boolean active, boolean checkerboard, int steps, int w, int h) {
      lastActive = active;
      lastCheckerboard = checkerboard;
      lastSteps = steps;
      lastTraceW = w;
      lastTraceH = h;
   }

   /** 为 1/2 分辨率 {@code st_clouds_hole_trace} 上传全部物理与时域重投影 Uniform。 */
   public static void applyTraceUniforms(
      ShaderInstance shader,
      FxFrame frame,
      EngineQuality.Spec spec,
      CloudHoleDesc desc,
      int traceW,
      int traceH,
      int frameCounter,
      boolean historyValid,
      Matrix4f prevViewProj,
      float dCamX,
      float dCamY,
      float dCamZ
   ) {
      float stepScale = SkyRenderBudget.current().cloudStepScale();
      int effectiveSteps = Math.max(8, Math.round(spec.cloudHoleSteps() * stepScale));
      boolean forceChecker = false;
      if (desc.maxStepsOverride() > 0) {
         effectiveSteps = Math.max(8, Math.min(effectiveSteps, desc.maxStepsOverride()));
         forceChecker = true;
      }
      boolean useChecker = (spec.cloudCheckerboard() || forceChecker) && historyValid;

      Vector3f cRel = frame.rel(desc.center());
      Vector3f lRel = frame.rel(desc.lightWorldPos());
      float lr = ((desc.lightRgb() >> 16) & 0xFF) / 255.0F;
      float lg = ((desc.lightRgb() >> 8) & 0xFF) / 255.0F;
      float lb = (desc.lightRgb() & 0xFF) / 255.0F;
      float phase = StellarisPhaseState.bladePhase();

      shader.safeGetUniform("PrevViewProj").set(historyValid ? prevViewProj : frame.viewProjection);
      shader.safeGetUniform("DeltaCam").set(
         historyValid ? dCamX : 0.0F,
         historyValid ? dCamY : 0.0F,
         historyValid ? dCamZ : 0.0F,
         historyValid ? 1.0F : 0.0F
      );
      shader.safeGetUniform("CloudCenter").set(cRel.x, cRel.y, cRel.z, Math.max(8.0F, desc.holeRadius()));
      shader.safeGetUniform("CloudGeom").set(
         Math.max(24.0F, desc.cloudBaseRelY()),
         Math.max(22.0F, desc.cloudThickness()),
         Math.max(desc.holeRadius() * 1.35F, desc.wallOuterRadius()),
         clamp01(desc.openProgress())
      );
      shader.safeGetUniform("CloudLightPos").set(lRel.x, lRel.y, lRel.z, Math.max(0.0F, desc.lightStrength()));
      shader.safeGetUniform("CloudLightCol").set(lr, lg, lb, phase);
      shader.safeGetUniform("CloudMeta").set(
         (float)effectiveSteps,
         useChecker ? 1.0F : 0.0F,
         (float)(frameCounter & 3),
         clamp01(desc.alpha())
      );
      shader.safeGetUniform("CloudStyle").set(
         clamp01(desc.wallIntensity()),
         desc.seed01(),
         Math.max(-1.0F, desc.redrawRadius()),
         Math.max(2.0F, desc.redrawFeather())
      );

      recordDiagnostics(true, useChecker, effectiveSteps, traceW, traceH);
   }

   /** 为全分辨率双输出 {@code st_clouds_hole_composite} 上传合成与重绘 Uniform。 */
   public static void applyCompositeUniforms(
      ShaderInstance shader,
      FxFrame frame,
      CloudHoleDesc desc,
      int traceW,
      int traceH
   ) {
      Vector3f cRel = frame.rel(desc.center());
      shader.safeGetUniform("CloudCenter").set(cRel.x, cRel.y, cRel.z, Math.max(8.0F, desc.holeRadius()));
      shader.safeGetUniform("CloudTraceSize").set((float)traceW, (float)traceH, clamp01(desc.alpha()), StellarisPhaseState.bladePhase());
      shader.safeGetUniform("CloudRedraw").set(
         Math.max(-1.0F, desc.redrawRadius()),
         Math.max(2.0F, desc.redrawFeather()),
         clamp01(desc.wallIntensity()),
         clamp01(desc.openProgress())
      );
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }
}
