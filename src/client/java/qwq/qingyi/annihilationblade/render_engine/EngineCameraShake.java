package qwq.qingyi.annihilationblade.render_engine;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.config.ModConfig;

/**
 * 渲染引擎统一的客户端镜头震动与视野冲击出口（26.1.2 Fabric 版，由 {@code CameraMixin} 直接驱动）。
 * <p>
 * 汇总引擎自身、旧版特效管线、夜龙等外部注册来源的偏转角度与电影呼吸运镜，
 * 统一乘以倍率并截断上限，并与电影导演相机协同。
 */
public final class EngineCameraShake {
    /** 震动来源：把本帧的偏转角度（度）累加到 {@code out = {yaw, pitch, roll}}。 */
    @FunctionalInterface
    public interface Source {
        void contribute(float partialTick, float[] out);
    }

    /** 低频电影运镜来源（拔刀呼吸 FOV、顺斩向阻尼微倾，与高频震屏解耦）：{@code out = {rollDeg, fovScaleDelta}}。 */
    @FunctionalInterface
    public interface CinematicMotionSource {
        void contribute(float partialTick, float[] outRollAndFov);
    }

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();
    private static final List<CinematicMotionSource> CINEMATIC_SOURCES = new CopyOnWriteArrayList<>();
    @Nullable
    private static volatile Supplier<Float> legacyFovKickSupplier;

    private EngineCameraShake() {
    }

    public static void addSource(Source source) {
        if (source != null && !SOURCES.contains(source)) {
            SOURCES.add(source);
        }
    }

    public static void addCinematicMotionSource(CinematicMotionSource source) {
        if (source != null && !CINEMATIC_SOURCES.contains(source)) {
            CINEMATIC_SOURCES.add(source);
        }
    }

    public static void setLegacyFovKickSupplier(@Nullable Supplier<Float> supplier) {
        legacyFovKickSupplier = supplier;
    }

    /**
     * 供 {@code CameraMixin#alignWithEntity} 调用：采样当前帧总偏转角度（度）写入 {@code outYawPitchRoll[3]}。
     * 返回 {@code true} 表示至少存在一个非零角度增量需要写入相机。
     */
    public static boolean sampleCameraAngles(float partialTick, float[] outYawPitchRoll) {
        outYawPitchRoll[0] = 0.0F;
        outYawPitchRoll[1] = 0.0F;
        outYawPitchRoll[2] = 0.0F;

        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.isPaused()) {
            CameraShakeImpulse.INSTANCE.syncClockOnPause();
            return false;
        }

        boolean directorActive = EngineCutsceneBridge.isCameraActive();
        if (directorActive) {
            outYawPitchRoll[2] += EngineCutsceneBridge.currentRollDeg();
        }

        if (!directorActive && !CINEMATIC_SOURCES.isEmpty()) {
            float screenScale = (float) Math.max(0.0, Math.min(1.0, minecraft.options.screenEffectScale().get()));
            if (screenScale > 1.0E-4F) {
                float[] motion = new float[2];
                for (CinematicMotionSource source : CINEMATIC_SOURCES) {
                    source.contribute(partialTick, motion);
                }
                if (Math.abs(motion[0]) > 1.0E-4F) {
                    outYawPitchRoll[2] += clamp(motion[0] * screenScale, 3.5F);
                }
            }
        }

        float[] offsets = new float[3];
        for (Source source : SOURCES) {
            source.contribute(partialTick, offsets);
        }
        CameraShakeImpulse.INSTANCE.contribute(partialTick, offsets);
        if (offsets[0] != 0.0F || offsets[1] != 0.0F || offsets[2] != 0.0F) {
            ModConfig.ClientRenderer config = ModConfig.CLIENT.clientRenderer;
            float multiplier = (float) (double) config.screenShake.getValue();
            float cap = (float) (double) config.screenShakeMax.getValue();
            float directorDamp = directorActive ? 0.35F : 1.0F;
            outYawPitchRoll[0] += clamp(offsets[0] * multiplier * directorDamp, cap);
            outYawPitchRoll[1] += clamp(offsets[1] * multiplier * directorDamp, cap);
            outYawPitchRoll[2] += clamp(offsets[2] * multiplier * directorDamp, cap);
        }

        return Math.abs(outYawPitchRoll[0]) > 1.0E-4F
                || Math.abs(outYawPitchRoll[1]) > 1.0E-4F
                || Math.abs(outYawPitchRoll[2]) > 1.0E-4F;
    }

    /**
     * 供 {@code CameraMixin#calculateFov} 调用：计算叠加导演焦距 / 呼吸 FOV / 冲击 FOV 后的世界视场角。
     */
    public static float computeFov(float baseFov, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.isPaused()) {
            return baseFov;
        }
        if (EngineCutsceneBridge.isCameraActive()) {
            return (float) EngineCutsceneBridge.resolveMovieFov(baseFov);
        }
        float screenScale = (float) Math.max(0.0, Math.min(1.0, minecraft.options.screenEffectScale().get()));
        float cinematicFovDelta = 0.0F;
        if (screenScale > 1.0E-4F && !CINEMATIC_SOURCES.isEmpty()) {
            float[] motion = new float[2];
            for (CinematicMotionSource source : CINEMATIC_SOURCES) {
                source.contribute(partialTick, motion);
            }
            cinematicFovDelta = Math.max(-0.06F, Math.min(0.06F, motion[1] * screenScale));
        }
        Supplier<Float> legacySupplier = legacyFovKickSupplier;
        float legacyKick = legacySupplier != null ? legacySupplier.get() : 0.0F;
        float stellarisKick = EngineManager.fovKick() * screenScale;
        float kick = Math.abs(stellarisKick) > Math.abs(legacyKick) ? stellarisKick : legacyKick;
        float multiplier = (float) Math.min(1.0, ModConfig.CLIENT.clientRenderer.screenShake.getValue());
        float clampedKick = Math.max(-0.25F, Math.min(0.25F, kick * multiplier + cinematicFovDelta));
        if (Math.abs(clampedKick) < 1.0E-4F) {
            return baseFov;
        }
        return baseFov * (1.0F + clampedKick);
    }

    private static float clamp(float value, float cap) {
        return Math.max(-cap, Math.min(cap, value));
    }
}
