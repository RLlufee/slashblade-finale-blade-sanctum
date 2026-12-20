package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

/**
 * 交互式黑洞碎镜 Tooltip · 360° 球面轨道相机物理、环境阻尼动力学、蓝图扫描波与保持区/外环解析几何求解器（0-GC 包内辅助）。
 * <p>
 * 由 {@link TerminusStickyTooltipController} 持有并委派：
 * <ul>
 *   <li>推进悬停视差、360° 球面轨道相机阻尼滑行与动态压弯、震屏收敛、面板/外环隐板时序与蓝图扫描波；</li>
 *   <li>提供与 {@code ab_tooltip_blackhole.fsh} 1:1 对齐的 360° 外环解析距离采样、互动区包含测试与安全三角形走廊判定。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusTooltipCameraDynamics {
   boolean shouldSuppressOtherTooltip(
      TerminusStickyTooltipController c,
      @Nullable Screen screen,
      int mouseX,
      int mouseY
   ) {
      if (!c.isPinned()) {
         return false;
      }
      if (screen == null || screen != c.ownerScreen) {
         c.reset();
         return false;
      }
      TerminusStickyTooltipController.PinnedGeometry g = c.lockedGeometry;
      if (g == null) {
         c.unpin();
         return false;
      }
      if (c.draggingOrbit
         || c.draggingShardMode
         || c.pureGazeLocked
         || c.dragCoasting
         || c.postDragHoldSec > 0.0F
         || c.leftDown
         || TerminusShardField.INSTANCE.hasActivePhysicsInteraction()) {
         return true;
      }
      if (c.postCoastFreezeLeave) {
         float mdx = mouseX - c.postCoastMouseX;
         float mdy = mouseY - c.postCoastMouseY;
         if (mdx * mdx + mdy * mdy <= 14.0F * 14.0F) {
            return true;
         }
         c.postCoastFreezeLeave = false;
      }
      if (this.isInsideInteractiveBody(c, g, mouseX, mouseY, TerminusStickyTooltipController.PANEL_KEEP_PAD, TerminusStickyTooltipController.RING_KEEP_HALF_WIDTH_GUI_PX)
         || this.isInsideSourceZone(c, mouseX, mouseY)
         || this.isInTriangleCorridor(c, g, mouseX, mouseY)) {
         return true;
      }
      // 已明确移出保持区且指向相邻物品：立即解锁并放行新物品 Tooltip，彻底告别双提示重叠打架！
      c.unpin();
      return false;
   }

   boolean tickPinnedAndFadePost(
      TerminusStickyTooltipController c,
      Screen screen,
      int mouseX,
      int mouseY,
      float dt,
      boolean wasHovered,
      boolean wasOther
   ) {
      if (c.phase == TerminusStickyTooltipController.PinPhase.PINNED) {
         TerminusStickyTooltipController.PinnedGeometry g = c.lockedGeometry;
         if (g == null || c.pinnedStack.isEmpty()) {
            c.unpin();
         } else {
            c.advanceEnterTimeline(dt);

            // 失焦兜底检查：若 Alt+Tab 或系统吞掉左键抬起事件，立即安全释放拖拽态
            if (c.leftDown) {
               Minecraft mc = Minecraft.getInstance();
               boolean stillPressed = mc != null
                  && mc.getWindow() != null
                  && GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
               if (!stillPressed) {
                  c.inputHandler.finishLeftReleaseFallback(c);
               } else if (c.pressedShard != null) {
                  c.inputHandler.stepShardDrag(c, (float)mouseX, (float)mouseY);
               } else if (!c.pressedControlBadge) {
                  c.inputHandler.stepOrbitDrag(c, (float)mouseX, (float)mouseY, dt);
               }
            }

            this.advanceAmbientDynamics(c, dt, g, mouseX, mouseY, true);

            // 仅当碎镜可见且未处于观星/拖拽碎镜时才更新碎镜与外环悬停高亮
            boolean panelInteractive = c.panelOpacity > 0.25F
               && !c.draggingOrbit
               && !c.draggingShardMode
               && !c.dragCoasting
               && !c.pureGazeLocked;
            if (panelInteractive) {
               TerminusTooltipShowcaseController.INSTANCE.tick(dt, mouseX, mouseY, true, c);
               boolean hitAnyShard = TerminusTooltipShowcaseController.INSTANCE.hitTest(mouseX, mouseY) != null
                  || TerminusShardField.INSTANCE.findInteractiveShardAt(mouseX - c.shakeOffsetX, mouseY - c.shakeOffsetY, 4.0F) != null;
               if (!hitAnyShard && !TerminusBlueprintInspector.INSTANCE.isHoveringSpatialStructure() && c.ringAlphaScale > 0.25F) {
                  TerminusStickyTooltipController.RingSample rs = this.sampleOuterRing(c, g, mouseX - c.shakeOffsetX, mouseY - c.shakeOffsetY);
                  c.ringHoveredNow = rs.distGuiPx() <= TerminusStickyTooltipController.RING_HIT_HALF_WIDTH_GUI_PX;
                  if (c.ringHoveredNow) {
                     c.ringHoverAngleRad = rs.angleRad();
                  }
               } else {
                  c.ringHoveredNow = false;
               }
            } else {
               TerminusTooltipShowcaseController.INSTANCE.tick(dt, -9999.0F, -9999.0F, false, c);
               c.ringHoveredNow = false;
            }

            boolean inInteractive = this.isInsideInteractiveBody(c, g, mouseX, mouseY, TerminusStickyTooltipController.PANEL_KEEP_PAD, TerminusStickyTooltipController.RING_KEEP_HALF_WIDTH_GUI_PX);
            boolean inSource = this.isInsideSourceZone(c, mouseX, mouseY);
            boolean inCorridor = this.isInTriangleCorridor(c, g, mouseX, mouseY);

            if (inInteractive) {
               c.hasEnteredInteractive = true;
               c.postCoastFreezeLeave = false;
               c.leaveGraceTimer = 0.0F;
               return true;
            }
            if (c.pureGazeLocked
               || c.draggingOrbit
               || c.draggingShardMode
               || c.dragCoasting
               || c.leftDown
               || c.postDragHoldSec > 0.0F
               || inSource
               || inCorridor
               || TerminusShardField.INSTANCE.hasActivePhysicsInteraction()
               || TerminusTooltipShowcaseController.INSTANCE.snapshot().isLawActive()) {
               if (inSource) {
                  c.postCoastFreezeLeave = false;
               }
               c.leaveGraceTimer = 0.0F;
               return true;
            }
            // 惯性滑行刚停稳、面板刚浮回时，若玩家还没主动移动光标去别处，暂不误触发自动解锁
            if (c.postCoastFreezeLeave) {
               float mdx = mouseX - c.postCoastMouseX;
               float mdy = mouseY - c.postCoastMouseY;
               if (mdx * mdx + mdy * mdy <= 14.0F * 14.0F) {
                  c.leaveGraceTimer = 0.0F;
                  return true;
               }
               c.postCoastFreezeLeave = false;
            }

            // 未进入面板/外环前，若鼠标往背离面板的方向移走 -> 0ms 瞬解，绝不粘手！
            boolean shouldUnpinNow = false;
            if (!c.hasEnteredInteractive) {
               float dx = mouseX - c.sourceAnchorX;
               float dy = mouseY - c.sourceAnchorY;
               float toPx = g.centerX() - c.sourceAnchorX;
               float toPy = g.centerY() - c.sourceAnchorY;
               float dLen = Mth.sqrt(dx * dx + dy * dy);
               float tLen = Math.max(1.0F, Mth.sqrt(toPx * toPx + toPy * toPy));
               float dot = dLen > 1.0F ? ((dx * toPx + dy * toPy) / (dLen * tLen)) : 0.0F;
               if (dLen > 14.0F && dot < 0.20F) {
                  shouldUnpinNow = true;
               }
            }
            if (!shouldUnpinNow) {
               c.leaveGraceTimer += dt * (wasOther ? 2.4F : 1.0F);
               if (c.leaveGraceTimer >= TerminusStickyTooltipController.LEAVE_GRACE_SEC) {
                  shouldUnpinNow = true;
               }
            }
            if (!shouldUnpinNow) {
               return true;
            }
            // 解锁后落入下方独立平滑淡出流程
            c.unpin();
         }
      }

      // IDLE 态：若本帧正在悬停湮灭之刃（非粘滞模式），已由 RenderTooltipEvent.Pre 绘制完毕
      if (wasHovered) {
         return false;
      }

      // 独立平滑淡出态：鼠标移走或刚解锁，在 0.36s（划到相邻物品加速至 0.12s）内丝滑消散
      if (c.visibilityProgress > 0.002F
         && c.lastRenderedGeometry != null
         && !c.lastRenderedStack.isEmpty()
         && c.lastRenderedScreen == screen) {
         TerminusTooltipShowcaseController.INSTANCE.tick(dt, -9999.0F, -9999.0F, false, null);
         this.advanceAmbientDynamics(c, dt, c.lastRenderedGeometry, mouseX, mouseY, false);
         float fadeSec = wasOther ? TerminusStickyTooltipController.FAST_FADE_OUT_DURATION_SEC : TerminusStickyTooltipController.FADE_OUT_DURATION_SEC;
         c.visibilityProgress = Math.max(0.0F, c.visibilityProgress - dt / fadeSec);
         if (c.visibilityProgress > 0.002F) {
            return true;
         }
         c.visibilityProgress = 0.0F;
         c.chargeProgress = 0.0F;
         c.enterTimelineSec = 0.0F;
         c.act2BurstTriggered = false;
         c.lockExpand = 0.0F;
         c.pinFlash = 0.0F;
         c.ringHoverStrength = 0.0F;
         c.ringPulseAge = 0.0F;
         c.panelOpacity = 1.0F;
         c.ringAlphaScale = 1.0F;
         c.resetCameraImmediate();
         TerminusShardField.INSTANCE.resetDynamics();
         TerminusPoemDirector.INSTANCE.resetSession();
         TerminusCausalField.INSTANCE.resetSessionImmediate();
         TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
         TerminusCausalHistory.INSTANCE.clear();
         TerminusBlueprintInspector.INSTANCE.reset();
         c.clearFadeCache();
      } else if (c.lastRenderedGeometry != null) {
         c.visibilityProgress = 0.0F;
         c.chargeProgress = 0.0F;
         c.enterTimelineSec = 0.0F;
         c.act2BurstTriggered = false;
         TerminusShardField.INSTANCE.resetDynamics();
         TerminusPoemDirector.INSTANCE.resetSession();
         TerminusCausalField.INSTANCE.resetSessionImmediate();
         TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
         TerminusCausalHistory.INSTANCE.clear();
         TerminusBlueprintInspector.INSTANCE.reset();
         c.clearFadeCache();
      }
      return false;
   }

   void advanceAmbientDynamics(
      TerminusStickyTooltipController c,
      float dt,
      @Nullable TerminusStickyTooltipController.PinnedGeometry geom,
      int mouseX,
      int mouseY,
      boolean pinnedNow
   ) {
      this.updateHoverParallax(c, dt, geom, mouseX, mouseY);
      this.updateCameraPhysics(c, dt);
      this.updateBlueprintState(c, dt);
      TerminusCausalField.INSTANCE.tick(dt);
      TerminusResonanceField.INSTANCE.tick(dt);
      TerminusCausalHistory.INSTANCE.tickPulse(dt);

      if (c.pinFlash > 0.001F) {
         c.pinFlash *= (float)Math.exp(-dt * 4.2);
         if (c.pinFlash < 0.002F) {
            c.pinFlash = 0.0F;
         }
      }

      float targetLockExpand = pinnedNow ? 1.0F : 0.0F;
      float lockRate = pinnedNow ? 7.2F : 10.5F;
      c.lockExpand += (targetLockExpand - c.lockExpand) * (1.0F - (float)Math.exp(-dt * lockRate));
      if (Math.abs(targetLockExpand - c.lockExpand) < 0.002F) {
         c.lockExpand = targetLockExpand;
      }

      if (c.lockRecoil > 0.001F) {
         c.lockRecoil *= (float)Math.exp(-dt * 9.5);
         if (c.lockRecoil < 0.002F) {
            c.lockRecoil = 0.0F;
         }
      }

      // 克制高频阻尼微震屏（快速干脆收敛，静止时严格归 0 保证字体像素级锐利）
      if (c.shakeTrauma > 0.001F) {
         c.shakeTrauma *= (float)Math.exp(-dt * 14.5);
         if (c.shakeTrauma < 0.004F) {
            c.shakeTrauma = 0.0F;
            c.shakeOffsetX = 0.0F;
            c.shakeOffsetY = 0.0F;
         } else {
            c.shakePhase += dt * 68.0F;
            float amp = c.shakeTrauma * c.shakeTrauma * 3.8F;
            float sx = (Mth.sin(c.shakePhase) * 0.68F + Mth.cos(c.shakePhase * 1.73F + 1.1F) * 0.32F) * amp;
            float sy = (Mth.cos(c.shakePhase * 1.17F + 0.4F) * 0.68F + Mth.sin(c.shakePhase * 2.11F) * 0.32F) * amp;
            c.shakeOffsetX = Math.abs(sx) < 0.02F ? 0.0F : sx;
            c.shakeOffsetY = Math.abs(sy) < 0.02F ? 0.0F : sy;
         }
      } else {
         c.shakeOffsetX = 0.0F;
         c.shakeOffsetY = 0.0F;
      }

      float targetRingHover = (pinnedNow && c.ringHoveredNow && !c.draggingOrbit && !c.dragCoasting && !c.pureGazeLocked) ? 1.0F : 0.0F;
      c.ringHoverStrength += (targetRingHover - c.ringHoverStrength) * (1.0F - (float)Math.exp(-dt * 12.0));
      if (Math.abs(targetRingHover - c.ringHoverStrength) < 0.003F) {
         c.ringHoverStrength = targetRingHover;
      }

      if (c.ringPulseAge > 0.0F) {
         c.ringPulseAge += dt / TerminusStickyTooltipController.RING_PULSE_DURATION_SEC;
         if (c.ringPulseAge >= 1.0F) {
            c.ringPulseAge = 0.0F;
         }
      }

      // 角动量感知惯性滑行：松手后只要黑洞仍在明显惯性旋转或弹性追随，持续维持纯享观星直到优雅刹停！
      float angSpeed = Mth.sqrt(c.orbitYawVel * c.orbitYawVel + c.orbitPitchVel * c.orbitPitchVel);
      float lagYaw = Math.abs(c.targetOrbitYaw - c.orbitYaw);
      float lagPitch = Math.abs(c.targetOrbitPitch - c.orbitPitch);
      float followLag = Mth.sqrt(lagYaw * lagYaw + lagPitch * lagPitch);

      if (c.dragCoasting) {
         if (c.draggingOrbit) {
            c.postDragHoldSec = 0.28F;
         } else if (angSpeed > 0.055F || followLag > 0.015F) {
            c.postDragHoldSec = 0.26F;
         } else {
            c.postDragHoldSec = Math.max(0.0F, c.postDragHoldSec - dt);
            if (c.postDragHoldSec <= 0.0F) {
               c.dragCoasting = false;
               if (geom != null && !this.isInsideInteractiveBody(c, geom, mouseX, mouseY, TerminusStickyTooltipController.PANEL_KEEP_PAD, TerminusStickyTooltipController.RING_KEEP_HALF_WIDTH_GUI_PX)) {
                  c.postCoastFreezeLeave = true;
                  c.postCoastMouseX = mouseX;
                  c.postCoastMouseY = mouseY;
               }
            }
         }
      } else if (c.postDragHoldSec > 0.0F && !c.draggingOrbit) {
         c.postDragHoldSec = Math.max(0.0F, c.postDragHoldSec - dt);
      }

      // 观星/拖拽/惯性滑行隐板时序：外环衰减快于面板率先化光消散（彻底消除滞后感），唤回时外环略先聚拢引出面板
      boolean hidePanel = pinnedNow && (c.pureGazeLocked || c.draggingOrbit || c.dragCoasting || c.postDragHoldSec > 0.0F);
      float targetPanelAlpha = hidePanel ? 0.0F : 1.0F;
      float targetRingScale = hidePanel ? 0.0F : 1.0F;
      float panelFadeSpeed = hidePanel ? 10.5F : 6.4F;
      float ringFadeSpeed = hidePanel ? 21.0F : 7.8F;
      float kPanel = 1.0F - (float)Math.exp(-dt * panelFadeSpeed);
      float kRing = 1.0F - (float)Math.exp(-dt * ringFadeSpeed);
      c.panelOpacity = Mth.lerp(kPanel, c.panelOpacity, targetPanelAlpha);
      if (Math.abs(c.panelOpacity - targetPanelAlpha) < 0.004F) {
         c.panelOpacity = targetPanelAlpha;
      }
      c.ringAlphaScale = Mth.lerp(kRing, c.ringAlphaScale, targetRingScale);
      if (Math.abs(c.ringAlphaScale - targetRingScale) < 0.004F) {
         c.ringAlphaScale = targetRingScale;
      }
   }

   private void updateHoverParallax(
      TerminusStickyTooltipController c,
      float dt,
      @Nullable TerminusStickyTooltipController.PinnedGeometry geom,
      int mouseX,
      int mouseY
   ) {
      if (geom == null || c.draggingOrbit || c.dragCoasting || c.pureGazeLocked) {
         float decay = 1.0F - (float)Math.exp(-dt * 6.0);
         c.hoverParallaxYaw = Mth.lerp(decay, c.hoverParallaxYaw, 0.0F);
         c.hoverParallaxPitch = Mth.lerp(decay, c.hoverParallaxPitch, 0.0F);
         return;
      }
      float nx = Mth.clamp((mouseX - geom.centerX()) / Math.max(geom.mainW() * 0.75F, 120.0F), -1.0F, 1.0F);
      float ny = Mth.clamp((mouseY - geom.centerY()) / Math.max(geom.mainH() * 0.75F, 110.0F), -1.0F, 1.0F);
      float targetYaw = nx * 0.095F;
      float targetPitch = -ny * 0.065F;
      float blend = 1.0F - (float)Math.exp(-dt * 5.5);
      c.hoverParallaxYaw = Mth.lerp(blend, c.hoverParallaxYaw, targetYaw);
      c.hoverParallaxPitch = Mth.lerp(blend, c.hoverParallaxPitch, targetPitch);
   }

   private void updateCameraPhysics(TerminusStickyTooltipController c, float dt) {
      if (c.resettingCamera) {
         float k = 1.0F - (float)Math.exp(-dt * 7.5);
         float diffYaw = Mth.wrapDegrees((TerminusStickyTooltipController.DEFAULT_ORBIT_YAW - c.orbitYaw) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
         c.orbitYaw += diffYaw * k;
         c.orbitPitch = Mth.lerp(k, c.orbitPitch, TerminusStickyTooltipController.DEFAULT_ORBIT_PITCH);
         c.targetOrbitYaw = c.orbitYaw;
         c.targetOrbitPitch = c.orbitPitch;
         c.targetCamDist = Mth.lerp(k, c.targetCamDist, TerminusStickyTooltipController.DEFAULT_CAM_DIST);
         c.orbitYawVel *= (float)Math.exp(-dt * 10.0);
         c.orbitPitchVel *= (float)Math.exp(-dt * 10.0);
         if (Math.abs(diffYaw) < 0.003F && Math.abs(c.orbitPitch - TerminusStickyTooltipController.DEFAULT_ORBIT_PITCH) < 0.003F
            && Math.abs(c.targetCamDist - TerminusStickyTooltipController.DEFAULT_CAM_DIST) < 0.02F) {
            c.orbitYaw = TerminusStickyTooltipController.DEFAULT_ORBIT_YAW;
            c.orbitPitch = TerminusStickyTooltipController.DEFAULT_ORBIT_PITCH;
            c.targetOrbitYaw = TerminusStickyTooltipController.DEFAULT_ORBIT_YAW;
            c.targetOrbitPitch = TerminusStickyTooltipController.DEFAULT_ORBIT_PITCH;
            c.targetCamDist = TerminusStickyTooltipController.DEFAULT_CAM_DIST;
            c.resettingCamera = false;
         }
      } else {
         if (!c.draggingOrbit) {
            c.targetOrbitYaw += c.orbitYawVel * dt;
            c.targetOrbitPitch = Mth.clamp(c.targetOrbitPitch + c.orbitPitchVel * dt, -1.32F, 1.32F);
            float inertiaDamp = (float)Math.exp(-dt * 2.15);
            c.orbitYawVel *= inertiaDamp;
            c.orbitPitchVel *= inertiaDamp;
            if (Math.abs(c.orbitYawVel) < 0.002F) c.orbitYawVel = 0.0F;
            if (Math.abs(c.orbitPitchVel) < 0.002F) c.orbitPitchVel = 0.0F;
         }
         float followK = 1.0F - (float)Math.exp(-dt * (c.draggingOrbit ? 10.5 : 8.2));
         c.orbitYaw += (c.targetOrbitYaw - c.orbitYaw) * followK;
         c.orbitPitch = Mth.clamp(c.orbitPitch + (c.targetOrbitPitch - c.orbitPitch) * followK, -1.32F, 1.32F);
      }

      // 角动量耦合相对论镜头动态压弯（Roll Banking）与广角呼吸能量
      float activeYawVel = c.draggingOrbit ? c.smoothDragYawVel : c.orbitYawVel;
      float activePitchVel = c.draggingOrbit ? c.smoothDragPitchVel : c.orbitPitchVel;
      float targetBank = Mth.clamp(-activeYawVel * 0.011F, -0.068F, 0.068F);
      float bankK = 1.0F - (float)Math.exp(-dt * 8.5);
      c.dynamicRollBank = Mth.lerp(bankK, c.dynamicRollBank, targetBank);
      if (Math.abs(c.dynamicRollBank) < 0.0005F && Math.abs(targetBank) < 0.0005F) {
         c.dynamicRollBank = 0.0F;
      }

      float activeSpeed = Mth.sqrt(activeYawVel * activeYawVel + activePitchVel * activePitchVel);
      float targetSpin = Mth.clamp(activeSpeed / 5.2F, 0.0F, 1.0F);
      float spinRate = targetSpin > c.orbitSpinEnergy ? 12.0F : 4.6F;
      float spinK = 1.0F - (float)Math.exp(-dt * spinRate);
      c.orbitSpinEnergy = Mth.lerp(spinK, c.orbitSpinEnergy, targetSpin);
      if (c.orbitSpinEnergy < 0.002F && targetSpin < 0.002F) {
         c.orbitSpinEnergy = 0.0F;
      }

      float zoomK = 1.0F - (float)Math.exp(-dt * 9.0);
      c.camDist = Mth.lerp(zoomK, c.camDist, c.targetCamDist);
      if (Math.abs(c.camDist - c.targetCamDist) < 0.004F) {
         c.camDist = c.targetCamDist;
      }
   }

   private void updateBlueprintState(TerminusStickyTooltipController c, float dt) {
      TerminusConfigSnapshot cfg = TerminusConfigSnapshot.current();
      boolean configDefaultBp = cfg.tooltipStyle() == ModConfig.TerminusTooltipStyle.BLUEPRINT_ARCHIVE;
      // 实时轮询 Shift 状态，仅在终端可见期间生效，杜绝切窗/隐藏期卡键
      boolean shiftNow = c.visibilityProgress > 0.002F && Screen.hasShiftDown();
      if (shiftNow != c.lastShiftDown) {
         c.lastShiftDown = shiftNow;
         c.blueprintScanEdge = 1.0F;
         if (c.visibilityProgress > 0.5F) {
            c.addShake(0.45F);
         }
      }
      boolean wantBp = configDefaultBp ^ (c.blueprintToggled || shiftNow);
      float target = wantBp ? 1.0F : 0.0F;
      if (c.blueprintScanLinear < target) {
         c.blueprintScanLinear = Math.min(target, c.blueprintScanLinear + dt / TerminusStickyTooltipController.BLUEPRINT_SCAN_DURATION_SEC);
      } else if (c.blueprintScanLinear > target) {
         c.blueprintScanLinear = Math.max(target, c.blueprintScanLinear - dt / TerminusStickyTooltipController.BLUEPRINT_SCAN_DURATION_SEC);
      }
      float u = Mth.clamp(c.blueprintScanLinear, 0.0F, 1.0F);
      c.blueprintMix = u * u * (3.0F - 2.0F * u);
      float waveMotionEdge = 4.0F * u * (1.0F - u);
      c.blueprintScanEdge = Math.max(waveMotionEdge, Math.max(0.0F, c.blueprintScanEdge - dt * 3.8F));
   }

   /** 与 ab_tooltip_blackhole.fsh 的 evalEmbracingCosmosRingHdr 1:1 对应的解析椭圆距离与方位角计算。 */
   TerminusStickyTooltipController.RingSample sampleOuterRing(
      TerminusStickyTooltipController c,
      TerminusStickyTooltipController.PinnedGeometry g,
      float mx,
      float my
   ) {
      float panelHw = g.mainW() * 0.5F;
      float panelHh = g.mainH() * 0.5F;
      float panelDiag = Mth.sqrt(panelHw * panelHw + panelHh * panelHh);
      if (panelDiag < 8.0F) {
         return new TerminusStickyTooltipController.RingSample(1.0E5F, 0.0F);
      }
      float relX = mx - g.centerX();
      float relYGl = -(my - g.centerY());
      float roll = 0.55F + Mth.sin(c.effectiveOrbitYaw()) * 0.14F;
      float cosR = Mth.cos(roll);
      float sinR = Mth.sin(roll);
      // 对应 GLSL abRot2(-roll) * vec2(relX, relYGl)
      float qx = cosR * relX - sinR * relYGl;
      float qy = sinR * relX + cosR * relYGl;

      float rx = panelDiag * 1.44F;
      float ry = panelHh * (0.60F + 0.14F * Math.abs(Mth.sin(c.effectiveOrbitPitch())));
      float enx = qx / Math.max(rx, 1.0F);
      float eny = qy / Math.max(ry, 1.0F);
      float er = Mth.sqrt(enx * enx + eny * eny);
      float gx = qx / Math.max(rx * rx, 1.0F);
      float gy = qy / Math.max(ry * ry, 1.0F);
      float gradLen = Mth.sqrt(gx * gx + gy * gy);
      float distPx = Math.abs(er - 1.0F) / Math.max(gradLen, 1.0E-5F);
      float ang = (float)Math.atan2(eny, enx);
      return new TerminusStickyTooltipController.RingSample(distPx, ang);
   }

   boolean isInsideInteractiveBody(
      TerminusStickyTooltipController c,
      TerminusStickyTooltipController.PinnedGeometry g,
      float mx,
      float my,
      float panelPad,
      float ringHalfWidth
   ) {
      if (TerminusTooltipShowcaseController.INSTANCE.hitTest(mx, my) != null) {
         return true;
      }
      // 动态碎镜保持区：即使碎镜被拖到原面板之外自由悬浮，光标指向它们时也绝不误触发解锁！
      if (TerminusShardField.INSTANCE.containsAnyInteractiveShard(mx - c.shakeOffsetX, my - c.shakeOffsetY, panelPad)) {
         return true;
      }
      // 蓝图空间结构标注保持区：光标悬停外围 Δ/Ω/Ψ/∅ 标签或结构线时不触发 0.22s 自动解锁
      if (!c.pureGazeLocked && !c.dragCoasting && TerminusBlueprintInspector.INSTANCE.isHoveringSpatialStructure()) {
         return true;
      }
      if (g.containsMain(mx - c.shakeOffsetX, my - c.shakeOffsetY, panelPad)) {
         return true;
      }
      if (c.ringAlphaScale > 0.25F) {
         TerminusStickyTooltipController.RingSample rs = this.sampleOuterRing(c, g, mx - c.shakeOffsetX, my - c.shakeOffsetY);
         if (rs.distGuiPx() <= ringHalfWidth) {
            return true;
         }
      }
      return false;
   }

   boolean isInsideSourceZone(TerminusStickyTooltipController c, float mx, float my) {
      return Math.abs(mx - c.sourceAnchorX) <= TerminusStickyTooltipController.SOURCE_HALF_EXTENT
         && Math.abs(my - c.sourceAnchorY) <= TerminusStickyTooltipController.SOURCE_HALF_EXTENT;
   }

   /** 从源槽指向主面板最近侧边的窄三角形安全走廊（彻底替代原先的超大外接矩形粘滞死区）。 */
   boolean isInTriangleCorridor(TerminusStickyTooltipController c, TerminusStickyTooltipController.PinnedGeometry g, float mx, float my) {
      float ax = c.sourceAnchorX;
      float ay = c.sourceAnchorY;
      float edgeX;
      float apexX;
      if (ax < g.mainX()) {
         edgeX = g.mainX() + 2.0F;
         apexX = ax - 14.0F;
      } else if (ax > g.mainX() + g.mainW()) {
         edgeX = g.mainX() + g.mainW() - 2.0F;
         apexX = ax + 14.0F;
      } else {
         float minY = Math.min(ay - 12.0F, g.mainY() - 8.0F);
         float maxY = Math.max(ay + 12.0F, g.mainY() + g.mainH() + 8.0F);
         return mx >= g.mainX() - 12.0F && mx <= g.mainX() + g.mainW() + 12.0F && my >= minY && my <= maxY;
      }
      float topY = g.mainY() - 12.0F;
      float botY = g.mainY() + g.mainH() + 12.0F;
      return pointInTriangle(mx, my, apexX, ay, edgeX, topY, edgeX, botY);
   }

   private static boolean pointInTriangle(
      float px, float py, float ax, float ay, float bx, float by, float cx, float cy
   ) {
      float d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by);
      float d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy);
      float d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay);
      boolean hasNeg = (d1 < 0.0F) || (d2 < 0.0F) || (d3 < 0.0F);
      boolean hasPos = (d1 > 0.0F) || (d2 > 0.0F) || (d3 > 0.0F);
      return !(hasNeg && hasPos);
   }
}
