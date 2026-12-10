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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 星穹引擎可复用真 3D {@code 64×64} 爱因斯坦橡胶膜重力漏斗渲染器（Step 6.2 主镜头核心）。
 * <p>
 * <ul>
 *   <li><b>0 GC 静态网格 VBO</b>：一次性在 GPU 烘焙 64×64 单位格网（8,192 三角形 / 24,576 顶点），
 *       顶点着色器实时执行 Shirley-Chiu 同心方→圆映射 + {@code r^1.38} 喉口加密 + {@code 4×4} 地形起伏贴合 + 爱因斯坦橡胶膜下陷；</li>
 *   <li><b>双深度防穿墙 + 共享 D24 硬件真前后自遮挡</b>：片元以未下陷地表深度 {@code vSurfaceDist} 阻断前景墙体/山坡/生物躯干防穿墙，
 *       同时放行地下 {@code -1.4m ~ -4.8m} 漏斗壁写入共享 D24，令前壁 100% 硬件级遮挡后壁，展现深邃立体时空深井！</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisGravityFunnelRenderer {
   /** 静态细分网格阶数（64×64 = 8,192 三角形）。 */
   public static final int GRID_RES = 64;

   /** 单座真 3D 重力漏斗描述符。 */
   public record FunnelDesc(
      Vec3 groundCenterWorld,
      float funnelRadius,
      float sinkDepth,
      float neckRadius,
      float strainNorm,
      float subProgress,
      float alpha,
      float seed01,
      float pinchBoost,
      float[] terrainGrid16
   ) {
   }

   @Nullable private static VertexBuffer staticGridVbo;

   private StellarisGravityFunnelRenderer() {
   }

   /** 惰性构建并缓存全局唯一静态 64×64 单位平面格网 VBO（Position.xz ∈ [-1, 1]²）。 */
   @Nullable
   public static VertexBuffer ensureStaticGridVbo() {
      if (staticGridVbo != null) {
         return staticGridVbo;
      }
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      BufferBuilder b = Tesselator.getInstance().getBuilder();
      b.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION);
      float inv = 2.0F / (float)GRID_RES;
      for (int iz = 0; iz < GRID_RES; iz++) {
         float z0 = -1.0F + iz * inv;
         float z1 = z0 + inv;
         for (int ix = 0; ix < GRID_RES; ix++) {
            float x0 = -1.0F + ix * inv;
            float x1 = x0 + inv;
            // 保持一致 CCW 绕序（法线朝 +Y）
            b.vertex(x0, 0.0F, z0).endVertex();
            b.vertex(x0, 0.0F, z1).endVertex();
            b.vertex(x1, 0.0F, z1).endVertex();

            b.vertex(x0, 0.0F, z0).endVertex();
            b.vertex(x1, 0.0F, z1).endVertex();
            b.vertex(x1, 0.0F, z0).endVertex();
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
      staticGridVbo = vbo;
      return staticGridVbo;
   }

   public static void destroy() {
      if (staticGridVbo != null && RenderSystem.isOnRenderThread()) {
         staticGridVbo.close();
         staticGridVbo = null;
      }
   }

   /**
    * 采样漏斗外包圆内 4×4 = 16 个地形高度偏移（相对 {@code center.y}），用于让漏斗裙边贴合斜坡与台阶。
    */
   public static void sampleTerrainGrid4x4(@Nullable ClientLevel level, Vec3 center, float radius, float[] out16) {
      if (out16 == null || out16.length < 16) {
         return;
      }
      if (level == null || center == null) {
         java.util.Arrays.fill(out16, 0.0F);
         return;
      }
      double r = Math.max(1.0, radius);
      int baseY = Mth.floor(center.y);
      BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
      for (int iz = 0; iz < 4; iz++) {
         double nz = -1.0 + (2.0 * iz) / 3.0;
         double wz = center.z + nz * r;
         int bz = Mth.floor(wz);
         for (int ix = 0; ix < 4; ix++) {
            double nx = -1.0 + (2.0 * ix) / 3.0;
            double wx = center.x + nx * r;
            int bx = Mth.floor(wx);
            double sampledY = findLocalSurfaceY(level, cursor, bx, baseY, bz, center.y);
            float dh = Mth.clamp((float)(sampledY - center.y), -2.6F, 2.2F);
            out16[iz * 4 + ix] = dh;
         }
      }
   }

   private static double findLocalSurfaceY(ClientLevel level, BlockPos.MutableBlockPos cursor, int bx, int baseY, int bz, double refY) {
      cursor.set(bx, baseY + 3, bz);
      for (int step = 0; step < 9; step++) {
         if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) {
            // 若上方一格为空则命中顶面，否则继续找避免钻入室内天花板
            cursor.move(0, 1, 0);
            boolean airAbove = level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty();
            cursor.move(0, -1, 0);
            if (airAbove) {
               return cursor.getY() + 1.0;
            }
         }
         cursor.move(0, -1, 0);
      }
      int hm = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
      if (Math.abs(hm - refY) <= 4.0) {
         return hm;
      }
      return refY;
   }

   /**
    * 渲染全部活跃真 3D 重力漏斗（{@code bodyPass=true} 写共享 D24 极夜深渊壁，{@code false} 读共享 D24 绘制弯曲时空网与喉底星渊）。
    */
   public static int renderFunnels(
      FxFrame frame,
      StellarisPipeline.RenderContext ctx,
      List<FunnelDesc> funnels,
      boolean bodyPass
   ) {
      if (funnels == null || funnels.isEmpty() || ctx.quality().curvatureDetailTier() <= 0) {
         return 0;
      }
      ShaderInstance shader = bodyPass ? StellarisShaders.curvatureFunnelBody : StellarisShaders.curvatureFunnelHdr;
      if (shader == null) {
         return 0;
      }
      VertexBuffer vbo = ensureStaticGridVbo();
      if (vbo == null) {
         return 0;
      }

      boolean useGeoDepth = ctx.hasGeoDepth();
      if (useGeoDepth) {
         RenderSystem.enableDepthTest();
         if (bodyPass) {
            GL11.glDepthFunc(GL11.GL_LESS);
            RenderSystem.depthMask(true);
         } else {
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
         }
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }

      // 漏斗壁需双面可见（玩家从高处俯视内壁，或极端贴地侧视外缘均连续零缺口）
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
         for (int i = 0; i < funnels.size(); i++) {
            FunnelDesc f = funnels.get(i);
            if (f == null || f.alpha() <= 0.003F || f.funnelRadius() <= 0.25F) {
               continue;
            }
            // 视锥裁剪（含漏斗向下塌陷深度包络）
            Vec3 boxCenter = f.groundCenterWorld().subtract(0.0, f.sinkDepth() * 0.45, 0.0);
            StellarisPass.ScreenRect rect = StellarisPass.projectAabbRect(
               frame, boxCenter, f.funnelRadius() * 1.12F, f.sinkDepth() * 0.65F + 2.5F, f.funnelRadius() * 1.12F
            );
            if (rect != null && rect.empty()) {
               continue;
            }

            Vector3f cRel = frame.rel(f.groundCenterWorld());
            shader.safeGetUniform("FunnelOrigin").set(cRel.x, cRel.y, cRel.z, f.funnelRadius());
            shader.safeGetUniform("FunnelShape").set(f.sinkDepth(), f.neckRadius(), f.strainNorm(), f.subProgress());
            shader.safeGetUniform("FunnelStyle").set(bodyPass ? 0.0F : 1.0F, f.alpha(), f.seed01(), f.pinchBoost());

            float[] g = f.terrainGrid16();
            if (g != null && g.length >= 16) {
               shader.safeGetUniform("TerrainRow0").set(g[0], g[1], g[2], g[3]);
               shader.safeGetUniform("TerrainRow1").set(g[4], g[5], g[6], g[7]);
               shader.safeGetUniform("TerrainRow2").set(g[8], g[9], g[10], g[11]);
               shader.safeGetUniform("TerrainRow3").set(g[12], g[13], g[14], g[15]);
            } else {
               shader.safeGetUniform("TerrainRow0").set(0.0F, 0.0F, 0.0F, 0.0F);
               shader.safeGetUniform("TerrainRow1").set(0.0F, 0.0F, 0.0F, 0.0F);
               shader.safeGetUniform("TerrainRow2").set(0.0F, 0.0F, 0.0F, 0.0F);
               shader.safeGetUniform("TerrainRow3").set(0.0F, 0.0F, 0.0F, 0.0F);
            }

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
