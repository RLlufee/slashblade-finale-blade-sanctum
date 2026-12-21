package qwq.qingyi.annihilationblade.client.mixin;

import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.render_engine.EngineCutsceneBridge;

/**
 * 星穹导演相机接管期间的鼠标转头隔离 Mixin（26.1.2 {@code turnPlayer(double)} 适配版）。
 * <p>
 * 防止玩家无意晃动鼠标导致实景导演构图偏移或回场后视角猛然甩偏；{@code ESC} 跳过与退出完全不受阻塞。
 */
@Mixin(MouseHandler.class)
public abstract class StellarisMouseLockMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Inject(method = "turnPlayer(D)V", at = @At("HEAD"), cancellable = true)
    private void annihilationbladeex$lockMouseTurnDuringDirectorShot(double movementTime, CallbackInfo ci) {
        if (!EngineCutsceneBridge.shouldLockMouseLook()) {
            return;
        }
        this.accumulatedDX = 0.0;
        this.accumulatedDY = 0.0;
        ci.cancel();
    }
}
