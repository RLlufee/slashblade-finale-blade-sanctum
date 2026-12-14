package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中终焉 6.0 · 蓝图无重叠编号锚点求解器与 4 层礼让式空间命中检测器（0-GC 包内辅助）。
 * <p>
 * 由 {@link TerminusBlueprintInspector} 持有并委派：
 * <ul>
 *   <li>将活跃涡眼、断口、局部过去时窗与虚无权域投影至 GUI 坐标，并为每个节点选择代价最低的无重叠微标位置；</li>
 *   <li>按「编号微标 → 过去时窗椭圆 → 裂界涡眼圆盘 → 16 段断口贝塞尔曲线 → 虚无球壳边界」的优先级执行空间命中检测。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusBlueprintAnchorSolver {
   private static final float[] CUT_CANDIDATE_TS = new float[]{0.08F, 0.92F, 0.14F, 0.86F, 0.22F, 0.78F, 0.30F, 0.70F};
   private static final float[] VORTEX_CANDIDATE_ANGS = new float[]{-0.52F, 0.52F, -1.25F, 1.25F, -2.55F, 2.55F, 0.0F, 3.14159F};

   private final float[] tmpNorm = new float[2];
   private final float[] tmpGui = new float[2];
   private final float[] tmpPt = new float[2];
   private final float[] tmpTan = new float[2];
   private final float[] tmpProj = new float[3];

   void rebuildScreenNodes(
      TerminusBlueprintInspector inspector,
      TerminusCausalField causal,
      TerminusShardField shards,
      float bpMix,
      float bpScan
   ) {
      inspector.activeCutNodeCount = 0;
      inspector.activeVortexNodeCount = 0;
      inspector.activeTimeWindowNodeCount = 0;
      for (int i = 0; i < inspector.cutNodes.length; i++) {
         inspector.cutNodes[i].clear();
      }
      for (int i = 0; i < inspector.vortexNodes.length; i++) {
         inspector.vortexNodes[i].clear();
      }
      for (int i = 0; i < inspector.timeWindowNodes.length; i++) {
         inspector.timeWindowNodes[i].clear();
      }
      inspector.voidZoneNode.clear();

      // 先投影全部活跃涡眼
      for (int i = 0; i < TerminusCausalField.MAX_RIFT_VORTICES; i++) {
         TerminusCausalField.RiftVortex v = causal.vortexAt(i);
         if (!v.active || v.weight <= 0.04F) {
            continue;
         }
         TerminusBlueprintInspector.VortexScreenNode vn = inspector.vortexNodes[inspector.activeVortexNodeCount++];
         vn.active = true;
         vn.slotIndex = i;
         vn.entityId = v.id;
         vn.displayIndex = Math.max(1, v.displayIndex);
         vn.sequenceOrder = v.sequenceOrder;
         vn.weight = v.weight;
         vn.anchoredCutId = v.anchoredCutId;
         vn.slicedByCutId = v.slicedByCutId;
         TerminusTooltipProjection.normToGui(v.cx, v.cy, inspector.bhGuiCx, inspector.bhGuiCy, inspector.clusterRadius, this.tmpGui);
         vn.centerGuiX = this.tmpGui[0];
         vn.centerGuiY = this.tmpGui[1];
         vn.radiusGuiPx = Math.max(20.0F, v.radius * inspector.clusterRadius);
         this.pickBestVortexLabelPos(inspector, vn, shards);
         float uAxis = Mth.clamp(vn.labelGuiX / (float)inspector.lastGuiW, 0.0F, 1.0F);
         vn.waveAlpha = TerminusTooltipProjection.evalBlueprintWave(uAxis, bpMix, bpScan);
      }

      // 再投影全部活跃断口并避让已有涡眼和核心碎镜
      for (int i = 0; i < TerminusCausalField.MAX_CUT_SCARS; i++) {
         TerminusCausalField.CutScar c = causal.cutAt(i);
         if (!c.active || c.weight <= 0.04F) {
            continue;
         }
         TerminusBlueprintInspector.CutScreenNode cn = inspector.cutNodes[inspector.activeCutNodeCount++];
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
         TerminusTooltipProjection.normToGui(this.tmpPt[0], this.tmpPt[1], inspector.bhGuiCx, inspector.bhGuiCy, inspector.clusterRadius, this.tmpGui);
         cn.bendPeakGuiX = this.tmpGui[0];
         cn.bendPeakGuiY = this.tmpGui[1];

         this.pickBestCutLabelPos(inspector, cn, c, shards);
         float uAxis = Mth.clamp(cn.labelGuiX / (float)inspector.lastGuiW, 0.0F, 1.0F);
         cn.waveAlpha = TerminusTooltipProjection.evalBlueprintWave(uAxis, bpMix, bpScan);
      }

      // T1.6-F 投影全部活跃局部过去时窗（Ψ-0k）
      TerminusResonanceField res = TerminusResonanceField.INSTANCE;
      for (int i = 0; i < TerminusResonanceField.MAX_TIME_WINDOWS; i++) {
         TerminusResonanceField.TimeWindow tw = res.timeWindowAt(i);
         if (!tw.active || tw.weight <= 0.04F) {
            continue;
         }
         TerminusBlueprintInspector.TimeWindowScreenNode wn = inspector.timeWindowNodes[inspector.activeTimeWindowNodeCount++];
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
         TerminusTooltipProjection.normToGui(tw.cx, tw.cy, inspector.bhGuiCx, inspector.bhGuiCy, inspector.clusterRadius, this.tmpGui);
         wn.centerGuiX = this.tmpGui[0];
         wn.centerGuiY = this.tmpGui[1];
         wn.halfLenGuiPx = Math.max(18.0F, tw.halfLenNorm * inspector.clusterRadius);
         wn.halfWidthGuiPx = Math.max(9.0F, tw.halfWidthNorm * inspector.clusterRadius);
         this.pickBestTimeWindowLabelPos(inspector, wn, shards);
         float uAxis = Mth.clamp(wn.labelGuiX / (float)inspector.lastGuiW, 0.0F, 1.0F);
         wn.waveAlpha = TerminusTooltipProjection.evalBlueprintWave(uAxis, bpMix, bpScan);
      }

      // T1.6-F 投影虚无权域局部球壳（∅-01）
      TerminusResonanceField.VoidZone vz = res.voidZone();
      if (vz.active && vz.weight > 0.04F && vz.curRadiusNorm > 0.04F) {
         TerminusBlueprintInspector.VoidZoneScreenNode zn = inspector.voidZoneNode;
         zn.active = true;
         zn.entityId = vz.id;
         zn.displayIndex = Math.max(1, vz.displayIndex);
         zn.sequenceOrder = vz.sequenceOrder;
         zn.weight = vz.weight;
         TerminusTooltipProjection.normToGui(vz.cx, vz.cy, inspector.bhGuiCx, inspector.bhGuiCy, inspector.clusterRadius, this.tmpGui);
         zn.centerGuiX = this.tmpGui[0];
         zn.centerGuiY = this.tmpGui[1];
         zn.radiusGuiPx = Math.max(24.0F, vz.curRadiusNorm * inspector.clusterRadius);
         this.pickBestVoidZoneLabelPos(inspector, zn, shards);
         float uAxis = Mth.clamp(zn.labelGuiX / (float)inspector.lastGuiW, 0.0F, 1.0F);
         zn.waveAlpha = TerminusTooltipProjection.evalBlueprintWave(uAxis, bpMix, bpScan);
      }
   }

   private void pickBestTimeWindowLabelPos(
      TerminusBlueprintInspector inspector,
      TerminusBlueprintInspector.TimeWindowScreenNode wn,
      TerminusShardField shards
   ) {
      float bestCost = Float.MAX_VALUE;
      float outDx = wn.centerGuiX - inspector.bhGuiCx;
      float outDy = wn.centerGuiY - inspector.bhGuiCy;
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
         float cost = this.evalLabelPlacementCost(inspector, lx, ly, shards, -1, -1, wn.entityId) + k * 0.14F;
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
      wn.labelGuiX = Mth.clamp(bestLx, 34.0F, Math.max(34.0F, inspector.lastGuiW - 34.0F));
      wn.labelGuiY = Mth.clamp(bestLy, 18.0F, Math.max(18.0F, inspector.lastGuiH - 18.0F));
   }

   private void pickBestVoidZoneLabelPos(
      TerminusBlueprintInspector inspector,
      TerminusBlueprintInspector.VoidZoneScreenNode zn,
      TerminusShardField shards
   ) {
      float bestCost = Float.MAX_VALUE;
      float outDx = zn.centerGuiX - inspector.bhGuiCx;
      float outDy = zn.centerGuiY - inspector.bhGuiCy;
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
         float cost = this.evalLabelPlacementCost(inspector, lx, ly, shards, -1, -1, -1) + k * 0.15F;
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
      zn.labelGuiX = Mth.clamp(bestLx, 34.0F, Math.max(34.0F, inspector.lastGuiW - 34.0F));
      zn.labelGuiY = Mth.clamp(bestLy, 18.0F, Math.max(18.0F, inspector.lastGuiH - 18.0F));
   }

   private void pickBestVortexLabelPos(
      TerminusBlueprintInspector inspector,
      TerminusBlueprintInspector.VortexScreenNode vn,
      TerminusShardField shards
   ) {
      float bestCost = Float.MAX_VALUE;
      float bestAx = vn.centerGuiX + vn.radiusGuiPx * 0.52F;
      float bestAy = vn.centerGuiY - vn.radiusGuiPx * 0.42F;
      float bestLx = bestAx + 16.0F;
      float bestLy = bestAy - 10.0F;

      float outDirX = vn.centerGuiX - inspector.bhGuiCx;
      float outDirY = vn.centerGuiY - inspector.bhGuiCy;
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
         float cost = this.evalLabelPlacementCost(inspector, lx, ly, shards, -1, vn.entityId, -1) + k * 0.12F;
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
      vn.labelGuiX = Mth.clamp(bestLx, 30.0F, Math.max(30.0F, inspector.lastGuiW - 30.0F));
      vn.labelGuiY = Mth.clamp(bestLy, 18.0F, Math.max(18.0F, inspector.lastGuiH - 18.0F));
   }

   private void pickBestCutLabelPos(
      TerminusBlueprintInspector inspector,
      TerminusBlueprintInspector.CutScreenNode cn,
      TerminusCausalField.CutScar cut,
      TerminusShardField shards
   ) {
      float bestCost = Float.MAX_VALUE;
      float bestAx = inspector.bhGuiCx;
      float bestAy = inspector.bhGuiCy;
      float bestLx = inspector.bhGuiCx + 48.0F;
      float bestLy = inspector.bhGuiCy - 48.0F;

      for (int k = 0; k < CUT_CANDIDATE_TS.length; k++) {
         float t = CUT_CANDIDATE_TS[k];
         cut.evalPoint(t, this.tmpPt);
         cut.evalTangent(t, this.tmpTan);
         TerminusTooltipProjection.normToGui(this.tmpPt[0], this.tmpPt[1], inspector.bhGuiCx, inspector.bhGuiCy, inspector.clusterRadius, this.tmpGui);
         float ax = this.tmpGui[0];
         float ay = this.tmpGui[1];
         // 沿垂直于切线的两侧各测试一个候选微标点
         float perpGuiX = this.tmpTan[1];
         float perpGuiY = this.tmpTan[0];
         for (int side = -1; side <= 1; side += 2) {
            float lx = ax + perpGuiX * (side * 19.0F);
            float ly = ay + perpGuiY * (side * 16.0F);
            float cost = this.evalLabelPlacementCost(inspector, lx, ly, shards, cn.entityId, -1, -1) + k * 0.14F;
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
      cn.labelGuiX = Mth.clamp(bestLx, 30.0F, Math.max(30.0F, inspector.lastGuiW - 30.0F));
      cn.labelGuiY = Mth.clamp(bestLy, 18.0F, Math.max(18.0F, inspector.lastGuiH - 18.0F));
   }

   private float evalLabelPlacementCost(
      TerminusBlueprintInspector inspector,
      float lx,
      float ly,
      TerminusShardField shards,
      int selfCutId,
      int selfVortexId,
      int selfTimeWindowId
   ) {
      float cost = 0.0F;
      // 1. 远离屏幕四边
      if (lx < 36.0F || lx > inspector.lastGuiW - 36.0F || ly < 22.0F || ly > inspector.lastGuiH - 22.0F) {
         cost += 12.0F;
      }
      // 2. 保护中央纯黑事件视界负空间，并轻度避让最亮的光子/外环亮带（优先落于清透暗区）
      float bhDist = Mth.sqrt((lx - inspector.bhGuiCx) * (lx - inspector.bhGuiCx) + (ly - inspector.bhGuiCy) * (ly - inspector.bhGuiCy));
      float coreGuard = inspector.clusterRadius * 0.62F;
      if (bhDist < coreGuard) {
         cost += (coreGuard - bhDist) * 0.24F + 5.0F;
      }
      float ringDist = Math.abs(bhDist - inspector.clusterRadius * 0.96F);
      if (ringDist < inspector.clusterRadius * 0.13F) {
         cost += (1.0F - ringDist / (inspector.clusterRadius * 0.13F)) * 4.2F;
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
      for (int i = 0; i < inspector.activeVortexNodeCount; i++) {
         TerminusBlueprintInspector.VortexScreenNode vn = inspector.vortexNodes[i];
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
      for (int i = 0; i < inspector.activeCutNodeCount; i++) {
         TerminusBlueprintInspector.CutScreenNode cn = inspector.cutNodes[i];
         if (cn.entityId == selfCutId) {
            continue;
         }
         float dL = Mth.sqrt((lx - cn.labelGuiX) * (lx - cn.labelGuiX) + (ly - cn.labelGuiY) * (ly - cn.labelGuiY));
         if (dL < 34.0F) {
            cost += (34.0F - dL) * 0.25F + 4.0F;
         }
      }
      for (int i = 0; i < inspector.activeTimeWindowNodeCount; i++) {
         TerminusBlueprintInspector.TimeWindowScreenNode wn = inspector.timeWindowNodes[i];
         if (wn.entityId == selfTimeWindowId) {
            continue;
         }
         float dL = Mth.sqrt((lx - wn.labelGuiX) * (lx - wn.labelGuiX) + (ly - wn.labelGuiY) * (ly - wn.labelGuiY));
         if (dL < 36.0F) {
            cost += (36.0F - dL) * 0.25F + 4.0F;
         }
      }
      return cost;
   }

   void performSpatialHitTest(
      TerminusBlueprintInspector inspector,
      TerminusCausalField causal,
      float mx,
      float my
   ) {
      // 1. 最优先：直接悬停在编号微标上（按 dirSign 向外侧对齐绘制文字实际矩形，确保 Δ-01 · 24° / Ψ-01 · -0.9s 尾段同样可点中）
      for (int i = inspector.activeVortexNodeCount - 1; i >= 0; i--) {
         TerminusBlueprintInspector.VortexScreenNode vn = inspector.vortexNodes[i];
         if (vn.waveAlpha > 0.25F && hitDirectedLabel(mx, my, vn.labelGuiX, vn.labelGuiY, vn.anchorGuiX, 28.0F)) {
            inspector.setHoveredInternal(TerminusBlueprintInspector.FocusKind.VORTEX, vn.entityId);
            return;
         }
      }
      for (int i = inspector.activeCutNodeCount - 1; i >= 0; i--) {
         TerminusBlueprintInspector.CutScreenNode cn = inspector.cutNodes[i];
         float labelSpan = cn.bendStrength > 0.12F ? 46.0F : 28.0F;
         if (cn.waveAlpha > 0.25F && hitDirectedLabel(mx, my, cn.labelGuiX, cn.labelGuiY, cn.anchorGuiX, labelSpan)) {
            inspector.setHoveredInternal(TerminusBlueprintInspector.FocusKind.CUT, cn.entityId);
            return;
         }
      }
      for (int i = inspector.activeTimeWindowNodeCount - 1; i >= 0; i--) {
         TerminusBlueprintInspector.TimeWindowScreenNode wn = inspector.timeWindowNodes[i];
         if (wn.waveAlpha > 0.25F && hitDirectedLabel(mx, my, wn.labelGuiX, wn.labelGuiY, wn.anchorGuiX, 50.0F)) {
            inspector.setHoveredInternal(TerminusBlueprintInspector.FocusKind.TIME_WINDOW, wn.entityId);
            return;
         }
      }
      if (inspector.voidZoneNode.active && inspector.voidZoneNode.waveAlpha > 0.25F
         && hitDirectedLabel(mx, my, inspector.voidZoneNode.labelGuiX, inspector.voidZoneNode.labelGuiY, inspector.voidZoneNode.anchorGuiX, 28.0F)) {
         inspector.setHoveredInternal(TerminusBlueprintInspector.FocusKind.VOID_ZONE, inspector.voidZoneNode.entityId);
         return;
      }

      // 1b. 悬停在 Ψ-0k 过去时窗椭圆内部
      for (int i = inspector.activeTimeWindowNodeCount - 1; i >= 0; i--) {
         TerminusBlueprintInspector.TimeWindowScreenNode wn = inspector.timeWindowNodes[i];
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
            inspector.setHoveredInternal(TerminusBlueprintInspector.FocusKind.TIME_WINDOW, wn.entityId);
            return;
         }
      }

      // 2. 其次：悬停在裂界涡眼圆盘上
      float bestVortexDist = Float.MAX_VALUE;
      int bestVortexId = 0;
      for (int i = 0; i < inspector.activeVortexNodeCount; i++) {
         TerminusBlueprintInspector.VortexScreenNode vn = inspector.vortexNodes[i];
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
         inspector.setHoveredInternal(TerminusBlueprintInspector.FocusKind.VORTEX, bestVortexId);
         return;
      }

      // 3. 再其次：悬停在任意断口的 16 段解析二次贝塞尔曲线 ±9.5 GUI px 范围内
      TerminusTooltipProjection.guiToNorm(mx, my, inspector.bhGuiCx, inspector.bhGuiCy, inspector.clusterRadius, this.tmpNorm);
      float bestCutDistPx = TerminusBlueprintInspector.CUT_HIT_HALF_WIDTH_GUI_PX;
      int bestCutId = 0;
      for (int i = 0; i < inspector.activeCutNodeCount; i++) {
         TerminusBlueprintInspector.CutScreenNode cn = inspector.cutNodes[i];
         if (cn.waveAlpha <= 0.20F) {
            continue;
         }
         TerminusCausalField.CutScar cut = causal.cutAt(cn.slotIndex);
         if (!cut.active) {
            continue;
         }
         cut.projectPoint(this.tmpNorm[0], this.tmpNorm[1], this.tmpProj);
         float distGuiPx = this.tmpProj[0] * inspector.clusterRadius;
         if (distGuiPx <= bestCutDistPx) {
            bestCutDistPx = distGuiPx;
            bestCutId = cn.entityId;
         }
      }
      if (bestCutId > 0) {
         inspector.setHoveredInternal(TerminusBlueprintInspector.FocusKind.CUT, bestCutId);
         return;
      }

      // 4. 最后：悬停在 ∅-01 虚无权域球壳边界圆环（±11 GUI px）
      if (inspector.voidZoneNode.active && inspector.voidZoneNode.waveAlpha > 0.20F) {
         float dx = mx - inspector.voidZoneNode.centerGuiX;
         float dy = my - inspector.voidZoneNode.centerGuiY;
         float d = Mth.sqrt(dx * dx + dy * dy);
         if (Math.abs(d - inspector.voidZoneNode.radiusGuiPx) <= 11.0F) {
            inspector.setHoveredInternal(TerminusBlueprintInspector.FocusKind.VOID_ZONE, inspector.voidZoneNode.entityId);
         }
      }
   }

   /** 与 TerminusBlueprintOverlayRenderer 绘制偏移方向（dirSign）1:1 对齐的编号标签定向热区检测。 */
   private static boolean hitDirectedLabel(float mx, float my, float labelX, float labelY, float anchorX, float labelSpanPx) {
      if (Math.abs(my - labelY) > TerminusBlueprintInspector.LABEL_HIT_HALF_H_GUI_PX) {
         return false;
      }
      boolean rightDir = labelX >= anchorX;
      float minX = rightDir ? (labelX - 10.0F) : (labelX - labelSpanPx - 4.0F);
      float maxX = rightDir ? (labelX + labelSpanPx + 4.0F) : (labelX + 10.0F);
      return mx >= minX && mx <= maxX;
   }
}
