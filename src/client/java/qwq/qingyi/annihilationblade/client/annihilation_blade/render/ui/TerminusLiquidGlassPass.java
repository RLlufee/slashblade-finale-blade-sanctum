package qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusConfigSnapshot;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.render_engine.capture.CinemaTextures;
import qwq.qingyi.annihilationblade.render_engine.capture.ProceduralAssets;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gl.RenderFence;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;
import qwq.qingyi.annihilationblade.render_engine.target.FxTarget;

/**
 * 湮灭之刃电影级零测地线史瓦西黑洞 HDR Tooltip 渲染引擎（MC 26.1.2 {@link EngineGuiBridge} 双 Stratum 轨道 A 适配版）。
 * <ol>
 *   <li><b>Pass Z1（{@link #renderBlackHoleBack}）</b>：
 *       原生 1:1 {@code glBlitFramebuffer} 拷屏 → 单遍 MRT 3D RK4 零测地线黑洞光追同时写出
 *       {@code hdrDual.colorTexture}（Z1 背层完整单路能量守恒黑洞/吸积盘/弯曲银河/外环后半）与 {@code hdrDual.emitTexture}（Z3 前层 360° 环抱外环前半与断空刀痕）
 *       → 仅对纯黑洞辐射跑三尺度高斯 Bloom/Halation + 双遍水平变形星芒 → 在全分辨率与原生 1:1 未降采样、未经 AgX 的 {@code screenCopy} 丝滑合成；</li>
 *   <li><b>Pass Z2A / Z2B</b>：由 {@link qwq.qingyi.annihilationblade.client.annihilation_blade.TerminusTooltipRenderer} 通过双 Stratum 切分实现外环前后真穿插；</li>
 *   <li><b>Pass Z3（{@link #renderBlackHoleFront}）</b>：
 *       零二次光追！直接消费 Z1 产出的 {@code hdrDual.emitTexture} 跑前景轻柔 Bloom/星芒，以物理预乘 Alpha 叠合于 Z2A 碎镜与文字前方；</li>
 *   <li><b>Pass Z4（{@link #renderPostLawAndOverlay}）</b>：
 *       点击 1 SA + 6 SE 芯片时执行全屏空间变形/斜斩错位/蓝图 CRT 归零后处理与顶层星芒。</li>
 * </ol>
 */
public final class TerminusLiquidGlassPass {
    public static final TerminusLiquidGlassPass INSTANCE = new TerminusLiquidGlassPass();

    private static final float[] CLEAR_ZERO = new float[]{0.0F, 0.0F, 0.0F, 0.0F};

    public enum DebugPreviewMode {
        OFF,
        DEFAULT,
        BURST,
        BLUEPRINT,
        BLUEPRINT_SCAN,
        BLUEPRINT_CUT_RIFT,
        BLUEPRINT_RIFT_CUT,
        PINNED,
        ORBIT,
        CLOSEUP,
        CLASSIC,
        POEM,
        DISMISS,
        CAUSAL_CUT_RIFT,
        CAUSAL_RIFT_CUT,
        CAUSAL_ECHO,
        RES_FRACTURE,
        RES_TIME_PHANTOM,
        RES_VOID_ZONE,
        RES_ECHO_CHAIN,
        RES_HARMONIC,
        LAW_SA,
        LAW_DANKONG,
        LAW_RIFT,
        LAW_CAUSALITY,
        LAW_ECHO,
        LAW_PHANTOM,
        LAW_VOID;

        public TerminusTooltipShowcaseController.LawType debugLawType() {
            return switch (this) {
                case LAW_SA -> TerminusTooltipShowcaseController.LawType.SPATIAL_FRACTURE;
                case LAW_DANKONG -> TerminusTooltipShowcaseController.LawType.DANKONG;
                case LAW_RIFT -> TerminusTooltipShowcaseController.LawType.WORLD_RIFT;
                case LAW_CAUSALITY -> TerminusTooltipShowcaseController.LawType.CAUSALITY_COLLAPSE;
                case LAW_ECHO -> TerminusTooltipShowcaseController.LawType.TERMINUS_ECHO;
                case LAW_PHANTOM -> TerminusTooltipShowcaseController.LawType.PHANTOM_JUDGEMENT;
                case LAW_VOID -> TerminusTooltipShowcaseController.LawType.VOID_DOMINION;
                default -> TerminusTooltipShowcaseController.LawType.NONE;
            };
        }
    }

    public record LayoutSpec(
            float mainX,
            float mainY,
            float mainW,
            float mainH,
            float mouseGuiX,
            float mouseGuiY,
            int guiWidth,
            int guiHeight,
            float timeSec,
            TerminusStickyTooltipController.FrameInteraction interaction
    ) {
    }

    private final TerminusBlackHoleTargets targets = new TerminusBlackHoleTargets();
    private final TerminusShardBatchRenderer shardBatchRenderer = new TerminusShardBatchRenderer();
    @Nullable private EngineVertexBuffer fullscreenVbo;
    private boolean degraded;
    private DebugPreviewMode debugPreviewMode = DebugPreviewMode.OFF;

    private float lastBhCxFb;
    private float lastBhCyFb;
    private float lastFovScaleFb = 256.0F;
    private boolean mrtPopulatedThisFrame;
    private boolean shardBackdropCapturedThisFrame;
    private final float[] voidZonePxScratch = new float[4];

    private TerminusLiquidGlassPass() {
    }

    public DebugPreviewMode debugPreviewMode() {
        return this.debugPreviewMode;
    }

    public void setDebugPreviewMode(@Nullable DebugPreviewMode mode) {
        this.debugPreviewMode = mode == null ? DebugPreviewMode.OFF : mode;
    }

    public void clearDegraded() {
        this.degraded = false;
    }

    public float lastBhCxFb() {
        return this.lastBhCxFb;
    }

    public float lastBhCyFb() {
        return this.lastBhCyFb;
    }

    public float lastFovScaleFb() {
        return this.lastFovScaleFb;
    }

    public float effectiveBlueprintMix(float liveMix) {
        return this.resolveEffectiveBlueprintMix(liveMix);
    }

    /** 当 Z1 合成后又叠加了真实三维刀体或因果场时，刷新 screenCopy 折射源使 Z2A/Z2B 万花筒碎镜折射最新画面（零活动 FBO 自采样）。 */
    public void recaptureShardBackdrop(EngineGuiBridge.GuiPassContext ctx) {
        if (ctx == null || !this.shardBackdropCapturedThisFrame || !this.targets.screenCopy.ready()) {
            return;
        }
        int savedDrawFbo = EngineGlBackend.resolveTargetFbo(ctx.mainTarget());
        int fbW = ctx.fbWidth();
        int fbH = ctx.fbHeight();
        if (savedDrawFbo <= 0 || fbW <= 2 || fbH <= 2) {
            return;
        }
        GlGuard guard = GlGuard.capture();
        try {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            EngineGlState.bindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
            EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.screenCopy.framebuffer());
            GL30.glBlitFramebuffer(0, 0, fbW, fbH, 0, 0, fbW, fbH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
            EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
        } finally {
            guard.restore();
            GlGuard.syncBlendCache();
        }
    }

    public boolean canRender() {
        if (this.degraded || this.debugPreviewMode == DebugPreviewMode.CLASSIC || !EngineGlBackend.isOpenGlActive()) {
            return false;
        }
        EngineConfigSnapshot engineCfg = EngineConfigSnapshot.current();
        if (!engineCfg.rendererEnabled() || engineCfg.qualityPreset() == ModConfig.StellarisQualityPreset.FALLBACK) {
            return false;
        }
        TerminusConfigSnapshot tCfg = TerminusConfigSnapshot.current();
        if (this.debugPreviewMode == DebugPreviewMode.OFF && !tCfg.usesLiquidGlassTooltip()) {
            return false;
        }
        return TerminusShaders.tooltipBlackHoleReady();
    }

    /**
     * Pass Z1：单遍 MRT 零测地线史瓦西黑洞光追（同步产出 Z1 背层与 Z3 前层）+ 纯黑洞多级 Bloom/星芒 + 零频闪 1:1 原生背景合成。
     */
    public boolean renderBlackHoleBack(EngineGuiBridge.GuiPassContext ctx, LayoutSpec spec, float poseTx, float poseTy) {
        this.mrtPopulatedThisFrame = false;
        this.shardBackdropCapturedThisFrame = false;
        if (ctx == null || !this.canRender()) {
            return false;
        }
        EngineShaderProgram bhShader = TerminusShaders.tooltipBlackHole;
        EngineShaderProgram postShader = TerminusShaders.tooltipHdrPost;
        if (bhShader == null || postShader == null) {
            return false;
        }

        TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
        float masterAlpha = Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);
        if (masterAlpha <= 0.002F) {
            return true;
        }

        int savedDrawFbo = EngineGlBackend.resolveTargetFbo(ctx.mainTarget());
        int fbW = ctx.fbWidth();
        int fbH = ctx.fbHeight();
        if (savedDrawFbo <= 0 || fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
            return false;
        }

        float renderScale = resolveHdrRenderScale();
        int maxSteps = resolveRaymarchSteps();

        try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusBlackHoleBack")) {
            GlGuard guard = GlGuard.capture();
            try {
                GlGuard.syncBlendCache();
                this.ensureFullscreenVbo();
                ProceduralAssets.INSTANCE.ensureUploaded();
                CinemaTextures.INSTANCE.startBackgroundPreload();

                this.targets.ensure(fbW, fbH, renderScale);

                // 1. 硬件拷屏原生 1:1 sRGB MC 背包快照（绝不送进 AgX 或降采样缓冲！）
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                EngineGlState.disableDepthTest();
                EngineGlState.depthMask(false);
                EngineGlState.disableCull();
                EngineGlState.disableBlend();
                EngineGlState.colorMask(true, true, true, true);

                EngineGlState.bindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
                EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.screenCopy.framebuffer());
                GL30.glBlitFramebuffer(0, 0, fbW, fbH, 0, 0, fbW, fbH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

                int hdrW = this.targets.hdrWidth();
                int hdrH = this.targets.hdrHeight();
                ProceduralAssets assets = ProceduralAssets.INSTANCE;
                int blueTex = assets.ready() ? assets.blueNoiseTexture() : this.targets.screenCopy.texture();
                int diskNoiseTex = assets.ready() ? assets.diskNoiseTexture() : blueTex;
                int nebulaDiskTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.TERMINUS_NEBULA_DISK, diskNoiseTex);
                int milkyTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.MILKY_WAY_PANO, blueTex);
                int noise3dTex = assets.noise3dTexture();

                // 2. 单遍 MRT 零测地线体积光追：同步写出 Attachment 0 (Z1 背层) 与 Attachment 1 (Z3 前层)
                this.targets.hdrDual.bindWriteDual();
                GL30.glClearBufferfv(GL11.GL_COLOR, 0, CLEAR_ZERO);
                GL30.glClearBufferfv(GL11.GL_COLOR, 1, CLEAR_ZERO);
                this.bindBlackHoleUniforms(bhShader, spec, poseTx, poseTy, fbW, fbH, hdrW, hdrH, nebulaDiskTex, blueTex, milkyTex, diskNoiseTex, maxSteps);
                this.drawFullscreenTriangleWithNoise3D(bhShader, noise3dTex);
                this.mrtPopulatedThisFrame = true;

                // 3. 仅对纯黑洞/外环背层线性 HDR 跑三尺度电影级 Bloom + 变形星芒
                this.runBloomAndAnamorphicFlare(postShader, this.targets.hdrDual.colorTexture(), hdrW, hdrH, 1.55F);

                // 4. 全分辨率零频闪合成写回主画面
                EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
                EngineGlState.viewport(0, 0, fbW, fbH);
                EngineGlState.disableBlend();
                float guiScaleFb = Math.max(1.0F, 0.5F * ((float) fbW / (float) spec.guiWidth() + (float) fbH / (float) spec.guiHeight()));
                float bpMixEff = this.resolveEffectiveBlueprintMix(inter.blueprintMix());
                this.drawPostComposite(
                        postShader,
                        this.targets.hdrDual.colorTexture(),
                        this.targets.screenCopy.texture(),
                        fbW, fbH, blueTex,
                        0.26F, 0.09F, 0.0F, 1.04F,
                        masterAlpha, inter.lockExpand(), inter.panelOpacity(),
                        TerminusPoemDirector.INSTANCE.hushEnvelope(),
                        inter.closing(), bpMixEff, guiScaleFb
                );

                // 5. 硬件 1:1 拷屏刚合成完毕的 Z1 黑洞画面至 screenCopy，供 Z2A/Z2B 万花筒碎镜做零自采样光学折射！
                EngineGlState.bindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
                EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.screenCopy.framebuffer());
                GL30.glBlitFramebuffer(0, 0, fbW, fbH, 0, 0, fbW, fbH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
                EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
                this.shardBackdropCapturedThisFrame = true;
                return true;
            } catch (Throwable throwable) {
                this.degraded = true;
                AnnihilationBladeex.LOGGER.error("[Terminus UI] BlackHole Z1 MRT pass degraded safely until F3+T reload.", throwable);
                return false;
            } finally {
                guard.restore();
                GlGuard.syncBlendCache();
            }
        }
    }

    /**
     * Pass Z3：零二次光追！直接消费 Z1 MRT 产出的 {@code hdrDual.emitTexture}（360° 环抱外环前半圈 + 断空空间刀痕），
     * 经轻柔光学 Bloom/星芒后以物理预乘 Alpha 叠合于 Z2A 碎镜与文字前方。
     */
    public void renderBlackHoleFront(EngineGuiBridge.GuiPassContext ctx, LayoutSpec spec) {
        if (ctx == null || !this.canRender() || !this.mrtPopulatedThisFrame) {
            return;
        }
        TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
        float masterAlpha = Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);
        if (masterAlpha <= 0.002F || (inter.panelOpacity() <= 0.01F && inter.ringAlphaScale() <= 0.01F)) {
            return;
        }

        EngineShaderProgram postShader = TerminusShaders.tooltipHdrPost;
        if (postShader == null || !this.targets.hdrDual.ready()) {
            return;
        }

        int savedDrawFbo = EngineGlBackend.resolveTargetFbo(ctx.mainTarget());
        int fbW = ctx.fbWidth();
        int fbH = ctx.fbHeight();
        if (savedDrawFbo <= 0 || fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
            return;
        }

        try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusBlackHoleFront")) {
            GlGuard guard = GlGuard.capture();
            try {
                GlGuard.syncBlendCache();
                this.ensureFullscreenVbo();

                int hdrW = this.targets.hdrWidth();
                int hdrH = this.targets.hdrHeight();
                int blueTex = ProceduralAssets.INSTANCE.ready() ? ProceduralAssets.INSTANCE.blueNoiseTexture() : this.targets.screenCopy.texture();

                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                EngineGlState.disableDepthTest();
                EngineGlState.depthMask(false);
                EngineGlState.disableCull();
                EngineGlState.disableBlend();

                // 1. 直接读取 Z1 已写好的 Attachment 1 前景纹理跑三尺度柔光 Bloom & 变形星芒
                this.runBloomAndAnamorphicFlare(postShader, this.targets.hdrDual.emitTexture(), hdrW, hdrH, 1.75F);

                // 2. 物理预乘 Alpha 叠合（ONE, ONE_MINUS_SRC_ALPHA）
                this.setupPremultAlphaBlend();
                EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
                EngineGlState.viewport(0, 0, fbW, fbH);
                this.drawPostComposite(
                        postShader,
                        this.targets.hdrDual.emitTexture(),
                        blueTex,
                        fbW, fbH, blueTex,
                        0.19F, 0.07F, 1.0F, 1.02F,
                        masterAlpha, inter.lockExpand(), inter.panelOpacity(),
                        0.0F, TerminusPoemDirector.ClosingSnapshot.INACTIVE, 0.0F, 1.0F
                );
            } catch (Throwable throwable) {
                this.degraded = true;
                AnnihilationBladeex.LOGGER.error("[Terminus UI] BlackHole Z3 front pass degraded safely until F3+T reload.", throwable);
            } finally {
                guard.restore();
                GlGuard.syncBlendCache();
            }
        }
    }

    /** Pass Z2A / Z2B：单次动态 VBO 批处理渲染整层万花筒碎镜。 */
    public void renderShardPass(
            EngineGuiBridge.GuiPassContext ctx,
            LayoutSpec spec,
            TerminusShardField field,
            boolean frontLayer,
            float poseTx,
            float poseTy
    ) {
        this.shardBatchRenderer.renderShardPass(this, ctx, spec, field, frontLayer, poseTx, poseTy);
    }

    public void renderShardMeteorTrails(
            EngineGuiBridge.GuiPassContext ctx,
            TerminusShardField field,
            float masterAlpha,
            boolean bpVisual,
            boolean frontLayer,
            float poseTx,
            float poseTy
    ) {
        TerminusShardVfxOverlayRenderer.renderShardMeteorTrails(ctx, field, masterAlpha, bpVisual, frontLayer, poseTx, poseTy);
    }

    public void renderCurvedCausalArcs(
            EngineGuiBridge.GuiPassContext ctx,
            TerminusShardField field,
            TerminusShardField.Shard sourceSe,
            float masterAlpha,
            boolean bpVisual,
            float timeSec,
            float poseTx,
            float poseTy
    ) {
        TerminusShardVfxOverlayRenderer.renderCurvedCausalArcs(ctx, field, sourceSe, masterAlpha, bpVisual, timeSec, poseTx, poseTy);
    }

    public void renderPoemSequenceArcs(
            EngineGuiBridge.GuiPassContext ctx,
            TerminusShardField field,
            float masterAlpha,
            boolean bpVisual,
            float timeSec,
            float poseTx,
            float poseTy
    ) {
        TerminusShardVfxOverlayRenderer.renderPoemSequenceArcs(ctx, field, masterAlpha, bpVisual, timeSec, poseTx, poseTy);
    }

    public void renderPhysicsVfx(
            EngineGuiBridge.GuiPassContext ctx,
            TerminusShardField field,
            float masterAlpha,
            boolean bpVisual,
            float timeSec,
            float singularityDismissProgress,
            float poseTx,
            float poseTy
    ) {
        TerminusShardVfxOverlayRenderer.renderPhysicsVfx(ctx, field, masterAlpha, bpVisual, timeSec, singularityDismissProgress, poseTx, poseTy);
    }

    /** Pass Z4：点击 1 SA + 6 SE 芯片时的全屏空间变形/错位/蓝图归零后处理与顶层星芒叠加。 */
    public void renderPostLawAndOverlay(EngineGuiBridge.GuiPassContext ctx, LayoutSpec spec, float poseTx, float poseTy) {
        TerminusTooltipShowcaseController.ShowcaseState sc = spec.interaction().showcase();
        if (ctx == null || !this.canRender() || !sc.isLawActive() || !TerminusShaders.tooltipLawPostReady()) {
            return;
        }
        float masterAlpha = Mth.clamp(spec.interaction().visibilityAlpha(), 0.0F, 1.0F);
        if (masterAlpha <= 0.002F) {
            return;
        }

        int savedDrawFbo = EngineGlBackend.resolveTargetFbo(ctx.mainTarget());
        int fbW = ctx.fbWidth();
        int fbH = ctx.fbHeight();
        if (savedDrawFbo <= 0 || fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
            return;
        }

        double scaleX = (double) fbW / (double) spec.guiWidth();
        double scaleY = (double) fbH / (double) spec.guiHeight();
        float guiScale = (float) Math.max(1.0, 0.5 * (scaleX + scaleY));

        try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusLawPost")) {
            GlGuard guard = GlGuard.capture();
            try {
                GlGuard.syncBlendCache();
                this.ensureFullscreenVbo();
                ProceduralAssets.INSTANCE.ensureUploaded();

                this.targets.ensure(fbW, fbH, resolveHdrRenderScale());

                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                EngineGlState.disableDepthTest();
                EngineGlState.depthMask(false);
                EngineGlState.disableCull();
                EngineGlState.disableBlend();
                EngineGlState.bindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
                EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.screenCopy.framebuffer());
                GL30.glBlitFramebuffer(0, 0, fbW, fbH, 0, 0, fbW, fbH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

                int blueTex = ProceduralAssets.INSTANCE.ready() ? ProceduralAssets.INSTANCE.blueNoiseTexture() : this.targets.screenCopy.texture();
                float originX = (float) ((sc.originGuiX() + poseTx) * scaleX);
                float originY = (float) (fbH - (sc.originGuiY() + poseTy) * scaleY);
                float panelCx = (float) ((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX);
                float panelCy = (float) (fbH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY);
                float panelHw = (float) (spec.mainW() * 0.5F * scaleX);
                float panelHh = (float) (spec.mainH() * 0.5F * scaleY);

                EngineShaderProgram lawPost = TerminusShaders.tooltipLawPost;
                if (lawPost != null) {
                    this.setupAlphaBlend();
                    EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
                    EngineGlState.viewport(0, 0, fbW, fbH);
                    lawPost.setSampler("Sampler0", this.targets.screenCopy.texture());
                    lawPost.setSampler("Sampler1", blueTex);
                    lawPost.safeGetUniform("OutSize").set((float) fbW, (float) fbH);
                    lawPost.safeGetUniform("LawMeta").set((float) sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
                    lawPost.safeGetUniform("LawOrigin").set(originX, originY, sc.dirX(), sc.dirY());
                    lawPost.safeGetUniform("PanelCenterPx").set(panelCx, panelCy, panelHw, panelHh);
                    lawPost.safeGetUniform("PodCenterPx").set(this.lastBhCxFb, this.lastBhCyFb, Math.max(panelHw, panelHh), 1.0F);
                    float resonanceYield = TerminusResonanceField.INSTANCE.shouldYieldLegacyLawPost(sc.activeLaw(), TerminusCausalField.INSTANCE)
                            ? 1.0F : 0.0F;
                    lawPost.safeGetUniform("ScreenMeta").set(spec.timeSec(), guiScale, masterAlpha, resonanceYield);
                    this.drawFullscreenTriangle(lawPost);
                }

                EngineShaderProgram overlay = TerminusShaders.tooltipOverlay;
                if (overlay != null) {
                    EngineGlState.enableBlend();
                    EngineGlState.blendFunc(GL11.GL_ONE, GL11.GL_ONE);
                    EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
                    EngineGlState.viewport(0, 0, fbW, fbH);
                    overlay.setSampler("Sampler0", blueTex);
                    overlay.safeGetUniform("OutSize").set((float) fbW, (float) fbH);
                    overlay.safeGetUniform("LawMeta").set((float) sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
                    overlay.safeGetUniform("LawOrigin").set(originX, originY, sc.dirX(), sc.dirY());
                    overlay.safeGetUniform("ScreenMeta").set(spec.timeSec(), guiScale, masterAlpha, spec.interaction().pinFlash());
                    this.drawFullscreenTriangle(overlay);
                }
            } catch (Throwable throwable) {
                this.degraded = true;
                AnnihilationBladeex.LOGGER.error("[Terminus UI] Law post-processing degraded safely until F3+T reload.", throwable);
            } finally {
                guard.restore();
                GlGuard.syncBlendCache();
            }
        }
    }

    private void bindBlackHoleUniforms(
            EngineShaderProgram shader,
            LayoutSpec spec,
            float poseTx,
            float poseTy,
            int fbW,
            int fbH,
            int hdrW,
            int hdrH,
            int mhdTex,
            int blueTex,
            int milkyTex,
            int diskNoiseTex,
            int maxSteps
    ) {
        double scaleX = (double) hdrW / (double) spec.guiWidth();
        double scaleY = (double) hdrH / (double) spec.guiHeight();
        double fbScaleX = (double) fbW / (double) spec.guiWidth();
        double fbScaleY = (double) fbH / (double) spec.guiHeight();

        TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
        TerminusTooltipShowcaseController.ShowcaseState sc = inter.showcase();

        float panelCx = (float) ((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX);
        float panelCy = (float) (hdrH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY);
        float panelHw = (float) (spec.mainW() * 0.5F * scaleX);
        float panelHh = (float) (spec.mainH() * 0.5F * scaleY);
        float panelDiag = Mth.sqrt(panelHw * panelHw + panelHh * panelHh);

        float gazeLerp = 1.0F - Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F);
        float birthScale = Mth.clamp(inter.blackHoleBirthScale(), 0.02F, 1.08F);
        float recoilMul = (1.0F - Mth.clamp(inter.lockRecoilPulse(), 0.0F, 1.0F) * 0.026F) * birthScale;
        float gazeBhCx = (float) (hdrW * 0.5 + poseTx * scaleX);
        float gazeBhCy = (float) (hdrH * 0.5 - poseTy * scaleY);
        float bhCx = Mth.lerp(gazeLerp, panelCx, gazeBhCx);
        float bhCy = Mth.lerp(gazeLerp, panelCy, gazeBhCy);
        float fovScale = Math.max(panelDiag * 1.04F, Math.min(hdrW, hdrH) * 0.42F) * recoilMul;

        float fbPanelCx = (float) ((spec.mainX() + spec.mainW() * 0.5F + poseTx) * fbScaleX);
        float fbPanelCy = (float) (fbH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * fbScaleY);
        float fbPanelHw = (float) (spec.mainW() * 0.5F * fbScaleX);
        float fbPanelHh = (float) (spec.mainH() * 0.5F * fbScaleY);
        float fbPanelDiag = Mth.sqrt(fbPanelHw * fbPanelHw + fbPanelHh * fbPanelHh);
        float fbGazeCx = (float) (fbW * 0.5 + poseTx * fbScaleX);
        float fbGazeCy = (float) (fbH * 0.5 - poseTy * fbScaleY);
        this.lastBhCxFb = Mth.lerp(gazeLerp, fbPanelCx, fbGazeCx);
        this.lastBhCyFb = Mth.lerp(gazeLerp, fbPanelCy, fbGazeCy);
        this.lastFovScaleFb = Math.max(fbPanelDiag * 1.04F, Math.min(fbW, fbH) * 0.42F) * recoilMul;

        float bpMix = this.resolveEffectiveBlueprintMix(inter.blueprintMix());
        float lawOriginX = (float) ((sc.originGuiX() + poseTx) * scaleX);
        float lawOriginY = (float) (hdrH - (sc.originGuiY() + poseTy) * scaleY);

        shader.setSampler("Sampler0", mhdTex);
        shader.setSampler("Sampler1", blueTex);
        shader.setSampler("Sampler2", milkyTex);
        shader.setSampler("Sampler3", diskNoiseTex);

        shader.safeGetUniform("OutSize").set((float) hdrW, (float) hdrH);
        shader.safeGetUniform("BhCenterScale").set(bhCx, bhCy, fovScale, Mth.clamp(inter.orbitSpinEnergy(), 0.0F, 1.0F));
        shader.safeGetUniform("PanelRect").set(panelCx, panelCy, panelHw, panelHh);
        shader.safeGetUniform("OrbitCam").set(inter.orbitYawRad(), inter.orbitPitchRad(), inter.camDist(), inter.rollRad());
        float ringBirth = inter.stickyEnabled() ? birthScale : inter.shardDeployProgress();
        float ringOpacity = inter.ringAlphaScale() * Mth.clamp(ringBirth * 3.0F, 0.0F, 1.0F);
        shader.safeGetUniform("StateMeta").set(spec.timeSec(), bpMix, inter.panelOpacity(), ringOpacity);
        shader.safeGetUniform("QualityMeta").set((float) maxSteps, inter.visibilityAlpha(), inter.blueprintScanEdge(), Math.max(inter.pinFlash(), (1.0F - Mth.clamp(inter.blackHoleBirthScale(), 0.0F, 1.0F)) * 0.65F));
        shader.safeGetUniform("LawMeta").set((float) sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
        shader.safeGetUniform("LawOrigin").set(lawOriginX, lawOriginY, sc.dirX(), sc.dirY());
        shader.safeGetUniform("RingPinMeta").set(
                Mth.clamp(inter.pinProgress(), 0.0F, 1.0F),
                (inter.pinned() || inter.pinProgress() >= 1.0F) ? 1.0F : 0.0F,
                Mth.clamp(inter.ringHoverStrength(), 0.0F, 1.0F),
                inter.ringHoverAngleRad()
        );
        shader.safeGetUniform("RingPulseMeta").set(
                Mth.clamp(inter.ringPulseAge(), 0.0F, 1.0F),
                inter.ringPulseOriginAng(),
                Mth.clamp(inter.lockExpand(), 0.0F, 1.0F),
                inter.stickyEnabled() ? 1.0F : 0.0F
        );

        float rGui = TerminusShardField.INSTANCE.clusterRadius() > 8.0F
                ? TerminusShardField.INSTANCE.clusterRadius()
                : (spec.mainW() / 2.18F);
        float rHdrX = (float) (rGui * scaleX);
        float rHdrY = (float) (rGui * scaleY);
        float causalVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
        shader.safeGetUniform("CausalCoordMeta").set(bhCx, bhCy, rHdrX, rHdrY);
        TerminusCausalVfxRenderer.bindCausalFieldUniforms(
                shader,
                TerminusCausalField.INSTANCE,
                causalVis,
                TerminusCausalHistory.INSTANCE.echoFieldMix()
        );
        TerminusResonanceField.INSTANCE.fillVoidZonePxUniform(bhCx, bhCy, rHdrX, rHdrY, causalVis, this.voidZonePxScratch);
        shader.safeGetUniform("VoidZonePx").set(
                this.voidZonePxScratch[0],
                this.voidZonePxScratch[1],
                this.voidZonePxScratch[2],
                this.voidZonePxScratch[3]
        );
        shader.safeGetUniform("HarmonicMeta").set(
                TerminusResonanceField.INSTANCE.harmonicRevealBlend() * causalVis,
                0.0F, 0.0F, 0.0F
        );
    }

    private void runBloomAndAnamorphicFlare(EngineShaderProgram postShader, int srcTex, int srcW, int srcH, float threshold) {
        EngineGlState.disableBlend();

        this.drawPostStepRaw(postShader, this.targets.bloomHalfA, srcTex, srcW, srcH, 0.0F, 0.0F, 0.0F, threshold);

        this.drawPostStep(postShader, this.targets.bloomHalfB, this.targets.bloomHalfA, 1.0F, 1.0F, 0.0F, 1.45F);
        this.drawPostStep(postShader, this.targets.bloomHalfA, this.targets.bloomHalfB, 1.0F, 0.0F, 1.0F, 1.45F);

        this.drawPostStep(postShader, this.targets.bloomQuarterB, this.targets.bloomHalfA, 1.0F, 1.0F, 0.0F, 2.2F);
        this.drawPostStep(postShader, this.targets.bloomQuarterA, this.targets.bloomQuarterB, 1.0F, 0.0F, 1.0F, 2.2F);
        this.drawPostStep(postShader, this.targets.bloomQuarterB, this.targets.bloomQuarterA, 1.0F, 1.0F, 0.0F, 3.6F);
        this.drawPostStep(postShader, this.targets.bloomQuarterA, this.targets.bloomQuarterB, 1.0F, 0.0F, 1.0F, 3.6F);

        this.drawPostStep(postShader, this.targets.bloomEighthB, this.targets.bloomQuarterA, 1.0F, 1.0F, 0.0F, 2.8F);
        this.drawPostStep(postShader, this.targets.bloomEighthA, this.targets.bloomEighthB, 1.0F, 0.0F, 1.0F, 2.8F);
        this.drawPostStep(postShader, this.targets.bloomEighthB, this.targets.bloomEighthA, 1.0F, 1.0F, 0.0F, 4.6F);
        this.drawPostStep(postShader, this.targets.bloomEighthA, this.targets.bloomEighthB, 1.0F, 0.0F, 1.0F, 4.6F);

        this.drawPostStep(postShader, this.targets.flareQuarterA, this.targets.bloomHalfA, 2.0F, 1.0F, 0.0F, 2.6F);
        this.drawPostStep(postShader, this.targets.flareQuarterB, this.targets.flareQuarterA, 2.0F, 1.0F, 0.0F, 4.8F);
    }

    private void drawPostStep(EngineShaderProgram postShader, FxTarget dst, FxTarget src, float mode, float dx, float dy, float strength) {
        this.drawPostStepRaw(postShader, dst, src.texture(), src.width(), src.height(), mode, dx, dy, strength);
    }

    private void drawPostStepRaw(EngineShaderProgram postShader, FxTarget dst, int srcTex, int srcW, int srcH, float mode, float dx, float dy, float strength) {
        EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.framebuffer());
        EngineGlState.viewport(0, 0, dst.width(), dst.height());
        postShader.setSampler("Sampler0", srcTex);
        postShader.setSampler("Sampler1", srcTex);
        postShader.setSampler("Sampler2", srcTex);
        postShader.setSampler("Sampler3", srcTex);
        postShader.setSampler("Sampler4", srcTex);
        postShader.setSampler("Sampler5", srcTex);
        postShader.setSampler("Sampler6", srcTex);
        postShader.safeGetUniform("OutSize").set((float) dst.width(), (float) dst.height());
        postShader.safeGetUniform("TexelSize").set(1.0F / Math.max(1, srcW), 1.0F / Math.max(1, srcH));
        postShader.safeGetUniform("PostMeta").set(mode, dx, dy, strength);
        postShader.safeGetUniform("CompMeta").set(0.0F, 0.0F, 0.0F, 1.0F);
        postShader.safeGetUniform("FadeLensMeta").set(1.0F, 0.0F, 1.0F, 0.0F);
        postShader.safeGetUniform("BhLensMeta").set(this.lastBhCxFb, this.lastBhCyFb, this.lastFovScaleFb, 1.0F);
        postShader.safeGetUniform("DismissVeilMeta").set(0.0F, 0.0F, 0.0F, -0.25F);
        postShader.safeGetUniform("DismissStyleMeta").set(0.0F, 0.0F, 1.0F, 0.0F);
        this.drawFullscreenTriangle(postShader);
    }

    private void drawPostComposite(
            EngineShaderProgram postShader,
            int hdrTex,
            int screenCopyTex,
            int outW,
            int outH,
            int blueTex,
            float bloomGain,
            float flareGain,
            float isFg,
            float exposure,
            float masterAlpha,
            float lockExpand,
            float panelOpacity,
            float poemHushEnvelope,
            TerminusPoemDirector.ClosingSnapshot closing,
            float bpMix,
            float guiScale
    ) {
        postShader.setSampler("Sampler0", hdrTex);
        postShader.setSampler("Sampler1", this.targets.bloomQuarterA.texture());
        postShader.setSampler("Sampler2", this.targets.flareQuarterB.texture());
        postShader.setSampler("Sampler3", blueTex);
        postShader.setSampler("Sampler4", screenCopyTex);
        postShader.setSampler("Sampler5", this.targets.bloomHalfA.texture());
        postShader.setSampler("Sampler6", this.targets.bloomEighthA.texture());
        postShader.safeGetUniform("OutSize").set((float) outW, (float) outH);
        postShader.safeGetUniform("TexelSize").set(1.0F / Math.max(1, outW), 1.0F / Math.max(1, outH));
        postShader.safeGetUniform("PostMeta").set(3.0F, 0.0F, 0.0F, 1.0F);
        postShader.safeGetUniform("CompMeta").set(bloomGain, flareGain, isFg, exposure);
        postShader.safeGetUniform("FadeLensMeta").set(masterAlpha, lockExpand, panelOpacity, poemHushEnvelope);
        boolean closingBack = isFg < 0.5F && closing != null && closing.active();
        postShader.safeGetUniform("BhLensMeta").set(
                this.lastBhCxFb, this.lastBhCyFb, this.lastFovScaleFb,
                closingBack ? closing.blackHoleOpacity() : 1.0F
        );
        if (closingBack) {
            postShader.safeGetUniform("DismissVeilMeta").set(
                    closing.darkVeilAlpha(),
                    closing.pinpointIntensity(),
                    closing.bladeExtent(),
                    closing.bladeSweepPos()
            );
            postShader.safeGetUniform("DismissStyleMeta").set(
                    closing.goldEchoWeight(),
                    Mth.clamp(bpMix, 0.0F, 1.0F),
                    Math.max(1.0F, guiScale),
                    1.0F
            );
        } else {
            postShader.safeGetUniform("DismissVeilMeta").set(0.0F, 0.0F, 0.0F, -0.25F);
            postShader.safeGetUniform("DismissStyleMeta").set(0.0F, 0.0F, Math.max(1.0F, guiScale), 0.0F);
        }
        this.drawFullscreenTriangle(postShader);
    }

    public void release() {
        this.targets.destroyAll();
        EngineVertexBuffer vbo = this.fullscreenVbo;
        this.fullscreenVbo = null;
        if (vbo != null) {
            if (RenderSystem.isOnRenderThread()) {
                vbo.close();
            } else {
                Minecraft mc = Minecraft.getInstance();
                if (mc != null) {
                    mc.execute(vbo::close);
                }
            }
        }
        this.shardBatchRenderer.release();
    }

    public String statusSummary() {
        return "TerminusBlackHole=" + (this.degraded ? "DEGRADED" : (this.canRender() ? "READY(MRT)" : "OFF"))
                + " " + TerminusStickyTooltipController.INSTANCE.statusSummary()
                + " Law=" + TerminusTooltipShowcaseController.INSTANCE.statusTag()
                + " Causal=(" + TerminusCausalField.INSTANCE.statusTag()
                + (TerminusCausalHistory.INSTANCE.isRewinding() ? ",REWINDING" : "") + ")"
                + " Res=(" + TerminusResonanceField.INSTANCE.statusTag() + ")"
                + " FBO=" + this.targets.summary();
    }

    boolean isShardBackdropCaptured() {
        return this.shardBackdropCapturedThisFrame;
    }

    void markDegraded() {
        this.degraded = true;
    }

    int screenCopyTexture() {
        return this.targets.screenCopy.texture();
    }

    int blueNoiseTextureOrFallback() {
        return ProceduralAssets.INSTANCE.ready()
                ? ProceduralAssets.INSTANCE.blueNoiseTexture()
                : this.targets.screenCopy.texture();
    }

    void ensureFullscreenVboReady() {
        this.ensureFullscreenVbo();
    }

    void setupPremultAlphaBlendInternal() {
        this.setupPremultAlphaBlend();
    }

    void drawFullscreenTriangleInternal(EngineShaderProgram shader) {
        this.drawFullscreenTriangle(shader);
    }

    private float resolveEffectiveBlueprintMix(float liveMix) {
        if (this.debugPreviewMode == DebugPreviewMode.BLUEPRINT
                || this.debugPreviewMode == DebugPreviewMode.BLUEPRINT_CUT_RIFT
                || this.debugPreviewMode == DebugPreviewMode.BLUEPRINT_RIFT_CUT) {
            return 1.0F;
        }
        if (this.debugPreviewMode == DebugPreviewMode.BLUEPRINT_SCAN) {
            return Mth.clamp(liveMix, 0.0F, 1.0F);
        }
        if (this.debugPreviewMode == DebugPreviewMode.DEFAULT
                || this.debugPreviewMode == DebugPreviewMode.BURST
                || this.debugPreviewMode == DebugPreviewMode.ORBIT
                || this.debugPreviewMode == DebugPreviewMode.CLOSEUP
                || this.debugPreviewMode == DebugPreviewMode.POEM
                || this.debugPreviewMode == DebugPreviewMode.DISMISS) {
            return 0.0F;
        }
        return Mth.clamp(liveMix, 0.0F, 1.0F);
    }

    private static float resolveHdrRenderScale() {
        ModConfig.StellarisQualityPreset preset = EngineConfigSnapshot.current().qualityPreset();
        return switch (preset) {
            case ULTIMATE -> 1.0F;
            case CINEMATIC -> 0.85F;
            default -> 0.65F;
        };
    }

    private static int resolveRaymarchSteps() {
        ModConfig.StellarisQualityPreset preset = EngineConfigSnapshot.current().qualityPreset();
        return switch (preset) {
            case ULTIMATE -> 124;
            case CINEMATIC -> 96;
            default -> 68;
        };
    }

    private void setupAlphaBlend() {
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        EngineGlState.disableDepthTest();
        EngineGlState.depthMask(false);
        EngineGlState.disableCull();
        EngineGlState.enableBlend();
        EngineGlState.blendFuncSeparate(
                GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA
        );
    }

    private void setupPremultAlphaBlend() {
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        EngineGlState.disableDepthTest();
        EngineGlState.depthMask(false);
        EngineGlState.disableCull();
        EngineGlState.enableBlend();
        EngineGlState.blendFuncSeparate(
                GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA
        );
    }

    private void ensureFullscreenVbo() {
        if (this.fullscreenVbo != null && !this.fullscreenVbo.isInvalid()) {
            return;
        }
        BufferBuilder bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION);
        bb.addVertex(-1.0F, -1.0F, 0.0F);
        bb.addVertex(3.0F, -1.0F, 0.0F);
        bb.addVertex(-1.0F, 3.0F, 0.0F);
        this.fullscreenVbo = new EngineVertexBuffer();
        this.fullscreenVbo.bind();
        this.fullscreenVbo.upload(bb.buildOrThrow());
        EngineVertexBuffer.unbind();
    }

    private void drawFullscreenTriangle(EngineShaderProgram shader) {
        if (this.fullscreenVbo == null || shader == null || shader.isClosed()) {
            return;
        }
        this.fullscreenVbo.bind();
        shader.apply();
        try {
            this.fullscreenVbo.draw();
        } finally {
            shader.clear();
            EngineVertexBuffer.unbind();
        }
    }

    /** 附带 64³ 3D 体积噪声（Noise3D -> GL_TEXTURE_3D）的全屏绘制，严格恢复纹理单元。 */
    private void drawFullscreenTriangleWithNoise3D(EngineShaderProgram shader, int noise3dTex) {
        if (this.fullscreenVbo == null || shader == null || shader.isClosed()) {
            return;
        }
        this.fullscreenVbo.bind();
        shader.apply();
        try {
            if (noise3dTex > 0) {
                int progId = shader.getId();
                GlGuard.syncActiveTexture(GL13.GL_TEXTURE0 + GlGuard.NOISE3D_UNIT);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, noise3dTex);
                int loc = GL20.glGetUniformLocation(progId, "Noise3D");
                if (loc >= 0) {
                    GL20.glUniform1i(loc, GlGuard.NOISE3D_UNIT);
                }
                GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
            }
            this.fullscreenVbo.draw();
        } finally {
            shader.clear();
            EngineVertexBuffer.unbind();
        }
    }
}
