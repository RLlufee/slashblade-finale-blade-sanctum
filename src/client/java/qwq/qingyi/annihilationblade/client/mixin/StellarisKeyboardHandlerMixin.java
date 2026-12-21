package qwq.qingyi.annihilationblade.client.mixin;

import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.render_engine.EngineCutsceneBridge;

/**
 * 星穹引擎 SA 导演过场专属 ESC 跳过拦截器（26.1.2 {@code keyPress(long, int, KeyEvent)} 适配版）。
 * <p>
 * 仅当导演过场活跃且未打开任何 GUI 时拦截 {@code ESC} 触发平滑跳过并吞掉暂停菜单；常态 100% 透传。
 */
@Mixin(KeyboardHandler.class)
public abstract class StellarisKeyboardHandlerMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(
            method = "keyPress(JILnet/minecraft/client/input/KeyEvent;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void annihilationbladeex$consumeEscToSkipCutscene(
            long windowPointer, int action, KeyEvent keyEvent, CallbackInfo ci
    ) {
        if (keyEvent.key() == GLFW.GLFW_KEY_ESCAPE
                && action == GLFW.GLFW_PRESS
                && this.minecraft.screen == null
                && EngineCutsceneBridge.tryConsumeEscSkip()) {
            ci.cancel();
        }
    }
}
