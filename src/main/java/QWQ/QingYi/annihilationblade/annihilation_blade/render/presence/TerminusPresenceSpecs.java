package QWQ.QingYi.annihilationblade.annihilation_blade.render.presence;

import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃「多层空间破裂」背部特效静态构图规格与基础动力学数据结构。
 * <p>
 * 集中存放 8 片非凸厚晶主碎镜、16 枚三生态立体小碎晶的静态构图规格，
 * 以及弯曲牵引丝状态槽与限幅二阶阻尼弹簧，与 {@link TerminusPresencePhysics} 动力学模拟解耦。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPresenceSpecs {
   public static final int MAX_SHARDS = 8;
   public static final int MAX_MICRO_SHARDS = 16;
   public static final int MAX_SHEAR_PANES = 3;
   public static final int MAX_TETHERS = 6;

   public static final int MICRO_GROUP_ORBIT = 0;
   public static final int MICRO_GROUP_EJECT = 1;
   public static final int MICRO_GROUP_OUTER = 2;

   private TerminusPresenceSpecs() {
   }

   /**
    * 8 片厚晶主碎镜静态构图与动力学规格（按画质优先级排序：4 / 6 / 8 片各自保有完整斜轴聚散与纵深）。
    */
   public static final class ShardSpec {
      public final float baseLeft;
      public final float baseUp;
      public final float baseBack;
      public final float halfW;
      public final float halfH;
      public final float thickness;
      public final int polyProfile;
      public final boolean twinSplit;
      public final boolean nearRiftCluster;
      public final float driftAmpX;
      public final float driftAmpY;
      public final float driftAmpZ;
      public final float driftFreq;
      public final float phase;
      public final float lagOmega;
      public final float lagZeta;
      public final float lagGain;
      public final float baseYaw;
      public final float basePitch;
      public final float baseRoll;
      public final float flipWeight;
      public final float riftApproachGain;
      public final float seed;

      ShardSpec(
         float baseLeft, float baseUp, float baseBack,
         float halfW, float halfH, float thickness,
         int polyProfile, boolean twinSplit, boolean nearRiftCluster,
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
         this.polyProfile = polyProfile;
         this.twinSplit = twinSplit;
         this.nearRiftCluster = nearRiftCluster;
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
      // #0 左上断层「破环穿界」核心双生大镜（紧贴后半环前方 0.38m 从左上断层正上方清朗跃出，展现大尺度双生蓝曜晶面）
      new ShardSpec(
         +1.42F, 2.42F, 1.06F, 0.160F, 0.395F, 0.036F,
         0, true, false,
         0.11F, 0.08F, 0.09F, 0.42F, 0.35F,
         7.2F, 0.74F, 0.96F,
         -0.24F, -0.16F, +0.26F, 0.54F, 0.16F, 0.09F
      ),
      // #1 右下断口「破界冲出」厚折大镜（前半环 45° 斩裂断口后下方 0.34m 深景处斜飞破出，面向观测者展现非凸 V 缺）
      new ShardSpec(
         -1.52F, 0.86F, 1.34F, 0.155F, 0.340F, 0.034F,
         1, false, false,
         0.12F, 0.09F, 0.10F, 0.50F, 2.15F,
         7.6F, 0.72F, 1.02F,
         +0.24F, +0.16F, -0.30F, 0.56F, 0.20F, 0.23F
      ),
      // #2 右上近裂口精悍「双生楔形灵动镜」（留足角色头肩与裂口呼吸空气缝，负责近距牵引丝呼应与高速灵动翻面）
      new ShardSpec(
         -0.78F, 1.82F, 0.80F, 0.108F, 0.245F, 0.026F,
         2, true, true,
         0.08F, 0.07F, 0.07F, 0.68F, 4.05F,
         10.8F, 0.63F, 0.68F,
         +0.18F, -0.14F, -0.32F, 0.86F, 0.52F, 0.37F
      ),
      // #3 左下近裂口扁薄偏三角锋片（远离刀鞘与躯干，敏捷轻快，纳刀率先掠边）
      new ShardSpec(
         +0.68F, 1.02F, 0.80F, 0.095F, 0.230F, 0.022F,
         3, false, true,
         0.08F, 0.065F, 0.07F, 0.76F, 5.38F,
         11.4F, 0.60F, 0.66F,
         -0.18F, +0.14F, +0.40F, 0.92F, 0.54F, 0.51F
      ),
      // #4 右外侧深景「破环穿界」长锋刃（位于前半环后方 0.52m 处向外刺破圆环轮廓，舒展展现非凸宝石切面！）
      new ShardSpec(
         -1.86F, 1.62F, 1.48F, 0.138F, 0.345F, 0.028F,
         4, false, false,
         0.14F, 0.10F, 0.12F, 0.44F, 1.12F,
         5.4F, 0.74F, 1.22F,
         +0.26F, -0.10F, +0.22F, 0.64F, 0.10F, 0.64F
      ),
      // #5 左外侧中前「破环穿界」厚折晶（清朗浮于后半环左翼外侧绝不重叠，与 #4 形成左前×右后立体对角视差）
      new ShardSpec(
         +2.14F, 1.16F, 0.96F, 0.145F, 0.315F, 0.030F,
         5, false, false,
         0.14F, 0.10F, 0.13F, 0.38F, 3.12F,
         5.0F, 0.78F, 1.20F,
         -0.26F, +0.12F, -0.24F, 0.62F, 0.10F, 0.77F
      ),
      // #6 冠顶偏左破穹锐晶（高悬于前半环冠顶后上方，绝不切碎主神冠弧线，俯拍也不压角色头顶）
      new ShardSpec(
         +0.62F, 2.86F, 1.46F, 0.090F, 0.225F, 0.022F,
         6, false, false,
         0.10F, 0.075F, 0.09F, 0.60F, 0.88F,
         7.0F, 0.68F, 0.98F,
         -0.16F, -0.26F, +0.48F, 0.56F, 0.14F, 0.88F
      ),
      // #7 极右高空「明显脱离神明环整体」的孤立远锋梭（深居 1.62m 远景，绝不拧成细边条，最慢半拍跟回）
      new ShardSpec(
         -2.14F, 2.08F, 1.62F, 0.128F, 0.385F, 0.026F,
         7, false, false,
         0.16F, 0.12F, 0.14F, 0.33F, 4.78F,
         4.1F, 0.80F, 1.38F,
         +0.24F, -0.12F, -0.24F, 0.52F, 0.04F, 0.96F
      )
   };

   /**
    * 16 枚小型尖锐碎晶规格（按画质预算裁剪：前 6 枚保核心生态，前 10 枚 Balanced，前 14 枚 Cinematic，全 16 枚 Ultimate）。
    */
   public static final class MicroShardSpec {
      public final int group;      // 0=贴轨掠过, 1=裂口剥离飞出, 2=外围立体游离
      public final int subTrack;   // group0: 0=螺旋神明环主轨,1=中夹层神构星轨,2=深景反倾副弧; group1: 裂口出发点索引; group2: 方位索引
      public final float paramA;   // 轨道初始角 / 剥离出发高度t / 基础left
      public final float paramB;   // 径向微偏 / 飞出方位角 / 基础up
      public final float paramC;   // 速度倍率 / 周期秒 / 基础back
      public final float length;
      public final float width;
      public final float phase;
      public final float seed;

      MicroShardSpec(int group, int subTrack, float paramA, float paramB, float paramC, float length, float width, float phase, float seed) {
         this.group = group;
         this.subTrack = subTrack;
         this.paramA = paramA;
         this.paramB = paramB;
         this.paramC = paramC;
         this.length = length;
         this.width = width;
         this.phase = phase;
         this.seed = seed;
      }
   }

   public static final MicroShardSpec[] MICRO_SPECS = new MicroShardSpec[]{
      // ── 核心 6 枚（Low 档也完整保留：2 贴螺旋神明环主轨 + 2 裂口剥离 + 2 外围纵深游离） ──
      new MicroShardSpec(MICRO_GROUP_ORBIT, 0, 1.85F, +0.08F, 1.25F, 0.225F, 0.045F, 0.12F, 0.05F),
      new MicroShardSpec(MICRO_GROUP_ORBIT, 0, 3.35F, -0.06F, 1.38F, 0.205F, 0.042F, 1.44F, 0.11F),
      new MicroShardSpec(MICRO_GROUP_EJECT, 0, 0.70F, -0.52F, 3.40F, 0.195F, 0.040F, 0.95F, 0.17F),
      new MicroShardSpec(MICRO_GROUP_EJECT, 1, 0.34F, +2.46F, 3.85F, 0.185F, 0.038F, 2.15F, 0.23F),
      new MicroShardSpec(MICRO_GROUP_OUTER, 0, +1.02F, 1.82F, 0.78F, 0.185F, 0.038F, 0.72F, 0.29F),
      new MicroShardSpec(MICRO_GROUP_OUTER, 1, -1.04F, 1.48F, 0.84F, 0.180F, 0.036F, 2.86F, 0.35F),
      // ── 中配扩展 4 枚（Balanced 10 枚） ──
      new MicroShardSpec(MICRO_GROUP_ORBIT, 0, 5.75F, +0.06F, 1.18F, 0.215F, 0.043F, 2.31F, 0.41F),
      new MicroShardSpec(MICRO_GROUP_ORBIT, 1, 0.62F, +0.05F, 1.55F, 0.195F, 0.040F, 3.74F, 0.47F),
      new MicroShardSpec(MICRO_GROUP_EJECT, 2, 0.58F, +0.66F, 4.10F, 0.175F, 0.036F, 3.30F, 0.53F),
      new MicroShardSpec(MICRO_GROUP_OUTER, 2, -1.58F, 1.98F, 1.38F, 0.198F, 0.040F, 4.22F, 0.59F),
      // ── 高配扩展 4 枚（Cinematic 14 枚） ──
      new MicroShardSpec(MICRO_GROUP_ORBIT, 1, 3.45F, -0.04F, 1.42F, 0.186F, 0.038F, 0.98F, 0.65F),
      new MicroShardSpec(MICRO_GROUP_ORBIT, 2, 5.45F, +0.05F, 1.68F, 0.174F, 0.036F, 5.10F, 0.71F),
      new MicroShardSpec(MICRO_GROUP_EJECT, 3, 0.44F, -2.28F, 3.55F, 0.172F, 0.036F, 4.75F, 0.77F),
      new MicroShardSpec(MICRO_GROUP_OUTER, 3, +1.36F, 0.96F, 1.24F, 0.192F, 0.039F, 1.88F, 0.83F),
      // ── 高档扩展 2 枚（Ultimate 16 枚） ──
      new MicroShardSpec(MICRO_GROUP_EJECT, 4, 0.78F, +1.22F, 4.35F, 0.165F, 0.035F, 5.62F, 0.89F),
      new MicroShardSpec(MICRO_GROUP_OUTER, 4, -0.38F, 2.38F, 1.18F, 0.178F, 0.036F, 2.40F, 0.95F)
   };

   /** 轻量化欧拉旋转映射到躯干局部系 (rotateX(rx) * rotateY(ry) * rotateZ(rz))。 */
   public static float[] rotateLocalEuler(float x, float y, float z, float rx, float ry, float rz) {
      float cz = Mth.cos(rz), sz = Mth.sin(rz);
      float x1 = x * cz - y * sz;
      float y1 = x * sz + y * cz;
      float z1 = z;
      float cy = Mth.cos(ry), sy = Mth.sin(ry);
      float x2 = x1 * cy + z1 * sy;
      float y2 = y1;
      float z2 = -x1 * sy + z1 * cy;
      float cx = Mth.cos(rx), sx = Mth.sin(rx);
      float y3 = y2 * cx - z2 * sx;
      float z3 = y2 * sx + z2 * cx;
      return new float[]{ x2, y3, z3 };
   }

   /** 分段冲量脉冲包络（快起平滑衰减）。 */
   public static float evalBandPulse(float age, float startSec, float durSec) {
      if (age < startSec || age >= startSec + durSec) {
         return 0.0F;
      }
      float u = (age - startSec) / durSec;
      float rise = Math.min(1.0F, u * 5.5F);
      float fall = (1.0F - u) * (1.0F - u);
      return rise * fall;
   }

   /** 角度归一至 [0, 2π)。 */
   public static float wrapTau(float rad) {
      float tau = (float)(Math.PI * 2.0);
      float m = rad % tau;
      return m < 0.0F ? (m + tau) : m;
   }

   /** 弯曲牵引丝单槽运行时状态（实现从裂口出发 → 逐段亮起 → 击中碎镜微闪 → 尾部断开消失）。 */
   public static final class TetherState {
      public boolean active;
      public int targetShard;
      public float age;
      public float duration;
      public float riftAnchorT;
      public float bowSign;
      public float bowAmp;
      public float intensity;
      public float seed;

      /** 归一化总进度 [0, 1]。 */
      public float progress() {
         return this.duration > 1.0E-4F ? Mth.clamp(this.age / this.duration, 0.0F, 1.0F) : 1.0F;
      }

      /** 沿曲线 u∈[0,1] 的逐段燃亮头部位置（前 52% 寿命冲至终点 1.0）。 */
      public float headU() {
         return Mth.clamp(this.progress() / 0.52F, 0.0F, 1.0F);
      }

      /** 沿曲线 u∈[0,1] 的尾端断开消退位置（36% 寿命后开始从裂口端脱开消失）。 */
      public float tailU() {
         return Mth.clamp((this.progress() - 0.36F) / 0.60F, 0.0F, 1.0F);
      }
   }

   /** 限幅二阶阻尼弹簧（支持过冲、差异阻尼与 NaN 免疫）。 */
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
         this.step(target, omega, zeta, 20.0F, dt);
      }
   }
}
