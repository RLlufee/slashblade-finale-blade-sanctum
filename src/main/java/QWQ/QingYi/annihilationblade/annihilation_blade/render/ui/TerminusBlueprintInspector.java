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

   final CutScreenNode[] cutNodes = new CutScreenNode[TerminusCausalField.MAX_CUT_SCARS];
   final VortexScreenNode[] vortexNodes = new VortexScreenNode[TerminusCausalField.MAX_RIFT_VORTICES];
   final TimeWindowScreenNode[] timeWindowNodes = new TimeWindowScreenNode[TerminusResonanceField.MAX_TIME_WINDOWS];
   final VoidZoneScreenNode voidZoneNode = new VoidZoneScreenNode();
   int activeCutNodeCount;
   int activeVortexNodeCount;
   int activeTimeWindowNodeCount;

   private final TerminusBlueprintAnchorSolver anchorSolver = new TerminusBlueprintAnchorSolver();
   private final float[] tmpBhGui = new float[2];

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
   float bhGuiCx;
   float bhGuiCy;
   float clusterRadius = 120.0F;
   int lastGuiW = 640;
   int lastGuiH = 360;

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
      this.anchorSolver.rebuildScreenNodes(this, causal, shards, bpMix, bpScan);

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
         this.anchorSolver.performSpatialHitTest(this, causal, mouseGuiX, mouseGuiY);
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

   void setHoveredInternal(FocusKind kind, int entityId) {
      this.hoveredKind = kind;
      this.hoveredEntityId = entityId;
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
         TerminusResonanceField.PhantomVolley pv = TerminusResonanceField.INSTANCE.phantomVolley();
         if (focus.phantomVolleyCount > 0 || (pv.active && pv.emergedFromTimeWindow && pv.primarySourceWindowId == focus.entityId)) {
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
