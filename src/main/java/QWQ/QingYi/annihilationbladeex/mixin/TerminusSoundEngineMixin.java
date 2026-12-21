package QWQ.QingYi.annihilationbladeex.mixin;

import QWQ.QingYi.annihilationbladeex.render_engine.audio.AlChannelSourceAccessor;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.DimensionAcousticDirector;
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

/**
 * 声音引擎单职责客户端 Mixin：
 * 在 {@code play} 尾部通过音频线程标注声源豁免属性，在 {@code tick} 尾部投递音频线程任务平滑更新 OpenAL EFX 滤镜。
 */
@Mixin(SoundEngine.class)
public abstract class TerminusSoundEngineMixin {
   @Shadow
   @Final
   private ChannelAccess channelAccess;

   @Shadow
   @Final
   private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

   @Inject(method = "play", at = @At("TAIL"))
   private void annihilationbladeex$tagPlayedSoundChannel(SoundInstance sound, CallbackInfo ci) {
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
