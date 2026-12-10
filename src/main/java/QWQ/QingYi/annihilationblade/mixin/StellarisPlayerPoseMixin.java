package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisDirectorCamera;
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
 * Step 9.6：SA 剑主降世特写镜头施法者本尊姿态微调 Mixin。
 * <p>
 * 已实核 {@code SlashBlade_Resharped} {@code LayerMainBlade} 独立使用 {@code bladeholder.pmd} + VMD 骨骼驱动刀与鞘，
 * 因此本 Mixin 仅做与右臂拔刀 VMD 零冲突的威严仰望与左手引天接引微调，并严格同步外层皮肤部件防止脱层。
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
      if (!StellarisDirectorCamera.INSTANCE.isShowingCasterCloseUp(entity)) {
         return;
      }
      float w = StellarisDirectorCamera.INSTANCE.casterPoseWeight();
      if (w <= 0.005F) {
         return;
      }
      // 头部微微上仰望向天穹升空的浑天仪，左手舒展轻抬接引星穹，绝不干扰右臂拔刀剑 VMD 握持位置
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
