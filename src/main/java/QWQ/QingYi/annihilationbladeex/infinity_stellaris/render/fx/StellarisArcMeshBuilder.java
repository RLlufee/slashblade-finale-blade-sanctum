package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx;

import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineVertexFormats;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 星穹引擎通用弧长重采样 + Catmull-Rom + 防扭结共享动态 VBO 构筑器（~7 复用）。
 * <p>
 * <ul>
 *   <li>向心 Catmull-Rom（{@code α = 0.5}）细分并按累计弧长均匀重采样，彻底消除高曲率挥刀折痕与自交过冲；</li>
 *   <li>双轨刀刃弧面对刃宽向量执行 {@code 0.25 / 0.50 / 0.25} 邻域平滑；自由单轨丝带对面向相机侧向向量执行符号一致性翻转校验 + 邻域平滑防拧麻花；</li>
 *   <li>4 档距离 LOD（&lt;16m 48 段 / &lt;40m 32 段 / &lt;80m 16 段 / &gt;80m 8 段）+ 全局硬上限 {@link #MAX_VERTS} 保护；</li>
 *   <li>每帧仅构建并上传一次共享 {@link VertexBuffer}，双阶段刀光（Stage 1 星空刀光 → Stage 2 2×2 雅可比 Warp）直接两次 {@code draw} 零重建零重传！</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisArcMeshBuilder {
   /** 全局每帧弧面顶点数硬上限（约 8,000 个三角形，防极端多人乱战爆显存带宽）。 */
   public static final int MAX_VERTS = 24000;
   private static final int MAX_SUBDIV = 64;

   private final ByteBufferBuilder byteBuffer = new ByteBufferBuilder(262144);
   @Nullable private BufferBuilder builder;
   private final Vector3f[] denseTip = new Vector3f[MAX_SUBDIV + 1];
   private final Vector3f[] denseBase = new Vector3f[MAX_SUBDIV + 1];
   private final float[] denseArcLen = new float[MAX_SUBDIV + 1];
   private final Vector3f[] resampTip = new Vector3f[MAX_SUBDIV + 1];
   private final Vector3f[] resampBase = new Vector3f[MAX_SUBDIV + 1];
   private final Vector3f[] smoothWidth = new Vector3f[MAX_SUBDIV + 1];
   private final Vector3f[] tempWidth = new Vector3f[MAX_SUBDIV + 1];
   private final Vector3f[] resampCenter = new Vector3f[MAX_SUBDIV + 1];
   private final Vector3f[] sideVecs = new Vector3f[MAX_SUBDIV + 1];

   @Nullable private VertexBuffer sharedVbo;
   private boolean building;
   private int submittedVerts;
   private int uploadedVerts;

   public StellarisArcMeshBuilder() {
      for (int i = 0; i <= MAX_SUBDIV; i++) {
         this.denseTip[i] = new Vector3f();
         this.denseBase[i] = new Vector3f();
         this.resampTip[i] = new Vector3f();
         this.resampBase[i] = new Vector3f();
         this.smoothWidth[i] = new Vector3f();
         this.tempWidth[i] = new Vector3f();
         this.resampCenter[i] = new Vector3f();
         this.sideVecs[i] = new Vector3f();
      }
   }

   public void beginFrame() {
      this.abortActiveBuild();
      this.builder = new BufferBuilder(this.byteBuffer, Mode.TRIANGLES, EngineVertexFormats.POSITION_COLOR_TEX);
      this.building = true;
      this.submittedVerts = 0;
      this.uploadedVerts = 0;
   }

   /** 根据距相机距离返回 4 档距离 LOD 重采样段数。 */
   public static int chooseLodSegments(double distToCamera) {
      if (distToCamera < 16.0) {
         return 48;
      }
      if (distToCamera < 40.0) {
         return 32;
      }
      if (distToCamera < 80.0) {
         return 16;
      }
      return 8;
   }

   /**
    * 提交一条双轨刀刃扫掠弧面（刀尖曲线 {@code tips} + 刀根曲线 {@code bases}，均为世界坐标）。
    * 自动执行向心 Catmull-Rom 细分、等弧长重采样与刃宽向量 {@code 0.25/0.50/0.25} 平滑。
    */
   public void addDualRailArc(
      Vec3 cameraPos,
      List<Vec3> tips,
      List<Vec3> bases,
      float lifeFade,
      float energyBoost,
      float warpStrength,
      float chromaSpread,
      int requestedSegments
   ) {
      int n = Math.min(tips.size(), bases.size());
      if (!this.building || n < 2 || lifeFade <= 0.002F) {
         return;
      }
      int segs = Math.max(4, Math.min(MAX_SUBDIV, requestedSegments));
      int neededVerts = segs * 6;
      if (this.submittedVerts + neededVerts > MAX_VERTS) {
         return;
      }

      // 1. 向心 Catmull-Rom 稠密采样（64 段）并累计弧长
      int denseN = Math.min(MAX_SUBDIV, Math.max(segs, (n - 1) * 4));
      float totalLen = 0.0F;
      for (int i = 0; i <= denseN; i++) {
         float s = (i / (float)denseN) * (n - 1);
         int seg = Math.min(n - 2, (int)Math.floor(s));
         float localT = s - seg;
         int i0 = Math.max(0, seg - 1);
         int i1 = seg;
         int i2 = Math.min(n - 1, seg + 1);
         int i3 = Math.min(n - 1, seg + 2);

         evalCentripetalCatmullRom(tips.get(i0), tips.get(i1), tips.get(i2), tips.get(i3), localT, cameraPos, this.denseTip[i]);
         evalCentripetalCatmullRom(bases.get(i0), bases.get(i1), bases.get(i2), bases.get(i3), localT, cameraPos, this.denseBase[i]);
         if (i == 0) {
            this.denseArcLen[0] = 0.0F;
         } else {
            totalLen += this.denseTip[i].distance(this.denseTip[i - 1]);
            this.denseArcLen[i] = totalLen;
         }
      }
      if (totalLen < 0.06F) {
         return;
      }

      // 2. 按累计弧长均匀重采样至 segs 段
      int cursor = 0;
      for (int i = 0; i <= segs; i++) {
         float targetDist = (i / (float)segs) * totalLen;
         while (cursor < denseN - 1 && this.denseArcLen[cursor + 1] < targetDist) {
            cursor++;
         }
         float d0 = this.denseArcLen[cursor];
         float d1 = this.denseArcLen[cursor + 1];
         float alpha = (d1 - d0) > 1.0E-5F ? Math.max(0.0F, Math.min(1.0F, (targetDist - d0) / (d1 - d0))) : 0.0F;
         this.denseTip[cursor].lerp(this.denseTip[cursor + 1], alpha, this.resampTip[i]);
         this.denseBase[cursor].lerp(this.denseBase[cursor + 1], alpha, this.resampBase[i]);
         this.resampTip[i].sub(this.resampBase[i], this.smoothWidth[i]);
      }

      // 3. 刃宽向量 0.25 / 0.50 / 0.25 邻域平滑，彻底消除高速反转弯折处的扭结尖刺
      for (int i = 0; i <= segs; i++) {
         this.tempWidth[i].set(this.smoothWidth[i]);
      }
      for (int i = 1; i < segs; i++) {
         this.smoothWidth[i].set(
            this.tempWidth[i - 1].x * 0.25F + this.tempWidth[i].x * 0.50F + this.tempWidth[i + 1].x * 0.25F,
            this.tempWidth[i - 1].y * 0.25F + this.tempWidth[i].y * 0.50F + this.tempWidth[i + 1].y * 0.25F,
            this.tempWidth[i - 1].z * 0.25F + this.tempWidth[i].z * 0.50F + this.tempWidth[i + 1].z * 0.25F
         );
         this.resampTip[i].sub(this.smoothWidth[i], this.resampBase[i]);
      }

      // 4. 写入连续三角带至共享动态缓冲
      float cr = clamp01(lifeFade);
      float cg = clamp01(energyBoost);
      float cb = clamp01(warpStrength);
      float ca = clamp01(chromaSpread);
      for (int i = 0; i < segs; i++) {
         float u0 = i / (float)segs;
         float u1 = (i + 1) / (float)segs;
         Vector3f b0 = this.resampBase[i];
         Vector3f t0 = this.resampTip[i];
         Vector3f b1 = this.resampBase[i + 1];
         Vector3f t1 = this.resampTip[i + 1];

         putTriVert(b0, cr, cg, cb, ca, u0, 0.0F);
         putTriVert(t0, cr, cg, cb, ca, u0, 1.0F);
         putTriVert(t1, cr, cg, cb, ca, u1, 1.0F);

         putTriVert(b0, cr, cg, cb, ca, u0, 0.0F);
         putTriVert(t1, cr, cg, cb, ca, u1, 1.0F);
         putTriVert(b1, cr, cg, cb, ca, u1, 0.0F);
      }
      this.submittedVerts += neededVerts;
   }

   /**
    * 提交一条单轨自由轨迹丝带（符号一致相机侧向挤出 + {@code 0.25/0.50/0.25} 邻域平滑防扭结，供高曲率丝带与技能斩弧复用）。
    */
   public void addFreeCameraRibbon(
      Vec3 cameraPos,
      List<Vec3> spinePoints,
      float halfWidth,
      float lifeFade,
      float energyBoost,
      float warpStrength,
      float chromaSpread,
      int requestedSegments
   ) {
      int n = spinePoints.size();
      if (!this.building || n < 2 || lifeFade <= 0.002F || halfWidth <= 0.002F) {
         return;
      }
      int segs = Math.max(4, Math.min(MAX_SUBDIV, requestedSegments));
      int neededVerts = segs * 6;
      if (this.submittedVerts + neededVerts > MAX_VERTS) {
         return;
      }

      int denseN = Math.min(MAX_SUBDIV, Math.max(segs, (n - 1) * 4));
      float totalLen = 0.0F;
      for (int i = 0; i <= denseN; i++) {
         float s = (i / (float)denseN) * (n - 1);
         int seg = Math.min(n - 2, (int)Math.floor(s));
         float localT = s - seg;
         evalCentripetalCatmullRom(
            spinePoints.get(Math.max(0, seg - 1)),
            spinePoints.get(seg),
            spinePoints.get(Math.min(n - 1, seg + 1)),
            spinePoints.get(Math.min(n - 1, seg + 2)),
            localT, cameraPos, this.denseTip[i]
         );
         if (i == 0) {
            this.denseArcLen[0] = 0.0F;
         } else {
            totalLen += this.denseTip[i].distance(this.denseTip[i - 1]);
            this.denseArcLen[i] = totalLen;
         }
      }
      if (totalLen < 0.04F) {
         return;
      }

      int cursor = 0;
      for (int i = 0; i <= segs; i++) {
         float targetDist = (i / (float)segs) * totalLen;
         while (cursor < denseN - 1 && this.denseArcLen[cursor + 1] < targetDist) {
            cursor++;
         }
         float d0 = this.denseArcLen[cursor];
         float d1 = this.denseArcLen[cursor + 1];
         float alpha = (d1 - d0) > 1.0E-5F ? Math.max(0.0F, Math.min(1.0F, (targetDist - d0) / (d1 - d0))) : 0.0F;
         this.denseTip[cursor].lerp(this.denseTip[cursor + 1], alpha, this.resampCenter[i]);
      }

      // 面向相机侧向挤出 + 相邻段符号一致性翻转检查
      Vector3f tangent = new Vector3f();
      Vector3f toCam = new Vector3f();
      for (int i = 0; i <= segs; i++) {
         int prev = Math.max(0, i - 1);
         int next = Math.min(segs, i + 1);
         this.resampCenter[next].sub(this.resampCenter[prev], tangent);
         toCam.set(-this.resampCenter[i].x, -this.resampCenter[i].y, -this.resampCenter[i].z);
         tangent.cross(toCam, this.sideVecs[i]);
         float l2 = this.sideVecs[i].lengthSquared();
         if (l2 > 1.0E-8F) {
            this.sideVecs[i].mul(1.0F / (float)Math.sqrt(l2));
         } else if (i > 0) {
            this.sideVecs[i].set(this.sideVecs[i - 1]);
         } else {
            this.sideVecs[i].set(0.0F, 1.0F, 0.0F);
         }
         if (i > 0 && this.sideVecs[i].dot(this.sideVecs[i - 1]) < 0.0F) {
            this.sideVecs[i].negate();
         }
      }

      // 0.25 / 0.50 / 0.25 邻域平滑侧向向量并重归一化
      for (int i = 0; i <= segs; i++) {
         this.tempWidth[i].set(this.sideVecs[i]);
      }
      for (int i = 1; i < segs; i++) {
         this.sideVecs[i].set(
            this.tempWidth[i - 1].x * 0.25F + this.tempWidth[i].x * 0.50F + this.tempWidth[i + 1].x * 0.25F,
            this.tempWidth[i - 1].y * 0.25F + this.tempWidth[i].y * 0.50F + this.tempWidth[i + 1].y * 0.25F,
            this.tempWidth[i - 1].z * 0.25F + this.tempWidth[i].z * 0.50F + this.tempWidth[i + 1].z * 0.25F
         );
         float l2 = this.sideVecs[i].lengthSquared();
         if (l2 > 1.0E-8F) {
            this.sideVecs[i].mul(1.0F / (float)Math.sqrt(l2));
         }
      }

      float cr = clamp01(lifeFade);
      float cg = clamp01(energyBoost);
      float cb = clamp01(warpStrength);
      float ca = clamp01(chromaSpread);
      for (int i = 0; i <= segs; i++) {
         float u = i / (float)segs;
         float taper = (float)Math.sin(Math.PI * u);
         float hw = halfWidth * (0.20F + 0.80F * taper);
         Vector3f c = this.resampCenter[i];
         Vector3f s = this.sideVecs[i];
         this.resampBase[i].set(c.x - s.x * hw, c.y - s.y * hw, c.z - s.z * hw);
         this.resampTip[i].set(c.x + s.x * hw, c.y + s.y * hw, c.z + s.z * hw);
      }
      for (int i = 0; i < segs; i++) {
         float u0 = i / (float)segs;
         float u1 = (i + 1) / (float)segs;
         putTriVert(this.resampBase[i], cr, cg, cb, ca, u0, 0.0F);
         putTriVert(this.resampTip[i], cr, cg, cb, ca, u0, 1.0F);
         putTriVert(this.resampTip[i + 1], cr, cg, cb, ca, u1, 1.0F);
         putTriVert(this.resampBase[i], cr, cg, cb, ca, u0, 0.0F);
         putTriVert(this.resampTip[i + 1], cr, cg, cb, ca, u1, 1.0F);
         putTriVert(this.resampBase[i + 1], cr, cg, cb, ca, u1, 0.0F);
      }
      this.submittedVerts += neededVerts;
   }

   /** 结束本帧构网并一次性上传至共享动态 VBO，供 Stage 1 & Stage 2 直接复用绘制。 */
   @Nullable
   public VertexBuffer finishAndUpload() {
      if (!this.building) {
         return this.uploadedVerts > 0 ? this.sharedVbo : null;
      }
      this.building = false;
      MeshData mesh = this.builder != null ? this.builder.build() : null;
      this.builder = null;
      if (mesh == null || this.submittedVerts <= 0) {
         if (mesh != null) {
            mesh.close();
         }
         this.uploadedVerts = 0;
         return null;
      }
      RenderSystem.assertOnRenderThread();
      if (this.sharedVbo == null) {
         this.sharedVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      this.sharedVbo.bind();
      this.sharedVbo.upload(mesh);
      VertexBuffer.unbind();
      this.uploadedVerts = this.submittedVerts;
      return this.sharedVbo;
   }

   @Nullable
   public VertexBuffer uploadedVbo() {
      return this.uploadedVerts > 0 ? this.sharedVbo : null;
   }

   public int uploadedVertexCount() {
      return this.uploadedVerts;
   }

   private void abortActiveBuild() {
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

   public void destroy() {
      this.abortActiveBuild();
      this.submittedVerts = 0;
      this.uploadedVerts = 0;
      if (this.sharedVbo != null && RenderSystem.isOnRenderThread()) {
         this.sharedVbo.close();
         this.sharedVbo = null;
      }
      this.byteBuffer.close();
   }

   private void putTriVert(Vector3f p, float r, float g, float b, float a, float u, float v) {
      this.builder.addVertex(p.x, p.y, p.z).setColor(r, g, b, a).setUv(u, v);
   }

   /** 向心 Catmull-Rom 样条求值（α = 0.5，杜绝非均匀点距导致的尖环和过冲）。 */
   private static void evalCentripetalCatmullRom(
      Vec3 p0, Vec3 p1, Vec3 p2, Vec3 p3, float u01, Vec3 cameraPos, Vector3f outRel
   ) {
      double d01 = Math.pow(Math.max(1.0E-4, p0.distanceTo(p1)), 0.5);
      double d12 = Math.pow(Math.max(1.0E-4, p1.distanceTo(p2)), 0.5);
      double d23 = Math.pow(Math.max(1.0E-4, p2.distanceTo(p3)), 0.5);

      double t0 = 0.0;
      double t1 = d01;
      double t2 = t1 + d12;
      double t3 = t2 + d23;
      double t = t1 + (t2 - t1) * u01;

      double ax1 = ((t1 - t) * p0.x + (t - t0) * p1.x) / (t1 - t0);
      double ay1 = ((t1 - t) * p0.y + (t - t0) * p1.y) / (t1 - t0);
      double az1 = ((t1 - t) * p0.z + (t - t0) * p1.z) / (t1 - t0);

      double ax2 = ((t2 - t) * p1.x + (t - t1) * p2.x) / (t2 - t1);
      double ay2 = ((t2 - t) * p1.y + (t - t1) * p2.y) / (t2 - t1);
      double az2 = ((t2 - t) * p1.z + (t - t1) * p2.z) / (t2 - t1);

      double ax3 = ((t3 - t) * p2.x + (t - t2) * p3.x) / (t3 - t2);
      double ay3 = ((t3 - t) * p2.y + (t - t2) * p3.y) / (t3 - t2);
      double az3 = ((t3 - t) * p2.z + (t - t2) * p3.z) / (t3 - t2);

      double bx1 = ((t2 - t) * ax1 + (t - t0) * ax2) / (t2 - t0);
      double by1 = ((t2 - t) * ay1 + (t - t0) * ay2) / (t2 - t0);
      double bz1 = ((t2 - t) * az1 + (t - t0) * az2) / (t2 - t0);

      double bx2 = ((t3 - t) * ax2 + (t - t1) * ax3) / (t3 - t1);
      double by2 = ((t3 - t) * ay2 + (t - t1) * ay3) / (t3 - t1);
      double bz2 = ((t3 - t) * az2 + (t - t1) * az3) / (t3 - t1);

      double cx = ((t2 - t) * bx1 + (t - t1) * bx2) / (t2 - t1);
      double cy = ((t2 - t) * by1 + (t - t1) * by2) / (t2 - t1);
      double cz = ((t2 - t) * bz1 + (t - t1) * bz2) / (t2 - t1);

      outRel.set((float)(cx - cameraPos.x), (float)(cy - cameraPos.y), (float)(cz - cameraPos.z));
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }
}
