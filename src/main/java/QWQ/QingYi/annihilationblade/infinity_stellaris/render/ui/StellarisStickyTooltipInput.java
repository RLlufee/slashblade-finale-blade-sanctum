package QWQ.QingYi.annihilationblade.infinity_stellaris.render.ui;

import javax.annotation.Nullable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中观测终端锁定态键鼠事件拦截与交互路由器（Step 9.2 自 {@link StellarisStickyTooltipController} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class StellarisStickyTooltipInput {
   private StellarisStickyTooltipInput() {
   }

   static boolean onMouseButtonPressed(
      StellarisStickyTooltipController ctrl,
      @Nullable Screen currentScreen,
      double mouseX,
      double mouseY,
      int button,
      boolean stickyEnabled,
      boolean liveBlackHoleAllowed
   ) {
      if (!stickyEnabled || currentScreen == null) {
         return false;
      }

      if (ctrl.phase == StellarisStickyTooltipController.PinPhase.CHARGING && button == 2 && ctrl.lockedGeometry != null && !ctrl.pinnedStack.isEmpty()) {
         ctrl.promoteToPinned(currentScreen, ctrl.pinnedStack, ctrl.pinnedTitle, ctrl.lockedGeometry, (int)mouseX, (int)mouseY);
         ctrl.markMouseButtonSuppressed(button);
         return true;
      }

      if (!ctrl.isPinned() || ctrl.lockedGeometry == null) {
         return false;
      }
      if (currentScreen != ctrl.boundScreen) {
         ctrl.reset();
         return false;
      }

      StellarisStickyTooltipController.PinnedGeometry g = ctrl.lockedGeometry;
      float mx = (float)mouseX;
      float my = (float)mouseY;
      boolean inGlass = StellarisTooltipMeteorSim.isInsideGlassBody(ctrl, g, mx, my, StellarisStickyTooltipController.GLASS_CLICK_PAD_GUI_PX);

      if (button == 1) {
         ctrl.unpin();
         ctrl.markMouseButtonSuppressed(button);
         return true;
      }

      if (!inGlass) {
         ctrl.unpin();
         return false;
      }

      ctrl.markMouseButtonSuppressed(button);
      if (button == 0) {
         if (g.blackHoleEnabled() && StellarisTooltipMeteorSim.isInsideBlackHolePod(ctrl, g, mx, my)) {
            if (liveBlackHoleAllowed) {
               ctrl.preferHandDrawnArt = !ctrl.preferHandDrawnArt;
            }
            ctrl.pushRipple(g.podCenterX(), g.podCenterY(), 0.98F);
            ctrl.starAngularImpulse = Math.min(2.2F, ctrl.starAngularImpulse + 1.25F);
            ctrl.pinFlash = Math.max(ctrl.pinFlash, 0.55F);
            return true;
         }
         if (StellarisTooltipShowcaseController.INSTANCE.tryHandleLawClick(mx, my, g, true, ctrl.showcaseCallback)) {
            return true;
         }
         ctrl.pushRipple(mx, my, 0.96F);
         ctrl.draggingGlass = true;
         ctrl.lastDragMouseX = mx;
         ctrl.lastDragMouseY = my;
         ctrl.lastDragStepNs = System.nanoTime();
         return true;
      }
      return true;
   }

   static boolean onMouseButtonReleased(
      StellarisStickyTooltipController ctrl,
      @Nullable Screen currentScreen,
      double mouseX,
      double mouseY,
      int button
   ) {
      if (button == 0) {
         ctrl.draggingGlass = false;
      }
      if (ctrl.consumeSuppressedMouseButton(button)) {
         return true;
      }
      if (!ctrl.isPinned() || ctrl.lockedGeometry == null || currentScreen == null || currentScreen != ctrl.boundScreen) {
         return false;
      }
      return StellarisTooltipMeteorSim.isInsideGlassBody(ctrl, ctrl.lockedGeometry, (float)mouseX, (float)mouseY, StellarisStickyTooltipController.GLASS_CLICK_PAD_GUI_PX);
   }

   static boolean onMouseDragged(
      StellarisStickyTooltipController ctrl,
      @Nullable Screen currentScreen,
      double mouseX,
      double mouseY,
      int button
   ) {
      if (ctrl.isMouseButtonSuppressed(button)) {
         return true;
      }
      if (!ctrl.isPinned() || ctrl.lockedGeometry == null || currentScreen == null || currentScreen != ctrl.boundScreen) {
         return false;
      }
      return StellarisTooltipMeteorSim.isInsideGlassBody(ctrl, ctrl.lockedGeometry, (float)mouseX, (float)mouseY, StellarisStickyTooltipController.GLASS_CLICK_PAD_GUI_PX);
   }

   static boolean onMouseScrolled(
      StellarisStickyTooltipController ctrl,
      @Nullable Screen currentScreen,
      double mouseX,
      double mouseY,
      double scrollDelta,
      boolean stickyEnabled
   ) {
      if (!stickyEnabled || !ctrl.isPinned() || currentScreen == null || currentScreen != ctrl.boundScreen) {
         return false;
      }
      StellarisStickyTooltipController.PinnedGeometry g = ctrl.lockedGeometry;
      if (g == null) {
         return false;
      }
      float mx = (float)mouseX;
      float my = (float)mouseY;
      if (g.blackHoleEnabled() && StellarisTooltipMeteorSim.isInsideBlackHolePod(ctrl, g, mx, my)) {
         float nextZoom = Mth.clamp(ctrl.targetPodZoom + (float)scrollDelta * 0.14F, 0.85F, 1.65F);
         if (Math.abs(nextZoom - ctrl.targetPodZoom) > 0.001F) {
            ctrl.targetPodZoom = nextZoom;
            ctrl.pushRipple(g.podCenterX(), g.podCenterY(), 0.34F);
         }
         return true;
      }
      return StellarisTooltipMeteorSim.isInsideGlassBody(ctrl, g, mx, my, StellarisStickyTooltipController.GLASS_CLICK_PAD_GUI_PX);
   }

   static boolean onKeyPressed(StellarisStickyTooltipController ctrl, int keyCode) {
      if (keyCode != 256) {
         return false;
      }
      if (ctrl.isPinned()) {
         ctrl.unpin();
         ctrl.suppressedEscRelease = true;
         return true;
      }
      if (ctrl.phase != StellarisStickyTooltipController.PinPhase.IDLE) {
         ctrl.unpin();
      }
      return false;
   }

   static boolean onKeyReleased(StellarisStickyTooltipController ctrl, int keyCode) {
      if (keyCode == 256 && ctrl.suppressedEscRelease) {
         ctrl.suppressedEscRelease = false;
         return true;
      }
      return false;
   }
}
