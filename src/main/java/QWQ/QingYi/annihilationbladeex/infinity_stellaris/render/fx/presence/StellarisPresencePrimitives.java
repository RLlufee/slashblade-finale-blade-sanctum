package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.presence;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * 星穹常驻奇观三通道动态 VBO 底层构网原语基类（自 {@link StellarisPresenceMeshBuilder} 拆出）。
 * <p>
 * 负责管理 {@code solidVbo / glassVbo / crystalVbo} 的生命周期、零 GC 复用的暂存向量/矩阵，
 * 以及所有带自动朝外法线 CCW 绕序校准的基础几何原语（环面管、棱柱管梁、六方双锥/八面体星晶与偏振玻璃三角）。
 */
@OnlyIn(Dist.CLIENT)
abstract class StellarisPresencePrimitives {
   private final ByteBufferBuilder solidByteBuffer = new ByteBufferBuilder(1 << 20);
   private final ByteBufferBuilder glassByteBuffer = new ByteBufferBuilder(1 << 19);
   private final ByteBufferBuilder crystalByteBuffer = new ByteBufferBuilder(1 << 18);
   protected BufferBuilder solidBuilder;
   protected BufferBuilder glassBuilder;
   protected BufferBuilder crystalBuilder;

   @Nullable private VertexBuffer solidVbo;
   @Nullable private VertexBuffer glassVbo;
   @Nullable private VertexBuffer crystalVbo;
   protected boolean building;
   protected int solidVerts;
   protected int glassVerts;
   protected int crystalVerts;

   // 复用零 GC 临时向量与旋转矩阵
   protected final Matrix3f ringRot = new Matrix3f();
   protected final Matrix3f subRot = new Matrix3f();
   protected final Vector3f tmpA = new Vector3f();
   protected final Vector3f tmpB = new Vector3f();
   protected final Vector3f tmpC = new Vector3f();
   protected final Vector3f tmpD = new Vector3f();
   protected final Vector3f tmpN = new Vector3f();
   protected final Vector3f tmpP0 = new Vector3f();
   protected final Vector3f tmpP1 = new Vector3f();
   protected final Vector3f tmpP2 = new Vector3f();
   protected final Vector3f tmpT = new Vector3f();
   protected final Vector3f tmpU = new Vector3f();
   protected final Vector3f tmpV = new Vector3f();

   public void beginFrame() {
      this.abortActiveBuilds();
      this.solidBuilder = new BufferBuilder(this.solidByteBuffer, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.glassBuilder = new BufferBuilder(this.glassByteBuffer, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.crystalBuilder = new BufferBuilder(this.crystalByteBuffer, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
      this.solidVerts = 0;
      this.glassVerts = 0;
      this.crystalVerts = 0;
   }

   protected void emitTorusRing(
      BufferBuilder buf,
      double baseRelX, double baseRelY, double baseRelZ,
      float leftX, float leftZ, float backX, float backZ,
      float centerUp, float centerBack,
      Matrix3f rot,
      float radius, float hw, float th, int segs, int sides,
      float alpha, float energy, float auxB, float auxA,
      int uv1x, int uv1y, int uv2x, int uv2y,
      boolean outwardCheck
   ) {
      for (int seg = 0; seg < segs; seg++) {
         float u0 = (float)seg / (float)segs;
         float u1 = (float)(seg + 1) / (float)segs;
         float a0 = u0 * Mth.TWO_PI;
         float a1 = u1 * Mth.TWO_PI;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

         for (int side = 0; side < sides; side++) {
            float v0 = (float)side / (float)sides;
            float v1 = (float)(side + 1) / (float)sides;
            float phi0 = v0 * Mth.TWO_PI;
            float phi1 = v1 * Mth.TWO_PI;

            float radOff0 = Mth.cos(phi0) * hw;
            float zOff0 = Mth.sin(phi0) * th;
            float radOff1 = Mth.cos(phi1) * hw;
            float zOff1 = Mth.sin(phi1) * th;

            this.ringPointRel(rot, c0, s0, radius + radOff0, zOff0, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpA);
            this.ringPointRel(rot, c1, s1, radius + radOff0, zOff0, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpB);
            this.ringPointRel(rot, c1, s1, radius + radOff1, zOff1, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpC);
            this.ringPointRel(rot, c0, s0, radius + radOff1, zOff1, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpD);

            float midPhi = 0.5F * (phi0 + phi1);
            float nRad = Mth.cos(midPhi);
            float nZ = Mth.sin(midPhi);
            float nC = Mth.cos(0.5F * (a0 + a1));
            float nS = Mth.sin(0.5F * (a0 + a1));
            this.tmpN.set(nC * nRad, nS * nRad, nZ);
            rot.transform(this.tmpN);
            float wnx = this.tmpN.x * leftX + this.tmpN.z * backX;
            float wny = this.tmpN.y;
            float wnz = this.tmpN.x * leftZ + this.tmpN.z * backZ;
            float invN = 1.0F / Math.max(1.0E-5F, (float)Math.sqrt(wnx * wnx + wny * wny + wnz * wnz));
            wnx *= invN; wny *= invN; wnz *= invN;

            this.emitSolidTriOutward(
               buf,
               this.tmpA.x, this.tmpA.y, this.tmpA.z, u0, v0,
               this.tmpB.x, this.tmpB.y, this.tmpB.z, u1, v0,
               this.tmpC.x, this.tmpC.y, this.tmpC.z, u1, v1,
               alpha, energy, auxB, auxA, wnx, wny, wnz, uv1x, uv1y, uv2x, uv2y
            );
            this.emitSolidTriOutward(
               buf,
               this.tmpA.x, this.tmpA.y, this.tmpA.z, u0, v0,
               this.tmpC.x, this.tmpC.y, this.tmpC.z, u1, v1,
               this.tmpD.x, this.tmpD.y, this.tmpD.z, u0, v1,
               alpha, energy, auxB, auxA, wnx, wny, wnz, uv1x, uv1y, uv2x, uv2y
            );
         }
      }
   }

   protected void emitTorusRingAtWorld(
      BufferBuilder buf,
      double cx, double cy, double cz,
      Matrix3f rot,
      float radius, float hw, float th, int segs, int sides,
      float alpha, float energy, float auxB, float auxA,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      for (int seg = 0; seg < segs; seg++) {
         float u0 = (float)seg / (float)segs;
         float u1 = (float)(seg + 1) / (float)segs;
         float a0 = u0 * Mth.TWO_PI;
         float a1 = u1 * Mth.TWO_PI;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

         for (int side = 0; side < sides; side++) {
            float v0 = (float)side / (float)sides;
            float v1 = (float)(side + 1) / (float)sides;
            float phi0 = v0 * Mth.TWO_PI;
            float phi1 = v1 * Mth.TWO_PI;

            float radOff0 = Mth.cos(phi0) * hw;
            float zOff0 = Mth.sin(phi0) * th;
            float radOff1 = Mth.cos(phi1) * hw;
            float zOff1 = Mth.sin(phi1) * th;

            this.tmpA.set(c0 * (radius + radOff0), s0 * (radius + radOff0), zOff0); rot.transform(this.tmpA);
            this.tmpB.set(c1 * (radius + radOff0), s1 * (radius + radOff0), zOff0); rot.transform(this.tmpB);
            this.tmpC.set(c1 * (radius + radOff1), s1 * (radius + radOff1), zOff1); rot.transform(this.tmpC);
            this.tmpD.set(c0 * (radius + radOff1), s0 * (radius + radOff1), zOff1); rot.transform(this.tmpD);

            float midPhi = 0.5F * (phi0 + phi1);
            this.tmpN.set(Mth.cos(0.5F * (a0 + a1)) * Mth.cos(midPhi), Mth.sin(0.5F * (a0 + a1)) * Mth.cos(midPhi), Mth.sin(midPhi));
            rot.transform(this.tmpN);
            float invN = 1.0F / Math.max(1.0E-5F, this.tmpN.length());
            this.tmpN.mul(invN);

            this.emitSolidTriOutward(
               buf,
               (float)(cx + this.tmpA.x), (float)(cy + this.tmpA.y), (float)(cz + this.tmpA.z), u0, v0,
               (float)(cx + this.tmpB.x), (float)(cy + this.tmpB.y), (float)(cz + this.tmpB.z), u1, v0,
               (float)(cx + this.tmpC.x), (float)(cy + this.tmpC.y), (float)(cz + this.tmpC.z), u1, v1,
               alpha, energy, auxB, auxA, this.tmpN.x, this.tmpN.y, this.tmpN.z, uv1x, uv1y, uv2x, uv2y
            );
            this.emitSolidTriOutward(
               buf,
               (float)(cx + this.tmpA.x), (float)(cy + this.tmpA.y), (float)(cz + this.tmpA.z), u0, v0,
               (float)(cx + this.tmpC.x), (float)(cy + this.tmpC.y), (float)(cz + this.tmpC.z), u1, v1,
               (float)(cx + this.tmpD.x), (float)(cy + this.tmpD.y), (float)(cz + this.tmpD.z), u0, v1,
               alpha, energy, auxB, auxA, this.tmpN.x, this.tmpN.y, this.tmpN.z, uv1x, uv1y, uv2x, uv2y
            );
         }
      }
   }

   /** 构建一段真实 3D 截面棱柱管梁（用于立体金属翼框、主翼梁、斜撑肋、连桥桁架、肩胛星枢底座），全自动朝外 CCW 绕序。 */
   protected void emitPrismSegment(
      float x0, float y0, float z0,
      float x1, float y1, float z1,
      float r0, float r1, int sides,
      float alpha, float energy, float spanT, float style,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      this.tmpT.set(x1 - x0, y1 - y0, z1 - z0);
      float len = this.tmpT.length();
      if (len < 1.0E-4F || Math.max(r0, r1) < 1.0E-4F) {
         return;
      }
      this.tmpT.mul(1.0F / len);
      if (Math.abs(this.tmpT.y) < 0.90F) {
         this.tmpU.set(0.0F, 1.0F, 0.0F).cross(this.tmpT).normalize();
      } else {
         this.tmpU.set(1.0F, 0.0F, 0.0F).cross(this.tmpT).normalize();
      }
      this.tmpT.cross(this.tmpU, this.tmpV).normalize();

      for (int s = 0; s < sides; s++) {
         float v0 = (float)s / (float)sides;
         float v1 = (float)(s + 1) / (float)sides;
         float a0 = v0 * Mth.TWO_PI;
         float a1 = v1 * Mth.TWO_PI;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

         float n0x = this.tmpU.x * c0 + this.tmpV.x * s0;
         float n0y = this.tmpU.y * c0 + this.tmpV.y * s0;
         float n0z = this.tmpU.z * c0 + this.tmpV.z * s0;
         float n1x = this.tmpU.x * c1 + this.tmpV.x * s1;
         float n1y = this.tmpU.y * c1 + this.tmpV.y * s1;
         float n1z = this.tmpU.z * c1 + this.tmpV.z * s1;

         float fnx = n0x + n1x, fny = n0y + n1y, fnz = n0z + n1z;
         float invF = 1.0F / Math.max(1.0E-5F, (float)Math.sqrt(fnx * fnx + fny * fny + fnz * fnz));
         fnx *= invF; fny *= invF; fnz *= invF;

         float ax = x0 + n0x * r0, ay = y0 + n0y * r0, az = z0 + n0z * r0;
         float bx = x1 + n0x * r1, by = y1 + n0y * r1, bz = z1 + n0z * r1;
         float cx = x1 + n1x * r1, cy = y1 + n1y * r1, cz = z1 + n1z * r1;
         float dx = x0 + n1x * r0, dy = y0 + n1y * r0, dz = z0 + n1z * r0;

         this.emitSolidTriOutward(
            this.solidBuilder,
            ax, ay, az, 0.0F, v0,
            bx, by, bz, 1.0F, v0,
            cx, cy, cz, 1.0F, v1,
            alpha, energy, spanT, style, fnx, fny, fnz, uv1x, uv1y, uv2x, uv2y
         );
         this.emitSolidTriOutward(
            this.solidBuilder,
            ax, ay, az, 0.0F, v0,
            cx, cy, cz, 1.0F, v1,
            dx, dy, dz, 0.0F, v1,
            alpha, energy, spanT, style, fnx, fny, fnz, uv1x, uv1y, uv2x, uv2y
         );
      }
   }

   /** 构建 12 面修长六方双锥凸包蓝宝石棱镜星晶（进 crystalVbo，严格朝外法线 + CCW 绕序 + 精确重心坐标）。 */
   protected void buildHexBiPyramidCrystal(
      double cx, double cy, double cz,
      float radius, float halfHeight,
      float spinRad, float tiltRad,
      float alpha, float energy,
      int wingIdx, float seed01, int combatPacked
   ) {
      if (radius <= 0.004F) {
         return;
      }
      this.ringRot.identity().rotateZ(tiltRad).rotateY(spinRad).rotateX(0.28F);
      this.emitBiPyramidCrystal(cx, cy, cz, radius, halfHeight, 6, true, alpha, energy, wingIdx, seed01, combatPacked);
   }

   /** 构建 8 面体精密小星珠/伴生碎钻星晶（进 crystalVbo）。 */
   protected void buildOctaCrystal(
      double cx, double cy, double cz,
      float radius, float halfHeight,
      float spinRad, float tiltRad,
      float alpha, float energy,
      int wingIdx, float seed01, int combatPacked
   ) {
      if (radius <= 0.003F) {
         return;
      }
      this.ringRot.identity().rotateZ(tiltRad).rotateY(spinRad).rotateX(0.36F);
      this.emitBiPyramidCrystal(cx, cy, cz, radius, halfHeight, 4, false, alpha, energy, wingIdx, seed01, combatPacked);
   }

   private void emitBiPyramidCrystal(
      double cx, double cy, double cz,
      float radius, float halfHeight, int sides, boolean asymmetricEquator,
      float alpha, float energy,
      int wingIdx, float seed01, int combatPacked
   ) {
      int uv1x = 2 | ((wingIdx & 15) << 4);
      int uv1y = packUnit16(seed01);
      int uv2x = packUnit16(alpha);
      float packedEnergyA = Mth.clamp(energy / 3.0F, 0.05F, 1.0F);

      this.tmpP0.set(0.0F, halfHeight, 0.0F);
      this.ringRot.transform(this.tmpP0);
      float topX = (float)(cx + this.tmpP0.x);
      float topY = (float)(cy + this.tmpP0.y);
      float topZ = (float)(cz + this.tmpP0.z);

      this.tmpP0.set(0.0F, -halfHeight, 0.0F);
      this.ringRot.transform(this.tmpP0);
      float botX = (float)(cx + this.tmpP0.x);
      float botY = (float)(cy + this.tmpP0.y);
      float botZ = (float)(cz + this.tmpP0.z);

      for (int s = 0; s < sides; s++) {
         float a0 = ((float)s / sides) * Mth.TWO_PI;
         float a1 = ((float)(s + 1) / sides) * Mth.TWO_PI;
         float r0 = asymmetricEquator ? (radius * ((s & 1) == 0 ? 1.10F : 0.88F)) : radius;
         float r1 = asymmetricEquator ? (radius * (((s + 1) & 1) == 0 ? 1.10F : 0.88F)) : radius;
         float yOff0 = asymmetricEquator ? (halfHeight * ((s & 1) == 0 ? 0.10F : -0.06F)) : 0.0F;
         float yOff1 = asymmetricEquator ? (halfHeight * (((s + 1) & 1) == 0 ? 0.10F : -0.06F)) : 0.0F;

         this.tmpP1.set(Mth.cos(a0) * r0, yOff0, Mth.sin(a0) * r0);
         this.ringRot.transform(this.tmpP1);
         float e0x = (float)(cx + this.tmpP1.x);
         float e0y = (float)(cy + this.tmpP1.y);
         float e0z = (float)(cz + this.tmpP1.z);

         this.tmpP2.set(Mth.cos(a1) * r1, yOff1, Mth.sin(a1) * r1);
         this.ringRot.transform(this.tmpP2);
         float e1x = (float)(cx + this.tmpP2.x);
         float e1y = (float)(cy + this.tmpP2.y);
         float e1z = (float)(cz + this.tmpP2.z);

         float u0 = (float)s / sides;
         float u1 = (float)(s + 1) / sides;

         this.emitBaryFacetOutward(
            (float)cx, (float)cy, (float)cz,
            topX, topY, topZ, 0.5F * (u0 + u1), 1.0F,
            e0x, e0y, e0z, u0, 0.5F,
            e1x, e1y, e1z, u1, 0.5F,
            packedEnergyA, uv1x, uv1y, uv2x, combatPacked
         );
         this.emitBaryFacetOutward(
            (float)cx, (float)cy, (float)cz,
            botX, botY, botZ, 0.5F * (u0 + u1), 0.0F,
            e1x, e1y, e1z, u1, 0.5F,
            e0x, e0y, e0z, u0, 0.5F,
            packedEnergyA, uv1x, uv1y, uv2x, combatPacked
         );
      }
   }

   /** 凸包晶体切面提交：按面心相对晶核中心自动校准绝对朝外法线与逆时针 CCW 绕序。 */
   private void emitBaryFacetOutward(
      float cx, float cy, float cz,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float energyA, int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      float ax = x1 - x0, ay = y1 - y0, az = z1 - z0;
      float bx = x2 - x0, by = y2 - y0, bz = z2 - z0;
      float nx = ay * bz - az * by;
      float ny = az * bx - ax * bz;
      float nz = ax * by - ay * bx;

      float midX = (x0 + x1 + x2) * (1.0F / 3.0F) - cx;
      float midY = (y0 + y1 + y2) * (1.0F / 3.0F) - cy;
      float midZ = (z0 + z1 + z2) * (1.0F / 3.0F) - cz;
      boolean flip = (nx * midX + ny * midY + nz * midZ) < 0.0F;
      if (flip) {
         nx = -nx; ny = -ny; nz = -nz;
      }
      float inv = 1.0F / Math.max(1.0E-6F, (float)Math.sqrt(nx * nx + ny * ny + nz * nz));
      nx *= inv; ny *= inv; nz *= inv;

      if (!flip) {
         this.crystalBuilder.addVertex(x0, y0, z0).setColor(1.0F, 0.0F, 0.0F, energyA).setUv(u0, v0).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
         this.crystalBuilder.addVertex(x1, y1, z1).setColor(0.0F, 1.0F, 0.0F, energyA).setUv(u1, v1).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
         this.crystalBuilder.addVertex(x2, y2, z2).setColor(0.0F, 0.0F, 1.0F, energyA).setUv(u2, v2).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
      } else {
         this.crystalBuilder.addVertex(x0, y0, z0).setColor(1.0F, 0.0F, 0.0F, energyA).setUv(u0, v0).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
         this.crystalBuilder.addVertex(x2, y2, z2).setColor(0.0F, 0.0F, 1.0F, energyA).setUv(u2, v2).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
         this.crystalBuilder.addVertex(x1, y1, z1).setColor(0.0F, 1.0F, 0.0F, energyA).setUv(u1, v1).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
      }
      this.crystalVerts += 3;
   }

   /** 实体金属三角形提交：自动比对期望朝外法线校准 CCW 绕序，硬件背面剔除 100% 零翻面。 */
   protected void emitSolidTriOutward(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float r, float g, float b, float a,
      float nx, float ny, float nz,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      float ax = x1 - x0, ay = y1 - y0, az = z1 - z0;
      float bx = x2 - x0, by = y2 - y0, bz = z2 - z0;
      float gnx = ay * bz - az * by;
      float gny = az * bx - ax * bz;
      float gnz = ax * by - ay * bx;
      boolean flip = (gnx * nx + gny * ny + gnz * nz) < 0.0F;

      float cr = Mth.clamp(r, 0.0F, 1.0F);
      float cg = Mth.clamp(g * 0.5F, 0.0F, 1.0F);
      float cb = Mth.clamp(b, 0.0F, 1.0F);
      float ca = Mth.clamp(a, 0.0F, 1.0F);

      if (!flip) {
         buf.addVertex(x0, y0, z0).setColor(cr, cg, cb, ca).setUv(u0, v0).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
         buf.addVertex(x1, y1, z1).setColor(cr, cg, cb, ca).setUv(u1, v1).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
         buf.addVertex(x2, y2, z2).setColor(cr, cg, cb, ca).setUv(u2, v2).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
      } else {
         buf.addVertex(x0, y0, z0).setColor(cr, cg, cb, ca).setUv(u0, v0).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
         buf.addVertex(x2, y2, z2).setColor(cr, cg, cb, ca).setUv(u2, v2).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
         buf.addVertex(x1, y1, z1).setColor(cr, cg, cb, ca).setUv(u1, v1).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx, ny, nz);
      }
      this.solidVerts += 3;
   }

   protected void emitGlassTri(
      float x0, float y0, float z0, float u0, float v0, float nx0, float ny0, float nz0,
      float x1, float y1, float z1, float u1, float v1, float nx1, float ny1, float nz1,
      float x2, float y2, float z2, float u2, float v2, float nx2, float ny2, float nz2,
      float r, float g, float b, float a,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      float cr = Mth.clamp(r, 0.0F, 1.0F);
      float cg = Mth.clamp(g * 0.5F, 0.0F, 1.0F);
      float cb = Mth.clamp(b, 0.0F, 1.0F);
      float ca = Mth.clamp(a, 0.0F, 1.0F);
      this.glassBuilder.addVertex(x0, y0, z0).setColor(cr, cg, cb, ca).setUv(u0, v0).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx0, ny0, nz0);
      this.glassBuilder.addVertex(x1, y1, z1).setColor(cr, cg, cb, ca).setUv(u1, v1).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx1, ny1, nz1);
      this.glassBuilder.addVertex(x2, y2, z2).setColor(cr, cg, cb, ca).setUv(u2, v2).setUv1(uv1x, uv1y).setUv2(uv2x, uv2y).setNormal(nx2, ny2, nz2);
      this.glassVerts += 3;
   }

   protected void ringPointBodyLocal(Matrix3f rot, float cosA, float sinA, float r, float z, float centerUp, float centerBack, Vector3f out) {
      out.set(cosA * r, sinA * r, z);
      rot.transform(out);
      out.y += centerUp;
      out.z += centerBack;
   }

   protected void ringPointRel(
      Matrix3f rot, float cosA, float sinA, float r, float z, float centerUp, float centerBack,
      double baseRelX, double baseRelY, double baseRelZ,
      float leftX, float leftZ, float backX, float backZ,
      Vector3f outRel
   ) {
      outRel.set(cosA * r, sinA * r, z);
      rot.transform(outRel);
      float lx = outRel.x;
      float ly = outRel.y + centerUp;
      float lz = outRel.z + centerBack;
      outRel.set(
         (float)(baseRelX + lx * leftX + lz * backX),
         (float)(baseRelY + ly),
         (float)(baseRelZ + lx * leftZ + lz * backZ)
      );
   }

   /** 结束构网并单次上传三份紧凑动态 VBO。 */
   public boolean uploadFrame() {
      if (!this.building) {
         return false;
      }
      this.building = false;
      boolean any = false;
      this.solidVbo = uploadOne(this.solidBuilder, this.solidVbo, this.solidVerts);
      this.solidBuilder = null;
      if (this.solidVerts > 0 && this.solidVbo != null) {
         any = true;
      }
      this.glassVbo = uploadOne(this.glassBuilder, this.glassVbo, this.glassVerts);
      this.glassBuilder = null;
      if (this.glassVerts > 0 && this.glassVbo != null) {
         any = true;
      }
      this.crystalVbo = uploadOne(this.crystalBuilder, this.crystalVbo, this.crystalVerts);
      this.crystalBuilder = null;
      if (this.crystalVerts > 0 && this.crystalVbo != null) {
         any = true;
      }
      return any;
   }

   @Nullable
   private static VertexBuffer uploadOne(@Nullable BufferBuilder builder, @Nullable VertexBuffer vbo, int verts) {
      MeshData mesh = builder != null ? builder.build() : null;
      if (mesh == null || verts <= 0) {
         if (mesh != null) {
            mesh.close();
         }
         return vbo;
      }
      if (vbo == null) {
         vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      vbo.bind();
      vbo.upload(mesh);
      VertexBuffer.unbind();
      return vbo;
   }

   @Nullable
   public VertexBuffer solidVbo() {
      return this.solidVerts > 0 ? this.solidVbo : null;
   }

   @Nullable
   public VertexBuffer glassVbo() {
      return this.glassVerts > 0 ? this.glassVbo : null;
   }

   @Nullable
   public VertexBuffer crystalVbo() {
      return this.crystalVerts > 0 ? this.crystalVbo : null;
   }

   public int totalVertexCount() {
      return this.solidVerts + this.glassVerts + this.crystalVerts;
   }

   private void abortActiveBuilds() {
      discardQuiet(this.solidBuilder);
      discardQuiet(this.glassBuilder);
      discardQuiet(this.crystalBuilder);
      this.solidBuilder = null;
      this.glassBuilder = null;
      this.crystalBuilder = null;
      this.building = false;
   }

   public void destroy() {
      this.abortActiveBuilds();
      if (RenderSystem.isOnRenderThread()) {
         if (this.solidVbo != null) {
            this.solidVbo.close();
            this.solidVbo = null;
         }
         if (this.glassVbo != null) {
            this.glassVbo.close();
            this.glassVbo = null;
         }
         if (this.crystalVbo != null) {
            this.crystalVbo.close();
            this.crystalVbo = null;
         }
      }
      this.solidByteBuffer.close();
      this.glassByteBuffer.close();
      this.crystalByteBuffer.close();
      this.solidVerts = 0;
      this.glassVerts = 0;
      this.crystalVerts = 0;
   }

   private static void discardQuiet(@Nullable BufferBuilder builder) {
      if (builder != null) {
         try {
            MeshData stray = builder.build();
            if (stray != null) {
               stray.close();
            }
         } catch (Throwable ignored) {
         }
      }
   }

   protected static int packUnit16(float value01) {
      return Mth.clamp(Math.round(value01 * 30000.0F), 0, 30000);
   }
}
