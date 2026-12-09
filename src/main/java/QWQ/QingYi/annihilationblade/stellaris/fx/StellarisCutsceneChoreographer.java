package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.stellaris.pattern.SevenStarPattern;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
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
 * Step 10.0：12.0s 终极五幕硬切电影导演过场总编导器。
 * <p>
 * 负责维度环境变体识别、SevenStarPattern 星座锚点同步、Act II (S1) 轨道弹簧运镜、四幕深空硬切时间窗调度、
 * 实时 3D→2D 屏幕坐标反投影（精确驱动穿隙体积光光源 UV 与动态战术天文 HUD 锁定框）以及关键拍点 12fps 日式冲击帧/水墨转场编排。
 */
@OnlyIn(Dist.CLIENT)
final class StellarisCutsceneChoreographer {
   // 四幕深空在 spaceU ∈ [0.0, 1.0] 中的时间窗边界（对应实战 44~360t = 15.80s 深空总窗）
   static final float SPACE_S1_END = 0.118F;       // Act II S1 破云七星与星球假真空泡：0.000 ~ 0.118 (~1.86s)
   static final float SPACE_S2_END = 0.612F;       // Act III S2 五大真实深空奇观特写巡礼：0.118 ~ 0.612 (~7.80s，每站 ~1.40s)
   static final float SPACE_SANCTUM_END = 0.802F;  // Act IV 超高精 SDF 浑天仪大圣殿 3 机位硬切 + 内爆冲击帧：0.612 ~ 0.802 (~3.00s)
   // Act V 卡冈图雅黑洞 3 拍 (5A 宏景 / 5B 贴光子球掠飞 / 5C 12fps 水墨冲云回场)：0.802 ~ 1.000 (~3.14s)

   private final float[] starSitesPacked = new float[14];
   private final float[] ringSiteAngles = new float[7];

   // Act II (S1) 弹簧组 + Letterbox 弹簧
   private final StellarisCutsceneSpaceChoreographer.CritSpring spLogAlt = new StellarisCutsceneSpaceChoreographer.CritSpring();
   private final StellarisCutsceneSpaceChoreographer.CritSpring spOffX = new StellarisCutsceneSpaceChoreographer.CritSpring();
   private final StellarisCutsceneSpaceChoreographer.CritSpring spOffZ = new StellarisCutsceneSpaceChoreographer.CritSpring();
   private final StellarisCutsceneSpaceChoreographer.CritSpring spTgtX = new StellarisCutsceneSpaceChoreographer.CritSpring();
   private final StellarisCutsceneSpaceChoreographer.CritSpring spTgtY = new StellarisCutsceneSpaceChoreographer.CritSpring();
   private final StellarisCutsceneSpaceChoreographer.CritSpring spTgtZ = new StellarisCutsceneSpaceChoreographer.CritSpring();
   private final StellarisCutsceneSpaceChoreographer.CritSpring spRoll = new StellarisCutsceneSpaceChoreographer.CritSpring();
   private final StellarisCutsceneSpaceChoreographer.CritSpring spFov = new StellarisCutsceneSpaceChoreographer.CritSpring();
   private final StellarisCutsceneSpaceChoreographer.CritSpring spLetterbox = new StellarisCutsceneSpaceChoreographer.CritSpring();

   private final StellarisCutsceneSpaceChoreographer spaceChoreographer = new StellarisCutsceneSpaceChoreographer();

   StellarisCutsceneChoreographer(long initialSeed) {
      this.rebuildStarSites(initialSeed);
   }

   float letterboxValue() {
      return Mth.clamp(this.spLetterbox.value, 0.0F, 1.0F);
   }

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
      float seed01,
      float spaceU
   ) {
      float s1U = computeS1Local(mode, spaceU);
      float[] p1 = new float[8];
      evaluateS1TargetPose(mode, envVariant, s1U, p1);
      this.spLogAlt.snap(p1[0]);
      this.spOffX.snap(p1[1]);
      this.spOffZ.snap(p1[2]);
      this.spTgtX.snap(p1[3]);
      this.spTgtY.snap(p1[4]);
      this.spTgtZ.snap(p1[5]);
      this.spRoll.snap(p1[6]);
      this.spFov.snap(p1[7]);
      this.spLetterbox.snap(0.0F);

      this.spaceChoreographer.snapAll(
         computeS2Local(mode, spaceU),
         computeSanctumLocal(mode, spaceU),
         computeS3Local(mode, spaceU),
         seed01
      );
   }

   void stepAllSprings(
      StellarisCutsceneController.PlayMode mode,
      StellarisCutsceneController.EnvVariant envVariant,
      float seed01,
      float spaceU,
      float targetLetterbox,
      float dt,
      @Nullable VacuumCollapseFx.CinematicAnchor anchor
   ) {
      float paceScale = mode.slowMotion ? 1.15F : 1.75F;
      float omegaPos = 7.4F * paceScale;
      float omegaAim = 6.5F * paceScale;

      float s1U = computeS1Local(mode, spaceU);
      float[] p1 = new float[8];
      evaluateS1TargetPose(mode, envVariant, s1U, p1);
      this.spLogAlt.step(p1[0], omegaPos, dt);
      this.spOffX.step(p1[1], omegaPos, dt);
      this.spOffZ.step(p1[2], omegaPos, dt);
      this.spTgtX.step(p1[3], omegaAim, dt);
      this.spTgtY.step(p1[4], omegaAim, dt);
      this.spTgtZ.step(p1[5], omegaAim, dt);
      this.spRoll.step(p1[6], 5.6F * paceScale, dt);
      this.spFov.step(p1[7], 6.5F * paceScale, dt);
      this.spLetterbox.step(targetLetterbox, 12.5F, dt);

      this.spaceChoreographer.stepAll(
         computeS2Local(mode, spaceU),
         computeSanctumLocal(mode, spaceU),
         computeS3Local(mode, spaceU),
         seed01,
         mode.slowMotion,
         dt,
         anchor
      );
   }

   private static float computeS1Local(StellarisCutsceneController.PlayMode mode, float spaceU) {
      if (mode == StellarisCutsceneController.PlayMode.DEBUG_S1_SLOW) {
         return Mth.clamp(spaceU, 0.0F, 1.0F);
      }
      return Mth.clamp(spaceU / SPACE_S1_END, 0.0F, 1.0F);
   }

   private static float computeS2Local(StellarisCutsceneController.PlayMode mode, float spaceU) {
      if (mode == StellarisCutsceneController.PlayMode.DEBUG_S2_SLOW) {
         return Mth.clamp(spaceU, 0.0F, 1.0F);
      }
      float s2Start = SPACE_S1_END - 0.008F;
      return Mth.clamp((spaceU - s2Start) / (SPACE_S2_END - s2Start), 0.0F, 1.0F);
   }

   private static float computeSanctumLocal(StellarisCutsceneController.PlayMode mode, float spaceU) {
      if (mode == StellarisCutsceneController.PlayMode.DEBUG_SANCTUM_SLOW) {
         return Mth.clamp(spaceU, 0.0F, 1.0F);
      }
      float sanStart = SPACE_S2_END - 0.004F;
      return Mth.clamp((spaceU - sanStart) / (SPACE_SANCTUM_END - sanStart), 0.0F, 1.0F);
   }

   private static float computeS3Local(StellarisCutsceneController.PlayMode mode, float spaceU) {
      if (mode == StellarisCutsceneController.PlayMode.DEBUG_S3_SLOW) {
         return Mth.clamp(spaceU, 0.0F, 1.0F);
      }
      float s3Start = SPACE_SANCTUM_END - 0.004F;
      return Mth.clamp((spaceU - s3Start) / (1.0F - s3Start), 0.0F, 1.0F);
   }

   private static void evaluateS1TargetPose(
      StellarisCutsceneController.PlayMode mode,
      StellarisCutsceneController.EnvVariant envVariant,
      float s1U,
      float[] out
   ) {
      float altLog, offX, offZ, tgtX, tgtY, tgtZ, rollDeg, fovDeg;

      if (s1U < 0.24F) {
         float k = smoothstep(0.0F, 0.24F, s1U);
         altLog = Mth.lerp(k, (float)Math.log(3.6), (float)Math.log(28.0));
         offX = Mth.lerp(k, -8.5F, -26.0F);
         offZ = Mth.lerp(k, 24.0F, 58.0F);
         tgtX = Mth.lerp(k, 0.0F, 12.0F);
         tgtY = Mth.lerp(k, 11.0F, 26.0F);
         tgtZ = Mth.lerp(k, 0.0F, -14.0F);
         rollDeg = Mth.lerp(k, -2.0F, -5.8F);
         fovDeg = Mth.lerp(k, 74.0F, 68.0F);
      } else if (s1U < 0.58F) {
         float k = smoothstep(0.24F, 0.58F, s1U);
         altLog = Mth.lerp(k, (float)Math.log(28.0), (float)Math.log(520.0));
         offX = Mth.lerp(k, -26.0F, -310.0F);
         offZ = Mth.lerp(k, 58.0F, 720.0F);
         tgtX = Mth.lerp(k, 12.0F, 150.0F);
         tgtY = Mth.lerp(k, 26.0F, -110.0F);
         tgtZ = Mth.lerp(k, -14.0F, -140.0F);
         rollDeg = Mth.lerp(k, -5.8F, -7.4F);
         fovDeg = Mth.lerp(k, 68.0F, 58.0F);
      } else if (s1U < 0.86F || !mode.fullMultiAct) {
         float k = smoothstep(0.58F, mode.fullMultiAct ? 0.86F : 1.0F, s1U);
         float endBoost = (envVariant == StellarisCutsceneController.EnvVariant.END_VOID) ? 1.24F : 1.0F;
         altLog = Mth.lerp(k, (float)Math.log(520.0), (float)Math.log(2550.0 * endBoost));
         offX = Mth.lerp(k, -310.0F, -1120.0F * endBoost);
         offZ = Mth.lerp(k, 720.0F, 2550.0F * endBoost);
         tgtX = Mth.lerp(k, 150.0F, 240.0F);
         tgtY = Mth.lerp(k, -110.0F, -540.0F);
         tgtZ = Mth.lerp(k, -140.0F, -280.0F);
         rollDeg = Mth.lerp(k, -7.4F, -3.8F);
         fovDeg = Mth.lerp(k, 58.0F, envVariant == StellarisCutsceneController.EnvVariant.END_VOID ? 62.0F : 56.0F);
      } else {
         float k = smoothstep(0.86F, 1.0F, s1U);
         float endBoost = (envVariant == StellarisCutsceneController.EnvVariant.END_VOID) ? 1.24F : 1.0F;
         altLog = Mth.lerp(k, (float)Math.log(2550.0 * endBoost), (float)Math.log(3250.0 * endBoost));
         offX = Mth.lerp(k, -1120.0F * endBoost, -1350.0F * endBoost);
         offZ = Mth.lerp(k, 2550.0F * endBoost, 2900.0F * endBoost);
         tgtX = Mth.lerp(k, 240.0F, 920.0F);
         tgtY = Mth.lerp(k, -540.0F, 1850.0F);
         tgtZ = Mth.lerp(k, -280.0F, -2400.0F);
         rollDeg = Mth.lerp(k, -3.8F, -12.5F);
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

   StellarisCutsceneController.FrameSnapshot buildSnapshot(
      StellarisCutsceneController.PlayMode mode,
      StellarisCutsceneController.EnvVariant envVariant,
      float seed01,
      float elapsedSec,
      float totalDurationSec,
      float totalU,
      float spaceU,
      float spaceOpacity,
      float letterbox,
      StellarisDirectorCamera.Stage directorStage,
      @Nullable VacuumCollapseFx.CinematicAnchor anchor
   ) {
      float s1Progress = computeS1Local(mode, spaceU);
      float s2Local = computeS2Local(mode, spaceU);
      float sanLocal = computeSanctumLocal(mode, spaceU);
      float s3Local = computeS3Local(mode, spaceU);

      float s1Weight, s2Weight, sanctumWeight, s3Weight;

      if (mode == StellarisCutsceneController.PlayMode.DEBUG_STAGE_ONLY) {
         s1Weight = 0.0F; s2Weight = 0.0F; sanctumWeight = 0.0F; s3Weight = 0.0F;
      } else if (mode == StellarisCutsceneController.PlayMode.DEBUG_S1_SLOW) {
         s1Weight = 1.0F; s2Weight = 0.0F; sanctumWeight = 0.0F; s3Weight = 0.0F;
      } else if (mode == StellarisCutsceneController.PlayMode.DEBUG_S2_SLOW) {
         s1Weight = 0.0F; s2Weight = 1.0F; sanctumWeight = 0.0F; s3Weight = 0.0F;
      } else if (mode == StellarisCutsceneController.PlayMode.DEBUG_SANCTUM_SLOW) {
         s1Weight = 0.0F; s2Weight = 0.0F; sanctumWeight = 1.0F; s3Weight = 0.0F;
      } else if (mode == StellarisCutsceneController.PlayMode.DEBUG_S3_SLOW) {
         s1Weight = 0.0F; s2Weight = 0.0F; sanctumWeight = 0.0F; s3Weight = 1.0F;
      } else {
         // 利落硬切权重：S1→S2 极短 0.13s 拉伸切入；S2→Sanctum 与 Sanctum→S3 几乎瞬切（告别糊成一团的慢叠化！）
         float s1Cut = SPACE_S1_END - 0.008F;
         float s2Cut = SPACE_S2_END - 0.004F;
         float sanCut = SPACE_SANCTUM_END - 0.004F;
         s1Weight = 1.0F - smoothstep(s1Cut, SPACE_S1_END, spaceU);
         s2Weight = smoothstep(s1Cut, SPACE_S1_END, spaceU) * (1.0F - smoothstep(s2Cut, SPACE_S2_END, spaceU));
         sanctumWeight = smoothstep(s2Cut, SPACE_S2_END, spaceU) * (1.0F - smoothstep(sanCut, SPACE_SANCTUM_END, spaceU));
         s3Weight = smoothstep(sanCut, SPACE_SANCTUM_END, spaceU);
      }

      StellarisCutsceneController.ActPhase actPhase;
      if (spaceOpacity <= 0.12F && directorStage == StellarisDirectorCamera.Stage.SHOT0_CLOSEUP) {
         actPhase = StellarisCutsceneController.ActPhase.REAL_CLOSEUP;
      } else if (spaceOpacity <= 0.45F && (directorStage == StellarisDirectorCamera.Stage.SHOT1A_OVERLOOK
         || directorStage == StellarisDirectorCamera.Stage.SHOT1B_ASCENT)) {
         actPhase = StellarisCutsceneController.ActPhase.REAL_ASCENT;
      } else if (s1Weight >= s2Weight && s1Weight >= sanctumWeight && s1Weight >= s3Weight) {
         actPhase = StellarisCutsceneController.ActPhase.S1_PLANET_IGNITE;
      } else if (s2Weight >= sanctumWeight && s2Weight >= s3Weight) {
         actPhase = StellarisCutsceneController.ActPhase.S2_GALAXY_WARP;
      } else if (sanctumWeight >= s3Weight) {
         actPhase = StellarisCutsceneController.ActPhase.S3_ARMILLARY_SANCTUM;
      } else {
         actPhase = StellarisCutsceneController.ActPhase.S4_BLACKHOLE_DIVE;
      }

      // ── Act II (S1) 球面正交基 ──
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
      float warpPull = mode.fullMultiAct ? smoothstep(SPACE_S1_END - 0.028F, SPACE_S1_END, spaceU) : 0.0F;

      float fov1 = Mth.clamp(this.spFov.value, 42.0F, 92.0F);
      float tanHalfFov1 = (float)Math.tan(Math.toRadians(fov1 * 0.5F));

      // ── Act III / IV / V 深空后三幕参数求值 ──
      StellarisCutsceneSpaceChoreographer.SpaceEvaluated sp = this.spaceChoreographer.evaluate(
         s2Local, sanLocal, s3Local, seed01, mode.slowMotion,
         mode == StellarisCutsceneController.PlayMode.DEBUG_S2_SLOW,
         anchor
      );

      // 当前窗口纵横比，用于 3D→2D 体积光中心与 HUD 目标锁定框反投影
      float aspect = currentScreenAspect();

      // ── 电影级硬切冲量、径向模糊与边缘色散（特写骤刹期间 beta<0.18 严格归零，确保 4K 天体纤毫毕现！） ──
      float ignPulse = mode.fullMultiAct ? gaussPulse(spaceU, SPACE_S1_END - 0.004F, 0.012F) : 0.0F;
      float sanctumCutPulse = mode.fullMultiAct ? gaussPulse(spaceU, SPACE_S2_END - 0.002F, 0.010F) : 0.0F;
      float bhCutPulse = mode.fullMultiAct ? gaussPulse(spaceU, SPACE_SANCTUM_END - 0.002F, 0.010F) : 0.0F;
      float exitPulse = mode.fullMultiAct
         ? smoothstep(0.945F, 0.990F, spaceU) * (1.0F - smoothstep(0.992F, 1.0F, spaceU))
         : smoothstep(0.88F, 0.98F, s3Local) * 0.45F;

      float s2SprintDrive = smoothstep(0.20F, 0.85F, sp.warpBeta());
      float handoffZoomBlur = Mth.clamp(
         ignPulse * 0.26F
            + sanctumCutPulse * 0.18F
            + bhCutPulse * 0.22F
            + s2Weight * s2SprintDrive * 0.18F
            + sanctumWeight * (sp.sanctumLockPulse() * 0.16F + sp.sanctumImplosion() * 0.20F)
            + s3Weight * sp.bhDive() * sp.bhDive() * 0.22F
            + exitPulse * 0.28F,
         0.0F, 0.48F
      );
      float handoffAberration = Mth.clamp(
         ignPulse * 0.26F
            + sanctumCutPulse * 0.18F
            + s2Weight * s2SprintDrive * 0.18F
            + sanctumWeight * (sp.sanctumLockPulse() * 0.22F + sp.sanctumImplosion() * 0.24F)
            + s3Weight * sp.bhDive() * 0.18F,
         0.0F, 0.44F
      );
      float handoffDarkVeil = (mode == StellarisCutsceneController.PlayMode.LIVE_SA || mode == StellarisCutsceneController.PlayMode.LIVE_SPACE_ONLY)
         ? Mth.clamp(exitPulse * 0.52F, 0.0F, 0.52F)
         : 0.0F;
      float handoffFlash = Mth.clamp(exitPulse * 0.55F + bhCutPulse * 0.35F, 0.0F, 0.65F);

      int activeShotId = switch (actPhase) {
         case REAL_CLOSEUP -> 10;
         case REAL_ASCENT -> 11;
         case S1_PLANET_IGNITE -> 20;
         case S2_GALAXY_WARP -> (sp.s2LandmarkIdx() >= 0 ? 31 + sp.s2LandmarkIdx() : 30);
         case S3_ARMILLARY_SANCTUM -> 40 + sp.sanctumShot(); // 40=4A, 41=4B, 42=4C
         case S4_BLACKHOLE_DIVE -> 50 + sp.s3Shot();         // 50=5A, 51=5B, 52=5C
      };

      // ── 精准构建本帧 CinemaPost（穿隙体积光反投影 + 12fps 动漫冲击帧 & 水墨冲云转场！） ──
      StellarisCutsceneController.CinemaPost cinemaPost = buildCinemaPost(
         actPhase, s1Weight, s2Weight, sanctumWeight, s3Weight,
         s1Progress, s2Local, sanLocal, s3Local,
         pillarSurge, sp,
         localX, localY, localZ, rolledRight1, rolledUp1, fwd1, tanHalfFov1, aspect
      );

      // ── 精准构建本帧 3D→2D 反投影战术天文 HUD 锁定框与 Act III 中文科普档案卡 ──
      List<StellarisCutsceneController.HudTag> hudTags = buildProjectedHudTags(
         actPhase, s1Progress, s2Local, sanLocal, s3Local, seed01, elapsedSec,
         sp, this.ringSiteAngles, aspect
      );
      StellarisCutsceneController.LandmarkDossier landmarkDossier = buildLandmarkDossier(
         actPhase, seed01, sp, aspect
      );

      return new StellarisCutsceneController.FrameSnapshot(
         true,
         mode,
         actPhase,
         envVariant,
         totalU,
         spaceU,
         s1Progress,
         s1Weight,
         s2Weight,
         sanctumWeight,
         s3Weight,
         spaceOpacity,
         letterbox,
         cloudBreakBurst,
         pillarSurge,
         speedNorm,
         warpPull,
         sp.warpBeta(),
         sp.warpTravelPhase(),
         sp.capturePull(),
         sp.s2Right(),
         sp.s2Up(),
         sp.s2Forward(),
         sp.s2TanHalfFov(),
         sp.sanctumCamRel(),
         sp.sanctumAxis(),
         sp.sanctumRight(),
         sp.sanctumUp(),
         sp.sanctumForward(),
         sp.sanctumTanHalfFov(),
         sp.sanctumLockProg(),
         sp.sanctumTearProg(),
         sp.sanctumLockPulse(),
         sp.sanctumLaserPower(),
         sp.sanctumSpinOuter(),
         sp.sanctumSpinMid(),
         sp.sanctumSpinInner(),
         sp.sanctumTiltSpread(),
         sp.sanctumAnchorSpin(),
         sp.bhAwaken(),
         sp.bhDive(),
         sp.ringUnlock(),
         sp.jetSurge(),
         sp.camDiveBeta(),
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
         sp.s3Right(),
         sp.s3Up(),
         sp.s3Forward(),
         sp.s3TanHalfFov(),
         sp.bhCamRel(),
         sp.bhAxis(),
         sp.ringTiltRad(),
         sunDir,
         sunIntensity,
         seed01,
         elapsedSec,
         this.starSitesPacked.clone(),
         this.ringSiteAngles.clone(),
         sp.sanctumImplosion(),
         activeShotId,
         cinemaPost,
         hudTags,
         sp.s2FocusBoost(),
         Math.max(1.0F, totalDurationSec),
         landmarkDossier
      );
   }

   private static StellarisCutsceneController.CinemaPost buildCinemaPost(
      StellarisCutsceneController.ActPhase actPhase,
      float s1W, float s2W, float sanW, float s3W,
      float s1Prog, float s2Local, float sanLocal, float s3Local,
      float pillarSurge,
      StellarisCutsceneSpaceChoreographer.SpaceEvaluated sp,
      float s1CamX, float s1CamY, float s1CamZ,
      Vector3f s1Right, Vector3f s1Up, Vector3f s1Fwd, float s1TanHalfFov,
      float aspect
   ) {
      float exposure = 1.06F;
      float punchy = 0.14F;
      float filmGrain = 0.014F;
      float bloomW = 0.56F;
      float streakW = 0.42F;
      float ghostW = 0.24F;
      float vigW = 0.30F;
      float desat = 0.0F;

      float ray0U = 0.5F, ray0V = 0.5F, ray0Str = 0.0F, ray0Dec = 0.962F, ray0R = 0.52F, ray0G = 0.90F, ray0B = 1.00F, ray0Reach = 0.88F;
      float ray1U = 0.78F, ray1V = 0.72F, ray1Str = 0.0F, ray1Dec = 0.945F, ray1R = 1.00F, ray1G = 0.80F, ray1B = 0.44F, ray1Reach = 0.72F;
      float rayThresh = 0.36F;
      float centerU = 0.5F, centerV = 0.5F;

      float impStr = 0.0F;
      int impMode = 0;
      float impInk = 0.0F;
      float impR = 0.20F, impG = 0.90F, impB = 1.00F;
      float impTear = 0.0F;

      if (sanW >= s1W && sanW >= s2W && sanW >= s3W) {
         // ── Act IV 浑天仪大圣殿：穿隙体积光从奇点核心直穿 48 组 3D 镂空桁架！ ──
         Vector3f toCore = new Vector3f(-sp.sanctumCamRel().x, -sp.sanctumCamRel().y, -sp.sanctumCamRel().z);
         float[] uvCore = projectToScreenUv(toCore, sp.sanctumRight(), sp.sanctumUp(), sp.sanctumForward(), sp.sanctumTanHalfFov(), aspect);
         if (uvCore != null) {
            ray0U = Mth.clamp(uvCore[0], 0.05F, 0.95F);
            ray0V = Mth.clamp(uvCore[1], 0.05F, 0.95F);
            centerU = ray0U;
            centerV = ray0V;
         }
         exposure = 1.12F - 0.12F * sp.sanctumImplosion();
         punchy = 0.16F;
         bloomW = 0.62F + 0.22F * sp.sanctumLaserPower();
         streakW = 0.52F + 0.35F * sp.sanctumImplosion();
         ghostW = 0.32F;
         ray0Str = (0.42F + 0.88F * sp.sanctumLaserPower() + 0.72F * sp.sanctumLockPulse() + 1.15F * sp.sanctumImplosion());
         ray1Str = 0.22F * (1.0F - 0.75F * sp.sanctumImplosion());
         rayThresh = 0.62F;

         // 高潮拍点：内爆静默完毕 → 0.26s 3 拍 12fps 日式作画级冲击帧炸裂（Mode 1 → Mode 3 斜斩 → Mode 2 负片金闪）！
         if (sanLocal >= 0.900F && sanLocal <= 0.996F) {
            float sub = Mth.clamp((sanLocal - 0.900F) / 0.096F, 0.0F, 1.0F);
            impStr = smoothstep(0.0F, 0.08F, sub) * (1.0F - smoothstep(0.92F, 1.0F, sub) * 0.25F);
            if (sub < 0.34F) {
               impMode = 1;
               impR = 0.16F; impG = 0.88F; impB = 1.00F;
               impTear = 0.012F;
            } else if (sub < 0.70F) {
               impMode = 3;
               impR = 0.32F; impG = 0.94F; impB = 1.00F;
               impTear = 0.022F;
            } else {
               impMode = 2;
               impR = 1.00F; impG = 0.78F; impB = 0.34F;
               impTear = 0.018F;
            }
            ray0Str *= (1.0F - 0.85F * impStr);
         }
      } else if (s3W >= s1W && s3W >= s2W) {
         // ── Act V 卡冈图雅超级黑洞：迎面光子拱穿隙光束 + 5B 硬切冲击拍 + 5C 12fps 水墨冲云回场！ ──
         Vector3f toBh = new Vector3f(-sp.bhCamRel().x, -sp.bhCamRel().y, -sp.bhCamRel().z);
         float[] uvBh = projectToScreenUv(toBh, sp.s3Right(), sp.s3Up(), sp.s3Forward(), sp.s3TanHalfFov(), aspect);
         if (uvBh != null) {
            centerU = Mth.clamp(uvBh[0], 0.08F, 0.92F);
            centerV = Mth.clamp(uvBh[1], 0.08F, 0.92F);
            ray0U = Mth.clamp(centerU - 0.075F, 0.05F, 0.95F);
            ray0V = centerV;
            ray1U = Mth.clamp(centerU + 0.085F, 0.05F, 0.95F);
            ray1V = centerV;
         }
         exposure = 1.08F;
         punchy = 0.16F;
         bloomW = 0.64F;
         streakW = 0.46F;
         ghostW = 0.28F;
         ray0Str = 0.62F + 0.42F * sp.bhAwaken();
         ray0R = 0.62F; ray0G = 0.92F; ray0B = 1.00F;
         ray0Dec = 0.956F; ray0Reach = 0.78F;
         ray1Str = 0.32F * sp.bhAwaken();
         ray1R = 1.00F; ray1G = 0.72F; ray1B = 0.34F;
         rayThresh = 0.42F;

         // Shot 5B 贴光子球硬切瞬间：2 帧冷蓝冲击拍点！
         if (s3Local >= 0.478F && s3Local <= 0.506F) {
            float cutSub = (s3Local - 0.478F) / 0.028F;
            impStr = (float)Math.sin(cutSub * Math.PI) * 0.88F;
            impMode = 1;
            impR = 0.22F; impG = 0.90F; impB = 1.00F;
            impTear = 0.010F;
         }
         // Shot 5C 尾段 0.42s：12fps 日式放射水墨拉丝速写冲云回场！
         if (s3Local >= 0.875F) {
            impMode = 4;
            impStr = smoothstep(0.875F, 0.915F, s3Local);
            impInk = smoothstep(0.878F, 0.985F, s3Local);
            impR = 0.18F; impG = 0.88F; impB = 1.00F;
            ray0Str *= (1.0F - 0.75F * impStr);
         }
      } else if (s2W >= s1W) {
         // ── Act III 五大深空奇观巡礼特写（凝视期收紧 Bloom 保护 4K 星云/星系纤毫细节，冲刺期释放变形星芒！） ──
         float fb = sp.s2FocusBoost();
         exposure = Mth.lerp(fb, 1.06F, 1.08F);
         punchy = Mth.lerp(fb, 0.14F, 0.11F);
         bloomW = Mth.lerp(fb, 0.56F, 0.42F);
         streakW = Mth.lerp(fb, 0.44F, 0.16F) + 0.30F * sp.capturePull();
         ghostW = Mth.lerp(fb, 0.22F, 0.10F);
         ray0U = 0.53F; ray0V = 0.49F;
         ray0Str = 0.58F * sp.capturePull();
         ray0R = 0.56F; ray0G = 0.92F; ray0B = 1.00F;
         rayThresh = 0.42F;
      } else {
         // ── Act II S1 轨道星球与七星光柱 ──
         Vector3f toPole = new Vector3f(-s1CamX, 180.0F - s1CamY, -s1CamZ);
         float[] uvPole = projectToScreenUv(toPole, s1Right, s1Up, s1Fwd, s1TanHalfFov, aspect);
         if (uvPole != null) {
            ray0U = Mth.clamp(uvPole[0], 0.08F, 0.92F);
            ray0V = Mth.clamp(uvPole[1], 0.08F, 0.92F);
            centerU = ray0U;
            centerV = ray0V;
         }
         exposure = 1.05F;
         punchy = 0.12F;
         bloomW = 0.52F;
         streakW = 0.36F;
         ghostW = 0.18F;
         ray0Str = 0.18F * pillarSurge * smoothstep(0.10F, 0.55F, s1Prog);
         rayThresh = 0.55F;
      }

      return new StellarisCutsceneController.CinemaPost(
         exposure, punchy, filmGrain,
         bloomW, streakW, ghostW, vigW, desat,
         ray0U, ray0V, ray0Str, ray0Dec, ray0R, ray0G, ray0B, ray0Reach,
         ray1U, ray1V, ray1Str, ray1Dec, ray1R, ray1G, ray1B, ray1Reach,
         rayThresh,
         impStr, impMode, impInk, impR, impG, impB, impTear,
         centerU, centerV
      );
   }

   private static List<StellarisCutsceneController.HudTag> buildProjectedHudTags(
      StellarisCutsceneController.ActPhase actPhase,
      float s1Prog, float s2Local, float sanLocal, float s3Local,
      float seed01, float elapsedSec,
      StellarisCutsceneSpaceChoreographer.SpaceEvaluated sp,
      float[] ringSiteAngles,
      float aspect
   ) {
      List<StellarisCutsceneController.HudTag> tags = new ArrayList<>(3);

      if (actPhase == StellarisCutsceneController.ActPhase.S2_GALAXY_WARP) {
         // Act III 特写巡礼期仅对当前锁定的真实天体绘制极简 3D 反投影瞄准框（详细中文科普由侧边天文档案卡呈现，零重字！）
         int idx = sp.s2LandmarkIdx();
         if (idx >= 0 && idx < StellarisCutsceneSpaceChoreographer.S2_LANDMARKS.length) {
            StellarisCutsceneSpaceChoreographer.S2Landmark lm = StellarisCutsceneSpaceChoreographer.S2_LANDMARKS[idx];
            Vector3f camRo = StellarisCutsceneSpaceChoreographer.computeS2CamRo(sp.warpTravelPhase(), seed01);
            Vector3f rel = new Vector3f(lm.x() - camRo.x, lm.y() - camRo.y, lm.z() - camRo.z);
            float dist = rel.length();
            float[] uv = projectToScreenUv(rel, sp.s2Right(), sp.s2Up(), sp.s2Forward(), sp.s2TanHalfFov(), aspect);
            float a = sp.s2DossierAlpha() * smoothstep(2.0F, 3.6F, dist);
            if (uv != null && a > 0.04F && uv[0] > 0.08F && uv[0] < 0.92F && uv[1] > 0.16F && uv[1] < 0.84F) {
               float radius = Mth.clamp(124.0F / Math.max(dist, 2.8F), 18.0F, 32.0F);
               tags.add(new StellarisCutsceneController.HudTag(
                  lm.shortCode(), String.format(Locale.ROOT, "TARGET 0%d/05", lm.index()),
                  uv[0], uv[1], a * 0.88F, radius, lm.accentRgb(), true
               ));
            }
         }
      } else if (actPhase == StellarisCutsceneController.ActPhase.S3_ARMILLARY_SANCTUM) {
         // 1. 中心奇点锁定框
         Vector3f toCore = new Vector3f(-sp.sanctumCamRel().x, -sp.sanctumCamRel().y, -sp.sanctumCamRel().z);
         float[] uvCore = projectToScreenUv(toCore, sp.sanctumRight(), sp.sanctumUp(), sp.sanctumForward(), sp.sanctumTanHalfFov(), aspect);
         if (uvCore != null && uvCore[0] > 0.08F && uvCore[0] < 0.92F && uvCore[1] > 0.16F && uvCore[1] < 0.84F) {
            boolean imploding = sp.sanctumImplosion() > 0.15F;
            String title = imploding ? "SINGULARITY // IMPLOSION" : "ARMILLARY CORE";
            String sub = imploding
               ? String.format(Locale.ROOT, "CRITICAL %.0f%%", sp.sanctumImplosion() * 100.0F)
               : String.format(Locale.ROOT, "SYNC %03.0f%%  |  7/7 PRISM", sp.sanctumLockProg() * 100.0F);
            int rgb = imploding ? 0xFFD266 : 0x6EEBFF;
            float boxR = Mth.lerp(sp.sanctumImplosion(), 26.0F, 15.0F);
            tags.add(new StellarisCutsceneController.HudTag(title, sub, uvCore[0], uvCore[1], 0.92F, boxR, rgb, sp.sanctumLockProg() > 0.62F));
         }
         // 2. Shot 4B 期间额外锁定 1 座最靠近镜头的 3D 蓝宝石棱镜塔！
         if (sp.sanctumShot() == 1 && ringSiteAngles != null && ringSiteAngles.length >= 7) {
            Vector3f bN = new Vector3f(sp.sanctumAxis()).normalize();
            Vector3f ref = Math.abs(bN.y) > 0.92F ? new Vector3f(1.0F, 0.0F, 0.0F) : new Vector3f(0.0F, 1.0F, 0.0F);
            Vector3f bU = new Vector3f(ref).cross(bN).normalize();
            Vector3f bV = new Vector3f(bN).cross(bU).normalize();
            int bestIdx = -1;
            float bestDist = 999.0F;
            float[] bestUv = null;
            for (int i = 0; i < 7; i++) {
               float ang = ringSiteAngles[i] + sp.sanctumAnchorSpin();
               float yOff = 0.24F * Mth.sin(i * 2.13F + elapsedSec * 0.72F);
               Vector3f pW = new Vector3f(bU).mul(Mth.cos(ang) * 3.88F)
                  .add(new Vector3f(bN).mul(yOff))
                  .add(new Vector3f(bV).mul(Mth.sin(ang) * 3.88F));
               Vector3f rel = new Vector3f(pW).sub(sp.sanctumCamRel());
               float[] uv = projectToScreenUv(rel, sp.sanctumRight(), sp.sanctumUp(), sp.sanctumForward(), sp.sanctumTanHalfFov(), aspect);
               if (uv != null && uv[0] > 0.14F && uv[0] < 0.86F && uv[1] > 0.20F && uv[1] < 0.80F) {
                  float d = rel.length();
                  if (d < bestDist) {
                     bestDist = d;
                     bestIdx = i;
                     bestUv = uv;
                  }
               }
            }
            if (bestIdx >= 0 && bestUv != null) {
               tags.add(new StellarisCutsceneController.HudTag(
                  "PRISM-0" + (bestIdx + 1), "LASER LOCK // ONLINE",
                  bestUv[0], bestUv[1], 0.84F, 15.0F, 0x8AF4FF, true
               ));
            }
         }
      } else if (actPhase == StellarisCutsceneController.ActPhase.S4_BLACKHOLE_DIVE && s3Local < 0.86F) {
         Vector3f toBh = new Vector3f(-sp.bhCamRel().x, -sp.bhCamRel().y, -sp.bhCamRel().z);
         float[] uvBh = projectToScreenUv(toBh, sp.s3Right(), sp.s3Up(), sp.s3Forward(), sp.s3TanHalfFov(), aspect);
         if (uvBh != null && uvBh[0] > 0.10F && uvBh[0] < 0.90F && uvBh[1] > 0.16F && uvBh[1] < 0.84F) {
            float rRs = Math.max(1.5F, sp.bhCamRel().length() / 0.285F);
            String title = sp.s3Shot() == 0 ? "GARGANTUA // HORIZON" : "PHOTON SPHERE FLYBY";
            String sub = String.format(Locale.ROOT, "r = %.1f Rs  |  ISCO 2.12 Rs", rRs);
            float boxR = sp.s3Shot() == 0 ? 30.0F : 22.0F;
            tags.add(new StellarisCutsceneController.HudTag(title, sub, uvBh[0], uvBh[1], 0.88F, boxR, 0xFFCC78, true));
         }
      }

      return tags.isEmpty() ? Collections.emptyList() : tags;
   }

   @Nullable
   private static StellarisCutsceneController.LandmarkDossier buildLandmarkDossier(
      StellarisCutsceneController.ActPhase actPhase,
      float seed01,
      StellarisCutsceneSpaceChoreographer.SpaceEvaluated sp,
      float aspect
   ) {
      if (actPhase != StellarisCutsceneController.ActPhase.S2_GALAXY_WARP) {
         return null;
      }
      int idx = sp.s2LandmarkIdx();
      float alpha = sp.s2DossierAlpha();
      if (idx < 0 || idx >= StellarisCutsceneSpaceChoreographer.S2_LANDMARKS.length || alpha <= 0.02F) {
         return null;
      }
      StellarisCutsceneSpaceChoreographer.S2Landmark lm = StellarisCutsceneSpaceChoreographer.S2_LANDMARKS[idx];
      Vector3f camRo = StellarisCutsceneSpaceChoreographer.computeS2CamRo(sp.warpTravelPhase(), seed01);
      Vector3f rel = new Vector3f(lm.x() - camRo.x, lm.y() - camRo.y, lm.z() - camRo.z);
      float[] uv = projectToScreenUv(rel, sp.s2Right(), sp.s2Up(), sp.s2Forward(), sp.s2TanHalfFov(), aspect);
      float anchorU = uv != null ? Mth.clamp(uv[0], 0.12F, 0.88F) : (lm.placeCardRight() ? 0.34F : 0.66F);
      float anchorV = uv != null ? Mth.clamp(uv[1], 0.22F, 0.78F) : 0.50F;
      float localBar = Mth.clamp((sp.s2LandmarkLocalU() - 0.14F) / 0.70F, 0.0F, 1.0F);
      return new StellarisCutsceneController.LandmarkDossier(
         lm.index(),
         StellarisCutsceneSpaceChoreographer.S2_LANDMARKS.length,
         lm.shortCode(),
         lm.nameKey(),
         lm.metaKey(),
         lm.descKey(),
         lm.scaleLabel(),
         alpha,
         localBar,
         lm.placeCardRight(),
         anchorU,
         anchorV,
         lm.accentRgb()
      );
   }

   /** 将相对相机的世界坐标点精确投影至 OpenGL 屏幕 UV [0, 1]（V=0 底部, V=1 顶部）。 */
   @Nullable
   static float[] projectToScreenUv(
      Vector3f relFromCam,
      Vector3f camRight,
      Vector3f camUp,
      Vector3f camFwd,
      float tanHalfFov,
      float aspect
   ) {
      float z = relFromCam.dot(camFwd);
      if (z <= 0.10F) {
         return null;
      }
      float x = relFromCam.dot(camRight);
      float y = relFromCam.dot(camUp);
      float ndcX = x / (z * Math.max(tanHalfFov, 0.12F) * Math.max(aspect, 0.5F));
      float ndcY = y / (z * Math.max(tanHalfFov, 0.12F));
      return new float[]{ndcX * 0.5F + 0.5F, ndcY * 0.5F + 0.5F};
   }

   private static float currentScreenAspect() {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getWindow() == null) {
         return 16.0F / 9.0F;
      }
      int w = mc.getWindow().getWidth();
      int h = mc.getWindow().getHeight();
      return (w > 0 && h > 0) ? ((float)w / (float)h) : (16.0F / 9.0F);
   }

   private static float gaussPulse(float x, float center, float sigma) {
      float d = (x - center) / Math.max(sigma, 1.0E-4F);
      return (float)Math.exp(-(d * d));
   }

   static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
