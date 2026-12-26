package QWQ.QingYi.annihilationblade.nightfall_dragon.render;

import QWQ.QingYi.annihilationblade.config.ModConfig;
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
   boolean tooltipStickyPinEnabled
) {
   private static volatile NightfallConfigSnapshot current = createDefault();

   private static NightfallConfigSnapshot createDefault() {
      return new NightfallConfigSnapshot(
         true,
         ModConfig.StellarisQualityPreset.CINEMATIC,
         true,
         1.0F,
         1.0F,
         true
      );
   }

   public static NightfallConfigSnapshot current() {
      return current;
   }

   public static void refresh() {
      EngineConfigSnapshot base = EngineConfigSnapshot.current();
      current = new NightfallConfigSnapshot(
         base.rendererEnabled(),
         base.qualityPreset(),
         base.firstPersonHandHdrBloom(),
         base.screenFlash(),
         base.bloomStrength(),
         base.tooltipStickyPinEnabled()
      );
   }
}
