package qwq.qingyi.annihilationblade.client.annihilation_blade.render.slash;

import net.minecraft.client.Minecraft;

import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 湮灭之刃三阶段空间玻璃撕裂刀光共享动态 VBO 构建器。
 * <p>
 * 单次构网同时合批：
 * <ul>
 *   <li>运动学大月牙斩弧与 ±6.5° 回声伴生弧（56 段精弧）；</li>
 *   <li>逐采样点独立时间戳衰减的连续刀尖丝带（2 级 Catmull-Rom 样条平滑细分，杜绝折角与周期断流）。</li>
 * </ul>
 */
final class TerminusSlashArcMeshBuilder {
   private static final int ARC_SAMPLES = 56;
   private static final int RIBBON_SUBDIV = 2;
   private static final int MAX_WORK_POINTS = TerminusSlashTrailManager.MAX_RIBBON_POINTS + 1;

   @Nullable private ByteBufferBuilder memory;
   @Nullable private BufferBuilder builder;
   @Nullable private EngineVertexBuffer vbo;
   private int uploadedVerts;

   // 零 GC 工作缓冲（供每条连续刀尖丝带计算弧长与 Catmull-Rom 插值）
   private final float[] wTipX = new float[MAX_WORK_POINTS];
   private final float[] wTipY = new float[MAX_WORK_POINTS];
   private final float[] wTipZ = new float[MAX_WORK_POINTS];
   private final float[] wBaseX = new float[MAX_WORK_POINTS];
   private final float[] wBaseY = new float[MAX_WORK_POINTS];
   private final float[] wBaseZ = new float[MAX_WORK_POINTS];
   private final float[] wLife = new float[MAX_WORK_POINTS];
   private final float[] wEnergy = new float[MAX_WORK_POINTS];
   private final float[] wWarp = new float[MAX_WORK_POINTS];
   private final float[] wArcU = new float[MAX_WORK_POINTS];

   boolean buildAndUpload(
      FxFrame frame,
      List<TerminusSlashTrailManager.LiveArc> arcs,
      List<TerminusSlashTrailManager.RibbonTrail> ribbons,
      float nowSec
   ) {
      this.uploadedVerts = 0;
      if (arcs.isEmpty() && ribbons.isEmpty()) {
         return false;
      }
      if (this.memory == null) this.memory = new ByteBufferBuilder(262144);
      this.builder = new BufferBuilder(this.memory, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      int verts = 0;

      for (int i = 0; i < arcs.size(); i++) {
         TerminusSlashTrailManager.LiveArc arc = arcs.get(i);
         float fade = arc.lifeFade(nowSec);
         if (fade <= 0.004F) {
            continue;
         }
         if (arc.center != null && arc.axisU != null && arc.axisV != null) {
            verts += this.emitKinematicArc(frame, arc, fade, nowSec);
         }
      }

      for (int i = 0; i < ribbons.size(); i++) {
         TerminusSlashTrailManager.RibbonTrail ribbon = ribbons.get(i);
         if (ribbon.hasRenderableStrip()) {
            verts += this.emitContinuousRibbon(frame, ribbon, nowSec);
         }
      }

      MeshData rb = this.builder.build();
      this.builder = null;
      if (rb == null || verts < 3) {
         if (rb != null) {
            rb.close();
         }
         return false;
      }
      if (this.vbo == null) {
         this.vbo = new EngineVertexBuffer();
      }
      try {
         this.vbo.bind();
         this.vbo.upload(rb);
      } finally {
         EngineVertexBuffer.unbind();
      }
      this.uploadedVerts = verts;
      return true;
   }

   private int emitKinematicArc(FxFrame frame, TerminusSlashTrailManager.LiveArc arc, float fade, float nowSec) {
      float ageRatio = Mth.clamp((nowSec - arc.bornSec) / Math.max(0.06F, arc.durationSec), 0.0F, 1.0F);
      float reveal = Math.min(1.0F, ageRatio / 0.22F);
      reveal = 1.0F - (1.0F - reveal) * (1.0F - reveal);

      int r = packByte(fade);
      int g = packEnergy(arc.energyBoost);
      int b = arc.companionArc ? 255 : 0;
      int a = packByte(arc.warpStrength);

      double cx = arc.center.x - frame.camera.x;
      double cy = arc.center.y - frame.camera.y;
      double cz = arc.center.z - frame.camera.z;
      Vec3 uAxis = arc.axisU;
      Vec3 vAxis = arc.axisV;

      int count = 0;
      float prevIx = 0, prevIy = 0, prevIz = 0;
      float prevOx = 0, prevOy = 0, prevOz = 0;
      float prevTx = 1, prevTy = 0, prevTz = 0;
      float prevU = 0;

      for (int s = 0; s <= ARC_SAMPLES; s++) {
         float frac = (float)s / (float)ARC_SAMPLES;
         float ang = arc.startAng + arc.sweepAng * (frac * reveal);
         float cs = Mth.cos(ang), sn = Mth.sin(ang);

         float dirX = (float)(uAxis.x * cs + vAxis.x * sn);
         float dirY = (float)(uAxis.y * cs + vAxis.y * sn);
         float dirZ = (float)(uAxis.z * cs + vAxis.z * sn);

         float tanSign = arc.sweepAng >= 0.0F ? 1.0F : -1.0F;
         float tx = (float)(-uAxis.x * sn + vAxis.x * cs) * tanSign;
         float ty = (float)(-uAxis.y * sn + vAxis.y * cs) * tanSign;
         float tz = (float)(-uAxis.z * sn + vAxis.z * cs) * tanSign;

         float widthEnv = (float)Math.sin(Math.pow(frac, 0.72) * Math.PI);
         float innerR = Mth.lerp(widthEnv, arc.outerR * 0.94F, arc.innerR);
         float outerR = arc.outerR * (0.96F + 0.06F * widthEnv);

         float ix = (float)cx + dirX * innerR;
         float iy = (float)cy + dirY * innerR;
         float iz = (float)cz + dirZ * innerR;
         float ox = (float)cx + dirX * outerR;
         float oy = (float)cy + dirY * outerR;
         float oz = (float)cz + dirZ * outerR;

         if (s > 0) {
            emitStripQuad(
               this.builder,
               prevIx, prevIy, prevIz, prevOx, prevOy, prevOz,
               ox, oy, oz, ix, iy, iz,
               prevU, frac, prevTx, prevTy, prevTz, tx, ty, tz,
               r, g, b, a, r, g, b, a
            );
            count += 6;
         }
         prevIx = ix; prevIy = iy; prevIz = iz;
         prevOx = ox; prevOy = oy; prevOz = oz;
         prevTx = tx; prevTy = ty; prevTz = tz;
         prevU = frac;
      }
      return count;
   }

   private int emitContinuousRibbon(FxFrame frame, TerminusSlashTrailManager.RibbonTrail ribbon, float nowSec) {
      int n = 0;
      float lifeSpan = Math.max(0.10F, ribbon.lifetimeSec);
      double camX = frame.camera.x;
      double camY = frame.camera.y;
      double camZ = frame.camera.z;

      for (int i = 0; i < ribbon.count && n < MAX_WORK_POINTS - 1; i++) {
         float age = Math.max(0.0F, nowSec - ribbon.sampleSec[i]);
         float life = Mth.clamp(1.0F - age / lifeSpan, 0.0F, 1.0F);
         if (life <= 0.002F) {
            continue;
         }
         this.wTipX[n] = (float)(ribbon.tipX[i] - camX);
         this.wTipY[n] = (float)(ribbon.tipY[i] - camY);
         this.wTipZ[n] = (float)(ribbon.tipZ[i] - camZ);
         this.wBaseX[n] = (float)(ribbon.baseX[i] - camX);
         this.wBaseY[n] = (float)(ribbon.baseY[i] - camY);
         this.wBaseZ[n] = (float)(ribbon.baseZ[i] - camZ);
         this.wLife[n] = life * (0.45F + 0.55F * life);
         this.wEnergy[n] = ribbon.energy[i];
         this.wWarp[n] = ribbon.warp[i];
         n++;
      }

      if (ribbon.hasLiveHead && n > 0 && n < MAX_WORK_POINTS) {
         float hAge = Math.max(0.0F, nowSec - ribbon.headSec);
         float hLife = Mth.clamp(1.0F - hAge / lifeSpan, 0.0F, 1.0F);
         float htx = (float)(ribbon.headTipX - camX);
         float hty = (float)(ribbon.headTipY - camY);
         float htz = (float)(ribbon.headTipZ - camZ);
         float dx = htx - this.wTipX[n - 1];
         float dy = hty - this.wTipY[n - 1];
         float dz = htz - this.wTipZ[n - 1];
         if (hLife > 0.002F && (dx * dx + dy * dy + dz * dz) > 1.6E-5F) {
            this.wTipX[n] = htx;
            this.wTipY[n] = hty;
            this.wTipZ[n] = htz;
            this.wBaseX[n] = (float)(ribbon.headBaseX - camX);
            this.wBaseY[n] = (float)(ribbon.headBaseY - camY);
            this.wBaseZ[n] = (float)(ribbon.headBaseZ - camZ);
            this.wLife[n] = hLife * (0.45F + 0.55F * hLife);
            this.wEnergy[n] = ribbon.headEnergy;
            this.wWarp[n] = ribbon.headWarp;
            n++;
         }
      }

      if (n < 2) {
         return 0;
      }

      // 基于真实世界弧长分配 U（0=尾端, 1=紧贴刀尖），防止高速/低速交错时贴图拉伸跳跃
      this.wArcU[0] = 0.0F;
      float totalLen = 0.0F;
      for (int i = 1; i < n; i++) {
         float dx = this.wTipX[i] - this.wTipX[i - 1];
         float dy = this.wTipY[i] - this.wTipY[i - 1];
         float dz = this.wTipZ[i] - this.wTipZ[i - 1];
         totalLen += Mth.sqrt(dx * dx + dy * dy + dz * dz);
         this.wArcU[i] = totalLen;
      }
      if (totalLen < 0.012F) {
         return 0;
      }
      float invTotal = 1.0F / totalLen;
      for (int i = 1; i < n; i++) {
         this.wArcU[i] *= invTotal;
      }

      int count = 0;
      boolean hasPrev = false;
      float prevIx = 0, prevIy = 0, prevIz = 0;
      float prevOx = 0, prevOy = 0, prevOz = 0;
      float prevTx = 1, prevTy = 0, prevTz = 0;
      float prevU = 0;
      int prevR = 0, prevG = 0, prevA = 0;

      for (int i = 0; i < n - 1; i++) {
         int i0 = Math.max(0, i - 1);
         int i1 = i;
         int i2 = i + 1;
         int i3 = Math.min(n - 1, i + 2);

         int startStep = (i == 0) ? 0 : 1;
         for (int s = startStep; s <= RIBBON_SUBDIV; s++) {
            float t = (float)s / (float)RIBBON_SUBDIV;
            float ox = catmullRom(this.wTipX[i0], this.wTipX[i1], this.wTipX[i2], this.wTipX[i3], t);
            float oy = catmullRom(this.wTipY[i0], this.wTipY[i1], this.wTipY[i2], this.wTipY[i3], t);
            float oz = catmullRom(this.wTipZ[i0], this.wTipZ[i1], this.wTipZ[i2], this.wTipZ[i3], t);
            float ix = catmullRom(this.wBaseX[i0], this.wBaseX[i1], this.wBaseX[i2], this.wBaseX[i3], t);
            float iy = catmullRom(this.wBaseY[i0], this.wBaseY[i1], this.wBaseY[i2], this.wBaseY[i3], t);
            float iz = catmullRom(this.wBaseZ[i0], this.wBaseZ[i1], this.wBaseZ[i2], this.wBaseZ[i3], t);

            float u = Mth.lerp(t, this.wArcU[i1], this.wArcU[i2]);
            float life = Mth.lerp(t, this.wLife[i1], this.wLife[i2]);
            float energy = Mth.lerp(t, this.wEnergy[i1], this.wEnergy[i2]);
            float warp = Mth.lerp(t, this.wWarp[i1], this.wWarp[i2]);
            int curR = packByte(life);
            int curG = packEnergy(energy);
            int curA = packByte(warp);

            float tx, ty, tz;
            if (hasPrev) {
               tx = ox - prevOx;
               ty = oy - prevOy;
               tz = oz - prevOz;
            } else {
               tx = this.wTipX[i2] - this.wTipX[i1];
               ty = this.wTipY[i2] - this.wTipY[i1];
               tz = this.wTipZ[i2] - this.wTipZ[i1];
            }
            float tLen = Mth.sqrt(tx * tx + ty * ty + tz * tz);
            if (tLen > 1.0E-5F) {
               tx /= tLen; ty /= tLen; tz /= tLen;
            } else {
               tx = prevTx; ty = prevTy; tz = prevTz;
            }

            if (hasPrev) {
               // b = 128 标记为「连续贴刃丝带」模式（ab_slash_arc.fsh 识别 0.25..0.75，前端 0 脱节）
               emitStripQuad(
                  this.builder,
                  prevIx, prevIy, prevIz, prevOx, prevOy, prevOz,
                  ox, oy, oz, ix, iy, iz,
                  prevU, u, prevTx, prevTy, prevTz, tx, ty, tz,
                  prevR, prevG, 128, prevA, curR, curG, 128, curA
               );
               count += 6;
            }

            prevIx = ix; prevIy = iy; prevIz = iz;
            prevOx = ox; prevOy = oy; prevOz = oz;
            prevTx = tx; prevTy = ty; prevTz = tz;
            prevU = u;
            prevR = curR; prevG = curG; prevA = curA;
            hasPrev = true;
         }
      }
      return count;
   }

   private static float catmullRom(float p0, float p1, float p2, float p3, float t) {
      float t2 = t * t;
      float t3 = t2 * t;
      return 0.5F * (
         (2.0F * p1)
            + (-p0 + p2) * t
            + (2.0F * p0 - 5.0F * p1 + 4.0F * p2 - p3) * t2
            + (-p0 + 3.0F * p1 - 3.0F * p2 + p3) * t3
      );
   }

   private static int packByte(float v) {
      return Mth.clamp(Math.round(Mth.clamp(v, 0.0F, 1.0F) * 255.0F), 0, 255);
   }

   private static int packEnergy(float energyBoost) {
      return packByte((energyBoost - 0.35F) / 1.45F);
   }

   private static void emitStripQuad(
      BufferBuilder buf,
      float ix0, float iy0, float iz0, float ox0, float oy0, float oz0,
      float ox1, float oy1, float oz1, float ix1, float iy1, float iz1,
      float u0, float u1,
      float tx0, float ty0, float tz0, float tx1, float ty1, float tz1,
      int r0, int g0, int b0, int a0,
      int r1, int g1, int b1, int a1
   ) {
      buf.addVertex(ix0, iy0, iz0).setColor(r0, g0, b0, a0).setUv(u0, 0.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(tx0, ty0, tz0);
      buf.addVertex(ox0, oy0, oz0).setColor(r0, g0, b0, a0).setUv(u0, 1.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(tx0, ty0, tz0);
      buf.addVertex(ox1, oy1, oz1).setColor(r1, g1, b1, a1).setUv(u1, 1.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(tx1, ty1, tz1);

      buf.addVertex(ix0, iy0, iz0).setColor(r0, g0, b0, a0).setUv(u0, 0.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(tx0, ty0, tz0);
      buf.addVertex(ox1, oy1, oz1).setColor(r1, g1, b1, a1).setUv(u1, 1.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(tx1, ty1, tz1);
      buf.addVertex(ix1, iy1, iz1).setColor(r1, g1, b1, a1).setUv(u1, 0.0F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(tx1, ty1, tz1);
   }

   @Nullable
   EngineVertexBuffer uploadedVbo() {
      return this.uploadedVerts >= 3 ? this.vbo : null;
   }

   int uploadedVertexCount() {
      return this.uploadedVerts;
   }

   void destroy() {
      this.builder = null;
      if (this.memory != null) {
         this.memory.close();
         this.memory = null;
      }
      if (this.vbo == null) {
         return;
      }
      EngineVertexBuffer toClose = this.vbo;
      this.vbo = null;
      this.uploadedVerts = 0;
      if (RenderSystem.isOnRenderThread()) {
         toClose.close();
      } else {
         Minecraft mc = Minecraft.getInstance(); if (mc != null) { mc.execute(toClose::close); }
      }
   }
}
