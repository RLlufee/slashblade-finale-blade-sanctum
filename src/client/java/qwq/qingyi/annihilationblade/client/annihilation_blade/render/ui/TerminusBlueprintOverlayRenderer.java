package qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;

/**
 * 交互式黑洞碎镜 Tooltip · 蓝图结构解析 CAD 测绘标注与单线溯源渲染层（26.1.2 保留模式双阶段拆分版）。
 * <ul>
 *   <li>{@link #renderVectorLines}：在 Stratum S1 {@code afterPass}（Z2B 文字之前）单批绘制全部 CAD 矢量细线与导轨；</li>
 *   <li>{@link #renderTextOverlays}：在 Stratum S2 {@link GuiGraphicsExtractor} 阶段绘制全部无框工程编号与 2 行聚焦微注。</li>
 * </ul>
 */
public final class TerminusBlueprintOverlayRenderer {
    public static final TerminusBlueprintOverlayRenderer INSTANCE = new TerminusBlueprintOverlayRenderer();

    private static final int COLOR_BP_PORCELAIN = 0xFFF5FAFF;
    private static final int COLOR_BP_SILVER = 0xFFB8CBE8;
    private static final String[] SA_SECTOR_NAMES = {"SEC-I", "SEC-II", "SEC-III", "SEC-IV"};
    private static final float[][] SA_SECTOR_DIRS = {{-0.58F, 0.56F}, {0.58F, 0.56F}, {0.58F, -0.56F}, {-0.58F, -0.56F}};

    private final float[] tmpP0 = new float[2];
    private final float[] tmpP1 = new float[2];
    private final float[] tmpTan = new float[2];
    private final float[] tmpCandX = new float[4];
    private final float[] tmpCandY = new float[4];

    private TerminusBlueprintOverlayRenderer() {
    }

    /** 阶段 1（GL Pass）：单批合批渲染全部 CAD 矢量细线（刀鞘拆解导轨、锚点折引线、弯折角弧标、1~2 条溯源引线）。 */
    public void renderVectorLines(
            EngineGuiBridge.GuiPassContext ctx,
            TerminusCausalField causal,
            TerminusShardField shards,
            TerminusStickyTooltipController.FrameInteraction inter,
            float timeSec,
            float shakeX,
            float shakeY
    ) {
        if (ctx == null) {
            return;
        }
        TerminusBlueprintInspector inspector = TerminusBlueprintInspector.INSTANCE;
        float bpMix = inspector.blueprintVisualMix();
        float bpScan = inspector.blueprintScanEdge();
        float masterVis = inspector.fieldVisAlpha();
        if (bpMix <= 0.015F || masterVis <= 0.015F) {
            return;
        }

        int guiW = Math.max(2, ctx.guiWidth());
        float focusBlend = inspector.focusBlend();
        boolean hasFocus = inspector.hasActiveFocus();

        BufferBuilder bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        int triCount = 0;

        // 1A. 刀身 × 刀鞘工程微分离拆解虚线导轨
        TerminusTooltipBladeRenderer.DisassemblyAnchor bladeAnchor = TerminusTooltipBladeRenderer.lastDisassemblyAnchor();
        if (bladeAnchor.valid && bladeAnchor.separationMix > 0.12F) {
            float uBlade = Mth.clamp(bladeAnchor.bladeCollarGuiX / (float) guiW, 0.0F, 1.0F);
            float bladeWave = TerminusTooltipProjection.evalBlueprintWave(uBlade, bpMix, bpScan);
            float guideA = masterVis * bladeWave * bladeAnchor.separationMix * Mth.lerp(focusBlend, 0.62F, 0.34F);
            if (guideA > 0.03F) {
                float bx0 = bladeAnchor.bladeCollarGuiX - shakeX;
                float by0 = bladeAnchor.bladeCollarGuiY - shakeY;
                float sx0 = bladeAnchor.sheathMouthGuiX - shakeX;
                float sy0 = bladeAnchor.sheathMouthGuiY - shakeY;
                float bx1 = bladeAnchor.bladeMidGuiX - shakeX;
                float by1 = bladeAnchor.bladeMidGuiY - shakeY;
                float sx1 = bladeAnchor.sheathMidGuiX - shakeX;
                float sy1 = bladeAnchor.sheathMidGuiY - shakeY;

                triCount += emitDashedLine(bb, bx0, by0, sx0, sy0, 0.58F, 2.8F, 2.4F, 0.86F, 0.92F, 0.98F, guideA);
                triCount += emitDashedLine(bb, bx1, by1, sx1, sy1, 0.52F, 2.6F, 2.6F, 0.78F, 0.86F, 0.95F, guideA * 0.82F);
                triCount += emitHollowDiamond(bb, bx0, by0, 2.2F, 0.55F, 0.96F, 0.99F, 1.00F, guideA * 1.15F);
                triCount += emitHollowDiamond(bb, sx0, sy0, 2.2F, 0.55F, 0.90F, 0.95F, 1.00F, guideA);
            }
        }

        // 1B. 所有活跃断口编号折引线与空心菱形锚点
        int cutN = inspector.activeCutNodeCount();
        for (int i = 0; i < cutN; i++) {
            TerminusBlueprintInspector.CutScreenNode cn = inspector.cutNodeAt(i);
            if (!cn.active || cn.waveAlpha <= 0.04F) {
                continue;
            }
            float nodeDim = hasFocus ? (cn.isLinkedHighlight ? 1.0F : Mth.lerp(focusBlend, 1.0F, 0.24F)) : 1.0F;
            float alpha = masterVis * cn.weight * cn.waveAlpha * nodeDim;
            if (alpha <= 0.03F) {
                continue;
            }
            float ax = cn.anchorGuiX - shakeX;
            float ay = cn.anchorGuiY - shakeY;
            float lx = cn.labelGuiX - shakeX;
            float ly = cn.labelGuiY - shakeY;
            float bright = cn.isPrimaryFocus ? 1.00F : (cn.isLinkedHighlight ? 0.94F : 0.78F);
            float lineW = cn.isPrimaryFocus ? 0.82F : 0.64F;

            float elbowX = Mth.lerp(0.65F, ax, lx);
            float dirSign = (lx >= ax) ? 1.0F : -1.0F;
            float shelfEnd = lx + dirSign * 17.0F;
            triCount += emitLine(bb, ax, ay, elbowX, ly + 4.0F, lineW, 0.94F, 0.98F, 1.00F, alpha * bright * 0.82F);
            triCount += emitLine(bb, elbowX, ly + 4.0F, shelfEnd, ly + 4.0F, lineW, 0.94F, 0.98F, 1.00F, alpha * bright * 0.88F);
            triCount += emitHollowDiamond(bb, ax, ay, cn.isPrimaryFocus ? 3.0F : 2.2F, 0.65F, 0.97F, 0.99F, 1.00F, alpha * bright);

            if (cn.bendStrength > 0.12F && (cn.isPrimaryFocus || cn.isLinkedHighlight) && focusBlend > 0.05F) {
                TerminusCausalField.CutScar cut = causal.cutAt(cn.slotIndex);
                if (cut.active) {
                    triCount += emitBendAngleArc(bb, cut, inspector, shakeX, shakeY, alpha * focusBlend);
                }
            }
        }

        // 1C. 所有活跃涡眼编号折引线与空心圆环节点
        int vortexN = inspector.activeVortexNodeCount();
        for (int i = 0; i < vortexN; i++) {
            TerminusBlueprintInspector.VortexScreenNode vn = inspector.vortexNodeAt(i);
            if (!vn.active || vn.waveAlpha <= 0.04F) {
                continue;
            }
            float nodeDim = hasFocus ? (vn.isLinkedHighlight ? 1.0F : Mth.lerp(focusBlend, 1.0F, 0.24F)) : 1.0F;
            float alpha = masterVis * vn.weight * vn.waveAlpha * nodeDim;
            if (alpha <= 0.03F) {
                continue;
            }
            float ax = vn.anchorGuiX - shakeX;
            float ay = vn.anchorGuiY - shakeY;
            float lx = vn.labelGuiX - shakeX;
            float ly = vn.labelGuiY - shakeY;
            float bright = vn.isPrimaryFocus ? 1.00F : (vn.isLinkedHighlight ? 0.94F : 0.78F);
            float lineW = vn.isPrimaryFocus ? 0.82F : 0.64F;

            float elbowX = Mth.lerp(0.65F, ax, lx);
            float dirSign = (lx >= ax) ? 1.0F : -1.0F;
            float shelfEnd = lx + dirSign * 17.0F;
            triCount += emitLine(bb, ax, ay, elbowX, ly + 4.0F, lineW, 0.94F, 0.98F, 1.00F, alpha * bright * 0.82F);
            triCount += emitLine(bb, elbowX, ly + 4.0F, shelfEnd, ly + 4.0F, lineW, 0.94F, 0.98F, 1.00F, alpha * bright * 0.88F);
            triCount += emitHollowDiamond(bb, ax, ay, vn.isPrimaryFocus ? 3.0F : 2.2F, 0.65F, 0.97F, 0.99F, 1.00F, alpha * bright);
        }

        // 1C-2. 局部过去时窗（Ψ-0k）折引线与破门千刃出射向量扇形箭头
        TerminusResonanceField resField = TerminusResonanceField.INSTANCE;
        int winN = inspector.activeTimeWindowNodeCount();
        for (int i = 0; i < winN; i++) {
            TerminusBlueprintInspector.TimeWindowScreenNode wn = inspector.timeWindowNodeAt(i);
            if (!wn.active || wn.waveAlpha <= 0.04F) {
                continue;
            }
            float nodeDim = hasFocus ? (wn.isLinkedHighlight ? 1.0F : Mth.lerp(focusBlend, 1.0F, 0.24F)) : 1.0F;
            float alpha = masterVis * wn.weight * wn.waveAlpha * nodeDim;
            if (alpha <= 0.03F) {
                continue;
            }
            float ax = wn.anchorGuiX - shakeX;
            float ay = wn.anchorGuiY - shakeY;
            float lx = wn.labelGuiX - shakeX;
            float ly = wn.labelGuiY - shakeY;
            float bright = wn.isPrimaryFocus ? 1.00F : 0.86F;
            float lineW = wn.isPrimaryFocus ? 0.84F : 0.64F;

            float elbowX = Mth.lerp(0.65F, ax, lx);
            float dirSign = (lx >= ax) ? 1.0F : -1.0F;
            float shelfEnd = lx + dirSign * 22.0F;
            triCount += emitLine(bb, ax, ay, elbowX, ly + 4.0F, lineW, 0.96F, 0.98F, 1.00F, alpha * bright * 0.84F);
            triCount += emitLine(bb, elbowX, ly + 4.0F, shelfEnd, ly + 4.0F, lineW, 0.96F, 0.98F, 1.00F, alpha * bright * 0.90F);
            triCount += emitHollowDiamond(bb, ax, ay, wn.isPrimaryFocus ? 3.1F : 2.3F, 0.65F, 0.98F, 0.99F, 1.00F, alpha * bright);

            TerminusResonanceField.PhantomVolley volley = resField.phantomVolley();
            boolean isPortalForVolley = wn.phantomVolleyCount > 0
                    || (volley.active && volley.emergedFromTimeWindow && volley.primarySourceWindowId == wn.entityId);
            if (isPortalForVolley) {
                float wcx = wn.centerGuiX - shakeX;
                float wcy = wn.centerGuiY - shakeY;
                float bhCx = inspector.bhGuiCx() - shakeX;
                float bhCy = inspector.bhGuiCy() - shakeY;
                float toCenterAng = (float) Math.atan2(bhCy - wcy, bhCx - wcx);
                float vecLen = Math.min(44.0F, inspector.clusterRadius() * 0.36F);
                for (int v = -1; v <= 1; v++) {
                    float a = toCenterAng + v * 0.42F;
                    float ex = wcx + Mth.cos(a) * vecLen;
                    float ey = wcy + Mth.sin(a) * vecLen;
                    triCount += emitDashedLine(bb, wcx, wcy, ex, ey, 0.56F, 3.2F, 2.2F, 0.95F, 0.98F, 1.00F, alpha * 0.72F);
                    float backA1 = a + 2.65F;
                    float backA2 = a - 2.65F;
                    triCount += emitLine(bb, ex, ey, ex + Mth.cos(backA1) * 4.5F, ey + Mth.sin(backA1) * 4.5F, 0.62F, 0.98F, 0.99F, 1.00F, alpha * 0.85F);
                    triCount += emitLine(bb, ex, ey, ex + Mth.cos(backA2) * 4.5F, ey + Mth.sin(backA2) * 4.5F, 0.62F, 0.98F, 0.99F, 1.00F, alpha * 0.85F);
                }
            }
        }

        // 1C-3. 虚无权域局部球壳（∅-01）
        TerminusBlueprintInspector.VoidZoneScreenNode zn = inspector.voidZoneNode();
        if (zn.active && zn.waveAlpha > 0.04F) {
            float nodeDim = hasFocus ? (zn.isLinkedHighlight ? 1.0F : Mth.lerp(focusBlend, 1.0F, 0.24F)) : 1.0F;
            float alpha = masterVis * zn.weight * zn.waveAlpha * nodeDim;
            if (alpha > 0.03F) {
                float zcx = zn.centerGuiX - shakeX;
                float zcy = zn.centerGuiY - shakeY;
                float ax = zn.anchorGuiX - shakeX;
                float ay = zn.anchorGuiY - shakeY;
                float lx = zn.labelGuiX - shakeX;
                float ly = zn.labelGuiY - shakeY;
                float bright = zn.isPrimaryFocus ? 1.00F : 0.84F;
                float lineW = zn.isPrimaryFocus ? 0.84F : 0.64F;

                triCount += emitLine(bb, zcx - 4.0F, zcy, zcx + 4.0F, zcy, 0.55F, 0.92F, 0.96F, 1.00F, alpha * 0.68F);
                triCount += emitLine(bb, zcx, zcy - 4.0F, zcx, zcy + 4.0F, 0.55F, 0.92F, 0.96F, 1.00F, alpha * 0.68F);
                triCount += emitDashedLine(bb, zcx, zcy, ax, ay, 0.50F, 3.0F, 2.8F, 0.86F, 0.92F, 0.98F, alpha * 0.52F);

                float elbowX = Mth.lerp(0.65F, ax, lx);
                float dirSign = (lx >= ax) ? 1.0F : -1.0F;
                float shelfEnd = lx + dirSign * 17.0F;
                triCount += emitLine(bb, ax, ay, elbowX, ly + 4.0F, lineW, 0.94F, 0.98F, 1.00F, alpha * bright * 0.84F);
                triCount += emitLine(bb, elbowX, ly + 4.0F, shelfEnd, ly + 4.0F, lineW, 0.94F, 0.98F, 1.00F, alpha * bright * 0.88F);
                triCount += emitHollowDiamond(bb, ax, ay, zn.isPrimaryFocus ? 3.0F : 2.2F, 0.65F, 0.98F, 0.99F, 1.00F, alpha * bright);
            }
        }

        // 1D. 聚焦态单线溯源
        if (hasFocus && focusBlend > 0.04F) {
            float srcX = 0.0F;
            float srcY = 0.0F;
            float srcWave = 0.0F;
            boolean srcOk = false;
            if (inspector.effectiveFocusKind() == TerminusBlueprintInspector.FocusKind.CUT) {
                TerminusBlueprintInspector.CutScreenNode fn = inspector.findCutNodeById(inspector.effectiveFocusEntityId());
                if (fn != null) {
                    srcX = fn.anchorGuiX - shakeX;
                    srcY = fn.anchorGuiY - shakeY;
                    srcWave = fn.waveAlpha;
                    srcOk = true;
                }
            } else if (inspector.effectiveFocusKind() == TerminusBlueprintInspector.FocusKind.VORTEX) {
                TerminusBlueprintInspector.VortexScreenNode fn = inspector.findVortexNodeById(inspector.effectiveFocusEntityId());
                if (fn != null) {
                    srcX = fn.anchorGuiX - shakeX;
                    srcY = fn.anchorGuiY - shakeY;
                    srcWave = fn.waveAlpha;
                    srcOk = true;
                }
            } else if (inspector.effectiveFocusKind() == TerminusBlueprintInspector.FocusKind.TIME_WINDOW) {
                TerminusBlueprintInspector.TimeWindowScreenNode fn = inspector.findTimeWindowNodeById(inspector.effectiveFocusEntityId());
                if (fn != null) {
                    srcX = fn.anchorGuiX - shakeX;
                    srcY = fn.anchorGuiY - shakeY;
                    srcWave = fn.waveAlpha;
                    srcOk = true;
                }
            } else if (inspector.effectiveFocusKind() == TerminusBlueprintInspector.FocusKind.VOID_ZONE) {
                if (zn.active && zn.entityId == inspector.effectiveFocusEntityId()) {
                    srcX = zn.anchorGuiX - shakeX;
                    srcY = zn.anchorGuiY - shakeY;
                    srcWave = zn.waveAlpha;
                    srcOk = true;
                }
            }

            if (srcOk && srcWave > 0.10F) {
                int coreN = shards.coreCount();
                int drawnLines = 0;
                for (int i = 0; i < coreN && drawnLines < 2; i++) {
                    TerminusShardField.Shard s = shards.shardAt(i);
                    if (!s.active || s.role != TerminusShardField.CoreRole.SE || s.shardAlpha <= 0.05F) {
                        continue;
                    }
                    if (!inspector.isSeLawHighlighted(s.lawType)) {
                        continue;
                    }
                    float dstX = s.curX;
                    float dstY = s.curY;
                    float dx = srcX - dstX;
                    float dy = srcY - dstY;
                    float len = Math.max(1.0F, Mth.sqrt(dx * dx + dy * dy));
                    float trim = Math.min(len * 0.42F, Math.max(s.boxW * 0.46F, 24.0F));
                    float ex = dstX + (dx / len) * trim;
                    float ey = dstY + (dy / len) * (s.boxH * 0.52F);

                    float lineAlpha = masterVis * focusBlend * srcWave * 0.88F;
                    triCount += emitOrthogonalTraceLine(bb, srcX, srcY, ex, ey, timeSec + drawnLines * 0.35F, lineAlpha);
                    drawnLines++;
                }
            }
        }

        MeshData rendered = bb.build();
        if (rendered != null) {
            if (triCount > 0) {
                TerminusGuiColorPass.drawMesh(ctx, rendered, shakeX, shakeY, false);
            } else {
                rendered.close();
            }
        }
    }

    /** 阶段 2（GuiGraphicsExtractor）：绘制随扫描波逐点显影的无框瓷白工程编号与聚焦 2 行溯源微注。 */
    public void renderTextOverlays(
            GuiGraphicsExtractor graphics,
            Font font,
            TerminusCausalField causal,
            TerminusShardField shards,
            TerminusStickyTooltipController.FrameInteraction inter,
            float shakeX,
            float shakeY
    ) {
        TerminusBlueprintInspector inspector = TerminusBlueprintInspector.INSTANCE;
        float bpMix = inspector.blueprintVisualMix();
        float bpScan = inspector.blueprintScanEdge();
        float masterVis = inspector.fieldVisAlpha();
        if (bpMix <= 0.015F || masterVis <= 0.015F) {
            return;
        }

        int guiW = Math.max(2, graphics.guiWidth());
        int guiH = Math.max(2, graphics.guiHeight());
        float focusBlend = inspector.focusBlend();
        boolean hasFocus = inspector.hasActiveFocus();
        TerminusResonanceField resField = TerminusResonanceField.INSTANCE;

        // 2A. 刀身×刀鞘分离极轻标注
        TerminusTooltipBladeRenderer.DisassemblyAnchor bladeAnchor = TerminusTooltipBladeRenderer.lastDisassemblyAnchor();
        if (bladeAnchor.valid && bladeAnchor.separationMix > 0.35F && focusBlend < 0.80F) {
            String tag = Component.translatable("item.annihilationbladeex.terminus.bp.sheath_sep").getString();
            float outDx = bladeAnchor.sheathMidGuiX - bladeAnchor.bladeMidGuiX;
            float outDy = bladeAnchor.sheathMidGuiY - bladeAnchor.bladeMidGuiY;
            float outLen = Math.max(1.0F, Mth.sqrt(outDx * outDx + outDy * outDy));
            float tw = font.width(tag) * 0.66F;
            float tx = Mth.clamp(bladeAnchor.sheathMidGuiX - shakeX + (outDx / outLen) * 14.0F - tw * 0.35F, 16.0F, Math.max(16.0F, guiW - tw - 16.0F));
            float ty = Mth.clamp(bladeAnchor.sheathMidGuiY - shakeY + (outDy / outLen) * 12.0F + 2.0F, 14.0F, Math.max(14.0F, guiH - 16.0F));
            float uTag = Mth.clamp((tx + shakeX + tw * 0.5F) / (float) guiW, 0.0F, 1.0F);
            float bladeWave = TerminusTooltipProjection.evalBlueprintWave(uTag, bpMix, bpScan);
            float tagA = masterVis * bladeWave * bladeAnchor.separationMix * (1.0F - focusBlend * 0.82F) * 0.78F;
            if (tagA > 0.04F) {
                graphics.fill(Math.round(tx - 3), Math.round(ty - 1), Math.round(tx + tw + 3), Math.round(ty + 7.5F),
                        withAlpha(0xFF04070D, tagA * 0.70F));
                drawScaledText(graphics, font, tag, tx, ty, 0.66F, withAlpha(COLOR_BP_SILVER, tagA));
                if (resField.isAllSixLawsResonated()) {
                    String harm = Component.translatable("item.annihilationbladeex.terminus.bp.harmonic_stamp").getString();
                    float hw = font.width(harm) * 0.64F;
                    float hy = ty + 8.5F;
                    graphics.fill(Math.round(tx - 3), Math.round(hy - 1), Math.round(tx + hw + 3), Math.round(hy + 7.0F),
                            withAlpha(0xFF04070D, tagA * 0.72F));
                    drawScaledText(graphics, font, harm, tx, hy, 0.64F, withAlpha(COLOR_BP_PORCELAIN, tagA * 0.94F));
                }
            }
        }

        // 2B. 断口编号微标
        int cutN = inspector.activeCutNodeCount();
        for (int i = 0; i < cutN; i++) {
            TerminusBlueprintInspector.CutScreenNode cn = inspector.cutNodeAt(i);
            if (!cn.active || cn.waveAlpha <= 0.05F) {
                continue;
            }
            float nodeDim = hasFocus ? (cn.isLinkedHighlight ? 1.0F : Mth.lerp(focusBlend, 1.0F, 0.24F)) : 1.0F;
            float alpha = masterVis * cn.weight * cn.waveAlpha * nodeDim;
            if (alpha <= 0.04F) {
                continue;
            }
            String code = formatCutCode(cn.displayIndex);
            if (cn.bendStrength > 0.12F) {
                float deg = Math.abs(cn.bendAngleRad * Mth.RAD_TO_DEG);
                code = code + String.format(Locale.ROOT, " · %.0f°", deg);
            }
            float lx = cn.labelGuiX - shakeX;
            float ly = cn.labelGuiY - shakeY;
            float dirSign = (cn.labelGuiX >= cn.anchorGuiX) ? 1.0F : -1.0F;
            float scale = cn.isPrimaryFocus ? 0.78F : 0.70F;
            float tw = font.width(code) * scale;
            float drawX = Mth.clamp(dirSign > 0.0F ? (lx - 4.0F) : (lx - tw + 4.0F), 6.0F, Math.max(6.0F, guiW - tw - 6.0F));
            int col = cn.isPrimaryFocus ? COLOR_BP_PORCELAIN : (cn.isLinkedHighlight ? COLOR_BP_PORCELAIN : COLOR_BP_SILVER);
            graphics.fill(Math.round(drawX - 2.5F), Math.round(ly - 4.8F), Math.round(drawX + tw + 2.5F), Math.round(ly + 3.2F),
                    withAlpha(0xFF03060B, alpha * (cn.isPrimaryFocus ? 0.78F : 0.66F)));
            drawScaledText(graphics, font, code, drawX, ly - 3.5F, scale, withAlpha(col, alpha * (cn.isPrimaryFocus ? 0.98F : 0.86F)));
        }

        // 2C. 涡眼编号微标
        int vortexN = inspector.activeVortexNodeCount();
        for (int i = 0; i < vortexN; i++) {
            TerminusBlueprintInspector.VortexScreenNode vn = inspector.vortexNodeAt(i);
            if (!vn.active || vn.waveAlpha <= 0.05F) {
                continue;
            }
            float nodeDim = hasFocus ? (vn.isLinkedHighlight ? 1.0F : Mth.lerp(focusBlend, 1.0F, 0.24F)) : 1.0F;
            float alpha = masterVis * vn.weight * vn.waveAlpha * nodeDim;
            if (alpha <= 0.04F) {
                continue;
            }
            String code = formatVortexCode(vn.displayIndex);
            float lx = vn.labelGuiX - shakeX;
            float ly = vn.labelGuiY - shakeY;
            float dirSign = (vn.labelGuiX >= vn.anchorGuiX) ? 1.0F : -1.0F;
            float scale = vn.isPrimaryFocus ? 0.78F : 0.70F;
            float tw = font.width(code) * scale;
            float drawX = Mth.clamp(dirSign > 0.0F ? (lx - 4.0F) : (lx - tw + 4.0F), 6.0F, Math.max(6.0F, guiW - tw - 6.0F));
            int col = vn.isPrimaryFocus ? COLOR_BP_PORCELAIN : (vn.isLinkedHighlight ? COLOR_BP_PORCELAIN : COLOR_BP_SILVER);
            graphics.fill(Math.round(drawX - 2.5F), Math.round(ly - 4.8F), Math.round(drawX + tw + 2.5F), Math.round(ly + 3.2F),
                    withAlpha(0xFF03060B, alpha * (vn.isPrimaryFocus ? 0.78F : 0.66F)));
            drawScaledText(graphics, font, code, drawX, ly - 3.5F, scale, withAlpha(col, alpha * (vn.isPrimaryFocus ? 0.98F : 0.86F)));
        }

        // 2C-2. 局部过去时窗编号微标
        int winN = inspector.activeTimeWindowNodeCount();
        for (int i = 0; i < winN; i++) {
            TerminusBlueprintInspector.TimeWindowScreenNode wn = inspector.timeWindowNodeAt(i);
            if (!wn.active || wn.waveAlpha <= 0.05F) {
                continue;
            }
            float nodeDim = hasFocus ? (wn.isLinkedHighlight ? 1.0F : Mth.lerp(focusBlend, 1.0F, 0.24F)) : 1.0F;
            float alpha = masterVis * wn.weight * wn.waveAlpha * nodeDim;
            if (alpha <= 0.04F) {
                continue;
            }
            String code = formatTimeWindowCode(wn.displayIndex)
                    + String.format(Locale.ROOT, " · -%.1fs", wn.capturedDeltaSec);
            float lx = wn.labelGuiX - shakeX;
            float ly = wn.labelGuiY - shakeY;
            float dirSign = (wn.labelGuiX >= wn.anchorGuiX) ? 1.0F : -1.0F;
            float scale = wn.isPrimaryFocus ? 0.78F : 0.70F;
            float tw = font.width(code) * scale;
            float drawX = Mth.clamp(dirSign > 0.0F ? (lx - 4.0F) : (lx - tw + 4.0F), 6.0F, Math.max(6.0F, guiW - tw - 6.0F));
            int col = wn.isPrimaryFocus ? COLOR_BP_PORCELAIN : COLOR_BP_SILVER;
            graphics.fill(Math.round(drawX - 2.5F), Math.round(ly - 4.8F), Math.round(drawX + tw + 2.5F), Math.round(ly + 3.2F),
                    withAlpha(0xFF03060B, alpha * (wn.isPrimaryFocus ? 0.80F : 0.68F)));
            drawScaledText(graphics, font, code, drawX, ly - 3.5F, scale, withAlpha(col, alpha * (wn.isPrimaryFocus ? 0.98F : 0.88F)));
        }

        // 2C-3. 虚无权域局部球壳编号微标
        TerminusBlueprintInspector.VoidZoneScreenNode zn = inspector.voidZoneNode();
        if (zn.active && zn.waveAlpha > 0.05F) {
            float nodeDim = hasFocus ? (zn.isLinkedHighlight ? 1.0F : Mth.lerp(focusBlend, 1.0F, 0.24F)) : 1.0F;
            float alpha = masterVis * zn.weight * zn.waveAlpha * nodeDim;
            if (alpha > 0.04F) {
                String code = formatVoidZoneCode(zn.displayIndex);
                float lx = zn.labelGuiX - shakeX;
                float ly = zn.labelGuiY - shakeY;
                float dirSign = (zn.labelGuiX >= zn.anchorGuiX) ? 1.0F : -1.0F;
                float scale = zn.isPrimaryFocus ? 0.78F : 0.70F;
                float tw = font.width(code) * scale;
                float drawX = Mth.clamp(dirSign > 0.0F ? (lx - 4.0F) : (lx - tw + 4.0F), 6.0F, Math.max(6.0F, guiW - tw - 6.0F));
                int col = zn.isPrimaryFocus ? COLOR_BP_PORCELAIN : COLOR_BP_SILVER;
                graphics.fill(Math.round(drawX - 2.5F), Math.round(ly - 4.8F), Math.round(drawX + tw + 2.5F), Math.round(ly + 3.2F),
                        withAlpha(0xFF03060B, alpha * (zn.isPrimaryFocus ? 0.80F : 0.68F)));
                drawScaledText(graphics, font, code, drawX, ly - 3.5F, scale, withAlpha(col, alpha * (zn.isPrimaryFocus ? 0.98F : 0.88F)));
            }
        }

        // 2C-4. SA 拓扑分区悬浮期轻标板块编号
        TerminusResonanceField.SpatialPartition part = resField.partition();
        if (part.active && part.plateSplitMix > 0.14F && !hasFocus) {
            float bhCx = inspector.bhGuiCx() - shakeX;
            float bhCy = inspector.bhGuiCy() - shakeY;
            float cR = inspector.clusterRadius();
            for (int sIdx = 0; sIdx < 4; sIdx++) {
                String tag = SA_SECTOR_NAMES[sIdx];
                float tw = font.width(tag) * 0.64F;
                float sx = Mth.clamp(bhCx + SA_SECTOR_DIRS[sIdx][0] * cR * 0.96F, tw * 0.5F + 8.0F, Math.max(tw * 0.5F + 8.0F, guiW - tw * 0.5F - 8.0F));
                float sy = Mth.clamp(bhCy - SA_SECTOR_DIRS[sIdx][1] * cR * 0.96F, 10.0F, Math.max(10.0F, guiH - 10.0F));
                float uSec = Mth.clamp((sx + shakeX) / (float) guiW, 0.0F, 1.0F);
                float sWave = TerminusTooltipProjection.evalBlueprintWave(uSec, bpMix, bpScan);
                float sA = masterVis * part.plateSplitMix * sWave * 0.72F;
                if (sA <= 0.05F) {
                    continue;
                }
                graphics.fill(Math.round(sx - tw * 0.5F - 2.0F), Math.round(sy - 4.0F),
                        Math.round(sx + tw * 0.5F + 2.0F), Math.round(sy + 3.5F),
                        withAlpha(0xFF03060B, sA * 0.68F));
                drawScaledText(graphics, font, tag, sx - tw * 0.5F, sy - 3.0F, 0.64F, withAlpha(COLOR_BP_SILVER, sA));
            }
        }

        // 2D. 聚焦态无框 2 行溯源微注
        if (hasFocus && focusBlend > 0.08F) {
            this.renderFocusedCalloutNote(graphics, font, causal, shards, inspector, guiW, guiH, shakeX, shakeY, masterVis * focusBlend);
        }
    }

    private void renderFocusedCalloutNote(
            GuiGraphicsExtractor graphics,
            Font font,
            TerminusCausalField causal,
            TerminusShardField shards,
            TerminusBlueprintInspector inspector,
            int guiW,
            int guiH,
            float shakeX,
            float shakeY,
            float alpha
    ) {
        if (alpha <= 0.04F) {
            return;
        }
        String line1;
        String line2;
        float baseX;
        float baseY;
        float waveAlpha;

        if (inspector.effectiveFocusKind() == TerminusBlueprintInspector.FocusKind.CUT) {
            TerminusBlueprintInspector.CutScreenNode cn = inspector.findCutNodeById(inspector.effectiveFocusEntityId());
            if (cn == null) {
                return;
            }
            waveAlpha = cn.waveAlpha;
            baseX = cn.labelGuiX - shakeX;
            baseY = cn.labelGuiY - shakeY;

            String cutCode = formatCutCode(cn.displayIndex);
            String lawName = Component.translatable("item.annihilationbladeex.terminus.bp.law_dankong").getString();
            if (cn.bendStrength > 0.12F) {
                float deg = Math.abs(cn.bendAngleRad * Mth.RAD_TO_DEG);
                line1 = Component.translatable("item.annihilationbladeex.terminus.bp.cut_header_bent",
                        cutCode, lawName, cn.sequenceOrder, String.format(Locale.ROOT, "%.1f", deg)).getString();
            } else {
                line1 = Component.translatable("item.annihilationbladeex.terminus.bp.cut_header",
                        cutCode, lawName, cn.sequenceOrder).getString();
            }

            TerminusCausalField.RiftVortex defl = cn.deflectedByVortexId != 0 ? causal.findVortexById(cn.deflectedByVortexId) : null;
            TerminusCausalField.RiftVortex cap = cn.capturedByVortexId != 0 ? causal.findVortexById(cn.capturedByVortexId) : null;
            if (defl != null && cap != null) {
                line2 = Component.translatable("item.annihilationbladeex.terminus.bp.cut_both",
                        formatVortexCode(Math.max(1, defl.displayIndex)), formatVortexCode(Math.max(1, cap.displayIndex))).getString();
            } else if (defl != null) {
                line2 = Component.translatable("item.annihilationbladeex.terminus.bp.cut_deflected",
                        formatVortexCode(Math.max(1, defl.displayIndex))).getString();
            } else if (cap != null) {
                line2 = Component.translatable("item.annihilationbladeex.terminus.bp.cut_captured",
                        formatVortexCode(Math.max(1, cap.displayIndex))).getString();
            } else {
                line2 = Component.translatable("item.annihilationbladeex.terminus.bp.cut_standalone").getString();
            }
        } else if (inspector.effectiveFocusKind() == TerminusBlueprintInspector.FocusKind.VORTEX) {
            TerminusBlueprintInspector.VortexScreenNode vn = inspector.findVortexNodeById(inspector.effectiveFocusEntityId());
            if (vn == null) {
                return;
            }
            waveAlpha = vn.waveAlpha;
            baseX = vn.labelGuiX - shakeX;
            baseY = vn.labelGuiY - shakeY;

            String vortexCode = formatVortexCode(vn.displayIndex);
            String lawName = Component.translatable("item.annihilationbladeex.terminus.bp.law_world_rift").getString();
            line1 = Component.translatable("item.annihilationbladeex.terminus.bp.vortex_header",
                    vortexCode, lawName, vn.sequenceOrder).getString();

            TerminusCausalField.CutScar anch = vn.anchoredCutId != 0 ? causal.findCutById(vn.anchoredCutId) : null;
            TerminusCausalField.CutScar sliced = vn.slicedByCutId != 0 ? causal.findCutById(vn.slicedByCutId) : null;
            if (anch != null && sliced != null) {
                line2 = Component.translatable("item.annihilationbladeex.terminus.bp.vortex_both",
                        formatCutCode(Math.max(1, anch.displayIndex)), formatCutCode(Math.max(1, sliced.displayIndex))).getString();
            } else if (anch != null) {
                line2 = Component.translatable("item.annihilationbladeex.terminus.bp.vortex_anchored",
                        formatCutCode(Math.max(1, anch.displayIndex))).getString();
            } else if (sliced != null) {
                line2 = Component.translatable("item.annihilationbladeex.terminus.bp.vortex_deflecting",
                        formatCutCode(Math.max(1, sliced.displayIndex))).getString();
            } else {
                line2 = Component.translatable("item.annihilationbladeex.terminus.bp.vortex_standalone").getString();
            }
        } else if (inspector.effectiveFocusKind() == TerminusBlueprintInspector.FocusKind.TIME_WINDOW) {
            TerminusBlueprintInspector.TimeWindowScreenNode wn = inspector.findTimeWindowNodeById(inspector.effectiveFocusEntityId());
            if (wn == null) {
                return;
            }
            waveAlpha = wn.waveAlpha;
            baseX = wn.labelGuiX - shakeX;
            baseY = wn.labelGuiY - shakeY;

            String winCode = formatTimeWindowCode(wn.displayIndex);
            String lawName = Component.translatable("item.annihilationbladeex.terminus.bp.law_causality").getString();
            line1 = Component.translatable("item.annihilationbladeex.terminus.bp.win_header",
                    winCode, lawName, wn.sequenceOrder, String.format(Locale.ROOT, "%.1f", wn.capturedDeltaSec)).getString();
            TerminusResonanceField.PhantomVolley volley = TerminusResonanceField.INSTANCE.phantomVolley();
            boolean winUsedAsPortal = wn.phantomVolleyCount > 0
                    || (volley.active && volley.emergedFromTimeWindow && volley.primarySourceWindowId == wn.entityId);
            if (winUsedAsPortal) {
                line2 = Component.translatable("item.annihilationbladeex.terminus.bp.win_portal",
                        Component.translatable("item.annihilationbladeex.terminus.bp.law_phantom").getString()).getString();
            } else {
                line2 = Component.translatable("item.annihilationbladeex.terminus.bp.win_standalone").getString();
            }
        } else if (inspector.effectiveFocusKind() == TerminusBlueprintInspector.FocusKind.VOID_ZONE) {
            TerminusBlueprintInspector.VoidZoneScreenNode zn = inspector.voidZoneNode();
            if (!zn.active || zn.entityId != inspector.effectiveFocusEntityId()) {
                return;
            }
            waveAlpha = zn.waveAlpha;
            baseX = zn.labelGuiX - shakeX;
            baseY = zn.labelGuiY - shakeY;

            String zoneCode = formatVoidZoneCode(zn.displayIndex);
            String lawName = Component.translatable("item.annihilationbladeex.terminus.bp.law_void").getString();
            line1 = Component.translatable("item.annihilationbladeex.terminus.bp.zone_header",
                    zoneCode, lawName, zn.sequenceOrder).getString();
            line2 = Component.translatable("item.annihilationbladeex.terminus.bp.zone_desc").getString();
        } else {
            return;
        }

        float effA = alpha * waveAlpha;
        if (effA <= 0.04F) {
            return;
        }

        float scale = 0.74F;
        float rawMaxW = Math.max(1.0F, Math.max(font.width(line1), font.width(line2)));
        float maxAllowedW = Math.max(100.0F, guiW - 28.0F);
        if (rawMaxW * scale > maxAllowedW) {
            scale = Mth.clamp(maxAllowedW / rawMaxW, 0.56F, 0.74F);
        }
        float blockW = rawMaxW * scale;
        float bhCx = inspector.bhGuiCx() - shakeX;
        float bhCy = inspector.bhGuiCy() - shakeY;

        float blockH = 20.5F;
        float bestCost = Float.MAX_VALUE;
        float x = Mth.clamp(baseX + 26.0F, 14.0F, Math.max(14.0F, guiW - blockW - 14.0F));
        float y = Mth.clamp(baseY + 14.0F, 12.0F, Math.max(12.0F, guiH - 28.0F));
        float sideX = baseX >= bhCx ? (baseX + 26.0F) : (baseX - blockW - 22.0F);
        float marginX = baseX < bhCx ? 16.0F : Math.max(16.0F, guiW - blockW - 16.0F);
        this.tmpCandX[0] = sideX;   this.tmpCandY[0] = baseY < bhCy ? (baseY - 28.0F) : (baseY + 16.0F);
        this.tmpCandX[1] = sideX;   this.tmpCandY[1] = baseY < bhCy ? (baseY + 18.0F) : (baseY - 30.0F);
        this.tmpCandX[2] = marginX; this.tmpCandY[2] = baseY < bhCy ? (baseY - 12.0F) : Math.min(guiH - 30.0F, baseY + 26.0F);
        this.tmpCandX[3] = marginX; this.tmpCandY[3] = guiH - 34.0F;
        int coreN = shards.coreCount();
        for (int c = 0; c < 4; c++) {
            float cx0 = Mth.clamp(this.tmpCandX[c], 14.0F, Math.max(14.0F, guiW - blockW - 14.0F));
            float cy0 = Mth.clamp(this.tmpCandY[c], 14.0F, Math.max(14.0F, guiH - 28.0F));
            float midX = cx0 + blockW * 0.5F;
            float midY = cy0 + blockH * 0.5F;
            float cost = c * 0.35F;
            if (Math.abs(midX - baseX) < blockW * 0.5F + 18.0F && Math.abs(midY - baseY) < blockH * 0.5F + 11.0F) {
                cost += 16.0F;
            }
            float dBh = Mth.sqrt((midX - bhCx) * (midX - bhCx) + (midY - bhCy) * (midY - bhCy));
            if (dBh < inspector.clusterRadius() * 0.72F) {
                cost += 12.0F;
            }
            for (int i = 0; i < coreN; i++) {
                TerminusShardField.Shard s = shards.shardAt(i);
                if (!s.active || s.shardAlpha < 0.08F) {
                    continue;
                }
                float ox = (blockW * 0.5F + s.boxW * 0.5F + 8.0F) - Math.abs(midX - s.curX);
                float oy = (blockH * 0.5F + s.boxH * 0.5F + 6.0F) - Math.abs(midY - s.curY);
                if (ox > 0.0F && oy > 0.0F) {
                    boolean important = (s.role == TerminusShardField.CoreRole.TITLE)
                            || (s.role == TerminusShardField.CoreRole.SE && inspector.isSeLawHighlighted(s.lawType));
                    cost += important ? 28.0F : 7.0F;
                }
            }
            if (cost < bestCost) {
                bestCost = cost;
                x = cx0;
                y = cy0;
            }
        }

        int barX = Math.round(x - 4.0F);
        int barY0 = Math.round(y - 2.0F);
        int barY1 = Math.round(y + 18.5F);
        graphics.fill(barX, barY0, Math.round(x + blockW + 4.0F), barY1, withAlpha(0xFF03060B, effA * 0.72F));
        graphics.fill(barX, barY0, barX + 1, barY1, withAlpha(COLOR_BP_PORCELAIN, effA * 0.94F));

        drawScaledText(graphics, font, line1, x, y, scale, withAlpha(COLOR_BP_PORCELAIN, effA * 0.98F));
        drawScaledText(graphics, font, line2, x, y + 9.5F, scale * 0.96F, withAlpha(COLOR_BP_SILVER, effA * 0.90F));
    }

    private int emitBendAngleArc(
            BufferBuilder bb,
            TerminusCausalField.CutScar cut,
            TerminusBlueprintInspector inspector,
            float shakeX,
            float shakeY,
            float alpha
    ) {
        if (alpha <= 0.03F || Math.abs(cut.bendAngleRad) < 0.04F) {
            return 0;
        }
        cut.evalPoint(cut.bendT, this.tmpP0);
        cut.evalTangent(cut.bendT, this.tmpTan);
        TerminusTooltipProjection.normToGui(this.tmpP0[0], this.tmpP0[1], inspector.bhGuiCx(), inspector.bhGuiCy(), inspector.clusterRadius(), this.tmpP1);
        float cx = this.tmpP1[0] - shakeX;
        float cy = this.tmpP1[1] - shakeY;

        float origAng = (float) Math.atan2(-cut.dirY, cut.dirX);
        float bentAng = origAng - cut.bendAngleRad;
        float rad = 22.0F;
        int segs = 12;
        int tris = 0;

        tris += emitDashedLine(bb, cx, cy, cx + Mth.cos(origAng) * (rad + 14.0F), cy + Mth.sin(origAng) * (rad + 14.0F),
                0.58F, 2.8F, 2.2F, 0.84F, 0.90F, 0.98F, alpha * 0.78F);
        tris += emitLine(bb, cx, cy, cx + Mth.cos(bentAng) * (rad + 8.0F), cy + Mth.sin(bentAng) * (rad + 8.0F),
                0.68F, 0.96F, 0.99F, 1.00F, alpha * 0.86F);

        float prevX = cx + Mth.cos(origAng) * rad;
        float prevY = cy + Mth.sin(origAng) * rad;
        for (int s = 1; s <= segs; s++) {
            float u = (float) s / (float) segs;
            float a = Mth.lerp(u, origAng, bentAng);
            float nx = cx + Mth.cos(a) * rad;
            float ny = cy + Mth.sin(a) * rad;
            tris += emitLine(bb, prevX, prevY, nx, ny, 0.82F, 0.98F, 0.99F, 1.00F, alpha * 0.94F);
            prevX = nx;
            prevY = ny;
        }
        return tris;
    }

    private static int emitOrthogonalTraceLine(
            BufferBuilder bb,
            float x0, float y0,
            float x1, float y1,
            float timeSec,
            float alpha
    ) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float absX = Math.abs(dx);
        float absY = Math.abs(dy);
        float diag = Math.min(absX, absY) * 0.48F;
        float mx = x0 + Math.copySign(diag, dx);
        float my = y0 + Math.copySign(diag, dy);

        int tris = 0;
        tris += emitLine(bb, x0, y0, mx, my, 0.72F, 0.94F, 0.98F, 1.00F, alpha * 0.85F);
        tris += emitLine(bb, mx, my, x1, y1, 0.72F, 0.94F, 0.98F, 1.00F, alpha * 0.85F);
        tris += emitHollowDiamond(bb, x1, y1, 2.6F, 0.65F, 0.98F, 0.99F, 1.00F, alpha);

        float phase = (timeSec * 0.72F) % 1.0F;
        float l1 = Mth.sqrt((mx - x0) * (mx - x0) + (my - y0) * (my - y0));
        float l2 = Mth.sqrt((x1 - mx) * (x1 - mx) + (y1 - my) * (y1 - my));
        float total = Math.max(1.0F, l1 + l2);
        float d = phase * total;
        float bx;
        float by;
        if (d <= l1 && l1 > 0.5F) {
            float u = d / l1;
            bx = Mth.lerp(u, x0, mx);
            by = Mth.lerp(u, y0, my);
        } else {
            float u = Mth.clamp((d - l1) / Math.max(0.5F, l2), 0.0F, 1.0F);
            bx = Mth.lerp(u, mx, x1);
            by = Mth.lerp(u, my, y1);
        }
        float beadEnv = Mth.sin(phase * (float) Math.PI);
        tris += emitHollowDiamond(bb, bx, by, 1.9F, 0.95F, 1.00F, 1.00F, 1.00F, alpha * beadEnv);
        return tris;
    }

    private static int emitDashedLine(
            BufferBuilder bb,
            float x0, float y0,
            float x1, float y1,
            float thickness,
            float dashLen,
            float gapLen,
            float r, float g, float b, float a
    ) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 1.0F) {
            return 0;
        }
        float ux = dx / len;
        float uy = dy / len;
        float step = Math.max(1.5F, dashLen + gapLen);
        int tris = 0;
        for (float d = 0.0F; d < len; d += step) {
            float dEnd = Math.min(len, d + dashLen);
            if (dEnd - d > 0.5F) {
                tris += emitLine(bb, x0 + ux * d, y0 + uy * d, x0 + ux * dEnd, y0 + uy * dEnd, thickness, r, g, b, a);
            }
        }
        return tris;
    }

    private static int emitHollowDiamond(
            BufferBuilder bb,
            float cx, float cy,
            float rad,
            float thickness,
            float r, float g, float b, float a
    ) {
        int tris = 0;
        tris += emitLine(bb, cx, cy - rad, cx + rad, cy, thickness, r, g, b, a);
        tris += emitLine(bb, cx + rad, cy, cx, cy + rad, thickness, r, g, b, a);
        tris += emitLine(bb, cx, cy + rad, cx - rad, cy, thickness, r, g, b, a);
        tris += emitLine(bb, cx - rad, cy, cx, cy - rad, thickness, r, g, b, a);
        return tris;
    }

    private static int emitLine(
            BufferBuilder bb,
            float x0, float y0,
            float x1, float y1,
            float thickness,
            float r, float g, float b, float a
    ) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = Mth.sqrt(dx * dx + dy * dy);
        if (len < 0.25F || a <= 0.005F) {
            return 0;
        }
        float half = thickness * 0.5F;
        float nx = -dy / len * half;
        float ny = dx / len * half;
        bb.addVertex(x0 - nx, y0 - ny, 0.0F).setColor(r, g, b, a);
        bb.addVertex(x0 + nx, y0 + ny, 0.0F).setColor(r, g, b, a);
        bb.addVertex(x1 + nx, y1 + ny, 0.0F).setColor(r, g, b, a);
        bb.addVertex(x0 - nx, y0 - ny, 0.0F).setColor(r, g, b, a);
        bb.addVertex(x1 + nx, y1 + ny, 0.0F).setColor(r, g, b, a);
        bb.addVertex(x1 - nx, y1 - ny, 0.0F).setColor(r, g, b, a);
        return 2;
    }

    private static void drawScaledText(GuiGraphicsExtractor graphics, Font font, String text, float x, float y, float scale, int argb) {
        if (text == null || text.isEmpty() || ((argb >>> 24) & 0xFF) < 6) {
            return;
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale, scale);
        graphics.text(font, text, 0, 0, argb, true);
        graphics.pose().popMatrix();
    }

    public static String formatCutCode(int displayIndex) {
        return String.format(Locale.ROOT, "Δ-%02d", Math.max(1, displayIndex));
    }

    public static String formatVortexCode(int displayIndex) {
        return String.format(Locale.ROOT, "Ω-%02d", Math.max(1, displayIndex));
    }

    public static String formatTimeWindowCode(int displayIndex) {
        return String.format(Locale.ROOT, "Ψ-%02d", Math.max(1, displayIndex));
    }

    public static String formatVoidZoneCode(int displayIndex) {
        return String.format(Locale.ROOT, "Ø-%02d", Math.max(1, displayIndex));
    }

    private static int withAlpha(int argb, float alphaMul) {
        int a = Mth.clamp(Math.round(((argb >>> 24) & 0xFF) * Mth.clamp(alphaMul, 0.0F, 1.0F)), 0, 255);
        return (a << 24) | (argb & 0x00FFFFFF);
    }
}
