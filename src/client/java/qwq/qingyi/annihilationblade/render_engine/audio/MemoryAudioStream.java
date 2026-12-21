package qwq.qingyi.annihilationblade.render_engine.audio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 原生流式可控 {@link SoundInstance}、静态 247 槽单发 {@link StaticClipSoundInstance} 与外部 {@code .ogg} 解码缓冲实现。
 * <p>
 * <ul>
 *   <li><b>静态短音直通 {@code Library.Pool.STATIC}（247 槽）</b>：{@link StaticClipSoundInstance} 复用 MC 原生
 *       {@link SoundBufferLibrary#getCompleteBuffer} 硬件静态缓冲，彻底摆脱 8 槽流式池拥堵与提前截断，同时支持 360m 平滑远距衰减与真 3D 方位；</li>
 *   <li><b>长音/循环流式可控（{@link ControllableStreamInstance}）</b>：通过 Fabric API {@code FabricSoundInstance#getAudioStream}
 *       接入自定义流，支持无缝循环、20Hz 动态包络、0 帧硬停与 45ms 双级无爆音余弦淡出；</li>
 *   <li><b>保留两处底层 OpenAL/流式修复</b>：① 不以 stream EOF 提前停音（避开 {@code Channel.pumpBuffers(4)} 4 秒预读早停 Bug）；
 *       ② 严格区分头中立体声（{@code relative=true, (0,0,0)}）与真实 3D 世界方位（{@code relative=false, worldPos}）。</li>
 * </ul>
 */
public final class MemoryAudioStream {
    private MemoryAudioStream() {
    }

    public static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / Math.max(edge1 - edge0, 1.0E-5F), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    static float distanceGain(double dist, double halfDist, double maxDist) {
        if (dist >= maxDist) {
            return 0.0F;
        }
        float rolloff = (float) (1.0 / (1.0 + (dist / Math.max(8.0, halfDist))));
        float edgeFade = 1.0F - smoothstep((float) (maxDist * 0.72), (float) maxDist, (float) dist);
        return Mth.clamp(rolloff * edgeFade, 0.0F, 1.0F);
    }

    /**
     * 走 Minecraft 原生 247 槽 {@code Library.Pool.STATIC} 硬件静态缓冲的高性能单发音效实例（对应 {@code sounds.json} 中非 stream 条目）。
     */
    static final class StaticClipSoundInstance extends AbstractSoundInstance {
        StaticClipSoundInstance(
                SoundEvent event,
                @Nullable Vec3 worldPos,
                float finalGain,
                float pitch,
                boolean headless
        ) {
            super(event, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.volume = Mth.clamp(finalGain, 0.005F, 1.0F);
            this.pitch = Mth.clamp(pitch, 0.5F, 2.0F);
            this.looping = false;
            this.delay = 0;
            this.attenuation = Attenuation.NONE;
            if (headless || worldPos == null) {
                this.relative = true;
                this.x = 0.0;
                this.y = 0.0;
                this.z = 0.0;
            } else {
                this.relative = false;
                this.x = worldPos.x;
                this.y = worldPos.y;
                this.z = worldPos.z;
            }
        }
    }

    /** 绑定至外部 {@code .ogg} 解码切片 {@link OggAudioLoader.AudioClip} 的流式可控音效实例（专用于长配乐与无缝循环氛围）。 */
    static final class ControllableStreamInstance extends AbstractTickableSoundInstance {
        private final OggAudioLoader.AudioClip clip;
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
        private int fadeOutTickTotal;
        private int fadeOutTickElapsed;
        @Nullable
        private volatile MemoryPcmAudioStream activeStream;
        private int ageTicks;

        ControllableStreamInstance(
                SoundEvent event,
                OggAudioLoader.AudioClip clip,
                Vec3 worldPos,
                float baseGain,
                boolean looping,
                double halfDist,
                double maxDist,
                boolean headless,
                Set<ControllableStreamInstance> activeRegistry
        ) {
            this(event, clip, worldPos, baseGain, 1.0F, looping, halfDist, maxDist, headless, activeRegistry);
        }

        ControllableStreamInstance(
                SoundEvent event,
                OggAudioLoader.AudioClip clip,
                Vec3 worldPos,
                float baseGain,
                float pitch,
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
            this.attenuation = Attenuation.NONE;
            if (headless) {
                this.relative = true;
                this.x = 0.0;
                this.y = 0.0;
                this.z = 0.0;
            } else {
                this.relative = false;
                this.x = worldPos.x;
                this.y = worldPos.y;
                this.z = worldPos.z;
            }
            this.pitch = Mth.clamp(pitch, 0.5F, 2.0F);
            Minecraft mcInit = Minecraft.getInstance();
            float initDistScale = headless
                    ? 1.0F
                    : ((mcInit != null && mcInit.player != null)
                            ? distanceGain(mcInit.player.position().distanceTo(worldPos), halfDist, maxDist)
                            : 1.0F);
            this.volume = Math.max(0.001F, baseGain * initDistScale);
            double durSec = (clip.pcmBytes().length / (double) Math.max(2, clip.format().getFrameSize()))
                    / Math.max(8000.0, clip.format().getSampleRate())
                    / Math.max(0.5, this.pitch);
            // 给足 OpenAL 队列与尾韵播放窗口（真实时长 + 2.0s 保护），绝不在预读完 PCM 缓冲时提前截断
            int clipTicks = Math.max(30, (int) Math.ceil(durSec * 20.0) + 40);
            // 循环音按需常驻（最高 10 分钟保护，防止极端场景孤儿流泄漏）
            this.maxAgeTicks = looping ? (20 * 600) : clipTicks;
        }

        void setEnvelope(float gain01) {
            this.envelope = Mth.clamp(gain01, 0.0F, 1.0F);
        }

        void requestSmoothFadeOut(float fadeSec) {
            float clamped = Math.max(0.04F, Math.min(1.5F, fadeSec));
            if (!this.fadeOutRequested) {
                this.fadeOutSec = clamped;
                this.fadeOutTickTotal = Math.max(2, Math.round(clamped * 20.0F));
                this.fadeOutTickElapsed = 0;
                this.fadeOutRequested = true;
            }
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
            // 不可检查 stream EOF 提前停音（Channel.pumpBuffers(4) 会在 t=0ms 一次性预读 4 秒缓冲）；
            // 仅在主动硬停、OpenAL 真正销毁关闭流、切世界或超时保护时结束实例
            if (this.hardStopRequested
                    || (stream != null && stream.isClosed())
                    || mc.level == null
                    || mc.player == null
                    || this.ageTicks > this.maxAgeTicks) {
                this.requestHardStop();
                return;
            }

            float fadeMul = 1.0F;
            if (this.fadeOutRequested) {
                this.fadeOutTickElapsed++;
                if (this.fadeOutTickElapsed >= this.fadeOutTickTotal) {
                    this.requestHardStop();
                    try {
                        if (mc.getSoundManager() != null) {
                            mc.getSoundManager().stop(this);
                        }
                    } catch (Throwable ignored) {
                    }
                    return;
                }
                float u = (float) this.fadeOutTickElapsed / (float) Math.max(1, this.fadeOutTickTotal);
                fadeMul = 0.5F * (1.0F + (float) Math.cos(Math.PI * u));
            }

            float distScale = this.headless
                    ? 1.0F
                    : distanceGain(mc.player.position().distanceTo(this.worldPos), this.halfDist, this.maxDist);
            this.volume = Math.max(0.0F, this.baseGain * this.envelope * distScale * fadeMul);
        }

        /** Fabric Sound API 自定义音频流入口（26.1.2 替代 NeoForge 的 getStream）。 */
        @Override
        public CompletableFuture<AudioStream> getAudioStream(
                SoundBufferLibrary soundBuffers, Identifier id, boolean repeatInstantly
        ) {
            MemoryPcmAudioStream stream = new MemoryPcmAudioStream(this.clip, this.looping);
            if (this.fadeOutRequested) {
                stream.requestSmoothFadeOut(this.fadeOutSec);
            }
            this.activeStream = stream;
            return CompletableFuture.completedFuture(stream);
        }
    }

    /** 基于已解码 .ogg 字节数组的流式 {@link AudioStream}（支持单/立体声无缝循环与逐采样余弦淡出）。 */
    static final class MemoryPcmAudioStream implements AudioStream {
        private final byte[] data;
        private final AudioFormat format;
        private final boolean looping;
        private int cursor;
        private volatile boolean closed;
        private volatile boolean eofReached;
        private volatile int fadeTotalFrames;
        private int fadeProcessedFrames;

        MemoryPcmAudioStream(OggAudioLoader.AudioClip clip, boolean looping) {
            this.data = clip.pcmBytes();
            this.format = clip.format();
            this.looping = looping;
        }

        void requestSmoothFadeOut(float fadeSec) {
            int frames = Math.max(64, Math.round(this.format.getSampleRate() * Math.max(0.04F, fadeSec)));
            if (this.fadeTotalFrames <= 0) {
                this.fadeTotalFrames = frames;
            }
        }

        /** 仅在 OpenAL Channel 真正播完并调用 {@link #close} 后为 true（不可用 {@code eofReached} 判定）。 */
        boolean isClosed() {
            return this.closed;
        }

        @Override
        public AudioFormat getFormat() {
            return this.format;
        }

        @Override
        @Nullable
        public ByteBuffer read(int size) throws IOException {
            if (this.closed || this.eofReached || this.data.length == 0 || size <= 0) {
                return null;
            }
            int fadeTot = this.fadeTotalFrames;
            if (fadeTot > 0 && this.fadeProcessedFrames >= fadeTot) {
                this.eofReached = true;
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
                    this.eofReached = true;
                    return null;
                }
                int chunk = Math.min(req, remain);
                out = ByteBuffer.allocateDirect(chunk).order(ByteOrder.nativeOrder());
                out.put(this.data, this.cursor, chunk);
                this.cursor += chunk;
                if (this.cursor >= this.data.length) {
                    this.eofReached = true;
                }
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

            if (fadeTot > 0 && this.format.getSampleSizeInBits() == 16 && !this.format.isBigEndian()) {
                int bytesLen = out.position();
                int framesInChunk = bytesLen / frameAlign;
                int channels = Math.max(1, this.format.getChannels());
                for (int f = 0; f < framesInChunk; f++) {
                    float u = Math.min(1.0F, (float) (this.fadeProcessedFrames + f) / (float) fadeTot);
                    float gain = 0.5F * (1.0F + (float) Math.cos(Math.PI * u));
                    int base = f * frameAlign;
                    for (int ch = 0; ch < channels; ch++) {
                        int off = base + ch * 2;
                        short s = (short) ((out.get(off) & 0xFF) | ((out.get(off + 1) & 0xFF) << 8));
                        int scaled = Math.max(-32767, Math.min(32767, Math.round(s * gain)));
                        out.put(off, (byte) (scaled & 0xFF));
                        out.put(off + 1, (byte) ((scaled >> 8) & 0xFF));
                    }
                }
                this.fadeProcessedFrames += framesInChunk;
                if (this.fadeProcessedFrames >= fadeTot) {
                    this.eofReached = true;
                }
            }

            out.flip();
            return out;
        }

        @Override
        public void close() {
            this.closed = true;
            this.eofReached = true;
        }
    }
}
