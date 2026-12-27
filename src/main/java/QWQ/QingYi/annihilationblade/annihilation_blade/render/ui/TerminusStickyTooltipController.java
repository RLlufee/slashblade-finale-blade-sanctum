package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.ui.TooltipPinCoordinator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃交互式黑洞碎镜 Tooltip终端 · 独立平滑淡入淡出 × 360° 星渊外环蓄力/操控 × 360° 球面轨道相机控制器。
 * <p>
 * 核心交互与状态架构：
 * <ul>
 *   <li><b>独立显隐生命周期</b>：显隐进度（{@code visibilityProgress}）与锁定态解耦——无论从普通悬停移走还是锁定解散，
 *       均由 {@code ScreenEvent.Render.Post} 平滑缓动淡出（划到相邻物品自动加速至 {@code 0.12s}），淡出半途移回可无缝折返淡入；</li>
 *   <li><b>360° 星渊外环双栖交互</b>：未锁定时外环本身即为顺时针高能蓄力进度环（带前沿炽白彗星头），蓄满闭合爆出环向锁止冲击波；
 *       锁定后外环纳入精准保持区，光标悬停触发局部磁吸高亮，左键拖拽外环或面板均平滑隐板进入 360° IMAX 纯享观星，
 *       单击外环激起双向对撞脉冲波，双击复位，滚轮缩放，右键瞬切蓝图；</li>
 *   <li><b>零粘手与零吞键边界</b>：窄三角形安全走廊 + 未进面板背离 0ms 瞬解 + 划到其他物品立即 {@code unpin}；
 *       面板与外环之外单击 0ms 解锁并放行点击给背包/JEI，所有被吞按键均成对记录掩码确保按下/抬起严格匹配。</li>
 * </ul>
 * 鼠标/键盘输入与拖拽路由委派给 {@link TerminusTooltipInputHandler}，吞噬法则提交与 E 键闭幕演出委派给 {@link TerminusTooltipSwallowDirector}，
 * 球面轨道相机物理与外环/保持区几何求解委派给 {@link TerminusTooltipCameraDynamics}。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusStickyTooltipController implements
   TerminusTooltipShowcaseController.StageCallback,
   TerminusTooltipFeedbackSink,
   TooltipPinCoordinator.PinOwner {
   public static final String PIN_OWNER_ID = "terminus_tooltip";
   public static final TerminusStickyTooltipController INSTANCE = new TerminusStickyTooltipController();

   private static final float FADE_IN_DURATION_SEC = 0.16F;
   static final float FADE_OUT_DURATION_SEC = 0.36F;
   static final float FAST_FADE_OUT_DURATION_SEC = 0.12F;
   // E 键奇点全吸闭幕演出总时长（0~0.74s 全吸 -> 0.74~1.30s 坍缩 -> 1.30~1.55s 停顿与细刃 -> 1.55~2.65s 落句 -> 2.65~2.95s 熄灭）
   public static final float SINGULARITY_DISMISS_DURATION_SEC = TerminusPoemDirector.DISMISS_TOTAL_SEC;
   // ── 三幕分时序演出节拍（避免仓促闪现） ──
   // Act I (0.00s → 0.86s)：奇点蓄压 → 黑洞大尺度沉重爆胀 + 3D推镜旋入 → 黄金呼吸定格（0 碎镜，100% 视线归黑洞）
   // Act II (0.86s → 1.56s)：咔嚓碎裂微震 → 280+ 碎玻璃化作漫天混沌流星雨划破屏幕
   // Act III(1.42s → 2.22s)：黑洞引力急刹回旋 → 领航星核舒展为锐利晶体并浮现铭文 → 逐一归位成阵
   public static final float ACT1_BH_CHARGE_SEC = 0.20F;
   public static final float ACT1_BH_EXPAND_END_SEC = 0.72F;
   public static final float ACT2_SHARD_BURST_START_SEC = 0.86F;
   public static final float ACT3_SHARD_SETTLE_SPAN_SEC = 1.36F;
   static final float LEAVE_GRACE_SEC = 0.22F;
   static final float SOURCE_HALF_EXTENT = 18.0F;
   static final float PANEL_KEEP_PAD = 18.0F;
   static final float PANEL_CLICK_PAD = 12.0F;
   static final float RING_HIT_HALF_WIDTH_GUI_PX = 16.0F;
   static final float RING_KEEP_HALF_WIDTH_GUI_PX = 24.0F;
   static final float DRAG_START_DIST_SQ = 42.25F; // 6.5 GUI px，防点击 SE 碎镜误判为拖拽
   static final float RING_PULSE_DURATION_SEC = 0.72F;
   /** 蓝图扫描波平滑横扫总时长（支持中途无损反向收回）。 */
   public static final float BLUEPRINT_SCAN_DURATION_SEC = 0.56F;

   // 默认展示构图参数
   public static final float DEFAULT_ORBIT_YAW = 0.08F;
   public static final float DEFAULT_ORBIT_PITCH = 0.165F;
   public static final float DEFAULT_CAM_DIST = 12.4F;
   public static final float DEFAULT_ROLL_RAD = 0.21F;
   public static final float MIN_CAM_DIST = 7.2F;
   public static final float MAX_CAM_DIST = 19.5F;

   public enum PinPhase {
      IDLE,
      CHARGING,
      PINNED
   }

   public record PinnedGeometry(
      float mainX,
      float mainY,
      float mainW,
      float mainH,
      int screenW,
      int screenH,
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

   /** 360° 外环解析命中结果（与 ab_tooltip_blackhole.fsh 的椭圆方程 1:1 对齐）。 */
   record RingSample(float distGuiPx, float angleRad) {
   }

   public record FrameInteraction(
      float pinProgress,
      boolean pinned,
      float pinFlash,
      float lockExpand,
      boolean stickyEnabled,
      float ringHoverStrength,
      float ringHoverAngleRad,
      float ringPulseAge,
      float ringPulseOriginAng,
      boolean ringHovered,
      float orbitYawRad,
      float orbitPitchRad,
      float camDist,
      float rollRad,
      float orbitSpinEnergy,
      float shakeOffsetX,
      float shakeOffsetY,
      float lockRecoilPulse,
      float panelOpacity,
      float ringAlphaScale,
      boolean pureGazeActive,
      boolean draggingOrbit,
      float blueprintMix,
      float blueprintScanEdge,
      boolean blueprintLocked,
      float visibilityAlpha,
      float blackHoleBirthScale,
      float shardDeployProgress,
      TerminusTooltipShowcaseController.ShowcaseState showcase,
      float singularityDismissProgress,
      TerminusPoemDirector.ClosingSnapshot closing
   ) {
      public FrameInteraction(
         float pinProgress, boolean pinned, float pinFlash, float lockExpand, boolean stickyEnabled,
         float ringHoverStrength, float ringHoverAngleRad, float ringPulseAge, float ringPulseOriginAng, boolean ringHovered,
         float orbitYawRad, float orbitPitchRad, float camDist, float rollRad, float orbitSpinEnergy,
         float shakeOffsetX, float shakeOffsetY, float lockRecoilPulse, float panelOpacity, float ringAlphaScale,
         boolean pureGazeActive, boolean draggingOrbit, float blueprintMix, float blueprintScanEdge, boolean blueprintLocked,
         float visibilityAlpha, float blackHoleBirthScale, float shardDeployProgress,
         TerminusTooltipShowcaseController.ShowcaseState showcase
      ) {
         this(pinProgress, pinned, pinFlash, lockExpand, stickyEnabled,
            ringHoverStrength, ringHoverAngleRad, ringPulseAge, ringPulseOriginAng, ringHovered,
            orbitYawRad, orbitPitchRad, camDist, rollRad, orbitSpinEnergy,
            shakeOffsetX, shakeOffsetY, lockRecoilPulse, panelOpacity, ringAlphaScale,
            pureGazeActive, draggingOrbit, blueprintMix, blueprintScanEdge, blueprintLocked,
            visibilityAlpha, blackHoleBirthScale, shardDeployProgress, showcase, 0.0F, TerminusPoemDirector.ClosingSnapshot.INACTIVE);
      }

      public FrameInteraction(
         float pinProgress, boolean pinned, float pinFlash, float lockExpand, boolean stickyEnabled,
         float ringHoverStrength, float ringHoverAngleRad, float ringPulseAge, float ringPulseOriginAng, boolean ringHovered,
         float orbitYawRad, float orbitPitchRad, float camDist, float rollRad, float orbitSpinEnergy,
         float shakeOffsetX, float shakeOffsetY, float lockRecoilPulse, float panelOpacity, float ringAlphaScale,
         boolean pureGazeActive, boolean draggingOrbit, float blueprintMix, float blueprintScanEdge, boolean blueprintLocked,
         float visibilityAlpha, float blackHoleBirthScale, float shardDeployProgress,
         TerminusTooltipShowcaseController.ShowcaseState showcase,
         float singularityDismissProgress
      ) {
         this(pinProgress, pinned, pinFlash, lockExpand, stickyEnabled,
            ringHoverStrength, ringHoverAngleRad, ringPulseAge, ringPulseOriginAng, ringHovered,
            orbitYawRad, orbitPitchRad, camDist, rollRad, orbitSpinEnergy,
            shakeOffsetX, shakeOffsetY, lockRecoilPulse, panelOpacity, ringAlphaScale,
            pureGazeActive, draggingOrbit, blueprintMix, blueprintScanEdge, blueprintLocked,
            visibilityAlpha, blackHoleBirthScale, shardDeployProgress, showcase, singularityDismissProgress,
            TerminusPoemDirector.ClosingSnapshot.INACTIVE);
      }
   }

   final TerminusTooltipInputHandler inputHandler = new TerminusTooltipInputHandler();
   final TerminusTooltipSwallowDirector swallowDirector = new TerminusTooltipSwallowDirector();
   final TerminusTooltipCameraDynamics cameraDynamics = new TerminusTooltipCameraDynamics();

   PinPhase phase = PinPhase.IDLE;
   @Nullable Screen ownerScreen;
   @Nullable PinnedGeometry lockedGeometry;
   ItemStack pinnedStack = ItemStack.EMPTY;
   List<Component> pinnedTitle = List.of();

   // 独立平滑淡入淡出 + 三幕导演时序（Act I 黑洞宽阔胀开定格 -> Act II 炸碎流星雨 -> Act III 引力归位）
   // 普通退场的剩余量。首次入场由 enterTimelineSec 淡入，退场冻结该时钟，移回时反向恢复剩余量。
   float visibilityProgress;
   float enterTimelineSec;
   boolean act2BurstTriggered;
   @Nullable Screen lastRenderedScreen;
   @Nullable PinnedGeometry lastRenderedGeometry;
   ItemStack lastRenderedStack = ItemStack.EMPTY;
   List<Component> lastRenderedTitle = List.of();

   float sourceAnchorX;
   float sourceAnchorY;
   boolean hasEnteredInteractive;
   float leaveGraceTimer;

   private long lastNs;
   float clockSec;
   float chargeProgress;
   float pinFlash;
   float lockExpand;
   private boolean stickyEnabledLast = true;

   // 360° 外环交互视觉状态（局部磁吸高亮 + 点击双向对撞脉冲波）
   boolean ringHoveredNow;
   float ringHoverStrength;
   float ringHoverAngleRad;
   float ringPulseAge;
   float ringPulseOriginAng;

   // 360° 球面轨道相机双重阻尼物理状态
   float orbitYaw = DEFAULT_ORBIT_YAW;
   float orbitPitch = DEFAULT_ORBIT_PITCH;
   float targetOrbitYaw = DEFAULT_ORBIT_YAW;
   float targetOrbitPitch = DEFAULT_ORBIT_PITCH;
   float orbitYawVel;
   float orbitPitchVel;
   float smoothDragYawVel;
   float smoothDragPitchVel;
   float camDist = DEFAULT_CAM_DIST;
   float targetCamDist = DEFAULT_CAM_DIST;
   private float rollRad = DEFAULT_ROLL_RAD;
   float hoverParallaxYaw;
   float hoverParallaxPitch;
   float dynamicRollBank;
   float orbitSpinEnergy;
   boolean resettingCamera;

   // 克制高频阻尼微震屏与满环锁止奇点微坍缩回弹
   float shakeTrauma;
   float shakePhase;
   float shakeOffsetX;
   float shakeOffsetY;
   float lockRecoil;

   // 纯享观星、拖拽自动隐板与角动量完整阻尼滑行状态
   boolean pureGazeLocked;
   boolean dragCoasting;
   boolean postCoastFreezeLeave;
   float postCoastMouseX;
   float postCoastMouseY;
   float panelOpacity = 1.0F;
   float ringAlphaScale = 1.0F;
   float postDragHoldSec;

   // 蓝图双态扫描状态（Shift 实时轮询 Screen.hasShiftDown，彻底杜绝切窗卡键）
   boolean lastShiftDown;
   boolean blueprintToggled;
   float blueprintScanLinear;
   float blueprintMix;
   float blueprintScanEdge;

   // 左键拖拽（双轨分流：空位/外环拖观星 vs 碎镜拖拽甩飞碰撞）与成对按键拦截掩码
   boolean leftDown;
   boolean draggingOrbit;
   boolean draggingShardMode;
   boolean pressedControlBadge;
   @Nullable TerminusShardField.Shard pressedShard;
   boolean pressedOnRing;
   boolean pressedDuringCoast;
   float pressRingAngleRad;
   float pressOriginX;
   float pressOriginY;
   float lastDragX;
   float lastDragY;
   float lastClickClock = -10.0F;
   private int suppressedMouseButtonsMask;
   boolean suppressedEscRelease;
   boolean suppressedERelease;

   // E 键奇点全吸闭幕演出与「暂时禁用特殊 Tooltip」会话状态（跨界面保持，reset 不清空 temporarilyDisabled）
   boolean temporarilyDisabled;
   boolean singularityDismissActive;
   float dismissStartScale;
   float singularityDismissSec;
   boolean singularityAbsorbBurstDone;
   private long disabledBladeHoverNs;
   @Nullable private Screen disabledHoverScreen;

   private boolean hoveredThisFrame;
   private boolean renderedPinnedThisFrame;
   private boolean otherTooltipThisFrame;

   private TerminusStickyTooltipController() {
      TooltipPinCoordinator.INSTANCE.registerOwner(this);
   }

   @Override
   public String ownerId() {
      return PIN_OWNER_ID;
   }

   @Override
   public void releasePin(boolean immediate) {
      if (immediate) {
         this.reset();
      } else if (this.phase != PinPhase.IDLE) {
         this.unpin();
      }
   }

   public PinPhase phase() {
      return this.phase;
   }

   public boolean isPinned() {
      return this.phase == PinPhase.PINNED && this.lockedGeometry != null && !this.pinnedStack.isEmpty();
   }

   /** 当前是否已被玩家在锁定态按 E 键触发「暂时禁用特殊 Tooltip」。 */
   public boolean isTemporarilyDisabled() {
      return this.temporarilyDisabled;
   }

   /** 手动设置暂时禁用状态（用于 Alt+E / 中键唤回或 /terminus debug reset）。 */
   public void setTemporarilyDisabled(boolean disabled) {
      this.temporarilyDisabled = disabled;
      if (!disabled) {
         this.disabledBladeHoverNs = 0L;
         this.disabledHoverScreen = null;
      }
   }

   /** 当前是否正在播放 E 键奇点全吸坍缩闭幕演出。 */
   public boolean isSingularityDismissActive() {
      return this.singularityDismissActive;
   }

   /** 在暂时禁用状态下悬停湮灭之刃时由事件层记录，用于悬停按 Alt+E 或中键精准唤回特效。 */
   public void noteDisabledBladeHovered(@Nullable Screen screen) {
      this.disabledBladeHoverNs = System.nanoTime();
      this.disabledHoverScreen = screen;
   }

   boolean isDisabledBladeHoveredRecently(@Nullable Screen screen) {
      return this.temporarilyDisabled
         && screen != null
         && screen == this.disabledHoverScreen
         && (System.nanoTime() - this.disabledBladeHoverNs) <= 200_000_000L;
   }

   /** 当前 E 键奇点全吸闭幕演出精确快照（0~2.95s 五幕全同源）。 */
   public TerminusPoemDirector.ClosingSnapshot closingSnapshot() {
      if (!this.singularityDismissActive) {
         return TerminusPoemDirector.ClosingSnapshot.INACTIVE;
      }
      return TerminusPoemDirector.evaluateClosing(
         this.singularityDismissSec,
         this.dismissStartScale,
         TerminusPoemDirector.INSTANCE.closingUsedMutatedEcho()
      );
   }

   /** 当前 E 键奇点全吸闭幕演出归一化进度（0.0 = 非闭幕态，0.0..1.0 = 全吸 -> 坍缩 -> 停顿细刃 -> 落句 -> 熄灭）。 */
   public float singularityDismissProgress() {
      if (!this.singularityDismissActive) {
         return 0.0F;
      }
      return Mth.clamp(this.singularityDismissSec / SINGULARITY_DISMISS_DURATION_SEC, 0.0F, 1.0F);
   }

   @Nullable
   public PinnedGeometry renderPostGeometry() {
      return this.isPinned() ? this.lockedGeometry : this.lastRenderedGeometry;
   }

   public ItemStack renderPostStack() {
      return this.isPinned() ? this.pinnedStack : this.lastRenderedStack;
   }

   public List<Component> renderPostTitle() {
      return this.isPinned() ? this.pinnedTitle : this.lastRenderedTitle;
   }

   public void markRenderedPinnedThisFrame() {
      this.renderedPinnedThisFrame = true;
   }

   public boolean wasRenderedPinnedThisFrame() {
      return this.renderedPinnedThisFrame;
   }

   public void notifyOtherTooltipThisFrame() {
      this.otherTooltipThisFrame = true;
   }

   /** 缓动视觉总透明度：淡入迅速拉起供黑洞骤胀演出，淡出走光滑 Hermite 曲线；E 键闭幕演出末段平滑熄灭。 */
   public float visibilityAlpha() {
      if (this.singularityDismissActive) {
         return this.closingSnapshot().masterAlpha();
      }
      float omt = 1.0F - Mth.clamp(this.enterTimelineSec / FADE_IN_DURATION_SEC, 0.0F, 1.0F);
      return (1.0F - omt * omt * omt) * this.fadeRetention();
   }

   private float fadeRetention() {
      float t = this.visibilityProgress;
      return t * t * (3.0F - 2.0F * t);
   }

   /** Act I（0.00s → 0.72s）：奇点蓄压 → 快速爆胀至 1.07× → 引力沉降定格 1.00×；E 键闭幕先微胀吸能再坍缩成奇点。 */
   public float blackHoleBirthScale() {
      if (this.singularityDismissActive) {
         return this.closingSnapshot().blackHoleScale();
      }
      float keep = this.fadeRetention();
      return Mth.lerp(keep * keep, 0.04F, evalBlackHoleBirthScale(this.enterTimelineSec));
   }

   /** 碎镜只从已经展开的比例收回。E 闭幕另行推进已可见的碎镜。 */
   public float shardDeployProgress() {
      float deployed = evalShardDeployProgress(this.enterTimelineSec);
      if (this.singularityDismissActive) {
         return this.closingSnapshot().absorbPhase() < 0.999F ? deployed : 0.0F;
      }
      float fast = Mth.clamp((this.fadeRetention() - 0.18F) / 0.82F, 0.0F, 1.0F);
      return deployed * fast * fast;
   }

   /** 供控制器与调试预览模式共享的精确 Act I 黑洞爆胀曲线（奇点蓄压 → 沉重爆发过冲 → 稳态呼吸定格）。 */
   public static float evalBlackHoleBirthScale(float timelineSec) {
      if (timelineSec <= 0.0F) {
         return 0.04F;
      }
      if (timelineSec < ACT1_BH_CHARGE_SEC) {
         // 0.00s ~ 0.20s：奇点蓄压点亮（0.04 -> 0.15，给爆发前蓄足张力）
         float u = timelineSec / ACT1_BH_CHARGE_SEC;
         return 0.04F + 0.11F * (u * u);
      }
      if (timelineSec < ACT1_BH_EXPAND_END_SEC) {
         // 0.20s ~ 0.72s：史瓦西黑洞带着天体质量的沉重感大尺度爆胀至 1.06×（中段舒展清晰可见）
         float u = (timelineSec - ACT1_BH_CHARGE_SEC) / (ACT1_BH_EXPAND_END_SEC - ACT1_BH_CHARGE_SEC);
         float ease = 1.0F - (float)Math.pow(1.0F - u, 2.25);
         float sCurve = u * u * (3.0F - 2.0F * u);
         float blended = Mth.lerp(0.38F, ease, sCurve);
         float overshoot = Mth.sin(u * (float)Math.PI) * 0.068F;
         // 末端与下一段的 1.032 倍起点相接，避免 0.72 秒处跳变。
         return Mth.clamp(0.15F + 0.85F * blended + overshoot + 0.032F * u * u * u, 0.04F, 1.065F);
      }
      if (timelineSec < ACT2_SHARD_BURST_START_SEC) {
         // 0.72s ~ 0.86s：从微过冲沉稳回沉至 1.00 并留出完整黄金呼吸停顿
         float u = (timelineSec - ACT1_BH_EXPAND_END_SEC) / (ACT2_SHARD_BURST_START_SEC - ACT1_BH_EXPAND_END_SEC);
         float smooth = u * u * (3.0F - 2.0F * u);
         return Mth.lerp(smooth, 1.032F, 1.0F);
      }
      return 1.0F;
   }

   /** 控制器与调试预览共享的碎镜碎裂与归位线性时钟，跨度 1.36 秒。 */
   public static float evalShardDeployProgress(float timelineSec) {
      if (timelineSec <= ACT2_SHARD_BURST_START_SEC) {
         return 0.0F;
      }
      return Mth.clamp((timelineSec - ACT2_SHARD_BURST_START_SEC) / ACT3_SHARD_SETTLE_SPAN_SEC, 0.0F, 1.0F);
   }

   /** Act I 宽银幕 3D 推镜与天体旋入衰减权重（1.0 -> 0.0，配合黑洞爆胀呈现大尺度纵深动感）。 */
   private float act1CameraIntroFactor() {
      float u = Mth.clamp(this.enterTimelineSec / ACT2_SHARD_BURST_START_SEC, 0.0F, 1.0F);
      float inv = 1.0F - u;
      return inv * inv * inv;
   }

   public void reset() {
      this.phase = PinPhase.IDLE;
      this.ownerScreen = null;
      this.lockedGeometry = null;
      this.pinnedStack = ItemStack.EMPTY;
      this.pinnedTitle = List.of();
      this.clearFadeCache();
      this.visibilityProgress = 0.0F;
      this.enterTimelineSec = 0.0F;
      this.act2BurstTriggered = false;
      this.hasEnteredInteractive = false;
      this.leaveGraceTimer = 0.0F;
      this.chargeProgress = 0.0F;
      this.pinFlash = 0.0F;
      this.lockExpand = 0.0F;
      this.ringHoveredNow = false;
      this.ringHoverStrength = 0.0F;
      this.ringPulseAge = 0.0F;
      this.resetCameraImmediate();
      this.shakeTrauma = 0.0F;
      this.shakeOffsetX = 0.0F;
      this.shakeOffsetY = 0.0F;
      this.lockRecoil = 0.0F;
      this.pureGazeLocked = false;
      this.dragCoasting = false;
      this.postCoastFreezeLeave = false;
      this.panelOpacity = 1.0F;
      this.ringAlphaScale = 1.0F;
      this.postDragHoldSec = 0.0F;
      this.blueprintToggled = false;
      this.lastShiftDown = false;
      this.blueprintScanLinear = 0.0F;
      this.blueprintMix = 0.0F;
      this.blueprintScanEdge = 0.0F;
      this.leftDown = false;
      this.draggingOrbit = false;
      this.draggingShardMode = false;
      this.pressedControlBadge = false;
      this.pressedShard = null;
      this.pressedOnRing = false;
      this.pressedDuringCoast = false;
      // 若玩家在 E 键闭幕动画演到半途时直接关闭界面，确保立刻落盘「暂时禁用」意图（且 reset 绝不清零 temporarilyDisabled）
      if (this.singularityDismissActive) {
         this.temporarilyDisabled = true;
         this.singularityDismissActive = false;
         this.singularityDismissSec = 0.0F;
         this.singularityAbsorbBurstDone = false;
      }
      this.suppressedMouseButtonsMask = 0;
      this.suppressedEscRelease = false;
      this.suppressedERelease = false;
      this.hoveredThisFrame = false;
      this.renderedPinnedThisFrame = false;
      this.otherTooltipThisFrame = false;
      TerminusTooltipShowcaseController.INSTANCE.reset();
      TerminusShardField.INSTANCE.resetDynamics();
      TerminusPoemDirector.INSTANCE.resetSession();
      TerminusCausalField.INSTANCE.resetSessionImmediate();
      TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
      TerminusCausalHistory.INSTANCE.clear();
      TerminusBlueprintInspector.INSTANCE.reset();
      TooltipPinCoordinator.INSTANCE.notifyReleased(PIN_OWNER_ID);
   }

   /** 解除锁定并无缝衔接至独立平滑淡出流程（不粘手、零输入阻断）。 */
   public void unpin() {
      if (this.lockedGeometry != null && !this.pinnedStack.isEmpty()) {
         this.lastRenderedGeometry = this.lockedGeometry;
         this.lastRenderedStack = this.pinnedStack.copy();
         this.lastRenderedTitle = this.pinnedTitle;
         if (this.ownerScreen != null) {
            this.lastRenderedScreen = this.ownerScreen;
         }
      }
      this.phase = PinPhase.IDLE;
      this.ownerScreen = null;
      this.lockedGeometry = null;
      this.pinnedStack = ItemStack.EMPTY;
      this.pinnedTitle = List.of();
      this.hasEnteredInteractive = false;
      this.leaveGraceTimer = 0.0F;
      if (this.draggingShardMode) {
         TerminusShardField.INSTANCE.endDragShard(this);
      }
      this.ringHoveredNow = false;
      this.leftDown = false;
      this.draggingOrbit = false;
      this.draggingShardMode = false;
      this.pressedControlBadge = false;
      this.pressedShard = null;
      this.pressedOnRing = false;
      this.pressedDuringCoast = false;
      this.pureGazeLocked = false;
      this.dragCoasting = false;
      this.postCoastFreezeLeave = false;
      this.postDragHoldSec = 0.0F;
      TerminusTooltipShowcaseController.INSTANCE.stopLaw();
      TooltipPinCoordinator.INSTANCE.notifyReleased(PIN_OWNER_ID);
   }

   void clearFadeCache() {
      this.lastRenderedScreen = null;
      this.lastRenderedGeometry = null;
      this.lastRenderedStack = ItemStack.EMPTY;
      this.lastRenderedTitle = List.of();
   }

   void resetCameraImmediate() {
      this.orbitYaw = DEFAULT_ORBIT_YAW;
      this.orbitPitch = DEFAULT_ORBIT_PITCH;
      this.targetOrbitYaw = DEFAULT_ORBIT_YAW;
      this.targetOrbitPitch = DEFAULT_ORBIT_PITCH;
      this.orbitYawVel = 0.0F;
      this.orbitPitchVel = 0.0F;
      this.smoothDragYawVel = 0.0F;
      this.smoothDragPitchVel = 0.0F;
      this.camDist = DEFAULT_CAM_DIST;
      this.targetCamDist = DEFAULT_CAM_DIST;
      this.rollRad = DEFAULT_ROLL_RAD;
      this.hoverParallaxYaw = 0.0F;
      this.hoverParallaxPitch = 0.0F;
      this.dynamicRollBank = 0.0F;
      this.orbitSpinEnergy = 0.0F;
      this.resettingCamera = false;
   }

   /** 每当 RenderTooltipEvent.Pre 命中湮灭之刃时调用；返回 true 表示由 ScreenEvent.Render.Post 顶层单次绘制。 */
   public boolean onBladeTooltipHovered(
      @Nullable Screen screen,
      ItemStack stack,
      List<Component> titleOnly,
      PinnedGeometry geom,
      int mouseX,
      int mouseY,
      boolean stickyEnabled,
      float chargeSeconds
   ) {
      this.hoveredThisFrame = true;
      this.stickyEnabledLast = stickyEnabled;

      if (this.lastRenderedScreen != null && this.lastRenderedScreen != screen) {
         this.reset();
      }
      if (this.ownerScreen != null && this.ownerScreen != screen) {
         this.reset();
      }

      // 若已锁定，直接交由本帧随后的 ScreenEvent.Render.Post 统一推进时钟与动力学，避免同帧双次 stepClock 吞掉 dt
      if (this.phase == PinPhase.PINNED && this.lockedGeometry != null) {
         this.pinnedStack = stack.copy();
         this.pinnedTitle = titleOnly;
         this.lastRenderedScreen = screen;
         this.lastRenderedStack = this.pinnedStack;
         this.lastRenderedTitle = titleOnly;
         this.lastRenderedGeometry = this.lockedGeometry;
         return true;
      }

      float dt = this.stepClock();

      // 无论是否启用粘滞锁定，均推进三幕导演时序（Act I 黑洞宽阔胀开 -> Act II 炸碎流星雨 -> Act III 归位）
      if (this.visibilityProgress <= 0.0F) {
         this.visibilityProgress = 1.0F;
         this.enterTimelineSec = 0.0F;
         this.act2BurstTriggered = false;
         TerminusShardField.INSTANCE.rollNewFractureSession();
         TerminusShardField.INSTANCE.resetDynamics();
      }
      this.advanceEnterTimeline(dt);
      this.lastRenderedScreen = screen;
      this.lastRenderedStack = stack.copy();
      this.lastRenderedTitle = titleOnly;
      this.lastRenderedGeometry = geom;

      this.cameraDynamics.advanceAmbientDynamics(this, dt, geom, mouseX, mouseY, false);
      // 未锁定时清除芯片悬停高亮，避免未锁定状态出现“假按钮”误导
      TerminusTooltipShowcaseController.INSTANCE.tick(dt, -9999.0F, -9999.0F, false, this);

      if (!stickyEnabled || screen == null) {
         if (this.phase != PinPhase.IDLE) {
            this.unpin();
         }
         this.chargeProgress = 1.0F;
         return false;
      }

      if (this.phase == PinPhase.IDLE) {
         this.phase = PinPhase.CHARGING;
         this.ownerScreen = screen;
         this.sourceAnchorX = mouseX;
         this.sourceAnchorY = mouseY;
         this.chargeProgress = 0.0F;
      } else {
         // 光标防抖位移检测：大幅移动超过 26px 重置蓄力，防止划背包时不知不觉悄悄锁定
         float dx = mouseX - this.sourceAnchorX;
         float dy = mouseY - this.sourceAnchorY;
         if (dx * dx + dy * dy > 26.0F * 26.0F) {
            this.sourceAnchorX = mouseX;
            this.sourceAnchorY = mouseY;
            this.chargeProgress = 0.0F;
         }
      }

      this.pinnedStack = stack.copy();
      this.pinnedTitle = titleOnly;
      this.lockedGeometry = geom;

      float safeDuration = Math.max(0.25F, chargeSeconds);
      float accel = Screen.hasAltDown() ? 6.0F : 1.0F;
      this.chargeProgress = Mth.clamp(this.chargeProgress + (dt / safeDuration) * accel, 0.0F, 1.0F);
      if (this.chargeProgress >= 1.0F) {
         this.enterPinned(screen, stack, titleOnly, geom);
         return true;
      }
      return false;
   }

   public boolean shouldSuppressOtherTooltip(@Nullable Screen screen, int mouseX, int mouseY) {
      return this.cameraDynamics.shouldSuppressOtherTooltip(this, screen, mouseX, mouseY);
   }

   /** 在 ScreenEvent.Render.Post 顶层推进锁定态或独立平滑淡出态；返回 true 表示本帧由 Post 层绘制。 */
   public boolean tickOnScreenRenderPost(@Nullable Screen screen, int mouseX, int mouseY, boolean stickyEnabled) {
      boolean wasHovered = this.hoveredThisFrame;
      boolean wasOther = this.otherTooltipThisFrame;
      this.hoveredThisFrame = false;
      this.otherTooltipThisFrame = false;
      this.renderedPinnedThisFrame = false;
      this.stickyEnabledLast = stickyEnabled;

      if (screen == null
         || (this.ownerScreen != null && this.ownerScreen != screen)
         || (this.lastRenderedScreen != null && this.lastRenderedScreen != screen)) {
         if (this.phase != PinPhase.IDLE || this.visibilityProgress > 0.0F || this.singularityDismissActive) {
            this.reset();
         }
         return false;
      }

      // E 键奇点全吸闭幕演出独占推进：0~0.74s 全吸 -> 0.74~1.30s 坍缩 -> 1.30~1.55s 停顿与细刃 -> 1.55~2.65s 落句 -> 2.65~2.95s 熄灭
      if (this.singularityDismissActive) {
         return this.swallowDirector.tickSingularityDismiss(this);
      }

      if (!stickyEnabled && this.phase != PinPhase.IDLE) {
         this.unpin();
      }

      if (this.phase == PinPhase.CHARGING) {
         if (wasHovered) {
            // 本帧已由 RenderTooltipEvent.Pre 绘制完毕，不重复绘制
            return false;
         }
         // 蓄力中途移走鼠标：立刻退出蓄力并无缝衔接至下方独立平滑淡出分支
         this.phase = PinPhase.IDLE;
         // 保留最后一帧弧长，下一次进入 CHARGING 时再从零计时。
         this.ownerScreen = null;
         this.pinnedStack = ItemStack.EMPTY;
         this.pinnedTitle = List.of();
         this.lockedGeometry = null;
      }

      if (this.phase == PinPhase.IDLE && wasHovered) {
         // 非粘滞模式悬停期间已由 RenderTooltipEvent.Pre 推进并绘制完毕，绝不二次消耗 dt
         return false;
      }

      float dt = this.stepClock();
      return this.cameraDynamics.tickPinnedAndFadePost(this, screen, mouseX, mouseY, dt, wasHovered, wasOther);
   }

   public boolean onMouseButtonPressed(@Nullable Screen screen, double mouseX, double mouseY, int button, boolean stickyEnabled) {
      return this.inputHandler.onMouseButtonPressed(this, screen, mouseX, mouseY, button, stickyEnabled);
   }

   public boolean onMouseButtonReleased(@Nullable Screen screen, double mouseX, double mouseY, int button) {
      return this.inputHandler.onMouseButtonReleased(this, screen, mouseX, mouseY, button);
   }

   public boolean onMouseDragged(@Nullable Screen screen, double mouseX, double mouseY, int button) {
      return this.inputHandler.onMouseDragged(this, screen, mouseX, mouseY, button);
   }

   public boolean onMouseScrolled(@Nullable Screen screen, double mouseX, double mouseY, double delta, boolean stickyEnabled) {
      return this.inputHandler.onMouseScrolled(this, screen, mouseX, mouseY, delta, stickyEnabled);
   }

   public boolean onKeyPressed(int keyCode) {
      return this.onKeyPressed(null, keyCode);
   }

   public boolean onKeyPressed(@Nullable Screen screen, int keyCode) {
      return this.inputHandler.onKeyPressed(this, screen, keyCode);
   }

   public boolean onKeyReleased(int keyCode) {
      return this.inputHandler.onKeyReleased(this, keyCode);
   }

   /** 闭幕演出期间若窗口尺寸 / GUI 缩放变化，将缓存几何无缝重居中至新画布中心，防止白核与细刃偏位。 */
   public void recenterDismissGeometry(int guiW, int guiH) {
      PinnedGeometry g = this.lastRenderedGeometry;
      if (g == null || guiW <= 2 || guiH <= 2) {
         return;
      }
      float nx = (guiW - g.mainW()) * 0.5F;
      float ny = (guiH - g.mainH()) * 0.5F;
      PinnedGeometry updated = new PinnedGeometry(nx, ny, g.mainW(), g.mainH(), guiW, guiH, guiW * 0.5F, guiH * 0.5F);
      this.lastRenderedGeometry = updated;
      if (this.lockedGeometry != null) {
         this.lockedGeometry = updated;
      }
   }

   public FrameInteraction snapshotInteraction() {
      TerminusTooltipShowcaseController.ShowcaseState showcase = TerminusTooltipShowcaseController.INSTANCE.snapshot();
      float effYaw = this.effectiveOrbitYaw();
      float effPitch = this.effectiveOrbitPitch();
      boolean pinnedNow = this.isPinned();
      boolean shiftNow = this.visibilityProgress > 0.002F && Screen.hasShiftDown();
      boolean configDefaultBp = TerminusConfigSnapshot.current().tooltipStyle() == ModConfig.TerminusTooltipStyle.BLUEPRINT_ARCHIVE;
      boolean effectiveBpLocked = configDefaultBp ^ (this.blueprintToggled || shiftNow);
      return new FrameInteraction(
         this.chargeProgress,
         pinnedNow,
         this.pinFlash,
         this.lockExpand,
         this.stickyEnabledLast,
         this.ringHoverStrength,
         this.ringHoverAngleRad,
         this.ringPulseAge,
         this.ringPulseOriginAng,
         this.ringHoveredNow,
         effYaw - this.act1CameraIntroFactor() * 0.44F,
         Mth.clamp(effPitch - this.act1CameraIntroFactor() * 0.14F, -1.34F, 1.34F),
         Mth.clamp(this.camDist + this.act1CameraIntroFactor() * 4.4F, MIN_CAM_DIST, MAX_CAM_DIST),
         this.effectiveRollRad() + this.act1CameraIntroFactor() * 0.16F,
         this.orbitSpinEnergy,
         this.shakeOffsetX,
         this.shakeOffsetY,
         this.lockRecoilPulse(),
         this.panelOpacity,
         this.ringAlphaScale,
         this.pureGazeLocked || this.draggingOrbit || this.dragCoasting,
         this.draggingOrbit,
         this.blueprintMix,
         this.blueprintScanEdge,
         effectiveBpLocked,
         this.visibilityAlpha(),
         this.blackHoleBirthScale(),
         this.shardDeployProgress(),
         showcase,
         this.singularityDismissProgress(),
         this.closingSnapshot()
      );
   }

   @Override
   public void pushRipple(float guiX, float guiY, float strength) {
      this.swallowDirector.pushRipple(this, guiX, guiY, strength);
   }

   @Override
   public void addSealImpulse(float velImpulse) {
      this.swallowDirector.addSealImpulse(this, velImpulse);
   }

   @Override
   public void triggerPrismPulse(float strength) {
      this.swallowDirector.triggerPrismPulse(this, strength);
   }

   @Override
   public void triggerBlueprintSweep() {
      this.swallowDirector.triggerBlueprintSweep(this);
   }

   @Override
   public void onShardCollided(
      TerminusShardField.Shard a,
      TerminusShardField.Shard b,
      float contactGuiX,
      float contactGuiY,
      float impulse
   ) {
      this.swallowDirector.onShardCollided(this, a, b, contactGuiX, contactGuiY, impulse);
   }

   @Override
   public void onShardCrossedRing(TerminusShardField.Shard shard, float ringAngleRad, float speedGuiPerSec) {
      this.swallowDirector.onShardCrossedRing(this, shard, ringAngleRad, speedGuiPerSec);
   }

   @Override
   public void onShardTidalEnter(TerminusShardField.Shard shard) {
      this.swallowDirector.onShardTidalEnter(this, shard);
   }

   @Override
   public void onShardSwallowed(TerminusShardField.Shard shard, boolean triggerLaw) {
      this.swallowDirector.onShardSwallowed(this, shard, triggerLaw);
   }

   @Override
   public void onShardEjected(TerminusShardField.Shard shard) {
      this.swallowDirector.onShardEjected(this, shard);
   }

   @Override
   public void onClusterReassemble() {
      this.swallowDirector.onClusterReassemble(this);
   }

   /** 推进三幕入场时钟并在 Act II 碎裂瞬间（0.86s）自动注入视界闪光与干脆的引力碎裂微震。 */
   void advanceEnterTimeline(float dt) {
      this.visibilityProgress = Math.min(1.0F, this.visibilityProgress + dt / FADE_IN_DURATION_SEC);
      float prev = this.enterTimelineSec;
      this.enterTimelineSec = Math.min(3.0F, this.enterTimelineSec + dt);
      if (!this.act2BurstTriggered && prev < ACT2_SHARD_BURST_START_SEC && this.enterTimelineSec >= ACT2_SHARD_BURST_START_SEC) {
         this.act2BurstTriggered = true;
         this.pinFlash = Math.max(this.pinFlash, 0.88F);
         this.addShake(0.76F);
      }
   }

   void addShake(float trauma) {
      this.shakeTrauma = Mth.clamp(Math.max(this.shakeTrauma, trauma), 0.0F, 1.0F);
   }

   private float effectiveRollRad() {
      return this.rollRad + this.dynamicRollBank;
   }

   /** 满环锁止奇点微引力坍缩呼吸波形（干脆微缩再回弹，零拖沓）。 */
   private float lockRecoilPulse() {
      if (this.lockRecoil <= 0.002F) {
         return 0.0F;
      }
      return Mth.sin((1.0F - this.lockRecoil) * (float)Math.PI) * this.lockRecoil;
   }

   void triggerCameraReset() {
      this.resettingCamera = true;
      this.pinFlash = Math.max(this.pinFlash, 0.45F);
   }

   void toggleBlueprintMode() {
      this.blueprintToggled = !this.blueprintToggled;
      this.blueprintScanEdge = 1.0F;
      this.pinFlash = Math.max(this.pinFlash, 0.62F);
      this.addShake(0.48F);
   }

   void enterPinned(Screen screen, ItemStack stack, List<Component> titleOnly, PinnedGeometry geom) {
      this.phase = PinPhase.PINNED;
      this.ownerScreen = screen;
      this.pinnedStack = stack.copy();
      this.pinnedTitle = titleOnly;
      this.lockedGeometry = geom;
      this.lastRenderedScreen = screen;
      this.lastRenderedStack = stack.copy();
      this.lastRenderedTitle = titleOnly;
      this.lastRenderedGeometry = geom;
      this.chargeProgress = 1.0F;
      this.hasEnteredInteractive = false;
      this.leaveGraceTimer = 0.0F;
      this.pinFlash = 1.0F;
      this.lockRecoil = 1.0F;
      // 蓄满闭合：环向锁止冲击波 + 奇点微引力坍缩 + 短促克制引力微震（“咔哒锁止”触感）
      this.addShake(0.68F);
      this.ringPulseAge = 0.001F;
      this.ringPulseOriginAng = (float)Math.PI;
      TooltipPinCoordinator.INSTANCE.claimPin(PIN_OWNER_ID, false);
   }

   float effectiveOrbitYaw() {
      return this.orbitYaw + this.hoverParallaxYaw;
   }

   float effectiveOrbitPitch() {
      return Mth.clamp(this.orbitPitch + this.hoverParallaxPitch, -1.34F, 1.34F);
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

   float stepClock() {
      long now = System.nanoTime();
      float dt = this.lastNs == 0L ? (1.0F / 60.0F) : Mth.clamp((now - this.lastNs) / 1.0E9F, 0.0005F, 0.05F);
      this.lastNs = now;
      this.clockSec += dt;
      return dt;
   }

   public String statusSummary() {
      return "Pin=" + this.phase.name()
         + String.format(java.util.Locale.ROOT, "(%.0f%%)", this.chargeProgress * 100.0F)
         + (this.temporarilyDisabled ? "(TEMP_DISABLED)" : "")
         + (this.singularityDismissActive ? "(DISMISSING)" : "")
         + (this.pureGazeLocked ? "(GAZE)" : "")
         + (this.ringHoveredNow ? "(RING)" : "")
         + (this.blueprintMix > 0.5F ? "(BP)" : "(VOID)")
         + String.format(java.util.Locale.ROOT, " dist=%.1f", this.camDist);
   }
}
