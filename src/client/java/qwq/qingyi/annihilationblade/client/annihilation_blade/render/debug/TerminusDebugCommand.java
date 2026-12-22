package qwq.qingyi.annihilationblade.client.annihilation_blade.render.debug;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import qwq.qingyi.annihilationblade.client.annihilation_blade.TerminusTooltipEvents;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusRenderModule;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade.TerminusBladeRenderTypes;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade.TerminusPhaseState;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.causality.TerminusCausalityFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.dankong.TerminusDankongFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.echo.TerminusEchoV3Fx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.judgement.TerminusJudgementFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.phantom.TerminusSummonedSwordManager;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.presence.TerminusPresenceFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.slash.TerminusSlashTrailManager;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.spatial_fracture.TerminusCutsceneController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.spatial_fracture.TerminusSpatialAftermathFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.spatial_fracture.TerminusSpatialFractureFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.tesseract.TesseractDimensionController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusBlueprintInspector;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusCausalField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusCausalHistory;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusLiquidGlassPass;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusPoemDirector;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusResonanceVfxRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusShardField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusStickyTooltipController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion.TerminusVoidDominionFx;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion.TerminusVoidDominionNode;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.world_rift.TerminusWorldRiftFx;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.render_engine.EngineManager;
import qwq.qingyi.annihilationblade.render_engine.audio.AudioEngine;
import qwq.qingyi.annihilationblade.render_engine.audio.DimensionAcousticDirector;
import qwq.qingyi.annihilationblade.render_engine.audio.TerminusAudioBank;

/**
 * 湮灭之刃客户端调试与沙盒指令（{@code /terminus debug ...} 全套支持，MC 26.1.2 Fabric {@link ClientCommands} 版）。
 */
public final class TerminusDebugCommand {
    private static boolean registered;

    private static final SuggestionProvider<FabricClientCommandSource> TOOLTIP_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{
                    "default", "burst", "blueprint", "blueprint_scan", "blueprint_cut_rift", "blueprint_rift_cut",
                    "pinned", "orbit", "closeup", "classic", "poem", "dismiss",
                    "causal_cut_rift", "causal_rift_cut", "causal_echo",
                    "res_fracture", "res_time_phantom", "res_void_zone", "res_echo_chain", "res_harmonic",
                    "law_sa", "law_dankong", "law_rift", "law_causality", "law_echo", "law_phantom", "law_void", "off"
            },
            builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> PHASE_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"auto", "idle", "awakened", "blueprint", "0.0", "0.5", "1.0"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> STYLE_VARIANTS = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"idle", "awakened", "blueprint"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> GUARD_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"refined", "hidden", "config"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> BOOL_CONFIG_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"on", "off", "config"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> WORLD_RIFT_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"single", "chain", "linkage", "blueprint", "handoff"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> CAUSALITY_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"single", "multi", "devour", "scar", "blueprint", "oblique"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> ECHO_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"deflect", "counter", "projectile", "linkage", "blueprint"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> JUDGEMENT_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"single", "multi", "shatter", "linkage", "blueprint"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> DANKONG_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"multi", "single", "worldslice", "blueprint", "linkage"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> VOID_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"full", "catalog", "sweep", "collapse", "crt", "restore", "outside", "crowd", "linkage"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> CUTSCENE_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"full", "space", "prologue", "act1", "act2", "act3", "act4", "act5", "alert", "stop"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> SPATIAL_FRACTURE_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"full", "off", "aftermath", "cave", "nether", "end", "blueprint", "cancel"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> TESSERACT_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
            new String[]{"on", "blueprint", "off"}, builder
    );
    private static final SuggestionProvider<FabricClientCommandSource> AUDIO_CUES = (ctx, builder) -> {
        List<String> items = new ArrayList<>(TerminusAudioBank.totalCueCount() + 2);
        items.add("status");
        items.add("stop");
        items.addAll(TerminusAudioBank.allCueNames());
        return SharedSuggestionProvider.suggest(items, builder);
    };
    private static AudioEngine.Handle debugAudioHandle;

    private TerminusDebugCommand() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommands.literal("terminus")
                        .then(
                                ClientCommands.literal("debug")
                                        .then(
                                                ClientCommands.literal("status")
                                                        .executes(ctx -> {
                                                            ctx.getSource().sendFeedback(
                                                                    Component.literal(
                                                                            "[Terminus] " + TerminusRenderModule.INSTANCE.statusSummary()
                                                                                    + " | " + TerminusLiquidGlassPass.INSTANCE.statusSummary()
                                                                    )
                                                            );
                                                            return 1;
                                                        })
                                        )
                                        .then(
                                                ClientCommands.literal("phase")
                                                        .then(
                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                        .suggests(PHASE_MODES)
                                                                        .executes(ctx -> setPhase(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                        )
                                        )
                                        .then(
                                                ClientCommands.literal("guard")
                                                        .then(
                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                        .suggests(GUARD_MODES)
                                                                        .executes(ctx -> setGuard(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                        )
                                        )
                                        .then(
                                                ClientCommands.literal("handbloom")
                                                        .then(
                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                        .suggests(BOOL_CONFIG_MODES)
                                                                        .executes(ctx -> setHandBloom(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                        )
                                        )
                                        .then(
                                                ClientCommands.literal("unsheathe")
                                                        .executes(ctx -> {
                                                            LocalPlayer player = Minecraft.getInstance().player;
                                                            TerminusPhaseState.triggerUnsheathe(player);
                                                            ctx.getSource().sendFeedback(Component.literal("[Terminus] Unsheathe spatial burst triggered."));
                                                            return 1;
                                                        })
                                        )
                                        .then(
                                                ClientCommands.literal("sheathe")
                                                        .executes(ctx -> {
                                                            LocalPlayer player = Minecraft.getInstance().player;
                                                            TerminusPhaseState.triggerSheathe(player);
                                                            ctx.getSource().sendFeedback(Component.literal("[Terminus] Sheathe seal flash triggered."));
                                                            return 1;
                                                        })
                                        )
                                        .then(
                                                ClientCommands.literal("test")
                                                        .then(
                                                                ClientCommands.literal("tooltip")
                                                                        .executes(ctx -> setTooltipMode(ctx.getSource(), "pinned"))
                                                                        .then(
                                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                                        .suggests(TOOLTIP_MODES)
                                                                                        .executes(ctx -> setTooltipMode(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("presence")
                                                                        .executes(ctx -> spawnPresenceShowcase(ctx.getSource(), "idle"))
                                                                        .then(
                                                                                ClientCommands.argument("variant", StringArgumentType.word())
                                                                                        .suggests(STYLE_VARIANTS)
                                                                                        .executes(ctx -> spawnPresenceShowcase(ctx.getSource(), StringArgumentType.getString(ctx, "variant")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("slash")
                                                                        .executes(ctx -> spawnSlashShowcase(ctx.getSource(), "idle"))
                                                                        .then(
                                                                                ClientCommands.argument("variant", StringArgumentType.word())
                                                                                        .suggests(STYLE_VARIANTS)
                                                                                        .executes(ctx -> spawnSlashShowcase(ctx.getSource(), StringArgumentType.getString(ctx, "variant")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("phantom")
                                                                        .executes(ctx -> spawnPhantomShowcase(ctx.getSource(), "idle"))
                                                                        .then(
                                                                                ClientCommands.argument("variant", StringArgumentType.word())
                                                                                        .suggests(STYLE_VARIANTS)
                                                                                        .executes(ctx -> spawnPhantomShowcase(ctx.getSource(), StringArgumentType.getString(ctx, "variant")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("dankong")
                                                                        .executes(ctx -> spawnDankongShowcase(ctx.getSource(), "multi"))
                                                                        .then(
                                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                                        .suggests(DANKONG_MODES)
                                                                                        .executes(ctx -> spawnDankongShowcase(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("world_rift")
                                                                        .executes(ctx -> spawnWorldRiftShowcase(ctx.getSource(), "single"))
                                                                        .then(
                                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                                        .suggests(WORLD_RIFT_MODES)
                                                                                        .executes(ctx -> spawnWorldRiftShowcase(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("causality")
                                                                        .executes(ctx -> spawnCausalityShowcase(ctx.getSource(), "single"))
                                                                        .then(
                                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                                        .suggests(CAUSALITY_MODES)
                                                                                        .executes(ctx -> spawnCausalityShowcase(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("echo")
                                                                        .executes(ctx -> spawnEchoShowcase(ctx.getSource(), "counter"))
                                                                        .then(
                                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                                        .suggests(ECHO_MODES)
                                                                                        .executes(ctx -> spawnEchoShowcase(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("judgement")
                                                                        .executes(ctx -> spawnJudgementShowcase(ctx.getSource(), "single"))
                                                                        .then(
                                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                                        .suggests(JUDGEMENT_MODES)
                                                                                        .executes(ctx -> spawnJudgementShowcase(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("void_dominion")
                                                                        .executes(ctx -> spawnVoidDominionShowcase(ctx.getSource(), "full"))
                                                                        .then(
                                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                                        .suggests(VOID_MODES)
                                                                                        .executes(ctx -> spawnVoidDominionShowcase(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("cutscene")
                                                                        .executes(ctx -> triggerCutsceneShowcase(ctx.getSource(), "full"))
                                                                        .then(
                                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                                        .suggests(CUTSCENE_MODES)
                                                                                        .executes(ctx -> triggerCutsceneShowcase(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("spatial_fracture")
                                                                        .executes(ctx -> spawnSpatialFractureShowcase(ctx.getSource(), "full"))
                                                                        .then(
                                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                                        .suggests(SPATIAL_FRACTURE_MODES)
                                                                                        .executes(ctx -> spawnSpatialFractureShowcase(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("tesseract")
                                                                        .executes(ctx -> toggleTesseractPreview(ctx.getSource(), "on"))
                                                                        .then(
                                                                                ClientCommands.argument("mode", StringArgumentType.word())
                                                                                        .suggests(TESSERACT_MODES)
                                                                                        .executes(ctx -> toggleTesseractPreview(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                                                                        )
                                                        )
                                                        .then(
                                                                ClientCommands.literal("audio")
                                                                        .executes(ctx -> testAudioCue(ctx.getSource(), "status"))
                                                                        .then(
                                                                                ClientCommands.argument("cue", StringArgumentType.word())
                                                                                        .suggests(AUDIO_CUES)
                                                                                        .executes(ctx -> testAudioCue(ctx.getSource(), StringArgumentType.getString(ctx, "cue")))
                                                                        )
                                                        )
                                        )
                                        .then(
                                                ClientCommands.literal("clear")
                                                        .executes(ctx -> {
                                                            TerminusSlashTrailManager.INSTANCE.clear();
                                                            TerminusSummonedSwordManager.INSTANCE.clear();
                                                            TerminusCutsceneController.INSTANCE.clear();
                                                            TerminusSpatialFractureFx.clearLiveRegistry();
                                                            TerminusSpatialAftermathFx.clearActiveList();
                                                            if (debugAudioHandle != null) {
                                                                debugAudioHandle.fadeOutAndStop(0.08F);
                                                                debugAudioHandle = null;
                                                            }
                                                            EngineManager.clear();
                                                            ctx.getSource().sendFeedback(Component.literal("[Terminus] Cleared active showcase instances & cutscenes."));
                                                            return 1;
                                                        })
                                        )
                                        .then(
                                                ClientCommands.literal("reset")
                                                        .executes(ctx -> {
                                                            TerminusPhaseState.setDebugPhaseMode(TerminusPhaseState.DebugPhaseMode.AUTO);
                                                            TerminusBladeRenderTypes.setDebugGuardModeOverride(null);
                                                            TerminusBladeRenderTypes.setDebugHandBloomOverride(null);
                                                            TerminusLiquidGlassPass.INSTANCE.clearDegraded();
                                                            TerminusLiquidGlassPass.INSTANCE.setDebugPreviewMode(TerminusLiquidGlassPass.DebugPreviewMode.OFF);
                                                            TerminusShardField.INSTANCE.setDebugPoemLineOverride(-1);
                                                            TerminusPoemDirector.INSTANCE.setDebugOverride(-1.0F, false);
                                                            TerminusPoemDirector.INSTANCE.resetSession();
                                                            TerminusCausalField.INSTANCE.resetSessionImmediate();
                                                            TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
                                                            TerminusCausalHistory.INSTANCE.clear();
                                                            TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
                                                            TerminusBlueprintInspector.INSTANCE.reset();
                                                            TerminusTooltipEvents.clearDebugPreviewState();
                                                            TerminusStickyTooltipController.INSTANCE.setTemporarilyDisabled(false);
                                                            TerminusRenderModule.INSTANCE.onResetDiagnostics();
                                                            ctx.getSource().sendFeedback(Component.literal("[Terminus] Debug state & GPU caches reset (" + TerminusShaders.statusSummary() + ")."));
                                                            return 1;
                                                        })
                                        )
                        )
        ));
    }

    private static int setPhase(FabricClientCommandSource source, String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        switch (lower) {
            case "auto" -> TerminusPhaseState.setDebugPhaseMode(TerminusPhaseState.DebugPhaseMode.AUTO);
            case "idle" -> TerminusPhaseState.setDebugPhaseMode(TerminusPhaseState.DebugPhaseMode.IDLE);
            case "awakened", "liberation" -> TerminusPhaseState.setDebugPhaseMode(TerminusPhaseState.DebugPhaseMode.AWAKENED);
            case "blueprint", "bp" -> TerminusPhaseState.setDebugPhaseMode(TerminusPhaseState.DebugPhaseMode.BLUEPRINT);
            default -> {
                try {
                    float val = Float.parseFloat(lower);
                    TerminusPhaseState.setDebugLiberationNumeric(val);
                } catch (NumberFormatException ex) {
                    source.sendError(Component.literal("[Terminus] Invalid phase: " + raw + " (use auto|idle|awakened|blueprint|0..1)"));
                    return 0;
                }
            }
        }
        source.sendFeedback(Component.literal("[Terminus] Phase override -> " + lower));
        return 1;
    }

    private static int setGuard(FabricClientCommandSource source, String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        switch (lower) {
            case "refined" -> TerminusBladeRenderTypes.setDebugGuardModeOverride(ModConfig.FirstPersonGuardRingMode.REFINED);
            case "hidden" -> TerminusBladeRenderTypes.setDebugGuardModeOverride(ModConfig.FirstPersonGuardRingMode.HIDDEN);
            default -> TerminusBladeRenderTypes.setDebugGuardModeOverride(null);
        }
        source.sendFeedback(Component.literal("[Terminus] First-person guard mode -> " + TerminusBladeRenderTypes.effectiveGuardMode().name()));
        return 1;
    }

    private static int setHandBloom(FabricClientCommandSource source, String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        switch (lower) {
            case "on", "true" -> TerminusBladeRenderTypes.setDebugHandBloomOverride(Boolean.TRUE);
            case "off", "false" -> TerminusBladeRenderTypes.setDebugHandBloomOverride(Boolean.FALSE);
            default -> TerminusBladeRenderTypes.setDebugHandBloomOverride(null);
        }
        source.sendFeedback(Component.literal("[Terminus] First-person Hand HDR Bloom -> " + TerminusBladeRenderTypes.effectiveHandBloomEnabled()));
        return 1;
    }

    private static int spawnPresenceShowcase(FabricClientCommandSource source, String rawVariant) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return 0;
        }
        float[] lp = parseVariantPhase(rawVariant);
        Vec3 look = player.getLookAngle();
        Vec3 flatFwd = new Vec3(look.x, 0.0, look.z);
        if (flatFwd.lengthSqr() < 1.0E-4) {
            flatFwd = new Vec3(0.0, 0.0, 1.0);
        } else {
            flatFwd = flatFwd.normalize();
        }
        Vec3 feet = player.position().add(flatFwd.scale(3.1));
        float yawFacingPlayer = player.getYRot();
        EngineManager.add(TerminusPresenceFx.createShowcase(feet, yawFacingPlayer, 220, lp[0], lp[1]));
        source.sendFeedback(Component.literal("[Terminus] Spawned Fractured Mirror Halo showcase (" + rawVariant + ", 11s)."));
        return 1;
    }

    private static int spawnSlashShowcase(FabricClientCommandSource source, String rawVariant) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return 0;
        }
        float[] lp = parseVariantPhase(rawVariant);
        TerminusSlashTrailManager.INSTANCE.spawnDebugShowcaseArc(player, lp[0], lp[1]);
        source.sendFeedback(Component.literal("[Terminus] Spawned Spatial Shear Slash showcase (" + rawVariant + ")."));
        return 1;
    }

    private static int spawnPhantomShowcase(FabricClientCommandSource source, String rawVariant) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return 0;
        }
        float[] lp = parseVariantPhase(rawVariant);
        TerminusSummonedSwordManager.INSTANCE.spawnDebugShowcaseFormation(player, lp[0], lp[1]);
        source.sendFeedback(Component.literal("[Terminus] Spawned 6x 3D Obsidian-Amethyst Phantom Blades showcase (" + rawVariant + ", 7s)."));
        return 1;
    }

    private static int spawnDankongShowcase(FabricClientCommandSource source, String rawMode) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return 0;
        }
        TerminusDankongFx.DebugMode mode = switch (rawMode == null ? "multi" : rawMode.toLowerCase(Locale.ROOT)) {
            case "single" -> TerminusDankongFx.DebugMode.SINGLE;
            case "worldslice", "slice" -> TerminusDankongFx.DebugMode.WORLD_SLICE;
            case "blueprint", "bp" -> TerminusDankongFx.DebugMode.BLUEPRINT;
            case "linkage", "rift" -> TerminusDankongFx.DebugMode.LINKAGE;
            default -> TerminusDankongFx.DebugMode.MULTI;
        };
        EngineManager.add(TerminusDankongFx.createDebugShowcase(mc.level, player, mode));
        source.sendFeedback(Component.literal("[Terminus] Spawned SE 1 Dankong showcase (" + mode.name() + ", Portal + WorldSlice + PoseGhost + EFX active)."));
        return 1;
    }

    private static int spawnWorldRiftShowcase(FabricClientCommandSource source, String rawMode) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return 0;
        }
        TerminusWorldRiftFx.DebugMode mode = switch (rawMode == null ? "single" : rawMode.toLowerCase(Locale.ROOT)) {
            case "chain" -> TerminusWorldRiftFx.DebugMode.CHAIN;
            case "linkage", "dankong" -> TerminusWorldRiftFx.DebugMode.LINKAGE;
            case "blueprint", "bp" -> TerminusWorldRiftFx.DebugMode.BLUEPRINT;
            case "handoff", "causality" -> TerminusWorldRiftFx.DebugMode.HANDOFF;
            default -> TerminusWorldRiftFx.DebugMode.SINGLE;
        };
        EngineManager.add(TerminusWorldRiftFx.createDebugShowcase(mc.level, player, mode));
        source.sendFeedback(Component.literal("[Terminus] Spawned SE 2 World Rift showcase (" + mode.name() + ", 3D Vortex + Voronoi Entity + EFX)."));
        return 1;
    }

    private static int spawnCausalityShowcase(FabricClientCommandSource source, String rawMode) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return 0;
        }
        TerminusCausalityFx.DebugMode mode = switch (rawMode == null ? "single" : rawMode.toLowerCase(Locale.ROOT)) {
            case "multi", "swarm", "group" -> TerminusCausalityFx.DebugMode.MULTI;
            case "devour", "crush" -> TerminusCausalityFx.DebugMode.DEVOUR;
            case "scar", "heal", "residual" -> TerminusCausalityFx.DebugMode.SCAR;
            case "blueprint", "bp" -> TerminusCausalityFx.DebugMode.BLUEPRINT;
            case "oblique", "side" -> TerminusCausalityFx.DebugMode.OBLIQUE;
            default -> TerminusCausalityFx.DebugMode.SINGLE;
        };
        EngineManager.add(TerminusCausalityFx.createDebugShowcase(mc.level, player, mode));
        source.sendFeedback(Component.literal("[Terminus] Spawned SE 3 Causality Collapse showcase (" + mode.name() + ", 3D Mirror Gallery + Cold Slit Eye + Warp + Devour)."));
        return 1;
    }

    private static int spawnEchoShowcase(FabricClientCommandSource source, String rawMode) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return 0;
        }
        TerminusEchoV3Fx.DebugMode mode = switch (rawMode == null ? "counter" : rawMode.toLowerCase(Locale.ROOT)) {
            case "deflect" -> TerminusEchoV3Fx.DebugMode.DEFLECT;
            case "projectile", "proj" -> TerminusEchoV3Fx.DebugMode.PROJECTILE;
            case "linkage", "link" -> TerminusEchoV3Fx.DebugMode.LINKAGE;
            case "blueprint", "bp" -> TerminusEchoV3Fx.DebugMode.BLUEPRINT;
            default -> TerminusEchoV3Fx.DebugMode.COUNTER;
        };
        EngineManager.add(TerminusEchoV3Fx.createDebugShowcase(mc.level, player, mode));
        source.sendFeedback(Component.literal("[Terminus] Spawned SE 4 Echo showcase (" + mode.name() + ", Thin-Film Mirror + Past Ghost + Causal Web + 12fps Impact)."));
        return 1;
    }

    private static int spawnJudgementShowcase(FabricClientCommandSource source, String rawMode) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return 0;
        }
        TerminusJudgementFx.DebugMode mode = switch (rawMode == null ? "single" : rawMode.toLowerCase(Locale.ROOT)) {
            case "multi", "group" -> TerminusJudgementFx.DebugMode.MULTI;
            case "shatter", "snap" -> TerminusJudgementFx.DebugMode.SHATTER;
            case "linkage", "link" -> TerminusJudgementFx.DebugMode.LINKAGE;
            case "blueprint", "bp" -> TerminusJudgementFx.DebugMode.BLUEPRINT;
            default -> TerminusJudgementFx.DebugMode.SINGLE;
        };
        EngineManager.add(TerminusJudgementFx.createDebugShowcase(mc.level, player, mode));
        source.sendFeedback(Component.literal("[Terminus] Spawned SE 5 Phantom Judgement showcase (" + mode.name() + ", 3-Tier Blades + Catmull-Rom + 3D Glass Shatter + 6-Slice)."));
        return 1;
    }

    private static int spawnVoidDominionShowcase(FabricClientCommandSource source, String rawMode) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return 0;
        }
        TerminusVoidDominionNode.DebugMode mode = switch (rawMode == null ? "full" : rawMode.toLowerCase(Locale.ROOT)) {
            case "catalog" -> TerminusVoidDominionNode.DebugMode.CATALOG;
            case "sweep" -> TerminusVoidDominionNode.DebugMode.SWEEP;
            case "collapse" -> TerminusVoidDominionNode.DebugMode.COLLAPSE;
            case "crt" -> TerminusVoidDominionNode.DebugMode.CRT;
            case "restore" -> TerminusVoidDominionNode.DebugMode.RESTORE;
            case "outside" -> TerminusVoidDominionNode.DebugMode.OUTSIDE;
            case "crowd" -> TerminusVoidDominionNode.DebugMode.CROWD;
            case "linkage", "link" -> TerminusVoidDominionNode.DebugMode.LINKAGE;
            default -> TerminusVoidDominionNode.DebugMode.FULL;
        };
        EngineManager.add(TerminusVoidDominionFx.createDebug(mc.level, player, mode));
        if (mode == TerminusVoidDominionNode.DebugMode.LINKAGE) {
            EngineManager.add(TerminusJudgementFx.createDebugShowcase(mc.level, player, TerminusJudgementFx.DebugMode.SINGLE));
        }
        source.sendFeedback(Component.literal("[Terminus] Spawned SE 6 Void Dominion showcase (" + mode.name() + ", Dual-Track CAD + 3D ∅ Monolith + 14-Layer Slice + [REDACTED] + True CRT)."));
        return 1;
    }

    private static int triggerCutsceneShowcase(FabricClientCommandSource source, String rawMode) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return 0;
        }
        String key = rawMode == null ? "full" : rawMode.toLowerCase(Locale.ROOT);
        if ("stop".equals(key) || "off".equals(key)) {
            TerminusCutsceneController.INSTANCE.tryConsumeEscSkip();
            source.sendFeedback(Component.literal("[Terminus] Cutscene skip/stop requested."));
            return 1;
        }
        TerminusCutsceneController.PlayMode mode = switch (key) {
            case "space", "space_only" -> TerminusCutsceneController.PlayMode.DEBUG_SPACE_ONLY;
            case "prologue" -> TerminusCutsceneController.PlayMode.DEBUG_PROLOGUE;
            case "act1" -> TerminusCutsceneController.PlayMode.DEBUG_ACT1;
            case "act2" -> TerminusCutsceneController.PlayMode.DEBUG_ACT2;
            case "act3" -> TerminusCutsceneController.PlayMode.DEBUG_ACT3;
            case "act4" -> TerminusCutsceneController.PlayMode.DEBUG_ACT4;
            case "act5" -> TerminusCutsceneController.PlayMode.DEBUG_ACT5;
            case "alert" -> TerminusCutsceneController.PlayMode.DEBUG_ALERT;
            default -> TerminusCutsceneController.PlayMode.DEBUG_FULL;
        };
        if (mode == TerminusCutsceneController.PlayMode.DEBUG_PROLOGUE || mode == TerminusCutsceneController.PlayMode.DEBUG_FULL) {
            EngineManager.add(TerminusSpatialFractureFx.createDebugShowcase(mc.level, player, TerminusSpatialFractureFx.DebugMode.OFF));
        }
        boolean ok = TerminusCutsceneController.INSTANCE.startDebug(mode, mc.level.getGameTime() ^ 0xAB30C1EL);
        source.sendFeedback(Component.literal(ok
                ? "[Terminus] Started SA Cutscene preview (" + mode.tag + ", ESC to skip)."
                : "[Terminus] Cutscene preview failed: Stellaris Engine or SA shaders not ready."));
        return ok ? 1 : 0;
    }

    private static int spawnSpatialFractureShowcase(FabricClientCommandSource source, String rawMode) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return 0;
        }
        String key = rawMode == null ? "full" : rawMode.toLowerCase(Locale.ROOT);
        if ("cancel".equals(key) || "stop".equals(key)) {
            TerminusCutsceneController.INSTANCE.tryConsumeEscSkip();
            EngineManager.clear();
            source.sendFeedback(Component.literal("[Terminus] Cancelled active SA Spatial Fracture showcases."));
            return 1;
        }
        TerminusSpatialFractureFx.DebugMode mode = switch (key) {
            case "off" -> TerminusSpatialFractureFx.DebugMode.OFF;
            case "aftermath" -> TerminusSpatialFractureFx.DebugMode.AFTERMATH;
            case "cave" -> TerminusSpatialFractureFx.DebugMode.CAVE;
            case "nether" -> TerminusSpatialFractureFx.DebugMode.NETHER;
            case "end" -> TerminusSpatialFractureFx.DebugMode.END;
            case "blueprint", "bp" -> TerminusSpatialFractureFx.DebugMode.BLUEPRINT;
            default -> TerminusSpatialFractureFx.DebugMode.FULL;
        };
        EngineManager.add(TerminusSpatialFractureFx.createDebugShowcase(mc.level, player, mode));
        source.sendFeedback(Component.literal("[Terminus] Spawned SA Spatial Fracture showcase (" + mode.name() + ", 600t Hybrid + Sky Mirror Dome + WorldSlice Shatter + Aftermath)."));
        return 1;
    }

    private static int toggleTesseractPreview(FabricClientCommandSource source, String rawMode) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return 0;
        }
        String key = rawMode == null ? "on" : rawMode.toLowerCase(Locale.ROOT);
        if ("off".equals(key) || "stop".equals(key)) {
            TesseractDimensionController.INSTANCE.stopDebugPreview();
            source.sendFeedback(Component.literal("[Terminus] Stopped 4D Tesseract client preview."));
            return 1;
        }
        boolean bp = "blueprint".equals(key) || "bp".equals(key);
        TesseractDimensionController.INSTANCE.startDebugPreview(player.getEyePosition(), player.getLookAngle(), bp);
        source.sendFeedback(Component.literal("[Terminus] Started 4D Tesseract preview (" + (bp ? "BLUEPRINT" : "COLD_INDIGO") + "). Tip: use /tesseract enter for the real dimension!"));
        return 1;
    }

    private static int testAudioCue(FabricClientCommandSource source, String rawCue) {
        String key = rawCue == null ? "status" : rawCue.toLowerCase(Locale.ROOT);
        if ("status".equals(key)) {
            source.sendFeedback(Component.literal("[Terminus Audio] " + DimensionAcousticDirector.statusTag() + " | activeStreams=" + AudioEngine.activeStreamCount()));
            return 1;
        }
        if ("stop".equals(key)) {
            if (debugAudioHandle != null) {
                debugAudioHandle.fadeOutAndStop(0.06F);
                debugAudioHandle = null;
            }
            AudioEngine.stopAllLoops();
            source.sendFeedback(Component.literal("[Terminus Audio] Stopped all active Terminus/Engine audio streams."));
            return 1;
        }
        if (!TerminusAudioBank.allCueNames().contains(key)) {
            source.sendError(Component.literal("[Terminus Audio] Unknown cue: " + key + " (use Tab completion or 'status'/'stop')"));
            return 0;
        }
        if (debugAudioHandle != null) {
            debugAudioHandle.fadeOutAndStop(0.05F);
            debugAudioHandle = null;
        }
        boolean isLoop = key.endsWith("_drone");
        debugAudioHandle = TerminusAudioBank.playHeadless(key, 0.92F, 1.0F, isLoop, 0L);
        if (debugAudioHandle == null) {
            source.sendError(Component.literal("[Terminus Audio] Failed to decode/play assets/annihilationbladeex/sounds/terminus/" + key + ".ogg"));
            return 0;
        }
        source.sendFeedback(Component.literal("[Terminus Audio] Playing " + key + ".ogg" + (isLoop ? " (looping — run '/terminus debug test audio stop' to stop)" : "")));
        return 1;
    }

    private static float[] parseVariantPhase(String rawVariant) {
        String lower = rawVariant == null ? "idle" : rawVariant.toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "awakened", "liberation" -> new float[]{1.0F, 0.0F};
            case "blueprint", "bp" -> new float[]{0.0F, 1.0F};
            default -> new float[]{0.0F, 0.0F};
        };
    }

    private static int setTooltipMode(FabricClientCommandSource source, String rawMode) {
        TerminusLiquidGlassPass.DebugPreviewMode mode = switch (rawMode.toLowerCase(Locale.ROOT)) {
            case "default" -> TerminusLiquidGlassPass.DebugPreviewMode.DEFAULT;
            case "burst" -> TerminusLiquidGlassPass.DebugPreviewMode.BURST;
            case "blueprint", "bp" -> TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT;
            case "blueprint_scan", "bp_scan" -> TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_SCAN;
            case "blueprint_cut_rift", "bp_cut_rift" -> TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_CUT_RIFT;
            case "blueprint_rift_cut", "bp_rift_cut" -> TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_RIFT_CUT;
            case "pinned", "on" -> TerminusLiquidGlassPass.DebugPreviewMode.PINNED;
            case "orbit", "gaze" -> TerminusLiquidGlassPass.DebugPreviewMode.ORBIT;
            case "closeup", "zoom" -> TerminusLiquidGlassPass.DebugPreviewMode.CLOSEUP;
            case "classic" -> TerminusLiquidGlassPass.DebugPreviewMode.CLASSIC;
            case "poem" -> TerminusLiquidGlassPass.DebugPreviewMode.POEM;
            case "dismiss" -> TerminusLiquidGlassPass.DebugPreviewMode.DISMISS;
            case "causal_cut_rift" -> TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_CUT_RIFT;
            case "causal_rift_cut" -> TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_RIFT_CUT;
            case "causal_echo" -> TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_ECHO;
            case "res_fracture" -> TerminusLiquidGlassPass.DebugPreviewMode.RES_FRACTURE;
            case "res_time_phantom" -> TerminusLiquidGlassPass.DebugPreviewMode.RES_TIME_PHANTOM;
            case "res_void_zone" -> TerminusLiquidGlassPass.DebugPreviewMode.RES_VOID_ZONE;
            case "res_echo_chain" -> TerminusLiquidGlassPass.DebugPreviewMode.RES_ECHO_CHAIN;
            case "res_harmonic" -> TerminusLiquidGlassPass.DebugPreviewMode.RES_HARMONIC;
            case "law_sa", "sa" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_SA;
            case "law_dankong", "dankong" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_DANKONG;
            case "law_rift", "rift" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_RIFT;
            case "law_causality", "causality" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_CAUSALITY;
            case "law_echo", "echo" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_ECHO;
            case "law_phantom", "phantom" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_PHANTOM;
            case "law_void", "void" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_VOID;
            default -> TerminusLiquidGlassPass.DebugPreviewMode.OFF;
        };
        TerminusLiquidGlassPass.INSTANCE.setDebugPreviewMode(mode);
        if (mode == TerminusLiquidGlassPass.DebugPreviewMode.OFF) {
            TerminusTooltipEvents.clearDebugPreviewState();
        }
        if (mode != TerminusLiquidGlassPass.DebugPreviewMode.POEM) {
            TerminusShardField.INSTANCE.setDebugPoemLineOverride(-1);
            TerminusPoemDirector.INSTANCE.setDebugOverride(-1.0F, false);
        }
        if (mode != TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_CUT_RIFT
                && mode != TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_RIFT_CUT
                && mode != TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_ECHO
                && mode != TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_SCAN
                && mode != TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_CUT_RIFT
                && mode != TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_RIFT_CUT
                && mode != TerminusLiquidGlassPass.DebugPreviewMode.RES_FRACTURE
                && mode != TerminusLiquidGlassPass.DebugPreviewMode.RES_TIME_PHANTOM
                && mode != TerminusLiquidGlassPass.DebugPreviewMode.RES_VOID_ZONE
                && mode != TerminusLiquidGlassPass.DebugPreviewMode.RES_ECHO_CHAIN
                && mode != TerminusLiquidGlassPass.DebugPreviewMode.RES_HARMONIC) {
            TerminusCausalField.INSTANCE.resetSessionImmediate();
            TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
            TerminusCausalHistory.INSTANCE.clearDebugEchoPreview();
            TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
        }
        source.sendFeedback(Component.literal("[Terminus] Tooltip preview -> " + mode.name()));
        return 1;
    }
}
