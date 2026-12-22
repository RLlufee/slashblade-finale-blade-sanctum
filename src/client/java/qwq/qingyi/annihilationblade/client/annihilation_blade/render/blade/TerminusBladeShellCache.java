package qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mods.flammpfeil.slashblade.client.renderer.model.obj.Face;
import mods.flammpfeil.slashblade.client.renderer.model.obj.GroupObject;
import mods.flammpfeil.slashblade.client.renderer.model.obj.TextureCoordinate;
import mods.flammpfeil.slashblade.client.renderer.model.obj.Vertex;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.SlashBladeRenderCompat;

/**
 * 湮灭之刃外轮廓冷锐刃壳预烘焙缓存（空间哈希顶点焊接 + 面积加权平滑法线微扩，MC 26.1.2 适配版）。
 */
public final class TerminusBladeShellCache {
    public static final TerminusBladeShellCache INSTANCE = new TerminusBladeShellCache();

    private static final int STRIDE = 8; // px, py, pz, u, v, nx, ny, nz
    private static final ByteBufferBuilder VBO_BAKE_MEMORY = new ByteBufferBuilder(65536);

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

        public void emitTo(VertexConsumer consumer, PoseStack poseStack, int r, int g, int b, int a) {
            if (this.empty()) {
                return;
            }
            Matrix4f pose = poseStack.last().pose();
            Matrix3f normalMat = poseStack.last().normal();
            Vector3f nScratch = new Vector3f();
            for (int i = 0; i < this.verts.length; i += STRIDE) {
                nScratch.set(this.verts[i + 5], this.verts[i + 6], this.verts[i + 7]).mul(normalMat);
                float nLen2 = nScratch.lengthSquared();
                if (nLen2 > 1.0E-8F) {
                    nScratch.mul(1.0F / (float) Math.sqrt(nLen2));
                } else {
                    nScratch.set(0.0F, 0.0F, 1.0F);
                }
                consumer.addVertex(pose, this.verts[i], this.verts[i + 1], this.verts[i + 2])
                        .setColor(r, g, b, a)
                        .setUv(this.verts[i + 3], this.verts[i + 4])
                        .setOverlay(OverlayTexture.NO_OVERLAY)
                        .setLight(LightCoordsUtil.FULL_BRIGHT)
                        .setNormal(nScratch.x, nScratch.y, nScratch.z);
            }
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
            MeshData rb = null;
            BufferBuilder builder = new BufferBuilder(VBO_BAKE_MEMORY, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
            try {
                for (int i = 0; i < this.verts.length; i += STRIDE) {
                    builder.addVertex(this.verts[i], this.verts[i + 1], this.verts[i + 2])
                            .setColor(185, 240, 255, 255)
                            .setUv(this.verts[i + 3], this.verts[i + 4])
                            .setOverlay(OverlayTexture.NO_OVERLAY)
                            .setLight(LightCoordsUtil.FULL_BRIGHT)
                            .setNormal(this.verts[i + 5], this.verts[i + 6], this.verts[i + 7]);
                }
                rb = builder.build();
            } catch (Throwable throwable) {
                try {
                    MeshData stray = builder.build();
                    if (stray != null) {
                        stray.close();
                    }
                } catch (Throwable ignored) {
                }
                throw throwable;
            }
            if (rb == null) {
                return null;
            }
            EngineVertexBuffer created = new EngineVertexBuffer();
            try {
                created.bind();
                created.upload(rb);
            } finally {
                EngineVertexBuffer.unbind();
            }
            this.vbo = created;
            return created;
        }

        void closeGpu() {
            if (this.vbo != null) {
                EngineVertexBuffer toClose = this.vbo;
                this.vbo = null;
                if (RenderSystem.isOnRenderThread()) {
                    toClose.close();
                } else {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) {
                        mc.execute(toClose::close);
                    }
                }
            }
        }
    }

    private static final ShellMesh EMPTY = new ShellMesh(new float[0]);
    private final Map<String, ShellMesh> shell3dCache = new HashMap<>();

    private TerminusBladeShellCache() {
    }

    public ShellMesh getOrBuild3DShell(@Nullable WavefrontObject model, @Nullable String target, float inflate) {
        if (model == null || target == null || target.isEmpty()) {
            return EMPTY;
        }
        String key = System.identityHashCode(model) + ":" + target + ":" + Math.round(inflate * 100.0F);
        ShellMesh existing = this.shell3dCache.get(key);
        if (existing != null) {
            return existing;
        }
        ShellMesh built = buildSmoothShell(model, target, inflate);
        this.shell3dCache.put(key, built);
        return built;
    }

    private static ShellMesh buildSmoothShell(WavefrontObject model, String target, float inflate) {
        GroupObject group = SlashBladeRenderCompat.findGroup(model, target);
        if (group == null) {
            return EMPTY;
        }
        List<Face> faces = SlashBladeRenderCompat.getGroupFaces(group);
        if (faces.isEmpty()) {
            return EMPTY;
        }

        // 仅对刃身段（质心 X < -42.5）构建微扩外刃壳，剔除刀镡与刀柄
        boolean bladeOnlyFilter = "blade".equalsIgnoreCase(target) || "blade_damaged".equalsIgnoreCase(target);
        Long2ObjectOpenHashMap<float[]> weldedNormals = new Long2ObjectOpenHashMap<>(256);
        int triCount = 0;
        for (Face face : faces) {
            if (face == null || face.vertices == null || face.vertices.length < 3) {
                continue;
            }
            if (bladeOnlyFilter && !isBladeBodyFace(face.vertices)) {
                continue;
            }
            Vertex v0 = face.vertices[0];
            Vertex v1 = face.vertices[1];
            Vertex v2 = face.vertices[2];
            float e1x = v1.x - v0.x, e1y = v1.y - v0.y, e1z = v1.z - v0.z;
            float e2x = v2.x - v0.x, e2y = v2.y - v0.y, e2z = v2.z - v0.z;
            float fnx = e1y * e2z - e1z * e2y;
            float fny = e1z * e2x - e1x * e2z;
            float fnz = e1x * e2y - e1y * e2x;
            for (Vertex v : face.vertices) {
                long posKey = quantizeKey(v.x, v.y, v.z);
                float[] acc = weldedNormals.get(posKey);
                if (acc == null) {
                    acc = new float[3];
                    weldedNormals.put(posKey, acc);
                }
                acc[0] += fnx;
                acc[1] += fny;
                acc[2] += fnz;
            }
            triCount += face.vertices.length - 2;
        }
        if (triCount <= 0) {
            return EMPTY;
        }

        for (float[] acc : weldedNormals.values()) {
            float l2 = acc[0] * acc[0] + acc[1] * acc[1] + acc[2] * acc[2];
            if (l2 > 1.0E-10F) {
                float inv = 1.0F / (float) Math.sqrt(l2);
                acc[0] *= inv;
                acc[1] *= inv;
                acc[2] *= inv;
            } else {
                acc[0] = 0.0F;
                acc[1] = 1.0F;
                acc[2] = 0.0F;
            }
        }

        float[] out = new float[triCount * 3 * STRIDE];
        int cursor = 0;
        for (Face face : faces) {
            if (face == null || face.vertices == null || face.vertices.length < 3) {
                continue;
            }
            if (bladeOnlyFilter && !isBladeBodyFace(face.vertices)) {
                continue;
            }
            Vertex[] vs = face.vertices;
            TextureCoordinate[] uvs = face.textureCoordinates;
            for (int t = 1; t < vs.length - 1; t++) {
                cursor = writeInflatedVertex(out, cursor, vs[0], uvs, 0, weldedNormals, inflate);
                cursor = writeInflatedVertex(out, cursor, vs[t], uvs, t, weldedNormals, inflate);
                cursor = writeInflatedVertex(out, cursor, vs[t + 1], uvs, t + 1, weldedNormals, inflate);
            }
        }
        return new ShellMesh(out);
    }

    private static boolean isBladeBodyFace(Vertex[] vertices) {
        float sumX = 0.0F;
        for (Vertex v : vertices) {
            sumX += v.x;
        }
        return (sumX / vertices.length) < -42.5F;
    }

    private static int writeInflatedVertex(
            float[] out, int cursor, Vertex v, @Nullable TextureCoordinate[] uvs, int idx,
            Long2ObjectOpenHashMap<float[]> weldedNormals, float inflate
    ) {
        float[] n = weldedNormals.get(quantizeKey(v.x, v.y, v.z));
        float nx = n != null ? n[0] : 0.0F;
        float ny = n != null ? n[1] : 1.0F;
        float nz = n != null ? n[2] : 0.0F;
        float u = (uvs != null && idx < uvs.length && uvs[idx] != null) ? uvs[idx].u : 0.0F;
        float tv = (uvs != null && idx < uvs.length && uvs[idx] != null) ? uvs[idx].v : 0.0F;

        out[cursor++] = v.x + nx * inflate;
        out[cursor++] = v.y + ny * inflate;
        out[cursor++] = v.z + nz * inflate;
        out[cursor++] = u;
        out[cursor++] = tv;
        out[cursor++] = nx;
        out[cursor++] = ny;
        out[cursor++] = nz;
        return cursor;
    }

    private static long quantizeKey(float x, float y, float z) {
        long qx = Math.round(x * 20.0F) & 0x1FFFFFL;
        long qy = Math.round(y * 20.0F) & 0x1FFFFFL;
        long qz = Math.round(z * 20.0F) & 0x1FFFFFL;
        return (qx << 42) | (qy << 21) | qz;
    }

    public void clear() {
        for (ShellMesh mesh : this.shell3dCache.values()) {
            mesh.closeGpu();
        }
        this.shell3dCache.clear();
    }
}
