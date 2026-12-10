package QWQ.QingYi.annihilationblade.stellaris.fx.vacuum;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * SA「真空衰变·坍缩」A2 6 波长物理薄膜虹彩真空相变泡渲染器（Step 7.1）。
 * <p>
 * <ul>
 *   <li>一次性在 GPU 静态烘焙高精 {@code 48×28} 单位经纬球壳 VBO（2,688 三角形、0 每帧 GC），大半径贴脸观察依然圆润无折角；</li>
 *   <li>双通道渲染（{@code body} 极夜紫靛暗边 + {@code hdr} 6 波长薄膜虹彩与 3D 切地/切墙相变交线环）；</li>
 *   <li>内置 {@code cameraInside} 泡内通透护眼守卫：相机处于泡内时中心透射压至极低、仅留边缘虹彩与切地锋线，100% 保障战斗视野。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisVacuumBubbleRenderer {
   private static final int LON_SEGS = 48;
   private static final int LAT_SEGS = 28;

   /** 单座 6 波长薄膜虹彩真空泡描述符。 */
   public record BubbleDesc(
      Vec3 worldCenter,
      float radius,
      float alpha,
      float progress01,
      float seed01,
      float nucleationCore
   ) {
   }

   @Nullable private static VertexBuffer staticHighResSphereVbo;

   private StellarisVacuumBubbleRenderer() {
   }

   @Nullable
   private static VertexBuffer ensureStaticSphereVbo() {
      if (staticHighResSphereVbo != null) {
         return staticHighResSphereVbo;
      }
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      BufferBuilder b = Tesselator.getInstance().getBuilder();
      b.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);

      for (int iy = 0; iy < LAT_SEGS; iy++) {
         float v0 = iy / (float)LAT_SEGS;
         float v1 = (iy + 1) / (float)LAT_SEGS;
         double phi0 = (v0 - 0.5) * Math.PI;
         double phi1 = (v1 - 0.5) * Math.PI;
         float cy0 = (float)Math.cos(phi0);
         float sy0 = (float)Math.sin(phi0);
         float cy1 = (float)Math.cos(phi1);
         float sy1 = (float)Math.sin(phi1);

         for (int ix = 0; ix < LON_SEGS; ix++) {
            float u0 = ix / (float)LON_SEGS;
            float u1 = (ix + 1) / (float)LON_SEGS;
            double t0 = u0 * Math.PI * 2.0;
            double t1 = u1 * Math.PI * 2.0;
            float ct0 = (float)Math.cos(t0);
            float st0 = (float)Math.sin(t0);
            float ct1 = (float)Math.cos(t1);
            float st1 = (float)Math.sin(t1);

            float x00 = cy0 * ct0;
            float y00 = sy0;
            float z00 = cy0 * st0;

            float x10 = cy0 * ct1;
            float y10 = sy0;
            float z10 = cy0 * st1;

            float x11 = cy1 * ct1;
            float y11 = sy1;
            float z11 = cy1 * st1;

            float x01 = cy1 * ct0;
            float y01 = sy1;
            float z01 = cy1 * st0;

            putVert(b, x00, y00, z00, u0, v0);
            putVert(b, x10, y10, z10, u1, v0);
            putVert(b, x11, y11, z11, u1, v1);

            putVert(b, x00, y00, z00, u0, v0);
            putVert(b, x11, y11, z11, u1, v1);
            putVert(b, x01, y01, z01, u0, v1);
         }
      }

      BufferBuilder.RenderedBuffer rendered = b.endOrDiscardIfEmpty();
      if (rendered == null) {
         vbo.close();
         return null;
      }
      vbo.bind();
      vbo.upload(rendered);
      VertexBuffer.unbind();
      staticHighResSphereVbo = vbo;
      return staticHighResSphereVbo;
   }

   private static void putVert(BufferBuilder b, float nx, float ny, float nz, float u, float v) {
      b.vertex(nx, ny, nz)
         .color(1.0F, 1.0F, 1.0F, 1.0F)
         .uv(u, v)
         .overlayCoords(0, 10)
         .uv2(240, 240)
         .normal(nx, ny, nz)
         .endVertex();
   }

   public static void destroy() {
      if (staticHighResSphereVbo != null && RenderSystem.isOnRenderThread()) {
         staticHighResSphereVbo.close();
         staticHighResSphereVbo = null;
      }
   }

   public static int renderBubbles(
      FxFrame frame,
      StellarisPipeline.RenderContext ctx,
      List<BubbleDesc> bubbles,
      boolean bodyPass
   ) {
      if (bubbles == null || bubbles.isEmpty() || !StellarisShaders.vacuumBubbleReady()) {
         return 0;
      }
      ShaderInstance shader = bodyPass ? StellarisShaders.vacuumBubbleBody : StellarisShaders.vacuumBubbleHdr;
      if (shader == null) {
         return 0;
      }
      VertexBuffer vbo = ensureStaticSphereVbo();
      if (vbo == null) {
         return 0;
      }

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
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
      RenderSystem.setShaderTexture(1, ctx.reliefMetaTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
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
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), 0.0F, 0.0F, 0.0F);

      int drawn = 0;
      vbo.bind();
      try {
         for (int i = 0; i < bubbles.size(); i++) {
            BubbleDesc b = bubbles.get(i);
            if (b == null || b.alpha() <= 0.003F || b.radius() <= 0.15F) {
               continue;
            }
            StellarisPass.ScreenRect rect = StellarisPass.projectSphereRect(frame, b.worldCenter(), b.radius() * 1.10F);
            if (rect != null && rect.empty()) {
               continue;
            }
            Vector3f cRel = frame.rel(b.worldCenter());
            shader.safeGetUniform("BubbleOrigin").set(cRel.x, cRel.y, cRel.z, b.radius());
            shader.safeGetUniform("BubbleStyle").set(bodyPass ? 0.0F : 1.0F, b.alpha(), b.progress01(), b.seed01());
            shader.safeGetUniform("BubbleExtra").set(b.nucleationCore(), 0.0F, 0.0F, 0.0F);
            shader.apply();
            StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
            vbo.draw();
            shader.clear();
            drawn++;
         }
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         VertexBuffer.unbind();
         GL11.glDepthFunc(GL11.GL_LESS);
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return drawn;
   }
}
