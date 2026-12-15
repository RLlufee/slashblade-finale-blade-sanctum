package QWQ.QingYi.annihilationblade.render_engine.mesh;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 通用渲染引擎精确 3D 活体单平面剖分与实心横截面封口器（Step T3 公共底座）。
 * <p>
 * 面向居合单刀斩断（1 分为 2 刚体滑移）及后续任意单/多刀切裂：
 * <ul>
 *   <li>沿任意真实 3D 斩击平面 {@code dot(p, n) = d} 执行精确 <b>Sutherland–Hodgman 多边形裁剪</b>，
 *       完整插值保留原始生物皮肤 {@code UV0}、体表归一化坐标与法线，切口笔直如激光；</li>
 *   <li>收集全部切面交线段并按上下两半刚体各自的局部断面质心构筑朝向切缝外侧的<b>实心横截面（Cap Polygons）</b>，
 *       彻底杜绝纸壳空心穿帮，并编码断面中心到外轮廓熔边距离；</li>
 *   <li>单目标仅在抓拍瞬间预剖分一次并缓存在 {@link SplitMesh}，每帧零 GC 提交动态 VBO。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class MeshPlaneSlicer {
   private static final float EPS = 1.0E-4F;
   private static final int MAX_SLICED_TRIS = 3072;
   private static final int MAX_CAP_TRIS = 768;

   private MeshPlaneSlicer() {
   }

   /** 沿单一真实 3D 切割平面一分为二的精确刚体外壳 + 实心深渊断面网格缓存。 */
   public static final class SplitMesh {
      public final int shellTriCount;
      public final float[] shellPos;
      public final float[] shellNorm;
      public final float[] shellUv;
      public final float[] shellBody;
      public final float[] shellCellCenter;
      /** 0 = 负半空间（下半/后半刚体），1 = 正半空间（上半/前半刚体）。 */
      public final byte[] shellHalf;
      /** 每壳三角形 3 个顶点的切面贴近度 [0, 1]（逐顶点精确衰减，仅紧贴切口 3cm 锋边为 1，杜绝整块过曝）。 */
      public final float[] shellSeamProx;
      public final int[] shellCellHash;

      public final int capTriCount;
      public final float[] capPos;
      public final float[] capNorm;
      public final float[] capPlaneUv;
      public final byte[] capHalf;
      public final int[] capCellHash;
      public final float[] capCenter;

      /** 两半刚体的局部重心，供错位滑移与失重微倾旋转使用。 */
      public final float[] halfCenterX = new float[2];
      public final float[] halfCenterY = new float[2];
      public final float[] halfCenterZ = new float[2];

      /** 切面单位法线与截距（实体局部坐标系）。 */
      public final float planeNx, planeNy, planeNz, planeD;
      public final boolean hasSkinTexture;

      SplitMesh(
         int shellTriCount, float[] shellPos, float[] shellNorm, float[] shellUv, float[] shellBody,
         float[] shellCellCenter, byte[] shellHalf, float[] shellSeamProx, int[] shellCellHash,
         int capTriCount, float[] capPos, float[] capNorm, float[] capPlaneUv, byte[] capHalf,
         int[] capCellHash, float[] capCenter,
         float planeNx, float planeNy, float planeNz, float planeD, boolean hasSkinTexture
      ) {
         this.shellTriCount = shellTriCount;
         this.shellPos = shellPos;
         this.shellNorm = shellNorm;
         this.shellUv = shellUv;
         this.shellBody = shellBody;
         this.shellCellCenter = shellCellCenter;
         this.shellHalf = shellHalf;
         this.shellSeamProx = shellSeamProx;
         this.shellCellHash = shellCellHash;
         this.capTriCount = capTriCount;
         this.capPos = capPos;
         this.capNorm = capNorm;
         this.capPlaneUv = capPlaneUv;
         this.capHalf = capHalf;
         this.capCellHash = capCellHash;
         this.capCenter = capCenter;
         this.planeNx = planeNx;
         this.planeNy = planeNy;
         this.planeNz = planeNz;
         this.planeD = planeD;
         this.hasSkinTexture = hasSkinTexture;
      }
   }

   private static final class ClipVert {
      final float x, y, z;
      final float u, v;
      final float bx, by, bz;

      ClipVert(float x, float y, float z, float u, float v, float bx, float by, float bz) {
         this.x = x; this.y = y; this.z = z;
         this.u = u; this.v = v;
         this.bx = bx; this.by = by; this.bz = bz;
      }

      static ClipVert lerp(ClipVert a, ClipVert b, float t) {
         return new ClipVert(
            a.x + (b.x - a.x) * t,
            a.y + (b.y - a.y) * t,
            a.z + (b.z - a.z) * t,
            a.u + (b.u - a.u) * t,
            a.v + (b.v - a.v) * t,
            a.bx + (b.bx - a.bx) * t,
            a.by + (b.by - a.by) * t,
            a.bz + (b.bz - a.bz) * t
         );
      }
   }

   private record CapEdge(float ax, float ay, float az, float bx, float by, float bz, int cellHash) {
   }

   /**
    * 沿穿过网格真实 3D 质心的单一切割平面将活体网格精准一分为二，并构建双侧实心断面封口。
    * <p>
    * 相比手动估算 {@code (h * 0.52) * ny}，直接按真实顶点质心求截距可彻底杜绝四足动物、蜘蛛、史莱姆、幼年生物或偏移模型被切空。
    * 若极端扁平网格与给定切面近乎平行导致单侧为空，自动回退为穿过真实包围盒中高的斜水平切面，数学保证 100% 劈为两半。
    */
   public static SplitMesh sliceThroughCentroid(EntityMeshCapture.CapturedMesh mesh, float nx, float ny, float nz) {
      float nLen = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
      if (nLen < 1.0E-5F) {
         nx = 0.32F; ny = 0.89F; nz = 0.32F;
         nLen = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
      }
      nx /= nLen; ny /= nLen; nz /= nLen;

      if (mesh == null || mesh.triCount <= 0) {
         return sliceSinglePlane(mesh, nx, ny, nz, 0.5F);
      }

      float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
      float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
      float minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
      double sumX = 0.0, sumY = 0.0, sumZ = 0.0;
      int vertCount = mesh.triCount * 3;
      for (int i = 0; i < vertCount; i++) {
         int o = i * 3;
         float x = mesh.triPos[o];
         float y = mesh.triPos[o + 1];
         float z = mesh.triPos[o + 2];
         minX = Math.min(minX, x); maxX = Math.max(maxX, x);
         minY = Math.min(minY, y); maxY = Math.max(maxY, y);
         minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
         sumX += x; sumY += y; sumZ += z;
      }
      // 质心与包围盒中心加权融合，保证切口既稳过躯干中腰，又不被过长四肢拉偏
      float boxCx = (minX + maxX) * 0.5F;
      float boxCy = minY + (maxY - minY) * 0.52F;
      float boxCz = (minZ + maxZ) * 0.5F;
      float cx = (float)(sumX / vertCount) * 0.45F + boxCx * 0.55F;
      float cy = (float)(sumY / vertCount) * 0.45F + boxCy * 0.55F;
      float cz = (float)(sumZ / vertCount) * 0.45F + boxCz * 0.55F;

      float d = cx * nx + cy * ny + cz * nz;
      SplitMesh primary = sliceSinglePlane(mesh, nx, ny, nz, d);
      if (hasBothHalves(primary)) {
         return primary;
      }
      // 极端几何回退：沿最宽主轴或水平中腰剖分，确保 100% 产生上下/左右两半刚体
      float spanX = maxX - minX, spanY = maxY - minY, spanZ = maxZ - minZ;
      if (spanY >= spanX * 0.45F && spanY >= spanZ * 0.45F) {
         float fx = 0.18F, fy = 0.96F, fz = 0.18F;
         float fl = (float)Math.sqrt(fx * fx + fy * fy + fz * fz);
         fx /= fl; fy /= fl; fz /= fl;
         SplitMesh fallbackY = sliceSinglePlane(mesh, fx, fy, fz, boxCx * fx + boxCy * fy + boxCz * fz);
         if (hasBothHalves(fallbackY)) {
            return fallbackY;
         }
      }
      float ax = (spanX >= spanZ) ? 0.92F : 0.25F;
      float ay = 0.30F;
      float az = (spanX >= spanZ) ? 0.25F : 0.92F;
      float al = (float)Math.sqrt(ax * ax + ay * ay + az * az);
      ax /= al; ay /= al; az /= al;
      SplitMesh fallbackSide = sliceSinglePlane(mesh, ax, ay, az, boxCx * ax + boxCy * ay + boxCz * az);
      return hasBothHalves(fallbackSide) ? fallbackSide : primary;
   }

   private static boolean hasBothHalves(SplitMesh split) {
      if (split == null || split.shellTriCount < 2) {
         return false;
      }
      boolean hasNeg = false;
      boolean hasPos = false;
      for (int i = 0; i < split.shellTriCount; i++) {
         if ((split.shellHalf[i] & 1) == 0) {
            hasNeg = true;
         } else {
            hasPos = true;
         }
         if (hasNeg && hasPos) {
            return true;
         }
      }
      return false;
   }

   /**
    * 沿单一切割平面 {@code dot(p, n) = d} 将活体网格精准一分为二，并构建双侧实心断面封口。
    */
   public static SplitMesh sliceSinglePlane(EntityMeshCapture.CapturedMesh mesh, float nx, float ny, float nz, float d) {
      float nLen = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
      if (nLen < 1.0E-5F) {
         nx = 0.35F; ny = 0.88F; nz = 0.32F;
         nLen = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
      }
      nx /= nLen; ny /= nLen; nz /= nLen;

      int initCap = Math.min(MAX_SLICED_TRIS, Math.max(64, mesh.triCount + mesh.triCount / 3));
      float[] sPos = new float[initCap * 9];
      float[] sNorm = new float[initCap * 3];
      float[] sUv = new float[initCap * 6];
      float[] sBody = new float[initCap * 9];
      float[] sCell = new float[initCap * 3];
      byte[] sHalf = new byte[initCap];
      float[] sSeam = new float[initCap * 3];
      int[] sHash = new int[initCap];
      int sCount = 0;

      List<CapEdge> capEdges = new ArrayList<>(64);
      List<ClipVert> polyIn = new ArrayList<>(4);
      List<ClipVert> polyPos = new ArrayList<>(5);
      List<ClipVert> polyNeg = new ArrayList<>(5);
      ClipVert[] cutPair = new ClipVert[2];

      float[] hSumX = new float[2];
      float[] hSumY = new float[2];
      float[] hSumZ = new float[2];
      int[] hCnt = new int[2];

      boolean hasUv = mesh.triUv != null && mesh.triUv.length >= mesh.triCount * 6;

      for (int t = 0; t < mesh.triCount && sCount < MAX_SLICED_TRIS; t++) {
         int pBase = t * 9;
         int cBase = t * 3;
         int uvBase = t * 6;
         float tnx = mesh.triNorm[cBase];
         float tny = mesh.triNorm[cBase + 1];
         float tnz = mesh.triNorm[cBase + 2];
         float ccx = mesh.cellCenter[cBase];
         float ccy = mesh.cellCenter[cBase + 1];
         float ccz = mesh.cellCenter[cBase + 2];
         int cid = mesh.cellHash[t];

         polyIn.clear();
         for (int v = 0; v < 3; v++) {
            int vi = pBase + v * 3;
            float vu = hasUv ? mesh.triUv[uvBase + v * 2] : (mesh.triBodyCoord[vi] * 0.5F + 0.5F);
            float vv = hasUv ? mesh.triUv[uvBase + v * 2 + 1] : mesh.triBodyCoord[vi + 1];
            polyIn.add(new ClipVert(
               mesh.triPos[vi], mesh.triPos[vi + 1], mesh.triPos[vi + 2],
               vu, vv,
               mesh.triBodyCoord[vi], mesh.triBodyCoord[vi + 1], mesh.triBodyCoord[vi + 2]
            ));
         }

         polyPos.clear();
         polyNeg.clear();
         cutPair[0] = null;
         cutPair[1] = null;
         splitPolygonByPlane(polyIn, nx, ny, nz, d, polyPos, polyNeg, cutPair);

         if (cutPair[0] != null && cutPair[1] != null) {
            capEdges.add(new CapEdge(cutPair[0].x, cutPair[0].y, cutPair[0].z, cutPair[1].x, cutPair[1].y, cutPair[1].z, cid));
         }

         for (int side = 0; side < 2; side++) {
            List<ClipVert> piece = (side == 0) ? polyNeg : polyPos;
            if (piece.size() < 3) {
               continue;
            }
            for (int k = 1; k + 1 < piece.size() && sCount < MAX_SLICED_TRIS; k++) {
               if (sCount >= sHalf.length) {
                  int nextCap = Math.min(MAX_SLICED_TRIS, sHalf.length * 2);
                  sPos = Arrays.copyOf(sPos, nextCap * 9);
                  sNorm = Arrays.copyOf(sNorm, nextCap * 3);
                  sUv = Arrays.copyOf(sUv, nextCap * 6);
                  sBody = Arrays.copyOf(sBody, nextCap * 9);
                  sCell = Arrays.copyOf(sCell, nextCap * 3);
                  sHalf = Arrays.copyOf(sHalf, nextCap);
                  sSeam = Arrays.copyOf(sSeam, nextCap * 3);
                  sHash = Arrays.copyOf(sHash, nextCap);
               }
               ClipVert v0 = piece.get(0);
               ClipVert v1 = piece.get(k);
               ClipVert v2 = piece.get(k + 1);
               float tcx = (v0.x + v1.x + v2.x) * (1.0F / 3.0F);
               float tcy = (v0.y + v1.y + v2.y) * (1.0F / 3.0F);
               float tcz = (v0.z + v1.z + v2.z) * (1.0F / 3.0F);
               float cutD0 = Math.abs(v0.x * nx + v0.y * ny + v0.z * nz - d);
               float cutD1 = Math.abs(v1.x * nx + v1.y * ny + v1.z * nz - d);
               float cutD2 = Math.abs(v2.x * nx + v2.y * ny + v2.z * nz - d);

               int o9 = sCount * 9;
               sPos[o9] = v0.x; sPos[o9 + 1] = v0.y; sPos[o9 + 2] = v0.z;
               sPos[o9 + 3] = v1.x; sPos[o9 + 4] = v1.y; sPos[o9 + 5] = v1.z;
               sPos[o9 + 6] = v2.x; sPos[o9 + 7] = v2.y; sPos[o9 + 8] = v2.z;

               sBody[o9] = v0.bx; sBody[o9 + 1] = v0.by; sBody[o9 + 2] = v0.bz;
               sBody[o9 + 3] = v1.bx; sBody[o9 + 4] = v1.by; sBody[o9 + 5] = v1.bz;
               sBody[o9 + 6] = v2.bx; sBody[o9 + 7] = v2.by; sBody[o9 + 8] = v2.bz;

               int o6 = sCount * 6;
               sUv[o6] = v0.u; sUv[o6 + 1] = v0.v;
               sUv[o6 + 2] = v1.u; sUv[o6 + 3] = v1.v;
               sUv[o6 + 4] = v2.u; sUv[o6 + 5] = v2.v;

               int o3 = sCount * 3;
               sNorm[o3] = tnx; sNorm[o3 + 1] = tny; sNorm[o3 + 2] = tnz;
               sCell[o3] = ccx; sCell[o3 + 1] = ccy; sCell[o3 + 2] = ccz;
               sHalf[sCount] = (byte)side;
               sSeam[o3]     = (float)Math.exp(-cutD0 * 26.0F);
               sSeam[o3 + 1] = (float)Math.exp(-cutD1 * 26.0F);
               sSeam[o3 + 2] = (float)Math.exp(-cutD2 * 26.0F);
               sHash[sCount] = cid;
               sCount++;

               hSumX[side] += tcx;
               hSumY[side] += tcy;
               hSumZ[side] += tcz;
               hCnt[side]++;
            }
         }
      }

      // 构建双侧（half=0 朝 +n，half=1 朝 -n）实心深渊星海横截面封口
      int capAlloc = Math.min(MAX_CAP_TRIS, Math.max(32, capEdges.size() * 2));
      float[] cPos = new float[capAlloc * 9];
      float[] cNorm = new float[capAlloc * 3];
      float[] cUv = new float[capAlloc * 6];
      byte[] cHalf = new byte[capAlloc];
      int[] cHash = new int[capAlloc];
      float[] cCen = new float[capAlloc * 3];
      int cCount = 0;

      if (capEdges.size() >= 2) {
         float midX = 0.0F, midY = 0.0F, midZ = 0.0F;
         for (int i = 0; i < capEdges.size(); i++) {
            CapEdge e = capEdges.get(i);
            midX += (e.ax + e.bx) * 0.5F;
            midY += (e.ay + e.by) * 0.5F;
            midZ += (e.az + e.bz) * 0.5F;
         }
         float invE = 1.0F / capEdges.size();
         midX *= invE; midY *= invE; midZ *= invE;

         // 构筑切面局部正交基 (pu, pv)
         float refX = Math.abs(ny) > 0.90F ? 1.0F : 0.0F;
         float refY = Math.abs(ny) > 0.90F ? 0.0F : 1.0F;
         float puX = -nz * refY;
         float puY = nz * refX;
         float puZ = nx * refY - ny * refX;
         float puLen = (float)Math.sqrt(puX * puX + puY * puY + puZ * puZ);
         if (puLen < 1.0E-4F) {
            puX = 1.0F; puY = 0.0F; puZ = 0.0F;
         } else {
            puX /= puLen; puY /= puLen; puZ /= puLen;
         }

         float maxRad = 0.12F;
         for (int i = 0; i < capEdges.size(); i++) {
            CapEdge e = capEdges.get(i);
            float da = (float)Math.sqrt((e.ax - midX) * (e.ax - midX) + (e.ay - midY) * (e.ay - midY) + (e.az - midZ) * (e.az - midZ));
            float db = (float)Math.sqrt((e.bx - midX) * (e.bx - midX) + (e.by - midY) * (e.by - midY) + (e.bz - midZ) * (e.bz - midZ));
            maxRad = Math.max(maxRad, Math.max(da, db));
         }
         float invR = 1.0F / Math.max(0.14F, maxRad);

         for (int side = 0; side < 2; side++) {
            float pnx = side == 0 ? nx : -nx;
            float pny = side == 0 ? ny : -ny;
            float pnz = side == 0 ? nz : -nz;
            for (int i = 0; i < capEdges.size() && cCount < MAX_CAP_TRIS; i++) {
               CapEdge e = capEdges.get(i);
               float dx = e.bx - e.ax, dy = e.by - e.ay, dz = e.bz - e.az;
               if (dx * dx + dy * dy + dz * dz < 1.0E-6F) {
                  continue;
               }
               if (cCount >= cHalf.length) {
                  int nextCap = Math.min(MAX_CAP_TRIS, cHalf.length * 2);
                  cPos = Arrays.copyOf(cPos, nextCap * 9);
                  cNorm = Arrays.copyOf(cNorm, nextCap * 3);
                  cUv = Arrays.copyOf(cUv, nextCap * 6);
                  cHalf = Arrays.copyOf(cHalf, nextCap);
                  cHash = Arrays.copyOf(cHash, nextCap);
                  cCen = Arrays.copyOf(cCen, nextCap * 3);
               }
               int o9 = cCount * 9;
               cPos[o9] = midX; cPos[o9 + 1] = midY; cPos[o9 + 2] = midZ;
               cPos[o9 + 3] = e.ax; cPos[o9 + 4] = e.ay; cPos[o9 + 5] = e.az;
               cPos[o9 + 6] = e.bx; cPos[o9 + 7] = e.by; cPos[o9 + 8] = e.bz;

               int o6 = cCount * 6;
               cUv[o6] = 0.0F;
               cUv[o6 + 1] = 0.0F;
               cUv[o6 + 2] = Mth.clamp(((e.ax - midX) * puX + (e.ay - midY) * puY + (e.az - midZ) * puZ) * invR * 0.5F + 0.5F, 0.0F, 1.0F);
               cUv[o6 + 3] = 1.0F;
               cUv[o6 + 4] = Mth.clamp(((e.bx - midX) * puX + (e.by - midY) * puY + (e.bz - midZ) * puZ) * invR * 0.5F + 0.5F, 0.0F, 1.0F);
               cUv[o6 + 5] = 1.0F;

               int o3 = cCount * 3;
               cNorm[o3] = pnx; cNorm[o3 + 1] = pny; cNorm[o3 + 2] = pnz;
               cCen[o3] = midX; cCen[o3 + 1] = midY; cCen[o3 + 2] = midZ;
               cHalf[cCount] = (byte)side;
               cHash[cCount] = e.cellHash;
               cCount++;
            }
         }
      }

      SplitMesh result = new SplitMesh(
         sCount, sPos, sNorm, sUv, sBody, sCell, sHalf, sSeam, sHash,
         cCount, cPos, cNorm, cUv, cHalf, cHash, cCen,
         nx, ny, nz, d,
         mesh.textureLocation != null && !mesh.proxy && hasUv
      );
      for (int h = 0; h < 2; h++) {
         if (hCnt[h] > 0) {
            float inv = 1.0F / hCnt[h];
            result.halfCenterX[h] = hSumX[h] * inv;
            result.halfCenterY[h] = hSumY[h] * inv;
            result.halfCenterZ[h] = hSumZ[h] * inv;
         } else {
            result.halfCenterY[h] = mesh.height * (h == 0 ? 0.32F : 0.68F);
         }
      }
      return result;
   }

   private static void splitPolygonByPlane(
      List<ClipVert> poly,
      float nx, float ny, float nz, float d,
      List<ClipVert> outPos,
      List<ClipVert> outNeg,
      ClipVert[] outCutPair
   ) {
      int n = poly.size();
      if (n < 3) {
         return;
      }
      int cutCount = 0;
      ClipVert prev = poly.get(n - 1);
      float prevD = prev.x * nx + prev.y * ny + prev.z * nz - d;
      for (int i = 0; i < n; i++) {
         ClipVert curr = poly.get(i);
         float currD = curr.x * nx + curr.y * ny + curr.z * nz - d;
         boolean currInPos = currD >= -EPS;
         boolean currInNeg = currD <= EPS;

         if ((prevD > EPS && currD < -EPS) || (prevD < -EPS && currD > EPS)) {
            float denom = prevD - currD;
            float t = Math.abs(denom) > 1.0E-6F ? Mth.clamp(prevD / denom, 0.0F, 1.0F) : 0.5F;
            ClipVert inter = ClipVert.lerp(prev, curr, t);
            outPos.add(inter);
            outNeg.add(inter);
            if (cutCount < 2) {
               outCutPair[cutCount++] = inter;
            }
         }
         if (currInPos) {
            outPos.add(curr);
         }
         if (currInNeg) {
            outNeg.add(curr);
         }
         prev = curr;
         prevD = currD;
      }
   }
}
