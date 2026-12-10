package QWQ.QingYi.annihilationblade.stellaris.fx.vacuum;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.geometry.FxMath;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.target.StellarisReliefArray;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.engine.capture.StellarisWorldCapture;
import QWQ.QingYi.annihilationblade.stellaris.audio.BlackHoleInteriorAudio;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import java.util.List;
import java.util.Random;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Step 2 电影级史瓦西测地线黑洞完整体（可复用于 {@code /stellaris debug test blackhole} 与后续 Step 7 SA A3）。
 * <p>
 * <ul>
 *   <li>CPU 侧每帧直接求解 {@code ViewProj} 的 3×3 齐次零空间（{@link #solveBobOffset(Matrix4f, Vector3f)}），
 *       在开启 View Bobbing / 疾跑 / 受击晃动时实现事件视界与爱因斯坦环零抖动；</li>
 *   <li>联动 {@link StellarisWorldCapture} 三轨世界捕获（原版 VBO / Embeddium 自建网格 / SSR 兜底）；</li>
 *   <li>内置诞生 → 稳态巡航 → 霍金脉动坍缩蒸发动态相变、螺旋磁场双极喷流与抵近透镜球内相对论光行差；</li>
 *   <li>支持选配环绕 3D 浮雕法阵 + 绕行/吸入 16k TBO 粒子与 3D 虹吸丝带，直观展示四层真前后互穿。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class BlackHoleFx extends StellarisEffect {
   private final Vec3 center;
   private final float baseRadius;
   private final float energyScale;
   private final float jetStrength;
   private final boolean companionShowcase;
   private final Random rng;

   private final Vector3f bobScratch = new Vector3f();
   private final Vector3f smoothCamVel = new Vector3f();
   private Vec3 prevCamPos;
   private long prevFrameNs;

   public BlackHoleFx(Vec3 center, float baseRadius, int durationTicks, float energyScale, float jetStrength, boolean companionShowcase, long seed) {
      super(Math.max(40, durationTicks));
      this.center = center;
      this.baseRadius = Math.max(0.8F, baseRadius);
      this.energyScale = Math.max(0.2F, energyScale);
      this.jetStrength = Math.max(0.0F, jetStrength);
      this.companionShowcase = companionShowcase;
      this.rng = new Random(seed);
   }

   /** 便捷构造实机验收完整体（20 秒充裕观察，带 3D 浮雕环、双极喷流与绕行粒子/丝带）。 */
   public static BlackHoleFx createShowcase(Vec3 center) {
      return new BlackHoleFx(center, 2.65F, 400, 1.38F, 0.92F, true, 0x57E11A2B4L);
   }

   /**
    * 由当前帧 {@code ViewProj} 矩阵提取 3×3 齐次零空间，精确求解 View Bobbing / 受击晃动导致的真实光心偏移 {@code bobCenter}。
    * <p>
    * 求解方程：{@code [r0; r1; r3] * p = -[w0; w1; w3]}，使 {@code ViewProj * vec4(p, 1)} 的 {@code (x, y, w)} 严格归零。
    */
   public static void solveBobOffset(Matrix4f viewProj, Vector3f outOffset) {
      // JOML Matrix4f 元素命名 mCR 表示第 C 列第 R 行：
      // Row 0 = (m00, m10, m20 | m30), Row 1 = (m01, m11, m21 | m31), Row 3 = (m03, m13, m23 | m33)
      Matrix3f m = new Matrix3f(
         viewProj.m00(), viewProj.m01(), viewProj.m03(), // col 0
         viewProj.m10(), viewProj.m11(), viewProj.m13(), // col 1
         viewProj.m20(), viewProj.m21(), viewProj.m23()  // col 2
      );
      float det = m.determinant();
      if (!Float.isFinite(det) || Math.abs(det) < 1.0E-7F) {
         outOffset.set(0.0F, 0.0F, 0.0F);
         return;
      }
      m.invert();
      outOffset.set(-viewProj.m30(), -viewProj.m31(), -viewProj.m33()).mul(m);
      if (!Float.isFinite(outOffset.x) || !Float.isFinite(outOffset.y) || !Float.isFinite(outOffset.z) || outOffset.lengthSquared() > 2.25F) {
         outOffset.set(0.0F, 0.0F, 0.0F);
      }
   }

   @Override
   public Vec3 focus() {
      return this.center;
   }

   @Override
   public double cullDistance() {
      return Math.max(240.0, this.baseRadius * 75.0);
   }

   @Override
   public void tick(ClientLevel level) {
      if (this.ageTicks() < (int)(this.lifetime * 0.88F)) {
         StellarisPhaseState.triggerExternalSurge(0.95F, 0.8F);
      }
   }

   @Override
   public void tickFallback(ClientLevel level) {
      if (this.ageTicks() % 3 == 0) {
         double ang = this.rng.nextDouble() * Math.PI * 2.0;
         double r = this.baseRadius * (1.2 + this.rng.nextDouble() * 1.8);
         level.addParticle(
            ParticleTypes.END_ROD,
            this.center.x + Math.cos(ang) * r,
            this.center.y + (this.rng.nextDouble() - 0.5) * this.baseRadius * 0.6,
            this.center.z + Math.sin(ang) * r,
            -Math.sin(ang) * 0.08, 0.01, Math.cos(ang) * 0.08
         );
      }
   }

   @Override
   @Nullable
   public StellarisWorldCapture.Request worldCaptureRequest(FxFrame frame, StellarisQuality.Spec quality) {
      float age = this.age(frame.partialTick);
      float fadeEnv = this.computeFadeEnvelope(age, frame.partialTick);
      if (fadeEnv <= 0.005F) {
         return null;
      }
      float radius = Math.max(48.0F, Math.min((float)quality.captureRadius(), this.baseRadius * 36.0F));
      return new StellarisWorldCapture.Request(this.center, radius, quality.captureEntities());
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      if (!this.companionShowcase) {
         return;
      }
      // 末段坍缩退场停止新发射，让绕行星尘顺滑汇入视界消散
      if (this.ageTicks() > (int)(this.lifetime * 0.84F)) {
         return;
      }
      Vector3f axis = this.computeDiskAxis((float)this.ageTicks());
      Vector3f u = new Vector3f();
      Vector3f v = new Vector3f();
      buildOrthoBasis(axis, u, v);

      int perTick = 32;
      StellarisParticles.Shape[] shapes = StellarisParticles.Shape.values();
      for (int i = 0; i < perTick; i++) {
         double ang = this.rng.nextDouble() * Math.PI * 2.0;
         double radial = this.baseRadius * (1.55 + this.rng.nextDouble() * 2.65);
         double height = (this.rng.nextDouble() - 0.5) * this.baseRadius * 0.62;
         double cosA = Math.cos(ang);
         double sinA = Math.sin(ang);

         double px = this.center.x + (u.x * cosA + v.x * sinA) * radial + axis.x * height;
         double py = this.center.y + (u.y * cosA + v.y * sinA) * radial + axis.y * height;
         double pz = this.center.z + (u.z * cosA + v.z * sinA) * radial + axis.z * height;

         // 给与开普勒相切的初速度，方便 TBO 顶点着色器立即可视化切向速度流线与相对论多普勒色移
         float tangSpeed = (float)(0.28 / Math.sqrt(Math.max(radial / this.baseRadius, 0.8)));
         float vx = (float)((-u.x * sinA + v.x * cosA) * tangSpeed);
         float vy = (float)((-u.y * sinA + v.y * cosA) * tangSpeed);
         float vz = (float)((-u.z * sinA + v.z * cosA) * tangSpeed);

         float roll = this.rng.nextFloat();
         int rgb = roll < 0.44F ? 0x1DF5FF : (roll < 0.72F ? 0xEFFBFF : (roll < 0.90F ? 0xFFB84D : 0x7C5CFF));
         float emit = 2.4F + this.rng.nextFloat() * 4.8F;
         StellarisParticles.Shape shape = roll < 0.48F ? StellarisParticles.Shape.VELOCITY_STREAK : shapes[this.rng.nextInt(4)];
         float stretch = shape == StellarisParticles.Shape.VELOCITY_STREAK ? (1.8F + this.rng.nextFloat() * 1.4F) : 0.0F;
         float pSize = shape == StellarisParticles.Shape.HEX_BOKEH
            ? (0.068F + this.rng.nextFloat() * 0.080F)
            : (0.032F + this.rng.nextFloat() * 0.052F);

         particles.spawn(
            px, py, pz,
            vx, vy, vz,
            this.center.x, this.center.y, this.center.z,
            axis.x, axis.y, axis.z,
            0.38F,
            pSize,
            stretch,
            rgb, emit,
            46 + this.rng.nextInt(38),
            StellarisParticles.Operator.KEPLER_VORTEX,
            shape
         );
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, StellarisRibbons ribbons) {
      if (!this.companionShowcase) {
         return;
      }
      float age = this.age(frame.partialTick);
      float env = this.computeFadeEnvelope(age, frame.partialTick);
      if (env <= 0.02F) {
         return;
      }
      Vector3f axis = this.computeDiskAxis(age);
      Vector3f u = new Vector3f();
      Vector3f v = new Vector3f();
      buildOrthoBasis(axis, u, v);

      int strands = 6;
      for (int i = 0; i < strands; i++) {
         double a0 = (Math.PI * 2.0 * i / strands) + age * 0.024;
         double a1 = a0 + 1.95;
         double rOut = this.baseRadius * 3.35;
         double rIn = this.baseRadius * 1.15;

         Vec3 start = this.center.add(
            (u.x * Math.cos(a0) + v.x * Math.sin(a0)) * rOut + axis.x * Math.sin(a0 * 1.5) * this.baseRadius * 0.65,
            (u.y * Math.cos(a0) + v.y * Math.sin(a0)) * rOut + axis.y * Math.sin(a0 * 1.5) * this.baseRadius * 0.65,
            (u.z * Math.cos(a0) + v.z * Math.sin(a0)) * rOut + axis.z * Math.sin(a0 * 1.5) * this.baseRadius * 0.65
         );
         Vec3 end = this.center.add(
            (u.x * Math.cos(a1) + v.x * Math.sin(a1)) * rIn + axis.x * Math.cos(a1 * 1.2) * this.baseRadius * 0.28,
            (u.y * Math.cos(a1) + v.y * Math.sin(a1)) * rIn + axis.y * Math.cos(a1 * 1.2) * this.baseRadius * 0.28,
            (u.z * Math.cos(a1) + v.z * Math.sin(a1)) * rIn + axis.z * Math.cos(a1 * 1.2) * this.baseRadius * 0.28
         );
         Vec3 ctrl = new Vec3(
            (u.x * Math.sin(a0 + 0.8) - v.x * Math.cos(a0 + 0.8)) * this.baseRadius * 1.35 + axis.x * 0.75,
            (u.y * Math.sin(a0 + 0.8) - v.y * Math.cos(a0 + 0.8)) * this.baseRadius * 1.35 + axis.y * 0.75,
            (u.z * Math.sin(a0 + 0.8) - v.z * Math.cos(a0 + 0.8)) * this.baseRadius * 1.35 + axis.z * 0.75
         );

         int rgb = (i % 3 == 0) ? 0x1DF5FF : ((i % 3 == 1) ? 0x7C5CFF : 0xFFB84D);
         StellarisRibbons.Style style = (i % 3 == 0) ? StellarisRibbons.Style.CELESTIAL_SIPHON
            : ((i % 3 == 1) ? StellarisRibbons.Style.FLOWING_PULSE : StellarisRibbons.Style.SOLID_ENERGY);
         ribbons.addCurvedRibbon(frame, start, end, ctrl, 14, 0.068F, rgb, 3.2F, 0.85F * env, style, i * 0.163F);
      }
   }

   @Override
   public void collectReliefArrays(FxFrame frame, StellarisQuality.Spec quality, List<StellarisReliefArray> out) {
      if (!this.companionShowcase) {
         return;
      }
      float age = this.age(frame.partialTick);
      float reveal = FxMath.easeInOutSine(FxMath.window(age, 0.0F, 26.0F));
      float fadeOut = 1.0F - FxMath.window(age, this.lifetime - 32.0F, this.lifetime);
      float fadeAlpha = fadeOut * this.cancelAlpha(frame.partialTick);
      if (reveal * fadeAlpha <= 0.005F) {
         return;
      }
      // 斜交大半径 3D 物理圆管浮雕浑天仪，前半圈横越事件视界前方、后半圈深入黑洞背后被真实吞没
      out.add(new StellarisReliefArray(
         this.center,
         new Vector3f(-0.42F, 0.80F, 0.42F),
         this.baseRadius * 2.85F,
         age * 0.018F,
         -age * 0.032F,
         1.08F,
         reveal,
         2.05F,
         0x1DF5FF,
         StellarisReliefArray.VARIANT_GRAND_ARMILLARY,
         fadeAlpha
      ));
   }

   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      if (!StellarisShaders.blackHoleReady()) {
         return;
      }
      float age = this.age(frame.partialTick);
      float progress = age / (float)this.lifetime;
      float birthT = FxMath.window(progress, 0.0F, 0.08F);
      float collapseT = FxMath.window(progress, 0.84F, 1.00F);
      float collapseRemain = 1.0F - collapseT;

      float radiusScale = (0.06F + 0.94F * FxMath.easeOutCubic(birthT))
         * (0.05F + 0.95F * (1.0F - FxMath.easeInCubic(collapseT)));
      float fadeEnv = FxMath.easeInOutSine(birthT) * (collapseRemain * collapseRemain) * this.cancelAlpha(frame.partialTick);
      if (fadeEnv <= 0.002F) {
         return;
      }

      float dynamicR = this.baseRadius * radiusScale;
      // Step 9.8：上报 D5 黑洞事件视界潜入声景距离（与 st_blackhole.fsh 的 rs = 0.285*R 完全同源）
      BlackHoleInteriorAudio.reportBlackHoleSample(frame.camera.distanceTo(this.center), dynamicR, fadeEnv);
      // 8 角点投影紧致 Scissor（覆盖极向相对论喷流 5.8R + 透镜包络护边，w <= 0.001 自动回退全屏）
      StellarisPass.ScreenRect rect = StellarisPass.projectSphereRect(frame, this.center, dynamicR * 6.05F);
      if (rect != null && rect.empty()) {
         return;
      }

      // 1. 求解当前帧 ViewProj 精确零空间偏移 bobCenter（走路/疾跑/受击晃动下事件视界纹丝不动）
      solveBobOffset(frame.viewProjection, this.bobScratch);

      // 2. 更新平滑相机相对速度，抵近透镜球内部时驱动相对论光行差与三波长多普勒谱移
      this.updateCameraVelocity(frame.camera);
      float camSpeed = this.smoothCamVel.length();
      float beta = Math.min(0.42F, camSpeed * 0.022F);
      float velX = camSpeed > 1.0E-4F ? (this.smoothCamVel.x / camSpeed) : 0.0F;
      float velY = camSpeed > 1.0E-4F ? (this.smoothCamVel.y / camSpeed) : 0.0F;
      float velZ = camSpeed > 1.0E-4F ? (this.smoothCamVel.z / camSpeed) : 0.0F;

      Vector3f rel = frame.rel(this.center);
      Vector3f axis = this.computeDiskAxis(age);
      // 诞生瞬间的微耀斑 + 坍缩尾段的霍金蒸发蓝白脉动（BhParams.x 仅传标称能量，退场包络由 BhParams.y = fadeEnv 统一驱动，杜绝 fadeEnv^2/3 骤暗）
      float birthFlash = (float)Math.exp(-Math.pow((birthT - 0.55F) / 0.25F, 2.0)) * 0.35F * (1.0F - birthT * 0.5F);
      float hawkingPulse = (float)Math.exp(-Math.pow((collapseT - 0.48F) / 0.22F, 2.0)) * 0.72F * collapseRemain;
      float nominalEnergy = this.energyScale + birthFlash;
      float bobX = this.bobScratch.x;
      float bobY = this.bobScratch.y;
      float bobZ = this.bobScratch.z;

      out.add(StellarisPass.heavyMrt(
         () -> StellarisShaders.blackHole,
         shader -> {
            shader.safeGetUniform("BhSphere").set(rel.x, rel.y, rel.z, dynamicR);
            shader.safeGetUniform("BhAxis").set(axis.x, axis.y, axis.z, 1.0F);
            shader.safeGetUniform("BhParams").set(nominalEnergy, fadeEnv, this.jetStrength, hawkingPulse);
            shader.safeGetUniform("BobOffset").set(bobX, bobY, bobZ, 1.0F);
            shader.safeGetUniform("CamVel").set(velX, velY, velZ, beta);
         },
         null,
         rect
      ));
   }

   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      float age = this.age(frame.partialTick);
      float env = this.computeFadeEnvelope(age, frame.partialTick);
      if (env <= 0.005F) {
         return;
      }
      optics.addBloomMultiplier(1.22F);
      optics.addAnamorphicStreak(1.18F * env, 1.55F, 0x8CF6FF);
      optics.addGodRaySource(frame, this.center, 1.15F * env, 0.968F, 0xA8F7FF);
      optics.enableAutoExposure(0.88F * env, 0.46F, 0.40F, 0.54F);
      optics.addVignette(0x02040D, 0.22F * env);
   }

   private float computeFadeEnvelope(float age, float partialTick) {
      float progress = age / (float)this.lifetime;
      float birthT = FxMath.window(progress, 0.0F, 0.08F);
      float collapseRemain = 1.0F - FxMath.window(progress, 0.84F, 1.00F);
      return FxMath.easeInOutSine(birthT) * (collapseRemain * collapseRemain) * this.cancelAlpha(partialTick);
   }

   private Vector3f computeDiskAxis(float ageTicks) {
      float tilt = 0.28F + (float)Math.sin(ageTicks * 0.015F) * 0.07F;
      float precess = ageTicks * 0.008F;
      return new Vector3f(
         (float)(Math.sin(tilt) * Math.cos(precess)),
         (float)Math.cos(tilt),
         (float)(Math.sin(tilt) * Math.sin(precess)) + 0.16F
      ).normalize();
   }

   private void updateCameraVelocity(Vec3 camPos) {
      long now = System.nanoTime();
      if (this.prevCamPos != null && this.prevFrameNs != 0L) {
         float dt = (now - this.prevFrameNs) / 1.0E9F;
         if (dt > 1.0E-4F && dt < 0.25F) {
            float vx = (float)((camPos.x - this.prevCamPos.x) / dt);
            float vy = (float)((camPos.y - this.prevCamPos.y) / dt);
            float vz = (float)((camPos.z - this.prevCamPos.z) / dt);
            this.smoothCamVel.lerp(new Vector3f(vx, vy, vz), 0.22F);
         }
      }
      this.prevCamPos = camPos;
      this.prevFrameNs = now;
   }

   private static void buildOrthoBasis(Vector3f normal, Vector3f outU, Vector3f outV) {
      Vector3f ref = Math.abs(normal.y) < 0.92F ? new Vector3f(0.0F, 1.0F, 0.0F) : new Vector3f(1.0F, 0.0F, 0.0F);
      ref.cross(normal, outU).normalize();
      normal.cross(outU, outV).normalize();
   }
}
