package qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusConfigSnapshot;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.render_engine.EngineFrameCoordinator;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.capture.ProceduralAssets;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineClock;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineQuality;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.FxCompat;
import qwq.qingyi.annihilationblade.render_engine.gl.HandCompat;

/**
 * 湮灭之刃刀体着色器变体定义与动态 Uniform / 三态相变 / 蓝图抹除 / 连续速度积分相位管理（MC 26.1.2 原生直绘适配版）。
 */
public final class TerminusBladeRenderTypes {
    public enum BladeVariant {
        WORLD_BLADE(0, false, false, false),
        WORLD_LUMINOUS(1, false, false, true),
        WORLD_SHEATH(2, false, false, false),
        WORLD_ITEM(3, false, false, false),
        FIRST_PERSON_BLADE(0, false, true, false),
        FIRST_PERSON_LUMINOUS(1, false, true, true),
        FIRST_PERSON_SHEATH(2, false, true, false),
        GUI_ITEM(3, true, false, false);

        public final int shaderMode;
        public final boolean gui;
        public final boolean firstPersonDepthSlice;
        public final boolean additiveLuminous;

        BladeVariant(int shaderMode, boolean gui, boolean firstPersonDepthSlice, boolean additiveLuminous) {
            this.shaderMode = shaderMode;
            this.gui = gui;
            this.firstPersonDepthSlice = firstPersonDepthSlice;
            this.additiveLuminous = additiveLuminous;
        }
    }

    public enum ShellVariant {
        WORLD(0, false),
        GUI(1, false),
        FIRST_PERSON_FALLBACK(2, true);

        public final int shellMode;
        public final boolean firstPersonDepthSlice;

        ShellVariant(int shellMode, boolean firstPersonDepthSlice) {
            this.shellMode = shellMode;
            this.firstPersonDepthSlice = firstPersonDepthSlice;
        }
    }

    private static final Matrix4f INV_VIEW_ROT_SCRATCH = new Matrix4f();
    private static final Matrix4f GUI_ROT_SCRATCH = new Matrix4f();
    private static final float TAU = (float) (Math.PI * 2.0);

    private static float lastSpinClockSec = Float.NaN;
    private static float ringPhaseOuter;
    private static float ringPhaseCounter;
    private static float bladePulsePhase;
    private static float sheathSweepPhase;
    private static float shellWavePhase;

    @Nullable private static volatile ModConfig.FirstPersonGuardRingMode debugGuardModeOverride;
    @Nullable private static volatile Boolean debugHandBloomOverride;

    private TerminusBladeRenderTypes() {
    }

    public static void setDebugGuardModeOverride(@Nullable ModConfig.FirstPersonGuardRingMode mode) {
        debugGuardModeOverride = mode;
    }

    public static ModConfig.FirstPersonGuardRingMode effectiveGuardMode() {
        ModConfig.FirstPersonGuardRingMode ov = debugGuardModeOverride;
        return ov != null ? ov : TerminusConfigSnapshot.current().firstPersonGuardMode();
    }

    public static void setDebugHandBloomOverride(@Nullable Boolean enabled) {
        debugHandBloomOverride = enabled;
    }

    public static boolean effectiveHandBloomEnabled() {
        Boolean ov = debugHandBloomOverride;
        return ov != null ? ov : EngineConfigSnapshot.current().firstPersonHandHdrBloom();
    }

    public static void clearCaches() {
        resetContinuousPhases();
    }

    public static void resetContinuousPhases() {
        lastSpinClockSec = Float.NaN;
    }

    public static boolean allowFirstPersonDepthSlice() {
        return !FxCompat.shaderPackActive() || HandCompat.renderingLateHand;
    }

    private static float wrapTau(float rad) {
        float m = rad % TAU;
        return m < 0.0F ? (m + TAU) : m;
    }

    private static void advanceContinuousSpinPhases(float nowSec, float momentum, float sheathPulse) {
        if (Float.isNaN(lastSpinClockSec)) {
            lastSpinClockSec = nowSec;
            return;
        }
        if (nowSec == lastSpinClockSec) {
            return;
        }
        float dt = nowSec - lastSpinClockSec;
        lastSpinClockSec = nowSec;
        if (dt <= 0.0F || dt > 0.25F) {
            return;
        }
        float clampedDt = Math.min(dt, 0.05F);
        float m = Math.max(0.0F, Math.min(1.0F, momentum));
        float s = Math.max(0.0F, Math.min(1.0F, sheathPulse));
        ringPhaseOuter = wrapTau(ringPhaseOuter + clampedDt * (0.34F + m * 0.95F));
        ringPhaseCounter = wrapTau(ringPhaseCounter + clampedDt * (0.58F + m * 1.45F));
        bladePulsePhase = wrapTau(bladePulsePhase + clampedDt * (1.65F + m * 4.80F));
        sheathSweepPhase = wrapTau(sheathSweepPhase + clampedDt * (1.80F + s * 2.80F));
        shellWavePhase = wrapTau(shellWavePhase + clampedDt * (1.85F + m * 4.20F));
    }

    /** 上传刀体三态相变、蓝图抹除态、连续积分相位与程序化纹理。 */
    public static void applyBladeUniforms(
            @Nullable EngineShaderProgram shader,
            int shaderMode,
            boolean isGui,
            boolean hdrPass,
            boolean isFirstPerson,
            float swingMomentum
    ) {
        if (shader == null || shader.isClosed()) {
            return;
        }
        EngineQuality.Spec spec = EnginePipeline.INSTANCE.quality().effectiveSpec();
        int pomSteps;
        if (isGui) {
            pomSteps = 8;
        } else {
            pomSteps = switch (spec.preset()) {
                case ULTIMATE -> 28;
                case CINEMATIC -> 24;
                case BALANCED -> 14;
                case FALLBACK -> 8;
            };
        }
        float timeSec = EngineClock.renderTimeSeconds();
        float liberation = TerminusPhaseState.liberationPhase();
        float blueprint = TerminusPhaseState.blueprintPhase();
        float drawOrSheath = (shaderMode == 2) ? TerminusPhaseState.sheathPulse() : TerminusPhaseState.drawWavePos();
        float sealFlash = TerminusPhaseState.sheatheSealFlash();
        boolean guardHideInFp = effectiveGuardMode() == ModConfig.FirstPersonGuardRingMode.HIDDEN;

        advanceContinuousSpinPhases(timeSec, swingMomentum, TerminusPhaseState.sheathPulse());

        boolean hasLut = ProceduralAssets.INSTANCE.tryUploadNonBlocking();
        boolean hasNoise3D = hasLut && ProceduralAssets.INSTANCE.noise3dTexture() != 0;
        if (!hdrPass) {
            if (hasLut) {
                int bbTex = ProceduralAssets.INSTANCE.blackbodyLutTexture();
                int bnTex = ProceduralAssets.INSTANCE.blueNoiseTexture();
                EngineGlState.setShaderTexture(3, bbTex);
                EngineGlState.setShaderTexture(4, bnTex);
                shader.setSampler("Sampler3", bbTex);
                shader.setSampler("Sampler4", bnTex);
            } else {
                int fallback = EngineGlState.getShaderTexture(0);
                EngineGlState.setShaderTexture(3, fallback);
                EngineGlState.setShaderTexture(4, fallback);
                shader.setSampler("Sampler3", fallback);
                shader.setSampler("Sampler4", fallback);
            }
        }

        if (isGui) {
            GUI_ROT_SCRATCH.identity().rotateY(timeSec * 0.22F).rotateX(0.32F);
            shader.safeGetUniform("InvViewRot").set(GUI_ROT_SCRATCH);
        } else {
            Matrix4f view = EngineFrameCoordinator.capturedView();
            if (Math.abs(view.determinant()) > 1.0E-5F) {
                INV_VIEW_ROT_SCRATCH.set(view).m30(0.0F).m31(0.0F).m32(0.0F).m03(0.0F).m13(0.0F).m23(0.0F).m33(1.0F).transpose();
            } else {
                INV_VIEW_ROT_SCRATCH.identity();
            }
            shader.safeGetUniform("InvViewRot").set(INV_VIEW_ROT_SCRATCH);
        }

        shader.safeGetUniform("StTime").set(timeSec);
        shader.safeGetUniform("BladeConfig").set(
                (float) shaderMode, (float) pomSteps, isGui ? 1.0F : 0.0F, hdrPass ? 1.0F : 0.0F
        );
        shader.safeGetUniform("BladeMeta").set(
                1.05F, Math.max(0.0F, Math.min(1.0F, swingMomentum)), hasLut ? 1.0F : 0.0F, isFirstPerson ? 1.0F : 0.0F
        );
        shader.safeGetUniform("BladePhase").set(
                liberation, drawOrSheath, guardHideInFp ? 1.0F : 0.0F, hasNoise3D ? 1.0F : 0.0F
        );
        shader.safeGetUniform("BladeSpin").set(
                ringPhaseOuter, ringPhaseCounter, bladePulsePhase, sheathSweepPhase
        );
        shader.safeGetUniform("BladeBlueprint").set(
                blueprint, 0.0F, sealFlash, 0.0F
        );
    }

    public static void applyShellUniforms(
            @Nullable EngineShaderProgram shader, int shellMode, boolean hdrPass, float swingMomentum
    ) {
        if (shader == null || shader.isClosed()) {
            return;
        }
        if (!hdrPass) {
            shader.setSampler("Sampler1", EngineGlState.getShaderTexture(0));
        }
        float timeSec = EngineClock.renderTimeSeconds();
        advanceContinuousSpinPhases(timeSec, swingMomentum, TerminusPhaseState.sheathPulse());
        shader.safeGetUniform("StTime").set(timeSec);
        shader.safeGetUniform("ShellParams").set(
                1.02F, Math.max(0.0F, Math.min(1.0F, swingMomentum)), (float) shellMode, hdrPass ? 1.0F : 0.0F
        );
        shader.safeGetUniform("BladePhase").set(
                TerminusPhaseState.liberationPhase(), TerminusPhaseState.blueprintPhase(), 0.0F, 0.0F
        );
        shader.safeGetUniform("BladeSpin").set(shellWavePhase, 0.0F, 0.0F, 0.0F);
    }
}
