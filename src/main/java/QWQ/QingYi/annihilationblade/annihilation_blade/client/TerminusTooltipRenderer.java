package QWQ.QingYi.annihilationblade.annihilation_blade.client;

import QWQ.QingYi.annihilationblade.annihilation_blade.item.ItemAnnihilationBlade;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusLiquidGlassPass;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusStickyTooltipController;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipShowcaseController;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipShowcaseController.HitEntry;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipShowcaseController.HitKind;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipShowcaseController.LawType;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.registry.SpecialEffectsRegistry;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.RegistryManager;

/**
 * 湮灭之刃掌中终焉终端渲染器（无框遮天零测地线史瓦西黑洞 × 360° 蓄力/操控星渊外环 × 极薄透明档案板）。
 * <p>
 * 渲染层次（MRT 单遍双输出，零频闪、零模糊文字）：
 * <ol>
 *   <li><b>Z1 背层</b>：无框实时 RK4 零测地线史瓦西黑洞 + 弯曲银河星空 + 360° 外环后半圈 + 零频闪原生 1:1 背景合成；</li>
 *   <li><b>Z2 中层</b>：极薄半透暗靛墨板 + 1px 冷冽冰青/电光紫发丝边 + 清晰带影矢量文字（含 Capability/NBT 真实读数与锁定态清晰标识）；</li>
 *   <li><b>Z3 顶层</b>：复用 Z1 MRT 产出的前景层（吸积盘前半弧 + 360° 外环前半圈与蓄力彗星头）以预乘 Alpha 掠过面板前方；</li>
 *   <li><b>Z4 法则层</b>：点击 1 SA + 6 SE 芯片时的全屏空间变形/斜斩错位/蓝图 CRT 归零后处理。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusTooltipRenderer {
   // ── 100% 锚定 model/annihilation_blade.png 主材质冷冽色板 ──
   private static final int COLOR_PANEL_BG_TOP    = 0x92040714;
   private static final int COLOR_PANEL_BG_BOT    = 0xBA03050F;
   private static final int COLOR_CLASSIC_BG_TOP  = 0xEC050818;
   private static final int COLOR_CLASSIC_BG_BOT  = 0xF2030510;
   private static final int COLOR_SPACE_CYAN      = 0xFF38E8FF;
   private static final int COLOR_STAR_BLUE       = 0xFF2C7BFF;
   private static final int COLOR_ELECTRIC_INDIGO = 0xFF7B54FF;
   private static final int COLOR_RIFT_MAGENTA    = 0xFFE638C8;
   private static final int COLOR_TEXT_MAIN       = 0xFFF5FAFF;
   private static final int COLOR_TEXT_BODY       = 0xFFDCEBFF;
   private static final int COLOR_TEXT_SUBTLE     = 0xFFA6BEDE;
   private static final int COLOR_TEXT_DESC       = 0xFF9DB5D6;
   private static final int COLOR_CHIP_BG         = 0x7A070C1E;
   private static final int COLOR_CHIP_BG_HOVER   = 0xAE14284C;
   private static final int COLOR_CELL_BG         = 0x62060B1B;

   // ── 极简黑白蓝图域（100% 纯黑瓷白苍银，0% 杂色） ──
   private static final int COLOR_BP_BG_TOP       = 0xAA030407;
   private static final int COLOR_BP_BG_BOT       = 0xC8020305;
   private static final int COLOR_BP_WHITE        = 0xFFF5FAFF;
   private static final int COLOR_BP_SILVER       = 0xFFB8CBE8;
   private static final int COLOR_BP_MUTED        = 0xFF8C9BB2;
   private static final int COLOR_BP_CHIP_BG      = 0x92050608;
   private static final int COLOR_BP_CHIP_HOVER   = 0xCA18202B;

   private static final int PANEL_WIDTH = 282;
   private static final int MIN_PANEL_WIDTH = 198;
   private static final int CHIP_HEIGHT = 13;
   private static final int CHIP_ROW_STEP = 16;
   private static final int CHIP_GAP = 4;

   private static final String[] DESCRIPTION_KEYS = new String[]{
      "item.annihilationblade.desc.line1",
      "item.annihilationblade.desc.line2",
      "item.annihilationblade.desc.line3",
      "item.annihilationblade.desc.line4"
   };

   public record BladeStats(int killCount, int proudSoul, int refine, @Nullable ResourceLocation slashArtId) {
   }

   public record ComputedLayout(
      int mainX,
      int mainY,
      int mainW,
      int mainH,
      BladeStats stats,
      List<ResourceLocation> activeEffects,
      int chipColumns,
      List<FormattedCharSequence> enchantmentLines,
      List<FormattedCharSequence> descriptionLines,
      TerminusStickyTooltipController.PinnedGeometry geometry
   ) {
   }

   private static ItemStack cachedEnchantStack = ItemStack.EMPTY;
   @Nullable private static CompoundTag cachedEnchantTag;
   private static int cachedEnchantWidth = -1;
   private static String cachedEnchantLang = "";
   private static List<FormattedCharSequence> cachedEnchantLines = List.of();

   private TerminusTooltipRenderer() {
   }

   public static boolean shouldRender(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return false;
      }
      if (stack.getItem() instanceof ItemAnnihilationBlade) {
         return true;
      }
      ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(stack.getItem());
      if (ResourceLocation.fromNamespaceAndPath("annihilationblade", "annihilation_blade").equals(itemId)) {
         return true;
      }
      CompoundTag tag = stack.getTag();
      if (tag == null) {
         return false;
      }
      if (tag.getBoolean("IsAnnihilationBlade")) {
         return true;
      }
      return isBladeAsset(tag.getString("ModelName")) || isBladeAsset(tag.getString("TextureName"));
   }

   /** 兼容单调用快捷入口。 */
   public static void render(GuiGraphics graphics, Font font, ItemStack stack, List<Component> vanillaLines, int mouseX, int mouseY) {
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
            1.0F, inter.showcase()
         );
      }
      renderWithLayout(graphics, font, stack, vanillaLines, layout, mouseX, mouseY, inter);
   }

   public static ComputedLayout computeLayout(int screenW, int screenH, Font font, ItemStack stack, int mouseX, int mouseY) {
      int width = Math.min(PANEL_WIDTH, Math.max(MIN_PANEL_WIDTH, screenW - 26));
      int contentWidth = width - 24;
      BladeStats stats = readBladeStats(stack);
      List<ResourceLocation> activeEffects = readActiveSpecialEffects(stack);
      int columns = resolveChipColumns(font, activeEffects, contentWidth);
      int seCount = activeEffects.size();
      int rows = seCount == 0 ? 0 : (seCount + columns - 1) / columns;
      int totalChipH = seCount > 0 ? (rows * CHIP_ROW_STEP - 3) : 0;

      List<FormattedCharSequence> enchantLines = wrapEnchantments(font, stack, contentWidth);
      List<FormattedCharSequence> descLines = wrapDescription(font, contentWidth);

      int enchantH = enchantLines.isEmpty() ? 0 : (14 + enchantLines.size() * 10);
      int descH = descLines.size() * 10;
      int headerAndTagsH = 38 + 46 + 28;
      int rawHeight = headerAndTagsH + (seCount > 0 ? totalChipH + 10 : 0)
         + (enchantH > 0 ? enchantH + 8 : 0) + descH + 16;
      int maxPanelH = Math.max(168, screenH - 34);
      int height = Math.min(rawHeight, maxPanelH);

      int x = mouseX + 16;
      int y = mouseY - 16;
      if (x + width > screenW - 10) {
         x = mouseX - width - 16;
      }
      if (x < 10) {
         x = Math.max(10, (screenW - width) / 2);
      }
      if (y + height > screenH - 28) {
         y = screenH - height - 28;
      }
      if (y < 10) {
         y = 10;
      }

      TerminusStickyTooltipController.PinnedGeometry geom = new TerminusStickyTooltipController.PinnedGeometry(
         x, y, width, height, screenW, screenH, mouseX, mouseY
      );
      return new ComputedLayout(x, y, width, height, stats, activeEffects, columns, enchantLines, descLines, geom);
   }

   /** 居中调试布局（供 /terminus debug test tooltip 直接居中审片）。 */
   public static ComputedLayout computeCenteredDebugLayout(int screenW, int screenH, Font font, ItemStack stack) {
      ComputedLayout base = computeLayout(screenW, screenH, font, stack, screenW / 2, screenH / 2);
      int cx = Math.max(10, (screenW - base.mainW()) / 2);
      int cy = Math.max(12, (screenH - base.mainH() - 22) / 2);
      TerminusStickyTooltipController.PinnedGeometry geom = new TerminusStickyTooltipController.PinnedGeometry(
         cx, cy, base.mainW(), base.mainH(), screenW, screenH, cx + base.mainW() * 0.5F, cy + base.mainH() * 0.5F
      );
      return new ComputedLayout(
         cx, cy, base.mainW(), base.mainH(),
         base.stats(), base.activeEffects(), base.chipColumns(), base.enchantmentLines(), base.descriptionLines(), geom
      );
   }

   public static void renderPinned(
      GuiGraphics graphics,
      Font font,
      ItemStack stack,
      List<Component> titleLines,
      TerminusStickyTooltipController.PinnedGeometry geom,
      int mouseX,
      int mouseY,
      TerminusStickyTooltipController.FrameInteraction inter
   ) {
      ComputedLayout fresh = computeLayout(graphics.guiWidth(), graphics.guiHeight(), font, stack, (int)geom.sourceMouseX(), (int)geom.sourceMouseY());
      ComputedLayout locked = new ComputedLayout(
         (int)geom.mainX(), (int)geom.mainY(), (int)geom.mainW(), (int)geom.mainH(),
         fresh.stats(), fresh.activeEffects(), fresh.chipColumns(), fresh.enchantmentLines(), fresh.descriptionLines(), geom
      );
      renderWithLayout(graphics, font, stack, titleLines, locked, mouseX, mouseY, inter);
   }

   public static void renderWithLayout(
      GuiGraphics graphics,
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
      float timeSec = (float)(System.currentTimeMillis() % 3600000L) / 1000.0F;
      boolean bpVisual = isBlueprintVisual(inter);
      float panelAlpha = masterAlpha * Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F);
      // 伴随丝滑淡入淡出叠加 4px 轻柔浮现位移 + 引力锁止/脉冲/法则克制微震屏（常态严格归 0 保证字体像素级锐利）
      float driftY = (1.0F - masterAlpha) * 4.0F;
      float shakeX = Math.abs(inter.shakeOffsetX()) > 0.02F ? inter.shakeOffsetX() : 0.0F;
      float shakeY = Math.abs(inter.shakeOffsetY()) > 0.02F ? inter.shakeOffsetY() : 0.0F;
      float totalTy = (Math.abs(driftY) > 0.01F ? driftY : 0.0F) + shakeY;

      TerminusLiquidGlassPass.LayoutSpec spec = new TerminusLiquidGlassPass.LayoutSpec(
         layout.mainX(), layout.mainY(), layout.mainW(), layout.mainH(),
         mouseX, mouseY, graphics.guiWidth(), graphics.guiHeight(),
         timeSec, inter
      );

      graphics.pose().pushPose();
      graphics.pose().translate(shakeX, totalTy, 720.0F);

      // ─────────── Z1 背层：单遍 MRT 零测地线史瓦西黑洞 + 弯曲银河星空 + 零频闪原生背景合成 ───────────
      boolean usedShader = TerminusLiquidGlassPass.INSTANCE.renderBlackHoleBack(graphics, spec);

      // 仅锁定态收集可点击命中框
      TerminusTooltipShowcaseController showcase = TerminusTooltipShowcaseController.INSTANCE;
      if (inter.pinned()) {
         showcase.beginHitCollection();
      }

      // ─────────── Z2 中层：极薄低存在感透明档案面板 + 锐利矢量文字（拖拽观星时平滑淡出） ───────────
      if (panelAlpha > 0.015F) {
         renderMinimalPanelPlate(graphics, layout.mainX(), layout.mainY(), layout.mainW(), layout.mainH(), bpVisual, panelAlpha, usedShader, inter.pinned());
         renderPanelContent(graphics, font, stack, titleLines, layout, inter, bpVisual, panelAlpha);
         renderReadoutCapsule(graphics, font, layout, inter, bpVisual, panelAlpha);
      }
      // 纯享观星/惯性滑行底部极克制提示条：与面板平滑交叉淡入淡出（彻底消除 0.015 处突兀硬弹！）
      if (usedShader && inter.pinned() && inter.panelOpacity() < 0.36F) {
         renderPureGazeHudHint(graphics, font, inter, bpVisual, masterAlpha);
      }

      graphics.flush();

      // ─────────── Z3 顶层前景穿插：零二次光追复用 Z1 MRT 前层（吸积盘前半弧 + 360° 外环前半圈与蓄力彗星头） ───────────
      if (usedShader) {
         TerminusLiquidGlassPass.INSTANCE.renderBlackHoleFront(graphics, spec);
      }

      graphics.pose().popPose();

      // ─────────── Z4 瞬态法则后处理：1 SA + 6 SE 全屏空间变形/斜斩错位/蓝图 CRT 归零 ───────────
      TerminusLiquidGlassPass.INSTANCE.renderPostLawAndOverlay(graphics, spec);
   }

   /** 极薄半透暗靛托板 + 1px 发丝冷银/冰青微边 + 左上/右下精密测绘直角标（锁定后角标微提亮）。 */
   private static void renderMinimalPanelPlate(
      GuiGraphics graphics, int x, int y, int w, int h, boolean bp, float alpha, boolean hasBlackHoleBehind, boolean pinned
   ) {
      int topBg = hasBlackHoleBehind
         ? (bp ? COLOR_BP_BG_TOP : COLOR_PANEL_BG_TOP)
         : (bp ? COLOR_BP_BG_BOT : COLOR_CLASSIC_BG_TOP);
      int botBg = hasBlackHoleBehind
         ? (bp ? COLOR_BP_BG_BOT : COLOR_PANEL_BG_BOT)
         : (bp ? COLOR_BP_BG_BOT : COLOR_CLASSIC_BG_BOT);
      graphics.fillGradient(x, y, x + w, y + h, withAlpha(topBg, alpha), withAlpha(botBg, alpha));

      float edgeBoost = pinned ? 0.80F : 0.56F;
      int edgeMain = withAlpha(bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, alpha * edgeBoost);
      int edgeSoft = withAlpha(bp ? COLOR_BP_SILVER : COLOR_ELECTRIC_INDIGO, alpha * (pinned ? 0.54F : 0.38F));
      graphics.fill(x, y, x + w, y + 1, edgeMain);
      graphics.fill(x, y + h - 1, x + w, y + h, edgeSoft);
      graphics.fill(x, y, x + 1, y + h, edgeMain);
      graphics.fill(x + w - 1, y, x + w, y + h, edgeSoft);

      int cornerCol = withAlpha(bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, alpha * (pinned ? 1.0F : 0.78F));
      int cs = pinned ? 8 : 6;
      graphics.fill(x - 1, y - 1, x + cs, y, cornerCol);
      graphics.fill(x - 1, y - 1, x, y + cs, cornerCol);
      graphics.fill(x + w - cs, y + h, x + w + 1, y + h + 1, cornerCol);
      graphics.fill(x + w, y + h - cs, x + w + 1, y + h + 1, cornerCol);
   }

   private static void renderPanelContent(
      GuiGraphics graphics,
      Font font,
      ItemStack stack,
      List<Component> titleLines,
      ComputedLayout layout,
      TerminusStickyTooltipController.FrameInteraction inter,
      boolean bp,
      float alpha
   ) {
      int x = layout.mainX();
      int y = layout.mainY();
      int w = layout.mainW();
      int h = layout.mainH();
      int contentW = w - 24;
      boolean pinned = inter.pinned();
      HitEntry hovered = pinned ? inter.showcase().hoveredEntry() : null;
      TerminusTooltipShowcaseController showcase = TerminusTooltipShowcaseController.INSTANCE;

      graphics.enableScissor(x + 2, y + 2, x + w - 2, y + h - 3);

      // 1. 顶部 3D 物品图标：随透明度柔和绽放/缩隐（避开 3D 网格在低透明下实心突兀闪灭）
      if (alpha >= 0.14F) {
         float iconT = Mth.clamp((alpha - 0.14F) / 0.80F, 0.0F, 1.0F);
         float iconScale = 0.62F + 0.38F * (iconT * iconT * (3.0F - 2.0F * iconT));
         graphics.pose().pushPose();
         graphics.pose().translate(x + 17.0F, y + 17.0F, 0.0F);
         if (iconScale < 0.999F) {
            graphics.pose().scale(iconScale, iconScale, 1.0F);
         }
         RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
         try {
            graphics.renderItem(stack, -8, -8);
         } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            graphics.pose().popPose();
         }
      }

      // 右上角状态区：未锁定态展示清晰的环轨蓄力百分比胶囊（零假按钮）；锁定后显现可点击的「观星」「蓝图」微标
      int badgeY = y + 8;
      int rightBadgesStartX = x + w - 9;
      if (pinned) {
         Component bpBadge = Component.translatable(
            bp ? "item.annihilationblade.terminus.tooltip.badge.void" : "item.annihilationblade.terminus.tooltip.badge.blueprint"
         );
         int bpW = Math.max(24, font.width(bpBadge) + 8);
         int bpX = x + w - bpW - 9;
         boolean bpHover = hovered != null && hovered.kind() == HitKind.BLUEPRINT_TOGGLE;
         drawTopBadge(graphics, font, bpX, badgeY, bpW, bpBadge, bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, bp, bpHover, alpha);
         showcase.registerRect(bpX, badgeY, bpW, 11, HitKind.BLUEPRINT_TOGGLE, "bp_toggle", bpBadge.getString(),
            bp ? 0xF5FAFF : 0x38E8FF, "item.annihilationblade.terminus.tooltip.hint.pinned", null, LawType.NONE);

         Component gazeBadge = Component.translatable("item.annihilationblade.terminus.tooltip.badge.gaze");
         int gazeW = Math.max(24, font.width(gazeBadge) + 8);
         int gazeX = bpX - gazeW - 4;
         boolean gazeHover = hovered != null && hovered.kind() == HitKind.GAZE_TOGGLE;
         drawTopBadge(graphics, font, gazeX, badgeY, gazeW, gazeBadge, bp ? COLOR_BP_SILVER : COLOR_ELECTRIC_INDIGO, bp, gazeHover, alpha);
         showcase.registerRect(gazeX, badgeY, gazeW, 11, HitKind.GAZE_TOGGLE, "gaze_toggle", gazeBadge.getString(),
            bp ? 0xF5FAFF : 0x7B54FF, "item.annihilationblade.terminus.tooltip.hint.gaze", null, LawType.NONE);
         rightBadgesStartX = gazeX;
      } else if (inter.stickyEnabled()) {
         int pct = Mth.clamp(Math.round(inter.pinProgress() * 100.0F), 0, 100);
         Component lockLabel = Component.translatable("item.annihilationblade.terminus.tooltip.badge.locking", pct);
         int lockW = Math.max(36, font.width(lockLabel) + 8);
         int lockX = x + w - lockW - 9;
         drawChargingStatusPill(graphics, font, lockX, badgeY, lockW, lockLabel, inter.pinProgress(), bp, alpha);
         rightBadgesStartX = lockX;
      }

      // 主标题严格避让右上角状态/微标，防止英文名或铁砧改名重叠撞车
      Component title = titleLines.isEmpty() ? stack.getHoverName() : titleLines.get(0);
      int titleColor = withAlpha(bp ? COLOR_BP_WHITE : COLOR_TEXT_MAIN, alpha);
      int titleMaxW = Math.max(48, rightBadgesStartX - (x + 29) - 5);
      if (font.width(title) <= titleMaxW) {
         graphics.drawString(font, title, x + 29, y + 9, titleColor, true);
      } else {
         graphics.drawString(font, ellipsize(font, title.getString(), titleMaxW), x + 29, y + 9, titleColor, true);
      }

      Component subtitle = Component.translatable(
         bp ? "item.annihilationblade.terminus.tooltip.subtitle_blueprint" : "item.annihilationblade.terminus.tooltip.subtitle"
      );
      int subColor = withAlpha(bp ? COLOR_BP_MUTED : COLOR_TEXT_SUBTLE, alpha);
      graphics.drawString(font, ellipsize(font, subtitle.getString(), contentW - 22), x + 29, y + 21, subColor, true);

      // 顶部分割发丝线
      graphics.fill(x + 12, y + 33, x + w - 12, y + 34, withAlpha(bp ? COLOR_BP_SILVER : COLOR_SPACE_CYAN, alpha * (pinned ? 0.52F : 0.36F)));

      // 2. SA / AUTH / DMG 三行
      int tagY = y + 38;
      ResourceLocation saId = layout.stats().slashArtId();
      Component saName = resolveSlashArtName(saId);
      LawType saLaw = LawType.fromId(saId);
      boolean saHover = hovered != null && hovered.kind() == HitKind.SA;
      drawInfoRow(graphics, font, x + 12, tagY, contentW, "SA", saName,
         bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, bp, saHover, alpha);
      if (pinned) {
         showcase.registerRect(x + 12, tagY, contentW, 12, HitKind.SA, "sa", saName.getString(),
            saLaw.accentRgb, "item.annihilationblade.terminus.tooltip.note.sa", saId, saLaw);
      }

      boolean authHover = hovered != null && "auth".equals(hovered.id());
      drawInfoRow(graphics, font, x + 12, tagY + 15, contentW, "AUTH",
         Component.translatable("item.annihilationblade.passive"),
         bp ? COLOR_BP_SILVER : COLOR_ELECTRIC_INDIGO, bp, authHover, alpha);
      if (pinned) {
         showcase.registerRect(x + 12, tagY + 15, contentW, 12, HitKind.TAG, "auth", "AUTH",
            0x7B54FF, "item.annihilationblade.terminus.tooltip.note.auth", null, LawType.NONE);
      }

      boolean dmgHover = hovered != null && "dmg".equals(hovered.id());
      drawInfoRow(graphics, font, x + 12, tagY + 30, contentW, "DMG",
         Component.translatable("item.annihilationblade.infinite_damage"),
         bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, bp, dmgHover, alpha);
      if (pinned) {
         showcase.registerRect(x + 12, tagY + 30, contentW, 12, HitKind.TAG, "dmg", "DMG",
            0x38E8FF, "item.annihilationblade.terminus.tooltip.note.dmg", null, LawType.NONE);
      }

      // 3. 杀敌 / 耀魂 / 精炼三联测绘数据栏
      int statsY = tagY + 46;
      int cellGap = 6;
      int cellW = (contentW - cellGap * 2) / 3;
      drawStatColumn(graphics, font, x + 12, statsY, cellW,
         Component.translatable("item.annihilationblade.tooltip.stat.kills").getString(),
         formatNumber(layout.stats().killCount()), bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, bp, alpha);
      if (pinned) {
         showcase.registerRect(x + 12, statsY, cellW, 21, HitKind.STAT, "kills", "kills", 0x38E8FF,
            "item.annihilationblade.terminus.tooltip.note.kills", null, LawType.NONE);
      }

      drawStatColumn(graphics, font, x + 12 + cellW + cellGap, statsY, cellW,
         Component.translatable("item.annihilationblade.tooltip.stat.souls").getString(),
         formatNumber(layout.stats().proudSoul()), bp ? COLOR_BP_SILVER : COLOR_ELECTRIC_INDIGO, bp, alpha);
      if (pinned) {
         showcase.registerRect(x + 12 + cellW + cellGap, statsY, cellW, 21, HitKind.STAT, "souls", "souls", 0x7B54FF,
            "item.annihilationblade.terminus.tooltip.note.souls", null, LawType.NONE);
      }

      int thirdW = contentW - (cellW + cellGap) * 2;
      drawStatColumn(graphics, font, x + 12 + (cellW + cellGap) * 2, statsY, thirdW,
         Component.translatable("item.annihilationblade.tooltip.stat.refine").getString(),
         formatNumber(layout.stats().refine()), bp ? COLOR_BP_MUTED : COLOR_STAR_BLUE, bp, alpha);
      if (pinned) {
         showcase.registerRect(x + 12 + (cellW + cellGap) * 2, statsY, thirdW, 21, HitKind.STAT, "refine", "refine", 0x2C7BFF,
            "item.annihilationblade.terminus.tooltip.note.refine", null, LawType.NONE);
      }

      // 4. 动态 SE 芯片矩阵 + 6 SE 因果联动发光连线
      int chipY = statsY + 28;
      List<ResourceLocation> effects = layout.activeEffects();
      int seCount = effects.size();
      int cols = layout.chipColumns();
      int rows = seCount == 0 ? 0 : (seCount + cols - 1) / cols;
      int chipW = seCount == 0 ? 0 : (contentW - (cols - 1) * CHIP_GAP) / cols;
      int totalChipH = seCount > 0 ? (rows * CHIP_ROW_STEP - 3) : 0;

      float[] chipCx = new float[seCount];
      float[] chipCy = new float[seCount];
      LawType[] chipLaws = new LawType[seCount];
      int hoveredSeIdx = -1;
      for (int i = 0; i < seCount; i++) {
         int col = i % cols;
         int row = i / cols;
         int cx = x + 12 + col * (chipW + CHIP_GAP);
         int cy = chipY + row * CHIP_ROW_STEP;
         ResourceLocation eid = effects.get(i);
         Component ename = resolveEffectDisplayName(eid);
         LawType law = LawType.fromId(eid);
         chipCx[i] = cx + chipW * 0.5F;
         chipCy[i] = cy + CHIP_HEIGHT * 0.5F;
         chipLaws[i] = law;
         if (pinned) {
            showcase.registerRect(cx, cy, chipW, CHIP_HEIGHT, HitKind.SE, eid.toString(), ename.getString(),
               law.accentRgb, null, eid, law);
            if (hovered != null && hovered.kind() == HitKind.SE && eid.toString().equals(hovered.id())) {
               hoveredSeIdx = i;
            }
         }
      }

      if (hoveredSeIdx >= 0) {
         int linkCol = withAlpha(bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, alpha * 0.82F);
         for (int j = 0; j < seCount; j++) {
            if (j != hoveredSeIdx && TerminusTooltipShowcaseController.areLawsLinked(chipLaws[hoveredSeIdx], chipLaws[j])) {
               drawOrthogonalCausalLink(graphics, (int)chipCx[hoveredSeIdx], (int)chipCy[hoveredSeIdx], (int)chipCx[j], (int)chipCy[j], linkCol);
            }
         }
      }

      for (int i = 0; i < seCount; i++) {
         int col = i % cols;
         int row = i / cols;
         int cx = x + 12 + col * (chipW + CHIP_GAP);
         int cy = chipY + row * CHIP_ROW_STEP;
         ResourceLocation eid = effects.get(i);
         Component ename = resolveEffectDisplayName(eid);
         boolean isHov = (i == hoveredSeIdx);
         boolean isLinked = hoveredSeIdx >= 0 && i != hoveredSeIdx
            && TerminusTooltipShowcaseController.areLawsLinked(chipLaws[hoveredSeIdx], chipLaws[i]);
         boolean isActiveLaw = inter.showcase().activeLaw() == chipLaws[i] && inter.showcase().isLawActive();
         int accent = bp ? COLOR_BP_WHITE
            : (isHov || isActiveLaw ? COLOR_SPACE_CYAN : (isLinked ? COLOR_RIFT_MAGENTA : COLOR_ELECTRIC_INDIGO));
         drawSeChip(graphics, font, cx, cy, chipW, ename, accent, bp, isHov || isActiveLaw, isLinked, alpha);
      }

      // 5. 附魔回路
      int curY = chipY + (seCount > 0 ? totalChipH + 10 : 0);
      if (!layout.enchantmentLines().isEmpty()) {
         int enchH = 14 + layout.enchantmentLines().size() * 10;
         graphics.fill(x + 12, curY, x + 12 + contentW, curY + enchH, withAlpha(bp ? COLOR_BP_CHIP_BG : COLOR_CELL_BG, alpha));
         graphics.fill(x + 12, curY, x + 12 + contentW, curY + 1, withAlpha(bp ? COLOR_BP_SILVER : COLOR_SPACE_CYAN, alpha * 0.45F));
         graphics.drawString(font, Component.translatable("item.annihilationblade.tooltip.section.enchantments"),
            x + 16, curY + 3, withAlpha(bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, alpha), true);
         int ly = curY + 14;
         int lineColor = withAlpha(bp ? COLOR_BP_SILVER : COLOR_TEXT_BODY, alpha);
         for (FormattedCharSequence seq : layout.enchantmentLines()) {
            graphics.drawString(font, seq, x + 16, ly, lineColor, true);
            ly += 10;
         }
         if (pinned) {
            showcase.registerRect(x + 12, curY, contentW, enchH, HitKind.ENCHANT, "enchants", "enchants",
               0x7B54FF, "item.annihilationblade.terminus.tooltip.note.enchant", null, LawType.NONE);
         }
         curY += enchH + 8;
      }

      // 6. 诗意描述文案（蓝图态附加冷峻 [REDACTED] 删档黑条）
      graphics.fill(x + 12, curY - 4, x + w - 12, curY - 3, withAlpha(bp ? COLOR_BP_MUTED : COLOR_ELECTRIC_INDIGO, alpha * 0.34F));
      int descCol = withAlpha(bp ? COLOR_BP_MUTED : COLOR_TEXT_DESC, alpha);
      int lineIdx = 0;
      for (FormattedCharSequence line : layout.descriptionLines()) {
         graphics.drawString(font, line, x + 13, curY, descCol, true);
         if (bp && lineIdx == 1 && w >= 220) {
            int redW = 54;
            int redX = x + w - redW - 14;
            graphics.fill(redX, curY - 1, redX + redW, curY + 8, withAlpha(COLOR_BP_WHITE, alpha * 0.92F));
            graphics.drawString(font, "REDACTED", redX + 4, curY, withAlpha(0xFF020305, alpha), false);
         }
         curY += 10;
         lineIdx++;
      }

      graphics.disableScissor();
   }

   /** 主面板下方（贴底时自动翻转至上方）极简读数胶囊：动态提示外环/芯片操作与联动共振。 */
   private static void renderReadoutCapsule(
      GuiGraphics graphics,
      Font font,
      ComputedLayout layout,
      TerminusStickyTooltipController.FrameInteraction inter,
      boolean bp,
      float alpha
   ) {
      int capX = layout.mainX();
      int capY = TerminusStickyTooltipController.computeReadoutBarY(layout.geometry());
      int capW = layout.mainW();
      int capH = TerminusStickyTooltipController.READOUT_BAR_HEIGHT;
      Component msg = TerminusTooltipShowcaseController.INSTANCE.resolveReadoutText(
         inter.pinned(), bp, inter.pinProgress(), inter.ringHovered()
      );
      int bg = withAlpha(bp ? COLOR_BP_BG_BOT : COLOR_PANEL_BG_BOT, alpha * 0.86F);
      boolean highlight = inter.pinned() || inter.ringHovered();
      int border = withAlpha(bp ? COLOR_BP_WHITE : (highlight ? COLOR_SPACE_CYAN : COLOR_ELECTRIC_INDIGO), alpha * (inter.ringHovered() ? 0.95F : 0.68F));
      graphics.fill(capX, capY, capX + capW, capY + capH, bg);
      graphics.fill(capX, capY, capX + capW, capY + 1, border);
      graphics.fill(capX, capY, capX + 2, capY + capH, border);
      String clipped = ellipsize(font, msg.getString(), capW - 14);
      graphics.drawString(font, clipped, capX + 7, capY + 4, withAlpha(bp ? COLOR_BP_WHITE : COLOR_TEXT_BODY, alpha), true);
   }

   /** 纯享观星/拖拽环绕隐板态下的极克制屏幕底部提示条。 */
   private static void renderPureGazeHudHint(
      GuiGraphics graphics, Font font, TerminusStickyTooltipController.FrameInteraction inter, boolean bp, float masterAlpha
   ) {
      Component hint = Component.translatable("item.annihilationblade.terminus.tooltip.hint.pure_gaze");
      int sw = graphics.guiWidth();
      int sh = graphics.guiHeight();
      int tw = font.width(hint);
      int cx = sw / 2;
      int y = sh - 22;
      float t = Mth.clamp((0.36F - Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F)) / 0.32F, 0.0F, 1.0F);
      float smoothT = t * t * (3.0F - 2.0F * t);
      float hudAlpha = masterAlpha * smoothT * 0.86F;
      if (hudAlpha <= 0.03F) {
         return;
      }
      int pad = 8;
      graphics.fill(cx - tw / 2 - pad, y - 3, cx + tw / 2 + pad, y + 11, withAlpha(0x88030612, hudAlpha));
      graphics.fill(cx - tw / 2 - pad, y - 3, cx + tw / 2 + pad, y - 2, withAlpha(bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, hudAlpha * 0.65F));
      graphics.drawCenteredString(font, hint, cx, y, withAlpha(bp ? COLOR_BP_WHITE : COLOR_TEXT_BODY, hudAlpha));
   }

   private static void drawChargingStatusPill(
      GuiGraphics graphics, Font font, int x, int y, int w, Component text, float progress, boolean bp, float alpha
   ) {
      int bg = withAlpha(bp ? COLOR_BP_CHIP_BG : COLOR_CHIP_BG, alpha * 0.85F);
      int accent = bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN;
      graphics.fill(x, y, x + w, y + 11, bg);
      graphics.fill(x, y + 10, x + w, y + 11, withAlpha(bp ? COLOR_BP_MUTED : COLOR_ELECTRIC_INDIGO, alpha * 0.35F));
      int fillW = Math.max(1, Math.round(w * Mth.clamp(progress, 0.0F, 1.0F)));
      graphics.fill(x, y + 10, x + fillW, y + 11, withAlpha(accent, alpha * 0.95F));
      graphics.drawString(font, text, x + 4, y + 2, withAlpha(bp ? COLOR_BP_WHITE : COLOR_TEXT_SUBTLE, alpha), true);
   }

   private static void drawTopBadge(
      GuiGraphics graphics, Font font, int x, int y, int w, Component text, int accent, boolean bp, boolean hovered, float alpha
   ) {
      int bg = withAlpha(bp ? (hovered ? COLOR_BP_CHIP_HOVER : COLOR_BP_CHIP_BG) : (hovered ? COLOR_CHIP_BG_HOVER : COLOR_CHIP_BG), alpha);
      graphics.fill(x, y, x + w, y + 11, bg);
      graphics.fill(x, y, x + w, y + 1, withAlpha(accent, alpha * (hovered ? 1.0F : 0.78F)));
      graphics.drawString(font, text, x + 4, y + 2, withAlpha(bp ? COLOR_BP_WHITE : accent, alpha), true);
   }

   private static void drawInfoRow(
      GuiGraphics graphics, Font font, int x, int y, int width,
      String badge, Component value, int accent, boolean bp, boolean hovered, float alpha
   ) {
      if (hovered) {
         graphics.fill(x, y, x + width, y + 12, withAlpha(bp ? COLOR_BP_CHIP_HOVER : COLOR_CHIP_BG_HOVER, alpha * 0.85F));
         graphics.fill(x, y, x + width, y + 1, withAlpha(accent, alpha * 0.72F));
      }
      graphics.fill(x, y + 1, x + 2, y + 11, withAlpha(accent, alpha));
      graphics.drawString(font, badge, x + 6, y + 2, withAlpha(accent, alpha), true);
      String clipped = ellipsize(font, value.getString(), Math.max(24, width - 38));
      graphics.drawString(font, clipped, x + 36, y + 2, withAlpha(bp ? COLOR_BP_WHITE : COLOR_TEXT_MAIN, alpha), true);
   }

   private static void drawStatColumn(
      GuiGraphics graphics, Font font, int x, int y, int width,
      String label, String value, int accent, boolean bp, float alpha
   ) {
      graphics.drawString(font, ellipsize(font, label, width - 6), x + 2, y + 3, withAlpha(bp ? COLOR_BP_MUTED : COLOR_TEXT_SUBTLE, alpha), true);
      graphics.drawString(font, value, x + width - font.width(value) - 2, y + 10, withAlpha(bp ? COLOR_BP_WHITE : COLOR_TEXT_MAIN, alpha), true);
      graphics.fill(x, y + 20, x + width, y + 21, withAlpha(accent, alpha * 0.62F));
   }

   private static void drawSeChip(
      GuiGraphics graphics, Font font, int x, int y, int width,
      Component text, int accent, boolean bp, boolean highlighted, boolean linked, float alpha
   ) {
      int bg = withAlpha(bp ? (highlighted ? COLOR_BP_CHIP_HOVER : COLOR_BP_CHIP_BG) : (highlighted ? COLOR_CHIP_BG_HOVER : COLOR_CHIP_BG), alpha);
      graphics.fill(x, y, x + width, y + CHIP_HEIGHT, bg);
      graphics.fill(x, y, x + 2, y + CHIP_HEIGHT, withAlpha(accent, alpha * (highlighted || linked ? 1.0F : 0.68F)));
      if (highlighted || linked) {
         graphics.fill(x, y, x + width, y + 1, withAlpha(accent, alpha * 0.82F));
      }
      String clipped = ellipsize(font, text.getString(), Math.max(16, width - 10));
      graphics.drawString(font, clipped, x + 6, y + 3, withAlpha(bp ? COLOR_BP_WHITE : (highlighted ? COLOR_TEXT_MAIN : COLOR_TEXT_BODY), alpha), true);
   }

   private static void drawOrthogonalCausalLink(GuiGraphics graphics, int x0, int y0, int x1, int y1, int argb) {
      int midY = (y0 + y1) / 2;
      int minX = Math.min(x0, x1);
      int maxX = Math.max(x0, x1);
      graphics.fill(minX, midY, maxX + 1, midY + 1, argb);
      graphics.fill(x0, Math.min(y0, midY), x0 + 1, Math.max(y0, midY) + 1, argb);
      graphics.fill(x1, Math.min(y1, midY), x1 + 1, Math.max(y1, midY) + 1, argb);
      graphics.fill(x1 - 1, y1 - 1, x1 + 2, y1 + 2, argb);
   }

   private static boolean isBlueprintVisual(TerminusStickyTooltipController.FrameInteraction inter) {
      TerminusLiquidGlassPass.DebugPreviewMode dbg = TerminusLiquidGlassPass.INSTANCE.debugPreviewMode();
      if (dbg == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT) {
         return true;
      }
      if (dbg == TerminusLiquidGlassPass.DebugPreviewMode.DEFAULT
         || dbg == TerminusLiquidGlassPass.DebugPreviewMode.ORBIT
         || dbg == TerminusLiquidGlassPass.DebugPreviewMode.CLOSEUP) {
         return false;
      }
      if (inter.showcase().isLawActive() && inter.showcase().activeLaw() == LawType.VOID_DOMINION
         && inter.showcase().progress() > 0.15F && inter.showcase().progress() < 0.78F) {
         return true;
      }
      return inter.blueprintMix() >= 0.5F;
   }

   /** 优先读取 ItemSlashBlade.BLADESTATE Capability，回退兼容 SpecialAttackType / SlashArtsKey 等 NBT 键。 */
   private static BladeStats readBladeStats(ItemStack stack) {
      IForgeRegistry<?> saRegistry = RegistryManager.ACTIVE.getRegistry(SlashArts.REGISTRY_KEY);
      BladeStats capStats = stack.getCapability(ItemSlashBlade.BLADESTATE)
         .map(state -> {
            ResourceLocation sa = state.getSlashArtsKey();
            if (sa == null || "none".equals(sa.getPath()) || (saRegistry != null && !saRegistry.containsKey(sa))) {
               sa = resolveSlashArtFromTag(stack.getTag(), saRegistry);
            }
            return new BladeStats(state.getKillCount(), state.getProudSoulCount(), state.getRefine(), sa);
         })
         .orElse(null);
      if (capStats != null) {
         return capStats;
      }

      CompoundTag tag = stack.getTag();
      if (tag == null) {
         return new BladeStats(0, 0, 0, ResourceLocation.fromNamespaceAndPath("annihilationblade", "spatial_fracture"));
      }
      CompoundTag bladeState = tag.getCompound("bladeState");
      int kills = bladeState.contains("killCount") ? bladeState.getInt("killCount") : tag.getInt("killCount");
      int souls = bladeState.contains("proudSoul") ? bladeState.getInt("proudSoul") : tag.getInt("proudSoul");
      int refine = bladeState.contains("RepairCounter") ? bladeState.getInt("RepairCounter") : tag.getInt("RepairCounter");
      ResourceLocation saId = resolveSlashArtFromTag(tag, saRegistry);
      return new BladeStats(kills, souls, refine, saId);
   }

   private static ResourceLocation resolveSlashArtFromTag(@Nullable CompoundTag tag, @Nullable IForgeRegistry<?> saRegistry) {
      if (tag != null) {
         CompoundTag bladeState = tag.getCompound("bladeState");
         String[] candidates = new String[]{
            bladeState.getString("SpecialAttackType"),
            bladeState.getString("SlashArtsKey"),
            tag.getString("SpecialAttackType"),
            tag.getString("SlashArts")
         };
         for (String raw : candidates) {
            if (raw != null && !raw.isEmpty()) {
               ResourceLocation parsed = ResourceLocation.tryParse(raw);
               if (parsed != null && !"none".equals(parsed.getPath()) && (saRegistry == null || saRegistry.containsKey(parsed))) {
                  return parsed;
               }
            }
         }
      }
      return ResourceLocation.fromNamespaceAndPath("annihilationblade", "spatial_fracture");
   }

   /** 优先读取 NBT bladeState.SpecialEffects，缺失时自动回退至 BLADESTATE Capability 序列化结果。 */
   private static List<ResourceLocation> readActiveSpecialEffects(ItemStack stack) {
      List<ResourceLocation> effects = new ArrayList<>();
      IForgeRegistry<?> registry = SpecialEffectsRegistry.REGISTRY.get();
      CompoundTag bladeState = null;
      if (stack.hasTag() && stack.getTag().contains("bladeState", 10)) {
         bladeState = stack.getTag().getCompound("bladeState");
      }
      if (bladeState == null || !bladeState.contains("SpecialEffects", 9)) {
         CompoundTag[] capTag = new CompoundTag[1];
         stack.getCapability(ItemSlashBlade.BLADESTATE).ifPresent(state -> capTag[0] = state.serializeNBT());
         if (capTag[0] != null) {
            bladeState = capTag[0];
         }
      }
      if (bladeState == null) {
         return effects;
      }
      ListTag list = bladeState.getList("SpecialEffects", 8);
      for (int i = 0; i < list.size(); i++) {
         ResourceLocation id = ResourceLocation.tryParse(list.getString(i));
         if (id != null && !effects.contains(id) && (registry == null || registry.containsKey(id))) {
            effects.add(id);
         }
      }
      return effects;
   }

   private static Component resolveSlashArtName(@Nullable ResourceLocation saId) {
      if (saId == null) {
         return Component.translatable("slash_art.annihilationblade.spatial_fracture");
      }
      return Component.translatable("slash_art." + saId.getNamespace() + "." + saId.getPath());
   }

   private static Component resolveEffectDisplayName(ResourceLocation id) {
      return Component.translatable("se." + id.getNamespace() + "." + id.getPath());
   }

   private static int resolveChipColumns(Font font, List<ResourceLocation> effects, int contentWidth) {
      int count = effects.size();
      if (count <= 0) {
         return 1;
      }
      int maxW = 0;
      for (ResourceLocation id : effects) {
         maxW = Math.max(maxW, font.width(resolveEffectDisplayName(id)));
      }
      int reqW = Math.max(82, maxW + 14);
      int cols = Math.max(1, Math.min(3, (contentWidth + CHIP_GAP) / (reqW + CHIP_GAP)));
      return Math.min(cols, count);
   }

   private static List<FormattedCharSequence> wrapDescription(Font font, int contentWidth) {
      List<FormattedCharSequence> lines = new ArrayList<>(6);
      for (String key : DESCRIPTION_KEYS) {
         lines.addAll(font.split(Component.translatable(key), contentWidth));
      }
      return lines;
   }

   private static List<FormattedCharSequence> wrapEnchantments(Font font, ItemStack stack, int contentWidth) {
      CompoundTag tag = stack.getTag();
      String lang = Minecraft.getInstance().getLanguageManager().getSelected();
      if (cachedEnchantWidth == contentWidth
         && Objects.equals(cachedEnchantLang, lang)
         && ItemStack.matches(cachedEnchantStack, stack)
         && Objects.equals(cachedEnchantTag, tag)) {
         return cachedEnchantLines;
      }

      Map<Enchantment, Integer> enchants = EnchantmentHelper.getEnchantments(stack);
      if (enchants.isEmpty()) {
         cachedEnchantStack = stack.copy();
         cachedEnchantTag = tag != null ? tag.copy() : null;
         cachedEnchantWidth = contentWidth;
         cachedEnchantLang = lang;
         cachedEnchantLines = List.of();
         return List.of();
      }

      List<Entry<Enchantment, Integer>> entries = new ArrayList<>(enchants.entrySet());
      entries.sort(Comparator.comparing(e -> e.getKey().getDescriptionId()));
      List<FormattedCharSequence> lines = new ArrayList<>();
      MutableComponent current = Component.empty();
      int curW = 0;
      for (Entry<Enchantment, Integer> entry : entries) {
         Component name = entry.getKey().getFullname(entry.getValue());
         int sepW = curW == 0 ? 0 : font.width(" / ");
         int nameW = font.width(name);
         if (curW > 0 && curW + sepW + nameW > contentWidth) {
            lines.add(current.getVisualOrderText());
            current = Component.empty();
            curW = 0;
            sepW = 0;
         }
         if (curW > 0) {
            current.append(Component.literal(" / ").withStyle(ChatFormatting.DARK_GRAY));
            curW += sepW;
         }
         current.append(name.copy().withStyle(ChatFormatting.AQUA));
         curW += nameW;
      }
      if (curW > 0) {
         lines.add(current.getVisualOrderText());
      }
      cachedEnchantStack = stack.copy();
      cachedEnchantTag = tag != null ? tag.copy() : null;
      cachedEnchantWidth = contentWidth;
      cachedEnchantLang = lang;
      cachedEnchantLines = lines;
      return lines;
   }

   private static boolean isBladeAsset(String path) {
      return path != null && path.toLowerCase(Locale.ROOT).contains("annihilation_blade");
   }

   private static String formatNumber(int value) {
      return String.format(Locale.ROOT, "%,d", value);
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
}
