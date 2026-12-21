package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.void_dominion;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.VoidDominionPattern;
import QWQ.QingYi.annihilationbladeex.render_engine.FxMath;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.EntityMeshCapture;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 SE 6「虚无权域·万象湮灭」数据模型、分级预算与公共几何编码工具。
 * <p>
 * 彻底解决旧版 {@code MAX_VISUAL_TARGETS = 16} 与配置 {@code maxTargets = 64..160} 脱节的问题：
 * <ul>
 *   <li><b>Tier 0（0..15 近景核心）</b>：全量高精 {@code EntityMeshCapture} + 14 层切片蒸发 + 3D 角标 + 45° 折角引线（前 10）+ 铭牌 + 3 条 {@code [REDACTED]} 封条 + 粒子；</li>
 *   <li><b>Tier 1（16..47 中景）</b>：轻量 {@code lightweight=true} 实体切片 + 简化角标 + 2 条封条（省引线防蜘蛛网）；</li>
 *   <li><b>Tier 2（48..159 远景海怪）</b>：水平删除线 + 1 条简化封条 + GPU 粒子爆散，160 只全部有反馈。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusVoidDominionNode {
   public static final int TIER0_LIMIT = 16;
   public static final int TIER0_LEADER_LIMIT = 10;
   public static final int TIER1_LIMIT = 48;
   public static final int MAX_TRACKED_TARGETS = 160;
   public static final int MAX_DARK_VOXELS = 320;
   public static final int MAX_GROUND_STAMPS = 16;

   /** 空地调试沙盒预设模式（供 {@code /terminus debug test void_dominion <mode>} 调用）。 */
   public enum DebugMode {
      NONE,
      FULL,
      CATALOG,
      SWEEP,
      COLLAPSE,
      CRT,
      RESTORE,
      OUTSIDE,
      CROWD,
      LINKAGE
   }

   /** 单个被编目/删档的目标快照。 */
   static final class TargetEntry {
      final int entityId;
      final int catalogIndex; // 1..99 显示用序号
      final float seed01;
      Vec3 foot;
      Vec3 center;
      float width;
      float height;
      int eraseTick;
      int impactAge = -1;
      int tier; // 0, 1, 2
      boolean synthetic; // 调试空地靶体
      boolean soundPlayed;
      boolean particlesBurst;
      @Nullable EntityMeshCapture.CapturedMesh mesh;
      /** 与 {@code mesh.triCount} 等长，每三角低 3 位标记需隐藏的对角线（保留纯净矩形方块棱）。 */
      @Nullable byte[] edgeHideMasks;
      DarkVoxel[] darkVoxels = new DarkVoxel[0];

      TargetEntry(int entityId, int catalogIndex, Vec3 foot, float width, float height, int eraseTick, float seed01, boolean synthetic) {
         this.entityId = entityId;
         this.catalogIndex = catalogIndex;
         this.foot = foot;
         this.width = Math.max(0.45F, width);
         this.height = Math.max(0.85F, height);
         this.center = foot.add(0.0, this.height * 0.5, 0.0);
         this.eraseTick = eraseTick;
         this.seed01 = seed01;
         this.synthetic = synthetic;
      }

      void assignMesh(@Nullable EntityMeshCapture.CapturedMesh captured) {
         this.mesh = captured;
         if (captured == null || captured.triCount <= 0) {
            this.edgeHideMasks = null;
            return;
         }
         this.edgeHideMasks = computeQuadDiagonalMasks(captured);
      }

      void allocateDarkVoxels(RandomSource random, int count, float scale) {
         if (count <= 0) {
            return;
         }
         this.darkVoxels = new DarkVoxel[count];
         for (int i = 0; i < count; i++) {
            Vector3f dir = FxMath.randomUnit(random);
            float lift = random.nextFloat() * this.height * 0.85F;
            Vec3 offset = new Vec3(dir.x * this.width * 0.48, lift - this.height * 0.40, dir.z * this.width * 0.48);
            double spd = 0.03 + random.nextDouble() * 0.075;
            Vec3 vel = new Vec3(dir.x * spd, 0.04 + random.nextDouble() * 0.10, dir.z * spd);
            float sz = (0.042F + random.nextFloat() * 0.064F) * scale;
            this.darkVoxels[i] = new DarkVoxel(offset, vel, sz, random.nextFloat() * FxMath.TAU, random.nextFloat() * 0.18F + 0.04F);
         }
      }
   }

   /** 暗墨对比体素残骸（与 HDR {@code GpuParticles} 瓷白粒子形成极简黑白碎块雨）。 */
   record DarkVoxel(Vec3 offset, Vec3 velocity, float size, float phase, float spinRate) {
      Vec3 position(float age, int impactAge, Vec3 targetCenter, Vec3 domeCenter) {
         float elapsed = Math.max(0.0F, age - impactAge - 2.6F);
         float driftT = (float)(1.0 - Math.exp(-elapsed * 0.11)) / 0.11F;
         Vec3 p = targetCenter.add(this.offset).add(this.velocity.scale(driftT));
         if (age < VoidDominionPattern.COLLAPSE_TICK || impactAge < 0) {
            return p;
         }
         float collapse = FxMath.easeInCubic(FxMath.window(age, VoidDominionPattern.COLLAPSE_TICK, VoidDominionPattern.ZERO_SNAP_TICK - 1.0F));
         double dx = p.x - domeCenter.x;
         double dy = p.y - domeCenter.y;
         double dz = p.z - domeCenter.z;
         double swirl = collapse * (1.85 + 0.75 * Math.sin(this.phase));
         double cs = Math.cos(swirl);
         double sn = Math.sin(swirl);
         double shrink = 1.0 - collapse;
         return new Vec3(
            domeCenter.x + (dx * cs - dz * sn) * shrink,
            domeCenter.y + dy * shrink,
            domeCenter.z + (dx * sn + dz * cs) * shrink
         );
      }
   }

   /**
    * 检测共面相邻三角形共享的四边形内部对角线，隐藏后使实体呈现纯净矩形建筑 CAD 线框（消除杂乱 X 斜线）。
    */
   static byte[] computeQuadDiagonalMasks(EntityMeshCapture.CapturedMesh mesh) {
      int n = mesh.triCount;
      byte[] masks = new byte[n];
      float[] pos = mesh.triPos;
      float[] norm = mesh.triNorm;
      // 成对扫描（Minecraft quad 提交顺序保证相邻两三角同属一四边形）
      for (int i = 0; i + 1 < n; i++) {
         int ni0 = i * 3;
         int ni1 = (i + 1) * 3;
         float ndot = norm[ni0] * norm[ni1] + norm[ni0 + 1] * norm[ni1 + 1] + norm[ni0 + 2] * norm[ni1 + 2];
         if (ndot < 0.96F) {
            continue;
         }
         int sharedA0 = -1, sharedA1 = -1;
         int sharedB0 = -1, sharedB1 = -1;
         int shared = 0;
         for (int a = 0; a < 3; a++) {
            int pa = i * 9 + a * 3;
            for (int b = 0; b < 3; b++) {
               int pb = (i + 1) * 9 + b * 3;
               float dx = pos[pa] - pos[pb];
               float dy = pos[pa + 1] - pos[pb + 1];
               float dz = pos[pa + 2] - pos[pb + 2];
               if (dx * dx + dy * dy + dz * dz < 1.0E-5F) {
                  if (shared == 0) {
                     sharedA0 = a;
                     sharedB0 = b;
                  } else if (shared == 1) {
                     sharedA1 = a;
                     sharedB1 = b;
                  }
                  shared++;
                  break;
               }
            }
         }
         if (shared == 2) {
            int oppA = 3 - sharedA0 - sharedA1;
            int oppB = 3 - sharedB0 - sharedB1;
            masks[i] |= (byte)(1 << oppA);
            masks[i + 1] |= (byte)(1 << oppB);
            i++; // 跳过已配对的另一半
         }
      }
      return masks;
   }

   // ───────────────────────────── 公共顶点打包与 VBO 工具 ─────────────────────────────

   static int packUv1(int partId, int codeOrSeedByte) {
      return (partId & 15) | ((codeOrSeedByte & 255) << 4);
   }

   static int packUv1(int partId, float seed01) {
      return packUv1(partId, Math.round(Mth.clamp(seed01, 0.0F, 1.0F) * 255.0F));
   }

   static int packU14(float v) {
      return Math.round(Mth.clamp(v, 0.0F, 1.0F) * 16383.0F);
   }

   static int toByte(float v) {
      return Math.round(Mth.clamp(v, 0.0F, 1.0F) * 255.0F);
   }

   static void emitVert(
      BufferBuilder bb,
      float x, float y, float z,
      int r, int g, int b, int a,
      float u, float v,
      int uv1x, int uv1y, int uv2x, int uv2y,
      float nx, float ny, float nz
   ) {
      bb.addVertex(x, y, z)
         .setColor(r, g, b, a)
         .setUv(u, v)
         .setUv1(uv1x, uv1y)
         .setUv2(uv2x, uv2y)
         .setNormal(nx, ny, nz);
   }

   /** 输出面向相机的单段锐利丝带四边形（2 三角形）。 */
   static void emitCameraRibbon(
      BufferBuilder bb,
      Vector3f a, Vector3f b,
      float halfWidth,
      float u0, float u1,
      int r, int g, int blue, int alpha,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      float dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
      float len2 = dx * dx + dy * dy + dz * dz;
      if (len2 < 1.0E-8F || halfWidth <= 1.0E-5F || alpha <= 0) {
         return;
      }
      // a, b 为相机相对坐标，视线近似指向中点反方向
      float mx = (a.x + b.x) * 0.5F;
      float my = (a.y + b.y) * 0.5F;
      float mz = (a.z + b.z) * 0.5F;
      float sx = dy * mz - dz * my;
      float sy = dz * mx - dx * mz;
      float sz = dx * my - dy * mx;
      float sLen2 = sx * sx + sy * sy + sz * sz;
      if (sLen2 < 1.0E-10F) {
         sx = 1.0F; sy = 0.0F; sz = 0.0F;
      } else {
         float inv = halfWidth / (float)Math.sqrt(sLen2);
         sx *= inv; sy *= inv; sz *= inv;
      }
      emitVert(bb, a.x - sx, a.y - sy, a.z - sz, r, g, blue, alpha, u0, 0.0F, uv1x, uv1y, uv2x, uv2y, 0.0F, 1.0F, 0.0F);
      emitVert(bb, a.x + sx, a.y + sy, a.z + sz, r, g, blue, alpha, u0, 1.0F, uv1x, uv1y, uv2x, uv2y, 0.0F, 1.0F, 0.0F);
      emitVert(bb, b.x + sx, b.y + sy, b.z + sz, r, g, blue, alpha, u1, 1.0F, uv1x, uv1y, uv2x, uv2y, 0.0F, 1.0F, 0.0F);

      emitVert(bb, a.x - sx, a.y - sy, a.z - sz, r, g, blue, alpha, u0, 0.0F, uv1x, uv1y, uv2x, uv2y, 0.0F, 1.0F, 0.0F);
      emitVert(bb, b.x + sx, b.y + sy, b.z + sz, r, g, blue, alpha, u1, 1.0F, uv1x, uv1y, uv2x, uv2y, 0.0F, 1.0F, 0.0F);
      emitVert(bb, b.x - sx, b.y - sy, b.z - sz, r, g, blue, alpha, u1, 0.0F, uv1x, uv1y, uv2x, uv2y, 0.0F, 1.0F, 0.0F);
   }

   /** 输出双面四边形（2 三角形）。 */
   static void emitQuad(
      BufferBuilder bb,
      float ax, float ay, float az, float ua, float va,
      float bx, float by, float bz, float ub, float vb,
      float cx, float cy, float cz, float uc, float vc,
      float dx, float dy, float dz, float ud, float vd,
      int r, int g, int blue, int alpha,
      int uv1x, int uv1y, int uv2x, int uv2y,
      float nx, float ny, float nz
   ) {
      emitVert(bb, ax, ay, az, r, g, blue, alpha, ua, va, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
      emitVert(bb, bx, by, bz, r, g, blue, alpha, ub, vb, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
      emitVert(bb, cx, cy, cz, r, g, blue, alpha, uc, vc, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
      emitVert(bb, ax, ay, az, r, g, blue, alpha, ua, va, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
      emitVert(bb, cx, cy, cz, r, g, blue, alpha, uc, vc, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
      emitVert(bb, dx, dy, dz, r, g, blue, alpha, ud, vd, uv1x, uv1y, uv2x, uv2y, nx, ny, nz);
   }

   static float distHalfWidth(Vector3f rel, float minWorld, float perMeter) {
      return Math.max(minWorld, rel.length() * perMeter);
   }

   @Nullable
   static VertexBuffer uploadSingle(@Nullable BufferBuilder bb, @Nullable VertexBuffer vbo, boolean[] outHasData) {
      return uploadSingle(bb, vbo, outHasData, null);
   }

   @Nullable
   static VertexBuffer uploadSingle(@Nullable BufferBuilder bb, @Nullable VertexBuffer vbo, boolean[] outHasData, @Nullable int[] outVertexCount) {
      if (bb == null) {
         outHasData[0] = false;
         if (outVertexCount != null) outVertexCount[0] = 0;
         return vbo;
      }
      MeshData rb = bb.build();
      if (rb == null) {
         outHasData[0] = false;
         if (outVertexCount != null) outVertexCount[0] = 0;
         return vbo;
      }
      int verts = 0;
      try {
         verts = rb.drawState().vertexCount();
      } catch (Throwable ignored) {
         verts = -1;
      }
      if (vbo == null) {
         vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      try {
         vbo.bind();
         vbo.upload(rb);
         outHasData[0] = true;
         if (outVertexCount != null) outVertexCount[0] = verts;
      } finally {
         VertexBuffer.unbind();
      }
      return vbo;
   }

   static void discardSingle(@Nullable BufferBuilder bb) {
      if (bb != null) {
         try {
            MeshData rb = bb.build();
            if (rb != null) {
               rb.close();
            }
         } catch (Throwable ignored) {
         }
      }
   }

   static void closeVbo(@Nullable VertexBuffer vbo) {
      if (vbo != null) {
         vbo.close();
      }
   }
}
