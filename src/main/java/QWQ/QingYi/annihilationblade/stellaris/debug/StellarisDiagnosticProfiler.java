package QWQ.QingYi.annihilationblade.stellaris.debug;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisGpuTimer;
import QWQ.QingYi.annihilationblade.stellaris.optics.HoldFrame;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Arrays;
import java.util.Locale;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GLCapabilities;

/**
 * 星穹引擎 Step 9.1 可开关细粒度诊断探针（{@code /stellaris debug diag on|off|dump|reset}）。
 * <p>
 * 设计目标：
 * <ol>
 *   <li><b>默认关闭零开销</b>：未开启时不分配任何 OpenGL Query 对象、不调用 {@code glQueryCounter}、不做字符串拼装；</li>
 *   <li><b>伽马霆爆 / 星海光幕子 Pass GPU 精确拆解</b>：采用 8 帧环形 Span 池（每帧最多 64 个子区间），允许同一帧多座并发伽马炮累加各自
 *       {@code beamCore / beamFx / dust / plume / lightning / crater / precursor / warp / telemetry} 与光幕
 *       {@code veilVol / resB / resH / ovB / ovH / relight} 的真实 GPU 毫秒数，并将环槽与该帧的相机距离/实例计数一一绑定；</li>
 *   <li><b>Hold-Frame / Temporal / 演出后残留全链路取证</b>：记录每次残像抓拍来源、覆写次数、真实墙钟存活秒数，并在异常状态（活跃特效为 0
 *       但仍有残像、时域历史、HDR 几何或明显 Bloom/Composite 耗时）时立即落盘结构化诊断日志，彻底锁死“演出后残留 5~10s”的真凶。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisDiagnosticProfiler {
   /** 细粒度子 Pass 枚举（分别服务伽马霆爆 50ms 排查与星海光幕 10ms 排查）。 */
   public enum SubStage {
      GAMMA_WARP("gm_warp", true),
      GAMMA_CRATER_BODY("gm_crtB", true),
      GAMMA_CORE_BODY("gm_corB", true),
      GAMMA_FX_BODY("gm_fxB", true),
      GAMMA_DUST_BODY("gm_dstB", true),
      GAMMA_PLUME_BODY("gm_plmB", true),
      GAMMA_PRECURSOR_BODY("gm_preB", true),
      GAMMA_CORE_HDR("gm_corH", true),
      GAMMA_FX_HDR("gm_fxH", true),
      GAMMA_CRATER_HDR("gm_crtH", true),
      GAMMA_DUST_HDR("gm_dstH", true),
      GAMMA_PLUME_HDR("gm_plmH", true),
      GAMMA_LIGHTNING("gm_lgt", true),
      GAMMA_PRECURSOR_HDR("gm_preH", true),
      GAMMA_TELEMETRY("gm_tel", true),

      VEIL_VOL("vl_vol", false),
      VEIL_RESOLVE_BODY("vl_resB", false),
      VEIL_RESOLVE_HDR("vl_resH", false),
      VEIL_OVERLAY_BODY("vl_ovB", false),
      VEIL_OVERLAY_HDR("vl_ovH", false),
      VEIL_RELIGHT("vl_rlt", false);

      public final String label;
      public final boolean gammaGroup;

      SubStage(String label, boolean gammaGroup) {
         this.label = label;
         this.gammaGroup = gammaGroup;
      }
   }

   private static final int RING_SIZE = 8;
   private static final int MAX_SPANS = 64;
   private static final SubStage[] SUBS = SubStage.values();

   /** 定时诊断日志最小间隔（0.5s），避免刷爆 latest.log。 */
   private static final long LOG_THROTTLE_NS = 500_000_000L;

   private static volatile boolean enabled;

   private static boolean glInitialized;
   private static boolean gpuSupported;
   private static final int[][] START_Q = new int[RING_SIZE][MAX_SPANS];
   private static final int[][] END_Q = new int[RING_SIZE][MAX_SPANS];
   private static final int[][] SPAN_STAGE = new int[RING_SIZE][MAX_SPANS];
   private static final boolean[][] SPAN_CLOSED = new boolean[RING_SIZE][MAX_SPANS];
   private static final long[] CPU_START_NS = new long[MAX_SPANS];
   private static final int[] SPAN_COUNT = new int[RING_SIZE];
   private static final boolean[] RING_PENDING = new boolean[RING_SIZE];

   // 与每个 GPU 环形槽严格绑定的当帧现场元数据（防止跨帧延迟导致距离与耗时错位）
   private static final float[] RING_GAMMA_DIST = new float[RING_SIZE];
   private static final int[] RING_GAMMA_STRIKES = new int[RING_SIZE];
   private static final int[] RING_GAMMA_BEAMS = new int[RING_SIZE];
   private static final int[] RING_GAMMA_BOLTS = new int[RING_SIZE];
   private static final int[] RING_GAMMA_DUST = new int[RING_SIZE];
   private static final int[] RING_GAMMA_CRATER = new int[RING_SIZE];
   private static final int[] RING_GAMMA_PLUME = new int[RING_SIZE];
   private static final int[] RING_VEIL_PANELS = new int[RING_SIZE];
   private static final int[] RING_VEIL_SWORDS = new int[RING_SIZE];
   private static final int[] RING_WIDTH = new int[RING_SIZE];
   private static final int[] RING_HEIGHT = new int[RING_SIZE];
   private static final float[] RING_VEIL_SCALE = new float[RING_SIZE];

   private static int ringCursor;
   private static int activeRing = -1;

   private static final float[] LAST_MS = new float[SUBS.length];
   private static final float[] SMOOTHED_MS = new float[SUBS.length];
   private static final float[] PEAK_MS = new float[SUBS.length];
   private static final int[] LAST_CALLS = new int[SUBS.length];
   private static final float[] TEMP_SUM = new float[SUBS.length];
   private static final int[] TEMP_CALLS = new int[SUBS.length];

   private static float lastGammaSubTotalMs;
   private static float peakGammaSubTotalMs;
   private static float lastVeilSubTotalMs;
   private static float peakVeilSubTotalMs;
   private static float lastHarvestedGammaDist = -1.0F;
   private static int lastHarvestedGammaStrikes;
   private static int lastHarvestedGammaBeams;
   private static int lastHarvestedGammaBolts;
   private static int lastHarvestedGammaDust;
   private static int lastHarvestedGammaCrater;
   private static int lastHarvestedGammaPlume;
   private static int lastHarvestedVeilPanels;
   private static int lastHarvestedVeilSwords;
   private static int lastHarvestedWidth;
   private static int lastHarvestedHeight;
   private static float lastHarvestedVeilScale;
   private static float peakTotalGpuMs;
   private static String peakGammaSummary = "(none)";
   private static String peakVeilSummary = "(none)";

   // 帧尾残留/残像/状态遥测快照（供 HUD 与 dump 指令读取）
   private static String lastHoldLine = "idle";
   private static String lastResidualLine = "clean";
   private static long lastGpuLogNs;
   private static long lastResidualLogNs;
   private static boolean lastAnomalyActive;

   private StellarisDiagnosticProfiler() {
   }

   public static boolean isEnabled() {
      return enabled;
   }

   public static void setEnabled(boolean value) {
      enabled = value;
      if (value) {
         Annihilationblade.LOGGER.info("[Stellaris Diag] Fine-grained GPU subpass & HoldFrame/Residual profiler ENABLED.");
      } else {
         activeRing = -1;
         Annihilationblade.LOGGER.info("[Stellaris Diag] Fine-grained GPU subpass & HoldFrame/Residual profiler DISABLED.");
      }
   }

   public static void resetStats() {
      Arrays.fill(LAST_MS, 0.0F);
      Arrays.fill(SMOOTHED_MS, 0.0F);
      Arrays.fill(PEAK_MS, 0.0F);
      Arrays.fill(LAST_CALLS, 0);
      lastGammaSubTotalMs = 0.0F;
      peakGammaSubTotalMs = 0.0F;
      lastVeilSubTotalMs = 0.0F;
      peakVeilSubTotalMs = 0.0F;
      peakTotalGpuMs = 0.0F;
      peakGammaSummary = "(none)";
      peakVeilSummary = "(none)";
      lastHoldLine = "idle";
      lastResidualLine = "clean";
      lastAnomalyActive = false;
      lastGpuLogNs = 0L;
      lastResidualLogNs = 0L;
   }

   private static void ensureGlInitialized() {
      if (glInitialized) {
         return;
      }
      RenderSystem.assertOnRenderThread();
      glInitialized = true;
      try {
         GLCapabilities caps = GL.getCapabilities();
         gpuSupported = caps.glQueryCounter != 0L && caps.glGetQueryObjectui64v != 0L
            && (caps.OpenGL33 || caps.GL_ARB_timer_query);
         if (gpuSupported) {
            for (int r = 0; r < RING_SIZE; r++) {
               for (int i = 0; i < MAX_SPANS; i++) {
                  START_Q[r][i] = GL15.glGenQueries();
                  END_Q[r][i] = GL15.glGenQueries();
               }
            }
         }
      } catch (Throwable throwable) {
         gpuSupported = false;
         Annihilationblade.LOGGER.warn("[Stellaris Diag] GL_TIMESTAMP subpass queries unavailable, using CPU fallback: {}", throwable.toString());
      }
   }

   /** 帧首调用：收割已完成 GPU 环槽并分配本帧空闲槽位（关闭态零开销直接返回）。 */
   public static void beginFrame(int width, int height, float veilScale) {
      if (!enabled) {
         activeRing = -1;
         return;
      }
      ensureGlInitialized();

      if (gpuSupported) {
         for (int r = 0; r < RING_SIZE; r++) {
            if (!RING_PENDING[r]) {
               continue;
            }
            int count = SPAN_COUNT[r];
            if (count <= 0) {
               RING_PENDING[r] = false;
               continue;
            }
            int lastClosed = -1;
            for (int i = count - 1; i >= 0; i--) {
               if (SPAN_CLOSED[r][i]) {
                  lastClosed = i;
                  break;
               }
            }
            if (lastClosed < 0) {
               RING_PENDING[r] = false;
               continue;
            }
            if (GL15.glGetQueryObjecti(END_Q[r][lastClosed], GL15.GL_QUERY_RESULT_AVAILABLE) == 0) {
               continue;
            }
            harvestRingSlot(r);
            RING_PENDING[r] = false;
         }

         activeRing = -1;
         for (int n = 0; n < RING_SIZE; n++) {
            int r = (ringCursor + n) % RING_SIZE;
            if (!RING_PENDING[r]) {
               activeRing = r;
               ringCursor = (r + 1) % RING_SIZE;
               SPAN_COUNT[r] = 0;
               Arrays.fill(SPAN_CLOSED[r], false);
               RING_WIDTH[r] = width;
               RING_HEIGHT[r] = height;
               RING_VEIL_SCALE[r] = veilScale;
               RING_GAMMA_DIST[r] = -1.0F;
               RING_GAMMA_STRIKES[r] = 0;
               RING_GAMMA_BEAMS[r] = 0;
               RING_GAMMA_BOLTS[r] = 0;
               RING_GAMMA_DUST[r] = 0;
               RING_GAMMA_CRATER[r] = 0;
               RING_GAMMA_PLUME[r] = 0;
               RING_VEIL_PANELS[r] = 0;
               RING_VEIL_SWORDS[r] = 0;
               break;
            }
         }
      } else {
         activeRing = 0;
         SPAN_COUNT[0] = 0;
         Arrays.fill(TEMP_SUM, 0.0F);
         Arrays.fill(TEMP_CALLS, 0);
         RING_WIDTH[0] = width;
         RING_HEIGHT[0] = height;
         RING_VEIL_SCALE[0] = veilScale;
      }
   }

   /** 开启一个细粒度子 Pass 计时区间；返回 span 句柄（关闭态返回 -1）。 */
   public static int beginSub(SubStage stage) {
      if (!enabled || stage == null || activeRing < 0) {
         return -1;
      }
      int r = activeRing;
      int idx = SPAN_COUNT[r];
      if (idx >= MAX_SPANS) {
         return -1;
      }
      SPAN_COUNT[r] = idx + 1;
      SPAN_STAGE[r][idx] = stage.ordinal();
      SPAN_CLOSED[r][idx] = false;
      if (gpuSupported) {
         int q = START_Q[r][idx];
         if (q != 0) {
            GL33.glQueryCounter(q, GL33.GL_TIMESTAMP);
         }
      } else {
         CPU_START_NS[idx] = System.nanoTime();
      }
      return idx;
   }

   /** 关闭对应句柄的子 Pass 计时区间（配 {@code try/finally} 绝不泄漏或错位）。 */
   public static void endSub(int spanIdx) {
      if (!enabled || spanIdx < 0 || activeRing < 0 || spanIdx >= MAX_SPANS) {
         return;
      }
      int r = activeRing;
      if (SPAN_CLOSED[r][spanIdx]) {
         return;
      }
      SPAN_CLOSED[r][spanIdx] = true;
      if (gpuSupported) {
         int q = END_Q[r][spanIdx];
         if (q != 0) {
            GL33.glQueryCounter(q, GL33.GL_TIMESTAMP);
         }
      } else {
         float ms = Math.max(0.0F, (System.nanoTime() - CPU_START_NS[spanIdx]) / 1_000_000.0F);
         int ord = SPAN_STAGE[r][spanIdx];
         TEMP_SUM[ord] += ms;
         TEMP_CALLS[ord]++;
      }
   }

   private static void harvestRingSlot(int r) {
      Arrays.fill(TEMP_SUM, 0.0F);
      Arrays.fill(TEMP_CALLS, 0);
      int count = SPAN_COUNT[r];
      for (int i = 0; i < count; i++) {
         if (!SPAN_CLOSED[r][i]) {
            continue;
         }
         int ord = SPAN_STAGE[r][i];
         long t0 = GL33.glGetQueryObjectui64(START_Q[r][i], GL15.GL_QUERY_RESULT);
         long t1 = GL33.glGetQueryObjectui64(END_Q[r][i], GL15.GL_QUERY_RESULT);
         float ms = t1 >= t0 ? Math.min(250.0F, (t1 - t0) / 1_000_000.0F) : 0.0F;
         TEMP_SUM[ord] += ms;
         TEMP_CALLS[ord]++;
      }
      commitHarvested(r);
   }

   private static void commitHarvested(int r) {
      float gammaSum = 0.0F;
      float veilSum = 0.0F;
      for (int s = 0; s < SUBS.length; s++) {
         float ms = TEMP_SUM[s];
         int calls = TEMP_CALLS[s];
         LAST_MS[s] = ms;
         LAST_CALLS[s] = calls;
         if (calls > 0) {
            SMOOTHED_MS[s] = SMOOTHED_MS[s] <= 1.0E-4F ? ms : SMOOTHED_MS[s] * 0.80F + ms * 0.20F;
            if (ms > PEAK_MS[s]) {
               PEAK_MS[s] = ms;
            }
            if (SUBS[s].gammaGroup) {
               gammaSum += ms;
            } else {
               veilSum += ms;
            }
         } else {
            SMOOTHED_MS[s] *= 0.85F;
         }
      }

      lastGammaSubTotalMs = gammaSum;
      lastVeilSubTotalMs = veilSum;
      lastHarvestedGammaDist = RING_GAMMA_DIST[r];
      lastHarvestedGammaStrikes = RING_GAMMA_STRIKES[r];
      lastHarvestedGammaBeams = RING_GAMMA_BEAMS[r];
      lastHarvestedGammaBolts = RING_GAMMA_BOLTS[r];
      lastHarvestedGammaDust = RING_GAMMA_DUST[r];
      lastHarvestedGammaCrater = RING_GAMMA_CRATER[r];
      lastHarvestedGammaPlume = RING_GAMMA_PLUME[r];
      lastHarvestedVeilPanels = RING_VEIL_PANELS[r];
      lastHarvestedVeilSwords = RING_VEIL_SWORDS[r];
      lastHarvestedWidth = RING_WIDTH[r];
      lastHarvestedHeight = RING_HEIGHT[r];
      lastHarvestedVeilScale = RING_VEIL_SCALE[r];

      if (gammaSum > peakGammaSubTotalMs) {
         peakGammaSubTotalMs = gammaSum;
         peakGammaSummary = formatGroupLine(true, true)
            + String.format(
               Locale.ROOT,
               " | dist=%.1fm str=%d bm=%d bolt=%d dst=%d crt=%d plm=%d (%dx%d)",
               lastHarvestedGammaDist,
               lastHarvestedGammaStrikes,
               lastHarvestedGammaBeams,
               lastHarvestedGammaBolts,
               lastHarvestedGammaDust,
               lastHarvestedGammaCrater,
               lastHarvestedGammaPlume,
               lastHarvestedWidth,
               lastHarvestedHeight
            );
      }
      if (veilSum > peakVeilSubTotalMs) {
         peakVeilSubTotalMs = veilSum;
         peakVeilSummary = formatGroupLine(false, true)
            + String.format(
               Locale.ROOT,
               " | panels=%d swords=%d scale=%.2fx (%dx%d)",
               lastHarvestedVeilPanels,
               lastHarvestedVeilSwords,
               lastHarvestedVeilScale,
               lastHarvestedWidth,
               lastHarvestedHeight
            );
      }
   }

   /** 记录 Hold-Frame 抓拍事件（由 {@link HoldFrame} 调用，开启态立即写日志）。 */
   public static void logHoldFrameCapture(
      String source, boolean overwrite, float prevRaw, float newRaw, float lifetimeSec, float releaseSec,
      float flashCfg, int totalCaps, int overwrites
   ) {
      if (!enabled) {
         return;
      }
      Annihilationblade.LOGGER.info(
         "[Stellaris Diag][HoldFrame CAPTURE] src={} overwrite={} raw={}(prev={}) lifetime={}s release={}s max={}s flashCfg={} caps={} overwrites={}",
         source,
         overwrite,
         String.format(Locale.ROOT, "%.3f", newRaw),
         String.format(Locale.ROOT, "%.3f", prevRaw),
         String.format(Locale.ROOT, "%.2f", lifetimeSec),
         String.format(Locale.ROOT, "%.2f", releaseSec),
         String.format(Locale.ROOT, "%.2f", HoldFrame.MAX_DURATION_SEC),
         String.format(Locale.ROOT, "%.2f", flashCfg),
         totalCaps,
         overwrites
      );
   }

   /** 记录 Hold-Frame 自然消退或强制重置事件（开启态立即写日志）。 */
   public static void logHoldFrameEnd(
      String reason, String source, String phase, float livedSec, float livedWallSec,
      float lifetimeSec, float releaseSec, float prevRaw
   ) {
      if (!enabled) {
         return;
      }
      Annihilationblade.LOGGER.info(
         "[Stellaris Diag][HoldFrame {}] src={} phase={} lived={}/{}s wall={}s release={}s max={}s prevRaw={}",
         reason,
         source,
         phase,
         String.format(Locale.ROOT, "%.2f", livedSec),
         String.format(Locale.ROOT, "%.2f", lifetimeSec),
         String.format(Locale.ROOT, "%.2f", livedWallSec),
         String.format(Locale.ROOT, "%.2f", releaseSec),
         String.format(Locale.ROOT, "%.2f", HoldFrame.MAX_DURATION_SEC),
         String.format(Locale.ROOT, "%.3f", prevRaw)
      );
   }

   /** 帧末收束：写入本帧现场元数据、触发异常/尖峰节流日志，并刷新 HUD 诊断摘要。 */
   public static void endFrame(
      StellarisGpuTimer mainTimer,
      String presetName,
      float heavyScale,
      float veilScale,
      int width,
      int height,
      int activeEffects,
      String effectsSummary,
      HoldFrame holdFrame,
      StellarisOpticsState optics,
      boolean hasBody,
      boolean hasEffectHdr,
      boolean hasSceneEmit,
      boolean heavyRendered,
      boolean reliefRendered,
      boolean hasParticles,
      boolean hasRibbons,
      boolean hasBladeHdr,
      boolean temporalRan,
      boolean temporalHistoryValid,
      int temporalZones,
      boolean rippleRan,
      int rippleCooldownFrames,
      boolean hasCutscene,
      float gammaNearestDist,
      int gammaStrikes,
      int gammaBeams,
      int gammaBolts,
      int gammaDust,
      int gammaCrater,
      int gammaPlume,
      int veilPanels,
      int veilSwords
   ) {
      if (!enabled) {
         activeRing = -1;
         return;
      }

      if (activeRing >= 0) {
         int r = activeRing;
         RING_GAMMA_DIST[r] = gammaNearestDist;
         RING_GAMMA_STRIKES[r] = gammaStrikes;
         RING_GAMMA_BEAMS[r] = gammaBeams;
         RING_GAMMA_BOLTS[r] = gammaBolts;
         RING_GAMMA_DUST[r] = gammaDust;
         RING_GAMMA_CRATER[r] = gammaCrater;
         RING_GAMMA_PLUME[r] = gammaPlume;
         RING_VEIL_PANELS[r] = veilPanels;
         RING_VEIL_SWORDS[r] = veilSwords;
         if (gpuSupported) {
            if (SPAN_COUNT[r] > 0) {
               RING_PENDING[r] = true;
            }
         } else if (SPAN_COUNT[r] > 0) {
            commitHarvested(r);
         }
         activeRing = -1;
      }

      float totalMs = mainTimer.lastTotalMs();
      if (totalMs > peakTotalGpuMs) {
         peakTotalGpuMs = totalMs;
      }

      boolean holdActive = holdFrame.active();
      lastHoldLine = holdActive
         ? String.format(
            Locale.ROOT,
            "%s src=%s raw=%.2f eff=%.2f life=%.2f/%.2fs release=%.2fs (cap:%d ov:%d)",
            holdFrame.phaseName(),
            holdFrame.lastSource(),
            holdFrame.rawStrength(),
            holdFrame.strength(),
            holdFrame.elapsedLifetimeSeconds(),
            holdFrame.decaySeconds(),
            holdFrame.releaseDurationSeconds(),
            holdFrame.captureCount(),
            holdFrame.overwriteCount()
         )
         : String.format(Locale.ROOT, "IDLE (cap:%d ov:%d)", holdFrame.captureCount(), holdFrame.overwriteCount());

      String layerFlags = (hasBody ? "B" : "-")
         + (hasEffectHdr ? "H" : "-")
         + (hasSceneEmit ? "E" : "-")
         + (heavyRendered ? "M" : "-")
         + (reliefRendered ? "R" : "-")
         + (hasParticles ? "P" : "-")
         + (hasRibbons ? "L" : "-")
         + (hasBladeHdr ? "K" : "-");

      float bloomMs = mainTimer.smoothedMs(StellarisGpuTimer.Stage.BLOOM);
      float compMs = mainTimer.smoothedMs(StellarisGpuTimer.Stage.COMPOSITE);
      // H 只表示招式几何。常驻刀身 K 和异步计时的历史均值无法证明有残留像素。
      boolean residualAnomaly = activeEffects == 0 && !hasCutscene && (
         temporalRan
            || temporalHistoryValid
            || hasBody
            || (hasEffectHdr && !hasParticles && !hasRibbons)
            || hasSceneEmit
            || heavyRendered
            || reliefRendered
            || optics.flash > 0.002F
            || optics.erasureFlare > 0.002F
            || optics.impactStrength > 0.002F
      );

      lastResidualLine = String.format(
         Locale.ROOT,
         "Fx:%d Lyr:%s Tmp:%s(h:%s z:%d) Rip:%s(%d)%s",
         activeEffects,
         layerFlags,
         temporalRan ? "ON" : "-",
         temporalHistoryValid ? "Y" : "N",
         temporalZones,
         rippleRan ? "ON" : "-",
         rippleCooldownFrames,
         residualAnomaly ? " !ANOMALY!" : ""
      );

      long now = System.nanoTime();

      // 日志通道 A：高 GPU 耗时 / 伽马 / 星海光幕子 Pass 细粒度拆解（0.5s 节流）
      boolean gpuInteresting = totalMs >= 8.0F || lastGammaSubTotalMs >= 3.0F || lastVeilSubTotalMs >= 2.0F;
      if (gpuInteresting && (now - lastGpuLogNs >= LOG_THROTTLE_NS)) {
         lastGpuLogNs = now;
         Annihilationblade.LOGGER.info(
            "[Stellaris Diag][GPU] total={}ms(pk={}ms) {} {}x{} hScale={} vScale={} | main[geo={} veil={} warp={} sky={} rel={} scn={} blm={} cmp={}] | GammaSub={}ms[{}] (dist={}m str={} bm={} bolt={} dst={} crt={} plm={}) | VeilSub={}ms[{}] (pan={} swd={})",
            fmt2(totalMs),
            fmt2(peakTotalGpuMs),
            presetName,
            width,
            height,
            fmt2(heavyScale),
            fmt2(veilScale),
            fmt2(mainTimer.smoothedMs(StellarisGpuTimer.Stage.GEOMETRY)),
            fmt2(mainTimer.smoothedMs(StellarisGpuTimer.Stage.VEIL)),
            fmt2(mainTimer.smoothedMs(StellarisGpuTimer.Stage.WARP)),
            fmt2(mainTimer.smoothedMs(StellarisGpuTimer.Stage.SKY)),
            fmt2(mainTimer.smoothedMs(StellarisGpuTimer.Stage.RELIEF)),
            fmt2(mainTimer.smoothedMs(StellarisGpuTimer.Stage.SCENE)),
            fmt2(bloomMs),
            fmt2(compMs),
            fmt2(lastGammaSubTotalMs),
            formatGroupLine(true, false),
            fmt1(lastHarvestedGammaDist),
            lastHarvestedGammaStrikes,
            lastHarvestedGammaBeams,
            lastHarvestedGammaBolts,
            lastHarvestedGammaDust,
            lastHarvestedGammaCrater,
            lastHarvestedGammaPlume,
            fmt2(lastVeilSubTotalMs),
            formatGroupLine(false, false),
            lastHarvestedVeilPanels,
            lastHarvestedVeilSwords
         );
      }

      // 日志通道 B：HoldFrame / Temporal / 异常残留追踪（异常新触发立即记录，其余 0.5s 节流）
      boolean holdOrResidual = holdActive || temporalRan || residualAnomaly;
      boolean immediateAnomaly = residualAnomaly && !lastAnomalyActive;
      lastAnomalyActive = residualAnomaly;
      if (holdOrResidual && (immediateAnomaly || (now - lastResidualLogNs >= LOG_THROTTLE_NS))) {
         lastResidualLogNs = now;
         Annihilationblade.LOGGER.info(
            "[Stellaris Diag][{}] fx={} [{}] | hold=[{}] | tmp(ran={},hist={},z={}) rip(ran={},cd={}) | layers={} | optics(flash={},erasure={},imp={},dark={},zBlur={},dim={}) | ms(geo={},scn={},tmp={},tbo={},blm={},cmp={})",
            residualAnomaly ? "RESIDUAL_ANOMALY" : "HOLD_STATE",
            activeEffects,
            effectsSummary,
            lastHoldLine,
            temporalRan,
            temporalHistoryValid,
            temporalZones,
            rippleRan,
            rippleCooldownFrames,
            layerFlags,
            fmt2(optics.flash),
            fmt2(optics.erasureFlare),
            fmt2(optics.impactStrength),
            fmt2(optics.selectiveDarkVeil),
            fmt2(optics.zoomBlur),
            fmt2(optics.worldDimming),
            fmt2(mainTimer.smoothedMs(StellarisGpuTimer.Stage.GEOMETRY)),
            fmt2(mainTimer.smoothedMs(StellarisGpuTimer.Stage.SCENE)),
            fmt2(mainTimer.smoothedMs(StellarisGpuTimer.Stage.TEMPORAL)),
            fmt2(mainTimer.smoothedMs(StellarisGpuTimer.Stage.TBO)),
            fmt2(bloomMs),
            fmt2(compMs)
         );
      }
   }

   /** 格式化分组子 Pass 耗时明细（按当前或峰值输出非零项）。 */
   private static String formatGroupLine(boolean gammaGroup, boolean useLastRaw) {
      StringBuilder sb = new StringBuilder(128);
      for (int i = 0; i < SUBS.length; i++) {
         if (SUBS[i].gammaGroup != gammaGroup) {
            continue;
         }
         float v = useLastRaw ? LAST_MS[i] : SMOOTHED_MS[i];
         float pk = PEAK_MS[i];
         if (v >= 0.01F || pk >= 0.05F) {
            if (sb.length() > 0) {
               sb.append(' ');
            }
            sb.append(SUBS[i].label)
               .append(':')
               .append(fmt2(v))
               .append('/')
               .append(fmt2(pk));
            if (LAST_CALLS[i] > 1) {
               sb.append('x').append(LAST_CALLS[i]);
            }
         }
      }
      return sb.length() == 0 ? "-" : sb.toString();
   }

   /** 供悬浮 HUD 展示的紧凑 3 行诊断遥测。 */
   public static String hudGammaLine() {
      return String.format(
         Locale.ROOT,
         "§6[Diag %s] §7GmSub(%.1f/pk %.1f d=%.0fm): §f%s",
         gpuSupported ? "GL33" : "CPU",
         lastGammaSubTotalMs,
         peakGammaSubTotalMs,
         lastHarvestedGammaDist,
         formatGroupLine(true, false)
      );
   }

   public static String hudVeilLine() {
      return String.format(
         Locale.ROOT,
         "§6[Diag] §7VlSub(%.1f/pk %.1f p=%d): §f%s",
         lastVeilSubTotalMs,
         peakVeilSubTotalMs,
         lastHarvestedVeilPanels,
         formatGroupLine(false, false)
      );
   }

   public static String hudHoldResidualLine() {
      return "§6[Diag] §7Hold: §f" + lastHoldLine + " §7| §f" + lastResidualLine;
   }

   /** 生成 `/stellaris debug diag dump` 聊天 + 日志全量摘要。 */
   public static String[] buildDumpLines() {
      String[] lines = new String[]{
         String.format(
            Locale.ROOT,
            "§6§l[Stellaris Diag Dump] §7Backend=%s | Enabled=%s | PeakTotal=%.2fms",
            gpuSupported ? "GL33_TIMESTAMP" : "CPU_FALLBACK",
            enabled ? "ON" : "OFF",
            peakTotalGpuMs
         ),
         String.format(
            Locale.ROOT,
            "§7GammaSub(cur=%.2fms pk=%.2fms): §f%s",
            lastGammaSubTotalMs,
            peakGammaSubTotalMs,
            formatGroupLine(true, false)
         ),
         "§7GammaPeakFrame: §e" + peakGammaSummary,
         String.format(
            Locale.ROOT,
            "§7VeilSub(cur=%.2fms pk=%.2fms): §f%s",
            lastVeilSubTotalMs,
            peakVeilSubTotalMs,
            formatGroupLine(false, false)
         ),
         "§7VeilPeakFrame: §b" + peakVeilSummary,
         "§7HoldState: §f" + lastHoldLine,
         "§7ResidualState: §f" + lastResidualLine
      };
      for (String line : lines) {
         Annihilationblade.LOGGER.info("[Stellaris Diag][DUMP] {}", line.replaceAll("§.", ""));
      }
      return lines;
   }

   /** 渲染管线释放时成对销毁全部懒分配的 OpenGL Query 句柄。 */
   public static void destroy() {
      activeRing = -1;
      if (!glInitialized) {
         return;
      }
      if (gpuSupported) {
         RenderSystem.assertOnRenderThread();
         for (int r = 0; r < RING_SIZE; r++) {
            for (int i = 0; i < MAX_SPANS; i++) {
               if (START_Q[r][i] != 0) {
                  GL15.glDeleteQueries(START_Q[r][i]);
                  START_Q[r][i] = 0;
               }
               if (END_Q[r][i] != 0) {
                  GL15.glDeleteQueries(END_Q[r][i]);
                  END_Q[r][i] = 0;
               }
            }
            RING_PENDING[r] = false;
            SPAN_COUNT[r] = 0;
         }
      }
      glInitialized = false;
      gpuSupported = false;
   }

   private static String fmt1(float v) {
      return String.format(Locale.ROOT, "%.1f", v);
   }

   private static String fmt2(float v) {
      return String.format(Locale.ROOT, "%.2f", v);
   }
}
