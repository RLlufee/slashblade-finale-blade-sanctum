package qwq.qingyi.annihilationblade.client.annihilation_blade;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusBlueprintInspector;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusBlueprintOverlayRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusCausalField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusCausalVfxRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusLiquidGlassPass;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusPoemDirector;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusResonanceField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusResonanceVfxRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusShardField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusStickyTooltipController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipBladeRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipShowcaseController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipShowcaseController.HitEntry;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipShowcaseController.HitKind;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipShowcaseController.LawType;
import qwq.qingyi.annihilationblade.common.AnnihilationBladeItemSupport;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;
import qwq.qingyi.annihilationblade.annihilation_blade.item.ItemAnnihilationBlade;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;

/**
 * 湮灭之刃 6.0 黑洞碎镜 Tooltip 渲染器（MC 26.1.2 {@link EngineGuiBridge} 双 Stratum S1/S2 立体穿插版）。
 * <p>
 * <ul>
 *   <li><b>Stratum S1</b>：{@code beforeS1}（Z1 黑洞背层 → Z1.2 3D OBJ 刀体 → Z1.5 因果场 → Z1.6 共振场 → Z2A 环后流星/幻影剑/碎镜/微晶底框）
 *       → S1 文字层（Z2A 环后文字与物品图标）→ {@code afterS1}（Z3 360° 前环霸气劈过 Z2A → Z2B 环前流星/碎镜/微晶底框/诗句弧/因果弧/共振几何/CAD 矢量细线）；</li>
 *   <li><b>Stratum S2</b>：S2 文字层（Z2B 环前文字与物品、诗句微影、联动微注、时差标、CAD 工程编号与溯源微注、闭幕落句、纯享观星微字提示）
 *       → {@code afterS2}（Z2B 碰撞火花与潮汐电弧 → 归墟回响残影 → Z4 1 SA + 6 SE 全屏空间后处理）。</li>
 * </ul>
 */
public final class TerminusTooltipRenderer {
    public record BladeStats(int killCount, int proudSoul, int refine, @Nullable Identifier slashArtId) {
    }

    public record ComputedLayout(
            float clusterCx,
            float clusterCy,
            float clusterRadius,
            int mainX,
            int mainY,
            int mainW,
            int mainH,
            BladeStats stats,
            List<Identifier> activeEffects,
            List<String> enchantTexts,
            List<TerminusPoemDirector.PoemClauseEntry> poemEntries,
            TerminusStickyTooltipController.PinnedGeometry geometry
    ) {
    }

    private static long lastInspectNs;

    private TerminusTooltipRenderer() {
    }

    public static boolean shouldRender(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (AnnihilationBladeItemSupport.isAnnihilationBlade(stack) || stack.getItem() instanceof ItemAnnihilationBlade) {
            return true;
        }
        Identifier itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (Identifier.fromNamespaceAndPath("annihilationbladeex", "annihilation_blade").equals(itemId)) {
            return true;
        }
        return SlashBladeStateSupport.state(stack)
                .map(state ->
                        state.getModel().map(m -> TerminusTooltipContentBuilder.isBladeAsset(m.toString())).orElse(false)
                                || state.getTexture().map(t -> TerminusTooltipContentBuilder.isBladeAsset(t.toString())).orElse(false)
                )
                .orElse(false);
    }

    public static void render(GuiGraphicsExtractor graphics, Font font, ItemStack stack, List<Component> vanillaLines, int mouseX, int mouseY) {
        ComputedLayout layout = computeLayout(graphics.guiWidth(), graphics.guiHeight(), font, stack, mouseX, mouseY);
        TerminusStickyTooltipController.FrameInteraction inter = TerminusStickyTooltipController.INSTANCE.snapshotInteraction();
        if (inter.visibilityAlpha() < 0.05F) {
            inter = new TerminusStickyTooltipController.FrameInteraction(
                    inter.pinProgress(), inter.pinned(), inter.pinFlash(), inter.lockExpand(), inter.stickyEnabled(),
                    0.0F, 0.0F, 0.0F, 0.0F, false,
                    inter.orbitYawRad(), inter.orbitPitchRad(), inter.camDist(), inter.rollRad(),
                    0.0F, 0.0F, 0.0F, 0.0F,
                    1.0F, 1.0F, false, false,
                    inter.blueprintMix(), inter.blueprintScanEdge(), inter.blueprintLocked(),
                    1.0F, 1.0F, 1.0F, inter.showcase()
            );
        }
        renderWithLayout(graphics, font, stack, vanillaLines, layout, mouseX, mouseY, inter);
    }

    public static ComputedLayout computeLayout(int screenW, int screenH, Font font, ItemStack stack, int mouseX, int mouseY) {
        return TerminusTooltipContentBuilder.computeLayout(screenW, screenH, font, stack, mouseX, mouseY);
    }

    public static ComputedLayout computeCenteredDebugLayout(int screenW, int screenH, Font font, ItemStack stack) {
        return TerminusTooltipContentBuilder.computeCenteredDebugLayout(screenW, screenH, font, stack);
    }

    public static void renderPinned(
            GuiGraphicsExtractor graphics,
            Font font,
            ItemStack stack,
            List<Component> titleLines,
            TerminusStickyTooltipController.PinnedGeometry geom,
            int mouseX,
            int mouseY,
            TerminusStickyTooltipController.FrameInteraction inter
    ) {
        ComputedLayout fresh = computeLayout(graphics.guiWidth(), graphics.guiHeight(), font, stack, (int) geom.sourceMouseX(), (int) geom.sourceMouseY());
        float cx = geom.centerX();
        float cy = geom.centerY();
        float r = Mth.clamp(geom.mainW() / 2.18F, 100.0F, 144.0F);
        ComputedLayout locked = new ComputedLayout(
                cx, cy, r, (int) geom.mainX(), (int) geom.mainY(), (int) geom.mainW(), (int) geom.mainH(),
                fresh.stats(), fresh.activeEffects(), fresh.enchantTexts(), fresh.poemEntries(), geom
        );
        renderWithLayout(graphics, font, stack, titleLines, locked, mouseX, mouseY, inter);
    }

    public static void renderWithLayout(
            GuiGraphicsExtractor graphics,
            Font font,
            ItemStack stack,
            List<Component> titleLines,
            ComputedLayout layout,
            int mouseX,
            int mouseY,
            TerminusStickyTooltipController.FrameInteraction inter
    ) {
        float masterAlpha = Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);
        if (masterAlpha <= 0.002F) {
            return;
        }
        float timeSec = (float) (System.currentTimeMillis() % 3600000L) / 1000.0F;
        boolean bpVisual = isBlueprintVisual(inter);
        String cleanTitle = stripLegacyColorCodes((titleLines.isEmpty() ? stack.getHoverName() : titleLines.get(0)).getString());

        // Classic / Fallback / 熔断降级态直接短路
        if (!TerminusLiquidGlassPass.INSTANCE.canRender()) {
            graphics.nextStratum();
            TerminusTooltipTextPainter.renderClassicFallback(graphics, font, stack, cleanTitle, layout, bpVisual, masterAlpha);
            return;
        }

        float shakeX = Math.abs(inter.shakeOffsetX()) > 0.02F ? inter.shakeOffsetX() : 0.0F;
        float shakeY = Math.abs(inter.shakeOffsetY()) > 0.02F ? inter.shakeOffsetY() : 0.0F;
        int guiW = graphics.guiWidth();
        int guiH = graphics.guiHeight();

        final TerminusLiquidGlassPass.LayoutSpec spec = new TerminusLiquidGlassPass.LayoutSpec(
                layout.mainX(), layout.mainY(), layout.mainW(), layout.mainH(),
                mouseX, mouseY, guiW, guiH,
                timeSec, inter
        );

        // 1. CPU 步进万花筒碎镜物理星群
        List<TerminusShardField.CoreSpec> coreSpecs = TerminusTooltipContentBuilder.buildCoreSpecs(font, layout, cleanTitle);
        List<TerminusShardField.LoreSpec> loreSpecs = TerminusTooltipContentBuilder.buildLoreSpecs(font, layout, guiW);
        int layoutHash = TerminusTooltipContentBuilder.computeTopologyHash(layout, cleanTitle, coreSpecs, loreSpecs.size());

        final TerminusShardField field = TerminusShardField.INSTANCE;
        field.update(
                layout.clusterCx(), layout.clusterCy(), layout.clusterRadius(),
                guiW, guiH,
                layoutHash, coreSpecs, loreSpecs, mouseX, mouseY, timeSec, inter,
                TerminusStickyTooltipController.INSTANCE
        );

        // 2. 收集可点击凸多边形与 4 顶点斜切微晶按钮命中框
        TerminusTooltipShowcaseController showcase = TerminusTooltipShowcaseController.INSTANCE;
        if (inter.pinned()) {
            showcase.beginHitCollection(shakeX, shakeY);
            TerminusTooltipTextPainter.registerInteractiveShardHits(showcase, field, font, bpVisual, inter.pinned(), shakeX, shakeY);
        }

        // 3. 步进蓝图结构解析与单线因果溯源中枢
        long nowNs = System.nanoTime();
        float inspectDt = lastInspectNs == 0L ? (1.0F / 60.0F) : Mth.clamp((nowNs - lastInspectNs) / 1.0E9F, 0.0005F, 0.05F);
        lastInspectNs = nowNs;
        boolean blockedByShardOrButton = inter.pinned()
                && (showcase.hitTest(mouseX, mouseY) != null
                || field.findInteractiveShardAt(mouseX - shakeX, mouseY - shakeY, 4.0F) != null);
        TerminusBlueprintInspector.INSTANCE.update(
                TerminusCausalField.INSTANCE, field, inter,
                guiW, guiH,
                mouseX, mouseY, blockedByShardOrButton, inspectDt
        );

        // 4. 在保留模式文字提交前纯 CPU 预计算三维 OBJ 刀体矩阵，确保 S2 CAD 拆解标注 0 帧延迟！
        final TerminusTooltipBladeRenderer.PreparedFrame preparedBlade = TerminusTooltipBladeRenderer.prepareFrame(
                guiW, guiH, inter, field.centerX(), field.centerY(), field.clusterRadius(),
                timeSec, TerminusBlueprintInspector.INSTANCE.snapshotBladeGuide(), shakeX, shakeY
        );

        TerminusPoemDirector.ClosingSnapshot closing = inter.closing();
        final boolean dismissing = closing.active() || inter.singularityDismissProgress() > 0.001F;
        final boolean shardsVisible = (dismissing && inter.shardDeployProgress() > 0.004F)
                || (!dismissing && inter.shardDeployProgress() > 0.004F && inter.panelOpacity() > 0.015F);
        final TerminusShardField.Shard hoveredSeShard = (!TerminusBlueprintInspector.INSTANCE.hasActiveFocus())
                ? findHoveredSeShard(field, inter) : null;
        final boolean[] z1OkFlag = new boolean[1];

        // ═══════════════════════ Stratum S1：Z1 背层 → Z2A 环后夹层 → Z3 外环前穿插 → Z2B 几何与 CAD 细线 ═══════════════════════
        graphics.nextStratum();
        EngineGuiBridge.registerStratumPasses(
                graphics,
                // beforeS1：Z1 黑洞背层 + Z1.2 OBJ 刀体 + Z1.5 因果场 + Z1.6 共振场 + Z2A 环后碎镜与微晶底框
                ctx -> {
                    boolean usedShader = TerminusLiquidGlassPass.INSTANCE.renderBlackHoleBack(ctx, spec, shakeX, shakeY);
                    z1OkFlag[0] = usedShader;
                    if (!usedShader) {
                        return;
                    }
                    boolean bladeDrawn = TerminusTooltipBladeRenderer.renderPrepared(ctx, preparedBlade);
                    boolean causalDrawn = TerminusCausalVfxRenderer.INSTANCE.renderPersistentFieldPass(ctx, spec, field, shakeX, shakeY);
                    if (bladeDrawn || causalDrawn) {
                        TerminusLiquidGlassPass.INSTANCE.recaptureShardBackdrop(ctx);
                    }
                    TerminusResonanceVfxRenderer.INSTANCE.recordHistoryRingIfDue(ctx, spec);
                    boolean resonanceDrawn = TerminusResonanceVfxRenderer.INSTANCE.renderResonanceFieldPass(ctx, spec, field, shakeX, shakeY);
                    if (resonanceDrawn) {
                        TerminusLiquidGlassPass.INSTANCE.recaptureShardBackdrop(ctx);
                    }
                    if (shardsVisible) {
                        TerminusLiquidGlassPass.INSTANCE.renderShardMeteorTrails(ctx, field, masterAlpha, bpVisual, false, shakeX, shakeY);
                        if (!dismissing) {
                            TerminusResonanceVfxRenderer.INSTANCE.renderResonanceGeometryLayer(ctx, spec, TerminusCausalField.INSTANCE, field, false, shakeX, shakeY);
                        }
                        TerminusLiquidGlassPass.INSTANCE.renderShardPass(ctx, spec, field, false, shakeX, shakeY);
                        TerminusTooltipTextPainter.renderCrystalMicroTagQuads(ctx, font, field, inter, bpVisual, masterAlpha, shakeX, shakeY, false);
                    }
                },
                // afterS1：Z3 360° 前环劈过 Z2A + Z2B 环前流星/碎镜/微晶底框/诗句弧/因果弧/共振几何 + CAD 矢量细线
                ctx -> {
                    if (!z1OkFlag[0]) {
                        return;
                    }
                    TerminusLiquidGlassPass.INSTANCE.renderBlackHoleFront(ctx, spec);
                    if (shardsVisible) {
                        TerminusLiquidGlassPass.INSTANCE.renderShardMeteorTrails(ctx, field, masterAlpha, bpVisual, true, shakeX, shakeY);
                        TerminusLiquidGlassPass.INSTANCE.renderShardPass(ctx, spec, field, true, shakeX, shakeY);
                        TerminusTooltipTextPainter.renderCrystalMicroTagQuads(ctx, font, field, inter, bpVisual, masterAlpha, shakeX, shakeY, true);
                        TerminusLiquidGlassPass.INSTANCE.renderPoemSequenceArcs(ctx, field, masterAlpha * inter.panelOpacity(), bpVisual, timeSec, shakeX, shakeY);
                        if (hoveredSeShard != null) {
                            TerminusLiquidGlassPass.INSTANCE.renderCurvedCausalArcs(ctx, field, hoveredSeShard, masterAlpha * inter.panelOpacity(), bpVisual, timeSec, shakeX, shakeY);
                        }
                        if (!dismissing) {
                            TerminusResonanceVfxRenderer.INSTANCE.renderResonanceGeometryLayer(ctx, spec, TerminusCausalField.INSTANCE, field, true, shakeX, shakeY);
                        }
                    }
                    if (shardsVisible && !dismissing) {
                        TerminusBlueprintOverlayRenderer.INSTANCE.renderVectorLines(
                                ctx, TerminusCausalField.INSTANCE, field, inter, timeSec, shakeX, shakeY
                        );
                    }
                }
        );

        // S1 GUI 文字与物品（Z2A 环后层，位于 Z3 前环之后！）
        if (shardsVisible) {
            graphics.pose().pushMatrix();
            graphics.pose().translate(shakeX, shakeY);
            try {
                TerminusTooltipTextPainter.renderShardLayerContent(graphics, font, stack, field, inter, bpVisual, masterAlpha, shakeX, false);
            } finally {
                graphics.pose().popMatrix();
            }
        }

        // ═══════════════════════ Stratum S2：Z2B 环前文字与 CAD 标签 → 物理火花/回响残影 → Z4 全屏法则后处理 ═══════════════════════
        graphics.nextStratum();
        EngineGuiBridge.registerAfterStratumPass(
                graphics,
                ctx -> {
                    if (!z1OkFlag[0]) {
                        return;
                    }
                    if (shardsVisible || dismissing) {
                        float vfxAlpha = dismissing ? masterAlpha : (masterAlpha * inter.panelOpacity());
                        TerminusLiquidGlassPass.INSTANCE.renderPhysicsVfx(ctx, field, vfxAlpha, bpVisual, timeSec, inter.singularityDismissProgress(), shakeX, shakeY);
                        if (!dismissing) {
                            TerminusCausalVfxRenderer.INSTANCE.renderRewindOverlayVfx(ctx, field, vfxAlpha, bpVisual, timeSec, shakeX, shakeY);
                        }
                    }
                    TerminusLiquidGlassPass.INSTANCE.renderPostLawAndOverlay(ctx, spec, shakeX, shakeY);
                }
        );

        graphics.pose().pushMatrix();
        graphics.pose().translate(shakeX, shakeY);
        try {
            if (shardsVisible) {
                TerminusTooltipTextPainter.renderShardLayerContent(graphics, font, stack, field, inter, bpVisual, masterAlpha, shakeX, true);
                if (!dismissing) {
                    TerminusTooltipTextPainter.renderFinalVerseWhisper(graphics, font, field, bpVisual, masterAlpha * inter.panelOpacity());
                    TerminusTooltipTextPainter.renderHoveredResonanceWhisper(graphics, font, field, inter, bpVisual, masterAlpha * inter.panelOpacity());
                }
            }
            if ((shardsVisible || dismissing) && !dismissing) {
                float vfxAlpha = masterAlpha * inter.panelOpacity();
                TerminusResonanceVfxRenderer.INSTANCE.renderTimeWindowStamps(graphics, font, field, inter, vfxAlpha, bpVisual);
            }
            if (shardsVisible && !dismissing) {
                TerminusBlueprintOverlayRenderer.INSTANCE.renderTextOverlays(
                        graphics, font, TerminusCausalField.INSTANCE, field, inter, shakeX, shakeY
                );
            }
            if (closing.active() && (closing.quoteAlpha() > 0.008F || closing.preludeAlpha() > 0.008F)) {
                TerminusTooltipTextPainter.renderClosingQuote(graphics, font, layout.clusterCx(), layout.clusterCy(), closing, bpVisual, masterAlpha);
            }
            if (inter.pinned() && inter.panelOpacity() < 0.36F) {
                TerminusTooltipTextPainter.renderPureGazeHudHint(graphics, font, inter, bpVisual, masterAlpha);
            }
        } finally {
            graphics.pose().popMatrix();
        }
    }

    @Nullable
    private static TerminusShardField.Shard findHoveredSeShard(TerminusShardField field, TerminusStickyTooltipController.FrameInteraction inter) {
        if (!inter.pinned()) {
            return null;
        }
        HitEntry hovered = inter.showcase().hoveredEntry();
        if (hovered == null || hovered.kind() != HitKind.SE) {
            return null;
        }
        int coreN = field.coreCount();
        for (int i = 0; i < coreN; i++) {
            TerminusShardField.Shard s = field.shardAt(i);
            if (s.active && s.role == TerminusShardField.CoreRole.SE && s.hitId.equals(hovered.id())) {
                return s;
            }
        }
        return null;
    }

    private static boolean isBlueprintVisual(TerminusStickyTooltipController.FrameInteraction inter) {
        TerminusLiquidGlassPass.DebugPreviewMode dbg = TerminusLiquidGlassPass.INSTANCE.debugPreviewMode();
        if (dbg == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT
                || dbg == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_CUT_RIFT
                || dbg == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_RIFT_CUT) {
            return true;
        }
        if (dbg == TerminusLiquidGlassPass.DebugPreviewMode.DEFAULT
                || dbg == TerminusLiquidGlassPass.DebugPreviewMode.BURST
                || dbg == TerminusLiquidGlassPass.DebugPreviewMode.ORBIT
                || dbg == TerminusLiquidGlassPass.DebugPreviewMode.CLOSEUP
                || dbg == TerminusLiquidGlassPass.DebugPreviewMode.POEM
                || dbg == TerminusLiquidGlassPass.DebugPreviewMode.DISMISS) {
            return false;
        }
        if (inter.showcase().isLawActive() && inter.showcase().activeLaw() == LawType.VOID_DOMINION
                && !TerminusResonanceField.INSTANCE.hasActiveVoidZone()
                && inter.showcase().progress() > 0.15F && inter.showcase().progress() < 0.78F) {
            return true;
        }
        return inter.blueprintMix() >= 0.5F;
    }

    public static String stripLegacyColorCodes(@Nullable String raw) {
        return TerminusTooltipContentBuilder.stripLegacyColorCodes(raw);
    }
}
