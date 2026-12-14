package QWQ.QingYi.annihilationblade.annihilation_blade.render.slash;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃三阶段空间玻璃撕裂刀光共享动态 VBO 构建器（Step T2.4 · 单次构网供 Stage 0/1/2 三次复用）。
 */
@OnlyIn(Dist.CLIENT)
final class TerminusSlashArcMeshBuilder {
   private static final int ARC_SAMPLES = 56;
   private final BufferBuilder builder = new BufferBuilder(131072);
   @Nullable private VertexBuffer vbo;
   private int uploadedVerts;

   boolean buildAndUpload(FxFrame frame, List<TerminusSlashTrailManager.LiveArc> arcs, float nowSec) {
      this.uploadedVerts = 0;
      if (arcs.isEmpty()) {
         return false;
      }
      this.builder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int verts = 0;

      for (int i = 0; i < arcs.size(); i++) {
         TerminusSlashTrailManager.LiveArc arc = arcs.get(i);
         float fade = arc.lifeFade(nowSec);
         if (fade <= 0.004F) {
            continue;
         }
         if (arc.kinematicSweep && arc.center != null && arc.axisU != null && arc.axisV != null) {
            verts += this.emitKinematicArc(frame, arc, fade, nowSec);
         } else if (arc.tips.size() >= 2 && arc.bases.size() == arc.tips.size()) {
            verts += this.emitRibbonArc(frame, arc, fade);
         }
      }

      BufferBuilder.RenderedBuffer rb = this.builder.endOrDiscardIfEmpty();
      if (rb == null || verts < 3) {
         if (rb != null) {
            rb.release();
         }
         return false;
      }
      if (this.vbo == null) {
         this.vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      try {
         this.vbo.bind();
         this.vbo.upload(rb);
      } finally {
         VertexBuffer.unbind();
      }
      this.uploadedVerts = verts;
      return true;
   }

   private int emitKinematicArc(FxFrame frame, TerminusSlashTrailManager.LiveArc arc, float fade, float nowSec) {
      float ageRatio = Mth.clamp((nowSec - arc.bornSec) / Math.max(0.06F, arc.durationSec), 0.0F, 1.0F);
      // 居合高速出鞘展开曲线：前 22% 瞬间撕开全弧，随后保留锋锐空间断痕
      float reveal = Math.min(1.0F, ageRatio / 0.22F);
      reveal = 1.0F - (1.0F - reveal) * (1.0F - reveal);

      int r = Mth.clamp(Math.round(fade * 255.0F), 0, 255);
      int g = Mth.clamp(Math.round(Mth.clamp((arc.energyBoost - 0.5F) / 1.5F, 0.0F, 1.0F) * 255.0F), 0, 255);
      int b = arc.companionArc ? 255 : 0;
      int a = Mth.clamp(Math.round(Mth.clamp(arc.warpStrength, 0.0F, 1.0F) * 255.0F), 0, 255);

      double cx = arc.center.x - frame.camera.x;
      double cy = arc.center.y - frame.camera.y;
      double cz = arc.center.z - frame.camera.z;
      Vec3 uAxis = arc.axisU;
      Vec3 vAxis = arc.axisV;

      int count = 0;
      float prevIx = 0, prevIy = 0, prevIz = 0;
      float prevOx = 0, prevOy = 0, prevOz = 0;
      float prevTx = 1, prevTy = 0, prevTz = 0;
      float prevU = 0;

      for (int s = 0; s <= ARC_SAMPLES; s++) {
         float frac = (float)s / (float)ARC_SAMPLES;
         float u = frac;
         float ang = arc.startAng + arc.sweepAng * (frac * reveal);
         float cs = Mth.cos(ang), sn = Mth.sin(ang);

         float dirX = (float)(uAxis.x * cs + vAxis.x * sn);
         float dirY = (float)(uAxis.y * cs + vAxis.y * sn);
         float dirZ = (float)(uAxis.z * cs + vAxis.z * sn);

         // 沿弧切向向量供 Stage 2 空间玻璃剪切 WARP 精准定位错位轴
         float tanSign = arc.sweepAng >= 0.0F ? 1.0F : -1.0F;
         float tx = (float)(-uAxis.x * sn + vAxis.x * cs) * tanSign;
         float ty = (float)(-uAxis.y * sn + vAxis.y * cs) * tanSign;
         float tz = (float)(-uAxis.z * sn + vAxis.z * cs) * tanSign;

         // 月牙斩锋宽度包络（中段饱满、首尾极锐收尖）
         float widthEnv = (float)Math.sin(Math.pow(frac, 0.72) * Math.PI);
         float innerR = Mth.lerp(widthEnv, arc.outerR * 0.94F, arc.innerR);
         float outerR = arc.outerR * (0.96F + 0.06F * widthEnv);

         float ix = (float)cx + dirX * innerR;
         float iy = (float)cy + dirY * innerR;
         float iz = (float)cz + dirZ * innerR;
         float ox = (float)cx + dirX * outerR;
         float oy = (float)cy + dirY * outerR;
         float oz = (float)cz + dirZ * outerR;

         if (s > 0) {
            emitStripQuad(
               this.builder,
               prevIx, prevIy, prevIz, prevOx, prevOy, prevOz,
               ox, oy, oz, ix, iy, iz,
               prevU, u, prevTx, prevTy, prevTz, tx, ty, tz,
               r, g, b, a
            );
            count += 6;
         }
         prevIx = ix; prevIy = iy; prevIz = iz;
         prevOx = ox; prevOy = oy; prevOz = oz;
         prevTx = tx; prevTy = ty; prevTz = tz;
         prevU = u;
      }
      return count;
   }

   private int emitRibbonArc(FxFrame frame, TerminusSlashTrailManager.LiveArc arc, float fade) {
      int n = arc.tips.size();
      int r = Mth.clamp(Math.round(fade * 255.0F), 0, 255);
      int g = Mth.clamp(Math.round(Mth.clamp((arc.energyBoost - 0.5F) / 1.5F, 0.0F, 1.0F) * 255.0F), 0, 255);
      int b = arc.companionArc ? 255 : 0;
      int a = Mth.clamp(Math.round(Mth.clamp(arc.warpStrength, 0.0F, 1.0F) * 255.0F), 0, 255);

      int count = 0;
      for (int i = 0; i < n - 1; i++) {
         Vec3 b0 = arc.bases.get(i), t0 = arc.tips.get(i);
         Vec3 b1 = arc.bases.get(i + 1), t1 = arc.tips.get(i + 1);
         float u0 = (float)i / (float)(n - 1);
         float u1 = (float)(i + 1) / (float)(n - 1);

         float tx = (float)(t1.x - t0.x);
         float ty = (float)(t1.y - t0.y);
         float tz = (float)(t1.z - t0.z);
         float len = Mth.sqrt(tx * tx + ty * ty + tz * tz);
         if (len > 1.0E-5F) {
            tx /= len; ty /= len; tz /= len;
         } else {
            tx = 1.0F; ty = 0.0F; tz = 0.0F;
         }

         emitStripQuad(
            this.builder,
            (float)(b0.x - frame.camera.x), (float)(b0.y - frame.camera.y), (float)(b0.z - frame.camera.z),
            (float)(t0.x - frame.camera.x), (float)(t0.y - frame.camera.y), (float)(t0.z - frame.camera.z),
            (float)(t1.x - frame.camera.x), (float)(t1.y - frame.camera.y), (float)(t1.z - frame.camera.z),
            (float)(b1.x - frame.camera.x), (float)(b1.y - frame.camera.y), (float)(b1.z - frame.camera.z),
            u0, u1, tx, ty, tz, tx, ty, tz,
            r, g, b, a
         );
         count += 6;
      }
      return count;
   }

   private static void emitStripQuad(
      BufferBuilder buf,
      float ix0, float iy0, float iz0, float ox0, float oy0, float oz0,
      float ox1, float oy1, float oz1, float ix1, float iy1, float iz1,
      float u0, float u1,
      float tx0, float ty0, float tz0, float tx1, float ty1, float tz1,
      int r, int g, int b, int a
   ) {
      buf.vertex(ix0, iy0, iz0).color(r, g, b, a).uv(u0, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(tx0, ty0, tz0).endVertex();
      buf.vertex(ox0, oy0, oz0).color(r, g, b, a).uv(u0, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(tx0, ty0, tz0).endVertex();
      buf.vertex(ox1, oy1, oz1).color(r, g, b, a).uv(u1, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(tx1, ty1, tz1).endVertex();

      buf.vertex(ix0, iy0, iz0).color(r, g, b, a).uv(u0, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(tx0, ty0, tz0).endVertex();
      buf.vertex(ox1, oy1, oz1).color(r, g, b, a).uv(u1, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(tx1, ty1, tz1).endVertex();
      buf.vertex(ix1, iy1, iz1).color(r, g, b, a).uv(u1, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(tx1, ty1, tz1).endVertex();
   }

   @Nullable
   VertexBuffer uploadedVbo() {
      return this.uploadedVerts >= 3 ? this.vbo : null;
   }

   int uploadedVertexCount() {
      return this.uploadedVerts;
   }

   void destroy() {
      if (this.vbo == null) {
         return;
      }
      VertexBuffer toClose = this.vbo;
      this.vbo = null;
      this.uploadedVerts = 0;
      if (RenderSystem.isOnRenderThread()) {
         toClose.close();
      } else {
         RenderSystem.recordRenderCall(toClose::close);
      }
   }
}
