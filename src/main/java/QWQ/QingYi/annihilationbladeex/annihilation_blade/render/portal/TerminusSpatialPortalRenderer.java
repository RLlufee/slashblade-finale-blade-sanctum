package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.portal;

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
 * 湮灭之刃真 3D 立体厚晶空间断面门与多视角实景折射渲染器（落地，服务断空 / 因果坍缩 / SA）。
 * <p>
 * 彻底淘汰 2D 纸片式贴图裂缝，每座空间断面门由三套互锁真 3D 立体部件构成并写入共享 D24 硬件深度：
 * <ol>
 *   <li><b>深陷立体异界门腔（Part 0，写 D24）</b>：向门面后方深凹 {@code 0.42m} 的非对称 14 边楔形深渊腔，
 *       结合 {@code WorldCapture} 3×2 实时环境图集 + 每座门独立的歪斜/倒置折射旋转相位 + 3 层视差镜廊，
 *       令透过门洞看到的真实世界呈错位倾倒奇观，且穿门刀线/残影具备真实前后深度遮挡；</li>
 *   <li><b>锋锐暗曜厚晶裂框（Part 1，写 D24）</b>：沿 14 节点非对称锯齿轮廓构筑外翻亮晶斜唇、厚实倒角侧壁与
 *       2 条不对称短折角空间分叉，呈现纯冷靛原画厚晶宝石质感；</li>
 *   <li><b>空间剪切环与穿门波纹（Part 2，仅进 HDR / Warp）</b>：刀光穿门瞬间激起高频冰青/过载洋红柯西色散涟漪。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusSpatialPortalRenderer {
   // 14 节点非对称空间裂隙菱形轮廓（归一化半宽 u, 半高 v；含上下尖锋与腰部错折崩口，绝非对称几何图形）
   private static final float[] RING_U = {
       0.00F,  0.24F,  0.56F,  0.86F,  0.98F,  0.74F,  0.34F,
       0.00F, -0.30F, -0.68F, -0.96F, -0.82F, -0.52F, -0.22F
   };
   private static final float[] RING_V = {
       1.00F,  0.78F,  0.46F,  0.14F, -0.18F, -0.52F, -0.80F,
      -1.00F, -0.76F, -0.44F, -0.10F,  0.22F,  0.54F,  0.82F
   };

   @Nullable private ByteBufferBuilder solidMem;
   @Nullable private ByteBufferBuilder fxMem;
   @Nullable private BufferBuilder solidBuf;
   @Nullable private BufferBuilder fxBuf;
   @Nullable private VertexBuffer solidVbo;
   @Nullable private VertexBuffer fxVbo;
   private boolean building;
   private int solidVerts;
   private int fxVerts;

   public void beginFrame() {
      this.discardFrame();
      if (this.solidMem == null) this.solidMem = new ByteBufferBuilder(131072);
      if (this.fxMem == null) this.fxMem = new ByteBufferBuilder(65536);
      this.solidBuf = new BufferBuilder(this.solidMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.fxBuf = new BufferBuilder(this.fxMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
      this.solidVerts = 0;
      this.fxVerts = 0;
   }

   public void discardFrame() {
      if (this.building) {
         this.building = false;
         releaseQuiet(this.solidBuf);
         releaseQuiet(this.fxBuf);
         this.solidBuf = null;
         this.fxBuf = null;
      }
      this.solidVerts = 0;
      this.fxVerts = 0;
   }

   private static void releaseQuiet(@Nullable BufferBuilder buf) {
      if (buf == null) {
         return;
      }
      try {
         MeshData rb = buf.build();
         if (rb != null) {
            rb.close();
         }
      } catch (Throwable ignored) {
      }
   }

   /**
    * 向本帧动态 VBO 追加一座真 3D 空间断面门。
    *
    * @param frame          当前渲染帧
    * @param centerWorld    断面门中心世界坐标
    * @param normalWorld    门面主朝向单位法线
    * @param upHint         门面纵轴参考（如倾斜 14° 或顺斩向倾斜）
    * @param halfWidth      满开时门洞半宽（米）
    * @param halfHeight     满开时门洞半高（米）
    * @param openFactor     横撕展开度（0.02 = 细缝锚线，1.0 = 全开宏伟门洞）
    * @param pulseEnergy    穿门/纳刀脉冲高能（0..2.5）
    * @param seedIndex      每座门唯一整数索引（用于区分歪斜折射角与锯齿微偏）
    * @param magentaPulse   极克制过载洋红权重（0..1，仅穿门爆发或神威联动时短暂燃起）
    * @param blueprintMix   蓝图球壳权重（0..1）
    * @param alpha          总不透明度（0..1）
    */
   public void addPortal(
      FxFrame frame,
      Vec3 centerWorld,
      Vector3f normalWorld,
      Vector3f upHint,
      float halfWidth,
      float halfHeight,
      float openFactor,
      float pulseEnergy,
      int seedIndex,
      float magentaPulse,
      float blueprintMix,
      float alpha
   ) {
      if (!this.building || alpha <= 0.004F || halfHeight <= 0.05F) {
         return;
      }

      // 构建严格右手正交基 (right, up, fwd)
      Vector3f fwd = new Vector3f(normalWorld);
      if (fwd.lengthSquared() < 1.0E-5F) {
         fwd.set(0.0F, 0.0F, 1.0F);
      }
      fwd.normalize();
      Vector3f up = new Vector3f(upHint);
      up.fma(-up.dot(fwd), fwd);
      if (up.lengthSquared() < 1.0E-5F) {
         up.set(0.0F, 1.0F, 0.0F);
         up.fma(-up.dot(fwd), fwd);
         if (up.lengthSquared() < 1.0E-5F) {
            up.set(1.0F, 0.0F, 0.0F);
         }
      }
      up.normalize();
      Vector3f right = new Vector3f(up).cross(fwd).normalize();

      float cx = (float)(centerWorld.x - frame.camera.x);
      float cy = (float)(centerWorld.y - frame.camera.y);
      float cz = (float)(centerWorld.z - frame.camera.z);

      // 令面向相机的一侧为正前门面，保证门腔总是向远离镜头方向深凹（360° 绕行正反双面皆立体深邃！）
      float camDot = -(cx * fwd.x + cy * fwd.y + cz * fwd.z);
      if (camDot < 0.0F) {
         fwd.negate();
         right.negate();
      }

      float open = Mth.clamp(openFactor, 0.025F, 1.15F);
      float w = Math.max(0.045F, halfWidth * open);
      float h = halfHeight * (0.35F + 0.65F * Mth.clamp(open * 1.35F, 0.0F, 1.0F));

      // 第一人称近相机物理防遮挡守卫：当相机几乎贴近或穿过断面门平面时平滑淡出，杜绝狭窄地形/转身时传送门堵死全屏视野！
      float camDist = (float)Math.sqrt(cx * cx + cy * cy + cz * cz);
      float planeDist = Math.abs(cx * fwd.x + cy * fwd.y + cz * fwd.z);
      float inPlaneU = Math.abs(cx * right.x + cy * right.y + cz * right.z) / Math.max(0.45F, w + 0.35F);
      float inPlaneV = Math.abs(cx * up.x + cy * up.y + cz * up.z) / Math.max(0.65F, h + 0.35F);
      float nearGuard = Mth.clamp((camDist - 1.15F) / 0.85F, 0.0F, 1.0F);
      if (inPlaneU < 1.25F && inPlaneV < 1.25F) {
         nearGuard = Math.min(nearGuard, Mth.clamp((planeDist - 0.68F) / 0.72F, 0.0F, 1.0F));
      }
      alpha *= nearGuard;
      if (alpha <= 0.004F) {
         return;
      }
      float cavityDepth = Math.min(0.52F, Math.max(0.16F, Math.min(w, h) * 0.58F));
      float rimWidth = Math.max(0.065F, Math.min(0.24F, w * 0.24F + 0.05F));
      float rimDepth = Math.max(0.08F, Math.min(0.18F, cavityDepth * 0.42F));

      int n = RING_U.length;
      float[] ix = new float[n], iy = new float[n], iz = new float[n];
      float[] ox = new float[n], oy = new float[n], oz = new float[n];
      float[] bx = new float[n], by = new float[n], bz = new float[n];

      float seedPhase = (seedIndex * 1.713F) % 6.28318F;
      for (int i = 0; i < n; i++) {
         float jitter = 1.0F + 0.09F * (float)Math.sin(i * 2.37F + seedPhase);
         float lu = RING_U[i] * w * jitter;
         float lv = RING_V[i] * h;
         // 门洞内沿（Z = 0）
         ix[i] = cx + right.x * lu + up.x * lv;
         iy[i] = cy + right.y * lu + up.y * lv;
         iz[i] = cz + right.z * lu + up.z * lv;

         // 立体厚晶外沿（略微前凸 + 外扩，形成真实三维斜倒角切面）
         float outScale = 1.0F + rimWidth / Math.max(0.12F, (float)Math.sqrt(lu * lu + lv * lv));
         float ou = lu * outScale;
         float ov = lv * (1.0F + (rimWidth * 0.65F) / Math.max(0.2F, h));
         ox[i] = cx + right.x * ou + up.x * ov + fwd.x * (rimDepth * 0.38F);
         oy[i] = cy + right.y * ou + up.y * ov + fwd.y * (rimDepth * 0.38F);
         oz[i] = cz + right.z * ou + up.z * ov + fwd.z * (rimDepth * 0.38F);

         // 厚晶背沿（向门后折角收束）
         bx[i] = cx + right.x * (lu * 1.04F) + up.x * (lv * 1.02F) - fwd.x * (rimDepth * 0.72F);
         by[i] = cy + right.y * (lu * 1.04F) + up.y * (lv * 1.02F) - fwd.y * (rimDepth * 0.72F);
         bz[i] = cz + right.z * (lu * 1.04F) + up.z * (lv * 1.02F) - fwd.z * (rimDepth * 0.72F);
      }

      // 凹陷深渊门腔顶心（向后凹陷 cavityDepth）
      float deepX = cx - fwd.x * cavityDepth;
      float deepY = cy - fwd.y * cavityDepth;
      float deepZ = cz - fwd.z * cavityDepth;

      int rMag = Math.round(Mth.clamp(magentaPulse, 0.0F, 1.0F) * 255.0F);
      int gPulse = Math.round(Mth.clamp(pulseEnergy * 0.4F, 0.0F, 1.0F) * 255.0F);
      int bBlue = Math.round(Mth.clamp(blueprintMix, 0.0F, 1.0F) * 255.0F);
      int aInt = Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F);
      int uv1VSeed = Math.abs(seedIndex) % 256;
      int uv2UOpen = Math.round(Mth.clamp(open, 0.0F, 1.0F) * 255.0F);

      // 1. Part 0：深凹立体门腔（写共享 D24，着色器执行多视角歪斜实景折射 + 3 层视差深渊镜廊）
      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         float uA = RING_U[i] * 0.5F + 0.5F, vA = RING_V[i] * 0.5F + 0.5F;
         float uB = RING_U[j] * 0.5F + 0.5F, vB = RING_V[j] * 0.5F + 0.5F;
         emitTri(
            this.solidBuf,
            deepX, deepY, deepZ, 0.5F, 0.5F, 0,
            ix[i], iy[i], iz[i], uA, vA, 255,
            ix[j], iy[j], iz[j], uB, vB, 255,
            fwd.x, fwd.y, fwd.z,
            rMag, gPulse, bBlue, aInt, 0, uv1VSeed, uv2UOpen
         );
         this.solidVerts += 3;
      }

      // 2. Part 1：14 边立体暗曜厚晶断壁门框（前斜倒角 + 后斜背壁）
      for (int i = 0; i < n; i++) {
         int j = (i + 1) % n;
         float t0 = (float)i / n;
         float t1 = (float)(i + 1) / n;
         // 局部径向法线
         float outDirX = ox[i] - ix[i], outDirY = oy[i] - iy[i], outDirZ = oz[i] - iz[i];
         float dLen = (float)Math.sqrt(outDirX * outDirX + outDirY * outDirY + outDirZ * outDirZ);
         float nx = (dLen > 1.0E-4F ? outDirX / dLen : right.x) * 0.55F + fwd.x * 0.83F;
         float ny = (dLen > 1.0E-4F ? outDirY / dLen : up.y) * 0.55F + fwd.y * 0.83F;
         float nz = (dLen > 1.0E-4F ? outDirZ / dLen : right.z) * 0.55F + fwd.z * 0.83F;

         // 前切斜唇（内沿 -> 外脊，UV.y=0 贴门腔亮锋，UV.y=1 外晶暗脊）
         emitQuad(
            this.solidBuf,
            ix[i], iy[i], iz[i], t0, 0.0F,
            ox[i], oy[i], oz[i], t0, 1.0F,
            ox[j], oy[j], oz[j], t1, 1.0F,
            ix[j], iy[j], iz[j], t1, 0.0F,
            nx, ny, nz,
            rMag, gPulse, bBlue, aInt, 1, uv1VSeed, uv2UOpen, 255
         );
         // 背面厚晶斜壁（外脊 -> 后沿，确保侧视/后视具真实厚度）
         emitQuad(
            this.solidBuf,
            ox[i], oy[i], oz[i], t0, 1.0F,
            bx[i], by[i], bz[i], t0, 0.25F,
            bx[j], by[j], bz[j], t1, 0.25F,
            ox[j], oy[j], oz[j], t1, 1.0F,
            -nx * 0.5F + fwd.x * 0.3F, -ny * 0.5F + fwd.y * 0.3F, -nz * 0.5F + fwd.z * 0.3F,
            rMag, gPulse, bBlue, aInt, 1, uv1VSeed, uv2UOpen, 140
         );
         this.solidVerts += 12;
      }

      // 3. 2 条不对称短折角空间裂纹分叉（挂于右上节点 2 与左下节点 9）
      emitBranchCrack(ox[2], oy[2], oz[2], right, up, fwd, 1.0F, 0.52F, w * 0.65F, rimWidth * 0.42F, rMag, gPulse, bBlue, aInt, uv1VSeed, uv2UOpen);
      emitBranchCrack(ox[9], oy[9], oz[9], right, up, fwd, -1.0F, -0.45F, w * 0.58F, rimWidth * 0.38F, rMag, gPulse, bBlue, aInt, uv1VSeed, uv2UOpen);

      // 4. Part 2：穿门空间剪切能量环与外泄锋芒（仅在 fxBuf 提交至 HDR 与 Warp）
      if (pulseEnergy > 0.05F) {
         float ringExpand = 1.06F + 0.48F * Mth.clamp(pulseEnergy * 0.5F, 0.0F, 1.0F);
         float ringThick = rimWidth * (0.55F + 0.45F * Mth.clamp(pulseEnergy * 0.5F, 0.0F, 1.0F));
         for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float t0 = (float)i / n, t1 = (float)(i + 1) / n;
            float r0x = cx + (ox[i] - cx) * ringExpand, r0y = cy + (oy[i] - cy) * ringExpand, r0z = cz + (oz[i] - cz) * ringExpand;
            float r1x = cx + (ox[j] - cx) * ringExpand, r1y = cy + (oy[j] - cy) * ringExpand, r1z = cz + (oz[j] - cz) * ringExpand;
            float e0x = r0x + (ox[i] - cx) * (ringThick / Math.max(0.2F, w));
            float e0y = r0y + (oy[i] - cy) * (ringThick / Math.max(0.2F, w));
            float e0z = r0z + (oz[i] - cz) * (ringThick / Math.max(0.2F, w));
            float e1x = r1x + (ox[j] - cx) * (ringThick / Math.max(0.2F, w));
            float e1y = r1y + (oy[j] - cy) * (ringThick / Math.max(0.2F, w));
            float e1z = r1z + (oz[j] - cz) * (ringThick / Math.max(0.2F, w));
            emitQuad(
               this.fxBuf,
               r0x, r0y, r0z, t0, 0.0F,
               e0x, e0y, e0z, t0, 1.0F,
               e1x, e1y, e1z, t1, 1.0F,
               r1x, r1y, r1z, t1, 0.0F,
               fwd.x, fwd.y, fwd.z,
               rMag, gPulse, bBlue, aInt, 2, uv1VSeed, uv2UOpen, 220
            );
            this.fxVerts += 6;
         }
      }
   }

   private void emitBranchCrack(
      float sx, float sy, float sz,
      Vector3f right, Vector3f up, Vector3f fwd,
      float dirU, float dirV, float length, float baseW,
      int rMag, int gPulse, int bBlue, int aInt, int seed, int openByte
   ) {
      float mx = sx + (right.x * dirU * 0.55F + up.x * dirV * 0.55F) * length;
      float my = sy + (right.y * dirU * 0.55F + up.y * dirV * 0.55F) * length;
      float mz = sz + (right.z * dirU * 0.55F + up.z * dirV * 0.55F) * length;
      float ex = mx + (right.x * dirU * 0.62F + up.x * (dirV * 0.15F)) * length;
      float ey = my + (right.y * dirU * 0.62F + up.y * (dirV * 0.15F)) * length;
      float ez = mz + (right.z * dirU * 0.62F + up.z * (dirV * 0.15F)) * length;

      float px = -up.x * dirU * baseW + right.x * dirV * baseW;
      float py = -up.y * dirU * baseW + right.y * dirV * baseW;
      float pz = -up.z * dirU * baseW + right.z * dirV * baseW;

      emitQuad(
         this.solidBuf,
         sx - px, sy - py, sz - pz, 0.0F, 0.0F,
         sx + px, sy + py, sz + pz, 0.0F, 1.0F,
         mx + px * 0.45F, my + py * 0.45F, mz + pz * 0.45F, 0.55F, 1.0F,
         mx - px * 0.45F, my - py * 0.45F, mz - pz * 0.45F, 0.55F, 0.0F,
         fwd.x, fwd.y, fwd.z,
         rMag, gPulse, bBlue, aInt, 1, seed, openByte, 210
      );
      emitTri(
         this.solidBuf,
         mx - px * 0.45F, my - py * 0.45F, mz - pz * 0.45F, 0.55F, 0.0F, 210,
         mx + px * 0.45F, my + py * 0.45F, mz + pz * 0.45F, 0.55F, 1.0F, 210,
         ex, ey, ez, 1.0F, 0.5F, 255,
         fwd.x, fwd.y, fwd.z,
         rMag, gPulse, bBlue, aInt, 1, seed, openByte
      );
      this.solidVerts += 9;
   }

   private static void emitQuad(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float x3, float y3, float z3, float u3, float v3,
      float nx, float ny, float nz,
      int r, int g, int b, int a, int partId, int seedByte, int openByte, int rimWeight
   ) {
      emitTri(buf, x0, y0, z0, u0, v0, rimWeight, x1, y1, z1, u1, v1, rimWeight, x2, y2, z2, u2, v2, rimWeight, nx, ny, nz, r, g, b, a, partId, seedByte, openByte);
      emitTri(buf, x0, y0, z0, u0, v0, rimWeight, x2, y2, z2, u2, v2, rimWeight, x3, y3, z3, u3, v3, rimWeight, nx, ny, nz, r, g, b, a, partId, seedByte, openByte);
   }

   private static void emitTri(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0, int w0,
      float x1, float y1, float z1, float u1, float v1, int w1,
      float x2, float y2, float z2, float u2, float v2, int w2,
      float nx, float ny, float nz,
      int r, int g, int b, int a, int partId, int seedByte, int openByte
   ) {
      buf.addVertex(x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setUv1(partId, seedByte).setUv2(openByte, w0).setNormal(nx, ny, nz);
      buf.addVertex(x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1).setUv1(partId, seedByte).setUv2(openByte, w1).setNormal(nx, ny, nz);
      buf.addVertex(x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2).setUv1(partId, seedByte).setUv2(openByte, w2).setNormal(nx, ny, nz);
   }

   public boolean uploadFrame() {
      if (!this.building) {
         return false;
      }
      this.building = false;
      this.solidVbo = uploadOne(this.solidBuf, this.solidVbo);
      this.fxVbo = uploadOne(this.fxBuf, this.fxVbo);
      this.solidBuf = null;
      this.fxBuf = null;
      return this.solidVerts > 0 || this.fxVerts > 0;
   }

   @Nullable
   private static VertexBuffer uploadOne(@Nullable BufferBuilder buf, @Nullable VertexBuffer vbo) {
      if (buf == null) {
         return vbo;
      }
      MeshData rendered = buf.build();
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

   public boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.dankongPortalBody;
      if (shader == null || this.solidVerts <= 0 || this.solidVbo == null) {
         return false;
      }
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(true);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);

      bindPortalUniforms(shader, frame, ctx, 0.0F);
      drawVbo(shader, this.solidVbo, ctx);

      RenderSystem.depthMask(false);
      RenderSystem.disableDepthTest();
      return true;
   }

   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.dankongPortalHdr;
      if (shader == null || (this.solidVerts <= 0 && this.fxVerts <= 0)) {
         return false;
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
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

      bindPortalUniforms(shader, frame, ctx, 0.0F);
      boolean drew = false;
      if (this.solidVerts > 0 && this.solidVbo != null) {
         drawVbo(shader, this.solidVbo, ctx);
         drew = true;
      }
      if (this.fxVerts > 0 && this.fxVbo != null) {
         drawVbo(shader, this.fxVbo, ctx);
         drew = true;
      }
      RenderSystem.disableDepthTest();
      return drew;
   }

   public boolean drawWarp(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.dankongPortalHdr;
      if (shader == null || (this.solidVerts <= 0 && this.fxVerts <= 0)) {
         return false;
      }
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

      bindPortalUniforms(shader, frame, ctx, 1.0F);
      boolean drew = false;
      if (this.solidVerts > 0 && this.solidVbo != null) {
         drawVbo(shader, this.solidVbo, ctx);
         drew = true;
      }
      if (this.fxVerts > 0 && this.fxVbo != null) {
         drawVbo(shader, this.fxVbo, ctx);
         drew = true;
      }
      return drew;
   }

   private static void bindPortalUniforms(ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx, float passMode) {
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      shader.safeGetUniform("CamPos").set((float)frame.camera.x, (float)frame.camera.y, (float)frame.camera.z);
      shader.safeGetUniform("PassMode").set(passMode);
      shader.safeGetUniform("CaptureMeta").set(
         ctx.worldCaptureReady() ? 1.0F : 0.0F,
         ctx.worldCaptureFaceSize(),
         (float)(ctx.worldCaptureCenterX() - frame.camera.x),
         (float)(ctx.worldCaptureCenterY() - frame.camera.y)
      );
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.sceneColorTex());
      shader.setSampler("Sampler2", ctx.worldCaptureReady() ? ctx.worldCaptureTex() : ctx.blueNoiseTex());
      shader.setSampler("Sampler3", ctx.blueNoiseTex());
   }

   private static void drawVbo(ShaderInstance shader, VertexBuffer vbo, EnginePipeline.RenderContext ctx) {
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

   public void destroy() {
      this.discardFrame();
      if (this.solidMem != null) {
         this.solidMem.close();
         this.solidMem = null;
      }
      if (this.fxMem != null) {
         this.fxMem.close();
         this.fxMem = null;
      }
      if (this.solidVbo != null) {
         this.solidVbo.close();
         this.solidVbo = null;
      }
      if (this.fxVbo != null) {
         this.fxVbo.close();
         this.fxVbo = null;
      }
   }
}
