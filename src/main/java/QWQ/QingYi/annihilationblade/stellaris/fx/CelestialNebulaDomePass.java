package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 帧图 {@code Stage 2e SKY} 双模「立体体积星海穹顶」合批提交器（Step 5.1 · C1 防撞车公共底座）。
 * <p>
 * 负责将每帧活跃的局部天顶星海裂口（SE 3 伽马霆爆，最多 {@value #MAX_RIFTS} 座并发）与
 * 全天 360° 立体星海穹顶请求（预留 Step 7 SA「真空衰变·坍缩」）合并为单次 {@link StellarisPass.Kind#SKY} Pass，
 * 严格在 {@code Stage 2b WARP} 之后、{@code Stage 3 HEAVY_MRT}（黑洞）之前改写天空与 {@code SceneEmit}。
 */
@OnlyIn(Dist.CLIENT)
public final class CelestialNebulaDomePass {
   public static final int MAX_RIFTS = 2;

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
   ) {
   }

   /** 全天 360° 立体体积星海穹顶描述符（预留 Step 7 SA 真空衰变调用）。 */
   public record FullDomeDesc(
      Vec3 center,
      float horizontalRadius,
      float strength,
      float openProgress,
      float energySurge,
      float seed01,
      float nightBlend
   ) {
   }

   private static final float[] RIFT_CENTER_RAD = new float[MAX_RIFTS * 4];
   private static final float[] RIFT_STATE = new float[MAX_RIFTS * 4];
   private static final float[] RIFT_AUX = new float[MAX_RIFTS * 4];

   private static int lastBatchedRiftCount;
   private static boolean lastFullDomeActive;

   private CelestialNebulaDomePass() {
   }

   public static int lastBatchedRiftCount() {
      return lastBatchedRiftCount;
   }

   public static boolean lastFullDomeActive() {
      return lastFullDomeActive;
   }

   public static void resetDiagnostics() {
      lastBatchedRiftCount = 0;
      lastFullDomeActive = false;
   }

   /**
    * 构造单次合批的 {@code Stage 2e SKY} {@link StellarisPass}（若当前无有效裂口且无全天穹顶则返回 {@code null}）。
    */
   @Nullable
   public static StellarisPass buildPass(
      FxFrame frame,
      StellarisQuality.Spec quality,
      List<RiftDesc> rifts,
      @Nullable FullDomeDesc fullDome
   ) {
      if (StellarisShaders.celestialDome == null || !StellarisShaders.celestialDomeReady()) {
         lastBatchedRiftCount = 0;
         lastFullDomeActive = false;
         return null;
      }

      int steps = quality.domeSteps();
      if (steps <= 0) {
         lastBatchedRiftCount = 0;
         lastFullDomeActive = false;
         return null;
      }

      Arrays.fill(RIFT_CENTER_RAD, 0.0F);
      Arrays.fill(RIFT_STATE, 0.0F);
      Arrays.fill(RIFT_AUX, 0.0F);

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
         lastBatchedRiftCount = 0;
         lastFullDomeActive = false;
         return null;
      }

      lastBatchedRiftCount = count;
      lastFullDomeActive = hasFull;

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

      // 拷贝本帧快照，避免同帧后续覆写共享静态缓冲
      final float[] centerRadCopy = Arrays.copyOf(RIFT_CENTER_RAD, RIFT_CENTER_RAD.length);
      final float[] stateCopy = Arrays.copyOf(RIFT_STATE, RIFT_STATE.length);
      final float[] auxCopy = Arrays.copyOf(RIFT_AUX, RIFT_AUX.length);

      return StellarisPass.sky(
         () -> StellarisShaders.celestialDome,
         shader -> {
            shader.safeGetUniform("DomeMeta").set((float)finalCount, finalSteps, finalFullStr, finalPhase);
            shader.safeGetUniform("FullDomeCenter").set(fullRel.x, fullRel.y, fullRel.z, fullRad);
            shader.safeGetUniform("FullDomeState").set(fullOpen, fullSurge, fullSeed, fullNight);
         },
         programId -> {
            StellarisPipeline.uploadVec4Array(programId, "RiftCenterRad", centerRadCopy);
            StellarisPipeline.uploadVec4Array(programId, "RiftState", stateCopy);
            StellarisPipeline.uploadVec4Array(programId, "RiftAux", auxCopy);
         }
      );
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }
}
