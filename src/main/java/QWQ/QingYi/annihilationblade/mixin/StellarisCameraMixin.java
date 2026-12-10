package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisDirectorCamera;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Step 9.6：星穹双栖电影过场真 3D 导演相机 Mixin。
 * <p>
 * 仅在 SA 实景导演机位激活时覆写相机世界位置、朝向并强制开启 {@code detached = true}，
 * 让原版世界与光影包完整渲染出施法者本尊皮肤、手中无尽星空与背后三轴浑天仪×六翼；非过场零开销首行早退。
 */
@Mixin(Camera.class)
public abstract class StellarisCameraMixin {
   @Shadow private boolean detached;
   @Shadow private float yRot;
   @Shadow private float xRot;

   @Shadow public abstract Vec3 getPosition();
   @Shadow protected abstract void setPosition(Vec3 pos);
   @Shadow protected abstract void setRotation(float yRot, float xRot);

   @Inject(method = "setup", at = @At("TAIL"))
   private void annihilationblade$applyDirectorCameraPose(
      BlockGetter level, Entity entity, boolean detached, boolean thirdPersonReverse, float partialTick, CallbackInfo ci
   ) {
      if (!StellarisDirectorCamera.INSTANCE.isActive()) {
         return;
      }
      StellarisDirectorCamera.Pose pose = StellarisDirectorCamera.INSTANCE.computeCameraPose(
         level, entity, this.getPosition(), this.yRot, this.xRot, partialTick
      );
      if (pose == null) {
         return;
      }
      this.detached = pose.detached();
      this.setPosition(pose.position());
      this.setRotation(pose.yawDeg(), pose.pitchDeg());
   }
}
