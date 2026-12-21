package qwq.qingyi.annihilationblade.client.mixin;

import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.client.render.RenderStateKeys;
import qwq.qingyi.annihilationblade.render_engine.EngineCutsceneBridge;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;

/**
 * 26.1.2 玩家 {@link PlayerModel#setupAnim(AvatarRenderState)} 导演特写与武器自定义骨骼姿态 Mixin。
 * <p>
 * MC 26.1.2 中 {@code jacket / leftSleeve / rightSleeve / leftPants / rightPants} 已是父骨骼子节点，自动随父节点旋转同步。
 */
@Mixin(PlayerModel.class)
public abstract class StellarisPlayerPoseMixin {
    @Inject(
            method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V",
            at = @At("TAIL")
    )
    private void annihilationbladeex$applyDirectorAndWeaponPoses(AvatarRenderState state, CallbackInfo ci) {
        if (state == null) {
            return;
        }
        LivingEntity entity = state.getData(RenderStateKeys.AVATAR_ENTITY_REF);
        if (entity == null) {
            return;
        }
        PlayerModel model = (PlayerModel) (Object) this;
        float weight = EngineCutsceneBridge.casterPoseWeight();
        if (weight > 0.005F && EngineCutsceneBridge.isShowingCasterCloseUp(entity)) {
            if (!EngineCutsceneBridge.applyCloseUpPose(entity, model, weight)) {
                // 引擎默认星穹仰天举刀过场姿态
                model.head.xRot = Mth.lerp(weight, model.head.xRot, -0.28F);
                model.rightArm.xRot = Mth.lerp(weight, model.rightArm.xRot, -2.55F);
                model.rightArm.yRot = Mth.lerp(weight, model.rightArm.yRot, -0.18F);
                model.rightArm.zRot = Mth.lerp(weight, model.rightArm.zRot, 0.24F);
                model.leftArm.xRot = Mth.lerp(weight, model.leftArm.xRot, -0.68F);
                model.leftArm.yRot = Mth.lerp(weight, model.leftArm.yRot, 0.42F);
                model.leftArm.zRot = Mth.lerp(weight, model.leftArm.zRot, -0.26F);
            }
            return;
        }

        EngineHookRegistry.applyPlayerPoses(
                entity,
                model,
                state.walkAnimationPos,
                state.walkAnimationSpeed,
                state.ageInTicks,
                state.yRot,
                state.xRot
        );
    }
}
