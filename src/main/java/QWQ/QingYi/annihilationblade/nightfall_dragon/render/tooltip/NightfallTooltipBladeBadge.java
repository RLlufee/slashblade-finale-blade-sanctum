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
 * 由两层组成：
 * <ol>
 *   <li>底层：{@code nf_tooltip_halo} 慢旋双龙圣环底阵（采样 {@code nf_gui_dragon_halo_mask.png} 并实时三态着色）；</li>
 *   <li>顶层：局部 {@code glScissor} 清空徽章区深度缓冲后，直接套用 {@link NightfallShaders#bladePbr} 实时渲染 3D
 *       {@code nightfall_dragon.obj} 整刀（伴鞘 {@code sheath} + 主刀 {@code blade} + 9 节逆鳞 {@code dragon_spines}
 *       + 一态 24 枚锁链 {@code seal_chains}）。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTooltipBladeBadge {
   // nightfall_dragon.obj 主刀包围盒 X=[-293.7, 66.0]，几何中心 X≈-113.85，全长≈359.7
   private static final float BLADE_CENTER_X = -113.85F;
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

      // 局部 Scissor 清空徽章区域深度缓冲，避免污染屏幕其他 GUI 深度或被底碑深度遮挡
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      float clearHalf = 68.0F * sc;
      float scaleX = fbW / Math.max(1.0F, (float)layout.guiW());
      float scaleY = fbH / Math.max(1.0F, (float)layout.guiH());
      int scx = Mth.floor((hx - clearHalf + shakePxX) * scaleX);
      int scy = Mth.floor((layout.guiH() - (hy + clearHalf + shakePxY)) * scaleY);
      int scw = Math.max(1, Mth.ceil((hx + clearHalf + shakePxX) * scaleX) - scx);
      int sch = Math.max(1, Mth.ceil((layout.guiH() - (hy - clearHalf + shakePxY)) * scaleY) - scy);

      GL11.glEnable(GL11.GL_SCISSOR_TEST);
      GL11.glScissor(scx, scy, scw, sch);
      RenderSystem.depthMask(true);
      GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);
      GL11.glDisable(GL11.GL_SCISSOR_TEST);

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
      float tiltDeg = 42.0F + Mth.sin(time * 1.3F) * 1.5F - state.paraX() * 3.5F;
      float yawDeg = 180.0F + 14.0F + state.paraX() * 14.0F;
      float pitchDeg = 10.0F - state.paraY() * 8.0F;
      float modelScale = (94.0F * sc) / BLADE_SPAN_OBJ;
      float badgePulse = Math.max(0.28F, state.transitionPulse());

      Matrix4f mvBase = RenderSystem.getModelViewMatrix();
      Matrix4f projMat = RenderSystem.getProjectionMatrix();

      PoseStack localPose = new PoseStack();
      // 主体居中于圣环中心并置于前方深度层（Z=480），scale(s, -s, s) 抵消 GUI 正交投影的 Y 翻转以保持正面剔除方向一致
      localPose.translate(hx, hy + floatY, 480.0F);
      localPose.scale(modelScale, -modelScale, modelScale);
      localPose.mulPose(Axis.ZP.rotationDegrees(tiltDeg));
      localPose.mulPose(Axis.YP.rotationDegrees(yawDeg));
      localPose.mulPose(Axis.XP.rotationDegrees(pitchDeg));

      RenderSystem.enableDepthTest();
      GL11.glDepthFunc(GL11.GL_LEQUAL);
      RenderSystem.depthMask(true);
      RenderSystem.enableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);

      try {
         // 1. 后景重装黑曜龙鞘（略向后下错位并微倾，与前景主刀构成伴鞘交叉层次且不互穿）
         if (vboSheath != null) {
            localPose.pushPose();
            localPose.translate(10.0F, -18.0F, -32.0F);
            localPose.mulPose(Axis.ZP.rotationDegrees(-8.0F));
            localPose.translate(-BLADE_CENTER_X, 0.0F, 0.0F);
            drawBladeVbo(
               bladeShader, vboSheath, mvBase, localPose.last().pose(), projMat,
               2, formProgress, badgePulse, 0.0F, SPINES_SEALED,
               albTex, nhrTex, emkTex, sealTex, noise3dTex
            );
            localPose.popPose();
         }

         // 2. 前景主刀刃 + 9 节逆鳞 + 一态 24 枚封龙锁链
         localPose.pushPose();
         localPose.translate(-6.0F, 8.0F, 18.0F);
         localPose.translate(-BLADE_CENTER_X, 0.0F, 0.0F);
         Matrix4f bladeLocalMat = localPose.last().pose();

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
         localPose.popPose();
      } finally {
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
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
