package qwq.qingyi.annihilationblade.client.infinity_stellaris;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.LiquidGlassTooltipPass;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.StellarisStickyTooltipController;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.StellarisTooltipArtTextures;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.StellarisTooltipShowcaseController;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.infinity_stellaris.InfinityStellarisDefinitions;
import qwq.qingyi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;

/**
 * 无尽星空（Infinity Stellaris）星穹观测终端自定义 Tooltip 渲染器
 * （MC 26.1.2 物理液态玻璃双体 smin + {@link EngineGuiBridge} 轨道 A 适配版）。
 */
public final class InfinityStellarisTooltipRenderer {
    static final Identifier BLACK_HOLE_BACKGROUND = Identifier.fromNamespaceAndPath(
            "annihilationbladeex", "textures/gui/infinity_stellaris_black_hole.png"
    );
    static final Identifier STAR_MAP_OVERLAY = Identifier.fromNamespaceAndPath(
            "annihilationbladeex", "textures/gui/infinity_stellaris_star_map.png"
    );

    static final int BLACK_HOLE_TEXTURE_WIDTH = 1280;
    static final int BLACK_HOLE_TEXTURE_HEIGHT = 853;
    static final int STAR_MAP_TEXTURE_WIDTH = 1734;
    static final int STAR_MAP_TEXTURE_HEIGHT = 907;

    static final int WIDTH = 324;
    static final int MIN_WIDTH = 224;

    static final int COLOR_CYAN = 0x1DF5FF;
    static final int COLOR_STAR_WHITE = 0xEFFBFF;
    static final int COLOR_ROYAL_BLUE = 0x2E7BFF;
    static final int COLOR_ICE_AZURE = 0x62E8FF;
    static final int COLOR_ASTRO_BLUE = 0x4EA8FF;
    static final int COLOR_BLACKBODY_GOLD = 0xFFB84D;
    static final int COLOR_SUBTEXT = 0x9AD8FF;

    static final int[] STELLAR_SPECTRUM = new int[]{
            COLOR_CYAN, COLOR_STAR_WHITE, COLOR_ICE_AZURE, COLOR_ASTRO_BLUE, 0x99F8FF, COLOR_ROYAL_BLUE
    };
    static final int[] SKILL_COLOR_POOL = new int[]{
            COLOR_CYAN, COLOR_STAR_WHITE, COLOR_ICE_AZURE, COLOR_ASTRO_BLUE
    };
    static final long TITLE_CYCLE_MILLIS = 4600L;
    static final String FINAL_WEAPON_KEY = "item.annihilationbladeex.infinity_stellaris.tooltip.final_weapon";
    static final String DURABILITY_ETERNAL_KEY = "item.annihilationbladeex.infinity_stellaris.tooltip.durability.eternal";

    static final AuthorityChip[] AUTHORITY_CHIPS = new AuthorityChip[]{
            new AuthorityChip(
                    "auth:flight",
                    "item.annihilationbladeex.infinity_stellaris.tooltip.chip.flight",
                    "item.annihilationbladeex.infinity_stellaris.tooltip.note.authority.flight",
                    COLOR_ASTRO_BLUE
            ),
            new AuthorityChip(
                    "auth:invulnerable",
                    "item.annihilationbladeex.infinity_stellaris.tooltip.chip.invulnerable",
                    "item.annihilationbladeex.infinity_stellaris.tooltip.note.authority.invulnerable",
                    COLOR_STAR_WHITE
            ),
            new AuthorityChip(
                    "auth:kill_fallback",
                    "item.annihilationbladeex.infinity_stellaris.tooltip.chip.kill_fallback",
                    "item.annihilationbladeex.infinity_stellaris.tooltip.note.authority.kill_fallback",
                    COLOR_ICE_AZURE
            ),
            new AuthorityChip(
                    "auth:ritual_forged",
                    "item.annihilationbladeex.infinity_stellaris.tooltip.chip.ritual_forged",
                    "item.annihilationbladeex.infinity_stellaris.tooltip.note.authority.ritual_forged",
                    COLOR_BLACKBODY_GOLD
            ),
            new AuthorityChip(
                    "auth:fullbright",
                    "item.annihilationbladeex.infinity_stellaris.tooltip.chip.fullbright",
                    "item.annihilationbladeex.infinity_stellaris.tooltip.note.authority.fullbright",
                    COLOR_CYAN
            )
    };

    static float activeMasterAlpha = 1.0F;

    static ItemStack cachedEnchantStack = ItemStack.EMPTY;
    static ItemEnchantments cachedEnchantments = null;
    static String cachedEnchantLang = "";
    static List<EnchantmentLine> cachedEnchantmentLines = null;
    static ItemStack cachedPreviewBlade = ItemStack.EMPTY;

    private InfinityStellarisTooltipRenderer() {
    }

    public record ComputedLayout(
            StellarisStickyTooltipController.PinnedGeometry geometry,
            int contentWidth,
            List<SkillChip> skillChips,
            int skillColumns,
            int skillBlockHeight,
            List<EnchantmentLine> enchantments,
            int enchantRowHeight
    ) {
    }

    public static ComputedLayout computeLayout(
            int screenWidth,
            int screenHeight,
            Font font,
            ItemStack stack,
            int mouseX,
            int mouseY
    ) {
        int width = Math.min(WIDTH, Math.max(MIN_WIDTH, screenWidth - 18));
        int contentWidth = width - 24;

        List<SkillChip> skillChips = InfinityStellarisTooltipContent.readActiveSkillChips(stack);
        int skillColumns = InfinityStellarisTooltipContent.resolveSkillColumns(font, skillChips, contentWidth);
        int skillRows = skillChips.isEmpty() ? 1 : (skillChips.size() + skillColumns - 1) / skillColumns;
        int skillBlockHeight = skillRows * 14 + 6;

        List<EnchantmentLine> enchantments = InfinityStellarisTooltipContent.getEnchantments(stack);
        int enchantRows = (enchantments.size() + 1) / 2;
        int enchantRowHeight = screenHeight < 300 ? 9 : 10;
        int rawHeight = 166 + skillBlockHeight + Math.max(1, enchantRows) * enchantRowHeight;
        int height = Math.min(rawHeight, Math.max(198, screenHeight - 12));

        LiquidGlassTooltipPass.DebugPreviewMode previewMode = LiquidGlassTooltipPass.INSTANCE.debugPreviewMode();
        boolean glassEligible = LiquidGlassTooltipPass.INSTANCE.canRender();
        EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
        boolean podSlotEnabled = cfg.tooltipBlackHolePreviewEnabled() || StellarisTooltipArtTextures.INSTANCE.blackHoleArtReady() || previewMode == LiquidGlassTooltipPass.DebugPreviewMode.ART;

        float podOuterR = screenWidth >= 560 ? 54.0F : (screenWidth >= 460 ? 48.0F : 44.0F);
        float podGap = 4.5F;
        float sminBridge = 26.0F;
        float dualTotalW = width + podGap + podOuterR * 2.0F;
        boolean allowDual = glassEligible
                && podSlotEnabled
                && previewMode != LiquidGlassTooltipPass.DebugPreviewMode.COMPACT
                && screenWidth >= Math.ceil(dualTotalW + 20.0F)
                && height >= Math.ceil(podOuterR * 2.0F + 20.0F);

        int safePadX = allowDual ? 10 : Math.max(6, Math.min(20, (screenWidth - width) / 2 - 4));
        int safePadY = Math.max(8, Math.min(20, (screenHeight - height) / 2 - 4));

        int x;
        int y = mouseY - 14;
        boolean podOnRight = true;
        if (allowDual) {
            int rightX = mouseX + 12;
            if (rightX + Math.ceil(dualTotalW) <= screenWidth - safePadX) {
                x = rightX;
                podOnRight = true;
            } else {
                int leftX = mouseX - width - 16;
                if (leftX - Math.ceil(podGap + podOuterR * 2.0F) >= safePadX) {
                    x = leftX;
                    podOnRight = false;
                } else {
                    podOnRight = (mouseX <= screenWidth / 2);
                    if (podOnRight) {
                        int maxMainX = Math.max(safePadX, screenWidth - safePadX - (int) Math.ceil(dualTotalW));
                        x = Mth.clamp(rightX, safePadX, maxMainX);
                    } else {
                        int minMainX = safePadX + (int) Math.ceil(podGap + podOuterR * 2.0F);
                        int maxMainX = Math.max(minMainX, screenWidth - safePadX - width);
                        x = Mth.clamp(leftX, minMainX, maxMainX);
                    }
                }
            }
        } else {
            x = mouseX + 12;
            if (x + width > screenWidth - safePadX) {
                x = mouseX - width - 18;
            }
            x = Mth.clamp(x, safePadX, Math.max(safePadX, screenWidth - width - safePadX));
        }

        if (y + height > screenHeight - safePadY) {
            y = screenHeight - height - safePadY;
        }
        y = Mth.clamp(y, safePadY, Math.max(safePadY, screenHeight - height - safePadY));

        float podCenterX;
        float podCenterY;
        float podInnerR;
        boolean embeddedSkylight = false;
        if (allowDual) {
            podCenterX = podOnRight ? (x + width + podGap + podOuterR) : (x - podGap - podOuterR);
            podCenterY = y + podOuterR + 12.0F;
            podInnerR = podOuterR - 10.5F;
        } else {
            embeddedSkylight = glassEligible && podSlotEnabled;
            podOuterR = 0.0F;
            podInnerR = 18.5F;
            podCenterX = x + width - 30.0F;
            podCenterY = y + 29.0F;
        }

        StellarisStickyTooltipController.PinnedGeometry geom = new StellarisStickyTooltipController.PinnedGeometry(
                x, y, width, height, screenWidth, screenHeight,
                allowDual, podOnRight, embeddedSkylight, podSlotEnabled,
                podCenterX, podCenterY, podOuterR, podInnerR, sminBridge
        );
        return new ComputedLayout(geom, contentWidth, skillChips, skillColumns, skillBlockHeight, enchantments, enchantRowHeight);
    }

    public static void render(
            GuiGraphicsExtractor graphics, Font font, ItemStack stack, List<Component> vanillaLines, int mouseX, int mouseY
    ) {
        ComputedLayout layout = computeLayout(graphics.guiWidth(), graphics.guiHeight(), font, stack, mouseX, mouseY);
        boolean liveBh = EngineConfigSnapshot.current().tooltipBlackHolePreviewEnabled();
        StellarisStickyTooltipController.FrameInteraction interaction = StellarisStickyTooltipController.INSTANCE.snapshotInteraction(liveBh);
        renderWithLayout(graphics, font, stack, vanillaLines, layout, mouseX, mouseY, interaction);
    }

    public static void renderPinned(
            GuiGraphicsExtractor graphics,
            Font font,
            ItemStack stack,
            List<Component> vanillaLines,
            StellarisStickyTooltipController.PinnedGeometry lockedGeom,
            int mouseX,
            int mouseY,
            StellarisStickyTooltipController.FrameInteraction interaction
    ) {
        int width = lockedGeom.mainW();
        int contentWidth = width - 24;
        List<SkillChip> skillChips = InfinityStellarisTooltipContent.readActiveSkillChips(stack);
        int skillColumns = InfinityStellarisTooltipContent.resolveSkillColumns(font, skillChips, contentWidth);
        int skillRows = skillChips.isEmpty() ? 1 : (skillChips.size() + skillColumns - 1) / skillColumns;
        int skillBlockHeight = skillRows * 14 + 6;
        List<EnchantmentLine> enchantments = InfinityStellarisTooltipContent.getEnchantments(stack);
        int enchantRowHeight = graphics.guiHeight() < 300 ? 9 : 10;
        ComputedLayout layout = new ComputedLayout(
                lockedGeom, contentWidth, skillChips, skillColumns, skillBlockHeight, enchantments, enchantRowHeight
        );
        renderWithLayout(graphics, font, stack, vanillaLines, layout, mouseX, mouseY, interaction);
    }

    public static void renderWithLayout(
            GuiGraphicsExtractor graphics,
            Font font,
            ItemStack stack,
            List<Component> vanillaLines,
            ComputedLayout layout,
            int mouseX,
            int mouseY,
            StellarisStickyTooltipController.FrameInteraction interaction
    ) {
        float masterAlpha = Mth.clamp(interaction.visibilityAlpha(), 0.0F, 1.0F);
        if (masterAlpha <= 0.002F) {
            return;
        }

        StellarisStickyTooltipController.PinnedGeometry g = layout.geometry();
        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        int x = g.mainX();
        int y = g.mainY();
        int width = g.mainW();
        int height = g.mainH();
        float time = (float) (System.currentTimeMillis() % 120000L) / 1000.0F;
        StellarisTooltipShowcaseController.ShowcaseState showcase =
                interaction.showcase() != null ? interaction.showcase() : StellarisTooltipShowcaseController.ShowcaseState.IDLE;
        float driftY = (1.0F - masterAlpha) * 4.5F;
        float shakeX = showcase.panelShakeX();
        float shakeY = showcase.panelShakeY();
        float totalTx = shakeX;
        float totalTy = driftY + shakeY;

        EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
        LiquidGlassTooltipPass.DebugPreviewMode previewMode = LiquidGlassTooltipPass.INSTANCE.debugPreviewMode();
        boolean glassEligible = LiquidGlassTooltipPass.INSTANCE.canRender();
        boolean starMapInterlayer = resolveStarMapInterlayerEnabled(previewMode, cfg);
        boolean liveBlackHoleAllowed = cfg.tooltipBlackHolePreviewEnabled() && previewMode != LiquidGlassTooltipPass.DebugPreviewMode.ART;

        StellarisTooltipShowcaseController showcaseCtrl = StellarisTooltipShowcaseController.INSTANCE;
        showcaseCtrl.updateHover(interaction.pinned(), mouseX, mouseY);
        if (interaction.pinned()) {
            showcaseCtrl.beginHitRegistration();
            if (g.blackHoleEnabled()) {
                float podHitR = g.dualBodyPod() ? g.podOuterRadius() : (g.podInnerRadius() + 4.5F);
                showcaseCtrl.registerPodHit(g.podCenterX(), g.podCenterY(), podHitR);
            }
        }

        activeMasterAlpha = masterAlpha;
        graphics.pose().pushMatrix();
        if (Math.abs(totalTx) > 0.01F || Math.abs(totalTy) > 0.01F) {
            graphics.pose().translate(totalTx, totalTy);
        }
        try {
            if (glassEligible) {
                // 若外域大浑天仪着色器未就绪，则在独立玻璃 Stratum 之前以纯原生 2D 矢量兜底绘制透明浑天仪，使其进入 Pass 0 抓屏折射
                if (starMapInterlayer && !EngineShaders.tooltipArmillaryReady()) {
                    renderTransparentArmillaryBackdrop(
                            graphics, x + width * 0.5F, y + height * 0.5F, width, height, screenWidth, screenHeight,
                            time, interaction.armillaryExpand()
                    );
                }

                // 切分独立 Stratum：前置挂接 Pass -2..4（剧场流星 + 浑天仪 + 液态玻璃 + 黑洞 + 法则后处理），后置挂接 Pass 5（顶层瞬间光效）
                graphics.nextStratum();
                final float capturedTx = graphics.pose().m20();
                final float capturedTy = graphics.pose().m21();
                final LiquidGlassTooltipPass.LayoutSpec activeGlassSpec = new LiquidGlassTooltipPass.LayoutSpec(
                        x, y, width, height,
                        g.dualBodyPod(), g.blackHoleEnabled(), liveBlackHoleAllowed, starMapInterlayer,
                        g.podCenterX(), g.podCenterY(), g.podOuterRadius(), g.podInnerRadius(), g.sminBridgeGuiPx(),
                        mouseX, mouseY,
                        screenWidth, screenHeight,
                        time,
                        interaction.pinProgress(), interaction.pinned(), interaction.pinFlash(),
                        interaction.armillaryExpand(),
                        interaction.theaterAlpha(), interaction.podCaptureFlash(),
                        interaction.artPodBlend(), interaction.podTiltMultiplier(), interaction.podZoom(),
                        interaction.starRotRad(),
                        interaction.armSpinOffsetRad(),
                        interaction.bhClockSec(),
                        masterAlpha,
                        showcase,
                        interaction.rippleGuiXyAgeAmp(), interaction.rippleCount(),
                        interaction.meteorGuiPacked(), interaction.meteorCount()
                );

                EngineGuiBridge.GuiGlPass afterPass = showcase.topOverlayIntensity() > 0.004F
                        ? afterCtx -> LiquidGlassTooltipPass.INSTANCE.executeAfterText(afterCtx, activeGlassSpec, capturedTx, capturedTy)
                        : null;
                EngineGuiBridge.registerStratumPasses(
                        graphics,
                        beforeCtx -> LiquidGlassTooltipPass.INSTANCE.executeBeforeText(beforeCtx, activeGlassSpec, capturedTx, capturedTy),
                        afterPass
                );

                InfinityStellarisTooltipContent.renderContent(
                        graphics, font, stack, vanillaLines, layout.skillChips(), layout.skillColumns(), layout.skillBlockHeight(),
                        layout.enchantments(), x, y, width, height, layout.contentWidth(), layout.enchantRowHeight(), time,
                        true, g.embeddedSkylight(), interaction.pinned(), showcase
                );
                if (interaction.readoutReveal() > 0.005F) {
                    InfinityStellarisTooltipContent.renderFloatingReadoutBar(
                            graphics, font, g, screenWidth, screenHeight, capturedTx, capturedTy, time, true, masterAlpha,
                            interaction.readoutReveal(), interaction.podZoom(), liveBlackHoleAllowed
                    );
                }
            } else {
                // 经典星海古仪无损回退路径（100% 原生 GuiGraphicsExtractor）
                int marginX = Math.max(0, Math.min(26, (screenWidth - width) / 2 - 4));
                int marginY = Math.max(0, Math.min(24, (screenHeight - height) / 2 - 4));
                InfinityStellarisTooltipChrome.renderClassicAstralFrame(
                        graphics, x, y, width, height, screenWidth, screenHeight, marginX, marginY, time, totalTy, interaction
                );
                graphics.nextStratum();
                InfinityStellarisTooltipContent.renderContent(
                        graphics, font, stack, vanillaLines, layout.skillChips(), layout.skillColumns(), layout.skillBlockHeight(),
                        layout.enchantments(), x, y, width, height, layout.contentWidth(), layout.enchantRowHeight(), time,
                        false, false, interaction.pinned(), showcase
                );
                if (interaction.readoutReveal() > 0.005F) {
                    InfinityStellarisTooltipContent.renderFloatingReadoutBar(
                            graphics, font, g, screenWidth, screenHeight, totalTx, totalTy, time, false, masterAlpha,
                            interaction.readoutReveal(), interaction.podZoom(), liveBlackHoleAllowed
                    );
                }
            }
        } finally {
            graphics.pose().popMatrix();
            activeMasterAlpha = 1.0F;
        }
    }

    static boolean resolveStarMapInterlayerEnabled(
            LiquidGlassTooltipPass.DebugPreviewMode previewMode,
            EngineConfigSnapshot cfg
    ) {
        if (previewMode == LiquidGlassTooltipPass.DebugPreviewMode.PURE) {
            return false;
        }
        if (previewMode == LiquidGlassTooltipPass.DebugPreviewMode.DUAL
                || previewMode == LiquidGlassTooltipPass.DebugPreviewMode.COMPACT
                || previewMode.isPinnedPreview()) {
            return true;
        }
        return cfg.tooltipVisualStyle() == ModConfig.TooltipVisualStyle.LIQUID_GLASS_STAR_MAP;
    }

    public static void renderDebugPreview(GuiGraphicsExtractor graphics) {
        LiquidGlassTooltipPass.DebugPreviewMode mode = LiquidGlassTooltipPass.INSTANCE.debugPreviewMode();
        if (mode == LiquidGlassTooltipPass.DebugPreviewMode.OFF) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null || mc.getWindow() == null) {
            return;
        }
        ItemStack previewStack = createPreviewBladeStack(mc);
        int guiW = graphics.guiWidth();
        int guiH = graphics.guiHeight();
        int mx = guiW / 2 - 170;
        int my = guiH / 2 - 96;
        if (mc.mouseHandler != null) {
            int winW = Math.max(1, mc.getWindow().getScreenWidth());
            int winH = Math.max(1, mc.getWindow().getScreenHeight());
            mx = Mth.clamp((int) (mc.mouseHandler.xpos() * guiW / (double) winW), 24, Math.max(24, guiW - 24));
            my = Mth.clamp((int) (mc.mouseHandler.ypos() * guiH / (double) winH), 24, Math.max(24, guiH - 24));
        }
        boolean centerAnchor = mode.isPinnedPreview();
        int layoutAnchorX = centerAnchor ? Math.max(24, guiW / 2 - 210) : mx;
        int layoutAnchorY = centerAnchor ? Math.max(24, guiH / 2 - 108) : my;

        ComputedLayout layout = computeLayout(guiW, guiH, mc.font, previewStack, layoutAnchorX, layoutAnchorY);
        StellarisStickyTooltipController.PinnedGeometry g = layout.geometry();
        boolean liveBh = EngineConfigSnapshot.current().tooltipBlackHolePreviewEnabled()
                && mode != LiquidGlassTooltipPass.DebugPreviewMode.ART;
        StellarisStickyTooltipController.FrameInteraction interaction = StellarisStickyTooltipController.INSTANCE.buildDebugInteraction(
                mode, g, mx, my, liveBh
        );
        renderWithLayout(graphics, mc.font, previewStack, List.of(previewStack.getHoverName()), layout, mx, my, interaction);
    }

    static ItemStack createPreviewBladeStack(Minecraft mc) {
        if (mc.player != null) {
            ItemStack held = mc.player.getMainHandItem();
            if (InfinityStellarisItemSupport.isInfinityStellaris(held)) {
                return held;
            }
        }
        if (!cachedPreviewBlade.isEmpty()) {
            return cachedPreviewBlade;
        }
        ItemStack stack = InfinityStellarisDefinitions.createStack(mc.level);
        SlashBladeStateSupport.state(stack).ifPresent(state -> {
            state.setProudSoulCount(128000);
            state.setKillCount(9999);
            state.setRefine(256);
            state.setBaseAttackModifier(InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER);
        });
        stack.set(DataComponents.CUSTOM_NAME, Component.translatable("item.annihilationbladeex.infinity_stellaris"));
        cachedPreviewBlade = stack;
        return stack;
    }

    static void renderTransparentArmillaryBackdrop(
            GuiGraphicsExtractor graphics,
            float cx,
            float cy,
            int panelW,
            int panelH,
            int screenWidth,
            int screenHeight,
            float time,
            float expand
    ) {
        float t = Mth.clamp(expand, 0.0F, 1.0F);
        float smoothT = t * t * (3.0F - 2.0F * t);
        float alphaMul = 0.16F + 0.64F * smoothT;
        float radius = Math.max(panelW, panelH) * (0.55F + 0.085F * smoothT) + 6.0F;

        graphics.enableScissor(0, 0, screenWidth, screenHeight);
        try {
            InfinityStellarisTooltipChrome.drawOuterArmillaryScaled(graphics, cx, cy, radius, time, alphaMul);
        } finally {
            graphics.disableScissor();
        }
    }

    record AuthorityChip(String id, String key, String noteKey, int color) {
    }

    record SkillChip(Identifier effectId, boolean slashArt, Component label, int color) {
    }

    record StatCell(String id, String labelKey, String noteKey, String value, int color) {
    }

    record EnchantmentLine(String registryId, String sortKey, String text) {
    }

    record BladeStats(int proudSoul, int killCount, int refine, float baseAttack) {
    }

    record Point2(float x, float y) {
    }
}
