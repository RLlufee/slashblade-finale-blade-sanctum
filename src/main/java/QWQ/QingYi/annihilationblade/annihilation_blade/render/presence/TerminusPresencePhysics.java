package QWQ.QingYi.annihilationblade.annihilation_blade.render.presence;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃背后常驻奇观「裂隙牵引的游动碎镜群 × 倾斜破缺断轨」独立动力学物理引擎（Step T2.2 重铸版）。
 * <p>
 * <ul>
 *   <li><b>120Hz 固定子步 + 暂停冻结 + 瞬移保护</b>：30 / 60 / 144 / 240 FPS 手感完全一致，按 ESC 立即定格，瞬移不炸飞；</li>
 *   <li><b>8 片独立阻尼弹簧与错位游动轨迹</b>：每片拥有独立的质心小范围 3D 游动（水平 0.08~0.18m / 竖直 0.06~0.14m / 纵深 0.06~0.16m）、
 *       不同步 3D 翻转以及差异化阻尼频率（有的先摆、有的慢半拍），并含躯干安全净空推斥防穿模；</li>
 *   <li><b>四态节奏</b>：待机慢游呼吸与内片间歇掠近裂口、移动/转身差异滞后跟回、蓄力/连斩裂口张开且轨迹收紧加速翻面、
 *       拔刀短促撕裂弹散与纳刀非对称掠边合缝。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPresencePhysics {
   public static final int MAX_SHARDS = 8;
   private static final float TAU = (float)(Math.PI * 2.0);
   private static final float FIXED_SUBSTEP = 1.0F / 120.0F;
   private static final int MAX_SUBSTEPS = 8;
   private static final float UNSHEATHE_BURST_DUR = 0.66F;
   private static final float SHEATHE_SEAL_DUR = 0.50F;

   /**
    * 8 片碎镜静态构图与动力学规格（按画质优先级排序：前 4 片、前 6 片、全部 8 片各自保持非对称均衡构图）。
    * <ul>
    *   <li>#0~#3（Low 4 片）：左上主大镜 + 右下中长镜 + 右上近裂口灵动片 + 左下远深景中片；</li>
    *   <li>#4~#5（Balanced 6 片）：新增右远狭长锋梭 + 左近裂口游离小锋片；</li>
    *   <li>#6~#7（Cinematic/Ultimate 8 片）：新增左远外侧厚斜镜 + 高位微锋碎晶打破圆包络。</li>
    * </ul>
    */
   public static final class ShardSpec {
      public final float baseLeft;
      public final float baseUp;
      public final float baseBack;
      public final float halfW;
      public final float halfH;
      public final float thickness;
      public final int sides;
      public final int polyProfile;
      // 自主游动轨道参数（非同步 3D 缓慢轨迹）
      public final float driftAmpX;
      public final float driftAmpY;
      public final float driftAmpZ;
      public final float driftFreq;
      public final float phase;
      // 独立阻尼惯性参数（决定转身/移动谁先摆、谁慢半拍）
      public final float lagOmega;
      public final float lagZeta;
      public final float lagGain;
      // 基础 3D 倾角与主动翻面权重
      public final float baseYaw;
      public final float basePitch;
      public final float baseRoll;
      public final float flipWeight;
      public final float riftApproachGain;
      public final float seed;

      ShardSpec(
         float baseLeft, float baseUp, float baseBack,
         float halfW, float halfH, float thickness,
         int sides, int polyProfile,
         float driftAmpX, float driftAmpY, float driftAmpZ, float driftFreq, float phase,
         float lagOmega, float lagZeta, float lagGain,
         float baseYaw, float basePitch, float baseRoll,
         float flipWeight, float riftApproachGain, float seed
      ) {
         this.baseLeft = baseLeft;
         this.baseUp = baseUp;
         this.baseBack = baseBack;
         this.halfW = halfW;
         this.halfH = halfH;
         this.thickness = thickness;
         this.sides = sides;
         this.polyProfile = polyProfile;
         this.driftAmpX = driftAmpX;
         this.driftAmpY = driftAmpY;
         this.driftAmpZ = driftAmpZ;
         this.driftFreq = driftFreq;
         this.phase = phase;
         this.lagOmega = lagOmega;
         this.lagZeta = lagZeta;
         this.lagGain = lagGain;
         this.baseYaw = baseYaw;
         this.basePitch = basePitch;
         this.baseRoll = baseRoll;
         this.flipWeight = flipWeight;
         this.riftApproachGain = riftApproachGain;
         this.seed = seed;
      }
   }

   public static final ShardSpec[] SHARD_SPECS = new ShardSpec[]{
      // #0 左上主大镜（中景偏高外展，沉稳滞后，斜削六边长镜）
      new ShardSpec(
         +0.86F, 1.72F, 0.60F, 0.21F, 0.39F, 0.013F, 6, 0,
         0.13F, 0.10F, 0.09F, 0.41F, 0.35F,
         5.4F, 0.78F, 0.96F,
         +0.30F, -0.16F, +0.24F, 0.42F, 0.14F, 0.09F
      ),
      // #1 右下中长锐片（中远景，狭长五边，蓄力主动翻面露出切壁与暗面）
      new ShardSpec(
         -0.84F, 0.88F, 0.72F, 0.16F, 0.35F, 0.012F, 5, 1,
         0.14F, 0.10F, 0.11F, 0.49F, 2.18F,
         6.6F, 0.74F, 0.92F,
         -0.40F, +0.20F, -0.32F, 1.00F, 0.10F, 0.23F
      ),
      // #2 右上近裂口灵动小镜（前景，轻快响应，待机偶发游近裂口后滑离）
      new ShardSpec(
         -0.56F, 1.58F, 0.46F, 0.12F, 0.23F, 0.010F, 5, 2,
         0.11F, 0.09F, 0.08F, 0.67F, 4.10F,
         9.4F, 0.65F, 0.76F,
         -0.26F, -0.14F, -0.40F, 0.92F, 0.54F, 0.37F
      ),
      // #3 左下深景斜片（远景偏下内敛，与 #0 拉开充裕竖向负空间，最慵懒慢半拍跟回）
      new ShardSpec(
         +0.58F, 0.78F, 0.78F, 0.17F, 0.25F, 0.012F, 6, 3,
         0.14F, 0.10F, 0.13F, 0.36F, 5.42F,
         4.8F, 0.82F, 1.08F,
         +0.44F, +0.24F, +0.34F, 0.55F, 0.08F, 0.51F
      ),
      // #4 极右外飘狭长锋梭（远景外侧，拉伸构图斜张力）
      new ShardSpec(
         -1.22F, 1.42F, 0.84F, 0.12F, 0.34F, 0.009F, 5, 4,
         0.16F, 0.12F, 0.14F, 0.45F, 1.15F,
         5.9F, 0.71F, 1.14F,
         -0.52F, -0.14F, +0.20F, 0.78F, 0.06F, 0.64F
      ),
      // #5 左中近裂口小锋晶（前景，最敏捷，待机/纳刀擦过裂口下缘）
      new ShardSpec(
         +0.44F, 1.16F, 0.44F, 0.095F, 0.20F, 0.008F, 4, 5,
         0.09F, 0.07F, 0.07F, 0.74F, 3.05F,
         10.4F, 0.61F, 0.72F,
         +0.24F, +0.15F, +0.48F, 1.05F, 0.58F, 0.77F
      ),
      // #6 极左外侧斜厚镜（远景外展，与 #0/#3 三角错位零重叠）
      new ShardSpec(
         +1.34F, 1.18F, 0.88F, 0.15F, 0.29F, 0.011F, 6, 6,
         0.15F, 0.11F, 0.15F, 0.38F, 4.72F,
         5.1F, 0.77F, 1.12F,
         +0.48F, -0.18F, -0.26F, 0.86F, 0.05F, 0.88F
      ),
      // #7 高位游离微锋片（中高远景，打破顶弧轮廓）
      new ShardSpec(
         -0.22F, 1.98F, 0.70F, 0.09F, 0.20F, 0.008F, 4, 7,
         0.11F, 0.08F, 0.10F, 0.61F, 0.92F,
         8.2F, 0.66F, 0.88F,
         -0.20F, -0.30F, +0.44F, 0.64F, 0.22F, 0.96F
      )
   };

   /** 限幅二阶阻尼弹簧（支持过冲弹性、差异化阻尼与 NaN 免疫）。 */
   public static final class Spring {
      public float value;
      public float vel;

      public void step(float target, float omega, float zeta, float maxVel, float dt) {
         float safeDt = Math.max(0.0005F, Math.min(0.025F, dt));
         float accel = omega * omega * (target - this.value) - 2.0F * zeta * omega * this.vel;
         this.vel = Mth.clamp(this.vel + accel * safeDt, -maxVel, maxVel);
         this.value += this.vel * safeDt;
         if (!Float.isFinite(this.value) || !Float.isFinite(this.vel)) {
            this.value = target;
            this.vel = 0.0F;
         }
      }

      public void step(float target, float omega, float zeta, float dt) {
         this.step(target, omega, zeta, 18.0F, dt);
      }
   }

   public final Spring deploySpring = new Spring();
   public final Spring fpFadeSpring = new Spring();
   public final Spring combatSpring = new Spring();
   public final Spring riftOpenSpring = new Spring();
   public final Spring radialSpreadSpring = new Spring();

   // 8 片碎镜各自独立的惯性滞后与翻转弹簧（实现真正的不同步滞后与先后跟回）
   private final Spring[] shardLagLeft = new Spring[MAX_SHARDS];
   private final Spring[] shardLagUp = new Spring[MAX_SHARDS];
   private final Spring[] shardLagBack = new Spring[MAX_SHARDS];
   private final Spring[] shardFlipSpring = new Spring[MAX_SHARDS];
   private final Spring[] shardKickSpring = new Spring[MAX_SHARDS];

   // 本帧最终输出给构网器的每片局部坐标（相对躯干基：left, up, back）与三维姿态角（rad）
   public final float[] shardLocalLeft = new float[MAX_SHARDS];
   public final float[] shardLocalUp = new float[MAX_SHARDS];
   public final float[] shardLocalBack = new float[MAX_SHARDS];
   public final float[] shardYawRad = new float[MAX_SHARDS];
   public final float[] shardPitchRad = new float[MAX_SHARDS];
   public final float[] shardRollRad = new float[MAX_SHARDS];
   /** 每片靠近中心裂口的牵引活跃度（0..1，用于偶尔闪烁短促牵引细丝与微提亮内侧切边）。 */
   public final float[] shardRiftAffinity = new float[MAX_SHARDS];

   // 倾斜主断轨与深景短弧的连续积分角和流光脉冲位置
   public float mainArcAngle;
   public float subArcAngleA;
   public float subArcAngleB;
   public float arcPulsePhase;
   public float arcSweepBoost;
   public float slitOpenness = 0.22F;
   public float simTimeSec;

   // 拔刀 / 纳刀演出计时器（< 0 表示未激活）
   public float unsheatheWaveAge = -1.0F;
   public float sheatheSealAge = -1.0F;

   private double prevX;
   private double prevY;
   private double prevZ;
   private float prevBodyYaw;
   private boolean poseInitialized;
   private float substepRemainder;
   private long lastNs;

   public TerminusPresencePhysics() {
      for (int i = 0; i < MAX_SHARDS; i++) {
         this.shardLagLeft[i] = new Spring();
         this.shardLagUp[i] = new Spring();
         this.shardLagBack[i] = new Spring();
         this.shardFlipSpring[i] = new Spring();
         this.shardKickSpring[i] = new Spring();
      }
      this.evaluateShardPoses();
   }

   public void triggerUnsheatheBurst() {
      this.unsheatheWaveAge = 0.0F;
      this.sheatheSealAge = -1.0F;
      this.deploySpring.vel = Math.max(this.deploySpring.vel, 3.2F);
      this.riftOpenSpring.vel = Math.max(this.riftOpenSpring.vel, 5.2F);
      this.radialSpreadSpring.vel = Math.max(this.radialSpreadSpring.vel, 2.8F);
      this.arcSweepBoost = 1.0F;
      for (int i = 0; i < MAX_SHARDS; i++) {
         ShardSpec s = SHARD_SPECS[i];
         // 靠近裂口的碎镜被弹得更干脆，外围碎镜滞后微震
         float kick = (s.baseBack < 0.62F) ? 3.4F : 2.1F;
         this.shardKickSpring[i].vel = Math.max(this.shardKickSpring[i].vel, kick * (0.85F + 0.30F * s.seed));
      }
   }

   public void triggerSheatheSeal() {
      this.sheatheSealAge = 0.0F;
      this.deploySpring.vel = Math.min(this.deploySpring.vel, -1.8F);
      this.riftOpenSpring.vel = Math.min(this.riftOpenSpring.vel, -3.5F);
   }

   public void updateForPlayer(Player player, boolean holding, boolean hideInFirstPerson, float partialTick) {
      float frameDt = consumeDt();
      if (Minecraft.getInstance().isPaused()) {
         return;
      }

      double px = Mth.lerp(partialTick, player.xo, player.getX());
      double py = Mth.lerp(partialTick, player.yo, player.getY());
      double pz = Mth.lerp(partialTick, player.zo, player.getZ());
      float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);

      float vx = 0.0F;
      float vy = 0.0F;
      float vz = 0.0F;
      float yawRateDeg = 0.0F;
      if (this.poseInitialized && frameDt > 1.0E-4F) {
         vx = (float)((px - this.prevX) / frameDt);
         vy = (float)((py - this.prevY) / frameDt);
         vz = (float)((pz - this.prevZ) / frameDt);
         // 瞬移 / 断空瞬闪防爆震保护（> 25m/s 视为非连续位移）
         if (vx * vx + vy * vy + vz * vz > 625.0F) {
            vx = vy = vz = 0.0F;
            yawRateDeg = 0.0F;
         } else {
            yawRateDeg = Mth.clamp(Mth.wrapDegrees(bodyYaw - this.prevBodyYaw) / frameDt, -420.0F, 420.0F);
         }
      }
      this.prevX = px;
      this.prevY = py;
      this.prevZ = pz;
      this.prevBodyYaw = bodyYaw;
      this.poseInitialized = true;

      float yawRad = bodyYaw * Mth.DEG_TO_RAD;
      float fwdX = -Mth.sin(yawRad);
      float fwdZ = Mth.cos(yawRad);
      float leftX = Mth.cos(yawRad);
      float leftZ = Mth.sin(yawRad);
      float localFwdVel = vx * fwdX + vz * fwdZ;
      float localLeftVel = vx * leftX + vz * leftZ;

      float liberation = TerminusPhaseState.liberationPhase();
      float momentum = TerminusPhaseState.swingMomentum();
      float charge = TerminusPhaseState.chargeRatio();
      float combatTarget = Mth.clamp(Math.max(Math.max(liberation, charge), momentum * 0.90F), 0.0F, 1.0F);

      this.stepSimulation(
         frameDt,
         holding ? 1.0F : 0.0F,
         hideInFirstPerson ? 0.0F : 1.0F,
         combatTarget,
         localFwdVel,
         localLeftVel,
         vy,
         yawRateDeg
      );
   }

   /** 供 {@code /terminus debug test presence} 自动循环演示「待机慢游 → 转身惯性 → 蓄力翻面 → 拔刀/纳刀」。 */
   public void updateForShowcase(float ageSec, float deployTarget, float baseCombat) {
      float frameDt = consumeDt();
      if (Minecraft.getInstance().isPaused()) {
         return;
      }
      // 每 10 秒一个完整状态演示周期
      float cycle = ageSec % 10.0F;
      float combatTarget = baseCombat;
      float yawRateDeg = 0.0F;
      float fwdVel = 0.0F;
      if (cycle >= 2.8F && cycle < 5.4F) {
         // 模拟连续左右转身与步伐惯性
         yawRateDeg = Mth.sin((cycle - 2.8F) * 2.4F) * 140.0F;
         fwdVel = 3.2F;
      } else if (cycle >= 5.4F && cycle < 8.4F) {
         // 模拟蓄力/连斩加速、裂口张开、碎镜翻面
         combatTarget = Math.max(baseCombat, 0.88F);
         yawRateDeg = Mth.cos((cycle - 5.4F) * 1.6F) * 35.0F;
      } else if (cycle >= 8.4F && cycle < 8.55F && this.unsheatheWaveAge < 0.0F) {
         this.triggerUnsheatheBurst();
      }
      this.stepSimulation(frameDt, deployTarget, 1.0F, combatTarget, fwdVel, 0.0F, 0.0F, yawRateDeg);
   }

   /** 供离线渲染/单元测试以确定性输入驱动指定步数，无系统时钟依赖。 */
   public void stepDeterministic(
      float dtSec,
      float deployTarget,
      float fpTarget,
      float combatTarget,
      float localFwdVel,
      float localLeftVel,
      float vertVel,
      float yawRateDeg
   ) {
      this.stepSimulation(dtSec, deployTarget, fpTarget, combatTarget, localFwdVel, localLeftVel, vertVel, yawRateDeg);
   }

   private void stepSimulation(
      float frameDt,
      float deployTarget,
      float fpTarget,
      float combatTarget,
      float localFwdVel,
      float localLeftVel,
      float vertVel,
      float yawRateDeg
   ) {
      float safeFrameDt = Mth.clamp(frameDt, 0.0F, 0.05F);
      this.substepRemainder += safeFrameDt;
      int steps = 0;
      while (this.substepRemainder >= FIXED_SUBSTEP && steps < MAX_SUBSTEPS) {
         this.substepRemainder -= FIXED_SUBSTEP;
         this.advanceSubstep(FIXED_SUBSTEP, deployTarget, fpTarget, combatTarget, localFwdVel, localLeftVel, vertVel, yawRateDeg);
         steps++;
      }
      if (steps == 0 && safeFrameDt > 1.0E-5F) {
         this.advanceSubstep(safeFrameDt, deployTarget, fpTarget, combatTarget, localFwdVel, localLeftVel, vertVel, yawRateDeg);
         this.substepRemainder = 0.0F;
      } else if (steps >= MAX_SUBSTEPS) {
         this.substepRemainder = 0.0F;
      }
      this.evaluateShardPoses();
   }

   private void advanceSubstep(
      float dt,
      float deployTarget,
      float fpTarget,
      float combatTarget,
      float localFwdVel,
      float localLeftVel,
      float vertVel,
      float yawRateDeg
   ) {
      this.simTimeSec += dt;

      if (this.unsheatheWaveAge >= 0.0F) {
         this.unsheatheWaveAge += dt;
         if (this.unsheatheWaveAge >= UNSHEATHE_BURST_DUR) {
            this.unsheatheWaveAge = -1.0F;
         }
      }
      if (this.sheatheSealAge >= 0.0F) {
         this.sheatheSealAge += dt;
         if (this.sheatheSealAge >= SHEATHE_SEAL_DUR) {
            this.sheatheSealAge = -1.0F;
         }
      }

      boolean sheatheActive = this.sheatheSealAge >= 0.0F;
      float effectiveDeploy = sheatheActive ? 0.0F : deployTarget;
      this.deploySpring.step(
         effectiveDeploy,
         effectiveDeploy > 0.5F ? 10.5F : 11.5F,
         effectiveDeploy > 0.5F ? 0.76F : 0.94F,
         dt
      );
      this.deploySpring.value = Mth.clamp(this.deploySpring.value, 0.0F, 1.15F);

      this.fpFadeSpring.step(fpTarget, 14.0F, 1.0F, dt);
      this.fpFadeSpring.value = Mth.clamp(this.fpFadeSpring.value, 0.0F, 1.0F);

      this.combatSpring.step(combatTarget, 7.8F, 0.90F, dt);
      this.combatSpring.value = Mth.clamp(this.combatSpring.value, 0.0F, 1.0F);
      float combat = this.combatSpring.value;

      // 拔刀瞬间裂口短促撕开；蓄力/连斩逐渐张开；待机保持狭窄锋利
      float unsheatheKick = 0.0F;
      if (this.unsheatheWaveAge >= 0.0F) {
         float u = this.unsheatheWaveAge / UNSHEATHE_BURST_DUR;
         unsheatheKick = (float)Math.sin(Math.min(1.0F, u * 3.8F) * Math.PI * 0.5) * (1.0F - u) * (1.0F - u);
      }
      float riftTarget = Mth.clamp(0.18F + combat * 0.72F + unsheatheKick * 0.65F, 0.12F, 1.15F);
      this.riftOpenSpring.step(riftTarget, 12.0F, 0.72F, dt);
      this.slitOpenness = Mth.clamp(this.riftOpenSpring.value, 0.10F, 1.15F);

      // 拔刀向外微弹，蓄力/连斩轨道收紧聚焦
      float spreadTarget = 1.0F - combat * 0.14F + unsheatheKick * 0.24F;
      this.radialSpreadSpring.step(spreadTarget, 9.5F, 0.74F, dt);

      // 倾斜主断轨缓旋 + 背后深景短弧独立慢旋 + 单束巡游流光
      float arcSpeed = 1.0F + combat * 2.4F + unsheatheKick * 3.2F;
      this.mainArcAngle = wrapTau(this.mainArcAngle + dt * 0.20F * arcSpeed);
      this.subArcAngleA = wrapTau(this.subArcAngleA - dt * 0.15F * arcSpeed);
      this.subArcAngleB = wrapTau(this.subArcAngleB + dt * 0.26F * arcSpeed);
      this.arcPulsePhase = (this.arcPulsePhase + dt * (0.24F + combat * 0.62F + unsheatheKick * 1.45F)) % 1.0F;
      this.arcSweepBoost = Math.max(0.0F, this.arcSweepBoost - dt * 1.55F);

      // 角色转向与移动产生的原始目标惯性向量（相对躯干局部系，收紧限幅避免大片甩过裂口正中）
      float baseYawLag = Mth.clamp(-yawRateDeg * 0.0017F, -0.28F, 0.28F);
      float baseLeftLag = Mth.clamp(-localLeftVel * 0.030F, -0.20F, 0.20F);
      float baseUpLag = Mth.clamp(-vertVel * 0.025F, -0.20F, 0.22F);
      float baseBackLag = Mth.clamp(localFwdVel * 0.036F, -0.12F, 0.28F);

      for (int i = 0; i < MAX_SHARDS; i++) {
         ShardSpec s = SHARD_SPECS[i];
         // 越靠外侧和越远纵深的碎片，转向甩动与移动滞后更明显且回位更慢半拍
         float tLeft = (baseYawLag * (0.65F + s.baseBack * 0.72F) + baseLeftLag) * s.lagGain;
         float tUp = baseUpLag * (0.75F + 0.35F * s.lagGain);
         float tBack = (baseBackLag + Math.abs(baseYawLag) * 0.32F) * s.lagGain;

         this.shardLagLeft[i].step(tLeft, s.lagOmega, s.lagZeta, 6.5F, dt);
         this.shardLagUp[i].step(tUp, s.lagOmega * 0.92F, s.lagZeta, 5.5F, dt);
         this.shardLagBack[i].step(tBack, s.lagOmega * 0.88F, s.lagZeta + 0.04F, 6.0F, dt);

         // 蓄力/连斩期间少数碎片主动翻面展示厚晶切壁、暗面与不同折射角
         float flipWave = 0.5F + 0.5F * Mth.sin(this.simTimeSec * (1.35F + s.driftFreq * 1.1F) + s.phase * 1.7F);
         float flipTarget = combat * s.flipWeight * (0.45F + 1.05F * flipWave);
         this.shardFlipSpring[i].step(flipTarget, 6.4F + s.seed * 2.2F, 0.74F, 8.0F, dt);

         // 拔刀爆散弹力回位
         this.shardKickSpring[i].step(0.0F, 9.2F + s.seed * 2.6F, 0.64F, 12.0F, dt);
      }
   }

   /** 按当前子步结果合成 8 片碎镜本帧的 3D 位置、翻倾角与裂口亲和度（含防躯干穿模推斥）。 */
   private void evaluateShardPoses() {
      float deploy = Mth.clamp(this.deploySpring.value, 0.0F, 1.15F);
      float combat = Mth.clamp(this.combatSpring.value, 0.0F, 1.0F);
      float spread = Mth.clamp(this.radialSpreadSpring.value, 0.72F, 1.32F);
      float speedMul = 1.0F + combat * 1.65F;
      float t = this.simTimeSec;

      // 裂口中心基准坐标（与 TerminusPresenceMeshBuilder 严格一致）
      float riftCenterLeft = 0.0F;
      float riftCenterUp = 1.30F;
      float riftCenterBack = 0.56F;

      float sheatheT = (this.sheatheSealAge >= 0.0F) ? Mth.clamp(this.sheatheSealAge / SHEATHE_SEAL_DUR, 0.0F, 1.0F) : 0.0F;

      for (int i = 0; i < MAX_SHARDS; i++) {
         ShardSpec s = SHARD_SPECS[i];
         float p = t * s.driftFreq * speedMul + s.phase;

         // 1. 各自独立且非同步的 3D 游动轨道（质心水平 0.08~0.18m / 竖直 0.06~0.14m / 纵深 0.06~0.16m）
         float orbitX = Mth.sin(p) * s.driftAmpX + Mth.cos(p * 0.63F + 1.4F) * (s.driftAmpX * 0.34F);
         float orbitY = Mth.cos(p * 0.87F + 0.7F) * s.driftAmpY + Mth.sin(p * 1.41F) * (s.driftAmpY * 0.25F);
         float orbitZ = Mth.sin(p * 0.73F + 2.3F) * s.driftAmpZ;

         // 2. 待机“偶发游近裂口后再滑离”的呼吸牵引脉冲（主要作用于近圈 #2/#5 与慢周期的 #0/#7）
         float rawPulse = Math.max(0.0F, Mth.sin(t * (0.31F + s.seed * 0.19F) + s.phase * 1.3F));
         float approachPulse = rawPulse * rawPulse * rawPulse * rawPulse * s.riftApproachGain * (1.0F - combat * 0.45F);

         // 3. 基础锚点 -> 随展开/收紧/拔刀弹射缩放，纳刀时非对称向裂口滑拢（#2/#5 擦过裂口边缘）
         float relL = (s.baseLeft - riftCenterLeft) * spread + orbitX;
         float relU = (s.baseUp - riftCenterUp) * (0.94F + 0.06F * spread) + orbitY;
         float relB = (s.baseBack - riftCenterBack) * spread + orbitZ;

         // 拔刀沿远离裂口的径向短促弹开
         float kick = this.shardKickSpring[i].value;
         float dist = Math.max(0.18F, Mth.sqrt(relL * relL + relU * relU + relB * relB));
         relL += (relL / dist) * kick * 0.22F;
         relU += (relU / dist) * kick * 0.16F;
         relB += (relB / dist) * kick * 0.12F;

         // 游近裂口牵引
         float pull = Mth.clamp(approachPulse * 0.48F, 0.0F, 0.46F);
         relL *= (1.0F - pull);
         relU *= (1.0F - pull * 0.55F);
         relB *= (1.0F - pull * 0.65F);

         // 纳刀时每片以不同节拍向裂口滑回；#2/#5 故意带切向偏摆擦过裂口边缘
         float deployScale = 0.24F + 0.76F * Math.min(deploy, 1.12F);
         if (sheatheT > 0.001F) {
            float stagger = Mth.clamp((sheatheT - s.seed * 0.22F) / 0.78F, 0.0F, 1.0F);
            float ease = stagger * stagger * (3.0F - 2.0F * stagger);
            relL *= (1.0F - ease * 0.84F);
            relU *= (1.0F - ease * 0.52F);
            if (i == 2 || i == 5) {
               // 擦过裂口前后边缘的弧线掠过偏移
               float graze = Mth.sin(ease * Mth.PI);
               relL += (i == 2 ? -0.11F : +0.10F) * graze;
               relB += (i == 2 ? -0.09F : +0.08F) * graze;
            }
         }

         float finalL = riftCenterLeft + relL * deployScale + this.shardLagLeft[i].value;
         float finalU = riftCenterUp + relU * deployScale + this.shardLagUp[i].value;
         float finalB = riftCenterBack + relB * deployScale + this.shardLagBack[i].value;

         // 4. 躯干安全净空推斥 + 中心裂口主视线轻柔护让（大片不糊死裂口，小锋片可优雅掠边）
         if (finalB < 0.36F) {
            float push = (0.36F - finalB);
            finalB = 0.36F;
            finalL += (finalL >= 0.0F ? 1.0F : -1.0F) * push * 0.45F;
         }
         float torsoDistSq = finalL * finalL + (finalB - 0.06F) * (finalB - 0.06F);
         if (torsoDistSq < 0.40F * 0.40F && finalU < 1.88F) {
            float d = Math.max(0.05F, Mth.sqrt(torsoDistSq));
            float push = 0.40F - d;
            finalL += (finalL / d) * push * 0.55F;
            finalB += ((finalB - 0.06F) / d) * push * 0.85F;
         }
         if (i != 2 && i != 5 && sheatheT < 0.05F) {
            float absL = Math.abs(finalL);
            float minRiftClear = 0.36F;
            if (absL < minRiftClear && Math.abs(finalU - riftCenterUp) < 0.52F) {
               float signL = (s.baseLeft >= 0.0F) ? 1.0F : -1.0F;
               finalL = signL * (minRiftClear + (minRiftClear - absL) * 0.15F);
            }
         }

         this.shardLocalLeft[i] = finalL;
         this.shardLocalUp[i] = finalU;
         this.shardLocalBack[i] = finalB;

         // 5. 不同步三维翻转（待机轻微独立翻倾 + 转身惯性侧倾 + 蓄力主动翻面露出厚晶侧壁与暗面）
         float flip = this.shardFlipSpring[i].value;
         float swayTilt = this.shardLagLeft[i].value * 0.85F;
         this.shardYawRad[i] = s.baseYaw
            + Mth.sin(p * 0.78F + 0.9F) * 0.26F
            + swayTilt
            + flip * ((i & 1) == 0 ? 1.05F : -1.12F);
         this.shardPitchRad[i] = s.basePitch
            + Mth.cos(p * 0.64F + 2.1F) * 0.22F
            + this.shardLagUp[i].value * 0.72F
            + flip * 0.32F * ((i % 3 == 0) ? -1.0F : 1.0F);
         this.shardRollRad[i] = s.baseRoll
            + Mth.sin(p * 0.52F + 3.4F) * 0.20F
            + kick * 0.34F * ((i & 1) == 0 ? 1.0F : -1.0F);

         // 6. 裂口亲和度（距离裂口越近或处于游近脉冲/拔刀高能态越高）
         float dRift = Mth.sqrt((finalL - riftCenterLeft) * (finalL - riftCenterLeft)
            + (finalU - riftCenterUp) * (finalU - riftCenterUp) * 0.75F
            + (finalB - riftCenterBack) * (finalB - riftCenterBack));
         float nearScore = Mth.clamp(1.0F - (dRift - 0.36F) / 0.52F, 0.0F, 1.0F);
         this.shardRiftAffinity[i] = Mth.clamp(nearScore * 0.65F + approachPulse * 0.85F + combat * 0.28F, 0.0F, 1.0F);
      }
   }

   public float effectiveAlpha() {
      return Mth.clamp(this.deploySpring.value, 0.0F, 1.0F) * Mth.clamp(this.fpFadeSpring.value, 0.0F, 1.0F);
   }

   /** 拔刀震荡归一化进度（-1 未激活，0..1 激活中）。 */
   public float unsheatheWaveProgress() {
      if (this.unsheatheWaveAge < 0.0F) {
         return -1.0F;
      }
      return Mth.clamp(this.unsheatheWaveAge / UNSHEATHE_BURST_DUR, 0.0F, 1.0F);
   }

   /** 纳刀收尾合缝冷白细线强度（0..1，集中在纳刀后半段短促一闪）。 */
   public float sheatheSealStrength() {
      if (this.sheatheSealAge < 0.0F) {
         return 0.0F;
      }
      float t = Mth.clamp(this.sheatheSealAge / SHEATHE_SEAL_DUR, 0.0F, 1.0F);
      // 前半段碎片先擦边滑回，0.36~1.0 闪出极锐细窄合缝光
      if (t < 0.30F) {
         return 0.0F;
      }
      float u = (t - 0.30F) / 0.70F;
      float rise = Math.min(1.0F, u * 5.2F);
      return rise * (1.0F - u) * (1.0F - u);
   }

   private float consumeDt() {
      long now = System.nanoTime();
      float dt = this.lastNs == 0L ? (1.0F / 60.0F) : Mth.clamp((now - this.lastNs) / 1.0E9F, 0.0005F, 0.045F);
      this.lastNs = now;
      return dt;
   }

   private static float wrapTau(float rad) {
      float m = rad % TAU;
      return m < 0.0F ? (m + TAU) : m;
   }
}
