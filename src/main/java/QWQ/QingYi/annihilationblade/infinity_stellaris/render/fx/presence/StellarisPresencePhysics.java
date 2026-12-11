package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.presence;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 背后三轴浑天仪 × 六片偏振观测翼物理与姿态引擎（Step 3.3）。
 * <p>
 * <ul>
 *   <li>≥120Hz 固定子步（单帧上限 8 子步，暂停瞬间完全冻结）：临界阻尼弹簧 {@link CritSpring} + 限幅欠阻尼气动弹簧 {@link OscSpring}；</li>
 *   <li>7 态全姿态自动识别（{@code IDLE / WALK / SPRINT / HOVER / GLIDE / DIVE / COMBAT}），远程玩家采用重力残差滞空检测精准识别悬停；</li>
 *   <li>上/中/下三对翼独立相位滞后（{@code 0.00 / 0.055 / 0.110s}）+ 转身角速度鞭梢柔韧弯曲；</li>
 *   <li>三轴浑天仪单调连续积分自转 + 局部水平/竖直加速度陀螺进动倾角；</li>
 *   <li>6 条世界空间 12 节点阻尼弹簧翼尖光带链；</li>
 *   <li>预留 Step 4~7 {@link SkillOverride} 爆发接管钩子。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisPresencePhysics {
   public enum Posture {
      IDLE,
      WALK,
      SPRINT,
      HOVER,
      GLIDE,
      DIVE,
      COMBAT
   }

   /** 供 Step 4~7 技能释放瞬间接管翼展扩张、浑天仪超频旋转与能量暴涨的钩子。 */
   public static final class SkillOverride {
      public boolean active;
      public float spreadBoost;
      public float spinMultiplier = 1.0F;
      public float energyBoost;
      public float fadeOutOverride = -1.0F;
      public float remainingSec;

      public void reset() {
         this.active = false;
         this.spreadBoost = 0.0F;
         this.spinMultiplier = 1.0F;
         this.energyBoost = 0.0F;
         this.fadeOutOverride = -1.0F;
         this.remainingSec = 0.0F;
      }
   }

   /** 临界阻尼二阶弹簧（零超调平滑跟踪）。 */
   public static final class CritSpring {
      public float value;
      public float vel;

      public CritSpring(float initial) {
         this.value = initial;
      }

      public void step(float target, float omega, float dt) {
         float x = this.value - target;
         float a = -omega * omega * x - 2.0F * omega * this.vel;
         this.vel += a * dt;
         this.value += this.vel * dt;
         if (!Float.isFinite(this.value) || !Float.isFinite(this.vel)) {
            this.value = target;
            this.vel = 0.0F;
         }
      }
   }

   /** 限幅欠阻尼气动弹簧（赋予羽翼挥展弹性与收势微颤，绝不发散）。 */
   public static final class OscSpring {
      public float value;
      public float vel;

      public OscSpring(float initial) {
         this.value = initial;
      }

      public void step(float target, float omega, float zeta, float maxVel, float dt) {
         float x = this.value - target;
         float a = -omega * omega * x - 2.0F * zeta * omega * this.vel;
         this.vel = Mth.clamp(this.vel + a * dt, -maxVel, maxVel);
         this.value += this.vel * dt;
         if (!Float.isFinite(this.value) || !Float.isFinite(this.vel)) {
            this.value = target;
            this.vel = 0.0F;
         }
      }
   }

   public static final int WING_COUNT = 6;
   public static final int RIBBON_NODES = 16;
   private static final float FIXED_SUBSTEP = 1.0F / 120.0F;
   private static final int MAX_SUBSTEPS = 8;

   public final SkillOverride skillOverride = new SkillOverride();

   // 姿态与展开状态
   public Posture posture = Posture.IDLE;
   public final CritSpring deploySpring = new CritSpring(0.0F);
   public final CritSpring fpFadeSpring = new CritSpring(1.0F);
   public final CritSpring combatSpring = new CritSpring(0.0F);

   // 3 对翼独立弹簧（索引 0=上主翼, 1=中观测翼, 2=下稳定翼）
   public final OscSpring[] tierSpread = new OscSpring[]{new OscSpring(0.35F), new OscSpring(0.30F), new OscSpring(0.25F)};
   public final OscSpring[] tierSweep = new OscSpring[]{new OscSpring(0.22F), new OscSpring(0.28F), new OscSpring(0.36F)};
   public final OscSpring[] tierLift = new OscSpring[]{new OscSpring(0.18F), new OscSpring(0.02F), new OscSpring(-0.16F)};
   public final OscSpring[] tierWhip = new OscSpring[]{new OscSpring(0.0F), new OscSpring(0.0F), new OscSpring(0.0F)};
   // 相位滞后延迟环形缓冲（0.00s / 0.055s / 0.110s -> 0 / 7 / 13 子步）
   private final float[] spreadHistory = new float[16];
   private final float[] sweepHistory = new float[16];
   private final float[] liftHistory = new float[16];
   private int historyHead;

   // 三轴浑天仪单调连续积分角（rad）+ 陀螺进动倾角
   public final float[] ringAngle = new float[]{0.0F, 1.05F, 2.20F};
   public final CritSpring precessPitch = new CritSpring(0.0F);
   public final CritSpring precessRoll = new CritSpring(0.0F);
   public final CritSpring spinRateSpring = new CritSpring(1.0F);

   // 6 条翼尖 12 节点世界空间弹簧丝带链
   public final double[][] ribbonX = new double[WING_COUNT][RIBBON_NODES];
   public final double[][] ribbonY = new double[WING_COUNT][RIBBON_NODES];
   public final double[][] ribbonZ = new double[WING_COUNT][RIBBON_NODES];
   public final float[][] ribbonVx = new float[WING_COUNT][RIBBON_NODES];
   public final float[][] ribbonVy = new float[WING_COUNT][RIBBON_NODES];
   public final float[][] ribbonVz = new float[WING_COUNT][RIBBON_NODES];
   public final boolean[] ribbonInitialized = new boolean[WING_COUNT];

   // 运动微分历史
   private double prevPosX;
   private double prevPosY;
   private double prevPosZ;
   private float prevVx;
   private float prevVy;
   private float prevVz;
   private float prevBodyYaw;
   private float lastCombatPulseSec;
   private float simTimeSec;
   private float hoverAirborneSec;
   private float substepRemainder;
   private long lastStepNs;
   private boolean motionInit;

   public float simTime() {
      return this.simTimeSec;
   }

   /** 每渲染帧由实时玩家驱动推进 ≥120Hz 固定子步物理（暂停时 0 步冻结）。 */
   public void updateForPlayer(Player player, boolean shouldDeploy, boolean hideInFirstPerson, float partialTick) {
      long nowNs = System.nanoTime();
      float rawDt = this.lastStepNs == 0L ? (1.0F / 60.0F) : (nowNs - this.lastStepNs) / 1.0E9F;
      this.lastStepNs = nowNs;

      if (Minecraft.getInstance().isPaused()) {
         return;
      }
      float frameDt = Mth.clamp(rawDt, 0.0F, 0.05F);

      double px = Mth.lerp(partialTick, player.xo, player.getX());
      double py = Mth.lerp(partialTick, player.yo, player.getY());
      double pz = Mth.lerp(partialTick, player.zo, player.getZ());
      float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);

      float vx = 0.0F;
      float vy = 0.0F;
      float vz = 0.0F;
      float yawVelDeg = 0.0F;
      if (this.motionInit && frameDt > 1.0E-4F) {
         vx = (float)((px - this.prevPosX) / frameDt);
         vy = (float)((py - this.prevPosY) / frameDt);
         vz = (float)((pz - this.prevPosZ) / frameDt);
         // 异常传送保护：瞬移超 25m/s 不激发物理爆震
         if (vx * vx + vy * vy + vz * vz > 625.0F) {
            vx = vy = vz = 0.0F;
            this.resetRibbons();
         }
         float dYaw = Mth.wrapDegrees(bodyYaw - this.prevBodyYaw);
         yawVelDeg = Mth.clamp(dYaw / frameDt, -420.0F, 420.0F);
      } else {
         this.motionInit = true;
      }
      this.prevPosX = px;
      this.prevPosY = py;
      this.prevPosZ = pz;
      this.prevBodyYaw = bodyYaw;

      // 局部世界加速度（用于陀螺进动）
      float ax = frameDt > 1.0E-4F ? Mth.clamp((vx - this.prevVx) / frameDt, -25.0F, 25.0F) : 0.0F;
      float ay = frameDt > 1.0E-4F ? Mth.clamp((vy - this.prevVy) / frameDt, -25.0F, 25.0F) : 0.0F;
      float az = frameDt > 1.0E-4F ? Mth.clamp((vz - this.prevVz) / frameDt, -25.0F, 25.0F) : 0.0F;
      this.prevVx = vx;
      this.prevVy = vy;
      this.prevVz = vz;

      float horizSpeed = (float)Math.sqrt(vx * vx + vz * vz);
      boolean airborne = !player.onGround() && !player.isInWater() && !player.isPassenger();
      if (airborne && Math.abs(vy) < 1.6F && !player.isFallFlying()) {
         this.hoverAirborneSec = Math.min(2.0F, this.hoverAirborneSec + frameDt);
      } else {
         this.hoverAirborneSec = Math.max(0.0F, this.hoverAirborneSec - frameDt * 3.0F);
      }

      if (player.swingTime > 0 || player.attackAnim > 0.08F || player.hurtTime > 0) {
         this.lastCombatPulseSec = this.simTimeSec;
      }

      boolean inCombat = (this.simTimeSec - this.lastCombatPulseSec) < 1.25F || this.skillOverride.active;
      Posture detected = classifyPosture(player, horizSpeed, vy, airborne, this.hoverAirborneSec >= 0.20F, inCombat);
      this.posture = detected;

      // 将世界加速度投影至躯干局部前向与左向
      float yawRad = bodyYaw * Mth.DEG_TO_RAD;
      float fwdX = -Mth.sin(yawRad);
      float fwdZ = Mth.cos(yawRad);
      float leftX = Mth.cos(yawRad);
      float leftZ = Mth.sin(yawRad);
      float localFwdAcc = ax * fwdX + az * fwdZ;
      float localLeftAcc = ax * leftX + az * leftZ;

      float fpTarget = hideInFirstPerson ? 0.0F : 1.0F;
      if (this.skillOverride.active && this.skillOverride.fadeOutOverride >= 0.0F) {
         fpTarget = this.skillOverride.fadeOutOverride;
      }

      this.stepSimulation(
         frameDt,
         shouldDeploy ? 1.0F : 0.0F,
         fpTarget,
         inCombat ? 1.0F : 0.0F,
         localFwdAcc,
         localLeftAcc,
         ay,
         yawVelDeg
      );
   }

   /** 供 {@code /stellaris debug test presence} 独立预览体按时间自动轮播 4 态姿态。 */
   public void updateForShowcase(float showcaseAgeSec, float deployTarget) {
      long nowNs = System.nanoTime();
      float rawDt = this.lastStepNs == 0L ? (1.0F / 60.0F) : (nowNs - this.lastStepNs) / 1.0E9F;
      this.lastStepNs = nowNs;
      if (Minecraft.getInstance().isPaused()) {
         return;
      }
      float frameDt = Mth.clamp(rawDt, 0.0F, 0.05F);
      int phase = ((int)(showcaseAgeSec / 3.2F)) & 3;
      this.posture = switch (phase) {
         case 0 -> Posture.IDLE;
         case 1 -> Posture.SPRINT;
         case 2 -> Posture.HOVER;
         default -> Posture.COMBAT;
      };
      float yawWhip = Mth.sin(showcaseAgeSec * 1.4F) * 42.0F;
      float fwdAcc = (this.posture == Posture.SPRINT) ? 4.5F : 0.0F;
      this.stepSimulation(frameDt, deployTarget, 1.0F, this.posture == Posture.COMBAT ? 1.0F : 0.0F, fwdAcc, 0.0F, 0.0F, yawWhip);
   }

   private static Posture classifyPosture(Player player, float horizSpeed, float vy, boolean airborne, boolean sustainedHover, boolean inCombat) {
      if (inCombat) {
         return Posture.COMBAT;
      }
      if (player.isFallFlying()) {
         return Posture.GLIDE;
      }
      if (airborne && vy < -7.5F) {
         return Posture.DIVE;
      }
      if (player.getAbilities().flying || sustainedHover) {
         return Posture.HOVER;
      }
      if (player.isSprinting() || horizSpeed > 5.0F) {
         return Posture.SPRINT;
      }
      if (horizSpeed > 0.65F) {
         return Posture.WALK;
      }
      return Posture.IDLE;
   }

   private void stepSimulation(
      float frameDt,
      float deployTarget,
      float fpTarget,
      float combatTarget,
      float localFwdAcc,
      float localLeftAcc,
      float vertAcc,
      float yawVelDeg
   ) {
      if (this.skillOverride.active) {
         this.skillOverride.remainingSec -= frameDt;
         if (this.skillOverride.remainingSec <= 0.0F) {
            this.skillOverride.reset();
         }
      }

      // 7 态基础目标参数（spread=翼展张角0..1, sweep=后掠0..1, lift=抬升-1..1, spin=浑天仪转速倍率）
      float targetSpread;
      float targetSweep;
      float targetLift;
      float targetSpin;
      switch (this.posture) {
         case WALK -> {
            targetSpread = 0.56F;
            targetSweep = 0.34F;
            targetLift = 0.08F;
            targetSpin = 1.15F;
         }
         case SPRINT -> {
            targetSpread = 0.44F;
            targetSweep = 0.78F;
            targetLift = 0.16F;
            targetSpin = 1.75F;
         }
         case HOVER -> {
            targetSpread = 0.96F;
            targetSweep = 0.18F;
            targetLift = 0.38F;
            targetSpin = 1.45F;
         }
         case GLIDE -> {
            targetSpread = 1.00F;
            targetSweep = 0.62F;
            targetLift = 0.24F;
            targetSpin = 2.10F;
         }
         case DIVE -> {
            targetSpread = 0.24F;
            targetSweep = 0.94F;
            targetLift = 0.48F;
            targetSpin = 2.65F;
         }
         case COMBAT -> {
            targetSpread = 1.00F;
            targetSweep = 0.28F;
            targetLift = 0.32F;
            targetSpin = 2.85F;
         }
         default -> { // IDLE
            targetSpread = 0.64F;
            targetSweep = 0.22F;
            targetLift = 0.06F;
            targetSpin = 1.00F;
         }
      }

      if (this.skillOverride.active) {
         targetSpread = Mth.clamp(targetSpread + this.skillOverride.spreadBoost, 0.15F, 1.25F);
         targetSpin *= Math.max(0.25F, this.skillOverride.spinMultiplier);
         combatTarget = Math.max(combatTarget, Mth.clamp(this.skillOverride.energyBoost, 0.0F, 1.0F));
      }

      float whipTarget = Mth.clamp(-yawVelDeg / 240.0F, -0.65F, 0.65F);
      float precessPitchTarget = Mth.clamp(localFwdAcc * 0.022F + vertAcc * 0.015F, -0.45F, 0.45F);
      float precessRollTarget = Mth.clamp(-localLeftAcc * 0.024F + whipTarget * 0.28F, -0.45F, 0.45F);

      this.substepRemainder += frameDt;
      int steps = 0;
      while (this.substepRemainder >= FIXED_SUBSTEP && steps < MAX_SUBSTEPS) {
         this.substepRemainder -= FIXED_SUBSTEP;
         this.advanceSubstep(
            FIXED_SUBSTEP,
            deployTarget, fpTarget, combatTarget,
            targetSpread, targetSweep, targetLift, targetSpin,
            whipTarget, precessPitchTarget, precessRollTarget
         );
         steps++;
      }
      if (steps == 0 && frameDt > 1.0E-5F) {
         this.advanceSubstep(
            frameDt,
            deployTarget, fpTarget, combatTarget,
            targetSpread, targetSweep, targetLift, targetSpin,
            whipTarget, precessPitchTarget, precessRollTarget
         );
         this.substepRemainder = 0.0F;
      } else if (steps >= MAX_SUBSTEPS) {
         this.substepRemainder = 0.0F;
      }
   }

   private void advanceSubstep(
      float dt,
      float deployTarget,
      float fpTarget,
      float combatTarget,
      float targetSpread,
      float targetSweep,
      float targetLift,
      float targetSpin,
      float whipTarget,
      float precessPitchTarget,
      float precessRollTarget
   ) {
      this.simTimeSec += dt;

      // 呼吸与悬停节律
      float breathFreq = (this.posture == Posture.HOVER) ? 2.8F : (this.posture == Posture.COMBAT ? 3.4F : 1.35F);
      float breathAmp = (this.posture == Posture.HOVER) ? 0.10F : 0.045F;
      float breath = Mth.sin(this.simTimeSec * breathFreq) * breathAmp;

      // 记录延迟历史（环形缓冲，供 3 对翼按 0.00 / 0.055 / 0.110s 级联滞后读取）
      int head = this.historyHead & 15;
      this.spreadHistory[head] = targetSpread + breath;
      this.sweepHistory[head] = targetSweep;
      this.liftHistory[head] = targetLift + breath * 0.85F;
      this.historyHead = (head + 1) & 15;

      int[] lagSubsteps = new int[]{0, 7, 13};
      float[] tierOmegas = new float[]{11.5F, 9.6F, 8.2F};
      float[] tierZetas = new float[]{0.56F, 0.50F, 0.44F};
      for (int t = 0; t < 3; t++) {
         int idx = (head - lagSubsteps[t]) & 15;
         float tierPhaseBreath = Mth.sin(this.simTimeSec * breathFreq - t * 0.58F) * breathAmp * 0.65F;
         this.tierSpread[t].step(this.spreadHistory[idx] + tierPhaseBreath, tierOmegas[t], tierZetas[t], 8.0F, dt);
         this.tierSweep[t].step(this.sweepHistory[idx], tierOmegas[t] * 0.92F, 0.62F, 8.0F, dt);
         this.tierLift[t].step(this.liftHistory[idx] + tierPhaseBreath * 0.9F, tierOmegas[t] * 0.95F, 0.54F, 8.0F, dt);
         this.tierWhip[t].step(whipTarget * (1.0F + t * 0.25F), 10.0F - t * 1.1F, 0.48F, 6.0F, dt);
      }

      this.deploySpring.step(deployTarget, 10.5F, dt);
      this.fpFadeSpring.step(fpTarget, 14.0F, dt);
      this.combatSpring.step(combatTarget, 8.0F, dt);
      this.spinRateSpring.step(targetSpin, 6.5F, dt);
      this.precessPitch.step(precessPitchTarget, 9.5F, dt);
      this.precessRoll.step(precessRollTarget, 9.5F, dt);

      // 三轴浑天仪单调连续积分角（绝不因转速突变产生反向跳帧）
      float spin = Math.max(0.15F, this.spinRateSpring.value);
      this.ringAngle[0] = (this.ringAngle[0] + 0.52F * spin * dt) % Mth.TWO_PI;
      this.ringAngle[1] = (this.ringAngle[1] - 0.86F * spin * dt) % Mth.TWO_PI;
      this.ringAngle[2] = (this.ringAngle[2] + 1.38F * spin * dt) % Mth.TWO_PI;
   }

   /** 更新 6 条翼尖 12 节点世界空间弹簧拖尾链（在每次计算出本帧 6 个精确翼尖世界锚点后调用）。 */
   public void updateWingtipRibbons(Vec3[] wingTipsWorld, float dtSec) {
      if (Minecraft.getInstance().isPaused() || wingTipsWorld == null || wingTipsWorld.length < WING_COUNT) {
         return;
      }
      float dt = Mth.clamp(dtSec, 0.001F, 0.045F);
      float damp = (float)Math.exp(-8.5 * dt);

      for (int w = 0; w < WING_COUNT; w++) {
         Vec3 anchor = wingTipsWorld[w];
         if (anchor == null) {
            continue;
         }
         double[] rx = this.ribbonX[w];
         double[] ry = this.ribbonY[w];
         double[] rz = this.ribbonZ[w];
         float[] vx = this.ribbonVx[w];
         float[] vy = this.ribbonVy[w];
         float[] vz = this.ribbonVz[w];

         if (!this.ribbonInitialized[w] || anchor.distanceToSqr(rx[0], ry[0], rz[0]) > 36.0) {
            for (int n = 0; n < RIBBON_NODES; n++) {
               rx[n] = anchor.x;
               ry[n] = anchor.y;
               rz[n] = anchor.z;
               vx[n] = vy[n] = vz[n] = 0.0F;
            }
            this.ribbonInitialized[w] = true;
            continue;
         }

         rx[0] = anchor.x;
         ry[0] = anchor.y;
         rz[0] = anchor.z;
         float restLen = (w < 2) ? 0.115F : (w < 4 ? 0.095F : 0.075F);
         float swirl = (w % 2 == 0) ? 1.0F : -1.0F;

         for (int n = 1; n < RIBBON_NODES; n++) {
            double dx = rx[n - 1] - rx[n];
            double dy = ry[n - 1] - ry[n];
            double dz = rz[n - 1] - rz[n];
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

            float springK = 140.0F;
            if (dist > 1.0E-4) {
               double stretch = dist - restLen;
               double invD = 1.0 / dist;
               if (stretch > 0.0) {
                  vx[n] += (float)(dx * invD * stretch * springK * dt);
                  vy[n] += (float)(dy * invD * stretch * springK * dt);
                  vz[n] += (float)(dz * invD * stretch * springK * dt);
               }
            }
            // 轻微星尘上升热漂 + 优雅螺旋摆动
            float phase = this.simTimeSec * 3.8F - n * 0.45F + w * 1.1F;
            vy[n] += (0.28F + 0.24F * Mth.sin(phase)) * dt;
            vx[n] += swirl * 0.18F * Mth.cos(phase) * dt;
            vz[n] += swirl * 0.18F * Mth.sin(phase * 0.8F) * dt;

            vx[n] *= damp;
            vy[n] *= damp;
            vz[n] *= damp;
            rx[n] += vx[n] * dt;
            ry[n] += vy[n] * dt;
            rz[n] += vz[n] * dt;

            // 硬距约束防撕裂拉伸
            dx = rx[n] - rx[n - 1];
            dy = ry[n] - ry[n - 1];
            dz = rz[n] - rz[n - 1];
            double postDist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double maxSeg = restLen * 1.65;
            if (postDist > maxSeg) {
               double scale = maxSeg / postDist;
               rx[n] = rx[n - 1] + dx * scale;
               ry[n] = ry[n - 1] + dy * scale;
               rz[n] = rz[n - 1] + dz * scale;
            }
         }
      }
   }

   public void resetRibbons() {
      for (int w = 0; w < WING_COUNT; w++) {
         this.ribbonInitialized[w] = false;
      }
   }

   /** 返回当前综合可见透明度（受展开动画 × 第一人称淡出影响）。 */
   public float effectiveAlpha() {
      return Mth.clamp(this.deploySpring.value, 0.0F, 1.0F) * Mth.clamp(this.fpFadeSpring.value, 0.0F, 1.0F);
   }
}
