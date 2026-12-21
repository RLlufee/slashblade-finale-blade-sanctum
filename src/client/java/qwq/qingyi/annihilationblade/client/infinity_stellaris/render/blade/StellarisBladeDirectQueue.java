package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.util.ArrayList;
import java.util.List;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.capture.ProceduralAssets;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gl.HandCompat;

/**
 * MC 26.1.2 无尽星空刀身原生 OpenGL 着色器直绘队列（{@link EngineHookRegistry.DirectBladeFlushHook}）。
 * <p>
 * 绕过 MC 26.1.2 原版封闭的 {@code RenderPipeline} 静态 Uniform 白名单限制，
 * 在 {@code GameRenderer#renderItemInHand}（第一人称，于 {@code HandPostPass} 之前）与
 * {@code LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN}（3D 世界，于深度捕获之前）分别将本帧排队的
 * 6~8 层 64³ Noise3D 体积星云封腔刀身、四分频护手光环、刀鞘符文环与退让锐边刃壳直接绘制到主帧缓冲（含完整深度写入）。
 */
public final class StellarisBladeDirectQueue implements EngineHookRegistry.DirectBladeFlushHook {
    public static final StellarisBladeDirectQueue INSTANCE = new StellarisBladeDirectQueue();

    private static final int MAX_ENTRIES = 24;

    private static final class Entry {
        final Matrix4f modelView = new Matrix4f();
        final Matrix4f projection = new Matrix4f();
        WavefrontObject model;
        String target;
        Identifier texture;
        StellarisBladeRenderTypes.BladeVariant variant;
        float momentum;
        boolean shellOnly;
        float shellInflate;
        StellarisBladeRenderTypes.ShellVariant shellVariant;
    }

    private final List<Entry> firstPersonPool = new ArrayList<>(MAX_ENTRIES);
    private final List<Entry> worldPool = new ArrayList<>(MAX_ENTRIES);
    private int fpCount;
    private int worldCount;

    private StellarisBladeDirectQueue() {
    }

    @Override
    public String hookId() {
        return "stellaris_blade_direct";
    }

    @Override
    public void beginWorldFrame() {
        this.worldCount = 0;
    }

    public void clearAll() {
        this.fpCount = 0;
        this.worldCount = 0;
    }

    public void enqueueFirstPerson(
            Matrix4f viewSpaceModelView,
            Matrix4f handProjection,
            WavefrontObject model,
            String target,
            Identifier texture,
            StellarisBladeRenderTypes.BladeVariant variant,
            float momentum
    ) {
        if (this.fpCount >= MAX_ENTRIES || model == null || target == null || texture == null || variant == null) {
            return;
        }
        Entry e = acquire(this.firstPersonPool, this.fpCount++);
        e.modelView.set(viewSpaceModelView);
        e.projection.set(handProjection);
        e.model = model;
        e.target = target;
        e.texture = texture;
        e.variant = variant;
        e.momentum = momentum;
        e.shellOnly = false;
        e.shellInflate = 0.0F;
        e.shellVariant = null;
    }

    public void enqueueFirstPersonFallbackShell(
            Matrix4f viewSpaceModelView,
            Matrix4f handProjection,
            WavefrontObject model,
            String target,
            Identifier texture,
            float inflate,
            float momentum
    ) {
        if (this.fpCount >= MAX_ENTRIES || model == null || target == null || texture == null) {
            return;
        }
        Entry e = acquire(this.firstPersonPool, this.fpCount++);
        e.modelView.set(viewSpaceModelView);
        e.projection.set(handProjection);
        e.model = model;
        e.target = target;
        e.texture = texture;
        e.variant = null;
        e.momentum = momentum;
        e.shellOnly = true;
        e.shellInflate = inflate;
        e.shellVariant = StellarisBladeRenderTypes.ShellVariant.FIRST_PERSON_HALO;
    }

    public void enqueueWorld(
            Matrix4f viewSpaceModelView,
            WavefrontObject model,
            String target,
            Identifier texture,
            StellarisBladeRenderTypes.BladeVariant variant,
            float momentum
    ) {
        if (this.worldCount >= MAX_ENTRIES || model == null || target == null || texture == null || variant == null) {
            return;
        }
        Entry e = acquire(this.worldPool, this.worldCount++);
        e.modelView.set(viewSpaceModelView);
        e.projection.identity();
        e.model = model;
        e.target = target;
        e.texture = texture;
        e.variant = variant;
        e.momentum = momentum;
        e.shellOnly = false;
        e.shellInflate = 0.0F;
        e.shellVariant = null;
    }

    private static Entry acquire(List<Entry> pool, int index) {
        if (index < pool.size()) {
            return pool.get(index);
        }
        Entry entry = new Entry();
        pool.add(entry);
        return entry;
    }

    @Override
    public void flushFirstPerson(Minecraft mc) {
        int count = this.fpCount;
        this.fpCount = 0;
        if (count <= 0 || mc == null || !EngineGlBackend.isOpenGlActive() || !EngineShaders.bladeCosmicReady()) {
            return;
        }
        RenderTarget main = mc.getMainRenderTarget();
        if (main == null) {
            return;
        }
        flushBatch(mc, main, this.firstPersonPool, count, null, true);
    }

    @Override
    public void flushWorld(Matrix4f view, Matrix4f projection) {
        int count = this.worldCount;
        this.worldCount = 0;
        if (count <= 0 || projection == null || !EngineGlBackend.isOpenGlActive() || !EngineShaders.bladeCosmicReady()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getMainRenderTarget() == null) {
            return;
        }
        flushBatch(mc, mc.getMainRenderTarget(), this.worldPool, count, projection, false);
    }

    private static void flushBatch(
            Minecraft mc,
            RenderTarget target,
            List<Entry> entries,
            int count,
            Matrix4f overrideProjection,
            boolean isFirstPersonBatch
    ) {
        int lightmapTex = resolveLightmapTex(mc);
        boolean assetsReady = ProceduralAssets.INSTANCE.tryUploadNonBlocking();
        int noise3dTex = assetsReady ? ProceduralAssets.INSTANCE.noise3dTexture() : 0;

        GlGuard guard = GlGuard.capture();
        boolean depthRangeSliced = false;
        try {
            GlGuard.syncBlendCache();
            EngineGlBackend.bindTargetWrite(target, true);
            EngineGlState.enableDepthTest();
            EngineGlState.depthFunc(GL11.GL_LEQUAL);
            EngineGlState.disableCull();

            // 两趟绘制：第一趟先绘实体刀身/刀鞘（写深度），第二趟绘发光护手环与锐边退让壳（不写深度，半透/加法混合）
            for (int pass = 0; pass < 2; pass++) {
                boolean translucentPass = (pass == 1);
                for (int i = 0; i < count; i++) {
                    Entry e = entries.get(i);
                    boolean isTranslucentEntry = e.shellOnly || (e.variant != null && e.variant.additiveLuminous);
                    if (isTranslucentEntry != translucentPass) {
                        continue;
                    }

                    boolean wantSlice = isFirstPersonBatch
                            && StellarisBladeRenderTypes.allowFirstPersonDepthSlice()
                            && (e.shellOnly
                                    ? (e.shellVariant != null && e.shellVariant.firstPersonDepthSlice)
                                    : (e.variant != null && e.variant.firstPersonDepthSlice));
                    if (wantSlice != depthRangeSliced) {
                        GL11.glDepthRange(0.0, wantSlice ? 0.05 : 1.0);
                        depthRangeSliced = wantSlice;
                    }

                    Matrix4f proj = overrideProjection != null ? overrideProjection : e.projection;
                    if (proj.m00() == 0.0F && proj.m11() == 0.0F) {
                        proj = HandCompat.currentHandProjection;
                    }

                    if (e.shellOnly) {
                        drawShellEntry(e, proj);
                    } else {
                        drawBladeEntry(e, proj, lightmapTex, noise3dTex);
                    }
                }
            }
        } finally {
            if (depthRangeSliced) {
                GL11.glDepthRange(0.0, 1.0);
            }
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
            guard.restore();
        }
    }

    private static void drawBladeEntry(Entry e, Matrix4f proj, int lightmapTex, int noise3dTex) {
        int texId = EngineGlBackend.glTextureId(e.texture);
        if (texId <= 0) {
            return;
        }
        EngineVertexBuffer vbo = StellarisBladeRenderQueue.getOrBakeBladeVbo(e.model, e.target);
        if (vbo == null || vbo.isInvalid()) {
            return;
        }

        EngineShaderProgram shader = e.variant.additiveLuminous
                ? (EngineShaders.bladeLuminous != null ? EngineShaders.bladeLuminous : EngineShaders.bladeCosmic)
                : EngineShaders.bladeCosmic;
        if (shader == null || shader.isClosed()) {
            return;
        }

        EngineGlState.enableBlend();
        if (e.variant.additiveLuminous) {
            EngineGlState.depthMask(false);
            EngineGlState.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO);
        } else {
            EngineGlState.depthMask(true);
            EngineGlState.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        }

        int lmTex = lightmapTex > 0 ? lightmapTex : texId;
        EngineGlState.setShaderTexture(0, texId);
        shader.setSampler("Sampler0", texId);
        shader.setSampler("Sampler1", texId);
        shader.setSampler("Sampler2", lmTex);
        StellarisBladeRenderTypes.applyBladeUniforms(
                shader,
                e.variant.shaderMode,
                e.variant.gui,
                false,
                e.variant.firstPersonDepthSlice,
                e.momentum
        );
        shader.setDefaultUniforms(e.modelView, proj);

        vbo.bind();
        shader.apply();
        try {
            if (noise3dTex > 0) {
                EnginePipeline.bindNoise3D(shader.getId(), noise3dTex);
            }
            vbo.draw();
        } finally {
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
            shader.clear();
            EngineVertexBuffer.unbind();
        }
    }

    private static void drawShellEntry(Entry e, Matrix4f proj) {
        EngineShaderProgram shellShader = EngineShaders.bladeShell;
        if (shellShader == null || shellShader.isClosed()) {
            return;
        }
        int texId = EngineGlBackend.glTextureId(e.texture);
        if (texId <= 0) {
            return;
        }
        StellarisBladeShellCache.ShellMesh shell = StellarisBladeShellCache.INSTANCE.getOrBuild3DShell(e.model, e.target, e.shellInflate);
        EngineVertexBuffer vbo = shell.ensureVbo();
        if (vbo == null || vbo.isInvalid()) {
            return;
        }

        EngineGlState.depthMask(false);
        EngineGlState.enableBlend();
        EngineGlState.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO);
        EngineGlState.setShaderTexture(0, texId);
        shellShader.setSampler("Sampler0", texId);
        shellShader.setSampler("Sampler1", texId);
        StellarisBladeRenderTypes.applyShellUniforms(shellShader, e.shellVariant.shellMode, false, e.momentum);
        shellShader.setDefaultUniforms(e.modelView, proj);

        vbo.bind();
        shellShader.apply();
        try {
            vbo.draw();
        } finally {
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
            shellShader.clear();
            EngineVertexBuffer.unbind();
        }
    }

    private static int resolveLightmapTex(Minecraft mc) {
        if (mc == null || mc.gameRenderer == null) {
            return 0;
        }
        int id = EngineGlBackend.glTextureId(mc.gameRenderer.levelLightmap());
        if (id > 0) {
            return id;
        }
        return EngineGlBackend.glTextureId(mc.gameRenderer.lightmap());
    }
}
