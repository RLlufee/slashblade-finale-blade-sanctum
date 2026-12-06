package QWQ.QingYi.annihilationblade.stellaris.debug;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render.client.core.FxCompat;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.SkyRenderBudget;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisGpuTimer;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisHandPostPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisProceduralAssets;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisRuneCache;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShadowProxy;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisWorldCapture;
import QWQ.QingYi.annihilationblade.stellaris.fx.BlackHoleFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.CelestialNebulaDomePass;
import QWQ.QingYi.annihilationblade.stellaris.fx.CinematicSkyPass;
import QWQ.QingYi.annihilationblade.stellaris.fx.CurvatureCollapseFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.CurvatureDomainFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.EntropyHeatDeathFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.EntropyStackFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.GammaBurstFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.PresenceFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.StarSeaVeilManager;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCloudHolePass;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCutsceneController;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisEntityMeshCapture;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisPresenceController;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisSlashTrailManager;
import QWQ.QingYi.annihilationblade.stellaris.fx.StringCutFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.VacuumAftermathFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.VacuumCollapseFx;
import QWQ.QingYi.annihilationblade.stellaris.optics.AudioSilencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisProceduralAudio;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisTboShaders;
import QWQ.QingYi.annihilationblade.stellaris.ui.LiquidGlassTooltipPass;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * 星穹引擎纯客户端调试与实机验收指令（Step 1.6）：{@code /stellaris debug ...}
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class StellarisDebugCommand {
   private static final SuggestionProvider<CommandSourceStack> TEST_SUGGESTIONS = (ctx, builder) ->
      SharedSuggestionProvider.suggest(
         new String[]{"tooltip", "cutscene", "vacuum_collapse", "vacuum_collapse_a1a2", "vacuum_collapse_a3a4", "vacuum_collapse_a5a7", "vacuum_collapse_live", "vacuum_collapse_aftermath", "vacuum_collapse_distant", "vacuum_collapse_stress", "curvature_collapse", "curvature", "gamma_burst", "string_cut", "heat_death", "entropy_stack", "shatter", "blackhole", "presence", "slash", "veil", "optics", "relief", "scene", "bloom", "streak", "godrays", "holdframe", "impact_safe", "impact_full", "particles", "silence", "clouds"},
         builder
      );

   private static final SuggestionProvider<CommandSourceStack> TEST_SUBMODE_SUGGESTIONS = (ctx, builder) -> {
      String mode = "";
      try {
         mode = StringArgumentType.getString(ctx, "mode");
      } catch (IllegalArgumentException ignored) {
      }
      if ("tooltip".equalsIgnoreCase(mode)) {
         return SharedSuggestionProvider.suggest(
            new String[]{"dual", "compact", "pinned", "pure", "art", "classic", "legacy", "law_curvature", "law_string", "law_entropy", "law_gamma", "law_vacuum", "off"},
            builder
         );
      }
      if ("cutscene".equalsIgnoreCase(mode)) {
         return SharedSuggestionProvider.suggest(
            new String[]{"full", "slow", "fast", "s1", "s2", "s3", "live", "overworld", "cave", "nether", "end", "stop"},
            builder
         );
      }
      return SharedSuggestionProvider.suggest(
         new String[]{"full", "slow", "a1a2", "a3a4", "a5a7", "live", "aftermath", "distant", "stress", "cancel"},
         builder
      );
   };

   private static final SuggestionProvider<CommandSourceStack> PRESET_SUGGESTIONS = (ctx, builder) ->
      SharedSuggestionProvider.suggest(
         new String[]{"fallback", "balanced", "cinematic", "ultimate", "config"},
         builder
      );

   private static final SuggestionProvider<CommandSourceStack> PHASE_SUGGESTIONS = (ctx, builder) ->
      SharedSuggestionProvider.suggest(
         new String[]{"0.0", "0.35", "0.65", "1.0", "auto"},
         builder
      );

   private static final SuggestionProvider<CommandSourceStack> GUARD_SUGGESTIONS = (ctx, builder) ->
      SharedSuggestionProvider.suggest(
         new String[]{"refined", "hidden", "config"},
         builder
      );

   private static final SuggestionProvider<CommandSourceStack> HANDBLOOM_SUGGESTIONS = (ctx, builder) ->
      SharedSuggestionProvider.suggest(
         new String[]{"on", "off", "config"},
         builder
      );

   private StellarisDebugCommand() {
   }

   @SubscribeEvent
   public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
      CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
      dispatcher.register(
         Commands.literal("stellaris")
            .then(Commands.literal("debug")
               .then(Commands.literal("status").executes(ctx -> {
                  printStatus();
                  return 1;
               }))
               .then(Commands.literal("overlay")
                  .then(Commands.literal("on").executes(ctx -> {
                     StellarisDebugOverlay.setEnabled(true);
                     sendMsg("§b[Stellaris] §a已开启实时 GPU 耗时悬浮面板。");
                     return 1;
                  }))
                  .then(Commands.literal("off").executes(ctx -> {
                     StellarisDebugOverlay.setEnabled(false);
                     sendMsg("§b[Stellaris] §7已关闭实时 GPU 耗时悬浮面板。");
                     return 1;
                  }))
               )
               .then(Commands.literal("test")
                  .then(Commands.argument("mode", StringArgumentType.word())
                     .suggests(TEST_SUGGESTIONS)
                     .executes(ctx -> spawnTest(StringArgumentType.getString(ctx, "mode"), ""))
                     .then(Commands.argument("submode", StringArgumentType.word())
                        .suggests(TEST_SUBMODE_SUGGESTIONS)
                        .executes(ctx -> spawnTest(
                           StringArgumentType.getString(ctx, "mode"),
                           StringArgumentType.getString(ctx, "submode")
                        ))
                     )
                  )
               )
               .then(Commands.literal("preset")
                  .then(Commands.argument("level", StringArgumentType.word())
                     .suggests(PRESET_SUGGESTIONS)
                     .executes(ctx -> setPreset(StringArgumentType.getString(ctx, "level")))
                  )
               )
               .then(Commands.literal("phase")
                  .then(Commands.argument("value", StringArgumentType.word())
                     .suggests(PHASE_SUGGESTIONS)
                     .executes(ctx -> setPhase(StringArgumentType.getString(ctx, "value")))
                  )
               )
               .then(Commands.literal("guard")
                  .then(Commands.argument("mode", StringArgumentType.word())
                     .suggests(GUARD_SUGGESTIONS)
                     .executes(ctx -> setGuardMode(StringArgumentType.getString(ctx, "mode")))
                  )
               )
               .then(Commands.literal("handbloom")
                  .then(Commands.argument("state", StringArgumentType.word())
                     .suggests(HANDBLOOM_SUGGESTIONS)
                     .executes(ctx -> setHandBloom(StringArgumentType.getString(ctx, "state")))
                  )
               )
               .then(Commands.literal("unsheathe").executes(ctx -> {
                  StellarisPhaseState.triggerDrawWave();
                  sendMsg("§b[Stellaris] §a已触发拔刀星海点亮波与刀鞘符文共振脉冲。");
                  return 1;
               }))
               .then(Commands.literal("clear").executes(ctx -> {
                  StellarisManager.clear();
                  LiquidGlassTooltipPass.INSTANCE.setDebugPreviewMode(LiquidGlassTooltipPass.DebugPreviewMode.OFF);
                  sendMsg("§b[Stellaris] §7已清空全部星穹活跃特效、TBO 粒子、丝带池与液态玻璃调试预览。");
                  return 1;
               }))
               .then(Commands.literal("reset").executes(ctx -> {
                  StellarisPipeline.INSTANCE.resetDiagnostics();
                  StellarisEntityMeshCapture.resetDiagnostics();
                  LiquidGlassTooltipPass.INSTANCE.clearDegraded();
                  sendMsg("§b[Stellaris] §a已重置熔断状态、浮雕缓存、活体抓拍与液态玻璃熔断、自适应降档与自动曝光缓冲。");
                  return 1;
               }))
            )
      );
   }

   private static void printStatus() {
      StellarisPipeline pipe = StellarisPipeline.INSTANCE;
      StellarisQuality quality = pipe.quality();
      StellarisQuality.Spec spec = quality.effectiveSpec();
      StellarisGpuTimer timer = pipe.gpuTimer();
      StellarisRuneCache cache = pipe.targets().runeCache;
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      StellarisWorldCapture worldCap = StellarisWorldCapture.INSTANCE;

      sendMsg("§b§l========== Stellaris Engine v4.10 (Step 8.6) ==========");
      sendMsg(String.format(
         Locale.ROOT,
         "§7Engine: %s §7| CoreShaders: %s §7| FullOptics: %s §7| Failed: %s §7| HeavyDeg: %s §7| ReliefDeg: %s §7| VeilDeg: %s §7| SkyDeg: %s §7| CloudDeg: %s §7| CineDeg: %s",
         pipe.active() ? "§aACTIVE" : "§cINACTIVE",
         StellarisShaders.coreReady() ? "§aOK" : "§cNO",
         StellarisShaders.fullOpticsReady() ? "§aOK" : "§ePARTIAL",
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
      sendMsg("§7BlackHole MRT-3: §f" + StellarisShaders.blackHoleDiagnostic()
         + " §7| Veil MRT-2: §f" + StellarisShaders.veilDiagnostic()
         + " §7| Relief-2: §f" + StellarisShaders.reliefDiagnostic()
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
      sendMsg("§7TBO Instanced: §f" + StellarisTboShaders.INSTANCE.diagnostic()
         + " §7| Assets(5x incl. 512² WingAtlas " + String.format(Locale.ROOT, "%.0fx", StellarisProceduralAssets.INSTANCE.appliedAnisotropy()) + " Aniso): "
         + (StellarisProceduralAssets.INSTANCE.ready() ? "§aREADY" : "§ePENDING")
         + " §7| Warmup: " + (pipe.warmup().isCompleted() ? "§aDONE" : (pipe.warmup().warmedCount() + "/" + pipe.warmup().totalCount())));
      SkyRenderBudget.Snapshot skyBudget = SkyRenderBudget.current();
      sendMsg(String.format(
         Locale.ROOT,
         "§7Step 8.6 UI(97+2): §b%s §7| Cfg(Glass=%s BH=%s) | Preview=%s",
         LiquidGlassTooltipPass.INSTANCE.statusSummary(),
         snap.tooltipLiquidGlassEnabled() ? "§aON" : "§7OFF",
         snap.tooltipBlackHolePreviewEnabled() ? "§aON" : "§7OFF",
         LiquidGlassTooltipPass.INSTANCE.debugPreviewMode().name()
      ));
      sendMsg(String.format(
         Locale.ROOT,
         "§7Step 8.2 Shaders(86+2): SkyLut=%s §7/ S1=%s §7/ S2S3=%s §7| Cutscene: §b%s §7(Lut:%d Cld:%d BH:%dst SA:%s Iso:%s)",
         StellarisShaders.skyLut != null ? "§aOK" : "§cNO",
         StellarisShaders.cutsceneS1Ready() ? "§aOK" : "§cNO",
         StellarisShaders.cutsceneS2S3Ready() ? "§aOK" : "§cNO",
         StellarisCutsceneController.INSTANCE.statusTag(),
         CinematicSkyPass.lastLutSteps(),
         CinematicSkyPass.lastCloudSteps(),
         CinematicSkyPass.lastBhSteps(),
         StellarisCutsceneController.INSTANCE.isSaLocked() ? "§eLOCK" : "§7--",
         AudioSilencer.isCutsceneIsolated() ? "§dON" : "§7--"
      ));
      sendMsg(String.format(
         Locale.ROOT,
         "§7Step 7.5 Shaders(85+2): Dome=%s§7/Cld=%s§7/VacDom=%s§7/VacBub=%s§7/Aur=%s§7/Spr=%s§7/Crat=%s§7/Shat=%s §7| CloudHole: %s §7(%dx%d %dst chk=%s) | SkyB: §b%.2f§7(d=%.2f c=%.2f a=%.2f p=%.2f)",
         StellarisShaders.celestialDomeReady() ? "§aOK" : "§cNO",
         StellarisShaders.cloudHoleReady() ? "§aOK" : "§cNO",
         StellarisShaders.vacuumDomainReady() ? "§aOK" : "§cNO",
         StellarisShaders.vacuumBubbleReady() ? "§aOK" : "§cNO",
         StellarisShaders.vacuumAuroraReady() ? "§aOK" : "§cNO",
         (StellarisShaders.starSpearReady() && StellarisShaders.starSpearWarpReady()) ? "§aOK" : "§cNO",
         StellarisShaders.craterAbyssReady() ? "§aOK" : "§cNO",
         StellarisShaders.shatterReady() ? "§aOK" : "§cNO",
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
         "§7SA Aftermath & Audio: Aft=§b%d§7(§b%s§7 rem=%.1fs) | CloudScar=%s §7| PcmAudio=§a%s §7| WorldGain=§b%.0f%% §7(Tin=%dt) | Cfg(Aft=%.0fs Scar=%.0fs Banner=%s)",
         VacuumAftermathFx.activeCount(),
         VacuumAftermathFx.lastStageTag(),
         VacuumAftermathFx.lastRemainingSeconds(),
         VacuumAftermathFx.lastCloudScarActive() ? "§aON" : "§7--",
         StellarisProceduralAudio.statusTag(),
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
         "§7Aesthetics 3.0: Phase=§d%.2f%s §7| Guard=§f%s §7| HandBloom=§b%s §7| GuiHalo=%s §7| SlashInt=§b%d §7| Presence=§b%d§7(vis=%d) | Arcs=§b%d",
         StellarisPhaseState.bladePhase(),
         phaseLock != null ? "§e(LOCK)" : "§7(auto)",
         snap.firstPersonGuardRingMode().name(),
         StellarisHandPostPass.INSTANCE.statusTag(),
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
      sendMsg("§7ShadowProxy: §b" + StellarisShadowProxy.INSTANCE.activeShadowTriangles()
         + "§7tris | AT Probe: §f" + StellarisManager.probeViewAreaAccess()
         + " §7| ShaderPack: §f" + (FxCompat.shaderPackActive() ? "ON" : "OFF")
         + " §7| IrisHandDefer: §f" + (snap.irisDeferHandWithShaderPack() ? "ON" : "OFF"));

      StringBuilder timing = new StringBuilder(String.format(
         Locale.ROOT,
         "§eTimings (%s) Total=%.2f ms: §7",
         timer.isGpuBacked() ? "GL33 TS" : "CPU",
         timer.smoothedTotalMs()
      ));
      for (Map.Entry<StellarisGpuTimer.Stage, Float> e : timer.snapshotSmoothed().entrySet()) {
         timing.append(String.format(Locale.ROOT, "%s=%.2f ", e.getKey().label, e.getValue()));
      }
      sendMsg(timing.toString());
   }

   private static int spawnTest(String modeArg, String subModeArg) {
      Minecraft mc = Minecraft.getInstance();
      Player player = mc.player;
      if (player == null) {
         return 0;
      }
      if ("tooltip".equalsIgnoreCase(modeArg)) {
         String sub = subModeArg != null ? subModeArg.trim().toLowerCase(Locale.ROOT) : "dual";
         LiquidGlassTooltipPass.DebugPreviewMode targetMode = switch (sub) {
            case "off", "stop", "none" -> LiquidGlassTooltipPass.DebugPreviewMode.OFF;
            case "compact", "single" -> LiquidGlassTooltipPass.DebugPreviewMode.COMPACT;
            case "pinned", "pin", "ripple" -> LiquidGlassTooltipPass.DebugPreviewMode.PINNED;
            case "pure", "clean" -> LiquidGlassTooltipPass.DebugPreviewMode.PURE;
            case "art", "hand", "bhart" -> LiquidGlassTooltipPass.DebugPreviewMode.ART;
            case "classic", "legacy", "old" -> LiquidGlassTooltipPass.DebugPreviewMode.CLASSIC;
            case "law_curvature", "curvature" -> LiquidGlassTooltipPass.DebugPreviewMode.LAW_CURVATURE;
            case "law_string", "string" -> LiquidGlassTooltipPass.DebugPreviewMode.LAW_STRING;
            case "law_entropy", "entropy" -> LiquidGlassTooltipPass.DebugPreviewMode.LAW_ENTROPY;
            case "law_gamma", "gamma" -> LiquidGlassTooltipPass.DebugPreviewMode.LAW_GAMMA;
            case "law_vacuum", "vacuum" -> LiquidGlassTooltipPass.DebugPreviewMode.LAW_VACUUM;
            default -> LiquidGlassTooltipPass.DebugPreviewMode.DUAL;
         };
         LiquidGlassTooltipPass.INSTANCE.setDebugPreviewMode(targetMode);
         if (targetMode == LiquidGlassTooltipPass.DebugPreviewMode.OFF) {
            sendMsg("§b[Stellaris] §7已关闭掌中观测终端实景悬浮预览。");
         } else {
            sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已开启 Step 8.5 掌中观测终端实景悬浮预览（模式=§f%s§a · %s）；支持 law_curvature/law_string/law_entropy/law_gamma/law_vacuum 循环直演（输入 tooltip off 关闭）！",
               targetMode.name(),
               LiquidGlassTooltipPass.INSTANCE.statusSummary()
            ));
         }
         return 1;
      }
      if ("cutscene".equalsIgnoreCase(modeArg)) {
         String sub = subModeArg != null ? subModeArg.trim().toLowerCase(Locale.ROOT) : "";
         if ("stop".equals(sub) || "cancel".equals(sub)) {
            if (StellarisCutsceneController.INSTANCE.isActive()) {
               StellarisCutsceneController.INSTANCE.requestSkip();
               sendMsg("§b[Stellaris] §a已请求平滑跳过当前导演过场（画面黑丝绒退场 + PCM 音轨逐采样淡出）。");
            } else {
               sendMsg("§b[Stellaris] §7当前无正在播放的导演过场。");
            }
            return 1;
         }
         if ("live".equals(sub)) {
            if (mc.level == null) {
               return 0;
            }
            double cfgRad = ModConfig.COMMON.infinityStellaris.vacuumDecay.zoneRadius.getValue();
            float rad = (float)Math.max(16.0, Math.min(96.0, cfgRad));
            VacuumCollapseFx fx = VacuumCollapseFx.createShowcase(mc.level, player.position(), rad, player.getId(), VacuumCollapseFx.ShowcaseMode.LIVE, 0, false);
            StellarisManager.add(fx);
            sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已启动 Step 8.2 端到端实战联调（0~20t 实景铺场 → 20~68t 自动接管 2.4s 全三幕导演过场 + 58t 捕获预热 → 68t 无缝落回 A3/A4 实景 · Env=%s）！",
               fx.environmentKind().tag
            ));
            sendMsg("§7提示：过场期间按 ESC 可随时零爆音跳过（不弹暂停菜单）；若配置 stellaris_sa_cinematic_mode=OFF 则自动跳过过场直播实景。");
            return 1;
         }
         StellarisCutsceneController.EnvVariant env = switch (sub) {
            case "overworld" -> StellarisCutsceneController.EnvVariant.OVERWORLD_OPEN;
            case "cave" -> StellarisCutsceneController.EnvVariant.CAVE_ENCLOSED;
            case "nether" -> StellarisCutsceneController.EnvVariant.NETHER_CAVERN;
            case "end" -> StellarisCutsceneController.EnvVariant.END_VOID;
            default -> null;
         };
         long castSeed = (mc.level != null ? mc.level.getGameTime() : System.nanoTime()) ^ (player.getUUID().getLeastSignificantBits());
         boolean started;
         String label;
         if ("s1".equals(sub)) {
            started = StellarisCutsceneController.INSTANCE.startDebugS1(true, null, castSeed);
            label = "S1 破云七星星球单幕慢赏 (4.8s)";
         } else if ("s2".equals(sub)) {
            started = StellarisCutsceneController.INSTANCE.startDebugS2(null, castSeed);
            label = "S2 超光速相对论光行差跃迁单幕慢赏 (4.2s)";
         } else if ("s3".equals(sub)) {
            started = StellarisCutsceneController.INSTANCE.startDebugS3(null, castSeed);
            label = "S3 银河黑洞×外置刻度环×双极喷流俯冲单幕慢赏 (4.6s)";
         } else if ("fast".equals(sub)) {
            started = StellarisCutsceneController.INSTANCE.startDebugFull(false, env, castSeed);
            label = "全三幕一镜到底实战原速 (2.4s + PCM 电影音轨)";
         } else {
            started = StellarisCutsceneController.INSTANCE.startDebugFull(true, env, castSeed);
            label = "全三幕一镜到底高规格慢赏 (10.8s + PCM 慢赏音轨)";
         }
         if (!started) {
            sendMsg("§c[Stellaris] Step 8.2 导演过场启动失败（请用 /stellaris debug status 检查引擎与 st_sky_lut/st_cinematic_s1/st_cinematic_s2s3 状态）。");
            return 0;
         }
         sendMsg(String.format(
            Locale.ROOT,
            "§b[Stellaris] §a已启动 Step 8.2 导演过场（模式=§f%s§a，维度变体=§e%s§a，按 §fESC §a零爆音平滑跳过，按 F1 可截无字 2.39:1 壁纸）！",
            label,
            StellarisCutsceneController.INSTANCE.envVariant().tag
         ));
         sendMsg("§7验收提示：可用 cutscene full|fast|s1|s2|s3|live|overworld|cave|nether|end|stop 逐项审片。");
         return 1;
      }
      if ("vacuum_collapse".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_a1a2".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_a3a4".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_a5a7".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_live".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_aftermath".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_distant".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_stress".equalsIgnoreCase(modeArg)) {
         if (mc.level == null) {
            return 0;
         }
         String resolvedSub = subModeArg != null ? subModeArg.trim().toLowerCase(Locale.ROOT) : "";
         if ("vacuum_collapse_a1a2".equalsIgnoreCase(modeArg)) {
            resolvedSub = "a1a2";
         } else if ("vacuum_collapse_a3a4".equalsIgnoreCase(modeArg)) {
            resolvedSub = "a3a4";
         } else if ("vacuum_collapse_a5a7".equalsIgnoreCase(modeArg)) {
            resolvedSub = "a5a7";
         } else if ("vacuum_collapse_live".equalsIgnoreCase(modeArg)) {
            resolvedSub = "live";
         } else if ("vacuum_collapse_aftermath".equalsIgnoreCase(modeArg)) {
            resolvedSub = "aftermath";
         } else if ("vacuum_collapse_distant".equalsIgnoreCase(modeArg)) {
            resolvedSub = "distant";
         } else if ("vacuum_collapse_stress".equalsIgnoreCase(modeArg)) {
            resolvedSub = "stress";
         }

         if ("cancel".equals(resolvedSub)) {
            int cancelled = VacuumCollapseFx.cancelAllActive();
            if (cancelled > 0) {
               sendMsg("§b[Stellaris] §a已触发 §f" + cancelled + " §a座活跃 SA 进入 16t 冻结平滑打断退场（7 路外界音效瞬时还原、绝不生成长余韵、零残留闪爆）！");
            } else {
               sendMsg("§b[Stellaris] §7当前无运行中的 SA 实例可供打断验收（如需立即清空余韵请用 /stellaris debug clear）。");
            }
            return 1;
         }

         double cfgRad = ModConfig.COMMON.infinityStellaris.vacuumDecay.zoneRadius.getValue();
         float rad = (float)Math.max(16.0, Math.min(96.0, cfgRad));
         if ("distant".equals(resolvedSub)) {
            Vec3 look = player.getLookAngle();
            Vec3 horiz = new Vec3(look.x, 0.0, look.z);
            if (horiz.lengthSqr() < 1.0E-4) {
               horiz = new Vec3(0.0, 0.0, 1.0);
            } else {
               horiz = horiz.normalize();
            }
            Vec3 farPos = player.position().add(horiz.scale(180.0));
            VacuumCollapseFx fx = VacuumCollapseFx.createShowcase(mc.level, farPos, rad, player.getId(), VacuumCollapseFx.ShowcaseMode.LIVE, 0, true);
            StellarisManager.add(fx);
            sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已于前方 180m 处生成 Step 7.5「远景旁观光声双拍奇观场」（半径 %.0fm · 184t 原速 + 30s/75s 余韵 · Env=%s）！",
               rad, fx.environmentKind().tag
            ));
            sendMsg("§7远景验收要点：直视前方地平线观察 10~14m 巨型黑洞与 140m 冲天双极喷流、100m 旋涡星系盘；留意 134t 先闪现刺眼蓝白光裂，随后延迟约 1.35s（27t @ 160m/s）音速拍次低频重力轰鸣与耳鸣余韵袭来，结束后天际残留轻盈上升电离气丝与 75s 漂移云洞伤疤！");
            return 1;
         }

         if ("stress".equals(resolvedSub)) {
            Vec3 base = player.position();
            VacuumCollapseFx fx0 = VacuumCollapseFx.createShowcase(mc.level, base, rad, player.getId(), VacuumCollapseFx.ShowcaseMode.SLOW_FULL, 0);
            VacuumCollapseFx fx1 = VacuumCollapseFx.createShowcase(mc.level, base.add(38.0, 0.0, 18.0), rad, player.getId(), VacuumCollapseFx.ShowcaseMode.SLOW_FULL, 72);
            VacuumCollapseFx fx2 = VacuumCollapseFx.createShowcase(mc.level, base.add(-38.0, 0.0, -18.0), rad, player.getId(), VacuumCollapseFx.ShowcaseMode.SLOW_FULL, 204);
            StellarisManager.add(fx0);
            StellarisManager.add(fx1);
            StellarisManager.add(fx2);
            sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成 Step 7.5「3 座并发 SA 错峰压测场」（半径 %.0fm · Env=%s cl=%.0fm · 同步演播 A1/A3/A5）！",
               rad,
               fx0.environmentKind().tag,
               fx0.ceilingClearance()
            ));
            sendMsg("§7并发验收：检查 HUD 中 SkyB 负载≈3.0 自动降载、最近黑洞与 WorldCapture 1:1 锁定无错位、独立余韵并发封顶 2 座且最旧座优雅淡出；可随时执行 /stellaris debug test vacuum_collapse cancel 检验全体 16t 平滑冻结退场！");
            return 1;
         }

         VacuumCollapseFx.ShowcaseMode mode;
         if ("live".equals(resolvedSub)) {
            mode = VacuumCollapseFx.ShowcaseMode.LIVE;
         } else if ("aftermath".equals(resolvedSub)) {
            mode = VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH;
         } else if ("a1a2".equals(resolvedSub)) {
            mode = VacuumCollapseFx.ShowcaseMode.FAST_A1A2;
         } else if ("a3a4".equals(resolvedSub)) {
            mode = VacuumCollapseFx.ShowcaseMode.FAST_A3A4;
         } else if ("a5a7".equals(resolvedSub)) {
            mode = VacuumCollapseFx.ShowcaseMode.FAST_A5A7;
         } else {
            mode = VacuumCollapseFx.ShowcaseMode.SLOW_FULL;
         }
         VacuumCollapseFx fx = VacuumCollapseFx.createShowcase(mc.level, player.position(), rad, player.getId(), mode);
         StellarisManager.add(fx);
         String envHint = String.format(Locale.ROOT, "Env=%s cl=%.0fm", fx.environmentKind().tag, fx.ceilingClearance());
         if (mode == VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH) {
            sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成 Step 7.5「直跳 134t 终幕 → 30s 四级长余韵 & 75s 云洞伤疤」专项验收场（半径 %.0fm · %s）！",
               rad, envHint
            ));
            sendMsg("§7余韵验收：约 4.3s 演播完 A5c 死寂→A6 光音双拍终幕→168t 无缝交接 VacuumAftermathFx：细赏 L1 底部余韵注脚与深空循环音、L2 拂晓式天空退回/轻盈上升电离气丝/双向星尘/冷黑曜焦痕冷却、L3 30s 三阶段视差深渊陨坑闭合与 8 芒星光晶钟、L4 75s 9步低耗漂移云洞伤疤！");
         } else if (mode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2) {
            sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成 Step 7.5 SA「A1 夺夜星图 × A2 清透真空泡/云洞开天」慢赏场（半径 %.0fm · 180t / 9s · %s）！",
               rad, envHint
            ));
            sendMsg("§7验收提示：细赏顶部极简天文幕标、无粉紫纯深空星海穹顶（高空低头零日落漏色）、清爽深空星图大地（无体素描边/无 PCB 杂线）与 12~36t 迅速膨胀清透冰白薄膜真空泡！");
         } else if (mode == VacuumCollapseFx.ShowcaseMode.FAST_A5A7) {
            sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成 Step 7.5 SA「A5 真空倒吸死寂凝滞 × A6 光音双拍七大星穹奇观 × 168t 独立长余韵交接」慢赏场（半径 %.0fm · 260t / 13s + 30s/75s 余韵 · %s）！",
               rad, envHint
            ));
            sendMsg("§7A5~L4 验收：黑洞蓝青再入激波坠地→42 枚黑曜冰晶倒灌 + PCM 倒吸于 129t 硬切→5t 分通道静音 + 粒子 0.05× 空中凝滞→134t 光速拍（韦布 8 芒星核/100m 旋涡星系盘/140m 双极喷流/85m 浑天环/54 晶刃/24 活体 Voronoi/<=8m 低贴地冰雾压波/2.0s 视网膜残像）→音速拍次低频重力轰鸣 + 3s 耳鸣回升→168t 无缝交接 30s/75s 独立长余韵！");
         } else if (mode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4) {
            sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成 Step 7.5 SA「A3 巨型黑洞外刻度环 + A4 64m 满域星矢天雷与七星连线」慢赏场（半径 %.0fm · 240t / 12s · %s）！",
               rad, envHint
            ));
            sendMsg("§7A3+A4 验收：10~14m 巨型史瓦西黑洞外挂超细中空天文刻度环（已移除发白主法阵盘与模式 D 雾幕）、外推纯冷色双层极光、14 波 1m 级巨型 3D 星矢 + 64m 满域斐波那契蓝噪天雷流星雨 + 90~100t 七星星座激光收敛！");
         } else if (mode == VacuumCollapseFx.ShowcaseMode.SLOW_FULL) {
            sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成 Step 7.5 SA「真空衰变·坍缩」A1→A7→L4 全史诗慢赏场（半径 %.0fm · 19s 主剧 + 30s/75s 独立余韵 · %s）！",
               rad, envHint
            ));
            sendMsg("§70~8.5s（A1→A4）：极简天文幕标、无粉紫星海夺夜、清爽星图大地、清透真空泡、10~14m 巨型黑洞外刻度环、14 波巨型星矢、满域天雷与七星连线。");
            sendMsg("§78.5~19.0s（A5→168t 交接）：倒吸硬切→5t 粒子凝滞死寂→134t 光速/音速双拍七大奇观→168t 零跳变交接 30s 主余韵与 75s 漂移云洞伤疤！（可用 vacuum_collapse cancel 验打断不生成余韵）");
         } else {
            sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成 Step 7.5 SA「真空衰变·坍缩」184t 原速实战 + 30s/75s 余韵全景场（半径 %.0fm · 9.2s 实战 + 余韵 · %s）！",
               rad, envHint
            ));
            sendMsg("§7验收提示：全七幕 184t 原速声画同步 + 168t 自动无缝交接独立长余韵；可用 /stellaris debug test vacuum_collapse [full|live|aftermath|distant|a1a2|a3a4|a5a7|stress|cancel] 切换专项模式。");
         }
         return 1;
      }
      if ("curvature_collapse".equalsIgnoreCase(modeArg)) {
         if (mc.level == null) {
            return 0;
         }
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         CurvatureCollapseFx.spawnShowcase(mc.level, player.position(), horiz);
         sendMsg("§b[Stellaris] §a已于前方 9~16 格生成 Step 6.3 SE4「三虫洞重叠防互吞 × 2D Verlet 物理曲率波纹」慢赏验收场！");
         sendMsg("§7防互吞二次透镜验收：观察远/中/近 3 座重叠虫洞按由远及近局部回拷乒乓渲染，近虫洞真实二次弯曲远虫洞爱因斯坦环零吞噬；可站于方块柱边验收三重深度零前景鬼影！");
         sendMsg("§7崩断压波与物理干涉验收：3 虫洞依次崩断触发 D3 合规冲击帧 + 3D 球形切地交线压波壳 + Stage 4c GPU 2D Verlet 三波源叠加干涉波纹与 RGB 柯西色散（转头不粘屏，衰减后自动休眠 0 耗时）！");
         return 1;
      }
      if ("curvature".equalsIgnoreCase(modeArg)) {
         if (mc.level == null) {
            return 0;
         }
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         Vec3 showcaseCenter = player.position().add(horiz.scale(15.0));
         StellarisManager.add(CurvatureDomainFx.createDebugShowcase(mc.level, showcaseCenter, horiz, 14.0F));
         sendMsg("§b[Stellaris] §a已于前方 15 格生成 Step 6.2 SE4「曲率撕裂」全景实机验收场（半径 14m · 持续 25s · 5 座 1~4 层完整重力井）！");
         sendMsg("§7真 3D 漏斗验收：走近 5 座不同应力井旁俯视 64×64 爱因斯坦橡胶膜下陷曲面（-1.55m→-4.65m）、4×4 地形起伏贴合、共享 D24 前后壁硬件真自遮挡与喉底旋转光子环；隔墙/山坡观察检验双深度零穿墙！");
         sendMsg("§7囚笼与双层时膨验收：检验目标胸腹双交叉倾斜自旋 3D 约束环（4 段离散应力弧 + 4 方位锁扣 + 虹吸丝带）、层 A 前导冷青蓝移/滞后多普勒红移 3D 活体量子时间切片，以及层 B Stage 4b 1.5/255 死区局部历史帧时间重投影（走入泡内/站于井旁检验施法者 100% 清澈零拖影）！");
         return 1;
      }
      if ("gamma_burst".equalsIgnoreCase(modeArg)) {
         if (mc.level == null) {
            return 0;
         }
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         Vec3 approxTarget = player.position().add(horiz.scale(14.0));
         double rad = ModConfig.COMMON.infinityStellaris.gammaThunderburst.radius.getValue();
         GammaBurstFx.spawnShowcase(mc.level, approxTarget, rad);
         sendMsg("§b[Stellaris] §a已于前方 14 格生成 Step 5.1~5.4 SE3「伽马霆爆」完整天基轨道炮双幕实机验收场！");
         sendMsg("§7第 1 幕（慢赏 48t 预警 + 70t 贯地 + 80t 余韵 = 9.9s）：贯地首拍验 GAMMA_IMPACT 冲击帧 / 10-tap 径向模糊 / Hold-Frame / FOV 冲压；贯地期验白热实心柱、octLod 6 道 3D 体积闪电（近锐远稳/绕柱穿插）与 Far-Face-Only 翻卷电离尘浪（可直步走入）；余韵 4s 请走近炮坑正上方俯视与绕圈——验零方块破坏 3D 视差阶梯黑曜岩壁与无底星海、非 Voronoi 黑体冷却熔裂纹（冰青→电紫→暗绯红）、冷却电路余晖、高空扭曲电离残云柱及维度缝合闭合！");
         sendMsg("§7第 2 幕（随后自动续播实战 12t/18t/36t 原速节奏）：检验真实战斗高张力节拍、洞穴/下界/浅水河床适配与余韵自然收尾。");
         return 1;
      }
      if ("string_cut".equalsIgnoreCase(modeArg)) {
         if (mc.level == null) {
            return 0;
         }
         Vec3 eyeOrigin = player.getEyePosition().subtract(0.0, 0.28, 0.0);
         Vec3 look = player.getLookAngle().normalize();
         StringCutFx.spawnShowcase(mc.level, eyeOrigin, look);
         sendMsg("§b[Stellaris] §a已生成 Step 4.3+4.4 SE2「真·物理宇宙弦切」双幕奇观实机验收场！");
         sendMsg("§7第 1 幕（慢赏 48t = 2.4s，7~36m 纵深 5 组目标）：检验贯穿天地 1.5px 奇点针芯 + 尺度 2 强反色伪真空裂缝、景深比例 Gott 无畸变锥形双像、Kaiser–Stebbins 冷暖断层、尖锐扭结高速反射、3D 地形/实体交点火花；48t 瞬间演播 < O > 拓扑重连 + D3 冲击帧 + 带 Cusp 尖点爆发的解析 3D 闭合弦环 + 四极（+/×）透明引力波涟漪 + 4 瓣刚体滑移碎裂。");
         sendMsg("§7第 2 幕（随后自动续播实战 9t = 0.45s +34° 斜斩）：检验真实战斗撕裂空间的高张力节奏。");
         return 1;
      }
      if ("heat_death".equalsIgnoreCase(modeArg)) {
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         Vec3 right = new Vec3(-horiz.z, 0.0, horiz.x);
         Vec3 base = player.position().add(horiz.scale(5.2));
         Vec3 liveFeet = base.add(right.scale(-1.6));
         Vec3 proxyFeet = base.add(right.scale(1.8));

         LivingEntity sampleTarget = null;
         if (mc.level != null) {
            AABB searchBox = player.getBoundingBox().inflate(14.0);
            List<LivingEntity> nearby = mc.level.getEntitiesOfClass(LivingEntity.class, searchBox, e -> e != player && e.isAlive());
            nearby.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
            if (!nearby.isEmpty()) {
               sampleTarget = nearby.get(0);
            }
         }
         LivingEntity captureSource = sampleTarget != null ? sampleTarget : player;
         long seedA = System.nanoTime();
         long seedB = seedA ^ 0x4EA7D3A77F1EL;
         int maxMarks = Math.max(4, ModConfig.COMMON.infinityStellaris.entropyDissolution.entropyMarks.getValue());

         StellarisEntityMeshCapture.CapturedMesh liveMesh = StellarisEntityMeshCapture.captureOrProxy(
            captureSource, captureSource.getBbWidth(), captureSource.getBbHeight(), seedA
         );
         StellarisEntityMeshCapture.CapturedMesh proxyMesh = StellarisEntityMeshCapture.createCrystalProxy(
            0.95F, 2.25F, player.getYRot() + 180.0F, seedB
         );

         StellarisManager.add(EntropyHeatDeathFx.createShowcase(liveFeet, liveMesh, -9501, maxMarks, seedA, false));
         StellarisManager.add(EntropyHeatDeathFx.createShowcase(proxyFeet, proxyMesh, -9502, maxMarks, seedB, false));
         sendMsg(String.format(
            Locale.ROOT,
            "§b[Stellaris] §a已于前方 5.2 格生成 Step 4.2 SE1 满层「热寂归零」双泡合批终幕验收场（左=真实抓拍 %s [%d tris]，右=Boss 晶化代理 [%d tris]）！",
            captureSource.getName().getString(),
            liveMesh.triCount,
            proxyMesh.triCount
         ));
         sendMsg("§7验收提示：0~6t 锁纯白 0.00 K 标尺收紧 + 热寂泡抽色/薄膜折射/地面墙面寒霜焦散；t=6t 心脏 4/8 芒星芒与水平视界薄盘爆发；6~24t 3D Voronoi 晶裂剥离 + 冰骸 Starlink 星座连线。");
         return 1;
      }
      if ("entropy_stack".equalsIgnoreCase(modeArg)) {
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         Vec3 right = new Vec3(-horiz.z, 0.0, horiz.x);
         Vec3 base = player.position().add(horiz.scale(5.5));
         Vec3[] targets = new Vec3[]{
            base.add(right.scale(-2.8)),
            base,
            base.add(right.scale(2.8))
         };
         Vec3 handPos = player.getEyePosition().add(look.normalize().scale(0.85)).subtract(0.0, 0.25, 0.0);
         int maxMarks = Math.max(4, ModConfig.COMMON.infinityStellaris.entropyDissolution.entropyMarks.getValue());
         EntropyStackFx.spawnDebugShowcase(handPos, targets, maxMarks);
         sendMsg("§b[Stellaris] §a已于前方 5.5 格生成 Step 4.1 SE1「熵增蚀解」三阶全息标尺验收场（13s 自动阶梯滚字 10^7 K → 10^3 K → 0.00 K + 星河虹吸丝带）！");
         sendMsg("§7验收提示：观察极夜暗核托底环在白昼下的对比度、72刻度陀螺环随熵增收紧骤缓、科学计数法 0.25s 急坠滚字及 BladePhase 变色联动。");
         return 1;
      }
      if ("shatter".equalsIgnoreCase(modeArg)) {
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         Vec3 right = new Vec3(-horiz.z, 0.0, horiz.x);
         Vec3 base = player.position().add(horiz.scale(4.6));
         Vec3 leftFeet = base.add(right.scale(-1.55));
         Vec3 rightFeet = base.add(right.scale(1.55));

         LivingEntity sampleTarget = null;
         if (mc.level != null) {
            AABB searchBox = player.getBoundingBox().inflate(12.0);
            List<LivingEntity> nearby = mc.level.getEntitiesOfClass(LivingEntity.class, searchBox, e -> e != player && e.isAlive());
            nearby.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
            if (!nearby.isEmpty()) {
               sampleTarget = nearby.get(0);
            }
         }
         LivingEntity captureSource = sampleTarget != null ? sampleTarget : player;
         long seed = System.nanoTime();
         StellarisEntityMeshCapture.CapturedMesh liveMesh = StellarisEntityMeshCapture.captureOrProxy(
            captureSource, captureSource.getBbWidth(), captureSource.getBbHeight(), seed
         );
         StellarisEntityMeshCapture.CapturedMesh proxyMesh = StellarisEntityMeshCapture.createCrystalProxy(
            0.95F, 2.25F, player.getYRot() + 180.0F, seed ^ 0x5A17C0DEL
         );
         StellarisManager.add(new StellarisShatterShowcaseFx(liveMesh, proxyMesh, leftFeet, rightFeet));
         sendMsg(String.format(
            Locale.ROOT,
            "§b[Stellaris] §a已生成 Step 4.1 独立 3D 活体碎解双模验收场（左=真实抓拍 %s [%d tris, proxy=%s]，右=Boss 晶化代理 [%d tris]）！",
            captureSource.getName().getString(),
            liveMesh.triCount,
            liveMesh.proxy ? "YES" : "NO",
            proxyMesh.triCount
         ));
         sendMsg("§7验收提示：前 4 秒演示 SE1 FROST_CRACK 3D Voronoi 晶脉冻结晶裂剥离，后 4 秒切换 SE2 STRING_SLICE 双斜切 4 块刚体滑移崩解。");
         return 1;
      }
      if ("blackhole".equalsIgnoreCase(modeArg)) {
         Vec3 eye = player.getEyePosition();
         Vec3 look = player.getLookAngle().normalize();
         Vec3 pos = eye.add(look.scale(14.0)).add(0.0, 2.2, 0.0);
         StellarisManager.add(BlackHoleFx.createShowcase(pos));
         sendMsg("§b[Stellaris] §a已于前方 14 格生成 Step 2 电影级史瓦西黑洞完整体（含三轨世界捕获 + 3D 浮雕环 + 16k 绕行粒子/丝带）！");
         return 1;
      }
      if ("presence".equalsIgnoreCase(modeArg)) {
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         Vec3 feetPos = player.position().add(horiz.scale(3.8));
         // 让展示体面朝玩家，方便直接绕行 360° 检验三轴浑天仪、6 偏振观测翼、翼尖 TIR 晶核与 4 态切换
         float faceYaw = player.getYRot() + 180.0F;
         StellarisManager.add(PresenceFx.createShowcase(feetPos, faceYaw, 260));
         sendMsg("§b[Stellaris] §a已于前方 3.8 格生成 Step 3 浑天仪×6偏振观测翼×凸包星晶展示体（13s 内自动轮播 IDLE→SPRINT→HOVER→COMBAT）！");
         return 1;
      }
      if ("slash".equalsIgnoreCase(modeArg)) {
         Vec3 eye = player.getEyePosition();
         Vec3 look = player.getLookAngle().normalize();
         Vec3 pos = eye.add(look.scale(5.2));
         StellarisSlashTrailManager.INSTANCE.spawnShowcaseSlashes(pos, look);
         sendMsg("§b[Stellaris] §a已于前方 5.2 格斩出 3 道多仰角双阶段复用星海刀光（检验 16 层星海切片 + 2×2 UV 雅可比切向空间折射）！");
         return 1;
      }
      if ("veil".equalsIgnoreCase(modeArg)) {
         Vec3 look = player.getLookAngle();
         StarSeaVeilManager.INSTANCE.spawnShowcaseVeil(player.position(), look);
         sendMsg("§b[Stellaris] §a已于前方生成 Step 3.8 星海光幕震撼化综合验收场（16s：织梭诞生→旋臂核球银河拱桥→噪声烧蚀 + 连斩星结 + 4 棱晶剑与命中冲击环）！");
         sendMsg("§7验收提示：观察首 0.35s 织梭拉幕、暗尘裂谷 0.92 吸光与背光银边、3 股螺旋丝彗星头、轮廓边缘透镜折射与下方草地/崖壁星海焦散照明。");
         return 1;
      }

      StellarisDebugSandboxEffect.Mode mode;
      try {
         mode = StellarisDebugSandboxEffect.Mode.valueOf(modeArg.toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException ex) {
         sendMsg("§c未知测试模式: " + modeArg + "（可用: vacuum_collapse, vacuum_collapse_a3a4, vacuum_collapse_live, curvature_collapse, curvature, gamma_burst, string_cut, heat_death, entropy_stack, shatter, blackhole, presence, slash, veil, optics, relief, scene, bloom, streak, godrays, holdframe, impact_safe, impact_full, particles, silence, clouds）");
         return 0;
      }

      if (mode == StellarisDebugSandboxEffect.Mode.IMPACT_FULL) {
         sendMsg("§e[Stellaris] §7当前冲击帧配置档位: §f" + ModConfig.CLIENT.stellarisEngine.impactFrames.getValue()
            + " §7| 光敏确认: §f" + ModConfig.CLIENT.stellarisEngine.fullImpactWarningAcknowledged.getValue()
            + "§7（需在配置切至 FULL 并勾选确认才解锁极性反转，否则自动安全回落 SAFE）");
      }

      Vec3 eye = player.getEyePosition();
      Vec3 look = player.getLookAngle().normalize();
      Vec3 pos = eye.add(look.scale(10.5));
      StellarisManager.add(new StellarisDebugSandboxEffect(mode, pos));
      sendMsg("§b[Stellaris] §a已于前方 10.5 格生成 Step 1.6 实机验收沙盒：§f" + mode.name());
      return 1;
   }

   private static int setPreset(String levelArg) {
      String lower = levelArg.toLowerCase(Locale.ROOT);
      if ("config".equals(lower)) {
         StellarisPipeline.INSTANCE.quality().setDebugOverride(null);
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
      StellarisPipeline.INSTANCE.quality().setDebugOverride(preset);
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
         StellarisConfigSnapshot.setDebugGuardModeOverride(null);
         sendMsg("§b[Stellaris] §a已恢复配置文件第一人称护手法阵环模式：§f" + StellarisConfigSnapshot.current().firstPersonGuardRingMode().name());
         return 1;
      }
      if ("refined".equals(lower)) {
         StellarisConfigSnapshot.setDebugGuardModeOverride(ModConfig.FirstPersonGuardRingMode.REFINED);
         sendMsg("§b[Stellaris] §a第一人称护手法阵环已切换为：§fREFINED（精细透化四分频星环）");
         return 1;
      }
      if ("hidden".equals(lower)) {
         StellarisConfigSnapshot.setDebugGuardModeOverride(ModConfig.FirstPersonGuardRingMode.HIDDEN);
         sendMsg("§b[Stellaris] §a第一人称护手法阵环已切换为：§fHIDDEN（第一人称隐藏，第三人称完整保留）");
         return 1;
      }
      sendMsg("§c未知模式: " + modeArg + "（可用: refined, hidden, config）");
      return 0;
   }

   private static int setHandBloom(String stateArg) {
      String lower = stateArg.toLowerCase(Locale.ROOT);
      if ("config".equals(lower)) {
         StellarisConfigSnapshot.setDebugHandBloomOverride(null);
         sendMsg("§b[Stellaris] §a已恢复配置文件第一人称独立真 HDR Bloom 开关（当前状态：" + StellarisHandPostPass.INSTANCE.statusTag() + "）。");
         return 1;
      }
      if ("on".equals(lower)) {
         StellarisConfigSnapshot.setDebugHandBloomOverride(Boolean.TRUE);
         sendMsg("§b[Stellaris] §a已临时开启第一人称独立真 HDR 4 级 Bloom（当前状态：" + StellarisHandPostPass.INSTANCE.statusTag() + "）。");
         return 1;
      }
      if ("off".equals(lower)) {
         StellarisConfigSnapshot.setDebugHandBloomOverride(Boolean.FALSE);
         sendMsg("§b[Stellaris] §7已临时关闭第一人称独立真 HDR Bloom（切回极克制锐边退让壳便于 A/B 对比）。");
         return 1;
      }
      sendMsg("§c未知参数: " + stateArg + "（可用: on, off, config）");
      return 0;
   }

   private static void sendMsg(String text) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.player != null) {
         mc.player.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.WHITE), false);
      }
   }
}
