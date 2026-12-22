package qwq.qingyi.annihilationblade.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qwq.qingyi.annihilationblade.client.render.RenderStateKeys;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;
import qwq.qingyi.annihilationblade.render_engine.EngineManager;

/**
 * 26.1.2 实体原版渲染抑制（宇宙弦切实体剖分 / 热寂碎解 / 终焉解离）与因果定格姿态 Mixin。
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class StellarisStringSliceEntityMixin {
    @Unique
    private int abex$stasisPushDepth;

    @Inject(
            method = "extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;",
            at = @At("RETURN")
    )
    private <E extends Entity> void annihilationbladeex$extractSuppressionAndStasis(
            E entity, float partialTick, CallbackInfoReturnable<EntityRenderState> cir
    ) {
        EntityRenderState state = cir.getReturnValue();
        if (state == null || entity == null) {
            return;
        }
        int frameSeq = EngineManager.renderFrameSeq();
        if (!(entity instanceof Player) && EngineHookRegistry.isEntityRenderSuppressed(entity, frameSeq)) {
            state.setData(RenderStateKeys.ENTITY_SUPPRESSED, Boolean.TRUE);
            state.setData(RenderStateKeys.ENTITY_STASIS_REF, null);
        } else {
            state.setData(RenderStateKeys.ENTITY_SUPPRESSED, null);
            state.setData(
                    RenderStateKeys.ENTITY_STASIS_REF,
                    (!(entity instanceof Player) && EngineHookRegistry.hasEntityStasisHooks()) ? entity : null
            );
        }
    }

    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lnet/minecraft/client/renderer/state/level/CameraRenderState;DDDLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private <S extends EntityRenderState> void annihilationbladeex$onSubmitHead(
            S state,
            CameraRenderState cameraState,
            double x,
            double y,
            double z,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CallbackInfo ci
    ) {
        if (state == null) {
            return;
        }
        if (Boolean.TRUE.equals(state.getData(RenderStateKeys.ENTITY_SUPPRESSED))) {
            ci.cancel();
            return;
        }
        Entity entity = state.getData(RenderStateKeys.ENTITY_STASIS_REF);
        if (entity != null && EngineHookRegistry.tryPushEntityStasis(entity, EngineManager.renderFrameSeq(), poseStack)) {
            this.abex$stasisPushDepth++;
        }
    }

    @Inject(
            method = "submit(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lnet/minecraft/client/renderer/state/level/CameraRenderState;DDDLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;)V",
            at = @At("RETURN")
    )
    private <S extends EntityRenderState> void annihilationbladeex$onSubmitReturn(
            S state,
            CameraRenderState cameraState,
            double x,
            double y,
            double z,
            PoseStack poseStack,
            SubmitNodeCollector collector,
            CallbackInfo ci
    ) {
        if (this.abex$stasisPushDepth > 0) {
            this.abex$stasisPushDepth--;
            poseStack.popPose();
        }
    }
}
