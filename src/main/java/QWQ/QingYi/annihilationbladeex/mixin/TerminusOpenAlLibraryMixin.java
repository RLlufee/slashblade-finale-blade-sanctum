package QWQ.QingYi.annihilationbladeex.mixin;

import QWQ.QingYi.annihilationbladeex.render_engine.audio.DimensionAcousticDirector;
import com.mojang.blaze3d.audio.Library;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * OpenAL 上下文生命周期单职责客户端 Mixin：
 * 在音频设备初始化后探测并建立 {@code ALC_EXT_EFX} 硬件低通与空间混响句柄，在销毁上下文前安全回收。
 */
@Mixin(Library.class)
public abstract class TerminusOpenAlLibraryMixin {
   @Shadow
   private long currentDevice;

   @Inject(method = "init", at = @At("TAIL"))
   private void annihilationbladeex$initDimensionEfx(String deviceName, boolean hrtf, CallbackInfo ci) {
      DimensionAcousticDirector.onLibraryInit(this.currentDevice);
   }

   @Inject(method = "cleanup", at = @At("HEAD"))
   private void annihilationbladeex$cleanupDimensionEfx(CallbackInfo ci) {
      DimensionAcousticDirector.onLibraryCleanup();
   }
}
