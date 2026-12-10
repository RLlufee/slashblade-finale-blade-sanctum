package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL13;

/**
 * 三阶段零重建复用网格刀光特效承载器（Step 3.5）：
 * <ul>
 *   <li>Stage 0（{@link #renderCustomBody} → {@code st_warp_arc_body}）：单次构网上传共享 VBO，向 {@code body} 撕开深邃漆黑深空宇宙断层，白昼/雪地下依然对比爆棚；</li>
 *   <li>Stage 1（{@link #renderCustomHdr} → {@code st_warp_arc}）：<b>直接复用同一 VBO</b>，向 {@code hdrGeo} 绘制 3D 无极点星海切片、炽白双脊锋刃与 64 格天文刻度；</li>
 *   <li>Stage 2（{@link #renderWarpMask} → {@code st_warp_arc}）：<b>第三次复用同一 VBO</b>，向 {@code warpMask} 写入 2×2 雅可比双极激波与加权真实刀光距离；</li>
 *   <li>同步驱动刃锋 TBO 速度流线星尘抛洒与大力斩击瞬时微变形水平星芒。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisSlashTrailFx extends StellarisEffect {
   private final StellarisArcMeshBuilder meshBuilder = new StellarisArcMeshBuilder();
   private boolean meshBuiltThisFrame;
   private int lastBuiltFrame = -1;

   public StellarisSlashTrailFx() {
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
      if (StellarisSlashTrailManager.INSTANCE.hasActiveArcs()) {
         this.extendLife(16);
      }
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      StellarisSlashTrailManager.INSTANCE.emitSlashParticles(particles);
   }

   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      float microStreak = StellarisSlashTrailManager.INSTANCE.currentMicroStreakStrength();
      if (microStreak > 0.01F) {
         float phase = StellarisPhaseState.bladePhase();
         int r = Math.round(0x5C * (1.0F - phase) + 0xE8 * phase);
         int g = Math.round(0xEE * (1.0F - phase) + 0x5C * phase);
         int b = 0xFF;
         optics.addAnamorphicStreak(microStreak, 1.55F, (r << 16) | (g << 8) | b);
      }
   }

   @Override
   public boolean hasCustomGeometry() {
      return StellarisSlashTrailManager.INSTANCE.hasActiveArcs() && StellarisShaders.warpReady();
   }

   @Override
   public boolean hasWarpGeometry() {
      return StellarisSlashTrailManager.INSTANCE.hasActiveArcs() && StellarisShaders.warpReady();
   }

   @Override
   public boolean isVisuallyIdle() {
      return !StellarisSlashTrailManager.INSTANCE.hasActiveArcs();
   }

   private VertexBuffer ensureFrameVbo(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (this.lastBuiltFrame != ctx.frameCounter()) {
         this.lastBuiltFrame = ctx.frameCounter();
         this.meshBuiltThisFrame = StellarisSlashTrailManager.INSTANCE.buildFrameMesh(frame, this.meshBuilder);
      }
      return this.meshBuiltThisFrame ? this.meshBuilder.uploadedVbo() : null;
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      return this.drawArcStage(frame, ctx, StellarisShaders.warpArcBody, 0.0F, true);
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      return this.drawArcStage(frame, ctx, StellarisShaders.warpArc, 1.0F, false);
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      return this.drawArcStage(frame, ctx, StellarisShaders.warpArc, 2.0F, false);
   }

   private boolean drawArcStage(FxFrame frame, StellarisPipeline.RenderContext ctx, ShaderInstance shader, float stageMode, boolean premulBody) {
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
      shader.setSampler("Sampler1", ctx.blackbodyTex());
      shader.setSampler("Sampler2", ctx.blueNoiseTex());
      shader.setSampler("Sampler3", ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("ArcParams").set(stageMode, 1.08F, 1.00F, 0.65F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);

      vbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
      return true;
   }

   public int lastUploadedVertices() {
      return this.meshBuilder.uploadedVertexCount();
   }

   @Override
   public void onRemoved() {
      this.meshBuilder.destroy();
   }
}
