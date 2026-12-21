package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.debug;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.audio.BlackHoleInteriorAudio;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisPhaseState;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.CelestialNebulaDomePass;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.StellarisEntityMeshCapture;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.StellarisSlashTrailManager;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.curvature.CurvatureCollapseFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.curvature.CurvatureDomainFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.CinematicSkyPass;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisCloudHolePass;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisCutsceneController;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisDirectorCamera;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.entropy.EntropyHeatDeathFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.entropy.EntropyStackFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.gamma_burst.GammaBurstFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.presence.StellarisPresenceController;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.star_sea.StarSeaVeilManager;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.string_cut.StringCutFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.vacuum.VacuumAftermathFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.vacuum.VacuumCollapseFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.LiquidGlassTooltipPass;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.render_engine.EngineManager;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.HandPostPass;
import qwq.qingyi.annihilationblade.render_engine.audio.AudioEngine;
import qwq.qingyi.annihilationblade.render_engine.audio.AudioSilencer;
import qwq.qingyi.annihilationblade.render_engine.capture.ProceduralAssets;
import qwq.qingyi.annihilationblade.render_engine.capture.RuneCache;
import qwq.qingyi.annihilationblade.render_engine.capture.WorldCapture;
import qwq.qingyi.annihilationblade.render_engine.gl.DiagnosticProfiler;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineQuality;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.FxCompat;
import qwq.qingyi.annihilationblade.render_engine.gl.GpuTimer;
import qwq.qingyi.annihilationblade.render_engine.gl.SkyRenderBudget;
import qwq.qingyi.annihilationblade.render_engine.particles.TboShaders;
import qwq.qingyi.annihilationblade.render_engine.target.ShadowProxy;

/**
 * 星穹引擎纯客户端调试指令：{@code /stellaris debug ...}（MC 26.1.2 Fabric {@link ClientCommands} 适配版）。
 */
public final class StellarisDebugCommand {
    private static boolean registered;

    private static final SuggestionProvider<FabricClientCommandSource> TEST_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(
                    new String[]{
                            "tooltip", "cutscene", "vacuum_collapse", "vacuum_collapse_a1a2",
                            "vacuum_collapse_a3a4", "vacuum_collapse_a5a7", "vacuum_collapse_live",
                            "vacuum_collapse_aftermath", "vacuum_collapse_distant", "vacuum_collapse_stress",
                            "curvature_collapse", "curvature", "gamma_burst", "string_cut",
                            "heat_death", "entropy_stack", "shatter", "blackhole",
                            "presence", "slash", "veil", "optics",
                            "relief", "scene", "bloom", "streak",
                            "godrays", "impact_safe", "impact_full", "particles",
                            "silence", "clouds"
                    },
                    builder
            );

    private static final SuggestionProvider<FabricClientCommandSource> TEST_SUBMODE_SUGGESTIONS = (ctx, builder) -> {
        String mode = "";
        try {
            mode = StringArgumentType.getString(ctx, "mode");
        } catch (IllegalArgumentException ignored) {
        }
        if ("tooltip".equalsIgnoreCase(mode)) {
            return SharedSuggestionProvider.suggest(
                    new String[]{
                            "dual", "compact", "pinned", "pure", "art", "classic", "legacy",
                            "law_curvature", "law_string", "law_entropy", "law_gamma", "law_vacuum", "off"
                    },
                    builder
            );
        }
        if ("cutscene".equalsIgnoreCase(mode)) {
            return SharedSuggestionProvider.suggest(
                    new String[]{
                            "full", "slow", "fast", "spaceonly", "stage", "s1", "s2",
                            "decay", "sanctum", "s3", "live", "overworld", "cave", "nether", "end", "stop"
                    },
                    builder
            );
        }
        return SharedSuggestionProvider.suggest(
                new String[]{"full", "slow", "a1a2", "a3a4", "a5a7", "live", "aftermath", "distant", "stress", "cancel"},
                builder
        );
    };

    private static final SuggestionProvider<FabricClientCommandSource> PRESET_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(
                    new String[]{"fallback", "balanced", "cinematic", "ultimate", "config"},
                    builder
            );

    private static final SuggestionProvider<FabricClientCommandSource> PHASE_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(
                    new String[]{"0.0", "0.35", "0.65", "1.0", "auto"},
                    builder
            );

    private static final SuggestionProvider<FabricClientCommandSource> GUARD_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(
                    new String[]{"refined", "hidden", "config"},
                    builder
            );

    private static final SuggestionProvider<FabricClientCommandSource> HANDBLOOM_SUGGESTIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(
                    new String[]{"on", "off", "config"},
                    builder
            );

    private StellarisDebugCommand() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommands.literal("stellaris")
                        .then(ClientCommands.literal("debug")
                                .then(ClientCommands.literal("status").executes(ctx -> {
                                    printStatus();
                                    return 1;
                                }))
                                .then(ClientCommands.literal("overlay")
                                        .then(ClientCommands.literal("on").executes(ctx -> {
                                            StellarisDebugOverlay.setEnabled(true);
                                            sendMsg("§b[Stellaris] §a已开启实时 GPU 耗时悬浮面板。");
                                            return 1;
                                        }))
                                        .then(ClientCommands.literal("off").executes(ctx -> {
                                            StellarisDebugOverlay.setEnabled(false);
                                            sendMsg("§b[Stellaris] §7已关闭实时 GPU 耗时悬浮面板。");
                                            return 1;
                                        }))
                                )
                                .then(ClientCommands.literal("diag")
                                        .then(ClientCommands.literal("on").executes(ctx -> {
                                            DiagnosticProfiler.setEnabled(true);
                                            sendMsg("§6[Stellaris Diag] §a已开启细粒度 GPU 子 Pass（伽马/星海光幕）与残影诊断日志。");
                                            sendMsg("§7提示：请配合 §b/stellaris debug overlay on §7实机复现，峰值与异常日志将自动写入 §flogs/latest.log §7（搜索 §e[Stellaris Diag]§7），亦可随时执行 §b/stellaris debug diag dump§7。");
                                            return 1;
                                        }))
                                        .then(ClientCommands.literal("off").executes(ctx -> {
                                            DiagnosticProfiler.setEnabled(false);
                                            sendMsg("§6[Stellaris Diag] §7已关闭细粒度诊断探针（恢复零开销常态）。");
                                            return 1;
                                        }))
                                        .then(ClientCommands.literal("dump").executes(ctx -> {
                                            for (String line : DiagnosticProfiler.buildDumpLines()) {
                                                sendMsg(line);
                                            }
                                            return 1;
                                        }))
                                        .then(ClientCommands.literal("reset").executes(ctx -> {
                                            DiagnosticProfiler.resetStats();
                                            sendMsg("§6[Stellaris Diag] §a已清零子 Pass 峰值统计。");
                                            return 1;
                                        }))
                                        .then(ClientCommands.literal("mute")
                                                .then(ClientCommands.argument("layer", StringArgumentType.word())
                                                        .suggests((ctx, builder) -> {
                                                            for (String opt : new String[]{"bloom", "emit", "hdr", "body", "all", "clear"}) {
                                                                builder.suggest(opt);
                                                            }
                                                            return builder.buildFuture();
                                                        })
                                                        .executes(ctx -> {
                                                            sendMsg(DiagnosticProfiler.applyCompositeMuteCommand(StringArgumentType.getString(ctx, "layer")));
                                                            return 1;
                                                        })
                                                )
                                        )
                                )
                                .then(ClientCommands.literal("test")
                                        .then(ClientCommands.argument("mode", StringArgumentType.word())
                                                .suggests(TEST_SUGGESTIONS)
                                                .executes(ctx -> spawnTest(StringArgumentType.getString(ctx, "mode"), ""))
                                                .then(ClientCommands.argument("submode", StringArgumentType.word())
                                                        .suggests(TEST_SUBMODE_SUGGESTIONS)
                                                        .executes(ctx -> spawnTest(
                                                                StringArgumentType.getString(ctx, "mode"),
                                                                StringArgumentType.getString(ctx, "submode")
                                                        ))
                                                )
                                        )
                                )
                                .then(ClientCommands.literal("preset")
                                        .then(ClientCommands.argument("level", StringArgumentType.word())
                                                .suggests(PRESET_SUGGESTIONS)
                                                .executes(ctx -> setPreset(StringArgumentType.getString(ctx, "level")))
                                        )
                                )
                                .then(ClientCommands.literal("phase")
                                        .then(ClientCommands.argument("value", StringArgumentType.word())
                                                .suggests(PHASE_SUGGESTIONS)
                                                .executes(ctx -> setPhase(StringArgumentType.getString(ctx, "value")))
                                        )
                                )
                                .then(ClientCommands.literal("guard")
                                        .then(ClientCommands.argument("mode", StringArgumentType.word())
                                                .suggests(GUARD_SUGGESTIONS)
                                                .executes(ctx -> setGuardMode(StringArgumentType.getString(ctx, "mode")))
                                        )
                                )
                                .then(ClientCommands.literal("handbloom")
                                        .then(ClientCommands.argument("state", StringArgumentType.word())
                                                .suggests(HANDBLOOM_SUGGESTIONS)
                                                .executes(ctx -> setHandBloom(StringArgumentType.getString(ctx, "state")))
                                        )
                                )
                                .then(ClientCommands.literal("unsheathe").executes(ctx -> {
                                    StellarisPhaseState.triggerDrawWave();
                                    sendMsg("§b[Stellaris] §a已触发拔刀星海点亮波与刀鞘符文共振脉冲。");
                                    return 1;
                                }))
                                .then(ClientCommands.literal("clear").executes(ctx -> {
                                    EngineManager.clear();
                                    LiquidGlassTooltipPass.INSTANCE.setDebugPreviewMode(LiquidGlassTooltipPass.DebugPreviewMode.OFF);
                                    sendMsg("§b[Stellaris] §7已清空全部星穹活跃特效、TBO 粒子、丝带池与液态玻璃调试预览。");
                                    return 1;
                                }))
                                .then(ClientCommands.literal("reset").executes(ctx -> {
                                    EnginePipeline.INSTANCE.resetDiagnostics();
                                    StellarisEntityMeshCapture.resetDiagnostics();
                                    LiquidGlassTooltipPass.INSTANCE.clearDegraded();
                                    sendMsg("§b[Stellaris] §a已重置熔断状态、浮雕缓存、活体抓拍与液态玻璃熔断、自适应降档与自动曝光缓冲。");
                                    return 1;
                                }))
                        )
        ));
    }

    private static void printStatus() {
        EnginePipeline pipe = EnginePipeline.INSTANCE;
        EngineQuality quality = pipe.quality();
        EngineQuality.Spec spec = quality.effectiveSpec();
        GpuTimer timer = pipe.gpuTimer();
        RuneCache cache = pipe.targets().runeCache;
        EngineConfigSnapshot snap = EngineConfigSnapshot.current();
        WorldCapture worldCap = WorldCapture.INSTANCE;

        sendMsg("§b§l========== Stellaris Engine Status ==========");
        sendMsg(String.format(
                Locale.ROOT,
                "§7Engine: %s §7| CoreShaders: %s §7| FullOptics: %s §7| Failed: %s §7| HeavyDeg: %s §7| ReliefDeg: %s §7| VeilDeg: %s §7| SkyDeg: %s §7| CloudDeg: %s §7| CineDeg: %s",
                pipe.active() ? "§aACTIVE" : "§cINACTIVE",
                EngineShaders.coreReady() ? "§aOK" : "§cNO",
                EngineShaders.fullOpticsReady() ? "§aOK" : "§ePARTIAL",
                pipe.isFailed() ? "§cYES" : "§aNO",
                pipe.isHeavyDegraded() ? "§eYES" : "§aNO",
                pipe.isReliefDegraded() ? "§eYES" : "§aNO",
                pipe.isVeilDegraded() ? "§eYES" : "§aNO",
                pipe.isSkyDegraded() ? "§eYES" : "§aNO",
                pipe.isCloudDegraded() ? "§eYES" : "§aNO",
                pipe.isCutsceneDegraded() ? "§eYES" : "§aNO"
        ));
        if (pipe.isFailed() && !pipe.lastFailureSummary().isEmpty()) {
            sendMsg("§cLastFailure: §f" + pipe.lastFailureSummary());
        }
        sendMsg(String.format(
                Locale.ROOT,
                "§7Preset: §f%s §7(cfg=%s, drop=%d) | Scale: §b%.2fx §7| VeilScale: §b%.2fx §7(%dst, cap=%d) | Binet: §b%d§7/Disk:§b%d §7| Budget: §e%.1f ms",
                spec.preset().name(),
                quality.configuredPreset().name(),
                quality.adaptiveDropLevels(),
                quality.currentHeavyScale(),
                quality.currentVeilScale(),
                spec.veilSteps(),
                spec.effectiveVeilMaxPanels(snap.starSeaVeilMaxPanels()),
                spec.blackHoleSteps(),
                spec.diskSubSamples(),
                spec.frameBudgetMs()
        ));
        sendMsg("§7BlackHole MRT-3: §f" + EngineShaders.blackHoleDiagnostic()
                + " §7| Veil MRT-2: §f" + EngineShaders.veilDiagnostic()
                + " §7| Relief-2: §f" + EngineShaders.reliefDiagnostic()
                + " §7| RuneCache: §f" + (cache.ready() ? ("§a" + cache.size() + "²") : "§eLAZY"));
        sendMsg(String.format(
                Locale.ROOT,
                "§7WorldCapture: track=§b%s §7| face=§f%dpx §7| rad=§f%.0f §7| faces=§a%d/6 §7(+%d/f) | meshSec=§b%d §7(%.2fms) | ent=§f%d",
                worldCap.activeTrack().label,
                worldCap.faceSize(),
                worldCap.captureRadius(),
                worldCap.completedFaceCount(),
                worldCap.facesUpdatedThisFrame(),
                worldCap.meshCache().bakedSectionCount(),
                worldCap.meshCache().lastBuildMs(),
                worldCap.entityBatch().lastCapturedEntities()
        ));
        sendMsg("§7TBO Instanced: §f" + TboShaders.INSTANCE.diagnostic()
                + " §7| Assets(5x incl. 512² WingAtlas " + String.format(Locale.ROOT, "%.0fx", ProceduralAssets.INSTANCE.appliedAnisotropy()) + " Aniso): "
                + (ProceduralAssets.INSTANCE.ready() ? "§aREADY" : "§ePENDING")
                + " §7| Warmup: " + (pipe.warmup().isCompleted() ? "§aDONE" : (pipe.warmup().warmedCount() + "/" + pipe.warmup().totalCount())));
        SkyRenderBudget.Snapshot skyBudget = SkyRenderBudget.current();
        sendMsg(String.format(
                Locale.ROOT,
                "§7Tooltip UI: §b%s §7| Cfg(Glass=%s BH=%s) | Preview=%s",
                LiquidGlassTooltipPass.INSTANCE.statusSummary(),
                snap.tooltipLiquidGlassEnabled() ? "§aON" : "§7OFF",
                snap.tooltipBlackHolePreviewEnabled() ? "§aON" : "§7OFF",
                LiquidGlassTooltipPass.INSTANCE.debugPreviewMode().name()
        ));
        sendMsg(String.format(
                Locale.ROOT,
                "§7Cutscene Shaders(106+2): SkyLut=%s §7/ S1=%s §7/ S2=%s §7/ SN=%s §7/ S3=%s §7| Cutscene: §b%s §7(Cam:%s Sh:%s L:%d C:%d BH:%d SA:%s Iso:%s)",
                EngineShaders.skyLut != null ? "§aOK" : "§cNO",
                EngineShaders.cutsceneS1Ready() ? "§aOK" : "§cNO",
                EngineShaders.cutsceneS2Ready() ? "§aOK" : "§cNO",
                EngineShaders.cutsceneSanctumReady() ? "§aOK" : "§cNO",
                EngineShaders.cutsceneS3Ready() ? "§aOK" : "§cNO",
                StellarisCutsceneController.INSTANCE.statusTag(),
                StellarisDirectorCamera.INSTANCE.stage().tag,
                CinematicSkyPass.lastActiveShaderTag(),
                CinematicSkyPass.lastLutSteps(),
                CinematicSkyPass.lastCloudSteps(),
                CinematicSkyPass.lastBhSteps(),
                StellarisCutsceneController.INSTANCE.isSaLocked() ? "§eLOCK" : "§7--",
                AudioSilencer.isCutsceneIsolated() ? "§dON" : "§7--"
        ));
        sendMsg(String.format(
                Locale.ROOT,
                "§7SA Core Shaders: Dome=%s§7/Cld=%s§7/VacDom=%s§7/VacBub=%s§7/Aur=%s§7/Spr=%s§7/Crat=%s§7/Shat=%s §7| CloudHole: %s §7(%dx%d %dst chk=%s) | SkyB: §b%.2f§7(d=%.2f c=%.2f a=%.2f p=%.2f)",
                EngineShaders.celestialDomeReady() ? "§aOK" : "§cNO",
                EngineShaders.cloudHoleReady() ? "§aOK" : "§cNO",
                EngineShaders.vacuumDomainReady() ? "§aOK" : "§cNO",
                EngineShaders.vacuumBubbleReady() ? "§aOK" : "§cNO",
                EngineShaders.vacuumAuroraReady() ? "§aOK" : "§cNO",
                (EngineShaders.starSpearReady() && EngineShaders.starSpearWarpReady()) ? "§aOK" : "§cNO",
                EngineShaders.craterAbyssReady() ? "§aOK" : "§cNO",
                EngineShaders.shatterReady() ? "§aOK" : "§cNO",
                StellarisCloudHolePass.lastActive() ? "§aRUN" : "§7IDLE",
                StellarisCloudHolePass.lastTraceW(),
                StellarisCloudHolePass.lastTraceH(),
                StellarisCloudHolePass.lastSteps(),
                StellarisCloudHolePass.lastCheckerboard() ? "2x2" : "FULL",
                skyBudget.concurrentLoad(),
                skyBudget.domeStepScale(),
                skyBudget.cloudStepScale(),
                skyBudget.auroraLayerScale(),
                skyBudget.particleRateScale()
        ));
        sendMsg(String.format(
                Locale.ROOT,
                "§7SA VacuumCollapse: active=§b%d §7| act=§d%s §7| Env=§e%s§7(cl=%.0fm) | Role=§f%s §7| Cine=%s §7| BH=%s §7| Aur=%s §7| Spr=§b%d §7| Ltn=§b%d §7| Veil=§5%.2f §7| Sil=%s §7| Boom=§b%dt §7| Shat=§b%d §7| Crat=%s §7| FullDome=%s§7(%dst)",
                VacuumCollapseFx.activeCount(),
                VacuumCollapseFx.lastActiveActLabel(),
                VacuumCollapseFx.lastEnvTag(),
                VacuumCollapseFx.lastClearanceMeters(),
                VacuumCollapseFx.lastObserverRole(),
                VacuumCollapseFx.lastCinematicSuppressed() ? "§eSUPP" : "§7OFF",
                VacuumCollapseFx.lastBlackHoleActive() ? "§aON" : "§7--",
                VacuumCollapseFx.lastAuroraActive() ? "§aON" : "§7--",
                VacuumCollapseFx.lastActiveSpearCount(),
                VacuumCollapseFx.lastActiveLightningCount(),
                VacuumCollapseFx.lastDarkVeil(),
                VacuumCollapseFx.lastSilenced() ? "§dMUTE" : "§7--",
                VacuumCollapseFx.lastBoomDelayTicks(),
                VacuumCollapseFx.lastShatterCount(),
                VacuumCollapseFx.lastCraterActive() ? "§6ON" : "§7--",
                CelestialNebulaDomePass.lastFullDomeActive() ? "§aON" : "§7OFF",
                CelestialNebulaDomePass.lastEffectiveSteps()
        ));
        sendMsg(String.format(
                Locale.ROOT,
                "§7SA Aftermath & Audio: Aft=§b%d§7(§b%s§7 rem=%.1fs) | CloudScar=%s §7| OggAudio=§a%s §7| BHIn=%s §7| WorldGain=§b%.0f%% §7(Tin=%dt) | Cfg(Aft=%.0fs Scar=%.0fs Banner=%s)",
                VacuumAftermathFx.activeCount(),
                VacuumAftermathFx.lastStageTag(),
                VacuumAftermathFx.lastRemainingSeconds(),
                VacuumAftermathFx.lastCloudScarActive() ? "§aON" : "§7--",
                AudioEngine.statusTag(),
                BlackHoleInteriorAudio.isInsideHorizon() ? "§bIN" : "§7--",
                AudioSilencer.currentWorldGainRatio() * 100.0F,
                AudioSilencer.tinnitusRemainingTicks(),
                snap.saAftermathSeconds(),
                snap.saCloudScarSeconds(),
                snap.saCastBannerEnabled() ? "§aON" : "§7OFF"
        ));
        sendMsg(String.format(
                Locale.ROOT,
                "§7SE1~SE4: Ent=§b%d§7/%d | HD=§b%d§7 | Str=§b%d§7 | Gamma=§b%d§7/2 | Curv=§b%d§7/2(W:%d Fn:%d Cg:%d Gh:%d Tm:%d | Worm:%d/%d Spl:%d Shk:%d)",
                EntropyStackFx.activeTargetCount(),
                EntropyStackFx.MAX_TARGETS,
                EntropyHeatDeathFx.lastBatchedBubbleCount(),
                StringCutFx.activeCastCount(),
                GammaBurstFx.activeStrikeCount(),
                CurvatureDomainFx.activeDomainCount(),
                CurvatureDomainFx.lastBatchedWellCount(),
                CurvatureDomainFx.lastFunnelCount(),
                CurvatureDomainFx.lastCageCount(),
                CurvatureDomainFx.lastGhostCount(),
                CurvatureDomainFx.lastTemporalZoneCount(),
                CurvatureCollapseFx.lastWormholeCount(),
                spec.maxWormholeLenses(),
                CurvatureCollapseFx.lastOverlapSplits(),
                CurvatureCollapseFx.lastShockwaveCount()
        ));
        Float phaseLock = StellarisPhaseState.debugPhaseOverride();
        sendMsg(String.format(
                Locale.ROOT,
                "§7Blade & Optics: Phase=§d%.2f%s §7| Guard=§f%s §7| HandBloom=§b%s §7| GuiHalo=%s §7| SlashInt=§b%d §7| Presence=§b%d§7(vis=%d) | Arcs=§b%d",
                StellarisPhaseState.bladePhase(),
                phaseLock != null ? "§e(LOCK)" : "§7(auto)",
                snap.firstPersonGuardRingMode().name(),
                HandPostPass.INSTANCE.statusTag(),
                snap.guiRelicHaloEnabled() ? "§aON" : "§7OFF",
                StellarisSlashTrailManager.INSTANCE.interceptedVanillaSlashes(),
                StellarisPresenceController.INSTANCE.trackedPlayerCount(),
                StellarisPresenceController.INSTANCE.visiblePlayerCount(),
                StellarisSlashTrailManager.INSTANCE.activeArcCount()
        ));
        sendMsg(String.format(
                Locale.ROOT,
                "§7StarSeaVeil 3.8: VeilCfg=%s §7| SwordRep=%s §7| Panels=§b%d§7/%d | Swords=§b%d §7(Int=%d) | Knots=§e%d §7| Rings=§b%d §7| Relight=§b%d",
                snap.starSeaVeilEnabled() ? "§aON" : "§7OFF",
                snap.replaceVanillaSummonedSword() ? "§aON" : "§7OFF",
                StarSeaVeilManager.INSTANCE.activePanelCount(),
                spec.effectiveVeilMaxPanels(snap.starSeaVeilMaxPanels()),
                StarSeaVeilManager.INSTANCE.activeSwordCount(),
                StarSeaVeilManager.INSTANCE.interceptedSwordRenders(),
                StarSeaVeilManager.INSTANCE.activeKnotCount(),
                StarSeaVeilManager.INSTANCE.activeImpactRingCount(),
                StarSeaVeilManager.INSTANCE.lastRelightCount()
        ));
        sendMsg("§7ShadowProxy: §b" + ShadowProxy.INSTANCE.activeShadowTriangles()
                + "§7tris | AT Probe: §f" + EngineManager.probeViewAreaAccess()
                + " §7| ShaderPack: §f" + (FxCompat.shaderPackActive() ? "ON" : "OFF")
                + " §7| IrisHandDefer: §f" + (snap.irisDeferHandWithShaderPack() ? "ON" : "OFF"));

        StringBuilder timing = new StringBuilder(String.format(
                Locale.ROOT,
                "§eTimings (%s) Total=%.2f ms: §7",
                timer.isGpuBacked() ? "GL33 TS" : "CPU",
                timer.smoothedTotalMs()
        ));
        for (Map.Entry<GpuTimer.Stage, Float> e : timer.snapshotSmoothed().entrySet()) {
            timing.append(String.format(Locale.ROOT, "%s=%.2f ", e.getKey().label, e.getValue()));
        }
        sendMsg(timing.toString());
    }

    private static int spawnTest(String modeArg, String subModeArg) {
        return StellarisDebugTestSpawner.spawnTest(modeArg, subModeArg);
    }

    private static int setPreset(String levelArg) {
        String lower = levelArg.toLowerCase(Locale.ROOT);
        if ("config".equals(lower)) {
            EnginePipeline.INSTANCE.quality().setDebugOverride(null);
            sendMsg("§b[Stellaris] §a已恢复使用配置文件预设：§f" + ModConfig.CLIENT.stellarisEngine.qualityPreset.getValue().name());
            return 1;
        }
        ModConfig.StellarisQualityPreset preset;
        try {
            preset = ModConfig.StellarisQualityPreset.valueOf(levelArg.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            sendMsg("§c未知画质档位: " + levelArg + "（可用: fallback, balanced, cinematic, ultimate, config）");
            return 0;
        }
        EnginePipeline.INSTANCE.quality().setDebugOverride(preset);
        sendMsg("§b[Stellaris] §a已临时切换星穹画质档位为：§f" + preset.name());
        return 1;
    }

    private static int setPhase(String valueArg) {
        String lower = valueArg.toLowerCase(Locale.ROOT);
        if ("auto".equals(lower)) {
            StellarisPhaseState.setDebugPhaseOverride(null);
            sendMsg("§b[Stellaris] §a已恢复动态相变自动联动（响应连段评价 / 蓄力 / SA 爆发）。");
            return 1;
        }
        try {
            float parsed = Float.parseFloat(valueArg);
            if (!Float.isFinite(parsed)) {
                throw new NumberFormatException();
            }
            float clamped = Math.max(0.0F, Math.min(1.0F, parsed));
            StellarisPhaseState.setDebugPhaseOverride(clamped);
            sendMsg(String.format(Locale.ROOT, "§b[Stellaris] §a已锁定动态相变 BladePhase = §d%.2f§7（0=极夜蓝紫×星金，1=超新星炽紫×绯红）。", clamped));
            return 1;
        } catch (NumberFormatException ex) {
            sendMsg("§c无效相位值: " + valueArg + "（请输入 0.0~1.0 或 auto）");
            return 0;
        }
    }

    private static int setGuardMode(String modeArg) {
        String lower = modeArg.toLowerCase(Locale.ROOT);
        if ("config".equals(lower)) {
            EngineConfigSnapshot.setDebugGuardModeOverride(null);
            sendMsg("§b[Stellaris] §a已恢复配置文件第一人称护手法阵环模式：§f" + EngineConfigSnapshot.current().firstPersonGuardRingMode().name());
            return 1;
        }
        if ("refined".equals(lower)) {
            EngineConfigSnapshot.setDebugGuardModeOverride(ModConfig.FirstPersonGuardRingMode.REFINED);
            sendMsg("§b[Stellaris] §a第一人称护手法阵环已切换为：§fREFINED（精细透化四分频星环）");
            return 1;
        }
        if ("hidden".equals(lower)) {
            EngineConfigSnapshot.setDebugGuardModeOverride(ModConfig.FirstPersonGuardRingMode.HIDDEN);
            sendMsg("§b[Stellaris] §a第一人称护手法阵环已切换为：§fHIDDEN（第一人称隐藏，第三人称完整保留）");
            return 1;
        }
        sendMsg("§c未知模式: " + modeArg + "（可用: refined, hidden, config）");
        return 0;
    }

    private static int setHandBloom(String stateArg) {
        String lower = stateArg.toLowerCase(Locale.ROOT);
        if ("config".equals(lower)) {
            EngineConfigSnapshot.setDebugHandBloomOverride(null);
            sendMsg("§b[Stellaris] §a已恢复配置文件第一人称独立真 HDR Bloom 开关（当前状态：" + HandPostPass.INSTANCE.statusTag() + "）。");
            return 1;
        }
        if ("on".equals(lower)) {
            EngineConfigSnapshot.setDebugHandBloomOverride(Boolean.TRUE);
            sendMsg("§b[Stellaris] §a已临时开启第一人称独立真 HDR 4 级 Bloom（当前状态：" + HandPostPass.INSTANCE.statusTag() + "）。");
            return 1;
        }
        if ("off".equals(lower)) {
            EngineConfigSnapshot.setDebugHandBloomOverride(Boolean.FALSE);
            sendMsg("§b[Stellaris] §7已临时关闭第一人称独立真 HDR Bloom（切回极克制锐边退让壳便于 A/B 对比）。");
            return 1;
        }
        sendMsg("§c未知参数: " + stateArg + "（可用: on, off, config）");
        return 0;
    }

    static void sendMsg(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.WHITE));
        }
    }
}
