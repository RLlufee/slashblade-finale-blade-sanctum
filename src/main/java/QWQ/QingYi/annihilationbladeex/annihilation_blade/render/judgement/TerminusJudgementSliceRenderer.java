package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.judgement;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.FxMath;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.EntityMeshCapture;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃 SE 5「幻影审判」真皮肤多平面 3D 凌迟切片渲染器。
 * <p>
 * 彻底淘汰旧版无皮肤纯白 {@code AfterimageCapture} 方块，与断空的“一刀两断”与神威的“麻花拧杀”形成鲜明区隔：
 * <ul>
 *   <li>用 3 道错角 3D 平面（上斜切、下斜切、纵交叉切）对 {@link EntityMeshCapture.CapturedMesh} 执行
 *       Sutherland-Hodgman 精确多边形裁剪，拆分为最多 <b>6 块带原始生物皮肤 UV0 与实心深渊断面（Cap）</b>的刚体碎块；</li>
 *   <li>零重复着色器：直接复用 {@code TerminusShaders.dankongEntityBody} 与 {@code dankongEntityHdr}；</li>
 *   <li>两段式节奏：{@code post = 0..7.5t} 碎镜悬停期内 6 块刚体仅做极微 1.5cm 错裂与高频微颤，沿全部 3 道切口
 *       燃起 1.5px 冰青冷锋；{@code post = 7.5..24t} 咔嚓崩落瞬间向 6 方位对称错位翻飞并逐晶烧蚀化为 GPU 粒子。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusJudgementSliceRenderer {
   public static final int MAX_CHUNKS = 6;
   private static final int MAX_SHELL_TRIS = 2200;
   private static final int MAX_CAP_TRIS = 512;
   private static final int MAX_SKIN_BATCHES = 16;
   private static final float SEAM_BAND = 0.048F;

   private final List<SkinBatch> skinBatches = new ArrayList<>(8);
   private final SkinBatch capBatch = new SkinBatch(null);
   private int activeBatchCount;

   public static final class MultiSliceMesh {
      final Vec3 feetPos;
      @Nullable final ResourceLocation skinTex;
      final boolean hasSkin;
      final float height;
      final int shellTris;
      final float[] sPos; // 9/tri
      final float[] sNorm; // 3/tri
      final float[] sUv; // 6/tri
      final float[] sSeam; // 3/tri
      final byte[] sChunk; // 1/tri (0..5)
      final int[] sHash; // 1/tri

      final int capTris;
      final float[] cPos; // 9/tri
      final float[] cNorm; // 3/tri
      final float[] cUv; // 6/tri
      final byte[] cChunk; // 1/tri
      final int[] cHash; // 1/tri

      final float[] chunkCx = new float[MAX_CHUNKS];
      final float[] chunkCy = new float[MAX_CHUNKS];
      final float[] chunkCz = new float[MAX_CHUNKS];
      final float[] dirX = new float[MAX_CHUNKS];
      final float[] dirY = new float[MAX_CHUNKS];
      final float[] dirZ = new float[MAX_CHUNKS];
      final float[] rotAx = new float[MAX_CHUNKS];
      final float[] rotAy = new float[MAX_CHUNKS];
      final float[] rotAz = new float[MAX_CHUNKS];
      final float[] speed = new float[MAX_CHUNKS];
      final float[] spin = new float[MAX_CHUNKS];

      MultiSliceMesh(
         Vec3 feetPos, @Nullable ResourceLocation skinTex, boolean hasSkin, float height,
         int shellTris, float[] sPos, float[] sNorm, float[] sUv, float[] sSeam, byte[] sChunk, int[] sHash,
         int capTris, float[] cPos, float[] cNorm, float[] cUv, byte[] cChunk, int[] cHash
      ) {
         this.feetPos = feetPos;
         this.skinTex = skinTex;
         this.hasSkin = hasSkin;
         this.height = height;
         this.shellTris = shellTris;
         this.sPos = sPos;
         this.sNorm = sNorm;
         this.sUv = sUv;
         this.sSeam = sSeam;
         this.sChunk = sChunk;
         this.sHash = sHash;
         this.capTris = capTris;
         this.cPos = cPos;
         this.cNorm = cNorm;
         this.cUv = cUv;
         this.cChunk = cChunk;
         this.cHash = cHash;
      }
   }

   /** 将抓拍到的生物网格用 3 道倾斜交叉平面切为最多 6 块刚体碎块并封口深渊断面（仅在引爆瞬间执行 1 次）。 */
   public static MultiSliceMesh sliceIntoChunks(
      EntityMeshCapture.CapturedMesh src, Vec3 feetPos, @Nullable ResourceLocation skinTex, float yawOffset, RandomSource rng
   ) {
      float h = Math.max(0.65F, src.height);
      float w = Math.max(0.55F, src.width);
      // 3 道交错斜切平面：上斜切 (y~0.68h)、下斜切 (y~0.34h)、纵斜切（过质心）
      float[] pNx = new float[3], pNy = new float[3], pNz = new float[3], pD = new float[3];
      Vector3f n0 = new Vector3f(Mth.cos(yawOffset) * 0.34F, 0.91F, Mth.sin(yawOffset) * 0.24F).normalize();
      Vector3f n1 = new Vector3f(-Mth.sin(yawOffset) * 0.32F, 0.92F, Mth.cos(yawOffset) * 0.22F).normalize();
      Vector3f n2 = new Vector3f(Mth.cos(yawOffset + 0.55F) * 0.88F, 0.18F, Mth.sin(yawOffset + 0.55F) * 0.44F).normalize();
      pNx[0] = n0.x; pNy[0] = n0.y; pNz[0] = n0.z; pD[0] = n0.y * (h * 0.67F);
      pNx[1] = n1.x; pNy[1] = n1.y; pNz[1] = n1.z; pD[1] = n1.y * (h * 0.33F);
      pNx[2] = n2.x; pNy[2] = n2.y; pNz[2] = n2.z; pD[2] = n2.y * (h * 0.50F);

      List<Poly> polys = new ArrayList<>(src.triCount * 2);
      for (int t = 0; t < src.triCount; t++) {
         int o9 = t * 9, o6 = t * 6, o3 = t * 3;
         Poly p = new Poly(src.triNorm[o3], src.triNorm[o3 + 1], src.triNorm[o3 + 2], src.cellHash[t]);
         p.add(src.triPos[o9], src.triPos[o9 + 1], src.triPos[o9 + 2], src.triUv[o6], src.triUv[o6 + 1]);
         p.add(src.triPos[o9 + 3], src.triPos[o9 + 4], src.triPos[o9 + 5], src.triUv[o6 + 2], src.triUv[o6 + 3]);
         p.add(src.triPos[o9 + 6], src.triPos[o9 + 7], src.triPos[o9 + 8], src.triUv[o6 + 4], src.triUv[o6 + 5]);
         polys.add(p);
      }

      // 依次按 3 道平面裁剪（收集交线段供生成实心断面 Cap）
      List<List<float[]>> capSegs = new ArrayList<>(3);
      for (int pi = 0; pi < 3; pi++) {
         List<float[]> segs = new ArrayList<>(64);
         capSegs.add(segs);
         List<Poly> next = new ArrayList<>(polys.size() + 32);
         for (int i = 0; i < polys.size(); i++) {
            Poly in = polys.get(i);
            splitPoly(in, pNx[pi], pNy[pi], pNz[pi], pD[pi], pi, next, segs);
         }
         polys = next;
      }

      float[] sPos = new float[MAX_SHELL_TRIS * 9];
      float[] sNorm = new float[MAX_SHELL_TRIS * 3];
      float[] sUv = new float[MAX_SHELL_TRIS * 6];
      float[] sSeam = new float[MAX_SHELL_TRIS * 3];
      byte[] sChunk = new byte[MAX_SHELL_TRIS];
      int[] sHash = new int[MAX_SHELL_TRIS];
      int sCount = 0;

      for (int i = 0; i < polys.size() && sCount < MAX_SHELL_TRIS; i++) {
         Poly p = polys.get(i);
         if (p.n < 3) {
            continue;
         }
         int cid = mapChunkId(p.bits);
         for (int k = 1; k < p.n - 1 && sCount < MAX_SHELL_TRIS; k++) {
            int o9 = sCount * 9, o6 = sCount * 6, o3 = sCount * 3;
            int[] vi = {0, k, k + 1};
            for (int v = 0; v < 3; v++) {
               int idx = vi[v];
               float vx = p.x[idx], vy = p.y[idx], vz = p.z[idx];
               sPos[o9 + v * 3] = vx;
               sPos[o9 + v * 3 + 1] = vy;
               sPos[o9 + v * 3 + 2] = vz;
               sUv[o6 + v * 2] = p.u[idx];
               sUv[o6 + v * 2 + 1] = p.v[idx];
               float minD = Float.MAX_VALUE;
               for (int pi = 0; pi < 3; pi++) {
                  float dd = Math.abs(vx * pNx[pi] + vy * pNy[pi] + vz * pNz[pi] - pD[pi]);
                  if (dd < minD) {
                     minD = dd;
                  }
               }
               sSeam[o3 + v] = Mth.clamp(1.0F - minD / SEAM_BAND, 0.0F, 1.0F);
            }
            sNorm[o3] = p.nx; sNorm[o3 + 1] = p.ny; sNorm[o3 + 2] = p.nz;
            sChunk[sCount] = (byte)cid;
            sHash[sCount] = p.hash ^ (cid * 131);
            sCount++;
         }
      }

      // 构建实心深渊断面 Cap（每道平面两侧以交线段质心扇形封口，彻底杜绝空心纸壳！）
      float[] cPos = new float[MAX_CAP_TRIS * 9];
      float[] cNorm = new float[MAX_CAP_TRIS * 3];
      float[] cUv = new float[MAX_CAP_TRIS * 6];
      byte[] cChunk = new byte[MAX_CAP_TRIS];
      int[] cHash = new int[MAX_CAP_TRIS];
      int cCount = 0;
      for (int pi = 0; pi < 3 && cCount < MAX_CAP_TRIS; pi++) {
         List<float[]> segs = capSegs.get(pi);
         if (segs.isEmpty()) {
            continue;
         }
         float cx = 0, cy = 0, cz = 0;
         for (int i = 0; i < segs.size(); i++) {
            float[] seg = segs.get(i);
            cx += seg[0] + seg[3];
            cy += seg[1] + seg[4];
            cz += seg[2] + seg[5];
         }
         float inv = 0.5F / segs.size();
         cx *= inv; cy *= inv; cz *= inv;
         float invR = 1.0F / Math.max(0.25F, w * 0.55F);
         for (int i = 0; i < segs.size() && cCount + 2 <= MAX_CAP_TRIS; i++) {
            float[] seg = segs.get(i);
            float ax = seg[0], ay = seg[1], az = seg[2], bx = seg[3], by = seg[4], bz = seg[5];
            float mx = (ax + bx + cx) / 3.0F, my = (ay + by + cy) / 3.0F, mz = (az + bz + cz) / 3.0F;
            int negChunk = classifyPoint(mx - pNx[pi] * 0.02F, my - pNy[pi] * 0.02F, mz - pNz[pi] * 0.02F, pNx, pNy, pNz, pD);
            int posChunk = classifyPoint(mx + pNx[pi] * 0.02F, my + pNy[pi] * 0.02F, mz + pNz[pi] * 0.02F, pNx, pNy, pNz, pD);
            cCount = pushCapTri(cPos, cNorm, cUv, cChunk, cHash, cCount, cx, cy, cz, ax, ay, az, bx, by, bz, pNx[pi], pNy[pi], pNz[pi], negChunk, invR, i * 17 + pi);
            cCount = pushCapTri(cPos, cNorm, cUv, cChunk, cHash, cCount, cx, cy, cz, bx, by, bz, ax, ay, az, -pNx[pi], -pNy[pi], -pNz[pi], posChunk, invR, i * 29 + pi);
         }
      }

      boolean hasSkin = skinTex != null && src.textureLocation != null;
      MultiSliceMesh mesh = new MultiSliceMesh(
         feetPos, skinTex, hasSkin, h,
         sCount, Arrays.copyOf(sPos, sCount * 9), Arrays.copyOf(sNorm, sCount * 3), Arrays.copyOf(sUv, sCount * 6),
         Arrays.copyOf(sSeam, sCount * 3), Arrays.copyOf(sChunk, sCount), Arrays.copyOf(sHash, sCount),
         cCount, Arrays.copyOf(cPos, cCount * 9), Arrays.copyOf(cNorm, cCount * 3), Arrays.copyOf(cUv, cCount * 6),
         Arrays.copyOf(cChunk, cCount), Arrays.copyOf(cHash, cCount)
      );

      // 计算每块质心与 6 方位凌迟错位方向（三层错角 60° + 左右对称，下层微扬防钻地）
      int[] counts = new int[MAX_CHUNKS];
      for (int t = 0; t < sCount; t++) {
         int cid = sChunk[t] & 7;
         if (cid < MAX_CHUNKS) {
            int o9 = t * 9;
            mesh.chunkCx[cid] += (sPos[o9] + sPos[o9 + 3] + sPos[o9 + 6]) / 3.0F;
            mesh.chunkCy[cid] += (sPos[o9 + 1] + sPos[o9 + 4] + sPos[o9 + 7]) / 3.0F;
            mesh.chunkCz[cid] += (sPos[o9 + 2] + sPos[o9 + 5] + sPos[o9 + 8]) / 3.0F;
            counts[cid]++;
         }
      }
      for (int c = 0; c < MAX_CHUNKS; c++) {
         if (counts[c] > 0) {
            mesh.chunkCx[c] /= counts[c];
            mesh.chunkCy[c] /= counts[c];
            mesh.chunkCz[c] /= counts[c];
         } else {
            mesh.chunkCy[c] = h * (0.2F + 0.3F * (c / 2));
         }
         int band = c / 2;
         int side = c & 1;
         double az = yawOffset + band * (FxMath.TAU / 6.0) + side * Math.PI + (rng.nextDouble() - 0.5) * 0.35;
         double elev = (band == 2 ? 0.52 : (band == 1 ? 0.24 : 0.10)) + (rng.nextDouble() - 0.5) * 0.14;
         Vector3f d = new Vector3f((float)(Math.cos(az) * Math.cos(elev)), (float)Math.sin(elev), (float)(Math.sin(az) * Math.cos(elev))).normalize();
         Vector3f ax = FxMath.randomUnit(rng);
         mesh.dirX[c] = d.x; mesh.dirY[c] = d.y; mesh.dirZ[c] = d.z;
         mesh.rotAx[c] = ax.x; mesh.rotAy[c] = ax.y; mesh.rotAz[c] = ax.z;
         mesh.speed[c] = 0.78F + rng.nextFloat() * 0.55F;
         mesh.spin[c] = (rng.nextBoolean() ? 1.0F : -1.0F) * (0.65F + rng.nextFloat() * 0.85F);
      }
      return mesh;
   }

   public void beginFrame() {
      this.activeBatchCount = 0;
      for (int i = 0; i < this.skinBatches.size(); i++) {
         this.skinBatches.get(i).discard();
      }
      this.capBatch.begin();
   }

   public void addMesh(FxFrame frame, MultiSliceMesh m, float post, float scale, float bp, float linkage, float alpha) {
      if (alpha <= 0.01F || post < 0.0F || post >= 24.5F || m.shellTris <= 0) {
         return;
      }
      float dissolve = FxMath.window(post, 8.8F, 24.0F);
      if (dissolve >= 0.995F) {
         return;
      }
      // 0..7.5t 悬停微裂 + 微颤；7.5..24t 咔嚓崩离翻滚
      float split1 = FxMath.easeOutCubic(FxMath.window(post, 1.4F, TerminusJudgementNode.SECOND_WAVE_TICK));
      float split2 = FxMath.easeOutCubic(FxMath.window(post, TerminusJudgementNode.SECOND_WAVE_TICK, 21.0F));
      float spread = (0.14F * split1 + 1.08F * split2) * scale;
      float lift = (0.04F * split1 + 0.36F * split2) * scale;
      float tremor = post < TerminusJudgementNode.SECOND_WAVE_TICK ? 0.016F * Mth.sin(frame.time * 72.0F) : 0.0F;
      float seamCharge = 1.0F - FxMath.window(post, 6.0F, 14.0F);
      float sp = Mth.clamp(split1 * 0.25F + split2 * 0.75F, 0.0F, 1.0F);

      boolean useSkin = m.hasSkin && m.skinTex != null;
      SkinBatch batch = this.acquireBatch(useSkin ? m.skinTex : null);
      if (batch == null) {
         return;
      }
      float ox = (float)(m.feetPos.x - frame.camera.x);
      float oy = (float)(m.feetPos.y - frame.camera.y);
      float oz = (float)(m.feetPos.z - frame.camera.z);
      int rMag = TerminusJudgementMeshBuilder.toByte(linkage);
      int bBlue = TerminusJudgementMeshBuilder.toByte(bp);
      int modeShell = useSkin ? 1 : 0;
      int uv2u = TerminusJudgementMeshBuilder.toByte(seamCharge * 0.65F);
      int uv2v = TerminusJudgementMeshBuilder.toByte(sp);

      BufferBuilder sb = batch.builder;
      for (int t = 0; t < m.shellTris; t++) {
         int cid = m.sChunk[t] & 7;
         float rnd = EntityMeshCapture.hashU32Float(m.sHash[t] + 17);
         float cellD = Mth.clamp(dissolve * 1.45F - rnd * 0.42F, 0.0F, 1.0F);
         if (cellD >= 0.995F) {
            continue;
         }
         float ca = alpha * (1.0F - cellD * cellD);
         int aVert = TerminusJudgementMeshBuilder.toByte(ca);
         int uv1v = TerminusJudgementMeshBuilder.toByte(cellD);
         float distM = spread * m.speed[cid] + ((cid & 1) == 0 ? tremor : -tremor);
         float tx = m.dirX[cid] * distM, ty = m.dirY[cid] * distM + lift * (0.65F + 0.35F * (cid & 1)), tz = m.dirZ[cid] * distM;
         float ang = m.spin[cid] * split2;
         float cosA = Mth.cos(ang), sinA = Mth.sin(ang);
         float ax = m.rotAx[cid], ay = m.rotAy[cid], az = m.rotAz[cid];
         float cx = m.chunkCx[cid], cy = m.chunkCy[cid], cz = m.chunkCz[cid];
         int o9 = t * 9, o6 = t * 6, o3 = t * 3;
         float fnx = rotX(m.sNorm[o3], m.sNorm[o3 + 1], m.sNorm[o3 + 2], ax, ay, az, cosA, sinA);
         float fny = rotY(m.sNorm[o3], m.sNorm[o3 + 1], m.sNorm[o3 + 2], ax, ay, az, cosA, sinA);
         float fnz = rotZ(m.sNorm[o3], m.sNorm[o3 + 1], m.sNorm[o3 + 2], ax, ay, az, cosA, sinA);
         for (int v = 0; v < 3; v++) {
            float rx = m.sPos[o9 + v * 3] - cx, ry = m.sPos[o9 + v * 3 + 1] - cy, rz = m.sPos[o9 + v * 3 + 2] - cz;
            float sc = 1.0F - cellD * 0.38F;
            float px = ox + cx + rotX(rx * sc, ry * sc, rz * sc, ax, ay, az, cosA, sinA) + tx;
            float py = oy + cy + rotY(rx * sc, ry * sc, rz * sc, ax, ay, az, cosA, sinA) + ty;
            float pz = oz + cz + rotZ(rx * sc, ry * sc, rz * sc, ax, ay, az, cosA, sinA) + tz;
            int gSeam = TerminusJudgementMeshBuilder.toByte(m.sSeam[o3 + v]);
            sb.addVertex(px, py, pz).setColor(rMag, gSeam, bBlue, aVert).setUv(m.sUv[o6 + v * 2], m.sUv[o6 + v * 2 + 1])
               .setUv1(modeShell, uv1v).setUv2(uv2u, uv2v).setNormal(fnx, fny, fnz);
         }
         batch.vertCount += 3;
      }

      BufferBuilder cb = this.capBatch.builder;
      for (int t = 0; t < m.capTris; t++) {
         int cid = m.cChunk[t] & 7;
         float rnd = EntityMeshCapture.hashU32Float(m.cHash[t] + 31);
         float cellD = Mth.clamp(dissolve * 1.45F - rnd * 0.42F, 0.0F, 1.0F);
         if (cellD >= 0.995F) {
            continue;
         }
         int aVert = TerminusJudgementMeshBuilder.toByte(alpha * (1.0F - cellD * cellD));
         int uv1v = TerminusJudgementMeshBuilder.toByte(cellD);
         float distM = spread * m.speed[cid] + ((cid & 1) == 0 ? tremor : -tremor);
         float tx = m.dirX[cid] * distM, ty = m.dirY[cid] * distM + lift * (0.65F + 0.35F * (cid & 1)), tz = m.dirZ[cid] * distM;
         float ang = m.spin[cid] * split2;
         float cosA = Mth.cos(ang), sinA = Mth.sin(ang);
         float ax = m.rotAx[cid], ay = m.rotAy[cid], az = m.rotAz[cid];
         float cx = m.chunkCx[cid], cy = m.chunkCy[cid], cz = m.chunkCz[cid];
         int o9 = t * 9, o6 = t * 6, o3 = t * 3;
         float fnx = rotX(m.cNorm[o3], m.cNorm[o3 + 1], m.cNorm[o3 + 2], ax, ay, az, cosA, sinA);
         float fny = rotY(m.cNorm[o3], m.cNorm[o3 + 1], m.cNorm[o3 + 2], ax, ay, az, cosA, sinA);
         float fnz = rotZ(m.cNorm[o3], m.cNorm[o3 + 1], m.cNorm[o3 + 2], ax, ay, az, cosA, sinA);
         for (int v = 0; v < 3; v++) {
            float rx = m.cPos[o9 + v * 3] - cx, ry = m.cPos[o9 + v * 3 + 1] - cy, rz = m.cPos[o9 + v * 3 + 2] - cz;
            float sc = 1.0F - cellD * 0.38F;
            float px = ox + cx + rotX(rx * sc, ry * sc, rz * sc, ax, ay, az, cosA, sinA) + tx;
            float py = oy + cy + rotY(rx * sc, ry * sc, rz * sc, ax, ay, az, cosA, sinA) + ty;
            float pz = oz + cz + rotZ(rx * sc, ry * sc, rz * sc, ax, ay, az, cosA, sinA) + tz;
            cb.addVertex(px, py, pz).setColor(rMag, 210, bBlue, aVert).setUv(m.cUv[o6 + v * 2], m.cUv[o6 + v * 2 + 1])
               .setUv1(2, uv1v).setUv2(uv2u, uv2v).setNormal(fnx, fny, fnz);
         }
         this.capBatch.vertCount += 3;
      }
   }

   /** 在切片真实三角形表面随机采样一点世界坐标，供 GPU 粒子逐寸化生消散。 */
   public static boolean sampleChunkSurface(MultiSliceMesh m, float post, float progress, RandomSource rng, float[] outPos) {
      if (m.shellTris <= 0) {
         return false;
      }
      int t = rng.nextInt(m.shellTris);
      int cid = m.sChunk[t] & 7;
      float split2 = FxMath.easeOutCubic(FxMath.window(post, TerminusJudgementNode.SECOND_WAVE_TICK, 21.0F));
      float spread = 0.14F + 1.08F * split2;
      float lift = 0.04F + 0.36F * split2;
      int o9 = t * 9;
      float r1 = rng.nextFloat(), r2 = rng.nextFloat();
      if (r1 + r2 > 1.0F) {
         r1 = 1.0F - r1;
         r2 = 1.0F - r2;
      }
      float r0 = 1.0F - r1 - r2;
      float vx = m.sPos[o9] * r0 + m.sPos[o9 + 3] * r1 + m.sPos[o9 + 6] * r2;
      float vy = m.sPos[o9 + 1] * r0 + m.sPos[o9 + 4] * r1 + m.sPos[o9 + 7] * r2;
      float vz = m.sPos[o9 + 2] * r0 + m.sPos[o9 + 5] * r1 + m.sPos[o9 + 8] * r2;
      float distM = spread * m.speed[cid] * (0.85F + 0.25F * progress);
      outPos[0] = (float)m.feetPos.x + vx + m.dirX[cid] * distM;
      outPos[1] = (float)m.feetPos.y + vy + m.dirY[cid] * distM + lift;
      outPos[2] = (float)m.feetPos.z + vz + m.dirZ[cid] * distM;
      return true;
   }

   public void uploadFrame() {
      for (int i = 0; i < this.activeBatchCount; i++) {
         this.skinBatches.get(i).upload();
      }
      this.capBatch.upload();
   }

   public boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return TerminusShaders.dankongEntityBody != null && this.drawInternal(TerminusShaders.dankongEntityBody, frame, ctx, false);
   }

   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return TerminusShaders.dankongEntityHdr != null && this.drawInternal(TerminusShaders.dankongEntityHdr, frame, ctx, true);
   }

   private boolean drawInternal(ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx, boolean hdr) {
      if (this.capBatch.vertCount <= 0 && this.activeBatchCount <= 0) {
         return false;
      }
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(!hdr);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      if (hdr) {
         RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      } else {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      }
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      shader.safeGetUniform("CamPos").set((float)frame.camera.x, (float)frame.camera.y, (float)frame.camera.z);

      boolean drew = false;
      for (int i = 0; i < this.activeBatchCount; i++) {
         SkinBatch b = this.skinBatches.get(i);
         if (b.vertCount > 0 && b.vbo != null) {
            bindAndDraw(shader, b.vbo, resolveTex(b.skinTex, ctx.blueNoiseTex()), ctx);
            drew = true;
         }
      }
      if (this.capBatch.vertCount > 0 && this.capBatch.vbo != null) {
         bindAndDraw(shader, this.capBatch.vbo, ctx.blueNoiseTex(), ctx);
         drew = true;
      }
      RenderSystem.depthMask(false);
      RenderSystem.disableDepthTest();
      RenderSystem.enableCull();
      return drew;
   }

   private static void bindAndDraw(ShaderInstance shader, VertexBuffer vbo, int skinId, EnginePipeline.RenderContext ctx) {
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", skinId);
      shader.setSampler("Sampler2", ctx.blueNoiseTex());
      vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private static int resolveTex(@Nullable ResourceLocation loc, int fallback) {
      if (loc == null) {
         return fallback;
      }
      AbstractTexture tex = Minecraft.getInstance().getTextureManager().getTexture(loc);
      return tex != null && tex.getId() > 0 ? tex.getId() : fallback;
   }

   @Nullable
   private SkinBatch acquireBatch(@Nullable ResourceLocation tex) {
      for (int i = 0; i < this.activeBatchCount; i++) {
         SkinBatch b = this.skinBatches.get(i);
         if ((b.skinTex == null && tex == null) || (b.skinTex != null && b.skinTex.equals(tex))) {
            return b;
         }
      }
      if (this.activeBatchCount >= MAX_SKIN_BATCHES) {
         return null;
      }
      SkinBatch b;
      if (this.activeBatchCount < this.skinBatches.size()) {
         b = this.skinBatches.get(this.activeBatchCount);
         b.skinTex = tex;
      } else {
         b = new SkinBatch(tex);
         this.skinBatches.add(b);
      }
      this.activeBatchCount++;
      b.begin();
      return b;
   }

   public void destroy() {
      for (int i = 0; i < this.skinBatches.size(); i++) {
         this.skinBatches.get(i).destroy();
      }
      this.skinBatches.clear();
      this.capBatch.destroy();
      this.activeBatchCount = 0;
   }

   // ───────────────────────────── Sutherland-Hodgman 裁剪辅助 ─────────────────────────────

   private static int mapChunkId(int bits) {
      int band = (bits & 2) == 0 ? 0 : ((bits & 1) == 0 ? 1 : 2);
      int side = (bits >> 2) & 1;
      return band * 2 + side;
   }

   private static int classifyPoint(float x, float y, float z, float[] nx, float[] ny, float[] nz, float[] d) {
      int bits = 0;
      for (int i = 0; i < 3; i++) {
         if (x * nx[i] + y * ny[i] + z * nz[i] >= d[i]) {
            bits |= (1 << i);
         }
      }
      return mapChunkId(bits);
   }

   private static void splitPoly(Poly in, float nx, float ny, float nz, float d, int bitIdx, List<Poly> out, List<float[]> capSegs) {
      if (in.n < 3) {
         return;
      }
      Poly pos = new Poly(in.nx, in.ny, in.nz, in.hash, in.bits | (1 << bitIdx));
      Poly neg = new Poly(in.nx, in.ny, in.nz, in.hash, in.bits);
      float ix0 = 0, iy0 = 0, iz0 = 0;
      int crossCount = 0;
      float[] seg = null;

      for (int i = 0; i < in.n; i++) {
         int j = (i + 1) % in.n;
         float x0 = in.x[i], y0 = in.y[i], z0 = in.z[i], u0 = in.u[i], v0 = in.v[i];
         float x1 = in.x[j], y1 = in.y[j], z1 = in.z[j], u1 = in.u[j], v1 = in.v[j];
         float d0 = x0 * nx + y0 * ny + z0 * nz - d;
         float d1 = x1 * nx + y1 * ny + z1 * nz - d;
         boolean in0 = d0 >= 0.0F, in1 = d1 >= 0.0F;
         if (in0) pos.add(x0, y0, z0, u0, v0); else neg.add(x0, y0, z0, u0, v0);
         if (in0 != in1) {
            float t = d0 / (d0 - d1);
            float mx = x0 + (x1 - x0) * t, my = y0 + (y1 - y0) * t, mz = z0 + (z1 - z0) * t;
            float mu = u0 + (u1 - u0) * t, mv = v0 + (v1 - v0) * t;
            pos.add(mx, my, mz, mu, mv);
            neg.add(mx, my, mz, mu, mv);
            if (crossCount == 0) {
               ix0 = mx; iy0 = my; iz0 = mz;
            } else if (crossCount == 1 && capSegs.size() < 256) {
               seg = new float[]{ix0, iy0, iz0, mx, my, mz};
            }
            crossCount++;
         }
      }
      if (pos.n >= 3) out.add(pos);
      if (neg.n >= 3) out.add(neg);
      if (seg != null) capSegs.add(seg);
   }

   private static int pushCapTri(
      float[] pos, float[] norm, float[] uv, byte[] chunk, int[] hash, int idx,
      float cx, float cy, float cz, float ax, float ay, float az, float bx, float by, float bz,
      float nx, float ny, float nz, int cid, float invR, int h
   ) {
      int o9 = idx * 9, o6 = idx * 6, o3 = idx * 3;
      pos[o9] = cx; pos[o9 + 1] = cy; pos[o9 + 2] = cz;
      pos[o9 + 3] = ax; pos[o9 + 4] = ay; pos[o9 + 5] = az;
      pos[o9 + 6] = bx; pos[o9 + 7] = by; pos[o9 + 8] = bz;
      norm[o3] = nx; norm[o3 + 1] = ny; norm[o3 + 2] = nz;
      uv[o6] = 0.0F; uv[o6 + 1] = 0.0F;
      uv[o6 + 2] = Mth.clamp((float)Math.sqrt((ax - cx) * (ax - cx) + (az - cz) * (az - cz)) * invR, 0.0F, 1.0F);
      uv[o6 + 3] = 1.0F;
      uv[o6 + 4] = Mth.clamp((float)Math.sqrt((bx - cx) * (bx - cx) + (bz - cz) * (bz - cz)) * invR, 0.0F, 1.0F);
      uv[o6 + 5] = 1.0F;
      chunk[idx] = (byte)cid;
      hash[idx] = h;
      return idx + 1;
   }

   private static float rotX(float x, float y, float z, float ax, float ay, float az, float c, float s) {
      float dot = ax * x + ay * y + az * z;
      return x * c + (ay * z - az * y) * s + ax * dot * (1.0F - c);
   }

   private static float rotY(float x, float y, float z, float ax, float ay, float az, float c, float s) {
      float dot = ax * x + ay * y + az * z;
      return y * c + (az * x - ax * z) * s + ay * dot * (1.0F - c);
   }

   private static float rotZ(float x, float y, float z, float ax, float ay, float az, float c, float s) {
      float dot = ax * x + ay * y + az * z;
      return z * c + (ax * y - ay * x) * s + az * dot * (1.0F - c);
   }

   private static final class Poly {
      final float[] x = new float[12], y = new float[12], z = new float[12], u = new float[12], v = new float[12];
      final float nx, ny, nz;
      final int hash;
      final int bits;
      int n;

      Poly(float nx, float ny, float nz, int hash) { this(nx, ny, nz, hash, 0); }
      Poly(float nx, float ny, float nz, int hash, int bits) { this.nx = nx; this.ny = ny; this.nz = nz; this.hash = hash; this.bits = bits; }
      void add(float px, float py, float pz, float pu, float pv) {
         if (this.n < 12) { this.x[this.n] = px; this.y[this.n] = py; this.z[this.n] = pz; this.u[this.n] = pu; this.v[this.n] = pv; this.n++; }
      }
   }

   private static final class SkinBatch {
      @Nullable ResourceLocation skinTex;
      @Nullable ByteBufferBuilder memory;
      @Nullable BufferBuilder builder;
      @Nullable VertexBuffer vbo;
      int vertCount;
      boolean building;

      SkinBatch(@Nullable ResourceLocation skinTex) { this.skinTex = skinTex; }
      void begin() {
         this.discard();
         if (this.memory == null) this.memory = new ByteBufferBuilder(131072);
         this.builder = new BufferBuilder(this.memory, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         this.building = true;
      }
      void upload() {
         if (!this.building) return;
         this.building = false;
         this.vbo = TerminusJudgementMeshBuilder.uploadSingle(this.builder, this.vbo);
         this.builder = null;
      }
      void discard() {
         if (this.building) {
            this.building = false;
            TerminusJudgementMeshBuilder.discardSingle(this.builder);
            this.builder = null;
         }
         this.vertCount = 0;
      }
      public void destroy() {
         this.discard();
         if (this.vbo != null) { this.vbo.close(); this.vbo = null; }
         if (this.memory != null) { this.memory.close(); this.memory = null; }
      }
   }
}
