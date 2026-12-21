package qwq.qingyi.annihilationblade.client.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.render_engine.gl.CloudSuppression;

/**
 * 单职责客户端天空覆写 Mixin（26.1.2 {@code addSkyPass} 适配版）。
 * <p>
 * 仅在 SA 天空碎裂镜穹爆发期或镜面蓝图夹层激活且未开启光影包时取消原版天空 FrameGraph Pass，常态 O(1) 早退零开销。
 */
@Mixin(LevelRenderer.class)
public abstract class TerminusSkyOverrideMixin {
    @Inject(
            method = "addSkyPass(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void annihilationbladeex$suppressVanillaSkyDuringSpatialFracture(
            FrameGraphBuilder frameGraphBuilder,
            CameraRenderState cameraState,
            GpuBufferSlice skyFog,
            CallbackInfo ci
    ) {
        if (CloudSuppression.shouldSuppressVanillaSky()) {
            ci.cancel();
        }
    }
}
