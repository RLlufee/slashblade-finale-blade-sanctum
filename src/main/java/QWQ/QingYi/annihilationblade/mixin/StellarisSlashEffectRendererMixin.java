package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.render_engine.EngineHookRegistry;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import mods.flammpfeil.slashblade.client.renderer.entity.SlashEffectRenderer;
import mods.flammpfeil.slashblade.entity.EntitySlashEffect;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 原版拔刀剑 {@link SlashEffectRenderer} 多武器定向静默钩子（Step 3.6 → Step T0.1 泛化）。
 * <p>
 * 当现代渲染管线活跃且已注册的武器模块通过 {@link EngineHookRegistry#tryInterceptSlashEffect} 声明接管该斩击实体时，
 * 静默取消原版扁平贴图渲染；其余未接管武器及任意第三方拔刀剑 100% 零影响。
 */
@Mixin(value = SlashEffectRenderer.class, remap = false)
public abstract class StellarisSlashEffectRendererMixin {
   @Inject(
      method = "render(Lmods/flammpfeil/slashblade/entity/EntitySlashEffect;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
      at = @At("HEAD"),
      cancellable = true,
      remap = false
   )
   private void annihilationblade$suppressVanillaSlashForStellaris(
      EntitySlashEffect entity,
      float entityYaw,
      float partialTicks,
      PoseStack matrixStackIn,
      MultiBufferSource bufferIn,
      int packedLightIn,
      CallbackInfo ci
   ) {
      if (entity == null || !EnginePipeline.INSTANCE.active()) {
         return;
      }
      if (EngineHookRegistry.tryInterceptSlashEffect(entity)) {
         ci.cancel();
      }
   }
}
