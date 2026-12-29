package QWQ.QingYi.annihilationblade.nightfall_dragon.render.gui;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallConfigSnapshot;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeStateTracker;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeTextures;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render_engine.capture.ProceduralAssets;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL33;

/**
 * 魔龙夜陨快捷栏与背包 GUI 双龙圣环底层渲染器。
 * <p>
 * <ul>
 *   <li>仅在 {@code HEAD} Underlay（{@code z = 148 + guiOffset}）绘制 {@code 28x28} 逻辑像素的旋转双龙圣环、
 *       8 龙珠微芒与外溢星炎冠，不绘 Overlay 从而不遮挡拔刀剑 3D {@code durability.obj} 耐久条；</li>
 *   <li>按每个 {@link ItemStack} 独立采样三态进度，多形态魔龙刀同屏并排时互不串色；</li>
 *   <li>复用 4 顶点静态单位四边形 VBO，不改动 {@code GL_SCISSOR_TEST}，完整兼容 JEI、快捷栏与滚动容器。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallGuiHaloRenderer {
   private static final float HALO_HALF_SIZE = 13.0F;
   private static final Matrix4f MV_SCRATCH = new Matrix4f();
   @Nullable private static VertexBuffer unitQuadVbo;

   private NightfallGuiHaloRenderer() {
   }

   public static boolean shouldRender() {
      EngineConfigSnapshot engineCfg = EngineConfigSnapshot.current();
      NightfallConfigSnapshot nfCfg = NightfallConfigSnapshot.current();
      return engineCfg.rendererEnabled()
         && engineCfg.guiRelicHaloEnabled()
         && nfCfg.rendererEnabled()
         && NightfallShaders.guiHaloReady();
   }

   /** 在刀体绘制之前刷出前序槽位并绘制双龙圣环底层。 */
   public static void renderUnderlay(GuiGraphics guiGraphics, ItemStack stack, int x, int y, int guiOffset) {
      if (!shouldRender() || stack == null || stack.isEmpty()) {
         return;
      }
      ShaderInstance shader = NightfallShaders.guiHalo;
      if (shader == null) {
         return;
      }
      guiGraphics.flush();
      ensureUnitQuadVbo();
      if (unitQuadVbo == null) {
         return;
      }

      NightfallBladeStateTracker.RenderState state = NightfallBladeStateTracker.INSTANCE.sampleGuiStatic(stack);
      int maskTex = NightfallBladeTextures.INSTANCE.guiHaloMaskTexId();
      boolean hasNoise = ProceduralAssets.INSTANCE.ensureUploaded() && ProceduralAssets.INSTANCE.noise3dTexture() > 0;

      boolean prevDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
      boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
      boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
      boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
      int savedTex0 = RenderSystem.getShaderTexture(0);
      int savedNoiseTex = 0;
      int savedNoiseSampler = 0;
      boolean boundNoise = false;

      try {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.enableBlend();
         RenderSystem.blendFuncSeparate(
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
         );

         if (maskTex > 0) {
            RenderSystem.setShaderTexture(0, maskTex);
            shader.setSampler("Sampler0", maskTex);
         }

         if (hasNoise) {
            int noiseTex = ProceduralAssets.INSTANCE.noise3dTexture();
            int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0 + GlGuard.NOISE3D_UNIT);
            savedNoiseTex = GL11.glGetInteger(GL12.GL_TEXTURE_BINDING_3D);
            if (GlGuard.supportsSamplerObjects()) {
               savedNoiseSampler = GL33.glGetIntegeri(GL33.GL_SAMPLER_BINDING, GlGuard.NOISE3D_UNIT);
               if (savedNoiseSampler != 0) {
                  GL33.glBindSampler(GlGuard.NOISE3D_UNIT, 0);
               }
            }
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, noiseTex);
            GlGuard.syncActiveTexture(prevActive);
            boundNoise = true;
         }

         MV_SCRATCH.set(RenderSystem.getModelViewMatrix())
            .mul(guiGraphics.pose().last().pose())
            .translate(x + 8.0F, y + 8.0F, 148.0F + guiOffset)
            .scale(HALO_HALF_SIZE, HALO_HALF_SIZE, 1.0F);

         if (shader.MODEL_VIEW_MATRIX != null) {
            shader.MODEL_VIEW_MATRIX.set(MV_SCRATCH);
         }
         if (shader.PROJECTION_MATRIX != null) {
            shader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
         }
         shader.safeGetUniform("StTime").set(EngineClock.renderTimeSeconds());
         shader.safeGetUniform("HaloParams").set(
            state.formProgress,
            1.0F,
            maskTex > 0 ? 1.0F : 0.0F,
            boundNoise ? 1.0F : 0.0F
         );

         unitQuadVbo.bind();
         shader.apply();
         try {
            unitQuadVbo.draw();
         } finally {
            shader.clear();
            VertexBuffer.unbind();
         }
      } finally {
         if (boundNoise) {
            int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0 + GlGuard.NOISE3D_UNIT);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, savedNoiseTex);
            if (GlGuard.supportsSamplerObjects() && savedNoiseSampler != 0) {
               GL33.glBindSampler(GlGuard.NOISE3D_UNIT, savedNoiseSampler);
            }
            GlGuard.syncActiveTexture(prevActive);
         }
         RenderSystem.setShaderTexture(0, savedTex0);
         FxPipeline.syncBlendCache();
         RenderSystem.defaultBlendFunc();
         if (prevBlend) {
            RenderSystem.enableBlend();
         } else {
            RenderSystem.disableBlend();
         }
         if (prevCull) {
            RenderSystem.enableCull();
         } else {
            RenderSystem.disableCull();
         }
         RenderSystem.depthMask(prevDepthMask);
         if (prevDepthTest) {
            RenderSystem.enableDepthTest();
         } else {
            RenderSystem.disableDepthTest();
         }
      }
   }

   public static void destroyGpu() {
      VertexBuffer vbo = unitQuadVbo;
      unitQuadVbo = null;
      if (vbo == null) {
         return;
      }
      if (RenderSystem.isOnRenderThread()) {
         vbo.close();
      } else {
         RenderSystem.recordRenderCall(vbo::close);
      }
   }

   private static void ensureUnitQuadVbo() {
      if (unitQuadVbo != null) {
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
      unitQuadVbo = vbo;
   }
}
