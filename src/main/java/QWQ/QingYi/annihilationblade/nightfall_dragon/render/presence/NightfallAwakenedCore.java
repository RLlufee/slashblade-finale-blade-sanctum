package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 二态背心悬浮菱框龙印核。
 * <p>
 * 由四片浮空黑曜帝金菱甲、反向慢旋的帝金四棱晶笼与中央双色琉璃龙心组成，局部 -Z 朝向背后。
 */
@OnlyIn(Dist.CLIENT)
final class NightfallAwakenedCore {
   private static final int ROCK = NightfallPresencePrimitives.MAT_OBSIDIAN;
   private static final int ARMOR_GOLD = NightfallPresencePrimitives.MAT_ROYAL_GOLD_ARMOR;
   private static final int GOLD = NightfallPresencePrimitives.MAT_ANTIQUE_GOLD;
   private static final int PRISM = NightfallPresencePrimitives.MAT_DUAL_PRISM_CORE;
   private static final int HEART = 8;
   private static final float CRYSTAL_Z = -0.056F;

   // 四向菱甲沿局部 +Y 展开，根部内收并在顶端收尖为星芒角锋。
   private static final float[] HEIGHT = {0.0F, 0.016F, 0.048F, 0.096F, 0.146F};
   private static final float[] WIDTH = {0.056F, 0.084F, 0.104F, 0.064F, 0.026F};
   private static final float[] DEPTH = {0.016F, 0.024F, 0.034F, 0.034F, 0.020F};
   private static final float[] RECESS = {0.0F, 0.002F, 0.002F, -0.006F, -0.024F};
   private static final float[] CAGE_R = {0.022F, 0.072F, 0.096F, 0.078F, 0.022F};
   private static final float[] CAGE_Y = {-0.128F, -0.076F, -0.004F, 0.064F, 0.126F};
   private static final float[] CAGE_W = {0.007F, 0.009F, 0.006F, 0.008F, 0.007F};

   private final Matrix4f part = new Matrix4f();
   private final Vector3f[][] rings = new Vector3f[5][8];
   private final Vector3f tip = new Vector3f();
   private final Vector3f base = new Vector3f();
   private final Vector3f normal = new Vector3f();
   private final Vector3f edge = new Vector3f();
   private int alpha;
   private int seed;
   private int pulse;

   NightfallAwakenedCore() {
      for (Vector3f[] ring : this.rings) {
         for (int k = 0; k < ring.length; k++) {
            ring[k] = new Vector3f();
         }
      }
   }

   int append(BufferBuilder bb, Matrix4f core, float size, float time, float combat, float opacity, int seedByte) {
      this.alpha = NightfallPresencePrimitives.toByte(opacity);
      this.pulse = NightfallPresencePrimitives.toByte(combat);
      float phase = seedByte * (Mth.TWO_PI / 256.0F);
      float breath = Mth.sin(time * 1.8F + phase);
      float open = 0.136F + 0.034F * combat + 0.005F * breath;
      int count = 0;

      // 四向黑曜帝金菱甲浮空外张，无连接支杆。
      for (int i = 0; i < 4; i++) {
         boolean horizontal = (i & 1) != 0;
         float tilt = 0.12F + combat * 0.28F + 0.042F * Mth.sin(1.8F * time + phase + i * 0.68F);
         this.part.set(core).scale(size).rotateZ(-i * Mth.HALF_PI)
            .translate(0.0F, open, 0.008F).rotateX(-tilt);
         this.seed = (seedByte + i * 47) & 255;
         count += this.petal(bb, horizontal);
      }

      // 外层帝金四棱晶笼
      this.seed = seedByte;
      this.part.set(core).scale(size).translate(0.0F, 0.0F, CRYSTAL_Z).rotateX(0.15F).rotateY(time * 1.45F + phase);
      for (int i = 0; i < 4; i++) {
         count += this.cageRib(bb);
         this.part.rotateY(Mth.HALF_PI);
      }

      // 内层反旋双色龙心晶
      this.part.set(core).scale(size).translate(0.0F, 0.0F, CRYSTAL_Z)
         .rotateX(-0.14F).rotateY(-time * 1.95F - phase).rotateZ(0.08F);
      count += this.heart(bb, breath);
      return count;
   }

   private int petal(BufferBuilder bb, boolean horizontal) {
      float stretch = horizontal ? 0.96F : 1.18F;
      for (int i = 0; i < HEIGHT.length; i++) {
         Vector3f[] ring = this.rings[i];
         float y = HEIGHT[i] * stretch;
         float w = WIDTH[i];
         float z = RECESS[i];
         float t = DEPTH[i];
         // XZ 截面从 +X 向 +Z 递进，与 +Y 轴连面后得到朝外法线。
         ring[0].set(w, y, z);
         ring[1].set(w * 0.78F, y, z + 0.65F * t);
         ring[2].set(0.0F, y, z + 0.88F * t);
         ring[3].set(-w * 0.78F, y, z + 0.65F * t);
         ring[4].set(-w, y, z);
         ring[5].set(-w * 0.78F, y, z - 0.60F * t);
         ring[6].set(0.0F, y, z - t);
         ring[7].set(w * 0.78F, y, z - 0.60F * t);
         for (int k = 0; k < 8; k++) {
            this.part.transformPosition(ring[k]);
         }
      }
      this.part.transformPosition(0.0F, 0.190F * stretch, -0.044F, this.tip);
      this.part.transformPosition(0.0F, -0.004F, 0.0F, this.base);

      int count = 0;
      for (int k = 0; k < 8; k++) {
         int j = (k + 1) & 7;
         count += this.tri(bb, this.base, this.rings[0][k], this.rings[0][j], GOLD, 192);
         for (int i = 0; i < HEIGHT.length - 1; i++) {
            boolean goldBevel = (i == 0) || (k == 0 || k == 4 || k == 7);
            boolean spineGold = (k == 2 || k == 6) && i >= 2;
            int mat = goldBevel ? GOLD : (spineGold ? ARMOR_GOLD : ROCK);
            int em = goldBevel ? 210 : (spineGold ? 155 : 42);
            count += this.panel(bb, i, k, j, mat, em);
         }
         count += this.tri(bb, this.rings[4][k], this.tip, this.rings[4][j],
            (k == 0 || k == 4 || k == 7) ? GOLD : ARMOR_GOLD, 185);
      }
      return count;
   }

   private int cageRib(BufferBuilder bb) {
      for (int i = 0; i < CAGE_R.length; i++) {
         float x = CAGE_R[i];
         float y = CAGE_Y[i];
         float r = CAGE_W[i];
         Vector3f[] ring = this.rings[i];
         this.part.transformPosition(x + r, y, 0.0F, ring[0]);
         this.part.transformPosition(x, y, r, ring[1]);
         this.part.transformPosition(x - r, y, 0.0F, ring[2]);
         this.part.transformPosition(x, y, -r, ring[3]);
      }
      this.part.transformPosition(0.010F, -0.132F, 0.0F, this.base);
      this.part.transformPosition(0.010F, 0.132F, 0.0F, this.tip);
      return this.closeRings(bb, 4, 5, GOLD, 224);
   }

   private int heart(BufferBuilder bb, float breath) {
      float r = 0.062F + 0.003F * breath;
      for (int k = 0; k < 6; k++) {
         float angle = k * (Mth.TWO_PI / 6.0F);
         float x = r * Mth.cos(angle);
         float z = r * Mth.sin(angle);
         this.part.transformPosition(x * 0.78F, -0.040F, z * 0.78F, this.rings[0][k]);
         this.part.transformPosition(x, 0.008F, z, this.rings[1][k]);
         this.part.transformPosition(x * 0.74F, 0.052F, z * 0.74F, this.rings[2][k]);
      }
      this.part.transformPosition(0.0F, -0.102F, 0.0F, this.base);
      this.part.transformPosition(0.0F, 0.104F, 0.0F, this.tip);
      int count = 0;
      for (int k = 0; k < 6; k++) {
         int j = (k + 1) % 6;
         int mat = ((k & 1) == 0) ? PRISM : HEART;
         count += this.tri(bb, this.base, this.rings[0][k], this.rings[0][j], mat, 242);
         for (int i = 0; i < 2; i++) {
            count += this.panel(bb, i, k, j, mat, 242);
         }
         count += this.tri(bb, this.rings[2][k], this.tip, this.rings[2][j], mat, 246);
      }
      return count;
   }

   private int closeRings(BufferBuilder bb, int sides, int rows, int mat, int emission) {
      int count = 0;
      for (int k = 0; k < sides; k++) {
         int j = (k + 1) % sides;
         count += this.tri(bb, this.base, this.rings[0][k], this.rings[0][j], mat, emission);
         for (int i = 0; i < rows - 1; i++) {
            count += this.panel(bb, i, k, j, mat, emission);
         }
         count += this.tri(bb, this.rings[rows - 1][k], this.tip, this.rings[rows - 1][j], mat, emission);
      }
      return count;
   }

   private int panel(BufferBuilder bb, int i, int k, int j, int mat, int emission) {
      Vector3f a = this.rings[i][k];
      Vector3f b = this.rings[i + 1][k];
      Vector3f c = this.rings[i + 1][j];
      Vector3f d = this.rings[i][j];
      return this.tri(bb, a, b, c, mat, emission) + this.tri(bb, a, c, d, mat, emission);
   }

   private int tri(BufferBuilder bb, Vector3f a, Vector3f b, Vector3f c, int mat, int emission) {
      this.normal.set(b).sub(a).cross(this.edge.set(c).sub(a));
      float l2 = this.normal.lengthSquared();
      if (l2 > 1.0E-22F) {
         this.normal.mul(1.0F / Mth.sqrt(l2));
      } else {
         this.normal.set(0.0F, 0.0F, -1.0F);
      }
      int rim = (mat == GOLD || mat == ARMOR_GOLD) ? 248 : 204;
      NightfallPresencePrimitives.putVertex(bb, a, this.normal, 0.0F, 0.0F, mat, emission, 128, this.alpha, 0, this.seed, this.pulse, rim);
      NightfallPresencePrimitives.putVertex(bb, b, this.normal, 0.5F, 1.0F, mat, emission, 128, this.alpha, 0, this.seed, this.pulse, rim);
      NightfallPresencePrimitives.putVertex(bb, c, this.normal, 1.0F, 0.0F, mat, emission, 128, this.alpha, 0, this.seed, this.pulse, rim);
      return 3;
   }
}
