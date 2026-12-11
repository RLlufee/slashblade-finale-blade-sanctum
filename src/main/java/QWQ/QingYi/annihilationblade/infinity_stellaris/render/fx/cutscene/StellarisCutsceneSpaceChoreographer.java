package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.cutscene;

import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.vacuum.VacuumCollapseFx;
/**
 * Step 10.0：四幕深空后三幕（Act III 实拍星云/星系相对论掠飞 / Act IV 超高精 SDF 浑天仪圣殿 3 机位硬切 / Act V 卡冈图雅黑洞 3 拍硬切）
 * 独立多机位硬切运镜与物理参数编导器。
 * <p>
 * 关键演进：引入显式镜头切换检测（{@code lastSanShot} / {@code lastS3Shot}），在 4A→4B→4C 与 5A→5B 硬切拍点
 * 自动执行弹簧零延迟 {@code snap}，彻底告别拖泥带水的单机位缓慢平移，呈现出《the-shooting-star-demo》级的利落硬切节奏。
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

   /** Act III 五大实拍深空奇观地标定义（坐标与 st_cinematic_s2_warp.glsl 100% 严格同源）。 */
   record S2Landmark(
      int index,
      String shortCode,
      String nameKey,
      String metaKey,
      String descKey,
      String scaleLabel,
      float x,
      float y,
      float z,
      boolean placeCardRight,
      int accentRgb
   ) {
   }

   static final S2Landmark[] S2_LANDMARKS = new S2Landmark[]{
      new S2Landmark(
         1, "NGC 3324",
         "hud.annihilationblade.cutscene.landmark.cliffs.name",
         "hud.annihilationblade.cutscene.landmark.cliffs.meta",
         "hud.annihilationblade.cutscene.landmark.cliffs.desc",
         "SCALE 7.6×10^3 LY  [CARINA NEBULA]",
         -1.10F, -0.10F, -8.50F, true, 0xFFCC72
      ),
      new S2Landmark(
         2, "HH 901/902",
         "hud.annihilationblade.cutscene.landmark.pillar.name",
         "hud.annihilationblade.cutscene.landmark.pillar.meta",
         "hud.annihilationblade.cutscene.landmark.pillar.desc",
         "SCALE 7.5×10^3 LY  [MYSTIC MOUNTAIN]",
         1.15F, 0.08F, -17.50F, false, 0x7AE8FF
      ),
      new S2Landmark(
         3, "M51 / NGC 5194",
         "hud.annihilationblade.cutscene.landmark.m51.name",
         "hud.annihilationblade.cutscene.landmark.m51.meta",
         "hud.annihilationblade.cutscene.landmark.m51.desc",
         "SCALE 3.1×10^7 LY  [WHIRLPOOL GALAXY]",
         -1.05F, 0.06F, -26.50F, true, 0x9AE6FF
      ),
      new S2Landmark(
         4, "NGC 4242",
         "hud.annihilationblade.cutscene.landmark.ngc4242.name",
         "hud.annihilationblade.cutscene.landmark.ngc4242.meta",
         "hud.annihilationblade.cutscene.landmark.ngc4242.desc",
         "SCALE 3.0×10^7 LY  [CANES VENATICI]",
         1.05F, -0.05F, -35.50F, false, 0xA8DCFF
      ),
      new S2Landmark(
         5, "IC 5201",
         "hud.annihilationblade.cutscene.landmark.ic5201.name",
         "hud.annihilationblade.cutscene.landmark.ic5201.meta",
         "hud.annihilationblade.cutscene.landmark.ic5201.desc",
         "SCALE 4.0×10^7 LY  [BARRED SPIRAL]",
         -1.05F, 0.05F, -44.50F, true, 0xFFD484
      )
   };

   static final float S2_STATION_SPAN = 0.165F;
   static final float S2_TOUR_END = S2_STATION_SPAN * S2_LANDMARKS.length; // 0.825F（尾段 17.5% ≈ 1.48s 专供球形虫洞显现与高速穿喉）

   /** Act III 冲刺-骤刹-慢推巡礼运动学快照。 */
   record S2Kinematics(
      float travelPhase,
      float warpBeta,
      float focusBoost,
      float aimYawRad,
      float aimPitchRad,
      float rollRad,
      float fovDeg,
      int landmarkIdx,
      float landmarkLocalU,
      float dossierAlpha
   ) {
   }

   /** Act III / Act IV / Act V 打包求值输出。 */
   record SpaceEvaluated(
      // Act III (S2 跨星系实拍地标五站特写巡礼)
      float warpBeta,
      float warpTravelPhase,
      float capturePull,
      float s2FocusBoost,
      int s2LandmarkIdx,
      float s2LandmarkLocalU,
      float s2DossierAlpha,
      Vector3f s2Right,
      Vector3f s2Up,
      Vector3f s2Forward,
      float s2TanHalfFov,
      // Act IV (Step 9.6d 跨宇宙真空衰变 × 新物理法则空间 × AdS 大挤压 4A/4B/4C/4D)
      // 语义映射：sanctumLockProg=nucleationProg, sanctumTearProg=bubbleExpandProg, sanctumLockPulse=breachPulse,
      //          sanctumLaserPower=newLawMix, sanctumImplosion=bigCrunchImplosion,
      //          sanctumSpinOuter=bigCrunchProg, sanctumSpinMid=universePhase, sanctumSpinInner=highDimPhase,
      //          sanctumTiltSpread=decayShotFloat(0..3), sanctumAnchorSpin=wormholeExitFlash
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
      float sanctumImplosion,
      float sanctumSpinOuter,
      float sanctumSpinMid,
      float sanctumSpinInner,
      float sanctumTiltSpread,
      float sanctumAnchorSpin,
      int sanctumShot,
      float vacuumBubbleRadius,
      float vacuumWarningAlpha,
      // Act V (卡冈图雅超级黑洞 5A/5B/5C)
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
      float camDiveBeta,
      float bhBirthProg,
      float bhShockPulse,
      int s3Shot
   ) {
   }

   // Act III (S2 自由 3D 巡礼镜头弹簧)
   private final CritSpring spS2Fov = new CritSpring();
   private final CritSpring spS2Roll = new CritSpring();
   private final CritSpring spS2Yaw = new CritSpring();
   private final CritSpring spS2Pitch = new CritSpring();

   // Act IV (Sanctum) 弹簧 + 硬切镜头跟踪
   private final CritSpring spSanCamX = new CritSpring();
   private final CritSpring spSanCamY = new CritSpring();
   private final CritSpring spSanCamZ = new CritSpring();
   private final CritSpring spSanAimX = new CritSpring();
   private final CritSpring spSanAimY = new CritSpring();
   private final CritSpring spSanAimZ = new CritSpring();
   private final CritSpring spSanRoll = new CritSpring();
   private final CritSpring spSanFov = new CritSpring();
   private int lastSanShot = -1;

   // Act V (S3 Black Hole) 弹簧 + 硬切镜头跟踪
   private final CritSpring spBhCamX = new CritSpring();
   private final CritSpring spBhCamY = new CritSpring();
   private final CritSpring spBhCamZ = new CritSpring();
   private final CritSpring spBhAimX = new CritSpring();
   private final CritSpring spBhAimY = new CritSpring();
   private final CritSpring spBhAimZ = new CritSpring();
   private final CritSpring spS3Roll = new CritSpring();
   private final CritSpring spS3Fov = new CritSpring();
   private int lastS3Shot = -1;

   static int resolveSanctumShot(float sanLocal) {
      if (sanLocal < 0.175F) {
         return 0; // Shot 4A (1.19s): 冲出虫洞，初临斯皮策赤红异宇宙 (Universe-β) × 巨行星与红巨星宏景
      }
      if (sanLocal < 0.362F) {
         return 1; // Shot 4B (1.28s): 极黑猩红高危警报 × 星际裂隙量子成核 → 日食钻戒破核击穿
      }
      if (sanLocal < 0.670F) {
         return 2; // Shot 4C (2.10s): 泡壁斜劈腰斩巨行星与冰环 → 3D 晶裂星骸瓦解 → 红星熄灭 → 正面撞穿相机入泡！
      }
      return 3;    // Shot 4D (2.25s): 超尺度指数抽离 → 3D 赤红螺旋星系漏斗 AdS 大挤压 → 临界吞光绝对死寂纯黑核！
   }

   static int resolveS3Shot(float s3Local) {
      if (s3Local < 0.595F) {
         return 0; // Shot 5A (2.65s): 视界准正规模振铃破壳 × 3D 引力波环 × 吸积盘甩出 × 喷流破极 × 黄金凝视
      }
      if (s3Local < 0.900F) {
         return 1; // Shot 5B (1.36s): 硬切贴光子球 3.3 Rs 极速掠飞 + 马赫激波双极喷流俯冲
      }
      return 2;    // Shot 5C (0.44s): 12fps 日式水墨拉丝速写冲云回场！
   }

   void snapAll(float s2Local, float sanLocal, float s3Local, float seed01) {
      S2Kinematics s2k = evalS2Showcase(s2Local, seed01);
      this.spS2Roll.snap(s2k.rollRad());
      this.spS2Fov.snap(s2k.fovDeg());
      this.spS2Yaw.snap(s2k.aimYawRad());
      this.spS2Pitch.snap(s2k.aimPitchRad());

      int sanShot = resolveSanctumShot(sanLocal);
      this.lastSanShot = sanShot;
      this.snapSanctumTarget(evalSanctumTarget(sanLocal, sanShot));

      int s3Shot = resolveS3Shot(s3Local);
      this.lastS3Shot = s3Shot;
      this.snapS3Target(evalS3Target(s3Local, s3Shot, null));
   }

   private void snapSanctumTarget(float[] san) {
      this.spSanCamX.snap(san[0]);
      this.spSanCamY.snap(san[1]);
      this.spSanCamZ.snap(san[2]);
      this.spSanAimX.snap(san[3]);
      this.spSanAimY.snap(san[4]);
      this.spSanAimZ.snap(san[5]);
      this.spSanRoll.snap(san[6]);
      this.spSanFov.snap(san[7]);
   }

   private void snapS3Target(float[] s3) {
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
      float seed01,
      boolean slowMotion,
      float dt,
      @Nullable VacuumCollapseFx.CinematicAnchor anchor
   ) {
      float pace = slowMotion ? 1.20F : 1.85F;
      float omegaPos = 8.2F * pace;
      float omegaAim = 7.4F * pace;

      S2Kinematics s2k = evalS2Showcase(s2Local, seed01);
      this.spS2Roll.step(s2k.rollRad(), 7.8F * pace, dt);
      this.spS2Fov.step(s2k.fovDeg(), 8.8F * pace, dt);
      this.spS2Yaw.step(s2k.aimYawRad(), 9.2F * pace, dt);
      this.spS2Pitch.step(s2k.aimPitchRad(), 9.2F * pace, dt);

      int sanShot = resolveSanctumShot(sanLocal);
      float[] san = evalSanctumTarget(sanLocal, sanShot);
      if (sanShot != this.lastSanShot) {
         // 硬切瞬间 0ms 切换机位，彻底消灭跨机位拖影滑移！
         this.lastSanShot = sanShot;
         this.snapSanctumTarget(san);
      } else {
         // 4D-1 超尺度指数抽离期加大弹簧刚度，确保从泡内疾退百万光年凌厉干脆零滞后！
         float crunchU = sanShot == 3 ? Mth.clamp((sanLocal - 0.670F) / 0.330F, 0.0F, 1.0F) : 0.0F;
         float sanBoost = (sanShot == 3 && crunchU < 0.24F) ? 2.25F : 1.0F;
         this.spSanCamX.step(san[0], omegaPos * sanBoost, dt);
         this.spSanCamY.step(san[1], omegaPos * sanBoost, dt);
         this.spSanCamZ.step(san[2], omegaPos * sanBoost, dt);
         this.spSanAimX.step(san[3], omegaAim * sanBoost, dt);
         this.spSanAimY.step(san[4], omegaAim * sanBoost, dt);
         this.spSanAimZ.step(san[5], omegaAim * sanBoost, dt);
         this.spSanRoll.step(san[6], 6.2F * pace * sanBoost, dt);
         this.spSanFov.step(san[7], 7.4F * pace * sanBoost, dt);
      }

      int s3Shot = resolveS3Shot(s3Local);
      float[] s3 = evalS3Target(s3Local, s3Shot, anchor);
      // 仅在 5A → 5B 硬切时瞬切机位；5B → 5C 保持连续俯冲冲入水墨回场！
      if ((s3Shot == 1 && this.lastS3Shot == 0) || this.lastS3Shot < 0 || s3Shot < this.lastS3Shot) {
         this.lastS3Shot = s3Shot;
         this.snapS3Target(s3);
      } else {
         this.lastS3Shot = s3Shot;
         // 5A-1 视界破壳与 3D 引力波环掠过镜头期提高弹簧响应，保留锋利的后坐力急拉与 FOV 冲击弹跳！
         float s3Boost = (s3Shot == 0 && s3Local < 0.14F) ? 2.50F : 1.0F;
         this.spBhCamX.step(s3[0], omegaPos * s3Boost, dt);
         this.spBhCamY.step(s3[1], omegaPos * s3Boost, dt);
         this.spBhCamZ.step(s3[2], omegaPos * s3Boost, dt);
         this.spBhAimX.step(s3[3], omegaAim * s3Boost, dt);
         this.spBhAimY.step(s3[4], omegaAim * s3Boost, dt);
         this.spBhAimZ.step(s3[5], omegaAim * s3Boost, dt);
         this.spS3Roll.step(s3[6], 6.2F * pace * s3Boost, dt);
         this.spS3Fov.step(s3[7], 8.2F * pace * s3Boost, dt);
      }
   }

   SpaceEvaluated evaluate(
      float s2Local,
      float sanLocal,
      float s3Local,
      float seed01,
      boolean slowMotion,
      boolean isDebugS2Only,
      @Nullable VacuumCollapseFx.CinematicAnchor anchor
   ) {
      // ── Act III: 五大 NASA/JWST/Hubble 深空奇观巡礼 + 尾段 1.48s 《星际穿越》物理球形虫洞显现与高速穿喉 ──
      S2Kinematics s2k = evalS2Showcase(s2Local, seed01);
      float warpBeta = s2k.warpBeta();
      float warpTravelPhase = s2k.travelPhase();
      float wormholeEnd = isDebugS2Only ? 1.00F : 0.996F;
      float capturePull = Mth.clamp((s2Local - S2_TOUR_END) / Math.max(wormholeEnd - S2_TOUR_END, 1.0E-4F), 0.0F, 1.0F);
      if (isDebugS2Only) {
         capturePull *= 0.98F;
      }

      float yaw = this.spS2Yaw.value;
      float pitch = this.spS2Pitch.value;
      float cosP = Mth.cos(pitch);
      Vector3f s2Fwd = new Vector3f(Mth.sin(yaw) * cosP, Mth.sin(pitch), -Mth.cos(yaw) * cosP).normalize();
      Vector3f s2RefUp = new Vector3f(0.0F, 1.0F, 0.0F);
      Vector3f s2BaseRight = new Vector3f(s2Fwd).cross(s2RefUp).normalize();
      Vector3f s2BaseUp = new Vector3f(s2BaseRight).cross(s2Fwd).normalize();
      float c2 = Mth.cos(this.spS2Roll.value);
      float s2Sin = Mth.sin(this.spS2Roll.value);
      Vector3f s2Right = new Vector3f(s2BaseRight).mul(c2).add(new Vector3f(s2BaseUp).mul(s2Sin)).normalize();
      Vector3f s2Up = new Vector3f(s2Right).cross(s2Fwd).normalize();
      float s2TanHalfFov = (float)Math.tan(Math.toRadians(Mth.clamp(this.spS2Fov.value, 44.0F, 92.0F) * 0.5F));

      // ── Act IV (Step 9.6f): 斯皮策赤红异宇宙 × 3D 巨行星/红巨星活吞穿壁 × 宇宙级 3D 星系漏斗大挤压 × 吞光绝对死寂 ──
      int sanShot = resolveSanctumShot(sanLocal);
      float nucleationProg = smoothstep(0.074F, 0.345F, sanLocal);
      float dBreach = (sanLocal - 0.346F) / 0.023F;
      float breachPulse = (float)Math.exp(-(dBreach * dBreach)) * smoothstep(0.312F, 0.344F, sanLocal);
      float bubbleExpandProg = smoothstep(0.334F, 0.670F, sanLocal);
      float crunchU = sanShot == 3 ? Mth.clamp((sanLocal - 0.670F) / 0.330F, 0.0F, 1.0F) : 0.0F;
      float crunchPullback = sanShot == 3 ? smoothstep(0.00F, 0.18F, crunchU) : 0.0F;
      float bigCrunchProg = crunchU;
      // 4D 光学压缩脉冲：0.70..0.89 推高至临界白炽峰值，0.90..0.97 吞光反转死寂瞬间断崖归零，营造绝对失重屏息！
      float bigCrunchImplosion = sanShot == 3
         ? smoothstep(0.70F, 0.87F, crunchU) * (1.0F - smoothstep(0.895F, 0.945F, crunchU))
         : 0.0F;
      float newLawMix = smoothstep(0.362F, 0.495F, sanLocal) * (1.0F - 0.25F * bigCrunchProg);

      // 真真空泡物理半径：
      //   - 4B 破核 → 4C 活吞与穿壁 (0.332..0.670)：从 0.22 迅猛扩张至 8.85（于 ~0.595 正面撞穿相机 camDist ≈ 7.0！）
      //   - 4D 宇宙宏观尺度 (0.670..1.000)：先由极广失稳裂渊收束显形，再随 AdS 漏斗塌陷压向奇点！
      float vacuumBubbleRadius;
      if (sanLocal < 0.332F) {
         vacuumBubbleRadius = 0.0F;
      } else if (sanShot < 3) {
         float expCurve = (float)Math.pow(bubbleExpandProg, 1.12);
         vacuumBubbleRadius = Mth.lerp(expCurve, 0.22F, 8.85F);
      } else {
         float macroCollapse = 1.0F - 0.975F * (float)Math.pow(smoothstep(0.14F, 0.92F, crunchU), 1.38);
         vacuumBubbleRadius = Mth.lerp(crunchPullback, 6.20F, 4.45F) * Math.max(0.025F, macroCollapse);
      }
      // 中央极黑猩红高危科普警报窗口：0.077..0.107 展开 → 稳驻横跨 4A 尾至 4B 蓄势 → 0.313..0.336 破核前干脆撤离！
      float vacuumWarningAlpha = smoothstep(0.077F, 0.107F, sanLocal) * (1.0F - smoothstep(0.313F, 0.336F, sanLocal));

      float universePhase = sanLocal * 0.42F;
      float highDimPhase = sanLocal * 1.85F;
      float decayShotFloat = (float)sanShot;

      Vector3f sanctumCamRel = new Vector3f(this.spSanCamX.value, this.spSanCamY.value, this.spSanCamZ.value);
      // 相机正面穿壁物理锁步脉冲（4C 穿壁脉冲 / 4D-1 抽离高速径向感！）
      float camDist = sanctumCamRel.length();
      float dCamWall = (camDist - vacuumBubbleRadius) / 0.46F;
      float wallBreachPulse = (sanShot == 2 && vacuumBubbleRadius > 4.2F)
         ? (float)Math.exp(-(dCamWall * dCamWall))
         : (sanShot == 3 ? smoothstep(0.0F, 0.05F, crunchU) * (1.0F - smoothstep(0.10F, 0.22F, crunchU)) * 0.65F : 0.0F);

      float sanctumLockProg = nucleationProg;
      float sanctumTearProg = bubbleExpandProg;
      // 4D 期间 breachPulse 为 0，零损耗复用 SanctumMeta.z 通道传输 crunchPullback 超尺度抽离进度！
      float sanctumLockPulse = (sanShot == 3) ? crunchPullback : breachPulse;
      float sanctumLaserPower = newLawMix;
      float sanctumImplosion = bigCrunchImplosion;
      float sanctumSpinOuter = bigCrunchProg;
      float sanctumSpinMid = universePhase;
      float sanctumSpinInner = highDimPhase;
      float sanctumTiltSpread = decayShotFloat;
      float sanctumAnchorSpin = wallBreachPulse;
      Vector3f sanFwd = new Vector3f(
         this.spSanAimX.value - sanctumCamRel.x,
         this.spSanAimY.value - sanctumCamRel.y,
         this.spSanAimZ.value - sanctumCamRel.z
      );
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
      float sanctumTanHalfFov = (float)Math.tan(Math.toRadians(Mth.clamp(this.spSanFov.value, 42.0F, 82.0F) * 0.5F));

      Vector3f sanctumAxis = new Vector3f(-0.18F, 0.965F, 0.19F).normalize();

      // ── Act V (Step 9.6f): 卡冈图雅黑洞纯物理创生（5A 视界振铃破壳/引力波环/吸积盘甩出/喷流破极 → 5B 贴光子球掠飞 → 5C 回场） ──
      int s3Shot = resolveS3Shot(s3Local);
      float bhBirthProg = Mth.clamp(s3Local / 0.44F, 0.0F, 1.0F);
      float bhAwaken = smoothstep(0.0F, 0.24F, s3Local);
      float ringUnlock = smoothstep(0.24F, 0.48F, s3Local);
      float bhDive = smoothstep(0.58F, 0.98F, s3Local);
      float jetSurge = 0.26F * smoothstep(0.02F, 0.14F, s3Local)
         + 0.96F * smoothstep(0.11F, 0.34F, s3Local)
         + 0.72F * smoothstep(0.55F, 0.90F, s3Local);
      float camDiveBeta = 0.46F * smoothstep(0.595F, 0.96F, s3Local);
      // 3D 引力波时空激波环扫过相机机身脉冲 (bhBirthProg ≈ 0.09) + 喷流破极音爆脉冲 (bhBirthProg ≈ 0.32)
      float dGw = (bhBirthProg - 0.095F) / 0.068F;
      float dJetKick = (bhBirthProg - 0.32F) / 0.065F;
      float bhShockPulse = Mth.clamp(
         (float)Math.exp(-(dGw * dGw)) * smoothstep(0.0F, 0.035F, bhBirthProg)
            + 0.52F * (float)Math.exp(-(dJetKick * dJetKick)),
         0.0F, 1.0F
      );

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
      float s3TanHalfFov = (float)Math.tan(Math.toRadians(Mth.clamp(this.spS3Fov.value, 44.0F, 92.0F) * 0.5F));

      Vector3f bhAxis = new Vector3f(-0.20F, 0.972F, 0.11F).normalize();
      if (anchor != null && anchor.blackHoleAxis() != null && anchor.blackHoleAxis().lengthSquared() > 0.01F) {
         Vector3f liveAx = new Vector3f(anchor.blackHoleAxis()).normalize();
         bhAxis.lerp(liveAx, 0.42F).normalize();
      }

      return new SpaceEvaluated(
         warpBeta, warpTravelPhase, capturePull,
         s2k.focusBoost(), s2k.landmarkIdx(), s2k.landmarkLocalU(), s2k.dossierAlpha(),
         s2Right, s2Up, s2Fwd, s2TanHalfFov,
         sanctumCamRel, sanctumAxis, sanctumRight, sanctumUp, sanFwd, sanctumTanHalfFov,
         sanctumLockProg, sanctumTearProg, sanctumLockPulse, sanctumLaserPower, sanctumImplosion,
         sanctumSpinOuter, sanctumSpinMid, sanctumSpinInner, sanctumTiltSpread, sanctumAnchorSpin, sanShot,
         vacuumBubbleRadius, vacuumWarningAlpha,
         bhCamRel, bhAxis, 0.38F,
         s3Right, s3Up, s3Fwd, s3TanHalfFov,
         bhAwaken, bhDive, ringUnlock, jetSurge, camDiveBeta, bhBirthProg, bhShockPulse, s3Shot
      );
   }

   /**
    * 计算 Act III 相机 3D 基准位置（与 {@code st_cinematic_s2_warp.glsl} 中的 {@code camRo} 完全逐像素同源）。
    */
   static Vector3f computeS2CamRo(float travelPhase, float seed01) {
      return new Vector3f(
         (float)Math.sin(travelPhase * 0.16 + seed01 * 4.0) * 0.24F,
         (float)Math.cos(travelPhase * 0.13 + seed01 * 2.5) * 0.14F,
         -travelPhase
      );
   }

   /**
    * Act III 五大深空星云/星系「超光速冲刺 → 骤刹定焦慢推特写 → 曲率再点火」运动学求值器。
    * <ul>
    *   <li>0.00..0.90：5 站巡礼（每站 0.18，约 1.40s，含 0.21s 冲刺刹入 + 0.98s 绝对清澈慢推凝视 + 0.21s 加速掠过）；</li>
    *   <li>0.90..1.00：尾段加速曲率跃迁并切出黑暗宇宙中的浑天星穹大圣殿背光剪影。</li>
    * </ul>
    */
   static S2Kinematics evalS2Showcase(float s2Local, float seed01) {
      float s = Mth.clamp(s2Local, 0.0F, 1.0F);
      if (s >= S2_TOUR_END) {
         // 尾段 1.48s：脱离 IC 5201 制动 → 清澈凝视《星际穿越》球形虫洞双爱因斯坦环与球内异宇宙 → 高速扎穿虫洞喉道
         float k = Mth.clamp((s - S2_TOUR_END) / Math.max(1.0F - S2_TOUR_END, 1.0E-4F), 0.0F, 1.0F);
         float travel;
         float beta;
         float focusBoost;
         float fovDeg;
         float rollDeg;
         if (k < 0.35F) {
            float u = k / 0.35F;
            float easeOut = 1.0F - (1.0F - u) * (1.0F - u) * (1.0F - u);
            travel = Mth.lerp(easeOut, 45.0F, 48.2F);
            beta = Mth.lerp(smoothstep(0.0F, 0.95F, u), 0.84F, 0.12F);
            focusBoost = smoothstep(0.15F, 1.0F, u) * 0.88F;
            fovDeg = Mth.lerp(easeOut, 78.0F, 50.0F);
            rollDeg = Mth.lerp(easeOut, 6.2F, -3.4F);
         } else if (k < 0.72F) {
            float u = (k - 0.35F) / 0.37F;
            travel = Mth.lerp(u, 48.2F, 50.0F);
            beta = Mth.lerp(u, 0.12F, 0.10F);
            focusBoost = 0.88F;
            fovDeg = Mth.lerp(u, 50.0F, 47.0F);
            rollDeg = Mth.lerp(u, -3.4F, 1.4F);
         } else {
            float u = (k - 0.72F) / 0.28F;
            float dive = u * u * u;
            travel = Mth.lerp(dive, 50.0F, 55.6F);
            beta = Mth.lerp(smoothstep(0.05F, 1.0F, u), 0.10F, 0.84F);
            focusBoost = 0.88F * (1.0F - smoothstep(0.0F, 0.65F, u));
            fovDeg = Mth.lerp(dive, 47.0F, 86.0F);
            rollDeg = Mth.lerp(dive, 1.4F, -8.5F);
         }
         return new S2Kinematics(travel, beta, focusBoost, 0.0F, 0.0F, rollDeg * ((float)Math.PI / 180.0F), fovDeg, -1, 0.0F, 0.0F);
      }

      int idx = Mth.clamp((int)(s / S2_STATION_SPAN), 0, S2_LANDMARKS.length - 1);
      float u = Mth.clamp((s - idx * S2_STATION_SPAN) / S2_STATION_SPAN, 0.0F, 1.0F);
      S2Landmark lm = S2_LANDMARKS[idx];

      float zIn = idx * 9.0F;
      float zObjPos = -lm.z(); // 8.5, 17.5, 26.5, 35.5, 44.5
      float zFocus0 = zObjPos - 5.95F;
      float zFocus1 = zObjPos - 4.70F;
      float zOut = (idx + 1) * 9.0F;

      float travel;
      float beta;
      float focusBoost;
      float fovDeg;
      float rollDeg;
      float rollSign = lm.placeCardRight() ? -1.0F : 1.0F;

      if (u < 0.15F) {
         float k = u / 0.15F;
         float easeOut = 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
         travel = Mth.lerp(easeOut, zIn, zFocus0);
         beta = Mth.lerp(smoothstep(0.0F, 0.92F, k), 0.86F, 0.04F);
         focusBoost = smoothstep(0.20F, 1.0F, k);
         fovDeg = Mth.lerp(easeOut, 80.0F, 52.0F);
         rollDeg = Mth.lerp(easeOut, -rollSign * 6.5F, rollSign * 3.0F);
      } else if (u < 0.85F) {
         float k = (u - 0.15F) / 0.70F;
         travel = Mth.lerp(k, zFocus0, zFocus1);
         beta = 0.04F;
         focusBoost = 1.0F;
         fovDeg = Mth.lerp(k, 52.0F, 47.0F);
         rollDeg = Mth.lerp(k, rollSign * 3.0F, rollSign * 1.0F);
      } else {
         float k = (u - 0.85F) / 0.15F;
         float easeIn = k * k * k;
         travel = Mth.lerp(easeIn, zFocus1, zOut);
         beta = Mth.lerp(smoothstep(0.08F, 1.0F, k), 0.04F, 0.86F);
         focusBoost = 1.0F - smoothstep(0.0F, 0.75F, k);
         fovDeg = Mth.lerp(easeIn, 47.0F, 80.0F);
         rollDeg = Mth.lerp(easeIn, rollSign * 1.0F, rollSign * 6.5F);
      }

      // 黄金分割转向目标：天体稳居左侧或右侧三分线大特写，另一侧留白纯净丝绒银河承托中文科普档案卡！
      Vector3f camRo = computeS2CamRo(travel, seed01);
      float aimShiftX = lm.placeCardRight() ? 1.24F : -1.24F;
      float dx = (lm.x() + aimShiftX) - camRo.x;
      float dy = (lm.y() - 0.03F) - camRo.y;
      float dz = lm.z() - camRo.z;
      float horiz = Math.max(0.25F, (float)Math.hypot(dx, -dz));
      float targetYaw = (float)Math.atan2(dx, Math.max(0.25F, -dz));
      float targetPitch = (float)Math.atan2(dy, horiz);
      float aimWeight = smoothstep(0.02F, 0.16F, u) * (1.0F - smoothstep(0.83F, 0.96F, u));

      float dossierAlpha = smoothstep(0.11F, 0.22F, u) * (1.0F - smoothstep(0.76F, 0.87F, u));
      return new S2Kinematics(
         travel, beta, focusBoost,
         targetYaw * aimWeight, targetPitch * aimWeight,
         rollDeg * ((float)Math.PI / 180.0F), fovDeg,
         idx, u, dossierAlpha
      );
   }

   /**
    * Act IV 跨宇宙真空衰变 × 新物理法则空间 × AdS 大挤压 4 机位硬切运镜：
    * <ul>
    *   <li>Shot 4A (0.00..0.20): 冲出虫洞喉道，广角仰望璀璨暖金异宇宙 (Universe-β)；</li>
    *   <li>Shot 4B (0.20..0.45): 硬切中近稳镜聚焦中心量子成核点，承托中央深红高危警报与伪真空势垒击穿；</li>
    *   <li>Shot 4C (0.45..0.76): 硬切侧前方大广角贴壁掠飞，黄金分割呈现真真空泡壁光速吞噬星海与泡内高维法则空间；</li>
    *   <li>Shot 4D (0.76..1.00): 硬切终局对称宏景，见证 AdS 大挤压曲率折叠、吸光静默与 12fps 冲击帧诞生卡冈图雅黑洞！</li>
    * </ul>
    */
   private static float[] evalSanctumTarget(float sanLocal, int shot) {
      float camX, camY, camZ, aimX, aimY, aimZ, rollDeg, fovDeg;
      if (shot == 0) {
         // Shot 4A (0.000..0.175)：穿出虫洞初临斯皮策赤红异宇宙，左侧雄踞气态巨行星与碎冰星环，右侧悬燃熔岩红巨星！
         float k = smoothstep(0.0F, 0.175F, sanLocal);
         camX = Mth.lerp(k, 0.42F, 0.06F);
         camY = Mth.lerp(k, 0.36F, 0.24F);
         camZ = Mth.lerp(k, 10.45F, 9.35F);
         aimX = Mth.lerp(k, -0.64F, -0.44F);
         aimY = Mth.lerp(k, 0.06F, 0.02F);
         aimZ = Mth.lerp(k, 1.95F, 1.65F);
         rollDeg = Mth.lerp(k, -3.4F, -1.2F);
         fovDeg = Mth.lerp(k, 59.0F, 54.0F);
      } else if (shot == 1) {
         // Shot 4B (0.175..0.362)：中近稳镜聚焦巨行星与红巨星之间的深空裂隙，承托中央极黑猩红警报与日食钻戒破核！
         float k = smoothstep(0.175F, 0.362F, sanLocal);
         camX = Mth.lerp(k, 0.10F, 0.00F);
         camY = Mth.lerp(k, 0.16F, 0.08F);
         camZ = Mth.lerp(k, 8.75F, 7.95F);
         aimX = 0.0F;
         aimY = 0.0F;
         aimZ = 0.0F;
         rollDeg = Mth.lerp(k, 1.4F, 0.0F);
         fovDeg = Mth.lerp(k, 51.0F, 47.0F);
      } else if (shot == 2) {
         // Shot 4C (0.362..0.670)：斜壁贴掠观看泡壁腰斩气态巨行星与红巨星熄灭 → 于 ~0.595 正面被泡壁撞穿 → 入泡回望漫天行星晶骸与极夜深渊！
         float k = smoothstep(0.362F, 0.670F, sanLocal);
         float afterBreach = smoothstep(0.585F, 0.670F, sanLocal);
         camX = Mth.lerp(k, -0.88F, -1.30F);
         camY = Mth.lerp(k, 0.42F, 0.22F);
         camZ = Mth.lerp(k, 8.15F, 6.68F);
         aimX = Mth.lerp(k, -0.96F, -1.22F) - 0.88F * afterBreach;
         aimY = Mth.lerp(k, -0.02F, -0.06F) - 0.06F * afterBreach;
         aimZ = Mth.lerp(k, 1.35F, 1.55F) + 0.65F * afterBreach;
         rollDeg = Mth.lerp(k, -4.6F, -2.2F);
         fovDeg = Mth.lerp(k, 57.5F, 68.5F);
      } else {
         // Shot 4D (0.670..1.000, 2.25s)：超尺度指数抽离 → 3D 赤红螺旋星系漏斗塌陷 → 临界吞光绝对死寂纯黑核（与 5A 第 0 帧零跳变对齐！）
         float crunchU = Mth.clamp((sanLocal - 0.670F) / 0.330F, 0.0F, 1.0F);
         float pull = smoothstep(0.00F, 0.18F, crunchU);
         float pullEase = 1.0F - (1.0F - pull) * (1.0F - pull) * (1.0F - pull);
         float collapse = smoothstep(0.16F, 0.84F, crunchU);
         float hush = smoothstep(0.84F, 1.00F, crunchU);
         // 距离：2.65（泡内边缘）→ 13.60（宇宙星系宏观全景）→ 9.40（随漏斗塌陷压近）→ 7.45（屏息收焦，精确对齐 5A 初始 7.45！）
         float dist = (float)Math.exp(Mth.lerp(pullEase, (float)Math.log(2.65), (float)Math.log(13.60)));
         dist = Mth.lerp(collapse, dist, 9.40F);
         dist = Mth.lerp(hush, dist, 7.45F);
         float azim = Mth.lerp(collapse, -0.22F, -0.02F) * (1.0F - hush);
         // 宏观仰角 0.34 rad 俯瞰 3D 倾斜赤红星系漏斗，末段平滑落至 0.14 rad 与 5A 初始仰角 100% 对齐！
         float elev = Mth.lerp(collapse, 0.34F, 0.19F);
         elev = Mth.lerp(hush, elev, 0.14F);
         float cosE = Mth.cos(elev);
         camX = dist * cosE * Mth.sin(azim);
         camY = dist * Mth.sin(elev);
         camZ = dist * cosE * Mth.cos(azim);
         aimX = Mth.lerp(collapse, -0.22F, 0.0F) * (1.0F - hush);
         aimY = Mth.lerp(collapse, 0.06F, 0.0F) * (1.0F - hush);
         aimZ = 0.0F;
         rollDeg = Mth.lerp(pullEase, -2.2F, 5.2F);
         rollDeg = Mth.lerp(collapse, rollDeg, 0.6F) * (1.0F - hush);
         // FOV：76° 高速抽离张力 → 56° 宏景稳定 → 46.5° 吞光死寂屏息收焦（精确对齐 5A 第 0 帧 46.5°！）
         fovDeg = Mth.lerp(pullEase, 76.0F, 56.5F);
         fovDeg = Mth.lerp(hush, fovDeg, 46.5F);
      }
      return new float[]{camX, camY, camZ, aimX, aimY, aimZ, rollDeg * ((float)Math.PI / 180.0F), fovDeg};
   }

   /**
    * Act V (Step 9.6f) 卡冈图雅超级黑洞纯物理创生与掠飞运镜：
    * <ul>
    *   <li>Shot 5A (0.000..0.595): 承接 4D 中心吞光黑核零跳变破壳 → 3D 引力波环扫镜后坐力急拉 → 吸积盘甩出与双极喷流破极 → 黄金分割凝视；</li>
    *   <li>Shot 5B (0.595..0.900): 硬切极近贴光子球 3.3 Rs 掠飞，擦过迎面切伦科夫冰青炽弧切入双极喷流；</li>
    *   <li>Shot 5C (0.900..1.000): 沿马赫激波喷流极速俯冲叠加 12fps 水墨冲云回场！</li>
    * </ul>
    */
   private static float[] evalS3Target(float s3Local, int shot, @Nullable VacuumCollapseFx.CinematicAnchor anchor) {
      float camX, camY, camZ, aimX, aimY, aimZ, rollDeg, fovDeg;
      if (shot == 0) {
         float birthU = Mth.clamp(s3Local / 0.44F, 0.0F, 1.0F);
         float recoil = smoothstep(0.015F, 0.22F, birthU);
         float recoilEase = 1.0F - (1.0F - recoil) * (1.0F - recoil) * (1.0F - recoil);
         float cruise = smoothstep(0.24F, 0.595F, s3Local);
         // 距奇点：7.45（精准承接 4D 末尾）→ 引力波轰然推退至 11.75 后坐力拉远 → 稳态缓推至 8.75 凝视巨兽！
         float dist = Mth.lerp(recoilEase, 7.45F, 11.75F);
         dist = Mth.lerp(cruise, dist, 8.75F);
         float azim = Mth.lerp(recoilEase, 0.0F, -0.24F);
         azim = Mth.lerp(cruise, azim, -0.05F);
         float elev = Mth.lerp(recoilEase, 0.14F, 0.075F);
         elev = Mth.lerp(cruise, elev, 0.115F);
         float cosE = Mth.cos(elev);
         camX = dist * cosE * Mth.sin(azim);
         camY = dist * Mth.sin(elev);
         camZ = dist * cosE * Mth.cos(azim);
         // 第 0 帧严格居中对准奇点 (0, 0) 零瞬移，随引力波推开再优雅移向黄金分割三分位展开宏伟吸积盘！
         aimX = Mth.lerp(recoilEase, 0.0F, 0.40F);
         aimX = Mth.lerp(cruise, aimX, 0.16F);
         aimY = Mth.lerp(recoilEase, 0.0F, 0.045F);
         aimY = Mth.lerp(cruise, aimY, 0.02F);
         aimZ = 0.0F;
         rollDeg = Mth.lerp(recoilEase, 0.0F, 7.8F);
         rollDeg = Mth.lerp(cruise, rollDeg, 2.4F);
         float dFov = (birthU - 0.105F) / 0.088F;
         float fovKick = (float)Math.exp(-(dFov * dFov)) * 18.0F * smoothstep(0.0F, 0.03F, birthU);
         fovDeg = Mth.lerp(recoilEase, 46.5F, 53.0F) + fovKick;
         fovDeg = Mth.lerp(cruise, fovDeg, 56.0F);
      } else {
         float k = smoothstep(0.595F, 1.00F, s3Local);
         float diveTail = smoothstep(0.82F, 1.00F, s3Local);
         float dist = (float)Math.exp(Mth.lerp(k, (float)Math.log(5.55), (float)Math.log(3.38)));
         float azim = Mth.lerp(k, -0.58F, 0.24F);
         float elev = Mth.lerp(k, 0.095F, 0.285F);
         float cosE = Mth.cos(elev);
         camX = dist * cosE * Mth.sin(azim);
         camY = dist * Mth.sin(elev);
         camZ = dist * cosE * Mth.cos(azim);
         aimX = Mth.lerp(k, -0.22F, 0.06F);
         aimY = Mth.lerp(k, 0.04F, 0.12F);
         aimZ = 0.0F;
         if (anchor != null) {
            float yawBias = Mth.clamp((float)(anchor.blackHoleCenter().x - anchor.groundCenter().x) * 0.004F, -0.09F, 0.09F);
            aimX += yawBias * (0.4F + 0.6F * diveTail);
         }
         rollDeg = Mth.lerp(k, -9.5F, -16.5F);
         fovDeg = Mth.lerp(k, 60.0F, 82.0F) + 8.0F * diveTail * diveTail;
      }
      return new float[]{camX, camY, camZ, aimX, aimY, aimZ, rollDeg * ((float)Math.PI / 180.0F), fovDeg};
   }

   static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
