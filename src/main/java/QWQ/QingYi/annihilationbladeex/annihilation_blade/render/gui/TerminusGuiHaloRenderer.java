package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.gui;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationbladeex.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.ImmediatelyFastCompat;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/**
 * 湮灭之刃圣物级 45° 菱形破碎星核 GUI 光环渲染器。
 * <p>
 * <ul>
 *   <li>Underlay（{@code z = 148 + guiOffset}，{@code 24×24} 羽化深渊冷靛底衬 + 双反向微旋 45° 菱形/八角空间折线框）；</li>
 *   <li>Overlay（{@code z = 195 + guiOffset}，{@code 18×18} 斜向冰青/恒星白刀锋扫光与四角微芒，严格低于 200z 数量与耐久条）；</li>
 *   <li>静态 4 顶点单位四边形 VBO 零 GC 复用，绝不修改 {@code GL_SCISSOR_TEST}，完整兼容 JEI/背包/快捷栏。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusGuiHaloRenderer {
   private static final Matrix4f MV_SCRATCH = new Matrix4f();
   @Nullable private static VertexBuffer unitQuadVbo;

   private TerminusGuiHaloRenderer() {
   }

   public static boolean shouldRender() {
      return EngineConfigSnapshot.current().rendererEnabled()
         && TerminusConfigSnapshot.current().guiRelicHaloEnabled()
         && TerminusShaders.guiHaloReady();
   }

   public static void renderUnderlay(GuiGraphics guiGraphics, int x, int y, int guiOffset) {
      if (!shouldRender()) {
         return;
      }
      guiGraphics.flush();
      ImmediatelyFastCompat.flushHudBatchingIfActive();
      drawQuad(guiGraphics, TerminusShaders.guiHalo, x + 8.0F, y + 8.0F, 148.0F + guiOffset, 12.0F, false);
   }

   public static void renderOverlay(GuiGraphics guiGraphics, int x, int y, int guiOffset) {
      if (!shouldRender()) {
         return;
      }
      guiGraphics.flush();
      ImmediatelyFastCompat.flushHudBatchingIfActive();
      drawQuad(guiGraphics, TerminusShaders.guiHaloOverlay, x + 8.0F, y + 8.0F, 195.0F + guiOffset, 9.0F, true);
   }

   private static void drawQuad(
      GuiGraphics guiGraphics, ShaderInstance shader, float centerX, float centerY, float z, float halfSize, boolean overlay
   ) {
      if (shader == null) {
         return;
      }
      ensureUnitQuadVbo();
      if (unitQuadVbo == null) {
         return;
      }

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
            TerminusPhaseState.liberationPhase(),
            TerminusPhaseState.relicPulseEnergy(),
            TerminusPhaseState.blueprintPhase()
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
      BufferBuilder builder = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX);
      builder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, 0.0F);
      builder.addVertex(1.0F, -1.0F, 0.0F).setUv(1.0F, 0.0F);
      builder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, 1.0F);
      builder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, 0.0F);
      builder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, 1.0F);
      builder.addVertex(-1.0F, 1.0F, 0.0F).setUv(0.0F, 1.0F);
      MeshData rb = builder.build();
      if (rb == null) {
         return;
      }
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      try {
         vbo.bind();
         vbo.upload(rb);
      } finally {
         VertexBuffer.unbind();
      }
      unitQuadVbo = vbo;
   }

   public static void destroy() {
      if (unitQuadVbo == null) {
         return;
      }
      VertexBuffer toClose = unitQuadVbo;
      unitQuadVbo = null;
      if (RenderSystem.isOnRenderThread()) {
         toClose.close();
      } else {
         RenderSystem.recordRenderCall(toClose::close);
      }
   }
}
