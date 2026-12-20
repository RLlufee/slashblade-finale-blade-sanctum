package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 交互式黑洞碎镜 Tooltip · Pass Z2A / Z2B 共振 GPU 解析立体几何发射器（0-GC 包级私有助手）：
 * <p>承载全部 6 类 {@code ab_tooltip_resonance_geo} 几何图元的顶点批处理发射：
 * Kind 0/1 东方反曲太刀与水墨丝绸长剑气拖尾、Kind 2/3 锻造黑曜鎏金 3D 因果锁链与六芒锚扣/星珠、
 * Kind 4/5 双层全息琥珀过去残影玻璃切片与弯曲时序光丝。</p>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusResonanceGeoEmitter {
   private final float[] tmpNodeX = new float[8];
   private final float[] tmpNodeY = new float[8];
   private final float[] tmpPtScratch = new float[2];
   private final float[] tmpPolyPxX = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] tmpPolyPxY = new float[TerminusShardField.MAX_POLY_VERTS];

   int emitChronoPastGhosts(
      BufferBuilder bb,
      TerminusResonanceField res,
      TerminusShardField field,
      float poseTx,
      float poseTy,
      float scaleX,
      float scaleY,
      int fbH,
      float guiScale,
      float timeSec
   ) {
      int triCount = 0;
      float bhCxGui = field.centerX();
      float bhCyGui = field.centerY();

      for (int wi = 0; wi < TerminusResonanceField.MAX_TIME_WINDOWS; wi++) {
         TerminusResonanceField.TimeWindow tw = res.timeWindowAt(wi);
         if (!tw.active || tw.weight <= 0.04F || tw.frozenShardCount <= 0) {
            continue;
         }
         float winA = tw.weight;
         for (int fi = 0; fi < tw.frozenShardCount; fi++) {
            TerminusResonanceField.FrozenPastShard fp = tw.frozenShards[fi];
            if (!fp.active || fp.shardSlot < 0 || fp.shardSlot >= field.activeCount()) {
               continue;
            }
            TerminusShardField.Shard live = field.shardAt(fp.shardSlot);
            if (!live.active || live.vertexCount < 3) {
               continue;
            }
            float pulse = 0.84F + 0.16F * Mth.sin(timeSec * 3.0F + wi * 1.9F + fi);

            // 1a. 绘出两层全息琥珀时序残影玻璃切片（Layer 1=T-0.45s 过渡拖影, Layer 0=T-0.90s 主冻结残影）
            for (int layer = 1; layer >= 0; layer--) {
               float gx = bhCxGui + (layer == 0 ? fp.pastOffGuiX : fp.midOffGuiX);
               float gy = bhCyGui + (layer == 0 ? fp.pastOffGuiY : fp.midOffGuiY);
               float gRot = (layer == 0) ? fp.pastRotRad : fp.midRotRad;
               float cxPx = (gx + poseTx) * scaleX;
               float cyPx = fbH - (gy + poseTy) * scaleY;
               int nVerts = Math.min(live.vertexCount, TerminusShardField.MAX_POLY_VERTS);
               float cosR = Mth.cos(gRot);
               float sinR = Mth.sin(gRot);
               float sc = live.curScale;
               for (int v = 0; v < nVerts; v++) {
                  float lx = live.polyX[v] * sc;
                  float ly = live.polyY[v] * sc;
                  float vxGui = gx + (lx * cosR - ly * sinR);
                  float vyGui = gy + (lx * sinR + ly * cosR);
                  this.tmpPolyPxX[v] = (vxGui + poseTx) * scaleX;
                  this.tmpPolyPxY[v] = fbH - (vyGui + poseTy) * scaleY;
               }
               float inradPx = Math.max(4.0F, live.inradiusGui * sc * guiScale);
               float a = winA * 0.86F * pulse;
               int hwEnc = Math.round(inradPx * 100.0F);
               for (int v = 0; v < nVerts; v++) {
                  int vn = (v + 1) % nVerts;
                  emitGeoVert(bb, cxPx, cyPx, 4.0F, 0.96F, 0.76F, 0.36F, a, inradPx, 0.0F, layer, 0, hwEnc, 0, 1.0F, 0.0F, 1.0F);
                  emitGeoVert(bb, this.tmpPolyPxX[v], this.tmpPolyPxY[v], 4.0F, 0.96F, 0.76F, 0.36F, a, 0.0F, 1.0F, layer, 0, hwEnc, 0, 1.0F, 0.0F, 1.0F);
                  emitGeoVert(bb, this.tmpPolyPxX[vn], this.tmpPolyPxY[vn], 4.0F, 0.96F, 0.76F, 0.36F, a, 0.0F, 1.0F, layer, 0, hwEnc, 0, 1.0F, 0.0F, 1.0F);
                  triCount++;
               }
            }

            // 1b. 绘出弯曲的“T-0.9s 过去 → T-0.45s 中段 → 当前实时碎镜”全息时序轨迹光丝（Kind 5）
            float p0x = (bhCxGui + fp.pastOffGuiX + poseTx) * scaleX;
            float p0y = fbH - (bhCyGui + fp.pastOffGuiY + poseTy) * scaleY;
            float p1x = (bhCxGui + fp.midOffGuiX + poseTx) * scaleX;
            float p1y = fbH - (bhCyGui + fp.midOffGuiY + poseTy) * scaleY;
            float p2x = (live.curX + poseTx) * scaleX;
            float p2y = fbH - (live.curY + poseTy) * scaleY;
            float spanPx = Mth.sqrt((p2x - p0x) * (p2x - p0x) + (p2y - p0y) * (p2y - p0y));
            if (spanPx > 10.0F * guiScale) {
               float cx = 2.0F * p1x - 0.5F * (p0x + p2x);
               float cy = 2.0F * p1y - 0.5F * (p0y + p2y);
               float hwRibbon = 2.4F * guiScale;
               final int segs = 10;
               float prevX = p0x;
               float prevY = p0y;
               for (int s = 1; s <= segs; s++) {
                  float u0 = (float)(s - 1) / (float)segs;
                  float u1 = (float)s / (float)segs;
                  float omt = 1.0F - u1;
                  float curX = omt * omt * p0x + 2.0F * omt * u1 * cx + u1 * u1 * p2x;
                  float curY = omt * omt * p0y + 2.0F * omt * u1 * cy + u1 * u1 * p2y;
                  triCount += emitGeoRibbonSeg(bb, prevX, prevY, curX, curY, hwRibbon, hwRibbon, 5.0F,
                     0.98F, 0.78F, 0.36F, winA * 0.78F, u0, u1, 0, 0, Math.round(hwRibbon * 100.0F), 0, fi * 0.7F);
                  prevX = curX;
                  prevY = curY;
               }
            }
         }
      }
      return triCount;
   }

   int emitPhantomBladesLayer(
      BufferBuilder bb,
      TerminusResonanceField res,
      float bhCxPx,
      float bhCyPx,
      float rPxX,
      float rPxY,
      float guiScale,
      boolean frontLayer
   ) {
      TerminusResonanceField.PhantomVolley volley = res.phantomVolley();
      if (!volley.active || volley.bladeCount <= 0) {
         return 0;
      }
      int triCount = 0;
      for (int i = 0; i < volley.bladeCount; i++) {
         TerminusResonanceField.PhantomBlade b = volley.blades[i];
         if (!b.active || b.alpha <= 0.015F) {
            continue;
         }
         boolean isBladeFront = b.curDepthZ >= 0.0F;
         if (isBladeFront != frontLayer) {
            continue;
         }
         // 3D 透视缩放 + 破门初段丝滑拔出（杜绝 Ψ-0k 门框处堆叠爆白！）
         float perspScale = Mth.lerp((b.curDepthZ + 1.0F) * 0.5F, 0.76F, 1.14F);
         float emergeScale = b.emergedFromWindow ? Mth.lerp(TerminusTooltipProjection.smoothstep(0.0F, 0.16F, b.progress), 0.42F, 1.0F) : 1.0F;
         float effScale = b.scale * perspScale * emergeScale;

         float rTint;
         float gTint;
         float bTint;
         if (b.tier == 0) {
            rTint = 1.00F; gTint = 0.70F; bTint = 0.18F; // 终焉母刃：纯正黑曜鎏金
         } else if (b.tier == 1) {
            rTint = 0.18F; gTint = 0.92F; bTint = 1.00F; // 断空子刃：空间冰青
         } else {
            rTint = 0.54F; gTint = 0.32F; bTint = 1.00F; // 虚空星针：电光靛紫
         }

         // 2a. 水墨丝绸空间裂痕剑气长拖尾（Kind 1，平滑收尖无锯齿！）
         if (b.trailCount >= 2) {
            float maxTailHw = (b.tier == 0 ? 4.4F : (b.tier == 1 ? 3.2F : 2.3F)) * effScale * guiScale;
            for (int k = 0; k < b.trailCount - 1; k++) {
               float u0 = 1.0F - (float)k / (float)(b.trailCount - 1);
               float u1 = 1.0F - (float)(k + 1) / (float)(b.trailCount - 1);
               float x0 = bhCxPx + b.trailNormX[k] * rPxX;
               float y0 = bhCyPx + b.trailNormY[k] * rPxY;
               float x1 = bhCxPx + b.trailNormX[k + 1] * rPxX;
               float y1 = bhCyPx + b.trailNormY[k + 1] * rPxY;
               triCount += emitGeoRibbonSeg(bb, x1, y1, x0, y0, maxTailHw, maxTailHw, 1.0F,
                  rTint, gTint, bTint, b.alpha * 0.84F, u1, u0, b.tier, 0, Math.round(maxTailHw * 100.0F), 0, i * 0.31F);
            }
         }

         // 2b. 东方拔刀剑·反曲太刀（Kind 0：6.4:1 修长凌厉纵横比，片元精雕反曲 Sori + 切先 + 菱形刀镡 + 刃纹！）
         float bx = bhCxPx + b.curNormX * rPxX;
         float by = bhCyPx + b.curNormY * rPxY;
         float dirX = b.dirNormX;
         float dirY = b.dirNormY;
         float perpX = -dirY;
         float perpY = dirX;

         float halfLenPx = (b.tier == 0 ? 34.0F : (b.tier == 1 ? 26.0F : 19.5F)) * effScale * guiScale;
         float halfWidPx = (b.tier == 0 ? 5.6F : (b.tier == 1 ? 4.3F : 3.2F)) * effScale * guiScale;

         float tailX = bx - dirX * halfLenPx;
         float tailY = by - dirY * halfLenPx;
         float tipX = bx + dirX * halfLenPx;
         float tipY = by + dirY * halfLenPx;

         float rollWrap = ((b.rollPhaseRad % Mth.TWO_PI) + Mth.TWO_PI) % Mth.TWO_PI;
         int rollEnc = Mth.clamp(Math.round((rollWrap / Mth.TWO_PI) * 7999.0F), 0, 7999);
         int metaA = b.tier * 8000 + rollEnc;
         int depthEnc = Mth.clamp(Math.round((b.curDepthZ + 1.0F) * 10000.0F), 0, 20000);
         int hwEnc = Mth.clamp(Math.round(halfWidPx * 100.0F), 50, 32000);
         int pulseEnc = Mth.clamp(Math.round(Mth.clamp(1.0F - b.progress * 0.7F, 0.25F, 1.0F) * 10000.0F), 0, 15000);
         float scaleNorm = Mth.clamp(effScale * 0.5F, 0.1F, 1.0F);

         float v0x = tailX - perpX * halfWidPx, v0y = tailY - perpY * halfWidPx;
         float v1x = tailX + perpX * halfWidPx, v1y = tailY + perpY * halfWidPx;
         float v2x = tipX + perpX * halfWidPx,  v2y = tipY + perpY * halfWidPx;
         float v3x = tipX - perpX * halfWidPx,  v3y = tipY - perpY * halfWidPx;

         emitGeoVert(bb, v0x, v0y, 0.0F, rTint, gTint, bTint, b.alpha, -1.0F, -1.0F, metaA, depthEnc, hwEnc, pulseEnc, dirX, dirY, scaleNorm);
         emitGeoVert(bb, v1x, v1y, 0.0F, rTint, gTint, bTint, b.alpha, -1.0F,  1.0F, metaA, depthEnc, hwEnc, pulseEnc, dirX, dirY, scaleNorm);
         emitGeoVert(bb, v2x, v2y, 0.0F, rTint, gTint, bTint, b.alpha,  1.0F,  1.0F, metaA, depthEnc, hwEnc, pulseEnc, dirX, dirY, scaleNorm);
         emitGeoVert(bb, v0x, v0y, 0.0F, rTint, gTint, bTint, b.alpha, -1.0F, -1.0F, metaA, depthEnc, hwEnc, pulseEnc, dirX, dirY, scaleNorm);
         emitGeoVert(bb, v2x, v2y, 0.0F, rTint, gTint, bTint, b.alpha,  1.0F,  1.0F, metaA, depthEnc, hwEnc, pulseEnc, dirX, dirY, scaleNorm);
         emitGeoVert(bb, v3x, v3y, 0.0F, rTint, gTint, bTint, b.alpha,  1.0F, -1.0F, metaA, depthEnc, hwEnc, pulseEnc, dirX, dirY, scaleNorm);
         triCount += 2;
      }
      return triCount;
   }

   int emitEchoCausalChains(
      BufferBuilder bb,
      TerminusResonanceField res,
      TerminusCausalField causal,
      float bhCxPx,
      float bhCyPx,
      float rPxX,
      float rPxY,
      float guiScale
   ) {
      float chainMix = res.echoChainMix();
      if (chainMix <= 0.01F) {
         return 0;
      }
      int nodeCount = 0;
      for (int wi = 0; wi < TerminusResonanceField.MAX_TIME_WINDOWS && nodeCount < 6; wi++) {
         TerminusResonanceField.TimeWindow tw = res.timeWindowAt(wi);
         if (tw.active && tw.weight > 0.05F) {
            this.tmpNodeX[nodeCount] = bhCxPx + tw.cx * rPxX;
            this.tmpNodeY[nodeCount] = bhCyPx + tw.cy * rPxY;
            nodeCount++;
         }
      }
      for (int vi = 0; vi < TerminusCausalField.MAX_RIFT_VORTICES && nodeCount < 6; vi++) {
         TerminusCausalField.RiftVortex v = causal.vortexAt(vi);
         if (v.active && v.weight > 0.05F) {
            this.tmpNodeX[nodeCount] = bhCxPx + v.cx * rPxX;
            this.tmpNodeY[nodeCount] = bhCyPx + v.cy * rPxY;
            nodeCount++;
         }
      }
      for (int ci = 0; ci < TerminusCausalField.MAX_CUT_SCARS && nodeCount < 6; ci++) {
         TerminusCausalField.CutScar c = causal.cutAt(ci);
         if (c.active && c.weight > 0.05F) {
            c.evalPoint(0.18F, this.tmpPtScratch);
            this.tmpNodeX[nodeCount] = bhCxPx + this.tmpPtScratch[0] * rPxX;
            this.tmpNodeY[nodeCount] = bhCyPx + this.tmpPtScratch[1] * rPxY;
            nodeCount++;
            if (nodeCount < 6) {
               c.evalPoint(0.82F, this.tmpPtScratch);
               this.tmpNodeX[nodeCount] = bhCxPx + this.tmpPtScratch[0] * rPxX;
               this.tmpNodeY[nodeCount] = bhCyPx + this.tmpPtScratch[1] * rPxY;
               nodeCount++;
            }
         }
      }
      if (nodeCount < 2) {
         return 0;
      }

      // 按相对黑洞中心的极角升序排列外围锚点
      for (int i = 0; i < nodeCount - 1; i++) {
         for (int j = i + 1; j < nodeCount; j++) {
            float ai = (float)Math.atan2(this.tmpNodeY[i] - bhCyPx, this.tmpNodeX[i] - bhCxPx);
            float aj = (float)Math.atan2(this.tmpNodeY[j] - bhCyPx, this.tmpNodeX[j] - bhCxPx);
            if (aj < ai) {
               float tx = this.tmpNodeX[i]; this.tmpNodeX[i] = this.tmpNodeX[j]; this.tmpNodeX[j] = tx;
               float ty = this.tmpNodeY[i]; this.tmpNodeY[i] = this.tmpNodeY[j]; this.tmpNodeY[j] = ty;
            }
         }
      }

      int triCount = 0;
      float chainProg = res.echoChainProgress();
      int flowEnc = Math.round(chainProg * 10000.0F);
      float chainHalfW = 5.4F * guiScale;
      float minOrbitR = Math.min(rPxX, rPxY) * 0.78F;

      for (int i = 0; i < nodeCount; i++) {
         int next = (i + 1) % nodeCount;
         if (nodeCount == 2 && i == 1) {
            break;
         }
         float x0 = this.tmpNodeX[i];
         float y0 = this.tmpNodeY[i];
         float x1 = this.tmpNodeX[next];
         float y1 = this.tmpNodeY[next];
         float chordLen = Mth.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0));
         if (chordLen < 36.0F * guiScale) {
            continue;
         }

         // 计算二次贝塞尔控制点：严格向外推出至 >= 0.78R 环抱黑洞外缘，且以交错非对称重力悬链弧打破呆板方形框！
         float midX = (x0 + x1) * 0.5F;
         float midY = (y0 + y1) * 0.5F;
         float outDx = midX - bhCxPx;
         float outDy = midY - bhCyPx;
         float outR = Mth.sqrt(outDx * outDx + outDy * outDy);
         float archMod = ((i & 1) == 0) ? 1.24F : 1.04F;
         float ctrlX;
         float ctrlY;
         if (outR < 6.0F) {
            float perpX = -(y1 - y0) / chordLen;
            float perpY = (x1 - x0) / chordLen;
            ctrlX = bhCxPx + perpX * (minOrbitR * 1.18F);
            ctrlY = bhCyPx + perpY * (minOrbitR * 1.18F);
         } else {
            float targetR = Math.max(outR * (1.12F * archMod), minOrbitR * (1.02F * archMod));
            float tangShift = ((i & 1) == 0 ? 0.08F : -0.07F) * minOrbitR;
            float ux = outDx / outR;
            float uy = outDy / outR;
            ctrlX = bhCxPx + ux * targetR - uy * tangShift;
            ctrlY = bhCyPx + uy * targetR + ux * tangShift;
         }

         int totalLinks = Mth.clamp(Math.round(chordLen / (13.0F * guiScale)), 6, 30);
         int segs = 16;
         float prevX = x0;
         float prevY = y0;
         for (int s = 1; s <= segs; s++) {
            float t0 = (float)(s - 1) / (float)segs;
            float t1 = (float)s / (float)segs;
            float omt = 1.0F - t1;
            float curX = omt * omt * x0 + 2.0F * omt * t1 * ctrlX + t1 * t1 * x1;
            float curY = omt * omt * y0 + 2.0F * omt * t1 * ctrlY + t1 * t1 * y1;
            triCount += emitGeoRibbonSeg(bb, prevX, prevY, curX, curY, chainHalfW, chainHalfW, 2.0F,
               1.00F, 0.70F, 0.18F, chainMix * 0.96F, t0 * totalLinks, t1 * totalLinks,
               flowEnc, totalLinks, Math.round(chainHalfW * 100.0F), 0, i * 1.3F);
            prevX = curX;
            prevY = curY;
         }

         // 外围裂口精雕双层六芒锚扣（Kind 3, mode=0）
         triCount += emitGeoSprite(bb, x0, y0, 12.5F * guiScale, 3.0F, 1.00F, 0.72F, 0.22F, chainMix, 0, i * 1.1F);

         // 沿锁链弧线逆向飞驰的炽金因果星芒光珠（Kind 3, mode=1）
         float beadU = (1.0F - chainProg + i * 0.21F) % 1.0F;
         if (beadU < 0.0F) {
            beadU += 1.0F;
         }
         float omtB = 1.0F - beadU;
         float bx = omtB * omtB * x0 + 2.0F * omtB * beadU * ctrlX + beadU * beadU * x1;
         float by = omtB * omtB * y0 + 2.0F * omtB * beadU * ctrlY + beadU * beadU * y1;
         triCount += emitGeoSprite(bb, bx, by, 9.0F * guiScale, 3.0F, 1.00F, 0.92F, 0.62F, chainMix, 1, i * 0.7F);
      }
      return triCount;
   }

   private static void emitGeoVert(
      BufferBuilder bb,
      float xPx, float yPx, float kindCode,
      float r, float g, float b, float a,
      float u0, float v0,
      int metaA, int metaB,
      int hwEnc, int pulseEnc,
      float nx, float ny, float nz
   ) {
      bb.vertex(xPx, yPx, kindCode)
         .color(Mth.clamp(r, 0.0F, 1.0F), Mth.clamp(g, 0.0F, 1.0F), Mth.clamp(b, 0.0F, 1.0F), Mth.clamp(a, 0.0F, 1.0F))
         .uv(u0, v0)
         .overlayCoords(Mth.clamp(metaA, -32000, 32000), Mth.clamp(metaB, -32000, 32000))
         .uv2(Mth.clamp(hwEnc, 50, 32000), Mth.clamp(pulseEnc, 0, 32000))
         .normal(Mth.clamp(nx, -1.0F, 1.0F), Mth.clamp(ny, -1.0F, 1.0F), Mth.clamp(nz, -1.0F, 1.0F))
         .endVertex();
   }

   private static int emitGeoRibbonSeg(
      BufferBuilder bb,
      float x0, float y0, float x1, float y1,
      float hw0, float hw1, float kindCode,
      float r, float g, float b, float a,
      float u0, float u1,
      int metaA, int metaB, int hwEnc, int pulseEnc, float seed
   ) {
      float dx = x1 - x0;
      float dy = y1 - y0;
      float len = Mth.sqrt(dx * dx + dy * dy);
      if (len < 0.35F || a <= 0.005F) {
         return 0;
      }
      float ux = dx / len;
      float uy = dy / len;
      float nx = -uy;
      float ny = ux;
      float seedNorm = Mth.sin(seed);
      emitGeoVert(bb, x0 - nx * hw0, y0 - ny * hw0, kindCode, r, g, b, a, u0, -1.0F, metaA, metaB, hwEnc, pulseEnc, ux, uy, seedNorm);
      emitGeoVert(bb, x0 + nx * hw0, y0 + ny * hw0, kindCode, r, g, b, a, u0,  1.0F, metaA, metaB, hwEnc, pulseEnc, ux, uy, seedNorm);
      emitGeoVert(bb, x1 + nx * hw1, y1 + ny * hw1, kindCode, r, g, b, a, u1,  1.0F, metaA, metaB, hwEnc, pulseEnc, ux, uy, seedNorm);
      emitGeoVert(bb, x0 - nx * hw0, y0 - ny * hw0, kindCode, r, g, b, a, u0, -1.0F, metaA, metaB, hwEnc, pulseEnc, ux, uy, seedNorm);
      emitGeoVert(bb, x1 + nx * hw1, y1 + ny * hw1, kindCode, r, g, b, a, u1,  1.0F, metaA, metaB, hwEnc, pulseEnc, ux, uy, seedNorm);
      emitGeoVert(bb, x1 - nx * hw1, y1 - ny * hw1, kindCode, r, g, b, a, u1, -1.0F, metaA, metaB, hwEnc, pulseEnc, ux, uy, seedNorm);
      return 2;
   }

   private static int emitGeoSprite(
      BufferBuilder bb,
      float cxPx, float cyPx, float halfSzPx, float kindCode,
      float r, float g, float b, float a,
      int mode, float seed
   ) {
      int hwEnc = Mth.clamp(Math.round(halfSzPx * 100.0F), 50, 32000);
      float seedNorm = Mth.sin(seed);
      emitGeoVert(bb, cxPx - halfSzPx, cyPx - halfSzPx, kindCode, r, g, b, a, -1.0F, -1.0F, mode, 0, hwEnc, 0, 1.0F, 0.0F, seedNorm);
      emitGeoVert(bb, cxPx + halfSzPx, cyPx - halfSzPx, kindCode, r, g, b, a,  1.0F, -1.0F, mode, 0, hwEnc, 0, 1.0F, 0.0F, seedNorm);
      emitGeoVert(bb, cxPx + halfSzPx, cyPx + halfSzPx, kindCode, r, g, b, a,  1.0F,  1.0F, mode, 0, hwEnc, 0, 1.0F, 0.0F, seedNorm);
      emitGeoVert(bb, cxPx - halfSzPx, cyPx - halfSzPx, kindCode, r, g, b, a, -1.0F, -1.0F, mode, 0, hwEnc, 0, 1.0F, 0.0F, seedNorm);
      emitGeoVert(bb, cxPx + halfSzPx, cyPx + halfSzPx, kindCode, r, g, b, a,  1.0F,  1.0F, mode, 0, hwEnc, 0, 1.0F, 0.0F, seedNorm);
      emitGeoVert(bb, cxPx - halfSzPx, cyPx + halfSzPx, kindCode, r, g, b, a, -1.0F,  1.0F, mode, 0, hwEnc, 0, 1.0F, 0.0F, seedNorm);
      return 2;
   }
}
