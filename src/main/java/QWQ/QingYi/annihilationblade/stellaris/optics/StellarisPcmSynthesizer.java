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
    * 5. Step 10.0 SA 12.0s / 16.0s 终极五幕硬切电影交响 PCM 音轨（含机械锁环、0.38s 真空内爆死寂、冲击帧瞬态斩音与卡冈图雅低音重锤）。
    */
   static float[] synthesizeCutsceneScoreSamples(float activeSec, float tailSec) {
      float safeActive = Math.max(1.2F, activeSec);
      float safeTail = Math.max(0.15F, tailSec);
      float totalSec = safeActive + safeTail;
      int totalSamples = Math.max(2048, (int)(SAMPLE_RATE * totalSec));
      float[] buf = new float[totalSamples];

      long rng = 0x3C6EF372FE94F82BL;
      float s1BpLow = 0.0F;
      float s1BpBand = 0.0F;
      float s1Lp = 0.0F;
      double phS1Sub = 0.0;
      double phS1Charge = 0.0;

      double phS2Snap = 0.0;
      double[] phS2Chord = new double[5];
      double[] s2BaseFreqs = new double[]{55.0, 82.5, 110.0, 165.0, 247.5};
      float s2BpLow = 0.0F;
      float s2BpBand = 0.0F;

      double phSanPulse = 0.0;
      double phSanRiser = 0.0;
      double phSlash = 0.0;

      double[] phS3Brass = new double[4];
      double[] s3BrassFreqs = new double[]{32.70, 49.00, 65.41, 98.00}; // C1 宏伟深渊管风琴铜管重锤
      double phS3Dive = 0.0;
      float s3JetLow = 0.0F;
      float s3JetBand = 0.0F;
      float s3JetLp = 0.0F;

      double[] s1BellFreqs = new double[]{220.0, 329.63, 493.88, 622.25, 880.0};
      double[] sanClankFreqs = new double[]{148.0, 392.0, 830.6, 1480.0};

      for (int i = 0; i < totalSamples; i++) {
         float t = i / SAMPLE_RATE;
         float u = t / safeActive;
         float white = nextWhiteNoise(rng = advanceRng(rng));
         float sample = 0.0F;

         // ── Act I + Act II (u: 0.000 ~ 0.230)：实景升维冲云 → 轨道七星晶钟 → 曲率拉弓 ──
         if (u < 0.240F) {
            float s1 = Mth.clamp(u / 0.226F, 0.0F, 1.0F);
            float actEnv = smoothstep(0.0F, 0.025F, s1) * (1.0F - smoothstep(0.94F, 1.05F, u / 0.226F));

            float windDrop = 1.0F - smoothstep(0.28F, 0.72F, s1);
            float windCut = 120.0F + 2180.0F * windDrop * windDrop;
            float wf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * windCut / SAMPLE_RATE));
            s1BpLow += wf * s1BpBand;
            float whp = white - s1BpLow - 0.50F * s1BpBand;
            s1BpBand += wf * whp;
            s1Lp += 0.022F * (white - s1Lp);
            float windAmp = smoothstep(0.04F, 0.16F, s1) * (1.0F - smoothstep(0.45F, 0.78F, s1));
            float windSig = (s1BpBand * 0.42F + s1Lp * 0.46F) * windAmp;

            double subFreq = 46.0 + 26.0 * s1;
            phS1Sub += (2.0 * Math.PI * subFreq) / SAMPLE_RATE;
            float subSig = (float)Math.sin(phS1Sub) * 0.32F * (1.0F - smoothstep(0.62F, 0.94F, s1));

            float bellEnv = smoothstep(0.38F, 0.56F, s1) * (1.0F - smoothstep(0.86F, 1.0F, s1));
            float bellSum = 0.0F;
            if (bellEnv > 0.001F) {
               float bt = Math.max(0.0F, t - safeActive * 0.13F);
               for (int k = 0; k < s1BellFreqs.length; k++) {
                  float bDecay = (float)Math.exp(-bt * (0.75 + k * 0.22));
                  bellSum += (float)Math.sin(2.0 * Math.PI * s1BellFreqs[k] * bt) * (0.11F / (1.0F + k * 0.35F)) * (0.45F + 0.55F * bDecay);
               }
            }

            float chU = smoothstep(0.72F, 1.0F, s1);
            double chFreq = 64.0 + 146.0 * chU * chU;
            phS1Charge += (2.0 * Math.PI * chFreq) / SAMPLE_RATE;
            float chSig = ((float)Math.sin(phS1Charge) * 0.65F + (float)Math.sin(phS1Charge * 2.005) * 0.35F) * (chU * chU) * 0.44F;

            sample += (windSig * 0.88F + subSig + bellSum * bellEnv * 0.84F + chSig) * actEnv;
         }

         // ── Act III (u: 0.224 ~ 0.662)：五大深空奇观巡礼（冲刺呼啸 → 骤刹定焦星晶微鸣与空灵星海和弦 → 再跃迁） ──
         if (u >= 0.220F && u < 0.672F) {
            float s2 = Mth.clamp((u - 0.224F) / 0.436F, 0.0F, 1.0F);
            float s2Dur = safeActive * 0.436F;
            float snapT = Math.max(0.0F, (s2 - 0.005F) * s2Dur);
            float snapSig = 0.0F;
            if (s2 >= 0.005F && snapT < 0.32F) {
               double snapF = 220.0 + 1720.0 * Math.exp(-snapT * 30.0);
               phS2Snap += (2.0 * Math.PI * snapF) / SAMPLE_RATE;
               float snapAtk = smoothstep(0.0F, 0.0025F, snapT);
               snapSig = ((float)Math.sin(phS2Snap) * 0.60F + (float)Math.sin(phS2Snap * 0.25) * 0.56F)
                  * snapAtk * (float)Math.exp(-snapT * 13.0) * 0.80F;
            }

            // 5 站冲刺/特写呼吸包络（每站占 0.18，0.15~0.85 为宁静特写凝视，首尾为星流呼啸与定焦清脆星晶微音！）
            float sprintAmp = 1.0F;
            float stationChime = 0.0F;
            if (s2 < 0.90F) {
               int stIdx = Math.min(4, (int)(s2 / 0.18F));
               float stU = (s2 - stIdx * 0.18F) / 0.18F;
               float focusEnv = smoothstep(0.10F, 0.20F, stU) * (1.0F - smoothstep(0.80F, 0.90F, stU));
               sprintAmp = 1.0F - 0.78F * focusEnv;
               // 每站定焦瞬间（stU = 0.14）轻奏一枚清澈利底亚星晶和音（音高随宇宙尺度层层抬升！）
               float ct = (stU - 0.13F) * (s2Dur * 0.18F);
               if (ct > 0.0F && ct < 0.65F) {
                  double chimeBase = s1BellFreqs[stIdx % s1BellFreqs.length] * 1.5;
                  float cEnv = smoothstep(0.0F, 0.006F, ct) * (float)Math.exp(-ct * 4.8);
                  stationChime = ((float)Math.sin(2.0 * Math.PI * chimeBase * ct) * 0.58F
                     + (float)Math.sin(2.0 * Math.PI * chimeBase * 1.498 * ct) * 0.28F) * cEnv * 0.28F;
               }
            }

            float warpEnv = smoothstep(0.015F, 0.06F, s2) * (1.0F - smoothstep(0.94F, 1.02F, (u - 0.224F) / 0.436F));
            float brakeDrop = smoothstep(0.90F, 1.0F, s2);
            double pitchMul = (1.0 + 0.12 * s2 + 0.10 * sprintAmp) * (1.0 - 0.34 * brakeDrop * brakeDrop);
            float chordSum = 0.0F;
            for (int k = 0; k < s2BaseFreqs.length; k++) {
               phS2Chord[k] += (2.0 * Math.PI * s2BaseFreqs[k] * pitchMul * (1.0 + 0.003 * k)) / SAMPLE_RATE;
               float amp = (k == 0) ? 0.28F : ((k == 1) ? 0.20F : (0.13F / (float)k));
               float pulse = 0.84F + 0.16F * (float)Math.sin(t * (3.2 + k * 1.1));
               chordSum += (float)Math.sin(phS2Chord[k]) * amp * pulse;
            }
            float starCut = (520.0F + 2050.0F * sprintAmp) * (1.0F - 0.55F * brakeDrop);
            float sf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * Math.max(160.0F, starCut) / SAMPLE_RATE));
            s2BpLow += sf * s2BpBand;
            float shp = white - s2BpLow - 0.30F * s2BpBand;
            s2BpBand += sf * shp;
            sample += snapSig + (chordSum * (0.76F + 0.16F * sprintAmp) + s2BpBand * (0.06F + 0.22F * sprintAmp) + stationChime) * warpEnv;
         }

         // ── Act IV (u: 0.658 ~ 0.828)：浑天仪圣殿巨构低吼 + 机械锁环撞击 + 0.38s 真空吸光内爆静默 + 冲击帧斩音！ ──
         if (u >= 0.654F && u < 0.838F) {
            float san = Mth.clamp((u - 0.658F) / 0.170F, 0.0F, 1.0F);
            // 0.76 ~ 0.90 真空吸光静默深谷：全场音墙急降 84%，只剩令人窒息的极低频心悸 + 尖锐倒吸！
            float hushDip = smoothstep(0.74F, 0.80F, san) * (1.0F - smoothstep(0.895F, 0.925F, san));
            float hushGain = 1.0F - 0.84F * hushDip;

            float sanEnv = smoothstep(0.0F, 0.04F, san) * (1.0F - smoothstep(0.95F, 1.04F, (u - 0.658F) / 0.170F));
            double pulseF = 41.20 * (1.0 + 0.16 * san);
            phSanPulse += (2.0 * Math.PI * pulseF) / SAMPLE_RATE;
            float mechDrone = ((float)Math.sin(phSanPulse) * 0.48F + (float)Math.sin(phSanPulse * 1.50) * 0.22F
               + (float)Math.sin(phSanPulse * 3.01) * 0.12F) * hushGain;

            // 3 次重金属机械锁环撞击拍点（Shot 4B 切镜、64% 锁入瞬间、74% 聚焦合拢）
            float clankSum = 0.0F;
            float sanDur = safeActive * 0.170F;
            float[] clankPoints = new float[]{0.28F, 0.63F, 0.74F};
            for (int c = 0; c < clankPoints.length; c++) {
               float ct = (san - clankPoints[c]) * sanDur;
               if (ct > 0.0F && ct < 0.48F) {
                  float atk = smoothstep(0.0F, 0.002F, ct);
                  float dec = (float)Math.exp(-ct * (9.5 + c * 2.0));
                  float subThump = (float)Math.sin(2.0 * Math.PI * (68.0 - 22.0 * ct) * ct) * 0.55F * (float)Math.exp(-ct * 14.0);
                  float metal = 0.0F;
                  for (int m = 0; m < sanClankFreqs.length; m++) {
                     metal += (float)Math.sin(2.0 * Math.PI * sanClankFreqs[m] * (1.0 + c * 0.12) * ct) * (0.16F / (1.0F + m * 0.45F));
                  }
                  clankSum += (subThump + metal * (float)Math.exp(-ct * 18.0)) * atk * dec * 0.75F;
               }
            }

            // 内爆倒吸高张力尖鸣（0.76 ~ 0.90 逆向高频拉升，直指冲击帧斩爆！）
            float impU = Mth.clamp((san - 0.75F) / 0.15F, 0.0F, 1.0F);
            float riserSig = 0.0F;
            if (san >= 0.75F && san < 0.92F) {
               double rFreq = 180.0 + 1420.0 * impU * impU * impU;
               phSanRiser += (2.0 * Math.PI * rFreq) / SAMPLE_RATE;
               riserSig = (float)Math.sin(phSanRiser) * (0.06F + 0.34F * impU * impU) * (1.0F - smoothstep(0.895F, 0.915F, san));
            }

            // 12fps 动漫冲击帧斩裂瞬间瞬态（san = 0.905，极锐刀锋击穿爆鸣！）
            float slashSig = 0.0F;
            float slT = (san - 0.902F) * sanDur;
            if (slT > 0.0F && slT < 0.34F) {
               double slF = 110.0 + 2400.0 * Math.exp(-slT * 42.0);
               phSlash += (2.0 * Math.PI * slF) / SAMPLE_RATE;
               slashSig = ((float)Math.sin(phSlash) * 0.65F + white * 0.55F * (float)Math.exp(-slT * 26.0))
                  * smoothstep(0.0F, 0.0015F, slT) * (float)Math.exp(-slT * 11.0) * 1.15F;
            }

            sample += (mechDrone * 0.85F + clankSum + riserSig + slashSig) * sanEnv;
         }

         // ── Act V (u: 0.822 ~ 1.000 + tail)：卡冈图雅低音铜管重锤 BWAAAM → 光子球掠飞 → 双极喷流冲云回场！ ──
         if (u >= 0.820F) {
            float s3Raw = (u - 0.826F) / 0.174F;
            float s3 = Mth.clamp(s3Raw, 0.0F, 1.0F);
            float tailFade = (t <= safeActive) ? 1.0F : (1.0F - smoothstep(safeActive, totalSec, t));

            float hornEnv = smoothstep(0.820F, 0.840F, u) * (0.76F + 0.24F * (1.0F - s3 * 0.30F));
            float hornSum = 0.0F;
            for (int k = 0; k < s3BrassFreqs.length; k++) {
               double f = s3BrassFreqs[k] * (1.0 - 0.06 * s3 * s3);
               phS3Brass[k] += (2.0 * Math.PI * f) / SAMPLE_RATE;
               float w = (k == 0) ? 0.46F : ((k == 1) ? 0.34F : ((k == 2) ? 0.22F : 0.12F));
               hornSum += (float)Math.sin(phS3Brass[k]) * w;
            }
            float hornSat = (float)Math.tanh(hornSum * 1.65F) * hornEnv * 0.94F;

            // Shot 5B 贴光子球硬切拍点低频撞击（s3 = 0.48）
            float cut5bT = (s3Raw - 0.48F) * (safeActive * 0.174F);
            float cut5bBoom = 0.0F;
            if (cut5bT > 0.0F && cut5bT < 0.35F) {
               cut5bBoom = (float)Math.sin(2.0 * Math.PI * (58.0 + 180.0 * Math.exp(-cut5bT * 24.0)) * cut5bT)
                  * smoothstep(0.0F, 0.002F, cut5bT) * (float)Math.exp(-cut5bT * 10.5) * 0.68F;
            }

            float diveEnv = smoothstep(0.38F, 0.92F, s3);
            double diveFreq = 42.0 + 128.0 * Math.pow(1.0 - s3, 1.45);
            phS3Dive += (2.0 * Math.PI * diveFreq) / SAMPLE_RATE;
            float diveTone = (float)Math.sin(phS3Dive) * diveEnv * 0.48F;

            // 尾段水墨冲云回场爆破气浪（s3 > 0.85）
            float inkWhoosh = smoothstep(0.84F, 0.98F, s3);
            float jetCut = 220.0F + 1950.0F * (diveEnv * diveEnv + inkWhoosh * 0.65F);
            float jf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * Math.min(4800.0F, jetCut) / SAMPLE_RATE));
            s3JetLow += jf * s3JetBand;
            float jhp = white - s3JetLow - 0.42F * s3JetBand;
            s3JetBand += jf * jhp;
            s3JetLp += 0.018F * (white - s3JetLp);
            float jetNoise = (s3JetBand * 0.54F + s3JetLp * 0.44F) * (0.22F + 0.86F * diveEnv + 0.45F * inkWhoosh);

            sample += (hornSat + cut5bBoom + diveTone + jetNoise * 0.85F) * tailFade;
         }

         float masterIn = smoothstep(0.0F, 0.012F, t);
         float masterOut = 1.0F - smoothstep(totalSec - 0.028F, totalSec, t);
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
