package QWQ.QingYi.annihilationblade.annihilation_blade.render.presence;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * 湮灭之刃背后常驻奇观三通道动态 VBO 底层构网原语与生命周期基类（Step T2.2 重铸版）。
 * <p>
 * 负责管理 {@code orbitCavityVbo / shardVbo / riftLipVbo} 的零 GC 构建、上传与安全销毁，
 * 以及带自动外法线 CCW 绕序校准的基础 3D 原语（封闭斜切厚弧段、裂口双面凹槽、瞬态涟漪/封刃带）。
 */
@OnlyIn(Dist.CLIENT)
abstract class TerminusPresencePrimitives {
   // 顶点 partType 整数编码（通过 UV1.x 低 4 位无损传入）
   public static final int PART_RIFT_CAVITY = 0;
   public static final int PART_RIFT_LIP = 1;
   public static final int PART_SHARD_FACE = 2;
   public static final int PART_SHARD_WALL = 3;
   public static final int PART_ORBIT_ARC = 4;
   public static final int PART_UNSHEATHE_RIPPLE = 5;
   public static final int PART_SLASH_OR_SEAL = 6;

   protected final BufferBuilder orbitCavityBuf = new BufferBuilder(262144);
   protected final BufferBuilder shardBuf = new BufferBuilder(131072);
   protected final BufferBuilder riftLipBuf = new BufferBuilder(131072);

   @Nullable private VertexBuffer orbitCavityVbo;
   @Nullable private VertexBuffer shardVbo;
   @Nullable private VertexBuffer riftLipVbo;

   protected boolean hasOrbitCavity;
   protected boolean hasShards;
   protected boolean hasRiftLip;
   protected boolean building;

   // 零 GC 复用临时向量与旋转矩阵
   protected final Matrix3f tmpRot = new Matrix3f();
   protected final Vector3f tmpV0 = new Vector3f();
   protected final Vector3f tmpV1 = new Vector3f();
   protected final Vector3f tmpV2 = new Vector3f();
   protected final Vector3f tmpN = new Vector3f();

   public void beginFrame() {
      if (this.building || this.orbitCavityBuf.building() || this.shardBuf.building() || this.riftLipBuf.building()) {
         this.discardFrame();
      }
      this.hasOrbitCavity = false;
      this.hasShards = false;
      this.hasRiftLip = false;
      this.orbitCavityBuf.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.shardBuf.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.riftLipBuf.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
   }

   public boolean isBuilding() {
      return this.building;
   }

   public void discardFrame() {
      discardQuiet(this.orbitCavityBuf);
      discardQuiet(this.shardBuf);
      discardQuiet(this.riftLipBuf);
      this.building = false;
      this.hasOrbitCavity = false;
      this.hasShards = false;
      this.hasRiftLip = false;
   }

   /** 构建一段完全封闭的 3D 斜切厚弧片（前/后/外/内四面 + 首尾端帽，首尾 12% 自然削尖）。 */
   protected void emitClosedArcSegment(
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float centerL, float centerU, float centerB,
      Matrix3f rot,
      float rx, float ry, float startRad, float spanRad,
      float halfW, float halfThick, int steps,
      int arcIdx, boolean isMain, float uGlobal0, float uGlobal1,
      float pulsePhase, float energy, float alpha
   ) {
      int uv1x = PART_ORBIT_ARC | ((arcIdx & 15) << 4);
      int uv2xPulse = packUnit16(pulsePhase);
      int uv2yMain = packUnit16(isMain ? 1.0F : 0.25F);
      float seed = (arcIdx + 0.41F) / 8.0F;

      float prevX0 = 0, prevY0 = 0, prevZ0 = 0;
      float prevX1 = 0, prevY1 = 0, prevZ1 = 0;
      float prevX2 = 0, prevY2 = 0, prevZ2 = 0;
      float prevX3 = 0, prevY3 = 0, prevZ3 = 0;
      float prevU = 0;

      for (int i = 0; i <= steps; i++) {
         float frac = (float)i / (float)steps;
         float ang = startRad + frac * spanRad;
         // 首尾 12% 弧段平滑削薄收锋，呈现干脆的断裂刀锋端头
         float endTaper = Math.min(1.0F, Math.min(frac, 1.0F - frac) / 0.12F);
         float curW = halfW * (0.22F + 0.78F * (endTaper * (2.0F - endTaper)));
         float curT = halfThick * (0.30F + 0.70F * endTaper);

         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         float outX = ca / Math.max(rx, 0.05F);
         float outY = sa / Math.max(ry, 0.05F);
         float oLen = Mth.sqrt(outX * outX + outY * outY);
         outX /= oLen;
         outY /= oLen;

         float px = ca * rx;
         float py = sa * ry;

         float c0x = transformArcPointX(rot, px + outX * curW, py + outY * curW, +curT, centerL, centerB, baseX, leftX, backX);
         float c0y = transformArcPointY(rot, px + outX * curW, py + outY * curW, +curT, centerU, baseY);
         float c0z = transformArcPointZ(rot, px + outX * curW, py + outY * curW, +curT, centerL, centerB, baseZ, leftZ, backZ);

         float c1x = transformArcPointX(rot, px + outX * curW, py + outY * curW, -curT, centerL, centerB, baseX, leftX, backX);
         float c1y = transformArcPointY(rot, px + outX * curW, py + outY * curW, -curT, centerU, baseY);
         float c1z = transformArcPointZ(rot, px + outX * curW, py + outY * curW, -curT, centerL, centerB, baseZ, leftZ, backZ);

         float c2x = transformArcPointX(rot, px - outX * curW, py - outY * curW, -curT, centerL, centerB, baseX, leftX, backX);
         float c2y = transformArcPointY(rot, px - outX * curW, py - outY * curW, -curT, centerU, baseY);
         float c2z = transformArcPointZ(rot, px - outX * curW, py - outY * curW, -curT, centerL, centerB, baseZ, leftZ, backZ);

         float c3x = transformArcPointX(rot, px - outX * curW, py - outY * curW, +curT, centerL, centerB, baseX, leftX, backX);
         float c3y = transformArcPointY(rot, px - outX * curW, py - outY * curW, +curT, centerU, baseY);
         float c3z = transformArcPointZ(rot, px - outX * curW, py - outY * curW, +curT, centerL, centerB, baseZ, leftZ, backZ);

         float uGlob = Mth.lerp(frac, uGlobal0, uGlobal1);
         if (i > 0) {
            float midAng = startRad + (frac - 0.5F / steps) * spanRad;
            float mOutX = Mth.cos(midAng) / Math.max(rx, 0.05F);
            float mOutY = Mth.sin(midAng) / Math.max(ry, 0.05F);
            float moLen = Mth.sqrt(mOutX * mOutX + mOutY * mOutY);
            mOutX /= moLen;
            mOutY /= moLen;

            int uv1yPrev = packUnit16(prevU);
            int uv1yCur = packUnit16(uGlob);
            float prevFrac = frac - 1.0F / steps;

            transformWorldNormal(rot, 0.0F, 0.0F, 1.0F, leftX, leftZ, backX, backZ, this.tmpN);
            emitQuadOutward(this.orbitCavityBuf,
               prevX3, prevY3, prevZ3, prevFrac, 0.0F, uv1yPrev,
               prevX0, prevY0, prevZ0, prevFrac, 1.0F, uv1yPrev,
               c0x, c0y, c0z, frac, 1.0F, uv1yCur,
               c3x, c3y, c3z, frac, 0.0F, uv1yCur,
               this.tmpN.x, this.tmpN.y, this.tmpN.z,
               seed, 1.0F, energy, alpha, uv1x, uv2xPulse, uv2yMain
            );
            emitQuadOutward(this.orbitCavityBuf,
               prevX1, prevY1, prevZ1, prevFrac, 1.0F, uv1yPrev,
               prevX2, prevY2, prevZ2, prevFrac, 0.0F, uv1yPrev,
               c2x, c2y, c2z, frac, 0.0F, uv1yCur,
               c1x, c1y, c1z, frac, 1.0F, uv1yCur,
               -this.tmpN.x, -this.tmpN.y, -this.tmpN.z,
               seed, 0.85F, energy, alpha, uv1x, uv2xPulse, uv2yMain
            );
            transformWorldNormal(rot, mOutX, mOutY, 0.0F, leftX, leftZ, backX, backZ, this.tmpN);
            emitQuadOutward(this.orbitCavityBuf,
               prevX0, prevY0, prevZ0, prevFrac, 1.0F, uv1yPrev,
               prevX1, prevY1, prevZ1, prevFrac, 0.9F, uv1yPrev,
               c1x, c1y, c1z, frac, 0.9F, uv1yCur,
               c0x, c0y, c0z, frac, 1.0F, uv1yCur,
               this.tmpN.x, this.tmpN.y, this.tmpN.z,
               seed, 1.0F, energy * 1.15F, alpha, uv1x, uv2xPulse, uv2yMain
            );
            emitQuadOutward(this.orbitCavityBuf,
               prevX2, prevY2, prevZ2, prevFrac, 0.1F, uv1yPrev,
               prevX3, prevY3, prevZ3, prevFrac, 0.0F, uv1yPrev,
               c3x, c3y, c3z, frac, 0.0F, uv1yCur,
               c2x, c2y, c2z, frac, 0.1F, uv1yCur,
               -this.tmpN.x, -this.tmpN.y, -this.tmpN.z,
               seed, 0.55F, energy * 0.85F, alpha, uv1x, uv2xPulse, uv2yMain
            );
         }

         // 首尾端帽封口（任意视角无穿洞）
         if (i == 0) {
            transformWorldNormal(rot, sa, -ca, 0.0F, leftX, leftZ, backX, backZ, this.tmpN);
            int uv1yCap = packUnit16(uGlob);
            emitQuadOutward(this.orbitCavityBuf,
               c0x, c0y, c0z, 0.0F, 1.0F, uv1yCap,
               c3x, c3y, c3z, 0.0F, 0.0F, uv1yCap,
               c2x, c2y, c2z, 0.0F, 0.0F, uv1yCap,
               c1x, c1y, c1z, 0.0F, 1.0F, uv1yCap,
               this.tmpN.x, this.tmpN.y, this.tmpN.z,
               seed, 1.0F, energy * 1.15F, alpha, uv1x, uv2xPulse, uv2yMain
            );
         } else if (i == steps) {
            transformWorldNormal(rot, -sa, ca, 0.0F, leftX, leftZ, backX, backZ, this.tmpN);
            int uv1yCap = packUnit16(uGlob);
            emitQuadOutward(this.orbitCavityBuf,
               c0x, c0y, c0z, 1.0F, 1.0F, uv1yCap,
               c1x, c1y, c1z, 1.0F, 1.0F, uv1yCap,
               c2x, c2y, c2z, 1.0F, 0.0F, uv1yCap,
               c3x, c3y, c3z, 1.0F, 0.0F, uv1yCap,
               this.tmpN.x, this.tmpN.y, this.tmpN.z,
               seed, 1.0F, energy * 1.15F, alpha, uv1x, uv2xPulse, uv2yMain
            );
         }

         prevX0 = c0x; prevY0 = c0y; prevZ0 = c0z;
         prevX1 = c1x; prevY1 = c1y; prevZ1 = c1z;
         prevX2 = c2x; prevY2 = c2y; prevZ2 = c2z;
         prevX3 = c3x; prevY3 = c3y; prevZ3 = c3z;
         prevU = uGlob;
      }
   }

   protected void emitDoubleSidedCavityQuad(
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float x3, float y3, float z3, float u3, float v3,
      float nX, float nY, float nZ,
      float energy, float alpha, float openness
   ) {
      int uv1x = PART_RIFT_CAVITY;
      int uv1y = packUnit16(openness);
      int uv2x = packUnit16(0.5F);
      int uv2y = packUnit16(openness);
      emitQuadOutward(this.orbitCavityBuf,
         x0, y0, z0, u0, v0, uv1y, x1, y1, z1, u1, v1, uv1y,
         x2, y2, z2, u2, v2, uv1y, x3, y3, z3, u3, v3, uv1y,
         nX, nY, nZ, 0.17F, 1.0F, energy, alpha, uv1x, uv2x, uv2y
      );
      emitQuadOutward(this.orbitCavityBuf,
         x3, y3, z3, u3, v3, uv1y, x2, y2, z2, u2, v2, uv1y,
         x1, y1, z1, u1, v1, uv1y, x0, y0, z0, u0, v0, uv1y,
         -nX, -nY, -nZ, 0.17F, 0.72F, energy * 0.90F, alpha, uv1x, uv2x, uv2y
      );
   }

   protected void emitRiftLipQuad(
      float x0, float y0, float z0, float x1, float y1, float z1,
      float x2, float y2, float z2, float x3, float y3, float z3,
      float t0, float t1, float nX, float nY, float nZ,
      int layerIdx, float rimBright, float energy, float alpha, float openness
   ) {
      int uv1x = PART_RIFT_LIP | ((layerIdx & 15) << 4);
      int uv1y = packUnit16(rimBright);
      int uv2x = packUnit16(openness);
      int uv2y = packUnit16(layerIdx == 0 ? 1.0F : 0.0F);
      emitQuadRaw(this.riftLipBuf,
         x0, y0, z0, 0.0F, t0, x1, y1, z1, 1.0F, t0,
         x2, y2, z2, 1.0F, t1, x3, y3, z3, 0.0F, t1,
         nX, nY, nZ, 0.23F, rimBright, energy, alpha, uv1x, uv1y, uv2x, uv2y
      );
   }

   protected void emitHorizontalRippleRing(
      float cx, float cy, float cz, float radius, float halfBand, float seed, float energy, float alpha
   ) {
      int segs = 40;
      float rIn = Math.max(0.05F, radius - halfBand);
      float rOut = radius + halfBand;
      int uv1x = PART_UNSHEATHE_RIPPLE;
      int uv1y = packUnit16(0.5F);
      int uv2x = packUnit16(1.0F);
      int uv2y = packUnit16(1.0F);
      for (int i = 0; i < segs; i++) {
         float t0 = (float)i / (float)segs;
         float t1 = (float)(i + 1) / (float)segs;
         float a0 = t0 * (float)(Math.PI * 2.0);
         float a1 = t1 * (float)(Math.PI * 2.0);
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
         emitQuadRaw(this.riftLipBuf,
            cx + c0 * rIn, cy, cz + s0 * rIn, t0, 0.0F,
            cx + c0 * rOut, cy, cz + s0 * rOut, t0, 1.0F,
            cx + c1 * rOut, cy, cz + s1 * rOut, t1, 1.0F,
            cx + c1 * rIn, cy, cz + s1 * rIn, t1, 0.0F,
            0.0F, 1.0F, 0.0F, seed, 1.0F, energy, alpha, uv1x, uv1y, uv2x, uv2y
         );
      }
      this.hasRiftLip = true;
   }

   protected void emitTransientStrip(
      float cx, float cy, float cz,
      float uX, float uY, float uZ,
      float vX, float vY, float vZ,
      float nX, float nY, float nZ,
      float halfW, float halfH, int kindIdx, float seed, float energy, float alpha
   ) {
      float x0 = cx - uX * halfW - vX * halfH, y0 = cy - uY * halfW - vY * halfH, z0 = cz - uZ * halfW - vZ * halfH;
      float x1 = cx + uX * halfW - vX * halfH, y1 = cy + uY * halfW - vY * halfH, z1 = cz + uZ * halfW - vZ * halfH;
      float x2 = cx + uX * halfW + vX * halfH, y2 = cy + uY * halfW + vY * halfH, z2 = cz + uZ * halfW + vZ * halfH;
      float x3 = cx - uX * halfW + vX * halfH, y3 = cy - uY * halfW + vY * halfH, z3 = cz - uZ * halfW + vZ * halfH;
      int uv1x = PART_SLASH_OR_SEAL | ((kindIdx & 15) << 4);
      emitQuadRaw(this.riftLipBuf,
         x0, y0, z0, 0.0F, 0.0F, x1, y1, z1, 0.0F, 1.0F,
         x2, y2, z2, 1.0F, 1.0F, x3, y3, z3, 1.0F, 0.0F,
         nX, nY, nZ, seed, 1.0F, energy, alpha, uv1x, packUnit16(1.0F), packUnit16(1.0F), packUnit16(kindIdx)
      );
      this.hasRiftLip = true;
   }

   protected static float transformArcPointX(
      Matrix3f rot, float lx, float ly, float lz, float cL, float cB, double baseX, float leftX, float backX
   ) {
      float rx = rot.m00 * lx + rot.m10 * ly + rot.m20 * lz + cL;
      float rz = rot.m02 * lx + rot.m12 * ly + rot.m22 * lz + cB;
      return (float)(baseX + rx * leftX + rz * backX);
   }

   protected static float transformArcPointY(Matrix3f rot, float lx, float ly, float lz, float cU, double baseY) {
      return (float)(baseY + rot.m01 * lx + rot.m11 * ly + rot.m21 * lz + cU);
   }

   protected static float transformArcPointZ(
      Matrix3f rot, float lx, float ly, float lz, float cL, float cB, double baseZ, float leftZ, float backZ
   ) {
      float rx = rot.m00 * lx + rot.m10 * ly + rot.m20 * lz + cL;
      float rz = rot.m02 * lx + rot.m12 * ly + rot.m22 * lz + cB;
      return (float)(baseZ + rx * leftZ + rz * backZ);
   }

   protected static void transformWorldNormal(
      Matrix3f rot, float lx, float ly, float lz, float leftX, float leftZ, float backX, float backZ, Vector3f out
   ) {
      float rx = rot.m00 * lx + rot.m10 * ly + rot.m20 * lz;
      float ry = rot.m01 * lx + rot.m11 * ly + rot.m21 * lz;
      float rz = rot.m02 * lx + rot.m12 * ly + rot.m22 * lz;
      float wx = rx * leftX + rz * backX;
      float wz = rx * leftZ + rz * backZ;
      float inv = 1.0F / Math.max(1.0E-5F, Mth.sqrt(wx * wx + ry * ry + wz * wz));
      out.set(wx * inv, ry * inv, wz * inv);
   }

   protected static void emitQuadOutward(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0, int uv1y0,
      float x1, float y1, float z1, float u1, float v1, int uv1y1,
      float x2, float y2, float z2, float u2, float v2, int uv1y2,
      float x3, float y3, float z3, float u3, float v3, int uv1y3,
      float nx, float ny, float nz,
      float seed, float auxG, float energy, float alpha,
      int uv1x, int uv2x, int uv2y
   ) {
      emitTriOutwardPerVertexMeta(buf,
         x0, y0, z0, u0, v0, uv1y0, uv2x, x1, y1, z1, u1, v1, uv1y1, uv2x, x2, y2, z2, u2, v2, uv1y2, uv2x,
         nx, ny, nz, seed, auxG, energy, alpha, uv1x, uv2y
      );
      emitTriOutwardPerVertexMeta(buf,
         x0, y0, z0, u0, v0, uv1y0, uv2x, x2, y2, z2, u2, v2, uv1y2, uv2x, x3, y3, z3, u3, v3, uv1y3, uv2x,
         nx, ny, nz, seed, auxG, energy, alpha, uv1x, uv2y
      );
   }

   protected static void emitTriOutwardPerVertexMeta(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0, int uv1y0, int uv2x0,
      float x1, float y1, float z1, float u1, float v1, int uv1y1, int uv2x1,
      float x2, float y2, float z2, float u2, float v2, int uv1y2, int uv2x2,
      float nx, float ny, float nz,
      float seed, float auxG, float energy, float alpha,
      int uv1x, int uv2y
   ) {
      float e1x = x1 - x0, e1y = y1 - y0, e1z = z1 - z0;
      float e2x = x2 - x0, e2y = y2 - y0, e2z = z2 - z0;
      float cx = e1y * e2z - e1z * e2y;
      float cy = e1z * e2x - e1x * e2z;
      float cz = e1x * e2y - e1y * e2x;
      boolean flip = (cx * nx + cy * ny + cz * nz) < 0.0F;

      int r = Mth.clamp(Math.round(seed * 255.0F), 0, 255);
      int g = Mth.clamp(Math.round(Mth.clamp(auxG, 0.0F, 1.0F) * 255.0F), 0, 255);
      int b = Mth.clamp(Math.round(Mth.clamp(energy * 0.5F, 0.0F, 1.0F) * 255.0F), 0, 255);
      int a = Mth.clamp(Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F), 0, 255);

      buf.vertex(x0, y0, z0).color(r, g, b, a).uv(u0, v0).overlayCoords(uv1x, uv1y0).uv2(uv2x0, uv2y).normal(nx, ny, nz).endVertex();
      if (flip) {
         buf.vertex(x2, y2, z2).color(r, g, b, a).uv(u2, v2).overlayCoords(uv1x, uv1y2).uv2(uv2x2, uv2y).normal(nx, ny, nz).endVertex();
         buf.vertex(x1, y1, z1).color(r, g, b, a).uv(u1, v1).overlayCoords(uv1x, uv1y1).uv2(uv2x1, uv2y).normal(nx, ny, nz).endVertex();
      } else {
         buf.vertex(x1, y1, z1).color(r, g, b, a).uv(u1, v1).overlayCoords(uv1x, uv1y1).uv2(uv2x1, uv2y).normal(nx, ny, nz).endVertex();
         buf.vertex(x2, y2, z2).color(r, g, b, a).uv(u2, v2).overlayCoords(uv1x, uv1y2).uv2(uv2x2, uv2y).normal(nx, ny, nz).endVertex();
      }
   }

   protected static void emitQuadRaw(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float x3, float y3, float z3, float u3, float v3,
      float nx, float ny, float nz,
      float seed, float auxG, float energy, float alpha,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      int r = Mth.clamp(Math.round(seed * 255.0F), 0, 255);
      int g = Mth.clamp(Math.round(Mth.clamp(auxG, 0.0F, 1.0F) * 255.0F), 0, 255);
      int b = Mth.clamp(Math.round(Mth.clamp(energy * 0.5F, 0.0F, 1.0F) * 255.0F), 0, 255);
      int a = Mth.clamp(Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F), 0, 255);

      buf.vertex(x0, y0, z0).color(r, g, b, a).uv(u0, v0).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
      buf.vertex(x1, y1, z1).color(r, g, b, a).uv(u1, v1).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
      buf.vertex(x2, y2, z2).color(r, g, b, a).uv(u2, v2).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
      buf.vertex(x0, y0, z0).color(r, g, b, a).uv(u0, v0).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
      buf.vertex(x2, y2, z2).color(r, g, b, a).uv(u2, v2).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
      buf.vertex(x3, y3, z3).color(r, g, b, a).uv(u3, v3).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
   }

   public boolean uploadFrame() {
      try {
         this.hasOrbitCavity = uploadBuffer(this.orbitCavityBuf, 0);
         this.hasShards = uploadBuffer(this.shardBuf, 1);
         this.hasRiftLip = uploadBuffer(this.riftLipBuf, 2);
         return this.hasOrbitCavity || this.hasShards || this.hasRiftLip;
      } finally {
         discardQuiet(this.orbitCavityBuf);
         discardQuiet(this.shardBuf);
         discardQuiet(this.riftLipBuf);
         this.building = false;
      }
   }

   private boolean uploadBuffer(BufferBuilder builder, int slot) {
      if (!builder.building()) {
         return false;
      }
      BufferBuilder.RenderedBuffer rb = builder.endOrDiscardIfEmpty();
      if (rb == null) {
         return false;
      }
      VertexBuffer target = (slot == 0) ? this.orbitCavityVbo : (slot == 1 ? this.shardVbo : this.riftLipVbo);
      if (target == null) {
         target = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
         if (slot == 0) {
            this.orbitCavityVbo = target;
         } else if (slot == 1) {
            this.shardVbo = target;
         } else {
            this.riftLipVbo = target;
         }
      }
      try {
         target.bind();
         target.upload(rb);
      } finally {
         VertexBuffer.unbind();
      }
      return true;
   }

   @Nullable public VertexBuffer orbitCavityVbo() { return this.hasOrbitCavity ? this.orbitCavityVbo : null; }
   @Nullable public VertexBuffer shardVbo() { return this.hasShards ? this.shardVbo : null; }
   @Nullable public VertexBuffer riftLipVbo() { return this.hasRiftLip ? this.riftLipVbo : null; }

   public void destroy() {
      this.discardFrame();
      closeSafe(this.orbitCavityVbo);
      closeSafe(this.shardVbo);
      closeSafe(this.riftLipVbo);
      this.orbitCavityVbo = null;
      this.shardVbo = null;
      this.riftLipVbo = null;
   }

   protected static void discardQuiet(BufferBuilder builder) {
      if (builder.building()) {
         BufferBuilder.RenderedBuffer stray = builder.endOrDiscardIfEmpty();
         if (stray != null) {
            stray.release();
         }
      }
   }

   protected static void closeSafe(@Nullable VertexBuffer vbo) {
      if (vbo == null) {
         return;
      }
      if (RenderSystem.isOnRenderThread()) {
         vbo.close();
      } else {
         RenderSystem.recordRenderCall(vbo::close);
      }
   }

   protected static int packUnit16(float value01) {
      return Mth.clamp(Math.round(value01 * 30000.0F), 0, 30000);
   }
}
