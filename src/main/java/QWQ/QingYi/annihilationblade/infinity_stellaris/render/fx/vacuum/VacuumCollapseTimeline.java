package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.vacuum;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.infinity_stellaris.pattern.SevenStarPattern;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * SA「真空衰变·坍缩」剧本时间轴曲线、天穹黑洞包络、冲天巨柱几何函数与星矢/时钟积分求值器（Step 9.2 自 {@link VacuumCollapseFx} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class VacuumCollapseTimeline {
   private VacuumCollapseTimeline() {
   }

   static float storyTick(VacuumCollapseFx fx, float partialTick) {
      if (fx.isCancelling() && fx.cancelFrozenStoryTick >= 0.0F) {
         return fx.cancelFrozenStoryTick;
      }
      float t = Math.max(0.0F, fx.age(partialTick));
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.LIVE) {
         return t;
      }
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH) {
         if (t <= 14.0F) {
            return (SevenStarPattern.TICK_IMPLOSION_START - 2.0F) + (t / 14.0F) * 7.0F;
         }
         if (t <= 24.0F) {
            return SevenStarPattern.TICK_SILENCE_START + ((t - 14.0F) / 10.0F) * (SevenStarPattern.TICK_FINAL_RECKONING - SevenStarPattern.TICK_SILENCE_START);
         }
         if (t <= 72.0F) {
            return SevenStarPattern.TICK_FINAL_RECKONING + ((t - 24.0F) / 48.0F) * (SevenStarPattern.TICK_AFTERMATH_HANDOFF - SevenStarPattern.TICK_FINAL_RECKONING);
         }
         return SevenStarPattern.TICK_AFTERMATH_HANDOFF
            + Mth.clamp((t - 72.0F) / 14.0F, 0.0F, 1.0F) * (SevenStarPattern.DEFAULT_DURATION - SevenStarPattern.TICK_AFTERMATH_HANDOFF);
      }
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2) {
         if (t <= 136.0F) {
            return (t / 136.0F) * (SevenStarPattern.TICK_A2_END - 2.0F);
         }
         float tail = Mth.clamp((t - 136.0F) / 44.0F, 0.0F, 1.0F);
         return SevenStarPattern.TICK_REDRAW_START + tail * (SevenStarPattern.DEFAULT_DURATION - SevenStarPattern.TICK_REDRAW_START);
      }
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A5A7) {
         if (t <= 14.0F) {
            return (SevenStarPattern.TICK_PLUNGE_START - 6.0F) + (t / 14.0F) * 6.0F;
         }
         if (t <= 216.0F) {
            return SevenStarPattern.TICK_PLUNGE_START + ((t - 14.0F) / 202.0F) * (SevenStarPattern.TICK_REDRAW_START - SevenStarPattern.TICK_PLUNGE_START);
         }
         float tail = Mth.clamp((t - 216.0F) / 44.0F, 0.0F, 1.0F);
         return SevenStarPattern.TICK_REDRAW_START + tail * (SevenStarPattern.DEFAULT_DURATION - SevenStarPattern.TICK_REDRAW_START);
      }
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4) {
         if (t <= 28.0F) {
            return (SevenStarPattern.TICK_GRAVITY_LIFT - 1.0F) + (t / 28.0F) * (SevenStarPattern.TICK_VOLLEY_START - SevenStarPattern.TICK_GRAVITY_LIFT);
         }
         if (t <= 208.0F) {
            return (SevenStarPattern.TICK_VOLLEY_START - 2.0F) + ((t - 28.0F) / 180.0F) * (SevenStarPattern.TICK_PLUNGE_IMPACT - SevenStarPattern.TICK_VOLLEY_START + 2.0F);
         }
         float tail = Mth.clamp((t - 208.0F) / 32.0F, 0.0F, 1.0F);
         return SevenStarPattern.TICK_REDRAW_START + tail * (SevenStarPattern.DEFAULT_DURATION - SevenStarPattern.TICK_REDRAW_START);
      }
      // SLOW_FULL (460t：涵盖 A1~A3 蓄能、14 波齐射与 A5~A7 慢赏大片)
      if (t <= 64.0F) {
         return (t / 64.0F) * SevenStarPattern.TICK_A2_END;
      }
      if (t <= 144.0F) {
         return SevenStarPattern.TICK_A2_END + ((t - 64.0F) / 80.0F) * (SevenStarPattern.TICK_VOLLEY_START - SevenStarPattern.TICK_A2_END);
      }
      if (t <= 280.0F) {
         return SevenStarPattern.TICK_VOLLEY_START + ((t - 144.0F) / 136.0F) * (SevenStarPattern.TICK_PLUNGE_START - SevenStarPattern.TICK_VOLLEY_START);
      }
      if (t <= 416.0F) {
         return SevenStarPattern.TICK_PLUNGE_START + ((t - 280.0F) / 136.0F) * (SevenStarPattern.TICK_REDRAW_START - SevenStarPattern.TICK_PLUNGE_START);
      }
      float tail = Mth.clamp((t - 416.0F) / 44.0F, 0.0F, 1.0F);
      return SevenStarPattern.TICK_REDRAW_START + tail * (SevenStarPattern.DEFAULT_DURATION - SevenStarPattern.TICK_REDRAW_START);
   }

   static Vec3 currentBlackHoleCenter(VacuumCollapseFx fx, float st) {
      double bob = Math.sin(fx.etchClock * 1.25 + fx.seed01 * 6.283) * (fx.enclosedSpace ? 0.16 : 0.42);
      Vec3 zenith = new Vec3(fx.zenithSingularity.x, fx.zenithSingularity.y + bob, fx.zenithSingularity.z);
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4
         || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2
         || st <= SevenStarPattern.TICK_PLUNGE_START) {
         return zenith;
      }
      double groundCoreH = fx.enclosedSpace ? Math.min(2.8, Math.max(1.6, fx.ceilingClearance * 0.36)) : 3.2;
      Vec3 groundCore = fx.groundCenter.add(0.0, groundCoreH, 0.0);
      if (st < SevenStarPattern.TICK_PLUNGE_IMPACT) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_START) / (SevenStarPattern.TICK_PLUNGE_IMPACT - SevenStarPattern.TICK_PLUNGE_START), 0.0F, 1.0F);
         float plungeEase = (float)Math.pow(p, 2.35);
         double swirlAmp = Math.sin(p * Math.PI) * 1.45 * (1.0 - plungeEase);
         double swirlAng = p * Math.PI * 1.5 + fx.seed01 * Math.PI * 2.0;
         return new Vec3(
            Mth.lerp(plungeEase, zenith.x, groundCore.x) + Math.cos(swirlAng) * swirlAmp,
            Mth.lerp(plungeEase, zenith.y, groundCore.y),
            Mth.lerp(plungeEase, zenith.z, groundCore.z) + Math.sin(swirlAng) * swirlAmp
         );
      }
      float tremble = (st < SevenStarPattern.TICK_SILENCE_START)
         ? (0.16F * (1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st)))
         : 0.0F;
      return groundCore.add(
         Math.sin(fx.etchClock * 38.0) * tremble,
         Math.cos(fx.etchClock * 31.0) * tremble * 0.6,
         Math.sin(fx.etchClock * 27.0 + 1.1) * tremble
      );
   }

   static float currentBlackHoleRadius(VacuumCollapseFx fx, float st) {
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2 || st < 26.2F) {
         return 0.0F;
      }
      float baseR = Mth.clamp(fx.zoneRadius * 0.135F * fx.visualScale, 5.5F, 11.2F);
      if (fx.enclosedSpace) {
         baseR = Math.min(baseR, Mth.clamp(fx.safeZenithHeight * 0.25F, 1.25F, 6.2F));
      }
      float birthT = VacuumCollapseEnvironment.smoothstep(26.2F, 37.0F, st);
      float birthEase = 1.0F - (float)Math.pow(1.0F - birthT, 2.6);
      // Step 9.6：过场蓄能期（37~460t）黑洞自 70% 稳步膨胀成长至 100% 巨兽满态，旁观者与跳过者全程观感层层递进
      float preludeGrowth = Mth.lerp(VacuumCollapseEnvironment.smoothstep(37.0F, SevenStarPattern.TICK_VOLLEY_START, st), 0.70F, 1.00F);
      float radius = baseR * (0.06F + 0.94F * birthEase) * preludeGrowth;

      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4) {
         float closeT = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.DEFAULT_DURATION - 4.0F, st);
         return radius * (1.0F - 0.94F * (closeT * closeT * closeT));
      }
      if (st >= SevenStarPattern.TICK_SILENCE_START + 0.35F) {
         return 0.0F;
      }
      float maxMult = !fx.enclosedSpace ? 1.72F : (fx.ceilingClearance < 16.0F ? 1.20F : 1.38F);
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_IMPLOSION_START) {
         float ovT = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / (SevenStarPattern.TICK_IMPLOSION_START - SevenStarPattern.TICK_PLUNGE_IMPACT), 0.0F, 1.0F);
         float ovEase = 1.0F - (float)Math.pow(1.0F - ovT, 2.2);
         return radius * Mth.lerp(ovEase, 1.0F, maxMult);
      }
      if (st >= SevenStarPattern.TICK_IMPLOSION_START) {
         float impT = Mth.clamp((st - SevenStarPattern.TICK_IMPLOSION_START) / (SevenStarPattern.TICK_SILENCE_START - SevenStarPattern.TICK_IMPLOSION_START), 0.0F, 1.0F);
         float impEase = impT * impT * impT;
         return radius * Mth.lerp(impEase, maxMult, 0.045F);
      }
      return radius;
   }

   static float blackHoleFadeEnv(VacuumCollapseFx fx, float st, float gAlpha) {
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2 || st < 26.2F) {
         return 0.0F;
      }
      float fadeIn = VacuumCollapseEnvironment.smoothstep(26.2F, 31.5F, st);
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4) {
         float closeRemain = 1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.DEFAULT_DURATION - 2.0F, st);
         return fadeIn * closeRemain * closeRemain * gAlpha;
      }
      if (st >= SevenStarPattern.TICK_SILENCE_START + 0.35F) {
         return 0.0F;
      }
      float impFade = 1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_SILENCE_START - 1.1F, SevenStarPattern.TICK_SILENCE_START + 0.35F, st);
      return fadeIn * impFade * gAlpha;
   }

   static float pinpointSingularityStrength(VacuumCollapseFx fx, float st) {
      float startTick = SevenStarPattern.TICK_SILENCE_START - 4.0F;
      float endTick = SevenStarPattern.TICK_FINAL_RECKONING + 1.2F;
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4
         || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2
         || st < startTick || st > endTick) {
         return 0.0F;
      }
      float rise = VacuumCollapseEnvironment.smoothstep(startTick, SevenStarPattern.TICK_SILENCE_START, st);
      float drop = 1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, endTick, st);
      return rise * drop;
   }

   static float selectiveDarkVeilStrength(VacuumCollapseFx fx, float st, float gAlpha) {
      float releaseEnd = SevenStarPattern.TICK_FINAL_RECKONING + 7.5F;
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4
         || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2
         || st < SevenStarPattern.TICK_CRITICAL_PINCH || st > releaseEnd + 0.5F) {
         return 0.0F;
      }
      float pre = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_CRITICAL_PINCH, SevenStarPattern.TICK_IMPLOSION_START, st) * 0.28F;
      float imp = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st) * 0.64F;
      float release = 1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, releaseEnd, st);
      return Mth.clamp((pre + imp) * release * gAlpha, 0.0F, 0.94F);
   }

   static float auroraInfallProgress(VacuumCollapseFx fx, float st) {
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4
         || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2
         || st < SevenStarPattern.TICK_CRITICAL_PINCH) {
         return 0.0F;
      }
      return VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_CRITICAL_PINCH, SevenStarPattern.TICK_SILENCE_START, st);
   }

   static boolean isLocalCaster(VacuumCollapseFx fx) {
      if (fx.forceSpectator) {
         return false;
      }
      if (fx.debugShowcase) {
         return true;
      }
      Minecraft mc = Minecraft.getInstance();
      return mc.player != null && mc.player.getId() == fx.casterId;
   }

   static float spectatorProximity(VacuumCollapseFx fx, Vec3 cameraPos) {
      if (isLocalCaster(fx)) {
         return 1.0F;
      }
      double dist = cameraPos.distanceTo(fx.groundCenter);
      double coreR = Math.max(32.0, fx.zoneRadius * 1.10);
      double outerR = Math.max(120.0, fx.zoneRadius * 3.0);
      if (dist <= coreR) {
         return (float)Mth.lerp(dist / coreR, 1.0, 0.58);
      }
      if (dist >= outerR) {
         return 0.0F;
      }
      float t = (float)((dist - coreR) / (outerR - coreR));
      float remain = 1.0F - t;
      return 0.58F * remain * remain * remain;
   }

   static boolean isLocalListenerInSilenceZone(VacuumCollapseFx fx) {
      if (isLocalCaster(fx)) {
         return true;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.player == null) {
         return false;
      }
      double maxDist = Math.max(42.0, fx.zoneRadius * 1.35);
      return mc.player.position().distanceToSqr(fx.groundCenter) <= maxDist * maxDist;
   }

   static Vector3f computeBlackHoleAxis(VacuumCollapseFx fx, float st) {
      float precess = fx.etchClock * 0.22F + fx.seed01 * Mth.TWO_PI;
      return new Vector3f(
         0.26F * Mth.cos(precess),
         0.93F,
         0.24F * Mth.sin(precess)
      ).normalize();
   }

   static void advanceContinuousClocks(VacuumCollapseFx fx, float partialTick) {
      float curAge = fx.age(partialTick);
      if (fx.lastRenderAge < 0.0F) {
         fx.lastRenderAge = curAge;
         return;
      }
      float dtTicks = curAge - fx.lastRenderAge;
      fx.lastRenderAge = curAge;
      if (dtTicks <= 0.0F || dtTicks > 6.0F) {
         return;
      }
      float dtSec = dtTicks * 0.05F;
      float st = storyTick(fx, partialTick);
      float nucPulse = VacuumCollapseEnvironment.nucleationPulse(st);
      fx.orbitalSpinRad += dtSec * (0.52F + 0.65F * nucPulse);
      fx.etchClock += dtSec * (1.0F + 0.42F * nucPulse);
   }

   static void updateCameraVelocity(VacuumCollapseFx fx, Vec3 camPos) {
      long now = System.nanoTime();
      if (fx.prevCamPos != null && fx.prevVelFrameNs != 0L) {
         double dt = (now - fx.prevVelFrameNs) / 1.0E9;
         if (dt > 1.0E-4 && dt < 0.25) {
            float vx = (float)((camPos.x - fx.prevCamPos.x) / dt);
            float vy = (float)((camPos.y - fx.prevCamPos.y) / dt);
            float vz = (float)((camPos.z - fx.prevCamPos.z) / dt);
            float blend = (float)(1.0 - Math.exp(-dt * 9.0));
            fx.smoothCamVel.lerp(new Vector3f(vx, vy, vz), blend);
         } else if (dt >= 0.25) {
            fx.smoothCamVel.set(0.0F, 0.0F, 0.0F);
         }
      }
      fx.prevCamPos = camPos;
      fx.prevVelFrameNs = now;
   }

   static void refreshCasterAnchor(VacuumCollapseFx fx, @Nullable ClientLevel level, float partialTick) {
      if (level == null || fx.casterId < 0) {
         return;
      }
      Entity caster = level.getEntity(fx.casterId);
      if (caster == null || caster.isRemoved()) {
         return;
      }
      double cx = Mth.lerp(partialTick, caster.xo, caster.getX());
      double cy = Mth.lerp(partialTick, caster.yo, caster.getY());
      double cz = Mth.lerp(partialTick, caster.zo, caster.getZ());
      float yawRad = (float)Math.toRadians(Mth.rotLerp(partialTick, caster.yRotO, caster.getYRot()));
      Vec3 back = new Vec3(Math.sin(yawRad), 0.0, -Math.cos(yawRad));
      if (back.lengthSqr() > 1.0E-4) {
         fx.cachedCasterBackDir = back.normalize();
      }
      fx.cachedCasterOrigin = new Vec3(cx, cy + 1.38, cz).add(fx.cachedCasterBackDir.scale(0.54));
   }

   static Vec3 armillaryWorldPos(VacuumCollapseFx fx, float st) {
      if (st >= 24.0F) {
         return currentBlackHoleCenter(fx, st);
      }
      float t = VacuumCollapseEnvironment.smoothstep(0.0F, 16.5F, st);
      float ease = VacuumCollapseEnvironment.quinticEase(t);
      Vec3 start = fx.cachedCasterOrigin;
      Vec3 end = fx.zenithSingularity;
      double x = Mth.lerp(ease, start.x, end.x);
      double y = Mth.lerp(ease, start.y, end.y);
      double z = Mth.lerp(ease, start.z, end.z);
      double spiralAmp = Math.sin(ease * Math.PI) * 1.65;
      double spiralAng = ease * Math.PI * 1.75 + fx.seed01 * Math.PI * 2.0;
      x += Math.cos(spiralAng) * spiralAmp;
      z += Math.sin(spiralAng) * spiralAmp;
      return new Vec3(x, y, z);
   }

   static float bubbleRadius(VacuumCollapseFx fx, float st) {
      if (st < 12.0F) {
         return 0.0F;
      }
      if (st < 14.0F) {
         return Mth.lerp(VacuumCollapseEnvironment.smoothstep(12.0F, 14.0F, st), 0.45F, 1.20F);
      }
      float p = Mth.clamp((st - 14.0F) / 22.0F, 0.0F, 1.0F);
      float curve = 1.0F - (float)Math.pow(1.0F - p, 2.20);
      return Mth.lerp(curve, 1.20F, fx.zoneRadius * 1.15F);
   }

   static float bubbleAlpha(VacuumCollapseFx fx, float st, float gAlpha) {
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4
         || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A5A7
         || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH
         || st < 11.8F || st > 37.5F) {
         return 0.0F;
      }
      float fadeIn = VacuumCollapseEnvironment.smoothstep(11.8F, 14.0F, st);
      float fadeOut = 1.0F - VacuumCollapseEnvironment.smoothstep(28.5F, 36.5F, st);
      return fadeIn * fadeOut * gAlpha;
   }

   static boolean usesFallbackRedraw(VacuumCollapseFx fx) {
      return fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2
         || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4
         || !fx.aftermathConfigured();
   }

   static float redrawRadius(VacuumCollapseFx fx, float st) {
      if (!usesFallbackRedraw(fx) || st < SevenStarPattern.TICK_REDRAW_START) {
         return 0.0F;
      }
      float p = Mth.clamp((st - SevenStarPattern.TICK_REDRAW_START) / 24.0F, 0.0F, 1.0F);
      float ease = p * p * (3.0F - 2.0F * p);
      return ease * Math.max(150.0F, fx.zoneRadius * 2.4F);
   }

   static float redrawAlpha(VacuumCollapseFx fx, float st) {
      if (!usesFallbackRedraw(fx) || st < SevenStarPattern.TICK_REDRAW_START) {
         return 0.0F;
      }
      float p = Mth.clamp((st - SevenStarPattern.TICK_REDRAW_START) / 24.0F, 0.0F, 1.0F);
      return VacuumCollapseEnvironment.smoothstep(0.0F, 0.14F, p) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.84F, 1.0F, p));
   }

   static float starIgnite(float st, int idx) {
      float start = 3.8F + idx * 1.85F;
      return VacuumCollapseEnvironment.smoothstep(start, start + 4.2F, st);
   }

   static float starWavePulse(float st, int idx) {
      float best = 0.0F;
      // Step 9.6 蓄能期（44~186t）：7 座星座锚点顺次周期脉动蓄能，与外太空七星点火遥相呼应
      if (st >= SevenStarPattern.TICK_SPACE_ENTRY && st < SevenStarPattern.TICK_VOLLEY_START) {
         float preludeTick = SevenStarPattern.TICK_SPACE_ENTRY + 8.0F + idx * 18.0F;
         float dp = st - preludeTick;
         if (dp >= -6.0F && dp <= 12.0F) {
            float p = dp < 0.0F
               ? VacuumCollapseEnvironment.smoothstep(-6.0F, 0.0F, dp)
               : (1.0F - VacuumCollapseEnvironment.smoothstep(0.0F, 12.0F, dp));
            best = Math.max(best, p * 0.72F);
         }
      }
      if (st < SevenStarPattern.TICK_VOLLEY_START - 6.0F || st > SevenStarPattern.TICK_VOLLEY_END_EXCLUSIVE + 8.0F) {
         return best;
      }
      for (int round = 0; round < 2; round++) {
         int wave = round * VacuumCollapseFx.STAR_COUNT + idx;
         float peakTick = SevenStarPattern.TICK_VOLLEY_START + wave * SevenStarPattern.TICK_VOLLEY_STEP;
         float dt = st - peakTick;
         if (dt >= -5.5F && dt <= 6.5F) {
            float p = dt < 0.0F
               ? VacuumCollapseEnvironment.smoothstep(-5.5F, 0.0F, dt)
               : (1.0F - VacuumCollapseEnvironment.smoothstep(0.0F, 6.5F, dt));
            best = Math.max(best, p);
         }
      }
      return best;
   }

   static void syncSpearsAndBuild(VacuumCollapseFx fx, FxFrame frame) {
      int seq = EngineManager.renderFrameSeq();
      if (fx.spearsBuiltFrameSeq == seq) {
         return;
      }
      fx.spearsBuiltFrameSeq = seq;
      VacuumCollapseFx.beginTelemetryFrameIfNeeded();
      float st = storyTick(fx, frame.partialTick);
      float gAlpha = fx.globalAlpha(frame.partialTick);
      int activeCount = 0;
      for (int w = 0; w < VacuumCollapseFx.VOLLEY_WAVES; w++) {
         float impactTick = SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP;
         StarSpearMeshBuilder.SpearSnapshot snap = fx.spearSnapshots.get(w);
         snap.relTick = st - impactTick;
         snap.globalAlpha = gAlpha;
         if (StarSpearMeshBuilder.evaluateSnapshot(snap)) {
            activeCount++;
         }
      }
      VacuumCollapseFx.lastActiveSpears += activeCount;
      fx.spearBuilder.ensureBuiltForFrame(seq, frame, fx.spearSnapshots);
   }

   static int effectiveAmbientStrikeBudget(EngineQuality.Spec spec) {
      return switch (spec.preset()) {
         case ULTIMATE -> VacuumCollapseFx.MAX_AMBIENT_STRIKES;
         case CINEMATIC -> 64;
         case BALANCED -> 42;
         default -> 24;
      };
   }

   static float cloudBaseRelY(VacuumCollapseFx fx) {
      return Math.max(54.0F, (float)(fx.zenithSingularity.y - fx.groundCenter.y) + 10.0F);
   }

   static float climaxJetMaxHeight(VacuumCollapseFx fx) {
      return fx.enclosedSpace
         ? Math.min(58.0F, Math.max(12.0F, fx.ceilingClearance - 0.8F))
         : Mth.clamp(fx.zoneRadius * 2.85F, 136.0F, 196.0F);
   }

   static float climaxJetCurrentHeight(VacuumCollapseFx fx, float cAge) {
      float reach = 1.0F - (float)Math.pow(1.0F - VacuumCollapseEnvironment.smoothstep(0.0F, 2.6F, cAge), 3.0);
      return climaxJetMaxHeight(fx) * reach;
   }

   static float climaxJetOuterRadius(VacuumCollapseFx fx, float cAge) {
      float peakR = Math.max(5.6F, fx.zoneRadius * 0.145F) * Math.min(1.35F, fx.visualScale);
      if (fx.enclosedSpace) {
         peakR = Math.min(peakR, Math.max(2.6F, fx.ceilingClearance * 0.24F));
      }
      float burstExpand = VacuumCollapseEnvironment.smoothstep(0.0F, 1.4F, cAge);
      float settle = Mth.lerp(VacuumCollapseEnvironment.smoothstep(2.2F, 7.5F, cAge), 1.0F, 0.78F);
      float pinchT = VacuumCollapseEnvironment.smoothstep(17.5F, 33.4F, cAge);
      float pinchScale = Mth.lerp(pinchT * pinchT, 1.0F, 0.11F);
      return peakR * (0.28F + 0.72F * burstExpand) * settle * pinchScale;
   }

   static float climaxJetCollapseProgress(float cAge) {
      return VacuumCollapseEnvironment.smoothstep(18.0F, 33.6F, cAge);
   }

   static float climaxJetEnvelope(float cAge, float gAlpha) {
      if (cAge < 0.0F || cAge > 33.8F) {
         return 0.0F;
      }
      return VacuumCollapseEnvironment.smoothstep(0.0F, 0.75F, cAge)
         * (1.0F - VacuumCollapseEnvironment.smoothstep(30.5F, 33.8F, cAge))
         * gAlpha;
   }

   static float clampedDomeVScale(VacuumCollapseFx fx, float radius, float desiredVScale) {
      if (!fx.enclosedSpace || radius <= 0.1F) {
         return desiredVScale;
      }
      float maxH = Math.max(2.6F, fx.ceilingClearance * 0.84F);
      return Math.min(desiredVScale, maxH / radius);
   }

   static float craterMouthRadius(VacuumCollapseFx fx) {
      return Mth.clamp(fx.zoneRadius * 0.20F, 6.5F, 13.0F);
   }

   static float craterOpenScale(VacuumCollapseFx fx, float st) {
      if (st < SevenStarPattern.TICK_PLUNGE_IMPACT || st > SevenStarPattern.DEFAULT_DURATION - 0.5F) {
         return 0.0F;
      }
      float plungeOpen = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_PLUNGE_IMPACT + 5.5F, st) * 0.76F;
      float implodePinch = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st);
      float preClimaxScale = Mth.lerp(implodePinch, plungeOpen, 0.48F);
      float climaxExpand = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, SevenStarPattern.TICK_FINAL_RECKONING + 3.2F, st);
      float openIn = Mth.lerp(climaxExpand, preClimaxScale, 1.0F);
      float closeOut = usesFallbackRedraw(fx)
         ? (1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.DEFAULT_DURATION - 2.0F, st))
         : 1.0F;
      return openIn * closeOut;
   }
}
