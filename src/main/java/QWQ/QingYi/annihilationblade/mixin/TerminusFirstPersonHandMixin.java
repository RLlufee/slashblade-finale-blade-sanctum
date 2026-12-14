package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.render_engine.EngineHookRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 第一人称武器专属拔刀 / 居合蓄力 / 斩击回弹姿态单职责客户端 Mixin（Step T2 · 能力 B5）。
 * <p>
 * 挂载于 {@link ItemInHandRenderer#renderArmWithItem}，通过 {@link EngineHookRegistry#tryPushFirstPersonHandPose}
 * 按已注册武器路由；非目标武器或无活跃钩子时首行 O(1) 零分配短路，且严格对称维护 {@link PoseStack} 压栈/弹栈平衡。
 */
@Mixin(ItemInHandRenderer.class)
public abstract class TerminusFirstPersonHandMixin {
   @Unique
   private int annihilationblade$handPosePushDepth;

   @Inject(
      method = "renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
      at = @At("HEAD")
   )
   private void annihilationblade$pushFirstPersonWeaponPose(
      AbstractClientPlayer player,
      float partialTicks,
      float pitch,
      InteractionHand hand,
      float swingProgress,
      ItemStack stack,
      float equipProgress,
      PoseStack poseStack,
      MultiBufferSource buffer,
      int combinedLight,
      CallbackInfo ci
   ) {
      if (stack == null || stack.isEmpty()) {
         return;
      }
      if (EngineHookRegistry.tryPushFirstPersonHandPose(player, partialTicks, hand, swingProgress, stack, equipProgress, poseStack)) {
         this.annihilationblade$handPosePushDepth++;
      }
   }

   @Inject(
      method = "renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
      at = @At("RETURN")
   )
   private void annihilationblade$popFirstPersonWeaponPose(
      AbstractClientPlayer player,
      float partialTicks,
      float pitch,
      InteractionHand hand,
      float swingProgress,
      ItemStack stack,
      float equipProgress,
      PoseStack poseStack,
      MultiBufferSource buffer,
      int combinedLight,
      CallbackInfo ci
   ) {
      if (this.annihilationblade$handPosePushDepth > 0) {
         this.annihilationblade$handPosePushDepth--;
         poseStack.popPose();
      }
   }
}
