package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * D1 活体骨架脊椎构建器：基于双反射平行传输（RMF）求解无扭转标架，生成流线肌肉平滑主龙躯、
 * 背部立体覆瓦黑曜脊盾、雕塑东方龙首、双段倒掠背棘、五刃尾鳍及外廓深渊暗焰薄裙。
 * <p>
 * 支持 8~128 节连续脊椎，并暴露龙瞳、龙息口核、双龙须梢与尾尖的实时相机相对锚点供大气粒子与热浪模块复用。
 */
@OnlyIn(Dist.CLIENT)
public final class DraconicSpineBuilder {
   public static final int MIN_SEGMENTS = 8;
   public static final int MAX_SEGMENTS = 128;
   public static final int DEFAULT_SIDES = 10;
   public static final int MAX_SIDES = 12;

   public static final int PART_SCALE_BODY = 0;
   public static final int PART_DORSAL_SPINE = 1;
   public static final int PART_TAIL_FIN = 2;
   public static final int PART_HORN_SPIKE = 3;
   public static final int PART_EYE_WHISKER = 4;
   public static final int PART_AURA_FLAME = 5;
   public static final int PART_HEAD_ARMOR = 6;
   // 编号 7 由 V4 颅骨的静态顶点使用。
   static final int PART_SIDE_FIN = 8;
   static final int PART_BELLY_PLATE = 9;

   private static final ResourceLocation FALLBACK_TEX = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");

   // 10 边形流线肌肉龙躯截面轮廓（0=背脊锐棱，左右圆润外展，5=收平腹甲，避免机械棱管感）
   private static final float[] STREAM_X = new float[]{
      0.00F, 0.56F, 0.96F, 0.92F, 0.54F,
      0.00F, -0.54F, -0.92F, -0.96F, -0.56F
   };
   private static final float[] STREAM_Y = new float[]{
      1.18F, 0.88F, 0.30F, -0.36F, -0.78F,
      -0.88F, -0.78F, -0.36F, 0.30F, 0.88F
   };
   private static final float[] STREAM_NX = new float[]{
      0.00F, 0.58F, 0.96F, 0.92F, 0.54F,
      0.00F, -0.54F, -0.92F, -0.96F, -0.58F
   };
   private static final float[] STREAM_NY = new float[]{
      1.00F, 0.81F, 0.28F, -0.39F, -0.84F,
      -1.00F, -0.84F, -0.39F, 0.28F, 0.81F
   };

   @FunctionalInterface
   public interface RadiusProfile {
      /** 返回沿脊进度 {@code u in [0, 1]} 处的龙躯横截面基础半径（米）。 */
      float radiusAt(float u);
   }

   /** 龙首与尾端实时相机相对坐标锚点缓存（每帧原地覆盖，减少对象分配）。 */
   public static final class HeadAnchors {
      boolean valid;
      final Vector3f headCenterRel = new Vector3f();
      final Vector3f leftEyeRel = new Vector3f();
      final Vector3f rightEyeRel = new Vector3f();
      final Vector3f mouthCoreRel = new Vector3f();
      final Vector3f leftHornTipRel = new Vector3f();
      final Vector3f rightHornTipRel = new Vector3f();
      final Vector3f leftWhiskerTipRel = new Vector3f();
      final Vector3f rightWhiskerTipRel = new Vector3f();
      final Vector3f tailTipRel = new Vector3f();
      final Vector3f[] clawRel = new Vector3f[]{new Vector3f(), new Vector3f(), new Vector3f(), new Vector3f()};
      int clawCount;
   }

   /** 扫掠龙躯外观与几何参数。 */
   public record SpineStyle(
      int sides,
      float dorsalRidgeScale,
      boolean emitDragonHead,
      boolean emitDorsalSpines,
      float dorsalSpineScale,
      boolean emitTailFin,
      float tailFinLength,
      boolean emitAuraFlame,
      float formState01,
      float energy01,
      float goldMask01,
      float alpha,
      int seedByte,
      int pulseByte,
      int rimAccentByte
   ) {
      public static SpineStyle defaultDragon(float formState01, float alpha, int seedByte) {
         return defaultDragon(formState01, alpha, seedByte, false);
      }

      public static SpineStyle defaultDragon(float formState01, float alpha, int seedByte, boolean surge) {
         return new SpineStyle(
            DEFAULT_SIDES,
            1.14F,
            true,
            true,
            1.0F,
            true,
            0.78F,
            true,
            formState01,
            surge ? 1.0F : 0.84F,
            formState01 >= 0.35F ? 0.88F : 0.0F,
            alpha,
            seedByte,
            surge ? 235 : 88,
            168
         );
      }
   }

   /** 标准东方魔龙截面半径曲线：颈根厚实承托龙颅、胸腹肌肉饱满、后段平缓收锋。 */
   public static float standardDragonRadius(float u, float baseRadius) {
      float t = Mth.clamp(u, 0.0F, 1.0F);
      float headTaper = Mth.clamp(t / 0.11F, 0.0F, 1.0F);
      float neckCurve = 0.85F + 0.15F * (headTaper * headTaper * (3.0F - 2.0F * headTaper));
      float belly = 1.0F + 0.22F * Mth.sin(Mth.clamp((t - 0.05F) / 0.52F, 0.0F, 1.0F) * (float)Math.PI);
      float tailFade = (float)Math.pow(Math.max(0.032F, 1.0F - t * 0.88F), 0.66);
      return Math.max(0.024F, baseRadius * neckCurve * belly * tailFade);
   }

   private final DraconicSpineHeadAndTail headAndTail = new DraconicSpineHeadAndTail();
   private final DraconicOrbitArmor orbitArmor = new DraconicOrbitArmor();
   private final DraconicClawBuilder clawBuilder = new DraconicClawBuilder();
   private final HeadAnchors headAnchors = new HeadAnchors();
   private final Matrix4f headSkullMat = new Matrix4f();
   private final Matrix4f headJawMat = new Matrix4f();
   private boolean sculptedHeadActive;
   @Nullable private SpineStyle sculptedHeadStyle;

   private final Vector3f[] rawPoints = new Vector3f[MAX_SEGMENTS];
   private final Vector3f[] rawTangents = new Vector3f[MAX_SEGMENTS];
   private final Vector3f[] tangents = new Vector3f[MAX_SEGMENTS];
   private final Vector3f[] normals = new Vector3f[MAX_SEGMENTS];
   private final Vector3f[] binormals = new Vector3f[MAX_SEGMENTS];
   private final float[] uCoords = new float[MAX_SEGMENTS];

   private final Vector3f[] ringPrev = new Vector3f[MAX_SIDES + 1];
   private final Vector3f[] ringCurr = new Vector3f[MAX_SIDES + 1];
   private final Vector3f[] normPrev = new Vector3f[MAX_SIDES + 1];
   private final Vector3f[] normCurr = new Vector3f[MAX_SIDES + 1];

   private final Vector3f tmpV1 = new Vector3f();
   private final Vector3f tmpV2 = new Vector3f();
   private final Vector3f tmpRL = new Vector3f();
   private final Vector3f tmpTL = new Vector3f();
   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();
   private final Vector3f tmpC = new Vector3f();
   private final Vector3f tmpD = new Vector3f();
   private final Vector3f tmpN = new Vector3f();

   private int frameCount;

   public DraconicSpineBuilder() {
      for (int i = 0; i < MAX_SEGMENTS; i++) {
         this.rawPoints[i] = new Vector3f();
         this.rawTangents[i] = new Vector3f();
         this.tangents[i] = new Vector3f();
         this.normals[i] = new Vector3f();
         this.binormals[i] = new Vector3f();
      }
      for (int i = 0; i <= MAX_SIDES; i++) {
         this.ringPrev[i] = new Vector3f();
         this.ringCurr[i] = new Vector3f();
         this.normPrev[i] = new Vector3f();
         this.normCurr[i] = new Vector3f();
      }
   }

   public int frameCount() {
      return this.frameCount;
   }

   public float uCoordAt(int index) {
      return this.uCoords[index];
   }

   public Vector3f pointAt(int index) {
      return this.rawPoints[index];
   }

   public Vector3f tangentAt(int index) {
      return this.tangents[index];
   }

   public Vector3f normalAt(int index) {
      return this.normals[index];
   }

   public Vector3f binormalAt(int index) {
      return this.binormals[index];
   }

   public boolean hasHeadAnchors() {
      return this.headAnchors.valid;
   }

   public Vector3f headCenterRel() {
      return this.headAnchors.headCenterRel;
   }

   public Vector3f leftEyeRel() {
      return this.headAnchors.leftEyeRel;
   }

   public Vector3f rightEyeRel() {
      return this.headAnchors.rightEyeRel;
   }

   public Vector3f mouthCoreRel() {
      return this.headAnchors.mouthCoreRel;
   }

   public Vector3f leftHornTipRel() {
      return this.headAnchors.leftHornTipRel;
   }

   public Vector3f rightHornTipRel() {
      return this.headAnchors.rightHornTipRel;
   }

   public Vector3f leftWhiskerTipRel() {
      return this.headAnchors.leftWhiskerTipRel;
   }

   public Vector3f rightWhiskerTipRel() {
      return this.headAnchors.rightWhiskerTipRel;
   }

   public Vector3f tailTipRel() {
      return this.headAnchors.tailTipRel;
   }

   public int clawCount() {
      return this.headAnchors.clawCount;
   }

   public Vector3f clawRel(int index) {
      return this.headAnchors.clawRel[Mth.clamp(index, 0, 3)];
   }

   public boolean hasSculptedHead() {
      return this.sculptedHeadActive && this.sculptedHeadStyle != null;
   }

   public Matrix4f headSkullMat() {
      return this.headSkullMat;
   }

   public Matrix4f headJawMat() {
      return this.headJawMat;
   }

   @Nullable
   public SpineStyle sculptedHeadStyle() {
      return this.sculptedHeadStyle;
   }

   public boolean renderSculptedHeadBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (!this.sculptedHeadActive || this.sculptedHeadStyle == null) {
         return false;
      }
      return NightfallDragonHeadMesh.INSTANCE.renderBody(this.headSkullMat, this.headJawMat, this.sculptedHeadStyle, frame, ctx);
   }

   public boolean renderSculptedHeadHdr(float hdrGain, FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (!this.sculptedHeadActive || this.sculptedHeadStyle == null) {
         return false;
      }
      return NightfallDragonHeadMesh.INSTANCE.renderHdr(this.headSkullMat, this.headJawMat, this.sculptedHeadStyle, hdrGain, frame, ctx);
   }

   /**
    * 从世界坐标点列计算双反射平行传输（RMF）脊椎正交标架。
    * 索引 0 为龙头前端，索引 {@code count - 1} 为龙尾后端；{@code tangents[i]} 指向龙尾方向。
    */
   public boolean computeFrames(
      Vec3[] worldPoints,
      int count,
      Vec3 cameraPos,
      Vector3f initialUpHint,
      @Nullable float[] rollOffsetsRad
   ) {
      this.headAnchors.valid = false;
      int n = Math.min(count, MAX_SEGMENTS);
      if (worldPoints == null || n < 2) {
         this.frameCount = 0;
         return false;
      }

      float totalLen = 0.0F;
      for (int i = 0; i < n; i++) {
         Vec3 wp = worldPoints[i];
         this.rawPoints[i].set(
            (float)(wp.x - cameraPos.x),
            (float)(wp.y - cameraPos.y),
            (float)(wp.z - cameraPos.z)
         );
         if (i == 0) {
            this.uCoords[0] = 0.0F;
         } else {
            totalLen += this.rawPoints[i].distance(this.rawPoints[i - 1]);
            this.uCoords[i] = totalLen;
         }
      }
      return solveRmfFrames(n, totalLen, initialUpHint, rollOffsetsRad);
   }

   /**
    * 直接基于相机相对 {@link Vector3f} 点列求解 RMF 脊椎正交标架，避免逐帧构造临时 {@link Vec3}。
    */
   public boolean computeFramesRelative(
      Vector3f[] camRelPoints,
      int count,
      Vector3f initialUpHint,
      @Nullable float[] rollOffsetsRad
   ) {
      this.headAnchors.valid = false;
      int n = Math.min(count, MAX_SEGMENTS);
      if (camRelPoints == null || n < 2) {
         this.frameCount = 0;
         return false;
      }
      float totalLen = 0.0F;
      for (int i = 0; i < n; i++) {
         this.rawPoints[i].set(camRelPoints[i]);
         if (i == 0) {
            this.uCoords[0] = 0.0F;
         } else {
            totalLen += this.rawPoints[i].distance(this.rawPoints[i - 1]);
            this.uCoords[i] = totalLen;
         }
      }
      return solveRmfFrames(n, totalLen, initialUpHint, rollOffsetsRad);
   }

   private boolean solveRmfFrames(
      int n, float totalLen, Vector3f initialUpHint, @Nullable float[] rollOffsetsRad
   ) {
      if (totalLen < 1.0E-4F) {
         this.frameCount = 0;
         return false;
      }
      float invTotal = 1.0F / totalLen;
      for (int i = 0; i < n; i++) {
         this.uCoords[i] *= invTotal;
      }

      // 1. 中心差分计算原始切线（龙头 -> 龙尾）
      for (int i = 0; i < n; i++) {
         if (i == 0) {
            this.rawTangents[i].set(this.rawPoints[1]).sub(this.rawPoints[0]);
         } else if (i == n - 1) {
            this.rawTangents[i].set(this.rawPoints[n - 1]).sub(this.rawPoints[n - 2]);
         } else {
            this.rawTangents[i].set(this.rawPoints[i + 1]).sub(this.rawPoints[i - 1]);
         }
         safeNormalize(this.rawTangents[i], 0.0F, 0.0F, 1.0F);
      }

      // 2. 邻域 3 点切线平滑（0.25 / 0.50 / 0.25）
      this.tangents[0].set(this.rawTangents[0]);
      this.tangents[n - 1].set(this.rawTangents[n - 1]);
      for (int i = 1; i < n - 1; i++) {
         this.tangents[i]
            .set(this.rawTangents[i]).mul(0.50F)
            .fma(0.25F, this.rawTangents[i - 1])
            .fma(0.25F, this.rawTangents[i + 1]);
         safeNormalize(this.tangents[i], this.rawTangents[i].x, this.rawTangents[i].y, this.rawTangents[i].z);
      }

      // 3. 构造第 0 节初始右手正交标架
      Vector3f t0 = this.tangents[0];
      Vector3f n0 = this.normals[0];
      Vector3f b0 = this.binormals[0];
      n0.set(initialUpHint);
      if (n0.lengthSquared() < 1.0E-6F || Math.abs(n0.dot(t0)) > 0.96F * n0.length()) {
         if (Math.abs(t0.y) < 0.92F) {
            n0.set(0.0F, 1.0F, 0.0F);
         } else {
            n0.set(1.0F, 0.0F, 0.0F);
         }
      }
      b0.set(t0).cross(n0);
      safeNormalize(b0, 1.0F, 0.0F, 0.0F);
      n0.set(b0).cross(t0);
      safeNormalize(n0, 0.0F, 1.0F, 0.0F);

      // 4. Double Reflection Method 平行传输递推
      for (int i = 0; i < n - 1; i++) {
         this.tmpV1.set(this.rawPoints[i + 1]).sub(this.rawPoints[i]);
         float c1 = this.tmpV1.lengthSquared();
         if (c1 < 1.0E-8F) {
            this.normals[i + 1].set(this.normals[i]);
            this.binormals[i + 1].set(this.binormals[i]);
            continue;
         }
         float invC1 = 2.0F / c1;
         float dotN = this.tmpV1.dot(this.normals[i]);
         float dotT = this.tmpV1.dot(this.tangents[i]);
         this.tmpRL.set(this.normals[i]).fma(-invC1 * dotN, this.tmpV1);
         this.tmpTL.set(this.tangents[i]).fma(-invC1 * dotT, this.tmpV1);

         this.tmpV2.set(this.tangents[i + 1]).sub(this.tmpTL);
         float c2 = this.tmpV2.lengthSquared();
         if (c2 > 1.0E-8F) {
            float invC2 = 2.0F / c2;
            float dotRL = this.tmpV2.dot(this.tmpRL);
            this.normals[i + 1].set(this.tmpRL).fma(-invC2 * dotRL, this.tmpV2);
         } else {
            this.normals[i + 1].set(this.tmpRL);
         }
         safeNormalize(this.normals[i + 1], this.normals[i].x, this.normals[i].y, this.normals[i].z);

         this.binormals[i + 1].set(this.tangents[i + 1]).cross(this.normals[i + 1]);
         safeNormalize(this.binormals[i + 1], this.binormals[i].x, this.binormals[i].y, this.binormals[i].z);
         this.normals[i + 1].set(this.binormals[i + 1]).cross(this.tangents[i + 1]);
         safeNormalize(this.normals[i + 1], this.normals[i].x, this.normals[i].y, this.normals[i].z);
      }

      // 5. 应用可选每节滚转偏角
      if (rollOffsetsRad != null) {
         int limit = Math.min(n, rollOffsetsRad.length);
         for (int i = 0; i < limit; i++) {
            float ang = rollOffsetsRad[i];
            if (Math.abs(ang) < 1.0E-5F) {
               continue;
            }
            float cs = Mth.cos(ang);
            float sn = Mth.sin(ang);
            Vector3f ni = this.normals[i];
            Vector3f bi = this.binormals[i];
            float nx = ni.x * cs + bi.x * sn;
            float ny = ni.y * cs + bi.y * sn;
            float nz = ni.z * cs + bi.z * sn;
            float bx = -ni.x * sn + bi.x * cs;
            float by = -ni.y * sn + bi.y * cs;
            float bz = -ni.z * sn + bi.z * cs;
            ni.set(nx, ny, nz);
            bi.set(bx, by, bz);
         }
      }

      this.frameCount = n;
      this.headAnchors.tailTipRel.set(this.rawPoints[n - 1]);
      return true;
   }

   public int emitSweptMesh(BufferBuilder builder, RadiusProfile profile, SpineStyle style) {
      return emitSweptMesh(builder, profile, style, 0.0F);
   }

   /**
    * 输出连续流线肌肉黑曜主龙躯、背部覆瓦脊盾、雕塑龙首（或 V4 静态雕塑龙首变换与动态长须）、
    * 双段倒掠背棘与五刃尾鳍。返回提交到动态缓冲区的顶点数。
    */
   public int emitSweptMesh(BufferBuilder builder, RadiusProfile profile, SpineStyle style, float timeSec) {
      return emitSweptMesh(builder, profile, style, timeSec, false);
   }

   /** 远距形态将低面数头颅直接写入躯干缓冲，省去分件绘制。 */
   public int emitSweptMesh(BufferBuilder builder, RadiusProfile profile, SpineStyle style, float timeSec, boolean compact) {
      float action = style.pulseByte() >= 180 ? 1.0F : 0.0F;
      return emitMesh(builder, profile, style, timeSec, compact, timeSec * action, action, false);
   }

   /** 二态游龙使用物理子步累计的战斗时间推进四肢、龙须和下颌相位。 */
   public int emitOrbitMesh(BufferBuilder builder, RadiusProfile profile, SpineStyle style,
      float timeSec, boolean compact, float attackTime, float action) {
      return emitMesh(builder, profile, style, timeSec, compact, attackTime, action, true);
   }

   private int emitMesh(BufferBuilder builder, RadiusProfile profile, SpineStyle style,
      float timeSec, boolean compact, float attackTime, float action, boolean orbit) {
      this.sculptedHeadActive = false;
      this.sculptedHeadStyle = null;
      if (this.frameCount < 2 || style.alpha() <= 0.004F) {
         return 0;
      }
      int verts = 0;
      int segCount = this.frameCount - 1;

      // 1. 连续流线 10 边形肌肉主龙躯（连续共享节点与平滑法线，UV.x 贯穿 0..1，供着色器渲染覆瓦菱鳞与沿脊熔脉）
      for (int i = 0; i < this.frameCount; i++) {
         float u = this.uCoords[i];
         float rad = Math.max(0.016F, profile.radiusAt(u));
         // 轻微周期肌肉起伏（约 ±3.5%）增加有机张力，但不产生机械节环台阶
         float muscleWave = 1.0F + 0.035F * Mth.sin(u * 26.0F);
         buildStreamlinedRing(
            this.rawPoints[i], this.binormals[i], this.normals[i],
            rad * muscleWave, style.dorsalRidgeScale(),
            this.ringCurr, this.normCurr
         );
         if (i > 0) {
            float uPrev = this.uCoords[i - 1];
            for (int k = 0; k < DEFAULT_SIDES; k++) {
               int kn = (k + 1) % DEFAULT_SIDES;
               float v0 = (float)k / (float)DEFAULT_SIDES;
               float v1 = (float)(k + 1) / (float)DEFAULT_SIDES;
               // 截面从背脊向副法线方向排列，横向边叉乘纵向边指向体外。
               emitTriStatic(
                  builder,
                  this.ringPrev[k], this.normPrev[k], uPrev, v0,
                  this.ringCurr[kn], this.normCurr[kn], u, v1,
                  this.ringCurr[k], this.normCurr[k], u, v0,
                  style, PART_SCALE_BODY, style.rimAccentByte()
               );
               emitTriStatic(
                  builder,
                  this.ringPrev[k], this.normPrev[k], uPrev, v0,
                  this.ringPrev[kn], this.normPrev[kn], uPrev, v1,
                  this.ringCurr[kn], this.normCurr[kn], u, v1,
                  style, PART_SCALE_BODY, style.rimAccentByte()
               );
               verts += 6;
            }
         }
         for (int k = 0; k < DEFAULT_SIDES; k++) {
            this.ringPrev[k].set(this.ringCurr[k]);
            this.normPrev[k].set(this.normCurr[k]);
         }
      }

      // 2. 背部立体覆瓦黑曜脊盾、贴身肋鳍刺与双段倒掠背棘
      for (int i = 0; i < segCount; i++) {
         float u0 = this.uCoords[i];
         float u1 = this.uCoords[i + 1];
         float uMid = 0.5F * (u0 + u1);
         float rad0 = Math.max(0.016F, profile.radiusAt(u0));
         float rad1 = Math.max(0.016F, profile.radiusAt(u1));
         float segLen = this.rawPoints[i].distance(this.rawPoints[i + 1]);
         if (segLen < 1.0E-5F) {
            continue;
         }

         if (uMid > 0.03F && uMid < 0.88F) {
            verts += this.headAndTail.emitDorsalArmorShieldAndRibs(
               builder,
               this.rawPoints[i], this.rawPoints[i + 1],
               this.binormals[i], this.normals[i], this.tangents[i],
               this.binormals[i + 1], this.normals[i + 1], this.tangents[i + 1],
               uMid, rad0, rad1, segLen, style, !orbit
            );
            if (orbit) {
               verts += this.orbitArmor.emitSegment(builder, style, this.rawPoints[i], this.rawPoints[i + 1],
                  this.binormals[i], this.normals[i], this.tangents[i], uMid, (rad0 + rad1) * 0.5F, segLen, compact);
            }
         }

         if (style.emitDorsalSpines() && uMid > 0.04F && uMid < 0.90F) {
            verts += this.headAndTail.emitSegmentDorsalSpine(
               builder,
               this.rawPoints[i], this.rawPoints[i + 1],
               this.binormals[i], this.normals[i], this.tangents[i],
               i, uMid, rad0, rad1, segLen, style
            );
         }
      }

      // 2b. 立体 3D 黑曜龙爪（前胸双爪 + 后胯双爪，带护肩、肘刃与五指弯勾镰爪）
      if (style.emitDragonHead()) {
         verts += this.clawBuilder.emitAllDragonClaws(
            builder,
            this.rawPoints, this.normals, this.binormals, this.tangents, this.uCoords,
            this.frameCount, profile, style, timeSec, compact, this.headAnchors, attackTime, action, orbit
         );
      }

      // 3. 颈首封闭锥或雕塑东方魔龙首
      if (!style.emitDragonHead()) {
         float rHead = Math.max(0.016F, profile.radiusAt(0.0F));
         buildStreamlinedRing(this.rawPoints[0], this.binormals[0], this.normals[0], rHead, style.dorsalRidgeScale(), this.ringCurr, this.normCurr);
         this.tmpA.set(this.rawPoints[0]).fma(-rHead * 0.95F, this.tangents[0]);
         for (int k = 0; k < DEFAULT_SIDES; k++) {
            int kn = (k + 1) % DEFAULT_SIDES;
            computeTriNormal(this.tmpA, this.ringCurr[kn], this.ringCurr[k], this.tmpN);
            emitTriStatic(builder, this.tmpA, this.tmpN, 0.0F, 0.5F, this.ringCurr[kn], this.tmpN, 0.05F, (float)kn / DEFAULT_SIDES,
               this.ringCurr[k], this.tmpN, 0.05F, (float)k / DEFAULT_SIDES, style, PART_SCALE_BODY, style.rimAccentByte());
            verts += 3;
         }
      } else {
         float refRad = Math.max(profile.radiusAt(0.0F), profile.radiusAt(0.12F));
         if (compact) {
            verts += this.headAndTail.emitCompactHead(builder, this.rawPoints[0], this.binormals[0],
               this.normals[0], this.tangents[0], refRad, style, this.headAnchors);
         } else if (NightfallDragonHeadMesh.INSTANCE.isAvailable()) {
            float jawPhase = orbit ? 1.75F * timeSec + 2.05F * attackTime : timeSec * (action > 0.5F ? 3.8F : 1.75F);
            NightfallDragonHeadMesh.INSTANCE.computeHeadTransforms(
               this.rawPoints[0], this.binormals[0], this.normals[0], this.tangents[0],
               refRad, jawPhase, action, this.headSkullMat, this.headJawMat, this.headAnchors
            );
            verts += NightfallDragonHeadMesh.INSTANCE.emitAnimatedWhiskers(
               builder, this.headSkullMat, 2.8F * timeSec + 2.4F * attackTime, style, this.headAnchors
            );
            this.sculptedHeadActive = true;
            this.sculptedHeadStyle = style;
         } else {
            verts += this.headAndTail.emitSculptedDragonHead(
               builder, this.rawPoints[0], this.binormals[0], this.normals[0], this.tangents[0],
               refRad, style, this.headAnchors
            );
         }
      }

      // 4. 尾端封闭尖锥 + 立体五刃收锋尾鳍
      int last = this.frameCount - 1;
      float tailRad = Math.max(0.016F, profile.radiusAt(1.0F));
      buildStreamlinedRing(this.rawPoints[last], this.binormals[last], this.normals[last], tailRad, style.dorsalRidgeScale(), this.ringCurr, this.normCurr);
      this.tmpA.set(this.rawPoints[last]).fma(tailRad * 1.65F, this.tangents[last]);
      for (int k = 0; k < DEFAULT_SIDES; k++) {
         int kn = (k + 1) % DEFAULT_SIDES;
         computeTriNormal(this.ringCurr[k], this.ringCurr[kn], this.tmpA, this.tmpN);
         emitTriStatic(builder, this.ringCurr[k], this.tmpN, 0.96F, (float)k / DEFAULT_SIDES,
            this.ringCurr[kn], this.tmpN, 0.96F, (float)kn / DEFAULT_SIDES,
            this.tmpA, this.tmpN, 1.0F, 0.5F, style, PART_SCALE_BODY, style.rimAccentByte());
         verts += 3;
      }
      this.headAnchors.tailTipRel.set(this.tmpA);

      if (orbit && style.emitTailFin() && style.tailFinLength() > 0.05F) {
         verts += this.orbitArmor.emitTail(builder, style, this.rawPoints[last], this.binormals[last],
            this.normals[last], this.tangents[last], this.headAnchors.tailTipRel);
      } else if (style.emitTailFin() && style.tailFinLength() > 0.05F) {
         verts += this.headAndTail.emitTailFin(
            builder, this.rawPoints[last], this.binormals[last], this.normals[last], this.tangents[last],
            profile.radiusAt(0.84F), style.tailFinLength(), style, this.headAnchors.tailTipRel
         );
      }
      return verts;
   }

   /**
    * 输出半透明外廓深渊暗焰薄裙（{@link #PART_AURA_FLAME}）。
    * 调用方应在实体通道写入 D24 深度之后以 {@code depthMask(false)} 独立绘制，避免半透明焰片遮挡后方龙躯。
    */
   public int emitAuraFlameMesh(BufferBuilder builder, RadiusProfile profile, SpineStyle style) {
      if (this.frameCount < 2 || !style.emitAuraFlame() || style.alpha() <= 0.004F) {
         return 0;
      }
      return this.headAndTail.emitAuraFlameVeil(
         builder, this.rawPoints, this.normals, this.binormals, this.tangents,
         this.uCoords, this.frameCount, profile, style
      );
   }

   /** Iris/Oculus 光影双轨回退提交（vanillaMain 深黑曜实体 + vanillaGlow 龙脊微光，跳过 ShadowPass）。 */
   public void emitVanillaFallback(
      MultiBufferSource buffers,
      PoseStack poseStack,
      RadiusProfile profile,
      SpineStyle style
   ) {
      if (this.frameCount < 2 || style.alpha() <= 0.004F || FxCompat.shadowPass()) {
         return;
      }
      Matrix4f pose = poseStack.last().pose();
      Matrix3f normMat = poseStack.last().normal();

      VertexConsumer mainVc = buffers.getBuffer(RenderType.entityTranslucent(FALLBACK_TEX));
      int alphaByte = Mth.clamp(Math.round(style.alpha() * 255.0F), 0, 255);
      for (int i = 0; i < this.frameCount; i++) {
         float rad = Math.max(0.016F, profile.radiusAt(this.uCoords[i]));
         buildStreamlinedRing(this.rawPoints[i], this.binormals[i], this.normals[i], rad, style.dorsalRidgeScale(), this.ringCurr, this.normCurr);
         if (i > 0) {
            for (int s = 0; s < DEFAULT_SIDES; s++) {
               int sn = (s + 1) % DEFAULT_SIDES;
               emitVanillaQuad(
                  mainVc, pose, normMat,
                  this.ringPrev[s], this.normPrev[s],
                  this.ringPrev[sn], this.normPrev[sn],
                  this.ringCurr[sn], this.normCurr[sn],
                  this.ringCurr[s], this.normCurr[s],
                  14, 10, 26, alphaByte, LightTexture.FULL_BRIGHT
               );
            }
         }
         for (int s = 0; s < DEFAULT_SIDES; s++) {
            this.ringPrev[s].set(this.ringCurr[s]);
            this.normPrev[s].set(this.normCurr[s]);
         }
      }

      VertexConsumer glowVc = buffers.getBuffer(RenderType.eyes(FALLBACK_TEX));
      boolean hasGold = style.formState01() >= 0.35F && style.goldMask01() > 0.25F;
      int gr = hasGold ? 235 : 175;
      int gg = hasGold ? 165 : 42;
      int gb = hasGold ? 44 : 245;
      int ga = Mth.clamp(Math.round(style.alpha() * 200.0F), 0, 255);
      for (int i = 1; i < this.frameCount; i++) {
         float r0 = profile.radiusAt(this.uCoords[i - 1]) * style.dorsalRidgeScale() * 1.18F;
         float r1 = profile.radiusAt(this.uCoords[i]) * style.dorsalRidgeScale() * 1.18F;
         float w0 = Math.max(0.012F, r0 * 0.20F);
         float w1 = Math.max(0.012F, r1 * 0.20F);
         this.tmpA.set(this.rawPoints[i - 1]).fma(r0, this.normals[i - 1]).fma(-w0, this.binormals[i - 1]);
         this.tmpB.set(this.rawPoints[i - 1]).fma(r0, this.normals[i - 1]).fma(w0, this.binormals[i - 1]);
         this.tmpC.set(this.rawPoints[i]).fma(r1, this.normals[i]).fma(w1, this.binormals[i]);
         this.tmpD.set(this.rawPoints[i]).fma(r1, this.normals[i]).fma(-w1, this.binormals[i]);
         emitVanillaQuad(glowVc, pose, normMat, this.tmpA, this.normals[i - 1], this.tmpB, this.normals[i - 1],
            this.tmpC, this.normals[i], this.tmpD, this.normals[i], gr, gg, gb, ga, LightTexture.FULL_BRIGHT);
      }
   }

   private static void buildStreamlinedRing(
      Vector3f center, Vector3f right, Vector3f up, float radius, float ridgeScale,
      Vector3f[] outPos, Vector3f[] outNorm
   ) {
      for (int k = 0; k < DEFAULT_SIDES; k++) {
         float lx = STREAM_X[k] * radius;
         float ly = STREAM_Y[k] * radius * (k == 0 ? ridgeScale : 1.0F);
         outPos[k].set(center).fma(lx, right).fma(ly, up);
         outNorm[k].set(right).mul(STREAM_NX[k]).fma(STREAM_NY[k], up);
         safeNormalize(outNorm[k], up.x, up.y, up.z);
      }
   }

   static void emitTriStatic(
      BufferBuilder b,
      Vector3f p0, Vector3f n0, float u0, float v0,
      Vector3f p1, Vector3f n1, float u1, float v1,
      Vector3f p2, Vector3f n2, float u2, float v2,
      SpineStyle st, int partType, int rimByte
   ) {
      float r = Mth.clamp(Math.round(st.energy01() * 255.0F), 0, 255) / 255.0F;
      float g = Mth.clamp(Math.round(st.formState01() * 255.0F), 0, 255) / 255.0F;
      float bl = Mth.clamp(Math.round(st.goldMask01() * 255.0F), 0, 255) / 255.0F;
      float a = Mth.clamp(Math.round(st.alpha() * 255.0F), 0, 255) / 255.0F;
      // NEW_ENTITY 的两组短整型属性分别携带部件与种子、脉冲与边缘权重。
      int overlay = partType | (Mth.clamp(st.seedByte(), 0, 255) << 16);
      int light = Mth.clamp(st.pulseByte(), 0, 255) | (Mth.clamp(rimByte, 0, 255) << 16);
      b.vertex(p0.x, p0.y, p0.z, r, g, bl, a, u0, v0, overlay, light, n0.x, n0.y, n0.z);
      b.vertex(p1.x, p1.y, p1.z, r, g, bl, a, u1, v1, overlay, light, n1.x, n1.y, n1.z);
      b.vertex(p2.x, p2.y, p2.z, r, g, bl, a, u2, v2, overlay, light, n2.x, n2.y, n2.z);
   }

   private static void emitVanillaQuad(
      VertexConsumer vc, Matrix4f pose, Matrix3f normMat,
      Vector3f p0, Vector3f n0, Vector3f p1, Vector3f n1, Vector3f p2, Vector3f n2, Vector3f p3, Vector3f n3,
      int r, int g, int b, int a, int light
   ) {
      vc.vertex(pose, p0.x, p0.y, p0.z).color(r, g, b, a).uv(0.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normMat, n0.x, n0.y, n0.z).endVertex();
      vc.vertex(pose, p1.x, p1.y, p1.z).color(r, g, b, a).uv(1.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normMat, n1.x, n1.y, n1.z).endVertex();
      vc.vertex(pose, p2.x, p2.y, p2.z).color(r, g, b, a).uv(1.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normMat, n2.x, n2.y, n2.z).endVertex();
      vc.vertex(pose, p3.x, p3.y, p3.z).color(r, g, b, a).uv(0.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(normMat, n3.x, n3.y, n3.z).endVertex();
   }

   static void computeTriNormal(Vector3f a, Vector3f b, Vector3f c, Vector3f out) {
      float abx = b.x - a.x, aby = b.y - a.y, abz = b.z - a.z;
      float acx = c.x - a.x, acy = c.y - a.y, acz = c.z - a.z;
      out.set(aby * acz - abz * acy, abz * acx - abx * acz, abx * acy - aby * acx);
      // 铠片和爪尖的面积远小于单位方向向量，单独处理叉积的长度阈值。
      float areaSq = out.lengthSquared();
      if (areaSq > 1.0E-22F) {
         out.mul(1.0F / Mth.sqrt(areaSq));
      } else {
         out.set(0.0F, 1.0F, 0.0F);
      }
   }

   static void safeNormalize(Vector3f v, float fx, float fy, float fz) {
      float lenSq = v.lengthSquared();
      if (lenSq > 1.0E-10F) {
         v.mul(1.0F / Mth.sqrt(lenSq));
      } else {
         v.set(fx, fy, fz);
      }
   }
}
