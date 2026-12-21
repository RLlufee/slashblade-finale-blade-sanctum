package qwq.qingyi.annihilationblade.render.client.pipeline;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.render.client.core.FxInstance;
import qwq.qingyi.annihilationblade.render.client.core.FxPass;
import qwq.qingyi.annihilationblade.render.client.core.FxScreenState;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.FxGeometry;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.FxCompat;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gl.SharedDepthProvider;
import qwq.qingyi.annihilationblade.render_engine.target.FxTarget;

/**
 * 旧版特效专属渲染管线（26.1.2 {@link EngineGlBackend} / {@link EngineShaderProgram} / {@link GlGuard} 适配版）。
 * <p>
 * 同时向 {@link EnginePipeline} 提供跨管线共享的 R32F 场景深度拷贝（支持 Reverse-Z 硬件兼容）。
 */
public final class FxPipeline {
    public static final FxPipeline INSTANCE = new FxPipeline();
    private static final int BLOOM_LEVELS = 6;
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final Identifier FLOW_NOISE =
            Identifier.fromNamespaceAndPath(AnnihilationBladeex.MOD_ID, "textures/fx/fx_flow_noise.png");

    private final FxTarget depth = new FxTarget(FxTarget.Format.R32F);
    private final FxTarget body = new FxTarget(FxTarget.Format.RGBA16F);
    private final FxTarget fx = new FxTarget(FxTarget.Format.RGBA16F);
    private final FxTarget volume = new FxTarget(FxTarget.Format.RGBA16F);
    private final FxTarget sceneA = new FxTarget(FxTarget.Format.RGBA8);
    private final FxTarget sceneB = new FxTarget(FxTarget.Format.RGBA8);
    private final FxTarget[] bloomDown = new FxTarget[BLOOM_LEVELS];
    private final FxTarget[] bloomUp = new FxTarget[BLOOM_LEVELS];

    private EngineVertexBuffer fullscreenVbo;
    private boolean depthCaptured;
    private boolean failed;
    private boolean loggedFailure;

    private FxPipeline() {
        for (int i = 0; i < BLOOM_LEVELS; i++) {
            this.bloomDown[i] = new FxTarget(FxTarget.Format.RGBA16F);
            this.bloomUp[i] = new FxTarget(FxTarget.Format.RGBA16F);
        }
        EnginePipeline.registerSharedDepthProvider(new SharedDepthProvider() {
            @Override
            public int ensureSharedDepthTexture() {
                return FxPipeline.this.ensureSharedDepthTexture();
            }

            @Override
            public EngineShaderProgram depthCopyShader() {
                return FxShaders.depthCopy;
            }
        });
    }

    /** 渲染器当前是否可用（OpenGL 后端激活、配置开启、着色器就绪、未熔断、光影策略允许）。 */
    public boolean active() {
        ModConfig.ClientRenderer config = ModConfig.CLIENT.clientRenderer;
        if (this.failed || !EngineGlBackend.isOpenGlActive() || !config.enabled.getValue() || !FxShaders.coreReady()) {
            return false;
        }
        return !FxCompat.shaderPackActive() || config.withShaderPack.getValue();
    }

    public boolean volumetricEnabled() {
        return ModConfig.CLIENT.clientRenderer.volumetric.getValue();
    }

    public int volumeSteps() {
        return switch (ModConfig.CLIENT.clientRenderer.volumetricQuality.getValue()) {
            case 1 -> 12;
            case 3 -> 32;
            default -> 22;
        };
    }

    private float volumeScale() {
        return ModConfig.CLIENT.clientRenderer.volumetricQuality.getValue() >= 3 ? 1.0F : 0.5F;
    }

    void onShadersReloaded() {
        this.failed = false;
        this.loggedFailure = false;
    }

    public void beginFrame() {
        this.depthCaptured = false;
    }

    public static void syncBlendCache() {
        GlGuard.syncBlendCache();
    }

    /** 供星穹引擎跨包共享本帧已捕获的 R32F 深度纹理（独立于旧管线熔断状态）。 */
    public int ensureSharedDepthTexture() {
        if (!this.depthCaptured) {
            this.captureDepthInternal(true);
        }
        return this.depthCaptured ? this.depth.texture() : 0;
    }

    public boolean isDepthCaptured() {
        return this.depthCaptured;
    }

    public void endFrame() {
        this.depthCaptured = false;
    }

    public void captureDepth() {
        this.captureDepthInternal(false);
    }

    public void captureDepth(boolean allowWhenOldFailed) {
        this.captureDepthInternal(allowWhenOldFailed);
    }

    private void captureDepthInternal(boolean allowWhenOldFailed) {
        EngineShaderProgram shader = FxShaders.depthCopy;
        if (shader == null || !EngineGlBackend.isOpenGlActive() || (!allowWhenOldFailed && this.failed)) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        int mainDepthTex = EngineGlBackend.depthTextureId(main);
        if (main == null || mainDepthTex <= 0) {
            return;
        }
        GlGuard guard = GlGuard.capture();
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

            syncBlendCache();
            this.depth.ensure(main.width, main.height);
            this.depth.bindWrite();
            EngineGlState.disableBlend();
            EngineGlState.disableDepthTest();
            EngineGlState.depthMask(false);
            EngineGlState.disableCull();
            EngineGlState.setShaderTexture(0, mainDepthTex);
            this.fullscreen(shader);

            // 若存在独立的实体/物品渲染目标深度（含刚冲刷的刀挂台与第三人称拔刀剑），用硬件 MIN/MAX 合并至共享深度
            if (mc.levelRenderer != null) {
                RenderTarget itemTarget = mc.levelRenderer.getItemEntityTarget();
                int itemDepthTex = EngineGlBackend.depthTextureId(itemTarget);
                if (itemDepthTex > 0 && itemDepthTex != mainDepthTex) {
                    int prevItem2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, itemDepthTex);
                    int prevItemCompare = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE);
                    boolean itemCompareMod = (prevItemCompare != GL11.GL_NONE);
                    if (itemCompareMod) {
                        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
                    }
                    GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevItem2d);
                    try {
                        EngineGlState.enableBlend();
                        GL14.glBlendEquation(FxCompat.isReverseZ() ? GL14.GL_MAX : GL14.GL_MIN);
                        EngineGlState.blendFunc(GL11.GL_ONE, GL11.GL_ONE);
                        EngineGlState.setShaderTexture(0, itemDepthTex);
                        this.fullscreen(shader);
                    } finally {
                        GL14.glBlendEquation(GL14.GL_FUNC_ADD);
                        EngineGlState.disableBlend();
                        if (itemCompareMod) {
                            int curItem2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                            GL11.glBindTexture(GL11.GL_TEXTURE_2D, itemDepthTex);
                            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, prevItemCompare);
                            GL11.glBindTexture(GL11.GL_TEXTURE_2D, curItem2d);
                        }
                    }
                }
            }
            this.depthCaptured = true;
        } catch (Throwable throwable) {
            if (!allowWhenOldFailed) {
                this.fail("depth capture", throwable);
            } else {
                AnnihilationBladeex.LOGGER.error("[Stellaris Engine] Shared depth capture failed.", throwable);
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
            guard.restore();
        }
    }

    /** 执行整帧旧版特效渲染并合成回主画面。 */
    public void render(FxFrame frame, List<FxInstance> instances, FxScreenState screen) {
        if (this.failed || !EngineGlBackend.isOpenGlActive() || FxShaders.world == null || FxShaders.composite == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        RenderTarget main = minecraft.getMainRenderTarget();
        int mainFbo = EngineGlBackend.resolveTargetFbo(main);
        if (main == null || mainFbo <= 0) {
            return;
        }
        int width = main.width;
        int height = main.height;
        if (!this.depthCaptured) {
            this.captureDepth();
            if (!this.depthCaptured) {
                return;
            }
        }

        ModConfig.ClientRenderer config = ModConfig.CLIENT.clientRenderer;
        GlGuard guard = GlGuard.capture();
        EngineGlState.backupProjectionMatrix();
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        try {
            syncBlendCache();
            EngineGlState.disableDepthTest();
            EngineGlState.depthMask(false);
            EngineGlState.disableCull();
            EngineGlState.setShaderTexture(0, this.depth.texture());
            EngineGlState.setShaderTexture(1, FLOW_NOISE);
            EngineGlState.setProjectionMatrix(frame.projection);
            modelView.identity();
            modelView.mul(frame.view);
            EngineGlState.applyModelViewMatrix();

            // 0. 预乘 Alpha 本体/暗部层
            boolean anyBodyRequested = false;
            for (FxInstance instance : instances) {
                if (!instance.isRenderFailed() && instance.hasBody()) {
                    anyBodyRequested = true;
                    break;
                }
            }
            boolean hasBody = false;
            if (anyBodyRequested) {
                this.body.ensure(width, height);
                this.body.clear();
                this.body.bindWrite();
                EngineGlState.disableDepthTest();
                EngineGlState.depthMask(false);
                EngineGlState.disableCull();
                EngineGlState.enableBlend();
                EngineGlState.blendFuncSeparate(
                        GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA,
                        GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA
                );
                FxGeometry bodyGeometry = new FxGeometry(frame, true);
                for (FxInstance instance : instances) {
                    if (!instance.isRenderFailed() && instance.hasBody()) {
                        try {
                            instance.renderBody(bodyGeometry, frame);
                            bodyGeometry.clearOccluder();
                            bodyGeometry.clearGeoCenter();
                        } catch (RuntimeException ex) {
                            bodyGeometry.abortBatch();
                            instance.markRenderFailed();
                            AnnihilationBladeex.LOGGER.error(
                                    "[AnnihilationBlade FX] Isolated renderBody failure in {}; keeping pipeline active.",
                                    instance.getClass().getSimpleName(), ex
                            );
                        }
                    }
                }
                hasBody = bodyGeometry.drawCalls() > 0;
            }

            // 1. 网格 HDR 特效层
            this.fx.ensure(width, height);
            this.fx.clear();
            this.fx.bindWrite();
            EngineGlState.disableDepthTest();
            EngineGlState.depthMask(false);
            EngineGlState.disableCull();
            EngineGlState.enableBlend();
            EngineGlState.blendFunc(GL11.GL_ONE, GL11.GL_ONE);
            FxGeometry geometry = new FxGeometry(frame, false);
            for (FxInstance instance : instances) {
                if (instance.isRenderFailed()) {
                    continue;
                }
                try {
                    instance.renderGeometry(geometry, frame);
                    geometry.clearOccluder();
                    geometry.clearGeoCenter();
                } catch (RuntimeException ex) {
                    geometry.abortBatch();
                    instance.markRenderFailed();
                    AnnihilationBladeex.LOGGER.error(
                            "[AnnihilationBlade FX] Isolated renderGeometry failure in {}; keeping pipeline active.",
                            instance.getClass().getSimpleName(), ex
                    );
                }
            }
            boolean hasGeometry = geometry.drawCalls() > 0;
            modelView.identity();
            EngineGlState.applyModelViewMatrix();

            // 2. 收集 B 档通道
            List<FxPass> scenePasses = new ArrayList<>();
            List<FxPass> volumePasses = new ArrayList<>();
            if (this.volumetricEnabled()) {
                List<FxPass> passes = new ArrayList<>();
                for (FxInstance instance : instances) {
                    if (instance.isRenderFailed()) {
                        continue;
                    }
                    try {
                        instance.collectPasses(frame, passes);
                    } catch (RuntimeException ex) {
                        instance.markRenderFailed();
                        AnnihilationBladeex.LOGGER.error(
                                "[AnnihilationBlade FX] Isolated collectPasses failure in {}; keeping pipeline active.",
                                instance.getClass().getSimpleName(), ex
                        );
                    }
                }
                for (FxPass pass : passes) {
                    if (pass.shader().get() != null) {
                        (pass.kind() == FxPass.Kind.SCENE ? scenePasses : volumePasses).add(pass);
                    }
                }
            }

            if (!hasBody && !hasGeometry && scenePasses.isEmpty() && volumePasses.isEmpty() && screen.idle()) {
                return;
            }

            // 3. 场景通道：复制主画面后串行处理
            this.sceneA.ensure(width, height);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.sceneA.framebuffer());
            GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
            int sceneTexture = this.sceneA.texture();
            if (!scenePasses.isEmpty()) {
                this.sceneB.ensure(width, height);
                boolean writeB = true;
                EngineGlState.disableDepthTest();
                EngineGlState.depthMask(false);
                EngineGlState.disableCull();
                EngineGlState.disableBlend();
                for (FxPass pass : scenePasses) {
                    FxTarget out = writeB ? this.sceneB : this.sceneA;
                    out.bindWrite();
                    EngineShaderProgram shader = pass.shader().get();
                    EngineGlState.setShaderTexture(0, sceneTexture);
                    EngineGlState.setShaderTexture(1, this.depth.texture());
                    this.commonUniforms(shader, frame, out.width(), out.height());
                    pass.uniforms().accept(shader);
                    this.fullscreen(shader);
                    sceneTexture = out.texture();
                    writeB = !writeB;
                }
            }

            // 4. 体积通道：加法累积
            boolean hasVolume = !volumePasses.isEmpty();
            if (hasVolume) {
                float scale = this.volumeScale();
                this.volume.ensure(Math.max(1, (int) (width * scale)), Math.max(1, (int) (height * scale)));
                this.volume.clear();
                this.volume.bindWrite();
                EngineGlState.disableDepthTest();
                EngineGlState.depthMask(false);
                EngineGlState.disableCull();
                EngineGlState.enableBlend();
                EngineGlState.blendFunc(GL11.GL_ONE, GL11.GL_ONE);
                for (FxPass pass : volumePasses) {
                    EngineShaderProgram shader = pass.shader().get();
                    EngineGlState.setShaderTexture(0, this.depth.texture());
                    EngineGlState.setShaderTexture(1, this.depth.texture());
                    this.commonUniforms(shader, frame, this.volume.width(), this.volume.height());
                    pass.uniforms().accept(shader);
                    this.fullscreen(shader);
                }
                EngineGlState.disableBlend();
            }

            // 5. 泛光
            float bloomStrength = config.bloom.getValue()
                    ? (float) (config.bloomStrength.getValue() * (1.0 + screen.bloomBoost))
                    : 0.0F;
            int bloomTexture = 0;
            if ((hasGeometry || hasVolume) && bloomStrength > 0.001F && FxShaders.bloomDown != null && FxShaders.bloomUp != null) {
                bloomTexture = this.bloom(width, height, hasVolume);
            }

            // 6. 合成回主画面
            EngineShaderProgram composite = FxShaders.composite;
            float aberration = (float) (screen.aberration * config.chromaticAberration.getValue());
            boolean multiTapPost = screen.zoomBlur > 0.001F || screen.dashBlur > 0.001F || aberration > 0.001F;
            float bodyWeight = hasBody ? 1.0F : 0.0F;
            float volumeWeight = hasVolume ? 1.0F : 0.0F;
            float activeBloom = bloomTexture != 0 ? bloomStrength : 0.0F;

            EngineGlState.setShaderTexture(0, sceneTexture);
            EngineGlState.setShaderTexture(1, this.fx.texture());
            EngineGlState.setShaderTexture(2, hasVolume ? this.volume.texture() : this.fx.texture());
            EngineGlState.setShaderTexture(3, bloomTexture != 0 ? bloomTexture : this.fx.texture());
            EngineGlState.setShaderTexture(4, hasBody ? this.body.texture() : this.fx.texture());
            this.commonUniforms(composite, frame, width, height);
            composite.safeGetUniform("BodyWeight").set(bodyWeight);
            composite.safeGetUniform("VolumeWeight").set(volumeWeight);
            composite.safeGetUniform("BloomStrength").set(activeBloom);

            int finalSceneTexture = sceneTexture;
            if (multiTapPost) {
                FxTarget precompTarget = sceneTexture == this.sceneA.texture() ? this.sceneB : this.sceneA;
                precompTarget.ensure(width, height);
                precompTarget.bindWrite();
                EngineGlState.disableDepthTest();
                EngineGlState.depthMask(false);
                EngineGlState.disableCull();
                EngineGlState.disableBlend();
                composite.safeGetUniform("PostMode").set(1.0F);
                this.fullscreen(composite);
                finalSceneTexture = precompTarget.texture();
            }

            EngineGlBackend.bindTargetWrite(main, true);
            EngineGlState.disableDepthTest();
            EngineGlState.depthMask(false);
            EngineGlState.disableCull();
            EngineGlState.disableBlend();
            EngineGlState.setShaderTexture(0, finalSceneTexture);
            float flash = (float) (screen.flash * config.screenFlash.getValue());
            composite.safeGetUniform("PostMode").set(multiTapPost ? 2.0F : 0.0F);
            composite.safeGetUniform("Flash").set(screen.flashR, screen.flashG, screen.flashB, Math.min(1.0F, flash));
            composite.safeGetUniform("FlashExtra").set(screen.flashBoost, 0.0F);
            composite.safeGetUniform("Aberration").set(aberration);
            composite.safeGetUniform("ZoomBlur").set(screen.zoomBlur);
            composite.safeGetUniform("DashBlur").set(screen.dashBlur);
            composite.safeGetUniform("Center").set(screen.centerX, screen.centerY);
            composite.safeGetUniform("Vignette").set(screen.vignetteR, screen.vignetteG, screen.vignetteB, screen.vignette);
            composite.safeGetUniform("Desaturate").set(screen.desaturate);
            float impact = (float) (screen.impactFrame * config.screenFlash.getValue());
            composite.safeGetUniform("ImpactFrame").set(Math.min(1.0F, impact), screen.impactInvert ? 1.0F : 0.0F);
            this.fullscreen(composite);
        } catch (Throwable throwable) {
            this.fail("frame", throwable);
        } finally {
            modelView.popMatrix();
            EngineGlState.applyModelViewMatrix();
            EngineGlState.restoreProjectionMatrix();
            guard.restore();
            EngineGlBackend.bindTargetWrite(main, true);
        }
    }

    private int bloom(int width, int height, boolean hasVolume) {
        EngineShaderProgram down = FxShaders.bloomDown;
        EngineShaderProgram up = FxShaders.bloomUp;
        int levels = 0;
        int sourceWidth = width;
        int sourceHeight = height;
        int source = this.fx.texture();
        EngineGlState.disableBlend();
        for (int i = 0; i < BLOOM_LEVELS; i++) {
            int w = width >> (i + 1);
            int h = height >> (i + 1);
            if (w < 2 || h < 2) {
                break;
            }
            FxTarget target = this.bloomDown[i];
            target.ensure(w, h);
            target.bindWrite();
            EngineGlState.setShaderTexture(0, source);
            EngineGlState.setShaderTexture(1, i == 0 && hasVolume ? this.volume.texture() : source);
            down.safeGetUniform("TexelSize").set(1.0F / sourceWidth, 1.0F / sourceHeight);
            down.safeGetUniform("Prefilter").set(i == 0 ? 1.0F : 0.0F);
            down.safeGetUniform("VolumeWeight").set(i == 0 && hasVolume ? 1.0F : 0.0F);
            this.fullscreen(down);
            source = target.texture();
            sourceWidth = w;
            sourceHeight = h;
            levels++;
        }
        if (levels == 0) {
            return 0;
        }
        int lower = this.bloomDown[levels - 1].texture();
        int lowerWidth = this.bloomDown[levels - 1].width();
        int lowerHeight = this.bloomDown[levels - 1].height();
        for (int i = levels - 2; i >= 0; i--) {
            FxTarget target = this.bloomUp[i];
            target.ensure(this.bloomDown[i].width(), this.bloomDown[i].height());
            target.bindWrite();
            EngineGlState.setShaderTexture(0, lower);
            EngineGlState.setShaderTexture(1, this.bloomDown[i].texture());
            up.safeGetUniform("TexelSize").set(1.0F / lowerWidth, 1.0F / lowerHeight);
            up.safeGetUniform("Radius").set(1.0F);
            this.fullscreen(up);
            lower = target.texture();
            lowerWidth = target.width();
            lowerHeight = target.height();
        }
        return lower;
    }

    private void commonUniforms(EngineShaderProgram shader, FxFrame frame, int outWidth, int outHeight) {
        shader.safeGetUniform("InvProj").set(frame.inverseProjection);
        shader.safeGetUniform("InvView").set(frame.inverseView);
        shader.safeGetUniform("ViewProj").set(frame.viewProjection);
        shader.safeGetUniform("FxTime").set(frame.time);
        shader.safeGetUniform("OutSize").set((float) outWidth, (float) outHeight);
        shader.safeGetUniform("Steps").set((float) this.volumeSteps());
    }

    private void ensureFullscreenVbo() {
        if (this.fullscreenVbo != null && !this.fullscreenVbo.isInvalid()) {
            return;
        }
        EngineVertexBuffer vbo = new EngineVertexBuffer();
        BufferBuilder builder = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION);
        builder.addVertex(-1.0F, -1.0F, 0.0F);
        builder.addVertex(3.0F, -1.0F, 0.0F);
        builder.addVertex(-1.0F, 3.0F, 0.0F);
        vbo.bind();
        vbo.upload(builder.buildOrThrow());
        EngineVertexBuffer.unbind();
        this.fullscreenVbo = vbo;
    }

    private void fullscreen(EngineShaderProgram shader) {
        this.ensureFullscreenVbo();
        this.fullscreenVbo.bind();
        this.fullscreenVbo.drawWithShader(IDENTITY, IDENTITY, shader);
        EngineVertexBuffer.unbind();
    }

    private void fail(String stage, Throwable throwable) {
        this.failed = true;
        if (!this.loggedFailure) {
            this.loggedFailure = true;
            AnnihilationBladeex.LOGGER.error(
                    "[AnnihilationBlade FX] Renderer disabled after an error during {}; falling back to particles until resources reload.",
                    stage, throwable
            );
        }
    }

    public void release() {
        this.depth.destroy();
        this.body.destroy();
        this.fx.destroy();
        this.volume.destroy();
        this.sceneA.destroy();
        this.sceneB.destroy();
        for (int i = 0; i < BLOOM_LEVELS; i++) {
            this.bloomDown[i].destroy();
            this.bloomUp[i].destroy();
        }
        if (this.fullscreenVbo != null) {
            if (RenderSystem.isOnRenderThread()) {
                this.fullscreenVbo.close();
            }
            this.fullscreenVbo = null;
        }
    }

    /** 兼容旧调用方保存与恢复轻量 GL 状态。 */
    public record StateGuard(
            boolean blend, boolean depthTest, boolean cull, boolean depthMask,
            int srcRgb, int dstRgb, int srcAlpha, int dstAlpha
    ) {
        public static StateGuard capture() {
            return new StateGuard(
                    GL11.glIsEnabled(GL11.GL_BLEND),
                    GL11.glIsEnabled(GL11.GL_DEPTH_TEST),
                    GL11.glIsEnabled(GL11.GL_CULL_FACE),
                    GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK),
                    GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),
                    GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),
                    GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),
                    GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA)
            );
        }

        public void restore() {
            EngineGlState.blendFuncSeparate(this.srcRgb, this.dstRgb, this.srcAlpha, this.dstAlpha);
            if (this.blend) {
                EngineGlState.enableBlend();
            } else {
                EngineGlState.disableBlend();
            }
            if (this.depthTest) {
                EngineGlState.enableDepthTest();
            } else {
                EngineGlState.disableDepthTest();
            }
            if (this.cull) {
                EngineGlState.enableCull();
            } else {
                EngineGlState.disableCull();
            }
            EngineGlState.depthMask(this.depthMask);
        }
    }
}
