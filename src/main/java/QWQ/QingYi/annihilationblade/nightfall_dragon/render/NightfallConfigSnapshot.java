package QWQ.QingYi.annihilationblade.nightfall_dragon.render;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.config.NightfallEngineConfig;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 永夜引擎（Nightfall Engine）客户端画质与渲染配置不可变快照。
 * <p>
 * 按帧或配置热更新时统一读取，避免在渲染热路径重复查询配置项。
 */
@OnlyIn(Dist.CLIENT)
public record NightfallConfigSnapshot(
   boolean rendererEnabled,
   ModConfig.StellarisQualityPreset qualityPreset,
   boolean firstPersonHandHdrBloom,
   float screenFlashScale,
   float bloomStrength,
   boolean tooltipStickyPinEnabled,
   boolean tooltipEnabled,
   boolean tooltipWingsEnabled,
   boolean tooltipShimmerEnabled,
   ModConfig.NightfallTooltipFontMode tooltipFontMode,
   boolean presenceEnabled,
   float presenceAlpha,
   boolean caveAutoFoldEnabled,
   boolean hideCapeInFinalForm,
   boolean otherPlayersSimplified,
   float firstPersonEdgeStrength,
   boolean ascensionRitualEnabled,
   boolean localEclipseEnabled
) {
   private static volatile NightfallConfigSnapshot current = createDefault();

   private static NightfallConfigSnapshot createDefault() {
      return new NightfallConfigSnapshot(
         true,
         ModConfig.StellarisQualityPreset.CINEMATIC,
         true,
         1.0F,
         1.0F,
         true,
         false,
         true,
         true,
         ModConfig.NightfallTooltipFontMode.KAI,
         true,
         1.0F,
         true,
         true,
         true,
         1.0F,
         true,
         true
      );
   }

   public static NightfallConfigSnapshot current() {
      return current;
   }

   public static void refresh() {
      EngineConfigSnapshot base = EngineConfigSnapshot.current();
      ModConfig.ClientTooltips tips = ModConfig.CLIENT.clientTooltips;
      NightfallEngineConfig nf = ModConfig.CLIENT.nightfallEngine;
      ModConfig.NightfallTooltipFontMode fontMode = tips.nightfallTooltipFontMode.getValue();
      double alphaRaw = nf.presenceAlpha.getValue() != null ? nf.presenceAlpha.getValue() : 1.0D;
      double edgeRaw = nf.firstPersonEdgeStrength.getValue() != null ? nf.firstPersonEdgeStrength.getValue() : 1.0D;
      current = new NightfallConfigSnapshot(
         base.rendererEnabled(),
         base.qualityPreset(),
         base.firstPersonHandHdrBloom(),
         base.screenFlash(),
         base.bloomStrength(),
         base.tooltipStickyPinEnabled(),
         Boolean.TRUE.equals(tips.enableNightfallDragonRenderer.getValue()),
         Boolean.TRUE.equals(tips.nightfallTooltipWingsEnabled.getValue()),
         Boolean.TRUE.equals(tips.nightfallTooltipShimmerEnabled.getValue()),
         fontMode != null ? fontMode : ModConfig.NightfallTooltipFontMode.KAI,
         Boolean.TRUE.equals(nf.presenceEnabled.getValue()),
         (float)Math.max(0.0D, Math.min(1.0D, alphaRaw)),
         Boolean.TRUE.equals(nf.caveAutoFoldEnabled.getValue()),
         Boolean.TRUE.equals(nf.hideCapeInFinalForm.getValue()),
         Boolean.TRUE.equals(nf.otherPlayersSimplified.getValue()),
         (float)Math.max(0.0D, Math.min(1.5D, edgeRaw)),
         Boolean.TRUE.equals(nf.ascensionRitualEnabled.getValue()),
         Boolean.TRUE.equals(nf.localEclipseEnabled.getValue())
      );
   }
}
