package QWQ.QingYi.annihilationbladeex.mixin;

import QWQ.QingYi.annihilationbladeex.render_engine.gl.CloudSuppression;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 星穹引擎云层抑制客户端最小 Mixin（1.21.1 签名适配版）。
 * <p>
 * 仅当星穹引擎处于夺夜 / 撕裂云洞窗口时取消原版云层绘制（原版云层开启 {@code depthMask(true)}，会污染天空深度判定）。
 * 平时 {@link CloudSuppression#shouldSuppressVanillaClouds} 为 {@code false}，零额外开销
 * 且兼容任意维度与其他天空渲染模组。
 */
@Mixin(LevelRenderer.class)
public abstract class StellarisLevelRendererMixin {
   @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
   private void annihilationbladeex$suppressCloudsDuringStellarisNight(
      PoseStack poseStack, Matrix4f frustumMatrix, Matrix4f projectionMatrix, float partialTick, double camX, double camY, double camZ, CallbackInfo ci
   ) {
      if (CloudSuppression.shouldSuppressVanillaClouds()) {
         ci.cancel();
      }
   }
}
