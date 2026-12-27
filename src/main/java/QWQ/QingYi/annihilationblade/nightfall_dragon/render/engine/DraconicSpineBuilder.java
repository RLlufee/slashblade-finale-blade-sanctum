package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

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
 * D1 活体骨架脊椎构建器：基于双反射平行传输（RMF）求解无扭转标架并生成分节覆瓦黑曜龙甲、
 * 雕塑东方龙首、立体双阶倒掠背棘与三叉收锋尾鳍。
 * <p>
 * 支持 8~128 节连续脊椎、邻域切线平滑，并同时输出至共享 D24 管线（{@code NEW_ENTITY}）
 * 与光影包兼容回退通道（{@code vanillaMain/vanillaGlow}）。
 */
@OnlyIn(Dist.CLIENT)
public final class DraconicSpineBuilder {
   public static final int MIN_SEGMENTS = 8;
   public static final int MAX_SEGMENTS = 128;
   public static final int DEFAULT_SIDES = 6;
   public static final int MAX_SIDES = 12;

   public static final int PART_SCALE_BODY = 0;
   public static final int PART_DORSAL_SPINE = 1;
   public static final int PART_TAIL_FIN = 2;
   public static final int PART_HORN_SPIKE = 3;
   public static final int PART_EYE_WHISKER = 4;

   private static final ResourceLocation FALLBACK_TEX = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");

   // 六棱肌肉龙甲横截面基准轮廓（+X 侧展，+Y 背脊隆起，-Y 腹面收平）
   private static final float[] HEX_X = new float[]{0.00F, 0.92F, 0.74F, 0.00F, -0.74F, -0.92F};
   private static final float[] HEX_Y = new float[]{1.18F, 0.48F, -0.62F, -0.88F, -0.62F, 0.48F};

   @FunctionalInterface
   public interface RadiusProfile {
      /** 返回沿脊进度 {@code u in [0, 1]} 处的龙躯横截面基础半径（米）。 */
      float radiusAt(float u);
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
      float formState01,
      float energy01,
      float goldMask01,
      float alpha,
      int seedByte,
      int pulseByte,
      int rimAccentByte
   ) {
      public static SpineStyle defaultDragon(float formState01, float alpha, int seedByte) {
         return new SpineStyle(
            DEFAULT_SIDES,
            1.14F,
            true,
            true,
            1.0F,
            true,
            0.56F,
            formState01,
            0.80F,
            formState01 >= 0.35F ? 0.85F : 0.0F,
            alpha,
            seedByte,
            72,
            152
         );
      }
   }

   /** 标准东方魔龙截面半径曲线：颈前略收、胸腹饱满、尾部细长收锋。 */
   public static float standardDragonRadius(float u, float baseRadius) {
      float t = Mth.clamp(u, 0.0F, 1.0F);
      float headTaper = Mth.clamp(t / 0.10F, 0.0F, 1.0F);
      float neckCurve = 0.78F + 0.22F * (headTaper * headTaper * (3.0F - 2.0F * headTaper));
      float belly = 1.0F + 0.16F * Mth.sin(Mth.clamp((t - 0.06F) / 0.44F, 0.0F, 1.0F) * (float)Math.PI);
      float tailFade = (float)Math.pow(Math.max(0.03F, 1.0F - t * 0.90F), 0.74);
      return Math.max(0.022F, baseRadius * neckCurve * belly * tailFade);
   }

   private final Vector3f[] rawPoints = new Vector3f[MAX_SEGMENTS];
   private final Vector3f[] rawTangents = new Vector3f[MAX_SEGMENTS];
   private final Vector3f[] tangents = new Vector3f[MAX_SEGMENTS];
   private final Vector3f[] normals = new Vector3f[MAX_SEGMENTS];
   private final Vector3f[] binormals = new Vector3f[MAX_SEGMENTS];
   private final float[] uCoords = new float[MAX_SEGMENTS];

   private final Vector3f[] ringFront = new Vector3f[MAX_SIDES + 1];
   private final Vector3f[] ringRear = new Vector3f[MAX_SIDES + 1];
   private final Vector3f[] ringBevel = new Vector3f[MAX_SIDES + 1];
   private final Vector3f[] ringPrev = new Vector3f[MAX_SIDES + 1];
   private final Vector3f[] ringCurr = new Vector3f[MAX_SIDES + 1];
   private final Vector3f[] normPrev = new Vector3f[MAX_SIDES + 1];
   private final Vector3f[] normCurr = new Vector3f[MAX_SIDES + 1];
   private final Vector3f[] hexR0 = new Vector3f[6];
   private final Vector3f[] hexR1 = new Vector3f[6];
   private final Vector3f[] spkR0 = new Vector3f[4];

   private final Matrix4f partMat = new Matrix4f();
   private final Matrix4f subMat = new Matrix4f();

   private final Vector3f tmpV1 = new Vector3f();
   private final Vector3f tmpV2 = new Vector3f();
   private final Vector3f tmpRL = new Vector3f();
   private final Vector3f tmpTL = new Vector3f();
   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();
   private final Vector3f tmpC = new Vector3f();
   private final Vector3f tmpD = new Vector3f();
   private final Vector3f tmpE = new Vector3f();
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
         this.ringFront[i] = new Vector3f();
         this.ringRear[i] = new Vector3f();
         this.ringBevel[i] = new Vector3f();
         this.ringPrev[i] = new Vector3f();
         this.ringCurr[i] = new Vector3f();
         this.normPrev[i] = new Vector3f();
         this.normCurr[i] = new Vector3f();
      }
      for (int i = 0; i < 6; i++) {
         this.hexR0[i] = new Vector3f();
         this.hexR1[i] = new Vector3f();
      }
      for (int i = 0; i < 4; i++) {
         this.spkR0[i] = new Vector3f();
      }
   }

   public int frameCount() {
      return this.frameCount;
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

      // 3. 构造第 0 节初始右手正交标架（binormal × normal = -tangent = 前进方向）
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
      return true;
   }

   /** 输出分节覆瓦六棱黑曜龙甲、雕塑龙首、背棘与三叉尾鳍至 {@code NEW_ENTITY}，返回顶点数。 */
   public int emitSweptMesh(BufferBuilder builder, RadiusProfile profile, SpineStyle style) {
      if (this.frameCount < 2 || style.alpha() <= 0.004F) {
         return 0;
      }
      int verts = 0;
      int segCount = this.frameCount - 1;

      // 1. 分节覆瓦六棱黑曜龙甲（每节前缘收窄插入上节甲裙，后缘微扩并倒角封边形成立体鳞甲台阶）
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

         // 前环略向前延伸 8%（收窄 0.88x），后环略向后覆压 18%（外扩 1.05x）
         this.tmpA.set(this.rawPoints[i]).fma(-segLen * 0.08F, this.tangents[i]);
         this.tmpB.set(this.rawPoints[i + 1]).fma(segLen * 0.18F, this.tangents[i + 1]);
         this.tmpC.set(this.rawPoints[i + 1]).fma(segLen * 0.04F, this.tangents[i + 1]);

         buildHexArmorRing(this.tmpA, this.binormals[i], this.normals[i], rad0 * 0.88F, style.dorsalRidgeScale(), this.ringFront);
         buildHexArmorRing(this.tmpB, this.binormals[i + 1], this.normals[i + 1], rad1 * 1.05F, style.dorsalRidgeScale(), this.ringRear);
         buildHexArmorRing(this.tmpC, this.binormals[i + 1], this.normals[i + 1], rad1 * 0.82F, style.dorsalRidgeScale(), this.ringBevel);

         // 主甲面（硬面法线凸显黑曜棱角）
         for (int k = 0; k < 6; k++) {
            int kn = (k + 1) % 6;
            float v0 = (float)k / 6.0F;
            float v1 = (float)(k + 1) / 6.0F;
            verts += emitFlatQuad(
               builder,
               this.ringFront[k], this.ringRear[k], this.ringRear[kn], this.ringFront[kn],
               0.0F, v0, 0.88F, v0, 0.88F, v1, 0.0F, v1,
               style, PART_SCALE_BODY, style.rimAccentByte()
            );
            // 后缘倒角甲裙收口（vUv.x 位于 [0.88..1.0]，用于凹槽暗影与窄脉识别）
            verts += emitFlatQuad(
               builder,
               this.ringRear[k], this.ringBevel[k], this.ringBevel[kn], this.ringRear[kn],
               0.88F, v0, 1.0F, v0, 1.0F, v1, 0.88F, v1,
               style, PART_SCALE_BODY, style.rimAccentByte()
            );
         }

         // 胸腹段两侧微展龙肋鳞翼棱
         if (uMid > 0.05F && uMid < 0.84F && rad1 > 0.045F) {
            verts += emitSideRibScale(builder, i, rad0, rad1, segLen, style);
         }

         // 每节背部双阶倒掠黑曜龙脊棘（主棘/副棘交替）
         if (style.emitDorsalSpines() && uMid > 0.04F && uMid < 0.90F) {
            verts += emitSegmentDorsalSpine(builder, i, uMid, rad0, rad1, segLen, style);
         }
      }

      // 颈首封闭锥（若未启用雕塑龙首时封口）
      if (!style.emitDragonHead()) {
         float rHead = Math.max(0.016F, profile.radiusAt(0.0F));
         buildHexArmorRing(this.rawPoints[0], this.binormals[0], this.normals[0], rHead * 0.88F, style.dorsalRidgeScale(), this.ringFront);
         this.tmpA.set(this.rawPoints[0]).fma(-rHead * 0.85F, this.tangents[0]);
         for (int k = 0; k < 6; k++) {
            int kn = (k + 1) % 6;
            verts += emitFlatTri(builder, this.tmpA, this.ringFront[kn], this.ringFront[k],
               0.0F, 0.5F, 0.1F, (float)kn / 6.0F, 0.1F, (float)k / 6.0F, style, PART_SCALE_BODY, style.rimAccentByte());
         }
      } else {
         verts += emitSculptedDragonHead(builder, profile, style);
      }

      // 尾部封闭尖锥 + 立体三叉收锋尾鳍
      int last = this.frameCount - 1;
      float tailRad = Math.max(0.016F, profile.radiusAt(1.0F));
      buildHexArmorRing(this.rawPoints[last], this.binormals[last], this.normals[last], tailRad * 0.85F, style.dorsalRidgeScale(), this.ringRear);
      this.tmpA.set(this.rawPoints[last]).fma(tailRad * 1.45F, this.tangents[last]);
      for (int k = 0; k < 6; k++) {
         int kn = (k + 1) % 6;
         verts += emitFlatTri(builder, this.ringRear[k], this.ringRear[kn], this.tmpA,
            0.85F, (float)k / 6.0F, 0.85F, (float)kn / 6.0F, 1.0F, 0.5F, style, PART_SCALE_BODY, style.rimAccentByte());
      }

      if (style.emitTailFin() && style.tailFinLength() > 0.05F) {
         verts += emitTailFin(builder, profile, style);
      }
      return verts;
   }

   /**
    * Iris/Oculus 光影双轨回退提交（vanillaMain 深黑曜实体 + vanillaGlow 龙脊微光）。
    * 在阴影 Pass（{@link FxCompat#shadowPass()}）中直接返回。
    */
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
         buildHexArmorRingWithNormals(this.rawPoints[i], this.binormals[i], this.normals[i], rad, style.dorsalRidgeScale(), this.ringCurr, this.normCurr);
         if (i > 0) {
            for (int s = 0; s < 6; s++) {
               int sn = (s + 1) % 6;
               emitVanillaQuad(
                  mainVc, pose, normMat,
                  this.ringPrev[s], this.normPrev[s],
                  this.ringCurr[s], this.normCurr[s],
                  this.ringCurr[sn], this.normCurr[sn],
                  this.ringPrev[sn], this.normPrev[sn],
                  22, 16, 40, alphaByte, LightTexture.FULL_BRIGHT
               );
            }
         }
         for (int s = 0; s < 6; s++) {
            this.ringPrev[s].set(this.ringCurr[s]);
            this.normPrev[s].set(this.normCurr[s]);
         }
      }

      VertexConsumer glowVc = buffers.getBuffer(RenderType.eyes(FALLBACK_TEX));
      boolean hasGold = style.formState01() >= 0.35F && style.goldMask01() > 0.25F;
      int gr = hasGold ? 235 : 175;
      int gg = hasGold ? 165 : 42;
      int gb = hasGold ? 44 : 245;
      int ga = Mth.clamp(Math.round(style.alpha() * 190.0F), 0, 255);
      for (int i = 1; i < this.frameCount; i++) {
         float r0 = profile.radiusAt(this.uCoords[i - 1]) * style.dorsalRidgeScale() * 1.16F;
         float r1 = profile.radiusAt(this.uCoords[i]) * style.dorsalRidgeScale() * 1.16F;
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

   private void buildHexArmorRing(
      Vector3f center, Vector3f right, Vector3f up, float radius, float ridgeScale, Vector3f[] outPos
   ) {
      for (int k = 0; k < 6; k++) {
         float lx = HEX_X[k] * radius;
         float ly = HEX_Y[k] * radius * (k == 0 ? ridgeScale : 1.0F);
         outPos[k].set(center).fma(lx, right).fma(ly, up);
      }
   }

   private void buildHexArmorRingWithNormals(
      Vector3f center, Vector3f right, Vector3f up, float radius, float ridgeScale, Vector3f[] outPos, Vector3f[] outNorm
   ) {
      for (int k = 0; k < 6; k++) {
         float lx = HEX_X[k] * radius;
         float ly = HEX_Y[k] * radius * (k == 0 ? ridgeScale : 1.0F);
         outPos[k].set(center).fma(lx, right).fma(ly, up);
         outNorm[k].set(right).mul(HEX_X[k]).fma(HEX_Y[k], up);
         safeNormalize(outNorm[k], up.x, up.y, up.z);
      }
   }

   /** 输出单节两侧对称微展黑曜龙肋鳞翼棱。 */
   private int emitSideRibScale(
      BufferBuilder builder, int idx, float rad0, float rad1, float segLen, SpineStyle style
   ) {
      Vector3f p0 = this.rawPoints[idx];
      Vector3f p1 = this.rawPoints[idx + 1];
      Vector3f b = this.binormals[idx];
      Vector3f n = this.normals[idx];
      Vector3f t = this.tangents[idx];
      float rad = 0.5F * (rad0 + rad1);
      int verts = 0;

      for (int side = -1; side <= 1; side += 2) {
         float s = (float)side;
         this.tmpA.set(p0).fma(s * rad * 0.84F, b).fma(rad * 0.36F, n).fma(segLen * 0.12F, t);
         this.tmpB.set(p1).fma(s * rad * 0.78F, b).fma(-rad * 0.20F, n).fma(segLen * 0.05F, t);
         this.tmpC.set(p1).fma(s * rad * 1.38F, b).fma(rad * 0.14F, n).fma(segLen * 0.34F, t);
         this.tmpD.set(p0).fma(s * rad * 0.76F, b).fma(rad * 0.08F, n).fma(segLen * 0.36F, t);

         if (side > 0) {
            verts += emitFlatTri(builder, this.tmpA, this.tmpB, this.tmpC, 0.2F, 0.2F, 0.8F, 0.2F, 0.9F, 0.95F, style, PART_SCALE_BODY, style.rimAccentByte());
            verts += emitFlatTri(builder, this.tmpA, this.tmpC, this.tmpD, 0.2F, 0.2F, 0.9F, 0.95F, 0.5F, 0.4F, style, PART_SCALE_BODY, style.rimAccentByte());
         } else {
            verts += emitFlatTri(builder, this.tmpA, this.tmpC, this.tmpB, 0.2F, 0.2F, 0.9F, 0.95F, 0.8F, 0.2F, style, PART_SCALE_BODY, style.rimAccentByte());
            verts += emitFlatTri(builder, this.tmpA, this.tmpD, this.tmpC, 0.2F, 0.2F, 0.5F, 0.4F, 0.9F, 0.95F, style, PART_SCALE_BODY, style.rimAccentByte());
         }
      }
      return verts;
   }

   /** 输出单节立体倒掠黑曜龙脊棘（四棱闭合厚刀刃，奇偶节主副交替）。 */
   private int emitSegmentDorsalSpine(
      BufferBuilder builder, int idx, float uMid, float rad0, float rad1, float segLen, SpineStyle style
   ) {
      float rad = 0.5F * (rad0 + rad1);
      float tier = (idx % 2 == 0) ? 1.0F : 0.68F;
      float spineH = rad * 1.42F * tier * style.dorsalSpineScale();
      float rootLift = rad * style.dorsalRidgeScale() * 1.02F;
      float halfW = Math.max(0.012F, rad * 0.19F);

      Vector3f p0 = this.rawPoints[idx];
      Vector3f p1 = this.rawPoints[idx + 1];
      Vector3f n = this.normals[idx];
      Vector3f b = this.binormals[idx];
      Vector3f t = this.tangents[idx];

      // 前刃根、左右厚基座、后倒掠尖峰
      this.tmpA.set(p0).fma(rootLift, n).fma(segLen * 0.08F, t);
      this.tmpB.set(p1).fma(rootLift * 0.96F, n).fma(halfW, b).fma(-segLen * 0.08F, t);
      this.tmpC.set(p1).fma(rootLift * 0.96F, n).fma(-halfW, b).fma(-segLen * 0.08F, t);
      this.tmpD.set(p1).fma(rootLift + spineH, n).fma(segLen * 0.58F + spineH * 0.46F, t);

      int verts = 0;
      verts += emitFlatTri(builder, this.tmpA, this.tmpB, this.tmpD, uMid, 0.05F, uMid, 0.15F, uMid, 1.0F, style, PART_DORSAL_SPINE, 210);
      verts += emitFlatTri(builder, this.tmpA, this.tmpD, this.tmpC, uMid, 0.05F, uMid, 1.0F, uMid, 0.15F, style, PART_DORSAL_SPINE, 210);
      verts += emitFlatTri(builder, this.tmpB, this.tmpC, this.tmpD, uMid, 0.15F, uMid, 0.15F, uMid, 1.0F, style, PART_DORSAL_SPINE, 90);
      return verts;
   }

   /** 输出多切面雕塑东方神龙首（颅骨 + 尖吻 + 鼻角 + 额脊 + 下颌 + V 形三段巨角 + 颊刺 + 獠牙 + 双龙瞳 + 长龙须）。 */
   private int emitSculptedDragonHead(BufferBuilder builder, RadiusProfile profile, SpineStyle style) {
      float refRad = Math.max(profile.radiusAt(0.0F), profile.radiusAt(0.12F));
      float hs = Math.max(0.16F, refRad * 1.48F);

      // 构造龙首局部右手坐标系（+X = binormal, +Y = normal, +Z = -tangent 即朝向前进方向）
      Vector3f rx = this.binormals[0];
      Vector3f ry = this.normals[0];
      Vector3f rz = this.tmpV1.set(this.tangents[0]).negate();
      Vector3f p0 = this.rawPoints[0];
      this.partMat.set(
         rx.x * hs, rx.y * hs, rx.z * hs, 0.0F,
         ry.x * hs, ry.y * hs, ry.z * hs, 0.0F,
         rz.x * hs * 1.16F, rz.y * hs * 1.16F, rz.z * hs * 1.16F, 0.0F,
         p0.x, p0.y, p0.z, 1.0F
      );

      int verts = 0;
      // 主颅骨 + 菱形上吻 + 吻尖 + 鼻角 + 额脊皇冠刺 + 微张下颌 + 下颏刺
      verts += emitLocalHex(builder, this.partMat, 0.0F, 0.16F, -0.58F, 0.0F, 0.20F, 0.18F, 0.44F, 0.36F, 0.40F, 0.32F, style, PART_SCALE_BODY, 80);
      verts += emitLocalHex(builder, this.partMat, 0.0F, 0.12F, 0.14F, 0.0F, 0.02F, 0.96F, 0.32F, 0.22F, 0.16F, 0.14F, style, PART_SCALE_BODY, 80);
      verts += emitLocalSpk(builder, this.partMat, 0.0F, 0.06F, 0.88F, 0.0F, 0.03F, 1.22F, 0.11F, 0.09F, style, PART_SCALE_BODY, 80);
      verts += emitLocalSpk(builder, this.partMat, 0.0F, 0.14F, 0.84F, 0.0F, 0.36F, 1.00F, 0.07F, 0.07F, style, PART_HORN_SPIKE, 200);
      verts += emitLocalSpk(builder, this.partMat, 0.0F, 0.48F, -0.10F, 0.0F, 0.80F, -0.45F, 0.16F, 0.14F, style, PART_HORN_SPIKE, 190);
      verts += emitLocalHex(builder, this.partMat, 0.0F, -0.16F, -0.18F, 0.0F, -0.46F, 0.76F, 0.28F, 0.12F, 0.14F, 0.09F, style, PART_SCALE_BODY, 80);
      verts += emitLocalSpk(builder, this.partMat, 0.0F, -0.48F, 0.66F, 0.0F, -0.64F, 0.92F, 0.11F, 0.08F, style, PART_SCALE_BODY, 80);

      // 左右对称 V 形三段弯掠巨角、颊侧鬃刺、獠牙与两段飘逸长龙须
      for (int side = -1; side <= 1; side += 2) {
         float s = (float)side;
         // V 形三段巨角
         verts += emitLocalHex(builder, this.partMat, s * 0.24F, 0.38F, -0.10F, s * 0.48F, 0.74F, -0.64F, 0.14F, 0.12F, 0.09F, 0.09F, style, PART_HORN_SPIKE, 90);
         verts += emitLocalHex(builder, this.partMat, s * 0.48F, 0.74F, -0.64F, s * 0.64F, 1.06F, -1.24F, 0.09F, 0.09F, 0.05F, 0.05F, style, PART_HORN_SPIKE, 185);
         verts += emitLocalSpk(builder, this.partMat, s * 0.64F, 1.06F, -1.24F, s * 0.76F, 1.32F, -1.68F, 0.05F, 0.05F, style, PART_HORN_SPIKE, 225);

         // 颊侧双层鬃刺
         verts += emitLocalSpk(builder, this.partMat, s * 0.36F, 0.14F, -0.18F, s * 0.78F, 0.28F, -0.78F, 0.10F, 0.08F, style, PART_HORN_SPIKE, 90);
         verts += emitLocalSpk(builder, this.partMat, s * 0.34F, -0.08F, -0.14F, s * 0.72F, -0.16F, -0.74F, 0.09F, 0.07F, style, PART_HORN_SPIKE, 185);

         // 两段波浪后掠东方神龙长须（rimByte=120 标识流光龙须）
         verts += emitLocalHex(builder, this.partMat, s * 0.18F, 0.00F, 0.78F, s * 0.58F, -0.18F, 0.18F, 0.042F, 0.036F, 0.030F, 0.028F, style, PART_EYE_WHISKER, 120);
         verts += emitLocalSpk(builder, this.partMat, s * 0.58F, -0.18F, 0.18F, s * 0.92F, 0.04F, -0.98F, 0.030F, 0.026F, style, PART_EYE_WHISKER, 130);

         // 上颌双獠牙
         verts += emitLocalSpk(builder, this.partMat, s * 0.16F, -0.04F, 0.74F, s * 0.15F, -0.28F, 0.76F, 0.042F, 0.042F, style, PART_HORN_SPIKE, 220);
         verts += emitLocalSpk(builder, this.partMat, s * 0.22F, -0.02F, 0.44F, s * 0.21F, -0.22F, 0.46F, 0.036F, 0.036F, style, PART_HORN_SPIKE, 210);

         // 左右立体八面切割龙瞳（rimByte=255 标识炽亮瞳光）
         this.subMat.set(this.partMat)
            .translate(s * 0.29F, 0.19F, 0.34F)
            .rotateY(s * 0.35F)
            .rotateZ(-s * 0.30F)
            .scale(0.19F, 0.105F, 0.145F);
         verts += emitLocalCrystal(builder, this.subMat, style, PART_EYE_WHISKER, 255);
      }

      // 咆哮口中龙息内芒晶核（rimByte=200 标识紫金龙息内核）
      this.subMat.set(this.partMat).translate(0.0F, -0.22F, 0.44F).scale(0.17F, 0.14F, 0.23F);
      verts += emitLocalCrystal(builder, this.subMat, style, PART_EYE_WHISKER, 200);
      return verts;
   }

   /** 输出立体三叉收锋黑曜尾鳍（中央长锋 + 上下斜掠厚叉刃）。 */
   private int emitTailFin(BufferBuilder builder, RadiusProfile profile, SpineStyle style) {
      int last = this.frameCount - 1;
      Vector3f rx = this.binormals[last];
      Vector3f ry = this.normals[last];
      Vector3f rz = this.tmpV1.set(this.tangents[last]).negate();
      Vector3f p = this.rawPoints[last];
      float scaleR = Math.max(0.10F, profile.radiusAt(0.84F) * 1.40F);
      float scaleZ = Math.max(0.20F, style.tailFinLength() * 0.56F);

      this.partMat.set(
         rx.x * scaleR, rx.y * scaleR, rx.z * scaleR, 0.0F,
         ry.x * scaleR, ry.y * scaleR, ry.z * scaleR, 0.0F,
         rz.x * scaleZ, rz.y * scaleZ, rz.z * scaleZ, 0.0F,
         p.x, p.y, p.z, 1.0F
      );

      int verts = 0;
      // 中央立体厚锋刃（向 -Z 即龙尾后方收尖）
      verts += emitLocalSpk(builder, this.partMat, 0.0F, 0.0F, 0.28F, 0.0F, 0.0F, -1.62F, 0.12F, 0.24F, style, PART_TAIL_FIN, 220);
      // 上叉厚刃
      verts += emitLocalSpk(builder, this.partMat, 0.0F, 0.10F, 0.18F, 0.0F, 0.72F, -1.10F, 0.09F, 0.16F, style, PART_TAIL_FIN, 205);
      // 下叉厚刃
      verts += emitLocalSpk(builder, this.partMat, 0.0F, -0.10F, 0.18F, 0.0F, -0.56F, -0.98F, 0.09F, 0.15F, style, PART_TAIL_FIN, 205);
      return verts;
   }

   /** 在局部空间两点之间构造封闭六棱柱并变换输出。 */
   private int emitLocalHex(
      BufferBuilder builder, Matrix4f m,
      float x0, float y0, float z0, float x1, float y1, float z1,
      float w0, float h0, float w1, float h1,
      SpineStyle style, int partType, int rimByte
   ) {
      float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
      float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
      if (len < 1.0E-5F) {
         return 0;
      }
      float fx = dx / len, fy = dy / len, fz = dz / len;
      float ux = 0.0F, uy = 1.0F, uz = 0.0F;
      if (Math.abs(fy) > 0.92F) {
         uy = 0.0F;
         uz = 1.0F;
      }
      float rx = fy * uz - fz * uy;
      float ry = fz * ux - fx * uz;
      float rz = fx * uy - fy * ux;
      float rl = Mth.sqrt(rx * rx + ry * ry + rz * rz);
      if (rl < 1.0E-5F) {
         rx = 1.0F;
         ry = 0.0F;
         rz = 0.0F;
      } else {
         rx /= rl;
         ry /= rl;
         rz /= rl;
      }
      float bx = ry * fz - rz * fy;
      float by = rz * fx - rx * fz;
      float bz = rx * fy - ry * fx;

      fillHexRing(m, x0, y0, z0, rx, ry, rz, bx, by, bz, w0, h0, this.hexR0);
      fillHexRing(m, x1, y1, z1, rx, ry, rz, bx, by, bz, w1, h1, this.hexR1);

      int verts = 0;
      for (int k = 0; k < 6; k++) {
         int kn = (k + 1) % 6;
         float u0 = (float)k / 6.0F;
         float u1 = (float)(k + 1) / 6.0F;
         verts += emitFlatQuad(builder, this.hexR0[k], this.hexR1[k], this.hexR1[kn], this.hexR0[kn],
            u0, 0.0F, u0, 0.85F, u1, 0.85F, u1, 0.0F, style, partType, rimByte);
      }
      m.transformPosition(x0, y0, z0, this.tmpA);
      m.transformPosition(x1, y1, z1, this.tmpB);
      for (int k = 0; k < 6; k++) {
         int kn = (k + 1) % 6;
         verts += emitFlatTri(builder, this.tmpA, this.hexR0[kn], this.hexR0[k], 0.5F, 0.0F, 1.0F, 0.0F, 0.0F, 0.0F, style, partType, rimByte);
         verts += emitFlatTri(builder, this.tmpB, this.hexR1[k], this.hexR1[kn], 0.5F, 0.85F, 0.0F, 0.85F, 1.0F, 0.85F, style, partType, rimByte);
      }
      return verts;
   }

   private static void fillHexRing(
      Matrix4f m, float px, float py, float pz,
      float rx, float ry, float rz, float bx, float by, float bz,
      float w, float h, Vector3f[] out
   ) {
      m.transformPosition(px + bx * h, py + by * h, pz + bz * h, out[0]);
      m.transformPosition(px + rx * w + bx * h * 0.35F, py + ry * w + by * h * 0.35F, pz + rz * w + bz * h * 0.35F, out[1]);
      m.transformPosition(px + rx * w * 0.80F - bx * h * 0.55F, py + ry * w * 0.80F - by * h * 0.55F, pz + rz * w * 0.80F - bz * h * 0.55F, out[2]);
      m.transformPosition(px - bx * h * 0.80F, py - by * h * 0.80F, pz - bz * h * 0.80F, out[3]);
      m.transformPosition(px - rx * w * 0.80F - bx * h * 0.55F, py - ry * w * 0.80F - by * h * 0.55F, pz - rz * w * 0.80F - bz * h * 0.55F, out[4]);
      m.transformPosition(px - rx * w + bx * h * 0.35F, py - ry * w + by * h * 0.35F, pz - rz * w + bz * h * 0.35F, out[5]);
   }

   /** 在局部空间两点之间构造封闭四棱尖刺并变换输出。 */
   private int emitLocalSpk(
      BufferBuilder builder, Matrix4f m,
      float bx0, float by0, float bz0, float tx, float ty, float tz,
      float bw, float bh, SpineStyle style, int partType, int rimByte
   ) {
      float dx = tx - bx0, dy = ty - by0, dz = tz - bz0;
      float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
      if (len < 1.0E-5F) {
         return 0;
      }
      float fx = dx / len, fy = dy / len, fz = dz / len;
      float ux = 0.0F, uy = 1.0F, uz = 0.0F;
      if (Math.abs(fy) > 0.92F) {
         uy = 0.0F;
         uz = 1.0F;
      }
      float rx = fy * uz - fz * uy;
      float ry = fz * ux - fx * uz;
      float rz = fx * uy - fy * ux;
      float rl = Mth.sqrt(rx * rx + ry * ry + rz * rz);
      if (rl < 1.0E-5F) {
         rx = 1.0F;
         ry = 0.0F;
         rz = 0.0F;
      } else {
         rx /= rl;
         ry /= rl;
         rz /= rl;
      }
      float nx = ry * fz - rz * fy;
      float ny = rz * fx - rx * fz;
      float nz = rx * fy - ry * fx;

      m.transformPosition(bx0 + rx * bw + nx * bh, by0 + ry * bw + ny * bh, bz0 + rz * bw + nz * bh, this.spkR0[0]);
      m.transformPosition(bx0 - rx * bw + nx * bh, by0 - ry * bw + ny * bh, bz0 - rz * bw + nz * bh, this.spkR0[1]);
      m.transformPosition(bx0 - rx * bw - nx * bh, by0 - ry * bw - ny * bh, bz0 - rz * bw - nz * bh, this.spkR0[2]);
      m.transformPosition(bx0 + rx * bw - nx * bh, by0 + ry * bw - ny * bh, bz0 + rz * bw - nz * bh, this.spkR0[3]);
      m.transformPosition(tx, ty, tz, this.tmpE);

      int verts = 0;
      for (int k = 0; k < 4; k++) {
         int kn = (k + 1) % 4;
         verts += emitFlatTri(builder, this.spkR0[k], this.tmpE, this.spkR0[kn],
            0.0F, 0.0F, 0.5F, 1.0F, 1.0F, 0.0F, style, partType, rimByte);
      }
      verts += emitFlatQuad(builder, this.spkR0[3], this.spkR0[2], this.spkR0[1], this.spkR0[0],
         0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 0.1F, 0.0F, 0.1F, style, partType, rimByte);
      return verts;
   }

   /** 输出局部空间八切面菱晶（用于立体龙瞳与龙息口核）。 */
   private int emitLocalCrystal(BufferBuilder builder, Matrix4f m, SpineStyle style, int partType, int rimByte) {
      m.transformPosition(0.0F, 0.5F, 0.0F, this.tmpA);
      m.transformPosition(0.0F, -0.5F, 0.0F, this.tmpB);
      m.transformPosition(0.28F, 0.0F, 0.0F, this.spkR0[0]);
      m.transformPosition(0.0F, 0.0F, 0.22F, this.spkR0[1]);
      m.transformPosition(-0.28F, 0.0F, 0.0F, this.spkR0[2]);
      m.transformPosition(0.0F, 0.0F, -0.22F, this.spkR0[3]);

      int verts = 0;
      for (int k = 0; k < 4; k++) {
         int kn = (k + 1) % 4;
         verts += emitFlatTri(builder, this.tmpA, this.spkR0[k], this.spkR0[kn], 0.5F, 1.0F, 0.0F, 0.5F, 1.0F, 0.5F, style, partType, rimByte);
         verts += emitFlatTri(builder, this.tmpB, this.spkR0[kn], this.spkR0[k], 0.5F, 0.0F, 1.0F, 0.5F, 0.0F, 0.5F, style, partType, rimByte);
      }
      return verts;
   }

   private int emitFlatQuad(
      BufferBuilder b,
      Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
      float u0, float v0, float u1, float v1, float u2, float v2, float u3, float v3,
      SpineStyle st, int partType, int rimByte
   ) {
      computeTriNormal(p0, p1, p2, this.tmpN);
      emitTri(b, p0, this.tmpN, u0, v0, p1, this.tmpN, u1, v1, p2, this.tmpN, u2, v2, st, partType, rimByte);
      emitTri(b, p0, this.tmpN, u0, v0, p2, this.tmpN, u2, v2, p3, this.tmpN, u3, v3, st, partType, rimByte);
      return 6;
   }

   private int emitFlatTri(
      BufferBuilder b,
      Vector3f p0, Vector3f p1, Vector3f p2,
      float u0, float v0, float u1, float v1, float u2, float v2,
      SpineStyle st, int partType, int rimByte
   ) {
      computeTriNormal(p0, p1, p2, this.tmpN);
      emitTri(b, p0, this.tmpN, u0, v0, p1, this.tmpN, u1, v1, p2, this.tmpN, u2, v2, st, partType, rimByte);
      return 3;
   }

   private static void emitTri(
      BufferBuilder b,
      Vector3f p0, Vector3f n0, float u0, float v0,
      Vector3f p1, Vector3f n1, float u1, float v1,
      Vector3f p2, Vector3f n2, float u2, float v2,
      SpineStyle st, int partType, int rimByte
   ) {
      int r = Mth.clamp(Math.round(st.energy01() * 255.0F), 0, 255);
      int g = Mth.clamp(Math.round(st.formState01() * 255.0F), 0, 255);
      int bl = Mth.clamp(Math.round(st.goldMask01() * 255.0F), 0, 255);
      int a = Mth.clamp(Math.round(st.alpha() * 255.0F), 0, 255);
      int seed = Mth.clamp(st.seedByte(), 0, 255);
      int pulse = Mth.clamp(st.pulseByte(), 0, 255);
      int rim = Mth.clamp(rimByte, 0, 255);

      b.vertex(p0.x, p0.y, p0.z).color(r, g, bl, a).uv(u0, v0).overlayCoords(partType, seed).uv2(pulse, rim).normal(n0.x, n0.y, n0.z).endVertex();
      b.vertex(p1.x, p1.y, p1.z).color(r, g, bl, a).uv(u1, v1).overlayCoords(partType, seed).uv2(pulse, rim).normal(n1.x, n1.y, n1.z).endVertex();
      b.vertex(p2.x, p2.y, p2.z).color(r, g, bl, a).uv(u2, v2).overlayCoords(partType, seed).uv2(pulse, rim).normal(n2.x, n2.y, n2.z).endVertex();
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

   private static void computeTriNormal(Vector3f a, Vector3f b, Vector3f c, Vector3f out) {
      float abx = b.x - a.x, aby = b.y - a.y, abz = b.z - a.z;
      float acx = c.x - a.x, acy = c.y - a.y, acz = c.z - a.z;
      out.set(aby * acz - abz * acy, abz * acx - abx * acz, abx * acy - aby * acx);
      safeNormalize(out, 0.0F, 1.0F, 0.0F);
   }

   private static void safeNormalize(Vector3f v, float fx, float fy, float fz) {
      float lenSq = v.lengthSquared();
      if (lenSq > 1.0E-10F) {
         v.mul(1.0F / Mth.sqrt(lenSq));
      } else {
         v.set(fx, fy, fz);
      }
   }
}
