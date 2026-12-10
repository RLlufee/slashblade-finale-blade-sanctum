package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisDirectorCamera;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Step 9.6：星穹导演相机接管期间的鼠标转头隔离 Mixin。
 * <p>
 * 防止玩家无意晃动鼠标导致实景导演构图偏移或回场后第一人称视角猛然甩偏；{@code ESC} 跳过与退出完全不受阻塞。
 */
@Mixin(MouseHandler.class)
public abstract class StellarisMouseLockMixin {
   @Shadow private double accumulatedDX;
   @Shadow private double accumulatedDY;

   @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
   private void annihilationblade$lockMouseTurnDuringDirectorShot(CallbackInfo ci) {
      if (!StellarisDirectorCamera.INSTANCE.shouldLockMouseLook()) {
         return;
      }
      this.accumulatedDX = 0.0;
      this.accumulatedDY = 0.0;
      ci.cancel();
   }
}
