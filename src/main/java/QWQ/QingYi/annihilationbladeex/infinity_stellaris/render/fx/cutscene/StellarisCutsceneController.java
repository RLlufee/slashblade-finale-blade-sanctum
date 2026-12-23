package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.cutscene;

import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.network.ModNetwork;
import QWQ.QingYi.annihilationbladeex.network.SaCutsceneSkipPacket;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineCutsceneBridge;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.AudioSilencer;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.pattern.SevenStarPattern;
import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.vacuum.VacuumCollapseFx;
/**
 * SA「真空衰变·坍缩」23.0s 跨宇宙五幕双栖史诗导演过场总控制器（定型 外部 .ogg 多轨混音版）。
 * <p>
 * 统筹前段真 3D 实景导演镜头（{@link StellarisDirectorCamera} + {@link StellarisCutsceneStageRenderer}：
 * 0~20t 剑主降世特写 → 20~32t 高空斜俯全景 → 32~44t 垂直冲云升维）与中后段四幕独立深空光线追踪
 * （44~460t：S1 破云七星与星球假真空泡 → S2 五大 NASA 天体巡礼与物理球形虫洞 → Act IV 斯皮策赤红异宇宙真空衰变与 3D 星系漏斗 AdS 塌陷 →
 * Act V 卡冈图雅黑洞纯物理创生与 5C 水墨冲云回场），并于 460t（23.00s）无缝归还玩家自由操控迎接高潮齐射与最终清算；
 * 支持 {@code SPACE_ONLY_9S} 纯太空档位（保留配置枚举名向后兼容）与 ESC 零残留瞬时跳过。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisCutsceneController {
   public static final StellarisCutsceneController INSTANCE = new StellarisCutsceneController();

   /** 行星物理基准半径（km）与大气层高度（km），与 st_sky_lut / st_cinematic_s1 严格同源。 */
   public static final float PLANET_RADIUS_KM = 6360.0F;
   public static final float ATMO_HEIGHT_KM = 100.0F;

   /** 实战双栖过场总窗口（与 SevenStarPattern 严格锁步：0 ~ 460t = 23.00s，44t 破云入太空）。 */
   public static final float LIVE_START_STORY_TICK = 0.0F;
   public static final float LIVE_SPACE_START_TICK = (float)SevenStarPattern.TICK_SPACE_ENTRY; // 44t
   public static final float LIVE_END_STORY_TICK = (float)SevenStarPattern.TICK_CINEMATIC_END; // 460t
   public static final float LIVE_DURATION_TICKS = LIVE_END_STORY_TICK - LIVE_START_STORY_TICK;

   /** 调试与实战标准时长（秒）。 */
   public static final float FULL_LIVE_DURATION_SEC = 23.00F;
   private static final float FULL_SLOW_DURATION_SEC = 28.00F;
   private static final float STAGE_ONLY_DURATION_SEC = 3.60F;
   private static final float S1_SLOW_DURATION_SEC = 5.40F;
   private static final float S2_SLOW_DURATION_SEC = 14.50F;
   private static final float SANCTUM_SLOW_DURATION_SEC = 12.50F;
   private static final float S3_SLOW_DURATION_SEC = 8.50F;

   private static final float FADE_IN_SEC = 0.24F;
   private static final float FADE_OUT_SEC = 0.36F;
   private static final float ESC_DEBOUNCE_SEC = 0.10F;
   private static final float SKIP_FADE_SEC = 0.20F;

   /** 导演过场运行模式。 */
   public enum PlayMode {
      IDLE("IDLE", false, false, false),
      LIVE_SA("LIVE-23S", true, false, true),
      LIVE_SPACE_ONLY("SPACE-23S", true, false, false),
      DEBUG_FULL_SLOW("FULL-SLOW", true, true, true),
      DEBUG_FULL_FAST("FULL-23S", true, false, true),
      DEBUG_SPACE_ONLY("SPACE-23S", true, false, false),
      DEBUG_STAGE_ONLY("3D-STAGE", false, false, true),
      DEBUG_S1_SLOW("S1-SLOW", false, true, false),
      DEBUG_S2_SLOW("S2-SLOW", false, true, false),
      DEBUG_SANCTUM_SLOW("DECAY", false, true, false),
      DEBUG_S3_SLOW("S3-SLOW", false, true, false);

      public final String tag;
      public final boolean fullMultiAct;
      public final boolean slowMotion;
      public final boolean usesDirectorCamera;

      PlayMode(String tag, boolean fullMultiAct, boolean slowMotion, boolean usesDirectorCamera) {
         this.tag = tag;
         this.fullMultiAct = fullMultiAct;
         this.slowMotion = slowMotion;
         this.usesDirectorCamera = usesDirectorCamera;
      }
   }

   /** 5 幕动态演播阶段（用于 2.39:1 黑边精密天文遥测与调试 HUD）。 */
   public enum ActPhase {
      REAL_CLOSEUP("ACT-I-3D"),
      REAL_ASCENT("ACT-II-3D"),
      S1_PLANET_IGNITE("ACT-II-ORBIT"),
      S2_GALAXY_WARP("ACT-III-WARP"),
      S3_ARMILLARY_SANCTUM("ACT-IV-DECAY"),
      S4_BLACKHOLE_DIVE("ACT-V-GARGANTUA");

      public final String tag;

      ActPhase(String tag) {
         this.tag = tag;
      }
   }

   /** 四维度自适应视觉变体编号（与着色器 envVariant 0..3 严格一致）。 */
   public enum EnvVariant {
      OVERWORLD_OPEN(0, "OVERWORLD"),
      CAVE_ENCLOSED(1, "CAVE"),
      NETHER_CAVERN(2, "NETHER"),
      END_VOID(3, "END");

      public final int code;
      public final String tag;

      EnvVariant(int code, String tag) {
         this.code = code;
         this.tag = tag;
      }
   }

   /** 后期光学参数快照（供 st_cinematic_godrays 与 st_cinematic_composite 消费）。 */
   public record CinemaPost(
      float exposure,
      float punchyContrast,
      float filmGrain,
      float bloomWeight,
      float streakWeight,
      float lensGhostWeight,
      float vignetteWeight,
      float desaturate,
      float ray0U,
      float ray0V,
      float ray0Strength,
      float ray0Decay,
      float ray0R,
      float ray0G,
      float ray0B,
      float ray0Reach,
      float ray1U,
      float ray1V,
      float ray1Strength,
      float ray1Decay,
      float ray1R,
      float ray1G,
      float ray1B,
      float ray1Reach,
      float rayThreshold,
      float impactStrength,
      int impactMode,
      float impactInkProgress,
      float impactAccentR,
      float impactAccentG,
      float impactAccentB,
      float impactTear,
      float centerU,
      float centerV
   ) implements EngineCutsceneBridge.CinemaPostSpec {
      public static final CinemaPost DEFAULT = new CinemaPost(
         1.05F, 0.14F, 0.014F,
         0.52F, 0.42F, 0.22F, 0.30F, 0.0F,
         0.5F, 0.5F, 0.0F, 0.96F, 0.60F, 0.90F, 1.0F, 0.88F,
         0.5F, 0.5F, 0.0F, 0.94F, 1.0F, 0.80F, 0.48F, 0.72F,
         0.38F,
         0.0F, 0, 0.0F, 0.22F, 0.88F, 1.0F, 0.0F,
         0.5F, 0.5F
      );
   }

   /** 3D 空间反投影至屏幕的战术天文动态锁定框标签。 */
   public record HudTag(
      String title,
      String subtitle,
      float screenU,
      float screenV,
      float alpha,
      float boxRadiusPx,
      int accentRgb,
      boolean locked
   ) {
   }

   /** Act III 真实深空星云/星系特写巡礼中文科普档案卡快照。 */
   public record LandmarkDossier(
      int index,
      int total,
      String shortCode,
      String nameKey,
      String metaKey,
      String descKey,
      String scaleLabel,
      float alpha,
      float localProgress,
      boolean placeRight,
      float anchorScreenU,
      float anchorScreenV,
      int accentRgb
   ) {
   }

   /** 每帧向着色器、管线与调试 HUD 发布的不可变四幕深空 + 实景双栖导演镜头快照。 */
   public record FrameSnapshot(
      boolean active,
      PlayMode mode,
      ActPhase actPhase,
      EnvVariant envVariant,
      float totalProgress,
      float spaceProgress,
      float s1Progress,
      float s1Weight,
      float s2Weight,
      float sanctumWeight,
      float s3Weight,
      float opacity,
      float letterboxAmount,
      float cloudBreakBurst,
      float pillarSurge,
      float speedNorm,
      float warpPull,
      float warpBeta,
      float warpTravelPhase,
      float capturePull,
      Vector3f s2CamRight,
      Vector3f s2CamUp,
      Vector3f s2CamForward,
      float s2TanHalfFov,
      Vector3f sanctumCamRel,
      Vector3f sanctumAxis,
      Vector3f sanctumCamRight,
      Vector3f sanctumCamUp,
      Vector3f sanctumCamForward,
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
      float bhAwaken,
      float bhDive,
      float ringUnlock,
      float jetSurge,
      float camDiveBeta,
      float handoffFlash,
      float handoffDarkVeil,
      float handoffZoomBlur,
      float handoffAberration,
      float camLocalXKm,
      float camLocalYKm,
      float camLocalZKm,
      float camRadialAltKm,
      float tanHalfFov,
      float fovDeg,
      Vector3f camRight,
      Vector3f camUp,
      Vector3f camForward,
      Vector3f s3CamRight,
      Vector3f s3CamUp,
      Vector3f s3CamForward,
      float s3TanHalfFov,
      Vector3f bhCamRel,
      Vector3f bhAxis,
      float ringTiltRad,
      Vector3f sunDirWorld,
      float sunIntensity,
      float seed01,
      float timeSec,
      float[] starSitesPacked,
      float[] ringSiteAngles,
      float sanctumImplosion,
      int shotId,
      CinemaPost cinemaPost,
      List<HudTag> hudTags,
      float s2FocusBoost,
      float totalDurationSec,
      @Nullable LandmarkDossier landmarkDossier,
      float vacuumBubbleRadius,
      float vacuumWarningAlpha,
      float bhBirthProg,
      float bhShockPulse
   ) implements EngineCutsceneBridge.CutsceneSnapshot {
      public float wormholeProg() { return this.capturePull; }
      public float nucleationProg() { return this.sanctumLockProg; }
      public float bubbleExpandProg() { return this.sanctumTearProg; }
      public float breachPulse() { return this.sanctumLockPulse; }
      public float newLawMix() { return this.sanctumLaserPower; }
      public float bigCrunchProg() { return this.sanctumSpinOuter; }
      public float universePhase() { return this.sanctumSpinMid; }
      public float highDimPhase() { return this.sanctumSpinInner; }
      public float decayShotFloat() { return this.sanctumTiltSpread; }
      public float wallBreachPulse() { return this.sanctumAnchorSpin; }
   }

   private PlayMode mode = PlayMode.IDLE;
   private EnvVariant envVariant = EnvVariant.OVERWORLD_OPEN;
   private long seed = 0x57E11A21L;
   private float seed01 = 0.37F;
   private float durationSec = FULL_SLOW_DURATION_SEC;
   private float elapsedSec;
   private float skipFadeRemainingSec;
   private boolean skipping;
   private long lastFrameNs;

   private WeakReference<VacuumCollapseFx> boundSaRef = new WeakReference<>(null);
   private WeakReference<VacuumCollapseFx> lastConsumedSaRef = new WeakReference<>(null);
   private boolean audioIsolatedByCutscene;
   private final StellarisCutsceneAudioDirector audioDirector = new StellarisCutsceneAudioDirector();
   private float postHandoffFogRemainingSec;

   private final StellarisCutsceneChoreographer choreographer = new StellarisCutsceneChoreographer(this.seed);

   private volatile FrameSnapshot latestSnapshot;
   private volatile float cachedOpacity;
   private volatile float cachedLetterbox;
   private volatile float cachedAltKm;
   private volatile float cachedFogWeight;
   private volatile boolean cachedSaLocked;

   private StellarisCutsceneController() {
   }

   /** 供 `/stellaris debug test cutscene full|slow|fast` 启动完整 23.0s / 28.0s 双栖五幕演练。 */
   public boolean startDebugFull(boolean slowMotion, @Nullable EnvVariant forcedEnv, long castSeed) {
      if (!EngineShaders.cutsceneFullReady() || !EnginePipeline.INSTANCE.active()) {
         return false;
      }
      this.releaseRuntimeBindings(false);
      this.mode = slowMotion ? PlayMode.DEBUG_FULL_SLOW : PlayMode.DEBUG_FULL_FAST;
      this.envVariant = forcedEnv != null ? forcedEnv : detectCurrentEnvironment();
      this.initDirectorSessionForLocalPlayer(this.envVariant, castSeed);
      this.beginPlaybackCore(castSeed, slowMotion ? FULL_SLOW_DURATION_SEC : FULL_LIVE_DURATION_SEC, 0.0F, true, slowMotion, 0.0F);
      return true;
   }

   /** 供 `/stellaris debug test cutscene spaceonly` 启动 23.0s 纯深空四幕演练（零 3D 镜头接管）。 */
   public boolean startDebugSpaceOnly(@Nullable EnvVariant forcedEnv, long castSeed) {
      if (!EngineShaders.cutsceneFullReady() || !EnginePipeline.INSTANCE.active()) {
         return false;
      }
      this.releaseRuntimeBindings(false);
      this.mode = PlayMode.DEBUG_SPACE_ONLY;
      this.envVariant = forcedEnv != null ? forcedEnv : detectCurrentEnvironment();
      this.beginPlaybackCore(castSeed, FULL_LIVE_DURATION_SEC, 0.0F, true, false, 0.05F);
      return true;
   }

   /** 供 `/stellaris debug test cutscene stage` 启动 3.6s 独立真 3D 实景导演镜头 + 舞台几何审片。 */
   public boolean startDebugStage(long castSeed) {
      if (!EnginePipeline.INSTANCE.active()) {
         return false;
      }
      this.releaseRuntimeBindings(false);
      this.mode = PlayMode.DEBUG_STAGE_ONLY;
      this.envVariant = detectCurrentEnvironment();
      this.initDirectorSessionForLocalPlayer(this.envVariant, castSeed);
      this.beginPlaybackCore(castSeed, STAGE_ONLY_DURATION_SEC, 0.0F, false, false, 0.0F);
      return true;
   }

   /** 供 `/stellaris debug test cutscene s1` 启动 Act II S1 破云七星与星球假真空泡单幕慢赏。 */
   public boolean startDebugS1(@Nullable EnvVariant forcedEnv, long castSeed) {
      if (!EngineShaders.cutsceneS1Ready() || !EnginePipeline.INSTANCE.active()) {
         return false;
      }
      this.releaseRuntimeBindings(false);
      this.mode = PlayMode.DEBUG_S1_SLOW;
      this.envVariant = forcedEnv != null ? forcedEnv : detectCurrentEnvironment();
      this.beginPlaybackCore(castSeed, S1_SLOW_DURATION_SEC, 0.0F, false, false, 0.05F);
      return true;
   }

   /** 供 `/stellaris debug test cutscene s2` 启动 Act III 跨星系超光速光行差跃迁单幕慢赏。 */
   public boolean startDebugS2(@Nullable EnvVariant forcedEnv, long castSeed) {
      if (!EngineShaders.cutsceneS2Ready() || !EnginePipeline.INSTANCE.active()) {
         return false;
      }
      this.releaseRuntimeBindings(false);
      this.mode = PlayMode.DEBUG_S2_SLOW;
      this.envVariant = forcedEnv != null ? forcedEnv : detectCurrentEnvironment();
      this.beginPlaybackCore(castSeed, S2_SLOW_DURATION_SEC, 0.0F, false, false, 0.05F);
      return true;
   }

   /** 供 `/stellaris debug test cutscene decay|sanctum` 启动 Act IV 异宇宙真空衰变与 AdS 大挤压单幕慢赏。 */
   public boolean startDebugDecay(@Nullable EnvVariant forcedEnv, long castSeed) {
      return this.startDebugSanctum(forcedEnv, castSeed);
   }

   public boolean startDebugSanctum(@Nullable EnvVariant forcedEnv, long castSeed) {
      if (!EngineShaders.cutsceneSanctumReady() || !EnginePipeline.INSTANCE.active()) {
         return false;
      }
      this.releaseRuntimeBindings(false);
      this.mode = PlayMode.DEBUG_SANCTUM_SLOW;
      this.envVariant = forcedEnv != null ? forcedEnv : detectCurrentEnvironment();
      this.beginPlaybackCore(castSeed, SANCTUM_SLOW_DURATION_SEC, 0.0F, false, false, 0.05F);
      return true;
   }

   /** 供 `/stellaris debug test cutscene s3` 启动 Act V 卡冈图雅黑洞贴光子球掠飞单幕慢赏。 */
   public boolean startDebugS3(@Nullable EnvVariant forcedEnv, long castSeed) {
      if (!EngineShaders.cutsceneS3Ready() || !EnginePipeline.INSTANCE.active()) {
         return false;
      }
      this.releaseRuntimeBindings(false);
      this.mode = PlayMode.DEBUG_S3_SLOW;
      this.envVariant = forcedEnv != null ? forcedEnv : detectCurrentEnvironment();
      this.beginPlaybackCore(castSeed, S3_SLOW_DURATION_SEC, 0.0F, false, false, 0.05F);
      return true;
   }

   private void initDirectorSessionForLocalPlayer(EnvVariant env, long castSeed) {
      Minecraft mc = Minecraft.getInstance();
      Player player = mc.player;
      int casterId = player != null ? player.getId() : -1;
      Vec3 center = player != null ? player.position() : Vec3.ZERO;
      boolean enclosed = env == EnvVariant.CAVE_ENCLOSED || env == EnvVariant.NETHER_CAVERN;
      float clearance = enclosed ? 18.0F : 128.0F;
      float cloudBaseRelY = enclosed ? 24.0F : 64.0F;
      StellarisDirectorCamera.INSTANCE.beginSession(casterId, center, 64.0F, clearance, cloudBaseRelY, enclosed, castSeed);
   }

   /** 实战自动挂钩本地施法者 SA（storyTick 0 ~ 460t = 23.00s）。 */
   private void startLiveForSa(VacuumCollapseFx sa, float initialStoryTick, ModConfig.SaCinematicMode cfgMode) {
      this.releaseRuntimeBindings(false);
      this.boundSaRef = new WeakReference<>(sa);
      this.lastConsumedSaRef = new WeakReference<>(sa);
      this.cachedSaLocked = true;
      boolean spaceOnly = cfgMode == ModConfig.SaCinematicMode.SPACE_ONLY_9S;
      this.mode = spaceOnly ? PlayMode.LIVE_SPACE_ONLY : PlayMode.LIVE_SA;
      this.envVariant = StellarisCutsceneChoreographer.mapEnvKind(sa.environmentKind());
      VacuumCollapseFx.CinematicAnchor anchor = sa.snapshotCinematicAnchor(0.0F);
      if (!spaceOnly) {
         boolean enclosed = anchor.environmentKind() == VacuumCollapseFx.EnvironmentKind.CAVE_ENCLOSED
            || anchor.environmentKind() == VacuumCollapseFx.EnvironmentKind.NETHER_CAVERN;
         StellarisDirectorCamera.INSTANCE.beginSession(
            anchor.casterId(),
            anchor.groundCenter(),
            anchor.zoneRadius(),
            anchor.ceilingClearance(),
            anchor.cloudBaseRelY(),
            enclosed,
            anchor.seed()
         );
      }
      float initU = Mth.clamp((initialStoryTick - LIVE_START_STORY_TICK) / LIVE_DURATION_TICKS, 0.0F, 0.12F);
      float initSpaceU = spaceOnly ? initU : 0.0F;
      this.beginPlaybackCore(anchor.seed(), FULL_LIVE_DURATION_SEC, initSpaceU, true, false, spaceOnly ? 0.05F : 0.0F);
      this.elapsedSec = initU * FULL_LIVE_DURATION_SEC;
   }

   private void beginPlaybackCore(
      long castSeed,
      float durSec,
      float initialSpaceU,
      boolean withScoreAndIso,
      boolean slowScore,
      float initialOpacity
   ) {
      EngineCutsceneBridge.notifyDirectorActivated(EngineCutsceneBridge.DEFAULT_DIRECTOR_ID);
      this.seed = castSeed;
      this.seed01 = (float)(Math.abs(castSeed ^ (castSeed >>> 23)) % 10000L) / 10000.0F;
      this.durationSec = Math.max(0.4F, durSec);
      this.elapsedSec = 0.0F;
      this.skipping = false;
      this.skipFadeRemainingSec = 0.0F;
      this.postHandoffFogRemainingSec = 0.0F;
      this.lastFrameNs = System.nanoTime();
      this.choreographer.rebuildStarSites(castSeed);
      this.choreographer.snapAllSprings(this.mode, this.envVariant, this.seed01, initialSpaceU);
      this.cachedOpacity = initialOpacity;
      this.cachedLetterbox = 0.05F;
      this.cachedAltKm = 2.2F;
      this.cachedFogWeight = initialOpacity > 0.01F ? 0.40F : 0.0F;

      // 双栖模式在 0~40t 实景阶段不提前硬隔离战场声，仅直入太空模式在首帧开启隔离
      if (withScoreAndIso && !this.mode.usesDirectorCamera) {
         AudioSilencer.setCutsceneIsolation(true);
         this.audioIsolatedByCutscene = true;
      }
      float spaceDurSec = this.mode.usesDirectorCamera
         ? (this.durationSec * ((LIVE_END_STORY_TICK - 40.0F) / LIVE_END_STORY_TICK))
         : this.durationSec;
      this.audioDirector.start(this.mode, withScoreAndIso, spaceDurSec);

      this.latestSnapshot = this.choreographer.buildSnapshot(
         this.mode, this.envVariant, this.seed01, this.elapsedSec, this.durationSec, 0.0F, initialSpaceU,
         initialOpacity, 0.05F, StellarisDirectorCamera.INSTANCE.stage(), null
      );
   }

   public boolean tryConsumeEscSkip() {
      if (this.mode == PlayMode.IDLE || this.skipping) {
         return false;
      }
      if (this.elapsedSec < ESC_DEBOUNCE_SEC) {
         return true;
      }
      boolean notifyServer = (this.mode == PlayMode.LIVE_SA || this.mode == PlayMode.LIVE_SPACE_ONLY)
         && Minecraft.getInstance().getConnection() != null;
      this.requestSkip();
      if (notifyServer) {
         ModNetwork.sendSaCutsceneSkip(SaCutsceneSkipPacket.SA_STELLARIS_VACUUM_DECAY);
      }
      return true;
   }

   /** 仅在本地平滑淡出退出过场（供抢占/调试命令复用，不向服务端发送跳过包）。 */
   public void skipLocally() {
      this.requestSkip();
   }

   public void requestSkip() {
      if (this.mode == PlayMode.IDLE || this.skipping) {
         return;
      }
      // 立即解除 3D 导演镜头与鼠标锁定，确保按 ESC 后 0ms 瞬时归还操控手感
      StellarisDirectorCamera.INSTANCE.deactivate();
      this.skipping = true;
      this.skipFadeRemainingSec = SKIP_FADE_SEC;
      this.postHandoffFogRemainingSec = 0.35F;
      this.audioDirector.fadeOutAll(0.18F);
      if (this.audioIsolatedByCutscene) {
         AudioSilencer.setCutsceneIsolation(false);
         this.audioIsolatedByCutscene = false;
      }
   }

   public void clear() {
      this.releaseRuntimeBindings(true);
      this.mode = PlayMode.IDLE;
      this.elapsedSec = 0.0F;
      this.skipping = false;
      this.skipFadeRemainingSec = 0.0F;
      this.postHandoffFogRemainingSec = 0.0F;
      this.lastFrameNs = 0L;
      this.cachedOpacity = 0.0F;
      this.cachedLetterbox = 0.0F;
      this.cachedAltKm = 0.0F;
      this.cachedFogWeight = 0.0F;
      this.cachedSaLocked = false;
      this.latestSnapshot = null;
      this.lastConsumedSaRef = new WeakReference<>(null);
   }

   private void releaseRuntimeBindings(boolean hardAudioStop) {
      StellarisDirectorCamera.INSTANCE.deactivate();
      VacuumCollapseFx bound = this.boundSaRef.get();
      if (bound != null) {
         bound.setCinematicSuppression(0.0F);
      }
      this.boundSaRef = new WeakReference<>(null);
      this.cachedSaLocked = false;
      this.audioDirector.stopAll(hardAudioStop);
      if (this.audioIsolatedByCutscene) {
         AudioSilencer.setCutsceneIsolation(false);
         this.audioIsolatedByCutscene = false;
      }
   }

   public boolean isActive() {
      return this.mode != PlayMode.IDLE;
   }

   public PlayMode mode() {
      return this.mode;
   }

   public EnvVariant envVariant() {
      return this.envVariant;
   }

   public float currentOpacity() {
      return this.cachedOpacity;
   }

   public float currentLetterbox() {
      return this.cachedLetterbox;
   }

   public float currentAltKm() {
      return this.cachedAltKm;
   }

   public boolean isSaLocked() {
      return this.cachedSaLocked && (this.mode == PlayMode.LIVE_SA || this.mode == PlayMode.LIVE_SPACE_ONLY);
   }

   @Nullable
   public FrameSnapshot latestSnapshot() {
      return this.latestSnapshot;
   }

   public boolean shouldHideFirstPersonHand() {
      return this.mode != PlayMode.IDLE && (this.cachedOpacity > 0.30F || StellarisDirectorCamera.INSTANCE.isDetachedActive());
   }

   public boolean shouldSuppressHud() {
      return this.mode != PlayMode.IDLE
         && (this.cachedOpacity > 0.14F || this.cachedLetterbox > 0.14F || StellarisDirectorCamera.INSTANCE.isActive());
   }

   @Nullable
   public FrameSnapshot advanceRenderFrame() {
      return this.advanceRenderFrame(0.0F);
   }

   @Nullable
   public FrameSnapshot advanceRenderFrame(float partialTick) {
      Minecraft mc = Minecraft.getInstance();
      boolean paused = mc.isPaused();
      long nowNs = System.nanoTime();
      float dt = 0.0F;
      if (!paused && this.lastFrameNs != 0L) {
         dt = Math.max(0.0F, Math.min(0.06F, (nowNs - this.lastFrameNs) / 1.0E9F));
      }
      this.lastFrameNs = nowNs;

      if (this.postHandoffFogRemainingSec > 0.0F && !paused) {
         this.postHandoffFogRemainingSec = Math.max(0.0F, this.postHandoffFogRemainingSec - dt);
      }

      if (this.mode == PlayMode.IDLE && !paused) {
         this.tryAutoAttachLiveSa(partialTick);
      }

      if (this.mode == PlayMode.IDLE) {
         this.cachedOpacity = 0.0F;
         this.cachedLetterbox = 0.0F;
         this.cachedFogWeight = Mth.clamp(this.postHandoffFogRemainingSec / 0.45F, 0.0F, 1.0F);
         this.latestSnapshot = null;
         return null;
      }

      if (!paused) {
         this.elapsedSec += dt;
      }

      VacuumCollapseFx.CinematicAnchor liveAnchor = null;
      float totalU;
      float spaceU;
      float spaceOpacity;
      float targetLetterbox;

      if (this.mode == PlayMode.LIVE_SA || this.mode == PlayMode.LIVE_SPACE_ONLY) {
         VacuumCollapseFx bound = this.boundSaRef.get();
         if (bound == null || bound.finished() || bound.isCancelling()) {
            this.finishPlayback(true);
            return null;
         }
         liveAnchor = bound.snapshotCinematicAnchor(partialTick);
         float st = liveAnchor.storyTick();
         if (this.skipping) {
            if (!paused) {
               this.skipFadeRemainingSec -= dt;
               if (this.skipFadeRemainingSec <= 0.0F) {
                  this.finishPlayback(false);
                  return null;
               }
            }
            float skipRatio = Mth.clamp(this.skipFadeRemainingSec / SKIP_FADE_SEC, 0.0F, 1.0F);
            totalU = Mth.clamp((st - LIVE_START_STORY_TICK) / LIVE_DURATION_TICKS, 0.0F, 1.0F);
            spaceU = this.mode == PlayMode.LIVE_SPACE_ONLY
               ? totalU
               : Mth.clamp((st - LIVE_SPACE_START_TICK) / Math.max(1.0F, LIVE_END_STORY_TICK - LIVE_SPACE_START_TICK), 0.0F, 1.0F);
            spaceOpacity = (this.mode == PlayMode.LIVE_SPACE_ONLY || st >= 40.0F) ? skipRatio : 0.0F;
            targetLetterbox = skipRatio;
            bound.setCinematicSuppression(spaceOpacity);
            this.cachedFogWeight = Math.max(0.30F, spaceOpacity * 0.85F);
         } else {
            if (st >= LIVE_END_STORY_TICK) {
               this.postHandoffFogRemainingSec = 0.36F;
               this.finishPlayback(false);
               return null;
            }
            totalU = Mth.clamp((st - LIVE_START_STORY_TICK) / LIVE_DURATION_TICKS, 0.0F, 1.0F);
            if (this.mode == PlayMode.LIVE_SPACE_ONLY) {
               spaceU = totalU;
               float inA = StellarisCutsceneChoreographer.smoothstep(0.0F, 4.0F, st);
               float outA = 1.0F - StellarisCutsceneChoreographer.smoothstep(LIVE_END_STORY_TICK - 8.0F, LIVE_END_STORY_TICK, st);
               spaceOpacity = Mth.clamp(inA * outA, 0.0F, 1.0F);
               targetLetterbox = StellarisCutsceneChoreographer.smoothstep(0.0F, 5.0F, st)
                  * (1.0F - StellarisCutsceneChoreographer.smoothstep(LIVE_END_STORY_TICK - 6.0F, LIVE_END_STORY_TICK, st));
               bound.setCinematicSuppression(spaceOpacity);
               this.cachedFogWeight = Mth.clamp((1.0F - spaceOpacity) * 0.72F, 0.0F, 1.0F);
            } else {
               // 双栖实战编排：0~44t 真 3D 实景导演机位 → 44~452t 四幕深空光追 → 452~460t 12fps 水墨冲云回场归还眼位
               float exitStart = LIVE_END_STORY_TICK - 8.0F;
               spaceU = Mth.clamp((st - 40.0F) / Math.max(1.0F, LIVE_END_STORY_TICK - 40.0F), 0.0F, 1.0F);
               float enterSpace = StellarisCutsceneChoreographer.smoothstep(40.0F, 44.0F, st);
               float exitSpace = 1.0F - StellarisCutsceneChoreographer.smoothstep(exitStart, LIVE_END_STORY_TICK, st);
               spaceOpacity = Mth.clamp(enterSpace * exitSpace, 0.0F, 1.0F);
               targetLetterbox = StellarisCutsceneChoreographer.smoothstep(0.0F, 4.5F, st)
                  * (1.0F - StellarisCutsceneChoreographer.smoothstep(LIVE_END_STORY_TICK - 6.0F, LIVE_END_STORY_TICK, st));

               // 仅在真正进入外太空光追后压低实景叠加，0~40t 让实景 开场与真空泡特效在真 3D 导演镜头下 100% 绽放
               float suppIn = StellarisCutsceneChoreographer.smoothstep(40.2F, 43.8F, st);
               float suppOut = 1.0F - StellarisCutsceneChoreographer.smoothstep(exitStart - 0.5F, LIVE_END_STORY_TICK - 1.5F, st);
               bound.setCinematicSuppression(Mth.clamp(suppIn * suppOut, 0.0F, 1.0F));

               this.driveHybridDirectorCamera(st, LIVE_END_STORY_TICK);

               float fogBreak = StellarisCutsceneChoreographer.smoothstep(38.0F, 42.0F, st)
                  * (1.0F - StellarisCutsceneChoreographer.smoothstep(43.5F, 46.0F, st));
               float fogExit = StellarisCutsceneChoreographer.smoothstep(exitStart - 2.0F, exitStart + 4.0F, st);
               this.cachedFogWeight = Mth.clamp(Math.max(fogBreak, fogExit), 0.0F, 1.0F);
            }

            if (this.mode == PlayMode.LIVE_SA && !this.audioIsolatedByCutscene && st >= 41.0F && st < LIVE_END_STORY_TICK - 5.5F) {
               AudioSilencer.setCutsceneIsolation(true);
               this.audioIsolatedByCutscene = true;
            }
            if (st >= LIVE_END_STORY_TICK - 5.5F && this.audioIsolatedByCutscene) {
               AudioSilencer.setCutsceneIsolation(false);
               this.audioIsolatedByCutscene = false;
            }
         }
      } else {
         if (!paused) {
            if (this.skipping) {
               this.skipFadeRemainingSec -= dt;
               if (this.skipFadeRemainingSec <= 0.0F) {
                  this.finishPlayback(false);
                  return null;
               }
            } else if (this.elapsedSec >= this.durationSec) {
               this.finishPlayback(false);
               return null;
            }
         }
         float rawU = Mth.clamp(this.elapsedSec / Math.max(this.durationSec, 0.1F), 0.0F, 1.0F);
         totalU = rawU;
         float skipMul = this.skipping ? Mth.clamp(this.skipFadeRemainingSec / SKIP_FADE_SEC, 0.0F, 1.0F) : 1.0F;

         if (this.mode == PlayMode.DEBUG_STAGE_ONLY) {
            spaceU = 0.0F;
            spaceOpacity = 0.0F;
            float lbIn = StellarisCutsceneChoreographer.smoothstep(0.0F, 0.08F, rawU);
            float lbOut = 1.0F - StellarisCutsceneChoreographer.smoothstep(0.90F, 1.0F, rawU);
            targetLetterbox = Mth.clamp(lbIn * lbOut * skipMul, 0.0F, 1.0F);
            if (!this.skipping) {
               this.driveStageOnlyDirectorCamera(rawU);
            }
            this.cachedFogWeight = 0.0F;
         } else if (this.mode == PlayMode.DEBUG_FULL_FAST || this.mode == PlayMode.DEBUG_FULL_SLOW) {
            // 调试双栖五幕：将 rawU 映射到等效 0 ~ 460t 拍点，完整复用实战双栖机位编排
            float virtTick = rawU * LIVE_END_STORY_TICK;
            float exitStart = LIVE_END_STORY_TICK - 8.0F;
            spaceU = Mth.clamp((virtTick - 40.0F) / Math.max(1.0F, LIVE_END_STORY_TICK - 40.0F), 0.0F, 1.0F);
            float enterSpace = StellarisCutsceneChoreographer.smoothstep(40.0F, 44.0F, virtTick);
            float exitSpace = 1.0F - StellarisCutsceneChoreographer.smoothstep(exitStart, LIVE_END_STORY_TICK, virtTick);
            spaceOpacity = Mth.clamp(enterSpace * exitSpace * skipMul, 0.0F, 1.0F);
            float lbIn = StellarisCutsceneChoreographer.smoothstep(0.0F, 4.5F, virtTick);
            float lbOut = 1.0F - StellarisCutsceneChoreographer.smoothstep(LIVE_END_STORY_TICK - 6.0F, LIVE_END_STORY_TICK, virtTick);
            targetLetterbox = Mth.clamp(lbIn * lbOut * skipMul, 0.0F, 1.0F);
            if (!this.skipping) {
               this.driveHybridDirectorCamera(virtTick, LIVE_END_STORY_TICK);
               if (!this.audioIsolatedByCutscene && virtTick >= 41.0F && virtTick < LIVE_END_STORY_TICK - 5.5F) {
                  AudioSilencer.setCutsceneIsolation(true);
                  this.audioIsolatedByCutscene = true;
               } else if (this.audioIsolatedByCutscene && virtTick >= LIVE_END_STORY_TICK - 5.5F) {
                  AudioSilencer.setCutsceneIsolation(false);
                  this.audioIsolatedByCutscene = false;
               }
            }
            this.cachedFogWeight = (1.0F - spaceOpacity) * StellarisCutsceneChoreographer.smoothstep(0.02F, 0.25F, spaceOpacity) * 0.65F;
         } else {
            // 纯深空单幕/四幕演练
            spaceU = rawU;
            float fadeInDur = Math.min(FADE_IN_SEC, this.durationSec * 0.16F);
            float fadeOutDur = Math.min(FADE_OUT_SEC, this.durationSec * 0.18F);
            float inA = StellarisCutsceneChoreographer.smoothstep(0.0F, fadeInDur, this.elapsedSec);
            float outA = 1.0F - StellarisCutsceneChoreographer.smoothstep(Math.max(fadeInDur, this.durationSec - fadeOutDur), this.durationSec, this.elapsedSec);
            spaceOpacity = Mth.clamp(inA * outA * skipMul, 0.0F, 1.0F);
            targetLetterbox = StellarisCutsceneChoreographer.smoothstep(0.02F, 0.24F, spaceOpacity);
            this.cachedFogWeight = (1.0F - spaceOpacity) * StellarisCutsceneChoreographer.smoothstep(0.02F, 0.25F, spaceOpacity) * 0.65F;
         }
      }

      this.choreographer.stepAllSprings(this.mode, this.envVariant, this.seed01, spaceU, targetLetterbox, dt, liveAnchor);

      float letterbox = this.choreographer.letterboxValue();
      FrameSnapshot snap = this.choreographer.buildSnapshot(
         this.mode, this.envVariant, this.seed01, this.elapsedSec, this.durationSec, totalU, spaceU,
         spaceOpacity, letterbox, StellarisDirectorCamera.INSTANCE.stage(), liveAnchor
      );
      this.cachedOpacity = spaceOpacity;
      this.cachedLetterbox = letterbox;
      this.cachedAltKm = snap.camRadialAltKm();
      this.latestSnapshot = snap;
      if (!paused) {
         float skipRatio = this.skipping ? Mth.clamp(this.skipFadeRemainingSec / SKIP_FADE_SEC, 0.0F, 1.0F) : 1.0F;
         this.audioDirector.update(snap, StellarisDirectorCamera.INSTANCE.stage(), this.skipping, skipRatio, dt);
      }
      return snap;
   }

   /** 按等效故事刻 (0 ~ 460t) 推进双栖真 3D 实景导演机位，44 ~ 452t 纯太空期自动彻底关闭节省开销。 */
   private void driveHybridDirectorCamera(float st, float endTick) {
      float reentryStart = endTick - 8.0F;
      if (st < 20.0F) {
         float p = Mth.clamp(st / 20.0F, 0.0F, 1.0F);
         StellarisDirectorCamera.INSTANCE.updateState(StellarisDirectorCamera.Stage.SHOT0_CLOSEUP, p, 1.0F, 1.0F, true);
      } else if (st < 32.0F) {
         float p = Mth.clamp((st - 20.0F) / 12.0F, 0.0F, 1.0F);
         StellarisDirectorCamera.INSTANCE.updateState(StellarisDirectorCamera.Stage.SHOT1A_OVERLOOK, p, 0.40F * (1.0F - p), 1.0F, true);
      } else if (st < 44.0F) {
         float p = Mth.clamp((st - 32.0F) / 12.0F, 0.0F, 1.0F);
         float fxA = 1.0F - StellarisCutsceneChoreographer.smoothstep(40.0F, 44.0F, st);
         StellarisDirectorCamera.INSTANCE.updateState(StellarisDirectorCamera.Stage.SHOT1B_ASCENT, p, 0.0F, fxA, true);
      } else if (st < reentryStart) {
         if (StellarisDirectorCamera.INSTANCE.isActive()) {
            StellarisDirectorCamera.INSTANCE.deactivate();
         }
      } else {
         float p = Mth.clamp((st - reentryStart) / Math.max(1.0F, endTick - reentryStart), 0.0F, 1.0F);
         StellarisDirectorCamera.INSTANCE.updateState(StellarisDirectorCamera.Stage.REENTRY_RETURN, p, 0.0F, 0.0F, false);
      }
   }

   private void driveStageOnlyDirectorCamera(float rawU) {
      if (rawU < 0.36F) {
         StellarisDirectorCamera.INSTANCE.updateState(StellarisDirectorCamera.Stage.SHOT0_CLOSEUP, rawU / 0.36F, 1.0F, 1.0F, true);
      } else if (rawU < 0.60F) {
         float p = (rawU - 0.36F) / 0.24F;
         StellarisDirectorCamera.INSTANCE.updateState(StellarisDirectorCamera.Stage.SHOT1A_OVERLOOK, p, 0.45F * (1.0F - p), 1.0F, true);
      } else if (rawU < 0.84F) {
         float p = (rawU - 0.60F) / 0.24F;
         StellarisDirectorCamera.INSTANCE.updateState(StellarisDirectorCamera.Stage.SHOT1B_ASCENT, p, 0.0F, 1.0F - 0.35F * p, true);
      } else {
         float p = (rawU - 0.84F) / 0.16F;
         StellarisDirectorCamera.INSTANCE.updateState(StellarisDirectorCamera.Stage.REENTRY_RETURN, p, 0.0F, 0.0F, false);
      }
   }

   private void finishPlayback(boolean hardAudioStop) {
      this.releaseRuntimeBindings(hardAudioStop);
      this.mode = PlayMode.IDLE;
      this.elapsedSec = 0.0F;
      this.skipping = false;
      this.skipFadeRemainingSec = 0.0F;
      this.cachedOpacity = 0.0F;
      this.cachedLetterbox = 0.0F;
      this.cachedAltKm = 0.0F;
      this.latestSnapshot = null;
   }

   private void tryAutoAttachLiveSa(float partialTick) {
      if (!EnginePipeline.INSTANCE.active() || EnginePipeline.INSTANCE.isCutsceneDegraded()) {
         return;
      }
      if (!EngineShaders.cutsceneFullReady()) {
         return;
      }
      EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
      ModConfig.SaCinematicMode cfgMode = cfg.saCinematicMode();
      if (cfgMode == ModConfig.SaCinematicMode.OFF) {
         return;
      }
      if (EnginePipeline.INSTANCE.quality().effectiveSpec().preset() == ModConfig.StellarisQualityPreset.FALLBACK) {
         return;
      }
      VacuumCollapseFx activeSa = VacuumCollapseFx.findLocalCasterActive();
      if (activeSa == null || !activeSa.shouldAutoOfferCutscene() || activeSa == this.lastConsumedSaRef.get()) {
         return;
      }
      float st = activeSa.snapshotCinematicAnchor(partialTick).storyTick();
      if (st >= LIVE_START_STORY_TICK && st <= 14.0F) {
         this.startLiveForSa(activeSa, st, cfgMode);
      }
   }

   public void tick(ClientLevel level, boolean paused) {
      if (level == null) {
         if (this.mode != PlayMode.IDLE || this.postHandoffFogRemainingSec > 0.0F || StellarisDirectorCamera.INSTANCE.isActive()) {
            this.clear();
         }
         return;
      }
      if (paused) {
         this.lastFrameNs = System.nanoTime();
         return;
      }
      if (this.mode == PlayMode.IDLE) {
         this.tryAutoAttachLiveSa(0.0F);
      } else if (!this.skipping && this.latestSnapshot != null) {
         StellarisDirectorCamera cam = StellarisDirectorCamera.INSTANCE;
         StellarisCutsceneAudioDirector.applyAcousticBridge(this.latestSnapshot, cam.stage(), cam.stageProgress(), cam.isActive());
      }
   }

   public void contributeOptics(OpticsState optics) {
      FrameSnapshot snap = this.latestSnapshot;
      if (snap == null || !snap.active()) {
         return;
      }
      // 真 3D 实景冲云阶段：增加轻微径向冲刺模糊与切伦科夫变形星芒，无缝强化升维张力
      if (StellarisDirectorCamera.INSTANCE.isActive()) {
         StellarisDirectorCamera.Stage stg = StellarisDirectorCamera.INSTANCE.stage();
         float p = StellarisDirectorCamera.INSTANCE.stageProgress();
         if (stg == StellarisDirectorCamera.Stage.SHOT1B_ASCENT) {
            optics.addZoomBlur(0.16F * p * p, new float[]{0.5F, 0.5F});
            optics.addAnamorphicStreak(0.32F * p, 1.55F, 0x7AE8FF);
         } else if (stg == StellarisDirectorCamera.Stage.SHOT0_CLOSEUP) {
            optics.addAnamorphicStreak(0.18F, 1.75F, 0x8CEAFF);
         }
      }

      if (snap.opacity() <= 0.005F) {
         return;
      }
      float op = snap.opacity();
      float san4bBreach = snap.decayShotFloat() < 2.5F ? snap.breachPulse() : 0.0F;
      float bloomBoost = 1.06F
         + 0.14F * snap.cloudBreakBurst()
         + 0.16F * snap.s2Weight() * snap.warpBeta()
         + 0.16F * snap.sanctumWeight() * (0.22F + 0.55F * san4bBreach + 0.48F * snap.sanctumImplosion())
         + 0.18F * snap.s3Weight() * (0.40F + 0.70F * snap.bhShockPulse() + 0.55F * snap.bhDive());
      optics.addBloomMultiplier(bloomBoost);

      float s1Streak = (0.26F + 0.52F * snap.cloudBreakBurst() + 0.35F * snap.warpPull()) * snap.s1Weight();
      float s2Streak = (Mth.lerp(snap.s2FocusBoost(), 0.38F, 0.14F) + 0.52F * snap.warpBeta() + 0.45F * snap.capturePull()) * snap.s2Weight();
      float sanStreak = (0.22F + 0.58F * san4bBreach + 0.44F * snap.sanctumImplosion()) * snap.sanctumWeight();
      float s3Streak = (0.40F + 0.42F * snap.bhAwaken() + 0.72F * snap.bhShockPulse() + 0.55F * snap.bhDive()) * snap.s3Weight();
      float streak = (s1Streak + s2Streak + sanStreak + s3Streak) * Math.max(op, 0.35F);
      optics.addAnamorphicStreak(streak, 1.62F, 0x7AE8FF);

      if (snap.handoffZoomBlur() > 0.005F) {
         optics.addZoomBlur(snap.handoffZoomBlur(), new float[]{0.5F, 0.5F});
      }
      if (snap.handoffAberration() > 0.005F) {
         optics.addAberration(snap.handoffAberration());
      }
      if (snap.handoffDarkVeil() > 0.005F) {
         optics.addSelectiveDarkVeil(snap.handoffDarkVeil());
      }
      if (op >= 0.94F) {
         optics.autoExposureWeight = 0.0F;
      }
   }

   public float shakeStrength() {
      FrameSnapshot snap = this.latestSnapshot;
      if (snap == null || !snap.active()) {
         return 0.0F;
      }
      float realShake = 0.0F;
      if (StellarisDirectorCamera.INSTANCE.isActive() && StellarisDirectorCamera.INSTANCE.stage() == StellarisDirectorCamera.Stage.SHOT1B_ASCENT) {
         realShake = 0.16F * StellarisDirectorCamera.INSTANCE.stageProgress();
      }
      float s1Shake = (0.08F * snap.speedNorm() + 0.24F * snap.cloudBreakBurst() + 0.14F * snap.warpPull()) * snap.s1Weight();
      float s2Shake = ((0.12F * snap.warpBeta() + 0.16F * snap.capturePull()) * (1.0F - 0.88F * snap.s2FocusBoost())) * snap.s2Weight();
      float san4bBreach = snap.decayShotFloat() < 2.5F ? snap.breachPulse() : 0.0F;
      float crunchHushMute = snap.decayShotFloat() >= 2.5F ? (1.0F - StellarisCutsceneChoreographer.smoothstep(0.88F, 0.93F, snap.bigCrunchProg())) : 1.0F;
      float sanShake = (0.18F * san4bBreach + (0.18F * snap.bigCrunchProg() + 0.22F * snap.sanctumImplosion()) * crunchHushMute) * snap.sanctumWeight();
      float s3Shake = (0.46F * snap.bhShockPulse() + 0.08F * snap.bhAwaken() + 0.24F * snap.bhDive()) * snap.s3Weight();
      return Math.max(realShake, (s1Shake + s2Shake + sanShake + s3Shake) * snap.opacity());
   }

   public String statusTag() {
      if (this.mode == PlayMode.IDLE) {
         return "IDLE";
      }
      FrameSnapshot snap = this.latestSnapshot;
      if (snap == null) {
         return this.mode.tag;
      }
      return String.format(
         Locale.ROOT, "%s/%s[%s] %.0f%%",
         this.mode.tag, this.envVariant.tag, snap.actPhase().tag, snap.totalProgress() * 100.0F
      );
   }

   public static EnvVariant detectCurrentEnvironment() {
      return StellarisCutsceneChoreographer.detectCurrentEnvironment();
   }

   float currentFogWeight() {
      return this.cachedFogWeight;
   }

   public static int computeLetterboxPixelHeight(int pixelWidth, int pixelHeight, float letterboxAmount) {
      if (pixelWidth <= 0 || pixelHeight <= 0 || letterboxAmount <= 0.002F) {
         return 0;
      }
      float targetAspect = 2.39F;
      float activeH = pixelWidth / targetAspect;
      float rawBar = (pixelHeight - activeH) * 0.5F;
      if (rawBar <= 1.0F) {
         return 0;
      }
      return Math.min(pixelHeight / 3, Math.round(rawBar * Mth.clamp(letterboxAmount, 0.0F, 1.0F)));
   }
}
