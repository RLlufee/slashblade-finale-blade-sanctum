package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 魔龙夜陨常驻奇观复用立体雕塑几何构建器（写入 {@code DefaultVertexFormat.NEW_ENTITY}）。
 * <p>
 * 集中提供倒角黑曜厚弧段、六角三爪龙珠托架、高细分龙珠球体、八切面双锥龙晶与倒角棱条等基础雕塑原语，
 * 供脚下法阵及一/二/三态背后奇观共用，全部临时向量作为实例字段复用以减少每帧分配。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallPresencePrimitives {
   public static final int MAT_OBSIDIAN = 0;
   public static final int MAT_COLD_IRON = 1;
   public static final int MAT_PURPLE_CRYSTAL = 2;
   public static final int MAT_GOLD_ORB = 3;
   public static final int MAT_HOT_CHAIN = 4;
   public static final int MAT_ANTIQUE_GOLD = 7;
   static final int MAT_AMBER_ORB = 9;
   public static final int MAT_ROYAL_GOLD_ARMOR = 10;
   public static final int MAT_VOID_BLOOD_CRYSTAL = 11;
   public static final int MAT_DUAL_PRISM_CORE = 12;
   public static final int MAT_ECLIPSE_OBSIDIAN = 13;
   // 龙珠与悬浮三爪座按大尺度比例缩放，维持爪球间距与座圈包覆。
   private static final float ORB_ASSEMBLY_SCALE = 2.40F;
   static final float ORB_RADIUS = 0.044F * ORB_ASSEMBLY_SCALE;
   static final float ORB_CENTER = 0.049F * ORB_ASSEMBLY_SCALE;
   static final float SEAT_HEIGHT = 0.014F * ORB_ASSEMBLY_SCALE;

   // 以内壁到球心轴的距离控制爪面包覆，纵坐标相对球心，单位为格。
   private static final float[] CLAW_Y = {-0.050F, -0.031F, -0.011F, 0.011F, 0.027F};
   private static final float[] CLAW_IN = {0.0212F, 0.030F, 0.04118F, 0.04118F, 0.0334F};
   private static final float[] CLAW_OUT = {0.041F, 0.051F, 0.057F, 0.053F, 0.041F};
   private static final float[] CLAW_WIDTH = {0.011F, 0.012F, 0.009F, 0.006F, 0.0037F};

   private static final float TAU = (float)(Math.PI * 2.0D);

   // 六角倒角弧段横截面轮廓（dr 为径向偏移，dy 为垂直高度偏移）
   private static final float[] ARC_SEC_R = new float[]{1.00F, 0.72F, -0.72F, -1.00F, -0.72F, 0.72F};
   private static final float[] ARC_SEC_Y = new float[]{0.00F, 1.00F, 1.00F, 0.00F, -1.00F, -1.00F};
   private static final float[] ARC_SEC_RIM = new float[]{0.88F, 0.96F, 0.96F, 0.78F, 0.45F, 0.45F};

   // 链环长轴为局部 X。主链增大外侧厚度，内槽给相邻垂直链节留出穿入空间。
   private static final float[] CHAIN_PATH_X = {0.56F, 0.37F, -0.37F, -0.56F, -0.56F, -0.37F, 0.37F, 0.56F};
   private static final float[] CHAIN_PATH_Y = {0.14F, 0.345F, 0.345F, 0.14F, -0.14F, -0.345F, -0.345F, -0.14F};
   private static final float[] CHAIN_SEC_O = {0.176F, 0.102F, -0.071F, -0.143F, -0.071F, 0.102F};
   private static final float[] CHAIN_SEC_Z = {0.0F, 0.146F, 0.146F, 0.0F, -0.146F, -0.146F};
   private static final float[] LIGHT_SEC_O = {0.142F, 0.0F, -0.127F, 0.0F};
   private static final float[] LIGHT_SEC_Z = {0.0F, 0.122F, 0.0F, -0.122F};
   private static final Vector3f[][] HEAVY_LINK = buildLink(CHAIN_SEC_O, CHAIN_SEC_Z);
   private static final Vector3f[][] FAR_RING_LINK = buildLink(
      new float[]{0.180F, 0.036F, -0.140F, 0.036F}, new float[]{0.0F, 0.149F, 0.0F, -0.149F}
   );
   private static final Vector3f[][] LIGHT_LINK = buildLink(LIGHT_SEC_O, LIGHT_SEC_Z);
   // 细牵链使用的 6 节点简化环路，减少次级链节顶点数并维持方铁切角外观。
   private static final float[] MINI_PATH_X = {0.55F, 0.28F, -0.28F, -0.55F, -0.28F, 0.28F};
   private static final float[] MINI_PATH_Y = {0.00F, 0.345F, 0.345F, 0.00F, -0.345F, -0.345F};
   private static final Vector3f[][] MINI_LINK = buildLinkPath(MINI_PATH_X, MINI_PATH_Y, LIGHT_SEC_O, LIGHT_SEC_Z);

   private final Matrix3f normMat = new Matrix3f();
   private final Vector3f p0 = new Vector3f();
   private final Vector3f p1 = new Vector3f();
   private final Vector3f p2 = new Vector3f();
   private final Vector3f p3 = new Vector3f();
   private final Vector3f n0 = new Vector3f();
   private final Vector3f n1 = new Vector3f();
   private final Vector3f n2 = new Vector3f();
   private final Vector3f n3 = new Vector3f();
   private final Vector3f fn = new Vector3f();
   private final Vector3f e1 = new Vector3f();
   private final Vector3f e2 = new Vector3f();
   private final Vector3f cStart = new Vector3f();
   private final Vector3f cEnd = new Vector3f();
   private final Vector3f[][] arcRingA = new Vector3f[6][1];
   private final Vector3f[][] arcRingB = new Vector3f[6][1];
   private final Vector3f[] clawBase = new Vector3f[5];
   private final Vector3f[] clawMid = new Vector3f[5];
   private final Vector3f[] shoulderRidge = new Vector3f[6];
   private final Vector3f[][] chainRings = new Vector3f[8][6];
   private final Vector3f[] boxV = new Vector3f[8];
   public NightfallPresencePrimitives() {
      for (int i = 0; i < this.shoulderRidge.length; i++) {
         this.shoulderRidge[i] = new Vector3f();
      }
      for (int i = 0; i < 6; i++) {
         this.arcRingA[i][0] = new Vector3f();
         this.arcRingB[i][0] = new Vector3f();
      }
      for (int i = 0; i < this.clawBase.length; i++) {
         this.clawBase[i] = new Vector3f();
         this.clawMid[i] = new Vector3f();
      }
      for (int i = 0; i < 8; i++) {
         this.boxV[i] = new Vector3f();
         for (int j = 0; j < 6; j++) {
            this.chainRings[i][j] = new Vector3f();
         }
      }
   }

   /** 根据局部→相机相对变换矩阵更新法线矩阵（支持非均匀正缩放）。 */
   private void computeNormalMatrix(Matrix4f xform) {
      xform.normal(this.normMat);
   }

   /**
    * 发射一段闭合的六角倒角黑曜厚弧段（局部空间位于 XZ 平面，+Y 为厚弧法向）。
    *
    * @param bb 目标三角形顶点缓冲（NEW_ENTITY）
    * @param xform 局部到相机相对空间的变换矩阵
    * @param midRadius 弧段中心半径（米）
    * @param halfRadialWidth 径向半宽（米）
    * @param halfHeight 垂直半厚（米）
    * @param startAngle 起始角（弧度）
    * @param spanAngle 弧段圆心角跨度（弧度）
    * @param segments 弧向分段数（建议 4..10）
    */
   public int emitBeveledArc(
      BufferBuilder bb,
      Matrix4f xform,
      float midRadius,
      float halfRadialWidth,
      float halfHeight,
      float startAngle,
      float spanAngle,
      int segments,
      int matId,
      float emissive01,
      float form01,
      float alpha01,
      int heatByte,
      int seedByte,
      int pulseByte
   ) {
      int segs = Math.max(2, segments);
      int emByte = toByte(emissive01);
      int formByte = toByte(form01);
      int alphaByte = toByte(alpha01);
      int verts = 0;

      for (int s = 0; s < segs; s++) {
         float u0 = (float)s / (float)segs;
         float u1 = (float)(s + 1) / (float)segs;
         float a0 = startAngle + u0 * spanAngle;
         float a1 = startAngle + u1 * spanAngle;
         // 两端轻微收窄形成崩裂石弧切口张力
         float taper0 = 0.80F + 0.24F * Mth.sin(u0 * Mth.PI);
         float taper1 = 0.80F + 0.24F * Mth.sin(u1 * Mth.PI);

         float c0 = Mth.cos(a0);
         float s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1);
         float s1 = Mth.sin(a1);

         for (int k = 0; k < 6; k++) {
            float r0 = midRadius + ARC_SEC_R[k] * halfRadialWidth * taper0;
            float y0 = ARC_SEC_Y[k] * halfHeight * taper0;
            float r1 = midRadius + ARC_SEC_R[k] * halfRadialWidth * taper1;
            float y1 = ARC_SEC_Y[k] * halfHeight * taper1;
            xform.transformPosition(c0 * r0, y0, s0 * r0, this.arcRingA[k][0]);
            xform.transformPosition(c1 * r1, y1, s1 * r1, this.arcRingB[k][0]);
         }

         for (int k = 0; k < 6; k++) {
            int kn = (k + 1) % 6;
            Vector3f v00 = this.arcRingA[k][0];
            Vector3f v10 = this.arcRingB[k][0];
            Vector3f v11 = this.arcRingB[kn][0];
            Vector3f v01 = this.arcRingA[kn][0];
            float vCoord0 = (float)k / 6.0F;
            float vCoord1 = (float)(k + 1) / 6.0F;
            int rimByte = toByte(Math.max(ARC_SEC_RIM[k], ARC_SEC_RIM[kn]));
            verts += emitFlatQuad(
               bb, v00, v01, v11, v10,
               u0 * 2.0F, vCoord0, u1 * 2.0F, vCoord1,
               matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte
            );
         }

         // 起止两端六角闭合端盖
         if (s == 0) {
            xform.transformPosition(c0 * midRadius, 0.0F, s0 * midRadius, this.cStart);
            for (int k = 0; k < 6; k++) {
               int kn = (k + 1) % 6;
               verts += emitFlatTri(
                  bb, this.cStart, this.arcRingA[kn][0], this.arcRingA[k][0],
                  0.5F, 0.5F, 1.0F, 0.0F, 0.0F, 0.0F,
                  matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, 210
               );
            }
         }
         if (s == segs - 1) {
            xform.transformPosition(c1 * midRadius, 0.0F, s1 * midRadius, this.cEnd);
            for (int k = 0; k < 6; k++) {
               int kn = (k + 1) % 6;
               verts += emitFlatTri(
                  bb, this.cEnd, this.arcRingB[k][0], this.arcRingB[kn][0],
                  0.5F, 0.5F, 0.0F, 1.0F, 1.0F, 1.0F,
                  matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, 210
               );
            }
         }
      }
      return verts;
   }

   /** 局部原点在托座上表面，球心位于 +Y 轴。 */
   int emitDragonOrbHolder(
      BufferBuilder bb, Matrix4f xform, float scale, float alpha01, int seedByte, int pulseByte, boolean far
   ) {
      int formByte = 128;
      int alphaByte = toByte(alpha01);
      int verts = 0;
      float s = scale * ORB_ASSEMBLY_SCALE;
      float rIn = 0.016F * s;
      float rOut = 0.044F * s;
      float h = 0.012F * s;
      float pendantTipY = -0.042F * s;
      xform.transformPosition(0.0F, pendantTipY, 0.0F, this.cStart);
      for (int i = 0; i < 6; i++) {
         float a0 = (i / 6.0F) * TAU;
         float a1 = ((i + 1) / 6.0F) * TAU;
         float c0 = Mth.cos(a0);
         float s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1);
         float s1 = Mth.sin(a1);

         // 外侧面（锻金与黑曜交替，用于悬浮托座轮廓识别）
         xform.transformPosition(c0 * rOut, -h, s0 * rOut, this.p0);
         xform.transformPosition(c1 * rOut, -h, s1 * rOut, this.p1);
         xform.transformPosition(c1 * rOut, 0.0F, s1 * rOut, this.p2);
         xform.transformPosition(c0 * rOut, 0.0F, s0 * rOut, this.p3);
         int rimMat = ((i & 1) == 0) ? MAT_ROYAL_GOLD_ARMOR : MAT_OBSIDIAN;
         verts += emitFlatQuad(bb, this.p0, this.p3, this.p2, this.p1, 0.0F, 0.0F, 1.0F, 1.0F,
            rimMat, 96, formByte, alphaByte, 0, seedByte, pulseByte, 215);

         // 顶环面（外法线指向 +Y）
         xform.transformPosition(c0 * rIn, 0.0F, s0 * rIn, this.p0);
         xform.transformPosition(c0 * rOut, 0.0F, s0 * rOut, this.p1);
         xform.transformPosition(c1 * rOut, 0.0F, s1 * rOut, this.p2);
         xform.transformPosition(c1 * rIn, 0.0F, s1 * rIn, this.p3);
         verts += emitFlatQuad(bb, this.p0, this.p3, this.p2, this.p1, 0.0F, 0.0F, 1.0F, 1.0F,
            MAT_ANTIQUE_GOLD, 128, formByte, alphaByte, 0, seedByte, pulseByte, 235);

         // 内侧面（外法线指向圆心）
         xform.transformPosition(c1 * rIn, -h, s1 * rIn, this.p0);
         xform.transformPosition(c0 * rIn, -h, s0 * rIn, this.p1);
         xform.transformPosition(c0 * rIn, 0.0F, s0 * rIn, this.p2);
         xform.transformPosition(c1 * rIn, 0.0F, s1 * rIn, this.p3);
         verts += emitFlatQuad(bb, this.p0, this.p3, this.p2, this.p1, 0.0F, 0.0F, 1.0F, 1.0F,
            MAT_OBSIDIAN, 48, formByte, alphaByte, 0, seedByte, pulseByte, 145);

         // 悬空底锥收尖（取代平底砖块，使托座呈现浮空坠饰轮廓）
         xform.transformPosition(c0 * rOut, -h, s0 * rOut, this.p0);
         xform.transformPosition(c1 * rOut, -h, s1 * rOut, this.p1);
         verts += emitFlatTri(bb, this.p0, this.p1, this.cStart, 0.0F, 0.0F, 1.0F, 0.0F, 0.5F, 1.0F,
            ((i & 1) == 0) ? MAT_OBSIDIAN : MAT_ROYAL_GOLD_ARMOR, 74, formByte, alphaByte, 0, seedByte, pulseByte, 195);
      }

      // 三爪包覆球体下腹，采用四棱削面以保持轮廓锐度并控制顶点数。
      int sides = 4;
      int sections = far ? 3 : 4;
      for (int claw = 0; claw < 3; claw++) {
         float a = (claw / 3.0F) * TAU + Mth.HALF_PI;
         float ca = Mth.cos(a);
         float sa = Mth.sin(a);
         Vector3f[] prev = this.clawBase;
         Vector3f[] next = this.clawMid;
         for (int j = 0; j < sections; j++) {
            int srcIdx = (sections == 3) ? (j * 2) : (j == 3 ? 4 : j);
            float y = (CLAW_Y[srcIdx] + 0.047F) * s;
            float inner = CLAW_IN[srcIdx] * s;
            float outer = CLAW_OUT[srcIdx] * s;
            float width = CLAW_WIDTH[srcIdx] * s;
            xform.transformPosition(ca * outer + sa * width, y, sa * outer - ca * width, next[0]);
            xform.transformPosition(ca * outer - sa * width, y, sa * outer + ca * width, next[1]);
            xform.transformPosition(ca * inner - sa * width * 0.69F, y, sa * inner + ca * width * 0.69F, next[2]);
            xform.transformPosition(ca * inner + sa * width * 0.69F, y, sa * inner - ca * width * 0.69F, next[3]);
            if (j == 0) {
               verts += emitFlatTri(bb, next[0], next[1], next[2], 0, 0, 1, 0, 1, 1,
                  MAT_OBSIDIAN, 0, formByte, alphaByte, 0, seedByte, pulseByte, 32);
               verts += emitFlatTri(bb, next[0], next[2], next[3], 0, 0, 1, 1, 0, 1,
                  MAT_OBSIDIAN, 0, formByte, alphaByte, 0, seedByte, pulseByte, 32);
            } else {
               for (int k = 0; k < sides; k++) {
                  int kn = (k + 1) & 3;
                  int mat = (k == 0) ? MAT_ROYAL_GOLD_ARMOR : MAT_OBSIDIAN;
                  float v = j * 0.25F;
                  verts += emitFlatTri(bb, prev[k], next[k], next[kn], 0, v - 0.25F, 0, v, 1, v,
                     mat, mat == MAT_ROYAL_GOLD_ARMOR ? 116 : 42, formByte, alphaByte, 0, seedByte, pulseByte, 202);
                  verts += emitFlatTri(bb, prev[k], next[kn], prev[kn], 0, v - 0.25F, 1, v, 1, v - 0.25F,
                     mat, mat == MAT_ROYAL_GOLD_ARMOR ? 116 : 42, formByte, alphaByte, 0, seedByte, pulseByte, 202);
               }
            }
            Vector3f[] swap = prev;
            prev = next;
            next = swap;
         }
         float tipR = (far ? 0.0295F : 0.021F) * s;
         float tipY = (0.047F + (far ? 0.033F : 0.037F)) * s;
         xform.transformPosition(ca * tipR, tipY, sa * tipR, this.cEnd);
         for (int k = 0; k < sides; k++) {
            verts += emitFlatTri(bb, prev[k], this.cEnd, prev[(k + 1) & 3], 0, 0.8F, 0.5F, 1, 1, 0.8F,
               k == 0 ? MAT_ANTIQUE_GOLD : MAT_ROYAL_GOLD_ARMOR, 148, formByte, alphaByte, 0, seedByte, pulseByte, 232);
         }
      }
      return verts;
   }

   /**
    * 发射一枚高细分平滑经纬球体（用于醇厚古金龙珠与三态黑蚀球体）。
    */
   public int emitFacetedOrb(
      BufferBuilder bb,
      Matrix4f xform,
      float radiusX,
      float radiusY,
      float radiusZ,
      int stacks,
      int slices,
      int matId,
      float emissive01,
      float form01,
      float alpha01,
      int seedByte,
      int pulseByte
   ) {
      int st = Math.max(4, stacks);
      int sl = Math.max(6, slices);
      int emByte = toByte(emissive01);
      int formByte = toByte(form01);
      int alphaByte = toByte(alpha01);
      this.computeNormalMatrix(xform);
      int verts = 0;

      for (int i = 0; i < st; i++) {
         float v0 = (float)i / (float)st;
         float v1 = (float)(i + 1) / (float)st;
         float phi0 = v0 * Mth.PI;
         float phi1 = v1 * Mth.PI;
         float sp0 = Mth.sin(phi0);
         float cp0 = Mth.cos(phi0);
         float sp1 = Mth.sin(phi1);
         float cp1 = Mth.cos(phi1);

         for (int j = 0; j < sl; j++) {
            float u0 = (float)j / (float)sl;
            float u1 = (float)(j + 1) / (float)sl;
            float th0 = u0 * TAU;
            float th1 = u1 * TAU;
            float ct0 = Mth.cos(th0);
            float st0 = Mth.sin(th0);
            float ct1 = Mth.cos(th1);
            float st1 = Mth.sin(th1);

            setOrbVertex(xform, sp0 * ct0, cp0, sp0 * st0, radiusX, radiusY, radiusZ, this.p0, this.n0);
            setOrbVertex(xform, sp1 * ct0, cp1, sp1 * st0, radiusX, radiusY, radiusZ, this.p1, this.n1);
            setOrbVertex(xform, sp1 * ct1, cp1, sp1 * st1, radiusX, radiusY, radiusZ, this.p2, this.n2);
            setOrbVertex(xform, sp0 * ct1, cp0, sp0 * st1, radiusX, radiusY, radiusZ, this.p3, this.n3);

            // 右手系外法线绕序：(+dTheta) x (-Y) = +R；北极(i==0)保留(p0,p2,p1)，南极(i==st-1)保留(p0,p3,p2)
            if (i < st - 1) {
               putVertex(bb, this.p0, this.n0, u0, v0, matId, emByte, formByte, alphaByte, 0, seedByte, pulseByte, 210);
               putVertex(bb, this.p2, this.n2, u1, v1, matId, emByte, formByte, alphaByte, 0, seedByte, pulseByte, 210);
               putVertex(bb, this.p1, this.n1, u0, v1, matId, emByte, formByte, alphaByte, 0, seedByte, pulseByte, 210);
               verts += 3;
            }
            if (i > 0) {
               putVertex(bb, this.p0, this.n0, u0, v0, matId, emByte, formByte, alphaByte, 0, seedByte, pulseByte, 210);
               putVertex(bb, this.p3, this.n3, u1, v0, matId, emByte, formByte, alphaByte, 0, seedByte, pulseByte, 210);
               putVertex(bb, this.p2, this.n2, u1, v1, matId, emByte, formByte, alphaByte, 0, seedByte, pulseByte, 210);
               verts += 3;
            }
         }
      }
      return verts;
   }

   /**
    * 发射一枚八切面双锥尖晶（用于瞳核、龙心与逆鳞镶晶）。
    */
   public int emitFacetedCrystal(
      BufferBuilder bb,
      Matrix4f xform,
      float halfX,
      float halfY,
      float halfZ,
      int matId,
      float emissive01,
      float form01,
      float alpha01,
      int seedByte,
      int pulseByte
   ) {
      int emByte = toByte(emissive01);
      int formByte = toByte(form01);
      int alphaByte = toByte(alpha01);
      int verts = 0;

      xform.transformPosition(0.0F, halfY, 0.0F, this.cStart);
      xform.transformPosition(0.0F, -halfY, 0.0F, this.cEnd);
      xform.transformPosition(halfX, 0.0F, 0.0F, this.clawBase[0]);
      xform.transformPosition(0.0F, 0.0F, halfZ, this.clawBase[1]);
      xform.transformPosition(-halfX, 0.0F, 0.0F, this.clawBase[2]);
      xform.transformPosition(0.0F, 0.0F, -halfZ, this.clawBase[3]);

      for (int i = 0; i < 4; i++) {
         int next = (i + 1) % 4;
         verts += emitFlatTri(
            bb, this.cStart, this.clawBase[next], this.clawBase[i],
            0.5F, 1.0F, 1.0F, 0.5F, 0.0F, 0.5F,
            matId, emByte, formByte, alphaByte, 0, seedByte, pulseByte, 235
         );
         verts += emitFlatTri(
            bb, this.cEnd, this.clawBase[i], this.clawBase[next],
            0.5F, 0.0F, 0.0F, 0.5F, 1.0F, 0.5F,
            matId, emByte, formByte, alphaByte, 0, seedByte, pulseByte, 235
         );
      }
      return verts;
   }

   // 各截面的角点斜接仅依赖局部轮廓，在类初始化时求值。
   private static Vector3f[][] buildLink(float[] offsets, float[] depth) {
      return buildLinkPath(CHAIN_PATH_X, CHAIN_PATH_Y, offsets, depth);
   }

   private static Vector3f[][] buildLinkPath(float[] pathX, float[] pathY, float[] offsets, float[] depth) {
      int n = pathX.length;
      Vector3f[][] shape = new Vector3f[n][offsets.length];
      for (int i = 0; i < n; i++) {
         int iPrev = (i + n - 1) % n;
         int iNext = (i + 1) % n;
         float cx = pathX[i];
         float cy = pathY[i];
         float t1x = cx - pathX[iPrev];
         float t1y = cy - pathY[iPrev];
         float t2x = pathX[iNext] - cx;
         float t2y = pathY[iNext] - cy;
         float l1 = Mth.sqrt(t1x * t1x + t1y * t1y);
         float l2 = Mth.sqrt(t2x * t2x + t2y * t2y);
         if (l1 > 1.0E-5F) { t1x /= l1; t1y /= l1; }
         if (l2 > 1.0E-5F) { t2x /= l2; t2y /= l2; }

         float n1x = -t1y, n1y = t1x;
         float n2x = -t2y, n2y = t2x;
         if (n1x * cx + n1y * cy < 0.0F) { n1x = -n1x; n1y = -n1y; }
         if (n2x * cx + n2y * cy < 0.0F) { n2x = -n2x; n2y = -n2y; }
         float ox = n1x + n2x;
         float oy = n1y + n2y;
         float ol = Mth.sqrt(ox * ox + oy * oy);
         if (ol > 1.0E-5F) { ox /= ol; oy /= ol; } else { ox = 1.0F; oy = 0.0F; }
         float miter = Math.min(1.38F, 1.0F / Math.max(0.65F, ox * n1x + oy * n1y));

         for (int j = 0; j < offsets.length; j++) {
            shape[i][j] = new Vector3f(cx + ox * offsets[j] * miter, cy + oy * offsets[j] * miter, depth[j]);
         }
      }
      return shape;
   }

   /** 发射一节 6 节点精简细链环，供一态次级牵引链与剑碑锁链控制顶点数。 */
   int emitMiniChainLink(
      BufferBuilder bb,
      Matrix4f xform,
      int matId,
      float alpha01,
      int heatByte,
      int seedByte,
      int pulseByte
   ) {
      int alphaByte = toByte(alpha01);
      int n = MINI_LINK.length;
      int sides = MINI_LINK[0].length;
      for (int i = 0; i < n; i++) {
         for (int j = 0; j < sides; j++) {
            xform.transformPosition(MINI_LINK[i][j], this.chainRings[i][j]);
         }
      }
      int verts = 0;
      for (int i = 0; i < n; i++) {
         int next = (i + 1) % n;
         for (int j = 0; j < sides; j++) {
            int k = (j + 1) % sides;
            boolean bevel = j == 0 || k == 0;
            int emission = bevel ? 42 : 14;
            int rim = bevel ? 242 : 168;
            verts += emitFlatQuad(bb, this.chainRings[i][j], this.chainRings[next][j], this.chainRings[next][k], this.chainRings[i][k],
               (float)i / n, (float)j / sides, (float)(i + 1) / n, (float)(j + 1) / sides,
               matId, emission, 0, alphaByte, heatByte, seedByte, pulseByte, rim);
         }
      }
      return verts;
   }

   /**
    * 发射一节八角切角方铁厚链环（局部 X 为沿链轴向，Y 为环宽方向）。
    * 可选附加铸铁护肩与外缘斜掠黑曜龙脊尖棘。
    */
   public int emitSquareChainLink(
      BufferBuilder bb,
      Matrix4f xform,
      boolean includeShoulders,
      boolean mainRing, boolean includeOuterSpike, float spikeSweep,
      int matId,
      float form01,
      float alpha01,
      int heatByte,
      int seedByte,
      int pulseByte
   ) {
      int formByte = toByte(form01);
      int alphaByte = toByte(alpha01);
      int verts = 0;

      Vector3f[][] shape = includeShoulders ? HEAVY_LINK : mainRing ? FAR_RING_LINK : LIGHT_LINK;
      int sides = shape[0].length;
      for (int i = 0; i < 8; i++) {
         for (int j = 0; j < sides; j++) {
            xform.transformPosition(shape[i][j], this.chainRings[i][j]);
         }
      }
      for (int i = 0; i < 8; i++) {
         int next = (i + 1) & 7;
         boolean cuff = includeShoulders && (i == 1 || i == 5);
         if (cuff) {
            // 在直边中央插入棱线，内孔不收窄，外侧沿法线和厚度方向扩张。
            float sign = i == 1 ? 1.0F : -1.0F;
            for (int j = 0; j < sides; j++) {
               float y = 0.345F + CHAIN_SEC_O[j] + (j == 0 ? 0.063F : j == 1 || j == 5 ? 0.035F : 0.0F);
               xform.transformPosition(0.0F, y * sign, CHAIN_SEC_Z[j] * 1.24F, this.shoulderRidge[j]);
            }
         }
         Vector3f[] end = cuff ? this.shoulderRidge : this.chainRings[next];
         for (int j = 0; j < sides; j++) {
            int k = (j + 1) % sides;
            boolean bevel = j == 0 || k == 0;
            boolean recess = j == sides / 2 && (i == 3 || i == 7);
            int emission = recess ? 142 : (bevel ? 38 : 12);
            int rim = bevel ? 246 : (recess ? 110 : 170);
            float u = (i + (cuff ? 0.5F : 1.0F)) / 8.0F;
            verts += emitFlatQuad(bb, this.chainRings[i][j], end[j], end[k], this.chainRings[i][k],
               i / 8.0F, (float)j / sides, u, (float)(j + 1) / sides, matId, emission, formByte, alphaByte,
               heatByte, seedByte, pulseByte, rim);
            if (cuff) {
               verts += emitFlatQuad(bb, end[j], this.chainRings[next][j], this.chainRings[next][k], end[k],
                  u, (float)j / sides, (i + 1) / 8.0F, (float)(j + 1) / sides, matId, emission, formByte, alphaByte,
                  heatByte, seedByte, pulseByte, rim);
            }
         }
      }

      if (includeOuterSpike) {
         // 棘根与两级刃面共用边界，底截面低于链环外棱。
         float sweep = spikeSweep;
         for (int j = 0; j < 4; j++) {
            float x = (j == 0 || j == 3) ? -1.0F : 1.0F;
            float z = j < 2 ? -1.0F : 1.0F;
            xform.transformPosition(x * 0.139F, 0.395F, z * 0.085F, this.clawBase[j]);
            xform.transformPosition(x * 0.206F, 0.600F, z * 0.165F, this.clawMid[j]);
         }
         xform.transformPosition(0.0F, 0.395F, 0.0F, this.cStart);
         xform.transformPosition(sweep, 1.16F - 0.24F * Math.abs(sweep), 0.0F, this.cEnd);
         for (int j = 0; j < 4; j++) {
            int k = (j + 1) & 3;
            verts += emitFlatTri(bb, this.cStart, this.clawBase[j], this.clawBase[k],
               0.5F, 0.5F, 0.0F, 0.0F, 1.0F, 0.0F, matId, 10, formByte, alphaByte, heatByte, seedByte, pulseByte, 100);
            verts += emitFlatQuad(bb, this.clawBase[j], this.clawMid[j], this.clawMid[k], this.clawBase[k],
               0.0F, 0.0F, 0.33F, 1.0F, matId, 38, formByte, alphaByte, heatByte, seedByte, pulseByte, 242);
         }
         for (int j = 0; j < 4; j++) {
            float x = j == 0 ? -0.155F : j == 2 ? 0.155F : 0.0F;
            float z = j == 1 ? -0.115F : j == 3 ? 0.115F : 0.0F;
            xform.transformPosition(x + sweep * 0.24F, 0.718F + x * sweep, z, this.clawBase[j]);
         }
         for (int j = 0; j < 4; j++) {
            int k = (j + 1) & 3;
            verts += emitFlatTri(bb, this.clawMid[j], this.clawBase[j], this.clawBase[k],
               0.0F, 0.33F, 0.0F, 0.62F, 1.0F, 0.62F, MAT_OBSIDIAN, 30, formByte, alphaByte, heatByte, seedByte, pulseByte, 186);
            verts += emitFlatTri(bb, this.clawMid[j], this.clawBase[k], this.clawMid[k],
               0.0F, 0.33F, 1.0F, 0.62F, 1.0F, 0.33F, MAT_COLD_IRON, 43, formByte, alphaByte, heatByte, seedByte, pulseByte, 221);
            verts += emitFlatTri(bb, this.clawBase[j], this.cEnd, this.clawBase[k],
               0.0F, 0.62F, 0.5F, 1.0F, 1.0F, 0.62F, MAT_COLD_IRON, 118, formByte, alphaByte, heatByte, seedByte, pulseByte, 245);
         }
      }
      return verts;
   }

   /** 叉座的坐标以第一节链环的中心为原点，X 沿牵引方向，Z 穿过环孔。 */
   int emitClevis(BufferBuilder bb, Matrix4f mat, float reach, float lateral, float axial, int material, float alpha,
                  int heat, int seed, int pulse) {
      int opacity = toByte(alpha);
      int count = 0;
      for (int sign = -1; sign <= 1; sign += 2) {
         count += emitBox(bb, mat, -0.480F, 0.0F, sign * 0.225F, 0.360F, 0.145F, 0.060F,
            material, 40, 0, opacity, heat, seed, pulse, 224);
      }
      // 连接销座和链肩。两端截面保持同向，挂链偏转时根部与链肩一同运动。
      for (int k = 0; k < 4; k++) {
         float y = k == 0 || k == 3 ? 1.0F : -1.0F;
         float z = k < 2 ? 1.0F : -1.0F;
         mat.transformPosition(-reach - 0.03F, -lateral + y * 0.16F, -axial + z * 0.14F, this.clawBase[k]);
         mat.transformPosition(-0.780F, y * 0.14F, z * 0.26F, this.clawMid[k]);
      }
      for (int k = 0; k < 4; k++) {
         int n = (k + 1) & 3;
         count += emitFlatQuad(bb, this.clawBase[k], this.clawBase[n], this.clawMid[n], this.clawMid[k],
            0.0F, 0.0F, 1.0F, 1.0F, material, 36, 0, opacity, heat, seed, pulse, 206);
      }
      count += emitFlatQuad(bb, this.clawMid[0], this.clawMid[1], this.clawMid[2], this.clawMid[3],
         0.0F, 0.0F, 1.0F, 1.0F, material, 30, 0, opacity, heat, seed, pulse, 182);
      return count + emitBox(bb, mat, -0.255F, 0.0F, 0.0F, 0.100F, 0.112F, 0.31F,
         material, 80, 0, opacity, heat, seed, pulse, 240);
   }

   /**
    * 发射一节单口斜斩崩断残环（用于环底松弛断链末端，仅斜切断面透出暗紫余芒）。
    */
   public int emitBrokenChainTip(
      BufferBuilder bb,
      Matrix4f xform,
      int matId,
      float form01,
      float alpha01,
      int heatByte,
      int seedByte,
      int pulseByte
   ) {
      int formByte = toByte(form01);
      int alphaByte = toByte(alpha01);
      int verts = 0;
      verts += emitBrokenBar(bb, xform, -0.555F, -0.342F, 0.0F, -0.555F, 0.342F, 0.0F, 0.121F, 0.112F, matId, 20, formByte, alphaByte, heatByte, seedByte, pulseByte);
      verts += emitBrokenBar(bb, xform, -0.555F, 0.342F, 0.0F, 0.39F, 0.346F, 0.0F, 0.121F, 0.112F, matId, 235, formByte, alphaByte, heatByte, seedByte, pulseByte);
      verts += emitBrokenBar(bb, xform, -0.555F, -0.342F, 0.0F, 0.042F, -0.35F, 0.0F, 0.121F, 0.112F, matId, 220, formByte, alphaByte, heatByte, seedByte, pulseByte);
      return verts;
   }

   private int emitBrokenBar(
      BufferBuilder bb, Matrix4f xform,
      float ax, float ay, float az, float bx, float by, float bz,
      float rY, float rZ, int matId, int endEmByte,
      int formByte, int alphaByte, int heatByte, int seedByte, int pulseByte
   ) {
      float dx = bx - ax, dy = by - ay, dz = bz - az;
      float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
      if (len < 1.0E-4F) {
         return 0;
      }
      float tx = dx / len, ty = dy / len, tz = dz / len;
      float ux = 0.0F, uy = 0.0F, uz = 1.0F;
      if (Math.abs(tz) > 0.9F) {
         uy = 1.0F;
         uz = 0.0F;
      }
      float nx = ty * uz - tz * uy;
      float ny = tz * ux - tx * uz;
      float nz = tx * uy - ty * ux;
      float nl = Mth.sqrt(nx * nx + ny * ny + nz * nz);
      nx /= nl; ny /= nl; nz /= nl;
      float bvx = ty * nz - tz * ny;
      float bvy = tz * nx - tx * nz;
      float bvz = tx * ny - ty * nx;

      // 四棱环（+N+B, -N+B, -N-B, +N-B），右手系中 (-N) x T = +B
      float cut = endEmByte > 100 ? Math.copySign(0.70F, by) : 0.0F;
      for (int k = 0; k < 4; k++) {
         float oy0 = (k == 0 || k == 3) ? rY : -rY, oz0 = k < 2 ? rZ : -rZ;
         float oy1 = oy0 * 0.86F, oz1 = oz0 * 0.86F;
         xform.transformPosition(ax + nx * oy0 + bvx * oz0, ay + ny * oy0 + bvy * oz0, az + nz * oy0 + bvz * oz0, this.clawBase[k]);
         float shear = (oy1 + 0.38F * oz1) * cut;
         xform.transformPosition(bx + nx * oy1 + bvx * oz1 + tx * shear, by + ny * oy1 + bvy * oz1 + ty * shear,
            bz + nz * oy1 + bvz * oz1 + tz * shear, this.clawMid[k]);
      }
      xform.transformPosition(bx + tx * rY * -0.18F, by + ty * rY * -0.18F, bz + tz * rY * -0.18F, this.cEnd);

      int verts = 0;
      for (int k = 0; k < 4; k++) {
         int kn = (k + 1) & 3;
         verts += emitFlatQuad(bb, this.clawBase[k], this.clawBase[kn], this.clawMid[kn], this.clawMid[k],
            0.0F, 0.0F, 1.0F, 0.8F, matId, 20, formByte, alphaByte, heatByte, seedByte, pulseByte, 185);
         verts += emitFlatTri(bb, this.clawMid[k], this.clawMid[kn], this.cEnd,
            0.0F, 0.8F, 1.0F, 0.8F, 0.5F, 1.0F,
            endEmByte > 100 && (k == 0 || k == 3) ? MAT_PURPLE_CRYSTAL : matId, endEmByte, formByte, alphaByte, heatByte, seedByte, pulseByte, 245);
      }
      verts += emitFlatQuad(bb, this.clawBase[0], this.clawBase[3], this.clawBase[2], this.clawBase[1],
         0.0F, 0.0F, 1.0F, 1.0F, matId, 16, formByte, alphaByte, heatByte, seedByte, pulseByte, 150);
      return verts;
   }

   /**
    * 发射一枚四棱实心黑曜尖棘/逆鳞刃（基座位于 y=0，尖锋指向 +Y，中段微鼓呈刀锋棱面）。
    */
   public int emitBeveledBlade(
      BufferBuilder bb,
      Matrix4f xform,
      float halfW,
      float length,
      float halfThick,
      int matId,
      float tipEmissive01,
      float form01,
      float alpha01,
      int heatByte,
      int seedByte,
      int pulseByte
   ) {
      int formByte = toByte(form01);
      int alphaByte = toByte(alpha01);
      int tipEmByte = toByte(tipEmissive01);
      int baseEmByte = Math.min(48, tipEmByte / 3);
      float midY = length * 0.28F;
      float midW = halfW * 1.18F;
      float midT = halfThick * 1.15F;

      xform.transformPosition(halfW, 0.0F, 0.0F, this.clawBase[0]);
      xform.transformPosition(0.0F, 0.0F, -halfThick, this.clawBase[1]);
      xform.transformPosition(-halfW, 0.0F, 0.0F, this.clawBase[2]);
      xform.transformPosition(0.0F, 0.0F, halfThick, this.clawBase[3]);

      xform.transformPosition(midW, midY, 0.0F, this.clawMid[0]);
      xform.transformPosition(0.0F, midY, -midT, this.clawMid[1]);
      xform.transformPosition(-midW, midY, 0.0F, this.clawMid[2]);
      xform.transformPosition(0.0F, midY, midT, this.clawMid[3]);

      xform.transformPosition(0.0F, length, 0.0F, this.cEnd);

      int verts = 0;
      for (int k = 0; k < 4; k++) {
         int kn = (k + 1) & 3;
         verts += emitFlatQuad(
            bb, this.clawBase[k], this.clawBase[kn], this.clawMid[kn], this.clawMid[k],
            0.0F, 0.0F, 1.0F, 0.35F,
            matId, baseEmByte, formByte, alphaByte, heatByte, seedByte, pulseByte, 195
         );
         verts += emitFlatTri(
            bb, this.clawMid[k], this.clawMid[kn], this.cEnd,
            0.0F, 0.35F, 1.0F, 0.35F, 0.5F, 1.0F,
            matId, tipEmByte, formByte, alphaByte, heatByte, seedByte, pulseByte, 245
         );
      }
      verts += emitFlatTri(bb, this.clawBase[0], this.clawBase[3], this.clawBase[2],
         0.0F, 0.0F, 0.5F, 1.0F, 1.0F, 0.0F, matId, baseEmByte, formByte, alphaByte, heatByte, seedByte, pulseByte, 120);
      verts += emitFlatTri(bb, this.clawBase[0], this.clawBase[2], this.clawBase[1],
         0.0F, 0.0F, 1.0F, 0.0F, 0.5F, 1.0F, matId, baseEmByte, formByte, alphaByte, heatByte, seedByte, pulseByte, 120);
      return verts;
   }

   /** 发射一个轴对齐闭合六面体（局部空间中心 (cx,cy,cz)，半尺寸 (hx,hy,hz)，6 面外法线朝外）。 */
   public int emitBox(
      BufferBuilder bb,
      Matrix4f xform,
      float cx, float cy, float cz,
      float hx, float hy, float hz,
      int matId, int emByte, int formByte, int alphaByte,
      int heatByte, int seedByte, int pulseByte, int rimByte
   ) {
      xform.transformPosition(cx - hx, cy - hy, cz + hz, this.boxV[0]);
      xform.transformPosition(cx + hx, cy - hy, cz + hz, this.boxV[1]);
      xform.transformPosition(cx + hx, cy + hy, cz + hz, this.boxV[2]);
      xform.transformPosition(cx - hx, cy + hy, cz + hz, this.boxV[3]);
      xform.transformPosition(cx - hx, cy - hy, cz - hz, this.boxV[4]);
      xform.transformPosition(cx + hx, cy - hy, cz - hz, this.boxV[5]);
      xform.transformPosition(cx + hx, cy + hy, cz - hz, this.boxV[6]);
      xform.transformPosition(cx - hx, cy + hy, cz - hz, this.boxV[7]);

      int verts = 0;
      verts += emitFlatQuad(bb, this.boxV[0], this.boxV[1], this.boxV[2], this.boxV[3], 0, 0, 1, 1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      verts += emitFlatQuad(bb, this.boxV[5], this.boxV[4], this.boxV[7], this.boxV[6], 0, 0, 1, 1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      verts += emitFlatQuad(bb, this.boxV[1], this.boxV[5], this.boxV[6], this.boxV[2], 0, 0, 1, 1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      verts += emitFlatQuad(bb, this.boxV[4], this.boxV[0], this.boxV[3], this.boxV[7], 0, 0, 1, 1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      verts += emitFlatQuad(bb, this.boxV[3], this.boxV[2], this.boxV[6], this.boxV[7], 0, 0, 1, 1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      verts += emitFlatQuad(bb, this.boxV[4], this.boxV[5], this.boxV[1], this.boxV[0], 0, 0, 1, 1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      return verts;
   }

   private void setOrbVertex(
      Matrix4f xform, float ux, float uy, float uz, float rx, float ry, float rz, Vector3f outPos, Vector3f outNorm
   ) {
      xform.transformPosition(ux * rx, uy * ry, uz * rz, outPos);
      outNorm.set(ux / Math.max(rx, 1.0E-4F), uy / Math.max(ry, 1.0E-4F), uz / Math.max(rz, 1.0E-4F));
      this.normMat.transform(outNorm);
      float len2 = outNorm.lengthSquared();
      if (len2 > 1.0E-8F) {
         outNorm.mul(1.0F / Mth.sqrt(len2));
      } else {
         outNorm.set(0.0F, 1.0F, 0.0F);
      }
   }

   private int emitFlatQuad(
      BufferBuilder bb,
      Vector3f a, Vector3f b, Vector3f c, Vector3f d,
      float u0, float v0, float u1, float v1,
      int matId, int emByte, int formByte, int alphaByte,
      int heatByte, int seedByte, int pulseByte, int rimByte
   ) {
      computeFaceNormal(a, b, c, this.fn);
      putVertex(bb, a, this.fn, u0, v0, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      putVertex(bb, b, this.fn, u1, v0, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      putVertex(bb, c, this.fn, u1, v1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      putVertex(bb, a, this.fn, u0, v0, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      putVertex(bb, c, this.fn, u1, v1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      putVertex(bb, d, this.fn, u0, v1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      return 6;
   }

   private int emitFlatTri(
      BufferBuilder bb,
      Vector3f a, Vector3f b, Vector3f c,
      float u0, float v0, float u1, float v1, float u2, float v2,
      int matId, int emByte, int formByte, int alphaByte,
      int heatByte, int seedByte, int pulseByte, int rimByte
   ) {
      computeFaceNormal(a, b, c, this.fn);
      putVertex(bb, a, this.fn, u0, v0, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      putVertex(bb, b, this.fn, u1, v1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      putVertex(bb, c, this.fn, u2, v2, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      return 3;
   }

   private void computeFaceNormal(Vector3f a, Vector3f b, Vector3f c, Vector3f out) {
      this.e1.set(b).sub(a);
      this.e2.set(c).sub(a);
      out.set(this.e1).cross(this.e2);
      float len2 = out.lengthSquared();
      // 叉积的模是三角形面积的两倍，平方量按长度的四次方缩放。
      if (len2 > 1.0E-22F) {
         out.mul(1.0F / Mth.sqrt(len2));
      } else {
         out.set(0.0F, 1.0F, 0.0F);
      }
   }

   public static void putVertex(
      BufferBuilder bb,
      Vector3f pos,
      Vector3f norm,
      float u,
      float v,
      int matId,
      int emByte,
      int formByte,
      int alphaByte,
      int heatByte,
      int seedByte,
      int pulseByte,
      int rimByte
   ) {
      // NEW_ENTITY 的 UV1 和 UV2 分别由低、高 16 位存放两个短整型分量。
      bb.vertex(pos.x, pos.y, pos.z, matId / 255.0F, emByte / 255.0F, formByte / 255.0F, alphaByte / 255.0F,
         u, v, heatByte | (seedByte << 16), pulseByte | (rimByte << 16), norm.x, norm.y, norm.z);
   }

   public static int toByte(float v) {
      return Mth.clamp(Math.round(v * 255.0F), 0, 255);
   }
}
