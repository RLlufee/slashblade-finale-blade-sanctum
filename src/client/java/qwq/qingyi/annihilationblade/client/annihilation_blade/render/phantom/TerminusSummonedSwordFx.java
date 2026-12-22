package qwq.qingyi.annihilationblade.client.annihilation_blade.render.phantom;

import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;

import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
import qwq.qingyi.annihilationblade.render_engine.EngineEffect;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.particles.GpuParticles;
import qwq.qingyi.annihilationblade.render_engine.particles.RibbonParticles;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃 3D 黑曜紫晶反曲幻影刃特效承载器（共享 D24 硬件深度自遮挡 + 空间裂痕拖尾丝带）。
 */
public final class TerminusSummonedSwordFx extends EngineEffect {
   private final TerminusPhantomBladeMeshBuilder meshBuilder = new TerminusPhantomBladeMeshBuilder();
   private int lastBuiltFrame = -1;
   private boolean meshBuiltThisFrame;

   public TerminusSummonedSwordFx() {
      super(40);
   }

   @Override
   public Vec3 focus() {
      Minecraft mc = Minecraft.getInstance();
      return mc.player != null ? mc.player.position() : Vec3.ZERO;
   }

   @Override
   public double cullDistance() {
      return 160.0;
   }

   @Override
   public void tick(ClientLevel level) {
      if (TerminusSummonedSwordManager.INSTANCE.hasActiveSwords()) {
         this.extendLife(16);
      }
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      TerminusSummonedSwordManager.INSTANCE.emitSwordParticles(particles);
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      if (TerminusSummonedSwordManager.INSTANCE.hasActiveSwords()) {
         TerminusSummonedSwordManager.INSTANCE.submitSwordRibbons(frame, ribbons);
      }
   }

   @Override
   public boolean hasCustomGeometry() {
      return TerminusSummonedSwordManager.INSTANCE.hasActiveSwords() && TerminusShaders.phantomBladeReady();
   }

   @Override
   public boolean isVisuallyIdle() {
      return !TerminusSummonedSwordManager.INSTANCE.hasActiveSwords();
   }

   @Nullable
   private EngineVertexBuffer ensureFrameVbo(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (this.lastBuiltFrame != ctx.frameCounter()) {
         this.lastBuiltFrame = ctx.frameCounter();
         this.meshBuiltThisFrame = TerminusSummonedSwordManager.INSTANCE.buildFrameMesh(frame, this.meshBuilder);
      }
      return this.meshBuiltThisFrame ? this.meshBuilder.uploadedVbo() : null;
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      EngineShaderProgram shader = TerminusShaders.phantomBladeBody;
      if (shader == null) {
         return false;
      }
      EngineVertexBuffer vbo = this.ensureFrameVbo(frame, ctx);
      if (vbo == null) {
         return false;
      }

      if (ctx.hasGeoDepth()) {
         EngineGlState.enableDepthTest();
         EngineGlState.depthFunc(GL11.GL_LEQUAL);
         EngineGlState.depthMask(true);
      } else {
         EngineGlState.disableDepthTest();
         EngineGlState.depthMask(false);
      }
      EngineGlState.disableCull();
      EngineGlState.enableBlend();
      EngineGlState.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);

      try {
         drawPass(shader, vbo, frame, ctx, false);
         return true;
      } finally {
         EngineGlState.depthMask(false);
         EngineGlState.disableDepthTest();
         EngineGlState.disableCull();
      }
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      EngineShaderProgram shader = TerminusShaders.phantomBladeHdr;
      if (shader == null) {
         return false;
      }
      EngineVertexBuffer vbo = this.ensureFrameVbo(frame, ctx);
      if (vbo == null) {
         return false;
      }

      if (ctx.hasGeoDepth()) {
         EngineGlState.enableDepthTest();
         EngineGlState.depthFunc(GL11.GL_LEQUAL);
      } else {
         EngineGlState.disableDepthTest();
      }
      EngineGlState.depthMask(false);
      EngineGlState.disableCull();
      EngineGlState.enableBlend();
      EngineGlState.blendFunc(GL11.GL_ONE, GL11.GL_ONE);

      try {
         drawPass(shader, vbo, frame, ctx, true);
         return true;
      } finally {
         EngineGlState.disableDepthTest();
         EngineGlState.disableCull();
      }
   }

   private static void drawPass(
      EngineShaderProgram shader, EngineVertexBuffer vbo, FxFrame frame, EnginePipeline.RenderContext ctx, boolean hdrPass
   ) {
      shader.setSampler("Sampler0", ctx.depthTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("SwordParams").set(
         hdrPass ? 1.0F : 0.0F,
         hdrPass ? 0.00018F : 0.0F,
         1.08F,
         ctx.noise3dTex() > 0 ? 1.0F : 0.0F
      );
      shader.safeGetUniform("PhaseState").set(
         TerminusSummonedSwordManager.INSTANCE.effectiveLiberation(),
         TerminusSummonedSwordManager.INSTANCE.effectiveBlueprint(),
         0.0F,
         0.0F
      );

      vbo.bind();
      shader.apply();
      try {
         if (ctx.noise3dTex() > 0) {
            EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         }
         vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         EngineVertexBuffer.unbind();
      }
   }

   @Override
   public void onRemoved() {
      this.meshBuilder.destroy();
   }
}
