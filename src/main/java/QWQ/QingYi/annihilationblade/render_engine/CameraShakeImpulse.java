package QWQ.QingYi.annihilationblade.render_engine;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 渲染引擎通用客户端脉冲震屏通道（Step T3.2e）。
 * <p>
 * 借鉴并升格经典「高频脆震 × 立方急衰减 × 零歪头防晕」体感设计，同时彻底规避传统实现的全部工程缺陷：
 * <ul>
 *   <li><b>纯客户端事件驱动</b>：由各特效客户端逻辑按网络同步节拍触发，单人集成服与多人专用服 100% 一致；</li>
 *   <li><b>帧率无关平滑噪声</b>：基于真实时间轴 {@code nanoTime} 与确定性分段 Hermite 哈希采样（0 每帧 GC），
 *       60Hz / 144Hz / 240Hz 显示器呈现完全一致的脆爽冲击手感；</li>
 *   <li><b>首拍极性保真</b>：第 0 锚点强制保持强极性，确保爆发首帧 100% 砸出干脆位移绝不抽空哑火；</li>
 *   <li><b>严格暂停冻结与护眼合规</b>：暂停菜单下零计时零抖动，输出统一乘原版 {@code screenEffectScale}
 *       并由 {@link EngineCameraShake} 统一应用模组倍率与绝对角度上限。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class CameraShakeImpulse {
   public static final CameraShakeImpulse INSTANCE = new CameraShakeImpulse();

   private static final int MAX_CHANNELS = 12;
   private static final float MIN_INTENSITY_DEG = 0.05F;
   private static final float ABSOLUTE_MAX_DEG = 10.0F;

   /** 脉冲震屏波形形态。 */
   public enum Style {
      /** 绵长线性震动（因地制宜复刻并升格经典长余震）：近线性缓衰减 (1-p)^1.35 + 52Hz 满幅脆抖 + 0 roll 防晕。 */
      LINEAR_SUSTAIN,
      /** 空间撕裂/高能爆发：立方衰减 × 首拍指数尖峰 + 44Hz 脆震，主 yaw/pitch、极微 roll 防晕。 */
      CRISP_EXPLOSION,
      /** 持续炸裂随机脆震：纯立方衰减 (1-p)^3，0 roll，适合长余震重爆破。 */
      RANDOM,
      /** 短促收口沉顿：单半波下沉重顿 + 阻尼回弹（pitch 主导、0 roll），适合黑洞/裂隙合拢归零。 */
      THUD,
      /** 周期脉冲震颤：正向门控脉冲 × 立方衰减。 */
      PULSE,
      /** 低频地震余波：双频正弦平滑摇曳 × 立方衰减。 */
      WAVE
   }

   private final List<Channel> channels = new ArrayList<>(MAX_CHANNELS);
   private long lastNs;
   private int seedCounter = 0x51A7;

   private CameraShakeImpulse() {
   }

   /**
    * 在指定命名通道上触发一次脉冲震屏（角度制，度）。
    * <p>
    * 同名通道若尚在震动中，则按 {@code min(cap, max(cur, in) + min(cur, in) * 0.45)} 软叠加，
    * 既能体现多目标连爆的层次递增，又严防无限叠加晃晕。
    *
    * @param channelKey   通道标识（同通道软叠加，不同通道矢量叠加互不吞波形）
    * @param style        波形形态
    * @param intensityDeg 初始角度强度（度，已含距离衰减）
    * @param durationSec  持续时长（秒）
    * @param freqHz       噪声/波形主频率（Hz，仅对随机/波动类生效，自动钳位至 [8, 72]）
    * @param maxCapDeg    该通道软叠加后的角度封顶（度）
    */
   public synchronized void trigger(
      String channelKey,
      Style style,
      float intensityDeg,
      float durationSec,
      float freqHz,
      float maxCapDeg
   ) {
      if (channelKey == null || channelKey.isEmpty() || style == null) {
         return;
      }
      if (!Float.isFinite(intensityDeg) || !Float.isFinite(durationSec) || intensityDeg < MIN_INTENSITY_DEG || durationSec <= 0.01F) {
         return;
      }
      float cap = Mth.clamp(Float.isFinite(maxCapDeg) ? maxCapDeg : 4.5F, MIN_INTENSITY_DEG, ABSOLUTE_MAX_DEG);
      float clampedIn = Mth.clamp(intensityDeg, MIN_INTENSITY_DEG, cap);
      float clampedDur = Mth.clamp(durationSec, 0.04F, 4.0F);
      float clampedFreq = Mth.clamp(Float.isFinite(freqHz) ? freqHz : 44.0F, 8.0F, 72.0F);
      int nextSeed = this.nextSeed();

      Channel existing = this.findChannel(channelKey);
      if (existing != null) {
         float remaining = Math.max(0.0F, existing.durationSec - existing.elapsedSec);
         float curEff = existing.intensityDeg * computeEnvelope(existing.style, existing.progress());
         float hi = Math.max(curEff, clampedIn);
         float lo = Math.min(curEff, clampedIn);
         float stackRatio = (style == Style.LINEAR_SUSTAIN) ? 0.35F : 0.45F;
         existing.intensityDeg = Math.min(cap, hi + lo * stackRatio);
         existing.durationSec = Math.max(remaining, clampedDur);
         existing.elapsedSec = 0.0F;
         existing.style = style;
         existing.freqHz = clampedFreq;
         existing.seed = nextSeed;
         return;
      }

      if (this.channels.size() >= MAX_CHANNELS) {
         this.evictWeakest();
      }
      this.channels.add(new Channel(channelKey, style, clampedIn, clampedDur, clampedFreq, nextSeed));
   }

   /** 立即清空全部活跃脉冲震屏（切维度、登出、引擎重置时调用）。 */
   public synchronized void clear() {
      this.channels.clear();
      this.lastNs = 0L;
   }

   /** 暂停或玩家无效时仅同步时钟基准而不推进剩余寿命，确保解除暂停后首帧时间零跳跃。 */
   public synchronized void syncClockOnPause() {
      if (!this.channels.isEmpty()) {
         this.lastNs = System.nanoTime();
      }
   }

   /** 返回当前活跃脉冲通道数（供诊断/测试读取）。 */
   public synchronized int activeCount() {
      return this.channels.size();
   }

   /** 由 {@link EngineCameraShake#onCameraAngles} 调用：叠加全部活跃脉冲通道的 {yaw, pitch, roll} 角度偏移。 */
   public void contribute(float partialTick, float[] outYawPitchRoll) {
      Minecraft mc = Minecraft.getInstance();
      long now = System.nanoTime();
      if (mc == null || mc.player == null || mc.isPaused()) {
         synchronized (this) {
            this.lastNs = now;
         }
         return;
      }
      float screenScale = (float)Math.max(0.0, Math.min(1.0, mc.options.screenEffectScale().get()));
      if (screenScale <= 1.0E-4F) {
         synchronized (this) {
            this.lastNs = now;
         }
         return;
      }
      synchronized (this) {
         if (this.channels.isEmpty()) {
            this.lastNs = 0L;
            return;
         }
         // 空闲后首次采样 dt=0，确保爆发第 0 帧精准命中峰值锚点不吞首拍
         float dt = this.lastNs == 0L ? 0.0F : Mth.clamp((now - this.lastNs) / 1.0E9F, 0.0F, 0.05F);
         this.lastNs = now;
         this.stepAndSampleLocked(dt, screenScale, outYawPitchRoll);
      }
   }

   /**
    * 纯时间步进与采样入口（无 Minecraft 单例依赖，便于单元测试精确校验衰减曲线、帧率一致性与暂停冻结）。
    *
    * @param dtSec           非暂停步进时间（秒，<= 0 表示仅采样不推进）
    * @param screenScale     原版视觉效果缩放（0..1）
    * @param outYawPitchRoll 输出三轴角度增量 {yaw, pitch, roll}
    */
   public synchronized void stepAndSample(float dtSec, float screenScale, float[] outYawPitchRoll) {
      if (this.channels.isEmpty() || screenScale <= 1.0E-4F) {
         return;
      }
      float clampedDt = Mth.clamp(dtSec, 0.0F, 0.05F);
      this.stepAndSampleLocked(clampedDt, Mth.clamp(screenScale, 0.0F, 1.0F), outYawPitchRoll);
   }

   private void stepAndSampleLocked(float dtSec, float screenScale, float[] out) {
      for (int i = this.channels.size() - 1; i >= 0; i--) {
         Channel ch = this.channels.get(i);
         ch.elapsedSec += dtSec;
         if (ch.elapsedSec >= ch.durationSec) {
            this.channels.remove(i);
            continue;
         }
         float p = ch.progress();
         float env = computeEnvelope(ch.style, p);
         float amp = ch.intensityDeg * env * screenScale;
         if (amp <= 1.0E-4F) {
            continue;
         }
         sampleStyle(ch.style, ch.elapsedSec, p, ch.freqHz, ch.seed, amp, out);
      }
      if (this.channels.isEmpty()) {
         this.lastNs = 0L;
      }
   }

   /** 计算各形态在归一化进度 p ∈ [0, 1] 下的振幅衰减包络（0..1）。 */
   public static float computeEnvelope(Style style, float p) {
      float clamped = Mth.clamp(p, 0.0F, 1.0F);
      float remain = 1.0F - clamped;
      float cubic = remain * remain * remain;
      return switch (style) {
         // 绵长近线性衰减：前中段饱满托住余威，尾段平滑归寂无生硬截断
         case LINEAR_SUSTAIN -> remain <= 0.0F ? 0.0F : (float)Math.pow(remain, 1.35);
         // 立方急衰减 × 首拍指数尖峰：前 150ms 砸实爆发力，后半段迅速收干不拖泥带水
         case CRISP_EXPLOSION -> cubic * (0.42F + 0.58F * (float)Math.exp(-4.8 * clamped));
         case RANDOM, PULSE, WAVE -> cubic;
         // 收口沉顿：快速平方余弦归零，干脆利落
         case THUD -> remain * remain;
      };
   }

   private static void sampleStyle(Style style, float elapsedSec, float p, float freqHz, int seed, float amp, float[] out) {
      switch (style) {
         case LINEAR_SUSTAIN -> {
            // 52Hz 满幅脆抖平台采样（复刻 RANDOM 硬朗颗粒感且 60Hz~240Hz 帧率无关），严格 0 roll 防长震晕船
            float u = elapsedSec * freqHz;
            out[0] += crispNoise(u, seed, 0) * amp;
            out[1] += crispNoise(u + 0.43F, seed, 1) * amp * 0.92F;
         }
         case CRISP_EXPLOSION -> {
            float u = elapsedSec * freqHz;
            float nx = crispNoise(u, seed, 0);
            float ny = crispNoise(u + 0.37F, seed, 1);
            float nz = smoothNoise(u * 0.55F + 0.19F, seed, 2);
            out[0] += nx * amp;
            out[1] += ny * amp * 0.88F;
            out[2] += nz * amp * 0.08F;
         }
         case RANDOM -> {
            float u = elapsedSec * freqHz;
            out[0] += crispNoise(u, seed, 0) * amp;
            out[1] += crispNoise(u + 0.41F, seed, 1) * amp;
         }
         case THUD -> {
            // 下沉重顿一拍再轻弹归位（pitch 主导 + 轻度随机 yaw，0 roll 防歪头）
            float signYaw = (seed & 1) == 0 ? 1.0F : -1.0F;
            float wave = (float)Math.sin(p * Math.PI * 2.5);
            out[0] += signYaw * wave * amp * 0.42F;
            out[1] += (0.55F * (1.0F - p) + 0.45F * wave) * amp;
         }
         case PULSE -> {
            float gate = (float)Math.sin(elapsedSec * freqHz * 0.65F);
            if (gate > 0.0F) {
               float u = elapsedSec * freqHz;
               out[0] += smoothNoise(u, seed, 0) * amp * gate;
               out[1] += smoothNoise(u + 0.29F, seed, 1) * amp * gate;
            }
         }
         case WAVE -> {
            float phase = elapsedSec * freqHz * 0.55F;
            out[0] += (float)Math.sin(phase) * amp;
            out[1] += (float)Math.cos(phase * 1.45F) * amp * 0.55F;
         }
      }
   }

   /**
    * 满幅脆抖平台采样（值域 [-1, +1]）：前 22% 极速切向、后 78% 保持满幅目标值。
    * <p>
    * 避免全段平滑插值把随机抖动的均方根力度吃掉一半，同时以时间轴固定频率锁步，
    * 让 60fps 与 240fps 显示器拥有同样硬朗干脆的随机冲击颗粒感。
    */
   static float crispNoise(float u, int seed, int channel) {
      int idx = Mth.floor(u);
      float frac = u - idx;
      float target = anchorValue(idx, seed, channel);
      if (idx == 0 || frac >= 0.22F) {
         return target;
      }
      float prev = anchorValue(idx - 1, seed, channel);
      float k = frac / 0.22F;
      float s = k * k * (3.0F - 2.0F * k);
      return Mth.lerp(s, prev, target);
   }

   /**
    * 基于时间轴的一维分段 Hermite 平滑随机值（值域 [-1, +1]）。
    * <p>
    * 第 0 锚点强制约束绝对值处于 [0.82, 1.0]，避免爆发首帧碰巧插值靠近 0 而失去第一拍打击感。
    */
   static float smoothNoise(float u, int seed, int channel) {
      int idx0 = Mth.floor(u);
      float frac = u - idx0;
      float s = frac * frac * (3.0F - 2.0F * frac);
      float v0 = anchorValue(idx0, seed, channel);
      float v1 = anchorValue(idx0 + 1, seed, channel);
      return Mth.lerp(s, v0, v1);
   }

   private static float anchorValue(int idx, int seed, int channel) {
      int h = mixHash(idx * 0x9E3779B9 ^ seed * 0x85EBCA6B ^ channel * 0xC2B2AE35);
      // 归一化至 [-1, +1]
      float signed = ((h >>> 8) / 8388607.5F) - 1.0F;
      if (idx == 0) {
         float sign = (h & 1) == 0 ? 1.0F : -1.0F;
         float mag = 0.82F + 0.18F * Math.abs(signed);
         return sign * mag;
      }
      return signed;
   }

   private static int mixHash(int x) {
      x ^= (x >>> 16);
      x *= 0x7FEB352D;
      x ^= (x >>> 15);
      x *= 0x846CA68B;
      x ^= (x >>> 16);
      return x;
   }

   private int nextSeed() {
      this.seedCounter = mixHash(this.seedCounter + 0x9E3779B9);
      return this.seedCounter;
   }

   private Channel findChannel(String key) {
      for (int i = 0; i < this.channels.size(); i++) {
         Channel ch = this.channels.get(i);
         if (ch.key.equals(key)) {
            return ch;
         }
      }
      return null;
   }

   private void evictWeakest() {
      int victim = 0;
      float minEff = Float.MAX_VALUE;
      for (int i = 0; i < this.channels.size(); i++) {
         Channel ch = this.channels.get(i);
         float eff = ch.intensityDeg * computeEnvelope(ch.style, ch.progress());
         if (eff < minEff) {
            minEff = eff;
            victim = i;
         }
      }
      this.channels.remove(victim);
   }

   private static final class Channel {
      final String key;
      Style style;
      float intensityDeg;
      float durationSec;
      float elapsedSec;
      float freqHz;
      int seed;

      Channel(String key, Style style, float intensityDeg, float durationSec, float freqHz, int seed) {
         this.key = key;
         this.style = style;
         this.intensityDeg = intensityDeg;
         this.durationSec = durationSec;
         this.elapsedSec = 0.0F;
         this.freqHz = freqHz;
         this.seed = seed;
      }

      float progress() {
         return Mth.clamp(this.elapsedSec / Math.max(1.0E-4F, this.durationSec), 0.0F, 1.0F);
      }
   }
}
