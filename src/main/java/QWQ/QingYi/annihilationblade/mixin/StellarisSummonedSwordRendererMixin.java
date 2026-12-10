package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.fx.star_sea.StarSeaVeilManager;
import com.mojang.blaze3d.vertex.PoseStack;
import mods.flammpfeil.slashblade.client.renderer.entity.SummonedSwordRenderer;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 原版拔刀剑全族幻影剑渲染器 {@link SummonedSwordRenderer} 定向接管钩子（Step 3.7）。
 * <p>
 * 覆盖 {@link EntityAbstractSummonedSword} 及其全部 4 个派生类
 * （{@code EntityBlisteringSwords} / {@code EntityHeavyRainSwords} / {@code EntityStormSwords} / {@code EntitySpiralSwords}）。
 * 仅当归属「无尽星空」（含发射后跨切槽 {@code entityId} 记忆）且星穹管线处于活跃态时：
 * <ol>
 *   <li>0 帧延迟上报平滑插值位姿与飞行态给 {@link StarSeaVeilManager}，实时编织立体星海银河拱桥；</li>
 *   <li>若 {@code replaceVanillaSummonedSword=true} 且棱晶剑着色器就绪，则静默取消原版粗单色幻影剑网格，由星穹引擎统一渲染 3D 星渊蓝宝石棱晶幻影剑。</li>
 * </ol>
 * 其余 4 把刀与任意第三方拔刀剑 100% 零影响。
 */
@Mixin(value = SummonedSwordRenderer.class, remap = false)
public abstract class StellarisSummonedSwordRendererMixin {
   @Inject(
      method = "render(Lmods/flammpfeil/slashblade/entity/EntityAbstractSummonedSword;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
      at = @At("HEAD"),
      cancellable = true,
      remap = false
   )
   private void annihilationblade$upgradeStellarisSummonedSword(
      EntityAbstractSummonedSword entity,
      float entityYaw,
      float partialTicks,
      PoseStack matrixStack,
      MultiBufferSource bufferIn,
      int packedLightIn,
      CallbackInfo ci
   ) {
      if (entity == null || !StellarisPipeline.INSTANCE.active()) {
         return;
      }
      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      if (!cfg.starSeaVeilEnabled() && !cfg.replaceVanillaSummonedSword()) {
         return;
      }
      if (!StarSeaVeilManager.INSTANCE.isStellarisOwnedSword(entity)) {
         return;
      }
      StarSeaVeilManager.INSTANCE.onSummonedSwordRender(entity, partialTicks);
      if (cfg.replaceVanillaSummonedSword() && StellarisShaders.veilSwordReady()) {
         StarSeaVeilManager.INSTANCE.recordVanillaSwordIntercepted();
         ci.cancel();
      }
   }
}
