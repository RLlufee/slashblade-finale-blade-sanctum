package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * D1 修长倒三角黑曜魔龙首、S 形连弧巨角、羽状弧弯腮冠、立面背棘、五刃尾鳍及外廓暗焰辅助构建器。
 * <p>
 * 由 {@link DraconicSpineBuilder} 包内调用，复用成员变量缓冲以减少每帧临时对象创建。
 */
final class DraconicSpineHeadAndTail {
   // 10 断面 12 边形一体切面龙颅与锐楔窄吻（+Z=吻尖前向, +Y=额顶上方, +X=右侧）
   // 截面直接内嵌眉檐外挑(k=2,10)、眼眶内凹(k=3,9)、颧骨折棱(k=4,8)与拱形暗上颚(k=6)
   private static final int CRANIUM_RINGS = 10;
   private static final int CRANIUM_SIDES = 12;
   private static final float[] CR_Z = {-0.88F, -0.44F, -0.08F, 0.22F, 0.46F, 0.72F, 0.96F, 1.14F, 1.26F, 1.34F};
   private static final float[] CR_Y_CEN = {0.04F, 0.10F, 0.14F, 0.12F, 0.08F, 0.04F, 0.01F, -0.02F, -0.05F, -0.09F};
   private static final float[] CR_W = {0.48F, 0.62F, 0.64F, 0.54F, 0.40F, 0.30F, 0.24F, 0.17F, 0.09F, 0.02F};
   private static final float[] CR_H_TOP = {0.42F, 0.50F, 0.50F, 0.40F, 0.30F, 0.22F, 0.17F, 0.13F, 0.08F, 0.03F};
   private static final float[] CR_H_BOT = {0.32F, 0.28F, 0.24F, 0.20F, 0.17F, 0.15F, 0.13F, 0.11F, 0.08F, 0.03F};
   private static final float[] CR_BROW = {0.90F, 1.04F, 1.10F, 1.04F, 0.92F, 0.82F, 0.76F, 0.70F, 0.65F, 0.60F};
   private static final float[] CR_SOCK = {0.90F, 0.88F, 0.78F, 0.62F, 0.70F, 0.86F, 0.90F, 0.92F, 0.92F, 0.90F};
   private static final float[] CR_CHEEK = {0.92F, 1.08F, 1.14F, 0.98F, 0.88F, 0.90F, 0.94F, 0.90F, 0.85F, 0.80F};

   private static final float[] PROF_X = {
      0.00F, 0.34F, 0.86F, 0.70F, 1.00F, 0.66F,
      0.00F, -0.66F, -1.00F, -0.70F, -0.86F, -0.34F
   };
   private static final float[] PROF_Y = {
      1.00F, 0.76F, 0.58F, 0.16F, -0.22F, -0.78F,
      -0.34F, -0.78F, -0.22F, 0.16F, 0.58F, 0.76F
   };

   // 收紧尖 V 龙骨下颌 8 断面轮廓（约 12° 冷峻咬合缝，前端急剧收拢为黑曜尖刃下巴）
   private static final int JAW_RINGS = 8;
   private static final int JAW_SIDES = 6;
   private static final float[] JW_Z = {-0.44F, -0.14F, 0.16F, 0.46F, 0.74F, 0.96F, 1.12F, 1.22F};
   private static final float[] JW_Y = {-0.10F, -0.15F, -0.20F, -0.24F, -0.27F, -0.27F, -0.25F, -0.20F};
   private static final float[] JW_W = {0.44F, 0.39F, 0.33F, 0.26F, 0.19F, 0.12F, 0.055F, 0.012F};
   private static final float[] JW_H = {0.17F, 0.16F, 0.14F, 0.13F, 0.12F, 0.10F, 0.075F, 0.035F};

   // 贴合眉檐的细窄锐棱护眉翼（随颅骨眉棱自然向后斜扬至颞冠，避免粗眉贴条与遮瞳）
   private static final float[] BROW_X = {0.29F, 0.49F, 0.64F, 0.78F, 0.94F};
   private static final float[] BROW_Y = {0.28F, 0.375F, 0.455F, 0.54F, 0.65F};
   private static final float[] BROW_Z = {0.46F, 0.20F, -0.10F, -0.46F, -0.84F};
   private static final float[] BROW_RX = {0.020F, 0.042F, 0.048F, 0.032F, 0.004F};
   private static final float[] BROW_RY = {0.016F, 0.028F, 0.034F, 0.022F, 0.004F};

   // S 形竖琴弯弧主巨角（8 环连续六棱放样：先厚重外展，再向内上钩起收锋）
   private static final float[] HORN_X = {0.20F, 0.36F, 0.54F, 0.72F, 0.85F, 0.90F, 0.86F, 0.76F};
   private static final float[] HORN_Y = {0.42F, 0.58F, 0.78F, 1.04F, 1.34F, 1.66F, 1.98F, 2.30F};
   private static final float[] HORN_Z = {-0.14F, -0.44F, -0.78F, -1.10F, -1.36F, -1.56F, -1.68F, -1.74F};
   private static final float[] HORN_R = {0.175F, 0.150F, 0.125F, 0.098F, 0.072F, 0.048F, 0.024F, 0.004F};

   // 主巨角内侧上扬副枝（4 环连续放样）
   private static final float[] TINE_X = {0.36F, 0.42F, 0.44F, 0.42F};
   private static final float[] TINE_Y = {0.64F, 0.88F, 1.12F, 1.36F};
   private static final float[] TINE_Z = {-0.54F, -0.70F, -0.84F, -0.94F};
   private static final float[] TINE_R = {0.075F, 0.056F, 0.032F, 0.004F};

   // 四簇弧弯羽刃腮冠（5 环连续放样弯刃，由颞颊呈冠羽状向外上方展开）
   private static final float[] PLUME1_X = {0.50F, 0.74F, 0.98F, 1.18F, 1.28F};
   private static final float[] PLUME1_Y = {0.34F, 0.44F, 0.60F, 0.82F, 1.12F};
   private static final float[] PLUME1_Z = {-0.18F, -0.46F, -0.76F, -1.04F, -1.24F};
   private static final float[] PLUME1_RX = {0.090F, 0.080F, 0.060F, 0.035F, 0.004F};
   private static final float[] PLUME1_RY = {0.055F, 0.048F, 0.036F, 0.020F, 0.003F};

   private static final float[] PLUME2_X = {0.54F, 0.80F, 1.06F, 1.24F, 1.34F};
   private static final float[] PLUME2_Y = {0.18F, 0.22F, 0.32F, 0.48F, 0.68F};
   private static final float[] PLUME2_Z = {-0.16F, -0.44F, -0.74F, -1.04F, -1.26F};
   private static final float[] PLUME2_RX = {0.090F, 0.080F, 0.060F, 0.035F, 0.004F};
   private static final float[] PLUME2_RY = {0.050F, 0.044F, 0.032F, 0.018F, 0.003F};

   private static final float[] PLUME3_X = {0.50F, 0.74F, 0.96F, 1.10F, 1.16F};
   private static final float[] PLUME3_Y = {0.02F, -0.01F, 0.02F, 0.08F, 0.16F};
   private static final float[] PLUME3_Z = {-0.18F, -0.48F, -0.78F, -1.06F, -1.26F};
   private static final float[] PLUME3_RX = {0.080F, 0.070F, 0.050F, 0.030F, 0.004F};
   private static final float[] PLUME3_RY = {0.045F, 0.038F, 0.028F, 0.016F, 0.003F};

   private static final float[] PLUME4_X = {0.38F, 0.56F, 0.72F, 0.82F, 0.86F};
   private static final float[] PLUME4_Y = {-0.14F, -0.20F, -0.24F, -0.24F, -0.20F};
   private static final float[] PLUME4_Z = {-0.22F, -0.50F, -0.78F, -1.02F, -1.18F};
   private static final float[] PLUME4_RX = {0.065F, 0.055F, 0.040F, 0.022F, 0.004F};
   private static final float[] PLUME4_RY = {0.038F, 0.032F, 0.024F, 0.014F, 0.003F};

   // 东方长龙须 10 环平滑 S 曲线（贴合窄吻侧根部向后自然飘掠）
   private static final int WHISK_RINGS = 10;
   private static final float[] WHISK_X = new float[WHISK_RINGS];
   private static final float[] WHISK_Y = new float[WHISK_RINGS];
   private static final float[] WHISK_Z = new float[WHISK_RINGS];
   private static final float[] WHISK_R = new float[WHISK_RINGS];

   static {
      for (int i = 0; i < WHISK_RINGS; i++) {
         float t = (float)i / (float)(WHISK_RINGS - 1);
         WHISK_X[i] = 0.21F + 1.02F * (float)Math.pow(t, 0.80D);
         WHISK_Y[i] = -0.02F - 0.14F * Mth.sin(t * (float)Math.PI * 1.15F) + 0.09F * Mth.sin(t * (float)Math.PI * 2.05F) * t;
         WHISK_Z[i] = 0.86F - 2.68F * t;
         WHISK_R[i] = (i == WHISK_RINGS - 1) ? 0.003F : (0.022F * (1.0F - 0.82F * t));
      }
   }

   private static final int MAX_CURVE_RINGS = 10;
   private static final int MAX_CURVE_SIDES = 6;

   private final Vector3f[][] craniumPos = new Vector3f[CRANIUM_RINGS][CRANIUM_SIDES];
   private final Vector3f[][] jawPos = new Vector3f[JAW_RINGS][JAW_SIDES];
   private final Vector3f[][] curveRings = new Vector3f[MAX_CURVE_RINGS][MAX_CURVE_SIDES];
   private final Vector3f[] curvePts = new Vector3f[MAX_CURVE_RINGS];
   private final Vector3f[] spkR0 = new Vector3f[4];
   private final Matrix4f partMat = new Matrix4f();
   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();
   private final Vector3f tmpC = new Vector3f();
   private final Vector3f tmpD = new Vector3f();
   private final Vector3f tmpE = new Vector3f();
   private final Vector3f tmpF = new Vector3f();
   private final Vector3f tmpG = new Vector3f();
   private final Vector3f tmpN = new Vector3f();
   private final Vector3f tmpFwd = new Vector3f();
   private final Vector3f tmpTan = new Vector3f();
   private final Vector3f tmpUp = new Vector3f();
   private final Vector3f tmpRight = new Vector3f();

   DraconicSpineHeadAndTail() {
      for (int r = 0; r < CRANIUM_RINGS; r++) {
         for (int k = 0; k < CRANIUM_SIDES; k++) {
            this.craniumPos[r][k] = new Vector3f();
         }
      }
      for (int r = 0; r < JAW_RINGS; r++) {
         for (int k = 0; k < JAW_SIDES; k++) {
            this.jawPos[r][k] = new Vector3f();
         }
      }
      for (int r = 0; r < MAX_CURVE_RINGS; r++) {
         this.curvePts[r] = new Vector3f();
         for (int k = 0; k < MAX_CURVE_SIDES; k++) {
            this.curveRings[r][k] = new Vector3f();
         }
      }
      for (int i = 0; i < 4; i++) {
         this.spkR0[i] = new Vector3f();
      }
   }

   /** 输出单节立体倒掠黑曜龙脊棘（四棱弯曲双段厚刃，颈后拉高形成龙鬃脊冠）。 */
   int emitSegmentDorsalSpine(
      BufferBuilder builder,
      Vector3f p0, Vector3f p1,
      Vector3f right, Vector3f up, Vector3f tangent,
      int idx, float uMid, float rad0, float rad1, float segLen,
      DraconicSpineBuilder.SpineStyle style
   ) {
      float rad = 0.5F * (rad0 + rad1);
      float maneBoost = 1.0F + 0.56F * Mth.clamp(1.0F - uMid / 0.26F, 0.0F, 1.0F);
      float tier = (idx % 2 == 0) ? 1.08F : 0.68F;
      float spineH = rad * 1.62F * tier * maneBoost * style.dorsalSpineScale();
      float rootLift = rad * style.dorsalRidgeScale() * 0.96F;
      float halfW = Math.max(0.011F, rad * 0.17F);

      this.tmpA.set(p0).fma(rootLift, up).fma(-segLen * 0.06F, tangent);
      this.tmpB.set(p1).fma(rootLift * 0.94F, up).fma(halfW, right).fma(segLen * 0.08F, tangent);
      this.tmpC.set(p1).fma(rootLift * 0.94F, up).fma(-halfW, right).fma(segLen * 0.08F, tangent);
      this.tmpE.set(p0).lerp(p1, 0.65F)
         .fma(rootLift + spineH * 0.56F, up)
         .fma(segLen * 0.34F + spineH * 0.26F, tangent);
      this.tmpD.set(p1)
         .fma(rootLift + spineH, up)
         .fma(segLen * 0.72F + spineH * 0.64F, tangent);

      int verts = 0;
      verts += emitFlatTri(builder, this.tmpA, this.tmpB, this.tmpE, uMid, 0.04F, uMid, 0.14F, uMid, 0.58F, style, DraconicSpineBuilder.PART_DORSAL_SPINE, 165);
      verts += emitFlatTri(builder, this.tmpA, this.tmpE, this.tmpC, uMid, 0.04F, uMid, 0.58F, uMid, 0.14F, style, DraconicSpineBuilder.PART_DORSAL_SPINE, 165);
      verts += emitFlatTri(builder, this.tmpE, this.tmpB, this.tmpD, uMid, 0.58F, uMid, 0.24F, uMid, 1.0F, style, DraconicSpineBuilder.PART_DORSAL_SPINE, 232);
      verts += emitFlatTri(builder, this.tmpE, this.tmpD, this.tmpC, uMid, 0.58F, uMid, 1.0F, uMid, 0.24F, style, DraconicSpineBuilder.PART_DORSAL_SPINE, 232);
      verts += emitFlatTri(builder, this.tmpB, this.tmpC, this.tmpD, uMid, 0.18F, uMid, 0.18F, uMid, 1.0F, style, DraconicSpineBuilder.PART_DORSAL_SPINE, 110);
      return verts;
   }

   /** 输出单节背部立体黑曜覆瓦背盾与两侧斜掠肋鳍刺。 */
   int emitDorsalArmorShieldAndRibs(
      BufferBuilder builder,
      Vector3f p0, Vector3f p1,
      Vector3f b0, Vector3f n0, Vector3f t0,
      Vector3f b1, Vector3f n1, Vector3f t1,
      float uMid, float rad0, float rad1, float segLen,
      DraconicSpineBuilder.SpineStyle style, boolean emitRibs
   ) {
      int verts = 0;
      float rad = 0.5F * (rad0 + rad1);
      float ridgeH0 = rad0 * style.dorsalRidgeScale() * 1.12F;
      float ridgeH1 = rad1 * style.dorsalRidgeScale() * 1.18F;

      this.tmpA.set(p0).fma(ridgeH0 * 0.94F, n0).fma(-segLen * 0.04F, t0);
      this.tmpB.set(p1).fma(ridgeH1 * 1.04F, n1).fma(segLen * 0.24F, t1);
      for (int side = -1; side <= 1; side += 2) {
         float s = (float)side;
         this.tmpC.set(p0).fma(s * rad0 * 0.68F, b0).fma(rad0 * 0.56F, n0).fma(segLen * 0.02F, t0);
         this.tmpD.set(p1).fma(s * rad1 * 0.78F, b1).fma(rad1 * 0.60F, n1).fma(segLen * 0.22F, t1);
         if (side > 0) {
            verts += emitFlatQuad(builder, this.tmpA, this.tmpB, this.tmpD, this.tmpC,
               uMid, 0.02F, uMid, 0.06F, uMid, 0.24F, uMid, 0.20F,
               style, DraconicSpineBuilder.PART_SCALE_BODY, 175);
         } else {
            verts += emitFlatQuad(builder, this.tmpA, this.tmpC, this.tmpD, this.tmpB,
               uMid, 0.98F, uMid, 0.80F, uMid, 0.76F, uMid, 0.94F,
               style, DraconicSpineBuilder.PART_SCALE_BODY, 175);
         }
      }

      if (emitRibs && uMid > 0.05F && uMid < 0.85F && rad > 0.048F) {
         for (int side = -1; side <= 1; side += 2) {
            float s = (float)side;
            this.tmpA.set(p0).fma(s * rad0 * 0.88F, b0).fma(rad0 * 0.30F, n0).fma(segLen * 0.06F, t0);
            this.tmpB.set(p1).fma(s * rad1 * 0.86F, b1).fma(-rad1 * 0.26F, n1).fma(segLen * 0.06F, t1);
            this.tmpC.set(p1).fma(s * rad1 * 1.72F, b1).fma(rad1 * 0.12F, n1).fma(segLen * 0.56F, t1);
            this.tmpD.set(p0).fma(s * rad0 * 0.84F, b0).fma(rad0 * 0.05F, n0).fma(segLen * 0.44F, t0);
            if (side > 0) {
               verts += emitFlatTri(builder, this.tmpA, this.tmpB, this.tmpC, uMid, 0.24F, uMid, 0.34F, uMid, 0.98F, style, DraconicSpineBuilder.PART_HORN_SPIKE, 198);
               verts += emitFlatTri(builder, this.tmpA, this.tmpC, this.tmpD, uMid, 0.24F, uMid, 0.98F, uMid, 0.40F, style, DraconicSpineBuilder.PART_HORN_SPIKE, 178);
            } else {
               verts += emitFlatTri(builder, this.tmpA, this.tmpC, this.tmpB, uMid, 0.24F, uMid, 0.98F, uMid, 0.34F, style, DraconicSpineBuilder.PART_HORN_SPIKE, 198);
               verts += emitFlatTri(builder, this.tmpA, this.tmpD, this.tmpC, uMid, 0.24F, uMid, 0.40F, uMid, 0.98F, style, DraconicSpineBuilder.PART_HORN_SPIKE, 178);
            }
         }
      }
      return verts;
   }

   /** 远距沿用颅骨和下颌截面，仅保留冠角与眼裂。 */
   int emitCompactHead(BufferBuilder builder, Vector3f origin, Vector3f right, Vector3f up, Vector3f tangent,
      float radius, DraconicSpineBuilder.SpineStyle style, DraconicSpineBuilder.HeadAnchors anchors) {
      float scale = radius * 1.84F;
      this.partMat.set(
         right.x * scale, right.y * scale, right.z * scale, 0.0F,
         up.x * scale, up.y * scale, up.z * scale, 0.0F,
         -tangent.x * scale * 1.24F, -tangent.y * scale * 1.24F, -tangent.z * scale * 1.24F, 0.0F,
         origin.x, origin.y, origin.z, 1.0F
      );
      int verts = emitLoftedCranium(builder, this.partMat, style) + emitLoftedLowerJaw(builder, this.partMat, style);
      for (int side = -1; side <= 1; side += 2) {
         verts += emitSlitDragonEye(builder, this.partMat, side, style);
         verts += emitLocalSpk(builder, this.partMat, side * 0.29F, 0.31F, -0.18F,
            side * 0.78F, 1.22F, -1.48F, 0.17F, 0.19F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_HORN_SPIKE, 218);
         this.partMat.transformPosition(side * 0.39F, 0.24F, 0.27F, side < 0 ? anchors.leftEyeRel : anchors.rightEyeRel);
         this.partMat.transformPosition(side * 0.78F, 1.22F, -1.48F, side < 0 ? anchors.leftHornTipRel : anchors.rightHornTipRel);
         this.partMat.transformPosition(side * 0.24F, 0.08F, 0.74F, side < 0 ? anchors.leftWhiskerTipRel : anchors.rightWhiskerTipRel);
      }
      this.partMat.transformPosition(0.0F, 0.08F, 0.24F, anchors.headCenterRel);
      this.partMat.transformPosition(0.0F, -0.14F, 0.52F, anchors.mouthCoreRel);
      anchors.valid = true;
      return verts;
   }

   /** 输出修长倒三角黑曜魔龙首（一体切面锐楔窄吻 + 贴面护眉翼 + 深嵌狭长裂瞳 + 尖 V 收紧咬合下颌 + S 形巨角 + 四簇弯刃腮冠 + 长须）。 */
   int emitSculptedDragonHead(
      BufferBuilder builder,
      Vector3f p0, Vector3f right, Vector3f up, Vector3f tangent,
      float refRad,
      DraconicSpineBuilder.SpineStyle style,
      DraconicSpineBuilder.HeadAnchors anchorsOut
   ) {
      float hs = Math.max(0.20F, refRad * 1.84F);

      this.tmpFwd.set(tangent).negate();
      this.partMat.set(
         right.x * hs, right.y * hs, right.z * hs, 0.0F,
         up.x * hs, up.y * hs, up.z * hs, 0.0F,
         this.tmpFwd.x * hs * 1.24F, this.tmpFwd.y * hs * 1.24F, this.tmpFwd.z * hs * 1.24F, 0.0F,
         p0.x, p0.y, p0.z, 1.0F
      );

      int verts = 0;

      // 1. 一体 10 断面 12 边形倒三角黑曜颅吻（前端下勾收成鹰喙尖吻）
      verts += emitLoftedCranium(builder, this.partMat, style);

      // 2. 额顶高耸中央皇冠尖刃与顺吻势阶梯贴合额脊鳞（无突兀鼻尖方锥）
      verts += emitArmorPlate(builder, this.partMat, 0.0F, 0.46F, -1.16F, 0.0F, 0.56F, -0.58F, 0.28F, 0.14F, 0.20F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 114);
      verts += emitArmorPlate(builder, this.partMat, 0.0F, 0.58F, -0.62F, 0.0F, 0.64F, -0.08F, 0.26F, 0.15F, 0.18F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 122);
      verts += emitArmorPlate(builder, this.partMat, 0.0F, 0.54F, -0.14F, 0.0F, 0.36F, 0.44F, 0.17F, 0.10F, 0.12F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 126);
      verts += emitArmorPlate(builder, this.partMat, 0.0F, 0.28F, 0.40F, 0.0F, 0.17F, 0.94F, 0.105F, 0.065F, 0.08F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 128);
      // 额顶中央高耸剑状冠棘与后颈过渡棘（根部埋入颅顶）
      verts += emitLocalSpk(builder, this.partMat, 0.0F, 0.54F, -0.26F, 0.0F, 1.18F, -0.88F, 0.11F, 0.13F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_HORN_SPIKE, 205);
      verts += emitLocalSpk(builder, this.partMat, 0.0F, 0.46F, -0.68F, 0.0F, 0.94F, -1.28F, 0.10F, 0.11F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_HORN_SPIKE, 190);

      // 3. 收紧尖 V 龙骨下颌 + 下巴黑曜尖刃（下颌前端收成锋利 V 尖，后缘贴合不外凸）
      verts += emitLoftedLowerJaw(builder, this.partMat, style);
      verts += emitArmorPlate(builder, this.partMat, 0.0F, -0.34F, 0.34F, 0.0F, -0.31F, 1.08F, 0.13F, 0.04F, 0.11F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 118);
      verts += emitLocalSpk(builder, this.partMat, 0.0F, -0.32F, 0.92F, 0.0F, -0.43F, 1.18F, 0.052F, 0.055F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 134);
      verts += emitLocalSpk(builder, this.partMat, 0.0F, -0.31F, 0.54F, 0.0F, -0.39F, -0.04F, 0.070F, 0.050F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 120);

      // 4. 闭合口腔深暗颊壁、后咽背板与深藏牙缝后的克制暗焰喉底
      verts += emitMouthInteriorAndThroat(builder, this.partMat, style);

      // 5. 左右对称细节：纤细斜鼻孔、贴面锐棱眉翼、深凹眼窝与狭长裂瞳 + 眼尾流焰、S 形巨角、四簇弯刃腮冠、交错冷钢尖牙、长须
      for (int side = -1; side <= 1; side += 2) {
         float s = (float)side;

         // 5a. 贴面纤细深黑斜鼻孔缝（略外偏于窄吻侧斜面上，无穿插）
         verts += emitNostrilSlit(builder, this.partMat, s, style);

         // 5b. 额侧对称叠甲鳞 + 细窄贴面护眉翼棱 + 深凹眼眶背槽 + 冷峻狭长裂瞳 + 眼尾流焰细丝
         verts += emitArmorPlate(builder, this.partMat, s * 0.24F, 0.44F, -0.02F, s * 0.15F, 0.31F, 0.50F, 0.105F, 0.060F, 0.065F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 134);
         verts += emitLoftedCurve(builder, this.partMat, s, BROW_X, BROW_Y, BROW_Z, BROW_RX, BROW_RY, BROW_X.length, 4, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 118, 152);
         verts += emitEyeSocketRecess(builder, this.partMat, s, style);
         verts += emitSlitDragonEye(builder, this.partMat, s, style);
         verts += emitEyeTailWisp(builder, this.partMat, s, style);

         // 5c. S 形竖琴弯弧主巨角（8 环）+ 内侧上扬副枝 + 额侧角座护鳞
         verts += emitArmorPlate(builder, this.partMat, s * 0.22F, 0.44F, -0.04F, s * 0.34F, 0.56F, -0.44F, 0.14F, 0.095F, 0.10F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 128);
         verts += emitLoftedCurve(builder, this.partMat, s, HORN_X, HORN_Y, HORN_Z, HORN_R, HORN_R, HORN_X.length, 6, style, DraconicSpineBuilder.PART_HORN_SPIKE, 118, 240);
         verts += emitLoftedCurve(builder, this.partMat, s, TINE_X, TINE_Y, TINE_Z, TINE_R, TINE_R, TINE_X.length, 4, style, DraconicSpineBuilder.PART_HORN_SPIKE, 150, 232);

         // 5d. 四簇连续弯弧羽刃腮冠（呈冠羽状向外上方展开，构成皇冠轮廓）
         verts += emitLoftedCurve(builder, this.partMat, s, PLUME1_X, PLUME1_Y, PLUME1_Z, PLUME1_RX, PLUME1_RY, PLUME1_X.length, 4, style, DraconicSpineBuilder.PART_HORN_SPIKE, 130, 224);
         verts += emitLoftedCurve(builder, this.partMat, s, PLUME2_X, PLUME2_Y, PLUME2_Z, PLUME2_RX, PLUME2_RY, PLUME2_X.length, 4, style, DraconicSpineBuilder.PART_HORN_SPIKE, 132, 226);
         verts += emitLoftedCurve(builder, this.partMat, s, PLUME3_X, PLUME3_Y, PLUME3_Z, PLUME3_RX, PLUME3_RY, PLUME3_X.length, 4, style, DraconicSpineBuilder.PART_HORN_SPIKE, 126, 210);
         verts += emitLoftedCurve(builder, this.partMat, s, PLUME4_X, PLUME4_Y, PLUME4_Z, PLUME4_RX, PLUME4_RY, PLUME4_X.length, 4, style, DraconicSpineBuilder.PART_HORN_SPIKE, 120, 195);

         // 5e. 头颈后枕侧向与腹侧过渡覆甲（衔接前两节颈躯）
         verts += emitArmorPlate(builder, this.partMat, s * 0.42F, 0.22F, -0.52F, s * 0.48F, 0.10F, -1.20F, 0.17F, 0.10F, 0.13F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 112);
         verts += emitArmorPlate(builder, this.partMat, s * 0.30F, -0.22F, -0.36F, s * 0.36F, -0.24F, -1.08F, 0.16F, 0.08F, 0.11F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 106);

         // 5f. 沿窄 V 唇缘紧密交错的 11 颗冷钢锋利獠牙（上 6 下 5，紧锁约 12° 咆哮咬合缝）
         verts += emitSleekFang(builder, this.partMat, s * 0.06F, -0.10F, 1.20F, s * 0.055F, -0.18F, 1.19F, 0.014F, style);
         verts += emitSleekFang(builder, this.partMat, s * 0.12F, -0.09F, 1.06F, s * 0.110F, -0.22F, 1.04F, 0.025F, style);
         verts += emitSleekFang(builder, this.partMat, s * 0.17F, -0.08F, 0.88F, s * 0.160F, -0.19F, 0.86F, 0.021F, style);
         verts += emitSleekFang(builder, this.partMat, s * 0.21F, -0.07F, 0.68F, s * 0.200F, -0.17F, 0.66F, 0.019F, style);
         verts += emitSleekFang(builder, this.partMat, s * 0.25F, -0.05F, 0.48F, s * 0.240F, -0.14F, 0.46F, 0.017F, style);
         verts += emitSleekFang(builder, this.partMat, s * 0.30F, -0.04F, 0.28F, s * 0.290F, -0.12F, 0.26F, 0.016F, style);

         verts += emitSleekFang(builder, this.partMat, s * 0.055F, -0.22F, 1.10F, s * 0.052F, -0.14F, 1.11F, 0.013F, style);
         verts += emitSleekFang(builder, this.partMat, s * 0.105F, -0.23F, 0.96F, s * 0.100F, -0.12F, 0.97F, 0.021F, style);
         verts += emitSleekFang(builder, this.partMat, s * 0.155F, -0.23F, 0.78F, s * 0.150F, -0.13F, 0.79F, 0.018F, style);
         verts += emitSleekFang(builder, this.partMat, s * 0.205F, -0.20F, 0.58F, s * 0.200F, -0.11F, 0.59F, 0.016F, style);
         verts += emitSleekFang(builder, this.partMat, s * 0.255F, -0.16F, 0.38F, s * 0.250F, -0.09F, 0.39F, 0.015F, style);

         // 5g. 连续 10 环 S 形东方长龙须
         verts += emitLoftedCurve(builder, this.partMat, s, WHISK_X, WHISK_Y, WHISK_Z, WHISK_R, WHISK_R, WHISK_RINGS, 4, style, DraconicSpineBuilder.PART_EYE_WHISKER, 108, 172);

         if (anchorsOut != null) {
            int lastW = WHISK_RINGS - 1;
            int lastH = HORN_X.length - 1;
            if (side < 0) {
               this.partMat.transformPosition(-0.39F, 0.24F, 0.27F, anchorsOut.leftEyeRel);
               this.partMat.transformPosition(-HORN_X[lastH], HORN_Y[lastH], HORN_Z[lastH], anchorsOut.leftHornTipRel);
               this.partMat.transformPosition(-WHISK_X[lastW], WHISK_Y[lastW], WHISK_Z[lastW], anchorsOut.leftWhiskerTipRel);
            } else {
               this.partMat.transformPosition(0.39F, 0.24F, 0.27F, anchorsOut.rightEyeRel);
               this.partMat.transformPosition(HORN_X[lastH], HORN_Y[lastH], HORN_Z[lastH], anchorsOut.rightHornTipRel);
               this.partMat.transformPosition(WHISK_X[lastW], WHISK_Y[lastW], WHISK_Z[lastW], anchorsOut.rightWhiskerTipRel);
            }
         }
      }

      if (anchorsOut != null) {
         this.partMat.transformPosition(0.0F, 0.08F, 0.24F, anchorsOut.headCenterRel);
         this.partMat.transformPosition(0.0F, -0.14F, 0.52F, anchorsOut.mouthCoreRel);
         anchorsOut.valid = true;
      }
      return verts;
   }

   /** 输出一体 10 断面 12 边形倒三角黑曜颅吻（内嵌眉檐、眼眶凹槽、颧骨棱与鹰喙尖吻）。 */
   private int emitLoftedCranium(BufferBuilder builder, Matrix4f m, DraconicSpineBuilder.SpineStyle style) {
      for (int r = 0; r < CRANIUM_RINGS; r++) {
         float z = CR_Z[r];
         float yc = CR_Y_CEN[r];
         float w = CR_W[r];
         float ht = CR_H_TOP[r];
         float hb = CR_H_BOT[r];
         for (int k = 0; k < CRANIUM_SIDES; k++) {
            float px = PROF_X[k];
            float py = PROF_Y[k];
            float wMul = 1.0F;
            if (k == 2 || k == 10) {
               wMul = CR_BROW[r];
            } else if (k == 3 || k == 9) {
               wMul = CR_SOCK[r];
            } else if (k == 4 || k == 8) {
               wMul = CR_CHEEK[r];
            }
            float lx = px * w * wMul;
            float ly = yc + (py >= 0.0F ? py * ht : py * hb);
            m.transformPosition(lx, ly, z, this.craniumPos[r][k]);
         }
      }

      int verts = 0;
      for (int r = 0; r < CRANIUM_RINGS - 1; r++) {
         float v0 = (float)r / (float)(CRANIUM_RINGS - 1);
         float v1 = (float)(r + 1) / (float)(CRANIUM_RINGS - 1);
         for (int k = 0; k < CRANIUM_SIDES; k++) {
            int kn = (k + 1) % CRANIUM_SIDES;
            float u0 = (float)k / (float)CRANIUM_SIDES;
            float u1 = (float)(k + 1) / (float)CRANIUM_SIDES;
            // 仅压暗上颚口腔内穹顶(k=5, 6)，眼眶与面颊保留黑曜锻甲自然光影（避免面颊出现黑块）
            int rim = (r >= 1 && (k == 5 || k == 6)) ? 26 : 112;
            verts += emitFlatQuad(
               builder,
               this.craniumPos[r][k], this.craniumPos[r + 1][k],
               this.craniumPos[r + 1][kn], this.craniumPos[r][kn],
               u0, v0, u0, v1, u1, v1, u1, v0,
               style, DraconicSpineBuilder.PART_HEAD_ARMOR, rim
            );
         }
      }

      // 后枕封口
      m.transformPosition(0.0F, CR_Y_CEN[0], CR_Z[0] - 0.08F, this.tmpA);
      for (int k = 0; k < CRANIUM_SIDES; k++) {
         int kn = (k + 1) % CRANIUM_SIDES;
         verts += emitFlatTri(builder, this.tmpA, this.craniumPos[0][kn], this.craniumPos[0][k],
            0.5F, 0.0F, 1.0F, 0.0F, 0.0F, 0.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 90);
      }

      // 前端锐喙收尖封口（z=+1.36 下勾鹰喙尖）
      int last = CRANIUM_RINGS - 1;
      m.transformPosition(0.0F, -0.105F, 1.365F, this.tmpB);
      for (int k = 0; k < CRANIUM_SIDES; k++) {
         int kn = (k + 1) % CRANIUM_SIDES;
         verts += emitFlatTri(builder, this.craniumPos[last][k], this.tmpB, this.craniumPos[last][kn],
            0.0F, 1.0F, 0.5F, 1.0F, 1.0F, 1.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 124);
      }
      return verts;
   }

   /** 输出尖 V 龙骨下颌（底棱尖削收束，消除宽底方槽感）。 */
   private int emitLoftedLowerJaw(BufferBuilder builder, Matrix4f m, DraconicSpineBuilder.SpineStyle style) {
      final float[] jx = {0.0F, 0.86F, 0.56F, 0.0F, -0.56F, -0.86F};
      final float[] jy = {0.08F, 0.42F, -0.62F, -1.25F, -0.62F, 0.42F};
      for (int r = 0; r < JAW_RINGS; r++) {
         float z = JW_Z[r];
         float yc = JW_Y[r];
         float w = JW_W[r];
         float h = JW_H[r];
         for (int k = 0; k < JAW_SIDES; k++) {
            m.transformPosition(jx[k] * w, yc + jy[k] * h, z, this.jawPos[r][k]);
         }
      }

      int verts = 0;
      for (int r = 0; r < JAW_RINGS - 1; r++) {
         float v0 = (float)r / (float)(JAW_RINGS - 1);
         float v1 = (float)(r + 1) / (float)(JAW_RINGS - 1);
         for (int k = 0; k < JAW_SIDES; k++) {
            int kn = (k + 1) % JAW_SIDES;
            float u0 = (float)k / (float)JAW_SIDES;
            float u1 = (float)(k + 1) / (float)JAW_SIDES;
            int rim = (k == 0 || k == 5) ? 24 : 112;
            verts += emitFlatQuad(
               builder,
               this.jawPos[r][k], this.jawPos[r + 1][k],
               this.jawPos[r + 1][kn], this.jawPos[r][kn],
               u0, v0, u0, v1, u1, v1, u1, v0,
               style, DraconicSpineBuilder.PART_HEAD_ARMOR, rim
            );
         }
      }

      // 下颌尖 V 刃端封口
      int last = JAW_RINGS - 1;
      m.transformPosition(0.0F, -0.20F, 1.245F, this.tmpA);
      for (int k = 0; k < JAW_SIDES; k++) {
         int kn = (k + 1) % JAW_SIDES;
         verts += emitFlatTri(builder, this.jawPos[last][k], this.tmpA, this.jawPos[last][kn],
            0.0F, 1.0F, 0.5F, 1.0F, 1.0F, 1.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 122);
      }
      return verts;
   }

   /** 输出口腔封闭内颊壁、后咽暗背板与深退于牙列后方的克制暗焰喉底。 */
   private int emitMouthInteriorAndThroat(BufferBuilder builder, Matrix4f m, DraconicSpineBuilder.SpineStyle style) {
      int verts = 0;

      // 1. 左右暗黑内颊咬肌壁（连接窄上颌缘与窄下颌缘，消除侧视透空）
      final float[] cz = {-0.40F, -0.10F, 0.20F, 0.44F};
      final float[] cTopX = {0.38F, 0.36F, 0.30F, 0.23F};
      final float[] cTopY = {-0.02F, -0.02F, -0.02F, -0.03F};
      final float[] cBotX = {0.36F, 0.32F, 0.26F, 0.21F};
      final float[] cBotY = {-0.10F, -0.14F, -0.18F, -0.21F};

      for (int side = -1; side <= 1; side += 2) {
         float s = (float)side;
         for (int i = 0; i < cz.length - 1; i++) {
            m.transformPosition(s * cTopX[i], cTopY[i], cz[i], this.tmpA);
            m.transformPosition(s * cTopX[i + 1], cTopY[i + 1], cz[i + 1], this.tmpB);
            m.transformPosition(s * cBotX[i + 1], cBotY[i + 1], cz[i + 1], this.tmpC);
            m.transformPosition(s * cBotX[i], cBotY[i], cz[i], this.tmpD);
            if (side > 0) {
               verts += emitFlatQuad(builder, this.tmpA, this.tmpB, this.tmpC, this.tmpD,
                  0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 20);
            } else {
               verts += emitFlatQuad(builder, this.tmpA, this.tmpD, this.tmpC, this.tmpB,
                  0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 20);
            }
         }
      }

      // 2. 后咽漆黑封板（z = -0.32）
      m.transformPosition(-0.34F, 0.00F, -0.32F, this.tmpA);
      m.transformPosition(0.34F, 0.00F, -0.32F, this.tmpB);
      m.transformPosition(0.30F, -0.18F, -0.32F, this.tmpC);
      m.transformPosition(-0.30F, -0.18F, -0.32F, this.tmpD);
      verts += emitFlatQuad(builder, this.tmpA, this.tmpB, this.tmpC, this.tmpD,
         0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 18);

      // 3. 深嵌于牙缝后方的隐约暗焰喉底（退至 z = -0.22..+0.34，不突出如舌头）
      final float[] tz = {-0.22F, 0.06F, 0.34F};
      final float[] tw = {0.20F, 0.17F, 0.11F};
      final float[] tyMid = {-0.06F, -0.11F, -0.18F};
      final float[] tySide = {-0.14F, -0.17F, -0.21F};
      final float[] tv = {0.95F, 0.56F, 0.00F};
      for (int i = 0; i < tz.length - 1; i++) {
         m.transformPosition(0.0F, tyMid[i], tz[i], this.tmpA);
         m.transformPosition(0.0F, tyMid[i + 1], tz[i + 1], this.tmpB);
         for (int side = -1; side <= 1; side += 2) {
            float s = (float)side;
            m.transformPosition(s * tw[i], tySide[i], tz[i], this.tmpC);
            m.transformPosition(s * tw[i + 1], tySide[i + 1], tz[i + 1], this.tmpD);
            if (side > 0) {
               verts += emitFlatQuad(builder, this.tmpA, this.tmpB, this.tmpD, this.tmpC,
                  0.5F, tv[i], 0.5F, tv[i + 1], 1.0F, tv[i + 1], 1.0F, tv[i],
                  style, DraconicSpineBuilder.PART_EYE_WHISKER, 200);
            } else {
               verts += emitFlatQuad(builder, this.tmpA, this.tmpC, this.tmpD, this.tmpB,
                  0.5F, tv[i], 0.0F, tv[i], 0.0F, tv[i + 1], 0.5F, tv[i + 1],
                  style, DraconicSpineBuilder.PART_EYE_WHISKER, 200);
            }
         }
      }
      m.transformPosition(-0.19F, -0.04F, -0.20F, this.tmpA);
      m.transformPosition(0.19F, -0.04F, -0.20F, this.tmpB);
      m.transformPosition(0.17F, -0.15F, -0.20F, this.tmpC);
      m.transformPosition(-0.17F, -0.15F, -0.20F, this.tmpD);
      verts += emitFlatQuad(builder, this.tmpA, this.tmpB, this.tmpC, this.tmpD,
         0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.78F, 0.0F, 0.78F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 200);
      return verts;
   }

   /** 输出紧贴窄吻侧斜面的纤细深黑鼻孔纵裂缝（细窄贴面，兼顾正视与侧视）。 */
   private int emitNostrilSlit(BufferBuilder builder, Matrix4f m, float s, DraconicSpineBuilder.SpineStyle style) {
      m.transformPosition(s * 0.145F, 0.032F, 1.12F, this.tmpA);
      m.transformPosition(s * 0.205F, 0.076F, 1.00F, this.tmpB);
      m.transformPosition(s * 0.214F, 0.060F, 0.96F, this.tmpC);
      m.transformPosition(s * 0.158F, 0.022F, 1.09F, this.tmpD);
      if (s > 0.0F) {
         return emitFlatQuad(builder, this.tmpA, this.tmpB, this.tmpC, this.tmpD,
            0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 18);
      }
      return emitFlatQuad(builder, this.tmpA, this.tmpD, this.tmpC, this.tmpB,
         0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 18);
   }

   /** 输出紧贴龙瞳外缘的窄黑眼眶阴影框（仅框住眼裂，不向下蔓延至颧颊）。 */
   private int emitEyeSocketRecess(BufferBuilder builder, Matrix4f m, float s, DraconicSpineBuilder.SpineStyle style) {
      m.transformPosition(s * 0.225F, 0.190F, 0.44F, this.tmpA);
      m.transformPosition(s * 0.375F, 0.318F, 0.26F, this.tmpB);
      m.transformPosition(s * 0.500F, 0.318F, 0.05F, this.tmpC);
      m.transformPosition(s * 0.365F, 0.175F, 0.21F, this.tmpD);
      if (s > 0.0F) {
         return emitFlatQuad(builder, this.tmpA, this.tmpB, this.tmpC, this.tmpD,
            0.0F, 0.0F, 0.5F, 1.0F, 1.0F, 0.5F, 0.5F, 0.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 16);
      }
      return emitFlatQuad(builder, this.tmpA, this.tmpD, this.tmpC, this.tmpB,
         0.0F, 0.0F, 0.5F, 0.0F, 1.0F, 0.5F, 0.5F, 1.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 16);
   }

   /** 输出冷峻狭长斜前龙瞳（高宽比约 3.6:1，正视与侧视均清晰露瞳）。 */
   private int emitSlitDragonEye(BufferBuilder builder, Matrix4f m, float s, DraconicSpineBuilder.SpineStyle style) {
      m.transformPosition(s * 0.240F, 0.198F, 0.43F, this.tmpA); // 前内眼角
      m.transformPosition(s * 0.490F, 0.304F, 0.07F, this.tmpB); // 后外眼尾
      m.transformPosition(s * 0.375F, 0.308F, 0.26F, this.tmpC); // 上眼睑棱
      m.transformPosition(s * 0.368F, 0.186F, 0.23F, this.tmpD); // 下眼睑棱
      m.transformPosition(s * 0.402F, 0.248F, 0.29F, this.tmpE); // 外凸瞳心
      m.transformPosition(s * 0.275F, 0.242F, 0.22F, this.tmpF); // 内嵌瞳根

      int verts = 0;
      if (s > 0.0F) {
         verts += emitFlatTri(builder, this.tmpA, this.tmpC, this.tmpE, 0.0F, 0.5F, 0.5F, 1.0F, 0.5F, 0.5F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 255);
         verts += emitFlatTri(builder, this.tmpC, this.tmpB, this.tmpE, 0.5F, 1.0F, 1.0F, 0.5F, 0.5F, 0.5F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 255);
         verts += emitFlatTri(builder, this.tmpB, this.tmpD, this.tmpE, 1.0F, 0.5F, 0.5F, 0.0F, 0.5F, 0.5F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 255);
         verts += emitFlatTri(builder, this.tmpD, this.tmpA, this.tmpE, 0.5F, 0.0F, 0.0F, 0.5F, 0.5F, 0.5F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 255);
      } else {
         verts += emitFlatTri(builder, this.tmpA, this.tmpE, this.tmpC, 0.0F, 0.5F, 0.5F, 0.5F, 0.5F, 1.0F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 255);
         verts += emitFlatTri(builder, this.tmpC, this.tmpE, this.tmpB, 0.5F, 1.0F, 0.5F, 0.5F, 1.0F, 0.5F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 255);
         verts += emitFlatTri(builder, this.tmpB, this.tmpE, this.tmpD, 1.0F, 0.5F, 0.5F, 0.5F, 0.5F, 0.0F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 255);
         verts += emitFlatTri(builder, this.tmpD, this.tmpE, this.tmpA, 0.5F, 0.0F, 0.5F, 0.5F, 0.0F, 0.5F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 255);
      }
      verts += emitFlatTri(builder, this.tmpA, this.tmpF, this.tmpC, 0.0F, 0.5F, 0.5F, 0.5F, 0.5F, 1.0F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 255);
      verts += emitFlatTri(builder, this.tmpC, this.tmpF, this.tmpB, 0.5F, 1.0F, 0.5F, 0.5F, 1.0F, 0.5F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 255);
      verts += emitFlatTri(builder, this.tmpB, this.tmpF, this.tmpD, 1.0F, 0.5F, 0.5F, 0.5F, 0.5F, 0.0F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 255);
      verts += emitFlatTri(builder, this.tmpD, this.tmpF, this.tmpA, 0.5F, 0.0F, 0.5F, 0.5F, 0.0F, 0.5F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 255);
      return verts;
   }

   /** 输出从眼尾顺颞沟向斜后上方拉出的纤细发光流焰丝（UV.y 反向：眼尾亮，后梢渐隐）。 */
   private int emitEyeTailWisp(BufferBuilder builder, Matrix4f m, float s, DraconicSpineBuilder.SpineStyle style) {
      m.transformPosition(s * 0.475F, 0.305F, 0.08F, this.tmpA);
      m.transformPosition(s * 0.475F, 0.278F, 0.07F, this.tmpB);
      m.transformPosition(s * 0.620F, 0.355F, -0.14F, this.tmpC);
      m.transformPosition(s * 0.618F, 0.335F, -0.14F, this.tmpD);
      m.transformPosition(s * 0.780F, 0.435F, -0.40F, this.tmpE);
      int verts = 0;
      if (s > 0.0F) {
         verts += emitFlatQuad(builder, this.tmpA, this.tmpC, this.tmpD, this.tmpB,
            0.0F, 0.88F, 0.5F, 0.52F, 0.5F, 0.52F, 0.0F, 0.88F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 150);
         verts += emitFlatTri(builder, this.tmpC, this.tmpE, this.tmpD,
            0.5F, 0.52F, 1.0F, 0.06F, 0.5F, 0.52F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 130);
      } else {
         verts += emitFlatQuad(builder, this.tmpA, this.tmpB, this.tmpD, this.tmpC,
            0.0F, 0.88F, 0.0F, 0.88F, 0.5F, 0.52F, 0.5F, 0.52F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 150);
         verts += emitFlatTri(builder, this.tmpC, this.tmpD, this.tmpE,
            0.5F, 0.52F, 0.5F, 0.52F, 1.0F, 0.06F, style, DraconicSpineBuilder.PART_EYE_WHISKER, 130);
      }
      return verts;
   }

   /** 输出单枚菱脊覆瓦头部重甲板（中央隆起折棱 + 前后收尖）。 */
   private int emitArmorPlate(
      BufferBuilder builder, Matrix4f m,
      float x0, float y0, float z0,
      float x1, float y1, float z1,
      float halfW, float ridgeH, float thickness,
      DraconicSpineBuilder.SpineStyle style, int partType, int rimByte
   ) {
      float mx = 0.5F * (x0 + x1);
      float my = 0.5F * (y0 + y1);
      float mz = 0.5F * (z0 + z1);
      m.transformPosition(x0, y0 + ridgeH * 0.45F, z0, this.tmpA);
      m.transformPosition(x1, y1 + ridgeH * 0.25F, z1, this.tmpB);
      m.transformPosition(mx, my + ridgeH, mz, this.tmpC);
      m.transformPosition(mx + halfW, my - thickness * 0.35F, mz, this.tmpD);
      m.transformPosition(mx - halfW, my - thickness * 0.35F, mz, this.tmpE);
      m.transformPosition(mx, my - thickness, mz, this.tmpF);

      int verts = 0;
      verts += emitFlatTri(builder, this.tmpA, this.tmpC, this.tmpD, 0.5F, 0.0F, 0.5F, 0.5F, 1.0F, 0.5F, style, partType, rimByte);
      verts += emitFlatTri(builder, this.tmpA, this.tmpE, this.tmpC, 0.5F, 0.0F, 0.0F, 0.5F, 0.5F, 0.5F, style, partType, rimByte);
      verts += emitFlatTri(builder, this.tmpC, this.tmpB, this.tmpD, 0.5F, 0.5F, 0.5F, 1.0F, 1.0F, 0.5F, style, partType, rimByte);
      verts += emitFlatTri(builder, this.tmpC, this.tmpE, this.tmpB, 0.5F, 0.5F, 0.0F, 0.5F, 0.5F, 1.0F, style, partType, rimByte);
      verts += emitFlatTri(builder, this.tmpA, this.tmpD, this.tmpF, 0.5F, 0.0F, 1.0F, 0.5F, 0.5F, 0.5F, style, partType, rimByte);
      verts += emitFlatTri(builder, this.tmpA, this.tmpF, this.tmpE, 0.5F, 0.0F, 0.5F, 0.5F, 0.0F, 0.5F, style, partType, rimByte);
      verts += emitFlatTri(builder, this.tmpB, this.tmpF, this.tmpD, 0.5F, 1.0F, 0.5F, 0.5F, 1.0F, 0.5F, style, partType, rimByte);
      verts += emitFlatTri(builder, this.tmpB, this.tmpE, this.tmpF, 0.5F, 1.0F, 0.0F, 0.5F, 0.5F, 0.5F, style, partType, rimByte);
      return verts;
   }

   /** 输出沿控制折线连续放样的曲面棱柱（共享环顶点，用于巨角、眉翼、羽刃腮冠与长须）。 */
   private int emitLoftedCurve(
      BufferBuilder builder, Matrix4f m, float sideSign,
      float[] cx, float[] cy, float[] cz,
      float[] rxArr, float[] ryArr,
      int rings, int sides,
      DraconicSpineBuilder.SpineStyle style, int partType, int rimStart, int rimEnd
   ) {
      if (rings < 2 || rings > MAX_CURVE_RINGS || sides < 3 || sides > MAX_CURVE_SIDES) {
         return 0;
      }
      for (int i = 0; i < rings; i++) {
         this.curvePts[i].set(sideSign * cx[i], cy[i], cz[i]);
      }

      boolean sharpTip = rxArr[rings - 1] <= 0.008F && ryArr[rings - 1] <= 0.008F;
      for (int i = 0; i < rings; i++) {
         if (i == 0) {
            this.tmpTan.set(this.curvePts[1]).sub(this.curvePts[0]);
         } else if (i == rings - 1) {
            this.tmpTan.set(this.curvePts[rings - 1]).sub(this.curvePts[rings - 2]);
         } else {
            this.tmpTan.set(this.curvePts[i + 1]).sub(this.curvePts[i - 1]);
         }
         DraconicSpineBuilder.safeNormalize(this.tmpTan, 0.0F, 0.0F, -1.0F);

         if (i == 0) {
            if (Math.abs(this.tmpTan.y) > 0.92F) {
               this.tmpUp.set(0.0F, 0.0F, 1.0F);
            } else {
               this.tmpUp.set(0.0F, 1.0F, 0.0F);
            }
         }
         float proj = this.tmpUp.dot(this.tmpTan);
         this.tmpUp.fma(-proj, this.tmpTan);
         DraconicSpineBuilder.safeNormalize(this.tmpUp, 0.0F, 1.0F, 0.0F);
         this.tmpRight.set(this.tmpUp).cross(this.tmpTan);
         DraconicSpineBuilder.safeNormalize(this.tmpRight, 1.0F, 0.0F, 0.0F);
         this.tmpUp.set(this.tmpTan).cross(this.tmpRight);
         DraconicSpineBuilder.safeNormalize(this.tmpUp, 0.0F, 1.0F, 0.0F);

         Vector3f c = this.curvePts[i];
         float rx = rxArr[i];
         float ry = ryArr[i];
         for (int k = 0; k < sides; k++) {
            float ang = (float)k * ((float)Math.PI * 2.0F / (float)sides);
            float sa = Mth.sin(ang);
            float ca = Mth.cos(ang);
            float px = c.x + this.tmpRight.x * (sa * rx) + this.tmpUp.x * (ca * ry);
            float py = c.y + this.tmpRight.y * (sa * rx) + this.tmpUp.y * (ca * ry);
            float pz = c.z + this.tmpRight.z * (sa * rx) + this.tmpUp.z * (ca * ry);
            m.transformPosition(px, py, pz, this.curveRings[i][k]);
         }
      }

      int verts = 0;
      int quadEnd = sharpTip ? (rings - 2) : (rings - 1);
      for (int i = 0; i < quadEnd; i++) {
         float v0 = (float)i / (float)(rings - 1);
         float v1 = (float)(i + 1) / (float)(rings - 1);
         int rim = Math.round(Mth.lerp(v1, (float)rimStart, (float)rimEnd));
         for (int k = 0; k < sides; k++) {
            int kn = (k + 1) % sides;
            float u0 = (float)k / (float)sides;
            float u1 = (float)(k + 1) / (float)sides;
            verts += emitFlatQuad(
               builder,
               this.curveRings[i][k], this.curveRings[i + 1][k],
               this.curveRings[i + 1][kn], this.curveRings[i][kn],
               u0, v0, u0, v1, u1, v1, u1, v0,
               style, partType, rim
            );
         }
      }

      if (sharpTip) {
         int prev = rings - 2;
         float v0 = (float)prev / (float)(rings - 1);
         m.transformPosition(this.curvePts[rings - 1].x, this.curvePts[rings - 1].y, this.curvePts[rings - 1].z, this.tmpG);
         for (int k = 0; k < sides; k++) {
            int kn = (k + 1) % sides;
            float u0 = (float)k / (float)sides;
            float u1 = (float)(k + 1) / (float)sides;
            verts += emitFlatTri(builder, this.curveRings[prev][k], this.tmpG, this.curveRings[prev][kn],
               u0, v0, 0.5F, 1.0F, u1, v0, style, partType, rimEnd);
         }
      } else {
         m.transformPosition(this.curvePts[rings - 1].x, this.curvePts[rings - 1].y, this.curvePts[rings - 1].z, this.tmpG);
         for (int k = 0; k < sides; k++) {
            int kn = (k + 1) % sides;
            verts += emitFlatTri(builder, this.tmpG, this.curveRings[rings - 1][k], this.curveRings[rings - 1][kn],
               0.5F, 1.0F, 0.0F, 1.0F, 1.0F, 1.0F, style, partType, rimEnd);
         }
      }

      m.transformPosition(this.curvePts[0].x, this.curvePts[0].y, this.curvePts[0].z, this.tmpG);
      for (int k = 0; k < sides; k++) {
         int kn = (k + 1) % sides;
         verts += emitFlatTri(builder, this.tmpG, this.curveRings[0][kn], this.curveRings[0][k],
            0.5F, 0.0F, 1.0F, 0.0F, 0.0F, 0.0F, style, partType, rimStart);
      }
      return verts;
   }

   /** 输出单颗微弯冷钢黑曜锋利獠牙（采用 PART_HEAD_ARMOR + rim=232 烟钢材质）。 */
   private int emitSleekFang(
      BufferBuilder builder, Matrix4f m,
      float x0, float y0, float z0,
      float x1, float y1, float z1,
      float baseR,
      DraconicSpineBuilder.SpineStyle style
   ) {
      float mx = Mth.lerp(0.48F, x0, x1);
      float my = Mth.lerp(0.48F, y0, y1);
      float mz = Mth.lerp(0.48F, z0, z1) + 0.012F;
      float midR = baseR * 0.52F;

      m.transformPosition(x0 + baseR, y0, z0, this.curveRings[0][0]);
      m.transformPosition(x0, y0, z0 + baseR * 1.15F, this.curveRings[0][1]);
      m.transformPosition(x0 - baseR, y0, z0, this.curveRings[0][2]);
      m.transformPosition(x0, y0, z0 - baseR * 1.15F, this.curveRings[0][3]);

      m.transformPosition(mx + midR, my, mz, this.curveRings[1][0]);
      m.transformPosition(mx, my, mz + midR * 1.10F, this.curveRings[1][1]);
      m.transformPosition(mx - midR, my, mz, this.curveRings[1][2]);
      m.transformPosition(mx, my, mz - midR * 1.10F, this.curveRings[1][3]);

      m.transformPosition(x1, y1, z1, this.tmpG);

      int verts = 0;
      for (int k = 0; k < 4; k++) {
         int kn = (k + 1) % 4;
         verts += emitFlatQuad(builder, this.curveRings[0][k], this.curveRings[1][k], this.curveRings[1][kn], this.curveRings[0][kn],
            0.0F, 0.0F, 0.0F, 0.5F, 1.0F, 0.5F, 1.0F, 0.0F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 232);
         verts += emitFlatTri(builder, this.curveRings[1][k], this.tmpG, this.curveRings[1][kn],
            0.0F, 0.5F, 0.5F, 1.0F, 1.0F, 0.5F, style, DraconicSpineBuilder.PART_HEAD_ARMOR, 236);
      }
      return verts;
   }

   /** 输出五刃流线黑曜尾鳍并记录尾尖锚点。 */
   int emitTailFin(
      BufferBuilder builder,
      Vector3f pLast, Vector3f right, Vector3f up, Vector3f tangent,
      float refRad, float tailFinLength,
      DraconicSpineBuilder.SpineStyle style,
      Vector3f tailTipOut
   ) {
      float scaleR = Math.max(0.11F, refRad * 1.55F);
      float scaleZ = Math.max(0.24F, tailFinLength * 0.68F);

      this.tmpFwd.set(tangent).negate();
      this.partMat.set(
         right.x * scaleR, right.y * scaleR, right.z * scaleR, 0.0F,
         up.x * scaleR, up.y * scaleR, up.z * scaleR, 0.0F,
         this.tmpFwd.x * scaleZ, this.tmpFwd.y * scaleZ, this.tmpFwd.z * scaleZ, 0.0F,
         pLast.x, pLast.y, pLast.z, 1.0F
      );

      int verts = 0;
      verts += emitLocalSpk(builder, this.partMat, 0.0F, 0.0F, 0.28F, 0.0F, 0.0F, -1.48F, 0.13F, 0.26F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_TAIL_FIN, 235);
      verts += emitLocalSpk(builder, this.partMat, 0.0F, 0.12F, 0.22F, 0.0F, 0.78F, -1.12F, 0.10F, 0.17F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_TAIL_FIN, 220);
      verts += emitLocalSpk(builder, this.partMat, 0.0F, -0.10F, 0.22F, 0.0F, -0.62F, -1.00F, 0.10F, 0.15F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_TAIL_FIN, 220);
      verts += emitLocalSpk(builder, this.partMat, 0.0F, 0.16F, 0.42F, 0.0F, 0.52F, -0.40F, 0.07F, 0.11F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_TAIL_FIN, 185);
      verts += emitLocalSpk(builder, this.partMat, 0.0F, -0.14F, 0.40F, 0.0F, -0.42F, -0.36F, 0.07F, 0.10F, 0.0F, 1.0F, style, DraconicSpineBuilder.PART_TAIL_FIN, 185);

      if (tailTipOut != null) {
         this.partMat.transformPosition(0.0F, 0.0F, -1.48F, tailTipOut);
      }
      return verts;
   }

   /** 输出沿龙脊、双肩与肋侧翻卷的 5 片水墨魔焰外廓薄裙（PART_AURA_FLAME = 5）。 */
   int emitAuraFlameVeil(
      BufferBuilder builder,
      Vector3f[] points, Vector3f[] normals, Vector3f[] binormals, Vector3f[] tangents,
      float[] uCoords, int count,
      DraconicSpineBuilder.RadiusProfile profile,
      DraconicSpineBuilder.SpineStyle style
   ) {
      if (count < 2) {
         return 0;
      }
      int verts = 0;
      int segCount = count - 1;
      // 5 片错落方位：正背脊主焰冠(0°)、双肩侧翼焰帘(±46°)、双肋下翻焰尾(±116°)
      final float[] cosTilt = new float[]{1.0F, 0.6947F, 0.6947F, -0.4384F, -0.4384F};
      final float[] sinTilt = new float[]{0.0F, 0.7193F, -0.7193F, 0.8988F, -0.8988F};
      final float[] heightScale = new float[]{1.65F, 1.28F, 1.28F, 0.96F, 0.96F};
      final float[] sweepLag = new float[]{0.44F, 0.38F, 0.38F, 0.32F, 0.32F};

      for (int p = 0; p < 5; p++) {
         float ct = cosTilt[p];
         float st = sinTilt[p];
         float hs = heightScale[p];
         float lag = sweepLag[p];
         float uShift = p * 0.23F;
         for (int i = 0; i < segCount; i++) {
            float u0 = uCoords[i];
            float u1 = uCoords[i + 1];
            float r0 = Math.max(0.025F, profile.radiusAt(u0));
            float r1 = Math.max(0.025F, profile.radiusAt(u1));
            float env0 = Mth.sin(Mth.clamp(u0, 0.02F, 0.98F) * (float)Math.PI);
            float env1 = Mth.sin(Mth.clamp(u1, 0.02F, 0.98F) * (float)Math.PI);
            float reach0 = r0 * (1.05F + hs * (0.40F + 0.60F * env0));
            float reach1 = r1 * (1.05F + hs * (0.40F + 0.60F * env1));
            // 沿脊微弱波浪侧摆，避免薄裙在侧视方向塌成直线
            float sway0 = Mth.sin(u0 * 14.0F + p * 1.9F) * r0 * 0.34F;
            float sway1 = Mth.sin(u1 * 14.0F + p * 1.9F) * r1 * 0.34F;

            this.tmpA.set(points[i]).fma(r0 * 0.74F * ct, normals[i]).fma(r0 * 0.74F * st, binormals[i]);
            this.tmpB.set(points[i + 1]).fma(r1 * 0.74F * ct, normals[i + 1]).fma(r1 * 0.74F * st, binormals[i + 1]);
            this.tmpC.set(points[i + 1])
               .fma(reach1 * ct - sway1 * st, normals[i + 1])
               .fma(reach1 * st + sway1 * ct, binormals[i + 1])
               .fma(reach1 * lag, tangents[i + 1]);
            this.tmpD.set(points[i])
               .fma(reach0 * ct - sway0 * st, normals[i])
               .fma(reach0 * st + sway0 * ct, binormals[i])
               .fma(reach0 * lag, tangents[i]);

            this.tmpF.set(binormals[i]).mul(ct).fma(-st, normals[i]);
            DraconicSpineBuilder.safeNormalize(this.tmpF, 1.0F, 0.0F, 0.0F);
            int rimAccent = (p == 0) ? 240 : (p <= 2 ? 205 : 175);
            DraconicSpineBuilder.emitTriStatic(
               builder,
               this.tmpA, this.tmpF, u0 + uShift, 0.0F,
               this.tmpB, this.tmpF, u1 + uShift, 0.0F,
               this.tmpC, this.tmpF, u1 + uShift, 1.0F,
               style, DraconicSpineBuilder.PART_AURA_FLAME, rimAccent
            );
            DraconicSpineBuilder.emitTriStatic(
               builder,
               this.tmpA, this.tmpF, u0 + uShift, 0.0F,
               this.tmpC, this.tmpF, u1 + uShift, 1.0F,
               this.tmpD, this.tmpF, u0 + uShift, 1.0F,
               style, DraconicSpineBuilder.PART_AURA_FLAME, rimAccent
            );
            verts += 6;
         }
      }
      return verts;
   }

   private int emitLocalSpk(
      BufferBuilder builder, Matrix4f m,
      float bx0, float by0, float bz0, float tx, float ty, float tz,
      float bw, float bh, float vBase, float vTip,
      DraconicSpineBuilder.SpineStyle style, int partType, int rimByte
   ) {
      float dx = tx - bx0, dy = ty - by0, dz = tz - bz0;
      float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
      if (len < 1.0E-5F) {
         return 0;
      }
      float fx = dx / len, fy = dy / len, fz = dz / len;
      float ux = 0.0F, uy = 1.0F, uz = 0.0F;
      if (Math.abs(fy) > 0.92F) {
         uy = 0.0F;
         uz = 1.0F;
      }
      float rx = fy * uz - fz * uy;
      float ry = fz * ux - fx * uz;
      float rz = fx * uy - fy * ux;
      float rl = Mth.sqrt(rx * rx + ry * ry + rz * rz);
      if (rl < 1.0E-5F) {
         rx = 1.0F;
         ry = 0.0F;
         rz = 0.0F;
      } else {
         rx /= rl;
         ry /= rl;
         rz /= rl;
      }
      float nx = ry * fz - rz * fy;
      float ny = rz * fx - rx * fz;
      float nz = rx * fy - ry * fx;

      m.transformPosition(bx0 + rx * bw + nx * bh, by0 + ry * bw + ny * bh, bz0 + rz * bw + nz * bh, this.spkR0[0]);
      m.transformPosition(bx0 - rx * bw + nx * bh, by0 - ry * bw + ny * bh, bz0 - rz * bw + nz * bh, this.spkR0[1]);
      m.transformPosition(bx0 - rx * bw - nx * bh, by0 - ry * bw - ny * bh, bz0 - rz * bw - nz * bh, this.spkR0[2]);
      m.transformPosition(bx0 + rx * bw - nx * bh, by0 + ry * bw - ny * bh, bz0 + rz * bw - nz * bh, this.spkR0[3]);
      m.transformPosition(tx, ty, tz, this.tmpG);

      int verts = 0;
      for (int k = 0; k < 4; k++) {
         int kn = (k + 1) % 4;
         verts += emitFlatTri(builder, this.spkR0[k], this.tmpG, this.spkR0[kn],
            0.0F, vBase, 0.5F, vTip, 1.0F, vBase, style, partType, rimByte);
      }
      verts += emitFlatQuad(builder, this.spkR0[3], this.spkR0[2], this.spkR0[1], this.spkR0[0],
         0.0F, vBase, 1.0F, vBase, 1.0F, vBase + 0.06F, 0.0F, vBase + 0.06F, style, partType, rimByte);
      return verts;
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
