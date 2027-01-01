package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 永夜引擎水墨龙气丝带、古龙气环与 3D 紫金雷电弧 VBO 构建与双通道绘制器。
 * <p>
 * 作为 {@link NightfallDragonVfxOverlay} 的几何与 GL 渲染协作类，同帧内仅构建并上传一次
 * Mode 0（丝带）、Mode 1（气环）、Mode 2（雷电）三份动态 VBO，供 Body 与 HDR 两趟合批复用。
 */
@OnlyIn(Dist.CLIENT)
final class NightfallInkVfxRenderer {
   private final BufferBuilder ribbonBuffer = new BufferBuilder(262144);
   private final BufferBuilder ringBuffer = new BufferBuilder(65536);
   private final BufferBuilder boltBuffer = new BufferBuilder(131072);
   @Nullable private VertexBuffer ribbonVbo;
   @Nullable private VertexBuffer ringVbo;
   @Nullable private VertexBuffer boltVbo;
   private int ribbonVerts;
   private int ringVerts;
   private int boltVerts;
   private int builtFrameSeq = -1;
   private int renderedBodySeq = -1;
   private int renderedHdrSeq = -1;

   private final Vector3f tmpTang = new Vector3f();
   private final Vector3f tmpSide = new Vector3f();
   private final Vector3f tmpU = new Vector3f();
   private final Vector3f tmpV = new Vector3f();
   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();

   void clear() {
      this.ribbonVerts = 0;
      this.ringVerts = 0;
      this.boltVerts = 0;
      this.builtFrameSeq = -1;
      this.renderedBodySeq = -1;
      this.renderedHdrSeq = -1;
      if (this.ribbonVbo != null) {
         this.ribbonVbo.close();
         this.ribbonVbo = null;
      }
      if (this.ringVbo != null) {
         this.ringVbo.close();
         this.ringVbo = null;
      }
      if (this.boltVbo != null) {
         this.boltVbo.close();
         this.boltVbo = null;
      }
   }

   boolean renderBody(NightfallDragonVfxOverlay overlay, FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = NightfallShaders.inkVfxBody;
      if (shader == null || !overlay.hasActiveWork()) {
         return false;
      }
      int seq = ctx.frameCounter();
      if (this.renderedBodySeq == seq) {
         return false;
      }
      this.renderedBodySeq = seq;
      rebuildVbosIfNeeded(overlay, frame, seq);
      boolean drew = false;
      if (this.ribbonVerts > 0 && this.ribbonVbo != null) {
         drawOverlayVbo(this.ribbonVbo, shader, frame, ctx, true, 0.0F, overlay.dominantForm01, 1.05F, NightfallShaders.vfxInkFlameTexId());
         drew = true;
      }
      if (this.ringVerts > 0 && this.ringVbo != null) {
         drawOverlayVbo(this.ringVbo, shader, frame, ctx, true, 1.0F, overlay.dominantForm01, 1.00F, NightfallShaders.vfxRuneRingTexId());
         drew = true;
      }
      return drew;
   }

   boolean renderHdr(NightfallDragonVfxOverlay overlay, FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = NightfallShaders.inkVfxHdr;
      if (shader == null || !overlay.hasActiveWork()) {
         return false;
      }
      int seq = ctx.frameCounter();
      if (this.renderedHdrSeq == seq) {
         return false;
      }
      this.renderedHdrSeq = seq;
      rebuildVbosIfNeeded(overlay, frame, seq);
      boolean drew = false;
      float hdrBoost = overlay.dominantSurge ? 1.38F : 1.12F;
      if (this.ribbonVerts > 0 && this.ribbonVbo != null) {
         drawOverlayVbo(this.ribbonVbo, shader, frame, ctx, false, 0.0F, overlay.dominantForm01, hdrBoost, NightfallShaders.vfxInkFlameTexId());
         drew = true;
      }
      if (this.ringVerts > 0 && this.ringVbo != null) {
         drawOverlayVbo(this.ringVbo, shader, frame, ctx, false, 1.0F, overlay.dominantForm01, hdrBoost * 1.08F, NightfallShaders.vfxRuneRingTexId());
         drew = true;
      }
      if (this.boltVerts > 0 && this.boltVbo != null) {
         drawOverlayVbo(this.boltVbo, shader, frame, ctx, false, 2.0F, overlay.dominantForm01, hdrBoost * 1.25F, NightfallShaders.vfxLightningTexId());
         drew = true;
      }
      return drew;
   }

   private void rebuildVbosIfNeeded(NightfallDragonVfxOverlay overlay, FxFrame frame, int frameSeq) {
      if (this.builtFrameSeq == frameSeq) {
         return;
      }
      this.builtFrameSeq = frameSeq;
      this.ribbonVerts = 0;
      this.ringVerts = 0;
      this.boltVerts = 0;

      // 1. Mode 0: 螺旋龙气绸带 + 24 帧眼/角/须/尾/翼水墨尾迹丝带
      this.ribbonBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
      try {
         for (int s = 0; s < overlay.helixCount; s++) {
            this.ribbonVerts += emitHelixRibbon(this.ribbonBuffer, overlay.helices[s]);
         }
         for (NightfallDragonVfxOverlay.InkTrailSlot slot : overlay.trails) {
            if (slot.key != Integer.MIN_VALUE && slot.filled >= 2) {
               this.ribbonVerts += emitTrailRibbon(this.ribbonBuffer, slot, frame.camera);
            }
         }
      } finally {
         BufferBuilder.RenderedBuffer rendered = this.ribbonBuffer.endOrDiscardIfEmpty();
         if (rendered != null && this.ribbonVerts > 0) {
            if (this.ribbonVbo == null) {
               this.ribbonVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            }
            this.ribbonVbo.bind();
            this.ribbonVbo.upload(rendered);
            VertexBuffer.unbind();
         } else if (rendered != null) {
            rendered.release();
         }
      }

      // 2. Mode 1: 古龙篆纹气环
      this.ringBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
      try {
         float pt = frame.partialTick;
         for (NightfallDragonVfxOverlay.QiRingSlot r : overlay.rings) {
            if (!r.active) {
               continue;
            }
            float t = (r.age + pt) / (float)Math.max(1, r.maxAge);
            if (t >= 1.0F) {
               continue;
            }
            float ease = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
            float rad = Mth.lerp(ease, r.rStart, r.rEnd);
            float fadeIn = Mth.clamp(t * 5.0F, 0.0F, 1.0F);
            float fadeOut = 1.0F - Mth.clamp((t - 0.35F) / 0.65F, 0.0F, 1.0F);
            float a = r.alpha * fadeIn * fadeOut;
            if (a <= 0.015F) {
               continue;
            }
            float cx = (float)(r.cx - frame.camera.x);
            float cy = (float)(r.cy - frame.camera.y);
            float cz = (float)(r.cz - frame.camera.z);
            this.tmpTang.set(r.nx, r.ny, r.nz);
            buildOrthoBasis(this.tmpTang, this.tmpU, this.tmpV);
            float ux = this.tmpU.x * rad, uy = this.tmpU.y * rad, uz = this.tmpU.z * rad;
            float vx = this.tmpV.x * rad, vy = this.tmpV.y * rad, vz = this.tmpV.z * rad;
            putQuad(
               this.ringBuffer,
               cx - ux - vx, cy - uy - vy, cz - uz - vz, -1.0F, -1.0F,
               cx + ux - vx, cy + uy - vy, cz + uz - vz, 1.0F, -1.0F,
               cx + ux + vx, cy + uy + vy, cz + uz + vz, 1.0F, 1.0F,
               cx - ux + vx, cy - uy + vy, cz - uz + vz, -1.0F, 1.0F,
               r.goldBias, 1.0F - t, r.seed01, a
            );
            this.ringVerts += 6;
         }
      } finally {
         BufferBuilder.RenderedBuffer rendered = this.ringBuffer.endOrDiscardIfEmpty();
         if (rendered != null && this.ringVerts > 0) {
            if (this.ringVbo == null) {
               this.ringVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            }
            this.ringVbo.bind();
            this.ringVbo.upload(rendered);
            VertexBuffer.unbind();
         } else if (rendered != null) {
            rendered.release();
         }
      }

      // 3. Mode 2: 3D 锯齿分叉紫金雷电弧
      this.boltBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
      try {
         float pt = frame.partialTick;
         for (NightfallDragonVfxOverlay.BoltSlot b : overlay.bolts) {
            if (!b.active) {
               continue;
            }
            float t = (b.age + pt) / (float)Math.max(1, b.maxAge);
            if (t >= 1.0F) {
               continue;
            }
            float a = b.alpha * (1.0F - t * t);
            if (a <= 0.02F) {
               continue;
            }
            float v0 = b.rowIndex * 0.25F + 0.015F;
            float v1 = (b.rowIndex + 1) * 0.25F - 0.015F;
            this.boltVerts += emitBoltStrip(this.boltBuffer, b.mx, b.my, b.mz, NightfallDragonVfxOverlay.BOLT_NODES,
               frame.camera, b.width, v0, v1, b.goldBias, b.seed01, a);
            if (b.hasBranch) {
               int brRow = (b.rowIndex + 1) & 3;
               float bv0 = brRow * 0.25F + 0.015F;
               float bv1 = (brRow + 1) * 0.25F - 0.015F;
               this.boltVerts += emitBoltStrip(this.boltBuffer, b.bx, b.by, b.bz, NightfallDragonVfxOverlay.BRANCH_NODES,
                  frame.camera, b.width * 0.65F, bv0, bv1, b.goldBias, (b.seed01 + 0.37F) % 1.0F, a * 0.85F);
            }
         }
      } finally {
         BufferBuilder.RenderedBuffer rendered = this.boltBuffer.endOrDiscardIfEmpty();
         if (rendered != null && this.boltVerts > 0) {
            if (this.boltVbo == null) {
               this.boltVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            }
            this.boltVbo.bind();
            this.boltVbo.upload(rendered);
            VertexBuffer.unbind();
         } else if (rendered != null) {
            rendered.release();
         }
      }
   }

   private int emitHelixRibbon(BufferBuilder buf, NightfallDragonVfxOverlay.HelixStrand s) {
      int n = s.count;
      if (n < 2) {
         return 0;
      }
      int verts = 0;
      float prevLx = 0.0F, prevLy = 0.0F, prevLz = 0.0F;
      float prevRx = 0.0F, prevRy = 0.0F, prevRz = 0.0F;
      float prevU = 0.0F, prevA = 0.0F;

      for (int i = 0; i < n; i++) {
         float u = (float)i / (float)(n - 1);
         float px = s.rx[i], py = s.ry[i], pz = s.rz[i];
         if (i == 0) {
            this.tmpTang.set(s.rx[1] - px, s.ry[1] - py, s.rz[1] - pz);
         } else if (i == n - 1) {
            this.tmpTang.set(px - s.rx[n - 2], py - s.ry[n - 2], pz - s.rz[n - 2]);
         } else {
            this.tmpTang.set(s.rx[i + 1] - s.rx[i - 1], s.ry[i + 1] - s.ry[i - 1], s.rz[i + 1] - s.rz[i - 1]);
         }
         computeCameraRibbonSide(px, py, pz, this.tmpTang, this.tmpSide);
         float wEnv = 0.42F + 0.72F * Mth.sin(u * (float)Math.PI);
         float hw = s.halfWidth * wEnv;
         float lx = px - this.tmpSide.x * hw, ly = py - this.tmpSide.y * hw, lz = pz - this.tmpSide.z * hw;
         float rx = px + this.tmpSide.x * hw, ry = py + this.tmpSide.y * hw, rz = pz + this.tmpSide.z * hw;
         float a = s.alpha * (0.35F + 0.65F * Mth.sin(u * (float)Math.PI));

         if (i > 0) {
            putRibbonSegment(buf, prevLx, prevLy, prevLz, prevRx, prevRy, prevRz, prevU, prevA,
               lx, ly, lz, rx, ry, rz, u, a, s.goldBias, s.speedFactor, s.seed01);
            verts += 6;
         }
         prevLx = lx; prevLy = ly; prevLz = lz;
         prevRx = rx; prevRy = ry; prevRz = rz;
         prevU = u; prevA = a;
      }
      return verts;
   }

   private int emitTrailRibbon(BufferBuilder buf, NightfallDragonVfxOverlay.InkTrailSlot slot, Vec3 cam) {
      int n = slot.filled;
      int oldestIdx = (slot.head - n + NightfallDragonVfxOverlay.TRAIL_HISTORY) % NightfallDragonVfxOverlay.TRAIL_HISTORY;
      int verts = 0;
      float prevLx = 0.0F, prevLy = 0.0F, prevLz = 0.0F;
      float prevRx = 0.0F, prevRy = 0.0F, prevRz = 0.0F;
      float prevU = 0.0F, prevA = 0.0F;

      for (int i = 0; i < n; i++) {
         int idx = (oldestIdx + i) % NightfallDragonVfxOverlay.TRAIL_HISTORY;
         float px = (float)(slot.x[idx] - cam.x);
         float py = (float)(slot.y[idx] - cam.y);
         float pz = (float)(slot.z[idx] - cam.z);

         int idxPrev = (oldestIdx + Math.max(0, i - 1)) % NightfallDragonVfxOverlay.TRAIL_HISTORY;
         int idxNext = (oldestIdx + Math.min(n - 1, i + 1)) % NightfallDragonVfxOverlay.TRAIL_HISTORY;
         this.tmpTang.set(
            (float)(slot.x[idxNext] - slot.x[idxPrev]),
            (float)(slot.y[idxNext] - slot.y[idxPrev]),
            (float)(slot.z[idxNext] - slot.z[idxPrev])
         );
         computeCameraRibbonSide(px, py, pz, this.tmpTang, this.tmpSide);

         float u = (float)i / (float)(n - 1);
         float hw = Mth.lerp(u, slot.tailWidth, slot.headWidth);
         float a = slot.alpha * Mth.sqrt(u);
         float lx = px - this.tmpSide.x * hw, ly = py - this.tmpSide.y * hw, lz = pz - this.tmpSide.z * hw;
         float rx = px + this.tmpSide.x * hw, ry = py + this.tmpSide.y * hw, rz = pz + this.tmpSide.z * hw;

         if (i > 0) {
            putRibbonSegment(buf, prevLx, prevLy, prevLz, prevRx, prevRy, prevRz, prevU, prevA,
               lx, ly, lz, rx, ry, rz, u, a, slot.goldBias, slot.speedFactor, slot.seed01);
            verts += 6;
         }
         prevLx = lx; prevLy = ly; prevLz = lz;
         prevRx = rx; prevRy = ry; prevRz = rz;
         prevU = u; prevA = a;
      }
      return verts;
   }

   private int emitBoltStrip(
      BufferBuilder buf, double[] xs, double[] ys, double[] zs, int count, Vec3 cam,
      float halfWidth, float v0, float v1, float goldBias, float seed01, float alpha
   ) {
      int verts = 0;
      float prevLx = 0.0F, prevLy = 0.0F, prevLz = 0.0F;
      float prevRx = 0.0F, prevRy = 0.0F, prevRz = 0.0F;
      float prevU = 0.0F;

      for (int i = 0; i < count; i++) {
         float px = (float)(xs[i] - cam.x);
         float py = (float)(ys[i] - cam.y);
         float pz = (float)(zs[i] - cam.z);
         int i0 = Math.max(0, i - 1);
         int i1 = Math.min(count - 1, i + 1);
         this.tmpTang.set((float)(xs[i1] - xs[i0]), (float)(ys[i1] - ys[i0]), (float)(zs[i1] - zs[i0]));
         computeCameraRibbonSide(px, py, pz, this.tmpTang, this.tmpSide);

         float u = (float)i / (float)(count - 1);
         float hw = halfWidth * (0.55F + 0.55F * Mth.sin(u * (float)Math.PI));
         float lx = px - this.tmpSide.x * hw, ly = py - this.tmpSide.y * hw, lz = pz - this.tmpSide.z * hw;
         float rx = px + this.tmpSide.x * hw, ry = py + this.tmpSide.y * hw, rz = pz + this.tmpSide.z * hw;

         if (i > 0) {
            putQuad(buf,
               prevLx, prevLy, prevLz, prevU, v0,
               prevRx, prevRy, prevRz, prevU, v1,
               rx, ry, rz, u, v1,
               lx, ly, lz, u, v0,
               goldBias, 1.0F, seed01, alpha
            );
            verts += 6;
         }
         prevLx = lx; prevLy = ly; prevLz = lz;
         prevRx = rx; prevRy = ry; prevRz = rz;
         prevU = u;
      }
      return verts;
   }

   static void drawOverlayVbo(
      VertexBuffer vbo, ShaderInstance shader,
      FxFrame frame, EnginePipeline.RenderContext ctx,
      boolean bodyPass, float mode, float form01, float gain, int sampler1TexId
   ) {
      if (sampler1TexId <= 0) {
         return;
      }
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      GlGuard.syncBlendCache();
      RenderSystem.enableBlend();
      if (bodyPass) {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      } else {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);
      }

      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("VfxMeta").set(mode, form01, gain, ctx.noise3dTex() > 0 ? 1.0F : 0.0F);
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", sampler1TexId);

      vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
   }

   private static void putRibbonSegment(
      BufferBuilder buf,
      float lx0, float ly0, float lz0, float rx0, float ry0, float rz0, float u0, float a0,
      float lx1, float ly1, float lz1, float rx1, float ry1, float rz1, float u1, float a1,
      float r, float g, float b
   ) {
      buf.vertex(lx0, ly0, lz0).color(r, g, b, a0).uv(u0, 0.0F).endVertex();
      buf.vertex(rx0, ry0, rz0).color(r, g, b, a0).uv(u0, 1.0F).endVertex();
      buf.vertex(rx1, ry1, rz1).color(r, g, b, a1).uv(u1, 1.0F).endVertex();

      buf.vertex(lx0, ly0, lz0).color(r, g, b, a0).uv(u0, 0.0F).endVertex();
      buf.vertex(rx1, ry1, rz1).color(r, g, b, a1).uv(u1, 1.0F).endVertex();
      buf.vertex(lx1, ly1, lz1).color(r, g, b, a1).uv(u1, 0.0F).endVertex();
   }

   static void putQuad(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float x3, float y3, float z3, float u3, float v3,
      float r, float g, float b, float a
   ) {
      buf.vertex(x0, y0, z0).color(r, g, b, a).uv(u0, v0).endVertex();
      buf.vertex(x1, y1, z1).color(r, g, b, a).uv(u1, v1).endVertex();
      buf.vertex(x2, y2, z2).color(r, g, b, a).uv(u2, v2).endVertex();

      buf.vertex(x0, y0, z0).color(r, g, b, a).uv(u0, v0).endVertex();
      buf.vertex(x2, y2, z2).color(r, g, b, a).uv(u2, v2).endVertex();
      buf.vertex(x3, y3, z3).color(r, g, b, a).uv(u3, v3).endVertex();
   }

   private void computeCameraRibbonSide(float px, float py, float pz, Vector3f tang, Vector3f outSide) {
      this.tmpA.set(-px, -py, -pz);
      if (this.tmpA.lengthSquared() < 1.0E-6F) {
         this.tmpA.set(0.0F, 0.0F, 1.0F);
      }
      this.tmpB.set(tang);
      if (this.tmpB.lengthSquared() < 1.0E-6F) {
         this.tmpB.set(0.0F, 1.0F, 0.0F);
      }
      outSide.set(this.tmpB).cross(this.tmpA);
      float l2 = outSide.lengthSquared();
      if (l2 < 1.0E-8F) {
         outSide.set(0.0F, 1.0F, 0.0F).cross(this.tmpB);
         l2 = outSide.lengthSquared();
      }
      if (l2 > 1.0E-8F) {
         outSide.mul(1.0F / Mth.sqrt(l2));
      } else {
         outSide.set(1.0F, 0.0F, 0.0F);
      }
   }

   static void buildOrthoBasis(Vector3f axis, Vector3f outU, Vector3f outV) {
      if (Math.abs(axis.y) < 0.92F) {
         outU.set(0.0F, 1.0F, 0.0F).cross(axis);
      } else {
         outU.set(1.0F, 0.0F, 0.0F).cross(axis);
      }
      float ul = outU.lengthSquared();
      if (ul > 1.0E-8F) {
         outU.mul(1.0F / Mth.sqrt(ul));
      } else {
         outU.set(1.0F, 0.0F, 0.0F);
      }
      outV.set(axis).cross(outU);
      float vl = outV.lengthSquared();
      if (vl > 1.0E-8F) {
         outV.mul(1.0F / Mth.sqrt(vl));
      } else {
         outV.set(0.0F, 0.0F, 1.0F);
      }
   }
}
