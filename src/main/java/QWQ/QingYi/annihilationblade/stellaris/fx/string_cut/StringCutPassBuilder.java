package QWQ.QingYi.annihilationblade.stellaris.fx.string_cut;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisClock;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisRippleRequest;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.audio.AudioSilencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.pattern.StringCutPattern;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisEntityMeshCapture;
/**
 * SE 2「宇宙弦切 2.0 · 次元裁界」四幕运动学曲线、Stage 4 全屏 3D 多板块位移 Pass、
 * Stage 4c Verlet 物理涟漪、纯深空 TBO 粒子与镜头光学执行器（Step 9.5 跨代重铸）。
 */
@OnlyIn(Dist.CLIENT)
final class StringCutPassBuilder {
   /** 单道 3D 切割平面经四幕运动学求值后的统一帧状态（供 3D 裂幕几何与全屏 3D 板块位移 100% 同步共享）。 */
   static final class PlaneKinematics {
      float alpha;
      float sweepReach;
      float slipPx;
      /** >0 为全屏真实裂口半宽；<0 为仅天空保留的裂天银河余韵隙半宽。 */
      float gapHalfPx;
      float seamGlow;
      float tension;
      float flash;
      float riftHalfWidthM;
      float riftOpenNorm;
   }

   private StringCutPassBuilder() {
   }

   // ─────────────────────────── 1. 四幕统一运动学内核（3D 裂幕与全屏板块位移 100% 同源） ───────────────────────────

   static void evalPlaneKinematics(
      StringCutPattern.SeverPlaneSpec spec,
      float tau01,
      float bindDurSec,
      boolean postSnap,
      float postSec,
      float cancelA,
      boolean ownsMasterSlip,
      PlaneKinematics out
   ) {
      out.alpha = 0.0F;
      out.sweepReach = 0.0F;
      out.slipPx = 0.0F;
      out.gapHalfPx = 0.0F;
      out.seamGlow = 0.0F;
      out.tension = 0.0F;
      out.flash = 0.0F;
      out.riftHalfWidthM = 0.0F;
      out.riftOpenNorm = 0.0F;

      if (cancelA <= 0.004F) {
         return;
      }
      boolean isMaster = spec.isMaster();
      float sign = (spec.seed01() >= 0.5F) ? 1.0F : -1.0F;
      float masterMul = (isMaster && !ownsMasterSlip) ? 0.35F : 1.0F;

      if (!postSnap) {
         // ── 第一幕（副切面 0.02..0.54 逐拍连斩）与第二幕（主切面 0.58..1.00 贯天降临） ──
         float dtSinceReveal = (tau01 - spec.revealNorm()) * bindDurSec;
         if (dtSinceReveal <= 0.0F) {
            return;
         }
         float sweepDur = isMaster ? 0.135F : 0.085F;
         float sweep = StringCutFx.smoothstep(0.0F, sweepDur, dtSinceReveal);
         float burst = (float)Math.exp(-Math.max(0.0F, dtSinceReveal - sweepDur * 0.45F) * (isMaster ? 7.5F : 11.5F));
         float crit = StringCutFx.smoothstep(0.76F, 1.0F, tau01);

         out.alpha = StringCutFx.smoothstep(0.0F, 0.032F, dtSinceReveal) * cancelA;
         out.sweepReach = sweep * 1.15F;
         out.tension = Mth.clamp(0.35F + 0.65F * tau01, 0.0F, 1.0F);
         out.flash = burst * (isMaster ? 0.85F : 0.65F);

         if (isMaster) {
            // 主刀在第二幕横贯天地蓄势，轻微错位 10~18px 预告即将到来的次元裁界
            out.slipPx = sign * (10.0F + 14.0F * burst + 8.0F * crit) * spec.slipScale() * masterMul;
            out.gapHalfPx = (3.0F + 7.5F * burst + 3.2F * crit) * masterMul;
            out.seamGlow = 0.85F + 0.55F * burst + 0.40F * crit;
            out.riftHalfWidthM = 0.18F + 0.24F * burst + 0.14F * crit;
            out.riftOpenNorm = 0.25F + 0.42F * burst + 0.22F * crit;
         } else {
            // 副刀初斩瞬间撕开 16~24px 局部空间错位，0.18s 内绷紧成锋利蓄力星隙
            out.slipPx = sign * (2.5F + 19.5F * burst) * spec.slipScale();
            out.gapHalfPx = 1.6F + 6.8F * burst;
            out.seamGlow = 0.52F + 0.72F * burst + 0.28F * crit;
            out.riftHalfWidthM = 0.095F + 0.22F * burst;
            out.riftOpenNorm = 0.14F + 0.54F * burst;
         }
         return;
      }

      // ── 第三幕（0.00..0.34s 终极 Money Shot：多板块大错位 + 宽阔极夜星海裂谷定格） ──
      float cStart = StringCutGeometryBuilder.CLOSURE_START_SEC;
      float cEnd = StringCutGeometryBuilder.CLOSURE_END_SEC;

      if (postSec < cStart) {
         float ripIn = StringCutFx.smoothstep(0.0F, 0.055F, postSec);
         float impactFlash = (float)Math.exp(-postSec * 14.0F);
         out.alpha = cancelA;
         out.sweepReach = 1.20F;
         out.tension = 1.0F;
         out.flash = impactFlash;

         if (isMaster) {
            out.slipPx = sign * Mth.lerp(ripIn, 16.0F, 54.0F) * spec.slipScale() * masterMul;
            out.gapHalfPx = Mth.lerp(ripIn, 6.0F, 28.0F) * masterMul;
            out.seamGlow = 1.25F + 0.45F * impactFlash;
            out.riftHalfWidthM = Mth.lerp(ripIn, 0.26F, 0.78F);
            out.riftOpenNorm = Mth.lerp(ripIn, 0.42F, 1.00F);
         } else {
            out.slipPx = sign * Mth.lerp(ripIn, 6.0F, 22.0F) * spec.slipScale();
            out.gapHalfPx = Mth.lerp(ripIn, 2.5F, 10.5F);
            out.seamGlow = 0.92F + 0.35F * impactFlash;
            out.riftHalfWidthM = Mth.lerp(ripIn, 0.14F, 0.40F);
            out.riftOpenNorm = Mth.lerp(ripIn, 0.30F, 0.88F);
         }
         return;
      }

      // ── 第四幕 A（0.34..0.54s 咔哒三次加速闭合 + 阻尼反向过冲弹回） ──
      if (postSec < 0.56F) {
         float closeT = Mth.clamp((postSec - cStart) / Math.max(0.01F, cEnd - cStart), 0.0F, 1.0F);
         // 三次缓入高速拍合
         float shutCurve = 1.0F - closeT * closeT * closeT;
         // 0.44..0.56s 阻尼反向过冲（-7.8% 机械咔哒锁位质感）
         float bounce = 0.0F;
         if (postSec >= cEnd) {
            float bt = Mth.clamp((postSec - cEnd) / 0.12F, 0.0F, 1.0F);
            bounce = -(float)Math.sin(bt * Math.PI) * (1.0F - bt * 0.45F) * 0.078F;
         }
         float snapGlow = (float)Math.exp(-Math.pow((postSec - cEnd) / 0.048F, 2.0));

         if (isMaster) {
            out.alpha = cancelA;
            out.sweepReach = 1.20F;
            out.slipPx = sign * (54.0F * (shutCurve + bounce)) * spec.slipScale() * masterMul;
            float groundGap = 28.0F * shutCurve * masterMul;
            // 一旦地面完全闭合，用负号无缝切换为仅天空保留的裂天银河隙（14px）！
            out.gapHalfPx = (groundGap > 0.8F) ? groundGap : (-14.5F * masterMul);
            out.seamGlow = 0.72F + 0.95F * snapGlow;
            out.tension = 1.0F;
            out.flash = snapGlow;
            out.riftHalfWidthM = 0.78F * shutCurve;
            out.riftOpenNorm = shutCurve;
         } else {
            float fade = 1.0F - StringCutFx.smoothstep(cEnd, 0.56F, postSec);
            out.alpha = fade * cancelA;
            out.sweepReach = 1.20F;
            out.slipPx = sign * (22.0F * (shutCurve + bounce)) * spec.slipScale();
            out.gapHalfPx = 10.5F * shutCurve;
            out.seamGlow = (0.55F + 0.75F * snapGlow) * fade;
            out.tension = 1.0F;
            out.flash = snapGlow * fade;
            out.riftHalfWidthM = 0.40F * shutCurve;
            out.riftOpenNorm = shutCurve;
         }
         return;
      }

      // ── 第四幕 B（0.56..2.32s：地面已完全复原，仅主平面在天空保留壮丽的裂天银河余韵隙并缓缓拉链愈合！） ──
      if (isMaster && postSec < 2.34F) {
         float healT = StringCutFx.smoothstep(0.62F, 2.30F, postSec);
         float alpha = (1.0F - StringCutFx.smoothstep(1.95F, 2.34F, postSec)) * cancelA;
         if (alpha > 0.004F) {
            out.alpha = alpha;
            out.sweepReach = Mth.lerp(healT, 1.15F, 0.06F);
            out.slipPx = 0.0F;
            // 负值 = 仅作用于天空（isSky），地面零残留！
            out.gapHalfPx = -Mth.lerp(healT, 14.5F, 1.2F) * masterMul;
            out.seamGlow = Mth.lerp(healT, 0.78F, 0.14F);
            out.tension = 0.25F;
            out.flash = 0.0F;
            out.riftHalfWidthM = 0.0F;
            out.riftOpenNorm = 0.0F;
         }
      }
   }

   // ─────────────────────────── 2. 纯深空 TBO 物理粒子（0% 粉紫，蓝青金白星尘） ───────────────────────────

   static void emitParticles(StringCutFx fx, ClientLevel level, StellarisParticles particles) {
      // 纯深空四阶色板（严格 0% 粉紫/洋红）
      int colWhite = 0xF4FDFF;
      int colCyan = 0x1DF5FF;
      int colRoyal = 0x2268FF;
      int colGold = 0xFFD27D;
      int seedInt = (int)(fx.seed ^ (fx.seed >>> 32));

      // 1) 蓄弦期（第一/二幕）：目标穿刺点与地表交点零星锐利蓝白切伦科夫飞针火花
      if (!fx.isPostSnap()) {
         float tau = Mth.clamp(fx.currentAge() / (float)Math.max(1, fx.bindTicks), 0.0F, 1.0F);
         int tCap = Math.min(fx.boundTargets.size(), 6);
         for (int i = 0; i < tCap; i++) {
            if (((fx.currentAge() + i) & 1) != 0 && tau < 0.70F) {
               continue;
            }
            StringCutFx.BoundTarget bt = fx.boundTargets.get(i);
            Vec3 c = bt.interpCenter(1.0F);
            float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + fx.currentAge() * 131 + i * 271);
            float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + fx.currentAge() * 223 + i * 389);
            float h2 = StellarisEntityMeshCapture.hashU32Float(seedInt + fx.currentAge() * 353 + i * 521);
            float az = h0 * Mth.TWO_PI;
            float vy = (h1 - 0.35F) * 0.24F;
            float spd = 0.15F + 0.20F * h2 + 0.10F * tau;
            int col = (h0 > 0.62F) ? colWhite : ((h0 > 0.22F) ? colCyan : colGold);
            particles.spawn(
               c.x + (h0 - 0.5) * 0.18, c.y + (h1 - 0.5) * 0.24, c.z + (h2 - 0.5) * 0.18,
               (float)Math.cos(az) * spd, vy, (float)Math.sin(az) * spd,
               c.x, c.y, c.z, 0.0F, 1.0F, 0.0F,
               0.04F, 0.022F + 0.018F * h2, 0.92F,
               col, (col == colWhite) ? 5.6F : 3.6F,
               4 + (int)(h1 * 4.0F),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               StellarisParticles.Shape.VELOCITY_STREAK
            );
         }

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
               0.15F + 0.18F * h0,
               (float)Math.sin(az) * (0.08F + 0.12F * h1),
               gp.x, gp.y, gp.z, 0.0F, 1.0F, 0.0F,
               0.05F, 0.020F + 0.015F * h1, 0.88F,
               (h1 > 0.35F) ? colCyan : colGold, 4.2F,
               5 + (int)(h0 * 4.0F),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
         return;
      }

      // 2) 第三幕起点（t = snapTick）：沿双切面与地裂口爆发冷锐星白/冰青/皇家蓝/星金星钻与光针
      if (!fx.snapParticlesSpawned) {
         fx.snapParticlesSpawned = true;
         StellarisQuality.Spec spec = StellarisPipeline.INSTANCE.quality().effectiveSpec();
         int totalBudget = switch (spec.preset()) {
            case ULTIMATE -> 160;
            case CINEMATIC -> 120;
            case BALANCED -> 76;
            case FALLBACK -> 28;
         };
         int targetsCount = Math.max(1, fx.boundTargets.size());
         int perTarget = Mth.clamp(totalBudget / targetsCount, 14, 36);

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

               float speed = (0.14F + 0.32F * h1) * fx.visualScale;
               int rgb = switch (k % 5) {
                  case 0 -> colWhite;
                  case 1 -> colGold;
                  case 2 -> colRoyal;
                  default -> colCyan;
               };
               float emit = (k % 5 == 0) ? 7.0F : ((k % 5 == 1) ? 5.2F : 4.6F);
               StellarisParticles.Shape shape = (k % 6 == 0)
                  ? StellarisParticles.Shape.STAR_CORE
                  : ((k % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.VELOCITY_STREAK);

               particles.spawn(
                  c.x + slashDir.x * 0.22 * h2,
                  c.y + slashDir.y * 0.22 * h2,
                  c.z + slashDir.z * 0.22 * h2,
                  (float)(slashDir.x * speed),
                  (float)(slashDir.y * speed + 0.035F * h2),
                  (float)(slashDir.z * speed),
                  c.x, c.y, c.z, 0.0F, 1.0F, 0.0F,
                  0.06F,
                  shape == StellarisParticles.Shape.STAR_CORE ? (0.044F + 0.032F * h2) : (0.026F + 0.022F * h2),
                  0.92F, rgb, emit,
                  10 + (int)(h2 * 11.0F),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  shape
               );
            }
         }
      }

      // 3) 第四幕 A（t = snapTick + 7，咔哒闭合瞬间）：沿主切割平面迸射一轮极精悍高频蓝白/星金空间碎片
      int postTicks = fx.currentAge() - fx.snapTick;
      if (!fx.closureParticlesSpawned && postTicks >= 7) {
         fx.closureParticlesSpawned = true;
         if (!fx.topology.severPlanes().isEmpty()) {
            StringCutPattern.SeverPlaneSpec mp = fx.topology.severPlanes().get(0);
            for (int k = 0; k < 28; k++) {
               float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + k * 313 + 701);
               float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + k * 617 + 919);
               float h2 = StellarisEntityMeshCapture.hashU32Float(seedInt + k * 907 + 1237);
               Vec3 p = mp.origin().add(mp.spanAxis().scale((h0 - 0.5) * 18.0));
               Vec3 vel = mp.planeNormal().scale(((h1 > 0.5F) ? 1.0 : -1.0) * (0.12 + 0.26 * h2))
                  .add(mp.slipTangent().scale((h0 - 0.5) * 0.22));
               particles.spawn(
                  p.x, p.y, p.z,
                  (float)vel.x, (float)vel.y, (float)vel.z,
                  p.x, p.y, p.z, 0.0F, 1.0F, 0.0F,
                  0.05F, 0.028F + 0.022F * h2, 0.94F,
                  (k % 4 == 0) ? colWhite : ((k % 4 == 1) ? colGold : colCyan),
                  (k % 4 == 0) ? 7.4F : 4.8F,
                  8 + (int)(h1 * 8.0F),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  (k % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.VELOCITY_STREAK
               );
            }
         }
      }

      // 4) 第四幕 B（t = snapTick + 22，3D 闭合弦环坍缩至 Cusp 湮灭高潮）：环心迸发白青星爆
      if (!fx.cuspParticlesSpawned && postTicks >= 22) {
         fx.cuspParticlesSpawned = true;
         int cap = Math.min(fx.boundTargets.size(), 6);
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
               float spd = 0.22F + 0.22F * h1;
               particles.spawn(
                  c.x, c.y, c.z,
                  (float)Math.cos(az) * ce * spd,
                  (float)Math.sin(elev) * spd,
                  (float)Math.sin(az) * ce * spd,
                  c.x, c.y, c.z, 0.0F, 1.0F, 0.0F,
                  0.04F, k < 2 ? 0.052F : 0.024F, 0.94F,
                  k < 3 ? colWhite : (k == 3 ? colGold : colCyan),
                  k < 3 ? 8.0F : 4.4F,
                  6 + (int)(h0 * 6.0F),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  k < 2 ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.VELOCITY_STREAK
               );
            }
         }
      }

      // 5) 第四幕余韵（10..42t）：地面 3D 星海疤痕缓缓升起极克制的纯深空漂浮微星尘
      if (postTicks >= 10 && postTicks <= 42 && (postTicks & 1) == 0 && !fx.groundScars.isEmpty()) {
         StringCutFx.GroundScarBase sc = fx.groundScars.get((postTicks / 2) % fx.groundScars.size());
         float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + postTicks * 431 + 17);
         float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + postTicks * 719 + 53);
         float frac = (h0 - 0.5F) * 1.6F * (1.0F - Mth.clamp((postTicks - 10) / 36.0F, 0.0F, 0.92F));
         Vec3 p = sc.centerWorld.add(sc.axisAlong.scale(sc.halfLength * frac)).add(sc.axisUp.scale(0.08));
         particles.spawn(
            p.x, p.y, p.z,
            (float)((h1 - 0.5) * 0.02), 0.045F + 0.045F * h0, (float)((h0 - 0.5) * 0.02),
            p.x, p.y, p.z, 0.0F, 1.0F, 0.0F,
            0.02F, 0.024F + 0.016F * h1, 0.85F,
            (h1 > 0.35F) ? colCyan : colGold, 4.2F,
            12 + (int)(h0 * 10.0F),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            StellarisParticles.Shape.STAR_CORE
         );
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

   // ─────────────────────────── 3. Stage 4 全分辨率双输出 st_string_cut 合批 Pass ───────────────────────────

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
         StringCutFx.lastBatchedPlaneCount = 0;
         StringCutFx.lastBatchedSegCount = 0;
         return;
      }

      // 优先让最新施法排在最前占据主切割平面槽位
      Vec3 cam = frame.camera;
      if (StringCutFx.BATCH_CASTS.size() > 1) {
         StringCutFx.BATCH_CASTS.sort(Comparator.comparingDouble((StringCutFx fx) -> fx.isMasterSlipOwner() ? -1.0 : fx.focusPos.distanceToSqr(cam)));
      }

      float pt = frame.partialTick;
      float nowSec = StellarisClock.renderTimeSeconds();
      float screenW = Math.max(1.0F, (float)frame.width);
      float screenH = Math.max(1.0F, (float)frame.height);

      int planeCount = 0;
      int segCount = 0;
      float maxSnapClosureFlash = 0.0F;
      float[] boundsBox = new float[]{1.0F, 1.0F, 0.0F, 0.0F};
      PlaneKinematics kin = new PlaneKinematics();

      for (int c = 0; c < StringCutFx.BATCH_CASTS.size(); c++) {
         StringCutFx fx = StringCutFx.BATCH_CASTS.get(c);
         float cancelA = fx.cancelAlpha(pt);
         if (cancelA <= 0.004F) {
            continue;
         }

         float ageSec = Math.max(0.0F, nowSec - fx.bornSec);
         float postSec = fx.postSnapSeconds(pt);
         boolean postSnap = postSec >= 0.0F;
         float tau01 = Mth.clamp(fx.age(pt) / (float)Math.max(1, fx.bindTicks), 0.0F, 1.0F);
         float bindDurSec = Math.max(0.10F, fx.bindTicks * 0.05F);
         boolean ownsMaster = fx.isMasterSlipOwner();

         if (postSnap) {
            float clFlash = (float)Math.exp(-Math.pow((postSec - StringCutGeometryBuilder.CLOSURE_END_SEC) / 0.036F, 2.0)) * cancelA;
            maxSnapClosureFlash = Math.max(maxSnapClosureFlash, clFlash);
         }

         // ── 阶段 A：打包最多 6 个真实 3D 世界切割平面（主平面贯通全屏 + 副平面多板块切割） ──
         List<StringCutPattern.SeverPlaneSpec> planes = fx.topology.severPlanes();
         for (int p = 0; p < planes.size() && planeCount < StringCutPattern.MAX_SEVER_PLANES; p++) {
            StringCutPattern.SeverPlaneSpec sp = planes.get(p);
            evalPlaneKinematics(sp, tau01, bindDurSec, postSnap, postSec, cancelA, ownsMaster, kin);
            if (kin.alpha <= 0.004F) {
               continue;
            }
            if (appendSeverPlane(frame, sp, kin, screenW, screenH, planeCount, boundsBox)) {
               planeCount++;
            }
         }

         // ── 阶段 B：打包最多 24 条 Gott (1985) 景深比例无畸变双像弦段 ──
         float entryEnv = StringCutFx.smoothstep(0.0F, 0.045F, ageSec);
         if (!postSnap) {
            float alpha = entryEnv * cancelA;
            List<StringCutPattern.SkyStringSpec> list = fx.topology.strings();
            for (int s = 0; s < list.size() && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; s++) {
               StringCutPattern.SkyStringSpec spec = list.get(s);
               Vec3 anchor = spec.isBoundary() || spec.targetSlot() >= fx.boundTargets.size()
                  ? spec.fixedAnchor()
                  : fx.boundTargets.get(spec.targetSlot()).interpCenter(pt);
               int ptCount = StringCutPattern.buildKinkPolyline(spec, anchor, tau01, ageSec, false, StringCutFx.POLY_SCRATCH);
               int kind = spec.isBoundary() ? StringCutPattern.SEG_KIND_BOUNDARY : StringCutPattern.SEG_KIND_PRIMARY;
               float packedMetaW = kind + Mth.clamp(spec.seed01(), 0.001F, 0.999F);
               for (int k = 0; k + 1 < ptCount && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; k++) {
                  if (appendClippedSegment(
                     frame, StringCutFx.POLY_SCRATCH[k], StringCutFx.POLY_SCRATCH[k + 1],
                     spec.deficitPx(), alpha, tau01, 0.0F, spec.ksDirSign(), packedMetaW,
                     screenW, screenH, segCount, boundsBox
                  )) {
                     segCount++;
                  }
               }
            }
         } else if (postSec < 0.48F) {
            float snapFlash = (float)Math.exp(-postSec * 9.0F) * cancelA;
            float recoilAlpha = (1.0F - StringCutFx.smoothstep(0.18F, 0.48F, postSec)) * cancelA;
            if (recoilAlpha > 0.006F && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS) {
               List<StringCutPattern.SkyStringSpec> list = fx.topology.strings();
               int pairCount = Math.min(fx.boundTargets.size(), 4);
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
                  StringCutPattern.buildIntercommutationBranches(
                     s0, s1, lSpec, center, postSec, StringCutFx.RECOIL_LEFT_SCRATCH, StringCutFx.RECOIL_RIGHT_SCRATCH
                  );
                  float packedL = StringCutPattern.SEG_KIND_RECOIL + Mth.clamp(s0.seed01(), 0.001F, 0.999F);
                  float packedR = StringCutPattern.SEG_KIND_RECOIL + Mth.clamp(s1.seed01(), 0.001F, 0.999F);
                  for (int p = 0; p < 2 && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; p++) {
                     if (appendClippedSegment(
                        frame, StringCutFx.RECOIL_LEFT_SCRATCH[p], StringCutFx.RECOIL_LEFT_SCRATCH[p + 1],
                        s0.deficitPx() * (0.78F + 0.45F * snapFlash), recoilAlpha, 1.0F, snapFlash, s0.ksDirSign(), packedL,
                        screenW, screenH, segCount, boundsBox
                     )) {
                        segCount++;
                     }
                  }
                  for (int p = 0; p < 2 && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; p++) {
                     if (appendClippedSegment(
                        frame, StringCutFx.RECOIL_RIGHT_SCRATCH[p], StringCutFx.RECOIL_RIGHT_SCRATCH[p + 1],
                        s1.deficitPx() * (0.78F + 0.45F * snapFlash), recoilAlpha, 1.0F, snapFlash, s1.ksDirSign(), packedR,
                        screenW, screenH, segCount, boundsBox
                     )) {
                        segCount++;
                     }
                  }
               }
            }
         }
      }

      StringCutFx.lastBatchedPlaneCount = planeCount;
      StringCutFx.lastBatchedSegCount = segCount;
      if (planeCount <= 0 && segCount <= 0) {
         return;
      }

      float bMinU = Mth.clamp(boundsBox[0], 0.0F, 1.0F);
      float bMinV = Mth.clamp(boundsBox[1], 0.0F, 1.0F);
      float bMaxU = Mth.clamp(boundsBox[2], 0.0F, 1.0F);
      float bMaxV = Mth.clamp(boundsBox[3], 0.0F, 1.0F);
      if (bMaxU <= bMinU + 1.0E-4F || bMaxV <= bMinV + 1.0E-4F) {
         return;
      }

      final int finalPlanes = planeCount;
      final int finalSegs = segCount;
      final float qualityTier = (float)quality.preset().ordinal();
      final float finalClosureFlash = maxSnapClosureFlash;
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
            shader.safeGetUniform("StringMeta").set((float)finalPlanes, (float)finalSegs, qualityTier, finalClosureFlash);
            shader.safeGetUniform("ScreenBounds").set(bMinU, bMinV, bMaxU, bMaxV);
         },
         programId -> {
            StellarisPipeline.uploadVec4Array(programId, "PlaneOriginLen", StringCutFx.BUF_PLANE_ORIGIN_LEN);
            StellarisPipeline.uploadVec4Array(programId, "PlaneNormalGap", StringCutFx.BUF_PLANE_NORMAL_GAP);
            StellarisPipeline.uploadVec4Array(programId, "PlaneTangentSlip", StringCutFx.BUF_PLANE_TANGENT_SLIP);
            StellarisPipeline.uploadVec4Array(programId, "PlaneScrLine", StringCutFx.BUF_PLANE_SCR_LINE);
            StellarisPipeline.uploadVec4Array(programId, "PlaneState", StringCutFx.BUF_PLANE_STATE);
            StellarisPipeline.uploadVec4Array(programId, "SegA", StringCutFx.BUF_SEG_A);
            StellarisPipeline.uploadVec4Array(programId, "SegB", StringCutFx.BUF_SEG_B);
            StellarisPipeline.uploadVec4Array(programId, "SegMeta", StringCutFx.BUF_SEG_META);
         }
      ));
   }

   /** 将单道 3D 切割平面精确投影至屏幕（带近平面安全裁剪，防切面锚点在相机背后导致投影翻转）并写入数组槽位。 */
   private static boolean appendSeverPlane(
      FxFrame frame,
      StringCutPattern.SeverPlaneSpec sp,
      PlaneKinematics kin,
      float screenW,
      float screenH,
      int slot,
      float[] boundsBox
   ) {
      // 取沿 spanAxis 对称两端点进行视锥近平面安全裁剪，得到绝对可靠的屏幕锚点与像素空间切向方向
      double sampleHalf = Math.min(sp.halfLength(), 22.0);
      Vec3 wA = sp.origin().subtract(sp.spanAxis().scale(sampleHalf));
      Vec3 wB = sp.origin().add(sp.spanAxis().scale(sampleHalf));

      float ax = (float)(wA.x - frame.camera.x);
      float ay = (float)(wA.y - frame.camera.y);
      float az = (float)(wA.z - frame.camera.z);
      float bx = (float)(wB.x - frame.camera.x);
      float by = (float)(wB.y - frame.camera.y);
      float bz = (float)(wB.z - frame.camera.z);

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
      } else if (vzB < StringCutFx.NEAR_CLIP) {
         float t = (StringCutFx.NEAR_CLIP - vzB) / Math.max(1.0E-5F, vzA - vzB);
         bx = Mth.lerp(t, bx, ax);
         by = Mth.lerp(t, by, ay);
         bz = Mth.lerp(t, bz, az);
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

      float dxPx = (uB - uA) * screenW;
      float dyPx = (vB - vA) * screenH;
      float lenPx = (float)Math.hypot(dxPx, dyPx);
      if (lenPx < 1.5F) {
         return false;
      }
      float dirX = dxPx / lenPx;
      float dirY = dyPx / lenPx;

      // 锚点取裁剪后直线最接近屏幕中心 (0.5, 0.5) 的垂足，确保无限延伸的贯天切面在任何视角都不偏出屏幕！
      float midU = 0.5F * (uA + uB);
      float midV = 0.5F * (vA + vB);
      float anchorU = midU;
      float anchorV = midV;
      if (sp.isMaster()) {
         float cxPx = (0.5F - uA) * screenW;
         float cyPx = (0.5F - vA) * screenH;
         float proj = cxPx * dirX + cyPx * dirY;
         anchorU = uA + (dirX * proj) / screenW;
         anchorV = vA + (dirY * proj) / screenH;
      }

      // 主切面与大幅构造错位需覆盖全屏；其余副切面也安全放宽裁剪盒避免切掉长臂与板块滑移
      boundsBox[0] = 0.0F;
      boundsBox[1] = 0.0F;
      boundsBox[2] = 1.0F;
      boundsBox[3] = 1.0F;

      Vector3f relO = frame.rel(sp.origin());
      int base = slot * 4;
      StringCutFx.BUF_PLANE_ORIGIN_LEN[base] = relO.x;
      StringCutFx.BUF_PLANE_ORIGIN_LEN[base + 1] = relO.y;
      StringCutFx.BUF_PLANE_ORIGIN_LEN[base + 2] = relO.z;
      StringCutFx.BUF_PLANE_ORIGIN_LEN[base + 3] = sp.halfLength();

      StringCutFx.BUF_PLANE_NORMAL_GAP[base] = (float)sp.planeNormal().x;
      StringCutFx.BUF_PLANE_NORMAL_GAP[base + 1] = (float)sp.planeNormal().y;
      StringCutFx.BUF_PLANE_NORMAL_GAP[base + 2] = (float)sp.planeNormal().z;
      StringCutFx.BUF_PLANE_NORMAL_GAP[base + 3] = kin.gapHalfPx;

      StringCutFx.BUF_PLANE_TANGENT_SLIP[base] = (float)sp.slipTangent().x;
      StringCutFx.BUF_PLANE_TANGENT_SLIP[base + 1] = (float)sp.slipTangent().y;
      StringCutFx.BUF_PLANE_TANGENT_SLIP[base + 2] = (float)sp.slipTangent().z;
      StringCutFx.BUF_PLANE_TANGENT_SLIP[base + 3] = kin.slipPx;

      StringCutFx.BUF_PLANE_SCR_LINE[base] = anchorU;
      StringCutFx.BUF_PLANE_SCR_LINE[base + 1] = anchorV;
      StringCutFx.BUF_PLANE_SCR_LINE[base + 2] = dirX;
      StringCutFx.BUF_PLANE_SCR_LINE[base + 3] = dirY;

      StringCutFx.BUF_PLANE_STATE[base] = kin.alpha;
      StringCutFx.BUF_PLANE_STATE[base + 1] = kin.sweepReach;
      StringCutFx.BUF_PLANE_STATE[base + 2] = kin.seamGlow;
      StringCutFx.BUF_PLANE_STATE[base + 3] = (sp.isMaster() ? 1.0F : 0.0F) + Mth.clamp(sp.seed01(), 0.002F, 0.94F);
      return true;
   }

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

      float padU = (deficitPx * 2.2F + 28.0F) / screenW;
      float padV = (deficitPx * 2.2F + 28.0F) / screenH;
      float minU = Math.min(uA, uB) - padU;
      float maxU = Math.max(uA, uB) + padU;
      float minV = Math.min(vA, vB) - padV;
      float maxV = Math.max(vA, vB) + padV;
      if (maxU < 0.0F || minU > 1.0F || maxV < 0.0F || minV > 1.0F) {
         return false;
      }

      boundsBox[0] = Math.min(boundsBox[0], minU);
      boundsBox[1] = Math.min(boundsBox[1], minV);
      boundsBox[2] = Math.max(boundsBox[2], maxU);
      boundsBox[3] = Math.max(boundsBox[3], maxV);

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
      return true;
   }

   // ─────────────────────────── 4. Stage 4c RIPPLE GPU 2D Verlet 物理空间涟漪 ───────────────────────────

   static void collectRippleRequests(
      StringCutFx fx,
      FxFrame frame,
      StellarisQuality.Spec quality,
      StellarisRippleRequest out
   ) {
      if (!fx.isPostSnap()) {
         return;
      }
      float pt = frame.partialTick;
      float postSec = fx.postSnapSeconds(pt);
      float cancelA = fx.cancelAlpha(pt);
      if (postSec < StringCutGeometryBuilder.CLOSURE_START_SEC || cancelA <= 0.01F) {
         return;
      }

      // 1) 在咔哒闭合瞬间（0.34s）一次性向 GPU 2D Verlet 波动求解器注入主交点 + 目标交点环形波源脉冲！
      if (!fx.verletImpulseInjected && quality.verletRippleWidth() > 0) {
         fx.verletImpulseInjected = true;
         out.addImpulse(fx.focusPos, 0.055F, 1.25F * fx.heavyOpticsScale + 0.35F, 0.15F);
         int cap = Math.min(fx.boundTargets.size(), 3);
         for (int i = 0; i < cap; i++) {
            StringCutFx.BoundTarget bt = fx.boundTargets.get(i);
            if (bt.hitConfirmed || fx.showcaseMode) {
               out.addImpulse(bt.interpCenter(pt), 0.036F, 0.85F, 0.35F + 0.25F * i);
            }
         }
         out.chromaScale = Math.max(out.chromaScale, 0.92F);
         out.glowScale = Math.max(out.glowScale, 1.05F);
      }

      // 2) BALANCED 档（无 Verlet FBO）自动优雅回退至零显存解析引力波环
      if (quality.verletRippleWidth() <= 0) {
         float waveSec = postSec - StringCutGeometryBuilder.CLOSURE_START_SEC;
         if (waveSec >= 0.0F && waveSec <= 1.25F) {
            float prog = Mth.clamp(waveSec / 1.25F, 0.0F, 1.0F);
            float radius = Mth.lerp((float)Math.pow(prog, 0.72), 1.2F, 26.0F * fx.visualScale);
            float strength = StringCutFx.smoothstep(0.0F, 0.07F, prog) * (1.0F - StringCutFx.smoothstep(0.45F, 1.0F, prog)) * cancelA;
            out.addAnalyticRing(fx.focusPos, radius, strength, prog);
         }
      }
   }

   // ─────────────────────────── 5. 光学、冲击帧、顺斩向镜头微倾与震屏（严格执行选项 A 节流） ───────────────────────────

   static void contributeOptics(StringCutFx fx, FxFrame frame, StellarisOpticsState optics) {
      float pt = frame.partialTick;
      float cancelA = fx.cancelAlpha(pt);
      float dist = (float)fx.focusPos.distanceTo(frame.camera);
      float distAtten = 1.0F - StringCutFx.smoothstep(24.0F, 88.0F, dist);
      if (cancelA <= 0.004F || distAtten <= 0.004F) {
         return;
      }

      float postSec = fx.postSnapSeconds(pt);
      float heavy = fx.heavyOpticsScale;

      if (postSec < 0.0F) {
         // 第一/二幕：临界呼吸拍（最后 3~5t）轻压暗白昼杂光 + 微吸镜，凸显极夜无尽星海裂幕
         float tau = Mth.clamp(fx.age(pt) / (float)Math.max(1, fx.bindTicks), 0.0F, 1.0F);
         float crit = StringCutFx.smoothstep(0.62F, 1.0F, tau);
         float lastBeat = StringCutFx.smoothstep(0.82F, 1.0F, tau);
         float atten = distAtten * cancelA;

         optics.addBloomMultiplier(1.06F + 0.16F * crit * atten);
         optics.addSelectiveDarkVeil(0.46F * lastBeat * heavy * atten);
         optics.addFovKick(-0.055F * lastBeat * heavy * atten);
         optics.addVignette(0x020618, 0.24F * crit * heavy * atten);

         if (lastBeat > 0.35F && !fx.audioDuckedThisCast && heavy > 0.60F && fx.bindTicks >= 12) {
            fx.audioDuckedThisCast = true;
            AudioSilencer.requestSilence(3);
         }
         return;
      }

      float atten = distAtten * cancelA;
      float cStart = StringCutGeometryBuilder.CLOSURE_START_SEC;
      float cEnd = StringCutGeometryBuilder.CLOSURE_END_SEC;

      if (postSec < cStart) {
         // 第三幕（0.00..0.34s Money Shot）：维持冷深黑丝绒压暗衬托星海裂缝，释放纯冰青变形星芒
         float holdFade = 1.0F - StringCutFx.smoothstep(0.0F, cStart, postSec) * 0.18F;
         optics.addSelectiveDarkVeil(0.40F * holdFade * heavy * atten);
         optics.addBloomMultiplier(1.0F + 0.30F * atten);
         optics.addAnamorphicStreak(0.72F * atten, 1.48F, 0x9DF5FF);
         optics.addAberration(0.28F * atten);
         optics.addVignette(0x020618, 0.28F * heavy * atten);
         optics.enableAutoExposure(0.82F * atten, 0.56F, 0.44F, 0.50F);
         return;
      }

      // 第四幕 A（0.34..0.72s 咔哒闭合）：STRING_SNAP 冲击帧 + 顺斩向阻尼镜头微倾 + 爆推 FOV + 径向缩放模糊！
      float snapAge = postSec - cStart;
      float snapExp = (float)Math.exp(-snapAge * 6.8F) * atten;

      if (snapAge < 0.28F && heavy > 0.25F) {
         float impactStr = (1.0F - StringCutFx.smoothstep(0.16F, 0.28F, snapAge)) * 0.80F * heavy * atten;
         optics.requestImpactFrame(ImpactFrameSequencer.Preset.STRING_SNAP, snapAge, impactStr);
      }

      // 顺斩向微幅阻尼镜头滚转（±2.65°，0.06s 冲顶 → 0.32s 轻微反向阻尼弹回归零）
      if (snapAge < 0.42F) {
         float rollSign = (fx.rollDeg >= 0.0F) ? 1.0F : -1.0F;
         float attack = StringCutFx.smoothstep(0.0F, 0.045F, snapAge);
         float damp = (float)Math.exp(-snapAge * 7.8F) * (float)Math.cos(snapAge * 13.5F);
         optics.addRollKick(rollSign * 2.75F * attack * damp * heavy * atten);
      }

      if (snapExp > 0.01F) {
         // 严格纯深空冰青×星金水平星芒（0% 粉紫！）
         int streakRgb = StringCutFx.blendRgb(0xA8F6FF, 0xFFD98A, Mth.clamp(snapAge * 2.6F, 0.0F, 0.48F));
         optics.addBloomMultiplier(1.0F + 0.34F * snapExp);
         optics.addAnamorphicStreak(0.96F * snapExp, 1.38F, streakRgb);
         optics.addZoomBlur(frame, fx.focusPos, 0.26F * snapExp * heavy);
         optics.addFovKick(0.082F * snapExp * heavy);
         optics.addAberration(0.42F * snapExp);
         optics.enableAutoExposure(0.88F * snapExp, 0.54F, 0.42F, 0.52F);
      }

      // 闭合后短暂余辉星芒与 Cusp 坍缩点微闪
      float cuspGlow = (float)Math.exp(-Math.pow((postSec - 1.12F) / 0.11F, 2.0)) * atten;
      if (cuspGlow > 0.02F) {
         optics.addAnamorphicStreak(0.54F * cuspGlow, 1.55F, 0xA8F6FF);
      }
      if (postSec >= cEnd && fx.audioDuckedThisCast) {
         // 自然复原，不强制抢占 SA 等其他特效
         fx.audioDuckedThisCast = false;
      }
   }

   static float shake(StringCutFx fx, FxFrame frame) {
      float postSec = fx.postSnapSeconds(frame.partialTick);
      if (postSec < 0.0F) {
         // 蓄弦末尾极轻微高频拉弦共振
         float tau = Mth.clamp(fx.age(frame.partialTick) / (float)Math.max(1, fx.bindTicks), 0.0F, 1.0F);
         if (tau < 0.72F) {
            return 0.0F;
         }
         float dist = (float)fx.focusPos.distanceTo(frame.camera);
         float atten = 1.0F - StringCutFx.smoothstep(18.0F, 64.0F, dist);
         return 0.07F * StringCutFx.smoothstep(0.72F, 1.0F, tau) * atten * fx.heavyOpticsScale;
      }
      float dist = (float)fx.focusPos.distanceTo(frame.camera);
      float atten = 1.0F - StringCutFx.smoothstep(16.0F, 64.0F, dist);
      // 两拍干脆震屏：劈裂瞬间（0.00s，0.24F）+ 咔哒闭合瞬间（0.34s，0.44F）
      float ripShake = (float)Math.exp(-postSec * 14.0F) * 0.24F;
      float snapAge = postSec - StringCutGeometryBuilder.CLOSURE_START_SEC;
      float snapShake = (snapAge >= 0.0F) ? ((float)Math.exp(-snapAge * 10.5F) * 0.44F) : 0.0F;
      return Math.max(ripShake, snapShake) * atten * (0.45F + 0.55F * fx.heavyOpticsScale);
   }
}
