package QWQ.QingYi.annihilationblade.annihilation_blade.client;

import QWQ.QingYi.annihilationblade.annihilation_blade.item.ItemAnnihilationBlade;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusBlueprintInspector;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusBlueprintOverlayRenderer;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusCausalField;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusCausalVfxRenderer;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusLiquidGlassPass;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusPoemDirector;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusResonanceField;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusResonanceVfxRenderer;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusShardField;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusStickyTooltipController;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipBladeRenderer;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipProjection;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipShowcaseController;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipShowcaseController.HitEntry;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipShowcaseController.HitKind;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipShowcaseController.LawType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.registry.SpecialEffectsRegistry;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.RegistryManager;
import org.joml.Matrix4f;

/**
 * 湮灭之刃·终焉 Tooltip 4.0 渲染器（黑洞奇点骤胀编导 × 万花筒千星散花碎镜星群 × 360° 外环夹层真穿插）。
 * <p>
 * 彻底淘汰传统矩形面板、底部外挂提示黑条与原版 {@code §} 彩虹杂色，采用 5 阶段立体穿插管线：
 * <ol>
 *   <li><b>Z1 背层</b>：奇点骤胀 3D RK4 零测地线史瓦西黑洞 + 5 层星云吸积盘 + 360° 外环后半圈 + 硬件 1:1 折射源拷屏；</li>
 *   <li><b>Z2A 环后夹层</b>：位于 360° 外环前半圈之后的万花筒碎镜（含核心/流动铭文/微镜）及锐利去彩虹化文字；</li>
 *   <li><b>Z3 穿插外环</b>：360° 星渊外环前半圈以饱满流光大胆劈过 Z2A 碎镜与文字前方；</li>
 *   <li><b>Z2B 环前夹层</b>：位于外环前方的碎镜、光标悬停/因果凝滞置顶碎镜、绕视界弯曲引力因果弧线与略放大 3D 刀体；</li>
 *   <li><b>Z4 法则层</b>：1 SA + 6 SE 全屏空间变形/斜斩错位/蓝图 CRT 归零后处理。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusTooltipRenderer {
   // ── 统一终焉冷冽五阶色板（彻底清洗老式 MC § 彩虹杂色） ──
   private static final int COLOR_PORCELAIN       = 0xFFF5FAFF;
   private static final int COLOR_ICE_CYAN        = 0xFF3CEBFF;
   private static final int COLOR_SILVER_ICE      = 0xFFDCEBFF;
   private static final int COLOR_LAVENDER        = 0xFFC29BFF;
   private static final int COLOR_SUBTLE_BLUE     = 0xFF9AB4D6;
   private static final int COLOR_RIFT_MAGENTA    = 0xFFF048D6;
   private static final int COLOR_CAUSAL_GOLD_SOFT = 0xFFF4E6C8;
   private static final int COLOR_CAUSAL_GOLD_BRIGHT = 0xFFFFE59E;

   // ── 极简黑白蓝图域（100% 纯黑瓷白苍银，0% 杂色） ──
   private static final int COLOR_BP_WHITE        = 0xFFF5FAFF;
   private static final int COLOR_BP_SILVER       = 0xFFB8CBE8;
   private static final int COLOR_BP_MUTED        = 0xFF8C9BB2;

   // ── Classic / Fallback 回退底板色 ──
   private static final int COLOR_CLASSIC_BG_TOP  = 0xEC050818;
   private static final int COLOR_CLASSIC_BG_BOT  = 0xF2030510;

   private static final Pattern LEGACY_COLOR_PATTERN = Pattern.compile("§[0-9a-fA-Fk-oK-OrR]");

   private static final String[] ARCHIVE_CODES = new String[]{
      "[REDACTED]",
      "r_s = 2GM/c²",
      "0x00 // TERMINUS"
   };

   // 底部至右下 6 枚 SE 顺黑洞右翼冰青旋臂的双弧非对称锚位 (xMul, yMul, defaultFront)
   private static final float[][] SE_SPIRAL_SLOTS = new float[][]{
      {-0.44F,  0.86F, 0.0F}, // BACK：故意让 360° 外环前半圈斜劈过，悬停即浮升至前层
      { 0.44F,  0.86F, 1.0F}, // FRONT：与 SE 0 形成鲜明前后夹层穿插
      { 0.98F,  0.50F, 0.0F}, // BACK
      {-0.10F,  1.14F, 1.0F}, // FRONT
      { 0.72F,  1.08F, 1.0F}, // FRONT
      { 1.08F,  0.18F, 0.0F}, // BACK
      {-0.72F,  0.98F, 1.0F}, // 扩展槽 7
      { 1.08F,  0.84F, 0.0F}  // 扩展槽 8
   };

   public record BladeStats(int killCount, int proudSoul, int refine, @Nullable ResourceLocation slashArtId) {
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
      List<ResourceLocation> activeEffects,
      List<String> enchantTexts,
      List<TerminusPoemDirector.PoemClauseEntry> poemEntries,
      TerminusStickyTooltipController.PinnedGeometry geometry
   ) {
   }

   private static ItemStack cachedEnchantStack = ItemStack.EMPTY;
   @Nullable private static CompoundTag cachedEnchantTag;
   private static String cachedEnchantLang = "";
   private static List<String> cachedEnchantTexts = List.of();
   private static final float[] TEXT_PROJ_TMP = new float[2];
   private static final float[] TAG_QUAD_X = new float[4];
   private static final float[] TAG_QUAD_Y = new float[4];
   private static final Matrix4f SHEAR_MAT_TMP = new Matrix4f();
   private static long lastInspectNs;
   private static String lastWhisperShardId = "";
   private static float hoveredWhisperDwellSec;
   private static long lastWhisperNs;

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
            1.0F, 1.0F, 1.0F, inter.showcase()
         );
      }
      renderWithLayout(graphics, font, stack, vanillaLines, layout, mouseX, mouseY, inter);
   }

   public static ComputedLayout computeLayout(int screenW, int screenH, Font font, ItemStack stack, int mouseX, int mouseY) {
      float R = Mth.clamp(Math.min(screenW * 0.24F, screenH * 0.34F), 100.0F, 144.0F);
      float safePadX = Math.min(screenW * 0.44F, R * 1.48F + 24.0F);
      float safePadY = Math.min(screenH * 0.44F, R * 1.24F + 20.0F);

      // 星群中心智能避让屏幕四边，避免贴边格子裁断外圈碎镜
      float cx = mouseX + R * 0.42F;
      if (cx + safePadX > screenW - 8.0F) {
         cx = mouseX - R * 0.42F;
      }
      cx = Mth.clamp(cx, safePadX, Math.max(safePadX, screenW - safePadX));
      float cy = Mth.clamp((float)mouseY, safePadY, Math.max(safePadY, screenH - safePadY));

      int mainW = Math.round(R * 2.18F);
      int mainH = Math.round(R * 1.88F);
      int mainX = Math.round(cx - mainW * 0.5F);
      int mainY = Math.round(cy - mainH * 0.5F);

      BladeStats stats = readBladeStats(stack);
      List<ResourceLocation> activeEffects = readActiveSpecialEffects(stack);
      List<String> enchantTexts = readCleanEnchantTexts(stack);
      List<TerminusPoemDirector.PoemClauseEntry> poemEntries = TerminusPoemDirector.INSTANCE.poemEntries();

      TerminusStickyTooltipController.PinnedGeometry geom = new TerminusStickyTooltipController.PinnedGeometry(
         mainX, mainY, mainW, mainH, screenW, screenH, mouseX, mouseY
      );
      return new ComputedLayout(cx, cy, R, mainX, mainY, mainW, mainH, stats, activeEffects, enchantTexts, poemEntries, geom);
   }

   /** 居中调试布局（供 /terminus debug test tooltip 直接居中审片）。 */
   public static ComputedLayout computeCenteredDebugLayout(int screenW, int screenH, Font font, ItemStack stack) {
      ComputedLayout base = computeLayout(screenW, screenH, font, stack, screenW / 2, screenH / 2);
      float cx = screenW * 0.5F;
      float cy = screenH * 0.5F;
      int mainX = Math.round(cx - base.mainW() * 0.5F);
      int mainY = Math.round(cy - base.mainH() * 0.5F);
      TerminusStickyTooltipController.PinnedGeometry geom = new TerminusStickyTooltipController.PinnedGeometry(
         mainX, mainY, base.mainW(), base.mainH(), screenW, screenH, cx, cy
      );
      return new ComputedLayout(
         cx, cy, base.clusterRadius(), mainX, mainY, base.mainW(), base.mainH(),
         base.stats(), base.activeEffects(), base.enchantTexts(), base.poemEntries(), geom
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
      float cx = geom.centerX();
      float cy = geom.centerY();
      float r = Mth.clamp(geom.mainW() / 2.18F, 100.0F, 144.0F);
      ComputedLayout locked = new ComputedLayout(
         cx, cy, r, (int)geom.mainX(), (int)geom.mainY(), (int)geom.mainW(), (int)geom.mainH(),
         fresh.stats(), fresh.activeEffects(), fresh.enchantTexts(), fresh.poemEntries(), geom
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
      float shakeX = Math.abs(inter.shakeOffsetX()) > 0.02F ? inter.shakeOffsetX() : 0.0F;
      float shakeY = Math.abs(inter.shakeOffsetY()) > 0.02F ? inter.shakeOffsetY() : 0.0F;

      TerminusLiquidGlassPass.LayoutSpec spec = new TerminusLiquidGlassPass.LayoutSpec(
         layout.mainX(), layout.mainY(), layout.mainW(), layout.mainH(),
         mouseX, mouseY, graphics.guiWidth(), graphics.guiHeight(),
         timeSec, inter
      );

      // ── 1. 构建并步进万花筒碎镜物理星群（CORE + 结构化诗句/附魔/档案 LORE + 200+ MICRO） ──
      String cleanTitle = stripLegacyColorCodes((titleLines.isEmpty() ? stack.getHoverName() : titleLines.get(0)).getString());
      List<TerminusShardField.CoreSpec> coreSpecs = buildCoreSpecs(font, layout, cleanTitle);
      List<TerminusShardField.LoreSpec> loreSpecs = buildLoreSpecs(font, layout, graphics.guiWidth());
      int layoutHash = computeTopologyHash(layout, cleanTitle, coreSpecs, loreSpecs.size());

      TerminusShardField field = TerminusShardField.INSTANCE;
      field.update(
         layout.clusterCx(), layout.clusterCy(), layout.clusterRadius(),
         graphics.guiWidth(), graphics.guiHeight(),
         layoutHash, coreSpecs, loreSpecs, mouseX, mouseY, timeSec, inter,
         TerminusStickyTooltipController.INSTANCE
      );

      // 优先收集可点击凸多边形与 4 顶点斜切微晶按钮命中框（与实际 3D 渲染投影 + 震屏偏移 1:1 严格同位）
      TerminusTooltipShowcaseController showcase = TerminusTooltipShowcaseController.INSTANCE;
      if (inter.pinned()) {
         showcase.beginHitCollection(shakeX, shakeY);
         registerInteractiveShardHits(showcase, field, font, bpVisual, inter.pinned(), shakeX, shakeY);
      }

      // 步进 T1.6-E 蓝图结构解析与单线因果溯源中枢（严格在 Z1.2 刀体、Z1.5 因果场、Z2 碎镜前同帧同步！）
      long nowNs = System.nanoTime();
      float inspectDt = lastInspectNs == 0L ? (1.0F / 60.0F) : Mth.clamp((nowNs - lastInspectNs) / 1.0E9F, 0.0005F, 0.05F);
      lastInspectNs = nowNs;
      boolean blockedByShardOrButton = inter.pinned()
         && (showcase.hitTest(mouseX, mouseY) != null
            || field.findInteractiveShardAt(mouseX - shakeX, mouseY - shakeY, 4.0F) != null);
      TerminusBlueprintInspector.INSTANCE.update(
         TerminusCausalField.INSTANCE, field, inter,
         graphics.guiWidth(), graphics.guiHeight(),
         mouseX, mouseY, blockedByShardOrButton, inspectDt
      );

      graphics.pose().pushPose();
      graphics.pose().translate(shakeX, shakeY, 720.0F);

      // ─────────── Pass Z1：奇点骤胀黑洞 + 5 层星云吸积盘 + 360° 外环后半圈 + 硬件拷屏至折射源 ───────────
      boolean usedShader = TerminusLiquidGlassPass.INSTANCE.renderBlackHoleBack(graphics, spec);

      if (!usedShader) {
         // Classic / Fallback 档位优雅降级
         renderClassicFallback(graphics, font, stack, cleanTitle, layout, bpVisual, masterAlpha);
         graphics.pose().popPose();
         return;
      }

      // T1.6-B/E：在 Z1 黑洞背层合成后、Z2A 碎镜层之前绘制真实 OBJ 三维刀体（含蓝图刀身×刀鞘微分离与 CAD 特征线稿）；
      // T1.6-D/E：紧随刀体后绘制 Pass Z1.5 全分辨率空间因果干涉场（持久断口、涡眼导流丝、黑金偏折镜、蓝图聚焦退暗），
      // 两者任意一方写入后统一刷新一次 screenCopy 供 Z2A/Z2B 万花筒碎镜真实折射（零活动 FBO 自采样、零压字）！
      boolean bladeDrawn = TerminusTooltipBladeRenderer.render(
         graphics, inter, field.centerX(), field.centerY(), field.clusterRadius(),
         timeSec, TerminusBlueprintInspector.INSTANCE.snapshotBladeGuide()
      );
      boolean causalDrawn = TerminusCausalVfxRenderer.INSTANCE.renderPersistentFieldPass(graphics, spec, field);
      if (bladeDrawn || causalDrawn) {
         TerminusLiquidGlassPass.INSTANCE.recaptureShardBackdrop();
      }
      // 锁定交互期间以 0.30s 间隔低开销录制真过去帧环形快照（供「因果坍缩」冻结真实 T -0.90s 过去宇宙）
      TerminusResonanceVfxRenderer.INSTANCE.recordHistoryRingIfDue(spec);
      // T1.6-F Pass Z1.6：SA 全4断口真旋转拓扑板块 + Ψ-0k 立体镜廊与真过去帧 + Ø-01 3D 球面蓝图穹壳 + 六律法典星环
      boolean resonanceDrawn = TerminusResonanceVfxRenderer.INSTANCE.renderResonanceFieldPass(graphics, spec, field);
      if (resonanceDrawn) {
         TerminusLiquidGlassPass.INSTANCE.recaptureShardBackdrop();
      }

      TerminusPoemDirector.ClosingSnapshot closing = inter.closing();
      boolean dismissing = closing.active() || inter.singularityDismissProgress() > 0.001F;
      boolean shardsVisible = (dismissing && inter.shardDeployProgress() > 0.004F)
         || (!dismissing && inter.shardDeployProgress() > 0.004F && inter.panelOpacity() > 0.015F);

      // ─────────── Pass Z2A：环后夹层流星光尾 + 环后 3D 幻影剑 + 万花筒碎镜 + 环后碎镜文字 ───────────
      if (shardsVisible) {
         TerminusLiquidGlassPass.INSTANCE.renderShardMeteorTrails(graphics, field, masterAlpha, bpVisual, false);
         if (!dismissing) {
            TerminusResonanceVfxRenderer.INSTANCE.renderResonanceGeometryLayer(graphics, spec, TerminusCausalField.INSTANCE, field, false);
         }
         TerminusLiquidGlassPass.INSTANCE.renderShardPass(graphics, spec, field, false);
         renderShardLayerContent(graphics, font, stack, field, inter, bpVisual, masterAlpha, shakeX, false);
      }
      graphics.flush();

      // ─────────── Pass Z3：360° 星渊外环前半圈饱满穿插（大胆劈过 Z2A 碎镜、流星雨与背半程 3D 幻影剑！） ───────────
      TerminusLiquidGlassPass.INSTANCE.renderBlackHoleFront(graphics, spec);

      // ─────────── Pass Z2B：环前流星 + 环前碎镜 + 诗句弧线 + 环前 3D 幻影剑/金属因果锁链/全息时序残影 + 核心文字（永不压字！） ───────────
      if (shardsVisible) {
         TerminusLiquidGlassPass.INSTANCE.renderShardMeteorTrails(graphics, field, masterAlpha, bpVisual, true);
         TerminusLiquidGlassPass.INSTANCE.renderShardPass(graphics, spec, field, true);
         TerminusLiquidGlassPass.INSTANCE.renderPoemSequenceArcs(graphics, field, masterAlpha * inter.panelOpacity(), bpVisual, timeSec);
         // 蓝图态正在聚焦断口/涡眼时关闭泛化多条 SE 弧线，全权交由蓝图单线溯源层（绝不六线占屏）
         if (!TerminusBlueprintInspector.INSTANCE.hasActiveFocus()) {
            TerminusShardField.Shard hoveredSeShard = findHoveredSeShard(field, inter);
            if (hoveredSeShard != null) {
               TerminusLiquidGlassPass.INSTANCE.renderCurvedCausalArcs(graphics, field, hoveredSeShard, masterAlpha * inter.panelOpacity(), bpVisual, timeSec);
            }
         }
         if (!dismissing) {
            TerminusResonanceVfxRenderer.INSTANCE.renderResonanceGeometryLayer(graphics, spec, TerminusCausalField.INSTANCE, field, true);
         }
         renderShardLayerContent(graphics, font, stack, field, inter, bpVisual, masterAlpha, shakeX, true);
         if (!dismissing) {
            renderFinalVerseWhisper(graphics, font, field, bpVisual, masterAlpha * inter.panelOpacity());
            renderHoveredResonanceWhisper(graphics, font, field, inter, bpVisual, masterAlpha * inter.panelOpacity());
         }
      }

      // 物理火花 / 牵引光丝 / 潮汐电弧 + T1.6-D「归墟回响」逆溯残影 + T1.6-F 精确避碰时差微标
      if (shardsVisible || dismissing) {
         float vfxAlpha = dismissing ? masterAlpha : (masterAlpha * inter.panelOpacity());
         TerminusLiquidGlassPass.INSTANCE.renderPhysicsVfx(graphics, field, vfxAlpha, bpVisual, timeSec, inter.singularityDismissProgress());
         if (!dismissing) {
            TerminusCausalVfxRenderer.INSTANCE.renderRewindOverlayVfx(graphics, field, vfxAlpha, bpVisual, timeSec);
            TerminusResonanceVfxRenderer.INSTANCE.renderTimeWindowStamps(
               graphics, font, field, inter, vfxAlpha, bpVisual
            );
         }
      }

      // T1.6-E Pass Z2B+：蓝图结构解析 CAD 测绘层（刀鞘分离导轨、扫描波逐点显现 Δ/Ω 编号、1~2 条单线溯源与弯折角标尺）
      if (shardsVisible && !dismissing) {
         TerminusBlueprintOverlayRenderer.INSTANCE.render(
            graphics, font, TerminusCausalField.INSTANCE, field, inter, timeSec, shakeX, shakeY
         );
      }

      // T1.6-C E 键闭幕落句「结局自会俯首。」（紧贴全分辨率 GPU 白点与太刀细刃寒芒，随扫锋逐字浮现）
      if (closing.active() && (closing.quoteAlpha() > 0.008F || closing.preludeAlpha() > 0.008F)) {
         renderClosingQuote(graphics, font, layout.clusterCx(), layout.clusterCy(), closing, bpVisual, masterAlpha);
      }

      // 纯享观星/惯性滑行底部极克制无框微字提示
      if (inter.pinned() && inter.panelOpacity() < 0.36F) {
         renderPureGazeHudHint(graphics, font, inter, bpVisual, masterAlpha);
      }

      graphics.flush();
      graphics.pose().popPose();

      // ─────────── Pass Z4：1 SA + 6 SE 全屏空间变形 / 斜斩错位 / 蓝图 CRT 归零后处理 ───────────
      TerminusLiquidGlassPass.INSTANCE.renderPostLawAndOverlay(graphics, spec);
   }

   /** 构建对数旋臂非对称核心碎镜规格（彻底打破上下方框，视界中心 100% 镂空）。 */
   private static List<TerminusShardField.CoreSpec> buildCoreSpecs(Font font, ComputedLayout layout, String cleanTitle) {
      float R = layout.clusterRadius();
      List<TerminusShardField.CoreSpec> list = new ArrayList<>(12);

      // 1. 左上主皇冠碎镜：3D 放大刀体 + 主标题 + 副标题 + 右上角微晶开关区
      // 两态共用一个实体。留足较长副标题的宽度，切换时只换字和材质。
      String sub = titleSubtitle(false);
      int subWidth = Math.max(font.width(sub), font.width(titleSubtitle(true)));
      float titleW = Mth.clamp(Math.max(font.width(cleanTitle) + 74.0F, subWidth + 36.0F), 146.0F, 198.0F);
      list.add(new TerminusShardField.CoreSpec(
         TerminusShardField.CoreRole.TITLE, "title", "", cleanTitle, sub,
         titleW, 32.0F, -0.72F * R, -0.84F * R, 0.04F, false, null, LawType.NONE, -1
      ));

      // 2. 右上 SA 锐角菱镜
      ResourceLocation saId = layout.stats().slashArtId();
      String saName = stripLegacyColorCodes(resolveSlashArtName(saId).getString());
      float saW = Mth.clamp(font.width(saName) + 34.0F, 92.0F, 148.0F);
      list.add(new TerminusShardField.CoreSpec(
         TerminusShardField.CoreRole.SA, "sa", "SA", saName, "",
         saW, 20.0F, 0.74F * R, -0.78F * R, 0.08F, true, saId, LawType.fromId(saId), -1
      ));

      // 3. 右中 AUTH + DMG 权能双行斜切棱镜
      String authRaw = stripLegacyColorCodes(Component.translatable("item.annihilationblade.passive").getString());
      String authClean = authRaw.replaceFirst("^权柄\\s*[：:]\\s*", "").replaceFirst("^Authority\\s*:\\s*", "");
      String dmgClean = stripLegacyColorCodes(Component.translatable("item.annihilationblade.infinite_damage").getString());
      float authW = Mth.clamp(Math.max(font.width(authClean) + 28.0F, font.width(dmgClean) + 28.0F), 124.0F, 166.0F);
      list.add(new TerminusShardField.CoreSpec(
         TerminusShardField.CoreRole.AUTH_DMG, "auth_dmg", "AUTH", authClean, dmgClean,
         authW, 28.0F, 1.04F * R, -0.22F * R, 0.34F, true, null, LawType.NONE, -1
      ));

      // 4. 左下测绘三联阶梯微晶（杀敌 / 耀魂 / 精炼）
      String kLbl = stripLegacyColorCodes(Component.translatable("item.annihilationblade.tooltip.stat.kills").getString());
      String kVal = formatNumber(layout.stats().killCount());
      list.add(new TerminusShardField.CoreSpec(
         TerminusShardField.CoreRole.STAT_KILLS, "kills", kLbl, kVal, "",
         Math.max(66.0F, font.width(kLbl) + font.width(kVal) + 18.0F), 18.0F,
         -1.02F * R, -0.02F * R, 0.06F, true, null, LawType.NONE, -1
      ));

      String sLbl = stripLegacyColorCodes(Component.translatable("item.annihilationblade.tooltip.stat.souls").getString());
      String sVal = formatNumber(layout.stats().proudSoul());
      list.add(new TerminusShardField.CoreSpec(
         TerminusShardField.CoreRole.STAT_SOULS, "souls", sLbl, sVal, "",
         Math.max(66.0F, font.width(sLbl) + font.width(sVal) + 18.0F), 18.0F,
         -0.96F * R, 0.30F * R, 0.36F, false, null, LawType.NONE, -1
      ));

      String rLbl = stripLegacyColorCodes(Component.translatable("item.annihilationblade.tooltip.stat.refine").getString());
      String rVal = formatNumber(layout.stats().refine());
      list.add(new TerminusShardField.CoreSpec(
         TerminusShardField.CoreRole.STAT_REFINE, "refine", rLbl, rVal, "",
         Math.max(66.0F, font.width(rLbl) + font.width(rVal) + 18.0F), 18.0F,
         -0.82F * R, 0.60F * R, 0.22F, true, null, LawType.NONE, -1
      ));

      // 5. 底部至右下动态 SE 因果星簇（完全打破传统表格，顺右翼冰青旋臂放射错落）
      List<ResourceLocation> effects = layout.activeEffects();
      int seLimit = Math.min(effects.size(), SE_SPIRAL_SLOTS.length);
      for (int i = 0; i < seLimit; i++) {
         ResourceLocation eid = effects.get(i);
         String ename = stripLegacyColorCodes(resolveEffectDisplayName(eid).getString());
         LawType law = LawType.fromId(eid);
         float[] slot = SE_SPIRAL_SLOTS[i];
         float seW = Mth.clamp(font.width(ename) + 18.0F, 74.0F, 118.0F);
         float tint = (i % 3 == 0) ? 0.10F : ((i % 3 == 1) ? 0.38F : 0.62F);
         list.add(new TerminusShardField.CoreSpec(
            TerminusShardField.CoreRole.SE, eid.toString(), "", ename, "",
            seW, 18.0F, slot[0] * R, slot[1] * R, tint, slot[2] > 0.5F, eid, law, i
         ));
      }

      return list;
   }

   /** 构建中层千星散花流动铭文碎镜（结构化 4 句诗意分句 + 附魔短条 + 3 枚现实删档符）。 */
   private static List<TerminusShardField.LoreSpec> buildLoreSpecs(Font font, ComputedLayout layout, int screenW) {
      List<TerminusShardField.LoreSpec> list = new ArrayList<>(TerminusShardField.MAX_LORE_SHARDS);
      float poemMaxBoxW = Mth.clamp(screenW * 0.44F, 128.0F, 206.0F);
      boolean mutatedNow = TerminusPoemDirector.INSTANCE.isFinalVerseMutated();

      // 1. 结构化四语言诗句（前三句 7 片漂流分句 + 第 4 句 1 片终章孤片，永不被附魔挤掉）
      List<TerminusPoemDirector.PoemClauseEntry> poemEntries = layout.poemEntries();
      for (int i = 0; i < poemEntries.size() && list.size() < TerminusShardField.MAX_LORE_SHARDS; i++) {
         TerminusPoemDirector.PoemClauseEntry entry = poemEntries.get(i);
         if (entry.finalVerse()) {
            // 终章孤片预留「执此刃者 / 无需胜利」双态较宽者，吞噬改字时零布局重建、零物理丢失！
            int maxPx = Math.max(font.width(entry.initialText()), font.width(entry.mutatedText()));
            float w = Mth.clamp(maxPx * 0.88F + 16.0F, 56.0F, poemMaxBoxW);
            String curText = entry.textForState(mutatedNow);
            float tint = mutatedNow ? TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED : TerminusPoemDirector.FINAL_VERSE_TINT_INITIAL;
            list.add(new TerminusShardField.LoreSpec(
               curText, entry.initialText(), w, 15.0F, tint,
               TerminusShardField.LoreCategory.POEM_FINAL_VERSE,
               entry.poemLine(), entry.clauseIndex(), entry.totalClauses()
            ));
         } else {
            String c = entry.initialText();
            float w = Mth.clamp(font.width(c) * 0.86F + 14.0F, 52.0F, poemMaxBoxW);
            float tint = (entry.poemLine() % 2 == 0) ? 0.44F : 0.64F;
            list.add(new TerminusShardField.LoreSpec(
               c, "", w, 14.0F, tint,
               TerminusShardField.LoreCategory.POEM_VERSE,
               entry.poemLine(), entry.clauseIndex(), entry.totalClauses()
            ));
         }
      }

      // 2. 常规附魔拆散为流动小词条碎镜（不再占据大块位置！）
      List<String> enchants = layout.enchantTexts();
      int enchCap = Math.min(enchants.size(), 16);
      for (int i = 0; i < enchCap && list.size() < TerminusShardField.MAX_LORE_SHARDS - ARCHIVE_CODES.length; i++) {
         String e = enchants.get(i);
         float w = Mth.clamp(font.width(e) * 0.82F + 12.0F, 48.0F, 108.0F);
         list.add(new TerminusShardField.LoreSpec(
            e, "", w, 13.0F, 0.14F + (i % 3) * 0.08F,
            TerminusShardField.LoreCategory.ENCHANT, -1, -1, 0
         ));
      }

      // 3. 现实删档与奇点物理微铭文
      for (int i = 0; i < ARCHIVE_CODES.length && list.size() < TerminusShardField.MAX_LORE_SHARDS; i++) {
         String code = ARCHIVE_CODES[i];
         float w = Mth.clamp(font.width(code) * 0.80F + 12.0F, 48.0F, 92.0F);
         list.add(new TerminusShardField.LoreSpec(
            code, "", w, 12.0F, 0.92F,
            TerminusShardField.LoreCategory.ARCHIVE, -1, -1, 0
         ));
      }

      return list;
   }

   /** 为所有核心碎镜与嵌入裂边的「观星 / 蓝图」伴生菱形晶粒注册精确命中框（与 3D 悬浮渲染投影 + 震屏偏移 0.00px 同位）。 */
   private static void registerInteractiveShardHits(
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
      // 先注册 BACK 层，再注册 FRONT 层，保证命中检测（倒序遍历）永远优先前层！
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
               default -> {}
            }
         }
      }
      // 最后注册主皇冠右上裂边伴生的「观星 / 蓝图」微型晶粒，确保点击优先级高于皇冠本体且跟随 360° 任意位置与倾角！
      if (pinned && titleShardRef != null && titleShardRef.active
         && titleShardRef.swallowPhase == TerminusShardField.SwallowPhase.NORMAL) {
         TerminusShardField.Shard s = titleShardRef;
         float hw = s.boxW * 0.5F;
         float hh = s.boxH * 0.5F;
         String bpTxt = stripLegacyColorCodes(Component.translatable(
            bp ? "item.annihilationblade.terminus.tooltip.badge.void" : "item.annihilationblade.terminus.tooltip.badge.blueprint"
         ).getString());
         String gazeTxt = stripLegacyColorCodes(Component.translatable(
            "item.annihilationblade.terminus.tooltip.badge.gaze"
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

   /** 渲染属于指定深度夹层（BACK / FRONT）的碎镜内部全息悬浮文字与 3D 刀体（逐碎镜扫描波同步变色 + 蓝图溯源读数退让）。 */
   private static void renderShardLayerContent(
      GuiGraphics graphics,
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

      // 常规批 → 正被拖拽碎镜最后提交，确保抓起拖动的碎片文字永远稳居最顶层
      for (int dragPass = 0; dragPass < 2; dragPass++) {
         boolean wantDragged = (dragPass == 1);

         // 1. 先绘制中层千星散花流动铭文碎镜（带 Z 轴悬浮视差 + 压按倾斜联动 + 扫描波逐片过渡 + 蓝图聚焦退让）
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
            float shardU = Mth.clamp((s.curX + shakeX) / (float)guiW, 0.0F, 1.0F);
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

            // 诗句碎镜在任何分辨率下优先微调缩放完整显示，绝不对最长英文分句打省略号！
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

            graphics.pose().pushPose();
            applyFloatingText3DPose(graphics, s, 3.6F, txtBaseScale);

            if (s.isFinalVerse() && poemDir.isEtchSweepActive()) {
               // 对侧滑出改字瞬间：随 GPU 蚀刻扫线从旧字柔隐过渡至炽亮新字「无需胜利」
               float sweep = poemDir.etchSweepProgress();
               float crossfade = (float)Math.exp(-Math.pow((sweep - 0.50F) / 0.16F, 2.0));
               float dipAlpha = textAlpha * (1.0F - 0.42F * crossfade);
               int voidEtch = sweep >= 0.48F ? COLOR_CAUSAL_GOLD_BRIGHT : COLOR_CAUSAL_GOLD_SOFT;
               int etchCol = lerpRgb(voidEtch, COLOR_BP_WHITE, localBp);
               int tw = font.width(displayText);
               graphics.drawString(font, displayText, -tw / 2, -4, withAlpha(etchCol, Math.max(0.08F, dipAlpha)), true);
            } else {
               int col = withAlpha(baseCol, textAlpha);
               int tw = font.width(displayText);
               graphics.drawString(font, displayText, -tw / 2, -4, col, true);
            }
            graphics.pose().popPose();
         }

         // 2. 再绘制核心承载碎镜文字（平时带 ±3°~6° 自然倾角、靠近丝滑扶正，并叠加 +4.2px 悬浮全息视差！）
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
            float shardU = Mth.clamp((s.curX + shakeX) / (float)guiW, 0.0F, 1.0F);
            float localBp = TerminusTooltipProjection.evalBlueprintWave(shardU, effBpMix, bpScanEdge);
            if (hasVoidZone) {
               float zoneBp = voidZone.evalZoneWeight((s.curX - bhCx) / clusterR, -(s.curY - bhCy) / clusterR) * resFieldVis;
               localBp = Math.max(localBp, zoneBp);
            }
            boolean shardBp = localBp >= 0.5F || (effBpMix >= 0.99F && bpFallback);

            graphics.pose().pushPose();
            applyFloatingText3DPose(graphics, s, 4.2F, 1.0F);

            float hw = s.boxW * 0.5F;
            float hh = s.boxH * 0.5F;
            switch (s.role) {
               case TITLE -> drawTitleShardContent(graphics, font, stack, s, hw, hh, inter, hovered, shardBp, localBp, alpha);
               case SA -> drawSaShardContent(graphics, font, s, hw, localBp, alpha);
               case AUTH_DMG -> drawAuthDmgShardContent(graphics, font, s, hw, localBp, alpha);
               case STAT_KILLS, STAT_SOULS, STAT_REFINE -> drawStatShardContent(graphics, font, s, hw, localBp, alpha);
               case SE -> drawSeShardContent(graphics, font, s, hw, localBp, alpha);
               default -> {}
            }

            graphics.pose().popPose();
         }
      }
   }

   /**
    * 为碎镜表面文字施加与 3D 玻璃本体同源的悬浮视差与温和仿射压按倾斜：
    * <p>
    * 文字锚定于玻璃表面上方 {@code floatLiftZ} 处，当鼠标压按倾斜玻璃时，文字与玻璃底层棱面产生真实 3D 视差错位，
    * 同时保持纯 2D 仿射矩阵（{@code m32 == 0}）以 100% 兼容原版与 Modern UI 高清字体渲染。
    */
   private static void applyFloatingText3DPose(
      GuiGraphics graphics,
      TerminusShardField.Shard s,
      float floatLiftZ,
      float extraScale
   ) {
      s.projectLocalPoint3D(0.0F, 0.0F, floatLiftZ, TEXT_PROJ_TMP);
      graphics.pose().translate(s.curX + TEXT_PROJ_TMP[0], s.curY + TEXT_PROJ_TMP[1], 0.0F);
      if (Math.abs(s.curRotRad) > 0.002F) {
         graphics.pose().mulPose(com.mojang.math.Axis.ZP.rotation(s.curRotRad));
      }
      float persp = TerminusShardField.PERSPECTIVE_FOCAL_GUI
         / Math.max(90.0F, TerminusShardField.PERSPECTIVE_FOCAL_GUI - (s.liftZ + floatLiftZ));
      float foreshortenX = Mth.clamp(Mth.cos(s.tiltY * 0.80F), 0.84F, 1.0F);
      float foreshortenY = Mth.clamp(Mth.cos(s.tiltX * 0.80F), 0.84F, 1.0F);
      float sx = s.curScale * extraScale * persp * foreshortenX;
      float sy = s.curScale * extraScale * persp * foreshortenY;

      // 叠加极克制的 3D 倾角切变（视觉与厚玻璃顶面同步倾转，同时绝不引发字体锯齿发虚）
      float shearXY = Mth.clamp(s.tiltX * s.tiltY * 0.35F, -0.06F, 0.06F);
      if (Math.abs(shearXY) > 0.002F) {
         SHEAR_MAT_TMP.identity();
         SHEAR_MAT_TMP.m00(sx);
         SHEAR_MAT_TMP.m11(sy);
         SHEAR_MAT_TMP.m10(shearXY * sx);
         SHEAR_MAT_TMP.m01(shearXY * sy);
         graphics.pose().mulPoseMatrix(SHEAR_MAT_TMP);
      } else if (Math.abs(sx - 1.0F) > 0.004F || Math.abs(sy - 1.0F) > 0.004F) {
         graphics.pose().scale(sx, sy, 1.0F);
      }
   }

   private static String titleSubtitle(boolean blueprint) {
      return stripLegacyColorCodes(Component.translatable(blueprint
         ? "item.annihilationblade.terminus.tooltip.subtitle_blueprint"
         : "item.annihilationblade.terminus.tooltip.subtitle").getString());
   }

   private static void drawTitleShardContent(
      GuiGraphics graphics, Font font, ItemStack stack, TerminusShardField.Shard s,
      float hw, float hh, TerminusStickyTooltipController.FrameInteraction inter,
      @Nullable HitEntry hovered, boolean bp, float localBp, float alpha
   ) {
      // 左侧独立高浮空 3D 悬浮刀体图标（蓝图态仍刻意保留小刀原色线索，与场景 3D 解剖刀身呼应）
      if (alpha >= 0.16F) {
         float iconT = Mth.clamp((alpha - 0.16F) / 0.78F, 0.0F, 1.0F);
         float iconScale = 1.24F * (0.68F + 0.32F * (iconT * iconT * (3.0F - 2.0F * iconT)));
         float iconParX = Mth.sin(s.tiltY) * 4.8F;
         float iconParY = -Mth.sin(s.tiltX) * 4.8F;
         graphics.pose().pushPose();
         graphics.pose().translate(-hw + 11.0F + iconParX, iconParY, 0.0F);
         if (Math.abs(s.tiltY) > 0.01F) {
            graphics.pose().mulPose(com.mojang.math.Axis.ZP.rotation(s.tiltY * 0.22F));
         }
         graphics.pose().scale(iconScale, iconScale, 1.0F);
         RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
         try {
            graphics.renderItem(stack, -8, -8);
         } finally {
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            graphics.pose().popPose();
         }
      }

      // 右上裂边伴生的锐角斜切微晶开关（「观星」「蓝图」与碎镜同源水晶语言！）
      int rightLimitX = Math.round(hw + 2.0F);
      int badgeY = Math.round(-hh + 1.0F);
      if (inter.pinned()) {
         String bpTxt = stripLegacyColorCodes(Component.translatable(
            bp ? "item.annihilationblade.terminus.tooltip.badge.void" : "item.annihilationblade.terminus.tooltip.badge.blueprint"
         ).getString());
         String gazeTxt = stripLegacyColorCodes(Component.translatable(
            "item.annihilationblade.terminus.tooltip.badge.gaze"
         ).getString());
         int bpW = Math.max(24, font.width(bpTxt) + 8);
         int gazeW = Math.max(24, font.width(gazeTxt) + 8);
         int bpX = rightLimitX - bpW;
         int gazeX = bpX - gazeW - 4;
         boolean bpHov = hovered != null && hovered.kind() == HitKind.BLUEPRINT_TOGGLE;
         boolean gazeHov = hovered != null && hovered.kind() == HitKind.GAZE_TOGGLE;
         drawCrystalMicroTag(graphics, font, gazeX, badgeY, gazeW, gazeTxt, lerpRgb(COLOR_LAVENDER, COLOR_BP_SILVER, localBp), bp, gazeHov, alpha);
         drawCrystalMicroTag(graphics, font, bpX, badgeY, bpW, bpTxt, lerpRgb(COLOR_ICE_CYAN, COLOR_BP_WHITE, localBp), bp, bpHov, alpha);
         rightLimitX = gazeX - 4;
      } else if (inter.stickyEnabled()) {
         int pct = Mth.clamp(Math.round(inter.pinProgress() * 100.0F), 0, 100);
         String chgTxt = pct + "%";
         int chgW = font.width(chgTxt) + 4;
         int chgX = rightLimitX - chgW;
         graphics.drawString(font, chgTxt, chgX, badgeY + 1, withAlpha(lerpRgb(COLOR_ICE_CYAN, COLOR_BP_WHITE, localBp), alpha * 0.90F), true);
         rightLimitX = chgX - 4;
      }

      int textStartX = Math.round(-hw + 26.0F);
      int titleMaxW = Math.max(40, rightLimitX - textStartX);
      graphics.drawString(font, ellipsize(font, s.primaryText, titleMaxW), textStartX, Math.round(-hh + 3.0F),
         withAlpha(lerpRgb(COLOR_PORCELAIN, COLOR_BP_WHITE, localBp), alpha), true);

      // 副标题轻量化微缩（随局部扫描波越过标题碎镜时切换）
      graphics.pose().pushPose();
      graphics.pose().translate(textStartX, Math.round(-hh + 17.0F), 0.0F);
      graphics.pose().scale(0.84F, 0.84F, 1.0F);
      String subClip = ellipsize(font, bp ? titleSubtitle(true) : s.secondaryText, Math.round((s.boxW - 28.0F) / 0.84F));
      graphics.drawString(font, subClip, 0, 0, withAlpha(lerpRgb(COLOR_LAVENDER, COLOR_BP_MUTED, localBp), alpha * 0.92F), true);
      graphics.pose().popPose();
   }

   private static void drawSaShardContent(GuiGraphics graphics, Font font, TerminusShardField.Shard s, float hw, float localBp, float alpha) {
      int lx = Math.round(-hw + 3.0F);
      int accentVoid = s.focusWeight > 0.25F ? COLOR_PORCELAIN : COLOR_ICE_CYAN;
      graphics.drawString(font, "SA", lx, -4, withAlpha(lerpRgb(accentVoid, COLOR_BP_WHITE, localBp), alpha), true);
      String name = ellipsize(font, s.primaryText, Math.round(s.boxW - 22.0F));
      graphics.drawString(font, name, lx + 17, -4, withAlpha(lerpRgb(COLOR_PORCELAIN, COLOR_BP_WHITE, localBp), alpha), true);
   }

   private static void drawAuthDmgShardContent(GuiGraphics graphics, Font font, TerminusShardField.Shard s, float hw, float localBp, float alpha) {
      int lx = Math.round(-hw + 2.0F);
      // 上行：去彩虹化冰青/银蓝权柄
      graphics.pose().pushPose();
      graphics.pose().translate(lx, -9.0F, 0.0F);
      graphics.pose().scale(0.84F, 0.84F, 1.0F);
      graphics.drawString(font, "AUTH", 0, 0, withAlpha(lerpRgb(COLOR_LAVENDER, COLOR_BP_SILVER, localBp), alpha), true);
      String authClip = ellipsize(font, s.primaryText, Math.round((s.boxW - 26.0F) / 0.84F));
      graphics.drawString(font, authClip, 29, 0, withAlpha(lerpRgb(COLOR_SILVER_ICE, COLOR_BP_SILVER, localBp), alpha), true);
      graphics.pose().popPose();

      // 下行：瓷白高能终焉伤害
      graphics.drawString(font, "DMG", lx, 2, withAlpha(lerpRgb(COLOR_ICE_CYAN, COLOR_BP_WHITE, localBp), alpha), true);
      String dmgClip = ellipsize(font, s.secondaryText, Math.round(s.boxW - 28.0F));
      graphics.drawString(font, dmgClip, lx + 25, 2, withAlpha(lerpRgb(COLOR_PORCELAIN, COLOR_BP_WHITE, localBp), alpha), true);
   }

   private static void drawStatShardContent(GuiGraphics graphics, Font font, TerminusShardField.Shard s, float hw, float localBp, float alpha) {
      int lx = Math.round(-hw + 3.0F);
      int rx = Math.round(hw - 3.0F);
      int lblCol = lerpRgb(COLOR_SUBTLE_BLUE, COLOR_BP_MUTED, localBp);
      int valCol = lerpRgb(s.focusWeight > 0.25F ? COLOR_ICE_CYAN : COLOR_PORCELAIN, COLOR_BP_WHITE, localBp);
      graphics.drawString(font, s.badgeText, lx, -4, withAlpha(lblCol, alpha), true);
      int vw = font.width(s.primaryText);
      graphics.drawString(font, s.primaryText, rx - vw, -4, withAlpha(valCol, alpha), true);
   }

   private static void drawSeShardContent(GuiGraphics graphics, Font font, TerminusShardField.Shard s, float hw, float localBp, float alpha) {
      boolean bpTraceFocus = TerminusBlueprintInspector.INSTANCE.hasActiveFocus()
         && TerminusBlueprintInspector.INSTANCE.isSeLawHighlighted(s.lawType);
      int voidAccent = s.focusWeight > 0.45F ? COLOR_PORCELAIN : (s.linkedHighlight ? COLOR_RIFT_MAGENTA : COLOR_SILVER_ICE);
      int bpAccent = (s.focusWeight > 0.25F || s.linkedHighlight || bpTraceFocus) ? COLOR_BP_WHITE : COLOR_BP_SILVER;
      int accent = lerpRgb(voidAccent, bpAccent, localBp);

      // 左侧微光棱芯标记（蓝图溯源点亮该关联 SE 时加宽为 3px 炽白节点呼应 CAD 折引线）
      int voidBar = s.linkedHighlight ? COLOR_RIFT_MAGENTA : (s.focusWeight > 0.25F ? COLOR_ICE_CYAN : COLOR_LAVENDER);
      int barCol = lerpRgb(voidBar, COLOR_BP_WHITE, localBp);
      int lx = Math.round(-hw + 2.0F);
      int barW = bpTraceFocus ? 3 : 2;
      graphics.fill(lx, -5, lx + barW, 5, withAlpha(barCol, alpha * (bpTraceFocus ? 1.0F : 0.92F)));
      String name = ellipsize(font, s.primaryText, Math.round(s.boxW - 10.0F));
      graphics.drawString(font, name, lx + 6, -4, withAlpha(accent, alpha), true);
   }

   /** 绘制与碎镜同源的锐角斜切伴生微晶按钮（「观星 / 蓝图」告别 2D 矩形底条）。 */
   private static void drawCrystalMicroTag(
      GuiGraphics graphics, Font font, int x, int y, int w, String text, int accent, boolean bp, boolean hovered, float alpha
   ) {
      float liftY = hovered ? -0.9F : 0.0F;
      float slant = 2.8F;
      float x0 = x + slant;
      float x1 = x + w + slant * 0.55F;
      float x2 = x + w - slant;
      float x3 = x - slant * 0.55F;
      float y0 = y - 0.5F + liftY;
      float y1 = y + 10.5F + liftY;

      graphics.flush();
      Matrix4f mat = graphics.pose().last().pose();
      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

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

      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
      // 斜切水晶暗底
      bb.vertex(mat, x0, y0, 0.0F).color(fr, fg, fb, fa).endVertex();
      bb.vertex(mat, x1, y0, 0.0F).color(fr, fg, fb, fa).endVertex();
      bb.vertex(mat, x2, y1, 0.0F).color(fr, fg, fb, fa).endVertex();
      bb.vertex(mat, x0, y0, 0.0F).color(fr, fg, fb, fa).endVertex();
      bb.vertex(mat, x2, y1, 0.0F).color(fr, fg, fb, fa).endVertex();
      bb.vertex(mat, x3, y1, 0.0F).color(fr, fg, fb, fa).endVertex();

      // 四周极锐 0.85px 激光锋刃边
      emitThinEdgeQuad(bb, mat, x0, y0, x1, y0, 0.75F, rr, rg, rb, ra * 0.85F);
      emitThinEdgeQuad(bb, mat, x1, y0, x2, y1, 0.75F, rr, rg, rb, ra * 0.95F);
      emitThinEdgeQuad(bb, mat, x2, y1, x3, y1, 0.85F, rr, rg, rb, ra);
      emitThinEdgeQuad(bb, mat, x3, y1, x0, y0, 0.75F, rr, rg, rb, ra * 0.85F);
      BufferUploader.drawWithShader(bb.end());

      int tx = x + (w - font.width(text)) / 2;
      graphics.drawString(font, text, tx, Math.round(y + 1 + liftY), withAlpha(hovered ? COLOR_PORCELAIN : accent, alpha), true);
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
      bb.vertex(mat, x0 - nx, y0 - ny, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x0 + nx, y0 + ny, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x1 + nx, y1 + ny, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x0 - nx, y0 - ny, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x1 + nx, y1 + ny, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x1 - nx, y1 - ny, 0.0F).color(r, g, b, a).endVertex();
   }

   /**
    * T1.6-C 常规阅读路径补全：悬停凝视「执此刃者 / 无需胜利」碎镜时，在碎镜身侧以无框星尘微影浮现余下诗句，
    * 确保不触发拖拽吞噬彩蛋的玩家也能读全完整四句原诗，移走即无痕散去。
    */
   private static void renderFinalVerseWhisper(
      GuiGraphics graphics, Font font, TerminusShardField field, boolean bp, float masterAlpha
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

      // 两侧极克制星尘细饰线（10px 短渐隐微线，无任何方框或背景底板）
      int lx = Math.round(anchorX - drawW * 0.5F);
      int rx = Math.round(anchorX + drawW * 0.5F);
      int ly = Math.round(anchorY + liftOffset + 3.0F);
      graphics.fill(lx - 12, ly, lx - 4, ly + 1, lineCol);
      graphics.fill(rx + 4, ly, rx + 12, ly + 1, lineCol);

      graphics.pose().pushPose();
      graphics.pose().translate(anchorX, anchorY + liftOffset, 0.0F);
      graphics.pose().scale(scale, scale, 1.0F);
      graphics.drawString(font, whisper, -rawW / 2, 0, withAlpha(textCol, wAlpha * 0.88F), true);
      graphics.pose().popPose();
   }

   /**
    * T1.6-F 无框单行悬停联动微注：锁定态悬停 SA/SE 碎镜略作停留（>0.22s）后，在碎镜外侧以极克制无框单行微字
    * 提示当前场面的法则联动走向（如场上已有 Ψ-01 时悬停幻影审判提示“自 Ψ 时窗破门齐射”），绝不新增底部黑条！
    */
   private static void renderHoveredResonanceWhisper(
      GuiGraphics graphics,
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
      String whisper = stripLegacyColorCodes(Component.translatable(key).getString());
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

      // 优先贴在碎镜远离黑洞中心的一侧（下方或外侧），严格限位在屏幕内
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

      // 极薄深暗护字底条 + 1px 左侧细标（无任何边框窗体）
      int bx = Math.round(x - 4.0F);
      int by0 = Math.round(y - 1.5F);
      int by1 = Math.round(y + 8.5F);
      graphics.fill(bx, by0, Math.round(x + drawW + 4.0F), by1, withAlpha(0xFF03060B, effA * 0.72F));
      graphics.fill(bx, by0, bx + 1, by1, withAlpha(accentCol, effA * 0.92F));

      graphics.pose().pushPose();
      graphics.pose().translate(x, y, 0.0F);
      graphics.pose().scale(scale, scale, 1.0F);
      graphics.drawString(font, whisper, 0, 0, withAlpha(textCol, effA * 0.92F), true);
      graphics.pose().popPose();
   }

   /**
    * T1.6-C E 键闭幕落句「结局自会俯首。」：
    * 紧贴全分辨率 GPU 炽白白点与微弧太刀细刃寒芒，随 1.55→2.02s 扫锋光点逐字浮现并沉稳驻留至 2.65s；
    * 若本轮已亲手完成「执此刃者 → 无需胜利」吞噬改字，在细刃下方同步浮现克制暗金前韵形成三幕宿命闭环。
    */
   private static void renderClosingQuote(
      GuiGraphics graphics,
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

      // 1. 主落句「结局自会俯首。」（位于白点与细刃正上方 22px 处，逐字随扫锋平滑揭幕）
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

         graphics.pose().pushPose();
         graphics.pose().translate(drawCx - scaledW * 0.5F, drawY, 0.0F);
         graphics.pose().scale(scale, scale, 1.0F);

         float penX = 0.0F;
         int idx = 0;
         int charIdx = 0;
         while (idx < quote.length()) {
            int cp = quote.codePointAt(idx);
            int cpLen = Character.charCount(cp);
            String ch = quote.substring(idx, idx + cpLen);
            float frac = (charCount <= 1) ? 0.0F : ((float)charIdx / (charCount - 1));
            // 每个字拥有独立平滑渐入窗口（宽度 0.24），呈现随寒芒细刃拂过的电影级显影质感
            float localU = Mth.clamp((reveal * 1.24F - frac) / 0.24F, 0.0F, 1.0F);
            float smoothU = localU * localU * (3.0F - 2.0F * localU);
            float charA = mainAlpha * smoothU;
            if (charA > 0.02F) {
               float driftY = (1.0F - smoothU) * 1.8F;
               graphics.drawString(font, ch, Math.round(penX), Math.round(driftY), withAlpha(mainColor, charA), true);
            }
            penX += font.width(ch);
            idx += cpLen;
            charIdx++;
         }
         graphics.pose().popPose();
      }

      // 2. 已完成「执此刃者 → 无需胜利」补完后的宿命前韵呼应（细刃下方 14px，克制暗金微字）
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

         graphics.pose().pushPose();
         graphics.pose().translate(drawCx, drawY, 0.0F);
         graphics.pose().scale(scale, scale, 1.0F);
         graphics.drawString(font, prelude, Math.round(-rawW * 0.5F), 0, withAlpha(preColor, preAlpha), true);
         graphics.pose().popPose();
      }
   }

   /** 纯享观星/拖拽环绕隐板态下的极克制无框屏幕底部微字提示。 */
   private static void renderPureGazeHudHint(
      GuiGraphics graphics, Font font, TerminusStickyTooltipController.FrameInteraction inter, boolean bp, float masterAlpha
   ) {
      String hint = stripLegacyColorCodes(Component.translatable("item.annihilationblade.terminus.tooltip.hint.pure_gaze").getString());
      int sw = graphics.guiWidth();
      int sh = graphics.guiHeight();
      float t = Mth.clamp((0.36F - Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F)) / 0.32F, 0.0F, 1.0F);
      float smoothT = t * t * (3.0F - 2.0F * t);
      float hudAlpha = masterAlpha * smoothT * 0.78F;
      if (hudAlpha <= 0.03F) {
         return;
      }
      graphics.drawCenteredString(font, hint, sw / 2, sh - 18, withAlpha(bp ? COLOR_BP_WHITE : COLOR_SILVER_ICE, hudAlpha));
   }

   /** Classic / Fallback 安全降级视图（同步清洗老式彩虹色，保持极简清晰）。 */
   private static void renderClassicFallback(
      GuiGraphics graphics, Font font, ItemStack stack, String cleanTitle, ComputedLayout layout, boolean bp, float alpha
   ) {
      int w = 236;
      int x = Math.max(10, Math.min(graphics.guiWidth() - w - 10, Math.round(layout.clusterCx() - w * 0.5F)));
      int seCount = layout.activeEffects().size();
      int h = 74 + Math.min(seCount, 6) * 12;
      int y = Math.max(10, Math.min(graphics.guiHeight() - h - 10, Math.round(layout.clusterCy() - h * 0.5F)));

      graphics.fillGradient(x, y, x + w, y + h, withAlpha(COLOR_CLASSIC_BG_TOP, alpha), withAlpha(COLOR_CLASSIC_BG_BOT, alpha));
      int edge = withAlpha(bp ? COLOR_BP_WHITE : COLOR_ICE_CYAN, alpha * 0.75F);
      graphics.fill(x, y, x + w, y + 1, edge);
      graphics.fill(x, y + h - 1, x + w, y + h, edge);
      graphics.fill(x, y, x + 1, y + h, edge);
      graphics.fill(x + w - 1, y, x + w, y + h, edge);

      graphics.renderItem(stack, x + 8, y + 8);
      graphics.drawString(font, ellipsize(font, cleanTitle, w - 36), x + 28, y + 11, withAlpha(COLOR_PORCELAIN, alpha), true);
      String sa = "SA  " + stripLegacyColorCodes(resolveSlashArtName(layout.stats().slashArtId()).getString());
      graphics.drawString(font, ellipsize(font, sa, w - 20), x + 10, y + 32, withAlpha(COLOR_ICE_CYAN, alpha), true);
      String dmg = stripLegacyColorCodes(Component.translatable("item.annihilationblade.infinite_damage").getString());
      graphics.drawString(font, ellipsize(font, dmg, w - 20), x + 10, y + 45, withAlpha(COLOR_SILVER_ICE, alpha), true);
      String statLine = formatNumber(layout.stats().killCount()) + " / " + formatNumber(layout.stats().proudSoul()) + " / " + formatNumber(layout.stats().refine());
      graphics.drawString(font, statLine, x + 10, y + 58, withAlpha(COLOR_SUBTLE_BLUE, alpha), true);
      int cy = y + 72;
      for (int i = 0; i < Math.min(seCount, 6); i++) {
         String se = stripLegacyColorCodes(resolveEffectDisplayName(layout.activeEffects().get(i)).getString());
         graphics.drawString(font, ellipsize(font, se, w - 20), x + 10, cy, withAlpha(COLOR_LAVENDER, alpha), true);
         cy += 12;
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

   private static int computeTopologyHash(ComputedLayout layout, String cleanTitle, List<TerminusShardField.CoreSpec> coreSpecs, int loreN) {
      int h = Math.round(layout.clusterRadius()) * 31 + cleanTitle.hashCode();
      h = h * 31 + Minecraft.getInstance().getLanguageManager().getSelected().hashCode();
      h = h * 31 + Float.floatToIntBits(coreSpecs.get(0).boxW());
      h = h * 31 + coreSpecs.size() * 17 + loreN;
      h = h * 31 + layout.stats().killCount() + layout.stats().proudSoul() * 7 + layout.stats().refine() * 13;
      for (ResourceLocation id : layout.activeEffects()) {
         h = h * 31 + id.hashCode();
      }
      for (String e : layout.enchantTexts()) {
         h = h * 31 + e.hashCode();
      }
      return h;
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

   /** 读取清洗后的附魔短词条列表（按语言与 NBT 缓存，零每帧分配）。 */
   private static List<String> readCleanEnchantTexts(ItemStack stack) {
      CompoundTag tag = stack.getTag();
      String lang = Minecraft.getInstance().getLanguageManager().getSelected();
      if (Objects.equals(cachedEnchantLang, lang)
         && ItemStack.matches(cachedEnchantStack, stack)
         && Objects.equals(cachedEnchantTag, tag)) {
         return cachedEnchantTexts;
      }
      Map<Enchantment, Integer> enchants = EnchantmentHelper.getEnchantments(stack);
      if (enchants.isEmpty()) {
         cachedEnchantStack = stack.copy();
         cachedEnchantTag = tag != null ? tag.copy() : null;
         cachedEnchantLang = lang;
         cachedEnchantTexts = List.of();
         return List.of();
      }
      List<Entry<Enchantment, Integer>> entries = new ArrayList<>(enchants.entrySet());
      entries.sort(Comparator.comparing(e -> e.getKey().getDescriptionId()));
      List<String> list = new ArrayList<>(entries.size());
      for (Entry<Enchantment, Integer> entry : entries) {
         String clean = stripLegacyColorCodes(entry.getKey().getFullname(entry.getValue()).getString()).trim();
         if (!clean.isEmpty()) {
            list.add(clean);
         }
      }
      cachedEnchantStack = stack.copy();
      cachedEnchantTag = tag != null ? tag.copy() : null;
      cachedEnchantLang = lang;
      cachedEnchantTexts = list;
      return list;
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

   /** 彻底剥离老式 MC § 格式化颜色码（仅作用于 Terminus 碎镜渲染，不修改原版 lang 资产）。 */
   public static String stripLegacyColorCodes(@Nullable String raw) {
      if (raw == null || raw.isEmpty()) {
         return "";
      }
      return LEGACY_COLOR_PATTERN.matcher(raw).replaceAll("");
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
