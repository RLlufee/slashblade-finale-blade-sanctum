package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.render_engine.gl.SkyRenderBudget;
import QWQ.QingYi.annihilationblade.render_engine.EnginePass;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationblade.render_engine.SkyRequest;
import QWQ.QingYi.annihilationblade.infinity_stellaris.pattern.SevenStarPattern;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 帧图 {@code Stage 2e SKY} 双模「立体体积星海穹顶」合批提交器（Step 5.1 底座 + Step 7.1 全天 360° 电影级升维）。
 * <p>
 * 负责将每帧活跃的局部天顶星海裂口（SE 3 伽马霆爆，最多 {@value #MAX_RIFTS} 座并发）与
 * 全天 360° 立体体积星海穹顶（SA「真空衰变·坍缩」：径向夺夜波前、天穹双旋臂体积星云、暗尘埃银河、
 * 3 座旋涡星系、7 颗高空星座导航主星与星座连线、弧形流星、星穹暮光大气与 A7 重绘波掩码）合并为单次
 * {@link EnginePass.Kind#SKY} Pass，严格执行于 {@code Stage 3 HEAVY_MRT}（黑洞）之前。
 */
@OnlyIn(Dist.CLIENT)
public final class CelestialNebulaDomePass {
   public static final int MAX_RIFTS = 2;
   public static final int STAR_ANCHOR_COUNT = SevenStarPattern.STAR_COUNT;

   /** 局部苍穹撕裂口描述符（SE 3 伽马霆爆调用）。 */
   public record RiftDesc(
      Vec3 skyCenter,
      float targetRadius,
      float openProgress,
      float energySurge,
      float alpha,
      float seed01,
      float shellBottomOffset,
      float shellTopOffset,
      float fadeClosure
   ) implements SkyRequest.RiftEntry {
   }

   /** 全天 360° 立体体积星海穹顶描述符（SA「真空衰变·坍缩」调用，含七星导航方向、A7 重绘波与末地/下界深空标志）。 */
   public record FullDomeDesc(
      Vec3 center,
      float horizontalRadius,
      float strength,
      float openProgress,
      float energySurge,
      float seed01,
      float nightBlend,
      float starRevealProgress,
      float redrawRadius,
      float redrawFeather,
      @Nullable Vec3[] starSkyDirs,
      @Nullable float[] starIgniteLevels,
      boolean analyticalCloudFallback,
      boolean deepSpaceVoid
   ) implements SkyRequest.FullDomeEntry {
      /** 兼容 Step 7.1 13 参数构造（默认主世界大气模式）。 */
      public FullDomeDesc(
         Vec3 center,
         float horizontalRadius,
         float strength,
         float openProgress,
         float energySurge,
         float seed01,
         float nightBlend,
         float starRevealProgress,
         float redrawRadius,
         float redrawFeather,
         @Nullable Vec3[] starSkyDirs,
         @Nullable float[] starIgniteLevels,
         boolean analyticalCloudFallback
      ) {
         this(center, horizontalRadius, strength, openProgress, energySurge, seed01, nightBlend, starRevealProgress, redrawRadius, redrawFeather, starSkyDirs, starIgniteLevels, analyticalCloudFallback, false);
      }

      /** 兼容 7 参数简化构造（无七星与重绘波时使用）。 */
      public FullDomeDesc(
         Vec3 center,
         float horizontalRadius,
         float strength,
         float openProgress,
         float energySurge,
         float seed01,
         float nightBlend
      ) {
         this(center, horizontalRadius, strength, openProgress, energySurge, seed01, nightBlend, 0.0F, 0.0F, 12.0F, null, null, false, false);
      }
   }

   private static final float[] RIFT_CENTER_RAD = new float[MAX_RIFTS * 4];
   private static final float[] RIFT_STATE = new float[MAX_RIFTS * 4];
   private static final float[] RIFT_AUX = new float[MAX_RIFTS * 4];
   private static final float[] STAR_ANCHOR_DIRS = new float[STAR_ANCHOR_COUNT * 4];

   private static int lastBatchedRiftCount;
   private static boolean lastFullDomeActive;
   private static int lastEffectiveSteps;

   private CelestialNebulaDomePass() {
   }

   public static int lastBatchedRiftCount() {
      return lastBatchedRiftCount;
   }

   public static boolean lastFullDomeActive() {
      return lastFullDomeActive;
   }

   public static int lastEffectiveSteps() {
      return lastEffectiveSteps;
   }

   public static void resetDiagnostics() {
      lastBatchedRiftCount = 0;
      lastFullDomeActive = false;
      lastEffectiveSteps = 0;
   }

   /** 由 {@link SkyRequest} 统一合批构建单次 {@code Stage 2e SKY} 星海穹顶 Pass（SE 3 + SA 同帧零冲突）。 */
   @Nullable
   public static EnginePass buildPassFromRequest(
      FxFrame frame,
      EngineQuality.Spec quality,
      SkyRequest request
   ) {
      if (request == null || !request.hasDomeWork()) {
         resetDiagnostics();
         return null;
      }
      List<RiftDesc> typedRifts = new java.util.ArrayList<>(request.rifts().size());
      for (SkyRequest.RiftEntry re : request.rifts()) {
         if (re instanceof RiftDesc rd) {
            typedRifts.add(rd);
         }
      }
      FullDomeDesc typedFull = request.fullDome() instanceof FullDomeDesc fd ? fd : null;
      return buildPass(frame, quality, typedRifts, typedFull);
   }

   /** 构造单次合批的 {@code Stage 2e SKY} {@link EnginePass}（若当前无有效裂口且无全天穹顶则返回 {@code null}）。 */
   @Nullable
   public static EnginePass buildPass(
      FxFrame frame,
      EngineQuality.Spec quality,
      List<RiftDesc> rifts,
      @Nullable FullDomeDesc fullDome
   ) {
      if (EngineShaders.celestialDome == null || !EngineShaders.celestialDomeReady()) {
         resetDiagnostics();
         return null;
      }

      int baseSteps = quality.domeSteps();
      if (baseSteps <= 0) {
         resetDiagnostics();
         return null;
      }
      int steps = Math.max(6, Math.round(baseSteps * SkyRenderBudget.current().domeStepScale()));

      Arrays.fill(RIFT_CENTER_RAD, 0.0F);
      Arrays.fill(RIFT_STATE, 0.0F);
      Arrays.fill(RIFT_AUX, 0.0F);
      Arrays.fill(STAR_ANCHOR_DIRS, 0.0F);

      int count = 0;
      if (rifts != null) {
         for (int i = 0; i < rifts.size() && count < MAX_RIFTS; i++) {
            RiftDesc r = rifts.get(i);
            if (r == null || r.alpha() <= 0.002F || r.openProgress() <= 0.002F || r.targetRadius() <= 1.0F) {
               continue;
            }
            Vector3f rel = frame.rel(r.skyCenter());
            int o = count * 4;
            RIFT_CENTER_RAD[o]     = rel.x;
            RIFT_CENTER_RAD[o + 1] = rel.y;
            RIFT_CENTER_RAD[o + 2] = rel.z;
            RIFT_CENTER_RAD[o + 3] = r.targetRadius();

            RIFT_STATE[o]     = clamp01(r.openProgress());
            RIFT_STATE[o + 1] = clamp01(r.energySurge());
            RIFT_STATE[o + 2] = clamp01(r.alpha());
            RIFT_STATE[o + 3] = r.seed01();

            RIFT_AUX[o]     = Math.max(18.0F, r.shellBottomOffset());
            RIFT_AUX[o + 1] = Math.max(RIFT_AUX[o] + 32.0F, r.shellTopOffset());
            RIFT_AUX[o + 2] = clamp01(r.fadeClosure());
            RIFT_AUX[o + 3] = 0.0F;
            count++;
         }
      }

      boolean hasFull = fullDome != null && fullDome.strength() > 0.002F;
      if (count <= 0 && !hasFull) {
         resetDiagnostics();
         return null;
      }

      if (hasFull && fullDome.starSkyDirs() != null) {
         Vec3[] dirs = fullDome.starSkyDirs();
         float[] ignites = fullDome.starIgniteLevels();
         int n = Math.min(STAR_ANCHOR_COUNT, dirs.length);
         for (int i = 0; i < n; i++) {
            Vec3 d = dirs[i];
            if (d == null || d.lengthSqr() < 1.0E-6) {
               continue;
            }
            Vec3 dn = d.normalize();
            float ignite = (ignites != null && i < ignites.length) ? clamp01(ignites[i]) : clamp01(fullDome.starRevealProgress());
            int o = i * 4;
            STAR_ANCHOR_DIRS[o]     = (float)dn.x;
            STAR_ANCHOR_DIRS[o + 1] = (float)dn.y;
            STAR_ANCHOR_DIRS[o + 2] = (float)dn.z;
            STAR_ANCHOR_DIRS[o + 3] = ignite;
         }
      }

      lastBatchedRiftCount = count;
      lastFullDomeActive = hasFull;
      lastEffectiveSteps = steps;

      final int finalCount = count;
      final float finalSteps = (float)steps;
      final float finalFullStr = hasFull ? clamp01(fullDome.strength()) : 0.0F;
      final float finalPhase = StellarisPhaseState.bladePhase();
      final Vector3f fullRel = hasFull ? frame.rel(fullDome.center()) : new Vector3f(0.0F, 48.0F, 0.0F);
      final float fullRad = hasFull ? Math.max(24.0F, fullDome.horizontalRadius()) : 140.0F;
      final float fullOpen = hasFull ? clamp01(fullDome.openProgress()) : 0.0F;
      final float fullSurge = hasFull ? clamp01(fullDome.energySurge()) : 0.0F;
      final float fullSeed = hasFull ? fullDome.seed01() : 0.37F;
      final float fullNight = hasFull ? clamp01(fullDome.nightBlend()) : 0.0F;
      final float redrawRad = hasFull ? Math.max(-1.0F, fullDome.redrawRadius()) : 0.0F;
      final float redrawFeather = hasFull ? Math.max(2.0F, fullDome.redrawFeather()) : 12.0F;
      final float starReveal = hasFull ? clamp01(fullDome.starRevealProgress()) : 0.0F;
      // FullDomeRedraw.w 三态编码：1.0 = 解析旋涡云洞回退；0.0 = 正常主世界；-1.0 = 末地/下界纯深空（禁云层 + 压低白昼地平线暮光）
      final float fallbackCloud = !hasFull
         ? 0.0F
         : (fullDome.deepSpaceVoid() ? -1.0F : (fullDome.analyticalCloudFallback() ? 1.0F : 0.0F));

      final float[] centerRadCopy = Arrays.copyOf(RIFT_CENTER_RAD, RIFT_CENTER_RAD.length);
      final float[] stateCopy = Arrays.copyOf(RIFT_STATE, RIFT_STATE.length);
      final float[] auxCopy = Arrays.copyOf(RIFT_AUX, RIFT_AUX.length);
      final float[] starDirsCopy = Arrays.copyOf(STAR_ANCHOR_DIRS, STAR_ANCHOR_DIRS.length);

      return EnginePass.sky(
         () -> EngineShaders.celestialDome,
         shader -> {
            shader.safeGetUniform("DomeMeta").set((float)finalCount, finalSteps, finalFullStr, finalPhase);
            shader.safeGetUniform("FullDomeCenter").set(fullRel.x, fullRel.y, fullRel.z, fullRad);
            shader.safeGetUniform("FullDomeState").set(fullOpen, fullSurge, fullSeed, fullNight);
            shader.safeGetUniform("FullDomeRedraw").set(redrawRad, redrawFeather, starReveal, fallbackCloud);
         },
         programId -> {
            EnginePipeline.uploadVec4Array(programId, "RiftCenterRad", centerRadCopy);
            EnginePipeline.uploadVec4Array(programId, "RiftState", stateCopy);
            EnginePipeline.uploadVec4Array(programId, "RiftAux", auxCopy);
            EnginePipeline.uploadVec4Array(programId, "StarAnchorDirs", starDirsCopy);
         }
      );
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }
}
