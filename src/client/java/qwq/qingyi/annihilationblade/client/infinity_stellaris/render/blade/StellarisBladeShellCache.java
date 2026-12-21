package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import mods.flammpfeil.slashblade.client.renderer.model.obj.Face;
import mods.flammpfeil.slashblade.client.renderer.model.obj.GroupObject;
import mods.flammpfeil.slashblade.client.renderer.model.obj.Vertex;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;

/**
 * 无尽星空外轮廓星辉刃壳预烘焙缓存（MC 26.1.2 {@link EngineVertexBuffer} / {@link DefaultVertexFormat#ENTITY} 适配版）。
 */
public final class StellarisBladeShellCache {
    public static final StellarisBladeShellCache INSTANCE = new StellarisBladeShellCache();

    private static final int FULL_BRIGHT = 0x00F000F0;
    private static final int STRIDE = 8;
    private static final ByteBufferBuilder VBO_BAKE_BYTE_BUFFER = new ByteBufferBuilder(65536);

    public static final class ShellMesh {
        final float[] verts;
        final int vertexCount;
        @Nullable EngineVertexBuffer vbo;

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

        @Nullable
        public EngineVertexBuffer ensureVbo() {
            if (this.empty()) {
                return null;
            }
            if (this.vbo != null && !this.vbo.isInvalid()) {
                return this.vbo;
            }
            RenderSystem.assertOnRenderThread();
            MeshData mesh = null;
            BufferBuilder bakeBuilder = new BufferBuilder(VBO_BAKE_BYTE_BUFFER, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
            try {
                for (int i = 0; i < this.verts.length; i += STRIDE) {
                    bakeBuilder.addVertex(this.verts[i], this.verts[i + 1], this.verts[i + 2])
                            .setColor(205, 248, 255, 255)
                            .setUv(this.verts[i + 3], this.verts[i + 4])
                            .setOverlay(OverlayTexture.NO_OVERLAY)
                            .setLight(FULL_BRIGHT)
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
            EngineVertexBuffer created = new EngineVertexBuffer();
            created.bind();
            created.upload(mesh);
            EngineVertexBuffer.unbind();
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
    private final Map<Identifier, ShellMesh> greedy2dCache = new HashMap<>();

    private StellarisBladeShellCache() {
    }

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

    public ShellMesh getOrBuild2DGreedyShell(Identifier texture) {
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

    private static ShellMesh buildSmoothedShell(WavefrontObject model, String groupName, float inflate) {
        GroupObject targetGroup = StellarisSlashBladeCompat.findGroup(model, groupName);
        List<Face> groupFaces = StellarisSlashBladeCompat.getGroupFaces(targetGroup);
        if (targetGroup == null || groupFaces.isEmpty()) {
            return new ShellMesh(new float[0]);
        }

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
            e1.cross(e2, fn);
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
                acc.mul(1.0F / (float) Math.sqrt(l2));
            } else {
                acc.set(0.0F, 1.0F, 0.0F);
            }
        }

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

    private static ShellMesh buildPixelGreedyShell(Identifier texture) {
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
                        int argb = img.getPixel(px, py);
                        int alpha = (argb >>> 24) & 0xFF;
                        solid[gy][gx] = alpha > 24;
                    }
                }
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
            AnnihilationBladeex.LOGGER.warn("[Stellaris Blade] Failed to bake 2D greedy shell for {}: {}", texture, throwable.toString());
            return new ShellMesh(new float[0]);
        }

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

        float[] out = new float[rects.size() * 6 * STRIDE];
        int cursor = 0;
        float span = 144.0F;
        float zPlane = -4.8F;
        for (int[] r : rects) {
            float u0 = r[0] / (float) grid;
            float u1 = (r[0] + r[2]) / (float) grid;
            float v0 = r[1] / (float) grid;
            float v1 = (r[1] + r[3]) / (float) grid;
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
