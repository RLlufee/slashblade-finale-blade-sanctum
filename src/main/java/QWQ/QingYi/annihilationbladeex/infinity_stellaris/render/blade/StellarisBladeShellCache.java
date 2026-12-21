package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.blade;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.client.renderer.model.obj.Face;
import mods.flammpfeil.slashblade.client.renderer.model.obj.GroupObject;
import mods.flammpfeil.slashblade.client.renderer.model.obj.TextureCoordinate;
import mods.flammpfeil.slashblade.client.renderer.model.obj.Vertex;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 无尽星空外轮廓星辉刃壳预烘焙缓存：
 * <ol>
 *   <li><b>3D 平滑法线星辉刃壳</b>：对 OBJ {@code blade} / {@code sheath} 分组执行空间哈希顶点焊接并累加面积加权平滑法线，
 *       沿平滑法线向外微扩构建连续无裂边的星辉壳，同步缓存 CPU 顶点表（供第一人称即绘）与静态 {@link VertexBuffer}（供 3D HDR 直绘）；</li>
 *   <li><b>2D 像素贪心合并轮廓壳</b>：读取刀体贴图 Alpha 轮廓，经 2D 贪心矩形合并压缩为极低面数（&lt;180 四边形）外晕网格，
 *       供物品栏 GUI 与掉落物 {@code item_blade} 呈现锐利星辉描边且零帧率开销。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisBladeShellCache {
   public static final StellarisBladeShellCache INSTANCE = new StellarisBladeShellCache();

   /** 每顶点 8 float: px, py, pz, u, v, nx, ny, nz。 */
   private static final int STRIDE = 8;
   /** 持久化复用的离堆顶点构建器，避免每次烘焙静态星辉壳 VBO 创建并丢弃原生 ByteBuffer。 */
   private static final ByteBufferBuilder VBO_BAKE_BYTE_BUFFER = new ByteBufferBuilder(65536);

   public static final class ShellMesh {
      final float[] verts;
      final int vertexCount;
      @Nullable VertexBuffer vbo;

      ShellMesh(float[] verts) {
         this.verts = verts;
         this.vertexCount = verts.length / STRIDE;
      }

      public boolean empty() {
         return this.vertexCount < 3;
      }

      public int triangleCount() {
         return this.vertexCount / 3;
      }

      /** 通过标准 Mojang {@link VertexConsumer} 写入当前矩阵栈（适用于第一人称手部与 2D GUI 即绘）。 */
      public void emitTo(VertexConsumer consumer, PoseStack poseStack, int r, int g, int b, int a) {
         if (this.empty()) {
            return;
         }
         Matrix4f pose = poseStack.last().pose();
         Matrix3f normalMat = poseStack.last().normal();
         Vector3f nScratch = new Vector3f();
         for (int i = 0; i < this.verts.length; i += STRIDE) {
            float px = this.verts[i];
            float py = this.verts[i + 1];
            float pz = this.verts[i + 2];
            float u = this.verts[i + 3];
            float v = this.verts[i + 4];
            nScratch.set(this.verts[i + 5], this.verts[i + 6], this.verts[i + 7]).mul(normalMat);
            float nLen2 = nScratch.lengthSquared();
            if (nLen2 > 1.0E-8F) {
               nScratch.mul(1.0F / (float)Math.sqrt(nLen2));
            } else {
               nScratch.set(0.0F, 0.0F, 1.0F);
            }
            consumer.addVertex(pose, px, py, pz)
               .setColor(r, g, b, a)
               .setUv(u, v)
               .setOverlay(OverlayTexture.NO_OVERLAY)
               .setLight(LightTexture.FULL_BRIGHT)
               .setNormal(nScratch.x, nScratch.y, nScratch.z);
         }
      }

      /** 确保并获取供 {@code EnginePipeline} HDR 通道直绘的静态 GPU VBO（需在渲染线程调用）。 */
      @Nullable
      public VertexBuffer ensureVbo() {
         if (this.empty()) {
            return null;
         }
         if (this.vbo != null) {
            return this.vbo;
         }
         RenderSystem.assertOnRenderThread();
         MeshData mesh = null;
         BufferBuilder bakeBuilder = new BufferBuilder(VBO_BAKE_BYTE_BUFFER, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         try {
            for (int i = 0; i < this.verts.length; i += STRIDE) {
               bakeBuilder.addVertex(this.verts[i], this.verts[i + 1], this.verts[i + 2])
                  .setColor(205, 248, 255, 255)
                  .setUv(this.verts[i + 3], this.verts[i + 4])
                  .setOverlay(OverlayTexture.NO_OVERLAY)
                  .setLight(LightTexture.FULL_BRIGHT)
                  .setNormal(this.verts[i + 5], this.verts[i + 6], this.verts[i + 7]);
            }
            mesh = bakeBuilder.build();
         } catch (Throwable throwable) {
            try {
               MeshData stray = bakeBuilder.build();
               if (stray != null) {
                  stray.close();
               }
            } catch (Throwable ignored) {
            }
            throw throwable;
         }
         if (mesh == null) {
            return null;
         }
         VertexBuffer created = new VertexBuffer(VertexBuffer.Usage.STATIC);
         created.bind();
         created.upload(mesh);
         VertexBuffer.unbind();
         this.vbo = created;
         return created;
      }

      void close() {
         if (this.vbo != null) {
            this.vbo.close();
            this.vbo = null;
         }
      }
   }

   private final Map<String, ShellMesh> mesh3dCache = new HashMap<>();
   private final Map<ResourceLocation, ShellMesh> greedy2dCache = new HashMap<>();

   private StellarisBladeShellCache() {
   }

   /** 获取指定 OBJ 分组的平滑法线 3D 外轮廓星辉壳（带惰性缓存，仅首帧构建一次）。 */
   public ShellMesh getOrBuild3DShell(WavefrontObject model, String groupName, float inflateAmount) {
      String key = System.identityHashCode(model) + ":" + groupName + ":" + Math.round(inflateAmount * 100.0F);
      ShellMesh existing = this.mesh3dCache.get(key);
      if (existing != null) {
         return existing;
      }
      ShellMesh built = buildSmoothedShell(model, groupName, inflateAmount);
      this.mesh3dCache.put(key, built);
      return built;
   }

   /** 获取指定贴图左下角图标区的 2D 像素贪心合并外轮廓壳（极低面数，专为物品栏与掉落物设计）。 */
   public ShellMesh getOrBuild2DGreedyShell(ResourceLocation texture) {
      ShellMesh existing = this.greedy2dCache.get(texture);
      if (existing != null) {
         return existing;
      }
      ShellMesh built = buildPixelGreedyShell(texture);
      this.greedy2dCache.put(texture, built);
      return built;
   }

   public void clear() {
      if (RenderSystem.isOnRenderThread()) {
         for (ShellMesh m : this.mesh3dCache.values()) {
            m.close();
         }
         for (ShellMesh m : this.greedy2dCache.values()) {
            m.close();
         }
      }
      this.mesh3dCache.clear();
      this.greedy2dCache.clear();
   }

   /** 顶点焊接 + 面积加权平滑法线 + 外扩构建零裂边 3D 星辉刃壳。 */
   private static ShellMesh buildSmoothedShell(WavefrontObject model, String groupName, float inflate) {
      GroupObject targetGroup = StellarisSlashBladeCompat.findGroup(model, groupName);
      List<Face> groupFaces = StellarisSlashBladeCompat.getGroupFaces(targetGroup);
      if (targetGroup == null || groupFaces.isEmpty()) {
         return new ShellMesh(new float[0]);
      }

      // 1. 量化空间坐标哈希焊接共位顶点，累加面积加权平滑法线（避免硬边裂口）
      Long2ObjectOpenHashMap<Vector3f> smoothNormals = new Long2ObjectOpenHashMap<>(groupFaces.size() * 2);
      Vector3f e1 = new Vector3f();
      Vector3f e2 = new Vector3f();
      Vector3f fn = new Vector3f();

      for (Face face : groupFaces) {
         if (face == null || face.vertices == null || face.vertices.length < 3) {
            continue;
         }
         Vertex v0 = face.vertices[0];
         Vertex v1 = face.vertices[1];
         Vertex v2 = face.vertices[2];
         e1.set(v1.x - v0.x, v1.y - v0.y, v1.z - v0.z);
         e2.set(v2.x - v0.x, v2.y - v0.y, v2.z - v0.z);
         e1.cross(e2, fn); // 叉积模长即 2× 三角形面积，天然提供面积加权
         for (Vertex v : face.vertices) {
            long posKey = packQuantizedPos(v.x, v.y, v.z);
            Vector3f acc = smoothNormals.get(posKey);
            if (acc == null) {
               acc = new Vector3f(fn);
               smoothNormals.put(posKey, acc);
            } else {
               acc.add(fn);
            }
         }
      }

      for (Vector3f acc : smoothNormals.values()) {
         float l2 = acc.lengthSquared();
         if (l2 > 1.0E-10F) {
            acc.mul(1.0F / (float)Math.sqrt(l2));
         } else {
            acc.set(0.0F, 1.0F, 0.0F);
         }
      }

      // 2. 扇形三角化并沿平滑法线外扩生成紧凑浮点顶点数组
      int triCount = 0;
      for (Face face : groupFaces) {
         if (face != null && face.vertices != null && face.vertices.length >= 3) {
            triCount += (face.vertices.length - 2);
         }
      }
      float[] out = new float[triCount * 3 * STRIDE];
      int cursor = 0;

      for (Face face : groupFaces) {
         if (face == null || face.vertices == null || face.vertices.length < 3) {
            continue;
         }
         int n = face.vertices.length;
         for (int t = 1; t < n - 1; t++) {
            int[] idx = new int[]{0, t, t + 1};
            for (int k = 0; k < 3; k++) {
               int vi = idx[k];
               Vertex v = face.vertices[vi];
               Vector3f sn = smoothNormals.get(packQuantizedPos(v.x, v.y, v.z));
               float nx = sn != null ? sn.x : 0.0F;
               float ny = sn != null ? sn.y : 1.0F;
               float nz = sn != null ? sn.z : 0.0F;
               float u = (face.textureCoordinates != null && vi < face.textureCoordinates.length) ? face.textureCoordinates[vi].u : 0.0F;
               float tv = (face.textureCoordinates != null && vi < face.textureCoordinates.length) ? face.textureCoordinates[vi].v : 0.0F;

               out[cursor++] = v.x + nx * inflate;
               out[cursor++] = v.y + ny * inflate;
               out[cursor++] = v.z + nz * inflate;
               out[cursor++] = u;
               out[cursor++] = tv;
               out[cursor++] = nx;
               out[cursor++] = ny;
               out[cursor++] = nz;
            }
         }
      }
      return new ShellMesh(out);
   }

   /**
    * 2D 像素级贪心合并轮廓星辉壳：
    * 将贴图左下角图标区（u∈[0..0.5], v∈[0.5..1.0]）降采样至 64×64 轮廓栅格，
    * 提取 4 邻域外边界像素并执行 2D 贪心矩形合并，映射至 {@code item_blade} 坐标系（[-70.7, 70.7]）。
    */
   private static ShellMesh buildPixelGreedyShell(ResourceLocation texture) {
      final int grid = 64;
      boolean[][] mask = new boolean[grid][grid];
      try {
         Optional<Resource> resOpt = Minecraft.getInstance().getResourceManager().getResource(texture);
         if (resOpt.isEmpty()) {
            return new ShellMesh(new float[0]);
         }
         try (InputStream in = resOpt.get().open(); NativeImage img = NativeImage.read(in)) {
            int w = img.getWidth();
            int h = img.getHeight();
            int halfW = Math.max(1, w / 2);
            int halfH = Math.max(1, h / 2);
            boolean[][] solid = new boolean[grid][grid];
            for (int gy = 0; gy < grid; gy++) {
               int py = Math.min(h - 1, halfH + (gy * halfH) / grid);
               for (int gx = 0; gx < grid; gx++) {
                  int px = Math.min(w - 1, (gx * halfW) / grid);
                  int abgr = img.getPixelRGBA(px, py);
                  int alpha = (abgr >>> 24) & 0xFF;
                  solid[gy][gx] = alpha > 24;
               }
            }
            // 仅保留 1 像素外扩张边界环（原透明但 4 邻域存在不透明像素），形成干净低面外晕轮廓
            for (int gy = 0; gy < grid; gy++) {
               for (int gx = 0; gx < grid; gx++) {
                  if (solid[gy][gx]) {
                     continue;
                  }
                  boolean touch = (gx > 0 && solid[gy][gx - 1])
                     || (gx + 1 < grid && solid[gy][gx + 1])
                     || (gy > 0 && solid[gy - 1][gx])
                     || (gy + 1 < grid && solid[gy + 1][gx]);
                  mask[gy][gx] = touch;
               }
            }
         }
      } catch (Throwable throwable) {
         AnnihilationBladeEX.LOGGER.warn("[Stellaris Blade] Failed to bake 2D greedy shell for {}: {}", texture, throwable.toString());
         return new ShellMesh(new float[0]);
      }

      // 2D 贪心合并矩形（Greedy Meshing）
      boolean[][] visited = new boolean[grid][grid];
      List<int[]> rects = new ArrayList<>(128);
      for (int y = 0; y < grid; y++) {
         for (int x = 0; x < grid; x++) {
            if (!mask[y][x] || visited[y][x]) {
               continue;
            }
            int rw = 1;
            while (x + rw < grid && mask[y][x + rw] && !visited[y][x + rw]) {
               rw++;
            }
            int rh = 1;
            outer:
            while (y + rh < grid) {
               for (int k = 0; k < rw; k++) {
                  if (!mask[y + rh][x + k] || visited[y + rh][x + k]) {
                     break outer;
                  }
               }
               rh++;
            }
            for (int dy = 0; dy < rh; dy++) {
               for (int dx = 0; dx < rw; dx++) {
                  visited[y + dy][x + dx] = true;
               }
            }
            rects.add(new int[]{x, y, rw, rh});
         }
      }

      if (rects.isEmpty()) {
         return new ShellMesh(new float[0]);
      }

      // 映射到 item_blade 图标平面坐标 X[-72, 72], Y[-72, 72], Z=-4.8（置于图标后微偏层防 Z-Fighting）
      float[] out = new float[rects.size() * 6 * STRIDE];
      int cursor = 0;
      float span = 144.0F;
      float zPlane = -4.8F;
      for (int[] r : rects) {
         float u0 = r[0] / (float)grid;
         float u1 = (r[0] + r[2]) / (float)grid;
         float v0 = r[1] / (float)grid;
         float v1 = (r[1] + r[3]) / (float)grid;
         float x0 = (u0 - 0.5F) * span;
         float x1 = (u1 - 0.5F) * span;
         float y0 = (0.5F - v0) * span;
         float y1 = (0.5F - v1) * span;

         cursor = put2DVert(out, cursor, x0, y0, zPlane, u0, v0);
         cursor = put2DVert(out, cursor, x0, y1, zPlane, u0, v1);
         cursor = put2DVert(out, cursor, x1, y1, zPlane, u1, v1);
         cursor = put2DVert(out, cursor, x0, y0, zPlane, u0, v0);
         cursor = put2DVert(out, cursor, x1, y1, zPlane, u1, v1);
         cursor = put2DVert(out, cursor, x1, y0, zPlane, u1, v0);
      }
      return new ShellMesh(out);
   }

   private static int put2DVert(float[] out, int c, float x, float y, float z, float u, float v) {
      out[c++] = x;
      out[c++] = y;
      out[c++] = z;
      out[c++] = u;
      out[c++] = v;
      out[c++] = 0.0F;
      out[c++] = 0.0F;
      out[c++] = 1.0F;
      return c;
   }

   private static long packQuantizedPos(float x, float y, float z) {
      long qx = Math.round(x * 100.0F) & 0x1FFFFFL;
      long qy = Math.round(y * 100.0F) & 0x1FFFFFL;
      long qz = Math.round(z * 100.0F) & 0x1FFFFFL;
      return (qx << 42) | (qy << 21) | qz;
   }
}
