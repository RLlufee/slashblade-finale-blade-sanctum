package QWQ.QingYi.annihilationblade.annihilation_blade.render.slash;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationblade.render_engine.EngineEffect;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃三阶段零重建复用 VBO「空间玻璃撕裂」刀光承载器（Step T2.4）。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusSlashTrailFx extends EngineEffect {
   private final TerminusSlashArcMeshBuilder meshBuilder = new TerminusSlashArcMeshBuilder();
   private int lastBuiltFrame = -1;
   private boolean meshBuiltThisFrame;

   public TerminusSlashTrailFx() {
      super(40);
   }

   @Override
   public Vec3 focus() {
      Minecraft mc = Minecraft.getInstance();
      return mc.player != null ? mc.player.position() : Vec3.ZERO;
   }

   @Override
   public double cullDistance() {
      return 180.0;
   }

   @Override
   public void tick(ClientLevel level) {
      if (TerminusSlashTrailManager.INSTANCE.hasActiveArcs()) {
         this.extendLife(16);
      }
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      TerminusSlashTrailManager.INSTANCE.emitSlashParticles(particles);
   }

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      float streak = TerminusSlashTrailManager.INSTANCE.currentMicroStreakStrength();
      if (streak > 0.01F) {
         float lib = TerminusSlashTrailManager.INSTANCE.effectiveLiberation();
         float bp = TerminusSlashTrailManager.INSTANCE.effectiveBlueprint();
         int rgb;
         if (bp > 0.5F) {
            rgb = 0xF5FAFF;
         } else {
            int r = Math.round(0x32 * (1.0F - lib) + 0xF5 * lib);
            int g = Math.round(0xE6 * (1.0F - lib) + 0x3E * lib);
            int b = Math.round(0xFF * (1.0F - lib) + 0xD8 * lib);
            rgb = (r << 16) | (g << 8) | b;
         }
         optics.addAnamorphicStreak(streak, 1.65F, rgb);
      }
   }

   @Override
   public boolean hasCustomGeometry() {
      return TerminusSlashTrailManager.INSTANCE.hasActiveArcs() && TerminusShaders.slashReady();
   }

   @Override
   public boolean hasWarpGeometry() {
      return TerminusSlashTrailManager.INSTANCE.hasActiveArcs() && TerminusShaders.slashReady();
   }

   @Override
   public boolean isVisuallyIdle() {
      return !TerminusSlashTrailManager.INSTANCE.hasActiveArcs();
   }

   @Nullable
   private VertexBuffer ensureFrameVbo(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (this.lastBuiltFrame != ctx.frameCounter()) {
         this.lastBuiltFrame = ctx.frameCounter();
         this.meshBuiltThisFrame = TerminusSlashTrailManager.INSTANCE.buildFrameMesh(frame, this.meshBuilder);
      }
      return this.meshBuiltThisFrame ? this.meshBuilder.uploadedVbo() : null;
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return this.drawStage(frame, ctx, TerminusShaders.slashArcBody, 0.0F, true);
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return this.drawStage(frame, ctx, TerminusShaders.slashArc, 1.0F, false);
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return this.drawStage(frame, ctx, TerminusShaders.slashArc, 2.0F, false);
   }

   private boolean drawStage(
      FxFrame frame, EnginePipeline.RenderContext ctx, @Nullable ShaderInstance shader, float stageMode, boolean premulBody
   ) {
      if (shader == null) {
         return false;
      }
      VertexBuffer vbo = this.ensureFrameVbo(frame, ctx);
      if (vbo == null) {
         return false;
      }

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      if (premulBody) {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      } else {
         RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      }

      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.blueNoiseTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("ArcParams").set(stageMode, 1.08F, 1.0F, ctx.noise3dTex() > 0 ? 1.0F : 0.0F);
      shader.safeGetUniform("PhaseState").set(
         TerminusSlashTrailManager.INSTANCE.effectiveLiberation(),
         TerminusSlashTrailManager.INSTANCE.effectiveBlueprint(),
         TerminusPhaseState.swingMomentum(),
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
         VertexBuffer.unbind();
      }
      return true;
   }

   @Override
   public void onRemoved() {
      this.meshBuilder.destroy();
   }
}
