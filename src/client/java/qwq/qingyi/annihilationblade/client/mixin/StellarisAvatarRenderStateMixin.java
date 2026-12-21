package qwq.qingyi.annihilationblade.client.mixin;

import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.client.render.RenderStateKeys;
import qwq.qingyi.annihilationblade.render_engine.EngineCutsceneBridge;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;

/**
 * 26.1.2 玩家 {@link AvatarRenderer} 提取阶段挂接实体验证引用至 {@link AvatarRenderState}（常态零开销）。
 */
@Mixin(AvatarRenderer.class)
public abstract class StellarisAvatarRenderStateMixin {
    @Inject(
            method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL")
    )
    private void annihilationbladeex$attachEntityRefForPose(
            Avatar entity, AvatarRenderState state, float partialTick, CallbackInfo ci
    ) {
        if (state == null) {
            return;
        }
        if (EngineCutsceneBridge.isAnyCutsceneActive() || EngineHookRegistry.hasPlayerPoseHooks()) {
            state.setData(RenderStateKeys.AVATAR_ENTITY_REF, entity);
        } else {
            state.setData(RenderStateKeys.AVATAR_ENTITY_REF, null);
        }
    }
}
