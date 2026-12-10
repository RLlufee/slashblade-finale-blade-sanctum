package QWQ.QingYi.annihilationblade.stellaris.fx;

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
 * 星穹引擎可复用真 3D 球形时空压波壳渲染器（Step 6.3 · 供 SE 4 虫洞崩断与 Step 7 SA 复用）。
 * <p>
 * 一次性在 GPU 静态烘焙高精 {@code 32×20} 单位经纬球壳 VBO（1,280 三角形、0 每帧 GC），
 * 双面渲染（穿入压波内部零裁切），以 {@code SceneDepth} 精确勾勒压波扫过地面/山坡/墙体的 3D 切割交线光环，
 * 并与共享 D24 深度缓冲联动保证前后秩序严谨。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisCurvatureShockwaveRenderer {
   private static final int LON_SEGS = 32;
   private static final int LAT_SEGS = 20;

   /** 球壳渲染模式：0=经典时空压波薄壳；1=抹除沸腾核心巨球；2=先导水平切割刃波；3=多层错峰毁灭波穹；4=苍白吞噬光雾穹壳。 */
   public static final int MODE_CLASSIC_SHOCKWAVE = 0;
   public static final int MODE_ANNIHILATION_CORE = 1;
   public static final int MODE_LEADING_BLADE = 2;
   public static final int MODE_BLAST_DOME = 3;
   public static final int MODE_WHITEOUT_VEIL = 4;

   /** 单座真 3D 球形/扁球形压波与核爆波穹描述符（保留 5 参构造完全向下兼容 SE 4）。 */
   public record ShockwaveDesc(
      Vec3 worldCenter,
      float radius,
      float alpha,
      float progress01,
      float seed01,
      float verticalScale,
      int mode,
      float intensityBoost
   ) {
      public ShockwaveDesc(Vec3 worldCenter, float radius, float alpha, float progress01, float seed01) {
         this(worldCenter, radius, alpha, progress01, seed01, 1.0F, MODE_CLASSIC_SHOCKWAVE, 1.0F);
      }
   }

   @Nullable private static VertexBuffer staticSphereVbo;

   private StellarisCurvatureShockwaveRenderer() {
   }

   @Nullable
   public static VertexBuffer ensureStaticSphereVbo() {
      if (staticSphereVbo != null) {
         return staticSphereVbo;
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
      staticSphereVbo = vbo;
      return staticSphereVbo;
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
      if (staticSphereVbo != null && RenderSystem.isOnRenderThread()) {
         staticSphereVbo.close();
         staticSphereVbo = null;
      }
   }

   public static int renderShockwaves(
      FxFrame frame,
      StellarisPipeline.RenderContext ctx,
      List<ShockwaveDesc> waves,
      boolean bodyPass
   ) {
      if (waves == null || waves.isEmpty() || ctx.quality().curvatureDetailTier() <= 0) {
         return 0;
      }
      ShaderInstance shader = bodyPass ? StellarisShaders.curvatureShockwaveBody : StellarisShaders.curvatureShockwaveHdr;
      if (shader == null) {
         return 0;
      }
      VertexBuffer vbo = ensureStaticSphereVbo();
      if (vbo == null) {
         return 0;
      }

      // 压波壳不写 D24（仅做轻度半透壳体与切地交线光环），免得遮住背后漏斗与约束环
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
      float bladePhase = StellarisPhaseState.bladePhase();
      shader.safeGetUniform("BladePhase").set(bladePhase, 1.0F, 0.0F, 1.0F);

      int drawn = 0;
      vbo.bind();
      try {
         for (int i = 0; i < waves.size(); i++) {
            ShockwaveDesc w = waves.get(i);
            if (w == null || w.alpha() <= 0.003F || w.radius() <= 0.12F) {
               continue;
            }
            float vScale = w.verticalScale() > 0.001F ? w.verticalScale() : 1.0F;
            float cullRadius = w.radius() * Math.max(1.12F, vScale * 1.12F);
            StellarisPass.ScreenRect rect = StellarisPass.projectSphereRect(frame, w.worldCenter(), cullRadius);
            if (rect != null && rect.empty()) {
               continue;
            }
            Vector3f cRel = frame.rel(w.worldCenter());
            shader.safeGetUniform("WaveOrigin").set(cRel.x, cRel.y, cRel.z, w.radius());
            shader.safeGetUniform("WaveStyle").set(bodyPass ? 0.0F : 1.0F, w.alpha(), w.progress01(), w.seed01());
            shader.safeGetUniform("BladePhase").set(bladePhase, vScale, (float)w.mode(), w.intensityBoost() > 0.001F ? w.intensityBoost() : 1.0F);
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
