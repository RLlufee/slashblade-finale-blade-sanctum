package QWQ.QingYi.annihilationblade.stellaris.fx.string_cut;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLCapabilities;

import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisLightningRenderer;
/**
 * SE 2「宇宙弦切 2.0」无破坏延迟 3D 视差星海地裂斩痕 × Stage 1b 明暗焦散渲染器（Step 9.5）。
 * <p>
 * 复用全局共享静态 36 顶点单位立方体 VBO（零每帧构网分配），以 {@code GL_FRONT + GL_DEPTH_CLAMP} 穿行安全有向包围盒
 * 沿大地、斜坡与墙面撕开长达 10~24m 的 3D 视差星海深沟，并在余韵阶段自两端向中心拉链式缝合。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisStringScarRenderer {
   /** 单条无破坏 3D 视差星海地裂斩痕描述符。 */
   public record ScarDesc(
      Vec3 centerWorld,
      Vec3 axisAlong,
      Vec3 axisRight,
      Vec3 axisUp,
      float halfLength,
      float scarHalfWidth,
      float outerCausticWidth,
      float topLift,
      float botDepth,
      float pitDepth,
      float openScale,
      float sutureProg,
      float alpha,
      float seed01
   ) {
   }

   private StellarisStringScarRenderer() {
   }

   /** Stage 1b MODULATE 硬件单 Pass 明暗同混斩痕暗蚀与引力焦散（零自采样 sceneA）。 */
   public static boolean renderModulate(FxFrame frame, StellarisPipeline.RenderContext ctx, ScarDesc desc) {
      if (desc == null || desc.alpha() <= 0.004F || desc.openScale() <= 0.004F) {
         return false;
      }
      ShaderInstance shader = StellarisShaders.stringModulate;
      VertexBuffer vbo = StellarisLightningRenderer.ensureUnitCubeVbo();
      if (shader == null || vbo == null) {
         return false;
      }

      Vector3f centerRel = frame.rel(desc.centerWorld());
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableCull();
      GL11.glCullFace(GL11.GL_FRONT);
      GLCapabilities caps = GL.getCapabilities();
      boolean depthClamp = caps.OpenGL32 || caps.GL_ARB_depth_clamp;
      if (depthClamp) {
         GL11.glEnable(GL32.GL_DEPTH_CLAMP);
      }
      RenderSystem.enableBlend();
      GL14.glBlendFuncSeparate(GL11.GL_DST_COLOR, GL11.GL_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
      FxPipeline.syncBlendCache();

      RenderSystem.setShaderTexture(0, ctx.depthTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      bindCommonUniforms(shader, frame, ctx, centerRel, desc, false, true);

      vbo.bind();
      shader.apply();
      try {
         // shader.apply() 可能还原混合态，强制锁定单 Pass 明暗同混方程
         GL14.glBlendFuncSeparate(GL11.GL_DST_COLOR, GL11.GL_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         if (depthClamp) {
            GL11.glDisable(GL32.GL_DEPTH_CLAMP);
         }
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
      }
      return true;
   }

   /** Stage 2a 双通道无破坏 3D 视差星海地裂斩痕（{@code bodyPass = true} 挖极夜暗底，{@code false} 绘 8 步星海沟壁与拉链熔边）。 */
   public static boolean renderScar(FxFrame frame, StellarisPipeline.RenderContext ctx, ScarDesc desc, boolean bodyPass) {
      if (desc == null || desc.alpha() <= 0.004F || desc.openScale() <= 0.004F) {
         return false;
      }
      ShaderInstance shader = bodyPass ? StellarisShaders.stringScarBody : StellarisShaders.stringScarHdr;
      VertexBuffer vbo = StellarisLightningRenderer.ensureUnitCubeVbo();
      if (shader == null || vbo == null) {
         return false;
      }

      Vector3f centerRel = frame.rel(desc.centerWorld());
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableCull();
      GL11.glCullFace(GL11.GL_FRONT);
      GLCapabilities caps = GL.getCapabilities();
      boolean depthClamp = caps.OpenGL32 || caps.GL_ARB_depth_clamp;
      if (depthClamp) {
         GL11.glEnable(GL32.GL_DEPTH_CLAMP);
      }
      RenderSystem.enableBlend();
      if (bodyPass) {
         RenderSystem.blendFuncSeparate(
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
         );
      } else {
         RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
      }
      FxPipeline.syncBlendCache();

      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
      RenderSystem.setShaderTexture(2, ctx.blackbodyTex());
      RenderSystem.setShaderTexture(3, ctx.blueNoiseTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
      shader.setSampler("Sampler2", ctx.blackbodyTex());
      shader.setSampler("Sampler3", ctx.blueNoiseTex());
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      bindCommonUniforms(shader, frame, ctx, centerRel, desc, !bodyPass, false);

      vbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         if (depthClamp) {
            GL11.glDisable(GL32.GL_DEPTH_CLAMP);
         }
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
      }
      return true;
   }

   private static void bindCommonUniforms(
      ShaderInstance shader,
      FxFrame frame,
      StellarisPipeline.RenderContext ctx,
      Vector3f centerRel,
      ScarDesc desc,
      boolean hdrPass,
      boolean modulatePass
   ) {
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("InvView").set(frame.inverseView);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      float camFx = (float)(frame.camera.x - Math.floor(frame.camera.x / 64.0) * 64.0);
      float camFy = (float)(frame.camera.y - Math.floor(frame.camera.y / 64.0) * 64.0);
      float camFz = (float)(frame.camera.z - Math.floor(frame.camera.z / 64.0) * 64.0);
      shader.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(ctx.frameCounter() & 4095));

      shader.safeGetUniform("ScarCenterLen").set(centerRel.x, centerRel.y, centerRel.z, desc.halfLength());
      shader.safeGetUniform("ScarAxisAlong").set(
         (float)desc.axisAlong().x, (float)desc.axisAlong().y, (float)desc.axisAlong().z,
         modulatePass ? desc.outerCausticWidth() : Math.max(desc.scarHalfWidth() * 2.2F + 0.45F, 1.25F)
      );
      shader.safeGetUniform("ScarAxisRight").set(
         (float)desc.axisRight().x, (float)desc.axisRight().y, (float)desc.axisRight().z, desc.topLift()
      );
      shader.safeGetUniform("ScarAxisUp").set(
         (float)desc.axisUp().x, (float)desc.axisUp().y, (float)desc.axisUp().z, desc.botDepth()
      );
      shader.safeGetUniform("ScarState").set(
         hdrPass ? 1.0F : 0.0F, desc.openScale(), desc.sutureProg(), desc.alpha()
      );
      shader.safeGetUniform("ScarStyle").set(
         desc.scarHalfWidth(),
         modulatePass ? 1.0F : desc.pitDepth(),
         desc.seed01(),
         StellarisPhaseState.bladePhase()
      );
   }
}
