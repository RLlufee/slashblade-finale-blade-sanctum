package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.causality;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.FxMath;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.EntityMeshCapture;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃 SE 3「因果坍缩·时空裂痕」喉心真皮肤 3D 潮汐拉丝吞噬渲染器。
 * <p>
 * 彻底淘汰旧版无贴图紫色剪影块，直接消费 {@link EntityMeshCapture.CapturedMesh} 真实生物皮肤网格：
 * <ol>
 *   <li><b>第 1 拍（0..3.5t 脊线错位剪裂）</b>：按宿主裂痕三维坐标系将真实生物躯壳沿裂口脊线左右错开，切缝燃起冰青→恒星白锐锋；</li>
 *   <li><b>第 2 拍（2.0..12.8t 潮汐拉丝压扁吸入）</b>：大面片零 GC 自动 4 瓣细分，躯壳沿法向与横向急剧压薄成刃片、
 *       沿裂口长轴潮汐拉长（Spaghettification）并螺旋扭入 {@code -faceNormal} 深度腔室，经共享 D24 硬件深度被镜廊真实吞没；</li>
 *   <li><b>第 3 拍（6.5..14.5t 有机烧蚀归零）</b>：由裂口中心向外缘逐像素燃起冷青/极克制洋红烧蚀前沿彻底抹除（蓝图域自动切 100% 纯黑瓷白 CAD）。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusCausalityDevourRenderer {
   private static final int MAX_SKIN_BATCHES = 24;
   private static final float SUBDIV_EDGE_SQR = 0.14F * 0.14F;

   private static final class SkinBatch {
      @Nullable final ResourceLocation skinTex;
      @Nullable ByteBufferBuilder memory;
      @Nullable BufferBuilder builder;
      @Nullable VertexBuffer vbo;
      int vertCount;
      boolean building;

      SkinBatch(@Nullable ResourceLocation skinTex) {
         this.skinTex = skinTex;
      }

      void begin() {
         this.discard();
         if (this.memory == null) this.memory = new ByteBufferBuilder(131072);
         this.builder = new BufferBuilder(this.memory, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         this.building = true;
         this.vertCount = 0;
      }

      void upload() {
         if (!this.building) {
            return;
         }
         this.building = false;
         MeshData rendered = this.builder != null ? this.builder.build() : null;
         this.builder = null;
         if (rendered == null) {
            this.vertCount = 0;
            return;
         }
         if (this.vbo == null) {
            this.vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
         }
         this.vbo.bind();
         this.vbo.upload(rendered);
         VertexBuffer.unbind();
      }

      void discard() {
         if (this.building) {
            this.building = false;
            if (this.builder != null) {
               try {
                  MeshData rendered = this.builder.build();
                  if (rendered != null) rendered.close();
               } catch (Throwable ignored) {}
               this.builder = null;
            }
         }
         this.vertCount = 0;
      }

      void destroy() {
         this.discard();
         if (this.vbo != null) {
            this.vbo.close();
            this.vbo = null;
         }
         if (this.memory != null) {
            this.memory.close();
            this.memory = null;
         }
      }
   }

   private final List<SkinBatch> skinBatches = new ArrayList<>(8);
   private int activeBatchCount;

   private final Vector3f v0 = new Vector3f();
   private final Vector3f v1 = new Vector3f();
   private final Vector3f v2 = new Vector3f();
   private final Vector3f m01 = new Vector3f();
   private final Vector3f m12 = new Vector3f();
   private final Vector3f m20 = new Vector3f();
   private final Vector3f nOut = new Vector3f();
   private final Vector3f tmpFwd = new Vector3f();
   private final Vector3f tmpAcross = new Vector3f();

   public void beginFrame() {
      this.activeBatchCount = 0;
      for (int i = 0; i < this.skinBatches.size(); i++) {
         this.skinBatches.get(i).discard();
      }
   }

   @Nullable
   private SkinBatch acquireSkinBatch(@Nullable ResourceLocation skinTex) {
      for (int i = 0; i < this.activeBatchCount; i++) {
         SkinBatch b = this.skinBatches.get(i);
         if ((b.skinTex == null && skinTex == null) || (b.skinTex != null && b.skinTex.equals(skinTex))) {
            return b;
         }
      }
      if (this.activeBatchCount < MAX_SKIN_BATCHES) {
         SkinBatch batch;
         if (this.activeBatchCount < this.skinBatches.size()) {
            SkinBatch old = this.skinBatches.get(this.activeBatchCount);
            if ((old.skinTex == null && skinTex == null) || (old.skinTex != null && old.skinTex.equals(skinTex))) {
               batch = old;
            } else {
               old.destroy();
               batch = new SkinBatch(skinTex);
               this.skinBatches.set(this.activeBatchCount, batch);
            }
         } else {
            batch = new SkinBatch(skinTex);
            this.skinBatches.add(batch);
         }
         batch.begin();
         this.activeBatchCount++;
         return batch;
      }
      return skinTex != null ? null : this.skinBatches.get(0);
   }

   void addDevourBurst(
      FxFrame frame,
      TerminusCausalityNode.DevourBurst burst,
      float localAge,
      float blueprintMix,
      float globalAlpha
   ) {
      EntityMeshCapture.CapturedMesh mesh = burst.capturedMesh;
      if (mesh == null || mesh.triCount <= 0 || localAge < 0.0F || localAge > 14.5F || globalAlpha <= 0.004F) {
         return;
      }

      float fade = (1.0F - FxMath.window(localAge, 11.2F, 14.5F)) * globalAlpha;
      float spineScale = TerminusCausalityHelper.devourSpineStretch(localAge);
      if (fade <= 0.008F || spineScale <= 0.012F) {
         return;
      }

      float moveK = FxMath.easeOutCubic(FxMath.window(localAge, 0.0F, 5.2F));
      Vec3 curCenterWorld = burst.targetCenter.lerp(burst.scarCenter, moveK);
      float rcx = (float)(curCenterWorld.x - frame.camera.x);
      float rcy = (float)(curCenterWorld.y - frame.camera.y);
      float rcz = (float)(curCenterWorld.z - frame.camera.z);
      if (rcx * rcx + rcy * rcy + rcz * rcz > 145.0F * 145.0F) {
         return;
      }

      // 令面法线面向相机，使 depthPush 始终把生物沿 -tmpFwd 推入深渊镜廊腔室被硬件 D24 吞没
      this.tmpFwd.set(burst.faceNormal);
      this.tmpAcross.set(burst.across);
      if (-(rcx * this.tmpFwd.x + rcy * this.tmpFwd.y + rcz * this.tmpFwd.z) < 0.0F) {
         this.tmpFwd.negate();
         this.tmpAcross.negate();
      }

      float depthPush = TerminusCausalityHelper.devourDepthPush(localAge) * burst.visualScale;
      float anchorX = rcx - this.tmpFwd.x * depthPush;
      float anchorY = rcy - this.tmpFwd.y * depthPush;
      float anchorZ = rcz - this.tmpFwd.z * depthPush;

      float shearOpen = TerminusCausalityHelper.devourShearOpen(localAge);
      float flatten = TerminusCausalityHelper.devourFlattenScale(localAge);
      float stretch01 = Mth.clamp(1.0F - flatten, 0.0F, 1.0F);
      float dissolve01 = FxMath.window(localAge, 6.2F, 14.2F);
      float shearFlash01 = 1.0F - FxMath.window(localAge, 0.0F, 4.2F);
      float twistAmp = burst.spinSign * 2.45F * stretch01;
      float halfH = Math.max(0.42F, mesh.height * 0.5F);
      float centerOffsetY = mesh.height * 0.5F;
      float invHalfW2 = 1.0F / Math.max(0.05F, burst.entityWidth * burst.entityWidth * 0.18F);

      ResourceLocation skin = mesh.proxy ? null : mesh.textureLocation;
      SkinBatch batch = this.acquireSkinBatch(skin);
      int mode = (batch != null && skin != null) ? 1 : 0;
      if (batch == null) {
         batch = this.acquireSkinBatch(null);
      }
      if (batch == null) {
         return;
      }

      int bpByte = Mth.clamp(Math.round(blueprintMix * 255.0F), 0, 255);
      int stretchByte = Mth.clamp(Math.round(stretch01 * 255.0F), 0, 255);
      int alphaByte = Mth.clamp(Math.round(fade * 255.0F), 0, 255);
      int shearByte = Mth.clamp(Math.round(shearFlash01 * 255.0F), 0, 255);
      int dissolveByte = Mth.clamp(Math.round(dissolve01 * 255.0F), 0, 255);

      float[] pos = mesh.triPos;
      float[] uv = mesh.triUv;
      int[] hashes = mesh.cellHash;
      int triCount = mesh.triCount;
      BufferBuilder buf = batch.builder;

      for (int t = 0; t < triCount; t++) {
         int pBase = t * 9;
         int uBase = t * 6;
         float x0 = pos[pBase], y0 = pos[pBase + 1] - centerOffsetY, z0 = pos[pBase + 2];
         float x1 = pos[pBase + 3], y1 = pos[pBase + 4] - centerOffsetY, z1 = pos[pBase + 5];
         float x2 = pos[pBase + 6], y2 = pos[pBase + 7] - centerOffsetY, z2 = pos[pBase + 8];

         float cx = (x0 + x1 + x2) * (1.0F / 3.0F);
         float cy = (y0 + y1 + y2) * (1.0F / 3.0F);
         float cz = (z0 + z1 + z2) * (1.0F / 3.0F);
         float cAcross = cx * this.tmpAcross.x + cy * this.tmpAcross.y + cz * this.tmpAcross.z;
         float slitProx = (float)Math.exp(-(cAcross * cAcross) * invHalfW2);

         int slitByte = Mth.clamp(Math.round(slitProx * 255.0F), 0, 255);
         int cellByte = (hashes[t] & 255);

         // 检查是否属于大块面（如僵尸躯干/头部）：若是则零 GC 执行 4 瓣中点细分令潮汐拉丝曲线丝滑自然
         float e01 = distSqr(x0, y0, z0, x1, y1, z1);
         float e12 = distSqr(x1, y1, z1, x2, y2, z2);
         float e20 = distSqr(x2, y2, z2, x0, y0, z0);
         boolean subdiv = (e01 > SUBDIV_EDGE_SQR || e12 > SUBDIV_EDGE_SQR || e20 > SUBDIV_EDGE_SQR) && triCount < 900;

         if (!subdiv) {
            this.deformPoint(x0, y0, z0, burst, halfH, spineScale, flatten, twistAmp, shearOpen, anchorX, anchorY, anchorZ, this.v0);
            this.deformPoint(x1, y1, z1, burst, halfH, spineScale, flatten, twistAmp, shearOpen, anchorX, anchorY, anchorZ, this.v1);
            this.deformPoint(x2, y2, z2, burst, halfH, spineScale, flatten, twistAmp, shearOpen, anchorX, anchorY, anchorZ, this.v2);
            this.emitTriangle(buf, this.v0, uv[uBase], uv[uBase + 1], this.v1, uv[uBase + 2], uv[uBase + 3], this.v2, uv[uBase + 4], uv[uBase + 5],
               slitByte, stretchByte, bpByte, alphaByte, mode, cellByte, shearByte, dissolveByte);
            batch.vertCount += 3;
         } else {
            float mx01 = (x0 + x1) * 0.5F, my01 = (y0 + y1) * 0.5F, mz01 = (z0 + z1) * 0.5F;
            float mx12 = (x1 + x2) * 0.5F, my12 = (y1 + y2) * 0.5F, mz12 = (z1 + z2) * 0.5F;
            float mx20 = (x2 + x0) * 0.5F, my20 = (y2 + y0) * 0.5F, mz20 = (z2 + z0) * 0.5F;
            float mu01 = (uv[uBase] + uv[uBase + 2]) * 0.5F, mv01 = (uv[uBase + 1] + uv[uBase + 3]) * 0.5F;
            float mu12 = (uv[uBase + 2] + uv[uBase + 4]) * 0.5F, mv12 = (uv[uBase + 3] + uv[uBase + 5]) * 0.5F;
            float mu20 = (uv[uBase + 4] + uv[uBase]) * 0.5F, mv20 = (uv[uBase + 5] + uv[uBase + 1]) * 0.5F;

            this.deformPoint(x0, y0, z0, burst, halfH, spineScale, flatten, twistAmp, shearOpen, anchorX, anchorY, anchorZ, this.v0);
            this.deformPoint(x1, y1, z1, burst, halfH, spineScale, flatten, twistAmp, shearOpen, anchorX, anchorY, anchorZ, this.v1);
            this.deformPoint(x2, y2, z2, burst, halfH, spineScale, flatten, twistAmp, shearOpen, anchorX, anchorY, anchorZ, this.v2);
            this.deformPoint(mx01, my01, mz01, burst, halfH, spineScale, flatten, twistAmp, shearOpen, anchorX, anchorY, anchorZ, this.m01);
            this.deformPoint(mx12, my12, mz12, burst, halfH, spineScale, flatten, twistAmp, shearOpen, anchorX, anchorY, anchorZ, this.m12);
            this.deformPoint(mx20, my20, mz20, burst, halfH, spineScale, flatten, twistAmp, shearOpen, anchorX, anchorY, anchorZ, this.m20);

            this.emitTriangle(buf, this.v0, uv[uBase], uv[uBase + 1], this.m01, mu01, mv01, this.m20, mu20, mv20,
               slitByte, stretchByte, bpByte, alphaByte, mode, cellByte, shearByte, dissolveByte);
            this.emitTriangle(buf, this.m01, mu01, mv01, this.v1, uv[uBase + 2], uv[uBase + 3], this.m12, mu12, mv12,
               slitByte, stretchByte, bpByte, alphaByte, mode, cellByte, shearByte, dissolveByte);
            this.emitTriangle(buf, this.m20, mu20, mv20, this.m12, mu12, mv12, this.v2, uv[uBase + 4], uv[uBase + 5],
               slitByte, stretchByte, bpByte, alphaByte, mode, cellByte, shearByte, dissolveByte);
            this.emitTriangle(buf, this.m01, mu01, mv01, this.m12, mu12, mv12, this.m20, mu20, mv20,
               slitByte, stretchByte, bpByte, alphaByte, mode, cellByte, shearByte, dissolveByte);
            batch.vertCount += 12;
         }
      }
   }

   private void deformPoint(
      float lx, float ly, float lz,
      TerminusCausalityNode.DevourBurst burst,
      float halfH, float spineScale, float flatten, float twistAmp, float shearOpen,
      float anchorX, float anchorY, float anchorZ,
      Vector3f out
   ) {
      float uSpine = lx * burst.spine.x + ly * burst.spine.y + lz * burst.spine.z;
      float uAcross = lx * this.tmpAcross.x + ly * this.tmpAcross.y + lz * this.tmpAcross.z;
      float uFace = lx * this.tmpFwd.x + ly * this.tmpFwd.y + lz * this.tmpFwd.z;

      float ny = Mth.clamp(uSpine / halfH, -1.5F, 1.5F);
      float stretch01 = Mth.clamp(1.0F - flatten, 0.0F, 1.0F);
      // 严格按顶点连续潮汐场变形（绝不按三角形质心撕成飘浮碎砖！）：
      // 下半身与腰腹承受更猛烈的黑洞喉心收束与深渊抽吸，上端头部尚存辨识度并顺势拧入裂口！
      float funnel = FxMath.clamp01(0.62F - ny * 0.42F);
      float waistPinch = Mth.lerp(stretch01 * (0.45F + 0.55F * funnel), 1.0F, 0.14F);
      // 极平滑 S 型脊线错位（只在第 1 拍显现刃切，随后融成整股流线螺旋吸入束）
      float smoothSide = (float)Math.tanh(uAcross * 5.2);
      float smoothShear = smoothSide * 0.14F * shearOpen * (1.0F - 0.65F * stretch01) * burst.visualScale;
      float ang = twistAmp * (ny + 0.35F * funnel * ny);
      float cs = (float)Math.cos(ang);
      float sn = (float)Math.sin(ang);
      float rotAcross = uAcross * cs - uFace * sn;
      float rotFace = uAcross * sn + uFace * cs;

      float jagConform = TerminusCausalityHelper.evalRiftJag(Mth.clamp(ny * 0.72F, -1.0F, 1.0F), burst.seedPhase)
         * burst.scarHalfH * stretch01 * 0.88F;
      float throatSuction = (0.18F + 0.82F * funnel) * stretch01 * 0.62F * burst.visualScale;

      float finalSpine = uSpine * spineScale + smoothShear;
      float finalAcross = rotAcross * flatten * waistPinch + jagConform;
      float finalFace = rotFace * (flatten * waistPinch * 0.65F) - throatSuction + (1.0F - funnel) * 0.24F * (1.0F - stretch01);

      out.set(anchorX, anchorY, anchorZ)
         .fma(finalSpine, burst.spine)
         .fma(finalAcross, this.tmpAcross)
         .fma(finalFace, this.tmpFwd);
   }

   private void emitTriangle(
      BufferBuilder buf,
      Vector3f a, float ua, float va,
      Vector3f b, float ub, float vb,
      Vector3f c, float uc, float vc,
      int r, int g, int bl, int al, int mode, int cellByte, int shearByte, int dissolveByte
   ) {
      float e1x = b.x - a.x, e1y = b.y - a.y, e1z = b.z - a.z;
      float e2x = c.x - a.x, e2y = c.y - a.y, e2z = c.z - a.z;
      this.nOut.set(e1y * e2z - e1z * e2y, e1z * e2x - e1x * e2z, e1x * e2y - e1y * e2x);
      if (this.nOut.lengthSquared() > 1.0E-8F) {
         this.nOut.normalize();
      } else {
         this.nOut.set(0.0F, 1.0F, 0.0F);
      }
      buf.addVertex(a.x, a.y, a.z).setColor(r, g, bl, al).setUv(ua, va).setUv1(mode, cellByte).setUv2(shearByte, dissolveByte).setNormal(this.nOut.x, this.nOut.y, this.nOut.z);
      buf.addVertex(b.x, b.y, b.z).setColor(r, g, bl, al).setUv(ub, vb).setUv1(mode, cellByte).setUv2(shearByte, dissolveByte).setNormal(this.nOut.x, this.nOut.y, this.nOut.z);
      buf.addVertex(c.x, c.y, c.z).setColor(r, g, bl, al).setUv(uc, vc).setUv1(mode, cellByte).setUv2(shearByte, dissolveByte).setNormal(this.nOut.x, this.nOut.y, this.nOut.z);
   }

   private static float distSqr(float ax, float ay, float az, float bx, float by, float bz) {
      float dx = ax - bx, dy = ay - by, dz = az - bz;
      return dx * dx + dy * dy + dz * dz;
   }

   public boolean uploadFrame() {
      boolean any = false;
      for (int i = 0; i < this.activeBatchCount; i++) {
         SkinBatch batch = this.skinBatches.get(i);
         batch.upload();
         if (batch.vertCount > 0 && batch.vbo != null) {
            any = true;
         }
      }
      return any;
   }

   public boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return this.drawInternal(TerminusShaders.causalityDevourBody, frame, ctx, true);
   }

   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return this.drawInternal(TerminusShaders.causalityDevourHdr, frame, ctx, false);
   }

   private boolean drawInternal(@Nullable ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx, boolean bodyPass) {
      if (shader == null || this.activeBatchCount <= 0) {
         return false;
      }
      boolean hasAny = false;
      for (int i = 0; i < this.activeBatchCount; i++) {
         if (this.skinBatches.get(i).vertCount > 0 && this.skinBatches.get(i).vbo != null) {
            hasAny = true;
            break;
         }
      }
      if (!hasAny) {
         return false;
      }

      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(bodyPass);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      if (bodyPass) {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      } else {
         RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      }

      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      shader.setSampler("Sampler0", ctx.depthTex());

      Minecraft mc = Minecraft.getInstance();
      boolean drew = false;
      for (int i = 0; i < this.activeBatchCount; i++) {
         SkinBatch batch = this.skinBatches.get(i);
         if (batch.vertCount <= 0 || batch.vbo == null) {
            continue;
         }
         int skinId = ctx.blueNoiseTex();
         float hasSkin = 0.0F;
         if (batch.skinTex != null && mc != null) {
            AbstractTexture tex = mc.getTextureManager().getTexture(batch.skinTex);
            if (tex != null && tex.getId() > 0) {
               skinId = tex.getId();
               hasSkin = 1.0F;
            }
         }
         shader.setSampler("Sampler1", skinId);
         shader.safeGetUniform("EntityMeta").set(ctx.noise3dTex() > 0 ? 1.0F : 0.0F, hasSkin, 0.0F, 0.0F);
         batch.vbo.bind();
         shader.apply();
         try {
            EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
            batch.vbo.draw();
            drew = true;
         } finally {
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
            shader.clear();
            VertexBuffer.unbind();
         }
      }

      RenderSystem.depthMask(false);
      RenderSystem.disableDepthTest();
      return drew;
   }

   public void destroy() {
      for (int i = 0; i < this.skinBatches.size(); i++) {
         this.skinBatches.get(i).destroy();
      }
      this.skinBatches.clear();
      this.activeBatchCount = 0;
   }
}
