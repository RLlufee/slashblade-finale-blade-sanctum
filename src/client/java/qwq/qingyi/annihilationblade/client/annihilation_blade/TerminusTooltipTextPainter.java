package qwq.qingyi.annihilationblade.client.annihilation_blade;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusBlueprintInspector;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusCausalField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusCausalVfxRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusGuiColorPass;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusLiquidGlassPass;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusPoemDirector;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusResonanceField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusShardField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusStickyTooltipController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipProjection;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipShowcaseController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipShowcaseController.HitEntry;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipShowcaseController.HitKind;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipShowcaseController.LawType;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;

/**
 * 交互式黑洞碎镜 Tooltip · 碎镜 3D 全息文字、命中热区、伴生微晶开关、诗句微影、闭幕落句与降级底板绘制器
 * （MC 26.1.2 {@link GuiGraphicsExtractor} + {@link TerminusGuiColorPass} 双阶段适配版）。
 */
final class TerminusTooltipTextPainter {
    private static final int COLOR_PORCELAIN       = 0xFFF5FAFF;
    private static final int COLOR_ICE_CYAN        = 0xFF3CEBFF;
    private static final int COLOR_SILVER_ICE      = 0xFFDCEBFF;
    private static final int COLOR_LAVENDER        = 0xFFC29BFF;
    private static final int COLOR_SUBTLE_BLUE     = 0xFF9AB4D6;
    private static final int COLOR_RIFT_MAGENTA    = 0xFFF048D6;
    private static final int COLOR_CAUSAL_GOLD_SOFT = 0xFFF4E6C8;
    private static final int COLOR_CAUSAL_GOLD_BRIGHT = 0xFFFFE59E;

    private static final int COLOR_BP_WHITE        = 0xFFF5FAFF;
    private static final int COLOR_BP_SILVER       = 0xFFB8CBE8;
    private static final int COLOR_BP_MUTED        = 0xFF8C9BB2;

    private static final int COLOR_CLASSIC_BG_TOP  = 0xEC050818;
    private static final int COLOR_CLASSIC_BG_BOT  = 0xF2030510;

    private static final float[] TEXT_PROJ_TMP = new float[2];
    private static final float[] TAG_QUAD_X = new float[4];
    private static final float[] TAG_QUAD_Y = new float[4];
    private static final Matrix3x2f SHEAR_MAT_2D_TMP = new Matrix3x2f();
    private static final Matrix4f TAG_MAT_TMP = new Matrix4f();
    private static final Matrix4f TAG_SHEAR_MAT_TMP = new Matrix4f();

    private static String lastWhisperShardId = "";
    private static float hoveredWhisperDwellSec;
    private static long lastWhisperNs;

    private TerminusTooltipTextPainter() {
    }

    static void registerInteractiveShardHits(
            TerminusTooltipShowcaseController showcase,
            TerminusShardField field,
            Font font,
            boolean bp,
            boolean pinned,
            float shakeX,
            float shakeY
    ) {
        int coreN = field.coreCount();
        TerminusShardField.Shard titleShardRef = null;
        for (int layer = 0; layer < 2; layer++) {
            boolean wantFront = (layer == 1);
            for (int i = 0; i < coreN; i++) {
                TerminusShardField.Shard s = field.shardAt(i);
                if (!s.active || s.effectiveFront != wantFront) {
                    continue;
                }
                switch (s.role) {
                    case SA -> showcase.registerShard(s, HitKind.SA, s.hitId, s.primaryText,
                            s.lawType.accentRgb, null, s.effectId, s.lawType);
                    case AUTH_DMG -> showcase.registerShard(s, HitKind.TAG, s.hitId, s.primaryText,
                            0x7B54FF, null, null, LawType.NONE);
                    case STAT_KILLS, STAT_SOULS, STAT_REFINE -> showcase.registerShard(s, HitKind.STAT, s.hitId, s.badgeText,
                            0x38E8FF, null, null, LawType.NONE);
                    case SE -> showcase.registerShard(s, HitKind.SE, s.hitId, s.primaryText,
                            s.lawType.accentRgb, null, s.effectId, s.lawType);
                    case TITLE -> {
                        showcase.registerShard(s, HitKind.TAG, s.hitId, s.primaryText,
                                0x38E8FF, null, null, LawType.NONE);
                        titleShardRef = s;
                    }
                    default -> {
                    }
                }
            }
        }
        if (pinned && titleShardRef != null && titleShardRef.active
                && titleShardRef.swallowPhase == TerminusShardField.SwallowPhase.NORMAL) {
            TerminusShardField.Shard s = titleShardRef;
            float hw = s.boxW * 0.5F;
            float hh = s.boxH * 0.5F;
            String bpTxt = TerminusTooltipContentBuilder.stripLegacyColorCodes(Component.translatable(
                    bp ? "item.annihilationbladeex.terminus.tooltip.badge.void" : "item.annihilationbladeex.terminus.tooltip.badge.blueprint"
            ).getString());
            String gazeTxt = TerminusTooltipContentBuilder.stripLegacyColorCodes(Component.translatable(
                    "item.annihilationbladeex.terminus.tooltip.badge.gaze"
            ).getString());
            int bpW = Math.max(24, font.width(bpTxt) + 8);
            int gazeW = Math.max(24, font.width(gazeTxt) + 8);
            int rightLimitX = Math.round(hw + 2.0F);
            int badgeY = Math.round(-hh + 1.0F);
            int bpX = rightLimitX - bpW;
            int gazeX = bpX - gazeW - 4;

            TerminusTooltipProjection.projectSlantedMicroTagQuad(s, 4.2F, gazeX, badgeY, gazeW, shakeX, shakeY, TAG_QUAD_X, TAG_QUAD_Y);
            showcase.registerQuad(TAG_QUAD_X, TAG_QUAD_Y, HitKind.GAZE_TOGGLE, "gaze_toggle", gazeTxt,
                    bp ? 0xF5FAFF : 0x7B54FF, null, null, LawType.NONE);

            TerminusTooltipProjection.projectSlantedMicroTagQuad(s, 4.2F, bpX, badgeY, bpW, shakeX, shakeY, TAG_QUAD_X, TAG_QUAD_Y);
            showcase.registerQuad(TAG_QUAD_X, TAG_QUAD_Y, HitKind.BLUEPRINT_TOGGLE, "bp_toggle", bpTxt,
                    bp ? 0xF5FAFF : 0x38E8FF, null, null, LawType.NONE);
        }
    }

    /**
     * 在当前夹层 GL 阶段（紧跟 {@code renderShardPass} 之后、对应 Stratum 文字层之前）绘制
     * 主皇冠右上裂边伴生的「观星 / 蓝图」斜切微晶按钮底框与激光锋刃边，零 {@code flush()} 混写。
     */
    static void renderCrystalMicroTagQuads(
            EngineGuiBridge.GuiPassContext ctx,
            Font font,
            TerminusShardField field,
            TerminusStickyTooltipController.FrameInteraction inter,
            boolean bpFallback,
            float masterAlpha,
            float shakeX,
            float shakeY,
            boolean frontLayer
    ) {
        if (ctx == null || !inter.pinned()) {
            return;
        }
        TerminusShardField.Shard titleShard = null;
        int coreN = field.coreCount();
        for (int i = 0; i < coreN; i++) {
            TerminusShardField.Shard s = field.shardAt(i);
            if (s.active && s.role == TerminusShardField.CoreRole.TITLE) {
                titleShard = s;
                break;
            }
        }
        if (titleShard == null || titleShard.effectiveFront != frontLayer || titleShard.textAlpha <= 0.04F) {
            return;
        }
        float bpDim = TerminusBlueprintInspector.INSTANCE.shardReadoutAlphaMul(titleShard);
        float alpha = masterAlpha * titleShard.textAlpha * bpDim;
        if (alpha <= 0.04F) {
            return;
        }

        int guiW = Math.max(2, ctx.guiWidth());
        float effBpMix = TerminusLiquidGlassPass.INSTANCE.effectiveBlueprintMix(inter.blueprintMix());
        float bpScanEdge = Mth.clamp(inter.blueprintScanEdge(), 0.0F, 1.0F);
        float resFieldVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
        boolean hasVoidZone = resFieldVis > 0.01F && TerminusResonanceField.INSTANCE.hasActiveVoidZone();
        float shardU = Mth.clamp((titleShard.curX + shakeX) / (float) guiW, 0.0F, 1.0F);
        float localBp = TerminusTooltipProjection.evalBlueprintWave(shardU, effBpMix, bpScanEdge);
        if (hasVoidZone) {
            float zoneBp = TerminusResonanceField.INSTANCE.voidZone().evalZoneWeight(
                    (titleShard.curX - field.centerX()) / Math.max(48.0F, field.clusterRadius()),
                    -(titleShard.curY - field.centerY()) / Math.max(48.0F, field.clusterRadius())
            ) * resFieldVis;
            localBp = Math.max(localBp, zoneBp);
        }
        boolean shardBp = localBp >= 0.5F || (effBpMix >= 0.99F && bpFallback);
        boolean globalBp = effBpMix >= 0.5F || (effBpMix >= 0.99F && bpFallback);

        HitEntry hovered = inter.showcase().hoveredEntry();
        float hw = titleShard.boxW * 0.5F;
        float hh = titleShard.boxH * 0.5F;
        String bpTxt = TerminusTooltipContentBuilder.stripLegacyColorCodes(Component.translatable(
                globalBp ? "item.annihilationbladeex.terminus.tooltip.badge.void" : "item.annihilationbladeex.terminus.tooltip.badge.blueprint"
        ).getString());
        String gazeTxt = TerminusTooltipContentBuilder.stripLegacyColorCodes(Component.translatable(
                "item.annihilationbladeex.terminus.tooltip.badge.gaze"
        ).getString());
        int bpW = Math.max(24, font.width(bpTxt) + 8);
        int gazeW = Math.max(24, font.width(gazeTxt) + 8);
        int rightLimitX = Math.round(hw + 2.0F);
        int badgeY = Math.round(-hh + 1.0F);
        int bpX = rightLimitX - bpW;
        int gazeX = bpX - gazeW - 4;
        boolean bpHov = hovered != null && hovered.kind() == HitKind.BLUEPRINT_TOGGLE;
        boolean gazeHov = hovered != null && hovered.kind() == HitKind.GAZE_TOGGLE;

        buildFloatingTextMatrix4f(titleShard, 4.2F, 1.0F, TAG_MAT_TMP);

        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
        emitCrystalMicroTagGeometry(bb, TAG_MAT_TMP, gazeX, badgeY, gazeW, lerpRgb(COLOR_LAVENDER, COLOR_BP_SILVER, localBp), shardBp, gazeHov, alpha);
        emitCrystalMicroTagGeometry(bb, TAG_MAT_TMP, bpX, badgeY, bpW, lerpRgb(COLOR_ICE_CYAN, COLOR_BP_WHITE, localBp), shardBp, bpHov, alpha);
        MeshData rendered = bb.build();
        if (rendered != null) {
            TerminusGuiColorPass.drawMesh(ctx, rendered, shakeX, shakeY, false);
        }
    }

    /** 渲染属于指定深度夹层（BACK / FRONT）的碎镜内部全息悬浮文字与 3D 刀体图标。 */
    static void renderShardLayerContent(
            GuiGraphicsExtractor graphics,
            Font font,
            ItemStack stack,
            TerminusShardField field,
            TerminusStickyTooltipController.FrameInteraction inter,
            boolean bpFallback,
            float masterAlpha,
            float shakeX,
            boolean frontLayer
    ) {
        HitEntry hovered = inter.pinned() ? inter.showcase().hoveredEntry() : null;
        int loreStart = field.coreCount();
        int loreEnd = loreStart + field.loreCount();
        int coreN = field.coreCount();
        int guiW = Math.max(2, graphics.guiWidth());
        float effBpMix = TerminusLiquidGlassPass.INSTANCE.effectiveBlueprintMix(inter.blueprintMix());
        float bpScanEdge = Mth.clamp(inter.blueprintScanEdge(), 0.0F, 1.0F);
        TerminusBlueprintInspector bpInspector = TerminusBlueprintInspector.INSTANCE;
        float resFieldVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
        boolean hasVoidZone = resFieldVis > 0.01F && TerminusResonanceField.INSTANCE.hasActiveVoidZone();
        TerminusResonanceField.VoidZone voidZone = TerminusResonanceField.INSTANCE.voidZone();
        float bhCx = field.centerX();
        float bhCy = field.centerY();
        float clusterR = Math.max(48.0F, field.clusterRadius());

        for (int dragPass = 0; dragPass < 2; dragPass++) {
            boolean wantDragged = (dragPass == 1);

            TerminusPoemDirector poemDir = TerminusPoemDirector.INSTANCE;
            for (int i = loreStart; i < loreEnd; i++) {
                TerminusShardField.Shard s = field.shardAt(i);
                if (!s.active || s.effectiveFront != frontLayer || s.dragged != wantDragged || s.textAlpha <= 0.04F) {
                    continue;
                }
                float readFocus = Math.max(s.focusWeight, s.poemArcWeight);
                float bpDim = bpInspector.shardReadoutAlphaMul(s);
                float textAlpha = masterAlpha * s.textAlpha * bpDim * Mth.lerp(readFocus, 0.78F, 1.0F);
                if (textAlpha <= 0.04F) {
                    continue;
                }
                float shardU = Mth.clamp((s.curX + shakeX) / (float) guiW, 0.0F, 1.0F);
                float localBp = TerminusTooltipProjection.evalBlueprintWave(shardU, effBpMix, bpScanEdge);
                if (hasVoidZone) {
                    float zoneBp = voidZone.evalZoneWeight((s.curX - bhCx) / clusterR, -(s.curY - bhCy) / clusterR) * resFieldVis;
                    localBp = Math.max(localBp, zoneBp);
                }
                float txtBaseScale = Mth.lerp(readFocus, 0.76F, 0.90F);
                int voidCol;
                if (s.isFinalVerse()) {
                    boolean mutated = poemDir.isFinalVerseMutated();
                    voidCol = mutated
                            ? (readFocus > 0.35F ? COLOR_PORCELAIN : COLOR_CAUSAL_GOLD_BRIGHT)
                            : (readFocus > 0.35F ? COLOR_PORCELAIN : COLOR_CAUSAL_GOLD_SOFT);
                } else {
                    voidCol = readFocus > 0.35F ? COLOR_PORCELAIN : (s.isEnchantLore ? COLOR_SILVER_ICE : COLOR_LAVENDER);
                }
                int bpCol = readFocus > 0.35F ? COLOR_BP_WHITE : COLOR_BP_SILVER;
                int baseCol = lerpRgb(voidCol, bpCol, localBp);

                String displayText = s.primaryText;
                int rawW = Math.max(1, font.width(displayText));
                float safeFitW = s.boxW * 0.96F;
                if (s.isAnyPoem()) {
                    float neededScale = safeFitW / rawW;
                    if (neededScale < txtBaseScale) {
                        txtBaseScale = Math.max(0.64F, neededScale);
                    }
                } else {
                    displayText = ellipsize(font, displayText, Math.round(s.boxW * 1.18F));
                }

                graphics.pose().pushMatrix();
                applyFloatingText3DPose(graphics, s, 3.6F, txtBaseScale);

                if (s.isFinalVerse() && poemDir.isEtchSweepActive()) {
                    float sweep = poemDir.etchSweepProgress();
                    float crossfade = (float) Math.exp(-Math.pow((sweep - 0.50F) / 0.16F, 2.0));
                    float dipAlpha = textAlpha * (1.0F - 0.42F * crossfade);
                    int voidEtch = sweep >= 0.48F ? COLOR_CAUSAL_GOLD_BRIGHT : COLOR_CAUSAL_GOLD_SOFT;
                    int etchCol = lerpRgb(voidEtch, COLOR_BP_WHITE, localBp);
                    int tw = font.width(displayText);
                    graphics.text(font, displayText, -tw / 2, -4, withAlpha(etchCol, Math.max(0.08F, dipAlpha)), true);
                } else {
                    int col = withAlpha(baseCol, textAlpha);
                    int tw = font.width(displayText);
                    graphics.text(font, displayText, -tw / 2, -4, col, true);
                }
                graphics.pose().popMatrix();
            }

            for (int i = 0; i < coreN; i++) {
                TerminusShardField.Shard s = field.shardAt(i);
                if (!s.active || s.effectiveFront != frontLayer || s.dragged != wantDragged || s.textAlpha <= 0.04F) {
                    continue;
                }
                float bpDim = bpInspector.shardReadoutAlphaMul(s);
                float alpha = masterAlpha * s.textAlpha * bpDim;
                if (alpha <= 0.04F) {
                    continue;
                }
                float shardU = Mth.clamp((s.curX + shakeX) / (float) guiW, 0.0F, 1.0F);
                float localBp = TerminusTooltipProjection.evalBlueprintWave(shardU, effBpMix, bpScanEdge);
                if (hasVoidZone) {
                    float zoneBp = voidZone.evalZoneWeight((s.curX - bhCx) / clusterR, -(s.curY - bhCy) / clusterR) * resFieldVis;
                    localBp = Math.max(localBp, zoneBp);
                }
                boolean shardBp = localBp >= 0.5F || (effBpMix >= 0.99F && bpFallback);
                boolean globalBp = effBpMix >= 0.5F || (effBpMix >= 0.99F && bpFallback);

                graphics.pose().pushMatrix();
                applyFloatingText3DPose(graphics, s, 4.2F, 1.0F);

                float hw = s.boxW * 0.5F;
                float hh = s.boxH * 0.5F;
                switch (s.role) {
                    case TITLE -> drawTitleShardContent(graphics, font, stack, s, hw, hh, inter, hovered, globalBp, shardBp, localBp, alpha);
                    case SA -> drawSaShardContent(graphics, font, s, hw, localBp, alpha);
                    case AUTH_DMG -> drawAuthDmgShardContent(graphics, font, s, hw, localBp, alpha);
                    case STAT_KILLS, STAT_SOULS, STAT_REFINE -> drawStatShardContent(graphics, font, s, hw, localBp, alpha);
                    case SE -> drawSeShardContent(graphics, font, s, hw, localBp, alpha);
                    default -> {
                    }
                }

                graphics.pose().popMatrix();
            }
        }
    }

    private static void applyFloatingText3DPose(
            GuiGraphicsExtractor graphics,
            TerminusShardField.Shard s,
            float floatLiftZ,
            float extraScale
    ) {
        s.projectLocalPoint3D(0.0F, 0.0F, floatLiftZ, TEXT_PROJ_TMP);
        graphics.pose().translate(s.curX + TEXT_PROJ_TMP[0], s.curY + TEXT_PROJ_TMP[1]);
        if (Math.abs(s.curRotRad) > 0.002F) {
            graphics.pose().rotate(s.curRotRad);
        }
        float persp = TerminusShardField.PERSPECTIVE_FOCAL_GUI
                / Math.max(90.0F, TerminusShardField.PERSPECTIVE_FOCAL_GUI - (s.liftZ + floatLiftZ));
        float foreshortenX = Mth.clamp(Mth.cos(s.tiltY * 0.80F), 0.84F, 1.0F);
        float foreshortenY = Mth.clamp(Mth.cos(s.tiltX * 0.80F), 0.84F, 1.0F);
        float sx = s.curScale * extraScale * persp * foreshortenX;
        float sy = s.curScale * extraScale * persp * foreshortenY;

        float shearXY = Mth.clamp(s.tiltX * s.tiltY * 0.35F, -0.06F, 0.06F);
        if (Math.abs(shearXY) > 0.002F) {
            SHEAR_MAT_2D_TMP.set(sx, shearXY * sy, shearXY * sx, sy, 0.0F, 0.0F);
            graphics.pose().mul(SHEAR_MAT_2D_TMP);
        } else if (Math.abs(sx - 1.0F) > 0.004F || Math.abs(sy - 1.0F) > 0.004F) {
            graphics.pose().scale(sx, sy);
        }
    }

    private static void buildFloatingTextMatrix4f(
            TerminusShardField.Shard s,
            float floatLiftZ,
            float extraScale,
            Matrix4f out
    ) {
        s.projectLocalPoint3D(0.0F, 0.0F, floatLiftZ, TEXT_PROJ_TMP);
        out.translation(s.curX + TEXT_PROJ_TMP[0], s.curY + TEXT_PROJ_TMP[1], 0.0F);
        if (Math.abs(s.curRotRad) > 0.002F) {
            out.rotateZ(s.curRotRad);
        }
        float persp = TerminusShardField.PERSPECTIVE_FOCAL_GUI
                / Math.max(90.0F, TerminusShardField.PERSPECTIVE_FOCAL_GUI - (s.liftZ + floatLiftZ));
        float foreshortenX = Mth.clamp(Mth.cos(s.tiltY * 0.80F), 0.84F, 1.0F);
        float foreshortenY = Mth.clamp(Mth.cos(s.tiltX * 0.80F), 0.84F, 1.0F);
        float sx = s.curScale * extraScale * persp * foreshortenX;
        float sy = s.curScale * extraScale * persp * foreshortenY;

        float shearXY = Mth.clamp(s.tiltX * s.tiltY * 0.35F, -0.06F, 0.06F);
        if (Math.abs(shearXY) > 0.002F) {
            TAG_SHEAR_MAT_TMP.identity();
            TAG_SHEAR_MAT_TMP.m00(sx);
            TAG_SHEAR_MAT_TMP.m11(sy);
            TAG_SHEAR_MAT_TMP.m10(shearXY * sx);
            TAG_SHEAR_MAT_TMP.m01(shearXY * sy);
            out.mul(TAG_SHEAR_MAT_TMP);
        } else if (Math.abs(sx - 1.0F) > 0.004F || Math.abs(sy - 1.0F) > 0.004F) {
            out.scale(sx, sy, 1.0F);
        }
    }

    private static void drawTitleShardContent(
            GuiGraphicsExtractor graphics, Font font, ItemStack stack, TerminusShardField.Shard s,
            float hw, float hh, TerminusStickyTooltipController.FrameInteraction inter,
            @Nullable HitEntry hovered, boolean globalBp, boolean bp, float localBp, float alpha
    ) {
        if (alpha >= 0.16F) {
            float iconT = Mth.clamp((alpha - 0.16F) / 0.78F, 0.0F, 1.0F);
            float iconScale = 1.24F * (0.68F + 0.32F * (iconT * iconT * (3.0F - 2.0F * iconT)));
            float iconParX = Mth.sin(s.tiltY) * 4.8F;
            float iconParY = -Mth.sin(s.tiltX) * 4.8F;
            graphics.pose().pushMatrix();
            graphics.pose().translate(-hw + 11.0F + iconParX, iconParY);
            if (Math.abs(s.tiltY) > 0.01F) {
                graphics.pose().rotate(s.tiltY * 0.22F);
            }
            graphics.pose().scale(iconScale, iconScale);
            try {
                graphics.item(stack, -8, -8);
            } finally {
                graphics.pose().popMatrix();
            }
        }

        int rightLimitX = Math.round(hw + 2.0F);
        int badgeY = Math.round(-hh + 1.0F);
        if (inter.pinned()) {
            String bpTxt = TerminusTooltipContentBuilder.stripLegacyColorCodes(Component.translatable(
                    globalBp ? "item.annihilationbladeex.terminus.tooltip.badge.void" : "item.annihilationbladeex.terminus.tooltip.badge.blueprint"
            ).getString());
            String gazeTxt = TerminusTooltipContentBuilder.stripLegacyColorCodes(Component.translatable(
                    "item.annihilationbladeex.terminus.tooltip.badge.gaze"
            ).getString());
            int bpW = Math.max(24, font.width(bpTxt) + 8);
            int gazeW = Math.max(24, font.width(gazeTxt) + 8);
            int bpX = rightLimitX - bpW;
            int gazeX = bpX - gazeW - 4;
            boolean bpHov = hovered != null && hovered.kind() == HitKind.BLUEPRINT_TOGGLE;
            boolean gazeHov = hovered != null && hovered.kind() == HitKind.GAZE_TOGGLE;
            drawCrystalMicroTagText(graphics, font, gazeX, badgeY, gazeW, gazeTxt, lerpRgb(COLOR_LAVENDER, COLOR_BP_SILVER, localBp), gazeHov, alpha);
            drawCrystalMicroTagText(graphics, font, bpX, badgeY, bpW, bpTxt, lerpRgb(COLOR_ICE_CYAN, COLOR_BP_WHITE, localBp), bpHov, alpha);
            rightLimitX = gazeX - 4;
        } else if (inter.stickyEnabled()) {
            int pct = Mth.clamp(Math.round(inter.pinProgress() * 100.0F), 0, 100);
            String chgTxt = pct + "%";
            int chgW = font.width(chgTxt) + 4;
            int chgX = rightLimitX - chgW;
            graphics.text(font, chgTxt, chgX, badgeY + 1, withAlpha(lerpRgb(COLOR_ICE_CYAN, COLOR_BP_WHITE, localBp), alpha * 0.90F), true);
            rightLimitX = chgX - 4;
        }

        int textStartX = Math.round(-hw + 26.0F);
        int titleMaxW = Math.max(40, rightLimitX - textStartX);
        graphics.text(font, ellipsize(font, s.primaryText, titleMaxW), textStartX, Math.round(-hh + 3.0F),
                withAlpha(lerpRgb(COLOR_PORCELAIN, COLOR_BP_WHITE, localBp), alpha), true);

        graphics.pose().pushMatrix();
        graphics.pose().translate(textStartX, Math.round(-hh + 17.0F));
        graphics.pose().scale(0.84F, 0.84F);
        String subClip = ellipsize(font, bp ? TerminusTooltipContentBuilder.titleSubtitle(true) : s.secondaryText, Math.round((s.boxW - 28.0F) / 0.84F));
        graphics.text(font, subClip, 0, 0, withAlpha(lerpRgb(COLOR_LAVENDER, COLOR_BP_MUTED, localBp), alpha * 0.92F), true);
        graphics.pose().popMatrix();
    }

    private static void drawSaShardContent(GuiGraphicsExtractor graphics, Font font, TerminusShardField.Shard s, float hw, float localBp, float alpha) {
        int lx = Math.round(-hw + 3.0F);
        int accentVoid = s.focusWeight > 0.25F ? COLOR_PORCELAIN : COLOR_ICE_CYAN;
        graphics.text(font, "SA", lx, -4, withAlpha(lerpRgb(accentVoid, COLOR_BP_WHITE, localBp), alpha), true);
        String name = ellipsize(font, s.primaryText, Math.round(s.boxW - 22.0F));
        graphics.text(font, name, lx + 17, -4, withAlpha(lerpRgb(COLOR_PORCELAIN, COLOR_BP_WHITE, localBp), alpha), true);
    }

    private static void drawAuthDmgShardContent(GuiGraphicsExtractor graphics, Font font, TerminusShardField.Shard s, float hw, float localBp, float alpha) {
        int lx = Math.round(-hw + 2.0F);
        graphics.pose().pushMatrix();
        graphics.pose().translate(lx, -9.0F);
        graphics.pose().scale(0.84F, 0.84F);
        graphics.text(font, "AUTH", 0, 0, withAlpha(lerpRgb(COLOR_LAVENDER, COLOR_BP_SILVER, localBp), alpha), true);
        String authClip = ellipsize(font, s.primaryText, Math.round((s.boxW - 26.0F) / 0.84F));
        graphics.text(font, authClip, 29, 0, withAlpha(lerpRgb(COLOR_SILVER_ICE, COLOR_BP_SILVER, localBp), alpha), true);
        graphics.pose().popMatrix();

        graphics.text(font, "DMG", lx, 2, withAlpha(lerpRgb(COLOR_ICE_CYAN, COLOR_BP_WHITE, localBp), alpha), true);
        String dmgClip = ellipsize(font, s.secondaryText, Math.round(s.boxW - 28.0F));
        graphics.text(font, dmgClip, lx + 25, 2, withAlpha(lerpRgb(COLOR_PORCELAIN, COLOR_BP_WHITE, localBp), alpha), true);
    }

    private static void drawStatShardContent(GuiGraphicsExtractor graphics, Font font, TerminusShardField.Shard s, float hw, float localBp, float alpha) {
        int lx = Math.round(-hw + 3.0F);
        int rx = Math.round(hw - 3.0F);
        int lblCol = lerpRgb(COLOR_SUBTLE_BLUE, COLOR_BP_MUTED, localBp);
        int valCol = lerpRgb(s.focusWeight > 0.25F ? COLOR_ICE_CYAN : COLOR_PORCELAIN, COLOR_BP_WHITE, localBp);
        graphics.text(font, s.badgeText, lx, -4, withAlpha(lblCol, alpha), true);
        int vw = font.width(s.primaryText);
        graphics.text(font, s.primaryText, rx - vw, -4, withAlpha(valCol, alpha), true);
    }

    private static void drawSeShardContent(GuiGraphicsExtractor graphics, Font font, TerminusShardField.Shard s, float hw, float localBp, float alpha) {
        boolean bpTraceFocus = TerminusBlueprintInspector.INSTANCE.hasActiveFocus()
                && TerminusBlueprintInspector.INSTANCE.isSeLawHighlighted(s.lawType);
        int voidAccent = s.focusWeight > 0.45F ? COLOR_PORCELAIN : (s.linkedHighlight ? COLOR_RIFT_MAGENTA : COLOR_SILVER_ICE);
        int bpAccent = (s.focusWeight > 0.25F || s.linkedHighlight || bpTraceFocus) ? COLOR_BP_WHITE : COLOR_BP_SILVER;
        int accent = lerpRgb(voidAccent, bpAccent, localBp);

        int voidBar = s.linkedHighlight ? COLOR_RIFT_MAGENTA : (s.focusWeight > 0.25F ? COLOR_ICE_CYAN : COLOR_LAVENDER);
        int barCol = lerpRgb(voidBar, COLOR_BP_WHITE, localBp);
        int lx = Math.round(-hw + 2.0F);
        int barW = bpTraceFocus ? 3 : 2;
        graphics.fill(lx, -5, lx + barW, 5, withAlpha(barCol, alpha * (bpTraceFocus ? 1.0F : 0.92F)));
        String name = ellipsize(font, s.primaryText, Math.round(s.boxW - 10.0F));
        graphics.text(font, name, lx + 6, -4, withAlpha(accent, alpha), true);
    }

    private static void emitCrystalMicroTagGeometry(
            BufferBuilder bb, Matrix4f mat, int x, int y, int w, int accent, boolean bp, boolean hovered, float alpha
    ) {
        float liftY = hovered ? -0.9F : 0.0F;
        float slant = 2.8F;
        float x0 = x + slant;
        float x1 = x + w + slant * 0.55F;
        float x2 = x + w - slant;
        float x3 = x - slant * 0.55F;
        float y0 = y - 0.5F + liftY;
        float y1 = y + 10.5F + liftY;

        int fillRgb = bp ? (hovered ? 0x1E2634 : 0x0B0E14) : (hovered ? 0x16345C : 0x09132B);
        float fa = Mth.clamp(alpha * (hovered ? 0.88F : 0.64F), 0.0F, 1.0F);
        float fr = ((fillRgb >>> 16) & 0xFF) / 255.0F;
        float fg = ((fillRgb >>> 8) & 0xFF) / 255.0F;
        float fb = (fillRgb & 0xFF) / 255.0F;

        int rimArgb = hovered ? (bp ? COLOR_BP_WHITE : COLOR_PORCELAIN) : accent;
        float ra = Mth.clamp(alpha * (hovered ? 0.98F : 0.78F), 0.0F, 1.0F);
        float rr = ((rimArgb >>> 16) & 0xFF) / 255.0F;
        float rg = ((rimArgb >>> 8) & 0xFF) / 255.0F;
        float rb = (rimArgb & 0xFF) / 255.0F;

        bb.addVertex(mat, x0, y0, 0.0F).setColor(fr, fg, fb, fa);
        bb.addVertex(mat, x1, y0, 0.0F).setColor(fr, fg, fb, fa);
        bb.addVertex(mat, x2, y1, 0.0F).setColor(fr, fg, fb, fa);
        bb.addVertex(mat, x0, y0, 0.0F).setColor(fr, fg, fb, fa);
        bb.addVertex(mat, x2, y1, 0.0F).setColor(fr, fg, fb, fa);
        bb.addVertex(mat, x3, y1, 0.0F).setColor(fr, fg, fb, fa);

        emitThinEdgeQuad(bb, mat, x0, y0, x1, y0, 0.75F, rr, rg, rb, ra * 0.85F);
        emitThinEdgeQuad(bb, mat, x1, y0, x2, y1, 0.75F, rr, rg, rb, ra * 0.95F);
        emitThinEdgeQuad(bb, mat, x2, y1, x3, y1, 0.85F, rr, rg, rb, ra);
        emitThinEdgeQuad(bb, mat, x3, y1, x0, y0, 0.75F, rr, rg, rb, ra * 0.85F);
    }

    private static void drawCrystalMicroTagText(
            GuiGraphicsExtractor graphics, Font font, int x, int y, int w, String text, int accent, boolean hovered, float alpha
    ) {
        float liftY = hovered ? -0.9F : 0.0F;
        int tx = x + (w - font.width(text)) / 2;
        graphics.text(font, text, tx, Math.round(y + 1 + liftY), withAlpha(hovered ? COLOR_PORCELAIN : accent, alpha), true);
    }

    private static void emitThinEdgeQuad(
            BufferBuilder bb, Matrix4f mat,
            float x0, float y0, float x1, float y1,
            float thickness, float r, float g, float b, float a
    ) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = Math.max(0.01F, Mth.sqrt(dx * dx + dy * dy));
        float nx = -dy / len * (thickness * 0.5F);
        float ny = dx / len * (thickness * 0.5F);
        bb.addVertex(mat, x0 - nx, y0 - ny, 0.0F).setColor(r, g, b, a);
        bb.addVertex(mat, x0 + nx, y0 + ny, 0.0F).setColor(r, g, b, a);
        bb.addVertex(mat, x1 + nx, y1 + ny, 0.0F).setColor(r, g, b, a);
        bb.addVertex(mat, x0 - nx, y0 - ny, 0.0F).setColor(r, g, b, a);
        bb.addVertex(mat, x1 + nx, y1 + ny, 0.0F).setColor(r, g, b, a);
        bb.addVertex(mat, x1 - nx, y1 - ny, 0.0F).setColor(r, g, b, a);
    }

    static void renderFinalVerseWhisper(
            GuiGraphicsExtractor graphics, Font font, TerminusShardField field, boolean bp, float masterAlpha
    ) {
        TerminusPoemDirector pd = TerminusPoemDirector.INSTANCE;
        float wAlpha = pd.finalWhisperAlpha() * masterAlpha;
        TerminusShardField.Shard fv = field.finalVerseShard();
        if (wAlpha <= 0.03F || fv == null || !fv.active || fv.swallowPhase != TerminusShardField.SwallowPhase.NORMAL) {
            return;
        }
        String whisper = pd.currentWhisperText();
        if (whisper.isEmpty()) {
            return;
        }
        int sw = graphics.guiWidth();
        int sh = graphics.guiHeight();
        float scale = 0.78F;
        int rawW = Math.max(1, font.width(whisper));
        float maxAllowedW = sw * 0.76F;
        if (rawW * scale > maxAllowedW) {
            scale = Math.max(0.58F, maxAllowedW / rawW);
        }
        float drawW = rawW * scale;
        float anchorX = Mth.clamp(fv.curX, drawW * 0.5F + 14.0F, Math.max(drawW * 0.5F + 14.0F, sw - drawW * 0.5F - 14.0F));
        float belowY = fv.curY + fv.boxH * 0.5F + 13.0F;
        float anchorY = (belowY + 14.0F > sh - 12.0F) ? Math.max(16.0F, fv.curY - fv.boxH * 0.5F - 16.0F) : belowY;
        float liftOffset = (1.0F - pd.finalWhisperAlpha()) * 2.5F;

        int textCol = bp ? COLOR_BP_SILVER : (pd.isFinalVerseMutated() ? COLOR_CAUSAL_GOLD_BRIGHT : COLOR_CAUSAL_GOLD_SOFT);
        int lineCol = withAlpha(textCol, wAlpha * 0.42F);

        int lx = Math.round(anchorX - drawW * 0.5F);
        int rx = Math.round(anchorX + drawW * 0.5F);
        int ly = Math.round(anchorY + liftOffset + 3.0F);
        graphics.fill(lx - 12, ly, lx - 4, ly + 1, lineCol);
        graphics.fill(rx + 4, ly, rx + 12, ly + 1, lineCol);

        graphics.pose().pushMatrix();
        graphics.pose().translate(anchorX, anchorY + liftOffset);
        graphics.pose().scale(scale, scale);
        graphics.text(font, whisper, -rawW / 2, 0, withAlpha(textCol, wAlpha * 0.88F), true);
        graphics.pose().popMatrix();
    }

    static void renderHoveredResonanceWhisper(
            GuiGraphicsExtractor graphics,
            Font font,
            TerminusShardField field,
            TerminusStickyTooltipController.FrameInteraction inter,
            boolean bp,
            float masterAlpha
    ) {
        long nowNs = System.nanoTime();
        float dt = lastWhisperNs == 0L ? (1.0F / 60.0F) : Mth.clamp((nowNs - lastWhisperNs) / 1.0E9F, 0.0005F, 0.05F);
        lastWhisperNs = nowNs;

        if (!inter.pinned() || inter.pureGazeActive() || masterAlpha <= 0.05F
                || field.draggedShard() != null || TerminusBlueprintInspector.INSTANCE.hasActiveFocus()) {
            lastWhisperShardId = "";
            hoveredWhisperDwellSec = 0.0F;
            return;
        }

        HitEntry hovered = inter.showcase().hoveredEntry();
        if (hovered == null || (hovered.kind() != HitKind.SE && hovered.kind() != HitKind.SA)
                || hovered.lawType() == LawType.NONE) {
            lastWhisperShardId = "";
            hoveredWhisperDwellSec = 0.0F;
            return;
        }

        TerminusShardField.Shard target = null;
        int coreN = field.coreCount();
        for (int i = 0; i < coreN; i++) {
            TerminusShardField.Shard s = field.shardAt(i);
            if (s.active && s.hitId.equals(hovered.id()) && s.swallowPhase == TerminusShardField.SwallowPhase.NORMAL) {
                target = s;
                break;
            }
        }
        if (target == null) {
            lastWhisperShardId = "";
            hoveredWhisperDwellSec = 0.0F;
            return;
        }

        if (!hovered.id().equals(lastWhisperShardId)) {
            lastWhisperShardId = hovered.id();
            hoveredWhisperDwellSec = 0.0F;
        } else {
            hoveredWhisperDwellSec += dt;
        }

        float fade = Mth.clamp((hoveredWhisperDwellSec - 0.22F) / 0.22F, 0.0F, 1.0F);
        if (fade <= 0.02F) {
            return;
        }
        float smoothFade = fade * fade * (3.0F - 2.0F * fade);

        String key = TerminusResonanceField.INSTANCE.resolveContextualWhisperKey(target.lawType, TerminusCausalField.INSTANCE);
        if (key == null || key.isEmpty()) {
            return;
        }
        String whisper = TerminusTooltipContentBuilder.stripLegacyColorCodes(Component.translatable(key).getString());
        if (whisper.isEmpty()) {
            return;
        }

        int sw = graphics.guiWidth();
        int sh = graphics.guiHeight();
        float scale = 0.72F;
        int rawW = Math.max(1, font.width(whisper));
        float maxW = sw * 0.44F;
        if (rawW * scale > maxW) {
            scale = Math.max(0.56F, maxW / rawW);
        }
        float drawW = rawW * scale;

        float bhCx = field.centerX();
        float bhCy = field.centerY();
        float preferX = (target.curX >= bhCx)
                ? (target.curX - drawW * 0.35F)
                : (target.curX - drawW * 0.65F);
        float preferY = (target.curY >= bhCy)
                ? (target.curY + target.boxH * 0.5F + 9.0F)
                : (target.curY - target.boxH * 0.5F - 14.0F);
        if (preferY + 11.0F > sh - 10.0F) {
            preferY = target.curY - target.boxH * 0.5F - 14.0F;
        } else if (preferY < 10.0F) {
            preferY = target.curY + target.boxH * 0.5F + 9.0F;
        }
        float x = Mth.clamp(preferX, 14.0F, Math.max(14.0F, sw - drawW - 14.0F));
        float y = Mth.clamp(preferY, 10.0F, Math.max(10.0F, sh - 14.0F));

        float effA = smoothFade * masterAlpha;
        boolean inZone = TerminusResonanceField.INSTANCE.hasActiveVoidZone()
                && TerminusResonanceField.INSTANCE.voidZone().evalZoneWeight(
                (target.curX - bhCx) / Math.max(48.0F, field.clusterRadius()),
                -(target.curY - bhCy) / Math.max(48.0F, field.clusterRadius())
        ) > 0.5F;
        boolean mono = bp || inZone;
        int accentCol = mono ? COLOR_BP_WHITE : (target.lawType == LawType.CAUSALITY_COLLAPSE || target.lawType == LawType.TERMINUS_ECHO
                ? COLOR_CAUSAL_GOLD_BRIGHT : COLOR_ICE_CYAN);
        int textCol = mono ? COLOR_BP_SILVER : COLOR_PORCELAIN;

        int bx = Math.round(x - 4.0F);
        int by0 = Math.round(y - 1.5F);
        int by1 = Math.round(y + 8.5F);
        graphics.fill(bx, by0, Math.round(x + drawW + 4.0F), by1, withAlpha(0xFF03060B, effA * 0.72F));
        graphics.fill(bx, by0, bx + 1, by1, withAlpha(accentCol, effA * 0.92F));

        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        graphics.pose().scale(scale, scale);
        graphics.text(font, whisper, 0, 0, withAlpha(textCol, effA * 0.92F), true);
        graphics.pose().popMatrix();
    }

    static void renderClosingQuote(
            GuiGraphicsExtractor graphics,
            Font font,
            float anchorCx,
            float anchorCy,
            TerminusPoemDirector.ClosingSnapshot closing,
            boolean bp,
            float masterAlpha
    ) {
        TerminusPoemDirector pd = TerminusPoemDirector.INSTANCE;
        int sw = graphics.guiWidth();
        int sh = graphics.guiHeight();
        float cx = Mth.clamp(anchorCx, sw * 0.22F, sw * 0.78F);
        float cy = Mth.clamp(anchorCy, 42.0F, Math.max(42.0F, sh - 38.0F));

        float mainAlpha = closing.quoteAlpha() * masterAlpha;
        String quote = pd.closingQuoteText();
        if (mainAlpha > 0.015F && !quote.isEmpty()) {
            float rawW = Math.max(1.0F, font.width(quote));
            float scale = Math.min(1.06F, (sw * 0.78F) / rawW);
            scale = Math.max(0.72F, scale);
            float scaledW = rawW * scale;
            float drawCx = Mth.clamp(cx, scaledW * 0.5F + 14.0F, Math.max(scaledW * 0.5F + 14.0F, sw - scaledW * 0.5F - 14.0F));
            float drawY = Math.max(14.0F, cy - 23.0F);

            int charCount = quote.codePointCount(0, quote.length());
            float reveal = closing.quoteRevealFraction();
            int mainColor = bp ? COLOR_BP_WHITE : COLOR_PORCELAIN;

            graphics.pose().pushMatrix();
            graphics.pose().translate(drawCx - scaledW * 0.5F, drawY);
            graphics.pose().scale(scale, scale);

            float penX = 0.0F;
            int idx = 0;
            int charIdx = 0;
            while (idx < quote.length()) {
                int cp = quote.codePointAt(idx);
                int cpLen = Character.charCount(cp);
                String ch = quote.substring(idx, idx + cpLen);
                float frac = (charCount <= 1) ? 0.0F : ((float) charIdx / (charCount - 1));
                float localU = Mth.clamp((reveal * 1.24F - frac) / 0.24F, 0.0F, 1.0F);
                float smoothU = localU * localU * (3.0F - 2.0F * localU);
                float charA = mainAlpha * smoothU;
                if (charA > 0.02F) {
                    float driftY = (1.0F - smoothU) * 1.8F;
                    graphics.text(font, ch, Math.round(penX), Math.round(driftY), withAlpha(mainColor, charA), true);
                }
                penX += font.width(ch);
                idx += cpLen;
                charIdx++;
            }
            graphics.pose().popMatrix();
        }

        float preAlpha = closing.preludeAlpha() * masterAlpha;
        String prelude = pd.closingPreludeText();
        if (preAlpha > 0.015F && !prelude.isEmpty()) {
            float rawW = Math.max(1.0F, font.width(prelude));
            float scale = Math.min(0.78F, (sw * 0.72F) / rawW);
            scale = Math.max(0.58F, scale);
            float scaledW = rawW * scale;
            float drawCx = Mth.clamp(cx, scaledW * 0.5F + 14.0F, Math.max(scaledW * 0.5F + 14.0F, sw - scaledW * 0.5F - 14.0F));
            float drawY = Math.min(sh - 16.0F, cy + 14.0F);
            int preColor = bp ? COLOR_BP_SILVER : COLOR_CAUSAL_GOLD_SOFT;

            graphics.pose().pushMatrix();
            graphics.pose().translate(drawCx, drawY);
            graphics.pose().scale(scale, scale);
            graphics.text(font, prelude, Math.round(-rawW * 0.5F), 0, withAlpha(preColor, preAlpha), true);
            graphics.pose().popMatrix();
        }
    }

    static void renderPureGazeHudHint(
            GuiGraphicsExtractor graphics, Font font, TerminusStickyTooltipController.FrameInteraction inter, boolean bp, float masterAlpha
    ) {
        String hint = TerminusTooltipContentBuilder.stripLegacyColorCodes(Component.translatable("item.annihilationbladeex.terminus.tooltip.hint.pure_gaze").getString());
        int sw = graphics.guiWidth();
        int sh = graphics.guiHeight();
        float t = Mth.clamp((0.36F - Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F)) / 0.32F, 0.0F, 1.0F);
        float smoothT = t * t * (3.0F - 2.0F * t);
        float hudAlpha = masterAlpha * smoothT * 0.78F;
        if (hudAlpha <= 0.03F) {
            return;
        }
        int rawW = Math.max(1, font.width(hint));
        int maxW = Math.max(120, sw - 24);
        int col = withAlpha(bp ? COLOR_BP_WHITE : COLOR_SILVER_ICE, hudAlpha);
        if (rawW <= maxW) {
            graphics.centeredText(font, hint, sw / 2, sh - 18, col);
        } else {
            float scale = Mth.clamp((float) maxW / (float) rawW, 0.62F, 1.0F);
            graphics.pose().pushMatrix();
            graphics.pose().translate(sw * 0.5F, sh - 18.0F);
            graphics.pose().scale(scale, scale);
            graphics.text(font, hint, Math.round(-rawW * 0.5F), 0, col, true);
            graphics.pose().popMatrix();
        }
    }

    static void renderClassicFallback(
            GuiGraphicsExtractor graphics, Font font, ItemStack stack, String cleanTitle, TerminusTooltipRenderer.ComputedLayout layout, boolean bp, float alpha
    ) {
        int guiW = Math.max(140, graphics.guiWidth());
        int guiH = Math.max(110, graphics.guiHeight());
        int w = Math.min(236, Math.max(120, guiW - 20));
        int x = Math.max(10, Math.min(Math.max(10, guiW - w - 10), Math.round(layout.clusterCx() - w * 0.5F)));
        int seCount = layout.activeEffects().size();
        int h = 74 + Math.min(seCount, 6) * 12;
        int y = Math.max(10, Math.min(Math.max(10, guiH - h - 10), Math.round(layout.clusterCy() - h * 0.5F)));

        graphics.fillGradient(x, y, x + w, y + h, withAlpha(COLOR_CLASSIC_BG_TOP, alpha), withAlpha(COLOR_CLASSIC_BG_BOT, alpha));
        int edge = withAlpha(bp ? COLOR_BP_WHITE : COLOR_ICE_CYAN, alpha * 0.75F);
        graphics.fill(x, y, x + w, y + 1, edge);
        graphics.fill(x, y + h - 1, x + w, y + h, edge);
        graphics.fill(x, y, x + 1, y + h, edge);
        graphics.fill(x + w - 1, y, x + w, y + h, edge);

        graphics.item(stack, x + 8, y + 8);
        graphics.text(font, ellipsize(font, cleanTitle, w - 36), x + 28, y + 11, withAlpha(COLOR_PORCELAIN, alpha), true);
        String sa = "SA  " + TerminusTooltipContentBuilder.stripLegacyColorCodes(TerminusTooltipContentBuilder.resolveSlashArtName(layout.stats().slashArtId()).getString());
        graphics.text(font, ellipsize(font, sa, w - 20), x + 10, y + 32, withAlpha(COLOR_ICE_CYAN, alpha), true);
        String dmg = TerminusTooltipContentBuilder.stripLegacyColorCodes(Component.translatable("item.annihilationbladeex.infinite_damage").getString());
        graphics.text(font, ellipsize(font, dmg, w - 20), x + 10, y + 45, withAlpha(COLOR_SILVER_ICE, alpha), true);
        String statLine = TerminusTooltipContentBuilder.formatNumber(layout.stats().killCount()) + " / "
                + TerminusTooltipContentBuilder.formatNumber(layout.stats().proudSoul()) + " / "
                + TerminusTooltipContentBuilder.formatNumber(layout.stats().refine());
        graphics.text(font, statLine, x + 10, y + 58, withAlpha(COLOR_SUBTLE_BLUE, alpha), true);
        int cy = y + 72;
        for (int i = 0; i < Math.min(seCount, 6); i++) {
            String se = TerminusTooltipContentBuilder.stripLegacyColorCodes(TerminusTooltipContentBuilder.resolveEffectDisplayName(layout.activeEffects().get(i)).getString());
            graphics.text(font, ellipsize(font, se, w - 20), x + 10, cy, withAlpha(COLOR_LAVENDER, alpha), true);
            cy += 12;
        }
    }

    private static String ellipsize(Font font, String raw, int maxWidth) {
        if (maxWidth <= 0 || font.width(raw) <= maxWidth) {
            return raw;
        }
        int ellW = font.width("...");
        if (maxWidth <= ellW) {
            return font.plainSubstrByWidth(raw, maxWidth);
        }
        return font.plainSubstrByWidth(raw, maxWidth - ellW) + "...";
    }

    private static int withAlpha(int argb, float factor) {
        int origA = (argb >>> 24) & 0xFF;
        int newA = Mth.clamp(Math.round(origA * Mth.clamp(factor, 0.0F, 1.0F)), 0, 255);
        return (newA << 24) | (argb & 0x00FFFFFF);
    }

    private static int lerpRgb(int argbA, int argbB, float t) {
        float ct = Mth.clamp(t, 0.0F, 1.0F);
        if (ct <= 0.002F) {
            return argbA;
        }
        if (ct >= 0.998F) {
            return argbB;
        }
        int r = Math.round(Mth.lerp(ct, (argbA >>> 16) & 0xFF, (argbB >>> 16) & 0xFF));
        int g = Math.round(Mth.lerp(ct, (argbA >>> 8) & 0xFF, (argbB >>> 8) & 0xFF));
        int b = Math.round(Mth.lerp(ct, argbA & 0xFF, argbB & 0xFF));
        return 0xFF000000 | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }
}
