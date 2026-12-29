package QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip;

import QWQ.QingYi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeAnchors;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeRenderTypes;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeTextures;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.capture.ProceduralAssets;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import mods.flammpfeil.slashblade.client.renderer.model.BladeModelManager;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 魔龙夜陨 Tooltip 3.0 Layer 4 左上角破框圣物徽章渲染器。
 * <p>
 * 按深度分层合成：
 * <ol>
 *   <li>底层：{@code nf_tooltip_halo} 慢旋双龙圣环底阵（采样 {@code nf_gui_dragon_halo_mask.png} 并实时三态着色）；</li>
 *   <li>后景层：鞘下柔焦投影与 3D 重装黑曜龙鞘（{@code sheath}，利用模型固有 {@code +17°} 倾角偏转 {@code -25°} 形成
 *       {@code -42°} 西北-东南对角线姿态，并以 {@code shaderMode=2} 适度压稳）；</li>
 *   <li>中层隔离影：绘于龙鞘之上、主刀之下的沿刀轴柔焦跨鞘投影与三态微辉光，在交叉点建立前后空间分离；</li>
 *   <li>前景层：局部 {@code glScissor} 清深后以 {@link NightfallShaders#bladePbr} 实时渲染 {@code +42°} 3D 魔龙主刀
 *       （{@code blade} + 9 节逆鳞 {@code dragon_spines} + 一态 24 枚锁链 {@code seal_chains}），与后景龙鞘构成
 *       {@code 84°} 对称 X 形交叉。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTooltipBladeBadge {
   // nightfall_dragon.obj 主刀与龙鞘几何中心及全长基准
   private static final float BLADE_CENTER_X = -113.85F;
   private static final float SHEATH_CENTER_X = -119.50F;
   private static final float BLADE_SPAN_OBJ = 360.0F;

   private static final float[] SPINES_SEALED = { 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F };
   private static final float[] SPINES_AWAKENED = {
      -1.35F, -1.42F, -1.48F, -1.50F, -1.48F, -1.45F, -1.40F, -1.35F, -1.30F
   };
   private static final float[] SPINES_FINAL = {
      -3.45F, -3.65F, -3.80F, -3.85F, -3.82F, -3.76F, -3.68F, -3.56F, -3.40F
   };

   private NightfallTooltipBladeBadge() {
   }

   /** 绘制左上角慢旋双龙圣环与实时 3D 魔龙夜陨整刀。 */
   public static void render(
      GuiGraphics graphics,
      NightfallTooltipLayout.ComputedLayout layout,
      int formId,
      NightfallTooltipState state,
      float shakePxX,
      float shakePxY
   ) {
      NightfallTooltipLayout.SteleRect box = layout.main();
      float sc = layout.scale();
      float haloR = 42.0F * sc;
      float minPad = haloR + 4.0F * sc;
      float hx = Math.max(minPad, box.x() + 5.0F * sc);
      float hy = Math.max(minPad, box.y() + 10.0F * sc);

      renderHaloBackdrop(graphics, hx, hy, haloR, state);
      render3DBladeAndSheath(graphics, layout, hx, hy, sc, formId, state, shakePxX, shakePxY);
   }

   private static void renderHaloBackdrop(
      GuiGraphics graphics,
      float hx,
      float hy,
      float haloR,
      NightfallTooltipState state
   ) {
      ShaderInstance haloShader = NightfallShaders.tooltipHalo;
      if (haloShader == null) {
         return;
      }
      int maskTex = NightfallBladeTextures.INSTANCE.guiHaloMaskTexId();
      float quadR = haloR * 1.15F;

      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(() -> haloShader);

      if (maskTex > 0) {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, maskTex);
         RenderSystem.setShaderTexture(0, maskTex);
         haloShader.setSampler("Sampler0", maskTex);
      }

      haloShader.safeGetUniform("HaloState").set(state.kGold(), state.fPurple(), state.haloAngle(), 1.0F);
      haloShader.safeGetUniform("HaloMeta").set(maskTex > 0 ? 1.0F : 0.0F, state.transitionPulse(), state.elapsedSec(), 0.0F);

      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
      bb.vertex(mat, hx - quadR, hy - quadR, 0.0F).uv(0.0F, 0.0F).endVertex();
      bb.vertex(mat, hx - quadR, hy + quadR, 0.0F).uv(0.0F, 1.0F).endVertex();
      bb.vertex(mat, hx + quadR, hy + quadR, 0.0F).uv(1.0F, 1.0F).endVertex();
      bb.vertex(mat, hx + quadR, hy - quadR, 0.0F).uv(1.0F, 0.0F).endVertex();
      BufferUploader.drawWithShader(bb.end());
   }

   private static void render3DBladeAndSheath(
      GuiGraphics graphics,
      NightfallTooltipLayout.ComputedLayout layout,
      float hx,
      float hy,
      float sc,
      int formId,
      NightfallTooltipState state,
      float shakePxX,
      float shakePxY
   ) {
      ShaderInstance bladeShader = NightfallShaders.bladePbr;
      if (bladeShader == null) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getTextureManager() == null || mc.getWindow() == null) {
         return;
      }
      WavefrontObject model = BladeModelManager.getInstance().getModel(NightfallDragonDefinitions.BLADE_MODEL);
      if (model == null) {
         return;
      }
      AbstractTexture albedoObj = mc.getTextureManager().getTexture(NightfallDragonDefinitions.BLADE_TEXTURE);
      if (albedoObj == null || albedoObj.getId() <= 0) {
         return;
      }

      VertexBuffer vboSheath = NightfallBladeAnchors.INSTANCE.getOrBakeVbo(model, "sheath", NightfallBladeAnchors.PART_BODY);
      VertexBuffer vboBlade = NightfallBladeAnchors.INSTANCE.getOrBakeVbo(model, "blade", NightfallBladeAnchors.PART_BODY);
      VertexBuffer vboSpines = NightfallBladeAnchors.INSTANCE.getOrBakeVbo(model, NightfallBladeAnchors.GROUP_SPINES, NightfallBladeAnchors.PART_SPINE);
      VertexBuffer vboChains = (formId == 0)
         ? NightfallBladeAnchors.INSTANCE.getOrBakeVbo(model, NightfallBladeAnchors.GROUP_CHAINS, NightfallBladeAnchors.PART_CHAIN)
         : null;
      if (vboBlade == null) {
         return;
      }

      // 徽章区局部深度清理窗口（用于隔离后景龙鞘与前景主刀，避免污染屏幕其他 GUI 深度）
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      float clearHalf = 74.0F * sc;
      float scaleX = fbW / Math.max(1.0F, (float)layout.guiW());
      float scaleY = fbH / Math.max(1.0F, (float)layout.guiH());
      int scx = Mth.floor((hx - clearHalf + shakePxX) * scaleX);
      int scy = Mth.floor((layout.guiH() - (hy + clearHalf + shakePxY)) * scaleY);
      int scw = Math.max(1, Mth.ceil((hx + clearHalf + shakePxX) * scaleX) - scx);
      int sch = Math.max(1, Mth.ceil((layout.guiH() - (hy - clearHalf + shakePxY)) * scaleY) - scy);

      int albTex = albedoObj.getId();
      int nhrTex = NightfallBladeTextures.INSTANCE.nhrTexId();
      int emkTex = NightfallBladeTextures.INSTANCE.emkTexId();
      int sealTex = NightfallBladeTextures.INSTANCE.iconDragonSealTexId();
      int noise3dTex = ProceduralAssets.INSTANCE.ensureUploaded() ? ProceduralAssets.INSTANCE.noise3dTexture() : 0;

      float formProgress = Mth.clamp(formId * 0.5F, 0.0F, 1.0F);
      float[] spineLifts = (formId == 2) ? SPINES_FINAL : (formId == 1 ? SPINES_AWAKENED : SPINES_SEALED);
      float spineLiftNorm = (formId == 2) ? 1.0F : (formId == 1 ? 0.39F : 0.0F);
      float time = state.elapsedSec();
      float floatY = Mth.sin(time * 2.1F) * 1.6F * sc;
      float sway = Mth.sin(time * 1.3F) * 1.2F - state.paraX() * 2.8F;
      float bladeTiltDeg = 42.0F + sway;
      // sheath 原生主轴倾角 +17.0°，经 Y 翻转 180° 后呈 -17.0°，叠加 -25.0° 即成对称 -42.0° 交叉角
      float sheathTiltDeg = -25.0F - sway * 0.55F;
      float sheathScreenAxisDeg = -42.0F - sway * 0.55F;
      float bladeYawDeg = 180.0F + 10.0F + state.paraX() * 14.0F;
      float sheathYawDeg = 180.0F - 14.0F + state.paraX() * 10.0F;
      float pitchDeg = 6.0F - state.paraY() * 8.0F;
      float bladeScale = (112.0F * sc) / BLADE_SPAN_OBJ;
      float sheathScale = (96.0F * sc) / BLADE_SPAN_OBJ;
      float badgePulse = Math.max(0.35F, state.transitionPulse());

      Matrix4f mvBase = RenderSystem.getModelViewMatrix();
      Matrix4f projMat = RenderSystem.getProjectionMatrix();

      try {
         // 1. 后景层：鞘下柔焦暗影 + 独立清深后的 3D 重装黑曜龙鞘（西北-东南 -42°）
         if (vboSheath != null) {
            renderSheathShadow(graphics, hx + 2.0F * sc, hy + floatY + 1.5F * sc, sheathScreenAxisDeg, sc);
            clearBadgeDepth(scx, scy, scw, sch);

            PoseStack sheathPose = new PoseStack();
            sheathPose.translate(hx + 2.5F * sc, hy + floatY + 1.5F * sc, 455.0F);
            sheathPose.scale(sheathScale, -sheathScale, sheathScale);
            sheathPose.mulPose(Axis.ZP.rotationDegrees(sheathTiltDeg));
            sheathPose.mulPose(Axis.YP.rotationDegrees(sheathYawDeg));
            sheathPose.mulPose(Axis.XP.rotationDegrees(pitchDeg));
            sheathPose.translate(-SHEATH_CENTER_X, -6.2F, -6.3F);

            RenderSystem.enableDepthTest();
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);

            drawBladeVbo(
               bladeShader, vboSheath, mvBase, sheathPose.last().pose(), projMat,
               2, formProgress, badgePulse, 0.0F, SPINES_SEALED,
               albTex, nhrTex, emkTex, sealTex, noise3dTex
            );
         }

         // 2. 中层隔离影：绘于后景龙鞘之上、前景主刀之下，在交叉点投下柔焦暗影以拉开纵深
         RenderSystem.depthMask(false);
         renderBladeShadowAndGlow(graphics, hx - 1.5F * sc, hy + floatY - 1.0F * sc, bladeTiltDeg, sc, formId);

         // 3. 前景层：再次局部清深，绘制 +42° 主刀 + 9 节逆鳞 + 一态 24 枚锁链，保证前景主刀不被后景鞘体穿透
         clearBadgeDepth(scx, scy, scw, sch);

         PoseStack bladePose = new PoseStack();
         // scale(s, -s, s) 抵消 GUI 正交投影的 Y 翻转以保持正面绕序一致
         bladePose.translate(hx - 1.5F * sc, hy + floatY - 1.0F * sc, 515.0F);
         bladePose.scale(bladeScale, -bladeScale, bladeScale);
         bladePose.mulPose(Axis.ZP.rotationDegrees(bladeTiltDeg));
         bladePose.mulPose(Axis.YP.rotationDegrees(bladeYawDeg));
         bladePose.mulPose(Axis.XP.rotationDegrees(pitchDeg));
         bladePose.translate(-BLADE_CENTER_X, -4.5F, 1.1F);

         RenderSystem.enableDepthTest();
         GL11.glDepthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(true);
         RenderSystem.enableCull();
         RenderSystem.enableBlend();
         RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);

         Matrix4f bladeLocalMat = bladePose.last().pose();
         drawBladeVbo(
            bladeShader, vboBlade, mvBase, bladeLocalMat, projMat,
            0, formProgress, badgePulse, spineLiftNorm, spineLifts,
            albTex, nhrTex, emkTex, sealTex, noise3dTex
         );
         if (vboSpines != null) {
            drawBladeVbo(
               bladeShader, vboSpines, mvBase, bladeLocalMat, projMat,
               1, formProgress, badgePulse, spineLiftNorm, spineLifts,
               albTex, nhrTex, emkTex, sealTex, noise3dTex
            );
         }
         if (vboChains != null) {
            drawBladeVbo(
               bladeShader, vboChains, mvBase, bladeLocalMat, projMat,
               1, formProgress, badgePulse, 0.0F, SPINES_SEALED,
               albTex, nhrTex, emkTex, sealTex, noise3dTex
            );
         }
      } finally {
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      }
   }

   private static void clearBadgeDepth(int scx, int scy, int scw, int sch) {
      GL11.glEnable(GL11.GL_SCISSOR_TEST);
      GL11.glScissor(scx, scy, scw, sch);
      RenderSystem.depthMask(true);
      GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
      GL11.glDisable(GL11.GL_SCISSOR_TEST);
   }

   /** 沿后景龙鞘轴向绘制柔和底影，使其从明亮圣环花纹中分离。 */
   private static void renderSheathShadow(
      GuiGraphics graphics,
      float cx,
      float cy,
      float screenAxisDeg,
      float sc
   ) {
      float rad = -screenAxisDeg * Mth.DEG_TO_RAD;
      float cosA = Mth.cos(rad);
      float sinA = Mth.sin(rad);

      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
      emitFeatheredEllipse(bb, mat, cx + 1.5F * sc, cy + 2.5F * sc, 46.0F * sc, 12.0F * sc, cosA, sinA, 4, 1, 9, 132);
      BufferUploader.drawWithShader(bb.end());
   }

   /** 沿前景主刀斜轴绘制悬空柔焦投影与三态微辉光，保持双龙圣环本体不变同时拉清刀体轮廓。 */
   private static void renderBladeShadowAndGlow(
      GuiGraphics graphics,
      float cx,
      float cy,
      float tiltDeg,
      float sc,
      int formId
   ) {
      float rad = -tiltDeg * Mth.DEG_TO_RAD;
      float cosA = Mth.cos(rad);
      float sinA = Mth.sin(rad);

      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

      Matrix4f mat = graphics.pose().last().pose();
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);

      emitFeatheredEllipse(bb, mat, cx + 2.5F * sc, cy + 3.5F * sc, 54.0F * sc, 11.5F * sc, cosA, sinA, 5, 2, 12, 184);
      emitFeatheredEllipse(bb, mat, cx + 0.5F * sc, cy + 1.0F * sc, 52.0F * sc, 7.0F * sc, cosA, sinA, 4, 1, 9, 158);
      int gr = (formId == 1) ? 255 : (formId == 2 ? 204 : 158);
      int gg = (formId == 1) ? 174 : (formId == 2 ? 92 : 72);
      int gb = (formId == 1) ? 42 : 255;
      emitFeatheredEllipse(bb, mat, cx, cy, 55.0F * sc, 5.2F * sc, cosA, sinA, gr, gg, gb, 62);
      BufferUploader.drawWithShader(bb.end());
   }

   private static void emitFeatheredEllipse(
      BufferBuilder bb,
      Matrix4f mat,
      float cx,
      float cy,
      float rx,
      float ry,
      float cosA,
      float sinA,
      int r,
      int g,
      int b,
      int aCenter
   ) {
      final int seg = 24;
      for (int i = 0; i < seg; i++) {
         float t0 = (i / (float)seg) * Mth.TWO_PI;
         float t1 = ((i + 1) / (float)seg) * Mth.TWO_PI;
         float lx0 = Mth.cos(t0) * rx;
         float ly0 = Mth.sin(t0) * ry;
         float lx1 = Mth.cos(t1) * rx;
         float ly1 = Mth.sin(t1) * ry;
         float x0 = cx + lx0 * cosA - ly0 * sinA;
         float y0 = cy + lx0 * sinA + ly0 * cosA;
         float x1 = cx + lx1 * cosA - ly1 * sinA;
         float y1 = cy + lx1 * sinA + ly1 * cosA;
         bb.vertex(mat, cx, cy, 0.0F).color(r, g, b, aCenter).endVertex();
         bb.vertex(mat, x0, y0, 0.0F).color(r, g, b, 0).endVertex();
         bb.vertex(mat, x1, y1, 0.0F).color(r, g, b, 0).endVertex();
      }
   }

   private static void drawBladeVbo(
      ShaderInstance shader,
      VertexBuffer vbo,
      Matrix4f mvBase,
      Matrix4f localMat,
      Matrix4f projMat,
      int shaderMode,
      float formProgress,
      float pulseEnergy,
      float spineLiftNorm,
      float[] spineLifts,
      int albTex,
      int nhrTex,
      int emkTex,
      int sealTex,
      int noise3dTex
   ) {
      shader.setSampler("Sampler0", albTex);
      shader.setSampler("Sampler1", albTex);
      shader.setSampler("Sampler2", albTex);
      shader.setSampler("Sampler3", nhrTex > 0 ? nhrTex : albTex);
      shader.setSampler("Sampler4", emkTex > 0 ? emkTex : albTex);
      shader.setSampler("Sampler5", sealTex > 0 ? sealTex : albTex);

      NightfallBladeRenderTypes.applyBladeUniforms(
         shader, shaderMode, true, 0, false,
         formProgress, pulseEnergy, 0.0F, spineLiftNorm,
         spineLifts, 0.0F, 0.0F, true,
         LightTexture.FULL_BRIGHT, false, false
      );
      if (shader.COLOR_MODULATOR != null) {
         shader.COLOR_MODULATOR.set(1.0F, 1.0F, 1.0F, 1.0F);
      }
      Matrix4f finalMv = new Matrix4f(mvBase).mul(localMat);
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(finalMv);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(projMat);
      }

      vbo.bind();
      shader.apply();
      try {
         if (noise3dTex > 0) {
            EnginePipeline.bindNoise3D(shader.getId(), noise3dTex);
         }
         vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }
}
