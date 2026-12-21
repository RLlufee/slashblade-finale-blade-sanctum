package qwq.qingyi.annihilationblade.client.infinity_stellaris;

import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.registry.SlashArtsRegistry;
import mods.flammpfeil.slashblade.registry.SpecialEffectsRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.StellarisStickyTooltipController;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.StellarisTooltipShowcaseController;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;
import qwq.qingyi.annihilationblade.infinity_stellaris.InfinityStellarisDefinitions;

/**
 * 无尽星空 Tooltip 文本内容排版、芯片/属性/附魔面板、底部悬浮读数条与拔刀剑数据读取器
 * （MC 26.1.2 {@link GuiGraphicsExtractor} + {@link SlashBladeStateSupport} 适配版）。
 */
final class InfinityStellarisTooltipContent {
    private InfinityStellarisTooltipContent() {
    }

    static void renderContent(
            GuiGraphicsExtractor graphics,
            Font font,
            ItemStack stack,
            List<Component> vanillaLines,
            List<InfinityStellarisTooltipRenderer.SkillChip> skillChips,
            int skillColumns,
            int skillBlockHeight,
            List<InfinityStellarisTooltipRenderer.EnchantmentLine> enchantments,
            int x,
            int y,
            int width,
            int height,
            int contentWidth,
            int enchantRowHeight,
            float time,
            boolean liquidGlassActive,
            boolean embeddedSkylight,
            boolean pinned,
            StellarisTooltipShowcaseController.ShowcaseState showcase
    ) {
        int center = embeddedSkylight ? (x + (width - 34) / 2) : (x + width / 2);
        Component itemName = vanillaLines.isEmpty() ? stack.getHoverName() : vanillaLines.get(0);
        drawGlowText(graphics, font, itemName, center - font.width(itemName) / 2, y + 8, InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, InfinityStellarisTooltipRenderer.COLOR_CYAN);
        MutableComponent title = buildSpectralTitle(time);
        drawGlowText(graphics, font, title, center - font.width(title) / 2, y + 20, InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE);
        drawFadedCenteredString(
                graphics,
                font,
                Component.translatable("item.annihilationbladeex.infinity_stellaris.tooltip.subtitle"),
                center, y + 34, InfinityStellarisTooltipRenderer.COLOR_SUBTEXT
        );

        if (liquidGlassActive) {
            InfinityStellarisTooltipChrome.drawCornerCalipers(graphics, x + 2, y + 2, width - 4, height - 4, time);
            drawBladeIconMedallion(graphics, x + 21.0F, y + 21.0F, time);
        }

        if (InfinityStellarisTooltipRenderer.activeMasterAlpha >= 0.14F) {
            float iconT = Mth.clamp((InfinityStellarisTooltipRenderer.activeMasterAlpha - 0.14F) / 0.80F, 0.0F, 1.0F);
            float iconScale = 0.62F + 0.38F * (iconT * iconT * (3.0F - 2.0F * iconT));
            graphics.pose().pushMatrix();
            graphics.pose().translate(x + 21.0F, y + 21.0F);
            if (iconScale < 0.999F) {
                graphics.pose().scale(iconScale, iconScale);
            }
            try {
                graphics.item(stack, -8, -8);
            } finally {
                graphics.pose().popMatrix();
            }
        }

        int cursorY = y + 51;
        drawSectionTitle(
                graphics, font, x + 12, cursorY, contentWidth,
                Component.translatable("item.annihilationbladeex.infinity_stellaris.tooltip.section.authority"), time, liquidGlassActive
        );
        cursorY += 13;
        drawAuthorityChips(graphics, font, x + 12, cursorY, contentWidth, time, liquidGlassActive, pinned);
        cursorY += 17;

        drawSectionTitle(
                graphics, font, x + 12, cursorY, contentWidth,
                Component.translatable("item.annihilationbladeex.infinity_stellaris.tooltip.section.attributes"), time + 0.45F, liquidGlassActive
        );
        cursorY += 13;
        drawStats(graphics, font, stack, x + 12, cursorY, contentWidth, time, liquidGlassActive, pinned, showcase.soulCaptureGlow());
        cursorY += 25;

        drawSectionTitle(
                graphics, font, x + 12, cursorY, contentWidth,
                Component.translatable("item.annihilationbladeex.infinity_stellaris.tooltip.section.effects"), time + 0.9F, liquidGlassActive
        );
        cursorY += 13;
        drawSkillChips(graphics, font, x + 12, cursorY, contentWidth, skillChips, skillColumns, time, liquidGlassActive, pinned);
        cursorY += skillBlockHeight;

        int remainingHeight = height - (cursorY - y) - 10;
        if (remainingHeight > 18) {
            drawSectionTitle(
                    graphics, font, x + 12, cursorY, contentWidth,
                    Component.translatable("item.annihilationbladeex.infinity_stellaris.tooltip.section.enchantments"), time + 1.35F, liquidGlassActive
            );
            cursorY += 13;
            drawEnchantments(
                    graphics, font, x + 12, cursorY, contentWidth, height - (cursorY - y) - 10, enchantRowHeight, enchantments, time, liquidGlassActive, pinned
            );
        }

        int pulse = (int) ((contentWidth - 2) * (0.5F + 0.5F * Mth.sin(time * 2.1F)));
        graphics.fill(x + 13, y + height - 7, x + width - 13, y + height - 6, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_CYAN, 0.34F));
        graphics.fill(x + 13, y + height - 7, x + 13 + pulse, y + height - 6, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.85F));
    }

    static void drawBladeIconMedallion(GuiGraphicsExtractor graphics, float cx, float cy, float time) {
        InfinityStellarisTooltipChrome.drawCircle(graphics, cx, cy, 12.2F, time * 0.45F, 28, 0.55F, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_CYAN, 0.46F));
        InfinityStellarisTooltipChrome.drawCircle(graphics, cx, cy, 10.2F, -time * 0.32F, 24, 0.40F, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE, 0.42F));
        for (int i = 0; i < 4; i++) {
            float ang = time * 0.45F + i * Mth.HALF_PI;
            InfinityStellarisTooltipRenderer.Point2 inner = InfinityStellarisTooltipChrome.radialPoint(cx, cy, 10.8F, ang);
            InfinityStellarisTooltipRenderer.Point2 outer = InfinityStellarisTooltipChrome.radialPoint(cx, cy, 13.6F, ang);
            int c = InfinityStellarisTooltipChrome.withAlpha(i % 2 == 0 ? InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD : InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.78F);
            InfinityStellarisTooltipChrome.drawBeam(graphics, inner.x(), inner.y(), outer.x(), outer.y(), 0.62F, c, c);
        }
    }

    static void drawSectionTitle(
            GuiGraphicsExtractor graphics, Font font, int x, int y, int width, Component title, float phase, boolean glassMode
    ) {
        int accent = InfinityStellarisTooltipChrome.sampleSpectrum(phase * 1.1F);
        int railWidth = Math.max(46, Math.round(width * 0.64F));
        float pulsePhase = 0.5F + 0.5F * Mth.sin(phase * 2.2F);
        int pulseWidth = Math.max(18, Math.round(railWidth * (0.24F + pulsePhase * 0.34F)));
        graphics.fill(x, y + 10, x + railWidth, y + 11, InfinityStellarisTooltipChrome.withAlpha(accent, glassMode ? 0.24F : 0.28F));
        graphics.fill(x, y + 10, x + pulseWidth, y + 11, InfinityStellarisTooltipChrome.withAlpha(accent, 0.85F));
        drawFadedString(graphics, font, title, x + 2, y, 0xF5000000 | InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, glassMode);
    }

    static void drawAuthorityChips(
            GuiGraphicsExtractor graphics, Font font, int x, int y, int width, float time, boolean glassMode, boolean pinned
    ) {
        int gap = 3;
        int chipWidth = (width - gap * (InfinityStellarisTooltipRenderer.AUTHORITY_CHIPS.length - 1)) / InfinityStellarisTooltipRenderer.AUTHORITY_CHIPS.length;
        StellarisTooltipShowcaseController sc = StellarisTooltipShowcaseController.INSTANCE;
        for (int i = 0; i < InfinityStellarisTooltipRenderer.AUTHORITY_CHIPS.length; i++) {
            InfinityStellarisTooltipRenderer.AuthorityChip chip = InfinityStellarisTooltipRenderer.AUTHORITY_CHIPS[i];
            int cx = x + i * (chipWidth + gap);
            Component labelComp = Component.translatable(chip.key());
            boolean hovered = pinned && sc.isHovered(chip.id());
            if (pinned) {
                sc.registerRectHit(
                        cx, y, chipWidth, 12,
                        StellarisTooltipShowcaseController.HitKind.AUTHORITY,
                        chip.id(), labelComp.getString(), chip.color(), chip.noteKey(), null, false
                );
            }
            drawSmallChip(
                    graphics, font, cx, y, chipWidth, 12,
                    labelComp, chip.color(), time + i * 0.31F, glassMode, hovered, false, false
            );
        }
    }

    static void drawStats(
            GuiGraphicsExtractor graphics, Font font, ItemStack stack, int x, int y, int width, float time, boolean glassMode,
            boolean pinned, float soulCaptureGlow
    ) {
        InfinityStellarisTooltipRenderer.BladeStats stats = readBladeStats(stack);
        InfinityStellarisTooltipRenderer.StatCell[] cells = new InfinityStellarisTooltipRenderer.StatCell[]{
                new InfinityStellarisTooltipRenderer.StatCell("stat:kills", "item.annihilationbladeex.infinity_stellaris.tooltip.stat.kills",
                        "item.annihilationbladeex.infinity_stellaris.tooltip.note.stat.kills", formatNumber(stats.killCount()), InfinityStellarisTooltipRenderer.COLOR_CYAN),
                new InfinityStellarisTooltipRenderer.StatCell("stat:souls", "item.annihilationbladeex.infinity_stellaris.tooltip.stat.souls",
                        "item.annihilationbladeex.infinity_stellaris.tooltip.note.stat.souls", formatNumber(stats.proudSoul()), InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD),
                new InfinityStellarisTooltipRenderer.StatCell("stat:refine", "item.annihilationbladeex.infinity_stellaris.tooltip.stat.refine",
                        "item.annihilationbladeex.infinity_stellaris.tooltip.note.stat.refine", formatNumber(stats.refine()), InfinityStellarisTooltipRenderer.COLOR_ASTRO_BLUE),
                new InfinityStellarisTooltipRenderer.StatCell("stat:attack", "item.annihilationbladeex.infinity_stellaris.tooltip.stat.attack",
                        "item.annihilationbladeex.infinity_stellaris.tooltip.note.stat.attack", formatAttack(stats.baseAttack()), InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE),
                new InfinityStellarisTooltipRenderer.StatCell("stat:durability", "item.annihilationbladeex.infinity_stellaris.tooltip.stat.durability",
                        "item.annihilationbladeex.infinity_stellaris.tooltip.note.stat.durability", I18n.get(InfinityStellarisTooltipRenderer.DURABILITY_ETERNAL_KEY), InfinityStellarisTooltipRenderer.COLOR_ICE_AZURE)
        };
        int gap = 3;
        int cellWidth = (width - gap * (cells.length - 1)) / cells.length;
        StellarisTooltipShowcaseController sc = StellarisTooltipShowcaseController.INSTANCE;
        for (int i = 0; i < cells.length; i++) {
            InfinityStellarisTooltipRenderer.StatCell cell = cells[i];
            int cx = x + i * (cellWidth + gap);
            boolean hovered = pinned && sc.isHovered(cell.id());
            if (pinned) {
                sc.registerRectHit(
                        cx, y, cellWidth, 20,
                        StellarisTooltipShowcaseController.HitKind.STAT,
                        cell.id(), Component.translatable(cell.labelKey()).getString(), cell.color(), cell.noteKey(), null, false
                );
            }
            float resonanceGlow = (i == 1) ? soulCaptureGlow : 0.0F;
            drawStatCell(graphics, font, cx, y, cellWidth, 20, cell, time + i * 0.27F, glassMode, hovered, resonanceGlow);
        }
    }

    static void drawSkillChips(
            GuiGraphicsExtractor graphics,
            Font font,
            int x,
            int y,
            int width,
            List<InfinityStellarisTooltipRenderer.SkillChip> chips,
            int columns,
            float time,
            boolean glassMode,
            boolean pinned
    ) {
        if (chips.isEmpty()) {
            drawSmallChip(graphics, font, x, y, width, 12, Component.literal("—"), InfinityStellarisTooltipRenderer.COLOR_ASTRO_BLUE, time, glassMode, false, false, false);
            return;
        }
        int gap = 4;
        int chipWidth = (width - gap * (columns - 1)) / columns;
        StellarisTooltipShowcaseController sc = StellarisTooltipShowcaseController.INSTANCE;
        for (int i = 0; i < chips.size(); i++) {
            int col = i % columns;
            int row = i / columns;
            InfinityStellarisTooltipRenderer.SkillChip chip = chips.get(i);
            int cx = x + col * (chipWidth + gap);
            int cy = y + row * 14;
            String hitId = "law:" + i + ":" + (chip.effectId() != null ? chip.effectId().toString() : "unknown");
            boolean hovered = pinned && sc.isHovered(hitId);
            boolean casting = pinned && sc.isEffectActive(chip.effectId());
            if (pinned) {
                String plain = ChatFormatting.stripFormatting(chip.label().getString());
                sc.registerRectHit(
                        cx, cy, chipWidth, 12,
                        StellarisTooltipShowcaseController.HitKind.LAW,
                        hitId, plain == null ? "" : plain, chip.color(),
                        StellarisTooltipShowcaseController.noteKeyForLaw(chip.effectId()),
                        chip.effectId(), chip.slashArt()
                );
            }
            drawSmallChip(
                    graphics, font, cx, cy, chipWidth, 12,
                    chip.label(), chip.color(), time + i * 0.42F, glassMode, hovered, casting, pinned
            );
        }
    }

    static void drawEnchantments(
            GuiGraphicsExtractor graphics,
            Font font,
            int x,
            int y,
            int width,
            int height,
            int rowHeight,
            List<InfinityStellarisTooltipRenderer.EnchantmentLine> enchantments,
            float time,
            boolean glassMode,
            boolean pinned
    ) {
        if (enchantments.isEmpty() || height <= 8) {
            return;
        }

        int columns = 2;
        int gap = 5;
        int colWidth = (width - gap) / columns;
        int rows = Math.min((enchantments.size() + 1) / 2, Math.max(1, height / rowHeight));
        int boxBottom = y + rows * rowHeight + 4;
        if (glassMode) {
            graphics.fillGradient(x, y - 2, x + width, boxBottom, InfinityStellarisTooltipChrome.scaleArgb(0x3A040C20), InfinityStellarisTooltipChrome.scaleArgb(0x26020816));
            graphics.fill(x, y - 2, x + width, y - 1, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipChrome.sampleSpectrum(time * 0.75F), 0.72F));
            graphics.fill(x, boxBottom - 1, x + width, boxBottom, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_CYAN, 0.16F));
        } else {
            graphics.fill(x, y - 2, x + width, boxBottom, InfinityStellarisTooltipChrome.scaleArgb(0x82020716));
            graphics.fill(x, y - 2, x + width, y - 1, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipChrome.sampleSpectrum(time * 0.75F), 0.78F));
        }
        StellarisTooltipShowcaseController sc = StellarisTooltipShowcaseController.INSTANCE;
        for (int i = 0; i < enchantments.size() && i < rows * columns; i++) {
            int col = i % columns;
            int row = i / columns;
            InfinityStellarisTooltipRenderer.EnchantmentLine line = enchantments.get(i);
            int entryX = x + col * (colWidth + gap);
            int entryY = y + row * rowHeight;
            int color = InfinityStellarisTooltipChrome.sampleSpectrum(time * 0.55F + i * 0.37F);
            String hitId = "ench:" + i + ":" + line.registryId();
            boolean hovered = pinned && sc.isHovered(hitId);
            if (pinned) {
                sc.registerRectHit(
                        entryX, entryY, colWidth, rowHeight,
                        StellarisTooltipShowcaseController.HitKind.ENCHANT,
                        hitId, line.text(), color,
                        StellarisTooltipShowcaseController.noteKeyForEnchantment(line.registryId()),
                        null, false
                );
            }
            if (hovered) {
                graphics.fillGradient(entryX, entryY, entryX + colWidth, entryY + rowHeight, InfinityStellarisTooltipChrome.withAlpha(color, 0.18F), InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE, 0.06F));
                graphics.fill(entryX, entryY + 1, entryX + 1, entryY + rowHeight - 1, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.92F));
            }
            int railWidth = hovered ? Math.max(36, Math.round(colWidth * 0.90F)) : Math.max(28, Math.round(colWidth * 0.66F));
            int pulseWidth = Math.max(
                    16, Math.round(railWidth * (0.28F + 0.36F * (0.5F + 0.5F * Mth.sin(time * (hovered ? 4.2F : 2.0F) + i * 0.31F))))
            );
            graphics.fill(entryX, entryY + rowHeight - 2, entryX + railWidth, entryY + rowHeight - 1, InfinityStellarisTooltipChrome.withAlpha(color, hovered ? 0.34F : 0.18F));
            graphics.fill(entryX, entryY + rowHeight - 2, entryX + pulseWidth, entryY + rowHeight - 1, InfinityStellarisTooltipChrome.withAlpha(hovered ? InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE : color, hovered ? 0.85F : 0.44F));
            drawFadedString(graphics, font, trimToWidth(font, line.text(), colWidth - 4), entryX + 2, entryY, hovered ? InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE : 0xEAF8FF, glassMode);
        }
    }

    static void drawSmallChip(
            GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height, Component text, int rgb, float phase,
            boolean glassMode, boolean hovered, boolean activeCasting, boolean clickableHint
    ) {
        float lift = activeCasting ? 1.0F : (hovered ? 0.85F : 0.0F);
        if (glassMode) {
            int topFill = lift > 0.01F ? InfinityStellarisTooltipChrome.scaleArgb(0x6E0A1D42) : InfinityStellarisTooltipChrome.scaleArgb(0x4C051028);
            int botFill = lift > 0.01F ? InfinityStellarisTooltipChrome.scaleArgb(0x4E05112A) : InfinityStellarisTooltipChrome.scaleArgb(0x3603091A);
            graphics.fillGradient(x, y, x + width, y + height, topFill, botFill);
            int barW = (hovered || activeCasting) ? 3 : 2;
            int barCol = activeCasting ? InfinityStellarisTooltipChrome.lerpColor(rgb, InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.45F + 0.35F * (0.5F + 0.5F * Mth.sin(phase * 6.5F))) : rgb;
            graphics.fill(x, y, x + barW, y + height, InfinityStellarisTooltipChrome.withAlpha(barCol, (hovered || activeCasting) ? 0.98F : 0.88F));
            graphics.fill(x + barW, y, x + width, y + 1, InfinityStellarisTooltipChrome.withAlpha(barCol, (hovered || activeCasting) ? 0.92F : 0.62F));
            graphics.fill(x + barW, y + height - 1, x + width, y + height, InfinityStellarisTooltipChrome.withAlpha((hovered || activeCasting) ? barCol : InfinityStellarisTooltipRenderer.COLOR_CYAN, (hovered || activeCasting) ? 0.55F : 0.14F));
            if (hovered || activeCasting) {
                graphics.fill(x + width - 1, y, x + width, y + height, InfinityStellarisTooltipChrome.withAlpha(barCol, activeCasting ? 0.72F : 0.46F));
            }
            if (clickableHint && width >= 44) {
                int dotCol = InfinityStellarisTooltipChrome.withAlpha(hovered || activeCasting ? InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE : rgb, (hovered || activeCasting) ? 0.92F : 0.48F);
                graphics.fill(x + width - 4, y + height / 2 - 1, x + width - 3, y + height / 2 + 1, dotCol);
            }
        } else {
            graphics.fill(x, y, x + width, y + height, InfinityStellarisTooltipChrome.scaleArgb((hovered || activeCasting) ? 0xAE081634 : 0x92040B1C));
            graphics.fill(x, y, x + width, y + 1, InfinityStellarisTooltipChrome.withAlpha(rgb, (hovered || activeCasting) ? 0.98F : 0.82F));
            if (hovered || activeCasting) {
                graphics.fill(x, y + height - 1, x + width, y + height, InfinityStellarisTooltipChrome.withAlpha(rgb, 0.60F));
            }
        }
        int railWidth = (hovered || activeCasting) ? Math.max(18, width - 8) : Math.max(14, Math.round((width - 6) * 0.58F));
        float railSpeed = activeCasting ? 6.8F : (hovered ? 4.4F : 2.5F);
        int pulse = Math.max(8, Math.round(railWidth * (0.28F + 0.38F * (0.5F + 0.5F * Mth.sin(phase * railSpeed)))));
        graphics.fill(x + 3, y + height - 2, x + 3 + railWidth, y + height - 1, InfinityStellarisTooltipChrome.withAlpha(rgb, (hovered || activeCasting) ? 0.34F : 0.22F));
        graphics.fill(x + 3, y + height - 2, x + 3 + pulse, y + height - 1, InfinityStellarisTooltipChrome.withAlpha((hovered || activeCasting) ? InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE : rgb, (hovered || activeCasting) ? 0.92F : 0.78F));
        String plain = ChatFormatting.stripFormatting(text.getString());
        int textAvail = clickableHint ? (width - 11) : (width - 8);
        drawFadedString(graphics, font, trimToWidth(font, plain == null ? "" : plain, textAvail), x + 5, y + 2, InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, glassMode);
    }

    static void drawStatCell(
            GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height, InfinityStellarisTooltipRenderer.StatCell cell, float phase,
            boolean glassMode, boolean hovered, float soulCaptureGlow
    ) {
        int accent = cell.color();
        float goldBoost = Mth.clamp(soulCaptureGlow, 0.0F, 1.0F);
        int effAccent = goldBoost > 0.01F ? InfinityStellarisTooltipChrome.lerpColor(accent, InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD, goldBoost * 0.85F) : accent;
        if (glassMode) {
            int topFill = (hovered || goldBoost > 0.02F) ? InfinityStellarisTooltipChrome.scaleArgb(0x6C091B3D) : InfinityStellarisTooltipChrome.scaleArgb(0x50050F26);
            int botFill = (hovered || goldBoost > 0.02F) ? InfinityStellarisTooltipChrome.scaleArgb(0x4C041026) : InfinityStellarisTooltipChrome.scaleArgb(0x38030918);
            graphics.fillGradient(x, y, x + width, y + height, topFill, botFill);
            if (goldBoost > 0.02F) {
                graphics.fillGradient(x + 1, y + 1, x + width - 1, y + height - 1, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD, goldBoost * 0.24F), InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_CYAN, goldBoost * 0.06F));
            }
            graphics.fill(x, y, x + 1, y + height, InfinityStellarisTooltipChrome.withAlpha(effAccent, (hovered || goldBoost > 0.02F) ? 0.94F : 0.52F));
            graphics.fill(x, y, x + width, y + 1, InfinityStellarisTooltipChrome.withAlpha(effAccent, (hovered || goldBoost > 0.02F) ? 0.96F : 0.72F));
            graphics.fill(x + 1, y + height - 1, x + width, y + height, InfinityStellarisTooltipChrome.withAlpha((hovered || goldBoost > 0.02F) ? effAccent : InfinityStellarisTooltipRenderer.COLOR_CYAN, (hovered || goldBoost > 0.02F) ? 0.62F : 0.14F));
            if (hovered || goldBoost > 0.02F) {
                graphics.fill(x + width - 1, y, x + width, y + height, InfinityStellarisTooltipChrome.withAlpha(effAccent, 0.58F + goldBoost * 0.34F));
            }
        } else {
            graphics.fill(x, y, x + width, y + height, InfinityStellarisTooltipChrome.scaleArgb((hovered || goldBoost > 0.02F) ? 0xAA081530 : 0x94040A1A));
            graphics.fill(x, y, x + width, y + 1, InfinityStellarisTooltipChrome.withAlpha(effAccent, (hovered || goldBoost > 0.02F) ? 0.96F : 0.76F));
        }
        int railWidth = (hovered || goldBoost > 0.02F) ? Math.max(16, width - 5) : Math.max(14, Math.round((width - 4) * 0.56F));
        int pulse = Math.max(8, Math.round(railWidth * (0.28F + 0.34F * (0.5F + 0.5F * Mth.sin(phase * (hovered ? 4.0F : 2.2F))))));
        graphics.fill(x + 2, y + height - 3, x + 2 + railWidth, y + height - 2, InfinityStellarisTooltipChrome.withAlpha(effAccent, (hovered || goldBoost > 0.02F) ? 0.32F : 0.18F));
        graphics.fill(x + 2, y + height - 3, x + 2 + pulse, y + height - 2, InfinityStellarisTooltipChrome.withAlpha(goldBoost > 0.05F ? InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE : effAccent, (hovered || goldBoost > 0.02F) ? 0.94F : 0.74F));
        drawFadedString(graphics, font, trimToWidth(font, Component.translatable(cell.labelKey()).getString(), width - 4), x + 3, y + 2, goldBoost > 0.08F ? InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD : InfinityStellarisTooltipRenderer.COLOR_SUBTEXT, glassMode);
        drawFadedString(graphics, font, trimToWidth(font, cell.value(), width - 4), x + 3, y + 11, InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, glassMode);
    }

    static void renderFloatingReadoutBar(
            GuiGraphicsExtractor graphics,
            Font font,
            StellarisStickyTooltipController.PinnedGeometry g,
            int screenWidth,
            int screenHeight,
            float parentTx,
            float parentTy,
            float time,
            boolean glassMode,
            float masterAlpha,
            float revealRaw,
            float podZoom,
            boolean liveBlackHoleAllowed
    ) {
        float rev = Mth.clamp(revealRaw, 0.0F, 1.0F);
        float smoothRev = rev * rev * (3.0F - 2.0F * rev);
        float barAlpha = masterAlpha * smoothRev;
        if (barAlpha <= 0.005F) {
            return;
        }

        int barX = g.mainX();
        int barY = StellarisStickyTooltipController.computeReadoutBarY(g);
        int barW = g.mainW();
        int barH = StellarisStickyTooltipController.READOUT_BAR_HEIGHT;
        boolean isBelow = barY >= g.mainY() + g.mainH();
        float slideY = (isBelow ? -1.0F : 1.0F) * (1.0F - smoothRev) * 4.5F;

        StellarisTooltipShowcaseController.ReadoutInfo info = StellarisTooltipShowcaseController.INSTANCE.resolveReadout(
                podZoom,
                StellarisStickyTooltipController.INSTANCE.isPreferringHandDrawnArt(),
                liveBlackHoleAllowed
        );
        int accent = info.accentRgb();

        float prevAlpha = InfinityStellarisTooltipRenderer.activeMasterAlpha;
        InfinityStellarisTooltipRenderer.activeMasterAlpha = barAlpha;
        graphics.pose().pushMatrix();
        if (Math.abs(slideY) > 0.01F) {
            graphics.pose().translate(0.0F, slideY);
        }
        try {
            int bgTop = glassMode ? InfinityStellarisTooltipChrome.scaleArgb(0xA4040C22) : InfinityStellarisTooltipChrome.scaleArgb(0xC603091B);
            int bgBot = glassMode ? InfinityStellarisTooltipChrome.scaleArgb(0xB4020716) : InfinityStellarisTooltipChrome.scaleArgb(0xD4020614);
            graphics.fillGradient(barX, barY, barX + barW, barY + barH, bgTop, bgBot);
            if (info.castingLaw()) {
                float glowPulse = 0.14F + 0.08F * (0.5F + 0.5F * Mth.sin(time * 5.2F));
                graphics.fillGradient(barX + 2, barY + 1, barX + barW - 1, barY + barH - 1, InfinityStellarisTooltipChrome.withAlpha(accent, glowPulse), InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE, 0.02F));
            }
            graphics.fill(barX, barY, barX + 2, barY + barH, InfinityStellarisTooltipChrome.withAlpha(accent, 0.94F));
            graphics.fill(barX + 2, barY, barX + barW, barY + 1, InfinityStellarisTooltipChrome.withAlpha(accent, info.castingLaw() ? 0.78F : 0.52F));
            graphics.fill(barX + 2, barY + barH - 1, barX + barW, barY + barH, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_CYAN, 0.20F));
            graphics.fill(barX + barW - 1, barY, barX + barW, barY + barH, InfinityStellarisTooltipChrome.withAlpha(accent, 0.34F));
            graphics.fill(barX + barW - 4, barY, barX + barW, barY + 1, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.78F));
            graphics.fill(barX + barW - 4, barY + barH - 1, barX + barW, barY + barH, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.58F));

            if (info.castingLaw() && info.progress01() >= 0.0F) {
                int progW = Math.max(2, Math.round((barW - 4) * Mth.clamp(info.progress01(), 0.0F, 1.0F)));
                graphics.fill(barX + 2, barY + barH - 2, barX + barW - 2, barY + barH - 1, InfinityStellarisTooltipChrome.withAlpha(accent, 0.24F));
                graphics.fill(barX + 2, barY + barH - 2, barX + 2 + progW, barY + barH - 1, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipChrome.lerpColor(accent, InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.45F), 0.96F));
            }

            float absX = barX + parentTx;
            float absY = barY + parentTy + slideY;

            if (info.shimmerProgress01() >= 0.0F) {
                int scLeft = Mth.clamp(Math.round(absX + 2.0F), 0, screenWidth);
                int scTop = Mth.clamp(Math.round(absY + 1.0F), 0, screenHeight);
                int scRight = Mth.clamp(Math.round(absX + barW - 1.0F), 0, screenWidth);
                int scBot = Mth.clamp(Math.round(absY + barH - 1.0F), 0, screenHeight);
                if (scRight > scLeft && scBot > scTop) {
                    renderReadoutShimmerSweep(graphics, barX, barY, barW, barH, scLeft, scTop, scRight, scBot, info.shimmerProgress01(), info.shimmerAccentRgb());
                }
            }

            String plainText = info.plainText();
            float textAlpha = barAlpha * info.textAlpha01();
            int txtLeft = Mth.clamp(Math.round(absX + 6.0F), 0, screenWidth);
            int txtTop = Mth.clamp(Math.round(absY + 1.0F), 0, screenHeight);
            int txtRight = Mth.clamp(Math.round(absX + barW - 6.0F), 0, screenWidth);
            int txtBot = Mth.clamp(Math.round(absY + barH - 1.0F), 0, screenHeight);
            if (txtRight > txtLeft && txtBot > txtTop && plainText != null && !plainText.isEmpty() && textAlpha > 0.02F) {
                int viewportW = Math.max(24, barW - 14);
                float scrollPx = computeReadoutMarqueeOffsetPx(font, plainText, viewportW, info.marqueeAgeSec());
                int textRgb = info.castingLaw() ? InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE : 0xD8F3FF;
                InfinityStellarisTooltipRenderer.activeMasterAlpha = textAlpha;
                graphics.enableScissor(txtLeft, txtTop, txtRight, txtBot);
                graphics.pose().pushMatrix();
                if (Math.abs(scrollPx) > 0.01F || Math.abs(info.textSlidePx()) > 0.01F) {
                    graphics.pose().translate(-scrollPx, info.textSlidePx());
                }
                try {
                    drawFadedString(graphics, font, plainText, barX + 7, barY + 4, textRgb, glassMode);
                } finally {
                    graphics.disableScissor();
                    graphics.pose().popMatrix();
                }
                InfinityStellarisTooltipRenderer.activeMasterAlpha = barAlpha;
            }
        } finally {
            graphics.pose().popMatrix();
            InfinityStellarisTooltipRenderer.activeMasterAlpha = prevAlpha;
        }
    }

    static void renderReadoutShimmerSweep(
            GuiGraphicsExtractor graphics,
            int barX,
            int barY,
            int barW,
            int barH,
            int scLeft,
            int scTop,
            int scRight,
            int scBot,
            float progress01,
            int shimmerRgb
    ) {
        float u = Mth.clamp(progress01, 0.0F, 1.0F);
        float sweep = 1.0F - (1.0F - u) * (1.0F - u);
        float head = Mth.clamp(u / 0.12F, 0.0F, 1.0F);
        head = head * head * (3.0F - 2.0F * head);
        float tail = 1.0F - Mth.clamp((u - 0.55F) / 0.45F, 0.0F, 1.0F);
        tail = tail * tail * (3.0F - 2.0F * tail);
        float env = head * tail;
        if (env <= 0.005F) {
            return;
        }

        float beamCx = barX - 24.0F + sweep * (barW + 48.0F);
        float skew = 6.5F;
        float topX = beamCx + skew;
        float botX = beamCx - skew;
        float yTop = barY + 1.0F;
        float yBot = barY + barH - 1.0F;

        int haloRgb = InfinityStellarisTooltipChrome.lerpColor(shimmerRgb, InfinityStellarisTooltipRenderer.COLOR_CYAN, 0.35F);
        int coreRgb = InfinityStellarisTooltipChrome.lerpColor(shimmerRgb, InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.72F);
        int haloCol = InfinityStellarisTooltipChrome.withAlpha(haloRgb, 0.24F * env);
        int coreCol = InfinityStellarisTooltipChrome.withAlpha(coreRgb, 0.44F * env);
        int clearCol = haloRgb & 0xFFFFFF;
        int coreClear = coreRgb & 0xFFFFFF;

        graphics.enableScissor(scLeft, scTop, scRight, scBot);
        try {
            InfinityStellarisTooltipChrome.drawQuad(graphics, topX - 18.0F, yTop, topX, yTop, botX, yBot, botX - 18.0F, yBot, clearCol, haloCol, haloCol, clearCol);
            InfinityStellarisTooltipChrome.drawQuad(graphics, topX, yTop, topX + 18.0F, yTop, botX + 18.0F, yBot, botX, yBot, haloCol, clearCol, clearCol, haloCol);
            InfinityStellarisTooltipChrome.drawQuad(graphics, topX - 4.5F, yTop, topX, yTop, botX, yBot, botX - 4.5F, yBot, coreClear, coreCol, coreCol, coreClear);
            InfinityStellarisTooltipChrome.drawQuad(graphics, topX, yTop, topX + 4.5F, yTop, botX + 4.5F, yBot, botX, yBot, coreCol, coreClear, coreClear, coreCol);
        } finally {
            graphics.disableScissor();
        }
    }

    static float computeReadoutMarqueeOffsetPx(Font font, String plainText, int viewportW, float ageSec) {
        int textW = font.width(plainText);
        if (textW <= viewportW) {
            return 0.0F;
        }
        float overflow = (float) (textW - viewportW);
        float pauseStart = 1.05F;
        float scrollFwdDur = overflow / 28.0F;
        float pauseEnd = 0.90F;
        float scrollBackDur = Math.max(0.35F, overflow / 44.0F);
        float cycle = pauseStart + scrollFwdDur + pauseEnd + scrollBackDur;
        float t = ageSec % cycle;
        if (t <= pauseStart) {
            return 0.0F;
        }
        t -= pauseStart;
        if (t < scrollFwdDur) {
            float u = t / scrollFwdDur;
            float smooth = u * u * (3.0F - 2.0F * u);
            return overflow * Mth.lerp(0.35F, u, smooth);
        }
        t -= scrollFwdDur;
        if (t <= pauseEnd) {
            return overflow;
        }
        t -= pauseEnd;
        float u = Mth.clamp(t / scrollBackDur, 0.0F, 1.0F);
        float easeBack = u * u * (3.0F - 2.0F * u);
        return overflow * (1.0F - easeBack);
    }

    static MutableComponent buildSpectralTitle(float time) {
        String text = ChatFormatting.stripFormatting(I18n.get(InfinityStellarisTooltipRenderer.FINAL_WEAPON_KEY));
        if (text == null || text.isEmpty()) {
            text = "Infinity Stellaris";
        }

        MutableComponent title = Component.empty();
        float drift = ((System.currentTimeMillis() % InfinityStellarisTooltipRenderer.TITLE_CYCLE_MILLIS) / (float) InfinityStellarisTooltipRenderer.TITLE_CYCLE_MILLIS) * InfinityStellarisTooltipRenderer.STELLAR_SPECTRUM.length;
        int visualIndex = 0;
        for (int offset = 0; offset < text.length();) {
            int codePoint = text.codePointAt(offset);
            String glyph = new String(Character.toChars(codePoint));
            int color = InfinityStellarisTooltipChrome.sampleSpectrum(visualIndex * 0.36F - drift + Mth.sin(time * 0.75F) * 0.12F);
            title.append(Component.literal(glyph).setStyle(Style.EMPTY.withColor(TextColor.fromRgb(color)).withBold(true)));
            offset += Character.charCount(codePoint);
            if (!Character.isWhitespace(codePoint)) {
                visualIndex++;
            }
        }
        return title;
    }

    /** 动态读取 SlashBlade-Refabricated 26.1.2 真实挂载的 SE 与 SA。 */
    static List<InfinityStellarisTooltipRenderer.SkillChip> readActiveSkillChips(ItemStack stack) {
        List<InfinityStellarisTooltipRenderer.SkillChip> chips = new ArrayList<>();
        var seRegistry = SpecialEffectsRegistry.SPECIAL_EFFECT;
        var saRegistry = SlashArtsRegistry.SLASH_ARTS;

        ISlashBladeState state = SlashBladeStateSupport.state(stack).orElse(null);
        List<Identifier> seIds = new ArrayList<>();
        Identifier saId = null;
        if (state != null) {
            for (Identifier id : state.getSpecialEffects()) {
                if (id != null && !seIds.contains(id) && (seRegistry == null || seRegistry.containsKey(id))) {
                    seIds.add(id);
                }
            }
            Identifier sa = state.getSlashArtsKey();
            if (sa != null && !"none".equals(sa.getPath()) && (saRegistry == null || saRegistry.containsKey(sa))) {
                saId = sa;
            }
        }

        for (int i = 0; i < seIds.size(); i++) {
            Identifier id = seIds.get(i);
            int color = colorForSpecialEffect(id, i);
            Component label = Component.translatable("se." + id.getNamespace() + "." + id.getPath());
            chips.add(new InfinityStellarisTooltipRenderer.SkillChip(id, false, label, color));
        }

        if (saId != null) {
            Component label = Component.translatable("slash_art." + saId.getNamespace() + "." + saId.getPath());
            chips.add(new InfinityStellarisTooltipRenderer.SkillChip(saId, true, label, InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD));
        }
        return chips;
    }

    static int colorForSpecialEffect(Identifier id, int index) {
        return switch (id.getPath()) {
            case "entropy_dissolution" -> InfinityStellarisTooltipRenderer.COLOR_CYAN;
            case "cosmic_string_cut" -> InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE;
            case "curvature_rupture" -> InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE;
            case "gamma_thunderburst" -> InfinityStellarisTooltipRenderer.COLOR_ASTRO_BLUE;
            default -> InfinityStellarisTooltipRenderer.SKILL_COLOR_POOL[index % InfinityStellarisTooltipRenderer.SKILL_COLOR_POOL.length];
        };
    }

    static int resolveSkillColumns(Font font, List<InfinityStellarisTooltipRenderer.SkillChip> chips, int contentWidth) {
        if (chips.size() <= 1) {
            return 1;
        }
        int maxWidth = 0;
        for (InfinityStellarisTooltipRenderer.SkillChip chip : chips) {
            String plain = ChatFormatting.stripFormatting(chip.label().getString());
            maxWidth = Math.max(maxWidth, font.width(plain == null ? "" : plain));
        }
        int minChipWidth = Math.max(76, Math.min(118, maxWidth + 12));
        int cols = Math.max(2, Math.min(3, (contentWidth + 4) / (minChipWidth + 4)));
        return Math.min(cols, chips.size());
    }

    static List<InfinityStellarisTooltipRenderer.EnchantmentLine> getEnchantments(ItemStack stack) {
        ItemEnchantments enchantments = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        String langCode = Minecraft.getInstance().getLanguageManager().getSelected();
        if (InfinityStellarisTooltipRenderer.cachedEnchantmentLines != null
                && Objects.equals(InfinityStellarisTooltipRenderer.cachedEnchantLang, langCode)
                && ItemStack.matches(InfinityStellarisTooltipRenderer.cachedEnchantStack, stack)
                && Objects.equals(InfinityStellarisTooltipRenderer.cachedEnchantments, enchantments)) {
            return InfinityStellarisTooltipRenderer.cachedEnchantmentLines;
        }

        List<InfinityStellarisTooltipRenderer.EnchantmentLine> lines = new ArrayList<>();
        for (Object2IntMap.Entry<Holder<Enchantment>> entry : enchantments.entrySet()) {
            Holder<Enchantment> holder = entry.getKey();
            int level = entry.getIntValue();
            Identifier id = holder.unwrapKey().map(ResourceKey::identifier).orElse(null);
            String regId = id == null ? "unknown" : id.toString();
            lines.add(new InfinityStellarisTooltipRenderer.EnchantmentLine(regId, regId, Enchantment.getFullname(holder, level).getString()));
        }

        lines.sort(Comparator.comparing(InfinityStellarisTooltipRenderer.EnchantmentLine::sortKey));
        InfinityStellarisTooltipRenderer.cachedEnchantStack = stack.copy();
        InfinityStellarisTooltipRenderer.cachedEnchantments = enchantments;
        InfinityStellarisTooltipRenderer.cachedEnchantLang = langCode;
        InfinityStellarisTooltipRenderer.cachedEnchantmentLines = lines;
        return lines;
    }

    static InfinityStellarisTooltipRenderer.BladeStats readBladeStats(ItemStack stack) {
        ISlashBladeState state = SlashBladeStateSupport.state(stack).orElse(null);
        if (state == null) {
            return new InfinityStellarisTooltipRenderer.BladeStats(0, 0, 0, InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER);
        }
        float baseAttack = state.getBaseAttackModifier() > 0.0F
                ? state.getBaseAttackModifier()
                : InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER;
        return new InfinityStellarisTooltipRenderer.BladeStats(
                state.getProudSoulCount(),
                state.getKillCount(),
                state.getRefine(),
                baseAttack
        );
    }

    static String formatNumber(int value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    static String formatAttack(float value) {
        if (Math.abs(value - Math.round(value)) < 0.01F) {
            return String.format(Locale.ROOT, "%,d", Math.round(value));
        }
        return String.format(Locale.ROOT, "%,.1f", value);
    }

    static String trimToWidth(Font font, String text, int width) {
        if (width <= 0 || font.width(text) <= width) {
            return text;
        }
        String ellipsis = "...";
        int avail = Math.max(0, width - font.width(ellipsis));
        return font.plainSubstrByWidth(text, avail) + ellipsis;
    }

    static void drawGlowText(
            GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int color, int glow
    ) {
        int mainCol = textColorWithFade(color);
        if (mainCol == 0) {
            return;
        }
        int gSide = InfinityStellarisTooltipChrome.withAlpha(glow, 0.42F);
        if ((gSide >>> 24) >= 5) {
            graphics.text(font, text, x - 1, y, gSide, false);
            graphics.text(font, text, x + 1, y, gSide, false);
        }
        int gTop = InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.26F);
        if ((gTop >>> 24) >= 5) {
            graphics.text(font, text, x, y - 1, gTop, false);
        }
        int gBot = InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE, 0.24F);
        if ((gBot >>> 24) >= 5) {
            graphics.text(font, text, x, y + 1, gBot, false);
        }
        graphics.text(font, text, x, y, mainCol, true);
    }

    static void drawFadedString(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int rgbOrArgb, boolean shadow) {
        int col = textColorWithFade(rgbOrArgb);
        if (col != 0) {
            graphics.text(font, text, x, y, col, shadow);
        }
    }

    static void drawFadedString(GuiGraphicsExtractor graphics, Font font, String text, int x, int y, int rgbOrArgb, boolean shadow) {
        int col = textColorWithFade(rgbOrArgb);
        if (col != 0) {
            graphics.text(font, text, x, y, col, shadow);
        }
    }

    static void drawFadedCenteredString(GuiGraphicsExtractor graphics, Font font, Component text, int centerX, int y, int rgbOrArgb) {
        int col = textColorWithFade(rgbOrArgb);
        if (col != 0) {
            graphics.centeredText(font, text, centerX, y, col);
        }
    }

    static int textColorWithFade(int rgbOrArgb) {
        int baseA = (rgbOrArgb >>> 24) & 0xFF;
        if (baseA == 0) {
            baseA = 255;
        }
        int a = Math.round(baseA * InfinityStellarisTooltipRenderer.activeMasterAlpha);
        if (a < 5) {
            return 0;
        }
        return (rgbOrArgb & 0xFFFFFF) | (Mth.clamp(a, 5, 255) << 24);
    }
}
