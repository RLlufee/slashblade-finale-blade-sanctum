package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.cutscene;

import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.AudioEngine;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.DimensionAcousticDirector;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.StellarisAudioBank;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineConfigSnapshot;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * SA「真空衰变·坍缩」五幕过场多轨外部 {@code .ogg} 音效导演。
 * <p>
 * 以画面渲染快照作为唯一时间基准驱动声景与分幕配乐：
 * <ul>
 *   <li>双栖模式前 0~40t 实景段保留地面技能音并叠加 OpenAL EFX 低通渐深过渡，32~44t 触发
 *       {@code cutscene_ascent_break}（自适应匹配快/慢赏冲云窗口），于 40t 进入太空通道首帧起播深空声景；</li>
 *   <li>当三幕独立配乐分轨（{@code cutscene_score} + {@code cutscene_decay_score} + {@code cutscene_climax_score}）
 *       齐全时，按画面硬切事件分别触发 Act II~III 星光乐章、Act IV 真空衰变乐章与 Act V 黑洞创生爆发乐章，
 *       避免单轨时长漂移或慢赏变速变调；若仅存在单轨长版 {@code cutscene_score} 则自动回退单轨对齐模式；</li>
 *   <li>支持 {@link ModConfig.SaCutsceneAudioMode} 三档风格与独立配乐音量倍率。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class StellarisCutsceneAudioDirector {
   private static final float HYBRID_SCORE_FADE_IN_SEC = 0.55F;
   private static final float SPACE_ONLY_SCORE_FADE_IN_SEC = 0.25F;
   private static final float DECAY_STEM_FADE_IN_SEC = 0.22F;

   @Nullable private AudioEngine.Handle scoreHandle;
   private final List<AudioEngine.Handle> sfxHandles = new ArrayList<>(12);

   private boolean allowScoreTrack;
   private boolean waitForSpaceEntry;
   private boolean scoreStarted;
   private boolean usingLoopingBed;
   private boolean usingMultiActStems;
   private float spaceDurationSec = 21.0F;
   private float totalDurationSec = 23.0F;
   private float scoreElapsedSec;
   private float scoreFadeInSec = HYBRID_SCORE_FADE_IN_SEC;
   private ModConfig.SaCutsceneAudioMode audioMode = ModConfig.SaCutsceneAudioMode.CINEMATIC_SCORE;
   private float scoreVolume = 0.70F;

   private boolean cueAscentBreak;
   private boolean cueWarpS2;
   private int lastLandmarkCueIdx = -1;
   private boolean cueWormhole;
   private boolean cueStarlightFaded;
   private boolean cueDecayScoreStarted;
   private boolean cueDecayAlert;
   private boolean cueNucleation4B;
   private boolean cuePlanetShatter4C;
   private boolean cuePullback4D;
   private boolean cueBlackHoleBirth5A;
   private boolean cueClimaxScoreStarted;
   private boolean cueJetFlyby5B;
   private boolean sfxMutedForSilence;

   void start(StellarisCutsceneController.PlayMode mode, boolean allowScoreTrack, float spaceDurationSec) {
      this.stopAll(true);
      this.resetCues();
      EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
      this.audioMode = cfg.saCutsceneAudioMode();
      this.scoreVolume = cfg.saCutsceneScoreVolume();
      this.allowScoreTrack = allowScoreTrack;
      this.spaceDurationSec = Math.max(1.0F, spaceDurationSec);
      this.totalDurationSec = mode.usesDirectorCamera
         ? (this.spaceDurationSec * (StellarisCutsceneController.LIVE_END_STORY_TICK / (StellarisCutsceneController.LIVE_END_STORY_TICK - 40.0F)))
         : this.spaceDurationSec;
      this.waitForSpaceEntry = mode.usesDirectorCamera;

      // 非实景直入模式（纯太空或单幕调试）在首帧启动深空声景
      if (!this.waitForSpaceEntry) {
         if (mode.fullMultiAct) {
            this.cueAscentBreak = true;
            this.playSlotOrWarpFallback("cutscene_ascent_break", 0.90F, 1.0F, 0.72F, 0.76F);
         }
         this.startSpaceBackingTrack(SPACE_ONLY_SCORE_FADE_IN_SEC);
      }
   }

   /** 每渲染帧按最新过场快照推进分幕配乐包络与动作音效。 */
   void update(
      @Nullable StellarisCutsceneController.FrameSnapshot snap,
      StellarisDirectorCamera.Stage camStage,
      boolean skipping,
      float skipFadeRatio,
      float dt
   ) {
      if (snap == null || !snap.active()) {
         return;
      }
      if (skipping) {
         if (this.scoreHandle != null) {
            this.scoreHandle.setEnvelope(Mth.clamp(skipFadeRatio, 0.0F, 1.0F));
         }
         return;
      }

      if (this.scoreStarted) {
         this.scoreElapsedSec += Math.max(0.0F, dt);
      }

      int shotId = snap.shotId();
      boolean fullMulti = snap.mode().fullMultiAct;

      // 0. 实景冲云破界声效（32~44t SHOT1B_ASCENT），自适应对齐 0.60s 破云主击
      if (!this.cueAscentBreak && camStage == StellarisDirectorCamera.Stage.SHOT1B_ASCENT) {
         this.cueAscentBreak = true;
         float ascentSec = Math.max(0.30F, this.totalDurationSec * (12.0F / StellarisCutsceneController.LIVE_END_STORY_TICK));
         float pitch = Mth.clamp(0.60F / ascentSec, 0.78F, 1.05F);
         this.playSlotOrWarpFallback("cutscene_ascent_break", 0.94F, pitch, 0.72F, 0.74F);
      }

      // 双栖模式在 spaceProgress 跨过 0（40t 首帧）立即淡入深空主轨或铺底，避免等待 opacity 造成起播延迟
      if (this.waitForSpaceEntry && !this.scoreStarted && snap.spaceProgress() > 0.0005F) {
         this.startSpaceBackingTrack(HYBRID_SCORE_FADE_IN_SEC);
      }

      // 1. Act II -> Act III 曲率跃迁起步
      if (fullMulti && !this.cueWarpS2 && snap.s2Weight() >= 0.35F) {
         this.cueWarpS2 = true;
         this.trackSfx(AudioEngine.playCutsceneWarp(0.74F, 0.96F));
      }

      // 2. Act III 五大深空天体减速定格锁定音：绑定科普档案卡弹出帧，走静态缓冲即时发声
      StellarisCutsceneController.LandmarkDossier dossier = snap.landmarkDossier();
      if (snap.s2Weight() >= 0.45F && shotId >= 31 && shotId <= 35 && dossier != null && dossier.alpha() >= 0.25F) {
         int lmIdx = shotId - 31;
         if (lmIdx != this.lastLandmarkCueIdx) {
            this.lastLandmarkCueIdx = lmIdx;
            float pitch = 0.94F + lmIdx * 0.035F;
            StellarisAudioBank.playHeadless("cutscene_landmark_pulse", 0.76F, pitch, false);
         }
      }

      // 3. Act III 尾段球形虫洞拉近与穿喉：提前在 wormholeProg >= 0.42 起势并 1.20x 收紧尾长，不侵入 4A 告警
      if (!this.cueWormhole && snap.s2Weight() >= 0.35F && snap.wormholeProg() >= 0.42F) {
         this.cueWormhole = true;
         this.trackSfx(AudioEngine.playCutsceneWarp(0.86F, 1.20F));
      }

      // 三幕分轨：球形虫洞猛冲穿喉（wormholeProg >= 0.72）平滑淡出 Act II~III 星光乐章
      if (this.usingMultiActStems && !this.cueStarlightFaded && snap.s2Weight() >= 0.35F && snap.wormholeProg() >= 0.72F) {
         this.cueStarlightFaded = true;
         if (this.scoreHandle != null) {
            this.scoreHandle.fadeOutAndStop(0.36F);
            this.scoreHandle = null;
         }
      }

      // 三幕分轨：Act IV Shot 4A 硬切进赤红异宇宙首帧同步启动暗黑真空衰变乐章
      if (this.usingMultiActStems && !this.cueDecayScoreStarted && snap.sanctumWeight() >= 0.35F) {
         this.cueDecayScoreStarted = true;
         this.startMultiActStem("cutscene_decay_score", 0.80F, DECAY_STEM_FADE_IN_SEC, 0.06F);
      }

      // 4. Act IV Shot 4A->4B 黑红真空衰变告警框展开
      if (!this.cueDecayAlert && snap.sanctumWeight() >= 0.35F && snap.vacuumWarningAlpha() >= 0.32F) {
         this.cueDecayAlert = true;
         this.trackSfx(StellarisAudioBank.playHeadless("cutscene_decay_alert", 0.88F, 1.0F, false));
      }

      // 5. Act IV Shot 4B 量子成核破环（无碎片纯深空破膜低震，避免提前触发行星碎裂音）
      if (!this.cueNucleation4B && snap.sanctumWeight() >= 0.35F && shotId == 41 && snap.breachPulse() >= 0.32F) {
         this.cueNucleation4B = true;
         this.trackSfx(AudioEngine.playBlackHoleEnter(0.66F));
      }

      // 6. Act IV Shot 4C 真空泡壁切入巨行星表面（bubbleR ≈ 2.81）：仅播一次沉稳低速行星碎裂音
      if (!this.cuePlanetShatter4C && snap.sanctumWeight() >= 0.35F && shotId == 42 && snap.vacuumBubbleRadius() >= 2.75F) {
         this.cuePlanetShatter4C = true;
         this.trackSfx(AudioEngine.playCutsceneBreach(0.96F, 0.86F));
      }

      // 7. Act IV Shot 4D 星系漏斗塌陷拉紧 Riser
      if (!this.cuePullback4D && snap.sanctumWeight() >= 0.35F && shotId == 43 && snap.bigCrunchProg() >= 0.02F && snap.bigCrunchProg() < 0.45F) {
         this.cuePullback4D = true;
         if (StellarisAudioBank.hasClip("cutscene_crunch_riser")) {
            float pitch = this.computeCrunchRiserPitch(snap);
            this.trackSfx(StellarisAudioBank.playHeadless("cutscene_crunch_riser", 0.92F, pitch, false));
         } else {
            this.trackSfx(AudioEngine.playCutsceneWarp(0.64F, 0.76F));
         }
      }

      // 8. Act V Shot 5A 黑洞视界创生首帧：次低频震爆与 Act V 铜管高潮乐章同帧触发
      if (!this.cueBlackHoleBirth5A && snap.s3Weight() >= 0.35F && shotId == 50) {
         this.cueBlackHoleBirth5A = true;
         this.sfxMutedForSilence = false;
         this.trackSfx(AudioEngine.playGraviticBoomHeadless(1.12F));
         if (this.usingMultiActStems && !this.cueClimaxScoreStarted) {
            this.cueClimaxScoreStarted = true;
            this.startMultiActStem("cutscene_climax_score", 0.84F, 0.0F, 1.0F);
         }
      }

      // 9. Act V Shot 5B 贴光子球高速掠飞（1.85s 尾韵自然衔接到 5C 回场，不在 5C 尾段叠加多余跃迁音）
      if (!this.cueJetFlyby5B && snap.s3Weight() >= 0.35F && shotId == 51) {
         this.cueJetFlyby5B = true;
         this.playSlotOrWarpFallback("cutscene_jet_flyby", 0.96F, 1.0F, 0.76F, 1.16F);
      }

      // 主轨 / 分轨 / 铺底实时包络：淡入 -> Shot 4D 末段真空死寂 -> Shot 5A 恢复 -> Shot 5C 平滑淡出至 0
      float fadeIn = this.scoreFadeInSec <= 0.01F
         ? 1.0F
         : StellarisCutsceneChoreographer.smoothstep(0.0F, this.scoreFadeInSec, this.scoreElapsedSec);
      float actEnv = 1.0F;
      if (snap.sanctumWeight() >= 0.45F && shotId == 43) {
         float hush = StellarisCutsceneChoreographer.smoothstep(0.855F, 0.898F, snap.bigCrunchProg());
         actEnv = 1.0F - hush;
         if (hush >= 0.55F && !this.sfxMutedForSilence) {
            this.sfxMutedForSilence = true;
            this.fadeOutActiveSfx(0.05F);
         }
         if (this.usingMultiActStems && hush >= 0.90F && this.scoreHandle != null) {
            this.scoreHandle.fadeOutAndStop(0.04F);
            this.scoreHandle = null;
         }
      } else if (this.usingLoopingBed && snap.s3Weight() >= 0.45F && shotId == 50) {
         actEnv = StellarisCutsceneChoreographer.smoothstep(0.0F, 0.03F, snap.bhBirthProg());
      } else if (snap.s3Weight() >= 0.45F && shotId == 52) {
         float outTail = StellarisCutsceneChoreographer.smoothstep(0.956F, 0.996F, snap.totalProgress());
         actEnv = 1.0F - outTail;
      } else if (!fullMulti && snap.totalProgress() >= 0.90F) {
         actEnv = 1.0F - StellarisCutsceneChoreographer.smoothstep(0.90F, 0.995F, snap.totalProgress());
      }

      if (this.scoreHandle != null) {
         this.scoreHandle.setEnvelope(Mth.clamp(fadeIn * actEnv, 0.0F, 1.0F));
      }
      this.pruneSfx();
   }

   private void startSpaceBackingTrack(float fadeInSec) {
      this.scoreStarted = true;
      this.scoreElapsedSec = 0.0F;
      this.scoreFadeInSec = Math.max(0.05F, fadeInSec);
      this.usingLoopingBed = false;
      this.usingMultiActStems = false;

      if (this.audioMode == ModConfig.SaCutsceneAudioMode.SFX_MINIMAL || this.scoreVolume <= 0.01F) {
         return;
      }

      if (this.allowScoreTrack
         && this.audioMode == ModConfig.SaCutsceneAudioMode.CINEMATIC_SCORE
         && StellarisAudioBank.hasClip("cutscene_score")) {
         boolean stemsReady = StellarisAudioBank.hasClip("cutscene_decay_score")
            && StellarisAudioBank.hasClip("cutscene_climax_score");
         this.usingMultiActStems = stemsReady;
         float pitch = stemsReady ? 1.0F : this.computeLegacySingleTrackPitch();
         float gain = Mth.clamp(0.80F * this.scoreVolume, 0.03F, 1.0F);
         this.scoreHandle = StellarisAudioBank.playHeadless("cutscene_score", gain, pitch, false, 0.04F);
         this.usingLoopingBed = false;
         return;
      }

      // SOUNDSCAPE_ONLY、单幕调试或 cutscene_score 缺失时：使用无旋律深空循环铺底
      float bedBase = this.allowScoreTrack ? 0.68F : 0.48F;
      if (StellarisAudioBank.hasClip("cutscene_bed")) {
         this.scoreHandle = StellarisAudioBank.playHeadless("cutscene_bed", Mth.clamp(bedBase * this.scoreVolume, 0.03F, 1.0F), 1.0F, true, 0.04F);
         this.usingLoopingBed = true;
      } else if (StellarisAudioBank.hasClip("blackhole_interior_drone")) {
         float fallbackBase = this.allowScoreTrack ? 0.42F : 0.30F;
         this.scoreHandle = StellarisAudioBank.playHeadless("blackhole_interior_drone", Mth.clamp(fallbackBase * this.scoreVolume, 0.03F, 1.0F), 0.92F, true, 0.04F);
         this.usingLoopingBed = true;
      }
   }

   private void startMultiActStem(String cueName, float baseGain, float fadeInSec, float initialEnvelope) {
      if (this.audioMode != ModConfig.SaCutsceneAudioMode.CINEMATIC_SCORE || this.scoreVolume <= 0.01F) {
         return;
      }
      if (this.scoreHandle != null) {
         this.scoreHandle.fadeOutAndStop(0.12F);
         this.scoreHandle = null;
      }
      this.scoreElapsedSec = 0.0F;
      this.scoreFadeInSec = Math.max(0.0F, fadeInSec);
      float gain = Mth.clamp(baseGain * this.scoreVolume, 0.03F, 1.0F);
      this.scoreHandle = StellarisAudioBank.playHeadless(cueName, gain, 1.0F, false, initialEnvelope);
   }

   /** 仅在自定义资源包仅提供单轨完整版 cutscene_score（缺失分幕分轨）时启用倍速对齐。 */
   private float computeLegacySingleTrackPitch() {
      double clipDur = StellarisAudioBank.clipDurationSeconds("cutscene_score");
      if (clipDur <= 16.0 || clipDur >= 24.5) {
         return 1.0F;
      }
      float ratio = (float)(clipDur / Math.max(1.0, this.spaceDurationSec));
      if (Math.abs(ratio - 1.0F) < 0.025F) {
         return 1.0F;
      }
      return Mth.clamp(ratio, 0.78F, 1.08F);
   }

   private float computeCrunchRiserPitch(StellarisCutsceneController.FrameSnapshot snap) {
      double clipDur = StellarisAudioBank.clipDurationSeconds("cutscene_crunch_riser");
      if (clipDur <= 0.2) {
         return 1.0F;
      }
      float shot4dSec;
      if (snap.mode().fullMultiAct) {
         float sanSpan = StellarisCutsceneChoreographer.SPACE_SANCTUM_END - (StellarisCutsceneChoreographer.SPACE_S2_END - 0.004F);
         shot4dSec = this.spaceDurationSec * sanSpan * 0.330F;
      } else {
         shot4dSec = snap.totalDurationSec() * 0.330F;
      }
      float remainToSilence = Math.max(0.55F, (0.855F - snap.bigCrunchProg()) * shot4dSec);
      float ratio = (float)(clipDur / remainToSilence);
      if (Math.abs(ratio - 1.0F) < 0.04F) {
         return 1.0F;
      }
      return Mth.clamp(ratio, 0.76F, 1.15F);
   }

   private void playSlotOrWarpFallback(String slotName, float slotGain, float slotPitch, float fallbackGain, float fallbackPitch) {
      AudioEngine.Handle h = StellarisAudioBank.playHeadless(slotName, slotGain, slotPitch, false);
      if (h != null) {
         this.trackSfx(h);
      } else {
         this.trackSfx(AudioEngine.playCutsceneWarp(fallbackGain, fallbackPitch));
      }
   }

   /** 按 20Hz 客户端节拍驱动 OpenAL EFX 低通与空间混响，衔接实景升空、深空隔离与冲云回场。 */
   static void applyAcousticBridge(
      StellarisCutsceneController.FrameSnapshot snap,
      StellarisDirectorCamera.Stage camStage,
      float camProgress,
      boolean camActive
   ) {
      if (camActive) {
         if (camStage == StellarisDirectorCamera.Stage.SHOT0_CLOSEUP) {
            DimensionAcousticDirector.requestDimensionField(
               Mth.lerp(camProgress, 0.10F, 0.26F),
               Mth.lerp(camProgress, 0.22F, 0.36F),
               0.02F
            );
            return;
         }
         if (camStage == StellarisDirectorCamera.Stage.SHOT1A_OVERLOOK) {
            DimensionAcousticDirector.requestDimensionField(
               Mth.lerp(camProgress, 0.26F, 0.56F),
               Mth.lerp(camProgress, 0.36F, 0.52F),
               0.05F
            );
            return;
         }
         if (camStage == StellarisDirectorCamera.Stage.SHOT1B_ASCENT) {
            DimensionAcousticDirector.requestDimensionField(
               Mth.lerp(camProgress, 0.56F, 0.94F),
               Mth.lerp(camProgress, 0.52F, 0.34F),
               0.10F
            );
            return;
         }
         if (camStage == StellarisDirectorCamera.Stage.REENTRY_RETURN) {
            float rem = 1.0F - camProgress;
            DimensionAcousticDirector.requestDimensionField(0.75F * rem, 0.45F * rem, 0.04F * rem);
            return;
         }
      }
      if (snap.opacity() >= 0.35F) {
         DimensionAcousticDirector.requestDimensionField(0.82F, 0.42F, 0.06F);
      }
   }

   void fadeOutAll(float fadeSec) {
      if (this.scoreHandle != null) {
         this.scoreHandle.fadeOutAndStop(fadeSec);
         this.scoreHandle = null;
      }
      this.fadeOutActiveSfx(fadeSec);
      this.sfxHandles.clear();
   }

   void stopAll(boolean hardStop) {
      if (this.scoreHandle != null) {
         if (hardStop) {
            this.scoreHandle.stopNow();
         } else {
            this.scoreHandle.fadeOutAndStop(0.18F);
         }
         this.scoreHandle = null;
      }
      for (int i = 0; i < this.sfxHandles.size(); i++) {
         AudioEngine.Handle h = this.sfxHandles.get(i);
         if (h != null) {
            if (hardStop) {
               h.stopNow();
            } else {
               h.fadeOutAndStop(0.18F);
            }
         }
      }
      this.sfxHandles.clear();
   }

   private void resetCues() {
      this.scoreStarted = false;
      this.usingLoopingBed = false;
      this.usingMultiActStems = false;
      this.scoreElapsedSec = 0.0F;
      this.cueAscentBreak = false;
      this.cueWarpS2 = false;
      this.lastLandmarkCueIdx = -1;
      this.cueWormhole = false;
      this.cueStarlightFaded = false;
      this.cueDecayScoreStarted = false;
      this.cueDecayAlert = false;
      this.cueNucleation4B = false;
      this.cuePlanetShatter4C = false;
      this.cuePullback4D = false;
      this.cueBlackHoleBirth5A = false;
      this.cueClimaxScoreStarted = false;
      this.cueJetFlyby5B = false;
      this.sfxMutedForSilence = false;
   }

   private void trackSfx(@Nullable AudioEngine.Handle handle) {
      if (handle != null && !handle.isStopped()) {
         this.pruneSfx();
         this.sfxHandles.add(handle);
      }
   }

   private void fadeOutActiveSfx(float fadeSec) {
      for (int i = 0; i < this.sfxHandles.size(); i++) {
         AudioEngine.Handle h = this.sfxHandles.get(i);
         if (h != null && !h.isStopped()) {
            h.fadeOutAndStop(fadeSec);
         }
      }
   }

   private void pruneSfx() {
      for (int i = this.sfxHandles.size() - 1; i >= 0; i--) {
         AudioEngine.Handle h = this.sfxHandles.get(i);
         if (h == null || h.isStopped()) {
            this.sfxHandles.remove(i);
         }
      }
   }
}
