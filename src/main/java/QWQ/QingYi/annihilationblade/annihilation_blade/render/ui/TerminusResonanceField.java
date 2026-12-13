package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中终焉 6.0 · T1.6-F 七法则跨维度共振与隐藏互动统一状态引擎（0-GC 静态对象池）。
 * <p>
 * 作为 {@link TerminusCausalField} 的伴生中枢，将剩余四条法则升格为可持久叠加、可彼此感知、
 * 且在视觉与物理上 100% 因果可辨的真空间结构：
 * <ol>
 *   <li><b>SA「空间破碎·万象裂隙」拓扑分区（{@link SpatialPartition}）</b>：沿场上已有 {@code Δ-0k} 断口曲线
 *       （无旧痕时自动生成 2 道过视界外缘的径向主裂线）将空间切分为真实拓扑板块，令 GPU 画面与碎镜群同步刚体错位悬浮，
 *       收束时数学归零恢复原邻接关系、零残留错层；</li>
 *   <li><b>SE 3「因果坍缩·时空裂痕」局部过去时窗（{@link TimeWindow} · {@code Ψ-0k}，上限 2 座）</b>：
 *       冻结提交瞬间真实 GPU 过去帧快照，并从 {@link TerminusCausalHistory} 捕获约 {@code 0.90s} 前的碎镜位姿，
 *       在同一画面同一点清晰区分金色“过去”与实时“现在”；</li>
 *   <li><b>SE 5「幻影审判·千刃星流」棱晶剑群（{@link PhantomVolley} · 48 槽 0-GC 飞刃）</b>：
 *       场上存在 {@code Ψ-0k} 时窗时，物理改变出射位置——48 枚棱晶飞刃直接自 {@code Ψ-0k} 裂隙口内分三波破门齐射；
 *       无时窗时由 360° 外围微镜化刃合围；</li>
 *   <li><b>SE 6「虚无权域·万象湮灭」局部蓝图球壳（{@link VoidZone} · {@code ∅-01}）</b>：
 *       持久化球形测绘覆写域，域内黑洞/断口/涡眼/时窗/飞刃/碎镜实时显露 100% 纯黑瓷白 CAD 形态，域外保持虚空全彩，
 *       物体穿越球壳进出保持原运动连续不中断；</li>
 *   <li><b>跨裂口归墟锁链 & 六律共鸣隐藏态</b>：归墟回响触发时若存在 {@code Ψ-0k}/{@code Δ-0k} 则织出黑金立体因果锁链网；
 *       单会话集齐全部 6 枚 SE 投入后激活「六律共鸣 · 终焉法典」和谐态。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusResonanceField {
   public static final TerminusResonanceField INSTANCE = new TerminusResonanceField();

   public static final int MAX_PARTITION_CUTS = 4;
   public static final int MAX_SECTORS = 8;
   public static final int MAX_TIME_WINDOWS = 2;
   public static final int MAX_FROZEN_SHARDS_PER_WIN = 6;
   public static final int MAX_PHANTOM_BLADES = 48;
   public static final int PHANTOM_TRAIL_SAMPLES = 8;

   public static final float PARTITION_TOTAL_SEC = 3.40F;
   public static final float PHANTOM_TOTAL_SEC = 2.45F;
   private static final float WIN_BIRTH_SEC = 0.28F;
   private static final float ZONE_BIRTH_SEC = 0.36F;
   private static final float SOFT_CLOSE_SEC = 0.54F;
   private static final float REVERSE_CLOSE_SEC = 0.68F;
   private static final float DEFAULT_ZONE_RADIUS_NORM = 0.68F;

   /** SA「空间破碎」沿真实断口建立的拓扑分区快照（最多 4 道分割线 → 8 个拓扑板块）。 */
   public static final class SpatialPartition {
      public boolean active;
      public int entityId;
      public int sequenceOrder;
      public float elapsedSec;
      public boolean closing;
      public boolean reverseClosing;
      public float closeElapsedSec;
      public float closeStartMix;
      public boolean usedExistingCuts;
      public boolean harmonicUpgraded;
      public int cutCount;
      public final float[] startX = new float[MAX_PARTITION_CUTS];
      public final float[] startY = new float[MAX_PARTITION_CUTS];
      public final float[] endX = new float[MAX_PARTITION_CUTS];
      public final float[] endY = new float[MAX_PARTITION_CUTS];
      public final float[] ctrlX = new float[MAX_PARTITION_CUTS];
      public final float[] ctrlY = new float[MAX_PARTITION_CUTS];
      public final float[] baseOffX = new float[MAX_SECTORS];
      public final float[] baseOffY = new float[MAX_SECTORS];
      public final float[] baseRotRad = new float[MAX_SECTORS];
      public final float[] curOffX = new float[MAX_SECTORS];
      public final float[] curOffY = new float[MAX_SECTORS];
      public final float[] curRotRad = new float[MAX_SECTORS];
      public float seamGlow;
      public float plateSplitMix;
      public float snapFlash;

      void clear() {
         this.active = false;
         this.entityId = 0;
         this.sequenceOrder = 0;
         this.elapsedSec = 0.0F;
         this.closing = false;
         this.reverseClosing = false;
         this.closeElapsedSec = 0.0F;
         this.closeStartMix = 0.0F;
         this.usedExistingCuts = false;
         this.harmonicUpgraded = false;
         this.cutCount = 0;
         this.seamGlow = 0.0F;
         this.plateSplitMix = 0.0F;
         this.snapFlash = 0.0F;
         for (int i = 0; i < MAX_SECTORS; i++) {
            this.baseOffX[i] = 0.0F;
            this.baseOffY[i] = 0.0F;
            this.baseRotRad[i] = 0.0F;
            this.curOffX[i] = 0.0F;
            this.curOffY[i] = 0.0F;
            this.curRotRad[i] = 0.0F;
         }
      }

      /** 与 GLSL {@code ab_tooltip_resonance.fsh} 1:1 同构的全 4 断口拓扑分区编号求解（0..7）。 */
      public int classifySector(float nx, float ny) {
         if (!this.active || this.cutCount <= 0) {
            return 0;
         }
         int mask = 0;
         int limit = Math.min(this.cutCount, MAX_PARTITION_CUTS);
         for (int c = 0; c < limit; c++) {
            float side = evalBezierSignedSide(
               nx, ny,
               this.startX[c], this.startY[c],
               this.ctrlX[c], this.ctrlY[c],
               this.endX[c], this.endY[c]
            );
            if (side >= 0.0F) {
               if (c == 0) mask |= 1;
               else if (c == 1) mask |= 2;
               else if (c == 2) mask |= 4;
               else mask = (mask + 5) & 7;
            }
         }
         return mask & 7;
      }

      public float maxCurrentOffsetNorm() {
         if (!this.active) {
            return 0.0F;
         }
         float m = 0.0F;
         for (int i = 0; i < MAX_SECTORS; i++) {
            float d = Mth.sqrt(this.curOffX[i] * this.curOffX[i] + this.curOffY[i] * this.curOffY[i]);
            if (d > m) {
               m = d;
            }
         }
         return m;
      }
   }

   /** 冻结于因果坍缩时窗内的单片过去碎镜位姿快照（0-GC，含 T-0.9s 主冻结与 T-0.45s 中段弧轨）。 */
   public static final class FrozenPastShard {
      public boolean active;
      public int shardSlot;
      public float pastOffGuiX;
      public float pastOffGuiY;
      public float pastRotRad;
      public float midOffGuiX;
      public float midOffGuiY;
      public float midRotRad;
      public float timeDeltaSec;

      void clear() {
         this.active = false;
         this.shardSlot = -1;
         this.pastOffGuiX = 0.0F;
         this.pastOffGuiY = 0.0F;
         this.pastRotRad = 0.0F;
         this.midOffGuiX = 0.0F;
         this.midOffGuiY = 0.0F;
         this.midRotRad = 0.0F;
         this.timeDeltaSec = 0.0F;
      }
   }

   /** SE 3「因果坍缩」持久化局部过去时窗（{@code Ψ-01 / Ψ-02}）。 */
   public static final class TimeWindow {
      public boolean active;
      public int id;
      public int displayIndex;
      public int sequenceOrder;
      public float cx;
      public float cy;
      public float angleRad;
      public float halfLenNorm = 0.46F;
      public float halfWidthNorm = 0.195F;
      public float weight;
      public float birthAgeSec;
      public boolean closing;
      public boolean reverseClosing;
      public float closeElapsedSec;
      public float closeStartWeight;
      public float capturedDeltaSec = 0.90F;
      public int linkedCutId;
      public int linkedVortexId;
      public float portalFlarePulse;
      public int phantomVolleyCount;
      public int frozenShardCount;
      public final FrozenPastShard[] frozenShards = new FrozenPastShard[MAX_FROZEN_SHARDS_PER_WIN];

      TimeWindow() {
         for (int i = 0; i < MAX_FROZEN_SHARDS_PER_WIN; i++) {
            this.frozenShards[i] = new FrozenPastShard();
         }
      }

      void clear() {
         this.active = false;
         this.id = 0;
         this.displayIndex = 0;
         this.sequenceOrder = 0;
         this.cx = 0.0F;
         this.cy = 0.0F;
         this.angleRad = 0.42F;
         this.halfLenNorm = 0.46F;
         this.halfWidthNorm = 0.195F;
         this.weight = 0.0F;
         this.birthAgeSec = 0.0F;
         this.closing = false;
         this.reverseClosing = false;
         this.closeElapsedSec = 0.0F;
         this.closeStartWeight = 0.0F;
         this.capturedDeltaSec = 0.90F;
         this.linkedCutId = 0;
         this.linkedVortexId = 0;
         this.portalFlarePulse = 0.0F;
         this.phantomVolleyCount = 0;
         this.frozenShardCount = 0;
         for (int i = 0; i < MAX_FROZEN_SHARDS_PER_WIN; i++) {
            this.frozenShards[i].clear();
         }
      }

      public boolean isLive() {
         return this.active && !this.closing;
      }
   }

   /** 单枚 0-GC 3D 多边形棱晶幻影飞刃（支持周界独立合围与 {@code Ψ-0k} 时窗裂口破门齐射）。 */
   public static final class PhantomBlade {
      public boolean active;
      public int tier; // 0=母刃黑曜紫金, 1=子刃空间冰青, 2=追踪碎刃电光靛紫
      public boolean emergedFromWindow;
      public int sourceWindowId;
      public float delaySec;
      public float durationSec;
      public float p0x, p0y;
      public float p1x, p1y;
      public float p2x, p2y;
      public float p3x, p3y;
      public float p0z, p1z, p2z, p3z;
      public float curNormX;
      public float curNormY;
      public float curDepthZ;     // 真 3D 纵深 (-1=外环后 Z2A, +1=外环前 Z2B)
      public float rollPhaseRad;  // 自旋滚转角（驱动 GPU 双折棱面迎光翻转）
      public float rollSpeedRad;
      public float dirNormX = 1.0F;
      public float dirNormY;
      public float scale = 1.0F;
      public float alpha;
      public float progress;
      public int trailCount;
      public final float[] trailNormX = new float[PHANTOM_TRAIL_SAMPLES];
      public final float[] trailNormY = new float[PHANTOM_TRAIL_SAMPLES];

      void clear() {
         this.active = false;
         this.tier = 1;
         this.emergedFromWindow = false;
         this.sourceWindowId = 0;
         this.delaySec = 0.0F;
         this.durationSec = 1.2F;
         this.p0z = 0.0F;
         this.p1z = 0.0F;
         this.p2z = 0.0F;
         this.p3z = 0.0F;
         this.curNormX = 0.0F;
         this.curNormY = 0.0F;
         this.curDepthZ = 0.0F;
         this.rollPhaseRad = 0.0F;
         this.rollSpeedRad = 3.2F;
         this.dirNormX = 1.0F;
         this.dirNormY = 0.0F;
         this.scale = 1.0F;
         this.alpha = 0.0F;
         this.progress = 0.0F;
         this.trailCount = 0;
      }
   }

   /** SE 5「幻影审判」千刃星流活跃弹幕群状态（0-GC）。 */
   public static final class PhantomVolley {
      public boolean active;
      public float elapsedSec;
      public boolean emergedFromTimeWindow;
      public int primarySourceWindowId;
      public float primaryOriginNormX;
      public float primaryOriginNormY;
      public int bladeCount;
      public final PhantomBlade[] blades = new PhantomBlade[MAX_PHANTOM_BLADES];

      PhantomVolley() {
         for (int i = 0; i < MAX_PHANTOM_BLADES; i++) {
            this.blades[i] = new PhantomBlade();
         }
      }

      void clear() {
         this.active = false;
         this.elapsedSec = 0.0F;
         this.emergedFromTimeWindow = false;
         this.primarySourceWindowId = 0;
         this.primaryOriginNormX = 0.0F;
         this.primaryOriginNormY = 0.0F;
         this.bladeCount = 0;
         for (int i = 0; i < MAX_PHANTOM_BLADES; i++) {
            this.blades[i].clear();
         }
      }
   }

   /** SE 6「虚无权域」持久化局部球壳蓝图覆写域（{@code ∅-01}）。 */
   public static final class VoidZone {
      public boolean active;
      public int id;
      public int displayIndex;
      public int sequenceOrder;
      public float cx;
      public float cy;
      public float targetCx;
      public float targetCy;
      public float radiusNorm = DEFAULT_ZONE_RADIUS_NORM;
      public float curRadiusNorm;
      public float weight;
      public float birthAgeSec;
      public boolean closing;
      public boolean reverseClosing;
      public float closeElapsedSec;
      public float closeStartWeight;
      public float pulseGlow;

      void clear() {
         this.active = false;
         this.id = 0;
         this.displayIndex = 0;
         this.sequenceOrder = 0;
         this.cx = 0.0F;
         this.cy = 0.0F;
         this.targetCx = 0.0F;
         this.targetCy = 0.0F;
         this.radiusNorm = DEFAULT_ZONE_RADIUS_NORM;
         this.curRadiusNorm = 0.0F;
         this.weight = 0.0F;
         this.birthAgeSec = 0.0F;
         this.closing = false;
         this.reverseClosing = false;
         this.closeElapsedSec = 0.0F;
         this.closeStartWeight = 0.0F;
         this.pulseGlow = 0.0F;
      }

      public boolean isLive() {
         return this.active && !this.closing;
      }

      /** 与 GLSL {@code abEvalVoidZoneMask} 严格 1:1 同构的球壳覆盖权重（0=域外全彩, 1=域内纯黑白 CAD）。 */
      public float evalZoneWeight(float nx, float ny) {
         if (!this.active || this.weight <= 0.002F || this.curRadiusNorm <= 0.01F) {
            return 0.0F;
         }
         float dx = nx - this.cx;
         float dy = ny - this.cy;
         float d = Mth.sqrt(dx * dx + dy * dy);
         float feather = 0.018F;
         float inside = 1.0F - TerminusTooltipProjection.smoothstep(this.curRadiusNorm - feather, this.curRadiusNorm + feather, d);
         return Mth.clamp(inside * this.weight, 0.0F, 1.0F);
      }
   }

   /** 提交反馈记录。 */
   public record FractureCommitResult(int entityId, boolean usedExistingCuts, int cutCount, boolean harmonicUpgraded) {}
   public record TimeWindowCommitResult(int windowId, int displayIndex, float normX, float normY, int frozenCount, float deltaSec) {}
   public record PhantomCommitResult(boolean emergedFromWindow, int primaryWindowId, int bladeCount, float originNormX, float originNormY) {}
   public record VoidZoneCommitResult(int zoneId, int displayIndex, float normX, float normY, float radiusNorm, boolean migrated) {}

   private final SpatialPartition partition = new SpatialPartition();
   private final TimeWindow[] timeWindows = new TimeWindow[MAX_TIME_WINDOWS];
   private final PhantomVolley phantomVolley = new PhantomVolley();
   private final VoidZone voidZone = new VoidZone();

   private int nextWindowDisplayIndex = 1;
   private int nextZoneDisplayIndex = 1;
   private boolean pendingPastSnapshotCapture;

   // 归墟回响 × 因果坍缩/断空多裂口黑金锁链网
   private float echoChainElapsedSec = 99.0F;
   private float echoChainDurationSec = 0.96F;
   private float echoChainOriginX;
   private float echoChainOriginY;

   // 隐藏互动：单会话六律共鸣追踪（6 枚 SE 位掩码 0x3F）
   private int swallowedSeMask;
   private boolean allSixLawsResonated;
   private float harmonicRevealBlend;
   private boolean pendingHarmonicBurst;

   private final float[] scratchXY = new float[2];
   private final float[] scratchProj = new float[3];
   private final TerminusCausalHistory.PastPoseSample pastSampleScratch = new TerminusCausalHistory.PastPoseSample();

   private TerminusResonanceField() {
      for (int i = 0; i < MAX_TIME_WINDOWS; i++) {
         this.timeWindows[i] = new TimeWindow();
      }
   }

   public SpatialPartition partition() {
      return this.partition;
   }

   public TimeWindow timeWindowAt(int idx) {
      return this.timeWindows[idx];
   }

   public PhantomVolley phantomVolley() {
      return this.phantomVolley;
   }

   public VoidZone voidZone() {
      return this.voidZone;
   }

   public int liveTimeWindowCount() {
      int n = 0;
      for (int i = 0; i < MAX_TIME_WINDOWS; i++) {
         if (this.timeWindows[i].isLive()) {
            n++;
         }
      }
      return n;
   }

   public int activeTimeWindowCount() {
      int n = 0;
      for (int i = 0; i < MAX_TIME_WINDOWS; i++) {
         if (this.timeWindows[i].active && this.timeWindows[i].weight > 0.002F) {
            n++;
         }
      }
      return n;
   }

   public boolean hasActiveVoidZone() {
      return this.voidZone.active && this.voidZone.weight > 0.002F && this.voidZone.curRadiusNorm > 0.01F;
   }

   public boolean hasActiveResonancePassWork() {
      if (this.partition.active && (this.partition.plateSplitMix > 0.002F || this.partition.seamGlow > 0.002F || this.partition.snapFlash > 0.002F)) {
         return true;
      }
      if (this.activeTimeWindowCount() > 0) {
         return true;
      }
      if (this.harmonicRevealBlend > 0.004F) {
         return true;
      }
      return this.hasActiveVoidZone();
   }

   public boolean hasAnyOverlayWork() {
      return this.activeTimeWindowCount() > 0
         || (this.phantomVolley.active && this.phantomVolley.bladeCount > 0)
         || this.echoChainMix() > 0.004F;
   }

   public boolean consumePendingPastSnapshotCapture() {
      if (this.pendingPastSnapshotCapture) {
         this.pendingPastSnapshotCapture = false;
         return true;
      }
      return false;
   }

   public float echoChainMix() {
      if (this.echoChainElapsedSec >= this.echoChainDurationSec) {
         return 0.0F;
      }
      float u = Mth.clamp(this.echoChainElapsedSec / Math.max(0.25F, this.echoChainDurationSec), 0.0F, 1.0F);
      return TerminusTooltipProjection.smoothstep(0.0F, 0.14F, u)
         * (1.0F - TerminusTooltipProjection.smoothstep(0.76F, 1.0F, u));
   }

   public float echoChainProgress() {
      if (this.echoChainElapsedSec >= this.echoChainDurationSec) {
         return 0.0F;
      }
      return Mth.clamp(this.echoChainElapsedSec / Math.max(0.25F, this.echoChainDurationSec), 0.0F, 1.0F);
   }

   public float echoChainOriginX() {
      return this.echoChainOriginX;
   }

   public float echoChainOriginY() {
      return this.echoChainOriginY;
   }

   public int swallowedSeMask() {
      return this.swallowedSeMask;
   }

   public int swallowedSeCount() {
      return Integer.bitCount(this.swallowedSeMask & 0x3F);
   }

   public boolean isAllSixLawsResonated() {
      return this.allSixLawsResonated;
   }

   public float harmonicRevealBlend() {
      return this.harmonicRevealBlend;
   }

   public boolean consumePendingHarmonicBurst() {
      if (this.pendingHarmonicBurst) {
         this.pendingHarmonicBurst = false;
         return true;
      }
      return false;
   }

   /** 记录本会话实际投入黑洞生效的 SE 法则，集齐 6 枚自动点亮隐藏「六律共鸣 · 终焉法典」。 */
   public boolean recordSwallowedSe(TerminusTooltipShowcaseController.LawType law) {
      int bit = switch (law) {
         case DANKONG -> 1 << 0;
         case WORLD_RIFT -> 1 << 1;
         case CAUSALITY_COLLAPSE -> 1 << 2;
         case TERMINUS_ECHO -> 1 << 3;
         case PHANTOM_JUDGEMENT -> 1 << 4;
         case VOID_DOMINION -> 1 << 5;
         default -> 0;
      };
      if (bit == 0) {
         return false;
      }
      this.swallowedSeMask |= bit;
      if (!this.allSixLawsResonated && (this.swallowedSeMask & 0x3F) == 0x3F) {
         this.allSixLawsResonated = true;
         this.pendingHarmonicBurst = true;
         return true;
      }
      return false;
   }

   /**
    * 1. SA「空间破碎·万象裂隙」提交：沿场上已有 {@code Δ-0k} 断口建立真实拓扑分区；
    *    无旧断口时自动以入射方位构造 2 道交叉裂断带。重组收束后严格归零无残留错层。
    */
   public FractureCommitResult commitSpatialFracture(
      TerminusCausalField causal,
      float entryNormX,
      float entryNormY,
      float dirNormX,
      float dirNormY
   ) {
      this.partition.clear();
      this.partition.active = true;
      this.partition.entityId = causal.allocateExternalEntityId();
      this.partition.sequenceOrder = causal.allocateExternalSequenceOrder();
      this.partition.harmonicUpgraded = this.allSixLawsResonated;

      int copied = 0;
      for (int i = 0; i < TerminusCausalField.MAX_CUT_SCARS && copied < MAX_PARTITION_CUTS; i++) {
         TerminusCausalField.CutScar c = causal.cutAt(i);
         if (!c.isLive()) {
            continue;
         }
         this.partition.startX[copied] = c.startX;
         this.partition.startY[copied] = c.startY;
         this.partition.endX[copied] = c.endX;
         this.partition.endY[copied] = c.endY;
         this.partition.ctrlX[copied] = c.ctrlX;
         this.partition.ctrlY[copied] = c.ctrlY;
         copied++;
      }

      if (copied > 0) {
         this.partition.usedExistingCuts = true;
         this.partition.cutCount = copied;
         // 六律共鸣态下自动升格：若场上少于 3 道断口，补出一道黄金斜角切面形成 6 板块万象镜界裂解（主动避开生硬 90° 竖线）！
         if (this.partition.harmonicUpgraded && copied < 3) {
            float baseAng = (float)Math.atan2(
               this.partition.endY[0] - this.partition.startY[0],
               this.partition.endX[0] - this.partition.startX[0]
            );
            float extraAng = baseAng + (copied == 1 ? 1.08F : 1.78F);
            // 若过于接近纯垂直轴（±PI/2 ±0.26 rad），倾斜偏转 0.34 rad 保持凌厉动态斜劈构图
            float distToVert = Math.abs(Math.abs(Mth.wrapDegrees((float)Math.toDegrees(extraAng))) - 90.0F);
            if (distToVert < 15.0F) {
               extraAng += 0.34F;
            }
            float halfL = 1.50F;
            this.partition.startX[copied] = -Mth.cos(extraAng) * halfL;
            this.partition.startY[copied] = -Mth.sin(extraAng) * halfL;
            this.partition.endX[copied] = Mth.cos(extraAng) * halfL;
            this.partition.endY[copied] = Mth.sin(extraAng) * halfL;
            this.partition.ctrlX[copied] = -Mth.sin(extraAng) * 0.16F;
            this.partition.ctrlY[copied] = Mth.cos(extraAng) * 0.16F;
            this.partition.cutCount = copied + 1;
         }
      } else {
         // 无旧断口时生成 2 道（六律共鸣态升格为 3 道黄金六分角）优雅非对称斜交主裂带
         this.partition.usedExistingCuts = false;
         this.partition.cutCount = this.partition.harmonicUpgraded ? 3 : 2;
         float baseAng = (float)Math.atan2(
            Float.isFinite(dirNormY) ? dirNormY : 0.62F,
            Float.isFinite(dirNormX) ? dirNormX : 0.78F
         );
         float halfL = 1.48F;
         for (int c = 0; c < this.partition.cutCount; c++) {
            float a = baseAng + (c == 0 ? 0.0F : (c == 1 ? 1.24F : 2.28F));
            float curveSign = (c % 2 == 0) ? 1.0F : -1.0F;
            this.partition.startX[c] = -Mth.cos(a) * halfL;
            this.partition.startY[c] = -Mth.sin(a) * halfL;
            this.partition.endX[c] = Mth.cos(a) * halfL;
            this.partition.endY[c] = Mth.sin(a) * halfL;
            this.partition.ctrlX[c] = -Mth.sin(a) * (0.14F * curveSign);
            this.partition.ctrlY[c] = Mth.cos(a) * (0.14F * curveSign);
         }
      }

      // 为每个拓扑板块（3-bit sectorMask）分配互异刚体错位向量（和谐共鸣态增幅 1.22x）
      float amp = this.partition.harmonicUpgraded ? 0.145F : 0.118F;
      for (int s = 0; s < MAX_SECTORS; s++) {
         float vx = 0.0F;
         float vy = 0.0F;
         int usedCuts = Math.min(this.partition.cutCount, 3);
         for (int c = 0; c < usedCuts; c++) {
            float sign = ((s & (1 << c)) != 0) ? 1.0F : -1.0F;
            float cdx = this.partition.endX[c] - this.partition.startX[c];
            float cdy = this.partition.endY[c] - this.partition.startY[c];
            float len = Math.max(1.0E-4F, Mth.sqrt(cdx * cdx + cdy * cdy));
            float tx = cdx / len;
            float ty = cdy / len;
            float nx = -ty;
            float ny = tx;
            // 板块既有沿切缝滑动分量，又有微弱垂向张开裂缝，一眼可读清板块边界！
            vx += (nx * 0.72F + tx * 0.56F) * sign;
            vy += (ny * 0.72F + ty * 0.56F) * sign;
         }
         float vLen = Mth.sqrt(vx * vx + vy * vy);
         if (vLen > 1.0E-4F) {
            vx /= vLen;
            vy /= vLen;
         } else {
            float fallbackAng = s * 0.7854F + 0.35F;
            vx = Mth.cos(fallbackAng);
            vy = Mth.sin(fallbackAng);
         }
         float mod = 0.86F + 0.24F * ((s & 1) == 0 ? 1.0F : 0.45F);
         this.partition.baseOffX[s] = vx * amp * mod;
         this.partition.baseOffY[s] = vy * amp * mod;
         this.partition.baseRotRad[s] = (((s & 1) == 0) ? 1.0F : -1.0F) * (0.042F + 0.015F * (s % 3));
      }

      causal.pushExternalAction(TerminusCausalField.ActionKind.SPATIAL_FRACTURE, this.partition.entityId, 0);
      return new FractureCommitResult(
         this.partition.entityId,
         this.partition.usedExistingCuts,
         this.partition.cutCount,
         this.partition.harmonicUpgraded
      );
   }

   /**
    * 2. SE 3「因果坍缩·时空裂痕」提交：建立局部过去时窗 {@code Ψ-0k}，
    *    请求 GPU 冻结过去帧快照，并从 {@link TerminusCausalHistory} 捕获约 {@code 0.90s} 前的真实碎镜位姿。
    */
   public TimeWindowCommitResult commitCausalityCollapse(
      TerminusCausalField causal,
      TerminusShardField shards,
      TerminusCausalHistory history,
      float entryNormX,
      float entryNormY,
      float dirNormX,
      float dirNormY
   ) {
      float baseAng = Mth.sqrt(entryNormX * entryNormX + entryNormY * entryNormY) > 0.14F
         ? (float)Math.atan2(entryNormY, entryNormX)
         : (float)Math.atan2(
            Float.isFinite(dirNormY) ? -dirNormY : 0.45F,
            Float.isFinite(dirNormX) ? -dirNormX : 0.78F
         );
      float bestX = Mth.cos(baseAng) * 0.78F;
      float bestY = Mth.sin(baseAng) * 0.78F;
      float bestScore = Float.MAX_VALUE;
      for (int k = 0; k < 12; k++) {
         float ang = baseAng + (k == 0 ? 0.0F : ((k & 1) == 1 ? 1.0F : -1.0F) * ((k + 1) / 2) * 0.48F);
         float cx = Mth.cos(ang) * 0.78F;
         float cy = Mth.sin(ang) * 0.78F;
         float cost = k * 0.16F;
         for (int v = 0; v < TerminusCausalField.MAX_RIFT_VORTICES; v++) {
            TerminusCausalField.RiftVortex vor = causal.vortexAt(v);
            if (!vor.isLive()) {
               continue;
            }
            float d = Mth.sqrt((cx - vor.cx) * (cx - vor.cx) + (cy - vor.cy) * (cy - vor.cy));
            if (d < 0.72F) {
               cost += (0.72F - d) * 7.5F;
            }
         }
         for (int w = 0; w < MAX_TIME_WINDOWS; w++) {
            TimeWindow ow = this.timeWindows[w];
            if (!ow.isLive()) {
               continue;
            }
            float d = Mth.sqrt((cx - ow.cx) * (cx - ow.cx) + (cy - ow.cy) * (cy - ow.cy));
            if (d < 0.78F) {
               cost += (0.78F - d) * 7.5F;
            }
         }
         if (cost < bestScore) {
            bestScore = cost;
            bestX = cx;
            bestY = cy;
         }
      }

      // 寻找最近活跃断口/涡眼记录因果邻近血缘
      int linkedCut = 0;
      float minCutD = 0.48F;
      for (int i = 0; i < TerminusCausalField.MAX_CUT_SCARS; i++) {
         TerminusCausalField.CutScar c = causal.cutAt(i);
         if (!c.isLive()) {
            continue;
         }
         c.projectPoint(bestX, bestY, this.scratchProj);
         if (this.scratchProj[0] < minCutD) {
            minCutD = this.scratchProj[0];
            linkedCut = c.id;
         }
      }
      int linkedVortex = 0;
      float minVorD = 0.78F;
      for (int i = 0; i < TerminusCausalField.MAX_RIFT_VORTICES; i++) {
         TerminusCausalField.RiftVortex v = causal.vortexAt(i);
         if (!v.isLive()) {
            continue;
         }
         float d = Mth.sqrt((bestX - v.cx) * (bestX - v.cx) + (bestY - v.cy) * (bestY - v.cy));
         if (d < minVorD) {
            minVorD = d;
            linkedVortex = v.id;
         }
      }

      TimeWindow slot = this.allocateTimeWindowSlot();
      slot.clear();
      slot.active = true;
      slot.id = causal.allocateExternalEntityId();
      slot.displayIndex = this.nextWindowDisplayIndex++;
      slot.sequenceOrder = causal.allocateExternalSequenceOrder();
      slot.cx = bestX;
      slot.cy = bestY;
      // 狭缝主轴沿黑洞切线微微倾斜，呈现凌厉斜劈时空窗构图
      slot.angleRad = (float)Math.atan2(bestY, bestX) + (float)(Math.PI * 0.5) + 0.18F;
      slot.halfLenNorm = 0.46F;
      slot.halfWidthNorm = 0.195F;
      slot.weight = 0.06F;
      slot.birthAgeSec = 0.0F;
      slot.linkedCutId = linkedCut;
      slot.linkedVortexId = linkedVortex;
      slot.capturedDeltaSec = 0.90F;

      // 从真实历史环形缓冲抽取 ~0.90s 前最靠近时窗的碎镜位姿（保证“过去 vs 现在”同处清晰可辨！）
      this.captureFrozenPastShards(slot, shards, history);
      this.pendingPastSnapshotCapture = true;

      causal.pushExternalAction(TerminusCausalField.ActionKind.TIME_WINDOW, slot.id, linkedCut != 0 ? linkedCut : linkedVortex);
      return new TimeWindowCommitResult(slot.id, slot.displayIndex, slot.cx, slot.cy, slot.frozenShardCount, slot.capturedDeltaSec);
   }

   /**
    * 3. SE 5「幻影审判·千刃星流」提交：
    *    若场上存在活跃 {@code Ψ-0k} 时窗，48 枚多边形棱晶飞刃直接自时窗裂口破门分波齐射；
    *    若无时窗，则自 360° 外围微镜星环化刃向黑洞中心合围齐刺！
    */
   public PhantomCommitResult commitPhantomJudgement(
      TerminusCausalField causal,
      TerminusShardField shards,
      float entryNormX,
      float entryNormY
   ) {
      this.phantomVolley.clear();
      this.phantomVolley.active = true;
      this.phantomVolley.elapsedSec = 0.0F;

      int liveWinCount = 0;
      TimeWindow w0 = null;
      TimeWindow w1 = null;
      for (int i = 0; i < MAX_TIME_WINDOWS; i++) {
         TimeWindow tw = this.timeWindows[i];
         if (tw.isLive()) {
            if (liveWinCount == 0) {
               w0 = tw;
            } else if (liveWinCount == 1) {
               w1 = tw;
            }
            liveWinCount++;
         }
      }

      boolean fromWindow = liveWinCount > 0 && w0 != null;
      this.phantomVolley.emergedFromTimeWindow = fromWindow;
      this.phantomVolley.bladeCount = MAX_PHANTOM_BLADES;

      if (fromWindow) {
         this.phantomVolley.primarySourceWindowId = w0.id;
         this.phantomVolley.primaryOriginNormX = w0.cx;
         this.phantomVolley.primaryOriginNormY = w0.cy;
         w0.portalFlarePulse = 1.0F;
         w0.phantomVolleyCount++;
         if (w1 != null) {
            w1.portalFlarePulse = 1.0F;
            w1.phantomVolleyCount++;
         }

         for (int i = 0; i < MAX_PHANTOM_BLADES; i++) {
            PhantomBlade b = this.phantomVolley.blades[i];
            b.clear();
            b.active = true;
            TimeWindow src = (w1 != null && (i & 1) == 1) ? w1 : w0;
            int localIdx = (w1 != null) ? (i / 2) : i;
            int localTotal = (w1 != null) ? (MAX_PHANTOM_BLADES / 2) : MAX_PHANTOM_BLADES;
            int wave = localIdx % 3;
            float frac = (float)localIdx / Math.max(1.0F, (float)(localTotal - 1));

            b.tier = (i % 8 == 0) ? 0 : ((i % 2 == 0) ? 1 : 2);
            b.emergedFromWindow = true;
            b.sourceWindowId = src.id;
            // 三波舒展错落发射，杜绝门框处多剑重叠爆白，清晰显露 Ψ-0k 钟表纵瞳与双翼太刀星河！
            b.delaySec = wave * 0.42F + frac * 0.56F;
            b.durationSec = 1.32F + (i % 4) * 0.09F;
            b.scale = b.tier == 0 ? 1.24F : (b.tier == 1 ? 0.98F : 0.78F);
            b.rollPhaseRad = i * 1.17F;
            b.rollSpeedRad = (i % 2 == 0 ? 1.0F : -1.0F) * (2.6F + (i % 4) * 0.65F);

            // 起点严格落在 Ψ-0k 裂隙纵轴内部！
            float slitU = ((localIdx * 0.618034F) % 1.0F) * 2.0F - 1.0F;
            float cosA = Mth.cos(src.angleRad);
            float sinA = Mth.sin(src.angleRad);
            b.p0x = src.cx + cosA * (slitU * src.halfLenNorm * 0.68F);
            b.p0y = src.cy + sinA * (slitU * src.halfLenNorm * 0.68F);

            // 双翼宽阔绕行轨迹：彻底远离黑洞黑心负空间（保持 >= 0.86R 轨道），在 360° 外环前后夹层宏大展开！
            float srcAng = (float)Math.atan2(src.cy, src.cx);
            float wingSign = (localIdx % 2 == 0) ? 1.0F : -1.0F;
            float radialLane = 0.92F + (wave * 0.16F) + ((localIdx % 5) - 2) * 0.075F;
            float launchAng = srcAng + wingSign * (0.72F + (localIdx % 4) * 0.16F);
            float p1R = 1.08F + (wave * 0.14F) + (localIdx % 3) * 0.09F;
            b.p1x = Mth.cos(launchAng) * p1R;
            b.p1y = Mth.sin(launchAng) * p1R;

            float midAng = srcAng + wingSign * (1.96F + (frac - 0.5F) * 0.46F);
            b.p2x = Mth.cos(midAng) * radialLane;
            b.p2y = Mth.sin(midAng) * radialLane;

            float exitAng = srcAng + wingSign * (3.04F + (frac - 0.5F) * 0.58F);
            float exitR = 1.48F + (i % 4) * 0.10F;
            b.p3x = Mth.cos(exitAng) * exitR;
            b.p3y = Mth.sin(exitAng) * exitR;

            // 真 3D 深度曲线：从时窗深处 (-0.45) 破门跃升前景 (+0.78) 或穿入外环后层 (-0.68) 形成立体环绕穿插！
            boolean frontArc = (localIdx % 3 != 0);
            b.p0z = -0.42F;
            b.p1z = frontArc ? 0.58F : -0.58F;
            b.p2z = frontArc ? 0.82F : -0.72F;
            b.p3z = frontArc ? 0.25F : -0.35F;

            b.curNormX = b.p0x;
            b.curNormY = b.p0y;
            b.curDepthZ = b.p0z;
            float dx0 = b.p1x - b.p0x;
            float dy0 = b.p1y - b.p0y;
            float dl0 = Math.max(1.0E-4F, Mth.sqrt(dx0 * dx0 + dy0 * dy0));
            b.dirNormX = dx0 / dl0;
            b.dirNormY = dy0 / dl0;
         }
      } else {
         // 独立模式：360° 立体星环三波螺旋切掠（外环亮锋蓄势 → 沿对数螺旋绕掠光子环外缘收束，前后夹层立体穿插！）
         this.phantomVolley.primarySourceWindowId = 0;
         this.phantomVolley.primaryOriginNormX = 0.0F;
         this.phantomVolley.primaryOriginNormY = 0.0F;
         float baseAng = Float.isFinite(entryNormX) && Float.isFinite(entryNormY)
            ? (float)Math.atan2(entryNormY, entryNormX)
            : 0.35F;
         for (int i = 0; i < MAX_PHANTOM_BLADES; i++) {
            PhantomBlade b = this.phantomVolley.blades[i];
            b.clear();
            b.active = true;
            int wave = i % 3;
            float ang = baseAng + (float)i * (Mth.TWO_PI / (float)MAX_PHANTOM_BLADES) + wave * 0.14F;
            float startR = 1.32F + wave * 0.12F + (i % 4) * 0.05F;

            b.tier = (i % 8 == 0) ? 0 : ((i % 2 == 0) ? 1 : 2);
            b.emergedFromWindow = false;
            b.sourceWindowId = 0;
            b.delaySec = wave * 0.22F + ((i * 7) % 12) * 0.022F;
            b.durationSec = 1.30F + (i % 3) * 0.08F;
            b.scale = b.tier == 0 ? 1.32F : (b.tier == 1 ? 0.98F : 0.76F);
            b.rollPhaseRad = i * 0.91F;
            b.rollSpeedRad = (i % 2 == 0 ? 1.0F : -1.0F) * (2.6F + wave * 0.7F);

            b.p0x = Mth.cos(ang) * startR;
            b.p0y = Mth.sin(ang) * startR;
            float tangAng = ang + 0.62F;
            b.p1x = Mth.cos(tangAng) * (startR * 0.88F);
            b.p1y = Mth.sin(tangAng) * (startR * 0.88F);
            float midAng = ang + 1.24F;
            b.p2x = Mth.cos(midAng) * 0.76F;
            b.p2y = Mth.sin(midAng) * 0.76F;
            // 切掠光子环外缘（保持 0.56R 以上不糊黑心！）
            float endAng = ang + 1.88F;
            b.p3x = Mth.cos(endAng) * 0.54F;
            b.p3y = Mth.sin(endAng) * 0.54F;

            boolean frontArc = (i % 3 != 0);
            b.p0z = frontArc ? 0.35F : -0.55F;
            b.p1z = frontArc ? 0.72F : -0.78F;
            b.p2z = frontArc ? 0.58F : -0.45F;
            b.p3z = frontArc ? 0.12F : -0.20F;

            b.curNormX = b.p0x;
            b.curNormY = b.p0y;
            b.curDepthZ = b.p0z;
            b.dirNormX = -Mth.sin(ang);
            b.dirNormY = Mth.cos(ang);
         }
      }

      return new PhantomCommitResult(
         fromWindow,
         this.phantomVolley.primarySourceWindowId,
         this.phantomVolley.bladeCount,
         this.phantomVolley.primaryOriginNormX,
         this.phantomVolley.primaryOriginNormY
      );
   }

   /**
    * 4. SE 6「虚无权域·万象湮灭」提交：部署/迁移局部球壳蓝图覆写域 {@code ∅-01}。
    *    球壳落在投掷象限的黄金偏心位（半径 {@code 0.68R}），横跨黑洞、断口、时窗、飞刃与碎镜，
    *    让域内 100% 纯黑白 CAD 与域外全彩虚空在同一帧并存。
    */
   public VoidZoneCommitResult commitVoidDominion(
      TerminusCausalField causal,
      float entryNormX,
      float entryNormY,
      float dirNormX,
      float dirNormY
   ) {
      float ang = Mth.sqrt(entryNormX * entryNormX + entryNormY * entryNormY) > 0.12F
         ? (float)Math.atan2(entryNormY, entryNormX)
         : (float)Math.atan2(
            Float.isFinite(dirNormY) ? -dirNormY : 0.16F,
            Float.isFinite(dirNormX) ? -dirNormX : -0.92F
         );
      float targetX = Mth.cos(ang) * 0.46F;
      float targetY = Mth.sin(ang) * 0.46F;

      if (this.voidZone.isLive()) {
         this.voidZone.targetCx = targetX;
         this.voidZone.targetCy = targetY;
         this.voidZone.pulseGlow = 1.0F;
         return new VoidZoneCommitResult(
            this.voidZone.id, this.voidZone.displayIndex,
            targetX, targetY, this.voidZone.radiusNorm, true
         );
      }

      this.voidZone.clear();
      this.voidZone.active = true;
      this.voidZone.id = causal.allocateExternalEntityId();
      this.voidZone.displayIndex = this.nextZoneDisplayIndex++;
      this.voidZone.sequenceOrder = causal.allocateExternalSequenceOrder();
      this.voidZone.cx = targetX;
      this.voidZone.cy = targetY;
      this.voidZone.targetCx = targetX;
      this.voidZone.targetCy = targetY;
      this.voidZone.radiusNorm = DEFAULT_ZONE_RADIUS_NORM;
      this.voidZone.curRadiusNorm = 0.08F;
      this.voidZone.weight = 0.08F;
      this.voidZone.birthAgeSec = 0.0F;
      this.voidZone.pulseGlow = 1.0F;

      causal.pushExternalAction(TerminusCausalField.ActionKind.VOID_ZONE, this.voidZone.id, 0);
      return new VoidZoneCommitResult(
         this.voidZone.id, this.voidZone.displayIndex,
         this.voidZone.cx, this.voidZone.cy, this.voidZone.radiusNorm, false
      );
   }

   /** 归墟回响触发时检查场上是否存在时空裂窗或断口，若有则点燃跨裂口黑金因果锁链网。 */
   public boolean triggerEchoCausalChainIfResonant(TerminusCausalField causal, float originNormX, float originNormY) {
      boolean hasNodes = this.activeTimeWindowCount() > 0 || causal.liveCutCount() > 0;
      if (!hasNodes) {
         return false;
      }
      this.echoChainOriginX = Float.isFinite(originNormX) ? originNormX : 0.0F;
      this.echoChainOriginY = Float.isFinite(originNormY) ? originNormY : 0.0F;
      this.echoChainElapsedSec = 0.0F;
      this.echoChainDurationSec = 0.96F;
      return true;
   }

   /** 供 {@link TerminusCausalField#undoLastIntervention} 逆向合缝撤销外部共振实体。 */
   public TerminusCausalField.UndoResult reverseCloseByAction(TerminusCausalField.ActionKind kind, int entityId) {
      if (kind == TerminusCausalField.ActionKind.TIME_WINDOW) {
         TimeWindow tw = this.findTimeWindowById(entityId);
         if (tw != null && tw.active && !tw.closing) {
            tw.closing = true;
            tw.reverseClosing = true;
            tw.closeElapsedSec = 0.0F;
            tw.closeStartWeight = Math.max(tw.weight, 0.25F);
            return new TerminusCausalField.UndoResult(true, kind, entityId, tw.cx, tw.cy);
         }
      } else if (kind == TerminusCausalField.ActionKind.VOID_ZONE) {
         if (this.voidZone.active && !this.voidZone.closing && this.voidZone.id == entityId) {
            this.voidZone.closing = true;
            this.voidZone.reverseClosing = true;
            this.voidZone.closeElapsedSec = 0.0F;
            this.voidZone.closeStartWeight = Math.max(this.voidZone.weight, 0.25F);
            return new TerminusCausalField.UndoResult(true, kind, entityId, this.voidZone.cx, this.voidZone.cy);
         }
      } else if (kind == TerminusCausalField.ActionKind.SPATIAL_FRACTURE) {
         if (this.partition.active && !this.partition.closing && this.partition.entityId == entityId) {
            this.partition.closing = true;
            this.partition.reverseClosing = true;
            this.partition.closeElapsedSec = 0.0F;
            this.partition.closeStartMix = Math.max(this.partition.plateSplitMix, 0.25F);
            return new TerminusCausalField.UndoResult(true, kind, entityId, 0.0F, 0.0F);
         }
      }
      return TerminusCausalField.UndoResult.EMPTY;
   }

   /** 按 R 重聚或 E 闭幕时平滑合缝消散全部共振实体并重置六律共鸣隐藏态。 */
   public void beginSoftClearAll() {
      if (this.partition.active && !this.partition.closing) {
         this.partition.closing = true;
         this.partition.reverseClosing = false;
         this.partition.closeElapsedSec = 0.0F;
         this.partition.closeStartMix = Math.max(this.partition.plateSplitMix, 0.20F);
      }
      for (int i = 0; i < MAX_TIME_WINDOWS; i++) {
         TimeWindow tw = this.timeWindows[i];
         if (tw.active && !tw.closing) {
            tw.closing = true;
            tw.reverseClosing = false;
            tw.closeElapsedSec = 0.0F;
            tw.closeStartWeight = Math.max(tw.weight, 0.15F);
         }
      }
      if (this.voidZone.active && !this.voidZone.closing) {
         this.voidZone.closing = true;
         this.voidZone.reverseClosing = false;
         this.voidZone.closeElapsedSec = 0.0F;
         this.voidZone.closeStartWeight = Math.max(this.voidZone.weight, 0.15F);
      }
      this.phantomVolley.clear();
      this.echoChainElapsedSec = 99.0F;
      this.swallowedSeMask = 0;
      this.allSixLawsResonated = false;
      this.pendingHarmonicBurst = false;
   }

   /** 会话结束立即零残留清零。 */
   public void resetSessionImmediate() {
      this.partition.clear();
      for (int i = 0; i < MAX_TIME_WINDOWS; i++) {
         this.timeWindows[i].clear();
      }
      this.phantomVolley.clear();
      this.voidZone.clear();
      this.nextWindowDisplayIndex = 1;
      this.nextZoneDisplayIndex = 1;
      this.pendingPastSnapshotCapture = false;
      this.echoChainElapsedSec = 99.0F;
      this.swallowedSeMask = 0;
      this.allSixLawsResonated = false;
      this.harmonicRevealBlend = 0.0F;
      this.pendingHarmonicBurst = false;
   }

   /** 每帧推进全部共振体生命周期、板块重组归零、幻影飞刃曲线飞行与球壳平滑展开。 */
   public void tick(float dtSec) {
      float dt = Mth.clamp(dtSec, 0.0F, 0.08F);
      if (dt <= 0.0F) {
         return;
      }

      // 1. SA 空间破碎拓扑分区推进（结束刹那数学严格归零）
      if (this.partition.active) {
         if (this.partition.closing) {
            this.partition.closeElapsedSec += dt;
            float dur = this.partition.reverseClosing ? REVERSE_CLOSE_SEC : SOFT_CLOSE_SEC;
            float u = Mth.clamp(this.partition.closeElapsedSec / dur, 0.0F, 1.0F);
            float ease = 1.0F - (u * u * (3.0F - 2.0F * u));
            this.partition.plateSplitMix = this.partition.closeStartMix * ease;
            this.partition.seamGlow = ease * 0.72F;
            this.partition.snapFlash = 0.0F;
            if (u >= 1.0F) {
               this.partition.clear();
            }
         } else {
            this.partition.elapsedSec += dt;
            float u = Mth.clamp(this.partition.elapsedSec / PARTITION_TOTAL_SEC, 0.0F, 1.0F);
            this.applyPartitionPhaseAt(u);
            if (u >= 1.0F) {
               this.partition.clear();
            }
         }
         if (this.partition.active) {
            float m = this.partition.plateSplitMix;
            for (int s = 0; s < MAX_SECTORS; s++) {
               this.partition.curOffX[s] = this.partition.baseOffX[s] * m;
               this.partition.curOffY[s] = this.partition.baseOffY[s] * m;
               this.partition.curRotRad[s] = this.partition.baseRotRad[s] * m;
            }
         }
      }

      // 2. SE 3 局部过去时窗 Ψ-0k 推进
      for (int i = 0; i < MAX_TIME_WINDOWS; i++) {
         TimeWindow tw = this.timeWindows[i];
         if (!tw.active) {
            continue;
         }
         tw.birthAgeSec += dt;
         if (tw.portalFlarePulse > 0.001F) {
            tw.portalFlarePulse *= (float)Math.exp(-dt * 2.1);
            if (tw.portalFlarePulse < 0.002F) {
               tw.portalFlarePulse = 0.0F;
            }
         }
         if (tw.closing) {
            tw.closeElapsedSec += dt;
            float dur = tw.reverseClosing ? REVERSE_CLOSE_SEC : SOFT_CLOSE_SEC;
            float u = Mth.clamp(tw.closeElapsedSec / dur, 0.0F, 1.0F);
            tw.weight = tw.closeStartWeight * (1.0F - u * u * (3.0F - 2.0F * u));
            if (u >= 1.0F) {
               tw.clear();
            }
         } else {
            float u = Mth.clamp(tw.birthAgeSec / WIN_BIRTH_SEC, 0.0F, 1.0F);
            tw.weight = u * u * (3.0F - 2.0F * u);
         }
      }

      // 3. SE 5 幻影审判 48 枚飞刃推进
      if (this.phantomVolley.active) {
         this.phantomVolley.elapsedSec += dt;
         this.updatePhantomBladesAt(this.phantomVolley.elapsedSec);
         if (this.phantomVolley.elapsedSec >= PHANTOM_TOTAL_SEC) {
            this.phantomVolley.clear();
         }
      }

      // 4. SE 6 虚无权域局部球壳 ∅-01 推进
      if (this.voidZone.active) {
         this.voidZone.birthAgeSec += dt;
         float moveK = 1.0F - (float)Math.exp(-dt * 8.0);
         this.voidZone.cx = Mth.lerp(moveK, this.voidZone.cx, this.voidZone.targetCx);
         this.voidZone.cy = Mth.lerp(moveK, this.voidZone.cy, this.voidZone.targetCy);
         if (this.voidZone.pulseGlow > 0.001F) {
            this.voidZone.pulseGlow *= (float)Math.exp(-dt * 3.2);
            if (this.voidZone.pulseGlow < 0.002F) {
               this.voidZone.pulseGlow = 0.0F;
            }
         }
         if (this.voidZone.closing) {
            this.voidZone.closeElapsedSec += dt;
            float dur = this.voidZone.reverseClosing ? REVERSE_CLOSE_SEC : SOFT_CLOSE_SEC;
            float u = Mth.clamp(this.voidZone.closeElapsedSec / dur, 0.0F, 1.0F);
            float ease = 1.0F - (u * u * (3.0F - 2.0F * u));
            this.voidZone.weight = this.voidZone.closeStartWeight * ease;
            this.voidZone.curRadiusNorm = this.voidZone.radiusNorm * (0.24F + 0.76F * ease);
            if (u >= 1.0F) {
               this.voidZone.clear();
            }
         } else {
            float u = Mth.clamp(this.voidZone.birthAgeSec / ZONE_BIRTH_SEC, 0.0F, 1.0F);
            float ease = u * u * (3.0F - 2.0F * u);
            this.voidZone.weight = ease;
            this.voidZone.curRadiusNorm = this.voidZone.radiusNorm * (0.18F + 0.82F * ease);
         }
      }

      // 5. 归墟多裂口黑金锁链与六律共鸣平滑包络
      if (this.echoChainElapsedSec < this.echoChainDurationSec) {
         this.echoChainElapsedSec += dt;
      }
      float targetHarmonic = this.allSixLawsResonated ? 1.0F : 0.0F;
      float hk = 1.0F - (float)Math.exp(-dt * 4.5);
      this.harmonicRevealBlend = Mth.lerp(hk, this.harmonicRevealBlend, targetHarmonic);
      if (Math.abs(this.harmonicRevealBlend - targetHarmonic) < 0.003F) {
         this.harmonicRevealBlend = targetHarmonic;
      }
   }

   /** 供 {@link TerminusShardField} 查询单碎镜在 SA 拓扑分区期间的板块刚体平移与微旋。 */
   public void sampleShardPartitionOffset(
      float shardGuiX,
      float shardGuiY,
      float bhCenterX,
      float bhCenterY,
      float clusterR,
      float visAlpha,
      float[] outGuiXYRot
   ) {
      outGuiXYRot[0] = 0.0F;
      outGuiXYRot[1] = 0.0F;
      outGuiXYRot[2] = 0.0F;
      if (!this.partition.active || this.partition.plateSplitMix <= 0.002F || visAlpha <= 0.01F || clusterR <= 8.0F) {
         return;
      }
      float nx = (shardGuiX - bhCenterX) / clusterR;
      float ny = -(shardGuiY - bhCenterY) / clusterR;
      int sec = this.partition.classifySector(nx, ny);
      outGuiXYRot[0] = this.partition.curOffX[sec] * clusterR * visAlpha;
      outGuiXYRot[1] = -this.partition.curOffY[sec] * clusterR * visAlpha;
      outGuiXYRot[2] = this.partition.curRotRad[sec] * visAlpha;
   }

   /** 填充 4 元 {@code VoidZoneMeta} Uniform（{@code xy=centerNorm, z=curRadiusNorm, w=effectiveMix}）。 */
   public void fillVoidZoneUniform(float fieldVisAlpha, float[] out4) {
      if (!this.voidZone.active || this.voidZone.weight <= 0.002F || fieldVisAlpha <= 0.002F) {
         out4[0] = 0.0F;
         out4[1] = 0.0F;
         out4[2] = 0.0F;
         out4[3] = 0.0F;
         return;
      }
      out4[0] = this.voidZone.cx;
      out4[1] = this.voidZone.cy;
      out4[2] = this.voidZone.curRadiusNorm;
      out4[3] = Mth.clamp(this.voidZone.weight * fieldVisAlpha, 0.0F, 1.0F);
   }

   /** 填充物理像素坐标 {@code VoidZonePx} Uniform（GL Y-up，供全 6 组核心着色器 1:1 共用）。 */
   public void fillVoidZonePxUniform(
      float bhCxFb,
      float bhCyFb,
      float rPxX,
      float rPxY,
      float fieldVisAlpha,
      float[] out4
   ) {
      if (!this.voidZone.active || this.voidZone.weight <= 0.002F || fieldVisAlpha <= 0.002F || this.voidZone.curRadiusNorm <= 0.01F) {
         out4[0] = 0.0F;
         out4[1] = 0.0F;
         out4[2] = 0.0F;
         out4[3] = 0.0F;
         return;
      }
      out4[0] = bhCxFb + this.voidZone.cx * rPxX;
      out4[1] = bhCyFb + this.voidZone.cy * rPxY;
      out4[2] = this.voidZone.curRadiusNorm * Math.min(rPxX, rPxY);
      out4[3] = Mth.clamp(this.voidZone.weight * fieldVisAlpha, 0.0F, 1.0F);
   }

   @Nullable
   public TimeWindow findTimeWindowById(int id) {
      if (id <= 0) {
         return null;
      }
      for (int i = 0; i < MAX_TIME_WINDOWS; i++) {
         if (this.timeWindows[i].active && this.timeWindows[i].id == id) {
            return this.timeWindows[i];
         }
      }
      return null;
   }

   /** 查询当前场上是否存在任意满足某法则共振前提的结构，用于生成上下文无框悬停联动微注。 */
   @Nullable
   public String resolveContextualWhisperKey(TerminusTooltipShowcaseController.LawType law, TerminusCausalField causal) {
      if (law == null || law == TerminusTooltipShowcaseController.LawType.NONE) {
         return null;
      }
      return switch (law) {
         case SPATIAL_FRACTURE -> causal.liveCutCount() > 0
            ? "item.annihilationblade.terminus.res.whisper.sa_ready"
            : "item.annihilationblade.terminus.res.whisper.sa_idle";
         case DANKONG -> causal.liveVortexCount() > 0
            ? "item.annihilationblade.terminus.res.whisper.dankong_bend"
            : null;
         case WORLD_RIFT -> causal.liveCutCount() > 0
            ? "item.annihilationblade.terminus.res.whisper.rift_anchor"
            : null;
         case CAUSALITY_COLLAPSE -> "item.annihilationblade.terminus.res.whisper.causality_window";
         case TERMINUS_ECHO -> (this.liveTimeWindowCount() > 0 || causal.liveCutCount() > 0)
            ? "item.annihilationblade.terminus.res.whisper.echo_chain"
            : null;
         case PHANTOM_JUDGEMENT -> this.liveTimeWindowCount() > 0
            ? "item.annihilationblade.terminus.res.whisper.phantom_portal"
            : "item.annihilationblade.terminus.res.whisper.phantom_ring";
         case VOID_DOMINION -> "item.annihilationblade.terminus.res.whisper.void_zone";
         default -> null;
      };
   }

   // ===================== 确定性调试预览场景构建（供 /terminus debug 与离屏审片使用） =====================

   public void populateDebugFracture(TerminusCausalField causal, float cycleU) {
      causal.populateDebugCutThenRift();
      this.commitSpatialFracture(causal, -0.55F, 0.45F, 0.78F, 0.625F);
      float u = Mth.clamp(cycleU, 0.0F, 0.999F);
      this.partition.elapsedSec = u * PARTITION_TOTAL_SEC;
      this.applyPartitionPhaseAt(u);
      float m = this.partition.plateSplitMix;
      for (int s = 0; s < MAX_SECTORS; s++) {
         this.partition.curOffX[s] = this.partition.baseOffX[s] * m;
         this.partition.curOffY[s] = this.partition.baseOffY[s] * m;
         this.partition.curRotRad[s] = this.partition.baseRotRad[s] * m;
      }
   }

   /** 判断当前指定法则是否已由 T1.6-D/F 真空间共振管线接管，供 Pass Z4 协同退让禁止旧 2D 特效盖花。 */
   public boolean shouldYieldLegacyLawPost(TerminusTooltipShowcaseController.LawType law, TerminusCausalField causal) {
      if (law == null) {
         return false;
      }
      return switch (law) {
         case SPATIAL_FRACTURE -> this.partition.active;
         case CAUSALITY_COLLAPSE -> this.activeTimeWindowCount() > 0;
         case TERMINUS_ECHO -> this.echoChainMix() > 0.005F || TerminusCausalHistory.INSTANCE.isRewinding() || causal.liveCutCount() > 0;
         case PHANTOM_JUDGEMENT -> this.phantomVolley.active && this.phantomVolley.bladeCount > 0;
         case VOID_DOMINION -> this.hasActiveVoidZone();
         default -> false;
      };
   }

   public void populateDebugTimePhantom(TerminusCausalField causal, TerminusShardField shards, TerminusCausalHistory history, float cycleU) {
      boolean alreadySetup = this.activeTimeWindowCount() > 0 && this.phantomVolley.active
         && this.phantomVolley.emergedFromTimeWindow && !this.hasActiveVoidZone() && !this.allSixLawsResonated;
      if (!alreadySetup) {
         causal.populateDebugCutThenRift();
         this.resetSessionImmediate();
         this.commitCausalityCollapse(causal, shards, history, 0.72F, 0.48F, -0.78F, -0.625F);
         this.forceFullBirthWeights();
         this.commitPhantomJudgement(causal, shards, -0.65F, -0.30F);
      }
      float t = Mth.clamp(cycleU, 0.05F, 0.95F) * PHANTOM_TOTAL_SEC;
      this.phantomVolley.elapsedSec = t;
      this.updatePhantomBladesAt(t);
      if (this.timeWindows[0].active) {
         this.timeWindows[0].portalFlarePulse = 0.85F;
      }
   }

   public void populateDebugVoidZone(TerminusCausalField causal, TerminusShardField shards, TerminusCausalHistory history, float cycleU) {
      boolean alreadySetup = this.activeTimeWindowCount() > 0 && this.phantomVolley.active
         && this.hasActiveVoidZone() && !this.allSixLawsResonated;
      if (!alreadySetup) {
         causal.populateDebugCutThenRift();
         this.resetSessionImmediate();
         this.commitCausalityCollapse(causal, shards, history, 0.72F, 0.48F, -0.78F, -0.625F);
         this.commitPhantomJudgement(causal, shards, -0.65F, -0.30F);
         this.commitVoidDominion(causal, -0.68F, -0.18F, 0.92F, 0.28F);
         this.forceFullBirthWeights();
      }
      float t = Mth.clamp(cycleU, 0.05F, 0.95F) * PHANTOM_TOTAL_SEC;
      this.phantomVolley.elapsedSec = t;
      this.updatePhantomBladesAt(t);
      if (this.timeWindows[0].active) {
         this.timeWindows[0].portalFlarePulse = 0.75F;
      }
   }

   public void populateDebugEchoChain(TerminusCausalField causal, TerminusShardField shards, TerminusCausalHistory history, float cycleU) {
      boolean alreadySetup = this.activeTimeWindowCount() > 0 && !this.phantomVolley.active
         && !this.hasActiveVoidZone() && this.echoChainElapsedSec < this.echoChainDurationSec + 1.0F;
      if (!alreadySetup) {
         causal.populateDebugCutThenRift();
         this.resetSessionImmediate();
         this.commitCausalityCollapse(causal, shards, history, 0.72F, 0.48F, -0.78F, -0.625F);
         this.forceFullBirthWeights();
         this.triggerEchoCausalChainIfResonant(causal, 0.0F, 0.0F);
      }
      this.echoChainElapsedSec = Mth.clamp(cycleU, 0.08F, 0.85F) * this.echoChainDurationSec;
   }

   public void populateDebugHarmonic(TerminusCausalField causal, TerminusShardField shards, TerminusCausalHistory history, float cycleU) {
      boolean alreadySetup = this.allSixLawsResonated && this.activeTimeWindowCount() > 0
         && this.phantomVolley.active && this.hasActiveVoidZone();
      if (!alreadySetup) {
         causal.populateDebugCutThenRift();
         this.resetSessionImmediate();
         this.commitCausalityCollapse(causal, shards, history, 0.72F, 0.48F, -0.78F, -0.625F);
         this.commitPhantomJudgement(causal, shards, -0.65F, -0.30F);
         this.commitVoidDominion(causal, -0.68F, -0.18F, 0.92F, 0.28F);
         this.forceFullBirthWeights();
         this.swallowedSeMask = 0x3F;
         this.allSixLawsResonated = true;
         this.harmonicRevealBlend = 1.0F;
         this.pendingHarmonicBurst = false;
      }
      float t = Mth.clamp(cycleU, 0.05F, 0.95F) * PHANTOM_TOTAL_SEC;
      this.phantomVolley.elapsedSec = t;
      this.updatePhantomBladesAt(t);
      if (this.timeWindows[0].active) {
         this.timeWindows[0].portalFlarePulse = 0.75F;
      }
   }

   public void forceFullBirthWeights() {
      for (int i = 0; i < MAX_TIME_WINDOWS; i++) {
         TimeWindow tw = this.timeWindows[i];
         if (tw.active && !tw.closing) {
            tw.weight = 1.0F;
            tw.birthAgeSec = 2.0F;
         }
      }
      if (this.voidZone.active && !this.voidZone.closing) {
         this.voidZone.weight = 1.0F;
         this.voidZone.birthAgeSec = 2.0F;
         this.voidZone.curRadiusNorm = this.voidZone.radiusNorm;
      }
   }

   public String statusTag() {
      return "part=" + (this.partition.active ? String.format(java.util.Locale.ROOT, "%.2f", this.partition.plateSplitMix) : "off")
         + ",wins=" + this.liveTimeWindowCount() + "/" + MAX_TIME_WINDOWS
         + ",phantom=" + (this.phantomVolley.active ? (this.phantomVolley.emergedFromTimeWindow ? "PORTAL" : "RING") : "off")
         + ",zone=" + (this.hasActiveVoidZone() ? "ON" : "off")
         + ",harm=" + this.swallowedSeCount() + "/6";
   }

   // ===================== 内部数学求解 =====================

   private void applyPartitionPhaseAt(float u) {
      // 0..0.34 裂界张开 -> 0.34..0.74 板块错位悬浮 -> 0.74..1.00 严格回弹归零 + 0.94 合缝闪光
      float splitUp = TerminusTooltipProjection.smoothstep(0.10F, 0.38F, u);
      float splitDown = 1.0F - TerminusTooltipProjection.smoothstep(0.72F, 0.97F, u);
      this.partition.plateSplitMix = (u >= 0.985F) ? 0.0F : (splitUp * splitDown);
      this.partition.seamGlow = TerminusTooltipProjection.smoothstep(0.02F, 0.16F, u)
         * (1.0F - TerminusTooltipProjection.smoothstep(0.92F, 1.0F, u));
      this.partition.snapFlash = (float)Math.exp(-Math.pow((u - 0.94F) / 0.032F, 2.0));
   }

   private void updatePhantomBladesAt(float elapsed) {
      for (int i = 0; i < this.phantomVolley.bladeCount; i++) {
         PhantomBlade b = this.phantomVolley.blades[i];
         if (!b.active) {
            continue;
         }
         float localT = (elapsed - b.delaySec) / Math.max(0.25F, b.durationSec);
         if (localT <= 0.0F || localT >= 1.0F) {
            b.alpha = 0.0F;
            b.trailCount = 0;
            continue;
         }
         // 破门加速后段高速穿刺曲线 + 真 3D 纵深插值与滚转自旋
         float u = localT * localT * (2.2F - 1.2F * localT);
         b.progress = u;
         b.curNormX = evalCubic(b.p0x, b.p1x, b.p2x, b.p3x, u);
         b.curNormY = evalCubic(b.p0y, b.p1y, b.p2y, b.p3y, u);
         b.curDepthZ = Mth.clamp(evalCubic(b.p0z, b.p1z, b.p2z, b.p3z, u), -1.0F, 1.0F);
         b.rollPhaseRad = (i * 1.17F) + elapsed * b.rollSpeedRad;

         float tx = evalCubicDeriv(b.p0x, b.p1x, b.p2x, b.p3x, u);
         float ty = evalCubicDeriv(b.p0y, b.p1y, b.p2y, b.p3y, u);
         float tLen = Mth.sqrt(tx * tx + ty * ty);
         if (tLen > 1.0E-4F) {
            b.dirNormX = tx / tLen;
            b.dirNormY = ty / tLen;
         }
         b.alpha = TerminusTooltipProjection.smoothstep(0.0F, 0.12F, localT)
            * (1.0F - TerminusTooltipProjection.smoothstep(0.76F, 1.0F, localT));

         b.trailCount = PHANTOM_TRAIL_SAMPLES;
         float trailSpan = 0.25F;
         for (int k = 0; k < PHANTOM_TRAIL_SAMPLES; k++) {
            float frac = (float)k / (float)(PHANTOM_TRAIL_SAMPLES - 1);
            float su = Math.max(0.0F, u - frac * trailSpan);
            b.trailNormX[k] = evalCubic(b.p0x, b.p1x, b.p2x, b.p3x, su);
            b.trailNormY[k] = evalCubic(b.p0y, b.p1y, b.p2y, b.p3y, su);
         }
      }
   }

   private void captureFrozenPastShards(TimeWindow slot, TerminusShardField shards, TerminusCausalHistory history) {
      slot.frozenShardCount = 0;
      float bhCx = shards.centerX();
      float bhCy = shards.centerY();
      float clusterR = Math.max(shards.clusterRadius(), 48.0F);
      float winGuiX = bhCx + slot.cx * clusterR;
      float winGuiY = bhCy - slot.cy * clusterR;
      int limit = Math.min(shards.coreCount() + shards.loreCount(), TerminusCausalHistory.MAX_TRACKED_SHARDS);

      float maxDelta = 0.0F;
      for (int i = 0; i < limit && slot.frozenShardCount < MAX_FROZEN_SHARDS_PER_WIN; i++) {
         TerminusShardField.Shard s = shards.shardAt(i);
         if (!s.active || s.role == TerminusShardField.CoreRole.TITLE || s.vertexCount < 3) {
            continue;
         }
         float dx = s.curX - winGuiX;
         float dy = s.curY - winGuiY;
         float dist = Mth.sqrt(dx * dx + dy * dy);
         if (dist > clusterR * 1.18F) {
            continue;
         }
         boolean gotPast = history.samplePastPose(i, 0.90F, this.pastSampleScratch);
         FrozenPastShard dst = slot.frozenShards[slot.frozenShardCount++];
         dst.active = true;
         dst.shardSlot = i;
         if (gotPast) {
            dst.pastOffGuiX = this.pastSampleScratch.curOffX;
            dst.pastOffGuiY = this.pastSampleScratch.curOffY;
            dst.pastRotRad = this.pastSampleScratch.curRotRad;
            dst.timeDeltaSec = this.pastSampleScratch.deltaSec;
            // 若玩家此前静置未移动，按当前真实极角（修复拖离初位后极角错位 Bug！）引入克制轨道回溯微偏
            float curOffX = s.curX - bhCx;
            float curOffY = s.curY - bhCy;
            float diffSq = (dst.pastOffGuiX - curOffX) * (dst.pastOffGuiX - curOffX)
               + (dst.pastOffGuiY - curOffY) * (dst.pastOffGuiY - curOffY);
            if (diffSq < 36.0F) {
               float liveAng = (float)Math.atan2(-curOffY, curOffX);
               float retroAng = liveAng - 0.16F;
               float curR = Mth.sqrt(curOffX * curOffX + curOffY * curOffY);
               dst.pastOffGuiX = Mth.cos(retroAng) * curR;
               dst.pastOffGuiY = -Mth.sin(retroAng) * curR;
               dst.pastRotRad = s.curRotRad - 0.12F;
               float midAng = liveAng - 0.08F;
               dst.midOffGuiX = Mth.cos(midAng) * curR;
               dst.midOffGuiY = -Mth.sin(midAng) * curR;
               dst.midRotRad = s.curRotRad - 0.06F;
            } else if (history.samplePastPose(i, 0.45F, this.pastSampleScratch)) {
               dst.midOffGuiX = this.pastSampleScratch.curOffX;
               dst.midOffGuiY = this.pastSampleScratch.curOffY;
               dst.midRotRad = this.pastSampleScratch.curRotRad;
            } else {
               dst.midOffGuiX = (dst.pastOffGuiX + curOffX) * 0.5F;
               dst.midOffGuiY = (dst.pastOffGuiY + curOffY) * 0.5F;
               dst.midRotRad = (dst.pastRotRad + s.curRotRad) * 0.5F;
            }
         } else {
            float curOffX = s.curX - bhCx;
            float curOffY = s.curY - bhCy;
            float liveAng = (float)Math.atan2(-curOffY, curOffX);
            float curR = Mth.sqrt(curOffX * curOffX + curOffY * curOffY);
            float retroAng = liveAng - 0.17F;
            float midAng = liveAng - 0.085F;
            dst.pastOffGuiX = Mth.cos(retroAng) * curR;
            dst.pastOffGuiY = -Mth.sin(retroAng) * curR;
            dst.pastRotRad = s.curRotRad - 0.13F;
            dst.midOffGuiX = Mth.cos(midAng) * curR;
            dst.midOffGuiY = -Mth.sin(midAng) * curR;
            dst.midRotRad = s.curRotRad - 0.065F;
            dst.timeDeltaSec = 0.90F;
         }
         if (dst.timeDeltaSec > maxDelta) {
            maxDelta = dst.timeDeltaSec;
         }
      }
      if (maxDelta > 0.05F) {
         slot.capturedDeltaSec = maxDelta;
      }
   }

   private TimeWindow allocateTimeWindowSlot() {
      for (int i = 0; i < MAX_TIME_WINDOWS; i++) {
         if (!this.timeWindows[i].active) {
            return this.timeWindows[i];
         }
      }
      TimeWindow bestClosing = null;
      float lowestW = Float.MAX_VALUE;
      for (int i = 0; i < MAX_TIME_WINDOWS; i++) {
         if (this.timeWindows[i].closing && this.timeWindows[i].weight < lowestW) {
            lowestW = this.timeWindows[i].weight;
            bestClosing = this.timeWindows[i];
         }
      }
      if (bestClosing != null) {
         return bestClosing;
      }
      return this.timeWindows[0].sequenceOrder <= this.timeWindows[1].sequenceOrder
         ? this.timeWindows[0]
         : this.timeWindows[1];
   }

   /** 与 GLSL 严格同构的 16 段二次贝塞尔有符号侧向判定（+1/-1）。 */
   public static float evalBezierSignedSide(
      float px, float py,
      float p0x, float p0y,
      float pcx, float pcy,
      float p1x, float p1y
   ) {
      float minD2 = Float.MAX_VALUE;
      float bestSide = 1.0F;
      float prevX = p0x;
      float prevY = p0y;
      for (int s = 1; s <= 16; s++) {
         float u1 = s * 0.0625F;
         float omt = 1.0F - u1;
         float curX = omt * omt * p0x + 2.0F * omt * u1 * pcx + u1 * u1 * p1x;
         float curY = omt * omt * p0y + 2.0F * omt * u1 * pcy + u1 * u1 * p1y;
         float bax = curX - prevX;
         float bay = curY - prevY;
         float pax = px - prevX;
         float pay = py - prevY;
         float baLen2 = Math.max(bax * bax + bay * bay, 1.0E-6F);
         float h = Mth.clamp((pax * bax + pay * bay) / baLen2, 0.0F, 1.0F);
         float dx = pax - bax * h;
         float dy = pay - bay * h;
         float d2 = dx * dx + dy * dy;
         if (d2 < minD2) {
            minD2 = d2;
            bestSide = (bax * pay - bay * pax) >= 0.0F ? 1.0F : -1.0F;
         }
         prevX = curX;
         prevY = curY;
      }
      return bestSide;
   }

   private static float evalCubic(float p0, float p1, float p2, float p3, float t) {
      float omt = 1.0F - t;
      return omt * omt * omt * p0
         + 3.0F * omt * omt * t * p1
         + 3.0F * omt * t * t * p2
         + t * t * t * p3;
   }

   private static float evalCubicDeriv(float p0, float p1, float p2, float p3, float t) {
      float omt = 1.0F - t;
      return 3.0F * omt * omt * (p1 - p0)
         + 6.0F * omt * t * (p2 - p1)
         + 3.0F * t * t * (p3 - p2);
   }
}
