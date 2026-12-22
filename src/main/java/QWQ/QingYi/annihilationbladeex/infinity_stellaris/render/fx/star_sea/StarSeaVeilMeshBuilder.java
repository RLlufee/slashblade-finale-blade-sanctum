package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.star_sea;

import QWQ.QingYi.annihilationbladeex.render_engine.EnginePass;
import com.mojang.blaze3d.systems.RenderSystem;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineVertexFormats;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * 立体体积星海光幕 × 全分辨率骨架白丝 × 3D 星渊蓝宝石棱晶幻影剑 三通道动态 VBO 构网器（零 GC 复用）。
 * <p>
 * <ul>
 *   <li><b>{@code volumeVbo}（{@code DefaultVertexFormat.NEW_ENTITY}）</b>：
 *       对相邻两条世界轨迹执行向心 Catmull-Rom（{@code α = 0.5}）与等弧长重采样对齐，沿平滑曲面法线正反挤出半厚度 {@code ±h}，
 *       生成<b>完整封闭的 3D 放样棱柱体积壳（顶面 + 底面 + 4 个封闭侧断面）</b>，全量经外法线自动 CCW 绕序校准，
 *       配合 {@code GL_FRONT + GL_DEPTH_CLAMP}（Far-Face-Only）实现正面/侧面断面/穿行内部 100% 连续零翻面；</li>
 *   <li><b>{@code skeletonVbo}（{@code DefaultVertexFormat.POSITION_COLOR_TEX}）</b>：
 *       沿每条轨边挤出全分辨率面向相机锐利骨架白丝（带符号一致性翻转校验 + {@code 0.25/0.50/0.25} 邻域平滑防扭结），
 *       并为飞行态幻影剑叠加破空锥光（Shock Cone）与细长尾针；</li>
 *   <li><b>{@code swordVbo}（{@code DefaultVertexFormat.NEW_ENTITY}）</b>：
 *       构筑 8 面钻石切割星渊蓝宝石棱晶剑身（含重心坐标编码实现 {@code fwidth} 刀锋棱线）、天文星金双叉立体护手、
 *       旋转精密微星环与剑芯能源星核，全量自动朝外 CCW 校准。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StarSeaVeilMeshBuilder {
   public static final int MAX_VOL_VERTS = 48000;
   public static final int MAX_SKEL_VERTS = 24000;
   public static final int MAX_SWORD_VERTS = 16000;

   static final int MAX_U = 28;
   static final int V_SEGS = 5;
   static final int DENSE_SAMPLES = 48;

   final ByteBufferBuilder volByteBuffer = new ByteBufferBuilder(1 << 20);
   final ByteBufferBuilder skelByteBuffer = new ByteBufferBuilder(1 << 19);
   final ByteBufferBuilder swordByteBuffer = new ByteBufferBuilder(1 << 19);
   BufferBuilder volBuilder;
   BufferBuilder skelBuilder;
   BufferBuilder swordBuilder;

   @Nullable VertexBuffer volumeVbo;
   @Nullable VertexBuffer skeletonVbo;
   @Nullable VertexBuffer swordVbo;

   boolean building;
   int volVerts;
   int skelVerts;
   int swordVerts;
   int uploadedVolVerts;
   int uploadedSkelVerts;
   int uploadedSwordVerts;

   // 预分配零 GC 曲线重采样与曲面放样网格缓冲
   final Vector3f[] denseA = allocVecArray(DENSE_SAMPLES + 1);
   final Vector3f[] denseB = allocVecArray(DENSE_SAMPLES + 1);
   final float[] denseArcA = new float[DENSE_SAMPLES + 1];
   final float[] denseArcB = new float[DENSE_SAMPLES + 1];
   final Vector3f[] resampA = allocVecArray(MAX_U + 1);
   final Vector3f[] resampB = allocVecArray(MAX_U + 1);
   final Vector3f[] forkRailA = allocVecArray(MAX_U + 1);
   final Vector3f[] forkRailB = allocVecArray(MAX_U + 1);
   final float[] spanAt = new float[MAX_U + 1];
   final float[] splitFactorAt = new float[MAX_U + 1];

   final Vector3f[][] surfCenter = allocVecGrid(MAX_U + 1, V_SEGS + 1);
   final Vector3f[][] surfNormal = allocVecGrid(MAX_U + 1, V_SEGS + 1);
   final Vector3f[][] surfNormalTmp = allocVecGrid(MAX_U + 1, V_SEGS + 1);
   final Vector3f[][] surfTop = allocVecGrid(MAX_U + 1, V_SEGS + 1);
   final Vector3f[][] surfBot = allocVecGrid(MAX_U + 1, V_SEGS + 1);

   final Vector3f[] skelSide = allocVecArray(MAX_U + 1);
   final Vector3f[] skelSideTmp = allocVecArray(MAX_U + 1);

   // 复用临时向量与四元数
   final Vector3f tmpDu = new Vector3f();
   final Vector3f tmpDv = new Vector3f();
   final Vector3f tmpArchDir = new Vector3f();
   final Vector3f tmpOutN = new Vector3f();
   final Vector3f tmpE1 = new Vector3f();
   final Vector3f tmpE2 = new Vector3f();
   final Vector3f tmpCross = new Vector3f();
   final Vector3f tmpTan = new Vector3f();
   final Vector3f tmpToCam = new Vector3f();
   final Vector3f tmpP0 = new Vector3f();
   final Vector3f tmpP1 = new Vector3f();
   final Vector3f tmpP2 = new Vector3f();
   final Vector3f tmpP3 = new Vector3f();
   final Vector3f tmpRight = new Vector3f();
   final Vector3f tmpUp = new Vector3f();
   final Vector3f tmpFwd = new Vector3f();
   final Vector3f tmpBase = new Vector3f();
   final Vector3f tmpV0 = new Vector3f();
   final Vector3f tmpV1 = new Vector3f();
   final Vector3f tmpV2 = new Vector3f();
   final Vector3f tmpV3 = new Vector3f();
   final Quaternionf tmpQuat = new Quaternionf();
   final Vector4f tmpClip = new Vector4f();

   // 本帧体积光幕保守屏幕空间包围盒（用于 Resolve glScissor 避开屏幕空白像素，零 GC）
   @Nullable Matrix4f frameViewProj;
   float screenMinU = 1.0F;
   float screenMinV = 1.0F;
   float screenMaxU = 0.0F;
   float screenMaxV = 0.0F;
   boolean hasProjectedPoint;
   boolean scissorFullScreen;

   static Vector3f[] allocVecArray(int len) {
      Vector3f[] arr = new Vector3f[len];
      for (int i = 0; i < len; i++) {
         arr[i] = new Vector3f();
      }
      return arr;
   }

   static Vector3f[][] allocVecGrid(int rows, int cols) {
      Vector3f[][] grid = new Vector3f[rows][cols];
      for (int r = 0; r < rows; r++) {
         for (int c = 0; c < cols; c++) {
            grid[r][c] = new Vector3f();
         }
      }
      return grid;
   }

   public void beginFrame() {
      this.beginFrame(null);
   }

   public void beginFrame(@Nullable Matrix4f viewProjection) {
      this.abortActiveBuilds();
      this.volBuilder = new BufferBuilder(this.volByteBuffer, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.skelBuilder = new BufferBuilder(this.skelByteBuffer, Mode.TRIANGLES, EngineVertexFormats.POSITION_COLOR_TEX);
      this.swordBuilder = new BufferBuilder(this.swordByteBuffer, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
      this.volVerts = 0;
      this.skelVerts = 0;
      this.swordVerts = 0;
      this.frameViewProj = viewProjection;
      this.screenMinU = 1.0F;
      this.screenMinV = 1.0F;
      this.screenMaxU = 0.0F;
      this.screenMaxV = 0.0F;
      this.hasProjectedPoint = false;
      this.scissorFullScreen = (viewProjection == null);
   }

   /** 返回本帧体积光幕保守屏幕裁剪矩形（供 Resolve 阶段 glScissor 跳过全屏空白区；穿行/贴近近平面时自动回退 null 全屏）。 */
   @Nullable
   public EnginePass.ScreenRect resolveScissorRect() {
      if (this.uploadedVolVerts <= 0) {
         return EnginePass.ScreenRect.EMPTY;
      }
      if (this.scissorFullScreen || !this.hasProjectedPoint) {
         return null;
      }
      if (this.screenMaxU <= 0.0F || this.screenMinU >= 1.0F || this.screenMaxV <= 0.0F || this.screenMinV >= 1.0F) {
         return EnginePass.ScreenRect.EMPTY;
      }
      float pad = 0.028F;
      float u0 = Math.max(0.0F, this.screenMinU - pad);
      float v0 = Math.max(0.0F, this.screenMinV - pad);
      float u1 = Math.min(1.0F, this.screenMaxU + pad);
      float v1 = Math.min(1.0F, this.screenMaxV + pad);
      if (u1 - u0 >= 0.94F && v1 - v0 >= 0.94F) {
         return null;
      }
      return EnginePass.ScreenRect.ofClamped(u0, v0, u1, v1);
   }

   void accumulateScreenPoint(Vector3f relPos) {
      if (this.scissorFullScreen || this.frameViewProj == null) {
         return;
      }
      this.frameViewProj.transform(this.tmpClip.set(relPos.x, relPos.y, relPos.z, 1.0F));
      if (this.tmpClip.w <= 0.25F) {
         this.scissorFullScreen = true;
         return;
      }
      float invW = 1.0F / this.tmpClip.w;
      float u = this.tmpClip.x * invW * 0.5F + 0.5F;
      float v = this.tmpClip.y * invW * 0.5F + 0.5F;
      if (u < this.screenMinU) {
         this.screenMinU = u;
      }
      if (u > this.screenMaxU) {
         this.screenMaxU = u;
      }
      if (v < this.screenMinV) {
         this.screenMinV = v;
      }
      if (v > this.screenMaxV) {
         this.screenMaxV = v;
      }
      this.hasProjectedPoint = true;
   }

   /** 按距相机距离返回 3 档光幕放样 U 方向细分段数。 */
   public static int chooseVeilSegments(double distToCamera) {
      if (distToCamera < 24.0) {
         return 24;
      }
      if (distToCamera < 56.0) {
         return 16;
      }
      return 10;
   }

   /** 兼容旧签名调用：默认无共享缝、绘制双边流光星链、采用宽容分叉阈值。 */
   public void appendVeilPanel(
      Vec3 cameraPos,
      List<Vec3> railAWorld,
      List<Vec3> railBWorld,
      int uSegsRequested,
      float halfThickness,
      float archHeight,
      float lifeFade,
      float energyScale,
      float collapseWave,
      float revealFront,
      float dissolveFront,
      float ageCycle,
      boolean hasStarKnot,
      int modeId,
      float panelSeed,
      boolean drawVolume,
      boolean drawSkeleton
   ) {
      this.appendVeilPanel(
         cameraPos, railAWorld, railBWorld, uSegsRequested, halfThickness, archHeight,
         lifeFade, energyScale, collapseWave, revealFront, dissolveFront, ageCycle,
         hasStarKnot, false, false, true, true, 5.4F, 9.8F, modeId, panelSeed, drawVolume, drawSkeleton
      );
   }

   /**
    * 动态混合拓扑构网：
    * <ul>
    *   <li>取消各面板独立抬升双轨，控制轨严格忠于真实剑轨，{@code archHeight} 仅作用于中腹 {@code sin(πu)sin(πv)}，保证共享中剑 100% 严丝合缝；</li>
    *   <li>利用 {@code UV1.x} bit13/14 传递 {@code seamA/seamB} 无缝焊接位，利用逐顶点 {@code UV2.x} 传递局部发散撕裂因子；</li>
    *   <li>当远端跨距超过 {@code splitSpanHard} 时，CPU 端自动将超宽远段拆分为紧贴 A/B 轨的两条独立流线星海尾羽，彻底消灭图 2 巨幅硬直梯形并砍掉中间 60%+ 空区域光栅化！</li>
    * </ul>
    */
   public void appendVeilPanel(
      Vec3 cameraPos,
      List<Vec3> railAWorld,
      List<Vec3> railBWorld,
      int uSegsRequested,
      float halfThickness,
      float archHeight,
      float lifeFade,
      float energyScale,
      float collapseWave,
      float revealFront,
      float dissolveFront,
      float ageCycle,
      boolean hasStarKnot,
      boolean seamA,
      boolean seamB,
      boolean drawRailASkel,
      boolean drawRailBSkel,
      float splitSpanStart,
      float splitSpanHard,
      int modeId,
      float panelSeed,
      boolean drawVolume,
      boolean drawSkeleton
   ) {
      StarSeaVeilVolumeEmitter.appendVeilPanel(
         this, cameraPos, railAWorld, railBWorld, uSegsRequested, halfThickness, archHeight,
         lifeFade, energyScale, collapseWave, revealFront, dissolveFront, ageCycle,
         hasStarKnot, seamA, seamB, drawRailASkel, drawRailBSkel, splitSpanStart, splitSpanHard,
         modeId, panelSeed, drawVolume, drawSkeleton
      );
   }

   /** 为单条活跃幻影剑轨迹独立追加全分辨率星白飞轨丝（尚未配对成幕的孤剑也同样清晰锐利）。 */
   public void appendStandaloneFilament(
      Vec3 cameraPos,
      List<Vec3> railWorld,
      int uSegsRequested,
      float halfWidth,
      float lifeFade,
      float energyScale,
      float seed
   ) {
      if (!this.building || railWorld.size() < 2 || lifeFade <= 0.003F) {
         return;
      }
      int uSegs = Math.max(4, Math.min(MAX_U, uSegsRequested));
      if (!resampleCurve(railWorld, cameraPos, uSegs, this.denseA, this.denseArcA, this.resampA)) {
         return;
      }
      this.appendCameraFilament(this.resampA, uSegs, halfWidth * 1.35F, lifeFade, 0.15F, energyScale, seed, 1.25F, 0.0F);
   }


   /** 沿已重采样的相对相机曲线挤出面向相机的全分辨率 3 股螺旋骨架光丝（响应织梭前锋截断与烧蚀退场）。 */
   void appendCameraFilament(
      Vector3f[] spineRel,
      int segs,
      float halfWidth,
      float lifeFade,
      float style,
      float energyScale,
      float seed,
      float revealFront,
      float dissolveFront
   ) {
      int needed = segs * 6;
      if (this.skelVerts + needed > MAX_SKEL_VERTS) {
         return;
      }

      for (int i = 0; i <= segs; i++) {
         int prev = Math.max(0, i - 1);
         int next = Math.min(segs, i + 1);
         spineRel[next].sub(spineRel[prev], this.tmpTan);
         this.tmpToCam.set(-spineRel[i].x, -spineRel[i].y, -spineRel[i].z);
         this.tmpTan.cross(this.tmpToCam, this.skelSide[i]);
         float l2 = this.skelSide[i].lengthSquared();
         if (l2 > 1.0E-8F) {
            this.skelSide[i].mul(1.0F / (float)Math.sqrt(l2));
         } else if (i > 0) {
            this.skelSide[i].set(this.skelSide[i - 1]);
         } else {
            this.skelSide[i].set(0.0F, 1.0F, 0.0F);
         }
         if (i > 0 && this.skelSide[i].dot(this.skelSide[i - 1]) < 0.0F) {
            this.skelSide[i].negate();
         }
      }

      for (int i = 0; i <= segs; i++) {
         this.skelSideTmp[i].set(this.skelSide[i]);
      }
      for (int i = 1; i < segs; i++) {
         this.skelSide[i].set(this.skelSideTmp[i]).mul(0.50F)
            .fma(0.25F, this.skelSideTmp[i - 1])
            .fma(0.25F, this.skelSideTmp[i + 1]);
         normalizeSafe(this.skelSide[i], this.skelSideTmp[i]);
      }

      float cg = clamp01(style);
      float ca = clamp01(seed);
      int written = 0;

      for (int i = 0; i < segs; i++) {
         float u0 = i / (float)segs;
         float u1 = (i + 1) / (float)segs;
         if (u0 > revealFront + 0.03F) {
            break;
         }
         float uMid = 0.5F * (u0 + u1);
         // 诞生前锋包络（前沿 0.08 内骤亮成织梭电离尖锋）
         float revMask0 = clamp01((revealFront - u0 + 0.03F) / 0.06F);
         float revMask1 = clamp01((revealFront - u1 + 0.03F) / 0.06F);
         float shuttleBoost = (revealFront < 1.08F)
            ? (float)Math.exp(-Math.pow((uMid - revealFront) / 0.085F, 2.0)) * 0.55F
            : 0.0F;

         // 退场噪声感烧蚀包络（自尾端/波浪节点渐蚀，边沿短促提亮呈灼烧感）
         float disMask0 = 1.0F;
         float disMask1 = 1.0F;
         float burnBoost = 0.0F;
         if (dissolveFront > 0.005F) {
            float wave0 = 0.5F + 0.5F * (float)Math.sin(u0 * 17.0F + seed * 19.0F);
            float wave1 = 0.5F + 0.5F * (float)Math.sin(u1 * 17.0F + seed * 19.0F);
            float thr0 = (1.0F - u0) * 0.65F + wave0 * 0.35F;
            float thr1 = (1.0F - u1) * 0.65F + wave1 * 0.35F;
            disMask0 = clamp01((thr0 - dissolveFront + 0.14F) / 0.16F);
            disMask1 = clamp01((thr1 - dissolveFront + 0.14F) / 0.16F);
            float thrMid = 0.5F * (thr0 + thr1);
            if (Math.abs(thrMid - dissolveFront) < 0.12F) {
               burnBoost = 0.42F * (1.0F - Math.abs(thrMid - dissolveFront) / 0.12F);
            }
         }
         float cr0 = clamp01(lifeFade * revMask0 * disMask0);
         float cr1 = clamp01(lifeFade * revMask1 * disMask1);
         if (cr0 <= 0.004F && cr1 <= 0.004F) {
            continue;
         }
         float cb = clamp01((energyScale + shuttleBoost + burnBoost) * 0.5F);

         float hw0 = halfWidth * (0.34F + 0.66F * (float)Math.sin(Math.PI * u0));
         float hw1 = halfWidth * (0.34F + 0.66F * (float)Math.sin(Math.PI * u1));

         // 远距柔和角补偿（避免远景退化成 1px 闪烁纯白硬线）
         float dist0 = Math.max(1.0F, spineRel[i].length());
         float dist1 = Math.max(1.0F, spineRel[i + 1].length());
         hw0 = Math.max(hw0, dist0 * 0.0046F);
         hw1 = Math.max(hw1, dist1 * 0.0046F);

         this.tmpP0.set(spineRel[i]).fma(-hw0, this.skelSide[i]);
         this.tmpP1.set(spineRel[i]).fma( hw0, this.skelSide[i]);
         this.tmpP2.set(spineRel[i + 1]).fma( hw1, this.skelSide[i + 1]);
         this.tmpP3.set(spineRel[i + 1]).fma(-hw1, this.skelSide[i + 1]);

         putSkelVert(this.tmpP0, cr0, cg, cb, ca, u0, 0.0F);
         putSkelVert(this.tmpP1, cr0, cg, cb, ca, u0, 1.0F);
         putSkelVert(this.tmpP2, cr1, cg, cb, ca, u1, 1.0F);
         putSkelVert(this.tmpP0, cr0, cg, cb, ca, u0, 0.0F);
         putSkelVert(this.tmpP2, cr1, cg, cb, ca, u1, 1.0F);
         putSkelVert(this.tmpP3, cr1, cg, cb, ca, u1, 0.0F);
         written += 6;
      }
      this.skelVerts += written;
   }

   void putSkelQuad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, float cr, float cg, float cb, float ca) {
      putSkelVert(a, cr, cg, cb, ca, 0.0F, 0.0F);
      putSkelVert(b, cr, cg, cb, ca, 0.0F, 1.0F);
      putSkelVert(c, cr, cg, cb, ca, 1.0F, 1.0F);
      putSkelVert(a, cr, cg, cb, ca, 0.0F, 0.0F);
      putSkelVert(c, cr, cg, cb, ca, 1.0F, 1.0F);
      putSkelVert(d, cr, cg, cb, ca, 1.0F, 0.0F);
      this.skelVerts += 6;
   }

   void putSkelVert(Vector3f p, float r, float g, float b, float a, float u, float v) {
      this.skelBuilder.addVertex(p.x, p.y, p.z).setColor(r, g, b, a).setUv(u, v);
   }

   /** 结束本帧三通道构网并分别上传至动态 VBO（零泄漏安全回收空缓冲）。 */
   public boolean uploadFrame() {
      if (!this.building) {
         return this.hasAnyUploaded();
      }
      this.building = false;
      RenderSystem.assertOnRenderThread();

      this.uploadedVolVerts = uploadOne(this.volBuilder, this.volVerts, true);
      this.volBuilder = null;
      this.uploadedSkelVerts = uploadOne(this.skelBuilder, this.skelVerts, false, true);
      this.skelBuilder = null;
      this.uploadedSwordVerts = uploadOne(this.swordBuilder, this.swordVerts, false, false);
      this.swordBuilder = null;
      return this.hasAnyUploaded();
   }

   int uploadOne(@Nullable BufferBuilder builder, int count, boolean isVol) {
      return uploadOne(builder, count, isVol, false);
   }

   int uploadOne(@Nullable BufferBuilder builder, int count, boolean isVol, boolean isSkel) {
      MeshData rb = builder != null ? builder.build() : null;
      if (rb == null || count <= 0) {
         if (rb != null) {
            rb.close();
         }
         return 0;
      }
      VertexBuffer target;
      if (isVol) {
         if (this.volumeVbo == null) {
            this.volumeVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
         }
         target = this.volumeVbo;
      } else if (isSkel) {
         if (this.skeletonVbo == null) {
            this.skeletonVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
         }
         target = this.skeletonVbo;
      } else {
         if (this.swordVbo == null) {
            this.swordVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
         }
         target = this.swordVbo;
      }
      target.bind();
      target.upload(rb);
      VertexBuffer.unbind();
      return count;
   }

   public boolean hasAnyUploaded() {
      return this.uploadedVolVerts > 0 || this.uploadedSkelVerts > 0 || this.uploadedSwordVerts > 0;
   }

   @Nullable
   public VertexBuffer volumeVbo() {
      return this.uploadedVolVerts > 0 ? this.volumeVbo : null;
   }

   @Nullable
   public VertexBuffer skeletonVbo() {
      return this.uploadedSkelVerts > 0 ? this.skeletonVbo : null;
   }

   @Nullable
   public VertexBuffer swordVbo() {
      return this.uploadedSwordVerts > 0 ? this.swordVbo : null;
   }

   public int uploadedVolVerts() {
      return this.uploadedVolVerts;
   }

   public int uploadedSkelVerts() {
      return this.uploadedSkelVerts;
   }

   public int uploadedSwordVerts() {
      return this.uploadedSwordVerts;
   }

   private void abortActiveBuilds() {
      discardQuiet(this.volBuilder);
      discardQuiet(this.skelBuilder);
      discardQuiet(this.swordBuilder);
      this.volBuilder = null;
      this.skelBuilder = null;
      this.swordBuilder = null;
      this.building = false;
   }

   public void destroy() {
      this.abortActiveBuilds();
      this.volVerts = 0;
      this.skelVerts = 0;
      this.swordVerts = 0;
      this.uploadedVolVerts = 0;
      this.uploadedSkelVerts = 0;
      this.uploadedSwordVerts = 0;
      if (RenderSystem.isOnRenderThread()) {
         if (this.volumeVbo != null) {
            this.volumeVbo.close();
            this.volumeVbo = null;
         }
         if (this.skeletonVbo != null) {
            this.skeletonVbo.close();
            this.skeletonVbo = null;
         }
         if (this.swordVbo != null) {
            this.swordVbo.close();
            this.swordVbo = null;
         }
      }
      this.volByteBuffer.close();
      this.skelByteBuffer.close();
      this.swordByteBuffer.close();
   }

   /** 自动外法线 CCW 绕序校准四边形写入（支持 4 顶点独立 uv2x 插值局部发散撕裂因子）。 */
   void emitOrientedQuadSplit(
      BufferBuilder builder,
      Vector3f a, Vector3f b, Vector3f c, Vector3f d,
      float uA, float vA, float uB, float vB, float uC, float vC, float uD, float vD,
      Vector3f outwardNormal,
      float r, float g, float bCol, float aCol,
      int uv1x, int uv1y, int uv2xA, int uv2xB, int uv2xC, int uv2xD, int uv2y
   ) {
      this.tmpE1.set(b).sub(a);
      this.tmpE2.set(c).sub(a);
      this.tmpE1.cross(this.tmpE2, this.tmpCross);
      boolean flip = this.tmpCross.dot(outwardNormal) < 0.0F;
      if (!flip) {
         putEntityVert(builder, a, r, g, bCol, aCol, uA, vA, uv1x, uv1y, uv2xA, uv2y, outwardNormal);
         putEntityVert(builder, b, r, g, bCol, aCol, uB, vB, uv1x, uv1y, uv2xB, uv2y, outwardNormal);
         putEntityVert(builder, c, r, g, bCol, aCol, uC, vC, uv1x, uv1y, uv2xC, uv2y, outwardNormal);
         putEntityVert(builder, a, r, g, bCol, aCol, uA, vA, uv1x, uv1y, uv2xA, uv2y, outwardNormal);
         putEntityVert(builder, c, r, g, bCol, aCol, uC, vC, uv1x, uv1y, uv2xC, uv2y, outwardNormal);
         putEntityVert(builder, d, r, g, bCol, aCol, uD, vD, uv1x, uv1y, uv2xD, uv2y, outwardNormal);
      } else {
         putEntityVert(builder, a, r, g, bCol, aCol, uA, vA, uv1x, uv1y, uv2xA, uv2y, outwardNormal);
         putEntityVert(builder, c, r, g, bCol, aCol, uC, vC, uv1x, uv1y, uv2xC, uv2y, outwardNormal);
         putEntityVert(builder, b, r, g, bCol, aCol, uB, vB, uv1x, uv1y, uv2xB, uv2y, outwardNormal);
         putEntityVert(builder, a, r, g, bCol, aCol, uA, vA, uv1x, uv1y, uv2xA, uv2y, outwardNormal);
         putEntityVert(builder, d, r, g, bCol, aCol, uD, vD, uv1x, uv1y, uv2xD, uv2y, outwardNormal);
         putEntityVert(builder, c, r, g, bCol, aCol, uC, vC, uv1x, uv1y, uv2xC, uv2y, outwardNormal);
      }
   }

   /** 自动外法线 CCW 绕序校准四边形写入（保障 GL_FRONT 正面剔除下 100% 精准命中远侧背面）。 */
   void emitOrientedQuad(
      BufferBuilder builder,
      Vector3f a, Vector3f b, Vector3f c, Vector3f d,
      float uA, float vA, float uB, float vB, float uC, float vC, float uD, float vD,
      Vector3f outwardNormal,
      float r, float g, float bCol, float aCol,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      this.emitOrientedQuadSplit(builder, a, b, c, d, uA, vA, uB, vB, uC, vC, uD, vD, outwardNormal, r, g, bCol, aCol, uv1x, uv1y, uv2x, uv2x, uv2x, uv2x, uv2y);
   }

   static void putEntityVert(
      BufferBuilder builder,
      Vector3f pos,
      float r, float g, float b, float a,
      float u, float v,
      int uv1x, int uv1y,
      int uv2x, int uv2y,
      Vector3f normal
   ) {
      builder.addVertex(pos.x, pos.y, pos.z)
         .setColor(r, g, b, a)
         .setUv(u, v)
         .setUv1(uv1x, uv1y)
         .setUv2(uv2x, uv2y)
         .setNormal(normal.x, normal.y, normal.z);
   }

   /** 向心 Catmull-Rom（α = 0.5）细分 + 累计弧长均匀重采样，返回相对相机坐标点列。 */
   static boolean resampleCurve(
      List<Vec3> worldPts,
      Vec3 cameraPos,
      int outSegs,
      Vector3f[] denseBuf,
      float[] denseArc,
      Vector3f[] outBuf
   ) {
      int n = worldPts.size();
      if (n < 2) {
         return false;
      }
      int denseN = Math.min(DENSE_SAMPLES, Math.max(outSegs, (n - 1) * 4));
      float totalLen = 0.0F;
      for (int i = 0; i <= denseN; i++) {
         float s = (i / (float)denseN) * (n - 1);
         int seg = Math.min(n - 2, (int)Math.floor(s));
         float localT = s - seg;
         evalCentripetalCatmullRom(
            worldPts.get(Math.max(0, seg - 1)),
            worldPts.get(seg),
            worldPts.get(Math.min(n - 1, seg + 1)),
            worldPts.get(Math.min(n - 1, seg + 2)),
            localT, cameraPos, denseBuf[i]
         );
         if (i == 0) {
            denseArc[0] = 0.0F;
         } else {
            totalLen += denseBuf[i].distance(denseBuf[i - 1]);
            denseArc[i] = totalLen;
         }
      }
      if (totalLen < 0.06F) {
         return false;
      }
      int cursor = 0;
      for (int i = 0; i <= outSegs; i++) {
         float targetDist = (i / (float)outSegs) * totalLen;
         while (cursor < denseN - 1 && denseArc[cursor + 1] < targetDist) {
            cursor++;
         }
         float d0 = denseArc[cursor];
         float d1 = denseArc[cursor + 1];
         float alpha = (d1 - d0) > 1.0E-5F ? clamp01((targetDist - d0) / (d1 - d0)) : 0.0F;
         denseBuf[cursor].lerp(denseBuf[cursor + 1], alpha, outBuf[i]);
      }
      return true;
   }

   static void evalCentripetalCatmullRom(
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

   static void discardQuiet(@Nullable BufferBuilder builder) {
      if (builder != null) {
         try {
            MeshData stray = builder.build();
            if (stray != null) {
               stray.close();
            }
         } catch (Throwable ignored) {
         }
      }
   }

   static void normalizeSafe(Vector3f v, Vector3f fallback) {
      float l2 = v.lengthSquared();
      if (l2 > 1.0E-8F) {
         v.mul(1.0F / (float)Math.sqrt(l2));
      } else {
         v.set(fallback);
      }
   }

   static int encode01(float v) {
      return Math.max(0, Math.min(30000, Math.round(clamp01(v) * 30000.0F)));
   }

   static int encode8(float v) {
      return Math.max(0, Math.min(255, Math.round(clamp01(v) * 255.0F)));
   }

   static int encode7(float v) {
      return Math.max(0, Math.min(127, Math.round(clamp01(v) * 127.0F)));
   }

   static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   static float smoothstep01(float edge0, float edge1, float x) {
      if (edge1 <= edge0 + 1.0E-5F) {
         return x >= edge1 ? 1.0F : 0.0F;
      }
      float t = clamp01((x - edge0) / (edge1 - edge0));
      return t * t * (3.0F - 2.0F * t);
   }

   static float fract01(float v) {
      return v - (float)Math.floor(v);
   }

   public void appendStarKnotFlare(Vec3 cameraPos, Vec3 posWorld, float radius, float strength, float energy01, float phase01) {
      StarSeaVeilSwordMeshEmitter.appendStarKnotFlare(this, cameraPos, posWorld, radius, strength, energy01, phase01);
   }

   public void appendImpactShockRing(Vec3 cameraPos, Vec3 centerWorld, Vec3 axisDir, float radius, float thickness, float alpha, float phase01) {
      StarSeaVeilSwordMeshEmitter.appendImpactShockRing(this, cameraPos, centerWorld, axisDir, radius, thickness, alpha, phase01);
   }

   public void appendCosmicPrismSword(
      Vec3 cameraPos, Vec3 worldPos, float yRotDeg, float xRotDeg, float rollDeg,
      boolean hasHitEntity, float hitEntityYRotDeg, float offsetYawDeg,
      float stateVal, float alpha, float energyScale, float seed, float timeSec
   ) {
      StarSeaVeilSwordMeshEmitter.appendCosmicPrismSword(
         this, cameraPos, worldPos, yRotDeg, xRotDeg, rollDeg,
         hasHitEntity, hitEntityYRotDeg, offsetYawDeg, stateVal, alpha, energyScale, seed, timeSec
      );
   }
}
