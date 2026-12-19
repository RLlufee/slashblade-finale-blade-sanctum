package QWQ.QingYi.annihilationblade.annihilation_blade.render.void_dominion;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.VoidDominionPattern;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxMath;
import QWQ.QingYi.annihilationblade.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import java.util.Collection;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import static QWQ.QingYi.annihilationblade.annihilation_blade.render.void_dominion.TerminusVoidDominionNode.TargetEntry;

/**
 * 虚无权域纯 GPU TBO 粒子与 3D 螺旋抽吸丝带导演（Step T4.3 · 零原版粒子、100% 纯黑白苍银）。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusVoidParticleDirector {
   private static final int RGB_PORCELAIN = 0xF5FAFF;
   private static final int RGB_SILVER    = 0xBCC6D6;

   private TerminusVoidParticleDirector() {
   }

   /** 每客户端 tick 注入纯单色 GPU 粒子（含 58..61t 满域微凝与 74..78t 绝对死寂时间滞凝）。 */
   static void emitTick(
      int age,
      Vec3 center,
      float radius,
      float scale,
      Collection<TargetEntry> targets,
      RandomSource random,
      GpuParticles particles
   ) {
      // 临界微凝与 4 tick 绝对死寂呼吸拍：冻结漫天微粒动势
      if ((age >= VoidDominionPattern.SWEEP_END_TICK && age < VoidDominionPattern.COLLAPSE_TICK)
            || (age >= VoidDominionPattern.ZERO_SNAP_TICK && age < VoidDominionPattern.RESTORE_START_TICK)) {
         particles.requestMotionScale(0.05F);
         return;
      }

      // 1. 逐目标删档瞬间喷射瓷白晶屑与星核（优先采样真实抓取网格表面坐标）
      int remainingBudget = 160;
      for (TargetEntry target : targets) {
         if (target.impactAge < 0 || target.particlesBurst || target.impactAge > age || remainingBudget <= 0) {
            continue;
         }
         target.particlesBurst = true;
         int count = (target.tier == 0) ? 28 : ((target.tier == 1) ? 14 : 6);
         count = Math.min(count, remainingBudget);
         remainingBudget -= count;
         EntityMeshCapture.CapturedMesh mesh = target.mesh;
         for (int i = 0; i < count; i++) {
            double px, py, pz;
            if (mesh != null && mesh.triCount > 0) {
               int ti = random.nextInt(mesh.triCount);
               px = target.foot.x + mesh.triCenter[ti * 3];
               py = target.foot.y + mesh.triCenter[ti * 3 + 1];
               pz = target.foot.z + mesh.triCenter[ti * 3 + 2];
            } else {
               px = target.center.x + (random.nextDouble() - 0.5) * target.width;
               py = target.center.y + (random.nextDouble() - 0.5) * target.height;
               pz = target.center.z + (random.nextDouble() - 0.5) * target.width;
            }
            float vx = (random.nextFloat() - 0.5F) * 0.14F;
            float vy = 0.04F + random.nextFloat() * 0.12F;
            float vz = (random.nextFloat() - 0.5F) * 0.14F;
            boolean crystal = (i % 3 != 0);
            int rgb = crystal ? RGB_PORCELAIN : RGB_SILVER;
            float emit = crystal ? 3.2F : 1.85F;
            float sz = (0.045F + random.nextFloat() * 0.065F) * scale;
            particles.spawn(
               px, py, pz, vx, vy, vz,
               center.x, center.y, center.z, 0.0F, 1.0F, 0.0F,
               0.0F, sz, 0.0F, rgb, emit,
               22 + random.nextInt(18),
               GpuParticles.Operator.ZERO_G_DRIFT,
               crystal ? GpuParticles.Shape.DIAMOND_CRYSTAL : GpuParticles.Shape.STAR_CORE
            );
         }
      }

      // 2. 扫描期沿球壳散落稀疏极细悬浮测绘尘点
      if (age >= VoidDominionPattern.SWEEP_START_TICK && age < VoidDominionPattern.SWEEP_END_TICK) {
         float frontR = VoidDominionPattern.frontRadius(age, radius);
         if (frontR > 1.0F) {
            int dust = 10;
            for (int i = 0; i < dust; i++) {
               float az = random.nextFloat() * FxMath.TAU;
               float el = (random.nextFloat() - 0.25F) * 1.15F;
               float ce = (float)Math.cos(el);
               double px = center.x + Math.cos(az) * ce * frontR;
               double py = center.y + Math.sin(el) * frontR;
               double pz = center.z + Math.sin(az) * ce * frontR;
               particles.spawn(
                  px, py, pz, 0.0F, 0.022F + random.nextFloat() * 0.026F, 0.0F,
                  center.x, center.y, center.z, 0.0F, 1.0F, 0.0F,
                  0.0F, 0.026F * scale, 0.0F, RGB_SILVER, 1.45F,
                  18 + random.nextInt(12),
                  GpuParticles.Operator.ZERO_G_DRIFT,
                  GpuParticles.Shape.DIAMOND_CRYSTAL
               );
            }
         }
      }

      // 3. 坍缩期（61..72t）暴力向心螺旋抽吸速度流线
      if (age >= VoidDominionPattern.COLLAPSE_TICK && age < VoidDominionPattern.ZERO_SNAP_TICK - 1) {
         float p = FxMath.window(age, VoidDominionPattern.COLLAPSE_TICK, VoidDominionPattern.ZERO_SNAP_TICK - 1);
         float curR = Math.max(1.2F, radius * (1.0F - FxMath.easeInCubic(p) * 0.85F));
         int streaks = 20;
         for (int i = 0; i < streaks; i++) {
            float az = random.nextFloat() * FxMath.TAU;
            float el = (random.nextFloat() - 0.30F) * 1.35F;
            float ce = (float)Math.cos(el);
            float dx = (float)Math.cos(az) * ce;
            float dy = (float)Math.sin(el);
            float dz = (float)Math.sin(az) * ce;
            double px = center.x + dx * curR;
            double py = center.y + dy * curR;
            double pz = center.z + dz * curR;
            float pull = 0.55F + p * 0.85F;
            particles.spawn(
               px, py, pz, -dx * pull, -dy * pull, -dz * pull,
               center.x, center.y, center.z, 0.0F, 1.0F, 0.0F,
               2.4F, 0.038F * scale, 2.2F, RGB_PORCELAIN, 3.8F,
               8 + random.nextInt(5),
               GpuParticles.Operator.GRAVITY_PULL,
               GpuParticles.Shape.VELOCITY_STREAK
            );
         }
      }
   }

   /** 坍缩期向 GPU 实例化 3D 丝带池提交 18 条对数螺旋抽吸流线。 */
   static void collectRibbons(FxFrame frame, Vec3 center, float radius, float scale, float t, float alpha, RibbonParticles ribbons) {
      if (t < VoidDominionPattern.COLLAPSE_TICK || t >= VoidDominionPattern.ZERO_SNAP_TICK || alpha <= 0.01F) {
         return;
      }
      float p = FxMath.window(t, VoidDominionPattern.COLLAPSE_TICK, VoidDominionPattern.ZERO_SNAP_TICK - 1.2F);
      float outer = Math.max(0.4F, radius * (1.0F - FxMath.easeInCubic(p)));
      float fade = (1.0F - FxMath.window(t, VoidDominionPattern.ZERO_SNAP_TICK - 2.0F, VoidDominionPattern.ZERO_SNAP_TICK)) * alpha;
      if (fade <= 0.01F || outer <= 0.5F) {
         return;
      }
      int count = 18;
      for (int i = 0; i < count; i++) {
         float az = FxMath.TAU * i / count + t * 0.085F + p * 1.4F;
         float el = ((i % 3) - 1) * 0.42F;
         float ce = (float)Math.cos(el);
         double dx = Math.cos(az) * ce;
         double dy = Math.sin(el);
         double dz = Math.sin(az) * ce;
         Vec3 start = center.add(dx * outer, dy * outer, dz * outer);
         Vec3 end = center.add(dx * (outer * 0.14), dy * (outer * 0.14), dz * (outer * 0.14));
         // 切向螺旋弯曲偏移
         double tx = -Math.sin(az) * outer * 0.28;
         double tz = Math.cos(az) * outer * 0.28;
         Vec3 ctrl = new Vec3(tx, outer * 0.08 * ((i & 1) == 0 ? 1.0 : -1.0), tz);
         ribbons.addCurvedRibbon(
            frame, start, end, ctrl, 8,
            0.024F * scale,
            (i % 2 == 0) ? RGB_PORCELAIN : RGB_SILVER,
            3.2F, fade * (0.55F + 0.45F * p),
            RibbonParticles.Style.FLOWING_PULSE,
            (float)i / count
         );
      }
   }
}
