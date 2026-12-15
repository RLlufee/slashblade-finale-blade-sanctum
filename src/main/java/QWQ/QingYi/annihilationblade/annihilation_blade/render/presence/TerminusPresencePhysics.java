package QWQ.QingYi.annihilationblade.annihilation_blade.render.presence;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃「多层空间破裂」背部奇观独立动力学物理引擎（Step T2.3 五层全量重铸版）。
 * <p>
 * 负责以 120Hz 固定子步驱动全部五层元素的立体空间运动、惯性分层与四态节奏：
 * <ol>
 *   <li><b>8 片厚晶主碎镜</b>：疏密有致（近裂口 4 片三维半环抱主体群 + 外侧 3 片 + 1 片明显脱离整体的孤立远镜），
 *       各自独立的 3D 缓慢游动、差异化转身/移动阻尼滞后、蓄力主动翻面与双生微裂缝隙开合；</li>
 *   <li><b>16 枚小型尖锐碎晶（分 3 组生态）</b>：贴轨高速掠过群（6 枚）、裂口折角剥离飞出群（5 枚）、
 *       外围与肩侧前探游离群（5 枚），转身时部分小碎晶先滑出队列再弧线归队，拔刀时率先向外爆散；</li>
 *   <li><b>3 层异面断裂轨道</b>：倾斜视觉标志宽主弧、偏心反向交叉弧与近/深景短弧，具备蓄力由内向外能量传导与拔刀错峰依次点燃；</li>
 *   <li><b>裂口后方 3 片透明折射薄片</b>：缓慢错位漂移与转身纵深视差，蓄力/拔刀时剪切错位加剧；</li>
 *   <li><b>6 槽动态弯曲牵引丝状态机</b>：从裂口逐段燃亮向前推进、触碰碎镜触发局部高光共振、随后尾段断开消散；</li>
 *   <li><b>四态连贯演出</b>：待机呼吸留白 → 移动/转身速度层级 → 蓄力逐层传导 → 拔刀「75ms 极短暗场顿挫 → 撕裂爆散 → 轨道接力亮起 → 斜痕/波纹先后掠过 → 减速余辉」→ 纳刀掠边合缝。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPresencePhysics {
   public static final int MAX_SHARDS = TerminusPresenceSpecs.MAX_SHARDS;
   public static final int MAX_MICRO_SHARDS = TerminusPresenceSpecs.MAX_MICRO_SHARDS;
   public static final int MAX_SHEAR_PANES = TerminusPresenceSpecs.MAX_SHEAR_PANES;
   public static final int MAX_TETHERS = TerminusPresenceSpecs.MAX_TETHERS;

   public static final int MICRO_GROUP_ORBIT = TerminusPresenceSpecs.MICRO_GROUP_ORBIT;
   public static final int MICRO_GROUP_EJECT = TerminusPresenceSpecs.MICRO_GROUP_EJECT;
   public static final int MICRO_GROUP_OUTER = TerminusPresenceSpecs.MICRO_GROUP_OUTER;

   public static final TerminusPresenceSpecs.ShardSpec[] SHARD_SPECS = TerminusPresenceSpecs.SHARD_SPECS;
   public static final TerminusPresenceSpecs.MicroShardSpec[] MICRO_SPECS = TerminusPresenceSpecs.MICRO_SPECS;

   private static final float TAU = (float)(Math.PI * 2.0);
   private static final float FIXED_SUBSTEP = 1.0F / 120.0F;
   private static final int MAX_SUBSTEPS = 8;

   // 拔刀三拍时间轴：0~0.075s 暗场蓄压顿挫 → 0.075~0.36s 撕裂爆散与轨道接力 → 0.36~0.94s 阻尼回落与余辉
   public static final float UNSHEATHE_ANTICIPATION_DUR = 0.075F;
   public static final float UNSHEATHE_BURST_DUR = 0.94F;
   // 纳刀收尾：0~0.42s 碎片依次掠边收拢与轨道逐段熄灭 → 0.36~0.64s 极锐合缝冷白光
   public static final float SHEATHE_SEAL_DUR = 0.64F;

   // 中心裂口锚点（与 TerminusPresenceMeshBuilder 严格一致）
   public static final float RIFT_CENTER_LEFT = 0.0F;
   public static final float RIFT_CENTER_UP = 1.32F;
   public static final float RIFT_CENTER_BACK = 0.62F;

   public final TerminusPresenceSpecs.Spring deploySpring = new TerminusPresenceSpecs.Spring();
   public final TerminusPresenceSpecs.Spring fpFadeSpring = new TerminusPresenceSpecs.Spring();
   public final TerminusPresenceSpecs.Spring combatSpring = new TerminusPresenceSpecs.Spring();
   public final TerminusPresenceSpecs.Spring chargeSpring = new TerminusPresenceSpecs.Spring();
   public final TerminusPresenceSpecs.Spring riftOpenSpring = new TerminusPresenceSpecs.Spring();
   public final TerminusPresenceSpecs.Spring radialSpreadSpring = new TerminusPresenceSpecs.Spring();
   /** 主神明环锚定位势呼吸微摆弹簧（严格限幅 ±11°，永不 360° 倒扣围腿）。 */
   public final TerminusPresenceSpecs.Spring haloSwaySpring = new TerminusPresenceSpecs.Spring();
   /** 拔刀螺旋错剪弹簧（顿挫聚压 → 撕裂瞬间两半神明环沿螺旋方向弹性错开归位）。 */
   public final TerminusPresenceSpecs.Spring haloShearKick = new TerminusPresenceSpecs.Spring();

   // 8 片主碎镜独立弹簧
   private final TerminusPresenceSpecs.Spring[] shardLagLeft = new TerminusPresenceSpecs.Spring[MAX_SHARDS];
   private final TerminusPresenceSpecs.Spring[] shardLagUp = new TerminusPresenceSpecs.Spring[MAX_SHARDS];
   private final TerminusPresenceSpecs.Spring[] shardLagBack = new TerminusPresenceSpecs.Spring[MAX_SHARDS];
   private final TerminusPresenceSpecs.Spring[] shardFlipSpring = new TerminusPresenceSpecs.Spring[MAX_SHARDS];
   private final TerminusPresenceSpecs.Spring[] shardKickSpring = new TerminusPresenceSpecs.Spring[MAX_SHARDS];

   // 16 枚小碎晶轻质量惯性偏移与爆散弹簧（滑出队列再归队）
   private final TerminusPresenceSpecs.Spring[] microSlipLeft = new TerminusPresenceSpecs.Spring[MAX_MICRO_SHARDS];
   private final TerminusPresenceSpecs.Spring[] microSlipUp = new TerminusPresenceSpecs.Spring[MAX_MICRO_SHARDS];
   private final TerminusPresenceSpecs.Spring[] microSlipBack = new TerminusPresenceSpecs.Spring[MAX_MICRO_SHARDS];
   private final TerminusPresenceSpecs.Spring[] microKickSpring = new TerminusPresenceSpecs.Spring[MAX_MICRO_SHARDS];

   // 3 片后景透明折射薄片慢速滞后
   private final TerminusPresenceSpecs.Spring paneLagLeft = new TerminusPresenceSpecs.Spring();
   private final TerminusPresenceSpecs.Spring paneLagUp = new TerminusPresenceSpecs.Spring();

   // 本帧输出给构网器的主碎镜姿态
   public final float[] shardLocalLeft = new float[MAX_SHARDS];
   public final float[] shardLocalUp = new float[MAX_SHARDS];
   public final float[] shardLocalBack = new float[MAX_SHARDS];
   public final float[] shardYawRad = new float[MAX_SHARDS];
   public final float[] shardPitchRad = new float[MAX_SHARDS];
   public final float[] shardRollRad = new float[MAX_SHARDS];
   public final float[] shardRiftAffinity = new float[MAX_SHARDS];
   /** 双生微裂镜的当前动态裂距倍率（1.0 常态 → 2.4 蓄力/拔刀张开）。 */
   public final float[] shardSplitGap = new float[MAX_SHARDS];
   /** 牵引丝击中或拔刀激发时该碎镜的局部高亮脉冲（0..1）。 */
   public final float[] shardTetherFlash = new float[MAX_SHARDS];

   // 本帧输出给构网器的 16 枚小碎晶姿态与上一帧局部位置（供短尾迹丝带使用）
   public final float[] microLocalLeft = new float[MAX_MICRO_SHARDS];
   public final float[] microLocalUp = new float[MAX_MICRO_SHARDS];
   public final float[] microLocalBack = new float[MAX_MICRO_SHARDS];
   public final float[] microPrevLeft = new float[MAX_MICRO_SHARDS];
   public final float[] microPrevUp = new float[MAX_MICRO_SHARDS];
   public final float[] microPrevBack = new float[MAX_MICRO_SHARDS];
   public final float[] microYawRad = new float[MAX_MICRO_SHARDS];
   public final float[] microPitchRad = new float[MAX_MICRO_SHARDS];
   public final float[] microRollRad = new float[MAX_MICRO_SHARDS];
   public final float[] microAlpha = new float[MAX_MICRO_SHARDS];
   public final float[] microFlash = new float[MAX_MICRO_SHARDS];
   private boolean microPrevInitialized;

   // 后景 3 片透明折射薄片的实时局部漂移与错位增益
   public final float[] paneOffsetLeft = new float[MAX_SHEAR_PANES];
   public final float[] paneOffsetUp = new float[MAX_SHEAR_PANES];
   public final float[] paneOffsetBack = new float[MAX_SHEAR_PANES];
   public final float[] paneTiltRoll = new float[MAX_SHEAR_PANES];
   public float paneWarpStrength = 1.0F;

   // 弯曲牵引丝 6 槽动态状态池 + 世界空间拖尾历史环表（方案 C）
   public final TerminusPresenceSpecs.TetherState[] tethers = new TerminusPresenceSpecs.TetherState[MAX_TETHERS];
   public final TerminusPresenceTrailHistory trailHistory = new TerminusPresenceTrailHistory();
   private float tetherSpawnCooldown = 0.95F;
   private int tetherCursor = 2;

   // 三层轨道角、小碎晶环游连续角、脉冲相位与分级点燃强度
   public float mainArcAngle;
   public float microHaloOrbitAngle;
   public float crossArcAngle;
   public float innerArcAngle;
   public float deepArcAngleA;
   public float deepArcAngleB;
   public float arcPulsePhase;
   public float arcPulsePhaseCross;
   public float arcIgniteInner;
   public float arcIgniteMain;
   public float arcIgniteCross;
   public float arcSweepBoost;
   public float slitOpenness = 0.26F;
   public float simTimeSec;

   // 拔刀 / 纳刀演出计时器（< 0 表示未激活）
   public float unsheatheWaveAge = -1.0F;
   public float sheatheSealAge = -1.0F;
   private boolean unsheatheBurstFired;

   private double prevX;
   private double prevY;
   private double prevZ;
   private float prevBodyYaw;
   private boolean poseInitialized;
   private float substepRemainder;
   private long lastNs;

   public TerminusPresencePhysics() {
      for (int i = 0; i < MAX_SHARDS; i++) {
         this.shardLagLeft[i] = new TerminusPresenceSpecs.Spring();
         this.shardLagUp[i] = new TerminusPresenceSpecs.Spring();
         this.shardLagBack[i] = new TerminusPresenceSpecs.Spring();
         this.shardFlipSpring[i] = new TerminusPresenceSpecs.Spring();
         this.shardKickSpring[i] = new TerminusPresenceSpecs.Spring();
         this.shardSplitGap[i] = 1.0F;
      }
      for (int i = 0; i < MAX_MICRO_SHARDS; i++) {
         this.microSlipLeft[i] = new TerminusPresenceSpecs.Spring();
         this.microSlipUp[i] = new TerminusPresenceSpecs.Spring();
         this.microSlipBack[i] = new TerminusPresenceSpecs.Spring();
         this.microKickSpring[i] = new TerminusPresenceSpecs.Spring();
         this.microAlpha[i] = 1.0F;
      }
      for (int i = 0; i < MAX_TETHERS; i++) {
         this.tethers[i] = new TerminusPresenceSpecs.TetherState();
      }
      this.evaluateAllPoses();
   }

   /** 触发拔刀分层爆发：先进入 75ms 极短暗场蓄压顿挫，再自动爆裂弹散与轨道接力亮起。 */
   public void triggerUnsheatheBurst() {
      this.unsheatheWaveAge = 0.0F;
      this.unsheatheBurstFired = false;
      this.sheatheSealAge = -1.0F;
      // 极短蓄压内吸：裂口与径向先微缩蓄势，75ms 后骤然炸开
      this.deploySpring.vel = Math.max(this.deploySpring.vel, 3.8F);
      this.riftOpenSpring.vel = Math.min(this.riftOpenSpring.vel, -2.6F);
      this.radialSpreadSpring.vel = Math.min(this.radialSpreadSpring.vel, -1.6F);
      this.haloShearKick.vel = Math.min(this.haloShearKick.vel, -2.8F);
   }

   /** 75ms 暗场顿挫结束的瞬间执行真正的空间撕裂冲击！ */
   private void fireUnsheatheReleaseImpulse() {
      this.riftOpenSpring.vel = Math.max(this.riftOpenSpring.vel, 7.6F);
      this.radialSpreadSpring.vel = Math.max(this.radialSpreadSpring.vel, 4.2F);
      this.haloShearKick.vel = Math.max(this.haloShearKick.vel, 7.4F);
      this.arcSweepBoost = 1.0F;
      for (int i = 0; i < MAX_SHARDS; i++) {
         TerminusPresenceSpecs.ShardSpec s = SHARD_SPECS[i];
         // 近裂口主体群被猛烈弹开，外围主镜滞后轻震
         float kick = s.nearRiftCluster ? 4.4F : 2.2F;
         this.shardKickSpring[i].vel = Math.max(this.shardKickSpring[i].vel, kick * (0.86F + 0.28F * s.seed));
         this.shardTetherFlash[i] = Math.max(this.shardTetherFlash[i], s.nearRiftCluster ? 0.95F : 0.45F);
      }
      for (int i = 0; i < MAX_MICRO_SHARDS; i++) {
         TerminusPresenceSpecs.MicroShardSpec ms = MICRO_SPECS[i];
         float kick = (ms.group == MICRO_GROUP_EJECT) ? 6.8F : ((ms.group == MICRO_GROUP_ORBIT) ? 5.2F : 3.8F);
         this.microKickSpring[i].vel = Math.max(this.microKickSpring[i].vel, kick * (0.85F + 0.30F * ms.seed));
         this.microFlash[i] = 1.0F;
      }
      // 瞬时放出 4 条错峰高速崩断牵引丝，连接裂口与近圈主镜
      for (int k = 0; k < 4; k++) {
         this.spawnTether(k, 0.34F + 0.05F * k, 1.0F);
      }
   }

   public void triggerSheatheSeal() {
      this.sheatheSealAge = 0.0F;
      this.unsheatheWaveAge = -1.0F;
      this.deploySpring.vel = Math.min(this.deploySpring.vel, -1.6F);
      this.riftOpenSpring.vel = Math.min(this.riftOpenSpring.vel, -4.2F);
      for (int i = 0; i < MAX_TETHERS; i++) {
         this.tethers[i].active = false;
      }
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
         // 瞬移防炸飞保护（同步清空世界空间拖尾历史防拉丝）
         if (vx * vx + vy * vy + vz * vz > 625.0F) {
            vx = vy = vz = 0.0F;
            yawRateDeg = 0.0F;
            this.trailHistory.clearAll();
         } else {
            yawRateDeg = Mth.clamp(Mth.wrapDegrees(bodyYaw - this.prevBodyYaw) / frameDt, -440.0F, 440.0F);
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
      float combatTarget = Mth.clamp(Math.max(Math.max(liberation, charge), momentum * 0.92F), 0.0F, 1.0F);

      this.stepSimulation(
         frameDt,
         holding ? 1.0F : 0.0F,
         hideInFirstPerson ? 0.0F : 1.0F,
         combatTarget,
         charge,
         localFwdVel,
         localLeftVel,
         vy,
         yawRateDeg
      );
   }

   /** 供 {@code /terminus debug test presence} 12 秒全态剧本循环：待机 → 转身滑出 → 蓄力传导翻面 → 拔刀顿挫爆发 → 纳刀合缝。 */
   public void updateForShowcase(float ageSec, float deployTarget, float baseCombat) {
      float frameDt = consumeDt();
      if (Minecraft.getInstance().isPaused()) {
         return;
      }
      float cycle = ageSec % 12.0F;
      float combatTarget = baseCombat;
      float chargeTarget = 0.0F;
      float yawRateDeg = 0.0F;
      float fwdVel = 0.0F;
      float effectiveDeploy = deployTarget;

      if (cycle >= 2.6F && cycle < 5.2F) {
         yawRateDeg = Mth.sin((cycle - 2.6F) * 2.5F) * 165.0F;
         fwdVel = 3.8F;
      } else if (cycle >= 5.2F && cycle < 8.0F) {
         float ch = Mth.clamp((cycle - 5.2F) / 2.2F, 0.0F, 1.0F);
         chargeTarget = ch;
         combatTarget = Math.max(baseCombat, ch * 0.94F);
         yawRateDeg = Mth.cos((cycle - 5.2F) * 1.5F) * 32.0F;
      } else if (cycle >= 8.0F && cycle < 8.15F && this.unsheatheWaveAge < 0.0F) {
         this.triggerUnsheatheBurst();
      } else if (cycle >= 10.6F && cycle < 10.75F && this.sheatheSealAge < 0.0F) {
         this.triggerSheatheSeal();
      } else if (cycle >= 11.4F) {
         effectiveDeploy = deployTarget;
      }
      this.stepSimulation(frameDt, effectiveDeploy, 1.0F, combatTarget, chargeTarget, fwdVel, 0.0F, 0.0F, yawRateDeg);
   }

   /** 供离屏渲染与单元测试的确定性步进入口（无系统时钟依赖）。 */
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
      this.stepSimulation(dtSec, deployTarget, fpTarget, combatTarget, combatTarget * 0.85F, localFwdVel, localLeftVel, vertVel, yawRateDeg);
   }

   public void stepDeterministicWithCharge(
      float dtSec,
      float deployTarget,
      float fpTarget,
      float combatTarget,
      float chargeTarget,
      float localFwdVel,
      float localLeftVel,
      float vertVel,
      float yawRateDeg
   ) {
      this.stepSimulation(dtSec, deployTarget, fpTarget, combatTarget, chargeTarget, localFwdVel, localLeftVel, vertVel, yawRateDeg);
   }

   private void stepSimulation(
      float frameDt,
      float deployTarget,
      float fpTarget,
      float combatTarget,
      float chargeTarget,
      float localFwdVel,
      float localLeftVel,
      float vertVel,
      float yawRateDeg
   ) {
      float safeFrameDt = Mth.clamp(frameDt, 0.0F, 0.05F);
      // 记录帧前小碎晶局部坐标，供拖尾短轨迹使用
      if (this.microPrevInitialized) {
         System.arraycopy(this.microLocalLeft, 0, this.microPrevLeft, 0, MAX_MICRO_SHARDS);
         System.arraycopy(this.microLocalUp, 0, this.microPrevUp, 0, MAX_MICRO_SHARDS);
         System.arraycopy(this.microLocalBack, 0, this.microPrevBack, 0, MAX_MICRO_SHARDS);
      }

      this.substepRemainder += safeFrameDt;
      int steps = 0;
      while (this.substepRemainder >= FIXED_SUBSTEP && steps < MAX_SUBSTEPS) {
         this.substepRemainder -= FIXED_SUBSTEP;
         this.advanceSubstep(FIXED_SUBSTEP, deployTarget, fpTarget, combatTarget, chargeTarget, localFwdVel, localLeftVel, vertVel, yawRateDeg);
         steps++;
      }
      if (steps == 0 && safeFrameDt > 1.0E-5F) {
         this.advanceSubstep(safeFrameDt, deployTarget, fpTarget, combatTarget, chargeTarget, localFwdVel, localLeftVel, vertVel, yawRateDeg);
         this.substepRemainder = 0.0F;
      } else if (steps >= MAX_SUBSTEPS) {
         this.substepRemainder = 0.0F;
      }

      this.evaluateAllPoses();
      if (!this.microPrevInitialized) {
         System.arraycopy(this.microLocalLeft, 0, this.microPrevLeft, 0, MAX_MICRO_SHARDS);
         System.arraycopy(this.microLocalUp, 0, this.microPrevUp, 0, MAX_MICRO_SHARDS);
         System.arraycopy(this.microLocalBack, 0, this.microPrevBack, 0, MAX_MICRO_SHARDS);
         this.microPrevInitialized = true;
      }
   }

   private void advanceSubstep(
      float dt,
      float deployTarget,
      float fpTarget,
      float combatTarget,
      float chargeTarget,
      float localFwdVel,
      float localLeftVel,
      float vertVel,
      float yawRateDeg
   ) {
      this.simTimeSec += dt;

      if (this.unsheatheWaveAge >= 0.0F) {
         this.unsheatheWaveAge += dt;
         if (!this.unsheatheBurstFired && this.unsheatheWaveAge >= UNSHEATHE_ANTICIPATION_DUR) {
            this.unsheatheBurstFired = true;
            this.fireUnsheatheReleaseImpulse();
         }
         if (this.unsheatheWaveAge >= UNSHEATHE_BURST_DUR) {
            this.unsheatheWaveAge = -1.0F;
            this.unsheatheBurstFired = false;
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
         effectiveDeploy > 0.5F ? 10.5F : 11.2F,
         effectiveDeploy > 0.5F ? 0.76F : 0.94F,
         dt
      );
      this.deploySpring.value = Mth.clamp(this.deploySpring.value, 0.0F, 1.18F);

      this.fpFadeSpring.step(fpTarget, 14.0F, 1.0F, dt);
      this.fpFadeSpring.value = Mth.clamp(this.fpFadeSpring.value, 0.0F, 1.0F);

      this.combatSpring.step(combatTarget, 7.6F, 0.88F, dt);
      this.combatSpring.value = Mth.clamp(this.combatSpring.value, 0.0F, 1.0F);

      this.chargeSpring.step(Mth.clamp(chargeTarget, 0.0F, 1.0F), 8.2F, 0.86F, dt);
      this.chargeSpring.value = Mth.clamp(this.chargeSpring.value, 0.0F, 1.0F);

      float combat = this.combatSpring.value;
      float charge = this.chargeSpring.value;
      float antic = this.unsheatheAnticipationStrength();
      float tear = this.unsheatheTearFlash();
      float afterglow = this.unsheatheAfterglow();

      // 1. 中心裂口开合度：待机清晰张开中段(0.28) + 呼吸微开合；拔刀前 75ms 内吸紧绷，随后骤然撕开至 1.05（保持锐利刀伤比例）
      float idleBreath = 0.032F * Mth.sin(this.simTimeSec * 1.45F) + 0.016F * Mth.sin(this.simTimeSec * 3.1F + 0.8F);
      float riftTarget = Mth.clamp(
         0.28F + idleBreath + combat * 0.44F + charge * 0.20F - antic * 0.16F + tear * 0.56F + afterglow * 0.16F,
         0.10F, 1.08F
      );
      this.riftOpenSpring.step(riftTarget, 13.5F, 0.70F, dt);
      this.slitOpenness = Mth.clamp(this.riftOpenSpring.value, 0.10F, 1.08F);

      // 2. 径向缩放：顿挫蓄压微收 → 拔刀猛烈外张 → 蓄力向心聚焦
      float spreadTarget = 1.0F - combat * 0.11F - antic * 0.09F + tear * 0.26F;
      this.radialSpreadSpring.step(spreadTarget, 10.2F, 0.72F, dt);

      // 3. 外稳内旋：两半神明环锚定圣冠位势做 ±11° 威严呼吸微摆与转身阻尼倾摆（永不倒转扣腿！）
      //    永恒法轮动感由中夹层同轴星轨、深景反倾副弧、镂空槽脉冲与沿轨小碎晶共同承担！
      float arcSpeed = 1.0F + combat * 2.0F + tear * 3.6F;
      float swayTarget = 0.068F * Mth.sin(this.simTimeSec * 0.44F)
         + 0.026F * Mth.sin(this.simTimeSec * 0.93F + 1.25F)
         + Mth.clamp(-yawRateDeg * 0.00058F, -0.095F, 0.095F);
      this.haloSwaySpring.step(swayTarget, 5.2F, 0.78F, 2.4F, dt);
      this.mainArcAngle = Mth.clamp(this.haloSwaySpring.value, -0.19F, 0.19F);
      this.haloShearKick.step(0.0F, 7.2F, 0.64F, 12.0F, dt);

      this.microHaloOrbitAngle = TerminusPresenceSpecs.wrapTau(this.microHaloOrbitAngle + dt * 0.24F * arcSpeed);
      this.crossArcAngle = TerminusPresenceSpecs.wrapTau(this.crossArcAngle - dt * 0.17F * arcSpeed);
      this.innerArcAngle = TerminusPresenceSpecs.wrapTau(this.innerArcAngle - dt * 0.22F * arcSpeed);
      this.deepArcAngleA = TerminusPresenceSpecs.wrapTau(this.deepArcAngleA - dt * 0.12F * arcSpeed);
      this.deepArcAngleB = TerminusPresenceSpecs.wrapTau(this.deepArcAngleB + dt * 0.15F * arcSpeed);

      this.arcPulsePhase = (this.arcPulsePhase + dt * (0.24F + combat * 0.52F + tear * 1.65F)) % 1.0F;
      this.arcPulsePhaseCross = (this.arcPulsePhaseCross + dt * (0.19F + combat * 0.44F + tear * 1.30F)) % 1.0F;
      this.arcSweepBoost = Math.max(0.0F, this.arcSweepBoost - dt * 1.35F);

      // 分层轨道点亮包络（蓄力由内→中→外递增；拔刀按 0.08s → 0.13s → 0.19s 依次点燃；纳刀由外→中→内熄灭）
      float uBurstInner = TerminusPresenceSpecs.evalBandPulse(this.unsheatheWaveAge, 0.078F, 0.30F);
      float uBurstMain = TerminusPresenceSpecs.evalBandPulse(this.unsheatheWaveAge, 0.132F, 0.38F);
      float uBurstCross = TerminusPresenceSpecs.evalBandPulse(this.unsheatheWaveAge, 0.195F, 0.42F);

      float chInner = Mth.clamp(charge * 1.65F, 0.0F, 1.0F);
      float chMain = Mth.clamp((charge - 0.22F) * 1.55F, 0.0F, 1.0F);
      float chCross = Mth.clamp((charge - 0.46F) * 1.85F, 0.0F, 1.0F);

      float sheatheFadeInner = 1.0F;
      float sheatheFadeMain = 1.0F;
      float sheatheFadeCross = 1.0F;
      if (sheatheActive) {
         float st = Mth.clamp(this.sheatheSealAge / SHEATHE_SEAL_DUR, 0.0F, 1.0F);
         // 纳刀时外轨先暗、主弧次之、内弧最后收拢进合缝光
         sheatheFadeCross = 1.0F - Mth.clamp(st / 0.32F, 0.0F, 1.0F);
         sheatheFadeMain = 1.0F - Mth.clamp((st - 0.14F) / 0.36F, 0.0F, 1.0F);
         sheatheFadeInner = 1.0F - Mth.clamp((st - 0.30F) / 0.36F, 0.0F, 1.0F);
      }

      this.arcIgniteInner = Mth.clamp((0.20F + combat * 0.45F + chInner * 0.55F + uBurstInner * 1.15F) * sheatheFadeInner, 0.0F, 1.65F);
      this.arcIgniteMain = Mth.clamp((0.26F + combat * 0.48F + chMain * 0.58F + uBurstMain * 1.25F) * sheatheFadeMain, 0.0F, 1.75F);
      this.arcIgniteCross = Mth.clamp((0.14F + combat * 0.40F + chCross * 0.52F + uBurstCross * 1.05F) * sheatheFadeCross, 0.0F, 1.50F);

      // 4. 移动与转身惯性：外侧主镜摆幅大且滞后慢，内圈响应快；部分小碎晶直接从队列中甩出再回轨
      float baseYawLag = Mth.clamp(-yawRateDeg * 0.0019F, -0.34F, 0.34F);
      float baseLeftLag = Mth.clamp(-localLeftVel * 0.032F, -0.22F, 0.22F);
      float baseUpLag = Mth.clamp(-vertVel * 0.026F, -0.22F, 0.24F);
      float baseBackLag = Mth.clamp(localFwdVel * 0.038F, -0.14F, 0.32F);
      float motionMag = Mth.clamp(Math.abs(yawRateDeg) / 140.0F + Mth.sqrt(localFwdVel * localFwdVel + localLeftVel * localLeftVel) / 6.0F, 0.0F, 1.5F);

      for (int i = 0; i < MAX_SHARDS; i++) {
         TerminusPresenceSpecs.ShardSpec s = SHARD_SPECS[i];
         float tLeft = (baseYawLag * (0.58F + s.baseBack * 0.85F) + baseLeftLag) * s.lagGain;
         float tUp = baseUpLag * (0.72F + 0.38F * s.lagGain);
         float tBack = (baseBackLag + Math.abs(baseYawLag) * 0.36F) * s.lagGain;

         this.shardLagLeft[i].step(tLeft, s.lagOmega, s.lagZeta, 7.0F, dt);
         this.shardLagUp[i].step(tUp, s.lagOmega * 0.92F, s.lagZeta, 6.0F, dt);
         this.shardLagBack[i].step(tBack, s.lagOmega * 0.86F, s.lagZeta + 0.04F, 6.5F, dt);

         // 蓄力翻面：近裂口碎片率先翻面，暴露高色散厚晶侧壁与双生裂缝
         float flipWave = 0.5F + 0.5F * Mth.sin(this.simTimeSec * (1.45F + s.driftFreq * 1.15F) + s.phase * 1.7F);
         float flipTarget = (combat * 0.65F + charge * 0.55F) * s.flipWeight * (0.48F + 1.02F * flipWave);
         this.shardFlipSpring[i].step(flipTarget, 6.6F + s.seed * 2.4F, 0.72F, 9.0F, dt);

         // 拔刀弹力阻尼回位
         this.shardKickSpring[i].step(0.0F, s.nearRiftCluster ? 8.8F : 6.4F, 0.62F, 14.0F, dt);

         // 双生微裂镜动态裂距 + 牵引共振余辉衰减
         float gapTarget = 1.0F + combat * 0.75F + charge * 0.65F + tear * 1.25F + this.shardTetherFlash[i] * 0.45F;
         this.shardSplitGap[i] += (gapTarget - this.shardSplitGap[i]) * Math.min(1.0F, dt * 11.0F);
         this.shardTetherFlash[i] = Math.max(0.0F, this.shardTetherFlash[i] - dt * 2.1F);
      }

      // 5. 小碎晶轻质量滑出与回轨物理
      for (int i = 0; i < MAX_MICRO_SHARDS; i++) {
         TerminusPresenceSpecs.MicroShardSpec ms = MICRO_SPECS[i];
         float slipGain = (ms.group == MICRO_GROUP_OUTER) ? 1.55F : ((ms.group == MICRO_GROUP_ORBIT) ? 1.15F : 0.85F);
         float slipOut = motionMag * 0.16F * ((i & 1) == 0 ? 1.0F : -1.0F) * slipGain;
         float mLeft = (baseYawLag * 1.18F + baseLeftLag * 1.10F) * slipGain + slipOut * Mth.sin(this.simTimeSec * 2.4F + ms.phase);
         float mUp = baseUpLag * 1.15F + slipOut * 0.45F * Mth.cos(this.simTimeSec * 2.1F + ms.phase);
         float mBack = (baseBackLag * 1.15F + Math.abs(baseYawLag) * 0.48F) * slipGain;

         float omega = 6.0F + ms.seed * 3.5F;
         this.microSlipLeft[i].step(mLeft, omega, 0.58F, 9.0F, dt);
         this.microSlipUp[i].step(mUp, omega * 0.94F, 0.60F, 8.0F, dt);
         this.microSlipBack[i].step(mBack, omega * 0.90F, 0.62F, 8.5F, dt);
         this.microKickSpring[i].step(0.0F, 7.6F + ms.seed * 2.8F, 0.56F, 16.0F, dt);
         this.microFlash[i] = Math.max(afterglow * ((i % 3 == 0) ? 0.65F : 0.18F), this.microFlash[i] - dt * 1.85F);
      }

      // 6. 后景透明折射薄片缓慢滞后与错位张力
      this.paneLagLeft.step(baseYawLag * 1.45F + baseLeftLag * 0.90F, 3.6F, 0.84F, 4.5F, dt);
      this.paneLagUp.step(baseUpLag * 0.95F, 3.8F, 0.84F, 4.0F, dt);
      this.paneWarpStrength = Mth.clamp(1.0F + combat * 0.45F + charge * 0.40F + tear * 0.85F, 0.85F, 2.25F);

      // 7. 弯曲牵引丝逐段燃亮与自动调度
      this.stepTethers(dt, combat, charge, sheatheActive);
   }

   private void stepTethers(float dt, float combat, float charge, boolean sheatheActive) {
      int activeCount = 0;
      for (int i = 0; i < MAX_TETHERS; i++) {
         TerminusPresenceSpecs.TetherState ts = this.tethers[i];
         if (!ts.active) {
            continue;
         }
         ts.age += dt;
         float p = ts.progress();
         // 当燃亮波前抵达碎镜（p≈0.48..0.60）时，触发目标碎镜迎裂角微闪！
         if (p >= 0.45F && p <= 0.62F && ts.targetShard >= 0 && ts.targetShard < MAX_SHARDS) {
            this.shardTetherFlash[ts.targetShard] = Math.max(this.shardTetherFlash[ts.targetShard], 0.72F * ts.intensity);
         }
         if (ts.age >= ts.duration) {
            ts.active = false;
         } else {
            activeCount++;
         }
      }

      if (sheatheActive || this.deploySpring.value < 0.45F) {
         return;
      }

      this.tetherSpawnCooldown -= dt;
      int maxConcurrent = (charge > 0.35F || combat > 0.55F) ? 4 : (combat > 0.25F ? 2 : 1);
      if (this.tetherSpawnCooldown <= 0.0F && activeCount < maxConcurrent) {
         int chosen = this.pickNextTetherTarget(combat, charge);
         if (chosen >= 0) {
            float dur = (charge > 0.35F || combat > 0.55F) ? (0.58F + 0.18F * SHARD_SPECS[chosen].seed) : (0.95F + 0.35F * SHARD_SPECS[chosen].seed);
            float inten = Mth.clamp(0.68F + combat * 0.35F + charge * 0.32F, 0.60F, 1.25F);
            this.spawnTether(chosen, dur, inten);
         }
         // 待机间隔较长保有呼吸与留白，蓄力时错峰先后连续亮起
         float baseCd = (charge > 0.35F || combat > 0.55F) ? 0.26F : (combat > 0.25F ? 0.85F : 2.15F);
         this.tetherSpawnCooldown = baseCd * (0.78F + 0.44F * Mth.frac(this.simTimeSec * 1.73F + this.tetherCursor * 0.37F));
      }
   }

   private int pickNextTetherTarget(float combat, float charge) {
      int bestIdx = -1;
      float bestScore = -1.0F;
      boolean allowOuter = (charge > 0.45F || combat > 0.65F);
      int candidateCount = allowOuter ? 6 : 4;
      for (int k = 0; k < candidateCount; k++) {
         int idx = (this.tetherCursor + k) % candidateCount;
         if (this.isShardTargetedByTether(idx)) {
            continue;
         }
         float score = this.shardRiftAffinity[idx] + (SHARD_SPECS[idx].nearRiftCluster ? 0.25F : 0.0F);
         if (score > bestScore) {
            bestScore = score;
            bestIdx = idx;
         }
      }
      this.tetherCursor = (this.tetherCursor + 1) % candidateCount;
      return bestIdx;
   }

   private boolean isShardTargetedByTether(int shardIdx) {
      for (int i = 0; i < MAX_TETHERS; i++) {
         if (this.tethers[i].active && this.tethers[i].targetShard == shardIdx) {
            return true;
         }
      }
      return false;
   }

   private void spawnTether(int shardIdx, float duration, float intensity) {
      int slot = -1;
      float oldestP = -1.0F;
      for (int i = 0; i < MAX_TETHERS; i++) {
         if (!this.tethers[i].active) {
            slot = i;
            break;
         }
         float p = this.tethers[i].progress();
         if (p > oldestP) {
            oldestP = p;
            slot = i;
         }
      }
      if (slot < 0) {
         return;
      }
      TerminusPresenceSpecs.TetherState ts = this.tethers[slot];
      TerminusPresenceSpecs.ShardSpec spec = SHARD_SPECS[Math.max(0, Math.min(MAX_SHARDS - 1, shardIdx))];
      ts.active = true;
      ts.targetShard = shardIdx;
      ts.age = 0.0F;
      ts.duration = Math.max(0.24F, duration);
      // 根据目标碎镜高度决定从裂口上/中/下哪一段发出，赋予优雅灵动的空间弓弧度
      ts.riftAnchorT = Mth.clamp(0.50F + (spec.baseUp - RIFT_CENTER_UP) * 0.42F, 0.22F, 0.80F);
      ts.bowSign = ((shardIdx + slot) & 1) == 0 ? 1.0F : -1.0F;
      ts.bowAmp = 0.22F + 0.14F * spec.seed;
      ts.intensity = intensity;
      ts.seed = Mth.frac(spec.seed * 2.13F + this.simTimeSec * 0.37F);
   }

   /** 汇总本帧全部 8 片主镜 + 16 枚小碎晶 + 3 片后景折射薄片的三维局部姿态。 */
   private void evaluateAllPoses() {
      float deploy = Mth.clamp(this.deploySpring.value, 0.0F, 1.18F);
      float combat = Mth.clamp(this.combatSpring.value, 0.0F, 1.0F);
      float charge = Mth.clamp(this.chargeSpring.value, 0.0F, 1.0F);
      float spread = Mth.clamp(this.radialSpreadSpring.value, 0.76F, 1.38F);
      float speedMul = 1.0F + combat * 1.55F + charge * 0.45F;
      float t = this.simTimeSec;
      float sheatheT = (this.sheatheSealAge >= 0.0F) ? Mth.clamp(this.sheatheSealAge / SHEATHE_SEAL_DUR, 0.0F, 1.0F) : 0.0F;
      float deployScale = 0.24F + 0.76F * Math.min(deploy, 1.12F);

      // ── 1. 8 片厚晶主碎镜 ──
      for (int i = 0; i < MAX_SHARDS; i++) {
         TerminusPresenceSpecs.ShardSpec s = SHARD_SPECS[i];
         float p = t * s.driftFreq * speedMul + s.phase;

         float orbitX = Mth.sin(p) * s.driftAmpX + Mth.cos(p * 0.63F + 1.4F) * (s.driftAmpX * 0.36F);
         float orbitY = Mth.cos(p * 0.87F + 0.7F) * s.driftAmpY + Mth.sin(p * 1.41F) * (s.driftAmpY * 0.28F);
         float orbitZ = Mth.sin(p * 0.73F + 2.3F) * s.driftAmpZ;

         float rawPulse = Math.max(0.0F, Mth.sin(t * (0.33F + s.seed * 0.21F) + s.phase * 1.3F));
         float approachPulse = rawPulse * rawPulse * rawPulse * rawPulse * s.riftApproachGain * (1.0F - combat * 0.35F);

         float relL = (s.baseLeft - RIFT_CENTER_LEFT) * spread + orbitX;
         float relU = (s.baseUp - RIFT_CENTER_UP) * (0.94F + 0.06F * spread) + orbitY;
         float relB = (s.baseBack - RIFT_CENTER_BACK) * spread + orbitZ;

         float kick = this.shardKickSpring[i].value;
         float dist = Math.max(0.20F, Mth.sqrt(relL * relL + relU * relU + relB * relB));
         relL += (relL / dist) * kick * 0.26F;
         relU += (relU / dist) * kick * 0.18F;
         relB += (relB / dist) * kick * 0.15F;

         float pull = Mth.clamp(approachPulse * 0.38F, 0.0F, 0.36F);
         relL *= (1.0F - pull);
         relU *= (1.0F - pull * 0.50F);
         relB *= (1.0F - pull * 0.55F);

         if (sheatheT > 0.001F) {
            // 纳刀时外片先动、近片稍后掠过裂口边缘再回位
            float delay = s.nearRiftCluster ? (0.14F + s.seed * 0.16F) : (s.seed * 0.12F);
            float stagger = Mth.clamp((sheatheT - delay) / (1.0F - delay), 0.0F, 1.0F);
            float ease = stagger * stagger * (3.0F - 2.0F * stagger);
            relL *= (1.0F - ease * 0.86F);
            relU *= (1.0F - ease * 0.56F);
            relB *= (1.0F - ease * 0.45F);
            if (i == 2 || i == 3) {
               float graze = Mth.sin(ease * Mth.PI);
               relL += (i == 2 ? -0.13F : +0.12F) * graze;
               relB += (i == 2 ? -0.10F : +0.09F) * graze;
            }
         }

         float finalL = RIFT_CENTER_LEFT + relL * deployScale + this.shardLagLeft[i].value;
         float finalU = RIFT_CENTER_UP + relU * deployScale + this.shardLagUp[i].value;
         float finalB = RIFT_CENTER_BACK + relB * deployScale + this.shardLagBack[i].value;

         // 角色背部呼吸净空护栏（严禁贴背/贴头肩/压刀鞘）+ 裂口正中负空间留白保护
         if (finalB < 0.56F) {
            float push = 0.56F - finalB;
            finalB = 0.56F;
            finalL += (finalL >= 0.0F ? 1.0F : -1.0F) * push * 0.44F;
         }
         float torsoDistSq = finalL * finalL + (finalB - 0.06F) * (finalB - 0.06F);
         if (torsoDistSq < 0.56F * 0.56F && finalU < 2.02F) {
            float d = Math.max(0.05F, Mth.sqrt(torsoDistSq));
            float push = 0.56F - d;
            finalL += (finalL / d) * push * 0.56F;
            finalB += ((finalB - 0.06F) / d) * push * 0.84F;
         }
         if (sheatheT < 0.05F) {
            float minRiftClear = s.nearRiftCluster ? 0.46F : 0.58F;
            if (Math.abs(finalL) < minRiftClear && Math.abs(finalU - RIFT_CENTER_UP) < 0.64F && finalB < 0.92F) {
               float signL = (s.baseLeft >= 0.0F) ? 1.0F : -1.0F;
               finalL = signL * (minRiftClear + (minRiftClear - Math.abs(finalL)) * 0.18F);
            }
         }

         this.shardLocalLeft[i] = finalL;
         this.shardLocalUp[i] = finalU;
         this.shardLocalBack[i] = finalB;

         float flip = this.shardFlipSpring[i].value;
         float swayTilt = this.shardLagLeft[i].value * 0.88F;
         this.shardYawRad[i] = s.baseYaw
            + Mth.sin(p * 0.78F + 0.9F) * 0.24F
            + swayTilt
            + flip * ((i & 1) == 0 ? 1.12F : -1.18F);
         this.shardPitchRad[i] = s.basePitch
            + Mth.cos(p * 0.64F + 2.1F) * 0.20F
            + this.shardLagUp[i].value * 0.70F
            + flip * 0.34F * ((i % 3 == 0) ? -1.0F : 1.0F);
         this.shardRollRad[i] = s.baseRoll
            + Mth.sin(p * 0.52F + 3.4F) * 0.18F
            + kick * 0.38F * ((i & 1) == 0 ? 1.0F : -1.0F);

         float dRift = Mth.sqrt(
            (finalL - RIFT_CENTER_LEFT) * (finalL - RIFT_CENTER_LEFT)
               + (finalU - RIFT_CENTER_UP) * (finalU - RIFT_CENTER_UP) * 0.72F
               + (finalB - RIFT_CENTER_BACK) * (finalB - RIFT_CENTER_BACK)
         );
         float nearScore = Mth.clamp(1.0F - (dRift - 0.34F) / 0.62F, 0.0F, 1.0F);
         this.shardRiftAffinity[i] = Mth.clamp(nearScore * 0.62F + approachPulse * 0.75F + combat * 0.24F + charge * 0.26F, 0.0F, 1.0F);
      }

      // ── 2. 16 枚小型尖锐碎晶（三组生态） ──
      for (int i = 0; i < MAX_MICRO_SHARDS; i++) {
         TerminusPresenceSpecs.MicroShardSpec ms = MICRO_SPECS[i];
         float mL;
         float mU;
         float mB;
         float mYaw;
         float mPitch;
         float mRoll;
         float mAlpha = 1.0F;

         if (ms.group == MICRO_GROUP_ORBIT) {
            // 沿主宽弧 / 偏心交叉弧 / 内短弧高速掠过
            float ang;
            float rx;
            float ry;
            float cL;
            float cU;
            float cB;
            float tx;
            float ty;
            float tz;
            if (ms.subTrack == 0) {
               // 沿前后螺旋错位神明环平滑连续高速掠过（前半区与后半区深度平滑过渡）
               ang = ms.paramA + this.microHaloOrbitAngle * ms.paramC + Mth.sin(t * 1.1F + ms.phase) * 0.12F;
               float wRear = 0.5F + 0.5F * Mth.cos(ang - 0.25F); // 左侧(0°)偏向后半环深景，右侧(180°)偏向前半环中景
               rx = Mth.lerp(wRear, TerminusPresenceHaloBuilder.FRONT_RX, TerminusPresenceHaloBuilder.REAR_RX) - 0.08F + ms.paramB;
               ry = Mth.lerp(wRear, TerminusPresenceHaloBuilder.FRONT_RY, TerminusPresenceHaloBuilder.REAR_RY) - 0.06F + ms.paramB * 0.65F;
               cL = Mth.lerp(wRear, TerminusPresenceHaloBuilder.FRONT_CENTER_L, TerminusPresenceHaloBuilder.REAR_CENTER_L);
               cU = Mth.lerp(wRear, TerminusPresenceHaloBuilder.FRONT_CENTER_U, TerminusPresenceHaloBuilder.REAR_CENTER_U);
               cB = Mth.lerp(wRear, TerminusPresenceHaloBuilder.FRONT_CENTER_B, TerminusPresenceHaloBuilder.REAR_CENTER_B);
               tx = Mth.lerp(wRear, TerminusPresenceHaloBuilder.FRONT_ROT_X, TerminusPresenceHaloBuilder.REAR_ROT_X);
               ty = Mth.lerp(wRear, TerminusPresenceHaloBuilder.FRONT_ROT_Y, TerminusPresenceHaloBuilder.REAR_ROT_Y);
               tz = Mth.lerp(wRear, TerminusPresenceHaloBuilder.FRONT_ROT_Z, TerminusPresenceHaloBuilder.REAR_ROT_Z);
            } else if (ms.subTrack == 1) {
               ang = ms.paramA + this.innerArcAngle * ms.paramC;
               rx = TerminusPresenceHaloBuilder.ASTRO_RX + ms.paramB;
               ry = TerminusPresenceHaloBuilder.ASTRO_RY + ms.paramB * 0.60F;
               cL = TerminusPresenceHaloBuilder.ASTRO_CENTER_L;
               cU = TerminusPresenceHaloBuilder.ASTRO_CENTER_U;
               cB = TerminusPresenceHaloBuilder.ASTRO_CENTER_B;
               tx = TerminusPresenceHaloBuilder.ASTRO_ROT_X;
               ty = TerminusPresenceHaloBuilder.ASTRO_ROT_Y;
               tz = TerminusPresenceHaloBuilder.ASTRO_ROT_Z;
            } else {
               ang = ms.paramA + this.crossArcAngle * ms.paramC;
               rx = TerminusPresenceHaloBuilder.CROSS_RX + ms.paramB;
               ry = TerminusPresenceHaloBuilder.CROSS_RY + ms.paramB * 0.58F;
               cL = TerminusPresenceHaloBuilder.CROSS_CENTER_L;
               cU = TerminusPresenceHaloBuilder.CROSS_CENTER_U;
               cB = TerminusPresenceHaloBuilder.CROSS_CENTER_B;
               tx = TerminusPresenceHaloBuilder.CROSS_ROT_X;
               ty = TerminusPresenceHaloBuilder.CROSS_ROT_Y;
               tz = TerminusPresenceHaloBuilder.CROSS_ROT_Z;
            }
            float lx = Mth.cos(ang) * rx * spread;
            float ly = Mth.sin(ang) * ry * spread;
            float lz = Mth.sin(ang * 2.0F + ms.phase) * 0.05F;
            float[] p3 = TerminusPresenceSpecs.rotateLocalEuler(lx, ly, lz, tx, ty, tz);
            mL = cL + p3[0] * deployScale;
            mU = cU + p3[1] * deployScale;
            mB = cB + p3[2] * deployScale;
            // 晶尖大致沿切向掠过并带轻快自旋
            mYaw = ang * 0.65F + t * (1.2F + ms.seed);
            mPitch = Mth.sin(ang + ms.phase) * 0.65F;
            mRoll = ang + 1.57F + Mth.cos(t * 1.8F + ms.phase) * 0.35F;
         } else if (ms.group == MICRO_GROUP_EJECT) {
            // 周期性从中心裂口折角剥离飞出 → 沿曲线划出 → 减速消散再重生
            float cycleRate = (1.0F + combat * 0.95F + charge * 0.55F) / Math.max(1.5F, ms.paramC);
            float u = Mth.frac(t * cycleRate + ms.phase * 0.16F);
            // 拔刀爆散期间强制让剥离碎晶处于高速外冲中段
            if (this.microKickSpring[i].value > 0.15F) {
               u = Mth.clamp(0.28F + this.microKickSpring[i].value * 0.42F, 0.15F, 0.85F);
            }
            float easeOut = 1.0F - (1.0F - u) * (1.0F - u);
            float travel = (0.14F + easeOut * (0.76F + combat * 0.22F)) * spread;
            float dirAng = ms.paramB + Mth.sin(u * Mth.PI) * 0.34F;
            float startU = RIFT_CENTER_UP + (ms.paramA * 2.0F - 1.0F) * 0.54F;
            mL = RIFT_CENTER_LEFT + Mth.cos(dirAng) * travel * deployScale;
            mU = startU + Mth.sin(dirAng) * travel * 0.68F * deployScale;
            mB = RIFT_CENTER_BACK + (0.04F + Mth.sin(u * Mth.PI) * 0.26F * ((i & 1) == 0 ? 1.0F : -0.55F)) * deployScale;
            mAlpha = Mth.clamp(u / 0.08F, 0.0F, 1.0F) * Mth.clamp((1.0F - u) / 0.15F, 0.0F, 1.0F);
            mYaw = dirAng + t * (2.6F + ms.seed * 1.8F);
            mPitch = (u - 0.5F) * 1.4F;
            mRoll = dirAng + 0.75F;
         } else {
            // 外围与肩侧微前探伴游群
            float p = t * (0.75F + ms.seed * 0.55F) * speedMul + ms.phase;
            float relL = (ms.paramA - RIFT_CENTER_LEFT) * spread + Mth.sin(p) * 0.11F;
            float relU = (ms.paramB - RIFT_CENTER_UP) * spread + Mth.cos(p * 0.88F) * 0.09F;
            float relB = (ms.paramC - RIFT_CENTER_BACK) * spread + Mth.sin(p * 0.72F + 1.2F) * 0.08F;
            mL = RIFT_CENTER_LEFT + relL * deployScale;
            mU = RIFT_CENTER_UP + relU * deployScale;
            mB = RIFT_CENTER_BACK + relB * deployScale;
            mYaw = Mth.sin(p * 0.9F) * 0.8F + t * 0.65F;
            mPitch = Mth.cos(p * 0.7F) * 0.55F;
            mRoll = p * 0.45F + ms.seed * 3.0F;
         }

         // 拔刀冲击弹开 + 轻质量滑出队列滞后
         float mKick = this.microKickSpring[i].value;
         float dL = mL - RIFT_CENTER_LEFT;
         float dU = mU - RIFT_CENTER_UP;
         float dB = mB - RIFT_CENTER_BACK;
         float dLen = Math.max(0.14F, Mth.sqrt(dL * dL + dU * dU + dB * dB));
         mL += (dL / dLen) * mKick * 0.36F + this.microSlipLeft[i].value;
         mU += (dU / dLen) * mKick * 0.26F + this.microSlipUp[i].value;
         mB += (dB / dLen) * mKick * 0.20F + this.microSlipBack[i].value;

         if (sheatheT > 0.001F) {
            float ease = sheatheT * sheatheT * (3.0F - 2.0F * sheatheT);
            mL = Mth.lerp(ease * 0.88F, mL, RIFT_CENTER_LEFT);
            mU = Mth.lerp(ease * 0.62F, mU, RIFT_CENTER_UP);
            mB = Mth.lerp(ease * 0.50F, mB, RIFT_CENTER_BACK);
            mAlpha *= (1.0F - Mth.clamp((sheatheT - 0.52F) / 0.36F, 0.0F, 1.0F));
         }

         // 保持与人物背部清爽净空，绝不贴头贴肩
         float mTorsoSq = mL * mL + (mB - 0.04F) * (mB - 0.04F);
         if (mTorsoSq < 0.48F * 0.48F && mU < 1.94F) {
            float d = Math.max(0.05F, Mth.sqrt(mTorsoSq));
            float push = 0.48F - d;
            mL += (mL / d) * push * 0.68F;
            mB += ((mB - 0.04F) / d) * push * 0.80F;
         }

         this.microLocalLeft[i] = mL;
         this.microLocalUp[i] = mU;
         this.microLocalBack[i] = mB;
         this.microYawRad[i] = mYaw;
         this.microPitchRad[i] = mPitch;
         this.microRollRad[i] = mRoll;
         this.microAlpha[i] = Mth.clamp(mAlpha, 0.0F, 1.0F);
      }

      // ── 3. 裂口后方 3 片透明折射薄片慢速视差漂移 ──
      for (int p = 0; p < MAX_SHEAR_PANES; p++) {
         float ph = t * (0.28F + p * 0.09F) + p * 2.15F;
         this.paneOffsetLeft[p] = Mth.sin(ph) * 0.055F + this.paneLagLeft.value * (0.75F + p * 0.25F);
         this.paneOffsetUp[p] = Mth.cos(ph * 0.83F) * 0.042F + this.paneLagUp.value * (0.70F + p * 0.20F);
         this.paneOffsetBack[p] = Mth.sin(ph * 0.61F + 1.0F) * 0.040F;
         this.paneTiltRoll[p] = Mth.sin(ph * 0.52F) * 0.055F;
      }
   }

   public float effectiveAlpha() {
      return Mth.clamp(this.deploySpring.value, 0.0F, 1.0F) * Mth.clamp(this.fpFadeSpring.value, 0.0F, 1.0F);
   }

   /** 指定主碎镜当前拔刀爆散冲击强度（0..1，供拖尾过载门控）。 */
   public float shardKickStrength(int idx) {
      if (idx < 0 || idx >= MAX_SHARDS) {
         return 0.0F;
      }
      return Mth.clamp(Math.abs(this.shardKickSpring[idx].value) + Math.abs(this.shardKickSpring[idx].vel) * 0.16F, 0.0F, 1.5F);
   }

   /** 指定主碎镜当前翻面角速度（供蓄力翻面微拖尾门控）。 */
   public float shardFlipRate(int idx) {
      return (idx >= 0 && idx < MAX_SHARDS) ? this.shardFlipSpring[idx].vel : 0.0F;
   }

   /** 拔刀总归一化进度（-1 未激活，0..1 激活中）。 */
   public float unsheatheWaveProgress() {
      if (this.unsheatheWaveAge < 0.0F) {
         return -1.0F;
      }
      return Mth.clamp(this.unsheatheWaveAge / UNSHEATHE_BURST_DUR, 0.0F, 1.0F);
   }

   /** Phase 1（0 ~ 75ms）极短暗场顿挫强度（0..1，快起极脆收，拉出拔刀前摇张力）。 */
   public float unsheatheAnticipationStrength() {
      if (this.unsheatheWaveAge < 0.0F || this.unsheatheWaveAge >= UNSHEATHE_ANTICIPATION_DUR + 0.030F) {
         return 0.0F;
      }
      if (this.unsheatheWaveAge < UNSHEATHE_ANTICIPATION_DUR) {
         float u = this.unsheatheWaveAge / UNSHEATHE_ANTICIPATION_DUR;
         return (float)Math.sin(Math.min(1.0F, u * 1.45F) * Math.PI * 0.5);
      }
      float fade = 1.0F - (this.unsheatheWaveAge - UNSHEATHE_ANTICIPATION_DUR) / 0.030F;
      return Mth.clamp(fade * fade, 0.0F, 1.0F);
   }

   /** Phase 2（75ms ~ 340ms）裂口撕开与过载峰值（0..1，驱动裂口洋红过载、爆散和星芒）。 */
   public float unsheatheTearFlash() {
      return TerminusPresenceSpecs.evalBandPulse(this.unsheatheWaveAge, UNSHEATHE_ANTICIPATION_DUR, 0.27F);
   }

   /** 拔刀斜向空间切痕进度（-1 未激活，0..1 掠过，紧贴撕开瞬间 0.08~0.38s）。 */
   public float unsheatheSlashProgress() {
      if (this.unsheatheWaveAge < 0.080F || this.unsheatheWaveAge >= 0.40F) {
         return -1.0F;
      }
      return Mth.clamp((this.unsheatheWaveAge - 0.080F) / 0.32F, 0.0F, 1.0F);
   }

   /** 拔刀空间波纹环进度（-1 未激活，0..1 掠过，略晚于斜切痕 35ms 在 0.115~0.58s 扩散）。 */
   public float unsheatheRippleProgress() {
      if (this.unsheatheWaveAge < 0.115F || this.unsheatheWaveAge >= 0.60F) {
         return -1.0F;
      }
      return Mth.clamp((this.unsheatheWaveAge - 0.115F) / 0.485F, 0.0F, 1.0F);
   }

   /** Phase 3（0.34 ~ 0.94s）碎片归游后的裂口边缘与碎晶余辉（0..1）。 */
   public float unsheatheAfterglow() {
      if (this.unsheatheWaveAge < 0.28F || this.unsheatheWaveAge >= UNSHEATHE_BURST_DUR) {
         return 0.0F;
      }
      float u = (this.unsheatheWaveAge - 0.28F) / (UNSHEATHE_BURST_DUR - 0.28F);
      return (1.0F - u) * (1.0F - u);
   }

   /** 纳刀收尾合缝冷白细线强度（0..1，在轨道收拢与碎镜掠边后留下一道窄锐合缝光）。 */
   public float sheatheSealStrength() {
      if (this.sheatheSealAge < 0.0F) {
         return 0.0F;
      }
      float t = Mth.clamp(this.sheatheSealAge / SHEATHE_SEAL_DUR, 0.0F, 1.0F);
      if (t < 0.38F) {
         return 0.0F;
      }
      float u = (t - 0.38F) / 0.62F;
      float rise = Math.min(1.0F, u * 6.0F);
      return rise * (1.0F - u) * (1.0F - u);
   }

   private float consumeDt() {
      long now = System.nanoTime();
      float dt = this.lastNs == 0L ? (1.0F / 60.0F) : Mth.clamp((now - this.lastNs) / 1.0E9F, 0.0005F, 0.045F);
      this.lastNs = now;
      return dt;
   }
}
