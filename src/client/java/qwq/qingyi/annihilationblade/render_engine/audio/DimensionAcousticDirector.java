package qwq.qingyi.annihilationblade.render_engine.audio;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;

/**
 * 通用渲染引擎维度声学导演与硬件 OpenAL EFX 空间滤镜（服务全 SE / SA / 隐藏夹层）。
 * <p>
 * 负责在 OpenAL 音频线程内安全驱动硬件低通滤波（{@code AL_FILTER_LOWPASS}）与空间金属混响
 * （{@code AL_EFFECT_REVERB} + {@code AuxiliaryEffectSlot}），并与 {@link AudioSilencer} 协同完成断空、
 * 裂界、因果坍缩、归墟回响、幻影审判与虚无权域的全链路声学演出；若底层声卡不支持 {@code ALC_EXT_EFX}，
 * 自动静默退让至 {@link AudioSilencer}。
 */
public final class DimensionAcousticDirector {
    /** 通道来源注册表：sourceId -> 是否豁免滤波（true = 本模组/UI/主玩家技能，false = 世界环境）。 */
    private static final Map<Integer, Boolean> ACTIVE_SOURCES = new ConcurrentHashMap<>();

    // OpenAL EFX 硬件句柄（仅在 OpenAL 音频线程读写）
    private static volatile boolean efxAvailable;
    private static int lowpassFilterId;
    private static int reverbEffectId;
    private static int reverbSlotId;
    private static boolean efxAppliedToAny;
    private static float lastAppliedLowpassHf = 1.0F;
    private static float lastAppliedReverbGain = 0.0F;

    // 主线程写入的目标声学参数（由音频线程平滑插值消费）
    private static volatile float targetLowpassMix;
    private static volatile float targetReverbMix;
    private static volatile float targetPitchDrop;
    private static volatile float currentLowpassMix;
    private static volatile float currentReverbMix;

    // 帧级/tick 级请求聚合器（多特效共存时取最大声场压制）
    private static float pendingLowpassMix;
    private static float pendingReverbMix;
    private static float pendingPitchDrop;

    // 断空/技能短时声场包络（单位 tick）
    private static int tinnitusTicksRemaining;
    private static int tinnitusTotalTicks;
    private static int reverbTailTicks;
    private static int reverbTailTotalTicks;

    private DimensionAcousticDirector() {
    }

    /** 在 {@code Library#init} 完成后初始化 OpenAL EFX 硬件滤波器与金属混响槽（音频线程）。 */
    public static void onLibraryInit(long deviceHandle) {
        cleanupHandlesOnAudioThread();
        ACTIVE_SOURCES.clear();
        if (deviceHandle == 0L) {
            return;
        }
        try {
            if (!ALC10.alcIsExtensionPresent(deviceHandle, "ALC_EXT_EFX")) {
                efxAvailable = false;
                return;
            }
            AL10.alGetError();

            int filter = EXTEfx.alGenFilters();
            if (filter <= 0 || AL10.alGetError() != AL10.AL_NO_ERROR) {
                efxAvailable = false;
                return;
            }
            EXTEfx.alFilteri(filter, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
            EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAIN, 1.0F);
            EXTEfx.alFilterf(filter, EXTEfx.AL_LOWPASS_GAINHF, 1.0F);
            if (AL10.alGetError() != AL10.AL_NO_ERROR) {
                EXTEfx.alDeleteFilters(filter);
                efxAvailable = false;
                return;
            }

            int effect = EXTEfx.alGenEffects();
            int slot = EXTEfx.alGenAuxiliaryEffectSlots();
            boolean reverbOk = false;
            if (effect > 0 && slot > 0 && AL10.alGetError() == AL10.AL_NO_ERROR) {
                EXTEfx.alEffecti(effect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
                if (AL10.alGetError() == AL10.AL_NO_ERROR) {
                    // 冷冽空间金属回廊混响预设（高密度、清透金属反射、1.45s 优雅尾韵）
                    EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DENSITY, 0.92F);
                    EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DIFFUSION, 0.85F);
                    EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAIN, 0.42F);
                    EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_GAINHF, 0.74F);
                    EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DECAY_TIME, 1.45F);
                    EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_DECAY_HFRATIO, 0.82F);
                    EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_REFLECTIONS_GAIN, 0.28F);
                    EXTEfx.alEffectf(effect, EXTEfx.AL_REVERB_LATE_REVERB_GAIN, 0.55F);
                    EXTEfx.alAuxiliaryEffectSloti(slot, EXTEfx.AL_EFFECTSLOT_EFFECT, effect);
                    EXTEfx.alAuxiliaryEffectSlotf(slot, EXTEfx.AL_EFFECTSLOT_GAIN, 0.0F);
                    reverbOk = (AL10.alGetError() == AL10.AL_NO_ERROR);
                }
            }
            if (!reverbOk) {
                if (slot > 0) EXTEfx.alDeleteAuxiliaryEffectSlots(slot);
                if (effect > 0) EXTEfx.alDeleteEffects(effect);
                effect = 0;
                slot = 0;
            }

            lowpassFilterId = filter;
            reverbEffectId = effect;
            reverbSlotId = slot;
            lastAppliedLowpassHf = 1.0F;
            lastAppliedReverbGain = 0.0F;
            efxAppliedToAny = false;
            efxAvailable = true;
            AnnihilationBladeex.LOGGER.info(
                    "[Terminus Audio] OpenAL EFX dimension acoustic director ready (lowpass={}, reverb={}).",
                    filter > 0, slot > 0
            );
        } catch (Throwable error) {
            cleanupHandlesOnAudioThread();
            efxAvailable = false;
            AnnihilationBladeex.LOGGER.info(
                    "[Terminus Audio] OpenAL EFX unavailable, falling back to AudioSilencer: {}",
                    error.toString()
            );
        }
    }

    /** 在 {@code Library#cleanup} 销毁上下文前安全回收所有 EFX 句柄（音频线程）。 */
    public static void onLibraryCleanup() {
        cleanupHandlesOnAudioThread();
        ACTIVE_SOURCES.clear();
    }

    private static void cleanupHandlesOnAudioThread() {
        efxAvailable = false;
        try {
            for (Integer srcObj : ACTIVE_SOURCES.keySet()) {
                detachFiltersFromSource(srcObj);
            }
            if (reverbSlotId > 0) {
                EXTEfx.alAuxiliaryEffectSloti(reverbSlotId, EXTEfx.AL_EFFECTSLOT_EFFECT, EXTEfx.AL_EFFECT_NULL);
                EXTEfx.alDeleteAuxiliaryEffectSlots(reverbSlotId);
            }
            if (reverbEffectId > 0) {
                EXTEfx.alDeleteEffects(reverbEffectId);
            }
            if (lowpassFilterId > 0) {
                EXTEfx.alDeleteFilters(lowpassFilterId);
            }
            AL10.alGetError();
        } catch (Throwable ignored) {
        } finally {
            lowpassFilterId = 0;
            reverbEffectId = 0;
            reverbSlotId = 0;
            efxAppliedToAny = false;
            lastAppliedLowpassHf = 1.0F;
            lastAppliedReverbGain = 0.0F;
        }
    }

    /** 记录通道播放并即时应用当前维度声学滤镜（音频线程）。 */
    public static void onChannelPlay(int sourceId) {
        if (sourceId <= 0) {
            return;
        }
        boolean exempt = ACTIVE_SOURCES.getOrDefault(sourceId, Boolean.FALSE);
        ACTIVE_SOURCES.putIfAbsent(sourceId, exempt);
        if (efxAvailable && !exempt && (currentLowpassMix > 0.01F || currentReverbMix > 0.01F)) {
            attachFiltersToSource(sourceId);
            efxAppliedToAny = true;
        }
    }

    /** 通道停止或销毁时卸载滤镜并移出跟踪集合（音频线程）。 */
    public static void onChannelStopOrDestroy(int sourceId) {
        if (sourceId <= 0) {
            return;
        }
        ACTIVE_SOURCES.remove(sourceId);
        if (efxAvailable) {
            detachFiltersFromSource(sourceId);
        }
    }

    /** 由 {@code SoundEngine#play} 通过音频线程异步标记该通道是否属于豁免通道（本模组技能 / UI / 主通道）。 */
    public static void tagChannelProfile(int sourceId, @Nullable SoundInstance instance) {
        if (sourceId <= 0) {
            return;
        }
        boolean exempt = isExemptSound(instance);
        ACTIVE_SOURCES.put(sourceId, exempt);
        if (!efxAvailable) {
            return;
        }
        if (exempt) {
            detachFiltersFromSource(sourceId);
        } else if (currentLowpassMix > 0.01F || currentReverbMix > 0.01F) {
            attachFiltersToSource(sourceId);
            efxAppliedToAny = true;
        }
    }

    private static boolean isExemptSound(@Nullable SoundInstance instance) {
        if (instance == null) {
            return false;
        }
        SoundSource src = instance.getSource();
        if (src == SoundSource.MASTER || src == SoundSource.VOICE) {
            return true;
        }
        Identifier loc = instance.getIdentifier();
        if (loc == null) {
            return false;
        }
        if (AnnihilationBladeex.MOD_ID.equals(loc.getNamespace())) {
            return true;
        }
        String path = loc.getPath();
        return path.startsWith("ui.") || path.contains("button.click");
    }

    /** 每客户端 tick 汇总多特效声场请求并推进短时包络（主线程调用）。 */
    public static void tickClient(boolean paused) {
        Minecraft mc = Minecraft.getInstance();
        boolean configOn = EngineConfigSnapshot.current().audioSilencingEnabled();
        if (mc.level == null || paused || !configOn) {
            resetState();
            return;
        }

        float lp = pendingLowpassMix;
        float rv = pendingReverbMix;
        float pitch = pendingPitchDrop;
        pendingLowpassMix = 0.0F;
        pendingReverbMix = 0.0F;
        pendingPitchDrop = 0.0F;

        if (tinnitusTicksRemaining > 0) {
            float t = (float) tinnitusTicksRemaining / Math.max(1, tinnitusTotalTicks);
            // 前深后缓三次平滑恢复，模拟纳刀斩裂后的空间耳鸣感
            lp = Math.max(lp, t * t * 0.86F);
            tinnitusTicksRemaining--;
        }
        if (reverbTailTicks > 0) {
            float t = (float) reverbTailTicks / Math.max(1, reverbTailTotalTicks);
            rv = Math.max(rv, t * 0.72F);
            reverbTailTicks--;
        }

        targetLowpassMix = Mth.clamp(lp, 0.0F, 1.0F);
        targetReverbMix = Mth.clamp(rv, 0.0F, 1.0F);
        targetPitchDrop = Mth.clamp(pitch, 0.0F, 0.35F);
    }

    /** 在音频线程平滑更新 OpenAL EFX 参数并挂载/卸载活跃声源（由 {@code SoundEngine#tick} 投递至音频线程）。 */
    public static void updateOnAudioThread(boolean paused) {
        if (!efxAvailable) {
            return;
        }
        float goalLp = paused ? 0.0F : targetLowpassMix;
        float goalRv = paused ? 0.0F : targetReverbMix;

        float lpRate = goalLp > currentLowpassMix ? 0.55F : 0.26F;
        float rvRate = goalRv > currentReverbMix ? 0.45F : 0.22F;
        currentLowpassMix += (goalLp - currentLowpassMix) * lpRate;
        currentReverbMix += (goalRv - currentReverbMix) * rvRate;
        if (currentLowpassMix < 0.005F && goalLp <= 0.0F) currentLowpassMix = 0.0F;
        if (currentReverbMix < 0.005F && goalRv <= 0.0F) currentReverbMix = 0.0F;

        boolean active = currentLowpassMix > 0.005F || currentReverbMix > 0.005F;
        if (!active && !efxAppliedToAny) {
            return;
        }

        try {
            // 低通高频衰减：0 -> 1.0（完全通透），1.0 -> 0.055（极深空间闷响）
            float gainHf = Mth.clamp(1.0F - currentLowpassMix * 0.945F, 0.055F, 1.0F);
            float directGain = Mth.clamp(1.0F - currentLowpassMix * 0.22F, 0.75F, 1.0F);
            if (lowpassFilterId > 0 && Math.abs(gainHf - lastAppliedLowpassHf) > 0.004F) {
                EXTEfx.alFilterf(lowpassFilterId, EXTEfx.AL_LOWPASS_GAIN, directGain);
                EXTEfx.alFilterf(lowpassFilterId, EXTEfx.AL_LOWPASS_GAINHF, gainHf);
                lastAppliedLowpassHf = gainHf;
            }

            float rvGain = Mth.clamp(currentReverbMix * 0.85F, 0.0F, 0.85F);
            if (reverbSlotId > 0 && Math.abs(rvGain - lastAppliedReverbGain) > 0.004F) {
                EXTEfx.alAuxiliaryEffectSlotf(reverbSlotId, EXTEfx.AL_EFFECTSLOT_GAIN, rvGain);
                lastAppliedReverbGain = rvGain;
            }

            if (active) {
                for (Map.Entry<Integer, Boolean> entry : ACTIVE_SOURCES.entrySet()) {
                    if (!Boolean.TRUE.equals(entry.getValue())) {
                        attachFiltersToSource(entry.getKey());
                    }
                }
                efxAppliedToAny = true;
            } else {
                for (Integer srcId : ACTIVE_SOURCES.keySet()) {
                    detachFiltersFromSource(srcId);
                }
                efxAppliedToAny = false;
            }
            AL10.alGetError();
        } catch (Throwable ignored) {
        }
    }

    private static void attachFiltersToSource(int sourceId) {
        if (sourceId <= 0 || !AL10.alIsSource(sourceId)) {
            return;
        }
        if (lowpassFilterId > 0) {
            AL10.alSourcei(sourceId, EXTEfx.AL_DIRECT_FILTER, currentLowpassMix > 0.005F ? lowpassFilterId : EXTEfx.AL_FILTER_NULL);
        }
        if (reverbSlotId > 0) {
            AL11.alSource3i(
                    sourceId,
                    EXTEfx.AL_AUXILIARY_SEND_FILTER,
                    currentReverbMix > 0.005F ? reverbSlotId : EXTEfx.AL_EFFECTSLOT_NULL,
                    0,
                    EXTEfx.AL_FILTER_NULL
            );
        }
    }

    private static void detachFiltersFromSource(int sourceId) {
        if (sourceId <= 0) {
            return;
        }
        try {
            if (!AL10.alIsSource(sourceId)) {
                return;
            }
            AL10.alSourcei(sourceId, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
            AL11.alSource3i(sourceId, EXTEfx.AL_AUXILIARY_SEND_FILTER, EXTEfx.AL_EFFECTSLOT_NULL, 0, EXTEfx.AL_FILTER_NULL);
        } catch (Throwable ignored) {
        }
    }

    /** 提交本 tick 的持续维度声学请求（多特效共存自动取最大值）。 */
    public static void requestDimensionField(float lowpassMix, float reverbMix, float pitchDrop) {
        pendingLowpassMix = Math.max(pendingLowpassMix, Mth.clamp(lowpassMix, 0.0F, 1.0F));
        pendingReverbMix = Math.max(pendingReverbMix, Mth.clamp(reverbMix, 0.0F, 1.0F));
        pendingPitchDrop = Math.max(pendingPitchDrop, Mth.clamp(pitchDrop, 0.0F, 0.35F));
    }

    /** 断空纳刀 0ms 绝对死寂呼吸拍：联合 {@link AudioSilencer} 抽空外界环境并挂起最深硬件低通闷响。 */
    public static void triggerSheatheSilence(int silenceTicks, float distanceFactor) {
        if (distanceFactor <= 0.05F) {
            return;
        }
        if (distanceFactor >= 0.45F) {
            AudioSilencer.requestSilence(Math.max(2, silenceTicks));
        }
        requestDimensionField(0.95F * distanceFactor, 0.65F * distanceFactor, 0.18F * distanceFactor);
    }

    /** 断空纳刀齐斩爆点：立即转入 2.5s 耳鸣低通舒展 + 空间金属尾韵，并优先播放 {@code terminus/dankong_sheathe_cut.ogg}。 */
    public static void triggerSheatheDetonation(Vec3 worldPos, float distanceFactor) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        if (distanceFactor >= 0.35F) {
            AudioSilencer.requestTinnitusRecovery(3, 44);
        }
        tinnitusTotalTicks = 48;
        tinnitusTicksRemaining = Math.max(tinnitusTicksRemaining, Math.round(48 * Mth.clamp(distanceFactor, 0.2F, 1.0F)));
        reverbTailTotalTicks = 28;
        reverbTailTicks = Math.max(reverbTailTicks, 28);

        playTerminusCueOrFallback(
                "dankong_sheathe_cut",
                worldPos,
                distanceFactor,
                SoundEvents.TRIDENT_THUNDER.value(), 0.62F, 1.55F,
                SoundEvents.GLASS_BREAK, 0.85F, 0.58F
        );
    }

    /** 刀体日常拔刀出鞘冷钢清鸣（{@code terminus/terminus_unsheathe.ogg}，内置 160ms 防滚轮狂切节流）。 */
    public static void triggerBladeUnsheathe(Vec3 worldPos) {
        if (worldPos == null) {
            return;
        }
        TerminusAudioBank.play3D("terminus_unsheathe", worldPos, 0.72F, 1.0F, 24.0, 64.0, 160L);
    }

    /** 刀体日常纳刀归鞘金属落锁（{@code terminus/terminus_sheathe.ogg}，内置 160ms 防滚轮狂切节流）。 */
    public static void triggerBladeSheathe(Vec3 worldPos) {
        if (worldPos == null) {
            return;
        }
        TerminusAudioBank.play3D("terminus_sheathe", worldPos, 0.68F, 1.0F, 24.0, 64.0, 160L);
    }

    /** 断空破门/瞬闪冷冽空间切音（{@code terminus/dankong_flash.ogg}，随连闪序号递进微移调）。 */
    public static void triggerDankongFlash(Vec3 worldPos, float distanceFactor, int strikeIndex) {
        if (distanceFactor <= 0.05F) {
            return;
        }
        reverbTailTotalTicks = 18;
        reverbTailTicks = Math.max(reverbTailTicks, 14);
        float oggPitch = Mth.clamp(0.95F + (strikeIndex % 6) * 0.045F, 0.92F, 1.22F);
        if (TerminusAudioBank.play3D("dankong_flash", worldPos, 0.88F * distanceFactor, oggPitch, 40.0, 128.0, 35L) != null) {
            return;
        }
        float pitch = Mth.clamp(1.42F + (strikeIndex % 5) * 0.08F, 1.25F, 1.92F);
        playTerminusCueOrFallback(
                "dankong_flash",
                worldPos,
                distanceFactor,
                SoundEvents.AMETHYST_CLUSTER_BREAK, 0.52F, pitch,
                SoundEvents.PLAYER_ATTACK_CRIT, 0.46F, 1.65F
        );
    }

    /** SE 2 裂界·神威活体/残骸非欧抽吸声场。 */
    public static void triggerWorldRiftTwist(Vec3 worldPos, float distanceFactor, float tension01, boolean playCue) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        float t = Mth.clamp(tension01, 0.0F, 1.0F);
        requestDimensionField((0.24F + 0.56F * t) * distanceFactor, (0.36F + 0.42F * t) * distanceFactor, 0.14F * t * distanceFactor);
        if (playCue) {
            reverbTailTotalTicks = 22;
            reverbTailTicks = Math.max(reverbTailTicks, 16);
            playTerminusCueOrFallback(
                    "world_rift_twist",
                    worldPos,
                    distanceFactor,
                    SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), 0.62F, 0.68F + 0.16F * t,
                    SoundEvents.AMETHYST_BLOCK_RESONATE, 0.55F, 0.56F + 0.24F * t
            );
        }
    }

    /** SE 2 裂界·神威临界拧断拍点。 */
    public static void triggerWorldRiftSnap(Vec3 worldPos, float distanceFactor, boolean linkage) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        if (distanceFactor >= 0.42F) {
            AudioSilencer.requestSilence(2);
        }
        tinnitusTotalTicks = 24;
        tinnitusTicksRemaining = Math.max(tinnitusTicksRemaining, Math.round((linkage ? 22 : 16) * Mth.clamp(distanceFactor, 0.25F, 1.0F)));
        reverbTailTotalTicks = 26;
        reverbTailTicks = Math.max(reverbTailTicks, 24);
        float volScale = linkage ? 0.78F : 0.96F;
        playTerminusCueOrFallback(
                "world_rift_snap",
                worldPos,
                distanceFactor,
                SoundEvents.WARDEN_SONIC_BOOM, 0.48F * volScale, 1.48F,
                SoundEvents.GLASS_BREAK, 0.72F * volScale, 0.64F
        );
    }

    /** SE 2 裂界·神威奇点归零内爆与弹性回弹尾韵。 */
    public static void triggerWorldRiftImplode(Vec3 worldPos, float distanceFactor, boolean linkage) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        reverbTailTotalTicks = 18;
        reverbTailTicks = Math.max(reverbTailTicks, 14);
        playTerminusCueOrFallback(
                "world_rift_implode",
                worldPos,
                distanceFactor,
                SoundEvents.SCULK_CATALYST_BLOOM, linkage ? 0.42F : 0.58F, 1.72F,
                SoundEvents.AMETHYST_BLOCK_CHIME, 0.40F, 1.88F
        );
    }

    /** SE 3 因果坍缩·时空裂痕初裂空间撕鸣。 */
    public static void triggerCausalityRiftOpen(Vec3 worldPos, float distanceFactor, float seedPhase) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        reverbTailTotalTicks = 18;
        reverbTailTicks = Math.max(reverbTailTicks, 12);
        Vec3 relayPos = resolveLongRangeRelay(worldPos);
        float jitter = (Math.abs(seedPhase) % 1.0F) * 0.14F;
        playTerminusCueOrFallback(
                "causality_rift_open",
                relayPos,
                distanceFactor,
                SoundEvents.GLASS_BREAK, 0.54F, 1.30F + jitter,
                SoundEvents.AMETHYST_CLUSTER_BREAK, 0.56F, 1.12F + jitter
        );
    }

    /** SE 3 因果坍缩喉心潮汐拉丝吞噬处决声景。 */
    public static void triggerCausalityDevour(Vec3 worldPos, float distanceFactor, float seedPhase) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        requestDimensionField(0.32F * distanceFactor, 0.48F * distanceFactor, 0.08F * distanceFactor);
        reverbTailTotalTicks = 22;
        reverbTailTicks = Math.max(reverbTailTicks, 18);
        Vec3 relayPos = resolveLongRangeRelay(worldPos);
        float jitter = (Math.abs(seedPhase) % 1.0F) * 0.14F;
        playTerminusCueOrFallback(
                "causality_devour",
                relayPos,
                distanceFactor,
                SoundEvents.AMETHYST_CLUSTER_BREAK, 0.68F, 1.42F + jitter,
                SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), 0.52F, 1.16F + jitter * 0.5F
        );
    }

    /** SE 3 因果坍缩裂痕合缝封刃轻鸣。 */
    public static void triggerCausalityClose(Vec3 worldPos, float distanceFactor, float seedPhase) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        Vec3 relayPos = resolveLongRangeRelay(worldPos);
        float jitter = (Math.abs(seedPhase) % 0.16F);
        playTerminusCueOrFallback(
                "causality_rift_close",
                relayPos,
                distanceFactor,
                SoundEvents.AMETHYST_BLOCK_CHIME, 0.44F, 1.80F + jitter,
                SoundEvents.SCULK_CATALYST_BLOOM, 0.34F, 1.76F
        );
    }

    /** SE 4 归墟回响·六芒偏折镜展开与弹幕吞噬声景。 */
    public static void triggerEchoDeflect(Vec3 worldPos, float distanceFactor, boolean projectileIntercepted) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        requestDimensionField(0.24F * distanceFactor, 0.42F * distanceFactor, 0.06F * distanceFactor);
        reverbTailTotalTicks = 16;
        reverbTailTicks = Math.max(reverbTailTicks, 12);
        playTerminusCueOrFallback(
                "echo_deflect",
                worldPos,
                distanceFactor,
                SoundEvents.AMETHYST_BLOCK_CHIME, projectileIntercepted ? 0.85F : 0.72F, projectileIntercepted ? 1.56F : 1.38F,
                SoundEvents.SHIELD_BLOCK.value(), 0.56F, 1.48F
        );
    }

    /** SE 4 归墟回响·因果溯源钉锁声景。 */
    public static void triggerEchoTraceLock(Vec3 worldPos, float distanceFactor) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        Vec3 relayPos = resolveLongRangeRelay(worldPos);
        playTerminusCueOrFallback(
                "echo_trace_lock",
                relayPos,
                distanceFactor,
                SoundEvents.END_PORTAL_FRAME_FILL, 0.60F, 1.62F,
                SoundEvents.AMETHYST_BLOCK_RESONATE, 0.58F, 1.72F
        );
    }

    /** SE 4 归墟回响·因果反斩瞬步与 2t 呼吸死寂爆发。 */
    public static void triggerEchoCounterSlash(Vec3 worldPos, float distanceFactor, boolean multiRiftLinkage) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        triggerSheatheSilence(2, distanceFactor);
        requestDimensionField(0.36F * distanceFactor, 0.62F * distanceFactor, 0.10F * distanceFactor);
        reverbTailTotalTicks = 24;
        reverbTailTicks = Math.max(reverbTailTicks, 20);
        Vec3 relayPos = resolveLongRangeRelay(worldPos);
        playTerminusCueOrFallback(
                "echo_counter_slash",
                relayPos,
                distanceFactor,
                SoundEvents.AMETHYST_CLUSTER_BREAK, multiRiftLinkage ? 0.88F : 0.76F, 1.52F,
                SoundEvents.TRIDENT_RIPTIDE_1.value(), 0.66F, 1.68F
        );
    }

    /** SE 5 幻影审判·千刃星流第一幕解离晶鸣。 */
    public static void triggerJudgementUnsheathe(Vec3 worldPos, float distanceFactor) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        playTerminusCueOrFallback(
                "judgement_unsheathe", worldPos, distanceFactor,
                SoundEvents.AMETHYST_BLOCK_CHIME, 1.15F, 1.24F,
                SoundEvents.AMETHYST_CLUSTER_BREAK, 0.72F, 1.72F
        );
    }

    /** SE 5 幻影审判离弦与阶梯裂变（stage: 0=离弦, 1=子刃裂变, 2=追踪刃裂变）。 */
    public static void triggerJudgementSplit(Vec3 worldPos, float distanceFactor, int stage, boolean riftLinked) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        Vec3 relay = resolveLongRangeRelay(worldPos);
        if (stage == 0) {
            playTerminusCueOrFallback(
                    "judgement_launch", relay, distanceFactor,
                    SoundEvents.TRIDENT_RIPTIDE_1.value(), 0.92F, 1.62F, null, 0.0F, 1.0F
            );
        } else if (stage == 1) {
            playTerminusCueOrFallback(
                    "judgement_split_sub", relay, distanceFactor,
                    SoundEvents.AMETHYST_BLOCK_CHIME, 1.08F, riftLinked ? 1.62F : 1.48F,
                    SoundEvents.GLASS_BREAK, 0.48F, 1.82F
            );
        } else {
            playTerminusCueOrFallback(
                    "judgement_split_tracker", relay, distanceFactor,
                    SoundEvents.AMETHYST_BLOCK_CHIME, 1.12F, 1.82F,
                    SoundEvents.AMETHYST_CLUSTER_PLACE, 0.62F, 1.92F
            );
        }
    }

    /** SE 5 幻影审判星牢合围与 48~56t 临界收弦抽气（末尾 2t 切入极短死寂呼吸拍）。 */
    public static void triggerJudgementCageCompress(Vec3 worldPos, float distanceFactor, float tension01, boolean playCue, boolean silenceBeat) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        float t = Mth.clamp(tension01, 0.0F, 1.0F);
        requestDimensionField((0.20F + 0.62F * t) * distanceFactor, (0.30F + 0.42F * t) * distanceFactor, 0.10F * t * distanceFactor);
        if (silenceBeat && distanceFactor >= 0.42F) {
            AudioSilencer.requestSilence(2);
            requestDimensionField(0.88F * distanceFactor, 0.60F * distanceFactor, 0.14F * distanceFactor);
        }
        if (playCue) {
            Vec3 relay = resolveLongRangeRelay(worldPos);
            playTerminusCueOrFallback(
                    "judgement_cage", relay, distanceFactor,
                    t < 0.35F ? SoundEvents.BEACON_ACTIVATE : SoundEvents.CROSSBOW_LOADING_END.value(), 0.95F, t < 0.35F ? 1.28F : 1.54F,
                    SoundEvents.AMETHYST_BLOCK_RESONATE, 1.08F, 1.18F + 0.56F * t
            );
        }
    }

    /** SE 5 幻影审判 56t 齐爆斩绝（含连发衰减）。 */
    public static void triggerJudgementDetonate(Vec3 worldPos, float distanceFactor, float screenAttenuation, int targetCount) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        float gain = Mth.clamp(distanceFactor * (0.50F + 0.50F * screenAttenuation), 0.0F, 1.0F);
        float boost = Math.min(1.45F, 1.0F + targetCount * 0.04F);
        reverbTailTotalTicks = 24;
        reverbTailTicks = Math.max(reverbTailTicks, 20);
        if (gain >= 0.45F) {
            tinnitusTotalTicks = 18;
            tinnitusTicksRemaining = Math.max(tinnitusTicksRemaining, Math.round(14 * screenAttenuation));
        }
        Vec3 relay = resolveLongRangeRelay(worldPos);
        playTerminusCueOrFallback(
                "judgement_detonate", relay, gain,
                SoundEvents.GLASS_BREAK, 1.18F * boost, 0.58F,
                SoundEvents.TRIDENT_THUNDER.value(), 0.54F * boost, 1.72F
        );
        playTerminusCueOrFallback(
                "judgement_detonate_layer", relay, gain * 0.85F,
                SoundEvents.PLAYER_ATTACK_SWEEP, 1.10F, 0.72F,
                SoundEvents.AMETHYST_CLUSTER_BREAK, 0.95F, 1.48F
        );
    }

    /** SE 5 幻影审判 7.5t 二段碎镜咔嚓崩落音。 */
    public static void triggerJudgementShatterSnap(Vec3 worldPos, float distanceFactor) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        Vec3 relay = resolveLongRangeRelay(worldPos);
        playTerminusCueOrFallback(
                "judgement_snap", relay, distanceFactor,
                SoundEvents.GLASS_BREAK, 1.12F, 1.34F,
                SoundEvents.AMETHYST_BLOCK_BREAK, 1.02F, 1.58F
        );
    }

    /** SE 5 幻影审判百刃倒流归鞘与落位晶鸣。 */
    public static void triggerJudgementRecall(Vec3 worldPos, float distanceFactor, boolean arrive) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        if (!arrive) {
            playTerminusCueOrFallback(
                    "judgement_recall", worldPos, distanceFactor,
                    SoundEvents.TRIDENT_RETURN, 0.98F, 1.38F, null, 0.0F, 1.0F
            );
        } else {
            playTerminusCueOrFallback(
                    "judgement_recall_arrive", worldPos, distanceFactor,
                    SoundEvents.AMETHYST_BLOCK_CHIME, 1.02F, 1.38F,
                    SoundEvents.AMETHYST_BLOCK_RESONATE, 0.62F, 1.82F
            );
        }
    }

    /** SE 6 虚无权域持续维度声场（展开/编目/扫描低通闷响 + 金属空间混响）。 */
    public static void sustainVoidDominionField(float insideFactor, float intensity) {
        float f = Mth.clamp(insideFactor * intensity, 0.0F, 1.0F);
        if (f <= 0.02F) {
            return;
        }
        requestDimensionField(0.58F * f, 0.52F * f, 0.08F * f);
    }

    /** SE 6 虚无权域第一幕：领域展开落锁。 */
    public static void triggerVoidDominionOpen(Vec3 worldPos, float distanceFactor) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        Vec3 relay = resolveLongRangeRelay(worldPos);
        reverbTailTotalTicks = 28;
        reverbTailTicks = Math.max(reverbTailTicks, 24);
        playTerminusCueOrFallback(
                "void_dominion_open", relay, distanceFactor,
                SoundEvents.CONDUIT_ACTIVATE, 1.05F, 0.48F,
                SoundEvents.BEACON_ACTIVATE, 0.72F, 1.58F
        );
    }

    /** SE 6 虚无权域第二幕：万象编目扫描脉冲。 */
    public static void triggerVoidDominionCatalog(Vec3 worldPos, float distanceFactor) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        Vec3 relay = resolveLongRangeRelay(worldPos);
        playTerminusCueOrFallback(
                "void_dominion_catalog", relay, distanceFactor,
                SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.68F, 1.46F,
                SoundEvents.BEACON_POWER_SELECT, 0.46F, 1.72F
        );
    }

    /** SE 6 虚无权域第三幕：球形删档波前启扫。 */
    public static void triggerVoidDominionSweep(Vec3 worldPos, float distanceFactor) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        Vec3 relay = resolveLongRangeRelay(worldPos);
        playTerminusCueOrFallback(
                "void_dominion_sweep", relay, distanceFactor,
                SoundEvents.TRIDENT_RIPTIDE_1.value(), 0.90F, 0.56F,
                SoundEvents.BEACON_POWER_SELECT, 0.58F, 1.88F
        );
    }

    /** SE 6 虚无权域单目标删档刻蚀滴答。 */
    public static void triggerVoidDominionRedact(Vec3 worldPos, float distanceFactor, float pitchJitter) {
        if (distanceFactor <= 0.06F) {
            return;
        }
        Vec3 relay = resolveLongRangeRelay(worldPos);
        playTerminusCueOrFallback(
                "void_dominion_redact", relay, distanceFactor,
                SoundEvents.UI_BUTTON_CLICK.value(), 0.44F, 1.52F + pitchJitter * 0.42F,
                SoundEvents.AMETHYST_BLOCK_BREAK, 0.24F, 1.78F + pitchJitter * 0.24F
        );
    }

    /** SE 6 虚无权域第四幕：奇点螺旋坍缩抽吸。 */
    public static void triggerVoidDominionCollapse(Vec3 worldPos, float distanceFactor) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        requestDimensionField(0.84F * distanceFactor, 0.68F * distanceFactor, 0.16F * distanceFactor);
        Vec3 relay = resolveLongRangeRelay(worldPos);
        playTerminusCueOrFallback(
                "void_dominion_collapse", relay, distanceFactor,
                SoundEvents.BEACON_DEACTIVATE, 0.96F, 0.44F,
                SoundEvents.WARDEN_SONIC_BOOM, 0.88F, 0.52F
        );
    }

    /** SE 6 虚无权域 CRT 关机归零 + 4 tick 绝对死寂呼吸拍。 */
    public static void triggerVoidDominionCrtZero(Vec3 worldPos, float distanceFactor, boolean applySilence) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        if (applySilence && distanceFactor >= 0.35F) {
            AudioSilencer.requestSilence(4);
            requestDimensionField(0.96F * distanceFactor, 0.20F * distanceFactor, 0.22F * distanceFactor);
        }
        Vec3 relay = resolveLongRangeRelay(worldPos);
        playTerminusCueOrFallback(
                "void_crt_zero", relay, distanceFactor,
                SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), 0.82F, 1.62F,
                SoundEvents.AMETHYST_BLOCK_CHIME, 0.68F, 1.94F
        );
    }

    /** SE 6 虚无权域第五幕：现实重绘声场优雅回升。 */
    public static void triggerVoidDominionRestore(Vec3 worldPos, float distanceFactor) {
        if (distanceFactor <= 0.04F) {
            return;
        }
        reverbTailTotalTicks = 20;
        reverbTailTicks = Math.max(reverbTailTicks, 14);
        Vec3 relay = resolveLongRangeRelay(worldPos);
        playTerminusCueOrFallback(
                "void_dominion_restore", relay, distanceFactor,
                SoundEvents.AMETHYST_BLOCK_CHIME, 0.48F, 1.24F,
                SoundEvents.BEACON_POWER_SELECT, 0.30F, 1.32F
        );
    }

    /** 远程 Shift 狙杀（14..72 格）时沿原方向拉近虚拟声源以绕过原版 16 格硬听距衰减，同时保留真实三维方位感。 */
    private static Vec3 resolveLongRangeRelay(Vec3 worldPos) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
            return worldPos;
        }
        Vec3 camPos = mc.gameRenderer.getMainCamera().position();
        Vec3 delta = worldPos.subtract(camPos);
        double dist = delta.length();
        if (dist > 14.0 && dist <= 72.0) {
            return camPos.add(delta.scale(6.0 / dist));
        }
        return worldPos;
    }

    /**
     * 播放 {@code assets/annihilationbladeex/sounds/terminus/<cue>.ogg} 高清外部母带；
     * 若外部文件缺失或损坏，自动无痛回退至精调原版复合声景。
     */
    private static void playTerminusCueOrFallback(
            String cueName,
            Vec3 pos,
            float distanceFactor,
            SoundEvent primaryFallback, float primaryVol, float primaryPitch,
            @Nullable SoundEvent layerFallback, float layerVol, float layerPitch
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        float gain = Mth.clamp(distanceFactor, 0.0F, 1.0F);
        if (tryPlayExternalCue(cueName, pos, gain)) {
            return;
        }
        mc.level.playLocalSound(pos.x, pos.y, pos.z, primaryFallback, SoundSource.PLAYERS, primaryVol * gain, primaryPitch, false);
        if (layerFallback != null) {
            mc.level.playLocalSound(pos.x, pos.y, pos.z, layerFallback, SoundSource.PLAYERS, layerVol * gain, layerPitch, false);
        }
    }

    /** 将逻辑槽位映射至 {@link TerminusAudioBank} 中的 42 组母带并应用合理音高、增益与高频防刷屏节流。 */
    private static boolean tryPlayExternalCue(String cueName, Vec3 pos, float gain) {
        return switch (cueName) {
            case "judgement_split_sub" -> TerminusAudioBank.play3D("judgement_launch", pos, gain * 0.84F, 1.18F, 48.0, 140.0, 50L) != null;
            case "judgement_split_tracker" -> TerminusAudioBank.play3D("judgement_launch", pos, gain * 0.78F, 1.36F, 48.0, 140.0, 50L) != null;
            case "judgement_detonate_layer" -> TerminusAudioBank.hasClip("judgement_detonate");
            case "judgement_recall_arrive" -> {
                if (TerminusAudioBank.hasClip("judgement_recall")) {
                    TerminusAudioBank.play3D("terminus_sheathe", pos, gain * 0.42F, 1.10F, 36.0, 96.0, 80L);
                    yield true;
                }
                yield false;
            }
            case "void_dominion_redact" -> {
                float p = 0.92F + (float) ((System.nanoTime() & 0xFFL) / 255.0) * 0.24F;
                yield TerminusAudioBank.play3D("void_dominion_redact", pos, gain * 0.68F, p, 42.0, 128.0, 32L) != null;
            }
            case "dankong_sheathe_cut", "judgement_detonate", "world_rift_snap", "echo_counter_slash" ->
                    TerminusAudioBank.play3D(cueName, pos, gain * 1.04F, 1.0F, 56.0, 180.0, 30L) != null;
            case "void_crt_zero" -> TerminusAudioBank.play3D(cueName, pos, gain * 0.96F, 1.0F, 56.0, 180.0, 50L) != null;
            default -> TerminusAudioBank.play3D(cueName, pos, gain * 0.90F, 1.0F, 48.0, 150.0, 40L) != null;
        };
    }

    public static void onResourceReload() {
        // 外部音库重载统一由 AudioEngine -> TerminusAudioBank.onResourceReload 统筹
    }

    public static void resetState() {
        pendingLowpassMix = 0.0F;
        pendingReverbMix = 0.0F;
        pendingPitchDrop = 0.0F;
        targetLowpassMix = 0.0F;
        targetReverbMix = 0.0F;
        targetPitchDrop = 0.0F;
        tinnitusTicksRemaining = 0;
        reverbTailTicks = 0;
    }

    public static boolean isEfxAvailable() {
        return efxAvailable;
    }

    public static String statusTag() {
        String efx = efxAvailable
                ? String.format("EFX(lp=%.2f,rv=%.2f,src=%d)", currentLowpassMix, currentReverbMix, ACTIVE_SOURCES.size())
                : "SILENCER_FALLBACK";
        return efx + "/" + TerminusAudioBank.statusTag();
    }
}
