package qwq.qingyi.annihilationblade.client.annihilation_blade.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.entity.EntitySlashEffect;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL13;
import qwq.qingyi.annihilationblade.client.annihilation_blade.TerminusTooltipEvents;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade.TerminusBladeDirectQueue;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade.TerminusBladeRenderQueue;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade.TerminusBladeRenderTypes;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade.TerminusBladeRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade.TerminusBladeShellCache;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade.TerminusPhaseState;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.causal.TerminusCausalPoseHistory;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.causal.TerminusEntitySliceRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.causality.TerminusCausalityFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.causality.TerminusCausalityRiftRegistry;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.dankong.TerminusDankongFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.echo.TerminusEchoV3Fx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.gui.TerminusGuiHaloRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.judgement.TerminusJudgementFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.judgement.TerminusJudgementNode;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.phantom.TerminusSummonedSwordManager;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.pose.TerminusCameraDynamics;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.pose.TerminusFirstPersonHandDynamics;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.pose.TerminusPoseController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.presence.TerminusPresenceController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.slash.TerminusSlashTrailManager;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.spatial_fracture.TerminusCutsceneController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.spatial_fracture.TerminusCutscenePass;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.spatial_fracture.TerminusDirectorCamera;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.spatial_fracture.TerminusSpatialAftermathFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.spatial_fracture.TerminusSpatialAudioDirector;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.spatial_fracture.TerminusSpatialFractureFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.tesseract.TesseractDimensionController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.tesseract.TesseractWorldSnapshot;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusBlueprintInspector;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusGuiColorPass;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusLiquidGlassPass;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusPoemDirector;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusResonanceVfxRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusShardField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusStickyTooltipController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipBladeRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion.TerminusBlueprintField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion.TerminusVoidDominionFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion.TerminusVoidEntityRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.world_rift.TerminusDankongRiftBridge;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.world_rift.TerminusWorldRiftFx;
import qwq.qingyi.annihilationblade.common.AnnihilationBladeItemSupport;
import qwq.qingyi.annihilationblade.modern_ui.TerminusRedactionAtlas;
import qwq.qingyi.annihilationblade.render.FxTypes;
import qwq.qingyi.annihilationblade.render_engine.EngineCameraShake;
import qwq.qingyi.annihilationblade.render_engine.EngineClientDispatcher;
import qwq.qingyi.annihilationblade.render_engine.EngineCutsceneBridge;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;
import qwq.qingyi.annihilationblade.render_engine.EngineManager;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.EnginePipelineFrameState;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.FxGeometry;
import qwq.qingyi.annihilationblade.render_engine.HandPostPass;
import qwq.qingyi.annihilationblade.render_engine.RenderModule;
import qwq.qingyi.annihilationblade.render_engine.audio.AudioEngine;
import qwq.qingyi.annihilationblade.render_engine.audio.DimensionAcousticDirector;
import qwq.qingyi.annihilationblade.render_engine.audio.TerminusAudioBank;
import qwq.qingyi.annihilationblade.render_engine.capture.CinemaTextures;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineQuality;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.mesh.EntityMeshCapture;
import qwq.qingyi.annihilationblade.render_engine.optics.OpticsState;
import qwq.qingyi.annihilationblade.render_engine.target.SceneTarget;
import qwq.qingyi.annihilationblade.render_engine.world.WorldSliceController;

/**
 * 湮灭之刃（Annihilation Blade）向通用渲染引擎 {@code render_engine} 注册的主业务模块入口（26.1.2 Fabric 版）。
 * <p>
 * 负责统一协调：
 * <ul>
 *   <li>交互式黑洞碎镜 Tooltip 生命周期与 GPU 资源回收；</li>
 *   <li>刀体原生直绘队列、第一人称独立真 HDR Bloom（{@code HandPostPass}）、破碎镜界光轮常驻奇观、
 *       第一/第三人称居合姿态与电影运镜、三阶段空间玻璃撕裂刀光、3D 黑曜紫晶反曲幻影刃与 45° 菱形圣物 GUI 光环；</li>
 *   <li>全部 1 SA + 6 SE 与四维超立方体真维度管线的渲染调度与过场接管。</li>
 * </ul>
 */
public final class TerminusRenderModule implements RenderModule, RenderModule.HandHdrCapability, RenderModule.CutsceneCapability {
    public static final String MODULE_ID = "annihilation_blade";
    public static final String HAND_RENDERER_KEY = "terminus";
    public static final String DIRECTOR_ID = "terminus";

    public static final TerminusRenderModule INSTANCE = new TerminusRenderModule();

    private TerminusRenderModule() {
    }

    public static void register() {
        EngineManager.registerModule(INSTANCE);
    }

    @Override
    public String moduleId() {
        return MODULE_ID;
    }

    @Override
    public void onRegister() {
        TerminusConfigSnapshot.refresh();
        CinemaTextures.INSTANCE.startBackgroundPreload();
        TerminusAudioBank.ensurePreloadedAsync();

        // 1. 拔刀/纳刀仪式与实时刀尖轨迹通道绑定
        TerminusBladeRenderer.setBladeEdgeSink(TerminusSlashTrailManager.INSTANCE);
        TerminusPhaseState.addCeremonyListener(TerminusPresenceController.INSTANCE);
        TerminusPhaseState.addCeremonyListener(TerminusPoseController.INSTANCE);
        TerminusPhaseState.addCeremonyListener(TerminusFirstPersonHandDynamics.INSTANCE);
        TerminusPhaseState.addCeremonyListener(TerminusCameraDynamics.INSTANCE);

        // 2. 低频电影运镜通道（顺斩微倾 + 呼吸 FOV）
        EngineCameraShake.addCinematicMotionSource(TerminusCameraDynamics.INSTANCE);

        // 3. 通用客户端 Mixin 多武器钩子注册（GUI 菱形圣物光环 / 虚空刀光 / 3D 幻影刃 / 第三人称居合 / 第一人称手部动势）
        EngineHookRegistry.registerGuiItemHalo(new EngineHookRegistry.GuiItemHaloHook() {
            @Override
            public String hookId() {
                return "terminus";
            }

            @Override
            public boolean matches(ItemStack stack) {
                return AnnihilationBladeItemSupport.isAnnihilationBlade(stack);
            }

            @Override
            public void renderUnderlay(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, int guiOffset) {
                TerminusGuiHaloRenderer.renderUnderlay(graphics, x, y, guiOffset);
            }

            @Override
            public void renderOverlay(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, int guiOffset) {
                TerminusGuiHaloRenderer.renderOverlay(graphics, x, y, guiOffset);
            }
        });

        EngineHookRegistry.registerSlashEffect(new EngineHookRegistry.SlashEffectHook() {
            @Override
            public String hookId() {
                return "terminus";
            }

            @Override
            public boolean tryIntercept(EntitySlashEffect entity) {
                if (!TerminusConfigSnapshot.current().replaceVanillaSlashEffect() || !TerminusShaders.slashReady()) {
                    return false;
                }
                Entity owner = entity.getOwner() != null ? entity.getOwner() : entity.getShooter();
                if (owner instanceof LivingEntity living && AnnihilationBladeItemSupport.isHoldingAnnihilationBlade(living)) {
                    TerminusSlashTrailManager.INSTANCE.onEntitySlashObserved(entity);
                    TerminusSlashTrailManager.INSTANCE.recordVanillaSlashIntercepted();
                    return true;
                }
                return false;
            }
        });

        EngineHookRegistry.registerSummonedSword(new EngineHookRegistry.SummonedSwordHook() {
            @Override
            public String hookId() {
                return "terminus";
            }

            @Override
            public boolean tryIntercept(EntityAbstractSummonedSword entity, float partialTicks) {
                if (!TerminusConfigSnapshot.current().replaceVanillaSummonedSword() || !TerminusShaders.phantomBladeReady()) {
                    return false;
                }
                if (!TerminusSummonedSwordManager.INSTANCE.isTerminusOwnedSword(entity)) {
                    return false;
                }
                TerminusSummonedSwordManager.INSTANCE.onSummonedSwordRender(entity, partialTicks);
                TerminusSummonedSwordManager.INSTANCE.recordVanillaSwordIntercepted();
                return true;
            }
        });

        EngineHookRegistry.registerPlayerPose(TerminusPoseController.INSTANCE);
        EngineHookRegistry.registerFirstPersonHand(TerminusFirstPersonHandDynamics.INSTANCE);
        EngineHookRegistry.registerEntitySuppression(TerminusEntitySliceRenderer.SUPPRESSION_HOOK);
        EngineHookRegistry.registerEntitySuppression(TerminusVoidEntityRenderer.SUPPRESSION_HOOK);
        EngineHookRegistry.registerEntityStasis(TerminusEchoV3Fx.STASIS_HOOK);
        EngineHookRegistry.registerEntityStasis(TerminusVoidEntityRenderer.STASIS_HOOK);

        // 3.5 注册湮灭之刃新管线网络特效事件工厂（全量接入）
        EngineClientDispatcher.registerFactory(FxTypes.TERMINUS_DANKONG, TerminusDankongFx::new);
        EngineClientDispatcher.registerFactory(FxTypes.TERMINUS_WORLD_RIFT, TerminusWorldRiftFx::new);
        EngineClientDispatcher.registerPooledHandler(FxTypes.TERMINUS_CAUSALITY_COLLAPSE, TerminusCausalityFx::acceptPacket);
        EngineClientDispatcher.registerFactory(FxTypes.TERMINUS_ECHO_V3, TerminusEchoV3Fx::new);
        EngineClientDispatcher.registerFactory(FxTypes.TERMINUS_PHANTOM_JUDGEMENT, TerminusJudgementFx::new);
        EngineClientDispatcher.registerFactory(FxTypes.TERMINUS_VOID_DOMINION, TerminusVoidDominionFx::new);
        EngineClientDispatcher.registerFactory(FxTypes.TERMINUS_SPATIAL_FRACTURE, TerminusSpatialFractureFx::new);

        AudioEngine.registerReloadListener(TerminusSpatialAudioDirector::onResourceReload);

        // 3.6 注册湮灭之刃专属多武器过场导演代理（与无尽星空 0 冲突抢占仲裁）
        EngineCutsceneBridge.registerDirectorDelegate(DIRECTOR_ID, new EngineCutsceneBridge.DirectorDelegate() {
            @Override
            public boolean isCameraActive() {
                return TerminusDirectorCamera.INSTANCE.isActive();
            }

            @Override
            @Nullable
            public EngineCutsceneBridge.CameraPose computeCameraPose(
                    BlockGetter level, Entity entity, Vec3 vanillaPos, float vanillaYaw, float vanillaPitch, float partialTick
            ) {
                TerminusDirectorCamera.Pose pose = TerminusDirectorCamera.INSTANCE.computeCameraPose(
                        level, entity, vanillaPos, vanillaYaw, vanillaPitch, partialTick
                );
                if (pose == null) {
                    return null;
                }
                return new EngineCutsceneBridge.CameraPose(
                        pose.position(), pose.yawDeg(), pose.pitchDeg(), pose.rollDeg(), pose.detached()
                );
            }

            @Override
            public float currentRollDeg() {
                return TerminusDirectorCamera.INSTANCE.currentRollDeg();
            }

            @Override
            public double resolveMovieFov(double currentFov) {
                return TerminusDirectorCamera.INSTANCE.resolveMovieFov(currentFov);
            }

            @Override
            public boolean shouldLockMouseLook() {
                return TerminusCutsceneController.INSTANCE.isActive() || TerminusDirectorCamera.INSTANCE.shouldLockInput();
            }

            @Override
            public boolean shouldLockMovementInput() {
                return TerminusCutsceneController.INSTANCE.isActive() || TerminusDirectorCamera.INSTANCE.shouldLockInput();
            }

            @Override
            public boolean shouldHideFirstPersonHand() {
                return TerminusCutsceneController.INSTANCE.shouldHideFirstPersonHand();
            }

            @Override
            public boolean tryConsumeEscSkip() {
                return TerminusCutsceneController.INSTANCE.tryConsumeEscSkip();
            }

            @Override
            public float casterPoseWeight() {
                return TerminusDirectorCamera.INSTANCE.casterPoseWeight();
            }

            @Override
            public boolean isShowingCasterCloseUp(LivingEntity entity) {
                return TerminusDirectorCamera.INSTANCE.isShowingCasterCloseUp(entity);
            }

            @Override
            public boolean applyCloseUpPose(LivingEntity entity, PlayerModel model, float weight) {
                return TerminusDirectorCamera.INSTANCE.applyCloseUpPose(entity, model, weight);
            }

            @Override
            public boolean isAnyDirectorStateActive() {
                return TerminusCutsceneController.INSTANCE.isActive() || TerminusDirectorCamera.INSTANCE.isActive();
            }

            @Override
            public void onPreempted() {
                TerminusCutsceneController.INSTANCE.skipLocally();
            }
        });

        // 4. 第一人称独立真 HDR Bloom 通道注册（支持 bladeVoid + bladeLuminous 双专属 HDR 着色器与冷靛/洋红/蓝图定制星芒色）
        HandPostPass.INSTANCE.registerEntryRenderer(HAND_RENDERER_KEY, new HandPostPass.HandEntryRenderer() {
            @Override
            public boolean allowDepthSlice() {
                return TerminusBladeRenderTypes.allowFirstPersonDepthSlice();
            }

            @Override
            public boolean isShaderReady() {
                return TerminusShaders.bladeReady();
            }

            @Nullable
            @Override
            public EngineShaderProgram resolveBladeHdrShader() {
                return TerminusShaders.bladeHdr;
            }

            @Override
            public boolean resolveStreakTint(float[] outRgb) {
                if (outRgb == null || outRgb.length < 3) {
                    return false;
                }
                float lib = TerminusPhaseState.liberationPhase();
                float bp = TerminusPhaseState.blueprintPhase();
                float r = 0.20F * (1.0F - lib) + 0.96F * lib;
                float g = 0.90F * (1.0F - lib) + 0.24F * lib;
                float b = 1.00F * (1.0F - lib) + 0.85F * lib;
                outRgb[0] = r * (1.0F - bp) + 0.965F * bp;
                outRgb[1] = g * (1.0F - bp) + 0.982F * bp;
                outRgb[2] = b * (1.0F - bp) + 1.000F * bp;
                return true;
            }

            @Override
            public boolean drawHandEntry(
                    HandPostPass.HandEntry entry,
                    EngineShaderProgram defaultBladeHdr,
                    int handDepthTex,
                    int blackbodyTex,
                    int blueNoiseTex,
                    int noise3dTex
            ) {
                EngineShaderProgram shader = (entry.shaderMode == 1) ? TerminusShaders.bladeLuminousHdr : defaultBladeHdr;
                if (shader == null || shader.isClosed()) {
                    return false;
                }
                EngineVertexBuffer vbo = TerminusBladeRenderQueue.getOrBakeBladeVbo(entry.model, entry.target);
                if (vbo == null) {
                    return false;
                }
                int texId = EngineGlBackend.glTextureId(entry.texture);
                shader.setSampler("Sampler0", texId);
                shader.setSampler("Sampler1", handDepthTex);
                shader.setSampler("Sampler2", texId);
                shader.setSampler("Sampler3", blackbodyTex);
                shader.setSampler("Sampler4", blueNoiseTex);
                TerminusBladeRenderTypes.applyBladeUniforms(shader, entry.shaderMode, false, true, true, entry.momentum);
                shader.setDefaultUniforms(entry.modelView, entry.projection);
                vbo.bind();
                shader.apply();
                try {
                    EnginePipeline.bindNoise3D(shader.getId(), noise3dTex);
                    vbo.draw();
                    return true;
                } finally {
                    GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
                    shader.clear();
                    EngineVertexBuffer.unbind();
                }
            }
        });
    }

    @Override
    public void onClientTick(ClientLevel level, boolean paused) {
        TerminusConfigSnapshot.refresh();
        TerminusPhaseState.tick(level, paused);
        TerminusCutsceneController.INSTANCE.tick(level, paused);
        TesseractDimensionController.INSTANCE.tick(level, paused);
        if (level == null) {
            TerminusPresenceController.INSTANCE.clear();
            TerminusSlashTrailManager.INSTANCE.clear();
            TerminusSummonedSwordManager.INSTANCE.clear();
            TerminusCausalPoseHistory.INSTANCE.clear();
            TerminusEntitySliceRenderer.clearAllSuppressions();
            TerminusVoidEntityRenderer.clearAllHooks();
            TerminusBlueprintField.clear();
            TerminusEchoV3Fx.clearStasis();
            TerminusJudgementNode.Coordinator.clear();
            TerminusSpatialFractureFx.clearLiveRegistry();
            TerminusSpatialAftermathFx.clearActiveList();
            TerminusPoseController.INSTANCE.reset();
            TerminusFirstPersonHandDynamics.INSTANCE.reset();
            TerminusCameraDynamics.INSTANCE.reset();
            return;
        }
        if (!paused) {
            TerminusCausalPoseHistory.INSTANCE.tick(level);
            TerminusPresenceController.INSTANCE.tick(level);
            TerminusSlashTrailManager.INSTANCE.tick(level);
            TerminusSummonedSwordManager.INSTANCE.tick(level);
        }
    }

    @Override
    public void onBeginWorldFrame() {
        TerminusBladeRenderQueue.beginWorldFrame();
        TerminusBladeDirectQueue.INSTANCE.beginWorldFrame();
        TesseractWorldSnapshot.INSTANCE.maybeCaptureFromWorldCapture();
    }

    @Override
    public void onLoggingOut() {
        TerminusPhaseState.reset();
        TerminusBladeDirectQueue.INSTANCE.clearAll();
        TerminusPresenceController.INSTANCE.clear();
        TerminusSlashTrailManager.INSTANCE.clear();
        TerminusSummonedSwordManager.INSTANCE.clear();
        TerminusCausalPoseHistory.INSTANCE.clear();
        TerminusEntitySliceRenderer.clearAllSuppressions();
        TerminusVoidEntityRenderer.clearAllHooks();
        TerminusBlueprintField.clear();
        TerminusEchoV3Fx.clearStasis();
        TerminusJudgementNode.Coordinator.clear();
        TerminusDankongRiftBridge.clear();
        TerminusCausalityFx.clearPool();
        TerminusCutsceneController.INSTANCE.clear();
        TerminusDirectorCamera.INSTANCE.deactivate();
        TerminusSpatialFractureFx.clearLiveRegistry();
        TerminusSpatialAftermathFx.clearActiveList();
        TerminusSpatialAudioDirector.stopAllImmediate();
        TesseractDimensionController.INSTANCE.clear();
        TesseractWorldSnapshot.INSTANCE.destroy();
        EntityMeshCapture.resetDiagnostics();
        WorldSliceController.clear();
        DimensionAcousticDirector.resetState();
        TerminusPoseController.INSTANCE.reset();
        TerminusFirstPersonHandDynamics.INSTANCE.reset();
        TerminusCameraDynamics.INSTANCE.reset();
        TerminusStickyTooltipController.INSTANCE.reset();
        TerminusLiquidGlassPass.INSTANCE.setDebugPreviewMode(TerminusLiquidGlassPass.DebugPreviewMode.OFF);
        TerminusShardField.INSTANCE.setDebugPoemLineOverride(-1);
        TerminusPoemDirector.INSTANCE.setDebugOverride(-1.0F, false);
        TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
        TerminusTooltipEvents.clearDebugPreviewState();
    }

    @Override
    public void onResetDiagnostics() {
        TerminusPhaseState.reset();
        TerminusBladeDirectQueue.INSTANCE.clearAll();
        TerminusPresenceController.INSTANCE.clear();
        TerminusSlashTrailManager.INSTANCE.clear();
        TerminusSummonedSwordManager.INSTANCE.clear();
        TerminusCausalPoseHistory.INSTANCE.clear();
        TerminusEntitySliceRenderer.clearAllSuppressions();
        TerminusVoidEntityRenderer.clearAllHooks();
        TerminusBlueprintField.clear();
        TerminusEchoV3Fx.clearStasis();
        TerminusJudgementNode.Coordinator.clear();
        TerminusDankongRiftBridge.clear();
        TerminusCausalityFx.clearPool();
        TerminusCutsceneController.INSTANCE.clear();
        TerminusDirectorCamera.INSTANCE.deactivate();
        TerminusSpatialFractureFx.clearLiveRegistry();
        TerminusSpatialAftermathFx.clearActiveList();
        TerminusSpatialAudioDirector.stopAllImmediate();
        TesseractDimensionController.INSTANCE.stopDebugPreview();
        EntityMeshCapture.resetDiagnostics();
        WorldSliceController.clear();
        DimensionAcousticDirector.resetState();
        TerminusPoseController.INSTANCE.reset();
        TerminusFirstPersonHandDynamics.INSTANCE.reset();
        TerminusCameraDynamics.INSTANCE.reset();
        TerminusStickyTooltipController.INSTANCE.reset();
    }

    @Override
    public void onShadersReloaded() {
        this.onTerminusShadersReloaded();
    }

    /** 响应 {@link TerminusShaders} 自身着色器重载回调。 */
    public void onTerminusShadersReloaded() {
        TerminusBladeRenderTypes.clearCaches();
        TerminusBladeRenderQueue.clearVboCache();
        TerminusBladeDirectQueue.INSTANCE.clearAll();
        TerminusBladeShellCache.INSTANCE.clear();
        TerminusGuiHaloRenderer.destroy();
        TerminusRedactionAtlas.INSTANCE.onResourceReload();
        TerminusLiquidGlassPass.INSTANCE.clearDegraded();
        TerminusTooltipBladeRenderer.invalidate();
        TerminusStickyTooltipController.INSTANCE.reset();
    }

    @Override
    public void onDestroyGpuResources() {
        TerminusBladeRenderTypes.clearCaches();
        TerminusBladeRenderQueue.clearVboCache();
        TerminusBladeDirectQueue.INSTANCE.clearAll();
        TerminusBladeShellCache.INSTANCE.clear();
        TerminusGuiHaloRenderer.destroy();
        TerminusRedactionAtlas.INSTANCE.destroy();
        TerminusTooltipBladeRenderer.release();
        TerminusResonanceVfxRenderer.INSTANCE.release();
        TerminusLiquidGlassPass.INSTANCE.release();
        TerminusGuiColorPass.release();
        TesseractWorldSnapshot.INSTANCE.destroy();
    }

    @Override
    public boolean hasWorkToRender(Vec3 cameraPos) {
        return TerminusBladeRenderQueue.hasPending()
                || TerminusBladeDirectQueue.INSTANCE.hasPending()
                || TerminusPresenceController.INSTANCE.hasVisibleGeometry()
                || TerminusCutsceneController.INSTANCE.isActive()
                || TesseractDimensionController.INSTANCE.isActive();
    }

    @Override
    public float onBeginRenderFrame(FxFrame frame, int frameSeq, OpticsState optics) {
        TerminusEntitySliceRenderer.pruneSuppressions(frameSeq);
        TerminusVoidEntityRenderer.pruneHooks(frameSeq);
        TerminusCutsceneController.INSTANCE.advanceRenderFrame(frame.partialTick);
        TerminusCutsceneController.INSTANCE.contributeOptics(optics);
        return 0.0F;
    }

    @Override
    public float activeBladePhase() {
        return TerminusPhaseState.liberationPhase();
    }

    @Override
    public HandHdrCapability handHdrCapability() {
        return this;
    }

    @Override
    public CutsceneCapability cutsceneCapability() {
        return this;
    }

    @Override
    public boolean hasPendingHandHdr() {
        return TerminusBladeRenderQueue.hasPending();
    }

    @Override
    public boolean flushIntoHdrGeo(FxFrame frame, EnginePipeline.RenderContext ctx) {
        return TerminusBladeRenderQueue.flushIntoHdrGeo(frame, ctx);
    }

    // ───────────────────────────── RenderModule.CutsceneCapability ─────────────────────────────

    @Override
    public boolean isCutsceneShaderReady() {
        return TerminusShaders.spatialCutsceneReady();
    }

    @Override
    public long cutsceneActivationOrder() {
        return EngineCutsceneBridge.activationOrder(DIRECTOR_ID);
    }

    @Nullable
    @Override
    public EngineCutsceneBridge.CutsceneSnapshot latestCutsceneSnapshot() {
        return TerminusCutsceneController.INSTANCE.latestSnapshot();
    }

    @Override
    public boolean hasCutsceneStageFx() {
        return false;
    }

    @Override
    public void renderCutsceneStageBody(FxGeometry out, FxFrame frame) {
    }

    @Override
    public void renderCutsceneStageHdr(FxGeometry out, FxFrame frame) {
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
        if (!(snap instanceof TerminusCutsceneController.FrameSnapshot fs)) {
            return false;
        }
        return TerminusCutscenePass.renderCutscene(pipe, st, fs, spec, primary, secondary, crossfadeMode);
    }

    @Override
    public boolean renderCustomCutsceneComposite(
            EnginePipeline pipe,
            EnginePipelineFrameState st,
            EngineCutsceneBridge.CutsceneSnapshot snap,
            EngineCutsceneBridge.CinemaPostSpec post,
            EngineQuality.Spec spec,
            EngineConfigSnapshot cfgSnap,
            OpticsState optics,
            int sceneTex,
            int bloomTex,
            int streakTex,
            float bloomStrength,
            float effectiveStreak,
            RenderTarget main
    ) {
        return TerminusCutscenePass.renderCustomComposite(
                pipe, st, snap, post, cfgSnap, optics, sceneTex, bloomTex, streakTex, bloomStrength, effectiveStreak, main
        );
    }

    @Override
    public void renderCutsceneLetterboxBars(int width, int height, float amount) {
        TerminusCutscenePass.renderLetterboxBars(width, height, amount);
    }

    @Override
    public void onCutsceneError() {
        TerminusCutsceneController.INSTANCE.clear();
    }

    public String statusSummary() {
        TerminusConfigSnapshot cfg = TerminusConfigSnapshot.current();
        return "Terminus[SA+6SE, " + TerminusShaders.statusSummary()
                + ", phase=" + String.format("%.2f/bp=%.2f", TerminusPhaseState.liberationPhase(), TerminusPhaseState.blueprintPhase())
                + ", bpZones=" + TerminusBlueprintField.activeCount()
                + ", sa=" + TerminusSpatialFractureFx.activeLiveCount() + "/aft=" + TerminusSpatialAftermathFx.activeCount()
                + (TerminusCutsceneController.INSTANCE.isActive() ? "/cutscene=ON" : "")
                + ", guard=" + TerminusBladeRenderTypes.effectiveGuardMode().name()
                + ", presence=" + TerminusPresenceController.INSTANCE.lastVisibleCount()
                + ", rifts=" + TerminusCausalityRiftRegistry.activeCount()
                + ", slice=" + WorldSliceController.lastTrack().name()
                + ", poseHist=" + TerminusCausalPoseHistory.INSTANCE.trackedCount()
                + ", efx=" + DimensionAcousticDirector.statusTag()
                + ", tooltip=" + cfg.tooltipStyle().name() + "]";
    }
}
