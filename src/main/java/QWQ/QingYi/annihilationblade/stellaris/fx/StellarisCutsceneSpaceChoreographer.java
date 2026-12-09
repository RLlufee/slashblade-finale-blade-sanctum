package QWQ.QingYi.annihilationblade.stellaris.fx;

import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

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

   static final float S2_STATION_SPAN = 0.18F;
   static final float S2_TOUR_END = S2_STATION_SPAN * S2_LANDMARKS.length; // 0.90F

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
      // Act IV (超高精 SDF 浑天星穹大圣殿 4A/4B/4C)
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
      if (sanLocal < 0.28F) {
         return 0; // Shot 4A: 贴近外环钛银装甲桁架的极近低掠仰拍
      }
      if (sanLocal < 0.56F) {
         return 1; // Shot 4B: 侧仰中景，7 座 3D 蓝宝石棱镜塔齐射激光与 24fps 电弧
      }
      return 2;    // Shot 4C: 黄金分割非对称广角宏景 → 机械锁入 → 内爆静默 → 12fps 冲击帧！
   }

   static int resolveS3Shot(float s3Local) {
      if (s3Local < 0.48F) {
         return 0; // Shot 5A: 非对称黄金分割低仰角卡冈图雅双拱与浑天仪潮汐碎片带宏景
      }
      if (s3Local < 0.87F) {
         return 1; // Shot 5B: 贴光子球 3.3 Rs 极速掠飞 + 马赫激波双极喷流俯冲
      }
      return 2;    // Shot 5C: 12fps 日式水墨拉丝速写冲云回场！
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
         this.spSanCamX.step(san[0], omegaPos, dt);
         this.spSanCamY.step(san[1], omegaPos, dt);
         this.spSanCamZ.step(san[2], omegaPos, dt);
         this.spSanAimX.step(san[3], omegaAim, dt);
         this.spSanAimY.step(san[4], omegaAim, dt);
         this.spSanAimZ.step(san[5], omegaAim, dt);
         this.spSanRoll.step(san[6], 6.2F * pace, dt);
         this.spSanFov.step(san[7], 7.4F * pace, dt);
      }

      int s3Shot = resolveS3Shot(s3Local);
      float[] s3 = evalS3Target(s3Local, s3Shot, anchor);
      // 仅在 5A → 5B 硬切时瞬切机位；5B → 5C 保持连续俯冲冲入水墨回场！
      if ((s3Shot == 1 && this.lastS3Shot == 0) || this.lastS3Shot < 0 || s3Shot < this.lastS3Shot) {
         this.lastS3Shot = s3Shot;
         this.snapS3Target(s3);
      } else {
         this.lastS3Shot = s3Shot;
         this.spBhCamX.step(s3[0], omegaPos, dt);
         this.spBhCamY.step(s3[1], omegaPos, dt);
         this.spBhCamZ.step(s3[2], omegaPos, dt);
         this.spBhAimX.step(s3[3], omegaAim, dt);
         this.spBhAimY.step(s3[4], omegaAim, dt);
         this.spBhAimZ.step(s3[5], omegaAim, dt);
         this.spS3Roll.step(s3[6], 6.2F * pace, dt);
         this.spS3Fov.step(s3[7], 7.6F * pace, dt);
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
      // ── Act III: 五大 NASA/JWST/Hubble 深空奇观「冲刺 → 骤刹慢推特写 → 再冲刺」自由 3D 巡礼 ──
      S2Kinematics s2k = evalS2Showcase(s2Local, seed01);
      float warpBeta = s2k.warpBeta();
      float warpTravelPhase = s2k.travelPhase();
      float capturePull = isDebugS2Only
         ? smoothstep(0.90F, 1.00F, s2Local) * 0.92F
         : smoothstep(0.90F, 0.996F, s2Local);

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

      // ── Act IV: 超高精 SDF 浑天星穹大圣殿（4A 近掠桁架 → 4B 棱镜电弧 → 4C 宏景锁入 + 内爆吸光 + 12fps 冲击帧） ──
      int sanShot = resolveSanctumShot(sanLocal);
      float sanctumLockProg = smoothstep(0.02F, 0.64F, sanLocal);
      float lockEase = 1.0F - (float)Math.pow(1.0F - sanctumLockProg, 2.8);
      float sanctumTiltSpread = 1.0F - lockEase;

      float dLock = (sanLocal - 0.64F) / 0.055F;
      float sanctumLockPulse = (float)Math.exp(-(dLock * dLock)) * smoothstep(0.55F, 0.64F, sanLocal);
      float sanctumLaserPower = smoothstep(0.24F, 0.56F, sanLocal) * (1.0F - 0.20F * smoothstep(0.92F, 1.0F, sanLocal));
      // 0.76..0.90 真空吸光内爆蓄力（暗化外光、尖核极度压缩），0.90 炸裂撕开奇点视界！
      float sanctumImplosion = smoothstep(0.75F, 0.895F, sanLocal) * (1.0F - smoothstep(0.905F, 0.96F, sanLocal));
      float sanctumTearProg = smoothstep(0.60F, 0.96F, sanLocal);

      float spinRamp = (1.0F - 0.86F * lockEase);
      float sanctumSpinOuter = sanLocal * 0.95F;
      float sanctumSpinMid = -sanLocal * (3.2F * spinRamp + 0.30F);
      float sanctumSpinInner = sanLocal * (4.8F * spinRamp + 0.42F);
      float sanctumAnchorSpin = sanLocal * 0.38F;

      Vector3f sanctumCamRel = new Vector3f(this.spSanCamX.value, this.spSanCamY.value, this.spSanCamZ.value);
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

      // ── Act V: 卡冈图雅超级黑洞（5A 非对称低仰角宏景 → 5B 硬切贴光子球掠飞 & 极轴喷流 → 5C 水墨冲云回场） ──
      int s3Shot = resolveS3Shot(s3Local);
      float bhAwaken = smoothstep(0.0F, 0.14F, s3Local);
      float ringUnlock = smoothstep(0.02F, 0.24F, s3Local);
      float bhDive = smoothstep(0.46F, 0.98F, s3Local);
      float jetSurge = 0.62F + 1.25F * smoothstep(0.32F, 0.88F, s3Local);
      float camDiveBeta = 0.44F * smoothstep(0.48F, 0.96F, s3Local);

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
         bhCamRel, bhAxis, 0.38F,
         s3Right, s3Up, s3Fwd, s3TanHalfFov,
         bhAwaken, bhDive, ringUnlock, jetSurge, camDiveBeta, s3Shot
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
         float k = Mth.clamp((s - S2_TOUR_END) / Math.max(1.0F - S2_TOUR_END, 1.0E-4F), 0.0F, 1.0F);
         float travel = Mth.lerp(k, 45.0F, 52.8F);
         float beta = Mth.lerp(smoothstep(0.18F, 1.0F, k), 0.88F, 0.44F);
         float rollDeg = Mth.lerp(k, 6.5F, -4.2F);
         float fovDeg = Mth.lerp(k, 82.0F, 64.0F);
         return new S2Kinematics(travel, beta, 0.0F, 0.0F, 0.0F, rollDeg * ((float)Math.PI / 180.0F), fovDeg, -1, 0.0F, 0.0F);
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
    * Act IV 浑天星穹大圣殿 3 机位硬切运镜：
    * <ul>
    *   <li>Shot 4A (0.00..0.28): 贴近外环钛银装甲桁架、磁力卡钳与微光观测窗的极近低掠滑翔特写；</li>
    *   <li>Shot 4B (0.28..0.56): 硬切侧仰中景，饱览 7 座 3D 蓝宝石棱镜塔依次亮起并射出激光与 24fps 电弧；</li>
    *   <li>Shot 4C (0.56..1.00): 硬切黄金分割非对称广角宏景，见证机械锁入、穿隙体积光万丈与奇点内爆！</li>
    * </ul>
    */
   private static float[] evalSanctumTarget(float sanLocal, int shot) {
      float camX, camY, camZ, aimX, aimY, aimZ, rollDeg, fovDeg;
      if (shot == 0) {
         // Shot 4A：贴外环边缘近场掠飞（离外环装甲仅 ~2.0 单位！尽显倒角桁架、软阴影与观测窗巨物感！）
         float k = smoothstep(0.0F, 0.28F, sanLocal);
         float dist = Mth.lerp(k, 7.15F, 6.25F);
         float azim = Mth.lerp(k, -0.72F, -0.34F);
         float elev = Mth.lerp(k, 0.14F, 0.23F);
         float cosE = Mth.cos(elev);
         camX = dist * cosE * Mth.sin(azim);
         camY = dist * Mth.sin(elev);
         camZ = dist * cosE * Mth.cos(azim);
         aimX = Mth.lerp(k, -1.65F, -0.85F);
         aimY = Mth.lerp(k, 0.15F, 0.05F);
         aimZ = Mth.lerp(k, 0.90F, 0.35F);
         rollDeg = Mth.lerp(k, -14.0F, -7.5F);
         fovDeg = Mth.lerp(k, 48.0F, 52.0F);
      } else if (shot == 1) {
         // Shot 4B：高位斜俯中景（外环弧线优雅落于画幅下方，3D 蓝宝石棱镜塔、星金聚焦爪与 24fps 电弧零遮挡尽收眼底！）
         float k = smoothstep(0.28F, 0.56F, sanLocal);
         float dist = Mth.lerp(k, 8.65F, 7.80F);
         float azim = Mth.lerp(k, 0.54F, 0.24F);
         float elev = Mth.lerp(k, 0.42F, 0.30F);
         float cosE = Mth.cos(elev);
         camX = dist * cosE * Mth.sin(azim);
         camY = dist * Mth.sin(elev);
         camZ = dist * cosE * Mth.cos(azim);
         aimX = Mth.lerp(k, 0.35F, 0.08F);
         aimY = Mth.lerp(k, -0.18F, -0.06F);
         aimZ = 0.0F;
         rollDeg = Mth.lerp(k, 9.5F, 4.2F);
         fovDeg = Mth.lerp(k, 52.0F, 56.0F);
      } else {
         // Shot 4C：黄金分割非对称广角史诗宏景 → 锁入微推进 → 内爆瞬间轻微拉焦压迫感！
         float k = smoothstep(0.56F, 1.00F, sanLocal);
         float imp = smoothstep(0.75F, 0.90F, sanLocal);
         float dist = Mth.lerp(k, 11.80F, 9.45F) - 0.85F * imp;
         float azim = Mth.lerp(k, -0.26F, 0.04F);
         float elev = Mth.lerp(k, 0.25F, 0.14F);
         float cosE = Mth.cos(elev);
         camX = dist * cosE * Mth.sin(azim);
         camY = dist * Mth.sin(elev);
         camZ = dist * cosE * Mth.cos(azim);
         // 黄金分割构图偏移（主体略偏右三分线，留白深空银河与右侧穿隙光束，内爆时收回正中！）
         aimX = Mth.lerp(k, -0.52F, -0.08F) * (1.0F - 0.75F * imp);
         aimY = Mth.lerp(k, 0.16F, 0.02F);
         aimZ = 0.0F;
         rollDeg = Mth.lerp(k, -6.8F, 2.2F);
         fovDeg = Mth.lerp(k, 58.0F, 54.0F) + 9.0F * imp * imp;
      }
      return new float[]{camX, camY, camZ, aimX, aimY, aimZ, rollDeg * ((float)Math.PI / 180.0F), fovDeg};
   }

   /**
    * Act V 卡冈图雅超级黑洞多拍运镜：
    * <ul>
    *   <li>Shot 5A (0.00..0.48): 黄金分割非对称低仰角宏伟宽幅凝视（双拱吸积盘 + 浑天仪潮汐碎片带 + 4K 引力透镜银河）；</li>
    *   <li>Shot 5B (0.48..0.87): 硬切极近贴光子球 3.3 Rs 掠飞，擦过迎面切伦科夫冰青炽弧切入双极喷流；</li>
    *   <li>Shot 5C (0.87..1.00): 沿马赫激波喷流极速俯冲叠加 12fps 水墨冲云回场！</li>
    * </ul>
    */
   private static float[] evalS3Target(float s3Local, int shot, @Nullable VacuumCollapseFx.CinematicAnchor anchor) {
      float camX, camY, camZ, aimX, aimY, aimZ, rollDeg, fovDeg;
      if (shot == 0) {
         float k = smoothstep(0.0F, 0.48F, s3Local);
         float dist = Mth.lerp(k, 11.40F, 8.75F);
         float azim = Mth.lerp(k, -0.26F, -0.05F);
         float elev = Mth.lerp(k, 0.072F, 0.115F);
         float cosE = Mth.cos(elev);
         camX = dist * cosE * Mth.sin(azim);
         camY = dist * Mth.sin(elev);
         camZ = dist * cosE * Mth.cos(azim);
         // 黄金分割构图偏移：黑洞略居画框左三分线，右侧展开绵长暗尘熔金吸积盘与潮汐残骸弧！
         aimX = Mth.lerp(k, 0.44F, 0.16F);
         aimY = Mth.lerp(k, 0.05F, 0.02F);
         aimZ = 0.0F;
         rollDeg = Mth.lerp(k, 8.2F, 2.5F);
         fovDeg = Mth.lerp(k, 52.0F, 56.0F);
      } else {
         float k = smoothstep(0.48F, 1.00F, s3Local);
         float diveTail = smoothstep(0.76F, 1.00F, s3Local);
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
