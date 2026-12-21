package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.spatial_fracture;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃 SA「空间破碎·万象裂隙」实景 3D 机械黑曜双环炮 × 次元之花 × 3D 厚晶碎镜几何构建器。
 * <p>
 * 彻底淘汰旧版 2D 扁平贴纸圆环、半透明紫色塑料筒与肥皂泡：
 * <ul>
 *   <li>{@code solidVbo}（写共享 D24 硬件深度自遮挡）：10 顶点斜切倒角厚壁黑曜蓝钢双主炮环（含 45° 机械断口亮端盖与镂空槽）、
 *       4 组向轴心咬合的 3D 棱晶卡钳、炮口/爆心绝对漆黑史瓦西奇点核、3D 实景折射厚晶碎镜片与余韵主空间裂隙；</li>
 *   <li>{@code flowVbo}（不写深度，严禁切割自身暗体）：外暗内透空间吸积隧道、6 道收锋重墨黑曜×冰青螺旋导轨、
 *       暗曜墨芯空间断裂主光束、推进黑曜加速压环与次元之花 10 道巨型暗芯 3D 刀弧；</li>
 *   <li>{@code warpVbo}：Stage 2b 空气剪切折射扭曲掩码。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusSpatialFractureMeshBuilder {
   public static final int PART_CANNON_RING = 0;
   public static final int PART_CLAMP = 1;
   public static final int PART_CONDUIT = 2;
   public static final int PART_BEAM = 3;
   public static final int PART_SINGULARITY = 4;
   public static final int PART_DOMAIN_ARC = 5;
   public static final int PART_SHARD = 6;
   public static final int PART_PORTAL_RIFT = 7;

   @Nullable private ByteBufferBuilder solidMem;
   @Nullable private ByteBufferBuilder flowMem;
   @Nullable private ByteBufferBuilder warpMem;
   @Nullable private BufferBuilder solidBuilder;
   @Nullable private BufferBuilder flowBuilder;
   @Nullable private BufferBuilder warpBuilder;

   @Nullable private VertexBuffer solidVbo;
   @Nullable private VertexBuffer flowVbo;
   @Nullable private VertexBuffer warpVbo;

   private boolean solidReady;
   private boolean flowReady;
   private boolean warpReady;

   private final Vector3f tA = new Vector3f();
   private final Vector3f tB = new Vector3f();
   private final Vector3f tC = new Vector3f();
   private final Vector3f tD = new Vector3f();
   private final Vector3f tN = new Vector3f();

   public void beginBuild() {
      this.discardOpen();
      this.solidReady = false;
      this.flowReady = false;
      this.warpReady = false;
      if (this.solidMem == null) this.solidMem = new ByteBufferBuilder(262144);
      if (this.flowMem == null) this.flowMem = new ByteBufferBuilder(262144);
      if (this.warpMem == null) this.warpMem = new ByteBufferBuilder(131072);
      this.solidBuilder = new BufferBuilder(this.solidMem, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.flowBuilder = new BufferBuilder(this.flowMem, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.warpBuilder = new BufferBuilder(this.warpMem, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
   }

   public void finishAndUpload() {
      this.solidReady = uploadSingle(this.solidBuilder, this.ensureSolidVbo());
      this.flowReady = uploadSingle(this.flowBuilder, this.ensureFlowVbo());
      this.warpReady = uploadSingle(this.warpBuilder, this.ensureWarpVbo());
      this.solidBuilder = null;
      this.flowBuilder = null;
      this.warpBuilder = null;
   }

   private void discardOpen() {
      discardSingle(this.solidBuilder);
      discardSingle(this.flowBuilder);
      discardSingle(this.warpBuilder);
      this.solidBuilder = null;
      this.flowBuilder = null;
      this.warpBuilder = null;
   }

   private static void discardSingle(@Nullable BufferBuilder builder) {
      if (builder == null) return;
      try {
         MeshData stray = builder.build();
         if (stray != null) stray.close();
      } catch (Throwable ignored) {
      }
   }

   public boolean hasGeometry() {
      return this.solidReady || this.flowReady;
   }

   public boolean hasWarp() {
      return this.warpReady;
   }

   // ───────────────────────────── 1. 10 顶点斜切倒角厚壁黑曜蓝钢断弧炮环 ─────────────────────────────

   /**
    * 发射一段真实 3D 厚壁斜切倒角黑曜蓝钢断弧（8 顶点八角斜切截面 + 45° 机械断口亮端盖，写共享 D24 硬件深度）。
    */
   public void emitBeveledRingArc(
      Vector3f center,
      Vector3f axisU,
      Vector3f axisV,
      Vector3f axisN,
      float radius,
      float radialThick,
      float axialDepth,
      float startAngle,
      float endAngle,
      int segments,
      float overload,
      float bpMix,
      float tone,
      float alpha,
      int seedByte
   ) {
      if (alpha <= 0.005F || segments < 4 || endAngle <= startAngle + 0.01F) {
         return;
      }
      // 8 点倒角八边形截面（局部 r 偏移, 局部 n 偏移, vUv）
      float hr = radialThick * 0.5F;
      float hd = axialDepth * 0.5F;
      float br = hr * 0.68F;
      float bd = hd * 0.68F;
      float[] profR = {  hr,  br, -br, -hr, -hr, -br,  br,  hr };
      float[] profN = {  bd,  hd,  hd,  bd, -bd, -hd, -hd, -bd };
      float[] profV = { 0.0F, 0.14F, 0.36F, 0.50F, 0.64F, 0.86F, 0.94F, 1.0F };

      Vector3f[] prevRing = new Vector3f[8];
      Vector3f[] currRing = new Vector3f[8];
      for (int k = 0; k < 8; k++) {
         prevRing[k] = new Vector3f();
         currRing[k] = new Vector3f();
      }

      for (int s = 0; s <= segments; s++) {
         float frac = (float)s / segments;
         float ang = Mth.lerp(frac, startAngle, endAngle);
         float cs = Mth.cos(ang);
         float sn = Mth.sin(ang);
         float rx = axisU.x * cs + axisV.x * sn;
         float ry = axisU.y * cs + axisV.y * sn;
         float rz = axisU.z * cs + axisV.z * sn;

         // 两端做 45° 斜切机械断口倾角，告别平直管头
         float endCapSlope = (s == 0) ? -0.35F : (s == segments ? 0.35F : 0.0F);
         for (int k = 0; k < 8; k++) {
            float rr = radius + profR[k];
            float nn = profN[k] + profR[k] * endCapSlope;
            currRing[k].set(
               center.x + rx * rr + axisN.x * nn,
               center.y + ry * rr + axisN.y * nn,
               center.z + rz * rr + axisN.z * nn
            );
         }

         if (s > 0) {
            float u0 = (float)(s - 1) / segments;
            float u1 = frac;
            for (int k = 0; k < 8; k++) {
               int kn = (k + 1) & 7;
               this.computeTriNormal(prevRing[k], currRing[k], currRing[kn], this.tN);
               float edgeCapBoost = (s == 1 || s == segments) ? 0.45F : 0.0F;
               emitQuad(
                  this.solidBuilder,
                  prevRing[k], currRing[k], currRing[kn], prevRing[kn],
                  this.tN,
                  u0, profV[k], u1, profV[kn],
                  overload, bpMix, tone, alpha,
                  PART_CANNON_RING, seedByte, 0.5F, edgeCapBoost, 0.5F
               );
            }
         }
         // 端盖封闭（内凹暗膛 + 仅外圈 1.5px 金属亮切框：中心 auxB=0.0 沉黑，外缘 auxB=1.0 锐亮，彻底根除惨白泡沫断面！）
         if (s == 0 || s == segments) {
            float recessSign = (s == 0) ? 1.0F : -1.0F;
            Vector3f capCenter = new Vector3f(
               center.x + rx * radius + axisN.x * (recessSign * axialDepth * 0.20F),
               center.y + ry * radius + axisN.y * (recessSign * axialDepth * 0.20F),
               center.z + rz * radius + axisN.z * (recessSign * axialDepth * 0.20F)
            );
            Vector3f capNorm = new Vector3f(-axisU.x * sn + axisV.x * cs, -axisU.y * sn + axisV.y * cs, -axisU.z * sn + axisV.z * cs);
            if (s == 0) {
               capNorm.negate();
            }
            for (int k = 0; k < 8; k++) {
               int kn = (k + 1) & 7;
               emitTri(
                  this.solidBuilder,
                  capCenter, currRing[k], currRing[kn],
                  capNorm,
                  0.5F, 0.5F, 0.0F, 0.0F, 1.0F, 1.0F,
                  overload, bpMix, tone, alpha,
                  PART_CANNON_RING, seedByte, 0.95F, 0.96F, 0.0F, 1.0F, 1.0F
               );
            }
         }
         for (int k = 0; k < 8; k++) {
            prevRing[k].set(currRing[k]);
         }
      }
   }

   // ───────────────────────────── 2. 3D 机械黑曜磁轨导轨翼（修长折角沿炮轴夹持聚束，彻底告别粉尖小三角） ─────────────────────────────

   public void emitMechanicalClamp(
      Vector3f basePos,
      Vector3f inwardDir,
      Vector3f tangentDir,
      Vector3f axialDir,
      float length,
      float width,
      float thick,
      float overload,
      float bpMix,
      float alpha,
      int seedByte
   ) {
      if (alpha <= 0.005F) {
         return;
      }
      // 修长精悍黑曜磁轨卡尺导叶：紧贴炮环外沿流线伸出，收窄黑面体量避免蝙蝠翼遮挡，突出锐利机械棱线
      Vector3f foreTip = new Vector3f(basePos).fma(length * 0.52F, inwardDir).fma(length * 1.15F, axialDir);
      Vector3f innerRail = new Vector3f(basePos).fma(length * 0.38F, inwardDir).fma(length * 0.22F, axialDir);
      Vector3f aftRoot = new Vector3f(basePos).fma(length * 0.06F, inwardDir).fma(-length * 0.42F, axialDir);
      Vector3f outerSpine = new Vector3f(basePos).fma(-length * 0.08F, inwardDir).fma(length * 0.28F, axialDir);

      Vector3f sideL = new Vector3f(basePos).fma(length * 0.16F, inwardDir).fma(length * 0.26F, axialDir).fma(width * 0.28F, tangentDir);
      Vector3f sideR = new Vector3f(basePos).fma(length * 0.16F, inwardDir).fma(length * 0.26F, axialDir).fma(-width * 0.28F, tangentDir);

      // 内侧导能剃刀斜面（uv.x 在 innerRail -> foreTip 侧 = 1.0，仅内侧一线导能亮锋！）
      this.computeTriNormal(foreTip, innerRail, sideL, this.tN);
      emitTri(this.solidBuilder, foreTip, innerRail, sideL, this.tN, 1.0F, 1.0F, 1.0F, 0.25F, 0.18F, 0.5F,
         overload, bpMix, 0.30F, alpha, PART_CLAMP, seedByte, 0.90F, 0.85F, 0.5F);
      this.computeTriNormal(foreTip, sideR, innerRail, this.tN);
      emitTri(this.solidBuilder, foreTip, sideR, innerRail, this.tN, 1.0F, 1.0F, 0.18F, 0.5F, 1.0F, 0.25F,
         overload, bpMix, 0.70F, alpha, PART_CLAMP, seedByte, 0.90F, 0.85F, 0.5F);

      // 外脊重装黑曜护甲面（uv.x <= 0.35，沉稳冷冽黑曜暗钢）
      this.computeTriNormal(foreTip, sideL, outerSpine, this.tN);
      emitTri(this.solidBuilder, foreTip, sideL, outerSpine, this.tN, 0.45F, 1.0F, 0.18F, 0.5F, 0.0F, 0.45F,
         overload, bpMix, 0.18F, alpha, PART_CLAMP, seedByte, 0.35F, 0.40F, 0.5F);
      this.computeTriNormal(foreTip, outerSpine, sideR, this.tN);
      emitTri(this.solidBuilder, foreTip, outerSpine, sideR, this.tN, 0.45F, 1.0F, 0.0F, 0.45F, 0.18F, 0.5F,
         overload, bpMix, 0.22F, alpha, PART_CLAMP, seedByte, 0.35F, 0.40F, 0.5F);

      // 尾部锁扣斜面
      this.computeTriNormal(aftRoot, outerSpine, sideL, this.tN);
      emitTri(this.solidBuilder, aftRoot, outerSpine, sideL, this.tN, 0.0F, 0.0F, 0.0F, 0.45F, 0.18F, 0.5F,
         overload, bpMix, 0.15F, alpha, PART_CLAMP, seedByte, 0.20F, 0.25F, 0.5F);
      this.computeTriNormal(aftRoot, sideR, outerSpine, this.tN);
      emitTri(this.solidBuilder, aftRoot, sideR, outerSpine, this.tN, 0.0F, 0.0F, 0.18F, 0.5F, 0.0F, 0.45F,
         overload, bpMix, 0.15F, alpha, PART_CLAMP, seedByte, 0.20F, 0.25F, 0.5F);
      this.computeTriNormal(aftRoot, sideL, innerRail, this.tN);
      emitTri(this.solidBuilder, aftRoot, sideL, innerRail, this.tN, 0.35F, 0.0F, 0.18F, 0.5F, 1.0F, 0.25F,
         overload, bpMix, 0.40F, alpha, PART_CLAMP, seedByte, 0.55F, 0.50F, 0.5F);
      this.computeTriNormal(aftRoot, innerRail, sideR, this.tN);
      emitTri(this.solidBuilder, aftRoot, innerRail, sideR, this.tN, 0.35F, 0.0F, 1.0F, 0.25F, 0.18F, 0.5F,
         overload, bpMix, 0.40F, alpha, PART_CLAMP, seedByte, 0.55F, 0.50F, 0.5F);
   }

   // ───────────────────────────── 3. 收锋重墨黑曜螺旋导轨 & 暗芯断裂光束 ─────────────────────────────

   public void emitCameraRibbon(
      Vector3f[] points,
      float[] widths,
      float[] alphas,
      int partId,
      float overload,
      float bpMix,
      float tone,
      int seedByte,
      boolean emitWarp
   ) {
      int n = points.length;
      if (n < 2) {
         return;
      }
      Vector3f prevL = new Vector3f();
      Vector3f prevR = new Vector3f();
      Vector3f currL = new Vector3f();
      Vector3f currR = new Vector3f();
      Vector3f dir = new Vector3f();
      Vector3f side = new Vector3f();
      Vector3f norm = new Vector3f();

      for (int i = 0; i < n; i++) {
         Vector3f p = points[i];
         if (i == 0) {
            dir.set(points[1]).sub(p);
         } else if (i == n - 1) {
            dir.set(p).sub(points[n - 2]);
         } else {
            dir.set(points[i + 1]).sub(points[i - 1]);
         }
         if (dir.lengthSquared() < 1.0E-6F) {
            dir.set(0.0F, 1.0F, 0.0F);
         } else {
            dir.normalize();
         }
         // 相机位于原点，朝向相机法线 = -p
         side.set(-p.x, -p.y, -p.z);
         if (side.lengthSquared() < 1.0E-5F) {
            side.set(0.0F, 0.0F, 1.0F);
         }
         side.cross(dir);
         if (side.lengthSquared() < 1.0E-6F) {
            side.set(1.0F, 0.0F, 0.0F);
         } else {
            side.normalize();
         }
         norm.set(dir).cross(side).normalize();
         float hw = widths[i];
         currL.set(p).fma(hw, side);
         currR.set(p).fma(-hw, side);

         if (i > 0) {
            float u0 = (float)(i - 1) / (n - 1);
            float u1 = (float)i / (n - 1);
            float a = Math.max(alphas[i - 1], alphas[i]);
            if (a > 0.005F) {
               emitQuad(this.flowBuilder, prevL, currL, currR, prevR, norm,
                  u0, 0.0F, u1, 1.0F, overload, bpMix, tone, a, partId, seedByte, 0.5F, 0.5F, 0.5F);
               if (emitWarp) {
                  emitQuad(this.warpBuilder, prevL, currL, currR, prevR, norm,
                     u0, 0.0F, u1, 1.0F, overload, bpMix, tone, a * 0.72F, partId, seedByte, 0.5F, 0.5F, 0.5F);
               }
            }
         }
         prevL.set(currL);
         prevR.set(currR);
      }
   }

   // ───────────────────────────── 4. 绝对漆黑史瓦西奇点核（写共享 D24 吞噬一切前景） ─────────────────────────────

   public void emitSingularitySphere(Vector3f center, float radius, int stacks, int slices, float overload, float bpMix, float alpha, int seedByte) {
      if (alpha <= 0.005F || radius <= 0.02F) {
         return;
      }
      for (int i = 0; i < stacks; i++) {
         float v0 = (float)i / stacks;
         float v1 = (float)(i + 1) / stacks;
         float phi0 = (v0 - 0.5F) * Mth.PI;
         float phi1 = (v1 - 0.5F) * Mth.PI;
         float c0 = Mth.cos(phi0), s0 = Mth.sin(phi0);
         float c1 = Mth.cos(phi1), s1 = Mth.sin(phi1);
         for (int j = 0; j < slices; j++) {
            float u0 = (float)j / slices;
            float u1 = (float)(j + 1) / slices;
            float th0 = u0 * Mth.TWO_PI;
            float th1 = u1 * Mth.TWO_PI;
            float ct0 = Mth.cos(th0), st0 = Mth.sin(th0);
            float ct1 = Mth.cos(th1), st1 = Mth.sin(th1);

            this.tA.set(c0 * ct0, s0, c0 * st0);
            this.tB.set(c1 * ct0, s1, c1 * st0);
            this.tC.set(c1 * ct1, s1, c1 * st1);
            this.tD.set(c0 * ct1, s0, c0 * st1);

            Vector3f pA = new Vector3f(center).fma(radius, this.tA);
            Vector3f pB = new Vector3f(center).fma(radius, this.tB);
            Vector3f pC = new Vector3f(center).fma(radius, this.tC);
            Vector3f pD = new Vector3f(center).fma(radius, this.tD);
            this.tN.set(this.tA).add(this.tB).add(this.tC).add(this.tD).normalize();
            emitQuad(this.solidBuilder, pA, pB, pC, pD, this.tN,
               u0, v0, u1, v1, overload, bpMix, 0.5F, alpha, PART_SINGULARITY, seedByte, 0.5F, 0.5F, 0.5F);
         }
      }
   }

   // ───────────────────────────── 5. 次元之花 10 道黑曜暗芯巨型 3D 刀弧 ─────────────────────────────

   public void emitDomainSlashArc(
      Vector3f center,
      Vector3f axisU,
      Vector3f axisV,
      float innerR,
      float outerR,
      float startAng,
      float endAng,
      int segments,
      float headFrac,
      float tailFrac,
      float overload,
      float bpMix,
      float tone,
      float alpha,
      int seedByte
   ) {
      if (alpha <= 0.005F || segments < 4 || tailFrac >= headFrac - 0.01F) {
         return;
      }
      Vector3f arcNorm = new Vector3f(axisU).cross(axisV).normalize();
      Vector3f prevIn = new Vector3f();
      Vector3f prevOut = new Vector3f();
      Vector3f currIn = new Vector3f();
      Vector3f currOut = new Vector3f();

      for (int i = 0; i <= segments; i++) {
         float frac = (float)i / segments;
         float ang = Mth.lerp(frac, startAng, endAng);
         float cs = Mth.cos(ang);
         float sn = Mth.sin(ang);
         float dx = axisU.x * cs + axisV.x * sn;
         float dy = axisU.y * cs + axisV.y * sn;
         float dz = axisU.z * cs + axisV.z * sn;
         // 刃弧两头自然削尖收锋
         float taper = Mth.sin(frac * Mth.PI);
         float curInR = Mth.lerp(taper, outerR * 0.96F, innerR);
         currIn.set(center.x + dx * curInR, center.y + dy * curInR, center.z + dz * curInR);
         currOut.set(center.x + dx * outerR, center.y + dy * outerR, center.z + dz * outerR);
         if (i > 0) {
            float u0 = (float)(i - 1) / segments;
            emitQuad(this.flowBuilder, prevIn, currIn, currOut, prevOut, arcNorm,
               u0, 0.0F, frac, 1.0F, overload, bpMix, tone, alpha, PART_DOMAIN_ARC, seedByte, headFrac, 0.85F, tailFrac);
            emitQuad(this.warpBuilder, prevIn, currIn, currOut, prevOut, arcNorm,
               u0, 0.0F, frac, 1.0F, overload, bpMix, tone, alpha * 0.78F, PART_DOMAIN_ARC, seedByte, headFrac, 0.85F, tailFrac);
         }
         prevIn.set(currIn);
         prevOut.set(currOut);
      }
   }

   // ───────────────────────────── 6. 3D 实景折射厚晶五边形碎镜片（单侧迎光倒角，写 D24） ─────────────────────────────

   public void emitFloatingMirrorShard(
      Vector3f center,
      Vector3f axisU,
      Vector3f axisV,
      float size,
      float elong,
      float bpMix,
      float alpha,
      int seedByte
   ) {
      if (alpha <= 0.005F || size <= 0.04F) {
         return;
      }
      Vector3f norm = new Vector3f(axisU).cross(axisV);
      if (norm.lengthSquared() < 1.0E-5F) {
         return;
      }
      norm.normalize();

      // 非对称锐角五边形自然碎裂剪影（彻底告别正菱形与方形纸片！）
      float[] ax = {  0.00F,  0.54F,  0.34F, -0.46F, -0.58F };
      float[] ay = {  1.00F,  0.22F, -0.88F, -0.72F,  0.36F };
      float[] lit = { 1.00F,  0.92F,  0.14F,  0.08F,  0.35F }; // 仅右上两锋单侧迎光！

      Vector3f[] pts = new Vector3f[5];
      for (int i = 0; i < 5; i++) {
         pts[i] = new Vector3f(center)
            .fma(ax[i] * size * elong, axisU)
            .fma(ay[i] * size, axisV);
      }
      for (int i = 0; i < 5; i++) {
         int nxt = (i + 1) % 5;
         float edgeLit = 0.5F * (lit[i] + lit[nxt]);
         emitTri(this.solidBuilder, center, pts[i], pts[nxt], norm,
            0.5F, 0.5F, 0.5F + ax[i] * 0.5F, 0.5F + ay[i] * 0.5F, 0.5F + ax[nxt] * 0.5F, 0.5F + ay[nxt] * 0.5F,
            0.35F, bpMix, 0.45F, alpha, PART_SHARD, seedByte, 0.5F, 0.02F, edgeLit);
         emitTri(this.warpBuilder, center, pts[i], pts[nxt], norm,
            0.5F, 0.5F, 0.5F + ax[i] * 0.5F, 0.5F + ay[i] * 0.5F, 0.5F + ax[nxt] * 0.5F, 0.5F + ay[nxt] * 0.5F,
            0.35F, bpMix, 0.45F, alpha * 0.85F, PART_SHARD, seedByte, 0.5F, 0.25F, edgeLit);
      }
   }

   // ───────────────────────────── 7. 余韵中心高耸主空间裂隙（写 D24，预留 入口） ─────────────────────────────

   public void emitCenterPortalRift(Vector3f center, float halfW, float halfH, float bpMix, float alpha, int seedByte) {
      if (alpha <= 0.005F) {
         return;
      }
      Vector3f toCam = new Vector3f(-center.x, 0.0F, -center.z);
      if (toCam.lengthSquared() < 1.0E-5F) {
         toCam.set(0.0F, 0.0F, 1.0F);
      } else {
         toCam.normalize();
      }
      Vector3f right = new Vector3f(0.0F, 1.0F, 0.0F).cross(toCam).normalize();
      Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);

      Vector3f bl = new Vector3f(center).fma(-halfW, right).fma(-halfH, up);
      Vector3f br = new Vector3f(center).fma(halfW, right).fma(-halfH, up);
      Vector3f tr = new Vector3f(center).fma(halfW, right).fma(halfH, up);
      Vector3f tl = new Vector3f(center).fma(-halfW, right).fma(halfH, up);

      emitQuad(this.solidBuilder, bl, br, tr, tl, toCam,
         0.0F, 0.0F, 1.0F, 1.0F, 0.5F, bpMix, 0.5F, alpha, PART_PORTAL_RIFT, seedByte, 0.5F, 0.5F, 0.5F);
      emitQuad(this.warpBuilder, bl, br, tr, tl, toCam,
         0.0F, 0.0F, 1.0F, 1.0F, 0.5F, bpMix, 0.5F, alpha * 0.80F, PART_PORTAL_RIFT, seedByte, 0.5F, 0.5F, 0.5F);
   }

   // ───────────────────────────── GPU 提交绘制（严格走 setSampler + bindNoise3D） ─────────────────────────────

   public boolean renderBody(FxFrame frame, EnginePipeline.RenderContext ctx, float blueprintGlobal) {
      if (!this.hasGeometry() || TerminusShaders.saGeoBody == null) {
         return false;
      }
      ShaderInstance shader = TerminusShaders.saGeoBody;
      boolean drew = false;
      Matrix4f mv = frame.view;
      Matrix4f proj = frame.projection;

      if (this.solidReady && this.solidVbo != null) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(ctx.hasGeoDepth());
         RenderSystem.disableCull();
         drew |= drawVbo(this.solidVbo, shader, mv, proj, frame, ctx, blueprintGlobal, true);
      }
      if (this.flowReady && this.flowVbo != null) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         drew |= drawVbo(this.flowVbo, shader, mv, proj, frame, ctx, blueprintGlobal, true);
      }
      RenderSystem.depthMask(false);
      RenderSystem.disableDepthTest();
      return drew;
   }

   public boolean renderHdr(FxFrame frame, EnginePipeline.RenderContext ctx, float blueprintGlobal) {
      if (!this.hasGeometry() || TerminusShaders.saGeoHdr == null) {
         return false;
      }
      ShaderInstance shader = TerminusShaders.saGeoHdr;
      boolean drew = false;
      Matrix4f mv = frame.view;
      Matrix4f proj = frame.projection;

      RenderSystem.enableDepthTest();
      RenderSystem.depthFunc(GL11.GL_LEQUAL);
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();

      if (this.solidReady && this.solidVbo != null) {
         drew |= drawVbo(this.solidVbo, shader, mv, proj, frame, ctx, blueprintGlobal, false);
      }
      if (this.flowReady && this.flowVbo != null) {
         drew |= drawVbo(this.flowVbo, shader, mv, proj, frame, ctx, blueprintGlobal, false);
      }
      RenderSystem.disableDepthTest();
      return drew;
   }

   public boolean renderWarp(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (!this.warpReady || this.warpVbo == null || TerminusShaders.saGeoWarp == null) {
         return false;
      }
      ShaderInstance shader = TerminusShaders.saGeoWarp;
      shader.setSampler("Sampler1", ctx.depthTex());
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      this.warpVbo.bind();
      shader.apply();
      try {
         this.warpVbo.draw();
         return true;
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private static boolean drawVbo(
      VertexBuffer vbo,
      ShaderInstance shader,
      Matrix4f mv,
      Matrix4f proj,
      FxFrame frame,
      EnginePipeline.RenderContext ctx,
      float blueprintGlobal,
      boolean isBody
   ) {
      if (isBody) {
         shader.setSampler("Sampler0", ctx.sceneColorTex());
         shader.setSampler("Sampler2", ctx.worldCaptureReady() ? ctx.worldCaptureTex() : ctx.blueNoiseTex());
      }
      shader.setSampler("Sampler1", ctx.depthTex());
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      shader.safeGetUniform("CaptureMeta").set(
         ctx.worldCaptureFaceSize(),
         ctx.worldCaptureReady() ? 1.0F : 0.0F,
         Mth.clamp(blueprintGlobal, 0.0F, 1.0F),
         0.0F
      );
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(mv);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(proj);
      }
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
      }
   }

   // ───────────────────────────── 内部顶点编码辅助 ─────────────────────────────

   private void computeTriNormal(Vector3f a, Vector3f b, Vector3f c, Vector3f out) {
      float e1x = b.x - a.x, e1y = b.y - a.y, e1z = b.z - a.z;
      float e2x = c.x - a.x, e2y = c.y - a.y, e2z = c.z - a.z;
      out.set(e1y * e2z - e1z * e2y, e1z * e2x - e1x * e2z, e1x * e2y - e1y * e2x);
      if (out.lengthSquared() < 1.0E-8F) {
         out.set(0.0F, 1.0F, 0.0F);
      } else {
         out.normalize();
      }
   }

   private static void emitQuad(
      BufferBuilder b,
      Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
      Vector3f n,
      float u0, float v0, float u1, float v1,
      float r, float g, float bl, float a,
      int partId, int seedByte, float extra, float auxA, float auxB
   ) {
      emitTri(b, p0, p1, p2, n, u0, v0, u1, v0, u1, v1, r, g, bl, a, partId, seedByte, extra, auxA, auxB);
      emitTri(b, p0, p2, p3, n, u0, v0, u1, v1, u0, v1, r, g, bl, a, partId, seedByte, extra, auxA, auxB);
   }

   private static void emitTri(
      BufferBuilder b,
      Vector3f p0, Vector3f p1, Vector3f p2,
      Vector3f n,
      float u0, float v0, float u1, float v1, float u2, float v2,
      float r, float g, float bl, float a,
      int partId, int seedByte, float extra, float auxA, float auxB
   ) {
      emitTri(b, p0, p1, p2, n, u0, v0, u1, v1, u2, v2, r, g, bl, a, partId, seedByte, extra, auxA, auxB, auxB, auxB);
   }

   private static void emitTri(
      BufferBuilder b,
      Vector3f p0, Vector3f p1, Vector3f p2,
      Vector3f n,
      float u0, float v0, float u1, float v1, float u2, float v2,
      float r, float g, float bl, float a,
      int partId, int seedByte, float extra, float auxA, float auxB0, float auxB1, float auxB2
   ) {
      int uv1u = (partId & 15) | ((seedByte & 255) << 4);
      int uv1v = Math.round(Mth.clamp(extra, 0.0F, 1.0F) * 16383.0F);
      int uv2u = Math.round(Mth.clamp(auxA, 0.0F, 1.0F) * 16383.0F);
      int b0 = Math.round(Mth.clamp(auxB0, 0.0F, 1.0F) * 16383.0F);
      int b1 = Math.round(Mth.clamp(auxB1, 0.0F, 1.0F) * 16383.0F);
      int b2 = Math.round(Mth.clamp(auxB2, 0.0F, 1.0F) * 16383.0F);
      int cr = Math.round(Mth.clamp(r, 0.0F, 1.0F) * 255.0F);
      int cg = Math.round(Mth.clamp(g, 0.0F, 1.0F) * 255.0F);
      int cb = Math.round(Mth.clamp(bl, 0.0F, 1.0F) * 255.0F);
      int ca = Math.round(Mth.clamp(a, 0.0F, 1.0F) * 255.0F);

      b.addVertex(p0.x, p0.y, p0.z).setColor(cr, cg, cb, ca).setUv(u0, v0).setUv1(uv1u, uv1v).setUv2(uv2u, b0).setNormal(n.x, n.y, n.z);
      b.addVertex(p1.x, p1.y, p1.z).setColor(cr, cg, cb, ca).setUv(u1, v1).setUv1(uv1u, uv1v).setUv2(uv2u, b1).setNormal(n.x, n.y, n.z);
      b.addVertex(p2.x, p2.y, p2.z).setColor(cr, cg, cb, ca).setUv(u2, v2).setUv1(uv1u, uv1v).setUv2(uv2u, b2).setNormal(n.x, n.y, n.z);
   }

   private VertexBuffer ensureSolidVbo() {
      if (this.solidVbo == null) {
         this.solidVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      return this.solidVbo;
   }

   private VertexBuffer ensureFlowVbo() {
      if (this.flowVbo == null) {
         this.flowVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      return this.flowVbo;
   }

   private VertexBuffer ensureWarpVbo() {
      if (this.warpVbo == null) {
         this.warpVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      return this.warpVbo;
   }

   private static boolean uploadSingle(@Nullable BufferBuilder builder, VertexBuffer vbo) {
      if (builder == null) {
         return false;
      }
      MeshData rendered = builder.build();
      if (rendered == null) {
         return false;
      }
      boolean empty = rendered.drawState().vertexCount() <= 0;
      if (empty) {
         rendered.close();
         return false;
      }
      vbo.bind();
      vbo.upload(rendered);
      VertexBuffer.unbind();
      return true;
   }

   public void destroy() {
      this.discardOpen();
      if (this.solidVbo != null) {
         this.solidVbo.close();
         this.solidVbo = null;
      }
      if (this.flowVbo != null) {
         this.flowVbo.close();
         this.flowVbo = null;
      }
      if (this.warpVbo != null) {
         this.warpVbo.close();
         this.warpVbo = null;
      }
      if (this.solidMem != null) {
         this.solidMem.close();
         this.solidMem = null;
      }
      if (this.flowMem != null) {
         this.flowMem.close();
         this.flowMem = null;
      }
      if (this.warpMem != null) {
         this.warpMem.close();
         this.warpMem = null;
      }
      this.solidReady = false;
      this.flowReady = false;
      this.warpReady = false;
   }
}
