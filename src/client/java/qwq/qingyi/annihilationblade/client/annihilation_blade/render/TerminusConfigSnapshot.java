package qwq.qingyi.annihilationblade.client.annihilation_blade.render;

import qwq.qingyi.annihilationblade.config.ModConfig;

/**
 * 湮灭之刃帧级不可变配置快照（MC 26.1.2 客户端适配版）。
 * <p>
 * 与 {@code EngineConfigSnapshot} 对齐，每 tick / 每帧入口原子读取一次 {@link ModConfig.TerminusEngine}，
 * 避免渲染热路径重复拆箱与单帧内配置撕裂。
 */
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
                t.bladeParallaxEnabled.getValue(),
                t.presenceEnabled.getValue(),
                clampFloat(t.presenceAlpha.getValue(), 0.0F, 1.0F, 1.0F),
                t.firstPersonGuardMode.getValue() != null ? t.firstPersonGuardMode.getValue() : ModConfig.FirstPersonGuardRingMode.REFINED,
                t.replaceVanillaSlashEffect.getValue(),
                t.replaceVanillaSummonedSword.getValue(),
                t.guiRelicHaloEnabled.getValue(),
                t.dynamicPhaseShiftEnabled.getValue(),
                t.customPoseMixinEnabled.getValue(),
                t.multiPortalRefractionEnabled.getValue(),
                t.worldSpatialSliceEnabled.getValue(),
                t.blueprintOverrideEnabled.getValue(),
                t.comboResonanceEnabled.getValue(),
                t.saCinematicMode.getValue() != null ? t.saCinematicMode.getValue() : ModConfig.TerminusSaCinematicMode.EPIC_HYBRID,
                clampFloat(t.saAftermathSeconds.getValue(), 0.0F, 60.0F, 30.0F),
                t.fractureInteriorEnabled.getValue(),
                t.tooltipStyle.getValue() != null ? t.tooltipStyle.getValue() : ModConfig.TerminusTooltipStyle.PRISM_LIQUID_GLASS,
                t.tooltipStickyPinEnabled.getValue()
        );
    }

    private static float clampFloat(double val, float min, float max, float fallback) {
        if (!Double.isFinite(val)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, (float) val));
    }
}
