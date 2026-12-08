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
 * Step 9.6：四幕深空 + 真 3D 实景双栖导演过场总编导器。
 * <p>
 * 负责环境变体识别、SevenStarPattern 星座锚点同步、Act II (S1 破云七星星球与假真空相变泡) 弹簧运镜、
 * 四幕深空权重交叉调度，并协同 {@link StellarisCutsceneSpaceChoreographer} 产出每帧不可变
 * {@link StellarisCutsceneController.FrameSnapshot}。
 */
@OnlyIn(Dist.CLIENT)
final class StellarisCutsceneChoreographer {
   // 四幕深空在 spaceU ∈ [0.0, 1.0] 中的时间窗边界（对应实战 44~190t = 7.30s）
   static final float SPACE_S1_END = 0.192F;       // S1 破云七星与星球假真空泡：0.000 ~ 0.192 (~1.40s)
   static final float SPACE_S2_END = 0.342F;       // S2 跨星系超光速光行差跃迁：0.178 ~ 0.342 (~1.15s)
   static final float SPACE_SANCTUM_END = 0.630F;  // Act IV 行星级浑天星穹大圣殿：0.328 ~ 0.630 (~2.15s)
   // Act V 卡冈图雅超级黑洞 (5A+5B 贴光子球掠飞 & 喷流俯冲)：0.616 ~ 1.000 (~2.80s)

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

   /** 依据 SevenStarPattern 确定性星座锚点同步生成 S1 星球极平面坐标与 Act IV/V 7 枚角位。 */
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
         computeS3Local(mode, spaceU)
      );
   }

   void stepAllSprings(
      StellarisCutsceneController.PlayMode mode,
      StellarisCutsceneController.EnvVariant envVariant,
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
      return Mth.clamp((spaceU - 0.168F) / (SPACE_S2_END - 0.168F), 0.0F, 1.0F);
   }

   private static float computeSanctumLocal(StellarisCutsceneController.PlayMode mode, float spaceU) {
      if (mode == StellarisCutsceneController.PlayMode.DEBUG_SANCTUM_SLOW) {
         return Mth.clamp(spaceU, 0.0F, 1.0F);
      }
      return Mth.clamp((spaceU - 0.318F) / (SPACE_SANCTUM_END - 0.318F), 0.0F, 1.0F);
   }

   private static float computeS3Local(StellarisCutsceneController.PlayMode mode, float spaceU) {
      if (mode == StellarisCutsceneController.PlayMode.DEBUG_S3_SLOW) {
         return Mth.clamp(spaceU, 0.0F, 1.0F);
      }
      return Mth.clamp((spaceU - 0.606F) / (1.0F - 0.606F), 0.0F, 1.0F);
   }

   /** 评估 Act II (S1) 目标运镜姿态（破云→七星依次点亮→星球薄膜假真空相变泡→曲率拉弓抬头）。 */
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

      float s1Weight;
      float s2Weight;
      float sanctumWeight;
      float s3Weight;

      if (mode == StellarisCutsceneController.PlayMode.DEBUG_STAGE_ONLY) {
         s1Weight = 0.0F;
         s2Weight = 0.0F;
         sanctumWeight = 0.0F;
         s3Weight = 0.0F;
      } else if (mode == StellarisCutsceneController.PlayMode.DEBUG_S1_SLOW) {
         s1Weight = 1.0F;
         s2Weight = 0.0F;
         sanctumWeight = 0.0F;
         s3Weight = 0.0F;
      } else if (mode == StellarisCutsceneController.PlayMode.DEBUG_S2_SLOW) {
         s1Weight = 0.0F;
         s2Weight = 1.0F;
         sanctumWeight = 0.0F;
         s3Weight = 0.0F;
      } else if (mode == StellarisCutsceneController.PlayMode.DEBUG_SANCTUM_SLOW) {
         s1Weight = 0.0F;
         s2Weight = 0.0F;
         sanctumWeight = 1.0F;
         s3Weight = 0.0F;
      } else if (mode == StellarisCutsceneController.PlayMode.DEBUG_S3_SLOW) {
         s1Weight = 0.0F;
         s2Weight = 0.0F;
         sanctumWeight = 0.0F;
         s3Weight = 1.0F;
      } else {
         // 四幕全流程独立权重（相邻两幕仅在 3~5 帧转场窗内短暂交叠）
         s1Weight = 1.0F - smoothstep(0.168F, SPACE_S1_END, spaceU);
         s2Weight = smoothstep(0.168F, SPACE_S1_END, spaceU) * (1.0F - smoothstep(0.318F, SPACE_S2_END, spaceU));
         sanctumWeight = smoothstep(0.318F, SPACE_S2_END, spaceU) * (1.0F - smoothstep(0.604F, SPACE_SANCTUM_END, spaceU));
         s3Weight = smoothstep(0.604F, SPACE_SANCTUM_END, spaceU);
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
      float warpPull = mode.fullMultiAct ? smoothstep(0.145F, SPACE_S1_END, spaceU) : 0.0F;

      float fov1 = Mth.clamp(this.spFov.value, 42.0F, 92.0F);
      float tanHalfFov1 = (float)Math.tan(Math.toRadians(fov1 * 0.5F));

      // ── Act III / IV / V 深空后三幕参数求值 ──
      StellarisCutsceneSpaceChoreographer.SpaceEvaluated sp = this.spaceChoreographer.evaluate(
         s2Local, sanLocal, s3Local, mode.slowMotion,
         mode == StellarisCutsceneController.PlayMode.DEBUG_S2_SLOW,
         anchor
      );

      // ── 电影级幕间脉冲、动态径向模糊与色散 ──
      float ignPulse = mode.fullMultiAct ? gaussPulse(spaceU, 0.180F, 0.022F) : 0.0F;
      float sanctumEntryPulse = mode.fullMultiAct ? gaussPulse(spaceU, 0.330F, 0.018F) : 0.0F;
      float bhEntryPulse = mode.fullMultiAct ? gaussPulse(spaceU, 0.618F, 0.020F) : 0.0F;
      float exitPulse = mode.fullMultiAct
         ? smoothstep(0.91F, 0.985F, spaceU) * (1.0F - smoothstep(0.988F, 1.0F, spaceU))
         : smoothstep(0.86F, 0.98F, s3Local) * 0.45F;

      float handoffZoomBlur = Mth.clamp(
         ignPulse * 0.28F
            + sanctumEntryPulse * 0.22F
            + bhEntryPulse * 0.20F
            + s2Weight * sp.warpBeta() * 0.22F
            + sanctumWeight * sp.sanctumLockPulse() * 0.18F
            + s3Weight * sp.bhDive() * sp.bhDive() * 0.24F
            + exitPulse * 0.28F,
         0.0F, 0.54F
      );
      float handoffAberration = Mth.clamp(
         ignPulse * 0.30F
            + sanctumEntryPulse * 0.20F
            + s2Weight * sp.warpBeta() * 0.22F
            + sanctumWeight * sp.sanctumLockPulse() * 0.22F
            + s3Weight * sp.bhDive() * 0.20F,
         0.0F, 0.46F
      );
      float handoffDarkVeil = (mode == StellarisCutsceneController.PlayMode.LIVE_SA || mode == StellarisCutsceneController.PlayMode.LIVE_SPACE_ONLY)
         ? Mth.clamp(exitPulse * 0.62F, 0.0F, 0.62F)
         : 0.0F;
      float handoffFlash = Mth.clamp(exitPulse * 0.68F + sanctumEntryPulse * 0.32F, 0.0F, 0.72F);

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
         this.ringSiteAngles.clone()
      );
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
