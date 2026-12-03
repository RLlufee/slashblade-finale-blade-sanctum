package QWQ.QingYi.annihilationblade.stellaris.optics;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import com.mojang.blaze3d.audio.OggAudioStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Iterator;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.annotation.Nullable;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 星穹引擎零版权纯内存程序化 PCM 音效引擎（Step 7.5）。
 * <p>
 * 100% 原创数学信号合成 + 原版资源实时倒放，不引入任何外部商业/第三方音频文件，
 * 直接通过 Minecraft 原生 {@link SoundInstance#getStream} 通道进入 OpenAL（严格服从玩家音量滑块与游戏暂停）：
 * <ul>
 *   <li><b>{@code stellaris_vacuum_inhale}</b>：实时解码原版 {@code endportal.ogg} 逐帧倒放 + 真空抽气包络（A5b 内爆倒吸，129t 准时截断）；</li>
 *   <li><b>{@code stellaris_gravitic_boom}</b>：44.1kHz 16-bit 数学合成地震弹风格次低频引力下坠（92Hz→24Hz）+ 金属星环共鸣 + 星风余浪；</li>
 *   <li><b>{@code stellaris_aftermath_drone}</b>：6.0s 整数周期无缝循环深空和声低频氛围音（L2 0.8~19s 自动渐入渐出，支持远程衰减与即时关闭）；</li>
 *   <li><b>{@code stellaris_horizon_seal}</b>：3.2s 利底亚星穹晶钟收官和弦（L3 30.0s 陨坑视界闭合瞬间敲响）。</li>
 * </ul>
 * 全部 4 组波形在首次使用时异步预烘焙，总常驻内存 &lt; 2.0 MiB；若解码/合成异常自动安全回退原版音效，绝不崩溃。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisProceduralAudio {
   private static final float SAMPLE_RATE = 44100.0F;
   private static final AudioFormat MONO_16_FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);

   private static final ResourceLocation LOC_VACUUM_INHALE = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "stellaris_vacuum_inhale");
   private static final ResourceLocation LOC_GRAVITIC_BOOM = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "stellaris_gravitic_boom");
   private static final ResourceLocation LOC_AFTERMATH_DRONE = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "stellaris_aftermath_drone");
   private static final ResourceLocation LOC_HORIZON_SEAL = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "stellaris_horizon_seal");
   private static final ResourceLocation VANILLA_END_PORTAL_OGG = ResourceLocation.fromNamespaceAndPath("minecraft", "sounds/block/end_portal/endportal.ogg");

   private static final SoundEvent EVT_VACUUM_INHALE = SoundEvent.createVariableRangeEvent(LOC_VACUUM_INHALE);
   private static final SoundEvent EVT_GRAVITIC_BOOM = SoundEvent.createVariableRangeEvent(LOC_GRAVITIC_BOOM);
   private static final SoundEvent EVT_AFTERMATH_DRONE = SoundEvent.createVariableRangeEvent(LOC_AFTERMATH_DRONE);
   private static final SoundEvent EVT_HORIZON_SEAL = SoundEvent.createVariableRangeEvent(LOC_HORIZON_SEAL);

   private static final AtomicBoolean BAKE_STARTED = new AtomicBoolean(false);
   private static volatile boolean bakedReady;
   private static volatile boolean bakeFailed;

   @Nullable private static volatile PcmClip clipInhale;
   @Nullable private static volatile PcmClip clipBoom;
   @Nullable private static volatile PcmClip clipDrone;
   @Nullable private static volatile PcmClip clipSeal;

   private static final Set<ControllableStreamInstance> ACTIVE_STREAMS = ConcurrentHashMap.newKeySet();

   private StellarisProceduralAudio() {
   }

   /** 不可变内存 PCM 音频切片（仅存字节数组与格式，播放时按流式切片零拷贝封装 direct ByteBuffer）。 */
   private record PcmClip(byte[] pcmBytes, AudioFormat format) {
   }

   /** 外部可控的流式音频句柄（用于 A5b 倒吸在 129.0t 精确硬切、以及 L2 深空余韵的平滑渐隐与强停）。 */
   public static final class Handle {
      @Nullable private final ControllableStreamInstance instance;

      private Handle(@Nullable ControllableStreamInstance instance) {
         this.instance = instance;
      }

      /** 更新循环音的动态包络倍率（0.0..1.0，用于 L2 深空余韵平滑淡入淡出）。 */
      public void setEnvelope(float gain01) {
         if (this.instance != null) {
            this.instance.setEnvelope(gain01);
         }
      }

      /** 立即停止并移出 OpenAL 播放队列（用于 129.0t 呼吸拍死寂硬切或打断取消，0 帧延迟）。 */
      public void stopNow() {
         if (this.instance != null) {
            this.instance.requestHardStop();
            try {
               Minecraft mc = Minecraft.getInstance();
               if (mc != null && mc.getSoundManager() != null) {
                  mc.getSoundManager().stop(this.instance);
               }
            } catch (Throwable ignored) {
            }
         }
      }

      public boolean isStopped() {
         return this.instance == null || this.instance.isStopped();
      }
   }

   /** 异步预烘焙全部 4 组内存 PCM 音频（线程安全且仅执行一次，总堆占用 &lt; 2 MiB）。 */
   public static void ensurePrebakedAsync() {
      if (bakedReady || bakeFailed || !BAKE_STARTED.compareAndSet(false, true)) {
         return;
      }
      Thread worker = new Thread(() -> {
         try {
            clipInhale = bakeVacuumInhale();
            clipBoom = bakeGraviticBoom();
            clipDrone = bakeAftermathDrone();
            clipSeal = bakeHorizonSeal();
            bakedReady = true;
         } catch (Throwable error) {
            bakeFailed = true;
            Annihilationblade.LOGGER.warn("[Stellaris Audio] Procedural PCM prebake failed, falling back to vanilla sounds: {}", error.toString());
         }
      }, "Stellaris-PCM-Baker");
      worker.setDaemon(true);
      worker.setPriority(Thread.NORM_PRIORITY - 1);
      worker.start();
   }

   public static boolean isReady() {
      return bakedReady;
   }

   public static int activeStreamCount() {
      pruneStoppedStreams();
      return ACTIVE_STREAMS.size();
   }

   public static String statusTag() {
      if (bakeFailed) {
         return "FALLBACK";
      }
      if (!bakedReady) {
         return BAKE_STARTED.get() ? "BAKING" : "LAZY";
      }
      return "PCM-OK(" + activeStreamCount() + ")";
   }

   /** 播放 A5b 真空倒吸音（可由返回的 {@link Handle#stopNow()} 在 129.0t 准时截断制造绝对死寂反差）。 */
   public static Handle playVacuumInhale(Vec3 worldPos, float gainScale) {
      ensurePrebakedAsync();
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         return new Handle(null);
      }
      double dist = mc.player.position().distanceTo(worldPos);
      if (dist > 280.0) {
         return new Handle(null);
      }
      float clampedGain = Mth.clamp(gainScale, 0.0F, 1.5F);
      float initialDistGain = distanceGain(dist, 64.0, 260.0) * clampedGain;
      if (initialDistGain <= 0.02F) {
         return new Handle(null);
      }
      PcmClip clip = clipInhale;
      if (clip == null) {
         mc.level.playLocalSound(worldPos.x, worldPos.y, worldPos.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.72F * initialDistGain, 0.56F, false);
         return new Handle(null);
      }
      // 距离衰减由 ControllableStreamInstance 统一按帧计算一次，避免双重衰减导致远景音量过小
      return startStream(EVT_VACUUM_INHALE, clip, worldPos, clampedGain * 0.95F, false, 64.0, 260.0);
   }

   /** 播放 A6 音速延迟重力低频轰鸣 + 宇宙星风（突破 16m 原版静音墙，360m 内按物理距离自然衰减一次）。 */
   public static Handle playGraviticBoom(Vec3 worldPos, float gainScale) {
      ensurePrebakedAsync();
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         return new Handle(null);
      }
      double dist = mc.player.position().distanceTo(worldPos);
      if (dist > 380.0) {
         return new Handle(null);
      }
      float clampedGain = Mth.clamp(gainScale, 0.0F, 1.5F);
      float initialDistGain = distanceGain(dist, 84.0, 360.0) * clampedGain;
      if (initialDistGain <= 0.02F) {
         return new Handle(null);
      }
      PcmClip clip = clipBoom;
      if (clip == null) {
         mc.level.playLocalSound(worldPos.x, worldPos.y, worldPos.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.15F * initialDistGain, 0.42F, false);
         return new Handle(null);
      }
      return startStream(EVT_GRAVITIC_BOOM, clip, worldPos, clampedGain * 1.12F, false, 84.0, 360.0);
   }

   /** 启动 L2 深空余韵低频和声循环音（由 {@link VacuumAftermathFx} 每 tick 通过 {@link Handle#setEnvelope} 驱动淡入淡出）。 */
   public static Handle startAftermathDrone(Vec3 worldPos, float baseGain) {
      ensurePrebakedAsync();
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         return new Handle(null);
      }
      double dist = mc.player.position().distanceTo(worldPos);
      if (dist > 320.0) {
         return new Handle(null);
      }
      PcmClip clip = clipDrone;
      if (clip == null) {
         return new Handle(null);
      }
      return startStream(EVT_AFTERMATH_DRONE, clip, worldPos, Mth.clamp(baseGain, 0.05F, 1.2F), true, 68.0, 300.0);
   }

   /** 播放 L3 30.0s 陨坑视界闭合时的利底亚星穹晶钟收官和弦。 */
   public static Handle playHorizonSeal(Vec3 worldPos, float gainScale) {
      ensurePrebakedAsync();
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         return new Handle(null);
      }
      double dist = mc.player.position().distanceTo(worldPos);
      if (dist > 280.0) {
         return new Handle(null);
      }
      float clampedGain = Mth.clamp(gainScale, 0.0F, 1.4F);
      float initialDistGain = distanceGain(dist, 64.0, 260.0) * clampedGain;
      if (initialDistGain <= 0.02F) {
         return new Handle(null);
      }
      PcmClip clip = clipSeal;
      if (clip == null) {
         mc.level.playLocalSound(worldPos.x, worldPos.y, worldPos.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.85F * initialDistGain, 0.92F, false);
         return new Handle(null);
      }
      return startStream(EVT_HORIZON_SEAL, clip, worldPos, clampedGain * 0.92F, false, 64.0, 260.0);
   }

   /** 立即停止所有正在播放的星穹程序化流式音频（切维度、登出、/stellaris debug clear 或新 SA 替换时调用）。 */
   public static void stopAllLoops() {
      Minecraft mc = Minecraft.getInstance();
      Iterator<ControllableStreamInstance> it = ACTIVE_STREAMS.iterator();
      while (it.hasNext()) {
         ControllableStreamInstance inst = it.next();
         inst.requestHardStop();
         try {
            if (mc.getSoundManager() != null) {
               mc.getSoundManager().stop(inst);
            }
         } catch (Throwable ignored) {
         }
         it.remove();
      }
   }

   private static void pruneStoppedStreams() {
      ACTIVE_STREAMS.removeIf(AbstractTickableSoundInstance::isStopped);
   }

   private static Handle startStream(
      SoundEvent event,
      PcmClip clip,
      Vec3 worldPos,
      float baseGain,
      boolean looping,
      double halfDist,
      double maxDist
   ) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.getSoundManager() == null) {
         return new Handle(null);
      }
      pruneStoppedStreams();
      ControllableStreamInstance inst = new ControllableStreamInstance(event, clip, worldPos, baseGain, looping, halfDist, maxDist);
      ACTIVE_STREAMS.add(inst);
      try {
         mc.getSoundManager().play(inst);
      } catch (Throwable error) {
         ACTIVE_STREAMS.remove(inst);
         Annihilationblade.LOGGER.warn("[Stellaris Audio] Failed to start procedural stream {}: {}", event.getLocation(), error.toString());
         return new Handle(null);
      }
      return new Handle(inst);
   }

   private static float distanceGain(double dist, double halfDist, double maxDist) {
      if (dist >= maxDist) {
         return 0.0F;
      }
      float rolloff = (float)(1.0 / (1.0 + (dist / Math.max(8.0, halfDist))));
      float edgeFade = 1.0F - smoothstep((float)(maxDist * 0.72), (float)maxDist, (float)dist);
      return Mth.clamp(rolloff * edgeFade, 0.0F, 1.0F);
   }

   private static float smoothstep(float edge0, float edge1, float x) {
      float t = Mth.clamp((x - edge0) / Math.max(edge1 - edge0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   // ─────────────────────────────── 4 组纯原创内存 PCM 烘焙管线 ───────────────────────────────

   /** 1. A5b 真空倒吸：优先实时解码并逐帧倒放原版 endportal.ogg，缺失时走纯数学真空抽气合成。 */
   private static PcmClip bakeVacuumInhale() {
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
   private static PcmClip bakeGraviticBoom() {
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
   private static PcmClip bakeAftermathDrone() {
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
   private static PcmClip bakeHorizonSeal() {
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

   // ─────────────────────────────── 原生流式 SoundInstance 与内存 AudioStream ───────────────────────────────

   /** 绑定至内存 {@link PcmClip} 的流式可控音效实例，支持按距离手动平滑衰减、循环包络控制与随时硬停。 */
   private static final class ControllableStreamInstance extends AbstractTickableSoundInstance {
      private final PcmClip clip;
      private final Vec3 worldPos;
      private final float baseGain;
      private final double halfDist;
      private final double maxDist;
      private final int maxAgeTicks;
      private volatile float envelope = 1.0F;
      private volatile boolean hardStopRequested;
      private int ageTicks;

      ControllableStreamInstance(
         SoundEvent event,
         PcmClip clip,
         Vec3 worldPos,
         float baseGain,
         boolean looping,
         double halfDist,
         double maxDist
      ) {
         super(event, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
         this.clip = clip;
         this.worldPos = worldPos;
         this.baseGain = baseGain;
         this.halfDist = halfDist;
         this.maxDist = maxDist;
         this.looping = looping;
         this.delay = 0;
         this.x = worldPos.x;
         this.y = worldPos.y;
         this.z = worldPos.z;
         this.attenuation = Attenuation.NONE;
         this.relative = true;
         this.pitch = 1.0F;
         Minecraft mcInit = Minecraft.getInstance();
         float initDistScale = (mcInit != null && mcInit.player != null)
            ? distanceGain(mcInit.player.position().distanceTo(worldPos), halfDist, maxDist)
            : 1.0F;
         this.volume = Math.max(0.001F, baseGain * initDistScale);
         int clipTicks = Math.max(20, (int)Math.ceil((clip.pcmBytes.length / (double)Math.max(2, clip.format.getFrameSize())) / clip.format.getSampleRate() * 20.0) + 12);
         this.maxAgeTicks = looping ? (20 * 120) : clipTicks;
      }

      void setEnvelope(float gain01) {
         this.envelope = Mth.clamp(gain01, 0.0F, 1.0F);
      }

      void requestHardStop() {
         this.hardStopRequested = true;
         this.volume = 0.0F;
         this.stop();
         ACTIVE_STREAMS.remove(this);
      }

      @Override
      public boolean canStartSilent() {
         return true;
      }

      @Override
      public void tick() {
         this.ageTicks++;
         Minecraft mc = Minecraft.getInstance();
         if (this.hardStopRequested || mc.level == null || mc.player == null || this.ageTicks > this.maxAgeTicks) {
            this.requestHardStop();
            return;
         }
         double dist = mc.player.position().distanceTo(this.worldPos);
         float distScale = distanceGain(dist, this.halfDist, this.maxDist);
         this.volume = Math.max(0.0F, this.baseGain * this.envelope * distScale);
      }

      @Override
      public CompletableFuture<AudioStream> getStream(SoundBufferLibrary soundBuffers, Sound sound, boolean isLooping) {
         return CompletableFuture.completedFuture(new MemoryPcmAudioStream(this.clip, this.looping));
      }
   }

   /** 基于字节数组的零外部文件流式 {@link AudioStream}（按需分发直接缓冲区，非循环到达末尾返回 {@code null} 结束）。 */
   private static final class MemoryPcmAudioStream implements AudioStream {
      private final byte[] data;
      private final AudioFormat format;
      private final boolean looping;
      private int cursor;
      private boolean closed;

      MemoryPcmAudioStream(PcmClip clip, boolean looping) {
         this.data = clip.pcmBytes;
         this.format = clip.format;
         this.looping = looping;
      }

      @Override
      public AudioFormat getFormat() {
         return this.format;
      }

      @Override
      @Nullable
      public ByteBuffer read(int size) throws IOException {
         if (this.closed || this.data.length == 0 || size <= 0) {
            return null;
         }
         int frameAlign = Math.max(2, this.format.getFrameSize());
         int req = Math.max(frameAlign, (size / frameAlign) * frameAlign);
         if (!this.looping) {
            int remain = this.data.length - this.cursor;
            if (remain <= 0) {
               return null;
            }
            int chunk = Math.min(req, remain);
            ByteBuffer out = ByteBuffer.allocateDirect(chunk).order(ByteOrder.nativeOrder());
            out.put(this.data, this.cursor, chunk);
            out.flip();
            this.cursor += chunk;
            return out;
         }
         // 无缝循环：按帧边界回卷填满请求长度
         ByteBuffer out = ByteBuffer.allocateDirect(req).order(ByteOrder.nativeOrder());
         int written = 0;
         while (written < req) {
            int remain = this.data.length - this.cursor;
            int chunk = Math.min(req - written, remain);
            out.put(this.data, this.cursor, chunk);
            this.cursor += chunk;
            written += chunk;
            if (this.cursor >= this.data.length) {
               this.cursor = 0;
            }
         }
         out.flip();
         return out;
      }

      @Override
      public void close() {
         this.closed = true;
      }
   }
}
