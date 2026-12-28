package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * D1 东方魔龙立体 3D 黑曜龙爪构建器（前胸双爪 + 后胯双爪）。
 * <p>
 * 每只龙肢由厚实护肩重甲盾、四环饱满肌骨上臂、咬合式肘关节护甲与倒掠逆鳞刃、
 * 护腕前臂甲、宽厚掌甲与五根内扣弯勾镰刃龙爪（四前抓爪 + 一对生后距爪）构成。
 */
final class DraconicClawBuilder {
   private static final int BONE_SIDES = 6;
   private static final float[] COS6 = new float[BONE_SIDES];
   private static final float[] SIN6 = new float[BONE_SIDES];

   // 四前爪与一对生后距爪的扇形偏角（弧度）、长度系数与猛禽内扣弯度
   private static final float[] TALON_YAW = new float[]{-0.52F, -0.18F, 0.18F, 0.52F, 2.74F};
   private static final float[] TALON_LEN = new float[]{0.86F, 1.10F, 1.06F, 0.84F, 0.66F};
   private static final float[] TALON_CURL = new float[]{0.86F, 0.96F, 0.94F, 0.84F, 0.72F};

   static {
      for (int i = 0; i < BONE_SIDES; i++) {
         float a = (float)(i * (Math.PI * 2.0D / BONE_SIDES));
         COS6[i] = Mth.cos(a);
         SIN6[i] = Mth.sin(a);
      }
   }

   private final Vector3f[][] ring4 = new Vector3f[4][BONE_SIDES];
   private final Vector3f[] quadR0 = new Vector3f[4];
   private final Vector3f[] quadR1 = new Vector3f[4];
   private final Vector3f tmpFwd = new Vector3f();
   private final Vector3f tmpSh = new Vector3f();
   private final Vector3f tmpEl = new Vector3f();
   private final Vector3f tmpElOverA = new Vector3f();
   private final Vector3f tmpElOverB = new Vector3f();
   private final Vector3f tmpWr = new Vector3f();
   private final Vector3f tmpPalm = new Vector3f();
   private final Vector3f tmpU = new Vector3f();
   private final Vector3f tmpV = new Vector3f();
   private final Vector3f tmpW = new Vector3f();
   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();
   private final Vector3f tmpC = new Vector3f();
   private final Vector3f tmpD = new Vector3f();
   private final Vector3f tmpE = new Vector3f();
   private final Vector3f tmpN = new Vector3f();

   DraconicClawBuilder() {
      for (int r = 0; r < 4; r++) {
         for (int k = 0; k < BONE_SIDES; k++) {
            this.ring4[r][k] = new Vector3f();
         }
      }
      for (int k = 0; k < 4; k++) {
         this.quadR0[k] = new Vector3f();
         this.quadR1[k] = new Vector3f();
      }
   }

   /** 为整条盘龙在胸段（u≈0.21）与后腰（u≈0.58）各挂接一对立体黑曜五指魔龙爪，并写出四爪实时腕锚点。 */
   int emitAllDragonClaws(
      BufferBuilder builder,
      Vector3f[] points,
      Vector3f[] normals,
      Vector3f[] binormals,
      Vector3f[] tangents,
      float[] uCoords,
      int frameCount,
      DraconicSpineBuilder.RadiusProfile profile,
      DraconicSpineBuilder.SpineStyle style,
      float timeSec,
      DraconicSpineBuilder.HeadAnchors anchorsOut
   ) {
      anchorsOut.clawCount = 0;
      if (frameCount < 10) {
         return 0;
      }
      boolean surge = style.pulseByte() >= 180;
      int verts = 0;
      verts += emitClawPairAt(builder, points, normals, binormals, tangents, uCoords, frameCount, profile, style, 0.21F, 1.00F, 0, timeSec, surge, anchorsOut);
      verts += emitClawPairAt(builder, points, normals, binormals, tangents, uCoords, frameCount, profile, style, 0.58F, 0.88F, 1, timeSec, surge, anchorsOut);
      return verts;
   }

   private int emitClawPairAt(
      BufferBuilder builder,
      Vector3f[] points,
      Vector3f[] normals,
      Vector3f[] binormals,
      Vector3f[] tangents,
      float[] uCoords,
      int frameCount,
      DraconicSpineBuilder.RadiusProfile profile,
      DraconicSpineBuilder.SpineStyle style,
      float targetU,
      float limbScale,
      int pairIdx,
      float timeSec,
      boolean surge,
      DraconicSpineBuilder.HeadAnchors anchorsOut
   ) {
      int seg = findClosestSegment(uCoords, frameCount, targetU);
      float u = uCoords[seg];
      float rad = profile.radiusAt(u);
      if (rad < 0.085F) {
         return 0;
      }

      Vector3f center = points[seg];
      Vector3f right = binormals[seg];
      Vector3f up = normals[seg];
      Vector3f back = tangents[seg];
      this.tmpFwd.set(back).negate();

      int verts = 0;
      for (int side = -1; side <= 1; side += 2) {
         float s = (float)side;
         float animSpeed = surge ? 2.8F : 1.9F;
         float phase = timeSec * animSpeed + (side < 0 ? 0.0F : 1.35F) + pairIdx * 2.15F;
         float swingFwd = Mth.sin(phase) * (surge ? 0.16F : 0.09F);
         float liftWave = Mth.cos(phase) * (surge ? 0.11F : 0.06F);
         float gripCurl = 0.5F + 0.5F * Mth.sin(phase * 1.4F + 0.6F);

         // 紧凑强壮的东方龙前肢比例，紧贴胸肋有力前扣
         float L = rad * 1.98F * limbScale;
         this.tmpSh.set(center)
            .fma(s * rad * 0.64F, right)
            .fma(-rad * 0.14F, up);

         float backBias = (pairIdx == 0) ? 0.28F : 0.42F;
         this.tmpEl.set(this.tmpSh)
            .fma(s * L * 0.42F, right)
            .fma(-L * (0.40F - liftWave * 0.16F), up)
            .fma(L * (backBias - swingFwd * 0.28F), back);

         float reachFwd = (pairIdx == 0) ? 0.58F : 0.42F;
         this.tmpWr.set(this.tmpEl)
            .fma(s * L * 0.10F, right)
            .fma(-L * (0.32F + liftWave * 0.14F), up)
            .fma(L * (reachFwd + swingFwd * 0.44F), this.tmpFwd);

         this.tmpPalm.set(this.tmpWr)
            .fma(-s * L * 0.04F, right)
            .fma(-L * 0.14F, up)
            .fma(L * 0.22F, this.tmpFwd);

         if (anchorsOut.clawCount < 4) {
            anchorsOut.clawRel[anchorsOut.clawCount++].set(this.tmpPalm);
         }

         // 上臂末端与前臂起端在肘部双向重叠嵌入，消除 90° 硬接缝
         this.tmpElOverA.set(this.tmpEl).sub(this.tmpSh).mul(1.12F).add(this.tmpSh);
         this.tmpElOverB.set(this.tmpEl).sub(this.tmpWr).mul(1.14F).add(this.tmpWr);

         // 5. 厚实护肩/护胯重甲覆盾（深黑曜贴合龙肋）
         verts += emitShoulderPauldron(builder, this.tmpSh, this.tmpEl, right, up, back, s, rad * 0.86F * limbScale, u, style);

         // 6. 肌肉上臂
         verts += emitSculptedLimbSegment(
            builder, this.tmpSh, this.tmpElOverA,
            rad * 0.58F * limbScale, rad * 0.54F * limbScale, rad * 0.48F * limbScale, rad * 0.40F * limbScale,
            u, u + 0.036F, DraconicSpineBuilder.PART_HEAD_ARMOR, 148, style
         );

         // 7. 肘部三片顺势倒掠黑曜逆鳞战刃
         verts += emitElbowSpurBlades(builder, this.tmpEl, right, up, back, s, L * 0.54F, u + 0.036F, style);

         // 8. 装甲前臂护腕
         verts += emitSculptedLimbSegment(
            builder, this.tmpElOverB, this.tmpWr,
            rad * 0.43F * limbScale, rad * 0.44F * limbScale, rad * 0.37F * limbScale, rad * 0.32F * limbScale,
            u + 0.036F, u + 0.068F, DraconicSpineBuilder.PART_HEAD_ARMOR, 162, style
         );

         // 9. 宽厚腕甲与掌骨块
         verts += emitSculptedLimbSegment(
            builder, this.tmpWr, this.tmpPalm,
            rad * 0.35F * limbScale, rad * 0.40F * limbScale, rad * 0.38F * limbScale, rad * 0.28F * limbScale,
            u + 0.068F, u + 0.088F, DraconicSpineBuilder.PART_HEAD_ARMOR, 174, style
         );

         // 10. 五指粗根内扣弯勾镰刃龙爪（4 前抓爪 + 1 对生后距爪）
         verts += emitFiveTalons(builder, this.tmpPalm, right, up, this.tmpFwd, s, L * 0.56F, gripCurl, u + 0.088F, style);
      }
      return verts;
   }

   private int emitShoulderPauldron(
      BufferBuilder builder, Vector3f sh, Vector3f el,
      Vector3f right, Vector3f up, Vector3f back,
      float s, float size, float u, DraconicSpineBuilder.SpineStyle style
   ) {
      this.tmpA.set(sh).fma(size * 0.85F, up).fma(-size * 0.55F, back).fma(-s * size * 0.16F, right);
      this.tmpB.set(sh).fma(s * size * 0.96F, right).fma(size * 0.30F, up).fma(size * 0.20F, back);
      this.tmpC.set(sh).fma(s * size * 0.58F, right).fma(size * 0.40F, up).fma(size * 1.18F, back);
      this.tmpD.set(el).lerp(sh, 0.42F).fma(s * size * 0.45F, right).fma(-size * 0.12F, up);
      this.tmpE.set(sh).fma(s * size * 0.35F, right).fma(-size * 0.50F, up).fma(-size * 0.48F, back);

      int verts = 0;
      verts += emitFlatTri(builder, this.tmpA, this.tmpB, this.tmpC, u, 0.15F, u, 0.48F, u, 0.88F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 162);
      verts += emitFlatTri(builder, this.tmpB, this.tmpD, this.tmpC, u, 0.48F, u, 0.35F, u, 0.88F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 158);
      verts += emitFlatTri(builder, this.tmpA, this.tmpE, this.tmpB, u, 0.15F, u, 0.30F, u, 0.48F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 150);
      verts += emitFlatTri(builder, this.tmpE, this.tmpD, this.tmpB, u, 0.30F, u, 0.35F, u, 0.48F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 144);
      verts += emitFlatTri(builder, this.tmpA, this.tmpC, this.tmpE, u, 0.15F, u, 0.88F, u, 0.30F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 136);
      return verts;
   }

   private int emitElbowSpurBlades(
      BufferBuilder builder, Vector3f el,
      Vector3f right, Vector3f up, Vector3f back,
      float s, float bladeLen, float u, DraconicSpineBuilder.SpineStyle style
   ) {
      int verts = 0;
      final float[] lenMul = new float[]{1.05F, 0.76F, 0.54F};
      final float[] upBias = new float[]{0.22F, -0.02F, -0.24F};
      final float[] outBias = new float[]{0.24F, 0.30F, 0.20F};
      for (int b = 0; b < 3; b++) {
         float l = bladeLen * lenMul[b];
         float w = l * 0.14F;
         this.tmpA.set(el).fma(w, up).fma(-w * 0.5F, back);
         this.tmpB.set(el).fma(-w, up).fma(-w * 0.5F, back);
         this.tmpC.set(el).fma(s * w * 1.05F, right).fma(l * 0.42F, back).fma(l * upBias[b] * 0.36F, up);
         this.tmpD.set(el).fma(-s * w * 0.52F, right).fma(l * 0.42F, back).fma(l * upBias[b] * 0.36F, up);
         this.tmpE.set(el)
            .fma(s * l * outBias[b], right)
            .fma(l * upBias[b], up)
            .fma(l * 1.02F, back);
         verts += emitFlatTri(builder, this.tmpA, this.tmpC, this.tmpE, u, 0.08F, u, 0.48F, u, 0.96F, style, DraconicSpineBuilder.PART_HORN_SPIKE, 224);
         verts += emitFlatTri(builder, this.tmpB, this.tmpE, this.tmpC, u, 0.08F, u, 0.96F, u, 0.48F, style, DraconicSpineBuilder.PART_HORN_SPIKE, 224);
         verts += emitFlatTri(builder, this.tmpA, this.tmpE, this.tmpD, u, 0.08F, u, 0.96F, u, 0.48F, style, DraconicSpineBuilder.PART_HORN_SPIKE, 212);
         verts += emitFlatTri(builder, this.tmpB, this.tmpD, this.tmpE, u, 0.08F, u, 0.48F, u, 0.96F, style, DraconicSpineBuilder.PART_HORN_SPIKE, 212);
      }
      return verts;
   }

   private int emitFiveTalons(
      BufferBuilder builder, Vector3f palm,
      Vector3f right, Vector3f up, Vector3f fwd,
      float s, float baseLen, float gripCurl, float u, DraconicSpineBuilder.SpineStyle style
   ) {
      int verts = 0;
      for (int f = 0; f < 5; f++) {
         float yaw = TALON_YAW[f] * s;
         float cy = Mth.cos(yaw);
         float sy = Mth.sin(yaw);
         this.tmpU.set(fwd).mul(cy).fma(sy, right);
         DraconicSpineBuilder.safeNormalize(this.tmpU, fwd.x, fwd.y, fwd.z);
         this.tmpV.set(up).cross(this.tmpU);
         DraconicSpineBuilder.safeNormalize(this.tmpV, right.x, right.y, right.z);

         float len = baseLen * TALON_LEN[f];
         float curl = TALON_CURL[f] + gripCurl * 0.20F;
         float rRoot = len * 0.205F;
         float rMid = len * 0.132F;

         // 指节先微拱再向掌心下方急弯回钩，呈现掠空抓握的立体弧度
         float cupIn = (f < 4) ? -s * len * 0.14F : s * len * 0.10F;
         this.tmpA.set(palm).fma(rRoot * 0.95F, this.tmpU);
         this.tmpB.set(this.tmpA)
            .fma(len * 0.44F, this.tmpU)
            .fma(-len * (0.14F + curl * 0.16F), up)
            .fma(cupIn * 0.45F, right);
         this.tmpC.set(this.tmpB)
            .fma(len * (0.24F - curl * 0.28F), this.tmpU)
            .fma(-len * (0.64F + curl * 0.42F), up)
            .fma(cupIn, right);

         buildQuadRing(this.tmpA, this.tmpV, up, rRoot, rRoot * 1.24F, this.quadR0);
         buildQuadRing(this.tmpB, this.tmpV, up, rMid, rMid * 1.28F, this.quadR1);

         for (int k = 0; k < 4; k++) {
            int kn = (k + 1) % 4;
            verts += emitFlatQuad(
               builder,
               this.quadR0[k], this.quadR1[k], this.quadR1[kn], this.quadR0[kn],
               u, 0.06F, u, 0.48F, u, 0.48F, u, 0.06F,
               style, DraconicSpineBuilder.PART_HORN_SPIKE, 196
            );
            verts += emitFlatTri(
               builder,
               this.quadR1[k], this.tmpC, this.quadR1[kn],
               u, 0.48F, u, 0.98F, u, 0.48F,
               style, DraconicSpineBuilder.PART_HORN_SPIKE, 248
            );
         }
      }
      return verts;
   }

   /** 构建四环收腰肌肉与护臂轮廓，UV.x 沿骨骼顺延推进，UV.y 环向包裹供黑曜鳞片贴图采样。 */
   private int emitSculptedLimbSegment(
      BufferBuilder builder, Vector3f a, Vector3f b,
      float r0, float r1, float r2, float r3,
      float uStart, float uEnd, int partType, int rimByte, DraconicSpineBuilder.SpineStyle style
   ) {
      this.tmpW.set(b).sub(a);
      if (this.tmpW.lengthSquared() < 1.0E-6F) {
         return 0;
      }
      this.tmpW.normalize();
      if (Math.abs(this.tmpW.y) < 0.92F) {
         this.tmpU.set(0.0F, 1.0F, 0.0F).cross(this.tmpW);
      } else {
         this.tmpU.set(1.0F, 0.0F, 0.0F).cross(this.tmpW);
      }
      DraconicSpineBuilder.safeNormalize(this.tmpU, 1.0F, 0.0F, 0.0F);
      this.tmpV.set(this.tmpW).cross(this.tmpU);
      DraconicSpineBuilder.safeNormalize(this.tmpV, 0.0F, 1.0F, 0.0F);

      final float[] tFrac = new float[]{0.0F, 0.34F, 0.68F, 1.0F};
      final float[] rArr = new float[]{r0, r1, r2, r3};
      for (int s = 0; s < 4; s++) {
         this.tmpA.set(a).lerp(b, tFrac[s]);
         fillHexRing(this.tmpA, this.tmpU, this.tmpV, rArr[s], this.ring4[s]);
      }

      int verts = 0;
      for (int s = 0; s < 3; s++) {
         float ua = Mth.lerp(tFrac[s], uStart, uEnd);
         float ub = Mth.lerp(tFrac[s + 1], uStart, uEnd);
         for (int k = 0; k < BONE_SIDES; k++) {
            int kn = (k + 1) % BONE_SIDES;
            float v0 = (float)k / (float)BONE_SIDES;
            float v1 = (float)(k + 1) / (float)BONE_SIDES;
            verts += emitFlatQuad(
               builder,
               this.ring4[s][k], this.ring4[s + 1][k], this.ring4[s + 1][kn], this.ring4[s][kn],
               ua, v0, ub, v0, ub, v1, ua, v1,
               style, partType, rimByte
            );
         }
      }
      return verts;
   }

   private static void fillHexRing(Vector3f c, Vector3f u, Vector3f v, float r, Vector3f[] out) {
      for (int k = 0; k < BONE_SIDES; k++) {
         out[k].set(c).fma(COS6[k] * r, u).fma(SIN6[k] * r, v);
      }
   }

   private static void buildQuadRing(Vector3f c, Vector3f right, Vector3f up, float rx, float ry, Vector3f[] out) {
      out[0].set(c).fma(rx, right);
      out[1].set(c).fma(ry, up);
      out[2].set(c).fma(-rx, right);
      out[3].set(c).fma(-ry, up);
   }

   private static int findClosestSegment(float[] uCoords, int count, float targetU) {
      int best = 1;
      float bestDist = Float.MAX_VALUE;
      for (int i = 1; i < count - 1; i++) {
         float d = Math.abs(uCoords[i] - targetU);
         if (d < bestDist) {
            bestDist = d;
            best = i;
         }
      }
      return best;
   }

   private int emitFlatQuad(
      BufferBuilder b,
      Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
      float u0, float v0, float u1, float v1, float u2, float v2, float u3, float v3,
      DraconicSpineBuilder.SpineStyle st, int partType, int rimByte
   ) {
      DraconicSpineBuilder.computeTriNormal(p0, p1, p2, this.tmpN);
      DraconicSpineBuilder.emitTriStatic(b, p0, this.tmpN, u0, v0, p1, this.tmpN, u1, v1, p2, this.tmpN, u2, v2, st, partType, rimByte);
      DraconicSpineBuilder.emitTriStatic(b, p0, this.tmpN, u0, v0, p2, this.tmpN, u2, v2, p3, this.tmpN, u3, v3, st, partType, rimByte);
      return 6;
   }

   private int emitFlatTri(
      BufferBuilder b,
      Vector3f p0, Vector3f p1, Vector3f p2,
      float u0, float v0, float u1, float v1, float u2, float v2,
      DraconicSpineBuilder.SpineStyle st, int partType, int rimByte
   ) {
      DraconicSpineBuilder.computeTriNormal(p0, p1, p2, this.tmpN);
      DraconicSpineBuilder.emitTriStatic(b, p0, this.tmpN, u0, v0, p1, this.tmpN, u1, v1, p2, this.tmpN, u2, v2, st, partType, rimByte);
      return 3;
   }
}
