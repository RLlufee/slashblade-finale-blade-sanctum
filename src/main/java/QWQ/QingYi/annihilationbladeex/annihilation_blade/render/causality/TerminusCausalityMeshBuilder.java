package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.causality;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.FxMath;
import QWQ.QingYi.annihilationbladeex.render_engine.capture.CinemaTextures;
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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃 SE 3「因果坍缩·时空裂痕」无数量硬顶真 3D 批处理动态 VBO 构网器。
 * <p>
 * 单帧将视野内全部活跃 3D 裂痕、闭合残疤与吞噬刃闪合批至三组动态 VBO（零 16 槽限制）：
 * <ul>
 *   <li><b>{@code solidVbo}（写共享 D24，Body + HDR 双用）</b>：
 *       Part 0 深凹 3D 立体异界镜廊腔室 + 冷靛纵瞳（{@code UV0 = (uIso, vIso)} + 14-bit 精确滚转角）、
 *       Part 1 22 节点非对称锯齿暗曜蓝钢厚晶断壁与 3 条次级折角分叉、
 *       Part 2 裂口周缘 6 枚低密度暗曜立体碎晶微屑；</li>
 *   <li><b>{@code fxVbo}（仅进 HDR / 极轻薄残疤 Body）</b>：
 *       Part 3 闭合后 3 秒透明空间愈合残疤与合缝冷白封刃线、
 *       Part 4 吞噬沿脊十字空间刃闪；</li>
 *   <li><b>{@code warpVbo}（Stage 2b 真 3D 玻璃棱面折射 {@code warpMask}）</b>：
 *       紧贴断壁周缘的 6 块倾斜厚切水晶折面 + 断壁外裙 + 3 秒愈合残疤微颤折射细痕，
 *       彻底消灭旧版 2D 屏幕大绿圈拉扯！</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusCausalityMeshBuilder {
   private static final int PART_GALLERY = 0;
   private static final int PART_WALL = 1;
   private static final int PART_SHARD = 2;
   private static final int PART_RESIDUAL = 3;
   private static final int PART_DEVOUR_SLASH = 4;
   private static final int PART_DEVOUR_TETHER = 5;

   private static final int SEGMENTS_NEAR = 22;
   private static final int SEGMENTS_FAR = 12;

   @Nullable private ByteBufferBuilder solidMem;
   @Nullable private ByteBufferBuilder fxMem;
   @Nullable private ByteBufferBuilder warpMem;
   @Nullable private BufferBuilder solidBuf;
   @Nullable private BufferBuilder fxBuf;
   @Nullable private BufferBuilder warpBuf;
   @Nullable private VertexBuffer solidVbo;
   @Nullable private VertexBuffer fxVbo;
   @Nullable private VertexBuffer warpVbo;

   private boolean building;
   private int solidVerts;
   private int fxVerts;
   private int warpVerts;

   // 每裂痕复用的临时顶点轮廓数组（零每帧 GC）
   private final float[] spineX = new float[SEGMENTS_NEAR + 1];
   private final float[] spineY = new float[SEGMENTS_NEAR + 1];
   private final float[] spineZ = new float[SEGMENTS_NEAR + 1];
   private final float[] spineJag = new float[SEGMENTS_NEAR + 1];
   private final float[] leftInX = new float[SEGMENTS_NEAR + 1];
   private final float[] leftInY = new float[SEGMENTS_NEAR + 1];
   private final float[] leftInZ = new float[SEGMENTS_NEAR + 1];
   private final float[] rightInX = new float[SEGMENTS_NEAR + 1];
   private final float[] rightInY = new float[SEGMENTS_NEAR + 1];
   private final float[] rightInZ = new float[SEGMENTS_NEAR + 1];
   private final float[] leftOutX = new float[SEGMENTS_NEAR + 1];
   private final float[] leftOutY = new float[SEGMENTS_NEAR + 1];
   private final float[] leftOutZ = new float[SEGMENTS_NEAR + 1];
   private final float[] rightOutX = new float[SEGMENTS_NEAR + 1];
   private final float[] rightOutY = new float[SEGMENTS_NEAR + 1];
   private final float[] rightOutZ = new float[SEGMENTS_NEAR + 1];
   private final float[] leftBackX = new float[SEGMENTS_NEAR + 1];
   private final float[] leftBackY = new float[SEGMENTS_NEAR + 1];
   private final float[] leftBackZ = new float[SEGMENTS_NEAR + 1];
   private final float[] rightBackX = new float[SEGMENTS_NEAR + 1];
   private final float[] rightBackY = new float[SEGMENTS_NEAR + 1];
   private final float[] rightBackZ = new float[SEGMENTS_NEAR + 1];
   private final float[] leftHalfIso = new float[SEGMENTS_NEAR + 1];
   private final float[] rightHalfIso = new float[SEGMENTS_NEAR + 1];

   private final Vector3f tmpFwd = new Vector3f();
   private final Vector3f tmpAcross = new Vector3f();
   private final Vector3f tmpSpine = new Vector3f();

   public void beginFrame() {
      this.discardFrame();
      if (this.solidMem == null) this.solidMem = new ByteBufferBuilder(262144);
      if (this.fxMem == null) this.fxMem = new ByteBufferBuilder(131072);
      if (this.warpMem == null) this.warpMem = new ByteBufferBuilder(131072);
      this.solidBuf = new BufferBuilder(this.solidMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.fxBuf = new BufferBuilder(this.fxMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.warpBuf = new BufferBuilder(this.warpMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
      this.solidVerts = 0;
      this.fxVerts = 0;
      this.warpVerts = 0;
   }

   public void discardFrame() {
      if (this.building) {
         this.building = false;
         releaseQuiet(this.solidBuf);
         releaseQuiet(this.fxBuf);
         releaseQuiet(this.warpBuf);
         this.solidBuf = null;
         this.fxBuf = null;
         this.warpBuf = null;
      }
      this.solidVerts = 0;
      this.fxVerts = 0;
      this.warpVerts = 0;
   }

   private static void releaseQuiet(@Nullable BufferBuilder buf) {
      if (buf == null) return;
      try {
         MeshData rb = buf.build();
         if (rb != null) {
            rb.close();
         }
      } catch (Throwable ignored) {
      }
   }

   /**
    * 向本帧动态 VBO 追加一道真 3D 时空裂痕（自动涵盖活跃立体镜廊态、合缝封刃态与闭合 3 秒愈合残疤态）。
    */
   void addRift(
      FxFrame frame,
      TerminusCausalityNode node,
      float poolAgeF,
      float blueprintMix,
      float globalAlpha,
      boolean highDetail
   ) {
      if (!this.building || globalAlpha <= 0.004F) {
         return;
      }
      float local = poolAgeF - node.startAge;
      if (local < 0.0F || local > node.duration + TerminusCausalityHelper.RESIDUAL_SCAR_TICKS) {
         return;
      }

      float cx = (float)(node.center.x - frame.camera.x);
      float cy = (float)(node.center.y - frame.camera.y);
      float cz = (float)(node.center.z - frame.camera.z);
      float camDistSqr = cx * cx + cy * cy + cz * cz;
      if (camDistSqr > 170.0F * 170.0F) {
         return;
      }
      float camDist = (float)Math.sqrt(camDistSqr);

      // 自动令面法线面向相机（360° 绕行正反双面皆呈立体深凹异界镜廊，且保持 across × spine = +fwd 右手正交）
      this.tmpSpine.set(node.spine);
      this.tmpFwd.set(node.faceNormal);
      this.tmpAcross.set(node.across);
      float camDot = -(cx * this.tmpFwd.x + cy * this.tmpFwd.y + cz * this.tmpFwd.z);
      if (camDot < 0.0F) {
         this.tmpFwd.negate();
         this.tmpAcross.negate();
      }

      // 近相机物理防遮挡守卫（防止玩家贴脸走入裂痕时糊满屏幕）
      float planeDist = Math.abs(cx * this.tmpFwd.x + cy * this.tmpFwd.y + cz * this.tmpFwd.z);
      float nearGuard = Mth.clamp((camDist - 0.65F) / 0.72F, 0.0F, 1.0F);
      if (camDist < node.halfHeight + 0.85F) {
         nearGuard = Math.min(nearGuard, Mth.clamp((planeDist - 0.36F) / 0.52F, 0.0F, 1.0F));
      }
      float baseAlpha = globalAlpha * nearGuard;
      if (baseAlpha <= 0.004F) {
         return;
      }

      float devourPulse = node.devourPulse(poolAgeF);
      float crackOpen = TerminusCausalityHelper.crackOpenCurve(local, node.duration, node.seedPhase, devourPulse);
      float lenScale = TerminusCausalityHelper.lengthScaleCurve(local, node.duration);
      float openFlash = TerminusCausalityHelper.openFlashCurve(local);
      float sealGlint = TerminusCausalityHelper.sealGlintCurve(local, node.duration);
      float residualAlpha = TerminusCausalityHelper.residualScarAlpha(local, node.duration);

      int rollIdx = TerminusCausalityHelper.encodeRollIndex(this.tmpAcross, this.tmpSpine, this.tmpFwd);
      int bpByte = toByte(blueprintMix);
      int segs = (highDetail && camDist < 28.0F) ? SEGMENTS_NEAR : SEGMENTS_FAR;

      // 1. 活跃张开态：Part 0 深凹高维星渊与4D晶格矩阵 + Part 1 极暗黑曜矿物断壁 + Part 2 碎晶与折面折射
      if (crackOpen > 0.012F && lenScale > 0.02F) {
         float halfH = node.halfHeight * lenScale;
         // 适度拓宽门缝视野（maxHalfW = 0.255*halfH）：既保持凌厉剑伤剪影，又清晰展现深处旋转的4D超立方体星群与流动星云！
         float openClamp = Math.min(crackOpen, 1.25F);
         float maxHalfW = halfH * (0.132F + 0.123F * openClamp);
         // 与 GLSL cavDepthIso 100% 锁步的无误差深度比（消除斜视中脊折角），同时保持充裕 D24 深度吞噬生物！
         float cavityDepth = maxHalfW * 0.72F;
         // 断壁改为薄而碎的暗曜矿物剥片，厚度由多层真实三角面表现，绝不形成宽塑料亮框。
         float rimWidth = Mth.clamp(maxHalfW * 0.16F + 0.014F * node.visualScale, 0.024F, 0.080F);
         float rimDepth = Mth.clamp(rimWidth * 0.65F, 0.020F, 0.056F);

         int rDevour = toByte(devourPulse);
         int gFlash = toByte(Math.max(openFlash, sealGlint * 0.9F));
         int aSolid = toByte(baseAlpha);
         int openByte = Mth.clamp(Math.round(crackOpen * 200.0F), 0, 255);

         // 预计算锯齿脊线与三圈 3D 轮廓顶点（内唇 / 前凸暗脊 / 背侧厚壁）
         for (int i = 0; i <= segs; i++) {
            float u = (float)i / segs * 2.0F - 1.0F;
            float taper = (float)Math.pow(Math.max(0.0F, 1.0F - u * u), 1.02);
            float jag = node.jagSample(u) * taper;
            float jagWorld = jag * halfH;
            // 非对称左右锯齿错牙（如钢化黑晶崩裂）
            float toothL = 1.0F + 0.085F * (float)Math.sin(i * 1.73F + node.seedPhase)
               + 0.035F * (float)Math.sin(i * 3.91F - node.seedPhase * 1.3F);
            float toothR = 1.0F + 0.085F * (float)Math.cos(i * 1.61F - node.seedPhase * 1.3F)
               + 0.032F * (float)Math.sin(i * 4.17F + node.seedPhase * 0.7F);
            float hw = maxHalfW * taper;
            float hwL = hw * toothL;
            float hwR = hw * toothR;
            float rw = rimWidth * (0.22F + 0.78F * taper);

            this.spineJag[i] = jag;
            float invHalfH = 1.0F / Math.max(0.15F, halfH);
            this.leftHalfIso[i] = hwL * invHalfH;
            this.rightHalfIso[i] = hwR * invHalfH;

            float sx = cx + this.tmpSpine.x * (u * halfH) + this.tmpAcross.x * jagWorld;
            float sy = cy + this.tmpSpine.y * (u * halfH) + this.tmpAcross.y * jagWorld;
            float sz = cz + this.tmpSpine.z * (u * halfH) + this.tmpAcross.z * jagWorld;
            // 中脊向裂口深处凹陷 cavityDepth，令被吞噬生物沿 -fwd 潜入时经硬件 D24 被门洞真实吞没！
            this.spineX[i] = sx - this.tmpFwd.x * (cavityDepth * taper);
            this.spineY[i] = sy - this.tmpFwd.y * (cavityDepth * taper);
            this.spineZ[i] = sz - this.tmpFwd.z * (cavityDepth * taper);

            // 左右内唇（z = 0）
            this.leftInX[i] = sx - this.tmpAcross.x * hwL;
            this.leftInY[i] = sy - this.tmpAcross.y * hwL;
            this.leftInZ[i] = sz - this.tmpAcross.z * hwL;
            this.rightInX[i] = sx + this.tmpAcross.x * hwR;
            this.rightInY[i] = sy + this.tmpAcross.y * hwR;
            this.rightInZ[i] = sz + this.tmpAcross.z * hwR;

            // 前凸厚晶外脊（z = +rimDepth * 0.45）
            this.leftOutX[i] = sx - this.tmpAcross.x * (hwL + rw) + this.tmpFwd.x * (rimDepth * 0.45F * taper);
            this.leftOutY[i] = sy - this.tmpAcross.y * (hwL + rw) + this.tmpFwd.y * (rimDepth * 0.45F * taper);
            this.leftOutZ[i] = sz - this.tmpAcross.z * (hwL + rw) + this.tmpFwd.z * (rimDepth * 0.45F * taper);
            this.rightOutX[i] = sx + this.tmpAcross.x * (hwR + rw) + this.tmpFwd.x * (rimDepth * 0.45F * taper);
            this.rightOutY[i] = sy + this.tmpAcross.y * (hwR + rw) + this.tmpFwd.y * (rimDepth * 0.45F * taper);
            this.rightOutZ[i] = sz + this.tmpAcross.z * (hwR + rw) + this.tmpFwd.z * (rimDepth * 0.45F * taper);

            // 背斜厚晶收边（z = -rimDepth * 0.85，保证 85° 侧视仍具厚重三维立体感）
            this.leftBackX[i] = sx - this.tmpAcross.x * (hwL + rw * 0.42F) - this.tmpFwd.x * (rimDepth * 0.85F * taper);
            this.leftBackY[i] = sy - this.tmpAcross.y * (hwL + rw * 0.42F) - this.tmpFwd.y * (rimDepth * 0.85F * taper);
            this.leftBackZ[i] = sz - this.tmpAcross.z * (hwL + rw * 0.42F) - this.tmpFwd.z * (rimDepth * 0.85F * taper);
            this.rightBackX[i] = sx + this.tmpAcross.x * (hwR + rw * 0.42F) - this.tmpFwd.x * (rimDepth * 0.85F * taper);
            this.rightBackY[i] = sy + this.tmpAcross.y * (hwR + rw * 0.42F) - this.tmpFwd.y * (rimDepth * 0.85F * taper);
            this.rightBackZ[i] = sz + this.tmpAcross.z * (hwR + rw * 0.42F) - this.tmpFwd.z * (rimDepth * 0.85F * taper);
         }

         int uv1Gallery = packPartSeed(PART_GALLERY, node.seedByte);
         int uv1Wall = packPartSeed(PART_WALL, node.seedByte);

         // A) Part 0：深凹立体异界镜廊 + 冷靛纵瞳（左右各一条带状三角带，UV0 为各向同性 (uIso, vIso)）
         for (int i = 0; i < segs; i++) {
            float v0 = (float)i / segs * 2.0F - 1.0F;
            float v1 = (float)(i + 1) / segs * 2.0F - 1.0F;
            float uMid0 = this.spineJag[i];
            float uMid1 = this.spineJag[i + 1];
            float uLeft0 = uMid0 - this.leftHalfIso[i];
            float uLeft1 = uMid1 - this.leftHalfIso[i + 1];
            float uRight0 = uMid0 + this.rightHalfIso[i];
            float uRight1 = uMid1 + this.rightHalfIso[i + 1];

            // 左半镜廊腔
            emitQuad(
               this.solidBuf,
               this.spineX[i], this.spineY[i], this.spineZ[i], uMid0, v0, 0,
               this.leftInX[i], this.leftInY[i], this.leftInZ[i], uLeft0, v0, 255,
               this.leftInX[i + 1], this.leftInY[i + 1], this.leftInZ[i + 1], uLeft1, v1, 255,
               this.spineX[i + 1], this.spineY[i + 1], this.spineZ[i + 1], uMid1, v1, 0,
               this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z,
               rDevour, gFlash, bpByte, aSolid, uv1Gallery, rollIdx, openByte
            );
            // 右半镜廊腔
            emitQuad(
               this.solidBuf,
               this.spineX[i], this.spineY[i], this.spineZ[i], uMid0, v0, 0,
               this.spineX[i + 1], this.spineY[i + 1], this.spineZ[i + 1], uMid1, v1, 0,
               this.rightInX[i + 1], this.rightInY[i + 1], this.rightInZ[i + 1], uRight1, v1, 255,
               this.rightInX[i], this.rightInY[i], this.rightInZ[i], uRight0, v0, 255,
               this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z,
               rDevour, gFlash, bpByte, aSolid, uv1Gallery, rollIdx, openByte
            );
            this.solidVerts += 12;
         }

         // B) Part 1：左右立体锯齿暗曜厚晶断壁（前斜亮唇 + 背斜暗壁，同时将前斜外裙写入 warpBuf）
         float lnx = -this.tmpAcross.x * 0.56F + this.tmpFwd.x * 0.83F;
         float lny = -this.tmpAcross.y * 0.56F + this.tmpFwd.y * 0.83F;
         float lnz = -this.tmpAcross.z * 0.56F + this.tmpFwd.z * 0.83F;
         float rnx = this.tmpAcross.x * 0.56F + this.tmpFwd.x * 0.83F;
         float rny = this.tmpAcross.y * 0.56F + this.tmpFwd.y * 0.83F;
         float rnz = this.tmpAcross.z * 0.56F + this.tmpFwd.z * 0.83F;

         for (int i = 0; i < segs; i++) {
            float t0 = (float)i / segs;
            float t1 = (float)(i + 1) / segs;
            // 左断壁前斜唇 & 背壁
            emitFacetedQuad(
               this.solidBuf,
               this.leftInX[i], this.leftInY[i], this.leftInZ[i], t0, 0.0F, 255,
               this.leftOutX[i], this.leftOutY[i], this.leftOutZ[i], t0, 1.0F, 255,
               this.leftOutX[i + 1], this.leftOutY[i + 1], this.leftOutZ[i + 1], t1, 1.0F, 255,
               this.leftInX[i + 1], this.leftInY[i + 1], this.leftInZ[i + 1], t1, 0.0F, 255,
               lnx, lny, lnz, rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
            );
            emitFacetedQuad(
               this.solidBuf,
               this.leftOutX[i], this.leftOutY[i], this.leftOutZ[i], t0, 1.0F, 180,
               this.leftBackX[i], this.leftBackY[i], this.leftBackZ[i], t0, 0.25F, 120,
               this.leftBackX[i + 1], this.leftBackY[i + 1], this.leftBackZ[i + 1], t1, 0.25F, 120,
               this.leftOutX[i + 1], this.leftOutY[i + 1], this.leftOutZ[i + 1], t1, 1.0F, 180,
               -this.tmpAcross.x * 0.72F - this.tmpFwd.x * 0.69F,
               -this.tmpAcross.y * 0.72F - this.tmpFwd.y * 0.69F,
               -this.tmpAcross.z * 0.72F - this.tmpFwd.z * 0.69F,
               rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
            );
            // 右断壁前斜唇 & 背壁
            emitFacetedQuad(
               this.solidBuf,
               this.rightInX[i], this.rightInY[i], this.rightInZ[i], t0, 0.0F, 255,
               this.rightInX[i + 1], this.rightInY[i + 1], this.rightInZ[i + 1], t1, 0.0F, 255,
               this.rightOutX[i + 1], this.rightOutY[i + 1], this.rightOutZ[i + 1], t1, 1.0F, 255,
               this.rightOutX[i], this.rightOutY[i], this.rightOutZ[i], t0, 1.0F, 255,
               rnx, rny, rnz, rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
            );
            emitFacetedQuad(
               this.solidBuf,
               this.rightOutX[i], this.rightOutY[i], this.rightOutZ[i], t0, 1.0F, 180,
               this.rightOutX[i + 1], this.rightOutY[i + 1], this.rightOutZ[i + 1], t1, 1.0F, 180,
               this.rightBackX[i + 1], this.rightBackY[i + 1], this.rightBackZ[i + 1], t1, 0.25F, 120,
               this.rightBackX[i], this.rightBackY[i], this.rightBackZ[i], t0, 0.25F, 120,
               this.tmpAcross.x * 0.72F - this.tmpFwd.x * 0.69F,
               this.tmpAcross.y * 0.72F - this.tmpFwd.y * 0.69F,
               this.tmpAcross.z * 0.72F - this.tmpFwd.z * 0.69F,
               rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
            );
            this.solidVerts += 24;

            // 紧贴断壁外沿写入 Stage 2b Warp（清脆折裂，绝无大面积绿草漩涡）
            emitQuad(
               this.warpBuf,
               this.leftInX[i], this.leftInY[i], this.leftInZ[i], t0, 0.0F, 255,
               this.leftOutX[i], this.leftOutY[i], this.leftOutZ[i], t0, 1.0F, 255,
               this.leftOutX[i + 1], this.leftOutY[i + 1], this.leftOutZ[i + 1], t1, 1.0F, 255,
               this.leftInX[i + 1], this.leftInY[i + 1], this.leftInZ[i + 1], t1, 0.0F, 255,
               lnx, lny, lnz, rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
            );
            emitQuad(
               this.warpBuf,
               this.rightInX[i], this.rightInY[i], this.rightInZ[i], t0, 0.0F, 255,
               this.rightInX[i + 1], this.rightInY[i + 1], this.rightInZ[i + 1], t1, 0.0F, 255,
               this.rightOutX[i + 1], this.rightOutY[i + 1], this.rightOutZ[i + 1], t1, 1.0F, 255,
               this.rightOutX[i], this.rightOutY[i], this.rightOutZ[i], t0, 1.0F, 255,
               rnx, rny, rnz, rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
            );
            this.warpVerts += 12;
         }

         // C) 保留轮廓本身的自然尖端，只添短促崩裂分叉，避免尖端重叠成悬空黑色帽片。
         float tipLen = halfH * 0.025F;
         float tipBaseW = rimWidth * 0.26F;
         emitNeedleTip(
            this.spineX[segs], this.spineY[segs], this.spineZ[segs], 1.0F, 0.12F * node.spinSign,
            tipLen, tipBaseW, rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
         );
         emitNeedleTip(
            this.spineX[0], this.spineY[0], this.spineZ[0], -1.0F, -0.14F * node.spinSign,
            tipLen, tipBaseW, rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
         );

         int idxA = Math.max(2, (segs * 3) / 10);
         int idxC = Math.max(2, segs / 2);
         // 只保留一条短的次级裂枝，并降低宽度，让轮廓读作断裂矿脉而非规整电路。
         emitFractureBranch(
            this.rightOutX[idxA], this.rightOutY[idxA], this.rightOutZ[idxA],
            1.0F, 0.56F, halfH * 0.21F, rimWidth * 0.20F,
            rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
         );
         if (highDetail && camDist < 36.0F) {
            emitFractureBranch(
               this.leftOutX[idxC], this.leftOutY[idxC], this.leftOutZ[idxC],
               -1.0F, 0.34F, halfH * 0.13F, rimWidth * 0.16F,
               rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
            );
         }

         // D) Part 2：裂口周缘 6 枚纤锋匕首黑曜碎晶 + 6 块倾斜厚切玻璃折射棱面（中近景渲染，闭合期自然隐去）
         if (camDist < 42.0F && crackOpen > 0.10F) {
            this.emitPeripheralShardsAndFacets(
               node, cx, cy, cz, halfH, maxHalfW, local, crackOpen,
               rDevour, gFlash, bpByte, aSolid, rollIdx, openByte, highDetail
            );
         }
      }

      // 2. 临终合缝封刃线 + 闭合后 3.0 秒透明空间愈合残疤（Part 3）
      // 仅在裂口已收拢成极窄狭缝（crackOpen < 0.18）或完全闭合后才无痕接棒，绝不在大张开的深渊中央提前浮出残疤双线！
      float scarOpenGate = 1.0F - FxMath.window(crackOpen, 0.06F, 0.18F);
      float scarVisible = Math.max(residualAlpha, sealGlint) * scarOpenGate;
      if (scarVisible > 0.008F) {
         float scarLen = (local > node.duration)
            ? TerminusCausalityHelper.residualScarLengthScale(local, node.duration)
            : Math.max(0.32F, lenScale);
         float halfH = node.halfHeight * scarLen;
         float ribbonW = (0.056F + 0.038F * sealGlint) * node.visualScale;
         float warpW = (0.18F + 0.08F * sealGlint) * node.visualScale;
         this.emitResidualScarRibbon(
            node, cx, cy, cz, halfH, ribbonW, warpW,
            toByte(devourPulse), toByte(sealGlint), bpByte, toByte(baseAlpha * scarVisible),
            packPartSeed(PART_RESIDUAL, node.seedByte), rollIdx, Math.min(segs, 14)
         );
      }
   }

   /** 提交吞噬瞬间沿裂口脊线劈开的十字空间刃闪与紧致棱镜激波（Part 4）。 */
   void addDevourFlash(
      FxFrame frame,
      TerminusCausalityNode.DevourBurst burst,
      float localAge,
      float blueprintMix,
      float globalAlpha
   ) {
      if (!this.building || localAge < 0.0F || localAge > 9.0F || globalAlpha <= 0.004F) {
         return;
      }
      float k = FxMath.clamp01(localAge / 9.0F);
      float env = FxMath.envelope(k, 0.14F, 0.36F) * globalAlpha;
      if (env <= 0.006F) {
         return;
      }

      float cx = (float)(burst.scarCenter.x - frame.camera.x);
      float cy = (float)(burst.scarCenter.y - frame.camera.y);
      float cz = (float)(burst.scarCenter.z - frame.camera.z);
      if (cx * cx + cy * cy + cz * cz > 160.0F * 160.0F) {
         return;
      }

      this.tmpSpine.set(burst.spine);
      this.tmpFwd.set(burst.faceNormal);
      this.tmpAcross.set(burst.across);
      if (-(cx * this.tmpFwd.x + cy * this.tmpFwd.y + cz * this.tmpFwd.z) < 0.0F) {
         this.tmpFwd.negate();
         this.tmpAcross.negate();
      }

      int rollIdx = TerminusCausalityHelper.encodeRollIndex(this.tmpAcross, this.tmpSpine, this.tmpFwd);
      int uv1 = packPartSeed(PART_DEVOUR_SLASH, burst.seedByte);
      int rDev = toByte(1.0F - k * 0.5F);
      int gFl = toByte(env);
      int bpB = toByte(blueprintMix);
      int aB = toByte(env);

      // 主纵脊空间刃闪（两端削尖如针，紧贴锯齿脊线）
      float halfH = burst.scarHalfH * (1.26F - 0.38F * FxMath.easeInCubic(k));
      float halfW = (0.14F * (1.0F - 0.55F * k) + 0.025F) * burst.visualScale;
      int segs = 12;
      for (int i = 0; i < segs; i++) {
         float u0 = (float)i / segs * 2.0F - 1.0F;
         float u1 = (float)(i + 1) / segs * 2.0F - 1.0F;
         float t0 = (float)Math.pow(Math.max(0.0F, 1.0F - u0 * u0), 0.68);
         float t1 = (float)Math.pow(Math.max(0.0F, 1.0F - u1 * u1), 0.68);
         float j0 = TerminusCausalityHelper.evalRiftJag(u0, burst.seedPhase) * halfH * t0;
         float j1 = TerminusCausalityHelper.evalRiftJag(u1, burst.seedPhase) * halfH * t1;
         float w0 = halfW * (0.20F + 0.80F * t0);
         float w1 = halfW * (0.20F + 0.80F * t1);

         float m0x = cx + this.tmpSpine.x * (u0 * halfH) + this.tmpAcross.x * j0 + this.tmpFwd.x * 0.05F;
         float m0y = cy + this.tmpSpine.y * (u0 * halfH) + this.tmpAcross.y * j0 + this.tmpFwd.y * 0.05F;
         float m0z = cz + this.tmpSpine.z * (u0 * halfH) + this.tmpAcross.z * j0 + this.tmpFwd.z * 0.05F;
         float m1x = cx + this.tmpSpine.x * (u1 * halfH) + this.tmpAcross.x * j1 + this.tmpFwd.x * 0.05F;
         float m1y = cy + this.tmpSpine.y * (u1 * halfH) + this.tmpAcross.y * j1 + this.tmpFwd.y * 0.05F;
         float m1z = cz + this.tmpSpine.z * (u1 * halfH) + this.tmpAcross.z * j1 + this.tmpFwd.z * 0.05F;

         emitQuad(
            this.fxBuf,
            m0x - this.tmpAcross.x * w0, m0y - this.tmpAcross.y * w0, m0z - this.tmpAcross.z * w0, u0, -1.0F, 255,
            m0x + this.tmpAcross.x * w0, m0y + this.tmpAcross.y * w0, m0z + this.tmpAcross.z * w0, u0, 1.0F, 255,
            m1x + this.tmpAcross.x * w1, m1y + this.tmpAcross.y * w1, m1z + this.tmpAcross.z * w1, u1, 1.0F, 255,
            m1x - this.tmpAcross.x * w1, m1y - this.tmpAcross.y * w1, m1z - this.tmpAcross.z * w1, u1, -1.0F, 255,
            this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z, rDev, gFl, bpB, aB, uv1, rollIdx, 200
         );
         this.fxVerts += 6;

         if (localAge <= 5.5F) {
            float ww0 = w0 * 1.9F;
            float ww1 = w1 * 1.9F;
            emitQuad(
               this.warpBuf,
               m0x - this.tmpAcross.x * ww0, m0y - this.tmpAcross.y * ww0, m0z - this.tmpAcross.z * ww0, u0, -1.0F, 255,
               m0x + this.tmpAcross.x * ww0, m0y + this.tmpAcross.y * ww0, m0z + this.tmpAcross.z * ww0, u0, 1.0F, 255,
               m1x + this.tmpAcross.x * ww1, m1y + this.tmpAcross.y * ww1, m1z + this.tmpAcross.z * ww1, u1, 1.0F, 255,
               m1x - this.tmpAcross.x * ww1, m1y - this.tmpAcross.y * ww1, m1z - this.tmpAcross.z * ww1, u1, -1.0F, 255,
               this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z, rDev, gFl, bpB, aB, uv1, rollIdx, 200
            );
            this.warpVerts += 6;
         }
      }

      // 横向短促十字切锋（强化喉心斩断瞬间的剑气冲击感）
      if (localAge <= 4.8F) {
         float ck = FxMath.clamp01(localAge / 4.8F);
         float cEnv = (1.0F - ck) * (1.0F - ck) * globalAlpha;
         float crossLen = (0.48F + 0.56F * FxMath.easeOutCubic(ck)) * burst.visualScale;
         float crossW = 0.065F * (1.0F - 0.55F * ck) * burst.visualScale;
         int caB = toByte(cEnv);
         float ax = cx - this.tmpAcross.x * crossLen + this.tmpFwd.x * 0.06F;
         float ay = cy - this.tmpAcross.y * crossLen + this.tmpFwd.y * 0.06F;
         float az = cz - this.tmpAcross.z * crossLen + this.tmpFwd.z * 0.06F;
         float bx = cx + this.tmpAcross.x * crossLen + this.tmpFwd.x * 0.06F;
         float by = cy + this.tmpAcross.y * crossLen + this.tmpFwd.y * 0.06F;
         float bz = cz + this.tmpAcross.z * crossLen + this.tmpFwd.z * 0.06F;
         emitQuad(
            this.fxBuf,
            ax - this.tmpSpine.x * crossW, ay - this.tmpSpine.y * crossW, az - this.tmpSpine.z * crossW, -1.0F, -1.0F, 255,
            ax + this.tmpSpine.x * crossW, ay + this.tmpSpine.y * crossW, az + this.tmpSpine.z * crossW, -1.0F, 1.0F, 255,
            bx + this.tmpSpine.x * crossW, by + this.tmpSpine.y * crossW, bz + this.tmpSpine.z * crossW, 1.0F, 1.0F, 255,
            bx - this.tmpSpine.x * crossW, by - this.tmpSpine.y * crossW, bz - this.tmpSpine.z * crossW, 1.0F, -1.0F, 255,
            this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z, rDev, caB, bpB, caB, uv1, rollIdx, 200
         );
         this.fxVerts += 6;
      }

      // 吞噬前半拍（0..6.8t）：从裂口深处4D核伸出4根极细（1.5cm）折角冰青晶格牵引丝，锚定目标拖入深渊并绷断消散！
      if (localAge <= 6.8F) {
         float tk = FxMath.clamp01(localAge / 6.8F);
         float tEnv = FxMath.envelope(tk, 0.12F, 0.65F) * globalAlpha;
         if (tEnv > 0.01F) {
            float moveK = FxMath.easeOutCubic(FxMath.window(localAge, 0.0F, 5.2F));
            float tx = (float)(Mth.lerp(moveK, burst.targetCenter.x, burst.scarCenter.x) - frame.camera.x);
            float ty = (float)(Mth.lerp(moveK, burst.targetCenter.y, burst.scarCenter.y) - frame.camera.y);
            float tz = (float)(Mth.lerp(moveK, burst.targetCenter.z, burst.scarCenter.z) - frame.camera.z);
            int uv1Tether = packPartSeed(PART_DEVOUR_TETHER, burst.seedByte);
            int taB = toByte(tEnv);
            // 几何半宽 2.4cm，经片元 exp(-abs(v)*12) 锐化后视觉实宽仅 ~1.5cm 锋利晶丝且绝不次像素断线
            float tw = 0.024F * burst.visualScale * (1.0F - 0.30F * tk);
            for (int t = 0; t < 4; t++) {
               float sSign = (t % 2 == 0) ? 1.0F : -1.0F;
               float vSlot = -0.48F + t * 0.32F;
               // 起点位于裂口内唇前缘 (+0.04*fwd) 避免被 Part 0 共享 D24 门洞自遮挡，折角探出牢牢钳住目标躯干！
               float ax = cx + this.tmpFwd.x * (0.04F * burst.visualScale) + this.tmpSpine.x * (vSlot * burst.scarHalfH * 0.68F) + this.tmpAcross.x * (sSign * 0.24F * burst.visualScale);
               float ay = cy + this.tmpFwd.y * (0.04F * burst.visualScale) + this.tmpSpine.y * (vSlot * burst.scarHalfH * 0.68F) + this.tmpAcross.y * (sSign * 0.24F * burst.visualScale);
               float az = cz + this.tmpFwd.z * (0.04F * burst.visualScale) + this.tmpSpine.z * (vSlot * burst.scarHalfH * 0.68F) + this.tmpAcross.z * (sSign * 0.24F * burst.visualScale);
               float shrink = 1.0F - 0.45F * tk;
               float bx = tx + this.tmpSpine.x * (vSlot * burst.entityHeight * 0.44F * shrink) + this.tmpAcross.x * (sSign * burst.entityWidth * 0.52F * shrink) + this.tmpFwd.x * (0.28F * shrink);
               float by = ty + this.tmpSpine.y * (vSlot * burst.entityHeight * 0.44F * shrink) + this.tmpAcross.y * (sSign * burst.entityWidth * 0.52F * shrink) + this.tmpFwd.y * (0.28F * shrink);
               float bz = tz + this.tmpSpine.z * (vSlot * burst.entityHeight * 0.44F * shrink) + this.tmpAcross.z * (sSign * burst.entityWidth * 0.52F * shrink) + this.tmpFwd.z * (0.28F * shrink);
               // 硬朗空间晶体折角中点（外凸 +0.20*fwd，清晰钩拉目标！）
               float kink = (0.22F + 0.08F * (t % 2)) * burst.visualScale * (1.0F - 0.40F * tk) * sSign;
               float mx = (ax + bx) * 0.5F + this.tmpAcross.x * kink + this.tmpFwd.x * (0.20F * burst.visualScale);
               float my = (ay + by) * 0.5F + this.tmpAcross.y * kink + this.tmpFwd.y * (0.20F * burst.visualScale);
               float mz = (az + bz) * 0.5F + this.tmpAcross.z * kink + this.tmpFwd.z * (0.20F * burst.visualScale);
               this.emitTetherSeg(ax, ay, az, mx, my, mz, 0.0F, 0.52F, tw, rDev, gFl, bpB, taB, uv1Tether, rollIdx);
               this.emitTetherSeg(mx, my, mz, bx, by, bz, 0.52F, 1.0F, tw * 0.85F, rDev, gFl, bpB, taB, uv1Tether, rollIdx);
            }
         }
      }
   }

   private void emitTetherSeg(
      float ax, float ay, float az, float bx, float by, float bz, float u0, float u1, float halfW,
      int rDev, int gFl, int bpB, int aB, int uv1, int rollIdx
   ) {
      float dx = bx - ax, dy = by - ay, dz = bz - az;
      float mx = (ax + bx) * 0.5F, my = (ay + by) * 0.5F, mz = (az + bz) * 0.5F;
      // 面向相机的细丝法向侧展，任何视角均保持 1.5cm 锋利发丝宽度
      float sx = dy * mz - dz * my, sy = dz * mx - dx * mz, sz = dx * my - dy * mx;
      float len = (float)Math.sqrt(sx * sx + sy * sy + sz * sz);
      if (len < 1.0E-5F) {
         sx = this.tmpAcross.x; sy = this.tmpAcross.y; sz = this.tmpAcross.z;
      } else {
         float inv = halfW / len;
         sx *= inv; sy *= inv; sz *= inv;
      }
      emitQuad(this.fxBuf, ax - sx, ay - sy, az - sz, u0, -1.0F, 255, ax + sx, ay + sy, az + sz, u0, 1.0F, 255,
         bx + sx, by + sy, bz + sz, u1, 1.0F, 255, bx - sx, by - sy, bz - sz, u1, -1.0F, 255,
         this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z, rDev, gFl, bpB, aB, uv1, rollIdx, 200);
      this.fxVerts += 6;
   }

   private void emitNeedleTip(
      float sx, float sy, float sz,
      float spineDir, float bendAcross, float length, float baseW,
      int rDevour, int gFlash, int bpByte, int aSolid, int uv1Wall, int rollIdx, int openByte
   ) {
      float mx = sx + (this.tmpSpine.x * spineDir * 0.52F + this.tmpAcross.x * (bendAcross * 0.45F)) * length;
      float my = sy + (this.tmpSpine.y * spineDir * 0.52F + this.tmpAcross.y * (bendAcross * 0.45F)) * length;
      float mz = sz + (this.tmpSpine.z * spineDir * 0.52F + this.tmpAcross.z * (bendAcross * 0.45F)) * length;
      float ex = sx + (this.tmpSpine.x * spineDir + this.tmpAcross.x * bendAcross) * length;
      float ey = sy + (this.tmpSpine.y * spineDir + this.tmpAcross.y * bendAcross) * length;
      float ez = sz + (this.tmpSpine.z * spineDir + this.tmpAcross.z * bendAcross) * length;
      float px = this.tmpAcross.x * baseW;
      float py = this.tmpAcross.y * baseW;
      float pz = this.tmpAcross.z * baseW;
      emitQuad(
         this.solidBuf,
         sx - px, sy - py, sz - pz, 0.0F, 0.0F, 255,
         sx + px, sy + py, sz + pz, 0.0F, 0.85F, 255,
         mx + px * 0.35F, my + py * 0.35F, mz + pz * 0.35F, 0.55F, 0.85F, 240,
         mx - px * 0.35F, my - py * 0.35F, mz - pz * 0.35F, 0.55F, 0.0F, 240,
         this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z, rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
      );
      emitTri(
         this.solidBuf,
         mx - px * 0.35F, my - py * 0.35F, mz - pz * 0.35F, 0.55F, 0.0F, 240,
         mx + px * 0.35F, my + py * 0.35F, mz + pz * 0.35F, 0.55F, 0.85F, 240,
         ex, ey, ez, 1.0F, 0.0F, 255,
         this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z, rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
      );
      this.solidVerts += 9;
   }

   private void emitFractureBranch(
      float sx, float sy, float sz,
      float dirU, float dirV, float length, float baseW,
      int rDevour, int gFlash, int bpByte, int aSolid, int uv1Wall, int rollIdx, int openByte
   ) {
      float mx = sx + (this.tmpAcross.x * dirU * 0.58F + this.tmpSpine.x * dirV * 0.58F) * length;
      float my = sy + (this.tmpAcross.y * dirU * 0.58F + this.tmpSpine.y * dirV * 0.58F) * length;
      float mz = sz + (this.tmpAcross.z * dirU * 0.58F + this.tmpSpine.z * dirV * 0.58F) * length;
      float ex = mx + (this.tmpAcross.x * dirU * 0.65F + this.tmpSpine.x * (dirV * 0.14F)) * length;
      float ey = my + (this.tmpAcross.y * dirU * 0.65F + this.tmpSpine.y * (dirV * 0.14F)) * length;
      float ez = mz + (this.tmpAcross.z * dirU * 0.65F + this.tmpSpine.z * (dirV * 0.14F)) * length;

      float px = (-this.tmpSpine.x * dirU + this.tmpAcross.x * dirV) * baseW;
      float py = (-this.tmpSpine.y * dirU + this.tmpAcross.y * dirV) * baseW;
      float pz = (-this.tmpSpine.z * dirU + this.tmpAcross.z * dirV) * baseW;

      emitQuad(
         this.solidBuf,
         sx - px, sy - py, sz - pz, 0.0F, 0.0F, 220,
         sx + px, sy + py, sz + pz, 0.0F, 0.95F, 220,
         mx + px * 0.42F, my + py * 0.42F, mz + pz * 0.42F, 0.55F, 0.95F, 220,
         mx - px * 0.42F, my - py * 0.42F, mz - pz * 0.42F, 0.55F, 0.0F, 220,
         this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z, rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
      );
      emitTri(
         this.solidBuf,
         mx - px * 0.42F, my - py * 0.42F, mz - pz * 0.42F, 0.55F, 0.0F, 220,
         mx + px * 0.42F, my + py * 0.42F, mz + pz * 0.42F, 0.55F, 0.95F, 220,
         ex, ey, ez, 1.0F, 0.0F, 255,
         this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z, rDevour, gFlash, bpByte, aSolid, uv1Wall, rollIdx, openByte
      );
      this.solidVerts += 9;
   }

   private void emitPeripheralShardsAndFacets(
      TerminusCausalityNode node,
      float cx, float cy, float cz,
      float halfH, float maxHalfW, float local, float crackOpen,
      int rDevour, int gFlash, int bpByte, int aSolid, int rollIdx, int openByte,
      boolean highDetail
   ) {
      int shardCount = highDetail ? TerminusCausalityNode.SHARDS_PER_RIFT : 3;
      int facetCount = highDetail ? TerminusCausalityNode.REFRACT_FACETS_PER_RIFT : 4;

      // 1) 紧贴断壁的 6 枚纤锋匕首黑曜碎晶（极瘦比例 wid=0.15*len，闭合期平滑缩入裂口消失！）
      float shT = FxMath.window(crackOpen, 0.10F, 0.62F);
      float shardEnv = shT * shT * (3.0F - 2.0F * shT);
      for (int i = 0; i < shardCount; i++) {
         float u = node.shardAlong[i];
         float taper = (float)Math.pow(Math.max(0.0F, 1.0F - u * u), 1.05);
         float jag = node.jagSample(u) * halfH * taper;
         float side = node.shardSide[i];
         float breathe = 0.88F + 0.12F * (float)Math.sin(local * 0.14F + i * 1.4F + node.seedPhase);
         float lat = (maxHalfW * taper + node.shardOffset[i] * breathe * shardEnv) * side;
         float dep = node.shardDepth[i] + 0.04F * (float)Math.cos(local * 0.12F + i * 2.1F);

         float px = cx + this.tmpSpine.x * (u * halfH) + this.tmpAcross.x * (jag + lat) + this.tmpFwd.x * dep;
         float py = cy + this.tmpSpine.y * (u * halfH) + this.tmpAcross.y * (jag + lat) + this.tmpFwd.y * dep;
         float pz = cz + this.tmpSpine.z * (u * halfH) + this.tmpAcross.z * (jag + lat) + this.tmpFwd.z * dep;

         float len = node.shardLen[i] * shardEnv * (0.65F + 0.35F * Math.min(crackOpen, 1.15F));
         if (len < 0.015F) {
            continue;
         }
         float wid = len * 0.15F;
         float thk = len * 0.11F;
         float ang = node.shardPitch[i] + local * node.shardSpeed[i];
         float ca = (float)Math.cos(ang);
         float sa = (float)Math.sin(ang);

         // 局部长轴与横向（内边始终朝向裂口，确保 shader 的 innerEdge 仅点亮迎光内锋！）
         float axX = this.tmpSpine.x * ca + this.tmpAcross.x * (sa * side);
         float axY = this.tmpSpine.y * ca + this.tmpAcross.y * (sa * side);
         float axZ = this.tmpSpine.z * ca + this.tmpAcross.z * (sa * side);
         float inX = -this.tmpAcross.x * side * ca + this.tmpSpine.x * sa;
         float inY = -this.tmpAcross.y * side * ca + this.tmpSpine.y * sa;
         float inZ = -this.tmpAcross.z * side * ca + this.tmpSpine.z * sa;

         int uv1 = packPartSeed(PART_SHARD, (node.seedByte + i * 37) & 255);
         // 立体四面双尖菱晶（前后双脊具真实厚晶反光）
         float tipTopX = px + axX * len, tipTopY = py + axY * len, tipTopZ = pz + axZ * len;
         float tipBotX = px - axX * len * 0.72F, tipBotY = py - axY * len * 0.72F, tipBotZ = pz - axZ * len * 0.72F;
         float inPtX = px + inX * wid, inPtY = py + inY * wid, inPtZ = pz + inZ * wid;
         float outPtX = px - inX * wid * 0.78F, outPtY = py - inY * wid * 0.78F, outPtZ = pz - inZ * wid * 0.78F;
         float ridgeX = px + this.tmpFwd.x * thk, ridgeY = py + this.tmpFwd.y * thk, ridgeZ = pz + this.tmpFwd.z * thk;

         emitTri(this.solidBuf, tipTopX, tipTopY, tipTopZ, 0.0F, 0.5F, 255, inPtX, inPtY, inPtZ, 0.0F, 0.0F, 255, ridgeX, ridgeY, ridgeZ, 0.55F, 0.5F, 180,
            this.tmpFwd.x * 0.85F + inX * 0.52F, this.tmpFwd.y * 0.85F + inY * 0.52F, this.tmpFwd.z * 0.85F + inZ * 0.52F,
            rDevour, gFlash, bpByte, aSolid, uv1, rollIdx, openByte);
         emitTri(this.solidBuf, tipTopX, tipTopY, tipTopZ, 0.0F, 0.5F, 255, ridgeX, ridgeY, ridgeZ, 0.55F, 0.5F, 180, outPtX, outPtY, outPtZ, 1.0F, 1.0F, 80,
            this.tmpFwd.x * 0.80F - inX * 0.60F, this.tmpFwd.y * 0.80F - inY * 0.60F, this.tmpFwd.z * 0.80F - inZ * 0.60F,
            rDevour, gFlash, bpByte, aSolid, uv1, rollIdx, openByte);
         emitTri(this.solidBuf, tipBotX, tipBotY, tipBotZ, 0.0F, 0.5F, 255, ridgeX, ridgeY, ridgeZ, 0.55F, 0.5F, 180, inPtX, inPtY, inPtZ, 0.0F, 0.0F, 255,
            this.tmpFwd.x * 0.85F + inX * 0.52F, this.tmpFwd.y * 0.85F + inY * 0.52F, this.tmpFwd.z * 0.85F + inZ * 0.52F,
            rDevour, gFlash, bpByte, aSolid, uv1, rollIdx, openByte);
         emitTri(this.solidBuf, tipBotX, tipBotY, tipBotZ, 0.0F, 0.5F, 255, outPtX, outPtY, outPtZ, 1.0F, 1.0F, 80, ridgeX, ridgeY, ridgeZ, 0.55F, 0.5F, 180,
            this.tmpFwd.x * 0.80F - inX * 0.60F, this.tmpFwd.y * 0.80F - inY * 0.60F, this.tmpFwd.z * 0.80F - inZ * 0.60F,
            rDevour, gFlash, bpByte, aSolid, uv1, rollIdx, openByte);
         this.solidVerts += 12;
      }

      // 2) 紧贴断壁的 6 块倾斜水晶玻璃折射棱面（仅提交至 warpBuf，产生干净锐利的水晶玻璃边缘错位！）
      for (int i = 0; i < facetCount; i++) {
         float u = node.facetAlong[i];
         float taper = (float)Math.pow(Math.max(0.0F, 1.0F - u * u), 1.05);
         float jag = node.jagSample(u) * halfH * taper;
         float side = node.facetSide[i];
         float fw = node.facetWidth[i] * shardEnv * (0.65F + 0.35F * Math.min(crackOpen, 1.15F));
         float fh = node.facetHeight[i] * (0.45F + 0.55F * taper);
         float anchorLat = (maxHalfW * taper + 0.03F) * side;

         float bx = cx + this.tmpSpine.x * (u * halfH) + this.tmpAcross.x * (jag + anchorLat);
         float by = cy + this.tmpSpine.y * (u * halfH) + this.tmpAcross.y * (jag + anchorLat);
         float bz = cz + this.tmpSpine.z * (u * halfH) + this.tmpAcross.z * (jag + anchorLat);

         float outX = this.tmpAcross.x * side * fw + this.tmpFwd.x * (fw * 0.35F);
         float outY = this.tmpAcross.y * side * fw + this.tmpFwd.y * (fw * 0.35F);
         float outZ = this.tmpAcross.z * side * fw + this.tmpFwd.z * (fw * 0.35F);
         float upX = this.tmpSpine.x * fh;
         float upY = this.tmpSpine.y * fh;
         float upZ = this.tmpSpine.z * fh;

         int fRoll = (rollIdx + Math.round(node.facetTilt[i] * 2600.0F)) & 16383;
         int uv1 = packPartSeed(PART_SHARD, (node.seedByte + i * 53) & 255);
         emitQuad(
            this.warpBuf,
            bx - upX * 0.45F, by - upY * 0.45F, bz - upZ * 0.45F, 0.0F, 0.0F, 255,
            bx + outX - upX * 0.30F, by + outY - upY * 0.30F, bz + outZ - upZ * 0.30F, 1.0F, 0.15F, 180,
            bx + outX + upX * 0.36F, by + outY + upY * 0.36F, bz + outZ + upZ * 0.36F, 1.0F, 0.85F, 180,
            bx + upX * 0.48F, by + upY * 0.48F, bz + upZ * 0.48F, 0.0F, 1.0F, 255,
            this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z, rDevour, gFlash, bpByte, aSolid, uv1, fRoll, openByte
         );
         this.warpVerts += 6;
      }
   }

   private void emitResidualScarRibbon(
      TerminusCausalityNode node,
      float cx, float cy, float cz,
      float halfH, float ribbonW, float warpW,
      int rDevour, int gFlash, int bpByte, int aByte, int uv1, int rollIdx, int segs
   ) {
      for (int i = 0; i < segs; i++) {
         float u0 = (float)i / segs * 2.0F - 1.0F;
         float u1 = (float)(i + 1) / segs * 2.0F - 1.0F;
         float t0 = (float)Math.pow(Math.max(0.0F, 1.0F - u0 * u0), 0.70);
         float t1 = (float)Math.pow(Math.max(0.0F, 1.0F - u1 * u1), 0.70);
         float j0 = node.jagSample(u0) * halfH * t0;
         float j1 = node.jagSample(u1) * halfH * t1;

         float m0x = cx + this.tmpSpine.x * (u0 * halfH) + this.tmpAcross.x * j0;
         float m0y = cy + this.tmpSpine.y * (u0 * halfH) + this.tmpAcross.y * j0;
         float m0z = cz + this.tmpSpine.z * (u0 * halfH) + this.tmpAcross.z * j0;
         float m1x = cx + this.tmpSpine.x * (u1 * halfH) + this.tmpAcross.x * j1;
         float m1y = cy + this.tmpSpine.y * (u1 * halfH) + this.tmpAcross.y * j1;
         float m1z = cz + this.tmpSpine.z * (u1 * halfH) + this.tmpAcross.z * j1;

         float rw0 = ribbonW * (0.25F + 0.75F * t0);
         float rw1 = ribbonW * (0.25F + 0.75F * t1);
         emitQuad(
            this.fxBuf,
            m0x - this.tmpAcross.x * rw0, m0y - this.tmpAcross.y * rw0, m0z - this.tmpAcross.z * rw0, u0, -1.0F, 255,
            m0x + this.tmpAcross.x * rw0, m0y + this.tmpAcross.y * rw0, m0z + this.tmpAcross.z * rw0, u0, 1.0F, 255,
            m1x + this.tmpAcross.x * rw1, m1y + this.tmpAcross.y * rw1, m1z + this.tmpAcross.z * rw1, u1, 1.0F, 255,
            m1x - this.tmpAcross.x * rw1, m1y - this.tmpAcross.y * rw1, m1z - this.tmpAcross.z * rw1, u1, -1.0F, 255,
            this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z, rDevour, gFlash, bpByte, aByte, uv1, rollIdx, 40
         );
         this.fxVerts += 6;

         float ww0 = warpW * (0.30F + 0.70F * t0);
         float ww1 = warpW * (0.30F + 0.70F * t1);
         emitQuad(
            this.warpBuf,
            m0x - this.tmpAcross.x * ww0, m0y - this.tmpAcross.y * ww0, m0z - this.tmpAcross.z * ww0, u0, -1.0F, 255,
            m0x + this.tmpAcross.x * ww0, m0y + this.tmpAcross.y * ww0, m0z + this.tmpAcross.z * ww0, u0, 1.0F, 255,
            m1x + this.tmpAcross.x * ww1, m1y + this.tmpAcross.y * ww1, m1z + this.tmpAcross.z * ww1, u1, 1.0F, 255,
            m1x - this.tmpAcross.x * ww1, m1y - this.tmpAcross.y * ww1, m1z - this.tmpAcross.z * ww1, u1, -1.0F, 255,
            this.tmpFwd.x, this.tmpFwd.y, this.tmpFwd.z, rDevour, gFlash, bpByte, aByte, uv1, rollIdx, 40
         );
         this.warpVerts += 6;
      }
   }

   private static int packPartSeed(int partId, int seedByte) {
      return (partId & 15) | ((seedByte & 255) << 4);
   }

   private static int toByte(float v) {
      return Mth.clamp(Math.round(v * 255.0F), 0, 255);
   }

   private static void emitQuad(
      BufferBuilder buf, float x0, float y0, float z0, float u0, float v0, int w0,
      float x1, float y1, float z1, float u1, float v1, int w1, float x2, float y2, float z2, float u2, float v2, int w2,
      float x3, float y3, float z3, float u3, float v3, int w3, float nx, float ny, float nz,
      int r, int g, int b, int a, int uv1PartSeed, int rollIdx, int openByte
   ) {
      emitTri(buf, x0, y0, z0, u0, v0, w0, x1, y1, z1, u1, v1, w1, x2, y2, z2, u2, v2, w2, nx, ny, nz, r, g, b, a, uv1PartSeed, rollIdx, openByte);
      emitTri(buf, x0, y0, z0, u0, v0, w0, x2, y2, z2, u2, v2, w2, x3, y3, z3, u3, v3, w3, nx, ny, nz, r, g, b, a, uv1PartSeed, rollIdx, openByte);
   }

   /** 以每个真实三角面的几何法线着色，让断壁呈现断裂矿物切面，而非整片同法线的光滑外壳。 */
   private static void emitFacetedQuad(
      BufferBuilder buf, float x0, float y0, float z0, float u0, float v0, int w0,
      float x1, float y1, float z1, float u1, float v1, int w1, float x2, float y2, float z2, float u2, float v2, int w2,
      float x3, float y3, float z3, float u3, float v3, int w3, float pnx, float pny, float pnz,
      int r, int g, int b, int a, int uv1PartSeed, int rollIdx, int openByte
   ) {
      emitFacetedTri(buf, x0, y0, z0, u0, v0, w0, x1, y1, z1, u1, v1, w1, x2, y2, z2, u2, v2, w2, pnx, pny, pnz, r, g, b, a, uv1PartSeed, rollIdx, openByte);
      emitFacetedTri(buf, x0, y0, z0, u0, v0, w0, x2, y2, z2, u2, v2, w2, x3, y3, z3, u3, v3, w3, pnx, pny, pnz, r, g, b, a, uv1PartSeed, rollIdx, openByte);
   }

   private static void emitFacetedTri(
      BufferBuilder buf, float x0, float y0, float z0, float u0, float v0, int w0,
      float x1, float y1, float z1, float u1, float v1, int w1, float x2, float y2, float z2, float u2, float v2, int w2,
      float pnx, float pny, float pnz, int r, int g, int b, int a, int uv1PartSeed, int rollIdx, int openByte
   ) {
      float e1x = x1 - x0, e1y = y1 - y0, e1z = z1 - z0, e2x = x2 - x0, e2y = y2 - y0, e2z = z2 - z0;
      float nx = e1y * e2z - e1z * e2y, ny = e1z * e2x - e1x * e2z, nz = e1x * e2y - e1y * e2x;
      float len2 = nx * nx + ny * ny + nz * nz;
      if (len2 < 1.0E-10F) {
         nx = pnx; ny = pny; nz = pnz;
      } else {
         float invLen = 1.0F / (float)Math.sqrt(len2);
         nx *= invLen; ny *= invLen; nz *= invLen;
         if (nx * pnx + ny * pny + nz * pnz < 0.0F) { nx = -nx; ny = -ny; nz = -nz; }
      }
      emitTri(buf, x0, y0, z0, u0, v0, w0, x1, y1, z1, u1, v1, w1, x2, y2, z2, u2, v2, w2, nx, ny, nz, r, g, b, a, uv1PartSeed, rollIdx, openByte);
   }

   private static void emitTri(
      BufferBuilder buf, float x0, float y0, float z0, float u0, float v0, int w0,
      float x1, float y1, float z1, float u1, float v1, int w1, float x2, float y2, float z2, float u2, float v2, int w2,
      float nx, float ny, float nz, int r, int g, int b, int a, int uv1PartSeed, int rollIdx, int openByte
   ) {
      float nLen = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
      if (nLen > 1.0E-5F) { nx /= nLen; ny /= nLen; nz /= nLen; } else { nx = 0.0F; ny = 0.0F; nz = 1.0F; }
      buf.addVertex(x0, y0, z0).setColor(r, g, b, a).setUv(u0, v0).setUv1(uv1PartSeed, rollIdx).setUv2(openByte, w0).setNormal(nx, ny, nz);
      buf.addVertex(x1, y1, z1).setColor(r, g, b, a).setUv(u1, v1).setUv1(uv1PartSeed, rollIdx).setUv2(openByte, w1).setNormal(nx, ny, nz);
      buf.addVertex(x2, y2, z2).setColor(r, g, b, a).setUv(u2, v2).setUv1(uv1PartSeed, rollIdx).setUv2(openByte, w2).setNormal(nx, ny, nz);
   }

   public boolean uploadFrame() {
      if (!this.building) return false;
      this.building = false;
      this.solidVbo = uploadOne(this.solidBuf, this.solidVbo);
      this.fxVbo = uploadOne(this.fxBuf, this.fxVbo);
      this.warpVbo = uploadOne(this.warpBuf, this.warpVbo);
      this.solidBuf = null;
      this.fxBuf = null;
      this.warpBuf = null;
      return this.solidVerts > 0 || this.fxVerts > 0 || this.warpVerts > 0;
   }

   @Nullable
   private static VertexBuffer uploadOne(@Nullable BufferBuilder buf, @Nullable VertexBuffer vbo) {
      if (buf == null) return vbo;
      MeshData rendered = buf.build();
      if (rendered == null) return vbo;
      if (vbo == null) vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      vbo.bind();
      vbo.upload(rendered);
      VertexBuffer.unbind();
      return vbo;
   }

   public boolean hasWarpGeometry() { return this.warpVerts > 0 && this.warpVbo != null; }

   private static void bindCommonUniforms(ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx) {
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      shader.safeGetUniform("CamPos").set((float)frame.camera.x, (float)frame.camera.y, (float)frame.camera.z);
      shader.setSampler("Sampler0", ctx.depthTex());
   }

   public boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.causalityRiftBody;
      if (shader == null || (this.solidVerts <= 0 && this.fxVerts <= 0)) return false;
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

      bindCommonUniforms(shader, frame, ctx);
      CinemaTextures.INSTANCE.startBackgroundPreload();
      int nebulaTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.TERMINUS_CAUSALITY_NEBULA, 0);
      boolean hasNebula = nebulaTex > 0;
      shader.safeGetUniform("CaptureMeta").set(
         ctx.worldCaptureReady() ? 1.0F : 0.0F,
         ctx.worldCaptureFaceSize(),
         ctx.noise3dTex() > 0 ? 1.0F : 0.0F,
         hasNebula ? 1.0F : 0.0F
      );
      shader.setSampler("Sampler1", ctx.sceneColorTex());
      shader.setSampler("Sampler2", ctx.worldCaptureReady() ? ctx.worldCaptureTex() : ctx.blueNoiseTex());
      shader.setSampler("Sampler3", hasNebula ? nebulaTex : ctx.blueNoiseTex());

      boolean drew = false;
      if (this.solidVerts > 0 && this.solidVbo != null) { drawVbo(shader, this.solidVbo, ctx); drew = true; }
      if (this.fxVerts > 0 && this.fxVbo != null) { RenderSystem.depthMask(false); drawVbo(shader, this.fxVbo, ctx); drew = true; }
      RenderSystem.depthMask(false);
      RenderSystem.disableDepthTest();
      return drew;
   }

   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.causalityRiftHdr;
      if (shader == null || (this.solidVerts <= 0 && this.fxVerts <= 0)) return false;
      if (ctx.hasGeoDepth()) { RenderSystem.enableDepthTest(); RenderSystem.depthFunc(GL11.GL_LEQUAL); } else { RenderSystem.disableDepthTest(); }
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

      bindCommonUniforms(shader, frame, ctx);
      shader.safeGetUniform("CaptureMeta").set(ctx.noise3dTex() > 0 ? 1.0F : 0.0F, 0.0F, 0.0F, 0.0F);

      boolean drew = false;
      if (this.solidVerts > 0 && this.solidVbo != null) { drawVbo(shader, this.solidVbo, ctx); drew = true; }
      if (this.fxVerts > 0 && this.fxVbo != null) { drawVbo(shader, this.fxVbo, ctx); drew = true; }
      RenderSystem.disableDepthTest();
      return drew;
   }

   public boolean drawWarp(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.causalityRiftWarp;
      if (shader == null || this.warpVerts <= 0 || this.warpVbo == null) return false;
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

      bindCommonUniforms(shader, frame, ctx);
      shader.safeGetUniform("CaptureMeta").set(ctx.noise3dTex() > 0 ? 1.0F : 0.0F, 0.0F, 0.0F, 0.0F);
      drawVbo(shader, this.warpVbo, ctx);
      return true;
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
      if (this.solidVbo != null) { this.solidVbo.close(); this.solidVbo = null; }
      if (this.fxVbo != null) { this.fxVbo.close(); this.fxVbo = null; }
      if (this.warpVbo != null) { this.warpVbo.close(); this.warpVbo = null; }
      if (this.solidMem != null) { this.solidMem.close(); this.solidMem = null; }
      if (this.fxMem != null) { this.fxMem.close(); this.fxMem = null; }
      if (this.warpMem != null) { this.warpMem.close(); this.warpMem = null; }
   }
}
