package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中终焉 6.0 · T1.6-E 蓝图结构解析与单线因果溯源中枢（0-GC 状态机）。
 * <p>
 * 负责将 T1.6-D 留下的持久空间干涉（断口 {@code Δ-0k} 与涡眼 {@code Ω-0k}）在蓝图态下解析为可追溯工程结构：
 * <ol>
 *   <li><b>1:1 像素级投影与无重叠锚点求解</b>：复用 {@link TerminusTooltipProjection} 将全部活跃断口/涡眼投影至屏幕，
 *       多候选点择优摆放编号微标，严格避开黑心、核心碎镜与屏幕边界；</li>
 *   <li><b>礼让式分层命中</b>：永远礼让标题按钮与全部可交互碎镜，仅在蓝图视觉激活、非观星、非闭幕且未悬停碎镜时，
 *       精确检测编号微标热区、涡眼圆盘与 16 段二次贝塞尔断口带；支持悬停实时溯源与单击轻锁聚焦；</li>
 *   <li><b>单线血缘聚焦 + 其他读数退让</b>：聚焦某道断口/涡眼时，只点亮其直接血缘对象与 1~2 枚直接相关 SE，
 *       其余无关断口、涡眼与碎镜读数平滑退暗，杜绝“六条引线占满画面”；</li>
 *   <li><b>3D 刀身×刀鞘测绘对齐</b>：实时平滑输出刀体分解目标方位与弯折角，悬停哪道断口就指向哪道断口。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusBlueprintInspector {
   public static final TerminusBlueprintInspector INSTANCE = new TerminusBlueprintInspector();

   public static final float CUT_HIT_HALF_WIDTH_GUI_PX = 9.5F;
   public static final float LABEL_HIT_HALF_W_GUI_PX = 20.0F;
   public static final float LABEL_HIT_HALF_H_GUI_PX = 8.0F;

   public enum FocusKind {
      NONE,
      CUT,
      VORTEX,
      TIME_WINDOW,
      VOID_ZONE
   }

   /** 单道断口在当前帧的 GUI 空间锚点与可追溯编号定位（0-GC）。 */
   public static final class CutScreenNode {
      public boolean active;
      public int slotIndex;
      public int entityId;
      public int displayIndex;
      public int sequenceOrder;
      public float anchorGuiX;
      public float anchorGuiY;
      public float labelGuiX;
      public float labelGuiY;
      public float bendPeakGuiX;
      public float bendPeakGuiY;
      public float bendAngleRad;
      public float bendStrength;
      public float weight;
      public float waveAlpha;
      public int deflectedByVortexId;
      public int capturedByVortexId;
      public boolean isPrimaryFocus;
      public boolean isLinkedHighlight;

      void clear() {
         this.active = false;
         this.slotIndex = -1;
         this.entityId = 0;
         this.displayIndex = 0;
         this.sequenceOrder = 0;
         this.bendAngleRad = 0.0F;
         this.bendStrength = 0.0F;
         this.weight = 0.0F;
         this.waveAlpha = 0.0F;
         this.deflectedByVortexId = 0;
         this.capturedByVortexId = 0;
         this.isPrimaryFocus = false;
         this.isLinkedHighlight = false;
      }
   }

   /** 单座涡眼在当前帧的 GUI 空间锚点与可追溯编号定位（0-GC）。 */
   public static final class VortexScreenNode {
      public boolean active;
      public int slotIndex;
      public int entityId;
      public int displayIndex;
      public int sequenceOrder;
      public float centerGuiX;
      public float centerGuiY;
      public float radiusGuiPx;
      public float anchorGuiX;
      public float anchorGuiY;
      public float labelGuiX;
      public float labelGuiY;
      public float weight;
      public float waveAlpha;
      public int anchoredCutId;
      public int slicedByCutId;
      public boolean isPrimaryFocus;
      public boolean isLinkedHighlight;

      void clear() {
         this.active = false;
         this.slotIndex = -1;
         this.entityId = 0;
         this.displayIndex = 0;
         this.sequenceOrder = 0;
         this.radiusGuiPx = 24.0F;
         this.weight = 0.0F;
         this.waveAlpha = 0.0F;
         this.anchoredCutId = 0;
         this.slicedByCutId = 0;
         this.isPrimaryFocus = false;
         this.isLinkedHighlight = false;
      }
   }

   /** T1.6-F 局部过去时窗（{@code Ψ-0k}）在当前帧的 GUI 锚点与编号节点（0-GC）。 */
   public static final class TimeWindowScreenNode {
      public boolean active;
      public int slotIndex;
      public int entityId;
      public int displayIndex;
      public int sequenceOrder;
      public float centerGuiX;
      public float centerGuiY;
      public float halfLenGuiPx;
      public float halfWidthGuiPx;
      public float angleRad;
      public float anchorGuiX;
      public float anchorGuiY;
      public float labelGuiX;
      public float labelGuiY;
      public float weight;
      public float waveAlpha;
      public float capturedDeltaSec;
      public int linkedCutId;
      public int linkedVortexId;
      public int phantomVolleyCount;
      public boolean isPrimaryFocus;
      public boolean isLinkedHighlight;

      void clear() {
         this.active = false;
         this.slotIndex = -1;
         this.entityId = 0;
         this.displayIndex = 0;
         this.sequenceOrder = 0;
         this.halfLenGuiPx = 36.0F;
         this.halfWidthGuiPx = 16.0F;
         this.angleRad = 0.0F;
         this.weight = 0.0F;
         this.waveAlpha = 0.0F;
         this.capturedDeltaSec = 0.90F;
         this.linkedCutId = 0;
         this.linkedVortexId = 0;
         this.phantomVolleyCount = 0;
         this.isPrimaryFocus = false;
         this.isLinkedHighlight = false;
      }
   }

   /** T1.6-F 虚无权域局部球壳（{@code ∅-01}）在当前帧的 GUI 锚点与编号节点（0-GC）。 */
   public static final class VoidZoneScreenNode {
      public boolean active;
      public int entityId;
      public int displayIndex;
      public int sequenceOrder;
      public float centerGuiX;
      public float centerGuiY;
      public float radiusGuiPx;
      public float anchorGuiX;
      public float anchorGuiY;
      public float labelGuiX;
      public float labelGuiY;
      public float weight;
      public float waveAlpha;
      public boolean isPrimaryFocus;
      public boolean isLinkedHighlight;

      void clear() {
         this.active = false;
         this.entityId = 0;
         this.displayIndex = 0;
         this.sequenceOrder = 0;
         this.radiusGuiPx = 64.0F;
         this.weight = 0.0F;
         this.waveAlpha = 0.0F;
         this.isPrimaryFocus = false;
         this.isLinkedHighlight = false;
      }
   }

   private static final float[] CUT_CANDIDATE_TS = new float[]{0.08F, 0.92F, 0.14F, 0.86F, 0.22F, 0.78F, 0.30F, 0.70F};
   private static final float[] VORTEX_CANDIDATE_ANGS = new float[]{-0.52F, 0.52F, -1.25F, 1.25F, -2.55F, 2.55F, 0.0F, 3.14159F};

   private final CutScreenNode[] cutNodes = new CutScreenNode[TerminusCausalField.MAX_CUT_SCARS];
   private final VortexScreenNode[] vortexNodes = new VortexScreenNode[TerminusCausalField.MAX_RIFT_VORTICES];
   private final TimeWindowScreenNode[] timeWindowNodes = new TimeWindowScreenNode[TerminusResonanceField.MAX_TIME_WINDOWS];
   private final VoidZoneScreenNode voidZoneNode = new VoidZoneScreenNode();
   private int activeCutNodeCount;
   private int activeVortexNodeCount;
   private int activeTimeWindowNodeCount;

   private final float[] tmpBhGui = new float[2];
   private final float[] tmpNorm = new float[2];
   private final float[] tmpGui = new float[2];
   private final float[] tmpPt = new float[2];
   private final float[] tmpTan = new float[2];
   private final float[] tmpProj = new float[3];

   private FocusKind hoveredKind = FocusKind.NONE;
   private int hoveredEntityId;
   private FocusKind pinnedKind = FocusKind.NONE;
   private int pinnedEntityId;
   private FocusKind debugOverrideKind = FocusKind.NONE;
   private int debugOverrideDisplayIndex;

   private FocusKind effectiveKind = FocusKind.NONE;
   private int effectiveEntityId;
   private float focusBlend;
   private float blueprintVisualMix;
   private float blueprintScanEdge;
   private float fieldVisAlpha;
   private float bhGuiCx;
   private float bhGuiCy;
   private float clusterRadius = 120.0F;
   private int lastGuiW = 640;
   private int lastGuiH = 360;

   private boolean highlightDankongSe;
   private boolean highlightWorldRiftSe;
   private boolean highlightCausalitySe;
   private boolean highlightPhantomSe;
   private boolean highlightVoidSe;
   private int highlightedCutMask;
   private int highlightedVortexMask;

   // 3D 蓝图刀身×刀鞘平滑跟踪态
   private float bladeDirAngleRad = (float)Math.atan2(0.4384F, 0.8988F);
   private float bladeBendRad;
   private float bladeAlignBlend;
   private boolean bladeAlignedNow;
   private boolean bladePoseInit;

   private TerminusBlueprintInspector() {
      for (int i = 0; i < this.cutNodes.length; i++) {
         this.cutNodes[i] = new CutScreenNode();
      }
      for (int i = 0; i < this.vortexNodes.length; i++) {
         this.vortexNodes[i] = new VortexScreenNode();
      }
      for (int i = 0; i < this.timeWindowNodes.length; i++) {
         this.timeWindowNodes[i] = new TimeWindowScreenNode();
      }
   }

   /** 重置全部蓝图检视焦点与平滑刀体跟踪态（按 R、按 E 闭幕或会话结束调用）。 */
   public void reset() {
      this.hoveredKind = FocusKind.NONE;
      this.hoveredEntityId = 0;
      this.pinnedKind = FocusKind.NONE;
      this.pinnedEntityId = 0;
      this.effectiveKind = FocusKind.NONE;
      this.effectiveEntityId = 0;
      this.focusBlend = 0.0F;
      this.highlightDankongSe = false;
      this.highlightWorldRiftSe = false;
      this.highlightCausalitySe = false;
      this.highlightPhantomSe = false;
      this.highlightVoidSe = false;
      this.highlightedCutMask = 0;
      this.highlightedVortexMask = 0;
      this.activeCutNodeCount = 0;
      this.activeVortexNodeCount = 0;
      this.activeTimeWindowNodeCount = 0;
      for (int i = 0; i < this.cutNodes.length; i++) {
         this.cutNodes[i].clear();
      }
      for (int i = 0; i < this.vortexNodes.length; i++) {
         this.vortexNodes[i].clear();
      }
      for (int i = 0; i < this.timeWindowNodes.length; i++) {
         this.timeWindowNodes[i].clear();
      }
      this.voidZoneNode.clear();
      this.bladePoseInit = false;
      this.bladeAlignBlend = 0.0F;
      this.bladeAlignedNow = false;
   }

   public void clearPinnedFocus() {
      this.pinnedKind = FocusKind.NONE;
      this.pinnedEntityId = 0;
   }

   public void setDebugFocusOverride(FocusKind kind, int displayIndex) {
      this.debugOverrideKind = kind == null ? FocusKind.NONE : kind;
      this.debugOverrideDisplayIndex = Math.max(0, displayIndex);
   }

   public void clearDebugFocusOverride() {
      this.debugOverrideKind = FocusKind.NONE;
      this.debugOverrideDisplayIndex = 0;
   }

   /**
    * 每帧在碎镜更新与命中注册完毕后执行一次蓝图结构投影、悬停检测、血缘求解与 3D 刀体姿态插值。
    */
   public void update(
      TerminusCausalField causal,
      TerminusShardField shards,
      TerminusStickyTooltipController.FrameInteraction inter,
      int guiWidth,
      int guiHeight,
      float mouseGuiX,
      float mouseGuiY,
      boolean blockedByShardOrButton,
      float dtSec
   ) {
      float dt = Mth.clamp(dtSec, 0.0005F, 0.05F);
      this.lastGuiW = Math.max(2, guiWidth);
      this.lastGuiH = Math.max(2, guiHeight);
      float bpMix = TerminusLiquidGlassPass.INSTANCE.effectiveBlueprintMix(inter.blueprintMix());
      float bpScan = Mth.clamp(inter.blueprintScanEdge(), 0.0F, 1.0F);
      this.blueprintVisualMix = bpMix;
      this.blueprintScanEdge = bpScan;
      this.fieldVisAlpha = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter) * Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);

      float shakeX = Math.abs(inter.shakeOffsetX()) > 0.02F ? inter.shakeOffsetX() : 0.0F;
      float shakeY = Math.abs(inter.shakeOffsetY()) > 0.02F ? inter.shakeOffsetY() : 0.0F;
      TerminusTooltipProjection.evalBlackHoleGuiCenter(
         shards.centerX(), shards.centerY(), this.lastGuiW, this.lastGuiH,
         inter.panelOpacity(), shakeX, shakeY, this.tmpBhGui
      );
      this.bhGuiCx = this.tmpBhGui[0];
      this.bhGuiCy = this.tmpBhGui[1];
      this.clusterRadius = Math.max(48.0F, shards.clusterRadius());

      // 若退出蓝图、进入纯享观星或进入闭幕，平滑撤销焦点并清理锁定
      boolean bpInteractive = bpMix > 0.14F && this.fieldVisAlpha > 0.12F
         && inter.pinned() && !inter.pureGazeActive() && !inter.draggingOrbit()
         && !inter.closing().active() && inter.singularityDismissProgress() <= 0.004F;
      if (bpMix < 0.08F || !inter.pinned()) {
         this.clearPinnedFocus();
      }

      // 1. 投影全部活跃断口与涡眼并择优分配无重叠可追溯编号微标坐标
      this.rebuildScreenNodes(causal, shards, bpMix, bpScan);

      // 校验已锁定目标是否依然存活
      if (this.pinnedKind == FocusKind.CUT && this.findCutNodeById(this.pinnedEntityId) == null) {
         this.clearPinnedFocus();
      } else if (this.pinnedKind == FocusKind.VORTEX && this.findVortexNodeById(this.pinnedEntityId) == null) {
         this.clearPinnedFocus();
      } else if (this.pinnedKind == FocusKind.TIME_WINDOW && this.findTimeWindowNodeById(this.pinnedEntityId) == null) {
         this.clearPinnedFocus();
      } else if (this.pinnedKind == FocusKind.VOID_ZONE && (!this.voidZoneNode.active || this.voidZoneNode.entityId != this.pinnedEntityId)) {
         this.clearPinnedFocus();
      }

      // 2. 精确分层命中检测（永远礼让标题微晶按钮与全部可交互碎镜）
      this.hoveredKind = FocusKind.NONE;
      this.hoveredEntityId = 0;
      if (bpInteractive && !blockedByShardOrButton && shards.physics().draggingShard() == null) {
         this.performSpatialHitTest(causal, mouseGuiX, mouseGuiY);
      }

      // 3. 决策当前生效聚焦目标（调试覆盖 > 实时悬停 > 单击锁定）
      this.effectiveKind = FocusKind.NONE;
      this.effectiveEntityId = 0;
      if (bpMix > 0.12F && this.fieldVisAlpha > 0.08F) {
         if (this.debugOverrideKind != FocusKind.NONE && this.debugOverrideDisplayIndex > 0) {
            if (this.debugOverrideKind == FocusKind.CUT) {
               CutScreenNode cn = this.findCutNodeByDisplayIndex(this.debugOverrideDisplayIndex);
               if (cn != null) {
                  this.effectiveKind = FocusKind.CUT;
                  this.effectiveEntityId = cn.entityId;
               }
            } else if (this.debugOverrideKind == FocusKind.VORTEX) {
               VortexScreenNode vn = this.findVortexNodeByDisplayIndex(this.debugOverrideDisplayIndex);
               if (vn != null) {
                  this.effectiveKind = FocusKind.VORTEX;
                  this.effectiveEntityId = vn.entityId;
               }
            } else if (this.debugOverrideKind == FocusKind.TIME_WINDOW) {
               TimeWindowScreenNode wn = this.findTimeWindowNodeByDisplayIndex(this.debugOverrideDisplayIndex);
               if (wn != null) {
                  this.effectiveKind = FocusKind.TIME_WINDOW;
                  this.effectiveEntityId = wn.entityId;
               }
            } else if (this.debugOverrideKind == FocusKind.VOID_ZONE && this.voidZoneNode.active) {
               this.effectiveKind = FocusKind.VOID_ZONE;
               this.effectiveEntityId = this.voidZoneNode.entityId;
            }
         }
         if (this.effectiveKind == FocusKind.NONE) {
            if (this.hoveredKind != FocusKind.NONE) {
               this.effectiveKind = this.hoveredKind;
               this.effectiveEntityId = this.hoveredEntityId;
            } else if (this.pinnedKind != FocusKind.NONE) {
               this.effectiveKind = this.pinnedKind;
               this.effectiveEntityId = this.pinnedEntityId;
            }
         }
      }

      // 4. 求解单线因果血缘集合（严格限制关联 SE ≤ 2）
      this.solveCausalLineage();

      // 5. 平滑聚焦退让权重与 3D 刀身×刀鞘测绘对齐姿态
      float targetFocus = this.effectiveKind != FocusKind.NONE ? 1.0F : 0.0F;
      float focusK = 1.0F - (float)Math.exp(-dt * (targetFocus > this.focusBlend ? 12.0 : 9.0));
      this.focusBlend = Mth.lerp(focusK, this.focusBlend, targetFocus);
      if (this.focusBlend < 0.003F && targetFocus <= 0.0F) {
         this.focusBlend = 0.0F;
      }

      this.updateBlueprintBladeGuide(causal, dt);
   }

   /**
    * 蓝图态单击（非拖拽、未命中碎镜与按钮）处理：点击断口/涡眼切换轻锁溯源焦点，点击空白取消锁定。
    * 返回 {@code true} 表示本次单击操作了蓝图测绘焦点。
    */
   public boolean handleBlueprintClick(float mouseGuiX, float mouseGuiY) {
      if (this.blueprintVisualMix <= 0.14F || this.fieldVisAlpha <= 0.12F) {
         return false;
      }
      if (this.hoveredKind != FocusKind.NONE && this.hoveredEntityId > 0) {
         if (this.pinnedKind == this.hoveredKind && this.pinnedEntityId == this.hoveredEntityId) {
            this.clearPinnedFocus();
         } else {
            this.pinnedKind = this.hoveredKind;
            this.pinnedEntityId = this.hoveredEntityId;
         }
         return true;
      }
      if (this.pinnedKind != FocusKind.NONE) {
         this.clearPinnedFocus();
         return true;
      }
      return false;
   }

   /** 返回当前鼠标是否正悬停在某道蓝图断口或涡眼上（不含已锁定态）。 */
   public boolean isHoveringSpatialStructure() {
      return this.hoveredKind != FocusKind.NONE && this.hoveredEntityId > 0;
   }

   public boolean hasActiveFocus() {
      return this.effectiveKind != FocusKind.NONE && this.effectiveEntityId > 0 && this.focusBlend > 0.01F;
   }

   public FocusKind effectiveFocusKind() {
      return this.effectiveKind;
   }

   public int effectiveFocusEntityId() {
      return this.effectiveEntityId;
   }

   public boolean isFocusPinned() {
      return this.pinnedKind != FocusKind.NONE && this.pinnedEntityId == this.effectiveEntityId && this.pinnedKind == this.effectiveKind;
   }

   public float focusBlend() {
      return this.focusBlend;
   }

   public float blueprintVisualMix() {
      return this.blueprintVisualMix;
   }

   public float blueprintScanEdge() {
      return this.blueprintScanEdge;
   }

   public float fieldVisAlpha() {
      return this.fieldVisAlpha;
   }

   public float bhGuiCx() {
      return this.bhGuiCx;
   }

   public float bhGuiCy() {
      return this.bhGuiCy;
   }

   public float clusterRadius() {
      return this.clusterRadius;
   }

   public int activeCutNodeCount() {
      return this.activeCutNodeCount;
   }

   public CutScreenNode cutNodeAt(int index) {
      return this.cutNodes[index];
   }

   public int activeVortexNodeCount() {
      return this.activeVortexNodeCount;
   }

   public VortexScreenNode vortexNodeAt(int index) {
      return this.vortexNodes[index];
   }

   public int activeTimeWindowNodeCount() {
      return this.activeTimeWindowNodeCount;
   }

   public TimeWindowScreenNode timeWindowNodeAt(int index) {
      return this.timeWindowNodes[index];
   }

   public VoidZoneScreenNode voidZoneNode() {
      return this.voidZoneNode;
   }

   /** 供 {@link TerminusResonanceVfxRenderer} 获取当前蓝图聚焦的打包过去时窗槽位（-1 表示未聚焦时窗）。 */
   public int focusedTimeWindowPackedSlot(TerminusResonanceField res) {
      if (this.focusBlend <= 0.01F || this.effectiveKind != FocusKind.TIME_WINDOW || res == null) {
         return -1;
      }
      int packed = 0;
      for (int i = 0; i < TerminusResonanceField.MAX_TIME_WINDOWS; i++) {
         TerminusResonanceField.TimeWindow tw = res.timeWindowAt(i);
         if (!tw.active || tw.weight <= 0.002F) {
            continue;
         }
         if (tw.id == this.effectiveEntityId) {
            return packed;
         }
         packed++;
      }
      return -1;
   }

   public boolean isSeLawHighlighted(TerminusTooltipShowcaseController.LawType lawType) {
      if (this.effectiveKind == FocusKind.NONE || lawType == null) {
         return false;
      }
      return (lawType == TerminusTooltipShowcaseController.LawType.DANKONG && this.highlightDankongSe)
         || (lawType == TerminusTooltipShowcaseController.LawType.WORLD_RIFT && this.highlightWorldRiftSe)
         || (lawType == TerminusTooltipShowcaseController.LawType.CAUSALITY_COLLAPSE && this.highlightCausalitySe)
         || (lawType == TerminusTooltipShowcaseController.LawType.PHANTOM_JUDGEMENT && this.highlightPhantomSe)
         || (lawType == TerminusTooltipShowcaseController.LawType.VOID_DOMINION && this.highlightVoidSe);
   }

   /**
    * 计算蓝图溯源焦点期间对任意碎镜的平滑退让透明度系数（1.0=满亮，约 0.24~0.34=优雅退入暗景深）。
    * 物理位置、速度、拖拽与身份 100% 不受影响。
    */
   public float shardReadoutAlphaMul(TerminusShardField.Shard s) {
      if (this.focusBlend <= 0.002F || this.blueprintVisualMix <= 0.05F || s == null) {
         return 1.0F;
      }
      float w = this.focusBlend * Mth.clamp((this.blueprintVisualMix - 0.05F) / 0.35F, 0.0F, 1.0F);
      if (w <= 0.002F) {
         return 1.0F;
      }
      if (s.dragged) {
         return 1.0F;
      }
      if (s.kind == TerminusShardField.ShardKind.CORE) {
         if (s.role == TerminusShardField.CoreRole.SE && this.isSeLawHighlighted(s.lawType)) {
            return 1.0F;
         }
         if (s.role == TerminusShardField.CoreRole.TITLE) {
            return Mth.lerp(w, 1.0F, 0.72F);
         }
         return Mth.lerp(w, 1.0F, 0.28F);
      }
      if (s.kind == TerminusShardField.ShardKind.LORE) {
         return Mth.lerp(w, 1.0F, 0.22F);
      }
      return Mth.lerp(w, 1.0F, 0.38F);
   }

   /** 供 {@code TerminusCausalVfxRenderer} 填充 GPU {@code FocusCausalMeta}（packed slot 索引 + 位掩码）。 */
   public void fillPackedFocusUniforms(TerminusCausalField causal, float[] outMeta4) {
      outMeta4[0] = -1.0F;
      outMeta4[1] = -1.0F;
      outMeta4[2] = this.focusBlend;
      outMeta4[3] = 0.0F;
      if (this.focusBlend <= 0.002F || this.effectiveKind == FocusKind.NONE) {
         return;
      }

      int packedCutSlot = 0;
      int bitMask = 0;
      for (int i = 0; i < TerminusCausalField.MAX_CUT_SCARS; i++) {
         TerminusCausalField.CutScar c = causal.cutAt(i);
         if (!c.active || c.weight <= 0.002F) {
            continue;
         }
         if (this.effectiveKind == FocusKind.CUT && c.id == this.effectiveEntityId) {
            outMeta4[0] = (float)packedCutSlot;
         }
         if (this.isCutEntityHighlighted(c.id)) {
            bitMask |= (1 << packedCutSlot);
         }
         packedCutSlot++;
      }

      int packedVortexSlot = 0;
      for (int i = 0; i < TerminusCausalField.MAX_RIFT_VORTICES; i++) {
         TerminusCausalField.RiftVortex v = causal.vortexAt(i);
         if (!v.active || v.weight <= 0.002F) {
            continue;
         }
         if (this.effectiveKind == FocusKind.VORTEX && v.id == this.effectiveEntityId) {
            outMeta4[1] = (float)packedVortexSlot;
         }
         if (this.isVortexEntityHighlighted(v.id)) {
            bitMask |= (1 << (4 + packedVortexSlot));
         }
         packedVortexSlot++;
      }
      outMeta4[3] = (float)bitMask;
   }

   /** 输出本帧蓝图 3D 刀身×刀鞘分解视图的平滑测绘姿态引导。 */
   public TerminusTooltipBladeRenderer.BlueprintBladeGuide snapshotBladeGuide() {
      float dx = Mth.cos(this.bladeDirAngleRad);
      float dy = Mth.sin(this.bladeDirAngleRad);
      return new TerminusTooltipBladeRenderer.BlueprintBladeGuide(
         this.bladeAlignedNow && this.bladeAlignBlend > 0.35F,
         dx,
         dy,
         this.bladeBendRad,
         this.focusBlend,
         1.0F
      );
   }

   @Nullable
   public CutScreenNode findCutNodeById(int entityId) {
      if (entityId <= 0) {
         return null;
      }
      for (int i = 0; i < this.activeCutNodeCount; i++) {
         if (this.cutNodes[i].entityId == entityId) {
            return this.cutNodes[i];
         }
      }
      return null;
   }

   @Nullable
   public VortexScreenNode findVortexNodeById(int entityId) {
      if (entityId <= 0) {
         return null;
      }
      for (int i = 0; i < this.activeVortexNodeCount; i++) {
         if (this.vortexNodes[i].entityId == entityId) {
            return this.vortexNodes[i];
         }
      }
      return null;
   }

   @Nullable
   public TimeWindowScreenNode findTimeWindowNodeById(int entityId) {
      if (entityId <= 0) {
         return null;
      }
      for (int i = 0; i < this.activeTimeWindowNodeCount; i++) {
         if (this.timeWindowNodes[i].entityId == entityId) {
            return this.timeWindowNodes[i];
         }
      }
      return null;
   }

   @Nullable
   private TimeWindowScreenNode findTimeWindowNodeByDisplayIndex(int displayIndex) {
      for (int i = 0; i < this.activeTimeWindowNodeCount; i++) {
         if (this.timeWindowNodes[i].displayIndex == displayIndex) {
            return this.timeWindowNodes[i];
         }
      }
      return null;
   }

   @Nullable
   private CutScreenNode findCutNodeByDisplayIndex(int displayIndex) {
      for (int i = 0; i < this.activeCutNodeCount; i++) {
         if (this.cutNodes[i].displayIndex == displayIndex) {
            return this.cutNodes[i];
         }
      }
      return null;
   }

   @Nullable
   private VortexScreenNode findVortexNodeByDisplayIndex(int displayIndex) {
      for (int i = 0; i < this.activeVortexNodeCount; i++) {
         if (this.vortexNodes[i].displayIndex == displayIndex) {
            return this.vortexNodes[i];
         }
      }
      return null;
   }

   private boolean isCutEntityHighlighted(int cutId) {
      for (int i = 0; i < this.activeCutNodeCount; i++) {
         if (this.cutNodes[i].entityId == cutId) {
            return (this.highlightedCutMask & (1 << i)) != 0;
         }
      }
      return false;
   }

   private boolean isVortexEntityHighlighted(int vortexId) {
      for (int i = 0; i < this.activeVortexNodeCount; i++) {
         if (this.vortexNodes[i].entityId == vortexId) {
            return (this.highlightedVortexMask & (1 << i)) != 0;
         }
      }
      return false;
   }

   private void rebuildScreenNodes(TerminusCausalField causal, TerminusShardField shards, float bpMix, float bpScan) {
      this.activeCutNodeCount = 0;
      this.activeVortexNodeCount = 0;
      this.activeTimeWindowNodeCount = 0;
      for (int i = 0; i < this.cutNodes.length; i++) {
         this.cutNodes[i].clear();
      }
      for (int i = 0; i < this.vortexNodes.length; i++) {
         this.vortexNodes[i].clear();
      }
      for (int i = 0; i < this.timeWindowNodes.length; i++) {
         this.timeWindowNodes[i].clear();
      }
      this.voidZoneNode.clear();

      // 先投影全部活跃涡眼
      for (int i = 0; i < TerminusCausalField.MAX_RIFT_VORTICES; i++) {
         TerminusCausalField.RiftVortex v = causal.vortexAt(i);
         if (!v.active || v.weight <= 0.04F) {
            continue;
         }
         VortexScreenNode vn = this.vortexNodes[this.activeVortexNodeCount++];
         vn.active = true;
         vn.slotIndex = i;
         vn.entityId = v.id;
         vn.displayIndex = Math.max(1, v.displayIndex);
         vn.sequenceOrder = v.sequenceOrder;
         vn.weight = v.weight;
         vn.anchoredCutId = v.anchoredCutId;
         vn.slicedByCutId = v.slicedByCutId;
         TerminusTooltipProjection.normToGui(v.cx, v.cy, this.bhGuiCx, this.bhGuiCy, this.clusterRadius, this.tmpGui);
         vn.centerGuiX = this.tmpGui[0];
         vn.centerGuiY = this.tmpGui[1];
         vn.radiusGuiPx = Math.max(20.0F, v.radius * this.clusterRadius);
         this.pickBestVortexLabelPos(vn, shards);
         float uAxis = Mth.clamp(vn.labelGuiX / (float)this.lastGuiW, 0.0F, 1.0F);
         vn.waveAlpha = TerminusTooltipProjection.evalBlueprintWave(uAxis, bpMix, bpScan);
      }

      // 再投影全部活跃断口并避让已有涡眼和核心碎镜
      for (int i = 0; i < TerminusCausalField.MAX_CUT_SCARS; i++) {
         TerminusCausalField.CutScar c = causal.cutAt(i);
         if (!c.active || c.weight <= 0.04F) {
            continue;
         }
         CutScreenNode cn = this.cutNodes[this.activeCutNodeCount++];
         cn.active = true;
         cn.slotIndex = i;
         cn.entityId = c.id;
         cn.displayIndex = Math.max(1, c.displayIndex);
         cn.sequenceOrder = c.sequenceOrder;
         cn.bendAngleRad = c.bendAngleRad;
         cn.bendStrength = c.bendStrength;
         cn.weight = c.weight;
         cn.deflectedByVortexId = c.deflectedByVortexId;
         cn.capturedByVortexId = c.capturedByVortexId;

         c.evalPoint(c.bendT, this.tmpPt);
         TerminusTooltipProjection.normToGui(this.tmpPt[0], this.tmpPt[1], this.bhGuiCx, this.bhGuiCy, this.clusterRadius, this.tmpGui);
         cn.bendPeakGuiX = this.tmpGui[0];
         cn.bendPeakGuiY = this.tmpGui[1];

         this.pickBestCutLabelPos(cn, c, shards);
         float uAxis = Mth.clamp(cn.labelGuiX / (float)this.lastGuiW, 0.0F, 1.0F);
         cn.waveAlpha = TerminusTooltipProjection.evalBlueprintWave(uAxis, bpMix, bpScan);
      }

      // T1.6-F 投影全部活跃局部过去时窗（Ψ-0k）
      TerminusResonanceField res = TerminusResonanceField.INSTANCE;
      for (int i = 0; i < TerminusResonanceField.MAX_TIME_WINDOWS; i++) {
         TerminusResonanceField.TimeWindow tw = res.timeWindowAt(i);
         if (!tw.active || tw.weight <= 0.04F) {
            continue;
         }
         TimeWindowScreenNode wn = this.timeWindowNodes[this.activeTimeWindowNodeCount++];
         wn.active = true;
         wn.slotIndex = i;
         wn.entityId = tw.id;
         wn.displayIndex = Math.max(1, tw.displayIndex);
         wn.sequenceOrder = tw.sequenceOrder;
         wn.weight = tw.weight;
         wn.angleRad = tw.angleRad;
         wn.capturedDeltaSec = tw.capturedDeltaSec;
         wn.linkedCutId = tw.linkedCutId;
         wn.linkedVortexId = tw.linkedVortexId;
         wn.phantomVolleyCount = tw.phantomVolleyCount;
         TerminusTooltipProjection.normToGui(tw.cx, tw.cy, this.bhGuiCx, this.bhGuiCy, this.clusterRadius, this.tmpGui);
         wn.centerGuiX = this.tmpGui[0];
         wn.centerGuiY = this.tmpGui[1];
         wn.halfLenGuiPx = Math.max(18.0F, tw.halfLenNorm * this.clusterRadius);
         wn.halfWidthGuiPx = Math.max(9.0F, tw.halfWidthNorm * this.clusterRadius);
         this.pickBestTimeWindowLabelPos(wn, shards);
         float uAxis = Mth.clamp(wn.labelGuiX / (float)this.lastGuiW, 0.0F, 1.0F);
         wn.waveAlpha = TerminusTooltipProjection.evalBlueprintWave(uAxis, bpMix, bpScan);
      }

      // T1.6-F 投影虚无权域局部球壳（∅-01）
      TerminusResonanceField.VoidZone vz = res.voidZone();
      if (vz.active && vz.weight > 0.04F && vz.curRadiusNorm > 0.04F) {
         this.voidZoneNode.active = true;
         this.voidZoneNode.entityId = vz.id;
         this.voidZoneNode.displayIndex = Math.max(1, vz.displayIndex);
         this.voidZoneNode.sequenceOrder = vz.sequenceOrder;
         this.voidZoneNode.weight = vz.weight;
         TerminusTooltipProjection.normToGui(vz.cx, vz.cy, this.bhGuiCx, this.bhGuiCy, this.clusterRadius, this.tmpGui);
         this.voidZoneNode.centerGuiX = this.tmpGui[0];
         this.voidZoneNode.centerGuiY = this.tmpGui[1];
         this.voidZoneNode.radiusGuiPx = Math.max(24.0F, vz.curRadiusNorm * this.clusterRadius);
         this.pickBestVoidZoneLabelPos(this.voidZoneNode, shards);
         float uAxis = Mth.clamp(this.voidZoneNode.labelGuiX / (float)this.lastGuiW, 0.0F, 1.0F);
         this.voidZoneNode.waveAlpha = TerminusTooltipProjection.evalBlueprintWave(uAxis, bpMix, bpScan);
      }
   }

   private void pickBestTimeWindowLabelPos(TimeWindowScreenNode wn, TerminusShardField shards) {
      float bestCost = Float.MAX_VALUE;
      float outDx = wn.centerGuiX - this.bhGuiCx;
      float outDy = wn.centerGuiY - this.bhGuiCy;
      float outLen = Mth.sqrt(outDx * outDx + outDy * outDy);
      float baseAng = outLen > 4.0F ? (float)Math.atan2(outDy, outDx) : -0.62F;
      float bestAx = wn.centerGuiX + Mth.cos(baseAng) * wn.halfWidthGuiPx;
      float bestAy = wn.centerGuiY + Mth.sin(baseAng) * wn.halfWidthGuiPx;
      float bestLx = bestAx + Mth.cos(baseAng) * 18.0F;
      float bestLy = bestAy + Mth.sin(baseAng) * 14.0F;

      for (int k = 0; k < VORTEX_CANDIDATE_ANGS.length; k++) {
         float ang = (k == 0) ? baseAng : VORTEX_CANDIDATE_ANGS[k];
         float ux = Mth.cos(ang);
         float uy = Mth.sin(ang);
         float ax = wn.centerGuiX + ux * (wn.halfLenGuiPx * 0.62F);
         float ay = wn.centerGuiY + uy * (wn.halfLenGuiPx * 0.62F);
         float lx = ax + ux * 18.0F;
         float ly = ay + uy * 13.0F;
         float cost = this.evalLabelPlacementCost(lx, ly, shards, -1, -1) + k * 0.14F;
         if (cost < bestCost) {
            bestCost = cost;
            bestAx = ax;
            bestAy = ay;
            bestLx = lx;
            bestLy = ly;
         }
      }
      wn.anchorGuiX = bestAx;
      wn.anchorGuiY = bestAy;
      wn.labelGuiX = Mth.clamp(bestLx, 34.0F, Math.max(34.0F, this.lastGuiW - 34.0F));
      wn.labelGuiY = Mth.clamp(bestLy, 18.0F, Math.max(18.0F, this.lastGuiH - 18.0F));
   }

   private void pickBestVoidZoneLabelPos(VoidZoneScreenNode zn, TerminusShardField shards) {
      float bestCost = Float.MAX_VALUE;
      float outDx = zn.centerGuiX - this.bhGuiCx;
      float outDy = zn.centerGuiY - this.bhGuiCy;
      float outLen = Mth.sqrt(outDx * outDx + outDy * outDy);
      float baseAng = outLen > 4.0F ? (float)Math.atan2(outDy, outDx) : -2.2F;
      float bestAx = zn.centerGuiX + Mth.cos(baseAng) * zn.radiusGuiPx;
      float bestAy = zn.centerGuiY + Mth.sin(baseAng) * zn.radiusGuiPx;
      float bestLx = bestAx + Mth.cos(baseAng) * 16.0F;
      float bestLy = bestAy + Mth.sin(baseAng) * 12.0F;

      for (int k = 0; k < VORTEX_CANDIDATE_ANGS.length; k++) {
         float ang = (k == 0) ? baseAng : VORTEX_CANDIDATE_ANGS[k];
         float ux = Mth.cos(ang);
         float uy = Mth.sin(ang);
         float ax = zn.centerGuiX + ux * zn.radiusGuiPx;
         float ay = zn.centerGuiY + uy * zn.radiusGuiPx;
         float lx = ax + ux * 17.0F;
         float ly = ay + uy * 13.0F;
         float cost = this.evalLabelPlacementCost(lx, ly, shards, -1, -1) + k * 0.15F;
         if (cost < bestCost) {
            bestCost = cost;
            bestAx = ax;
            bestAy = ay;
            bestLx = lx;
            bestLy = ly;
         }
      }
      zn.anchorGuiX = bestAx;
      zn.anchorGuiY = bestAy;
      zn.labelGuiX = Mth.clamp(bestLx, 34.0F, Math.max(34.0F, this.lastGuiW - 34.0F));
      zn.labelGuiY = Mth.clamp(bestLy, 18.0F, Math.max(18.0F, this.lastGuiH - 18.0F));
   }

   private void pickBestVortexLabelPos(VortexScreenNode vn, TerminusShardField shards) {
      float bestCost = Float.MAX_VALUE;
      float bestAx = vn.centerGuiX + vn.radiusGuiPx * 0.52F;
      float bestAy = vn.centerGuiY - vn.radiusGuiPx * 0.42F;
      float bestLx = bestAx + 16.0F;
      float bestLy = bestAy - 10.0F;

      float outDirX = vn.centerGuiX - this.bhGuiCx;
      float outDirY = vn.centerGuiY - this.bhGuiCy;
      float outLen = Mth.sqrt(outDirX * outDirX + outDirY * outDirY);
      float baseAng = outLen > 4.0F ? (float)Math.atan2(outDirY, outDirX) : -0.72F;

      for (int k = 0; k < VORTEX_CANDIDATE_ANGS.length; k++) {
         float ang = (k == 0) ? baseAng : VORTEX_CANDIDATE_ANGS[k];
         float ux = Mth.cos(ang);
         float uy = Mth.sin(ang);
         float ax = vn.centerGuiX + ux * (vn.radiusGuiPx * 0.56F);
         float ay = vn.centerGuiY + uy * (vn.radiusGuiPx * 0.56F);
         float lx = ax + ux * 16.0F;
         float ly = ay + uy * 12.0F;
         float cost = this.evalLabelPlacementCost(lx, ly, shards, -1, vn.entityId) + k * 0.12F;
         if (cost < bestCost) {
            bestCost = cost;
            bestAx = ax;
            bestAy = ay;
            bestLx = lx;
            bestLy = ly;
         }
      }
      vn.anchorGuiX = bestAx;
      vn.anchorGuiY = bestAy;
      vn.labelGuiX = Mth.clamp(bestLx, 30.0F, Math.max(30.0F, this.lastGuiW - 30.0F));
      vn.labelGuiY = Mth.clamp(bestLy, 18.0F, Math.max(18.0F, this.lastGuiH - 18.0F));
   }

   private void pickBestCutLabelPos(CutScreenNode cn, TerminusCausalField.CutScar cut, TerminusShardField shards) {
      float bestCost = Float.MAX_VALUE;
      float bestAx = this.bhGuiCx;
      float bestAy = this.bhGuiCy;
      float bestLx = this.bhGuiCx + 48.0F;
      float bestLy = this.bhGuiCy - 48.0F;

      for (int k = 0; k < CUT_CANDIDATE_TS.length; k++) {
         float t = CUT_CANDIDATE_TS[k];
         cut.evalPoint(t, this.tmpPt);
         cut.evalTangent(t, this.tmpTan);
         TerminusTooltipProjection.normToGui(this.tmpPt[0], this.tmpPt[1], this.bhGuiCx, this.bhGuiCy, this.clusterRadius, this.tmpGui);
         float ax = this.tmpGui[0];
         float ay = this.tmpGui[1];
         // 沿垂直于切线的两侧各测试一个候选微标点
         float perpGuiX = this.tmpTan[1];
         float perpGuiY = this.tmpTan[0];
         for (int side = -1; side <= 1; side += 2) {
            float lx = ax + perpGuiX * (side * 19.0F);
            float ly = ay + perpGuiY * (side * 16.0F);
            float cost = this.evalLabelPlacementCost(lx, ly, shards, cn.entityId, -1) + k * 0.14F;
            if (cost < bestCost) {
               bestCost = cost;
               bestAx = ax;
               bestAy = ay;
               bestLx = lx;
               bestLy = ly;
            }
         }
      }
      cn.anchorGuiX = bestAx;
      cn.anchorGuiY = bestAy;
      cn.labelGuiX = Mth.clamp(bestLx, 30.0F, Math.max(30.0F, this.lastGuiW - 30.0F));
      cn.labelGuiY = Mth.clamp(bestLy, 18.0F, Math.max(18.0F, this.lastGuiH - 18.0F));
   }

   private float evalLabelPlacementCost(float lx, float ly, TerminusShardField shards, int selfCutId, int selfVortexId) {
      float cost = 0.0F;
      // 1. 远离屏幕四边
      if (lx < 36.0F || lx > this.lastGuiW - 36.0F || ly < 22.0F || ly > this.lastGuiH - 22.0F) {
         cost += 12.0F;
      }
      // 2. 保护中央纯黑事件视界负空间，并轻度避让最亮的光子/外环亮带（优先落于清透暗区）
      float bhDist = Mth.sqrt((lx - this.bhGuiCx) * (lx - this.bhGuiCx) + (ly - this.bhGuiCy) * (ly - this.bhGuiCy));
      float coreGuard = this.clusterRadius * 0.62F;
      if (bhDist < coreGuard) {
         cost += (coreGuard - bhDist) * 0.24F + 5.0F;
      }
      float ringDist = Math.abs(bhDist - this.clusterRadius * 0.96F);
      if (ringDist < this.clusterRadius * 0.13F) {
         cost += (1.0F - ringDist / (this.clusterRadius * 0.13F)) * 4.2F;
      }
      // 3. 严苛避让核心碎镜（扩大安全边距，杜绝编号贴边撞上标题或 SA/SE 碎镜）
      int coreN = shards.coreCount();
      for (int i = 0; i < coreN; i++) {
         TerminusShardField.Shard s = shards.shardAt(i);
         if (!s.active || s.shardAlpha < 0.1F) {
            continue;
         }
         float dx = Math.abs(lx - s.curX) - (s.boxW * 0.5F + 30.0F);
         float dy = Math.abs(ly - s.curY) - (s.boxH * 0.5F + 15.0F);
         if (dx < 0.0F && dy < 0.0F) {
            cost += 18.0F + Math.min(-dx, -dy) * 0.28F;
         }
      }
      // 4. 避让已摆放的涡眼与断口编号，防止编号互压
      for (int i = 0; i < this.activeVortexNodeCount; i++) {
         VortexScreenNode vn = this.vortexNodes[i];
         if (vn.entityId == selfVortexId) {
            continue;
         }
         float dV = Mth.sqrt((lx - vn.centerGuiX) * (lx - vn.centerGuiX) + (ly - vn.centerGuiY) * (ly - vn.centerGuiY));
         if (dV < vn.radiusGuiPx * 0.52F) {
            cost += 6.0F;
         }
         float dL = Mth.sqrt((lx - vn.labelGuiX) * (lx - vn.labelGuiX) + (ly - vn.labelGuiY) * (ly - vn.labelGuiY));
         if (dL < 34.0F) {
            cost += (34.0F - dL) * 0.25F + 4.0F;
         }
      }
      for (int i = 0; i < this.activeCutNodeCount; i++) {
         CutScreenNode cn = this.cutNodes[i];
         if (cn.entityId == selfCutId) {
            continue;
         }
         float dL = Mth.sqrt((lx - cn.labelGuiX) * (lx - cn.labelGuiX) + (ly - cn.labelGuiY) * (ly - cn.labelGuiY));
         if (dL < 34.0F) {
            cost += (34.0F - dL) * 0.25F + 4.0F;
         }
      }
      for (int i = 0; i < this.activeTimeWindowNodeCount; i++) {
         TimeWindowScreenNode wn = this.timeWindowNodes[i];
         float dL = Mth.sqrt((lx - wn.labelGuiX) * (lx - wn.labelGuiX) + (ly - wn.labelGuiY) * (ly - wn.labelGuiY));
         if (dL < 36.0F) {
            cost += (36.0F - dL) * 0.25F + 4.0F;
         }
      }
      return cost;
   }

   private void performSpatialHitTest(TerminusCausalField causal, float mx, float my) {
      // 1. 最优先：直接悬停在编号微标上（视觉文字与热区 1:1 严格同位）
      for (int i = this.activeVortexNodeCount - 1; i >= 0; i--) {
         VortexScreenNode vn = this.vortexNodes[i];
         if (vn.waveAlpha > 0.25F
            && Math.abs(mx - vn.labelGuiX) <= LABEL_HIT_HALF_W_GUI_PX
            && Math.abs(my - vn.labelGuiY) <= LABEL_HIT_HALF_H_GUI_PX) {
            this.hoveredKind = FocusKind.VORTEX;
            this.hoveredEntityId = vn.entityId;
            return;
         }
      }
      for (int i = this.activeCutNodeCount - 1; i >= 0; i--) {
         CutScreenNode cn = this.cutNodes[i];
         if (cn.waveAlpha > 0.25F
            && Math.abs(mx - cn.labelGuiX) <= LABEL_HIT_HALF_W_GUI_PX
            && Math.abs(my - cn.labelGuiY) <= LABEL_HIT_HALF_H_GUI_PX) {
            this.hoveredKind = FocusKind.CUT;
            this.hoveredEntityId = cn.entityId;
            return;
         }
      }
      for (int i = this.activeTimeWindowNodeCount - 1; i >= 0; i--) {
         TimeWindowScreenNode wn = this.timeWindowNodes[i];
         if (wn.waveAlpha > 0.25F
            && Math.abs(mx - wn.labelGuiX) <= LABEL_HIT_HALF_W_GUI_PX + 8.0F
            && Math.abs(my - wn.labelGuiY) <= LABEL_HIT_HALF_H_GUI_PX) {
            this.hoveredKind = FocusKind.TIME_WINDOW;
            this.hoveredEntityId = wn.entityId;
            return;
         }
      }
      if (this.voidZoneNode.active && this.voidZoneNode.waveAlpha > 0.25F
         && Math.abs(mx - this.voidZoneNode.labelGuiX) <= LABEL_HIT_HALF_W_GUI_PX
         && Math.abs(my - this.voidZoneNode.labelGuiY) <= LABEL_HIT_HALF_H_GUI_PX) {
         this.hoveredKind = FocusKind.VOID_ZONE;
         this.hoveredEntityId = this.voidZoneNode.entityId;
         return;
      }

      // 1b. 悬停在 Ψ-0k 过去时窗椭圆内部
      for (int i = this.activeTimeWindowNodeCount - 1; i >= 0; i--) {
         TimeWindowScreenNode wn = this.timeWindowNodes[i];
         if (wn.waveAlpha <= 0.20F) {
            continue;
         }
         float dx = mx - wn.centerGuiX;
         float dy = -(my - wn.centerGuiY);
         float cosA = Mth.cos(-wn.angleRad);
         float sinA = Mth.sin(-wn.angleRad);
         float lx = dx * cosA - dy * sinA;
         float ly = dx * sinA + dy * cosA;
         float rx = Math.max(12.0F, wn.halfLenGuiPx);
         float ry = Math.max(8.0F, wn.halfWidthGuiPx * 1.15F);
         if ((lx * lx) / (rx * rx) + (ly * ly) / (ry * ry) <= 1.05F) {
            this.hoveredKind = FocusKind.TIME_WINDOW;
            this.hoveredEntityId = wn.entityId;
            return;
         }
      }

      // 2. 其次：悬停在裂界涡眼圆盘上
      float bestVortexDist = Float.MAX_VALUE;
      int bestVortexId = 0;
      for (int i = 0; i < this.activeVortexNodeCount; i++) {
         VortexScreenNode vn = this.vortexNodes[i];
         if (vn.waveAlpha <= 0.20F) {
            continue;
         }
         float dx = mx - vn.centerGuiX;
         float dy = my - vn.centerGuiY;
         float d = Mth.sqrt(dx * dx + dy * dy);
         if (d <= vn.radiusGuiPx * 0.68F && d < bestVortexDist) {
            bestVortexDist = d;
            bestVortexId = vn.entityId;
         }
      }
      if (bestVortexId > 0) {
         this.hoveredKind = FocusKind.VORTEX;
         this.hoveredEntityId = bestVortexId;
         return;
      }

      // 3. 再其次：悬停在任意断口的 16 段解析二次贝塞尔曲线 ±9.5 GUI px 范围内
      TerminusTooltipProjection.guiToNorm(mx, my, this.bhGuiCx, this.bhGuiCy, this.clusterRadius, this.tmpNorm);
      float bestCutDistPx = CUT_HIT_HALF_WIDTH_GUI_PX;
      int bestCutId = 0;
      for (int i = 0; i < this.activeCutNodeCount; i++) {
         CutScreenNode cn = this.cutNodes[i];
         if (cn.waveAlpha <= 0.20F) {
            continue;
         }
         TerminusCausalField.CutScar cut = causal.cutAt(cn.slotIndex);
         if (!cut.active) {
            continue;
         }
         cut.projectPoint(this.tmpNorm[0], this.tmpNorm[1], this.tmpProj);
         float distGuiPx = this.tmpProj[0] * this.clusterRadius;
         if (distGuiPx <= bestCutDistPx) {
            bestCutDistPx = distGuiPx;
            bestCutId = cn.entityId;
         }
      }
      if (bestCutId > 0) {
         this.hoveredKind = FocusKind.CUT;
         this.hoveredEntityId = bestCutId;
         return;
      }

      // 4. 最后：悬停在 ∅-01 虚无权域球壳边界圆环（±11 GUI px）
      if (this.voidZoneNode.active && this.voidZoneNode.waveAlpha > 0.20F) {
         float dx = mx - this.voidZoneNode.centerGuiX;
         float dy = my - this.voidZoneNode.centerGuiY;
         float d = Mth.sqrt(dx * dx + dy * dy);
         if (Math.abs(d - this.voidZoneNode.radiusGuiPx) <= 11.0F) {
            this.hoveredKind = FocusKind.VOID_ZONE;
            this.hoveredEntityId = this.voidZoneNode.entityId;
         }
      }
   }

   private void solveCausalLineage() {
      this.highlightDankongSe = false;
      this.highlightWorldRiftSe = false;
      this.highlightCausalitySe = false;
      this.highlightPhantomSe = false;
      this.highlightVoidSe = false;
      this.highlightedCutMask = 0;
      this.highlightedVortexMask = 0;

      for (int i = 0; i < this.activeCutNodeCount; i++) {
         this.cutNodes[i].isPrimaryFocus = false;
         this.cutNodes[i].isLinkedHighlight = false;
      }
      for (int i = 0; i < this.activeVortexNodeCount; i++) {
         this.vortexNodes[i].isPrimaryFocus = false;
         this.vortexNodes[i].isLinkedHighlight = false;
      }
      for (int i = 0; i < this.activeTimeWindowNodeCount; i++) {
         this.timeWindowNodes[i].isPrimaryFocus = false;
         this.timeWindowNodes[i].isLinkedHighlight = false;
      }
      this.voidZoneNode.isPrimaryFocus = false;
      this.voidZoneNode.isLinkedHighlight = false;

      if (this.effectiveKind == FocusKind.CUT) {
         CutScreenNode focus = this.findCutNodeById(this.effectiveEntityId);
         if (focus == null) {
            return;
         }
         focus.isPrimaryFocus = true;
         focus.isLinkedHighlight = true;
         this.highlightDankongSe = true;
         for (int i = 0; i < this.activeCutNodeCount; i++) {
            if (this.cutNodes[i] == focus) {
               this.highlightedCutMask |= (1 << i);
            }
         }
         // 点亮直接相关的涡眼（偏折来源或吸附生成的后续影响）
         for (int i = 0; i < this.activeVortexNodeCount; i++) {
            VortexScreenNode vn = this.vortexNodes[i];
            if (vn.entityId == focus.deflectedByVortexId || vn.entityId == focus.capturedByVortexId) {
               vn.isLinkedHighlight = true;
               this.highlightedVortexMask |= (1 << i);
               this.highlightWorldRiftSe = true;
            }
         }
      } else if (this.effectiveKind == FocusKind.VORTEX) {
         VortexScreenNode focus = this.findVortexNodeById(this.effectiveEntityId);
         if (focus == null) {
            return;
         }
         focus.isPrimaryFocus = true;
         focus.isLinkedHighlight = true;
         this.highlightWorldRiftSe = true;
         for (int i = 0; i < this.activeVortexNodeCount; i++) {
            if (this.vortexNodes[i] == focus) {
               this.highlightedVortexMask |= (1 << i);
            }
         }
         // 点亮直接相关的断口（所吸附的旧断口或所偏折的后续断口）
         for (int i = 0; i < this.activeCutNodeCount; i++) {
            CutScreenNode cn = this.cutNodes[i];
            if (cn.entityId == focus.anchoredCutId || cn.entityId == focus.slicedByCutId) {
               cn.isLinkedHighlight = true;
               this.highlightedCutMask |= (1 << i);
               this.highlightDankongSe = true;
            }
         }
      } else if (this.effectiveKind == FocusKind.TIME_WINDOW) {
         TimeWindowScreenNode focus = this.findTimeWindowNodeById(this.effectiveEntityId);
         if (focus == null) {
            return;
         }
         focus.isPrimaryFocus = true;
         focus.isLinkedHighlight = true;
         this.highlightCausalitySe = true;
         if (focus.phantomVolleyCount > 0 || TerminusResonanceField.INSTANCE.phantomVolley().emergedFromTimeWindow) {
            this.highlightPhantomSe = true;
         }
         // 点亮直接邻接的断口或涡眼以便因果读清（SE 总数严格 ≤ 2）
         for (int i = 0; i < this.activeCutNodeCount; i++) {
            if (this.cutNodes[i].entityId == focus.linkedCutId) {
               this.cutNodes[i].isLinkedHighlight = true;
               this.highlightedCutMask |= (1 << i);
            }
         }
         for (int i = 0; i < this.activeVortexNodeCount; i++) {
            if (this.vortexNodes[i].entityId == focus.linkedVortexId) {
               this.vortexNodes[i].isLinkedHighlight = true;
               this.highlightedVortexMask |= (1 << i);
            }
         }
      } else if (this.effectiveKind == FocusKind.VOID_ZONE) {
         if (!this.voidZoneNode.active || this.voidZoneNode.entityId != this.effectiveEntityId) {
            return;
         }
         this.voidZoneNode.isPrimaryFocus = true;
         this.voidZoneNode.isLinkedHighlight = true;
         this.highlightVoidSe = true;
      }
   }

   private void updateBlueprintBladeGuide(TerminusCausalField causal, float dt) {
      TerminusCausalField.CutScar guideCut = null;
      if (this.effectiveKind == FocusKind.CUT) {
         guideCut = causal.findCutById(this.effectiveEntityId);
      } else if (this.effectiveKind == FocusKind.VORTEX) {
         TerminusCausalField.RiftVortex v = causal.findVortexById(this.effectiveEntityId);
         if (v != null) {
            guideCut = causal.findCutById(v.slicedByCutId != 0 ? v.slicedByCutId : v.anchoredCutId);
         }
      }
      if (guideCut == null) {
         guideCut = causal.findLatestLiveCut();
      }

      boolean hasCut = guideCut != null && guideCut.isLive();
      this.bladeAlignedNow = hasCut;
      float targetAng = hasCut
         ? (float)Math.atan2(guideCut.dirY, guideCut.dirX)
         : (float)Math.atan2(0.4384F, 0.8988F);
      float targetBend = hasCut ? guideCut.bendAngleRad : 0.0F;
      float targetAlign = hasCut ? 1.0F : 0.0F;

      if (!this.bladePoseInit) {
         this.bladePoseInit = true;
         this.bladeDirAngleRad = targetAng;
         this.bladeBendRad = targetBend;
         this.bladeAlignBlend = targetAlign;
         return;
      }

      float k = 1.0F - (float)Math.exp(-dt * 9.5);
      float diff = Mth.wrapDegrees((targetAng - this.bladeDirAngleRad) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
      this.bladeDirAngleRad += diff * k;
      this.bladeBendRad = Mth.lerp(k, this.bladeBendRad, targetBend);
      this.bladeAlignBlend = Mth.lerp(k, this.bladeAlignBlend, targetAlign);
   }
}
