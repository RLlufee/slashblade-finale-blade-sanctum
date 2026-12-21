package qwq.qingyi.annihilationblade.render_engine.audio;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;

/**
 * 分通道选择性静音与耳鸣余韵回升控制器（26.1.2 Fabric 声场版）。
 * <p>
 * 仅衰减 7 路外界环境/战斗杂音通道（{@code MUSIC / RECORDS / WEATHER / BLOCKS / HOSTILE / NEUTRAL / AMBIENT}），
 * 始终保持 {@link SoundSource#MASTER} 与 {@link SoundSource#PLAYERS} 满额畅通；
 * 新音效拦截由 {@code TerminusSoundEngineMixin} 在 {@code SoundEngine#play} 入口查询 {@link #shouldSilence} 完成。
 */
public final class AudioSilencer {
    private static final int DUCK_RAMP_TICKS = 2;
    private static final int DEFAULT_RESTORE_TICKS = 3;
    private static final float TINNITUS_FLOOR_GAIN = 0.12F;
    private static final float BLACKHOLE_INTERIOR_WORLD_GAIN = 0.16F;

    /** 仅压制外界环境、音乐与生物杂音通道，永不压制 MASTER 与 PLAYERS。 */
    private static final SoundSource[] DUCKED_CHANNELS = new SoundSource[]{
            SoundSource.MUSIC,
            SoundSource.RECORDS,
            SoundSource.WEATHER,
            SoundSource.BLOCKS,
            SoundSource.HOSTILE,
            SoundSource.NEUTRAL,
            SoundSource.AMBIENT
    };

    private static int remainingTicks;
    private static int duckElapsedTicks;
    private static int restoreRemainingTicks;
    private static int tinnitusHoldTicks;
    private static int tinnitusRampTotalTicks;
    private static int tinnitusRampRemainingTicks;
    private static boolean cutsceneIsolated;
    private static int cutsceneDuckElapsedTicks;
    private static float blackHoleInteriorMix;
    private static float currentWorldGain = 1.0F;
    private static boolean channelsModifiedByStellaris;

    private AudioSilencer() {
    }

    /** 请求持续 {@code ticks} 个客户端 tick 的呼吸拍真空静音（支持续期）。 */
    public static void requestSilence(int ticks) {
        if (ticks <= 0 || !EngineConfigSnapshot.current().audioSilencingEnabled()) {
            return;
        }
        if (ticks > remainingTicks) {
            remainingTicks = ticks;
        }
        restoreRemainingTicks = 0;
        tinnitusHoldTicks = 0;
        tinnitusRampRemainingTicks = 0;
        tinnitusRampTotalTicks = 0;
        if (!channelsModifiedByStellaris) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null && !mc.isPaused()) {
                channelsModifiedByStellaris = true;
                duckElapsedTicks = 0;
                applyWorldChannelsGain(0.32F);
            }
        }
    }

    /**
     * 终幕音速轰鸣触发：立即结束外界静音拦截，进入爆后耳鸣回升阶段。
     * 外界 7 路环境音先在 {@code 12%} 维持 {@code holdTicks}，随后经 {@code rampTicks} 平滑回升至 {@code 100%}。
     */
    public static void requestTinnitusRecovery(int holdTicks, int rampTicks) {
        if (!EngineConfigSnapshot.current().audioSilencingEnabled()) {
            restoreNow();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) {
            restoreNow();
            return;
        }
        remainingTicks = 0;
        duckElapsedTicks = 0;
        restoreRemainingTicks = 0;
        tinnitusHoldTicks = Math.max(0, holdTicks);
        tinnitusRampTotalTicks = Math.max(10, rampTicks);
        tinnitusRampRemainingTicks = tinnitusRampTotalTicks;
        channelsModifiedByStellaris = true;
        applyWorldChannelsGain(TINNITUS_FLOOR_GAIN);
    }

    /**
     * 开关 SA 导演过场「纯电影声画隔离模式」：开启时平滑压空 7 路外界环境通道并拦截非本模组/UI 新音效。
     */
    public static void setCutsceneIsolation(boolean active) {
        if (active) {
            if (!EngineConfigSnapshot.current().audioSilencingEnabled()) {
                return;
            }
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.isPaused()) {
                return;
            }
            boolean wasActive = cutsceneIsolated;
            cutsceneIsolated = true;
            restoreRemainingTicks = 0;
            if (!wasActive) {
                cutsceneDuckElapsedTicks = 0;
                if (!channelsModifiedByStellaris) {
                    channelsModifiedByStellaris = true;
                    applyWorldChannelsGain(0.28F);
                }
            }
        } else {
            if (!cutsceneIsolated) {
                return;
            }
            cutsceneIsolated = false;
            cutsceneDuckElapsedTicks = 0;
            if (remainingTicks <= 0 && tinnitusHoldTicks <= 0 && tinnitusRampRemainingTicks <= 0) {
                restoreRemainingTicks = DEFAULT_RESTORE_TICKS;
            }
        }
    }

    /** 接入黑洞事件视界潜入时的外界 7 路环境柔和压低（最低压至 16%，不拦截玩家/模组音效，离开即平滑恢复）。 */
    public static void setBlackHoleInteriorMix(float mix01) {
        float clamped = Math.max(0.0F, Math.min(1.0F, mix01));
        if (clamped < 0.005F) {
            clamped = 0.0F;
        }
        blackHoleInteriorMix = clamped;
    }

    public static boolean isCutsceneIsolated() {
        return cutsceneIsolated && channelsModifiedByStellaris;
    }

    /** 当前是否处于绝对真空静音拦截期（耳鸣回升期不再阻断外界新音效，仅压低其响度）。 */
    public static boolean isSilenced() {
        return channelsModifiedByStellaris && remainingTicks > 0;
    }

    public static int remainingTicks() {
        return remainingTicks;
    }

    public static int tinnitusRemainingTicks() {
        return Math.max(0, tinnitusHoldTicks + tinnitusRampRemainingTicks);
    }

    public static float currentWorldGainRatio() {
        return currentWorldGain;
    }

    /**
     * 供 {@code TerminusSoundEngineMixin} 在 {@code SoundEngine#play} 入口查询：是否应拦截本次新音效。
     */
    public static boolean shouldSilence(@Nullable SoundInstance sound) {
        if (sound == null) {
            return false;
        }
        boolean cineIso = cutsceneIsolated;
        boolean silenceA5 = isSilenced();
        if (!cineIso && !silenceA5) {
            return false;
        }
        Identifier loc = sound.getIdentifier();
        if (loc != null) {
            // 始终放行 UI 点击音与本模组专属音轨（含内存 PCM 电影音轨）
            if (loc.getPath().startsWith("ui.") || AnnihilationBladeex.MOD_ID.equals(loc.getNamespace())) {
                return false;
            }
        }
        // 仅在呼吸拍放行原版 PLAYERS 频道；导演过场纯电影隔离期间连同服务端传送门音与雷鸣一并隔绝
        return cineIso || sound.getSource() != SoundSource.PLAYERS;
    }

    /** 每客户端 tick 推进一次抽空 / 耳鸣回升 / 还原斜坡；暂停、切世界或关闭配置立即安全还原。 */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        boolean configOn = EngineConfigSnapshot.current().audioSilencingEnabled();
        if (mc.level == null || mc.isPaused() || !configOn) {
            if (channelsModifiedByStellaris || cutsceneIsolated || remainingTicks > 0
                    || restoreRemainingTicks > 0 || tinnitusRampRemainingTicks > 0 || blackHoleInteriorMix > 0.0F) {
                restoreNow();
            }
            return;
        }

        if (remainingTicks > 0) {
            duckElapsedTicks++;
            float ratio = duckElapsedTicks >= DUCK_RAMP_TICKS
                    ? 0.0F
                    : Math.max(0.0F, 1.0F - (float) duckElapsedTicks / (float) DUCK_RAMP_TICKS);
            applyWorldChannelsGain(ratio * ratio);
            remainingTicks--;
            if (remainingTicks <= 0 && !cutsceneIsolated) {
                restoreRemainingTicks = DEFAULT_RESTORE_TICKS;
            }
            return;
        }

        if (cutsceneIsolated) {
            cutsceneDuckElapsedTicks++;
            float ratio = cutsceneDuckElapsedTicks >= DUCK_RAMP_TICKS
                    ? 0.0F
                    : Math.max(0.0F, 1.0F - (float) cutsceneDuckElapsedTicks / (float) DUCK_RAMP_TICKS);
            channelsModifiedByStellaris = true;
            applyWorldChannelsGain(ratio * ratio);
            return;
        }

        if (tinnitusHoldTicks > 0) {
            tinnitusHoldTicks--;
            applyWorldChannelsGain(TINNITUS_FLOOR_GAIN);
            return;
        }

        if (tinnitusRampRemainingTicks > 0) {
            tinnitusRampRemainingTicks--;
            if (tinnitusRampRemainingTicks <= 0) {
                restoreNow();
            } else {
                float progress = 1.0F - (float) tinnitusRampRemainingTicks / (float) Math.max(1, tinnitusRampTotalTicks);
                // 前慢后快平滑耳鸣恢复曲线（t^1.65）
                float eased = (float) Math.pow(progress, 1.65);
                applyWorldChannelsGain(TINNITUS_FLOOR_GAIN + (1.0F - TINNITUS_FLOOR_GAIN) * eased);
            }
            return;
        }

        if (restoreRemainingTicks > 0) {
            restoreRemainingTicks--;
            if (restoreRemainingTicks <= 0) {
                if (blackHoleInteriorMix > 0.005F) {
                    channelsModifiedByStellaris = true;
                    applyWorldChannelsGain(1.0F - (1.0F - BLACKHOLE_INTERIOR_WORLD_GAIN) * blackHoleInteriorMix);
                } else {
                    restoreNow();
                }
            } else {
                float progress = 1.0F - (float) restoreRemainingTicks / (float) DEFAULT_RESTORE_TICKS;
                float target = 1.0F - (1.0F - BLACKHOLE_INTERIOR_WORLD_GAIN) * blackHoleInteriorMix;
                applyWorldChannelsGain((0.45F + 0.55F * progress) * target);
            }
        } else if (blackHoleInteriorMix > 0.005F) {
            channelsModifiedByStellaris = true;
            applyWorldChannelsGain(1.0F - (1.0F - BLACKHOLE_INTERIOR_WORLD_GAIN) * blackHoleInteriorMix);
        } else if (channelsModifiedByStellaris) {
            restoreNow();
        }
    }

    private static void applyWorldChannelsGain(float ratio) {
        float clamped = Math.max(0.0F, Math.min(1.0F, ratio));
        currentWorldGain = clamped;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null || mc.getSoundManager() == null) {
            return;
        }
        try {
            for (SoundSource src : DUCKED_CHANNELS) {
                float userVol = mc.options.getSoundSourceVolume(src);
                mc.getSoundManager().updateCategoryVolume(src, Math.max(0.0F, Math.min(1.0F, userVol * clamped)));
            }
        } catch (Throwable throwable) {
            AnnihilationBladeex.LOGGER.warn("[Stellaris Engine] SoundManager per-channel gain ramp failed: {}", throwable.toString());
        }
    }

    /** 立即还原全部 7 路外界通道至玩家真实音量（登出、切维度、按 ESC、打断取消、调试重置均调用）。 */
    public static void restoreNow() {
        remainingTicks = 0;
        duckElapsedTicks = 0;
        restoreRemainingTicks = 0;
        tinnitusHoldTicks = 0;
        tinnitusRampTotalTicks = 0;
        tinnitusRampRemainingTicks = 0;
        cutsceneIsolated = false;
        cutsceneDuckElapsedTicks = 0;
        blackHoleInteriorMix = 0.0F;
        currentWorldGain = 1.0F;
        if (!channelsModifiedByStellaris) {
            return;
        }
        channelsModifiedByStellaris = false;
        applyWorldChannelsGain(1.0F);
    }
}
