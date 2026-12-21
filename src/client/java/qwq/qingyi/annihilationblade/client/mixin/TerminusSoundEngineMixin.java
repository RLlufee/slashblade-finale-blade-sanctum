package qwq.qingyi.annihilationblade.client.mixin;

import java.util.Map;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qwq.qingyi.annihilationblade.render_engine.audio.AlChannelSourceAccessor;
import qwq.qingyi.annihilationblade.render_engine.audio.AudioSilencer;
import qwq.qingyi.annihilationblade.render_engine.audio.DimensionAcousticDirector;

/**
 * 声音引擎单职责客户端 Mixin（26.1.2 Fabric 适配）：
 * <ul>
 *   <li>{@code play} HEAD：接入 {@link AudioSilencer#shouldSilence} 替代 NeoForge {@code PlaySoundEvent}，在静音/过场隔离期阻断外界杂音；</li>
 *   <li>{@code play} TAIL：通过音频线程标注声源豁免属性；</li>
 *   <li>{@code tick} TAIL：投递音频线程任务平滑更新 OpenAL EFX 硬件滤镜。</li>
 * </ul>
 */
@Mixin(SoundEngine.class)
public abstract class TerminusSoundEngineMixin {
    @Shadow
    @Final
    private ChannelAccess channelAccess;

    @Shadow
    @Final
    private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    @Inject(method = "play", at = @At("HEAD"), cancellable = true)
    private void annihilationbladeex$filterSilencedSound(
            SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir
    ) {
        if (AudioSilencer.shouldSilence(sound)) {
            cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
        }
    }

    @Inject(method = "play", at = @At("TAIL"))
    private void annihilationbladeex$tagPlayedSoundChannel(
            SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir
    ) {
        if (sound == null || !DimensionAcousticDirector.isEfxAvailable()) {
            return;
        }
        ChannelAccess.ChannelHandle handle = this.instanceToChannel.get(sound);
        if (handle != null) {
            handle.execute(channel -> {
                if (channel instanceof AlChannelSourceAccessor accessor) {
                    DimensionAcousticDirector.tagChannelProfile(accessor.annihilationbladeex$getAlSourceId(), sound);
                }
            });
        }
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void annihilationbladeex$tickDimensionEfx(boolean isPaused, CallbackInfo ci) {
        if (!DimensionAcousticDirector.isEfxAvailable()) {
            return;
        }
        this.channelAccess.executeOnChannels(stream -> DimensionAcousticDirector.updateOnAudioThread(isPaused));
    }
}
