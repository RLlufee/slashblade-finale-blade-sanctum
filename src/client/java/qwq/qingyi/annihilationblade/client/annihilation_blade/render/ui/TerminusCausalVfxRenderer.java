package qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import net.minecraft.util.Mth;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gl.RenderFence;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;

/**
 * 交互式黑洞碎镜 Tooltip · 持久化空间因果干涉与「归墟回响」黑金轨迹渲染器（26.1.2 {@link EngineGuiBridge} 版）。
 */
public final class TerminusCausalVfxRenderer {
    public static final TerminusCausalVfxRenderer INSTANCE = new TerminusCausalVfxRenderer();
    private final float[] focusMetaScratch = new float[4];
    private final float[] voidZonePxScratch = new float[4];

    private TerminusCausalVfxRenderer() {
    }

    public static float evalFieldVisibilityAlpha(TerminusStickyTooltipController.FrameInteraction inter) {
        float panelVis = TerminusShardField.smoothstep(0.06F, 0.42F, Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F));
        float dismissFade = 1.0F - TerminusShardField.smoothstep(0.02F, 0.32F, Mth.clamp(inter.singularityDismissProgress(), 0.0F, 1.0F));
        return panelVis * dismissFade;
    }

    /** Pass Z1.5：全分辨率空间因果干涉场绘制（返回 true 表示已写入主画面，调用方需刷新 screenCopy）。 */
    public boolean renderPersistentFieldPass(
            EngineGuiBridge.GuiPassContext ctx,
            TerminusLiquidGlassPass.LayoutSpec spec,
            TerminusShardField field,
            float poseTx,
            float poseTy
    ) {
        TerminusLiquidGlassPass glassPass = TerminusLiquidGlassPass.INSTANCE;
        if (ctx == null || !glassPass.canRender() || !TerminusShaders.tooltipCausalFieldReady()) {
            return false;
        }
        TerminusCausalField causal = TerminusCausalField.INSTANCE;
        TerminusCausalHistory history = TerminusCausalHistory.INSTANCE;

        TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
        float masterAlpha = Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);
        float fieldVis = evalFieldVisibilityAlpha(inter);
        float echoMix = history.echoFieldMix();
        boolean hasFeatures = causal.hasAnyVisualFeature() || echoMix > 0.004F;
        if (!hasFeatures || masterAlpha <= 0.002F || fieldVis <= 0.002F) {
            return false;
        }

        EngineShaderProgram shader = TerminusShaders.tooltipCausalField;
        if (shader == null) {
            return false;
        }

        int savedDrawFbo = EngineGlBackend.resolveTargetFbo(ctx.mainTarget());
        int fbW = ctx.fbWidth();
        int fbH = ctx.fbHeight();
        if (savedDrawFbo <= 0 || fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
            return false;
        }

        double scaleX = (double) fbW / (double) spec.guiWidth();
        double scaleY = (double) fbH / (double) spec.guiHeight();
        float guiScale = (float) Math.max(1.0, 0.5 * (scaleX + scaleY));

        float gazeLerp = 1.0F - Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F);
        float defaultCx = (float) ((field.centerX() + poseTx) * scaleX);
        float defaultCy = (float) (fbH - (field.centerY() + poseTy) * scaleY);
        float gazeCx = (float) (fbW * 0.5 + poseTx * scaleX);
        float gazeCy = (float) (fbH * 0.5 - poseTy * scaleY);
        float bhCxPx = Mth.lerp(gazeLerp, defaultCx, gazeCx);
        float bhCyPx = Mth.lerp(gazeLerp, defaultCy, gazeCy);
        float rPxX = (float) (field.clusterRadius() * scaleX);
        float rPxY = (float) (field.clusterRadius() * scaleY);

        try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusCausalField")) {
            GlGuard guard = GlGuard.capture();
            try {
                GlGuard.syncBlendCache();
                glassPass.ensureFullscreenVboReady();

                int screenTex = glassPass.screenCopyTexture();
                int blueTex = glassPass.blueNoiseTextureOrFallback();
                float bpMix = glassPass.effectiveBlueprintMix(inter.blueprintMix());

                GL11.glDisable(GL11.GL_SCISSOR_TEST);
                EngineGlState.disableDepthTest();
                EngineGlState.depthMask(false);
                EngineGlState.disableCull();
                glassPass.setupPremultAlphaBlendInternal();
                EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
                EngineGlState.viewport(0, 0, fbW, fbH);

                shader.setSampler("Sampler0", screenTex);
                shader.setSampler("Sampler1", blueTex);
                shader.safeGetUniform("OutSize").set((float) fbW, (float) fbH);
                shader.safeGetUniform("CausalCoordMeta").set(bhCxPx, bhCyPx, rPxX, rPxY);
                shader.safeGetUniform("CausalStyleMeta").set(spec.timeSec(), bpMix, inter.blueprintScanEdge(), guiScale);
                shader.safeGetUniform("EchoMeta").set(echoMix, history.echoProgress(), history.echoOriginNormX(), history.echoOriginNormY());
                TerminusBlueprintInspector.INSTANCE.fillPackedFocusUniforms(causal, this.focusMetaScratch);
                shader.safeGetUniform("FocusCausalMeta").set(
                        this.focusMetaScratch[0], this.focusMetaScratch[1], this.focusMetaScratch[2], this.focusMetaScratch[3]
                );
                TerminusResonanceField.INSTANCE.fillVoidZonePxUniform(bhCxPx, bhCyPx, rPxX, rPxY, fieldVis, this.voidZonePxScratch);
                shader.safeGetUniform("VoidZonePx").set(
                        this.voidZonePxScratch[0], this.voidZonePxScratch[1], this.voidZonePxScratch[2], this.voidZonePxScratch[3]
                );
                bindCausalFieldUniforms(shader, causal, fieldVis, masterAlpha);

                glassPass.drawFullscreenTriangleInternal(shader);
                return true;
            } catch (Throwable throwable) {
                AnnihilationBladeex.LOGGER.error("[Terminus UI] Persistent causal field pass failed safely.", throwable);
                return false;
            } finally {
                guard.restore();
                GlGuard.syncBlendCache();
            }
        }
    }

    /** 通用持久因果场定长 {@code vec4} Uniform 绑定辅助。 */
    public static void bindCausalFieldUniforms(
            EngineShaderProgram shader,
            TerminusCausalField causal,
            float fieldVisAlpha,
            float extraW
    ) {
        int packedCuts = 0;
        for (int i = 0; i < TerminusCausalField.MAX_CUT_SCARS; i++) {
            TerminusCausalField.CutScar c = causal.cutAt(i);
            if (!c.active || c.weight <= 0.002F) {
                continue;
            }
            int slot = packedCuts++;
            shader.safeGetUniform("CutEnd" + slot).set(c.startX, c.startY, c.endX, c.endY);
            shader.safeGetUniform("CutCtrl" + slot).set(c.ctrlX, c.ctrlY, c.bendStrength, c.weight);
            float revMix = (c.closing && c.reverseClosing) ? 1.0F : 0.0F;
            shader.safeGetUniform("CutTag" + slot).set(c.capturedSmooth, c.orderNorm, revMix, c.bendT);
        }
        for (int slot = packedCuts; slot < TerminusCausalField.MAX_CUT_SCARS; slot++) {
            shader.safeGetUniform("CutEnd" + slot).set(0.0F, 0.0F, 0.0F, 0.0F);
            shader.safeGetUniform("CutCtrl" + slot).set(0.0F, 0.0F, 0.0F, 0.0F);
            shader.safeGetUniform("CutTag" + slot).set(0.0F, 1.0F, 0.0F, 0.5F);
        }

        int packedVortices = 0;
        for (int i = 0; i < TerminusCausalField.MAX_RIFT_VORTICES; i++) {
            TerminusCausalField.RiftVortex v = causal.vortexAt(i);
            if (!v.active || v.weight <= 0.002F) {
                continue;
            }
            int slot = packedVortices++;
            shader.safeGetUniform("VortexPos" + slot).set(v.cx, v.cy, v.radius, v.weight);
            float spinAndSlice = (v.spinSign >= 0.0F ? 1.0F : -1.0F) * (1.0F + Mth.clamp(v.slicePulse, 0.0F, 1.0F));
            shader.safeGetUniform("VortexTag" + slot).set(v.guideDirX, v.guideDirY, v.anchoredSmooth, spinAndSlice);
        }
        for (int slot = packedVortices; slot < TerminusCausalField.MAX_RIFT_VORTICES; slot++) {
            shader.safeGetUniform("VortexPos" + slot).set(0.0F, 0.0F, 0.44F, 0.0F);
            shader.safeGetUniform("VortexTag" + slot).set(1.0F, 0.0F, 0.0F, 1.0F);
        }

        shader.safeGetUniform("CausalGlobal").set((float) packedCuts, (float) packedVortices, fieldVisAlpha, extraW);
    }

    /** 在 Pass Z2B GL 阶段绘制「归墟回响」真实历史倒放期的黑金多边形残影轮廓与因果逆溯轨迹丝带。 */
    public void renderRewindOverlayVfx(
            EngineGuiBridge.GuiPassContext ctx,
            TerminusShardField field,
            float masterAlpha,
            boolean bpVisual,
            float timeSec,
            float poseTx,
            float poseTy
    ) {
        if (ctx == null || masterAlpha <= 0.01F) {
            return;
        }
        TerminusCausalHistory history = TerminusCausalHistory.INSTANCE;
        if (!history.hasActiveRewindVisuals()) {
            return;
        }

        TerminusCausalHistory.ShardRewindVisual[] visuals = history.visuals();
        int limit = Math.min(field.coreCount() + field.loreCount(), visuals.length);

        BufferBuilder bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        int triCount = 0;

        float mainR = bpVisual ? 0.96F : 0.99F;
        float mainG = bpVisual ? 0.99F : 0.78F;
        float mainB = bpVisual ? 1.00F : 0.38F;
        float hiR = bpVisual ? 0.98F : 1.00F;
        float hiG = bpVisual ? 0.99F : 0.95F;
        float hiB = bpVisual ? 1.00F : 0.80F;

        for (int i = 0; i < limit; i++) {
            TerminusCausalHistory.ShardRewindVisual vis = visuals[i];
            if (!vis.active) {
                continue;
            }
            TerminusShardField.Shard s = field.shardAt(vis.shardSlot);
            if (!s.active || s.vertexCount < 3) {
                continue;
            }

            if (vis.ribbonCount >= 2) {
                for (int k = 0; k < vis.ribbonCount - 1; k++) {
                    float t0 = (float) k / (float) (vis.ribbonCount - 1);
                    float t1 = (float) (k + 1) / (float) (vis.ribbonCount - 1);
                    float x0 = vis.ribbonX[k];
                    float y0 = vis.ribbonY[k];
                    float x1 = vis.ribbonX[k + 1];
                    float y1 = vis.ribbonY[k + 1];
                    float dx = x1 - x0;
                    float dy = y1 - y0;
                    float len = Mth.sqrt(dx * dx + dy * dy);
                    if (len < 0.35F) {
                        continue;
                    }
                    float nx = -dy / len;
                    float ny = dx / len;
                    float w0 = Mth.lerp(t0, 2.2F, 0.35F);
                    float w1 = Mth.lerp(t1, 2.2F, 0.35F);
                    float a0 = (1.0F - t0 * 0.78F) * masterAlpha * 0.56F;
                    float a1 = (1.0F - t1 * 0.78F) * masterAlpha * 0.56F;
                    emitTaperedSegment(bb, x0, y0, x1, y1, nx, ny, w0, w1, mainR, mainG, mainB, a0, a1);
                    emitTaperedSegment(bb, x0, y0, x1, y1, nx, ny, w0 * 0.42F, w1 * 0.42F, hiR, hiG, hiB, a0 * 0.92F, a1 * 0.92F);
                    triCount += 4;
                }
            }

            int nVerts = Math.min(s.vertexCount, TerminusShardField.MAX_POLY_VERTS);
            for (int g = 0; g < vis.ghostCount; g++) {
                float ga = vis.ghostAlpha[g] * masterAlpha;
                if (ga <= 0.015F) {
                    continue;
                }
                float gx = vis.ghostX[g];
                float gy = vis.ghostY[g];
                float cosR = Mth.cos(vis.ghostRot[g]);
                float sinR = Mth.sin(vis.ghostRot[g]);
                float scale = s.curScale;
                float lineHalfW = Math.max(0.45F, 0.85F - g * 0.16F);
                float pulse = 0.85F + 0.15F * Mth.sin(timeSec * 9.0F + i * 1.3F + g);

                for (int v = 0; v < nVerts; v++) {
                    int vn = (v + 1) % nVerts;
                    float lx0 = s.polyX[v] * scale;
                    float ly0 = s.polyY[v] * scale;
                    float lx1 = s.polyX[vn] * scale;
                    float ly1 = s.polyY[vn] * scale;
                    float ax = gx + (lx0 * cosR - ly0 * sinR);
                    float ay = gy + (lx0 * sinR + ly0 * cosR);
                    float bx = gx + (lx1 * cosR - ly1 * sinR);
                    float by = gy + (lx1 * sinR + ly1 * cosR);
                    float dx = bx - ax;
                    float dy = by - ay;
                    float len = Mth.sqrt(dx * dx + dy * dy);
                    if (len < 0.5F) {
                        continue;
                    }
                    float nx = -dy / len;
                    float ny = dx / len;
                    float edgeA = ga * pulse;
                    emitTaperedSegment(bb, ax, ay, bx, by, nx, ny, lineHalfW, lineHalfW, mainR, mainG, mainB, edgeA, edgeA);
                    triCount += 2;
                }
            }
        }

        MeshData rendered = bb.build();
        if (rendered != null) {
            if (triCount > 0) {
                TerminusGuiColorPass.drawMesh(ctx, rendered, poseTx, poseTy, true);
            } else {
                rendered.close();
            }
        }
    }

    private static void emitTaperedSegment(
            BufferBuilder bb,
            float x0, float y0,
            float x1, float y1,
            float nx, float ny,
            float hw0, float hw1,
            float r, float g, float b,
            float a0, float a1
    ) {
        float ax = x0 + nx * hw0;
        float ay = y0 + ny * hw0;
        float bx = x0 - nx * hw0;
        float by = y0 - ny * hw0;
        float cx = x1 + nx * hw1;
        float cy = y1 + ny * hw1;
        float dx = x1 - nx * hw1;
        float dy = y1 - ny * hw1;

        bb.addVertex(ax, ay, 0.0F).setColor(r, g, b, a0);
        bb.addVertex(bx, by, 0.0F).setColor(r, g, b, a0);
        bb.addVertex(cx, cy, 0.0F).setColor(r, g, b, a1);

        bb.addVertex(cx, cy, 0.0F).setColor(r, g, b, a1);
        bb.addVertex(bx, by, 0.0F).setColor(r, g, b, a0);
        bb.addVertex(dx, dy, 0.0F).setColor(r, g, b, a1);
    }
}
