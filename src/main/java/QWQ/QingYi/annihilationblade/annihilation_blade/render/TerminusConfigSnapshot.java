package QWQ.QingYi.annihilationblade.annihilation_blade.render;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃 3.0 帧级不可变配置快照（Step T0.5）。
 * <p>
 * 与 {@code EngineConfigSnapshot} 对齐，每 tick / 每帧入口原子读取一次 {@link ModConfig.TerminusEngine}，
 * 避免渲染热路径重复拆箱与单帧内配置撕裂。
 */
@OnlyIn(Dist.CLIENT)
public record TerminusConfigSnapshot(
   boolean bladeParallaxEnabled,
   boolean presenceEnabled,
   float presenceAlpha,
   ModConfig.FirstPersonGuardRingMode firstPersonGuardMode,
   boolean replaceVanillaSlashEffect,
   boolean replaceVanillaSummonedSword,
   boolean guiRelicHaloEnabled,
   boolean dynamicPhaseShiftEnabled,
   boolean customPoseMixinEnabled,
   boolean multiPortalRefractionEnabled,
   boolean worldSpatialSliceEnabled,
   boolean blueprintOverrideEnabled,
   boolean comboResonanceEnabled,
   ModConfig.TerminusSaCinematicMode saCinematicMode,
   float saAftermathSeconds,
   boolean fractureInteriorEnabled,
   ModConfig.TerminusTooltipStyle tooltipStyle,
   boolean tooltipStickyPinEnabled
) {
   private static volatile TerminusConfigSnapshot latest = captureNow();

   /** 立即捕获最新不可变配置快照。 */
   public static TerminusConfigSnapshot refresh() {
      TerminusConfigSnapshot snap = captureNow();
      latest = snap;
      return snap;
   }

   /** 返回最近一次刷新的不可变配置快照（无锁、零分配）。 */
   public static TerminusConfigSnapshot current() {
      return latest;
   }

   /** 当前风格配置是否启用物理液态玻璃终焉终端。 */
   public boolean usesLiquidGlassTooltip() {
      return this.tooltipStyle != ModConfig.TerminusTooltipStyle.CLASSIC_VOID;
   }

   private static TerminusConfigSnapshot captureNow() {
      ModConfig.TerminusEngine t = ModConfig.CLIENT.terminusEngine;
      return new TerminusConfigSnapshot(
         Boolean.TRUE.equals(t.bladeParallaxEnabled.getValue()),
         Boolean.TRUE.equals(t.presenceEnabled.getValue()),
         clampFloat(t.presenceAlpha.getValue(), 0.0F, 1.0F, 1.0F),
         t.firstPersonGuardMode.getValue() != null ? t.firstPersonGuardMode.getValue() : ModConfig.FirstPersonGuardRingMode.REFINED,
         Boolean.TRUE.equals(t.replaceVanillaSlashEffect.getValue()),
         Boolean.TRUE.equals(t.replaceVanillaSummonedSword.getValue()),
         Boolean.TRUE.equals(t.guiRelicHaloEnabled.getValue()),
         Boolean.TRUE.equals(t.dynamicPhaseShiftEnabled.getValue()),
         Boolean.TRUE.equals(t.customPoseMixinEnabled.getValue()),
         Boolean.TRUE.equals(t.multiPortalRefractionEnabled.getValue()),
         Boolean.TRUE.equals(t.worldSpatialSliceEnabled.getValue()),
         Boolean.TRUE.equals(t.blueprintOverrideEnabled.getValue()),
         Boolean.TRUE.equals(t.comboResonanceEnabled.getValue()),
         t.saCinematicMode.getValue() != null ? t.saCinematicMode.getValue() : ModConfig.TerminusSaCinematicMode.EPIC_HYBRID,
         clampFloat(t.saAftermathSeconds.getValue(), 0.0F, 60.0F, 30.0F),
         Boolean.TRUE.equals(t.fractureInteriorEnabled.getValue()),
         t.tooltipStyle.getValue() != null ? t.tooltipStyle.getValue() : ModConfig.TerminusTooltipStyle.PRISM_LIQUID_GLASS,
         Boolean.TRUE.equals(t.tooltipStickyPinEnabled.getValue())
      );
   }

   private static float clampFloat(Double val, float min, float max, float fallback) {
      if (val == null || !Double.isFinite(val)) {
         return fallback;
      }
      return Math.max(min, Math.min(max, val.floatValue()));
   }
}
