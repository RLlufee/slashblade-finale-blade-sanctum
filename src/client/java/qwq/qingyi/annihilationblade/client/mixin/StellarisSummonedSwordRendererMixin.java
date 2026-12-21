package qwq.qingyi.annihilationblade.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import mods.flammpfeil.slashblade.client.renderer.entity.SummonedSwordRenderer;
import mods.flammpfeil.slashblade.client.renderer.entity.state.SummonedSwordRenderState;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.client.render.RenderStateKeys;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;

/**
 * 26.1.2 原版幻影剑（{@link EntityAbstractSummonedSword}）定向接管与星海光幕替换 Mixin（基于 Fabric {@code RenderStateDataKey}）。
 */
@Mixin(SummonedSwordRenderer.class)
public abstract class StellarisSummonedSwordRendererMixin<T extends EntityAbstractSummonedSword> {
    @Inject(
            method = "extractRenderState(Lmods/flammpfeil/slashblade/entity/EntityAbstractSummonedSword;Lmods/flammpfeil/slashblade/client/renderer/entity/state/SummonedSwordRenderState;F)V",
            at = @At("TAIL")
    )
    private void annihilationbladeex$extractInterceptFlag(T entity, SummonedSwordRenderState state, float partialTick, CallbackInfo ci) {
        if (state != null) {
            boolean intercepted = EngineHookRegistry.tryInterceptSummonedSword(entity, partialTick);
            state.setData(RenderStateKeys.SUMMONED_SWORD_INTERCEPTED, intercepted ? Boolean.TRUE : null);
        }
    }

    @Inject(
            method = "submit(Lmods/flammpfeil/slashblade/client/renderer/entity/state/SummonedSwordRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void annihilationbladeex$cancelInterceptedSword(
            SummonedSwordRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState,
            CallbackInfo ci
    ) {
        if (state != null && Boolean.TRUE.equals(state.getData(RenderStateKeys.SUMMONED_SWORD_INTERCEPTED))) {
            ci.cancel();
        }
    }
}
