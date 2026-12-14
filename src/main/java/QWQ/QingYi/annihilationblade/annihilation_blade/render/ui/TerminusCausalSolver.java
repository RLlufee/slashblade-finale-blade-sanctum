package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中终焉 6.0 · T1.6-D 持久化空间因果干涉几何求解器（0-GC 包级私有助手）：
 * <p>严格保持与原 {@link TerminusCausalField} 1:1 逐指令等价的执行顺序：
 * 承担断空非退化引力弯折控制点反解（顺序 B）、裂界避心黄金区间吸附与独立落位选址（顺序 A），
 * 以及 260 片外围微镜对持久断口/涡眼的物理响应场采样。</p>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusCausalSolver {
   private final float[] scratchXY = new float[2];
   private final float[] scratchTan = new float[2];
   private final float[] scratchProj = new float[3];

   TerminusCausalField.DankongCommitResult commitDankong(
      TerminusCausalField field,
      TerminusCausalField.RiftVortex[] vortices,
      float cutHalfLen,
      float entryNormX,
      float entryNormY,
      float dirNormX,
      float dirNormY
   ) {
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
      float nx = -dy;
      float ny = dx;

      float rawOff = Float.isFinite(entryNormX) && Float.isFinite(entryNormY)
         ? (entryNormX * nx + entryNormY * ny)
         : 0.0F;
      float signedOff = Mth.clamp(rawOff * 0.38F, -0.30F, 0.30F);
      float midX = nx * signedOff;
      float midY = ny * signedOff;

      float p0x = midX - dx * cutHalfLen;
      float p0y = midY - dy * cutHalfLen;
      float p1x = midX + dx * cutHalfLen;
      float p1y = midY + dy * cutHalfLen;

      TerminusCausalField.RiftVortex bestVortex = null;
      float bestDist = Float.MAX_VALUE;
      float bestS = 0.0F;
      float bestDPerp = 0.0F;
      for (int i = 0; i < TerminusCausalField.MAX_RIFT_VORTICES; i++) {
         TerminusCausalField.RiftVortex v = vortices[i];
         if (!v.isLive()) {
            continue;
         }
         float rx = v.cx - midX;
         float ry = v.cy - midY;
         float s = rx * dx + ry * dy;
         float dPerp = rx * nx + ry * ny;
         float absPerp = Math.abs(dPerp);
         float captureR = Math.max(v.radius * 2.35F, 1.08F);
         if (Math.abs(s) <= cutHalfLen * 0.88F && absPerp <= captureR && absPerp < bestDist) {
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
         bendT = Mth.clamp((bestS + cutHalfLen) / (2.0F * cutHalfLen), 0.24F, 0.76F);
         float baseX = p0x + (p1x - p0x) * bendT;
         float baseY = p0y + (p1y - p0y) * bendT;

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

         float omt = 1.0F - bendT;
         float denom = Math.max(2.0F * bendT * omt, 0.25F);
         ctrlX = (qx - omt * omt * p0x - bendT * bendT * p1x) / denom;
         ctrlY = (qy - omt * omt * p0y - bendT * bendT * p1y) / denom;
         float ctrlOffX = ctrlX - midX;
         float ctrlOffY = ctrlY - midY;
         float ctrlOffLen = Mth.sqrt(ctrlOffX * ctrlOffX + ctrlOffY * ctrlOffY);
         if (ctrlOffLen > 1.08F) {
            float clampScale = 1.08F / ctrlOffLen;
            ctrlX = midX + ctrlOffX * clampScale;
            ctrlY = midY + ctrlOffY * clampScale;
         }

         bendStrength = Mth.clamp(pullDist / 0.52F, 0.55F, 1.0F);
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

      TerminusCausalField.CutScar slot = field.allocateCutSlotInternal();
      slot.clear();
      slot.active = true;
      slot.id = field.allocateExternalEntityId();
      slot.displayIndex = field.allocateCutDisplayIndexInternal();
      slot.sequenceOrder = field.allocateExternalSequenceOrder();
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

      field.pushActionRecordInternal(TerminusCausalField.ActionKind.DANKONG_CUT, slot.id, deflectedByVortexId, prevVortexSlicedBy);
      field.refreshOrderNormsInternal();

      return new TerminusCausalField.DankongCommitResult(
         slot.id, bestVortex != null, deflectedByVortexId, bendAngleRad, dx, dy, impactX, impactY
      );
   }

   TerminusCausalField.WorldRiftCommitResult commitWorldRift(
      TerminusCausalField field,
      TerminusCausalField.CutScar[] cuts,
      TerminusCausalField.RiftVortex[] vortices,
      float defaultRadius,
      float independentRadius,
      float entryNormX,
      float entryNormY,
      float dirNormX,
      float dirNormY
   ) {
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

      TerminusCausalField.CutScar bestCut = null;
      float bestScore = Float.MAX_VALUE;
      float bestT = 0.30F;
      for (int i = 0; i < TerminusCausalField.MAX_CUT_SCARS; i++) {
         TerminusCausalField.CutScar c = cuts[i];
         if (!c.isLive()) {
            continue;
         }
         c.projectPoint(ex, ey, this.scratchProj);
         float distToEntry = this.scratchProj[0];
         float projT = this.scratchProj[1];
         float candidateT = this.pickBestAnchorTOnCut(c, vortices, projT);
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
         radius = defaultRadius;
         anchoredCutId = bestCut.id;
         prevCutCapturedBy = bestCut.capturedByVortexId;
      } else {
         float baseAng = Mth.sqrt(ex * ex + ey * ey) > 0.12F
            ? (float)Math.atan2(ey, ex)
            : (float)Math.atan2(-dy, -dx);
         float bestAng = baseAng;
         float bestClear = -1.0F;
         for (int k = 0; k < 8; k++) {
            float candAng = baseAng + (k == 0 ? 0.0F : ((k & 1) == 1 ? 1.0F : -1.0F) * ((k + 1) / 2) * 0.58F);
            float candX = Mth.cos(candAng) * 0.62F;
            float candY = Mth.sin(candAng) * 0.62F;
            float minD = minDistToLiveVortices(vortices, candX, candY);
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
         radius = independentRadius;
      }

      TerminusCausalField.RiftVortex slot = field.allocateVortexSlotInternal();
      slot.clear();
      slot.active = true;
      slot.id = field.allocateExternalEntityId();
      slot.displayIndex = field.allocateVortexDisplayIndexInternal();
      slot.sequenceOrder = field.allocateExternalSequenceOrder();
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

      field.pushActionRecordInternal(TerminusCausalField.ActionKind.WORLD_RIFT_VORTEX, slot.id, anchoredCutId, prevCutCapturedBy);

      return new TerminusCausalField.WorldRiftCommitResult(slot.id, bestCut != null, anchoredCutId, vx, vy, guideX, guideY);
   }

   void sampleMicroFieldResponse(
      TerminusCausalField.CutScar[] cuts,
      TerminusCausalField.RiftVortex[] vortices,
      float shardGuiX,
      float shardGuiY,
      float bhCenterX,
      float bhCenterY,
      float clusterR,
      float visAlpha,
      float[] outOffRotFlash
   ) {
      float nx = (shardGuiX - bhCenterX) / clusterR;
      float ny = -(shardGuiY - bhCenterY) / clusterR;
      float offNx = 0.0F;
      float offNy = 0.0F;
      float rot = 0.0F;
      float flash = 0.0F;

      for (int i = 0; i < TerminusCausalField.MAX_CUT_SCARS; i++) {
         TerminusCausalField.CutScar c = cuts[i];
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
            offNx += this.scratchTan[0] * (side * 0.11F * w);
            offNy += this.scratchTan[1] * (side * 0.11F * w);
            rot += side * 0.28F * w;
            flash = Math.max(flash, w * 0.72F);
         }
      }

      for (int i = 0; i < TerminusCausalField.MAX_RIFT_VORTICES; i++) {
         TerminusCausalField.RiftVortex v = vortices[i];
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

   private float pickBestAnchorTOnCut(
      TerminusCausalField.CutScar cut,
      TerminusCausalField.RiftVortex[] vortices,
      float preferredT
   ) {
      float clampedPref = Mth.clamp(preferredT, 0.22F, 0.78F);
      float bestT = clampedPref;
      float bestCost = Float.MAX_VALUE;
      for (int k = 0; k <= 14; k++) {
         float t = 0.22F + (0.56F * k) / 14.0F;
         cut.evalPoint(t, this.scratchXY);
         float r = Mth.sqrt(this.scratchXY[0] * this.scratchXY[0] + this.scratchXY[1] * this.scratchXY[1]);
         float centerPenalty = r < 0.44F ? (0.44F - r) * 5.2F : (r > 0.92F ? (r - 0.92F) * 2.2F : 0.0F);
         float minVortexDist = minDistToLiveVortices(vortices, this.scratchXY[0], this.scratchXY[1]);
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

   private static float minDistToLiveVortices(TerminusCausalField.RiftVortex[] vortices, float nx, float ny) {
      float minD = Float.MAX_VALUE;
      for (int i = 0; i < TerminusCausalField.MAX_RIFT_VORTICES; i++) {
         TerminusCausalField.RiftVortex v = vortices[i];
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
}
