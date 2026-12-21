package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.world_rift;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.MeshPlaneSlicer;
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
 * 湮灭之刃 SE 2「裂界·因果伤痕（神威）」活体真 3D 实时对数螺旋绞拧 & Voronoi 碎解吞噬渲染器。
 * <p>
 * 彻底淘汰旧版 2D 屏幕 UV 假扭与无皮肤单色纸片，统一支持两条高精度 3D 演化链路：
 * <ol>
 *   <li><b>独立单链模式（完整 {@link EntityMeshCapture.CapturedMesh}）</b>：
 *       {@code 0..SNAP_TICK} 期间对真实生物皮肤 3D 网格施加非线性腰部收束、上下反向麻花暴拧与体表 Voronoi 龟裂纹；
 *       抵达 {@code SNAP_TICK} 瞬间沿 {@code cellCenter} 3D Voronoi 晶胞整体爆裂为几十块真皮立体残块，
 *       短促外崩后沿 3D 对数螺旋拉丝翻滚，最终被写入共享 D24 硬件深度的漆黑事件视界球真实吞没；</li>
 *   <li><b>断空联动模式（无损移交 {@link MeshPlaneSlicer.SplitMesh}）</b>：
 *       自断空劈开的两半精确错位姿态零跳变接管（保留实心深渊星海断面 Cap），两半沿相反旋向拧成双股螺旋麻花，
 *       随即同步爆碎为 Voronoi 残块被神威奇点抽干。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusTwistedEntityRenderer {
   private static final int MAX_SKIN_BATCHES = 32;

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
                  if (rendered != null) {
                     rendered.close();
                  }
               } catch (Throwable ignored) {
               }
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

   private final List<SkinBatch> skinBatches = new ArrayList<>(12);
   private final SkinBatch capBatch = new SkinBatch(null);
   private int activeBatchCount;

   public TerminusTwistedEntityRenderer() {
   }

   public void beginFrame() {
      this.activeBatchCount = 0;
      for (int i = 0; i < this.skinBatches.size(); i++) {
         this.skinBatches.get(i).discard();
      }
      this.capBatch.begin();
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

   /**
    * 提交独立单链模式（或无断空移交回退）的活体 3D 螺旋暴拧 → Voronoi 晶胞碎解吞噬目标。
    */
   public void addTwistedMesh(
      FxFrame frame,
      EntityMeshCapture.CapturedMesh mesh,
      Vec3 feetPos,
      Vec3 vortexCenter,
      Vector3f axisN,
      Vector3f axisU,
      Vector3f axisV,
      float spinSign,
      float twistStrain,
      float shatterProg,
      float explodeEnv,
      float implodeProg,
      float bpMix,
      float alpha
   ) {
      if (mesh == null || mesh.triCount <= 0 || alpha <= 0.005F) {
         return;
      }
      ResourceLocation desiredSkin = mesh.proxy ? null : mesh.textureLocation;
      SkinBatch batch = this.acquireSkinBatch(desiredSkin);
      int mode;
      if (batch == null) {
         batch = this.acquireSkinBatch(null);
         mode = 0;
      } else {
         mode = (desiredSkin != null && batch.skinTex != null) ? 1 : 0;
      }
      if (batch == null) {
         return;
      }

      float cx = (float)(vortexCenter.x - frame.camera.x);
      float cy = (float)(vortexCenter.y - frame.camera.y);
      float cz = (float)(vortexCenter.z - frame.camera.z);
      float offX = (float)(feetPos.x - vortexCenter.x);
      float offY = (float)(feetPos.y - vortexCenter.y);
      float offZ = (float)(feetPos.z - vortexCenter.z);
      float halfH = Math.max(0.42F, mesh.height * 0.50F);

      // 活体段优雅且具张力的 3D 麻花旋卷（保持清晰人形轮廓同时腰腹深拧入涡），碎解段加速卷入纯黑视界
      float baseTwist = spinSign * (twistStrain * 3.85F + shatterProg * 5.20F);
      float globalSpin = spinSign * (twistStrain * 1.15F + implodeProg * implodeProg * 6.40F);
      float radialScale = Math.max(0.018F, (1.0F - implodeProg * 0.96F) * (1.0F - 0.24F * twistStrain));
      float verticalScale = Math.max(0.018F, (1.0F + 0.22F * Mth.sin(implodeProg * (float)Math.PI)) * (1.0F - implodeProg * implodeProg));

      int shatterByte = Mth.clamp(Math.round(shatterProg * 255.0F), 0, 255);
      int implodeByte = Mth.clamp(Math.round(implodeProg * 255.0F), 0, 255);
      float clampedStrain = Mth.clamp(twistStrain, 0.0F, 1.0F);
      float clampedBp = Mth.clamp(bpMix, 0.0F, 1.0F);
      float clampedAlpha = Mth.clamp(alpha, 0.0F, 1.0F);

      BufferBuilder buf = batch.builder;
      for (int t = 0; t < mesh.triCount; t++) {
         int p9 = t * 9;
         int p6 = t * 6;
         int p3 = t * 3;
         int cellH = mesh.cellHash[t];
         int hashByte = cellH & 0xFF;
         float h0 = (cellH & 0xFF) / 255.0F;
         float h1 = ((cellH >>> 8) & 0xFF) / 255.0F;
         float h2 = ((cellH >>> 16) & 0xFF) / 255.0F;

         float ccx = mesh.cellCenter[p3] + offX;
         float ccy = mesh.cellCenter[p3 + 1] + offY;
         float ccz = mesh.cellCenter[p3 + 2] + offZ;

         float rAx = h0 * 2.0F - 1.0F;
         float rAy = h1 * 2.0F - 1.0F;
         float rAz = h2 * 2.0F - 1.0F;
         float rLen = (float)Math.sqrt(rAx * rAx + rAy * rAy + rAz * rAz);
         if (rLen > 1.0E-4F) {
            rAx /= rLen; rAy /= rLen; rAz /= rLen;
         } else {
            rAx = 0.0F; rAy = 1.0F; rAz = 0.0F;
         }
         float cellTumble = shatterProg * (3.2F + 4.8F * h0) * spinSign;
         float cosT = Mth.cos(cellTumble);
         float sinT = Mth.sin(cellTumble);

         float cLen = (float)Math.sqrt(ccx * ccx + ccy * ccy + ccz * ccz);
         float invCLen = cLen > 1.0E-4F ? (1.0F / cLen) : 0.0F;
         // 收紧外崩半径并增强切向旋卷吸入，让暗曜碎块优雅紧凑地卷入纯黑视界而非漫天乱炸
         float burstMag = explodeEnv * (0.24F + 0.40F * h1) * Math.max(0.58F, mesh.width);
         float bx = (cLen > 1.0E-4F ? ccx * invCLen : rAx) * burstMag;
         float by = (cLen > 1.0E-4F ? ccy * invCLen : rAy) * burstMag;
         float bz = (cLen > 1.0E-4F ? ccz * invCLen : rAz) * burstMag;

         float cellLag = Mth.clamp(implodeProg * 1.18F - h2 * 0.18F, 0.0F, 1.0F);
         float cellRadial = Math.max(0.015F, (1.0F - cellLag * 0.96F));
         float cellOrbit = spinSign * (shatterProg * (1.8F + 2.6F * h0) + cellLag * cellLag * 5.2F);
         float cosO = Mth.cos(cellOrbit);
         float sinO = Mth.sin(cellOrbit);

         float baseCx = ccx + bx;
         float baseCy = ccy + by;
         float baseCz = ccz + bz;
         float orbCx = rotX(baseCx, baseCy, baseCz, axisN.x, axisN.y, axisN.z, cosO, sinO) * cellRadial;
         float orbCy = rotY(baseCx, baseCy, baseCz, axisN.x, axisN.y, axisN.z, cosO, sinO) * cellRadial;
         float orbCz = rotZ(baseCx, baseCy, baseCz, axisN.x, axisN.y, axisN.z, cosO, sinO) * cellRadial;

         float nx = mesh.triNorm[p3];
         float ny = mesh.triNorm[p3 + 1];
         float nz = mesh.triNorm[p3 + 2];

         float ax = mesh.triPos[p9] + offX, ay = mesh.triPos[p9 + 1] + offY, az = mesh.triPos[p9 + 2] + offZ;
         float bxP = mesh.triPos[p9 + 3] + offX, byP = mesh.triPos[p9 + 4] + offY, bzP = mesh.triPos[p9 + 5] + offZ;
         float cxP = mesh.triPos[p9 + 6] + offX, cyP = mesh.triPos[p9 + 7] + offY, czP = mesh.triPos[p9 + 8] + offZ;
         float ua = mesh.triUv[p6], va = mesh.triUv[p6 + 1];
         float ub = mesh.triUv[p6 + 2], vb = mesh.triUv[p6 + 3];
         float uc = mesh.triUv[p6 + 4], vc = mesh.triUv[p6 + 5];

         // 对 Minecraft 大块面（头/躯干/四肢，边长 > 0.17m）执行零 GC 4 瓣实时加密细分，彻底消除“硬方块插在黑球里”的僵硬感！
         float e01 = (bxP - ax) * (bxP - ax) + (byP - ay) * (byP - ay) + (bzP - az) * (bzP - az);
         float e12 = (cxP - bxP) * (cxP - bxP) + (cyP - byP) * (cyP - byP) + (czP - bzP) * (czP - bzP);
         float e20 = (ax - cxP) * (ax - cxP) + (ay - cyP) * (ay - cyP) + (az - czP) * (az - czP);
         if (shatterProg < 0.25F && Math.max(e01, Math.max(e12, e20)) > 0.029F) {
            float m01x = (ax + bxP) * 0.5F, m01y = (ay + byP) * 0.5F, m01z = (az + bzP) * 0.5F, u01 = (ua + ub) * 0.5F, v01 = (va + vb) * 0.5F;
            float m12x = (bxP + cxP) * 0.5F, m12y = (byP + cyP) * 0.5F, m12z = (bzP + czP) * 0.5F, u12 = (ub + uc) * 0.5F, v12 = (vb + vc) * 0.5F;
            float m20x = (cxP + ax) * 0.5F, m20y = (cyP + ay) * 0.5F, m20z = (czP + az) * 0.5F, u20 = (uc + ua) * 0.5F, v20 = (vc + va) * 0.5F;
            emitTwistedTri(buf, batch, cx, cy, cz, halfH, axisN, spinSign, baseTwist, globalSpin, radialScale, verticalScale,
               clampedStrain, shatterProg, implodeProg, cellLag, clampedBp, clampedAlpha, mode, hashByte, shatterByte, implodeByte,
               ccx, ccy, ccz, orbCx, orbCy, orbCz, rAx, rAy, rAz, cosT, sinT, nx, ny, nz,
               ax, ay, az, ua, va, m01x, m01y, m01z, u01, v01, m20x, m20y, m20z, u20, v20);
            emitTwistedTri(buf, batch, cx, cy, cz, halfH, axisN, spinSign, baseTwist, globalSpin, radialScale, verticalScale,
               clampedStrain, shatterProg, implodeProg, cellLag, clampedBp, clampedAlpha, mode, hashByte, shatterByte, implodeByte,
               ccx, ccy, ccz, orbCx, orbCy, orbCz, rAx, rAy, rAz, cosT, sinT, nx, ny, nz,
               m01x, m01y, m01z, u01, v01, bxP, byP, bzP, ub, vb, m12x, m12y, m12z, u12, v12);
            emitTwistedTri(buf, batch, cx, cy, cz, halfH, axisN, spinSign, baseTwist, globalSpin, radialScale, verticalScale,
               clampedStrain, shatterProg, implodeProg, cellLag, clampedBp, clampedAlpha, mode, hashByte, shatterByte, implodeByte,
               ccx, ccy, ccz, orbCx, orbCy, orbCz, rAx, rAy, rAz, cosT, sinT, nx, ny, nz,
               m20x, m20y, m20z, u20, v20, m12x, m12y, m12z, u12, v12, cxP, cyP, czP, uc, vc);
            emitTwistedTri(buf, batch, cx, cy, cz, halfH, axisN, spinSign, baseTwist, globalSpin, radialScale, verticalScale,
               clampedStrain, shatterProg, implodeProg, cellLag, clampedBp, clampedAlpha, mode, hashByte, shatterByte, implodeByte,
               ccx, ccy, ccz, orbCx, orbCy, orbCz, rAx, rAy, rAz, cosT, sinT, nx, ny, nz,
               m01x, m01y, m01z, u01, v01, m12x, m12y, m12z, u12, v12, m20x, m20y, m20z, u20, v20);
         } else {
            emitTwistedTri(buf, batch, cx, cy, cz, halfH, axisN, spinSign, baseTwist, globalSpin, radialScale, verticalScale,
               clampedStrain, shatterProg, implodeProg, cellLag, clampedBp, clampedAlpha, mode, hashByte, shatterByte, implodeByte,
               ccx, ccy, ccz, orbCx, orbCy, orbCz, rAx, rAy, rAz, cosT, sinT, nx, ny, nz,
               ax, ay, az, ua, va, bxP, byP, bzP, ub, vb, cxP, cyP, czP, uc, vc);
         }
      }
   }

   private static void emitTwistedTri(
      BufferBuilder buf, SkinBatch batch,
      float cx, float cy, float cz, float halfH, Vector3f axisN, float spinSign,
      float baseTwist, float globalSpin, float radialScale, float verticalScale,
      float strain, float shatterProg, float implodeProg, float cellLag,
      float bp, float alpha, int mode, int hashByte, int shatterByte, int implodeByte,
      float ccx, float ccy, float ccz, float orbCx, float orbCy, float orbCz,
      float rAx, float rAy, float rAz, float cosT, float sinT, float nx, float ny, float nz,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2
   ) {
      emitTwistedVert(buf, batch, cx, cy, cz, halfH, axisN, spinSign, baseTwist, globalSpin, radialScale, verticalScale,
         strain, shatterProg, implodeProg, cellLag, bp, alpha, mode, hashByte, shatterByte, implodeByte,
         ccx, ccy, ccz, orbCx, orbCy, orbCz, rAx, rAy, rAz, cosT, sinT, nx, ny, nz, x0, y0, z0, u0, v0);
      emitTwistedVert(buf, batch, cx, cy, cz, halfH, axisN, spinSign, baseTwist, globalSpin, radialScale, verticalScale,
         strain, shatterProg, implodeProg, cellLag, bp, alpha, mode, hashByte, shatterByte, implodeByte,
         ccx, ccy, ccz, orbCx, orbCy, orbCz, rAx, rAy, rAz, cosT, sinT, nx, ny, nz, x1, y1, z1, u1, v1);
      emitTwistedVert(buf, batch, cx, cy, cz, halfH, axisN, spinSign, baseTwist, globalSpin, radialScale, verticalScale,
         strain, shatterProg, implodeProg, cellLag, bp, alpha, mode, hashByte, shatterByte, implodeByte,
         ccx, ccy, ccz, orbCx, orbCy, orbCz, rAx, rAy, rAz, cosT, sinT, nx, ny, nz, x2, y2, z2, u2, v2);
   }

   private static void emitTwistedVert(
      BufferBuilder buf, SkinBatch batch,
      float cx, float cy, float cz, float halfH, Vector3f axisN, float spinSign,
      float baseTwist, float globalSpin, float radialScale, float verticalScale,
      float strain, float shatterProg, float implodeProg, float cellLag,
      float bp, float alpha, int mode, int hashByte, int shatterByte, int implodeByte,
      float ccx, float ccy, float ccz, float orbCx, float orbCy, float orbCz,
      float rAx, float rAy, float rAz, float cosT, float sinT, float nx, float ny, float nz,
      float lx, float ly, float lz, float u, float v
   ) {
      float dlx = lx - ccx;
      float dly = ly - ccy;
      float dlz = lz - ccz;
      float edgeProx = Mth.clamp((float)Math.sqrt(dlx * dlx + dly * dly + dlz * dlz) * 4.2F, 0.0F, 1.0F);

      // 1) 真神威 3D 涡喉旋卷（先绕奇点 3D 主轴做近核强神威螺旋扭曲 + 潮汐吸扯，再叠加上下反向麻花拧紧！）
      float rDist = (float)Math.sqrt(lx * lx + ly * ly + lz * lz);
      float kamuiSwirl = spinSign * strain * 3.85F * (float)Math.exp(-rDist * 1.15F);
      float cK = Mth.cos(kamuiSwirl), sK = Mth.sin(kamuiSwirl);
      float kx = rotX(lx, ly, lz, axisN.x, axisN.y, axisN.z, cK, sK);
      float ky = rotY(lx, ly, lz, axisN.x, axisN.y, axisN.z, cK, sK);
      float kz = rotZ(lx, ly, lz, axisN.x, axisN.y, axisN.z, cK, sK);
      // 胸腹近涡心强向心潮汐拉扯收缩（真实被黑洞吞吸畸变，绝不僵直站立！）
      float corePull = 1.0F - (0.58F * strain + 0.25F * implodeProg) * (float)Math.exp(-rDist * rDist * 1.85F);
      kx *= corePull;
      ky *= (0.45F + 0.55F * corePull);
      kz *= corePull;

      float normY = Mth.clamp(ky / halfH, -1.25F, 1.25F);
      float localAng = globalSpin + baseTwist * (normY * 1.15F + 0.30F * Mth.sin(normY * (float)Math.PI));
      float ca = Mth.cos(localAng), sa = Mth.sin(localAng);
      float tx = (kx * ca - kz * sa) * radialScale;
      float tz = (kx * sa + kz * ca) * radialScale;
      float ty = ky * verticalScale;

      float knx = rotX(nx, ny, nz, axisN.x, axisN.y, axisN.z, cK, sK);
      float kny = rotY(nx, ny, nz, axisN.x, axisN.y, axisN.z, cK, sK);
      float knz = rotZ(nx, ny, nz, axisN.x, axisN.y, axisN.z, cK, sK);
      float fnx = knx * ca - knz * sa;
      float fny = kny;
      float fnz = knx * sa + knz * ca;

      // 2) 进入 Voronoi 碎解段，混合至刚体晶胞自旋 + 潮汐拉丝吸入黑洞坐标
      if (shatterProg > 0.004F) {
         float shardShrink = 1.0F - 0.58F * cellLag;
         float rvx = rotX(dlx, dly, dlz, rAx, rAy, rAz, cosT, sinT) * shardShrink;
         float rvy = rotY(dlx, dly, dlz, rAx, rAy, rAz, cosT, sinT) * shardShrink;
         float rvz = rotZ(dlx, dly, dlz, rAx, rAy, rAz, cosT, sinT) * shardShrink;
         float oLen = (float)Math.sqrt(orbCx * orbCx + orbCy * orbCy + orbCz * orbCz);
         if (oLen > 0.05F) {
            float invO = 1.0F / oLen;
            float dirX = orbCx * invO, dirY = orbCy * invO, dirZ = orbCz * invO;
            float proj = rvx * dirX + rvy * dirY + rvz * dirZ;
            float stretchAdd = proj * (0.48F * shatterProg + 1.20F * cellLag);
            rvx += dirX * stretchAdd;
            rvy += dirY * stretchAdd;
            rvz += dirZ * stretchAdd;
         }
         float sx = orbCx + rvx, sy = orbCy + rvy, sz = orbCz + rvz;
         float blendS = Mth.clamp(shatterProg * 2.4F, 0.0F, 1.0F);
         tx = Mth.lerp(blendS, tx, sx);
         ty = Mth.lerp(blendS, ty, sy);
         tz = Mth.lerp(blendS, tz, sz);
         float rnx = rotX(nx, ny, nz, rAx, rAy, rAz, cosT, sinT);
         float rny = rotY(nx, ny, nz, rAx, rAy, rAz, cosT, sinT);
         float rnz = rotZ(nx, ny, nz, rAx, rAy, rAz, cosT, sinT);
         fnx = Mth.lerp(blendS, fnx, rnx);
         fny = Mth.lerp(blendS, fny, rny);
         fnz = Mth.lerp(blendS, fnz, rnz);
      }

      buf.addVertex(cx + tx, cy + ty, cz + tz)
         .setColor(strain, edgeProx, bp, alpha)
         .setUv(u, v)
         .setUv1(mode, hashByte)
         .setUv2(shatterByte, implodeByte)
         .setNormal(fnx, fny, fnz);
      batch.vertCount++;
   }

   /**
    * 提交断空无损移交的 {@link MeshPlaneSlicer.SplitMesh} 两半残骸：
    * 从断空齐斩最终分离位移零跳变承接，上下两半反向暴拧成双股对数螺旋麻花，随即同步 Voronoi 碎解吸入奇点。
    */
   public void addDankongSplitCorpse(
      FxFrame frame,
      MeshPlaneSlicer.SplitMesh split,
      @Nullable ResourceLocation skinTex,
      Vec3 feetPos,
      Vec3 vortexCenter,
      Vector3f slashNormal,
      Vector3f slideDir,
      float initialSplitProg,
      Vector3f axisN,
      float spinSign,
      float preTwist01,
      float shatterProg,
      float explodeEnv,
      float implodeProg,
      float bpMix,
      float alpha
   ) {
      if (split == null || alpha <= 0.005F) {
         return;
      }
      ResourceLocation desiredSkin = split.hasSkinTexture ? skinTex : null;
      SkinBatch batch = this.acquireSkinBatch(desiredSkin);
      int mode;
      if (batch == null) {
         batch = this.acquireSkinBatch(null);
         mode = 0;
      } else {
         mode = (desiredSkin != null && batch.skinTex != null) ? 1 : 0;
      }
      if (batch == null) {
         return;
      }

      float cx = (float)(vortexCenter.x - frame.camera.x);
      float cy = (float)(vortexCenter.y - frame.camera.y);
      float cz = (float)(vortexCenter.z - frame.camera.z);
      float offX = (float)(feetPos.x - vortexCenter.x);
      float offY = (float)(feetPos.y - vortexCenter.y);
      float offZ = (float)(feetPos.z - vortexCenter.z);

      // 保持与 TerminusEntitySliceRenderer 完全同源的断空初始错位（1.24m 滑移 + 0.36m 开缝），随吸入平滑收拢归零！
      float remainSplit = initialSplitProg * (1.0F - implodeProg) * (1.0F - 0.55F * implodeProg);
      float slideMag = 1.24F * remainSplit;
      float gapMag = 0.36F * remainSplit;

      float strain = Mth.clamp(0.45F + 0.55F * preTwist01 + 0.35F * shatterProg, 0.0F, 1.0F);
      int shatterByte = Mth.clamp(Math.round(shatterProg * 255.0F), 0, 255);
      int implodeByte = Mth.clamp(Math.round(implodeProg * 255.0F), 0, 255);
      float clampedBp = Mth.clamp(bpMix, 0.0F, 1.0F);
      float clampedAlpha = Mth.clamp(alpha, 0.0F, 1.0F);

      // 1. 外壳（真实生物皮肤两半反向双股螺旋暴拧 → Voronoi 碎解）
      BufferBuilder buf = batch.builder;
      for (int t = 0; t < split.shellTriCount; t++) {
         int hIdx = split.shellHalf[t] & 1;
         float halfSign = (hIdx == 1) ? 1.0F : -1.0F;
         int p9 = t * 9;
         int p6 = t * 6;
         int p3 = t * 3;
         int cellH = split.shellCellHash[t];
         int hashByte = cellH & 0xFF;
         float h0 = (cellH & 0xFF) / 255.0F;
         float h1 = ((cellH >>> 8) & 0xFF) / 255.0F;
         float h2 = ((cellH >>> 16) & 0xFF) / 255.0F;

         // 上下半身相反旋向的双股螺旋角
         float cellLag = Mth.clamp(implodeProg * 1.16F - h2 * 0.16F, 0.0F, 1.0F);
         float twinSpin = spinSign * halfSign * (preTwist01 * 1.65F + shatterProg * (3.6F + 2.4F * h0) + cellLag * cellLag * 5.8F);
         float cosS = Mth.cos(twinSpin);
         float sinS = Mth.sin(twinSpin);
         float radial = Math.max(0.015F, 1.0F - cellLag * 0.96F);

         // 晶胞质心（含断空初始分离偏移）
         float ccx = split.shellCellCenter[p3] + offX + slideDir.x * slideMag * halfSign + slashNormal.x * gapMag * halfSign;
         float ccy = split.shellCellCenter[p3 + 1] + offY + slideDir.y * slideMag * halfSign + slashNormal.y * gapMag * halfSign;
         float ccz = split.shellCellCenter[p3 + 2] + offZ + slideDir.z * slideMag * halfSign + slashNormal.z * gapMag * halfSign;

         float cLen = (float)Math.sqrt(ccx * ccx + ccy * ccy + ccz * ccz);
         float invCLen = cLen > 1.0E-4F ? (1.0F / cLen) : 0.0F;
         float burst = explodeEnv * (0.28F + 0.45F * h1);
         float baseCx = ccx + ccx * invCLen * burst;
         float baseCy = ccy + ccy * invCLen * burst;
         float baseCz = ccz + ccz * invCLen * burst;

         float orbCx = rotX(baseCx, baseCy, baseCz, axisN.x, axisN.y, axisN.z, cosS, sinS) * radial;
         float orbCy = rotY(baseCx, baseCy, baseCz, axisN.x, axisN.y, axisN.z, cosS, sinS) * radial;
         float orbCz = rotZ(baseCx, baseCy, baseCz, axisN.x, axisN.y, axisN.z, cosS, sinS) * radial;

         float nx = split.shellNorm[p3];
         float ny = split.shellNorm[p3 + 1];
         float nz = split.shellNorm[p3 + 2];
         float fnx = rotX(nx, ny, nz, axisN.x, axisN.y, axisN.z, cosS, sinS);
         float fny = rotY(nx, ny, nz, axisN.x, axisN.y, axisN.z, cosS, sinS);
         float fnz = rotZ(nx, ny, nz, axisN.x, axisN.y, axisN.z, cosS, sinS);

         float shardShrink = 1.0F - 0.52F * cellLag;
         for (int v = 0; v < 3; v++) {
            int vo = p9 + v * 3;
            int uo = p6 + v * 2;
            float dlx = (split.shellPos[vo] + offX + slideDir.x * slideMag * halfSign + slashNormal.x * gapMag * halfSign) - ccx;
            float dly = (split.shellPos[vo + 1] + offY + slideDir.y * slideMag * halfSign + slashNormal.y * gapMag * halfSign) - ccy;
            float dlz = (split.shellPos[vo + 2] + offZ + slideDir.z * slideMag * halfSign + slashNormal.z * gapMag * halfSign) - ccz;
            float rvx = rotX(dlx, dly, dlz, axisN.x, axisN.y, axisN.z, cosS, sinS) * shardShrink;
            float rvy = rotY(dlx, dly, dlz, axisN.x, axisN.y, axisN.z, cosS, sinS) * shardShrink;
            float rvz = rotZ(dlx, dly, dlz, axisN.x, axisN.y, axisN.z, cosS, sinS) * shardShrink;
            float seamProx = Math.max(split.shellSeamProx[t * 3 + v], Mth.clamp((float)Math.sqrt(dlx * dlx + dly * dly + dlz * dlz) * 3.8F, 0.0F, 1.0F));

            buf.addVertex(cx + orbCx + rvx, cy + orbCy + rvy, cz + orbCz + rvz)
               .setColor(strain, seamProx, clampedBp, clampedAlpha)
               .setUv(split.shellUv[uo], split.shellUv[uo + 1])
               .setUv1(mode, hashByte)
               .setUv2(shatterByte, implodeByte)
               .setNormal(fnx, fny, fnz);
            batch.vertCount++;
         }
      }

      // 2. 断空实心深渊横截面（Cap，Mode = 2）：随两半同步反向旋入黑洞，绝无空壳穿帮！
      BufferBuilder capBuf = this.capBatch.builder;
      for (int t = 0; t < split.capTriCount; t++) {
         int hIdx = split.capHalf[t] & 1;
         float halfSign = (hIdx == 1) ? 1.0F : -1.0F;
         int p9 = t * 9;
         int p6 = t * 6;
         int p3 = t * 3;
         int cellH = split.capCellHash[t];
         int hashByte = cellH & 0xFF;
         float h0 = (cellH & 0xFF) / 255.0F;
         float h2 = ((cellH >>> 16) & 0xFF) / 255.0F;

         float cellLag = Mth.clamp(implodeProg * 1.16F - h2 * 0.16F, 0.0F, 1.0F);
         float twinSpin = spinSign * halfSign * (preTwist01 * 1.65F + shatterProg * (3.6F + 2.4F * h0) + cellLag * cellLag * 5.8F);
         float cosS = Mth.cos(twinSpin);
         float sinS = Mth.sin(twinSpin);
         float radial = Math.max(0.015F, 1.0F - cellLag * 0.96F);

         float ccx = split.capCenter[p3] + offX + slideDir.x * slideMag * halfSign + slashNormal.x * gapMag * halfSign;
         float ccy = split.capCenter[p3 + 1] + offY + slideDir.y * slideMag * halfSign + slashNormal.y * gapMag * halfSign;
         float ccz = split.capCenter[p3 + 2] + offZ + slideDir.z * slideMag * halfSign + slashNormal.z * gapMag * halfSign;
         float orbCx = rotX(ccx, ccy, ccz, axisN.x, axisN.y, axisN.z, cosS, sinS) * radial;
         float orbCy = rotY(ccx, ccy, ccz, axisN.x, axisN.y, axisN.z, cosS, sinS) * radial;
         float orbCz = rotZ(ccx, ccy, ccz, axisN.x, axisN.y, axisN.z, cosS, sinS) * radial;

         float nx = split.capNorm[p3];
         float ny = split.capNorm[p3 + 1];
         float nz = split.capNorm[p3 + 2];
         float fnx = rotX(nx, ny, nz, axisN.x, axisN.y, axisN.z, cosS, sinS);
         float fny = rotY(nx, ny, nz, axisN.x, axisN.y, axisN.z, cosS, sinS);
         float fnz = rotZ(nx, ny, nz, axisN.x, axisN.y, axisN.z, cosS, sinS);
         float shardShrink = 1.0F - 0.52F * cellLag;

         for (int v = 0; v < 3; v++) {
            int vo = p9 + v * 3;
            int uo = p6 + v * 2;
            float dlx = (split.capPos[vo] + offX + slideDir.x * slideMag * halfSign + slashNormal.x * gapMag * halfSign) - ccx;
            float dly = (split.capPos[vo + 1] + offY + slideDir.y * slideMag * halfSign + slashNormal.y * gapMag * halfSign) - ccy;
            float dlz = (split.capPos[vo + 2] + offZ + slideDir.z * slideMag * halfSign + slashNormal.z * gapMag * halfSign) - ccz;
            float rvx = rotX(dlx, dly, dlz, axisN.x, axisN.y, axisN.z, cosS, sinS) * shardShrink;
            float rvy = rotY(dlx, dly, dlz, axisN.x, axisN.y, axisN.z, cosS, sinS) * shardShrink;
            float rvz = rotZ(dlx, dly, dlz, axisN.x, axisN.y, axisN.z, cosS, sinS) * shardShrink;

            capBuf.addVertex(cx + orbCx + rvx, cy + orbCy + rvy, cz + orbCz + rvz)
               .setColor(strain, 0.85F, clampedBp, clampedAlpha)
               .setUv(split.capPlaneUv[uo], split.capPlaneUv[uo + 1])
               .setUv1(2, hashByte)
               .setUv2(shatterByte, implodeByte)
               .setNormal(fnx, fny, fnz);
            this.capBatch.vertCount++;
         }
      }
   }

   public void uploadFrame() {
      for (int i = 0; i < this.activeBatchCount; i++) {
         this.skinBatches.get(i).upload();
      }
      this.capBatch.upload();
   }

   public boolean hasGeometry() {
      if (this.capBatch.vertCount > 0) {
         return true;
      }
      for (int i = 0; i < this.activeBatchCount; i++) {
         if (this.skinBatches.get(i).vertCount > 0) {
            return true;
         }
      }
      return false;
   }

   /** Body Pass：开启共享 D24 读写（自动被先前写入 D24 的漆黑事件视界球真实裁切吞没！）。 */
   public boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.worldRiftEntityBody;
      if (shader == null || !this.hasGeometry()) {
         return false;
      }
      return this.drawInternal(shader, frame, ctx, false);
   }

   /** HDR Pass：读共享 D24 不写深度，真加法叠加龟裂张力锋线与 Voronoi 晶胞熔边。 */
   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.worldRiftEntityHdr;
      if (shader == null || !this.hasGeometry()) {
         return false;
      }
      return this.drawInternal(shader, frame, ctx, true);
   }

   private boolean drawInternal(ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx, boolean hdrPass) {
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(!hdrPass);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      if (hdrPass) {
         RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      } else {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      }

      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("StTime").set(frame.time);

      boolean drew = false;
      for (int i = 0; i < this.activeBatchCount; i++) {
         SkinBatch b = this.skinBatches.get(i);
         if (b.vertCount <= 0 || b.vbo == null) {
            continue;
         }
         int skinId = resolveTextureId(b.skinTex, ctx.blueNoiseTex());
         shader.safeGetUniform("EntityMeta").set(ctx.noise3dTex() > 0 ? 1.0F : 0.0F, b.skinTex != null ? 1.0F : 0.0F, 0.0F, 0.0F);
         bindAndDraw(shader, b.vbo, skinId, ctx);
         drew = true;
      }
      if (this.capBatch.vertCount > 0 && this.capBatch.vbo != null) {
         shader.safeGetUniform("EntityMeta").set(ctx.noise3dTex() > 0 ? 1.0F : 0.0F, 0.0F, 0.0F, 0.0F);
         bindAndDraw(shader, this.capBatch.vbo, ctx.blueNoiseTex(), ctx);
         drew = true;
      }

      RenderSystem.depthMask(false);
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      return drew;
   }

   private static void bindAndDraw(ShaderInstance shader, VertexBuffer vbo, int skinTexId, EnginePipeline.RenderContext ctx) {
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", skinTexId);
      vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private static int resolveTextureId(@Nullable ResourceLocation loc, int fallbackTex) {
      if (loc == null) {
         return fallbackTex;
      }
      try {
         AbstractTexture tex = Minecraft.getInstance().getTextureManager().getTexture(loc);
         return tex != null ? tex.getId() : fallbackTex;
      } catch (Throwable ignored) {
         return fallbackTex;
      }
   }

   public void destroy() {
      for (int i = 0; i < this.skinBatches.size(); i++) {
         this.skinBatches.get(i).destroy();
      }
      this.skinBatches.clear();
      this.activeBatchCount = 0;
      this.capBatch.destroy();
   }

   private static float rotX(float x, float y, float z, float ax, float ay, float az, float c, float s) {
      float dot = ax * x + ay * y + az * z;
      return x * c + (ay * z - az * y) * s + ax * dot * (1.0F - c);
   }

   private static float rotY(float x, float y, float z, float ax, float ay, float az, float c, float s) {
      float dot = ax * x + ay * y + az * z;
      return y * c + (az * x - ax * z) * s + ay * dot * (1.0F - c);
   }

   private static float rotZ(float x, float y, float z, float ax, float ay, float az, float c, float s) {
      float dot = ax * x + ay * y + az * z;
      return z * c + (ax * y - ay * x) * s + az * dot * (1.0F - c);
   }
}
