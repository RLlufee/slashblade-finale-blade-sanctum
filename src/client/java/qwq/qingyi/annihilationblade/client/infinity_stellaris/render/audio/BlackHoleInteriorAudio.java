package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.audio;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.render_engine.EngineCutsceneBridge;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.audio.AudioEngine;
import qwq.qingyi.annihilationblade.render_engine.audio.AudioSilencer;
import qwq.qingyi.annihilationblade.render_engine.audio.MemoryAudioStream;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;

/**
 * 黑洞事件视界潜入场景专属声景控制器（外部 {@code .ogg} 接入，MC 26.1.2 适配版）。
 */
public final class BlackHoleInteriorAudio {
    private static final float ENTER_THRESHOLD = 0.45F;
    private static final float EXIT_THRESHOLD = 0.12F;
    private static final int REENTER_COOLDOWN_TICKS = 25;

    private static float frameMaxMix;
    private static float smoothMix;
    private static boolean insideHorizon;
    private static int enterCooldownTicks;
    @Nullable private static AudioEngine.Handle enterHandle;
    @Nullable private static AudioEngine.Handle droneHandle;

    private BlackHoleInteriorAudio() {
    }

    public static void reportBlackHoleSample(double camDistCenter, float dynamicRadius, float fadeEnv) {
        if (dynamicRadius <= 0.08F || fadeEnv <= 0.04F) {
            return;
        }
        double rs = dynamicRadius * 0.285;
        float rho = (float) (camDistCenter / Math.max(rs, 1.0E-4));
        if (rho >= 1.14F) {
            return;
        }
        float mix = MemoryAudioStream.smoothstep(1.14F, 0.94F, rho) * Mth.clamp(fadeEnv * 1.4F, 0.0F, 1.0F);
        if (mix > frameMaxMix) {
            frameMaxMix = mix;
        }
    }

    public static void tick(@Nullable ClientLevel level, boolean paused) {
        float reported = frameMaxMix;
        frameMaxMix = 0.0F;

        if (level == null) {
            clear();
            return;
        }
        if (paused) {
            return;
        }
        if (enterCooldownTicks > 0) {
            enterCooldownTicks--;
        }

        boolean allowed = EngineConfigSnapshot.current().blackHoleInteriorEnabled()
                && !EngineCutsceneBridge.isAnyCutsceneActive()
                && isInteriorQualityAllowed();
        float targetMix = allowed ? Mth.clamp(reported, 0.0F, 1.0F) : 0.0F;

        if (!insideHorizon && targetMix >= ENTER_THRESHOLD) {
            insideHorizon = true;
            if (enterCooldownTicks <= 0) {
                enterCooldownTicks = REENTER_COOLDOWN_TICKS;
                if (enterHandle != null && !enterHandle.isStopped()) {
                    enterHandle.fadeOutAndStop(0.18F);
                }
                enterHandle = AudioEngine.playBlackHoleEnter(0.95F);
            }
            if (droneHandle == null || droneHandle.isStopped()) {
                droneHandle = AudioEngine.startBlackHoleInteriorDrone(0.76F);
            }
        } else if (insideHorizon && targetMix <= EXIT_THRESHOLD) {
            insideHorizon = false;
        }

        float desired = insideHorizon ? Math.max(targetMix, 0.35F) : targetMix;
        float rate = desired > smoothMix ? 0.28F : 0.14F;
        smoothMix += (desired - smoothMix) * rate;
        if (smoothMix < 0.008F && !insideHorizon) {
            smoothMix = 0.0F;
        }

        if (droneHandle != null) {
            if (smoothMix <= 0.008F && !insideHorizon) {
                droneHandle.fadeOutAndStop(0.24F);
                droneHandle = null;
            } else {
                droneHandle.setEnvelope(Mth.clamp(smoothMix, 0.0F, 1.0F));
            }
        }

        AudioSilencer.setBlackHoleInteriorMix(smoothMix);
    }

    public static boolean isInsideHorizon() {
        return insideHorizon;
    }

    public static float currentMix() {
        return smoothMix;
    }

    public static void clear() {
        frameMaxMix = 0.0F;
        smoothMix = 0.0F;
        insideHorizon = false;
        enterCooldownTicks = 0;
        if (enterHandle != null) {
            enterHandle.stopNow();
            enterHandle = null;
        }
        if (droneHandle != null) {
            droneHandle.stopNow();
            droneHandle = null;
        }
        AudioSilencer.setBlackHoleInteriorMix(0.0F);
    }

    private static boolean isInteriorQualityAllowed() {
        ModConfig.StellarisQualityPreset preset = EnginePipeline.INSTANCE.quality().effectiveSpec().preset();
        return preset == ModConfig.StellarisQualityPreset.CINEMATIC
                || preset == ModConfig.StellarisQualityPreset.ULTIMATE;
    }
}
