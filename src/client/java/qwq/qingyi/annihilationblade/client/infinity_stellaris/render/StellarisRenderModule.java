package qwq.qingyi.annihilationblade.client.infinity_stellaris.render;

import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.entity.EntitySlashEffect;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL13;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.audio.BlackHoleInteriorAudio;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisBladeDirectQueue;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisBladeRenderQueue;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisBladeRenderTypes;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisBladeShellCache;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisGuiHaloRenderer;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisPhaseState;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.CelestialNebulaDomePass;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.StellarisCurvatureShockwaveRenderer;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.StellarisGravityFunnelRenderer;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.StellarisLightningRenderer;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.StellarisSlashTrailManager;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.curvature.CurvatureCollapseFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.curvature.CurvatureDomainFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.curvature.StellarisCurvatureCageRenderer;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.curvature.StellarisCurvatureGhostRenderer;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.CinematicSkyPass;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisCastBanner;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisCloudHolePass;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisCutsceneController;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisCutsceneStageRenderer;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisDirectorCamera;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.entropy.EntropyHeatDeathFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.entropy.EntropyStackFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.gamma_burst.GammaBurstFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.presence.StellarisPresenceController;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.star_sea.StarSeaVeilManager;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.string_cut.StringCutEntitySliceRegistry;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.string_cut.StringCutFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.vacuum.StellarisVacuumBubbleRenderer;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.vacuum.VacuumAftermathFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.vacuum.VacuumCollapseFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.LiquidGlassTooltipPass;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.StellarisStickyTooltipController;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.StellarisTooltipArtTextures;
import qwq.qingyi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import qwq.qingyi.annihilationblade.render.FxTypes;
import qwq.qingyi.annihilationblade.render_engine.EngineClientDispatcher;
import qwq.qingyi.annihilationblade.render_engine.EngineCutsceneBridge;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;
import qwq.qingyi.annihilationblade.render_engine.EngineManager;
import qwq.qingyi.annihilationblade.render_engine.EnginePass;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.EnginePipelineFrameState;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.FxGeometry;
import qwq.qingyi.annihilationblade.render_engine.HandPostPass;
import qwq.qingyi.annihilationblade.render_engine.RenderModule;
import qwq.qingyi.annihilationblade.render_engine.SkyRequest;
import qwq.qingyi.annihilationblade.render_engine.audio.AudioEngine;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineQuality;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.optics.OpticsState;
import qwq.qingyi.annihilationblade.render_engine.target.SceneTarget;

/**
 * 无尽星空（Stellaris）向通用渲染引擎 {@code render_engine} 注册的业务模块入口（MC 26.1.2 Fabric 适配版）。
 * <p>
 * 负责将星穹专属的 7 组网络特效工厂、刀身原生直绘与手部 HDR 绘制、天空与体积云洞、
 * 六幕过场导演与诊断生命周期统一绑定至 {@link EngineManager} / {@link EngineClientDispatcher} / {@link EngineCutsceneBridge}。
 */
public final class StellarisRenderModule implements
        RenderModule,
        RenderModule.HandHdrCapability,
        RenderModule.SkyCapability,
        RenderModule.CutsceneCapability,
        RenderModule.ProfilerCapability {
    public static final StellarisRenderModule INSTANCE = new StellarisRenderModule();

    private StellarisRenderModule() {
    }

    public static void register() {
        EngineManager.registerModule(INSTANCE);
    }

    @Override
    public void onRegister() {
        EngineClientDispatcher.registerPooledHandler(FxTypes.STELLARIS_ENTROPY_STACK, EntropyStackFx::absorbOrCreate);
        EngineClientDispatcher.registerFactory(FxTypes.STELLARIS_HEAT_DEATH, EntropyHeatDeathFx::fromPacket);
        EngineClientDispatcher.registerPooledHandler(FxTypes.STELLARIS_STRING_CUT, StringCutFx::handlePacket);
        EngineClientDispatcher.registerFactory(FxTypes.STELLARIS_GAMMA_BURST, GammaBurstFx::fromPacket);
        EngineClientDispatcher.registerFactory(FxTypes.STELLARIS_CURVATURE_DOMAIN, CurvatureDomainFx::fromPacket);
        EngineClientDispatcher.registerPooledHandler(FxTypes.STELLARIS_CURVATURE_COLLAPSE, CurvatureCollapseFx::handlePacket);
        EngineClientDispatcher.registerFactory(FxTypes.STELLARIS_VACUUM_COLLAPSE, VacuumCollapseFx::fromPacket);

        EngineShaders.registerReloadListener(StellarisTooltipArtTextures.INSTANCE::onResourceReload);
        AudioEngine.registerReloadListener(BlackHoleInteriorAudio::clear);

        EngineHookRegistry.registerGuiItemHalo(new EngineHookRegistry.GuiItemHaloHook() {
            @Override
            public String hookId() {
                return "stellaris";
            }

            @Override
            public boolean matches(ItemStack stack) {
                return InfinityStellarisItemSupport.isInfinityStellaris(stack);
            }

            @Override
            public void renderUnderlay(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, int guiOffset) {
                StellarisGuiHaloRenderer.renderUnderlay(graphics, x, y, guiOffset);
            }

            @Override
            public void renderOverlay(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, int guiOffset) {
                StellarisGuiHaloRenderer.renderOverlay(graphics, x, y, guiOffset);
            }
        });

        EngineHookRegistry.registerSlashEffect(new EngineHookRegistry.SlashEffectHook() {
            @Override
            public String hookId() {
                return "stellaris";
            }

            @Override
            public boolean tryIntercept(EntitySlashEffect entity) {
                EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
                if (!cfg.replaceVanillaSlashEffect() || !EngineShaders.warpReady()) {
                    return false;
                }
                Entity owner = entity.getOwner();
                if (owner == null) {
                    owner = entity.getShooter();
                }
                if (owner instanceof LivingEntity living && InfinityStellarisItemSupport.isHoldingInfinityStellaris(living)) {
                    StellarisSlashTrailManager.INSTANCE.onEntitySlashObserved(entity);
                    StellarisSlashTrailManager.INSTANCE.recordVanillaSlashIntercepted();
                    return true;
                }
                return false;
            }
        });

        EngineHookRegistry.registerSummonedSword(new EngineHookRegistry.SummonedSwordHook() {
            @Override
            public String hookId() {
                return "stellaris";
            }

            @Override
            public boolean tryIntercept(EntityAbstractSummonedSword entity, float partialTicks) {
                EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
                if (!cfg.starSeaVeilEnabled() && !cfg.replaceVanillaSummonedSword()) {
                    return false;
                }
                if (!StarSeaVeilManager.INSTANCE.isStellarisOwnedSword(entity)) {
                    return false;
                }
                StarSeaVeilManager.INSTANCE.onSummonedSwordRender(entity, partialTicks);
                if (cfg.replaceVanillaSummonedSword() && EngineShaders.veilSwordReady()) {
                    StarSeaVeilManager.INSTANCE.recordVanillaSwordIntercepted();
                    return true;
                }
                return false;
            }
        });

        EngineHookRegistry.registerEntitySuppression(new EngineHookRegistry.EntitySuppressionHook() {
            @Override
            public String hookId() {
                return "stellaris_string_cut";
            }

            @Override
            public boolean isSuppressed(Entity entity, int renderFrameSeq) {
                if (!StringCutEntitySliceRegistry.isSuppressed(entity.getId(), renderFrameSeq)) {
                    return false;
                }
                EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
                return cfg.stringCutEntitySliceEnabled() && EngineShaders.shatterReady();
            }
        });

        HandPostPass.INSTANCE.registerEntryRenderer(HandPostPass.DEFAULT_RENDERER_KEY, new HandPostPass.HandEntryRenderer() {
            @Override
            public boolean allowDepthSlice() {
                return StellarisBladeRenderTypes.allowFirstPersonDepthSlice();
            }

            @Override
            public boolean drawHandEntry(
                    HandPostPass.HandEntry entry,
                    EngineShaderProgram bladeHdr,
                    int handDepthTex,
                    int blackbodyTex,
                    int blueNoiseTex,
                    int noise3dTex
            ) {
                EngineVertexBuffer vbo = StellarisBladeRenderQueue.getOrBakeBladeVbo(entry.model, entry.target);
                if (vbo == null || vbo.isInvalid()) {
                    return false;
                }
                int texId = EngineGlBackend.glTextureId(entry.texture);
                if (texId <= 0) {
                    return false;
                }
                bladeHdr.setSampler("Sampler0", texId);
                bladeHdr.setSampler("Sampler1", handDepthTex);
                bladeHdr.setSampler("Sampler2", texId);
                bladeHdr.setSampler("Sampler3", blackbodyTex);
                bladeHdr.setSampler("Sampler4", blueNoiseTex);
                StellarisBladeRenderTypes.applyBladeUniforms(bladeHdr, entry.shaderMode, false, true, true, entry.momentum);
                bladeHdr.setDefaultUniforms(entry.modelView, entry.projection);
                vbo.bind();
                bladeHdr.apply();
                try {
                    EnginePipeline.bindNoise3D(bladeHdr.getId(), noise3dTex);
                    vbo.draw();
                    return true;
                } finally {
                    GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
                    bladeHdr.clear();
                    EngineVertexBuffer.unbind();
                }
            }
        });

        EngineCutsceneBridge.registerDirectorDelegate(EngineCutsceneBridge.DEFAULT_DIRECTOR_ID, new EngineCutsceneBridge.DirectorDelegate() {
            @Override
            public boolean isCameraActive() {
                return StellarisDirectorCamera.INSTANCE.isActive();
            }

            @Override
            @Nullable
            public EngineCutsceneBridge.CameraPose computeCameraPose(
                    BlockGetter level, Entity entity, Vec3 vanillaPos, float vanillaYaw, float vanillaPitch, float partialTick
            ) {
                StellarisDirectorCamera.Pose pose = StellarisDirectorCamera.INSTANCE.computeCameraPose(
                        level, entity, vanillaPos, vanillaYaw, vanillaPitch, partialTick
                );
                if (pose == null) {
                    return null;
                }
                return new EngineCutsceneBridge.CameraPose(
                        pose.position(),
                        pose.yawDeg(),
                        pose.pitchDeg(),
                        pose.rollDeg(),
                        pose.detached()
                );
            }

            @Override
            public float currentRollDeg() {
                return StellarisDirectorCamera.INSTANCE.currentRollDeg();
            }

            @Override
            public double resolveMovieFov(double currentFov) {
                return StellarisDirectorCamera.INSTANCE.resolveMovieFov(currentFov);
            }

            @Override
            public boolean shouldLockMouseLook() {
                return StellarisDirectorCamera.INSTANCE.shouldLockMouseLook();
            }

            @Override
            public boolean shouldHideFirstPersonHand() {
                return StellarisCutsceneController.INSTANCE.shouldHideFirstPersonHand();
            }

            @Override
            public boolean tryConsumeEscSkip() {
                return StellarisCutsceneController.INSTANCE.tryConsumeEscSkip();
            }

            @Override
            public float casterPoseWeight() {
                return StellarisDirectorCamera.INSTANCE.casterPoseWeight();
            }

            @Override
            public boolean isShowingCasterCloseUp(LivingEntity entity) {
                return StellarisDirectorCamera.INSTANCE.isShowingCasterCloseUp(entity);
            }

            @Override
            public void onPreempted() {
                StellarisCutsceneController.INSTANCE.skipLocally();
            }
        });
    }

    @Override
    public HandHdrCapability handHdrCapability() {
        return this;
    }

    @Override
    public SkyCapability skyCapability() {
        return this;
    }

    @Override
    public CutsceneCapability cutsceneCapability() {
        return this;
    }

    @Override
    public ProfilerCapability profilerCapability() {
        return this;
    }

    @Override
    public void onLoggingOut() {
        StellarisBladeDirectQueue.INSTANCE.clearAll();
        BlackHoleInteriorAudio.clear();
        StellarisStickyTooltipController.INSTANCE.reset();
    }

    @Override
    public void onResetDiagnostics() {
        StellarisBladeDirectQueue.INSTANCE.clearAll();
        StellarisBladeRenderQueue.beginWorldFrame();
        StellarisPhaseState.reset();
        StellarisPresenceController.INSTANCE.clear();
        StellarisSlashTrailManager.INSTANCE.clear();
        StarSeaVeilManager.INSTANCE.clear();
        EntropyStackFx.clearMeshCache();
        CelestialNebulaDomePass.resetDiagnostics();
        StellarisCloudHolePass.resetDiagnostics();
        GammaBurstFx.resetDiagnostics();
        CurvatureDomainFx.resetDiagnostics();
        CurvatureCollapseFx.resetDiagnostics();
        VacuumCollapseFx.resetDiagnostics();
        VacuumAftermathFx.resetDiagnostics();
        StellarisCurvatureGhostRenderer.clearCache();
        StellarisBladeRenderTypes.resetContinuousPhases();
        BlackHoleInteriorAudio.clear();
        StellarisCastBanner.clear();
        StellarisCutsceneController.INSTANCE.clear();
        CinematicSkyPass.resetDiagnostics();
        StringCutEntitySliceRegistry.clear();
    }

    @Override
    public void onShadersReloaded() {
        StellarisBladeShellCache.INSTANCE.clear();
        StellarisBladeRenderTypes.clearCaches();
        StellarisBladeRenderQueue.clearVboCache();
        LiquidGlassTooltipPass.INSTANCE.clearDegraded();
        StellarisStickyTooltipController.INSTANCE.reset();
    }

    @Override
    public void onDestroyGpuResources() {
        StellarisBladeDirectQueue.INSTANCE.clearAll();
        StellarisBladeShellCache.INSTANCE.clear();
        StellarisBladeRenderTypes.clearCaches();
        StellarisBladeRenderQueue.clearVboCache();
        StellarisBladeRenderQueue.beginWorldFrame();
        LiquidGlassTooltipPass.INSTANCE.release();
        StellarisGuiHaloRenderer.destroy();
        StellarisLightningRenderer.destroy();
        CurvatureDomainFx.destroySharedBuffers();
        StellarisGravityFunnelRenderer.destroy();
        StellarisCurvatureCageRenderer.destroy();
        StellarisCurvatureGhostRenderer.destroy();
        StellarisCurvatureShockwaveRenderer.destroy();
        StellarisVacuumBubbleRenderer.destroy();
    }

    @Override
    public boolean hasWorkToRender(Vec3 cameraPos) {
        return StellarisCutsceneController.INSTANCE.isActive() || StellarisBladeRenderQueue.hasPending();
    }

    @Override
    public void onClientTick(ClientLevel level, boolean paused) {
        BlackHoleInteriorAudio.tick(level, paused);
        StellarisCastBanner.tick(paused);
        StellarisCutsceneController.INSTANCE.tick(level, paused);
        if (level == null || paused) {
            return;
        }
        StellarisPresenceController.INSTANCE.tick(level);
        StellarisSlashTrailManager.INSTANCE.tick(level);
        StarSeaVeilManager.INSTANCE.tick(level);
        StellarisPhaseState.tick(level, false);
    }

    @Override
    public float onBeginRenderFrame(FxFrame frame, int frameSeq, OpticsState optics) {
        StringCutEntitySliceRegistry.prune(frameSeq);
        StellarisCutsceneController.INSTANCE.advanceRenderFrame(frame.partialTick);
        StellarisCutsceneController.INSTANCE.contributeOptics(optics);
        return StellarisCutsceneController.INSTANCE.shakeStrength();
    }

    @Override
    public void onEndRenderFrame() {
        StringCutEntitySliceRegistry.clear();
    }

    @Override
    public void onBeginWorldFrame() {
        StellarisBladeRenderQueue.beginWorldFrame();
    }

    @Override
    public float activeBladePhase() {
        return StellarisPhaseState.bladePhase();
    }

    @Override
    public boolean hasPendingHandHdr() {
        return StellarisBladeRenderQueue.hasPending();
    }

    @Override
    public boolean flushIntoHdrGeo(FxFrame frame, EnginePipeline.RenderContext ctx) {
        return StellarisBladeRenderQueue.flushIntoHdrGeo(frame, ctx);
    }

    @Override
    @Nullable
    public EnginePass buildSkyDomePass(FxFrame frame, EngineQuality.Spec spec, SkyRequest skyReq) {
        return CelestialNebulaDomePass.buildPassFromRequest(frame, spec, skyReq);
    }

    @Override
    public void resetSkyDiagnostics() {
        CelestialNebulaDomePass.resetDiagnostics();
        StellarisCloudHolePass.resetDiagnostics();
        CinematicSkyPass.resetDiagnostics();
    }

    @Override
    public boolean applyCloudHoleTraceUniforms(
            EngineShaderProgram shader,
            FxFrame frame,
            EngineQuality.Spec spec,
            SkyRequest.CloudHoleEntry hole,
            int traceW,
            int traceH,
            int frameCounter,
            boolean historyOk,
            Matrix4f prevViewProj,
            float dCamX,
            float dCamY,
            float dCamZ
    ) {
        if (!(hole instanceof StellarisCloudHolePass.CloudHoleDesc desc)) {
            return false;
        }
        StellarisCloudHolePass.applyTraceUniforms(
                shader, frame, spec, desc, traceW, traceH, frameCounter,
                historyOk, prevViewProj, dCamX, dCamY, dCamZ
        );
        return true;
    }

    @Override
    public boolean applyCloudHoleCompositeUniforms(
            EngineShaderProgram shader,
            FxFrame frame,
            SkyRequest.CloudHoleEntry hole,
            int traceW,
            int traceH
    ) {
        if (!(hole instanceof StellarisCloudHolePass.CloudHoleDesc desc)) {
            return false;
        }
        StellarisCloudHolePass.applyCompositeUniforms(shader, frame, desc, traceW, traceH);
        return true;
    }

    @Override
    public boolean isCutsceneShaderReady() {
        return EngineShaders.cutsceneAnyReady();
    }

    @Override
    public long cutsceneActivationOrder() {
        return EngineCutsceneBridge.activationOrder(EngineCutsceneBridge.DEFAULT_DIRECTOR_ID);
    }

    @Override
    @Nullable
    public EngineCutsceneBridge.CutsceneSnapshot latestCutsceneSnapshot() {
        return StellarisCutsceneController.INSTANCE.latestSnapshot();
    }

    @Override
    public boolean hasCutsceneStageFx() {
        return StellarisDirectorCamera.INSTANCE.isActive() && StellarisDirectorCamera.INSTANCE.stageFxAlpha() > 0.01F;
    }

    @Override
    public void renderCutsceneStageBody(FxGeometry out, FxFrame frame) {
        StellarisCutsceneStageRenderer.INSTANCE.renderBody(out, frame);
    }

    @Override
    public void renderCutsceneStageHdr(FxGeometry out, FxFrame frame) {
        StellarisCutsceneStageRenderer.INSTANCE.renderHdr(out, frame);
    }

    @Override
    public boolean renderCutscene(
            EnginePipeline pipe,
            EnginePipelineFrameState st,
            EngineCutsceneBridge.CutsceneSnapshot snap,
            EngineQuality.Spec spec,
            SceneTarget primary,
            @Nullable SceneTarget secondary,
            boolean crossfadeMode
    ) {
        if (!(snap instanceof StellarisCutsceneController.FrameSnapshot fs)) {
            return false;
        }
        return CinematicSkyPass.renderCutscene(
                pipe, fs, pipe.targets().skyLut, primary, secondary,
                crossfadeMode ? st.currentSceneTex : 0,
                crossfadeMode ? st.currentEmitTex : 0,
                crossfadeMode && st.hasSceneEmit,
                crossfadeMode,
                st.blueNoiseTex, st.blackbodyTex, st.noise3dTex, st.diskNoiseTex,
                st.width, st.height, st.frameCounter, spec
        );
    }

    @Override
    public void renderCutsceneLetterboxBars(int width, int height, float amount) {
        CinematicSkyPass.renderLetterboxBars(width, height, amount);
    }

    @Override
    public void onCutsceneError() {
        StellarisCutsceneController.INSTANCE.clear();
        CinematicSkyPass.resetDiagnostics();
    }

    @Override
    public void collectProfilerStats(float[] outNearestCamDist, int[] outCounts) {
        outNearestCamDist[0] = Math.min(outNearestCamDist[0], GammaBurstFx.lastNearestCameraDist());
        outCounts[0] += GammaBurstFx.activeStrikeCount();
        outCounts[1] += GammaBurstFx.activeBeamCount();
        outCounts[2] += GammaBurstFx.lastLightningBoltCount();
        outCounts[3] += GammaBurstFx.lastDustActiveCount();
        outCounts[4] += GammaBurstFx.lastCraterActiveCount();
        outCounts[5] += GammaBurstFx.lastPlumeActiveCount();
        outCounts[6] += StarSeaVeilManager.INSTANCE.activePanelCount();
        outCounts[7] += StarSeaVeilManager.INSTANCE.activeSwordCount();
    }
}
