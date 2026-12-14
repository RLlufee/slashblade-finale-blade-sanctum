package QWQ.QingYi.annihilationblade.annihilation_blade.render.presence;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃背后常驻奇观「破碎镜界光轮 × 逆向空间因果日晷 × 拔/纳刀震荡」物理状态与二阶弹簧引擎（Step T2.2）。
 * <p>
 * 彻底零 GC，稳定支持 30 / 60 / 144 FPS 帧率无关半隐式欧拉阻尼步进，无震荡发散、无 NaN。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPresencePhysics {
   public static final int MAX_SHARDS = 8;
   private static final float TAU = (float)(Math.PI * 2.0);
   private static final float UNSHEATHE_WAVE_DUR = 0.44F;
   private static final float SHEATHE_SEAL_DUR = 0.34F;

   /** 二阶阻尼弹簧（支持过冲弹性展开与临界阻尼回位）。 */
   public static final class Spring {
      public float value;
      public float vel;

      public void step(float target, float omega, float zeta, float dt) {
         float safeDt = Math.max(0.0005F, Math.min(0.04F, dt));
         float accel = omega * omega * (target - this.value) - 2.0F * zeta * omega * this.vel;
         this.vel += accel * safeDt;
         this.value += this.vel * safeDt;
         if (!Float.isFinite(this.value) || !Float.isFinite(this.vel)) {
            this.value = target;
            this.vel = 0.0F;
         }
      }
   }

   public final Spring deploySpring = new Spring();
   public final Spring fpFadeSpring = new Spring();
   public final Spring combatSpring = new Spring();
   public final Spring swayYawSpring = new Spring();
   public final Spring lagPitchSpring = new Spring();

   // 8 块破碎空间镜片各自的二阶惯性微漂移与呼吸相位
   public final float[] shardOffsetX = new float[MAX_SHARDS];
   public final float[] shardOffsetY = new float[MAX_SHARDS];
   public final float[] shardSpinRad = new float[MAX_SHARDS];
   public final float[] shardTiltRad = new float[MAX_SHARDS];

   // 逆向双环连续积分角相位（杜绝长局乘法跳角度）
   public float dialSpinA;
   public float dialSpinB;
   public float slitOpenness;

   // 拔刀空间涟漪波 / 纳刀合缝冷白封刃线
   public float unsheatheWaveAge = -1.0F;
   public float sheatheSealAge = -1.0F;

   private double prevX;
   private double prevY;
   private double prevZ;
   private float prevBodyYaw;
   private boolean poseInitialized;
   private long lastNs;

   public void triggerUnsheatheBurst() {
      this.unsheatheWaveAge = 0.0F;
      // 赋予展开弹簧一个向外的弹射初速度，让 8 块镜片在拔刀瞬间“咔嚓”崩散弹出再弹回就位
      this.deploySpring.vel = Math.max(this.deploySpring.vel, 2.8F);
   }

   public void triggerSheatheSeal() {
      this.sheatheSealAge = 0.0F;
      this.deploySpring.vel = Math.min(this.deploySpring.vel, -2.2F);
   }

   public void updateForPlayer(Player player, boolean holding, boolean hideInFirstPerson, float partialTick) {
      float dt = consumeDt();
      double px = Mth.lerp(partialTick, player.xo, player.getX());
      double py = Mth.lerp(partialTick, player.yo, player.getY());
      double pz = Mth.lerp(partialTick, player.zo, player.getZ());
      float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);

      float speedHoriz = 0.0F;
      float yawRate = 0.0F;
      if (this.poseInitialized) {
         double dx = px - this.prevX;
         double dz = pz - this.prevZ;
         speedHoriz = (float)(Math.sqrt(dx * dx + dz * dz) / Math.max(dt, 0.005F));
         yawRate = Mth.wrapDegrees(bodyYaw - this.prevBodyYaw) / Math.max(dt, 0.005F);
      }
      this.prevX = px;
      this.prevY = py;
      this.prevZ = pz;
      this.prevBodyYaw = bodyYaw;
      this.poseInitialized = true;

      float liberation = TerminusPhaseState.liberationPhase();
      float momentum = TerminusPhaseState.swingMomentum();
      float charge = TerminusPhaseState.chargeRatio();
      float combatTarget = Mth.clamp(Math.max(Math.max(liberation, charge), momentum * 0.85F), 0.0F, 1.0F);

      this.stepCommon(holding ? 1.0F : 0.0F, hideInFirstPerson ? 0.0F : 1.0F, combatTarget, speedHoriz, yawRate, dt);
   }

   public void updateForShowcase(float ageSec, float deployTarget, float combatTarget) {
      float dt = consumeDt();
      this.stepCommon(deployTarget, 1.0F, combatTarget, 0.4F, (float)Math.sin(ageSec * 0.7F) * 14.0F, dt);
   }

   private void stepCommon(float deployTarget, float fpTarget, float combatTarget, float speedHoriz, float yawRate, float dt) {
      // 展开采用微欠阻尼 (zeta=0.72) 获得清脆弹射感，收拢干脆利落
      this.deploySpring.step(deployTarget, deployTarget > 0.5F ? 11.5F : 14.0F, deployTarget > 0.5F ? 0.72F : 0.96F, dt);
      this.deploySpring.value = Mth.clamp(this.deploySpring.value, 0.0F, 1.18F);

      this.fpFadeSpring.step(fpTarget, 14.0F, 1.0F, dt);
      this.fpFadeSpring.value = Mth.clamp(this.fpFadeSpring.value, 0.0F, 1.0F);

      this.combatSpring.step(combatTarget, 8.5F, 0.92F, dt);
      this.combatSpring.value = Mth.clamp(this.combatSpring.value, 0.0F, 1.0F);

      float targetSway = Mth.clamp(-yawRate * 0.0018F, -0.34F, 0.34F);
      float targetLag = Mth.clamp(speedHoriz * 0.028F, 0.0F, 0.38F);
      this.swayYawSpring.step(targetSway, 7.5F, 0.82F, dt);
      this.lagPitchSpring.step(targetLag, 7.0F, 0.85F, dt);

      float combat = this.combatSpring.value;
      // 逆向双环平时沉静慢旋，连斩/蓄力/解放态骤然反向加速
      this.dialSpinA = wrapTau(this.dialSpinA + dt * (0.38F + combat * 2.25F));
      this.dialSpinB = wrapTau(this.dialSpinB + dt * (0.62F + combat * 3.10F));
      float slitTarget = 0.20F + combat * 0.80F + (this.unsheatheWaveAge >= 0.0F ? 0.45F : 0.0F);
      this.slitOpenness += (Mth.clamp(slitTarget, 0.15F, 1.0F) - this.slitOpenness) * (1.0F - (float)Math.exp(-dt * 7.5F));

      // 为 8 块镜片赋予差异化阻尼频率与微呼吸悬浮偏移
      for (int i = 0; i < MAX_SHARDS; i++) {
         float seed = (i + 1) * 1.17F;
         float dir = ((i & 1) == 0) ? 1.0F : -1.0F;
         this.shardSpinRad[i] = wrapTau(this.shardSpinRad[i] + dt * dir * (0.24F + (i % 3) * 0.09F + combat * 0.72F));
         float breath = (float)Math.sin(this.dialSpinA * 1.6F + seed * 2.1F);
         this.shardOffsetX[i] = this.swayYawSpring.value * (0.55F + 0.14F * (i % 4)) + dir * combat * 0.12F;
         this.shardOffsetY[i] = breath * (0.042F + 0.015F * (i % 3)) + this.lagPitchSpring.value * 0.12F;
         this.shardTiltRad[i] = this.swayYawSpring.value * (0.42F + 0.08F * i) + (float)Math.cos(this.dialSpinB * 0.8F + seed) * 0.14F;
      }

      if (this.unsheatheWaveAge >= 0.0F) {
         this.unsheatheWaveAge += dt;
         if (this.unsheatheWaveAge >= UNSHEATHE_WAVE_DUR) {
            this.unsheatheWaveAge = -1.0F;
         }
      }
      if (this.sheatheSealAge >= 0.0F) {
         this.sheatheSealAge += dt;
         if (this.sheatheSealAge >= SHEATHE_SEAL_DUR) {
            this.sheatheSealAge = -1.0F;
         }
      }
   }

   public float effectiveAlpha() {
      return Mth.clamp(this.deploySpring.value, 0.0F, 1.0F) * Mth.clamp(this.fpFadeSpring.value, 0.0F, 1.0F);
   }

   /** 拔刀空间涟漪波归一化进度（-1 表示未激活，0..1 激活中）。 */
   public float unsheatheWaveProgress() {
      if (this.unsheatheWaveAge < 0.0F) {
         return -1.0F;
      }
      return Mth.clamp(this.unsheatheWaveAge / UNSHEATHE_WAVE_DUR, 0.0F, 1.0F);
   }

   /** 纳刀合缝冷白封刃线强度（0..1）。 */
   public float sheatheSealStrength() {
      if (this.sheatheSealAge < 0.0F) {
         return 0.0F;
      }
      float t = Mth.clamp(this.sheatheSealAge / SHEATHE_SEAL_DUR, 0.0F, 1.0F);
      float rise = Math.min(1.0F, t * 4.5F);
      return rise * (1.0F - t) * (1.0F - t);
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
