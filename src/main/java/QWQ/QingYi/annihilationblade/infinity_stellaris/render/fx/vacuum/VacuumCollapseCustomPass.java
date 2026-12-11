package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.vacuum;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.SkyRenderBudget;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationblade.infinity_stellaris.pattern.SevenStarPattern;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.StellarisLightningRenderer;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.StellarisCraterAbyssRenderer;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.StellarisCurvatureShockwaveRenderer;
/**
 * SA「真空衰变·坍缩」高级自定义几何通道（真空泡、深渊陨坑、曲率压波、星矢网格、闪电与 3D 活体晶化）（Step 9.2 自 {@link VacuumCollapseFx} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class VacuumCollapseCustomPass {
   private VacuumCollapseCustomPass() {
   }

   private static List<StellarisVacuumBubbleRenderer.BubbleDesc> buildActiveBubble(VacuumCollapseFx fx, float partialTick) {
      float st = fx.storyTick(partialTick);
      float gAlpha = fx.globalAlpha(partialTick);
      float bAlpha = fx.bubbleAlpha(st, gAlpha);
      if (bAlpha <= 0.004F) {
         return null;
      }
      float rad = fx.bubbleRadius(st);
      if (rad <= 0.18F) {
         return null;
      }
      float prog = Mth.clamp((st - 14.0F) / 22.0F, 0.0F, 1.0F);
      float nuc = VacuumCollapseEnvironment.nucleationPulse(st);
      return Collections.singletonList(new StellarisVacuumBubbleRenderer.BubbleDesc(
         fx.groundCenter.add(0.0, 2.2, 0.0), rad, bAlpha, prog, fx.seed01, nuc
      ));
   }

   @Nullable
   private static StellarisCraterAbyssRenderer.CraterDesc buildActiveCrater(VacuumCollapseFx fx, float partialTick) {
      if (fx.aftermathHandedOff || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4 || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2 || !EngineShaders.craterAbyssReady()) {
         return null;
      }
      float st = fx.storyTick(partialTick);
      float gAlpha = fx.globalAlpha(partialTick);
      if (gAlpha <= 0.005F || st < SevenStarPattern.TICK_PLUNGE_IMPACT || st > SevenStarPattern.DEFAULT_DURATION - 0.5F) {
         return null;
      }
      float openScale = fx.craterOpenScale(st);
      if (openScale <= 0.005F) {
         return null;
      }
      float cooling = (st >= SevenStarPattern.TICK_FINAL_RECKONING)
         ? Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 112.0F, 0.0F, 0.30F)
         : 0.08F;
      float suture = fx.usesFallbackRedraw()
         ? VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_REDRAW_START - 1.0F, SevenStarPattern.TICK_REDRAW_START + 8.0F, st)
            * (1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.DEFAULT_DURATION - 6.0F, SevenStarPattern.DEFAULT_DURATION, st))
         : 0.0F;
      float solidCoreR = 0.0F;
      double coreTopY = fx.groundCenter.y - 1.0;
      if (st >= SevenStarPattern.TICK_FINAL_RECKONING) {
         float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
         float jetEnv = fx.climaxJetEnvelope(cAge, gAlpha);
         if (jetEnv > 0.05F) {
            solidCoreR = fx.climaxJetOuterRadius(cAge) * 0.88F;
            coreTopY = fx.groundCenter.y + fx.climaxJetCurrentHeight(cAge);
         }
      }
      float mouthR = fx.craterMouthRadius();
      VacuumCollapseFx.lastCraterActive = true;
      return new StellarisCraterAbyssRenderer.CraterDesc(
         fx.groundCenter,
         mouthR * 1.75F,
         mouthR,
         28.0F,
         4.8F,
         10.0F,
         openScale,
         cooling,
         gAlpha,
         fx.seed01,
         suture * 1.25F,
         solidCoreR,
         fx.groundCenter.y - 2.0,
         coreTopY,
         true,
         true
      );
   }

   private static List<StellarisCurvatureShockwaveRenderer.ShockwaveDesc> buildActiveShockwaves(VacuumCollapseFx fx, float partialTick) {
      fx.shockwaveScratch.clear();
      if (fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4 || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2 || !EngineShaders.curvatureShockwaveReady()) {
         return fx.shockwaveScratch;
      }
      float st = fx.storyTick(partialTick);
      float gAlpha = fx.globalAlpha(partialTick);
      if (gAlpha <= 0.005F) {
         return fx.shockwaveScratch;
      }
      Vec3 core = fx.groundCenter.add(0.0, 2.2, 0.0);

      // ─── 1. A5a 黑洞轰然坠地重击：压爆沸腾扁球 + 先导贴地切割刃 + 经典时空压波壳 ───
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 10.5F) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / 10.5F, 0.0F, 1.0F);
         float ease = 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
         float alpha = VacuumCollapseEnvironment.smoothstep(0.0F, 0.08F, p) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.45F, 1.0F, p)) * gAlpha * 0.85F;
         if (alpha > 0.01F) {
            fx.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(core, Mth.lerp(ease, 2.4F, fx.zoneRadius * 0.68F), alpha, p, fx.seed01));
         }
         // 坠地沸腾核心扁球（116~123.5t）
         if (st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 7.5F) {
            float cp = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / 7.5F, 0.0F, 1.0F);
            float cEase = 1.0F - (float)Math.pow(1.0F - cp, 2.3);
            float cA = VacuumCollapseEnvironment.smoothstep(0.0F, 0.08F, cp) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.55F, 1.0F, cp)) * gAlpha;
            if (cA > 0.01F) {
               float rCore = Mth.lerp(cEase, 3.2F, fx.zoneRadius * 0.42F);
               float vScale = fx.clampedDomeVScale(rCore, 0.46F);
               fx.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                  core, rCore, cA * 0.92F, cp, VacuumCollapseEnvironment.fract(fx.seed01 + 0.13F), vScale,
                  StellarisCurvatureShockwaveRenderer.MODE_ANNIHILATION_CORE, 1.15F
               ));
            }
         }
         // 坠地超高速先导水平切割刃（116~124t）
         if (st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 8.0F) {
            float lp = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / 8.0F, 0.0F, 1.0F);
            float lEase = 1.0F - (float)Math.pow(1.0F - lp, 2.6);
            float lA = VacuumCollapseEnvironment.smoothstep(0.0F, 0.06F, lp) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.45F, 1.0F, lp)) * gAlpha;
            if (lA > 0.01F) {
               float rLead = Mth.lerp(lEase, 3.6F, fx.zoneRadius * 0.86F);
               fx.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                  fx.groundCenter.add(0.0, 1.1, 0.0), rLead, lA * 0.90F, lp, VacuumCollapseEnvironment.fract(fx.seed01 + 0.27F), 0.08F,
                  StellarisCurvatureShockwaveRenderer.MODE_LEADING_BLADE, 1.25F
               ));
            }
         }
      }

      // ─── 2. A6 抹除式宇宙大爆炸（DE CoreEffect + 3×LeadingWave + 5×BlastWave + 3×WhiteoutVeil） ───
      if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= SevenStarPattern.TICK_AFTERMATH_HANDOFF - 0.5F) {
         float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
         boolean highDetail = SkyRenderBudget.current().concurrentLoad() <= 1.65F
            && EnginePipeline.INSTANCE.quality().effectiveSpec().preset() != ModConfig.StellarisQualityPreset.BALANCED;

         // 2a. 苍白抹除压迫光雾穹壳（0~11t · 3 层同心瞬间淹没天际，4t 起丝滑退潮显露冲天巨柱）
         if (cAge <= 11.0F) {
            int veilLayers = highDetail ? 3 : 2;
            for (int v = 0; v < veilLayers; v++) {
               float vp = Mth.clamp(cAge / (8.2F + v * 1.4F), 0.0F, 1.0F);
               if (vp >= 1.0F) {
                  continue;
               }
               float vEase = 1.0F - (float)Math.pow(1.0F - vp, 2.8);
               float vA = VacuumCollapseEnvironment.smoothstep(0.0F, 0.12F, vp) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.32F, 1.0F, vp)) * gAlpha * (0.48F - v * 0.08F);
               if (vA > 0.008F) {
                  float rVeil = Mth.lerp(vEase, 6.0F + v * 3.0F, fx.zoneRadius * (0.92F + v * 0.42F));
                  float vScale = fx.clampedDomeVScale(rVeil, 0.72F - v * 0.12F);
                  fx.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                     core, rVeil, vA, vp, VacuumCollapseEnvironment.fract(fx.seed01 + 0.07F * v), vScale,
                     StellarisCurvatureShockwaveRenderer.MODE_WHITEOUT_VEIL, 1.25F
                  ));
               }
            }
         }

         // 2b. 抹除式沸腾核心巨球（0~21t · 扁球吞噬核心，初期高遮挡黑曜/炽白吞天，后期按噪声撕裂瓦解露出巨柱）
         if (cAge <= 21.0F) {
            float cp = Mth.clamp(cAge / 21.0F, 0.0F, 1.0F);
            float cEase = 1.0F - (float)Math.pow(1.0F - cp, 2.4);
            float cA = VacuumCollapseEnvironment.smoothstep(0.0F, 0.05F, cp) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.68F, 1.0F, cp)) * gAlpha;
            if (cA > 0.01F) {
               float rCore = Mth.lerp(cEase, 4.2F, fx.zoneRadius * 0.58F);
               float vScale = fx.clampedDomeVScale(rCore, 0.64F);
               fx.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                  core, rCore, cA, cp, VacuumCollapseEnvironment.fract(fx.seed01 + 0.37F), vScale,
                  StellarisCurvatureShockwaveRenderer.MODE_ANNIHILATION_CORE, 1.45F
               ));
            }
         }

         // 2c. 3 波超高速先导水平切割刃波（0.0t / 2.2t / 4.8t 错峰横扫 1.48× 战场，如空间刀片抹平地平线！）
         int leadCount = highDetail ? 3 : 2;
         for (int l = 0; l < leadCount; l++) {
            float startT = (l == 0) ? 0.0F : ((l == 1) ? 2.2F : 4.8F);
            float dur = 13.0F + l * 1.4F;
            float lAge = cAge - startT;
            if (lAge < 0.0F || lAge > dur) {
               continue;
            }
            float lp = Mth.clamp(lAge / dur, 0.0F, 1.0F);
            float lEase = 1.0F - (float)Math.pow(1.0F - lp, 2.7);
            float lA = VacuumCollapseEnvironment.smoothstep(0.0F, 0.06F, lp) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.45F, 1.0F, lp)) * gAlpha * (1.0F - l * 0.10F);
            if (lA > 0.01F) {
               float rLead = Mth.lerp(lEase, 4.5F, fx.zoneRadius * (1.50F - l * 0.12F));
               float vScale = 0.055F + l * 0.022F;
               fx.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                  fx.groundCenter.add(0.0, 1.3 + l * 0.45, 0.0), rLead, lA, lp, VacuumCollapseEnvironment.fract(fx.seed01 + 0.49F + l * 0.17F), vScale,
                  StellarisCurvatureShockwaveRenderer.MODE_LEADING_BLADE, 1.45F - l * 0.12F
               ));
            }
         }

         // 2d. 5 层错峰拉伸立体毁灭沸腾波穹（1.4t 起每 1.5t 炸开一层，递进垂直纵横比 0.16..0.76 层层推涌！）
         int domeCount = highDetail ? 5 : 3;
         for (int d = 0; d < domeCount; d++) {
            float startT = 1.4F + d * 1.55F;
            float dur = 20.5F + d * 0.9F;
            float dAge = cAge - startT;
            if (dAge < 0.0F || dAge > dur) {
               continue;
            }
            float dp = Mth.clamp(dAge / dur, 0.0F, 1.0F);
            float dEase = 1.0F - (float)Math.pow(1.0F - dp, 2.25);
            float dA = VacuumCollapseEnvironment.smoothstep(0.0F, 0.10F, dp) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.54F, 1.0F, dp)) * gAlpha * (0.94F - d * 0.07F);
            if (dA > 0.01F) {
               float rDome = Mth.lerp(dEase, 5.5F + d * 1.2F, fx.zoneRadius * (1.36F - d * 0.07F));
               float desiredV = 0.16F + d * (highDetail ? 0.15F : 0.24F);
               float vScale = fx.clampedDomeVScale(rDome, desiredV);
               fx.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                  core, rDome, dA, dp, VacuumCollapseEnvironment.fract(fx.seed01 + 0.61F + d * 0.19F), vScale,
                  StellarisCurvatureShockwaveRenderer.MODE_BLAST_DOME, 1.25F
               ));
            }
         }

         // 2e. 经典 6 谱薄膜曲率冲击薄壳压阵（外圈度规虹彩余韵，与波穹形成精致层次反差）
         if (cAge <= 22.0F) {
            float p = Mth.clamp(cAge / 22.0F, 0.0F, 1.0F);
            float ease = 1.0F - (float)Math.pow(1.0F - p, 2.5);
            float alpha = VacuumCollapseEnvironment.smoothstep(0.0F, 0.06F, p) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.50F, 1.0F, p)) * gAlpha * 0.88F;
            if (alpha > 0.01F) {
               fx.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                  core, Mth.lerp(ease, 4.0F, fx.zoneRadius * 1.26F), alpha, p, VacuumCollapseEnvironment.fract(fx.seed01 + 0.31F)
               ));
            }
         }
      }
      return fx.shockwaveScratch;
   }

   private static void ensureShatterBuiltForFrame(VacuumCollapseFx fx, FxFrame frame) {
      int seq = EngineManager.renderFrameSeq();
      if (fx.shatterBuiltFrameSeq == seq) {
         return;
      }
      fx.shatterBuiltFrameSeq = seq;
      fx.shatterActiveThisFrame = false;
      if (fx.capturedVictims.isEmpty() || !EngineShaders.shatterReady()) {
         return;
      }
      float st = fx.storyTick(frame.partialTick);
      float gAlpha = fx.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.005F || st < SevenStarPattern.TICK_FINAL_RECKONING - 0.5F || st > SevenStarPattern.TICK_FINAL_RECKONING + 31.0F) {
         return;
      }
      float prog = Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 28.0F, 0.0F, 1.0F);
      fx.shatterRenderer.beginFrame();
      for (int i = 0; i < fx.capturedVictims.size(); i++) {
         VacuumCollapseEnvironment.CapturedVictim cv = fx.capturedVictims.get(i);
         float victimAlpha = (cv.boss ? 0.62F : 1.0F) * gAlpha;
         fx.shatterRenderer.addFrostCrack(frame, cv.mesh, cv.feetWorld, prog, 1.25F, victimAlpha);
      }
      fx.shatterRenderer.finishAndUpload();
      fx.shatterActiveThisFrame = fx.shatterRenderer.hasUploadedGeometry();
      if (fx.shatterActiveThisFrame) {
         VacuumCollapseFx.lastShatterCount += fx.capturedVictims.size();
      }
   }

   static boolean renderCustomBody(VacuumCollapseFx fx, FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (fx.isCinematicFullySuppressed()) {
         return false;
      }
      boolean drew = false;
      // 1. 3D 视差星渊陨坑暗底（交接后由 VacuumAftermathFx 接管）
      StellarisCraterAbyssRenderer.CraterDesc crater = buildActiveCrater(fx, frame.partialTick);
      if (crater != null && StellarisCraterAbyssRenderer.renderCrater(frame, ctx, crater, true)) {
         drew = true;
      }
      // 2. A2 清透冰白薄膜真空泡 (12~36t)
      List<StellarisVacuumBubbleRenderer.BubbleDesc> list = buildActiveBubble(fx, frame.partialTick);
      if (list != null && StellarisVacuumBubbleRenderer.renderBubbles(frame, ctx, list, true) > 0) {
         drew = true;
      }
      // 3. A4 14 波巨型 3D 星矢暗核（写 D24）
      if (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A5A7 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH) {
         fx.syncSpearsAndBuild(frame);
         if (fx.spearBuilder.renderBody(frame, ctx)) {
            drew = true;
         }
      }
      // 4. A5/A6 3D 球形切地冲击压波壳
      List<StellarisCurvatureShockwaveRenderer.ShockwaveDesc> waves = buildActiveShockwaves(fx, frame.partialTick);
      if (!waves.isEmpty() && StellarisCurvatureShockwaveRenderer.renderShockwaves(frame, ctx, waves, true) > 0) {
         drew = true;
      }
      // 5. A6 最多 24 目标统一 3D Voronoi 活体晶化暗壳
      ensureShatterBuiltForFrame(fx, frame);
      if (fx.shatterActiveThisFrame && fx.shatterRenderer.drawBody(frame, ctx, 1.15F)) {
         drew = true;
      }
      return drew;
   }

   static boolean renderCustomHdr(VacuumCollapseFx fx, FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (fx.isCinematicFullySuppressed()) {
         return false;
      }
      boolean drew = false;
      StellarisCraterAbyssRenderer.CraterDesc crater = buildActiveCrater(fx, frame.partialTick);
      if (crater != null && StellarisCraterAbyssRenderer.renderCrater(frame, ctx, crater, false)) {
         drew = true;
      }
      List<StellarisVacuumBubbleRenderer.BubbleDesc> list = buildActiveBubble(fx, frame.partialTick);
      if (list != null && StellarisVacuumBubbleRenderer.renderBubbles(frame, ctx, list, false) > 0) {
         drew = true;
      }
      fx.boltScratch.clear();
      if (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A5A7 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH) {
         fx.syncSpearsAndBuild(frame);
         if (fx.spearBuilder.renderHdr(frame, ctx)) {
            drew = true;
         }

         if (EngineShaders.lightningReady() && ctx.quality().lightningSteps() > 0) {
            float st = fx.storyTick(frame.partialTick);
            float gAlpha = fx.globalAlpha(frame.partialTick);
            int maxBolts = Math.max(2, Math.round((SkyRenderBudget.current().concurrentLoad() > 1.8F ? 3 : VacuumCollapseFx.MAX_ACTIVE_LIGHTNING) * SkyRenderBudget.current().particleRateScale()));

            // 优先伴随活跃巨型星矢发射纯正冰青/星白 3D 体积天雷
            for (int w = VacuumCollapseFx.VOLLEY_WAVES - 1; w >= 0 && fx.boltScratch.size() < maxBolts; w--) {
               StarSpearMeshBuilder.SpearSnapshot snap = fx.spearSnapshots.get(w);
               if (!snap.active || snap.relTick < -1.8F || snap.relTick > 5.8F) {
                  continue;
               }
               float bAlpha = VacuumCollapseEnvironment.smoothstep(-1.8F, -0.3F, snap.relTick) * (1.0F - VacuumCollapseEnvironment.smoothstep(2.0F, 5.8F, snap.relTick)) * gAlpha;
               if (bAlpha <= 0.03F) {
                  continue;
               }
               float leader = Mth.clamp((snap.relTick + 1.8F) / 1.8F, 0.15F, 1.0F);
               float reStrikeSeed = VacuumCollapseEnvironment.fract(fx.waveSeeds[w] + (int)(Math.max(0.0F, st) * 0.5F) * 0.271F);
               // 伴随星矢的闪电起点略做侧向偏移并适当收细，避免与星矢主干叠成一团过曝白柱
               double sideAng = fx.waveSeeds[w] * Math.PI * 2.0;
               Vec3 boltStart = fx.waveLaunchSky[w].add(Math.cos(sideAng) * 1.15, 0.0, Math.sin(sideAng) * 1.15);
               fx.boltScratch.add(new StellarisLightningRenderer.BoltDesc(
                  boltStart, fx.waveImpactGround[w],
                  0.11F * fx.visualScale, 1.75F, 3.2F, 3, reStrikeSeed, leader,
                  (w % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_WHITE, 2.25F, bAlpha * 0.80F,
                  null, 0.0F, 0.0F, 0.0F
               ));
            }
            // 补充满域斐波那契天雷覆盖 64m 战场每个角落
            int ambBudget = fx.effectiveAmbientStrikeBudget(ctx.quality());
            for (int i = 0; i < ambBudget && fx.boltScratch.size() < maxBolts; i++) {
               VacuumCollapseEnvironment.AmbientStrike s = fx.ambientStrikes[i];
               float dt = st - s.fireStoryTick;
               if (dt < -1.0F || dt > 3.6F) {
                  continue;
               }
               float bAlpha = VacuumCollapseEnvironment.smoothstep(-1.0F, 0.0F, dt) * (1.0F - VacuumCollapseEnvironment.smoothstep(1.2F, 3.6F, dt)) * gAlpha;
               if (bAlpha <= 0.04F) {
                  continue;
               }
               fx.boltScratch.add(new StellarisLightningRenderer.BoltDesc(
                  s.skyPos, s.groundPos,
                  0.12F * fx.visualScale, 2.2F, 4.0F, 2, s.seed01, Mth.clamp((dt + 1.0F) / 1.0F, 0.2F, 1.0F),
                  (i % 3 == 0) ? VacuumCollapseFx.COL_WHITE : VacuumCollapseFx.COL_SAPPHIRE, 2.65F, bAlpha * 0.85F,
                  null, 0.0F, 0.0F, 0.0F
               ));
            }
         }
      }

      // Step 7.6：A5a 临触地地磁击穿高压电弧（110~118t） + A6 毁灭冲天巨柱柱周高压爬升闪电（134~162t）
      if (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2
         && EngineShaders.lightningReady() && ctx.quality().lightningSteps() > 0) {
         float st = fx.storyTick(frame.partialTick);
         float gAlpha = fx.globalAlpha(frame.partialTick);
         int climaxMaxBolts = Math.max(2, Math.round((SkyRenderBudget.current().concurrentLoad() > 1.8F ? 3 : VacuumCollapseFx.MAX_ACTIVE_LIGHTNING) * SkyRenderBudget.current().particleRateScale()));

         if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT - 6.0F && st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 3.0F && gAlpha > 0.03F) {
            float arcA = VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT - 6.0F, SevenStarPattern.TICK_PLUNGE_IMPACT - 2.0F, st)
               * (1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT + 0.8F, SevenStarPattern.TICK_PLUNGE_IMPACT + 3.0F, st)) * gAlpha;
            Vec3 bhC = fx.currentBlackHoleCenter(st);
            int arcCount = Math.min(4, climaxMaxBolts - fx.boltScratch.size());
            int stepBucket = (int)Math.floor(st * 1.4F);
            for (int k = 0; k < arcCount; k++) {
               double ang = (Math.PI * 2.0 * k / Math.max(1, arcCount)) + stepBucket * 0.91 + fx.seed01 * 6.28;
               double rad = 3.5 + VacuumCollapseEnvironment.hash01(fx.seed + stepBucket * 29L, k * 17) * 9.5;
               Vec3 gPt = fx.groundCenter.add(Math.cos(ang) * rad, 0.25, Math.sin(ang) * rad);
               float boltSeed = VacuumCollapseEnvironment.fract(fx.seed01 + k * 0.237F + stepBucket * 0.193F);
               fx.boltScratch.add(new StellarisLightningRenderer.BoltDesc(
                  bhC, gPt, 0.19F * fx.visualScale, 2.8F, 4.8F, 3, boltSeed, 1.0F,
                  (k % 2 == 0) ? VacuumCollapseFx.COL_WHITE : VacuumCollapseFx.COL_CYAN, 3.6F, arcA * 0.95F,
                  null, 0.0F, 0.0F, 0.0F
               ));
            }
         }

         if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= SevenStarPattern.TICK_FINAL_RECKONING + 28.0F && gAlpha > 0.03F) {
            float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
            float jetEnv = fx.climaxJetEnvelope(cAge, gAlpha) * (1.0F - VacuumCollapseEnvironment.smoothstep(20.0F, 28.0F, cAge));
            if (jetEnv > 0.03F) {
               float curH = fx.climaxJetCurrentHeight(cAge);
               float outerR = fx.climaxJetOuterRadius(cAge);
               int pillarBolts = Math.min(5, climaxMaxBolts - fx.boltScratch.size());
               int stepBucket = (int)Math.floor(cAge * 1.65F);
               for (int k = 0; k < pillarBolts; k++) {
                  double a0 = (Math.PI * 2.0 * k / Math.max(1, pillarBolts)) + stepBucket * 0.77 + fx.seed01 * 6.28;
                  double a1 = a0 + 0.85 + VacuumCollapseEnvironment.hash01(fx.seed + stepBucket * 37L, k * 13) * 0.85;
                  double rBase = outerR * (1.55 + VacuumCollapseEnvironment.hash01(fx.seed + stepBucket * 19L, k * 23) * 1.45);
                  double rTop = outerR * (1.15 + VacuumCollapseEnvironment.hash01(fx.seed + stepBucket * 43L, k * 29) * 0.85);
                  double y0 = 0.4 + VacuumCollapseEnvironment.hash01(fx.seed + stepBucket * 11L, k * 7) * Math.min(18.0, curH * 0.25);
                  double y1 = Math.min(curH * 0.92, y0 + Math.max(14.0, curH * (0.38 + VacuumCollapseEnvironment.hash01(fx.seed + stepBucket * 53L, k * 31) * 0.42)));
                  Vec3 start = fx.groundCenter.add(Math.cos(a0) * rBase, y0, Math.sin(a0) * rBase);
                  Vec3 end = fx.groundCenter.add(Math.cos(a1) * rTop, y1, Math.sin(a1) * rTop);
                  float boltSeed = VacuumCollapseEnvironment.fract(fx.seed01 + k * 0.191F + stepBucket * 0.271F);
                  fx.boltScratch.add(new StellarisLightningRenderer.BoltDesc(
                     start, end, 0.22F * fx.visualScale, 3.2F, 5.4F, 3, boltSeed, 1.0F,
                     (k % 3 == 0) ? VacuumCollapseFx.COL_WHITE : ((k % 2 == 0) ? VacuumCollapseFx.COL_CYAN : VacuumCollapseFx.COL_SAPPHIRE), 4.1F, jetEnv * 0.96F,
                     null, 0.0F, 0.0F, 0.0F
                  ));
               }
            }
         }
      }

      if (!fx.boltScratch.isEmpty()) {
         VacuumCollapseFx.lastActiveLightning += fx.boltScratch.size();
         if (StellarisLightningRenderer.renderBolts(frame, ctx, fx.boltScratch)) {
            drew = true;
         }
      }
      List<StellarisCurvatureShockwaveRenderer.ShockwaveDesc> waves = buildActiveShockwaves(fx, frame.partialTick);
      if (!waves.isEmpty() && StellarisCurvatureShockwaveRenderer.renderShockwaves(frame, ctx, waves, false) > 0) {
         drew = true;
      }
      ensureShatterBuiltForFrame(fx, frame);
      if (fx.shatterActiveThisFrame && fx.shatterRenderer.drawHdr(frame, ctx, 1.35F)) {
         drew = true;
      }
      return drew;
   }

}
