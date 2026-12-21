package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.function.IntConsumer;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisPhaseState;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.render_engine.capture.ProceduralAssets;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gl.RenderFence;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;
import qwq.qingyi.annihilationblade.render_engine.ui.LiquidGlassTarget;

/**
 * 掌中观测终端物理液态玻璃全链路渲染管线（MC 26.1.2 {@link EngineGuiBridge} 轨道 A Stratum 切分适配版）。
 * <p>
 * <ul>
 *   <li>{@link #executeBeforeText}：于独立 Stratum 文字层之前，在主渲染目标 FBO 完整落盘后顺序执行
 *       Pass -2（全屏极夜剧场与黑洞引力弯折流星群）→ Pass -1（GPU 外域大浑天仪）→ Pass 0（局部硬件拷屏）→
 *       Pass 1a/1b/1c（双遍可分离模糊 + 1/4 环境反射）→ Pass 2（独立 256²/320² 32 步 Binet 微缩黑洞）→
 *       Pass 3（双体 smin 液态玻璃 + 旋转六芒星夹层 + 12 槽解析水波）→ Pass 4（五大宇宙法则全屏空间后处理）；</li>
 *   <li>{@link #executeAfterText}：于同一 Stratum 文字、图标与 Readout 胶囊绘制完毕后叠加 Pass 5 极薄顶层光效。</li>
 * </ul>
 */
public final class LiquidGlassTooltipPass {
    public static final LiquidGlassTooltipPass INSTANCE = new LiquidGlassTooltipPass();
    public static final int MAX_SHAPES = 16;
    public static final int MAX_RIPPLES = StellarisStickyTooltipController.MAX_RIPPLES;
    public static final int MAX_METEORS = StellarisStickyTooltipController.MAX_METEORS;
    public static final int MAX_GAMMA_CANNONS = StellarisTooltipShowcaseController.MAX_GAMMA_CANNONS;

    public enum DebugPreviewMode {
        OFF,
        DUAL,
        COMPACT,
        PINNED,
        PURE,
        ART,
        CLASSIC,
        LAW_CURVATURE,
        LAW_STRING,
        LAW_ENTROPY,
        LAW_GAMMA,
        LAW_VACUUM;

        public boolean isPinnedPreview() {
            return this == PINNED || this == ART || this.debugLawType() != StellarisTooltipShowcaseController.LawType.NONE;
        }

        public StellarisTooltipShowcaseController.LawType debugLawType() {
            return switch (this) {
                case LAW_CURVATURE -> StellarisTooltipShowcaseController.LawType.CURVATURE_RUPTURE;
                case LAW_STRING -> StellarisTooltipShowcaseController.LawType.COSMIC_STRING_CUT;
                case LAW_ENTROPY -> StellarisTooltipShowcaseController.LawType.ENTROPY_DISSOLUTION;
                case LAW_GAMMA -> StellarisTooltipShowcaseController.LawType.GAMMA_THUNDERBURST;
                case LAW_VACUUM -> StellarisTooltipShowcaseController.LawType.VACUUM_DECAY_COLLAPSE;
                default -> StellarisTooltipShowcaseController.LawType.NONE;
            };
        }
    }

    public record LayoutSpec(
            float mainX,
            float mainY,
            float mainW,
            float mainH,
            boolean dualBodyPod,
            boolean podSlotEnabled,
            boolean liveBlackHoleAllowed,
            boolean starMapInterlayer,
            float podCenterX,
            float podCenterY,
            float podOuterRadius,
            float podInnerRadius,
            float sminBridgeGuiPx,
            float mouseGuiX,
            float mouseGuiY,
            int guiWidth,
            int guiHeight,
            float timeSec,
            float pinProgress,
            boolean pinned,
            float pinFlash,
            float armillaryExpand,
            float theaterAlpha,
            float podCaptureFlash,
            float artPodBlend,
            float podTiltMultiplier,
            float podZoom,
            float starRotRad,
            float armSpinOffsetRad,
            float bhClockSec,
            float masterAlpha,
            StellarisTooltipShowcaseController.ShowcaseState showcase,
            @Nullable float[] rippleGuiXyAgeAmp,
            int rippleCount,
            @Nullable float[] meteorGuiPacked,
            int meteorCount
    ) {
    }

    final LiquidGlassTarget targets = new LiquidGlassTarget();
    final float[] shapeRectBuf = new float[MAX_SHAPES * 4];
    final float[] shapeMetaBuf = new float[MAX_SHAPES * 4];
    final float[] rippleLocalBuf = new float[MAX_RIPPLES * 4];
    final float[] meteorABuf = new float[MAX_METEORS * 4];
    final float[] meteorBBuf = new float[MAX_METEORS * 4];
    final float[] gammaCannonABuf = new float[MAX_GAMMA_CANNONS * 4];
    final float[] gammaCannonBBuf = new float[MAX_GAMMA_CANNONS * 4];
    final float[] gammaCannonCBuf = new float[MAX_GAMMA_CANNONS * 4];

    @Nullable EngineVertexBuffer fullscreenVbo;
    boolean degraded;
    int frameCounter;
    DebugPreviewMode debugPreviewMode = DebugPreviewMode.OFF;

    private LiquidGlassTooltipPass() {
    }

    public DebugPreviewMode debugPreviewMode() {
        return this.debugPreviewMode;
    }

    public void setDebugPreviewMode(DebugPreviewMode mode) {
        this.debugPreviewMode = mode == null ? DebugPreviewMode.OFF : mode;
    }

    public boolean isDegraded() {
        return this.degraded;
    }

    public void clearDegraded() {
        this.degraded = false;
    }

    public String statusSummary() {
        String sh = EngineShaders.liquidGlassReady() ? "OK" : "MISSING";
        String bh = EngineShaders.tooltipBlackHoleReady() ? "OK" : "MISSING";
        String lp = EngineShaders.tooltipLawPostReady() ? "5/5" : "PARTIAL";
        String state = this.degraded ? "DEGRADED" : "READY";
        return String.format(
                "Glass=%s(%s/%s/P4:%s) %s %s Law=%s FBO=%s %s",
                state,
                sh,
                bh,
                lp,
                StellarisTooltipArtTextures.INSTANCE.statusSummary(),
                StellarisStickyTooltipController.INSTANCE.statusSummary(),
                StellarisTooltipShowcaseController.INSTANCE.statusTag(),
                this.targets.bucketSummary(),
                StellarisTooltipCompat.statusSummary()
        );
    }

    public boolean canRender() {
        if (this.degraded || this.debugPreviewMode == DebugPreviewMode.CLASSIC || !EngineGlBackend.isOpenGlActive()) {
            return false;
        }
        EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
        if (!cfg.rendererEnabled() || !cfg.tooltipLiquidGlassEnabled()) {
            return false;
        }
        if (cfg.qualityPreset() == ModConfig.StellarisQualityPreset.FALLBACK) {
            return false;
        }
        if (this.debugPreviewMode == DebugPreviewMode.OFF && !cfg.usesLiquidGlassTooltip()) {
            return false;
        }
        return EngineShaders.liquidGlassReady();
    }

    /**
     * 轨道 A 前置 Pass（在当前 Stratum 文字与图标之前执行）：Pass -2 → -1 → 0 → 1a/b/c → 2 → 3 → 4。
     */
    public void executeBeforeText(
            EngineGuiBridge.GuiPassContext ctx,
            LayoutSpec spec,
            float poseTx,
            float poseTy
    ) {
        if (!this.canRender() || ctx == null || spec == null) {
            return;
        }
        EngineShaderProgram blurShader = EngineShaders.liquidGlassBlur;
        EngineShaderProgram glassShader = EngineShaders.liquidGlass;
        EngineShaderProgram bhShader = EngineShaders.tooltipBlackHole;
        if (blurShader == null || glassShader == null) {
            return;
        }

        float masterAlpha = Mth.clamp(spec.masterAlpha(), 0.0F, 1.0F);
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

        float minGuiX = spec.mainX() + poseTx;
        float minGuiY = spec.mainY() + poseTy;
        float maxGuiX = spec.mainX() + spec.mainW() + poseTx;
        float maxGuiY = spec.mainY() + spec.mainH() + poseTy;
        if (spec.dualBodyPod() && spec.podOuterRadius() > 1.0F) {
            float pcx = spec.podCenterX() + poseTx;
            float pcy = spec.podCenterY() + poseTy;
            minGuiX = Math.min(minGuiX, pcx - spec.podOuterRadius());
            minGuiY = Math.min(minGuiY, pcy - spec.podOuterRadius());
            maxGuiX = Math.max(maxGuiX, pcx + spec.podOuterRadius());
            maxGuiY = Math.max(maxGuiY, pcy + spec.podOuterRadius());
        }

        float padGui = 32.0F;
        int capX0 = Mth.clamp((int) Math.floor((minGuiX - padGui) * scaleX), 0, fbW - 2);
        int capX1 = Mth.clamp((int) Math.ceil((maxGuiX + padGui) * scaleX), capX0 + 2, fbW);
        int capYTopPx = Mth.clamp((int) Math.floor((minGuiY - padGui) * scaleY), 0, fbH - 2);
        int capYBotPx = Mth.clamp((int) Math.ceil((maxGuiY + padGui + 6.0F) * scaleY), capYTopPx + 2, fbH);
        int capY0 = fbH - capYBotPx;
        int capY1 = fbH - capYTopPx;
        int capW = capX1 - capX0;
        int capH = capY1 - capY0;
        if (capW < 8 || capH < 8) {
            return;
        }

        StellarisTooltipArtTextures artTextures = StellarisTooltipArtTextures.INSTANCE;
        artTextures.ensureUploadedNonBlocking();

        boolean hasArtBh = artTextures.blackHoleArtReady();
        boolean canLiveBh = spec.liveBlackHoleAllowed() && bhShader != null;
        float effectiveArtBlend = canLiveBh
                ? (hasArtBh ? Mth.clamp(spec.artPodBlend(), 0.0F, 1.0F) : 0.0F)
                : (hasArtBh ? 1.0F : 0.0F);
        boolean wantPodAperture = spec.podSlotEnabled()
                && spec.podInnerRadius() > 4.0F
                && (canLiveBh || hasArtBh);
        boolean needLiveBlackHolePass = wantPodAperture && canLiveBh && effectiveArtBlend < 0.995F;

        this.frameCounter++;
        try (RenderFence ignoredFence = RenderFence.enterWithProjection("LiquidGlassTooltip")) {
            GlGuard.syncBlendCache();
            this.ensureFullscreenVbo();
            ProceduralAssets.INSTANCE.ensureUploaded();

            ProceduralAssets assets = ProceduralAssets.INSTANCE;
            int blueTexFallback = assets.ready() ? assets.blueNoiseTexture() : 0;

            float mainCxPx = (float) ((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX);
            float mainCyPx = (float) (fbH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY);
            float mainHwPx = (float) (spec.mainW() * 0.5F * scaleX);
            float mainHhPx = (float) (spec.mainH() * 0.5F * scaleY);
            float podCxPx = (float) ((spec.podCenterX() + poseTx) * scaleX);
            float podCyPx = (float) (fbH - (spec.podCenterY() + poseTy) * scaleY);
            float podOuterPx = spec.podOuterRadius() * guiScale;
            StellarisTooltipShowcaseController.ShowcaseState sc =
                    spec.showcase() != null ? spec.showcase() : StellarisTooltipShowcaseController.ShowcaseState.IDLE;
            float lawOriginScreenX = (float) ((sc.originGuiX() + poseTx) * scaleX);
            float lawOriginScreenY = (float) (fbH - (sc.originGuiY() + poseTy) * scaleY);

            // ─────────── Pass -2：全屏极夜观测剧场暗角 × 视差星尘 × 黑洞引力弯折流星群 ───────────
            EngineShaderProgram theaterShader = EngineShaders.tooltipTheater;
            float effectiveTheaterAlpha = Mth.clamp(spec.theaterAlpha(), 0.0F, 1.0F) * masterAlpha;
            if (effectiveTheaterAlpha > 0.004F && theaterShader != null) {
                int activeMeteors = LiquidGlassLawPassRunner.packMeteorsFullScreen(this, spec, scaleX, scaleY, fbH);
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                EngineGlState.disableDepthTest();
                EngineGlState.depthMask(false);
                EngineGlState.disableCull();
                EngineGlState.enableBlend();
                EngineGlState.blendFuncSeparate(
                        GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                        GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA
                );
                EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
                EngineGlState.viewport(0, 0, fbW, fbH);
                if (blueTexFallback != 0) {
                    theaterShader.setSampler("Sampler0", blueTexFallback);
                }
                float parX = Mth.clamp((spec.mouseGuiX() / Math.max(1.0F, spec.guiWidth())) * 2.0F - 1.0F, -1.0F, 1.0F);
                float parY = Mth.clamp(1.0F - (spec.mouseGuiY() / Math.max(1.0F, spec.guiHeight())) * 2.0F, -1.0F, 1.0F);
                float podAttractorR = spec.dualBodyPod() ? podOuterPx : (spec.podInnerRadius() * guiScale);

                theaterShader.safeGetUniform("OutSize").set((float) fbW, (float) fbH);
                theaterShader.safeGetUniform("TheaterMeta").set(
                        effectiveTheaterAlpha, guiScale, spec.timeSec(), (float) activeMeteors
                );
                theaterShader.safeGetUniform("FocusGeom").set(mainCxPx, mainCyPx, mainHwPx, mainHhPx);
                theaterShader.safeGetUniform("CursorParallax").set(parX, parY, Mth.clamp(spec.podCaptureFlash(), 0.0F, 1.0F), 0.0F);
                theaterShader.safeGetUniform("PodAttractor").set(
                        podCxPx, podCyPx, Math.max(4.0F, podAttractorR), wantPodAperture ? 1.0F : 0.0F
                );
                theaterShader.safeGetUniform("LawMeta").set(
                        (float) sc.lawType(), sc.lawProgress(), sc.lawIntensity(), sc.lawSeed()
                );
                theaterShader.safeGetUniform("LawOrigin").set(
                        lawOriginScreenX, lawOriginScreenY, sc.dirX(), sc.dirY()
                );
                final int uploadMeteors = activeMeteors;
                this.drawFullscreenTriangle(theaterShader, progId -> {
                    if (uploadMeteors > 0) {
                        int locA = GL20.glGetUniformLocation(progId, "MeteorA[0]");
                        if (locA < 0) locA = GL20.glGetUniformLocation(progId, "MeteorA");
                        if (locA >= 0) GL20.glUniform4fv(locA, this.meteorABuf);
                        int locB = GL20.glGetUniformLocation(progId, "MeteorB[0]");
                        if (locB < 0) locB = GL20.glGetUniformLocation(progId, "MeteorB");
                        if (locB >= 0) GL20.glUniform4fv(locB, this.meteorBBuf);
                    }
                });
            }

            // ─────────── Pass -1：GPU 外域巨型发光浑天仪 ───────────
            EngineShaderProgram armShader = EngineShaders.tooltipArmillary;
            if (spec.starMapInterlayer() && armShader != null) {
                float diagHalfPx = Mth.sqrt(mainHwPx * mainHwPx + mainHhPx * mainHhPx);
                float armHalfExtentX = diagHalfPx * 1.38F + 28.0F * guiScale;
                float armHalfExtentY = diagHalfPx * 1.32F + 28.0F * guiScale;

                float aMinX = mainCxPx - armHalfExtentX;
                float aMaxX = mainCxPx + armHalfExtentX;
                float aMinY = mainCyPx - armHalfExtentY;
                float aMaxY = mainCyPx + armHalfExtentY;

                if (spec.dualBodyPod() && podOuterPx > 2.0F) {
                    float podReach = podOuterPx * 2.10F + 20.0F * guiScale;
                    aMinX = Math.min(aMinX, podCxPx - podReach);
                    aMaxX = Math.max(aMaxX, podCxPx + podReach);
                    aMinY = Math.min(aMinY, podCyPx - podReach);
                    aMaxY = Math.max(aMaxY, podCyPx + podReach);
                }

                int armX0 = Mth.clamp((int) Math.floor(aMinX), 0, fbW - 2);
                int armX1 = Mth.clamp((int) Math.ceil(aMaxX), armX0 + 2, fbW);
                int armY0 = Mth.clamp((int) Math.floor(aMinY), 0, fbH - 2);
                int armY1 = Mth.clamp((int) Math.ceil(aMaxY), armY0 + 2, fbH);
                int armW = armX1 - armX0;
                int armH = armY1 - armY0;
                if (armW >= 8 && armH >= 8) {
                    GL11.glDisable(GL11.GL_SCISSOR_TEST);
                    EngineGlState.disableDepthTest();
                    EngineGlState.depthMask(false);
                    EngineGlState.disableCull();
                    EngineGlState.enableBlend();
                    EngineGlState.blendFuncSeparate(
                            GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                            GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA
                    );
                    EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
                    EngineGlState.viewport(armX0, armY0, armW, armH);
                    if (blueTexFallback != 0) {
                        armShader.setSampler("Sampler0", blueTexFallback);
                    }
                    armShader.safeGetUniform("OutSize").set((float) armW, (float) armH);
                    armShader.safeGetUniform("PanelGeom").set(mainCxPx - armX0, mainCyPx - armY0, mainHwPx, mainHhPx);
                    armShader.safeGetUniform("PodGeom").set(
                            podCxPx - armX0,
                            podCyPx - armY0,
                            podOuterPx,
                            (spec.dualBodyPod() && podOuterPx > 2.0F) ? 1.0F : 0.0F
                    );
                    float armExpand = Mth.clamp(spec.armillaryExpand(), 0.0F, 1.15F);
                    float armVis = (0.58F + 0.42F * Mth.clamp(armExpand, 0.0F, 1.0F)) * masterAlpha;
                    armShader.safeGetUniform("ArmMeta").set(spec.timeSec(), guiScale, armExpand, armVis);
                    armShader.safeGetUniform("LawMeta").set(
                            (float) sc.lawType(), sc.lawProgress(), sc.lawIntensity(), sc.lawSeed()
                    );
                    armShader.safeGetUniform("LawOrigin").set(
                            lawOriginScreenX - armX0, lawOriginScreenY - armY0, sc.dirX(), sc.dirY()
                    );
                    armShader.safeGetUniform("ArmExtra").set(spec.armSpinOffsetRad(), sc.armPinch(), sc.frostLock(), 0.0F);
                    this.drawFullscreenTriangle(armShader, null);
                }
            }

            this.targets.ensureCaptureTargets(capW, capH);
            int podTexSize = EngineConfigSnapshot.current().qualityPreset() == ModConfig.StellarisQualityPreset.ULTIMATE ? 320 : 256;
            if (needLiveBlackHolePass) {
                this.targets.ensureBlackHolePod(podTexSize);
            }

            // ─────────── Pass 0：零着色器硬件 glBlitFramebuffer 局部捕获屏幕背景（含背层浑天仪与剧场流星） ───────────
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            EngineGlState.disableDepthTest();
            EngineGlState.depthMask(false);
            EngineGlState.disableCull();
            EngineGlState.disableBlend();

            EngineGlState.bindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
            EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.backdropSharp.framebuffer());
            GL30.glBlitFramebuffer(
                    capX0, capY0, capX1, capY1,
                    0, 0, capW, capH,
                    GL11.GL_COLOR_BUFFER_BIT,
                    GL11.GL_NEAREST
            );

            int bucketW = this.targets.bucketWidth();
            int bucketH = this.targets.bucketHeight();
            int halfCapW = Math.max(1, (capW + 1) / 2);
            int halfCapH = Math.max(1, (capH + 1) / 2);
            int blurW = this.targets.blurWidth();
            int blurH = this.targets.blurHeight();
            int qCapW = Math.max(1, (halfCapW + 1) / 2);
            int qCapH = Math.max(1, (halfCapH + 1) / 2);
            int reflW = this.targets.reflectWidth();
            int reflH = this.targets.reflectHeight();

            float sharpMinU = 0.5F / bucketW;
            float sharpMinV = 0.5F / bucketH;
            float sharpMaxU = Math.max(sharpMinU, (capW - 0.5F) / bucketW);
            float sharpMaxV = Math.max(sharpMinV, (capH - 0.5F) / bucketH);

            float blurMinU = 0.5F / blurW;
            float blurMinV = 0.5F / blurH;
            float blurMaxU = Math.max(blurMinU, (halfCapW - 0.5F) / blurW);
            float blurMaxV = Math.max(blurMinV, (halfCapH - 0.5F) / blurH);

            float reflMinU = 0.5F / reflW;
            float reflMinV = 0.5F / reflH;
            float reflMaxU = Math.max(reflMinU, (qCapW - 0.5F) / reflW);
            float reflMaxV = Math.max(reflMinV, (qCapH - 0.5F) / reflH);

            float blurSpread = Mth.clamp(0.75F + 0.35F * guiScale, 0.90F, 2.20F);

            // ─────────── Pass 1a/1b/1c：双遍可分离模糊 + 1/4 广域菲涅尔反射图 ───────────
            EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.blurPing.framebuffer());
            EngineGlState.viewport(0, 0, halfCapW, halfCapH);
            blurShader.setSampler("Sampler0", this.targets.backdropSharp.texture());
            blurShader.safeGetUniform("BlurDir").set(2.0F / bucketW, 0.0F, 0.0F, blurSpread);
            blurShader.safeGetUniform("UvBounds").set(sharpMinU, sharpMinV, sharpMaxU, sharpMaxV);
            this.drawFullscreenTriangle(blurShader, null);

            EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.blurPong.framebuffer());
            EngineGlState.viewport(0, 0, halfCapW, halfCapH);
            blurShader.setSampler("Sampler0", this.targets.blurPing.texture());
            blurShader.safeGetUniform("BlurDir").set(0.0F, 1.0F / blurH, 0.0F, blurSpread);
            blurShader.safeGetUniform("UvBounds").set(blurMinU, blurMinV, blurMaxU, blurMaxV);
            this.drawFullscreenTriangle(blurShader, null);

            EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.reflectQuarter.framebuffer());
            EngineGlState.viewport(0, 0, qCapW, qCapH);
            blurShader.setSampler("Sampler0", this.targets.blurPong.texture());
            blurShader.safeGetUniform("BlurDir").set(1.0F / blurW, 1.0F / blurH, 1.0F, 1.25F);
            blurShader.safeGetUniform("UvBounds").set(blurMinU, blurMinV, blurMaxU, blurMaxV);
            this.drawFullscreenTriangle(blurShader, null);

            // ─────────── Pass 2：独立 256²/320² 实时 32 步 Binet 微缩黑洞观测舱 ───────────
            int blueTex = assets.ready() ? assets.blueNoiseTexture() : this.targets.backdropSharp.texture();
            int bbTex = assets.ready() ? assets.blackbodyLutTexture() : blueTex;
            int diskTex = assets.ready() ? assets.diskNoiseTexture() : blueTex;
            boolean hasNoise3d = assets.ready() && assets.noise3dTexture() > 0;

            float podCenterLocalPxX = (float) ((spec.podCenterX() + poseTx) * scaleX) - capX0;
            float podCenterLocalPxY = (float) (fbH - (spec.podCenterY() + poseTy) * scaleY) - capY0;
            float mouseLocalPxX = (float) (spec.mouseGuiX() * scaleX) - capX0;
            float mouseLocalPxY = (float) (fbH - spec.mouseGuiY() * scaleY) - capY0;

            if (needLiveBlackHolePass) {
                int pSz = this.targets.podSize();
                int binetSteps = switch (EngineConfigSnapshot.current().qualityPreset()) {
                    case ULTIMATE -> 40;
                    case CINEMATIC -> 32;
                    default -> 28;
                };
                float tiltMul = Mth.clamp(spec.podTiltMultiplier(), 0.5F, 2.2F);
                float normDx = Mth.clamp((mouseLocalPxX - podCenterLocalPxX) / Math.max(220.0F * guiScale, 120.0F), -1.0F, 1.0F);
                float normDy = Mth.clamp((mouseLocalPxY - podCenterLocalPxY) / Math.max(180.0F * guiScale, 100.0F), -1.0F, 1.0F);
                float tiltYaw = Mth.clamp(normDx * 0.14F * tiltMul, -0.22F, 0.22F);
                float tiltPitch = Mth.clamp(normDy * 0.085F * tiltMul, -0.11F, 0.15F);

                EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.blackHolePod.framebuffer());
                EngineGlState.viewport(0, 0, pSz, pSz);
                bhShader.setSampler("Sampler0", blueTex);
                bhShader.setSampler("Sampler1", bbTex);
                bhShader.setSampler("Sampler2", diskTex);
                bhShader.safeGetUniform("OutSize").set((float) pSz, (float) pSz);
                bhShader.safeGetUniform("PodParams").set(
                        spec.bhClockSec(),
                        StellarisPhaseState.bladePhase(),
                        hasNoise3d ? 1.0F : 0.0F,
                        (float) binetSteps
                );
                float podZoomClamped = Mth.clamp(spec.podZoom(), 0.75F, 1.85F);
                bhShader.safeGetUniform("PodTilt").set(tiltYaw, tiltPitch, (float) (this.frameCounter & 1023), podZoomClamped);
                bhShader.safeGetUniform("PodFx").set(
                        sc.bhAccretionSurge(),
                        sc.bhJetBoost(),
                        sc.bhFrostTint(),
                        Mth.clamp(spec.podCaptureFlash(), 0.0F, 1.0F)
                );
                bhShader.safeGetUniform("PodFx2").set(
                        sc.bhSpinFreeze(),
                        sc.bhCollapsePinch(),
                        sc.bhTidalPulse(),
                        sc.bhGammaOverdrive()
                );
                this.drawFullscreenTriangle(bhShader, progId -> {
                    if (hasNoise3d) {
                        GlGuard.syncActiveTexture(GL13.GL_TEXTURE0 + GlGuard.NOISE3D_UNIT);
                        GL11.glBindTexture(GL12.GL_TEXTURE_3D, assets.noise3dTexture());
                        int loc = GL20.glGetUniformLocation(progId, "Noise3D");
                        if (loc >= 0) {
                            GL20.glUniform1i(loc, GlGuard.NOISE3D_UNIT);
                        }
                        GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
                    }
                });
            }

            // ─────────── Pass 3：双体 smin 物理液态玻璃 + 旋转六芒星夹层 + 12 槽解析水波合成 ───────────
            int shapeCount = LiquidGlassLawPassRunner.packShapes(this, spec, poseTx, poseTy, scaleX, scaleY, fbH, capX0, capY0, guiScale);
            int activeRipples = LiquidGlassLawPassRunner.packRipples(this, spec, poseTx, poseTy, scaleX, scaleY, fbH, capX0, capY0);

            EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
            EngineGlState.viewport(capX0, capY0, capW, capH);
            EngineGlState.enableBlend();
            EngineGlState.blendFuncSeparate(
                    GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA
            );

            int starTex = (spec.starMapInterlayer() && artTextures.starMapReady()) ? artTextures.starMapForkTexture() : blueTex;
            int bhArtTex = hasArtBh ? artTextures.blackHoleArtTexture() : blueTex;
            float starMixAlpha = (spec.starMapInterlayer() && artTextures.starMapReady()) ? (spec.pinned() ? 0.64F : 0.56F) : 0.0F;
            float starRotRad = spec.starRotRad();

            glassShader.setSampler("Sampler0", this.targets.backdropSharp.texture());
            glassShader.setSampler("Sampler1", this.targets.blurPong.texture());
            glassShader.setSampler("Sampler2", this.targets.reflectQuarter.texture());
            glassShader.setSampler("Sampler3", needLiveBlackHolePass ? this.targets.blackHolePod.texture() : blueTex);
            glassShader.setSampler("Sampler4", blueTex);
            glassShader.setSampler("Sampler5", starTex);
            glassShader.setSampler("Sampler6", bhArtTex);

            float bevelPx = 12.5F * guiScale;
            float podInnerPx = spec.podInnerRadius() * guiScale;

            glassShader.safeGetUniform("OutSize").set((float) capW, (float) capH);
            glassShader.safeGetUniform("LayoutMeta").set((float) shapeCount, guiScale, bevelPx, 0.88F);
            glassShader.safeGetUniform("PodViewport").set(
                    podCenterLocalPxX,
                    podCenterLocalPxY,
                    Math.max(4.0F, podInnerPx),
                    wantPodAperture ? 1.0F : 0.0F
            );
            glassShader.safeGetUniform("CursorMeta").set(
                    mouseLocalPxX,
                    mouseLocalPxY,
                    spec.timeSec(),
                    StellarisPhaseState.bladePhase()
            );
            glassShader.safeGetUniform("OpticalStyle").set(15.5F * guiScale, 0.22F, 0.56F, 0.56F);
            glassShader.safeGetUniform("UvSharpLimit").set(sharpMinU, sharpMinV, sharpMaxU, sharpMaxV);
            glassShader.safeGetUniform("UvBlurLimit").set(blurMinU, blurMinV, blurMaxU, blurMaxV);
            glassShader.safeGetUniform("UvReflLimit").set(reflMinU, reflMinV, reflMaxU, reflMaxV);
            glassShader.safeGetUniform("StarMapMeta").set(
                    starRotRad,
                    starMixAlpha,
                    Mth.clamp(spec.podZoom(), 0.75F, 1.85F),
                    effectiveArtBlend
            );
            glassShader.safeGetUniform("PinMeta").set(
                    Mth.clamp(spec.pinProgress(), 0.0F, 1.0F),
                    spec.pinned() ? 1.0F : 0.0F,
                    Mth.clamp(spec.pinFlash(), 0.0F, 1.0F),
                    (float) activeRipples
            );
            glassShader.safeGetUniform("ArtStyle").set(
                    artTextures.blackHoleArtAspect(),
                    0.70F,
                    1.45F,
                    (float) artTextures.starMapWidth()
            );
            glassShader.safeGetUniform("MasterAlpha").set(masterAlpha);
            glassShader.safeGetUniform("LawMeta").set(
                    (float) sc.lawType(), sc.lawProgress(), sc.lawIntensity(), sc.lawSeed()
            );
            glassShader.safeGetUniform("LawOrigin").set(
                    lawOriginScreenX - capX0, lawOriginScreenY - capY0, sc.dirX(), sc.dirY()
            );

            final int uploadShapeCount = shapeCount;
            final int uploadRippleCount = activeRipples;
            this.drawFullscreenTriangle(glassShader, progId -> {
                int rectLoc = GL20.glGetUniformLocation(progId, "ShapeRect[0]");
                if (rectLoc < 0) rectLoc = GL20.glGetUniformLocation(progId, "ShapeRect");
                if (rectLoc >= 0) GL20.glUniform4fv(rectLoc, this.shapeRectBuf);
                int metaLoc = GL20.glGetUniformLocation(progId, "ShapeMeta[0]");
                if (metaLoc < 0) metaLoc = GL20.glGetUniformLocation(progId, "ShapeMeta");
                if (metaLoc >= 0) GL20.glUniform4fv(metaLoc, this.shapeMetaBuf);
                if (uploadRippleCount > 0) {
                    int ripLoc = GL20.glGetUniformLocation(progId, "RippleWave[0]");
                    if (ripLoc < 0) ripLoc = GL20.glGetUniformLocation(progId, "RippleWave");
                    if (ripLoc >= 0) GL20.glUniform4fv(ripLoc, this.rippleLocalBuf);
                }
                int layoutLoc = GL20.glGetUniformLocation(progId, "LayoutMeta");
                if (layoutLoc >= 0) {
                    GL20.glUniform4f(layoutLoc, (float) uploadShapeCount, guiScale, bevelPx, 0.88F);
                }
            });

            // ─────────── Pass 4（五大原生宇宙法则激活期间）：全屏拷贝 + 独立空间后处理 ───────────
            LiquidGlassLawPassRunner.runLawPostPass(
                    this, spec, sc, assets, savedDrawFbo, fbW, fbH, blueTex,
                    hasNoise3d, wantPodAperture, masterAlpha, guiScale,
                    scaleX, scaleY, poseTx, poseTy,
                    mainCxPx, mainCyPx, mainHwPx, mainHhPx,
                    podCxPx, podCyPx, podOuterPx, podInnerPx,
                    lawOriginScreenX, lawOriginScreenY
            );
        } catch (Throwable throwable) {
            this.degraded = true;
            AnnihilationBladeex.LOGGER.error("[Stellaris UI] LiquidGlassTooltipPass tripped circuit breaker; falling back to classic tooltip.", throwable);
        }
    }

    /** 轨道 A 后置 Pass（在文字与 Readout 胶囊绘制完成后执行 Pass 5 极薄顶层光效）。 */
    public void executeAfterText(
            EngineGuiBridge.GuiPassContext ctx,
            LayoutSpec spec,
            float poseTx,
            float poseTy
    ) {
        LiquidGlassLawPassRunner.executeTopOverlay(this, ctx, spec, poseTx, poseTy);
    }

    void drawFullscreenTriangle(EngineShaderProgram shader, @Nullable IntConsumer extraGlBinder) {
        if (this.fullscreenVbo == null || this.fullscreenVbo.isInvalid() || shader == null || shader.isClosed()) {
            return;
        }
        this.fullscreenVbo.bind();
        shader.apply();
        try {
            if (extraGlBinder != null) {
                extraGlBinder.accept(shader.getId());
            }
            this.fullscreenVbo.draw();
        } finally {
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
            shader.clear();
            EngineVertexBuffer.unbind();
        }
    }

    void ensureFullscreenVbo() {
        if (this.fullscreenVbo != null && !this.fullscreenVbo.isInvalid()) {
            return;
        }
        RenderSystem.assertOnRenderThread();
        try (ByteBufferBuilder bbb = new ByteBufferBuilder(1024)) {
            BufferBuilder builder = new BufferBuilder(bbb, Mode.TRIANGLES, DefaultVertexFormat.POSITION);
            builder.addVertex(-1.0F, -1.0F, 0.0F);
            builder.addVertex(3.0F, -1.0F, 0.0F);
            builder.addVertex(-1.0F, 3.0F, 0.0F);
            MeshData mesh = builder.build();
            if (mesh == null) {
                return;
            }
            EngineVertexBuffer vbo = new EngineVertexBuffer();
            vbo.bind();
            vbo.upload(mesh);
            EngineVertexBuffer.unbind();
            this.fullscreenVbo = vbo;
        }
    }

    public void release() {
        this.targets.destroyAll();
        StellarisTooltipArtTextures.INSTANCE.destroy();
        StellarisStickyTooltipController.INSTANCE.reset();
        this.degraded = false;
        if (this.fullscreenVbo != null && RenderSystem.isOnRenderThread()) {
            this.fullscreenVbo.close();
            this.fullscreenVbo = null;
        }
    }
}
