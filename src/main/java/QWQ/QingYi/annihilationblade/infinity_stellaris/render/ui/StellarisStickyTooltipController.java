package QWQ.QingYi.annihilationblade.infinity_stellaris.render.ui;

import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.ui.TooltipPinCoordinator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

/**
 * 掌中观测终端策略游戏式「环形蓄力 → 粘滞锁定」×「三拍过冲展开」×「12 槽液态水波」×「8 槽黑洞引力弯折流星群」控制器。
 * <p>
 * 核心动力学与交互闭环：
 * <ol>
 *   <li><b>三拍仪式展开</b>：满环锁定瞬间触发黑洞舱白热锁止脉冲与液颈共鸣波纹，启动二阶欠阻尼弹簧驱动外域大浑天仪过冲舒展，
 *       拉起全屏中心通透的极夜观测剧场暗角，并在 {@code 0.06~0.42s} 齐射 4 颗左上角序幕流星（含 1 颗擦掠右上黑洞舱的引力偏折流星）；</li>
 *   <li><b>8 槽真实物理弯曲流星池（0 GC）</b>：每颗流星维护 8 节点轨迹历史并以弱场史瓦西引力加速度积分，
 *       掠过液态玻璃背后时自动被玻璃厚倒角 Snell 折射，擦近黑洞观测舱时弯曲成真实相对论弧线，撞入视界外缘触发吸积微闪；</li>
 *   <li><b>黑洞观测舱滚轮无级微距变焦</b>：锁定态光标位于观测舱圆内滚动滚轮，可在 {@code 0.85× ~ 1.65×} 间平滑推近/拉远，
 *       同步作用于实时 32 步 Binet 黑洞与手绘黑洞原画，且绝不误触背包/JEI 翻页；</li>
 *   <li><b>零粘手解锁与面板内点击保护</b>：保持区覆盖源槽、梯形安全走廊与双体面板；背离移出或点击外侧/按 ESC 0ms 立即解散。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisStickyTooltipController implements TooltipPinCoordinator.PinOwner {
   public static final String PIN_OWNER_ID = "stellaris_tooltip";
   public static final StellarisStickyTooltipController INSTANCE = new StellarisStickyTooltipController();
   public static final int MAX_RIPPLES = 12;
   public static final int MAX_METEORS = 16;
   public static final int READOUT_BAR_HEIGHT = 16;
   public static final int READOUT_BAR_GAP = 6;

   static final float MAX_RIPPLE_AGE_SEC = 1.65F;
   static final float WAKE_STEP_GUI_PX = 15.0F;
   static final float LEAVE_GRACE_SEC = 0.22F;
   static final float SOURCE_HALF_EXTENT = 18.0F;
   static final float PANEL_PAD_GUI_PX = 12.0F;
   static final float GLASS_CLICK_PAD_GUI_PX = 6.0F;
   static final float FADE_IN_DURATION_SEC = 0.31F;
   static final float FADE_OUT_DURATION_SEC = 0.35F;
   static final float FAST_FADE_OUT_DURATION_SEC = 0.10F;

   public enum PinPhase {
      IDLE,
      CHARGING,
      PINNED
   }

   /** 锁定态固化的几何布局快照（GUI 逻辑像素坐标，原点左上 Y-down）。 */
   public record PinnedGeometry(
      int mainX,
      int mainY,
      int mainW,
      int mainH,
      int screenW,
      int screenH,
      boolean dualBodyPod,
      boolean podOnRight,
      boolean embeddedSkylight,
      boolean blackHoleEnabled,
      float podCenterX,
      float podCenterY,
      float podOuterRadius,
      float podInnerRadius,
      float sminBridgeGuiPx
   ) {
   }

   /** 传递给液态玻璃、外域大浑天仪与全屏剧场着色器的只读帧状态快照。 */
   public record FrameInteraction(
      float pinProgress,
      boolean pinned,
      float pinFlash,
      float armillaryExpand,
      float theaterAlpha,
      float podCaptureFlash,
      float artPodBlend,
      float podTiltMultiplier,
      float podZoom,
      float starRotRad,
      float armSpinOffsetRad,
      float bhClockSec,
      float readoutReveal,
      float visibilityAlpha,
      StellarisTooltipShowcaseController.ShowcaseState showcase,
      float[] rippleGuiXyAgeAmp,
      int rippleCount,
      float[] meteorGuiPacked,
      int meteorCount
   ) {
   }

   /** 统一计算悬浮微玻璃动态读数条（Option A）的屏幕逻辑 Y 坐标（优先主面板下方 6px，贴底时平滑翻转至上方）。 */
   public static int computeReadoutBarY(PinnedGeometry g) {
      int below = g.mainY() + g.mainH() + READOUT_BAR_GAP;
      if (below + READOUT_BAR_HEIGHT + 4 <= g.screenH()) {
         return below;
      }
      return Math.max(4, g.mainY() - READOUT_BAR_GAP - READOUT_BAR_HEIGHT);
   }



   PinPhase phase = PinPhase.IDLE;
   @Nullable Screen boundScreen;
   ItemStack pinnedStack = ItemStack.EMPTY;
   List<Component> pinnedTitle = List.of();
   @Nullable PinnedGeometry lockedGeometry;

   float sourceAnchorX;
   float sourceAnchorY;
   boolean hasEnteredPanel;
   float leaveGraceTimer;
   boolean sawBladeHoverThisFrame;
   boolean renderedPinnedThisFrame;

   // 连续动画动力学状态（含二阶欠阻尼过冲弹簧、全屏剧场暗角、滚轮微距与角动量）
   long lastUpdateNs;
   float pinProgress;
   float pinFlash;
   float armillaryExpand;
   float armillaryExpandVel;
   float theaterAlpha;
   float podCaptureFlash;
   boolean preferHandDrawnArt;
   float artPodBlend;
   float targetPodZoom = 1.0F;
   float podZoom = 1.0F;
   float starRotRad;
   float starAngularImpulse;
   // 连续积分黑洞舱时钟（熵增 0.00 K 冻结与真空衰变死寂停拍期平滑减速/停转，杜绝乘大 timeSec 的相位倒转跳变）
   float bhClockSec;
   // 左键围绕中心极坐标拖拽液态玻璃顺势拨动外域浑天仪与内腔六芒星的角动量状态
   float armSpinOffsetRad;
   float armSpinVel;
   boolean draggingGlass;
   float lastDragMouseX;
   float lastDragMouseY;
   long lastDragStepNs;

   /** 供法则演出编排器在关键中段节拍回调波纹、角动量、弹簧与专属流星编排。 */
   final StellarisTooltipShowcaseController.StageCallback showcaseCallback =
      new StellarisTooltipShowcaseController.StageCallback() {
         @Override
         public void pushRipple(float guiX, float guiY, float strength) {
            StellarisStickyTooltipController.this.pushRipple(guiX, guiY, strength);
         }

         @Override
         public void addStarImpulse(float impulse) {
            StellarisStickyTooltipController.this.starAngularImpulse = Mth.clamp(
               StellarisStickyTooltipController.this.starAngularImpulse + impulse, -4.5F, 4.8F
            );
         }

         @Override
         public void addArmillaryImpulse(float velImpulse) {
            StellarisStickyTooltipController.this.armillaryExpandVel = Math.max(
               StellarisStickyTooltipController.this.armillaryExpandVel, velImpulse
            );
         }

         @Override
         public void triggerPinFlash(float strength) {
            StellarisStickyTooltipController.this.pinFlash = Math.max(
               StellarisStickyTooltipController.this.pinFlash, Mth.clamp(strength, 0.0F, 1.0F)
            );
         }

         @Override
         public void spawnCryoShards(float originGuiX, float originGuiY) {
            PinnedGeometry g = StellarisStickyTooltipController.this.activeLawGeom();
            if (g != null) {
               StellarisTooltipMeteorSim.spawnCryoShardMeteors(StellarisStickyTooltipController.this, originGuiX, originGuiY);
            }
         }

         @Override
         public void spawnGammaVolley(float originGuiX, float originGuiY) {
            PinnedGeometry g = StellarisStickyTooltipController.this.activeLawGeom();
            if (g != null) {
               StellarisTooltipMeteorSim.spawnGammaVolleyMeteors(StellarisStickyTooltipController.this, g, originGuiX, originGuiY);
            }
         }

         @Override
         public void spawnGammaBeamSparks(float cannonGuiX, float cannonGuiY, float dirGuiX, float dirGuiY, int count, boolean grazeBlackHole) {
            PinnedGeometry g = StellarisStickyTooltipController.this.activeLawGeom();
            if (g != null) {
               StellarisTooltipMeteorSim.spawnGammaBeamSparkMeteors(StellarisStickyTooltipController.this, g, cannonGuiX, cannonGuiY, dirGuiX, dirGuiY, count, grazeBlackHole);
            }
         }

         @Override
         public void spawnVacuumInfall() {
            PinnedGeometry g = StellarisStickyTooltipController.this.activeLawGeom();
            if (g != null) {
               StellarisTooltipMeteorSim.spawnVacuumInfallMeteors(StellarisStickyTooltipController.this, g);
            }
         }

         @Override
         public void spawnVacuumEscape(float originGuiX, float originGuiY) {
            PinnedGeometry g = StellarisStickyTooltipController.this.activeLawGeom();
            if (g != null) {
               StellarisTooltipMeteorSim.spawnVacuumEscapeMeteors(StellarisStickyTooltipController.this, g, originGuiX, originGuiY);
            }
         }

         @Override
         public void spawnResonanceMeteor() {
            PinnedGeometry g = StellarisStickyTooltipController.this.activeLawGeom();
            if (g != null) {
               StellarisTooltipMeteorSim.spawnMeteor(StellarisStickyTooltipController.this, g, false, true);
            }
         }
      };

   @Nullable PinnedGeometry debugLawGeom;

   // 12 槽解析液态水波池（GUI 逻辑坐标：x, y, ageSec, strength）
   final float[] rippleBuf = new float[MAX_RIPPLES * 4];
   int nextRippleSlot;
   float lastWakeMouseX = Float.NaN;
   float lastWakeMouseY = Float.NaN;
   float debugWaveCooldown;

   // 8 槽真实引力弯折流星池与序幕编排计时器
   final StellarisTooltipMeteorSim.MeteorSlot[] meteors = new StellarisTooltipMeteorSim.MeteorSlot[MAX_METEORS];
   final float[] meteorPackedBuf = new float[MAX_METEORS * 8];
   int prologueRemaining;
   float prologueTimer;
   float ambientMeteorTimer;
   int meteorRngState = 0x57E11A9F;
   int nextMeteorSlot;
   /** 记录按下阶段已被观测终端吞掉的鼠标按键位掩码，确保随后的拖拽与抬起（JEI 查配方触发点）也被成对拦截。 */
   int suppressedMouseButtonsMask;
   /** 记录锁定态按下 ESC 解除锁定时是否需要成对吞掉抬起事件，避免误关底层箱子界面。 */
   boolean suppressedEscRelease;
   /** 平滑淡入淡出线性进度（0=完全隐去, 1=完全显影）及缓存的退场残影几何快照。 */
   float visibilityProgress;
   boolean visibilityOpening;
   boolean sawOtherTooltipThisFrame;
   @Nullable
   Screen lastRenderedScreen;
   ItemStack lastRenderedStack = ItemStack.EMPTY;
   List<Component> lastRenderedTitle = List.of();
   @Nullable
   PinnedGeometry lastRenderedGeometry;

   private StellarisStickyTooltipController() {
      for (int i = 0; i < MAX_METEORS; i++) {
         this.meteors[i] = new StellarisTooltipMeteorSim.MeteorSlot();
      }
      TooltipPinCoordinator.INSTANCE.registerOwner(this);
   }

   @Override
   public String ownerId() { return PIN_OWNER_ID; }

   @Override
   public void releasePin(boolean immediate) {
      if (immediate) { this.reset(); } else if (this.phase != PinPhase.IDLE) { this.unpin(); }
   }

   public PinPhase phase() {
      return this.phase;
   }

   public boolean isPinned() {
      return this.phase == PinPhase.PINNED && this.lockedGeometry != null && !this.pinnedStack.isEmpty();
   }

   public boolean isPreferringHandDrawnArt() {
      return this.preferHandDrawnArt;
   }

   @Nullable
   public PinnedGeometry lockedGeometry() {
      return this.lockedGeometry;
   }

   public ItemStack pinnedStack() {
      return this.pinnedStack;
   }

   public List<Component> pinnedTitle() {
      return this.pinnedTitle;
   }

   /** 返回供 ScreenEvent.Render.Post 顶层绘制（锁定态或平滑淡出态）使用的几何布局快照。 */
   @Nullable
   public PinnedGeometry renderPostGeometry() {
      return this.isPinned() ? this.lockedGeometry : this.lastRenderedGeometry;
   }

   /** 返回供 ScreenEvent.Render.Post 顶层绘制使用的物品栈快照。 */
   public ItemStack renderPostStack() {
      return this.isPinned() ? this.pinnedStack : this.lastRenderedStack;
   }

   /** 返回供 ScreenEvent.Render.Post 顶层绘制使用的标题快照。 */
   public List<Component> renderPostTitle() {
      return this.isPinned() ? this.pinnedTitle : this.lastRenderedTitle;
   }

   /** 通知控制器本帧已有其他物品的 Tooltip 正在显示，若当前处于淡出态则自动加速交叉淡出不遮挡新提示。 */
   public void notifyOtherTooltipThisFrame() {
      this.sawOtherTooltipThisFrame = true;
   }

   /** 根据淡入/淡出方向映射为缓动视觉透明度：淡入走柔和三次缓出（灵动显现），淡出走光滑 Hermite 曲线。 */
   public float visibilityAlpha() {
      float t = Mth.clamp(this.visibilityProgress, 0.0F, 1.0F);
      if (this.visibilityOpening) {
         float omt = 1.0F - t;
         return 1.0F - omt * omt * omt;
      }
      return t * t * (3.0F - 2.0F * t);
   }

   public void markRenderedPinnedThisFrame() {
      this.renderedPinnedThisFrame = true;
   }

   public boolean wasRenderedPinnedThisFrame() {
      return this.renderedPinnedThisFrame;
   }

   public int activeRippleCount() {
      int n = 0;
      for (int i = 0; i < MAX_RIPPLES; i++) {
         int base = i * 4;
         if (this.rippleBuf[base + 3] > 0.005F && this.rippleBuf[base + 2] <= MAX_RIPPLE_AGE_SEC) {
            n++;
         }
      }
      return n;
   }

   public int activeMeteorCount() {
      int n = 0;
      for (StellarisTooltipMeteorSim.MeteorSlot m : this.meteors) {
         if (m.active) {
            n++;
         }
      }
      return n;
   }

   public String statusSummary() {
      return String.format(
         "Pin=%s(%.0f%%) Rip=%d Met=%d Zoom=%.2fx Art=%s",
         this.phase.name(),
         this.pinProgress * 100.0F,
         this.activeRippleCount(),
         this.activeMeteorCount(),
         this.podZoom,
         this.preferHandDrawnArt ? "HAND" : "LIVE"
      );
   }

   /** 立即清空所有锁定、水波与流星剧场状态（切屏、关闭容器、资源重载时调用）。 */
   public void reset() {
      this.phase = PinPhase.IDLE;
      this.boundScreen = null;
      this.pinnedStack = ItemStack.EMPTY;
      this.pinnedTitle = List.of();
      this.lockedGeometry = null;
      this.hasEnteredPanel = false;
      this.leaveGraceTimer = 0.0F;
      this.sawBladeHoverThisFrame = false;
      this.renderedPinnedThisFrame = false;
      this.pinProgress = 0.0F;
      this.pinFlash = 0.0F;
      this.armillaryExpand = 0.0F;
      this.armillaryExpandVel = 0.0F;
      this.theaterAlpha = 0.0F;
      this.podCaptureFlash = 0.0F;
      this.targetPodZoom = 1.0F;
      this.podZoom = 1.0F;
      this.prologueRemaining = 0;
      this.suppressedMouseButtonsMask = 0;
      this.suppressedEscRelease = false;
      this.visibilityProgress = 0.0F;
      this.visibilityOpening = false;
      this.sawOtherTooltipThisFrame = false;
      this.armSpinVel = 0.0F;
      this.draggingGlass = false;
      this.lastDragStepNs = 0L;
      this.debugLawGeom = null;
      this.clearFadeCache();
      StellarisTooltipMeteorSim.clearRipples(this);
      StellarisTooltipMeteorSim.clearMeteors(this);
      StellarisTooltipShowcaseController.INSTANCE.reset();
      TooltipPinCoordinator.INSTANCE.notifyReleased(PIN_OWNER_ID);
   }

   /** 解除锁定并进入平滑淡出态（不粘手、零输入阻断，同时保留残影几何与衰减中的流星/浑天仪平滑消散）。 */
   public void unpin() {
      if (this.lockedGeometry != null && !this.pinnedStack.isEmpty()) {
         this.lastRenderedGeometry = this.lockedGeometry;
         this.lastRenderedStack = this.pinnedStack.copy();
         this.lastRenderedTitle = this.pinnedTitle;
         if (this.boundScreen != null) {
            this.lastRenderedScreen = this.boundScreen;
         }
      }
      this.phase = PinPhase.IDLE;
      this.boundScreen = null;
      this.pinnedStack = ItemStack.EMPTY;
      this.pinnedTitle = List.of();
      this.lockedGeometry = null;
      this.hasEnteredPanel = false;
      this.leaveGraceTimer = 0.0F;
      this.pinProgress = 0.0F;
      this.pinFlash = 0.0F;
      this.armillaryExpandVel = 0.0F;
      this.podCaptureFlash = 0.0F;
      this.targetPodZoom = 1.0F;
      this.prologueRemaining = 0;
      this.visibilityOpening = false;
      this.draggingGlass = false;
      this.lastDragStepNs = 0L;
      this.lastWakeMouseX = Float.NaN;
      this.lastWakeMouseY = Float.NaN;
      StellarisTooltipShowcaseController.INSTANCE.onUnpinned();
      TooltipPinCoordinator.INSTANCE.notifyReleased(PIN_OWNER_ID);
   }

   void clearFadeCache() {
      this.lastRenderedScreen = null;
      this.lastRenderedStack = ItemStack.EMPTY;
      this.lastRenderedTitle = List.of();
      this.lastRenderedGeometry = null;
   }

   public boolean onBladeTooltipHovered(
      @Nullable Screen currentScreen,
      ItemStack stack,
      List<Component> titleOnly,
      PinnedGeometry candidateGeom,
      int mouseX,
      int mouseY,
      boolean stickyEnabled,
      float chargeSeconds,
      boolean liveBlackHoleAllowed
   ) {
      this.sawBladeHoverThisFrame = true;
      float dt = this.consumeDt();

      if (this.lastRenderedScreen != null && this.lastRenderedScreen != currentScreen) {
         this.reset();
      }

      // 无论是否启用粘滞锁定，悬停无尽星空时均平滑淡入并刷新退场缓存（支持半途淡出无缝折返淡入）
      this.visibilityOpening = true;
      this.visibilityProgress = Mth.clamp(this.visibilityProgress + dt / FADE_IN_DURATION_SEC, 0.0F, 1.0F);
      this.lastRenderedScreen = currentScreen;
      this.lastRenderedStack = stack.copy();
      this.lastRenderedTitle = titleOnly;
      this.lastRenderedGeometry = candidateGeom;

      StellarisTooltipShowcaseController.INSTANCE.updateLiveCursor((float)mouseX, (float)mouseY, false);
      this.advanceTimers(dt, liveBlackHoleAllowed, candidateGeom);

      if (!stickyEnabled || currentScreen == null) {
         if (this.phase != PinPhase.IDLE) {
            this.unpin();
            this.visibilityOpening = true;
         }
         return false;
      }

      if (this.boundScreen != null && this.boundScreen != currentScreen) {
         this.reset();
         this.visibilityOpening = true;
         this.visibilityProgress = Mth.clamp(dt / FADE_IN_DURATION_SEC, 0.0F, 1.0F);
         this.lastRenderedScreen = currentScreen;
         this.lastRenderedStack = stack.copy();
         this.lastRenderedTitle = titleOnly;
         this.lastRenderedGeometry = candidateGeom;
      }

      if (this.phase == PinPhase.PINNED) {
         this.pinnedStack = stack.copy();
         this.pinnedTitle = titleOnly;
         if (this.lockedGeometry != null) {
            this.lastRenderedGeometry = this.lockedGeometry;
         }
         return true;
      }

      if (this.phase == PinPhase.IDLE) {
         this.phase = PinPhase.CHARGING;
         this.boundScreen = currentScreen;
         this.sourceAnchorX = mouseX;
         this.sourceAnchorY = mouseY;
         this.pinProgress = 0.0F;
      } else {
         float distSq = (mouseX - this.sourceAnchorX) * (mouseX - this.sourceAnchorX)
            + (mouseY - this.sourceAnchorY) * (mouseY - this.sourceAnchorY);
         if (distSq > 26.0F * 26.0F) {
            this.sourceAnchorX = mouseX;
            this.sourceAnchorY = mouseY;
            this.pinProgress = 0.0F;
         }
      }

      this.pinnedStack = stack.copy();
      this.pinnedTitle = titleOnly;
      this.lockedGeometry = candidateGeom;

      float safeDuration = Math.max(0.25F, chargeSeconds);
      float accel = Screen.hasAltDown() ? 6.0F : 1.0F;
      this.pinProgress = Mth.clamp(this.pinProgress + (dt / safeDuration) * accel, 0.0F, 1.0F);

      if (this.pinProgress >= 1.0F) {
         this.promoteToPinned(currentScreen, stack, titleOnly, candidateGeom, mouseX, mouseY);
         return true;
      }
      return false;
   }

   public boolean shouldSuppressOtherTooltip(@Nullable Screen currentScreen, int mouseX, int mouseY) {
      if (!this.isPinned()) {
         return false;
      }
      if (currentScreen == null || currentScreen != this.boundScreen) {
         this.reset();
         return false;
      }
      PinnedGeometry g = this.lockedGeometry;
      if (g == null) {
         this.unpin();
         return false;
      }
      if (StellarisTooltipMeteorSim.isInsideGlassBody(this, g, mouseX, mouseY, PANEL_PAD_GUI_PX)
         || StellarisTooltipMeteorSim.isInsideSourceZone(this, mouseX, mouseY)
         || StellarisTooltipMeteorSim.isInsideCorridor(this, g, mouseX, mouseY)) {
         return true;
      }
      this.unpin();
      return false;
   }

   public boolean tickOnScreenRenderPost(
      @Nullable Screen currentScreen,
      int mouseX,
      int mouseY,
      boolean stickyEnabled,
      boolean liveBlackHoleAllowed
   ) {
      this.renderedPinnedThisFrame = false;
      float dt = this.consumeDt();
      boolean sawHover = this.sawBladeHoverThisFrame;
      boolean sawOther = this.sawOtherTooltipThisFrame;
      this.sawBladeHoverThisFrame = false;
      this.sawOtherTooltipThisFrame = false;

      if (currentScreen == null
         || (this.boundScreen != null && this.boundScreen != currentScreen)
         || (this.lastRenderedScreen != null && this.lastRenderedScreen != currentScreen)) {
         if (this.phase != PinPhase.IDLE || this.visibilityProgress > 0.0F) {
            this.reset();
         }
         return false;
      }

      if (!stickyEnabled && this.phase != PinPhase.IDLE) {
         this.unpin();
      }

      PinnedGeometry activeGeom = this.lockedGeometry != null ? this.lockedGeometry : this.lastRenderedGeometry;
      StellarisTooltipShowcaseController.INSTANCE.updateLiveCursor((float)mouseX, (float)mouseY, false);
      this.advanceTimers(dt, liveBlackHoleAllowed, activeGeom);

      if (this.phase == PinPhase.CHARGING) {
         if (sawHover) {
            // 本帧已由 RenderTooltipEvent.Pre 绘制完毕，不重复绘制
            return false;
         }
         // 蓄力中途移走鼠标：退出蓄力态并自然衔接到下方平滑淡出分支
         this.phase = PinPhase.IDLE;
         this.pinProgress = 0.0F;
         this.boundScreen = null;
         this.pinnedStack = ItemStack.EMPTY;
         this.pinnedTitle = List.of();
         this.lockedGeometry = null;
         this.visibilityOpening = false;
      }

      if (this.phase == PinPhase.PINNED) {
         if (this.lockedGeometry == null || this.pinnedStack.isEmpty()) {
            this.unpin();
         } else {
            this.visibilityOpening = true;
            this.visibilityProgress = Mth.clamp(this.visibilityProgress + dt / FADE_IN_DURATION_SEC, 0.0F, 1.0F);

            PinnedGeometry g = this.lockedGeometry;
            // 在按住左键拖拽液态玻璃期间，基于面板中心极坐标角位移 1:1 拨动外域浑天仪与内腔六芒星（同向绕圈不倒转）
            if (this.draggingGlass) {
               Minecraft mcWin = Minecraft.getInstance();
               boolean leftStillDown = mcWin != null
                  && mcWin.getWindow() != null
                  && GLFW.glfwGetMouseButton(mcWin.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
               if (!leftStillDown) {
                  this.draggingGlass = false;
               } else {
                  StellarisTooltipMeteorSim.updateGlassDragRotation(this, g, mouseX, mouseY);
               }
            }
            boolean inGlass = StellarisTooltipMeteorSim.isInsideGlassBody(this, g, mouseX, mouseY, 2.0F);
            boolean inGlassPad = inGlass || StellarisTooltipMeteorSim.isInsideGlassBody(this, g, mouseX, mouseY, PANEL_PAD_GUI_PX);
            boolean inSource = StellarisTooltipMeteorSim.isInsideSourceZone(this, mouseX, mouseY);
            boolean inCorridor = StellarisTooltipMeteorSim.isInsideCorridor(this, g, mouseX, mouseY);

            if (inGlass) {
               this.hasEnteredPanel = true;
               this.leaveGraceTimer = 0.0F;
               StellarisTooltipMeteorSim.emitWakeRippleIfMoved(this, mouseX, mouseY);
               return true;
            }

            if (inGlassPad || inSource || inCorridor) {
               this.leaveGraceTimer = 0.0F;
               this.lastWakeMouseX = Float.NaN;
               this.lastWakeMouseY = Float.NaN;
               return true;
            }

            boolean shouldUnpinNow = false;
            if (!this.hasEnteredPanel) {
               float dx = mouseX - this.sourceAnchorX;
               float dy = mouseY - this.sourceAnchorY;
               float panelCx = g.mainX() + g.mainW() * 0.5F;
               float panelCy = g.mainY() + g.mainH() * 0.5F;
               float toPx = panelCx - this.sourceAnchorX;
               float toPy = panelCy - this.sourceAnchorY;
               float dLen = Mth.sqrt(dx * dx + dy * dy);
               float tLen = Math.max(1.0F, Mth.sqrt(toPx * toPx + toPy * toPy));
               float dot = dLen > 1.0F ? ((dx * toPx + dy * toPy) / (dLen * tLen)) : 0.0F;
               if (dLen > 14.0F && dot < 0.20F) {
                  shouldUnpinNow = true;
               }
            }
            if (!shouldUnpinNow) {
               this.leaveGraceTimer += dt;
               if (this.leaveGraceTimer >= LEAVE_GRACE_SEC) {
                  shouldUnpinNow = true;
               }
            }
            if (!shouldUnpinNow) {
               return true;
            }
            // 解锁后不突兀消失：落入下方 IDLE 平滑淡出流程
            this.unpin();
         }
      }

      // IDLE 态：若本帧正在悬停无尽星空（非粘滞模式），已由 RenderTooltipEvent.Pre 绘制完毕
      if (sawHover) {
         return false;
      }

      // 平滑淡出态：鼠标移走或刚解锁，在 0.25s（划到相邻物品提示时加速至 0.10s）内平滑消散
      if (this.visibilityProgress > 0.002F
         && this.lastRenderedGeometry != null
         && !this.lastRenderedStack.isEmpty()
         && this.lastRenderedScreen == currentScreen) {
         this.visibilityOpening = false;
         float fadeSec = sawOther ? FAST_FADE_OUT_DURATION_SEC : FADE_OUT_DURATION_SEC;
         this.visibilityProgress = Math.max(0.0F, this.visibilityProgress - dt / fadeSec);
         if (this.visibilityProgress > 0.002F) {
            return true;
         }
         this.visibilityProgress = 0.0F;
         this.theaterAlpha = 0.0F;
         this.armillaryExpand = 0.0F;
         this.clearFadeCache();
         StellarisTooltipMeteorSim.clearRipples(this);
         StellarisTooltipMeteorSim.clearMeteors(this);
      } else if (this.lastRenderedGeometry != null) {
         this.visibilityProgress = 0.0F;
         this.clearFadeCache();
      }
      return false;
   }

   public boolean onMouseButtonPressed(
      @Nullable Screen currentScreen, double mouseX, double mouseY, int button, boolean stickyEnabled, boolean liveBlackHoleAllowed
   ) {
      return StellarisStickyTooltipInput.onMouseButtonPressed(this, currentScreen, mouseX, mouseY, button, stickyEnabled, liveBlackHoleAllowed);
   }

   public boolean onMouseButtonReleased(@Nullable Screen currentScreen, double mouseX, double mouseY, int button) {
      return StellarisStickyTooltipInput.onMouseButtonReleased(this, currentScreen, mouseX, mouseY, button);
   }

   public boolean onMouseDragged(@Nullable Screen currentScreen, double mouseX, double mouseY, int button) {
      return StellarisStickyTooltipInput.onMouseDragged(this, currentScreen, mouseX, mouseY, button);
   }

   public boolean onMouseScrolled(@Nullable Screen currentScreen, double mouseX, double mouseY, double scrollDelta, boolean stickyEnabled) {
      return StellarisStickyTooltipInput.onMouseScrolled(this, currentScreen, mouseX, mouseY, scrollDelta, stickyEnabled);
   }

   public boolean onKeyPressed(int keyCode) {
      return StellarisStickyTooltipInput.onKeyPressed(this, keyCode);
   }

   public boolean onKeyReleased(int keyCode) {
      return StellarisStickyTooltipInput.onKeyReleased(this, keyCode);
   }

   void markMouseButtonSuppressed(int button) {
      if (button >= 0 && button < 16) {
         this.suppressedMouseButtonsMask |= (1 << button);
      }
   }

   boolean isMouseButtonSuppressed(int button) {
      return button >= 0 && button < 16 && (this.suppressedMouseButtonsMask & (1 << button)) != 0;
   }

   boolean consumeSuppressedMouseButton(int button) {
      if (button >= 0 && button < 16) {
         int bit = 1 << button;
         if ((this.suppressedMouseButtonsMask & bit) != 0) {
            this.suppressedMouseButtonsMask &= ~bit;
            return true;
         }
      }
      return false;
   }

   /** 供 {@code /stellaris debug test tooltip pinned|art|law_*} 在 3D 实景预览中完整演播锁定剧场、五大法则与引力弯折流星群。 */
   public FrameInteraction buildDebugInteraction(
      LiquidGlassTooltipPass.DebugPreviewMode mode,
      PinnedGeometry geom,
      float mouseX,
      float mouseY,
      boolean liveBlackHoleAllowed
   ) {
      float dt = this.consumeDt();
      this.debugLawGeom = geom;
      StellarisTooltipMeteorSim.advanceRippleAges(this, dt);
      boolean debugPinned = mode.isPinnedPreview();
      StellarisTooltipShowcaseController showcaseCtrl = StellarisTooltipShowcaseController.INSTANCE;
      StellarisTooltipShowcaseController.LawType debugLaw = mode.debugLawType();
      showcaseCtrl.updateLiveCursor(mouseX, mouseY, debugLaw == StellarisTooltipShowcaseController.LawType.GAMMA_THUNDERBURST);
      if (debugLaw != StellarisTooltipShowcaseController.LawType.NONE) {
         showcaseCtrl.tickDebugLawLoop(dt, debugLaw, geom, this.showcaseCallback);
      } else {
         showcaseCtrl.tickDebugLawLoop(dt, StellarisTooltipShowcaseController.LawType.NONE, geom, this.showcaseCallback);
      }
      showcaseCtrl.tick(dt, debugPinned, geom, this.showcaseCallback);
      StellarisTooltipShowcaseController.ShowcaseState sc = showcaseCtrl.snapshotState();

      float baseOmega = debugPinned ? 0.32F : 0.22F;
      StellarisTooltipMeteorSim.advanceStarRotation(this, dt, baseOmega, sc.hexFreezeFactor());
      StellarisTooltipMeteorSim.advanceArmillarySpin(this, dt, sc.hexFreezeFactor());
      this.advanceBlackHoleClock(dt, sc);
      if (this.podCaptureFlash > 0.001F) {
         this.podCaptureFlash *= (float)Math.exp(-dt * 4.8);
      }

      if (debugPinned) {
         // 调试态亦应用二阶弹簧驱动真空衰变/弦切的浑天仪过冲回弹
         float force = (1.0F - this.armillaryExpand) * 115.0F - this.armillaryExpandVel * 13.2F;
         this.armillaryExpandVel += force * dt;
         this.armillaryExpand = Mth.clamp(this.armillaryExpand + this.armillaryExpandVel * dt, 0.80F, 1.15F);
         if (this.armillaryExpand < 0.85F) {
            this.armillaryExpand = 1.0F;
         }

         if (mode == LiquidGlassTooltipPass.DebugPreviewMode.PINNED) {
            StellarisTooltipMeteorSim.emitWakeRippleIfMoved(this, mouseX, mouseY);
            this.debugWaveCooldown -= dt;
            if (this.debugWaveCooldown <= 0.0F) {
               this.debugWaveCooldown = 2.4F;
               this.pushRipple(geom.mainX() + geom.mainW() * 0.5F, geom.mainY() + geom.mainH() * 0.5F, 0.92F);
               this.starAngularImpulse = Math.min(2.0F, this.starAngularImpulse + 0.95F);
            }
         }
         StellarisTooltipMeteorSim.tickMeteors(this, dt, geom, true, sc.gravityBoost(), sc.meteorTimeScale());
         int packedMeteors = StellarisTooltipMeteorSim.packMeteors(this);
         float artBlend = (mode == LiquidGlassTooltipPass.DebugPreviewMode.ART || !liveBlackHoleAllowed) ? 1.0F : 0.0F;
         return new FrameInteraction(
            1.0F, true, Math.max(this.pinFlash, mode == LiquidGlassTooltipPass.DebugPreviewMode.PINNED ? 0.14F : 0.0F),
            this.armillaryExpand, 1.0F, this.podCaptureFlash,
            artBlend, 1.85F, 1.0F, this.starRotRad, this.armSpinOffsetRad, this.bhClockSec, 1.0F, 1.0F,
            sc,
            this.rippleBuf, MAX_RIPPLES,
            this.meteorPackedBuf, packedMeteors
         );
      }

      float artBlend = liveBlackHoleAllowed ? 0.0F : 1.0F;
      return new FrameInteraction(
         0.0F, false, 0.0F, 0.0F, 0.0F, 0.0F,
         artBlend, 1.0F, 1.0F, this.starRotRad, 0.0F, this.bhClockSec, 0.0F, 1.0F,
         StellarisTooltipShowcaseController.ShowcaseState.IDLE,
         this.rippleBuf, 0,
         this.meteorPackedBuf, 0
      );
   }

   /** 生成当前正常/锁定/平滑淡出帧的完整交互快照供四套着色器与渲染器消费。 */
   public FrameInteraction snapshotInteraction(boolean liveBlackHoleAllowed) {
      boolean pinnedNow = this.phase == PinPhase.PINNED;
      float effectiveArtBlend = liveBlackHoleAllowed ? this.artPodBlend : 1.0F;
      float tiltMul = pinnedNow ? 1.85F : 1.0F;
      int rCount = (pinnedNow || this.activeRippleCount() > 0) ? MAX_RIPPLES : 0;
      int mCount = (this.theaterAlpha > 0.005F) ? StellarisTooltipMeteorSim.packMeteors(this) : 0;
      StellarisTooltipShowcaseController showcaseCtrl = StellarisTooltipShowcaseController.INSTANCE;
      return new FrameInteraction(
         this.pinProgress,
         pinnedNow,
         this.pinFlash,
         this.armillaryExpand,
         this.theaterAlpha,
         this.podCaptureFlash,
         effectiveArtBlend,
         tiltMul,
         this.podZoom,
         this.starRotRad,
         this.armSpinOffsetRad,
         this.bhClockSec,
         showcaseCtrl.readoutReveal(),
         this.visibilityAlpha(),
         showcaseCtrl.snapshotState(),
         this.rippleBuf,
         rCount,
         this.meteorPackedBuf,
         mCount
      );
   }

   /** 蓄力满环进入锁定态：执行 0.45s 三拍仪式展开编排（脉冲水波 → 过冲弹簧浑天仪 → 左上角序幕流星群）。 */
   void promoteToPinned(
      Screen screen,
      ItemStack stack,
      List<Component> titleOnly,
      PinnedGeometry geom,
      int mouseX,
      int mouseY
   ) {
      this.phase = PinPhase.PINNED;
      this.boundScreen = screen;
      this.pinnedStack = stack.copy();
      this.pinnedTitle = titleOnly;
      this.lockedGeometry = geom;
      this.pinProgress = 1.0F;
      this.pinFlash = 1.0F;
      this.hasEnteredPanel = false;
      this.leaveGraceTimer = 0.0F;
      this.lastWakeMouseX = mouseX;
      this.lastWakeMouseY = mouseY;

      // 第 1 拍（0.00s）：观测舱白热脉冲 + 锁止共鸣波纹 + 六芒星角动量轻推
      this.starAngularImpulse = Math.min(2.0F, this.starAngularImpulse + 0.95F);
      if (geom.blackHoleEnabled()) {
         this.pushRipple(geom.podCenterX(), geom.podCenterY(), 0.78F);
      } else {
         this.pushRipple(geom.mainX() + geom.mainW() * 0.5F, geom.mainY() + geom.mainH() * 0.5F, 0.72F);
      }

      // 第 2 拍（0.04s）：二阶欠阻尼弹簧注入初速，驱动外域大浑天仪过冲舒展至 ~1.07 再平滑回弹稳停 1.00
      this.armillaryExpandVel = Math.max(this.armillaryExpandVel, 4.4F);

      // 第 3 拍（0.04~0.55s）：排入 7 颗左上角序幕流星齐射（其中第 2/5 颗精准擦掠右上黑洞舱上演引力弯折首秀）
      this.prologueRemaining = 7;
      this.prologueTimer = 0.04F;
      this.ambientMeteorTimer = 0.34F;
      TooltipPinCoordinator.INSTANCE.claimPin(PIN_OWNER_ID, false);
   }

   float consumeDt() {
      long now = System.nanoTime();
      if (this.lastUpdateNs == 0L) {
         this.lastUpdateNs = now;
         return 0.016F;
      }
      float dt = (float)((now - this.lastUpdateNs) * 1.0e-9);
      this.lastUpdateNs = now;
      return Mth.clamp(dt, 0.0F, 0.08F);
   }

   void advanceTimers(float dt, boolean liveBlackHoleAllowed, @Nullable PinnedGeometry geom) {
      if (dt <= 0.0F) {
         return;
      }
      if (this.pinFlash > 0.001F) {
         this.pinFlash *= (float)Math.exp(-dt * 4.4);
         if (this.pinFlash < 0.002F) {
            this.pinFlash = 0.0F;
         }
      }
      if (this.podCaptureFlash > 0.001F) {
         this.podCaptureFlash *= (float)Math.exp(-dt * 5.2);
         if (this.podCaptureFlash < 0.002F) {
            this.podCaptureFlash = 0.0F;
         }
      }

      // 外域浑天仪二阶欠阻尼过冲弹簧（stiffness=115, damping=13.2 → ζ≈0.61，约 0.42s 平滑过冲回弹定格）
      boolean pinnedNow = (this.phase == PinPhase.PINNED);
      if (pinnedNow) {
         float target = 1.0F;
         float force = (target - this.armillaryExpand) * 115.0F - this.armillaryExpandVel * 13.2F;
         this.armillaryExpandVel += force * dt;
         this.armillaryExpand = Mth.clamp(this.armillaryExpand + this.armillaryExpandVel * dt, 0.0F, 1.15F);
         if (Math.abs(target - this.armillaryExpand) < 0.0015F && Math.abs(this.armillaryExpandVel) < 0.005F) {
            this.armillaryExpand = target;
            this.armillaryExpandVel = 0.0F;
         }
      } else {
         this.armillaryExpandVel = 0.0F;
         this.armillaryExpand *= (float)Math.exp(-dt * 11.0);
         if (this.armillaryExpand < 0.002F) {
            this.armillaryExpand = 0.0F;
         }
      }

      // 全屏极夜观测剧场暗角平滑淡入
      float targetTheater = pinnedNow ? 1.0F : 0.0F;
      this.theaterAlpha += (targetTheater - this.theaterAlpha) * (1.0F - (float)Math.exp(-dt * (pinnedNow ? 7.8F : 14.0F)));
      if (Math.abs(targetTheater - this.theaterAlpha) < 0.002F) {
         this.theaterAlpha = targetTheater;
      }

      // 黑洞观测舱双模平滑交叉淡入 & 滚轮无级微距变焦阻尼
      float targetArt = (!liveBlackHoleAllowed || this.preferHandDrawnArt) ? 1.0F : 0.0F;
      this.artPodBlend += (targetArt - this.artPodBlend) * (1.0F - (float)Math.exp(-dt * 7.2));
      if (Math.abs(targetArt - this.artPodBlend) < 0.002F) {
         this.artPodBlend = targetArt;
      }

      this.podZoom += (this.targetPodZoom - this.podZoom) * (1.0F - (float)Math.exp(-dt * 12.0));
      if (Math.abs(this.targetPodZoom - this.podZoom) < 0.002F) {
         this.podZoom = this.targetPodZoom;
      }

      // 推进 5+1 法则微缩演出时间轴与落星共鸣状态
      StellarisTooltipShowcaseController.INSTANCE.tick(dt, pinnedNow, geom, this.showcaseCallback);
      StellarisTooltipShowcaseController.ShowcaseState sc = StellarisTooltipShowcaseController.INSTANCE.snapshotState();

      // 连续积分六芒星旋转角、外域拖拽角动量与黑洞舱物理时钟（熵增 0.00 K 与真空衰变死寂停拍期平滑冻结）
      float baseOmega = pinnedNow ? 0.32F : 0.22F;
      StellarisTooltipMeteorSim.advanceStarRotation(this, dt, baseOmega, sc.hexFreezeFactor());
      StellarisTooltipMeteorSim.advanceArmillarySpin(this, dt, sc.hexFreezeFactor());
      this.advanceBlackHoleClock(dt, sc);

      StellarisTooltipMeteorSim.advanceRippleAges(this, dt);

      // 锁定态运行 16 槽流星生成与积分；支持熵增冰封/真空停拍慢放凝滞与真空衰变 3.6× 史瓦西向心吸扯
      if (geom != null && (pinnedNow || this.activeMeteorCount() > 0)) {
         StellarisTooltipMeteorSim.tickMeteors(this, dt, geom, pinnedNow, sc.gravityBoost(), sc.meteorTimeScale());
      }
   }

   void advanceBlackHoleClock(float dt, StellarisTooltipShowcaseController.ShowcaseState sc) {
      if (dt <= 0.0F) {
         return;
      }
      float speed = 1.0F - Mth.clamp(sc.bhSpinFreeze(), 0.0F, 0.96F) * 0.93F + Mth.clamp(sc.bhAccretionSurge(), 0.0F, 1.5F) * 0.55F;
      this.bhClockSec += dt * Math.max(0.04F, speed);
      if (this.bhClockSec > 600.0F) {
         this.bhClockSec -= 600.0F;
      }
   }

   @Nullable
   PinnedGeometry activeLawGeom() {
      if (this.lockedGeometry != null) {
         return this.lockedGeometry;
      }
      if (this.debugLawGeom != null) {
         return this.debugLawGeom;
      }
      return this.lastRenderedGeometry;
   }


   public void pushRipple(float guiX, float guiY, float strength) {
      StellarisTooltipMeteorSim.pushRipple(this, guiX, guiY, strength);
   }
}
