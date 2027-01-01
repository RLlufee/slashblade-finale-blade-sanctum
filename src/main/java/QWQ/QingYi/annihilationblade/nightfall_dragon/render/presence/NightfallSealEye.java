package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence.NightfallPresencePrimitives.*;

/** 菱形锁扣的背板、眉甲、内眶和晶状体共用闭合截面，局部 -Z 朝向背后。 */
final class NightfallSealEye {
   private static final int STEPS = 32;
   private static final int IRIS = 5;
   private static final int PUPIL = 6;
   private static final int[] MATERIAL = {
      MAT_OBSIDIAN, MAT_COLD_IRON, MAT_OBSIDIAN, MAT_COLD_IRON, MAT_OBSIDIAN, MAT_COLD_IRON,
      MAT_OBSIDIAN, IRIS, IRIS, IRIS
   };
   private static final int[] RIM = {114, 238, 144, 245, 155, 232, 102, 165, 192, 230};
   private static final float[] RADIAL = {0, 0, 0, 0, 0, 0, 0, 1.0F, 0.71F, 0.29F, 0.0F};
   private final Vector3f[][] contour = new Vector3f[MATERIAL.length + 1][STEPS];
   private final Vector3f normal = new Vector3f();
   private final Vector3f edge = new Vector3f();
   private final Vector3f front = new Vector3f();
   private final Vector3f back = new Vector3f();
   private final float[] dx = new float[STEPS];
   private final float[] dy = new float[STEPS];

   NightfallSealEye() {
      for (int i = 0; i < STEPS; i++) {
         float angle = i * (2.0F * Mth.PI / STEPS);
         this.dx[i] = Mth.sin(angle);
         this.dy[i] = Mth.cos(angle);
         for (Vector3f[] row : this.contour) {
            row[i] = new Vector3f();
         }
      }
   }

   int emit(BufferBuilder bb, Matrix4f mat, boolean simplified, float alpha, int heat, int seed, int pulse,
            float opening, float focus, float gazeX, float gazeY, float breath, float hurt) {
      int stride = simplified ? 2 : 1;
      int opacity = toByte(alpha);
      float irisW = (0.054F + 0.009F * focus) * (0.065F + 0.935F * opening);
      float irisH = (0.085F + 0.006F * focus) * (0.71F + 0.29F * opening);
      float pupilW = (0.0165F - 0.0075F * focus + 0.0014F * breath) * (0.065F + 0.935F * opening);
      float px = gazeX * opening;
      float py = gazeY * opening;
      float dome = 0.025F * opening;
      float z = -0.044F - dome;
      mat.transformPosition(px, py, z - 0.003F, this.front);
      mat.transformPosition(0.0F, 0.0F, 0.052F, this.back);
      int impact = toByte(hurt);
      int irisLight = toByte(opening * (0.79F + 0.08F * breath + 0.13F * focus));
      for (int i = 0; i < STEPS; i += stride) {
         float x = this.dx[i], y = this.dy[i];
         float ridge = 1.0F / (Math.abs(x) + Math.abs(y));
         float ox = x * 0.146F * ridge;
         float oy = y * 0.169F * ridge;
         float facet = ((i & 3) == 0) ? 0.005F : 0.0F;
         mat.transformPosition(ox * 0.82F, oy * 0.82F, 0.036F, this.contour[0][i]);
         mat.transformPosition(ox, oy, -0.012F, this.contour[1][i]);
         mat.transformPosition(ox * 0.91F, oy * 0.91F, -0.032F - facet, this.contour[2][i]);
         mat.transformPosition(ox * 0.85F, oy * 0.85F, -0.035F, this.contour[3][i]);
         mat.transformPosition(ox * 0.81F, oy * 0.81F, -0.046F, this.contour[4][i]);
         float slit = x * (1.0F - 0.41F * y * y);
         mat.transformPosition(slit * 0.078F, y * 0.112F, -0.062F - facet, this.contour[5][i]);
         mat.transformPosition(slit * 0.071F, y * 0.101F, -0.052F, this.contour[6][i]);
         // 虹膜与瞳孔共用观察中心，避免偏视时尖端两侧的放射线交叉。
         float ix = px + slit * irisW;
         float iy = py + y * irisH;
         float qx = px + x * Math.abs(x) * pupilW;
         float qy = py + y * irisH * 0.76F;
         mat.transformPosition(ix, iy, -0.041F, this.contour[7][i]);
         mat.transformPosition(Mth.lerp(0.71F, qx, ix), Mth.lerp(0.71F, qy, iy), -0.043F - dome * 0.50F, this.contour[8][i]);
         mat.transformPosition(Mth.lerp(0.29F, qx, ix), Mth.lerp(0.29F, qy, iy), -0.044F - dome * 0.91F, this.contour[9][i]);
         mat.transformPosition(qx, qy, z, this.contour[10][i]);
      }
      int verts = 0;
      for (int i = 0; i < STEPS; i += stride) {
         int j = (i + stride) % STEPS;
         float u = (float)i / STEPS;
         float u1 = (float)(i + stride) / STEPS;
         for (int row = 0; row < MATERIAL.length; row++) {
            int material = MATERIAL[row];
            if (row == 3 && ((i + stride) & 7) < 2 * stride) {
               material = ((i & 8) == 0) ? MAT_VOID_BLOOD_CRYSTAL : MAT_PURPLE_CRYSTAL;
            }
            int accent = material == IRIS ? impact : RIM[row];
            int em = material == IRIS ? irisLight : (row == 3 ? 128 : 24);
            float v0 = material == IRIS ? RADIAL[row] : 0.0F;
            float v1 = material == IRIS ? RADIAL[row + 1] : 1.0F;
            Vector3f a = this.contour[row][i], b = this.contour[row][j];
            Vector3f c = this.contour[row + 1][j], d = this.contour[row + 1][i];
            tri(bb, a, b, c, u, v0, u1, v0, u1, v1, material, em, opacity, heat, seed, pulse, accent);
            tri(bb, a, c, d, u, v0, u1, v1, u, v1, material, em, opacity, heat, seed, pulse, accent);
            verts += 6;
         }
         tri(bb, this.back, this.contour[0][j], this.contour[0][i], 0.5F, 0.5F, u1, 1, u, 1,
            MAT_OBSIDIAN, 0, opacity, heat, seed, pulse, 105);
         tri(bb, this.front, this.contour[10][i], this.contour[10][j], 0.5F, 0.5F, u, 0, u1, 0,
            PUPIL, 0, opacity, 0, seed, pulse, 0);
         verts += 6;
      }
      return verts;
   }

   private void tri(BufferBuilder bb, Vector3f a, Vector3f b, Vector3f c,
                    float u0, float v0, float u1, float v1, float u2, float v2,
                    int mat, int em, int alpha, int heat, int seed, int pulse, int rim) {
      this.normal.set(b).sub(a).cross(this.edge.set(c).sub(a));
      float areaSq = this.normal.lengthSquared();
      if (areaSq > 1.0E-22F) {
         this.normal.mul(1.0F / Mth.sqrt(areaSq));
      } else {
         this.normal.set(0.0F, 0.0F, -1.0F);
      }
      putVertex(bb, a, this.normal, u0, v0, mat, em, 0, alpha, heat, seed, pulse, rim);
      putVertex(bb, b, this.normal, u1, v1, mat, em, 0, alpha, heat, seed, pulse, rim);
      putVertex(bb, c, this.normal, u2, v2, mat, em, 0, alpha, heat, seed, pulse, rim);
   }
}
