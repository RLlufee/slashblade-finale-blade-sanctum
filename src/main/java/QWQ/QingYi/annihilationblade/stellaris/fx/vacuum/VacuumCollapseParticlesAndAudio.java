package QWQ.QingYi.annihilationblade.stellaris.fx.vacuum;

import QWQ.QingYi.annihilationblade.annihilation_blade.client.ClientBladeVision;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.SkyRenderBudget;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisCloudSuppression;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.audio.AudioSilencer;
import QWQ.QingYi.annihilationblade.stellaris.audio.StellarisProceduralAudio;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.pattern.SevenStarPattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisCastBanner;
import QWQ.QingYi.annihilationblade.stellaris.fx.presence.StellarisPresenceController;
/**
 * SA「真空衰变·坍缩」逐帧演进（Tick）、音景/静音节奏、粒子发射与 3D 能量丝带通道（Step 9.2 自 {@link VacuumCollapseFx} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class VacuumCollapseParticlesAndAudio {
   private VacuumCollapseParticlesAndAudio() {
   }

   static void tick(VacuumCollapseFx fx, ClientLevel level) {
      float st = fx.storyTick(0.0F);
      float gAlpha = fx.globalAlpha(0.0F);
      if (VacuumCollapseFx.activeInstances <= 1) {
         VacuumCollapseFx.lastActLabel = fx.isCancelling() ? ("CANCEL:" + VacuumCollapseEnvironment.actLabelFor(st)) : VacuumCollapseEnvironment.actLabelFor(st);
         VacuumCollapseFx.lastEnvTag = fx.environmentKind.tag;
         VacuumCollapseFx.lastClearanceMeters = fx.ceilingClearance;
         VacuumCollapseFx.lastObserverRole = fx.isLocalCaster() ? "CASTER" : "SPEC";
      }

      // 0. A1 触发极简天文幕标（192 格内所有玩家可见；A3A4 / A5A7 / AFTERMATH 专项跳过开场幕标）
      if (!fx.openingBannerTriggered && !fx.isCancelling() && st >= 0.2F) {
         fx.openingBannerTriggered = true;
         boolean showOpen = fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.LIVE
            || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.SLOW_FULL
            || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2;
         if (showOpen) {
            StellarisCastBanner.triggerOpening(fx.groundCenter);
         }
      }

      // 1. 全环境云层与永昼退让礼仪（交接至 VacuumAftermathFx 后即放权给余韵接管）
      if (!fx.isCancelling() && !fx.aftermathHandedOff && gAlpha > 0.05F) {
         Minecraft mc = Minecraft.getInstance();
         boolean inViewZone = fx.isLocalCaster()
            || (mc.player != null && mc.player.position().distanceToSqr(fx.groundCenter) <= Math.pow(Math.max(120.0, fx.zoneRadius * 3.0), 2.0));
         if (inViewZone) {
            if (fx.environmentKind == VacuumCollapseFx.EnvironmentKind.OVERWORLD_OPEN) {
               StellarisCloudSuppression.requestSuppress(4);
            } else {
               ClientBladeVision.suppressFullbrightForTicks(4);
            }
         }
      }

      // 2. 联动无尽星空动态相变与常驻浑天仪翼展超频
      float nuc = VacuumCollapseEnvironment.nucleationPulse(st);
      float bhSurge = VacuumCollapseEnvironment.smoothstep(26.0F, 36.0F, st);
      if (!fx.isCancelling() && gAlpha > 0.10F && st < SevenStarPattern.TICK_REDRAW_START) {
         StellarisPhaseState.triggerExternalSurge(Math.max(0.75F + 0.25F * nuc, 0.94F * bhSurge), 0.35F);
         if (fx.casterId >= 0) {
            StellarisPresenceController.INSTANCE.applySkillOverride(
               fx.casterId,
               0.90F + 0.10F * Math.max(nuc, bhSurge),
               2.8F + 1.4F * nuc + 0.8F * bhSurge,
               0.88F + 0.12F * Math.max(nuc, bhSurge),
               0.40F
            );
         }
      }

      if (st < 19.0F && !fx.isCancelling()) {
         fx.refreshCasterAnchor(level, 0.0F);
      }

      // 3. A4 14 波巨型星矢 + 64m 满域斐波那契天雷/流星火花触发（已移除模式 D 星海光幕与 Starlink 杂网）
      if (!fx.isCancelling() && gAlpha > 0.05F
         && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A5A7
         && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2
         && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH) {
         for (int w = 0; w < VacuumCollapseFx.VOLLEY_WAVES; w++) {
            float impactTick = SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP;
            if (!fx.waveImpacted[w] && st >= impactTick) {
               fx.waveImpacted[w] = true;
               Vec3 imp = fx.waveImpactGround[w];
               burstSpearImpactSparks(fx, imp, StellarisManager.particles(), gAlpha);
               if (fx.debugShowcase) {
                  level.playLocalSound(imp.x, imp.y + 1.5, imp.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.62F, 0.84F + (w % 7) * 0.06F, false);
                  level.playLocalSound(imp.x, imp.y + 1.5, imp.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.45F, 1.32F + (w / 7) * 0.16F, false);
               }
            }
         }
         int ambBudget = fx.effectiveAmbientStrikeBudget(StellarisPipeline.INSTANCE.quality().effectiveSpec());
         for (int i = 0; i < ambBudget; i++) {
            VacuumCollapseEnvironment.AmbientStrike s = fx.ambientStrikes[i];
            if (!s.sparked && st >= s.fireStoryTick) {
               s.sparked = true;
               burstAmbientStrikeSparks(fx, s.groundPos, StellarisManager.particles(), gAlpha);
            }
         }
      }

      // 4. A5a 116t 坠地瞬间压爆火花 + A5b 真空倒吸 PCM (124t) + 129.0t 准时硬切 + A5c 5t 绝对死寂（分通道静音 + 粒子时间凝滞 0.05×）
      boolean allowClimax = fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2;
      if (allowClimax && !fx.isCancelling()) {
         if (!fx.plungeSparksBurst && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH
            && st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_SILENCE_START) {
            fx.plungeSparksBurst = true;
            burstPlungeImpactSparks(fx, StellarisManager.particles(), gAlpha);
         }

         // Step 9.8：外部 vacuum_inhale.ogg 为 1.30s (26t) 指数加速真空倒吸，提前 26t（519t）起播以在 545t 抵达吸气巅峰瞬间刀切死寂
         float inhaleStartTick = SevenStarPattern.TICK_SILENCE_START - 26.0F;
         if (!fx.inhaleAudioStarted && st >= inhaleStartTick && st < SevenStarPattern.TICK_SILENCE_START) {
            fx.inhaleAudioStarted = true;
            fx.inhaleAudioHandle = StellarisProceduralAudio.playVacuumInhale(fx.groundCenter.add(0.0, 3.0, 0.0), 1.05F);
         }

         if (st >= SevenStarPattern.TICK_SILENCE_START && st < SevenStarPattern.TICK_FINAL_RECKONING) {
            // 129.0t 刀切般截断真空倒吸，瞬间陷入真空死寂
            fx.stopInhaleAudio();
            // 令全场空中星尘粒子流速降至 0.05×，视觉凝固悬浮于黑洞针尖奇点周围！
            StellarisManager.particles().requestMotionScale(0.05F);
            if (!fx.silenceTriggered) {
               fx.silenceTriggered = true;
               fx.silenceOwnedByThis = fx.isLocalListenerInSilenceZone();
            }
            if (fx.silenceOwnedByThis && !fx.silenceRestored) {
               AudioSilencer.requestSilence(3);
            }
         }
         VacuumCollapseFx.lastSilenced = AudioSilencer.isSilenced();

         // 130t 静默 3D 活体预抓拍
         if (!fx.victimsCaptured && st >= SevenStarPattern.TICK_SHATTER_PRECAPTURE) {
            if (fx.debugShowcase) {
               VacuumCollapseEnvironment.captureShowcaseVictims(fx, level);
            } else if (fx.precapturedVictimIds.length > 0) {
               VacuumCollapseEnvironment.captureVictimsFromServerSnapshot(fx, level);
            }
         }

         // 5. A6 Beat 1 — 光速断裂拍（134.0t 瞬间）：光爆星流 + 决定本客户端物理音速延迟拍数
         if (!fx.climaxSparksBurst && st >= SevenStarPattern.TICK_FINAL_RECKONING) {
            fx.climaxSparksBurst = true;
            fx.stopInhaleAudio();
            if (fx.climaxRealAgeStart < 0.0F) {
               fx.climaxRealAgeStart = (float)fx.currentAge();
            }
            Minecraft mc = Minecraft.getInstance();
            double dist = (mc.player != null) ? mc.player.position().distanceTo(fx.groundCenter) : 0.0;
            fx.soundBoomDelayTicks = fx.isLocalCaster()
               ? 5
               : Mth.clamp(5 + (int)Math.round(dist / 8.0), 5, 45);
            VacuumCollapseFx.lastBoomDelayTicks = fx.soundBoomDelayTicks;

            burstClimaxSupernovaParticles(fx, StellarisManager.particles(), gAlpha);
            if (fx.debugShowcase && !fx.playedA6LightCrackCue) {
               fx.playedA6LightCrackCue = true;
               level.playLocalSound(fx.groundCenter.x, fx.groundCenter.y + 2.5, fx.groundCenter.z,
                  SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.25F, 0.78F, false);
            }
         }

         // 6. A6 Beat 2 — 音速延迟重力轰鸣拍（地震弹节拍：134t + delayTicks）
         if (fx.climaxSparksBurst && !fx.soundBoomFired && fx.soundBoomDelayTicks >= 0) {
            float realSinceClimax = fx.currentAge() - fx.climaxRealAgeStart;
            if (realSinceClimax >= fx.soundBoomDelayTicks) {
               fx.soundBoomFired = true;
               fx.soundBoomRealAge = (float)fx.currentAge();
               StellarisProceduralAudio.playGraviticBoom(fx.groundCenter.add(0.0, 3.0, 0.0), 1.15F);
               if (fx.silenceOwnedByThis && !fx.silenceRestored) {
                  fx.silenceRestored = true;
                  fx.silenceOwnedByThis = false;
                  // 音速轰鸣炸响瞬间：外界 7 路通道以 12% 维持 2t 后经 3.0s (60t) 耳鸣斜坡缓缓复苏
                  AudioSilencer.requestTinnitusRecovery(2, 60);
               }
            }
         }

         // 7. A7 无缝交接独立余韵（30s 主余韵 + 可选云洞伤疤）
         if (!fx.aftermathHandedOff && st >= SevenStarPattern.TICK_AFTERMATH_HANDOFF) {
            fx.handoffToAftermathIfEligible();
         }
      }

      // 8. 调试沙盒基础声景补发（A1~A5a 与关闭余韵时的 A7）
      if (fx.debugShowcase && !fx.isCancelling()) {
         boolean playIntro = fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4
            && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A5A7
            && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH;
         if (!fx.playedA1Cue && st >= 0.5F && playIntro) {
            fx.playedA1Cue = true;
            level.playLocalSound(fx.groundCenter.x, fx.groundCenter.y + 4.0, fx.groundCenter.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.85F, 0.58F, false);
            level.playLocalSound(fx.groundCenter.x, fx.groundCenter.y + 2.0, fx.groundCenter.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.80F, 0.38F, false);
         }
         if (!fx.playedA2NucleationCue && st >= 12.0F && playIntro) {
            fx.playedA2NucleationCue = true;
            level.playLocalSound(fx.groundCenter.x, fx.groundCenter.y + 2.5, fx.groundCenter.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.92F, 1.48F, false);
         }
         if (!fx.playedA2BurstCue && st >= 14.2F && playIntro) {
            fx.playedA2BurstCue = true;
            level.playLocalSound(fx.groundCenter.x, fx.groundCenter.y + 2.5, fx.groundCenter.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.55F, 0.56F, false);
         }
         if (!fx.playedA3BlackHoleCue && st >= 27.8F && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A5A7 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH) {
            fx.playedA3BlackHoleCue = true;
            level.playLocalSound(fx.zenithSingularity.x, fx.zenithSingularity.y, fx.zenithSingularity.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 0.78F, 0.50F, false);
            level.playLocalSound(fx.zenithSingularity.x, fx.zenithSingularity.y, fx.zenithSingularity.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.65F, 0.65F, false);
         }
         if (allowClimax && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH) {
            if (!fx.playedA5PlungeCue && st >= SevenStarPattern.TICK_CRITICAL_PINCH) {
               fx.playedA5PlungeCue = true;
               level.playLocalSound(fx.groundCenter.x, fx.groundCenter.y + 6.0, fx.groundCenter.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.85F, 0.52F, false);
            }
            if (!fx.playedA5ImpactCue && st >= SevenStarPattern.TICK_PLUNGE_IMPACT) {
               fx.playedA5ImpactCue = true;
               level.playLocalSound(fx.groundCenter.x, fx.groundCenter.y + 2.0, fx.groundCenter.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.02F, 0.44F, false);
            }
         }
         if (!fx.playedA7RedrawCue && fx.usesFallbackRedraw() && st >= SevenStarPattern.TICK_REDRAW_START) {
            fx.playedA7RedrawCue = true;
            level.playLocalSound(fx.groundCenter.x, fx.groundCenter.y + 3.0, fx.groundCenter.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.88F, 1.15F, false);
         }
      }
   }

   /** A5a 116t 黑洞轰然坠地瞬间：贴地高速溅射压爆星流。 */
   private static void burstPlungeImpactSparks(VacuumCollapseFx fx, StellarisParticles particles, float gAlpha) {
      float rateScale = SkyRenderBudget.current().particleRateScale();
      Vec3 core = fx.groundCenter.add(0.0, 1.4, 0.0);
      int count = Math.max(24, Math.round(78 * rateScale));
      for (int i = 0; i < count; i++) {
         double theta = (Math.PI * 2.0 * i / count) + VacuumCollapseEnvironment.hash01(fx.seed + 6100L, i * 13) * 0.25;
         double elev = 0.05 + VacuumCollapseEnvironment.hash01(fx.seed + 6300L, i * 19) * 0.38;
         double dx = Math.cos(elev) * Math.cos(theta);
         double dy = Math.sin(elev);
         double dz = Math.cos(elev) * Math.sin(theta);
         float speed = 0.55F + VacuumCollapseEnvironment.hash01(fx.seed + 6700L, i * 29) * 1.35F;
         int rgb = (i % 4 == 0) ? VacuumCollapseFx.COL_WHITE : ((i % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_SAPPHIRE);
         particles.spawn(
            core.x + dx * 2.4, core.y + dy * 0.8, core.z + dz * 2.4,
            (float)(dx * speed), (float)(dy * speed * 0.72 + 0.08), (float)(dz * speed),
            core.x, core.y + 8.0, core.z,
            0.0F, 1.0F, 0.0F, 0.35F,
            0.092F, 3.2F, rgb, 3.8F * gAlpha, 22 + (i % 12),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            (i % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.VELOCITY_STREAK
         );
      }
   }

   private static void burstClimaxSupernovaParticles(VacuumCollapseFx fx, StellarisParticles particles, float gAlpha) {
      float rateScale = SkyRenderBudget.current().particleRateScale();
      Vec3 core = fx.groundCenter.add(0.0, 3.0, 0.0);

      // 1. 爆心半球高速纯正蓝青星白星流爆发（零粉红紫）
      int radialCount = Math.max(64, Math.round(240 * rateScale));
      for (int i = 0; i < radialCount; i++) {
         double theta = VacuumCollapseEnvironment.hash01(fx.seed + 7100L, i * 11) * Math.PI * 2.0;
         double elev = Math.pow(VacuumCollapseEnvironment.hash01(fx.seed + 7300L, i * 17 + 3), 1.35) * (Math.PI * 0.48);
         double dx = Math.cos(elev) * Math.cos(theta);
         double dy = Math.sin(elev);
         double dz = Math.cos(elev) * Math.sin(theta);
         float speed = 0.78F + VacuumCollapseEnvironment.hash01(fx.seed + 7700L, i * 23) * 2.25F;
         boolean streak = (i % 4) != 0;
         int rgb = (i % 6 == 0) ? VacuumCollapseFx.COL_WHITE : ((i % 15 == 0) ? VacuumCollapseFx.COL_GOLD : ((i % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_SAPPHIRE));
         particles.spawn(
            core.x + dx * 1.8, core.y + dy * 1.2, core.z + dz * 1.8,
            (float)(dx * speed), (float)(dy * speed * 0.85 + 0.14), (float)(dz * speed),
            core.x, core.y + 20.0, core.z,
            0.0F, 1.0F, 0.0F, 0.32F,
            streak ? 0.115F : 0.145F,
            streak ? 3.8F : 0.35F,
            rgb,
            (streak ? 4.8F : 3.8F) * gAlpha,
            40 + (i % 26),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            streak ? StellarisParticles.Shape.VELOCITY_STREAK : StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }

      // 1b. Step 7.6：沿冲天巨柱狂暴垂直轰射的 96 枚炽白×切伦科夫冰青电离速度流线洪流
      int pillarCount = Math.max(32, Math.round(96 * rateScale));
      float baseJetR = Math.max(4.5F, fx.zoneRadius * 0.13F);
      for (int i = 0; i < pillarCount; i++) {
         double ang = VacuumCollapseEnvironment.hash01(fx.seed + 7900L, i * 17) * Math.PI * 2.0;
         double rad = (0.35 + VacuumCollapseEnvironment.hash01(fx.seed + 7950L, i * 23) * 1.15) * baseJetR;
         double startY = fx.groundCenter.y + 0.8 + VacuumCollapseEnvironment.hash01(fx.seed + 7980L, i * 31) * 14.0;
         float upSpd = 1.65F + VacuumCollapseEnvironment.hash01(fx.seed + 8010L, i * 37) * 2.85F;
         float spread = 0.10F + VacuumCollapseEnvironment.hash01(fx.seed + 8040L, i * 41) * 0.28F;
         int rgb = (i % 3 == 0) ? VacuumCollapseFx.COL_WHITE : ((i % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_SAPPHIRE);
         particles.spawn(
            fx.groundCenter.x + Math.cos(ang) * rad, startY, fx.groundCenter.z + Math.sin(ang) * rad,
            (float)(Math.cos(ang) * spread), upSpd, (float)(Math.sin(ang) * spread),
            fx.groundCenter.x, fx.groundCenter.y + 120.0, fx.groundCenter.z,
            0.0F, 1.0F, 0.0F, 0.45F,
            0.125F, 4.4F, rgb, 5.2F * gAlpha, 24 + (i % 18),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            StellarisParticles.Shape.VELOCITY_STREAK
         );
      }

      // 2. 每名预抓拍晶化目标周围爆出零重力上升冰青/星白晶骸
      int perVictim = Math.max(6, Math.round(18 * rateScale));
      for (int v = 0; v < fx.capturedVictims.size(); v++) {
         VacuumCollapseEnvironment.CapturedVictim cv = fx.capturedVictims.get(v);
         Vec3 vc = cv.feetWorld.add(0.0, cv.mesh.height * 0.55, 0.0);
         for (int k = 0; k < perVictim; k++) {
            double ang = (Math.PI * 2.0 * k / perVictim) + VacuumCollapseEnvironment.hash01(fx.seed + v * 97L, k * 7) * 0.5;
            double rad = 0.25 + VacuumCollapseEnvironment.hash01(fx.seed + v * 131L, k * 13) * Math.max(0.65, cv.mesh.width * 0.9);
            float spd = 0.08F + VacuumCollapseEnvironment.hash01(fx.seed + v * 173L, k * 19) * 0.22F;
            particles.spawn(
               vc.x + Math.cos(ang) * rad,
               vc.y + (VacuumCollapseEnvironment.hash01(fx.seed + v * 41L, k * 5) - 0.4) * cv.mesh.height * 0.7,
               vc.z + Math.sin(ang) * rad,
               (float)(Math.cos(ang) * spd), 0.12F + VacuumCollapseEnvironment.hash01(fx.seed + v * 61L, k * 3) * 0.22F, (float)(Math.sin(ang) * spd),
               vc.x, vc.y + 12.0, vc.z,
               0.0F, 1.0F, 0.0F, 0.26F,
               0.072F + (k % 3) * 0.022F, 0.25F,
               (k % 3 == 0) ? VacuumCollapseFx.COL_WHITE : ((k % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_SAPPHIRE),
               3.4F * gAlpha, 42 + (k % 22),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               (k % 2 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE
            );
         }
      }
   }

   private static void burstSpearImpactSparks(VacuumCollapseFx fx, Vec3 impactPos, StellarisParticles particles, float gAlpha) {
      float rateScale = SkyRenderBudget.current().particleRateScale();
      int count = Math.max(10, Math.round(32 * rateScale));
      Vec3 bhCenter = fx.zenithSingularity;

      for (int i = 0; i < count; i++) {
         double ang = (Math.PI * 2.0 * i / count) + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 17L, i) * 0.35;
         float speed = 0.28F + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 31L, i + 7) * 0.56F;
         float vy = 0.20F + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 53L, i + 13) * 0.46F;
         boolean streak = (i % 3) != 0;
         int rgb = (i % 5 == 0) ? VacuumCollapseFx.COL_WHITE : ((i % 12 == 0) ? VacuumCollapseFx.COL_GOLD : ((i % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_SAPPHIRE));
         particles.spawn(
            impactPos.x + Math.cos(ang) * 1.1, impactPos.y + 0.5, impactPos.z + Math.sin(ang) * 1.1,
            (float)(Math.cos(ang) * speed), vy, (float)(Math.sin(ang) * speed),
            bhCenter.x, bhCenter.y, bhCenter.z,
            0.0F, 1.0F, 0.0F, 0.52F,
            streak ? 0.075F : 0.100F, streak ? 2.6F : 0.25F,
            rgb, (streak ? 3.8F : 2.9F) * gAlpha, 26 + (i % 16),
            (i % 2 == 0) ? StellarisParticles.Operator.KEPLER_VORTEX : StellarisParticles.Operator.ZERO_G_DRIFT,
            streak ? StellarisParticles.Shape.VELOCITY_STREAK : StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   private static void burstAmbientStrikeSparks(VacuumCollapseFx fx, Vec3 impactPos, StellarisParticles particles, float gAlpha) {
      float rateScale = SkyRenderBudget.current().particleRateScale();
      int count = Math.max(3, Math.round(8 * rateScale));
      for (int i = 0; i < count; i++) {
         double ang = (Math.PI * 2.0 * i / count) + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 19L, i * 5) * 0.4;
         float spd = 0.16F + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 23L, i * 7) * 0.32F;
         float vy = 0.18F + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 29L, i * 11) * 0.30F;
         particles.spawn(
            impactPos.x, impactPos.y + 0.35, impactPos.z,
            (float)(Math.cos(ang) * spd), vy, (float)(Math.sin(ang) * spd),
            fx.zenithSingularity.x, fx.zenithSingularity.y, fx.zenithSingularity.z,
            0.0F, 1.0F, 0.0F, 0.28F,
            0.068F, 2.2F,
            (i % 3 == 0) ? VacuumCollapseFx.COL_WHITE : VacuumCollapseFx.COL_CYAN,
            3.1F * gAlpha, 18 + (i % 10),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            StellarisParticles.Shape.VELOCITY_STREAK
         );
      }
   }

   static void tickFallback(VacuumCollapseFx fx, ClientLevel level) {
      float st = fx.storyTick(0.0F);
      float gAlpha = fx.globalAlpha(0.0F);
      if (gAlpha <= 0.05F) {
         return;
      }
      float r = st < 14.0F ? Mth.lerp(VacuumCollapseEnvironment.smoothstep(0.0F, 14.0F, st), 2.0F, fx.zoneRadius) : fx.bubbleRadius(st);
      if (r > 1.0F && st < 38.0F) {
         for (int k = 0; k < 14; k++) {
            double ang = (fx.currentAge() * 0.17) + k * (Math.PI * 2.0 / 14.0);
            level.addParticle(ParticleTypes.END_ROD, fx.groundCenter.x + Math.cos(ang) * r, fx.groundCenter.y + 0.6, fx.groundCenter.z + Math.sin(ang) * r, 0.0, 0.08, 0.0);
         }
      }
      if (st >= SevenStarPattern.TICK_VOLLEY_START - 2.0F && st <= SevenStarPattern.TICK_VOLLEY_END_EXCLUSIVE + 4.0F && (fx.currentAge() % 2 == 0)) {
         for (int w = 0; w < VacuumCollapseFx.VOLLEY_WAVES; w++) {
            float dt = st - (SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP);
            if (dt >= -2.0F && dt <= 6.0F) {
               Vec3 p = fx.waveImpactGround[w];
               level.addParticle(ParticleTypes.FLASH, p.x, p.y + 0.8, p.z, 0.0, 0.0, 0.0);
            }
         }
      }
   }


   static void emitParticles(VacuumCollapseFx fx, ClientLevel level, StellarisParticles particles) {
      if (fx.isCinematicFullySuppressed() || fx.isCancelling()) {
         return;
      }
      float st = fx.storyTick(0.0F);
      float gAlpha = fx.globalAlpha(0.0F);
      if (gAlpha <= 0.05F) {
         return;
      }
      // 129~134t 5t 绝对死寂凝滞期：禁止新粒子生成（已有空中粒子以 0.05× 时间凝滞悬浮！）
      if (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_SILENCE_START && st < SevenStarPattern.TICK_FINAL_RECKONING) {
         return;
      }
      float rateScale = SkyRenderBudget.current().particleRateScale();

      // 1. A1 浑天仪升空螺旋星尘流 (0~22t)
      if (st < 24.0F) {
         Vec3 armPos = fx.armillaryWorldPos(st);
         int n = Math.max(2, Math.round(7 * rateScale));
         for (int k = 0; k < n; k++) {
            float ang = (fx.currentAge() * 0.62F) + k * (Mth.TWO_PI / n) + fx.seed01 * 6.28F;
            float r = Mth.lerp(VacuumCollapseEnvironment.smoothstep(0.0F, 16.5F, st), 1.8F, 9.5F);
            particles.spawn(
               armPos.x + Math.cos(ang) * r, armPos.y + Math.sin(ang * 2.0F) * 0.6, armPos.z + Math.sin(ang) * r,
               (float)(-Math.sin(ang) * 0.14), 0.18F, (float)(Math.cos(ang) * 0.14),
               armPos.x, armPos.y + 4.0, armPos.z,
               0.0F, 1.0F, 0.0F, 1.25F,
               0.078F + 0.042F * (k % 2), 0.45F,
               (k % 5 == 0) ? VacuumCollapseFx.COL_GOLD : ((k % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_WHITE),
               2.4F * gAlpha, 22,
               StellarisParticles.Operator.KEPLER_VORTEX,
               (k % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE
            );
         }
      }

      // 2. A2 成核奇点向心虹吸流线 (11~17t)
      float nuc = VacuumCollapseEnvironment.nucleationPulse(st);
      if (nuc > 0.08F && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH) {
         Vec3 core = fx.groundCenter.add(0.0, 2.2, 0.0);
         int n = Math.max(3, Math.round(14 * nuc * rateScale));
         for (int k = 0; k < n; k++) {
            double theta = VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 31L, k * 7) * Math.PI * 2.0;
            double phi = (VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 17L, k * 13 + 3) - 0.5) * Math.PI * 0.85;
            double rad = 5.5 + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 11L, k * 19 + 5) * 16.0;
            double dx = Math.cos(phi) * Math.cos(theta);
            double dy = Math.sin(phi);
            double dz = Math.cos(phi) * Math.sin(theta);
            particles.spawn(
               core.x + dx * rad, core.y + dy * rad, core.z + dz * rad,
               (float)(-dx * 0.55), (float)(-dy * 0.55), (float)(-dz * 0.55),
               core.x, core.y, core.z, 0.0F, 1.0F, 0.0F, 6.5F,
               0.068F, 2.8F, (k % 2 == 0) ? VacuumCollapseFx.COL_WHITE : VacuumCollapseFx.COL_CYAN,
               3.6F * nuc * gAlpha, 12,
               StellarisParticles.Operator.GRAVITY_PULL, StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
      }

      // 3. A3~A5 巨型史瓦西黑洞吸积盘开普勒绕行星尘 (28~129t)
      float bhR = fx.currentBlackHoleRadius(st);
      if (st >= 28.0F && st < SevenStarPattern.TICK_SILENCE_START && bhR > 0.8F) {
         Vec3 bhCenter = fx.currentBlackHoleCenter(st);
         Vector3f axis = fx.computeBlackHoleAxis(st);
         VacuumCollapseEnvironment.buildOrthoBasis(axis, fx.tmpA, fx.tmpB);

         int orbitCount = Math.max(8, Math.round(26 * rateScale));
         for (int k = 0; k < orbitCount; k++) {
            double ang = VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 41L, k * 13) * Math.PI * 2.0;
            double radial = bhR * (1.75 + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 23L, k * 19 + 3) * 2.85);
            double height = (VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 17L, k * 7 + 5) - 0.5) * bhR * 0.52;
            double cosA = Math.cos(ang);
            double sinA = Math.sin(ang);

            double px = bhCenter.x + (fx.tmpA.x * cosA + fx.tmpB.x * sinA) * radial + axis.x * height;
            double py = bhCenter.y + (fx.tmpA.y * cosA + fx.tmpB.y * sinA) * radial + axis.y * height;
            double pz = bhCenter.z + (fx.tmpA.z * cosA + fx.tmpB.z * sinA) * radial + axis.z * height;

            float tangSpeed = (float)(0.45 / Math.sqrt(Math.max(radial / bhR, 0.8)));
            float vx = (float)((-fx.tmpA.x * sinA + fx.tmpB.x * cosA) * tangSpeed);
            float vy = (float)((-fx.tmpA.y * sinA + fx.tmpB.y * cosA) * tangSpeed);
            float vz = (float)((-fx.tmpA.z * sinA + fx.tmpB.z * cosA) * tangSpeed);

            int rgb = (k % 5 == 0) ? VacuumCollapseFx.COL_WHITE : ((k % 12 == 0) ? VacuumCollapseFx.COL_GOLD : ((k % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_SAPPHIRE));
            StellarisParticles.Shape shape = (k % 2 == 0) ? StellarisParticles.Shape.VELOCITY_STREAK
               : ((k % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE);
            particles.spawn(
               px, py, pz, vx, vy, vz,
               bhCenter.x, bhCenter.y, bhCenter.z, axis.x, axis.y, axis.z, 0.52F,
               shape == StellarisParticles.Shape.VELOCITY_STREAK ? 0.068F : 0.092F,
               shape == StellarisParticles.Shape.VELOCITY_STREAK ? 2.6F : 0.25F,
               rgb, (2.8F + (k % 3) * 1.1F) * gAlpha, 46 + (k % 24),
               StellarisParticles.Operator.KEPLER_VORTEX, shape
            );
         }
      }

      // 4. A5 100~129t 全场蓝青星河狂暴倒灌流线（129t 进入死寂瞬间将在空中凝固！）
      if (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2
         && st >= SevenStarPattern.TICK_CRITICAL_PINCH && st < SevenStarPattern.TICK_SILENCE_START) {
         Vec3 bhTarget = fx.currentBlackHoleCenter(st);
         float inf = fx.auroraInfallProgress(st);
         int pullCount = Math.max(10, Math.round((20 + 26 * inf) * rateScale));
         for (int k = 0; k < pullCount; k++) {
            double ang = VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 67L, k * 13) * Math.PI * 2.0;
            double dist = Mth.lerp(inf, fx.zoneRadius * 0.88, 12.0) * (0.52 + 0.56 * VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 43L, k * 7));
            double py = fx.groundCenter.y + 1.0 + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 29L, k * 19) * (fx.enclosedSpace ? Math.min(18.0, fx.ceilingClearance * 0.6) : 34.0);
            double px = fx.groundCenter.x + Math.cos(ang) * dist;
            double pz = fx.groundCenter.z + Math.sin(ang) * dist;
            Vec3 dir = bhTarget.subtract(px, py, pz);
            double dLen = Math.max(1.0, dir.length());
            float spd = 0.58F + 0.98F * inf;
            int col = (k % 4 == 0) ? VacuumCollapseFx.COL_WHITE : ((k % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_SAPPHIRE);
            particles.spawn(
               px, py, pz,
               (float)(dir.x / dLen * spd), (float)(dir.y / dLen * spd), (float)(dir.z / dLen * spd),
               bhTarget.x, bhTarget.y, bhTarget.z, 0.0F, 1.0F, 0.0F, 4.8F + 4.2F * inf,
               0.072F, 3.0F, col, (2.6F + 1.6F * inf) * gAlpha, 18 + (k % 10),
               StellarisParticles.Operator.GRAVITY_PULL, StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
      }

      // 5. A6 冲天巨柱高速垂直喷涌火花洪流 + 漫天慢动作升腾冰青星尘（交接点自然过渡给 VacuumAftermathFx）
      if (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && !fx.aftermathHandedOff && st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= SevenStarPattern.TICK_AFTERMATH_HANDOFF) {
         float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
         float jetEnv = fx.climaxJetEnvelope(cAge, gAlpha);
         if (jetEnv > 0.06F && cAge <= 28.0F) {
            float outerR = fx.climaxJetOuterRadius(cAge);
            int jetSparks = Math.max(6, Math.round(18 * jetEnv * rateScale));
            for (int k = 0; k < jetSparks; k++) {
               double ang = VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 71L, k * 19) * Math.PI * 2.0;
               double rad = outerR * (0.65 + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 53L, k * 23) * 1.10);
               double py = fx.groundCenter.y + 0.6 + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 41L, k * 13) * 12.0;
               float vy = 1.45F + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 29L, k * 7) * 2.40F;
               int rgb = (k % 3 == 0) ? VacuumCollapseFx.COL_WHITE : ((k % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_SAPPHIRE);
               particles.spawn(
                  fx.groundCenter.x + Math.cos(ang) * rad, py, fx.groundCenter.z + Math.sin(ang) * rad,
                  (float)(Math.cos(ang) * 0.14), vy, (float)(Math.sin(ang) * 0.14),
                  fx.groundCenter.x, fx.groundCenter.y + 120.0, fx.groundCenter.z,
                  0.0F, 1.0F, 0.0F, 0.36F,
                  0.105F, 4.0F, rgb, 4.4F * jetEnv, 18 + (k % 14),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  StellarisParticles.Shape.VELOCITY_STREAK
               );
            }
         }

         float afterFade = 1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_AFTERMATH_HANDOFF - 12.0F, SevenStarPattern.TICK_AFTERMATH_HANDOFF, st);
         int floatCount = Math.max(5, Math.round(16 * afterFade * rateScale));
         for (int k = 0; k < floatCount; k++) {
            double ang = VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 83L, k * 11) * Math.PI * 2.0;
            double rad = VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 59L, k * 17) * fx.zoneRadius * 0.78;
            double py = fx.groundCenter.y + 0.5 + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 37L, k * 23) * 9.0;
            int rgb = (k % 5 == 0) ? VacuumCollapseFx.COL_WHITE : ((k % 14 == 0) ? VacuumCollapseFx.COL_GOLD : ((k % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_INDIGO));
            particles.spawn(
               fx.groundCenter.x + Math.cos(ang) * rad, py, fx.groundCenter.z + Math.sin(ang) * rad,
               (float)((VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge(), k + 1) - 0.5) * 0.06),
               0.06F + VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge() * 13L, k + 5) * 0.14F,
               (float)((VacuumCollapseEnvironment.hash01(fx.seed + fx.currentAge(), k + 9) - 0.5) * 0.06),
               fx.groundCenter.x, fx.groundCenter.y + 24.0, fx.groundCenter.z,
               0.0F, 1.0F, 0.0F, 0.20F,
               0.075F + (k % 3) * 0.025F, 0.25F,
               rgb, (2.2F * afterFade) * gAlpha, 40 + (k % 24),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               (k % 3 == 0) ? StellarisParticles.Shape.HEX_BOKEH : StellarisParticles.Shape.STAR_CORE
            );
         }
      }
   }

   static void collectRibbons(VacuumCollapseFx fx, FxFrame frame, StellarisRibbons ribbons) {
      if (fx.isCinematicFullySuppressed()) {
         return;
      }
      float st = fx.storyTick(frame.partialTick);
      float gAlpha = fx.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.01F) {
         return;
      }
      float rateScale = SkyRenderBudget.current().particleRateScale();
      boolean allowClimax = fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2;

      // 1. A1 施法者背后 → 天顶奇点 3 股纯青/星金双螺旋牵引丝带 (0~22t)
      if (st < 23.0F && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH) {
         float ascAlpha = VacuumCollapseEnvironment.smoothstep(0.0F, 3.0F, st) * (1.0F - VacuumCollapseEnvironment.smoothstep(15.0F, 22.5F, st)) * gAlpha;
         if (ascAlpha > 0.02F) {
            Vec3 armPos = fx.armillaryWorldPos(st);
            int strands = rateScale < 0.65F ? 2 : 3;
            for (int s = 0; s < strands; s++) {
               double ang = fx.etchClock * 2.4 + s * (Math.PI * 2.0 / strands);
               Vec3 ctrl = new Vec3(Math.cos(ang) * 4.5, 3.5, Math.sin(ang) * 4.5);
               ribbons.addCurvedRibbon(frame, fx.cachedCasterOrigin, armPos, ctrl, 10, 0.14F,
                  (s == 0) ? VacuumCollapseFx.COL_GOLD : VacuumCollapseFx.COL_CYAN, 2.45F, ascAlpha * 0.82F,
                  StellarisRibbons.Style.CELESTIAL_SIPHON, (fx.seed01 + s * 0.31F) % 1.0F);
            }
         }
      }

      // 2. A3~A5a 黑洞吸积盘 6 股纯正蓝青/白螺旋虹吸能量丝带 (28~116t)
      float bhR = fx.currentBlackHoleRadius(st);
      if (st >= 28.0F && st < SevenStarPattern.TICK_PLUNGE_IMPACT && bhR > 0.8F) {
         Vec3 bhCenter = fx.currentBlackHoleCenter(st);
         Vector3f axis = fx.computeBlackHoleAxis(st);
         VacuumCollapseEnvironment.buildOrthoBasis(axis, fx.tmpA, fx.tmpB);
         int strands = rateScale < 0.65F ? 4 : 6;
         float env = VacuumCollapseEnvironment.smoothstep(28.0F, 36.0F, st) * gAlpha;
         for (int i = 0; i < strands; i++) {
            double a0 = (Math.PI * 2.0 * i / strands) + fx.etchClock * 0.42;
            double a1 = a0 + 1.95;
            double rOut = bhR * 3.45;
            double rIn = bhR * 1.18;
            Vec3 start = bhCenter.add(
               (fx.tmpA.x * Math.cos(a0) + fx.tmpB.x * Math.sin(a0)) * rOut + axis.x * Math.sin(a0 * 1.5) * bhR * 0.6,
               (fx.tmpA.y * Math.cos(a0) + fx.tmpB.y * Math.sin(a0)) * rOut + axis.y * Math.sin(a0 * 1.5) * bhR * 0.6,
               (fx.tmpA.z * Math.cos(a0) + fx.tmpB.z * Math.sin(a0)) * rOut + axis.z * Math.sin(a0 * 1.5) * bhR * 0.6
            );
            Vec3 end = bhCenter.add(
               (fx.tmpA.x * Math.cos(a1) + fx.tmpB.x * Math.sin(a1)) * rIn,
               (fx.tmpA.y * Math.cos(a1) + fx.tmpB.y * Math.sin(a1)) * rIn,
               (fx.tmpA.z * Math.cos(a1) + fx.tmpB.z * Math.sin(a1)) * rIn
            );
            Vec3 ctrl = new Vec3(
               (fx.tmpA.x * Math.sin(a0 + 0.8) - fx.tmpB.x * Math.cos(a0 + 0.8)) * bhR * 1.38 + axis.x * 0.8,
               (fx.tmpA.y * Math.sin(a0 + 0.8) - fx.tmpB.y * Math.cos(a0 + 0.8)) * bhR * 1.38 + axis.y * 0.8,
               (fx.tmpA.z * Math.sin(a0 + 0.8) - fx.tmpB.z * Math.cos(a0 + 0.8)) * bhR * 1.38 + axis.z * 0.8
            );
            int rgb = (i % 3 == 0) ? VacuumCollapseFx.COL_CYAN : ((i % 3 == 1) ? VacuumCollapseFx.COL_SAPPHIRE : VacuumCollapseFx.COL_WHITE);
            ribbons.addCurvedRibbon(frame, start, end, ctrl, 12, 0.12F, rgb, 2.75F, 0.78F * env,
               (i % 2 == 0) ? StellarisRibbons.Style.CELESTIAL_SIPHON : StellarisRibbons.Style.FLOWING_PULSE, i * 0.163F);
         }
      }

      // 3. A4 尾声：七星星座连线激光依次勾勒北斗七星并向天顶奇点强力收敛，触发黑洞脱轨俯冲！
      float linkStart = SevenStarPattern.TICK_PLUNGE_START - 8.0F;
      float linkEnd = SevenStarPattern.TICK_PLUNGE_START + 5.0F;
      if (st >= linkStart && st <= linkEnd && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH) {
         float linkIn = VacuumCollapseEnvironment.smoothstep(linkStart, linkStart + 3.5F, st);
         float linkOut = 1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_PLUNGE_START + 1.0F, linkEnd, st);
         float linkA = linkIn * linkOut * gAlpha;
         if (linkA > 0.02F) {
            Vec3 converge = fx.currentBlackHoleCenter(st);
            for (int i = 0; i < VacuumCollapseFx.STAR_COUNT; i++) {
               Vec3 pA = fx.waveLaunchSky[i];
               Vec3 pB = fx.waveLaunchSky[(i + 1) % VacuumCollapseFx.STAR_COUNT];
               if (i < VacuumCollapseFx.STAR_COUNT - 1) {
                  ribbons.addCurvedRibbon(frame, pA, pB, Vec3.ZERO, 4, 0.16F, VacuumCollapseFx.COL_CYAN, 3.2F, linkA * 0.90F,
                     StellarisRibbons.Style.FLOWING_PULSE, i * 0.13F);
               }
               // 临坠前七星齐向黑洞中心射出锐利星白聚焦激光
               float convStr = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_PLUNGE_START - 3.5F, SevenStarPattern.TICK_PLUNGE_START + 0.5F, st) * linkOut * gAlpha;
               if (convStr > 0.02F) {
                  ribbons.addCurvedRibbon(frame, pA, converge, new Vec3(0.0, 2.4, 0.0), 6, 0.20F,
                     (i % 2 == 0) ? VacuumCollapseFx.COL_WHITE : VacuumCollapseFx.COL_CYAN, 3.8F, convStr * 0.95F,
                     StellarisRibbons.Style.SOLID_ENERGY, i * 0.17F);
               }
            }
         }
      }

      // 4. A5b (116~129t)：24 股高对比冰青/星白螺旋重力倒灌丝带疯狂抽向黑洞爆心
      if (allowClimax && st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_SILENCE_START) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / (SevenStarPattern.TICK_SILENCE_START - SevenStarPattern.TICK_PLUNGE_IMPACT), 0.0F, 1.0F);
         float env = VacuumCollapseEnvironment.smoothstep(0.0F, 0.14F, p) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.88F, 1.0F, p)) * gAlpha;
         if (env > 0.02F) {
            Vec3 bhC = fx.currentBlackHoleCenter(st);
            int count = rateScale < 0.65F ? 14 : 24;
            for (int i = 0; i < count; i++) {
               double ang = (Math.PI * 2.0 * i / count) + fx.etchClock * (1.4 + 1.8 * p);
               double startR = Mth.lerp(p * p, Math.min(fx.zoneRadius * 0.72, 38.0), 4.5);
               double startY = fx.groundCenter.y + 1.5 + (i % 5) * (fx.enclosedSpace ? 1.8 : 4.2) * (1.0 - p * 0.6);
               Vec3 start = new Vec3(bhC.x + Math.cos(ang) * startR, startY, bhC.z + Math.sin(ang) * startR);
               Vec3 ctrl = new Vec3(-Math.sin(ang) * startR * 0.42, 3.5 * (1.0 - p), Math.cos(ang) * startR * 0.42);
               int rgb = (i % 4 == 0) ? VacuumCollapseFx.COL_WHITE : ((i % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_SAPPHIRE);
               ribbons.addCurvedRibbon(frame, start, bhC, ctrl, 8, 0.11F + 0.07F * p, rgb, 3.1F + 1.4F * p, env * 0.86F,
                  StellarisRibbons.Style.CELESTIAL_SIPHON, i * 0.041F);
            }
         }
      }

      // 5. A6：6 股粗壮 MHD 双旋磁流体能量洪流紧缠 195m 毁灭巨柱狂暴上冲
      if (allowClimax && st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= SevenStarPattern.TICK_AFTERMATH_HANDOFF - 0.2F) {
         float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
         float jetEnv = fx.climaxJetEnvelope(cAge, gAlpha);
         if (jetEnv > 0.02F) {
            float curH = fx.climaxJetCurrentHeight(cAge);
            float outerR = fx.climaxJetOuterRadius(cAge);
            int strands = rateScale < 0.65F ? 4 : 6;
            for (int k = 0; k < strands; k++) {
               float dirSign = (k % 2 == 0) ? 1.0F : -1.0F;
               double baseAng = (Math.PI * 2.0 * k / strands) + frame.time * 3.2 * dirSign;
               int segs = 16;
               float prevX = 0.0F, prevY = 0.0F, prevZ = 0.0F;
               for (int s = 0; s <= segs; s++) {
                  float f = s / (float)segs;
                  double ang = baseAng + f * Math.PI * 4.2 * dirSign;
                  double r = outerR * (1.28 + f * 0.65) + Math.sin(f * Math.PI) * 1.4;
                  float rx = (float)(fx.groundCenter.x + Math.cos(ang) * r - frame.camera.x);
                  float ry = (float)(fx.groundCenter.y + 0.8 + f * curH - frame.camera.y);
                  float rz = (float)(fx.groundCenter.z + Math.sin(ang) * r - frame.camera.z);
                  if (s > 0) {
                     float fPrev = (s - 1) / (float)segs;
                     float a0 = jetEnv * (1.0F - fPrev * 0.55F);
                     float a1 = jetEnv * (1.0F - f * 0.55F);
                     float w0 = (0.58F - fPrev * 0.18F) * Math.min(1.25F, fx.visualScale);
                     float w1 = (0.58F - f * 0.18F) * Math.min(1.25F, fx.visualScale);
                     int rgb = (k % 3 == 0) ? VacuumCollapseFx.COL_WHITE : ((k % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_SAPPHIRE);
                     ribbons.addSegmentRel(prevX, prevY, prevZ, w0, a0, fPrev, rx, ry, rz, w1, a1, f,
                        rgb, 4.4F, (k % 2 == 0) ? StellarisRibbons.Style.FLOWING_PULSE : StellarisRibbons.Style.SOLID_ENERGY, k * 0.17F);
                  }
                  prevX = rx;
                  prevY = ry;
                  prevZ = rz;
               }
            }
         }
      }
   }

}
