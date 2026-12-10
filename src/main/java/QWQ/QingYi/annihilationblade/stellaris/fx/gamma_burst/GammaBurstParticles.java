package QWQ.QingYi.annihilationblade.stellaris.fx.gamma_burst;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.debug.StellarisDiagnosticProfiler;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisCloudSuppression;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.target.StellarisReliefArray;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.pattern.GammaBurstPattern;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * SE 3「伽马霆爆」Tick、粒子喷流与 3D 能量丝带收集器（Step 9.2 自 {@link GammaBurstFx} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class GammaBurstParticles {
   private GammaBurstParticles() {
   }

   static void tick(GammaBurstFx fx, ClientLevel level) {
      // 露天开裂期间持续请求隐去原版方云，确保天顶立体星海裂口 100% 纯净无方云穿插（已由实机决策确认）
      int beamEnd = fx.spec.warningTicks() + fx.spec.beamTicks();
      if (fx.spec.skyOpen() && !fx.isCancelling() && fx.currentAge() < beamEnd + 6) {
         StellarisCloudSuppression.requestSuppress(4);
      }

      // 调试第 1 幕尾声自动衔接第 2 幕标准实战节奏
      if (fx.followUpShowcase != null && !fx.followUpSpawned && fx.currentAge() >= fx.totalLifetime() - 4) {
         fx.followUpSpawned = true;
         fx.followUpShowcase.run();
      }
   }

   static void tickFallback(GammaBurstFx fx, ClientLevel level) {
      // FALLBACK 档或引擎熔断时的纯客户端轻量粒子保底（零服务端发包）
      Vec3 g = fx.spec.groundPos();
      double rad = fx.spec.radius();
      int warn = fx.spec.warningTicks();
      int beamEnd = warn + fx.spec.beamTicks();
      if (fx.currentAge() < warn && (fx.currentAge() % 2 == 0)) {
         float p = fx.currentAge() / (float)Math.max(1, warn);
         double ringR = rad * (1.35 - 0.55 * p);
         for (int k = 0; k < 6; k++) {
            double a = (k / 6.0) * Math.PI * 2.0 + fx.currentAge() * 0.25;
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, g.x + Math.cos(a) * ringR, g.y + 0.3, g.z + Math.sin(a) * ringR, 0.0, 0.04, 0.0);
         }
         double topY = Math.min(28.0, fx.layout.arrayRelY()[0]);
         for (int k = 1; k <= 4; k++) {
            level.addParticle(ParticleTypes.END_ROD, g.x, g.y + topY * (k * 0.25), g.z, 0.0, -0.05, 0.0);
         }
      } else if (fx.currentAge() >= warn && fx.currentAge() < beamEnd) {
         if (fx.currentAge() == warn) {
            level.addParticle(ParticleTypes.FLASH, g.x, g.y + 1.0, g.z, 0.0, 0.0, 0.0);
         }
         double topY = Math.min(30.0, fx.layout.beamTopRelY());
         for (int k = 0; k < 5; k++) {
            level.addParticle(ParticleTypes.END_ROD, g.x + (level.random.nextDouble() - 0.5) * 0.8, g.y + level.random.nextDouble() * topY, g.z + (level.random.nextDouble() - 0.5) * 0.8, 0.0, -0.25, 0.0);
         }
      } else if (fx.currentAge() >= beamEnd && (fx.currentAge() % 2 == 0)) {
         // FALLBACK 余韵冷却兜底：星渊微粒与上升冷却青烟
         double cr = rad * 0.55;
         for (int k = 0; k < 3; k++) {
            double a = level.random.nextDouble() * Math.PI * 2.0;
            double d = level.random.nextDouble() * cr;
            level.addParticle(ParticleTypes.PORTAL, g.x + Math.cos(a) * d, g.y + 0.15, g.z + Math.sin(a) * d, 0.0, 0.08, 0.0);
         }
         level.addParticle(ParticleTypes.LARGE_SMOKE, g.x + (level.random.nextDouble() - 0.5) * 1.4, g.y + 0.5 + level.random.nextDouble() * 3.0, g.z + (level.random.nextDouble() - 0.5) * 1.4, 0.0, 0.09, 0.0);
      }
   }


   static void emitParticles(GammaBurstFx fx, ClientLevel level, StellarisParticles particles) {
      Vec3 g = fx.spec.groundPos();
      int warn = fx.spec.warningTicks();
      int beamEnd = warn + fx.spec.beamTicks();
      float r = fx.spec.radius();

      if (fx.currentAge() < warn) {
         float warnProg = fx.currentAge() / (float)Math.max(1, warn);
         // 1. 地表向靶心引力吸聚的星穹校准棱晶碎钻（GRAVITY_PULL 物理加速向心汇聚）
         int groundSpawns = warnProg > 0.72F ? 5 : 2;
         for (int i = 0; i < groundSpawns; i++) {
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            double dist = r * (0.45 + level.random.nextDouble() * 0.95);
            double px = g.x + Math.cos(ang) * dist;
            double py = g.y + 0.15 + level.random.nextDouble() * 0.45;
            double pz = g.z + Math.sin(ang) * dist;
            float vx = (float)(-Math.cos(ang) * (0.06 + 0.12 * warnProg));
            float vy = 0.05F + level.random.nextFloat() * 0.10F;
            float vz = (float)(-Math.sin(ang) * (0.06 + 0.12 * warnProg));
            int rgb = (i % 3 == 0) ? GammaBurstFx.COL_GOLD : GammaBurstFx.COL_CYAN;
            particles.spawn(
               px, py, pz,
               vx, vy, vz,
               g.x, g.y + 0.65, g.z,
               0.0F, 1.0F, 0.0F,
               0.42F + 0.55F * warnProg,
               0.07F + level.random.nextFloat() * 0.06F, 0.35F,
               rgb, 1.45F + 0.65F * warnProg,
               10 + level.random.nextInt(8),
               StellarisParticles.Operator.GRAVITY_PULL,
               StellarisParticles.Shape.DIAMOND_CRYSTAL
            );
         }

         // 2. 高空 3D 浮雕聚焦阵列开普勒旋流聚拢的电离星尘（KEPLER_VORTEX 沿环旋降）
         int topLayer = 0;
         double arrY = g.y + fx.layout.arrayRelY()[topLayer];
         double arrR = fx.layout.arrayRadius()[topLayer];
         for (int i = 0; i < 3; i++) {
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            double px = g.x + Math.cos(ang) * arrR * (0.55 + 0.45 * level.random.nextDouble());
            double pz = g.z + Math.sin(ang) * arrR * (0.55 + 0.45 * level.random.nextDouble());
            particles.spawn(
               px, arrY + (level.random.nextDouble() - 0.5) * 1.4, pz,
               (float)((g.x - px) * 0.03), -0.18F - level.random.nextFloat() * 0.16F, (float)((g.z - pz) * 0.03),
               g.x, arrY - 1.5, g.z,
               0.0F, 1.0F, 0.0F,
               0.65F,
               0.08F + level.random.nextFloat() * 0.07F, 0.25F,
               (i == 0) ? GammaBurstFx.COL_GOLD : GammaBurstFx.COL_CYAN, 1.55F,
               12 + level.random.nextInt(8),
               StellarisParticles.Operator.KEPLER_VORTEX,
               StellarisParticles.Shape.STAR_CORE
            );
         }
      } else if (fx.currentAge() >= warn && fx.currentAge() < beamEnd) {
         float strikeR = r * Math.max(0.55F, Math.min(1.65F, fx.spec.visualScale()));
         double coreR = strikeR * 0.44 * fx.layout.ceilingScale();
         double maxH = Math.min(28.0, fx.layout.beamTopRelY());

         if (!fx.impactBurstEmitted) {
            // 贯地首帧爆发（Step 5.3 升级：三形态同步炸裂——速度流线 × 棱晶残片 × 贴地余烬）
            fx.impactBurstEmitted = true;
            for (int i = 0; i < 64; i++) {
               double ang = (i / 64.0) * Math.PI * 2.0 + (level.random.nextDouble() - 0.5) * 0.14;
               double spd = 0.52 + level.random.nextDouble() * 0.85;
               particles.spawn(
                  g.x + Math.cos(ang) * 0.65, g.y + 0.35, g.z + Math.sin(ang) * 0.65,
                  (float)(Math.cos(ang) * spd), 0.16F + level.random.nextFloat() * 0.58F, (float)(Math.sin(ang) * spd),
                  g.x, g.y + 0.5, g.z,
                  0.0F, 1.0F, 0.0F,
                  0.0F,
                  0.11F + level.random.nextFloat() * 0.11F, 2.6F,
                  (i % 4 == 0) ? GammaBurstFx.COL_WHITE : ((i % 3 == 0) ? GammaBurstFx.COL_VIOLET : GammaBurstFx.COL_CYAN),
                  2.95F,
                  12 + level.random.nextInt(12),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  StellarisParticles.Shape.VELOCITY_STREAK
               );
            }
            for (int i = 0; i < 32; i++) {
               double ang = level.random.nextDouble() * Math.PI * 2.0;
               double spd = 0.34 + level.random.nextDouble() * 0.55;
               particles.spawn(
                  g.x + Math.cos(ang) * coreR, g.y + 0.45, g.z + Math.sin(ang) * coreR,
                  (float)(Math.cos(ang) * spd), 0.25F + level.random.nextFloat() * 0.55F, (float)(Math.sin(ang) * spd),
                  g.x, g.y + 1.0, g.z,
                  0.0F, 1.0F, 0.0F,
                  0.0F,
                  0.12F + level.random.nextFloat() * 0.09F, 1.4F,
                  (i % 3 == 0) ? GammaBurstFx.COL_GOLD : ((i % 2 == 0) ? GammaBurstFx.COL_CYAN : GammaBurstFx.COL_VIOLET),
                  2.55F,
                  16 + level.random.nextInt(14),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  StellarisParticles.Shape.DIAMOND_CRYSTAL
               );
            }
            for (int i = 0; i < 48; i++) {
               double ang = level.random.nextDouble() * Math.PI * 2.0;
               double dist = coreR * 0.75 + level.random.nextDouble() * strikeR * 0.85;
               double spd = 0.22 + level.random.nextDouble() * 0.42;
               particles.spawn(
                  g.x + Math.cos(ang) * dist, g.y + 0.14, g.z + Math.sin(ang) * dist,
                  (float)(Math.cos(ang) * spd), 0.04F + level.random.nextFloat() * 0.14F, (float)(Math.sin(ang) * spd),
                  g.x, g.y + 0.2, g.z,
                  0.0F, 1.0F, 0.0F,
                  0.0F,
                  0.13F + level.random.nextFloat() * 0.10F, 0.4F,
                  (i % 3 == 0) ? GammaBurstFx.COL_GOLD : GammaBurstFx.COL_CYAN,
                  2.35F,
                  18 + level.random.nextInt(16),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  StellarisParticles.Shape.GROUND_EMBER
               );
            }
         }

         // 1. 沿实心主柱热边界层高速螺旋卷升的电离星屑与速度流线
         for (int i = 0; i < 6; i++) {
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            double spawnR = coreR * (1.05 + level.random.nextDouble() * 0.70);
            double py = g.y + 0.3 + level.random.nextDouble() * maxH * 0.72;
            particles.spawn(
               g.x + Math.cos(ang) * spawnR, py, g.z + Math.sin(ang) * spawnR,
               (float)(Math.cos(ang) * 0.14), 0.32F + level.random.nextFloat() * 0.48F, (float)(Math.sin(ang) * 0.14),
               g.x, py + 4.5, g.z,
               0.0F, 1.0F, 0.0F,
               0.62F,
               0.08F + level.random.nextFloat() * 0.07F, 2.0F,
               (i == 0) ? GammaBurstFx.COL_WHITE : ((i == 1) ? GammaBurstFx.COL_GOLD : ((i % 2 == 0) ? GammaBurstFx.COL_CYAN : GammaBurstFx.COL_VIOLET)),
               2.25F,
               10 + level.random.nextInt(8),
               StellarisParticles.Operator.KEPLER_VORTEX,
               (i % 3 == 0) ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
         // 2. 随翻卷电离尘浪外推的贴地炽热余烬与尘顶电影六边形散景光斑
         float dustProg = GammaBurstFx.clamp01((fx.currentAge() - warn) / (float)Math.max(8, fx.spec.beamTicks() + 12));
         double dustFrontR = strikeR * (0.65 + 1.45 * (1.0 - Math.pow(1.0 - dustProg, 2.2)));
         for (int i = 0; i < 5; i++) {
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            double spd = 0.24 + level.random.nextDouble() * 0.38;
            particles.spawn(
               g.x + Math.cos(ang) * dustFrontR * 0.88, g.y + 0.18 + level.random.nextDouble() * 0.35, g.z + Math.sin(ang) * dustFrontR * 0.88,
               (float)(Math.cos(ang) * spd), 0.06F + level.random.nextFloat() * 0.18F, (float)(Math.sin(ang) * spd),
               g.x, g.y + 0.4, g.z,
               0.0F, 1.0F, 0.0F,
               0.0F,
               0.11F + level.random.nextFloat() * 0.09F, 0.5F,
               (i % 3 == 0) ? GammaBurstFx.COL_GOLD : ((i % 2 == 0) ? GammaBurstFx.COL_CYAN : GammaBurstFx.COL_VIOLET),
               2.15F,
               12 + level.random.nextInt(12),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               (i == 0) ? StellarisParticles.Shape.HEX_BOKEH : StellarisParticles.Shape.GROUND_EMBER
            );
         }
         // 3. 3D 体积闪电真实落点处激溅高压棱晶电弧火花
         if (fx.lightningGroundSnapped.length > 0) {
            for (int k = 0; k < 2; k++) {
               Vec3 lp = fx.lightningGroundSnapped[level.random.nextInt(fx.lightningGroundSnapped.length)];
               for (int j = 0; j < 3; j++) {
                  double ang = level.random.nextDouble() * Math.PI * 2.0;
                  double spd = 0.24 + level.random.nextDouble() * 0.46;
                  particles.spawn(
                     lp.x, lp.y + 0.16, lp.z,
                     (float)(Math.cos(ang) * spd), 0.18F + level.random.nextFloat() * 0.42F, (float)(Math.sin(ang) * spd),
                     lp.x, lp.y + 0.6, lp.z,
                     0.0F, 1.0F, 0.0F,
                     0.0F,
                     0.09F + level.random.nextFloat() * 0.07F, 2.2F,
                     (j == 0) ? GammaBurstFx.COL_WHITE : ((j == 1) ? GammaBurstFx.COL_CYAN : GammaBurstFx.COL_VIOLET),
                     2.80F,
                     8 + level.random.nextInt(8),
                     StellarisParticles.Operator.ZERO_G_DRIFT,
                     (j == 0) ? StellarisParticles.Shape.VELOCITY_STREAK : StellarisParticles.Shape.DIAMOND_CRYSTAL
                  );
               }
            }
         }
      } else if (fx.currentAge() >= beamEnd && fx.currentAge() < fx.totalLifetime() - 4) {
         // 余韵期：星渊炮坑微粒、黑体冷却余烬与沿高空残云柱上升的零重力焦外光斑
         float strikeR = r * Math.max(0.55F, Math.min(1.65F, fx.spec.visualScale()));
         float afterProg = GammaBurstFx.clamp01((fx.currentAge() - beamEnd) / (float)Math.max(1, fx.spec.aftermathTicks()));
         int count = afterProg < 0.55F ? 4 : 2;
         for (int i = 0; i < count; i++) {
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            boolean fromCrater = (i == 0);
            double dist = fromCrater ? (strikeR * level.random.nextDouble() * 0.52) : (strikeR * (0.45 + level.random.nextDouble() * 1.35));
            double py = g.y + (fromCrater ? (0.12 + level.random.nextDouble() * 0.45) : (0.18 + level.random.nextDouble() * (1.2 + afterProg * 4.5)));
            int col = fromCrater
               ? ((fx.currentAge() % 2 == 0) ? GammaBurstFx.COL_CYAN : GammaBurstFx.COL_VIOLET)
               : ((afterProg > 0.45F && i % 2 == 0) ? 0xFF6832 : ((i == 1) ? GammaBurstFx.COL_GOLD : GammaBurstFx.COL_VIOLET));
            particles.spawn(
               g.x + Math.cos(ang) * dist, py, g.z + Math.sin(ang) * dist,
               (float)(Math.cos(ang) * 0.03), 0.06F + level.random.nextFloat() * 0.14F, (float)(Math.sin(ang) * 0.03),
               g.x, g.y + 5.0, g.z,
               0.0F, 1.0F, 0.0F,
               0.0F,
               0.085F + level.random.nextFloat() * 0.065F, 0.22F,
               col,
               1.75F * (1.0F - afterProg * 0.55F),
               16 + level.random.nextInt(14),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               fromCrater ? StellarisParticles.Shape.STAR_CORE : ((i == 1) ? StellarisParticles.Shape.HEX_BOKEH : StellarisParticles.Shape.GROUND_EMBER)
            );
         }
      }
   }


   static void collectRibbons(GammaBurstFx fx, FxFrame frame, StellarisRibbons ribbons) {
      float t = fx.age(frame.partialTick);
      float warn = fx.spec.warningTicks();
      float beamEnd = warn + fx.spec.beamTicks();
      float cancel = fx.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F) {
         return;
      }
      Vec3 g = fx.spec.groundPos();

      // 1. 预警临爆（最后 25% 预警期）：从最下层聚焦环外缘向中心炮口拉出 3 道纤细高速聚能弧丝
      if (t < warn) {
         float warnProg = GammaBurstFx.clamp01(t / Math.max(1.0F, warn));
         float surge = GammaBurstFx.smoothstep(0.62F, 1.0F, warnProg);
         if (surge <= 0.01F) {
            return;
         }
         int bottomIdx = fx.layout.arrayLayerCount() - 1;
         double hubY = g.y + fx.layout.arrayRelY()[bottomIdx];
         double ringR = fx.layout.arrayRadius()[bottomIdx] * 0.92;
         float alpha = surge * cancel;
         Vec3 hubCenter = new Vec3(g.x, hubY - 0.1, g.z);
         for (int i = 0; i < 3; i++) {
            double baseAng = frame.time * 3.8 + i * (Math.PI * 2.0 / 3.0) + fx.seed01 * 6.28318;
            Vec3 p0 = new Vec3(g.x + Math.cos(baseAng) * ringR, hubY + 0.5, g.z + Math.sin(baseAng) * ringR);
            Vec3 ctrlOffset = new Vec3(
               Math.cos(baseAng + 0.85) * ringR * 0.35,
               -0.55 * fx.layout.ceilingScale(),
               Math.sin(baseAng + 0.85) * ringR * 0.35
            );
            int col = (i == 0) ? GammaBurstFx.COL_GOLD : GammaBurstFx.COL_CYAN;
            ribbons.addCurvedRibbon(
               frame, p0, hubCenter, ctrlOffset,
               8,
               0.072F * fx.layout.ceilingScale(),
               col,
               2.15F * alpha,
               0.92F * alpha,
               StellarisRibbons.Style.CELESTIAL_SIPHON,
               (fx.seed01 + i * 0.31F) % 1.0F
            );
         }
         return;
      }

      // 2. Step 5.3 贯地期：柱周高速跃迁高压电弧（Style.LIGHTNING_FILAMENT），连接 3D 浮雕环 / 主柱 / 条码壳 / 地表雷击点！
      if (t <= beamEnd + 2.0F) {
         float env = GammaBurstFx.smoothstep(0.0F, 1.2F, t - warn) * (1.0F - GammaBurstFx.smoothstep(beamEnd - 2.0F, beamEnd + 2.0F, t)) * cancel;
         if (env <= 0.01F) {
            return;
         }
         int arcStep = (int)Math.floor(frame.time * 9.5F);
         float strikeR = fx.spec.radius() * Math.max(0.55F, Math.min(1.65F, fx.spec.visualScale()));
         double coreR = Math.max(0.6, strikeR * 0.42 * fx.layout.ceilingScale());
         int bottomLayer = fx.layout.arrayLayerCount() - 1;
         double botRingY = g.y + fx.layout.arrayRelY()[bottomLayer];
         double botRingR = fx.layout.arrayRadius()[bottomLayer] * 0.82;

         // (a) 3 道上段浮雕环 ↔ 实心主柱跃迁高压电弧
         for (int i = 0; i < 3; i++) {
            float h0 = GammaBurstPattern.hash01(fx.spec.seed() + arcStep * 131L, 2100 + i * 17);
            float h1 = GammaBurstPattern.hash01(fx.spec.seed() + arcStep * 131L, 2107 + i * 17);
            double ang0 = h0 * Math.PI * 2.0;
            double ang1 = ang0 + (h1 - 0.5) * 1.1;
            Vec3 p0 = new Vec3(g.x + Math.cos(ang0) * botRingR, botRingY, g.z + Math.sin(ang0) * botRingR);
            Vec3 p1 = new Vec3(
               g.x + Math.cos(ang1) * coreR * 1.12,
               botRingY - (2.2 + h1 * 4.5) * fx.layout.ceilingScale(),
               g.z + Math.sin(ang1) * coreR * 1.12
            );
            Vec3 ctrl = new Vec3(Math.cos(ang0 + 0.4) * 1.25, -0.85 * fx.layout.ceilingScale(), Math.sin(ang0 + 0.4) * 1.25);
            ribbons.addCurvedRibbon(
               frame, p0, p1, ctrl,
               7, 0.088F * fx.layout.ceilingScale(),
               (i == 0) ? GammaBurstFx.COL_WHITE : GammaBurstFx.COL_CYAN,
               3.8F * env, 0.94F * env,
               StellarisRibbons.Style.LIGHTNING_FILAMENT, h0
            );
         }

         // (b) 3 道中段绕柱条码壳 ↔ 螺旋带切向高压跃迁弧
         double topBeamY = Math.min(22.0, fx.layout.beamTopRelY() * 0.78);
         for (int i = 0; i < 3; i++) {
            float h0 = GammaBurstPattern.hash01(fx.spec.seed() + arcStep * 197L, 2200 + i * 23);
            float h1 = GammaBurstPattern.hash01(fx.spec.seed() + arcStep * 197L, 2211 + i * 23);
            double ang0 = h0 * Math.PI * 2.0;
            double ang1 = ang0 + (0.65 + h1 * 0.75) * ((i % 2 == 0) ? 1.0 : -1.0);
            double y0 = g.y + 1.2 + topBeamY * (0.18 + i * 0.25 + h0 * 0.12);
            double y1 = y0 + (h1 - 0.5) * 2.6 * fx.layout.ceilingScale();
            double r0 = coreR * (1.28 + h0 * 0.45);
            double r1 = coreR * (1.42 + h1 * 0.52);
            Vec3 p0 = new Vec3(g.x + Math.cos(ang0) * r0, y0, g.z + Math.sin(ang0) * r0);
            Vec3 p1 = new Vec3(g.x + Math.cos(ang1) * r1, y1, g.z + Math.sin(ang1) * r1);
            double midA = 0.5 * (ang0 + ang1);
            Vec3 ctrl = new Vec3(Math.cos(midA) * coreR * 0.65, (h0 - 0.5) * 1.1, Math.sin(midA) * coreR * 0.65);
            ribbons.addCurvedRibbon(
               frame, p0, p1, ctrl,
               6, 0.076F * fx.layout.ceilingScale(),
               (i == 1) ? GammaBurstFx.COL_VIOLET : GammaBurstFx.COL_CYAN,
               3.4F * env, 0.88F * env,
               StellarisRibbons.Style.LIGHTNING_FILAMENT, h1
            );
         }

         // (c) 2~3 道贴地爬行电弧（自 3D 体积闪电落点爬向遥测外环，增强地表电离击穿临场感）
         int crawlCount = Math.min(3, fx.lightningGroundSnapped.length);
         for (int i = 0; i < crawlCount; i++) {
            int idx = (i + arcStep) % fx.lightningGroundSnapped.length;
            Vec3 start = fx.lightningGroundSnapped[idx].add(0.0, 0.18, 0.0);
            float h0 = GammaBurstPattern.hash01(fx.spec.seed() + arcStep * 251L, 2300 + i * 19);
            double outAng = Math.atan2(start.z - g.z, start.x - g.x) + (h0 - 0.5) * 0.95;
            double outDist = strikeR * (1.25 + 0.55 * h0);
            Vec3 end = new Vec3(g.x + Math.cos(outAng) * outDist, start.y + 0.12, g.z + Math.sin(outAng) * outDist);
            Vec3 ctrl = new Vec3((h0 - 0.5) * 0.8, 0.65 * fx.layout.ceilingScale(), (0.5 - h0) * 0.8);
            ribbons.addCurvedRibbon(
               frame, start, end, ctrl,
               6, 0.072F * fx.layout.ceilingScale(),
               (i == 0) ? GammaBurstFx.COL_WHITE : GammaBurstFx.COL_VIOLET,
               3.2F * env, 0.86F * env,
               StellarisRibbons.Style.LIGHTNING_FILAMENT, h0
            );
         }
      }
   }

}
