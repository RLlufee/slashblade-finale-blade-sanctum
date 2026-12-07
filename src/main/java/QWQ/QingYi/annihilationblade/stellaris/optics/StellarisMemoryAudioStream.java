package QWQ.QingYi.annihilationblade.stellaris.optics;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import javax.annotation.Nullable;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 原生流式可控 {@link SoundInstance} 与纯内存 {@link AudioStream} 实现（Step 9.2 自 {@link StellarisProceduralAudio} 拆出）。
 * <p>
 * 支持按世界距离手动平滑衰减、循环包络动态调控、0 帧硬停以及 44.1kHz 逐采样余弦无爆音淡出。
 */
@OnlyIn(Dist.CLIENT)
final class StellarisMemoryAudioStream {
   private StellarisMemoryAudioStream() {
   }

   static float distanceGain(double dist, double halfDist, double maxDist) {
      if (dist >= maxDist) {
         return 0.0F;
      }
      float rolloff = (float)(1.0 / (1.0 + (dist / Math.max(8.0, halfDist))));
      float edgeFade = 1.0F - StellarisPcmSynthesizer.smoothstep((float)(maxDist * 0.72), (float)maxDist, (float)dist);
      return Mth.clamp(rolloff * edgeFade, 0.0F, 1.0F);
   }

   /** 绑定至内存 {@link StellarisPcmSynthesizer.PcmClip} 的流式可控音效实例。 */
   static final class ControllableStreamInstance extends AbstractTickableSoundInstance {
      private final StellarisPcmSynthesizer.PcmClip clip;
      private final Vec3 worldPos;
      private final float baseGain;
      private final double halfDist;
      private final double maxDist;
      private final boolean headless;
      private final int maxAgeTicks;
      private final Set<ControllableStreamInstance> activeRegistry;
      private volatile float envelope = 1.0F;
      private volatile boolean hardStopRequested;
      private volatile boolean fadeOutRequested;
      private volatile float fadeOutSec;
      @Nullable private volatile MemoryPcmAudioStream activeStream;
      private int ageTicks;

      ControllableStreamInstance(
         SoundEvent event,
         StellarisPcmSynthesizer.PcmClip clip,
         Vec3 worldPos,
         float baseGain,
         boolean looping,
         double halfDist,
         double maxDist,
         boolean headless,
         Set<ControllableStreamInstance> activeRegistry
      ) {
         super(event, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
         this.clip = clip;
         this.worldPos = worldPos;
         this.baseGain = baseGain;
         this.halfDist = halfDist;
         this.maxDist = maxDist;
         this.headless = headless;
         this.activeRegistry = activeRegistry;
         this.looping = looping;
         this.delay = 0;
         this.x = worldPos.x;
         this.y = worldPos.y;
         this.z = worldPos.z;
         this.attenuation = Attenuation.NONE;
         this.relative = true;
         this.pitch = 1.0F;
         Minecraft mcInit = Minecraft.getInstance();
         float initDistScale = headless
            ? 1.0F
            : ((mcInit != null && mcInit.player != null)
               ? distanceGain(mcInit.player.position().distanceTo(worldPos), halfDist, maxDist)
               : 1.0F);
         this.volume = Math.max(0.001F, baseGain * initDistScale);
         int clipTicks = Math.max(20, (int)Math.ceil((clip.pcmBytes().length / (double)Math.max(2, clip.format().getFrameSize())) / clip.format().getSampleRate() * 20.0) + 12);
         this.maxAgeTicks = looping ? (20 * 120) : clipTicks;
      }

      void setEnvelope(float gain01) {
         this.envelope = Mth.clamp(gain01, 0.0F, 1.0F);
      }

      void requestSmoothFadeOut(float fadeSec) {
         float clamped = Math.max(0.02F, Math.min(1.0F, fadeSec));
         this.fadeOutSec = clamped;
         this.fadeOutRequested = true;
         MemoryPcmAudioStream stream = this.activeStream;
         if (stream != null) {
            stream.requestSmoothFadeOut(clamped);
         }
      }

      void requestHardStop() {
         this.hardStopRequested = true;
         this.volume = 0.0F;
         this.stop();
         this.activeRegistry.remove(this);
      }

      @Override
      public boolean canStartSilent() {
         return true;
      }

      @Override
      public void tick() {
         this.ageTicks++;
         Minecraft mc = Minecraft.getInstance();
         MemoryPcmAudioStream stream = this.activeStream;
         if (this.hardStopRequested
            || (stream != null && stream.isFinished())
            || mc.level == null
            || mc.player == null
            || this.ageTicks > this.maxAgeTicks) {
            this.requestHardStop();
            return;
         }
         float distScale = this.headless
            ? 1.0F
            : distanceGain(mc.player.position().distanceTo(this.worldPos), this.halfDist, this.maxDist);
         this.volume = Math.max(0.0F, this.baseGain * this.envelope * distScale);
      }

      @Override
      public CompletableFuture<AudioStream> getStream(SoundBufferLibrary soundBuffers, Sound sound, boolean isLooping) {
         MemoryPcmAudioStream stream = new MemoryPcmAudioStream(this.clip, this.looping);
         if (this.fadeOutRequested) {
            stream.requestSmoothFadeOut(this.fadeOutSec);
         }
         this.activeStream = stream;
         return CompletableFuture.completedFuture(stream);
      }
   }

   /** 基于字节数组的零外部文件流式 {@link AudioStream}（支持 44.1kHz 逐采样余弦平滑淡出，0 爆音截断）。 */
   static final class MemoryPcmAudioStream implements AudioStream {
      private final byte[] data;
      private final AudioFormat format;
      private final boolean looping;
      private int cursor;
      private boolean closed;
      private volatile boolean finished;
      private volatile int fadeTotalFrames;
      private int fadeProcessedFrames;

      MemoryPcmAudioStream(StellarisPcmSynthesizer.PcmClip clip, boolean looping) {
         this.data = clip.pcmBytes();
         this.format = clip.format();
         this.looping = looping;
      }

      void requestSmoothFadeOut(float fadeSec) {
         int frames = Math.max(64, Math.round(this.format.getSampleRate() * Math.max(0.02F, fadeSec)));
         if (this.fadeTotalFrames <= 0) {
            this.fadeTotalFrames = frames;
         }
      }

      boolean isFinished() {
         return this.finished || this.closed;
      }

      @Override
      public AudioFormat getFormat() {
         return this.format;
      }

      @Override
      @Nullable
      public ByteBuffer read(int size) throws IOException {
         if (this.closed || this.finished || this.data.length == 0 || size <= 0) {
            this.finished = true;
            return null;
         }
         int fadeTot = this.fadeTotalFrames;
         if (fadeTot > 0 && this.fadeProcessedFrames >= fadeTot) {
            this.finished = true;
            return null;
         }
         int frameAlign = Math.max(2, this.format.getFrameSize());
         int req = Math.max(frameAlign, (size / frameAlign) * frameAlign);
         if (fadeTot > 0) {
            int remFadeBytes = Math.max(frameAlign, (fadeTot - this.fadeProcessedFrames) * frameAlign);
            req = Math.min(req, remFadeBytes);
         }

         ByteBuffer out;
         if (!this.looping) {
            int remain = this.data.length - this.cursor;
            if (remain <= 0) {
               this.finished = true;
               return null;
            }
            int chunk = Math.min(req, remain);
            out = ByteBuffer.allocateDirect(chunk).order(ByteOrder.nativeOrder());
            out.put(this.data, this.cursor, chunk);
            this.cursor += chunk;
         } else {
            out = ByteBuffer.allocateDirect(req).order(ByteOrder.nativeOrder());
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
         }

         // 若收到逐采样平滑淡出指令，按 16-bit Signed LE 采样点施加半周期余弦窗精确归零（零爆音）
         if (fadeTot > 0 && this.format.getSampleSizeInBits() == 16 && !this.format.isBigEndian()) {
            int bytesLen = out.position();
            int framesInChunk = bytesLen / frameAlign;
            int channels = Math.max(1, this.format.getChannels());
            for (int f = 0; f < framesInChunk; f++) {
               float u = Math.min(1.0F, (float)(this.fadeProcessedFrames + f) / (float)fadeTot);
               float gain = 0.5F * (1.0F + (float)Math.cos(Math.PI * u));
               int base = f * frameAlign;
               for (int ch = 0; ch < channels; ch++) {
                  int off = base + ch * 2;
                  short s = (short)((out.get(off) & 0xFF) | ((out.get(off + 1) & 0xFF) << 8));
                  int scaled = Math.max(-32767, Math.min(32767, Math.round(s * gain)));
                  out.put(off, (byte)(scaled & 0xFF));
                  out.put(off + 1, (byte)((scaled >> 8) & 0xFF));
               }
            }
            this.fadeProcessedFrames += framesInChunk;
            if (this.fadeProcessedFrames >= fadeTot) {
               this.finished = true;
            }
         }

         out.flip();
         return out;
      }

      @Override
      public void close() {
         this.closed = true;
         this.finished = true;
      }
   }
}
