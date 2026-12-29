package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.nightfall_dragon.client.NightfallTooltipEvents;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 魔龙夜陨 Tooltip 3.0 界面键盘前置路由（单职责客户端 Mixin）。
 * <p>
 * 在背包、容器或 JEI 悬停魔龙夜陨时抢先响应 Z（纯客户端形态预览）、Alt（轻钉选）与 ESC（优先解锁钉选），
 * 防止第三方界面热键抢占；聚焦任何输入框时放行不干扰打字。
 */
@Mixin(KeyboardHandler.class)
public abstract class NightfallTooltipInputMixin {
   @Shadow @Final private Minecraft minecraft;

   @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
   private void annihilationblade$routeNightfallTooltipKey(
      long windowPointer, int key, int scanCode, int action, int modifiers, CallbackInfo ci
   ) {
      if (this.minecraft.screen != null
         && NightfallTooltipEvents.tryConsumeKeyPress(this.minecraft.screen, key, action, modifiers)) {
         ci.cancel();
      }
   }
}
