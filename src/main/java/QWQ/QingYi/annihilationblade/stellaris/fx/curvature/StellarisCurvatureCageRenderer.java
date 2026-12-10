package QWQ.QingYi.annihilationblade.stellaris.fx.curvature;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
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
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * 星穹引擎可复用「双交叉倾斜自旋 3D 约束环 × 束缚锁扣」合批渲染器（Step 6.2 · 预埋 Step 6.3 虫洞捏缩接口）。
 * <p>
 * <ul>
 *   <li>每名被俘获目标胸腹中心环绕 2 道大倾角（+36° / -34°）反旋双壁 3D 陀螺约束环 + 4 枚径向菱形锁扣；</li>
 *   <li>同帧 {@code body} 通道构建并上传一次动态 VBO 并写入共享 D24 硬件深度，{@code hdr} 通道直接复用 VBO 并以 {@code GL_LEQUAL} 读 D24 实现两道交叉环真实前后互穿零乱序；</li>
 *   <li>完整支持 {@code pinchProgress ∈ [0, 1]}：Step 6.3 满层虫洞坍缩可直接驱动双环猛烈向心捏缩至奇点！</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisCurvatureCageRenderer {
   private static final int RING_SEGMENTS = 48;

   /** 单名目标的双交叉约束环描述符。 */
   public record CageDesc(
      Vec3 bodyCenterWorld,
      float baseRadius,
      float strainNorm,
      float subProgress,
      float pinchProgress,
      float alpha,
      float seed01
   ) {
   }

   @Nullable private static VertexBuffer sharedCageVbo;
   private static int lastBuiltFrame = -1;
   private static int lastBuiltCount;

   private StellarisCurvatureCageRenderer() {
   }

   public static void destroy() {
      if (sharedCageVbo != null && RenderSystem.isOnRenderThread()) {
         sharedCageVbo.close();
         sharedCageVbo = null;
      }
      lastBuiltFrame = -1;
      lastBuiltCount = 0;
   }

   public static int lastBuiltCount() {
      return lastBuiltCount;
   }

   /**
    * 合批渲染全部活跃双交叉 3D 约束环（同帧仅构筑上传一次 VBO，{@code bodyPass} 写 D24，{@code hdrPass} 读 D24 自遮挡）。
    */
   public static int renderCages(
      FxFrame frame,
      StellarisPipeline.RenderContext ctx,
      List<CageDesc> cages,
      boolean bodyPass
   ) {
      if (cages == null || cages.isEmpty() || ctx.quality().curvatureDetailTier() <= 0) {
         return 0;
      }
      ShaderInstance shader = bodyPass ? StellarisShaders.curvatureCageBody : StellarisShaders.curvatureCageHdr;
      if (shader == null) {
         return 0;
      }

      int seq = StellarisManager.renderFrameSeq();
      if (lastBuiltFrame != seq) {
         lastBuiltFrame = seq;
         lastBuiltCount = buildBatchVbo(frame, cages);
      }
      if (lastBuiltCount <= 0 || sharedCageVbo == null) {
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
      shader.safeGetUniform("CageParams").set(bodyPass ? 0.0F : 1.0F, 1.0F, 0.0F, 0.0F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), 0.0F, 0.0F, 0.0F);

      sharedCageVbo.bind();
      shader.apply();
      try {
         sharedCageVbo.draw();
      } finally {
         shader.clear();
         VertexBuffer.unbind();
         GL11.glDepthFunc(GL11.GL_LESS);
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return lastBuiltCount;
   }

   private static int buildBatchVbo(FxFrame frame, List<CageDesc> cages) {
      if (sharedCageVbo == null) {
         sharedCageVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      builder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);

      int built = 0;
      float t = frame.time;
      Vector3f uAxis = new Vector3f();
      Vector3f vAxis = new Vector3f();
      Vector3f nAxis = new Vector3f();

      for (int i = 0; i < cages.size(); i++) {
         CageDesc c = cages.get(i);
         if (c == null || c.alpha() <= 0.003F || c.baseRadius() <= 0.1F) {
            continue;
         }
         StellarisPass.ScreenRect rect = StellarisPass.projectSphereRect(frame, c.bodyCenterWorld(), c.baseRadius() * 1.45F);
         if (rect != null && rect.empty()) {
            continue;
         }

         Vector3f centerRel = frame.rel(c.bodyCenterWorld());
         float strain = Mth.clamp(c.strainNorm(), 0.0F, 1.0F);
         float pinch = Mth.clamp(c.pinchProgress(), 0.0F, 1.0F);
         float subP = Mth.clamp(c.subProgress(), 0.0F, 1.0F);
         float seed = c.seed01();

         // 随应力 1→4 逐步收紧（1.12x → 0.86x），Step 6.3 虫洞捏缩态骤缩至 0.16x
         float squeeze = Mth.lerp(strain, 1.10F, 0.86F) * Mth.lerp(pinch * pinch, 1.0F, 0.16F);
         // 临满层高频共振微颤
         float tremor = (strain > 0.72F || pinch > 0.01F)
            ? (0.018F + 0.032F * pinch) * (float)Math.sin(t * 42.0F + seed * 31.4F)
            : 0.0F;
         float rA = Math.max(0.18F, c.baseRadius() * squeeze + tremor);
         float rB = Math.max(0.16F, c.baseRadius() * squeeze * 0.91F - tremor);
         float bandHalfW = Mth.clamp(c.baseRadius() * 0.105F, 0.075F, 0.18F) * (1.0F - 0.35F * pinch);

         int subPacked = Mth.clamp(Math.round(subP * 30000.0F), 0, 30000);
         int seedPacked = Mth.clamp(Math.round(seed * 30000.0F), 0, 30000);

         // ── 环 A：+36° 倾角顺旋主约束环（带 4 方位束缚锁扣） ──
         float yawA = t * (0.58F + 0.85F * strain + 2.4F * pinch) + seed * 6.2831853F;
         float tiltA = (float)Math.toRadians(36.0 + 7.0 * Math.sin(t * 0.8 + seed * 9.0));
         computeTiltedBasis(yawA, tiltA, uAxis, vAxis, nAxis);
         emitTiltedRing(builder, centerRel, uAxis, vAxis, nAxis, rA, bandHalfW, strain, pinch, c.alpha(), subPacked, seedPacked, true);

         // ── 环 B：-34° 倾角反旋交叉约束环 ──
         float yawB = -t * (0.48F + 0.75F * strain + 2.1F * pinch) + seed * 6.2831853F + 1.5707963F;
         float tiltB = (float)Math.toRadians(-34.0 + 6.0 * Math.cos(t * 0.72 + seed * 5.3));
         computeTiltedBasis(yawB, tiltB, uAxis, vAxis, nAxis);
         emitTiltedRing(builder, centerRel, uAxis, vAxis, nAxis, rB, bandHalfW * 0.88F, strain, pinch, c.alpha(), subPacked, seedPacked, false);

         built++;
      }

      BufferBuilder.RenderedBuffer rendered = builder.endOrDiscardIfEmpty();
      if (rendered == null) {
         return 0;
      }
      sharedCageVbo.bind();
      sharedCageVbo.upload(rendered);
      VertexBuffer.unbind();
      return built;
   }

   private static void computeTiltedBasis(float yaw, float tilt, Vector3f outU, Vector3f outV, Vector3f outN) {
      float cy = (float)Math.cos(yaw);
      float sy = (float)Math.sin(yaw);
      float ct = (float)Math.cos(tilt);
      float st = (float)Math.sin(tilt);
      outU.set(cy, 0.0F, sy);
      outV.set(-sy * ct, st, cy * ct);
      outN.set(sy * st, ct, -cy * st);
   }

   private static void emitTiltedRing(
      BufferBuilder b,
      Vector3f center,
      Vector3f uAx,
      Vector3f vAx,
      Vector3f nAx,
      float radius,
      float halfW,
      float strain,
      float pinch,
      float alpha,
      int subPacked,
      int seedPacked,
      boolean withClasps
   ) {
      float innerR = Math.max(0.08F, radius - halfW * 0.42F);
      float outerR = radius + halfW * 0.42F;
      for (int s = 0; s < RING_SEGMENTS; s++) {
         float u0 = s / (float)RING_SEGMENTS;
         float u1 = (s + 1) / (float)RING_SEGMENTS;
         double a0 = u0 * Math.PI * 2.0;
         double a1 = u1 * Math.PI * 2.0;
         float c0 = (float)Math.cos(a0);
         float s0 = (float)Math.sin(a0);
         float c1 = (float)Math.cos(a1);
         float s1 = (float)Math.sin(a1);

         float d0x = uAx.x * c0 + vAx.x * s0;
         float d0y = uAx.y * c0 + vAx.y * s0;
         float d0z = uAx.z * c0 + vAx.z * s0;
         float d1x = uAx.x * c1 + vAx.x * s1;
         float d1y = uAx.y * c1 + vAx.y * s1;
         float d1z = uAx.z * c1 + vAx.z * s1;

         // 立体环面带（微倾斜外廓，俯视与平视均有饱满厚度）
         float x00 = center.x + d0x * outerR - nAx.x * halfW;
         float y00 = center.y + d0y * outerR - nAx.y * halfW;
         float z00 = center.z + d0z * outerR - nAx.z * halfW;

         float x10 = center.x + d1x * outerR - nAx.x * halfW;
         float y10 = center.y + d1y * outerR - nAx.y * halfW;
         float z10 = center.z + d1z * outerR - nAx.z * halfW;

         float x11 = center.x + d1x * innerR + nAx.x * halfW;
         float y11 = center.y + d1y * innerR + nAx.y * halfW;
         float z11 = center.z + d1z * innerR + nAx.z * halfW;

         float x01 = center.x + d0x * innerR + nAx.x * halfW;
         float y01 = center.y + d0y * innerR + nAx.y * halfW;
         float z01 = center.z + d0z * innerR + nAx.z * halfW;

         emitQuad(
            b,
            x00, y00, z00, u0, 0.0F, strain, 0.22F, pinch, alpha, subPacked, seedPacked, d0x, d0y, d0z,
            x10, y10, z10, u1, 0.0F, strain, 0.22F, pinch, alpha, subPacked, seedPacked, d1x, d1y, d1z,
            x11, y11, z11, u1, 1.0F, strain, 0.22F, pinch, alpha, subPacked, seedPacked, d1x, d1y, d1z,
            x01, y01, z01, u0, 1.0F, strain, 0.22F, pinch, alpha, subPacked, seedPacked, d0x, d0y, d0z
         );
      }

      if (!withClasps) {
         return;
      }

      // 4 方位外缘菱形束缚锁扣（位于 0°/90°/180°/270°）
      float claspSize = halfW * 1.42F;
      for (int k = 0; k < 4; k++) {
         double a = k * (Math.PI * 0.5);
         float ca = (float)Math.cos(a);
         float sa = (float)Math.sin(a);
         float rx = uAx.x * ca + vAx.x * sa;
         float ry = uAx.y * ca + vAx.y * sa;
         float rz = uAx.z * ca + vAx.z * sa;
         float tx = -uAx.x * sa + vAx.x * ca;
         float ty = -uAx.y * sa + vAx.y * ca;
         float tz = -uAx.z * sa + vAx.z * ca;

         float cx = center.x + rx * (outerR + claspSize * 0.35F);
         float cy = center.y + ry * (outerR + claspSize * 0.35F);
         float cz = center.z + rz * (outerR + claspSize * 0.35F);

         emitQuad(
            b,
            cx - tx * claspSize - nAx.x * claspSize, cy - ty * claspSize - nAx.y * claspSize, cz - tz * claspSize - nAx.z * claspSize, 0.0F, 0.0F, strain, 0.78F, pinch, alpha, subPacked, seedPacked, rx, ry, rz,
            cx + tx * claspSize - nAx.x * claspSize, cy + ty * claspSize - nAx.y * claspSize, cz + tz * claspSize - nAx.z * claspSize, 1.0F, 0.0F, strain, 0.78F, pinch, alpha, subPacked, seedPacked, rx, ry, rz,
            cx + tx * claspSize + nAx.x * claspSize, cy + ty * claspSize + nAx.y * claspSize, cz + tz * claspSize + nAx.z * claspSize, 1.0F, 1.0F, strain, 0.78F, pinch, alpha, subPacked, seedPacked, rx, ry, rz,
            cx - tx * claspSize + nAx.x * claspSize, cy - ty * claspSize + nAx.y * claspSize, cz - tz * claspSize + nAx.z * claspSize, 0.0F, 1.0F, strain, 0.78F, pinch, alpha, subPacked, seedPacked, rx, ry, rz
         );
      }
   }

   private static void emitQuad(
      BufferBuilder b,
      float x0, float y0, float z0, float u0, float v0, float r0, float g0, float b0, float a0, int uv1x, int uv1y, float nx0, float ny0, float nz0,
      float x1, float y1, float z1, float u1, float v1, float r1, float g1, float b1, float a1, int uv1x1, int uv1y1, float nx1, float ny1, float nz1,
      float x2, float y2, float z2, float u2, float v2, float r2, float g2, float b2, float a2, int uv1x2, int uv1y2, float nx2, float ny2, float nz2,
      float x3, float y3, float z3, float u3, float v3, float r3, float g3, float b3, float a3, int uv1x3, int uv1y3, float nx3, float ny3, float nz3
   ) {
      putVert(b, x0, y0, z0, u0, v0, r0, g0, b0, a0, uv1x, uv1y, nx0, ny0, nz0);
      putVert(b, x1, y1, z1, u1, v1, r1, g1, b1, a1, uv1x1, uv1y1, nx1, ny1, nz1);
      putVert(b, x2, y2, z2, u2, v2, r2, g2, b2, a2, uv1x2, uv1y2, nx2, ny2, nz2);

      putVert(b, x0, y0, z0, u0, v0, r0, g0, b0, a0, uv1x, uv1y, nx0, ny0, nz0);
      putVert(b, x2, y2, z2, u2, v2, r2, g2, b2, a2, uv1x2, uv1y2, nx2, ny2, nz2);
      putVert(b, x3, y3, z3, u3, v3, r3, g3, b3, a3, uv1x3, uv1y3, nx3, ny3, nz3);
   }

   private static void putVert(
      BufferBuilder b,
      float x, float y, float z,
      float u, float v,
      float r, float g, float bl, float a,
      int uv1x, int uv1y,
      float nx, float ny, float nz
   ) {
      b.vertex(x, y, z)
         .color(r, g, bl, a)
         .uv(u, v)
         .overlayCoords(uv1x, uv1y)
         .uv2(240, 240)
         .normal(nx, ny, nz)
         .endVertex();
   }
}
