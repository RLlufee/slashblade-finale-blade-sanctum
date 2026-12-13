package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中终焉 6.0 · T1.6-D 持久化空间因果干涉场唯一真相源（0-GC 静态对象池）。
 * <p>
 * 将“当前瞬态播放的法则演出”与“真实改写并留在场中的空间变化”严格分离：
 * <ol>
 *   <li><b>统一规范坐标</b>：全部断口与涡眼存储于黑洞中心归一化平面坐标 {@code (nx, ny)}（GL Y-up，单位 {@code 1.0 = clusterRadius}），
 *       在 GUI 物理、3D 刀体、Z1 光追着色器、全分辨率空间干涉着色器与未来 T1.6-E 蓝图溯源间 1:1 无漂移同构；</li>
 *   <li><b>断空持久断口（上限 4 道）</b>：记录精确起止端点、原始方向、二次贝塞尔弯折控制点与因果血缘；
 *       穿过既有涡眼时按非退化相对论引力偏折公式生成明显弯曲断口，并在涡眼处留下剪切干涉节；</li>
 *   <li><b>裂界持久涡眼（上限 3 座）</b>：存在旧断口时自动吸附于旧断口避心黄金区间坍缩成形，并回写断口吸附血缘；
 *       无旧断口时于入射侧黄金环带独立成形；</li>
 *   <li><b>因果撤销栈（上限 16 步）</b>：供「归墟回响」逆向黑金合缝撤销最近一次干涉，并精准恢复旧实体上的联动标记；</li>
 *   <li><b>洁净生命周期</b>：纯享观星仅视觉隐藏不删数据；按 R 重聚/按 E 闭幕平滑合缝清场；会话结束立即零残留重置。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusCausalField {
   public static final TerminusCausalField INSTANCE = new TerminusCausalField();

   public static final int MAX_CUT_SCARS = 4;
   public static final int MAX_RIFT_VORTICES = 3;
   public static final int MAX_ACTION_HISTORY = 16;
   public static final int BEZIER_SEGMENTS = 16;

   private static final float CUT_HALF_LEN = 1.44F;
   private static final float CUT_BIRTH_SEC = 0.24F;
   private static final float VORTEX_BIRTH_SEC = 0.30F;
   private static final float SOFT_CLOSE_SEC = 0.54F;
   private static final float REVERSE_CLOSE_SEC = 0.68F;
   private static final float DEFAULT_VORTEX_RADIUS = 0.43F;
   private static final float INDEPENDENT_VORTEX_RADIUS = 0.46F;

   /** 单道可独立追踪的持久空间断口（支持直线与涡眼引力弯折二次贝塞尔弧）。 */
   public static final class CutScar {
      public boolean active;
      public int id;
      public int displayIndex;
      public int sequenceOrder;
      public float startX;
      public float startY;
      public float endX;
      public float endY;
      public float ctrlX;
      public float ctrlY;
      public float dirX = 1.0F;
      public float dirY;
      public float bendStrength;
      public float bendAngleRad;
      public float bendT = 0.5F;
      public int deflectedByVortexId;
      public int capturedByVortexId;
      public float capturedSmooth;
      public float orderNorm = 1.0F;
      public float weight;
      public float birthAgeSec;
      public boolean closing;
      public boolean reverseClosing;
      public float closeElapsedSec;
      public float closeStartWeight;

      void clear() {
         this.active = false;
         this.id = 0;
         this.displayIndex = 0;
         this.sequenceOrder = 0;
         this.startX = 0.0F;
         this.startY = 0.0F;
         this.endX = 0.0F;
         this.endY = 0.0F;
         this.ctrlX = 0.0F;
         this.ctrlY = 0.0F;
         this.dirX = 1.0F;
         this.dirY = 0.0F;
         this.bendStrength = 0.0F;
         this.bendAngleRad = 0.0F;
         this.bendT = 0.5F;
         this.deflectedByVortexId = 0;
         this.capturedByVortexId = 0;
         this.capturedSmooth = 0.0F;
         this.orderNorm = 1.0F;
         this.weight = 0.0F;
         this.birthAgeSec = 0.0F;
         this.closing = false;
         this.reverseClosing = false;
         this.closeElapsedSec = 0.0F;
         this.closeStartWeight = 0.0F;
      }

      /** 计算二次贝塞尔曲线在参数 {@code t ∈ [0,1]} 处的规范坐标。 */
      public void evalPoint(float t, float[] outXY) {
         float ct = Mth.clamp(t, 0.0F, 1.0F);
         float omt = 1.0F - ct;
         float a = omt * omt;
         float b = 2.0F * omt * ct;
         float c = ct * ct;
         outXY[0] = a * this.startX + b * this.ctrlX + c * this.endX;
         outXY[1] = a * this.startY + b * this.ctrlY + c * this.endY;
      }

      /** 计算二次贝塞尔曲线在参数 {@code t ∈ [0,1]} 处的单位切线向量（Y-up）。 */
      public void evalTangent(float t, float[] outTXTY) {
         float ct = Mth.clamp(t, 0.0F, 1.0F);
         float omt = 1.0F - ct;
         float tx = 2.0F * omt * (this.ctrlX - this.startX) + 2.0F * ct * (this.endX - this.ctrlX);
         float ty = 2.0F * omt * (this.ctrlY - this.startY) + 2.0F * ct * (this.endY - this.ctrlY);
         float len = Mth.sqrt(tx * tx + ty * ty);
         if (len < 1.0E-5F) {
            outTXTY[0] = this.dirX;
            outTXTY[1] = this.dirY;
         } else {
            outTXTY[0] = tx / len;
            outTXTY[1] = ty / len;
         }
      }

      /**
       * 与 GLSL {@code evalQuadBezierDist} 严格 1:1 同构的 8 段解析测距。
       * {@code outDistTSide}: {@code [0]=unsignedDist, [1]=closestT, [2]=signedSide (+1/-1)}。
       */
      public void projectPoint(float px, float py, float[] outDistTSide) {
         float minDist2 = Float.MAX_VALUE;
         float bestT = 0.5F;
         float bestSide = 1.0F;

         float prevX = this.startX;
         float prevY = this.startY;
         for (int s = 1; s <= BEZIER_SEGMENTS; s++) {
            float u1 = (float)s / (float)BEZIER_SEGMENTS;
            float omt = 1.0F - u1;
            float curX = omt * omt * this.startX + 2.0F * omt * u1 * this.ctrlX + u1 * u1 * this.endX;
            float curY = omt * omt * this.startY + 2.0F * omt * u1 * this.ctrlY + u1 * u1 * this.endY;

            float bax = curX - prevX;
            float bay = curY - prevY;
            float pax = px - prevX;
            float pay = py - prevY;
            float baLen2 = Math.max(bax * bax + bay * bay, 1.0E-6F);
            float h = Mth.clamp((pax * bax + pay * bay) / baLen2, 0.0F, 1.0F);
            float dx = pax - bax * h;
            float dy = pay - bay * h;
            float d2 = dx * dx + dy * dy;
            if (d2 < minDist2) {
               minDist2 = d2;
               float u0 = (float)(s - 1) / (float)BEZIER_SEGMENTS;
               bestT = u0 + (u1 - u0) * h;
               float cross = bax * pay - bay * pax;
               bestSide = cross >= 0.0F ? 1.0F : -1.0F;
            }
            prevX = curX;
            prevY = curY;
         }
         outDistTSide[0] = Mth.sqrt(minDist2);
         outDistTSide[1] = bestT;
         outDistTSide[2] = bestSide;
      }

      public float closeProgress() {
         if (!this.closing) {
            return 0.0F;
         }
         float dur = this.reverseClosing ? REVERSE_CLOSE_SEC : SOFT_CLOSE_SEC;
         return Mth.clamp(this.closeElapsedSec / dur, 0.0F, 1.0F);
      }

      public boolean isLive() {
         return this.active && !this.closing;
      }
   }

   /** 单座可独立追踪的持久裂界涡眼（支持沿旧断口坍缩吸附与被后续断空斜劈）。 */
   public static final class RiftVortex {
      public boolean active;
      public int id;
      public int displayIndex;
      public int sequenceOrder;
      public float cx;
      public float cy;
      public float radius = DEFAULT_VORTEX_RADIUS;
      public float spinSign = 1.0F;
      public int anchoredCutId;
      public float anchoredSmooth;
      public float guideDirX = 1.0F;
      public float guideDirY;
      public int slicedByCutId;
      public float slicePulse;
      public float weight;
      public float birthAgeSec;
      public boolean closing;
      public boolean reverseClosing;
      public float closeElapsedSec;
      public float closeStartWeight;

      void clear() {
         this.active = false;
         this.id = 0;
         this.displayIndex = 0;
         this.sequenceOrder = 0;
         this.cx = 0.0F;
         this.cy = 0.0F;
         this.radius = DEFAULT_VORTEX_RADIUS;
         this.spinSign = 1.0F;
         this.anchoredCutId = 0;
         this.anchoredSmooth = 0.0F;
         this.guideDirX = 1.0F;
         this.guideDirY = 0.0F;
         this.slicedByCutId = 0;
         this.slicePulse = 0.0F;
         this.weight = 0.0F;
         this.birthAgeSec = 0.0F;
         this.closing = false;
         this.reverseClosing = false;
         this.closeElapsedSec = 0.0F;
         this.closeStartWeight = 0.0F;
      }

      public float closeProgress() {
         if (!this.closing) {
            return 0.0F;
         }
         float dur = this.reverseClosing ? REVERSE_CLOSE_SEC : SOFT_CLOSE_SEC;
         return Mth.clamp(this.closeElapsedSec / dur, 0.0F, 1.0F);
      }

      public boolean isLive() {
         return this.active && !this.closing;
      }
   }

   public enum ActionKind {
      NONE,
      DANKONG_CUT,
      WORLD_RIFT_VORTEX,
      TIME_WINDOW,
      VOID_ZONE,
      SPATIAL_FRACTURE
   }

   /** 因果历史撤销条目，支持将联动副作用一并无损回滚。 */
   private static final class ActionRecord {
      ActionKind kind = ActionKind.NONE;
      int createdEntityId;
      int linkedEntityId;
      int prevLinkedFieldId;

      void clear() {
         this.kind = ActionKind.NONE;
         this.createdEntityId = 0;
         this.linkedEntityId = 0;
         this.prevLinkedFieldId = 0;
      }
   }

   /** 投入断空生效后的完整反馈（含是否经过既有涡眼弯折、偏折角及剪切交点）。 */
   public record DankongCommitResult(
      int cutId,
      boolean deflectedByVortex,
      int vortexId,
      float bendAngleRad,
      float dirNormX,
      float dirNormY,
      float impactNormX,
      float impactNormY
   ) {
   }

   /** 投入裂界生效后的完整反馈（含是否吸附既有断口及最终涡心规范坐标）。 */
   public record WorldRiftCommitResult(
      int vortexId,
      boolean anchoredToCut,
      int cutId,
      float vortexNormX,
      float vortexNormY,
      float guideDirX,
      float guideDirY
   ) {
   }

   /** 归墟回响撤销空间干涉后的反馈。 */
   public record UndoResult(
      boolean undone,
      ActionKind undoneKind,
      int entityId,
      float anchorNormX,
      float anchorNormY
   ) {
      public static final UndoResult EMPTY = new UndoResult(false, ActionKind.NONE, 0, 0.0F, 0.0F);
   }

   private final CutScar[] cuts = new CutScar[MAX_CUT_SCARS];
   private final RiftVortex[] vortices = new RiftVortex[MAX_RIFT_VORTICES];
   private final ActionRecord[] actionStack = new ActionRecord[MAX_ACTION_HISTORY];
   private int actionCount;
   private int nextEntityId = 1;
   private int nextSequenceOrder = 1;
   private int nextCutDisplayIndex = 1;
   private int nextVortexDisplayIndex = 1;

   private final float[] scratchXY = new float[2];
   private final float[] scratchTan = new float[2];
   private final float[] scratchProj = new float[3];

   private TerminusCausalField() {
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         this.cuts[i] = new CutScar();
      }
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         this.vortices[i] = new RiftVortex();
      }
      for (int i = 0; i < MAX_ACTION_HISTORY; i++) {
         this.actionStack[i] = new ActionRecord();
      }
   }

   public int allocateExternalEntityId() {
      return this.nextEntityId++;
   }

   public int allocateExternalSequenceOrder() {
      return this.nextSequenceOrder++;
   }

   public void pushExternalAction(ActionKind kind, int entityId, int linkedEntityId) {
      if (kind != null && kind != ActionKind.NONE && entityId > 0) {
         this.pushActionRecord(kind, entityId, linkedEntityId, 0);
      }
   }

   public CutScar cutAt(int index) {
      return this.cuts[index];
   }

   public RiftVortex vortexAt(int index) {
      return this.vortices[index];
   }

   public int activeCutCount() {
      int n = 0;
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         if (this.cuts[i].active) {
            n++;
         }
      }
      return n;
   }

   public int liveCutCount() {
      int n = 0;
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         if (this.cuts[i].isLive()) {
            n++;
         }
      }
      return n;
   }

   public int activeVortexCount() {
      int n = 0;
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         if (this.vortices[i].active) {
            n++;
         }
      }
      return n;
   }

   public int liveVortexCount() {
      int n = 0;
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         if (this.vortices[i].isLive()) {
            n++;
         }
      }
      return n;
   }

   public int actionHistoryDepth() {
      return this.actionCount;
   }

   /** 场上是否存在任何仍需渲染的空间干涉（含正在合缝中的断口/涡眼）。 */
   public boolean hasAnyVisualFeature() {
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         if (this.cuts[i].active && this.cuts[i].weight > 0.002F) {
            return true;
         }
      }
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         if (this.vortices[i].active && this.vortices[i].weight > 0.002F) {
            return true;
         }
      }
      return false;
   }

   /**
    * 投入「断空」生效：在黑洞规范空间写入一道新的可追踪断口。
    * 若斩线经过或擦过既有裂界涡眼的引力阱，则求解非退化相对论弯折控制点并标记双向血缘。
    */
   public DankongCommitResult commitDankong(float entryNormX, float entryNormY, float dirNormX, float dirNormY) {
      float dx = dirNormX;
      float dy = dirNormY;
      float len = Mth.sqrt(dx * dx + dy * dy);
      if (!Float.isFinite(len) || len < 1.0E-4F) {
         dx = 0.70710677F;
         dy = 0.70710677F;
      } else {
         dx /= len;
         dy /= len;
      }
      // 左侧法线（GL Y-up 逆时针旋转 90°）
      float nx = -dy;
      float ny = dx;

      // 保留适度偏心位置，确保两道不同方向或不同入射侧的断空清晰错开且始终穿透事件视界与光子环
      float rawOff = Float.isFinite(entryNormX) && Float.isFinite(entryNormY)
         ? (entryNormX * nx + entryNormY * ny)
         : 0.0F;
      float signedOff = Mth.clamp(rawOff * 0.38F, -0.30F, 0.30F);
      float midX = nx * signedOff;
      float midY = ny * signedOff;

      float p0x = midX - dx * CUT_HALF_LEN;
      float p0y = midY - dy * CUT_HALF_LEN;
      float p1x = midX + dx * CUT_HALF_LEN;
      float p1y = midY + dy * CUT_HALF_LEN;

      // 检查是否经过既有活跃裂界涡眼的引力阱（顺序 B：裂界 → 断空）
      RiftVortex bestVortex = null;
      float bestDist = Float.MAX_VALUE;
      float bestS = 0.0F;
      float bestDPerp = 0.0F;
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         RiftVortex v = this.vortices[i];
         if (!v.isLive()) {
            continue;
         }
         float rx = v.cx - midX;
         float ry = v.cy - midY;
         float s = rx * dx + ry * dy;
         float dPerp = rx * nx + ry * ny;
         float absPerp = Math.abs(dPerp);
         float captureR = Math.max(v.radius * 2.35F, 1.08F);
         if (Math.abs(s) <= CUT_HALF_LEN * 0.88F && absPerp <= captureR && absPerp < bestDist) {
            bestDist = absPerp;
            bestVortex = v;
            bestS = s;
            bestDPerp = dPerp;
         }
      }

      float ctrlX = midX;
      float ctrlY = midY;
      float bendStrength = 0.0F;
      float bendT = 0.5F;
      int deflectedByVortexId = 0;
      int prevVortexSlicedBy = 0;
      float bendAngleRad = 0.0F;
      float impactX = midX;
      float impactY = midY;

      if (bestVortex != null) {
         deflectedByVortexId = bestVortex.id;
         prevVortexSlicedBy = bestVortex.slicedByCutId;
         bendT = Mth.clamp((bestS + CUT_HALF_LEN) / (2.0F * CUT_HALF_LEN), 0.24F, 0.76F);
         float baseX = p0x + (p1x - p0x) * bendT;
         float baseY = p0y + (p1y - p0y) * bendT;

         // 非退化相对论引力偏折：
         //   - 侧擦涡眼时被强烈拉向涡心一侧（并叠加微旋切向扭曲）；
         //   - 正穿涡心（|dPerp| < 0.14）时按涡眼 spinSign 向切向绕偏，杜绝“正好过中心反而不弯”的退化！
         float bendSign = Math.abs(bestDPerp) >= 0.14F
            ? (bestDPerp >= 0.0F ? 1.0F : -1.0F)
            : (bestVortex.spinSign >= 0.0F ? 1.0F : -1.0F);
         float captureR = Math.max(bestVortex.radius * 2.35F, 1.08F);
         float prox = 1.0F - Mth.clamp(Math.abs(bestDPerp) / captureR, 0.0F, 1.0F);
         float pullDist = Math.abs(bestDPerp) >= 0.14F
            ? Mth.clamp(Math.abs(bestDPerp) * 0.86F + 0.16F * prox, 0.34F, 0.62F)
            : 0.48F;

         float qx = baseX + nx * (bendSign * pullDist) + dx * (bestVortex.spinSign * 0.05F);
         float qy = baseY + ny * (bendSign * pullDist) + dy * (bestVortex.spinSign * 0.05F);

         // 反解二次贝塞尔控制点，使 B(bendT) 严格穿过目标弯折峰点 Q
         float omt = 1.0F - bendT;
         float denom = Math.max(2.0F * bendT * omt, 0.25F);
         ctrlX = (qx - omt * omt * p0x - bendT * bendT * p1x) / denom;
         ctrlY = (qy - omt * omt * p0y - bendT * bendT * p1y) / denom;
         // 限制控制点在合理可视边界内，避免尖刺折返
         float ctrlOffX = ctrlX - midX;
         float ctrlOffY = ctrlY - midY;
         float ctrlOffLen = Mth.sqrt(ctrlOffX * ctrlOffX + ctrlOffY * ctrlOffY);
         if (ctrlOffLen > 1.08F) {
            float clampScale = 1.08F / ctrlOffLen;
            ctrlX = midX + ctrlOffX * clampScale;
            ctrlY = midY + ctrlOffY * clampScale;
         }

         bendStrength = Mth.clamp(pullDist / 0.52F, 0.55F, 1.0F);
         // 计算出口相对入射的折偏角，供 3D 太刀同步偏转
         float outTx = p1x - ctrlX;
         float outTy = p1y - ctrlY;
         float outLen = Math.max(Mth.sqrt(outTx * outTx + outTy * outTy), 1.0E-4F);
         outTx /= outLen;
         outTy /= outLen;
         float cross = dx * outTy - dy * outTx;
         float dot = Mth.clamp(dx * outTx + dy * outTy, -1.0F, 1.0F);
         bendAngleRad = Mth.clamp((float)Math.atan2(cross, dot), -0.46F, 0.46F);
         impactX = (qx + bestVortex.cx) * 0.5F;
         impactY = (qy + bestVortex.cy) * 0.5F;
      }

      CutScar slot = this.allocateCutSlot();
      slot.clear();
      slot.active = true;
      slot.id = this.nextEntityId++;
      slot.displayIndex = this.nextCutDisplayIndex++;
      slot.sequenceOrder = this.nextSequenceOrder++;
      slot.startX = p0x;
      slot.startY = p0y;
      slot.endX = p1x;
      slot.endY = p1y;
      slot.ctrlX = ctrlX;
      slot.ctrlY = ctrlY;
      slot.dirX = dx;
      slot.dirY = dy;
      slot.bendStrength = bendStrength;
      slot.bendAngleRad = bendAngleRad;
      slot.bendT = bendT;
      slot.deflectedByVortexId = deflectedByVortexId;
      slot.capturedByVortexId = 0;
      slot.capturedSmooth = 0.0F;
      slot.weight = 0.06F;
      slot.birthAgeSec = 0.0F;

      if (bestVortex != null) {
         bestVortex.slicedByCutId = slot.id;
         bestVortex.slicePulse = 1.0F;
      }

      this.pushActionRecord(ActionKind.DANKONG_CUT, slot.id, deflectedByVortexId, prevVortexSlicedBy);
      this.refreshOrderNorms();

      return new DankongCommitResult(
         slot.id, bestVortex != null, deflectedByVortexId, bendAngleRad, dx, dy, impactX, impactY
      );
   }

   /**
    * 投入「裂界」生效：
    * 若场上存在活跃断口，则涡眼精准吸附于旧断口避心黄金区间并沿旧痕抽吸坍缩（顺序 A：断空 → 裂界）；
    * 若场上无可用旧断口，则在投掷入射侧黄金环带独立成形。
    */
   public WorldRiftCommitResult commitWorldRift(float entryNormX, float entryNormY, float dirNormX, float dirNormY) {
      float dx = dirNormX;
      float dy = dirNormY;
      float dLen = Mth.sqrt(dx * dx + dy * dy);
      if (!Float.isFinite(dLen) || dLen < 1.0E-4F) {
         dx = 0.70710677F;
         dy = 0.70710677F;
      } else {
         dx /= dLen;
         dy /= dLen;
      }

      float ex = Float.isFinite(entryNormX) ? entryNormX : -dx * 0.55F;
      float ey = Float.isFinite(entryNormY) ? entryNormY : -dy * 0.55F;

      // 选取最佳可吸附旧断口（优先未吸附断口，且优先最新断口/近入点断口）
      CutScar bestCut = null;
      float bestScore = Float.MAX_VALUE;
      float bestT = 0.30F;
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         CutScar c = this.cuts[i];
         if (!c.isLive()) {
            continue;
         }
         c.projectPoint(ex, ey, this.scratchProj);
         float distToEntry = this.scratchProj[0];
         float projT = this.scratchProj[1];
         float candidateT = this.pickBestAnchorTOnCut(c, projT);
         // 优先选择尚未被涡眼吸附的断口；其次更偏好较新的断口与靠近入点的断口
         float capturedPenalty = c.capturedByVortexId != 0 ? 1.85F : 0.0F;
         float agePenalty = (1.0F - c.orderNorm) * 0.35F;
         float score = distToEntry * 0.55F + capturedPenalty + agePenalty;
         if (score < bestScore) {
            bestScore = score;
            bestCut = c;
            bestT = candidateT;
         }
      }

      float vx;
      float vy;
      float radius;
      int anchoredCutId = 0;
      int prevCutCapturedBy = 0;
      float guideX = dx;
      float guideY = dy;

      if (bestCut != null) {
         bestCut.evalPoint(bestT, this.scratchXY);
         bestCut.evalTangent(bestT, this.scratchTan);
         vx = this.scratchXY[0];
         vy = this.scratchXY[1];
         guideX = this.scratchTan[0];
         guideY = this.scratchTan[1];
         radius = DEFAULT_VORTEX_RADIUS;
         anchoredCutId = bestCut.id;
         prevCutCapturedBy = bestCut.capturedByVortexId;
      } else {
         // 无旧痕：沿入射侧黄金环带（半径 ~0.62R）落位，确保清晰避开纯黑视界极心并远离已有涡眼
         float baseAng = Mth.sqrt(ex * ex + ey * ey) > 0.12F
            ? (float)Math.atan2(ey, ex)
            : (float)Math.atan2(-dy, -dx);
         float bestAng = baseAng;
         float bestClear = -1.0F;
         for (int k = 0; k < 8; k++) {
            float candAng = baseAng + (k == 0 ? 0.0F : ((k & 1) == 1 ? 1.0F : -1.0F) * ((k + 1) / 2) * 0.58F);
            float candX = Mth.cos(candAng) * 0.62F;
            float candY = Mth.sin(candAng) * 0.62F;
            float minD = this.minDistToLiveVortices(candX, candY);
            if (minD > 0.64F) {
               bestAng = candAng;
               break;
            }
            if (minD > bestClear) {
               bestClear = minD;
               bestAng = candAng;
            }
         }
         vx = Mth.cos(bestAng) * 0.62F;
         vy = Mth.sin(bestAng) * 0.62F;
         radius = INDEPENDENT_VORTEX_RADIUS;
      }

      RiftVortex slot = this.allocateVortexSlot();
      slot.clear();
      slot.active = true;
      slot.id = this.nextEntityId++;
      slot.displayIndex = this.nextVortexDisplayIndex++;
      slot.sequenceOrder = this.nextSequenceOrder++;
      slot.cx = vx;
      slot.cy = vy;
      slot.radius = radius;
      slot.spinSign = (ex * dy - ey * dx) >= 0.0F ? 1.0F : -1.0F;
      slot.anchoredCutId = anchoredCutId;
      slot.anchoredSmooth = anchoredCutId != 0 ? 0.15F : 0.0F;
      slot.guideDirX = guideX;
      slot.guideDirY = guideY;
      slot.slicedByCutId = 0;
      slot.slicePulse = 0.0F;
      slot.weight = 0.06F;
      slot.birthAgeSec = 0.0F;

      if (bestCut != null) {
         bestCut.capturedByVortexId = slot.id;
      }

      this.pushActionRecord(ActionKind.WORLD_RIFT_VORTEX, slot.id, anchoredCutId, prevCutCapturedBy);

      return new WorldRiftCommitResult(slot.id, bestCut != null, anchoredCutId, vx, vy, guideX, guideY);
   }

   /**
    * 由「归墟回响」触发：撤销因果历史栈顶的最近一次空间干涉，令该断口/涡眼进入黑金逆向合缝消解，
    * 并精准还原被其联动改写的旧实体状态。
    */
   public UndoResult undoLastIntervention() {
      while (this.actionCount > 0) {
         ActionRecord rec = this.actionStack[--this.actionCount];
         ActionKind kind = rec.kind;
         int createdId = rec.createdEntityId;
         int linkedId = rec.linkedEntityId;
         int prevLinkedField = rec.prevLinkedFieldId;
         rec.clear();

         if (kind == ActionKind.DANKONG_CUT) {
            CutScar cut = this.findCutById(createdId);
            if (cut != null && cut.active && !cut.closing) {
               cut.closing = true;
               cut.reverseClosing = true;
               cut.closeElapsedSec = 0.0F;
               cut.closeStartWeight = Math.max(cut.weight, 0.25F);
               if (linkedId != 0) {
                  RiftVortex v = this.findVortexById(linkedId);
                  if (v != null && v.active && v.slicedByCutId == createdId) {
                     v.slicedByCutId = prevLinkedField;
                     v.slicePulse = 0.0F;
                  }
               }
               cut.evalPoint(cut.bendT, this.scratchXY);
               this.refreshOrderNorms();
               return new UndoResult(true, kind, createdId, this.scratchXY[0], this.scratchXY[1]);
            }
         } else if (kind == ActionKind.WORLD_RIFT_VORTEX) {
            RiftVortex v = this.findVortexById(createdId);
            if (v != null && v.active && !v.closing) {
               v.closing = true;
               v.reverseClosing = true;
               v.closeElapsedSec = 0.0F;
               v.closeStartWeight = Math.max(v.weight, 0.25F);
               if (linkedId != 0) {
                  CutScar cut = this.findCutById(linkedId);
                  if (cut != null && cut.active && cut.capturedByVortexId == createdId) {
                     cut.capturedByVortexId = prevLinkedField;
                  }
               }
               return new UndoResult(true, kind, createdId, v.cx, v.cy);
            }
         } else if (kind == ActionKind.TIME_WINDOW || kind == ActionKind.VOID_ZONE || kind == ActionKind.SPATIAL_FRACTURE) {
            UndoResult ext = TerminusResonanceField.INSTANCE.reverseCloseByAction(kind, createdId);
            if (ext.undone()) {
               return ext;
            }
         }
      }
      return UndoResult.EMPTY;
   }

   /** 按 R 重聚 / 双击黑洞空白 / 按 E 启动闭幕时触发：全部持久伤痕与共振结构平滑合缝退场并清空撤销栈。 */
   public void beginSoftClearAll() {
      this.clearActionStack();
      TerminusResonanceField.INSTANCE.beginSoftClearAll();
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         CutScar c = this.cuts[i];
         if (c.active && !c.closing) {
            c.closing = true;
            c.reverseClosing = false;
            c.closeElapsedSec = 0.0F;
            c.closeStartWeight = Math.max(c.weight, 0.15F);
         }
      }
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         RiftVortex v = this.vortices[i];
         if (v.active && !v.closing) {
            v.closing = true;
            v.reverseClosing = false;
            v.closeElapsedSec = 0.0F;
            v.closeStartWeight = Math.max(v.weight, 0.15F);
         }
      }
   }

   /** 会话真正结束、关闭界面或切换物品时硬清零，确保零跨会话残留。 */
   public void resetSessionImmediate() {
      this.clearActionStack();
      TerminusResonanceField.INSTANCE.resetSessionImmediate();
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         this.cuts[i].clear();
      }
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         this.vortices[i].clear();
      }
      this.nextEntityId = 1;
      this.nextSequenceOrder = 1;
      this.nextCutDisplayIndex = 1;
      this.nextVortexDisplayIndex = 1;
   }

   /** 每帧推进持久断口与涡眼的入场、合缝收束、吸附阻尼与剪切脉冲。 */
   public void tick(float dtSec) {
      float dt = Mth.clamp(dtSec, 0.0F, 0.08F);
      if (dt <= 0.0F) {
         return;
      }

      boolean anyFreed = false;
      float smoothK = 1.0F - (float)Math.exp(-dt * 8.5);

      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         CutScar c = this.cuts[i];
         if (!c.active) {
            continue;
         }
         c.birthAgeSec += dt;
         float targetCap = c.capturedByVortexId != 0 ? 1.0F : 0.0F;
         c.capturedSmooth = Mth.lerp(smoothK, c.capturedSmooth, targetCap);
         if (c.closing) {
            c.closeElapsedSec += dt;
            float dur = c.reverseClosing ? REVERSE_CLOSE_SEC : SOFT_CLOSE_SEC;
            float u = Mth.clamp(c.closeElapsedSec / dur, 0.0F, 1.0F);
            float ease = u * u * (3.0F - 2.0F * u);
            c.weight = c.closeStartWeight * (1.0F - ease);
            if (u >= 1.0F) {
               c.clear();
               anyFreed = true;
            }
         } else {
            float u = Mth.clamp(c.birthAgeSec / CUT_BIRTH_SEC, 0.0F, 1.0F);
            c.weight = u * u * (3.0F - 2.0F * u);
         }
      }

      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         RiftVortex v = this.vortices[i];
         if (!v.active) {
            continue;
         }
         v.birthAgeSec += dt;
         float targetAnch = v.anchoredCutId != 0 ? 1.0F : 0.0F;
         v.anchoredSmooth = Mth.lerp(smoothK, v.anchoredSmooth, targetAnch);
         if (v.slicePulse > 0.001F) {
            v.slicePulse *= (float)Math.exp(-dt * 2.8);
            if (v.slicePulse < 0.002F) {
               v.slicePulse = 0.0F;
            }
         }
         if (v.closing) {
            v.closeElapsedSec += dt;
            float dur = v.reverseClosing ? REVERSE_CLOSE_SEC : SOFT_CLOSE_SEC;
            float u = Mth.clamp(v.closeElapsedSec / dur, 0.0F, 1.0F);
            float ease = u * u * (3.0F - 2.0F * u);
            v.weight = v.closeStartWeight * (1.0F - ease);
            if (u >= 1.0F) {
               v.clear();
               anyFreed = true;
            }
         } else {
            float u = Mth.clamp(v.birthAgeSec / VORTEX_BIRTH_SEC, 0.0F, 1.0F);
            v.weight = u * u * (3.0F - 2.0F * u);
         }
      }

      if (anyFreed) {
         this.refreshOrderNorms();
      }
   }

   /**
    * 将场中持久断口与涡眼对 260 片外围微镜（MICRO）的物理错位/螺旋牵引写入 {@code outOffRotFlash}：
    * {@code [0]=offGuiX, [1]=offGuiY, [2]=rotDeltaRad, [3]=flashBoost}。
    */
   public void sampleMicroFieldResponse(
      float shardGuiX,
      float shardGuiY,
      float bhCenterX,
      float bhCenterY,
      float clusterR,
      float visAlpha,
      float[] outOffRotFlash
   ) {
      outOffRotFlash[0] = 0.0F;
      outOffRotFlash[1] = 0.0F;
      outOffRotFlash[2] = 0.0F;
      outOffRotFlash[3] = 0.0F;
      if (visAlpha <= 0.01F || clusterR <= 8.0F || !this.hasAnyVisualFeature()) {
         return;
      }

      float nx = (shardGuiX - bhCenterX) / clusterR;
      float ny = -(shardGuiY - bhCenterY) / clusterR;
      float offNx = 0.0F;
      float offNy = 0.0F;
      float rot = 0.0F;
      float flash = 0.0F;

      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         CutScar c = this.cuts[i];
         if (!c.active || c.weight <= 0.01F) {
            continue;
         }
         c.projectPoint(nx, ny, this.scratchProj);
         float dist = this.scratchProj[0];
         float t = this.scratchProj[1];
         float side = this.scratchProj[2];
         if (dist < 0.34F) {
            float band = (1.0F - dist / 0.34F);
            float w = band * band * c.weight * visAlpha;
            c.evalTangent(t, this.scratchTan);
            // 沿切线双侧微微错开并泛起锐利寒芒
            offNx += this.scratchTan[0] * (side * 0.11F * w);
            offNy += this.scratchTan[1] * (side * 0.11F * w);
            rot += side * 0.28F * w;
            flash = Math.max(flash, w * 0.72F);
         }
      }

      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         RiftVortex v = this.vortices[i];
         if (!v.active || v.weight <= 0.01F) {
            continue;
         }
         float dx = nx - v.cx;
         float dy = ny - v.cy;
         float r = Mth.sqrt(dx * dx + dy * dy);
         float reach = v.radius * 2.1F;
         if (r > 0.02F && r < reach) {
            float fall = 1.0F - r / reach;
            float w = fall * fall * v.weight * visAlpha;
            float invR = 1.0F / r;
            float rx = dx * invR;
            float ry = dy * invR;
            float tx = -ry * v.spinSign;
            float ty = rx * v.spinSign;
            // 温和向心牵引 + 对数螺旋绕转
            offNx += (-rx * 0.14F + tx * 0.18F) * w;
            offNy += (-ry * 0.14F + ty * 0.18F) * w;
            rot += v.spinSign * 0.85F * w;
            flash = Math.max(flash, w * 0.65F);
         }
      }

      outOffRotFlash[0] = offNx * clusterR;
      outOffRotFlash[1] = -offNy * clusterR;
      outOffRotFlash[2] = rot;
      outOffRotFlash[3] = flash;
   }

   /** 供调试指令构造确定的「断空 → 裂界」或「裂界 → 断空」审片场景，同时标注当前处于调试场景态。 */
   public void populateDebugCutThenRift() {
      this.resetSessionImmediate();
      this.commitDankong(-0.72F, -0.56F, 0.78F, 0.625F);
      this.commitDankong(0.75F, -0.35F, -0.82F, 0.572F);
      this.commitWorldRift(0.54F, 0.44F, -0.78F, -0.625F);
      this.forceFullBirthWeights();
   }

   public void populateDebugRiftThenCut() {
      this.resetSessionImmediate();
      this.commitWorldRift(0.56F, 0.24F, -0.90F, -0.43F);
      this.commitDankong(-0.80F, -0.60F, 0.84F, 0.542F);
      this.forceFullBirthWeights();
   }

   public void forceFullBirthWeights() {
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         CutScar c = this.cuts[i];
         if (c.active && !c.closing) {
            c.weight = 1.0F;
            c.birthAgeSec = 2.0F;
            c.capturedSmooth = c.capturedByVortexId != 0 ? 1.0F : 0.0F;
         }
      }
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         RiftVortex v = this.vortices[i];
         if (v.active && !v.closing) {
            v.weight = 1.0F;
            v.birthAgeSec = 2.0F;
            v.anchoredSmooth = v.anchoredCutId != 0 ? 1.0F : 0.0F;
         }
      }
      this.refreshOrderNorms();
   }

   public String statusTag() {
      return "cuts=" + this.liveCutCount() + "/" + MAX_CUT_SCARS
         + ",vortices=" + this.liveVortexCount() + "/" + MAX_RIFT_VORTICES
         + ",stack=" + this.actionCount;
   }

   /** 在已有断口曲线上挑选避开纯黑视界中心且尽量贴近入射投影的黄金涡眼锚点参数 {@code t}。 */
   private float pickBestAnchorTOnCut(CutScar cut, float preferredT) {
      float clampedPref = Mth.clamp(preferredT, 0.22F, 0.78F);
      float bestT = clampedPref;
      float bestCost = Float.MAX_VALUE;
      for (int k = 0; k <= 14; k++) {
         float t = 0.22F + (0.56F * k) / 14.0F;
         cut.evalPoint(t, this.scratchXY);
         float r = Mth.sqrt(this.scratchXY[0] * this.scratchXY[0] + this.scratchXY[1] * this.scratchXY[1]);
         // 避免落在纯黑事件视界极心内（r < 0.44 施加高惩罚），确保涡眼骑在光子环/吸积盘亮带的旧断口上
         float centerPenalty = r < 0.44F ? (0.44F - r) * 5.2F : (r > 0.92F ? (r - 0.92F) * 2.2F : 0.0F);
         float minVortexDist = this.minDistToLiveVortices(this.scratchXY[0], this.scratchXY[1]);
         float overlapPenalty = minVortexDist < 0.56F ? (0.56F - minVortexDist) * 4.5F : 0.0F;
         float prefCost = Math.abs(t - clampedPref) * 0.55F;
         float totalCost = centerPenalty + overlapPenalty + prefCost;
         if (totalCost < bestCost) {
            bestCost = totalCost;
            bestT = t;
         }
      }
      return bestT;
   }

   private float minDistToLiveVortices(float nx, float ny) {
      float minD = Float.MAX_VALUE;
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         RiftVortex v = this.vortices[i];
         if (!v.isLive()) {
            continue;
         }
         float dx = nx - v.cx;
         float dy = ny - v.cy;
         float d = Mth.sqrt(dx * dx + dy * dy);
         if (d < minD) {
            minD = d;
         }
      }
      return minD;
   }

   private CutScar allocateCutSlot() {
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         if (!this.cuts[i].active) {
            return this.cuts[i];
         }
      }
      // 优先复用最接近消散完毕的关闭槽
      CutScar bestClosing = null;
      float lowestWeight = Float.MAX_VALUE;
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         if (this.cuts[i].closing && this.cuts[i].weight < lowestWeight) {
            lowestWeight = this.cuts[i].weight;
            bestClosing = this.cuts[i];
         }
      }
      if (bestClosing != null) {
         return bestClosing;
      }
      // 全满时令最旧的活跃断口优雅合缝退场，同时若无其他空槽则覆盖最早槽并把次旧推进合缝，保证上限严格受控
      CutScar oldest = this.cuts[0];
      for (int i = 1; i < MAX_CUT_SCARS; i++) {
         if (this.cuts[i].sequenceOrder < oldest.sequenceOrder) {
            oldest = this.cuts[i];
         }
      }
      // 同步清理任何指向被淘汰断口的涡眼吸附引用
      int evictedId = oldest.id;
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         if (this.vortices[i].active && this.vortices[i].anchoredCutId == evictedId) {
            this.vortices[i].anchoredCutId = 0;
         }
      }
      return oldest;
   }

   private RiftVortex allocateVortexSlot() {
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         if (!this.vortices[i].active) {
            return this.vortices[i];
         }
      }
      RiftVortex bestClosing = null;
      float lowestWeight = Float.MAX_VALUE;
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         if (this.vortices[i].closing && this.vortices[i].weight < lowestWeight) {
            lowestWeight = this.vortices[i].weight;
            bestClosing = this.vortices[i];
         }
      }
      if (bestClosing != null) {
         return bestClosing;
      }
      RiftVortex oldest = this.vortices[0];
      for (int i = 1; i < MAX_RIFT_VORTICES; i++) {
         if (this.vortices[i].sequenceOrder < oldest.sequenceOrder) {
            oldest = this.vortices[i];
         }
      }
      int evictedId = oldest.id;
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         if (this.cuts[i].active && this.cuts[i].capturedByVortexId == evictedId) {
            this.cuts[i].capturedByVortexId = 0;
         }
      }
      return oldest;
   }

   private void pushActionRecord(ActionKind kind, int createdId, int linkedId, int prevLinkedFieldId) {
      if (this.actionCount >= MAX_ACTION_HISTORY) {
         // 环形左移淘汰最久远记录，零堆分配
         for (int i = 1; i < MAX_ACTION_HISTORY; i++) {
            ActionRecord dst = this.actionStack[i - 1];
            ActionRecord src = this.actionStack[i];
            dst.kind = src.kind;
            dst.createdEntityId = src.createdEntityId;
            dst.linkedEntityId = src.linkedEntityId;
            dst.prevLinkedFieldId = src.prevLinkedFieldId;
         }
         this.actionCount = MAX_ACTION_HISTORY - 1;
      }
      ActionRecord top = this.actionStack[this.actionCount++];
      top.kind = kind;
      top.createdEntityId = createdId;
      top.linkedEntityId = linkedId;
      top.prevLinkedFieldId = prevLinkedFieldId;
   }

   private void clearActionStack() {
      for (int i = 0; i < MAX_ACTION_HISTORY; i++) {
         this.actionStack[i].clear();
      }
      this.actionCount = 0;
   }

   @Nullable
   public CutScar findCutById(int id) {
      if (id <= 0) {
         return null;
      }
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         if (this.cuts[i].active && this.cuts[i].id == id) {
            return this.cuts[i];
         }
      }
      return null;
   }

   @Nullable
   public RiftVortex findVortexById(int id) {
      if (id <= 0) {
         return null;
      }
      for (int i = 0; i < MAX_RIFT_VORTICES; i++) {
         if (this.vortices[i].active && this.vortices[i].id == id) {
            return this.vortices[i];
         }
      }
      return null;
   }

   /** 返回最新一道活跃断口（按 {@code sequenceOrder} 最大），供蓝图刀体默认对齐使用。 */
   @Nullable
   public CutScar findLatestLiveCut() {
      CutScar latest = null;
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         CutScar c = this.cuts[i];
         if (c.isLive() && (latest == null || c.sequenceOrder > latest.sequenceOrder)) {
            latest = c;
         }
      }
      return latest;
   }

   private void refreshOrderNorms() {
      int minSeq = Integer.MAX_VALUE;
      int maxSeq = Integer.MIN_VALUE;
      int liveCount = 0;
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         CutScar c = this.cuts[i];
         if (c.isLive()) {
            liveCount++;
            if (c.sequenceOrder < minSeq) minSeq = c.sequenceOrder;
            if (c.sequenceOrder > maxSeq) maxSeq = c.sequenceOrder;
         }
      }
      if (liveCount <= 1 || maxSeq <= minSeq) {
         for (int i = 0; i < MAX_CUT_SCARS; i++) {
            if (this.cuts[i].active) {
               this.cuts[i].orderNorm = 1.0F;
            }
         }
         return;
      }
      float span = (float)(maxSeq - minSeq);
      for (int i = 0; i < MAX_CUT_SCARS; i++) {
         CutScar c = this.cuts[i];
         if (c.isLive()) {
            c.orderNorm = 0.45F + 0.55F * Mth.clamp((c.sequenceOrder - minSeq) / span, 0.0F, 1.0F);
         }
      }
   }
}
