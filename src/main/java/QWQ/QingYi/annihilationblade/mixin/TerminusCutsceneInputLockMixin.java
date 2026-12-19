package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.render_engine.EngineCutsceneBridge;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Step T5 单职责客户端过场移动输入锁定 Mixin。
 * <p>
 * 仅当电影导演机位接管镜头且请求锁定移动（{@link EngineCutsceneBridge#shouldLockMovementInput()}）时，
 * 在 {@code KeyboardInput#tick} 尾部清零 WASD/跳跃/潜行冲量，防止玩家误触移动键跑出双环魔导炮与特写构图；
 * 完全不拦截 {@code ESC} 跳过键或聊天输入，常态 O(1) 首行早退零开销。
 */
@Mixin(KeyboardInput.class)
public abstract class TerminusCutsceneInputLockMixin extends Input {
   @Inject(method = "tick", at = @At("TAIL"))
   private void annihilationblade$lockMovementDuringDirectorCutscene(boolean isSneaking, float sneakSpeedMultiplier, CallbackInfo ci) {
      if (!EngineCutsceneBridge.shouldLockMovementInput()) {
         return;
      }
      this.up = false;
      this.down = false;
      this.left = false;
      this.right = false;
      this.jumping = false;
      this.shiftKeyDown = false;
      this.forwardImpulse = 0.0F;
      this.leftImpulse = 0.0F;
   }
}
