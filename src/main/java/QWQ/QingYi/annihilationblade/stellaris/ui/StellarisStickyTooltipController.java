package QWQ.QingYi.annihilationblade.stellaris.ui;

import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisConfigSnapshot;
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
 * 掌中观测终端策略游戏式「环形蓄力 → 粘滞锁定」×「三拍过冲展开」×「12 槽液态水波」×「8 槽黑洞引力弯折流星群」控制器（Step 8.3）。
 * <p>
 * 核心动力学与交互闭环：
 * <ol>
 *   <li><b>三拍仪式展开</b>：满环锁定瞬间触发黑洞舱白热锁止脉冲与液颈共鸣波纹，启动二阶欠阻尼弹簧驱动外域大浑天仪过冲舒展，
 *       拉起全屏中心通透的极夜观测剧场暗角，并在 {@code 0.06~0.42s} 齐射 4 颗左上角序幕流星（含 1 颗擦掠右上黑洞舱的引力偏折流星）；</li>
 *   <li><b>8 槽真实物理弯曲流星池（0 GC）</b>：每颗流星维护 8 节点轨迹历史并以弱场史瓦西引力加速度积分，
 *       掠过液态玻璃背后时自动被玻璃厚倒角 Snell 折射，擦近黑洞观测舱时弯曲成真实相对论弧线，撞入视界外缘触发吸积微闪；</li>
 *   <li><b>黑洞观测舱滚轮无级微距变焦</b>：锁定态光标位于观测舱圆内滚动滚轮，可在 {@code 0.85× ~ 1.65×} 间丝滑推近/拉远，
 *       同步作用于实时 32 步 Binet 黑洞与手绘黑洞原画，且绝不误触背包/JEI 翻页；</li>
 *   <li><b>零粘手解锁与面板内点击保护</b>：保持区覆盖源槽、梯形安全走廊与双体面板；背离移出或点击外侧/按 ESC 0ms 立即解散。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisStickyTooltipController {
   public static final StellarisStickyTooltipController INSTANCE = new StellarisStickyTooltipController();
   public static final int MAX_RIPPLES = 12;
   public static final int MAX_METEORS = 16;
   public static final int READOUT_BAR_HEIGHT = 16;
   public static final int READOUT_BAR_GAP = 6;

   private static final float MAX_RIPPLE_AGE_SEC = 1.65F;
   private static final float WAKE_STEP_GUI_PX = 15.0F;
   private static final float LEAVE_GRACE_SEC = 0.22F;
   private static final float SOURCE_HALF_EXTENT = 18.0F;
   private static final float PANEL_PAD_GUI_PX = 12.0F;
   private static final float GLASS_CLICK_PAD_GUI_PX = 6.0F;
   private static final float FADE_IN_DURATION_SEC = 0.31F;
   private static final float FADE_OUT_DURATION_SEC = 0.35F;
   private static final float FAST_FADE_OUT_DURATION_SEC = 0.10F;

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

   /** 统一计算悬浮微玻璃动态读数条（Option A）的屏幕逻辑 Y 坐标（优先主面板下方 6px，贴底时优雅翻转至上方）。 */
   public static int computeReadoutBarY(PinnedGeometry g) {
      int below = g.mainY() + g.mainH() + READOUT_BAR_GAP;
      if (below + READOUT_BAR_HEIGHT + 4 <= g.screenH()) {
         return below;
      }
      return Math.max(4, g.mainY() - READOUT_BAR_GAP - READOUT_BAR_HEIGHT);
   }

   /** 预分配零 GC 的物理弯曲流星实体（维护 8 节点轨迹历史以精确提取二次贝塞尔 head/ctrl/tail）。 */
   private static final class MeteorSlot {
      private static final int HIST = 8;
      boolean active;
      boolean captured;
      float x;
      float y;
      float vx;
      float vy;
      float age;
      float maxAge;
      float intensity;
      float colorTint;
      float histTimer;
      final float[] histX = new float[HIST];
      final float[] histY = new float[HIST];

      void spawn(float sx, float sy, float svx, float svy, float maxAgeSec, float baseInten, float tint) {
         this.active = true;
         this.captured = false;
         this.x = sx;
         this.y = sy;
         this.vx = svx;
         this.vy = svy;
         this.age = 0.0F;
         this.maxAge = maxAgeSec;
         this.intensity = baseInten;
         this.colorTint = tint;
         this.histTimer = 0.0F;
         for (int i = 0; i < HIST; i++) {
            this.histX[i] = sx;
            this.histY[i] = sy;
         }
      }

      void clear() {
         this.active = false;
         this.captured = false;
         this.intensity = 0.0F;
      }

      void pushHistory(float px, float py) {
         for (int i = HIST - 1; i > 0; i--) {
            this.histX[i] = this.histX[i - 1];
            this.histY[i] = this.histY[i - 1];
         }
         this.histX[0] = px;
         this.histY[0] = py;
      }
   }

   private PinPhase phase = PinPhase.IDLE;
   @Nullable private Screen boundScreen;
   private ItemStack pinnedStack = ItemStack.EMPTY;
   private List<Component> pinnedTitle = List.of();
   @Nullable private PinnedGeometry lockedGeometry;

   private float sourceAnchorX;
   private float sourceAnchorY;
   private boolean hasEnteredPanel;
   private float leaveGraceTimer;
   private boolean sawBladeHoverThisFrame;
   private boolean renderedPinnedThisFrame;

   // 连续动画动力学状态（含二阶欠阻尼过冲弹簧、全屏剧场暗角、滚轮微距与角动量）
   private long lastUpdateNs;
   private float pinProgress;
   private float pinFlash;
   private float armillaryExpand;
   private float armillaryExpandVel;
   private float theaterAlpha;
   private float podCaptureFlash;
   private boolean preferHandDrawnArt;
   private float artPodBlend;
   private float targetPodZoom = 1.0F;
   private float podZoom = 1.0F;
   private float starRotRad;
   private float starAngularImpulse;
   // Step 8.6：连续积分黑洞舱时钟（熵增 0.00 K 冻结与真空衰变死寂停拍期丝滑减速/停转，杜绝乘大 timeSec 的相位倒转跳变）
   private float bhClockSec;
   // Step 8.5：左键围绕中心极坐标拖拽液态玻璃顺势拨动外域浑天仪与内腔六芒星的角动量状态
   private float armSpinOffsetRad;
   private float armSpinVel;
   private boolean draggingGlass;
   private float lastDragMouseX;
   private float lastDragMouseY;
   private long lastDragStepNs;

   /** 供法则演出编排器在关键中段节拍回调波纹、角动量、弹簧与专属流星编排。 */
   private final StellarisTooltipShowcaseController.StageCallback showcaseCallback =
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
               StellarisStickyTooltipController.this.spawnCryoShardMeteors(originGuiX, originGuiY);
            }
         }

         @Override
         public void spawnGammaVolley(float originGuiX, float originGuiY) {
            PinnedGeometry g = StellarisStickyTooltipController.this.activeLawGeom();
            if (g != null) {
               StellarisStickyTooltipController.this.spawnGammaVolleyMeteors(g, originGuiX, originGuiY);
            }
         }

         @Override
         public void spawnGammaBeamSparks(float cannonGuiX, float cannonGuiY, float dirGuiX, float dirGuiY, int count, boolean grazeBlackHole) {
            PinnedGeometry g = StellarisStickyTooltipController.this.activeLawGeom();
            if (g != null) {
               StellarisStickyTooltipController.this.spawnGammaBeamSparkMeteors(g, cannonGuiX, cannonGuiY, dirGuiX, dirGuiY, count, grazeBlackHole);
            }
         }

         @Override
         public void spawnVacuumInfall() {
            PinnedGeometry g = StellarisStickyTooltipController.this.activeLawGeom();
            if (g != null) {
               StellarisStickyTooltipController.this.spawnVacuumInfallMeteors(g);
            }
         }

         @Override
         public void spawnVacuumEscape(float originGuiX, float originGuiY) {
            PinnedGeometry g = StellarisStickyTooltipController.this.activeLawGeom();
            if (g != null) {
               StellarisStickyTooltipController.this.spawnVacuumEscapeMeteors(g, originGuiX, originGuiY);
            }
         }

         @Override
         public void spawnResonanceMeteor() {
            PinnedGeometry g = StellarisStickyTooltipController.this.activeLawGeom();
            if (g != null) {
               StellarisStickyTooltipController.this.spawnMeteor(g, false, true);
            }
         }
      };

   @Nullable private PinnedGeometry debugLawGeom;

   // 12 槽解析液态水波池（GUI 逻辑坐标：x, y, ageSec, strength）
   private final float[] rippleBuf = new float[MAX_RIPPLES * 4];
   private int nextRippleSlot;
   private float lastWakeMouseX = Float.NaN;
   private float lastWakeMouseY = Float.NaN;
   private float debugWaveCooldown;

   // 8 槽真实引力弯折流星池与序幕编排计时器
   private final MeteorSlot[] meteors = new MeteorSlot[MAX_METEORS];
   private final float[] meteorPackedBuf = new float[MAX_METEORS * 8];
   private int prologueRemaining;
   private float prologueTimer;
   private float ambientMeteorTimer;
   private int meteorRngState = 0x57E11A9F;
   private int nextMeteorSlot;
   /** 记录按下阶段已被观测终端吞掉的鼠标按键位掩码，确保随后的拖拽与抬起（JEI 查配方触发点）也被成对拦截。 */
   private int suppressedMouseButtonsMask;
   /** 记录锁定态按下 ESC 解除锁定时是否需要成对吞掉抬起事件，避免误关底层箱子界面。 */
   private boolean suppressedEscRelease;
   /** 平滑淡入淡出线性进度（0=完全隐去, 1=完全显影）及缓存的退场残影几何快照。 */
   private float visibilityProgress;
   private boolean visibilityOpening;
   private boolean sawOtherTooltipThisFrame;
   @Nullable
   private Screen lastRenderedScreen;
   private ItemStack lastRenderedStack = ItemStack.EMPTY;
   private List<Component> lastRenderedTitle = List.of();
   @Nullable
   private PinnedGeometry lastRenderedGeometry;

   private StellarisStickyTooltipController() {
      for (int i = 0; i < MAX_METEORS; i++) {
         this.meteors[i] = new MeteorSlot();
      }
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
      for (MeteorSlot m : this.meteors) {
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
      this.clearRipples();
      this.clearMeteors();
      StellarisTooltipShowcaseController.INSTANCE.reset();
   }

   /** 解除锁定并优雅进入平滑淡出态（不粘手、零输入阻断，同时保留残影几何与衰减中的流星/浑天仪平滑消散）。 */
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
   }

   private void clearFadeCache() {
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
      if (this.isInsideGlassBody(g, mouseX, mouseY, PANEL_PAD_GUI_PX)
         || this.isInsideSourceZone(mouseX, mouseY)
         || this.isInsideCorridor(g, mouseX, mouseY)) {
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
            // Step 8.5：在按住左键拖拽液态玻璃期间，基于面板中心极坐标角位移 1:1 拨动外域浑天仪与内腔六芒星（同向绕圈不倒转）
            if (this.draggingGlass) {
               Minecraft mcWin = Minecraft.getInstance();
               boolean leftStillDown = mcWin != null
                  && mcWin.getWindow() != null
                  && GLFW.glfwGetMouseButton(mcWin.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
               if (!leftStillDown) {
                  this.draggingGlass = false;
               } else {
                  this.updateGlassDragRotation(g, mouseX, mouseY);
               }
            }
            boolean inGlass = this.isInsideGlassBody(g, mouseX, mouseY, 2.0F);
            boolean inGlassPad = inGlass || this.isInsideGlassBody(g, mouseX, mouseY, PANEL_PAD_GUI_PX);
            boolean inSource = this.isInsideSourceZone(mouseX, mouseY);
            boolean inCorridor = this.isInsideCorridor(g, mouseX, mouseY);

            if (inGlass) {
               this.hasEnteredPanel = true;
               this.leaveGraceTimer = 0.0F;
               this.emitWakeRippleIfMoved(mouseX, mouseY);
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
            // 解锁后不突兀消失：落入下方 IDLE 平滑淡出流程！
            this.unpin();
         }
      }

      // IDLE 态：若本帧正在悬停无尽星空（非粘滞模式），已由 RenderTooltipEvent.Pre 绘制完毕
      if (sawHover) {
         return false;
      }

      // 平滑淡出态：鼠标移走或刚解锁，在 0.25s（划到相邻物品提示时加速至 0.10s）内优雅消散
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
         this.clearRipples();
         this.clearMeteors();
      } else if (this.lastRenderedGeometry != null) {
         this.visibilityProgress = 0.0F;
         this.clearFadeCache();
      }
      return false;
   }

   public boolean onMouseButtonPressed(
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

      if (this.phase == PinPhase.CHARGING && button == 2 && this.lockedGeometry != null && !this.pinnedStack.isEmpty()) {
         this.promoteToPinned(currentScreen, this.pinnedStack, this.pinnedTitle, this.lockedGeometry, (int)mouseX, (int)mouseY);
         this.markMouseButtonSuppressed(button);
         return true;
      }

      if (!this.isPinned() || this.lockedGeometry == null) {
         return false;
      }
      if (currentScreen != this.boundScreen) {
         this.reset();
         return false;
      }

      PinnedGeometry g = this.lockedGeometry;
      float mx = (float)mouseX;
      float my = (float)mouseY;
      boolean inGlass = this.isInsideGlassBody(g, mx, my, GLASS_CLICK_PAD_GUI_PX);

      // 锁定态右键任意处立即解除锁定，并成对吞掉本次按下与随后的抬起，杜绝触发背后 JEI 查用途或箱子半组拿取
      if (button == 1) {
         this.unpin();
         this.markMouseButtonSuppressed(button);
         return true;
      }

      if (!inGlass) {
         this.unpin();
         return false;
      }

      // 光标位于液态玻璃主体/黑洞观测舱内：任何鼠标按键均由观测终端独占消费，严禁穿透底层原版/JEI/EMI 组件
      this.markMouseButtonSuppressed(button);
      if (button == 0) {
         if (g.blackHoleEnabled() && this.isInsideBlackHolePod(g, mx, my)) {
            if (liveBlackHoleAllowed) {
               this.preferHandDrawnArt = !this.preferHandDrawnArt;
            }
            this.pushRipple(g.podCenterX(), g.podCenterY(), 0.98F);
            this.starAngularImpulse = Math.min(2.2F, this.starAngularImpulse + 1.25F);
            this.pinFlash = Math.max(this.pinFlash, 0.55F);
            return true;
         }
         // Step 8.5：优先路由至「宇宙法则」多 Pass GPU 微缩演出隐藏彩蛋（支持 5 大原生 SE/SA 及外部移植技能）
         if (StellarisTooltipShowcaseController.INSTANCE.tryHandleLawClick(mx, my, g, true, this.showcaseCallback)) {
            return true;
         }
         // 普通玻璃点击：释放液态深水波，并记录极坐标拖拽起点以便左键绕圈拨转星盘（取消固定正向初冲量，避免与逆时针拖拽对抗）
         this.pushRipple(mx, my, 0.96F);
         this.draggingGlass = true;
         this.lastDragMouseX = mx;
         this.lastDragMouseY = my;
         this.lastDragStepNs = System.nanoTime();
         return true;
      }
      return true;
   }

   /**
    * 成对拦截鼠标抬起事件：JEI 的查配方/查用途是在 {@code MouseButtonReleased} 阶段执行的，
    * 因此凡在按下阶段已被观测终端消费（含右键解锁与中键瞬锁）或抬起仍落在锁定玻璃内的事件均必须吞掉。
    */
   public boolean onMouseButtonReleased(
      @Nullable Screen currentScreen,
      double mouseX,
      double mouseY,
      int button
   ) {
      if (button == 0) {
         this.draggingGlass = false;
      }
      if (this.consumeSuppressedMouseButton(button)) {
         return true;
      }
      if (!this.isPinned() || this.lockedGeometry == null || currentScreen == null || currentScreen != this.boundScreen) {
         return false;
      }
      return this.isInsideGlassBody(this.lockedGeometry, (float)mouseX, (float)mouseY, GLASS_CLICK_PAD_GUI_PX);
   }

   /** 拦截按住左键在液态玻璃表面滑动时的底层容器拖放/分堆与 JEI 拖拽事件。 */
   public boolean onMouseDragged(
      @Nullable Screen currentScreen,
      double mouseX,
      double mouseY,
      int button
   ) {
      if (this.isMouseButtonSuppressed(button)) {
         return true;
      }
      if (!this.isPinned() || this.lockedGeometry == null || currentScreen == null || currentScreen != this.boundScreen) {
         return false;
      }
      return this.isInsideGlassBody(this.lockedGeometry, (float)mouseX, (float)mouseY, GLASS_CLICK_PAD_GUI_PX);
   }

   /**
    * 锁定态滚轮拦截与微距变焦：位于黑洞观测舱圆内时在 {@code 0.85× ~ 1.65×} 间无级推拉；
    * 位于主液态玻璃面板其余区域时同样静默吞掉滚轮，防止翻动背后 JEI/EMI 物品栏或创造背包页签。
    */
   public boolean onMouseScrolled(
      @Nullable Screen currentScreen,
      double mouseX,
      double mouseY,
      double scrollDelta,
      boolean stickyEnabled
   ) {
      if (!stickyEnabled || !this.isPinned() || currentScreen == null || currentScreen != this.boundScreen) {
         return false;
      }
      PinnedGeometry g = this.lockedGeometry;
      if (g == null) {
         return false;
      }
      float mx = (float)mouseX;
      float my = (float)mouseY;
      if (g.blackHoleEnabled() && this.isInsideBlackHolePod(g, mx, my)) {
         float nextZoom = Mth.clamp(this.targetPodZoom + (float)scrollDelta * 0.14F, 0.85F, 1.65F);
         if (Math.abs(nextZoom - this.targetPodZoom) > 0.001F) {
            this.targetPodZoom = nextZoom;
            this.pushRipple(g.podCenterX(), g.podCenterY(), 0.34F);
         }
         return true;
      }
      return this.isInsideGlassBody(g, mx, my, GLASS_CLICK_PAD_GUI_PX);
   }

   public boolean onKeyPressed(int keyCode) {
      if (keyCode != 256) {
         return false;
      }
      if (this.isPinned()) {
         this.unpin();
         this.suppressedEscRelease = true;
         return true;
      }
      if (this.phase != PinPhase.IDLE) {
         this.unpin();
      }
      return false;
   }

   public boolean onKeyReleased(int keyCode) {
      if (keyCode == 256 && this.suppressedEscRelease) {
         this.suppressedEscRelease = false;
         return true;
      }
      return false;
   }

   private void markMouseButtonSuppressed(int button) {
      if (button >= 0 && button < 16) {
         this.suppressedMouseButtonsMask |= (1 << button);
      }
   }

   private boolean isMouseButtonSuppressed(int button) {
      return button >= 0 && button < 16 && (this.suppressedMouseButtonsMask & (1 << button)) != 0;
   }

   private boolean consumeSuppressedMouseButton(int button) {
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
      this.advanceRippleAges(dt);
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
      this.advanceStarRotation(dt, baseOmega, sc.hexFreezeFactor());
      this.advanceArmillarySpin(dt, sc.hexFreezeFactor());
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
            this.emitWakeRippleIfMoved(mouseX, mouseY);
            this.debugWaveCooldown -= dt;
            if (this.debugWaveCooldown <= 0.0F) {
               this.debugWaveCooldown = 2.4F;
               this.pushRipple(geom.mainX() + geom.mainW() * 0.5F, geom.mainY() + geom.mainH() * 0.5F, 0.92F);
               this.starAngularImpulse = Math.min(2.0F, this.starAngularImpulse + 0.95F);
            }
         }
         this.tickMeteors(dt, geom, true, sc.gravityBoost(), sc.meteorTimeScale());
         int packedMeteors = this.packMeteors();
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
      int mCount = (this.theaterAlpha > 0.005F) ? this.packMeteors() : 0;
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
   private void promoteToPinned(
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

      // 第 2 拍（0.04s）：二阶欠阻尼弹簧注入初速，驱动外域大浑天仪过冲舒展至 ~1.07 再优雅回弹稳停 1.00
      this.armillaryExpandVel = Math.max(this.armillaryExpandVel, 4.4F);

      // 第 3 拍（0.04~0.55s）：排入 7 颗左上角序幕流星齐射（其中第 2/5 颗精准擦掠右上黑洞舱上演引力弯折首秀）
      this.prologueRemaining = 7;
      this.prologueTimer = 0.04F;
      this.ambientMeteorTimer = 0.34F;
   }

   private float consumeDt() {
      long now = System.nanoTime();
      if (this.lastUpdateNs == 0L) {
         this.lastUpdateNs = now;
         return 0.016F;
      }
      float dt = (float)((now - this.lastUpdateNs) * 1.0e-9);
      this.lastUpdateNs = now;
      return Mth.clamp(dt, 0.0F, 0.08F);
   }

   private void advanceTimers(float dt, boolean liveBlackHoleAllowed, @Nullable PinnedGeometry geom) {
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

      // 外域浑天仪二阶欠阻尼过冲弹簧（stiffness=115, damping=13.2 → ζ≈0.61，约 0.42s 优雅过冲回弹定格）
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

      // Step 8.5：推进 5+1 法则微缩演出时间轴与落星共鸣状态
      StellarisTooltipShowcaseController.INSTANCE.tick(dt, pinnedNow, geom, this.showcaseCallback);
      StellarisTooltipShowcaseController.ShowcaseState sc = StellarisTooltipShowcaseController.INSTANCE.snapshotState();

      // 连续积分六芒星旋转角、外域拖拽角动量与黑洞舱物理时钟（熵增 0.00 K 与真空衰变死寂停拍期丝滑冻结！）
      float baseOmega = pinnedNow ? 0.32F : 0.22F;
      this.advanceStarRotation(dt, baseOmega, sc.hexFreezeFactor());
      this.advanceArmillarySpin(dt, sc.hexFreezeFactor());
      this.advanceBlackHoleClock(dt, sc);

      this.advanceRippleAges(dt);

      // 锁定态运行 16 槽流星生成与积分；支持熵增冰封/真空停拍慢放凝滞与真空衰变 3.6× 史瓦西向心吸扯！
      if (geom != null && (pinnedNow || this.activeMeteorCount() > 0)) {
         this.tickMeteors(dt, geom, pinnedNow, sc.gravityBoost(), sc.meteorTimeScale());
      }
   }

   private void advanceBlackHoleClock(float dt, StellarisTooltipShowcaseController.ShowcaseState sc) {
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
   private PinnedGeometry activeLawGeom() {
      if (this.lockedGeometry != null) {
         return this.lockedGeometry;
      }
      if (this.debugLawGeom != null) {
         return this.debugLawGeom;
      }
      return this.lastRenderedGeometry;
   }

   // ─────────────────────── 16 槽物理弯曲流星群（左上斜贯 + 成对伴生流星 + 右上黑洞引力偏折） ───────────────────────

   private void tickMeteors(float dt, PinnedGeometry g, boolean allowSpawn, float gravityBoost, float timeScale) {
      float effScale = Mth.clamp(timeScale, 0.05F, 2.0F);
      float simDt = dt * effScale;
      if (allowSpawn && effScale > 0.22F) {
         // 锁定序幕齐射（7 颗错落流星，其中第 2 颗与第 5 颗精准掠近右上黑洞舱上演引力偏折！）
         if (this.prologueRemaining > 0) {
            this.prologueTimer -= simDt;
            if (this.prologueTimer <= 0.0F) {
               int idx = 7 - this.prologueRemaining;
               this.prologueRemaining--;
               this.prologueTimer = 0.055F + this.nextRand01() * 0.045F;
               this.spawnMeteor(g, idx == 1 || idx == 4, idx == 0 || idx == 1 || idx == 4);
            }
         } else {
            // 常态锁定欣赏期：每 0.24 ~ 0.50s 稳定滑落流星（同屏常驻 4~7 颗，含 26% 成对并行伴生双流星）
            this.ambientMeteorTimer -= simDt;
            if (this.ambientMeteorTimer <= 0.0F) {
               this.ambientMeteorTimer = 0.24F + this.nextRand01() * 0.26F;
               boolean aimNearBh = g.blackHoleEnabled() && this.nextRand01() < 0.34F;
               boolean heroTier = aimNearBh || this.nextRand01() < 0.46F;
               this.spawnMeteor(g, aimNearBh, heroTier);
               if (!aimNearBh && this.nextRand01() < 0.26F) {
                  this.spawnTwinCompanion(g);
               }
            }
         }
      }

      boolean hasBh = g.blackHoleEnabled();
      float bhX = g.podCenterX();
      float bhY = g.podCenterY();
      float bhR = Math.max(20.0F, g.dualBodyPod() ? g.podOuterRadius() : g.podInnerRadius());
      // 经散射角公式 Δθ≈2GM/(b·v²) 实算校准：擦边距离 ~1.45*bhR 时真实偏折 30°~50° 优雅相对论弧线
      // 真空衰变·坍缩演播期间 gravityBoost 跃升至 3.6×，全池流星向黑洞视界螺旋弯折坠入！
      float effBoost = Math.max(1.0F, gravityBoost);
      float gm = bhR * bhR * 1650.0F * effBoost;
      float softR2 = bhR * bhR * 0.35F;
      float captureR = bhR * 0.96F;
      float pullReach = bhR * (4.6F + (effBoost - 1.0F) * 2.4F);

      for (MeteorSlot m : this.meteors) {
         if (!m.active) {
            continue;
         }
         m.age += simDt;
         if (m.age >= m.maxAge) {
            m.clear();
            continue;
         }

         if (!m.captured) {
            // 两子步欧拉-半隐式积分，确保高曲率黑洞近星点轨道绝对平滑不折角
            float subDt = simDt * 0.5F;
            for (int step = 0; step < 2; step++) {
               if (hasBh) {
                  float dx = bhX - m.x;
                  float dy = bhY - m.y;
                  float r2 = dx * dx + dy * dy;
                  float r = Mth.sqrt(r2);
                  if (r < pullReach && r > 1.0F) {
                     float invDen = 1.0F / ((r2 + softR2) * Mth.sqrt(r2 + softR2));
                     float accel = gm * invDen;
                     m.vx += dx * accel * subDt;
                     m.vy += dy * accel * subDt;
                     // 限制近星点极端弹射速度上限，确保弯折弧线始终从容可读
                     float spdSq = m.vx * m.vx + m.vy * m.vy;
                     if (spdSq > 820.0F * 820.0F) {
                        float scale = 820.0F / Mth.sqrt(spdSq);
                        m.vx *= scale;
                        m.vy *= scale;
                     }
                     // 靠近黑洞潮汐加速增亮并略向星金偏色
                     if (r < bhR * 2.1F) {
                        m.intensity = Math.min(1.55F, m.intensity + simDt * 0.65F);
                        m.colorTint = Math.min(1.0F, m.colorTint + simDt * 0.55F);
                     }
                     if (r <= captureR) {
                        m.captured = true;
                        m.maxAge = Math.min(m.maxAge, m.age + 0.24F);
                        this.podCaptureFlash = 1.0F;
                        this.pushRipple(m.x, m.y, 0.58F);
                        StellarisTooltipShowcaseController.INSTANCE.onMeteorCaptured();
                        break;
                     }
                  }
               }
               m.x += m.vx * subDt;
               m.y += m.vy * subDt;
            }
         }

         // 每 0.032s 推入一个真实弯曲轨迹节点（7 段约 0.224s 修长拖尾，让黑洞引力弯折弧线清晰可读）
         m.histTimer += simDt;
         while (m.histTimer >= 0.032F) {
            m.histTimer -= 0.032F;
            m.pushHistory(m.x, m.y);
         }

         // 飞离屏幕右下远边界自动回收
         if (m.x > g.screenW() + 180.0F || m.y > g.screenH() + 180.0F || m.x < -220.0F || m.y < -220.0F) {
            m.clear();
         }
      }
   }

   private void spawnMeteor(PinnedGeometry g, boolean aimNearBlackHole, boolean heroTier) {
      int slotIdx = this.nextMeteorSlot;
      this.nextMeteorSlot = (this.nextMeteorSlot + 1) % MAX_METEORS;
      MeteorSlot m = this.meteors[slotIdx];

      float sw = Math.max(320.0F, g.screenW());
      float sh = Math.max(200.0F, g.screenH());
      float sx;
      float sy;
      float vx;
      float vy;

      if (aimNearBlackHole && g.blackHoleEnabled()) {
         // 精心规划自屏幕左上方射出、擦掠黑洞观测舱上方/左侧 1.25~1.75 倍半径的轨道，上演惊艳引力偏折弧线！
         sx = -18.0F + this.nextRand01() * (sw * 0.36F);
         sy = -16.0F + this.nextRand01() * (sh * 0.16F);
         float bhR = Math.max(22.0F, g.dualBodyPod() ? g.podOuterRadius() : g.podInnerRadius());
         float sideSign = (this.nextRand01() < 0.65F) ? -1.0F : 1.0F;
         float aimX = g.podCenterX() + sideSign * bhR * (0.25F + this.nextRand01() * 0.35F);
         float aimY = g.podCenterY() - bhR * (1.15F + this.nextRand01() * 0.55F);
         float dx = aimX - sx;
         float dy = aimY - sy;
         float len = Math.max(1.0F, Mth.sqrt(dx * dx + dy * dy));
         float speed = 355.0F + this.nextRand01() * 105.0F;
         vx = (dx / len) * speed;
         vy = (dy / len) * speed;
      } else {
         // 标准左上 → 右下对角切伦科夫流星雨（62% 自顶偏左出生，38% 自左偏上出生，斜掠液态玻璃面板背后！）
         if (this.nextRand01() < 0.62F) {
            sx = -20.0F + this.nextRand01() * (sw * 0.68F);
            sy = -18.0F;
         } else {
            sx = -20.0F;
            sy = -10.0F + this.nextRand01() * (sh * 0.54F);
         }
         float angleDeg = 27.0F + this.nextRand01() * 13.0F; // 优雅统一的 27°~40° 对角雨势
         float rad = angleDeg * Mth.DEG_TO_RAD;
         float speed = heroTier ? (360.0F + this.nextRand01() * 145.0F) : (265.0F + this.nextRand01() * 125.0F);
         vx = Mth.cos(rad) * speed;
         vy = Mth.sin(rad) * speed;
      }

      float maxAge = heroTier ? (1.55F + this.nextRand01() * 0.65F) : (1.65F + this.nextRand01() * 0.70F);
      float baseInten = heroTier ? (0.86F + this.nextRand01() * 0.42F) : (0.44F + this.nextRand01() * 0.32F);
      float rTint = this.nextRand01();
      float tint = (rTint < 0.34F) ? 0.12F : (rTint < 0.78F ? 0.50F : 0.92F);
      m.spawn(sx, sy, vx, vy, maxAge, baseInten, tint);
   }

   /** 基于刚生成的主流星，错位 14~32 GUI px 生成一颗并行伴生细流星，营造真实流星雨分叉纵深。 */
   private void spawnTwinCompanion(PinnedGeometry g) {
      int prevIdx = (this.nextMeteorSlot - 1 + MAX_METEORS) % MAX_METEORS;
      MeteorSlot lead = this.meteors[prevIdx];
      if (!lead.active) {
         return;
      }
      int slotIdx = this.nextMeteorSlot;
      this.nextMeteorSlot = (this.nextMeteorSlot + 1) % MAX_METEORS;
      MeteorSlot twin = this.meteors[slotIdx];

      float spd = Math.max(1.0F, Mth.sqrt(lead.vx * lead.vx + lead.vy * lead.vy));
      float nx = -lead.vy / spd;
      float ny = lead.vx / spd;
      float latOff = ((this.nextRand01() < 0.5F) ? -1.0F : 1.0F) * (14.0F + this.nextRand01() * 18.0F);
      float lagOff = -(18.0F + this.nextRand01() * 24.0F);
      float sx = lead.x + nx * latOff + (lead.vx / spd) * lagOff;
      float sy = lead.y + ny * latOff + (lead.vy / spd) * lagOff;
      float velMul = 0.88F + this.nextRand01() * 0.16F;
      float twinInten = Mth.clamp(lead.intensity * (0.58F + this.nextRand01() * 0.22F), 0.38F, 0.92F);
      float twinTint = Mth.clamp(lead.colorTint + (this.nextRand01() - 0.5F) * 0.35F, 0.08F, 0.96F);
      twin.spawn(sx, sy, lead.vx * velMul, lead.vy * velMul, lead.maxAge * 0.95F, twinInten, twinTint);
   }

   /** Step 8.6 熵增蚀解 0.84s 碎裂彩蛋：自芯片原点向外迸射 5 颗极寒冰白/冰青细流星。 */
   private void spawnCryoShardMeteors(float originGuiX, float originGuiY) {
      float[] angles = new float[]{-2.55F, -1.35F, -0.35F, 0.68F, 2.08F};
      for (int i = 0; i < 5; i++) {
         int slotIdx = this.nextMeteorSlot;
         this.nextMeteorSlot = (this.nextMeteorSlot + 1) % MAX_METEORS;
         float ang = angles[i] + (this.nextRand01() - 0.5F) * 0.28F;
         float spd = 330.0F + this.nextRand01() * 145.0F;
         this.meteors[slotIdx].spawn(
            originGuiX + Mth.cos(ang) * 12.0F,
            originGuiY + Mth.sin(ang) * 12.0F,
            Mth.cos(ang) * spd,
            Mth.sin(ang) * spd,
            1.25F + this.nextRand01() * 0.35F,
            1.20F,
            (i % 2 == 0) ? 0.06F : 0.44F
         );
      }
   }

   /** 伽马霆爆压轴双龙王交叉引爆：自爆心 360° 炸射 14 颗高速星金/切伦科夫火花流星（含 3 颗掠黑洞引力弹弓偏折）。 */
   private void spawnGammaVolleyMeteors(PinnedGeometry g, float originGuiX, float originGuiY) {
      int total = 14;
      float basePhase = this.nextRand01() * Mth.TWO_PI;
      for (int i = 0; i < total; i++) {
         int slotIdx = this.nextMeteorSlot;
         this.nextMeteorSlot = (this.nextMeteorSlot + 1) % MAX_METEORS;
         boolean grazeBh = g.blackHoleEnabled() && (i == 2 || i == 7 || i == 11);
         float vx;
         float vy;
         float sx;
         float sy;
         if (grazeBh) {
            float bhR = Math.max(22.0F, g.dualBodyPod() ? g.podOuterRadius() : g.podInnerRadius());
            float side = (i == 7) ? -1.0F : 1.0F;
            float aimX = g.podCenterX() + side * bhR * 0.86F;
            float aimY = g.podCenterY() + ((i == 11) ? bhR * 0.62F : -bhR * 0.58F);
            float dx = aimX - originGuiX;
            float dy = aimY - originGuiY;
            float len = Math.max(1.0F, Mth.sqrt(dx * dx + dy * dy));
            float spd = 520.0F + this.nextRand01() * 140.0F;
            sx = originGuiX + (dx / len) * 10.0F;
            sy = originGuiY + (dy / len) * 10.0F;
            vx = (dx / len) * spd;
            vy = (dy / len) * spd;
         } else {
            float ang = basePhase + (i * Mth.TWO_PI / total) + (this.nextRand01() - 0.5F) * 0.24F;
            float spd = 460.0F + this.nextRand01() * 220.0F;
            sx = originGuiX + Mth.cos(ang) * (8.0F + this.nextRand01() * 10.0F);
            sy = originGuiY + Mth.sin(ang) * (8.0F + this.nextRand01() * 10.0F);
            vx = Mth.cos(ang) * spd;
            vy = Mth.sin(ang) * spd;
         }
         float tint = (i % 3 == 0) ? 0.46F : 0.95F; // 星金为主，夹杂切伦科夫冰青电离星火
         this.meteors[slotIdx].spawn(
            sx, sy, vx, vy,
            1.15F + this.nextRand01() * 0.42F,
            1.35F,
            tint
         );
      }
   }

   /** Step 8.6 伽马霆爆 2.0：单门星穹龙骸炮开火瞬间顺炮轴侧翼迸发的高能星金/冰青伴射流星。 */
   private void spawnGammaBeamSparkMeteors(
      PinnedGeometry g,
      float cannonGuiX,
      float cannonGuiY,
      float dirGuiX,
      float dirGuiY,
      int count,
      boolean grazeBlackHole
   ) {
      int n = Mth.clamp(count, 1, 6);
      float baseAng = (float)Math.atan2(dirGuiY, dirGuiX);
      float perpX = -dirGuiY;
      float perpY = dirGuiX;
      for (int i = 0; i < n; i++) {
         int slotIdx = this.nextMeteorSlot;
         this.nextMeteorSlot = (this.nextMeteorSlot + 1) % MAX_METEORS;
         float side = ((i & 1) == 0) ? 1.0F : -1.0F;
         float sx = cannonGuiX + dirGuiX * 16.0F + perpX * side * (10.0F + this.nextRand01() * 14.0F);
         float sy = cannonGuiY + dirGuiY * 16.0F + perpY * side * (10.0F + this.nextRand01() * 14.0F);
         float vx;
         float vy;
         if (grazeBlackHole && i == 0 && g.blackHoleEnabled()) {
            float bhR = Math.max(22.0F, g.dualBodyPod() ? g.podOuterRadius() : g.podInnerRadius());
            float aimX = g.podCenterX() + side * bhR * 0.88F;
            float aimY = g.podCenterY() - bhR * 0.65F;
            float dx = aimX - sx;
            float dy = aimY - sy;
            float len = Math.max(1.0F, Mth.sqrt(dx * dx + dy * dy));
            float spd = 480.0F + this.nextRand01() * 110.0F;
            vx = (dx / len) * spd;
            vy = (dy / len) * spd;
         } else {
            float spread = side * (0.06F + this.nextRand01() * 0.14F);
            float ang = baseAng + spread;
            float spd = 500.0F + this.nextRand01() * 150.0F;
            vx = Mth.cos(ang) * spd;
            vy = Mth.sin(ang) * spd;
         }
         this.meteors[slotIdx].spawn(
            sx, sy, vx, vy,
            1.10F + this.nextRand01() * 0.30F,
            1.28F,
            (i % 2 == 0) ? 0.94F : 0.48F
         );
      }
   }

   /** Step 8.6 真空衰变·坍缩内吸拍：于黑洞观测舱外围生成 7 颗伴旋陨落流星，在 3.6× 引力下螺旋坠入视界。 */
   private void spawnVacuumInfallMeteors(PinnedGeometry g) {
      float cx = g.blackHoleEnabled() ? g.podCenterX() : (g.mainX() + g.mainW() * 0.5F);
      float cy = g.blackHoleEnabled() ? g.podCenterY() : (g.mainY() + g.mainH() * 0.5F);
      float bhR = Math.max(26.0F, g.dualBodyPod() ? g.podOuterRadius() : 42.0F);
      for (int i = 0; i < 7; i++) {
         int slotIdx = this.nextMeteorSlot;
         this.nextMeteorSlot = (this.nextMeteorSlot + 1) % MAX_METEORS;
         float ang = i * (Mth.TWO_PI / 7.0F) + this.nextRand01() * 0.38F;
         float dist = bhR * (2.20F + this.nextRand01() * 1.35F);
         float sx = cx + Mth.cos(ang) * dist;
         float sy = cy + Mth.sin(ang) * dist;
         float tangX = -Mth.sin(ang);
         float tangY = Mth.cos(ang);
         float inX = -Mth.cos(ang);
         float inY = -Mth.sin(ang);
         float spd = 210.0F + this.nextRand01() * 80.0F;
         this.meteors[slotIdx].spawn(
            sx, sy,
            (tangX * 0.74F + inX * 0.67F) * spd,
            (tangY * 0.74F + inY * 0.67F) * spd,
            1.45F + this.nextRand01() * 0.35F,
            1.28F,
            (i % 2 == 0) ? 0.50F : 0.92F
         );
      }
   }

   /** Step 8.6 真空衰变·坍缩 0.80s 超新星爆发瞬间：自爆心向全屏 360° 齐射 8 颗高速星白/冰青/星金逃逸流星。 */
   private void spawnVacuumEscapeMeteors(PinnedGeometry g, float originGuiX, float originGuiY) {
      float bhR = Math.max(24.0F, g.dualBodyPod() ? g.podOuterRadius() : 34.0F);
      for (int i = 0; i < 8; i++) {
         int slotIdx = this.nextMeteorSlot;
         this.nextMeteorSlot = (this.nextMeteorSlot + 1) % MAX_METEORS;
         float ang = i * (Mth.TWO_PI / 8.0F) + (this.nextRand01() - 0.5F) * 0.24F;
         float spd = 430.0F + this.nextRand01() * 165.0F;
         float startR = bhR * 1.08F;
         this.meteors[slotIdx].spawn(
            originGuiX + Mth.cos(ang) * startR,
            originGuiY + Mth.sin(ang) * startR,
            Mth.cos(ang) * spd,
            Mth.sin(ang) * spd,
            1.25F + this.nextRand01() * 0.38F,
            1.36F,
            (i % 3 == 0) ? 0.08F : ((i % 3 == 1) ? 0.50F : 0.92F)
         );
      }
   }

   private int packMeteors() {
      int out = 0;
      for (MeteorSlot m : this.meteors) {
         if (!m.active) {
            continue;
         }
         float fadeIn = Mth.clamp(m.age / 0.08F, 0.0F, 1.0F);
         float fadeOut = Mth.clamp((m.maxAge - m.age) / 0.24F, 0.0F, 1.0F);
         float effInten = m.intensity * fadeIn * fadeOut;
         if (effInten <= 0.005F) {
            continue;
         }
         int base = out * 8;
         // [0..3]: headX, headY, tailX, tailY
         // [4..7]: ctrlX, ctrlY, intensity, colorTint
         this.meteorPackedBuf[base] = m.x;
         this.meteorPackedBuf[base + 1] = m.y;
         this.meteorPackedBuf[base + 2] = m.histX[MeteorSlot.HIST - 1];
         this.meteorPackedBuf[base + 3] = m.histY[MeteorSlot.HIST - 1];
         this.meteorPackedBuf[base + 4] = m.histX[MeteorSlot.HIST / 2];
         this.meteorPackedBuf[base + 5] = m.histY[MeteorSlot.HIST / 2];
         this.meteorPackedBuf[base + 6] = effInten;
         this.meteorPackedBuf[base + 7] = m.colorTint;
         out++;
      }
      return out;
   }

   private void clearMeteors() {
      for (MeteorSlot m : this.meteors) {
         m.clear();
      }
      for (int i = 0; i < this.meteorPackedBuf.length; i++) {
         this.meteorPackedBuf[i] = 0.0F;
      }
   }

   private float nextRand01() {
      int x = this.meteorRngState;
      x ^= x << 13;
      x ^= x >>> 17;
      x ^= x << 5;
      this.meteorRngState = x;
      return (x & 0x7FFFFFFF) / (float)0x7FFFFFFF;
   }

   private void updateGlassDragRotation(PinnedGeometry g, float mouseX, float mouseY) {
      long nowNs = System.nanoTime();
      float dragDt = this.lastDragStepNs == 0L
         ? 0.016F
         : Mth.clamp((float)((nowNs - this.lastDragStepNs) * 1.0e-9), 0.004F, 0.08F);
      this.lastDragStepNs = nowNs;

      float cx = g.mainX() + g.mainW() * 0.5F;
      float cy = g.mainY() + g.mainH() * 0.5F;
      float rx0 = this.lastDragMouseX - cx;
      float ry0 = this.lastDragMouseY - cy;
      float rx1 = mouseX - cx;
      float ry1 = mouseY - cy;
      this.lastDragMouseX = mouseX;
      this.lastDragMouseY = mouseY;

      float r0 = Mth.sqrt(rx0 * rx0 + ry0 * ry0);
      float r1 = Mth.sqrt(rx1 * rx1 + ry1 * ry1);
      float effDelta = 0.0F;
      if (r0 > 1.0e-3F && r1 > 1.0e-3F) {
         // GUI 坐标系(+X右,+Y下)中 cross = rx0*ry1 - ry0*rx1 > 0 严格对应屏幕顺时针旋转角
         float cross = rx0 * ry1 - ry0 * rx1;
         float dot = rx0 * rx1 + ry0 * ry1;
         float deltaCwRad = (float)Math.atan2(cross, dot);
         // 面板中心奇异点平滑抑制（r<=6px 归零，r>=20px 全量响应）
         float radialWeight = Mth.clamp((Math.min(r0, r1) - 6.0F) / 14.0F, 0.0F, 1.0F);
         float freezeScale = 1.0F - Mth.clamp(
            StellarisTooltipShowcaseController.INSTANCE.snapshotState().hexFreezeFactor(),
            0.0F,
            0.96F
         );
         effDelta = deltaCwRad * radialWeight * freezeScale;
      }

      if (Math.abs(effDelta) > 1.0e-5F) {
         // st_tooltip_armillary 主环为 ang - spinOffset（递减=顺时针）；st_liquid_glass 为 R(+starRotRad)（递增=顺时针）
         this.armSpinOffsetRad = wrapSpinAngle(this.armSpinOffsetRad - effDelta);
         this.starRotRad = wrapSpinAngle(this.starRotRad + effDelta * 0.72F);
      }

      float instCwVel = Mth.clamp(effDelta / dragDt, -9.5F, 9.5F);
      float velSmooth = 1.0F - (float)Math.exp(-dragDt * 18.0);
      this.armSpinVel += (-instCwVel - this.armSpinVel) * velSmooth;
      this.starAngularImpulse += (instCwVel * 0.72F - this.starAngularImpulse) * velSmooth;
   }

   private static float wrapSpinAngle(float rad) {
      float limit = Mth.TWO_PI * 64.0F;
      if (rad > limit) {
         return rad - limit;
      }
      if (rad < -limit) {
         return rad + limit;
      }
      return rad;
   }

   private void advanceStarRotation(float dt, float baseOmega, float freezeFactor) {
      if (dt <= 0.0F) {
         return;
      }
      float speedScale = 1.0F - Mth.clamp(freezeFactor, 0.0F, 0.96F);
      if (this.draggingGlass) {
         this.starRotRad = wrapSpinAngle(this.starRotRad + baseOmega * speedScale * dt);
         return;
      }
      this.starRotRad = wrapSpinAngle(this.starRotRad + (baseOmega + this.starAngularImpulse) * speedScale * dt);
      if (Math.abs(this.starAngularImpulse) > 0.001F) {
         this.starAngularImpulse *= (float)Math.exp(-dt * 2.8);
         if (Math.abs(this.starAngularImpulse) < 0.002F) {
            this.starAngularImpulse = 0.0F;
         }
      }
   }

   private void advanceArmillarySpin(float dt, float freezeFactor) {
      if (dt <= 0.0F || this.draggingGlass) {
         return;
      }
      float speedScale = 1.0F - Mth.clamp(freezeFactor, 0.0F, 0.96F);
      this.armSpinOffsetRad = wrapSpinAngle(this.armSpinOffsetRad + this.armSpinVel * speedScale * dt);
      if (Math.abs(this.armSpinVel) > 0.001F) {
         this.armSpinVel *= (float)Math.exp(-dt * 2.6);
         if (Math.abs(this.armSpinVel) < 0.002F) {
            this.armSpinVel = 0.0F;
         }
      }
   }

   private void advanceRippleAges(float dt) {
      if (dt <= 0.0F) {
         return;
      }
      for (int i = 0; i < MAX_RIPPLES; i++) {
         int base = i * 4;
         if (this.rippleBuf[base + 3] > 0.005F) {
            float nextAge = this.rippleBuf[base + 2] + dt;
            if (nextAge > MAX_RIPPLE_AGE_SEC) {
               this.rippleBuf[base + 3] = 0.0F;
               this.rippleBuf[base + 2] = 0.0F;
            } else {
               this.rippleBuf[base + 2] = nextAge;
            }
         }
      }
   }

   private void emitWakeRippleIfMoved(float mouseX, float mouseY) {
      if (Float.isNaN(this.lastWakeMouseX) || Float.isNaN(this.lastWakeMouseY)) {
         this.lastWakeMouseX = mouseX;
         this.lastWakeMouseY = mouseY;
         return;
      }
      float dx = mouseX - this.lastWakeMouseX;
      float dy = mouseY - this.lastWakeMouseY;
      float dist = Mth.sqrt(dx * dx + dy * dy);
      if (dist >= WAKE_STEP_GUI_PX) {
         float strength = Mth.clamp(0.28F + (dist - WAKE_STEP_GUI_PX) * 0.006F, 0.28F, 0.48F);
         this.pushRipple(mouseX, mouseY, strength);
         this.lastWakeMouseX = mouseX;
         this.lastWakeMouseY = mouseY;
      }
   }

   public void pushRipple(float guiX, float guiY, float strength) {
      int slot = this.nextRippleSlot;
      this.nextRippleSlot = (this.nextRippleSlot + 1) % MAX_RIPPLES;
      int base = slot * 4;
      this.rippleBuf[base] = guiX;
      this.rippleBuf[base + 1] = guiY;
      this.rippleBuf[base + 2] = 0.0F;
      this.rippleBuf[base + 3] = Mth.clamp(strength, 0.05F, 1.0F);
   }

   private void clearRipples() {
      for (int i = 0; i < this.rippleBuf.length; i++) {
         this.rippleBuf[i] = 0.0F;
      }
      this.nextRippleSlot = 0;
      this.lastWakeMouseX = Float.NaN;
      this.lastWakeMouseY = Float.NaN;
   }

   private boolean isInsideSourceZone(float mx, float my) {
      return Math.abs(mx - this.sourceAnchorX) <= SOURCE_HALF_EXTENT
         && Math.abs(my - this.sourceAnchorY) <= SOURCE_HALF_EXTENT;
   }

   private boolean isInsideGlassBody(PinnedGeometry g, float mx, float my, float pad) {
      if (mx >= g.mainX() - pad && mx <= g.mainX() + g.mainW() + pad
         && my >= g.mainY() - pad && my <= g.mainY() + g.mainH() + pad) {
         return true;
      }
      // Step 8.5：锁定态将下方（或贴底时上方）悬浮微玻璃读数条纳入保持区，阅读底栏绝不误解锁
      if (this.isPinned()) {
         int barY = computeReadoutBarY(g);
         if (mx >= g.mainX() - pad && mx <= g.mainX() + g.mainW() + pad
            && my >= Math.min(g.mainY() + g.mainH(), barY) - 2.0F
            && my <= Math.max(g.mainY(), barY + READOUT_BAR_HEIGHT) + pad) {
            return true;
         }
      }
      if (g.dualBodyPod() && g.podOuterRadius() > 1.0F) {
         float dx = mx - g.podCenterX();
         float dy = my - g.podCenterY();
         float r = g.podOuterRadius() + pad;
         if (dx * dx + dy * dy <= r * r) {
            return true;
         }
         float neckMinX = g.podOnRight() ? (g.mainX() + g.mainW() - 6.0F) : (g.podCenterX() - 4.0F);
         float neckMaxX = g.podOnRight() ? (g.podCenterX() + 4.0F) : (g.mainX() + 6.0F);
         float neckMinY = g.podCenterY() - g.podOuterRadius() * 0.72F - pad;
         float neckMaxY = g.podCenterY() + g.podOuterRadius() * 0.72F + pad;
         if (mx >= neckMinX && mx <= neckMaxX && my >= neckMinY && my <= neckMaxY) {
            return true;
         }
      }
      return false;
   }

   private boolean isInsideBlackHolePod(PinnedGeometry g, float mx, float my) {
      float radius = g.dualBodyPod() ? g.podOuterRadius() : (g.podInnerRadius() + 4.5F);
      if (radius <= 2.0F) {
         return false;
      }
      float dx = mx - g.podCenterX();
      float dy = my - g.podCenterY();
      return dx * dx + dy * dy <= radius * radius;
   }

   private boolean isInsideCorridor(PinnedGeometry g, float mx, float my) {
      float ax = this.sourceAnchorX;
      float ay = this.sourceAnchorY;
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
      float px, float py,
      float ax, float ay,
      float bx, float by,
      float cx, float cy
   ) {
      float d1 = sign2D(px, py, ax, ay, bx, by);
      float d2 = sign2D(px, py, bx, by, cx, cy);
      float d3 = sign2D(px, py, cx, cy, ax, ay);
      boolean hasNeg = (d1 < 0.0F) || (d2 < 0.0F) || (d3 < 0.0F);
      boolean hasPos = (d1 > 0.0F) || (d2 > 0.0F) || (d3 > 0.0F);
      return !(hasNeg && hasPos);
   }

   private static float sign2D(float px, float py, float x1, float y1, float x2, float y2) {
      return (px - x2) * (y1 - y2) - (x1 - x2) * (py - y2);
   }
}
