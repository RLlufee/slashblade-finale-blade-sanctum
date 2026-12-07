package QWQ.QingYi.annihilationblade.stellaris.optics;

import com.mojang.blaze3d.audio.OggAudioStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Optional;
import javax.annotation.Nullable;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 星穹引擎纯内存程序化 PCM 波形合成器（Step 9.2 自 {@link StellarisProceduralAudio} 拆出）。
 * <p>
 * 100% 原创数学信号合成 + 原版 {@code endportal.ogg} 实时倒放；输出不可变 {@link PcmClip} 供流式 OpenAL 播放器零拷贝回放。
 */
@OnlyIn(Dist.CLIENT)
final class StellarisPcmSynthesizer {
   static final float SAMPLE_RATE = 44100.0F;
   static final AudioFormat MONO_16_FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
   private static final ResourceLocation VANILLA_END_PORTAL_OGG = ResourceLocation.fromNamespaceAndPath("minecraft", "sounds/block/end_portal/endportal.ogg");

   private StellarisPcmSynthesizer() {
   }

   /** 不可变内存 PCM 音频切片（仅存字节数组与格式，播放时按流式切片零拷贝封装 direct ByteBuffer）。 */
   record PcmClip(byte[] pcmBytes, AudioFormat format) {
   }

   /** 1. A5b 真空倒吸：优先实时解码并逐帧倒放原版 endportal.ogg，缺失时走纯数学真空抽气合成。 */
   static PcmClip bakeVacuumInhale() {
      PcmClip reversedVanilla = tryBakeReversedVanillaEndPortal();
      if (reversedVanilla != null) {
         return reversedVanilla;
      }
      int totalSamples = (int)(SAMPLE_RATE * 2.2F);
      float[] buf = new float[totalSamples];
      long rng = 0x51A7E29B13579BDFL;
      float lpState = 0.0F;
      float bpLow = 0.0F;
      float bpBand = 0.0F;
      double phaseSub = 0.0;
      double phaseHi = 0.0;

      for (int i = 0; i < totalSamples; i++) {
         float u = (float)i / (float)totalSamples;
         // 指数递增抽气包络（0 → 1 加速吸入，尾部 6ms 柔和防爆音）
         float swell = (float)Math.pow(u, 2.15) * (1.0F - smoothstep(0.985F, 1.0F, u));
         // 状态变量带通滤波器模拟真空倒吸气流（140Hz → 2600Hz 上扫）
         float white = nextWhiteNoise(rng = advanceRng(rng));
         float cutoff = 140.0F + 2460.0F * u * u;
         float f = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * cutoff / SAMPLE_RATE));
         float q = 0.38F;
         bpLow += f * bpBand;
         float hp = white - bpLow - q * bpBand;
         bpBand += f * hp;
         lpState += 0.025F * (white - lpState);

         double freqSub = 36.0 + 118.0 * u * u;
         double freqHi = 210.0 + 680.0 * u * u * u;
         phaseSub += (2.0 * Math.PI * freqSub) / SAMPLE_RATE;
         phaseHi += (2.0 * Math.PI * freqHi) / SAMPLE_RATE;

         float tone = 0.45F * (float)Math.sin(phaseSub)
            + 0.24F * (float)Math.sin(phaseSub * 1.503)
            + 0.18F * (float)Math.sin(phaseHi);
         float suction = bpBand * 0.58F + lpState * 0.42F;
         buf[i] = (float)Math.tanh((tone + suction) * swell * 1.35F);
      }
      return encodeMono16(buf, 0.86F);
   }

   @Nullable
   private static PcmClip tryBakeReversedVanillaEndPortal() {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getResourceManager() == null) {
         return null;
      }
      try {
         Optional<Resource> resOpt = mc.getResourceManager().getResource(VANILLA_END_PORTAL_OGG);
         if (resOpt.isEmpty()) {
            return null;
         }
         AudioFormat fmt;
         byte[] raw;
         try (InputStream in = resOpt.get().open(); OggAudioStream ogg = new OggAudioStream(in)) {
            fmt = ogg.getFormat();
            ByteBuffer all = ogg.readAll();
            int len = all.remaining();
            if (len < 4096) {
               return null;
            }
            raw = new byte[len];
            all.get(raw);
         }
         int frameBytes = Math.max(2, fmt.getFrameSize());
         int totalFrames = raw.length / frameBytes;
         int keepFrames = Math.min(totalFrames, (int)(fmt.getSampleRate() * 2.35F));
         int startFrame = Math.max(0, totalFrames - keepFrames);
         byte[] reversed = new byte[keepFrames * frameBytes];

         // 逐采样帧倒序，同时叠加真空递增抽气包络，保证倒吸张力连贯递增
         for (int dstFrame = 0; dstFrame < keepFrames; dstFrame++) {
            int srcFrame = startFrame + (keepFrames - 1 - dstFrame);
            float u = (float)dstFrame / (float)Math.max(1, keepFrames - 1);
            float env = (0.18F + 0.82F * (float)Math.pow(u, 1.85))
               * smoothstep(0.0F, 0.04F, u)
               * (1.0F - smoothstep(0.985F, 1.0F, u));
            int srcOff = srcFrame * frameBytes;
            int dstOff = dstFrame * frameBytes;
            if (fmt.getSampleSizeInBits() == 16 && !fmt.isBigEndian()) {
               for (int ch = 0; ch < fmt.getChannels(); ch++) {
                  int offS = srcOff + ch * 2;
                  int offD = dstOff + ch * 2;
                  short s = (short)((raw[offS] & 0xFF) | ((raw[offS + 1] & 0xFF) << 8));
                  int scaled = Math.max(-32767, Math.min(32767, Math.round(s * env * 1.15F)));
                  reversed[offD] = (byte)(scaled & 0xFF);
                  reversed[offD + 1] = (byte)((scaled >> 8) & 0xFF);
               }
            } else {
               System.arraycopy(raw, srcOff, reversed, dstOff, frameBytes);
            }
         }
         return new PcmClip(reversed, fmt);
      } catch (Throwable ignored) {
         return null;
      }
   }

   /** 2. A6 地震弹风格次低频引力下坠轰鸣 + 金属深空共鸣环 + 星风余浪（4.6s）。 */
   static PcmClip bakeGraviticBoom() {
      int totalSamples = (int)(SAMPLE_RATE * 4.6F);
      float[] buf = new float[totalSamples];
      long rng = 0x7F4A7C159E3779B9L;
      double phPunch = 0.0;
      double phSubA = 0.0;
      double phSubB = 0.0;
      double[] phRing = new double[5];
      double[] ringFreqs = new double[]{146.8, 220.5, 311.1, 441.2, 662.8};
      float windLp = 0.0F;
      float windBpLow = 0.0F;
      float windBpBand = 0.0F;

      for (int i = 0; i < totalSamples; i++) {
         double t = i / (double)SAMPLE_RATE;
         float attack = smoothstep(0.0F, 0.004F, (float)t);
         float tailOut = 1.0F - smoothstep(4.15F, 4.60F, (float)t);

         // Layer 1：0~0.22s 高能量瞬态重击（185Hz → 44Hz 急坠）
         double punchFreq = 44.0 + 141.0 * Math.exp(-t * 24.0);
         phPunch += (2.0 * Math.PI * punchFreq) / SAMPLE_RATE;
         float punch = (float)Math.sin(phPunch) * (float)Math.exp(-t * 11.5) * 0.95F;

         // Layer 2：0.03~3.6s 震慑全局的次低频引力下坠（94Hz → 24Hz 双失谐宽阔低频）
         double subFreq = 24.0 + 70.0 * Math.exp(-t * 1.85);
         phSubA += (2.0 * Math.PI * subFreq) / SAMPLE_RATE;
         phSubB += (2.0 * Math.PI * (subFreq * 1.012 + 0.65)) / SAMPLE_RATE;
         float subEnv = smoothstep(0.015F, 0.085F, (float)t) * (float)Math.exp(-t * 0.76);
         float sub = (0.62F * (float)Math.sin(phSubA) + 0.38F * (float)Math.sin(phSubB)
            + 0.22F * (float)Math.sin(phSubA * 2.0)) * subEnv;

         // Layer 3：地震弹式空灵金属星环长共鸣（带慢速引力红移下沉）
         float ringSum = 0.0F;
         double redShift = 1.0 - 0.14 * (1.0 - Math.exp(-t * 0.9));
         for (int k = 0; k < ringFreqs.length; k++) {
            phRing[k] += (2.0 * Math.PI * ringFreqs[k] * redShift) / SAMPLE_RATE;
            float decay = (float)Math.exp(-t * (0.95 + k * 0.28));
            float mod = 0.72F + 0.28F * (float)Math.sin(t * (3.2 + k * 1.1));
            ringSum += (float)Math.sin(phRing[k]) * decay * mod * (0.16F / (1.0F + k * 0.42F));
         }
         float ringEnv = smoothstep(0.03F, 0.16F, (float)t);

         // Layer 4：0.10~4.5s 超音速冰冷星风气浪（1750Hz → 210Hz 扫频带通滤波）
         float white = nextWhiteNoise(rng = advanceRng(rng));
         float windCut = (float)(210.0 + 1540.0 * Math.exp(-t * 1.45));
         float wf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * windCut / SAMPLE_RATE));
         windBpLow += wf * windBpBand;
         float whp = white - windBpLow - 0.55F * windBpBand;
         windBpBand += wf * whp;
         windLp += 0.012F * (white - windLp);
         float windEnv = smoothstep(0.04F, 0.22F, (float)t) * (float)Math.exp(-t * 0.68);
         float wind = (windBpBand * 0.34F + windLp * 0.58F) * windEnv;

         float mix = (punch + sub * 1.12F + ringSum * ringEnv * 0.95F + wind * 0.78F) * attack * tailOut;
         buf[i] = (float)Math.tanh(mix * 1.28F);
      }
      return encodeMono16(buf, 0.88F);
   }

   /** 3. L2 6.000s 整数周期无缝循环深空和声氛围音（零接缝爆音，空灵浩瀚）。 */
   static PcmClip bakeAftermathDrone() {
      int totalSamples = (int)(SAMPLE_RATE * 6.0F);
      float[] buf = new float[totalSamples];
      long rng = 0x243F6A8885A308D3L;

      // 先生成一段带首尾 0.5s 等功率交叉淡化的低通深空星风噪底，确保循环接缝 100% 听不出
      int xfade = (int)(SAMPLE_RATE * 0.5F);
      float[] noise = new float[totalSamples + xfade];
      float lp1 = 0.0F;
      float lp2 = 0.0F;
      for (int i = 0; i < noise.length; i++) {
         float w = nextWhiteNoise(rng = advanceRng(rng));
         lp1 += 0.018F * (w - lp1);
         lp2 += 0.018F * (lp1 - lp2);
         noise[i] = lp2;
      }

      // 所有谐波频率均为 1/6 Hz 的严格整数倍，确保 t=0 与 t=6.0s 相位完全闭合！
      double baseCycles = 330.0; // 330 / 6.0 = 55.000 Hz (A1)
      double[] cycles = new double[]{
         baseCycles,           // 55.0 Hz  (A1)
         baseCycles * 1.5,     // 82.5 Hz  (E2)
         baseCycles * 2.0,     // 110.0 Hz (A2)
         742.0,                // 123.67Hz (B2 宇宙空灵九度)
         baseCycles * 4.0,     // 220.0 Hz (A3)
         1978.0,               // 329.67Hz (E4)
         2640.0                // 440.0 Hz (A4 遥远星辉泛音)
      };
      float[] amps = new float[]{0.34F, 0.24F, 0.18F, 0.10F, 0.09F, 0.055F, 0.032F};
      double[] lfoCycles = new double[]{1.0, 2.0, 1.0, 3.0, 2.0, 3.0, 4.0};

      for (int i = 0; i < totalSamples; i++) {
         double u = i / (double)totalSamples;
         double chord = 0.0;
         for (int k = 0; k < cycles.length; k++) {
            double ang = 2.0 * Math.PI * cycles[k] * u;
            double lfo = 0.68 + 0.32 * Math.sin(2.0 * Math.PI * lfoCycles[k] * u + k * 1.15);
            chord += Math.sin(ang) * amps[k] * lfo;
         }
         float nVal = noise[i];
         if (i < xfade) {
            float cf = (float)i / (float)xfade;
            nVal = noise[i] * cf + noise[totalSamples + i] * (1.0F - cf);
         }
         buf[i] = (float)(chord + nVal * 0.42F);
      }
      return encodeMono16(buf, 0.70F);
   }

   /** 4. L3 30.0s 陨坑视界闭合时的利底亚星穹晶钟收官和弦（3.2s）。 */
   static PcmClip bakeHorizonSeal() {
      int totalSamples = (int)(SAMPLE_RATE * 3.2F);
      float[] buf = new float[totalSamples];
      // C2 沉稳视界锁定低频 + C5/G5/B5/D6/F#6 清冽太空晶钟泛音
      double[] freqs = new double[]{65.41, 261.63, 523.25, 783.99, 987.77, 1174.66, 1479.98};
      float[] amps = new float[]{0.36F, 0.22F, 0.24F, 0.18F, 0.12F, 0.09F, 0.06F};
      float[] decays = new float[]{1.85F, 1.15F, 0.92F, 1.08F, 1.28F, 1.55F, 1.85F};
      float[] delays = new float[]{0.00F, 0.00F, 0.02F, 0.055F, 0.095F, 0.14F, 0.18F};

      for (int i = 0; i < totalSamples; i++) {
         float t = i / SAMPLE_RATE;
         float tailOut = 1.0F - smoothstep(2.75F, 3.20F, t);
         double sum = 0.0;
         for (int k = 0; k < freqs.length; k++) {
            float lt = t - delays[k];
            if (lt <= 0.0F) {
               continue;
            }
            float atk = smoothstep(0.0F, 0.008F, lt);
            float env = atk * (float)Math.exp(-lt * decays[k]);
            double vib = 1.0 + 0.0018 * Math.sin(2.0 * Math.PI * (3.5 + k * 0.4) * lt);
            sum += Math.sin(2.0 * Math.PI * freqs[k] * vib * lt) * amps[k] * env;
            if (k >= 2) {
               // 清脆玻璃钟 2.756× 泛音瞬态
               sum += Math.sin(2.0 * Math.PI * freqs[k] * 2.756 * lt) * amps[k] * 0.18F * atk * Math.exp(-lt * (decays[k] * 3.8F));
            }
         }
         buf[i] = (float)Math.tanh(sum * 1.15) * tailOut;
      }
      return encodeMono16(buf, 0.80F);
   }

   /**
    * 5. Step 8.2 SA 导演过场专属三幕电影交响 PCM 音轨（支持实战原速与慢赏双规格参数化合成）。
    */
   static float[] synthesizeCutsceneScoreSamples(float activeSec, float tailSec) {
      float safeActive = Math.max(0.9F, activeSec);
      float safeTail = Math.max(0.12F, tailSec);
      float totalSec = safeActive + safeTail;
      int totalSamples = Math.max(2048, (int)(SAMPLE_RATE * totalSec));
      float[] buf = new float[totalSamples];

      long rng = 0x3C6EF372FE94F82BL;
      // S1 风切滤波状态
      float s1BpLow = 0.0F;
      float s1BpBand = 0.0F;
      float s1Lp = 0.0F;
      double phS1Sub = 0.0;
      double phS1Charge = 0.0;

      // S2 超光速深空共鸣与星流滤波状态
      double phS2Snap = 0.0;
      double[] phS2Chord = new double[5];
      double[] s2BaseFreqs = new double[]{55.0, 82.5, 110.0, 165.0, 247.5};
      float s2BpLow = 0.0F;
      float s2BpBand = 0.0F;

      // S3 黑洞苏醒重锤号角、刻度环锁扣与喷流俯冲啸叫状态
      double[] phS3Brass = new double[4];
      double[] s3BrassFreqs = new double[]{36.71, 55.00, 73.42, 110.00};
      double phS3Dive = 0.0;
      float s3JetLow = 0.0F;
      float s3JetBand = 0.0F;
      float s3JetLp = 0.0F;

      double[] s1BellFreqs = new double[]{220.0, 329.63, 493.88, 622.25, 880.0};
      double[] s3LockFreqs = new double[]{987.77, 1318.51, 1760.00};

      for (int i = 0; i < totalSamples; i++) {
         float t = i / SAMPLE_RATE;
         float u = t / safeActive;
         float white = nextWhiteNoise(rng = advanceRng(rng));

         float sample = 0.0F;

         // S1 [0.000 .. 0.345]：破云风切低通收敛 → 高轨晶钟 → 曲率拉弓
         if (u < 0.36F) {
            float s1 = Mth.clamp(u / 0.333333F, 0.0F, 1.0F);
            float actEnv = smoothstep(0.0F, 0.03F, s1) * (1.0F - smoothstep(0.95F, 1.04F, u / 0.333333F));

            float windDrop = 1.0F - smoothstep(0.18F, 0.68F, s1);
            float windCut = 110.0F + 2240.0F * windDrop * windDrop;
            float wf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * windCut / SAMPLE_RATE));
            s1BpLow += wf * s1BpBand;
            float whp = white - s1BpLow - 0.52F * s1BpBand;
            s1BpBand += wf * whp;
            s1Lp += 0.024F * (white - s1Lp);
            float windAmp = smoothstep(0.0F, 0.08F, s1) * (1.0F - smoothstep(0.32F, 0.72F, s1));
            float windSig = (s1BpBand * 0.44F + s1Lp * 0.48F) * windAmp;

            double subFreq = 48.0 + 24.0 * s1;
            phS1Sub += (2.0 * Math.PI * subFreq) / SAMPLE_RATE;
            float subSig = (float)Math.sin(phS1Sub) * 0.32F * (1.0F - smoothstep(0.55F, 0.92F, s1));

            float bellEnv = smoothstep(0.30F, 0.52F, s1) * (1.0F - smoothstep(0.84F, 1.0F, s1));
            float bellSum = 0.0F;
            if (bellEnv > 0.001F) {
               float bt = Math.max(0.0F, t - safeActive * 0.10F);
               for (int k = 0; k < s1BellFreqs.length; k++) {
                  float bDecay = (float)Math.exp(-bt * (0.9 + k * 0.25));
                  bellSum += (float)Math.sin(2.0 * Math.PI * s1BellFreqs[k] * bt) * (0.12F / (1.0F + k * 0.35F)) * (0.45F + 0.55F * bDecay);
               }
            }

            float chU = smoothstep(0.70F, 1.0F, s1);
            double chFreq = 62.0 + 133.0 * chU * chU;
            phS1Charge += (2.0 * Math.PI * chFreq) / SAMPLE_RATE;
            float chSig = ((float)Math.sin(phS1Charge) * 0.65F + (float)Math.sin(phS1Charge * 2.005) * 0.35F)
               * (chU * chU) * 0.46F;

            sample += (windSig * 0.92F + subSig + bellSum * bellEnv * 0.85F + chSig) * actEnv;
         }

         // S2 [0.333 .. 0.680]：黄金真空静谧呼吸 → 切伦科夫点火 → 超光速深空共鸣 → 引力急刹
         if (u >= 0.330F && u < 0.700F) {
            float s2 = Mth.clamp((u - 0.333333F) / 0.333333F, 0.0F, 1.0F);
            float snapT = Math.max(0.0F, (s2 - 0.055F) * (safeActive * 0.333333F));
            float snapSig = 0.0F;
            if (s2 >= 0.055F && snapT < 0.35F) {
               double snapF = 240.0 + 1680.0 * Math.exp(-snapT * 32.0);
               phS2Snap += (2.0 * Math.PI * snapF) / SAMPLE_RATE;
               float snapAtk = smoothstep(0.0F, 0.003F, snapT);
               snapSig = ((float)Math.sin(phS2Snap) * 0.62F + (float)Math.sin(phS2Snap * 0.25) * 0.58F)
                  * snapAtk * (float)Math.exp(-snapT * 14.0) * 0.85F;
            }

            float warpEnv = smoothstep(0.07F, 0.20F, s2) * (1.0F - smoothstep(0.92F, 1.02F, (u - 0.333333F) / 0.333333F));
            float brakeDrop = smoothstep(0.82F, 1.0F, s2);
            double pitchMul = (1.0 + 0.28 * s2) * (1.0 - 0.36 * brakeDrop * brakeDrop);
            float chordSum = 0.0F;
            for (int k = 0; k < s2BaseFreqs.length; k++) {
               phS2Chord[k] += (2.0 * Math.PI * s2BaseFreqs[k] * pitchMul * (1.0 + 0.004 * k)) / SAMPLE_RATE;
               float amp = (k == 0) ? 0.30F : ((k == 1) ? 0.22F : (0.14F / (float)k));
               float pulse = 0.78F + 0.22F * (float)Math.sin(t * (7.0 + k * 2.3));
               chordSum += (float)Math.sin(phS2Chord[k]) * amp * pulse;
            }

            float starCut = (920.0F + 2150.0F * (float)Math.sin(s2 * Math.PI)) * (1.0F - 0.65F * brakeDrop);
            float sf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * Math.max(180.0F, starCut) / SAMPLE_RATE));
            s2BpLow += sf * s2BpBand;
            float shp = white - s2BpLow - 0.32F * s2BpBand;
            s2BpBand += sf * shp;

            float vacHum = (float)Math.sin(2.0 * Math.PI * 41.2 * t) * 0.14F * smoothstep(0.0F, 0.04F, s2) * (1.0F - brakeDrop * 0.5F);

            sample += snapSig + vacHum + (chordSum * 0.92F + s2BpBand * 0.26F) * warpEnv;
         }

         // S3 [0.655 .. 1.000 + tail]：黑洞苏醒深渊号角 + 刻度环锁扣 → 沿双极喷流俯冲引力啸叫
         if (u >= 0.650F) {
            float s3Raw = (u - 0.666667F) / 0.333333F;
            float s3 = Mth.clamp(s3Raw, 0.0F, 1.0F);
            float tailFade = (t <= safeActive) ? 1.0F : (1.0F - smoothstep(safeActive, totalSec, t));

            float hornEnv = smoothstep(0.650F, 0.705F, u) * (0.65F + 0.35F * (1.0F - s3 * 0.35F));
            float hornSum = 0.0F;
            for (int k = 0; k < s3BrassFreqs.length; k++) {
               double f = s3BrassFreqs[k] * (1.0 - 0.08 * s3 * s3);
               phS3Brass[k] += (2.0 * Math.PI * f) / SAMPLE_RATE;
               float w = (k == 0) ? 0.42F : ((k == 1) ? 0.32F : ((k == 2) ? 0.20F : 0.11F));
               hornSum += (float)Math.sin(phS3Brass[k]) * w;
            }
            float hornSat = (float)Math.tanh(hornSum * 1.45F) * hornEnv * 0.85F;

            float lockSum = 0.0F;
            float s3Sec = safeActive * 0.333333F;
            for (int k = 0; k < s3LockFreqs.length; k++) {
               float lt = (s3Raw - (0.05F + k * 0.095F)) * s3Sec;
               if (lt > 0.0F && lt < 0.45F) {
                  float lAtk = smoothstep(0.0F, 0.003F, lt);
                  float lDec = (float)Math.exp(-lt * (11.0 + k * 2.5));
                  lockSum += ((float)Math.sin(2.0 * Math.PI * s3LockFreqs[k] * lt)
                     + 0.35F * (float)Math.sin(2.0 * Math.PI * s3LockFreqs[k] * 2.414 * lt))
                     * lAtk * lDec * 0.22F;
               }
            }

            float diveEnv = smoothstep(0.24F, 0.88F, s3);
            double diveFreq = 44.0 + 112.0 * Math.pow(1.0 - s3, 1.55);
            phS3Dive += (2.0 * Math.PI * diveFreq) / SAMPLE_RATE;
            float diveTone = (float)Math.sin(phS3Dive) * diveEnv * 0.46F;

            float jetCut = 200.0F + 1550.0F * (diveEnv * diveEnv);
            float jf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * jetCut / SAMPLE_RATE));
            s3JetLow += jf * s3JetBand;
            float jhp = white - s3JetLow - 0.45F * s3JetBand;
            s3JetBand += jf * jhp;
            s3JetLp += 0.018F * (white - s3JetLp);
            float jetNoise = (s3JetBand * 0.50F + s3JetLp * 0.42F) * (0.20F + 0.80F * diveEnv);

            sample += (hornSat + lockSum + diveTone + jetNoise * 0.82F) * tailFade;
         }

         float masterIn = smoothstep(0.0F, 0.012F, t);
         float masterOut = 1.0F - smoothstep(totalSec - 0.025F, totalSec, t);
         buf[i] = (float)Math.tanh(sample * 1.18F) * masterIn * masterOut;
      }
      return buf;
   }

   static PcmClip bakeCutsceneScore(float activeSec, float tailSec) {
      return encodeMono16(synthesizeCutsceneScoreSamples(activeSec, tailSec), 0.86F);
   }

   static float smoothstep(float edge0, float edge1, float x) {
      float t = Mth.clamp((x - edge0) / Math.max(edge1 - edge0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   private static long advanceRng(long state) {
      return state * 6364136223846793005L + 1442695040888963407L;
   }

   private static float nextWhiteNoise(long state) {
      int bits = (int)((state >>> 40) & 0xFFFFFFL);
      return (bits / 8388608.0F) - 1.0F;
   }

   private static PcmClip encodeMono16(float[] samples, float targetPeak) {
      float peak = 1.0E-5F;
      for (float s : samples) {
         float a = Math.abs(s);
         if (a > peak) {
            peak = a;
         }
      }
      float norm = targetPeak / peak;
      byte[] bytes = new byte[samples.length * 2];
      for (int i = 0; i < samples.length; i++) {
         int v = Math.max(-32767, Math.min(32767, Math.round(samples[i] * norm * 32767.0F)));
         bytes[i * 2] = (byte)(v & 0xFF);
         bytes[i * 2 + 1] = (byte)((v >> 8) & 0xFF);
      }
      return new PcmClip(bytes, MONO_16_FORMAT);
   }
}
