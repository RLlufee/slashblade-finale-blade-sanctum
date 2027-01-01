package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence.NightfallPresenceController;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 魔龙夜陨三态展翼期隐藏原版披风客户端 Mixin。
 * <p>
 * 仅拦截 {@link CapeLayer} 的原版披风绘制，不影响鞘翅与其他武器。
 */
@Mixin(CapeLayer.class)
public final class NightfallCapeHideMixin {
   @Inject(
      method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/player/AbstractClientPlayer;FFFFFF)V",
      at = @At("HEAD"),
      cancellable = true
   )
   private void annihilationblade$hideCapeDuringNightfallFinalForm(
      PoseStack poseStack,
      MultiBufferSource buffer,
      int packedLight,
      AbstractClientPlayer player,
      float limbSwing,
      float limbSwingAmount,
      float partialTicks,
      float ageInTicks,
      float netHeadYaw,
      float headPitch,
      CallbackInfo ci
   ) {
      if (NightfallPresenceController.shouldHideCape(player)) {
         ci.cancel();
      }
   }
}
