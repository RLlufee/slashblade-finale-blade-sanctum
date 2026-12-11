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
import mods.flammpfeil.slashblade.registry.SpecialEffectsRegistry;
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

/**
 * 湮灭之刃掌中终焉档案终端渲染器（物理液态玻璃 × 破碎空间棱镜 × 蓝图瞬切 × 因果联动图谱）。
 * <p>
 * <ul>
 *   <li>动态读取真实 {@code bladeState} 的 SA、全部挂载 SE、杀敌/耀魂/精炼与附魔回路，零硬编码；</li>
 *   <li>全部色彩使用语义化 ARGB 常量，并严格区分「虚空紫金晶镜态」与「黑白极简蓝图档案态」；</li>
 *   <li>正文直走原版 {@link Font} 接口由 Modern UI 原生矢量引擎接管，杜绝文字锯齿或兼容性崩溃。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusTooltipRenderer {
   // ── 语义化色彩常量（虚空紫金主战域） ──
   private static final int COLOR_ABYSS_BG_TOP    = 0xF0070212;
   private static final int COLOR_ABYSS_BG_BOT    = 0xF40B041B;
   private static final int COLOR_VOID_PURPLE     = 0xFF9E3DFF;
   private static final int COLOR_RIFT_MAGENTA    = 0xFFF048DC;
   private static final int COLOR_SPACE_CYAN      = 0xFF40E5FF;
   private static final int COLOR_CAUSAL_GOLD     = 0xFFFFB845;
   private static final int COLOR_STAR_PALE       = 0xFFF2ECFF;
   private static final int COLOR_TEXT_SUBTLE     = 0xFFB8A6D6;
   private static final int COLOR_TEXT_DESC       = 0xFFAFA4C8;
   private static final int COLOR_CHIP_BG         = 0x7A0B051A;
   private static final int COLOR_CHIP_BG_HOVER   = 0xB4190C36;
   private static final int COLOR_CELL_BG         = 0x6E0B0519;

   // ── 语义化色彩常量（极简黑白蓝图域，0% 紫粉青金杂色） ──
   private static final int COLOR_BP_BG           = 0xF2020203;
   private static final int COLOR_BP_WHITE        = 0xFFF5FAFF;
   private static final int COLOR_BP_SILVER       = 0xFFB8CBE8;
   private static final int COLOR_BP_MUTED        = 0xFF8C9BB2;
   private static final int COLOR_BP_CHIP_BG      = 0xAA050608;
   private static final int COLOR_BP_CHIP_HOVER   = 0xD8151A22;

   private static final int PANEL_WIDTH = 284;
   private static final int MIN_PANEL_WIDTH = 196;
   private static final int CHIP_HEIGHT = 13;
   private static final int CHIP_ROW_STEP = 16;
   private static final int CHIP_GAP = 4;
   private static final float POD_OUTER_RADIUS = 54.0F;
   private static final float POD_INNER_RADIUS = 46.5F;
   private static final float POD_GAP_PX = 6.0F;
   private static final float SMIN_BRIDGE_PX = 24.0F;

   private static final String[] DESCRIPTION_KEYS = new String[]{
      "item.annihilationblade.desc.line1",
      "item.annihilationblade.desc.line2",
      "item.annihilationblade.desc.line3",
      "item.annihilationblade.desc.line4"
   };

   private static final int[] EFFECT_ACCENT_POOL = new int[]{
      COLOR_SPACE_CYAN, COLOR_VOID_PURPLE, COLOR_CAUSAL_GOLD,
      COLOR_RIFT_MAGENTA, COLOR_SPACE_CYAN, COLOR_CAUSAL_GOLD
   };

   public record BladeStats(int killCount, int proudSoul, int refine, @Nullable ResourceLocation slashArtId) {
   }

   public record ComputedLayout(
      int mainX,
      int mainY,
      int mainW,
      int mainH,
      boolean dualBodyPod,
      float podCenterX,
      float podCenterY,
      BladeStats stats,
      List<ResourceLocation> activeEffects,
      int chipColumns,
      List<FormattedCharSequence> enchantmentLines,
      List<FormattedCharSequence> descriptionLines,
      TerminusStickyTooltipController.PinnedGeometry geometry
   ) {
   }

   // 附魔折行缓存（避免每帧反复拆分字符串）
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

   /** 兼容单调用快捷入口（自动计算布局并走统一渲染路径）。 */
   public static void render(GuiGraphics graphics, Font font, ItemStack stack, List<Component> vanillaLines, int mouseX, int mouseY) {
      ComputedLayout layout = computeLayout(graphics.guiWidth(), graphics.guiHeight(), font, stack, mouseX, mouseY);
      TerminusStickyTooltipController.FrameInteraction inter = TerminusStickyTooltipController.INSTANCE.snapshotInteraction();
      if (inter.visibilityAlpha() < 0.05F) {
         inter = new TerminusStickyTooltipController.FrameInteraction(
            inter.pinProgress(), inter.pinned(), inter.pinFlash(), inter.sealExpand(), inter.theaterAlpha(),
            inter.prismPulse(), inter.artPodBlend(), inter.podZoom(), inter.sealSpinRad(),
            inter.blueprintMix(), inter.blueprintScanEdge(), inter.blueprintLocked(),
            1.0F, inter.showcase(), inter.rippleGuiXyAgeAmp(), inter.rippleCount(), inter.shardGuiPacked(), inter.shardCount()
         );
      }
      renderWithLayout(graphics, font, stack, vanillaLines, layout, mouseX, mouseY, inter);
   }

   public static ComputedLayout computeLayout(int screenW, int screenH, Font font, ItemStack stack, int mouseX, int mouseY) {
      int width = Math.min(PANEL_WIDTH, Math.max(MIN_PANEL_WIDTH, screenW - 22));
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
      int headerAndTagsH = 38 + 46 + 28; // 标题 + SA/AUTH/DMG 三行 + 三联数据卡
      int rawHeight = headerAndTagsH + (seCount > 0 ? totalChipH + 10 : 0)
         + (enchantH > 0 ? enchantH + 8 : 0) + descH + 18;
      int maxPanelH = Math.max(168, screenH - 34);
      int height = Math.min(rawHeight, maxPanelH);

      boolean canDualPod = screenW >= width + (int)(POD_OUTER_RADIUS * 2.0F + POD_GAP_PX + 28.0F);
      int totalFootprintW = canDualPod ? (width + (int)(POD_OUTER_RADIUS * 2.0F + POD_GAP_PX)) : width;

      int x = mouseX + 14;
      int y = mouseY - 14;
      if (x + totalFootprintW > screenW - 8) {
         x = mouseX - totalFootprintW - 14;
      }
      if (x < 8) {
         x = Math.max(8, (screenW - totalFootprintW) / 2);
      }
      if (y + height > screenH - 26) {
         y = screenH - height - 26;
      }
      if (y < 8) {
         y = 8;
      }

      float podCx = x + width + POD_GAP_PX + POD_OUTER_RADIUS;
      float podCy = y + Math.min(height * 0.46F, 88.0F);
      TerminusStickyTooltipController.PinnedGeometry geom = new TerminusStickyTooltipController.PinnedGeometry(
         x, y, width, height, canDualPod, podCx, podCy, POD_OUTER_RADIUS, POD_INNER_RADIUS, SMIN_BRIDGE_PX, mouseX, mouseY
      );
      return new ComputedLayout(x, y, width, height, canDualPod, podCx, podCy, stats, activeEffects, columns, enchantLines, descLines, geom);
   }

   /** 居中调试布局（供 /terminus debug test tooltip 直接预览）。 */
   public static ComputedLayout computeCenteredDebugLayout(int screenW, int screenH, Font font, ItemStack stack) {
      ComputedLayout base = computeLayout(screenW, screenH, font, stack, screenW / 2, screenH / 2);
      int totalW = base.dualBodyPod() ? (base.mainW() + (int)(POD_OUTER_RADIUS * 2.0F + POD_GAP_PX)) : base.mainW();
      int cx = Math.max(10, (screenW - totalW) / 2);
      int cy = Math.max(12, (screenH - base.mainH() - 22) / 2);
      float podCx = cx + base.mainW() + POD_GAP_PX + POD_OUTER_RADIUS;
      float podCy = cy + Math.min(base.mainH() * 0.46F, 88.0F);
      TerminusStickyTooltipController.PinnedGeometry geom = new TerminusStickyTooltipController.PinnedGeometry(
         cx, cy, base.mainW(), base.mainH(), base.dualBodyPod(), podCx, podCy,
         POD_OUTER_RADIUS, POD_INNER_RADIUS, SMIN_BRIDGE_PX, cx + base.mainW() * 0.5F, cy + base.mainH() * 0.5F
      );
      return new ComputedLayout(
         cx, cy, base.mainW(), base.mainH(), base.dualBodyPod(), podCx, podCy,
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
         geom.dualBodyPod(), geom.podCenterX(), geom.podCenterY(),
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

      TerminusLiquidGlassPass.LayoutSpec glassSpec = new TerminusLiquidGlassPass.LayoutSpec(
         layout.mainX(), layout.mainY(), layout.mainW(), layout.mainH(),
         layout.dualBodyPod(), layout.podCenterX(), layout.podCenterY(),
         POD_OUTER_RADIUS, POD_INNER_RADIUS, SMIN_BRIDGE_PX,
         mouseX, mouseY, graphics.guiWidth(), graphics.guiHeight(),
         timeSec, inter
      );

      graphics.pose().pushPose();
      graphics.pose().translate(0.0F, 0.0F, 720.0F);

      boolean usedGlass = TerminusLiquidGlassPass.INSTANCE.renderGlassBackdrop(graphics, glassSpec);
      if (!usedGlass) {
         renderClassicBackdrop(graphics, layout.mainX(), layout.mainY(), layout.mainW(), layout.mainH(), bpVisual, masterAlpha);
      }

      // 收集本帧全部交互命中框
      TerminusTooltipShowcaseController showcase = TerminusTooltipShowcaseController.INSTANCE;
      showcase.beginHitCollection();
      if (layout.dualBodyPod()) {
         showcase.registerPod(layout.podCenterX(), layout.podCenterY(), POD_OUTER_RADIUS);
      }

      renderPanelContent(graphics, font, stack, titleLines, layout, inter, bpVisual, masterAlpha, timeSec);
      renderReadoutCapsule(graphics, font, layout, inter, bpVisual, masterAlpha);

      graphics.flush();
      graphics.pose().popPose();

      // Pass 4 & Pass 5：全屏 1 SA + 6 SE 微缩法则空间变形与顶层星芒叠加
      TerminusLiquidGlassPass.INSTANCE.renderPostLawAndOverlay(graphics, glassSpec);
   }

   private static void renderPanelContent(
      GuiGraphics graphics,
      Font font,
      ItemStack stack,
      List<Component> titleLines,
      ComputedLayout layout,
      TerminusStickyTooltipController.FrameInteraction inter,
      boolean bp,
      float alpha,
      float timeSec
   ) {
      int x = layout.mainX();
      int y = layout.mainY();
      int w = layout.mainW();
      int h = layout.mainH();
      int contentW = w - 24;
      int centerX = x + w / 2;
      HitEntry hovered = inter.showcase().hoveredEntry();
      TerminusTooltipShowcaseController showcase = TerminusTooltipShowcaseController.INSTANCE;

      graphics.enableScissor(x + 3, y + 3, x + w - 3, y + h - 5);

      // 1. 顶部物品图标 + 主标题 + 副标题 + 右上角蓝图切态徽章
      graphics.renderItem(stack, x + 10, y + 10);
      Component title = titleLines.isEmpty() ? stack.getHoverName() : titleLines.get(0);
      int titleColor = withAlpha(bp ? COLOR_BP_WHITE : COLOR_STAR_PALE, alpha);
      graphics.drawCenteredString(font, title, centerX, y + 10, titleColor);

      Component subtitle = Component.translatable(
         bp ? "item.annihilationblade.terminus.tooltip.subtitle_blueprint" : "item.annihilationblade.terminus.tooltip.subtitle"
      );
      int subColor = withAlpha(bp ? COLOR_BP_MUTED : COLOR_TEXT_SUBTLE, alpha);
      graphics.drawCenteredString(font, ellipsize(font, subtitle.getString(), contentW - 44), centerX, y + 22, subColor);

      // 右上角「蓝图 / 虚空」双态切态徽章
      Component badgeText = Component.translatable(
         bp ? "item.annihilationblade.terminus.tooltip.badge.void" : "item.annihilationblade.terminus.tooltip.badge.blueprint"
      );
      int badgeW = Math.max(26, font.width(badgeText) + 8);
      int badgeX = x + w - badgeW - 9;
      int badgeY = y + 9;
      boolean badgeHover = hovered != null && hovered.kind() == HitKind.BLUEPRINT_TOGGLE;
      graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 11, withAlpha(bp ? COLOR_BP_CHIP_HOVER : (badgeHover ? COLOR_CHIP_BG_HOVER : COLOR_CHIP_BG), alpha));
      graphics.fill(badgeX, badgeY, badgeX + badgeW, badgeY + 1, withAlpha(bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, alpha * (badgeHover ? 1.0F : 0.72F)));
      graphics.drawString(font, badgeText, badgeX + 4, badgeY + 2, withAlpha(bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, alpha), false);
      showcase.registerRect(badgeX, badgeY, badgeW, 11, HitKind.BLUEPRINT_TOGGLE, "bp_toggle", badgeText.getString(),
         bp ? 0xF5FAFF : 0x40E5FF, "item.annihilationblade.terminus.tooltip.hint.charge", null, LawType.NONE);

      // 顶部分割细线
      graphics.fill(x + 12, y + 34, x + w - 12, y + 35, withAlpha(bp ? COLOR_BP_SILVER : COLOR_VOID_PURPLE, alpha * 0.42F));

      // 2. SA / AUTH / DMG 三条核心标签（SA 动态读取真实 bladeState）
      int tagY = y + 39;
      ResourceLocation saId = layout.stats().slashArtId();
      Component saName = resolveSlashArtName(saId);
      LawType saLaw = LawType.fromId(saId);
      boolean saHover = hovered != null && hovered.kind() == HitKind.SA;
      drawInfoRow(graphics, font, x + 12, tagY, contentW, "SA", saName,
         bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, bp, saHover, alpha);
      showcase.registerRect(x + 12, tagY, contentW, 12, HitKind.SA, "sa", saName.getString(),
         saLaw.accentRgb, "item.annihilationblade.terminus.tooltip.note.sa", saId, saLaw);

      boolean authHover = hovered != null && "auth".equals(hovered.id());
      drawInfoRow(graphics, font, x + 12, tagY + 15, contentW, "AUTH",
         Component.translatable("item.annihilationblade.passive"),
         bp ? COLOR_BP_SILVER : COLOR_CAUSAL_GOLD, bp, authHover, alpha);
      showcase.registerRect(x + 12, tagY + 15, contentW, 12, HitKind.TAG, "auth", "AUTH",
         0xFFB845, "item.annihilationblade.terminus.tooltip.note.auth", null, LawType.NONE);

      boolean dmgHover = hovered != null && "dmg".equals(hovered.id());
      drawInfoRow(graphics, font, x + 12, tagY + 30, contentW, "DMG",
         Component.translatable("item.annihilationblade.infinite_damage"),
         bp ? COLOR_BP_WHITE : COLOR_RIFT_MAGENTA, bp, dmgHover, alpha);
      showcase.registerRect(x + 12, tagY + 30, contentW, 12, HitKind.TAG, "dmg", "DMG",
         0xF048DC, "item.annihilationblade.terminus.tooltip.note.dmg", null, LawType.NONE);

      // 3. 杀敌 / 耀魂 / 精炼三联数据卡
      int statsY = tagY + 46;
      int cellGap = 5;
      int cellW = (contentW - cellGap * 2) / 3;
      drawStatCell(graphics, font, x + 12, statsY, cellW,
         Component.translatable("item.annihilationblade.tooltip.stat.kills").getString(),
         formatNumber(layout.stats().killCount()), bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, bp, alpha, timeSec);
      showcase.registerRect(x + 12, statsY, cellW, 21, HitKind.STAT, "kills", "kills", 0x40E5FF,
         "item.annihilationblade.terminus.tooltip.note.kills", null, LawType.NONE);

      drawStatCell(graphics, font, x + 12 + cellW + cellGap, statsY, cellW,
         Component.translatable("item.annihilationblade.tooltip.stat.souls").getString(),
         formatNumber(layout.stats().proudSoul()), bp ? COLOR_BP_SILVER : COLOR_CAUSAL_GOLD, bp, alpha, timeSec + 0.7F);
      showcase.registerRect(x + 12 + cellW + cellGap, statsY, cellW, 21, HitKind.STAT, "souls", "souls", 0xFFB845,
         "item.annihilationblade.terminus.tooltip.note.souls", null, LawType.NONE);

      int thirdW = contentW - (cellW + cellGap) * 2;
      drawStatCell(graphics, font, x + 12 + (cellW + cellGap) * 2, statsY, thirdW,
         Component.translatable("item.annihilationblade.tooltip.stat.refine").getString(),
         formatNumber(layout.stats().refine()), bp ? COLOR_BP_WHITE : COLOR_RIFT_MAGENTA, bp, alpha, timeSec + 1.4F);
      showcase.registerRect(x + 12 + (cellW + cellGap) * 2, statsY, thirdW, 21, HitKind.STAT, "refine", "refine", 0xF048DC,
         "item.annihilationblade.terminus.tooltip.note.refine", null, LawType.NONE);

      // 4. 动态 SE 芯片矩阵 + 6 SE 因果联动发光图谱
      int chipY = statsY + 28;
      List<ResourceLocation> effects = layout.activeEffects();
      int seCount = effects.size();
      int cols = layout.chipColumns();
      int rows = seCount == 0 ? 0 : (seCount + cols - 1) / cols;
      int chipW = seCount == 0 ? 0 : (contentW - (cols - 1) * CHIP_GAP) / cols;
      int totalChipH = seCount > 0 ? (rows * CHIP_ROW_STEP - 3) : 0;

      // 先登记全部 SE 芯片中心点，再绘制联动连线，确保线条干净位于芯片下缘/缝隙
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
         showcase.registerRect(cx, cy, chipW, CHIP_HEIGHT, HitKind.SE, eid.toString(), ename.getString(),
            law.accentRgb, null, eid, law);
         if (hovered != null && hovered.kind() == HitKind.SE && eid.toString().equals(hovered.id())) {
            hoveredSeIdx = i;
         }
      }

      // 渲染 6 SE 因果联动正交折线（悬停某 SE 时自动点亮全部关联 SE）
      if (hoveredSeIdx >= 0) {
         int linkCol = withAlpha(bp ? COLOR_BP_WHITE : COLOR_CAUSAL_GOLD, alpha * 0.78F);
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
         int accent = bp ? COLOR_BP_WHITE : EFFECT_ACCENT_POOL[i % EFFECT_ACCENT_POOL.length];
         if (!bp && isLinked) {
            accent = COLOR_CAUSAL_GOLD;
         }
         drawSeChip(graphics, font, cx, cy, chipW, ename, accent, bp, isHov || isActiveLaw, isLinked, alpha, timeSec + i * 0.75F);
      }

      // 5. 附魔回路
      int curY = chipY + (seCount > 0 ? totalChipH + 10 : 0);
      if (!layout.enchantmentLines().isEmpty()) {
         int enchH = 14 + layout.enchantmentLines().size() * 10;
         graphics.fill(x + 12, curY, x + 12 + contentW, curY + enchH, withAlpha(bp ? COLOR_BP_CHIP_BG : COLOR_CELL_BG, alpha));
         graphics.fill(x + 12, curY, x + 12 + contentW, curY + 1, withAlpha(bp ? COLOR_BP_SILVER : COLOR_CAUSAL_GOLD, alpha * 0.65F));
         graphics.drawString(font, Component.translatable("item.annihilationblade.tooltip.section.enchantments"),
            x + 17, curY + 3, withAlpha(bp ? COLOR_BP_WHITE : COLOR_CAUSAL_GOLD, alpha), false);
         int ly = curY + 14;
         int lineColor = withAlpha(bp ? COLOR_BP_SILVER : COLOR_STAR_PALE, alpha);
         for (FormattedCharSequence seq : layout.enchantmentLines()) {
            graphics.drawString(font, seq, x + 17, ly, lineColor, false);
            ly += 10;
         }
         showcase.registerRect(x + 12, curY, contentW, enchH, HitKind.ENCHANT, "enchants", "enchants",
            0x9E3DFF, "item.annihilationblade.terminus.tooltip.note.enchant", null, LawType.NONE);
         curY += enchH + 8;
      }

      // 6. 诗意描述文案
      graphics.fill(x + 12, curY - 4, x + w - 12, curY - 3, withAlpha(bp ? COLOR_BP_MUTED : COLOR_VOID_PURPLE, alpha * 0.38F));
      int descCol = withAlpha(bp ? COLOR_BP_MUTED : COLOR_TEXT_DESC, alpha);
      for (FormattedCharSequence line : layout.descriptionLines()) {
         graphics.drawString(font, line, x + 13, curY, descCol, false);
         curY += 10;
      }

      graphics.disableScissor();

      // 底部呼吸能量脉动线
      float pulse = 0.42F + 0.58F * (0.5F + 0.5F * Mth.sin(timeSec * 2.8F));
      int barW = Math.max(8, (int)((w - 28) * pulse));
      graphics.fill(x + 14, y + h - 5, x + w - 14, y + h - 4, withAlpha(bp ? COLOR_BP_MUTED : COLOR_VOID_PURPLE, alpha * 0.28F));
      graphics.fill(x + 14, y + h - 5, x + 14 + barW, y + h - 4, withAlpha(bp ? COLOR_BP_WHITE : COLOR_SPACE_CYAN, alpha * 0.78F));
   }

   /** 主面板下方 5px 独立微玻璃读数胶囊：显示法则简述、联动共振列表与交互指引（零版本号）。 */
   private static void renderReadoutCapsule(
      GuiGraphics graphics,
      Font font,
      ComputedLayout layout,
      TerminusStickyTooltipController.FrameInteraction inter,
      boolean bp,
      float alpha
   ) {
      int capX = layout.mainX();
      int capY = layout.mainY() + layout.mainH() + 5;
      int capW = layout.mainW();
      int capH = 15;
      if (capY + capH > graphics.guiHeight() - 2) {
         return;
      }
      Component msg = TerminusTooltipShowcaseController.INSTANCE.resolveReadoutText(inter.pinned(), bp, inter.pinProgress());
      int bg = withAlpha(bp ? COLOR_BP_BG : COLOR_ABYSS_BG_TOP, alpha * 0.88F);
      int border = withAlpha(bp ? COLOR_BP_WHITE : (inter.pinned() ? COLOR_CAUSAL_GOLD : COLOR_SPACE_CYAN), alpha * 0.65F);
      graphics.fill(capX, capY, capX + capW, capY + capH, bg);
      graphics.fill(capX, capY, capX + capW, capY + 1, border);
      graphics.fill(capX, capY + capH - 1, capX + capW, capY + capH, withAlpha(border, alpha * 0.35F));
      graphics.fill(capX, capY, capX + 2, capY + capH, border);
      String clipped = ellipsize(font, msg.getString(), capW - 14);
      graphics.drawString(font, clipped, capX + 7, capY + 4, withAlpha(bp ? COLOR_BP_WHITE : COLOR_STAR_PALE, alpha), false);
   }

   private static void drawInfoRow(
      GuiGraphics graphics, Font font, int x, int y, int width,
      String badge, Component value, int accent, boolean bp, boolean hovered, float alpha
   ) {
      int bg = withAlpha(bp ? (hovered ? COLOR_BP_CHIP_HOVER : COLOR_BP_CHIP_BG) : (hovered ? COLOR_CHIP_BG_HOVER : COLOR_CHIP_BG), alpha);
      graphics.fill(x, y, x + width, y + 12, bg);
      graphics.fill(x, y, x + 2, y + 12, withAlpha(accent, alpha));
      if (hovered) {
         graphics.fill(x, y, x + width, y + 1, withAlpha(accent, alpha * 0.78F));
      }
      graphics.drawString(font, badge, x + 5, y + 2, withAlpha(accent, alpha), false);
      String clipped = ellipsize(font, value.getString(), Math.max(24, width - 38));
      graphics.drawString(font, clipped, x + 36, y + 2, withAlpha(bp ? COLOR_BP_WHITE : COLOR_STAR_PALE, alpha), !bp);
   }

   private static void drawStatCell(
      GuiGraphics graphics, Font font, int x, int y, int width,
      String label, String value, int accent, boolean bp, float alpha, float phase
   ) {
      graphics.fill(x, y, x + width, y + 21, withAlpha(bp ? COLOR_BP_CHIP_BG : COLOR_CELL_BG, alpha));
      graphics.fill(x, y, x + width, y + 1, withAlpha(accent, alpha * 0.72F));
      int pulseW = 4 + (int)((width - 8) * (0.45F + 0.55F * (0.5F + 0.5F * Mth.sin(phase * 2.2F))));
      graphics.fill(x + 2, y + 18, x + Math.min(width - 2, pulseW), y + 19, withAlpha(accent, alpha * 0.65F));
      graphics.drawString(font, ellipsize(font, label, width - 8), x + 4, y + 3, withAlpha(bp ? COLOR_BP_MUTED : COLOR_TEXT_SUBTLE, alpha), false);
      graphics.drawString(font, value, x + width - font.width(value) - 4, y + 10, withAlpha(bp ? COLOR_BP_WHITE : COLOR_STAR_PALE, alpha), false);
   }

   private static void drawSeChip(
      GuiGraphics graphics, Font font, int x, int y, int width,
      Component text, int accent, boolean bp, boolean highlighted, boolean linked, float alpha, float phase
   ) {
      int bg = withAlpha(bp ? (highlighted ? COLOR_BP_CHIP_HOVER : COLOR_BP_CHIP_BG) : (highlighted ? COLOR_CHIP_BG_HOVER : COLOR_CHIP_BG), alpha);
      graphics.fill(x, y, x + width, y + CHIP_HEIGHT, bg);
      graphics.fill(x, y, x + width, y + 1, withAlpha(accent, alpha * (highlighted ? 0.96F : (linked ? 0.86F : 0.54F))));
      if (highlighted || linked) {
         graphics.fill(x, y, x + 2, y + CHIP_HEIGHT, withAlpha(accent, alpha));
         graphics.fill(x + width - 1, y, x + width, y + CHIP_HEIGHT, withAlpha(accent, alpha * 0.65F));
      }
      float pulse = 0.5F + 0.5F * Mth.sin(phase * 2.5F);
      int barW = 2 + (int)((width - 4) * (highlighted ? 1.0F : pulse));
      graphics.fill(x + 2, y + CHIP_HEIGHT - 2, x + Math.min(width - 2, barW), y + CHIP_HEIGHT - 1, withAlpha(accent, alpha * 0.72F));
      String clipped = ellipsize(font, text.getString(), Math.max(16, width - 10));
      graphics.drawString(font, clipped, x + 5, y + 3, withAlpha(bp ? COLOR_BP_WHITE : COLOR_STAR_PALE, alpha), false);
   }

   private static void drawOrthogonalCausalLink(GuiGraphics graphics, int x0, int y0, int x1, int y1, int argb) {
      int midY = (y0 + y1) / 2;
      int minX = Math.min(x0, x1);
      int maxX = Math.max(x0, x1);
      graphics.fill(minX, midY, maxX + 1, midY + 1, argb);
      graphics.fill(x0, Math.min(y0, midY), x0 + 1, Math.max(y0, midY) + 1, argb);
      graphics.fill(x1, Math.min(y1, midY), x1 + 1, Math.max(y1, midY) + 1, argb);
      // 节点端小菱形标记
      graphics.fill(x1 - 1, y1 - 1, x1 + 2, y1 + 2, argb);
   }

   /** 经典优雅降级底框（当关闭液态玻璃或处于极低配熔断档时自动接管）。 */
   private static void renderClassicBackdrop(GuiGraphics graphics, int x, int y, int w, int h, boolean bp, float alpha) {
      int top = withAlpha(bp ? COLOR_BP_BG : COLOR_ABYSS_BG_TOP, alpha);
      int bot = withAlpha(bp ? COLOR_BP_BG : COLOR_ABYSS_BG_BOT, alpha);
      graphics.fillGradient(x, y, x + w, y + h, top, bot);
      int borderA = withAlpha(bp ? COLOR_BP_WHITE : COLOR_VOID_PURPLE, alpha * 0.90F);
      int borderB = withAlpha(bp ? COLOR_BP_SILVER : COLOR_SPACE_CYAN, alpha * 0.78F);
      graphics.fill(x, y, x + w, y + 1, borderA);
      graphics.fill(x, y + h - 1, x + w, y + h, borderB);
      graphics.fill(x, y, x + 1, y + h, borderA);
      graphics.fill(x + w - 1, y, x + w, y + h, borderB);
   }

   private static boolean isBlueprintVisual(TerminusStickyTooltipController.FrameInteraction inter) {
      TerminusLiquidGlassPass.DebugPreviewMode dbg = TerminusLiquidGlassPass.INSTANCE.debugPreviewMode();
      if (dbg == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT) {
         return true;
      }
      if (dbg == TerminusLiquidGlassPass.DebugPreviewMode.DEFAULT) {
         return false;
      }
      if (inter.showcase().isLawActive() && inter.showcase().activeLaw() == LawType.VOID_DOMINION
         && inter.showcase().progress() > 0.15F && inter.showcase().progress() < 0.78F) {
         return true;
      }
      return inter.blueprintMix() >= 0.5F;
   }

   private static BladeStats readBladeStats(ItemStack stack) {
      CompoundTag tag = stack.getTag();
      if (tag == null) {
         return new BladeStats(0, 0, 0, ResourceLocation.fromNamespaceAndPath("annihilationblade", "spatial_fracture"));
      }
      CompoundTag bladeState = tag.getCompound("bladeState");
      int kills = bladeState.contains("killCount") ? bladeState.getInt("killCount") : tag.getInt("killCount");
      int souls = bladeState.contains("proudSoul") ? bladeState.getInt("proudSoul") : tag.getInt("proudSoul");
      int refine = bladeState.contains("RepairCounter") ? bladeState.getInt("RepairCounter") : tag.getInt("RepairCounter");
      String rawSa = bladeState.contains("SlashArtsKey") ? bladeState.getString("SlashArtsKey") : tag.getString("SlashArts");
      ResourceLocation saId = (rawSa != null && !rawSa.isEmpty()) ? ResourceLocation.tryParse(rawSa) : null;
      if (saId == null) {
         saId = ResourceLocation.fromNamespaceAndPath("annihilationblade", "spatial_fracture");
      }
      return new BladeStats(kills, souls, refine, saId);
   }

   private static List<ResourceLocation> readActiveSpecialEffects(ItemStack stack) {
      List<ResourceLocation> effects = new ArrayList<>();
      CompoundTag tag = stack.getTag();
      if (tag == null) {
         return effects;
      }
      IForgeRegistry<?> registry = SpecialEffectsRegistry.REGISTRY.get();
      CompoundTag bladeState = tag.getCompound("bladeState");
      ListTag list = bladeState.getList("SpecialEffects", 8);
      for (int i = 0; i < list.size(); i++) {
         ResourceLocation id = ResourceLocation.tryParse(list.getString(i));
         if (id != null && (registry == null || registry.containsKey(id))) {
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
         current.append(name.copy().withStyle(ChatFormatting.LIGHT_PURPLE));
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
