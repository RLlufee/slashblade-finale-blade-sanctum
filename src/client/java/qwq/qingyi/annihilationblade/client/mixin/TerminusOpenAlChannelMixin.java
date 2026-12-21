package qwq.qingyi.annihilationblade.client.mixin;

import com.mojang.blaze3d.audio.Channel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.render_engine.audio.AlChannelSourceAccessor;
import qwq.qingyi.annihilationblade.render_engine.audio.DimensionAcousticDirector;

/**
 * OpenAL 声道生命周期单职责客户端 Mixin：
 * 在音频线程自动挂载/卸载当前活跃 OpenAL 声源的硬件 EFX 滤镜，并提供内部源 ID 访问。
 */
@Mixin(Channel.class)
public abstract class TerminusOpenAlChannelMixin implements AlChannelSourceAccessor {
    @Shadow
    @Final
    private int source;

    @Override
    public int annihilationbladeex$getAlSourceId() {
        return this.source;
    }

    @Inject(method = "play", at = @At("HEAD"))
    private void annihilationbladeex$onChannelPlay(CallbackInfo ci) {
        DimensionAcousticDirector.onChannelPlay(this.source);
    }

    @Inject(method = "stop", at = @At("HEAD"))
    private void annihilationbladeex$onChannelStop(CallbackInfo ci) {
        DimensionAcousticDirector.onChannelStopOrDestroy(this.source);
    }

    @Inject(method = "destroy", at = @At("HEAD"))
    private void annihilationbladeex$onChannelDestroy(CallbackInfo ci) {
        DimensionAcousticDirector.onChannelStopOrDestroy(this.source);
    }
}
