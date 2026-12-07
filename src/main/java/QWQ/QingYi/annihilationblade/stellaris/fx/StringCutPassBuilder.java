package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisClock;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.pattern.StringCutPattern;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * SE 2「宇宙弦切」全屏折线/弦环视锥裁剪合批、粒子、4 瓣滑移碎裂网格与光学/震屏执行器（Step 9.2 自 {@link StringCutFx} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class StringCutPassBuilder {
   private StringCutPassBuilder() {
   }

   static void emitParticles(StringCutFx fx, ClientLevel level, StellarisParticles particles) {
      float phase = StellarisPhaseState.bladePhase();
      int colCherenkov = StringCutFx.blendRgb(0x1CF2FF, 0xA858FF, phase * 0.42F);
      int colUv = StringCutFx.blendRgb(0x8838FF, 0xFF2882, phase * 0.50F);
      int colWhite = 0xF5FEFF;
      int seedInt = (int)(fx.seed ^ (fx.seed >>> 32));

      // 1. 蓄弦期：克制且锋利的蓝白切伦科夫高频火花，仅从目标胸腹穿刺点与地表贯穿交点零星迸射
      if (!fx.isPostSnap()) {
         float tau = Mth.clamp(fx.currentAge() / (float)Math.max(1, fx.bindTicks), 0.0F, 1.0F);
         // 目标穿刺点火花（每目标每 tick 仅 1 枚尖锐电光针，绝不糊屏）
         int tCap = Math.min(fx.boundTargets.size(), 6);
         for (int i = 0; i < tCap; i++) {
            if (((fx.currentAge() + i) & 1) != 0 && tau < 0.72F) {
               continue;
            }
            StringCutFx.BoundTarget bt = fx.boundTargets.get(i);
            Vec3 c = bt.interpCenter(1.0F);
            float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + fx.currentAge() * 131 + i * 271);
            float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + fx.currentAge() * 223 + i * 389);
            float h2 = StellarisEntityMeshCapture.hashU32Float(seedInt + fx.currentAge() * 353 + i * 521);
            float az = h0 * Mth.TWO_PI;
            float vy = (h1 - 0.35F) * 0.24F;
            float spd = 0.14F + 0.18F * h2 + 0.10F * tau;
            particles.spawn(
               c.x + (h0 - 0.5) * 0.18, c.y + (h1 - 0.5) * 0.24, c.z + (h2 - 0.5) * 0.18,
               (float)Math.cos(az) * spd, vy, (float)Math.sin(az) * spd,
               c.x, c.y, c.z,
               0.0F, 1.0F, 0.0F,
               0.04F,
               0.022F + 0.018F * h2,
               0.92F,
               (h0 > 0.45F) ? colWhite : colCherenkov,
               (h0 > 0.45F) ? 5.6F : 3.2F,
               4 + (int)(h1 * 4.0F),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               StellarisParticles.Shape.VELOCITY_STREAK
            );
         }

         // 地表 3D 贯穿交点向上飞溅的零星切伦科夫火花
         int gCap = Math.min(fx.cachedGroundPierces.size(), 8);
         for (int g = 0; g < gCap; g++) {
            if ((fx.currentAge() + g) % 3 != 0) {
               continue;
            }
            Vec3 gp = fx.cachedGroundPierces.get(g);
            float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + fx.currentAge() * 197 + g * 613);
            float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + fx.currentAge() * 317 + g * 829);
            float az = h0 * Mth.TWO_PI;
            particles.spawn(
               gp.x, gp.y + 0.06, gp.z,
               (float)Math.cos(az) * (0.08F + 0.12F * h1),
               0.14F + 0.18F * h0,
               (float)Math.sin(az) * (0.08F + 0.12F * h1),
               gp.x, gp.y, gp.z,
               0.0F, 1.0F, 0.0F,
               0.05F,
               0.020F + 0.015F * h1,
               0.88F,
               colCherenkov,
               4.2F,
               5 + (int)(h0 * 4.0F),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
         return;
      }

      // 2. t = snapTick：拓扑重连瞬间沿双切面爆发冷锐蓝白/紫外星钻与切伦科夫飞针
      if (!fx.snapParticlesSpawned) {
         fx.snapParticlesSpawned = true;
         StellarisQuality.Spec spec = StellarisPipeline.INSTANCE.quality().effectiveSpec();
         int totalBudget = switch (spec.preset()) {
            case ULTIMATE -> 140;
            case CINEMATIC -> 108;
            case BALANCED -> 72;
            case FALLBACK -> 28;
         };
         int targetsCount = Math.max(1, fx.boundTargets.size());
         int perTarget = Mth.clamp(totalBudget / targetsCount, 12, 34);

         for (int t = 0; t < fx.boundTargets.size(); t++) {
            StringCutFx.BoundTarget bt = fx.boundTargets.get(t);
            if (!bt.hitConfirmed && !fx.showcaseMode) {
               continue;
            }
            Vec3 c = bt.interpCenter(1.0F);
            StringCutPattern.SlicePlaneData sp = bt.slicePlanes;
            Vec3 n1 = new Vec3(sp.n1x(), sp.n1y(), sp.n1z()).normalize();
            Vec3 n2 = new Vec3(sp.n2x(), sp.n2y(), sp.n2z()).normalize();
            Vec3[] b1 = new Vec3[2];
            Vec3[] b2 = new Vec3[2];
            StringCutPattern.buildStringOrthoBasis(n1, b1);
            StringCutPattern.buildStringOrthoBasis(n2, b2);

            for (int k = 0; k < perTarget; k++) {
               float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + t * 997 + k * 197 + 31);
               float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + t * 997 + k * 419 + 73);
               float h2 = StellarisEntityMeshCapture.hashU32Float(seedInt + t * 997 + k * 733 + 119);
               boolean planeOne = (k & 1) == 0;
               Vec3 uAxis = planeOne ? b1[0] : b2[0];
               Vec3 vAxis = planeOne ? b1[1] : b2[1];
               double ang = h0 * Math.PI * 2.0;
               Vec3 slashDir = uAxis.scale(Math.cos(ang)).add(vAxis.scale(Math.sin(ang))).normalize();

               float speed = (0.14F + 0.30F * h1) * fx.visualScale;
               int rgb = (k % 5 == 0) ? colWhite : ((k % 3 == 0) ? colUv : colCherenkov);
               float emit = (k % 5 == 0) ? 7.2F : ((k % 3 == 0) ? 3.8F : 4.8F);
               StellarisParticles.Shape shape = (k % 6 == 0)
                  ? StellarisParticles.Shape.STAR_CORE
                  : ((k % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.VELOCITY_STREAK);

               particles.spawn(
                  c.x + slashDir.x * 0.22 * h2,
                  c.y + slashDir.y * 0.22 * h2,
                  c.z + slashDir.z * 0.22 * h2,
                  (float)(slashDir.x * speed),
                  (float)(slashDir.y * speed + 0.03F * h2),
                  (float)(slashDir.z * speed),
                  c.x, c.y, c.z,
                  0.0F, 1.0F, 0.0F,
                  0.06F,
                  shape == StellarisParticles.Shape.STAR_CORE ? (0.042F + 0.032F * h2) : (0.026F + 0.022F * h2),
                  0.92F,
                  rgb,
                  emit,
                  9 + (int)(h2 * 10.0F),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  shape
               );
            }
         }
      }

      // 3. t = snapTick + 17：闭合宇宙弦环坍缩至 Cusp 湮灭瞬间（0.86s），各环心迸发一束极精悍高频白青闪星
      if (!fx.cuspParticlesSpawned && fx.currentAge() >= fx.snapTick + 17) {
         fx.cuspParticlesSpawned = true;
         int cap = Math.min(fx.boundTargets.size(), StringCutPattern.MAX_LOOPS);
         for (int t = 0; t < cap; t++) {
            StringCutFx.BoundTarget bt = fx.boundTargets.get(t);
            if (!bt.hitConfirmed && !fx.showcaseMode) {
               continue;
            }
            Vec3 c = bt.interpCenter(1.0F);
            for (int k = 0; k < 8; k++) {
               float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + t * 577 + k * 251 + 911);
               float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + t * 577 + k * 467 + 1231);
               float az = h0 * Mth.TWO_PI;
               float elev = (h1 - 0.5F) * 1.4F;
               float ce = (float)Math.cos(elev);
               float spd = 0.24F + 0.22F * h1;
               particles.spawn(
                  c.x, c.y, c.z,
                  (float)Math.cos(az) * ce * spd,
                  (float)Math.sin(elev) * spd,
                  (float)Math.sin(az) * ce * spd,
                  c.x, c.y, c.z,
                  0.0F, 1.0F, 0.0F,
                  0.04F,
                  k < 2 ? 0.052F : 0.024F,
                  0.94F,
                  k < 3 ? colWhite : colCherenkov,
                  k < 3 ? 8.2F : 4.4F,
                  6 + (int)(h0 * 6.0F),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  k < 2 ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.VELOCITY_STREAK
               );
            }
         }
      }
   }

   static void tickFallback(StringCutFx fx, ClientLevel level) {
      if (fx.currentAge() % 2 != 0) {
         return;
      }
      for (int i = 0; i < Math.min(fx.boundTargets.size(), 6); i++) {
         Vec3 c = fx.boundTargets.get(i).interpCenter(1.0F);
         level.addParticle(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 0.0, 0.14, 0.0);
         if (fx.isPostSnap() && fx.currentAge() == fx.snapTick) {
            level.addParticle(ParticleTypes.END_ROD, c.x, c.y, c.z, 0.0, 0.08, 0.0);
         }
      }
   }

   // ─────────────────────────── 4. Stage 4 全分辨率双输出 st_string_cut 合批 Pass ───────────────────────────

   static void collectPasses(StringCutFx self, FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      if (!StellarisShaders.cosmicStringReady()) {
         return;
      }
      int frameSeq = StellarisManager.renderFrameSeq();
      if (StringCutFx.lastSubmittedSceneFrameSeq == frameSeq) {
         return;
      }
      StringCutFx.lastSubmittedSceneFrameSeq = frameSeq;

      StringCutFx.BATCH_CASTS.clear();
      StellarisManager.collectActive(StringCutFx.class, StringCutFx.BATCH_CASTS);
      if (StringCutFx.BATCH_CASTS.isEmpty()) {
         StringCutFx.lastBatchedSegCount = 0;
         StringCutFx.lastBatchedLoopCount = 0;
         return;
      }

      Vec3 cam = frame.camera;
      if (StringCutFx.BATCH_CASTS.size() > 1) {
         StringCutFx.BATCH_CASTS.sort(Comparator.comparingDouble(fx -> fx.focusPos.distanceToSqr(cam)));
      }

      float pt = frame.partialTick;
      float nowSec = StellarisClock.renderTimeSeconds();
      float screenW = Math.max(1.0F, (float)frame.width);
      float screenH = Math.max(1.0F, (float)frame.height);
      float aspect = screenW / screenH;
      float projFy = Math.max(0.35F, Math.abs(frame.projection.m11()));

      // 统计全部活跃通天弦总数，动态决定是否启用 4 段高精双扭结模式（<=12 弦用 4 段，>12 弦用 3 段保上限）
      int totalPreSnapStrings = 0;
      for (int c = 0; c < StringCutFx.BATCH_CASTS.size(); c++) {
         StringCutFx fx = StringCutFx.BATCH_CASTS.get(c);
         if (!fx.isPostSnap()) {
            totalPreSnapStrings += fx.topology.strings().size();
         }
      }
      boolean highDetailKinks = totalPreSnapStrings <= 12;

      int segCount = 0;
      int loopCount = 0;
      float globalMinU = 1.0F;
      float globalMinV = 1.0F;
      float globalMaxU = 0.0F;
      float globalMaxV = 0.0F;
      float maxSnapShear = 0.0F;
      float[] boundsBox = new float[]{1.0F, 1.0F, 0.0F, 0.0F};

      for (int c = 0; c < StringCutFx.BATCH_CASTS.size(); c++) {
         StringCutFx fx = StringCutFx.BATCH_CASTS.get(c);
         float cancelA = fx.cancelAlpha(pt);
         if (cancelA <= 0.004F) {
            continue;
         }

         float ageSec = Math.max(0.0F, nowSec - fx.bornSec);
         float postSnapSec = fx.postSnapSeconds(pt);
         boolean postSnap = postSnapSec >= 0.0F;
         float tau01 = Mth.clamp(fx.age(pt) / (float)Math.max(1, fx.bindTicks), 0.0F, 1.0F);
         // 瞬间裂空入场包络（0~0.045s 干脆利落，绝不拖泥带水）
         float entryEnv = StringCutFx.smoothstep(0.0F, 0.045F, ageSec);

         if (!postSnap) {
            // ── 蓄弦阶段：贯穿天地达朗贝尔尖锐扭结折线 ──
            float alpha = entryEnv * cancelA;
            List<StringCutPattern.SkyStringSpec> list = fx.topology.strings();
            for (int s = 0; s < list.size() && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; s++) {
               StringCutPattern.SkyStringSpec spec = list.get(s);
               Vec3 anchor = spec.isBoundary() || spec.targetSlot() >= fx.boundTargets.size()
                  ? spec.fixedAnchor()
                  : fx.boundTargets.get(spec.targetSlot()).interpCenter(pt);
               int ptCount = StringCutPattern.buildKinkPolyline(spec, anchor, tau01, ageSec, highDetailKinks, StringCutFx.POLY_SCRATCH);
               int kind = spec.isBoundary() ? StringCutPattern.SEG_KIND_BOUNDARY : StringCutPattern.SEG_KIND_PRIMARY;
               float packedMetaW = kind + Mth.clamp(spec.seed01(), 0.001F, 0.999F);
               for (int p = 0; p + 1 < ptCount && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; p++) {
                  if (appendClippedSegment(
                     frame, StringCutFx.POLY_SCRATCH[p], StringCutFx.POLY_SCRATCH[p + 1],
                     spec.deficitPx(), alpha, tau01, 0.0F, spec.ksDirSign(), packedMetaW,
                     screenW, screenH, segCount, boundsBox
                  )) {
                     segCount++;
                  }
               }
            }

            // ── 蓄弦期同步悬浮 1~2 枚立体扭曲「闭合宇宙弦环（Cosmic String Loop）」+ 持续微四极引力波，第一眼即同现两种基础构型！ ──
            int[] sortedPre = fx.topology.sortedInputIndices();
            int preLoopLimit = Math.min(sortedPre.length, 2);
            for (int r = 0; r < preLoopLimit && loopCount < StringCutPattern.MAX_LOOPS; r++) {
               int inputIdx = sortedPre[r];
               StringCutFx.BoundTarget bt = fx.boundTargets.get(inputIdx);
               StringCutPattern.ReconnectLoopSpec lSpec = fx.topology.loopSpecsByInput()[inputIdx];
               // 悬浮在目标斜上方 +1.5~2.4m 半空，清晰叠在树冠与天空前且不挡生物本体双像
               float lift = (1.55F + 0.85F * lSpec.seed01()) * fx.visualScale;
               Vec3 hoverCenter = bt.interpCenter(pt).add(0.0, lift, 0.0);
               Vector3f rel = frame.rel(hoverCenter);

               float baseR = lSpec.initialRadius() * (0.76F + 0.14F * (float)Math.sin(ageSec * 7.2 + lSpec.seed01() * Mth.TWO_PI));
               float phi = lSpec.seed01() * Mth.TWO_PI + ageSec * (6.2F + 4.8F * tau01);
               // 周期性温和 Cusp 尖点微闪与循环外扩的透明四极引力波涟漪
               float cuspPulse = (float)Math.pow(0.5 + 0.5 * Math.cos(phi * 1.45), 14.0) * (0.35F + 0.45F * tau01) * alpha;
               float gwCycle = (ageSec * 1.15F + lSpec.seed01()) % 1.0F;
               float gwR = Mth.lerp(gwCycle, baseR * 0.75F, lSpec.maxGwRadius() * 0.68F);
               float gwStr = (float)Math.sin(Math.PI * gwCycle) * (0.48F + 0.28F * tau01) * alpha;

               float boundR = Math.max(baseR * 1.75F, gwR * 1.24F) + 0.55F;
               if (!expandBoundsForSphere(frame, rel, boundR, aspect, projFy, boundsBox)) {
                  continue;
               }
               int base = loopCount * 4;
               StringCutFx.BUF_LOOP_CENTER_RAD[base] = rel.x;
               StringCutFx.BUF_LOOP_CENTER_RAD[base + 1] = rel.y;
               StringCutFx.BUF_LOOP_CENTER_RAD[base + 2] = rel.z;
               StringCutFx.BUF_LOOP_CENTER_RAD[base + 3] = baseR;

               StringCutFx.BUF_LOOP_BASIS_U[base] = (float)lSpec.basisU().x;
               StringCutFx.BUF_LOOP_BASIS_U[base + 1] = (float)lSpec.basisU().y;
               StringCutFx.BUF_LOOP_BASIS_U[base + 2] = (float)lSpec.basisU().z;
               StringCutFx.BUF_LOOP_BASIS_U[base + 3] = gwR;

               StringCutFx.BUF_LOOP_BASIS_V[base] = (float)lSpec.basisV().x;
               StringCutFx.BUF_LOOP_BASIS_V[base + 1] = (float)lSpec.basisV().y;
               StringCutFx.BUF_LOOP_BASIS_V[base + 2] = (float)lSpec.basisV().z;
               StringCutFx.BUF_LOOP_BASIS_V[base + 3] = phi;

               StringCutFx.BUF_LOOP_STATE[base] = alpha * 0.94F;
               StringCutFx.BUF_LOOP_STATE[base + 1] = cuspPulse;
               StringCutFx.BUF_LOOP_STATE[base + 2] = gwStr;
               StringCutFx.BUF_LOOP_STATE[base + 3] = lSpec.seed01();
               loopCount++;
            }
         } else {
            // ── 崩断后阶段：< O > 拓扑重连左右弹开分支 + 解析 3D 闭合宇宙弦环 + 四极引力波涟漪 ──
            float snapFlash = (float)Math.exp(-postSnapSec * 9.2) * cancelA;
            maxSnapShear = Math.max(maxSnapShear, snapFlash);

            // 1) 重连弹开分支（0 ~ 0.42s 高速向两侧崩裂撤离）
            float recoilAlpha = (1.0F - StringCutFx.smoothstep(0.14F, 0.44F, postSnapSec)) * cancelA;
            if (recoilAlpha > 0.005F && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS) {
               List<StringCutPattern.SkyStringSpec> list = fx.topology.strings();
               // 成对遍历各目标的 (branch 0, branch 1) 执行真实拓扑交叉拼接 <  O  >
               int pairCount = fx.boundTargets.size();
               for (int t = 0; t < pairCount && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; t++) {
                  int idx0 = t * 2;
                  int idx1 = t * 2 + 1;
                  if (idx1 >= list.size()) {
                     break;
                  }
                  StringCutPattern.SkyStringSpec s0 = list.get(idx0);
                  StringCutPattern.SkyStringSpec s1 = list.get(idx1);
                  if (s0.isBoundary() || s1.isBoundary()) {
                     continue;
                  }
                  StringCutPattern.ReconnectLoopSpec lSpec = fx.topology.loopSpecsByInput()[s0.targetSlot()];
                  Vec3 center = fx.boundTargets.get(s0.targetSlot()).interpCenter(pt);
                  StringCutPattern.buildIntercommutationBranches(s0, s1, lSpec, center, postSnapSec, StringCutFx.RECOIL_LEFT_SCRATCH, StringCutFx.RECOIL_RIGHT_SCRATCH);

                  float packedL = StringCutPattern.SEG_KIND_PRIMARY + Mth.clamp(s0.seed01(), 0.001F, 0.999F);
                  float packedR = StringCutPattern.SEG_KIND_PRIMARY + Mth.clamp(s1.seed01(), 0.001F, 0.999F);
                  for (int p = 0; p < 2 && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; p++) {
                     if (appendClippedSegment(
                        frame, StringCutFx.RECOIL_LEFT_SCRATCH[p], StringCutFx.RECOIL_LEFT_SCRATCH[p + 1],
                        s0.deficitPx() * (0.75F + 0.55F * snapFlash), recoilAlpha, 1.0F, snapFlash, s0.ksDirSign(), packedL,
                        screenW, screenH, segCount, boundsBox
                     )) {
                        segCount++;
                     }
                  }
                  for (int p = 0; p < 2 && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; p++) {
                     if (appendClippedSegment(
                        frame, StringCutFx.RECOIL_RIGHT_SCRATCH[p], StringCutFx.RECOIL_RIGHT_SCRATCH[p + 1],
                        s1.deficitPx() * (0.75F + 0.55F * snapFlash), recoilAlpha, 1.0F, snapFlash, s1.ksDirSign(), packedR,
                        screenW, screenH, segCount, boundsBox
                     )) {
                        segCount++;
                     }
                  }
               }

               // 单挑远侧边界弦同样柔和弹散淡出
               for (int s = 0; s < list.size() && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; s++) {
                  StringCutPattern.SkyStringSpec spec = list.get(s);
                  if (!spec.isBoundary()) {
                     continue;
                  }
                  int ptCount = StringCutPattern.buildKinkPolyline(spec, spec.fixedAnchor(), 1.0F, ageSec + postSnapSec * 2.5F, false, StringCutFx.POLY_SCRATCH);
                  float packedB = StringCutPattern.SEG_KIND_BOUNDARY + Mth.clamp(spec.seed01(), 0.001F, 0.999F);
                  for (int p = 0; p + 1 < ptCount && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; p++) {
                     if (appendClippedSegment(
                        frame, StringCutFx.POLY_SCRATCH[p], StringCutFx.POLY_SCRATCH[p + 1],
                        spec.deficitPx(), recoilAlpha * 0.85F, 1.0F, snapFlash * 0.65F, spec.ksDirSign(), packedB,
                        screenW, screenH, segCount, boundsBox
                     )) {
                        segCount++;
                     }
                  }
               }
            }

            // 2) 解析 3D 闭合宇宙弦环（0 ~ 0.96s 剧烈扭曲坍缩 + 2 拍强 Cusp 尖点针芒）+ 强四极透明引力波（0 ~ 1.28s 扩散）
            if (postSnapSec <= 1.32F && loopCount < StringCutPattern.MAX_LOOPS) {
               int[] sorted = fx.topology.sortedInputIndices();
               for (int r = 0; r < sorted.length && loopCount < StringCutPattern.MAX_LOOPS; r++) {
                  int inputIdx = sorted[r];
                  StringCutFx.BoundTarget bt = fx.boundTargets.get(inputIdx);
                  if (!bt.hitConfirmed && !fx.showcaseMode) {
                     continue;
                  }
                  StringCutPattern.ReconnectLoopSpec lSpec = fx.topology.loopSpecsByInput()[inputIdx];
                  Vec3 center = bt.interpCenter(pt);
                  Vector3f rel = frame.rel(center);

                  // 环半径演化：0~0.06s 瞬间甩开 → 0.06~0.94s 剧烈加速收缩归零（足够清晰可见、不被瞬间吞没）
                  float openT = StringCutFx.smoothstep(0.0F, 0.060F, postSnapSec);
                  float collapseU = Mth.clamp((postSnapSec - 0.05F) / 0.88F, 0.0F, 1.0F);
                  float curLoopR = collapseU >= 0.999F
                     ? 0.0F
                     : lSpec.initialRadius() * Mth.lerp(openT, 0.42F, 1.0F) * (1.0F - (float)Math.pow(collapseU, 1.42));
                  float loopAlpha = (curLoopR > 0.03F)
                     ? (openT * (1.0F - StringCutFx.smoothstep(0.86F, 1.0F, collapseU)) * cancelA)
                     : 0.0F;

                  // 相对论振荡相位随收缩急剧加速
                  float phi = lSpec.seed01() * Mth.TWO_PI + postSnapSec * 8.2F + collapseU * collapseU * 15.0F;

                  // 两拍准直 Cusp 尖点爆发：甩环初生尖点（0.12s）+ 坍缩湮灭高潮尖点（0.86s）
                  float cusp1 = (float)Math.exp(-Math.pow((postSnapSec - 0.12F) / 0.060F, 2.0)) * 0.90F;
                  float cusp2 = (float)Math.exp(-Math.pow((postSnapSec - 0.86F) / 0.075F, 2.0)) * 1.00F;
                  float cuspFlash = Math.min(1.0F, (cusp1 + cusp2) * cancelA);

                  // 四极（+ / ×）纯透明引力波：0 ~ 1.26s 持续向外传播，让草地与树木清晰拉伸压缩
                  float gwProg = Mth.clamp(postSnapSec / 1.26F, 0.0F, 1.0F);
                  float gwR = Mth.lerp((float)Math.pow(gwProg, 0.76), 0.55F, lSpec.maxGwRadius());
                  float gwStrength = StringCutFx.smoothstep(0.0F, 0.06F, gwProg)
                     * (1.0F - StringCutFx.smoothstep(0.48F, 1.0F, gwProg))
                     * cancelA;

                  if (loopAlpha <= 0.004F && cuspFlash <= 0.004F && gwStrength <= 0.004F) {
                     continue;
                  }

                  float boundR = Math.max(curLoopR * 1.75F, gwR * 1.24F) + 0.60F;
                  if (!expandBoundsForSphere(frame, rel, boundR, aspect, projFy, boundsBox)) {
                     continue;
                  }

                  int base = loopCount * 4;
                  StringCutFx.BUF_LOOP_CENTER_RAD[base] = rel.x;
                  StringCutFx.BUF_LOOP_CENTER_RAD[base + 1] = rel.y;
                  StringCutFx.BUF_LOOP_CENTER_RAD[base + 2] = rel.z;
                  StringCutFx.BUF_LOOP_CENTER_RAD[base + 3] = Math.max(curLoopR, cuspFlash > 0.02F ? 0.18F : 0.0F);

                  StringCutFx.BUF_LOOP_BASIS_U[base] = (float)lSpec.basisU().x;
                  StringCutFx.BUF_LOOP_BASIS_U[base + 1] = (float)lSpec.basisU().y;
                  StringCutFx.BUF_LOOP_BASIS_U[base + 2] = (float)lSpec.basisU().z;
                  StringCutFx.BUF_LOOP_BASIS_U[base + 3] = gwR;

                  StringCutFx.BUF_LOOP_BASIS_V[base] = (float)lSpec.basisV().x;
                  StringCutFx.BUF_LOOP_BASIS_V[base + 1] = (float)lSpec.basisV().y;
                  StringCutFx.BUF_LOOP_BASIS_V[base + 2] = (float)lSpec.basisV().z;
                  StringCutFx.BUF_LOOP_BASIS_V[base + 3] = phi;

                  StringCutFx.BUF_LOOP_STATE[base] = loopAlpha;
                  StringCutFx.BUF_LOOP_STATE[base + 1] = cuspFlash;
                  StringCutFx.BUF_LOOP_STATE[base + 2] = gwStrength;
                  StringCutFx.BUF_LOOP_STATE[base + 3] = lSpec.seed01();
                  loopCount++;
               }
            }
         }
      }

      StringCutFx.lastBatchedSegCount = segCount;
      StringCutFx.lastBatchedLoopCount = loopCount;
      if (segCount <= 0 && loopCount <= 0) {
         return;
      }

      globalMinU = Mth.clamp(boundsBox[0], 0.0F, 1.0F);
      globalMinV = Mth.clamp(boundsBox[1], 0.0F, 1.0F);
      globalMaxU = Mth.clamp(boundsBox[2], 0.0F, 1.0F);
      globalMaxV = Mth.clamp(boundsBox[3], 0.0F, 1.0F);
      if (globalMaxU <= globalMinU + 1.0E-4F || globalMaxV <= globalMinV + 1.0E-4F) {
         return;
      }

      final int finalSegs = segCount;
      final int finalLoops = loopCount;
      final float qualityTier = (float)quality.preset().ordinal();
      final float finalSnapShear = maxSnapShear;
      final float bMinU = globalMinU;
      final float bMinV = globalMinV;
      final float bMaxU = globalMaxU;
      final float bMaxV = globalMaxV;
      final float camFx = (float)(cam.x - Math.floor(cam.x / 64.0) * 64.0);
      final float camFy = (float)(cam.y - Math.floor(cam.y / 64.0) * 64.0);
      final float camFz = (float)(cam.z - Math.floor(cam.z / 64.0) * 64.0);
      final float phase = StellarisPhaseState.bladePhase();
      final float relic = StellarisPhaseState.relicPulseEnergy();

      out.add(StellarisPass.scene(
         () -> StellarisShaders.stringCut,
         shader -> {
            shader.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(frameSeq & 4095));
            shader.safeGetUniform("BladePhase").set(phase, relic, 0.0F, 0.0F);
            shader.safeGetUniform("StringMeta").set((float)finalSegs, (float)finalLoops, qualityTier, finalSnapShear);
            shader.safeGetUniform("ScreenBounds").set(bMinU, bMinV, bMaxU, bMaxV);
         },
         programId -> {
            StellarisPipeline.uploadVec4Array(programId, "SegA", StringCutFx.BUF_SEG_A);
            StellarisPipeline.uploadVec4Array(programId, "SegB", StringCutFx.BUF_SEG_B);
            StellarisPipeline.uploadVec4Array(programId, "SegMeta", StringCutFx.BUF_SEG_META);
            StellarisPipeline.uploadVec4Array(programId, "LoopCenterRad", StringCutFx.BUF_LOOP_CENTER_RAD);
            StellarisPipeline.uploadVec4Array(programId, "LoopBasisU", StringCutFx.BUF_LOOP_BASIS_U);
            StellarisPipeline.uploadVec4Array(programId, "LoopBasisV", StringCutFx.BUF_LOOP_BASIS_V);
            StellarisPipeline.uploadVec4Array(programId, "LoopState", StringCutFx.BUF_LOOP_STATE);
         }
      ));
   }

   /**
    * 对单条 3D 线段执行严格视图空间近平面裁剪（{@code -viewZ >= 0.12m}）、透视投影与屏幕 AABB 剔除，
    * 并写入 {@code SegA / SegB / SegMeta} 缓冲区（{@code z} 存 {@code 1 / -viewZ} 保证百格长弦零深度漂移）。
    */
   private static boolean appendClippedSegment(
      FxFrame frame,
      Vec3 worldA,
      Vec3 worldB,
      float deficitPx,
      float alpha,
      float tension,
      float snapFlash,
      float ksDirSign,
      float packedMetaW,
      float screenW,
      float screenH,
      int slot,
      float[] boundsBox
   ) {
      float ax = (float)(worldA.x - frame.camera.x);
      float ay = (float)(worldA.y - frame.camera.y);
      float az = (float)(worldA.z - frame.camera.z);
      float bx = (float)(worldB.x - frame.camera.x);
      float by = (float)(worldB.y - frame.camera.y);
      float bz = (float)(worldB.z - frame.camera.z);

      frame.view.transform(StringCutFx.TMP_VIEW_A.set(ax, ay, az, 1.0F));
      frame.view.transform(StringCutFx.TMP_VIEW_B.set(bx, by, bz, 1.0F));
      float vzA = -StringCutFx.TMP_VIEW_A.z;
      float vzB = -StringCutFx.TMP_VIEW_B.z;

      if (vzA < StringCutFx.NEAR_CLIP && vzB < StringCutFx.NEAR_CLIP) {
         return false;
      }
      if (vzA < StringCutFx.NEAR_CLIP) {
         float t = (StringCutFx.NEAR_CLIP - vzA) / Math.max(1.0E-5F, vzB - vzA);
         ax = Mth.lerp(t, ax, bx);
         ay = Mth.lerp(t, ay, by);
         az = Mth.lerp(t, az, bz);
         vzA = StringCutFx.NEAR_CLIP;
      } else if (vzB < StringCutFx.NEAR_CLIP) {
         float t = (StringCutFx.NEAR_CLIP - vzB) / Math.max(1.0E-5F, vzA - vzB);
         bx = Mth.lerp(t, bx, ax);
         by = Mth.lerp(t, by, ay);
         bz = Mth.lerp(t, bz, az);
         vzB = StringCutFx.NEAR_CLIP;
      }

      frame.viewProjection.transform(StringCutFx.TMP_CLIP_A.set(ax, ay, az, 1.0F));
      frame.viewProjection.transform(StringCutFx.TMP_CLIP_B.set(bx, by, bz, 1.0F));
      if (StringCutFx.TMP_CLIP_A.w <= 1.0E-4F || StringCutFx.TMP_CLIP_B.w <= 1.0E-4F) {
         return false;
      }

      float uA = (StringCutFx.TMP_CLIP_A.x / StringCutFx.TMP_CLIP_A.w) * 0.5F + 0.5F;
      float vA = (StringCutFx.TMP_CLIP_A.y / StringCutFx.TMP_CLIP_A.w) * 0.5F + 0.5F;
      float uB = (StringCutFx.TMP_CLIP_B.x / StringCutFx.TMP_CLIP_B.w) * 0.5F + 0.5F;
      float vB = (StringCutFx.TMP_CLIP_B.y / StringCutFx.TMP_CLIP_B.w) * 0.5F + 0.5F;
      if (!Float.isFinite(uA) || !Float.isFinite(vA) || !Float.isFinite(uB) || !Float.isFinite(vB)) {
         return false;
      }

      float padU = (deficitPx * 1.55F + 24.0F) / screenW;
      float padV = (deficitPx * 1.55F + 24.0F) / screenH;
      float minU = Math.min(uA, uB) - padU;
      float maxU = Math.max(uA, uB) + padU;
      float minV = Math.min(vA, vB) - padV;
      float maxV = Math.max(vA, vB) + padV;
      if (maxU < 0.0F || minU > 1.0F || maxV < 0.0F || minV > 1.0F) {
         return false;
      }

      int base = slot * 4;
      StringCutFx.BUF_SEG_A[base] = uA;
      StringCutFx.BUF_SEG_A[base + 1] = vA;
      StringCutFx.BUF_SEG_A[base + 2] = 1.0F / Math.max(StringCutFx.NEAR_CLIP, vzA);
      StringCutFx.BUF_SEG_A[base + 3] = deficitPx;

      StringCutFx.BUF_SEG_B[base] = uB;
      StringCutFx.BUF_SEG_B[base + 1] = vB;
      StringCutFx.BUF_SEG_B[base + 2] = 1.0F / Math.max(StringCutFx.NEAR_CLIP, vzB);
      StringCutFx.BUF_SEG_B[base + 3] = alpha;

      StringCutFx.BUF_SEG_META[base] = tension;
      StringCutFx.BUF_SEG_META[base + 1] = snapFlash;
      StringCutFx.BUF_SEG_META[base + 2] = ksDirSign;
      StringCutFx.BUF_SEG_META[base + 3] = packedMetaW;

      boundsBox[0] = Math.min(boundsBox[0], Math.max(0.0F, minU));
      boundsBox[1] = Math.min(boundsBox[1], Math.max(0.0F, minV));
      boundsBox[2] = Math.max(boundsBox[2], Math.min(1.0F, maxU));
      boundsBox[3] = Math.max(boundsBox[3], Math.min(1.0F, maxV));
      return true;
   }

   /** 为 3D 闭合弦环与四极引力波球面扩张总屏幕包围盒（相机处于波前球内时安全全屏覆盖）。 */
   private static boolean expandBoundsForSphere(
      FxFrame frame,
      Vector3f rel,
      float boundR,
      float aspect,
      float projFy,
      float[] boundsBox
   ) {
      float dist = rel.length();
      if (dist <= boundR * 1.25F) {
         boundsBox[0] = 0.0F;
         boundsBox[1] = 0.0F;
         boundsBox[2] = 1.0F;
         boundsBox[3] = 1.0F;
         return true;
      }
      frame.viewProjection.transform(StringCutFx.TMP_CLIP_A.set(rel.x, rel.y, rel.z, 1.0F));
      if (StringCutFx.TMP_CLIP_A.w <= 0.05F) {
         return false;
      }
      float su = (StringCutFx.TMP_CLIP_A.x / StringCutFx.TMP_CLIP_A.w) * 0.5F + 0.5F;
      float sv = (StringCutFx.TMP_CLIP_A.y / StringCutFx.TMP_CLIP_A.w) * 0.5F + 0.5F;
      float radV = Math.min(1.5F, (boundR / Math.max(0.25F, StringCutFx.TMP_CLIP_A.w)) * projFy * 0.62F + 0.04F);
      float radU = radV / Math.max(0.25F, aspect);
      if (su + radU < 0.0F || su - radU > 1.0F || sv + radV < 0.0F || sv - radV > 1.0F) {
         return false;
      }
      boundsBox[0] = Math.min(boundsBox[0], Math.max(0.0F, su - radU));
      boundsBox[1] = Math.min(boundsBox[1], Math.max(0.0F, sv - radV));
      boundsBox[2] = Math.max(boundsBox[2], Math.min(1.0F, su + radU));
      boundsBox[3] = Math.max(boundsBox[3], Math.min(1.0F, sv + radV));
      return true;
   }

   // ─────────────────────────── 5. 崩断后 3D 活体 STRING_SLICE 四瓣刚体滑移碎裂 ───────────────────────────

   private static void ensureShatterUploaded(StringCutFx fx, FxFrame frame) {
      int frameSeq = StellarisManager.renderFrameSeq();
      if (fx.builtShatterFrameSeq == frameSeq) {
         return;
      }
      fx.builtShatterFrameSeq = frameSeq;
      fx.shatterUploadedThisFrame = false;
      if (!fx.isPostSnap() || !StellarisShaders.shatterReady()) {
         return;
      }

      float pt = frame.partialTick;
      float postTicks = Math.max(0.0F, fx.age(pt) - fx.snapTick);
      float cancelA = fx.cancelAlpha(pt);
      if (postTicks > StringCutFx.SHATTER_KILL_TICKS + 0.5F || cancelA <= 0.004F) {
         return;
      }

      fx.shatterRenderer.beginFrame();
      boolean anyAdded = false;
      for (int i = 0; i < fx.boundTargets.size(); i++) {
         StringCutFx.BoundTarget bt = fx.boundTargets.get(i);
         if (bt.capturedMesh == null) {
            continue;
         }
         if (!bt.hitConfirmed && !fx.showcaseMode) {
            continue;
         }
         boolean fullKillShatter = (bt.killed && !bt.preserveDeath) || bt.showcaseVirtual;
         int dur = fullKillShatter ? StringCutFx.SHATTER_KILL_TICKS : StringCutFx.SHATTER_ECHO_TICKS;
         if (postTicks > dur) {
            continue;
         }
         float progress = Mth.clamp(postTicks / (float)dur, 0.0F, 1.0F);
         boolean holoOnly = !fullKillShatter;
         float alpha = (fullKillShatter ? 1.0F : (bt.killed ? 0.78F : 0.62F)) * cancelA;
         float eScale = fullKillShatter ? 1.18F : 0.92F;
         fx.shatterRenderer.addStringSlice(
            frame,
            bt.capturedMesh,
            bt.interpFeet(pt),
            bt.toShatterPlanes(holoOnly),
            progress,
            eScale,
            alpha
         );
         anyAdded = true;
      }
      fx.shatterUploadedThisFrame = anyAdded && fx.shatterRenderer.finishAndUpload();
   }

   static boolean renderCustomBody(StringCutFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ensureShatterUploaded(fx, frame);
      if (!fx.shatterUploadedThisFrame) {
         return false;
      }
      return fx.shatterRenderer.drawBody(frame, ctx, 1.15F);
   }

   static boolean renderCustomHdr(StringCutFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ensureShatterUploaded(fx, frame);
      if (!fx.shatterUploadedThisFrame) {
         return false;
      }
      return fx.shatterRenderer.drawHdr(frame, ctx, 1.15F);
   }

   // ─────────────────────────── 6. 光学与 D3 STRING_SNAP 冲击帧贡献 ───────────────────────────

   static void contributeOptics(StringCutFx fx, FxFrame frame, StellarisOpticsState optics) {
      float postSec = fx.postSnapSeconds(frame.partialTick);
      if (postSec < 0.0F || postSec > 1.05F) {
         return;
      }
      float dist = (float)frame.camera.distanceTo(fx.focusPos);
      float distAtten = 1.0F - StringCutFx.smoothstep(22.0F, 80.0F, dist);
      float cancelA = fx.cancelAlpha(frame.partialTick);
      if (distAtten <= 0.01F || cancelA <= 0.01F) {
         return;
      }

      float snapEnv = (float)Math.exp(-postSec * 8.5) * distAtten * cancelA;
      float cuspEnv = (float)Math.exp(-Math.pow((postSec - 0.86F) / 0.080F, 2.0)) * distAtten * cancelA;
      float peakEnv = Math.max(snapEnv, cuspEnv * 0.78F);

      // 不再在白昼蓝天铺全屏半调网点（改为 st_string_cut 局部法向剪切错位 + 世界锁刻面斩痕 + 干脆光学色散与微收束）
      if (peakEnv > 0.02F) {
         float phase = StellarisPhaseState.bladePhase();
         int streakRgb = StringCutFx.blendRgb(0xB8F6FF, 0xE8AEFF, phase * 0.45F);
         // 高阈值（2.35）确保仅奇点白芯与 Cusp 尖点爆发唤起冷冽变形星芒
         optics.addAnamorphicStreak(0.68F * peakEnv, 2.35F, streakRgb);
         optics.addAberration(0.22F * snapEnv);
         float[] focusUv = frame.screenUv(fx.focusPos);
         if (focusUv != null) {
            optics.addZoomBlur(0.055F * snapEnv, focusUv);
         }
         optics.addVignette(0x040A1E, 0.10F * snapEnv);
         optics.enableAutoExposure(0.32F * peakEnv, 0.66F, 0.54F, 0.45F);
      }
   }

   static float shake(StringCutFx fx, FxFrame frame) {
      float postSec = fx.postSnapSeconds(frame.partialTick);
      if (postSec < 0.0F || postSec > 0.30F) {
         return 0.0F;
      }
      float dist = (float)frame.camera.distanceTo(fx.focusPos);
      float atten = 1.0F - StringCutFx.smoothstep(14.0F, 56.0F, dist);
      return (float)Math.exp(-postSec * 12.0) * 0.24F * atten * fx.cancelAlpha(frame.partialTick);
   }

}
