package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;

/**
 * 3D 世界无尽星空刀身 HDR 泛光静态 VBO 队列（MC 26.1.2 {@link EngineVertexBuffer} / {@link EngineShaderProgram} 适配版）。
 */
public final class StellarisBladeRenderQueue {
    private static final int MAX_CAPTURES_PER_FRAME = 16;

    private static final class Entry {
        final Matrix4f viewSpaceModel = new Matrix4f();
        WavefrontObject model;
        String target;
        Identifier texture;
        int shaderMode;
        float momentum;
        boolean includeShell;
        float shellInflate;
    }

    private static final List<Entry> POOL = new ArrayList<>(MAX_CAPTURES_PER_FRAME);
    private static int count;
    private static final Map<String, EngineVertexBuffer> STATIC_VBO_CACHE = new HashMap<>();
    private static final ByteBufferBuilder BAKE_BYTE_BUFFER = new ByteBufferBuilder(65536);

    private StellarisBladeRenderQueue() {
    }

    public static void beginWorldFrame() {
        count = 0;
    }

    public static boolean hasPending() {
        return count > 0;
    }

    public static int pendingCount() {
        return count;
    }

    public static void clearVboCache() {
        if (RenderSystem.isOnRenderThread()) {
            for (EngineVertexBuffer vbo : STATIC_VBO_CACHE.values()) {
                if (vbo != null) {
                    vbo.close();
                }
            }
        }
        STATIC_VBO_CACHE.clear();
    }

    public static void enqueue(
            Matrix4f currentPose,
            WavefrontObject model,
            String target,
            Identifier texture,
            int shaderMode,
            float momentum,
            boolean includeShell,
            float shellInflate
    ) {
        if (count >= MAX_CAPTURES_PER_FRAME || model == null || target == null || texture == null) {
            return;
        }
        Entry e;
        if (count < POOL.size()) {
            e = POOL.get(count);
        } else {
            e = new Entry();
            POOL.add(e);
        }
        e.viewSpaceModel.set(currentPose);
        e.model = model;
        e.target = target;
        e.texture = texture;
        e.shaderMode = shaderMode;
        e.momentum = momentum;
        e.includeShell = includeShell;
        e.shellInflate = shellInflate;
        count++;
    }

    /** 按 {@code (model, target)} 惰性烘焙并缓存静态 {@link EngineVertexBuffer}（供 3D 世界直绘、HDR 与第一人称手部共用）。 */
    @Nullable
    public static EngineVertexBuffer getOrBakeBladeVbo(WavefrontObject model, String target) {
        String key = System.identityHashCode(model) + ":" + target;
        EngineVertexBuffer existing = STATIC_VBO_CACHE.get(key);
        if (existing != null && !existing.isInvalid()) {
            return existing;
        }
        RenderSystem.assertOnRenderThread();
        MeshData mesh = null;
        BufferBuilder bakeBuilder = new BufferBuilder(BAKE_BYTE_BUFFER, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
        try {
            boolean emitted = StellarisSlashBladeCompat.emitGroupTriangles(bakeBuilder, model, target);
            mesh = bakeBuilder.build();
            if (!emitted) {
                if (mesh != null) {
                    mesh.close();
                }
                return null;
            }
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
        EngineVertexBuffer vbo = new EngineVertexBuffer();
        vbo.bind();
        vbo.upload(mesh);
        EngineVertexBuffer.unbind();
        STATIC_VBO_CACHE.put(key, vbo);
        return vbo;
    }

    /** 于 {@code EnginePipeline} Stage 2a 绑定的线性 {@code hdrGeo} 中以真加法执行 3D 刀身 >0.65 高能补绘。 */
    public static boolean flushIntoHdrGeo(FxFrame frame, EnginePipeline.RenderContext ctx) {
        if (count <= 0 || EngineShaders.bladeHdr == null) {
            return false;
        }
        EngineShaderProgram cosmicHdr = EngineShaders.bladeHdr;
        EngineShaderProgram shellHdr = EngineShaders.bladeShellHdr;
        boolean drewAny = false;

        EngineGlState.disableDepthTest();
        EngineGlState.depthMask(false);
        EngineGlState.disableCull();
        EngineGlState.enableBlend();
        EngineGlState.blendFunc(GL11.GL_ONE, GL11.GL_ONE);

        for (int i = 0; i < count; i++) {
            Entry e = POOL.get(i);
            float tx = e.viewSpaceModel.m30();
            float ty = e.viewSpaceModel.m31();
            float tz = e.viewSpaceModel.m32();
            if (tx * tx + ty * ty + tz * tz > 96.0F * 96.0F) {
                continue;
            }

            int texId = EngineGlBackend.glTextureId(e.texture);
            if (texId <= 0) {
                continue;
            }

            EngineVertexBuffer bladeVbo = getOrBakeBladeVbo(e.model, e.target);
            if (bladeVbo != null) {
                EngineGlState.setShaderTexture(0, texId);
                cosmicHdr.setSampler("Sampler0", texId);
                cosmicHdr.setSampler("Sampler1", ctx.depthTex());
                cosmicHdr.setSampler("Sampler2", texId);
                cosmicHdr.setSampler("Sampler3", ctx.blackbodyTex());
                cosmicHdr.setSampler("Sampler4", ctx.blueNoiseTex());
                StellarisBladeRenderTypes.applyBladeUniforms(cosmicHdr, e.shaderMode, false, true, false, e.momentum);
                cosmicHdr.setDefaultUniforms(e.viewSpaceModel, frame.projection);
                bladeVbo.bind();
                cosmicHdr.apply();
                try {
                    EnginePipeline.bindNoise3D(cosmicHdr.getId(), ctx.noise3dTex());
                    bladeVbo.draw();
                    drewAny = true;
                } finally {
                    GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
                    cosmicHdr.clear();
                    EngineVertexBuffer.unbind();
                }
            }

            if (e.includeShell && shellHdr != null) {
                StellarisBladeShellCache.ShellMesh shell = StellarisBladeShellCache.INSTANCE.getOrBuild3DShell(e.model, e.target, e.shellInflate);
                EngineVertexBuffer vbo = shell.ensureVbo();
                if (vbo != null) {
                    shellHdr.setSampler("Sampler0", texId);
                    shellHdr.setSampler("Sampler1", ctx.depthTex());
                    StellarisBladeRenderTypes.applyShellUniforms(shellHdr, 0, true, e.momentum);
                    shellHdr.setDefaultUniforms(e.viewSpaceModel, frame.projection);
                    vbo.bind();
                    shellHdr.apply();
                    try {
                        vbo.draw();
                        drewAny = true;
                    } finally {
                        shellHdr.clear();
                        EngineVertexBuffer.unbind();
                    }
                }
            }
        }

        count = 0;
        return drewAny;
    }
}
