package qwq.qingyi.annihilationblade.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;

/**
 * 第一人称武器专属拔刀 / 居合蓄力 / 斩击回弹姿态单职责客户端 Mixin（MC 26.1.2 {@link SubmitNodeCollector} 签名适配版）。
 * <p>
 * 挂载于 {@link ItemInHandRenderer#renderArmWithItem}，通过 {@link EngineHookRegistry#tryPushFirstPersonHandPose}
 * 按已注册武器路由；非目标武器或无活跃钩子时首行 O(1) 零分配短路，且严格对称维护 {@link PoseStack} 压栈/弹栈深度平衡。
 */
@Mixin(ItemInHandRenderer.class)
public abstract class TerminusFirstPersonHandMixin {
    @Unique
    private int annihilationbladeex$handPosePushDepth;

    @Inject(
            method = "renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
            at = @At("HEAD")
    )
    private void annihilationbladeex$pushFirstPersonWeaponPose(
            AbstractClientPlayer player,
            float partialTicks,
            float pitch,
            InteractionHand hand,
            float swingProgress,
            ItemStack stack,
            float equipProgress,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int combinedLight,
            CallbackInfo ci
    ) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        if (EngineHookRegistry.tryPushFirstPersonHandPose(player, partialTicks, hand, swingProgress, stack, equipProgress, poseStack)) {
            this.annihilationbladeex$handPosePushDepth++;
        }
    }

    @Inject(
            method = "renderArmWithItem(Lnet/minecraft/client/player/AbstractClientPlayer;FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V",
            at = @At("RETURN")
    )
    private void annihilationbladeex$popFirstPersonWeaponPose(
            AbstractClientPlayer player,
            float partialTicks,
            float pitch,
            InteractionHand hand,
            float swingProgress,
            ItemStack stack,
            float equipProgress,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int combinedLight,
            CallbackInfo ci
    ) {
        if (this.annihilationbladeex$handPosePushDepth > 0) {
            this.annihilationbladeex$handPosePushDepth--;
            poseStack.popPose();
        }
    }
}
