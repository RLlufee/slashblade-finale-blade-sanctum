package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

/**
 * 湮灭之刃掌中终焉终端 · 360° 球面轨道相机 × 惯性阻尼 × 自动隐板观星 × 蓝图瞬切控制器。
 * <p>
 * 核心交互体验：
 * <ul>
 *   <li><b>普通悬停</b>：鼠标微动产生细腻 3D 视差，悬停蓄力 {@code 0.55s}（或中键 / Alt 瞬锁）进入锁定交互剧场；</li>
 *   <li><b>左键全屏 360° 拖拽环绕</b>：按住左键拖拽自由旋转史瓦西黑洞偏航与俯仰（带物理惯性滑行），
 *       拖拽期间透明文字板自动丝滑淡出进入 100% 无遮挡 IMAX 观星态，松手后优雅复现；</li>
 *   <li><b>滚轮无级推拉缩放</b>：丝滑推拉黑洞视界相机距离（{@code 7.2 ~ 19.5}），从弯曲星海全景一路推进至贴脸凝视光子环；</li>
 *   <li><b>纯享观星锁 & 一键复位</b>：按 {@code H} / {@code Space} 或点击「观星」微标切换纯享观星；按 {@code R} 或双击平滑复位默认黄金构图；</li>
 *   <li><b>蓝图瞬切 & 特技直斩</b>：按住 {@code Shift}、右键或点击「蓝图」微标以白线扫描波瞬切黑白等高线蓝图；点击 SA/SE 芯片直斩黑洞。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusStickyTooltipController implements TerminusTooltipShowcaseController.StageCallback {
   public static final TerminusStickyTooltipController INSTANCE = new TerminusStickyTooltipController();

   private static final float CHARGE_DURATION_SEC = 0.55F;
   private static final float GRACE_SEC = 0.28F;
   private static final float FADE_IN_RATE = 10.5F;
   private static final float FADE_OUT_RATE = 7.4F;

   // 默认电影级黄金构图参数（与 RTX 4060 V6.1 审片定稿一致）
   public static final float DEFAULT_ORBIT_YAW = 0.08F;
   public static final float DEFAULT_ORBIT_PITCH = 0.145F;
   public static final float DEFAULT_CAM_DIST = 12.6F;
   public static final float DEFAULT_ROLL_RAD = 0.18F;
   public static final float MIN_CAM_DIST = 7.2F;
   public static final float MAX_CAM_DIST = 19.5F;

   public enum PinPhase {
      IDLE,
      CHARGING,
      PINNED,
      FADING_OUT
   }

   public record PinnedGeometry(
      float mainX,
      float mainY,
      float mainW,
      float mainH,
      float sourceMouseX,
      float sourceMouseY
   ) {
      public boolean containsMain(float mx, float my, float pad) {
         return mx >= this.mainX - pad && mx <= this.mainX + this.mainW + pad
            && my >= this.mainY - pad && my <= this.mainY + this.mainH + pad;
      }

      public float centerX() {
         return this.mainX + this.mainW * 0.5F;
      }

      public float centerY() {
         return this.mainY + this.mainH * 0.5F;
      }
   }

   public record FrameInteraction(
      float pinProgress,
      boolean pinned,
      float pinFlash,
      float orbitYawRad,
      float orbitPitchRad,
      float camDist,
      float rollRad,
      float panelOpacity,
      float ringAlphaScale,
      boolean pureGazeActive,
      boolean draggingOrbit,
      float blueprintMix,
      float blueprintScanEdge,
      boolean blueprintLocked,
      float visibilityAlpha,
      TerminusTooltipShowcaseController.ShowcaseState showcase
   ) {
   }

   private PinPhase phase = PinPhase.IDLE;
   @Nullable private Screen ownerScreen;
   @Nullable private PinnedGeometry geometry;
   private ItemStack pinnedStack = ItemStack.EMPTY;
   private List<Component> pinnedTitle = List.of();

   private long lastNs;
   private float clockSec;
   private float chargeProgress;
   private float graceRemaining;
   private float visibilityAlpha;
   private float pinFlash;

   // 360° 球面轨道相机物理状态（带惯性滑行 + 平滑弹簧复位）
   private float orbitYaw = DEFAULT_ORBIT_YAW;
   private float orbitPitch = DEFAULT_ORBIT_PITCH;
   private float orbitYawVel;
   private float orbitPitchVel;
   private float camDist = DEFAULT_CAM_DIST;
   private float targetCamDist = DEFAULT_CAM_DIST;
   private float rollRad = DEFAULT_ROLL_RAD;
   private float hoverParallaxYaw;
   private float hoverParallaxPitch;
   private boolean resettingCamera;

   // 纯享观星与拖拽自动隐板状态
   private boolean pureGazeLocked;
   private float panelOpacity = 1.0F;
   private float ringAlphaScale = 1.0F;
   private float postDragHoldSec;

   // 蓝图双态扫描状态
   private boolean shiftHeld;
   private boolean altHeld;
   private boolean blueprintToggled;
   private float blueprintMix;
   private float blueprintScanEdge;

   // 左键拖拽判定状态（区分单击触发芯片 vs 拖拽环绕黑洞）
   private boolean leftDown;
   private boolean draggingOrbit;
   private float pressOriginX;
   private float pressOriginY;
   private float lastDragX;
   private float lastDragY;
   private float lastClickClock = -10.0F;

   private boolean hoveredThisFrame;
   private boolean renderedPinnedThisFrame;
   private boolean otherTooltipThisFrame;

   private TerminusStickyTooltipController() {
   }

   public PinPhase phase() {
      return this.phase;
   }

   public boolean isPinned() {
      return this.phase == PinPhase.PINNED;
   }

   @Nullable
   public PinnedGeometry renderPostGeometry() {
      return this.geometry;
   }

   public ItemStack renderPostStack() {
      return this.pinnedStack;
   }

   public List<Component> renderPostTitle() {
      return this.pinnedTitle;
   }

   public void markRenderedPinnedThisFrame() {
      this.renderedPinnedThisFrame = true;
   }

   public void notifyOtherTooltipThisFrame() {
      this.otherTooltipThisFrame = true;
   }

   public void reset() {
      this.phase = PinPhase.IDLE;
      this.ownerScreen = null;
      this.geometry = null;
      this.pinnedStack = ItemStack.EMPTY;
      this.pinnedTitle = List.of();
      this.chargeProgress = 0.0F;
      this.graceRemaining = 0.0F;
      this.visibilityAlpha = 0.0F;
      this.pinFlash = 0.0F;
      this.orbitYaw = DEFAULT_ORBIT_YAW;
      this.orbitPitch = DEFAULT_ORBIT_PITCH;
      this.orbitYawVel = 0.0F;
      this.orbitPitchVel = 0.0F;
      this.camDist = DEFAULT_CAM_DIST;
      this.targetCamDist = DEFAULT_CAM_DIST;
      this.rollRad = DEFAULT_ROLL_RAD;
      this.hoverParallaxYaw = 0.0F;
      this.hoverParallaxPitch = 0.0F;
      this.resettingCamera = false;
      this.pureGazeLocked = false;
      this.panelOpacity = 1.0F;
      this.ringAlphaScale = 1.0F;
      this.postDragHoldSec = 0.0F;
      this.blueprintToggled = false;
      this.shiftHeld = false;
      this.altHeld = false;
      this.leftDown = false;
      this.draggingOrbit = false;
      TerminusTooltipShowcaseController.INSTANCE.reset();
   }

   public void unpin() {
      if (this.phase == PinPhase.PINNED || this.phase == PinPhase.CHARGING) {
         this.phase = PinPhase.FADING_OUT;
         this.leftDown = false;
         this.draggingOrbit = false;
         this.pureGazeLocked = false;
         TerminusTooltipShowcaseController.INSTANCE.stopLaw();
      }
   }

   /** 每当 RenderTooltipEvent.Pre 命中湮灭之刃时调用；返回 true 表示由 ScreenEvent.Render.Post 顶层单次绘制。 */
   public boolean onBladeTooltipHovered(
      @Nullable Screen screen,
      ItemStack stack,
      List<Component> titleOnly,
      PinnedGeometry geom,
      int mouseX,
      int mouseY,
      boolean stickyEnabled
   ) {
      float dt = this.stepClock();
      this.hoveredThisFrame = true;
      this.ownerScreen = screen;
      this.pinnedStack = stack.copy();
      this.pinnedTitle = titleOnly;

      if (this.phase == PinPhase.PINNED && this.geometry != null) {
         return true;
      }

      this.geometry = geom;
      this.visibilityAlpha = Math.min(1.0F, this.visibilityAlpha + dt * FADE_IN_RATE);
      this.updateHoverParallax(dt, geom, mouseX, mouseY);
      this.updateBlueprintState(dt);
      this.updateCameraPhysics(dt);
      TerminusTooltipShowcaseController.INSTANCE.tick(dt, mouseX, mouseY, this);

      if (!stickyEnabled) {
         this.phase = PinPhase.IDLE;
         this.chargeProgress = 0.0F;
         return false;
      }

      if (this.altHeld) {
         this.enterPinned(geom);
         return true;
      }

      this.phase = PinPhase.CHARGING;
      this.chargeProgress = Math.min(1.0F, this.chargeProgress + dt / CHARGE_DURATION_SEC);
      if (this.chargeProgress >= 1.0F) {
         this.enterPinned(geom);
         return true;
      }
      return false;
   }

   public boolean shouldSuppressOtherTooltip(@Nullable Screen screen, int mouseX, int mouseY) {
      if (this.phase != PinPhase.PINNED || this.geometry == null || screen != this.ownerScreen) {
         return false;
      }
      if (this.draggingOrbit || this.pureGazeLocked || this.leftDown) {
         return true;
      }
      if (this.geometry.containsMain(mouseX, mouseY, 28.0F)) {
         return true;
      }
      float dx = mouseX - this.geometry.sourceMouseX();
      float dy = mouseY - this.geometry.sourceMouseY();
      return dx * dx + dy * dy <= 24.0F * 24.0F;
   }

   /** 在 ScreenEvent.Render.Post 顶层推进锁定态/淡出态；返回 true 表示本帧由 Post 层绘制终端。 */
   public boolean tickOnScreenRenderPost(@Nullable Screen screen, int mouseX, int mouseY, boolean stickyEnabled) {
      boolean wasHovered = this.hoveredThisFrame;
      boolean wasOther = this.otherTooltipThisFrame;
      this.hoveredThisFrame = false;
      this.otherTooltipThisFrame = false;
      this.renderedPinnedThisFrame = false;

      if (screen == null || screen != this.ownerScreen || this.geometry == null || this.pinnedStack.isEmpty()) {
         if (this.phase != PinPhase.IDLE) {
            this.reset();
         }
         return false;
      }

      if (this.phase == PinPhase.IDLE) {
         return false;
      }

      if (this.phase == PinPhase.CHARGING) {
         if (!wasHovered) {
            this.chargeProgress = Math.max(0.0F, this.chargeProgress - 0.08F);
            if (this.chargeProgress <= 0.01F) {
               this.phase = PinPhase.IDLE;
            }
         }
         return false;
      }

      float dt = this.stepClock();

      // 容错连续拖拽同步：即使 ScreenEvent.MouseDragged 被其他 Mod 吞掉，也能每帧丝滑响应 360° 轨道拖拽！
      if (this.phase == PinPhase.PINNED && this.leftDown) {
         this.stepOrbitDrag((float)mouseX, (float)mouseY, dt);
      }

      this.updateHoverParallax(dt, this.geometry, mouseX, mouseY);
      this.updateCameraPhysics(dt);
      this.updateBlueprintState(dt);
      this.pinFlash = Math.max(0.0F, this.pinFlash - dt * 2.4F);

      if (this.postDragHoldSec > 0.0F && !this.draggingOrbit) {
         this.postDragHoldSec = Math.max(0.0F, this.postDragHoldSec - dt);
      }

      // 拖拽期间或开启纯享观星锁时，透明面板丝滑淡出，整屏变为 100% IMAX 实时零测地线观星剧场！
      boolean hidePanel = this.pureGazeLocked || this.draggingOrbit || this.postDragHoldSec > 0.0F;
      float targetPanelAlpha = hidePanel ? 0.0F : 1.0F;
      float targetRingScale = hidePanel ? 0.0F : 1.0F;
      float fadeSpeed = hidePanel ? 9.5F : 6.2F;
      this.panelOpacity = Mth.lerp(Math.min(1.0F, dt * fadeSpeed), this.panelOpacity, targetPanelAlpha);
      if (Math.abs(this.panelOpacity - targetPanelAlpha) < 0.004F) {
         this.panelOpacity = targetPanelAlpha;
      }
      this.ringAlphaScale = Mth.lerp(Math.min(1.0F, dt * fadeSpeed), this.ringAlphaScale, targetRingScale);
      if (Math.abs(this.ringAlphaScale - targetRingScale) < 0.004F) {
         this.ringAlphaScale = targetRingScale;
      }

      // 仅当文字面板可见时才更新命中区悬停反馈，防止隐板观星时误高亮
      if (this.panelOpacity > 0.25F) {
         TerminusTooltipShowcaseController.INSTANCE.tick(dt, mouseX, mouseY, this);
      } else {
         TerminusTooltipShowcaseController.INSTANCE.tick(dt, -9999.0F, -9999.0F, this);
      }

      if (this.phase == PinPhase.PINNED) {
         if (!stickyEnabled) {
            this.unpin();
         } else {
            boolean keepLocked = this.pureGazeLocked
               || this.draggingOrbit
               || this.leftDown
               || this.postDragHoldSec > 0.0F
               || this.geometry.containsMain(mouseX, mouseY, 32.0F)
               || this.isInCorridor(mouseX, mouseY)
               || TerminusTooltipShowcaseController.INSTANCE.snapshot().isLawActive();
            if (keepLocked) {
               this.graceRemaining = GRACE_SEC;
            } else {
               this.graceRemaining -= dt * (wasOther ? 2.4F : 1.0F);
               if (this.graceRemaining <= 0.0F) {
                  this.unpin();
               }
            }
         }
         this.visibilityAlpha = Math.min(1.0F, this.visibilityAlpha + dt * FADE_IN_RATE);
         return true;
      }

      // FADING_OUT
      float fadeRate = wasOther ? (FADE_OUT_RATE * 2.2F) : FADE_OUT_RATE;
      this.visibilityAlpha = Math.max(0.0F, this.visibilityAlpha - dt * fadeRate);
      if (this.visibilityAlpha <= 0.004F) {
         this.reset();
         return false;
      }
      return true;
   }

   public boolean onMouseButtonPressed(@Nullable Screen screen, double mouseX, double mouseY, int button, boolean stickyEnabled) {
      if (screen == null || screen != this.ownerScreen || this.geometry == null) {
         return false;
      }
      float mx = (float)mouseX;
      float my = (float)mouseY;

      // 中键任意时刻瞬锁 / 解锁
      if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE && stickyEnabled) {
         if (this.phase == PinPhase.PINNED) {
            this.unpin();
            return true;
         }
         if (this.phase == PinPhase.CHARGING || this.geometry.containsMain(mx, my, 24.0F)) {
            this.enterPinned(this.geometry);
            return true;
         }
      }

      if (this.phase != PinPhase.PINNED) {
         return false;
      }

      // 右键：纯享观星下先唤回面板，否则扫描波切换「蓝紫星渊 ↔ 纯黑瓷白蓝图」
      if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
         if (this.pureGazeLocked) {
            this.pureGazeLocked = false;
            return true;
         }
         if (this.geometry.containsMain(mx, my, 48.0F)) {
            this.toggleBlueprintMode();
            return true;
         }
         this.unpin();
         return false;
      }

      if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
         if (this.leftDown) {
            return true;
         }
         // 锁定态下在面板内外均允许按下左键起手拖拽 360° 环绕黑洞（松手未拖拽且在面板外才会优雅解锁）
         this.leftDown = true;
         this.draggingOrbit = false;
         this.pressOriginX = mx;
         this.pressOriginY = my;
         this.lastDragX = mx;
         this.lastDragY = my;
         return true;
      }
      return true;
   }

   public boolean onMouseButtonReleased(@Nullable Screen screen, double mouseX, double mouseY, int button) {
      if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
         return this.phase == PinPhase.PINNED && screen == this.ownerScreen && this.geometry != null
            && (this.pureGazeLocked || this.geometry.containsMain((float)mouseX, (float)mouseY, 24.0F));
      }
      if (!this.leftDown) {
         return false;
      }
      this.leftDown = false;
      float mx = (float)mouseX;
      float my = (float)mouseY;

      if (this.draggingOrbit) {
         // 刚结束 360° 轨道拖拽：保持角动量惯性滑行，滞留 0.45s 再优雅浮现面板
         this.draggingOrbit = false;
         this.postDragHoldSec = 0.45F;
         return true;
      }

      if (this.phase != PinPhase.PINNED || this.geometry == null || screen != this.ownerScreen) {
         return false;
      }

      // 判断纯享观星态下轻点：双击复位视角
      if (this.pureGazeLocked) {
         if (this.clockSec - this.lastClickClock < 0.34F) {
            this.triggerCameraReset();
         }
         this.lastClickClock = this.clockSec;
         return true;
      }

      // 面板外未拖拽的普通单击 -> 解锁返回物品栏
      if (!this.geometry.containsMain(mx, my, 20.0F)) {
         this.unpin();
         return false;
      }

      // 面板内单击命中检测
      TerminusTooltipShowcaseController.HitEntry hit = TerminusTooltipShowcaseController.INSTANCE.hitTest(mx, my);
      if (hit != null) {
         if (hit.kind() == TerminusTooltipShowcaseController.HitKind.BLUEPRINT_TOGGLE) {
            this.toggleBlueprintMode();
            return true;
         }
         if (hit.kind() == TerminusTooltipShowcaseController.HitKind.GAZE_TOGGLE) {
            this.pureGazeLocked = !this.pureGazeLocked;
            this.pinFlash = 0.55F;
            return true;
         }
         if ((hit.kind() == TerminusTooltipShowcaseController.HitKind.SE || hit.kind() == TerminusTooltipShowcaseController.HitKind.SA)
            && hit.lawType() != TerminusTooltipShowcaseController.LawType.NONE) {
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(hit.lawType(), hit.centerX(), hit.centerY(), this);
            return true;
         }
      }

      // 面板空白处双击平滑复位黑洞镜头
      if (this.clockSec - this.lastClickClock < 0.34F) {
         this.triggerCameraReset();
      }
      this.lastClickClock = this.clockSec;
      return true;
   }

   public boolean onMouseDragged(@Nullable Screen screen, double mouseX, double mouseY, int button) {
      if (!this.leftDown || button != GLFW.GLFW_MOUSE_BUTTON_LEFT || this.phase != PinPhase.PINNED || screen != this.ownerScreen) {
         return false;
      }
      this.stepOrbitDrag((float)mouseX, (float)mouseY, 1.0F / 60.0F);
      return true;
   }

   public boolean onMouseScrolled(@Nullable Screen screen, double mouseX, double mouseY, double delta, boolean stickyEnabled) {
      if (!stickyEnabled || this.phase != PinPhase.PINNED || screen != this.ownerScreen || this.geometry == null) {
         return false;
      }
      if (!this.pureGazeLocked && !this.draggingOrbit && !this.geometry.containsMain((float)mouseX, (float)mouseY, 44.0F)) {
         return false;
      }
      this.resettingCamera = false;
      // 滚轮向上推近凝视光子环，向下拉远俯瞰弯曲银河全景
      float step = (float)delta * 1.15F;
      this.targetCamDist = Mth.clamp(this.targetCamDist - step, MIN_CAM_DIST, MAX_CAM_DIST);
      return true;
   }

   public boolean onKeyPressed(int keyCode) {
      if (keyCode == GLFW.GLFW_KEY_LEFT_SHIFT || keyCode == GLFW.GLFW_KEY_RIGHT_SHIFT) {
         if (!this.shiftHeld) {
            this.shiftHeld = true;
            this.blueprintScanEdge = 1.0F;
         }
         return false;
      }
      if (keyCode == GLFW.GLFW_KEY_LEFT_ALT || keyCode == GLFW.GLFW_KEY_RIGHT_ALT) {
         this.altHeld = true;
         return false;
      }
      if (this.phase == PinPhase.PINNED) {
         if (keyCode == GLFW.GLFW_KEY_H || keyCode == GLFW.GLFW_KEY_SPACE) {
            this.pureGazeLocked = !this.pureGazeLocked;
            this.pinFlash = 0.55F;
            return true;
         }
         if (keyCode == GLFW.GLFW_KEY_R) {
            this.triggerCameraReset();
            return true;
         }
         if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (this.pureGazeLocked) {
               this.pureGazeLocked = false;
            } else {
               this.unpin();
            }
            return true;
         }
      }
      return false;
   }

   public boolean onKeyReleased(int keyCode) {
      if (keyCode == GLFW.GLFW_KEY_LEFT_SHIFT || keyCode == GLFW.GLFW_KEY_RIGHT_SHIFT) {
         this.shiftHeld = false;
         this.blueprintScanEdge = 1.0F;
      } else if (keyCode == GLFW.GLFW_KEY_LEFT_ALT || keyCode == GLFW.GLFW_KEY_RIGHT_ALT) {
         this.altHeld = false;
      }
      return false;
   }

   public FrameInteraction snapshotInteraction() {
      TerminusTooltipShowcaseController.ShowcaseState showcase = TerminusTooltipShowcaseController.INSTANCE.snapshot();
      float effYaw = this.orbitYaw + this.hoverParallaxYaw;
      float effPitch = Mth.clamp(this.orbitPitch + this.hoverParallaxPitch, -1.34F, 1.34F);
      return new FrameInteraction(
         this.chargeProgress,
         this.phase == PinPhase.PINNED,
         this.pinFlash,
         effYaw,
         effPitch,
         this.camDist,
         this.rollRad,
         this.panelOpacity,
         this.ringAlphaScale,
         this.pureGazeLocked || this.draggingOrbit,
         this.draggingOrbit,
         this.blueprintMix,
         this.blueprintScanEdge,
         this.blueprintToggled || this.shiftHeld,
         this.visibilityAlpha,
         showcase
      );
   }

   @Override
   public void pushRipple(float guiX, float guiY, float strength) {
      this.pinFlash = Math.max(this.pinFlash, Mth.clamp(strength * 0.72F, 0.0F, 1.0F));
   }

   @Override
   public void addSealImpulse(float velImpulse) {
      // 点击技能芯片时给黑洞轨道轻微物理角动量冲量，增强真实空间力学反馈
      this.orbitYawVel = Mth.clamp(this.orbitYawVel + velImpulse * 0.14F, -3.5F, 3.5F);
   }

   @Override
   public void triggerPrismPulse(float strength) {
      this.pinFlash = Math.max(this.pinFlash, Mth.clamp(strength, 0.0F, 1.0F));
   }

   @Override
   public void triggerBlueprintSweep() {
      this.blueprintScanEdge = 1.0F;
   }

   private void stepOrbitDrag(float mx, float my, float dt) {
      float dxOrigin = mx - this.pressOriginX;
      float dyOrigin = my - this.pressOriginY;
      if (!this.draggingOrbit && (dxOrigin * dxOrigin + dyOrigin * dyOrigin >= 16.0F)) {
         this.draggingOrbit = true;
         this.resettingCamera = false;
      }
      float dx = mx - this.lastDragX;
      float dy = my - this.lastDragY;
      this.lastDragX = mx;
      this.lastDragY = my;
      if (!this.draggingOrbit) {
         return;
      }
      if (Math.abs(dx) < 0.001F && Math.abs(dy) < 0.001F) {
         return;
      }
      // 丝滑球面轨道灵敏度（水平 360° 无限环绕，垂直限制在 ±76° 防万向节死锁）
      float yawDelta = -dx * 0.0115F;
      float pitchDelta = dy * 0.0095F;
      this.orbitYaw += yawDelta;
      this.orbitPitch = Mth.clamp(this.orbitPitch + pitchDelta, -1.32F, 1.32F);
      float invDt = 1.0F / Math.max(dt, 0.008F);
      this.orbitYawVel = Mth.clamp(yawDelta * invDt * 0.36F, -5.5F, 5.5F);
      this.orbitPitchVel = Mth.clamp(pitchDelta * invDt * 0.32F, -4.0F, 4.0F);
   }

   private void updateHoverParallax(float dt, @Nullable PinnedGeometry geom, int mouseX, int mouseY) {
      if (geom == null || this.draggingOrbit || this.pureGazeLocked) {
         this.hoverParallaxYaw = Mth.lerp(Math.min(1.0F, dt * 6.0F), this.hoverParallaxYaw, 0.0F);
         this.hoverParallaxPitch = Mth.lerp(Math.min(1.0F, dt * 6.0F), this.hoverParallaxPitch, 0.0F);
         return;
      }
      float nx = Mth.clamp((mouseX - geom.centerX()) / Math.max(geom.mainW() * 0.75F, 120.0F), -1.0F, 1.0F);
      float ny = Mth.clamp((mouseY - geom.centerY()) / Math.max(geom.mainH() * 0.75F, 110.0F), -1.0F, 1.0F);
      float targetYaw = nx * 0.095F;
      float targetPitch = -ny * 0.065F;
      float blend = Math.min(1.0F, dt * 5.5F);
      this.hoverParallaxYaw = Mth.lerp(blend, this.hoverParallaxYaw, targetYaw);
      this.hoverParallaxPitch = Mth.lerp(blend, this.hoverParallaxPitch, targetPitch);
   }

   private void updateCameraPhysics(float dt) {
      if (this.resettingCamera) {
         float k = Math.min(1.0F, dt * 6.5F);
         // 最短角路径平滑回正
         float diffYaw = Mth.wrapDegrees((DEFAULT_ORBIT_YAW - this.orbitYaw) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
         this.orbitYaw += diffYaw * k;
         this.orbitPitch = Mth.lerp(k, this.orbitPitch, DEFAULT_ORBIT_PITCH);
         this.targetCamDist = Mth.lerp(k, this.targetCamDist, DEFAULT_CAM_DIST);
         this.orbitYawVel *= (float)Math.exp(-dt * 8.0);
         this.orbitPitchVel *= (float)Math.exp(-dt * 8.0);
         if (Math.abs(diffYaw) < 0.004F && Math.abs(this.orbitPitch - DEFAULT_ORBIT_PITCH) < 0.004F
            && Math.abs(this.targetCamDist - DEFAULT_CAM_DIST) < 0.02F) {
            this.orbitYaw = DEFAULT_ORBIT_YAW;
            this.orbitPitch = DEFAULT_ORBIT_PITCH;
            this.targetCamDist = DEFAULT_CAM_DIST;
            this.resettingCamera = false;
         }
      } else if (!this.draggingOrbit) {
         // 物理惯性滑行 + 优雅阻尼减速
         this.orbitYaw += this.orbitYawVel * dt;
         this.orbitPitch = Mth.clamp(this.orbitPitch + this.orbitPitchVel * dt, -1.32F, 1.32F);
         float damp = (float)Math.exp(-dt * 3.2);
         this.orbitYawVel *= damp;
         this.orbitPitchVel *= damp;
         if (Math.abs(this.orbitYawVel) < 0.002F) this.orbitYawVel = 0.0F;
         if (Math.abs(this.orbitPitchVel) < 0.002F) this.orbitPitchVel = 0.0F;
      }

      // 滚轮缩放弹簧插值
      this.camDist = Mth.lerp(Math.min(1.0F, dt * 8.5F), this.camDist, this.targetCamDist);
      if (Math.abs(this.camDist - this.targetCamDist) < 0.004F) {
         this.camDist = this.targetCamDist;
      }
   }

   private void triggerCameraReset() {
      this.resettingCamera = true;
      this.pinFlash = 0.45F;
   }

   private void toggleBlueprintMode() {
      this.blueprintToggled = !this.blueprintToggled;
      this.blueprintScanEdge = 1.0F;
      this.pinFlash = 0.65F;
   }

   private void enterPinned(PinnedGeometry geom) {
      this.phase = PinPhase.PINNED;
      this.geometry = geom;
      this.chargeProgress = 1.0F;
      this.graceRemaining = GRACE_SEC;
      this.pinFlash = 0.85F;
   }

   private boolean isInCorridor(float mx, float my) {
      if (this.geometry == null) {
         return false;
      }
      float sx = this.geometry.sourceMouseX();
      float sy = this.geometry.sourceMouseY();
      float minX = Math.min(sx, this.geometry.mainX()) - 24.0F;
      float maxX = Math.max(sx, this.geometry.mainX() + this.geometry.mainW()) + 24.0F;
      float minY = Math.min(sy, this.geometry.mainY()) - 24.0F;
      float maxY = Math.max(sy, this.geometry.mainY() + this.geometry.mainH()) + 24.0F;
      return mx >= minX && mx <= maxX && my >= minY && my <= maxY;
   }

   private float stepClock() {
      long now = System.nanoTime();
      float dt = this.lastNs == 0L ? (1.0F / 60.0F) : Mth.clamp((now - this.lastNs) / 1.0E9F, 0.0005F, 0.05F);
      this.lastNs = now;
      this.clockSec += dt;
      return dt;
   }

   private void updateBlueprintState(float dt) {
      TerminusConfigSnapshot cfg = TerminusConfigSnapshot.current();
      boolean configDefaultBp = cfg.tooltipStyle() == ModConfig.TerminusTooltipStyle.BLUEPRINT_ARCHIVE;
      boolean wantBp = configDefaultBp ^ (this.blueprintToggled || this.shiftHeld);
      float target = wantBp ? 1.0F : 0.0F;
      float prev = this.blueprintMix;
      this.blueprintMix = Mth.lerp(Math.min(1.0F, dt * 6.8F), this.blueprintMix, target);
      if (Math.abs(this.blueprintMix - target) < 0.004F) {
         this.blueprintMix = target;
      }
      float speed = Math.abs(this.blueprintMix - prev) / Math.max(dt, 0.005F);
      this.blueprintScanEdge = Math.max(Mth.clamp(speed * 0.42F, 0.0F, 1.0F), Math.max(0.0F, this.blueprintScanEdge - dt * 3.4F));
   }

   public String statusSummary() {
      return "Pin=" + this.phase.name()
         + (this.pureGazeLocked ? "(GAZE)" : "")
         + (this.blueprintMix > 0.5F ? "(BP)" : "(VOID)")
         + String.format(java.util.Locale.ROOT, " dist=%.1f", this.camDist);
   }
}
