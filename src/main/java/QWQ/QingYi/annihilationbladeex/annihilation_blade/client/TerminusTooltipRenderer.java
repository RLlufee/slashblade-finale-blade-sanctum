package QWQ.QingYi.annihilationbladeex.annihilation_blade.client;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.item.AnnihilationBladeItemSupport;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.item.ItemAnnihilationBlade;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusBlueprintInspector;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusBlueprintOverlayRenderer;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusCausalField;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusCausalVfxRenderer;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusLiquidGlassPass;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusPoemDirector;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusResonanceField;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusResonanceVfxRenderer;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusShardField;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusStickyTooltipController;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusTooltipBladeRenderer;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusTooltipShowcaseController;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusTooltipShowcaseController.HitEntry;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusTooltipShowcaseController.HitKind;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusTooltipShowcaseController.LawType;
import java.util.List;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 湮灭之刃 Tooltip 渲染器（黑洞奇点骤胀编导 × 万花筒千星散花碎镜星群 × 360° 外环夹层真穿插）。
 * <p>
 * 彻底淘汰传统矩形面板、底部外挂提示黑条与原版 {@code §} 彩虹杂色，采用 5 阶段立体穿插管线：
 * <ol>
 *   <li><b>Z1 背层</b>：奇点骤胀 3D RK4 零测地线史瓦西黑洞 + 5 层星云吸积盘 + 360° 外环后半圈 + 硬件 1:1 折射源拷屏；</li>
 *   <li><b>Z2A 环后夹层</b>：位于 360° 外环前半圈之后的万花筒碎镜（含核心/流动铭文/微镜）及锐利去彩虹化文字；</li>
 *   <li><b>Z3 穿插外环</b>：360° 星渊外环前半圈以饱满流光大胆劈过 Z2A 碎镜与文字前方；</li>
 *   <li><b>Z2B 环前夹层</b>：位于外环前方的碎镜、光标悬停/因果凝滞置顶碎镜、绕视界弯曲引力因果弧线与略放大 3D 刀体；</li>
 *   <li><b>Z4 法则层</b>：1 SA + 6 SE 全屏空间变形/斜斩错位/蓝图 CRT 归零后处理。</li>
 * </ol>
 * 数据与布局规格构建委派给 {@link TerminusTooltipContentBuilder}，3D 全息文字、命中热区与微注绘制委派给 {@link TerminusTooltipTextPainter}。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusTooltipRenderer {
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
      ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
      if (ResourceLocation.fromNamespaceAndPath("annihilationbladeex", "annihilation_blade").equals(itemId)) {
         return true;
      }
      return BladeStateAccess.getData(stack)
         .map(data ->
            data.model().map(m -> TerminusTooltipContentBuilder.isBladeAsset(m.toString())).orElse(false)
               || data.texture().map(t -> TerminusTooltipContentBuilder.isBladeAsset(t.toString())).orElse(false)
         )
         .orElse(false);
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
      return TerminusTooltipContentBuilder.computeLayout(screenW, screenH, font, stack, mouseX, mouseY);
   }

   /** 居中调试布局（供 /terminus debug test tooltip 直接居中审片）。 */
   public static ComputedLayout computeCenteredDebugLayout(int screenW, int screenH, Font font, ItemStack stack) {
      return TerminusTooltipContentBuilder.computeCenteredDebugLayout(screenW, screenH, font, stack);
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
      String cleanTitle = stripLegacyColorCodes((titleLines.isEmpty() ? stack.getHoverName() : titleLines.get(0)).getString());

      // Classic / Fallback / 熔断降级态直接短路，避免无谓驱动 280+ 碎镜物理与蓝图探针
      if (!TerminusLiquidGlassPass.INSTANCE.canRender()) {
         graphics.pose().pushPose();
         graphics.pose().translate(0.0F, 0.0F, 720.0F);
         TerminusTooltipTextPainter.renderClassicFallback(graphics, font, stack, cleanTitle, layout, bpVisual, masterAlpha);
         graphics.pose().popPose();
         return;
      }

      float shakeX = Math.abs(inter.shakeOffsetX()) > 0.02F ? inter.shakeOffsetX() : 0.0F;
      float shakeY = Math.abs(inter.shakeOffsetY()) > 0.02F ? inter.shakeOffsetY() : 0.0F;

      TerminusLiquidGlassPass.LayoutSpec spec = new TerminusLiquidGlassPass.LayoutSpec(
         layout.mainX(), layout.mainY(), layout.mainW(), layout.mainH(),
         mouseX, mouseY, graphics.guiWidth(), graphics.guiHeight(),
         timeSec, inter
      );

      // ── 1. 构建并步进万花筒碎镜物理星群（CORE + 结构化诗句/附魔/档案 LORE + 200+ MICRO） ──
      List<TerminusShardField.CoreSpec> coreSpecs = TerminusTooltipContentBuilder.buildCoreSpecs(font, layout, cleanTitle);
      List<TerminusShardField.LoreSpec> loreSpecs = TerminusTooltipContentBuilder.buildLoreSpecs(font, layout, graphics.guiWidth());
      int layoutHash = TerminusTooltipContentBuilder.computeTopologyHash(layout, cleanTitle, coreSpecs, loreSpecs.size());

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
         TerminusTooltipTextPainter.registerInteractiveShardHits(showcase, field, font, bpVisual, inter.pinned(), shakeX, shakeY);
      }

      // 步进蓝图结构解析与单线因果溯源中枢（严格在 Z1.2 刀体、Z1.5 因果场、Z2 碎镜前同帧同步！）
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
         TerminusTooltipTextPainter.renderClassicFallback(graphics, font, stack, cleanTitle, layout, bpVisual, masterAlpha);
         graphics.pose().popPose();
         return;
      }

      // 在 Z1 黑洞背层合成后、Z2A 碎镜层之前绘制真实 OBJ 三维刀体（含蓝图刀身×刀鞘微分离与 CAD 特征线稿）；
      // 紧随刀体后绘制 Pass Z1.5 全分辨率空间因果干涉场（持久断口、涡眼导流丝、黑金偏折镜、蓝图聚焦退暗），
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
      // Pass Z1.6：SA 全4断口真旋转拓扑板块 + Ψ-0k 立体镜廊与真过去帧 + Ø-01 3D 球面蓝图穹壳 + 六律法典星环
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
         TerminusTooltipTextPainter.renderShardLayerContent(graphics, font, stack, field, inter, bpVisual, masterAlpha, shakeX, false);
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
         TerminusTooltipTextPainter.renderShardLayerContent(graphics, font, stack, field, inter, bpVisual, masterAlpha, shakeX, true);
         if (!dismissing) {
            TerminusTooltipTextPainter.renderFinalVerseWhisper(graphics, font, field, bpVisual, masterAlpha * inter.panelOpacity());
            TerminusTooltipTextPainter.renderHoveredResonanceWhisper(graphics, font, field, inter, bpVisual, masterAlpha * inter.panelOpacity());
         }
      }

      // 物理火花 / 牵引光丝 / 潮汐电弧 + 「归墟回响」逆溯残影 + 精确避碰时差微标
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

      // Pass Z2B+：蓝图结构解析 CAD 测绘层（刀鞘分离导轨、扫描波逐点显现 Δ/Ω 编号、1~2 条单线溯源与弯折角标尺）
      if (shardsVisible && !dismissing) {
         TerminusBlueprintOverlayRenderer.INSTANCE.render(
            graphics, font, TerminusCausalField.INSTANCE, field, inter, timeSec, shakeX, shakeY
         );
      }

      // E 键闭幕落句「结局自会俯首。」（紧贴全分辨率 GPU 白点与太刀细刃寒芒，随扫锋逐字浮现）
      if (closing.active() && (closing.quoteAlpha() > 0.008F || closing.preludeAlpha() > 0.008F)) {
         TerminusTooltipTextPainter.renderClosingQuote(graphics, font, layout.clusterCx(), layout.clusterCy(), closing, bpVisual, masterAlpha);
      }

      // 纯享观星/惯性滑行底部极克制无框微字提示
      if (inter.pinned() && inter.panelOpacity() < 0.36F) {
         TerminusTooltipTextPainter.renderPureGazeHudHint(graphics, font, inter, bpVisual, masterAlpha);
      }

      graphics.flush();
      graphics.pose().popPose();

      // ─────────── Pass Z4：1 SA + 6 SE 全屏空间变形 / 斜斩错位 / 蓝图 CRT 归零后处理 ───────────
      TerminusLiquidGlassPass.INSTANCE.renderPostLawAndOverlay(graphics, spec);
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

   /** 彻底剥离老式 MC § 格式化颜色码（仅作用于 Terminus 碎镜渲染，不修改原版 lang 资产）。 */
   public static String stripLegacyColorCodes(@Nullable String raw) {
      return TerminusTooltipContentBuilder.stripLegacyColorCodes(raw);
   }
}
