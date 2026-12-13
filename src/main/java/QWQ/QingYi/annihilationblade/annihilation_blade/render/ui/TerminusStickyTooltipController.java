package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.glfw.GLFW;

/**
 * 湮灭之刃掌中终焉终端 · 独立平滑淡入淡出 × 360° 星渊外环蓄力/操控 × 360° 球面轨道相机控制器。
 * <p>
 * 核心交互与状态架构：
 * <ul>
 *   <li><b>独立显隐生命周期</b>：显隐进度（{@code visibilityProgress}）与锁定态解耦——无论从普通悬停移走还是锁定解散，
 *       均由 {@code ScreenEvent.Render.Post} 平滑缓动淡出（划到相邻物品自动加速至 {@code 0.10s}），淡出半途移回可无缝折返淡入；</li>
 *   <li><b>360° 星渊外环双栖交互</b>：未锁定时外环本身即为顺时针高能蓄力进度环（带前沿炽白彗星头），蓄满闭合爆出环向锁止冲击波；
 *       锁定后外环纳入精准保持区，光标悬停触发局部磁吸高亮，左键拖拽外环或面板均丝滑隐板进入 360° IMAX 纯享观星，
 *       单击外环激起双向对撞脉冲波，双击复位，滚轮缩放，右键瞬切蓝图；</li>
 *   <li><b>零粘手与零吞键边界</b>：窄三角形安全走廊 + 未进面板背离 0ms 瞬解 + 划到其他物品立即 {@code unpin()}；
 *       面板与外环之外单击 0ms 解锁并放行点击给背包/JEI，所有被吞按键均成对记录掩码确保按下/抬起严格匹配。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusStickyTooltipController implements TerminusTooltipShowcaseController.StageCallback, TerminusTooltipFeedbackSink {
   public static final TerminusStickyTooltipController INSTANCE = new TerminusStickyTooltipController();

   private static final float FADE_IN_DURATION_SEC = 0.16F;
   private static final float FADE_OUT_DURATION_SEC = 0.36F;
   private static final float FAST_FADE_OUT_DURATION_SEC = 0.12F;
   // E 键奇点全吸闭幕演出总时长（0~0.74s 全吸 -> 0.74~1.30s 坍缩 -> 1.30~1.55s 停顿与细刃 -> 1.55~2.65s 落句 -> 2.65~2.95s 熄灭）
   public static final float SINGULARITY_DISMISS_DURATION_SEC = TerminusPoemDirector.DISMISS_TOTAL_SEC;
   // ── 三幕电影级分时序演出节拍（彻底告别仓促闪现！） ──
   // Act I  (0.00s → 0.86s)：奇点蓄压 → 黑洞宏伟沉重爆胀 + 3D推镜旋入 → 黄金呼吸定格（0 碎镜，100% 视线归黑洞！）
   // Act II (0.86s → 1.56s)：咔嚓炸裂微震 → 280+ 碎玻璃化作漫天混沌流星雨划破屏幕！
   // Act III(1.42s → 2.22s)：黑洞引力急刹回旋 → 领航星核舒展为锐利晶体并浮现铭文 → 逐一归位成阵！
   public static final float ACT1_BH_CHARGE_SEC = 0.20F;
   public static final float ACT1_BH_EXPAND_END_SEC = 0.72F;
   public static final float ACT2_SHARD_BURST_START_SEC = 0.86F;
   public static final float ACT3_SHARD_SETTLE_SPAN_SEC = 1.36F;
   private static final float LEAVE_GRACE_SEC = 0.22F;
   private static final float SOURCE_HALF_EXTENT = 18.0F;
   private static final float PANEL_KEEP_PAD = 18.0F;
   private static final float PANEL_CLICK_PAD = 12.0F;
   private static final float RING_HIT_HALF_WIDTH_GUI_PX = 16.0F;
   private static final float RING_KEEP_HALF_WIDTH_GUI_PX = 24.0F;
   private static final float DRAG_START_DIST_SQ = 42.25F; // 6.5 GUI px，防点击 SE 碎镜误判为拖拽
   private static final float RING_PULSE_DURATION_SEC = 0.72F;
   /** T1.6-E 蓝图扫描波平滑横扫总时长（支持中途无损反向收回）。 */
   public static final float BLUEPRINT_SCAN_DURATION_SEC = 0.56F;

   // 默认电影级黄金构图参数（与 RTX 4060 实机审片定稿一致）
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
   private record RingSample(float distGuiPx, float angleRad) {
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

   private PinPhase phase = PinPhase.IDLE;
   @Nullable private Screen ownerScreen;
   @Nullable private PinnedGeometry lockedGeometry;
   private ItemStack pinnedStack = ItemStack.EMPTY;
   private List<Component> pinnedTitle = List.of();

   // 独立平滑淡入淡出 + 三幕电影级导演时序（Act I 黑洞磅礴胀开定格 -> Act II 炸碎流星雨 -> Act III 引力归位）
   // 普通退场的剩余量。首次入场由 enterTimelineSec 淡入，退场冻结该时钟，移回时反向恢复剩余量。
   private float visibilityProgress;
   private float enterTimelineSec;
   private boolean act2BurstTriggered;
   @Nullable private Screen lastRenderedScreen;
   @Nullable private PinnedGeometry lastRenderedGeometry;
   private ItemStack lastRenderedStack = ItemStack.EMPTY;
   private List<Component> lastRenderedTitle = List.of();

   private float sourceAnchorX;
   private float sourceAnchorY;
   private boolean hasEnteredInteractive;
   private float leaveGraceTimer;

   private long lastNs;
   private float clockSec;
   private float chargeProgress;
   private float pinFlash;
   private float lockExpand;
   private boolean stickyEnabledLast = true;

   // 360° 外环交互视觉状态（局部磁吸高亮 + 点击双向对撞脉冲波）
   private boolean ringHoveredNow;
   private float ringHoverStrength;
   private float ringHoverAngleRad;
   private float ringPulseAge;
   private float ringPulseOriginAng;

   // 360° 球面轨道相机双重阻尼物理状态
   private float orbitYaw = DEFAULT_ORBIT_YAW;
   private float orbitPitch = DEFAULT_ORBIT_PITCH;
   private float targetOrbitYaw = DEFAULT_ORBIT_YAW;
   private float targetOrbitPitch = DEFAULT_ORBIT_PITCH;
   private float orbitYawVel;
   private float orbitPitchVel;
   private float smoothDragYawVel;
   private float smoothDragPitchVel;
   private float camDist = DEFAULT_CAM_DIST;
   private float targetCamDist = DEFAULT_CAM_DIST;
   private float rollRad = DEFAULT_ROLL_RAD;
   private float hoverParallaxYaw;
   private float hoverParallaxPitch;
   private float dynamicRollBank;
   private float orbitSpinEnergy;
   private boolean resettingCamera;

   // 克制高频阻尼微震屏与满环锁止奇点微坍缩回弹
   private float shakeTrauma;
   private float shakePhase;
   private float shakeOffsetX;
   private float shakeOffsetY;
   private float lockRecoil;

   // 纯享观星、拖拽自动隐板与角动量完整阻尼滑行状态
   private boolean pureGazeLocked;
   private boolean dragCoasting;
   private boolean postCoastFreezeLeave;
   private float postCoastMouseX;
   private float postCoastMouseY;
   private float panelOpacity = 1.0F;
   private float ringAlphaScale = 1.0F;
   private float postDragHoldSec;

   // 蓝图双态扫描状态（Shift 实时轮询 Screen.hasShiftDown()，彻底杜绝切窗卡键）
   private boolean lastShiftDown;
   private boolean blueprintToggled;
   private float blueprintScanLinear;
   private float blueprintMix;
   private float blueprintScanEdge;

   // 左键拖拽（双轨分流：空位/外环拖观星 vs 碎镜拖拽甩飞碰撞）与成对按键拦截掩码
   private boolean leftDown;
   private boolean draggingOrbit;
   private boolean draggingShardMode;
   private boolean pressedControlBadge;
   @Nullable private TerminusShardField.Shard pressedShard;
   private boolean pressedOnRing;
   private boolean pressedDuringCoast;
   private float pressRingAngleRad;
   private float pressOriginX;
   private float pressOriginY;
   private float lastDragX;
   private float lastDragY;
   private float lastClickClock = -10.0F;
   private int suppressedMouseButtonsMask;
   private boolean suppressedEscRelease;
   private boolean suppressedERelease;

   // E 键奇点全吸闭幕演出与「暂时禁用特殊 Tooltip」会话状态（跨界面保持，reset() 不清空 temporarilyDisabled）
   private boolean temporarilyDisabled;
   private boolean singularityDismissActive;
   private float dismissStartScale;
   private float singularityDismissSec;
   private boolean singularityAbsorbBurstDone;
   private long disabledBladeHoverNs;
   @Nullable private Screen disabledHoverScreen;

   private boolean hoveredThisFrame;
   private boolean renderedPinnedThisFrame;
   private boolean otherTooltipThisFrame;

   private TerminusStickyTooltipController() {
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

   private boolean isDisabledBladeHoveredRecently(@Nullable Screen screen) {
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

   /** 缓动视觉总透明度：淡入迅速拉起供黑洞骤胀演出，淡出走光滑 Hermite 曲线；E 键闭幕演出末段丝滑熄灭。 */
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

   /** Act I（0.00s → 0.72s）：奇点蓄压 → 磅礴爆胀至 1.07× → 引力沉降定格 1.00×；E 键闭幕先微胀吸能再坍缩成奇点。 */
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
         // 0.20s ~ 0.72s：史瓦西黑洞带着天体质量的沉重感宏伟爆胀至 1.06×（中段舒展清晰可见！）
         float u = (timelineSec - ACT1_BH_CHARGE_SEC) / (ACT1_BH_EXPAND_END_SEC - ACT1_BH_CHARGE_SEC);
         float ease = 1.0F - (float)Math.pow(1.0F - u, 2.25);
         float sCurve = u * u * (3.0F - 2.0F * u);
         float blended = Mth.lerp(0.38F, ease, sCurve);
         float overshoot = Mth.sin(u * (float)Math.PI) * 0.068F;
         // 末端与下一段的 1.032 倍起点相接，避免 0.72 秒处跳变。
         return Mth.clamp(0.15F + 0.85F * blended + overshoot + 0.032F * u * u * u, 0.04F, 1.065F);
      }
      if (timelineSec < ACT2_SHARD_BURST_START_SEC) {
         // 0.72s ~ 0.86s：从微过冲沉稳回沉至 1.00 并留出完整黄金呼吸停顿！
         float u = (timelineSec - ACT1_BH_EXPAND_END_SEC) / (ACT2_SHARD_BURST_START_SEC - ACT1_BH_EXPAND_END_SEC);
         float smooth = u * u * (3.0F - 2.0F * u);
         return Mth.lerp(smooth, 1.032F, 1.0F);
      }
      return 1.0F;
   }

   /** 控制器与调试预览共享的碎镜炸裂与归位线性时钟，跨度 1.36 秒。 */
   public static float evalShardDeployProgress(float timelineSec) {
      if (timelineSec <= ACT2_SHARD_BURST_START_SEC) {
         return 0.0F;
      }
      return Mth.clamp((timelineSec - ACT2_SHARD_BURST_START_SEC) / ACT3_SHARD_SETTLE_SPAN_SEC, 0.0F, 1.0F);
   }

   /** Act I 电影感 3D 推镜与天体旋入衰减权重（1.0 -> 0.0，配合黑洞爆胀呈现宏伟纵深动感）。 */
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
      // 若玩家在 E 键闭幕动画演到半途时直接关闭界面，确保立刻落盘「暂时禁用」意图（且 reset 绝不清零 temporarilyDisabled！）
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
   }

   private void clearFadeCache() {
      this.lastRenderedScreen = null;
      this.lastRenderedGeometry = null;
      this.lastRenderedStack = ItemStack.EMPTY;
      this.lastRenderedTitle = List.of();
   }

   private void resetCameraImmediate() {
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

      // 若已锁定，直接交由本帧随后的 ScreenEvent.Render.Post 统一推进时钟与动力学，避免同帧双次 stepClock() 吞掉 dt！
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

      // 无论是否启用粘滞锁定，均推进三幕电影级导演时序（Act I 黑洞磅礴胀开 -> Act II 炸碎流星雨 -> Act III 归位）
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

      this.advanceAmbientDynamics(dt, geom, mouseX, mouseY, false);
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
      if (!this.isPinned()) {
         return false;
      }
      if (screen == null || screen != this.ownerScreen) {
         this.reset();
         return false;
      }
      PinnedGeometry g = this.lockedGeometry;
      if (g == null) {
         this.unpin();
         return false;
      }
      if (this.draggingOrbit
         || this.draggingShardMode
         || this.pureGazeLocked
         || this.dragCoasting
         || this.postDragHoldSec > 0.0F
         || this.leftDown
         || TerminusShardField.INSTANCE.hasActivePhysicsInteraction()) {
         return true;
      }
      if (this.postCoastFreezeLeave) {
         float mdx = mouseX - this.postCoastMouseX;
         float mdy = mouseY - this.postCoastMouseY;
         if (mdx * mdx + mdy * mdy <= 14.0F * 14.0F) {
            return true;
         }
         this.postCoastFreezeLeave = false;
      }
      if (this.isInsideInteractiveBody(g, mouseX, mouseY, PANEL_KEEP_PAD, RING_KEEP_HALF_WIDTH_GUI_PX)
         || this.isInsideSourceZone(mouseX, mouseY)
         || this.isInTriangleCorridor(g, mouseX, mouseY)) {
         return true;
      }
      // 已明确移出保持区且指向相邻物品：立即解锁并放行新物品 Tooltip，彻底告别双提示重叠打架！
      this.unpin();
      return false;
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

      // E 键奇点全吸闭幕演出独占推进：0~0.74s 全吸 -> 0.74~1.30s 坍缩 -> 1.30~1.55s 停顿与细刃 -> 1.55~2.65s 落句 -> 2.65~2.95s 熄灭！
      if (this.singularityDismissActive) {
         if (this.lastRenderedGeometry == null || this.lastRenderedStack.isEmpty()) {
            this.finishSingularityDismissToDisabled();
            return false;
         }
         float dtDismiss = this.stepClock();
         TerminusCausalField.INSTANCE.tick(dtDismiss);
         TerminusCausalHistory.INSTANCE.tickPulse(dtDismiss);
         float prevSec = this.singularityDismissSec;
         this.singularityDismissSec += dtDismiss;
         TerminusPoemDirector.ClosingSnapshot closing = this.closingSnapshot();

         // 0.00 -> 1.30s：黑洞伴随吸收海量碎镜加速旋卷坍缩；1.30s 进入停顿后彻底归于沉静
         float spinPhase = Mth.clamp(this.singularityDismissSec / TerminusPoemDirector.DISMISS_COLLAPSE_END_SEC, 0.0F, 1.0F);
         if (this.singularityDismissSec < TerminusPoemDirector.DISMISS_COLLAPSE_END_SEC) {
            this.orbitYaw += dtDismiss * (1.2F + spinPhase * 4.8F);
            this.targetOrbitYaw = this.orbitYaw;
            this.orbitSpinEnergy = Mth.clamp(0.45F + spinPhase * 0.65F, 0.0F, 1.0F);
            this.camDist = Mth.clamp(
               this.camDist + dtDismiss * (this.singularityDismissSec > 0.66F ? 6.5F : 1.2F),
               MIN_CAM_DIST, MAX_CAM_DIST
            );
            this.targetCamDist = this.camDist;
         } else {
            this.orbitSpinEnergy *= (float)Math.exp(-dtDismiss * 8.0);
         }

         this.ringAlphaScale = closing.ringAlphaScale();
         this.panelOpacity = 1.0F;
         this.ringHoveredNow = false;
         this.ringHoverStrength = 0.0F;

         if (this.pinFlash > 0.001F) {
            this.pinFlash *= (float)Math.exp(-dtDismiss * 3.8);
         }
         if (this.ringPulseAge > 0.0F) {
            this.ringPulseAge += dtDismiss / RING_PULSE_DURATION_SEC;
            if (this.ringPulseAge >= 1.0F) {
               this.ringPulseAge = 0.0F;
            }
         }
         if (this.shakeTrauma > 0.001F && this.singularityDismissSec < TerminusPoemDirector.DISMISS_COLLAPSE_END_SEC) {
            this.shakeTrauma *= (float)Math.exp(-dtDismiss * 10.5);
            this.shakePhase += dtDismiss * 68.0F;
            float amp = this.shakeTrauma * this.shakeTrauma * 3.8F;
            this.shakeOffsetX = (Mth.sin(this.shakePhase) * 0.68F + Mth.cos(this.shakePhase * 1.73F + 1.1F) * 0.32F) * amp;
            this.shakeOffsetY = (Mth.cos(this.shakePhase * 1.17F + 0.4F) * 0.68F + Mth.sin(this.shakePhase * 2.11F) * 0.32F) * amp;
         } else {
            this.shakeTrauma = 0.0F;
            this.shakeOffsetX = 0.0F;
            this.shakeOffsetY = 0.0F;
         }

         // 0.68s 拍点：全部碎镜刚刚没入黑洞视界刹那，引爆收缩冲击环与 32 颗奇点星火！
         if (!this.singularityAbsorbBurstDone
            && prevSec < TerminusPoemDirector.DISMISS_ABSORB_BURST_SEC
            && this.singularityDismissSec >= TerminusPoemDirector.DISMISS_ABSORB_BURST_SEC) {
            this.singularityAbsorbBurstDone = true;
            this.pinFlash = 1.0F;
            this.lockRecoil = 1.0F;
            this.addShake(0.74F);
            TerminusShardField.INSTANCE.triggerSingularityAbsorbCompleteBurst();
         }

         if (this.singularityDismissSec >= SINGULARITY_DISMISS_DURATION_SEC) {
            this.finishSingularityDismissToDisabled();
            return false;
         }
         return true;
      }

      if (!stickyEnabled && this.phase != PinPhase.IDLE) {
         this.unpin();
      }

      if (this.phase == PinPhase.CHARGING) {
         if (wasHovered) {
            // 本帧已由 RenderTooltipEvent.Pre 绘制完毕，不重复绘制
            return false;
         }
         // 蓄力中途移走鼠标：立刻退出蓄力并无缝衔接至下方独立平滑淡出分支！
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

      if (this.phase == PinPhase.PINNED) {
         PinnedGeometry g = this.lockedGeometry;
         if (g == null || this.pinnedStack.isEmpty()) {
            this.unpin();
         } else {
            this.advanceEnterTimeline(dt);

            // 失焦兜底检查：若 Alt+Tab 或系统吞掉左键抬起事件，立即安全释放拖拽态
            if (this.leftDown) {
               Minecraft mc = Minecraft.getInstance();
               boolean stillPressed = mc != null
                  && mc.getWindow() != null
                  && GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
               if (!stillPressed) {
                  this.finishLeftReleaseFallback();
               } else if (this.pressedShard != null) {
                  this.stepShardDrag((float)mouseX, (float)mouseY);
               } else if (!this.pressedControlBadge) {
                  this.stepOrbitDrag((float)mouseX, (float)mouseY, dt);
               }
            }

            this.advanceAmbientDynamics(dt, g, mouseX, mouseY, true);

            // 仅当碎镜可见且未处于观星/拖拽碎镜时才更新碎镜与外环悬停高亮
            boolean panelInteractive = this.panelOpacity > 0.25F
               && !this.draggingOrbit
               && !this.draggingShardMode
               && !this.dragCoasting
               && !this.pureGazeLocked;
            if (panelInteractive) {
               TerminusTooltipShowcaseController.INSTANCE.tick(dt, mouseX, mouseY, true, this);
               boolean hitAnyShard = TerminusTooltipShowcaseController.INSTANCE.hitTest(mouseX, mouseY) != null
                  || TerminusShardField.INSTANCE.findInteractiveShardAt(mouseX - this.shakeOffsetX, mouseY - this.shakeOffsetY, 4.0F) != null;
               if (!hitAnyShard && !TerminusBlueprintInspector.INSTANCE.isHoveringSpatialStructure() && this.ringAlphaScale > 0.25F) {
                  RingSample rs = this.sampleOuterRing(g, mouseX - this.shakeOffsetX, mouseY - this.shakeOffsetY);
                  this.ringHoveredNow = rs.distGuiPx() <= RING_HIT_HALF_WIDTH_GUI_PX;
                  if (this.ringHoveredNow) {
                     this.ringHoverAngleRad = rs.angleRad();
                  }
               } else {
                  this.ringHoveredNow = false;
               }
            } else {
               TerminusTooltipShowcaseController.INSTANCE.tick(dt, -9999.0F, -9999.0F, false, this);
               this.ringHoveredNow = false;
            }

            boolean inInteractive = this.isInsideInteractiveBody(g, mouseX, mouseY, PANEL_KEEP_PAD, RING_KEEP_HALF_WIDTH_GUI_PX);
            boolean inSource = this.isInsideSourceZone(mouseX, mouseY);
            boolean inCorridor = this.isInTriangleCorridor(g, mouseX, mouseY);

            if (inInteractive) {
               this.hasEnteredInteractive = true;
               this.postCoastFreezeLeave = false;
               this.leaveGraceTimer = 0.0F;
               return true;
            }
            if (this.pureGazeLocked
               || this.draggingOrbit
               || this.draggingShardMode
               || this.dragCoasting
               || this.leftDown
               || this.postDragHoldSec > 0.0F
               || inSource
               || inCorridor
               || TerminusShardField.INSTANCE.hasActivePhysicsInteraction()
               || TerminusTooltipShowcaseController.INSTANCE.snapshot().isLawActive()) {
               if (inSource) {
                  this.postCoastFreezeLeave = false;
               }
               this.leaveGraceTimer = 0.0F;
               return true;
            }
            // 惯性滑行刚停稳、面板刚浮回时，若玩家还没主动移动光标去别处，暂不误触发自动解锁
            if (this.postCoastFreezeLeave) {
               float mdx = mouseX - this.postCoastMouseX;
               float mdy = mouseY - this.postCoastMouseY;
               if (mdx * mdx + mdy * mdy <= 14.0F * 14.0F) {
                  this.leaveGraceTimer = 0.0F;
                  return true;
               }
               this.postCoastFreezeLeave = false;
            }

            // 未进入面板/外环前，若鼠标往背离面板的方向移走 -> 0ms 瞬解，绝不粘手！
            boolean shouldUnpinNow = false;
            if (!this.hasEnteredInteractive) {
               float dx = mouseX - this.sourceAnchorX;
               float dy = mouseY - this.sourceAnchorY;
               float toPx = g.centerX() - this.sourceAnchorX;
               float toPy = g.centerY() - this.sourceAnchorY;
               float dLen = Mth.sqrt(dx * dx + dy * dy);
               float tLen = Math.max(1.0F, Mth.sqrt(toPx * toPx + toPy * toPy));
               float dot = dLen > 1.0F ? ((dx * toPx + dy * toPy) / (dLen * tLen)) : 0.0F;
               if (dLen > 14.0F && dot < 0.20F) {
                  shouldUnpinNow = true;
               }
            }
            if (!shouldUnpinNow) {
               this.leaveGraceTimer += dt * (wasOther ? 2.4F : 1.0F);
               if (this.leaveGraceTimer >= LEAVE_GRACE_SEC) {
                  shouldUnpinNow = true;
               }
            }
            if (!shouldUnpinNow) {
               return true;
            }
            // 解锁后落入下方独立平滑淡出流程
            this.unpin();
         }
      }

      // IDLE 态：若本帧正在悬停湮灭之刃（非粘滞模式），已由 RenderTooltipEvent.Pre 绘制完毕
      if (wasHovered) {
         return false;
      }

      // 独立平滑淡出态：鼠标移走或刚解锁，在 0.36s（划到相邻物品加速至 0.12s）内丝滑消散
      if (this.visibilityProgress > 0.002F
         && this.lastRenderedGeometry != null
         && !this.lastRenderedStack.isEmpty()
         && this.lastRenderedScreen == screen) {
         this.advanceAmbientDynamics(dt, this.lastRenderedGeometry, mouseX, mouseY, false);
         float fadeSec = wasOther ? FAST_FADE_OUT_DURATION_SEC : FADE_OUT_DURATION_SEC;
         this.visibilityProgress = Math.max(0.0F, this.visibilityProgress - dt / fadeSec);
         if (this.visibilityProgress > 0.002F) {
            return true;
         }
         this.visibilityProgress = 0.0F;
         this.chargeProgress = 0.0F;
         this.enterTimelineSec = 0.0F;
         this.act2BurstTriggered = false;
         this.lockExpand = 0.0F;
         this.pinFlash = 0.0F;
         this.ringHoverStrength = 0.0F;
         this.ringPulseAge = 0.0F;
         this.panelOpacity = 1.0F;
         this.ringAlphaScale = 1.0F;
         this.resetCameraImmediate();
         TerminusShardField.INSTANCE.resetDynamics();
         TerminusPoemDirector.INSTANCE.resetSession();
         TerminusCausalField.INSTANCE.resetSessionImmediate();
         TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
         TerminusCausalHistory.INSTANCE.clear();
         TerminusBlueprintInspector.INSTANCE.reset();
         this.clearFadeCache();
      } else if (this.lastRenderedGeometry != null) {
         this.visibilityProgress = 0.0F;
         this.chargeProgress = 0.0F;
         this.enterTimelineSec = 0.0F;
         this.act2BurstTriggered = false;
         TerminusShardField.INSTANCE.resetDynamics();
         TerminusPoemDirector.INSTANCE.resetSession();
         TerminusCausalField.INSTANCE.resetSessionImmediate();
         TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
         TerminusCausalHistory.INSTANCE.clear();
         TerminusBlueprintInspector.INSTANCE.reset();
         this.clearFadeCache();
      }
      return false;
   }

   public boolean onMouseButtonPressed(@Nullable Screen screen, double mouseX, double mouseY, int button, boolean stickyEnabled) {
      // E 键闭幕演播期间：防强制等待，点击鼠标左/右键即可瞬时跳过落句并完成暂时禁用（成对吞掉抬起防误点背包或 JEI）
      if (this.singularityDismissActive) {
         if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT || button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            if (this.singularityDismissSec >= 0.22F) {
               this.finishSingularityDismissToDisabled();
            }
            this.markMouseButtonSuppressed(button);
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
         if (this.isDisabledBladeHoveredRecently(screen)) {
            this.setTemporarilyDisabled(false);
            this.markMouseButtonSuppressed(button);
            return true;
         }
         if (this.isPinned() && screen == this.ownerScreen) {
            this.unpin();
            this.markMouseButtonSuppressed(button);
            return true;
         }
         if (this.phase == PinPhase.CHARGING && screen == this.ownerScreen && this.lockedGeometry != null && !this.pinnedStack.isEmpty()) {
            this.enterPinned(screen, this.pinnedStack, this.pinnedTitle, this.lockedGeometry);
            this.markMouseButtonSuppressed(button);
            return true;
         }
         return false;
      }

      if (!this.isPinned() || this.lockedGeometry == null) {
         return false;
      }
      if (screen != this.ownerScreen) {
         this.reset();
         return false;
      }

      PinnedGeometry g = this.lockedGeometry;
      boolean inGazeOrCoast = this.pureGazeLocked || this.dragCoasting;
      TerminusTooltipShowcaseController.HitEntry uiHit = inGazeOrCoast ? null : TerminusTooltipShowcaseController.INSTANCE.hitTest(mx, my);
      boolean isControlBadge = uiHit != null
         && (uiHit.kind() == TerminusTooltipShowcaseController.HitKind.BLUEPRINT_TOGGLE
            || uiHit.kind() == TerminusTooltipShowcaseController.HitKind.GAZE_TOGGLE);
      TerminusShardField.Shard hitShardObj = (!inGazeOrCoast && !isControlBadge)
         ? TerminusShardField.INSTANCE.findInteractiveShardAt(mx - this.shakeOffsetX, my - this.shakeOffsetY, 4.0F)
         : null;
      boolean hitAnyShard = isControlBadge || uiHit != null || hitShardObj != null;
      boolean inMainOrReadout = hitAnyShard || g.containsMain(mx - this.shakeOffsetX, my - this.shakeOffsetY, PANEL_CLICK_PAD);
      RingSample ringSample = this.sampleOuterRing(g, mx - this.shakeOffsetX, my - this.shakeOffsetY);
      boolean onOuterRing = !hitAnyShard && !TerminusBlueprintInspector.INSTANCE.isHoveringSpatialStructure()
         && this.ringAlphaScale > 0.25F && ringSample.distGuiPx() <= RING_HIT_HALF_WIDTH_GUI_PX;

      // 右键：纯享观星或惯性滑行下立即刹停唤回面板；常规态在面板/外环/碎镜内扫描波切蓝图；外部直接解锁并放行！
      if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
         if (inGazeOrCoast) {
            this.pureGazeLocked = false;
            this.dragCoasting = false;
            this.postDragHoldSec = 0.0F;
            this.postCoastFreezeLeave = false;
            this.orbitYawVel *= 0.30F;
            this.orbitPitchVel *= 0.30F;
            this.markMouseButtonSuppressed(button);
            return true;
         }
         if (inMainOrReadout || onOuterRing) {
            this.toggleBlueprintMode();
            this.markMouseButtonSuppressed(button);
            return true;
         }
         this.unpin();
         return false;
      }

      // 左键双轨手势分流：
      //   1) 按在碎镜上 -> 位移超 6.5px 进入碎片拖拽/甩飞碰撞模式（绝不切观星），原地松手保留 SA/SE 法则点击；
      //   2) 按在中央黑洞空位、碎片缝隙或 360° 外环 -> 位移超 6.5px 自然无缝进入 360° 纯享观星模式！
      //   3) 按在交互区外部 -> 0ms 瞬解并透传给背包/JEI！
      if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
         if (!inGazeOrCoast && !inMainOrReadout && !onOuterRing) {
            this.unpin();
            return false;
         }
         if (this.leftDown) {
            this.markMouseButtonSuppressed(button);
            return true;
         }
         this.leftDown = true;
         this.draggingOrbit = false;
         this.draggingShardMode = false;
         this.pressedControlBadge = isControlBadge;
         this.pressedShard = hitShardObj;
         this.pressedDuringCoast = this.dragCoasting && !this.pureGazeLocked;
         this.pressedOnRing = !inGazeOrCoast && onOuterRing;
         this.pressRingAngleRad = ringSample.angleRad();
         this.pressOriginX = mx;
         this.pressOriginY = my;
         this.lastDragX = mx;
         this.lastDragY = my;
         this.smoothDragYawVel = 0.0F;
         this.smoothDragPitchVel = 0.0F;
         this.postCoastFreezeLeave = false;
         this.markMouseButtonSuppressed(button);
         return true;
      }

      // 其他鼠标侧键（如返回/前进键）一律不乱吞
      return false;
   }

   public boolean onMouseButtonReleased(@Nullable Screen screen, double mouseX, double mouseY, int button) {
      boolean wasSuppressed = this.consumeSuppressedMouseButton(button);
      if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
         return wasSuppressed;
      }
      if (!this.leftDown) {
         return wasSuppressed;
      }
      this.leftDown = false;
      boolean wasPressedOnRing = this.pressedOnRing;
      boolean wasPressedDuringCoast = this.pressedDuringCoast;
      boolean wasDraggingShard = this.draggingShardMode;
      TerminusShardField.Shard releasedShard = this.pressedShard;
      float ringAng = this.pressRingAngleRad;
      this.pressedOnRing = false;
      this.pressedDuringCoast = false;
      this.pressedControlBadge = false;
      this.pressedShard = null;
      this.draggingShardMode = false;
      float mx = (float)mouseX;
      float my = (float)mouseY;

      if (wasDraggingShard) {
         // 结束碎镜拖拽：注入甩出末速度在自由太空滑行碰撞（若落入中央黑洞视界核心则即刻吞噬！）
         TerminusShardField.INSTANCE.endDragShard(this);
         return true;
      }

      if (this.draggingOrbit) {
         // 结束 360° 轨道拖拽：注入甩动角动量并进入速度感知惯性滑行态，完整看完阻尼刹停后再优雅浮回面板
         this.draggingOrbit = false;
         this.orbitYawVel = Mth.clamp(this.smoothDragYawVel, -7.2F, 7.2F);
         this.orbitPitchVel = Mth.clamp(this.smoothDragPitchVel, -5.0F, 5.0F);
         this.dragCoasting = true;
         this.postDragHoldSec = 0.28F;
         this.postCoastFreezeLeave = false;
         return true;
      }

      if (!this.isPinned() || this.lockedGeometry == null || screen != this.ownerScreen) {
         return wasSuppressed;
      }

      // 纯享观星态下双击复位默认黄金构图
      if (this.pureGazeLocked) {
         if (this.clockSec - this.lastClickClock < 0.34F) {
            this.triggerCameraReset();
         }
         this.lastClickClock = this.clockSec;
         return true;
      }

      // 惯性滑行中途轻点左键（非续拖）：双击复位镜头，单击干脆提前刹停并唤回面板
      if (wasPressedDuringCoast) {
         if (this.clockSec - this.lastClickClock < 0.34F) {
            this.triggerCameraReset();
         } else {
            this.dragCoasting = false;
            this.postDragHoldSec = 0.0F;
            this.orbitYawVel *= 0.28F;
            this.orbitPitchVel *= 0.28F;
         }
         this.lastClickClock = this.clockSec;
         return true;
      }

      // 360° 外环单击（非拖拽）：激起双向对撞脉冲波 + 黑洞角动量 + 轻巧触感微震；双击复位视角与碎镜！
      if (wasPressedOnRing) {
         if (this.clockSec - this.lastClickClock < 0.34F) {
            this.triggerCameraReset();
            TerminusCausalField.INSTANCE.beginSoftClearAll();
            TerminusCausalHistory.INSTANCE.clear();
            TerminusBlueprintInspector.INSTANCE.clearPinnedFocus();
            TerminusShardField.INSTANCE.triggerReassembleAll(this);
         } else {
            this.ringPulseAge = 0.001F;
            this.ringPulseOriginAng = ringAng;
            this.pinFlash = Math.max(this.pinFlash, 0.48F);
            this.addShake(0.45F);
            this.orbitYawVel = Mth.clamp(this.orbitYawVel + (Mth.cos(ringAng) >= 0.0F ? 1.05F : -1.05F), -3.8F, 3.8F);
         }
         this.lastClickClock = this.clockSec;
         return true;
      }

      // 面板内单击命中检测（微标与 SA/SE 芯片）
      TerminusTooltipShowcaseController.HitEntry hit = TerminusTooltipShowcaseController.INSTANCE.hitTest(mx, my);
      if (hit != null) {
         if (hit.kind() == TerminusTooltipShowcaseController.HitKind.BLUEPRINT_TOGGLE) {
            this.toggleBlueprintMode();
            return true;
         }
         if (hit.kind() == TerminusTooltipShowcaseController.HitKind.GAZE_TOGGLE) {
            this.pureGazeLocked = !this.pureGazeLocked;
            this.dragCoasting = false;
            this.postDragHoldSec = 0.0F;
            this.pinFlash = 0.55F;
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
               TerminusTooltipShowcaseController.INSTANCE.triggerLaw(hit.lawType(), hit.centerX(), hit.centerY(), dirX, dirYGl, this);
            } else {
               TerminusTooltipShowcaseController.INSTANCE.triggerLaw(hit.lawType(), hit.centerX(), hit.centerY(), this);
            }
            return true;
         }
      }

      // 单击普通碎镜/铭文碎镜：激发清脆晶体微光脉动
      if (releasedShard != null && releasedShard.active) {
         releasedShard.impactFlash = Math.max(releasedShard.impactFlash, 0.75F);
         releasedShard.tiltVelX += 2.2F;
         this.lastClickClock = this.clockSec;
         return true;
      }

      // T1.6-E 蓝图态单击断口/涡眼：轻锁或释放单线溯源焦点（双击仍无缝触发清场复位）
      boolean isDoubleClick = (this.clockSec - this.lastClickClock < 0.34F);
      if (!isDoubleClick && TerminusBlueprintInspector.INSTANCE.handleBlueprintClick(mx, my)) {
         this.pinFlash = Math.max(this.pinFlash, 0.24F);
         this.lastClickClock = this.clockSec;
         return true;
      }

      // 中央黑洞空位/空白处双击：平滑复位黑洞镜头 + 清除本次空间干涉 + 触发全部自由散落碎镜「引力重聚复原」！
      if (isDoubleClick) {
         this.triggerCameraReset();
         TerminusCausalField.INSTANCE.beginSoftClearAll();
         TerminusCausalHistory.INSTANCE.clear();
         TerminusBlueprintInspector.INSTANCE.clearPinnedFocus();
         TerminusShardField.INSTANCE.triggerReassembleAll(this);
      }
      this.lastClickClock = this.clockSec;
      return true;
   }

   public boolean onMouseDragged(@Nullable Screen screen, double mouseX, double mouseY, int button) {
      if (this.isMouseButtonSuppressed(button)) {
         return true;
      }
      return this.leftDown && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && this.isPinned() && screen == this.ownerScreen;
   }

   public boolean onMouseScrolled(@Nullable Screen screen, double mouseX, double mouseY, double delta, boolean stickyEnabled) {
      if (!stickyEnabled || !this.isPinned() || screen != this.ownerScreen || this.lockedGeometry == null) {
         return false;
      }
      float mx = (float)mouseX;
      float my = (float)mouseY;
      boolean overTarget = this.pureGazeLocked
         || this.draggingOrbit
         || this.dragCoasting
         || this.isInsideInteractiveBody(this.lockedGeometry, mx, my, 24.0F, RING_KEEP_HALF_WIDTH_GUI_PX);
      if (!overTarget) {
         return false;
      }
      this.resettingCamera = false;
      // 对数比例缩放：贴近视界微调细腻可控，拉远全景同样顺手
      float zoomFactor = (float)Math.pow(0.89, delta);
      this.targetCamDist = Mth.clamp(this.targetCamDist * zoomFactor, MIN_CAM_DIST, MAX_CAM_DIST);
      return true;
   }

   public boolean onKeyPressed(int keyCode) {
      return this.onKeyPressed(null, keyCode);
   }

   public boolean onKeyPressed(@Nullable Screen screen, int keyCode) {
      // 创造模式搜索栏 / JEI 输入框打字期间绝不抢占键盘按键
      if (screen != null && screen.getFocused() instanceof EditBox edit && edit.canConsumeInput()) {
         return false;
      }

      // E 键奇点全吸闭幕演出进行中：按 ESC 或再次按 E（超过 0.18s 防连按误触）可直接跳过落句并立即完成暂时禁用，绝不误关背包
      if (this.singularityDismissActive) {
         if (keyCode == GLFW.GLFW_KEY_E) {
            if (this.singularityDismissSec >= 0.18F) {
               this.finishSingularityDismissToDisabled();
            }
            this.suppressedERelease = true;
            return true;
         }
         if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            this.finishSingularityDismissToDisabled();
            this.suppressedEscRelease = true;
            return true;
         }
         return false;
      }

      // 暂时禁用态下：悬停湮灭之刃时按 Alt + E 可随时主动唤醒特殊黑洞 Tooltip（普通 E 绝不拦截，完全不影响开关背包！）
      if (this.temporarilyDisabled) {
         if (keyCode == GLFW.GLFW_KEY_E && Screen.hasAltDown() && this.isDisabledBladeHoveredRecently(screen)) {
            this.setTemporarilyDisabled(false);
            this.suppressedERelease = true;
            return true;
         }
         return false;
      }

      if (this.isPinned()) {
         // 锁定状态下按 E 键：启动「万象归墟 · 奇点全吸坍缩」闭幕演出，结束后暂时禁用特殊 Tooltip！
         if (keyCode == GLFW.GLFW_KEY_E) {
            this.beginSingularityDismiss();
            this.suppressedERelease = true;
            return true;
         }
         if (keyCode == GLFW.GLFW_KEY_H || keyCode == GLFW.GLFW_KEY_SPACE) {
            if (this.dragCoasting && !this.pureGazeLocked) {
               this.pureGazeLocked = true;
               this.dragCoasting = false;
               this.postDragHoldSec = 0.0F;
            } else {
               this.pureGazeLocked = !this.pureGazeLocked;
               this.dragCoasting = false;
               this.postDragHoldSec = 0.0F;
            }
            this.pinFlash = 0.55F;
            return true;
         }
         if (keyCode == GLFW.GLFW_KEY_R) {
            this.triggerCameraReset();
            TerminusCausalField.INSTANCE.beginSoftClearAll();
            TerminusCausalHistory.INSTANCE.clear();
            TerminusBlueprintInspector.INSTANCE.clearPinnedFocus();
            TerminusShardField.INSTANCE.triggerReassembleAll(this);
            return true;
         }
         if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (this.pureGazeLocked || this.dragCoasting) {
               this.pureGazeLocked = false;
               this.dragCoasting = false;
               this.postDragHoldSec = 0.0F;
               this.postCoastFreezeLeave = false;
               this.orbitYawVel *= 0.25F;
               this.orbitPitchVel *= 0.25F;
            } else {
               this.unpin();
            }
            this.suppressedEscRelease = true;
            return true;
         }
      } else if (keyCode == GLFW.GLFW_KEY_ESCAPE && this.phase != PinPhase.IDLE) {
         this.unpin();
      }
      return false;
   }

   public boolean onKeyReleased(int keyCode) {
      if (keyCode == GLFW.GLFW_KEY_ESCAPE && this.suppressedEscRelease) {
         this.suppressedEscRelease = false;
         return true;
      }
      if (keyCode == GLFW.GLFW_KEY_E && this.suppressedERelease) {
         this.suppressedERelease = false;
         return true;
      }
      return false;
   }

   /** 锁定态按下 E 键：启动黑洞吸收全部元素 → 缩小成奇点原点 → 消失并暂时禁用特殊 Tooltip 的闭幕演出。 */
   private void beginSingularityDismiss() {
      if (this.lockedGeometry != null && !this.pinnedStack.isEmpty()) {
         this.lastRenderedGeometry = this.lockedGeometry;
         this.lastRenderedStack = this.pinnedStack.copy();
         this.lastRenderedTitle = this.pinnedTitle;
         if (this.ownerScreen != null) {
            this.lastRenderedScreen = this.ownerScreen;
         }
      }
      if (this.draggingShardMode) {
         TerminusShardField.INSTANCE.endDragShard(this);
      }
      this.phase = PinPhase.IDLE;
      this.ownerScreen = null;
      this.lockedGeometry = null;
      this.pinnedStack = ItemStack.EMPTY;
      this.pinnedTitle = List.of();
      this.leftDown = false;
      this.draggingOrbit = false;
      this.draggingShardMode = false;
      this.pressedControlBadge = false;
      this.pressedShard = null;
      this.pressedOnRing = false;
      this.pressedDuringCoast = false;
      this.pureGazeLocked = false;
      this.dragCoasting = false;
      this.postDragHoldSec = 0.0F;
      this.postCoastFreezeLeave = false;
      this.dismissStartScale = this.blackHoleBirthScale();
      TerminusPoemDirector.INSTANCE.snapshotClosingEchoState();
      this.visibilityProgress = 1.0F;
      this.singularityDismissActive = true;
      this.singularityDismissSec = 0.0F;
      this.singularityAbsorbBurstDone = false;
      this.pinFlash = 1.0F;
      this.addShake(0.75F);
      this.ringPulseAge = 0.001F;
      this.ringPulseOriginAng = (float)Math.PI;
      TerminusTooltipShowcaseController.INSTANCE.stopLaw();
      TerminusCausalField.INSTANCE.beginSoftClearAll();
      TerminusCausalHistory.INSTANCE.clear();
      TerminusBlueprintInspector.INSTANCE.clearPinnedFocus();
      TerminusShardField.INSTANCE.beginSingularityAbsorbAll();
   }

   /** 闭幕演出结束：黑洞奇点彻底消失，正式置位「暂时禁用特殊 Tooltip」。 */
   private void finishSingularityDismissToDisabled() {
      this.singularityDismissActive = false;
      this.singularityDismissSec = 0.0F;
      this.singularityAbsorbBurstDone = false;
      this.temporarilyDisabled = true;
      this.chargeProgress = 0.0F;
      this.visibilityProgress = 0.0F;
      this.enterTimelineSec = 0.0F;
      this.act2BurstTriggered = false;
      this.lockExpand = 0.0F;
      this.pinFlash = 0.0F;
      this.ringHoverStrength = 0.0F;
      this.ringPulseAge = 0.0F;
      this.panelOpacity = 1.0F;
      this.ringAlphaScale = 1.0F;
      this.shakeTrauma = 0.0F;
      this.shakeOffsetX = 0.0F;
      this.shakeOffsetY = 0.0F;
      this.resetCameraImmediate();
      TerminusTooltipShowcaseController.INSTANCE.reset();
      TerminusShardField.INSTANCE.resetDynamics();
      TerminusPoemDirector.INSTANCE.resetSession();
      TerminusCausalField.INSTANCE.resetSessionImmediate();
      TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
      TerminusCausalHistory.INSTANCE.clear();
      TerminusBlueprintInspector.INSTANCE.reset();
      this.clearFadeCache();
   }

   public FrameInteraction snapshotInteraction() {
      TerminusTooltipShowcaseController.ShowcaseState showcase = TerminusTooltipShowcaseController.INSTANCE.snapshot();
      float effYaw = this.effectiveOrbitYaw();
      float effPitch = this.effectiveOrbitPitch();
      boolean pinnedNow = this.isPinned();
      boolean shiftNow = this.visibilityProgress > 0.002F && Screen.hasShiftDown();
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
         this.blueprintToggled || shiftNow,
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
      this.pinFlash = Math.max(this.pinFlash, Mth.clamp(strength * 0.72F, 0.0F, 1.0F));
      this.addShake(Mth.clamp(strength * 0.78F, 0.42F, 0.96F));
      PinnedGeometry g = this.lockedGeometry != null ? this.lockedGeometry : this.lastRenderedGeometry;
      if (g != null) {
         RingSample rs = this.sampleOuterRing(g, guiX, guiY);
         this.ringPulseAge = 0.001F;
         this.ringPulseOriginAng = rs.angleRad();
      }
   }

   @Override
   public void addSealImpulse(float velImpulse) {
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

   // ===================== TerminusTooltipFeedbackSink：物理碰撞、外环穿越与黑洞吞噬法则直爆 =====================

   @Override
   public void onShardCollided(
      TerminusShardField.Shard a,
      TerminusShardField.Shard b,
      float contactGuiX,
      float contactGuiY,
      float impulse
   ) {
      // 极克制微触感震屏反馈（高冲量碰撞才有微妙震动，绝不晃眼）
      if (impulse > 0.22F) {
         this.addShake(Mth.clamp(impulse * 0.24F, 0.08F, 0.28F));
      }
   }

   @Override
   public void onShardCrossedRing(TerminusShardField.Shard shard, float ringAngleRad, float speedGuiPerSec) {
      this.pinFlash = Math.max(this.pinFlash, 0.28F);
      if (this.ringPulseAge <= 0.001F) {
         this.ringPulseAge = 0.001F;
         this.ringPulseOriginAng = ringAngleRad;
      }
   }

   @Override
   public void onShardTidalEnter(TerminusShardField.Shard shard) {
      if (shard != null && shard.isFinalVerse()) {
         this.pinFlash = Math.max(this.pinFlash, 0.12F);
         return;
      }
      this.pinFlash = Math.max(this.pinFlash, 0.36F);
      this.addShake(0.24F);
   }

   @Override
   public void onShardSwallowed(TerminusShardField.Shard shard, boolean triggerLaw) {
      // 终章诗句「执此刃者」静默入渊：收掉爆闪、震屏、外环猛脉冲与法则直爆，令黑洞短暂屏息
      if (shard != null && shard.isFinalVerse()) {
         this.orbitYawVel *= 0.45F;
         this.orbitPitchVel *= 0.45F;
         return;
      }

      // 碎镜坠入中央黑洞视界：爆出光子环冲击波、奇点微坍缩与黑洞角动量跃升！
      this.pinFlash = 1.0F;
      this.lockRecoil = 0.88F;
      this.addShake(triggerLaw ? 0.86F : 0.64F);
      this.ringPulseAge = 0.001F;
      this.ringPulseOriginAng = shard.polarAngle;
      this.orbitYawVel = Mth.clamp(this.orbitYawVel + (Mth.cos(shard.swallowStartAng) >= 0.0F ? 1.8F : -1.8F), -4.5F, 4.5F);

      // 核心玩法闭环：吞掉 SA 或 SE 技能碎镜时，在唯一生效点同步写入持久空间干涉场（T1.6-D）并触发法则演出！
      if (triggerLaw && shard.lawType != TerminusTooltipShowcaseController.LawType.NONE) {
         TerminusShardField field = TerminusShardField.INSTANCE;
         float bhCx = field.centerX();
         float bhCy = field.centerY();
         float clusterR = Math.max(field.clusterRadius(), 64.0F);
         // 还原碎镜被吸入事件视界刹那的真实入点规范坐标（GL Y-up）
         float entryNormX = Mth.cos(shard.swallowStartAng) * (shard.swallowStartR / clusterR);
         float entryNormY = -Mth.sin(shard.swallowStartAng) * (shard.swallowStartR / clusterR);
         float dirNormX = shard.swallowDirX;
         float dirNormY = -shard.swallowDirY;

         // T1.6-F 隐藏「六律共鸣」会话追踪（投入全部 6 枚不同 SE 自动点亮和谐法典态）
         boolean newlyHarmonic = TerminusResonanceField.INSTANCE.recordSwallowedSe(shard.lawType);

         if (shard.lawType == TerminusTooltipShowcaseController.LawType.SPATIAL_FRACTURE) {
            TerminusResonanceField.FractureCommitResult res = TerminusResonanceField.INSTANCE.commitSpatialFracture(
               TerminusCausalField.INSTANCE, entryNormX, entryNormY, dirNormX, dirNormY
            );
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               TerminusTooltipShowcaseController.LawType.SPATIAL_FRACTURE,
               bhCx, bhCy, dirNormX, dirNormY, this
            );
            if (res.usedExistingCuts()) {
               // 「断空 → 空间破碎」拓扑联动：沿既有真断口崩分板块并迸发切面星尘
               field.physics().spawnCausalResonanceBurst(bhCx, bhCy, 0.52F, clusterR * 0.72F, 24);
            }
         } else if (shard.lawType == TerminusTooltipShowcaseController.LawType.DANKONG) {
            TerminusCausalField.DankongCommitResult res = TerminusCausalField.INSTANCE.commitDankong(
               entryNormX, entryNormY, dirNormX, dirNormY
            );
            TerminusTooltipShowcaseController.INSTANCE.triggerLawWithBend(
               TerminusTooltipShowcaseController.LawType.DANKONG,
               bhCx, bhCy, res.dirNormX(), res.dirNormY(), res.bendAngleRad(), this
            );
            if (res.deflectedByVortex()) {
               // 「裂界 → 断空」引力弯折联动：在涡眼剪切干涉节点迸发切伦科夫品红×冰青共振波！
               float hitGuiX = bhCx + res.impactNormX() * clusterR;
               float hitGuiY = bhCy - res.impactNormY() * clusterR;
               field.physics().spawnCausalResonanceBurst(hitGuiX, hitGuiY, 0.56F, clusterR * 0.62F, 22);
            }
         } else if (shard.lawType == TerminusTooltipShowcaseController.LawType.WORLD_RIFT) {
            TerminusCausalField.WorldRiftCommitResult res = TerminusCausalField.INSTANCE.commitWorldRift(
               entryNormX, entryNormY, dirNormX, dirNormY
            );
            float vGuiX = bhCx + res.vortexNormX() * clusterR;
            float vGuiY = bhCy - res.vortexNormY() * clusterR;
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               TerminusTooltipShowcaseController.LawType.WORLD_RIFT,
               vGuiX, vGuiY, res.guideDirX(), res.guideDirY(), this
            );
            if (res.anchoredToCut()) {
               // 「断空 → 裂界」沿旧痕坍缩吸附：在旧断口涡心爆发靛紫引力吸附环与星屑
               field.physics().spawnCausalResonanceBurst(vGuiX, vGuiY, 0.44F, clusterR * 0.56F, 18);
            }
         } else if (shard.lawType == TerminusTooltipShowcaseController.LawType.CAUSALITY_COLLAPSE) {
            TerminusResonanceField.TimeWindowCommitResult res = TerminusResonanceField.INSTANCE.commitCausalityCollapse(
               TerminusCausalField.INSTANCE, field, TerminusCausalHistory.INSTANCE,
               entryNormX, entryNormY, dirNormX, dirNormY
            );
            float wGuiX = bhCx + res.normX() * clusterR;
            float wGuiY = bhCy - res.normY() * clusterR;
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               TerminusTooltipShowcaseController.LawType.CAUSALITY_COLLAPSE,
               wGuiX, wGuiY, dirNormX, dirNormY, this
            );
            field.physics().spawnCausalResonanceBurst(wGuiX, wGuiY, TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, clusterR * 0.56F, 20);
         } else if (shard.lawType == TerminusTooltipShowcaseController.LawType.TERMINUS_ECHO) {
            TerminusCausalField.UndoResult undoRes = TerminusCausalField.INSTANCE.undoLastIntervention();
            float echoNormX = undoRes.undone() ? undoRes.anchorNormX() : 0.0F;
            float echoNormY = undoRes.undone() ? undoRes.anchorNormY() : 0.0F;
            TerminusCausalHistory.INSTANCE.beginRewind(field, shard.slotIndex, field.lastTimeSec(), echoNormX, echoNormY);
            boolean chained = TerminusResonanceField.INSTANCE.triggerEchoCausalChainIfResonant(
               TerminusCausalField.INSTANCE, echoNormX, echoNormY
            );
            if (undoRes.undone()) {
               float undoGuiX = bhCx + echoNormX * clusterR;
               float undoGuiY = bhCy - echoNormY * clusterR;
               field.physics().spawnCausalResonanceBurst(undoGuiX, undoGuiY, TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, clusterR * 0.58F, 20);
            } else if (chained) {
               field.physics().spawnCausalResonanceBurst(bhCx, bhCy, TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, clusterR * 0.62F, 18);
            }
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               TerminusTooltipShowcaseController.LawType.TERMINUS_ECHO,
               bhCx, bhCy, dirNormX, dirNormY, this
            );
         } else if (shard.lawType == TerminusTooltipShowcaseController.LawType.PHANTOM_JUDGEMENT) {
            TerminusResonanceField.PhantomCommitResult res = TerminusResonanceField.INSTANCE.commitPhantomJudgement(
               TerminusCausalField.INSTANCE, field, entryNormX, entryNormY
            );
            float oGuiX = bhCx + res.originNormX() * clusterR;
            float oGuiY = bhCy - res.originNormY() * clusterR;
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               TerminusTooltipShowcaseController.LawType.PHANTOM_JUDGEMENT,
               oGuiX, oGuiY, dirNormX, dirNormY, this
            );
            if (res.emergedFromWindow()) {
               // 「因果坍缩 × 幻影审判」门扉破出：Ψ-0k 时窗裂隙口爆出冰青×星金双色脉冲
               field.physics().spawnCausalResonanceBurst(oGuiX, oGuiY, 0.56F, clusterR * 0.64F, 26);
            }
         } else if (shard.lawType == TerminusTooltipShowcaseController.LawType.VOID_DOMINION) {
            TerminusResonanceField.VoidZoneCommitResult res = TerminusResonanceField.INSTANCE.commitVoidDominion(
               TerminusCausalField.INSTANCE, entryNormX, entryNormY, dirNormX, dirNormY
            );
            float zGuiX = bhCx + res.normX() * clusterR;
            float zGuiY = bhCy - res.normY() * clusterR;
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               TerminusTooltipShowcaseController.LawType.VOID_DOMINION,
               zGuiX, zGuiY, dirNormX, dirNormY, this
            );
            field.physics().spawnCausalResonanceBurst(zGuiX, zGuiY, 0.08F, clusterR * 0.68F, 18);
         } else {
            TerminusTooltipShowcaseController.INSTANCE.triggerLaw(
               shard.lawType,
               bhCx,
               bhCy,
               dirNormX,
               dirNormY,
               this
            );
         }

         if (newlyHarmonic || TerminusResonanceField.INSTANCE.consumePendingHarmonicBurst()) {
            // 隐藏互动「六律共鸣」激活刹那：外环金白波澜与视界谐振爆发
            this.pinFlash = 1.0F;
            this.ringPulseAge = 0.001F;
            this.ringPulseOriginAng = shard.polarAngle;
            field.physics().spawnCausalResonanceBurst(bhCx, bhCy, TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, clusterR * 0.92F, 30);
         }
      }
   }

   @Override
   public void onShardEjected(TerminusShardField.Shard shard) {
      if (shard != null && shard.isFinalVerse()) {
         this.pinFlash = Math.max(this.pinFlash, 0.18F);
         return;
      }
      this.pinFlash = Math.max(this.pinFlash, 0.65F);
      this.addShake(0.42F);
   }

   @Override
   public void onClusterReassemble() {
      this.pinFlash = Math.max(this.pinFlash, 0.56F);
      this.addShake(0.32F);
   }

   private void advanceAmbientDynamics(float dt, @Nullable PinnedGeometry geom, int mouseX, int mouseY, boolean pinnedNow) {
      this.updateHoverParallax(dt, geom, mouseX, mouseY);
      this.updateCameraPhysics(dt);
      this.updateBlueprintState(dt);
      TerminusCausalField.INSTANCE.tick(dt);
      TerminusResonanceField.INSTANCE.tick(dt);
      TerminusCausalHistory.INSTANCE.tickPulse(dt);

      if (this.pinFlash > 0.001F) {
         this.pinFlash *= (float)Math.exp(-dt * 4.2);
         if (this.pinFlash < 0.002F) {
            this.pinFlash = 0.0F;
         }
      }

      float targetLockExpand = pinnedNow ? 1.0F : 0.0F;
      float lockRate = pinnedNow ? 7.2F : 10.5F;
      this.lockExpand += (targetLockExpand - this.lockExpand) * (1.0F - (float)Math.exp(-dt * lockRate));
      if (Math.abs(targetLockExpand - this.lockExpand) < 0.002F) {
         this.lockExpand = targetLockExpand;
      }

      if (this.lockRecoil > 0.001F) {
         this.lockRecoil *= (float)Math.exp(-dt * 9.5);
         if (this.lockRecoil < 0.002F) {
            this.lockRecoil = 0.0F;
         }
      }

      // 克制高频阻尼微震屏（快速干脆收敛，静止时严格归 0 保证字体像素级锐利）
      if (this.shakeTrauma > 0.001F) {
         this.shakeTrauma *= (float)Math.exp(-dt * 14.5);
         if (this.shakeTrauma < 0.004F) {
            this.shakeTrauma = 0.0F;
            this.shakeOffsetX = 0.0F;
            this.shakeOffsetY = 0.0F;
         } else {
            this.shakePhase += dt * 68.0F;
            float amp = this.shakeTrauma * this.shakeTrauma * 3.8F;
            float sx = (Mth.sin(this.shakePhase) * 0.68F + Mth.cos(this.shakePhase * 1.73F + 1.1F) * 0.32F) * amp;
            float sy = (Mth.cos(this.shakePhase * 1.17F + 0.4F) * 0.68F + Mth.sin(this.shakePhase * 2.11F) * 0.32F) * amp;
            this.shakeOffsetX = Math.abs(sx) < 0.02F ? 0.0F : sx;
            this.shakeOffsetY = Math.abs(sy) < 0.02F ? 0.0F : sy;
         }
      } else {
         this.shakeOffsetX = 0.0F;
         this.shakeOffsetY = 0.0F;
      }

      float targetRingHover = (pinnedNow && this.ringHoveredNow && !this.draggingOrbit && !this.dragCoasting && !this.pureGazeLocked) ? 1.0F : 0.0F;
      this.ringHoverStrength += (targetRingHover - this.ringHoverStrength) * (1.0F - (float)Math.exp(-dt * 12.0));
      if (Math.abs(targetRingHover - this.ringHoverStrength) < 0.003F) {
         this.ringHoverStrength = targetRingHover;
      }

      if (this.ringPulseAge > 0.0F) {
         this.ringPulseAge += dt / RING_PULSE_DURATION_SEC;
         if (this.ringPulseAge >= 1.0F) {
            this.ringPulseAge = 0.0F;
         }
      }

      // 角动量感知惯性滑行：松手后只要黑洞仍在明显惯性旋转或弹性追随，持续维持纯享观星直到优雅刹停！
      float angSpeed = Mth.sqrt(this.orbitYawVel * this.orbitYawVel + this.orbitPitchVel * this.orbitPitchVel);
      float lagYaw = Math.abs(this.targetOrbitYaw - this.orbitYaw);
      float lagPitch = Math.abs(this.targetOrbitPitch - this.orbitPitch);
      float followLag = Mth.sqrt(lagYaw * lagYaw + lagPitch * lagPitch);

      if (this.dragCoasting) {
         if (this.draggingOrbit) {
            this.postDragHoldSec = 0.28F;
         } else if (angSpeed > 0.055F || followLag > 0.015F) {
            this.postDragHoldSec = 0.26F;
         } else {
            this.postDragHoldSec = Math.max(0.0F, this.postDragHoldSec - dt);
            if (this.postDragHoldSec <= 0.0F) {
               this.dragCoasting = false;
               if (geom != null && !this.isInsideInteractiveBody(geom, mouseX, mouseY, PANEL_KEEP_PAD, RING_KEEP_HALF_WIDTH_GUI_PX)) {
                  this.postCoastFreezeLeave = true;
                  this.postCoastMouseX = mouseX;
                  this.postCoastMouseY = mouseY;
               }
            }
         }
      } else if (this.postDragHoldSec > 0.0F && !this.draggingOrbit) {
         this.postDragHoldSec = Math.max(0.0F, this.postDragHoldSec - dt);
      }

      // 观星/拖拽/惯性滑行隐板时序：外环衰减快于面板率先化光消散（彻底消除滞后感），唤回时外环略先聚拢引出面板
      boolean hidePanel = pinnedNow && (this.pureGazeLocked || this.draggingOrbit || this.dragCoasting || this.postDragHoldSec > 0.0F);
      float targetPanelAlpha = hidePanel ? 0.0F : 1.0F;
      float targetRingScale = hidePanel ? 0.0F : 1.0F;
      float panelFadeSpeed = hidePanel ? 10.5F : 6.4F;
      float ringFadeSpeed = hidePanel ? 21.0F : 7.8F;
      float kPanel = 1.0F - (float)Math.exp(-dt * panelFadeSpeed);
      float kRing = 1.0F - (float)Math.exp(-dt * ringFadeSpeed);
      this.panelOpacity = Mth.lerp(kPanel, this.panelOpacity, targetPanelAlpha);
      if (Math.abs(this.panelOpacity - targetPanelAlpha) < 0.004F) {
         this.panelOpacity = targetPanelAlpha;
      }
      this.ringAlphaScale = Mth.lerp(kRing, this.ringAlphaScale, targetRingScale);
      if (Math.abs(this.ringAlphaScale - targetRingScale) < 0.004F) {
         this.ringAlphaScale = targetRingScale;
      }
   }

   private void finishLeftReleaseFallback() {
      this.leftDown = false;
      this.pressedOnRing = false;
      this.pressedDuringCoast = false;
      this.pressedControlBadge = false;
      this.pressedShard = null;
      if (this.draggingShardMode) {
         this.draggingShardMode = false;
         TerminusShardField.INSTANCE.endDragShard(this);
      }
      if (this.draggingOrbit) {
         this.draggingOrbit = false;
         this.orbitYawVel = Mth.clamp(this.smoothDragYawVel, -7.2F, 7.2F);
         this.orbitPitchVel = Mth.clamp(this.smoothDragPitchVel, -5.0F, 5.0F);
         this.dragCoasting = true;
         this.postDragHoldSec = 0.28F;
      }
      this.consumeSuppressedMouseButton(GLFW.GLFW_MOUSE_BUTTON_LEFT);
   }

   /** 步进碎镜拖拽手势：按住位移超 6.5px 即抓起碎镜进入自由太空拖拽/碰撞模式，绝不切观星！ */
   private void stepShardDrag(float mx, float my) {
      TerminusShardField.Shard s = this.pressedShard;
      if (s == null || !s.active || s.swallowPhase == TerminusShardField.SwallowPhase.SWALLOWED
         || s.swallowPhase == TerminusShardField.SwallowPhase.EJECTING) {
         // 已被黑洞奇点夺走吞噬 -> 安全释放拖拽手势
         this.pressedShard = null;
         this.draggingShardMode = false;
         return;
      }
      if (!this.draggingShardMode) {
         float dxOrigin = mx - this.pressOriginX;
         float dyOrigin = my - this.pressOriginY;
         if (dxOrigin * dxOrigin + dyOrigin * dyOrigin >= DRAG_START_DIST_SQ) {
            this.draggingShardMode = true;
            TerminusShardField.INSTANCE.beginDragShard(s, mx, my, this);
         }
         return;
      }
      TerminusShardField.INSTANCE.updateDragShardCursor(mx, my);
   }

   private void stepOrbitDrag(float mx, float my, float dt) {
      float dxOrigin = mx - this.pressOriginX;
      float dyOrigin = my - this.pressOriginY;
      if (!this.draggingOrbit && (dxOrigin * dxOrigin + dyOrigin * dyOrigin >= DRAG_START_DIST_SQ)) {
         this.draggingOrbit = true;
         this.resettingCamera = false;
         this.orbitYawVel = 0.0F;
         this.orbitPitchVel = 0.0F;
         this.targetOrbitYaw = this.orbitYaw;
         this.targetOrbitPitch = this.orbitPitch;
      }
      float dx = mx - this.lastDragX;
      float dy = my - this.lastDragY;
      this.lastDragX = mx;
      this.lastDragY = my;
      if (!this.draggingOrbit) {
         return;
      }
      float safeDt = Math.max(dt, 0.004F);
      float yawDelta = -dx * 0.0125F;
      float pitchDelta = dy * 0.0105F;
      this.targetOrbitYaw += yawDelta;
      this.targetOrbitPitch = Mth.clamp(this.targetOrbitPitch + pitchDelta, -1.32F, 1.32F);

      float instYawVel = Mth.clamp(yawDelta / safeDt, -8.5F, 8.5F);
      float instPitchVel = Mth.clamp(pitchDelta / safeDt, -6.0F, 6.0F);
      float ema = 1.0F - (float)Math.exp(-safeDt * 14.0);
      this.smoothDragYawVel = Mth.lerp(ema, this.smoothDragYawVel, instYawVel);
      this.smoothDragPitchVel = Mth.lerp(ema, this.smoothDragPitchVel, instPitchVel);
   }

   private void updateHoverParallax(float dt, @Nullable PinnedGeometry geom, int mouseX, int mouseY) {
      if (geom == null || this.draggingOrbit || this.dragCoasting || this.pureGazeLocked) {
         float decay = 1.0F - (float)Math.exp(-dt * 6.0);
         this.hoverParallaxYaw = Mth.lerp(decay, this.hoverParallaxYaw, 0.0F);
         this.hoverParallaxPitch = Mth.lerp(decay, this.hoverParallaxPitch, 0.0F);
         return;
      }
      float nx = Mth.clamp((mouseX - geom.centerX()) / Math.max(geom.mainW() * 0.75F, 120.0F), -1.0F, 1.0F);
      float ny = Mth.clamp((mouseY - geom.centerY()) / Math.max(geom.mainH() * 0.75F, 110.0F), -1.0F, 1.0F);
      float targetYaw = nx * 0.095F;
      float targetPitch = -ny * 0.065F;
      float blend = 1.0F - (float)Math.exp(-dt * 5.5);
      this.hoverParallaxYaw = Mth.lerp(blend, this.hoverParallaxYaw, targetYaw);
      this.hoverParallaxPitch = Mth.lerp(blend, this.hoverParallaxPitch, targetPitch);
   }

   private void updateCameraPhysics(float dt) {
      if (this.resettingCamera) {
         float k = 1.0F - (float)Math.exp(-dt * 7.5);
         float diffYaw = Mth.wrapDegrees((DEFAULT_ORBIT_YAW - this.orbitYaw) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
         this.orbitYaw += diffYaw * k;
         this.orbitPitch = Mth.lerp(k, this.orbitPitch, DEFAULT_ORBIT_PITCH);
         this.targetOrbitYaw = this.orbitYaw;
         this.targetOrbitPitch = this.orbitPitch;
         this.targetCamDist = Mth.lerp(k, this.targetCamDist, DEFAULT_CAM_DIST);
         this.orbitYawVel *= (float)Math.exp(-dt * 10.0);
         this.orbitPitchVel *= (float)Math.exp(-dt * 10.0);
         if (Math.abs(diffYaw) < 0.003F && Math.abs(this.orbitPitch - DEFAULT_ORBIT_PITCH) < 0.003F
            && Math.abs(this.targetCamDist - DEFAULT_CAM_DIST) < 0.02F) {
            this.orbitYaw = DEFAULT_ORBIT_YAW;
            this.orbitPitch = DEFAULT_ORBIT_PITCH;
            this.targetOrbitYaw = DEFAULT_ORBIT_YAW;
            this.targetOrbitPitch = DEFAULT_ORBIT_PITCH;
            this.targetCamDist = DEFAULT_CAM_DIST;
            this.resettingCamera = false;
         }
      } else {
         if (!this.draggingOrbit) {
            this.targetOrbitYaw += this.orbitYawVel * dt;
            this.targetOrbitPitch = Mth.clamp(this.targetOrbitPitch + this.orbitPitchVel * dt, -1.32F, 1.32F);
            float inertiaDamp = (float)Math.exp(-dt * 2.15);
            this.orbitYawVel *= inertiaDamp;
            this.orbitPitchVel *= inertiaDamp;
            if (Math.abs(this.orbitYawVel) < 0.002F) this.orbitYawVel = 0.0F;
            if (Math.abs(this.orbitPitchVel) < 0.002F) this.orbitPitchVel = 0.0F;
         }
         float followK = 1.0F - (float)Math.exp(-dt * (this.draggingOrbit ? 10.5 : 8.2));
         this.orbitYaw += (this.targetOrbitYaw - this.orbitYaw) * followK;
         this.orbitPitch = Mth.clamp(this.orbitPitch + (this.targetOrbitPitch - this.orbitPitch) * followK, -1.32F, 1.32F);
      }

      // 角动量耦合相对论镜头动态压弯（Roll Banking）与广角呼吸能量
      float activeYawVel = this.draggingOrbit ? this.smoothDragYawVel : this.orbitYawVel;
      float activePitchVel = this.draggingOrbit ? this.smoothDragPitchVel : this.orbitPitchVel;
      float targetBank = Mth.clamp(-activeYawVel * 0.011F, -0.068F, 0.068F);
      float bankK = 1.0F - (float)Math.exp(-dt * 8.5);
      this.dynamicRollBank = Mth.lerp(bankK, this.dynamicRollBank, targetBank);
      if (Math.abs(this.dynamicRollBank) < 0.0005F && Math.abs(targetBank) < 0.0005F) {
         this.dynamicRollBank = 0.0F;
      }

      float activeSpeed = Mth.sqrt(activeYawVel * activeYawVel + activePitchVel * activePitchVel);
      float targetSpin = Mth.clamp(activeSpeed / 5.2F, 0.0F, 1.0F);
      float spinRate = targetSpin > this.orbitSpinEnergy ? 12.0F : 4.6F;
      float spinK = 1.0F - (float)Math.exp(-dt * spinRate);
      this.orbitSpinEnergy = Mth.lerp(spinK, this.orbitSpinEnergy, targetSpin);
      if (this.orbitSpinEnergy < 0.002F && targetSpin < 0.002F) {
         this.orbitSpinEnergy = 0.0F;
      }

      float zoomK = 1.0F - (float)Math.exp(-dt * 9.0);
      this.camDist = Mth.lerp(zoomK, this.camDist, this.targetCamDist);
      if (Math.abs(this.camDist - this.targetCamDist) < 0.004F) {
         this.camDist = this.targetCamDist;
      }
   }

   /** 推进三幕入场时钟并在 Act II 炸裂瞬间（0.72s）自动注入视界闪光与干脆的引力炸裂微震。 */
   private void advanceEnterTimeline(float dt) {
      this.visibilityProgress = Math.min(1.0F, this.visibilityProgress + dt / FADE_IN_DURATION_SEC);
      float prev = this.enterTimelineSec;
      this.enterTimelineSec = Math.min(3.0F, this.enterTimelineSec + dt);
      if (!this.act2BurstTriggered && prev < ACT2_SHARD_BURST_START_SEC && this.enterTimelineSec >= ACT2_SHARD_BURST_START_SEC) {
         this.act2BurstTriggered = true;
         this.pinFlash = Math.max(this.pinFlash, 0.88F);
         this.addShake(0.76F);
      }
   }

   private void addShake(float trauma) {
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

   private void triggerCameraReset() {
      this.resettingCamera = true;
      this.pinFlash = Math.max(this.pinFlash, 0.45F);
   }

   private void toggleBlueprintMode() {
      this.blueprintToggled = !this.blueprintToggled;
      this.blueprintScanEdge = 1.0F;
      this.pinFlash = Math.max(this.pinFlash, 0.62F);
      this.addShake(0.48F);
   }

   private void enterPinned(Screen screen, ItemStack stack, List<Component> titleOnly, PinnedGeometry geom) {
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
      // 蓄满闭合：环向锁止冲击波 + 奇点微引力坍缩 + 短促克制引力微震（“咔哒锁止！”触感）
      this.addShake(0.68F);
      this.ringPulseAge = 0.001F;
      this.ringPulseOriginAng = (float)Math.PI;
   }

   private float effectiveOrbitYaw() {
      return this.orbitYaw + this.hoverParallaxYaw;
   }

   private float effectiveOrbitPitch() {
      return Mth.clamp(this.orbitPitch + this.hoverParallaxPitch, -1.34F, 1.34F);
   }

   /** 与 ab_tooltip_blackhole.fsh 的 evalEmbracingCosmosRingHdr 1:1 对应的解析椭圆距离与方位角计算。 */
   private RingSample sampleOuterRing(PinnedGeometry g, float mx, float my) {
      float panelHw = g.mainW() * 0.5F;
      float panelHh = g.mainH() * 0.5F;
      float panelDiag = Mth.sqrt(panelHw * panelHw + panelHh * panelHh);
      if (panelDiag < 8.0F) {
         return new RingSample(1.0E5F, 0.0F);
      }
      float relX = mx - g.centerX();
      float relYGl = -(my - g.centerY());
      float roll = 0.55F + Mth.sin(this.effectiveOrbitYaw()) * 0.14F;
      float cosR = Mth.cos(roll);
      float sinR = Mth.sin(roll);
      // 对应 GLSL abRot2(-roll) * vec2(relX, relYGl)
      float qx = cosR * relX - sinR * relYGl;
      float qy = sinR * relX + cosR * relYGl;

      float rx = panelDiag * 1.44F;
      float ry = panelHh * (0.60F + 0.14F * Math.abs(Mth.sin(this.effectiveOrbitPitch())));
      float enx = qx / Math.max(rx, 1.0F);
      float eny = qy / Math.max(ry, 1.0F);
      float er = Mth.sqrt(enx * enx + eny * eny);
      float gx = qx / Math.max(rx * rx, 1.0F);
      float gy = qy / Math.max(ry * ry, 1.0F);
      float gradLen = Mth.sqrt(gx * gx + gy * gy);
      float distPx = Math.abs(er - 1.0F) / Math.max(gradLen, 1.0E-5F);
      float ang = (float)Math.atan2(eny, enx);
      return new RingSample(distPx, ang);
   }

   private boolean isInsideInteractiveBody(PinnedGeometry g, float mx, float my, float panelPad, float ringHalfWidth) {
      if (TerminusTooltipShowcaseController.INSTANCE.hitTest(mx, my) != null) {
         return true;
      }
      // 动态碎镜保持区：即使碎镜被拖到原面板之外自由悬浮，光标指向它们时也绝不误触发解锁！
      if (TerminusShardField.INSTANCE.containsAnyInteractiveShard(mx - this.shakeOffsetX, my - this.shakeOffsetY, panelPad)) {
         return true;
      }
      if (g.containsMain(mx - this.shakeOffsetX, my - this.shakeOffsetY, panelPad)) {
         return true;
      }
      if (this.ringAlphaScale > 0.25F) {
         RingSample rs = this.sampleOuterRing(g, mx - this.shakeOffsetX, my - this.shakeOffsetY);
         if (rs.distGuiPx() <= ringHalfWidth) {
            return true;
         }
      }
      return false;
   }

   private boolean isInsideSourceZone(float mx, float my) {
      return Math.abs(mx - this.sourceAnchorX) <= SOURCE_HALF_EXTENT
         && Math.abs(my - this.sourceAnchorY) <= SOURCE_HALF_EXTENT;
   }

   /** 从源槽指向主面板最近侧边的窄三角形安全走廊（彻底替代原先的超大外接矩形粘滞死区）。 */
   private boolean isInTriangleCorridor(PinnedGeometry g, float mx, float my) {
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
      float px, float py, float ax, float ay, float bx, float by, float cx, float cy
   ) {
      float d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by);
      float d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy);
      float d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay);
      boolean hasNeg = (d1 < 0.0F) || (d2 < 0.0F) || (d3 < 0.0F);
      boolean hasPos = (d1 > 0.0F) || (d2 > 0.0F) || (d3 > 0.0F);
      return !(hasNeg && hasPos);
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
      // 实时轮询 Shift 状态，仅在终端可见期间生效，杜绝切窗/隐藏期卡键
      boolean shiftNow = this.visibilityProgress > 0.002F && Screen.hasShiftDown();
      if (shiftNow != this.lastShiftDown) {
         this.lastShiftDown = shiftNow;
         this.blueprintScanEdge = 1.0F;
         if (this.visibilityProgress > 0.5F) {
            this.addShake(0.45F);
         }
      }
      boolean wantBp = configDefaultBp ^ (this.blueprintToggled || shiftNow);
      float target = wantBp ? 1.0F : 0.0F;
      if (this.blueprintScanLinear < target) {
         this.blueprintScanLinear = Math.min(target, this.blueprintScanLinear + dt / BLUEPRINT_SCAN_DURATION_SEC);
      } else if (this.blueprintScanLinear > target) {
         this.blueprintScanLinear = Math.max(target, this.blueprintScanLinear - dt / BLUEPRINT_SCAN_DURATION_SEC);
      }
      float u = Mth.clamp(this.blueprintScanLinear, 0.0F, 1.0F);
      this.blueprintMix = u * u * (3.0F - 2.0F * u);
      float waveMotionEdge = 4.0F * u * (1.0F - u);
      this.blueprintScanEdge = Math.max(waveMotionEdge, Math.max(0.0F, this.blueprintScanEdge - dt * 3.8F));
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
