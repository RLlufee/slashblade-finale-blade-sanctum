package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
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
 * 无尽星空刀体着色器变体定义与动态 Uniform / 连续速度积分相位管理（MC 26.1.2 原生直绘适配版）。
 */
public final class StellarisBladeRenderTypes {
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
        FIRST_PERSON(0, true),
        FIRST_PERSON_HALO(2, true);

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

    private static volatile float currentSwingMomentum;
    private static float lastSpinClockSec = Float.NaN;
    private static float ringPhaseOuter;
    private static float ringPhaseCounter;
    private static float bladePulsePhase;
    private static float sheathSweepPhase;
    private static float shellWavePhase;

    private StellarisBladeRenderTypes() {
    }

    public static void setSwingMomentum(float momentum) {
        currentSwingMomentum = Math.max(0.0F, Math.min(1.0F, momentum));
    }

    public static float swingMomentum() {
        return currentSwingMomentum;
    }

    public static void clearCaches() {
        resetContinuousPhases();
    }

    public static void resetContinuousPhases() {
        lastSpinClockSec = Float.NaN;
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
        ringPhaseOuter = wrapTau(ringPhaseOuter + clampedDt * (0.42F + m * 0.95F));
        ringPhaseCounter = wrapTau(ringPhaseCounter + clampedDt * (1.10F + m * 1.85F));
        bladePulsePhase = wrapTau(bladePulsePhase + clampedDt * (3.20F + m * 6.50F));
        sheathSweepPhase = wrapTau(sheathSweepPhase + clampedDt * (2.40F + s * 3.00F));
        shellWavePhase = wrapTau(shellWavePhase + clampedDt * (4.20F + m * 5.20F));
    }

    /** 配置目标刀体着色器（cosmic / luminous / hdr）的全部动态 uniform、黑体/蓝噪声与 BladePhase。 */
    public static void applyBladeUniforms(
            @Nullable EngineShaderProgram shader,
            int shaderMode,
            boolean isGui,
            boolean hdrPass,
            boolean firstPerson,
            float momentum
    ) {
        if (shader == null || shader.isClosed()) {
            return;
        }
        float time = EngineClock.renderTimeSeconds();
        EngineQuality.Spec spec = EnginePipeline.INSTANCE.quality().effectiveSpec();
        float pomSteps;
        if (isGui) {
            pomSteps = 10.0F;
        } else {
            pomSteps = switch (spec.preset()) {
                case ULTIMATE -> 32.0F;
                case CINEMATIC -> 28.0F;
                case BALANCED -> 14.0F;
                case FALLBACK -> 8.0F;
            };
        }

        boolean assetsReady = ProceduralAssets.INSTANCE.tryUploadNonBlocking();
        if (assetsReady) {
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

        if (isGui) {
            GUI_ROT_SCRATCH.identity().rotateY(time * 0.24F).rotateX(0.32F);
            shader.safeGetUniform("InvViewRot").set(GUI_ROT_SCRATCH);
        } else {
            INV_VIEW_ROT_SCRATCH.set(EngineFrameCoordinator.capturedView());
            INV_VIEW_ROT_SCRATCH.m30(0.0F).m31(0.0F).m32(0.0F).m03(0.0F).m13(0.0F).m23(0.0F).m33(1.0F).transpose();
            shader.safeGetUniform("InvViewRot").set(INV_VIEW_ROT_SCRATCH);
        }

        float phase = StellarisPhaseState.bladePhase();
        float sheathPulse = StellarisPhaseState.sheathPulse();
        float waveOrSheath = (shaderMode == 2) ? sheathPulse : StellarisPhaseState.drawWavePos();
        boolean hideGuardFp = EngineConfigSnapshot.current().firstPersonGuardRingMode() == ModConfig.FirstPersonGuardRingMode.HIDDEN;
        float clampedMomentum = Math.max(0.0F, Math.min(1.0F, momentum));

        float spinOuter;
        float spinCounter;
        float spinPulse;
        float spinSheath;
        if (isGui) {
            spinOuter = wrapTau(time * 0.42F);
            spinCounter = wrapTau(time * 1.10F);
            spinPulse = wrapTau(time * 3.20F);
            spinSheath = wrapTau(time * 2.40F);
        } else {
            advanceContinuousSpinPhases(time, clampedMomentum, sheathPulse);
            spinOuter = ringPhaseOuter;
            spinCounter = ringPhaseCounter;
            spinPulse = bladePulsePhase;
            spinSheath = sheathSweepPhase;
        }

        shader.safeGetUniform("StTime").set(time);
        shader.safeGetUniform("BladeConfig").set((float) shaderMode, pomSteps, isGui ? 1.0F : 0.0F, hdrPass ? 1.0F : 0.0F);
        shader.safeGetUniform("BladeMeta").set(1.00F, clampedMomentum, assetsReady ? 1.0F : 0.0F, firstPerson ? 1.0F : 0.0F);
        shader.safeGetUniform("BladePhase").set(phase, waveOrSheath, hideGuardFp ? 1.0F : 0.0F, assetsReady ? 1.0F : 0.0F);
        shader.safeGetUniform("BladeSpin").set(spinOuter, spinCounter, spinPulse, spinSheath);
    }

    /** 配置目标刃壳着色器（bladeShell / bladeShellHdr）全部动态 uniform 与动态相变。 */
    public static void applyShellUniforms(@Nullable EngineShaderProgram shader, int shellMode, boolean hdrPass, float momentum) {
        if (shader == null || shader.isClosed()) {
            return;
        }
        if (!hdrPass) {
            shader.setSampler("Sampler1", EngineGlState.getShaderTexture(0));
        }
        float time = EngineClock.renderTimeSeconds();
        float clampedMomentum = Math.max(0.0F, Math.min(1.0F, momentum));
        float spinShell;
        if (shellMode == 1) {
            spinShell = wrapTau(time * 4.20F);
        } else {
            advanceContinuousSpinPhases(time, clampedMomentum, StellarisPhaseState.sheathPulse());
            spinShell = shellWavePhase;
        }
        shader.safeGetUniform("StTime").set(time);
        shader.safeGetUniform("ShellParams").set(1.00F, clampedMomentum, (float) shellMode, hdrPass ? 1.0F : 0.0F);
        shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), -1.0F, 0.0F, 0.0F);
        shader.safeGetUniform("BladeSpin").set(spinShell, 0.0F, 0.0F, 0.0F);
    }

    public static boolean allowFirstPersonDepthSlice() {
        return !FxCompat.shaderPackActive() || HandCompat.renderingLateHand;
    }
}
