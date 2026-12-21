package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.world_rift;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.WorldRiftPattern;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃 SE 2「裂界·因果伤痕（神威）」共享 D24 立体奇点雕塑几何构建器。
 * <p>
 * 严格拆分为两路动态 VBO 以保证 360° 硬件深度自遮挡零穿帮：
 * <ul>
 *   <li><b>不透明深度写入层（{@code opaqueVbo}）</b>：漆黑事件视界球（{@code PART_HORIZON=0}）与双正交厚壁黑曜蓝钢剪切箍环（{@code PART_SHEAR_RING=2}），
 *       在 Body 阶段写入共享 D24 硬件深度，从而真实吞噬螺旋进入黑洞内部的 3D 扭曲实体与 Voronoi 残块；</li>
 *   <li><b>半透明立体编织层（{@code ribbonVbo}）</b>：6 条立体楔形对数螺旋旋臂（{@code PART_SPIRAL_ARM=1}）、临界激波漏斗锥与十字星芒（{@code PART_SNAP_CONE=3}）、
 *       单链空间折跃弧（{@code PART_HOP_ARC=4}）及断空×神威多奇点引力导轨（{@code PART_RESONANCE_RAIL=5}），
 *       在实体之后读取共享 D24（不写深度），实现真实前后环绕互穿。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusWorldRiftMeshBuilder {
   public static final int PART_HORIZON = 0;
   public static final int PART_SPIRAL_ARM = 1;
   public static final int PART_SHEAR_RING = 2;
   public static final int PART_SNAP_CONE = 3;
   public static final int PART_HOP_ARC = 4;
   public static final int PART_RESONANCE_RAIL = 5;

   @Nullable private ByteBufferBuilder opaqueMem;
   @Nullable private ByteBufferBuilder ribbonMem;
   @Nullable private BufferBuilder opaqueBuilder;
   @Nullable private BufferBuilder ribbonBuilder;
   @Nullable private VertexBuffer opaqueVbo;
   @Nullable private VertexBuffer ribbonVbo;
   private int opaqueVerts;
   private int ribbonVerts;
   private boolean building;

   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();
   private final Vector3f tmpC = new Vector3f();
   private final Vector3f tmpD = new Vector3f();
   private final Vector3f tmpN = new Vector3f();

   public void beginFrame() {
      this.discardOpen();
      if (this.opaqueMem == null) this.opaqueMem = new ByteBufferBuilder(131072);
      if (this.ribbonMem == null) this.ribbonMem = new ByteBufferBuilder(262144);
      this.opaqueBuilder = new BufferBuilder(this.opaqueMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.ribbonBuilder = new BufferBuilder(this.ribbonMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.opaqueVerts = 0;
      this.ribbonVerts = 0;
      this.building = true;
   }

   /** 部件 0：真 3D 漆黑事件视界球（写入共享 D24，物理吞没坠入其中的残骸与 Voronoi 碎片）。 */
   public void addEventHorizonSphere(
      FxFrame frame,
      Vec3 center,
      Vector3f axisN,
      Vector3f axisU,
      Vector3f axisV,
      float radius,
      float timeSec,
      float spinSign,
      float snapPulse,
      float handoffStretch,
      float magMix,
      float bpMix,
      float alpha,
      int seedByte
   ) {
      if (radius <= 0.025F || alpha <= 0.005F) {
         return;
      }
      float cx = (float)(center.x - frame.camera.x);
      float cy = (float)(center.y - frame.camera.y);
      float cz = (float)(center.z - frame.camera.z);

      int latSegs = 20;
      int lonSegs = 36;
      float stretchU = 1.0F - 0.34F * handoffStretch;
      float stretchV = 1.0F + 0.85F * handoffStretch;
      int pulseByte = Mth.clamp(Math.round(snapPulse * 255.0F), 0, 255);
      int collapseByte = Mth.clamp(Math.round(handoffStretch * 255.0F), 0, 255);

      for (int iy = 0; iy < latSegs; iy++) {
         float v0 = (float)iy / latSegs;
         float v1 = (float)(iy + 1) / latSegs;
         float th0 = v0 * (float)Math.PI;
         float th1 = v1 * (float)Math.PI;
         float st0 = Mth.sin(th0), ct0 = Mth.cos(th0);
         float st1 = Mth.sin(th1), ct1 = Mth.cos(th1);

         for (int ix = 0; ix < lonSegs; ix++) {
            float u0 = (float)ix / lonSegs;
            float u1 = (float)(ix + 1) / lonSegs;
            float ph0 = u0 * ((float)Math.PI * 2.0F);
            float ph1 = u1 * ((float)Math.PI * 2.0F);

            evalHorizonPoint(cx, cy, cz, axisN, axisU, axisV, radius, stretchU, stretchV, st0, ct0, ph0, timeSec, spinSign, this.tmpA);
            evalHorizonPoint(cx, cy, cz, axisN, axisU, axisV, radius, stretchU, stretchV, st0, ct0, ph1, timeSec, spinSign, this.tmpB);
            evalHorizonPoint(cx, cy, cz, axisN, axisU, axisV, radius, stretchU, stretchV, st1, ct1, ph1, timeSec, spinSign, this.tmpC);
            evalHorizonPoint(cx, cy, cz, axisN, axisU, axisV, radius, stretchU, stretchV, st1, ct1, ph0, timeSec, spinSign, this.tmpD);

            emitSphereQuad(
               this.opaqueBuilder, cx, cy, cz, axisN, axisU, axisV, stretchU, stretchV,
               this.tmpA, u0, v0, this.tmpB, u1, v0, this.tmpC, u1, v1, this.tmpD, u0, v1,
               0.85F, magMix, bpMix, alpha, PART_HORIZON, seedByte, pulseByte, collapseByte
            );
            this.opaqueVerts += 6;
         }
      }
   }

   private static void evalHorizonPoint(
      float cx, float cy, float cz,
      Vector3f axisN, Vector3f axisU, Vector3f axisV,
      float radius, float stretchU, float stretchV,
      float sinTh, float cosTh, float phi, float timeSec, float spinSign,
      Vector3f out
   ) {
      float cp = Mth.cos(phi);
      float sp = Mth.sin(phi);
      // 极克制的非欧多极引力谐波呼吸起伏，使黑洞视界显得活生生在扭转
      float wave = 1.0F + 0.055F * Mth.sin(phi * 3.0F + cosTh * 4.0F - timeSec * 6.5F * spinSign);
      float lu = sinTh * cp * stretchU * radius * wave;
      float lv = sinTh * sp * stretchV * radius * wave;
      float ln = cosTh * radius * wave;
      out.set(
         cx + axisU.x * lu + axisV.x * lv + axisN.x * ln,
         cy + axisU.y * lu + axisV.y * lv + axisN.y * ln,
         cz + axisU.z * lu + axisV.z * lv + axisN.z * ln
      );
   }

   /** 部件 1：6 条真 3D 立体对数螺旋空间旋臂（暗曜厚重脊骨 × 单侧切伦科夫双锋丝，盘旋坠入黑洞）。 */
   public void addSpiralArms(
      FxFrame frame,
      Vec3 center,
      Vector3f axisN,
      Vector3f axisU,
      Vector3f axisV,
      float outerR,
      float innerR,
      float spinPhase,
      float spinSign,
      float open01,
      float collapse01,
      float snapPulse,
      float magMix,
      float bpMix,
      float alpha,
      int seedBase
   ) {
      if (outerR <= innerR + 0.04F || alpha <= 0.005F) {
         return;
      }
      float cx = (float)(center.x - frame.camera.x);
      float cy = (float)(center.y - frame.camera.y);
      float cz = (float)(center.z - frame.camera.z);
      float camDist = (float)Math.sqrt(cx * cx + cy * cy + cz * cz);
      float baseWidth = Math.max(0.082F * (1.0F + 0.25F * snapPulse), camDist * 0.0056F);

      // 2 条极纤薄优雅的深渊水墨牵引丝带（仅轻抱扭曲活体坠入视界，绝不杂乱遮挡主体！）
      int arms = 2;
      int steps = 36;
      int pulseByte = Mth.clamp(Math.round(snapPulse * 255.0F), 0, 255);
      int collapseByte = Mth.clamp(Math.round(collapse01 * 255.0F), 0, 255);

      for (int arm = 0; arm < arms; arm++) {
         int h = ((seedBase + arm * 97) * 73856093) ^ (arm * 19349663);
         float h0 = ((h & 0xFF) / 255.0F);
         float h1 = (((h >>> 8) & 0xFF) / 255.0F);
         float h2 = (((h >>> 16) & 0xFF) / 255.0F);
         float armBase = ((float)Math.PI * 2.0F * arm) / arms + (h0 - 0.5F) * 0.72F + spinPhase * (0.82F + 0.42F * h1);
         float armOuterR = outerR * (0.76F + 0.44F * h1);
         float armInnerR = innerR * (0.94F + 0.24F * h2);
         float depthWave = ((arm & 1) == 0 ? 1.0F : -1.0F) * (0.28F + 0.32F * h0) * armOuterR * (1.0F - 0.65F * collapse01);
         float twistTurns = 2.0F + 1.3F * h2 + 0.9F * open01;
         float armMag = Mth.clamp(magMix + ((arm & 1) == 0 ? 0.16F : -0.14F), 0.0F, 1.0F);
         float armWidthScale = 0.65F + 0.68F * h0;
         int seedByte = (seedBase + arm * 53) & 0xFF;

         float prevLx = 0.0F, prevLy = 0.0F, prevLz = 0.0F;
         float prevRx = 0.0F, prevRy = 0.0F, prevRz = 0.0F;
         float prevNx = 0.0F, prevNy = 1.0F, prevNz = 0.0F;

         for (int s = 0; s < steps; s++) {
            float k = (float)s / (steps - 1);
            float inv = 1.0F - k;
            float r = Mth.lerp((float)Math.pow(k, 0.72), armOuterR, armInnerR);
            float ang = armBase + spinSign * k * twistTurns;
            float ca = Mth.cos(ang);
            float sa = Mth.sin(ang);
            float axial = depthWave * inv * Mth.sin(k * (float)Math.PI + h1 * 1.4F);

            float px = cx + axisU.x * (r * ca) + axisV.x * (r * sa) + axisN.x * axial;
            float py = cy + axisU.y * (r * ca) + axisV.y * (r * sa) + axisN.y * axial;
            float pz = cz + axisU.z * (r * ca) + axisV.z * (r * sa) + axisN.z * axial;

            float radX = axisU.x * ca + axisV.x * sa;
            float radY = axisU.y * ca + axisV.y * sa;
            float radZ = axisU.z * ca + axisV.z * sa;
            float tiltA = 0.55F + 0.35F * h2;
            float sideX = radX * tiltA + axisN.x * (1.0F - tiltA * 0.45F);
            float sideY = radY * tiltA + axisN.y * (1.0F - tiltA * 0.45F);
            float sideZ = radZ * tiltA + axisN.z * (1.0F - tiltA * 0.45F);
            float sLen = (float)Math.sqrt(sideX * sideX + sideY * sideY + sideZ * sideZ);
            if (sLen > 1.0E-4F) {
               sideX /= sLen; sideY /= sLen; sideZ /= sLen;
            }
            float sinEnv = (float)Math.pow(Math.max(0.0, Math.sin(k * Math.PI)), 1.50);
            float hw = baseWidth * armWidthScale * sinEnv * (0.26F + 0.74F * (1.0F - k * 0.48F));

            float lx = px - sideX * hw, ly = py - sideY * hw, lz = pz - sideZ * hw;
            float rx = px + sideX * hw, ry = py + sideY * hw, rz = pz + sideZ * hw;
            float nx = axisN.x * 0.75F - radX * 0.66F;
            float ny = axisN.y * 0.75F - radY * 0.66F;
            float nz = axisN.z * 0.75F - radZ * 0.66F;

            if (s > 0) {
               float u0 = (float)(s - 1) / (steps - 1);
               emitRibbonQuad(
                  this.ribbonBuilder,
                  prevLx, prevLy, prevLz, prevRx, prevRy, prevRz,
                  rx, ry, rz, lx, ly, lz,
                  u0, k, prevNx, prevNy, prevNz, nx, ny, nz,
                  0.85F + 0.35F * snapPulse, armMag, bpMix, alpha,
                  PART_SPIRAL_ARM, seedByte, pulseByte, collapseByte
               );
               this.ribbonVerts += 6;
            }
            prevLx = lx; prevLy = ly; prevLz = lz;
            prevRx = rx; prevRy = ry; prevRz = rz;
            prevNx = nx; prevNy = ny; prevNz = nz;
         }
      }
   }

   /**
    * 部件 2：14 枚环绕奇点 3D 开普勒轨道翻滚的破碎黑曜空间镜晶（写入共享 D24，彻底取代简陋粗刻度箍环！）。
    * 每片碎镜带双面锐利棱晶厚度与随机倾角，随向心张力加速内缩并被事件视界真实前后遮挡。
    */
   public void addShearRings(
      FxFrame frame,
      Vec3 center,
      Vector3f axisN,
      Vector3f axisU,
      Vector3f axisV,
      float radiusA,
      float radiusB,
      float spinRad,
      float snapPulse,
      float magMix,
      float bpMix,
      float alpha,
      int seedBase
   ) {
      if (alpha <= 0.005F) {
         return;
      }
      float cx = (float)(center.x - frame.camera.x);
      float cy = (float)(center.y - frame.camera.y);
      float cz = (float)(center.z - frame.camera.z);
      int pulseByte = Mth.clamp(Math.round(snapPulse * 255.0F), 0, 255);
      // 精简为 8 枚极锐修长的深黑曜空间碎镜（仅在裂界斩断后迸出并随螺旋加速卷入黑渊，蓄压期零杂物！）
      int shardCount = 8;

      for (int i = 0; i < shardCount; i++) {
         int h = ((seedBase + i * 131) * 73856093) ^ (i * 83492791);
         float h0 = (h & 0xFF) / 255.0F;
         float h1 = ((h >>> 8) & 0xFF) / 255.0F;
         float h2 = ((h >>> 16) & 0xFF) / 255.0F;
         float h3 = ((h >>> 24) & 0xFF) / 255.0F;

         float orbR = Mth.lerp(h0, radiusB * 0.72F, radiusA * 1.18F);
         float orbAng = ((float)Math.PI * 2.0F * i) / shardCount + h1 * 0.55F + spinRad * (1.20F + 0.95F * (1.0F - h0));
         float ca = Mth.cos(orbAng), sa = Mth.sin(orbAng);
         float axOff = (h2 - 0.5F) * orbR * 0.58F;

         float sx = cx + axisU.x * (orbR * ca) + axisV.x * (orbR * sa) + axisN.x * axOff;
         float sy = cy + axisU.y * (orbR * ca) + axisV.y * (orbR * sa) + axisN.y * axOff;
         float sz = cz + axisU.z * (orbR * ca) + axisV.z * (orbR * sa) + axisN.z * axOff;

         // 碎镜自身 3D 局部正交架（沿切线流向倾斜翻滚，呈现破碎现实镜片质感）
         Vector3f tang = new Vector3f(
            -axisU.x * sa + axisV.x * ca,
            -axisU.y * sa + axisV.y * ca,
            -axisU.z * sa + axisV.z * ca
         ).normalize();
         Vector3f rad = new Vector3f(
            axisU.x * ca + axisV.x * sa,
            axisU.y * ca + axisV.y * sa,
            axisU.z * ca + axisV.z * sa
         ).normalize();
         float roll = spinRad * (1.4F + 1.6F * h3) + h2 * 6.283F;
         float cr = Mth.cos(roll), sr = Mth.sin(roll);
         Vector3f sSide = new Vector3f(rad).mul(cr).fma(sr, axisN).normalize();
         Vector3f sNorm = new Vector3f(tang).cross(sSide).normalize();

         // 锋利匕首状破碎空间玻璃薄晶（修长凌厉、拒绝矮胖菱形风筝感！）
         float len = (0.14F + 0.22F * h3) * (0.72F + 0.26F * radiusA);
         float wid = len * (0.16F + 0.14F * h1);
         float thick = Math.max(0.012F, wid * 0.24F);
         this.emitSpaceCrystalShard(
            sx, sy, sz, tang, sSide, sNorm, len, wid, thick,
            0.85F + 0.35F * snapPulse, magMix, bpMix, alpha, (seedBase + i * 29) & 0xFF, pulseByte
         );
      }
   }

   /** 构建单枚真 3D 六面双尖菱晶碎片（正反各 4 面棱锥体 = 8 三角面，零纸片感，写入共享 D24）。 */
   private void emitSpaceCrystalShard(
      float cx, float cy, float cz,
      Vector3f dir, Vector3f side, Vector3f norm,
      float halfLen, float halfWid, float halfThick,
      float energy, float magMix, float bpMix, float alpha, int seedByte, int pulseByte
   ) {
      float fx = cx + dir.x * halfLen, fy = cy + dir.y * halfLen, fz = cz + dir.z * halfLen;
      float bx = cx - dir.x * (halfLen * 0.78F), by = cy - dir.y * (halfLen * 0.78F), bz = cz - dir.z * (halfLen * 0.78F);
      float lx = cx - side.x * halfWid, ly = cy - side.y * halfWid, lz = cz - side.z * halfWid;
      float rx = cx + side.x * halfWid, ry = cy + side.y * halfWid, rz = cz + side.z * halfWid;
      float ux = cx + norm.x * halfThick, uy = cy + norm.y * halfThick, uz = cz + norm.z * halfThick;
      float dx = cx - norm.x * halfThick, dy = cy - norm.y * halfThick, dz = cz - norm.z * halfThick;

      // 上棱冠 4 个尖晶面 + 下棱底 4 个尖晶面
      emitCrystalTri(this.opaqueBuilder, fx, fy, fz, rx, ry, rz, ux, uy, uz, 0.5F, 0.0F, 1.0F, 0.5F, 0.5F, 0.5F, energy, magMix, bpMix, alpha, seedByte, pulseByte);
      emitCrystalTri(this.opaqueBuilder, rx, ry, rz, bx, by, bz, ux, uy, uz, 1.0F, 0.5F, 0.5F, 1.0F, 0.5F, 0.5F, energy, magMix, bpMix, alpha, seedByte, pulseByte);
      emitCrystalTri(this.opaqueBuilder, bx, by, bz, lx, ly, lz, ux, uy, uz, 0.5F, 1.0F, 0.0F, 0.5F, 0.5F, 0.5F, energy, magMix, bpMix, alpha, seedByte, pulseByte);
      emitCrystalTri(this.opaqueBuilder, lx, ly, lz, fx, fy, fz, ux, uy, uz, 0.0F, 0.5F, 0.5F, 0.0F, 0.5F, 0.5F, energy, magMix, bpMix, alpha, seedByte, pulseByte);

      emitCrystalTri(this.opaqueBuilder, fx, fy, fz, dx, dy, dz, rx, ry, rz, 0.5F, 0.0F, 0.5F, 0.5F, 1.0F, 0.5F, energy * 0.85F, magMix, bpMix, alpha, seedByte, pulseByte);
      emitCrystalTri(this.opaqueBuilder, rx, ry, rz, dx, dy, dz, bx, by, bz, 1.0F, 0.5F, 0.5F, 0.5F, 0.5F, 1.0F, energy * 0.85F, magMix, bpMix, alpha, seedByte, pulseByte);
      emitCrystalTri(this.opaqueBuilder, bx, by, bz, dx, dy, dz, lx, ly, lz, 0.5F, 1.0F, 0.5F, 0.5F, 0.0F, 0.5F, energy * 0.85F, magMix, bpMix, alpha, seedByte, pulseByte);
      emitCrystalTri(this.opaqueBuilder, lx, ly, lz, dx, dy, dz, fx, fy, fz, 0.0F, 0.5F, 0.5F, 0.5F, 0.5F, 0.0F, energy * 0.85F, magMix, bpMix, alpha, seedByte, pulseByte);
      this.opaqueVerts += 24;
   }

   private static void emitCrystalTri(
      BufferBuilder buf,
      float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
      float ua, float va, float ub, float vb, float uc, float vc,
      float energy, float magMix, float bpMix, float alpha, int seedByte, int pulseByte
   ) {
      float e1x = bx - ax, e1y = by - ay, e1z = bz - az;
      float e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
      float nx = e1y * e2z - e1z * e2y;
      float ny = e1z * e2x - e1x * e2z;
      float nz = e1x * e2y - e1y * e2x;
      float nLen = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
      if (nLen > 1.0E-5F) { nx /= nLen; ny /= nLen; nz /= nLen; } else { nx = 0.0F; ny = 1.0F; nz = 0.0F; }
      buf.addVertex(ax, ay, az).setColor(energy, magMix, bpMix, alpha).setUv(ua, va).setUv1(PART_SHEAR_RING, seedByte).setUv2(pulseByte, 0).setNormal(nx, ny, nz);
      buf.addVertex(bx, by, bz).setColor(energy, magMix, bpMix, alpha).setUv(ub, vb).setUv1(PART_SHEAR_RING, seedByte).setUv2(pulseByte, 0).setNormal(nx, ny, nz);
      buf.addVertex(cx, cy, cz).setColor(energy, magMix, bpMix, alpha).setUv(uc, vc).setUv1(PART_SHEAR_RING, seedByte).setUv2(pulseByte, 0).setNormal(nx, ny, nz);
   }

   /** 部件 3：临界裂界斩断双侧 3D 空间刀锋翼（沿奇点黄金斜裂轴向左右破空劈开，呼应 Stage 4「线破圆」断口构图）。 */
   public void addSnapConesAndFlare(
      FxFrame frame,
      Vec3 center,
      Vector3f axisN,
      Vector3f axisU,
      Vector3f axisV,
      float coneLen,
      float baseR,
      float topR,
      float pulse01,
      float magMix,
      float bpMix,
      float alpha,
      int seedByte
   ) {
      if (alpha <= 0.005F || pulse01 <= 0.005F) {
         return;
      }
      float cx = (float)(center.x - frame.camera.x);
      float cy = (float)(center.y - frame.camera.y);
      float cz = (float)(center.z - frame.camera.z);
      int pulseByte = Mth.clamp(Math.round(pulse01 * 255.0F), 0, 255);

      float spinSign = ((seedByte & 1) == 0) ? 1.0F : -1.0F;
      float tearTilt = (0.28F + 0.14F * ((seedByte & 0x3F) / 63.0F)) * spinSign;
      float cT = Mth.cos(tearTilt), sT = Mth.sin(tearTilt);
      float dirX = axisU.x * cT + axisV.x * sT;
      float dirY = axisU.y * cT + axisV.y * sT;
      float dirZ = axisU.z * cT + axisV.z * sT;
      float nrmX = -axisU.x * sT + axisV.x * cT;
      float nrmY = -axisU.y * sT + axisV.y * cT;
      float nrmZ = -axisU.z * sT + axisV.z * cT;

      // 自视界外沿向左右劈开的两道极锐 3D 十字刀锋空间撕裂翼（绝不侵占纯黑核心，立体穿插感拉满！）
      float rStart = Math.max(baseR * 1.45F, 0.56F);
      float rEnd = Math.max(rStart + 1.15F, topR * 1.38F);
      float hwBase = 0.048F * (0.55F + 0.45F * pulse01);
      float hwTip = 0.003F;

      for (int side = 0; side < 2; side++) {
         float sgn = (side == 0) ? 1.0F : -1.0F;
         float p0x = cx + dirX * (sgn * rStart), p0y = cy + dirY * (sgn * rStart), p0z = cz + dirZ * (sgn * rStart);
         float p1x = cx + dirX * (sgn * rEnd), p1y = cy + dirY * (sgn * rEnd), p1z = cz + dirZ * (sgn * rEnd);

         // 正交双刃面：360° 任意视角均为极薄刀锋而非纸片
         emitRibbonQuad(
            this.ribbonBuilder,
            p0x - nrmX * hwBase, p0y - nrmY * hwBase, p0z - nrmZ * hwBase,
            p0x + nrmX * hwBase, p0y + nrmY * hwBase, p0z + nrmZ * hwBase,
            p1x + nrmX * hwTip, p1y + nrmY * hwTip, p1z + nrmZ * hwTip,
            p1x - nrmX * hwTip, p1y - nrmY * hwTip, p1z - nrmZ * hwTip,
            0.0F, 1.0F, axisN.x, axisN.y, axisN.z, axisN.x, axisN.y, axisN.z,
            0.92F, magMix, bpMix, alpha * 0.90F,
            PART_SNAP_CONE, (seedByte + side * 41) & 0xFF, pulseByte, 0
         );
         emitRibbonQuad(
            this.ribbonBuilder,
            p0x - axisN.x * (hwBase * 0.72F), p0y - axisN.y * (hwBase * 0.72F), p0z - axisN.z * (hwBase * 0.72F),
            p0x + axisN.x * (hwBase * 0.72F), p0y + axisN.y * (hwBase * 0.72F), p0z + axisN.z * (hwBase * 0.72F),
            p1x + axisN.x * hwTip, p1y + axisN.y * hwTip, p1z + axisN.z * hwTip,
            p1x - axisN.x * hwTip, p1y - axisN.y * hwTip, p1z - axisN.z * hwTip,
            0.0F, 1.0F, nrmX, nrmY, nrmZ, nrmX, nrmY, nrmZ,
            0.82F, magMix, bpMix, alpha * 0.72F,
            PART_SNAP_CONE, (seedByte + side * 41 + 17) & 0xFF, pulseByte, 0
         );
         this.ribbonVerts += 12;
      }
   }

   /** 部件 4：独立单链空间折跃裂丝（纤锐深靛暗核 × 冰青脉冲丝，拒绝僵硬大白棍）。 */
   public void addHopArc(
      FxFrame frame,
      Vec3 from,
      Vec3 to,
      long seed,
      float drawProg,
      float alpha,
      float scale,
      float bpMix
   ) {
      if (alpha <= 0.005F || drawProg <= 0.02F) {
         return;
      }
      int segs = 24;
      int seedByte = (int)(seed & 0xFFL);
      float halfW = 0.026F * scale;
      Vec3 prev = WorldRiftPattern.hopArcPoint(from, to, 0.0, seed);
      for (int i = 1; i <= segs; i++) {
         double t = (double)i / segs * drawProg;
         Vec3 curr = WorldRiftPattern.hopArcPoint(from, to, t, seed);
         this.emitCrossedBeamSegment(frame, prev, curr, (float)(i - 1) / segs, (float)i / segs,
            halfW, 0.78F, 0.42F, bpMix, alpha * 0.85F, PART_HOP_ARC, seedByte, 160);
         prev = curr;
      }
   }

   /** 部件 5：断空 × 神威多奇点共振引力导轨与潮汐连线（弯曲吸入张力弧）。 */
   public void addResonanceRail(
      FxFrame frame,
      Vec3 start,
      Vec3 end,
      float archHeight,
      float width,
      float energy,
      float magMix,
      float bpMix,
      float alpha,
      int seedByte
   ) {
      if (alpha <= 0.005F || start.distanceToSqr(end) < 0.04) {
         return;
      }
      int segs = 10;
      Vec3 mid = start.lerp(end, 0.5).add(0.0, archHeight, 0.0);
      Vec3 prev = start;
      for (int i = 1; i <= segs; i++) {
         double t = (double)i / segs;
         double inv = 1.0 - t;
         Vec3 curr = new Vec3(
            inv * inv * start.x + 2.0 * inv * t * mid.x + t * t * end.x,
            inv * inv * start.y + 2.0 * inv * t * mid.y + t * t * end.y,
            inv * inv * start.z + 2.0 * inv * t * mid.z + t * t * end.z
         );
         this.emitCrossedBeamSegment(frame, prev, curr, (float)(i - 1) / segs, (float)i / segs,
            width, energy, magMix, bpMix, alpha, PART_RESONANCE_RAIL, seedByte, 160);
         prev = curr;
      }
   }

   private void emitCrossedBeamSegment(
      FxFrame frame, Vec3 a, Vec3 b, float u0, float u1,
      float halfW, float energy, float magMix, float bpMix, float alpha, int partType, int seedByte, int pulseByte
   ) {
      float ax = (float)(a.x - frame.camera.x), ay = (float)(a.y - frame.camera.y), az = (float)(a.z - frame.camera.z);
      float bx = (float)(b.x - frame.camera.x), by = (float)(b.y - frame.camera.y), bz = (float)(b.z - frame.camera.z);
      float dx = bx - ax, dy = by - ay, dz = bz - az;
      float len = (float)Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (len < 1.0E-4F) {
         return;
      }
      dx /= len; dy /= len; dz /= len;
      float rx, ry, rz;
      if (Math.abs(dy) < 0.92F) {
         rx = -dz; ry = 0.0F; rz = dx;
      } else {
         rx = 1.0F; ry = 0.0F; rz = 0.0F;
      }
      float rLen = (float)Math.sqrt(rx * rx + ry * ry + rz * rz);
      rx /= rLen; ry /= rLen; rz /= rLen;
      float ux = dy * rz - dz * ry;
      float uy = dz * rx - dx * rz;
      float uz = dx * ry - dy * rx;

      // 两个正交丝带构成真 3D 十字束，任意 360° 视角均无侧面变纸片问题
      emitRibbonQuad(this.ribbonBuilder,
         ax - rx * halfW, ay - ry * halfW, az - rz * halfW,
         ax + rx * halfW, ay + ry * halfW, az + rz * halfW,
         bx + rx * halfW, by + ry * halfW, bz + rz * halfW,
         bx - rx * halfW, by - ry * halfW, bz - rz * halfW,
         u0, u1, ux, uy, uz, ux, uy, uz, energy, magMix, bpMix, alpha, partType, seedByte, pulseByte, 0);
      emitRibbonQuad(this.ribbonBuilder,
         ax - ux * halfW, ay - uy * halfW, az - uz * halfW,
         ax + ux * halfW, ay + uy * halfW, az + uz * halfW,
         bx + ux * halfW, by + uy * halfW, bz + uz * halfW,
         bx - ux * halfW, by - uy * halfW, bz - uz * halfW,
         u0, u1, rx, ry, rz, rx, ry, rz, energy, magMix, bpMix, alpha, partType, seedByte, pulseByte, 0);
      this.ribbonVerts += 12;
   }

   private static void emitSphereQuad(
      BufferBuilder buf,
      float cx, float cy, float cz,
      Vector3f axisN, Vector3f axisU, Vector3f axisV, float stretchU, float stretchV,
      Vector3f a, float ua, float va, Vector3f b, float ub, float vb,
      Vector3f c, float uc, float vc, Vector3f d, float ud, float vd,
      float energy, float magMix, float bpMix, float alpha, int partType, int seedByte, int pulseByte, int collapseByte
   ) {
      emitSphereVert(buf, cx, cy, cz, axisN, axisU, axisV, stretchU, stretchV, a, ua, va, energy, magMix, bpMix, alpha, partType, seedByte, pulseByte, collapseByte);
      emitSphereVert(buf, cx, cy, cz, axisN, axisU, axisV, stretchU, stretchV, b, ub, vb, energy, magMix, bpMix, alpha, partType, seedByte, pulseByte, collapseByte);
      emitSphereVert(buf, cx, cy, cz, axisN, axisU, axisV, stretchU, stretchV, c, uc, vc, energy, magMix, bpMix, alpha, partType, seedByte, pulseByte, collapseByte);
      emitSphereVert(buf, cx, cy, cz, axisN, axisU, axisV, stretchU, stretchV, a, ua, va, energy, magMix, bpMix, alpha, partType, seedByte, pulseByte, collapseByte);
      emitSphereVert(buf, cx, cy, cz, axisN, axisU, axisV, stretchU, stretchV, c, uc, vc, energy, magMix, bpMix, alpha, partType, seedByte, pulseByte, collapseByte);
      emitSphereVert(buf, cx, cy, cz, axisN, axisU, axisV, stretchU, stretchV, d, ud, vd, energy, magMix, bpMix, alpha, partType, seedByte, pulseByte, collapseByte);
   }

   private static void emitSphereVert(
      BufferBuilder buf, float cx, float cy, float cz,
      Vector3f axisN, Vector3f axisU, Vector3f axisV, float stretchU, float stretchV,
      Vector3f p, float u, float v,
      float energy, float magMix, float bpMix, float alpha, int partType, int seedByte, int pulseByte, int collapseByte
   ) {
      // 精确解析椭球表面法线（消除 handoff 竖向裂隙上下尖端法线畸变与灰边！）
      float dx = p.x - cx, dy = p.y - cy, dz = p.z - cz;
      float du = (dx * axisU.x + dy * axisU.y + dz * axisU.z) / Math.max(stretchU * stretchU, 0.08F);
      float dv = (dx * axisV.x + dy * axisV.y + dz * axisV.z) / Math.max(stretchV * stretchV, 0.08F);
      float dn = dx * axisN.x + dy * axisN.y + dz * axisN.z;
      float nx = axisU.x * du + axisV.x * dv + axisN.x * dn;
      float ny = axisU.y * du + axisV.y * dv + axisN.y * dn;
      float nz = axisU.z * du + axisV.z * dv + axisN.z * dn;
      float nLen = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
      if (nLen > 1.0E-5F) {
         nx /= nLen; ny /= nLen; nz /= nLen;
      } else {
         nx = 0.0F; ny = 1.0F; nz = 0.0F;
      }
      buf.addVertex(p.x, p.y, p.z).setColor(energy, magMix, bpMix, alpha)
         .setUv(u, v).setUv1(partType, seedByte).setUv2(pulseByte, collapseByte).setNormal(nx, ny, nz);
   }

   private static void emitRibbonQuad(
      BufferBuilder buf,
      float ax, float ay, float az, float bx, float by, float bz,
      float cx, float cy, float cz, float dx, float dy, float dz,
      float u0, float u1, float n0x, float n0y, float n0z, float n1x, float n1y, float n1z,
      float energy, float magMix, float bpMix, float alpha, int partType, int seedByte, int pulseByte, int collapseByte
   ) {
      buf.addVertex(ax, ay, az).setColor(energy, magMix, bpMix, alpha).setUv(u0, 0.0F).setUv1(partType, seedByte).setUv2(pulseByte, collapseByte).setNormal(n0x, n0y, n0z);
      buf.addVertex(bx, by, bz).setColor(energy, magMix, bpMix, alpha).setUv(u0, 1.0F).setUv1(partType, seedByte).setUv2(pulseByte, collapseByte).setNormal(n0x, n0y, n0z);
      buf.addVertex(cx, cy, cz).setColor(energy, magMix, bpMix, alpha).setUv(u1, 1.0F).setUv1(partType, seedByte).setUv2(pulseByte, collapseByte).setNormal(n1x, n1y, n1z);
      buf.addVertex(ax, ay, az).setColor(energy, magMix, bpMix, alpha).setUv(u0, 0.0F).setUv1(partType, seedByte).setUv2(pulseByte, collapseByte).setNormal(n0x, n0y, n0z);
      buf.addVertex(cx, cy, cz).setColor(energy, magMix, bpMix, alpha).setUv(u1, 1.0F).setUv1(partType, seedByte).setUv2(pulseByte, collapseByte).setNormal(n1x, n1y, n1z);
      buf.addVertex(dx, dy, dz).setColor(energy, magMix, bpMix, alpha).setUv(u1, 0.0F).setUv1(partType, seedByte).setUv2(pulseByte, collapseByte).setNormal(n1x, n1y, n1z);
   }

   public void uploadFrame() {
      if (!this.building) {
         return;
      }
      this.building = false;
      this.opaqueVbo = uploadSingle(this.opaqueBuilder, this.opaqueVbo);
      this.opaqueBuilder = null;
      if (this.opaqueVbo == null) {
         this.opaqueVerts = 0;
      }
      this.ribbonVbo = uploadSingle(this.ribbonBuilder, this.ribbonVbo);
      this.ribbonBuilder = null;
      if (this.ribbonVbo == null) {
         this.ribbonVerts = 0;
      }
   }

   @Nullable
   private static VertexBuffer uploadSingle(@Nullable BufferBuilder builder, @Nullable VertexBuffer vbo) {
      if (builder == null) return vbo;
      MeshData rendered = builder.build();
      if (rendered == null) {
         return vbo;
      }
      if (vbo == null) {
         vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      vbo.bind();
      vbo.upload(rendered);
      VertexBuffer.unbind();
      return vbo;
   }

   /** Body SubPass 1：绘制事件视界球与厚壁箍环并写入共享 D24，作为 3D 实体与 Voronoi 碎块的硬件吞噬深度壳。 */
   public boolean drawOpaqueBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.worldRiftGeoBody;
      if (shader == null || this.opaqueVerts <= 0 || this.opaqueVbo == null) {
         return false;
      }
      return drawSingle(shader, this.opaqueVbo, frame, ctx, false, true);
   }

   /** Body SubPass 2：在 3D 扭曲实体之后绘制立体旋臂/激波/跃迁弧/引力导轨（读共享 D24 不写深度，实现真实环绕遮挡）。 */
   public boolean drawTranslucentBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.worldRiftGeoBody;
      if (shader == null || this.ribbonVerts <= 0 || this.ribbonVbo == null) {
         return false;
      }
      return drawSingle(shader, this.ribbonVbo, frame, ctx, false, false);
   }

   /** HDR Pass：读取共享 D24 深度不写深度，真加法绘制全部奇点高能锋线。 */
   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.worldRiftGeoHdr;
      if (shader == null) {
         return false;
      }
      boolean drew = false;
      if (this.opaqueVerts > 0 && this.opaqueVbo != null) {
         drew |= drawSingle(shader, this.opaqueVbo, frame, ctx, true, false);
      }
      if (this.ribbonVerts > 0 && this.ribbonVbo != null) {
         drew |= drawSingle(shader, this.ribbonVbo, frame, ctx, true, false);
      }
      return drew;
   }

   private static boolean drawSingle(
      ShaderInstance shader, VertexBuffer vbo, FxFrame frame, EnginePipeline.RenderContext ctx, boolean hdrPass, boolean writeDepth
   ) {
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(writeDepth && !hdrPass);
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
      shader.safeGetUniform("GeoMeta").set(ctx.noise3dTex() > 0 ? 1.0F : 0.0F, 0.0F, 0.0F, 0.0F);
      shader.setSampler("Sampler0", ctx.depthTex());

      vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
         return true;
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
   }

   private void discardOpen() {
      if (this.building) {
         this.building = false;
         if (this.opaqueBuilder != null) {
            try {
               MeshData a = this.opaqueBuilder.build();
               if (a != null) a.close();
            } catch (Throwable ignored) {}
            this.opaqueBuilder = null;
         }
         if (this.ribbonBuilder != null) {
            try {
               MeshData b = this.ribbonBuilder.build();
               if (b != null) b.close();
            } catch (Throwable ignored) {}
            this.ribbonBuilder = null;
         }
      }
   }

   public void destroy() {
      this.discardOpen();
      if (this.opaqueVbo != null) {
         this.opaqueVbo.close();
         this.opaqueVbo = null;
      }
      if (this.ribbonVbo != null) {
         this.ribbonVbo.close();
         this.ribbonVbo = null;
      }
      if (this.opaqueMem != null) {
         this.opaqueMem.close();
         this.opaqueMem = null;
      }
      if (this.ribbonMem != null) {
         this.ribbonMem.close();
         this.ribbonMem = null;
      }
      this.opaqueVerts = 0;
      this.ribbonVerts = 0;
   }
}
