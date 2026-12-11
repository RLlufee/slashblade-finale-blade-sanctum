package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.render_engine.EngineHookRegistry;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import mods.flammpfeil.slashblade.client.renderer.entity.SummonedSwordRenderer;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 原版拔刀剑全族幻影剑渲染器 {@link SummonedSwordRenderer} 多武器定向接管钩子（Step 3.7 → Step T0.1 泛化）。
 * <p>
 * 覆盖 {@link EntityAbstractSummonedSword} 及其全部 4 个派生类，委托 {@link EngineHookRegistry#tryInterceptSummonedSword}
 * 按已注册武器各自接管（例如无尽星空星海光幕棱晶剑、湮灭之刃 3D 黑曜紫晶幻影刃）；其余武器与第三方拔刀剑 100% 零影响。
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
      if (entity == null || !EnginePipeline.INSTANCE.active()) {
         return;
      }
      if (EngineHookRegistry.tryInterceptSummonedSword(entity, partialTicks)) {
         ci.cancel();
      }
   }
}
