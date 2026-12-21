package qwq.qingyi.annihilationblade.client.mixin;

import com.mojang.blaze3d.audio.DeviceList;
import com.mojang.blaze3d.audio.Library;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.render_engine.audio.DimensionAcousticDirector;

/**
 * OpenAL 上下文生命周期单职责客户端 Mixin（26.1.2 三参数 init 适配）：
 * 在音频设备初始化后探测并建立 {@code ALC_EXT_EFX} 硬件低通与空间混响句柄，在销毁上下文前安全回收。
 */
@Mixin(Library.class)
public abstract class TerminusOpenAlLibraryMixin {
    @Shadow
    private long currentDevice;

    @Inject(method = "init", at = @At("TAIL"))
    private void annihilationbladeex$initDimensionEfx(String deviceName, DeviceList deviceList, boolean hrtf, CallbackInfo ci) {
        DimensionAcousticDirector.onLibraryInit(this.currentDevice);
    }

    @Inject(method = "cleanup", at = @At("HEAD"))
    private void annihilationbladeex$cleanupDimensionEfx(CallbackInfo ci) {
        DimensionAcousticDirector.onLibraryCleanup();
    }
}
