package QWQ.QingYi.annihilationblade.stellaris.fx.vacuum;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.SkyRenderBudget;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisRippleRequest;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisSkyRequest;
import QWQ.QingYi.annihilationblade.stellaris.engine.capture.StellarisWorldCapture;
import QWQ.QingYi.annihilationblade.stellaris.audio.BlackHoleInteriorAudio;
import QWQ.QingYi.annihilationblade.stellaris.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.pattern.SevenStarPattern;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import QWQ.QingYi.annihilationblade.stellaris.fx.CelestialNebulaDomePass;
import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisCloudHolePass;
/**
 * SA「真空衰变·坍缩」世界捕获、天穹/云洞请求、曲率波纹、黑洞 MRT/场景 Pass 与光学/震屏贡献器（Step 9.2 自 {@link VacuumCollapseFx} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class VacuumCollapseSceneAndOptics {
   private VacuumCollapseSceneAndOptics() {
   }

   @Nullable
   static StellarisWorldCapture.Request worldCaptureRequest(VacuumCollapseFx fx, FxFrame frame, StellarisQuality.Spec quality) {
      float st = fx.storyTick(frame.partialTick);
      float gAlpha = fx.globalAlpha(frame.partialTick);
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2) {
         return null;
      }
      if (fx.isCinematicFullySuppressed() && st < SevenStarPattern.TICK_CAPTURE_PREWARM) {
         return null;
      }
      boolean expired = (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4)
         ? (st >= SevenStarPattern.DEFAULT_DURATION - 4.0F)
         : (st >= SevenStarPattern.TICK_SILENCE_START + 0.5F);
      if (gAlpha <= 0.01F || st < 23.0F || expired) {
         return null;
      }
      float bhR = Math.max(3.0F, fx.currentBlackHoleRadius(Math.min(Math.max(st, 36.0F), SevenStarPattern.TICK_IMPLOSION_START - 1.0F)));
      float capR = Math.min((float)quality.captureRadius(), Math.max(72.0F, bhR * 18.0F));
      return new StellarisWorldCapture.Request(fx.currentBlackHoleCenter(st), capR, quality.captureEntities());
   }

   static void collectSkyRequests(VacuumCollapseFx fx, FxFrame frame, StellarisQuality.Spec quality, StellarisSkyRequest out) {
      VacuumCollapseFx.beginTelemetryFrameIfNeeded();
      float st = fx.storyTick(frame.partialTick);
      fx.recordPrimaryFocusTelemetry(frame.camera, st);
      // 一旦 168t 交接给 VacuumAftermathFx，立即放权天空与云洞由余韵无缝续播（杜绝双次提交）
      if (fx.isCinematicFullySuppressed() || fx.aftermathHandedOff) {
         return;
      }
      float gAlpha = fx.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.004F) {
         return;
      }

      float redrawR = fx.redrawRadius(st);
      float redrawFeather = Math.max(10.0F, fx.zoneRadius * 0.35F);
      float openProg = VacuumCollapseEnvironment.smoothstep(0.0F, 18.0F, st);
      float nightBlend = VacuumCollapseEnvironment.smoothstep(1.2F, 15.5F, st);
      float starReveal = VacuumCollapseEnvironment.smoothstep(3.8F, 20.0F, st);
      float nuc = VacuumCollapseEnvironment.nucleationPulse(st);
      float bhBirthPulse = (st >= 26.0F && st <= 38.0F) ? (float)Math.exp(-Math.pow((st - 29.0F) / 3.4F, 2.0)) : 0.0F;
      float preludePulse = (float)Math.exp(-Math.pow((st - SevenStarPattern.TICK_PRELUDE_PULSE_1) / 5.5F, 2.0)) * 0.35F
         + (float)Math.exp(-Math.pow((st - SevenStarPattern.TICK_PRELUDE_PULSE_2) / 5.5F, 2.0)) * 0.42F
         + (float)Math.exp(-Math.pow((st - SevenStarPattern.TICK_PRELUDE_PULSE_3) / 5.5F, 2.0)) * 0.50F;
      float surge = Mth.clamp(
         0.32F * (1.0F - VacuumCollapseEnvironment.smoothstep(6.0F, 22.0F, st)) + 0.90F * nuc + 0.62F * bhBirthPulse
            + preludePulse + 0.22F * VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_VOLLEY_START - 2.0F, SevenStarPattern.TICK_VOLLEY_START + 12.0F, st),
         0.0F, 1.0F
      );

      for (int i = 0; i < VacuumCollapseFx.STAR_COUNT; i++) {
         float ig = fx.starIgnite(st, i);
         float wp = fx.starWavePulse(st, i);
         fx.starIgniteScratch[i] = Mth.clamp(ig + 0.40F * wp, 0.0F, 1.0F);
      }

      boolean allowOverworldClouds = (fx.environmentKind == VacuumCollapseFx.EnvironmentKind.OVERWORLD_OPEN);
      boolean deepSpaceVoid = (fx.environmentKind == VacuumCollapseFx.EnvironmentKind.END_VOID || fx.environmentKind == VacuumCollapseFx.EnvironmentKind.NETHER_CAVERN);
      boolean cloudPassAllowed = allowOverworldClouds && StellarisPipeline.INSTANCE.cloudHoleAllowed(quality);
      boolean analyticalCloudFallback = allowOverworldClouds && !cloudPassAllowed;

      // 1. 360° 全天立体体积星海穹顶（纯净深空蓝青金白，已修复高空地平线橙黄渗色）
      CelestialNebulaDomePass.FullDomeDesc dome = new CelestialNebulaDomePass.FullDomeDesc(
         fx.currentBlackHoleCenter(st),
         Math.max(140.0F, fx.zoneRadius * 3.2F),
         gAlpha * VacuumCollapseEnvironment.smoothstep(0.0F, 2.5F, st),
         openProg,
         surge,
         fx.seed01,
         nightBlend,
         starReveal,
         redrawR,
         redrawFeather,
         fx.starSkyDirs,
         Arrays.copyOf(fx.starIgniteScratch, VacuumCollapseFx.STAR_COUNT),
         analyticalCloudFallback,
         deepSpaceVoid
      );
      out.submitFullDome(dome, frame.camera, fx.isCancelling());

      // 2. 球壳双尺度 3 八度 Beer-Powder 银边体积云洞（开口半径对齐 64m+ 真实结界尺度）
      if (cloudPassAllowed && st >= 12.5F) {
         float holeOpen = VacuumCollapseEnvironment.smoothstep(13.2F, 36.0F, st);
         float targetHoleR = Math.max(54.0F, fx.zoneRadius * 1.15F);
         float wallOuterR = targetHoleR + Math.max(60.0F, fx.zoneRadius * 1.25F);
         float cloudBaseRelY = fx.cloudBaseRelY();
         float cloudAlpha = gAlpha * VacuumCollapseEnvironment.smoothstep(12.5F, 18.5F, st);
         int lightRgb = VacuumCollapseEnvironment.blendRgb(VacuumCollapseFx.COL_CYAN, VacuumCollapseFx.COL_WHITE, Math.max(nuc, bhBirthPulse) * 0.55F);

         StellarisCloudHolePass.CloudHoleDesc hole = new StellarisCloudHolePass.CloudHoleDesc(
            fx.groundCenter,
            targetHoleR,
            wallOuterR,
            cloudBaseRelY,
            26.0F,
            holeOpen,
            0.88F + 0.32F * Math.max(nuc, bhBirthPulse),
            cloudAlpha,
            fx.currentBlackHoleCenter(st),
            lightRgb,
            1.55F + 1.15F * Math.max(nuc, bhBirthPulse),
            fx.seed01,
            redrawR,
            redrawFeather
         );
         out.submitCloudHole(hole, frame.camera, fx.isCancelling());
      }
   }

   static void collectRippleRequests(VacuumCollapseFx fx, FxFrame frame, StellarisQuality.Spec quality, StellarisRippleRequest out) {
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4 || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2
         || fx.isCancelling() || fx.isCinematicFullySuppressed()) {
         return;
      }
      float st = fx.storyTick(frame.partialTick);
      float gAlpha = fx.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.02F || st < SevenStarPattern.TICK_PLUNGE_IMPACT) {
         return;
      }
      Vec3 core = fx.groundCenter.add(0.0, 3.0, 0.0);

      // 1. A5 116t 黑洞轰然坠地前置引力波脉冲
      if (!fx.plungeRippleInjected && st >= SevenStarPattern.TICK_PLUNGE_IMPACT) {
         fx.plungeRippleInjected = true;
         out.addImpulse(core, 0.068F, 1.38F, 0.25F);
      }
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 12.0F) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / 12.0F, 0.0F, 1.0F);
         float r = Mth.lerp(1.0F - (1.0F - p) * (1.0F - p), 2.5F, fx.zoneRadius * 0.72F);
         out.addAnalyticRing(core, r, (1.0F - p) * 0.72F * gAlpha, p);
      }

      // 2. A6 Beat 2 — 音速重力轰鸣到达瞬间注入 5 波源 GPU 2D Verlet 物理引力波干涉（与次低频轰鸣毫米级对齐！）
      if (fx.soundBoomFired && !fx.climaxRippleInjected) {
         fx.climaxRippleInjected = true;
         out.addImpulse(core, 0.092F, 2.25F, 0.88F);
         double ringR = Math.min(16.0, fx.zoneRadius * 0.28);
         for (int k = 0; k < 4; k++) {
            double ang = k * (Math.PI * 0.5) + fx.seed01 * Math.PI * 2.0;
            out.addImpulse(core.add(Math.cos(ang) * ringR, 0.6, Math.sin(ang) * ringR), 0.058F, 1.20F, 0.35F + k * 0.18F);
         }
      }
      if (fx.soundBoomFired && fx.soundBoomRealAge >= 0.0F) {
         float boomAge = fx.age(frame.partialTick) - fx.soundBoomRealAge;
         if (boomAge >= 0.0F && boomAge <= 26.0F) {
            float fade = 1.0F - Mth.clamp(boomAge / 26.0F, 0.0F, 1.0F);
            out.chromaScale = Math.max(out.chromaScale, 1.0F + 0.38F * fade);
            out.glowScale = Math.max(out.glowScale, 1.0F + 0.26F * fade);
            float p1 = Mth.clamp(boomAge / 22.0F, 0.0F, 1.0F);
            if (p1 < 1.0F) {
               float r1 = Mth.lerp(1.0F - (float)Math.pow(1.0F - p1, 2.2), 3.0F, fx.zoneRadius * 1.18F);
               out.addAnalyticRing(core, r1, (1.0F - p1) * 1.15F * gAlpha, p1);
            }
            float p2 = Mth.clamp((boomAge - 3.5F) / 22.0F, 0.0F, 1.0F);
            if (p2 > 0.0F && p2 < 1.0F) {
               float r2 = Mth.lerp(1.0F - (float)Math.pow(1.0F - p2, 2.0), 2.2F, fx.zoneRadius * 0.90F);
               out.addAnalyticRing(core, r2, (1.0F - p2) * 0.82F * gAlpha, p2);
            }
         }
      }
   }


   static void collectPasses(VacuumCollapseFx fx, FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      VacuumCollapseFx.beginTelemetryFrameIfNeeded();
      fx.advanceContinuousClocks(frame.partialTick);
      float st = fx.storyTick(frame.partialTick);
      fx.recordPrimaryFocusTelemetry(frame.camera, st);
      if (fx.isCinematicFullySuppressed()) {
         return;
      }
      float gAlpha = fx.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.004F) {
         return;
      }

      // ─────────── 1. Stage 3 HEAVY_MRT：巨型天穹史瓦西测地线黑洞（10~14m 级，26.2t~129t） ───────────
      float bhFade = fx.blackHoleFadeEnv(st, gAlpha);
      float bhR = fx.currentBlackHoleRadius(st);
      if (StellarisShaders.blackHoleReady() && bhFade > 0.003F && bhR > 0.08F) {
         Vec3 bhCenter = fx.currentBlackHoleCenter(st);
         // Step 9.8：上报 SA 巨型黑洞事件视界潜入声景距离（与 st_blackhole.fsh 同源）
         BlackHoleInteriorAudio.reportBlackHoleSample(frame.camera.distanceTo(bhCenter), bhR, bhFade);
         StellarisPass.ScreenRect bhRect = StellarisPass.projectSphereRect(frame, bhCenter, bhR * 6.05F);
         if (bhRect == null || !bhRect.empty()) {
            BlackHoleFx.solveBobOffset(frame.viewProjection, fx.bobScratch);
            fx.updateCameraVelocity(frame.camera);
            float camSpeed = fx.smoothCamVel.length();
            float beta = Math.min(0.42F, camSpeed * 0.022F);
            float velX = camSpeed > 1.0E-4F ? (fx.smoothCamVel.x / camSpeed) : 0.0F;
            float velY = camSpeed > 1.0E-4F ? (fx.smoothCamVel.y / camSpeed) : 0.0F;
            float velZ = camSpeed > 1.0E-4F ? (fx.smoothCamVel.z / camSpeed) : 0.0F;

            Vector3f bhRel = frame.rel(bhCenter);
            Vector3f bhAxis = fx.computeBlackHoleAxis(st);
            float birthFlash = (st >= 26.2F && st <= 38.0F) ? (float)Math.exp(-Math.pow((st - 29.8F) / 3.2F, 2.0)) * 0.45F : 0.0F;
            float overloadBoost = (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4) ? 0.0F
               : VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_IMPLOSION_START, st) * 0.72F
                  + VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st) * 0.65F;
            float hawking = (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4)
               ? ((st >= SevenStarPattern.TICK_REDRAW_START) ? (float)Math.exp(-Math.pow((st - (SevenStarPattern.TICK_REDRAW_START + 10.0F)) / 5.5F, 2.0)) * 0.65F : 0.0F)
               : (VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_IMPLOSION_START, st) * 0.55F
                  + VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st) * 0.45F);
            float nominalEnergy = 1.48F + birthFlash + overloadBoost;
            float jetCollapse = (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4) ? 1.0F
               : (1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st));
            float jetStr = 1.15F * VacuumCollapseEnvironment.smoothstep(28.0F, 36.0F, st) * (1.0F + 0.35F * VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_IMPLOSION_START, st)) * jetCollapse;

            final float bx = bhRel.x, by = bhRel.y, bz = bhRel.z, br = bhR;
            final float ax = bhAxis.x, ay = bhAxis.y, az = bhAxis.z;
            final float bobX = fx.bobScratch.x, bobY = fx.bobScratch.y, bobZ = fx.bobScratch.z;

            out.add(StellarisPass.heavyMrt(
               () -> StellarisShaders.blackHole,
               shader -> {
                  shader.safeGetUniform("BhSphere").set(bx, by, bz, br);
                  shader.safeGetUniform("BhAxis").set(ax, ay, az, 1.08F);
                  shader.safeGetUniform("BhParams").set(nominalEnergy, bhFade, jetStr, hawking);
                  shader.safeGetUniform("BobOffset").set(bobX, bobY, bobZ, 1.0F);
                  shader.safeGetUniform("CamVel").set(velX, velY, velZ, beta);
               },
               null,
               bhRect
            ));
            VacuumCollapseFx.lastBlackHoleActive = true;
         }
      }

      // 168t 交接后地表与焦痕全权由 VacuumAftermathFx 接管（避免双重叠加）
      if (fx.aftermathHandedOff) {
         return;
      }

      // ─────────── 2. Stage 4 SCENE：清爽深空星图大地 × A2 球面折射 × A5c 针尖奇点 × A6 冷黑曜焦痕 ───────────
      int seq = StellarisManager.renderFrameSeq();
      if (seq != VacuumCollapseFx.lastDomainFrameSeq) {
         VacuumCollapseFx.lastDomainFrameSeq = seq;
         VacuumCollapseFx.domainSubmittedThisFrame = 0;
      }
      if (VacuumCollapseFx.domainSubmittedThisFrame >= VacuumCollapseFx.MAX_DOMAIN_PASSES_PER_FRAME) {
         return;
      }
      VacuumCollapseFx.domainSubmittedThisFrame++;

      float redrawR = fx.redrawRadius(st);
      float redrawFeather = Math.max(8.0F, fx.zoneRadius * 0.28F);
      float redrawA = fx.redrawAlpha(st);
      float bladePhase = StellarisPhaseState.bladePhase();
      float nuc = VacuumCollapseEnvironment.nucleationPulse(st);

      if (StellarisShaders.vacuumDomainReady()) {
         float etchProg = VacuumCollapseEnvironment.smoothstep(0.0F, 22.0F, st);
         float etchRadius = Mth.lerp(1.0F - (float)Math.pow(1.0F - etchProg, 1.85), 2.0F, fx.zoneRadius * 1.06F);
         float bRad = (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4 || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A5A7 || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH)
            ? (fx.zoneRadius * 1.15F)
            : fx.bubbleRadius(st);
         float etchImplode = (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4) ? 1.0F
            : (1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START + 1.0F, st));
         float etchAlpha = VacuumCollapseEnvironment.smoothstep(0.5F, 5.5F, st)
            * (1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_REDRAW_START + 6.0F, SevenStarPattern.DEFAULT_DURATION, st))
            * etchImplode;
         // 星图大地在 A2~A6 保持清爽低噪，于清算至交接期缓慢淡降至 0.68，与 VacuumAftermathFx 无缝对齐！
         float bpPostFade = (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_FINAL_RECKONING)
            ? Mth.lerp(VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, SevenStarPattern.TICK_AFTERMATH_HANDOFF, st), 0.90F, 0.68F)
            : 0.90F;
         float blueprintStr = VacuumCollapseEnvironment.smoothstep(13.0F, 32.0F, st) * bpPostFade;
         float refractStr = fx.bubbleAlpha(st, 1.0F) * (0.86F + 0.14F * nuc);

         float singStr = fx.pinpointSingularityStrength(st);
         Vec3 lightWorld;
         if (st < 16.0F) {
            lightWorld = fx.armillaryWorldPos(st);
         } else if (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_IMPLOSION_START) {
            lightWorld = fx.groundCenter.add(0.0, 3.0, 0.0);
         } else {
            lightWorld = fx.currentBlackHoleCenter(st);
         }
         Vector3f centerRel = frame.rel(fx.groundCenter);
         Vector3f lightRel = frame.rel(lightWorld);
         float climaxLight = (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_FINAL_RECKONING)
            ? (float)Math.exp(-(st - SevenStarPattern.TICK_FINAL_RECKONING) * 0.14F) * 1.45F : 0.0F;
         float silenceLightCut = (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_SILENCE_START && st < SevenStarPattern.TICK_FINAL_RECKONING) ? 0.22F : 1.0F;
         float lightIntensity = (0.72F + 0.60F * nuc + 0.30F * VacuumCollapseEnvironment.smoothstep(26.0F, 40.0F, st) + climaxLight) * silenceLightCut * gAlpha;

         float scorchReveal = 0.0F;
         float scorchCool = 0.0F;
         float scorchAlpha = 0.0F;
         float craterMouthR = Math.max(1.5F, fx.craterMouthRadius() * fx.craterOpenScale(st));
         if (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2 && st >= SevenStarPattern.TICK_PLUNGE_IMPACT) {
            float plungeProg = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_PLUNGE_IMPACT + 7.5F, st);
            float climaxProg = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, SevenStarPattern.TICK_FINAL_RECKONING + 6.0F, st);
            scorchReveal = Mth.lerp(climaxProg, plungeProg * 0.62F, 1.0F);
            scorchCool = (st >= SevenStarPattern.TICK_FINAL_RECKONING)
               ? Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 112.0F, 0.0F, 0.30F)
               : 0.08F;
            scorchAlpha = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_PLUNGE_IMPACT + 2.5F, st)
               * Mth.lerp(climaxProg, 0.85F, 1.0F)
               * (fx.usesFallbackRedraw() ? (1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.DEFAULT_DURATION - 6.0F, SevenStarPattern.DEFAULT_DURATION, st)) : 1.0F);
         }

         float camModX = VacuumCollapseEnvironment.positiveMod64(frame.camera.x);
         float camModY = VacuumCollapseEnvironment.positiveMod64(frame.camera.y);
         float camModZ = VacuumCollapseEnvironment.positiveMod64(frame.camera.z);

         for (int i = 0; i < VacuumCollapseFx.STAR_COUNT; i++) {
            float ig = fx.starIgnite(st, i);
            float wp = fx.starWavePulse(st, i);
            Vector3f aRel = frame.rel(fx.starGroundPos[i]);
            int o = i * 4;
            fx.anchorPosScratch[o] = aRel.x;
            fx.anchorPosScratch[o + 1] = aRel.y;
            fx.anchorPosScratch[o + 2] = aRel.z;
            fx.anchorPosScratch[o + 3] = ig;
            fx.anchorDataScratch[o] = 0.0F;
            fx.anchorDataScratch[o + 1] = 2.0F;
            fx.anchorDataScratch[o + 2] = wp;
            fx.anchorDataScratch[o + 3] = 0.0F;
         }

         final float fZoneR = fx.zoneRadius;
         final float fAlpha = gAlpha;
         final float fEtchR = etchRadius;
         final float fBubbleR = bRad;
         final float fPhase = bladePhase;
         final float fEtchA = etchAlpha;
         final float fBlue = blueprintStr;
         final float fRefract = refractStr;
         final float fSeed = fx.seed01;
         final float fClock = fx.etchClock;
         final float fScorchRev = scorchReveal;
         final float fScorchCool = scorchCool;
         final float fCraterR = craterMouthR;
         final float fScorchA = scorchAlpha;
         final float fSingStr = singStr;
         final float[] posCopy = Arrays.copyOf(fx.anchorPosScratch, fx.anchorPosScratch.length);
         final float[] dataCopy = Arrays.copyOf(fx.anchorDataScratch, fx.anchorDataScratch.length);

         out.add(StellarisPass.scene(
            () -> StellarisShaders.vacuumDomain,
            shader -> {
               shader.safeGetUniform("VacCenterRad").set(centerRel.x, centerRel.y, centerRel.z, fZoneR);
               shader.safeGetUniform("VacMeta").set(fAlpha, fEtchR, fBubbleR, fPhase);
               shader.safeGetUniform("VacTimeline").set(fEtchA, fBlue, fRefract, fSeed);
               shader.safeGetUniform("VacLight").set(lightRel.x, lightRel.y, lightRel.z, lightIntensity);
               shader.safeGetUniform("VacCamFrac").set(camModX, camModY, camModZ, fClock);
               shader.safeGetUniform("AftermathMeta").set(fScorchRev, fScorchCool, fCraterR, fScorchA);
               shader.safeGetUniform("RedrawMeta").set(redrawR, redrawFeather, redrawA, fSingStr);
            },
            programId -> {
               StellarisPipeline.uploadVec4Array(programId, "StarAnchorPos", posCopy);
               StellarisPipeline.uploadVec4Array(programId, "StarAnchorData", dataCopy);
            }
         ));
      }

      // ─────────── 3. Stage 4 SCENE：低密度纯净深空蓝青边界极光 ───────────
      float auroraInfall = fx.auroraInfallProgress(st);
      float auroraEndFade = (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4) ? 1.0F
         : (1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_IMPLOSION_START + 1.5F, SevenStarPattern.TICK_SILENCE_START + 0.5F, st));
      float auroraAlpha = (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2) ? 0.0F
         : (VacuumCollapseEnvironment.smoothstep(24.0F, 37.5F, st) * auroraEndFade * gAlpha);
      if (StellarisShaders.vacuumAuroraReady() && auroraAlpha > 0.004F && quality.auroraLayers() > 0) {
         Vector3f aCenterRel = frame.rel(fx.groundCenter);
         float auroraBudget = SkyRenderBudget.current().auroraLayerScale();
         int canopyLayers = (quality.preset() == ModConfig.StellarisQualityPreset.BALANCED || fx.enclosedSpace)
            ? 0 : Math.max(12, Math.min(20, Math.round(quality.auroraLayers() * 0.72F * auroraBudget)));
         float bhRelY = (float)(fx.currentBlackHoleCenter(st).y - fx.groundCenter.y);
         float curtainBaseY = fx.enclosedSpace ? 1.8F : 6.0F;
         float curtainH = fx.enclosedSpace ? Math.max(4.0F, Math.min(34.0F, fx.ceilingClearance * 0.78F)) : 56.0F;

         final float fAurAlpha = auroraAlpha;
         final float fAurPhase = bladePhase;
         final float fCanopy = (float)canopyLayers;
         final float fZoneR = fx.zoneRadius;
         final float fSeed = fx.seed01;
         final float fInfall = auroraInfall;

         out.add(StellarisPass.scene(
            () -> StellarisShaders.vacuumAurora,
            shader -> {
               shader.safeGetUniform("AuroraCenterRad").set(aCenterRel.x, aCenterRel.y, aCenterRel.z, fZoneR);
               shader.safeGetUniform("AuroraParams").set(fAurAlpha, fAurPhase, fCanopy, fSeed);
               shader.safeGetUniform("AuroraInfall").set(fInfall, bhRelY, curtainBaseY, curtainH);
               shader.safeGetUniform("RedrawMeta").set(redrawR, redrawFeather, redrawA, 0.0F);
            },
            null
         ));
         VacuumCollapseFx.lastAuroraActive = true;
      }
   }


   static void contributeOptics(VacuumCollapseFx fx, FxFrame frame, StellarisOpticsState optics) {
      VacuumCollapseFx.beginTelemetryFrameIfNeeded();
      float st = fx.storyTick(frame.partialTick);
      fx.recordPrimaryFocusTelemetry(frame.camera, st);
      float gAlpha = fx.globalAlpha(frame.partialTick) * (1.0F - fx.cinematicSuppression);
      if (gAlpha <= 0.005F) {
         return;
      }
      boolean isCaster = fx.isLocalCaster();
      float prox = fx.spectatorProximity(frame.camera);
      float spectatorGentle = isCaster ? 1.0F : (prox * 0.42F);
      float spectatorEnv = isCaster ? 1.0F : Math.max(0.22F, prox);
      float nuc = VacuumCollapseEnvironment.nucleationPulse(st);
      float bhBirthPulse = (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2 && st >= 26.5F && st <= 37.0F)
         ? (float)Math.exp(-Math.pow((st - 29.5F) / 3.0F, 2.0)) : 0.0F;
      float redrawFade = fx.usesFallbackRedraw()
         ? (1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.TICK_REDRAW_START + 22.0F, st))
         : (fx.aftermathHandedOff ? (1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_AFTERMATH_HANDOFF, SevenStarPattern.TICK_AFTERMATH_HANDOFF + 12.0F, st)) : 1.0F);
      boolean allowClimax = fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2;
      Vec3 groundCore = fx.groundCenter.add(0.0, 3.0, 0.0);

      float spearImpactPulse = 0.0F;
      if (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A5A7 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH) {
         for (int w = 0; w < VacuumCollapseFx.VOLLEY_WAVES; w++) {
            float dt = st - (SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP);
            if (dt >= -0.3F && dt <= 3.2F) {
               float p = (dt < 0.0F) ? VacuumCollapseEnvironment.smoothstep(-0.3F, 0.0F, dt) : (1.0F - VacuumCollapseEnvironment.smoothstep(0.0F, 3.2F, dt));
               spearImpactPulse = Math.max(spearImpactPulse, p);
            }
         }
      }

      float plungeImpactPulse = (allowClimax && st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 7.0F)
         ? (float)Math.exp(-(st - SevenStarPattern.TICK_PLUNGE_IMPACT) * 0.42F) : 0.0F;
      float singStr = allowClimax ? fx.pinpointSingularityStrength(st) : 0.0F;
      float rawDarkVeil = allowClimax ? fx.selectiveDarkVeilStrength(st, gAlpha) : 0.0F;
      float darkVeil = isCaster ? rawDarkVeil : Math.min(0.55F, rawDarkVeil * prox);
      VacuumCollapseFx.lastDarkVeil = Math.max(VacuumCollapseFx.lastDarkVeil, darkVeil);
      if (darkVeil > 0.003F) {
         optics.addSelectiveDarkVeil(darkVeil);
      }

      // A5c 5t 绝对死寂拍叠加冷冽退饱和（desaturate = 0.52），让 134t 爆彩反差直冲天灵盖
      if (allowClimax && st >= SevenStarPattern.TICK_SILENCE_START && st < SevenStarPattern.TICK_FINAL_RECKONING) {
         float silDesat = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_SILENCE_START, SevenStarPattern.TICK_SILENCE_START + 1.2F, st) * 0.52F;
         optics.addDesaturate(silDesat * gAlpha * (isCaster ? 1.0F : prox * 0.65F));
      }

      float climaxAge = allowClimax ? (st - SevenStarPattern.TICK_FINAL_RECKONING) : -1.0F;
      float climaxPulse = (climaxAge >= 0.0F && climaxAge <= 28.0F) ? (float)Math.exp(-climaxAge * 0.14F) : 0.0F;

      // 音速轰鸣拍包络（独立于 134t 光爆拍，按物理距离精准延后驱动色散与推焦！）
      float boomPulse = 0.0F;
      if (fx.soundBoomFired && fx.soundBoomRealAge >= 0.0F) {
         float bAge = fx.age(frame.partialTick) - fx.soundBoomRealAge;
         if (bAge >= 0.0F && bAge <= 22.0F) {
            boomPulse = (float)Math.exp(-bAge * 0.18F);
         }
      }

      // 1. 基准 1.0 防过曝自动曝光与克制泛光倍率
      float aeWeight = (0.58F + 0.34F * climaxPulse) * gAlpha * redrawFade * spectatorEnv;
      if (aeWeight > 0.01F) {
         optics.enableAutoExposure(aeWeight, 0.46F, 0.34F, 0.56F);
      }
      float bloomBoost = (0.10F + 0.24F * nuc + 0.22F * bhBirthPulse + 0.12F * spearImpactPulse + 0.38F * plungeImpactPulse + 0.62F * climaxPulse) * redrawFade * spectatorEnv;
      optics.addBloomMultiplier(1.0F + bloomBoost);

      // 2. 纯正冰青×星白径向体积光（God Rays）：A6 启用双光源（爆心 + 冲天巨柱中段），赋予整根巨柱神圣穿透耶稣光！
      int godRgb = VacuumCollapseEnvironment.blendRgb(VacuumCollapseFx.COL_CYAN, VacuumCollapseFx.COL_WHITE, Math.max(nuc, climaxPulse) * 0.65F);
      Vec3 lightFocus = st < 16.0F ? fx.armillaryWorldPos(st) : (st >= SevenStarPattern.TICK_IMPLOSION_START && allowClimax ? groundCore : fx.currentBlackHoleCenter(st));
      float godStr = (0.38F + 0.30F * nuc + 0.36F * bhBirthPulse + 0.52F * plungeImpactPulse + 1.48F * climaxPulse)
         * (1.0F - darkVeil * 0.78F) * gAlpha * redrawFade * spectatorEnv;
      if (godStr > 0.02F) {
         optics.addGodRaySource(frame, lightFocus, godStr, 0.968F, godRgb);
      }
      if (allowClimax && climaxAge >= 0.0F && climaxAge <= 32.0F) {
         float jetEnv = fx.climaxJetEnvelope(climaxAge, gAlpha);
         float pillarGod = jetEnv * 1.15F * spectatorEnv;
         if (pillarGod > 0.03F) {
            float midY = Math.min(fx.climaxJetCurrentHeight(climaxAge) * 0.42F, fx.enclosedSpace ? fx.ceilingClearance * 0.55F : 48.0F);
            optics.addGodRaySource(frame, fx.groundCenter.add(0.0, Math.max(6.0, midY), 0.0), pillarGod, 0.965F, VacuumCollapseEnvironment.blendRgb(VacuumCollapseFx.COL_CYAN, VacuumCollapseFx.COL_WHITE, 0.58F));
         }
      }

      // 3. 电影水平变形星芒（纯正冰青/星白）+ 音速轰鸣拍驱动强冰青色散
      float streakPeak = Math.max(
         Math.max(1.20F * nuc, Math.max(0.92F * bhBirthPulse, 0.52F * spearImpactPulse)),
         Math.max(1.30F * plungeImpactPulse, Math.max(1.55F * singStr, 2.00F * climaxPulse))
      );
      if (streakPeak > 0.03F) {
         int streakRgb = (singStr > 0.35F || climaxPulse > 0.20F) ? VacuumCollapseEnvironment.blendRgb(VacuumCollapseFx.COL_CYAN, VacuumCollapseFx.COL_WHITE, 0.72F) : VacuumCollapseEnvironment.blendRgb(VacuumCollapseFx.COL_SAPPHIRE, VacuumCollapseFx.COL_CYAN, 0.65F);
         float streakThresh = (singStr > 0.35F || climaxPulse > 0.20F) ? 1.05F : 1.40F;
         optics.addAnamorphicStreak(streakPeak * gAlpha * spectatorEnv, streakThresh, streakRgb);
      }
      float aberr = (0.20F * nuc + 0.15F * bhBirthPulse + 0.06F * spearImpactPulse + 0.36F * plungeImpactPulse + 0.55F * climaxPulse + 0.98F * boomPulse) * gAlpha * spectatorGentle;
      if (aberr > 0.01F) {
         optics.addAberration(aberr);
      }

      // 4. A6 Beat 1 (134.0t 抹除光爆拍)：DE 风格爆心放射耀斑单波极速冲顶→宏大丝滑退潮 + 施法者冲击帧
      if (!fx.isCancelling() && allowClimax && climaxAge >= 0.0F) {
         float curRealAge = fx.age(frame.partialTick);
         if (fx.climaxRealAgeStart < 0.0F) {
            fx.climaxRealAgeStart = curRealAge;
         }
         float realClimaxTicks = Math.max(0.0F, curRealAge - fx.climaxRealAgeStart);
         float elapsedSec = realClimaxTicks * 0.05F;
         if (isCaster) {
            if (elapsedSec <= 0.68F) {
               float impEnv = 1.0F - VacuumCollapseEnvironment.smoothstep(0.42F, 0.68F, elapsedSec);
               optics.requestImpactFrame(ImpactFrameSequencer.Preset.VACUUM_CLIMAX, elapsedSec, impEnv * gAlpha);
            }
         }
         // DE explosion_flash 单波抹除曲线：0~2.2t 极速白炽冲顶淹没视野 → 2.2~16.0t 宏大丝滑退潮（严守单波零高频闪变！）
         if (realClimaxTicks <= 16.5F && spectatorGentle > 0.01F) {
            float flareEnv;
            if (realClimaxTicks < 2.2F) {
               float rise = VacuumCollapseEnvironment.smoothstep(0.0F, 2.2F, realClimaxTicks);
               flareEnv = 0.45F + 0.55F * rise;
            } else {
               float retreat = Mth.clamp((realClimaxTicks - 2.2F) / 14.3F, 0.0F, 1.0F);
               flareEnv = (float)Math.pow(1.0F - retreat, 1.75);
            }
            float flareStrength = flareEnv * 0.94F * gAlpha * (isCaster ? 1.0F : Math.min(0.68F, spectatorGentle * 1.45F));
            optics.addErasureFlare(frame, groundCore, flareStrength);
            if (realClimaxTicks <= 7.5F) {
               float flashEnv = (1.0F - VacuumCollapseEnvironment.smoothstep(0.0F, 7.5F, realClimaxTicks)) * 0.78F * gAlpha * spectatorGentle;
               optics.addFlash(0xECF9FF, flashEnv);
            }
         }
         // Beat 2 音速到达时叠加径向推焦与强力 FOV 扩张冲击！
         if (boomPulse > 0.04F && spectatorGentle > 0.01F) {
            optics.addZoomBlur(frame, groundCore, 0.88F * boomPulse * gAlpha * spectatorGentle);
            optics.addFovKick(0.165F * boomPulse * gAlpha * spectatorGentle);
         }
      } else if (!fx.isCancelling() && allowClimax && st >= SevenStarPattern.TICK_IMPLOSION_START && st < SevenStarPattern.TICK_FINAL_RECKONING) {
         if (spectatorGentle > 0.01F) {
            float pullIn = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st);
            optics.addFovKick(-0.120F * pullIn * gAlpha * spectatorGentle);
            if (st < SevenStarPattern.TICK_SILENCE_START) {
               optics.addZoomBlur(frame, groundCore, 0.34F * pullIn * gAlpha * spectatorGentle);
            }
         }
      } else if (!fx.isCancelling() && plungeImpactPulse > 0.05F && spectatorGentle > 0.01F) {
         optics.addFovKick(0.088F * plungeImpactPulse * gAlpha * spectatorGentle);
         optics.addZoomBlur(frame, groundCore, 0.38F * plungeImpactPulse * gAlpha * spectatorGentle);
         optics.addErasureFlare(frame, groundCore, 0.32F * plungeImpactPulse * gAlpha * spectatorGentle);
      } else if (!fx.isCancelling() && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A5A7 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH
         && st >= 11.5F && st <= 21.0F && spectatorGentle > 0.01F) {
         float pull = VacuumCollapseEnvironment.smoothstep(11.5F, 14.0F, st) * (1.0F - VacuumCollapseEnvironment.smoothstep(14.0F, 15.2F, st));
         float push = VacuumCollapseEnvironment.smoothstep(14.0F, 15.3F, st) * (1.0F - VacuumCollapseEnvironment.smoothstep(15.5F, 20.5F, st));
         optics.addFovKick((-0.038F * pull + 0.055F * push) * gAlpha * spectatorGentle);
      } else if (!fx.isCancelling() && bhBirthPulse > 0.05F && spectatorGentle > 0.01F) {
         optics.addFovKick(0.036F * bhBirthPulse * gAlpha * spectatorGentle);
      }

      // 5. 极夜压暗与暗靛暗角（交接至 VacuumAftermathFx 后平滑交棒）
      float nightEnv = VacuumCollapseEnvironment.smoothstep(2.0F, 16.0F, st) * redrawFade * gAlpha * (isCaster ? 1.0F : prox);
      optics.addWorldDimming((0.18F + 0.08F * VacuumCollapseEnvironment.smoothstep(26.0F, 40.0F, st)) * nightEnv);
      optics.addVignette(0x03081A, Math.max(0.22F * nightEnv, 0.56F * darkVeil));
   }

   static float shake(VacuumCollapseFx fx, FxFrame frame) {
      if (fx.isCinematicFullySuppressed() || fx.isCancelling()) {
         return 0.0F;
      }
      float st = fx.storyTick(frame.partialTick);
      float gAlpha = fx.globalAlpha(frame.partialTick) * (1.0F - fx.cinematicSuppression);
      if (gAlpha <= 0.01F) {
         return 0.0F;
      }
      double camDist = frame.camera.distanceTo(fx.groundCenter);
      // 远景旁观者即便在 220m 外，于音速到达瞬间依然能感受到低沉的大地远震！
      float boomDistScale = fx.isLocalCaster()
         ? 1.0F
         : (float)Mth.clamp(1.0 / (1.0 + camDist / 95.0), 0.14, 0.72) * (1.0F - VacuumCollapseEnvironment.smoothstep(260.0F, 340.0F, (float)camDist));
      float nearScale = fx.isLocalCaster() ? 1.0F : (fx.spectatorProximity(frame.camera) * 0.55F);

      boolean allowClimax = fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2;
      // 129~134t 5t 绝对死寂拍：绝对零震屏！
      if (allowClimax && st >= SevenStarPattern.TICK_SILENCE_START && st < SevenStarPattern.TICK_FINAL_RECKONING) {
         return 0.0F;
      }

      boolean playIntro = fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A5A7 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH;
      float tearShake = playIntro ? ((1.0F - VacuumCollapseEnvironment.smoothstep(0.0F, 7.5F, st)) * 0.22F) : 0.0F;
      float burstShake = playIntro ? (VacuumCollapseEnvironment.smoothstep(13.6F, 14.6F, st) * (1.0F - VacuumCollapseEnvironment.smoothstep(14.8F, 21.5F, st)) * 0.30F) : 0.0F;
      float bhBirthShake = (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A5A7 || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2 || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH)
         ? 0.0F : (VacuumCollapseEnvironment.smoothstep(26.8F, 28.4F, st) * (1.0F - VacuumCollapseEnvironment.smoothstep(29.0F, 35.0F, st)) * 0.32F);

      float volleyShake = 0.0F;
      if (playIntro || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4) {
         for (int w = 0; w < VacuumCollapseFx.VOLLEY_WAVES; w++) {
            float dt = st - (SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP);
            if (dt >= 0.0F && dt <= 3.0F) {
               volleyShake = Math.max(volleyShake, (1.0F - VacuumCollapseEnvironment.smoothstep(0.0F, 3.0F, dt)) * 0.22F);
            }
         }
      }

      float plungeShake = 0.0F;
      float climaxBoomShake = 0.0F;
      if (allowClimax) {
         if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_SILENCE_START) {
            float dtP = st - SevenStarPattern.TICK_PLUNGE_IMPACT;
            float baseP = (float)Math.exp(-dtP * 0.24F) * 0.82F;
            float rumble = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START - 0.8F, st) * 0.28F;
            plungeShake = Math.max(baseP, rumble);
         }
         // Step 7.5 地震弹音速主震：精准在 soundBoomFired 瞬间爆发 trauma² 强震（光爆瞬间保持极克制微颤，突出先见光后闻雷震撼！）
         if (fx.soundBoomFired && fx.soundBoomRealAge >= 0.0F) {
            float dtB = fx.age(frame.partialTick) - fx.soundBoomRealAge;
            if (dtB >= 0.0F && dtB <= 26.0F) {
               float decay = 1.0F - Mth.clamp(dtB / 26.0F, 0.0F, 1.0F);
               climaxBoomShake = decay * decay * 1.00F * boomDistScale;
            }
         } else if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= SevenStarPattern.TICK_FINAL_RECKONING + 4.0F) {
            climaxBoomShake = 0.14F * nearScale;
         }
      }

      float preClimax = Math.max(Math.max(tearShake, burstShake), Math.max(bhBirthShake, Math.max(volleyShake, plungeShake))) * nearScale;
      return Math.max(preClimax, climaxBoomShake) * gAlpha;
   }
}
