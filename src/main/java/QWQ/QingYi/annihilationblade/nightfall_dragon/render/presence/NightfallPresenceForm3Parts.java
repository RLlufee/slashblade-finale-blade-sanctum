package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 三态终焉神陨「太古黑蚀龙皇」专属雕塑构件构建器。
 * <p>
 * 负责生成平滑法线 {@code 20x28} 死黑吞光蚀日真球、三维前抱拱穹 5 段黑曜锯齿碎裂皇冠、
 * 大倾角三维黑曜吸积星环碎岩弧、腰背六瓣黑蚀龙爪核心、肩背重装黑曜下副翼甲羽与悬浮断裂黑曜神柱。
 */
@OnlyIn(Dist.CLIENT)
final class NightfallPresenceForm3Parts {
   private static final float TAU = (float)(Math.PI * 2.0D);
   private static final int ECLIPSE_STACKS = 20;
   private static final int ECLIPSE_SLICES = 28;
   private static final int ECLIPSE_STACKS_LOD = 12;
   private static final int ECLIPSE_SLICES_LOD = 16;

   // 5 段碎裂皇冠弧方位角（弧度，由左至右 0..4 覆盖 9 -> 12 -> 3 点上半拱穹，0 为 12 点钟正顶）
   // 局部 +X 为玩家左、+Y 为上：rotateZ(-ang)*(0, r, 0) = (+r*sin(ang), r*cos(ang), 0)，故 ang > 0 位于 +X（左侧）
   static final float[] CROWN_ANGLES = {1.42F, 0.72F, 0.0F, -0.72F, -1.42F};
   // 精简为左右各 2 枚修长后掠的纯黑曜腰甲下副翼，拉开间距不遮玩家中心剪影
   private static final float[] SUBWING_YAW = {0.48F, 0.72F};
   private static final float[] SUBWING_ROLL = {1.38F, 1.76F};
   private static final float[] SUBWING_LEN = {1.88F, 1.42F};
   private static final float[] SUBWING_WID = {0.140F, 0.116F};

   private final NightfallPresencePrimitives primitives = new NightfallPresencePrimitives();
   private final Matrix4f workMat = new Matrix4f();
   private final Matrix4f segMat = new Matrix4f();
   private final Matrix3f normMat = new Matrix3f();
   private final Vector3f p0 = new Vector3f();
   private final Vector3f p1 = new Vector3f();
   private final Vector3f p2 = new Vector3f();
   private final Vector3f p3 = new Vector3f();
   private final Vector3f sTipA = new Vector3f();
   private final Vector3f sTipB = new Vector3f();
   private final Vector3f n0 = new Vector3f();
   private final Vector3f n1 = new Vector3f();
   private final Vector3f n2 = new Vector3f();
   private final Vector3f n3 = new Vector3f();
   private final Vector3f[][] arcRingA = new Vector3f[6][1];
   private final Vector3f[][] arcRingB = new Vector3f[6][1];
   private final Vector3f tmpBase = new Vector3f();
   private final Vector3f tmpTip = new Vector3f();
   private final Vector3f tmpE1 = new Vector3f();
   private final Vector3f tmpE2 = new Vector3f();
   private final Vector3f tmpNorm = new Vector3f();

   NightfallPresenceForm3Parts() {
      for (int i = 0; i < 6; i++) {
         this.arcRingA[i][0] = new Vector3f();
         this.arcRingB[i][0] = new Vector3f();
      }
   }

   /**
    * 向蚀日专用缓冲写入平滑法线死黑吞光扁球（{@code DefaultVertexFormat.NEW_ENTITY}）。
    * <p>
    * 顶点 Color 按 {@code nf_eclipse_core} 契约编码：{@code r=form(1.0), g=combat, b=goldRatio, a=alpha}，
    * UV0 按球面经纬展开，Normal 为解析变换后的单位外法线。
    */
   int emitEclipseSphere(
      BufferBuilder eclipseBb,
      Matrix4f centerMat,
      float radiusXY,
      float radiusZ,
      float combat01,
      float goldRatio01,
      float alpha01,
      int seedByte,
      boolean simplified
   ) {
      int st = simplified ? ECLIPSE_STACKS_LOD : ECLIPSE_STACKS;
      int sl = simplified ? ECLIPSE_SLICES_LOD : ECLIPSE_SLICES;
      int formByte = 255;
      int combatByte = NightfallPresencePrimitives.toByte(combat01);
      int goldByte = NightfallPresencePrimitives.toByte(goldRatio01);
      int alphaByte = NightfallPresencePrimitives.toByte(alpha01);
      int pulseByte = combatByte;

      centerMat.normal(this.normMat);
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

            setEllipsoidVertex(centerMat, sp0 * ct0, cp0, sp0 * st0, radiusXY, radiusXY, radiusZ, this.p0, this.n0);
            setEllipsoidVertex(centerMat, sp1 * ct0, cp1, sp1 * st0, radiusXY, radiusXY, radiusZ, this.p1, this.n1);
            setEllipsoidVertex(centerMat, sp1 * ct1, cp1, sp1 * st1, radiusXY, radiusXY, radiusZ, this.p2, this.n2);
            setEllipsoidVertex(centerMat, sp0 * ct1, cp0, sp0 * st1, radiusXY, radiusXY, radiusZ, this.p3, this.n3);

            if (i < st - 1) {
               putEclipseVertex(eclipseBb, this.p0, this.n0, u0, v0, formByte, combatByte, goldByte, alphaByte, seedByte, pulseByte);
               putEclipseVertex(eclipseBb, this.p2, this.n2, u1, v1, formByte, combatByte, goldByte, alphaByte, seedByte, pulseByte);
               putEclipseVertex(eclipseBb, this.p1, this.n1, u0, v1, formByte, combatByte, goldByte, alphaByte, seedByte, pulseByte);
               verts += 3;
            }
            if (i > 0) {
               putEclipseVertex(eclipseBb, this.p0, this.n0, u0, v0, formByte, combatByte, goldByte, alphaByte, seedByte, pulseByte);
               putEclipseVertex(eclipseBb, this.p3, this.n3, u1, v0, formByte, combatByte, goldByte, alphaByte, seedByte, pulseByte);
               putEclipseVertex(eclipseBb, this.p2, this.n2, u1, v1, formByte, combatByte, goldByte, alphaByte, seedByte, pulseByte);
               verts += 3;
            }
         }
      }
      return verts;
   }

   /**
    * 发射三维前抱拱穹 5 段黑曜锯齿碎裂皇冠华盖（由左至右 0..4 覆于蚀日 9 -> 12 -> 3 点上半圆弧），并写出 5 枚真实 3D 主棘尖坐标。
    */
   int emitShatteredCrown(
      BufferBuilder solidBb,
      Matrix4f crownCenterMat,
      float crownSc,
      float timeSec,
      float alpha01,
      int seedByte,
      int pulseByte,
      boolean simplified,
      Vector3f[] outCrownPeaks
   ) {
      int verts = 0;
      int alphaByte = NightfallPresencePrimitives.toByte(alpha01);
      int segs = simplified ? 2 : 3;

      for (int i = 0; i < CROWN_ANGLES.length; i++) {
         // 局部矩阵 +X 为玩家左、+Y 为上、+Z 为前：rotateZ(-ang) 使 ang=+1.42 指向 +X（左侧），ang=-1.42 指向 -X（右侧）
         float baseAng = CROWN_ANGLES[i];
         float sway = Mth.sin(timeSec * 1.15F + i * 1.05F) * 0.024F;
         float ang = baseAng + sway;
         boolean isPeak = (i == 2);
         int distFromPeak = Math.abs(i - 2);
         float arcR = (isPeak ? 2.08F : (distFromPeak == 1 ? 2.02F : 1.96F)) * crownSc
            + Mth.sin(timeSec * 1.8F + i * 1.3F) * 0.042F * crownSc;
         float span = isPeak ? 0.58F : (distFromPeak == 1 ? 0.50F : 0.44F);
         float halfW = (isPeak ? 0.190F : (distFromPeak == 1 ? 0.160F : 0.136F)) * crownSc;
         float halfT = (isPeak ? 0.100F : 0.082F) * crownSc;

         // 三维前抱拱穹：12 点主峰位于球后微倾，左右外段沿 +Z 适度前抱并绕 Y 轴朝心内扣形成立体神殿华盖
         // rotateY(-a) 将 +X（左侧）转向 +Z（前抱），rotateY(+a) 将 -X（右侧）转向 +Z（前抱）
         float wrapFrac = 1.0F - Mth.cos(ang);
         float zHug = (-0.10F + 0.34F * wrapFrac) * crownSc;
         float sideSign = (i < 2) ? -1.0F : ((i > 2) ? 1.0F : 0.0F);
         float yawInward = sideSign * (distFromPeak == 1 ? 0.24F : (distFromPeak == 2 ? 0.44F : 0.0F));
         this.segMat.set(crownCenterMat)
            .translate(0.0F, 0.0F, zHug)
            .rotateY(yawInward);

         // 皇冠厚黑曜倒角弧段（MAT_ECLIPSE_OBSIDIAN 主体，仅最内锋嵌少量暗金）
         verts += emitVerticalCrownArc(
            solidBb, this.segMat, arcR, halfW, halfT,
            -ang - span * 0.5F, span, segs,
            alphaByte, (seedByte + i * 23) & 0xFF, pulseByte
         );

         // 主放射锯齿皇冠棘（中央 12 点钟主龙冕棘在 cl=1.0 时顶高约 7.38m）
         float mainLen = (isPeak ? 0.90F : (distFromPeak == 1 ? 0.72F : 0.56F)) * crownSc;
         float mainW = (isPeak ? 0.164F : (distFromPeak == 1 ? 0.118F : 0.092F)) * crownSc;
         this.workMat.set(this.segMat)
            .rotateZ(-ang)
            .translate(0.0F, arcR + halfW * 0.42F, 0.0F);
         verts += this.primitives.emitBeveledBlade(
            solidBb, this.workMat, mainW, mainLen, mainW * 0.62F,
            NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, isPeak ? 0.90F : 0.70F, 1.0F, alpha01,
            0, (seedByte + 71 + i * 19) & 0xFF, pulseByte
         );
         if (outCrownPeaks != null && i < outCrownPeaks.length) {
            this.workMat.transformPosition(0.0F, mainLen, 0.0F, outCrownPeaks[i]);
         }

         // 左右锯齿副棘与弧面帝紫晶核（近距绘制）
         if (!simplified) {
            for (int side = -1; side <= 1; side += 2) {
               float subAng = -ang + side * (span * 0.34F);
               float subLen = (isPeak ? 0.66F : 0.48F) * crownSc;
               float subW = (isPeak ? 0.088F : 0.068F) * crownSc;
               this.workMat.set(this.segMat)
                  .rotateZ(subAng)
                  .translate(0.0F, arcR + halfW * 0.35F, 0.0F)
                  .rotateZ(side * 0.18F);
               verts += this.primitives.emitBeveledBlade(
                  solidBb, this.workMat, subW, subLen, subW * 0.60F,
                  (isPeak && side == 1) ? NightfallPresencePrimitives.MAT_ANTIQUE_GOLD : NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN,
                  0.76F, 1.0F, alpha01, 0, (seedByte + 113 + i * 13 + side * 7) & 0xFF, pulseByte
               );
            }
            this.workMat.set(this.segMat)
               .translate(0.0F, 0.0F, 0.04F * crownSc)
               .rotateZ(-ang)
               .translate(0.0F, arcR, 0.0F);
            int gemMat = isPeak ? NightfallPresencePrimitives.MAT_DUAL_PRISM_CORE : NightfallPresencePrimitives.MAT_PURPLE_CRYSTAL;
            verts += this.primitives.emitFacetedCrystal(
               solidBb, this.workMat, (isPeak ? 0.118F : 0.078F) * crownSc,
               (isPeak ? 0.27F : 0.18F) * crownSc, (isPeak ? 0.108F : 0.076F) * crownSc,
               gemMat, 0.94F, 1.0F, alpha01, (seedByte + 167 + i * 17) & 0xFF, pulseByte
            );
         }
      }
      return verts;
   }

   /**
    * 发射绕黑蚀日大倾角公转的 12 枚不规则尖削黑曜裂界陨石碎棱（无平顶长方体，两端收尖斜坡切面）。
    */
   int emitAccretionRockArcs(
      BufferBuilder solidBb,
      Matrix4f ringMat,
      float crownSc,
      float timeSec,
      float alpha01,
      int seedByte,
      int pulseByte,
      boolean simplified
   ) {
      int verts = 0;
      int rockCount = simplified ? 6 : 12;
      float orbitSpin = -timeSec * 0.22F;
      int alphaByte = NightfallPresencePrimitives.toByte(alpha01);
      for (int i = 0; i < rockCount; i++) {
         float frac = i / (float)rockCount;
         float ang = orbitSpin + frac * TAU;
         float sizeMod = (i % 3 == 0) ? 1.24F : ((i % 3 == 1) ? 0.86F : 0.66F);
         float r = (3.24F + 0.44F * (0.5F + 0.5F * Mth.sin(i * 2.13F))) * crownSc;
         float yOff = (((i & 1) == 0 ? 1.0F : -1.0F) * (0.08F + 0.12F * ((i * 7) % 3) * 0.5F)
            + Mth.sin(timeSec * 1.4F + i * 1.25F) * 0.045F) * crownSc;
         float sx = Mth.cos(ang) * r;
         float sz = Mth.sin(ang) * r;

         // 沿轨道切向排布并施加参差斜切滚转，避免任何水平平顶反光面
         float tumbleX = 0.42F + 0.36F * Mth.sin(i * 1.91F + timeSec * 0.30F);
         float tumbleZ = ((i & 1) == 0 ? 0.34F : -0.38F) + 0.18F * Mth.cos(i * 2.47F);
         this.workMat.set(ringMat)
            .translate(sx, yOff, sz)
            .rotateY(-ang + Mth.HALF_PI)
            .rotateX(tumbleX)
            .rotateZ(tumbleZ);

         float hx = 0.38F * sizeMod * crownSc;
         float hy = 0.145F * sizeMod * crownSc;
         float hz = 0.165F * sizeMod * crownSc;
         verts += emitObsidianMeteorShard(
            solidBb, this.workMat, hx, hy, hz,
            NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, 92, alphaByte, (seedByte + 31 + i * 29) & 0xFF, pulseByte
         );

         // 大号陨石旁伴生一枚外斜裂片与稀疏紫晶锋棱，增强崩碎宇宙陨石带层次
         if (!simplified && (i % 3 == 0)) {
            this.segMat.set(this.workMat)
               .translate(-hx * 0.45F, hy * 0.72F, hz * 0.85F)
               .rotateY(0.38F)
               .rotateZ(-0.46F);
            verts += emitObsidianMeteorShard(
               solidBb, this.segMat, hx * 0.56F, hy * 0.58F, hz * 0.56F,
               NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, 78, alphaByte, (seedByte + 97 + i * 19) & 0xFF, pulseByte
            );
            this.segMat.set(this.workMat)
               .translate(hx * 0.22F, hy * 0.38F, -hz * 0.25F)
               .rotateZ(-0.55F);
            verts += this.primitives.emitFacetedCrystal(
               solidBb, this.segMat, 0.044F * crownSc, 0.145F * crownSc, 0.044F * crownSc,
               (i % 6 == 0) ? NightfallPresencePrimitives.MAT_DUAL_PRISM_CORE : NightfallPresencePrimitives.MAT_PURPLE_CRYSTAL,
               0.88F, 1.0F, alpha01, (seedByte + 149 + i * 17) & 0xFF, pulseByte
            );
         }
      }
      return verts;
   }

   /**
    * 发射肩背精简纯黑曜腰甲下副翼（左右各 2 枚修长斜掠骨刃飞羽），拉开间距不挤占玩家中心剪影。
    */
   int emitArmoredSubWings(
      BufferBuilder solidBb,
      Matrix4f coreMat,
      float subScale,
      float timeSec,
      float combat01,
      float alpha01,
      int seedByte,
      int pulseByte,
      boolean simplified
   ) {
      int verts = 0;
      int bladeCount = simplified ? 1 : SUBWING_LEN.length;
      float flare = 0.07F * combat01 + Mth.sin(timeSec * 1.9F) * 0.032F;
      for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
         // 局部 +X 为左，-X 为右；自腰背外侧向斜下后方修长舒展，低调纯黑曜压底
         float side = (sideIdx == 0) ? 1.0F : -1.0F;
         for (int k = 0; k < bladeCount; k++) {
            float len = SUBWING_LEN[k] * subScale;
            float wid = SUBWING_WID[k] * subScale;
            float ox = side * (0.40F + k * 0.18F) * subScale;
            float oy = (-0.12F - k * 0.18F) * subScale;
            float oz = (-0.30F - k * 0.18F) * subScale;
            float roll = -side * (SUBWING_ROLL[k] - flare);
            float yaw = side * SUBWING_YAW[k];
            this.workMat.set(coreMat)
               .translate(ox, oy, oz)
               .rotateY(yaw)
               .rotateX(-0.28F - k * 0.06F)
               .rotateZ(roll);
            verts += this.primitives.emitBeveledBlade(
               solidBb, this.workMat, wid, len, wid * 0.48F,
               NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, 0.34F, 1.0F, alpha01,
               0, (seedByte + 83 + sideIdx * 47 + k * 19) & 0xFF, pulseByte
            );
         }
      }
      return verts;
   }

   /**
    * 发射单座三态悬浮断裂黑曜神柱（斜断黑曜主柱 + 窄暗曜束环 + 顶部悬空自转尖削碎岩 + 帝紫晶核），并输出柱顶相机相对坐标。
    */
   int emitFloatingObsidianPillar(
      BufferBuilder solidBb,
      float px, float py, float pz,
      float ang,
      float radScale,
      float pillarHeight,
      boolean frontLow,
      float timeSec,
      float alpha01,
      int index,
      int seedByte,
      int pulseByte,
      boolean simplified,
      Vector3f outTipRel
   ) {
      int verts = 0;
      int alphaByte = NightfallPresencePrimitives.toByte(alpha01);
      float floatY = (frontLow ? 0.04F : 0.09F) * radScale + Mth.sin(timeSec * 1.55F + index * 1.15F) * 0.040F * radScale;
      float tilt = frontLow ? 0.16F : 0.11F;
      float baseW = (frontLow ? 0.165F : 0.215F) * radScale;
      float bodyH = pillarHeight * (frontLow ? 0.80F : 0.68F);

      this.segMat.identity()
         .translate(px, py + floatY, pz)
         .rotateY(-ang + Mth.HALF_PI)
         .rotateX(tilt);

      // 沉稳收腰黑曜基石与斜削断柱本体（去除粗厚亮黄方领）
      verts += this.primitives.emitBox(
         solidBb, this.segMat, 0.0F, 0.055F * radScale, 0.0F,
         baseW * 1.06F, 0.065F * radScale, baseW * 0.82F,
         NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, 54, 255, alphaByte,
         0, (seedByte + 157 + index * 17) & 0xFF, pulseByte, 188
      );
      verts += this.primitives.emitBeveledBlade(
         solidBb, this.segMat, baseW, bodyH, baseW * 0.76F,
         NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, 0.42F, 1.0F, alpha01,
         0, (seedByte + 193 + index * 23) & 0xFF, pulseByte
      );

      if (!simplified) {
         // 贴紧柱身的极窄黑曜束棱与深紫嵌晶
         verts += this.primitives.emitBox(
            solidBb, this.segMat, 0.0F, bodyH * 0.30F, 0.0F,
            baseW * 0.88F, 0.015F * radScale, baseW * 0.72F,
            NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, 84, 255, alphaByte,
            0, (seedByte + 173 + index * 13) & 0xFF, pulseByte, 210
         );
         this.workMat.set(this.segMat).translate(0.0F, bodyH * 0.46F, 0.0F);
         verts += this.primitives.emitFacetedCrystal(
            solidBb, this.workMat, baseW * 0.38F, Math.min(0.24F * radScale, bodyH * 0.20F), baseW * 0.48F,
            (index % 3 == 0) ? NightfallPresencePrimitives.MAT_DUAL_PRISM_CORE : NightfallPresencePrimitives.MAT_PURPLE_CRYSTAL,
            0.88F, 1.0F, alpha01, (seedByte + 221 + index * 19) & 0xFF, pulseByte
         );
      }

      // 顶部悬浮离断尖削黑曜碎岩尖块（带明显悬浮断隙与缓慢自转）
      float capGap = (frontLow ? 0.06F : 0.16F) * radScale + Mth.sin(timeSec * 2.1F + index * 1.4F) * 0.032F * radScale;
      float capH = pillarHeight * (frontLow ? 0.28F : 0.36F);
      float capW = baseW * 0.64F;
      this.workMat.set(this.segMat)
         .translate(0.0F, bodyH + capGap, 0.0F)
         .rotateY(timeSec * ((index & 1) == 0 ? 0.42F : -0.36F) + index * 0.7F)
         .rotateZ(((index & 1) == 0 ? 0.08F : -0.08F));
      verts += this.primitives.emitBeveledBlade(
         solidBb, this.workMat, capW, capH, capW * 0.70F,
         NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, 0.50F, 1.0F, alpha01,
         0, (seedByte + 239 + index * 11) & 0xFF, pulseByte
      );

      if (outTipRel != null) {
         this.workMat.transformPosition(0.0F, capH, 0.0F, outTipRel);
      }
      return verts;
   }

   /** 发射一枚 8 面非对称双尖黑曜陨石碎棱（全部切面斜倾，无平顶面，外法线绕序朝外）。 */
   private int emitObsidianMeteorShard(
      BufferBuilder bb,
      Matrix4f xform,
      float halfX,
      float halfY,
      float halfZ,
      int matId,
      int emByte,
      int alphaByte,
      int seedByte,
      int pulseByte
   ) {
      xform.transformPosition(halfX, halfY * 0.22F, -halfZ * 0.14F, this.sTipA);
      xform.transformPosition(-halfX * 0.88F, -halfY * 0.28F, halfZ * 0.18F, this.sTipB);
      xform.transformPosition(halfX * 0.16F, halfY, halfZ * 0.16F, this.p0);
      xform.transformPosition(halfX * 0.06F, halfY * 0.12F, halfZ, this.p1);
      xform.transformPosition(-halfX * 0.08F, -halfY * 0.86F, -halfZ * 0.10F, this.p2);
      xform.transformPosition(-halfX * 0.14F, -halfY * 0.18F, -halfZ * 0.92F, this.p3);

      int verts = 0;
      // 前尖 sTipA (+X) 4 个外向三角面
      verts += emitFlatTri(bb, this.sTipA, this.p0, this.p1, 0.5F, 1.0F, 0.0F, 0.45F, 1.0F, 0.45F, matId, emByte, 255, alphaByte, 0, seedByte, pulseByte, 224);
      verts += emitFlatTri(bb, this.sTipA, this.p1, this.p2, 0.5F, 1.0F, 0.0F, 0.45F, 1.0F, 0.45F, matId, emByte, 255, alphaByte, 0, seedByte, pulseByte, 198);
      verts += emitFlatTri(bb, this.sTipA, this.p2, this.p3, 0.5F, 1.0F, 0.0F, 0.45F, 1.0F, 0.45F, matId, emByte, 255, alphaByte, 0, seedByte, pulseByte, 186);
      verts += emitFlatTri(bb, this.sTipA, this.p3, this.p0, 0.5F, 1.0F, 0.0F, 0.45F, 1.0F, 0.45F, matId, emByte, 255, alphaByte, 0, seedByte, pulseByte, 214);
      // 后尖 sTipB (-X) 4 个外向三角面
      verts += emitFlatTri(bb, this.sTipB, this.p1, this.p0, 0.5F, 0.0F, 1.0F, 0.55F, 0.0F, 0.55F, matId, emByte, 255, alphaByte, 0, seedByte, pulseByte, 208);
      verts += emitFlatTri(bb, this.sTipB, this.p2, this.p1, 0.5F, 0.0F, 1.0F, 0.55F, 0.0F, 0.55F, matId, emByte, 255, alphaByte, 0, seedByte, pulseByte, 178);
      verts += emitFlatTri(bb, this.sTipB, this.p3, this.p2, 0.5F, 0.0F, 1.0F, 0.55F, 0.0F, 0.55F, matId, emByte, 255, alphaByte, 0, seedByte, pulseByte, 172);
      verts += emitFlatTri(bb, this.sTipB, this.p0, this.p3, 0.5F, 0.0F, 1.0F, 0.55F, 0.0F, 0.55F, matId, emByte, 255, alphaByte, 0, seedByte, pulseByte, 196);
      return verts;
   }

   /**
    * 发射腰背六瓣绽放黑蚀龙爪核心（稳居 F5 准星下方，双巨翼主骨由此破体生出）。
    */
   int emitSixPetalEclipseCore(
      BufferBuilder solidBb,
      Matrix4f coreMat,
      float coreScale,
      float timeSec,
      float combat01,
      float alpha01,
      int seedByte,
      int pulseByte
   ) {
      int verts = 0;
      float pulse = 1.0F + 0.075F * Mth.sin(timeSec * 3.1F) + 0.08F * combat01;
      float spin = timeSec * 1.15F;

      // 内层浓郁帝王魔紫主晶 + 背向克制古金棱核
      this.workMat.set(coreMat)
         .rotateY(spin)
         .scale(coreScale * pulse, coreScale * pulse, coreScale);
      verts += this.primitives.emitFacetedCrystal(
         solidBb, this.workMat, 0.16F, 0.28F, 0.12F,
         NightfallPresencePrimitives.MAT_PURPLE_CRYSTAL, 0.96F, 1.0F, alpha01, seedByte, pulseByte
      );
      this.workMat.set(coreMat)
         .translate(0.0F, 0.0F, -0.045F * coreScale)
         .rotateY(-spin * 1.4F)
         .scale(coreScale * pulse, coreScale * pulse, coreScale);
      verts += this.primitives.emitFacetedCrystal(
         solidBb, this.workMat, 0.085F, 0.19F, 0.085F,
         NightfallPresencePrimitives.MAT_DUAL_PRISM_CORE, 0.98F, 1.0F, alpha01, (seedByte + 37) & 0xFF, pulseByte
      );

      // 外围六瓣黑曜龙爪尖甲（60 度均布外张，随战斗展开）
      float spread = (0.145F + 0.045F * combat01) * coreScale;
      float tilt = 0.26F + 0.22F * combat01;
      float breathe = Mth.sin(timeSec * 1.45F) * 0.045F;
      for (int p = 0; p < 6; p++) {
         float pa = (p / 6.0F) * TAU + (Mth.PI / 6.0F) + breathe;
         float ox = Mth.cos(pa) * spread;
         float oy = Mth.sin(pa) * spread;
         float bladeLen = ((p == 1 || p == 4) ? 0.34F : 0.28F) * coreScale;
         float bladeW = 0.068F * coreScale;
         this.workMat.set(coreMat)
            .translate(ox, oy, -0.025F * coreScale)
            .rotateZ(pa - Mth.HALF_PI)
            .rotateX(-tilt);
         verts += this.primitives.emitBeveledBlade(
            solidBb, this.workMat, bladeW, bladeLen, bladeW * 0.62F,
            NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, 0.72F, 1.0F, alpha01,
            0, (seedByte + 61 + p * 19) & 0xFF, pulseByte
         );
      }
      return verts;
   }

   /** 在局部 XY 平面构建三态碎裂皇冠黑曜六角倒角弧段（0 弧度指向 +Y）。 */
   private int emitVerticalCrownArc(
      BufferBuilder bb,
      Matrix4f xform,
      float midR,
      float halfW,
      float halfT,
      float startAng,
      float spanAng,
      int segs,
      int alphaByte,
      int seedByte,
      int pulseByte
   ) {
      int verts = 0;
      float[] sr = {1.00F, 0.70F, -0.70F, -1.00F, -0.70F, 0.70F};
      float[] sz = {0.00F, 1.00F, 1.00F, 0.00F, -1.00F, -1.00F};
      for (int s = 0; s < segs; s++) {
         float u0 = (float)s / segs;
         float u1 = (float)(s + 1) / segs;
         float a0 = startAng + u0 * spanAng;
         float a1 = startAng + u1 * spanAng;
         float tap0 = 0.76F + 0.28F * Mth.sin(u0 * Mth.PI);
         float tap1 = 0.76F + 0.28F * Mth.sin(u1 * Mth.PI);
         float xDir0 = -Mth.sin(a0), yDir0 = Mth.cos(a0);
         float xDir1 = -Mth.sin(a1), yDir1 = Mth.cos(a1);
         for (int k = 0; k < 6; k++) {
            float r0 = midR + sr[k] * halfW * tap0;
            float z0 = sz[k] * halfT * tap0;
            float r1 = midR + sr[k] * halfW * tap1;
            float z1 = sz[k] * halfT * tap1;
            xform.transformPosition(xDir0 * r0, yDir0 * r0, z0, this.arcRingA[k][0]);
            xform.transformPosition(xDir1 * r1, yDir1 * r1, z1, this.arcRingB[k][0]);
         }
         for (int k = 0; k < 6; k++) {
            int kn = (k + 1) % 6;
            // 仅最内锋倒角点缀少量古金，大面保持深黑曜魔紫雷脉。
            boolean innerGold = (k == 3);
            int mat = innerGold ? NightfallPresencePrimitives.MAT_ANTIQUE_GOLD : NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN;
            int em = innerGold ? 168 : 96;
            int rim = innerGold ? 246 : 216;
            verts += emitFlatQuad(
               bb, this.arcRingA[k][0], this.arcRingB[k][0], this.arcRingB[kn][0], this.arcRingA[kn][0],
               u0, k / 6.0F, u1, (k + 1) / 6.0F,
               mat, em, 255, alphaByte, 0, seedByte, pulseByte, rim
            );
         }
         if (s == 0) {
            xform.transformPosition(xDir0 * midR, yDir0 * midR, 0.0F, this.tmpBase);
            for (int k = 0; k < 6; k++) {
               int kn = (k + 1) % 6;
               verts += emitFlatTri(
                  bb, this.tmpBase, this.arcRingA[k][0], this.arcRingA[kn][0],
                  0.5F, 0.5F, 0.0F, 0.0F, 1.0F, 0.0F,
                  NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, 118, 255, alphaByte, 0, seedByte, pulseByte, 224
               );
            }
         }
         if (s == segs - 1) {
            xform.transformPosition(xDir1 * midR, yDir1 * midR, 0.0F, this.tmpTip);
            for (int k = 0; k < 6; k++) {
               int kn = (k + 1) % 6;
               verts += emitFlatTri(
                  bb, this.tmpTip, this.arcRingB[kn][0], this.arcRingB[k][0],
                  0.5F, 0.5F, 1.0F, 1.0F, 0.0F, 1.0F,
                  NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, 118, 255, alphaByte, 0, seedByte, pulseByte, 224
               );
            }
         }
      }
      return verts;
   }

   private void setEllipsoidVertex(
      Matrix4f xform, float ux, float uy, float uz, float rx, float ry, float rz, Vector3f outPos, Vector3f outNorm
   ) {
      xform.transformPosition(ux * rx, uy * ry, uz * rz, outPos);
      outNorm.set(ux / Math.max(rx, 1.0E-4F), uy / Math.max(ry, 1.0E-4F), uz / Math.max(rz, 1.0E-4F));
      this.normMat.transform(outNorm);
      float len2 = outNorm.lengthSquared();
      if (len2 > 1.0E-8F) {
         outNorm.mul(1.0F / Mth.sqrt(len2));
      } else {
         outNorm.set(0.0F, 0.0F, -1.0F);
      }
   }

   private static void putEclipseVertex(
      BufferBuilder bb,
      Vector3f pos,
      Vector3f norm,
      float u,
      float v,
      int formByte,
      int combatByte,
      int goldByte,
      int alphaByte,
      int seedByte,
      int pulseByte
   ) {
      bb.vertex(pos.x, pos.y, pos.z, formByte / 255.0F, combatByte / 255.0F, goldByte / 255.0F, alphaByte / 255.0F,
         u, v, seedByte << 16, pulseByte | (255 << 16), norm.x, norm.y, norm.z);
   }

   private int emitFlatQuad(
      BufferBuilder bb,
      Vector3f a, Vector3f b, Vector3f c, Vector3f d,
      float u0, float v0, float u1, float v1,
      int matId, int emByte, int formByte, int alphaByte,
      int heatByte, int seedByte, int pulseByte, int rimByte
   ) {
      computeFaceNormal(a, b, c, this.tmpNorm);
      NightfallPresencePrimitives.putVertex(bb, a, this.tmpNorm, u0, v0, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      NightfallPresencePrimitives.putVertex(bb, b, this.tmpNorm, u1, v0, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      NightfallPresencePrimitives.putVertex(bb, c, this.tmpNorm, u1, v1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      computeFaceNormal(a, c, d, this.tmpNorm);
      NightfallPresencePrimitives.putVertex(bb, a, this.tmpNorm, u0, v0, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      NightfallPresencePrimitives.putVertex(bb, c, this.tmpNorm, u1, v1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      NightfallPresencePrimitives.putVertex(bb, d, this.tmpNorm, u0, v1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      return 6;
   }

   private int emitFlatTri(
      BufferBuilder bb,
      Vector3f a, Vector3f b, Vector3f c,
      float u0, float v0, float u1, float v1, float u2, float v2,
      int matId, int emByte, int formByte, int alphaByte,
      int heatByte, int seedByte, int pulseByte, int rimByte
   ) {
      computeFaceNormal(a, b, c, this.tmpNorm);
      NightfallPresencePrimitives.putVertex(bb, a, this.tmpNorm, u0, v0, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      NightfallPresencePrimitives.putVertex(bb, b, this.tmpNorm, u1, v1, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      NightfallPresencePrimitives.putVertex(bb, c, this.tmpNorm, u2, v2, matId, emByte, formByte, alphaByte, heatByte, seedByte, pulseByte, rimByte);
      return 3;
   }

   private void computeFaceNormal(Vector3f a, Vector3f b, Vector3f c, Vector3f out) {
      this.tmpE1.set(b).sub(a);
      this.tmpE2.set(c).sub(a);
      out.set(this.tmpE1).cross(this.tmpE2);
      float len2 = out.lengthSquared();
      if (len2 > 1.0E-22F) {
         out.mul(1.0F / Mth.sqrt(len2));
      } else {
         out.set(0.0F, 1.0F, 0.0F);
      }
   }
}
