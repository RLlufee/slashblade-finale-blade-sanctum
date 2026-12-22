package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.string_cut;

import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineShaders;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * SE 2「宇宙弦切」专属 3D 立体次元裂幕 × 3D `< O >` 拓扑闭合弦环 × Cusp 针芒 × 穿刺天文锚标渲染器。
 * <p>
 * 每帧仅构筑并上传一次 {@code NEW_ENTITY} 动态 VBO，三通道零重传复用：
 * <ul>
 *   <li>{@link #drawBody}：写入共享 D24 硬件深度与 {@code #01030B} 极夜黑曜深空裂腔，白昼下彻底阻断背景透底；</li>
 *   <li>{@link #drawHdr}：读取共享 D24 硬件深度，渲染明亮双层无尽星海裂腔、冰青×星金 Kaiser–Stebbins 切锋、
 *       精密天文刻度、3D 扭曲闭合弦环与 Cusp 双极准直光枪；</li>
 *   <li>{@link #drawWarp}：复用同一几何向 {@code warpMask} 写入沿裂幕切向的空间剪切扭曲。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisStringRiftRenderer {
   public static final int KIND_RIFT_BLADE = 0;
   public static final int KIND_CUSP_LOOP = 1;
   public static final int KIND_CUSP_JET = 2;
   public static final int KIND_PIERCE_ANCHOR = 3;

   private final ByteBufferBuilder byteBuffer = new ByteBufferBuilder(131072);
   @Nullable private BufferBuilder builder;
   @Nullable private VertexBuffer vbo;
   private boolean building;
   private int uploadedVerts;

   public void beginFrame() {
      this.abortIfBuilding();
      this.builder = new BufferBuilder(this.byteBuffer, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
      this.uploadedVerts = 0;
   }

   /**
    * 提交一条 3D 贯穿天地次元星海裂幕（由折线顶点序列构筑面向相机或按切面展宽的立体刀锋星海带）。
    *
    * @param worldPts      3D 折线世界坐标（长度 >= 2，折点间严格绷直呈现达朗贝尔尖锐扭结）
    * @param ptCount       有效顶点数
    * @param planeNormal   该切面法向（当 openWidth 扩大时优先沿切面法向推开真实 3D 裂缝，同时混入视线正交保证永不成零宽线）
    * @param halfWidthM    物理世界半宽（m）
    * @param openWidthNorm 裂口张开度 [0, 1]（0=极细绷紧白热弦，1=宽阔星海虚空裂腔）
    * @param sweepFront    破空扫掠前沿 [0, 1.2]
    * @param tension       蓄弦张力 [0, 1]
    * @param flash         爆发瞬闪 [0, 1]
    * @param boost         能量缩放
    * @param alpha         总不透明度 [0, 1]
    * @param seed01        随机种子
    */
   public void addRiftPolyline(
      FxFrame frame,
      Vec3[] worldPts,
      int ptCount,
      Vec3 planeNormal,
      float halfWidthM,
      float openWidthNorm,
      float sweepFront,
      float tension,
      float flash,
      float boost,
      float alpha,
      float seed01
   ) {
      if (!this.building || ptCount < 2 || alpha <= 0.004F || halfWidthM <= 0.005F) {
         return;
      }
      double camX = frame.camera.x;
      double camY = frame.camera.y;
      double camZ = frame.camera.z;

      // 计算总弧长用于 [0, 1] 归一化 uAlong
      float[] cumLen = new float[ptCount];
      float totalLen = 0.0F;
      for (int i = 1; i < ptCount; i++) {
         totalLen += (float)worldPts[i].distanceTo(worldPts[i - 1]);
         cumLen[i] = totalLen;
      }
      if (totalLen < 0.05F) {
         return;
      }

      int seedPacked = pack15(seed01);
      int tensPacked = pack15(tension);
      int flashPacked = pack15(flash);

      for (int i = 0; i + 1 < ptCount; i++) {
         Vec3 p0 = worldPts[i];
         Vec3 p1 = worldPts[i + 1];
         Vec3 seg = p1.subtract(p0);
         double segLen = seg.length();
         if (segLen < 1.0E-4) {
            continue;
         }
         Vec3 tan = seg.scale(1.0 / segLen);

         // 沿段长按 3 段细分（确保百米通天弦在近景透视下侧向展宽平滑连续、无斜率跳变）
         int sub = segLen > 12.0 ? 4 : (segLen > 4.0 ? 2 : 1);
         for (int s = 0; s < sub; s++) {
            double f0 = s / (double)sub;
            double f1 = (s + 1) / (double)sub;
            Vec3 a = p0.lerp(p1, f0);
            Vec3 b = p0.lerp(p1, f1);
            float u0 = (cumLen[i] + (float)(segLen * f0)) / totalLen;
            float u1 = (cumLen[i] + (float)(segLen * f1)) / totalLen;

            Vec3 sideA = computeRiftSide(a, tan, planeNormal, frame.camera, openWidthNorm);
            Vec3 sideB = computeRiftSide(b, tan, planeNormal, frame.camera, openWidthNorm);

            // 远距微补偿：保证 40~80m 远端通天裂幕依然锐利清晰，近处不过度糊屏
            float dA = (float)Math.max(1.5, a.distanceTo(frame.camera));
            float dB = (float)Math.max(1.5, b.distanceTo(frame.camera));
            float wA = Math.max(halfWidthM, dA * (0.011F + 0.018F * openWidthNorm));
            float wB = Math.max(halfWidthM, dB * (0.011F + 0.018F * openWidthNorm));

            float ax = (float)(a.x - camX), ay = (float)(a.y - camY), az = (float)(a.z - camZ);
            float bx = (float)(b.x - camX), by = (float)(b.y - camY), bz = (float)(b.z - camZ);

            float sxA = (float)(sideA.x * wA), syA = (float)(sideA.y * wA), szA = (float)(sideA.z * wA);
            float sxB = (float)(sideB.x * wB), syB = (float)(sideB.y * wB), szB = (float)(sideB.z * wB);

            float tx = (float)tan.x, ty = (float)tan.y, tz = (float)tan.z;
            emitQuad(
               ax - sxA, ay - syA, az - szA, u0, 0.0F,
               ax + sxA, ay + syA, az + szA, u0, 1.0F,
               bx + sxB, by + syB, bz + szB, u1, 1.0F,
               bx - sxB, by - syB, bz - szB, u1, 0.0F,
               openWidthNorm, boost, sweepFront, alpha,
               KIND_RIFT_BLADE, seedPacked, tensPacked, flashPacked,
               tx, ty, tz
            );
         }
      }
   }

   /**
    * 提交一枚真实 3D 立体扭曲「闭合宇宙弦环（< O > 拓扑重连产物）」及其精确 $C^0$ Cusp 双极准直针芒光枪！
    */
   public void addReconnectCuspLoop(
      FxFrame frame,
      Vec3 centerWorld,
      Vec3 basisU,
      Vec3 basisV,
      float radiusM,
      float phiRad,
      float loopAlpha,
      float cuspFlash,
      float seed01
   ) {
      if (!this.building || radiusM <= 0.04F || (loopAlpha <= 0.004F && cuspFlash <= 0.004F)) {
         return;
      }
      double camX = frame.camera.x;
      double camY = frame.camera.y;
      double camZ = frame.camera.z;
      Vec3 basisN = basisU.cross(basisV).normalize();

      int segs = 36;
      float ribbonHalfW = Mth.clamp(radiusM * 0.095F + 0.045F, 0.055F, 0.24F);
      float camDist = (float)Math.max(1.5, centerWorld.distanceTo(frame.camera));
      ribbonHalfW = Math.max(ribbonHalfW, camDist * 0.0095F);

      int seedPacked = pack15(seed01);
      int tensPacked = pack15(0.95F);
      int flashPacked = pack15(cuspFlash);

      if (loopAlpha > 0.004F) {
         Vec3[] ringPts = new Vec3[segs + 1];
         for (int i = 0; i <= segs; i++) {
            float u = i / (float)segs;
            double ang = u * Math.PI * 2.0;
            double cuspPhase = ang - phiRad * 1.45;
            double cuspAbs = Math.abs(Math.sin(cuspPhase));
            // 精确非可微 C⁰ 尖点折叠 + 3D 出平面扭曲波，使闭合弦环呈立体相对论震荡！
            double rLoc = radiusM * (0.94 + 0.24 * Math.cos(2.0 * ang + phiRad * 2.2) - 0.24 * (1.0 - cuspAbs));
            double outPlane = radiusM * 0.16 * Math.sin(2.0 * ang - phiRad * 1.8);
            ringPts[i] = centerWorld
               .add(basisU.scale(Math.cos(ang) * rLoc))
               .add(basisV.scale(Math.sin(ang) * rLoc))
               .add(basisN.scale(outPlane));
         }

         // 预计算每个环形顶点的平滑连续侧向偏移向量，彻底消除相邻环段之间的微小接缝！
         Vec3[] ringSides = new Vec3[segs + 1];
         Vec3[] ringTans = new Vec3[segs + 1];
         for (int i = 0; i <= segs; i++) {
            Vec3 prev = ringPts[(i - 1 + segs) % segs];
            Vec3 next = ringPts[(i + 1) % segs];
            Vec3 tan = next.subtract(prev);
            tan = tan.lengthSqr() < 1.0E-6 ? basisU : tan.normalize();
            ringTans[i] = tan;
            Vec3 toCam = frame.camera.subtract(ringPts[i]);
            Vec3 side = tan.cross(toCam);
            side = side.lengthSqr() < 1.0E-6 ? basisN : side.normalize();
            if (i > 0 && side.dot(ringSides[i - 1]) < 0.0) {
               side = side.scale(-1.0);
            }
            ringSides[i] = side.scale(ribbonHalfW);
         }
         ringSides[segs] = ringSides[0];

         for (int i = 0; i < segs; i++) {
            Vec3 p0 = ringPts[i];
            Vec3 p1 = ringPts[i + 1];
            Vec3 s0 = ringSides[i];
            Vec3 s1 = ringSides[i + 1];
            Vec3 tan = ringTans[i];

            float u0 = i / (float)segs;
            float u1 = (i + 1) / (float)segs;
            float ax = (float)(p0.x - camX), ay = (float)(p0.y - camY), az = (float)(p0.z - camZ);
            float bx = (float)(p1.x - camX), by = (float)(p1.y - camY), bz = (float)(p1.z - camZ);

            emitQuad(
               ax - (float)s0.x, ay - (float)s0.y, az - (float)s0.z, u0, 0.0F,
               ax + (float)s0.x, ay + (float)s0.y, az + (float)s0.z, u0, 1.0F,
               bx + (float)s1.x, by + (float)s1.y, bz + (float)s1.z, u1, 1.0F,
               bx - (float)s1.x, by - (float)s1.y, bz - (float)s1.z, u1, 0.0F,
               0.5F, 1.15F, 1.1F, loopAlpha,
               KIND_CUSP_LOOP, seedPacked, tensPacked, flashPacked,
               (float)tan.x, (float)tan.y, (float)tan.z
            );
         }
      }

      // Cusp 双极准直相对论针芒光枪（在折叠尖点 ang = phi*1.45 与 +PI 处沿切线射出！）
      if (cuspFlash > 0.03F) {
         double cAng = phiRad * 1.45;
         double rCusp = radiusM * (0.94 + 0.24 * Math.cos(2.0 * cAng + phiRad * 2.2) - 0.24);
         Vec3 radDir = basisU.scale(Math.cos(cAng)).add(basisV.scale(Math.sin(cAng))).normalize();
         Vec3 jetDir = basisU.scale(-Math.sin(cAng)).add(basisV.scale(Math.cos(cAng))).normalize();
         float jetLen = Math.max(radiusM * 2.35F, 2.2F) * (0.65F + 0.70F * cuspFlash);
         float jetHalfW = Math.max(0.065F, camDist * 0.011F) * (0.75F + 0.50F * cuspFlash);

         for (int sgn = -1; sgn <= 1; sgn += 2) {
            Vec3 origin = centerWorld.add(radDir.scale(sgn * rCusp));
            Vec3 dir = jetDir.scale(sgn);
            Vec3 tip = origin.add(dir.scale(jetLen));
            Vec3 toCam = frame.camera.subtract(origin.lerp(tip, 0.35));
            Vec3 side = dir.cross(toCam);
            if (side.lengthSqr() < 1.0E-6) {
               side = basisN;
            } else {
               side = side.normalize();
            }

            float ax = (float)(origin.x - camX), ay = (float)(origin.y - camY), az = (float)(origin.z - camZ);
            float bx = (float)(tip.x - camX), by = (float)(tip.y - camY), bz = (float)(tip.z - camZ);
            float sx = (float)(side.x * jetHalfW), sy = (float)(side.y * jetHalfW), sz = (float)(side.z * jetHalfW);

            emitQuad(
               ax - sx, ay - sy, az - sz, 0.0F, 0.0F,
               ax + sx, ay + sy, az + sz, 0.0F, 1.0F,
               bx + sx * 0.22F, by + sy * 0.22F, bz + sz * 0.22F, 1.0F, 1.0F,
               bx - sx * 0.22F, by - sy * 0.22F, bz - sz * 0.22F, 1.0F, 0.0F,
               1.0F, 1.35F, 1.1F, cuspFlash,
               KIND_CUSP_JET, seedPacked, tensPacked, flashPacked,
               (float)dir.x, (float)dir.y, (float)dir.z
            );
         }
      }
   }

   /** 提交一枚目标胸腹穿刺 3D 天文坐标锚标（面向相机的精密 24 刻度圆环 + 十字星芒）。 */
   public void addPierceAnchor(
      FxFrame frame,
      Vec3 centerWorld,
      float radiusM,
      float tension,
      float flash,
      float alpha,
      float seed01
   ) {
      if (!this.building || alpha <= 0.004F || radiusM <= 0.05F) {
         return;
      }
      Vec3 toCam = frame.camera.subtract(centerWorld);
      if (toCam.lengthSqr() < 0.04) {
         return;
      }
      Vec3 fwd = toCam.normalize();
      Vec3 refUp = Math.abs(fwd.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
      Vec3 right = refUp.cross(fwd).normalize().scale(radiusM);
      Vec3 up = fwd.cross(right).normalize().scale(radiusM);

      float cx = (float)(centerWorld.x - frame.camera.x);
      float cy = (float)(centerWorld.y - frame.camera.y);
      float cz = (float)(centerWorld.z - frame.camera.z);
      float rx = (float)right.x, ry = (float)right.y, rz = (float)right.z;
      float ux = (float)up.x, uy = (float)up.y, uz = (float)up.z;

      emitQuad(
         cx - rx - ux, cy - ry - uy, cz - rz - uz, 0.0F, 0.0F,
         cx + rx - ux, cy + ry - uy, cz + rz - uz, 1.0F, 0.0F,
         cx + rx + ux, cy + ry + uy, cz + rz + uz, 1.0F, 1.0F,
         cx - rx + ux, cy - ry + uy, cz - rz + uz, 0.0F, 1.0F,
         0.5F, 1.0F, 1.1F, alpha,
         KIND_PIERCE_ANCHOR, pack15(seed01), pack15(tension), pack15(flash),
         (float)fwd.x, (float)fwd.y, (float)fwd.z
      );
   }

   public boolean finishAndUpload() {
      if (!this.building) {
         return false;
      }
      this.building = false;
      MeshData rendered = this.builder != null ? this.builder.build() : null;
      this.builder = null;
      if (rendered == null) {
         this.uploadedVerts = 0;
         return false;
      }
      int count = rendered.drawState().vertexCount();
      if (count <= 0) {
         rendered.close();
         this.uploadedVerts = 0;
         return false;
      }
      if (this.vbo == null) {
         this.vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      this.vbo.bind();
      this.vbo.upload(rendered);
      VertexBuffer.unbind();
      this.uploadedVerts = count;
      return true;
   }

   public boolean hasGeometry() {
      return this.vbo != null && this.uploadedVerts > 0;
   }

   public boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx, float energyScale) {
      return this.drawPass(EngineShaders.stringRiftBody, frame, ctx, 0, energyScale);
   }

   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx, float energyScale) {
      return this.drawPass(EngineShaders.stringRiftHdr, frame, ctx, 1, energyScale);
   }

   public boolean drawWarp(FxFrame frame, EnginePipeline.RenderContext ctx, float energyScale) {
      return this.drawPass(EngineShaders.stringRiftWarp, frame, ctx, 2, energyScale);
   }

   private boolean drawPass(
      @Nullable ShaderInstance shader,
      FxFrame frame,
      EnginePipeline.RenderContext ctx,
      int passMode,
      float energyScale
   ) {
      if (shader == null || !this.hasGeometry()) {
         return false;
      }
      boolean useGeoDepth = ctx.hasGeoDepth() && passMode != 2;
      if (useGeoDepth) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(passMode == 0);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      if (passMode == 0) {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      } else {
         RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      }

      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
      shader.setSampler("Sampler2", ctx.blackbodyTex());
      shader.setSampler("Sampler3", ctx.blueNoiseTex());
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
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("RiftParams").set(
         (float)passMode,
         Math.max(0.25F, energyScale),
         passMode == 1 ? 0.00025F : 0.0F,
         StellarisPhaseState.bladePhase()
      );
      float camFx = (float)(frame.camera.x - Math.floor(frame.camera.x / 64.0) * 64.0);
      float camFy = (float)(frame.camera.y - Math.floor(frame.camera.y / 64.0) * 64.0);
      float camFz = (float)(frame.camera.z - Math.floor(frame.camera.z / 64.0) * 64.0);
      shader.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(ctx.frameCounter() & 4095));

      this.vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         this.vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   /** 计算 3D 裂幕侧向展宽向量：融合切面真实法向与面向相机正交向量，兼顾真实三维立体透视与零视角退化。 */
   private static Vec3 computeRiftSide(Vec3 worldPos, Vec3 tan, Vec3 planeNormal, Vec3 camera, float openWidthNorm) {
      Vec3 toCam = camera.subtract(worldPos);
      Vec3 billSide = tan.cross(toCam);
      if (billSide.lengthSqr() < 1.0E-6) {
         billSide = planeNormal;
      } else {
         billSide = billSide.normalize();
      }
      Vec3 nOrtho = planeNormal.subtract(tan.scale(planeNormal.dot(tan)));
      if (nOrtho.lengthSqr() < 1.0E-6) {
         return billSide;
      }
      nOrtho = nOrtho.normalize();
      if (nOrtho.dot(billSide) < 0.0) {
         nOrtho = nOrtho.scale(-1.0);
      }
      // 当视角接近贴着切面掠射时自动提高 billSide 权重，避免裂幕缩成 0px 消失
      double viewAlign = Math.abs(nOrtho.dot(toCam.lengthSqr() > 1.0E-6 ? toCam.normalize() : new Vec3(0.0, 0.0, 1.0)));
      double planeBlend = Mth.clamp((1.0 - viewAlign) * (0.30 + 0.45 * openWidthNorm), 0.12, 0.68);
      Vec3 blended = billSide.scale(1.0 - planeBlend).add(nOrtho.scale(planeBlend));
      return blended.lengthSqr() > 1.0E-6 ? blended.normalize() : billSide;
   }

   private void emitQuad(
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float x3, float y3, float z3, float u3, float v3,
      float r, float g, float b, float a,
      int kind, int seedP, int tensP, int flashP,
      float nx, float ny, float nz
   ) {
      emitVert(x0, y0, z0, r, g, b, a, u0, v0, kind, seedP, tensP, flashP, nx, ny, nz);
      emitVert(x1, y1, z1, r, g, b, a, u1, v1, kind, seedP, tensP, flashP, nx, ny, nz);
      emitVert(x2, y2, z2, r, g, b, a, u2, v2, kind, seedP, tensP, flashP, nx, ny, nz);

      emitVert(x0, y0, z0, r, g, b, a, u0, v0, kind, seedP, tensP, flashP, nx, ny, nz);
      emitVert(x2, y2, z2, r, g, b, a, u2, v2, kind, seedP, tensP, flashP, nx, ny, nz);
      emitVert(x3, y3, z3, r, g, b, a, u3, v3, kind, seedP, tensP, flashP, nx, ny, nz);
   }

   private void emitVert(
      float x, float y, float z,
      float r, float g, float b, float a,
      float u, float v,
      int uv1u, int uv1v, int uv2u, int uv2v,
      float nx, float ny, float nz
   ) {
      this.builder
         .addVertex(x, y, z)
         .setColor(Mth.clamp(r, 0.0F, 1.0F), Mth.clamp(g, 0.0F, 1.0F), Mth.clamp(b, 0.0F, 1.0F), Mth.clamp(a, 0.0F, 1.0F))
         .setUv(u, v)
         .setUv1(uv1u, uv1v)
         .setUv2(uv2u, uv2v)
         .setNormal(nx, ny, nz);
   }

   private static int pack15(float v) {
      return Mth.clamp(Math.round(Mth.clamp(v, 0.0F, 1.0F) * 30000.0F), 0, 30000);
   }

   private void abortIfBuilding() {
      if (this.builder != null) {
         try {
            MeshData stray = this.builder.build();
            if (stray != null) {
               stray.close();
            }
         } catch (Throwable ignored) {
         }
         this.builder = null;
      }
      this.building = false;
   }

   public void close() {
      this.abortIfBuilding();
      if (this.vbo != null && RenderSystem.isOnRenderThread()) {
         this.vbo.close();
         this.vbo = null;
      }
      this.byteBuffer.close();
      this.uploadedVerts = 0;
   }
}
