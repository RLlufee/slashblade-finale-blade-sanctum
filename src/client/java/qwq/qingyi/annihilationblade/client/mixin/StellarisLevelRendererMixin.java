package qwq.qingyi.annihilationblade.client.mixin;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.render_engine.gl.CloudSuppression;

/**
 * 星穹引擎云层抑制客户端最小 Mixin（26.1.2 {@code addCloudsPass} 字节码精确签名版）。
 * <p>
 * 仅在夺夜 / 撕裂云洞窗口内取消原版云层 FrameGraph Pass，常态 O(1) 首行早退零开销。
 */
@Mixin(LevelRenderer.class)
public abstract class StellarisLevelRendererMixin {
    @Inject(
            method = "addCloudsPass(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;Lnet/minecraft/client/CloudStatus;Lnet/minecraft/world/phys/Vec3;JFIFI)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void annihilationbladeex$suppressCloudsDuringStellarisNight(
            FrameGraphBuilder frameGraphBuilder,
            CloudStatus cloudStatus,
            Vec3 cameraPosition,
            long gameTime,
            float partialTicks,
            int cloudColor,
            float cloudHeight,
            int cloudRange,
            CallbackInfo ci
    ) {
        if (CloudSuppression.shouldSuppressVanillaClouds()) {
            ci.cancel();
        }
    }
}
