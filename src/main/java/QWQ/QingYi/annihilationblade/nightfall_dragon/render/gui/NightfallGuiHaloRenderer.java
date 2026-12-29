package QWQ.QingYi.annihilationblade.nightfall_dragon.render.gui;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallConfigSnapshot;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeStateTracker;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeTextures;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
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

/**
 * 魔龙夜陨快捷栏与背包 GUI 不规则古龙棘冠圣物光环双层渲染器。
 * <p>
 * <ul>
 *   <li>Underlay（{@code z = 148 + guiOffset}，半宽 {@code 15.4} 逻辑像素，预乘混合）：绘制 7 芒弯曲不规则龙角棘冠、
 *       三态逆旋古金副棘、破界裂空射线与破碎龙纹残弧，突破圆形与正菱形边界以区分同模组另两把武器；</li>
 *   <li>Overlay（{@code z = 195 + guiOffset}，半宽 {@code 12.5} 逻辑像素，真加法混合）：位于堆叠数字与原版耐久条
 *       {@code z = 200} 之下，在护手龙晶、刀尖与柄首叠加呼吸 8/4 芒星辉及沿刀斜向双轨锋光；</li>
 *   <li>按每个 {@link ItemStack} 独立采样三态进度，复用 4 顶点静态单位四边形 VBO，不改动 {@code GL_SCISSOR_TEST}。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallGuiHaloRenderer {
   private static final float UNDERLAY_HALF_SIZE = 15.4F;
   private static final float OVERLAY_HALF_SIZE = 12.5F;
   private static final Matrix4f MV_SCRATCH = new Matrix4f();
   @Nullable private static VertexBuffer unitQuadVbo;

   private NightfallGuiHaloRenderer() {
   }

   public static boolean shouldRenderUnderlay() {
      EngineConfigSnapshot engineCfg = EngineConfigSnapshot.current();
      NightfallConfigSnapshot nfCfg = NightfallConfigSnapshot.current();
      return engineCfg.rendererEnabled()
         && engineCfg.guiRelicHaloEnabled()
         && nfCfg.rendererEnabled()
         && NightfallShaders.guiHaloReady();
   }

   public static boolean shouldRenderOverlay() {
      EngineConfigSnapshot engineCfg = EngineConfigSnapshot.current();
      NightfallConfigSnapshot nfCfg = NightfallConfigSnapshot.current();
      return engineCfg.rendererEnabled()
         && engineCfg.guiRelicHaloEnabled()
         && nfCfg.rendererEnabled()
         && NightfallShaders.guiHaloOverlayReady();
   }

   /** 在刀体与离屏流焰绘制前刷出前序槽位并绘制不规则古龙棘冠背衬层。 */
   public static void renderUnderlay(GuiGraphics guiGraphics, ItemStack stack, int x, int y, int guiOffset) {
      if (!shouldRenderUnderlay() || stack == null || stack.isEmpty()) {
         return;
      }
      guiGraphics.flush();
      drawHaloQuad(guiGraphics, NightfallShaders.guiHalo, stack, x, y, 148.0F + guiOffset, UNDERLAY_HALF_SIZE, false);
   }

   /** 在刀体与离屏流焰绘制完毕后叠加 8/4 芒龙晶星辉与斜向双轨锋光（位于 z=200 文本之下）。 */
   public static void renderOverlay(GuiGraphics guiGraphics, ItemStack stack, int x, int y, int guiOffset) {
      if (!shouldRenderOverlay() || stack == null || stack.isEmpty()) {
         return;
      }
      guiGraphics.flush();
      drawHaloQuad(guiGraphics, NightfallShaders.guiHaloOverlay, stack, x, y, 195.0F + guiOffset, OVERLAY_HALF_SIZE, true);
   }

   private static void drawHaloQuad(
      GuiGraphics guiGraphics,
      @Nullable ShaderInstance shader,
      ItemStack stack,
      int x,
      int y,
      float z,
      float halfSize,
      boolean overlay
   ) {
      if (shader == null) {
         return;
      }
      ensureUnitQuadVbo();
      if (unitQuadVbo == null) {
         return;
      }

      NightfallBladeStateTracker.RenderState state = NightfallBladeStateTracker.INSTANCE.sampleGuiStatic(stack);
      int maskTex = overlay ? 0 : NightfallBladeTextures.INSTANCE.guiHaloMaskTexId();

      boolean prevDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
      boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
      boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
      boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);
      int savedTex0 = RenderSystem.getShaderTexture(0);

      try {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.enableBlend();
         if (overlay) {
            RenderSystem.blendFuncSeparate(
               GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
               GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE
            );
         } else {
            RenderSystem.blendFuncSeparate(
               GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
               GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
            );
         }

         if (maskTex > 0) {
            RenderSystem.setShaderTexture(0, maskTex);
            shader.setSampler("Sampler0", maskTex);
         }

         MV_SCRATCH.set(RenderSystem.getModelViewMatrix())
            .mul(guiGraphics.pose().last().pose())
            .translate(x + 8.0F, y + 8.0F, z)
            .scale(halfSize, halfSize, 1.0F);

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
            overlay ? 1.0F : 0.0F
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
