package QWQ.QingYi.annihilationbladeex.mixin;

import QWQ.QingYi.annihilationbladeex.render_engine.gl.HandCompat;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineCutsceneBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 旧版 Iris / Oculus（{@code net.coderbot.iris.pipeline.HandRenderer}）延迟绘手保护（{@code @Pseudo} 可选目标）。
 */
@Pseudo
@Mixin(targets = "net.coderbot.iris.pipeline.HandRenderer", remap = false)
public abstract class StellarisLegacyIrisHandMixin {
   @Inject(method = "isRenderingSolid", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
   private void annihilationbladeex$legacyLateHandSolid(CallbackInfoReturnable<Boolean> cir) {
      if (HandCompat.renderingLateHand) {
         cir.setReturnValue(true);
      }
   }

   @Inject(method = "isHandTranslucent", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
   private void annihilationbladeex$legacyLateHandTranslucent(CallbackInfoReturnable<Boolean> cir) {
      if (HandCompat.renderingLateHand) {
         cir.setReturnValue(false);
      }
   }

   @Inject(method = {"renderSolid", "renderTranslucent"}, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
   private void annihilationbladeex$legacyDeferEarlyHand(CallbackInfo ci) {
      if (EngineCutsceneBridge.shouldHideFirstPersonHand() || HandCompat.shouldDeferIrisHand()) {
         ci.cancel();
      }
   }
}
