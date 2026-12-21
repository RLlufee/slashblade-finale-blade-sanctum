package qwq.qingyi.annihilationblade.render_engine;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL33;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.render_engine.capture.ProceduralAssets;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.FxCompat;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gl.RenderFence;
import qwq.qingyi.annihilationblade.render_engine.target.FxTarget;
import qwq.qingyi.annihilationblade.render_engine.target.HandTarget;

/**
 * 第一人称独立真 HDR 手持刀光与 4 级局部 Bloom 管线（26.1.2 {@link EngineGlBackend} / {@link EngineShaderProgram} 版）。
 * <p>
 * 挂载于 {@code GameRenderer#renderItemInHand} 内部 {@code ItemInHandRenderer#renderHandsWithItems} 冲刷落盘之后，
 * 在独立 {@code RGBA16F} 离屏目标上重绘高能星芒与窄刃脊，经 4 级局部 Bloom + 可选水平微星芒后以 AgX 局部恒等回写主画面。
 */
public final class HandPostPass {
    public static final HandPostPass INSTANCE = new HandPostPass();

    public static final String DEFAULT_RENDERER_KEY = "stellaris";
    private static final int MAX_HAND_MESHES = 12;

    public static final class HandEntry {
        public final Matrix4f modelView = new Matrix4f();
        public final Matrix4f projection = new Matrix4f();
        public String rendererKey = DEFAULT_RENDERER_KEY;
        public WavefrontObject model;
        public String target;
        public Identifier texture;
        public int shaderMode;
        public float momentum;
    }

    public interface HandEntryRenderer {
        boolean allowDepthSlice();

        boolean drawHandEntry(
                HandEntry entry,
                EngineShaderProgram bladeHdr,
                int handDepthTex,
                int blackbodyTex,
                int blueNoiseTex,
                int noise3dTex
        );

        default boolean isShaderReady() {
            return EngineShaders.bladeCosmicReady();
        }

        @Nullable
        default EngineShaderProgram resolveBladeHdrShader() {
            return EngineShaders.bladeHdr;
        }

        default boolean resolveStreakTint(float[] outRgb) {
            return false;
        }
    }

    private final Map<String, HandEntryRenderer> entryRenderers = new ConcurrentHashMap<>();
    private final HandTarget targets = new HandTarget();
    private final List<HandEntry> pool = new ArrayList<>(MAX_HAND_MESHES);

    private int count;
    private boolean capturing;
    private boolean handFailed;
    private boolean loggedFailure;
    private int frameCounter;
    private int lastProcessedMeshes;

    private HandPostPass() {
    }

    public void registerEntryRenderer(@Nullable HandEntryRenderer renderer) {
        this.registerEntryRenderer(DEFAULT_RENDERER_KEY, renderer);
    }

    public void registerEntryRenderer(String rendererKey, @Nullable HandEntryRenderer renderer) {
        if (rendererKey == null || rendererKey.isEmpty()) {
            return;
        }
        if (renderer == null) {
            this.entryRenderers.remove(rendererKey);
        } else {
            this.entryRenderers.put(rendererKey, renderer);
        }
    }

    private boolean anyEntryRendererReady() {
        if (this.entryRenderers.isEmpty()) {
            return false;
        }
        for (HandEntryRenderer renderer : this.entryRenderers.values()) {
            if (renderer != null && renderer.isShaderReady()) {
                return true;
            }
        }
        return false;
    }

    /** 判定当前帧是否满足全部激活条件。 */
    public boolean shouldActivate() {
        EngineConfigSnapshot snap = EngineConfigSnapshot.current();
        if (this.handFailed || !EngineGlBackend.isOpenGlActive() || !snap.rendererEnabled() || !snap.firstPersonHandHdrBloom()) {
            return false;
        }
        if (FxCompat.shaderPackActive()) {
            return false;
        }
        if (!EngineShaders.handPostReady() || !this.anyEntryRendererReady() || EnginePipeline.depthCopyShader() == null) {
            return false;
        }
        return EnginePipeline.INSTANCE.quality().effectiveSpec().preset() != ModConfig.StellarisQualityPreset.FALLBACK;
    }

    public void beginHandCapture() {
        this.count = 0;
        this.capturing = this.shouldActivate();
    }

    public boolean isCapturing() {
        return this.capturing;
    }

    public void enqueueHandMesh(
            Matrix4f currentPose,
            Matrix4f handProj,
            WavefrontObject model,
            String target,
            Identifier texture,
            int shaderMode,
            float momentum
    ) {
        this.enqueueHandMesh(DEFAULT_RENDERER_KEY, currentPose, handProj, model, target, texture, shaderMode, momentum);
    }

    public void enqueueHandMesh(
            String rendererKey,
            Matrix4f currentPose,
            Matrix4f handProj,
            WavefrontObject model,
            String target,
            Identifier texture,
            int shaderMode,
            float momentum
    ) {
        if (!this.capturing || this.count >= MAX_HAND_MESHES || rendererKey == null || model == null || target == null || texture == null) {
            return;
        }
        HandEntry entry;
        if (this.count < this.pool.size()) {
            entry = this.pool.get(this.count);
        } else {
            entry = new HandEntry();
            this.pool.add(entry);
        }
        entry.rendererKey = rendererKey;
        entry.modelView.set(RenderSystem.getModelViewStack()).mul(currentPose);
        entry.projection.set(handProj);
        entry.model = model;
        entry.target = target;
        entry.texture = texture;
        entry.shaderMode = shaderMode;
        entry.momentum = momentum;
        this.count++;
    }

    /** 在第一人称手部全部刷出到主帧缓冲后立即执行独立真 HDR Bloom 与 AgX 局部回写。 */
    public void finishAndComposite(Minecraft mc) {
        this.capturing = false;
        if (this.count <= 0) {
            this.lastProcessedMeshes = 0;
            return;
        }
        if (mc == null || !this.shouldActivate()) {
            this.count = 0;
            this.lastProcessedMeshes = 0;
            return;
        }
        if (!ProceduralAssets.INSTANCE.ensureUploaded()) {
            this.count = 0;
            this.lastProcessedMeshes = 0;
            return;
        }

        RenderTarget main = mc.getMainRenderTarget();
        int mainColorTex = EngineGlBackend.colorTextureId(main);
        int mainDepthTex = EngineGlBackend.depthTextureId(main);
        if (main == null || mainColorTex <= 0 || mainDepthTex <= 0) {
            this.count = 0;
            this.lastProcessedMeshes = 0;
            return;
        }
        int width = Math.max(1, main.width);
        int height = Math.max(1, main.height);
        int processed = this.count;

        GlGuard guard = GlGuard.capture();
        try (RenderFence ignoredFence = RenderFence.enterWithProjection("stellaris_hand_hdr")) {
            GlGuard.syncBlendCache();
            EngineConfigSnapshot snap = EngineConfigSnapshot.current();
            int blackbodyTex = ProceduralAssets.INSTANCE.blackbodyLutTexture();
            int blueNoiseTex = ProceduralAssets.INSTANCE.blueNoiseTexture();
            int noise3dTex = ProceduralAssets.INSTANCE.noise3dTexture();

            // 1. 线性摄入主画面 -> backdrop (RGBA16F)
            this.targets.backdrop.ensure(width, height);
            this.targets.backdrop.bindWrite();
            EngineGlState.disableBlend();
            EngineGlState.disableDepthTest();
            EngineGlState.depthMask(false);
            EngineGlState.disableCull();
            EngineGlState.setShaderTexture(0, mainColorTex);
            EnginePipeline.INSTANCE.drawFullscreen(EngineShaders.sceneIngest, null, null, width, height);

            // 2. 保护性复制主深度 -> handDepth (R32F)
            this.copyMainDepthSafe(mainDepthTex, width, height);

            // 3. 在 handEmit 中重绘排队的第一人称高能刀光
            this.targets.handEmit.ensure(width, height);
            this.targets.handEmit.clear();
            this.targets.handEmit.bindWrite();
            EngineGlState.disableDepthTest();
            EngineGlState.depthMask(false);
            EngineGlState.disableCull();
            EngineGlState.enableBlend();
            EngineGlState.blendFunc(GL11.GL_ONE, GL11.GL_ONE);

            boolean drewAnyEmit = false;
            HandEntryRenderer primaryRenderer = null;
            boolean depthSliceActive = false;
            try {
                for (int i = 0; i < processed; i++) {
                    HandEntry e = this.pool.get(i);
                    HandEntryRenderer renderer = this.entryRenderers.get(e.rendererKey);
                    if (renderer == null || !renderer.isShaderReady()) {
                        continue;
                    }
                    EngineShaderProgram bladeHdr = renderer.resolveBladeHdrShader();
                    if (bladeHdr == null) {
                        continue;
                    }
                    boolean wantSlice = renderer.allowDepthSlice();
                    if (wantSlice != depthSliceActive) {
                        GL11.glDepthRange(0.0, wantSlice ? 0.05 : 1.0);
                        depthSliceActive = wantSlice;
                    }
                    if (renderer.drawHandEntry(e, bladeHdr, this.targets.handDepth.texture(), blackbodyTex, blueNoiseTex, noise3dTex)) {
                        drewAnyEmit = true;
                        if (primaryRenderer == null) {
                            primaryRenderer = renderer;
                        }
                    }
                }
            } finally {
                if (depthSliceActive) {
                    GL11.glDepthRange(0.0, 1.0);
                }
            }

            if (!drewAnyEmit) {
                this.lastProcessedMeshes = 0;
                return;
            }

            // 4. 4 级局部手部 Bloom
            int handBloomTex = this.runHandBloom(width, height);
            if (handBloomTex == 0) {
                handBloomTex = this.targets.handEmit.texture();
            }

            // 5. 可选 1/4 分辨率微变形水平星芒
            int handStreakTex = 0;
            if (snap.anamorphicStreaks() && EngineShaders.anamorphic != null) {
                handStreakTex = this.runHandMicroStreak(width, height);
            }

            // 6. AgX 局部恒等保真回写 -> mainRenderTarget
            EngineGlBackend.bindTargetWrite(main, true);
            EngineGlState.disableBlend();
            EngineGlState.disableDepthTest();
            EngineGlState.depthMask(false);
            EngineGlState.disableCull();

            EngineGlState.setShaderTexture(0, this.targets.backdrop.texture());
            EngineGlState.setShaderTexture(1, this.targets.handEmit.texture());
            EngineGlState.setShaderTexture(2, handBloomTex);
            EngineGlState.setShaderTexture(3, handStreakTex != 0 ? handStreakTex : handBloomTex);
            EngineGlState.setShaderTexture(4, blueNoiseTex);

            float bloomScale = Math.max(0.0F, Math.min(2.0F, snap.bloomStrength()));
            boolean hasStreak = handStreakTex != 0;
            float phase = EngineManager.activeBladePhase();
            float[] tintRgb = new float[]{
                    0.14F * (1.0F - phase) + 0.92F * phase,
                    0.88F * (1.0F - phase) + 0.32F * phase,
                    1.00F * (1.0F - phase) + 0.96F * phase
            };
            if (primaryRenderer != null) {
                primaryRenderer.resolveStreakTint(tintRgb);
            }

            EngineShaderProgram composite = EngineShaders.handComposite;
            composite.safeGetUniform("HandParams").set(
                    0.72F,
                    0.52F * bloomScale,
                    hasStreak ? (0.14F * bloomScale) : 0.0F,
                    (float) (++this.frameCounter & 1023)
            );
            composite.safeGetUniform("StreakTint").set(tintRgb[0], tintRgb[1], tintRgb[2], hasStreak ? 1.0F : 0.0F);
            EnginePipeline.INSTANCE.drawFullscreen(composite, null, null, width, height);
            this.lastProcessedMeshes = processed;
        } catch (Throwable throwable) {
            this.handFailed = true;
            this.lastProcessedMeshes = 0;
            if (!this.loggedFailure) {
                this.loggedFailure = true;
                AnnihilationBladeex.LOGGER.error(
                        "[Stellaris Engine] First-person Hand HDR Bloom failed and isolated cleanly; falling back until F3+T reload.",
                        throwable
                );
            }
        } finally {
            this.count = 0;
            guard.restore();
            EngineGlBackend.bindTargetWrite(main, true);
        }
    }

    private void copyMainDepthSafe(int mainDepthTex, int width, int height) {
        boolean samplerSupported = GlGuard.supportsSamplerObjects();
        int savedSampler0 = samplerSupported ? GL33.glGetIntegeri(GL33.GL_SAMPLER_BINDING, 0) : 0;
        int prevDepthCompareMode = GL11.GL_NONE;
        boolean depthCompareModified = false;
        try {
            if (samplerSupported && savedSampler0 != 0) {
                GL33.glBindSampler(0, 0);
            }
            int prevBound2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, mainDepthTex);
            prevDepthCompareMode = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE);
            if (prevDepthCompareMode != GL11.GL_NONE) {
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
                depthCompareModified = true;
            }
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevBound2d);

            this.targets.handDepth.ensure(width, height);
            this.targets.handDepth.bindWrite();
            EngineGlState.disableBlend();
            EngineGlState.disableDepthTest();
            EngineGlState.depthMask(false);
            EngineGlState.disableCull();
            EngineGlState.setShaderTexture(0, mainDepthTex);
            EngineShaderProgram depthCopy = EnginePipeline.depthCopyShader();
            if (depthCopy != null) {
                EnginePipeline.INSTANCE.drawFullscreen(depthCopy, null, null, width, height);
            }
        } finally {
            if (depthCompareModified) {
                int cur2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, mainDepthTex);
                GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, prevDepthCompareMode);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, cur2d);
            }
            if (samplerSupported) {
                GL33.glBindSampler(0, savedSampler0);
            }
        }
    }

    private int runHandBloom(int width, int height) {
        EngineShaderProgram down = EngineShaders.bloomDown;
        EngineShaderProgram up = EngineShaders.bloomUp;
        if (down == null || up == null) {
            return 0;
        }

        int levels = 0;
        int srcTex = this.targets.handEmit.texture();
        int srcW = width;
        int srcH = height;
        EngineGlState.disableBlend();

        for (int i = 0; i < HandTarget.HAND_BLOOM_LEVELS; i++) {
            int w = width >> (i + 1);
            int h = height >> (i + 1);
            if (w < 2 || h < 2) {
                break;
            }
            FxTarget target = this.targets.bloomDown[i];
            target.ensure(w, h);
            target.bindWrite();
            EngineGlState.setShaderTexture(0, srcTex);
            EngineGlState.setShaderTexture(1, srcTex);
            EngineGlState.setShaderTexture(2, srcTex);
            EngineGlState.setShaderTexture(3, srcTex);
            down.safeGetUniform("TexelSize").set(1.0F / srcW, 1.0F / srcH);
            down.safeGetUniform("HeavyUvMax").set(1.0F, 1.0F);
            down.safeGetUniform("ReliefUvMax").set(1.0F, 1.0F);
            down.safeGetUniform("Prefilter").set(i == 0 ? 1.0F : 0.0F);
            down.safeGetUniform("LayerWeights").set(1.0F, 0.0F, 0.0F, 0.0F);
            EnginePipeline.INSTANCE.drawFullscreen(down, null, null, w, h);
            srcTex = target.texture();
            srcW = w;
            srcH = h;
            levels++;
        }

        if (levels == 0) {
            return 0;
        }

        int lowerTex = this.targets.bloomDown[levels - 1].texture();
        int lowerW = this.targets.bloomDown[levels - 1].width();
        int lowerH = this.targets.bloomDown[levels - 1].height();
        for (int i = levels - 2; i >= 0; i--) {
            FxTarget target = this.targets.bloomUp[i];
            int tw = this.targets.bloomDown[i].width();
            int th = this.targets.bloomDown[i].height();
            target.ensure(tw, th);
            target.bindWrite();
            EngineGlState.setShaderTexture(0, lowerTex);
            EngineGlState.setShaderTexture(1, this.targets.bloomDown[i].texture());
            up.safeGetUniform("TexelSize").set(1.0F / lowerW, 1.0F / lowerH);
            float radius = i >= 1 ? 1.02F : 0.86F;
            float scatter = i >= 1 ? 0.62F : 0.48F;
            up.safeGetUniform("BlendParams").set(radius, scatter);
            EnginePipeline.INSTANCE.drawFullscreen(up, null, null, tw, th);
            lowerTex = target.texture();
            lowerW = tw;
            lowerH = th;
        }
        return lowerTex;
    }

    private int runHandMicroStreak(int width, int height) {
        EngineShaderProgram shader = EngineShaders.anamorphic;
        int sw = Math.max(4, width / 4);
        int sh = Math.max(4, height / 4);
        this.targets.streakA.ensure(sw, sh);
        this.targets.streakB.ensure(sw, sh);
        EngineGlState.disableBlend();

        int emitTex = this.targets.handEmit.texture();
        this.targets.streakA.bindWrite();
        EngineGlState.setShaderTexture(0, emitTex);
        EngineGlState.setShaderTexture(1, emitTex);
        EngineGlState.setShaderTexture(2, emitTex);
        EngineGlState.setShaderTexture(3, emitTex);
        shader.safeGetUniform("TexelSize").set(1.0F / sw, 1.0F / sh);
        shader.safeGetUniform("HeavyUvMax").set(1.0F, 1.0F);
        shader.safeGetUniform("ReliefUvMax").set(1.0F, 1.0F);
        shader.safeGetUniform("PassParams").set(0.0F, 1.85F, 0.0F, 0.0F);
        shader.safeGetUniform("LayerWeights").set(1.0F, 0.0F, 0.0F, 0.0F);
        EnginePipeline.INSTANCE.drawFullscreen(shader, null, null, sw, sh);

        float resScale = Math.max(0.5F, sw / 480.0F);
        float[] strides = new float[]{1.0F, 2.2F, 4.8F};
        float[] decays = new float[]{0.80F, 0.76F, 0.70F};
        boolean readA = true;
        for (int p = 0; p < strides.length; p++) {
            FxTarget src = readA ? this.targets.streakA : this.targets.streakB;
            FxTarget dst = readA ? this.targets.streakB : this.targets.streakA;
            dst.bindWrite();
            EngineGlState.setShaderTexture(0, src.texture());
            EngineGlState.setShaderTexture(1, src.texture());
            EngineGlState.setShaderTexture(2, src.texture());
            EngineGlState.setShaderTexture(3, src.texture());
            shader.safeGetUniform("TexelSize").set(1.0F / sw, 1.0F / sh);
            shader.safeGetUniform("HeavyUvMax").set(1.0F, 1.0F);
            shader.safeGetUniform("ReliefUvMax").set(1.0F, 1.0F);
            shader.safeGetUniform("PassParams").set(1.0F, strides[p] * resScale, decays[p], 0.0F);
            shader.safeGetUniform("LayerWeights").set(1.0F, 0.0F, 0.0F, 0.0F);
            EnginePipeline.INSTANCE.drawFullscreen(shader, null, null, sw, sh);
            readA = !readA;
        }
        return (readA ? this.targets.streakA : this.targets.streakB).texture();
    }

    public void onShadersReloaded() {
        this.handFailed = false;
        this.loggedFailure = false;
        this.count = 0;
        this.capturing = false;
        this.lastProcessedMeshes = 0;
    }

    public void release() {
        this.targets.destroyAll();
        this.count = 0;
        this.capturing = false;
        this.lastProcessedMeshes = 0;
    }

    public String statusTag() {
        EngineConfigSnapshot snap = EngineConfigSnapshot.current();
        if (this.handFailed) {
            return "FAILED(F3+T恢复)";
        }
        if (!snap.rendererEnabled()) {
            return "OFF(引擎关)";
        }
        if (!snap.firstPersonHandHdrBloom()) {
            return "OFF(配置关)";
        }
        if (FxCompat.shaderPackActive()) {
            return "IRIS-FALLBACK";
        }
        if (EnginePipeline.INSTANCE.quality().effectiveSpec().preset() == ModConfig.StellarisQualityPreset.FALLBACK) {
            return "FALLBACK";
        }
        if (!EngineShaders.handPostReady()) {
            return "SHADERS-WAIT";
        }
        return "ON(4级Bloom" + (snap.anamorphicStreaks() ? "+微星芒" : "") + ", meshes=" + this.lastProcessedMeshes + ")";
    }
}
