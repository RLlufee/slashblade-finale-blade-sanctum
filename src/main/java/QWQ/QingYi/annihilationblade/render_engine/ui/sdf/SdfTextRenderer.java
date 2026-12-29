package QWQ.QingYi.annihilationblade.render_engine.ui.sdf;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 基于 {@link AsyncSdfFontEngine} 与 {@code nf_sdf_text} 的批量 SDF 文本渲染器。
 * <p>
 * <ul>
 *   <li>支持左/中/右对齐、字距、最大宽等比压缩、按字号分档笔画加粗补偿、垂直双色渐变、悬空投影、SDF 外描边与 31 度斜向流光；</li>
 *   <li>同一文本按图集页（最多 4 页）合批提交 GPU；未收录、非默认 {@link Style} 或尚在后台烘焙的码点逐字透明回退至原版 {@link Font}。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class SdfTextRenderer {
   public enum Align {
      LEFT,
      CENTER,
      RIGHT
   }

   /** 31 度斜向扫光流光参数（与精雕金属边框逻辑坐标同源）。 */
   public record ShimmerSpec(
      boolean enabled,
      float boxX,
      float boxY,
      float refY,
      float bandHalf,
      float sCenter,
      float strength,
      float slopeY,
      int edgeArgb,
      int midArgb,
      int coreArgb
   ) {
      public static final ShimmerSpec NONE = new ShimmerSpec(
         false, 0.0F, 0.0F, 0.0F, 40.0F, 0.0F, 0.0F, 0.60F, 0, 0, 0
      );
   }

   /** 单行或单段 SDF 文本绘制配置。 */
   public record TextSpec(
      float fontSizePx,
      Align align,
      float letterSpacingPx,
      float maxWidthPx,
      int topArgb,
      int botArgb,
      float weightBiasOverride,
      float outlineDist,
      int outlineArgb,
      float shadowAlpha,
      float shadowOffX,
      float shadowOffY,
      ShimmerSpec shimmer
   ) {
      public static TextSpec solid(float fontSizePx, int argb, Align align) {
         return new TextSpec(
            fontSizePx, align, 0.0F, 0.0F, argb, argb,
            Float.NaN, 0.0F, 0xD604010A, 0.85F, 0.0F, 1.4F, ShimmerSpec.NONE
         );
      }
   }

   private record GlyphQuad(
      float x0, float y0, float x1, float y1,
      float u0, float v0, float u1, float v1,
      int topArgb, int botArgb
   ) {
   }

   private record FallbackGlyph(
      String text, float x, float y, float scaleX, float scaleY, int argb, Style style
   ) {
   }

   private static final class StyledChar {
      int codePoint;
      int topArgb;
      int botArgb;
      Style style;
   }

   @SuppressWarnings("unchecked")
   private final List<GlyphQuad>[] pageQuads = new List[SdfGlyphAtlas.MAX_PAGES];
   @SuppressWarnings("unchecked")
   private final List<GlyphQuad>[] shadowPageQuads = new List[SdfGlyphAtlas.MAX_PAGES];
   private final List<FallbackGlyph> fallbackQuads = new ArrayList<>(32);
   private final List<StyledChar> styledScratch = new ArrayList<>(64);

   private boolean batchActive;
   @Nullable private GuiGraphics batchGraphics;
   @Nullable private AsyncSdfFontEngine batchEngine;
   @Nullable private Font batchFallback;
   private float batchWeightBias;
   private float batchOutlineDist;
   private int batchOutlineArgb;
   private ShimmerSpec batchShimmer = ShimmerSpec.NONE;
   private boolean batchHasKey;

   public SdfTextRenderer() {
      for (int i = 0; i < SdfGlyphAtlas.MAX_PAGES; i++) {
         this.pageQuads[i] = new ArrayList<>(128);
         this.shadowPageQuads[i] = new ArrayList<>(128);
      }
   }

   /** 开启多行 SDF 文本合批会话，合并相同渲染状态的多行文字与全部投影以大幅减少 DrawCall。 */
   public void beginBatch(GuiGraphics graphics, @Nullable AsyncSdfFontEngine engine, @Nullable Font fallbackFont) {
      this.batchActive = true;
      this.batchGraphics = graphics;
      this.batchEngine = engine;
      this.batchFallback = fallbackFont;
      this.batchHasKey = false;
      for (int p = 0; p < SdfGlyphAtlas.MAX_PAGES; p++) {
         this.pageQuads[p].clear();
         this.shadowPageQuads[p].clear();
      }
      this.fallbackQuads.clear();
   }

   /** 结束多行合批会话，提交全部缓存的阴影、主字形与回退字符。 */
   public void endBatch() {
      if (!this.batchActive) {
         return;
      }
      try {
         if (this.batchGraphics != null && this.batchEngine != null) {
            this.flushPendingQuads(this.batchGraphics, this.batchEngine, true);
            this.flushFallbackQuads(this.batchGraphics, this.batchFallback);
         }
      } finally {
         this.batchActive = false;
         this.batchGraphics = null;
         this.batchEngine = null;
         this.batchFallback = null;
         this.batchHasKey = false;
         for (int p = 0; p < SdfGlyphAtlas.MAX_PAGES; p++) {
            this.pageQuads[p].clear();
            this.shadowPageQuads[p].clear();
         }
         this.fallbackQuads.clear();
      }
   }

   /** 根据字号给出楷体细笔画补偿值（结合片元物理导数共同保持小字清晰与大字笔锋）。 */
   public static float recommendedWeightBias(float fontSizePx) {
      if (fontSizePx <= 9.5F) {
         return 0.018F;
      }
      if (fontSizePx <= 12.0F) {
         return 0.014F;
      }
      if (fontSizePx <= 15.0F) {
         return 0.009F;
      }
      return 0.004F;
   }

   /**
    * 绘制纯文本字符串（y 为文字垂直居中参考线，与 Tooltip 排版基准一致）。
    * 若 SDF 着色器或字体尚未就绪，自动完整回退至原版 {@link Font}。
    */
   public void drawString(
      GuiGraphics graphics,
      AsyncSdfFontEngine engine,
      @Nullable Font fallbackFont,
      String text,
      float anchorX,
      float centerY,
      TextSpec spec
   ) {
      if (text == null || text.isEmpty()) {
         return;
      }
      this.styledScratch.clear();
      for (int i = 0; i < text.length(); ) {
         int cp = text.codePointAt(i);
         i += Character.charCount(cp);
         StyledChar sc = new StyledChar();
         sc.codePoint = cp;
         sc.topArgb = spec.topArgb();
         sc.botArgb = spec.botArgb();
         sc.style = Style.EMPTY;
         this.styledScratch.add(sc);
      }
      this.renderStyledChars(graphics, engine, fallbackFont, anchorX, centerY, spec);
   }

   /** 绘制 Minecraft {@link Component}，保留内嵌颜色与非默认字体逐字回退。 */
   public void drawComponent(
      GuiGraphics graphics,
      AsyncSdfFontEngine engine,
      @Nullable Font fallbackFont,
      Component component,
      float anchorX,
      float centerY,
      TextSpec spec
   ) {
      if (component == null) {
         return;
      }
      this.drawSequence(graphics, engine, fallbackFont, component.getVisualOrderText(), anchorX, centerY, spec);
   }

   /** 绘制 {@link FormattedCharSequence}，完整支持局部颜色覆写与自定义字体回退。 */
   public void drawSequence(
      GuiGraphics graphics,
      AsyncSdfFontEngine engine,
      @Nullable Font fallbackFont,
      FormattedCharSequence sequence,
      float anchorX,
      float centerY,
      TextSpec spec
   ) {
      if (sequence == null) {
         return;
      }
      this.styledScratch.clear();
      int defaultAlpha = (spec.topArgb() >>> 24) & 0xFF;
      sequence.accept((index, style, cp) -> {
         StyledChar sc = new StyledChar();
         sc.codePoint = cp;
         sc.style = style != null ? style : Style.EMPTY;
         if (style != null && style.getColor() != null) {
            int rgb = style.getColor().getValue() & 0x00FFFFFF;
            sc.topArgb = (defaultAlpha << 24) | rgb;
            sc.botArgb = sc.topArgb;
         } else {
            sc.topArgb = spec.topArgb();
            sc.botArgb = spec.botArgb();
         }
         this.styledScratch.add(sc);
         return true;
      });
      this.renderStyledChars(graphics, engine, fallbackFont, anchorX, centerY, spec);
   }

   private void renderStyledChars(
      GuiGraphics graphics,
      AsyncSdfFontEngine engine,
      @Nullable Font fallbackFont,
      float anchorX,
      float centerY,
      TextSpec spec
   ) {
      if (this.styledScratch.isEmpty()) {
         return;
      }
      boolean sdfUsable = engine != null && engine.isFontReady() && NightfallShaders.sdfTextReady();
      if (!sdfUsable) {
         renderEntireFallback(graphics, fallbackFont, this.styledScratch, anchorX, centerY, spec);
         return;
      }

      float fontSize = Math.max(4.0F, spec.fontSizePx());
      float spacing = spec.letterSpacingPx();
      int count = this.styledScratch.size();
      float[] advances = new float[count];
      float[] kerns = new float[count];
      AsyncSdfFontEngine.GlyphLookup[] lookups = new AsyncSdfFontEngine.GlyphLookup[count];

      float rawWidth = 0.0F;
      int prevCp = -1;
      boolean prevWasSdf = false;
      for (int i = 0; i < count; i++) {
         StyledChar sc = this.styledScratch.get(i);
         if (i > 0) {
            rawWidth += spacing;
         }
         boolean allowSdf = AsyncSdfFontEngine.isDefaultFontStyle(sc.style);
         AsyncSdfFontEngine.GlyphLookup lk = allowSdf ? engine.lookupOrRequest(sc.codePoint) : AsyncSdfFontEngine.GlyphLookup.MISSING_RESULT;
         lookups[i] = lk;
         if (lk.status() == AsyncSdfFontEngine.GlyphStatus.READY || lk.status() == AsyncSdfFontEngine.GlyphStatus.WHITESPACE) {
            if (prevWasSdf && prevCp > 0) {
               kerns[i] = engine.measureKernPx(prevCp, sc.codePoint, fontSize);
               rawWidth += kerns[i];
            }
            advances[i] = lk.advanceNorm() * fontSize;
            rawWidth += advances[i];
            prevWasSdf = true;
         } else {
            advances[i] = AsyncSdfFontEngine.measureFallbackCharWidth(sc.codePoint, fontSize, fallbackFont);
            rawWidth += advances[i];
            prevWasSdf = false;
         }
         prevCp = sc.codePoint;
      }

      float scaleX = (spec.maxWidthPx() > 0.0F && rawWidth > spec.maxWidthPx())
         ? (spec.maxWidthPx() / rawWidth)
         : 1.0F;
      float drawWidth = rawWidth * scaleX;
      float startX = anchorX;
      if (spec.align() == Align.RIGHT) {
         startX = anchorX - drawWidth;
      } else if (spec.align() == Align.CENTER) {
         startX = anchorX - drawWidth * 0.5F;
      }

      // 将垂直中心 centerY 换算为 TrueType 基线坐标（中英对齐）
      float baselineY = centerY + (engine.ascentNorm() + engine.descentNorm()) * 0.5F * fontSize;

      float weightBias = Float.isNaN(spec.weightBiasOverride())
         ? recommendedWeightBias(fontSize)
         : spec.weightBiasOverride();
      float outlineDist = Math.max(0.0F, spec.outlineDist());
      ShimmerSpec shimmer = spec.shimmer() != null ? spec.shimmer() : ShimmerSpec.NONE;

      if (this.batchActive) {
         if (this.batchHasKey && !sameBatchState(weightBias, outlineDist, spec.outlineArgb(), shimmer)) {
            this.flushPendingQuads(graphics, engine, false);
         }
         this.batchWeightBias = weightBias;
         this.batchOutlineDist = outlineDist;
         this.batchOutlineArgb = spec.outlineArgb();
         this.batchShimmer = shimmer;
         this.batchHasKey = true;
      } else {
         for (int p = 0; p < SdfGlyphAtlas.MAX_PAGES; p++) {
            this.pageQuads[p].clear();
            this.shadowPageQuads[p].clear();
         }
         this.fallbackQuads.clear();
         this.batchWeightBias = weightBias;
         this.batchOutlineDist = outlineDist;
         this.batchOutlineArgb = spec.outlineArgb();
         this.batchShimmer = shimmer;
         this.batchHasKey = true;
      }

      boolean hasShadow = spec.shadowAlpha() > 0.01F;
      int shadowBaseAlpha = Mth.clamp(Math.round(spec.shadowAlpha() * 255.0F), 0, 255);
      float shOx = spec.shadowOffX();
      float shOy = spec.shadowOffY();

      float cursorX = startX;
      float fallbackScaleY = fontSize / 9.0F;
      float fallbackScaleX = fallbackScaleY * scaleX;
      float fallbackTopY = centerY - fontSize * 0.44F;

      for (int i = 0; i < count; i++) {
         StyledChar sc = this.styledScratch.get(i);
         if (i > 0) {
            cursorX += spacing * scaleX;
         }
         cursorX += kerns[i] * scaleX;
         AsyncSdfFontEngine.GlyphLookup lk = lookups[i];
         if (lk.status() == AsyncSdfFontEngine.GlyphStatus.READY && lk.entry() != null) {
            SdfGlyphAtlas.AtlasEntry e = lk.entry();
            float gx0 = cursorX + e.xOffsetNorm * fontSize * scaleX;
            float gy0 = baselineY + e.yOffsetNorm * fontSize;
            float gx1 = gx0 + e.widthNorm * fontSize * scaleX;
            float gy1 = gy0 + e.heightNorm * fontSize;
            this.pageQuads[e.pageIndex].add(new GlyphQuad(
               gx0, gy0, gx1, gy1,
               e.u0, e.v0, e.u1, e.v1,
               sc.topArgb, sc.botArgb
            ));
            if (hasShadow) {
               int ta = (((sc.topArgb >>> 24) & 0xFF) * shadowBaseAlpha) / 255;
               int ba = (((sc.botArgb >>> 24) & 0xFF) * shadowBaseAlpha) / 255;
               this.shadowPageQuads[e.pageIndex].add(new GlyphQuad(
                  gx0 + shOx, gy0 + shOy, gx1 + shOx, gy1 + shOy,
                  e.u0, e.v0, e.u1, e.v1,
                  (ta << 24) | 0x04010A, (ba << 24) | 0x04010A
               ));
            }
         } else if (lk.status() == AsyncSdfFontEngine.GlyphStatus.PENDING || lk.status() == AsyncSdfFontEngine.GlyphStatus.MISSING) {
            if (fallbackFont != null && !Character.isWhitespace(sc.codePoint)) {
               this.fallbackQuads.add(new FallbackGlyph(
                  new String(Character.toChars(sc.codePoint)),
                  cursorX, fallbackTopY, fallbackScaleX, fallbackScaleY,
                  sc.topArgb, sc.style
               ));
            }
         }
         cursorX += advances[i] * scaleX;
      }

      if (!this.batchActive) {
         this.flushPendingQuads(graphics, engine, true);
         this.flushFallbackQuads(graphics, fallbackFont);
      }
   }

   private boolean sameBatchState(float wb, float outlineDist, int outlineArgb, ShimmerSpec shimmer) {
      return Math.abs(this.batchWeightBias - wb) < 0.002F
         && Math.abs(this.batchOutlineDist - outlineDist) < 0.002F
         && (outlineDist <= 0.001F || this.batchOutlineArgb == outlineArgb)
         && this.batchShimmer.equals(shimmer);
   }

   private void flushPendingQuads(GuiGraphics graphics, AsyncSdfFontEngine engine, boolean flushShadowsNow) {
      ShaderInstance shader = NightfallShaders.sdfText;
      if (shader == null) {
         return;
      }
      boolean anyMain = false;
      boolean anyShadow = false;
      for (int p = 0; p < SdfGlyphAtlas.MAX_PAGES; p++) {
         if (!this.pageQuads[p].isEmpty()) {
            anyMain = true;
         }
         if (!this.shadowPageQuads[p].isEmpty()) {
            anyShadow = true;
         }
      }
      if (!anyMain && !(flushShadowsNow && anyShadow)) {
         return;
      }

      Matrix4f poseMat = graphics.pose().last().pose();
      boolean prevDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
      boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.setShader(() -> shader);

      int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
      int prevMojangTex0 = RenderSystem.getShaderTexture(0);
      GL13.glActiveTexture(GL13.GL_TEXTURE0);
      int prevTex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

      try {
         // Pass 1：先绘制已累积的悬空暗墨投影，再覆绘雕版主字形
         if (anyShadow) {
            setUniforms(shader, SdfFontFace.SDF_ONEDGE_NORM, this.batchWeightBias + 0.012F, 0.0F, 1.85F, 0, ShimmerSpec.NONE);
            for (int p = 0; p < SdfGlyphAtlas.MAX_PAGES; p++) {
               List<GlyphQuad> sq = this.shadowPageQuads[p];
               int texId = engine.atlasPageTextureId(p);
               if (sq.isEmpty() || texId <= 0) {
                  continue;
               }
               bindPageTexture(shader, texId);
               emitQuadsDirect(poseMat, sq);
               sq.clear();
            }
         }

         if (anyMain) {
            setUniforms(
               shader,
               SdfFontFace.SDF_ONEDGE_NORM,
               this.batchWeightBias,
               this.batchOutlineDist,
               0.66F,
               this.batchOutlineArgb,
               this.batchShimmer
            );
            for (int p = 0; p < SdfGlyphAtlas.MAX_PAGES; p++) {
               List<GlyphQuad> mq = this.pageQuads[p];
               int texId = engine.atlasPageTextureId(p);
               if (mq.isEmpty() || texId <= 0) {
                  continue;
               }
               bindPageTexture(shader, texId);
               emitQuadsDirect(poseMat, mq);
               mq.clear();
            }
         }
      } finally {
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex0);
         RenderSystem.setShaderTexture(0, prevMojangTex0);
         GlGuard.syncActiveTexture(prevActive);
         RenderSystem.depthMask(prevDepthMask);
         if (prevDepthTest) {
            RenderSystem.enableDepthTest();
         } else {
            RenderSystem.disableDepthTest();
         }
      }
   }

   private void flushFallbackQuads(GuiGraphics graphics, @Nullable Font fallbackFont) {
      if (this.fallbackQuads.isEmpty() || fallbackFont == null) {
         this.fallbackQuads.clear();
         return;
      }
      PoseStack pose = graphics.pose();
      for (FallbackGlyph fg : this.fallbackQuads) {
         if (((fg.argb >>> 24) & 0xFF) < 4) {
            continue;
         }
         pose.pushPose();
         pose.translate(fg.x, fg.y, 0.0F);
         pose.scale(fg.scaleX, fg.scaleY, 1.0F);
         Component c = Component.literal(fg.text).withStyle(fg.style);
         graphics.drawString(fallbackFont, c, 0, 0, fg.argb, true);
         pose.popPose();
      }
      this.fallbackQuads.clear();
   }

   private static void emitQuadsDirect(Matrix4f poseMat, List<GlyphQuad> quads) {
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX);
      for (GlyphQuad q : quads) {
         int tr = (q.topArgb >>> 16) & 0xFF;
         int tg = (q.topArgb >>> 8) & 0xFF;
         int tb = q.topArgb & 0xFF;
         int ta = (q.topArgb >>> 24) & 0xFF;
         int br = (q.botArgb >>> 16) & 0xFF;
         int bg = (q.botArgb >>> 8) & 0xFF;
         int bbCol = q.botArgb & 0xFF;
         int ba = (q.botArgb >>> 24) & 0xFF;
         bb.vertex(poseMat, q.x0, q.y0, 0.0F).color(tr, tg, tb, ta).uv(q.u0, q.v0).endVertex();
         bb.vertex(poseMat, q.x0, q.y1, 0.0F).color(br, bg, bbCol, ba).uv(q.u0, q.v1).endVertex();
         bb.vertex(poseMat, q.x1, q.y1, 0.0F).color(br, bg, bbCol, ba).uv(q.u1, q.v1).endVertex();
         bb.vertex(poseMat, q.x1, q.y0, 0.0F).color(tr, tg, tb, ta).uv(q.u1, q.v0).endVertex();
      }
      BufferUploader.drawWithShader(bb.end());
   }

   private static void bindPageTexture(ShaderInstance shader, int texId) {
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
      RenderSystem.setShaderTexture(0, texId);
      shader.setSampler("Sampler0", texId);
   }

   private static void setUniforms(
      ShaderInstance shader,
      float onedge,
      float weightBias,
      float outlineDist,
      float softness,
      int outlineArgb,
      ShimmerSpec shimmer
   ) {
      if (shader.getUniform("SdfMetrics") != null) {
         shader.getUniform("SdfMetrics").set(onedge, weightBias, outlineDist, softness);
      }
      if (shader.getUniform("OutlineColor") != null) {
         shader.getUniform("OutlineColor").set(
            ((outlineArgb >>> 16) & 0xFF) / 255.0F,
            ((outlineArgb >>> 8) & 0xFF) / 255.0F,
            (outlineArgb & 0xFF) / 255.0F,
            ((outlineArgb >>> 24) & 0xFF) / 255.0F
         );
      }
      if (shader.getUniform("ShimmerBox") != null) {
         shader.getUniform("ShimmerBox").set(shimmer.boxX(), shimmer.boxY(), shimmer.refY(), shimmer.bandHalf());
      }
      if (shader.getUniform("ShimmerParams") != null) {
         shader.getUniform("ShimmerParams").set(
            shimmer.enabled() ? 1.0F : 0.0F,
            shimmer.sCenter(),
            shimmer.strength(),
            shimmer.slopeY()
         );
      }
      setColorUniform(shader, "ShimmerEdge", shimmer.edgeArgb());
      setColorUniform(shader, "ShimmerMid", shimmer.midArgb());
      setColorUniform(shader, "ShimmerCore", shimmer.coreArgb());
   }

   private static void setColorUniform(ShaderInstance shader, String name, int argb) {
      if (shader.getUniform(name) != null) {
         shader.getUniform(name).set(
            ((argb >>> 16) & 0xFF) / 255.0F,
            ((argb >>> 8) & 0xFF) / 255.0F,
            (argb & 0xFF) / 255.0F,
            ((argb >>> 24) & 0xFF) / 255.0F
         );
      }
   }

   private static void renderEntireFallback(
      GuiGraphics graphics,
      @Nullable Font fallbackFont,
      List<StyledChar> chars,
      float anchorX,
      float centerY,
      TextSpec spec
   ) {
      if (fallbackFont == null || ((spec.topArgb() >>> 24) & 0xFF) < 4) {
         return;
      }
      StringBuilder sb = new StringBuilder(chars.size());
      for (StyledChar sc : chars) {
         sb.appendCodePoint(sc.codePoint);
      }
      String text = sb.toString();
      float scaleY = Math.max(4.0F, spec.fontSizePx()) / 9.0F;
      float rawW = fallbackFont.width(text) * scaleY;
      float scaleX = (spec.maxWidthPx() > 0.0F && rawW > spec.maxWidthPx())
         ? (scaleY * (spec.maxWidthPx() / rawW))
         : scaleY;
      float drawW = fallbackFont.width(text) * scaleX;
      float startX = anchorX;
      if (spec.align() == Align.RIGHT) {
         startX = anchorX - drawW;
      } else if (spec.align() == Align.CENTER) {
         startX = anchorX - drawW * 0.5F;
      }
      PoseStack pose = graphics.pose();
      pose.pushPose();
      pose.translate(startX, centerY - spec.fontSizePx() * 0.44F, 0.0F);
      pose.scale(scaleX, scaleY, 1.0F);
      graphics.drawString(fallbackFont, text, 0, 0, spec.topArgb(), spec.shadowAlpha() > 0.1F);
      pose.popPose();
   }
}
