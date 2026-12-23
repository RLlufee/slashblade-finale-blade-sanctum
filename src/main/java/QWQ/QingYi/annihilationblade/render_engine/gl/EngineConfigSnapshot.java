package QWQ.QingYi.annihilationblade.render_engine.gl;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import javax.annotation.Nullable;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 星穹渲染引擎帧级不可变配置快照（扩充版）。
 * <p>
 * 借鉴不可变配置快照思想：在每帧入口一次性将 Jupiter 配置条目读取并冻结为不可变 {@code record}，
 * 既避免渲染热路径每帧重复触发数十次 {@code ConfigEntry.getValue} 与自动拆箱
 * 又杜绝用户在配置 UI 敲击输入字符期间造成同一渲染帧前半段与后半段配置撕裂。
 */
@OnlyIn(Dist.CLIENT)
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
   ModConfig.SaCutsceneAudioMode saCutsceneAudioMode,
   float saCutsceneScoreVolume,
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
   /** 判断当前视觉风格与开关组合是否应启用物理液态玻璃底板。 */
   public boolean usesLiquidGlassTooltip() {
      return this.tooltipLiquidGlassEnabled
         && this.tooltipVisualStyle != ModConfig.TooltipVisualStyle.CLASSIC_ASTRAL;
   }
   private static volatile EngineConfigSnapshot latest = captureNow();
   @Nullable private static volatile Boolean debugHandBloomOverride;
   @Nullable private static volatile ModConfig.FirstPersonGuardRingMode debugGuardModeOverride;

   /** 立即从 ModConfig 捕获一份原子一致的最新快照并发布为最新帧快照。 */
   public static EngineConfigSnapshot refresh() {
      EngineConfigSnapshot snap = captureNow();
      latest = snap;
      return snap;
   }

   /** 返回最近一次刷新的不可变配置快照（无锁、零分配）。 */
   public static EngineConfigSnapshot current() {
      return latest;
   }

   /** 供 {@code /stellaris debug handbloom} 临时 A/B 切换第一人称真 Bloom（{@code null} 恢复配置文件）。 */
   public static void setDebugHandBloomOverride(@Nullable Boolean override) {
      debugHandBloomOverride = override;
      refresh();
   }

   /** 供 {@code /stellaris debug guard} 临时切换第一人称护手环模式（{@code null} 恢复配置文件）。 */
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
         : Boolean.TRUE.equals(s.firstPersonHandHdrBloom.getValue());
      ModConfig.FirstPersonGuardRingMode guardMode = debugGuardModeOverride != null
         ? debugGuardModeOverride
         : (s.firstPersonGuardRingMode.getValue() != null ? s.firstPersonGuardRingMode.getValue() : ModConfig.FirstPersonGuardRingMode.REFINED);

      return new EngineConfigSnapshot(
         Boolean.TRUE.equals(r.enabled.getValue()),
         Boolean.TRUE.equals(r.volumetric.getValue()),
         Boolean.TRUE.equals(r.bloom.getValue()),
         clampFloat(r.bloomStrength.getValue(), 0.0F, 2.5F, 1.0F),
         clampFloat(r.screenFlash.getValue(), 0.0F, 1.0F, 1.0F),
         clampFloat(r.chromaticAberration.getValue(), 0.0F, 2.0F, 1.0F),
         Boolean.TRUE.equals(r.withShaderPack.getValue()),
         s.qualityPreset.getValue() != null ? s.qualityPreset.getValue() : ModConfig.StellarisQualityPreset.CINEMATIC,
         Boolean.TRUE.equals(s.worldCaptureEnabled.getValue()),
         Boolean.TRUE.equals(s.anamorphicStreaks.getValue()),
         s.impactFrames.getValue() != null ? s.impactFrames.getValue() : ModConfig.ImpactFrameMode.SAFE,
         clampFloat(s.impactFrameIntensity.getValue(), 0.0F, 1.0F, 1.0F),
         Boolean.TRUE.equals(s.fullImpactWarningAcknowledged.getValue()),
         Boolean.TRUE.equals(s.audioSilencingEnabled.getValue()),
         s.saCinematicMode.getValue() != null ? s.saCinematicMode.getValue() : ModConfig.SaCinematicMode.EPIC_9S,
         s.saCutsceneAudioMode.getValue() != null ? s.saCutsceneAudioMode.getValue() : ModConfig.SaCutsceneAudioMode.CINEMATIC_SCORE,
         clampFloat(s.saCutsceneScoreVolume.getValue(), 0.0F, 1.0F, 0.70F),
         Boolean.TRUE.equals(s.bladeCosmicParallax.getValue()),
         Boolean.TRUE.equals(s.auraEnabled.getValue()),
         clampFloat(s.auraAlpha.getValue(), 0.0F, 1.0F, 1.0F),
         Boolean.TRUE.equals(s.gpuAdaptive.getValue()),
         Boolean.TRUE.equals(s.disableHeavyPassesWithShaderPack.getValue()),
         Boolean.TRUE.equals(s.irisDeferHandWithShaderPack.getValue()),
         Boolean.TRUE.equals(s.relief3dEnabled.getValue()),
         handBloom,
         guardMode,
         Boolean.TRUE.equals(s.replaceVanillaSlashEffect.getValue()),
         Boolean.TRUE.equals(s.guiRelicHaloEnabled.getValue()),
         Boolean.TRUE.equals(s.dynamicPhaseShiftEnabled.getValue()),
         Boolean.TRUE.equals(s.starSeaVeilEnabled.getValue()),
         clampInt(s.starSeaVeilMaxPanels.getValue(), 0, 24, 0),
         Boolean.TRUE.equals(s.replaceVanillaSummonedSword.getValue()),
         Boolean.TRUE.equals(s.celestialNebulaDomeEnabled.getValue()),
         clampFloat(s.saAftermathSeconds.getValue(), 0.0F, 90.0F, 30.0F),
         clampFloat(s.saCloudScarSeconds.getValue(), 0.0F, 180.0F, 0.0F),
         Boolean.TRUE.equals(s.saCastBannerEnabled.getValue()),
         Boolean.TRUE.equals(s.tooltipLiquidGlassEnabled.getValue()),
         Boolean.TRUE.equals(s.tooltipBlackHolePreviewEnabled.getValue()),
         s.tooltipVisualStyle.getValue() != null ? s.tooltipVisualStyle.getValue() : ModConfig.TooltipVisualStyle.LIQUID_GLASS_STAR_MAP,
         Boolean.TRUE.equals(s.tooltipStickyPinEnabled.getValue()),
         clampFloat(s.tooltipStickyChargeSeconds.getValue(), 0.3F, 2.5F, 0.65F),
         Boolean.TRUE.equals(s.stringCutEntitySliceEnabled.getValue()),
         Boolean.TRUE.equals(s.stringCutCameraRollEnabled.getValue()),
         Boolean.TRUE.equals(s.blackHoleInteriorEnabled.getValue())
      );
   }

   private static int clampInt(Integer val, int min, int max, int fallback) {
      if (val == null) {
         return fallback;
      }
      return Math.max(min, Math.min(max, val));
   }

   private static float clampFloat(Double val, float min, float max, float fallback) {
      if (val == null || !Double.isFinite(val)) {
         return fallback;
      }
      return Math.max(min, Math.min(max, val.floatValue()));
   }
}
