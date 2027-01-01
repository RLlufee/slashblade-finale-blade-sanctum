package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.DraconicSpineBuilder.SpineStyle;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 魔龙夜陨三态活体常驻奇观的静态几何规格、物理参数与复用基础数据结构。
 * <p>
 * 坐标系约定与 {@code DraconicWingMesh} 保持一致：脊背局部矩阵采用右手正交基
 * {@code (+X = left, +Y = up, +Z = forward)}，行列式恒为 {@code +1}。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallPresenceSpecs {
   public static final int FORM_SEALED = 0;
   public static final int FORM_AWAKENED = 1;
   public static final int FORM_FINAL = 2;
   public static final int FORM_COUNT = 3;

   // 固定子步动力学与瞬移截断阈值（支持高速鞘翅烟花飞行，仅截断真实瞬移跳变）
   public static final float FIXED_SUBSTEP = 1.0F / 120.0F;
   public static final int MAX_SUBSTEPS = 8;
   public static final float TELEPORT_STEP_DIST_SQ = 16.0F;
   public static final float TELEPORT_SPEED_SQ = 6400.0F;
   public static final float MAX_YAW_RATE_DEG = 460.0F;

   // 多玩家追踪、LOD 与 5 射线探测边界
   public static final double MAX_TRACK_DIST_SQ = 96.0D * 96.0D;
   public static final double SIMPLIFIED_LOD_DIST_SQ = 16.0D * 16.0D;
   public static final double CLEARANCE_PROBE_DIST_SQ = 24.0D * 24.0D;
   public static final int CLEARANCE_PROBE_INTERVAL_TICKS = 4;
   public static final float CLEARANCE_RAY_LENGTH = 5.00F;
   public static final float CLEARANCE_MIN = 0.35F;
   public static final float CLEARANCE_CAVE_PREVIEW = 0.42F;
   public static final float CLEARANCE_MAX = 1.00F;

   // 脊背基准锚点与姿态偏移（米 / 弧度）
   public static final float BASE_TORSO_UP = 1.24F;
   public static final float CROUCH_DROP_UP = -0.22F;
   public static final float CROUCH_PITCH_RAD = 28.0F * Mth.DEG_TO_RAD;
   public static final float SWIM_DROP_UP = -0.88F;
   public static final float ELYTRA_DROP_UP = -0.86F;
   public static final float SWIM_PITCH_RAD = 82.0F * Mth.DEG_TO_RAD;
   public static final float CHESTPLATE_BACK_OFFSET = 0.08F;
   public static final float MOUNTED_TAIL_LIFT = 0.16F;

   // F5 近距透化与披风隐藏阈值
   public static final float F5_NEAR_FADE_DIST = 1.25F;
   public static final float F5_NEAR_MIN_ALPHA = 0.18F;
   public static final float F5_RETICLE_CONE_COS = 0.990F;
   public static final float CAPE_HIDE_FINAL_THRESHOLD = 0.20F;
   public static final float CAPE_HIDE_DEPLOY_THRESHOLD = 0.15F;

   // Z 键龙蜕时长与局部日蚀冷却（秒）
   public static final float ASCENSION_FULL_SEALED_TO_AWAKENED = 1.30F;
   public static final float ASCENSION_FULL_AWAKENED_TO_FINAL = 1.35F;
   public static final float ASCENSION_FULL_FINAL_TO_SEALED = 1.20F;
   public static final float ASCENSION_FAST_DURATION = 0.45F;
   public static final float ECLIPSE_COOLDOWN_SEC = 2.50F;
   public static final float FP_EDGE_SWEEP_SEC = 0.35F;

   private NightfallPresenceSpecs() {
   }

   /** 根据切态方向与节奏模式返回龙蜕过渡总时长（秒）。 */
   public static float resolveAscensionDuration(int fromForm, int toForm, boolean fastPace) {
      if (fastPace) {
         return ASCENSION_FAST_DURATION;
      }
      if (fromForm == FORM_SEALED && toForm == FORM_AWAKENED) {
         return ASCENSION_FULL_SEALED_TO_AWAKENED;
      }
      if (fromForm == FORM_AWAKENED && toForm == FORM_FINAL) {
         return ASCENSION_FULL_AWAKENED_TO_FINAL;
      }
      return ASCENSION_FULL_FINAL_TO_SEALED;
   }

   public static String formName(int formBucket) {
      return switch (formBucket) {
         case FORM_AWAKENED -> "awakened";
         case FORM_FINAL -> "final";
         default -> "sealed";
      };
   }

   /** 限幅二阶阻尼弹簧，跨帧复用以减少临时对象创建。 */
   public static final class Spring {
      public float value;
      public float vel;

      public Spring() {
      }

      public Spring(float initialValue) {
         this.value = initialValue;
      }

      public void snap(float v) {
         this.value = Float.isFinite(v) ? v : 0.0F;
         this.vel = 0.0F;
      }

      public void step(float target, float omega, float zeta, float maxVel, float dt) {
         float safeDt = Math.max(0.0F, Math.min(0.025F, dt));
         if (safeDt <= 1.0E-6F) {
            return;
         }
         float accel = omega * omega * (target - this.value) - 2.0F * zeta * omega * this.vel;
         this.vel = Mth.clamp(this.vel + accel * safeDt, -maxVel, maxVel);
         this.value += this.vel * safeDt;
         if (!Float.isFinite(this.value) || !Float.isFinite(this.vel)) {
            this.value = target;
            this.vel = 0.0F;
         }
      }

      public void step(float target, float omega, float zeta, float dt) {
         this.step(target, omega, zeta, 24.0F, dt);
      }
   }

   /** 供一/二/三态常驻奇观共用的单颗 V4 雕塑龙首渲染描述槽（跨帧复用）。 */
   public static final class HeadRenderSlot {
      public boolean active;
      public final Matrix4f skullMat = new Matrix4f();
      public final Matrix4f jawMat = new Matrix4f();
      public float formState01;
      public float goldMask01;
      public float alpha;
      public float f5Vis = 1.0F;
      public int pulseByte;
      public int seedByte;
      private SpineStyle fullStyle;
      private SpineStyle fadedStyle;

      public void reset() {
         this.active = false;
         this.alpha = 0.0F;
         this.f5Vis = 1.0F;
         this.formState01 = 0.0F;
         this.goldMask01 = 0.0F;
      }

      /** 按绘制参数复用不可变样式，预写与近距透化分别保留一份。 */
      public SpineStyle toSpineStyle(float visScale) {
         float outAlpha = Mth.clamp(this.alpha * visScale, 0.0F, 1.0F);
         boolean full = visScale == 1.0F;
         SpineStyle style = full ? this.fullStyle : this.fadedStyle;
         if (style != null && style.alpha() == outAlpha && style.pulseByte() == this.pulseByte
            && style.seedByte() == this.seedByte && style.formState01() == this.formState01
            && style.goldMask01() == this.goldMask01) {
            return style;
         }
         style = new SpineStyle(
            8, 1.0F, false, false, 1.0F, false, 0.0F, false,
            this.formState01, 1.0F, this.goldMask01, outAlpha, this.seedByte, this.pulseByte, 210
         );
         if (full) {
            this.fullStyle = style;
         } else {
            this.fadedStyle = style;
         }
         return style;
      }
   }

   /**
    * 玩家脊背正交基与世界锚点快照（每帧原地覆盖复用）。
    * <p>
    * 基向量满足右手系：{@code left × up = forward}，{@code right = -left}，{@code back = -forward}。
    */
   public static final class BackBasis {
      public double feetX;
      public double feetY;
      public double feetZ;
      public double anchorX;
      public double anchorY;
      public double anchorZ;
      public float bodyYawDeg;
      public float torsoPitchRad;

      public final Vector3f left = new Vector3f(1.0F, 0.0F, 0.0F);
      public final Vector3f right = new Vector3f(-1.0F, 0.0F, 0.0F);
      public final Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
      public final Vector3f forward = new Vector3f(0.0F, 0.0F, 1.0F);
      public final Vector3f back = new Vector3f(0.0F, 0.0F, -1.0F);

      /** 在躯干标架内分解俯仰与侧倾，向下俯冲的中间姿态不经过零向量。 */
      void tiltForGlide(Vec3 direction, float weight) {
         double x = direction.x, y = direction.y, z = direction.z;
         double upDot = x * this.up.x + y * this.up.y + z * this.up.z;
         double frontDot = x * this.forward.x + y * this.forward.y + z * this.forward.z;
         double leftDot = x * this.left.x + y * this.left.y + z * this.left.z;
         double planeSq = upDot * upDot + frontDot * frontDot;
         double lengthSq = planeSq + leftDot * leftDot;
         if (!(lengthSq > 1.0E-12D) || !Double.isFinite(lengthSq)) {
            return;
         }

         // 纯侧飞时俯仰角不唯一，取水平滑翔姿态，使背饰朝向上方。
         double pitch = planeSq < lengthSq * 1.0E-12D ? Math.PI * 0.5D : Math.atan2(frontDot, upDot);
         double roll = Math.atan2(leftDot, Math.sqrt(planeSq));
         pitch *= weight;
         roll *= weight;
         this.up.mul((float)Math.cos(pitch)).fma((float)Math.sin(pitch), this.forward).normalize();
         this.forward.set(this.left).cross(this.up).normalize();
         this.up.mul((float)Math.cos(roll)).fma((float)Math.sin(roll), this.left).normalize();
         this.left.set(this.up).cross(this.forward).normalize();
      }

      /** 将当前脊背正交基写入相机相对 4×4 矩阵（列向量依次为 left、up、forward、平移）。 */
      public Matrix4f writeCameraRelativeMatrix(Vec3 cameraPos, Matrix4f out) {
         float rx = (float)(this.anchorX - cameraPos.x);
         float ry = (float)(this.anchorY - cameraPos.y);
         float rz = (float)(this.anchorZ - cameraPos.z);
         return out.set(
            this.left.x, this.left.y, this.left.z, 0.0F,
            this.up.x, this.up.y, this.up.z, 0.0F,
            this.forward.x, this.forward.y, this.forward.z, 0.0F,
            rx, ry, rz, 1.0F
         );
      }

      /** 以只读 Vec3 形式返回当前脊背锚点世界坐标。 */
      public Vec3 anchorWorldVec3() {
         return new Vec3(this.anchorX, this.anchorY, this.anchorZ);
      }
   }
}
