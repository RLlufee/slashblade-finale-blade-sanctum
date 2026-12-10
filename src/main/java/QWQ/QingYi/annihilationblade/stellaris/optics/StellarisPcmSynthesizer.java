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
    * 5. Step 9.6f SA《真空衰变·坍缩》23.0s / 28.0s 跨宇宙真空衰变 × 纯物理黑洞创生电影交响 PCM 音轨：
    * <ul>
    *   <li>Act I+II ({@code u: 0.0000..0.1691})：实景冲云 → 轨道七星晶钟 → 曲率拉弓；</li>
    *   <li>Act III ({@code u: 0.1691..0.5051})：五大深空奇观巡礼（冲刺/定焦星晶呼吸）+ 尾段球形虫洞深潜低频共振与穿喉水晶相位过门；</li>
    *   <li>Act IV ({@code u: 0.5051..0.8046})：初临赤红异宇宙暖金和弦 → 深红警报心跳脉冲 → 4B 破核骤静爆裂 → 4C 泡壁吞噬与正面穿壁骤寒 →
    *       4D 2.25s 超尺度抽离失压气浪 → 3D 星系漏斗低频引力坍缩轰鸣 → 终末 0.27s 98% 吞光绝对真空死寂（彻底剔除刺耳高频尖鸣与斩击音！）；</li>
    *   <li>Act V ({@code u: 0.8046..1.0000 + tail})：0ms 地震弹级黑洞破壳瞬态重击（175Hz→24Hz + 准正规模金属共鸣环）→ 3D 引力波扫过机身低频冲击浪 →
    *       双极喷流破极马赫音爆 → C1 深渊大管风琴铜管宏鸣 → 5B 贴光子球硬切撞击 → 5C 水墨冲云回场爆破气浪。</li>
    * </ul>
    * （注：外部专业 {@code .ogg} 正式配乐替换留至主线 Step 9.8。）
    */
   static float[] synthesizeCutsceneScoreSamples(float activeSec, float tailSec) {
      float safeActive = Math.max(1.2F, activeSec);
      float safeTail = Math.max(0.15F, tailSec);
      float totalSec = safeActive + safeTail;
      int totalSamples = Math.max(2048, (int)(SAMPLE_RATE * totalSec));
      float[] buf = new float[totalSamples];

      // 精确对齐 StellarisCutsceneChoreographer (40..460t = spaceU ∈ [0,1]) 毫秒级拍点边界：
      final float U_S1_END = 0.1691F;  // spaceU = 0.090
      final float U_S2_END = 0.5051F;  // spaceU = 0.458
      final float U_SAN_END = 0.8046F; // spaceU = 0.786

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
      double phWormholeSub = 0.0;
      double phWormholeShimmer = 0.0;

      double phSanVoid = 0.0;
      double phSanWarnTone = 0.0;
      double phSanBreach = 0.0;
      double phSanStarDie = 0.0;
      double phSanWallHit = 0.0;
      double phCrunchSubA = 0.0;
      double phCrunchSubB = 0.0;
      double phCrunchPressure = 0.0;
      float sanTearLow = 0.0F;
      float sanTearBand = 0.0F;
      float pullBpLow = 0.0F;
      float pullBpBand = 0.0F;

      double phBhSeismic = 0.0;
      double phBhSubTail = 0.0;
      double[] phBhRingdown = new double[4];
      double[] bhRingFreqs = new double[]{130.81, 196.00, 277.18, 392.00}; // Kerr 视界准正规模金属泛音共鸣
      double phGwSweep = 0.0;
      float gwBpLow = 0.0F;
      float gwBpBand = 0.0F;
      double phJetBoom = 0.0;
      double[] phS3Brass = new double[5];
      double[] s3BrassFreqs = new double[]{32.70, 49.00, 65.41, 98.00, 130.81}; // C1 宏伟星际穿越管风琴铜管重锤
      double phS3Dive = 0.0;
      float s3JetLow = 0.0F;
      float s3JetBand = 0.0F;
      float s3JetLp = 0.0F;

      double[] s1BellFreqs = new double[]{220.0, 329.63, 493.88, 622.25, 880.0};
      double[] betaWarmFreqs = new double[]{110.0, 164.81, 220.0, 277.18, 329.63}; // A 大调璀璨暖金异宇宙短息和弦

      for (int i = 0; i < totalSamples; i++) {
         float t = i / SAMPLE_RATE;
         float u = t / safeActive;
         float white = nextWhiteNoise(rng = advanceRng(rng));
         float sample = 0.0F;

         // ── Act I + Act II (u: 0.0000 ~ 0.1691)：实景升维冲云 → 轨道七星晶钟 → 曲率拉弓 ──
         if (u < U_S1_END + 0.010F) {
            float s1 = Mth.clamp(u / U_S1_END, 0.0F, 1.0F);
            float actEnv = smoothstep(0.0F, 0.025F, s1) * (1.0F - smoothstep(0.94F, 1.05F, u / U_S1_END));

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
               float bt = Math.max(0.0F, t - safeActive * 0.095F);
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

         // ── Act III (u: 0.1691 ~ 0.5051)：五大深空奇观巡礼 (0.00..0.825) + 尾段球形虫洞深潜穿喉 (0.825..1.000) ──
         if (u >= U_S1_END - 0.004F && u < U_S2_END + 0.007F) {
            float s2Span = U_S2_END - U_S1_END;
            float s2 = Mth.clamp((u - U_S1_END) / s2Span, 0.0F, 1.0F);
            float s2Dur = safeActive * s2Span;
            float snapT = Math.max(0.0F, (s2 - 0.004F) * s2Dur);
            float snapSig = 0.0F;
            if (s2 >= 0.004F && snapT < 0.32F) {
               double snapF = 220.0 + 1720.0 * Math.exp(-snapT * 30.0);
               phS2Snap += (2.0 * Math.PI * snapF) / SAMPLE_RATE;
               float snapAtk = smoothstep(0.0F, 0.0025F, snapT);
               snapSig = ((float)Math.sin(phS2Snap) * 0.60F + (float)Math.sin(phS2Snap * 0.25) * 0.56F)
                  * snapAtk * (float)Math.exp(-snapT * 13.0) * 0.78F;
            }

            // 5 站巡礼（每站严格占 0.165，精确锁步 StellarisCutsceneSpaceChoreographer.S2_STATION_SPAN = 0.165F）
            float sprintAmp = 1.0F;
            float stationChime = 0.0F;
            float wormholeProg = smoothstep(0.825F, 1.000F, s2);
            if (s2 < 0.825F) {
               int stIdx = Math.min(4, (int)(s2 / 0.165F));
               float stU = (s2 - stIdx * 0.165F) / 0.165F;
               float focusEnv = smoothstep(0.10F, 0.20F, stU) * (1.0F - smoothstep(0.80F, 0.90F, stU));
               sprintAmp = 1.0F - 0.78F * focusEnv;
               float ct = (stU - 0.13F) * (s2Dur * 0.165F);
               if (ct > 0.0F && ct < 0.65F) {
                  double chimeBase = s1BellFreqs[stIdx % s1BellFreqs.length] * 1.5;
                  float cEnv = smoothstep(0.0F, 0.006F, ct) * (float)Math.exp(-ct * 4.8);
                  stationChime = ((float)Math.sin(2.0 * Math.PI * chimeBase * ct) * 0.58F
                     + (float)Math.sin(2.0 * Math.PI * chimeBase * 1.498 * ct) * 0.28F) * cEnv * 0.28F;
               }
            } else {
               sprintAmp = 0.22F + 0.70F * smoothstep(0.68F, 0.96F, wormholeProg);
            }

            float warpEnv = smoothstep(0.012F, 0.055F, s2) * (1.0F - smoothstep(0.95F, 1.02F, (u - U_S1_END) / s2Span));
            double pitchMul = (1.0 + 0.10 * s2 + 0.08 * sprintAmp) * (1.0 - 0.18 * wormholeProg);
            float chordSum = 0.0F;
            for (int k = 0; k < s2BaseFreqs.length; k++) {
               phS2Chord[k] += (2.0 * Math.PI * s2BaseFreqs[k] * pitchMul * (1.0 + 0.003 * k)) / SAMPLE_RATE;
               float amp = (k == 0) ? 0.26F : ((k == 1) ? 0.19F : (0.12F / (float)k));
               float pulse = 0.84F + 0.16F * (float)Math.sin(t * (3.2 + k * 1.1));
               chordSum += (float)Math.sin(phS2Chord[k]) * amp * pulse;
            }

            // 尾段虫洞显现→深潜共振→扎穿喉道跨宇宙水晶相位过门
            float wormholeSig = 0.0F;
            if (wormholeProg > 0.005F) {
               double whSubF = 58.0 - 20.0 * wormholeProg + 14.0 * wormholeProg * wormholeProg;
               phWormholeSub += (2.0 * Math.PI * whSubF) / SAMPLE_RATE;
               float whDrone = ((float)Math.sin(phWormholeSub) * 0.55F + (float)Math.sin(phWormholeSub * 1.5) * 0.24F)
                  * smoothstep(0.0F, 0.30F, wormholeProg) * 0.52F;
               float throatBurst = smoothstep(0.66F, 0.95F, wormholeProg);
               double whShimF = 293.66 + 440.0 * throatBurst * throatBurst;
               phWormholeShimmer += (2.0 * Math.PI * whShimF) / SAMPLE_RATE;
               float whShimmer = ((float)Math.sin(phWormholeShimmer) * 0.55F + (float)Math.sin(phWormholeShimmer * 1.498) * 0.32F)
                  * throatBurst * (1.0F - smoothstep(0.94F, 1.0F, wormholeProg) * 0.45F) * 0.34F;
               wormholeSig = whDrone + whShimmer;
            }

            float starCut = (520.0F + 2050.0F * sprintAmp) * (1.0F - 0.38F * wormholeProg);
            float sf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * Math.max(160.0F, starCut) / SAMPLE_RATE));
            s2BpLow += sf * s2BpBand;
            float shp = white - s2BpLow - 0.30F * s2BpBand;
            s2BpBand += sf * shp;
            sample += snapSig + (chordSum * (0.74F + 0.14F * sprintAmp) + s2BpBand * (0.06F + 0.20F * sprintAmp)
               + stationChime + wormholeSig) * warpEnv;
         }

         // ── Act IV (Step 9.6f, u: 0.5051 ~ 0.8046)：赤红异宇宙 → 警报心跳 → 4B 破核 → 4C 活吞穿壁 → 4D 3D 星系漏斗塌陷 + 98% 绝对吞光真空死寂！ ──
         if (u >= U_S2_END - 0.005F && u < U_SAN_END + 0.002F) {
            float sanSpan = U_SAN_END - U_S2_END;
            float sanRaw = (u - U_S2_END) / sanSpan;
            float san = Mth.clamp(sanRaw, 0.0F, 1.0F);
            float sanDur = safeActive * sanSpan;
            float crunchU = Mth.clamp((san - 0.670F) / 0.330F, 0.0F, 1.0F);
            // 在 u = U_SAN_END (s3 = 0.000) 瞬间干脆利落截断，绝不拖泥带水污染 0ms 地震弹破壳冲击！
            float sanEnv = smoothstep(0.0F, 0.022F, san) * (1.0F - smoothstep(0.996F, 1.003F, sanRaw));

            // 1) 4B 破核前微静 (0.315..0.338) + 4C 穿壁骤寒 (0.598..0.672) + 4D 终末 0.27s 98% 绝对吞光真空死寂 (crunchU: 0.88..1.00)
            float preBreachDip = smoothstep(0.312F, 0.328F, san) * (1.0F - smoothstep(0.336F, 0.346F, san));
            float insideColdDip = smoothstep(0.596F, 0.620F, san) * (1.0F - smoothstep(0.665F, 0.688F, san));
            float horizonDropCut = smoothstep(0.868F, 0.902F, crunchU); // 骤降至 2% 真空死寂，蓄积极致窒息反差！
            float silenceGain = (1.0F - 0.58F * preBreachDip) * (1.0F - 0.36F * insideColdDip) * (1.0F - 0.98F * horizonDropCut);

            // 2) Shot 4A (0.00..0.24)：初临赤红异宇宙恒星系的恢弘温暖短息和弦
            float betaWarmEnv = smoothstep(0.0F, 0.045F, san) * (1.0F - smoothstep(0.12F, 0.24F, san));
            float betaWarm = 0.0F;
            if (betaWarmEnv > 0.002F) {
               float bt = san * sanDur;
               for (int k = 0; k < betaWarmFreqs.length; k++) {
                  betaWarm += (float)Math.sin(2.0 * Math.PI * betaWarmFreqs[k] * bt) * (0.14F / (1.0F + k * 0.25F));
               }
               betaWarm *= betaWarmEnv * 0.82F;
            }

            // 3) 中央极黑猩红高危警报窗口 (0.077..0.336)：低频心脏双拍脉冲 + 临界微鸣
            float warnEnv = smoothstep(0.077F, 0.107F, san) * (1.0F - smoothstep(0.313F, 0.336F, san));
            float warnSig = 0.0F;
            if (warnEnv > 0.002F) {
               float wt = (san - 0.077F) * sanDur;
               float wU = Mth.clamp((san - 0.077F) / 0.259F, 0.0F, 1.0F);
               float beatRate = 2.2F + 1.5F * wU;
               float beatPhase = (wt * beatRate) % 1.0F;
               float thump1 = (float)Math.exp(-beatPhase * 18.0) * (float)Math.sin(2.0 * Math.PI * (52.0 - 14.0 * beatPhase) * beatPhase);
               float b2 = Math.max(0.0F, beatPhase - 0.24F);
               float thump2 = (beatPhase > 0.24F)
                  ? (float)Math.exp(-b2 * 22.0) * (float)Math.sin(2.0 * Math.PI * (46.0 - 12.0 * b2) * b2) * 0.68F
                  : 0.0F;
               double warnF = 620.0 + 260.0 * wU * wU;
               phSanWarnTone += (2.0 * Math.PI * warnF) / SAMPLE_RATE;
               float ping = (float)Math.sin(phSanWarnTone) * (0.045F + 0.055F * wU)
                  * (float)Math.exp(-beatPhase * 9.5);
               warnSig = ((thump1 + thump2) * 0.56F + ping) * warnEnv;
            }

            // 4) Shot 4B 破核「日食钻戒」爆裂瞬态 (san = 0.340)
            float breachSig = 0.0F;
            float brT = (san - 0.340F) * sanDur;
            if (brT > 0.0F && brT < 0.55F) {
               double brF = 38.0 + 320.0 * Math.exp(-brT * 24.0);
               phSanBreach += (2.0 * Math.PI * brF) / SAMPLE_RATE;
               float brAtk = smoothstep(0.0F, 0.002F, brT);
               float brSub = (float)Math.sin(phSanBreach) * (float)Math.exp(-brT * 5.2) * 0.82F;
               float brCrack = white * (float)Math.exp(-brT * 22.0) * 0.42F;
               breachSig = (brSub + brCrack) * brAtk;
            }

            // 4B) Shot 4C 红巨星被吞熄灭深沉次低频坍落 (san = 0.502) + 泡壁正面撞穿相机晶体破壁 (san = 0.594)！
            float starDieSig = 0.0F;
            float sdT = (san - 0.502F) * sanDur;
            if (sdT > 0.0F && sdT < 0.65F) {
               double sdF = 28.0 + 96.0 * Math.exp(-sdT * 4.8);
               phSanStarDie += (2.0 * Math.PI * sdF) / SAMPLE_RATE;
               starDieSig = (float)Math.sin(phSanStarDie) * smoothstep(0.0F, 0.015F, sdT) * (float)Math.exp(-sdT * 3.8) * 0.62F;
            }

            float wallHitSig = 0.0F;
            float whT = (san - 0.594F) * sanDur;
            if (whT > 0.0F && whT < 0.72F) {
               double whF = 44.0 + 480.0 * Math.exp(-whT * 28.0);
               phSanWallHit += (2.0 * Math.PI * whF) / SAMPLE_RATE;
               float whAtk = smoothstep(0.0F, 0.0018F, whT);
               float whPunch = (float)Math.sin(phSanWallHit) * (float)Math.exp(-whT * 6.8) * 0.88F;
               float whCrystal = ((float)Math.sin(2.0 * Math.PI * 1480.0 * whT) * 0.55F
                  + (float)Math.sin(2.0 * Math.PI * 2217.5 * whT) * 0.30F)
                  * (float)Math.exp(-whT * 4.2) * 0.22F;
               float whWhoosh = white * (float)Math.exp(-whT * 18.0) * 0.48F;
               wallHitSig = (whPunch + whCrystal + whWhoosh) * whAtk;
            }

            // 5) Shot 4C (0.34..0.67)：真真空泡吞噬星体撕裂混响 + 极夜深渊低频
            float bubbleEnv = smoothstep(0.340F, 0.400F, san) * (1.0F - smoothstep(0.670F, 0.760F, san));
            double voidF = 36.71 * (1.0 + 0.12 * bubbleEnv - 0.14 * insideColdDip);
            phSanVoid += (2.0 * Math.PI * voidF) / SAMPLE_RATE;
            float voidDrone = ((float)Math.sin(phSanVoid) * 0.50F + (float)Math.sin(phSanVoid * 1.498) * 0.22F
               + (float)Math.sin(phSanVoid * 2.828) * 0.11F) * bubbleEnv * silenceGain;

            float tearCut = 320.0F + 1480.0F * smoothstep(0.35F, 0.60F, san) * (1.0F - 0.68F * insideColdDip);
            float tf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * Math.max(120.0F, tearCut) / SAMPLE_RATE));
            sanTearLow += tf * sanTearBand;
            float thp = white - sanTearLow - 0.36F * sanTearBand;
            sanTearBand += tf * thp;
            float tearSig = sanTearBand * 0.26F * bubbleEnv * silenceGain;

            // 6) Step 9.6f Shot 4D (san: 0.670..1.000, 2.25s)：纯硬核科幻星系漏斗坍缩音景（彻底删除刺耳高频尖鸣与斩击音！）
            float crunchSig = 0.0F;
            if (san >= 0.665F) {
               // 6A) 4D-1 超尺度指数抽离失压气浪 (crunchU: 0.00..0.22)：相机疾退百万光年低扫抽空风压
               float pullWhooshEnv = smoothstep(0.00F, 0.045F, crunchU) * (1.0F - smoothstep(0.11F, 0.24F, crunchU));
               float pullCut = 1780.0F * (float)Math.pow(1.0F - Mth.clamp(crunchU / 0.24F, 0.0F, 1.0F), 1.65) + 125.0F;
               float pf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * pullCut / SAMPLE_RATE));
               pullBpLow += pf * pullBpBand;
               float php = white - pullBpLow - 0.42F * pullBpBand;
               pullBpBand += pf * php;
               float pullSig = pullBpBand * pullWhooshEnv * 0.68F;

               // 6B) 4D-2 整片赤红螺旋星系卷入 3D 重力漏斗的深沉失谐板块次低频坍缩 (48Hz → 26Hz 沉坠 + 螺旋剪切风啸)
               float funnelEnv = smoothstep(0.06F, 0.20F, crunchU) * (1.0F - horizonDropCut);
               float sinkU = smoothstep(0.14F, 0.88F, crunchU);
               double fSubA = 48.0 - 22.0 * sinkU;
               double fSubB = fSubA * 1.016 + 0.55; // 双失谐制造巨构星系旋转拍频压迫感
               phCrunchSubA += (2.0 * Math.PI * fSubA) / SAMPLE_RATE;
               phCrunchSubB += (2.0 * Math.PI * fSubB) / SAMPLE_RATE;
               float funnelSub = ((float)Math.sin(phCrunchSubA) * 0.58F + (float)Math.sin(phCrunchSubB) * 0.42F
                  + (float)Math.sin(phCrunchSubA * 1.502) * 0.24F + (float)Math.sin(phCrunchSubA * 2.0) * 0.16F)
                  * (0.65F + 0.55F * sinkU) * funnelEnv;
               // 螺旋潮汐剪切气流（从 680Hz 压低到 150Hz 的低闷重力吞噬咆哮，严禁任何高频尖叫！）
               float shearCut = 150.0F + 540.0F * (1.0F - sinkU * 0.78F);
               float shf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * shearCut / SAMPLE_RATE));
               sanTearLow += shf * sanTearBand;
               float shhp = white - sanTearLow - 0.48F * sanTearBand;
               sanTearBand += shf * shhp;
               float funnelShear = sanTearBand * (0.24F + 0.34F * sinkU) * funnelEnv;

               // 6C) 4D-3 吞光视界死寂压迫底噪 (crunchU: 0.88..1.00, ~0.27s)：98% 绝对真空静默，仅留 28Hz 极微弱胸腔重力压迫！
               phCrunchPressure += (2.0 * Math.PI * 28.0) / SAMPLE_RATE;
               float hushFloor = (float)Math.sin(phCrunchPressure) * horizonDropCut * 0.028F;

               crunchSig = pullSig * (1.0F - horizonDropCut) + funnelSub * 0.82F + funnelShear + hushFloor;
            }

            sample += (betaWarm + warnSig + breachSig + starDieSig + wallHitSig + voidDrone * 0.86F + tearSig + crunchSig) * sanEnv;
         }

         // ── Act V (Step 9.6f, u: 0.8046 ~ 1.0000 + tail)：0ms 地震弹破壳重击 → 引力波冲击 → 喷流音爆 → C1 深渊铜管 → 5B 硬切 → 5C 回场！ ──
         if (u >= U_SAN_END) {
            float s3Span = 1.0F - U_SAN_END;
            float s3Raw = (u - U_SAN_END) / s3Span;
            float s3 = Mth.clamp(s3Raw, 0.0F, 1.0F);
            float s3Dur = safeActive * s3Span;
            float s3T = s3Raw * s3Dur; // 精确以 0.000s 起算的 Act V 物理时刻！
            float tailFade = (t <= safeActive) ? 1.0F : (1.0F - smoothstep(safeActive, totalSec, t));

            // 1) 0ms 地震弹级黑洞破壳瞬态重击（打破 0.27s 绝对真空死寂：175Hz→24Hz 次低频暴坠 + Kerr 准正规模金属共鸣环！）
            float seismicSig = 0.0F;
            if (s3T < 2.20F) {
               float sAtk = smoothstep(0.0F, 0.0022F, s3T);
               double punchF = 34.0 + 141.0 * Math.exp(-s3T * 20.0);
               phBhSeismic += (2.0 * Math.PI * punchF) / SAMPLE_RATE;
               float punch = (float)Math.sin(phBhSeismic) * (float)Math.exp(-s3T * 9.2) * 1.15F;

               double subTailF = 24.0 + 58.0 * Math.exp(-s3T * 2.1);
               phBhSubTail += (2.0 * Math.PI * subTailF) / SAMPLE_RATE;
               float subTail = ((float)Math.sin(phBhSubTail) * 0.72F + (float)Math.sin(phBhSubTail * 2.0) * 0.28F)
                  * smoothstep(0.008F, 0.045F, s3T) * (float)Math.exp(-s3T * 1.15) * 0.86F;

               // Kerr 准正规模红移金属共振泛音（宇宙地震弹标志性回响）
               float ringSum = 0.0F;
               double redShift = 1.0 - 0.16 * (1.0 - Math.exp(-s3T * 1.15));
               for (int k = 0; k < bhRingFreqs.length; k++) {
                  phBhRingdown[k] += (2.0 * Math.PI * bhRingFreqs[k] * redShift) / SAMPLE_RATE;
                  float decay = (float)Math.exp(-s3T * (1.35 + k * 0.36));
                  ringSum += (float)Math.sin(phBhRingdown[k]) * decay * (0.16F / (1.0F + k * 0.45F));
               }
               float transientCrack = white * (float)Math.exp(-s3T * 36.0) * 0.34F;
               seismicSig = (punch + subTail + ringSum * 0.85F + transientCrack) * sAtk;
            }

            // 2) 3D 透明引力波时空激波环扫过相机机身冲击浪 (s3 = 0.040, +0.18s)
            float gwWaveSig = 0.0F;
            float gwT = (s3Raw - 0.038F) * s3Dur;
            if (gwT > 0.0F && gwT < 0.85F) {
               double gwF = 36.0 + 130.0 * Math.exp(-gwT * 7.5);
               phGwSweep += (2.0 * Math.PI * gwF) / SAMPLE_RATE;
               float gwAtk = smoothstep(0.0F, 0.012F, gwT);
               float gwCut = (float)(180.0 + 1950.0 * Math.exp(-gwT * 3.8));
               float gf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * gwCut / SAMPLE_RATE));
               gwBpLow += gf * gwBpBand;
               float ghp = white - gwBpLow - 0.44F * gwBpBand;
               gwBpBand += gf * ghp;
               gwWaveSig = ((float)Math.sin(phGwSweep) * 0.56F + gwBpBand * 0.48F)
                  * gwAtk * (float)Math.exp(-gwT * 3.2) * 0.72F;
            }

            // 3) Blandford–Znajek 双极相对论喷流破极马赫音爆 (s3 = 0.135, bhBirthProg ≈ 0.31)
            float jetBreakoutSig = 0.0F;
            float jbT = (s3Raw - 0.132F) * s3Dur;
            if (jbT > 0.0F && jbT < 0.78F) {
               double jbF = 62.0 + 380.0 * Math.exp(-jbT * 18.0);
               phJetBoom += (2.0 * Math.PI * jbF) / SAMPLE_RATE;
               float jbAtk = smoothstep(0.0F, 0.003F, jbT);
               float jbCrack = white * (float)Math.exp(-jbT * 18.0) * 0.44F;
               jetBreakoutSig = ((float)Math.sin(phJetBoom) * 0.64F + (float)Math.sin(phJetBoom * 2.5) * 0.22F + jbCrack)
                  * jbAtk * (float)Math.exp(-jbT * 4.8) * 0.76F;
            }

            // 4) 宏伟卡冈图雅 C1 深渊管风琴铜管重锤（紧接 0ms 地震弹后 0.12s 轰然铺开！）
            float hornEnv = smoothstep(0.015F, 0.105F, s3) * (0.80F + 0.20F * (1.0F - s3 * 0.25F));
            float hornSum = 0.0F;
            for (int k = 0; k < s3BrassFreqs.length; k++) {
               double f = s3BrassFreqs[k] * (1.0 - 0.055 * s3 * s3);
               phS3Brass[k] += (2.0 * Math.PI * f) / SAMPLE_RATE;
               float w = (k == 0) ? 0.42F : ((k == 1) ? 0.32F : ((k == 2) ? 0.22F : ((k == 3) ? 0.12F : 0.08F)));
               hornSum += (float)Math.sin(phS3Brass[k]) * w;
            }
            float hornSat = (float)Math.tanh(hornSum * 1.65F) * hornEnv * 0.90F;

            // 5) Shot 5B 贴光子球硬切拍点低频撞击 (精确对齐 s3 = 0.595)
            float cut5bT = (s3Raw - 0.595F) * s3Dur;
            float cut5bBoom = 0.0F;
            if (cut5bT > 0.0F && cut5bT < 0.36F) {
               cut5bBoom = (float)Math.sin(2.0 * Math.PI * (54.0 + 190.0 * Math.exp(-cut5bT * 24.0)) * cut5bT)
                  * smoothstep(0.0F, 0.002F, cut5bT) * (float)Math.exp(-cut5bT * 10.5) * 0.72F;
            }

            float diveEnv = smoothstep(0.55F, 0.94F, s3);
            double diveFreq = 40.0 + 132.0 * Math.pow(1.0 - s3, 1.45);
            phS3Dive += (2.0 * Math.PI * diveFreq) / SAMPLE_RATE;
            float diveTone = (float)Math.sin(phS3Dive) * diveEnv * 0.46F;

            // 6) 尾段 5C 水墨冲云回场爆破气浪 (精确对齐 s3 >= 0.89)
            float inkWhoosh = smoothstep(0.885F, 0.990F, s3);
            float jetCut = 220.0F + 2050.0F * (diveEnv * diveEnv + inkWhoosh * 0.72F);
            float jf = Math.min(0.45F, 2.0F * (float)Math.sin(Math.PI * Math.min(4800.0F, jetCut) / SAMPLE_RATE));
            s3JetLow += jf * s3JetBand;
            float jhp = white - s3JetLow - 0.42F * s3JetBand;
            s3JetBand += jf * jhp;
            s3JetLp += 0.018F * (white - s3JetLp);
            float jetNoise = (s3JetBand * 0.54F + s3JetLp * 0.44F) * (0.18F + 0.86F * diveEnv + 0.52F * inkWhoosh);

            sample += (seismicSig + gwWaveSig + jetBreakoutSig + hornSat + cut5bBoom + diveTone + jetNoise * 0.82F) * tailFade;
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
