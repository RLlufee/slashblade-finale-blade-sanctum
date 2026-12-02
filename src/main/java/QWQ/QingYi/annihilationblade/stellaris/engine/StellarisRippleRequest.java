package QWQ.QingYi.annihilationblade.stellaris.engine;

import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 星穹引擎 v4.0 可复用 GPU 2D Verlet 物理曲率波纹与解析引力波环请求容器（Step 6.3 底座，供 SE 4 与 Step 7 SA A6 复用）。
 * <p>
 * <ul>
 *   <li><b>瞬态波源脉冲（{@link #addImpulse}）</b>：注入 {@code Stage 4c RIPPLE} 的 {@code RG16F} 2D 阻尼波动方程求解器，
 *       多个同时崩断的虫洞将自动在物理波场中产生真实的波峰叠加干涉网与 RGB 柯西棱镜色散；</li>
 *   <li><b>解析波环兜底（{@link #addAnalyticRing}）</b>：当画质处于 {@code BALANCED}（关闭 {@code RG16F} Verlet FBO）时，
 *       由同管线 {@code st_verlet_apply} 零额外显存渲染清晰清脆的 3D 投影引力波折射环。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisRippleRequest {
   public static final int MAX_IMPULSES = 8;
   public static final int MAX_ANALYTIC_RINGS = 6;

   // 1. 本帧新注入 GPU 2D Verlet 波动方程的墨西哥帽环形波源脉冲
   public final Vec3[] impulseWorldPos = new Vec3[MAX_IMPULSES];
   public final float[] impulseRadius = new float[MAX_IMPULSES];
   public final float[] impulseAmplitude = new float[MAX_IMPULSES];
   public final float[] impulseChroma = new float[MAX_IMPULSES];
   public int impulseCount;

   // 2. BALANCED 档零 FBO 解析引力波环描述符
   public final Vec3[] ringWorldPos = new Vec3[MAX_ANALYTIC_RINGS];
   public final float[] ringWorldRadius = new float[MAX_ANALYTIC_RINGS];
   public final float[] ringStrength = new float[MAX_ANALYTIC_RINGS];
   public final float[] ringProgress = new float[MAX_ANALYTIC_RINGS];
   public int analyticRingCount;

   /** 本帧全局色散与波峰辉光强度系数。 */
   public float chromaScale = 1.0F;
   public float glowScale = 1.0F;

   public void reset() {
      this.impulseCount = 0;
      this.analyticRingCount = 0;
      this.chromaScale = 1.0F;
      this.glowScale = 1.0F;
   }

   /** 向 GPU 2D Verlet 物理波场注入一个瞬态环形波源脉冲（仅在爆炸首帧调用一次即可激发持续自由传播行波）。 */
   public void addImpulse(Vec3 worldPos, float screenRadiusUv, float amplitude, float chromaPhase) {
      if (worldPos == null || amplitude <= 0.005F || this.impulseCount >= MAX_IMPULSES) {
         return;
      }
      int i = this.impulseCount++;
      this.impulseWorldPos[i] = worldPos;
      this.impulseRadius[i] = Math.max(0.015F, Math.min(0.18F, screenRadiusUv));
      this.impulseAmplitude[i] = Math.max(0.05F, Math.min(2.2F, amplitude));
      this.impulseChroma[i] = chromaPhase;
   }

   /** 提交一个持续扩张的解析引力波环（供 BALANCED 档零 FBO 优雅降级复用）。 */
   public void addAnalyticRing(Vec3 worldPos, float worldRadius, float strength, float progress01) {
      if (worldPos == null || strength <= 0.004F || worldRadius <= 0.05F || this.analyticRingCount >= MAX_ANALYTIC_RINGS) {
         return;
      }
      int i = this.analyticRingCount++;
      this.ringWorldPos[i] = worldPos;
      this.ringWorldRadius[i] = worldRadius;
      this.ringStrength[i] = Math.max(0.0F, Math.min(1.5F, strength));
      this.ringProgress[i] = Math.max(0.0F, Math.min(1.0F, progress01));
   }

   public boolean hasImpulses() {
      return this.impulseCount > 0;
   }

   public boolean hasAnalyticRings() {
      return this.analyticRingCount > 0;
   }
}
