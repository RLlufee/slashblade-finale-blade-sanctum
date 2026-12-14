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

   private final TerminusResonanceSolver solver = new TerminusResonanceSolver();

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
      return this.solver.buildSpatialPartition(this.partition, causal, this.allSixLawsResonated, dirNormX, dirNormY);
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
      TimeWindow slot = this.allocateTimeWindowSlot();
      TimeWindowCommitResult res = this.solver.buildTimeWindow(
         slot, this.timeWindows, this.nextWindowDisplayIndex++,
         causal, shards, history, entryNormX, entryNormY, dirNormX, dirNormY
      );
      this.pendingPastSnapshotCapture = true;
      return res;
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
      return this.solver.buildPhantomVolley(this.phantomVolley, this.timeWindows, entryNormX, entryNormY);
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
      boolean validEntry = Float.isFinite(entryNormX) && Float.isFinite(entryNormY)
         && Mth.sqrt(entryNormX * entryNormX + entryNormY * entryNormY) > 0.12F;
      float ang = validEntry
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
      this.solver.tickEntities(
         dt, this.partition, this.timeWindows, this.phantomVolley, this.voidZone,
         WIN_BIRTH_SEC, ZONE_BIRTH_SEC, SOFT_CLOSE_SEC, REVERSE_CLOSE_SEC
      );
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
      this.solver.populateDebugFracture(this, causal, cycleU);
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
      this.solver.populateDebugTimePhantom(this, causal, shards, history, cycleU);
   }

   public void populateDebugVoidZone(TerminusCausalField causal, TerminusShardField shards, TerminusCausalHistory history, float cycleU) {
      this.solver.populateDebugVoidZone(this, causal, shards, history, cycleU);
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

   // ===================== 内部数学求解（委托至 TerminusResonanceSolver） =====================

   private void updatePhantomBladesAt(float elapsed) {
      this.solver.updatePhantomBladesAt(this.phantomVolley, elapsed);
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
      return TerminusResonanceSolver.evalBezierSignedSide(px, py, p0x, p0y, pcx, pcy, p1x, p1y);
   }
}
