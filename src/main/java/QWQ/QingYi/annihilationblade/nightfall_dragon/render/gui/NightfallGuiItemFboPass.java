package QWQ.QingYi.annihilationblade.nightfall_dragon.render.gui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallConfigSnapshot;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeStateTracker;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.target.FxTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import com.mojang.blaze3d.vertex.VertexSorting;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * 魔龙夜陨 GUI / 背包 / 快捷栏 / JEI / ItemZoom 实时离屏 HDR FBO 轮廓流焰与双级 Bloom 管线。
 * <p>
 * 维护常规槽位（{@code 256²} 捕获 / {@code 256²} SDF）与 ItemZoom 大图（{@code 768²} 捕获 / {@code 384²} SDF）两套独立持久化
 * 目标池，避免背包槽位与放大预览同帧并存时反复销毁重建 FBO；综合读取 {@code ModelViewMatrix * guiPose} 识别真实屏幕像素尺度。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallGuiItemFboPass {
   public static final NightfallGuiItemFboPass INSTANCE = new NightfallGuiItemFboPass();

   private static final float CAPTURE_HALF_LOGIC = 18.0F;
   private static final int SLOT_CAP_SIZE = 256;
   private static final int SLOT_SDF_SIZE = 256;
   private static final int ZOOM_CAP_SIZE = 768;
   private static final int ZOOM_SDF_SIZE = 384;

   private final TargetTier slotTier = new TargetTier(SLOT_CAP_SIZE, SLOT_SDF_SIZE);
   private final TargetTier zoomTier = new TargetTier(ZOOM_CAP_SIZE, ZOOM_SDF_SIZE);

   @Nullable private VertexBuffer unitQuadVbo;
   private boolean fboFailed;
   private boolean loggedFailure;

   private static boolean capturing;
   private static final Matrix4f CAPTURE_ORTHO = new Matrix4f().setOrtho(
      -CAPTURE_HALF_LOGIC, CAPTURE_HALF_LOGIC,
       CAPTURE_HALF_LOGIC, -CAPTURE_HALF_LOGIC,
      1000.0F, 3000.0F
   );
   private static final Matrix4f Y_FLIP_MAT = new Matrix4f().scaling(1.0F, -1.0F, 1.0F);
   private static final Matrix4f SAVED_PROJ = new Matrix4f();
   private static final Matrix4f BLIT_MV = new Matrix4f();
   private static final int[] SAVED_VIEWPORT = new int[4];
   private static final int[] SAVED_SCISSOR_BOX = new int[4];

   private NightfallGuiItemFboPass() {
   }

   public static boolean isCapturing() {
      return capturing;
   }

   public boolean canHandle() {
      if (this.fboFailed) {
         return false;
      }
      EngineConfigSnapshot engineCfg = EngineConfigSnapshot.current();
      NightfallConfigSnapshot nfCfg = NightfallConfigSnapshot.current();
      return engineCfg.rendererEnabled()
         && nfCfg.rendererEnabled()
         && NightfallShaders.bladeReady()
         && NightfallShaders.guiItemFxReady();
   }

   public void onShadersReloaded() {
      this.fboFailed = false;
      this.loggedFailure = false;
   }

   /**
    * 接管单次 GUI 魔龙刀渲染：绘制底层深渊双龙圣环 -> 离屏捕获 3D 图标 -> 实时 SDF 流焰与双级 Bloom -> 贴回活动目标。
    *
    * @return {@code true} 表示已完整接管本次绘制；返回 {@code false} 时由调用方回退原版流程
    */
   public boolean renderIcon(
      GuiGraphics guiGraphics,
      @Nullable LivingEntity entity,
      @Nullable Level level,
      ItemStack stack,
      int x,
      int y,
      int seed,
      int guiOffset
   ) {
      if (capturing || !this.canHandle() || stack == null || stack.isEmpty()) {
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getItemRenderer() == null) {
         return false;
      }
      ShaderInstance fxShader = NightfallShaders.guiItemFx;
      ShaderInstance blitShader = NightfallShaders.guiItemBlit;
      if (fxShader == null || blitShader == null) {
         return false;
      }

      // 1. 先在原屏幕目标绘制底层深渊双龙圣环（压暗浅灰背包格，受原有 scissor 正常裁剪）
      NightfallGuiHaloRenderer.renderUnderlay(guiGraphics, stack, x, y, guiOffset);
      guiGraphics.flush();

      // 综合 ModelViewMatrix 与 guiPose（兼容 ItemZoom 仅缩放 ModelViewStack 的调用方式）计算真实屏幕像素尺寸
      Matrix4f guiPose = guiGraphics.pose().last().pose();
      BLIT_MV.set(RenderSystem.getModelViewMatrix()).mul(guiPose);
      float combinedScaleX = (float)Math.hypot(BLIT_MV.m00(), BLIT_MV.m01());
      float combinedScaleY = (float)Math.hypot(BLIT_MV.m10(), BLIT_MV.m11());
      float combinedScale = Math.max(combinedScaleX, combinedScaleY);
      float screenPx = 16.0F * combinedScale * (float)mc.getWindow().getGuiScale();
      boolean useZoomTier = screenPx > 112.0F || combinedScale > 1.65F;
      TargetTier tier = useZoomTier ? this.zoomTier : this.slotTier;
      float hoverBoost = useZoomTier ? 0.65F : 0.0F;

      NightfallBladeStateTracker.RenderState state = NightfallBladeStateTracker.INSTANCE.sampleGuiStatic(stack);
      float now = EngineClock.renderTimeSeconds();

      int savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
      int savedReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
      GL11.glGetIntegerv(GL11.GL_VIEWPORT, SAVED_VIEWPORT);
      boolean savedScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
      GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, SAVED_SCISSOR_BOX);
      boolean savedDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
      boolean savedDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
      boolean savedCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
      boolean savedBlend = GL11.glIsEnabled(GL11.GL_BLEND);
      int savedTex0 = RenderSystem.getShaderTexture(0);
      int savedTex1 = RenderSystem.getShaderTexture(1);
      int savedTex2 = RenderSystem.getShaderTexture(2);
      int savedTex3 = RenderSystem.getShaderTexture(3);
      SAVED_PROJ.set(RenderSystem.getProjectionMatrix());
      VertexSorting savedSorting = RenderSystem.getVertexSorting();

      boolean rendered = false;
      try {
         tier.ensure();
         this.ensureUnitQuadVbo();
         if (tier.iconCapture == null || this.unitQuadVbo == null) {
            return false;
         }

         if (savedScissor) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
         }

         // 2. 离屏捕获带 2.25x 边距的完整 3D 图标（刀身 + 刀鞘 + 封印龙首 + 三态重构耐久框 + 内部雷弧/封印环）
         tier.iconCapture.bindWrite(true);
         RenderSystem.colorMask(true, true, true, true);
         RenderSystem.depthMask(true);
         RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
         RenderSystem.clearDepth(1.0);
         RenderSystem.clear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);

         RenderSystem.setProjectionMatrix(CAPTURE_ORTHO, VertexSorting.ORTHOGRAPHIC_Z);
         PoseStack mvStack = RenderSystem.getModelViewStack();
         mvStack.pushPose();
         mvStack.setIdentity();
         mvStack.translate(0.0F, 0.0F, -2000.0F);
         RenderSystem.applyModelViewMatrix();

         BakedModel bakedModel = mc.getItemRenderer().getModel(stack, level, entity, seed);
         boolean flatLight = !bakedModel.usesBlockLight();
         if (flatLight) {
            Lighting.setupForFlatItems();
         } else {
            Lighting.setupFor3DItems();
         }

         PoseStack capPose = new PoseStack();
         capPose.translate(0.0F, 0.0F, 150.0F);
         capPose.mulPoseMatrix(Y_FLIP_MAT);
         capPose.scale(16.0F, 16.0F, 16.0F);

         MultiBufferSource.BufferSource bufSrc = mc.renderBuffers().bufferSource();
         capturing = true;
         try {
            mc.getItemRenderer().render(
               stack,
               ItemDisplayContext.GUI,
               false,
               capPose,
               bufSrc,
               LightTexture.FULL_BRIGHT,
               OverlayTexture.NO_OVERLAY,
               bakedModel
            );
            bufSrc.endBatch();
         } finally {
            capturing = false;
            mvStack.popPose();
            RenderSystem.applyModelViewMatrix();
            if (flatLight) {
               Lighting.setupFor3DItems();
            }
         }

         // 3. 在 sdfSize (256² 槽位 / 384² ItemZoom) 执行 2-Pass 实时屏幕空间 SDF 丝缕流焰 + 廓内三态灼光
         int sw = tier.sdfSize;
         int qw = tier.wideSize;
         float refScale = sw / 128.0F;
         float outReachPx = 7.4F * refScale;
         float inReachPx = 4.2F * refScale;

         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.disableBlend();

         // Pass 0: 横向 1D SDF 扫描
         tier.sdfH.bindWrite();
         RenderSystem.setShaderTexture(0, tier.iconCapture.getColorTextureId());
         RenderSystem.setShaderTexture(1, tier.iconCapture.getColorTextureId());
         fxShader.safeGetUniform("StTime").set(now);
         fxShader.safeGetUniform("TexelSize").set(1.0F / sw, 1.0F / sw);
         fxShader.safeGetUniform("FxCfg").set(0.0F, state.formProgress, 1.0F, hoverBoost);
         fxShader.safeGetUniform("RimParams").set(outReachPx, inReachPx, refScale, 1.0F);
         EnginePipeline.INSTANCE.drawFullscreen(fxShader, null, null, sw, sw);

         // Pass 1: 纵向 1D SDF 合并 + 紧凑锯齿丝缕流焰 + 廓内三态灼光 + 三态碎晶
         tier.iconRim.bindWrite();
         RenderSystem.setShaderTexture(0, tier.sdfH.texture());
         RenderSystem.setShaderTexture(1, tier.iconCapture.getColorTextureId());
         fxShader.safeGetUniform("FxCfg").set(1.0F, state.formProgress, 1.0F, hoverBoost);
         EnginePipeline.INSTANCE.drawFullscreen(fxShader, null, null, sw, sw);

         // Pass 2: 高能辉光提取 -> bloomTightA
         tier.bloomTightA.bindWrite();
         RenderSystem.setShaderTexture(0, tier.iconCapture.getColorTextureId());
         RenderSystem.setShaderTexture(1, tier.iconRim.texture());
         fxShader.safeGetUniform("FxCfg").set(2.0F, state.formProgress, 1.0F, hoverBoost);
         EnginePipeline.INSTANCE.drawFullscreen(fxShader, null, null, sw, sw);

         // Pass 3a: 贴身紧 Bloom 水平 + 垂直 9 点高斯模糊 (bloomTightA -> B -> A)
         this.runBlurPair(fxShader, tier.bloomTightA, tier.bloomTightB, sw, state.formProgress, hoverBoost);

         // Pass 3b: 克制远距辉光单次水平/垂直 9 点高斯模糊 (bloomTightA -> bloomWideA -> bloomWideB)
         tier.bloomWideA.bindWrite();
         RenderSystem.setShaderTexture(0, tier.bloomTightA.texture());
         RenderSystem.setShaderTexture(1, tier.iconRim.texture());
         fxShader.safeGetUniform("TexelSize").set(1.0F / qw, 1.0F / qw);
         fxShader.safeGetUniform("FxCfg").set(3.0F, state.formProgress, 1.0F, hoverBoost);
         fxShader.safeGetUniform("RimParams").set(1.0F, 0.0F, refScale, 1.0F);
         EnginePipeline.INSTANCE.drawFullscreen(fxShader, null, null, qw, qw);

         tier.bloomWideB.bindWrite();
         RenderSystem.setShaderTexture(0, tier.bloomWideA.texture());
         fxShader.safeGetUniform("RimParams").set(0.0F, 1.0F, refScale, 1.0F);
         EnginePipeline.INSTANCE.drawFullscreen(fxShader, null, null, qw, qw);

         // 4. 恢复原 GUI 帧缓冲、视口、投影与 Scissor，将 36x36 逻辑像素结果预乘贴回屏幕
         GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
         GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedReadFbo);
         GL11.glViewport(SAVED_VIEWPORT[0], SAVED_VIEWPORT[1], SAVED_VIEWPORT[2], SAVED_VIEWPORT[3]);
         if (savedScissor) {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(SAVED_SCISSOR_BOX[0], SAVED_SCISSOR_BOX[1], SAVED_SCISSOR_BOX[2], SAVED_SCISSOR_BOX[3]);
         }
         RenderSystem.setProjectionMatrix(SAVED_PROJ, savedSorting);

         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.enableBlend();
         RenderSystem.blendFuncSeparate(
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
         );

         RenderSystem.setShaderTexture(0, tier.iconCapture.getColorTextureId());
         RenderSystem.setShaderTexture(1, tier.iconRim.texture());
         RenderSystem.setShaderTexture(2, tier.bloomTightA.texture());
         RenderSystem.setShaderTexture(3, tier.bloomWideB.texture());
         blitShader.setSampler("Sampler0", tier.iconCapture.getColorTextureId());
         blitShader.setSampler("Sampler1", tier.iconRim.texture());
         blitShader.setSampler("Sampler2", tier.bloomTightA.texture());
         blitShader.setSampler("Sampler3", tier.bloomWideB.texture());

         BLIT_MV.set(RenderSystem.getModelViewMatrix())
            .mul(guiPose)
            .translate(x + 8.0F, y + 8.0F, 150.0F + guiOffset)
            .scale(CAPTURE_HALF_LOGIC, CAPTURE_HALF_LOGIC, 1.0F);
         if (blitShader.MODEL_VIEW_MATRIX != null) {
            blitShader.MODEL_VIEW_MATRIX.set(BLIT_MV);
         }
         if (blitShader.PROJECTION_MATRIX != null) {
            blitShader.PROJECTION_MATRIX.set(SAVED_PROJ);
         }
         blitShader.safeGetUniform("BlitParams").set(state.formProgress, 1.0F, 0.16F, 0.035F);

         this.unitQuadVbo.bind();
         blitShader.apply();
         try {
            this.unitQuadVbo.draw();
         } finally {
            blitShader.clear();
            VertexBuffer.unbind();
         }
         rendered = true;
      } catch (Throwable throwable) {
         this.fboFailed = true;
         if (!this.loggedFailure) {
            this.loggedFailure = true;
            Annihilationblade.LOGGER.error(
               "[Nightfall Engine] GUI offscreen FBO post-processing failed; falling back until resource reload.",
               throwable
            );
         }
         rendered = false;
      } finally {
         capturing = false;
         GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
         GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedReadFbo);
         GL11.glViewport(SAVED_VIEWPORT[0], SAVED_VIEWPORT[1], SAVED_VIEWPORT[2], SAVED_VIEWPORT[3]);
         if (savedScissor) {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(SAVED_SCISSOR_BOX[0], SAVED_SCISSOR_BOX[1], SAVED_SCISSOR_BOX[2], SAVED_SCISSOR_BOX[3]);
         } else {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
         }
         RenderSystem.setProjectionMatrix(SAVED_PROJ, savedSorting);
         RenderSystem.setShaderTexture(0, savedTex0);
         RenderSystem.setShaderTexture(1, savedTex1);
         RenderSystem.setShaderTexture(2, savedTex2);
         RenderSystem.setShaderTexture(3, savedTex3);
         FxPipeline.syncBlendCache();
         RenderSystem.defaultBlendFunc();
         if (savedBlend) {
            RenderSystem.enableBlend();
         } else {
            RenderSystem.disableBlend();
         }
         if (savedCull) {
            RenderSystem.enableCull();
         } else {
            RenderSystem.disableCull();
         }
         RenderSystem.depthMask(savedDepthMask);
         if (savedDepthTest) {
            RenderSystem.enableDepthTest();
         } else {
            RenderSystem.disableDepthTest();
         }
      }
      if (rendered) {
         NightfallGuiHaloRenderer.renderOverlay(guiGraphics, stack, x, y, guiOffset);
      }
      return rendered;
   }

   private void runBlurPair(ShaderInstance fxShader, FxTarget a, FxTarget b, int size, float formProgress, float hoverBoost) {
      b.bindWrite();
      RenderSystem.setShaderTexture(0, a.texture());
      fxShader.safeGetUniform("TexelSize").set(1.0F / size, 1.0F / size);
      fxShader.safeGetUniform("FxCfg").set(3.0F, formProgress, 1.0F, hoverBoost);
      fxShader.safeGetUniform("RimParams").set(1.0F, 0.0F, 1.0F, 1.0F);
      EnginePipeline.INSTANCE.drawFullscreen(fxShader, null, null, size, size);

      a.bindWrite();
      RenderSystem.setShaderTexture(0, b.texture());
      fxShader.safeGetUniform("RimParams").set(0.0F, 1.0F, 1.0F, 1.0F);
      EnginePipeline.INSTANCE.drawFullscreen(fxShader, null, null, size, size);
   }

   private void ensureUnitQuadVbo() {
      if (this.unitQuadVbo != null) {
         return;
      }
      RenderSystem.assertOnRenderThread();
      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      builder.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX);
      builder.vertex(-1.0, -1.0, 0.0).uv(0.0F, 0.0F).endVertex();
      builder.vertex( 1.0, -1.0, 0.0).uv(1.0F, 0.0F).endVertex();
      builder.vertex( 1.0,  1.0, 0.0).uv(1.0F, 1.0F).endVertex();
      builder.vertex(-1.0, -1.0, 0.0).uv(0.0F, 0.0F).endVertex();
      builder.vertex( 1.0,  1.0, 0.0).uv(1.0F, 1.0F).endVertex();
      builder.vertex(-1.0,  1.0, 0.0).uv(0.0F, 1.0F).endVertex();
      BufferBuilder.RenderedBuffer rb = builder.endOrDiscardIfEmpty();
      if (rb == null) {
         return;
      }
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      vbo.bind();
      vbo.upload(rb);
      VertexBuffer.unbind();
      this.unitQuadVbo = vbo;
   }

   public void destroyGpu() {
      this.slotTier.destroy();
      this.zoomTier.destroy();
      VertexBuffer vbo = this.unitQuadVbo;
      this.unitQuadVbo = null;
      if (vbo != null) {
         if (RenderSystem.isOnRenderThread()) {
            vbo.close();
         } else {
            RenderSystem.recordRenderCall(vbo::close);
         }
      }
   }

   /** 按分辨率档位持久化的离屏捕获与后处理目标池，避免槽位与放大预览同帧切换尺寸。 */
   private static final class TargetTier {
      final int capSize;
      final int sdfSize;
      final int wideSize;
      final FxTarget sdfH = new FxTarget(FxTarget.Format.RGBA16F);
      final FxTarget iconRim = new FxTarget(FxTarget.Format.RGBA16F);
      final FxTarget bloomTightA = new FxTarget(FxTarget.Format.RGBA16F);
      final FxTarget bloomTightB = new FxTarget(FxTarget.Format.RGBA16F);
      final FxTarget bloomWideA = new FxTarget(FxTarget.Format.RGBA16F);
      final FxTarget bloomWideB = new FxTarget(FxTarget.Format.RGBA16F);
      @Nullable TextureTarget iconCapture;

      TargetTier(int capSize, int sdfSize) {
         this.capSize = capSize;
         this.sdfSize = sdfSize;
         this.wideSize = Math.max(16, sdfSize / 2);
      }

      void ensure() {
         if (this.iconCapture == null || this.iconCapture.width != this.capSize || this.iconCapture.height != this.capSize) {
            if (this.iconCapture != null) {
               this.iconCapture.destroyBuffers();
            }
            TextureTarget target = new TextureTarget(this.capSize, this.capSize, true, Minecraft.ON_OSX);
            int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            int prevDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int prevPbo = GlGuard.unbindPixelUnpackBuffer();
            try {
               GlStateManager._bindTexture(target.getColorTextureId());
               GlStateManager._texImage2D(
                  GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F,
                  this.capSize, this.capSize, 0, GL11.GL_RGBA, GL11.GL_FLOAT, null
               );
               GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
               GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
               GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL30.GL_CLAMP_TO_EDGE);
               GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL30.GL_CLAMP_TO_EDGE);
               GlStateManager._bindTexture(prevTex);
               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, target.frameBufferId);
               int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDraw);
               if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                  target.destroyBuffers();
                  throw new IllegalStateException("Incomplete Nightfall GUI capture FBO: 0x" + Integer.toHexString(status));
               }
               this.iconCapture = target;
            } finally {
               GlGuard.restorePixelUnpackBuffer(prevPbo);
            }
         }
         this.sdfH.ensure(this.sdfSize, this.sdfSize);
         this.iconRim.ensure(this.sdfSize, this.sdfSize);
         this.bloomTightA.ensure(this.sdfSize, this.sdfSize);
         this.bloomTightB.ensure(this.sdfSize, this.sdfSize);
         this.bloomWideA.ensure(this.wideSize, this.wideSize);
         this.bloomWideB.ensure(this.wideSize, this.wideSize);
      }

      void destroy() {
         this.sdfH.destroy();
         this.iconRim.destroy();
         this.bloomTightA.destroy();
         this.bloomTightB.destroy();
         this.bloomWideA.destroy();
         this.bloomWideB.destroy();
         TextureTarget cap = this.iconCapture;
         this.iconCapture = null;
         if (cap != null) {
            if (RenderSystem.isOnRenderThread()) {
               cap.destroyBuffers();
            } else {
               RenderSystem.recordRenderCall(cap::destroyBuffers);
            }
         }
      }
   }
}
