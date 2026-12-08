package QWQ.QingYi.annihilationblade.stellaris.fx;

import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * Step 9.6：四幕深空后三幕（Act III 跨星系超光速跃迁 / Act IV 行星级浑天星穹大圣殿 / Act V 双镜卡冈图雅超级黑洞）
 * 独立弹簧运镜与物理参数编导器。
 * <p>
 * 拆分自 {@link StellarisCutsceneChoreographer}，确保每幕拥有独立的正交相机弹簧组与电影节奏，
 * 避免跨幕共享弹簧导致焦距/机位拉扯。
 */
@OnlyIn(Dist.CLIENT)
final class StellarisCutsceneSpaceChoreographer {
   static final class CritSpring {
      float value;
      float velocity;

      void snap(float target) {
         this.value = target;
         this.velocity = 0.0F;
      }

      float step(float target, float omega, float dt) {
         if (dt <= 1.0E-5F) {
            return this.value;
         }
         float diff = this.value - target;
         float expTerm = (float)Math.exp(-omega * dt);
         float coeff = this.velocity + omega * diff;
         this.value = target + (diff + coeff * dt) * expTerm;
         this.velocity = (this.velocity - omega * coeff * dt) * expTerm;
         return this.value;
      }
   }

   /** Act III / Act IV / Act V 打包求值输出。 */
   record SpaceEvaluated(
      // Act III (S2 跨星系跃迁)
      float warpBeta,
      float warpTravelPhase,
      float capturePull,
      Vector3f s2Right,
      Vector3f s2Up,
      Vector3f s2Forward,
      float s2TanHalfFov,
      // Act IV (浑天星穹大圣殿)
      Vector3f sanctumCamRel,
      Vector3f sanctumAxis,
      Vector3f sanctumRight,
      Vector3f sanctumUp,
      Vector3f sanctumForward,
      float sanctumTanHalfFov,
      float sanctumLockProg,
      float sanctumTearProg,
      float sanctumLockPulse,
      float sanctumLaserPower,
      float sanctumSpinOuter,
      float sanctumSpinMid,
      float sanctumSpinInner,
      float sanctumTiltSpread,
      float sanctumAnchorSpin,
      // Act V (卡冈图雅超级黑洞 5A+5B)
      Vector3f bhCamRel,
      Vector3f bhAxis,
      float ringTiltRad,
      Vector3f s3Right,
      Vector3f s3Up,
      Vector3f s3Forward,
      float s3TanHalfFov,
      float bhAwaken,
      float bhDive,
      float ringUnlock,
      float jetSurge,
      float camDiveBeta
   ) {
   }

   // Act III (S2) 弹簧
   private final CritSpring spS2Fov = new CritSpring();
   private final CritSpring spS2Roll = new CritSpring();

   // Act IV (Sanctum) 弹簧
   private final CritSpring spSanCamX = new CritSpring();
   private final CritSpring spSanCamY = new CritSpring();
   private final CritSpring spSanCamZ = new CritSpring();
   private final CritSpring spSanAimX = new CritSpring();
   private final CritSpring spSanAimY = new CritSpring();
   private final CritSpring spSanRoll = new CritSpring();
   private final CritSpring spSanFov = new CritSpring();

   // Act V (S3 Black Hole) 弹簧
   private final CritSpring spBhCamX = new CritSpring();
   private final CritSpring spBhCamY = new CritSpring();
   private final CritSpring spBhCamZ = new CritSpring();
   private final CritSpring spBhAimX = new CritSpring();
   private final CritSpring spBhAimY = new CritSpring();
   private final CritSpring spBhAimZ = new CritSpring();
   private final CritSpring spS3Roll = new CritSpring();
   private final CritSpring spS3Fov = new CritSpring();

   void snapAll(float s2Local, float sanLocal, float s3Local) {
      float[] s2 = evalS2Target(s2Local);
      this.spS2Roll.snap(s2[0]);
      this.spS2Fov.snap(s2[1]);

      float[] san = evalSanctumTarget(sanLocal);
      this.spSanCamX.snap(san[0]);
      this.spSanCamY.snap(san[1]);
      this.spSanCamZ.snap(san[2]);
      this.spSanAimX.snap(san[3]);
      this.spSanAimY.snap(san[4]);
      this.spSanRoll.snap(san[5]);
      this.spSanFov.snap(san[6]);

      float[] s3 = evalS3Target(s3Local, null);
      this.spBhCamX.snap(s3[0]);
      this.spBhCamY.snap(s3[1]);
      this.spBhCamZ.snap(s3[2]);
      this.spBhAimX.snap(s3[3]);
      this.spBhAimY.snap(s3[4]);
      this.spBhAimZ.snap(s3[5]);
      this.spS3Roll.snap(s3[6]);
      this.spS3Fov.snap(s3[7]);
   }

   void stepAll(
      float s2Local,
      float sanLocal,
      float s3Local,
      boolean slowMotion,
      float dt,
      @Nullable VacuumCollapseFx.CinematicAnchor anchor
   ) {
      float pace = slowMotion ? 1.15F : 1.75F;
      float omegaPos = 7.4F * pace;
      float omegaAim = 6.6F * pace;

      float[] s2 = evalS2Target(s2Local);
      this.spS2Roll.step(s2[0], 5.8F * pace, dt);
      this.spS2Fov.step(s2[1], 6.8F * pace, dt);

      float[] san = evalSanctumTarget(sanLocal);
      this.spSanCamX.step(san[0], omegaPos, dt);
      this.spSanCamY.step(san[1], omegaPos, dt);
      this.spSanCamZ.step(san[2], omegaPos, dt);
      this.spSanAimX.step(san[3], omegaAim, dt);
      this.spSanAimY.step(san[4], omegaAim, dt);
      this.spSanRoll.step(san[5], 5.6F * pace, dt);
      this.spSanFov.step(san[6], 6.8F * pace, dt);

      float[] s3 = evalS3Target(s3Local, anchor);
      this.spBhCamX.step(s3[0], omegaPos, dt);
      this.spBhCamY.step(s3[1], omegaPos, dt);
      this.spBhCamZ.step(s3[2], omegaPos, dt);
      this.spBhAimX.step(s3[3], omegaAim, dt);
      this.spBhAimY.step(s3[4], omegaAim, dt);
      this.spBhAimZ.step(s3[5], omegaAim, dt);
      this.spS3Roll.step(s3[6], 6.0F * pace, dt);
      this.spS3Fov.step(s3[7], 7.2F * pace, dt);
   }

   SpaceEvaluated evaluate(
      float s2Local,
      float sanLocal,
      float s3Local,
      boolean slowMotion,
      boolean isDebugS2Only,
      @Nullable VacuumCollapseFx.CinematicAnchor anchor
   ) {
      // ── Act III: 跨星系超光速光行差跃迁 ──
      float warpBeta = Mth.clamp(
         0.24F + 0.70F * (float)Math.sin(Mth.clamp(s2Local * 1.06F, 0.0F, 1.0F) * Math.PI * 0.84F)
            * (1.0F - 0.45F * smoothstep(0.82F, 1.0F, s2Local)),
         0.16F, 0.94F
      );
      float warpTravelPhase = s2Local * (slowMotion ? 18.0F : 13.5F);
      float capturePull = isDebugS2Only
         ? smoothstep(0.74F, 1.0F, s2Local) * 0.88F
         : smoothstep(0.70F, 0.99F, s2Local);

      Vector3f s2Fwd = new Vector3f(0.0F, 0.0F, -1.0F);
      Vector3f s2BaseRight = new Vector3f(1.0F, 0.0F, 0.0F);
      Vector3f s2BaseUp = new Vector3f(0.0F, 1.0F, 0.0F);
      float c2 = Mth.cos(this.spS2Roll.value);
      float s2Sin = Mth.sin(this.spS2Roll.value);
      Vector3f s2Right = new Vector3f(s2BaseRight).mul(c2).add(new Vector3f(s2BaseUp).mul(s2Sin)).normalize();
      Vector3f s2Up = new Vector3f(s2Right).cross(s2Fwd).normalize();
      float s2TanHalfFov = (float)Math.tan(Math.toRadians(Mth.clamp(this.spS2Fov.value, 54.0F, 102.0F) * 0.5F));

      // ── Act IV: 行星级深空浑天星穹大圣殿 ──
      // 阶段节奏：0.00~0.56 三环高速交错并依次点亮 7 棱镜 → 0.56 咔哒正交锁入发共振波 → 0.45~0.95 7 激光聚焦 → 0.56~1.00 中央奇点撕裂核张开
      float sanctumLockProg = smoothstep(0.02F, 0.62F, sanLocal);
      float lockEase = 1.0F - (float)Math.pow(1.0F - sanctumLockProg, 2.8);
      float sanctumTiltSpread = 1.0F - lockEase;

      float dLock = (sanLocal - 0.58F) / 0.068F;
      float sanctumLockPulse = (float)Math.exp(-(dLock * dLock)) * smoothstep(0.48F, 0.58F, sanLocal);
      float sanctumLaserPower = smoothstep(0.28F, 0.58F, sanLocal) * (1.0F - 0.25F * smoothstep(0.92F, 1.0F, sanLocal));
      float sanctumTearProg = smoothstep(0.56F, 0.98F, sanLocal);

      // 旋转积分：外环稳健旋转；中环与内环初段高速反向交错，锁入后骤停为精密仪标微动
      float spinRamp = (1.0F - 0.86F * lockEase);
      float sanctumSpinOuter = sanLocal * 1.15F;
      float sanctumSpinMid = -sanLocal * (3.6F * spinRamp + 0.35F);
      float sanctumSpinInner = sanLocal * (5.2F * spinRamp + 0.48F);
      float sanctumAnchorSpin = sanLocal * 0.42F;

      Vector3f sanctumCamRel = new Vector3f(this.spSanCamX.value, this.spSanCamY.value, this.spSanCamZ.value);
      Vector3f sanFwd = new Vector3f(this.spSanAimX.value - sanctumCamRel.x, this.spSanAimY.value - sanctumCamRel.y, -sanctumCamRel.z);
      if (sanFwd.lengthSquared() < 1.0E-5F) {
         sanFwd.set(0.0F, 0.0F, -1.0F);
      } else {
         sanFwd.normalize();
      }
      Vector3f worldUp = new Vector3f(0.0F, 1.0F, 0.0F);
      Vector3f sanRefUp = Math.abs(sanFwd.dot(worldUp)) > 0.96F ? new Vector3f(0.0F, 0.0F, -1.0F) : worldUp;
      Vector3f sanRight0 = new Vector3f(sanFwd).cross(sanRefUp).normalize();
      Vector3f sanUp0 = new Vector3f(sanRight0).cross(sanFwd).normalize();
      float cSan = Mth.cos(this.spSanRoll.value);
      float sSan = Mth.sin(this.spSanRoll.value);
      Vector3f sanctumRight = new Vector3f(sanRight0).mul(cSan).add(new Vector3f(sanUp0).mul(sSan)).normalize();
      Vector3f sanctumUp = new Vector3f(sanctumRight).cross(sanFwd).normalize();
      float sanctumTanHalfFov = (float)Math.tan(Math.toRadians(Mth.clamp(this.spSanFov.value, 46.0F, 86.0F) * 0.5F));

      Vector3f sanctumAxis = new Vector3f(-0.18F, 0.965F, 0.19F).normalize();

      // ── Act V: 卡冈图雅超级黑洞双镜（5A 广角低仰角双拱凝视 → 5B 贴光子球掠飞 & 极轴双极喷流俯冲） ──
      float bhAwaken = smoothstep(0.0F, 0.18F, s3Local);
      float ringUnlock = smoothstep(0.04F, 0.34F, s3Local);
      float bhDive = smoothstep(0.42F, 0.98F, s3Local);
      float jetSurge = 0.56F + 1.18F * smoothstep(0.28F, 0.88F, s3Local);
      float camDiveBeta = 0.44F * smoothstep(0.44F, 0.96F, s3Local);

      Vector3f bhCamRel = new Vector3f(this.spBhCamX.value, this.spBhCamY.value, this.spBhCamZ.value);
      Vector3f s3Fwd = new Vector3f(
         this.spBhAimX.value - bhCamRel.x,
         this.spBhAimY.value - bhCamRel.y,
         this.spBhAimZ.value - bhCamRel.z
      );
      if (s3Fwd.lengthSquared() < 1.0E-5F) {
         s3Fwd.set(0.0F, 0.0F, -1.0F);
      } else {
         s3Fwd.normalize();
      }
      Vector3f s3RefUp = Math.abs(s3Fwd.dot(worldUp)) > 0.96F ? new Vector3f(0.0F, 0.0F, -1.0F) : worldUp;
      Vector3f s3Right0 = new Vector3f(s3Fwd).cross(s3RefUp).normalize();
      Vector3f s3Up0 = new Vector3f(s3Right0).cross(s3Fwd).normalize();
      float c3 = Mth.cos(this.spS3Roll.value);
      float s3Sin = Mth.sin(this.spS3Roll.value);
      Vector3f s3Right = new Vector3f(s3Right0).mul(c3).add(new Vector3f(s3Up0).mul(s3Sin)).normalize();
      Vector3f s3Up = new Vector3f(s3Right).cross(s3Fwd).normalize();
      float s3TanHalfFov = (float)Math.tan(Math.toRadians(Mth.clamp(this.spS3Fov.value, 46.0F, 96.0F) * 0.5F));

      Vector3f bhAxis = new Vector3f(-0.22F, 0.97F, 0.09F).normalize();
      if (anchor != null && anchor.blackHoleAxis() != null && anchor.blackHoleAxis().lengthSquared() > 0.01F) {
         Vector3f liveAx = new Vector3f(anchor.blackHoleAxis()).normalize();
         bhAxis.lerp(liveAx, 0.50F).normalize();
      }

      return new SpaceEvaluated(
         warpBeta, warpTravelPhase, capturePull,
         s2Right, s2Up, s2Fwd, s2TanHalfFov,
         sanctumCamRel, sanctumAxis, sanctumRight, sanctumUp, sanFwd, sanctumTanHalfFov,
         sanctumLockProg, sanctumTearProg, sanctumLockPulse, sanctumLaserPower,
         sanctumSpinOuter, sanctumSpinMid, sanctumSpinInner, sanctumTiltSpread, sanctumAnchorSpin,
         bhCamRel, bhAxis, 0.46F,
         s3Right, s3Up, s3Fwd, s3TanHalfFov,
         bhAwaken, bhDive, ringUnlock, jetSurge, camDiveBeta
      );
   }

   private static float[] evalS2Target(float s2Local) {
      float peak = (float)Math.sin(Mth.clamp(s2Local, 0.0F, 1.0F) * Math.PI);
      float rollDeg = -13.0F + 28.0F * smoothstep(0.0F, 1.0F, s2Local);
      float fovDeg = 76.0F + 20.0F * peak - 14.0F * smoothstep(0.75F, 1.0F, s2Local);
      return new float[]{rollDeg * ((float)Math.PI / 180.0F), fovDeg};
   }

   /** Act IV 浑天圣殿运镜：由宏伟低仰角侧翼宏景弧形绕飞，锁定瞬间拉近并微俯凝视中央奇点撕裂核。 */
   private static float[] evalSanctumTarget(float sanLocal) {
      float pA = smoothstep(0.0F, 0.58F, sanLocal);
      float pB = smoothstep(0.54F, 1.0F, sanLocal);
      float dist = Mth.lerp(pA, 12.6F, 9.8F) - 3.2F * pB;
      float azim = Mth.lerp(pA, -0.44F, 0.08F) + 0.16F * pB;
      float elev = Mth.lerp(pA, 0.24F, 0.16F) - 0.06F * pB;

      float cosE = Mth.cos(elev);
      float camX = dist * cosE * Mth.sin(azim);
      float camY = dist * Mth.sin(elev);
      float camZ = dist * cosE * Mth.cos(azim);
      float aimX = Mth.lerp(pA, -0.15F, 0.0F);
      float aimY = Mth.lerp(pA, 0.12F, 0.0F);
      float rollDeg = Mth.lerp(pA, -8.5F, 2.8F) - 5.2F * pB;
      float fovDeg = Mth.lerp(pA, 64.0F, 56.0F) + 10.0F * pB * pB;
      return new float[]{camX, camY, camZ, aimX, aimY, rollDeg * ((float)Math.PI / 180.0F), fovDeg};
   }

   /** Act V 卡冈图雅黑洞双镜运镜：5A(0..0.44) 广角低仰角双拱凝视 → 5B(0.44..1.0) 极速贴光子球掠飞(至 3.35 Rs 附近)并沿极轴喷流俯冲。 */
   private static float[] evalS3Target(float s3Local, @Nullable VacuumCollapseFx.CinematicAnchor anchor) {
      float wideP = smoothstep(0.0F, 0.44F, s3Local);
      float flybyP = smoothstep(0.42F, 0.78F, s3Local);
      float diveP = smoothstep(0.74F, 1.0F, s3Local);

      // 距离：12.2 → 9.4 (5A 广角宏伟凝视) → 4.6 (5B 贴光子球近场掠飞) → 3.55 (沿极轴喷流俯冲回场)
      float logDist;
      if (s3Local < 0.44F) {
         logDist = Mth.lerp(wideP, (float)Math.log(12.2), (float)Math.log(9.4));
      } else if (s3Local < 0.78F) {
         logDist = Mth.lerp(flybyP, (float)Math.log(9.4), (float)Math.log(4.55));
      } else {
         logDist = Mth.lerp(diveP, (float)Math.log(4.55), (float)Math.log(3.55));
      }
      float dist = (float)Math.exp(logDist);

      float azim = Mth.lerp(wideP, -0.32F, -0.06F) + 0.28F * flybyP + 0.14F * diveP;
      float elev = Mth.lerp(wideP, 0.060F, 0.095F) + 0.065F * flybyP + 0.14F * diveP;

      float cosE = Mth.cos(elev);
      float camX = dist * cosE * Mth.sin(azim);
      float camY = dist * Mth.sin(elev);
      float camZ = dist * cosE * Mth.cos(azim);

      float aimX = 0.06F * flybyP;
      float aimY = 0.03F + 0.06F * diveP;
      if (anchor != null) {
         float yawBias = Mth.clamp((float)(anchor.blackHoleCenter().x - anchor.groundCenter().x) * 0.004F, -0.10F, 0.10F);
         aimX += yawBias * (0.4F * flybyP + 0.6F * diveP);
      }

      float rollDeg = Mth.lerp(wideP, 9.5F, -4.5F) - 7.5F * flybyP - 6.0F * diveP;
      float fovDeg = Mth.lerp(wideP, 55.0F, 60.0F) + 12.0F * flybyP + 16.0F * diveP * diveP;
      return new float[]{camX, camY, camZ, aimX, aimY, 0.0F, rollDeg * ((float)Math.PI / 180.0F), fovDeg};
   }

   static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
