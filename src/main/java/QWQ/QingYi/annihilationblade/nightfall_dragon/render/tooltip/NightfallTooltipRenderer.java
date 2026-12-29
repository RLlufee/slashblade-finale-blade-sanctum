package QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallConfigSnapshot;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.ui.sdf.AsyncSdfFontEngine;
import QWQ.QingYi.annihilationblade.render_engine.ui.sdf.SdfTextRenderer;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 魔龙夜陨 Tooltip 3.0「立体黑曜囚龙封诏」主 GPU 渲染器。
 * <p>
 * 按层顺序合成：
 * <ul>
 *   <li>Layer 0a-b：碑后三态有机动态魔龙翼、破框结界背饰（星环、剑尾、棱翼、悬浮晶块、框外电弧）与框外宽幅魔焰；</li>
 *   <li>Layer 0c：180 度对称双东方盘龙碑后段（{@code z < 0}）及同层龙烬；</li>
 *   <li>Layer 1：双碑碎裂黑曜实体底片视差与精雕空心金属框实时 3x3 Sobel PBR 浮雕光照、31 度跨碑掠光与绕框双弧符文；</li>
 *   <li>Layer 2a-c：破框魔龙首、内窗硬裁切 X 形多层囚龙重链与框前节点星芒/贴框龙雷；</li>
 *   <li>Layer 3：暗渊承托渐变雾与正向视差悬浮碑文（终焉暮楷异步 R8 SDF 合批流光或原版字体回退）；</li>
 *   <li>Layer 4：左上角破框慢旋双龙圣环与 84 度交叉 3D 整刀/龙鞘、双东方盘龙碑前段（{@code z >= 0}）及破链抛物线崩飞铁环。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTooltipRenderer {
   public static final NightfallTooltipRenderer INSTANCE = new NightfallTooltipRenderer();

   private record FormPalette(
      int accentArgb,
      int mutedArgb,
      int highlightArgb,
      int titleTopArgb,
      int titleBotArgb,
      int saTopArgb,
      int saBotArgb,
      int shimmerEdgeArgb,
      int shimmerMidArgb,
      int shimmerCoreArgb,
      float shimmerSpeed,
      float shimmerPeriod
   ) {
   }

   // 三态配色常量（一态不含暖金；二态熔金金缮；三态暗紫黑配少量古金点睛）
   private static final FormPalette PALETTE_SEALED = new FormPalette(
      0xFFB85EFF, 0xFF9D7FC2, 0xFFC06CFF,
      0xFFFAF5FF, 0xFFC7B2E6, 0xFFF2E8FF, 0xFFBDA6DC,
      0x3D9246EE, 0xB8CA8CFF, 0xF5FAF5FF,
      162.0F, 395.0F
   );
   private static final FormPalette PALETTE_AWAKENED = new FormPalette(
      0xFFEAA938, 0xFFC29C64, 0xFFFFC658,
      0xFFFFF9E6, 0xFFE2B562, 0xFFFFF3D4, 0xFFD6A452,
      0x42E08418, 0xC7FFC652, 0xFAFFFCEC,
      192.0F, 375.0F
   );
   private static final FormPalette PALETTE_FINAL = new FormPalette(
      0xFFC666FF, 0xFFA584CB, 0xFFE8BC58,
      0xFFFBF5FF, 0xFFCAB2E8, 0xFFF7EDFF, 0xFFC6A8E6,
      0x479C38F2, 0xC2CC76FF, 0xF5F8D684,
      176.0F, 385.0F
   );

   private static final int OUTLINE_INK_ARGB = 0xD804010A;
   private static final int MAX_VISIBLE_ENCHANTS = 10;

   private final SdfTextRenderer sdfText = new SdfTextRenderer();
   private final NightfallTooltipTwinDragons twinDragons = new NightfallTooltipTwinDragons();

   private NightfallTooltipRenderer() {
   }

   /** 判断立体石碑与魔龙首核心着色器是否已就绪。 */
   public static boolean canRender() {
      return NightfallShaders.tooltipSteleReady() && NightfallShaders.tooltipDragonHeadReady();
   }

   /** 渲染当前悬停或轻钉选的魔龙夜陨 Tooltip。 */
   public void render(
      GuiGraphics graphics,
      @Nullable Font vanillaFont,
      ItemStack stack,
      NightfallTooltipLayout.ComputedLayout layout,
      NightfallTooltipState state
   ) {
      if (!canRender() || stack.isEmpty()) {
         return;
      }

      NightfallConfigSnapshot cfg = NightfallConfigSnapshot.current();
      boolean useKai = cfg.tooltipFontMode() == ModConfig.NightfallTooltipFontMode.KAI;
      boolean shimmerOn = cfg.tooltipShimmerEnabled();
      AsyncSdfFontEngine sdfEngine = AsyncSdfFontEngine.terminusDuskKai();
      if (useKai) {
         sdfEngine.beginFrame();
      }
      NightfallTooltipTextures.INSTANCE.pumpUploadsForFrame(state.frameSeq());

      NightfallTooltipData.Snapshot data = NightfallTooltipData.build(stack, state.previewFormOverride());
      FormPalette pal = paletteForForm(data.formId());

      state.clearHitZones();
      if (state.consumePendingBreakChainBurst()) {
         NightfallTooltipChainsRenderer.triggerBreakBurst(layout.main(), layout.scale(), state);
      }
      this.twinDragons.computeSpines(layout, data.formId(), state);

      // 切态瞬间的轻微屏幕震动位移（逻辑像素）
      float shakePxX = 0.0F;
      float shakePxY = 0.0F;
      if (state.shakeMag() > 0.0005F) {
         float phase = state.elapsedSec() * 64.0F;
         shakePxX = Mth.sin(phase) * state.shakeMag() * layout.guiW() * 0.45F;
         shakePxY = Mth.cos(phase * 1.37F) * state.shakeMag() * layout.guiH() * 0.45F;
      }

      PoseStack mvStack = RenderSystem.getModelViewStack();
      mvStack.pushPose();
      mvStack.translate(shakePxX, shakePxY, 0.0F);
      RenderSystem.applyModelViewMatrix();

      PoseStack pose = graphics.pose();
      pose.pushPose();
      pose.setIdentity();
      pose.translate(0.0F, 0.0F, 420.0F);

      GlGuard guard = GlGuard.capture();
      try {
         // 临时解除外部背包/JEI 容器残留的 Scissor 与背面剔除，防止破框双角、龙翼、盘龙与锁链被裁断或剔除
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
         RenderSystem.disableCull();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);

         float detailAlpha = state.detailAnim();
         boolean narrowShowDetail = layout.narrow() && state.isDetailOpen();

         // Layer 0a-b：碑后三态有机魔龙翼 + 碑后破框星轨/光刃 + 框外宽幅魔焰（均绘于双东方盘龙碑后段之前）
         if (cfg.tooltipWingsEnabled()) {
            NightfallTooltipWingsRenderer.render(graphics, layout, state);
         }
         if (narrowShowDetail) {
            NightfallTooltipFrameFxRenderer.renderBack(graphics, layout.detail(), false, 1.0F, layout, state);
            this.renderSteleQuad(graphics, layout.detail(), false, 1.0F, layout, state, pal, shimmerOn, 1.0F);
         } else {
            NightfallTooltipFrameFxRenderer.renderBack(graphics, layout.main(), true, 1.0F, layout, state);
            this.renderSteleQuad(graphics, layout.main(), true, 1.0F, layout, state, pal, shimmerOn, 1.0F);
            if (!layout.narrow() && detailAlpha > 0.02F) {
               NightfallTooltipFrameFxRenderer.renderBack(graphics, layout.detail(), false, detailAlpha, layout, state);
               this.renderSteleQuad(graphics, layout.detail(), false, detailAlpha, layout, state, pal, shimmerOn, 1.0F);
            }
         }
         // Layer 0c：180 度对称双东方盘龙碑后段（z < 0，浮于外焰与背饰之上、潜于石碑实体之下）
         this.twinDragons.renderPass(graphics, layout, data.formId(), state, false);

         // Layer 1：双碑碎裂黑曜实体底片与精雕金属框本体实时 PBR（构成真实遮挡边界）
         if (narrowShowDetail) {
            this.renderSteleQuad(graphics, layout.detail(), false, 1.0F, layout, state, pal, shimmerOn, 2.0F);
         } else {
            this.renderSteleQuad(graphics, layout.main(), true, 1.0F, layout, state, pal, shimmerOn, 2.0F);
            if (!layout.narrow() && detailAlpha > 0.02F) {
               this.renderSteleQuad(graphics, layout.detail(), false, detailAlpha, layout, state, pal, shimmerOn, 2.0F);
            }
         }

         // Layer 2a：主碑破框魔龙首（GPU 实时三态调色 + 内腔背光、解析圆星烬、偏移投影 + 双瞳/龙口呼吸微芒）
         if (!narrowShowDetail) {
            this.renderDragonHeadQuad(graphics, layout.main(), layout.scale(), 1.0F, state);
            // Layer 2b：碑内 X 形多层囚龙重链（内窗 Scissor 裁切）+ 一态碑外两角压龙短斜链
            NightfallTooltipChainsRenderer.renderSteleChains(graphics, layout, data.formId(), state, shakePxX, shakePxY);
         }

         // Layer 2c：框前高能宝石八芒星芒、绕框跳动龙雷与悬浮黑曜碎晶（位于文字层之下，避免遮挡阅读）
         if (narrowShowDetail) {
            NightfallTooltipFrameFxRenderer.renderFront(graphics, layout.detail(), false, 1.0F, layout, state);
         } else {
            NightfallTooltipFrameFxRenderer.renderFront(graphics, layout.main(), true, 1.0F, layout, state);
            if (!layout.narrow() && detailAlpha > 0.02F) {
               NightfallTooltipFrameFxRenderer.renderFront(graphics, layout.detail(), false, detailAlpha, layout, state);
            }
         }

         // Layer 3：悬浮碑文（暗渊承托雾 + 正向视差 + 楷体 SDF 合批流光 / 原版回退）
         AsyncSdfFontEngine activeSdf = useKai ? sdfEngine : null;
         if (activeSdf != null) {
            this.sdfText.beginBatch(graphics, activeSdf, vanillaFont);
         }
         try {
            if (narrowShowDetail) {
               this.renderDetailSteleContent(
                  graphics, activeSdf, vanillaFont,
                  layout.detail(), layout.scale(), 1.0F, data, pal, state, shimmerOn, layout, true
               );
            } else {
               this.renderMainSteleContent(
                  graphics, activeSdf, vanillaFont,
                  layout.main(), layout.scale(), data, pal, state, shimmerOn, layout
               );
               if (!layout.narrow() && detailAlpha > 0.04F) {
                  this.renderDetailSteleContent(
                     graphics, activeSdf, vanillaFont,
                     layout.detail(), layout.scale(), detailAlpha, data, pal, state, shimmerOn, layout, false
                  );
               }
            }
         } finally {
            if (activeSdf != null) {
               this.sdfText.endBatch();
            }
         }

         // Layer 4：左上角破框慢旋双龙圣环与实时 3D 整刀 + 双东方盘龙碑前段（z >= 0）+ 抛物线崩飞铁环
         if (!narrowShowDetail) {
            NightfallTooltipBladeBadge.render(graphics, layout, data.formId(), state, shakePxX, shakePxY);
         }
         this.twinDragons.renderPass(graphics, layout, data.formId(), state, true);
         NightfallTooltipChainsRenderer.renderBrokenLinks(graphics, state);
      } finally {
         guard.restore();
         pose.popPose();
         mvStack.popPose();
         RenderSystem.applyModelViewMatrix();
      }
   }

   private void renderSteleQuad(
      GuiGraphics graphics,
      NightfallTooltipLayout.SteleRect box,
      boolean isMain,
      float alphaMul,
      NightfallTooltipLayout.ComputedLayout layout,
      NightfallTooltipState state,
      FormPalette pal,
      boolean shimmerOn,
      float passMode
   ) {
      ShaderInstance shader = NightfallShaders.tooltipStele;
      if (shader == null) {
         return;
      }
      NightfallTooltipTextures texPool = NightfallTooltipTextures.INSTANCE;
      NightfallTooltipTextures.Asset bgAsset = isMain ? NightfallTooltipTextures.Asset.BG_MAIN : NightfallTooltipTextures.Asset.BG_DETAIL;
      NightfallTooltipTextures.Asset frmAsset = isMain ? NightfallTooltipTextures.Asset.FRAME_MAIN : NightfallTooltipTextures.Asset.FRAME_DETAIL;
      int bgTex = texPool.textureId(bgAsset);
      int frmTex = texPool.textureId(frmAsset);

      float sc = layout.scale();
      boolean flameOnly = passMode > 0.5F && passMode < 1.5F;
      float padMul = isMain ? 1.0F : 0.72F;
      float padL = (flameOnly ? 52.0F * padMul : 10.0F) * sc;
      float padR = (flameOnly ? 52.0F * padMul : 10.0F) * sc;
      float padT = (flameOnly ? 58.0F * padMul : 22.0F) * sc;
      float padB = (flameOnly ? 56.0F * padMul : 14.0F) * sc;

      // 预乘 Alpha 混合：GL_ONE, GL_ONE_MINUS_SRC_ALPHA
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(() -> shader);

      if (bgTex > 0) {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, bgTex);
         RenderSystem.setShaderTexture(0, bgTex);
         shader.setSampler("Sampler0", bgTex);
      }
      if (frmTex > 0) {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE1);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, frmTex);
         RenderSystem.setShaderTexture(1, frmTex);
         shader.setSampler("Sampler1", frmTex);
      }
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);

      float frameSpan = 560.0F + state.detailAnim() * 290.0F;
      float seamCode = NightfallTooltipFrameFxRenderer.computeSeamCode(isMain, layout, state);
      setVec4(shader, "SteleBox", box.x(), box.y(), box.w(), box.h());
      setVec4(shader, "SteleMeta", isMain ? 1.0F : 0.0F, alphaMul, sc, state.elapsedSec());
      setVec4(shader, "FormBlend", state.kGold(), state.fPurple(), state.transitionPulse(), seamCode);
      setVec4(shader, "LightPara", state.lightDirX(), state.lightDirY(), state.paraX(), state.paraY());
      setVec4(shader, "ShimmerCfg", shimmerOn ? 1.0F : 0.0F, pal.shimmerSpeed(), frameSpan, layout.shimmerOriginX(state.detailAnim()));
      setVec4(shader, "ShimmerMeta", layout.shimmerOriginY(), passMode, bgTex > 0 ? 1.0F : 0.0F, frmTex > 0 ? 1.0F : 0.0F);
      setVec4(shader, "TexDims",
         (float)texPool.textureWidth(bgAsset), (float)texPool.textureHeight(bgAsset),
         (float)texPool.textureWidth(frmAsset), (float)texPool.textureHeight(frmAsset)
      );

      Matrix4f mat = graphics.pose().last().pose();
      float qx0 = box.x() - padL;
      float qy0 = box.y() - padT;
      float qx1 = box.x() + box.w() + padR;
      float qy1 = box.y() + box.h() + padB;

      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
      bb.vertex(mat, qx0, qy0, 0.0F).uv(0.0F, 0.0F).endVertex();
      bb.vertex(mat, qx0, qy1, 0.0F).uv(0.0F, 1.0F).endVertex();
      bb.vertex(mat, qx1, qy1, 0.0F).uv(1.0F, 1.0F).endVertex();
      bb.vertex(mat, qx1, qy0, 0.0F).uv(1.0F, 0.0F).endVertex();
      BufferUploader.drawWithShader(bb.end());
   }

   private void renderDragonHeadQuad(
      GuiGraphics graphics,
      NightfallTooltipLayout.SteleRect box,
      float sc,
      float alphaMul,
      NightfallTooltipState state
   ) {
      ShaderInstance shader = NightfallShaders.tooltipDragonHead;
      int headTex = NightfallTooltipTextures.INSTANCE.textureId(NightfallTooltipTextures.Asset.DRAGON_HEAD);
      if (shader == null || headTex <= 0) {
         return;
      }

      float drawH = 173.0F * sc;
      float drawW = drawH * (1104.0F / 1872.0F);
      float ox = state.paraX() * 4.4F * sc;
      float oy = state.paraY() * 3.1F * sc;
      float left = box.x() + (box.w() - drawW) * 0.50F + ox;
      float top = box.y() - 22.0F * sc + oy;

      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(() -> shader);

      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      GL11.glBindTexture(GL11.GL_TEXTURE_2D, headTex);
      RenderSystem.setShaderTexture(0, headTex);
      shader.setSampler("Sampler0", headTex);

      setVec4(shader, "HeadRect", left, top, drawW, drawH);
      setVec4(shader, "ClipRect", box.x() + 8.0F * sc, box.y() + 8.0F * sc, box.x() + box.w() - 8.0F * sc, box.y() + box.h() - 8.0F * sc);
      setVec4(shader, "HeadState", state.kGold(), state.fPurple(), state.transitionPulse(), state.elapsedSec());
      setVec4(shader, "HeadPara", state.paraX(), state.paraY(), alphaMul, sc);

      // 覆盖龙头与内腔背光/偏移阴影的联合包围盒
      float qx0 = Math.min(left - 12.0F * sc, box.x() + 8.0F * sc);
      float qy0 = Math.min(top - 6.0F * sc, box.y() + 8.0F * sc);
      float qx1 = Math.max(left + drawW + 18.0F * sc, box.x() + box.w() - 8.0F * sc);
      float qy1 = Math.max(top + drawH + 20.0F * sc, box.y() + 180.0F * sc);

      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
      bb.vertex(mat, qx0, qy0, 0.0F).uv(0.0F, 0.0F).endVertex();
      bb.vertex(mat, qx0, qy1, 0.0F).uv(0.0F, 1.0F).endVertex();
      bb.vertex(mat, qx1, qy1, 0.0F).uv(1.0F, 1.0F).endVertex();
      bb.vertex(mat, qx1, qy0, 0.0F).uv(1.0F, 0.0F).endVertex();
      BufferUploader.drawWithShader(bb.end());
   }

   private void renderMainSteleContent(
      GuiGraphics graphics,
      @Nullable AsyncSdfFontEngine sdfEngine,
      @Nullable Font vanillaFont,
      NightfallTooltipLayout.SteleRect box,
      float sc,
      NightfallTooltipData.Snapshot data,
      FormPalette pal,
      NightfallTooltipState state,
      boolean shimmerOn,
      NightfallTooltipLayout.ComputedLayout layout
   ) {
      // 1. 柔和暗渊承托渐变雾（上透明不遮龙头，中下平滑压暗保护文字可读性）
      this.renderVerticalVeil(graphics, box.x() + 10.0F * sc, box.y() + 114.0F * sc, box.w() - 20.0F * sc, box.h() - 124.0F * sc);

      float floatX = -state.paraX() * 3.0F * sc;
      float floatY = -state.paraY() * 2.2F * sc;
      float x = box.x() + 18.0F * sc + floatX;
      float w = box.w() - 36.0F * sc;
      float shOx = state.paraX() * 1.45F * sc;
      float shOy = (1.65F + state.paraY() * 1.1F) * sc;
      float refY = box.y() + 135.0F * sc;

      float y = box.y() + 141.0F * sc + floatY;

      // 2. 碑额主名 + 右侧形态印鉴（左右保留约 3% 宽度间隔防止英文文案重叠）
      SdfTextRenderer.ShimmerSpec titleShimmer = makeShimmer(
         shimmerOn, pal, layout, state, refY, 46.0F * sc, 0.96F, 0.0F, 0.0F, sc
      );
      this.drawText(graphics, sdfEngine, vanillaFont, data.titleMain(), x, y,
         new SdfTextRenderer.TextSpec(19.0F * sc, SdfTextRenderer.Align.LEFT, 2.0F * sc, w * 0.55F,
            pal.titleTopArgb(), pal.titleBotArgb(), Float.NaN, 0.14F, OUTLINE_INK_ARGB, 0.90F, shOx, shOy, titleShimmer));

      SdfTextRenderer.ShimmerSpec badgeShimmer = makeShimmer(
         shimmerOn, pal, layout, state, refY, 36.0F * sc, 0.72F, 0.0F, 0.0F, sc
      );
      this.drawText(graphics, sdfEngine, vanillaFont, data.formBadge(), x + w, y + 0.5F * sc,
         new SdfTextRenderer.TextSpec(11.0F * sc, SdfTextRenderer.Align.RIGHT, 0.5F * sc, w * 0.42F,
            pal.accentArgb(), pal.accentArgb(), Float.NaN, 0.08F, OUTLINE_INK_ARGB, 0.88F, shOx, shOy, badgeShimmer));

      // 3. 英文副标与菱形分割线
      y += 14.0F * sc;
      this.drawText(graphics, sdfEngine, vanillaFont, data.enSub(), x, y,
         new SdfTextRenderer.TextSpec(7.8F * sc, SdfTextRenderer.Align.LEFT, 1.0F * sc, w,
            0xB0CEC0E4, 0xA0B8A8D0, Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.82F, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));

      y += 8.5F * sc;
      this.renderDivider(graphics, x, y, w, sc, pal.accentArgb(), 1.0F);

      // 4. 当前奥义 · SA
      y += 11.5F * sc;
      this.drawText(graphics, sdfEngine, vanillaFont,
         tr("item.annihilationblade.nightfall_dragon.tooltip.sec_sa", "当前奥义・SA"), x, y,
         new SdfTextRenderer.TextSpec(9.5F * sc, SdfTextRenderer.Align.LEFT, 0.6F * sc, w,
            pal.highlightArgb(), pal.highlightArgb(), Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.85F, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));

      y += 14.0F * sc;
      SdfTextRenderer.ShimmerSpec saShimmer = makeShimmer(
         shimmerOn, pal, layout, state, refY, 44.0F * sc, 0.92F, 0.0F, 0.0F, sc
      );
      this.drawText(graphics, sdfEngine, vanillaFont, data.saName(), x, y,
         new SdfTextRenderer.TextSpec(13.4F * sc, SdfTextRenderer.Align.LEFT, 0.7F * sc, w,
            pal.saTopArgb(), pal.saBotArgb(), Float.NaN, 0.11F, OUTLINE_INK_ARGB, 0.90F, shOx, shOy, saShimmer));

      y += 13.8F * sc;
      this.drawText(graphics, sdfEngine, vanillaFont, data.saBrief(), x, y,
         new SdfTextRenderer.TextSpec(9.6F * sc, SdfTextRenderer.Align.LEFT, 0.15F * sc, w,
            0xE6E8E0F8, 0xD8D4C8E8, Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.88F, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));

      // 5. 本命龙权
      y += 15.0F * sc;
      this.drawText(graphics, sdfEngine, vanillaFont,
         tr("item.annihilationblade.nightfall_dragon.tooltip.sec_core", "本命龙权・贯穿三态"), x, y,
         new SdfTextRenderer.TextSpec(9.4F * sc, SdfTextRenderer.Align.LEFT, 0.6F * sc, w,
            pal.mutedArgb(), pal.mutedArgb(), Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.82F, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));

      y += 13.2F * sc;
      SdfTextRenderer.ShimmerSpec coreShimmer = makeShimmer(
         shimmerOn, pal, layout, state, refY, 40.0F * sc, 0.78F, 0.0F, 0.0F, sc
      );
      this.drawText(graphics, sdfEngine, vanillaFont, data.coreSeName(), x, y,
         new SdfTextRenderer.TextSpec(12.0F * sc, SdfTextRenderer.Align.LEFT, 0.55F * sc, w,
            0xFFF5EFFF, 0xFFCCBCE4, Float.NaN, 0.09F, OUTLINE_INK_ARGB, 0.88F, shOx, shOy, coreShimmer));

      y += 13.2F * sc;
      this.drawText(graphics, sdfEngine, vanillaFont, data.coreSeBrief(), x, y,
         new SdfTextRenderer.TextSpec(9.5F * sc, SdfTextRenderer.Align.LEFT, 0.12F * sc, w,
            0xDCDAD2EC, 0xD0C8BEDC, Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.86F, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));

      // 6. 四格刀身数据卡片（攻击 / 杀敌 / 耀魂 / 精炼）
      y += 11.2F * sc;
      this.renderDivider(graphics, x, y, w, sc, 0x48B4A6CE, 1.0F);
      y += 12.8F * sc;

      String[] statLabels = {
         tr("item.annihilationblade.nightfall_dragon.tooltip.stat_atk", "攻击"),
         tr("item.annihilationblade.nightfall_dragon.tooltip.stat_kills", "杀敌"),
         tr("item.annihilationblade.nightfall_dragon.tooltip.stat_souls", "耀魂"),
         tr("item.annihilationblade.nightfall_dragon.tooltip.stat_refine", "精炼")
      };
      String[] statValues = { data.attackText(), data.killsText(), data.soulsText(), data.refineText() };
      float colW = w * 0.25F;
      this.renderStatCardsBackdrop(graphics, x, y - 7.5F * sc, colW, 25.5F * sc, sc, pal.highlightArgb());

      for (int i = 0; i < 4; i++) {
         float sx = x + i * colW;
         this.drawText(graphics, sdfEngine, vanillaFont, statLabels[i], sx + 5.0F * sc, y,
            new SdfTextRenderer.TextSpec(9.0F * sc, SdfTextRenderer.Align.LEFT, 0.3F * sc, colW - 9.0F * sc,
               0xC8CAC0E0, 0xB8B8ACC8, Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.78F, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));
         SdfTextRenderer.ShimmerSpec atkShimmer = (i == 0)
            ? makeShimmer(shimmerOn, pal, layout, state, refY, 34.0F * sc, 0.65F, 0.0F, 0.0F, sc)
            : SdfTextRenderer.ShimmerSpec.NONE;
         int vCol = (i == 0) ? pal.highlightArgb() : 0xFFF4EEFC;
         this.drawText(graphics, sdfEngine, vanillaFont, statValues[i], sx + 5.0F * sc, y + 11.8F * sc,
            new SdfTextRenderer.TextSpec(10.8F * sc, SdfTextRenderer.Align.LEFT, 0.1F * sc, colW - 9.0F * sc,
               vCol, vCol, Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.85F, shOx, shOy, atkShimmer));
      }

      // 7. 页脚交互提示与可点击热区（轻钉选态可点按切态/展开）
      float footY = box.y() + box.h() - 17.5F * sc + floatY;
      this.renderFlatLine(graphics, x, footY - 10.5F * sc, w, 1.0F, 0x18FFFFFF);

      state.addHitZone(NightfallTooltipState.HitAction.CYCLE_FORM, x - 2.0F * sc, footY - 8.5F * sc, 72.0F * sc, 17.0F * sc);
      state.addHitZone(NightfallTooltipState.HitAction.TOGGLE_DETAIL, x + 74.0F * sc, footY - 8.5F * sc, w - 72.0F * sc, 17.0F * sc);

      String leftHint = state.isPinned()
         ? tr("item.annihilationblade.nightfall_dragon.tooltip.foot_z_pin", "[Z] 切态・已钉选")
         : tr("item.annihilationblade.nightfall_dragon.tooltip.foot_z", "[Z] 切态  [Alt] 钉选");
      float footFontSz = Math.max(7.6F, 8.6F * sc);
      this.drawText(graphics, sdfEngine, vanillaFont, leftHint, x, footY,
         new SdfTextRenderer.TextSpec(footFontSz, SdfTextRenderer.Align.LEFT, 0.1F * sc, w * 0.43F,
            pal.accentArgb(), pal.accentArgb(), Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.85F, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));

      boolean detailOpen = state.isDetailOpen();
      String rightHint = detailOpen
         ? tr("item.annihilationblade.nightfall_dragon.tooltip.foot_close", "[Shift] 收起详录 ▲")
         : trFormat(
            "item.annihilationblade.nightfall_dragon.tooltip.foot_open",
            "[Shift] 详录・%d/%d权能・%d附魔 ►",
            data.activePowerCount(), data.totalPowerCount(), data.enchantTexts().size()
         );
      int rCol = detailOpen ? pal.highlightArgb() : 0xE2E4DAF6;
      this.drawText(graphics, sdfEngine, vanillaFont, rightHint, x + w, footY,
         new SdfTextRenderer.TextSpec(footFontSz, SdfTextRenderer.Align.RIGHT, 0.1F * sc, w * 0.54F,
            rCol, rCol, Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.85F, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));
   }

   private void renderDetailSteleContent(
      GuiGraphics graphics,
      @Nullable AsyncSdfFontEngine sdfEngine,
      @Nullable Font vanillaFont,
      NightfallTooltipLayout.SteleRect box,
      float sc,
      float alpha,
      NightfallTooltipData.Snapshot data,
      FormPalette pal,
      NightfallTooltipState state,
      boolean shimmerOn,
      NightfallTooltipLayout.ComputedLayout layout,
      boolean narrowBackBtn
   ) {
      if (alpha <= 0.04F) {
         return;
      }
      float floatX = -state.paraX() * 2.6F * sc;
      float floatY = -state.paraY() * 2.0F * sc;
      float x = box.x() + 20.0F * sc + floatX;
      float w = box.w() - 40.0F * sc;
      float shOx = state.paraX() * 1.35F * sc;
      float shOy = (1.55F + state.paraY() * 1.0F) * sc;
      float refY = box.y() + 20.0F * sc;

      float y = box.y() + 20.0F * sc + floatY;

      // 1. 副碑碑额
      String headerTitle = trFormat(
         "item.annihilationblade.nightfall_dragon.tooltip.detail_title",
         "龙权谱系・%d/%d 生效",
         data.activePowerCount(), data.totalPowerCount()
      );
      SdfTextRenderer.ShimmerSpec detShimmer = makeShimmer(
         shimmerOn, pal, layout, state, refY, 42.0F * sc, 0.88F * alpha, 80.0F, 45.0F, sc
      );
      this.drawText(graphics, sdfEngine, vanillaFont, headerTitle, x, y,
         new SdfTextRenderer.TextSpec(12.0F * sc, SdfTextRenderer.Align.LEFT, 0.5F * sc, w - 80.0F * sc,
            mulAlpha(pal.titleTopArgb(), alpha), mulAlpha(pal.titleBotArgb(), alpha),
            Float.NaN, 0.09F, mulAlpha(OUTLINE_INK_ARGB, alpha), 0.86F * alpha, shOx, shOy, detShimmer));

      if (narrowBackBtn) {
         String backTxt = tr("item.annihilationblade.nightfall_dragon.tooltip.back_main", "← 返回主碑");
         state.addHitZone(NightfallTooltipState.HitAction.CLOSE_DETAIL, x + w - 72.0F * sc, y - 9.0F * sc, 74.0F * sc, 18.0F * sc);
         this.drawText(graphics, sdfEngine, vanillaFont, backTxt, x + w, y + 0.5F * sc,
            new SdfTextRenderer.TextSpec(Math.max(7.6F, 9.4F * sc), SdfTextRenderer.Align.RIGHT, 0.2F * sc, 74.0F * sc,
               mulAlpha(pal.highlightArgb(), alpha), mulAlpha(pal.highlightArgb(), alpha),
               Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.80F * alpha, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));
      } else {
         String subTag = tr("item.annihilationblade.nightfall_dragon.tooltip.detail_sub", "1本命・7专属");
         this.drawText(graphics, sdfEngine, vanillaFont, subTag, x + w, y + 0.5F * sc,
            new SdfTextRenderer.TextSpec(8.6F * sc, SdfTextRenderer.Align.RIGHT, 0.1F * sc, 74.0F * sc,
               mulAlpha(0xB0C6BADE, alpha), mulAlpha(0xA0B4A6CE, alpha),
               Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.72F * alpha, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));
      }

      y += 11.0F * sc;
      this.renderDivider(graphics, x, y, w, sc, pal.accentArgb(), alpha);
      y += 11.5F * sc;

      // 2. 动态垂直空间分配：优先为底部誓文与 >=9 重附魔保留安全高度，再自适应排布龙权谱系
      List<String> enchants = data.enchantTexts();
      int shownEnch = Math.min(enchants.size(), MAX_VISIBLE_ENCHANTS);
      int enchRows = enchants.isEmpty() ? 0 : (shownEnch + 1) / 2;
      float enchRowStep = (enchRows >= 5 ? 11.0F : 12.2F) * sc;
      float verseY = box.y() + box.h() - 16.0F * sc + floatY;
      float enchSectionH = enchRows > 0 ? (9.5F * sc + 11.5F * sc + enchRows * enchRowStep + 4.0F * sc) : 6.0F * sc;
      float powerBottomLimit = verseY - 12.5F * sc - enchSectionH;
      float availPowerH = Math.max(80.0F * sc, powerBottomLimit - y - 4.0F * sc);

      List<NightfallTooltipData.PowerRow> powers = data.powers();
      int maxPowers = Math.min(powers.size(), 10);
      float rawActiveStep = 22.0F * sc;
      float rawInactiveStep = 13.0F * sc;
      float rawTotalH = 0.0F;
      for (int i = 0; i < maxPowers; i++) {
         NightfallTooltipData.PowerRow pw = powers.get(i);
         boolean showBrief = pw.active() && !pw.brief().isEmpty();
         rawTotalH += showBrief ? rawActiveStep : rawInactiveStep;
      }
      float vCompress = (rawTotalH > availPowerH && rawTotalH > 1.0F) ? (availPowerH / rawTotalH) : 1.0F;
      boolean compactBrief = vCompress < 0.78F;

      for (int i = 0; i < maxPowers; i++) {
         NightfallTooltipData.PowerRow pw = powers.get(i);
         boolean showBrief = pw.active() && !pw.brief().isEmpty() && (!compactBrief || pw.core());
         float stepH = (showBrief ? rawActiveStep : rawInactiveStep) * Math.min(1.0F, compactBrief ? 0.92F : vCompress);

         // 左侧竖条指示器
         int barCol = pw.active()
            ? (pw.core() ? pal.highlightArgb() : (pw.transplanted() ? 0xFF64E2FF : pal.accentArgb()))
            : 0x40827896;
         this.renderSolidRect(graphics, x, y - 4.8F * sc, 2.2F * sc, (showBrief ? 16.5F : 9.5F) * sc, mulAlpha(barCol, alpha));

         int tagCol = pw.active() ? barCol : 0x709A90AE;
         this.drawText(graphics, sdfEngine, vanillaFont, "[" + pw.tag() + "]", x + 5.0F * sc, y,
            new SdfTextRenderer.TextSpec(8.6F * sc, SdfTextRenderer.Align.LEFT, 0.05F * sc, 28.5F * sc,
               mulAlpha(tagCol, alpha), mulAlpha(tagCol, alpha),
               Float.NaN, 0.0F, OUTLINE_INK_ARGB, (pw.active() ? 0.78F : 0.35F) * alpha, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));

         SdfTextRenderer.ShimmerSpec rowShimmer = pw.active()
            ? makeShimmer(shimmerOn, pal, layout, state, refY, 36.0F * sc, 0.70F * alpha, 80.0F, 45.0F, sc)
            : SdfTextRenderer.ShimmerSpec.NONE;
         int nameTop = pw.active() ? 0xFFF7F1FF : 0x6BAAA2BC;
         int nameBot = pw.active() ? 0xFFCFBEE8 : 0x6B9A92AC;
         float nameSz = (pw.active() ? 10.6F : 9.6F) * sc;
         this.drawText(graphics, sdfEngine, vanillaFont, pw.name(), x + 37.5F * sc, y,
            new SdfTextRenderer.TextSpec(nameSz, SdfTextRenderer.Align.LEFT, (pw.active() ? 0.35F : 0.1F) * sc, w - 37.5F * sc,
               mulAlpha(nameTop, alpha), mulAlpha(nameBot, alpha),
               Float.NaN, 0.0F, OUTLINE_INK_ARGB, (pw.active() ? 0.85F : 0.32F) * alpha, shOx, shOy, rowShimmer));

         if (showBrief) {
            float briefDy = Math.min(10.6F * sc, stepH * 0.50F);
            this.drawText(graphics, sdfEngine, vanillaFont, pw.brief(), x + 5.0F * sc, y + briefDy,
               new SdfTextRenderer.TextSpec(8.8F * sc, SdfTextRenderer.Align.LEFT, 0.08F * sc, w - 5.0F * sc,
                  mulAlpha(0xD2D4CAE8, alpha), mulAlpha(0xC6C2B8D8, alpha),
                  Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.72F * alpha, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));
         }
         y += stepH;
      }

      // 3. 附魔回路区（双列动态排布，覆盖 9 重附魔并在超过 10 重时折叠余项）
      if (enchRows > 0) {
         float enchTopY = Math.max(y + 2.0F * sc, powerBottomLimit);
         this.renderDivider(graphics, x, enchTopY, w, sc, 0x48B4A6CE, alpha);
         float ey = enchTopY + 10.5F * sc;
         String enchHeader = trFormat(
            "item.annihilationblade.nightfall_dragon.tooltip.ench_title",
            "附魔回路・%d重",
            enchants.size()
         );
         this.drawText(graphics, sdfEngine, vanillaFont, enchHeader, x, ey,
            new SdfTextRenderer.TextSpec(9.5F * sc, SdfTextRenderer.Align.LEFT, 0.5F * sc, w,
               mulAlpha(pal.mutedArgb(), alpha), mulAlpha(pal.mutedArgb(), alpha),
               Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.75F * alpha, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));
         ey += 11.8F * sc;

         int overflow = enchants.size() - MAX_VISIBLE_ENCHANTS;
         float enchSz = Math.max(7.4F, 9.2F * sc);
         for (int r = 0; r < enchRows; r++) {
            int idxL = r * 2;
            int idxR = idxL + 1;
            if (idxL < shownEnch) {
               this.drawText(graphics, sdfEngine, vanillaFont, enchants.get(idxL), x, ey,
                  new SdfTextRenderer.TextSpec(enchSz, SdfTextRenderer.Align.LEFT, 0.08F * sc, w * 0.48F,
                     mulAlpha(0xDCE6DEF6, alpha), mulAlpha(0xD0D2C6E4, alpha),
                     Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.72F * alpha, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));
            }
            if (idxR < shownEnch) {
               String rightTxt = (overflow > 0 && idxR == MAX_VISIBLE_ENCHANTS - 1)
                  ? ("+" + (overflow + 1) + " ...")
                  : enchants.get(idxR);
               this.drawText(graphics, sdfEngine, vanillaFont, rightTxt, x + w * 0.50F, ey,
                  new SdfTextRenderer.TextSpec(enchSz, SdfTextRenderer.Align.LEFT, 0.08F * sc, w * 0.49F,
                     mulAlpha(0xDCE6DEF6, alpha), mulAlpha(0xD0D2C6E4, alpha),
                     Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.72F * alpha, shOx, shOy, SdfTextRenderer.ShimmerSpec.NONE));
            }
            ey += enchRowStep;
         }
      }

      // 4. 底部居中三态古龙誓文
      SdfTextRenderer.ShimmerSpec verseShimmer = makeShimmer(
         shimmerOn, pal, layout, state, refY, 40.0F * sc, 0.70F * alpha, 80.0F, 45.0F, sc
      );
      this.drawText(graphics, sdfEngine, vanillaFont, "「" + data.verse() + "」", x + w * 0.5F, verseY,
         new SdfTextRenderer.TextSpec(9.8F * sc, SdfTextRenderer.Align.CENTER, 0.85F * sc, w,
            mulAlpha(0xC0E2D4F4, alpha), mulAlpha(0xB4C8B6E0, alpha),
            Float.NaN, 0.0F, OUTLINE_INK_ARGB, 0.82F * alpha, shOx, shOy, verseShimmer));
   }

   private void drawText(
      GuiGraphics graphics,
      @Nullable AsyncSdfFontEngine sdfEngine,
      @Nullable Font vanillaFont,
      String text,
      float anchorX,
      float centerY,
      SdfTextRenderer.TextSpec spec
   ) {
      this.sdfText.drawString(graphics, sdfEngine, vanillaFont, text, anchorX, centerY, spec);
   }

   private static SdfTextRenderer.ShimmerSpec makeShimmer(
      boolean enabled,
      FormPalette pal,
      NightfallTooltipLayout.ComputedLayout layout,
      NightfallTooltipState state,
      float refY,
      float bandHalf,
      float strength,
      float phaseOffset,
      float periodExtra,
      float sc
   ) {
      if (!enabled || strength <= 0.01F) {
         return SdfTextRenderer.ShimmerSpec.NONE;
      }
      float period = (pal.shimmerPeriod() + periodExtra) * sc;
      float speed = pal.shimmerSpeed() * sc;
      float raw = (state.elapsedSec() * speed - phaseOffset * sc) % period;
      if (raw < 0.0F) {
         raw += period;
      }
      float sCenter = raw - 55.0F * sc;
      return new SdfTextRenderer.ShimmerSpec(
         true,
         layout.shimmerOriginX(state.detailAnim()),
         layout.shimmerOriginY(),
         refY,
         bandHalf,
         sCenter,
         strength,
         0.60F,
         pal.shimmerEdgeArgb(),
         pal.shimmerMidArgb(),
         pal.shimmerCoreArgb()
      );
   }

   /** 主碑中下段柔和羽化暗渊承托雾（使用分离 Alpha 混合保持目标 FBO Alpha=1，避免发灰）。 */
   private void renderVerticalVeil(GuiGraphics graphics, float x, float y, float w, float h) {
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
      float y1 = y + h * 0.18F;
      float y2 = y + h * 0.55F;
      float y3 = y + h;
      emitColoredQuad(bb, mat, x, y, x + w, y1, 6, 2, 13, 0, 7, 3, 15, 138);
      emitColoredQuad(bb, mat, x, y1, x + w, y2, 7, 3, 15, 138, 7, 3, 15, 165);
      emitColoredQuad(bb, mat, x, y2, x + w, y3, 7, 3, 15, 165, 6, 2, 13, 180);
      BufferUploader.drawWithShader(bb.end());
   }

   /** 两侧渐隐装饰分割线 + 中央菱形微印。 */
   private void renderDivider(GuiGraphics graphics, float x, float y, float w, float sc, int argb, float alphaMul) {
      int r = (argb >>> 16) & 0xFF;
      int g = (argb >>> 8) & 0xFF;
      int b = argb & 0xFF;
      int a = Mth.clamp(Math.round(((argb >>> 24) & 0xFF) * alphaMul), 0, 255);
      if (a <= 2) {
         return;
      }

      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

      float mid = x + w * 0.5F;
      float hh = Math.max(0.5F, 0.5F * sc);
      // 左半渐变：0 -> a
      bb.vertex(mat, x, y - hh, 0.0F).color(r, g, b, 0).endVertex();
      bb.vertex(mat, x, y + hh, 0.0F).color(r, g, b, 0).endVertex();
      bb.vertex(mat, mid, y + hh, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, mid, y - hh, 0.0F).color(r, g, b, a).endVertex();
      // 右半渐变：a -> 0
      bb.vertex(mat, mid, y - hh, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, mid, y + hh, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x + w, y + hh, 0.0F).color(r, g, b, 0).endVertex();
      bb.vertex(mat, x + w, y - hh, 0.0F).color(r, g, b, 0).endVertex();
      // 中央双层 45 度菱形微印
      float d = 2.6F * sc;
      bb.vertex(mat, mid, y - d, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, mid - d, y, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, mid, y + d, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, mid + d, y, 0.0F).color(r, g, b, a).endVertex();
      float dIn = 1.2F * sc;
      bb.vertex(mat, mid, y - dIn, 0.0F).color(255, 248, 255, Math.min(255, (int)(a * 0.75F))).endVertex();
      bb.vertex(mat, mid - dIn, y, 0.0F).color(255, 248, 255, Math.min(255, (int)(a * 0.75F))).endVertex();
      bb.vertex(mat, mid, y + dIn, 0.0F).color(255, 248, 255, Math.min(255, (int)(a * 0.75F))).endVertex();
      bb.vertex(mat, mid + dIn, y, 0.0F).color(255, 248, 255, Math.min(255, (int)(a * 0.75F))).endVertex();
      BufferUploader.drawWithShader(bb.end());
   }

   private void renderStatCardsBackdrop(GuiGraphics graphics, float x, float y, float colW, float cardH, float sc, int atkAccentArgb) {
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
      for (int i = 0; i < 4; i++) {
         float sx = x + i * colW;
         float cw = colW - 4.0F * sc;
         emitColoredQuad(bb, mat, sx, y, sx + cw, y + cardH, 10, 4, 22, 148, 6, 2, 14, 168);
         // 顶底细暗紫镶线，勾勒数据槽边界
         emitColoredQuad(bb, mat, sx, y, sx + cw, y + 0.8F * sc, 180, 160, 215, 36, 180, 160, 215, 36);
         emitColoredQuad(bb, mat, sx, y + cardH - 0.8F * sc, sx + cw, y + cardH, 180, 160, 215, 24, 180, 160, 215, 24);
         int barCol = (i == 0) ? atkAccentArgb : 0x76BAAED2;
         int br = (barCol >>> 16) & 0xFF;
         int bg = (barCol >>> 8) & 0xFF;
         int bbC = barCol & 0xFF;
         int ba = (barCol >>> 24) & 0xFF;
         emitColoredQuad(bb, mat, sx, y, sx + 1.6F * sc, y + cardH, br, bg, bbC, ba, br, bg, bbC, ba);
      }
      BufferUploader.drawWithShader(bb.end());
   }

   private void renderSolidRect(GuiGraphics graphics, float x, float y, float w, float h, int argb) {
      int a = (argb >>> 24) & 0xFF;
      if (a <= 2) {
         return;
      }
      int r = (argb >>> 16) & 0xFF;
      int g = (argb >>> 8) & 0xFF;
      int b = argb & 0xFF;
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(GameRenderer::getPositionColorShader);
      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
      emitColoredQuad(bb, mat, x, y, x + w, y + h, r, g, b, a, r, g, b, a);
      BufferUploader.drawWithShader(bb.end());
   }

   private void renderFlatLine(GuiGraphics graphics, float x, float y, float w, float h, int argb) {
      this.renderSolidRect(graphics, x, y, w, h, argb);
   }

   private static void emitColoredQuad(
      BufferBuilder bb, Matrix4f mat,
      float x0, float y0, float x1, float y1,
      int tr, int tg, int tb, int ta,
      int br, int bg, int bbC, int ba
   ) {
      bb.vertex(mat, x0, y0, 0.0F).color(tr, tg, tb, ta).endVertex();
      bb.vertex(mat, x0, y1, 0.0F).color(br, bg, bbC, ba).endVertex();
      bb.vertex(mat, x1, y1, 0.0F).color(br, bg, bbC, ba).endVertex();
      bb.vertex(mat, x1, y0, 0.0F).color(tr, tg, tb, ta).endVertex();
   }

   private static void setVec4(ShaderInstance shader, String name, float x, float y, float z, float w) {
      if (shader.getUniform(name) != null) {
         shader.getUniform(name).set(x, y, z, w);
      }
   }

   private static int mulAlpha(int argb, float factor) {
      int a = (argb >>> 24) & 0xFF;
      int na = Mth.clamp(Math.round(a * factor), 0, 255);
      return (na << 24) | (argb & 0x00FFFFFF);
   }

   private static FormPalette paletteForForm(int formId) {
      if (formId == 1) {
         return PALETTE_AWAKENED;
      }
      if (formId == 2) {
         return PALETTE_FINAL;
      }
      return PALETTE_SEALED;
   }

   private static String tr(String key, String fallback) {
      return NightfallTooltipData.tr(key, fallback);
   }

   private static String trFormat(String key, String fallback, Object... args) {
      return NightfallTooltipData.trFormat(key, fallback, args);
   }
}
