package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中终焉 6.0 · T1.6-F 七法则跨维度共振数学与轨迹求解器（0-GC 包级私有助手）：
 * <p>承担 SA 4 断口拓扑分区与 8 扇区刚体错位向量求解、SE 3 时窗避心选址与真实历史残影抽取、
 * SE 5 48 柄东方太刀双态三维轨迹构建与曲线步进，以及与 GLSL 严格 1:1 同构的 16 段二次贝塞尔测向。</p>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusResonanceSolver {
   private final float[] scratchProj = new float[3];
   private final TerminusCausalHistory.PastPoseSample pastSampleScratch = new TerminusCausalHistory.PastPoseSample();

   TerminusResonanceField.FractureCommitResult buildSpatialPartition(
      TerminusResonanceField.SpatialPartition partition,
      TerminusCausalField causal,
      boolean allSixLawsResonated,
      float dirNormX,
      float dirNormY
   ) {
      partition.clear();
      partition.active = true;
      partition.entityId = causal.allocateExternalEntityId();
      partition.sequenceOrder = causal.allocateExternalSequenceOrder();
      partition.harmonicUpgraded = allSixLawsResonated;

      int copied = 0;
      for (int i = 0; i < TerminusCausalField.MAX_CUT_SCARS && copied < TerminusResonanceField.MAX_PARTITION_CUTS; i++) {
         TerminusCausalField.CutScar c = causal.cutAt(i);
         if (!c.isLive()) {
            continue;
         }
         partition.startX[copied] = c.startX;
         partition.startY[copied] = c.startY;
         partition.endX[copied] = c.endX;
         partition.endY[copied] = c.endY;
         partition.ctrlX[copied] = c.ctrlX;
         partition.ctrlY[copied] = c.ctrlY;
         copied++;
      }

      if (copied > 0) {
         partition.usedExistingCuts = true;
         partition.cutCount = copied;
         // 六律共鸣态下自动升格：若场上少于 3 道断口，补出一道黄金斜角切面形成 6 板块万象镜界裂解（主动避开生硬 90° 竖线）！
         if (partition.harmonicUpgraded && copied < 3) {
            float baseAng = (float)Math.atan2(
               partition.endY[0] - partition.startY[0],
               partition.endX[0] - partition.startX[0]
            );
            float extraAng = baseAng + (copied == 1 ? 1.08F : 1.78F);
            float distToVert = Math.abs(Math.abs(Mth.wrapDegrees((float)Math.toDegrees(extraAng))) - 90.0F);
            if (distToVert < 15.0F) {
               extraAng += 0.34F;
            }
            float halfL = 1.50F;
            partition.startX[copied] = -Mth.cos(extraAng) * halfL;
            partition.startY[copied] = -Mth.sin(extraAng) * halfL;
            partition.endX[copied] = Mth.cos(extraAng) * halfL;
            partition.endY[copied] = Mth.sin(extraAng) * halfL;
            partition.ctrlX[copied] = -Mth.sin(extraAng) * 0.16F;
            partition.ctrlY[copied] = Mth.cos(extraAng) * 0.16F;
            partition.cutCount = copied + 1;
         }
      } else {
         partition.usedExistingCuts = false;
         partition.cutCount = partition.harmonicUpgraded ? 3 : 2;
         float baseAng = (float)Math.atan2(
            Float.isFinite(dirNormY) ? dirNormY : 0.62F,
            Float.isFinite(dirNormX) ? dirNormX : 0.78F
         );
         float halfL = 1.48F;
         for (int c = 0; c < partition.cutCount; c++) {
            float a = baseAng + (c == 0 ? 0.0F : (c == 1 ? 1.24F : 2.28F));
            float curveSign = (c % 2 == 0) ? 1.0F : -1.0F;
            partition.startX[c] = -Mth.cos(a) * halfL;
            partition.startY[c] = -Mth.sin(a) * halfL;
            partition.endX[c] = Mth.cos(a) * halfL;
            partition.endY[c] = Mth.sin(a) * halfL;
            partition.ctrlX[c] = -Mth.sin(a) * (0.14F * curveSign);
            partition.ctrlY[c] = Mth.cos(a) * (0.14F * curveSign);
         }
      }

      // 为每个拓扑板块（3-bit sectorMask）分配互异刚体错位向量（和谐共鸣态增幅 1.22x）
      float amp = partition.harmonicUpgraded ? 0.145F : 0.118F;
      for (int s = 0; s < TerminusResonanceField.MAX_SECTORS; s++) {
         float vx = 0.0F;
         float vy = 0.0F;
         int usedCuts = Math.min(partition.cutCount, 3);
         for (int c = 0; c < usedCuts; c++) {
            float sign = ((s & (1 << c)) != 0) ? 1.0F : -1.0F;
            float cdx = partition.endX[c] - partition.startX[c];
            float cdy = partition.endY[c] - partition.startY[c];
            float len = Math.max(1.0E-4F, Mth.sqrt(cdx * cdx + cdy * cdy));
            float tx = cdx / len;
            float ty = cdy / len;
            float nx = -ty;
            float ny = tx;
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
         partition.baseOffX[s] = vx * amp * mod;
         partition.baseOffY[s] = vy * amp * mod;
         partition.baseRotRad[s] = (((s & 1) == 0) ? 1.0F : -1.0F) * (0.042F + 0.015F * (s % 3));
      }

      causal.pushExternalAction(TerminusCausalField.ActionKind.SPATIAL_FRACTURE, partition.entityId, 0);
      return new TerminusResonanceField.FractureCommitResult(
         partition.entityId,
         partition.usedExistingCuts,
         partition.cutCount,
         partition.harmonicUpgraded
      );
   }

   TerminusResonanceField.TimeWindowCommitResult buildTimeWindow(
      TerminusResonanceField.TimeWindow slot,
      TerminusResonanceField.TimeWindow[] allWindows,
      int displayIndex,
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
         for (int w = 0; w < TerminusResonanceField.MAX_TIME_WINDOWS; w++) {
            TerminusResonanceField.TimeWindow ow = allWindows[w];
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

      slot.clear();
      slot.active = true;
      slot.id = causal.allocateExternalEntityId();
      slot.displayIndex = displayIndex;
      slot.sequenceOrder = causal.allocateExternalSequenceOrder();
      slot.cx = bestX;
      slot.cy = bestY;
      slot.angleRad = (float)Math.atan2(bestY, bestX) + (float)(Math.PI * 0.5) + 0.18F;
      slot.halfLenNorm = 0.46F;
      slot.halfWidthNorm = 0.195F;
      slot.weight = 0.06F;
      slot.birthAgeSec = 0.0F;
      slot.linkedCutId = linkedCut;
      slot.linkedVortexId = linkedVortex;
      slot.capturedDeltaSec = 0.90F;

      this.captureFrozenPastShards(slot, shards, history);
      causal.pushExternalAction(TerminusCausalField.ActionKind.TIME_WINDOW, slot.id, linkedCut != 0 ? linkedCut : linkedVortex);
      return new TerminusResonanceField.TimeWindowCommitResult(
         slot.id, slot.displayIndex, slot.cx, slot.cy, slot.frozenShardCount, slot.capturedDeltaSec
      );
   }

   TerminusResonanceField.PhantomCommitResult buildPhantomVolley(
      TerminusResonanceField.PhantomVolley phantomVolley,
      TerminusResonanceField.TimeWindow[] timeWindows,
      float entryNormX,
      float entryNormY
   ) {
      phantomVolley.clear();
      phantomVolley.active = true;
      phantomVolley.elapsedSec = 0.0F;

      int liveWinCount = 0;
      TerminusResonanceField.TimeWindow w0 = null;
      TerminusResonanceField.TimeWindow w1 = null;
      for (int i = 0; i < TerminusResonanceField.MAX_TIME_WINDOWS; i++) {
         TerminusResonanceField.TimeWindow tw = timeWindows[i];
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
      phantomVolley.emergedFromTimeWindow = fromWindow;
      phantomVolley.bladeCount = TerminusResonanceField.MAX_PHANTOM_BLADES;

      if (fromWindow) {
         phantomVolley.primarySourceWindowId = w0.id;
         phantomVolley.primaryOriginNormX = w0.cx;
         phantomVolley.primaryOriginNormY = w0.cy;
         w0.portalFlarePulse = 1.0F;
         w0.phantomVolleyCount++;
         if (w1 != null) {
            w1.portalFlarePulse = 1.0F;
            w1.phantomVolleyCount++;
         }

         for (int i = 0; i < TerminusResonanceField.MAX_PHANTOM_BLADES; i++) {
            TerminusResonanceField.PhantomBlade b = phantomVolley.blades[i];
            b.clear();
            b.active = true;
            TerminusResonanceField.TimeWindow src = (w1 != null && (i & 1) == 1) ? w1 : w0;
            int localIdx = (w1 != null) ? (i / 2) : i;
            int localTotal = (w1 != null) ? (TerminusResonanceField.MAX_PHANTOM_BLADES / 2) : TerminusResonanceField.MAX_PHANTOM_BLADES;
            int wave = localIdx % 3;
            float frac = (float)localIdx / Math.max(1.0F, (float)(localTotal - 1));

            b.tier = (i % 8 == 0) ? 0 : ((i % 2 == 0) ? 1 : 2);
            b.emergedFromWindow = true;
            b.sourceWindowId = src.id;
            b.delaySec = wave * 0.42F + frac * 0.56F;
            b.durationSec = 1.32F + (i % 4) * 0.09F;
            b.scale = b.tier == 0 ? 1.24F : (b.tier == 1 ? 0.98F : 0.78F);
            b.rollPhaseRad = i * 1.17F;
            b.rollSpeedRad = (i % 2 == 0 ? 1.0F : -1.0F) * (2.6F + (i % 4) * 0.65F);

            float slitU = ((localIdx * 0.618034F) % 1.0F) * 2.0F - 1.0F;
            float cosA = Mth.cos(src.angleRad);
            float sinA = Mth.sin(src.angleRad);
            b.p0x = src.cx + cosA * (slitU * src.halfLenNorm * 0.68F);
            b.p0y = src.cy + sinA * (slitU * src.halfLenNorm * 0.68F);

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
         phantomVolley.primarySourceWindowId = 0;
         phantomVolley.primaryOriginNormX = 0.0F;
         phantomVolley.primaryOriginNormY = 0.0F;
         float baseAng = Float.isFinite(entryNormX) && Float.isFinite(entryNormY)
            ? (float)Math.atan2(entryNormY, entryNormX)
            : 0.35F;
         for (int i = 0; i < TerminusResonanceField.MAX_PHANTOM_BLADES; i++) {
            TerminusResonanceField.PhantomBlade b = phantomVolley.blades[i];
            b.clear();
            b.active = true;
            int wave = i % 3;
            float ang = baseAng + (float)i * (Mth.TWO_PI / (float)TerminusResonanceField.MAX_PHANTOM_BLADES) + wave * 0.14F;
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

      return new TerminusResonanceField.PhantomCommitResult(
         fromWindow,
         phantomVolley.primarySourceWindowId,
         phantomVolley.bladeCount,
         phantomVolley.primaryOriginNormX,
         phantomVolley.primaryOriginNormY
      );
   }

   void tickEntities(
      float dt,
      TerminusResonanceField.SpatialPartition partition,
      TerminusResonanceField.TimeWindow[] timeWindows,
      TerminusResonanceField.PhantomVolley phantomVolley,
      TerminusResonanceField.VoidZone voidZone,
      float winBirthSec,
      float zoneBirthSec,
      float softCloseSec,
      float reverseCloseSec
   ) {
      if (partition.active) {
         if (partition.closing) {
            partition.closeElapsedSec += dt;
            float dur = partition.reverseClosing ? reverseCloseSec : softCloseSec;
            float u = Mth.clamp(partition.closeElapsedSec / dur, 0.0F, 1.0F);
            float ease = 1.0F - (u * u * (3.0F - 2.0F * u));
            partition.plateSplitMix = partition.closeStartMix * ease;
            partition.seamGlow = ease * 0.72F;
            partition.snapFlash = 0.0F;
            if (u >= 1.0F) {
               partition.clear();
            }
         } else {
            partition.elapsedSec += dt;
            float u = Mth.clamp(partition.elapsedSec / TerminusResonanceField.PARTITION_TOTAL_SEC, 0.0F, 1.0F);
            this.applyPartitionPhaseAt(partition, u);
            if (u >= 1.0F) {
               partition.clear();
            }
         }
         if (partition.active) {
            float m = partition.plateSplitMix;
            for (int s = 0; s < TerminusResonanceField.MAX_SECTORS; s++) {
               partition.curOffX[s] = partition.baseOffX[s] * m;
               partition.curOffY[s] = partition.baseOffY[s] * m;
               partition.curRotRad[s] = partition.baseRotRad[s] * m;
            }
         }
      }

      for (int i = 0; i < TerminusResonanceField.MAX_TIME_WINDOWS; i++) {
         TerminusResonanceField.TimeWindow tw = timeWindows[i];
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
            float dur = tw.reverseClosing ? reverseCloseSec : softCloseSec;
            float u = Mth.clamp(tw.closeElapsedSec / dur, 0.0F, 1.0F);
            tw.weight = tw.closeStartWeight * (1.0F - u * u * (3.0F - 2.0F * u));
            if (u >= 1.0F) {
               tw.clear();
            }
         } else {
            float u = Mth.clamp(tw.birthAgeSec / winBirthSec, 0.0F, 1.0F);
            tw.weight = u * u * (3.0F - 2.0F * u);
         }
      }

      if (phantomVolley.active) {
         phantomVolley.elapsedSec += dt;
         this.updatePhantomBladesAt(phantomVolley, phantomVolley.elapsedSec);
         if (phantomVolley.elapsedSec >= TerminusResonanceField.PHANTOM_TOTAL_SEC) {
            phantomVolley.clear();
         }
      }

      if (voidZone.active) {
         voidZone.birthAgeSec += dt;
         float moveK = 1.0F - (float)Math.exp(-dt * 8.0);
         voidZone.cx = Mth.lerp(moveK, voidZone.cx, voidZone.targetCx);
         voidZone.cy = Mth.lerp(moveK, voidZone.cy, voidZone.targetCy);
         if (voidZone.pulseGlow > 0.001F) {
            voidZone.pulseGlow *= (float)Math.exp(-dt * 3.2);
            if (voidZone.pulseGlow < 0.002F) {
               voidZone.pulseGlow = 0.0F;
            }
         }
         if (voidZone.closing) {
            voidZone.closeElapsedSec += dt;
            float dur = voidZone.reverseClosing ? reverseCloseSec : softCloseSec;
            float u = Mth.clamp(voidZone.closeElapsedSec / dur, 0.0F, 1.0F);
            float ease = 1.0F - (u * u * (3.0F - 2.0F * u));
            voidZone.weight = voidZone.closeStartWeight * ease;
            voidZone.curRadiusNorm = voidZone.radiusNorm * (0.24F + 0.76F * ease);
            if (u >= 1.0F) {
               voidZone.clear();
            }
         } else {
            float u = Mth.clamp(voidZone.birthAgeSec / zoneBirthSec, 0.0F, 1.0F);
            float ease = u * u * (3.0F - 2.0F * u);
            voidZone.weight = ease;
            voidZone.curRadiusNorm = voidZone.radiusNorm * (0.18F + 0.82F * ease);
         }
      }
   }

   void populateDebugFracture(TerminusResonanceField field, TerminusCausalField causal, float cycleU) {
      causal.populateDebugCutThenRift();
      field.commitSpatialFracture(causal, -0.55F, 0.45F, 0.78F, 0.625F);
      float u = Mth.clamp(cycleU, 0.0F, 0.999F);
      TerminusResonanceField.SpatialPartition part = field.partition();
      part.elapsedSec = u * TerminusResonanceField.PARTITION_TOTAL_SEC;
      this.applyPartitionPhaseAt(part, u);
      float m = part.plateSplitMix;
      for (int s = 0; s < TerminusResonanceField.MAX_SECTORS; s++) {
         part.curOffX[s] = part.baseOffX[s] * m;
         part.curOffY[s] = part.baseOffY[s] * m;
         part.curRotRad[s] = part.baseRotRad[s] * m;
      }
   }

   void populateDebugTimePhantom(
      TerminusResonanceField field,
      TerminusCausalField causal,
      TerminusShardField shards,
      TerminusCausalHistory history,
      float cycleU
   ) {
      boolean alreadySetup = field.activeTimeWindowCount() > 0 && field.phantomVolley().active
         && field.phantomVolley().emergedFromTimeWindow && !field.hasActiveVoidZone() && !field.isAllSixLawsResonated();
      if (!alreadySetup) {
         causal.populateDebugCutThenRift();
         field.resetSessionImmediate();
         field.commitCausalityCollapse(causal, shards, history, 0.72F, 0.48F, -0.78F, -0.625F);
         field.forceFullBirthWeights();
         field.commitPhantomJudgement(causal, shards, -0.65F, -0.30F);
      }
      float t = Mth.clamp(cycleU, 0.05F, 0.95F) * TerminusResonanceField.PHANTOM_TOTAL_SEC;
      field.phantomVolley().elapsedSec = t;
      this.updatePhantomBladesAt(field.phantomVolley(), t);
      if (field.timeWindowAt(0).active) {
         field.timeWindowAt(0).portalFlarePulse = 0.85F;
      }
   }

   void populateDebugVoidZone(
      TerminusResonanceField field,
      TerminusCausalField causal,
      TerminusShardField shards,
      TerminusCausalHistory history,
      float cycleU
   ) {
      boolean alreadySetup = field.activeTimeWindowCount() > 0 && field.phantomVolley().active
         && field.hasActiveVoidZone() && !field.isAllSixLawsResonated();
      if (!alreadySetup) {
         causal.populateDebugCutThenRift();
         field.resetSessionImmediate();
         field.commitCausalityCollapse(causal, shards, history, 0.72F, 0.48F, -0.78F, -0.625F);
         field.commitPhantomJudgement(causal, shards, -0.65F, -0.30F);
         field.commitVoidDominion(causal, -0.68F, -0.18F, 0.92F, 0.28F);
         field.forceFullBirthWeights();
      }
      float t = Mth.clamp(cycleU, 0.05F, 0.95F) * TerminusResonanceField.PHANTOM_TOTAL_SEC;
      field.phantomVolley().elapsedSec = t;
      this.updatePhantomBladesAt(field.phantomVolley(), t);
      if (field.timeWindowAt(0).active) {
         field.timeWindowAt(0).portalFlarePulse = 0.75F;
      }
   }

   void applyPartitionPhaseAt(TerminusResonanceField.SpatialPartition partition, float u) {
      float splitUp = TerminusTooltipProjection.smoothstep(0.10F, 0.38F, u);
      float splitDown = 1.0F - TerminusTooltipProjection.smoothstep(0.72F, 0.97F, u);
      partition.plateSplitMix = (u >= 0.985F) ? 0.0F : (splitUp * splitDown);
      partition.seamGlow = TerminusTooltipProjection.smoothstep(0.02F, 0.16F, u)
         * (1.0F - TerminusTooltipProjection.smoothstep(0.92F, 1.0F, u));
      partition.snapFlash = (float)Math.exp(-Math.pow((u - 0.94F) / 0.032F, 2.0));
   }

   void updatePhantomBladesAt(TerminusResonanceField.PhantomVolley volley, float elapsed) {
      for (int i = 0; i < volley.bladeCount; i++) {
         TerminusResonanceField.PhantomBlade b = volley.blades[i];
         if (!b.active) {
            continue;
         }
         float localT = (elapsed - b.delaySec) / Math.max(0.25F, b.durationSec);
         if (localT <= 0.0F || localT >= 1.0F) {
            b.alpha = 0.0F;
            b.trailCount = 0;
            continue;
         }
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

         b.trailCount = TerminusResonanceField.PHANTOM_TRAIL_SAMPLES;
         float trailSpan = 0.25F;
         for (int k = 0; k < TerminusResonanceField.PHANTOM_TRAIL_SAMPLES; k++) {
            float frac = (float)k / (float)(TerminusResonanceField.PHANTOM_TRAIL_SAMPLES - 1);
            float su = Math.max(0.0F, u - frac * trailSpan);
            b.trailNormX[k] = evalCubic(b.p0x, b.p1x, b.p2x, b.p3x, su);
            b.trailNormY[k] = evalCubic(b.p0y, b.p1y, b.p2y, b.p3y, su);
         }
      }
   }

   private void captureFrozenPastShards(
      TerminusResonanceField.TimeWindow slot,
      TerminusShardField shards,
      TerminusCausalHistory history
   ) {
      slot.frozenShardCount = 0;
      float bhCx = shards.centerX();
      float bhCy = shards.centerY();
      float clusterR = Math.max(shards.clusterRadius(), 48.0F);
      float winGuiX = bhCx + slot.cx * clusterR;
      float winGuiY = bhCy - slot.cy * clusterR;
      int limit = Math.min(shards.coreCount() + shards.loreCount(), TerminusCausalHistory.MAX_TRACKED_SHARDS);

      float maxDelta = 0.0F;
      for (int i = 0; i < limit && slot.frozenShardCount < TerminusResonanceField.MAX_FROZEN_SHARDS_PER_WIN; i++) {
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
         TerminusResonanceField.FrozenPastShard dst = slot.frozenShards[slot.frozenShardCount++];
         dst.active = true;
         dst.shardSlot = i;
         if (gotPast) {
            dst.pastOffGuiX = this.pastSampleScratch.curOffX;
            dst.pastOffGuiY = this.pastSampleScratch.curOffY;
            dst.pastRotRad = this.pastSampleScratch.curRotRad;
            dst.timeDeltaSec = this.pastSampleScratch.deltaSec;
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

   /** 与 GLSL 严格同构的 16 段二次贝塞尔有符号侧向判定（+1/-1）。 */
   static float evalBezierSignedSide(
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
