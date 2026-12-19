package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.render_engine.gl.CloudSuppression;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Step T5 单职责客户端天空覆写 Mixin。
 * <p>
 * 仅在 SA「空间破碎·万象裂隙」天空碎裂镜穹爆发期或镜面蓝图夹层激活且未开启光影包时，
 * 屏蔽原版太阳/月亮与默认白昼天空盒防止穿帮；平时 {@link CloudSuppression#shouldSuppressVanillaSky()} O(1) 早退零开销。
 */
@Mixin(LevelRenderer.class)
public abstract class TerminusSkyOverrideMixin {
   @Inject(method = "renderSky", at = @At("HEAD"), cancellable = true)
   private void annihilationblade$suppressVanillaSkyDuringSpatialFracture(
      PoseStack poseStack, Matrix4f projectionMatrix, float partialTick, Camera camera, boolean isFoggy, Runnable skyFogSetup, CallbackInfo ci
   ) {
      if (CloudSuppression.shouldSuppressVanillaSky()) {
         ci.cancel();
      }
   }
}
