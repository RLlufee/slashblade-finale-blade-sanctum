package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisCutsceneController;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 星穹引擎 Step 8.2：SA 2.4s 导演过场专属 ESC 跳过拦截器（单职责客户端 Mixin）。
 * <p>
 * 仅当导演过场处于活跃状态且当前未打开任何 GUI 界面（{@code minecraft.screen == null}）时，
 * 拦截按下 {@code ESC} 键以触发平滑跳过过场（画面黑丝绒退场 + 44.1kHz 逐采样无爆音音轨淡出），
 * 同时吞掉本次事件防止弹出原版暂停菜单；过场结束或非过场期 100% 透传原版暂停逻辑。
 */
@Mixin(KeyboardHandler.class)
public abstract class StellarisKeyboardHandlerMixin {
   @Shadow @Final private Minecraft minecraft;

   @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
   private void annihilationblade$consumeEscToSkipCutscene(
      long windowPointer, int key, int scanCode, int action, int modifiers, CallbackInfo ci
   ) {
      if (key == GLFW.GLFW_KEY_ESCAPE
         && action == GLFW.GLFW_PRESS
         && this.minecraft.screen == null
         && StellarisCutsceneController.INSTANCE.tryConsumeEscSkip()) {
         ci.cancel();
      }
   }
}
