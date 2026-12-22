package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.blade;

import QWQ.QingYi.annihilationbladeex.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.ImmediatelyFastCompat;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * 圣物级 GUI 星海光环 & 4/8 芒钻石星辉渲染器。
 * <p>
 * <ul>
 *   <li>Underlay（{@code z = 148 + guiOffset}，{@code 24×24} 羽化圆形极夜星海 Halo + 双反向微游标天文环）；</li>
 *   <li>Overlay（{@code z = 195 + guiOffset}，{@code 18×18} 呼吸 4/8 芒钻石主星 + 对角棱镜扫光，严格位于堆叠数量/耐久条 {@code z=200} 之下）；</li>
 *   <li>使用 4 顶点静态单位四边形 VBO 零 GC 复用，绝不修改 {@code GL_SCISSOR_TEST}，稳定兼容 JEI/滚动背包/快捷栏与任意容器缩放。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisGuiHaloRenderer {
   private static final Matrix4f MV_SCRATCH = new Matrix4f();
   private static VertexBuffer unitQuadVbo;

   private StellarisGuiHaloRenderer() {
   }

   public static boolean shouldRender() {
      EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
      return cfg.rendererEnabled() && cfg.guiRelicHaloEnabled() && EngineShaders.guiHaloReady();
   }

   /** 在刀体绘制之前刷出前序槽位并绘制 24×24 圣物级羽化星海背衬。 */
   public static void renderUnderlay(GuiGraphics guiGraphics, int x, int y, int guiOffset) {
      if (!shouldRender()) {
         return;
      }
      guiGraphics.flush();
      ImmediatelyFastCompat.flushHudBatchingIfActive();
      drawQuad(guiGraphics, EngineShaders.guiHalo, x + 8.0F, y + 8.0F, 148.0F + guiOffset, 12.0F, false);
   }

   /** 在刀体绘制完毕后于刀面之上叠加 18×18 4/8 芒钻石星辉与对角扫光（严格低于 200z 文本/耐久条）。 */
   public static void renderOverlay(GuiGraphics guiGraphics, int x, int y, int guiOffset) {
      if (!shouldRender()) {
         return;
      }
      guiGraphics.flush();
      ImmediatelyFastCompat.flushHudBatchingIfActive();
      drawQuad(guiGraphics, EngineShaders.guiHaloOverlay, x + 8.0F, y + 8.0F, 195.0F + guiOffset, 9.0F, true);
   }

   private static void drawQuad(
      GuiGraphics guiGraphics,
      ShaderInstance shader,
      float centerX,
      float centerY,
      float z,
      float halfSize,
      boolean overlay
   ) {
      if (shader == null) {
         return;
      }
      ensureUnitQuadVbo();

      boolean prevDepthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
      boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
      boolean prevCull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
      boolean prevBlend = GL11.glIsEnabled(GL11.GL_BLEND);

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

         MV_SCRATCH.set(RenderSystem.getModelViewMatrix())
            .mul(guiGraphics.pose().last().pose())
            .translate(centerX, centerY, z)
            .scale(halfSize, halfSize, 1.0F);

         if (shader.MODEL_VIEW_MATRIX != null) {
            shader.MODEL_VIEW_MATRIX.set(MV_SCRATCH);
         }
         if (shader.PROJECTION_MATRIX != null) {
            shader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
         }
         shader.safeGetUniform("StTime").set(EngineClock.renderTimeSeconds());
         shader.safeGetUniform("HaloParams").set(
            overlay ? 1.0F : 0.0F,
            StellarisPhaseState.bladePhase(),
            StellarisPhaseState.relicPulseEnergy(),
            1.0F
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

   private static void ensureUnitQuadVbo() {
      if (unitQuadVbo != null) {
         return;
      }
      RenderSystem.assertOnRenderThread();
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      BufferBuilder builder = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX);
      builder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, 0.0F);
      builder.addVertex( 1.0F, -1.0F, 0.0F).setUv(1.0F, 0.0F);
      builder.addVertex( 1.0F,  1.0F, 0.0F).setUv(1.0F, 1.0F);
      builder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, 0.0F);
      builder.addVertex( 1.0F,  1.0F, 0.0F).setUv(1.0F, 1.0F);
      builder.addVertex(-1.0F,  1.0F, 0.0F).setUv(0.0F, 1.0F);
      vbo.bind();
      vbo.upload(builder.buildOrThrow());
      VertexBuffer.unbind();
      unitQuadVbo = vbo;
   }

   public static void destroy() {
      if (unitQuadVbo != null && RenderSystem.isOnRenderThread()) {
         unitQuadVbo.close();
         unitQuadVbo = null;
      }
   }
}
