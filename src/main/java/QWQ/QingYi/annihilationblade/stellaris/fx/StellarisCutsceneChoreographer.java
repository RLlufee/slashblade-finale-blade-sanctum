package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.stellaris.pattern.SevenStarPattern;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 导演过场三幕一镜到底虚拟镜头编舞器（Step 9.2 自 {@link StellarisCutsceneController} 拆出）。
 * <p>
 * 负责维护 S1/S2/S3 全部二阶临界阻尼弹簧组（{@link CritSpring}）、七星星座锚点、三幕目标运镜轨迹求值、
 * 正交摄影机基计算以及每帧不可变 {@link StellarisCutsceneController.FrameSnapshot} 构建。
 */
@OnlyIn(Dist.CLIENT)
final class StellarisCutsceneChoreographer {
   /** 二阶临界阻尼弹簧（ζ = 1 解析精确积分）：任意帧率绝对无条件稳定、零过冲、电影摇臂级丝滑惯性。 */
   private static final class CritSpring {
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

   private final float[] starSitesPacked = new float[14];
   private final float[] ringSiteAngles = new float[7];

   // S1 弹簧组
   private final CritSpring spLogAlt = new CritSpring();
   private final CritSpring spOffX = new CritSpring();
   private final CritSpring spOffZ = new CritSpring();
   private final CritSpring spTgtX = new CritSpring();
   private final CritSpring spTgtY = new CritSpring();
   private final CritSpring spTgtZ = new CritSpring();
   private final CritSpring spRoll = new CritSpring();
   private final CritSpring spFov = new CritSpring();
   private final CritSpring spLetterbox = new CritSpring();

   // S2/S3 弹簧组
   private final CritSpring spS23Fov = new CritSpring();
   private final CritSpring spS23Roll = new CritSpring();
   private final CritSpring spBhCamX = new CritSpring();
   private final CritSpring spBhCamY = new CritSpring();
   private final CritSpring spBhCamZ = new CritSpring();
   private final CritSpring spBhAimX = new CritSpring();
   private final CritSpring spBhAimY = new CritSpring();
   private final CritSpring spBhAimZ = new CritSpring();

   StellarisCutsceneChoreographer(long initialSeed) {
      this.rebuildStarSites(initialSeed);
   }

   float letterboxValue() {
      return Mth.clamp(this.spLetterbox.value, 0.0F, 1.0F);
   }

   /** 根据当前客户端所在维度与玩家头顶天空光照自动推断最贴切的过场维度变体。 */
   static StellarisCutsceneController.EnvVariant detectCurrentEnvironment() {
      Minecraft mc = Minecraft.getInstance();
      ClientLevel level = mc.level;
      if (level == null) {
         return StellarisCutsceneController.EnvVariant.OVERWORLD_OPEN;
      }
      if (level.dimension() == Level.END) {
         return StellarisCutsceneController.EnvVariant.END_VOID;
      }
      if (level.dimension() == Level.NETHER) {
         return StellarisCutsceneController.EnvVariant.NETHER_CAVERN;
      }
      if (mc.player != null && !level.canSeeSky(mc.player.blockPosition().above(2))) {
         return StellarisCutsceneController.EnvVariant.CAVE_ENCLOSED;
      }
      return StellarisCutsceneController.EnvVariant.OVERWORLD_OPEN;
   }

   static StellarisCutsceneController.EnvVariant mapEnvKind(VacuumCollapseFx.EnvironmentKind kind) {
      return switch (kind) {
         case CAVE_ENCLOSED -> StellarisCutsceneController.EnvVariant.CAVE_ENCLOSED;
         case NETHER_CAVERN -> StellarisCutsceneController.EnvVariant.NETHER_CAVERN;
         case END_VOID -> StellarisCutsceneController.EnvVariant.END_VOID;
         default -> StellarisCutsceneController.EnvVariant.OVERWORLD_OPEN;
      };
   }

   /** 依据 SevenStarPattern 确定性星座锚点同步生成 S1 极平面坐标与 S3 天文刻度环 7 枚角位。 */
   void rebuildStarSites(long castSeed) {
      for (int i = 0; i < SevenStarPattern.STAR_COUNT; i++) {
         Vec3 off = SevenStarPattern.starAnchorOffset(castSeed, i, 1.0);
         float sx = Mth.clamp((float)off.x, -1.0F, 1.0F);
         float sz = Mth.clamp((float)off.z, -1.0F, 1.0F);
         this.starSitesPacked[i * 2] = sx;
         this.starSitesPacked[i * 2 + 1] = sz;
         this.ringSiteAngles[i] = (float)Math.atan2(sz, sx);
      }
   }

   void snapAllSprings(
      StellarisCutsceneController.PlayMode mode,
      StellarisCutsceneController.EnvVariant envVariant,
      float totalU
   ) {
      float[] p1 = new float[8];
      evaluateS1TargetPose(mode, envVariant, Mth.clamp(totalU / 0.345F, 0.0F, 1.0F), p1);
      this.spLogAlt.snap(p1[0]);
      this.spOffX.snap(p1[1]);
      this.spOffZ.snap(p1[2]);
      this.spTgtX.snap(p1[3]);
      this.spTgtY.snap(p1[4]);
      this.spTgtZ.snap(p1[5]);
      this.spRoll.snap(p1[6]);
      this.spFov.snap(p1[7]);
      this.spLetterbox.snap(0.0F);

      float[] p23 = new float[8];
      evaluateS23TargetPose(totalU, null, p23);
      this.spBhCamX.snap(p23[0]);
      this.spBhCamY.snap(p23[1]);
      this.spBhCamZ.snap(p23[2]);
      this.spBhAimX.snap(p23[3]);
      this.spBhAimY.snap(p23[4]);
      this.spBhAimZ.snap(p23[5]);
      this.spS23Roll.snap(p23[6]);
      this.spS23Fov.snap(p23[7]);
   }

   void stepAllSprings(
      StellarisCutsceneController.PlayMode mode,
      StellarisCutsceneController.EnvVariant envVariant,
      float totalU,
      float targetLetterbox,
      float dt,
      @Nullable VacuumCollapseFx.CinematicAnchor anchor
   ) {
      float paceScale = mode.slowMotion ? 1.0F : 2.6F;
      float omegaPos = 7.5F * paceScale;
      float omegaAim = 6.4F * paceScale;

      float[] p1 = new float[8];
      evaluateS1TargetPose(mode, envVariant, Mth.clamp(totalU / 0.345F, 0.0F, 1.0F), p1);
      this.spLogAlt.step(p1[0], omegaPos, dt);
      this.spOffX.step(p1[1], omegaPos, dt);
      this.spOffZ.step(p1[2], omegaPos, dt);
      this.spTgtX.step(p1[3], omegaAim, dt);
      this.spTgtY.step(p1[4], omegaAim, dt);
      this.spTgtZ.step(p1[5], omegaAim, dt);
      this.spRoll.step(p1[6], 5.6F * paceScale, dt);
      this.spFov.step(p1[7], 6.4F * paceScale, dt);
      this.spLetterbox.step(targetLetterbox, 12.5F, dt);

      float[] p23 = new float[8];
      evaluateS23TargetPose(totalU, anchor, p23);
      this.spBhCamX.step(p23[0], omegaPos, dt);
      this.spBhCamY.step(p23[1], omegaPos, dt);
      this.spBhCamZ.step(p23[2], omegaPos, dt);
      this.spBhAimX.step(p23[3], omegaAim, dt);
      this.spBhAimY.step(p23[4], omegaAim, dt);
      this.spBhAimZ.step(p23[5], omegaAim, dt);
      this.spS23Roll.step(p23[6], 5.8F * paceScale, dt);
      this.spS23Fov.step(p23[7], 7.0F * paceScale, dt);
   }

   /** 评估 S1 目标运镜姿态（含尾段 0.76~1.00 曲率拉弓抬头望向深空银河核球）。 */
   private static void evaluateS1TargetPose(
      StellarisCutsceneController.PlayMode mode,
      StellarisCutsceneController.EnvVariant envVariant,
      float s1U,
      float[] out
   ) {
      float altLog;
      float offX;
      float offZ;
      float tgtX;
      float tgtY;
      float tgtZ;
      float rollDeg;
      float fovDeg;

      if (s1U < 0.26F) {
         float k = smoothstep(0.0F, 0.26F, s1U);
         altLog = Mth.lerp(k, (float)Math.log(3.6), (float)Math.log(26.0));
         offX = Mth.lerp(k, -8.5F, -24.0F);
         offZ = Mth.lerp(k, 24.0F, 54.0F);
         tgtX = Mth.lerp(k, 0.0F, 10.0F);
         tgtY = Mth.lerp(k, 11.0F, 28.0F);
         tgtZ = Mth.lerp(k, 0.0F, -12.0F);
         rollDeg = Mth.lerp(k, -1.5F, -5.8F);
         fovDeg = Mth.lerp(k, 74.0F, 70.0F);
      } else if (s1U < 0.60F) {
         float k = smoothstep(0.26F, 0.60F, s1U);
         altLog = Mth.lerp(k, (float)Math.log(26.0), (float)Math.log(460.0));
         offX = Mth.lerp(k, -24.0F, -280.0F);
         offZ = Mth.lerp(k, 54.0F, 640.0F);
         tgtX = Mth.lerp(k, 10.0F, 140.0F);
         tgtY = Mth.lerp(k, 28.0F, -95.0F);
         tgtZ = Mth.lerp(k, -12.0F, -130.0F);
         rollDeg = Mth.lerp(k, -5.8F, -7.6F);
         fovDeg = Mth.lerp(k, 70.0F, 60.0F);
      } else if (s1U < 0.84F || !mode.fullTriAct) {
         float k = smoothstep(0.60F, mode.fullTriAct ? 0.84F : 1.0F, s1U);
         float endBoost = (envVariant == StellarisCutsceneController.EnvVariant.END_VOID) ? 1.24F : 1.0F;
         altLog = Mth.lerp(k, (float)Math.log(460.0), (float)Math.log(2450.0 * endBoost));
         offX = Mth.lerp(k, -280.0F, -1080.0F * endBoost);
         offZ = Mth.lerp(k, 640.0F, 2450.0F * endBoost);
         tgtX = Mth.lerp(k, 140.0F, 240.0F);
         tgtY = Mth.lerp(k, -95.0F, -520.0F);
         tgtZ = Mth.lerp(k, -130.0F, -280.0F);
         rollDeg = Mth.lerp(k, -7.6F, -4.0F);
         fovDeg = Mth.lerp(k, 60.0F, envVariant == StellarisCutsceneController.EnvVariant.END_VOID ? 62.0F : 56.0F);
      } else {
         float k = smoothstep(0.84F, 1.0F, s1U);
         float endBoost = (envVariant == StellarisCutsceneController.EnvVariant.END_VOID) ? 1.24F : 1.0F;
         altLog = Mth.lerp(k, (float)Math.log(2450.0 * endBoost), (float)Math.log(3200.0 * endBoost));
         offX = Mth.lerp(k, -1080.0F * endBoost, -1320.0F * endBoost);
         offZ = Mth.lerp(k, 2450.0F * endBoost, 2860.0F * endBoost);
         tgtX = Mth.lerp(k, 240.0F, 920.0F);
         tgtY = Mth.lerp(k, -520.0F, 1850.0F);
         tgtZ = Mth.lerp(k, -280.0F, -2400.0F);
         rollDeg = Mth.lerp(k, -4.0F, -12.5F);
         fovDeg = Mth.lerp(k, envVariant == StellarisCutsceneController.EnvVariant.END_VOID ? 62.0F : 56.0F, 82.0F);
      }

      out[0] = altLog;
      out[1] = offX;
      out[2] = offZ;
      out[3] = tgtX;
      out[4] = tgtY;
      out[5] = tgtZ;
      out[6] = rollDeg * ((float)Math.PI / 180.0F);
      out[7] = fovDeg;
   }

   /** 评估 S2/S3 目标运镜姿态（S2 极广角滚转穿行 → S3 银河高轨苏醒 → 沿北极双极喷流极速俯冲）。 */
   private static void evaluateS23TargetPose(
      float totalU,
      @Nullable VacuumCollapseFx.CinematicAnchor anchor,
      float[] out
   ) {
      float s2Local = Mth.clamp((totalU - 0.333333F) / 0.333333F, 0.0F, 1.0F);
      float s3Local = Mth.clamp((totalU - 0.666667F) / 0.333333F, 0.0F, 1.0F);

      float camX;
      float camY;
      float camZ;
      float aimX;
      float aimY;
      float aimZ;
      float rollDeg;
      float fovDeg;

      if (totalU < 0.667F) {
         float peak = (float)Math.sin(Mth.clamp(s2Local, 0.0F, 1.0F) * Math.PI);
         fovDeg = 76.0F + 20.0F * peak - 14.0F * smoothstep(0.75F, 1.0F, s2Local);
         rollDeg = -12.0F + 26.0F * smoothstep(0.0F, 1.0F, s2Local);
         camX = -3.2F;
         camY = 3.5F;
         camZ = 13.2F;
         aimX = 0.0F;
         aimY = 0.12F;
         aimZ = 0.0F;
      } else {
         float diveA = smoothstep(0.0F, 0.48F, s3Local);
         float diveB = smoothstep(0.42F, 1.0F, s3Local);
         float dist = (float)Math.exp(Mth.lerp(diveA * 0.42F + diveB * 0.58F, Math.log(11.8), Math.log(4.55)));
         float azim = Mth.lerp(diveA, -0.28F, -0.04F) + 0.22F * diveB;
         float elev = Mth.lerp(diveA, 0.065F, 0.115F) + 0.11F * diveB;

         float cosE = Mth.cos(elev);
         camX = dist * cosE * Mth.sin(azim);
         camY = dist * Mth.sin(elev);
         camZ = dist * cosE * Mth.cos(azim);

         float anchorShiftX = 0.06F * diveB;
         float anchorShiftY = 0.03F + 0.05F * diveB;
         if (anchor != null) {
            float yawBias = Mth.clamp((float)(anchor.blackHoleCenter().x - anchor.groundCenter().x) * 0.004F, -0.10F, 0.10F);
            anchorShiftX += yawBias * diveB;
         }
         aimX = anchorShiftX;
         aimY = anchorShiftY;
         aimZ = 0.0F;
         rollDeg = Mth.lerp(diveA, 11.0F, -6.5F) + Mth.lerp(diveB, 0.0F, -12.5F);
         fovDeg = Mth.lerp(diveA, 56.0F, 62.0F) + 22.0F * diveB * diveB;
      }

      out[0] = camX;
      out[1] = camY;
      out[2] = camZ;
      out[3] = aimX;
      out[4] = aimY;
      out[5] = aimZ;
      out[6] = rollDeg * ((float)Math.PI / 180.0F);
      out[7] = fovDeg;
   }

   StellarisCutsceneController.FrameSnapshot buildSnapshot(
      StellarisCutsceneController.PlayMode mode,
      StellarisCutsceneController.EnvVariant envVariant,
      float seed01,
      float elapsedSec,
      float totalU,
      float opacity,
      float letterbox,
      @Nullable VacuumCollapseFx.CinematicAnchor anchor
   ) {
      float s1Progress = Mth.clamp(totalU / 0.345F, 0.0F, 1.0F);
      float s1Weight;
      float s2s3Weight;
      float s2Weight;
      float s3Weight;

      if (mode == StellarisCutsceneController.PlayMode.DEBUG_S1_SLOW || mode == StellarisCutsceneController.PlayMode.DEBUG_S1_FAST) {
         s1Weight = 1.0F;
         s2s3Weight = 0.0F;
         s2Weight = 0.0F;
         s3Weight = 0.0F;
      } else if (mode == StellarisCutsceneController.PlayMode.DEBUG_S2_SLOW) {
         s1Weight = 0.0F;
         s2s3Weight = 1.0F;
         s2Weight = 1.0F;
         s3Weight = 0.0F;
      } else if (mode == StellarisCutsceneController.PlayMode.DEBUG_S3_SLOW) {
         s1Weight = 0.0F;
         s2s3Weight = 1.0F;
         s2Weight = 0.0F;
         s3Weight = 1.0F;
      } else {
         s1Weight = 1.0F - smoothstep(0.310F, 0.356F, totalU);
         s2s3Weight = smoothstep(0.308F, 0.346F, totalU);
         s2Weight = smoothstep(0.308F, 0.340F, totalU) * (1.0F - smoothstep(0.646F, 0.690F, totalU));
         s3Weight = smoothstep(0.646F, 0.688F, totalU);
      }

      StellarisCutsceneController.ActPhase actPhase;
      if (s2s3Weight <= 0.01F) {
         actPhase = StellarisCutsceneController.ActPhase.S1_ASCENT;
      } else if (s1Weight > 0.01F) {
         actPhase = StellarisCutsceneController.ActPhase.S1_S2_LEAP;
      } else if (s3Weight < 0.50F) {
         actPhase = StellarisCutsceneController.ActPhase.S2_HYPERLEAP;
      } else {
         actPhase = StellarisCutsceneController.ActPhase.S3_BH_DESCENT;
      }

      // S1 球面正交基
      float localY = (float)Math.exp(this.spLogAlt.value);
      float localX = this.spOffX.value;
      float localZ = this.spOffZ.value;
      float roX = localX;
      float roY = StellarisCutsceneController.PLANET_RADIUS_KM + localY;
      float roZ = localZ;
      float rCam = (float)Math.sqrt((double)roX * roX + (double)roY * roY + (double)roZ * roZ);
      float radialAltKm = Math.max(0.15F, rCam - StellarisCutsceneController.PLANET_RADIUS_KM);

      Vector3f localUp = new Vector3f(roX / rCam, roY / rCam, roZ / rCam);
      Vector3f fwd1 = new Vector3f(this.spTgtX.value - localX, this.spTgtY.value - localY, this.spTgtZ.value - localZ);
      if (fwd1.lengthSquared() < 1.0E-5F) {
         fwd1.set(0.0F, 0.0F, -1.0F);
      } else {
         fwd1.normalize();
      }
      Vector3f refUp1 = Math.abs(fwd1.dot(localUp)) > 0.96F ? new Vector3f(0.0F, 0.0F, -1.0F) : localUp;
      Vector3f right1 = new Vector3f(fwd1).cross(refUp1).normalize();
      Vector3f up1 = new Vector3f(right1).cross(fwd1).normalize();
      float cosR1 = Mth.cos(this.spRoll.value);
      float sinR1 = Mth.sin(this.spRoll.value);
      Vector3f rolledRight1 = new Vector3f(right1).mul(cosR1).add(new Vector3f(up1).mul(sinR1)).normalize();
      Vector3f rolledUp1 = new Vector3f(rolledRight1).cross(fwd1).normalize();

      Vector3f sunDir = new Vector3f(0.76F, -0.22F, -0.61F).normalize();
      float sunIntensity = switch (envVariant) {
         case NETHER_CAVERN -> 15.5F;
         case END_VOID -> 14.0F;
         default -> 18.5F;
      };

      float breakDist = (radialAltKm - 13.5F) / 4.2F;
      float cloudBreakBurst = (envVariant == StellarisCutsceneController.EnvVariant.END_VOID)
         ? 0.0F
         : (float)Math.exp(-breakDist * breakDist) * (1.0F - smoothstep(0.42F, 0.58F, s1Progress));
      float pillarSurge = 0.55F + 0.45F * smoothstep(0.08F, 0.85F, s1Progress);
      float speedNorm = smoothstep(0.04F, 0.22F, s1Progress) * (1.0F - smoothstep(0.55F, 0.88F, s1Progress));
      float warpPull = mode.fullTriAct ? smoothstep(0.255F, 0.340F, totalU) : 0.0F;

      float fov1 = Mth.clamp(this.spFov.value, 42.0F, 92.0F);
      float tanHalfFov1 = (float)Math.tan(Math.toRadians(fov1 * 0.5F));

      // S2/S3 虚拟相机与物理参数
      float s2Local = Mth.clamp((totalU - 0.333333F) / 0.333333F, 0.0F, 1.0F);
      float s3Local = Mth.clamp((totalU - 0.666667F) / 0.333333F, 0.0F, 1.0F);

      float warpBeta = Mth.clamp(
         0.20F + 0.74F * (float)Math.sin(Mth.clamp(s2Local * 1.08F, 0.0F, 1.0F) * Math.PI * 0.82F)
            * (1.0F - 0.52F * smoothstep(0.80F, 1.0F, s2Local)),
         0.12F, 0.94F
      );
      float warpTravelPhase = s2Local * (mode.slowMotion ? 16.0F : 10.5F);
      float capturePull = mode == StellarisCutsceneController.PlayMode.DEBUG_S2_SLOW
         ? smoothstep(0.76F, 1.0F, s2Local) * 0.85F
         : smoothstep(0.585F, 0.680F, totalU);

      float bhAwaken = smoothstep(0.0F, 0.24F, s3Local);
      float ringUnlock = smoothstep(0.04F, 0.40F, s3Local);
      float bhDive = smoothstep(0.20F, 0.98F, s3Local);
      float jetSurge = 0.52F + 1.10F * smoothstep(0.14F, 0.86F, s3Local);
      float camDiveBeta = 0.42F * smoothstep(0.32F, 0.96F, s3Local);

      Vector3f bhCamRel = new Vector3f(this.spBhCamX.value, this.spBhCamY.value, this.spBhCamZ.value);
      Vector3f fwd23 = new Vector3f(
         this.spBhAimX.value - bhCamRel.x,
         this.spBhAimY.value - bhCamRel.y,
         this.spBhAimZ.value - bhCamRel.z
      );
      if (fwd23.lengthSquared() < 1.0E-5F) {
         fwd23.set(0.0F, 0.0F, -1.0F);
      } else {
         fwd23.normalize();
      }
      Vector3f worldUp = new Vector3f(0.0F, 1.0F, 0.0F);
      Vector3f refUp23 = Math.abs(fwd23.dot(worldUp)) > 0.96F ? new Vector3f(0.0F, 0.0F, -1.0F) : worldUp;
      Vector3f right23 = new Vector3f(fwd23).cross(refUp23).normalize();
      Vector3f up23 = new Vector3f(right23).cross(fwd23).normalize();
      float cosR23 = Mth.cos(this.spS23Roll.value);
      float sinR23 = Mth.sin(this.spS23Roll.value);
      Vector3f rolledRight23 = new Vector3f(right23).mul(cosR23).add(new Vector3f(up23).mul(sinR23)).normalize();
      Vector3f rolledUp23 = new Vector3f(rolledRight23).cross(fwd23).normalize();

      float fov23 = Mth.clamp(this.spS23Fov.value, 46.0F, 98.0F);
      float tanHalfFov23 = (float)Math.tan(Math.toRadians(fov23 * 0.5F));

      Vector3f bhAxis = new Vector3f(-0.22F, 0.97F, 0.09F).normalize();
      if (anchor != null && anchor.blackHoleAxis() != null && anchor.blackHoleAxis().lengthSquared() > 0.01F) {
         Vector3f liveAx = new Vector3f(anchor.blackHoleAxis()).normalize();
         bhAxis.lerp(liveAx, 0.50F).normalize();
      }
      float ringTiltRad = 0.48F;

      float ignPulse = (mode.fullTriAct) ? (float)Math.exp(-Math.pow((totalU - 0.335F) / 0.032F, 2.0)) : 0.0F;
      float exitPulse = (mode == StellarisCutsceneController.PlayMode.LIVE_SA
         || mode == StellarisCutsceneController.PlayMode.DEBUG_FULL_FAST
         || mode == StellarisCutsceneController.PlayMode.DEBUG_FULL_SLOW)
         ? smoothstep(0.86F, 0.97F, totalU) * (1.0F - smoothstep(0.975F, 1.0F, totalU))
         : smoothstep(0.85F, 0.98F, s3Local) * 0.45F;

      float handoffZoomBlur = Mth.clamp(
         ignPulse * 0.30F
            + s2Weight * warpBeta * 0.22F
            + s3Weight * bhDive * bhDive * 0.22F
            + exitPulse * 0.28F,
         0.0F, 0.54F
      );
      float handoffAberration = Mth.clamp(
         ignPulse * 0.32F
            + s2Weight * warpBeta * 0.22F
            + s3Weight * bhDive * 0.20F,
         0.0F, 0.46F
      );
      float handoffDarkVeil = (mode == StellarisCutsceneController.PlayMode.LIVE_SA)
         ? Mth.clamp(exitPulse * 0.62F, 0.0F, 0.62F)
         : 0.0F;
      float handoffFlash = Mth.clamp(exitPulse * 0.68F, 0.0F, 0.72F);

      return new StellarisCutsceneController.FrameSnapshot(
         true,
         mode,
         actPhase,
         envVariant,
         totalU,
         s1Progress,
         s1Weight,
         s2s3Weight,
         s2Weight,
         s3Weight,
         opacity,
         letterbox,
         cloudBreakBurst,
         pillarSurge,
         speedNorm,
         warpPull,
         warpBeta,
         warpTravelPhase,
         capturePull,
         bhAwaken,
         bhDive,
         ringUnlock,
         jetSurge,
         camDiveBeta,
         handoffFlash,
         handoffDarkVeil,
         handoffZoomBlur,
         handoffAberration,
         localX,
         localY,
         localZ,
         radialAltKm,
         tanHalfFov1,
         fov1,
         rolledRight1,
         rolledUp1,
         fwd1,
         rolledRight23,
         rolledUp23,
         fwd23,
         tanHalfFov23,
         bhCamRel,
         bhAxis,
         ringTiltRad,
         sunDir,
         sunIntensity,
         seed01,
         elapsedSec,
         this.starSitesPacked.clone(),
         this.ringSiteAngles.clone()
      );
   }

   static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
