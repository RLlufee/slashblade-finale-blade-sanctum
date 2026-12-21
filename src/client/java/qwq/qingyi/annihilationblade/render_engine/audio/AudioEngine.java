package qwq.qingyi.annihilationblade.render_engine.audio;

import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.registry.ModSounds;

/**
 * 星穹引擎全量外部 {@code .ogg} 听觉资产调度入口（9 组专业 {@code .ogg} + 通用 247 槽静态与流式调度接口）。
 * <p>
 * 音频解码委托给 {@link OggAudioLoader}（通过原版 {@code ResourceManager} 读取，支持资源包与 {@code F3+T} 热重载），
 * 流式 OpenAL 播放器委托给 {@link MemoryAudioStream}（保留 360m 远距平滑衰减、0 帧刀切硬停、动态包络与无爆音淡出）。
 */
public final class AudioEngine {
    private static final int TOTAL_CLIPS = 9;

    private static final AtomicBoolean LOAD_STARTED = new AtomicBoolean(false);
    private static final Set<Runnable> RELOAD_LISTENERS = ConcurrentHashMap.newKeySet();

    public static void registerReloadListener(Runnable listener) {
        if (listener != null) {
            RELOAD_LISTENERS.add(listener);
        }
    }

    private static volatile boolean loadedReady;
    private static volatile boolean loadFailed;
    private static volatile int loadedClipCount;

    @Nullable private static volatile OggAudioLoader.AudioClip clipInhale;
    @Nullable private static volatile OggAudioLoader.AudioClip clipBoom;
    @Nullable private static volatile OggAudioLoader.AudioClip clipDrone;
    @Nullable private static volatile OggAudioLoader.AudioClip clipSeal;
    @Nullable private static volatile OggAudioLoader.AudioClip clipCutsceneScore;
    @Nullable private static volatile OggAudioLoader.AudioClip clipCutsceneWarp;
    @Nullable private static volatile OggAudioLoader.AudioClip clipCutsceneBreach;
    @Nullable private static volatile OggAudioLoader.AudioClip clipBlackHoleEnter;
    @Nullable private static volatile OggAudioLoader.AudioClip clipBlackHoleInteriorDrone;

    private static final Set<MemoryAudioStream.ControllableStreamInstance> ACTIVE_STREAMS = ConcurrentHashMap.newKeySet();

    private AudioEngine() {
    }

    /** 外部可控的音频句柄（同时支持流式动态包络/淡出与 247 槽静态单发音停止）。 */
    public static final class Handle {
        @Nullable private final MemoryAudioStream.ControllableStreamInstance streamInstance;
        @Nullable private final SoundInstance staticInstance;
        private volatile boolean staticStopped;

        private Handle(@Nullable MemoryAudioStream.ControllableStreamInstance instance) {
            this.streamInstance = instance;
            this.staticInstance = null;
        }

        private Handle(@Nullable SoundInstance staticInstance, boolean isStatic) {
            this.streamInstance = null;
            this.staticInstance = isStatic ? staticInstance : null;
        }

        /** 更新音频实例的实时包络倍率（0.0..1.0，用于过场绝对死寂抽空、余韵与视界氛围渐入渐出）。 */
        public void setEnvelope(float gain01) {
            if (this.streamInstance != null) {
                this.streamInstance.setEnvelope(gain01);
            }
        }

        /** 立即停止并移出 OpenAL 播放队列（用于 SA 真空倒吸硬切或打断取消）。 */
        public void stopNow() {
            if (this.streamInstance != null) {
                this.streamInstance.requestHardStop();
                try {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.getSoundManager() != null) {
                        mc.getSoundManager().stop(this.streamInstance);
                    }
                } catch (Throwable ignored) {
                }
            } else if (this.staticInstance != null && !this.staticStopped) {
                this.staticStopped = true;
                try {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.getSoundManager() != null) {
                        mc.getSoundManager().stop(this.staticInstance);
                    }
                } catch (Throwable ignored) {
                }
            }
        }

        /** 双级平滑余弦淡出并停止（流式音 0~50ms 余弦淡出；静态音立即停止）。 */
        public void fadeOutAndStop(float fadeSec) {
            if (this.streamInstance != null) {
                this.streamInstance.requestSmoothFadeOut(fadeSec);
            } else if (this.staticInstance != null) {
                this.stopNow();
            }
        }

        public boolean isStopped() {
            if (this.streamInstance != null) {
                return this.streamInstance.isStopped();
            }
            if (this.staticInstance != null) {
                if (this.staticStopped) {
                    return true;
                }
                Minecraft mc = Minecraft.getInstance();
                return mc == null || mc.getSoundManager() == null || !mc.getSoundManager().isActive(this.staticInstance);
            }
            return true;
        }
    }

    /** 异步预解码全部 9 组外部 {@code .ogg} 资产（线程安全且仅执行一次，总解码缓存 ~14 MiB）。 */
    public static void ensurePrebakedAsync() {
        if (loadedReady || loadFailed || !LOAD_STARTED.compareAndSet(false, true)) {
            return;
        }
        Thread worker = new Thread(() -> {
            try {
                int ok = 0;
                clipInhale = OggAudioLoader.loadOgg("vacuum_inhale");
                if (clipInhale != null) ok++;
                clipBoom = OggAudioLoader.loadOgg("gravitic_boom");
                if (clipBoom != null) ok++;
                clipDrone = OggAudioLoader.loadOgg("aftermath_drone");
                if (clipDrone != null) ok++;
                clipSeal = OggAudioLoader.loadOgg("horizon_seal");
                if (clipSeal != null) ok++;
                clipCutsceneScore = OggAudioLoader.loadOgg("cutscene_score");
                if (clipCutsceneScore != null) ok++;
                clipCutsceneWarp = OggAudioLoader.loadOgg("cutscene_warp");
                if (clipCutsceneWarp != null) ok++;
                clipCutsceneBreach = OggAudioLoader.loadOgg("cutscene_breach");
                if (clipCutsceneBreach != null) ok++;
                clipBlackHoleEnter = OggAudioLoader.loadOgg("blackhole_enter");
                if (clipBlackHoleEnter != null) ok++;
                clipBlackHoleInteriorDrone = OggAudioLoader.loadOgg("blackhole_interior_drone");
                if (clipBlackHoleInteriorDrone != null) ok++;
                loadedClipCount = ok;
                loadedReady = ok > 0;
                loadFailed = ok == 0;
            } catch (Throwable error) {
                loadFailed = true;
                AnnihilationBladeex.LOGGER.warn(
                        "[Stellaris Audio] External .ogg preload failed, falling back to vanilla sounds: {}",
                        error.toString()
                );
            }
        }, "Stellaris-OGG-Loader");
        worker.setDaemon(true);
        worker.setPriority(Thread.NORM_PRIORITY - 1);
        worker.start();
    }

    /** {@code F3+T} 资源重载钩子：停止活跃流、清空旧解码缓存并重新自生效资源包加载 {@code .ogg}。 */
    public static void onResourceReload() {
        stopAllLoops();
        DimensionAcousticDirector.onResourceReload();
        TerminusAudioBank.onResourceReload();
        for (Runnable listener : RELOAD_LISTENERS) {
            listener.run();
        }
        clipInhale = null;
        clipBoom = null;
        clipDrone = null;
        clipSeal = null;
        clipCutsceneScore = null;
        clipCutsceneWarp = null;
        clipCutsceneBreach = null;
        clipBlackHoleEnter = null;
        clipBlackHoleInteriorDrone = null;
        loadedClipCount = 0;
        loadedReady = false;
        loadFailed = false;
        LOAD_STARTED.set(false);
        ensurePrebakedAsync();
    }

    public static boolean isReady() {
        return loadedReady;
    }

    public static int activeStreamCount() {
        pruneStoppedStreams();
        return ACTIVE_STREAMS.size();
    }

    public static String statusTag() {
        if (loadFailed) {
            return "FALLBACK";
        }
        if (!loadedReady) {
            return LOAD_STARTED.get() ? "LOADING" : "LAZY";
        }
        return "OGG(" + loadedClipCount + "/" + TOTAL_CLIPS + ",act=" + activeStreamCount() + ")";
    }

    /** 播放 SA 真空倒吸音（1.30s 指数加速低频抽气，于 545t 绝对死寂瞬间精准刀切截断）。 */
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
        float initialDistGain = MemoryAudioStream.distanceGain(dist, 64.0, 260.0) * clampedGain;
        if (initialDistGain <= 0.02F) {
            return new Handle(null);
        }
        OggAudioLoader.AudioClip clip = ensureClipInhale();
        if (clip == null) {
            mc.level.playLocalSound(worldPos.x, worldPos.y, worldPos.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.72F * initialDistGain, 0.56F, false);
            return new Handle(null);
        }
        return startStream(ModSounds.STELLARIS_VACUUM_INHALE, clip, worldPos, clampedGain * 1.05F, false, 64.0, 260.0);
    }

    /** 播放 SA 音速延迟地震弹级重力低频震爆（360m 物理距离衰减）。 */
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
        float initialDistGain = MemoryAudioStream.distanceGain(dist, 84.0, 360.0) * clampedGain;
        if (initialDistGain <= 0.02F) {
            return new Handle(null);
        }
        OggAudioLoader.AudioClip clip = ensureClipBoom();
        if (clip == null) {
            mc.level.playLocalSound(worldPos.x, worldPos.y, worldPos.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.15F * initialDistGain, 0.42F, false);
            return new Handle(null);
        }
        return startStream(ModSounds.STELLARIS_GRAVITIC_BOOM, clip, worldPos, clampedGain * 1.15F, false, 84.0, 360.0);
    }

    /** 播放过场 Act V 0ms 卡冈图雅黑洞破壳创生无距离衰减地震弹重力震爆。 */
    public static Handle playGraviticBoomHeadless(float gainScale) {
        ensurePrebakedAsync();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return new Handle(null);
        }
        float clampedGain = Mth.clamp(gainScale, 0.0F, 1.4F);
        if (clampedGain <= 0.01F) {
            return new Handle(null);
        }
        OggAudioLoader.AudioClip clip = ensureClipBoom();
        if (clip == null) {
            return new Handle(null);
        }
        return startHeadlessStream(ModSounds.STELLARIS_GRAVITIC_BOOM, clip, clampedGain * 1.08F, false);
    }

    /** 启动 SA 战后 30s 余韵无缝循环深空低频氛围音（由 {@code VacuumAftermathFx} 驱动包络淡入淡出）。 */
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
        OggAudioLoader.AudioClip clip = ensureClipDrone();
        if (clip == null) {
            return new Handle(null);
        }
        return startStream(ModSounds.STELLARIS_AFTERMATH_DRONE, clip, worldPos, Mth.clamp(baseGain, 0.05F, 1.2F), true, 68.0, 300.0);
    }

    /** 播放 SA 战后 30.0s 陨坑视界闭合终瞬的星穹水晶收官和弦。 */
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
        float initialDistGain = MemoryAudioStream.distanceGain(dist, 64.0, 260.0) * clampedGain;
        if (initialDistGain <= 0.02F) {
            return new Handle(null);
        }
        OggAudioLoader.AudioClip clip = ensureClipSeal();
        if (clip == null) {
            mc.level.playLocalSound(worldPos.x, worldPos.y, worldPos.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.85F * initialDistGain, 0.92F, false);
            return new Handle(null);
        }
        return startStream(ModSounds.STELLARIS_HORIZON_SEAL, clip, worldPos, clampedGain * 0.95F, false, 64.0, 260.0);
    }

    /** 播放 SA 导演过场 33.08s 立体声电影钢琴交响主配乐（同时覆盖 23.0s 实战与 28.0s 慢赏）。 */
    public static Handle playCutsceneScore(boolean slowMotion, float gainScale) {
        ensurePrebakedAsync();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return new Handle(null);
        }
        float clampedGain = Mth.clamp(gainScale, 0.0F, 1.35F);
        if (clampedGain <= 0.01F) {
            return new Handle(null);
        }
        OggAudioLoader.AudioClip clip = ensureClipCutsceneScore();
        if (clip == null) {
            return new Handle(null);
        }
        return startHeadlessStream(ModSounds.STELLARIS_CUTSCENE_SCORE, clip, clampedGain * 0.94F, false);
    }

    /** 播放过场短特效：超光速跃迁 / 球形虫洞穿喉 / 5C 冲云回场。 */
    public static Handle playCutsceneWarp(float gainScale) {
        ensurePrebakedAsync();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return new Handle(null);
        }
        float clampedGain = Mth.clamp(gainScale, 0.0F, 1.4F);
        if (clampedGain <= 0.01F) {
            return new Handle(null);
        }
        OggAudioLoader.AudioClip clip = ensureClipCutsceneWarp();
        if (clip == null) {
            return new Handle(null);
        }
        return startHeadlessStream(ModSounds.STELLARIS_CUTSCENE_WARP, clip, clampedGain * 0.96F, false);
    }

    /** 播放过场短特效：Act IV 4B 日食钻戒破核 / 4C 真空泡壁撞穿相机晶体破壁。 */
    public static Handle playCutsceneBreach(float gainScale) {
        ensurePrebakedAsync();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return new Handle(null);
        }
        float clampedGain = Mth.clamp(gainScale, 0.0F, 1.4F);
        if (clampedGain <= 0.01F) {
            return new Handle(null);
        }
        OggAudioLoader.AudioClip clip = ensureClipCutsceneBreach();
        if (clip == null) {
            return new Handle(null);
        }
        return startHeadlessStream(ModSounds.STELLARIS_CUTSCENE_BREACH, clip, clampedGain * 1.00F, false);
    }

    /** 播放黑洞事件视界潜入瞬间的跨膜深渊重击音。 */
    public static Handle playBlackHoleEnter(float gainScale) {
        ensurePrebakedAsync();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return new Handle(null);
        }
        float clampedGain = Mth.clamp(gainScale, 0.0F, 1.4F);
        if (clampedGain <= 0.01F) {
            return new Handle(null);
        }
        OggAudioLoader.AudioClip clip = ensureClipBlackHoleEnter();
        if (clip == null) {
            return new Handle(null);
        }
        return startHeadlessStream(ModSounds.STELLARIS_BLACKHOLE_ENTER, clip, clampedGain * 0.96F, false);
    }

    /** 启动黑洞事件视界内部黑曜圣殿 18.0s 无缝循环深渊氛围音。 */
    public static Handle startBlackHoleInteriorDrone(float baseGain) {
        ensurePrebakedAsync();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return new Handle(null);
        }
        float clampedGain = Mth.clamp(baseGain, 0.05F, 1.2F);
        OggAudioLoader.AudioClip clip = ensureClipBlackHoleInteriorDrone();
        if (clip == null) {
            return new Handle(null);
        }
        return startHeadlessStream(ModSounds.STELLARIS_BLACKHOLE_INTERIOR_DRONE, clip, clampedGain, true);
    }

    /** 通用 247 槽静态缓冲 3D 单发音播放入口（突破 8 槽流式上限与 16 格静音墙，支持真 3D 方位与音高微调）。 */
    public static Handle playStaticSound3D(
            @Nullable SoundEvent event,
            @Nullable Vec3 worldPos,
            float gainScale,
            float pitch,
            double halfDist,
            double maxDist
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (event == null || worldPos == null || mc == null || mc.level == null || mc.player == null || mc.getSoundManager() == null) {
            return new Handle(null);
        }
        double dist = mc.player.position().distanceTo(worldPos);
        if (dist > maxDist + 16.0) {
            return new Handle(null);
        }
        float distGain = MemoryAudioStream.distanceGain(dist, halfDist, maxDist);
        float finalGain = Mth.clamp(gainScale * distGain, 0.0F, 1.0F);
        if (finalGain <= 0.015F) {
            return new Handle(null);
        }
        MemoryAudioStream.StaticClipSoundInstance inst = new MemoryAudioStream.StaticClipSoundInstance(
                event, worldPos, finalGain, pitch, false
        );
        try {
            mc.getSoundManager().play(inst);
        } catch (Throwable error) {
            AnnihilationBladeex.LOGGER.warn("[AudioEngine] Failed to play static 3D sound {}: {}", event.location(), error.toString());
            return new Handle(null);
        }
        return new Handle(inst, true);
    }

    /** 通用 247 槽静态缓冲无方向立体声单发音播放入口（专用于过场瞬态叠层与调试试听）。 */
    public static Handle playStaticSoundHeadless(@Nullable SoundEvent event, float gainScale, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        if (event == null || mc == null || mc.level == null || mc.player == null || mc.getSoundManager() == null) {
            return new Handle(null);
        }
        float finalGain = Mth.clamp(gainScale, 0.0F, 1.0F);
        if (finalGain <= 0.015F) {
            return new Handle(null);
        }
        MemoryAudioStream.StaticClipSoundInstance inst = new MemoryAudioStream.StaticClipSoundInstance(
                event, null, finalGain, pitch, true
        );
        try {
            mc.getSoundManager().play(inst);
        } catch (Throwable error) {
            AnnihilationBladeex.LOGGER.warn("[AudioEngine] Failed to play static headless sound {}: {}", event.location(), error.toString());
            return new Handle(null);
        }
        return new Handle(inst, true);
    }

    /** 通用流式外部 {@code .ogg} 播放入口（供湮灭之刃等模块播放自定义已解码母带，支持 0 爆音淡出）。 */
    public static Handle playExternalClip(@Nullable OggAudioLoader.AudioClip clip, float gainScale, boolean looping) {
        return playExternalClipHeadless(ModSounds.STELLARIS_CUTSCENE_SCORE, clip, gainScale, 1.0F, looping);
    }

    /** 通用无距离衰减立体声外部 {@code .ogg} 播放入口（支持专属 SoundEvent 与音高微调）。 */
    public static Handle playExternalClipHeadless(
            @Nullable SoundEvent event,
            @Nullable OggAudioLoader.AudioClip clip,
            float gainScale,
            float pitch,
            boolean looping
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (event == null || clip == null || mc == null || mc.level == null || mc.player == null) {
            return new Handle(null);
        }
        float clampedGain = Mth.clamp(gainScale, 0.03F, 1.45F);
        return startHeadlessStream(event, clip, clampedGain, pitch, looping);
    }

    /** 通用 3D 物理远距平滑衰减外部 {@code .ogg} 播放入口（突破原版 16 格静音墙，支持音高微调）。 */
    public static Handle playExternalClip3D(
            @Nullable SoundEvent event,
            @Nullable OggAudioLoader.AudioClip clip,
            Vec3 worldPos,
            float gainScale,
            float pitch,
            boolean looping,
            double halfDist,
            double maxDist
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (event == null || clip == null || worldPos == null || mc == null || mc.level == null || mc.player == null) {
            return new Handle(null);
        }
        double dist = mc.player.position().distanceTo(worldPos);
        if (dist > maxDist + 16.0) {
            return new Handle(null);
        }
        float clampedGain = Mth.clamp(gainScale, 0.03F, 1.50F);
        float initialDistGain = MemoryAudioStream.distanceGain(dist, halfDist, maxDist) * clampedGain;
        if (initialDistGain <= 0.015F && !looping) {
            return new Handle(null);
        }
        return startStream(event, clip, worldPos, clampedGain, pitch, looping, halfDist, maxDist);
    }

    /** 立即停止所有正在播放的星穹流式音频（切维度、登出、调试清理或资源重载时调用）。 */
    public static void stopAllLoops() {
        Minecraft mc = Minecraft.getInstance();
        Iterator<MemoryAudioStream.ControllableStreamInstance> it = ACTIVE_STREAMS.iterator();
        while (it.hasNext()) {
            MemoryAudioStream.ControllableStreamInstance inst = it.next();
            inst.requestHardStop();
            try {
                if (mc != null && mc.getSoundManager() != null) {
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

    @Nullable
    private static OggAudioLoader.AudioClip ensureClipInhale() {
        OggAudioLoader.AudioClip c = clipInhale;
        if (c == null && !loadFailed) {
            c = OggAudioLoader.loadOgg("vacuum_inhale");
            clipInhale = c;
        }
        return c;
    }

    @Nullable
    private static OggAudioLoader.AudioClip ensureClipBoom() {
        OggAudioLoader.AudioClip c = clipBoom;
        if (c == null && !loadFailed) {
            c = OggAudioLoader.loadOgg("gravitic_boom");
            clipBoom = c;
        }
        return c;
    }

    @Nullable
    private static OggAudioLoader.AudioClip ensureClipDrone() {
        OggAudioLoader.AudioClip c = clipDrone;
        if (c == null && !loadFailed) {
            c = OggAudioLoader.loadOgg("aftermath_drone");
            clipDrone = c;
        }
        return c;
    }

    @Nullable
    private static OggAudioLoader.AudioClip ensureClipSeal() {
        OggAudioLoader.AudioClip c = clipSeal;
        if (c == null && !loadFailed) {
            c = OggAudioLoader.loadOgg("horizon_seal");
            clipSeal = c;
        }
        return c;
    }

    @Nullable
    private static OggAudioLoader.AudioClip ensureClipCutsceneScore() {
        OggAudioLoader.AudioClip c = clipCutsceneScore;
        if (c == null && !loadFailed) {
            c = OggAudioLoader.loadOgg("cutscene_score");
            clipCutsceneScore = c;
        }
        return c;
    }

    @Nullable
    private static OggAudioLoader.AudioClip ensureClipCutsceneWarp() {
        OggAudioLoader.AudioClip c = clipCutsceneWarp;
        if (c == null && !loadFailed) {
            c = OggAudioLoader.loadOgg("cutscene_warp");
            clipCutsceneWarp = c;
        }
        return c;
    }

    @Nullable
    private static OggAudioLoader.AudioClip ensureClipCutsceneBreach() {
        OggAudioLoader.AudioClip c = clipCutsceneBreach;
        if (c == null && !loadFailed) {
            c = OggAudioLoader.loadOgg("cutscene_breach");
            clipCutsceneBreach = c;
        }
        return c;
    }

    @Nullable
    private static OggAudioLoader.AudioClip ensureClipBlackHoleEnter() {
        OggAudioLoader.AudioClip c = clipBlackHoleEnter;
        if (c == null && !loadFailed) {
            c = OggAudioLoader.loadOgg("blackhole_enter");
            clipBlackHoleEnter = c;
        }
        return c;
    }

    @Nullable
    private static OggAudioLoader.AudioClip ensureClipBlackHoleInteriorDrone() {
        OggAudioLoader.AudioClip c = clipBlackHoleInteriorDrone;
        if (c == null && !loadFailed) {
            c = OggAudioLoader.loadOgg("blackhole_interior_drone");
            clipBlackHoleInteriorDrone = c;
        }
        return c;
    }

    private static Handle startStream(
            SoundEvent event,
            OggAudioLoader.AudioClip clip,
            Vec3 worldPos,
            float baseGain,
            boolean looping,
            double halfDist,
            double maxDist
    ) {
        return startStream(event, clip, worldPos, baseGain, 1.0F, looping, halfDist, maxDist);
    }

    private static Handle startStream(
            SoundEvent event,
            OggAudioLoader.AudioClip clip,
            Vec3 worldPos,
            float baseGain,
            float pitch,
            boolean looping,
            double halfDist,
            double maxDist
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSoundManager() == null) {
            return new Handle(null);
        }
        pruneStoppedStreams();
        MemoryAudioStream.ControllableStreamInstance inst = new MemoryAudioStream.ControllableStreamInstance(
                event, clip, worldPos, baseGain, pitch, looping, halfDist, maxDist, false, ACTIVE_STREAMS
        );
        ACTIVE_STREAMS.add(inst);
        try {
            mc.getSoundManager().play(inst);
        } catch (Throwable error) {
            ACTIVE_STREAMS.remove(inst);
            AnnihilationBladeex.LOGGER.warn("[AudioEngine] Failed to start world .ogg stream {}: {}", event.location(), error.toString());
            return new Handle(null);
        }
        return new Handle(inst);
    }

    private static Handle startHeadlessStream(SoundEvent event, OggAudioLoader.AudioClip clip, float baseGain, boolean looping) {
        return startHeadlessStream(event, clip, baseGain, 1.0F, looping);
    }

    private static Handle startHeadlessStream(
            SoundEvent event, OggAudioLoader.AudioClip clip, float baseGain, float pitch, boolean looping
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getSoundManager() == null) {
            return new Handle(null);
        }
        pruneStoppedStreams();
        Vec3 anchor = mc.player != null ? mc.player.position() : Vec3.ZERO;
        MemoryAudioStream.ControllableStreamInstance inst = new MemoryAudioStream.ControllableStreamInstance(
                event, clip, anchor, baseGain, pitch, looping, 1000.0, 10000.0, true, ACTIVE_STREAMS
        );
        ACTIVE_STREAMS.add(inst);
        try {
            mc.getSoundManager().play(inst);
        } catch (Throwable error) {
            ACTIVE_STREAMS.remove(inst);
            AnnihilationBladeex.LOGGER.warn("[AudioEngine] Failed to start headless .ogg stream {}: {}", event.location(), error.toString());
            return new Handle(null);
        }
        return new Handle(inst);
    }
}
