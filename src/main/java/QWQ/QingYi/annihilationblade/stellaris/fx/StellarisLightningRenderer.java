package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLCapabilities;

/**
 * 星穹引擎可复用 {@code octLod} 亚像素能量守恒 3D 体积分形闪电渲染器（Step 5.3 · 供 SE 3 与 Step 7 SA A4 直接复用）。
 * <p>
 * <ul>
 *   <li>持有全局唯一静态 36 顶点单位立方体 VBO（严格外法线 CCW），零每帧 VBO 构建；</li>
 *   <li>使用 {@code GL_FRONT + GL_DEPTH_CLAMP} Far-Face-Only 定向包围盒，禁用硬件 D24 测试改以片元 6-ALU 解析主柱圆柱遮挡，
 *       彻底避免 Far-Face 被不透光实心柱误掏洞，实现闪电绕行实心主柱真前后穿插与相机穿行零裁切。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisLightningRenderer {
   /** 单道 3D 体积分形闪电描述符（可任意倾斜姿态，支持可选的垂直实心柱圆柱遮挡体）。 */
   public record BoltDesc(
      Vec3 startWorld,
      Vec3 endWorld,
      float baseRadius,
      float swayAmp,
      float boxHalfW,
      int branchCount,
      float seed,
      float leaderProg,
      int rgbTint,
      float hdrGain,
      float alpha,
      @Nullable Vec3 occluderCenterWorld,
      float occluderRadius,
      float occluderBotWorldY,
      float occluderTopWorldY
   ) {
   }

   @Nullable
   private static VertexBuffer unitCubeVbo;

   private StellarisLightningRenderer() {
   }

   /** 绘制一组 3D 体积分形闪电至当前绑定的线性 {@code hdrGeo} 目标。 */
   public static boolean renderBolts(FxFrame frame, StellarisPipeline.RenderContext ctx, List<BoltDesc> bolts) {
      ShaderInstance shader = StellarisShaders.lightning;
      if (shader == null || bolts == null || bolts.isEmpty()) {
         return false;
      }
      int stepBudget = ctx.quality().lightningSteps();
      if (stepBudget <= 0) {
         return false;
      }
      VertexBuffer vbo = ensureUnitCubeVbo();
      if (vbo == null) {
         return false;
      }

      float invFocalPx = 2.0F / Math.max(1.0F, ctx.height() * Math.max(0.2F, Math.abs(frame.projection.m11())));
      float phase = StellarisPhaseState.bladePhase();

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableCull();
      GL11.glCullFace(GL11.GL_FRONT);
      GLCapabilities caps = GL.getCapabilities();
      boolean depthClampSupported = caps.OpenGL32 || caps.GL_ARB_depth_clamp;
      if (depthClampSupported) {
         GL11.glEnable(GL32.GL_DEPTH_CLAMP);
      }
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);

      FxPipeline.syncBlendCache();
      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, ctx.reliefMetaTex());
      RenderSystem.setShaderTexture(2, ctx.blueNoiseTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
      shader.setSampler("Sampler2", ctx.blueNoiseTex());

      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);

      boolean drewAny = false;
      vbo.bind();
      try {
         for (int i = 0; i < bolts.size(); i++) {
            BoltDesc b = bolts.get(i);
            if (b.alpha() <= 0.003F || b.hdrGain() <= 0.003F) {
               continue;
            }
            Vector3f aRel = frame.rel(b.startWorld());
            Vector3f bRel = frame.rel(b.endWorld());

            float linR = srgbToLinear(((b.rgbTint() >> 16) & 0xFF) / 255.0F);
            float linG = srgbToLinear(((b.rgbTint() >> 8) & 0xFF) / 255.0F);
            float linB = srgbToLinear((b.rgbTint() & 0xFF) / 255.0F);

            float occX = 0.0F;
            float occZ = 0.0F;
            float occR = 0.0F;
            float occBotY = -1000.0F;
            float occTopY = 1000.0F;
            if (b.occluderCenterWorld() != null && b.occluderRadius() > 0.02F) {
               Vector3f ocRel = frame.rel(b.occluderCenterWorld());
               occX = ocRel.x;
               occZ = ocRel.z;
               occR = b.occluderRadius();
               occBotY = (float)(b.occluderBotWorldY() - frame.camera.y);
               occTopY = (float)(b.occluderTopWorldY() - frame.camera.y);
            }

            shader.safeGetUniform("BoltStart").set(aRel.x, aRel.y, aRel.z, b.baseRadius());
            shader.safeGetUniform("BoltEnd").set(bRel.x, bRel.y, bRel.z, b.swayAmp());
            shader.safeGetUniform("BoltBox").set(b.boxHalfW(), 0.85F, invFocalPx, (float)Math.max(0, Math.min(4, b.branchCount())));
            shader.safeGetUniform("BoltState").set(b.seed(), (float)stepBudget, b.leaderProg(), b.alpha());
            shader.safeGetUniform("BoltColor").set(linR, linG, linB, b.hdrGain());
            shader.safeGetUniform("BeamOccluder").set(occX, occZ, occR, occBotY);
            shader.safeGetUniform("BeamOccluderY").set(occTopY, phase, 0.0F, 0.0F);

            shader.apply();
            vbo.draw();
            drewAny = true;
         }
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         if (depthClampSupported) {
            GL11.glDisable(GL32.GL_DEPTH_CLAMP);
         }
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
      }
      return drewAny;
   }

   /** 构建或返回全局复用的严格外法线 CCW 36 顶点单位立方体 [-1, +1]³ VBO。 */
   @Nullable
   static VertexBuffer ensureUnitCubeVbo() {
      if (unitCubeVbo != null) {
         return unitCubeVbo;
      }
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);

      // +Z 面 (normal = 0, 0, +1)
      putQuad(bb, -1, -1,  1,   1, -1,  1,   1,  1,  1,  -1,  1,  1);
      // -Z 面 (normal = 0, 0, -1)
      putQuad(bb,  1, -1, -1,  -1, -1, -1,  -1,  1, -1,   1,  1, -1);
      // +X 面 (normal = +1, 0, 0)
      putQuad(bb,  1, -1,  1,   1, -1, -1,   1,  1, -1,   1,  1,  1);
      // -X 面 (normal = -1, 0, 0)
      putQuad(bb, -1, -1, -1,  -1, -1,  1,  -1,  1,  1,  -1,  1, -1);
      // +Y 面 (normal = 0, +1, 0)
      putQuad(bb, -1,  1,  1,   1,  1,  1,   1,  1, -1,  -1,  1, -1);
      // -Y 面 (normal = 0, -1, 0)
      putQuad(bb, -1, -1, -1,   1, -1, -1,   1, -1,  1,  -1, -1,  1);

      BufferBuilder.RenderedBuffer rendered = bb.endOrDiscardIfEmpty();
      if (rendered == null) {
         return null;
      }
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      vbo.bind();
      vbo.upload(rendered);
      VertexBuffer.unbind();
      unitCubeVbo = vbo;
      return unitCubeVbo;
   }

   private static void putQuad(
      BufferBuilder bb,
      float x0, float y0, float z0,
      float x1, float y1, float z1,
      float x2, float y2, float z2,
      float x3, float y3, float z3
   ) {
      bb.vertex(x0, y0, z0).endVertex();
      bb.vertex(x1, y1, z1).endVertex();
      bb.vertex(x2, y2, z2).endVertex();

      bb.vertex(x0, y0, z0).endVertex();
      bb.vertex(x2, y2, z2).endVertex();
      bb.vertex(x3, y3, z3).endVertex();
   }

   /** 释放共享静态单位立方体 VBO（登出或渲染管线重置时调用）。 */
   public static void destroy() {
      if (unitCubeVbo != null) {
         if (RenderSystem.isOnRenderThread()) {
            unitCubeVbo.close();
         }
         unitCubeVbo = null;
      }
   }

   private static float srgbToLinear(float c) {
      if (c <= 0.04045F) {
         return c / 12.92F;
      }
      return (float)Math.pow((c + 0.055) / 1.055, 2.4);
   }
}
