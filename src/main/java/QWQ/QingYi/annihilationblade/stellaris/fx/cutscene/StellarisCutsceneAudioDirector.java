package QWQ.QingYi.annihilationblade.stellaris.fx.cutscene;

import QWQ.QingYi.annihilationblade.stellaris.audio.StellarisProceduralAudio;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * SA「真空衰变·坍缩」23.0s / 28.0s 跨宇宙五幕导演过场多轨外部 {@code .ogg} 精准混音导演器（Step 9.8 方案 A）。
 * <p>
 * 以归一化剧本状态（{@link StellarisCutsceneController.FrameSnapshot}）而非写死墙钟秒数驱动全部拍点，
 * 因此在 <b>23.0s 实战</b>、<b>28.0s 慢赏</b> 以及 <b>s2 / decay / s3 单幕调试</b> 下均能 100% 自动精准卡点：
 * <ul>
 *   <li>主配乐轨：{@code cutscene_score.ogg}（33.08s 立体声电影钢琴交响），在 Shot 4D 末段 0.27s 吞光死寂期自动压至 2% 真空静音，
 *       于 Shot 5A 0ms 黑洞破壳瞬间满血回归；</li>
 *   <li>短特效叠轨：Act II→III 曲率跃迁 / Act III 球形虫洞穿喉 / 4D 超尺度抽离 / 5C 水墨冲云回场（{@code cutscene_warp.ogg}）、
 *       4B 日食钻戒破核与 4C 真空泡壁撞穿相机晶体破壁（{@code cutscene_breach.ogg}）、
 *       5A 0ms 卡冈图雅黑洞破壳创生地震弹（{@code gravitic_boom.ogg}）；</li>
 *   <li>ESC 跳过或中断时同步平滑淡出主配乐与全部在播短 SFX，零残音零爆音。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class StellarisCutsceneAudioDirector {
   @Nullable private StellarisProceduralAudio.Handle scoreHandle;
   private final List<StellarisProceduralAudio.Handle> sfxHandles = new ArrayList<>(8);

   private boolean cueWarpS2;
   private boolean cueWormhole;
   private boolean cueBreach4B;
   private boolean cueWallHit4C;
   private boolean cuePullback4D;
   private boolean cueBlackHoleBirth5A;
   private boolean cueReturn5C;
   private boolean sfxMutedForSilence;

   void start(boolean playBgm, boolean slowMotion) {
      this.stopAll(true);
      this.resetCues();
      if (playBgm) {
         this.scoreHandle = StellarisProceduralAudio.playCutsceneScore(slowMotion, 0.94F);
      }
   }

   /** 每渲染帧按最新过场快照实时推进主配乐动态包络与 7 处精确卡点短 SFX。 */
   void update(@Nullable StellarisCutsceneController.FrameSnapshot snap, boolean skipping, float skipFadeRatio) {
      if (snap == null || !snap.active()) {
         return;
      }
      if (skipping) {
         if (this.scoreHandle != null) {
            this.scoreHandle.setEnvelope(Mth.clamp(skipFadeRatio, 0.0F, 1.0F));
         }
         return;
      }

      int shotId = snap.shotId();
      boolean fullMulti = snap.mode().fullMultiAct;

      // 1. Act II → Act III 超光速跃迁起步（仅完整多幕触发，单幕 S2 不在 0ms 强吹）
      if (fullMulti && !this.cueWarpS2 && snap.s2Weight() >= 0.35F) {
         this.cueWarpS2 = true;
         this.trackSfx(StellarisProceduralAudio.playCutsceneWarp(0.80F));
      }

      // 2. Act III 尾段《星际穿越》球形虫洞加速扎穿喉道
      if (!this.cueWormhole && snap.s2Weight() >= 0.35F && snap.wormholeProg() >= 0.68F) {
         this.cueWormhole = true;
         this.trackSfx(StellarisProceduralAudio.playCutsceneWarp(0.95F));
      }

      // 3. Act IV Shot 4B 日食钻戒破核爆裂瞬态
      if (!this.cueBreach4B && snap.sanctumWeight() >= 0.35F && shotId == 41 && snap.breachPulse() >= 0.32F) {
         this.cueBreach4B = true;
         this.trackSfx(StellarisProceduralAudio.playCutsceneBreach(0.90F));
      }

      // 4. Act IV Shot 4C 真空泡壁正面撞穿相机晶体破壁
      if (!this.cueWallHit4C && snap.sanctumWeight() >= 0.35F && shotId == 42 && snap.wallBreachPulse() >= 0.32F) {
         this.cueWallHit4C = true;
         this.trackSfx(StellarisProceduralAudio.playCutsceneBreach(1.05F));
      }

      // 5. Act IV Shot 4D-1 超尺度指数抽离失压气浪
      if (!this.cuePullback4D && snap.sanctumWeight() >= 0.35F && shotId == 43 && snap.bigCrunchProg() >= 0.015F && snap.bigCrunchProg() < 0.45F) {
         this.cuePullback4D = true;
         this.trackSfx(StellarisProceduralAudio.playCutsceneWarp(0.68F));
      }

      // 6. Act V Shot 5A 0ms 卡冈图雅黑洞破壳创生地震弹级次低频震爆！
      if (!this.cueBlackHoleBirth5A && snap.s3Weight() >= 0.35F && shotId == 50) {
         this.cueBlackHoleBirth5A = true;
         this.sfxMutedForSilence = false;
         this.trackSfx(StellarisProceduralAudio.playGraviticBoomHeadless(1.14F));
      }

      // 7. Act V Shot 5C 水墨冲云回场爆破气浪
      if (!this.cueReturn5C && snap.s3Weight() >= 0.35F && shotId == 52) {
         this.cueReturn5C = true;
         this.trackSfx(StellarisProceduralAudio.playCutsceneWarp(0.90F));
      }

      // ── 主配乐实时动态包络：Shot 4D 末段 0.27s 绝对真空死寂压低至 2%，5A 0ms 瞬开满血，5C 末段柔滑收尾 ──
      float bgmEnv = 1.0F;
      if (snap.sanctumWeight() >= 0.45F && shotId == 43) {
         float hush = StellarisCutsceneChoreographer.smoothstep(0.855F, 0.902F, snap.bigCrunchProg());
         bgmEnv = 1.0F - 0.98F * hush;
         if (hush >= 0.55F && !this.sfxMutedForSilence) {
            this.sfxMutedForSilence = true;
            this.fadeOutActiveSfx(0.08F);
         }
      } else if (snap.s3Weight() >= 0.45F && shotId == 52) {
         float outTail = StellarisCutsceneChoreographer.smoothstep(0.94F, 1.00F, snap.totalProgress());
         bgmEnv = 1.0F - 0.55F * outTail;
      }

      if (this.scoreHandle != null) {
         this.scoreHandle.setEnvelope(Mth.clamp(bgmEnv, 0.0F, 1.0F));
      }
      this.pruneSfx();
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
         StellarisProceduralAudio.Handle h = this.sfxHandles.get(i);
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
      this.cueWarpS2 = false;
      this.cueWormhole = false;
      this.cueBreach4B = false;
      this.cueWallHit4C = false;
      this.cuePullback4D = false;
      this.cueBlackHoleBirth5A = false;
      this.cueReturn5C = false;
      this.sfxMutedForSilence = false;
   }

   private void trackSfx(@Nullable StellarisProceduralAudio.Handle handle) {
      if (handle != null && !handle.isStopped()) {
         this.pruneSfx();
         this.sfxHandles.add(handle);
      }
   }

   private void fadeOutActiveSfx(float fadeSec) {
      for (int i = 0; i < this.sfxHandles.size(); i++) {
         StellarisProceduralAudio.Handle h = this.sfxHandles.get(i);
         if (h != null && !h.isStopped()) {
            h.fadeOutAndStop(fadeSec);
         }
      }
   }

   private void pruneSfx() {
      for (int i = this.sfxHandles.size() - 1; i >= 0; i--) {
         StellarisProceduralAudio.Handle h = this.sfxHandles.get(i);
         if (h == null || h.isStopped()) {
            this.sfxHandles.remove(i);
         }
      }
   }
}
