package QWQ.QingYi.annihilationblade.infinity_stellaris.client;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.infinity_stellaris.InfinityStellarisDefinitions;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.ui.LiquidGlassTooltipPass;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.ui.StellarisStickyTooltipController;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.ui.StellarisTooltipArtTextures;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.ui.StellarisTooltipShowcaseController;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.registry.SpecialEffectsRegistry;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.RegistryManager;
import org.joml.Matrix4f;

/**
 * 无尽星空 Tooltip 文本内容排版、芯片/属性/附魔面板、底部悬浮读数条与 NBT 数据读取器（Step 9.2 自 {@link InfinityStellarisTooltipRenderer} 拆出）。
 */
final class InfinityStellarisTooltipContent {
   private InfinityStellarisTooltipContent() {
   }

   static void renderContent(
      GuiGraphics graphics,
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
      // 紧凑单面板嵌入式天窗时，将标题视觉中心略微左移以给右上微缩黑洞天窗留出呼吸空间
      int center = embeddedSkylight ? (x + (width - 34) / 2) : (x + width / 2);
      Component itemName = vanillaLines.isEmpty() ? stack.getHoverName() : vanillaLines.get(0);
      drawGlowText(graphics, font, itemName, center - font.width(itemName) / 2, y + 8, InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, InfinityStellarisTooltipRenderer.COLOR_CYAN);
      MutableComponent title = buildSpectralTitle(time);
      drawGlowText(graphics, font, title, center - font.width(title) / 2, y + 20, InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE);
      drawFadedCenteredString(
         graphics,
         font,
         Component.translatable("item.annihilationblade.infinity_stellaris.tooltip.subtitle"),
         center, y + 34, InfinityStellarisTooltipRenderer.COLOR_SUBTEXT
      );
      // 液态玻璃激活时在面板内角绘出极细天文 L 型卡尺，并为左上角刀图标绘出微型旋转圣物圆环托座
      if (liquidGlassActive) {
         InfinityStellarisTooltipChrome.beginQuadBatch();
         Matrix4f poseMat = graphics.pose().last().pose();
         InfinityStellarisTooltipChrome.drawCornerCalipers(poseMat, x + 2, y + 2, width - 4, height - 4, time);
         drawBladeIconMedallion(poseMat, x + 21.0F, y + 21.0F, time);
         InfinityStellarisTooltipChrome.endQuadBatch();
      }
      // 3D 刀体图标随总透明度由圣物圆环中心柔和绽放缩放（避开 3D 网格在极低透明下不透明突兀闪烁）
      if (InfinityStellarisTooltipRenderer.activeMasterAlpha >= 0.14F) {
         float iconT = Mth.clamp((InfinityStellarisTooltipRenderer.activeMasterAlpha - 0.14F) / 0.80F, 0.0F, 1.0F);
         float iconScale = 0.62F + 0.38F * (iconT * iconT * (3.0F - 2.0F * iconT));
         graphics.pose().pushPose();
         graphics.pose().translate(x + 21.0F, y + 21.0F, 0.0F);
         if (iconScale < 0.999F) {
            graphics.pose().scale(iconScale, iconScale, 1.0F);
         }
         RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, InfinityStellarisTooltipRenderer.activeMasterAlpha);
         try {
            graphics.renderItem(stack, -8, -8);
         } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            graphics.pose().popPose();
         }
      }

      int cursorY = y + 51;
      drawSectionTitle(
         graphics, font, x + 12, cursorY, contentWidth,
         Component.translatable("item.annihilationblade.infinity_stellaris.tooltip.section.authority"), time, liquidGlassActive
      );
      cursorY += 13;
      drawAuthorityChips(graphics, font, x + 12, cursorY, contentWidth, time, liquidGlassActive, pinned);
      cursorY += 17;

      drawSectionTitle(
         graphics, font, x + 12, cursorY, contentWidth,
         Component.translatable("item.annihilationblade.infinity_stellaris.tooltip.section.attributes"), time + 0.45F, liquidGlassActive
      );
      cursorY += 13;
      drawStats(graphics, font, stack, x + 12, cursorY, contentWidth, time, liquidGlassActive, pinned, showcase.soulCaptureGlow());
      cursorY += 25;

      drawSectionTitle(
         graphics, font, x + 12, cursorY, contentWidth,
         Component.translatable("item.annihilationblade.infinity_stellaris.tooltip.section.effects"), time + 0.9F, liquidGlassActive
      );
      cursorY += 13;
      drawSkillChips(graphics, font, x + 12, cursorY, contentWidth, skillChips, skillColumns, time, liquidGlassActive, pinned);
      cursorY += skillBlockHeight;

      int remainingHeight = height - (cursorY - y) - 10;
      if (remainingHeight > 18) {
         drawSectionTitle(
            graphics, font, x + 12, cursorY, contentWidth,
            Component.translatable("item.annihilationblade.infinity_stellaris.tooltip.section.enchantments"), time + 1.35F, liquidGlassActive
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

   /** 左上角无尽星空刀图标背后的微型旋转冰青×星金圣物托座，与右侧黑洞观测舱遥相呼应。 */
   static void drawBladeIconMedallion(Matrix4f matrix, float cx, float cy, float time) {
      InfinityStellarisTooltipChrome.drawCircle(matrix, cx, cy, 12.2F, time * 0.45F, 28, 0.55F, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_CYAN, 0.46F));
      InfinityStellarisTooltipChrome.drawCircle(matrix, cx, cy, 10.2F, -time * 0.32F, 24, 0.40F, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE, 0.42F));
      for (int i = 0; i < 4; i++) {
         float ang = time * 0.45F + i * Mth.HALF_PI;
         InfinityStellarisTooltipRenderer.Point2 inner = InfinityStellarisTooltipChrome.radialPoint(cx, cy, 10.8F, ang);
         InfinityStellarisTooltipRenderer.Point2 outer = InfinityStellarisTooltipChrome.radialPoint(cx, cy, 13.6F, ang);
         int c = InfinityStellarisTooltipChrome.withAlpha(i % 2 == 0 ? InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD : InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.78F);
         InfinityStellarisTooltipChrome.drawBeam(matrix, inner.x(), inner.y(), outer.x(), outer.y(), 0.62F, c, c);
      }
   }

   static void drawSectionTitle(
      GuiGraphics graphics, Font font, int x, int y, int width, Component title, float phase, boolean glassMode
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
      GuiGraphics graphics, Font font, int x, int y, int width, float time, boolean glassMode, boolean pinned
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
      GuiGraphics graphics, Font font, ItemStack stack, int x, int y, int width, float time, boolean glassMode,
      boolean pinned, float soulCaptureGlow
   ) {
      InfinityStellarisTooltipRenderer.BladeStats stats = readBladeStats(stack);
      InfinityStellarisTooltipRenderer.StatCell[] cells = new InfinityStellarisTooltipRenderer.StatCell[]{
         new InfinityStellarisTooltipRenderer.StatCell("stat:kills", "item.annihilationblade.infinity_stellaris.tooltip.stat.kills",
            "item.annihilationblade.infinity_stellaris.tooltip.note.stat.kills", formatNumber(stats.killCount()), InfinityStellarisTooltipRenderer.COLOR_CYAN),
         new InfinityStellarisTooltipRenderer.StatCell("stat:souls", "item.annihilationblade.infinity_stellaris.tooltip.stat.souls",
            "item.annihilationblade.infinity_stellaris.tooltip.note.stat.souls", formatNumber(stats.proudSoul()), InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD),
         new InfinityStellarisTooltipRenderer.StatCell("stat:refine", "item.annihilationblade.infinity_stellaris.tooltip.stat.refine",
            "item.annihilationblade.infinity_stellaris.tooltip.note.stat.refine", formatNumber(stats.refine()), InfinityStellarisTooltipRenderer.COLOR_ASTRO_BLUE),
         new InfinityStellarisTooltipRenderer.StatCell("stat:attack", "item.annihilationblade.infinity_stellaris.tooltip.stat.attack",
            "item.annihilationblade.infinity_stellaris.tooltip.note.stat.attack", formatAttack(stats.baseAttack()), InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE),
         new InfinityStellarisTooltipRenderer.StatCell("stat:durability", "item.annihilationblade.infinity_stellaris.tooltip.stat.durability",
            "item.annihilationblade.infinity_stellaris.tooltip.note.stat.durability", I18n.get(InfinityStellarisTooltipRenderer.DURABILITY_ETERNAL_KEY), InfinityStellarisTooltipRenderer.COLOR_ICE_AZURE)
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
      GuiGraphics graphics,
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
      GuiGraphics graphics,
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
         // 液态玻璃模式：极轻透微玻璃柔幕，不遮断下方旋转六芒星与水波折射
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
      GuiGraphics graphics, Font font, int x, int y, int width, int height, Component text, int rgb, float phase,
      boolean glassMode, boolean hovered, boolean activeCasting, boolean clickableHint
   ) {
      float lift = activeCasting ? 1.0F : (hovered ? 0.85F : 0.0F);
      if (glassMode) {
         // 通透悬浮微玻璃胶囊 + 左侧发光能量竖标 + 细腻玻璃顶底微边（悬停/演播时克制星光提亮，零工业厚框）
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
         // 锁定态对可点播的「宇宙法则」芯片右端绘一枚极纤细星光菱点，克制暗示可点击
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
      GuiGraphics graphics, Font font, int x, int y, int width, int height, InfinityStellarisTooltipRenderer.StatCell cell, float phase,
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
            // 流星入洞捕获纯视觉星金共鸣流光（绝不改动真实耀魂数值！）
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

   /**
    * Step 8.5 方案 A：锁定态悬浮微玻璃「动态检视读数条（Readout Bar）」。
    * 常态悬停 0 占位、锁定瞬间主面板 0px 跳动，柔和滑出于主面板下方 6 GUI px（贴底时自动上翻）。
    */
   static void renderFloatingReadoutBar(
      GuiGraphics graphics,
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
      graphics.pose().pushPose();
      if (Math.abs(slideY) > 0.01F) {
         graphics.pose().translate(0.0F, slideY, 0.0F);
      }
      try {
         // 极克制深靛半透微玻璃底板（贴合经典星海通透美学，绝无工业塑料厚块感）
         int bgTop = glassMode ? InfinityStellarisTooltipChrome.scaleArgb(0xA4040C22) : InfinityStellarisTooltipChrome.scaleArgb(0xC603091B);
         int bgBot = glassMode ? InfinityStellarisTooltipChrome.scaleArgb(0xB4020716) : InfinityStellarisTooltipChrome.scaleArgb(0xD4020614);
         graphics.fillGradient(barX, barY, barX + barW, barY + barH, bgTop, bgBot);
         if (info.castingLaw()) {
            float glowPulse = 0.14F + 0.08F * (0.5F + 0.5F * Mth.sin(time * 5.2F));
            graphics.fillGradient(barX + 2, barY + 1, barX + barW - 1, barY + barH - 1, InfinityStellarisTooltipChrome.withAlpha(accent, glowPulse), InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE, 0.02F));
         }
         // 左侧语义发光竖标 + 上下丝绒微边 + 左右极细端线
         graphics.fill(barX, barY, barX + 2, barY + barH, InfinityStellarisTooltipChrome.withAlpha(accent, 0.94F));
         graphics.fill(barX + 2, barY, barX + barW, barY + 1, InfinityStellarisTooltipChrome.withAlpha(accent, info.castingLaw() ? 0.78F : 0.52F));
         graphics.fill(barX + 2, barY + barH - 1, barX + barW, barY + barH, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_CYAN, 0.20F));
         graphics.fill(barX + barW - 1, barY, barX + barW, barY + barH, InfinityStellarisTooltipChrome.withAlpha(accent, 0.34F));
         // 右上/右下 3px 微雕天文卡尺端点
         graphics.fill(barX + barW - 4, barY, barX + barW, barY + 1, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.78F));
         graphics.fill(barX + barW - 4, barY + barH - 1, barX + barW, barY + barH, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.58F));

         // 法则演播期间，底边绘出一条 1px 丝滑推进的发光进度光丝
         if (info.castingLaw() && info.progress01() >= 0.0F) {
            int progW = Math.max(2, Math.round((barW - 4) * Mth.clamp(info.progress01(), 0.0F, 1.0F)));
            graphics.fill(barX + 2, barY + barH - 2, barX + barW - 2, barY + barH - 1, InfinityStellarisTooltipChrome.withAlpha(accent, 0.24F));
            graphics.fill(barX + 2, barY + barH - 2, barX + 2 + progW, barY + barH - 1, InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipChrome.lerpColor(accent, InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.45F), 0.96F));
         }

         float absX = barX + parentTx;
         float absY = barY + parentTy + slideY;

         // 点击 SE 彩蛋瞬间：斜向纯深空星辉光束扫掠过 Readout 胶囊
         if (info.shimmerProgress01() >= 0.0F) {
            int scLeft = Mth.clamp(Math.round(absX + 2.0F), 0, screenWidth);
            int scTop = Mth.clamp(Math.round(absY + 1.0F), 0, screenHeight);
            int scRight = Mth.clamp(Math.round(absX + barW - 1.0F), 0, screenWidth);
            int scBot = Mth.clamp(Math.round(absY + barH - 1.0F), 0, screenHeight);
            if (scRight > scLeft && scBot > scTop) {
               renderReadoutShimmerSweep(graphics, barX, barY, barW, barH, scLeft, scTop, scRight, scBot, info.shimmerProgress01(), info.shimmerAccentRgb());
            }
         }

         // 悬停移进移出淡入淡出 + 长文本平滑跑马灯裁剪渲染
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
            graphics.flush();
            graphics.enableScissor(txtLeft, txtTop, txtRight, txtBot);
            graphics.pose().pushPose();
            if (Math.abs(scrollPx) > 0.01F || Math.abs(info.textSlidePx()) > 0.01F) {
               graphics.pose().translate(-scrollPx, info.textSlidePx(), 0.0F);
            }
            try {
               drawFadedString(graphics, font, plainText, barX + 7, barY + 4, textRgb, glassMode);
               graphics.flush();
            } finally {
               graphics.disableScissor();
               graphics.pose().popPose();
            }
            InfinityStellarisTooltipRenderer.activeMasterAlpha = barAlpha;
         }
      } finally {
         graphics.pose().popPose();
         InfinityStellarisTooltipRenderer.activeMasterAlpha = prevAlpha;
      }
   }

   /** 点击 SE 触发演播时，在 Readout 胶囊内部斜向扫过一道星辉高光。 */
   static void renderReadoutShimmerSweep(
      GuiGraphics graphics,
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

      InfinityStellarisTooltipChrome.endQuadBatch();
      graphics.flush();
      graphics.enableScissor(scLeft, scTop, scRight, scBot);
      try {
         Matrix4f matrix = graphics.pose().last().pose();
         InfinityStellarisTooltipChrome.beginQuadBatch();
         InfinityStellarisTooltipChrome.drawQuad(matrix, topX - 18.0F, yTop, topX, yTop, botX, yBot, botX - 18.0F, yBot, clearCol, haloCol, haloCol, clearCol);
         InfinityStellarisTooltipChrome.drawQuad(matrix, topX, yTop, topX + 18.0F, yTop, botX + 18.0F, yBot, botX, yBot, haloCol, clearCol, clearCol, haloCol);
         InfinityStellarisTooltipChrome.drawQuad(matrix, topX - 4.5F, yTop, topX, yTop, botX, yBot, botX - 4.5F, yBot, coreClear, coreCol, coreCol, coreClear);
         InfinityStellarisTooltipChrome.drawQuad(matrix, topX, yTop, topX + 4.5F, yTop, botX + 4.5F, yBot, botX, yBot, coreCol, coreClear, coreClear, coreCol);
         InfinityStellarisTooltipChrome.endQuadBatch();
      } finally {
         InfinityStellarisTooltipChrome.endQuadBatch();
         graphics.disableScissor();
      }
   }

   /** 超宽文案自动跑马灯：起始停顿 → 匀速柔边滚动 → 尾端停顿 → 平滑回位。 */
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

   /**
    * 动态读取拔刀剑真实挂载的 SE 与 SA，完整兼容玩家铁砧/指令移植的任意外部技能。
    * <p>
    * 刻意通过 NBT（{@code bladeState.SpecialEffects}，缺失时由 {@code serializeNBT()} 兜底）读取 SE 列表，
    * 不直接调用 {@code ISlashBladeState.getSpecialEffects()}，避免不同版本 SlashBlade Resharped
    * 将该方法返回类型由 {@code List} 改为 {@code Collection} 时触发 {@link NoSuchMethodError}。
    */
   static List<InfinityStellarisTooltipRenderer.SkillChip> readActiveSkillChips(ItemStack stack) {
      List<InfinityStellarisTooltipRenderer.SkillChip> chips = new ArrayList<>();
      IForgeRegistry<?> seRegistry = SpecialEffectsRegistry.REGISTRY.get();
      IForgeRegistry<?> saRegistry = RegistryManager.ACTIVE.getRegistry(SlashArts.REGISTRY_KEY);

      CompoundTag bladeState = null;
      if (stack.hasTag() && stack.getTag().contains("bladeState", 10)) {
         bladeState = stack.getTag().getCompound("bladeState");
      }

      ResourceLocation[] saHolder = new ResourceLocation[1];
      CompoundTag[] serializedFallback = new CompoundTag[1];
      stack.getCapability(ItemSlashBlade.BLADESTATE).ifPresent(state -> {
         ResourceLocation sa = state.getSlashArtsKey();
         if (sa != null && !"none".equals(sa.getPath()) && (saRegistry == null || saRegistry.containsKey(sa))) {
            saHolder[0] = sa;
         }
         serializedFallback[0] = state.serializeNBT();
      });

      CompoundTag effectiveState = (bladeState != null && bladeState.contains("SpecialEffects", 9))
         ? bladeState
         : serializedFallback[0];

      List<ResourceLocation> seIds = new ArrayList<>();
      if (effectiveState != null) {
         ListTag list = effectiveState.getList("SpecialEffects", 8);
         for (int i = 0; i < list.size(); i++) {
            ResourceLocation id = ResourceLocation.tryParse(list.getString(i));
            if (id != null && !seIds.contains(id) && (seRegistry == null || seRegistry.containsKey(id))) {
               seIds.add(id);
            }
         }
         if (saHolder[0] == null && effectiveState.contains("SpecialAttackType", 8)) {
            ResourceLocation sa = ResourceLocation.tryParse(effectiveState.getString("SpecialAttackType"));
            if (sa != null && !"none".equals(sa.getPath()) && (saRegistry == null || saRegistry.containsKey(sa))) {
               saHolder[0] = sa;
            }
         }
      }

      for (int i = 0; i < seIds.size(); i++) {
         ResourceLocation id = seIds.get(i);
         int color = colorForSpecialEffect(id, i);
         Component label = Component.translatable("se." + id.getNamespace() + "." + id.getPath());
         chips.add(new InfinityStellarisTooltipRenderer.SkillChip(id, false, label, color));
      }

      if (saHolder[0] != null) {
         ResourceLocation sa = saHolder[0];
         Component label = Component.translatable("slash_art." + sa.getNamespace() + "." + sa.getPath());
         chips.add(new InfinityStellarisTooltipRenderer.SkillChip(sa, true, label, InfinityStellarisTooltipRenderer.COLOR_BLACKBODY_GOLD));
      }
      return chips;
   }

   static int colorForSpecialEffect(ResourceLocation id, int index) {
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
      CompoundTag tag = stack.getTag();
      String langCode = Minecraft.getInstance().getLanguageManager().getSelected();
      if (InfinityStellarisTooltipRenderer.cachedEnchantmentLines != null
            && Objects.equals(InfinityStellarisTooltipRenderer.cachedEnchantLang, langCode)
            && ItemStack.matches(InfinityStellarisTooltipRenderer.cachedEnchantStack, stack)
            && Objects.equals(InfinityStellarisTooltipRenderer.cachedEnchantTag, tag)) {
         return InfinityStellarisTooltipRenderer.cachedEnchantmentLines;
      }

      List<InfinityStellarisTooltipRenderer.EnchantmentLine> lines = new ArrayList<>();
      for (Entry<Enchantment, Integer> entry : EnchantmentHelper.getEnchantments(stack).entrySet()) {
         Enchantment enchantment = entry.getKey();
         int level = entry.getValue();
         ResourceLocation id = ForgeRegistries.ENCHANTMENTS.getKey(enchantment);
         String regId = id == null ? enchantment.getDescriptionId() : id.toString();
         lines.add(new InfinityStellarisTooltipRenderer.EnchantmentLine(regId, regId, enchantment.getFullname(level).getString()));
      }

      lines.sort(Comparator.comparing(InfinityStellarisTooltipRenderer.EnchantmentLine::sortKey));
      InfinityStellarisTooltipRenderer.cachedEnchantStack = stack.copy();
      InfinityStellarisTooltipRenderer.cachedEnchantTag = tag != null ? tag.copy() : null;
      InfinityStellarisTooltipRenderer.cachedEnchantLang = langCode;
      InfinityStellarisTooltipRenderer.cachedEnchantmentLines = lines;
      return lines;
   }

   static InfinityStellarisTooltipRenderer.BladeStats readBladeStats(ItemStack stack) {
      return stack.getCapability(ItemSlashBlade.BLADESTATE)
         .map(state -> new InfinityStellarisTooltipRenderer.BladeStats(
            state.getProudSoulCount(),
            state.getKillCount(),
            state.getRefine(),
            state.getBaseAttackModifier() > 0.0F ? state.getBaseAttackModifier() : InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER
         ))
         .orElseGet(() -> readBladeStatsFromTag(stack));
   }

   static InfinityStellarisTooltipRenderer.BladeStats readBladeStatsFromTag(ItemStack stack) {
      CompoundTag tag = stack.getTag();
      CompoundTag bladeState = tag == null ? null : tag.getCompound("bladeState");
      int proudSoul = firstAvailable(
         readInt(bladeState, "proudSoul", "ProudSoul", "ProudSoulCount", "proudsoul"),
         readInt(tag, "ProudSoul", "ProudSoulCount", "proudSoul", "proudsoul")
      );
      int killCount = firstAvailable(readInt(bladeState, "killCount", "KillCount"), readInt(tag, "KillCount", "killCount"));
      int refine = firstAvailable(
         readInt(bladeState, "RepairCounter", "refine", "Refine", "RefineCount", "refineCount"),
         readInt(tag, "RepairCounter", "Refine", "RefineCount", "refine", "refineCount")
      );
      float baseAttack = bladeState != null && bladeState.contains("baseAttackModifier")
         ? bladeState.getFloat("baseAttackModifier")
         : InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER;
      if (baseAttack <= 0.0F) {
         baseAttack = InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER;
      }
      return new InfinityStellarisTooltipRenderer.BladeStats(proudSoul, killCount, refine, baseAttack);
   }

   static int firstAvailable(int preferred, int fallback) {
      return preferred != 0 ? preferred : fallback;
   }

   static int readInt(CompoundTag tag, String... keys) {
      if (tag == null) {
         return 0;
      }
      for (String key : keys) {
         if (tag.contains(key)) {
            return tag.getInt(key);
         }
      }
      return 0;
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
      GuiGraphics graphics, Font font, Component text, int x, int y, int color, int glow
   ) {
      int mainCol = textColorWithFade(color);
      if (mainCol == 0) {
         return;
      }
      int gSide = InfinityStellarisTooltipChrome.withAlpha(glow, 0.42F);
      if ((gSide >>> 24) >= 5) {
         graphics.drawString(font, text, x - 1, y, gSide, false);
         graphics.drawString(font, text, x + 1, y, gSide, false);
      }
      int gTop = InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_STAR_WHITE, 0.26F);
      if ((gTop >>> 24) >= 5) {
         graphics.drawString(font, text, x, y - 1, gTop, false);
      }
      int gBot = InfinityStellarisTooltipChrome.withAlpha(InfinityStellarisTooltipRenderer.COLOR_ROYAL_BLUE, 0.24F);
      if ((gBot >>> 24) >= 5) {
         graphics.drawString(font, text, x, y + 1, gBot, false);
      }
      graphics.drawString(font, text, x, y, mainCol, true);
   }

   /** 安全淡入淡出文字绘制：alpha 低于 5/255 自动跳过，彻底根除原版 Font.adjustColor (alpha<4) 强制变 0xFF 闪白！ */
   static void drawFadedString(GuiGraphics graphics, Font font, Component text, int x, int y, int rgbOrArgb, boolean shadow) {
      int col = textColorWithFade(rgbOrArgb);
      if (col != 0) {
         graphics.drawString(font, text, x, y, col, shadow);
      }
   }

   static void drawFadedString(GuiGraphics graphics, Font font, String text, int x, int y, int rgbOrArgb, boolean shadow) {
      int col = textColorWithFade(rgbOrArgb);
      if (col != 0) {
         graphics.drawString(font, text, x, y, col, shadow);
      }
   }

   static void drawFadedCenteredString(GuiGraphics graphics, Font font, Component text, int centerX, int y, int rgbOrArgb) {
      int col = textColorWithFade(rgbOrArgb);
      if (col != 0) {
         graphics.drawCenteredString(font, text, centerX, y, col);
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
