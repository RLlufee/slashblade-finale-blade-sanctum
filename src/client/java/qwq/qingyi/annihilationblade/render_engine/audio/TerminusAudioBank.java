package qwq.qingyi.annihilationblade.render_engine.audio;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.registry.ModSounds;

/**
 * 湮灭之刃外部 {@code .ogg} 听觉母带分级音库与调度中心（静/流双池分治架构）。
 * <p>
 * <ul>
 *   <li><b>39 组短单发技能音效 → {@code Library.Pool.STATIC}（247 条硬件静态声道）</b>：直接交由 MC
 *       {@link net.minecraft.client.sounds.SoundBufferLibrary#getCompleteBuffer} 硬件解码缓存，彻底避免 8 槽流式池抢占丢音与
 *       4 秒流式预缓冲早停问题，并节省 ~20 MiB 冗余 PCM 内存；</li>
 *   <li><b>3 组长/无缝循环音轨 → {@code Library.Pool.STREAMING}（异步解码可控流）</b>：{@code spatial_cutscene_score}、
 *       {@code spatial_aftermath_drone} 与 {@code tesseract_interior_drone} 保留动态包络、无缝循环与 45ms 余弦淡出能力；</li>
 *   <li>任一资产缺失或损坏时返回 {@code null}，由上层无痛回退至原版复合声景。</li>
 * </ul>
 */
public final class TerminusAudioBank {
    /** 仅 3 条真正需要动态静音包络、无缝循环或 45ms 实时余弦淡出的长音轨走 8 槽流式池。 */
    private static final Set<String> STREAMING_CUES = Set.of(
            "spatial_cutscene_score",
            "spatial_aftermath_drone",
            "tesseract_interior_drone"
    );

    private static final Map<String, SoundEvent> REGISTRY;
    private static final Map<String, OggAudioLoader.AudioClip> STREAM_CLIPS = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> STATIC_PRESENT = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> MISSING = new ConcurrentHashMap<>();
    private static final Map<String, Long> LAST_PLAY_NS = new ConcurrentHashMap<>();
    private static final AtomicBoolean PRELOAD_STARTED = new AtomicBoolean(false);

    private static volatile boolean preloadReady;
    private static volatile int readyStaticCount;
    private static volatile int readyStreamCount;

    static {
        Map<String, SoundEvent> m = new LinkedHashMap<>(48);
        // 1. 刀体拔刀 / 纳刀仪式
        m.put("terminus_unsheathe", ModSounds.TERMINUS_UNSHEATHE);
        m.put("terminus_sheathe", ModSounds.TERMINUS_SHEATHE);
        // 2. SE 1 断空
        m.put("dankong_flash", ModSounds.TERMINUS_DANKONG_FLASH);
        m.put("dankong_sheathe_cut", ModSounds.TERMINUS_DANKONG_SHEATHE_CUT);
        // 3. SE 2 裂界·神威
        m.put("world_rift_twist", ModSounds.TERMINUS_WORLD_RIFT_TWIST);
        m.put("world_rift_snap", ModSounds.TERMINUS_WORLD_RIFT_SNAP);
        m.put("world_rift_implode", ModSounds.TERMINUS_WORLD_RIFT_IMPLODE);
        // 4. SE 3 因果坍缩
        m.put("causality_rift_open", ModSounds.TERMINUS_CAUSALITY_RIFT_OPEN);
        m.put("causality_devour", ModSounds.TERMINUS_CAUSALITY_DEVOUR);
        m.put("causality_rift_close", ModSounds.TERMINUS_CAUSALITY_RIFT_CLOSE);
        // 5. SE 4 归墟回响
        m.put("echo_deflect", ModSounds.TERMINUS_ECHO_DEFLECT);
        m.put("echo_trace_lock", ModSounds.TERMINUS_ECHO_TRACE_LOCK);
        m.put("echo_counter_slash", ModSounds.TERMINUS_ECHO_COUNTER_SLASH);
        // 6. SE 5 幻影审判
        m.put("judgement_unsheathe", ModSounds.TERMINUS_JUDGEMENT_UNSHEATHE);
        m.put("judgement_launch", ModSounds.TERMINUS_JUDGEMENT_LAUNCH);
        m.put("judgement_cage", ModSounds.TERMINUS_JUDGEMENT_CAGE);
        m.put("judgement_detonate", ModSounds.TERMINUS_JUDGEMENT_DETONATE);
        m.put("judgement_snap", ModSounds.TERMINUS_JUDGEMENT_SNAP);
        m.put("judgement_recall", ModSounds.TERMINUS_JUDGEMENT_RECALL);
        // 7. SE 6 虚无权域
        m.put("void_dominion_open", ModSounds.TERMINUS_VOID_DOMINION_OPEN);
        m.put("void_dominion_catalog", ModSounds.TERMINUS_VOID_DOMINION_CATALOG);
        m.put("void_dominion_sweep", ModSounds.TERMINUS_VOID_DOMINION_SWEEP);
        m.put("void_dominion_redact", ModSounds.TERMINUS_VOID_DOMINION_REDACT);
        m.put("void_dominion_collapse", ModSounds.TERMINUS_VOID_DOMINION_COLLAPSE);
        m.put("void_crt_zero", ModSounds.TERMINUS_VOID_CRT_ZERO);
        m.put("void_dominion_restore", ModSounds.TERMINUS_VOID_DOMINION_RESTORE);
        // 8. SA 空间破碎·万象裂隙
        m.put("spatial_canon_charge", ModSounds.TERMINUS_SPATIAL_CANON_CHARGE);
        m.put("spatial_beam_fire", ModSounds.TERMINUS_SPATIAL_BEAM_FIRE);
        m.put("spatial_screen_break", ModSounds.TERMINUS_SPATIAL_SCREEN_BREAK);
        m.put("spatial_cutscene_score", ModSounds.TERMINUS_SPATIAL_CUTSCENE_SCORE);
        m.put("spatial_alert_cue", ModSounds.TERMINUS_SPATIAL_ALERT_CUE);
        m.put("spatial_blueprint_sweep", ModSounds.TERMINUS_SPATIAL_BLUEPRINT_SWEEP);
        m.put("spatial_soul_slam", ModSounds.TERMINUS_SPATIAL_SOUL_SLAM);
        m.put("spatial_supernova_boom", ModSounds.TERMINUS_SPATIAL_SUPERNOVA_BOOM);
        m.put("spatial_aftermath_drone", ModSounds.TERMINUS_SPATIAL_AFTERMATH_DRONE);
        m.put("spatial_aftermath_seal", ModSounds.TERMINUS_SPATIAL_AFTERMATH_SEAL);
        m.put("spatial_mirror_cleave", ModSounds.TERMINUS_SPATIAL_MIRROR_CLEAVE);
        m.put("spatial_katana_beat", ModSounds.TERMINUS_SPATIAL_KATANA_BEAT);
        m.put("spatial_wall_shatter", ModSounds.TERMINUS_SPATIAL_WALL_SHATTER);
        // 9. 四维超立方体空间
        m.put("tesseract_interior_drone", ModSounds.TERMINUS_TESSERACT_INTERIOR_DRONE);
        m.put("tesseract_portal_enter", ModSounds.TERMINUS_TESSERACT_PORTAL_ENTER);
        m.put("tesseract_portal_exit", ModSounds.TERMINUS_TESSERACT_PORTAL_EXIT);
        REGISTRY = Collections.unmodifiableMap(m);
    }

    private TerminusAudioBank() {
    }

    public static Set<String> allCueNames() {
        return REGISTRY.keySet();
    }

    public static int totalCueCount() {
        return REGISTRY.size();
    }

    public static boolean isStreamingCue(String cueName) {
        return STREAMING_CUES.contains(cueName);
    }

    /** 后台守护线程预检 39 组静态资产并预解码 3 组长流式母带（总内存仅 ~4 MiB，零主线程卡顿）。 */
    public static void ensurePreloadedAsync() {
        if (preloadReady || !PRELOAD_STARTED.compareAndSet(false, true)) {
            return;
        }
        Thread worker = new Thread(() -> {
            int staticOk = 0;
            int streamOk = 0;
            for (String cue : REGISTRY.keySet()) {
                if (isStreamingCue(cue)) {
                    if (loadStreamDirect(cue) != null) {
                        streamOk++;
                    }
                } else {
                    if (probeStaticAsset(cue)) {
                        staticOk++;
                    }
                }
            }
            readyStaticCount = staticOk;
            readyStreamCount = streamOk;
            preloadReady = true;
            AnnihilationBladeex.LOGGER.info(
                    "[Terminus Audio] Ready {}/{} external .ogg masters (static={}, stream={}).",
                    staticOk + streamOk, REGISTRY.size(), staticOk, streamOk
            );
        }, "Terminus-OGG-Loader");
        worker.setDaemon(true);
        worker.setPriority(Thread.NORM_PRIORITY - 1);
        worker.start();
    }

    public static void onResourceReload() {
        STREAM_CLIPS.clear();
        STATIC_PRESENT.clear();
        MISSING.clear();
        LAST_PLAY_NS.clear();
        readyStaticCount = 0;
        readyStreamCount = 0;
        preloadReady = false;
        PRELOAD_STARTED.set(false);
        ensurePreloadedAsync();
    }

    public static String statusTag() {
        if (!preloadReady) {
            return PRELOAD_STARTED.get() ? "LOADING" : "LAZY";
        }
        return "OGG(" + (readyStaticCount + readyStreamCount) + "/" + REGISTRY.size()
                + ",S=" + readyStaticCount + ",L=" + readyStreamCount + ")";
    }

    public static boolean hasClip(String cueName) {
        if (isStreamingCue(cueName)) {
            return resolveStreamClip(cueName) != null;
        }
        return probeStaticAsset(cueName);
    }

    /**
     * 以 3D 远距平滑衰减播放指定母带：短音走 247 槽静态缓冲池，长音走流式可控通道；
     * 若资产缺失返回 {@code null} 以触发调用方原版兜底。
     */
    @Nullable
    public static AudioEngine.Handle play3D(
            String cueName, Vec3 worldPos, float gain, float pitch, double halfDist, double maxDist, long minIntervalMs
    ) {
        ensurePreloadedAsync();
        SoundEvent event = resolveEvent(cueName);
        if (event == null) {
            return null;
        }
        if (isStreamingCue(cueName)) {
            OggAudioLoader.AudioClip clip = resolveStreamClip(cueName);
            if (clip == null) {
                return null;
            }
            if (!passRateLimit(cueName, minIntervalMs)) {
                return AudioEngine.playExternalClipHeadless(null, null, 0.0F, 1.0F, false);
            }
            return AudioEngine.playExternalClip3D(event, clip, worldPos, gain, pitch, false, halfDist, maxDist);
        }
        if (!probeStaticAsset(cueName)) {
            return null;
        }
        if (!passRateLimit(cueName, minIntervalMs)) {
            return AudioEngine.playExternalClipHeadless(null, null, 0.0F, 1.0F, false);
        }
        return AudioEngine.playStaticSound3D(event, worldPos, gain, pitch, halfDist, maxDist);
    }

    /** 无距离衰减播放立体声过场/氛围/试听母带：长/循环音走流式通道，短瞬态音走 247 槽静态缓冲池。 */
    @Nullable
    public static AudioEngine.Handle playHeadless(String cueName, float gain, float pitch, boolean looping, long minIntervalMs) {
        ensurePreloadedAsync();
        SoundEvent event = resolveEvent(cueName);
        if (event == null) {
            return null;
        }
        if (isStreamingCue(cueName) || looping) {
            OggAudioLoader.AudioClip clip = resolveStreamClip(cueName);
            if (clip == null) {
                return null;
            }
            if (minIntervalMs > 0L && !passRateLimit(cueName, minIntervalMs)) {
                return AudioEngine.playExternalClipHeadless(null, null, 0.0F, 1.0F, false);
            }
            return AudioEngine.playExternalClipHeadless(event, clip, gain, pitch, looping);
        }
        if (!probeStaticAsset(cueName)) {
            return null;
        }
        if (minIntervalMs > 0L && !passRateLimit(cueName, minIntervalMs)) {
            return AudioEngine.playExternalClipHeadless(null, null, 0.0F, 1.0F, false);
        }
        return AudioEngine.playStaticSoundHeadless(event, gain, pitch);
    }

    private static boolean passRateLimit(String cueName, long minIntervalMs) {
        if (minIntervalMs <= 0L) {
            return true;
        }
        long now = System.nanoTime();
        Long prev = LAST_PLAY_NS.get(cueName);
        if (prev != null && (now - prev) < minIntervalMs * 1_000_000L) {
            return false;
        }
        LAST_PLAY_NS.put(cueName, now);
        return true;
    }

    @Nullable
    private static SoundEvent resolveEvent(String cueName) {
        return REGISTRY.get(cueName);
    }

    private static boolean probeStaticAsset(String cueName) {
        Boolean ok = STATIC_PRESENT.get(cueName);
        if (ok != null) {
            return ok;
        }
        if (Boolean.TRUE.equals(MISSING.get(cueName))) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getResourceManager() == null) {
            return false;
        }
        Identifier loc = Identifier.fromNamespaceAndPath(
                AnnihilationBladeex.MOD_ID, "sounds/terminus/" + cueName + ".ogg"
        );
        boolean exists = mc.getResourceManager().getResource(loc).isPresent();
        if (exists) {
            STATIC_PRESENT.put(cueName, Boolean.TRUE);
        } else {
            MISSING.put(cueName, Boolean.TRUE);
        }
        return exists;
    }

    @Nullable
    private static OggAudioLoader.AudioClip resolveStreamClip(String cueName) {
        OggAudioLoader.AudioClip cached = STREAM_CLIPS.get(cueName);
        if (cached != null) {
            return cached;
        }
        if (Boolean.TRUE.equals(MISSING.get(cueName))) {
            return null;
        }
        return loadStreamDirect(cueName);
    }

    @Nullable
    private static OggAudioLoader.AudioClip loadStreamDirect(String cueName) {
        OggAudioLoader.AudioClip existing = STREAM_CLIPS.get(cueName);
        if (existing != null) {
            return existing;
        }
        Identifier loc = Identifier.fromNamespaceAndPath(
                AnnihilationBladeex.MOD_ID, "sounds/terminus/" + cueName + ".ogg"
        );
        OggAudioLoader.AudioClip loaded = OggAudioLoader.loadResource(loc);
        if (loaded != null) {
            STREAM_CLIPS.put(cueName, loaded);
            MISSING.remove(cueName);
            return loaded;
        }
        MISSING.put(cueName, Boolean.TRUE);
        return null;
    }
}
