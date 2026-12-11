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
 * 无尽星空（Infinity Stellaris）星穹观测终端自定义 Tooltip 渲染器（Step 8.3 物理液态玻璃双体 smin 升级版）。
 * <p>
 * <ul>
 *   <li>接入 {@link LiquidGlassTooltipPass} 双遍可分离模糊物理液态玻璃管线：主遥测面板与侧挂实时 32 步 Binet 微缩黑洞观测舱经超椭圆 {@code smin} 表面张力融连（窄屏/高 GUI Scale 自动收拢为单面板嵌入式天窗）；</li>
 *   <li>色板全面对齐 Step 7.5 纯深空蓝青金白规范（极夜深靛 {@code #02040D} × 皇家蓝 {@code #2E7BFF} × 切伦科夫冰青 {@code #1DF5FF} × 恒星白热 {@code #EFFBFF} × 克制天文星金 {@code #FFB84D}，0% 粉紫）；</li>
 *   <li>保留原有批处理 2D 外框与静态 PNG 资产作为 {@code FALLBACK} / 关闭配置 / 着色器熔断时的无损回退；</li>
 *   <li>技能芯片动态读取真实 {@code bladeState} 的已挂载 SE 与 SA；完整保留魔龙夜陨共用的 5 个 {@code ...tooltip.stat.*} 键零回归。</li>
 * </ul>
 */
public final class InfinityStellarisTooltipRenderer {
   static final ResourceLocation BLACK_HOLE_BACKGROUND = ResourceLocation.fromNamespaceAndPath(
      "annihilationblade", "textures/gui/infinity_stellaris_black_hole.png"
   );
   static final ResourceLocation STAR_MAP_OVERLAY = ResourceLocation.fromNamespaceAndPath(
      "annihilationblade", "textures/gui/infinity_stellaris_star_map.png"
   );

   static final int BLACK_HOLE_TEXTURE_WIDTH = 1280;
   static final int BLACK_HOLE_TEXTURE_HEIGHT = 853;
   static final int STAR_MAP_TEXTURE_WIDTH = 1734;
   static final int STAR_MAP_TEXTURE_HEIGHT = 907;

   static final int WIDTH = 324;
   static final int MIN_WIDTH = 224;

   // 严格遵循 Step 7.5 纯深空蓝青金白色板（彻底淘汰旧紫电 #7C5CFF，0% 粉紫！）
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
   static final String FINAL_WEAPON_KEY = "item.annihilationblade.infinity_stellaris.tooltip.final_weapon";
   static final String DURABILITY_ETERNAL_KEY = "item.annihilationblade.infinity_stellaris.tooltip.durability.eternal";

   static final AuthorityChip[] AUTHORITY_CHIPS = new AuthorityChip[]{
      new AuthorityChip(
         "auth:flight",
         "item.annihilationblade.infinity_stellaris.tooltip.chip.flight",
         "item.annihilationblade.infinity_stellaris.tooltip.note.authority.flight",
         COLOR_ASTRO_BLUE
      ),
      new AuthorityChip(
         "auth:invulnerable",
         "item.annihilationblade.infinity_stellaris.tooltip.chip.invulnerable",
         "item.annihilationblade.infinity_stellaris.tooltip.note.authority.invulnerable",
         COLOR_STAR_WHITE
      ),
      new AuthorityChip(
         "auth:kill_fallback",
         "item.annihilationblade.infinity_stellaris.tooltip.chip.kill_fallback",
         "item.annihilationblade.infinity_stellaris.tooltip.note.authority.kill_fallback",
         COLOR_ICE_AZURE
      ),
      new AuthorityChip(
         "auth:ritual_forged",
         "item.annihilationblade.infinity_stellaris.tooltip.chip.ritual_forged",
         "item.annihilationblade.infinity_stellaris.tooltip.note.authority.ritual_forged",
         COLOR_BLACKBODY_GOLD
      ),
      new AuthorityChip(
         "auth:fullbright",
         "item.annihilationblade.infinity_stellaris.tooltip.chip.fullbright",
         "item.annihilationblade.infinity_stellaris.tooltip.note.authority.fullbright",
         COLOR_CYAN
      )
   };

   static BufferBuilder activeQuadBatch = null;
   static boolean activeQuadBatchHasVertices = false;
   /** 当前帧整体淡入淡出透明系数（严格仅在 renderWithLayout 渲染作用域内生效并在 finally 归 1.0）。 */
   static float activeMasterAlpha = 1.0F;

   static ItemStack cachedEnchantStack = ItemStack.EMPTY;
   static CompoundTag cachedEnchantTag = null;
   static String cachedEnchantLang = "";
   static List<EnchantmentLine> cachedEnchantmentLines = null;

   private InfinityStellarisTooltipRenderer() {
   }

   /** 单次布局规划结果（供常规悬停、蓄力锁定与调试预览共享，确保蓄满锁定时 0px 跳动）。 */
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

      // 1. 动态读取真实技能芯片（SE + SA）与附魔，按真实行数精确核算面板高度
      List<SkillChip> skillChips = InfinityStellarisTooltipContent.readActiveSkillChips(stack);
      int skillColumns = InfinityStellarisTooltipContent.resolveSkillColumns(font, skillChips, contentWidth);
      int skillRows = skillChips.isEmpty() ? 1 : (skillChips.size() + skillColumns - 1) / skillColumns;
      int skillBlockHeight = skillRows * 14 + 6;

      List<EnchantmentLine> enchantments = InfinityStellarisTooltipContent.getEnchantments(stack);
      int enchantRows = (enchantments.size() + 1) / 2;
      int enchantRowHeight = screenHeight < 300 ? 9 : 10;
      int rawHeight = 166 + skillBlockHeight + Math.max(1, enchantRows) * enchantRowHeight;
      int height = Math.min(rawHeight, Math.max(198, screenHeight - 12));

      // 2. 根据屏幕空间、视觉风格与调试模式规划双体 smin 侧挂黑洞观测舱 或 单面板嵌入式天窗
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
         // 优先右侧停靠；若光标偏右则整组（主面板+观测舱）平滑镜像至光标左侧并翻转观测舱到左肩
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
                  int maxMainX = Math.max(safePadX, screenWidth - safePadX - (int)Math.ceil(dualTotalW));
                  x = Mth.clamp(rightX, safePadX, maxMainX);
               } else {
                  int minMainX = safePadX + (int)Math.ceil(podGap + podOuterR * 2.0F);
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

   /** 常规悬停入口（供外部兼容或无粘滞状态调用）。 */
   public static void render(
      GuiGraphics graphics, Font font, ItemStack stack, List<Component> vanillaLines, int mouseX, int mouseY
   ) {
      ComputedLayout layout = computeLayout(graphics.guiWidth(), graphics.guiHeight(), font, stack, mouseX, mouseY);
      boolean liveBh = EngineConfigSnapshot.current().tooltipBlackHolePreviewEnabled();
      StellarisStickyTooltipController.FrameInteraction interaction = StellarisStickyTooltipController.INSTANCE.snapshotInteraction(liveBh);
      renderWithLayout(graphics, font, stack, vanillaLines, layout, mouseX, mouseY, interaction);
   }

   /** 锁定态接管入口（供 {@code ScreenEvent.Render.Post} 固定坐标渲染，不随鼠标漂移）。 */
   public static void renderPinned(
      GuiGraphics graphics,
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

   /** 核心统一渲染路径：协调背层透明浑天仪折射、物理液态玻璃 4-Pass 管线、经典星海古仪与顶层静止排版。 */
   public static void renderWithLayout(
      GuiGraphics graphics,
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
      // 伴随淡入淡出叠加极微柔的 4.5 GUI px 垂直浮现/轻落位移 + 真空衰变内吸拍阻尼微颤（常态严格归 0.0F 保证字体像素级锐利）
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

      // Step 8.5：基于上一帧精确注册的命中框执行 0 帧延迟悬停检测，并在锁定态重新注册本帧命中表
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
      graphics.pose().pushPose();
      if (Math.abs(totalTx) > 0.01F || Math.abs(totalTy) > 0.01F) {
         graphics.pose().translate(totalTx, totalTy, 0.0F);
      }
      try {
         // 1. 液态玻璃星图夹层模式：优先由 GPU Pass -1 (st_tooltip_armillary) 在 Pass 0 前绘制巨型发光浑天仪、3D 斜椭圆星轨与巡游六芒星符；
         //    仅在极端熔断缺失外域着色器时以 CPU 镂空 72 刻度透明浑天仪无损兜底。
         if (glassEligible && starMapInterlayer && !EngineShaders.tooltipArmillaryReady()) {
            renderTransparentArmillaryBackdrop(
               graphics, x + width * 0.5F, y + height * 0.5F, width, height, screenWidth, screenHeight,
               time, interaction.armillaryExpand()
            );
         }

         // 2. 物理液态玻璃 6-Pass 管线绘制全屏极夜剧场/弯折流星群/五大宇宙法则、外域发光大浑天仪、底板、旋转六芒星夹层、双模黑洞观测舱、蓄力锁环、解析水波与 Pass 4 全屏空间后处理
         boolean renderedLiquidGlass = false;
         LiquidGlassTooltipPass.LayoutSpec activeGlassSpec = null;
         if (glassEligible) {
            activeGlassSpec = new LiquidGlassTooltipPass.LayoutSpec(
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
            renderedLiquidGlass = LiquidGlassTooltipPass.INSTANCE.render(graphics, activeGlassSpec);
         }

         boolean embeddedSkylight = renderedLiquidGlass && g.embeddedSkylight();
         graphics.pose().pushPose();
         graphics.pose().translate(0.0F, 0.0F, 760.0F);
         try {
            if (!renderedLiquidGlass) {
               int marginX = Math.max(0, Math.min(26, (screenWidth - width) / 2 - 4));
               int marginY = Math.max(0, Math.min(24, (screenHeight - height) / 2 - 4));
               InfinityStellarisTooltipChrome.renderClassicAstralFrame(graphics, x, y, width, height, screenWidth, screenHeight, marginX, marginY, time, totalTy, interaction);
               embeddedSkylight = false;
            }
            InfinityStellarisTooltipContent.renderContent(
               graphics, font, stack, vanillaLines, layout.skillChips(), layout.skillColumns(), layout.skillBlockHeight(),
               layout.enchantments(), x, y, width, height, layout.contentWidth(), layout.enchantRowHeight(), time,
               renderedLiquidGlass, embeddedSkylight, interaction.pinned(), showcase
            );
            if (interaction.readoutReveal() > 0.005F) {
               InfinityStellarisTooltipContent.renderFloatingReadoutBar(
                  graphics, font, g, screenWidth, screenHeight, totalTx, totalTy, time, renderedLiquidGlass, masterAlpha,
                  interaction.readoutReveal(), interaction.podZoom(), liveBlackHoleAllowed
               );
            }
         } finally {
            InfinityStellarisTooltipChrome.endQuadBatch();
            graphics.pose().popPose();
         }

         // 3. Pass 5（Step 8.6 方案 B）：仅在核心爆发/停拍的 0.12~0.25s 黄金窗口于顶层文字之上叠极薄光学层（严格护字）
         if (renderedLiquidGlass && activeGlassSpec != null && showcase.topOverlayIntensity() > 0.004F) {
            LiquidGlassTooltipPass.INSTANCE.renderTopOverlay(graphics, activeGlassSpec);
         }
      } finally {
         InfinityStellarisTooltipChrome.endQuadBatch();
         graphics.pose().popPose();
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

   /**
    * 供 {@code /stellaris debug test tooltip [dual|compact|pinned|pure|art|classic|off]} 在活体 3D 世界画面上方直接预览观测终端。
    */
   public static void renderDebugPreview(GuiGraphics graphics) {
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
         mx = Mth.clamp((int)(mc.mouseHandler.xpos() * guiW / (double)winW), 24, Math.max(24, guiW - 24));
         my = Mth.clamp((int)(mc.mouseHandler.ypos() * guiH / (double)winH), 24, Math.max(24, guiH - 24));
      }
      // PINNED / ART / LAW_* 调试模式将面板锚定在屏幕中心，便于用鼠标在面板上自由检验水波、视差与五大宇宙法则演播
      boolean centerAnchor = mode.isPinnedPreview();
      int layoutAnchorX = centerAnchor ? Math.max(24, guiW / 2 - 210) : mx;
      int layoutAnchorY = centerAnchor ? Math.max(24, guiH / 2 - 108) : my;

      ComputedLayout layout = computeLayout(guiW, guiH, mc.font, previewStack, layoutAnchorX, layoutAnchorY);
      StellarisStickyTooltipController.PinnedGeometry g = layout.geometry();
      boolean liveBh = EngineConfigSnapshot.current().tooltipBlackHolePreviewEnabled()
         && mode != LiquidGlassTooltipPass.DebugPreviewMode.ART;
      StellarisStickyTooltipController.FrameInteraction interaction = StellarisStickyTooltipController.INSTANCE.buildDebugInteraction(
         mode,
         g,
         mx,
         my,
         liveBh
      );
      renderWithLayout(graphics, mc.font, previewStack, List.of(previewStack.getHoverName()), layout, mx, my, interaction);
   }

   static ItemStack cachedPreviewBlade = ItemStack.EMPTY;

   static ItemStack createPreviewBladeStack(Minecraft mc) {
      if (mc.player != null) {
         ItemStack held = mc.player.getMainHandItem();
         if (QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport.isInfinityStellaris(held)) {
            return held;
         }
      }
      if (!cachedPreviewBlade.isEmpty()) {
         return cachedPreviewBlade;
      }
      ItemStack stack = new ItemStack(mods.flammpfeil.slashblade.init.SBItems.slashblade);
      CompoundTag root = stack.getOrCreateTag();
      CompoundTag bladeState = new CompoundTag();
      bladeState.putString("translationKey", "item.annihilationblade.infinity_stellaris");
      bladeState.putFloat("baseAttackModifier", InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER);
      bladeState.putInt("killCount", 9999);
      bladeState.putInt("proudSoul", 128000);
      bladeState.putInt("RepairCounter", 256);
      bladeState.putString("SpecialAttackType", "annihilationblade:vacuum_decay_collapse");
      ListTag seList = new ListTag();
      seList.add(net.minecraft.nbt.StringTag.valueOf("annihilationblade:entropy_dissolution"));
      seList.add(net.minecraft.nbt.StringTag.valueOf("annihilationblade:cosmic_string_cut"));
      seList.add(net.minecraft.nbt.StringTag.valueOf("annihilationblade:gamma_thunderburst"));
      seList.add(net.minecraft.nbt.StringTag.valueOf("annihilationblade:curvature_rupture"));
      bladeState.put("SpecialEffects", seList);
      root.put("bladeState", bladeState);
      stack.setHoverName(Component.translatable("item.annihilationblade.infinity_stellaris"));
      cachedPreviewBlade = stack;
      return stack;
   }

   /**
    * 在物理液态玻璃 Pass 0 局部拷屏之前绘制纯镂空背层 72 刻度透明浑天仪：
    * 常态微淡克制不挡背包，满环锁定后平滑舒展华丽呈现，并被液态玻璃厚倒角自动物理折射与色散。
    */
   static void renderTransparentArmillaryBackdrop(
      GuiGraphics graphics,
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

      graphics.pose().pushPose();
      graphics.pose().translate(0.0F, 0.0F, 740.0F);
      graphics.enableScissor(0, 0, screenWidth, screenHeight);
      try {
         Matrix4f matrix = graphics.pose().last().pose();
         InfinityStellarisTooltipChrome.beginQuadBatch();
         InfinityStellarisTooltipChrome.drawOuterArmillaryScaled(matrix, cx, cy, radius, time, alphaMul);
         InfinityStellarisTooltipChrome.endQuadBatch();
      } finally {
         InfinityStellarisTooltipChrome.endQuadBatch();
         graphics.disableScissor();
         graphics.pose().popPose();
      }
   }



   record AuthorityChip(String id, String key, String noteKey, int color) {
   }

   record SkillChip(ResourceLocation effectId, boolean slashArt, Component label, int color) {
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
