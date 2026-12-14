package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import javax.annotation.Nullable;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

/**
 * 掌中终焉 6.0 · 粘滞 Tooltip 鼠标/滚轮/键盘输入与双轨拖拽处理器（0-GC 包内辅助）。
 * <p>
 * 由 {@link TerminusStickyTooltipController} 持有并委派：
 * <ul>
 *   <li>左键双轨手势分流（碎镜拖拽甩飞碰撞 vs 360° 轨道观星拖拽）、右键蓝图切换与观星刹停、中键瞬锁/唤回；</li>
 *   <li>滚轮对数平滑缩放、键盘快捷键（{@code E} / {@code Alt+E} / {@code H} / {@code Space} / {@code R} / {@code ESC}）与成对按键拦截。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusTooltipInputHandler {
   boolean onMouseButtonPressed(
      TerminusStickyTooltipController c,
      @Nullable Screen screen,
      double mouseX,
      double mouseY,
      int button,
      boolean stickyEnabled
   ) {
      // E 键闭幕演播期间：防强制等待，点击鼠标左/右键即可瞬时跳过落句并完成暂时禁用（成对吞掉抬起防误点背包或 JEI）
      if (c.singularityDismissActive) {
         if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT || button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (c.singularityDismissSec >= 0.22F) {
               c.swallowDirector.finishSingularityDismissToDisabled(c);
            }
            c.markMouseButtonSuppressed(button);
            return true;
         }
         return false;
      }
      if (!stickyEnabled || screen == null) {
         return false;
      }
      float mx = (float)mouseX;
      float my = (float)mouseY;

      // 中键任意时刻瞬锁 / 解锁（成对吞掉按与抬）；若处于 E 键暂时禁用态且悬停湮灭之刃，中键可一键重新唤醒黑洞！
      if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
         if (c.isDisabledBladeHoveredRecently(screen)) {
            c.setTemporarilyDisabled(false);
            c.markMouseButtonSuppressed(button);
            return true;
         }
         if (c.isPinned() && screen == c.ownerScreen) {
            c.unpin();
            c.markMouseButtonSuppressed(button);
            return true;
         }
         if (c.phase == TerminusStickyTooltipController.PinPhase.CHARGING && screen == c.ownerScreen && c.lockedGeometry != null && !c.pinnedStack.isEmpty()) {
            c.enterPinned(screen, c.pinnedStack, c.pinnedTitle, c.lockedGeometry);
            c.markMouseButtonSuppressed(button);
            return true;
         }
         return false;
      }

      if (!c.isPinned() || c.lockedGeometry == null) {
         return false;
      }
      if (screen != c.ownerScreen) {
         c.reset();
         return false;
      }

      TerminusStickyTooltipController.PinnedGeometry g = c.lockedGeometry;
      boolean inGazeOrCoast = c.pureGazeLocked || c.dragCoasting;
      TerminusTooltipShowcaseController.HitEntry uiHit = inGazeOrCoast ? null : TerminusTooltipShowcaseController.INSTANCE.hitTest(mx, my);
      boolean isControlBadge = uiHit != null
         && (uiHit.kind() == TerminusTooltipShowcaseController.HitKind.BLUEPRINT_TOGGLE
            || uiHit.kind() == TerminusTooltipShowcaseController.HitKind.GAZE_TOGGLE);
      TerminusShardField.Shard hitShardObj = (!inGazeOrCoast && !isControlBadge)
         ? TerminusShardField.INSTANCE.findInteractiveShardAt(mx - c.shakeOffsetX, my - c.shakeOffsetY, 4.0F)
         : null;
      boolean hitAnyShard = isControlBadge || uiHit != null || hitShardObj != null;
      boolean hoveringBpStructure = !inGazeOrCoast && TerminusBlueprintInspector.INSTANCE.isHoveringSpatialStructure();
      boolean inMainOrReadout = hitAnyShard || hoveringBpStructure
         || g.containsMain(mx - c.shakeOffsetX, my - c.shakeOffsetY, TerminusStickyTooltipController.PANEL_CLICK_PAD);
      TerminusStickyTooltipController.RingSample ringSample = c.cameraDynamics.sampleOuterRing(c, g, mx - c.shakeOffsetX, my - c.shakeOffsetY);
      boolean onOuterRing = !hitAnyShard && !hoveringBpStructure
         && c.ringAlphaScale > 0.25F && ringSample.distGuiPx() <= TerminusStickyTooltipController.RING_HIT_HALF_WIDTH_GUI_PX;

      // 右键：纯享观星或惯性滑行下立即刹停唤回面板；常规态在面板/外环/碎镜内扫描波切蓝图；外部直接解锁并放行！
      if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
         if (inGazeOrCoast) {
            c.pureGazeLocked = false;
            c.dragCoasting = false;
            c.postDragHoldSec = 0.0F;
            c.postCoastFreezeLeave = false;
            c.orbitYawVel *= 0.30F;
            c.orbitPitchVel *= 0.30F;
            c.markMouseButtonSuppressed(button);
            return true;
         }
         if (inMainOrReadout || onOuterRing) {
            c.toggleBlueprintMode();
            c.markMouseButtonSuppressed(button);
            return true;
         }
         c.unpin();
         return false;
      }

      // 左键双轨手势分流：
      //   1) 按在碎镜上 -> 位移超 6.5px 进入碎片拖拽/甩飞碰撞模式（绝不切观星），原地松手保留 SA/SE 法则点击；
      //   2) 按在中央黑洞空位、碎片缝隙或 360° 外环 -> 位移超 6.5px 自然无缝进入 360° 纯享观星模式！
      //   3) 按在交互区外部 -> 0ms 瞬解并透传给背包/JEI！
      if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
         if (!inGazeOrCoast && !inMainOrReadout && !onOuterRing) {
            c.unpin();
            return false;
         }
         if (c.leftDown) {
            c.markMouseButtonSuppressed(button);
            return true;
         }
         c.leftDown = true;
         c.draggingOrbit = false;
         c.draggingShardMode = false;
         c.pressedControlBadge = isControlBadge;
         c.pressedShard = hitShardObj;
         c.pressedDuringCoast = c.dragCoasting && !c.pureGazeLocked;
         c.pressedOnRing = !inGazeOrCoast && onOuterRing;
         c.pressRingAngleRad = ringSample.angleRad();
         c.pressOriginX = mx;
         c.pressOriginY = my;
         c.lastDragX = mx;
         c.lastDragY = my;
         c.smoothDragYawVel = 0.0F;
         c.smoothDragPitchVel = 0.0F;
         c.postCoastFreezeLeave = false;
         c.markMouseButtonSuppressed(button);
         return true;
      }

      // 其他鼠标侧键（如返回/前进键）一律不乱吞
      return false;
   }

   boolean onMouseButtonReleased(
      TerminusStickyTooltipController c,
      @Nullable Screen screen,
      double mouseX,
      double mouseY,
      int button
   ) {
      boolean wasSuppressed = c.consumeSuppressedMouseButton(button);
      if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
         return wasSuppressed;
      }
      if (!c.leftDown) {
         return wasSuppressed;
      }
      c.leftDown = false;
      boolean wasPressedOnRing = c.pressedOnRing;
      boolean wasPressedDuringCoast = c.pressedDuringCoast;
      boolean wasDraggingShard = c.draggingShardMode;
      TerminusShardField.Shard releasedShard = c.pressedShard;
      float ringAng = c.pressRingAngleRad;
      c.pressedOnRing = false;
      c.pressedDuringCoast = false;
      c.pressedControlBadge = false;
      c.pressedShard = null;
      c.draggingShardMode = false;
      float mx = (float)mouseX;
      float my = (float)mouseY;

      if (wasDraggingShard) {
         // 结束碎镜拖拽：注入甩出末速度在自由太空滑行碰撞（若落入中央黑洞视界核心则即刻吞噬！）
         TerminusShardField.INSTANCE.endDragShard(c);
         return true;
      }

      if (c.draggingOrbit) {
         // 结束 360° 轨道拖拽：注入甩动角动量并进入速度感知惯性滑行态，完整看完阻尼刹停后再优雅浮回面板
         c.draggingOrbit = false;
         c.orbitYawVel = Mth.clamp(c.smoothDragYawVel, -7.2F, 7.2F);
         c.orbitPitchVel = Mth.clamp(c.smoothDragPitchVel, -5.0F, 5.0F);
         c.dragCoasting = true;
         c.postDragHoldSec = 0.28F;
         c.postCoastFreezeLeave = false;
         return true;
      }

      if (!c.isPinned() || c.lockedGeometry == null || screen != c.ownerScreen) {
         return wasSuppressed;
      }

      // 纯享观星态下双击复位默认黄金构图
      if (c.pureGazeLocked) {
         if (c.clockSec - c.lastClickClock < 0.34F) {
            c.triggerCameraReset();
         }
         c.lastClickClock = c.clockSec;
         return true;
      }

      // 惯性滑行中途轻点左键（非续拖）：双击复位镜头，单击干脆提前刹停并唤回面板
      if (wasPressedDuringCoast) {
         if (c.clockSec - c.lastClickClock < 0.34F) {
            c.triggerCameraReset();
         } else {
            c.dragCoasting = false;
            c.postDragHoldSec = 0.0F;
            c.orbitYawVel *= 0.28F;
            c.orbitPitchVel *= 0.28F;
         }
         c.lastClickClock = c.clockSec;
         return true;
      }

      // 360° 外环单击（非拖拽）：激起双向对撞脉冲波 + 黑洞角动量 + 轻巧触感微震；双击复位视角与碎镜！
      if (wasPressedOnRing) {
         if (c.clockSec - c.lastClickClock < 0.34F) {
            c.triggerCameraReset();
            TerminusCausalField.INSTANCE.beginSoftClearAll();
            TerminusCausalHistory.INSTANCE.clear();
            TerminusBlueprintInspector.INSTANCE.clearPinnedFocus();
            TerminusShardField.INSTANCE.triggerReassembleAll(c);
         } else {
            c.ringPulseAge = 0.001F;
            c.ringPulseOriginAng = ringAng;
            c.pinFlash = Math.max(c.pinFlash, 0.48F);
            c.addShake(0.45F);
            c.orbitYawVel = Mth.clamp(c.orbitYawVel + (Mth.cos(ringAng) >= 0.0F ? 1.05F : -1.05F), -3.8F, 3.8F);
         }
         c.lastClickClock = c.clockSec;
         return true;
      }

      // 面板内单击命中检测（微标与 SA/SE 芯片）
      TerminusTooltipShowcaseController.HitEntry hit = TerminusTooltipShowcaseController.INSTANCE.hitTest(mx, my);
      if (hit != null) {
         if (hit.kind() == TerminusTooltipShowcaseController.HitKind.BLUEPRINT_TOGGLE) {
            c.toggleBlueprintMode();
            return true;
         }
         if (hit.kind() == TerminusTooltipShowcaseController.HitKind.GAZE_TOGGLE) {
            c.pureGazeLocked = !c.pureGazeLocked;
            c.dragCoasting = false;
            c.postDragHoldSec = 0.0F;
            c.pinFlash = 0.55F;
            return true;
         }
         if ((hit.kind() == TerminusTooltipShowcaseController.HitKind.SE || hit.kind() == TerminusTooltipShowcaseController.HitKind.SA)
            && hit.lawType() != TerminusTooltipShowcaseController.LawType.NONE) {
            if (hit.lawType() == TerminusTooltipShowcaseController.LawType.DANKONG) {
               // 单击「断空」碎镜芯片时，令斩击方向从该芯片直指黑洞奇点正心，保证全屏主斩线、视界断口与三维刀刃严格共线
               float bhCx = TerminusShardField.INSTANCE.centerX();
               float bhCy = TerminusShardField.INSTANCE.centerY();
               float dirX = bhCx - hit.centerX();
               float dirYGl = -(bhCy - hit.centerY());
               TerminusTooltipShowcaseController.INSTANCE.triggerLaw(hit.lawType(), hit.centerX(), hit.centerY(), dirX, dirYGl, c);
            } else {
               TerminusTooltipShowcaseController.INSTANCE.triggerLaw(hit.lawType(), hit.centerX(), hit.centerY(), c);
            }
            return true;
         }
      }

      // 单击普通碎镜/铭文碎镜：激发清脆晶体微光脉动
      if (releasedShard != null && releasedShard.active) {
         releasedShard.impactFlash = Math.max(releasedShard.impactFlash, 0.75F);
         releasedShard.tiltVelX += 2.2F;
         c.lastClickClock = c.clockSec;
         return true;
      }

      // T1.6-E 蓝图态单击断口/涡眼：轻锁或释放单线溯源焦点（双击仍无缝触发清场复位）
      boolean isDoubleClick = (c.clockSec - c.lastClickClock < 0.34F);
      if (!isDoubleClick && TerminusBlueprintInspector.INSTANCE.handleBlueprintClick(mx, my)) {
         c.pinFlash = Math.max(c.pinFlash, 0.24F);
         c.lastClickClock = c.clockSec;
         return true;
      }

      // 中央黑洞空位/空白处双击：平滑复位黑洞镜头 + 清除本次空间干涉 + 触发全部自由散落碎镜「引力重聚复原」！
      if (isDoubleClick) {
         c.triggerCameraReset();
         TerminusCausalField.INSTANCE.beginSoftClearAll();
         TerminusCausalHistory.INSTANCE.clear();
         TerminusBlueprintInspector.INSTANCE.clearPinnedFocus();
         TerminusShardField.INSTANCE.triggerReassembleAll(c);
      }
      c.lastClickClock = c.clockSec;
      return true;
   }

   boolean onMouseDragged(TerminusStickyTooltipController c, @Nullable Screen screen, double mouseX, double mouseY, int button) {
      if (c.isMouseButtonSuppressed(button)) {
         return true;
      }
      return c.leftDown && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && c.isPinned() && screen == c.ownerScreen;
   }

   boolean onMouseScrolled(
      TerminusStickyTooltipController c,
      @Nullable Screen screen,
      double mouseX,
      double mouseY,
      double delta,
      boolean stickyEnabled
   ) {
      if (c.singularityDismissActive) {
         return true;
      }
      if (!stickyEnabled || !c.isPinned() || screen != c.ownerScreen || c.lockedGeometry == null) {
         return false;
      }
      float mx = (float)mouseX;
      float my = (float)mouseY;
      boolean overTarget = c.pureGazeLocked
         || c.draggingOrbit
         || c.dragCoasting
         || c.cameraDynamics.isInsideInteractiveBody(c, c.lockedGeometry, mx, my, 24.0F, TerminusStickyTooltipController.RING_KEEP_HALF_WIDTH_GUI_PX);
      if (!overTarget) {
         return false;
      }
      c.resettingCamera = false;
      // 对数比例缩放：贴近视界微调细腻可控，拉远全景同样顺手
      float zoomFactor = (float)Math.pow(0.89, delta);
      c.targetCamDist = Mth.clamp(c.targetCamDist * zoomFactor, TerminusStickyTooltipController.MIN_CAM_DIST, TerminusStickyTooltipController.MAX_CAM_DIST);
      return true;
   }

   boolean onKeyPressed(TerminusStickyTooltipController c, @Nullable Screen screen, int keyCode) {
      // 创造模式搜索栏 / JEI 输入框打字期间绝不抢占键盘按键
      if (screen != null && screen.getFocused() instanceof EditBox edit && edit.canConsumeInput()) {
         return false;
      }

      // E 键奇点全吸闭幕演出进行中：按 ESC 或再次按 E（超过 0.18s 防连按误触）可直接跳过落句并立即完成暂时禁用，绝不误关背包
      if (c.singularityDismissActive) {
         if (keyCode == GLFW.GLFW_KEY_E) {
            if (c.singularityDismissSec >= 0.18F) {
               c.swallowDirector.finishSingularityDismissToDisabled(c);
            }
            c.suppressedERelease = true;
            return true;
         }
         if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            c.swallowDirector.finishSingularityDismissToDisabled(c);
            c.suppressedEscRelease = true;
            return true;
         }
         return false;
      }

      // 暂时禁用态下：悬停湮灭之刃时按 Alt + E 可随时主动唤醒特殊黑洞 Tooltip（普通 E 绝不拦截，完全不影响开关背包！）
      if (c.temporarilyDisabled) {
         if (keyCode == GLFW.GLFW_KEY_E && Screen.hasAltDown() && c.isDisabledBladeHoveredRecently(screen)) {
            c.setTemporarilyDisabled(false);
            c.suppressedERelease = true;
            return true;
         }
         return false;
      }

      if (c.isPinned() && (screen == null || screen == c.ownerScreen)) {
         // 锁定状态下按 E 键：启动「万象归墟 · 奇点全吸坍缩」闭幕演出，结束后暂时禁用特殊 Tooltip！
         if (keyCode == GLFW.GLFW_KEY_E) {
            c.swallowDirector.beginSingularityDismiss(c);
            c.suppressedERelease = true;
            return true;
         }
         if (keyCode == GLFW.GLFW_KEY_H || keyCode == GLFW.GLFW_KEY_SPACE) {
            if (c.dragCoasting && !c.pureGazeLocked) {
               c.pureGazeLocked = true;
               c.dragCoasting = false;
               c.postDragHoldSec = 0.0F;
            } else {
               c.pureGazeLocked = !c.pureGazeLocked;
               c.dragCoasting = false;
               c.postDragHoldSec = 0.0F;
            }
            c.pinFlash = 0.55F;
            return true;
         }
         if (keyCode == GLFW.GLFW_KEY_R) {
            c.triggerCameraReset();
            TerminusCausalField.INSTANCE.beginSoftClearAll();
            TerminusCausalHistory.INSTANCE.clear();
            TerminusBlueprintInspector.INSTANCE.clearPinnedFocus();
            TerminusShardField.INSTANCE.triggerReassembleAll(c);
            return true;
         }
         if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (c.pureGazeLocked || c.dragCoasting) {
               c.pureGazeLocked = false;
               c.dragCoasting = false;
               c.postDragHoldSec = 0.0F;
               c.postCoastFreezeLeave = false;
               c.orbitYawVel *= 0.25F;
               c.orbitPitchVel *= 0.25F;
            } else {
               c.unpin();
            }
            c.suppressedEscRelease = true;
            return true;
         }
      } else if (keyCode == GLFW.GLFW_KEY_ESCAPE && c.phase != TerminusStickyTooltipController.PinPhase.IDLE) {
         c.unpin();
      }
      return false;
   }

   boolean onKeyReleased(TerminusStickyTooltipController c, int keyCode) {
      if (keyCode == GLFW.GLFW_KEY_ESCAPE && c.suppressedEscRelease) {
         c.suppressedEscRelease = false;
         return true;
      }
      if (keyCode == GLFW.GLFW_KEY_E && c.suppressedERelease) {
         c.suppressedERelease = false;
         return true;
      }
      return false;
   }

   void finishLeftReleaseFallback(TerminusStickyTooltipController c) {
      c.leftDown = false;
      c.pressedOnRing = false;
      c.pressedDuringCoast = false;
      c.pressedControlBadge = false;
      c.pressedShard = null;
      if (c.draggingShardMode) {
         c.draggingShardMode = false;
         TerminusShardField.INSTANCE.endDragShard(c);
      }
      if (c.draggingOrbit) {
         c.draggingOrbit = false;
         c.orbitYawVel = Mth.clamp(c.smoothDragYawVel, -7.2F, 7.2F);
         c.orbitPitchVel = Mth.clamp(c.smoothDragPitchVel, -5.0F, 5.0F);
         c.dragCoasting = true;
         c.postDragHoldSec = 0.28F;
      }
      c.consumeSuppressedMouseButton(GLFW.GLFW_MOUSE_BUTTON_LEFT);
   }

   /** 步进碎镜拖拽手势：按住位移超 6.5px 即抓起碎镜进入自由太空拖拽/碰撞模式，绝不切观星！ */
   void stepShardDrag(TerminusStickyTooltipController c, float mx, float my) {
      TerminusShardField.Shard s = c.pressedShard;
      if (s == null || !s.active || s.swallowPhase == TerminusShardField.SwallowPhase.SWALLOWED
         || s.swallowPhase == TerminusShardField.SwallowPhase.EJECTING) {
         // 已被黑洞奇点夺走吞噬 -> 安全释放拖拽手势
         c.pressedShard = null;
         c.draggingShardMode = false;
         return;
      }
      if (!c.draggingShardMode) {
         float dxOrigin = mx - c.pressOriginX;
         float dyOrigin = my - c.pressOriginY;
         if (dxOrigin * dxOrigin + dyOrigin * dyOrigin >= TerminusStickyTooltipController.DRAG_START_DIST_SQ) {
            c.draggingShardMode = true;
            TerminusShardField.INSTANCE.beginDragShard(s, mx, my, c);
         }
         return;
      }
      TerminusShardField.INSTANCE.updateDragShardCursor(mx, my);
   }

   void stepOrbitDrag(TerminusStickyTooltipController c, float mx, float my, float dt) {
      float dxOrigin = mx - c.pressOriginX;
      float dyOrigin = my - c.pressOriginY;
      if (!c.draggingOrbit && (dxOrigin * dxOrigin + dyOrigin * dyOrigin >= TerminusStickyTooltipController.DRAG_START_DIST_SQ)) {
         c.draggingOrbit = true;
         c.resettingCamera = false;
         c.orbitYawVel = 0.0F;
         c.orbitPitchVel = 0.0F;
         c.targetOrbitYaw = c.orbitYaw;
         c.targetOrbitPitch = c.orbitPitch;
      }
      float dx = mx - c.lastDragX;
      float dy = my - c.lastDragY;
      c.lastDragX = mx;
      c.lastDragY = my;
      if (!c.draggingOrbit) {
         return;
      }
      float safeDt = Math.max(dt, 0.004F);
      float yawDelta = -dx * 0.0125F;
      float pitchDelta = dy * 0.0105F;
      c.targetOrbitYaw += yawDelta;
      c.targetOrbitPitch = Mth.clamp(c.targetOrbitPitch + pitchDelta, -1.32F, 1.32F);

      float instYawVel = Mth.clamp(yawDelta / safeDt, -8.5F, 8.5F);
      float instPitchVel = Mth.clamp(pitchDelta / safeDt, -6.0F, 6.0F);
      float ema = 1.0F - (float)Math.exp(-safeDt * 14.0);
      c.smoothDragYawVel = Mth.lerp(ema, c.smoothDragYawVel, instYawVel);
      c.smoothDragPitchVel = Mth.lerp(ema, c.smoothDragPitchVel, instPitchVel);
   }
}
