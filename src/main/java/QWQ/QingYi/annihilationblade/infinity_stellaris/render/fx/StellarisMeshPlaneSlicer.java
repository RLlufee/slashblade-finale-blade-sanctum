package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 星穹引擎 3D 活体网格精确平面多边形剖分与实心星海断面封口构筑器（Step 9.5）。
 * <p>
 * 彻底解决旧版 {@code STRING_SLICE} 按三角形质心粗判象限导致的锯齿缺口与空心纸壳痛点：
 * <ul>
 *   <li>对每个原始三角形沿两道真实 3D 宇宙弦切割平面（{@code P1 / P2}）执行精确 <b>Sutherland–Hodgman 平面裁剪</b>，
 *       插值保留完整的顶点坐标、法线、体表归一化坐标与原始生物皮肤 {@code (u, v)}，切口笔直如激光；</li>
 *   <li>同步收集每一象限落在切面 {@code P1 / P2} 上的全部剖分交线段 {@code (A, B)}，按该象限断面质心做扇形封口三角化，
 *       生成朝向切面外侧的<b>实心无尽星海横截面（Cap Polygons）</b>，使四块刚体错位滑开时截面璀璨流动、实体感拉满；</li>
 *   <li>单目标仅在抓拍瞬间预剖分一次并缓存在 {@link SlicedMesh}，每帧渲染零 GC 零重算。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisMeshPlaneSlicer {
   private static final float EPS = 1.0E-4F;
   private static final int MAX_SLICED_TRIS = 4096;
   private static final int MAX_CAP_TRIS = 1024;

   private StellarisMeshPlaneSlicer() {
   }

   /** 预剖分完成、按四象限归类的精确 3D 刚体外壳 + 实心星海断面缓存。 */
   public static final class SlicedMesh {
      public final int shellTriCount;
      /** 每壳三角形 9 个浮点：v0..v2 局部位置。 */
      public final float[] shellPos;
      /** 每壳三角形 3 个浮点：单位法线。 */
      public final float[] shellNorm;
      /** 每壳三角形 6 个浮点：真实生物贴图 UV0（u0,v0,u1,v1,u2,v2）。 */
      public final float[] shellUv;
      /** 每壳三角形 9 个浮点：归一化体表坐标。 */
      public final float[] shellBody;
      /** 每壳三角形 3 个浮点：所属晶胞中心（供崩散阶段剥离旋转）。 */
      public final float[] shellCellCenter;
      /** 每壳三角形 1 个：象限索引 0..3。 */
      public final byte[] shellQuad;
      /** 每壳三角形 1 个：切面贴近度 [0, 1]。 */
      public final float[] shellSeamProx;
      /** 每壳三角形 1 个：晶胞哈希。 */
      public final int[] shellCellHash;

      public final int capTriCount;
      /** 每实心断面三角形 9 个浮点：v0..v2 局部位置。 */
      public final float[] capPos;
      /** 每实心断面三角形 3 个浮点：断面外法线（严格垂直于切割面指向缝隙内部）。 */
      public final float[] capNorm;
      /** 每实心断面三角形 6 个浮点：断面局部平面坐标（u, v），用于渲染星海与熔边距离。 */
      public final float[] capPlaneUv;
      /** 每实心断面三角形 1 个：象限索引 0..3。 */
      public final byte[] capQuad;
      /** 每实心断面三角形 1 个：晶胞哈希。 */
      public final int[] capCellHash;
      /** 每实心断面三角形 3 个浮点：旋转锚点（局部断面质心）。 */
      public final float[] capCenter;

      public final float[] quadCenterX = new float[4];
      public final float[] quadCenterY = new float[4];
      public final float[] quadCenterZ = new float[4];
      public final boolean hasSkinTexture;

      SlicedMesh(
         int shellTriCount, float[] shellPos, float[] shellNorm, float[] shellUv, float[] shellBody,
         float[] shellCellCenter, byte[] shellQuad, float[] shellSeamProx, int[] shellCellHash,
         int capTriCount, float[] capPos, float[] capNorm, float[] capPlaneUv, byte[] capQuad,
         int[] capCellHash, float[] capCenter, boolean hasSkinTexture
      ) {
         this.shellTriCount = shellTriCount;
         this.shellPos = shellPos;
         this.shellNorm = shellNorm;
         this.shellUv = shellUv;
         this.shellBody = shellBody;
         this.shellCellCenter = shellCellCenter;
         this.shellQuad = shellQuad;
         this.shellSeamProx = shellSeamProx;
         this.shellCellHash = shellCellHash;
         this.capTriCount = capTriCount;
         this.capPos = capPos;
         this.capNorm = capNorm;
         this.capPlaneUv = capPlaneUv;
         this.capQuad = capQuad;
         this.capCellHash = capCellHash;
         this.capCenter = capCenter;
         this.hasSkinTexture = hasSkinTexture;
      }
   }

   /** 剖分过程内部顶点（位置 + UV + 体表归一化坐标）。 */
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
    * 对已抓拍活体网格执行 2 道真实 3D 平面精确剖分与实心横截面封口构建。
    */
   public static SlicedMesh slice(StellarisEntityMeshCapture.CapturedMesh mesh, StellarisEntityShatterRenderer.SlicePlanes planes) {
      float n1x = planes.n1x(), n1y = planes.n1y(), n1z = planes.n1z(), d1 = planes.d1();
      float n2x = planes.n2x(), n2y = planes.n2y(), n2z = planes.n2z(), d2 = planes.d2();

      int initCap = Math.min(MAX_SLICED_TRIS, Math.max(64, mesh.triCount + mesh.triCount / 2));
      float[] sPos = new float[initCap * 9];
      float[] sNorm = new float[initCap * 3];
      float[] sUv = new float[initCap * 6];
      float[] sBody = new float[initCap * 9];
      float[] sCell = new float[initCap * 3];
      byte[] sQuad = new byte[initCap];
      float[] sSeam = new float[initCap];
      int[] sHash = new int[initCap];
      int sCount = 0;

      // 8 组断面交线槽：[quadrant 0..3] × [plane 0(P1) / 1(P2)]
      @SuppressWarnings("unchecked")
      List<CapEdge>[] capEdges = new List[8];
      for (int i = 0; i < 8; i++) {
         capEdges[i] = new ArrayList<>(32);
      }

      List<ClipVert> polyIn = new ArrayList<>(6);
      List<ClipVert> polyP1Pos = new ArrayList<>(6);
      List<ClipVert> polyP1Neg = new ArrayList<>(6);
      List<ClipVert> p2Pos = new ArrayList<>(6);
      List<ClipVert> p2Neg = new ArrayList<>(6);
      ClipVert[] cutPair = new ClipVert[2];

      float[] qSumX = new float[4];
      float[] qSumY = new float[4];
      float[] qSumZ = new float[4];
      int[] qCnt = new int[4];

      boolean hasUv = mesh.triUv != null && mesh.triUv.length >= mesh.triCount * 6;

      for (int t = 0; t < mesh.triCount && sCount < MAX_SLICED_TRIS; t++) {
         int pBase = t * 9;
         int cBase = t * 3;
         int uvBase = t * 6;
         float nx = mesh.triNorm[cBase];
         float ny = mesh.triNorm[cBase + 1];
         float nz = mesh.triNorm[cBase + 2];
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

         // 第一刀：沿平面 P1 剖分为正侧 (s1=+1) 与负侧 (s1=-1)
         polyP1Pos.clear();
         polyP1Neg.clear();
         cutPair[0] = null;
         cutPair[1] = null;
         splitPolygonByPlane(polyIn, n1x, n1y, n1z, d1, polyP1Pos, polyP1Neg, cutPair);
         if (cutPair[0] != null && cutPair[1] != null) {
            // 将 P1 交线段沿 P2 再裁剪，分配至对应象限的 P1 断面封口槽
            appendClippedCapEdge(cutPair[0], cutPair[1], n2x, n2y, n2z, d2, true, cid, capEdges);
         }

         // 第二刀：分别对 P1 正侧与负侧沿平面 P2 剖分，得到严格齐整的 4 象限凸多边形
         for (int s1Idx = 0; s1Idx < 2; s1Idx++) {
            List<ClipVert> halfPoly = (s1Idx == 0) ? polyP1Neg : polyP1Pos;
            if (halfPoly.size() < 3) {
               continue;
            }
            p2Pos.clear();
            p2Neg.clear();
            cutPair[0] = null;
            cutPair[1] = null;
            splitPolygonByPlane(halfPoly, n2x, n2y, n2z, d2, p2Pos, p2Neg, cutPair);
            if (cutPair[0] != null && cutPair[1] != null) {
               int qPos = s1Idx | 2;
               int qNeg = s1Idx;
               CapEdge ePos = new CapEdge(cutPair[0].x, cutPair[0].y, cutPair[0].z, cutPair[1].x, cutPair[1].y, cutPair[1].z, cid);
               capEdges[qPos * 2 + 1].add(ePos);
               capEdges[qNeg * 2 + 1].add(ePos);
            }

            for (int s2Idx = 0; s2Idx < 2; s2Idx++) {
               List<ClipVert> piece = (s2Idx == 0) ? p2Neg : p2Pos;
               if (piece.size() < 3) {
                  continue;
               }
               int quad = s1Idx | (s2Idx << 1);
               for (int k = 1; k + 1 < piece.size() && sCount < MAX_SLICED_TRIS; k++) {
                  if (sCount >= sQuad.length) {
                     int nextCap = Math.min(MAX_SLICED_TRIS, sQuad.length * 2);
                     sPos = grow(sPos, nextCap * 9);
                     sNorm = grow(sNorm, nextCap * 3);
                     sUv = grow(sUv, nextCap * 6);
                     sBody = grow(sBody, nextCap * 9);
                     sCell = grow(sCell, nextCap * 3);
                     byte[] nq = new byte[nextCap];
                     System.arraycopy(sQuad, 0, nq, 0, sCount);
                     sQuad = nq;
                     sSeam = grow(sSeam, nextCap);
                     int[] nh = new int[nextCap];
                     System.arraycopy(sHash, 0, nh, 0, sCount);
                     sHash = nh;
                  }
                  ClipVert v0 = piece.get(0);
                  ClipVert v1 = piece.get(k);
                  ClipVert v2 = piece.get(k + 1);
                  float tcx = (v0.x + v1.x + v2.x) * (1.0F / 3.0F);
                  float tcy = (v0.y + v1.y + v2.y) * (1.0F / 3.0F);
                  float tcz = (v0.z + v1.z + v2.z) * (1.0F / 3.0F);
                  float minCut = Math.min(
                     Math.abs(tcx * n1x + tcy * n1y + tcz * n1z - d1),
                     Math.abs(tcx * n2x + tcy * n2y + tcz * n2z - d2)
                  );
                  float seamProx = (float)Math.exp(-minCut * 15.0F);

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
                  sNorm[o3] = nx; sNorm[o3 + 1] = ny; sNorm[o3 + 2] = nz;
                  sCell[o3] = ccx; sCell[o3 + 1] = ccy; sCell[o3 + 2] = ccz;
                  sQuad[sCount] = (byte)quad;
                  sSeam[sCount] = seamProx;
                  sHash[sCount] = cid;
                  sCount++;

                  qSumX[quad] += tcx;
                  qSumY[quad] += tcy;
                  qSumZ[quad] += tcz;
                  qCnt[quad]++;
               }
            }
         }
      }

      // 构建 8 组实心无尽星海横截面封口三角扇（每象限沿 P1/P2 各一面，法线严格指向切口裂隙外侧！）
      int capAlloc = Math.min(MAX_CAP_TRIS, 256);
      float[] cPos = new float[capAlloc * 9];
      float[] cNorm = new float[capAlloc * 3];
      float[] cUv = new float[capAlloc * 6];
      byte[] cQuad = new byte[capAlloc];
      int[] cHash = new int[capAlloc];
      float[] cCen = new float[capAlloc * 3];
      int cCount = 0;

      for (int slot = 0; slot < 8 && cCount < MAX_CAP_TRIS; slot++) {
         List<CapEdge> edges = capEdges[slot];
         if (edges.size() < 2) {
            continue;
         }
         int quad = slot / 2;
         boolean isP1 = (slot & 1) == 0;
         int sideSign = isP1 ? (((quad & 1) != 0) ? 1 : -1) : (((quad & 2) != 0) ? 1 : -1);
         // 断面外法线指向切缝内部（与象限侧符号相反）
         float pnx = (isP1 ? n1x : n2x) * (-sideSign);
         float pny = (isP1 ? n1y : n2y) * (-sideSign);
         float pnz = (isP1 ? n1z : n2z) * (-sideSign);

         // 构筑切面局部正交基 (pu, pv)，用于编码断面边缘距离（中心=0，切壁轮廓=1）
         float refX = Math.abs(pny) > 0.90F ? 1.0F : 0.0F;
         float refY = Math.abs(pny) > 0.90F ? 0.0F : 1.0F;
         float puX = pny * 0.0F - pnz * refY;
         float puY = pnz * refX - pnx * 0.0F;
         float puZ = pnx * refY - pny * refX;
         float puLen = (float)Math.sqrt(puX * puX + puY * puY + puZ * puZ);
         if (puLen < 1.0E-4F) {
            puX = 1.0F; puY = 0.0F; puZ = 0.0F;
         } else {
            puX /= puLen; puY /= puLen; puZ /= puLen;
         }
         float pvX = pny * puZ - pnz * puY;
         float pvY = pnz * puX - pnx * puZ;
         float pvZ = pnx * puY - pny * puX;

         float midX = 0.0F, midY = 0.0F, midZ = 0.0F;
         for (int i = 0; i < edges.size(); i++) {
            CapEdge e = edges.get(i);
            midX += (e.ax + e.bx) * 0.5F;
            midY += (e.ay + e.by) * 0.5F;
            midZ += (e.az + e.bz) * 0.5F;
         }
         float invE = 1.0F / edges.size();
         midX *= invE;
         midY *= invE;
         midZ *= invE;

         // 估算切面平均半径用于归一化断面坐标
         float maxRad = 0.12F;
         for (int i = 0; i < edges.size(); i++) {
            CapEdge e = edges.get(i);
            float da = (float)Math.sqrt((e.ax - midX) * (e.ax - midX) + (e.ay - midY) * (e.ay - midY) + (e.az - midZ) * (e.az - midZ));
            float db = (float)Math.sqrt((e.bx - midX) * (e.bx - midX) + (e.by - midY) * (e.by - midY) + (e.bz - midZ) * (e.bz - midZ));
            maxRad = Math.max(maxRad, Math.max(da, db));
         }
         float invR = 1.0F / Math.max(0.14F, maxRad);

         for (int i = 0; i < edges.size() && cCount < MAX_CAP_TRIS; i++) {
            CapEdge e = edges.get(i);
            float dx = e.bx - e.ax;
            float dy = e.by - e.ay;
            float dz = e.bz - e.az;
            if (dx * dx + dy * dy + dz * dz < 1.0E-6F) {
               continue;
            }
            if (cCount >= cQuad.length) {
               int nextCap = Math.min(MAX_CAP_TRIS, cQuad.length * 2);
               cPos = grow(cPos, nextCap * 9);
               cNorm = grow(cNorm, nextCap * 3);
               cUv = grow(cUv, nextCap * 6);
               byte[] nq = new byte[nextCap];
               System.arraycopy(cQuad, 0, nq, 0, cCount);
               cQuad = nq;
               int[] nh = new int[nextCap];
               System.arraycopy(cHash, 0, nh, 0, cCount);
               cHash = nh;
               cCen = grow(cCen, nextCap * 3);
            }

            // 质心 → 边 A → 边 B 构成实心断面三角片；u 存径向位置，v 存 1.0 表示外轮廓熔边、0.0 表示断面中心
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
            cQuad[cCount] = (byte)quad;
            cHash[cCount] = e.cellHash;
            cCount++;
         }
      }

      SlicedMesh result = new SlicedMesh(
         sCount, sPos, sNorm, sUv, sBody, sCell, sQuad, sSeam, sHash,
         cCount, cPos, cNorm, cUv, cQuad, cHash, cCen,
         mesh.textureLocation != null && !mesh.proxy && hasUv
      );
      for (int q = 0; q < 4; q++) {
         if (qCnt[q] > 0) {
            float inv = 1.0F / qCnt[q];
            result.quadCenterX[q] = qSumX[q] * inv;
            result.quadCenterY[q] = qSumY[q] * inv;
            result.quadCenterZ[q] = qSumZ[q] * inv;
         } else {
            result.quadCenterY[q] = mesh.height * 0.5F;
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
         boolean prevInPos = prevD >= -EPS;
         boolean currInPos = currD >= -EPS;
         boolean prevInNeg = prevD <= EPS;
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

   private static void appendClippedCapEdge(
      ClipVert a,
      ClipVert b,
      float n2x, float n2y, float n2z, float d2,
      boolean isP1,
      int cellHash,
      List<CapEdge>[] capEdges
   ) {
      float da = a.x * n2x + a.y * n2y + a.z * n2z - d2;
      float db = b.x * n2x + b.y * n2y + b.z * n2z - d2;
      int planeOff = isP1 ? 0 : 1;
      if (da >= -EPS && db >= -EPS) {
         CapEdge e = new CapEdge(a.x, a.y, a.z, b.x, b.y, b.z, cellHash);
         capEdges[2 * 2 + planeOff].add(e); // q=2 (s1=-1, s2=+1)
         capEdges[3 * 2 + planeOff].add(e); // q=3 (s1=+1, s2=+1)
      } else if (da <= EPS && db <= EPS) {
         CapEdge e = new CapEdge(a.x, a.y, a.z, b.x, b.y, b.z, cellHash);
         capEdges[0 * 2 + planeOff].add(e); // q=0 (s1=-1, s2=-1)
         capEdges[1 * 2 + planeOff].add(e); // q=1 (s1=+1, s2=-1)
      } else {
         float denom = da - db;
         float t = Math.abs(denom) > 1.0E-6F ? Mth.clamp(da / denom, 0.0F, 1.0F) : 0.5F;
         ClipVert m = ClipVert.lerp(a, b, t);
         CapEdge ePos = (da > 0.0F)
            ? new CapEdge(a.x, a.y, a.z, m.x, m.y, m.z, cellHash)
            : new CapEdge(m.x, m.y, m.z, b.x, b.y, b.z, cellHash);
         CapEdge eNeg = (da > 0.0F)
            ? new CapEdge(m.x, m.y, m.z, b.x, b.y, b.z, cellHash)
            : new CapEdge(a.x, a.y, a.z, m.x, m.y, m.z, cellHash);
         capEdges[2 * 2 + planeOff].add(ePos);
         capEdges[3 * 2 + planeOff].add(ePos);
         capEdges[0 * 2 + planeOff].add(eNeg);
         capEdges[1 * 2 + planeOff].add(eNeg);
      }
   }

   private static float[] grow(float[] src, int newLen) {
      float[] out = new float[newLen];
      System.arraycopy(src, 0, out, 0, Math.min(src.length, newLen));
      return out;
   }
}
