package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.optics.AudioSilencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisProceduralAudio;
import QWQ.QingYi.annihilationblade.stellaris.pattern.SevenStarPattern;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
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
 * SA「真空衰变·坍缩」2.4s 一镜到底全屏程序化导演过场控制器（Step 8.2 完整体：S1 破云七星星球 → S2 超光速光行差跃迁 → S3 银河黑洞喷流俯冲回场）。
 * <p>
 * <ul>
 *   <li><b>零 Camera Mixin</b>：纯程序化虚拟镜头，由解析二阶临界阻尼弹簧（{@link CritSpring}）驱动三幕一镜到底连续运镜；</li>
 *   <li><b>实景 SA 精确锁步交接（storyTick 20 ~ 68t）</b>：自动接管本地施法者 SA，58t 放行后台 6 面 {@code WorldCapture} 预热，
 *       64~68t 锚定 {@link VacuumCollapseFx.CinematicAnchor} 释放保高光黑丝绒暗帷幕、径向缩放模糊与三射线动态地形雾无痕落回实景 A3/A4；</li>
 *   <li><b>纯电影声画隔离 + 44.1kHz 内存 PCM 电影音轨</b>：过场覆盖期通过 {@link AudioSilencer#setCutsceneIsolation} 屏蔽外界杂音与服务端原版雷鸣，
 *       播完或跳过时 0 帧逐采样余弦淡出并于 68t 轰然释放实景战场雷声；</li>
 *   <li><b>ESC 专属安全跳过</b>：由单职责 {@code StellarisKeyboardHandlerMixin} 拦截 ESC 触发 0.20s 黑丝绒退场而不弹暂停菜单，杜绝战斗按键误跳。</li>
 * </ul>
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

   // 实战 SA 绑定与单次消费防重入保护
   private WeakReference<VacuumCollapseFx> boundSaRef = new WeakReference<>(null);
   private WeakReference<VacuumCollapseFx> lastConsumedSaRef = new WeakReference<>(null);
   private boolean audioIsolatedByCutscene;
   @Nullable private StellarisProceduralAudio.Handle scoreAudioHandle;
   private float postHandoffFogRemainingSec;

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

   private volatile FrameSnapshot latestSnapshot;
   private volatile float cachedOpacity;
   private volatile float cachedLetterbox;
   private volatile float cachedAltKm;
   private volatile float cachedFogWeight;
   private volatile boolean cachedSaLocked;

   private StellarisCutsceneController() {
      this.rebuildStarSites(this.seed);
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
      this.envVariant = mapEnvKind(sa.environmentKind());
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
      this.rebuildStarSites(castSeed);
      this.snapAllSprings(initialTotalU);
      this.cachedOpacity = 0.05F;
      this.cachedLetterbox = 0.0F;
      this.cachedAltKm = 2.2F;
      this.cachedFogWeight = 0.45F;

      if (withScoreAndIso) {
         AudioSilencer.setCutsceneIsolation(true);
         this.audioIsolatedByCutscene = true;
         this.scoreAudioHandle = StellarisProceduralAudio.playCutsceneScore(slowScore, 1.0F);
      }

      this.latestSnapshot = this.buildSnapshot(initialTotalU, 0.05F, 0.0F, null);
   }

   /**
    * 供 {@code StellarisKeyboardHandlerMixin} 在无打开界面时拦截 ESC 调用。
    * 返回 {@code true} 表示本次 ESC 已被导演过场消费触发平滑跳过，阻止弹出原版暂停菜单。
    */
   public boolean tryConsumeEscSkip() {
      if (this.mode == PlayMode.IDLE || this.skipping) {
         return false;
      }
      if (this.elapsedSec < ESC_DEBOUNCE_SEC) {
         // 刚触发 100ms 内的误碰直接静默吞掉防闪弹暂停菜单，但不中断刚起手的过场
         return true;
      }
      this.requestSkip();
      return true;
   }

   /** 立即请求平滑跳过（0.20s 黑丝绒淡出 + 44.1kHz 逐采样 0 爆音音轨淡出 + 立即释放音频隔离）。 */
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

   /** 立即硬清空过场状态（切维度、登出、/stellaris debug clear 调用）。 */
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

   /** 过场显著覆盖画面时通知既有手部 Mixin 彻底隐藏第一人称手臂/持刀（原版与 Iris 双兼容）。 */
   public boolean shouldHideFirstPersonHand() {
      return this.mode != PlayMode.IDLE && this.cachedOpacity > 0.30F;
   }

   /** 过场激活期间退让原版准星、快捷栏、血条及 A1 开场幕标，保障纯净 2.39:1 电影银幕。 */
   public boolean shouldSuppressHud() {
      return this.mode != PlayMode.IDLE && this.cachedOpacity > 0.14F;
   }

   /** 兼容无参入口。 */
   @Nullable
   public FrameSnapshot advanceRenderFrame() {
      return this.advanceRenderFrame(0.0F);
   }

   /** 在渲染线程以暂停/切屏安全的高精度纳秒时钟推进虚拟镜头并返回本帧不可变快照。 */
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

      // 空闲时自动探测是否需要接管本地施法者的实战 SA（storyTick 20t 触发口）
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
            float inAlpha = smoothstep(LIVE_START_STORY_TICK, LIVE_START_STORY_TICK + 2.5F, st);
            float outAlpha = 1.0F - smoothstep(LIVE_END_STORY_TICK - 4.0F, LIVE_END_STORY_TICK, st);
            opacity = Mth.clamp(inAlpha * outAlpha, 0.0F, 1.0F);

            float suppIn = smoothstep(LIVE_START_STORY_TICK, LIVE_START_STORY_TICK + 2.2F, st);
            float suppOut = 1.0F - smoothstep(LIVE_END_STORY_TICK - 3.8F, LIVE_END_STORY_TICK - 0.4F, st);
            bound.setCinematicSuppression(Mth.clamp(suppIn * suppOut, 0.0F, 1.0F));

            // 66.2t 提前 3~4 tick 解除过场声画隔离，使 68t 落回实景刹那第 7~14 波星矢雷鸣轰然释放！
            if (st >= LIVE_END_STORY_TICK - 1.8F && this.audioIsolatedByCutscene) {
               AudioSilencer.setCutsceneIsolation(false);
               this.audioIsolatedByCutscene = false;
            }

            // 切入前（20~23t）与回场期（63~68t）激活三射线动态地形雾防远方未加载区块硬切边
            float fogEntry = smoothstep(LIVE_START_STORY_TICK - 0.5F, LIVE_START_STORY_TICK + 1.5F, st)
               * (1.0F - smoothstep(LIVE_START_STORY_TICK + 2.2F, LIVE_START_STORY_TICK + 4.0F, st));
            float fogExit = smoothstep(LIVE_END_STORY_TICK - 5.5F, LIVE_END_STORY_TICK - 2.0F, st);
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
         float inAlpha = smoothstep(0.0F, fadeInDur, this.elapsedSec);
         float outAlpha = 1.0F - smoothstep(Math.max(fadeInDur, this.durationSec - fadeOutDur), this.durationSec, this.elapsedSec);
         opacity = Mth.clamp(inAlpha * outAlpha, 0.0F, 1.0F);
         if (this.skipping) {
            opacity *= Mth.clamp(this.skipFadeRemainingSec / SKIP_FADE_SEC, 0.0F, 1.0F);
         }
         this.cachedFogWeight = (1.0F - opacity) * smoothstep(0.02F, 0.25F, opacity) * 0.65F;
      }

      float targetLetterbox = smoothstep(0.02F, 0.26F, opacity);
      this.stepAllSprings(totalU, targetLetterbox, dt, liveAnchor);

      float letterbox = Mth.clamp(this.spLetterbox.value, 0.0F, 1.0F);
      FrameSnapshot snap = this.buildSnapshot(totalU, opacity, letterbox, liveAnchor);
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

   /** 自动探测本地施法者正在进行的 LIVE SA 并在 20t 触发口无缝接管。 */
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

   /** 客户端 tick：世界切换清理、暂停时钟续接与 SA 触发检测。 */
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

   /** 向星穹引擎光学状态机注入三幕过场光效参数（星芒 / 径向缩放模糊 / 色差 / 回场黑丝绒暗帷幕）。 */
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

      // 三幕精准冷青水平变形星芒（高阈值严控不糊屏）
      float s1Streak = (0.26F + 0.52F * snap.cloudBreakBurst() + 0.35F * snap.warpPull()) * snap.s1Weight();
      float s2Streak = (0.38F + 0.52F * snap.warpBeta() + 0.45F * snap.capturePull()) * snap.s2Weight();
      float s3Streak = (0.42F + 0.48F * snap.bhAwaken() + 0.55F * snap.bhDive()) * snap.s3Weight();
      float streak = (s1Streak + s2Streak + s3Streak) * Math.max(op, 0.35F);
      optics.addAnamorphicStreak(streak, 1.62F, 0x7AE8FF);

      // S2 高速跃迁 & S3 喷流冲刺回场：注入 10-tap 蓝噪径向缩放模糊与微 RGB 色差
      if (snap.handoffZoomBlur() > 0.005F) {
         optics.addZoomBlur(snap.handoffZoomBlur(), new float[]{0.5F, 0.5F});
      }
      if (snap.handoffAberration() > 0.005F) {
         optics.addAberration(snap.handoffAberration());
      }
      // 64~68t 实景交接峰点：释放短促选择性保高光黑丝绒暗帷幕
      if (snap.handoffDarkVeil() > 0.005F) {
         optics.addSelectiveDarkVeil(snap.handoffDarkVeil());
      }
      // 满屏覆盖期过场内置独立曝光，关闭全局 1×1 自动曝光防震荡
      if (op >= 0.94F) {
         optics.autoExposureWeight = 0.0F;
      }
   }

   /** 破云穿顶、曲率点火与沿喷流高速俯冲注入克制低频映画微震（严格遵守原版 screenEffectScale）。 */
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

   /** 根据当前客户端所在维度与玩家头顶天空光照自动推断最贴切的过场维度变体。 */
   public static EnvVariant detectCurrentEnvironment() {
      Minecraft mc = Minecraft.getInstance();
      ClientLevel level = mc.level;
      if (level == null) {
         return EnvVariant.OVERWORLD_OPEN;
      }
      if (level.dimension() == Level.END) {
         return EnvVariant.END_VOID;
      }
      if (level.dimension() == Level.NETHER) {
         return EnvVariant.NETHER_CAVERN;
      }
      if (mc.player != null && !level.canSeeSky(mc.player.blockPosition().above(2))) {
         return EnvVariant.CAVE_ENCLOSED;
      }
      return EnvVariant.OVERWORLD_OPEN;
   }

   private static EnvVariant mapEnvKind(VacuumCollapseFx.EnvironmentKind kind) {
      return switch (kind) {
         case CAVE_ENCLOSED -> EnvVariant.CAVE_ENCLOSED;
         case NETHER_CAVERN -> EnvVariant.NETHER_CAVERN;
         case END_VOID -> EnvVariant.END_VOID;
         default -> EnvVariant.OVERWORLD_OPEN;
      };
   }

   /** 依据 SevenStarPattern 确定性星座锚点同步生成 S1 极平面坐标与 S3 天文刻度环 7 枚角位。 */
   private void rebuildStarSites(long castSeed) {
      for (int i = 0; i < SevenStarPattern.STAR_COUNT; i++) {
         Vec3 off = SevenStarPattern.starAnchorOffset(castSeed, i, 1.0);
         float sx = Mth.clamp((float)off.x, -1.0F, 1.0F);
         float sz = Mth.clamp((float)off.z, -1.0F, 1.0F);
         this.starSitesPacked[i * 2] = sx;
         this.starSitesPacked[i * 2 + 1] = sz;
         this.ringSiteAngles[i] = (float)Math.atan2(sz, sx);
      }
   }

   /** 评估 S1 目标运镜姿态（含尾段 0.76~1.00 曲率拉弓抬头望向深空银河核球）。 */
   private void evaluateS1TargetPose(float s1U, float[] out) {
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
      } else if (s1U < 0.84F || !this.mode.fullTriAct) {
         float k = smoothstep(0.60F, this.mode.fullTriAct ? 0.84F : 1.0F, s1U);
         float endBoost = (this.envVariant == EnvVariant.END_VOID) ? 1.24F : 1.0F;
         altLog = Mth.lerp(k, (float)Math.log(460.0), (float)Math.log(2450.0 * endBoost));
         offX = Mth.lerp(k, -280.0F, -1080.0F * endBoost);
         offZ = Mth.lerp(k, 640.0F, 2450.0F * endBoost);
         tgtX = Mth.lerp(k, 140.0F, 240.0F);
         tgtY = Mth.lerp(k, -95.0F, -520.0F);
         tgtZ = Mth.lerp(k, -130.0F, -280.0F);
         rollDeg = Mth.lerp(k, -7.6F, -4.0F);
         fovDeg = Mth.lerp(k, 60.0F, this.envVariant == EnvVariant.END_VOID ? 62.0F : 56.0F);
      } else {
         // 全三幕模式尾段（0.84 ~ 1.00）：高轨拉起准星对准银河深空并极速拉开 FOV 准备曲率跃迁点火
         float k = smoothstep(0.84F, 1.0F, s1U);
         float endBoost = (this.envVariant == EnvVariant.END_VOID) ? 1.24F : 1.0F;
         altLog = Mth.lerp(k, (float)Math.log(2450.0 * endBoost), (float)Math.log(3200.0 * endBoost));
         offX = Mth.lerp(k, -1080.0F * endBoost, -1320.0F * endBoost);
         offZ = Mth.lerp(k, 2450.0F * endBoost, 2860.0F * endBoost);
         tgtX = Mth.lerp(k, 240.0F, 920.0F);
         tgtY = Mth.lerp(k, -520.0F, 1850.0F);
         tgtZ = Mth.lerp(k, -280.0F, -2400.0F);
         rollDeg = Mth.lerp(k, -4.0F, -12.5F);
         fovDeg = Mth.lerp(k, this.envVariant == EnvVariant.END_VOID ? 62.0F : 56.0F, 82.0F);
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
   private void evaluateS23TargetPose(float totalU, @Nullable VacuumCollapseFx.CinematicAnchor anchor, float[] out) {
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
         // S2 跃迁段：FOV 极速张开至 94° 并在引力捕获尾段急收回 62°，伴优雅失重滚转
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
         // S3 《星际穿越》卡冈图雅级近赤道低仰角双拱翻折构图（4.5° ~ 12.5°）+ 倾斜 27° 外置刻度环立体环抱全画幅！
         float diveA = smoothstep(0.0F, 0.48F, s3Local);
         float diveB = smoothstep(0.42F, 1.0F, s3Local);
         float dist = (float)Math.exp(Mth.lerp(diveA * 0.42F + diveB * 0.58F, Math.log(11.8), Math.log(4.55)));
         float azim = Mth.lerp(diveA, -0.28F, -0.04F) + 0.22F * diveB;
         float elev = Mth.lerp(diveA, 0.065F, 0.115F) + 0.11F * diveB;

         float cosE = Mth.cos(elev);
         camX = dist * cosE * Mth.sin(azim);
         camY = dist * Mth.sin(elev);
         camZ = dist * cosE * Mth.cos(azim);

         // 尾段俯冲令黑洞奇点紧扣光轴中心（防止径向缩放模糊将亮光子环横向拖入纯黑事件视界），靠大仰角环绕 + 剧烈滚转 + 指数拉近制造 IMAX 冲压感！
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

   private void snapAllSprings(float totalU) {
      float[] p1 = new float[8];
      this.evaluateS1TargetPose(Mth.clamp(totalU / 0.345F, 0.0F, 1.0F), p1);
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
      this.evaluateS23TargetPose(totalU, null, p23);
      this.spBhCamX.snap(p23[0]);
      this.spBhCamY.snap(p23[1]);
      this.spBhCamZ.snap(p23[2]);
      this.spBhAimX.snap(p23[3]);
      this.spBhAimY.snap(p23[4]);
      this.spBhAimZ.snap(p23[5]);
      this.spS23Roll.snap(p23[6]);
      this.spS23Fov.snap(p23[7]);
   }

   private void stepAllSprings(float totalU, float targetLetterbox, float dt, @Nullable VacuumCollapseFx.CinematicAnchor anchor) {
      float paceScale = this.mode.slowMotion ? 1.0F : 2.6F;
      float omegaPos = 7.5F * paceScale;
      float omegaAim = 6.4F * paceScale;

      float[] p1 = new float[8];
      this.evaluateS1TargetPose(Mth.clamp(totalU / 0.345F, 0.0F, 1.0F), p1);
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
      this.evaluateS23TargetPose(totalU, anchor, p23);
      this.spBhCamX.step(p23[0], omegaPos, dt);
      this.spBhCamY.step(p23[1], omegaPos, dt);
      this.spBhCamZ.step(p23[2], omegaPos, dt);
      this.spBhAimX.step(p23[3], omegaAim, dt);
      this.spBhAimY.step(p23[4], omegaAim, dt);
      this.spBhAimZ.step(p23[5], omegaAim, dt);
      this.spS23Roll.step(p23[6], 5.8F * paceScale, dt);
      this.spS23Fov.step(p23[7], 7.0F * paceScale, dt);
   }

   private FrameSnapshot buildSnapshot(
      float totalU,
      float opacity,
      float letterbox,
      @Nullable VacuumCollapseFx.CinematicAnchor anchor
   ) {
      // 1. 三幕权重与一镜到底平滑交接窗计算
      float s1Progress = Mth.clamp(totalU / 0.345F, 0.0F, 1.0F);
      float s1Weight;
      float s2s3Weight;
      float s2Weight;
      float s3Weight;

      if (this.mode == PlayMode.DEBUG_S1_SLOW || this.mode == PlayMode.DEBUG_S1_FAST) {
         s1Weight = 1.0F;
         s2s3Weight = 0.0F;
         s2Weight = 0.0F;
         s3Weight = 0.0F;
      } else if (this.mode == PlayMode.DEBUG_S2_SLOW) {
         s1Weight = 0.0F;
         s2s3Weight = 1.0F;
         s2Weight = 1.0F;
         s3Weight = 0.0F;
      } else if (this.mode == PlayMode.DEBUG_S3_SLOW) {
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

      ActPhase actPhase;
      if (s2s3Weight <= 0.01F) {
         actPhase = ActPhase.S1_ASCENT;
      } else if (s1Weight > 0.01F) {
         actPhase = ActPhase.S1_S2_LEAP;
      } else if (s3Weight < 0.50F) {
         actPhase = ActPhase.S2_HYPERLEAP;
      } else {
         actPhase = ActPhase.S3_BH_DESCENT;
      }

      // 2. S1 球面正交基
      float localY = (float)Math.exp(this.spLogAlt.value);
      float localX = this.spOffX.value;
      float localZ = this.spOffZ.value;
      float roX = localX;
      float roY = PLANET_RADIUS_KM + localY;
      float roZ = localZ;
      float rCam = (float)Math.sqrt((double)roX * roX + (double)roY * roY + (double)roZ * roZ);
      float radialAltKm = Math.max(0.15F, rCam - PLANET_RADIUS_KM);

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
      float sunIntensity = switch (this.envVariant) {
         case NETHER_CAVERN -> 15.5F;
         case END_VOID -> 14.0F;
         default -> 18.5F;
      };

      float breakDist = (radialAltKm - 13.5F) / 4.2F;
      float cloudBreakBurst = (this.envVariant == EnvVariant.END_VOID)
         ? 0.0F
         : (float)Math.exp(-breakDist * breakDist) * (1.0F - smoothstep(0.42F, 0.58F, s1Progress));
      float pillarSurge = 0.55F + 0.45F * smoothstep(0.08F, 0.85F, s1Progress);
      float speedNorm = smoothstep(0.04F, 0.22F, s1Progress) * (1.0F - smoothstep(0.55F, 0.88F, s1Progress));
      float warpPull = this.mode.fullTriAct ? smoothstep(0.255F, 0.340F, totalU) : 0.0F;

      float fov1 = Mth.clamp(this.spFov.value, 42.0F, 92.0F);
      float tanHalfFov1 = (float)Math.tan(Math.toRadians(fov1 * 0.5F));

      // 3. S2/S3 虚拟相机与物理参数
      float s2Local = Mth.clamp((totalU - 0.333333F) / 0.333333F, 0.0F, 1.0F);
      float s3Local = Mth.clamp((totalU - 0.666667F) / 0.333333F, 0.0F, 1.0F);

      float warpBeta = Mth.clamp(
         0.20F + 0.74F * (float)Math.sin(Mth.clamp(s2Local * 1.08F, 0.0F, 1.0F) * Math.PI * 0.82F)
            * (1.0F - 0.52F * smoothstep(0.80F, 1.0F, s2Local)),
         0.12F, 0.94F
      );
      float warpTravelPhase = s2Local * (this.mode.slowMotion ? 16.0F : 10.5F);
      float capturePull = this.mode == PlayMode.DEBUG_S2_SLOW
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

      // 黑洞自旋轴微斜 14°（令双极喷流以凌厉斜线刺破 2.39:1 电影银幕），外置刻度环再呈 27° 优雅立体倾角
      Vector3f bhAxis = new Vector3f(-0.22F, 0.97F, 0.09F).normalize();
      if (anchor != null && anchor.blackHoleAxis() != null && anchor.blackHoleAxis().lengthSquared() > 0.01F) {
         Vector3f liveAx = new Vector3f(anchor.blackHoleAxis()).normalize();
         bhAxis.lerp(liveAx, 0.50F).normalize();
      }
      float ringTiltRad = 0.48F; // 约 27.5° 立体倾角，在近赤道卡冈图雅双拱构图下依然大椭圆立体环抱黑洞！

      // 4. S2 峰段 / S3 俯冲冲出实景交接的电影后处理驱动（径向缩放模糊 / 色差 / 保高光黑丝绒暗帷幕）
      float ignPulse = (this.mode.fullTriAct) ? (float)Math.exp(-Math.pow((totalU - 0.335F) / 0.032F, 2.0)) : 0.0F;
      float exitPulse = (this.mode == PlayMode.LIVE_SA || this.mode == PlayMode.DEBUG_FULL_FAST || this.mode == PlayMode.DEBUG_FULL_SLOW)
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
      float handoffDarkVeil = (this.mode == PlayMode.LIVE_SA)
         ? Mth.clamp(exitPulse * 0.62F, 0.0F, 0.62F)
         : 0.0F;
      float handoffFlash = Mth.clamp(exitPulse * 0.68F, 0.0F, 0.72F);

      return new FrameSnapshot(
         true,
         this.mode,
         actPhase,
         this.envVariant,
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
         this.seed01,
         this.elapsedSec,
         this.starSitesPacked.clone(),
         this.ringSiteAngles.clone()
      );
   }

   private static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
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
      float textAlpha = Mth.clamp(snap.opacity() * smoothstep(0.02F, 0.16F, snap.totalProgress() + 0.06F), 0.0F, 1.0F);
      int alphaByte = Math.round(textAlpha * 212.0F);
      if (alphaByte < 8) {
         return;
      }

      // 1. 右下角黑边内极简冷银青 ESC 跳过提示（绝不遮挡一像素有效银幕）
      Component skipHint = Component.translatable("hud.annihilationblade.cutscene.skip_hint");
      int hintW = font.width(skipHint);
      int hintX = sw - hintW - 14;
      int hintY = barGuiH >= 14 ? (sh - barGuiH / 2 - 4) : (sh - 16);
      g.drawString(font, skipHint, hintX, hintY, (alphaByte << 24) | 0xA8DCF8, false);

      // 2. 左上角黑边内三幕动态天文遥测微标（凸显星穹「宏观天体 × 毫米精密尺度并置」）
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

   /**
    * Step 8.2 三射线动态地形雾（借鉴 FatePhantasms 公开思路，100% 原创实现，零新 Mixin）：
    * 在过场切入与 63~74t 回落实景窗口内，沿水平视线中/左/右三条射线与已加载视距边界求有效柔化距离，
    * 平滑收束 FOG_TERRAIN 远平面防止高空/远景未加载区块出现惨白硬切边。
    */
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
      // 沿水平视角中心与左右 ±32° 三射线估算相对已加载视距的安全雾边界（防止边角切块突兀显露）
      float yawRad = (float)Math.toRadians(event.getCamera().getYRot());
      float minRaySpan = loadedRadius;
      float[] offsets = new float[]{0.0F, -0.5585F, 0.5585F};
      for (float angOff : offsets) {
         float a = yawRad + angOff;
         float dirFactor = Math.max(Math.abs(Mth.sin(a)), Math.abs(Mth.cos(a)));
         // 方形区块网格对角线方向实际可视距离受 L∞ 范数约束，取最短射线交距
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

   /** 计算 2.39:1 宽银幕电影黑边在当前视口下的单侧像素高度（21:9 超宽屏自动归零不挤压画面）。 */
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
