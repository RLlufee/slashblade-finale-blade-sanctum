package qwq.qingyi.annihilationblade.client.mixin;

import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qwq.qingyi.annihilationblade.render_engine.EngineCameraShake;
import qwq.qingyi.annihilationblade.render_engine.EngineCutsceneBridge;

/**
 * 统一相机控制 Mixin（26.1.2 {@code alignWithEntity} + {@code calculateFov} 适配版）。
 * <p>
 * <ul>
 *   <li>过场导演机位激活时优先覆写世界位置、朝向与 {@code detached} 标志；</li>
 *   <li>叠加经 {@link EngineCameraShake} 汇总的星穹引擎、旧特效管线与夜龙震屏偏转及滚转角，并置位
 *       {@code matrixPropertiesDirty |= 3} 确保 26.1.2 缓存视图矩阵即时刷新；</li>
 *   <li>在 {@code calculateFov(F)F} 返回阶段应用导演焦距、呼吸 FOV 与冲击 FOV（不影响独立的手部 {@code calculateHudFov}）。</li>
 * </ul>
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow @Final private static Vector3f FORWARDS;
    @Shadow @Final private static Vector3f UP;
    @Shadow @Final private static Vector3f LEFT;

    @Shadow @Final private Vector3f forwards;
    @Shadow @Final private Vector3f up;
    @Shadow @Final private Vector3f left;
    @Shadow @Final private Quaternionf rotation;

    @Shadow private Level level;
    @Shadow private Entity entity;
    @Shadow private boolean detached;
    @Shadow private float xRot;
    @Shadow private float yRot;
    @Shadow private int matrixPropertiesDirty;

    @Shadow public abstract Vec3 position();
    @Shadow protected abstract void setPosition(Vec3 pos);
    @Shadow protected abstract void setRotation(float yRot, float xRot);

    @Unique
    private final float[] annihilationbladeex$angleScratch = new float[3];

    @Inject(method = "alignWithEntity(F)V", at = @At("TAIL"))
    private void annihilationbladeex$applyDirectorAndCameraShake(float partialTick, CallbackInfo ci) {
        if (EngineCutsceneBridge.isCameraActive() && this.level != null && this.entity != null) {
            EngineCutsceneBridge.CameraPose pose = EngineCutsceneBridge.computeCameraPose(
                    this.level, this.entity, this.position(), this.yRot, this.xRot, partialTick
            );
            if (pose != null) {
                this.detached = pose.detached();
                this.setPosition(pose.position());
                this.setRotation(pose.yawDeg(), pose.pitchDeg());
            }
        }

        if (!EngineCameraShake.sampleCameraAngles(partialTick, this.annihilationbladeex$angleScratch)) {
            return;
        }
        float yawDelta = this.annihilationbladeex$angleScratch[0];
        float pitchDelta = this.annihilationbladeex$angleScratch[1];
        float rollDelta = this.annihilationbladeex$angleScratch[2];
        if (Math.abs(yawDelta) > 1.0E-4F || Math.abs(pitchDelta) > 1.0E-4F) {
            this.setRotation(this.yRot + yawDelta, this.xRot + pitchDelta);
        }
        if (Math.abs(rollDelta) > 1.0E-4F) {
            this.rotation.rotateZ(rollDelta * Mth.DEG_TO_RAD);
            FORWARDS.rotate(this.rotation, this.forwards);
            UP.rotate(this.rotation, this.up);
            LEFT.rotate(this.rotation, this.left);
            this.matrixPropertiesDirty |= 3;
        }
    }

    @Inject(method = "calculateFov(F)F", at = @At("RETURN"), cancellable = true)
    private void annihilationbladeex$applyEngineFov(float partialTick, CallbackInfoReturnable<Float> cir) {
        float baseFov = cir.getReturnValueF();
        float adjusted = EngineCameraShake.computeFov(baseFov, partialTick);
        if (Math.abs(adjusted - baseFov) > 1.0E-4F) {
            cir.setReturnValue(adjusted);
        }
    }
}
