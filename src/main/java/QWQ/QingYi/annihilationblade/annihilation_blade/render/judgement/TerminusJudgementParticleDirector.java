package QWQ.QingYi.annihilationblade.annihilation_blade.render.judgement;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.PhantomJudgementPattern;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.causality.TerminusCausalityRiftRegistry;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxMath;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 SE 5「幻影审判·千刃星流」纯 GPU TBO 粒子与 3D 丝带导演（Step T4.2 · 零原版粒子）。
 * <p>
 * 100% 遵循原画冷靛宇宙色板（0% 暖金）与蓝图态纯瓷白：
 * <ul>
 *   <li>第一/二幕：解离晶屑、裂变微爆与 SE 5 × SE 3 因果裂痕破门射出时的唇边电光火花；</li>
 *   <li>第三幕：星牢微尘涡流与 {@code 48~56t} 向心收弦星粒；</li>
 *   <li>第四幕：{@code post = 0..7.5t} 碎镜悬停期施加 {@code requestMotionScale(0.08F)} 凝滞漫天星尘，
 *       {@code post = 7.5t} 咔嚓崩落瞬间沿 4~6 块真皮肤切片真实三角形表面逐寸化生 GPU 晶屑与星核；</li>
 *   <li>第五幕：百刃倒卷归鞘尾部细碎银青星尘。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusJudgementParticleDirector {
   private static final int COL_SILVER = 0xC8E2FF;
   private static final int COL_CYAN = 0x32E6FF;
   private static final int COL_INDIGO = 0x5C2EE8;
   private static final int COL_ROYAL = 0x123EA8;
   private static final int COL_MAGENTA = 0xE83CD8;
   private static final int COL_WHITE = 0xF5FAFF;

   private TerminusJudgementParticleDirector() {
   }

   static void emitTickParticles(
      TerminusJudgementNode node, int simTick, boolean blueprint, RandomSource rng, GpuParticles particles
   ) {
      if (node.cancelledAt >= 0) {
         return;
      }
      float scale = node.scale;

      // 1. 第一幕解离晶屑
      if (simTick == 0) {
         for (int i = 0; i < 28; i++) {
            Vector3f dir = FxMath.randomUnit(rng);
            float spd = (0.14F + rng.nextFloat() * 0.28F) * scale;
            int col = blueprint ? COL_WHITE : (i % 3 == 0 ? COL_SILVER : (i % 3 == 1 ? COL_CYAN : COL_INDIGO));
            particles.spawn(
               node.casterAnchor.x, node.casterAnchor.y, node.casterAnchor.z,
               dir.x * spd, dir.y * spd * 0.65F + 0.03F, dir.z * spd,
               node.casterAnchor.x, node.casterAnchor.y, node.casterAnchor.z,
               0.0F, 1.0F, 0.0F, 0.02F,
               0.072F + rng.nextFloat() * 0.052F, 0.0F, col, 3.8F, 14 + rng.nextInt(10),
               GpuParticles.Operator.ZERO_G_DRIFT, (i & 1) == 0 ? GpuParticles.Shape.DIAMOND_CRYSTAL : GpuParticles.Shape.STAR_CORE
            );
         }
      }

      // 2. 裂变微爆与 SE 5 × SE 3 裂痕破门火花
      for (int i = 0; i < node.splitPulses.size(); i++) {
         TerminusJudgementNode.SplitPulse p = node.splitPulses.get(i);
         if (p.age == 1) {
            int n = p.fromRift ? 10 : 5;
            for (int k = 0; k < n; k++) {
               Vector3f dir = FxMath.randomUnit(rng);
               float spd = (0.12F + rng.nextFloat() * 0.24F) * scale;
               int col = blueprint ? COL_WHITE : (p.fromRift && k % 2 == 0 ? COL_MAGENTA : (p.tint01 > 0.6F ? COL_INDIGO : COL_CYAN));
               particles.spawn(
                  p.pos.x, p.pos.y, p.pos.z,
                  dir.x * spd, dir.y * spd, dir.z * spd,
                  p.pos.x, p.pos.y, p.pos.z, 0.0F, 1.0F, 0.0F, 0.0F,
                  0.056F + rng.nextFloat() * 0.038F, 2.0F, col, 4.2F, 8 + rng.nextInt(7),
                  GpuParticles.Operator.ZERO_G_DRIFT, k % 3 == 0 ? GpuParticles.Shape.VELOCITY_STREAK : GpuParticles.Shape.DIAMOND_CRYSTAL
               );
            }
         }
      }

      // 2b. 飞行追猎与环绕期母/子刃破空拖拽星火（增强高速切割空气的厚重手感）
      if (!node.detonated && simTick >= PhantomJudgementPattern.UNSHEATHE_END_TICK && (simTick & 1) == 0 && !node.shards.isEmpty()) {
         int step = Math.max(1, node.shards.size() / 22);
         for (int i = (simTick / 2) % step; i < node.shards.size(); i += step) {
            TerminusJudgementNode.ShardUnit s = node.shards.get(i);
            if (!s.active || s.recalled || s.role == 2 && (s.id & 1) == 1) {
               continue;
            }
            int col = blueprint ? COL_WHITE : (s.role == 0 ? COL_CYAN : (s.role == 1 ? COL_INDIGO : COL_MAGENTA));
            float jx = (rng.nextFloat() - 0.5F) * 0.09F, jy = (rng.nextFloat() - 0.5F) * 0.09F, jz = (rng.nextFloat() - 0.5F) * 0.09F;
            particles.spawn(
               s.pos.x, s.pos.y, s.pos.z,
               (float)(-s.dir.x * 0.10) + jx, (float)(-s.dir.y * 0.10) + jy - 0.01F, (float)(-s.dir.z * 0.10) + jz,
               s.pos.x, s.pos.y, s.pos.z, 0.0F, 1.0F, 0.0F, 0.0F,
               (s.role == 0 ? 0.062F : 0.048F) + rng.nextFloat() * 0.025F,
               s.role == 0 ? 1.8F : 0.0F, col, s.role == 0 ? 4.8F : 4.2F, 6 + rng.nextInt(5),
               GpuParticles.Operator.ZERO_G_DRIFT,
               s.role == 0 ? GpuParticles.Shape.VELOCITY_STREAK : GpuParticles.Shape.DIAMOND_CRYSTAL
            );
         }
      }

      // 3. 第三幕星牢涡流星尘与 48~56t 向心收弦粒
      if (!node.detonated && simTick >= PhantomJudgementPattern.CAGE_TICK && (simTick & 1) == 0) {
         boolean compress = simTick >= PhantomJudgementPattern.COMPRESS_START_TICK;
         int tLimit = Math.min(node.targets.size(), 10);
         for (int ti = 0; ti < tLimit; ti++) {
            TerminusJudgementNode.TargetAnchor t = node.targets.get(ti);
            int per = compress ? 6 : 3;
            for (int k = 0; k < per; k++) {
               double ang = rng.nextDouble() * FxMath.TAU;
               double r = (1.1 + rng.nextDouble() * 1.1) * scale;
               double px = t.center.x + Math.cos(ang) * r;
               double py = t.center.y + (rng.nextDouble() - 0.45) * t.height;
               double pz = t.center.z + Math.sin(ang) * r;
               int col = blueprint ? COL_WHITE : (compress && k == 0 ? COL_MAGENTA : (k % 3 == 0 ? COL_CYAN : (k % 3 == 1 ? COL_INDIGO : COL_MAGENTA)));
               particles.spawn(
                  px, py, pz,
                  (float)(-Math.sin(ang) * 0.08), 0.02F, (float)(Math.cos(ang) * 0.08),
                  t.center.x, t.center.y, t.center.z, 0.0F, 1.0F, 0.0F,
                  compress ? 0.14F : 0.05F,
                  0.052F + rng.nextFloat() * 0.034F, 0.0F, col, compress ? 4.4F : 3.4F, 10 + rng.nextInt(8),
                  compress ? GpuParticles.Operator.GRAVITY_PULL : GpuParticles.Operator.KEPLER_VORTEX,
                  GpuParticles.Shape.STAR_CORE
               );
            }
         }
      }

      // 4. 第四幕：引爆爆散 + 悬停凝滞 + 7.5t 真皮肤切片表面逐寸粒子化 + 碎镜下坠晶屑
      if (node.detonated) {
         int post = simTick - node.detonateAt;
         if (post == 0) {
            int tLimit = Math.min(node.targets.size(), 12);
            int per = Math.max(14, Math.min(44, 220 / Math.max(1, tLimit)));
            for (int ti = 0; ti < tLimit; ti++) {
               TerminusJudgementNode.TargetAnchor t = node.targets.get(ti);
               for (int k = 0; k < per; k++) {
                  Vector3f dir = FxMath.randomUnit(rng);
                  float spd = (0.28F + rng.nextFloat() * 0.68F) * scale;
                  int col = blueprint ? COL_WHITE : pickDetonateColor(k);
                  boolean streak = k % 3 == 0;
                  particles.spawn(
                     t.center.x, t.center.y, t.center.z,
                     dir.x * spd, dir.y * spd, dir.z * spd,
                     t.center.x, t.center.y, t.center.z, 0.0F, 1.0F, 0.0F, 0.0F,
                     streak ? 0.058F : (0.068F + rng.nextFloat() * 0.054F),
                     streak ? 2.3F : 0.0F, col, streak ? 5.6F : 4.6F, 18 + rng.nextInt(14),
                     GpuParticles.Operator.ZERO_G_DRIFT,
                     streak ? GpuParticles.Shape.VELOCITY_STREAK : (k % 2 == 0 ? GpuParticles.Shape.DIAMOND_CRYSTAL : GpuParticles.Shape.STAR_CORE)
                  );
               }
            }
         }

         // 碎镜悬停期（post = 1..7t）凝滞漫天星尘，强化 7.5t 咔嚓崩落反差！
         if (post >= 1 && post <= 7) {
            particles.requestMotionScale(0.08F);
         }

         // 7.5t 后沿 4~6 块真皮肤切片真实三角形表面逐寸化生 GPU 晶屑
         if (post >= 8 && post <= 23 && !node.slicedTargets.isEmpty()) {
            float progress = FxMath.window(post, 8.0F, 23.0F);
            int perTarget = post == 8 ? 28 : 10;
            float[] outPos = new float[3];
            int sLimit = Math.min(node.slicedTargets.size(), 8);
            for (int si = 0; si < sLimit; si++) {
               TerminusJudgementSliceRenderer.MultiSliceMesh m = node.slicedTargets.get(si);
               for (int k = 0; k < perTarget; k++) {
                  if (!TerminusJudgementSliceRenderer.sampleChunkSurface(m, post, progress, rng, outPos)) {
                     continue;
                  }
                  Vector3f dir = FxMath.randomUnit(rng);
                  float spd = (post == 8 ? 0.24F : 0.09F) * (0.5F + rng.nextFloat()) * scale;
                  int col = blueprint ? COL_WHITE : (k % 5 == 0 ? COL_MAGENTA : (k % 2 == 0 ? COL_CYAN : COL_SILVER));
                  // 若周边存在活跃因果坍缩裂痕，35% 残余粒子轻微虹吸旋向裂痕
                  GpuParticles.Operator op = GpuParticles.Operator.ZERO_G_DRIFT;
                  double cx = outPos[0], cy = outPos[1], cz = outPos[2];
                  float strength = 0.0F;
                  if (!node.linkedRifts.isEmpty() && k % 3 == 0) {
                     TerminusCausalityRiftRegistry.ActiveRiftSnapshot rift = node.linkedRifts.get(k % node.linkedRifts.size());
                     cx = rift.center().x; cy = rift.center().y; cz = rift.center().z;
                     op = GpuParticles.Operator.GRAVITY_PULL;
                     strength = 0.16F;
                  }
                  particles.spawn(
                     outPos[0], outPos[1], outPos[2],
                     dir.x * spd, Math.abs(dir.y) * spd + 0.025F, dir.z * spd,
                     cx, cy, cz, 0.0F, 1.0F, 0.0F, strength,
                     0.052F + rng.nextFloat() * 0.040F, 0.0F, col, 4.4F, 12 + rng.nextInt(10),
                     op, (k & 1) == 0 ? GpuParticles.Shape.DIAMOND_CRYSTAL : GpuParticles.Shape.STAR_CORE
                  );
               }
            }
         }

         // 下坠 3D 碎玻璃抽样洒落微粒晶屑
         if (post >= 8 && post <= 24 && (post & 1) == 0 && !node.glassPanes.isEmpty()) {
            int step = Math.max(1, node.glassPanes.size() / 18);
            for (int i = 0; i < node.glassPanes.size(); i += step) {
               TerminusJudgementNode.GlassPane gp = node.glassPanes.get(i);
               if (!gp.snapped || post > gp.dissolveStart + gp.dissolveDur) {
                  continue;
               }
               int col = blueprint ? COL_WHITE : (i % 3 == 0 ? COL_SILVER : COL_CYAN);
               particles.spawn(
                  gp.pos.x, gp.pos.y, gp.pos.z,
                  (float)gp.vel.x * 0.25F, (float)gp.vel.y * 0.2F, (float)gp.vel.z * 0.25F,
                  gp.pos.x, gp.pos.y, gp.pos.z, 0.0F, 1.0F, 0.0F, 0.0F,
                  0.046F + rng.nextFloat() * 0.032F, 0.0F, col, 4.0F, 10 + rng.nextInt(8),
                  GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.DIAMOND_CRYSTAL
               );
            }
         }
      }

      // 5. 第五幕：百刃归鞘抽样尾尘
      if (node.detonated && simTick >= node.detonateAt + (PhantomJudgementPattern.RECALL_START_TICK - PhantomJudgementPattern.DETONATE_TICK)) {
         int step = Math.max(1, node.shards.size() / 20);
         for (int i = 0; i < node.shards.size(); i += step) {
            TerminusJudgementNode.ShardUnit s = node.shards.get(i);
            if (!s.recallStarted || s.recalled) {
               continue;
            }
            int col = blueprint ? COL_WHITE : (s.role == 0 ? COL_SILVER : (s.role == 1 ? COL_CYAN : COL_INDIGO));
            particles.spawn(
               s.pos.x, s.pos.y, s.pos.z,
               0.0F, 0.012F, 0.0F,
               s.pos.x, s.pos.y, s.pos.z, 0.0F, 1.0F, 0.0F, 0.0F,
               0.044F + rng.nextFloat() * 0.026F, 0.0F, col, 4.0F, 7 + rng.nextInt(6),
               GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.STAR_CORE
            );
         }
      }
   }

   /** 提交轻量 3D 能量丝带（SE 5 × SE 3 裂痕破门共鸣微丝）。 */
   static void collectFrameRibbons(FxFrame frame, TerminusJudgementNode node, float ageF, boolean blueprint, RibbonParticles ribbons) {
      if (node.cancelledAt >= 0 || node.linkedRifts.isEmpty() || node.detonated) {
         return;
      }
      if (ageF < PhantomJudgementPattern.SUB_SPLIT_TICK || ageF > PhantomJudgementPattern.CAGE_TICK + 4.0F) {
         return;
      }
      float env = FxMath.envelope(FxMath.window(ageF, PhantomJudgementPattern.SUB_SPLIT_TICK, PhantomJudgementPattern.CAGE_TICK + 4.0F), 0.15F, 0.45F);
      if (env <= 0.02F) {
         return;
      }
      int rLimit = Math.min(node.linkedRifts.size(), 6);
      for (int i = 0; i < rLimit; i++) {
         TerminusCausalityRiftRegistry.ActiveRiftSnapshot rift = node.linkedRifts.get(i);
         Vec3 to = node.targets.get(i % node.targets.size()).center;
         ribbons.addCurvedRibbon(
            frame, rift.center(), to, new Vec3(0.0, 0.65 * node.scale, 0.0),
            10, 0.020F * node.scale, blueprint ? COL_WHITE : COL_CYAN, 3.6F, env * 0.72F,
            RibbonParticles.Style.FLOWING_PULSE, (i * 0.19F) % 1.0F
         );
      }
   }

   private static int pickDetonateColor(int idx) {
      return switch (idx % 6) {
         case 0, 1 -> COL_CYAN;
         case 2 -> COL_SILVER;
         case 3 -> COL_INDIGO;
         case 4 -> COL_ROYAL;
         default -> COL_MAGENTA;
      };
   }
}
