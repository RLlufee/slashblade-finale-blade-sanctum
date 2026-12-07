package QWQ.QingYi.annihilationblade.stellaris.optics;

import QWQ.QingYi.annihilationblade.stellaris.debug.StellarisDiagnosticProfiler;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisConfigSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * Hold-Frame 视网膜闪盲残像状态机。
 * <ul>
 *   <li>每次成功抓拍后的显示时长不超过 {@code 4.0s}，末段使用平滑曲线释放；</li>
 *   <li>技能只提交一次抓拍请求，后续技能状态不会延长已提交的残像；</li>
 *   <li>全局冷却期间拒绝连续抓拍，单人 ESC 暂停时冻结残像计时。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class HoldFrame {
   public static final float MIN_DURATION_SEC = 0.55F;
   public static final float MAX_DURATION_SEC = 4.0F;
   public static final float GLOBAL_COOLDOWN_SEC = 4.0F;
   private static final float VISIBLE_STRENGTH = 0.004F;
   private static final float MAX_RELEASE_SEC = 0.22F;

   private enum Phase {
      IDLE,
      ACTIVE,
      RELEASE
   }

   private float initialStrength;
   private float currentStrength;
   private float lifetimeSeconds = MAX_DURATION_SEC;
   private float releaseDurationSeconds;
   private long elapsedActiveNs;
   private long lastSampleNs;
   private boolean wasPaused;
   private Phase phase = Phase.IDLE;
   private float tintR = 0.92F;
   private float tintG = 0.97F;
   private float tintB = 1.00F;
   private boolean debugSuppressed;

   // 全局频率冷却与诊断遥测字段
   private long lastTriggerWallNs;
   private String lastSource = "";
   private long captureWallNs;
   private int captureCount;
   private int overwriteCount;

   /** 按非暂停时间推进残像，返回本帧是否可以抓拍。 */
   public boolean update(StellarisOpticsState optics) {
      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      if (this.debugSuppressed || !cfg.flashBlindnessEnabled() || cfg.screenFlash() <= 1.0E-3F) {
         this.reset();
         return false;
      }

      long nowNs = System.nanoTime();
      boolean paused = Minecraft.getInstance().isPaused();
      if (this.phase != Phase.IDLE) {
         if (!this.wasPaused) {
            long durationNs = secondsToNanos(this.lifetimeSeconds);
            long remainingNs = Math.max(0L, durationNs - this.elapsedActiveNs);
            long elapsedNs = Math.max(0L, nowNs - this.lastSampleNs);
            this.elapsedActiveNs += Math.min(remainingNs, elapsedNs);
         }
         this.lastSampleNs = nowNs;
         this.wasPaused = paused;
         float elapsedSeconds = this.elapsedLifetimeSeconds();
         if (elapsedSeconds >= this.lifetimeSeconds) {
            this.discardCapture("EXPIRED");
         } else {
            this.updatePhaseAndStrength(elapsedSeconds);
         }
      }

      return !paused && this.phase == Phase.IDLE && optics.captureHoldFrame && optics.holdInitialStrength > VISIBLE_STRENGTH
         && (this.lastTriggerWallNs == 0L || nowNs - this.lastTriggerWallNs >= secondsToNanos(GLOBAL_COOLDOWN_SEC));
   }

   /** GPU 抓拍通道提交绘制后才激活，避免预合成被跳过时读到上一次的纹理。 */
   public void commitCapture(StellarisOpticsState optics) {
      long nowNs = System.nanoTime();
      this.initialStrength = Math.min(0.85F, optics.holdInitialStrength);
      this.currentStrength = this.initialStrength;
      float requestedLifetime = Float.isFinite(optics.holdDecaySeconds) ? optics.holdDecaySeconds : MAX_DURATION_SEC;
      this.lifetimeSeconds = Math.max(MIN_DURATION_SEC, Math.min(MAX_DURATION_SEC, requestedLifetime));
      this.releaseDurationSeconds = Math.min(MAX_RELEASE_SEC, this.lifetimeSeconds * 0.35F);
      this.elapsedActiveNs = 0L;
      this.lastSampleNs = nowNs;
      this.wasPaused = false;
      this.phase = Phase.ACTIVE;
      this.tintR = optics.holdTintR;
      this.tintG = optics.holdTintG;
      this.tintB = optics.holdTintB;
      this.lastSource = (optics.holdSource != null && !optics.holdSource.isEmpty()) ? optics.holdSource : "UNKNOWN";
      this.captureWallNs = nowNs;
      this.lastTriggerWallNs = nowNs;
      this.captureCount++;
      if (StellarisDiagnosticProfiler.isEnabled()) {
         StellarisDiagnosticProfiler.logHoldFrameCapture(
            this.lastSource, false, 0.0F, this.currentStrength, this.lifetimeSeconds, this.releaseDurationSeconds,
            StellarisConfigSnapshot.current().screenFlash(), this.captureCount, this.overwriteCount
         );
      }
   }

   public boolean active() {
      return this.phase != Phase.IDLE;
   }

   public float strength() {
      float flashScale = StellarisConfigSnapshot.current().screenFlash();
      return this.active() ? this.currentStrength * flashScale : 0.0F;
   }

   public float rawStrength() {
      return this.currentStrength;
   }

   public float decaySeconds() {
      return this.lifetimeSeconds;
   }

   public float releaseDurationSeconds() {
      return this.releaseDurationSeconds;
   }

   public float elapsedLifetimeSeconds() {
      return Math.min(this.lifetimeSeconds, this.elapsedActiveNs / 1_000_000_000.0F);
   }

   public String phaseName() {
      return this.phase.name();
   }

   public String lastSource() {
      return this.lastSource.isEmpty() ? "-" : this.lastSource;
   }

   public float elapsedWallSeconds() {
      if (this.captureWallNs == 0L) {
         return 0.0F;
      }
      return Math.max(0.0F, (System.nanoTime() - this.captureWallNs) / 1_000_000_000.0F);
   }

   public int captureCount() {
      return this.captureCount;
   }

   public int overwriteCount() {
      return this.overwriteCount;
   }

   public void resetDiagnosticCounters() {
      this.captureCount = 0;
      this.overwriteCount = 0;
   }

   public float tintR() {
      return this.tintR;
   }

   public float tintG() {
      return this.tintG;
   }

   public float tintB() {
      return this.tintB;
   }

   public void discardCapture(String reason) {
      if (this.active() && StellarisDiagnosticProfiler.isEnabled()) {
         StellarisDiagnosticProfiler.logHoldFrameEnd(
            reason, this.lastSource, this.phaseName(), this.elapsedLifetimeSeconds(), this.elapsedWallSeconds(),
            this.lifetimeSeconds, this.releaseDurationSeconds, this.currentStrength
         );
      }
      this.initialStrength = 0.0F;
      this.currentStrength = 0.0F;
      this.phase = Phase.IDLE;
      this.elapsedActiveNs = 0L;
      this.lastSampleNs = 0L;
      this.wasPaused = false;
      this.captureWallNs = 0L;
   }

   public void setDebugSuppressed(boolean suppressed) {
      this.debugSuppressed = suppressed;
      if (suppressed) {
         this.discardCapture("DEBUG_OFF");
      }
   }

   public void reset() {
      this.discardCapture("RESET");
      this.lastTriggerWallNs = 0L;
   }

   private void updatePhaseAndStrength(float elapsedSeconds) {
      float activeDuration = this.lifetimeSeconds - this.releaseDurationSeconds;
      if (elapsedSeconds < activeDuration) {
         this.phase = Phase.ACTIVE;
         float progress = smoothstep(elapsedSeconds / Math.max(activeDuration, 1.0E-4F));
         this.currentStrength = this.initialStrength * (1.0F - 0.12F * progress);
         return;
      }

      this.phase = Phase.RELEASE;
      float progress = (elapsedSeconds - activeDuration) / Math.max(this.releaseDurationSeconds, 1.0E-4F);
      this.currentStrength = this.initialStrength * 0.88F * (1.0F - smoothstep(progress));
   }

   private static long secondsToNanos(float seconds) {
      return (long)(seconds * 1_000_000_000.0);
   }

   private static float smoothstep(float value) {
      float t = Math.max(0.0F, Math.min(1.0F, value));
      return t * t * (3.0F - 2.0F * t);
   }
}
