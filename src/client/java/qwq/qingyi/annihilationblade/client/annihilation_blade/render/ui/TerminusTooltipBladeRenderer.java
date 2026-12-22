package qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusStickyTooltipController.FrameInteraction;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipShowcaseController.LawType;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gl.RenderFence;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;

/**
 * 交互式黑洞碎镜 Tooltip · 三维真实 OBJ 刀体 & 蓝图刀身×刀鞘微分离工程解剖渲染层（26.1.2 保留模式双阶段适配版）。
 * <p>
 * 为在 26.1.2 Retained-Mode GUI 中确保蓝图 CAD 爆炸导轨文字 0 帧延迟，本类拆分为：
 * <ol>
 *   <li>{@link #prepareFrame}：在 GUI 提取阶段纯 CPU 求解刀体/刀鞘矩阵并立即刷新 {@link #LAST_DISASSEMBLY_ANCHOR}；</li>
 *   <li>{@link #renderPrepared}：在 Stratum S1 {@code beforePass} 回调中以硬件隐藏线消隐绘制实心刀身/刀鞘与 CAD 特征线框。</li>
 * </ol>
 */
public final class TerminusTooltipBladeRenderer {
    private static final Identifier MODEL = Identifier.fromNamespaceAndPath("annihilationbladeex", "model/annihilation_blade.obj");
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("annihilationbladeex", "model/annihilation_blade.png");

    private static final float GUARD_PIVOT_X = 0.0F;
    private static final float GUARD_PIVOT_Y = 3.5F;
    private static final float MODEL_FULL_LENGTH = 336.2F;
    private static final float BLADE_CHORD_ALIGN_RAD = 0.0867F;

    private static final int PART_BLADE = 0;
    private static final int PART_HANDLE = 1;
    private static final int PART_LUMINOUS = 2;
    private static final int PART_SHEATH = 3;

    public record BlueprintBladeGuide(
            boolean alignedToCut,
            float dirXGl,
            float dirYGl,
            float bendAngleRad,
            float focusGlow,
            float visibilityWeight
    ) {
        public static final BlueprintBladeGuide DEFAULT = new BlueprintBladeGuide(false, 0.8988F, 0.4384F, 0.0F, 0.0F, 1.0F);
    }

    public static final class DisassemblyAnchor {
        public boolean valid;
        public float separationMix;
        public float bladeCollarGuiX;
        public float bladeCollarGuiY;
        public float sheathMouthGuiX;
        public float sheathMouthGuiY;
        public float bladeMidGuiX;
        public float bladeMidGuiY;
        public float sheathMidGuiX;
        public float sheathMidGuiY;
        public float guardGuiX;
        public float guardGuiY;
        public float tipGuiX;
        public float tipGuiY;

        void clear() {
            this.valid = false;
            this.separationMix = 0.0F;
        }
    }

    /** 预计算完成的单帧 3D 刀体渲染快照（由提取期构建，GL Pass 期消费）。 */
    public record PreparedFrame(
            int guiW,
            int guiH,
            FrameInteraction interaction,
            float clusterRadius,
            float timeSec,
            boolean activeSlashMode,
            boolean bpShowcaseMode,
            float bpMix,
            float bpScanEdge,
            float dirXGl,
            float dirYGl,
            float rawBend,
            float bendPulse,
            float beatPulse,
            float bodyAlpha,
            float glowAlpha,
            float sheathBodyAlpha,
            float bladeWireAlpha,
            float sheathWireAlpha,
            float focusGlow,
            Matrix4f bladeGuiMat,
            Matrix4f sheathGuiMat
    ) {
    }

    private static final Matrix4f GUI_PROJ_SCRATCH = new Matrix4f();
    private static final Vector3f VEC_SCRATCH = new Vector3f();
    private static final float[] VOID_ZONE_PX_SCRATCH = new float[4];
    private static final DisassemblyAnchor LAST_DISASSEMBLY_ANCHOR = new DisassemblyAnchor();

    @Nullable private static Mesh cachedMesh;
    @Nullable private static EngineVertexBuffer bodyVbo;
    @Nullable private static EngineVertexBuffer glowVbo;
    @Nullable private static EngineVertexBuffer sheathBodyVbo;
    @Nullable private static EngineVertexBuffer bladeWireVbo;
    @Nullable private static EngineVertexBuffer sheathWireVbo;
    private static boolean loadAttempted;
    private static boolean vboUploaded;

    private TerminusTooltipBladeRenderer() {
    }

    public static DisassemblyAnchor lastDisassemblyAnchor() {
        return LAST_DISASSEMBLY_ANCHOR;
    }

    /**
     * 在 Retained-Mode GUI 提取期（S2 文本提交之前）纯 CPU 求解本帧三维刀体/刀鞘矩阵并立即刷新 {@link #LAST_DISASSEMBLY_ANCHOR}。
     */
    @Nullable
    public static PreparedFrame prepareFrame(
            int guiW,
            int guiH,
            FrameInteraction interaction,
            float centerX,
            float centerY,
            float clusterRadius,
            float timeSec,
            BlueprintBladeGuide bpGuide,
            float poseTx,
            float poseTy
    ) {
        LAST_DISASSEMBLY_ANCHOR.clear();
        if (!TerminusShaders.tooltipBladeReady() || guiW <= 2 || guiH <= 2) {
            return null;
        }
        TerminusLiquidGlassPass glassPass = TerminusLiquidGlassPass.INSTANCE;
        float bpMix = glassPass.effectiveBlueprintMix(interaction.blueprintMix());
        float bpScanEdge = Mth.clamp(interaction.blueprintScanEdge(), 0.0F, 1.0F);

        TerminusTooltipShowcaseController.ShowcaseState law = interaction.showcase();
        TerminusTooltipShowcaseController.BladeMotionState motion = law.bladeMotion();
        float masterGate = smoothstep(0.015F, 0.14F, Mth.clamp(interaction.visibilityAlpha(), 0.0F, 1.0F));
        float visibility = Mth.clamp(interaction.visibilityAlpha(), 0.0F, 1.0F)
                * masterGate
                * smoothstep(0.015F, 0.20F, interaction.panelOpacity());
        if (visibility <= 0.002F) {
            return null;
        }

        float dismissSwallow = interaction.closing().active()
                ? interaction.closing().bladeSwallowPhase()
                : smoothstep(0.0F, 0.20F, Mth.clamp(interaction.singularityDismissProgress(), 0.0F, 1.0F));

        boolean activeSlashMode = motion.active() && motion.intensity() > 0.002F;
        boolean bpShowcaseMode = !activeSlashMode
                && bpMix > 0.008F
                && dismissSwallow < 0.96F
                && interaction.shardDeployProgress() > 0.12F
                && bpGuide.visibilityWeight() > 0.004F;

        if (!activeSlashMode && !bpShowcaseMode) {
            return null;
        }

        float camDist = Mth.clamp(interaction.camDist(), 6.2F, 24.0F);
        float zoomScale = Mth.clamp(TerminusStickyTooltipController.DEFAULT_CAM_DIST / camDist, 0.58F, 1.65F);
        float effectiveRadius = clusterRadius * zoomScale;

        float gazeLerp = 1.0F - Mth.clamp(interaction.panelOpacity(), 0.0F, 1.0F);
        float anchorX = Mth.lerp(gazeLerp, centerX, guiW * 0.5F);
        float anchorY = Mth.lerp(gazeLerp, centerY, guiH * 0.5F);

        float dirXGl;
        float dirYGl;
        float dirGuiX;
        float dirGuiY;
        float rawBend;
        float bendPulse;
        float beatPulse;
        float bodyAlpha;
        float glowAlpha;
        float sheathBodyAlpha;
        float bladeWireAlpha;
        float sheathWireAlpha;
        float focusGlow = Mth.clamp(bpGuide.focusGlow(), 0.0F, 1.0F);
        float modelScale;
        float angle;
        float yaw;
        float pitch;
        float guardWorldX;
        float guardWorldY;
        float sepProgress;
        float sheathShiftLocalX;
        float sheathShiftLocalY;
        float sheathShiftLocalZ;
        float sheathTiltZRad;

        if (activeSlashMode) {
            float progress = Mth.lerp(dismissSwallow, Mth.clamp(motion.progress(), 0.0F, 1.0F), 1.0F);
            float reveal = smoothstep(0.01F, 0.10F, progress) * (1.0F - smoothstep(0.74F, 0.88F, progress));
            if (reveal <= 0.004F) {
                return null;
            }
            dirXGl = motion.dirX();
            dirYGl = motion.dirY();
            float invDir = 1.0F / Math.max(Mth.sqrt(dirXGl * dirXGl + dirYGl * dirYGl), 1.0E-4F);
            dirXGl *= invDir;
            dirYGl *= invDir;
            dirGuiX = dirXGl;
            dirGuiY = -dirYGl;

            float guardOffset = effectiveRadius * evalGuardOffsetRatio(progress);
            rawBend = Mth.clamp(motion.bendAngleRad(), -0.50F, 0.50F);
            float bendRamp = smoothstep(0.10F, 0.56F, progress);
            float appliedBendGui = -rawBend * bendRamp;
            angle = (float) Math.atan2(dirGuiY, dirGuiX) - (float) Math.PI + BLADE_CHORD_ALIGN_RAD + appliedBendGui;
            float lateralBendOffset = effectiveRadius * (rawBend * 0.28F) * Mth.sin(progress * (float) Math.PI);
            float perpGuiX = -dirGuiY;
            float perpGuiY = dirGuiX;
            bendPulse = Mth.clamp(Math.abs(rawBend) / 0.32F, 0.0F, 1.0F)
                    * smoothstep(0.12F, 0.28F, progress)
                    * (1.0F - smoothstep(0.68F, 0.88F, progress));
            modelScale = Mth.clamp(effectiveRadius * 1.92F / MODEL_FULL_LENGTH, 0.34F, 1.52F);
            float divePhase = smoothstep(0.46F, 0.80F, progress);
            yaw = -0.20F - 0.14F * divePhase + interaction.orbitYawRad() * 0.34F;
            pitch = 0.28F + interaction.orbitPitchRad() * 0.40F;

            guardWorldX = anchorX + dirGuiX * guardOffset + perpGuiX * lateralBendOffset;
            guardWorldY = anchorY + dirGuiY * guardOffset + perpGuiY * lateralBendOffset;

            beatPulse = (float) Math.exp(-Math.abs(progress - 0.48F) * 14.0) * motion.intensity();
            float motionAlpha = motion.intensity() * (1.0F - dismissSwallow) * visibility;
            bodyAlpha = Mth.clamp((0.84F + 0.16F * motion.intensity()) * reveal * motionAlpha, 0.0F, 1.0F);
            glowAlpha = Mth.clamp((0.72F + 0.28F * beatPulse) * reveal * motionAlpha, 0.0F, 1.0F);

            float sheathReveal = bpMix * (1.0F - smoothstep(0.56F, 0.82F, progress));
            sepProgress = Mth.clamp(0.45F + progress * 0.95F, 0.0F, 1.35F);
            sheathShiftLocalX = -28.0F * sepProgress;
            sheathShiftLocalY = -15.0F * sepProgress;
            sheathShiftLocalZ = -9.0F * sepProgress;
            sheathTiltZRad = -0.028F * sepProgress;
            sheathBodyAlpha = Mth.clamp(0.58F * sheathReveal * reveal * motionAlpha, 0.0F, 1.0F);
            float zoneWireBoost = TerminusResonanceField.INSTANCE.hasActiveVoidZone() ? 1.0F : 0.0F;
            bladeWireAlpha = Mth.clamp(0.82F * Math.max(bpMix, zoneWireBoost) * reveal * motionAlpha, 0.0F, 1.0F);
            sheathWireAlpha = Mth.clamp(0.86F * sheathReveal * reveal * motionAlpha, 0.0F, 1.0F);
        } else {
            float deployFade = smoothstep(0.12F, 0.56F, interaction.shardDeployProgress());
            float bpAlpha = (1.0F - dismissSwallow) * visibility * deployFade * Mth.clamp(bpGuide.visibilityWeight(), 0.0F, 1.0F);
            if (bpAlpha <= 0.004F) {
                return null;
            }

            dirXGl = bpGuide.dirXGl();
            dirYGl = bpGuide.dirYGl();
            float invDir = 1.0F / Math.max(Mth.sqrt(dirXGl * dirXGl + dirYGl * dirYGl), 1.0E-4F);
            dirXGl *= invDir;
            dirYGl *= invDir;
            dirGuiX = dirXGl;
            dirGuiY = -dirYGl;
            rawBend = Mth.clamp(bpGuide.bendAngleRad(), -0.46F, 0.46F);
            bendPulse = 0.0F;
            beatPulse = 0.0F;

            float breath = Mth.sin(timeSec * 1.15F);
            float perpGuiX = -dirGuiY;
            float perpGuiY = dirGuiX;
            modelScale = Mth.clamp(effectiveRadius * (bpGuide.alignedToCut() ? 1.56F : 1.48F) / MODEL_FULL_LENGTH, 0.30F, 1.28F);

            if (bpGuide.alignedToCut()) {
                float guardDist = -effectiveRadius * 0.88F;
                float sideOff = effectiveRadius * (rawBend * 0.14F + 0.04F);
                guardWorldX = anchorX + dirGuiX * guardDist + perpGuiX * sideOff;
                guardWorldY = anchorY + dirGuiY * guardDist + perpGuiY * sideOff;
                angle = (float) Math.atan2(dirGuiY, dirGuiX) - (float) Math.PI + BLADE_CHORD_ALIGN_RAD - rawBend * 0.56F;
            } else {
                float chordOffset = effectiveRadius * 0.50F;
                float alongShift = -effectiveRadius * 0.72F;
                guardWorldX = anchorX + dirGuiX * alongShift + perpGuiX * chordOffset;
                guardWorldY = anchorY + dirGuiY * alongShift + perpGuiY * chordOffset;
                angle = (float) Math.atan2(dirGuiY, dirGuiX) - (float) Math.PI + BLADE_CHORD_ALIGN_RAD;
            }

            yaw = -0.24F + interaction.orbitYawRad() * 0.42F + breath * 0.032F;
            pitch = 0.24F + interaction.orbitPitchRad() * 0.45F + Mth.cos(timeSec * 0.92F) * 0.025F;

            float bladeCenterU = Mth.clamp((guardWorldX + dirGuiX * effectiveRadius * 0.52F) / Math.max(1.0F, (float) guiW), 0.0F, 1.0F);
            float localWave = TerminusTooltipProjection.evalBlueprintWave(bladeCenterU, bpMix, bpScanEdge);
            float sepEase = smoothstep(0.08F, 0.94F, localWave);
            sepProgress = sepEase * (0.94F + 0.06F * breath + 0.16F * focusGlow);

            sheathShiftLocalX = -38.0F * sepProgress;
            sheathShiftLocalY = -24.5F * sepProgress;
            sheathShiftLocalZ = -11.0F * sepProgress;
            sheathTiltZRad = -0.036F * sepProgress;

            float prominence = bpGuide.alignedToCut() ? (0.80F + 0.20F * focusGlow) : 0.76F;
            bodyAlpha = Mth.clamp(0.68F * prominence * bpAlpha, 0.0F, 1.0F);
            glowAlpha = Mth.clamp((0.24F + 0.10F * focusGlow) * prominence * bpAlpha, 0.0F, 1.0F);
            sheathBodyAlpha = Mth.clamp(0.46F * prominence * bpAlpha * smoothstep(0.02F, 0.35F, sepEase), 0.0F, 1.0F);
            bladeWireAlpha = Mth.clamp((0.86F + 0.14F * focusGlow) * prominence * bpAlpha, 0.0F, 1.0F);
            sheathWireAlpha = Mth.clamp((0.94F + 0.06F * focusGlow) * prominence * bpAlpha * smoothstep(0.02F, 0.28F, sepEase), 0.0F, 1.0F);
        }

        if (bodyAlpha <= 0.003F && glowAlpha <= 0.003F && bladeWireAlpha <= 0.003F && sheathWireAlpha <= 0.003F) {
            return null;
        }

        Matrix4f bladeGuiMat = new Matrix4f()
                .translation(poseTx + guardWorldX, poseTy + guardWorldY, 0.0F)
                .rotateZ(angle)
                .rotateY(yaw)
                .rotateX(pitch)
                .scale(modelScale, -modelScale, modelScale)
                .translate(-GUARD_PIVOT_X, -GUARD_PIVOT_Y, 0.0F);

        Matrix4f sheathGuiMat = new Matrix4f(bladeGuiMat)
                .translate(sheathShiftLocalX, sheathShiftLocalY, sheathShiftLocalZ);
        if (Math.abs(sheathTiltZRad) > 1.0E-4F) {
            sheathGuiMat.rotateZ(sheathTiltZRad);
        }

        if (sheathWireAlpha > 0.04F && sepProgress > 0.08F) {
            captureDisassemblyAnchor(bladeGuiMat, sheathGuiMat, sepProgress);
        }

        return new PreparedFrame(
                guiW, guiH, interaction, clusterRadius, timeSec,
                activeSlashMode, bpShowcaseMode, bpMix, bpScanEdge,
                dirXGl, dirYGl, rawBend, bendPulse, beatPulse,
                bodyAlpha, glowAlpha, sheathBodyAlpha, bladeWireAlpha, sheathWireAlpha, focusGlow,
                bladeGuiMat, sheathGuiMat
        );
    }

    /** 在 Stratum S1 {@code beforePass} 回调中以硬件隐藏线消隐绘制预计算的三维刀体与 CAD 特征线框。 */
    public static boolean renderPrepared(EngineGuiBridge.GuiPassContext ctx, @Nullable PreparedFrame frame) {
        if (ctx == null || frame == null || !TerminusShaders.tooltipBladeReady()) {
            return false;
        }
        EngineShaderProgram shader = TerminusShaders.tooltipBlade;
        if (shader == null) {
            return false;
        }
        int savedDrawFbo = EngineGlBackend.resolveTargetFbo(ctx.mainTarget());
        int fbW = ctx.fbWidth();
        int fbH = ctx.fbHeight();
        if (savedDrawFbo <= 0 || fbW <= 2 || fbH <= 2) {
            return false;
        }
        if (!ensureGpuBuffers()) {
            return false;
        }

        TerminusLiquidGlassPass glassPass = TerminusLiquidGlassPass.INSTANCE;
        FrameInteraction interaction = frame.interaction();
        TerminusTooltipShowcaseController.ShowcaseState law = interaction.showcase();
        float camDist = Mth.clamp(interaction.camDist(), 6.2F, 24.0F);
        float bhCxFb = glassPass.lastBhCxFb();
        float bhCyFb = glassPass.lastBhCyFb();
        float fovScaleFb = glassPass.lastFovScaleFb();
        float horizonRadiusFb = computeHorizonRadiusPx(fovScaleFb, camDist, interaction.orbitSpinEnergy());
        float splitShiftFb = 0.0F;
        if (frame.activeSlashMode() && law.activeLaw() == LawType.DANKONG && law.intensity() > 0.005F) {
            float splitEnv = smoothstep(0.14F, 0.34F, law.progress())
                    * (1.0F - smoothstep(0.72F, 0.94F, law.progress()))
                    * law.intensity();
            splitShiftFb = fovScaleFb * 0.082F * splitEnv;
        }
        float guiScale = Math.max(1.0F, 0.5F * ((float) fbW / (float) frame.guiW() + (float) fbH / (float) frame.guiH()));

        try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusTooltipBlade")) {
            GlGuard guard = GlGuard.capture();
            try {
                GlGuard.syncBlendCache();
                int bladeTexId = EngineGlBackend.glTextureId(TEXTURE);
                TerminusGuiColorPass.guiOrtho(frame.guiW(), frame.guiH(), GUI_PROJ_SCRATCH);

                EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
                EngineGlState.viewport(0, 0, fbW, fbH);
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                EngineGlState.disableCull();
                EngineGlState.enableDepthTest();
                EngineGlState.depthFunc(GL11.GL_LEQUAL);
                EngineGlState.depthMask(true);
                GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
                EngineGlState.enableBlend();
                EngineGlState.blendFuncSeparate(
                        GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA,
                        GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA
                );

                // Pass 1：实心刀身/刀柄与刀鞘消隐壳写入深度缓冲 + 发光刃纹/星环刀镡
                float fieldVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(interaction);
                float rPxX = frame.clusterRadius() * ((float) fbW / (float) frame.guiW());
                float rPxY = frame.clusterRadius() * ((float) fbH / (float) frame.guiH());
                TerminusResonanceField.INSTANCE.fillVoidZonePxUniform(bhCxFb, bhCyFb, rPxX, rPxY, fieldVis, VOID_ZONE_PX_SCRATCH);

                shader.setSampler("Sampler0", bladeTexId);
                shader.safeGetUniform("OutSize").set((float) fbW, (float) fbH);
                shader.safeGetUniform("BhHorizonMeta").set(bhCxFb, bhCyFb, fovScaleFb, horizonRadiusFb);
                shader.safeGetUniform("SlashSplitMeta").set(frame.dirXGl(), frame.dirYGl(), splitShiftFb, frame.beatPulse());
                shader.safeGetUniform("BladeStyleMeta").set(frame.bpMix(), guiScale, frame.bodyAlpha(), frame.glowAlpha());
                shader.safeGetUniform("BendMeta").set(frame.bendPulse(), frame.rawBend() >= 0.0F ? 1.0F : -1.0F, frame.sheathBodyAlpha(), frame.focusGlow());
                shader.safeGetUniform("BlueprintWaveMeta").set(frame.bpScanEdge(), frame.timeSec(), frame.bpShowcaseMode() ? 1.0F : 0.0F, 0.0F);
                shader.safeGetUniform("VoidZonePx").set(
                        VOID_ZONE_PX_SCRATCH[0], VOID_ZONE_PX_SCRATCH[1], VOID_ZONE_PX_SCRATCH[2], VOID_ZONE_PX_SCRATCH[3]
                );

                if (bodyVbo != null && frame.bodyAlpha() > 0.003F) {
                    drawVboWithMatrix(shader, bodyVbo, frame.bladeGuiMat(), GUI_PROJ_SCRATCH);
                }
                if (sheathBodyVbo != null && frame.sheathBodyAlpha() > 0.003F) {
                    drawVboWithMatrix(shader, sheathBodyVbo, frame.sheathGuiMat(), GUI_PROJ_SCRATCH);
                }
                if (glowVbo != null && frame.glowAlpha() > 0.003F) {
                    EngineGlState.depthMask(false);
                    drawVboWithMatrix(shader, glowVbo, frame.bladeGuiMat(), GUI_PROJ_SCRATCH);
                }

                // Pass 2：蓝图 CAD 特征边线稿（依赖 Pass 1 深度缓冲硬件隐藏线消隐）
                EngineShaderProgram wireShader = TerminusShaders.tooltipBladeWire;
                boolean allowWire = frame.bpMix() > 0.008F || VOID_ZONE_PX_SCRATCH[3] > 0.008F;
                if (wireShader != null && allowWire && (frame.bladeWireAlpha() > 0.004F || frame.sheathWireAlpha() > 0.004F)) {
                    EngineGlState.depthMask(false);
                    wireShader.safeGetUniform("OutSize").set((float) fbW, (float) fbH);
                    wireShader.safeGetUniform("BhHorizonMeta").set(bhCxFb, bhCyFb, fovScaleFb, horizonRadiusFb);
                    wireShader.safeGetUniform("SlashSplitMeta").set(frame.dirXGl(), frame.dirYGl(), splitShiftFb, frame.beatPulse());
                    wireShader.safeGetUniform("WireStyleMeta").set(frame.bpMix(), frame.bpScanEdge(), frame.timeSec(), guiScale);
                    wireShader.safeGetUniform("WireAlphaMeta").set(frame.bladeWireAlpha(), frame.sheathWireAlpha(), frame.focusGlow(), frame.bpShowcaseMode() ? 1.0F : 0.0F);
                    wireShader.safeGetUniform("VoidZonePx").set(
                            VOID_ZONE_PX_SCRATCH[0], VOID_ZONE_PX_SCRATCH[1], VOID_ZONE_PX_SCRATCH[2], VOID_ZONE_PX_SCRATCH[3]
                    );

                    if (bladeWireVbo != null && frame.bladeWireAlpha() > 0.004F) {
                        drawVboWithMatrix(wireShader, bladeWireVbo, frame.bladeGuiMat(), GUI_PROJ_SCRATCH);
                    }
                    if (sheathWireVbo != null && frame.sheathWireAlpha() > 0.004F) {
                        drawVboWithMatrix(wireShader, sheathWireVbo, frame.sheathGuiMat(), GUI_PROJ_SCRATCH);
                    }
                }
            } finally {
                guard.restore();
                GlGuard.syncBlendCache();
            }
        }
        return true;
    }

    private static void drawVboWithMatrix(EngineShaderProgram shader, EngineVertexBuffer vbo, Matrix4f mvMatrix, Matrix4f projMatrix) {
        shader.setDefaultUniforms(mvMatrix, projMatrix);
        vbo.bind();
        shader.apply();
        try {
            vbo.draw();
        } finally {
            shader.clear();
            EngineVertexBuffer.unbind();
        }
    }

    private static void captureDisassemblyAnchor(Matrix4f bladeGuiMat, Matrix4f sheathGuiMat, float sepProgress) {
        DisassemblyAnchor a = LAST_DISASSEMBLY_ANCHOR;
        a.valid = true;
        a.separationMix = Mth.clamp(sepProgress, 0.0F, 1.0F);

        VEC_SCRATCH.set(-37.0F, -3.5F, 0.0F).mulPosition(bladeGuiMat);
        a.bladeCollarGuiX = VEC_SCRATCH.x;
        a.bladeCollarGuiY = VEC_SCRATCH.y;

        VEC_SCRATCH.set(-37.0F, -3.5F, 0.0F).mulPosition(sheathGuiMat);
        a.sheathMouthGuiX = VEC_SCRATCH.x;
        a.sheathMouthGuiY = VEC_SCRATCH.y;

        VEC_SCRATCH.set(-168.0F, -7.5F, 0.0F).mulPosition(bladeGuiMat);
        a.bladeMidGuiX = VEC_SCRATCH.x;
        a.bladeMidGuiY = VEC_SCRATCH.y;

        VEC_SCRATCH.set(-168.0F, -7.5F, 0.0F).mulPosition(sheathGuiMat);
        a.sheathMidGuiX = VEC_SCRATCH.x;
        a.sheathMidGuiY = VEC_SCRATCH.y;

        VEC_SCRATCH.set(GUARD_PIVOT_X, GUARD_PIVOT_Y, 0.0F).mulPosition(bladeGuiMat);
        a.guardGuiX = VEC_SCRATCH.x;
        a.guardGuiY = VEC_SCRATCH.y;

        VEC_SCRATCH.set(-291.0F, -21.5F, 0.0F).mulPosition(bladeGuiMat);
        a.tipGuiX = VEC_SCRATCH.x;
        a.tipGuiY = VEC_SCRATCH.y;
    }

    public static float evalGuardOffsetRatio(float progress) {
        float p = Mth.clamp(progress, 0.0F, 1.0F);
        if (p <= 0.18F) {
            float u = p / 0.18F;
            float easeOut = 1.0F - (1.0F - u) * (1.0F - u) * (1.0F - u);
            return Mth.lerp(easeOut, -2.46F, -1.42F);
        }
        if (p <= 0.50F) {
            float u = (p - 0.18F) / 0.32F;
            float damped = u * (2.0F - u);
            return Mth.lerp(damped, -1.42F, -1.12F);
        }
        float u = Mth.clamp((p - 0.50F) / 0.32F, 0.0F, 1.0F);
        float pullIn = u * u * (2.2F - 1.2F * u);
        return Mth.lerp(pullIn, -1.12F, -0.20F);
    }

    public static float computeHorizonRadiusPx(float fovScaleFb, float camDist, float spinEnergy) {
        float d = Mth.clamp(camDist, 6.2F, 24.0F);
        float focalLen = 2.18F - Mth.clamp(spinEnergy, 0.0F, 1.0F) * 0.15F;
        float hCrit = 1.0F / Mth.sqrt((4.0F / 27.0F) + 1.0F / (d * d * d));
        float horizonNorm = focalLen * hCrit / Mth.sqrt(Math.max(d * d - hCrit * hCrit, 1.0E-4F));
        return Math.max(8.0F, fovScaleFb * horizonNorm);
    }

    public static void invalidate() {
        cachedMesh = null;
        loadAttempted = false;
        vboUploaded = false;
        release();
    }

    public static void release() {
        EngineVertexBuffer b = bodyVbo;
        EngineVertexBuffer g = glowVbo;
        EngineVertexBuffer sb = sheathBodyVbo;
        EngineVertexBuffer bw = bladeWireVbo;
        EngineVertexBuffer sw = sheathWireVbo;
        bodyVbo = null;
        glowVbo = null;
        sheathBodyVbo = null;
        bladeWireVbo = null;
        sheathWireVbo = null;
        vboUploaded = false;
        if (b == null && g == null && sb == null && bw == null && sw == null) {
            return;
        }
        Runnable cleanup = () -> {
            closeVbo(b);
            closeVbo(g);
            closeVbo(sb);
            closeVbo(bw);
            closeVbo(sw);
        };
        if (RenderSystem.isOnRenderThread()) {
            cleanup.run();
        } else {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(cleanup);
            }
        }
    }

    private static void closeVbo(@Nullable EngineVertexBuffer vbo) {
        if (vbo != null) {
            vbo.close();
        }
    }

    private static boolean ensureGpuBuffers() {
        Mesh m = mesh();
        if (m == null || m.blade().vertexCount() == 0 || m.handle().vertexCount() == 0) {
            return false;
        }
        if (vboUploaded && bodyVbo != null && !bodyVbo.isInvalid()) {
            return true;
        }
        release();

        BufferBuilder bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
        TerminusBladeObjMeshLoader.appendPartVertices(bb, m.blade(), PART_BLADE, 206, 228, 255);
        TerminusBladeObjMeshLoader.appendPartVertices(bb, m.handle(), PART_HANDLE, 224, 234, 255);
        MeshData bodyBuf = bb.build();
        if (bodyBuf != null) {
            bodyVbo = uploadStatic(bodyBuf);
        }

        if (m.bladeLuminous().vertexCount() > 0) {
            bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
            TerminusBladeObjMeshLoader.appendPartVertices(bb, m.bladeLuminous(), PART_LUMINOUS, 170, 234, 255);
            MeshData glowBuf = bb.build();
            if (glowBuf != null) {
                glowVbo = uploadStatic(glowBuf);
            }
        }

        if (m.sheath().vertexCount() > 0) {
            bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
            TerminusBladeObjMeshLoader.appendPartVertices(bb, m.sheath(), PART_SHEATH, 220, 230, 245);
            MeshData sheathBuf = bb.build();
            if (sheathBuf != null) {
                sheathBodyVbo = uploadStatic(sheathBuf);
            }
        }

        bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
        int bladeEdges = 0;
        bladeEdges += TerminusBladeObjMeshLoader.appendFeatureEdges(bb, m.bladeEdges(), PART_BLADE, 1.02F, 245, 252, 255, 255);
        bladeEdges += TerminusBladeObjMeshLoader.appendFeatureEdges(bb, m.handleEdges(), PART_HANDLE, 0.96F, 230, 242, 255, 242);
        bladeEdges += TerminusBladeObjMeshLoader.appendFeatureEdges(bb, m.luminousEdges(), PART_LUMINOUS, 0.78F, 180, 236, 255, 210);
        MeshData bladeWireBuf = bb.build();
        if (bladeWireBuf != null) {
            if (bladeEdges > 0) {
                bladeWireVbo = uploadStatic(bladeWireBuf);
            } else {
                bladeWireBuf.close();
            }
        }

        bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
        int sheathEdges = TerminusBladeObjMeshLoader.appendFeatureEdges(bb, m.sheathEdges(), PART_SHEATH, 1.00F, 244, 250, 255, 245);
        MeshData sheathWireBuf = bb.build();
        if (sheathWireBuf != null) {
            if (sheathEdges > 0) {
                sheathWireVbo = uploadStatic(sheathWireBuf);
            } else {
                sheathWireBuf.close();
            }
        }

        vboUploaded = true;
        return true;
    }

    private static EngineVertexBuffer uploadStatic(MeshData buf) {
        EngineVertexBuffer vbo = new EngineVertexBuffer();
        boolean uploaded = false;
        try {
            vbo.bind();
            vbo.upload(buf);
            uploaded = true;
            return vbo;
        } catch (Throwable throwable) {
            if (!uploaded) {
                buf.close();
            }
            vbo.close();
            throw throwable;
        } finally {
            EngineVertexBuffer.unbind();
        }
    }

    @Nullable
    private static Mesh mesh() {
        if (loadAttempted) {
            return cachedMesh;
        }
        loadAttempted = true;
        Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(MODEL);
        if (resource.isEmpty()) {
            AnnihilationBladeex.LOGGER.warn("[Terminus UI] Blade OBJ resource is unavailable: {}", MODEL);
            return null;
        }
        try (BufferedReader reader = resource.get().openAsReader()) {
            cachedMesh = parse(reader);
        } catch (IOException | RuntimeException exception) {
            AnnihilationBladeex.LOGGER.error("[Terminus UI] Failed to parse blade OBJ {}", MODEL, exception);
            cachedMesh = null;
        }
        return cachedMesh;
    }

    public static Mesh parse(BufferedReader reader) throws IOException {
        return TerminusBladeObjMeshLoader.parse(reader);
    }

    static FeatureEdge[] extractFeatureEdges(MeshPart part, float creaseCosThreshold, float majorCosThreshold, float minEdgeLen) {
        return TerminusBladeObjMeshLoader.extractFeatureEdges(part, creaseCosThreshold, majorCosThreshold, minEdgeLen);
    }

    private static float smoothstep(float edge0, float edge1, float value) {
        float t = Mth.clamp((value - edge0) / (edge1 - edge0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    public record FeatureEdge(float ax, float ay, float az, float bx, float by, float bz, boolean major) {
    }

    public record Mesh(
            MeshPart blade,
            MeshPart bladeLuminous,
            MeshPart handle,
            MeshPart sheath,
            FeatureEdge[] bladeEdges,
            FeatureEdge[] handleEdges,
            FeatureEdge[] luminousEdges,
            FeatureEdge[] sheathEdges
    ) {
    }

    public record MeshPart(float[] vertices) {
        public int vertexCount() {
            return this.vertices.length / 8;
        }
    }
}
