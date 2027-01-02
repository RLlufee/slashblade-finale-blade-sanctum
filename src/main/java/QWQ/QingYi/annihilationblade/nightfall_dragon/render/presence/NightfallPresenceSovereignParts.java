package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 魔龙夜陨一态与二态共享雕塑构件及半透明神性层几何发射器。
 * <p>
 * 负责构建二态双重浮空天轮、十二浮空逆鳞神兵长刃、一态四方镇魔黑曜剑碑，
 * 以及供 {@code nf_presence_sacred} 使用的光轮、灵光羽幕、升腾光柱与古篆飘带顶点。
 */
@OnlyIn(Dist.CLIENT)
final class NightfallPresenceSovereignParts {
   static final int SACRED_HALO = 0;
   static final int SACRED_WING_VEIL = 1;
   static final int SACRED_PILLAR = 2;
   static final int SACRED_RUNE_RIBBON = 3;
   static final int SACRED_LIGHTNING_ARC = 4;
   static final int SACRED_ECLIPSE_CORONA = 5;
   static final int SACRED_ACCRETION_RING = 6;

   private static final float TAU = (float)(Math.PI * 2.0D);

   // 二态浮空逆鳞神兵长刃截面表（UV0.y 从根部 0.0 单调增至锋尖 1.0，局部 +X 轻微外扬）
   private static final float[] SWORD_Y = {0.14F, 0.28F, 0.54F, 0.78F, 0.92F, 1.00F};
   private static final float[] SWORD_X = {0.000F, 0.006F, 0.024F, 0.050F, 0.068F, 0.084F};
   private static final float[] SWORD_WR = {0.044F, 0.074F, 0.064F, 0.044F, 0.021F};
   private static final float[] SWORD_WL = {0.042F, 0.064F, 0.054F, 0.036F, 0.016F};
   private static final float[] SWORD_T = {0.026F, 0.032F, 0.026F, 0.018F, 0.010F};
   private static final float[] SWORD_Z = {0.000F, -0.008F, -0.024F, -0.048F, -0.066F, -0.080F};

   // 一态镇魔黑曜剑碑截面表（直锋重剑，UV0.y 同样由 0.0 增至 1.0）
   private static final float[] OBELISK_Y = {0.14F, 0.28F, 0.56F, 0.82F, 0.94F, 1.00F};
   private static final float[] OBELISK_W = {0.062F, 0.082F, 0.074F, 0.054F, 0.026F};
   private static final float[] OBELISK_T = {0.032F, 0.038F, 0.034F, 0.024F, 0.013F};

   private final NightfallPresencePrimitives primitives = new NightfallPresencePrimitives();
   private final Matrix4f workMat = new Matrix4f();
   private final Matrix4f tiltedMat = new Matrix4f();
   private final Vector3f[][] bladeRings = new Vector3f[6][8];
   private final Vector3f[][] arcRingsA = new Vector3f[6][1];
   private final Vector3f[][] arcRingsB = new Vector3f[6][1];
   private final Vector3f[] arcPts = new Vector3f[9];
   private final Vector3f tmpTip = new Vector3f();
   private final Vector3f tmpBase = new Vector3f();
   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();
   private final Vector3f tmpC = new Vector3f();
   private final Vector3f tmpD = new Vector3f();
   private final Vector3f tmpE1 = new Vector3f();
   private final Vector3f tmpE2 = new Vector3f();
   private final Vector3f tmpNorm = new Vector3f();
   private final Vector3f tmpSideA = new Vector3f();
   private final Vector3f tmpSideB = new Vector3f();

   NightfallPresenceSovereignParts() {
      for (int i = 0; i < this.bladeRings.length; i++) {
         for (int k = 0; k < 8; k++) {
            this.bladeRings[i][k] = new Vector3f();
         }
      }
      for (int i = 0; i < 6; i++) {
         this.arcRingsA[i][0] = new Vector3f();
         this.arcRingsB[i][0] = new Vector3f();
      }
      for (int i = 0; i < this.arcPts.length; i++) {
         this.arcPts[i] = new Vector3f();
      }
   }

   /**
    * 发射二态背后「三重浮空帝王雷霆天轮」的立体雕塑骨架（主外轮、反旋内轮与 30 度斜倾星轨副环）。
    */
   int emitDualImperialHalo(
      BufferBuilder bb,
      Matrix4f haloMat,
      float outerR,
      float innerR,
      float outerSpin,
      float innerSpin,
      float scale,
      float alpha01,
      int seedByte,
      int pulseByte,
      boolean simplified
   ) {
      int verts = 0;
      int alphaByte = NightfallPresencePrimitives.toByte(alpha01);
      int formByte = 128;

      // 1. 主外巨轮：12 段（远距 8 段）厚重黑曜与帝王锻金交替大弧
      int outerSegs = simplified ? 8 : 12;
      float outerStep = TAU / outerSegs;
      float outerArcSpan = outerStep * 0.74F;
      float outerHalfW = 0.088F * scale;
      float outerHalfT = 0.044F * scale;
      for (int i = 0; i < outerSegs; i++) {
         float startAng = outerSpin + i * outerStep - outerArcSpan * 0.5F;
         int bodyMat = ((i & 1) == 0) ? NightfallPresencePrimitives.MAT_OBSIDIAN : NightfallPresencePrimitives.MAT_ROYAL_GOLD_ARMOR;
         int edgeMat = NightfallPresencePrimitives.MAT_ANTIQUE_GOLD;
         verts += emitVerticalRingArc(
            bb, haloMat, outerR, outerHalfW, outerHalfT, startAng, outerArcSpan,
            simplified ? 1 : 2, bodyMat, edgeMat, formByte, alphaByte, (seedByte + i * 17) & 0xFF, pulseByte
         );
      }

      // 2. 反旋内符轮：8 段锻金内弧与 8 枚悬空棱晶节点
      int innerSegs = simplified ? 4 : 8;
      float innerStep = TAU / innerSegs;
      float innerArcSpan = innerStep * 0.68F;
      float innerHalfW = 0.046F * scale;
      float innerHalfT = 0.028F * scale;
      for (int i = 0; i < innerSegs; i++) {
         float midAng = innerSpin + i * innerStep;
         float startAng = midAng - innerArcSpan * 0.5F;
         verts += emitVerticalRingArc(
            bb, haloMat, innerR, innerHalfW, innerHalfT, startAng, innerArcSpan,
            1, NightfallPresencePrimitives.MAT_ANTIQUE_GOLD, NightfallPresencePrimitives.MAT_ROYAL_GOLD_ARMOR,
            formByte, alphaByte, (seedByte + 91 + i * 13) & 0xFF, pulseByte
         );
         if (!simplified) {
            float nodeAng = midAng + innerStep * 0.5F;
            this.workMat.set(haloMat)
               .rotateZ(nodeAng)
               .translate(0.0F, innerR, 0.0F);
            int gemMat = ((i & 1) == 0) ? NightfallPresencePrimitives.MAT_PURPLE_CRYSTAL : NightfallPresencePrimitives.MAT_GOLD_ORB;
            verts += this.primitives.emitFacetedCrystal(
               bb, this.workMat, 0.044F * scale, 0.115F * scale, 0.044F * scale,
               gemMat, 0.96F, 0.50F, alpha01, (seedByte + i * 29) & 0xFF, pulseByte
            );
         }
      }

      // 3. 第三层：30 度斜倾交错星轨副环（立体浑天仪层次，外径约为外轮 1.16 倍）
      float tiltedR = outerR * 1.16F;
      int tiltSegs = simplified ? 4 : 8;
      float tiltStep = TAU / tiltSegs;
      float tiltSpan = tiltStep * 0.56F;
      this.tiltedMat.set(haloMat)
         .rotateY(0.52F + outerSpin * 0.25F)
         .rotateX(0.32F);
      for (int i = 0; i < tiltSegs; i++) {
         float midAng = -outerSpin * 1.35F + i * tiltStep;
         verts += emitVerticalRingArc(
            bb, this.tiltedMat, tiltedR, 0.036F * scale, 0.024F * scale,
            midAng - tiltSpan * 0.5F, tiltSpan, 1,
            NightfallPresencePrimitives.MAT_ROYAL_GOLD_ARMOR, NightfallPresencePrimitives.MAT_ANTIQUE_GOLD,
            formByte, alphaByte, (seedByte + 157 + i * 19) & 0xFF, pulseByte
         );
         if (!simplified && (i & 1) == 0) {
            this.workMat.set(this.tiltedMat).rotateZ(midAng).translate(0.0F, tiltedR, 0.0F);
            verts += this.primitives.emitFacetedCrystal(
               bb, this.workMat, 0.046F * scale, 0.120F * scale, 0.046F * scale,
               NightfallPresencePrimitives.MAT_DUAL_PRISM_CORE, 0.98F, 0.50F, alpha01,
               (seedByte + 211 + i * 11) & 0xFF, pulseByte
            );
         }
      }

      // 4. 八方固定方位星芒巨棘（12 点钟三叉帝王龙冕直抵 5.1m+ 高空）
      for (int i = 0; i < 8; i++) {
         float ang = i * (TAU / 8.0F);
         boolean crown = (i == 0);
         boolean cardinal = (i & 1) == 0;
         if (simplified && !cardinal) {
            continue;
         }
         float spikeLen = (crown ? 0.96F : (cardinal ? 0.52F : 0.34F)) * scale;
         float spikeW = (crown ? 0.112F : (cardinal ? 0.068F : 0.046F)) * scale;
         int spikeMat = crown ? NightfallPresencePrimitives.MAT_ROYAL_GOLD_ARMOR
            : (cardinal ? NightfallPresencePrimitives.MAT_ANTIQUE_GOLD : NightfallPresencePrimitives.MAT_OBSIDIAN);

         this.workMat.set(haloMat).rotateZ(ang).translate(0.0F, outerR + outerHalfW * 0.50F, 0.0F);
         verts += this.primitives.emitBeveledBlade(
            bb, this.workMat, spikeW, spikeLen, spikeW * 0.56F,
            spikeMat, crown ? 0.98F : 0.82F, 0.50F, alpha01, 0, (seedByte + i * 31) & 0xFF, pulseByte
         );

         if (crown) {
            for (int side = -1; side <= 1; side += 2) {
               this.workMat.set(haloMat)
                  .translate(side * 0.21F * scale, outerR + outerHalfW * 0.25F, 0.0F)
                  .rotateZ(-side * 0.44F);
               verts += this.primitives.emitBeveledBlade(
                  bb, this.workMat, 0.062F * scale, 0.58F * scale, 0.040F * scale,
                  NightfallPresencePrimitives.MAT_ANTIQUE_GOLD, 0.90F, 0.50F, alpha01,
                  0, (seedByte + 141 + side * 7) & 0xFF, pulseByte
               );
            }
            this.workMat.set(haloMat).translate(0.0F, outerR + 0.08F * scale, 0.0F);
            verts += this.primitives.emitFacetedCrystal(
               bb, this.workMat, 0.105F * scale, 0.245F * scale, 0.095F * scale,
               NightfallPresencePrimitives.MAT_DUAL_PRISM_CORE, 0.99F, 0.50F, alpha01,
               (seedByte + 173) & 0xFF, pulseByte
            );
         } else if (cardinal && !simplified) {
            this.workMat.set(haloMat).rotateZ(ang).translate(0.0F, outerR, 0.0F);
            verts += this.primitives.emitFacetedCrystal(
               bb, this.workMat, 0.060F * scale, 0.145F * scale, 0.060F * scale,
               i == 4 ? NightfallPresencePrimitives.MAT_PURPLE_CRYSTAL : NightfallPresencePrimitives.MAT_GOLD_ORB,
               0.94F, 0.50F, alpha01, (seedByte + 199 + i * 11) & 0xFF, pulseByte
            );
         }
      }
      return verts;
   }

   /**
    * 发射一柄二态「浮空逆鳞神兵长刃」（局部 +Y 为刃长 0..1，+X 为外扬刀锋，UV0.y 沿刃长由 0.0 增至 1.0）。
    */
   int emitSovereignBlade(
      BufferBuilder bb,
      Matrix4f xform,
      float zBendSign,
      int bladeIndex,
      float alpha01,
      int seedByte,
      int pulseByte,
      boolean simplified
   ) {
      int verts = 0;
      int alphaByte = NightfallPresencePrimitives.toByte(alpha01);
      int formByte = 128;

      // 1. 根部浮空棱晶与锻金束颈护镡（使单柄神刃区别于简陋细刺或肥黑叶片）
      int rootGemMat = ((bladeIndex & 1) == 0)
         ? NightfallPresencePrimitives.MAT_GOLD_ORB
         : NightfallPresencePrimitives.MAT_PURPLE_CRYSTAL;
      this.workMat.set(xform).translate(0.0F, 0.035F, 0.0F);
      verts += this.primitives.emitFacetedCrystal(
         bb, this.workMat, 0.034F, 0.075F, 0.030F,
         rootGemMat, 0.94F, 0.50F, alpha01, (seedByte + 11) & 0xFF, pulseByte
      );

      // 锻金双翼护镡（近距绘制左右翼爪，远距简化为单块菱形护领）
      verts += this.primitives.emitBox(
         bb, xform, 0.0F, 0.135F, 0.0F, 0.076F, 0.022F, 0.032F,
         NightfallPresencePrimitives.MAT_ROYAL_GOLD_ARMOR, 148, formByte, alphaByte, 0, seedByte, pulseByte, 240
      );
      if (!simplified) {
         for (int s = -1; s <= 1; s += 2) {
            this.workMat.set(xform)
               .translate(s * 0.064F, 0.140F, 0.0F)
               .rotateZ(-s * 0.62F);
            verts += this.primitives.emitBeveledBlade(
               bb, this.workMat, 0.022F, 0.115F, 0.015F,
               NightfallPresencePrimitives.MAT_ANTIQUE_GOLD, 0.85F, 0.50F, alpha01,
               0, (seedByte + 29 + s * 7) & 0xFF, pulseByte
            );
         }
         // 刃腹嵌晶（位于护镡上方血槽中心，双面凸出可见）
         this.workMat.set(xform).translate(0.008F, 0.275F, -0.008F * zBendSign);
         verts += this.primitives.emitFacetedCrystal(
            bb, this.workMat, 0.032F, 0.095F, 0.044F,
            NightfallPresencePrimitives.MAT_DUAL_PRISM_CORE, 0.98F, 0.50F, alpha01,
            (seedByte + 47) & 0xFF, pulseByte
         );
      }

      // 2. 修长反曲八棱剑身（外侧双倒角为帝王鎏金锋刃，主腹为镜面黑曜血槽，内侧脊骨为锻金）
      int ringCount = SWORD_Y.length - 1;
      for (int i = 0; i < ringCount; i++) {
         float x = SWORD_X[i];
         float y = SWORD_Y[i];
         float z = SWORD_Z[i] * zBendSign;
         float wr = SWORD_WR[i];
         float wl = SWORD_WL[i];
         float t = SWORD_T[i];
         Vector3f[] r = this.bladeRings[i];
         xform.transformPosition(x + wr, y, z, r[0]);
         xform.transformPosition(x + wr * 0.72F, y, z + t * 0.55F, r[1]);
         xform.transformPosition(x + wr * 0.08F, y, z + t, r[2]);
         xform.transformPosition(x - wl * 0.68F, y, z + t * 0.52F, r[3]);
         xform.transformPosition(x - wl, y, z, r[4]);
         xform.transformPosition(x - wl * 0.68F, y, z - t * 0.52F, r[5]);
         xform.transformPosition(x + wr * 0.08F, y, z - t, r[6]);
         xform.transformPosition(x + wr * 0.72F, y, z - t * 0.55F, r[7]);
      }
      xform.transformPosition(SWORD_X[ringCount], 1.00F, SWORD_Z[ringCount] * zBendSign, this.tmpTip);
      xform.transformPosition(0.0F, 0.12F, 0.0F, this.tmpBase);

      int step = simplified ? 2 : 1;
      for (int k = 0; k < 8; k++) {
         int next = (k + 1) & 7;
         float u0 = k * 0.125F;
         float u1 = u0 + 0.125F;
         verts += emitFlatTri(
            bb, this.tmpBase, this.bladeRings[0][k], this.bladeRings[0][next],
            0.5F, 0.12F, u0, SWORD_Y[0], u1, SWORD_Y[0],
            NightfallPresencePrimitives.MAT_ROYAL_GOLD_ARMOR, 90, formByte, alphaByte, 0, seedByte, pulseByte, 210
         );
         for (int i = 0; i < ringCount; i += step) {
            int nextRow = Math.min(ringCount, i + step);
            boolean outerGoldEdge = (k == 0 || k == 7);
            boolean innerGoldSpine = (k == 3 || k == 4);
            int mat = outerGoldEdge ? NightfallPresencePrimitives.MAT_ANTIQUE_GOLD
               : (innerGoldSpine ? NightfallPresencePrimitives.MAT_ROYAL_GOLD_ARMOR : NightfallPresencePrimitives.MAT_OBSIDIAN);
            int em = outerGoldEdge ? (168 + i * 14) : (innerGoldSpine ? (116 + i * 12) : (78 + i * 16));
            int rim = outerGoldEdge ? 252 : (innerGoldSpine ? 236 : 204);
            float v0 = SWORD_Y[i];
            Vector3f a = this.bladeRings[i][k];
            Vector3f b = this.bladeRings[i][next];
            if (nextRow >= ringCount) {
               verts += emitFlatTri(
                  bb, a, this.tmpTip, b,
                  u0, v0, u0 + 0.0625F, 1.0F, u1, v0,
                  mat, Math.min(255, em + 24), formByte, alphaByte, 0, seedByte, pulseByte, rim
               );
            } else {
               verts += emitFlatQuad(
                  bb, a, this.bladeRings[nextRow][k], this.bladeRings[nextRow][next], b,
                  u0, v0, u1, SWORD_Y[nextRow],
                  mat, em, formByte, alphaByte, 0, seedByte, pulseByte, rim
               );
            }
         }
      }
      return verts;
   }

   /**
    * 发射一柄一态「悬浮镇魔黑曜剑碑」（不含暖金，局部 +Y 为刃长 0..1，UV0.y 0.0 -> 1.0）。
    */
   int emitSealObeliskSword(
      BufferBuilder bb,
      Matrix4f xform,
      float alpha01,
      int heatByte,
      int seedByte,
      int pulseByte,
      boolean simplified
   ) {
      int verts = 0;
      int alphaByte = NightfallPresencePrimitives.toByte(alpha01);
      int formByte = 0;

      // 寒铁锁环剑首与阶梯黑曜镇压剑格
      verts += this.primitives.emitBox(
         bb, xform, 0.0F, 0.055F, 0.0F, 0.044F, 0.055F, 0.036F,
         NightfallPresencePrimitives.MAT_COLD_IRON, 42, formByte, alphaByte, heatByte, seedByte, pulseByte, 224
      );
      verts += this.primitives.emitBox(
         bb, xform, 0.0F, 0.140F, 0.0F, 0.125F, 0.028F, 0.044F,
         NightfallPresencePrimitives.MAT_COLD_IRON, 56, formByte, alphaByte, heatByte, seedByte, pulseByte, 236
      );
      if (!simplified) {
         this.workMat.set(xform).translate(0.0F, 0.140F, 0.0F);
         verts += this.primitives.emitFacetedCrystal(
            bb, this.workMat, 0.038F, 0.072F, 0.054F,
            NightfallPresencePrimitives.MAT_VOID_BLOOD_CRYSTAL, 0.92F, 0.0F, alpha01,
            (seedByte + 61) & 0xFF, pulseByte
         );
      }

      // 八棱重剑碑身：中央双面嵌入渊血晶核符槽，两侧为寒铁刃口与暗黑曜厚脊
      int ringCount = OBELISK_Y.length - 1;
      for (int i = 0; i < ringCount; i++) {
         float y = OBELISK_Y[i];
         float w = OBELISK_W[i];
         float t = OBELISK_T[i];
         Vector3f[] r = this.bladeRings[i];
         xform.transformPosition(w, y, 0.0F, r[0]);
         xform.transformPosition(w * 0.64F, y, t * 0.72F, r[1]);
         xform.transformPosition(w * 0.18F, y, t, r[2]);
         xform.transformPosition(-w * 0.18F, y, t, r[3]);
         xform.transformPosition(-w * 0.64F, y, t * 0.72F, r[4]);
         xform.transformPosition(-w, y, 0.0F, r[5]);
         xform.transformPosition(-w * 0.24F, y, -t, r[6]);
         xform.transformPosition(w * 0.24F, y, -t, r[7]);
      }
      xform.transformPosition(0.0F, 1.00F, 0.0F, this.tmpTip);
      xform.transformPosition(0.0F, 0.12F, 0.0F, this.tmpBase);

      for (int k = 0; k < 8; k++) {
         int next = (k + 1) & 7;
         float u0 = k * 0.125F;
         float u1 = u0 + 0.125F;
         verts += emitFlatTri(
            bb, this.tmpBase, this.bladeRings[0][k], this.bladeRings[0][next],
            0.5F, 0.12F, u0, OBELISK_Y[0], u1, OBELISK_Y[0],
            NightfallPresencePrimitives.MAT_OBSIDIAN, 20, formByte, alphaByte, heatByte, seedByte, pulseByte, 160
         );
         for (int i = 0; i < ringCount; i++) {
            boolean runeChannel = (k == 2 || k == 6) && i >= 1 && i <= 3;
            boolean steelEdge = (k == 0 || k == 4 || k == 5 || k == 7);
            int mat = runeChannel ? NightfallPresencePrimitives.MAT_VOID_BLOOD_CRYSTAL
               : (steelEdge ? NightfallPresencePrimitives.MAT_COLD_IRON : NightfallPresencePrimitives.MAT_OBSIDIAN);
            int em = runeChannel ? 218 : (steelEdge ? (52 + i * 16) : (34 + i * 12));
            int rim = runeChannel ? 245 : (steelEdge ? 238 : 184);
            float v0 = OBELISK_Y[i];
            Vector3f a = this.bladeRings[i][k];
            Vector3f b = this.bladeRings[i][next];
            if (i + 1 >= ringCount) {
               verts += emitFlatTri(
                  bb, a, this.tmpTip, b,
                  u0, v0, u0 + 0.0625F, 1.0F, u1, v0,
                  NightfallPresencePrimitives.MAT_COLD_IRON, 142, formByte, alphaByte, heatByte, seedByte, pulseByte, 246
               );
            } else {
               verts += emitFlatQuad(
                  bb, a, this.bladeRings[i + 1][k], this.bladeRings[i + 1][next], b,
                  u0, v0, u1, OBELISK_Y[i + 1],
                  mat, em, formByte, alphaByte, heatByte, seedByte, pulseByte, rim
               );
            }
         }
      }
      return verts;
   }

   // ─── 半透明神性层（nf_presence_sacred, POSITION_COLOR_TEX）发射工具 ───

   /** 发射中心立式双龙神光轮面（局部 XY 平面，UV ∈ [-1,1]^2）。 */
   int emitSacredHaloDisc(
      BufferBuilder bb, Matrix4f xform, float radius, int formByte, int accentByte, float alpha01
   ) {
      return emitSacredDiscWithMode(bb, xform, radius, SACRED_HALO, formByte, accentByte, alpha01);
   }

   /** 发射三态黑蚀日外溢日冕光盘（{@code vSacredMode = 5}，局部 XY 平面，UV ∈ [-1,1]^2）。 */
   int emitSacredEclipseCoronaDisc(
      BufferBuilder bb, Matrix4f xform, float radius, int accentByte, float alpha01
   ) {
      return emitSacredDiscWithMode(bb, xform, radius, SACRED_ECLIPSE_CORONA, 255, accentByte, alpha01);
   }

   /** 发射三态大倾角三维引力吸积星环光盘（{@code vSacredMode = 6}，局部 XZ 平面，UV ∈ [-1,1]^2）。 */
   int emitSacredAccretionRingDisc(
      BufferBuilder bb, Matrix4f xform, float radius, int accentByte, float alpha01
   ) {
      xform.transformPosition(-radius, 0.0F, -radius, this.tmpA);
      xform.transformPosition(radius, 0.0F, -radius, this.tmpB);
      xform.transformPosition(radius, 0.0F, radius, this.tmpC);
      xform.transformPosition(-radius, 0.0F, radius, this.tmpD);
      return emitSacredQuad(
         bb, this.tmpA, this.tmpB, this.tmpC, this.tmpD,
         -1.0F, -1.0F, 1.0F, 1.0F,
         SACRED_ACCRETION_RING, 255, accentByte, NightfallPresencePrimitives.toByte(alpha01)
      );
   }

   private int emitSacredDiscWithMode(
      BufferBuilder bb, Matrix4f xform, float radius, int mode, int formByte, int accentByte, float alpha01
   ) {
      xform.transformPosition(-radius, -radius, 0.0F, this.tmpA);
      xform.transformPosition(radius, -radius, 0.0F, this.tmpB);
      xform.transformPosition(radius, radius, 0.0F, this.tmpC);
      xform.transformPosition(-radius, radius, 0.0F, this.tmpD);
      return emitSacredQuad(
         bb, this.tmpA, this.tmpB, this.tmpC, this.tmpD,
         -1.0F, -1.0F, 1.0F, 1.0F,
         mode, formByte, accentByte, NightfallPresencePrimitives.toByte(alpha01)
      );
   }

   /** 发射附着于浮空神刃的半透明灵光羽幕（局部 +Y 沿刃长，UV.x ∈ [-1,1], UV.y ∈ [-1,1]）。 */
   int emitSacredWingVeil(
      BufferBuilder bb,
      Matrix4f xform,
      float halfWidth,
      float startY,
      float endY,
      float zOffset,
      int formByte,
      int accentByte,
      float alpha01
   ) {
      float midY = Mth.lerp(0.55F, startY, endY);
      float tipX = 0.092F;
      float midX = 0.036F;
      int alphaByte = NightfallPresencePrimitives.toByte(alpha01);
      int verts = 0;

      // 下段：根部至中腹外扩
      xform.transformPosition(-halfWidth * 0.65F, startY, zOffset, this.tmpA);
      xform.transformPosition(halfWidth * 0.78F, startY, zOffset, this.tmpB);
      xform.transformPosition(midX + halfWidth * 1.12F, midY, zOffset * 1.1F, this.tmpC);
      xform.transformPosition(midX - halfWidth * 0.88F, midY, zOffset * 1.1F, this.tmpD);
      verts += emitSacredQuad(bb, this.tmpA, this.tmpB, this.tmpC, this.tmpD,
         -1.0F, -1.0F, 1.0F, 0.08F, SACRED_WING_VEIL, formByte, accentByte, alphaByte);

      // 上段：中腹至锋尖收拢
      xform.transformPosition(midX - halfWidth * 0.88F, midY, zOffset * 1.1F, this.tmpA);
      xform.transformPosition(midX + halfWidth * 1.12F, midY, zOffset * 1.1F, this.tmpB);
      xform.transformPosition(tipX + halfWidth * 0.34F, endY, zOffset * 1.3F, this.tmpC);
      xform.transformPosition(tipX - halfWidth * 0.28F, endY, zOffset * 1.3F, this.tmpD);
      verts += emitSacredQuad(bb, this.tmpA, this.tmpB, this.tmpC, this.tmpD,
         -1.0F, 0.08F, 1.0F, 1.0F, SACRED_WING_VEIL, formByte, accentByte, alphaByte);
      return verts;
   }

   /** 发射交叉双面垂直升腾光柱（世界水平朝向，UV ∈ [-1,1]^2）。 */
   int emitSacredPillar(
      BufferBuilder bb,
      float cx, float yBottom, float yTop, float cz,
      float halfWidth, float yawRad,
      int formByte, int accentByte, float alpha01
   ) {
      if (yTop - yBottom < 0.05F) {
         return 0;
      }
      int alphaByte = NightfallPresencePrimitives.toByte(alpha01);
      int verts = 0;
      for (int p = 0; p < 2; p++) {
         float ang = yawRad + p * Mth.HALF_PI;
         float dx = Mth.cos(ang) * halfWidth;
         float dz = Mth.sin(ang) * halfWidth;
         this.tmpA.set(cx - dx, yBottom, cz - dz);
         this.tmpB.set(cx + dx, yBottom, cz + dz);
         this.tmpC.set(cx + dx, yTop, cz + dz);
         this.tmpD.set(cx - dx, yTop, cz - dz);
         verts += emitSacredQuad(
            bb, this.tmpA, this.tmpB, this.tmpC, this.tmpD,
            -1.0F, -1.0F, 1.0F, 1.0F,
            SACRED_PILLAR, formByte, accentByte, alphaByte
         );
      }
      return verts;
   }

   /** 发射正交十字双面弯曲古篆飘带（消除侧视单面纸片细线，UV.x ∈ [0,1]，UV.y ∈ [-1,1]）。 */
   int emitSacredRibbonStrip(
      BufferBuilder bb,
      Vector3f[] spinePts,
      Vector3f[] halfWidthVecs,
      int pointCount,
      int formByte,
      int accentByte,
      float alpha01
   ) {
      if (pointCount < 2) {
         return 0;
      }
      int alphaByte = NightfallPresencePrimitives.toByte(alpha01);
      int verts = 0;
      float inv = 1.0F / (pointCount - 1);
      for (int i = 0; i < pointCount - 1; i++) {
         float u0 = i * inv;
         float u1 = (i + 1) * inv;
         // 平面 A：沿原始展宽方向
         this.tmpA.set(spinePts[i]).sub(halfWidthVecs[i]);
         this.tmpB.set(spinePts[i]).add(halfWidthVecs[i]);
         this.tmpC.set(spinePts[i + 1]).add(halfWidthVecs[i + 1]);
         this.tmpD.set(spinePts[i + 1]).sub(halfWidthVecs[i + 1]);
         verts += emitSacredQuad(
            bb, this.tmpA, this.tmpD, this.tmpC, this.tmpB,
            u0, -1.0F, u1, 1.0F,
            SACRED_RUNE_RIBBON, formByte, accentByte, alphaByte
         );

         // 平面 B：沿切线与原始展宽向量叉积正交展开，保证侧视仍有立体绸带宽度
         this.tmpE1.set(spinePts[i + 1]).sub(spinePts[i]);
         float hw0 = halfWidthVecs[i].length();
         float hw1 = halfWidthVecs[i + 1].length();
         this.tmpNorm.set(this.tmpE1).cross(halfWidthVecs[i]);
         float nLen2 = this.tmpNorm.lengthSquared();
         if (nLen2 > 1.0E-8F) {
            this.tmpNorm.mul(1.0F / Mth.sqrt(nLen2));
            this.tmpE2.set(this.tmpNorm).mul(hw0 * 0.85F);
            this.tmpA.set(spinePts[i]).sub(this.tmpE2);
            this.tmpB.set(spinePts[i]).add(this.tmpE2);
            this.tmpE2.set(this.tmpNorm).mul(hw1 * 0.85F);
            this.tmpC.set(spinePts[i + 1]).add(this.tmpE2);
            this.tmpD.set(spinePts[i + 1]).sub(this.tmpE2);
            verts += emitSacredQuad(
               bb, this.tmpA, this.tmpD, this.tmpC, this.tmpB,
               u0, -1.0F, u1, 1.0F,
               SACRED_RUNE_RIBBON, formByte, accentByte, alphaByte
            );
         }
      }
      return verts;
   }

   /**
    * 发射一条正交十字双面锯齿分叉雷电结界弧（{@code vSacredMode = 4}，UV.x ∈ [0,1]，UV.y ∈ [-1,1]）。
    */
   int emitSacredLightningArc(
      BufferBuilder bb,
      Vector3f start,
      Vector3f end,
      float halfWidth,
      float jitterAmp,
      float timeSec,
      int seed,
      int segments,
      int formByte,
      int accentByte,
      float alpha01
   ) {
      int segs = Math.max(3, Math.min(this.arcPts.length - 1, segments));
      this.tmpE1.set(end).sub(start);
      float len = this.tmpE1.length();
      if (len < 0.08F) {
         return 0;
      }
      this.tmpE1.mul(1.0F / len);
      // 构造与弧线方向正交的两个展宽基向量，供十字双面片与中段锯齿抖动共用。
      if (Math.abs(this.tmpE1.y) < 0.90F) {
         this.tmpSideA.set(this.tmpE1.z, 0.0F, -this.tmpE1.x).normalize();
      } else {
         this.tmpSideA.set(1.0F, 0.0F, 0.0F);
      }
      this.tmpSideB.set(this.tmpE1).cross(this.tmpSideA).normalize();

      // 高频跳变时钟阶梯使雷弧呈现真实的闪动跳格感。
      float stepClock = (float)Math.floor(timeSec * 14.0F) * 1.73F + seed * 0.618F;
      for (int i = 0; i <= segs; i++) {
         float u = i / (float)segs;
         this.arcPts[i].set(start).lerp(end, u);
         if (i > 0 && i < segs) {
            float env = Mth.sin(u * Mth.PI);
            float jA = Mth.sin(stepClock + i * 3.71F + seed) * 0.68F
               + Mth.cos(stepClock * 1.63F - i * 5.13F) * 0.32F;
            float jB = Mth.cos(stepClock * 1.19F + i * 4.37F - seed * 0.5F) * 0.68F
               + Mth.sin(stepClock * 1.91F + i * 2.89F) * 0.32F;
            this.arcPts[i]
               .fma(jA * jitterAmp * env, this.tmpSideA)
               .fma(jB * jitterAmp * env, this.tmpSideB);
         }
      }

      int alphaByte = NightfallPresencePrimitives.toByte(alpha01);
      int verts = 0;
      float inv = 1.0F / segs;
      for (int i = 0; i < segs; i++) {
         float u0 = i * inv;
         float u1 = (i + 1) * inv;
         float w0 = halfWidth * (0.72F + 0.42F * Mth.sin(u0 * Mth.PI));
         float w1 = halfWidth * (0.72F + 0.42F * Mth.sin(u1 * Mth.PI));

         // 平面 A
         this.tmpA.set(this.arcPts[i]).fma(-w0, this.tmpSideA);
         this.tmpB.set(this.arcPts[i]).fma(w0, this.tmpSideA);
         this.tmpC.set(this.arcPts[i + 1]).fma(w1, this.tmpSideA);
         this.tmpD.set(this.arcPts[i + 1]).fma(-w1, this.tmpSideA);
         verts += emitSacredQuad(
            bb, this.tmpA, this.tmpD, this.tmpC, this.tmpB,
            u0, -1.0F, u1, 1.0F, SACRED_LIGHTNING_ARC, formByte, accentByte, alphaByte
         );

         // 平面 B（与平面 A 正交，保证任意相机视角均有完整电弧宽度）
         this.tmpA.set(this.arcPts[i]).fma(-w0, this.tmpSideB);
         this.tmpB.set(this.arcPts[i]).fma(w0, this.tmpSideB);
         this.tmpC.set(this.arcPts[i + 1]).fma(w1, this.tmpSideB);
         this.tmpD.set(this.arcPts[i + 1]).fma(-w1, this.tmpSideB);
         verts += emitSacredQuad(
            bb, this.tmpA, this.tmpD, this.tmpC, this.tmpB,
            u0, -1.0F, u1, 1.0F, SACRED_LIGHTNING_ARC, formByte, accentByte, alphaByte
         );
      }
      return verts;
   }

   private static int emitSacredQuad(
      BufferBuilder bb,
      Vector3f a, Vector3f b, Vector3f c, Vector3f d,
      float u0, float v0, float u1, float v1,
      int mode, int formByte, int accentByte, int alphaByte
   ) {
      bb.vertex(a.x, a.y, a.z).color(mode, formByte, accentByte, alphaByte).uv(u0, v0).endVertex();
      bb.vertex(b.x, b.y, b.z).color(mode, formByte, accentByte, alphaByte).uv(u1, v0).endVertex();
      bb.vertex(c.x, c.y, c.z).color(mode, formByte, accentByte, alphaByte).uv(u1, v1).endVertex();

      bb.vertex(a.x, a.y, a.z).color(mode, formByte, accentByte, alphaByte).uv(u0, v0).endVertex();
      bb.vertex(c.x, c.y, c.z).color(mode, formByte, accentByte, alphaByte).uv(u1, v1).endVertex();
      bb.vertex(d.x, d.y, d.z).color(mode, formByte, accentByte, alphaByte).uv(u0, v1).endVertex();
      return 6;
   }

   /** 在局部 XY 平面构建闭合六角倒角弧段（用于立式天轮内外圈）。 */
   private int emitVerticalRingArc(
      BufferBuilder bb,
      Matrix4f xform,
      float midR,
      float halfW,
      float halfT,
      float startAng,
      float spanAng,
      int segs,
      int bodyMat,
      int rimMat,
      int formByte,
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
         float tap0 = 0.84F + 0.16F * Mth.sin(u0 * Mth.PI);
         float tap1 = 0.84F + 0.16F * Mth.sin(u1 * Mth.PI);
         // 0 弧度对齐 +Y（12 点钟）
         float xDir0 = -Mth.sin(a0), yDir0 = Mth.cos(a0);
         float xDir1 = -Mth.sin(a1), yDir1 = Mth.cos(a1);
         for (int k = 0; k < 6; k++) {
            float r0 = midR + sr[k] * halfW * tap0;
            float z0 = sz[k] * halfT * tap0;
            float r1 = midR + sr[k] * halfW * tap1;
            float z1 = sz[k] * halfT * tap1;
            xform.transformPosition(xDir0 * r0, yDir0 * r0, z0, this.arcRingsA[k][0]);
            xform.transformPosition(xDir1 * r1, yDir1 * r1, z1, this.arcRingsB[k][0]);
         }
         for (int k = 0; k < 6; k++) {
            int kn = (k + 1) % 6;
            boolean highlight = (k == 0 || k == 5 || k == 2 || k == 3);
            int mat = highlight ? rimMat : bodyMat;
            int em = highlight ? 175 : 108;
            int rim = highlight ? 248 : 206;
            verts += emitFlatQuad(
               bb, this.arcRingsA[k][0], this.arcRingsB[k][0], this.arcRingsB[kn][0], this.arcRingsA[kn][0],
               u0, k / 6.0F, u1, (k + 1) / 6.0F,
               mat, em, formByte, alphaByte, 0, seedByte, pulseByte, rim
            );
         }
         if (s == 0) {
            xform.transformPosition(xDir0 * midR, yDir0 * midR, 0.0F, this.tmpBase);
            for (int k = 0; k < 6; k++) {
               int kn = (k + 1) % 6;
               verts += emitFlatTri(
                  bb, this.tmpBase, this.arcRingsA[k][0], this.arcRingsA[kn][0],
                  0.5F, 0.5F, 0.0F, 0.0F, 1.0F, 0.0F,
                  rimMat, 165, formByte, alphaByte, 0, seedByte, pulseByte, 232
               );
            }
         }
         if (s == segs - 1) {
            xform.transformPosition(xDir1 * midR, yDir1 * midR, 0.0F, this.tmpTip);
            for (int k = 0; k < 6; k++) {
               int kn = (k + 1) % 6;
               verts += emitFlatTri(
                  bb, this.tmpTip, this.arcRingsB[kn][0], this.arcRingsB[k][0],
                  0.5F, 0.5F, 1.0F, 1.0F, 0.0F, 1.0F,
                  rimMat, 165, formByte, alphaByte, 0, seedByte, pulseByte, 232
               );
            }
         }
      }
      return verts;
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
