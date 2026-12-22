package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.spatial_fracture;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.SpatialFracturePattern;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusRenderModule;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.network.ModNetwork;
import QWQ.QingYi.annihilationbladeex.network.SaCutsceneSkipPacket;
import QWQ.QingYi.annihilationbladeex.render_engine.CameraShakeImpulse;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineCutsceneBridge;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.AudioSilencer;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.DimensionAcousticDirector;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import java.lang.ref.WeakReference;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 湮灭之刃 SA「空间破碎·万象裂隙」22.80s 六幕破界电影导演过场总控制器。
 * <p>
 * 统筹：
 * <ul>
 *   <li><b>Prologue（0 ~ 56t / 2.80s）</b>：实景真 3D 机械黑曜双环炮 × 居合压阵导演机位 → 46~56t 真 3D 碎屏破界掀开切入异空间；</li>
 *   <li><b>Act I（56 ~ 136t / 4.00s）</b>：万象碎界·镜面裂谷（WorldCapture 真实战场映射进旋转碎镜 + 镜间冰青/洋红居合斩线）；</li>
 *   <li><b>Act II（136 ~ 220t / 4.20s）</b>：高维审视·碎星终焉核（原画冷蓝崩解星核 × 三轴黑曜铂银巨环 × 4D 线框 × 高维拓扑纵缝）；</li>
 *   <li><b>Act III（220 ~ 310t / 4.50s）</b>：维度降维·现实格式化（中央暗猩红/瓷白高危告警 → 纯白剃刀扫描刷写 100% 纯黑瓷白 CAD + [REDACTED]）；</li>
 *   <li><b>Act IV（310 ~ 370t / 3.00s）</b>：奇点归零（物理 CRT 纵→横折叠压扁 + 零色散纯白星芒 → 0.5s 绝对死寂 → 4 拍 12fps 手绘居合劈屏）；</li>
 *   <li><b>Act V（370 ~ 456t / 4.30s）</b>：碎星超新星·破镜回场（冷靛×冰青×铂银×克制洋红超新星 + 碎镜倒卷拼合砸回真实战场）；</li>
 *   <li>支持 {@code EPIC_HYBRID} / {@code SPACE_ONLY} / {@code OFF} 三档模式、多导演抢占仲裁、{@code ESC} 0ms 瞬跳与单幕调试审片。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusCutsceneController {
   public static final TerminusCutsceneController INSTANCE = new TerminusCutsceneController();

   public static final float LIVE_DURATION_TICKS = (float)SpatialFracturePattern.CUTSCENE_END_TICK; // 456t
   public static final float LIVE_DURATION_SEC = LIVE_DURATION_TICKS / 20.0F; // 22.80s
   private static final float SKIP_FADE_SEC = 0.16F;
   private static final float ESC_DEBOUNCE_SEC = 0.10F;

   public enum PlayMode {
      IDLE("IDLE", false, false),
      LIVE_HYBRID("LIVE-HYBRID", true, true),
      LIVE_SPACE_ONLY("LIVE-SPACE", true, false),
      DEBUG_FULL("DEBUG-FULL", true, true),
      DEBUG_SPACE_ONLY("DEBUG-SPACE", true, false),
      DEBUG_PROLOGUE("DEBUG-PROLOGUE", false, true),
      DEBUG_ACT1("DEBUG-ACT1", false, false),
      DEBUG_ACT2("DEBUG-ACT2", false, false),
      DEBUG_ACT3("DEBUG-ACT3", false, false),
      DEBUG_ACT4("DEBUG-ACT4", false, false),
      DEBUG_ACT5("DEBUG-ACT5", false, false),
      DEBUG_ALERT("DEBUG-ALERT", false, false);

      public final String tag;
      public final boolean fullSequence;
      public final boolean usesDirectorCamera;

      PlayMode(String tag, boolean fullSequence, boolean usesDirectorCamera) {
         this.tag = tag;
         this.fullSequence = fullSequence;
         this.usesDirectorCamera = usesDirectorCamera;
      }
   }

   public enum ActPhase {
      PROLOGUE_CANNON("PROLOGUE // CANNON"),
      ACT1_MIRROR_CANYON("ACT I // MIRROR FRACTURE"),
      ACT2_SHATTERED_CORE("ACT II // STAR CORE"),
      ACT3_BLUEPRINT_FORMAT("ACT III // REALITY FORMAT"),
      ACT4_CRT_ZERO("ACT IV // SINGULARITY ZERO"),
      ACT5_SUPERNOVA_RETURN("ACT V // REENTRY");

      public final String tag;

      ActPhase(String tag) {
         this.tag = tag;
      }
   }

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
      float centerV,
      boolean anamorphicMonochrome,
      float impactBeatFloat
   ) implements EngineCutsceneBridge.CinemaPostSpec {
      @Override
      public boolean anamorphicMonochrome() {
         return this.anamorphicMonochrome;
      }
   }

   public record FrameSnapshot(
      boolean active,
      PlayMode mode,
      ActPhase actPhase,
      float totalProgress,
      float storyTick,
      float opacity,
      float letterboxAmount,
      float timeSec,
      float totalDurationSec,
      float seed01,
      float handoffFlash,
      // Prologue 碎屏转场
      float screenBreakProgress,
      // 5 幕局部进度与权重
      float act1Progress,
      float act2Progress,
      float act3Progress,
      float act4Progress,
      float act5Progress,
      float act1Weight,
      float act2Weight,
      float act3Weight,
      float act4Weight,
      float act5Weight,
      // Act I -> Act II 十字斩碎镜群与向四周拨幕参数
      float act1FinaleCleave,
      float act1FinalePart,
      float act1Act2BackdropMix,
      float act1CleaveFlash,
      // Act II 碎星核参数
      float starCoreYaw,
      float starCorePitch,
      float starCoreDist,
      float starCoreRoll,
      float slitOpen,
      float alertAlpha,
      float alertProgress,
      // Act III 蓝图格式化参数
      float blueprintSweepU,
      float blueprintSliceErase,
      float blueprintRedactPop,
      // Act IV CRT 归零与 4 拍居合参数
      float crtVertSquash,
      float crtHorizSquash,
      float silenceMix,
      float slashStage,
      float slashFlash,
      // Act V 4D 拓扑魔方蓄力锁魂、高强度砸脸与神识归体参数
      float curtainSplit,
      float reentryMix,
      float slamCoil,
      float slamBallistic,
      float slamAftermath,
      CinemaPost cinemaPost
   ) implements EngineCutsceneBridge.CutsceneSnapshot {
   }

   private PlayMode mode = PlayMode.IDLE;
   private long seed = 0xAB305A01L;
   private float seed01 = 0.37F;
   private float elapsedSec;
   private float durationSec = LIVE_DURATION_SEC;
   private boolean skipping;
   private float skipFadeRemainingSec;
   private long lastFrameNs;
   private int lastCueMask;

   private WeakReference<TerminusSpatialFractureFx> boundSaRef = new WeakReference<>(null);
   private WeakReference<TerminusSpatialFractureFx> consumedSaRef = new WeakReference<>(null);
   private volatile FrameSnapshot latestSnapshot;
   private volatile boolean audioSilencedByUs;

   private TerminusCutsceneController() {
   }

   public boolean isActive() {
      return this.mode != PlayMode.IDLE;
   }

   /** 当前是否正为指定 SA 实例运行纯异空间（SPACE_ONLY）直播过场，用于跳过本机前 2.3s 实景炮口音画错位。 */
   public boolean isLiveSpaceOnlyFor(@Nullable TerminusSpatialFractureFx sa) {
      return sa != null && this.mode == PlayMode.LIVE_SPACE_ONLY && this.boundSaRef.get() == sa;
   }

   @Nullable
   public FrameSnapshot latestSnapshot() {
      return this.latestSnapshot;
   }

   public boolean shouldSuppressHud() {
      FrameSnapshot s = this.latestSnapshot;
      return s != null && s.active() && (s.opacity() > 0.08F || s.letterboxAmount() > 0.08F);
   }

   public boolean shouldHideFirstPersonHand() {
      FrameSnapshot s = this.latestSnapshot;
      if (s == null || !s.active()) {
         return false;
      }
      if (s.slamAftermath() > 0.04F) {
         // 442.2t 4D 魔方将神识砸回本体的瞬间立即重现第一人称持刀双手，强化魂魄归体冲击感！
         return false;
      }
      return s.opacity() > 0.05F || TerminusDirectorCamera.INSTANCE.isActive();
   }

   /** 由实战 {@link TerminusSpatialFractureFx} 启动双栖或纯异空间导演过场。 */
   public void startLiveForSa(
      TerminusSpatialFractureFx sa,
      ModConfig.TerminusSaCinematicMode cfgMode,
      int casterId,
      Vec3 casterOrigin,
      Vec3 impactCenter,
      Vec3 beamDir,
      float ceilingClearance,
      boolean enclosed,
      long castSeed
   ) {
      if (cfgMode == ModConfig.TerminusSaCinematicMode.OFF || !TerminusShaders.spatialCutsceneReady() || !EnginePipeline.INSTANCE.active()) {
         return;
      }
      if (this.consumedSaRef.get() == sa) {
         return;
      }
      this.clearInternal(false);
      this.boundSaRef = new WeakReference<>(sa);
      this.consumedSaRef = new WeakReference<>(sa);
      boolean spaceOnly = cfgMode == ModConfig.TerminusSaCinematicMode.SPACE_ONLY;
      this.mode = spaceOnly ? PlayMode.LIVE_SPACE_ONLY : PlayMode.LIVE_HYBRID;
      if (!spaceOnly) {
         TerminusDirectorCamera.INSTANCE.beginSession(casterId, casterOrigin, impactCenter, beamDir, ceilingClearance, enclosed);
      }
      this.beginPlayback(castSeed, spaceOnly ? (LIVE_DURATION_SEC - 2.80F) : LIVE_DURATION_SEC);
   }

   /** 供 {@code /terminus debug test cutscene <mode>} 启动全幕或单幕预览。 */
   public boolean startDebug(PlayMode debugMode, long castSeed) {
      if (debugMode == null || debugMode == PlayMode.IDLE || !EnginePipeline.INSTANCE.active()) {
         return false;
      }
      if (debugMode != PlayMode.DEBUG_PROLOGUE && !TerminusShaders.spatialCutsceneReady()) {
         return false;
      }
      this.clearInternal(false);
      this.mode = debugMode;
      Minecraft mc = Minecraft.getInstance();
      Player player = mc.player;
      if (debugMode.usesDirectorCamera && player != null) {
         Vec3 eye = player.getEyePosition();
         Vec3 look = player.getLookAngle().normalize();
         TerminusDirectorCamera.INSTANCE.beginSession(
            player.getId(), player.position(), eye.add(look.scale(18.0)), look, 64.0F, false
         );
      }
      float dur = switch (debugMode) {
         case DEBUG_FULL -> LIVE_DURATION_SEC;
         case DEBUG_SPACE_ONLY -> 20.0F;
         case DEBUG_PROLOGUE -> 3.4F;
         case DEBUG_ACT1 -> 5.2F;
         case DEBUG_ACT2 -> 4.8F;
         case DEBUG_ACT3 -> 5.0F;
         case DEBUG_ACT4 -> 3.8F;
         case DEBUG_ACT5 -> 5.0F;
         case DEBUG_ALERT -> 4.0F;
         default -> LIVE_DURATION_SEC;
      };
      this.beginPlayback(castSeed, dur);
      return true;
   }

   private void beginPlayback(long castSeed, float durSec) {
      this.seed = castSeed;
      this.seed01 = (float)((castSeed & 0xFFFFL) / 65535.0);
      this.durationSec = Math.max(1.5F, durSec);
      this.elapsedSec = 0.0F;
      this.skipping = false;
      this.skipFadeRemainingSec = 0.0F;
      this.lastFrameNs = System.nanoTime();
      this.lastCueMask = 0;
      EngineCutsceneBridge.notifyDirectorActivated(TerminusRenderModule.DIRECTOR_ID);
      this.advanceRenderFrame(0.0F);
   }

   /** ESC 键 0ms 瞬时平滑跳过（实战模式下同步通知服务端跳过过场并在 5 tick 后发伤害）。 */
   public boolean tryConsumeEscSkip() {
      if (this.mode == PlayMode.IDLE) {
         return false;
      }
      if (this.elapsedSec < ESC_DEBOUNCE_SEC && !this.skipping) {
         return true;
      }
      if (!this.skipping) {
         boolean notifyServer = (this.mode == PlayMode.LIVE_HYBRID || this.mode == PlayMode.LIVE_SPACE_ONLY)
            && Minecraft.getInstance().getConnection() != null;
         this.skipLocally();
         if (notifyServer) {
            ModNetwork.sendSaCutsceneSkip(SaCutsceneSkipPacket.SA_TERMINUS_SPATIAL_FRACTURE);
         }
      }
      return true;
   }

   /** 仅在本地平滑淡出退出过场（用于抢占、服务端中止与调试收尾，不向服务端回发跳过包）。 */
   public void skipLocally() {
      if (this.mode == PlayMode.IDLE || this.skipping) {
         return;
      }
      this.skipping = true;
      this.skipFadeRemainingSec = SKIP_FADE_SEC;
      TerminusSpatialAudioDirector.fadeOutCutsceneAudio();
      TerminusDirectorCamera.INSTANCE.deactivate();
   }

   public void clear() {
      this.clearInternal(true);
   }

   private void clearInternal(boolean clearConsumed) {
      this.mode = PlayMode.IDLE;
      this.latestSnapshot = null;
      this.skipping = false;
      this.skipFadeRemainingSec = 0.0F;
      this.boundSaRef = new WeakReference<>(null);
      if (clearConsumed) {
         this.consumedSaRef = new WeakReference<>(null);
      }
      TerminusDirectorCamera.INSTANCE.deactivate();
      TerminusSpatialAudioDirector.fadeOutCutsceneAudio();
      if (this.audioSilencedByUs) {
         this.audioSilencedByUs = false;
      }
   }

   public void tick(@Nullable ClientLevel level, boolean paused) {
      if (level == null) {
         this.clear();
         return;
      }
      if (this.mode == PlayMode.IDLE || paused) {
         return;
      }
      // 实战绑定的 SA 若被异常中止则同步平滑退场
      if (this.mode == PlayMode.LIVE_HYBRID || this.mode == PlayMode.LIVE_SPACE_ONLY) {
         TerminusSpatialFractureFx sa = this.boundSaRef.get();
         if (sa == null || !sa.alive() || sa.isCancelling()) {
            this.skipLocally();
            return;
         }
      }
      FrameSnapshot snap = this.latestSnapshot;
      if (snap != null && snap.opacity() > 0.35F) {
         AudioSilencer.requestSilence(3);
         DimensionAcousticDirector.requestDimensionField(0.75F, 0.55F, 0.08F);
         this.audioSilencedByUs = true;
      }
   }

   /** 每渲染帧推进过场编排，生成全着色器与电影 HUD 共用的不可变快照。 */
   public void advanceRenderFrame(float partialTick) {
      if (this.mode == PlayMode.IDLE) {
         this.latestSnapshot = null;
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      long nowNs = System.nanoTime();
      float dt = this.lastFrameNs == 0L ? (1.0F / 60.0F) : Mth.clamp((nowNs - this.lastFrameNs) / 1.0E9F, 0.0005F, 0.05F);
      this.lastFrameNs = nowNs;
      if (mc.isPaused()) {
         return;
      }

      if (this.skipping) {
         this.skipFadeRemainingSec -= dt;
         if (this.skipFadeRemainingSec <= 0.0F) {
            this.clearInternal(false);
            return;
         }
      } else {
         this.elapsedSec += dt;
      }

      // 实战模式严格锁步 SA 权威时间轴（避免帧率波动与 524t 实景处决脱节）
      float storyTick;
      if (this.mode == PlayMode.LIVE_HYBRID || this.mode == PlayMode.LIVE_SPACE_ONLY) {
         TerminusSpatialFractureFx sa = this.boundSaRef.get();
         if (sa == null || !sa.alive()) {
            this.clearInternal(false);
            return;
         }
         storyTick = sa.storyAge(partialTick);
         if (storyTick >= LIVE_DURATION_TICKS && !this.skipping) {
            this.clearInternal(false);
            return;
         }
         if (this.mode == PlayMode.LIVE_SPACE_ONLY && storyTick < SpatialFracturePattern.SPACE_ENTRY_TICK) {
            storyTick = Mth.lerp(storyTick / Math.max(1.0F, (float)SpatialFracturePattern.SPACE_ENTRY_TICK),
               (float)SpatialFracturePattern.ACT1_START_TICK, (float)SpatialFracturePattern.ACT1_START_TICK + 20.0F);
         }
      } else {
         if (this.elapsedSec >= this.durationSec && !this.skipping) {
            this.clearInternal(true);
            return;
         }
         storyTick = mapDebugStoryTick(this.mode, Mth.clamp(this.elapsedSec / Math.max(this.durationSec, 0.1F), 0.0F, 1.0F));
      }

      this.latestSnapshot = this.buildSnapshot(storyTick, this.skipping ? Mth.clamp(this.skipFadeRemainingSec / SKIP_FADE_SEC, 0.0F, 1.0F) : 1.0F);
   }

   public void contributeOptics(OpticsState optics) {
      FrameSnapshot s = this.latestSnapshot;
      if (s == null || !s.active()) {
         return;
      }
      optics.streakTintR = 0.22F;
      optics.streakTintG = 0.88F;
      optics.streakTintB = 1.00F;
      if (s.cinemaPost().anamorphicMonochrome()) {
         optics.anamorphicMonochrome = true;
         optics.streakTintR = 0.96F;
         optics.streakTintG = 0.98F;
         optics.streakTintB = 1.00F;
      }
      if (s.handoffFlash() > 0.01F) {
         optics.addFlash(0xBFF0FF, s.handoffFlash() * 0.55F);
      }
      // Act V 4D 拓扑魔方迎面轰砸眉心与神识归体瞬态径向动态模糊 + 边缘棱镜色散冲击波
      if (s.slamBallistic() > 0.25F && s.slamAftermath() <= 0.001F) {
         float rush = (s.slamBallistic() - 0.25F) / 0.75F;
         optics.zoomBlur = Math.max(optics.zoomBlur, rush * rush * 0.34F);
         optics.aberration = Math.max(optics.aberration, rush * rush * 0.28F);
      } else if (s.slamAftermath() > 0.001F && s.slamAftermath() < 0.75F) {
         float decay = 1.0F - smoothstep(0.0F, 0.72F, s.slamAftermath());
         optics.zoomBlur = Math.max(optics.zoomBlur, decay * 0.38F);
         optics.aberration = Math.max(optics.aberration, decay * 0.44F);
      }
   }

   private FrameSnapshot buildSnapshot(float tick, float skipMul) {
      float totalP = Mth.clamp(tick / LIVE_DURATION_TICKS, 0.0F, 1.0F);
      float timeSec = tick / 20.0F;

      // ─── 1. 更新真 3D 导演机位状态（Prologue 0~56t 与 420~456t 神识轰砸归体） ───
      if (this.mode.usesDirectorCamera && !this.skipping) {
         if (tick < 20.0F) {
            TerminusDirectorCamera.INSTANCE.updateState(TerminusDirectorCamera.Stage.SHOT0_IAIDO_STANCE, tick / 20.0F, 1.0F, true);
         } else if (tick < 40.0F) {
            TerminusDirectorCamera.INSTANCE.updateState(TerminusDirectorCamera.Stage.SHOT1_CANNON_LOCK, (tick - 20.0F) / 20.0F, 1.0F, true);
         } else if (tick < 56.0F) {
            TerminusDirectorCamera.INSTANCE.updateState(TerminusDirectorCamera.Stage.SHOT2_BEAM_DIVE, (tick - 40.0F) / 16.0F, 0.85F, true);
         } else if (tick >= 420.0F && tick < 456.0F) {
            // 420t 满屏过场态无感预切入，420~442.2t 随 4D 魔方轰向本体，442.2~456t 第一人称颅腔受击弹性回弹！
            TerminusDirectorCamera.INSTANCE.updateState(TerminusDirectorCamera.Stage.REENTRY_RETURN, (tick - 420.0F) / 36.0F, 0.0F, tick < 443.0F);
         } else {
            TerminusDirectorCamera.INSTANCE.deactivate();
         }
      }

      // ─── 2. 计算 2.39:1 电影黑边、全屏过场不透明度与 Prologue 碎屏进度 ───
      float letterbox = smoothstep(0.0F, 10.0F, tick) * (1.0F - smoothstep(443.0F, 455.0F, tick)) * skipMul;
      float screenBreak = (this.mode == PlayMode.LIVE_SPACE_ONLY || this.mode == PlayMode.DEBUG_SPACE_ONLY)
         ? 0.0F
         : smoothstep(46.0F, 56.0F, tick);

      float opacity;
      if (this.mode == PlayMode.DEBUG_PROLOGUE) {
         opacity = tick >= 46.0F ? smoothstep(46.0F, 56.0F, tick) * 0.95F : 0.0F;
      } else if (this.mode == PlayMode.LIVE_HYBRID || this.mode == PlayMode.DEBUG_FULL) {
         // 46~56t 碎屏交叉融合进入异空间，56~420t 100% 满屏独立 HDR 快速通道，
         // 420~456t 切入实景融合通道：使扑面砸来的 4D 魔方内腔提前锁定玩家真实视野，并在 442.2t 迎面砸穿归体！
         if (tick < 46.0F) {
            opacity = 0.0F;
         } else if (tick < 56.0F) {
            opacity = 0.92F;
         } else if (tick < 420.0F) {
            opacity = 1.0F;
         } else {
            opacity = 0.94F * (1.0F - smoothstep(454.5F, 456.0F, tick));
         }
      } else {
         opacity = smoothstep(0.0F, 4.0F, this.elapsedSec * 20.0F) * (1.0F - smoothstep(this.durationSec - 0.12F, this.durationSec, this.elapsedSec));
         opacity = Mth.clamp(opacity, 0.0F, 1.0F);
         if (tick >= 420.0F) {
            opacity = Math.min(opacity, 0.94F * (1.0F - smoothstep(454.5F, 456.0F, tick)));
         } else if (opacity > 0.95F) {
            opacity = 1.0F;
         }
      }
      opacity *= skipMul;

      // ─── 3. 判定五幕阶段与物理叙事跨幕权重 ───
      ActPhase phase;
      float w1 = 0.0F, w2 = 0.0F, w3 = 0.0F, w4 = 0.0F, w5 = 0.0F;
      if (tick < 56.0F) {
         phase = ActPhase.PROLOGUE_CANNON;
         w1 = (tick >= 46.0F) ? 1.0F : 0.0F;
      } else if (tick < 142.0F) {
         phase = ActPhase.ACT1_MIRROR_CANYON;
         w1 = 1.0F;
         if (tick >= 106.0F) {
            // 106~142t：Act II 碎星终焉核预先渲染进 scratchScene 作为真实深空底图，由 Act I 十字斩碎镜群并向四周拨开揭晓！
            w2 = 1.0F;
            this.triggerCueOnce(8);
         }
         if (tick >= 122.0F) {
            this.triggerCueOnce(1);
         }
      } else if (tick < 220.0F) {
         phase = ActPhase.ACT2_SHATTERED_CORE;
         w2 = 1.0F;
         this.triggerCueOnce(1);
      } else if (tick < 310.0F) {
         phase = ActPhase.ACT3_BLUEPRINT_FORMAT;
         w3 = 1.0F;
         if (tick >= 240.0F) {
            this.triggerCueOnce(3);
         }
      } else if (tick < 370.0F) {
         phase = ActPhase.ACT4_CRT_ZERO;
         w4 = 1.0F;
         if (tick >= 332.0F) {
            this.triggerCueOnce(4);
         }
         if (tick >= 346.0F) this.triggerCueOnce(10);
         if (tick >= 352.0F) this.triggerCueOnce(11);
         if (tick >= 358.0F) this.triggerCueOnce(12);
         if (tick >= 364.0F) this.triggerCueOnce(13);
      } else {
         phase = ActPhase.ACT5_SUPERNOVA_RETURN;
         w5 = 1.0F;
         this.triggerCueOnce(6);
         if (tick >= 442.0F) {
            this.triggerCueOnce(7);
         }
      }

      if (tick >= SpatialFracturePattern.ALERT_START_TICK && tick < SpatialFracturePattern.BLUEPRINT_SWEEP_TICK + 4.0F) {
         this.triggerCueOnce(2);
      }

      float p1 = Mth.clamp((tick - 56.0F) / 86.0F, 0.0F, 1.0F);
      float p2 = Mth.clamp((tick - 114.0F) / 106.0F, 0.0F, 1.0F);
      float p3 = Mth.clamp((tick - 220.0F) / 90.0F, 0.0F, 1.0F);
      float p4 = Mth.clamp((tick - 310.0F) / 60.0F, 0.0F, 1.0F);
      float p5 = Mth.clamp((tick - 370.0F) / 86.0F, 0.0F, 1.0F);

      // Act I -> Act II 终幕「十字斩碎镜群 → 向四周拨开碎片帷幕发现碎星终焉核」
      float act1FinaleCleave = smoothstep(106.0F, 117.0F, tick);
      float act1FinalePart = smoothstep(114.5F, 141.5F, tick);
      float act1Act2Mix = smoothstep(107.0F, 120.0F, tick);
      float act1CleaveFlash = (tick >= 106.0F && tick < 117.0F) ? (1.0F - smoothstep(106.5F, 116.5F, tick)) : 0.0F;

      // Act II 轨道机位与高维拓扑纵缝（镜群拨开初见时位于 6.05m 深空，随穿出碎片群平稳推近至 3.60m 主视角）
      float coreYaw = Mth.lerp(p2, -0.52F, 0.35F);
      float corePitch = Mth.lerp(p2, 0.26F, 0.04F);
      float coreDist = Mth.lerp(smoothstep(0.0F, 1.0F, p2), 6.05F, 3.60F);
      float coreRoll = Mth.sin(p2 * Mth.PI) * 0.07F;
      float slitOpen = smoothstep(0.45F, 0.92F, p2);

      // 中央「现实格式化高危告警」（212 ~ 242t，撞满瞬间被 240t 纯白剃刀波前撕裂！）
      float alertIn = smoothstep(212.0F, 217.0F, tick);
      float alertOut = 1.0F - smoothstep(239.0F, 243.0F, tick);
      float alertAlpha = alertIn * alertOut;
      float alertProg = Mth.clamp((tick - 212.0F) / 28.0F, 0.0F, 1.0F);

      // Act III 蓝图扫描波前、14 层切片蒸发与 [REDACTED] 弹入
      float bpSweep = Mth.lerp(smoothstep(240.0F, 266.0F, tick), -0.14F, 1.24F);
      float bpSlice = smoothstep(262.0F, 308.0F, tick);
      float bpRedact = smoothstep(254.0F, 282.0F, tick);

      // Act IV 物理 CRT 纵→横折叠 + 0.5s 死寂 + 4 拍片切刃断界剃刀处决
      float crtV = smoothstep(310.0F, 326.0F, tick);
      float crtH = smoothstep(322.0F, 336.0F, tick);
      float silenceMix = smoothstep(335.0F, 338.0F, tick) * (1.0F - smoothstep(345.0F, 347.0F, tick));
      TerminusSpatialAudioDirector.setScoreSilenceMask(silenceMix);
      if ((this.mode == PlayMode.DEBUG_FULL || this.mode == PlayMode.DEBUG_SPACE_ONLY) && tick >= 46.0F && tick < 62.0F) {
         TerminusSpatialAudioDirector.startCutsceneScoreIfIdle();
      }
      float slashStage = tick >= 346.0F ? Mth.clamp((tick - 346.0F) / 6.0F, 0.0F, 4.0F) : 0.0F;
      float slashLocalFrac = (tick >= 346.0F && tick < 370.0F) ? ((tick - 346.0F) % 6.0F) / 6.0F : 1.0F;
      float slashFlash = (tick >= 346.0F && tick < 370.0F) ? (1.0F - smoothstep(0.0F, 0.55F, slashLocalFrac)) : 0.0F;

      // Act V 多边形黑曜崩裂揭幕 + 4D 拓扑魔方蓄力锁魂（414~427t）→ 高强度迎面砸脸（427~442.2t）→ 神识砸回本体（442.2~456t）
      float curtainSplit = smoothstep(370.0F, 379.0F, tick);
      float reentryMix = smoothstep(436.0F, 456.0F, tick);
      float slamCoil = (tick >= 414.0F) ? smoothstep(414.0F, 427.0F, tick) : 0.0F;
      float slamBallistic = (tick >= 427.0F) ? Mth.clamp((tick - 427.0F) / 15.2F, 0.0F, 1.0F) : 0.0F;
      float slamAftermath = (tick >= 442.2F) ? Mth.clamp((tick - 442.2F) / 13.8F, 0.0F, 1.0F) : 0.0F;

      // ─── 4. 构建专属电影后处理与 12fps 冲击帧（移除遮挡 4D 魔方砸脸的水墨涂抹层，让真 3D 魔方贴脸撞击 100% 锐利直达视网膜！） ───
      boolean monoStreak = (tick >= 242.0F && tick < 348.0F);
      float impStrength = 0.0F;
      int impMode = 0;
      float impInk = 0.0F;
      float impR = 0.22F, impG = 0.88F, impB = 1.00F;
      float impTear = 0.0F;
      float impBeat = 0.0F;

      if (tick >= 346.0F && tick < 370.0F) {
         // 4 拍片切刃断界处决：仅在起刀 1.6t 施加克制高反差锐化，100% 保真 1.2px 剃刀细锋与玻璃断层！
         int beatIdx = Mth.clamp((int)((tick - 346.0F) / 6.0F), 0, 3);
         impBeat = (float)beatIdx;
         float beatIn = (tick - 346.0F) - beatIdx * 6.0F;
         impStrength = (beatIn < 1.8F) ? (1.0F - smoothstep(0.7F, 1.8F, beatIn)) * 0.42F : 0.0F;
         impMode = 3;
         impTear = 0.0F;
         if (beatIdx == 0) {
            impR = 0.96F; impG = 0.98F; impB = 1.00F;
         } else if (beatIdx == 1) {
            impR = 0.20F; impG = 0.90F; impB = 1.00F;
         } else if (beatIdx == 2) {
            impR = 0.36F; impG = 0.30F; impB = 1.00F;
         } else {
            impR = 0.24F; impG = 0.88F; impB = 1.00F;
         }
      }

      float streakW = (crtV > 0.35F && silenceMix < 0.5F && tick < 340.0F) ? 1.15F
                    : ((phase == ActPhase.ACT5_SUPERNOVA_RETURN) ? 0.56F : 0.38F);
      float bloomW = (phase == ActPhase.ACT4_CRT_ZERO && silenceMix > 0.5F) ? 0.42F : 0.52F;
      float ghostW = monoStreak ? 0.04F : 0.20F;
      float act4To5Flash = (tick >= 369.2F && tick < 373.8F) ? (1.0F - (tick - 369.2F) / 4.6F) * 0.52F : 0.0F;
      float soulSlamFlash = (tick >= 441.8F && tick < 446.2F) ? (1.0F - Math.abs(tick - 442.4F) / 3.8F) * 0.46F : 0.0F;
      float handoffFlash = Math.max(act4To5Flash, Math.max(0.0F, soulSlamFlash));

      CinemaPost post = new CinemaPost(
         1.04F, 0.15F, monoStreak ? 0.008F : 0.014F,
         bloomW, streakW, ghostW, 0.28F, 0.0F,
         0.5F, 0.5F, (phase == ActPhase.ACT5_SUPERNOVA_RETURN && slamAftermath < 0.01F) ? 0.30F : 0.0F, 0.95F, 0.22F, 0.84F, 1.00F, 0.78F,
         0.5F, 0.5F, 0.0F, 0.94F, 0.65F, 0.82F, 1.00F, 0.65F,
         0.55F,
         impStrength, impMode, impInk, impR, impG, impB, impTear,
         0.5F, 0.5F, monoStreak, impBeat
      );

      return new FrameSnapshot(
         true, this.mode, phase, totalP, tick, opacity, letterbox, timeSec, LIVE_DURATION_SEC, this.seed01, handoffFlash,
         screenBreak,
         p1, p2, p3, p4, p5,
         w1, w2, w3, w4, w5,
         act1FinaleCleave, act1FinalePart, act1Act2Mix, act1CleaveFlash,
         coreYaw, corePitch, coreDist, coreRoll, slitOpen, alertAlpha, alertProg,
         bpSweep, bpSlice, bpRedact,
         crtV, crtH, silenceMix, slashStage, slashFlash,
         curtainSplit, reentryMix, slamCoil, slamBallistic, slamAftermath,
         post
      );
   }

   private void triggerCueOnce(int bit) {
      int mask = 1 << bit;
      if ((this.lastCueMask & mask) != 0) {
         return;
      }
      this.lastCueMask |= mask;
      if (bit >= 10 && bit <= 13) {
         TerminusSpatialAudioDirector.playCutsceneKatanaBeat(bit - 10);
         CameraShakeImpulse.INSTANCE.trigger("terminus_cutscene_slash", CameraShakeImpulse.Style.CRISP_EXPLOSION,
            1.35F + (bit - 10) * 0.35F, 0.16F, 52.0F, 2.6F);
      } else {
         TerminusSpatialAudioDirector.playCutsceneActCue(bit);
         if (bit == 6) {
            CameraShakeImpulse.INSTANCE.trigger("terminus_cutscene_nova", CameraShakeImpulse.Style.LINEAR_SUSTAIN,
               2.2F, 0.55F, 48.0F, 2.8F);
         } else if (bit == 7) {
            // 442t 4D 拓扑超立方体轰砸眉心·神识归体爆震脉冲！
            CameraShakeImpulse.INSTANCE.trigger("terminus_cutscene_soul_slam", CameraShakeImpulse.Style.CRISP_EXPLOSION,
               3.15F, 0.42F, 54.0F, 3.0F);
         } else if (bit == 8) {
            // 106.5t Act I 尾段破障十字斩碎镜群脉冲
            CameraShakeImpulse.INSTANCE.trigger("terminus_cutscene_mirror_cleave", CameraShakeImpulse.Style.CRISP_EXPLOSION,
               1.65F, 0.22F, 50.0F, 2.5F);
         }
      }
   }

   private static float mapDebugStoryTick(PlayMode m, float u) {
      return switch (m) {
         case DEBUG_FULL -> u * LIVE_DURATION_TICKS;
         case DEBUG_SPACE_ONLY -> Mth.lerp(u, 56.0F, 456.0F);
         case DEBUG_PROLOGUE -> u * 58.0F;
         case DEBUG_ACT1 -> Mth.lerp(u, 56.0F, 143.0F);
         case DEBUG_ACT2 -> Mth.lerp(u, 140.0F, 219.0F);
         case DEBUG_ACT3 -> Mth.lerp(u, 220.0F, 309.0F);
         case DEBUG_ACT4 -> Mth.lerp(u, 310.0F, 369.5F);
         case DEBUG_ACT5 -> Mth.lerp(u, 370.0F, 455.8F);
         case DEBUG_ALERT -> Mth.lerp(u, 210.0F, 265.0F);
         default -> 0.0F;
      };
   }

   private static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
