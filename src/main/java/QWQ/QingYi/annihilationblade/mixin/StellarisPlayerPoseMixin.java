package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.render_engine.EngineCutsceneBridge;
import QWQ.QingYi.annihilationblade.render_engine.EngineHookRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Step 9.6 → Step T0.1：多武器过场特写与自定义骨骼姿态 Mixin。
 * <p>
 * 优先保留过场导演特写姿态微调，随后派发 {@link EngineHookRegistry#applyPlayerPoses} 以支持
 * 各武器在日常拔刀、居合瞬闪、格挡偏折与大招起阵期间的专属骨骼演出，并严格同步外层皮肤部件防止脱层。
 */
@Mixin(PlayerModel.class)
public abstract class StellarisPlayerPoseMixin<T extends LivingEntity> extends HumanoidModel<T> {
   @Shadow @Final public ModelPart leftSleeve;
   @Shadow @Final public ModelPart rightSleeve;
   @Shadow @Final public ModelPart jacket;

   protected StellarisPlayerPoseMixin(ModelPart root) {
      super(root);
   }

   @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
   private void annihilationblade$applyCasterProloguePose(
      T entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci
   ) {
      if (EngineCutsceneBridge.isShowingCasterCloseUp(entity)) {
         float w = EngineCutsceneBridge.casterPoseWeight();
         if (w > 0.005F && !EngineCutsceneBridge.applyCloseUpPose(entity, (PlayerModel<?>)(Object)this, w)) {
            // 默认无尽星空特写姿态：头部微仰望向天穹浑天仪，左手舒展接引星穹，绝不干扰右臂拔刀剑 VMD 握持
            this.head.xRot = Mth.lerp(w, this.head.xRot, -0.26F);
            this.head.yRot = Mth.lerp(w * 0.65F, this.head.yRot, 0.08F);
            this.hat.copyFrom(this.head);

            this.leftArm.xRot = Mth.lerp(w, this.leftArm.xRot, -1.18F);
            this.leftArm.yRot = Mth.lerp(w, this.leftArm.yRot, 0.22F);
            this.leftArm.zRot = Mth.lerp(w, this.leftArm.zRot, -0.34F);
            this.leftSleeve.copyFrom(this.leftArm);
            this.rightSleeve.copyFrom(this.rightArm);
            this.jacket.copyFrom(this.body);
         }
      }
      EngineHookRegistry.applyPlayerPoses(
         entity, (PlayerModel<?>)(Object)this, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch
      );
   }
}
