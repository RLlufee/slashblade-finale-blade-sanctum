package QWQ.QingYi.annihilationbladeex.annihilation_blade.client;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusBlueprintInspector;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusCausalField;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusCausalVfxRenderer;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusLiquidGlassPass;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusPoemDirector;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusResonanceField;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusShardField;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusStickyTooltipController;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusTooltipProjection;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusTooltipShowcaseController;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusTooltipShowcaseController.HitEntry;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusTooltipShowcaseController.HitKind;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui.TerminusTooltipShowcaseController.LawType;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.ImmediatelyFastCompat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;

/**
 * 交互式黑洞碎镜 Tooltip · 碎镜 3D 全息文字、命中热区、诗句微影、闭幕落句与降级底板绘制器（包内辅助）。
 * <p>
 * 由 {@link TerminusTooltipRenderer} 委派，集中承载所有 GUI 字体排版、伴生微晶开关、无框微注与 Classic 降级视图。
 */
@OnlyIn(Dist.CLIENT)
final class TerminusTooltipTextPainter {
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

   private static final float[] TEXT_PROJ_TMP = new float[2];
   private static final float[] TAG_QUAD_X = new float[4];
   private static final float[] TAG_QUAD_Y = new float[4];
   private static final Matrix4f SHEAR_MAT_TMP = new Matrix4f();

   private static String lastWhisperShardId = "";
   private static float hoveredWhisperDwellSec;
   private static long lastWhisperNs;

   private TerminusTooltipTextPainter() {
   }

   /** 为所有核心碎镜与嵌入裂边的「观星 / 蓝图」伴生菱形晶粒注册精确命中框（与 3D 悬浮渲染投影 + 震屏偏移 0.00px 同位）。 */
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

   /** 渲染属于指定深度夹层（BACK / FRONT）的碎镜内部全息悬浮文字与 3D 刀体（逐碎镜扫描波同步变色 + 蓝图溯源读数退让）。 */
   static void renderShardLayerContent(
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
            boolean globalBp = effBpMix >= 0.5F || (effBpMix >= 0.99F && bpFallback);

            graphics.pose().pushPose();
            applyFloatingText3DPose(graphics, s, 4.2F, 1.0F);

            float hw = s.boxW * 0.5F;
            float hh = s.boxH * 0.5F;
            switch (s.role) {
               case TITLE -> drawTitleShardContent(graphics, font, stack, s, hw, hh, inter, hovered, globalBp, shardBp, localBp, alpha);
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
         graphics.pose().mulPose(SHEAR_MAT_TMP);
      } else if (Math.abs(sx - 1.0F) > 0.004F || Math.abs(sy - 1.0F) > 0.004F) {
         graphics.pose().scale(sx, sy, 1.0F);
      }
   }

   private static void drawTitleShardContent(
      GuiGraphics graphics, Font font, ItemStack stack, TerminusShardField.Shard s,
      float hw, float hh, TerminusStickyTooltipController.FrameInteraction inter,
      @Nullable HitEntry hovered, boolean globalBp, boolean bp, float localBp, float alpha
   ) {
      // 左侧独立高浮空 3D 悬浮刀体图标（蓝图态仍刻意保留小刀原色线索，与场景 3D 解剖刀身呼应）
      if (alpha >= 0.16F) {
         // 必须在修改 ShaderColor 前先 flush 已缓冲的 LORE / CORE 文字批次，防止 renderItem 触发 flush 时把先前文字错误乘上 TITLE 的 alpha！
         graphics.flush();
      ImmediatelyFastCompat.flushHudBatchingIfActive();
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

      // 右上裂边伴生的锐角斜切微晶开关（「观星」「蓝图」与碎镜同源水晶语言；文案严格跟全局蓝图态对齐，视觉随 Ø-01 局部蓝图变色！）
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
      String subClip = ellipsize(font, bp ? TerminusTooltipContentBuilder.titleSubtitle(true) : s.secondaryText, Math.round((s.boxW - 28.0F) / 0.84F));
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
      ImmediatelyFastCompat.flushHudBatchingIfActive();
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

      BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
      // 斜切水晶暗底
      bb.addVertex(mat, x0, y0, 0.0F).setColor(fr, fg, fb, fa);
      bb.addVertex(mat, x1, y0, 0.0F).setColor(fr, fg, fb, fa);
      bb.addVertex(mat, x2, y1, 0.0F).setColor(fr, fg, fb, fa);
      bb.addVertex(mat, x0, y0, 0.0F).setColor(fr, fg, fb, fa);
      bb.addVertex(mat, x2, y1, 0.0F).setColor(fr, fg, fb, fa);
      bb.addVertex(mat, x3, y1, 0.0F).setColor(fr, fg, fb, fa);

      // 四周极锐 0.85px 激光锋刃边
      emitThinEdgeQuad(bb, mat, x0, y0, x1, y0, 0.75F, rr, rg, rb, ra * 0.85F);
      emitThinEdgeQuad(bb, mat, x1, y0, x2, y1, 0.75F, rr, rg, rb, ra * 0.95F);
      emitThinEdgeQuad(bb, mat, x2, y1, x3, y1, 0.85F, rr, rg, rb, ra);
      emitThinEdgeQuad(bb, mat, x3, y1, x0, y0, 0.75F, rr, rg, rb, ra * 0.85F);
      BufferUploader.drawWithShader(bb.buildOrThrow());
      RenderSystem.enableCull();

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
      bb.addVertex(mat, x0 - nx, y0 - ny, 0.0F).setColor(r, g, b, a);
      bb.addVertex(mat, x0 + nx, y0 + ny, 0.0F).setColor(r, g, b, a);
      bb.addVertex(mat, x1 + nx, y1 + ny, 0.0F).setColor(r, g, b, a);
      bb.addVertex(mat, x0 - nx, y0 - ny, 0.0F).setColor(r, g, b, a);
      bb.addVertex(mat, x1 + nx, y1 + ny, 0.0F).setColor(r, g, b, a);
      bb.addVertex(mat, x1 - nx, y1 - ny, 0.0F).setColor(r, g, b, a);
   }

   /**
    * 常规阅读路径补全：悬停凝视「执此刃者 / 无需胜利」碎镜时，在碎镜身侧以无框星尘微影浮现余下诗句
    * 确保不触发拖拽吞噬彩蛋的玩家也能读全完整四句原诗，移走即无痕散去。
    */
   static void renderFinalVerseWhisper(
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
    * 无框单行悬停联动微注：锁定态悬停 SA/SE 碎镜略作停留（>0.22s）后，在碎镜外侧以极克制无框单行微字
    * 提示当前场面的法则联动走向（如场上已有 Ψ-01 时悬停幻影审判提示“自 Ψ 时窗破门齐射”），绝不新增底部黑条！
    */
   static void renderHoveredResonanceWhisper(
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
    * E 键闭幕落句「结局自会俯首。」：
    * 紧贴全分辨率 GPU 炽白白点与微弧太刀细刃寒芒，随 1.55→2.02s 扫锋光点逐字浮现并沉稳驻留至 2.65s；
    * 若本轮已亲手完成「执此刃者 → 无需胜利」吞噬改字，在细刃下方同步浮现克制暗金前韵形成三幕宿命闭环。
    */
   static void renderClosingQuote(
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
   static void renderPureGazeHudHint(
      GuiGraphics graphics, Font font, TerminusStickyTooltipController.FrameInteraction inter, boolean bp, float masterAlpha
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
         graphics.drawCenteredString(font, hint, sw / 2, sh - 18, col);
      } else {
         float scale = Mth.clamp((float)maxW / (float)rawW, 0.62F, 1.0F);
         graphics.pose().pushPose();
         graphics.pose().translate(sw * 0.5F, sh - 18.0F, 0.0F);
         graphics.pose().scale(scale, scale, 1.0F);
         graphics.drawString(font, hint, Math.round(-rawW * 0.5F), 0, col, true);
         graphics.pose().popPose();
      }
   }

   /** Classic / Fallback 安全降级视图（同步清洗老式彩虹色，保持极简清晰与窄屏不溢出）。 */
   static void renderClassicFallback(
      GuiGraphics graphics, Font font, ItemStack stack, String cleanTitle, TerminusTooltipRenderer.ComputedLayout layout, boolean bp, float alpha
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

      graphics.renderItem(stack, x + 8, y + 8);
      graphics.drawString(font, ellipsize(font, cleanTitle, w - 36), x + 28, y + 11, withAlpha(COLOR_PORCELAIN, alpha), true);
      String sa = "SA  " + TerminusTooltipContentBuilder.stripLegacyColorCodes(TerminusTooltipContentBuilder.resolveSlashArtName(layout.stats().slashArtId()).getString());
      graphics.drawString(font, ellipsize(font, sa, w - 20), x + 10, y + 32, withAlpha(COLOR_ICE_CYAN, alpha), true);
      String dmg = TerminusTooltipContentBuilder.stripLegacyColorCodes(Component.translatable("item.annihilationbladeex.infinite_damage").getString());
      graphics.drawString(font, ellipsize(font, dmg, w - 20), x + 10, y + 45, withAlpha(COLOR_SILVER_ICE, alpha), true);
      String statLine = TerminusTooltipContentBuilder.formatNumber(layout.stats().killCount()) + " / "
         + TerminusTooltipContentBuilder.formatNumber(layout.stats().proudSoul()) + " / "
         + TerminusTooltipContentBuilder.formatNumber(layout.stats().refine());
      graphics.drawString(font, statLine, x + 10, y + 58, withAlpha(COLOR_SUBTLE_BLUE, alpha), true);
      int cy = y + 72;
      for (int i = 0; i < Math.min(seCount, 6); i++) {
         String se = TerminusTooltipContentBuilder.stripLegacyColorCodes(TerminusTooltipContentBuilder.resolveEffectDisplayName(layout.activeEffects().get(i)).getString());
         graphics.drawString(font, ellipsize(font, se, w - 20), x + 10, cy, withAlpha(COLOR_LAVENDER, alpha), true);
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
