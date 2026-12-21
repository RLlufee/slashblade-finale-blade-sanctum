package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.debug;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.InfinityStellarisTooltipRenderer;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.audio.BlackHoleInteriorAudio;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisPhaseState;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.CelestialNebulaDomePass;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.curvature.CurvatureCollapseFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.curvature.CurvatureDomainFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.CinematicSkyPass;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisCloudHolePass;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisCutsceneController;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.cutscene.StellarisDirectorCamera;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.entropy.EntropyHeatDeathFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.entropy.EntropyStackFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.gamma_burst.GammaBurstFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.string_cut.StringCutFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.vacuum.VacuumAftermathFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.vacuum.VacuumCollapseFx;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.LiquidGlassTooltipPass;
import qwq.qingyi.annihilationblade.render_engine.EngineManager;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.HandPostPass;
import qwq.qingyi.annihilationblade.render_engine.audio.AudioEngine;
import qwq.qingyi.annihilationblade.render_engine.audio.AudioSilencer;
import qwq.qingyi.annihilationblade.render_engine.capture.ProceduralAssets;
import qwq.qingyi.annihilationblade.render_engine.capture.RuneCache;
import qwq.qingyi.annihilationblade.render_engine.capture.WorldCapture;
import qwq.qingyi.annihilationblade.render_engine.gl.CloudSuppression;
import qwq.qingyi.annihilationblade.render_engine.gl.DiagnosticProfiler;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineQuality;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.FxCompat;
import qwq.qingyi.annihilationblade.render_engine.gl.GpuTimer;
import qwq.qingyi.annihilationblade.render_engine.gl.SkyRenderBudget;
import qwq.qingyi.annihilationblade.render_engine.gui.CutsceneHudGuard;
import qwq.qingyi.annihilationblade.render_engine.particles.TboShaders;

/**
 * 星穹引擎实时 GPU 性能与管线状态悬浮 HUD（{@code /stellaris debug overlay on|off}，MC 26.1.2 {@link CutsceneHudGuard} 适配版）。
 */
public final class StellarisDebugOverlay {
    private static boolean enabled;
    private static boolean registered;

    private StellarisDebugOverlay() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        CutsceneHudGuard.registerPostOverlay("stellaris_debug_overlay", StellarisDebugOverlay::onRenderGui);
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    private static void onRenderGui(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
        if (LiquidGlassTooltipPass.INSTANCE.debugPreviewMode() != LiquidGlassTooltipPass.DebugPreviewMode.OFF
                && !StellarisCutsceneController.INSTANCE.isActive()) {
            InfinityStellarisTooltipRenderer.renderDebugPreview(graphics);
        }
        if (!enabled) {
            return;
        }
        renderOverlay(graphics);
    }

    private static void renderOverlay(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getDebugOverlay().showDebugScreen()) {
            return;
        }
        Font font = mc.font;
        EnginePipeline pipe = EnginePipeline.INSTANCE;
        EngineQuality quality = pipe.quality();
        EngineQuality.Spec spec = quality.effectiveSpec();
        GpuTimer timer = pipe.gpuTimer();
        RuneCache cache = pipe.targets().runeCache;
        WorldCapture worldCap = WorldCapture.INSTANCE;

        List<String> lines = new ArrayList<>(32);
        lines.add("§b§l[Stellaris Engine v4.19 (3.0.0) Debug]");
        lines.add(String.format(
                Locale.ROOT,
                "§7Preset: §f%s§7 (cfg=%s, drop=%d) | Scale: §b%.2fx §7| Veil: §b%.2fx§7(%dst)",
                spec.preset().name(),
                quality.configuredPreset().name(),
                quality.adaptiveDropLevels(),
                quality.currentHeavyScale(),
                quality.currentVeilScale(),
                spec.veilSteps()
        ));
        lines.add(String.format(
                Locale.ROOT,
                "§7Active: %s§7 | BH: §f%s§7 | Relief: §f%s§7 | VeilMRT: §f%s",
                pipe.active() ? "§aON" : "§cOFF",
                EngineShaders.blackHoleDiagnostic(),
                EngineShaders.reliefDiagnostic(),
                EngineShaders.veilDiagnostic()
        ));
        lines.add(String.format(
                Locale.ROOT,
                "§7Capture: §b%s §7(%dpx %d/6 +%d/f) | Sec:§b%d§7(%.1fms) | Ent:§f%d",
                worldCap.activeTrack().label,
                worldCap.faceSize(),
                worldCap.completedFaceCount(),
                worldCap.facesUpdatedThisFrame(),
                worldCap.meshCache().bakedSectionCount(),
                worldCap.meshCache().lastBuildMs(),
                worldCap.entityBatch().lastCapturedEntities()
        ));
        lines.add(String.format(
                Locale.ROOT,
                "§7RuneCache: %s§7 | TBO: §f%s§7 | Warmup: §f%s",
                cache.ready() ? ("§a" + cache.size() + "²") : "§eLAZY",
                TboShaders.INSTANCE.isReady() ? "§aGL32" : "§eFALLBACK",
                pipe.warmup().isCompleted() ? "§aDONE" : (pipe.warmup().warmedCount() + "/" + pipe.warmup().totalCount())
        ));
        lines.add(String.format(
                Locale.ROOT,
                "§7Assets: %s§7 | ShaderPack: §f%s§7 | Fx: §b%d§7 | Part: §b%d§7 | Rib: §b%d",
                ProceduralAssets.INSTANCE.ready()
                        ? String.format(Locale.ROOT, "§aREADY(5,%.0fx)", ProceduralAssets.INSTANCE.appliedAnisotropy())
                        : "§eBAKING",
                FxCompat.shaderPackActive() ? "ON" : "OFF",
                EngineManager.activeEffectCount(),
                EngineManager.particles().activeCount(),
                EngineManager.ribbons().segmentCount()
        ));
        SkyRenderBudget.Snapshot skyBudget = SkyRenderBudget.current();
        lines.add(String.format(
                Locale.ROOT,
                "§7Tooltip: §b%s §7| Prev:%s",
                LiquidGlassTooltipPass.INSTANCE.statusSummary(),
                LiquidGlassTooltipPass.INSTANCE.debugPreviewMode().name()
        ));
        lines.add(String.format(
                Locale.ROOT,
                "§7Cutscene: S1=%s§7/S2=%s§7/SN=%s§7/S3=%s | Cut: §b%s §7(Cam:%s Sh:%s BH:%d SA:%s) Deg:%s",
                EngineShaders.cutsceneS1Ready() ? "§aOK" : "§cNO",
                EngineShaders.cutsceneS2Ready() ? "§aOK" : "§cNO",
                EngineShaders.cutsceneSanctumReady() ? "§aOK" : "§cNO",
                EngineShaders.cutsceneS3Ready() ? "§aOK" : "§cNO",
                StellarisCutsceneController.INSTANCE.statusTag(),
                StellarisDirectorCamera.INSTANCE.stage().tag,
                CinematicSkyPass.lastActiveShaderTag(),
                CinematicSkyPass.lastBhSteps(),
                StellarisCutsceneController.INSTANCE.isSaLocked() ? "§eON" : "§7--",
                pipe.isCutsceneDegraded() ? "§eYES" : "§aNO"
        ));
        lines.add(String.format(
                Locale.ROOT,
                "§7Vacuum: Dm=%s§7/Cld=%s§7/VD=%s§7/Au=%s§7/Sp=%s§7/Cr=%s§7/Sh=%s | SkyB:§b%.2f",
                EngineShaders.celestialDomeReady() ? "§aOK" : "§cNO",
                EngineShaders.cloudHoleReady() ? "§aOK" : "§cNO",
                EngineShaders.vacuumDomainReady() ? "§aOK" : "§cNO",
                EngineShaders.vacuumAuroraReady() ? "§aOK" : "§cNO",
                (EngineShaders.starSpearReady() && EngineShaders.starSpearWarpReady()) ? "§aOK" : "§cNO",
                EngineShaders.craterAbyssReady() ? "§aOK" : "§cNO",
                EngineShaders.shatterReady() ? "§aOK" : "§cNO",
                skyBudget.concurrentLoad()
        ));
        lines.add(String.format(
                Locale.ROOT,
                "§7SA: §b%d§7(%s) | Env:§e%s§7(%.0fm) Role:§f%s §7Cine:%s | Dome:%s§7(%dst)",
                VacuumCollapseFx.activeCount(),
                VacuumCollapseFx.lastActiveActLabel(),
                VacuumCollapseFx.lastEnvTag(),
                VacuumCollapseFx.lastClearanceMeters(),
                VacuumCollapseFx.lastObserverRole(),
                VacuumCollapseFx.lastCinematicSuppressed() ? "§eON" : "§7--",
                CelestialNebulaDomePass.lastFullDomeActive() ? "§aON" : "§7--",
                CelestialNebulaDomePass.lastEffectiveSteps()
        ));
        lines.add(String.format(
                Locale.ROOT,
                "§7SA FX: BH:%s §7Au:%s §7Sp:§b%d §7Lt:§b%d §7| Veil:§5%.2f §7Sil:%s §7Boom:§b%dt §7Sh:§b%d §7Cr:%s §7Cld:%s",
                VacuumCollapseFx.lastBlackHoleActive() ? "§aON" : "§7--",
                VacuumCollapseFx.lastAuroraActive() ? "§aON" : "§7--",
                VacuumCollapseFx.lastActiveSpearCount(),
                VacuumCollapseFx.lastActiveLightningCount(),
                VacuumCollapseFx.lastDarkVeil(),
                VacuumCollapseFx.lastSilenced() ? "§dMUTE" : "§7--",
                VacuumCollapseFx.lastBoomDelayTicks(),
                VacuumCollapseFx.lastShatterCount(),
                VacuumCollapseFx.lastCraterActive() ? "§6ON" : "§7--",
                StellarisCloudHolePass.lastActive() ? "§aON" : "§7--"
        ));
        lines.add(String.format(
                Locale.ROOT,
                "§7Aft: §b%d§7(%s %.1fs) | Scar:%s §7| Ogg:§a%s §7| BHIn:%s §7| WldGain:§b%.0f%%§7(T:%dt)",
                VacuumAftermathFx.activeCount(),
                VacuumAftermathFx.lastStageTag(),
                VacuumAftermathFx.lastRemainingSeconds(),
                VacuumAftermathFx.lastCloudScarActive() ? "§aON" : "§7--",
                AudioEngine.statusTag(),
                BlackHoleInteriorAudio.isInsideHorizon() ? "§bIN" : "§7--",
                AudioSilencer.currentWorldGainRatio() * 100.0F,
                AudioSilencer.tinnitusRemainingTicks()
        ));
        EngineConfigSnapshot cfgSnap = EngineConfigSnapshot.current();
        lines.add(String.format(
                Locale.ROOT,
                "§7SE1~4: Ent:§b%d §7| HD:§b%d §7| SC:§b%d §7| Gm:§b%d §7| Curv:§b%d§7(W:%d Fn:%d Cg:%d Gh:%d | Wm:%d Spl:%d Sk:%d)",
                EntropyStackFx.activeTargetCount(),
                EntropyHeatDeathFx.lastBatchedBubbleCount(),
                StringCutFx.activeCastCount(),
                GammaBurstFx.activeStrikeCount(),
                CurvatureDomainFx.activeDomainCount(),
                CurvatureDomainFx.lastBatchedWellCount(),
                CurvatureDomainFx.lastFunnelCount(),
                CurvatureDomainFx.lastCageCount(),
                CurvatureDomainFx.lastGhostCount(),
                CurvatureCollapseFx.lastWormholeCount(),
                CurvatureCollapseFx.lastOverlapSplits(),
                CurvatureCollapseFx.lastShockwaveCount()
        ));
        lines.add(String.format(
                Locale.ROOT,
                "§7Phase:§d%.2f §7| HandBloom:§b%s §7| Guard:§f%s §7| SkyDeg:%s §7| CldDeg:%s §7| VeilDeg:%s",
                StellarisPhaseState.bladePhase(),
                HandPostPass.INSTANCE.statusTag(),
                cfgSnap.firstPersonGuardRingMode().name(),
                pipe.isSkyDegraded() ? "§eYES" : "§aNO",
                pipe.isCloudDegraded() ? "§eYES" : "§aNO",
                pipe.isVeilDegraded() ? "§eYES" : "§aNO"
        ));
        lines.add(String.format(
                Locale.ROOT,
                "§7CloudSuppress: §f%dt§7 | Silence: §f%dt",
                CloudSuppression.remainingTicks(),
                AudioSilencer.remainingTicks()
        ));
        lines.add(String.format(
                Locale.ROOT,
                "§eTotal (%s): §f%.2f ms §7/ budget %.1f ms",
                timer.isGpuBacked() ? "GL33 TS" : "CPU",
                timer.smoothedTotalMs(),
                spec.frameBudgetMs()
        ));

        Map<GpuTimer.Stage, Float> snap = timer.snapshotSmoothed();
        StringBuilder row1 = new StringBuilder("§8");
        StringBuilder row2 = new StringBuilder("§8");
        int idx = 0;
        for (Map.Entry<GpuTimer.Stage, Float> entry : snap.entrySet()) {
            String seg = String.format(Locale.ROOT, "%s:%.2f  ", entry.getKey().label, entry.getValue());
            if (idx < 10) {
                row1.append(seg);
            } else {
                row2.append(seg);
            }
            idx++;
        }
        lines.add(row1.toString());
        lines.add(row2.toString());
        if (DiagnosticProfiler.isEnabled()) {
            lines.add(DiagnosticProfiler.hudGammaLine());
            lines.add(DiagnosticProfiler.hudVeilLine());
            lines.add(DiagnosticProfiler.hudResidualLine());
        }

        int maxW = 0;
        for (String line : lines) {
            maxW = Math.max(maxW, font.width(line));
        }
        int x = 8;
        int y = 8;
        int pad = 5;
        int lineH = 10;
        int boxW = maxW + pad * 2;
        int boxH = lines.size() * lineH + pad * 2;
        g.fill(x, y, x + boxW, y + boxH, 0xB8030816);
        g.outline(x, y, boxW, boxH, 0xCC1DF5FF);

        int ty = y + pad;
        for (String line : lines) {
            g.text(font, line, x + pad, ty, 0xFFEFFBFF, false);
            ty += lineH;
        }
    }
}
