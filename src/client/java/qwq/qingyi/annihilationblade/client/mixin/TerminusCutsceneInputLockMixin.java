package qwq.qingyi.annihilationblade.client.mixin;

import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.render_engine.EngineCutsceneBridge;

/**
 * 单职责客户端过场移动输入锁定 Mixin（26.1.2 {@code KeyboardInput#tick()} 适配版）。
 * <p>
 * 仅当导演机位接管镜头且请求锁定移动时清零 {@code keyPresses} 与 {@code moveVector}，常态 O(1) 首行早退零开销。
 */
@Mixin(KeyboardInput.class)
public abstract class TerminusCutsceneInputLockMixin extends ClientInput {
    @Inject(method = "tick()V", at = @At("TAIL"))
    private void annihilationbladeex$lockMovementDuringDirectorCutscene(CallbackInfo ci) {
        if (!EngineCutsceneBridge.shouldLockMovementInput()) {
            return;
        }
        this.keyPresses = Input.EMPTY;
        this.moveVector = Vec2.ZERO;
    }
}
