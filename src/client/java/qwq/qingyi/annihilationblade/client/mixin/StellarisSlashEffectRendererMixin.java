package qwq.qingyi.annihilationblade.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import mods.flammpfeil.slashblade.client.renderer.entity.SlashEffectRenderer;
import mods.flammpfeil.slashblade.client.renderer.entity.state.SlashEffectRenderState;
import mods.flammpfeil.slashblade.entity.EntitySlashEffect;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.client.render.RenderStateKeys;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;

/**
 * 26.1.2 原版拔刀剑斩击光效实体（{@link EntitySlashEffect}）定向静默接管 Mixin（基于 Fabric {@code RenderStateDataKey}）。
 */
@Mixin(SlashEffectRenderer.class)
public abstract class StellarisSlashEffectRendererMixin<T extends EntitySlashEffect> {
    @Inject(
            method = "extractRenderState(Lmods/flammpfeil/slashblade/entity/EntitySlashEffect;Lmods/flammpfeil/slashblade/client/renderer/entity/state/SlashEffectRenderState;F)V",
            at = @At("TAIL")
    )
    private void annihilationbladeex$extractInterceptFlag(T entity, SlashEffectRenderState state, float partialTick, CallbackInfo ci) {
        if (state != null) {
            boolean intercepted = EngineHookRegistry.tryInterceptSlashEffect(entity);
            state.setData(RenderStateKeys.SLASH_EFFECT_INTERCEPTED, intercepted ? Boolean.TRUE : null);
        }
    }

    @Inject(
            method = "submit(Lmods/flammpfeil/slashblade/client/renderer/entity/state/SlashEffectRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void annihilationbladeex$cancelInterceptedSlash(
            SlashEffectRenderState state,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CameraRenderState cameraState,
            CallbackInfo ci
    ) {
        if (state != null && Boolean.TRUE.equals(state.getData(RenderStateKeys.SLASH_EFFECT_INTERCEPTED))) {
            ci.cancel();
        }
    }
}
