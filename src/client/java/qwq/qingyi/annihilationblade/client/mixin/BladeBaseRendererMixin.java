package qwq.qingyi.annihilationblade.client.mixin;

import mods.flammpfeil.slashblade.client.renderer.special.BladeBaseRenderer;
import mods.flammpfeil.slashblade.client.renderer.special.state.BladeItemRenderState;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qwq.qingyi.annihilationblade.client.render.BladeItemRenderStateAccess;
import qwq.qingyi.annihilationblade.common.SpecialEffectSupport;
import qwq.qingyi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;

/**
 * 在 SlashBlade-Refabricated 26.1.2 统一构造 {@link BladeItemRenderState} 时（覆盖第一人称、第三人称、背鞘、掉落物、刀架与 GUI），
 * 为无尽星空与湮灭之刃打上精确身份标签与栈哈希。
 */
@Mixin(BladeBaseRenderer.class)
public abstract class BladeBaseRendererMixin {
    @Inject(method = "createBladeItemRenderState(Lnet/minecraft/world/item/ItemStack;)Lmods/flammpfeil/slashblade/client/renderer/special/state/BladeItemRenderState;", at = @At("RETURN"))
    private static void annihilationbladeex$tagBladeKind(ItemStack stack, CallbackInfoReturnable<BladeItemRenderState> cir) {
        BladeItemRenderState state = cir.getReturnValue();
        if (state == null || state == BladeItemRenderState.EMPTY || stack == null || stack.isEmpty()) {
            return;
        }
        BladeItemRenderStateAccess access = (BladeItemRenderStateAccess) (Object) state;
        if (InfinityStellarisItemSupport.isInfinityStellaris(stack)) {
            access.abex$setBladeKind(BladeItemRenderStateAccess.KIND_STELLARIS);
            access.abex$setStackIdentityHash(System.identityHashCode(stack));
        } else if (SpecialEffectSupport.isAnnihilationBlade(stack)) {
            access.abex$setBladeKind(BladeItemRenderStateAccess.KIND_TERMINUS);
            access.abex$setStackIdentityHash(System.identityHashCode(stack));
        } else {
            access.abex$setBladeKind(BladeItemRenderStateAccess.KIND_NONE);
            access.abex$setStackIdentityHash(0);
        }
    }
}
