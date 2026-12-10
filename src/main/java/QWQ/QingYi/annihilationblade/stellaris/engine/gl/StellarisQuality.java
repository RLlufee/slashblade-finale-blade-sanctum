package QWQ.QingYi.annihilationblade.stellaris.engine.gl;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import QWQ.QingYi.annihilationblade.stellaris.engine.capture.StellarisRuneCache;
/**
 * 星穹引擎 4 档画质规格表与 GPU 耗时自适应降档状态机（Step 2 升级：2D Binet RK4 步数标定 + 0.85 面积迟滞防临界闪烁）。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisQuality {
   public record Spec(
      ModConfig.StellarisQualityPreset preset,
      int blackHoleSteps,
      int diskSubSamples,
      float heavyScaleMin,
      float heavyScaleMax,
      int captureFaceSize,
      int captureRadius,
      int captureFacesPerFrame,
      boolean captureEntities,
      int godRaySteps,
      boolean fullResGodRays,
      int auroraLayers,
      int maxParticles,
      int reliefSteps,
      int runeCacheSize,
      int veilSteps,
      float veilScaleMin,
      float veilScaleMax,
      int veilMaxPanels,
      int domeSteps,
      int lightningSteps,
      int dustSteps,
      int craterSteps,
      int curvatureMaxWells,
      int curvatureDetailTier,
      int verletRippleWidth,
      int maxWormholeLenses,
      int cloudHoleSteps,
      boolean cloudCheckerboard,
      float frameBudgetMs
   ) {
      public boolean heavyEnabled() {
         return this.preset != ModConfig.StellarisQualityPreset.FALLBACK;
      }

      /** 计算综合当前画质档与用户配置覆写后的星海光幕活跃面数软上限。 */
      public int effectiveVeilMaxPanels(int configuredOverride) {
         if (this.veilSteps <= 0 || this.veilMaxPanels <= 0) {
            return 0;
         }
         return configuredOverride > 0 ? Math.max(1, Math.min(24, configuredOverride)) : this.veilMaxPanels;
      }
   }

   public static final Spec FALLBACK = new Spec(
      ModConfig.StellarisQualityPreset.FALLBACK, 0, 0, 0.50F, 0.50F, 0, 0, 0, false, 0, false, 0, 512, 0, StellarisRuneCache.SIZE_CINEMATIC,
      0, 0.50F, 0.50F, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, false, 3.0F
   );
   public static final Spec BALANCED = new Spec(
      ModConfig.StellarisQualityPreset.BALANCED, 64, 10, 0.60F, 0.60F, 256, 64, 1, false, 12, false, 14, 2048, 56, StellarisRuneCache.SIZE_CINEMATIC,
      5, 0.50F, 0.50F, 5, 8, 24, 8, 8, 4, 1, 0, 2, 12, false, 6.0F
   );
   public static final Spec CINEMATIC = new Spec(
      ModConfig.StellarisQualityPreset.CINEMATIC, 96, 16, 0.60F, 1.00F, 384, 88, 1, true, 24, false, 24, 8192, 84, StellarisRuneCache.SIZE_CINEMATIC,
      6, 0.58F, 0.72F, 8, 12, 36, 12, 12, 8, 2, 224, 4, 20, true, 8.5F
   );
   public static final Spec ULTIMATE = new Spec(
      ModConfig.StellarisQualityPreset.ULTIMATE, 128, 24, 1.00F, 1.00F, 512, 112, 2, true, 40, true, 32, 16384, 112, StellarisRuneCache.SIZE_ULTIMATE,
      8, 0.75F, 0.75F, 12, 16, 48, 16, 16, 8, 3, 320, 4, 32, true, 11.5F
   );

   private static final float[] SCALE_LADDER = new float[]{0.60F, 0.72F, 0.85F, 1.00F};
   /** 动态分辨率升降面积迟滞系数（0.85）：要求目标像素面积有 >= 17.6% 余量才允许升档，杜绝临界点反复闪烁。 */
   public static final float AREA_HYSTERESIS = 0.85F;
   private static final int OVER_BUDGET_FRAMES = 30;
   private static final int UNDER_BUDGET_FRAMES = 120;
   private static final int SCALE_STEP_FRAMES = 18;
   private static final int LOCK_TICKS = 100;
   private static final int SCALE_COOLDOWN_TICKS = 36;

   private ModConfig.StellarisQualityPreset debugOverride;
   private int adaptiveDropLevels;
   private int overBudgetStreak;
   private int underBudgetStreak;
   private int scaleOverStreak;
   private int scaleUnderStreak;
   private int downgradeLockTicks;
   private int scaleCooldownTicks;
   private int scaleLadderIdx = 2; // 默认 0.85x

   public static Spec of(ModConfig.StellarisQualityPreset preset) {
      if (preset == null) {
         return CINEMATIC;
      }
      return switch (preset) {
         case FALLBACK -> FALLBACK;
         case BALANCED -> BALANCED;
         case CINEMATIC -> CINEMATIC;
         case ULTIMATE -> ULTIMATE;
      };
   }

   public ModConfig.StellarisQualityPreset configuredPreset() {
      if (this.debugOverride != null) {
         return this.debugOverride;
      }
      return StellarisConfigSnapshot.current().qualityPreset();
   }

   public Spec effectiveSpec() {
      ModConfig.StellarisQualityPreset base = this.configuredPreset();
      if (!StellarisConfigSnapshot.current().gpuAdaptive() || this.adaptiveDropLevels <= 0) {
         return of(base);
      }
      int ordinal = Math.max(0, base.ordinal() - this.adaptiveDropLevels);
      ModConfig.StellarisQualityPreset[] values = ModConfig.StellarisQualityPreset.values();
      return of(values[Math.min(ordinal, values.length - 1)]);
   }

   /** 返回本帧重型 MRT / 3D 浮雕 Pass 的离散动态分辨率缩放比例（0.60 ~ 1.00）。 */
   public float currentHeavyScale() {
      Spec spec = this.effectiveSpec();
      if (spec.heavyScaleMin >= spec.heavyScaleMax - 1.0E-4F) {
         return spec.heavyScaleMax;
      }
      float chosen = SCALE_LADDER[Math.max(0, Math.min(SCALE_LADDER.length - 1, this.scaleLadderIdx))];
      return Math.max(spec.heavyScaleMin, Math.min(spec.heavyScaleMax, chosen));
   }

   /** 返回本帧立体体积星海光幕体积层的离散动态分辨率缩放比例（BALANCED 0.50 / CINEMATIC 0.58~0.72 / ULTIMATE 0.75；繁星/星系/骨架仍全分辨率）。 */
   public float currentVeilScale() {
      Spec spec = this.effectiveSpec();
      if (spec.veilScaleMin >= spec.veilScaleMax - 1.0E-4F) {
         return spec.veilScaleMax;
      }
      float chosen = SCALE_LADDER[Math.max(0, Math.min(SCALE_LADDER.length - 1, this.scaleLadderIdx))];
      return Math.max(spec.veilScaleMin, Math.min(spec.veilScaleMax, chosen));
   }

   public int adaptiveDropLevels() {
      return this.adaptiveDropLevels;
   }

   public void setDebugOverride(ModConfig.StellarisQualityPreset preset) {
      this.debugOverride = preset;
      this.resetAdaptive();
   }

   public void resetAdaptive() {
      this.adaptiveDropLevels = 0;
      this.overBudgetStreak = 0;
      this.underBudgetStreak = 0;
      this.scaleOverStreak = 0;
      this.scaleUnderStreak = 0;
      this.downgradeLockTicks = 0;
      this.scaleCooldownTicks = 0;
      this.scaleLadderIdx = 2;
   }

   public void tick() {
      if (this.downgradeLockTicks > 0) {
         this.downgradeLockTicks--;
      }
      if (this.scaleCooldownTicks > 0) {
         this.scaleCooldownTicks--;
      }
   }

   /** 兼容旧单参调用（默认按全可扩展与 1080p 视口面积计算迟滞）。 */
   public void recordFrameGpuMs(float totalMs) {
      this.recordFrameGpuMs(totalMs, totalMs, 1920, 1080);
   }

   /** 兼容三参调用（默认按全耗时参与分辨率缩放外推）。 */
   public void recordFrameGpuMs(float totalMs, int viewportW, int viewportH) {
      this.recordFrameGpuMs(totalMs, totalMs, viewportW, viewportH);
   }

   /** 基于 GPU 毫秒耗时（拆分固定成本与可缩放 pass）与 0.85 面积迟滞更新动态分辨率阶梯与自适应档位。 */
   public void recordFrameGpuMs(float totalMs, float scalableMs, int viewportW, int viewportH) {
      if (!StellarisConfigSnapshot.current().gpuAdaptive() || totalMs <= 0.01F || !Float.isFinite(totalMs)) {
         return;
      }
      Spec spec = this.effectiveSpec();
      float budget = spec.frameBudgetMs;
      float cleanScalable = (Float.isFinite(scalableMs) && scalableMs >= 0.0F) ? Math.min(totalMs, scalableMs) : totalMs;
      float fixedMs = Math.max(0.0F, totalMs - cleanScalable);

      if (spec.heavyScaleMax > spec.heavyScaleMin + 0.01F && this.scaleCooldownTicks <= 0) {
         float curScale = this.currentHeavyScale();
         double curArea = Math.max(1.0, (double)viewportW * curScale * (double)viewportH * curScale);

         if (totalMs > budget * 0.90F) {
            this.scaleOverStreak++;
            this.scaleUnderStreak = 0;
            if (this.scaleOverStreak >= SCALE_STEP_FRAMES && this.scaleLadderIdx > 0) {
               this.scaleLadderIdx--;
               this.scaleOverStreak = 0;
               this.scaleCooldownTicks = SCALE_COOLDOWN_TICKS;
            }
         } else if (this.scaleLadderIdx < SCALE_LADDER.length - 1) {
            float nextScale = Math.min(spec.heavyScaleMax, SCALE_LADDER[this.scaleLadderIdx + 1]);
            if (nextScale > curScale + 1.0E-4F) {
               double nextArea = Math.max(1.0, (double)viewportW * nextScale * (double)viewportH * nextScale);
               float areaRatio = (float)(nextArea / curArea);
               // 0.85 面积迟滞约束：仅将可变分辨率 pass 耗时按像素面积比例外推，严格低于 budget * AREA_HYSTERESIS 才累计升档
               float projectedMs = fixedMs + cleanScalable * areaRatio;
               if (projectedMs < budget * AREA_HYSTERESIS) {
                  this.scaleUnderStreak++;
                  this.scaleOverStreak = 0;
                  if (this.scaleUnderStreak >= SCALE_STEP_FRAMES * 3) {
                     this.scaleLadderIdx++;
                     this.scaleUnderStreak = 0;
                     this.scaleCooldownTicks = SCALE_COOLDOWN_TICKS;
                  }
               } else {
                  this.scaleOverStreak = Math.max(0, this.scaleOverStreak - 1);
                  this.scaleUnderStreak = Math.max(0, this.scaleUnderStreak - 1);
               }
            } else {
               this.scaleOverStreak = Math.max(0, this.scaleOverStreak - 1);
               this.scaleUnderStreak = 0;
            }
         } else {
            this.scaleOverStreak = Math.max(0, this.scaleOverStreak - 1);
            this.scaleUnderStreak = 0;
         }
      }

      if (totalMs > budget) {
         this.overBudgetStreak++;
         this.underBudgetStreak = 0;
         if (this.overBudgetStreak >= OVER_BUDGET_FRAMES && this.downgradeLockTicks <= 0) {
            int maxDrop = Math.max(0, this.configuredPreset().ordinal() - ModConfig.StellarisQualityPreset.BALANCED.ordinal());
            if (this.adaptiveDropLevels < maxDrop) {
               this.adaptiveDropLevels++;
               this.downgradeLockTicks = LOCK_TICKS;
               this.scaleLadderIdx = SCALE_LADDER.length - 1;
            }
            this.overBudgetStreak = 0;
         }
      } else if (totalMs < budget * 0.58F) {
         this.underBudgetStreak++;
         this.overBudgetStreak = 0;
         if (this.underBudgetStreak >= UNDER_BUDGET_FRAMES && this.downgradeLockTicks <= 0 && this.adaptiveDropLevels > 0) {
            this.adaptiveDropLevels--;
            this.underBudgetStreak = 0;
            this.scaleLadderIdx = 1;
         }
      } else {
         this.overBudgetStreak = Math.max(0, this.overBudgetStreak - 1);
         this.underBudgetStreak = 0;
      }
   }
}
