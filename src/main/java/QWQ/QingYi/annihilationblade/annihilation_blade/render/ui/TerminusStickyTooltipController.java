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
 * 湮灭之刃掌中终焉档案终端粘滞锁定、蓝图双态瞬切、液态水波与悬浮破碎镜片控制器（Step T1）。
 * <p>
 * 核心交互：
 * <ul>
 *   <li>悬停棱镜观测舱外环蓄力 {@code 0.65s}（或中键 / Alt 瞬锁）进入锁定态，展开全屏极渊剧场与可拖旋背层六芒阵；</li>
 *   <li>按住 {@code Shift}、锁定态右键或点击蓝图徽章时，以锋利扫描波实时切换「虚空紫金晶镜 ↔ 黑白极简蓝图档案」；</li>
 *   <li>点击观测舱切换「实时三维破碎空间棱镜与因果之眼 ↔ 手绘原画」，滚轮 {@code 0.85×..1.65×} 缩放；</li>
 *   <li>点击任意 SA/SE 芯片在全屏层触发对应微缩空间法则演出，全程拦截对背后容器与 JEI 的点击/滚轮穿透。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusStickyTooltipController implements TerminusTooltipShowcaseController.StageCallback {
   public static final TerminusStickyTooltipController INSTANCE = new TerminusStickyTooltipController();

   public static final int MAX_RIPPLES = 12;
   public static final int MAX_SHARDS = 16;
   public static final int SHARD_STRIDE = 8; // x, y, rotRad, radiusGui, vx, vy, bright, hueSlot

   private static final float CHARGE_DURATION_SEC = 0.65F;
   private static final float GRACE_SEC = 0.24F;
   private static final float FADE_IN_RATE = 10.5F;
   private static final float FADE_OUT_RATE = 7.2F;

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
      boolean dualBodyPod,
      float podCenterX,
      float podCenterY,
      float podOuterRadius,
      float podInnerRadius,
      float sminBridgeGuiPx,
      float sourceMouseX,
      float sourceMouseY
   ) {
      public boolean containsMainOrPod(float mx, float my, float pad) {
         boolean inMain = mx >= this.mainX - pad && mx <= this.mainX + this.mainW + pad
            && my >= this.mainY - pad && my <= this.mainY + this.mainH + pad;
         if (inMain) {
            return true;
         }
         if (this.dualBodyPod && this.podOuterRadius > 1.0F) {
            float dx = mx - this.podCenterX;
            float dy = my - this.podCenterY;
            float r = this.podOuterRadius + pad;
            return dx * dx + dy * dy <= r * r;
         }
         return false;
      }

      public boolean containsPod(float mx, float my, float pad) {
         if (!this.dualBodyPod || this.podOuterRadius <= 1.0F) {
            return false;
         }
         float dx = mx - this.podCenterX;
         float dy = my - this.podCenterY;
         float r = this.podOuterRadius + pad;
         return dx * dx + dy * dy <= r * r;
      }
   }

   public record FrameInteraction(
      float pinProgress,
      boolean pinned,
      float pinFlash,
      float sealExpand,
      float theaterAlpha,
      float prismPulse,
      float artPodBlend,
      float podZoom,
      float sealSpinRad,
      float blueprintMix,
      float blueprintScanEdge,
      boolean blueprintLocked,
      float visibilityAlpha,
      TerminusTooltipShowcaseController.ShowcaseState showcase,
      float[] rippleGuiXyAgeAmp,
      int rippleCount,
      float[] shardGuiPacked,
      int shardCount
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
   private float sealExpand;
   private float theaterAlpha;
   private float prismPulse;
   private float artPodTarget;
   private float artPodBlend;
   private float podZoom = 1.0F;
   private float sealSpinRad;
   private float sealSpinVel;

   private boolean shiftHeld;
   private boolean altHeld;
   private boolean blueprintToggled;
   private float blueprintMix;
   private float blueprintScanEdge;

   private boolean draggingSeal;
   private float dragPrevAngle;
   private boolean hoveredThisFrame;
   private boolean renderedPinnedThisFrame;
   private boolean otherTooltipThisFrame;
   private float lastTrailX = Float.NaN;
   private float lastTrailY = Float.NaN;

   private final float[] ripples = new float[MAX_RIPPLES * 4];
   private int rippleWriteIdx;
   private final float[] shards = new float[MAX_SHARDS * SHARD_STRIDE];
   private boolean shardsInit;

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
      this.sealExpand = 0.0F;
      this.theaterAlpha = 0.0F;
      this.prismPulse = 0.0F;
      this.blueprintToggled = false;
      this.shiftHeld = false;
      this.altHeld = false;
      this.draggingSeal = false;
      this.shardsInit = false;
      for (int i = 0; i < this.ripples.length; i++) {
         this.ripples[i] = 0.0F;
      }
      TerminusTooltipShowcaseController.INSTANCE.reset();
   }

   public void unpin() {
      if (this.phase == PinPhase.PINNED || this.phase == PinPhase.CHARGING) {
         this.phase = PinPhase.FADING_OUT;
         this.draggingSeal = false;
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
         // 锁定期间维持固定坐标避免跳动
         return true;
      }

      this.geometry = geom;
      this.visibilityAlpha = Math.min(1.0F, this.visibilityAlpha + dt * FADE_IN_RATE);
      this.updateBlueprintState(dt);
      this.updateRipples(dt, mouseX, mouseY);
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
      if (this.geometry.containsMainOrPod(mouseX, mouseY, 26.0F)) {
         return true;
      }
      float dx = mouseX - this.geometry.sourceMouseX();
      float dy = mouseY - this.geometry.sourceMouseY();
      return dx * dx + dy * dy <= 24.0F * 24.0F;
   }

   /** 在 ScreenEvent.Render.Post 顶层推进锁定态/淡出态；返回 true 表示本帧应由 Post 层绘制终端。 */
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
      this.updateBlueprintState(dt);
      this.updateRipples(dt, mouseX, mouseY);
      this.updateShards(dt, screen.width, screen.height, mouseX, mouseY);
      this.pinFlash = Math.max(0.0F, this.pinFlash - dt * 2.4F);
      this.prismPulse = Math.max(0.0F, this.prismPulse - dt * 2.2F);
      this.artPodBlend = Mth.lerp(Math.min(1.0F, dt * 8.5F), this.artPodBlend, this.artPodTarget);
      this.sealSpinRad += this.sealSpinVel * dt;
      this.sealSpinVel *= (float)Math.exp(-dt * 3.8);

      TerminusTooltipShowcaseController.INSTANCE.tick(dt, mouseX, mouseY, this);

      if (this.phase == PinPhase.PINNED) {
         if (!stickyEnabled) {
            this.unpin();
         } else {
            boolean insideSafe = this.geometry.containsMainOrPod(mouseX, mouseY, 26.0F)
               || this.isInCorridor(mouseX, mouseY)
               || this.draggingSeal
               || TerminusTooltipShowcaseController.INSTANCE.snapshot().isLawActive();
            if (insideSafe) {
               this.graceRemaining = GRACE_SEC;
            } else {
               this.graceRemaining -= dt * (wasOther ? 2.4F : 1.0F);
               if (this.graceRemaining <= 0.0F) {
                  this.unpin();
               }
            }
         }
         this.visibilityAlpha = Math.min(1.0F, this.visibilityAlpha + dt * FADE_IN_RATE);
         this.sealExpand = Math.min(1.0F, this.sealExpand + dt * 4.5F);
         this.theaterAlpha = Math.min(1.0F, this.theaterAlpha + dt * 5.2F);
         return true;
      }

      // FADING_OUT
      float fadeRate = wasOther ? (FADE_OUT_RATE * 2.2F) : FADE_OUT_RATE;
      this.visibilityAlpha = Math.max(0.0F, this.visibilityAlpha - dt * fadeRate);
      this.sealExpand = Math.max(0.0F, this.sealExpand - dt * 5.5F);
      this.theaterAlpha = Math.max(0.0F, this.theaterAlpha - dt * 6.0F);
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

      // 中键任意时刻瞬锁/解锁
      if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE && stickyEnabled) {
         if (this.phase == PinPhase.PINNED) {
            this.unpin();
            return true;
         }
         if (this.phase == PinPhase.CHARGING || this.geometry.containsMainOrPod(mx, my, 24.0F)) {
            this.enterPinned(this.geometry);
            return true;
         }
      }

      if (this.phase != PinPhase.PINNED) {
         return false;
      }

      // 点击面板之外立刻解锁
      if (!this.geometry.containsMainOrPod(mx, my, 18.0F)) {
         this.unpin();
         return false;
      }

      // 右键点击面板区域快速切换「虚空紫金晶镜 ↔ 黑白极简蓝图档案」
      if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
         this.toggleBlueprintMode(mx, my);
         return true;
      }

      if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
         this.pushRipple(mx, my, 0.96F);
         TerminusTooltipShowcaseController.HitEntry hit = TerminusTooltipShowcaseController.INSTANCE.hitTest(mx, my);
         if (hit != null) {
            if (hit.kind() == TerminusTooltipShowcaseController.HitKind.BLUEPRINT_TOGGLE) {
               this.toggleBlueprintMode(mx, my);
               return true;
            }
            if (hit.kind() == TerminusTooltipShowcaseController.HitKind.POD) {
               this.artPodTarget = this.artPodTarget > 0.5F ? 0.0F : 1.0F;
               this.prismPulse = 1.0F;
               return true;
            }
            if ((hit.kind() == TerminusTooltipShowcaseController.HitKind.SE || hit.kind() == TerminusTooltipShowcaseController.HitKind.SA)
               && hit.lawType() != TerminusTooltipShowcaseController.LawType.NONE) {
               TerminusTooltipShowcaseController.INSTANCE.triggerLaw(hit.lawType(), hit.centerX(), hit.centerY(), this);
               return true;
            }
         }
         // 面板空白处按住左键可绕圈拨转背层六芒星因果阵
         this.draggingSeal = true;
         float cx = this.geometry.mainX() + this.geometry.mainW() * 0.5F;
         float cy = this.geometry.mainY() + this.geometry.mainH() * 0.5F;
         this.dragPrevAngle = (float)Math.atan2(my - cy, mx - cx);
         return true;
      }
      return true;
   }

   public boolean onMouseButtonReleased(@Nullable Screen screen, double mouseX, double mouseY, int button) {
      if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && this.draggingSeal) {
         this.draggingSeal = false;
         return true;
      }
      if (this.phase == PinPhase.PINNED && screen == this.ownerScreen && this.geometry != null) {
         return this.geometry.containsMainOrPod((float)mouseX, (float)mouseY, 18.0F);
      }
      return false;
   }

   public boolean onMouseDragged(@Nullable Screen screen, double mouseX, double mouseY, int button) {
      if (!this.draggingSeal || button != GLFW.GLFW_MOUSE_BUTTON_LEFT || this.geometry == null || screen != this.ownerScreen) {
         return false;
      }
      float cx = this.geometry.mainX() + this.geometry.mainW() * 0.5F;
      float cy = this.geometry.mainY() + this.geometry.mainH() * 0.5F;
      float curAng = (float)Math.atan2((float)mouseY - cy, (float)mouseX - cx);
      float delta = curAng - this.dragPrevAngle;
      while (delta > (float)Math.PI) delta -= (float)(Math.PI * 2.0);
      while (delta < -(float)Math.PI) delta += (float)(Math.PI * 2.0);
      this.dragPrevAngle = curAng;
      this.sealSpinRad += delta * 1.15F;
      this.sealSpinVel = Mth.clamp(delta * 18.0F, -10.0F, 10.0F);
      return true;
   }

   public boolean onMouseScrolled(@Nullable Screen screen, double mouseX, double mouseY, double delta, boolean stickyEnabled) {
      if (!stickyEnabled || this.phase != PinPhase.PINNED || screen != this.ownerScreen || this.geometry == null) {
         return false;
      }
      if (!this.geometry.containsMainOrPod((float)mouseX, (float)mouseY, 20.0F)) {
         return false;
      }
      this.podZoom = Mth.clamp(this.podZoom + (float)delta * 0.10F, 0.85F, 1.65F);
      this.pushRipple((float)mouseX, (float)mouseY, 0.52F);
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
      if (keyCode == GLFW.GLFW_KEY_ESCAPE && this.phase == PinPhase.PINNED) {
         this.unpin();
         return true;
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
      return new FrameInteraction(
         this.chargeProgress,
         this.phase == PinPhase.PINNED,
         this.pinFlash,
         this.sealExpand,
         this.theaterAlpha,
         this.prismPulse,
         this.artPodBlend,
         this.podZoom,
         this.sealSpinRad,
         this.blueprintMix,
         this.blueprintScanEdge,
         this.blueprintToggled || this.shiftHeld,
         this.visibilityAlpha,
         showcase,
         this.ripples,
         MAX_RIPPLES,
         this.shards,
         this.shardsInit ? MAX_SHARDS : 0
      );
   }

   @Override
   public void pushRipple(float guiX, float guiY, float strength) {
      int base = this.rippleWriteIdx * 4;
      this.ripples[base] = guiX;
      this.ripples[base + 1] = guiY;
      this.ripples[base + 2] = 0.0F;
      this.ripples[base + 3] = Mth.clamp(strength, 0.0F, 1.35F);
      this.rippleWriteIdx = (this.rippleWriteIdx + 1) % MAX_RIPPLES;
   }

   @Override
   public void addSealImpulse(float velImpulse) {
      this.sealSpinVel = Mth.clamp(this.sealSpinVel + velImpulse, -12.0F, 12.0F);
   }

   @Override
   public void triggerPrismPulse(float strength) {
      this.prismPulse = Math.max(this.prismPulse, Mth.clamp(strength, 0.0F, 1.0F));
   }

   @Override
   public void triggerBlueprintSweep() {
      this.blueprintScanEdge = 1.0F;
   }

   private void toggleBlueprintMode(float mx, float my) {
      this.blueprintToggled = !this.blueprintToggled;
      this.blueprintScanEdge = 1.0F;
      this.pushRipple(mx, my, 0.90F);
      this.addSealImpulse(this.blueprintToggled ? -2.6F : 2.6F);
   }

   private void enterPinned(PinnedGeometry geom) {
      this.phase = PinPhase.PINNED;
      this.geometry = geom;
      this.chargeProgress = 1.0F;
      this.graceRemaining = GRACE_SEC;
      this.pinFlash = 1.0F;
      this.prismPulse = 0.85F;
      this.addSealImpulse(2.2F);
      this.pushRipple(geom.dualBodyPod() ? geom.podCenterX() : (geom.mainX() + geom.mainW() * 0.5F),
         geom.dualBodyPod() ? geom.podCenterY() : (geom.mainY() + geom.mainH() * 0.5F), 1.0F);
   }

   private boolean isInCorridor(float mx, float my) {
      if (this.geometry == null) {
         return false;
      }
      float sx = this.geometry.sourceMouseX();
      float sy = this.geometry.sourceMouseY();
      float minX = Math.min(sx, this.geometry.mainX()) - 22.0F;
      float maxX = Math.max(sx, this.geometry.mainX() + this.geometry.mainW()) + 22.0F;
      float minY = Math.min(sy, this.geometry.mainY()) - 22.0F;
      float maxY = Math.max(sy, this.geometry.mainY() + this.geometry.mainH()) + 22.0F;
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

   private void updateRipples(float dt, float mx, float my) {
      for (int i = 0; i < MAX_RIPPLES; i++) {
         int base = i * 4;
         if (this.ripples[base + 3] > 0.002F) {
            this.ripples[base + 2] += dt;
            if (this.ripples[base + 2] > 1.85F) {
               this.ripples[base + 3] = 0.0F;
            }
         }
      }
      if (Float.isNaN(this.lastTrailX)) {
         this.lastTrailX = mx;
         this.lastTrailY = my;
         return;
      }
      float dx = mx - this.lastTrailX;
      float dy = my - this.lastTrailY;
      if (dx * dx + dy * dy >= 18.0F * 18.0F && this.geometry != null && this.geometry.containsMainOrPod(mx, my, 8.0F)) {
         this.lastTrailX = mx;
         this.lastTrailY = my;
         this.pushRipple(mx, my, 0.34F);
      }
   }

   private void updateShards(float dt, int guiW, int guiH, float mx, float my) {
      if (!this.shardsInit) {
         this.shardsInit = true;
         for (int i = 0; i < MAX_SHARDS; i++) {
            int b = i * SHARD_STRIDE;
            float s1 = ((i * 73 + 19) % 100) / 100.0F;
            float s2 = ((i * 41 + 37) % 100) / 100.0F;
            this.shards[b] = s1 * guiW;
            this.shards[b + 1] = s2 * guiH;
            this.shards[b + 2] = i * 0.71F;
            this.shards[b + 3] = 4.2F + (i % 5) * 2.1F;
            float ang = i * 1.37F;
            float spd = 8.0F + (i % 4) * 5.0F;
            this.shards[b + 4] = Mth.cos(ang) * spd;
            this.shards[b + 5] = Mth.sin(ang) * spd;
            this.shards[b + 6] = 0.45F + (i % 3) * 0.22F;
            this.shards[b + 7] = (float)(i % 4);
         }
      }
      for (int i = 0; i < MAX_SHARDS; i++) {
         int b = i * SHARD_STRIDE;
         float sx = this.shards[b];
         float sy = this.shards[b + 1];
         float dx = mx - sx;
         float dy = my - sy;
         float d2 = dx * dx + dy * dy + 1600.0F;
         // 轻微光标引力偏移与轨道旋转
         float pull = 650.0F / d2;
         this.shards[b + 4] += dx * pull * dt;
         this.shards[b + 5] += dy * pull * dt;
         this.shards[b + 4] *= (float)Math.exp(-dt * 0.18);
         this.shards[b + 5] *= (float)Math.exp(-dt * 0.18);
         sx += this.shards[b + 4] * dt;
         sy += this.shards[b + 5] * dt;
         if (sx < -24.0F) sx = guiW + 24.0F;
         if (sx > guiW + 24.0F) sx = -24.0F;
         if (sy < -24.0F) sy = guiH + 24.0F;
         if (sy > guiH + 24.0F) sy = -24.0F;
         this.shards[b] = sx;
         this.shards[b + 1] = sy;
         this.shards[b + 2] += dt * (0.35F + (i % 3) * 0.22F) * (i % 2 == 0 ? 1.0F : -1.0F);
      }
   }

   public String statusSummary() {
      return "Pin=" + this.phase.name() + (this.blueprintMix > 0.5F ? "(BP)" : "(VOID)");
   }
}
