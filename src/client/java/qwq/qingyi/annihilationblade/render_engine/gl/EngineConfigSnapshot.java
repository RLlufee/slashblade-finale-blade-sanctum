package qwq.qingyi.annihilationblade.render_engine.gl;

import qwq.qingyi.annihilationblade.config.ModConfig;

import javax.annotation.Nullable;

/**
 * 渲染引擎帧级不可变配置快照（Fabric 26.1.2 · ForgeConfigApiPort 数据源）。
 * <p>
 * 在每帧入口一次性将 {@link ModConfig.Client} 配置条目冻结为不可变 {@code record}，
 * 避免热路径重复查询 TOML 后端与配置界面修改期间造成的同帧状态撕裂。
 */
public record EngineConfigSnapshot(
        boolean rendererEnabled,
        boolean volumetricEnabled,
        boolean bloomEnabled,
        float bloomStrength,
        float screenFlash,
        float chromaticAberration,
        boolean withShaderPack,
        ModConfig.StellarisQualityPreset qualityPreset,
        boolean worldCaptureEnabled,
        boolean anamorphicStreaks,
        ModConfig.ImpactFrameMode impactFrames,
        float impactFrameIntensity,
        boolean fullImpactWarningAcknowledged,
        boolean audioSilencingEnabled,
        ModConfig.SaCinematicMode saCinematicMode,
        boolean bladeCosmicParallax,
        boolean auraEnabled,
        float auraAlpha,
        boolean gpuAdaptive,
        boolean disableHeavyPassesWithShaderPack,
        boolean irisDeferHandWithShaderPack,
        boolean relief3dEnabled,
        boolean firstPersonHandHdrBloom,
        ModConfig.FirstPersonGuardRingMode firstPersonGuardRingMode,
        boolean replaceVanillaSlashEffect,
        boolean guiRelicHaloEnabled,
        boolean dynamicPhaseShiftEnabled,
        boolean starSeaVeilEnabled,
        int starSeaVeilMaxPanels,
        boolean replaceVanillaSummonedSword,
        boolean celestialNebulaDomeEnabled,
        float saAftermathSeconds,
        float saCloudScarSeconds,
        boolean saCastBannerEnabled,
        boolean tooltipLiquidGlassEnabled,
        boolean tooltipBlackHolePreviewEnabled,
        ModConfig.TooltipVisualStyle tooltipVisualStyle,
        boolean tooltipStickyPinEnabled,
        float tooltipStickyChargeSeconds,
        boolean stringCutEntitySliceEnabled,
        boolean stringCutCameraRollEnabled,
        boolean blackHoleInteriorEnabled
) {
    public boolean usesLiquidGlassTooltip() {
        return this.tooltipLiquidGlassEnabled
                && this.tooltipVisualStyle != ModConfig.TooltipVisualStyle.CLASSIC_ASTRAL;
    }

    private static volatile EngineConfigSnapshot latest = captureNow();
    @Nullable
    private static volatile Boolean debugHandBloomOverride;
    @Nullable
    private static volatile ModConfig.FirstPersonGuardRingMode debugGuardModeOverride;

    public static EngineConfigSnapshot refresh() {
        EngineConfigSnapshot snap = captureNow();
        latest = snap;
        return snap;
    }

    public static EngineConfigSnapshot current() {
        return latest;
    }

    public static void setDebugHandBloomOverride(@Nullable Boolean override) {
        debugHandBloomOverride = override;
        refresh();
    }

    public static void setDebugGuardModeOverride(@Nullable ModConfig.FirstPersonGuardRingMode override) {
        debugGuardModeOverride = override;
        refresh();
    }

    @Nullable
    public static Boolean debugHandBloomOverride() {
        return debugHandBloomOverride;
    }

    @Nullable
    public static ModConfig.FirstPersonGuardRingMode debugGuardModeOverride() {
        return debugGuardModeOverride;
    }

    private static EngineConfigSnapshot captureNow() {
        ModConfig.ClientRenderer r = ModConfig.CLIENT.clientRenderer;
        ModConfig.StellarisEngine s = ModConfig.CLIENT.stellarisEngine;
        boolean handBloom = debugHandBloomOverride != null
                ? debugHandBloomOverride
                : s.firstPersonHandHdrBloom.getValue();
        ModConfig.FirstPersonGuardRingMode guardMode = debugGuardModeOverride != null
                ? debugGuardModeOverride
                : (s.firstPersonGuardRingMode.getValue() != null ? s.firstPersonGuardRingMode.getValue() : ModConfig.FirstPersonGuardRingMode.REFINED);

        return new EngineConfigSnapshot(
                r.enabled.getValue(),
                r.volumetric.getValue(),
                r.bloom.getValue(),
                clampFloat(r.bloomStrength.getValue(), 0.0F, 2.5F, 1.0F),
                clampFloat(r.screenFlash.getValue(), 0.0F, 1.0F, 1.0F),
                clampFloat(r.chromaticAberration.getValue(), 0.0F, 2.0F, 1.0F),
                r.withShaderPack.getValue(),
                s.qualityPreset.getValue() != null ? s.qualityPreset.getValue() : ModConfig.StellarisQualityPreset.CINEMATIC,
                s.worldCaptureEnabled.getValue(),
                s.anamorphicStreaks.getValue(),
                s.impactFrames.getValue() != null ? s.impactFrames.getValue() : ModConfig.ImpactFrameMode.SAFE,
                clampFloat(s.impactFrameIntensity.getValue(), 0.0F, 1.0F, 1.0F),
                s.fullImpactWarningAcknowledged.getValue(),
                s.audioSilencingEnabled.getValue(),
                s.saCinematicMode.getValue() != null ? s.saCinematicMode.getValue() : ModConfig.SaCinematicMode.EPIC_9S,
                s.bladeCosmicParallax.getValue(),
                s.auraEnabled.getValue(),
                clampFloat(s.auraAlpha.getValue(), 0.0F, 1.0F, 1.0F),
                s.gpuAdaptive.getValue(),
                s.disableHeavyPassesWithShaderPack.getValue(),
                s.irisDeferHandWithShaderPack.getValue(),
                s.relief3dEnabled.getValue(),
                handBloom,
                guardMode,
                s.replaceVanillaSlashEffect.getValue(),
                s.guiRelicHaloEnabled.getValue(),
                s.dynamicPhaseShiftEnabled.getValue(),
                s.starSeaVeilEnabled.getValue(),
                clampInt(s.starSeaVeilMaxPanels.getValue(), 0, 24, 0),
                s.replaceVanillaSummonedSword.getValue(),
                s.celestialNebulaDomeEnabled.getValue(),
                clampFloat(s.saAftermathSeconds.getValue(), 0.0F, 90.0F, 30.0F),
                clampFloat(s.saCloudScarSeconds.getValue(), 0.0F, 180.0F, 0.0F),
                s.saCastBannerEnabled.getValue(),
                s.tooltipLiquidGlassEnabled.getValue(),
                s.tooltipBlackHolePreviewEnabled.getValue(),
                s.tooltipVisualStyle.getValue() != null ? s.tooltipVisualStyle.getValue() : ModConfig.TooltipVisualStyle.LIQUID_GLASS_STAR_MAP,
                s.tooltipStickyPinEnabled.getValue(),
                clampFloat(s.tooltipStickyChargeSeconds.getValue(), 0.3F, 2.5F, 0.65F),
                s.stringCutEntitySliceEnabled.getValue(),
                s.stringCutCameraRollEnabled.getValue(),
                s.blackHoleInteriorEnabled.getValue()
        );
    }

    private static int clampInt(int val, int min, int max, int fallback) {
        return Math.max(min, Math.min(max, val));
    }

    private static float clampFloat(double val, float min, float max, float fallback) {
        if (!Double.isFinite(val)) {
            return fallback;
        }
        return Math.max(min, Math.min(max, (float) val));
    }
}
