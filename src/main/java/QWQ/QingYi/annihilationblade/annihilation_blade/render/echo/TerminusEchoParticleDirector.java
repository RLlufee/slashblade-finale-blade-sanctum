package QWQ.QingYi.annihilationblade.annihilation_blade.render.echo;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.TerminusEchoPattern;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationblade.render_engine.mesh.MeshPlaneSlicer;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃 SE 4「归墟回响·因果反噬」纯 GPU 实例化粒子 & 3D 能量丝带导演（Step T4.1b）。
 * <p>
 * 100% 使用引擎自研 OpenGL 3.2 TBO 五形态 GPU 粒子与 3D 丝带，<b>零原版 Minecraft 粒子</b>：
 * <ul>
 *   <li>偏折镜弹反晶刺火星雨 & 弹幕黑蚀涡流星尘；</li>
 *   <li>双股反向 3D 螺旋因果丝带 & 4 座折跃星环星尘爆；</li>
 *   <li>B3 攻击者过去残影与本体间的因果干涉电丝及残影崩散；</li>
 *   <li>穿斩 10 道 3D 极速空间速度线与 2.5t 居合星尘凝滞；</li>
 *   <li><b>核心亮点</b>：严格遍历 {@link MeshPlaneSlicer.SplitMesh} 错位后的真实双半 3D 皮肤与深渊断面三角形，
 *       随烧蚀前沿逐寸将敌人躯体拆解化为 220~320 枚 GPU 五形态冷靛晶屑、星尘与光斑消散！</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusEchoParticleDirector {
   private static final int COL_CYAN = 0x32E6FF;
   private static final int COL_SILVER = 0xC8E2FF;
   private static final int COL_INDIGO = 0x5C2EE8;
   private static final int COL_ROYAL = 0x1A52D8;
   private static final int COL_MAGENTA = 0xE83CD8;
   private static final int COL_WHITE = 0xF5FAFF;
   private static final int COL_BP_SILVER = 0xB8CBE8;

   private TerminusEchoParticleDirector() {
   }

   /** 每客户端 tick 发射全流程 GPU 实例化 TBO 粒子（0 原版粒子）。 */
   public static void emitTickParticles(
      TerminusEchoNode node,
      float ageF,
      boolean blueprint,
      RandomSource rand,
      GpuParticles particles
   ) {
      int cCyan = blueprint ? COL_WHITE : COL_CYAN;
      int cSilver = blueprint ? COL_BP_SILVER : COL_SILVER;
      int cIndigo = blueprint ? COL_BP_SILVER : COL_INDIGO;
      int cMag = blueprint ? COL_WHITE : COL_MAGENTA;

      // 1. t = 0 偏折镜展开与弹幕吞噬火星雨
      if (node.hasMirror && !node.mirrorBurstEmitted) {
         node.mirrorBurstEmitted = true;
         emitMirrorDeflectBurst(node, cCyan, cSilver, cIndigo, cMag, rand, particles);
      }

      // 2. 因果溯源脉冲扫过 3 座非等距黑曜断弧时的逐弧星尘迸发
      if (!node.deflectOnly && !node.executed && node.abortedAt < 0 && ageF >= TerminusEchoPattern.TRACE_START_TICK) {
         float prog = TerminusEchoPattern.traceProgress(ageF);
         Vec3 p0 = node.mirrorCenter;
         Vec3 p2 = node.targetCenter;
         Vec3 p1 = TerminusEchoPattern.arcControlPoint(p0, p2, node.seed);
         float[] ringTs = {0.20F, 0.52F, 0.78F};
         for (int r = 0; r < ringTs.length; r++) {
            float ringT = ringTs[r];
            if (!node.traceRingBursted[r] && prog >= ringT) {
               node.traceRingBursted[r] = true;
               Vec3 rp = TerminusEchoPattern.bezierPoint(p0, p1, p2, ringT);
               Vec3 tang = TerminusEchoPattern.bezierTangent(p0, p1, p2, ringT);
               Vec3[] basis = TerminusEchoNode.buildPlaneBasis(tang);
               for (int k = 0; k < 10; k++) {
                  double a = (k / 10.0) * Math.PI * 2.0 + rand.nextDouble() * 0.35;
                  Vec3 out = basis[0].scale(Math.cos(a)).add(basis[1].scale(Math.sin(a)));
                  float spd = 0.06F + rand.nextFloat() * 0.11F;
                  particles.spawn(
                     rp.x + out.x * 0.14, rp.y + out.y * 0.14, rp.z + out.z * 0.14,
                     (float)(out.x * spd), (float)(out.y * spd), (float)(out.z * spd),
                     rp.x, rp.y, rp.z, (float)tang.x, (float)tang.y, (float)tang.z,
                     0.02F, 0.034F, 0.95F,
                     (k & 1) == 0 ? cCyan : cIndigo, 3.0F, 14 + rand.nextInt(8),
                     GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.DIAMOND_CRYSTAL
                  );
               }
            }
         }
      }

      // 3. 镜碎阶段（t >= 22t 或 deflectOnly >= 6t）：12 枚翻飞镜片持续拖出冷靛碎晶尾迹
      float shatterT = node.deflectOnly
         ? Mth.clamp((ageF - 6.0F) / 10.0F, 0.0F, 1.0F)
         : Mth.clamp((ageF - TerminusEchoPattern.SHATTER_START_TICK) / 14.0F, 0.0F, 1.0F);
      if (node.hasMirror && shatterT > 0.02F && shatterT < 0.88F) {
         float radius = 1.08F * node.scale;
         for (int i = 0; i < TerminusEchoNode.MIRROR_SHARD_COUNT; i += 2) {
            if (rand.nextFloat() > 0.55F) {
               continue;
            }
            Vec3 sp = node.resolveShardWorldPos(i, radius, shatterT);
            particles.spawn(
               sp.x, sp.y, sp.z,
               (rand.nextFloat() - 0.5F) * 0.04F, 0.015F + rand.nextFloat() * 0.03F, (rand.nextFloat() - 0.5F) * 0.04F,
               sp.x, sp.y, sp.z, 0.0F, 1.0F, 0.0F,
               0.01F, 0.028F + rand.nextFloat() * 0.022F, 0.4F,
               (i % 4 == 0) ? cCyan : cSilver, 2.8F, 14 + rand.nextInt(10),
               GpuParticles.Operator.ZERO_G_DRIFT,
               rand.nextBoolean() ? GpuParticles.Shape.DIAMOND_CRYSTAL : GpuParticles.Shape.STAR_CORE
            );
         }
      }

      // 4. 因果反斩处决三段式粒子化消散（核心电影高潮！）
      if (node.executed) {
         float dt = ageF - node.executeAge;
         // 第 1 拍（0 .. 2.4t）：居合停帧星尘凝滞！
         if (dt >= 0.0F && dt < 2.4F) {
            particles.requestMotionScale(0.05F);
            if (!node.executeBurstEmitted) {
               node.executeBurstEmitted = true;
               emitExecuteSlashSparkBurst(node, cCyan, cSilver, cIndigo, cMag, rand, particles);
            }
         }
         // 第 2 拍（dt >= 2.4t）：双半弹开瞬间沿切割平面爆发第一波高速星晶 + B3 过去残影崩散
         if (dt >= 2.4F && !node.splitBurstEmitted) {
            node.splitBurstEmitted = true;
            emitCutPlaneExplosion(node, cCyan, cSilver, cIndigo, cMag, rand, particles);
            if (!node.pastGhostShattered && node.attackerPastMesh != null && node.attackerPastFeet != null) {
               node.pastGhostShattered = true;
               emitPastGhostShatter(node.attackerPastMesh, node.attackerPastFeet, cIndigo, cMag, cCyan, rand, particles);
            }
         }
         // 第 3 拍（dt ∈ [3.5, 24.0t]）：严格沿 SplitMesh 真实双半表面逐寸拆解化为 GPU 五形态粒子消散！
         if (dt >= 3.5F && dt <= 24.5F && node.targetSplitMesh != null && node.targetFeetPos != null) {
            emitSlicedBodyDisintegration(node, dt, cCyan, cSilver, cIndigo, cMag, blueprint ? COL_WHITE : COL_ROYAL, rand, particles);
         }
      }
   }

   /** 每帧提交 GPU 实例化 3D 能量丝带（双螺旋因果丝 + 过去残影电丝 + 穿斩速度线 + 折返尾迹）。 */
   public static void collectFrameRibbons(
      FxFrame frame,
      TerminusEchoNode node,
      float ageF,
      boolean blueprint,
      RibbonParticles ribbons
   ) {
      int cCyan = blueprint ? COL_WHITE : COL_CYAN;
      int cSilver = blueprint ? COL_BP_SILVER : COL_SILVER;
      int cIndigo = blueprint ? COL_BP_SILVER : COL_INDIGO;
      int cMag = blueprint ? COL_WHITE : COL_MAGENTA;

      // 1. 非周期空间折电因果细丝（彻底淘汰呆板正弦弹簧双铁丝！）
      if (!node.deflectOnly && ageF >= TerminusEchoPattern.TRACE_START_TICK) {
         float prog = TerminusEchoPattern.traceProgress(ageF);
         float retract = TerminusEchoPattern.traceRetract(ageF);
         float alpha = (1.0F - retract) * 0.86F;
         if (prog > retract + 0.02F && alpha > 0.02F) {
            Vec3 p0 = node.mirrorCenter;
            Vec3 p2 = node.targetCenter;
            Vec3 p1 = TerminusEchoPattern.arcControlPoint(p0, p2, node.seed);
            int steps = 18;
            int stepPhase = (int)(ageF * 0.85F);
            Vec3 prev = null;
            for (int i = 0; i <= steps; i++) {
               float frac = i / (float)steps;
               float t = Mth.lerp(frac, retract, prog);
               Vec3 pt = TerminusEchoPattern.bezierPoint(p0, p1, p2, t);
               Vec3 tang = TerminusEchoPattern.bezierTangent(p0, p1, p2, t);
               Vec3[] basis = TerminusEchoNode.buildPlaneBasis(tang);
               // 非周期伪随机折角抖动（两端 0 偏移精准吸附镜心与敌人，中段呈现空间裂电折线）
               float env = Mth.sin(frac * (float)Math.PI);
               int h1 = (i * 73856093) ^ (stepPhase * 19349663) ^ (int)(node.seed & 0xFFFFL);
               int h2 = (i * 83492791) ^ (stepPhase * 297121507) ^ (int)((node.seed >> 16) & 0xFFFFL);
               float j1 = (((h1 & 1023) / 511.5F) - 1.0F) * 0.14F * env * node.scale;
               float j2 = (((h2 & 1023) / 511.5F) - 1.0F) * 0.14F * env * node.scale;
               Vec3 cur = pt.add(basis[0].scale(j1)).add(basis[1].scale(j2));
               if (prev != null) {
                  float w0 = 0.011F * node.scale * (0.45F + 0.55F * env);
                  ribbons.addSegmentRel(
                     (float)(prev.x - frame.camera.x), (float)(prev.y - frame.camera.y), (float)(prev.z - frame.camera.z),
                     w0, alpha * env, (i - 1) / (float)steps,
                     (float)(cur.x - frame.camera.x), (float)(cur.y - frame.camera.y), (float)(cur.z - frame.camera.z),
                     w0, alpha * env, frac,
                     cCyan, 2.9F, RibbonParticles.Style.LIGHTNING_FILAMENT, (node.seed & 255L) / 255.0F
                  );
               }
               prev = cur;
            }
         }
      }

      // 2. B3 攻击者过去残影 <-> 当前本体间的 4 条高频因果干涉电丝
      if (node.attackerPastFeet != null && ageF >= TerminusEchoPattern.GHOST_APPEAR_TICK && ageF <= TerminusEchoPattern.EXECUTE_TICK + 3.0F) {
         float inA = Mth.clamp((ageF - TerminusEchoPattern.GHOST_APPEAR_TICK) / 2.0F, 0.0F, 1.0F);
         float outA = Mth.clamp((ageF - TerminusEchoPattern.EXECUTE_TICK) / 3.0F, 0.0F, 1.0F);
         float linkA = inA * (1.0F - outA) * 0.82F;
         if (linkA > 0.02F) {
            Vec3 pastCenter = node.attackerPastFeet.add(0.0, node.targetHeight * 0.52, 0.0);
            for (int k = 0; k < 4; k++) {
               double ang = (k / 4.0) * Math.PI * 2.0 + ageF * 0.25;
               Vec3 ctrl = new Vec3(Math.cos(ang) * 0.38, 0.22 + (k - 1.5) * 0.18, Math.sin(ang) * 0.38);
               ribbons.addCurvedRibbon(
                  frame, pastCenter, node.targetCenter, ctrl, 8, 0.016F * node.scale,
                  (k & 1) == 0 ? cIndigo : cMag, 3.0F, linkA,
                  RibbonParticles.Style.LIGHTNING_FILAMENT, ((node.seed + k * 53L) & 255L) / 255.0F
               );
            }
         }
      }

      // 3. 穿斩瞬间 10 道 3D 极速空间速度线（包裹居合瞬步刀路）
      if (node.executed) {
         float dt = ageF - node.executeAge;
         if (dt >= 0.0F && dt < 5.5F) {
            float kFade = 1.0F - dt / 5.5F;
            Vec3 span = node.ghostEndFeet.subtract(node.ghostStartFeet);
            double len = span.length();
            if (len > 0.4) {
               Vec3 unit = span.scale(1.0 / len);
               Vec3 startChest = node.ghostStartFeet.add(0.0, node.ghostHeight * 0.55, 0.0);
               for (int i = 0; i < TerminusEchoNode.DASH_LINE_COUNT; i++) {
                  double travel = Mth.clamp(dt / 2.1 + node.dashPhases[i] * 0.28, 0.0, 1.0);
                  Vec3 head = startChest.add(span.scale(travel)).add(node.dashOffsets[i]);
                  Vec3 tail = head.subtract(unit.scale(Math.min(len * travel + 0.6, 2.8 * node.scale)));
                  int rgb = (i % 3 == 0) ? cCyan : ((i % 3 == 1) ? cSilver : cIndigo);
                  ribbons.addSegmentRel(
                     (float)(tail.x - frame.camera.x), (float)(tail.y - frame.camera.y), (float)(tail.z - frame.camera.z),
                     0.008F * node.scale, 0.0F, 0.0F,
                     (float)(head.x - frame.camera.x), (float)(head.y - frame.camera.y), (float)(head.z - frame.camera.z),
                     0.028F * node.scale, kFade * 0.92F, 1.0F,
                     rgb, 4.2F, RibbonParticles.Style.SOLID_ENERGY, node.dashPhases[i]
                  );
               }
            }
         }
      }
   }

   private static void emitMirrorDeflectBurst(
      TerminusEchoNode node, int cCyan, int cSilver, int cIndigo, int cMag, RandomSource rand, GpuParticles particles
   ) {
      int count = node.projectileIntercepted ? 30 : 20;
      Vec3 c = node.mirrorCenter;
      for (int i = 0; i < count; i++) {
         double a = (i / (double)count) * Math.PI * 2.0 + (rand.nextDouble() - 0.5) * 0.35;
         Vec3 tang = node.mirrorRight.scale(Math.cos(a)).add(node.mirrorUp.scale(Math.sin(a)));
         float rSpd = 0.11F + rand.nextFloat() * 0.18F;
         float nSpd = 0.06F + rand.nextFloat() * 0.14F;
         Vec3 vel = tang.scale(rSpd).add(node.mirrorNormal.scale(nSpd));
         // 主体采用有体积切面的深蓝/冰青黑曜碎晶与精致微星尘，告别满屏细长白毛刺！
         int rgb = (i % 6 == 0) ? cMag : ((i % 3 == 0) ? cIndigo : ((i & 1) == 0 ? cCyan : cSilver));
         boolean isStreak = (i % 4 == 0);
         GpuParticles.Shape shape = isStreak
            ? GpuParticles.Shape.VELOCITY_STREAK
            : ((i % 3 == 1) ? GpuParticles.Shape.STAR_CORE : GpuParticles.Shape.DIAMOND_CRYSTAL);
         particles.spawn(
            c.x + tang.x * 0.16, c.y + tang.y * 0.16, c.z + tang.z * 0.16,
            (float)vel.x, (float)vel.y, (float)vel.z,
            c.x, c.y, c.z, (float)node.mirrorNormal.x, (float)node.mirrorNormal.y, (float)node.mirrorNormal.z,
            0.025F, isStreak ? 0.022F : 0.044F, isStreak ? 2.1F : 0.75F,
            rgb, isStreak ? 4.0F : 3.4F, 12 + rand.nextInt(10),
            GpuParticles.Operator.ZERO_G_DRIFT, shape
         );
      }
      // 拦截弹射物时，在镜心形成一圈旋转吞噬星尘涡流
      if (node.projectileIntercepted) {
         for (int i = 0; i < 20; i++) {
            double a = (i / 20.0) * Math.PI * 2.0;
            Vec3 off = node.mirrorRight.scale(Math.cos(a) * 0.55).add(node.mirrorUp.scale(Math.sin(a) * 0.55));
            particles.spawn(
               c.x + off.x, c.y + off.y, c.z + off.z,
               (float)(-off.x * 0.08), (float)(-off.y * 0.08), (float)(-off.z * 0.08),
               c.x, c.y, c.z, (float)node.mirrorNormal.x, (float)node.mirrorNormal.y, (float)node.mirrorNormal.z,
               0.14F, 0.038F, 1.8F,
               (i & 1) == 0 ? cIndigo : cCyan, 4.4F, 16,
               GpuParticles.Operator.KEPLER_VORTEX, GpuParticles.Shape.STAR_CORE
            );
         }
      }
   }

   private static void emitExecuteSlashSparkBurst(
      TerminusEchoNode node, int cCyan, int cSilver, int cIndigo, int cMag, RandomSource rand, GpuParticles particles
   ) {
      Vec3 c = node.execCenter;
      Vec3 sDir = node.slashDir;
      Vec3 sNorm = node.slashNormal;
      for (int i = 0; i < 36; i++) {
         double frac = rand.nextDouble() * 2.0 - 1.0;
         Vec3 p = c.add(sDir.scale(frac * node.slashLength * 0.52));
         float spd = 0.22F + rand.nextFloat() * 0.34F;
         Vec3 vel = sDir.scale(spd * (0.4 + rand.nextDouble())).add(sNorm.scale((rand.nextDouble() - 0.5) * 0.24));
         int rgb = (i % 6 == 0) ? cMag : ((i % 2 == 0) ? cCyan : cSilver);
         particles.spawn(
            p.x, p.y, p.z,
            (float)vel.x, (float)vel.y, (float)vel.z,
            c.x, c.y, c.z, (float)sNorm.x, (float)sNorm.y, (float)sNorm.z,
            0.02F, 0.032F, 2.4F,
            rgb, 5.2F, 16 + rand.nextInt(10),
            GpuParticles.Operator.ZERO_G_DRIFT,
            (i % 2 == 0) ? GpuParticles.Shape.DIAMOND_CRYSTAL : GpuParticles.Shape.VELOCITY_STREAK
         );
      }
   }

   private static void emitCutPlaneExplosion(
      TerminusEchoNode node, int cCyan, int cSilver, int cIndigo, int cMag, RandomSource rand, GpuParticles particles
   ) {
      Vec3 c = node.execCenter;
      Vec3 slide = new Vec3(node.sliceSlideDir.x, node.sliceSlideDir.y, node.sliceSlideDir.z);
      Vec3 norm = node.slashNormal;
      Vec3 tang = TerminusEchoPattern.safeNormalize(slide.cross(norm), node.slashDir);
      for (int i = 0; i < 52; i++) {
         double a = (i / 52.0) * Math.PI * 2.0 + rand.nextDouble() * 0.2;
         Vec3 inPlane = slide.scale(Math.cos(a)).add(tang.scale(Math.sin(a)));
         float spd = 0.14F + rand.nextFloat() * 0.28F;
         Vec3 vel = inPlane.scale(spd).add(norm.scale((rand.nextDouble() - 0.5) * 0.12)).add(0.0, 0.03, 0.0);
         int rgb = (i % 5 == 0) ? cMag : ((i % 3 == 0) ? cIndigo : ((i & 1) == 0 ? cCyan : cSilver));
         GpuParticles.Shape shape = (i % 3 == 0) ? GpuParticles.Shape.VELOCITY_STREAK : GpuParticles.Shape.DIAMOND_CRYSTAL;
         particles.spawn(
            c.x + inPlane.x * 0.24, c.y + inPlane.y * 0.24, c.z + inPlane.z * 0.24,
            (float)vel.x, (float)vel.y, (float)vel.z,
            c.x, c.y, c.z, (float)norm.x, (float)norm.y, (float)norm.z,
            0.025F, shape == GpuParticles.Shape.VELOCITY_STREAK ? 0.024F : 0.050F,
            shape == GpuParticles.Shape.VELOCITY_STREAK ? 2.3F : 0.85F,
            rgb, 4.6F, 22 + rand.nextInt(16),
            GpuParticles.Operator.ZERO_G_DRIFT, shape
         );
      }
   }

   private static void emitPastGhostShatter(
      EntityMeshCapture.CapturedMesh mesh, Vec3 feetPos, int cIndigo, int cMag, int cCyan, RandomSource rand, GpuParticles particles
   ) {
      int triCount = mesh.triCount;
      if (triCount <= 0) {
         return;
      }
      int emitCount = Math.min(42, Math.max(18, triCount / 3));
      for (int i = 0; i < emitCount; i++) {
         int t = rand.nextInt(triCount);
         int pBase = t * 9;
         double wx = feetPos.x + (mesh.triPos[pBase] + mesh.triPos[pBase + 3] + mesh.triPos[pBase + 6]) / 3.0;
         double wy = feetPos.y + (mesh.triPos[pBase + 1] + mesh.triPos[pBase + 4] + mesh.triPos[pBase + 7]) / 3.0;
         double wz = feetPos.z + (mesh.triPos[pBase + 2] + mesh.triPos[pBase + 5] + mesh.triPos[pBase + 8]) / 3.0;
         particles.spawn(
            wx, wy, wz,
            (rand.nextFloat() - 0.5F) * 0.14F, 0.04F + rand.nextFloat() * 0.10F, (rand.nextFloat() - 0.5F) * 0.14F,
            feetPos.x, feetPos.y + 1.0, feetPos.z, 0.0F, 1.0F, 0.0F,
            0.02F, 0.038F + rand.nextFloat() * 0.026F, 1.2F,
            (i % 3 == 0) ? cMag : ((i & 1) == 0 ? cIndigo : cCyan), 4.0F, 18 + rand.nextInt(14),
            GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   /**
    * 严格按错位后的双半真实 3D 模型表面（SplitMesh 外壳 + 实心断面三角形）逐寸拆解化为 GPU 实例化粒子！
    * 每 tick 生成 14~22 枚，在 dt ∈ [3.5, 24.5t] 期间平滑化生约 260~320 枚冷靛碎晶、微星尘、光斑与流线。
    */
   private static void emitSlicedBodyDisintegration(
      TerminusEchoNode node, float dt,
      int cCyan, int cSilver, int cIndigo, int cMag, int cRoyal,
      RandomSource rand, GpuParticles particles
   ) {
      MeshPlaneSlicer.SplitMesh split = node.targetSplitMesh;
      Vec3 feet = node.targetFeetPos;
      if (split == null || feet == null || split.shellTriCount <= 0) {
         return;
      }

      float splitP = Mth.clamp((dt - 2.2F) / 7.5F, 0.0F, 1.0F);
      float burstEase = 1.0F - (float)Math.pow(1.0F - splitP, 3.0);
      float slideAmp = 0.58F * burstEase;
      float dissolveP = Mth.clamp((dt - 5.0F) / 17.5F, 0.0F, 1.0F);

      // 每 tick 按烧蚀峰值动态调整产出密度（烧蚀中段爆发最盛，尾段优雅收束）
      float densityBell = Mth.sin(Mth.clamp((dt - 3.5F) / 21.0F, 0.0F, 1.0F) * (float)Math.PI);
      int spawnPerTick = Math.max(8, Math.round(10.0F + 16.0F * densityBell));

      boolean hasRiftSink = !node.linkedRifts.isEmpty();
      Vec3 sinkPos = hasRiftSink ? node.linkedRifts.get(0).center() : feet.add(0.0, node.targetHeight * 0.75, 0.0);

      for (int i = 0; i < spawnPerTick; i++) {
         boolean fromCap = split.capTriCount > 0 && rand.nextFloat() < 0.28F;
         double wx, wy, wz;
         int half;
         if (fromCap) {
            int t = (node.dissolvedCursor++ * 7 + rand.nextInt(split.capTriCount)) % split.capTriCount;
            half = split.capHalf[t] & 1;
            int o9 = t * 9;
            float lx = (split.capPos[o9] + split.capPos[o9 + 3] + split.capPos[o9 + 6]) / 3.0F;
            float ly = (split.capPos[o9 + 1] + split.capPos[o9 + 4] + split.capPos[o9 + 7]) / 3.0F;
            float lz = (split.capPos[o9 + 2] + split.capPos[o9 + 5] + split.capPos[o9 + 8]) / 3.0F;
            float sgn = (half == 1) ? 1.0F : -1.0F;
            wx = feet.x + lx + node.sliceSlideDir.x * slideAmp * sgn;
            wy = feet.y + ly + node.sliceSlideDir.y * slideAmp * sgn + (half == 1 ? 0.16F * burstEase : 0.0F);
            wz = feet.z + lz + node.sliceSlideDir.z * slideAmp * sgn;
         } else {
            int t = (node.dissolvedCursor++ * 13 + rand.nextInt(split.shellTriCount)) % split.shellTriCount;
            half = split.shellHalf[t] & 1;
            int o9 = t * 9;
            float lx = (split.shellPos[o9] + split.shellPos[o9 + 3] + split.shellPos[o9 + 6]) / 3.0F;
            float ly = (split.shellPos[o9 + 1] + split.shellPos[o9 + 4] + split.shellPos[o9 + 7]) / 3.0F;
            float lz = (split.shellPos[o9 + 2] + split.shellPos[o9 + 5] + split.shellPos[o9 + 8]) / 3.0F;
            float sgn = (half == 1) ? 1.0F : -1.0F;
            wx = feet.x + lx + node.sliceSlideDir.x * slideAmp * sgn;
            wy = feet.y + ly + node.sliceSlideDir.y * slideAmp * sgn + (half == 1 ? 0.16F * burstEase : 0.0F);
            wz = feet.z + lz + node.sliceSlideDir.z * slideAmp * sgn;
         }

         // 选择 4 种高级 GPU 粒子形态与冷靛色阶（黑曜碎晶 -> 冰青流线 -> 铂银星核 -> 深渊散景）
         float roll = rand.nextFloat();
         GpuParticles.Shape shape;
         int rgb;
         float radius;
         float stretch;
         float hdr;
         if (roll < 0.44F) {
            shape = GpuParticles.Shape.DIAMOND_CRYSTAL;
            rgb = (rand.nextFloat() < 0.55F) ? cCyan : ((rand.nextFloat() < 0.65F) ? cIndigo : cRoyal);
            radius = 0.032F + rand.nextFloat() * 0.034F;
            stretch = 0.85F;
            hdr = 3.4F + dissolveP * 1.4F;
         } else if (roll < 0.72F) {
            shape = GpuParticles.Shape.STAR_CORE;
            rgb = (rand.nextFloat() < 0.60F) ? cSilver : cCyan;
            radius = 0.022F + rand.nextFloat() * 0.024F;
            stretch = 0.25F;
            hdr = 4.2F;
         } else if (roll < 0.90F) {
            shape = GpuParticles.Shape.VELOCITY_STREAK;
            rgb = (rand.nextFloat() < 0.18F) ? cMag : cCyan;
            radius = 0.018F + rand.nextFloat() * 0.014F;
            stretch = 1.9F + rand.nextFloat() * 0.9F;
            hdr = 4.2F;
         } else {
            shape = GpuParticles.Shape.HEX_BOKEH;
            rgb = (rand.nextFloat() < 0.5F) ? cIndigo : cRoyal;
            radius = 0.055F + rand.nextFloat() * 0.045F;
            stretch = 0.0F;
            hdr = 2.0F;
         }

         float sgn = (half == 1) ? 1.0F : -1.0F;
         float vx = node.sliceSlideDir.x * sgn * (0.04F + rand.nextFloat() * 0.07F) + (rand.nextFloat() - 0.5F) * 0.08F;
         float vy = 0.035F + rand.nextFloat() * 0.085F;
         float vz = node.sliceSlideDir.z * sgn * (0.04F + rand.nextFloat() * 0.07F) + (rand.nextFloat() - 0.5F) * 0.08F;

         GpuParticles.Operator op = GpuParticles.Operator.ZERO_G_DRIFT;
         float fieldStr = 0.018F;
         if (hasRiftSink && rand.nextFloat() < 0.45F) {
            op = GpuParticles.Operator.GRAVITY_PULL;
            fieldStr = 0.11F;
         } else if (rand.nextFloat() < 0.35F) {
            op = GpuParticles.Operator.KEPLER_VORTEX;
            fieldStr = 0.045F;
         }

         particles.spawn(
            wx, wy, wz, vx, vy, vz,
            sinkPos.x, sinkPos.y, sinkPos.z,
            0.0F, 1.0F, 0.0F,
            fieldStr, radius, stretch,
            rgb, hdr, 20 + rand.nextInt(22),
            op, shape
         );
      }
   }
}
