package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.optics.AudioSilencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisProceduralAudio;
import java.lang.ref.WeakReference;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.NamedGuiOverlay;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.joml.Vector3f;

/**
 * SA「真空衰变·坍缩」一镜到底全屏程序化导演过场控制器（Step 9.2 架构解耦版）。
 * <p>
 * 负责播放生命周期、实战 SA 锁步挂钩、ESC 平滑跳过、音轨隔离、光学与震屏贡献，以及 HUD 退让/遥测/三射线地形雾事件；
 * 三幕虚拟相机弹簧编舞与快照构建已独立抽离至 {@link StellarisCutsceneChoreographer}。
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class StellarisCutsceneController {
   public static final StellarisCutsceneController INSTANCE = new StellarisCutsceneController();

   /** 行星物理基准半径（km）与大气层高度（km），与 st_sky_lut / st_cinematic_s1 严格同源。 */
   public static final float PLANET_RADIUS_KM = 6360.0F;
   public static final float ATMO_HEIGHT_KM = 100.0F;

   /** 实战契约窗口（与 VacuumCollapseFx storyTick 严格锁定 20 ~ 68t = 2.40s）。 */
   public static final float LIVE_START_STORY_TICK = 20.0F;
   public static final float LIVE_END_STORY_TICK = 68.0F;
   public static final float LIVE_DURATION_TICKS = LIVE_END_STORY_TICK - LIVE_START_STORY_TICK;

   /** 调试与实战标准时长（秒）。 */
   private static final float FULL_FAST_DURATION_SEC = 2.40F;
   private static final float FULL_SLOW_DURATION_SEC = 10.80F;
   private static final float S1_FAST_DURATION_SEC = 0.80F;
   private static final float S1_SLOW_DURATION_SEC = 4.80F;
   private static final float S2_SLOW_DURATION_SEC = 4.20F;
   private static final float S3_SLOW_DURATION_SEC = 4.60F;

   private static final float FADE_IN_SEC = 0.22F;
   private static final float FADE_OUT_SEC = 0.34F;
   private static final float ESC_DEBOUNCE_SEC = 0.10F;
   private static final float SKIP_FADE_SEC = 0.20F;

   /** 导演过场运行模式。 */
   public enum PlayMode {
      IDLE("IDLE", false, false),
      LIVE_SA("LIVE-2.4S", true, false),
      DEBUG_FULL_SLOW("FULL-SLOW", true, true),
      DEBUG_FULL_FAST("FULL-2.4S", true, false),
      DEBUG_S1_SLOW("S1-SLOW", false, true),
      DEBUG_S1_FAST("S1-FAST", false, false),
      DEBUG_S2_SLOW("S2-SLOW", false, true),
      DEBUG_S3_SLOW("S3-SLOW", false, true);

      public final String tag;
      public final boolean fullTriAct;
      public final boolean slowMotion;

      PlayMode(String tag, boolean fullTriAct, boolean slowMotion) {
         this.tag = tag;
         this.fullTriAct = fullTriAct;
         this.slowMotion = slowMotion;
      }
   }

   /** 三幕当前细分阶段（用于遥测微标与管线分支）。 */
   public enum ActPhase {
      S1_ASCENT("S1-ORBIT"),
      S1_S2_LEAP("S1>S2-IGNITE"),
      S2_HYPERLEAP("S2-HYPER"),
      S3_BH_DESCENT("S3-BH-DIVE");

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

   /** 每帧向着色器与调试 HUD 发布的不可变三幕导演镜头快照。 */
   public record FrameSnapshot(
      boolean active,
      PlayMode mode,
      ActPhase actPhase,
      EnvVariant envVariant,
      float totalProgress,
      float s1Progress,
      float s1Weight,
      float s2s3Weight,
      float s2Weight,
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
      Vector3f s23CamRight,
      Vector3f s23CamUp,
      Vector3f s23CamForward,
      float s23TanHalfFov,
      Vector3f bhCamRel,
      Vector3f bhAxis,
      float ringTiltRad,
      Vector3f sunDirWorld,
      float sunIntensity,
      float seed01,
      float timeSec,
      float[] starSitesPacked,
      float[] ringSiteAngles
   ) {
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
   @Nullable private StellarisProceduralAudio.Handle scoreAudioHandle;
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

   /** 供 `/stellaris debug test cutscene full|slow|fast` 启动完整三幕一镜到底演练。 */
   public boolean startDebugFull(boolean slowMotion, @Nullable EnvVariant forcedEnv, long castSeed) {
      if (!StellarisShaders.cutsceneFullReady() || !StellarisPipeline.INSTANCE.active()) {
         return false;
      }
      this.releaseRuntimeBindings(false);
      this.mode = slowMotion ? PlayMode.DEBUG_FULL_SLOW : PlayMode.DEBUG_FULL_FAST;
      this.envVariant = forcedEnv != null ? forcedEnv : detectCurrentEnvironment();
      this.beginPlaybackCore(castSeed, slowMotion ? FULL_SLOW_DURATION_SEC : FULL_FAST_DURATION_SEC, 0.0F, true, slowMotion);
      return true;
   }

   /** 供 `/stellaris debug test cutscene s1` 启动 S1 破云七星星球单幕审片。 */
   public boolean startDebugS1(boolean slowMotion, @Nullable EnvVariant forcedEnv, long castSeed) {
      if (!StellarisShaders.cutsceneS1Ready() || !StellarisPipeline.INSTANCE.active()) {
         return false;
      }
      this.releaseRuntimeBindings(false);
      this.mode = slowMotion ? PlayMode.DEBUG_S1_SLOW : PlayMode.DEBUG_S1_FAST;
      this.envVariant = forcedEnv != null ? forcedEnv : detectCurrentEnvironment();
      this.beginPlaybackCore(castSeed, slowMotion ? S1_SLOW_DURATION_SEC : S1_FAST_DURATION_SEC, 0.0F, false, false);
      return true;
   }

   /** 供 `/stellaris debug test cutscene s2` 启动 S2 超光速光行差跃迁单幕审片。 */
   public boolean startDebugS2(@Nullable EnvVariant forcedEnv, long castSeed) {
      if (!StellarisShaders.cutsceneS2S3Ready() || !StellarisPipeline.INSTANCE.active()) {
         return false;
      }
      this.releaseRuntimeBindings(false);
      this.mode = PlayMode.DEBUG_S2_SLOW;
      this.envVariant = forcedEnv != null ? forcedEnv : detectCurrentEnvironment();
      this.beginPlaybackCore(castSeed, S2_SLOW_DURATION_SEC, 0.34F, false, false);
      return true;
   }

   /** 供 `/stellaris debug test cutscene s3` 启动 S3 银河边缘黑洞俯冲单幕审片。 */
   public boolean startDebugS3(@Nullable EnvVariant forcedEnv, long castSeed) {
      if (!StellarisShaders.cutsceneS2S3Ready() || !StellarisPipeline.INSTANCE.active()) {
         return false;
      }
      this.releaseRuntimeBindings(false);
      this.mode = PlayMode.DEBUG_S3_SLOW;
      this.envVariant = forcedEnv != null ? forcedEnv : detectCurrentEnvironment();
      this.beginPlaybackCore(castSeed, S3_SLOW_DURATION_SEC, 0.68F, false, false);
      return true;
   }

   /** 实战自动挂钩本地施法者 SA（storyTick 20 ~ 68t）。 */
   private void startLiveForSa(VacuumCollapseFx sa, float initialStoryTick) {
      this.releaseRuntimeBindings(false);
      this.boundSaRef = new WeakReference<>(sa);
      this.lastConsumedSaRef = new WeakReference<>(sa);
      this.cachedSaLocked = true;
      this.mode = PlayMode.LIVE_SA;
      this.envVariant = StellarisCutsceneChoreographer.mapEnvKind(sa.environmentKind());
      VacuumCollapseFx.CinematicAnchor anchor = sa.snapshotCinematicAnchor(0.0F);
      float initU = Mth.clamp((initialStoryTick - LIVE_START_STORY_TICK) / LIVE_DURATION_TICKS, 0.0F, 0.25F);
      this.beginPlaybackCore(anchor.seed(), FULL_FAST_DURATION_SEC, initU, true, false);
      this.elapsedSec = initU * FULL_FAST_DURATION_SEC;
   }

   private void beginPlaybackCore(long castSeed, float durSec, float initialTotalU, boolean withScoreAndIso, boolean slowScore) {
      this.seed = castSeed;
      this.seed01 = (float)(Math.abs(castSeed ^ (castSeed >>> 23)) % 10000L) / 10000.0F;
      this.durationSec = Math.max(0.4F, durSec);
      this.elapsedSec = 0.0F;
      this.skipping = false;
      this.skipFadeRemainingSec = 0.0F;
      this.postHandoffFogRemainingSec = 0.0F;
      this.lastFrameNs = System.nanoTime();
      this.choreographer.rebuildStarSites(castSeed);
      this.choreographer.snapAllSprings(this.mode, this.envVariant, initialTotalU);
      this.cachedOpacity = 0.05F;
      this.cachedLetterbox = 0.0F;
      this.cachedAltKm = 2.2F;
      this.cachedFogWeight = 0.45F;

      if (withScoreAndIso) {
         AudioSilencer.setCutsceneIsolation(true);
         this.audioIsolatedByCutscene = true;
         this.scoreAudioHandle = StellarisProceduralAudio.playCutsceneScore(slowScore, 1.0F);
      }

      this.latestSnapshot = this.choreographer.buildSnapshot(
         this.mode, this.envVariant, this.seed01, this.elapsedSec, initialTotalU, 0.05F, 0.0F, null
      );
   }

   public boolean tryConsumeEscSkip() {
      if (this.mode == PlayMode.IDLE || this.skipping) {
         return false;
      }
      if (this.elapsedSec < ESC_DEBOUNCE_SEC) {
         return true;
      }
      this.requestSkip();
      return true;
   }

   public void requestSkip() {
      if (this.mode == PlayMode.IDLE || this.skipping) {
         return;
      }
      this.skipping = true;
      this.skipFadeRemainingSec = SKIP_FADE_SEC;
      this.postHandoffFogRemainingSec = 0.35F;
      if (this.scoreAudioHandle != null) {
         this.scoreAudioHandle.fadeOutAndStop(0.18F);
         this.scoreAudioHandle = null;
      }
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
      VacuumCollapseFx bound = this.boundSaRef.get();
      if (bound != null) {
         bound.setCinematicSuppression(0.0F);
      }
      this.boundSaRef = new WeakReference<>(null);
      this.cachedSaLocked = false;
      if (this.scoreAudioHandle != null) {
         if (hardAudioStop) {
            this.scoreAudioHandle.stopNow();
         } else {
            this.scoreAudioHandle.fadeOutAndStop(0.16F);
         }
         this.scoreAudioHandle = null;
      }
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
      return this.cachedSaLocked && this.mode == PlayMode.LIVE_SA;
   }

   @Nullable
   public FrameSnapshot latestSnapshot() {
      return this.latestSnapshot;
   }

   public boolean shouldHideFirstPersonHand() {
      return this.mode != PlayMode.IDLE && this.cachedOpacity > 0.30F;
   }

   public boolean shouldSuppressHud() {
      return this.mode != PlayMode.IDLE && this.cachedOpacity > 0.14F;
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
      float opacity;

      if (this.mode == PlayMode.LIVE_SA) {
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
            totalU = Mth.clamp((st - LIVE_START_STORY_TICK) / LIVE_DURATION_TICKS, 0.0F, 1.0F);
            float skipRatio = Mth.clamp(this.skipFadeRemainingSec / SKIP_FADE_SEC, 0.0F, 1.0F);
            opacity = skipRatio;
            bound.setCinematicSuppression(skipRatio);
            this.cachedFogWeight = Math.max(0.35F, skipRatio * 0.85F);
         } else {
            if (st >= LIVE_END_STORY_TICK) {
               this.postHandoffFogRemainingSec = 0.36F;
               this.finishPlayback(false);
               return null;
            }
            totalU = Mth.clamp((st - LIVE_START_STORY_TICK) / LIVE_DURATION_TICKS, 0.0F, 1.0F);
            float inAlpha = StellarisCutsceneChoreographer.smoothstep(LIVE_START_STORY_TICK, LIVE_START_STORY_TICK + 2.5F, st);
            float outAlpha = 1.0F - StellarisCutsceneChoreographer.smoothstep(LIVE_END_STORY_TICK - 4.0F, LIVE_END_STORY_TICK, st);
            opacity = Mth.clamp(inAlpha * outAlpha, 0.0F, 1.0F);

            float suppIn = StellarisCutsceneChoreographer.smoothstep(LIVE_START_STORY_TICK, LIVE_START_STORY_TICK + 2.2F, st);
            float suppOut = 1.0F - StellarisCutsceneChoreographer.smoothstep(LIVE_END_STORY_TICK - 3.8F, LIVE_END_STORY_TICK - 0.4F, st);
            bound.setCinematicSuppression(Mth.clamp(suppIn * suppOut, 0.0F, 1.0F));

            if (st >= LIVE_END_STORY_TICK - 1.8F && this.audioIsolatedByCutscene) {
               AudioSilencer.setCutsceneIsolation(false);
               this.audioIsolatedByCutscene = false;
            }

            float fogEntry = StellarisCutsceneChoreographer.smoothstep(LIVE_START_STORY_TICK - 0.5F, LIVE_START_STORY_TICK + 1.5F, st)
               * (1.0F - StellarisCutsceneChoreographer.smoothstep(LIVE_START_STORY_TICK + 2.2F, LIVE_START_STORY_TICK + 4.0F, st));
            float fogExit = StellarisCutsceneChoreographer.smoothstep(LIVE_END_STORY_TICK - 5.5F, LIVE_END_STORY_TICK - 2.0F, st);
            this.cachedFogWeight = Mth.clamp(Math.max(fogEntry, fogExit), 0.0F, 1.0F);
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
         totalU = switch (this.mode) {
            case DEBUG_S1_SLOW, DEBUG_S1_FAST -> rawU * 0.333333F;
            case DEBUG_S2_SLOW -> 0.340F + rawU * 0.320F;
            case DEBUG_S3_SLOW -> 0.672F + rawU * 0.328F;
            default -> rawU;
         };
         float fadeInDur = Math.min(FADE_IN_SEC, this.durationSec * 0.18F);
         float fadeOutDur = Math.min(FADE_OUT_SEC, this.durationSec * 0.20F);
         float inAlpha = StellarisCutsceneChoreographer.smoothstep(0.0F, fadeInDur, this.elapsedSec);
         float outAlpha = 1.0F - StellarisCutsceneChoreographer.smoothstep(Math.max(fadeInDur, this.durationSec - fadeOutDur), this.durationSec, this.elapsedSec);
         opacity = Mth.clamp(inAlpha * outAlpha, 0.0F, 1.0F);
         if (this.skipping) {
            opacity *= Mth.clamp(this.skipFadeRemainingSec / SKIP_FADE_SEC, 0.0F, 1.0F);
         }
         this.cachedFogWeight = (1.0F - opacity) * StellarisCutsceneChoreographer.smoothstep(0.02F, 0.25F, opacity) * 0.65F;
      }

      float targetLetterbox = StellarisCutsceneChoreographer.smoothstep(0.02F, 0.26F, opacity);
      this.choreographer.stepAllSprings(this.mode, this.envVariant, totalU, targetLetterbox, dt, liveAnchor);

      float letterbox = this.choreographer.letterboxValue();
      FrameSnapshot snap = this.choreographer.buildSnapshot(
         this.mode, this.envVariant, this.seed01, this.elapsedSec, totalU, opacity, letterbox, liveAnchor
      );
      this.cachedOpacity = opacity;
      this.cachedLetterbox = letterbox;
      this.cachedAltKm = snap.camRadialAltKm();
      this.latestSnapshot = snap;
      return snap;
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
      if (!StellarisPipeline.INSTANCE.active() || StellarisPipeline.INSTANCE.isCutsceneDegraded()) {
         return;
      }
      if (!StellarisShaders.cutsceneFullReady()) {
         return;
      }
      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      if (cfg.saCinematicMode() == ModConfig.SaCinematicMode.OFF) {
         return;
      }
      if (StellarisPipeline.INSTANCE.quality().effectiveSpec().preset() == ModConfig.StellarisQualityPreset.FALLBACK) {
         return;
      }
      VacuumCollapseFx activeSa = VacuumCollapseFx.findLocalCasterActive();
      if (activeSa == null || !activeSa.shouldAutoOfferCutscene() || activeSa == this.lastConsumedSaRef.get()) {
         return;
      }
      float st = activeSa.snapshotCinematicAnchor(partialTick).storyTick();
      if (st >= LIVE_START_STORY_TICK - 0.35F && st <= LIVE_START_STORY_TICK + 10.0F) {
         this.startLiveForSa(activeSa, st);
      }
   }

   public void tick(ClientLevel level, boolean paused) {
      if (level == null) {
         if (this.mode != PlayMode.IDLE || this.postHandoffFogRemainingSec > 0.0F) {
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
      }
   }

   public void contributeOptics(StellarisOpticsState optics) {
      FrameSnapshot snap = this.latestSnapshot;
      if (snap == null || !snap.active() || snap.opacity() <= 0.005F) {
         return;
      }
      float op = snap.opacity();
      float bloomBoost = 1.06F
         + 0.14F * snap.cloudBreakBurst()
         + 0.16F * snap.s2Weight() * snap.warpBeta()
         + 0.14F * snap.s3Weight() * (0.4F + 0.6F * snap.bhDive());
      optics.addBloomMultiplier(bloomBoost);

      float s1Streak = (0.26F + 0.52F * snap.cloudBreakBurst() + 0.35F * snap.warpPull()) * snap.s1Weight();
      float s2Streak = (0.38F + 0.52F * snap.warpBeta() + 0.45F * snap.capturePull()) * snap.s2Weight();
      float s3Streak = (0.42F + 0.48F * snap.bhAwaken() + 0.55F * snap.bhDive()) * snap.s3Weight();
      float streak = (s1Streak + s2Streak + s3Streak) * Math.max(op, 0.35F);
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
      float s1Shake = (0.08F * snap.speedNorm() + 0.24F * snap.cloudBreakBurst() + 0.14F * snap.warpPull()) * snap.s1Weight();
      float s2Shake = (0.12F * snap.warpBeta() + 0.16F * snap.capturePull()) * snap.s2Weight();
      float s3Shake = (0.10F * snap.bhAwaken() + 0.24F * snap.bhDive()) * snap.s3Weight();
      return (s1Shake + s2Shake + s3Shake) * snap.opacity();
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

   // ═══════════════════════════════════════════════════════════════════════════════
   // Forge 客户端事件：HUD 退让 + 三幕动态遥测微标/ESC 提示 + 三射线动态地形雾
   // ═══════════════════════════════════════════════════════════════════════════════

   @SubscribeEvent(priority = EventPriority.HIGH)
   public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
      if (!INSTANCE.shouldSuppressHud()) {
         return;
      }
      NamedGuiOverlay overlay = event.getOverlay();
      ResourceLocation id = overlay.id();
      if (id.equals(VanillaGuiOverlay.CROSSHAIR.id())
         || id.equals(VanillaGuiOverlay.HOTBAR.id())
         || id.equals(VanillaGuiOverlay.PLAYER_HEALTH.id())
         || id.equals(VanillaGuiOverlay.ARMOR_LEVEL.id())
         || id.equals(VanillaGuiOverlay.FOOD_LEVEL.id())
         || id.equals(VanillaGuiOverlay.AIR_LEVEL.id())
         || id.equals(VanillaGuiOverlay.MOUNT_HEALTH.id())
         || id.equals(VanillaGuiOverlay.JUMP_BAR.id())
         || id.equals(VanillaGuiOverlay.EXPERIENCE_BAR.id())
         || id.equals(VanillaGuiOverlay.ITEM_NAME.id())
         || id.equals(VanillaGuiOverlay.POTION_ICONS.id())
         || id.equals(VanillaGuiOverlay.BOSS_EVENT_PROGRESS.id())
         || id.equals(VanillaGuiOverlay.VIGNETTE.id())
         || id.equals(VanillaGuiOverlay.SPYGLASS.id())
         || id.equals(VanillaGuiOverlay.HELMET.id())
         || id.equals(VanillaGuiOverlay.FROSTBITE.id())
         || id.equals(VanillaGuiOverlay.PORTAL.id())) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onRenderGuiPost(RenderGuiEvent.Post event) {
      FrameSnapshot snap = INSTANCE.latestSnapshot;
      if (snap == null || !snap.active() || snap.opacity() <= 0.12F) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.options.hideGui) {
         return;
      }
      float screenScale = (float)Mth.clamp(mc.options.screenEffectScale().get(), 0.0, 1.0);
      if (screenScale <= 0.02F) {
         return;
      }

      GuiGraphics g = event.getGuiGraphics();
      Font font = mc.font;
      int sw = event.getWindow().getGuiScaledWidth();
      int sh = event.getWindow().getGuiScaledHeight();

      int barGuiH = computeLetterboxGuiHeight(sw, sh, snap.letterboxAmount());
      float textAlpha = Mth.clamp(
         snap.opacity() * StellarisCutsceneChoreographer.smoothstep(0.02F, 0.16F, snap.totalProgress() + 0.06F),
         0.0F, 1.0F
      );
      int alphaByte = Math.round(textAlpha * 212.0F);
      if (alphaByte < 8) {
         return;
      }

      Component skipHint = Component.translatable("hud.annihilationblade.cutscene.skip_hint");
      int hintW = font.width(skipHint);
      int hintX = sw - hintW - 14;
      int hintY = barGuiH >= 14 ? (sh - barGuiH / 2 - 4) : (sh - 16);
      g.drawString(font, skipHint, hintX, hintY, (alphaByte << 24) | 0xA8DCF8, false);

      if (barGuiH >= 14 && StellarisConfigSnapshot.current().saCastBannerEnabled()) {
         String tele = switch (snap.actPhase()) {
            case S1_ASCENT -> String.format(
               Locale.ROOT, "STELLARIS // ALT %04.0f KM  |  %s  |  SEVEN-STAR ORBIT",
               snap.camRadialAltKm(), snap.envVariant().tag
            );
            case S1_S2_LEAP -> String.format(
               Locale.ROOT, "STELLARIS // WARP IGNITION  |  β %.2fc  |  LORENTZ CONE LOCK",
               snap.warpBeta()
            );
            case S2_HYPERLEAP -> {
               float b = Mth.clamp(snap.warpBeta(), 0.05F, 0.94F);
               float gamma = (float)(1.0 / Math.sqrt(Math.max(0.05, 1.0 - b * b)));
               yield String.format(
                  Locale.ROOT, "STELLARIS // β %.2fc  γ %.2f  |  RELATIVISTIC ABERRATION LEAP",
                  b, gamma
               );
            }
            case S3_BH_DESCENT -> {
               float rRs = Math.max(1.5F, snap.bhCamRel().length() / 0.285F);
               yield String.format(
                  Locale.ROOT, "STELLARIS // r %.1f Rs  |  SCHWARZSCHILD JET DESCENT",
                  rRs
               );
            }
         };
         int teleAlpha = Math.round(textAlpha * 168.0F);
         if (teleAlpha >= 8) {
            int teleY = Math.max(4, barGuiH / 2 - 4);
            g.drawString(font, tele, 14, teleY, (teleAlpha << 24) | 0x7AD8FF, false);
         }
      }
   }

   @SubscribeEvent
   public static void onRenderFog(ViewportEvent.RenderFog event) {
      float fogW = INSTANCE.cachedFogWeight;
      if (fogW <= 0.01F || event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) {
         return;
      }
      if (event.getCamera().getFluidInCamera() != FogType.NONE) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null) {
         return;
      }
      float loadedRadius = Math.max(48.0F, mc.options.getEffectiveRenderDistance() * 16.0F);
      float yawRad = (float)Math.toRadians(event.getCamera().getYRot());
      float minRaySpan = loadedRadius;
      float[] offsets = new float[]{0.0F, -0.5585F, 0.5585F};
      for (float angOff : offsets) {
         float a = yawRad + angOff;
         float dirFactor = Math.max(Math.abs(Mth.sin(a)), Math.abs(Mth.cos(a)));
         float gridSpan = loadedRadius / Math.max(dirFactor, 0.7071F) * 0.78F;
         if (gridSpan < minRaySpan) {
            minRaySpan = gridSpan;
         }
      }
      float targetFar = Mth.clamp(minRaySpan * 0.84F, 44.0F, Math.max(48.0F, event.getFarPlaneDistance()));
      float blendedFar = Mth.lerp(fogW * 0.82F, event.getFarPlaneDistance(), targetFar);
      float blendedNear = Math.min(event.getNearPlaneDistance(), blendedFar * 0.42F);
      if (blendedFar < event.getFarPlaneDistance() - 0.5F) {
         event.setNearPlaneDistance(blendedNear);
         event.setFarPlaneDistance(blendedFar);
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
      float fogW = INSTANCE.cachedFogWeight;
      if (fogW <= 0.01F || event.getCamera().getFluidInCamera() != FogType.NONE) {
         return;
      }
      float tint = fogW * 0.72F;
      event.setRed(Mth.lerp(tint, event.getRed(), 0.022F));
      event.setGreen(Mth.lerp(tint, event.getGreen(), 0.062F));
      event.setBlue(Mth.lerp(tint, event.getBlue(), 0.165F));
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

   private static int computeLetterboxGuiHeight(int guiWidth, int guiHeight, float letterboxAmount) {
      return computeLetterboxPixelHeight(guiWidth, guiHeight, letterboxAmount);
   }
}
