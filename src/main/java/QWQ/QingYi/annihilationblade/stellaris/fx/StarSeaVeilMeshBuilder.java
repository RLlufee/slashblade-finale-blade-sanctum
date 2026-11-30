package QWQ.QingYi.annihilationblade.stellaris.fx;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 立体体积星海光幕 × 全分辨率骨架白丝 × 3D 星渊蓝宝石棱晶幻影剑 三通道动态 VBO 构网器（Step 3.7 · 零 GC 复用）。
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

   private static final int MAX_U = 28;
   private static final int V_SEGS = 5;
   private static final int DENSE_SAMPLES = 48;

   private final BufferBuilder volBuilder = new BufferBuilder(1 << 20);
   private final BufferBuilder skelBuilder = new BufferBuilder(1 << 19);
   private final BufferBuilder swordBuilder = new BufferBuilder(1 << 19);

   @Nullable private VertexBuffer volumeVbo;
   @Nullable private VertexBuffer skeletonVbo;
   @Nullable private VertexBuffer swordVbo;

   private boolean building;
   private int volVerts;
   private int skelVerts;
   private int swordVerts;
   private int uploadedVolVerts;
   private int uploadedSkelVerts;
   private int uploadedSwordVerts;

   // 预分配零 GC 曲线重采样与曲面放样网格缓冲
   private final Vector3f[] denseA = allocVecArray(DENSE_SAMPLES + 1);
   private final Vector3f[] denseB = allocVecArray(DENSE_SAMPLES + 1);
   private final float[] denseArcA = new float[DENSE_SAMPLES + 1];
   private final float[] denseArcB = new float[DENSE_SAMPLES + 1];
   private final Vector3f[] resampA = allocVecArray(MAX_U + 1);
   private final Vector3f[] resampB = allocVecArray(MAX_U + 1);

   private final Vector3f[][] surfCenter = allocVecGrid(MAX_U + 1, V_SEGS + 1);
   private final Vector3f[][] surfNormal = allocVecGrid(MAX_U + 1, V_SEGS + 1);
   private final Vector3f[][] surfNormalTmp = allocVecGrid(MAX_U + 1, V_SEGS + 1);
   private final Vector3f[][] surfTop = allocVecGrid(MAX_U + 1, V_SEGS + 1);
   private final Vector3f[][] surfBot = allocVecGrid(MAX_U + 1, V_SEGS + 1);

   private final Vector3f[] skelSide = allocVecArray(MAX_U + 1);
   private final Vector3f[] skelSideTmp = allocVecArray(MAX_U + 1);

   // 复用临时向量与四元数
   private final Vector3f tmpDu = new Vector3f();
   private final Vector3f tmpDv = new Vector3f();
   private final Vector3f tmpArchDir = new Vector3f();
   private final Vector3f tmpOutN = new Vector3f();
   private final Vector3f tmpE1 = new Vector3f();
   private final Vector3f tmpE2 = new Vector3f();
   private final Vector3f tmpCross = new Vector3f();
   private final Vector3f tmpTan = new Vector3f();
   private final Vector3f tmpToCam = new Vector3f();
   private final Vector3f tmpP0 = new Vector3f();
   private final Vector3f tmpP1 = new Vector3f();
   private final Vector3f tmpP2 = new Vector3f();
   private final Vector3f tmpP3 = new Vector3f();
   private final Vector3f tmpRight = new Vector3f();
   private final Vector3f tmpUp = new Vector3f();
   private final Vector3f tmpFwd = new Vector3f();
   private final Vector3f tmpBase = new Vector3f();
   private final Vector3f tmpV0 = new Vector3f();
   private final Vector3f tmpV1 = new Vector3f();
   private final Vector3f tmpV2 = new Vector3f();
   private final Vector3f tmpV3 = new Vector3f();
   private final Quaternionf tmpQuat = new Quaternionf();

   private static Vector3f[] allocVecArray(int len) {
      Vector3f[] arr = new Vector3f[len];
      for (int i = 0; i < len; i++) {
         arr[i] = new Vector3f();
      }
      return arr;
   }

   private static Vector3f[][] allocVecGrid(int rows, int cols) {
      Vector3f[][] grid = new Vector3f[rows][cols];
      for (int r = 0; r < rows; r++) {
         for (int c = 0; c < cols; c++) {
            grid[r][c] = new Vector3f();
         }
      }
      return grid;
   }

   public void beginFrame() {
      if (this.building) {
         discardQuiet(this.volBuilder);
         discardQuiet(this.skelBuilder);
         discardQuiet(this.swordBuilder);
         this.building = false;
      }
      this.volBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.skelBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
      this.swordBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
      this.volVerts = 0;
      this.skelVerts = 0;
      this.swordVerts = 0;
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

   /**
    * 向本帧合批追加一面封闭 3D 放样立体星海光幕及其全分辨率 3 股螺旋编织边缘骨架丝（Step 3.8 升级：零新顶点格式 8+7 bit 打包时间轴）。
    *
    * @param archHeight    视觉放样层额外星穹弧拱隆起高度（m，头尾自动归零不偏移实体锚点）
    * @param revealFront   诞生织梭前锋进度（0..1.25）
    * @param dissolveFront 退场噪声烧蚀前锋（0..1）
    * @param ageCycle      归一化生命周期（0..1）
    * @param hasStarKnot   是否带连斩接缝星结脉冲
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
      int modeId,
      float panelSeed,
      boolean drawVolume,
      boolean drawSkeleton
   ) {
      if (!this.building || railAWorld.size() < 2 || railBWorld.size() < 2 || lifeFade <= 0.003F) {
         return;
      }
      int uSegs = Math.max(6, Math.min(MAX_U, uSegsRequested));
      if (!resampleCurve(railAWorld, cameraPos, uSegs, this.denseA, this.denseArcA, this.resampA)) {
         return;
      }
      if (!resampleCurve(railBWorld, cameraPos, uSegs, this.denseB, this.denseArcB, this.resampB)) {
         return;
      }

      // 计算平均跨距与全局星穹弧拱方向（向上与轨面主法线平滑融合，确保横向/竖向光幕都能优雅拱起）
      float spanSum = 0.0F;
      for (int i = 0; i <= uSegs; i++) {
         spanSum += this.resampA[i].distance(this.resampB[i]);
      }
      float avgSpan = spanSum / (float)(uSegs + 1);
      if (avgSpan < 0.08F) {
         return;
      }

      int mid = uSegs / 2;
      this.resampA[uSegs].sub(this.resampA[0], this.tmpDu);
      this.resampB[mid].sub(this.resampA[mid], this.tmpDv);
      this.tmpDu.cross(this.tmpDv, this.tmpArchDir);
      float archLen = this.tmpArchDir.length();
      if (archLen > 1.0E-4F) {
         this.tmpArchDir.div(archLen);
         if (this.tmpArchDir.y < 0.0F) {
            this.tmpArchDir.negate();
         }
         // 融入柔和的向上星穹拱起倾向，避免水平连射时向地下倒拱
         this.tmpArchDir.y += 0.45F;
         this.tmpArchDir.normalize();
      } else {
         this.tmpArchDir.set(0.0F, 1.0F, 0.0F);
      }

      // 为控制轨本身施加主星穹弧拱（84% 由双轨承担，中脊仅 16% 微隆），令双轨星链严丝合缝包裹银河织幕两侧而不脱节！
      if (Math.abs(archHeight) > 0.005F) {
         float railArch = archHeight * 0.84F;
         for (int i = 0; i <= uSegs; i++) {
            float u = i / (float)uSegs;
            float env = (float)Math.sin(Math.PI * u);
            float lift = railArch * env;
            this.resampA[i].fma(lift, this.tmpArchDir);
            this.resampB[i].fma(lift, this.tmpArchDir);
         }
      }

      // 1. 生成全分辨率 3 股螺旋编织边缘骨架丝 + 活跃织梭前锋星头（同步响应诞生前锋与烧蚀退场）
      if (drawSkeleton) {
         // 精致纤细的星轨丝宽度，轻盈勾勒星云银河双轨边界，避免形成粗厚白条抢夺星云主体层次
         float railHalfW = (modeId == 0) ? 0.052F : 0.068F;
         this.appendCameraFilament(this.resampA, uSegs, railHalfW, lifeFade, 0.15F, energyScale, panelSeed, revealFront, dissolveFront);
         this.appendCameraFilament(this.resampB, uSegs, railHalfW, lifeFade, 0.15F, energyScale, fract01(panelSeed + 0.37F), revealFront, dissolveFront);
         // 诞生 0~0.35s 期间在轨首前沿附着炽亮电离织梭星头
         if (revealFront > 0.02F && revealFront < 1.06F) {
            float uHead = clamp01(revealFront);
            float fIdx = uHead * uSegs;
            int idx0 = Math.min(uSegs - 1, (int)Math.floor(fIdx));
            float frac = fIdx - idx0;
            this.resampA[idx0].lerp(this.resampA[idx0 + 1], frac, this.tmpV0);
            this.resampB[idx0].lerp(this.resampB[idx0 + 1], frac, this.tmpV1);
            this.tmpV0.lerp(this.tmpV1, 0.5F, this.tmpV2);
            if (Math.abs(archHeight) > 0.005F) {
               this.tmpV2.fma(archHeight * 0.16F * (float)Math.sin(Math.PI * uHead), this.tmpArchDir);
            }
            float shuttleAmp = lifeFade * (1.0F - Math.max(0.0F, (revealFront - 0.90F) / 0.16F));
            if (shuttleAmp > 0.02F) {
               this.appendCameraCrossFlareRel(this.tmpV2, (modeId == 0) ? 0.48F : 0.78F, shuttleAmp, 1.45F, panelSeed);
            }
         }
      }

      if (!drawVolume) {
         return;
      }

      // 校验顶点数上限（顶面 + 底面 + 4 侧断面）
      int neededVerts = (uSegs * V_SEGS * 2 + (uSegs * 2 + V_SEGS * 2)) * 6;
      if (this.volVerts + neededVerts > MAX_VOL_VERTS) {
         return;
      }

      // 2. 构建中心放样曲面 S(u, v)（中腹叠加 16% 轻柔星穹张力鼓包，绝不顶穿上轨边界）
      float crownArch = archHeight * 0.16F;
      for (int iu = 0; iu <= uSegs; iu++) {
         float u = iu / (float)uSegs;
         float uSin = (float)Math.sin(Math.PI * u);
         for (int iv = 0; iv <= V_SEGS; iv++) {
            float v = iv / (float)V_SEGS;
            float vSin = (float)Math.sin(Math.PI * v);
            this.resampA[iu].lerp(this.resampB[iu], v, this.surfCenter[iu][iv]);
            if (Math.abs(crownArch) > 0.002F) {
               this.surfCenter[iu][iv].fma(crownArch * uSin * vSin, this.tmpArchDir);
            }
         }
      }

      // 3. 计算平滑连续曲面法线 N(u, v)（含跨格符号一致性检查 + 邻域平滑）
      for (int iu = 0; iu <= uSegs; iu++) {
         int uPrev = Math.max(0, iu - 1);
         int uNext = Math.min(uSegs, iu + 1);
         for (int iv = 0; iv <= V_SEGS; iv++) {
            int vPrev = Math.max(0, iv - 1);
            int vNext = Math.min(V_SEGS, iv + 1);
            this.surfCenter[uNext][iv].sub(this.surfCenter[uPrev][iv], this.tmpDu);
            this.surfCenter[iu][vNext].sub(this.surfCenter[iu][vPrev], this.tmpDv);
            this.tmpDu.cross(this.tmpDv, this.surfNormal[iu][iv]);
            float l2 = this.surfNormal[iu][iv].lengthSquared();
            if (l2 > 1.0E-8F) {
               this.surfNormal[iu][iv].mul(1.0F / (float)Math.sqrt(l2));
            } else if (iu > 0) {
               this.surfNormal[iu][iv].set(this.surfNormal[iu - 1][iv]);
            } else if (iv > 0) {
               this.surfNormal[iu][iv].set(this.surfNormal[iu][iv - 1]);
            } else {
               this.surfNormal[iu][iv].set(this.tmpArchDir);
            }
            if (iv > 0 && this.surfNormal[iu][iv].dot(this.surfNormal[iu][iv - 1]) < 0.0F) {
               this.surfNormal[iu][iv].negate();
            } else if (iv == 0 && iu > 0 && this.surfNormal[iu][0].dot(this.surfNormal[iu - 1][0]) < 0.0F) {
               this.surfNormal[iu][0].negate();
            }
         }
      }

      // 轻度法线平滑防折角尖刺
      for (int iu = 0; iu <= uSegs; iu++) {
         for (int iv = 0; iv <= V_SEGS; iv++) {
            this.surfNormalTmp[iu][iv].set(this.surfNormal[iu][iv]);
         }
      }
      for (int iu = 1; iu < uSegs; iu++) {
         for (int iv = 0; iv <= V_SEGS; iv++) {
            Vector3f n = this.surfNormal[iu][iv];
            n.set(this.surfNormalTmp[iu][iv]).mul(0.50F)
               .fma(0.25F, this.surfNormalTmp[iu - 1][iv])
               .fma(0.25F, this.surfNormalTmp[iu + 1][iv]);
            float l2 = n.lengthSquared();
            if (l2 > 1.0E-8F) {
               n.mul(1.0F / (float)Math.sqrt(l2));
            }
         }
      }

      // 4. 沿 ±h(u, v) * N(u, v) 挤出流线纺锤/星翼扁透镜 3D 体积壳：
      //    中腹保持丰满 1.1~1.8m 立体体积厚度（绕行/穿行沉浸感拉满），向首尾 u=0/1 与两侧 v=0/1 平滑收薄，
      //    彻底根除钝厚方砖端头与 1m 高塑料侧墙，同时保留极薄闭合拓扑保证 Far-Face-Only 穿行零破面！
      float safeHalfThick = Math.max(0.08F, Math.min(1.80F, halfThickness));
      float maxChord = Math.min(11.5F, Math.max(safeHalfThick * 4.8F, Math.min(avgSpan * 0.90F, safeHalfThick * 6.8F)));
      for (int iu = 0; iu <= uSegs; iu++) {
         float u = iu / (float)uSegs;
         float uThickEnv = 0.06F + 0.94F * (float)Math.pow(Math.sin(Math.PI * u), 0.78);
         for (int iv = 0; iv <= V_SEGS; iv++) {
            float v = iv / (float)V_SEGS;
            float vThickEnv = 0.08F + 0.92F * (float)Math.pow(Math.sin(Math.PI * v), 0.72);
            float h = safeHalfThick * uThickEnv * vThickEnv;
            Vector3f c = this.surfCenter[iu][iv];
            Vector3f n = this.surfNormal[iu][iv];
            this.surfTop[iu][iv].set(c).fma(h, n);
            this.surfBot[iu][iv].set(c).fma(-h, n);
         }
      }

      // Step 3.8 零新增顶点格式 8+7 bit 紧凑打包（严格 <= 32767 正短整型，零符号位溢出）
      int uv1x = (modeId & 15) | (encode8(panelSeed) << 4) | (hasStarKnot ? (1 << 12) : 0);
      int uv1y = encode8(safeHalfThick / 1.80F) | (encode7(revealFront / 1.25F) << 8);
      int uv2x = encode8(avgSpan / 48.0F)       | (encode7(dissolveFront) << 8);
      int uv2y = encode8(maxChord / 12.0F)      | (encode7(ageCycle) << 8);
      float cr = clamp01(lifeFade);
      float cg = clamp01(energyScale * 0.5F);
      float cb = clamp01(collapseWave);

      // 5a. 顶面 (+N) 与 底面 (-N)
      for (int iu = 0; iu < uSegs; iu++) {
         float u0 = iu / (float)uSegs;
         float u1 = (iu + 1) / (float)uSegs;
         for (int iv = 0; iv < V_SEGS; iv++) {
            float v0 = iv / (float)V_SEGS;
            float v1 = (iv + 1) / (float)V_SEGS;

            // 顶面外法线 = +surfNormal
            this.tmpOutN.set(this.surfNormal[iu][iv]).add(this.surfNormal[iu + 1][iv])
               .add(this.surfNormal[iu + 1][iv + 1]).add(this.surfNormal[iu][iv + 1]);
            normalizeSafe(this.tmpOutN, this.surfNormal[iu][iv]);
            emitOrientedQuad(
               this.volBuilder,
               this.surfTop[iu][iv], this.surfTop[iu + 1][iv], this.surfTop[iu + 1][iv + 1], this.surfTop[iu][iv + 1],
               u0, v0, u1, v0, u1, v1, u0, v1,
               this.tmpOutN, cr, cg, cb, 0.0F, uv1x, uv1y, uv2x, uv2y
            );

            // 底面外法线 = -surfNormal
            this.tmpOutN.negate();
            emitOrientedQuad(
               this.volBuilder,
               this.surfBot[iu][iv], this.surfBot[iu][iv + 1], this.surfBot[iu + 1][iv + 1], this.surfBot[iu + 1][iv],
               u0, v0, u0, v1, u1, v1, u1, v0,
               this.tmpOutN, cr, cg, cb, 0.0F, uv1x, uv1y, uv2x, uv2y
            );
            this.volVerts += 12;
         }
      }

      // 5b. 侧断面 v = 0 与 v = 1（清晰呈现 3D 截面厚度纵深）
      for (int iu = 0; iu < uSegs; iu++) {
         float u0 = iu / (float)uSegs;
         float u1 = (iu + 1) / (float)uSegs;

         // v = 0 断面外法线指向 surfCenter[iu][0] - surfCenter[iu][1]
         this.surfCenter[iu][0].sub(this.surfCenter[iu][1], this.tmpOutN);
         normalizeSafe(this.tmpOutN, this.tmpArchDir);
         emitOrientedQuad(
            this.volBuilder,
            this.surfBot[iu][0], this.surfBot[iu + 1][0], this.surfTop[iu + 1][0], this.surfTop[iu][0],
            u0, 0.0F, u1, 0.0F, u1, 0.0F, u0, 0.0F,
            this.tmpOutN, cr, cg, cb, 1.0F, uv1x, uv1y, uv2x, uv2y
         );

         // v = 1 断面外法线指向 surfCenter[iu][V_SEGS] - surfCenter[iu][V_SEGS - 1]
         this.surfCenter[iu][V_SEGS].sub(this.surfCenter[iu][V_SEGS - 1], this.tmpOutN);
         normalizeSafe(this.tmpOutN, this.tmpArchDir);
         emitOrientedQuad(
            this.volBuilder,
            this.surfTop[iu][V_SEGS], this.surfTop[iu + 1][V_SEGS], this.surfBot[iu + 1][V_SEGS], this.surfBot[iu][V_SEGS],
            u0, 1.0F, u1, 1.0F, u1, 1.0F, u0, 1.0F,
            this.tmpOutN, cr, cg, cb, 1.0F, uv1x, uv1y, uv2x, uv2y
         );
         this.volVerts += 12;
      }

      // 5c. 首尾端面 u = 0 与 u = uSegs（完全封闭 3D 体积盒）
      for (int iv = 0; iv < V_SEGS; iv++) {
         float v0 = iv / (float)V_SEGS;
         float v1 = (iv + 1) / (float)V_SEGS;

         // u = 0 端面外法线指向 surfCenter[0][iv] - surfCenter[1][iv]
         this.surfCenter[0][iv].sub(this.surfCenter[1][iv], this.tmpOutN);
         normalizeSafe(this.tmpOutN, this.tmpArchDir);
         emitOrientedQuad(
            this.volBuilder,
            this.surfTop[0][iv], this.surfTop[0][iv + 1], this.surfBot[0][iv + 1], this.surfBot[0][iv],
            0.0F, v0, 0.0F, v1, 0.0F, v1, 0.0F, v0,
            this.tmpOutN, cr, cg, cb, 1.0F, uv1x, uv1y, uv2x, uv2y
         );

         // u = uSegs 端面外法线指向 surfCenter[uSegs][iv] - surfCenter[uSegs - 1][iv]
         this.surfCenter[uSegs][iv].sub(this.surfCenter[uSegs - 1][iv], this.tmpOutN);
         normalizeSafe(this.tmpOutN, this.tmpArchDir);
         emitOrientedQuad(
            this.volBuilder,
            this.surfBot[uSegs][iv], this.surfBot[uSegs][iv + 1], this.surfTop[uSegs][iv + 1], this.surfTop[uSegs][iv],
            1.0F, v0, 1.0F, v1, 1.0F, v1, 1.0F, v0,
            this.tmpOutN, cr, cg, cb, 1.0F, uv1x, uv1y, uv2x, uv2y
         );
         this.volVerts += 12;
      }
   }

   /** 为单条活跃幻影剑轨迹独立追加全分辨率星白飞轨丝（尚未配对成幕的孤剑也同样瑰丽锐利）。 */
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

   /** 模式 A 连斩接缝处的全分辨率十字「星结」闪光（style=0.90，针尖核心免膝盖直穿 Bloom 与星芒）。 */
   public void appendStarKnotFlare(
      Vec3 cameraPos,
      Vec3 worldPos,
      float radius,
      float strength,
      float energyScale,
      float seed
   ) {
      if (!this.building || strength <= 0.005F || radius <= 0.02F) {
         return;
      }
      this.tmpV2.set(
         (float)(worldPos.x - cameraPos.x),
         (float)(worldPos.y - cameraPos.y),
         (float)(worldPos.z - cameraPos.z)
      );
      this.appendCameraCrossFlareRel(this.tmpV2, radius, strength, energyScale, seed);
   }

   /** 在相对相机坐标处追加面向相机的双交叉十字星芒片（供连斩星结与织梭星头复用）。 */
   private void appendCameraCrossFlareRel(Vector3f centerRel, float radius, float strength, float energyScale, float seed) {
      if (this.skelVerts + 12 > MAX_SKEL_VERTS) {
         return;
      }
      this.tmpToCam.set(-centerRel.x, -centerRel.y, -centerRel.z);
      float len2 = this.tmpToCam.lengthSquared();
      if (len2 < 1.0E-6F) {
         return;
      }
      float dist = (float)Math.sqrt(len2);
      this.tmpToCam.div(dist);
      Vector3f worldUp = Math.abs(this.tmpToCam.y) > 0.92F ? this.tmpE1.set(1.0F, 0.0F, 0.0F) : this.tmpE1.set(0.0F, 1.0F, 0.0F);
      worldUp.cross(this.tmpToCam, this.tmpRight);
      normalizeSafe(this.tmpRight, this.tmpE1.set(1.0F, 0.0F, 0.0F));
      this.tmpToCam.cross(this.tmpRight, this.tmpUp);
      normalizeSafe(this.tmpUp, this.tmpE2.set(0.0F, 1.0F, 0.0F));

      float r = Math.max(radius, dist * 0.012F);
      float cr = clamp01(strength);
      float cg = 0.90F; // Style D：高对比十字星结 / 织梭核
      float cb = clamp01(energyScale * 0.5F);
      float ca = clamp01(seed);

      // 主十字星芒片（正交面）
      this.tmpP0.set(centerRel).fma(-r, this.tmpRight).fma(-r, this.tmpUp);
      this.tmpP1.set(centerRel).fma( r, this.tmpRight).fma(-r, this.tmpUp);
      this.tmpP2.set(centerRel).fma( r, this.tmpRight).fma( r, this.tmpUp);
      this.tmpP3.set(centerRel).fma(-r, this.tmpRight).fma( r, this.tmpUp);
      putSkelQuad(this.tmpP0, this.tmpP1, this.tmpP2, this.tmpP3, cr, cg, cb, ca);

      // 45° 对角伴生副星芒片（半径 0.72x，构成 8 芒钻石闪辉）
      float r2 = r * 0.72F * 0.70710677F;
      this.tmpE1.set(this.tmpRight).add(this.tmpUp);
      this.tmpE2.set(this.tmpUp).sub(this.tmpRight);
      this.tmpP0.set(centerRel).fma(-r2, this.tmpE1).fma(-r2, this.tmpE2);
      this.tmpP1.set(centerRel).fma( r2, this.tmpE1).fma(-r2, this.tmpE2);
      this.tmpP2.set(centerRel).fma( r2, this.tmpE1).fma( r2, this.tmpE2);
      this.tmpP3.set(centerRel).fma(-r2, this.tmpE1).fma( r2, this.tmpE2);
      putSkelQuad(this.tmpP0, this.tmpP1, this.tmpP2, this.tmpP3, cr * 0.72F, cg, cb, fract01(seed + 0.5F));
   }

   /** 模式 B 幻影剑命中实体/方块瞬间的 3D 扩张电离冲击环（style=0.70，严格垂直于剑体飞行轴展开）。 */
   public void appendImpactShockRing(
      Vec3 cameraPos,
      Vec3 worldPos,
      Vec3 axisDir,
      float progress01,
      float maxRadius,
      float energyScale,
      float seed
   ) {
      int segs = 20;
      if (!this.building || progress01 < 0.0F || progress01 > 1.0F || this.skelVerts + segs * 6 > MAX_SKEL_VERTS) {
         return;
      }
      this.tmpBase.set(
         (float)(worldPos.x - cameraPos.x),
         (float)(worldPos.y - cameraPos.y),
         (float)(worldPos.z - cameraPos.z)
      );
      this.tmpFwd.set((float)axisDir.x, (float)axisDir.y, (float)axisDir.z);
      normalizeSafe(this.tmpFwd, this.tmpE1.set(0.0F, 1.0F, 0.0F));
      Vector3f refUp = Math.abs(this.tmpFwd.y) > 0.92F ? this.tmpE1.set(1.0F, 0.0F, 0.0F) : this.tmpE1.set(0.0F, 1.0F, 0.0F);
      refUp.cross(this.tmpFwd, this.tmpRight);
      normalizeSafe(this.tmpRight, this.tmpE1.set(1.0F, 0.0F, 0.0F));
      this.tmpFwd.cross(this.tmpRight, this.tmpUp);
      normalizeSafe(this.tmpUp, this.tmpE2.set(0.0F, 1.0F, 0.0F));

      // 爆发式快速扩径（ease-out cubic），随后边缘收细并平滑衰减
      float ease = 1.0F - (1.0F - progress01) * (1.0F - progress01) * (1.0F - progress01);
      float outerR = 0.22F + (maxRadius - 0.22F) * ease;
      float bandW = Math.max(0.08F, (0.32F - 0.20F * ease) * maxRadius * 0.55F);
      float innerR = Math.max(0.03F, outerR - bandW);
      float fade = (1.0F - progress01) * (1.0F - progress01 * 0.45F);

      float cr = clamp01(fade);
      float cg = 0.70F; // Style C：命中双层电离冲击环
      float cb = clamp01(energyScale * 0.5F);
      float ca = clamp01(seed);

      for (int i = 0; i < segs; i++) {
         float u0 = i / (float)segs;
         float u1 = (i + 1) / (float)segs;
         float a0 = u0 * 6.2831853F;
         float a1 = u1 * 6.2831853F;
         float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
         float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);

         this.tmpP0.set(this.tmpBase).fma(innerR * c0, this.tmpRight).fma(innerR * s0, this.tmpUp);
         this.tmpP1.set(this.tmpBase).fma(outerR * c0, this.tmpRight).fma(outerR * s0, this.tmpUp);
         this.tmpP2.set(this.tmpBase).fma(outerR * c1, this.tmpRight).fma(outerR * s1, this.tmpUp);
         this.tmpP3.set(this.tmpBase).fma(innerR * c1, this.tmpRight).fma(innerR * s1, this.tmpUp);

         putSkelVert(this.tmpP0, cr, cg, cb, ca, u0, 0.0F);
         putSkelVert(this.tmpP1, cr, cg, cb, ca, u0, 1.0F);
         putSkelVert(this.tmpP2, cr, cg, cb, ca, u1, 1.0F);
         putSkelVert(this.tmpP0, cr, cg, cb, ca, u0, 0.0F);
         putSkelVert(this.tmpP2, cr, cg, cb, ca, u1, 1.0F);
         putSkelVert(this.tmpP3, cr, cg, cb, ca, u1, 0.0F);
      }
      this.skelVerts += segs * 6;
   }

   /**
    * 构筑一柄 3D 星渊蓝宝石棱晶幻影剑（8 面钻石切割剑身 + 天文星金双叉立体护手 + 旋转微星环 + 剑芯星核）
    * 并在飞行态同步于 {@code skeletonVbo} 附加破空光锥与细长星轨尾针。
    * <p>
    * 姿态四元数严格对齐 SlashBlade {@code SummonedSwordRenderer}（局部 {@code +Z} 指向剑尖飞行方向）。
    */
   public void appendCosmicPrismSword(
      Vec3 cameraPos,
      Vec3 worldPos,
      float yRotDeg,
      float xRotDeg,
      float rollDeg,
      boolean hasHitEntity,
      float hitEntityYRotDeg,
      float offsetYawDeg,
      float stateVal,
      float alpha,
      float energyScale,
      float seed,
      float timeSec
   ) {
      if (!this.building || alpha <= 0.005F) {
         return;
      }
      // 估需顶点数：剑身 20 三角 + 护手双叉 16 三角 + 微环 24 三角 + 星核 8 三角 ≈ 204 顶点
      if (this.swordVerts + 240 > MAX_SWORD_VERTS) {
         return;
      }

      // 精确复刻 SummonedSwordRenderer 旋转顺序（使 +Z 严格指向飞行/穿刺方向）
      float deg = (float)(Math.PI / 180.0);
      this.tmpQuat.identity();
      if (hasHitEntity) {
         this.tmpQuat.rotateY(-(hitEntityYRotDeg - 90.0F) * deg);
         this.tmpQuat.rotateY(-offsetYawDeg * deg);
      } else {
         this.tmpQuat.rotateY((yRotDeg - 90.0F) * deg);
      }
      this.tmpQuat.rotateZ(xRotDeg * deg);
      this.tmpQuat.rotateX(rollDeg * deg);
      this.tmpQuat.rotateY(90.0F * deg);

      this.tmpRight.set(1.0F, 0.0F, 0.0F).rotate(this.tmpQuat);
      this.tmpUp.set(0.0F, 1.0F, 0.0F).rotate(this.tmpQuat);
      this.tmpFwd.set(0.0F, 0.0F, 1.0F).rotate(this.tmpQuat);

      this.tmpBase.set(
         (float)(worldPos.x - cameraPos.x),
         (float)(worldPos.y - cameraPos.y),
         (float)(worldPos.z - cameraPos.z)
      );
      if (hasHitEntity) {
         // 对齐原版 scale=0.0075 * translate(0, 0, -100) = -0.75m 嵌入退距
         this.tmpBase.fma(-0.75F, this.tmpFwd);
      }

      int seedEnc = encode01(seed);
      int stateEnc = encode01(stateVal);
      int engEnc = encode01(energyScale * 0.5F);
      float a = clamp01(alpha);

      // ── 1. 8 面钻石切割星渊蓝宝石棱晶剑身（局部 Z: 剑格 +0.02 → 中脊 +0.58 → 剑尖 +1.28；剑尾 -0.34） ──
      float zPommel = -0.34F;
      float zGuard  =  0.02F;
      float zMid    =  0.56F;
      float zTip    =  1.28F;

      // 截面宽度 (right) 与脊厚 (up)
      float wGuard = 0.072F, hGuard = 0.030F;
      float wMid   = 0.088F, hMid   = 0.036F;

      Vector3f pTip    = swordLocal(0.0F, 0.0F, zTip, new Vector3f());
      Vector3f pPommel = swordLocal(0.0F, 0.0F, zPommel, new Vector3f());

      Vector3f gR = swordLocal( wGuard,  0.0F,   zGuard, new Vector3f());
      Vector3f gL = swordLocal(-wGuard,  0.0F,   zGuard, new Vector3f());
      Vector3f gU = swordLocal( 0.0F,    hGuard, zGuard, new Vector3f());
      Vector3f gD = swordLocal( 0.0F,   -hGuard, zGuard, new Vector3f());

      Vector3f mR = swordLocal( wMid,  0.0F, zMid, new Vector3f());
      Vector3f mL = swordLocal(-wMid,  0.0F, zMid, new Vector3f());
      Vector3f mU = swordLocal( 0.0F,  hMid, zMid, new Vector3f());
      Vector3f mD = swordLocal( 0.0F, -hMid, zMid, new Vector3f());

      Vector3f bladeCenter = swordLocal(0.0F, 0.0F, 0.48F, new Vector3f());

      // 前段剑尖四面尖锥（mid → tip）
      emitSwordFacet(mR, mU, pTip, bladeCenter, 0.52F, 0.25F, 0.52F, 0.50F, 1.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mU, mL, pTip, bladeCenter, 0.52F, 0.50F, 0.52F, 0.75F, 1.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mL, mD, pTip, bladeCenter, 0.52F, 0.75F, 0.52F, 1.00F, 1.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mD, mR, pTip, bladeCenter, 0.52F, 0.00F, 0.52F, 0.25F, 1.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);

      // 中段四棱柱切面（guard → mid）
      emitSwordQuadFacet(gR, gU, mU, mR, bladeCenter, 0.16F, 0.52F, 0.0F, 0.25F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordQuadFacet(gU, gL, mL, mU, bladeCenter, 0.16F, 0.52F, 0.25F, 0.50F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordQuadFacet(gL, gD, mD, mL, bladeCenter, 0.16F, 0.52F, 0.50F, 0.75F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordQuadFacet(gD, gR, mR, mD, bladeCenter, 0.16F, 0.52F, 0.75F, 1.00F, a, 0, seedEnc, stateEnc, engEnc);

      // 剑尾菱锥（guard → pommel）
      Vector3f hiltCenter = swordLocal(0.0F, 0.0F, -0.14F, new Vector3f());
      emitSwordFacet(gU, gR, pPommel, hiltCenter, 0.16F, 0.25F, 0.16F, 0.00F, 0.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordFacet(gL, gU, pPommel, hiltCenter, 0.16F, 0.50F, 0.16F, 0.25F, 0.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordFacet(gD, gL, pPommel, hiltCenter, 0.16F, 0.75F, 0.16F, 0.50F, 0.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordFacet(gR, gD, pPommel, hiltCenter, 0.16F, 1.00F, 0.16F, 0.75F, 0.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);

      // ── 2. 天文星金双叉立体护手（左右翼角前掠） ──
      Vector3f guardCenter = swordLocal(0.0F, 0.0F, zGuard, new Vector3f());
      for (int side = -1; side <= 1; side += 2) {
         float sx = side;
         Vector3f rootF = swordLocal(sx * 0.045F, 0.0F, zGuard + 0.055F, new Vector3f());
         Vector3f rootB = swordLocal(sx * 0.045F, 0.0F, zGuard - 0.045F, new Vector3f());
         Vector3f rootU = swordLocal(sx * 0.045F, 0.036F, zGuard + 0.005F, new Vector3f());
         Vector3f rootD = swordLocal(sx * 0.045F, -0.036F, zGuard + 0.005F, new Vector3f());
         Vector3f wingTip = swordLocal(sx * 0.265F, 0.0F, zGuard + 0.135F, new Vector3f());
         emitSwordFacet(rootF, rootU, wingTip, guardCenter, 0.2F, 0.2F, 0.3F, 0.8F, 0.9F, 0.5F, a, 1, seedEnc, stateEnc, engEnc);
         emitSwordFacet(rootU, rootB, wingTip, guardCenter, 0.2F, 0.2F, 0.3F, 0.8F, 0.9F, 0.5F, a, 1, seedEnc, stateEnc, engEnc);
         emitSwordFacet(rootB, rootD, wingTip, guardCenter, 0.2F, 0.2F, 0.3F, 0.8F, 0.9F, 0.5F, a, 1, seedEnc, stateEnc, engEnc);
         emitSwordFacet(rootD, rootF, wingTip, guardCenter, 0.2F, 0.2F, 0.3F, 0.8F, 0.9F, 0.5F, a, 1, seedEnc, stateEnc, engEnc);
      }

      // ── 3. 剑格旋转天文星金微星环（12 段双面薄星环，绕剑身纵轴自旋） ──
      int ringSegs = 12;
      float ringSpin = timeSec * (2.6F + stateVal * 3.8F) + seed * 6.2831853F;
      float rIn = 0.155F;
      float rOut = 0.195F;
      float zRing = zGuard - 0.025F;
      for (int i = 0; i < ringSegs; i++) {
         float a0 = ringSpin + (i / (float)ringSegs) * 6.2831853F;
         float a1 = ringSpin + ((i + 1) / (float)ringSegs) * 6.2831853F;
         float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
         float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
         swordLocal(c0 * rIn, s0 * rIn, zRing, this.tmpV0);
         swordLocal(c0 * rOut, s0 * rOut, zRing, this.tmpV1);
         swordLocal(c1 * rOut, s1 * rOut, zRing, this.tmpV2);
         swordLocal(c1 * rIn, s1 * rIn, zRing, this.tmpV3);
         float u0 = i / (float)ringSegs;
         float u1 = (i + 1) / (float)ringSegs;
         emitOrientedQuad(
            this.swordBuilder,
            this.tmpV0, this.tmpV1, this.tmpV2, this.tmpV3,
            u0, 0.0F, u0, 1.0F, u1, 1.0F, u1, 0.0F,
            this.tmpFwd, 0.5F, 0.5F, 0.5F, a, 1, seedEnc, stateEnc, engEnc
         );
         this.tmpOutN.set(this.tmpFwd).negate();
         emitOrientedQuad(
            this.swordBuilder,
            this.tmpV0, this.tmpV3, this.tmpV2, this.tmpV1,
            u0, 0.0F, u1, 0.0F, u1, 1.0F, u0, 1.0F,
            this.tmpOutN, 0.5F, 0.5F, 0.5F, a, 1, seedEnc, stateEnc, engEnc
         );
         this.swordVerts += 12;
      }

      // ── 4. 剑格炽白星核（八面菱钻） ──
      float coreR = 0.056F;
      Vector3f cF = swordLocal(0.0F, 0.0F, zGuard + coreR * 1.4F, new Vector3f());
      Vector3f cB = swordLocal(0.0F, 0.0F, zGuard - coreR * 1.4F, new Vector3f());
      Vector3f cR = swordLocal(coreR, 0.0F, zGuard, new Vector3f());
      Vector3f cL = swordLocal(-coreR, 0.0F, zGuard, new Vector3f());
      Vector3f cU = swordLocal(0.0F, coreR, zGuard, new Vector3f());
      Vector3f cD = swordLocal(0.0F, -coreR, zGuard, new Vector3f());
      emitSwordFacet(cR, cU, cF, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 1.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(cU, cL, cF, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 1.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(cL, cD, cF, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 1.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(cD, cR, cF, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 1.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(cU, cR, cB, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 0.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(cL, cU, cB, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 0.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(cD, cL, cB, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 0.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(cR, cD, cB, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 0.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);

      // ── 5. 飞行态破空锥光与剑尖尾针（全分辨率 skeletonVbo, style = 0.85） ──
      if (stateVal > 0.25F && stateVal < 0.78F && this.skelVerts + 36 <= MAX_SKEL_VERTS) {
         // 破空十字光翼（沿剑身两侧交叉两片，任意视角都能看到锐利破空激波锥）
         float coneBack = -0.78F;
         float coneFront = 1.48F;
         float coneHalfW = 0.24F;
         float cr = a;
         float cg = 0.50F; // Style B：幻影剑破空光锥
         float cb = clamp01(energyScale * 0.62F);
         float ca = clamp01(seed);

         // 平面 1（沿 right）
         swordLocal(-coneHalfW, 0.0F, coneBack, this.tmpV0);
         swordLocal( coneHalfW, 0.0F, coneBack, this.tmpV1);
         swordLocal( coneHalfW * 0.28F, 0.0F, coneFront, this.tmpV2);
         swordLocal(-coneHalfW * 0.28F, 0.0F, coneFront, this.tmpV3);
         putSkelQuad(this.tmpV0, this.tmpV1, this.tmpV2, this.tmpV3, cr, cg, cb, ca);

         // 平面 2（沿 up）
         swordLocal(0.0F, -coneHalfW, coneBack, this.tmpV0);
         swordLocal(0.0F,  coneHalfW, coneBack, this.tmpV1);
         swordLocal(0.0F,  coneHalfW * 0.28F, coneFront, this.tmpV2);
         swordLocal(0.0F, -coneHalfW * 0.28F, coneFront, this.tmpV3);
         putSkelQuad(this.tmpV0, this.tmpV1, this.tmpV2, this.tmpV3, cr, cg, cb, ca);
      }
   }

   private Vector3f swordLocal(float lx, float ly, float lz, Vector3f out) {
      return out.set(this.tmpBase)
         .fma(lx, this.tmpRight)
         .fma(ly, this.tmpUp)
         .fma(lz, this.tmpFwd);
   }

   private void emitSwordFacet(
      Vector3f a, Vector3f b, Vector3f c, Vector3f interiorCenter,
      float uA, float vA, float uB, float vB, float uC, float vC,
      float alpha, int partType, int seedEnc, int stateEnc, int engEnc
   ) {
      // 计算几何中心朝外方向向量，确保严格朝外 CCW
      this.tmpOutN.set(a).add(b).add(c).mul(1.0F / 3.0F).sub(interiorCenter);
      this.tmpE1.set(b).sub(a);
      this.tmpE2.set(c).sub(a);
      this.tmpE1.cross(this.tmpE2, this.tmpCross);
      boolean flip = this.tmpCross.dot(this.tmpOutN) < 0.0F;
      if (flip) {
         this.tmpCross.negate();
      }
      normalizeSafe(this.tmpCross, this.tmpOutN);

      if (!flip) {
         putEntityVert(this.swordBuilder, a, 1.0F, 0.0F, 0.0F, alpha, uA, vA, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
         putEntityVert(this.swordBuilder, b, 0.0F, 1.0F, 0.0F, alpha, uB, vB, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
         putEntityVert(this.swordBuilder, c, 0.0F, 0.0F, 1.0F, alpha, uC, vC, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
      } else {
         putEntityVert(this.swordBuilder, a, 1.0F, 0.0F, 0.0F, alpha, uA, vA, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
         putEntityVert(this.swordBuilder, c, 0.0F, 0.0F, 1.0F, alpha, uC, vC, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
         putEntityVert(this.swordBuilder, b, 0.0F, 1.0F, 0.0F, alpha, uB, vB, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
      }
      this.swordVerts += 3;
   }

   private void emitSwordQuadFacet(
      Vector3f a, Vector3f b, Vector3f c, Vector3f d, Vector3f interiorCenter,
      float u0, float u1, float v0, float v1,
      float alpha, int partType, int seedEnc, int stateEnc, int engEnc
   ) {
      // 四边形拆为双三角，设置对角边重心权重 = 1.0 避免内部对角线被画成硬棱线，仅保留外侧 4 条宝石刀锋棱线！
      this.tmpOutN.set(a).add(b).add(c).add(d).mul(0.25F).sub(interiorCenter);
      this.tmpE1.set(b).sub(a);
      this.tmpE2.set(c).sub(a);
      this.tmpE1.cross(this.tmpE2, this.tmpCross);
      boolean flip = this.tmpCross.dot(this.tmpOutN) < 0.0F;
      if (flip) {
         this.tmpCross.negate();
      }
      normalizeSafe(this.tmpCross, this.tmpOutN);

      if (!flip) {
         putEntityVert(this.swordBuilder, a, 1.0F, 0.0F, 0.9F, alpha, u0, v0, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
         putEntityVert(this.swordBuilder, b, 0.0F, 1.0F, 0.0F, alpha, u0, v1, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
         putEntityVert(this.swordBuilder, c, 0.9F, 0.0F, 1.0F, alpha, u1, v1, partType, seedEnc, stateEnc, engEnc, this.tmpCross);

         putEntityVert(this.swordBuilder, a, 1.0F, 0.0F, 0.9F, alpha, u0, v0, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
         putEntityVert(this.swordBuilder, c, 0.9F, 0.0F, 1.0F, alpha, u1, v1, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
         putEntityVert(this.swordBuilder, d, 0.0F, 1.0F, 0.0F, alpha, u1, v0, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
      } else {
         putEntityVert(this.swordBuilder, a, 1.0F, 0.0F, 0.9F, alpha, u0, v0, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
         putEntityVert(this.swordBuilder, c, 0.9F, 0.0F, 1.0F, alpha, u1, v1, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
         putEntityVert(this.swordBuilder, b, 0.0F, 1.0F, 0.0F, alpha, u0, v1, partType, seedEnc, stateEnc, engEnc, this.tmpCross);

         putEntityVert(this.swordBuilder, a, 1.0F, 0.0F, 0.9F, alpha, u0, v0, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
         putEntityVert(this.swordBuilder, d, 0.0F, 1.0F, 0.0F, alpha, u1, v0, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
         putEntityVert(this.swordBuilder, c, 0.9F, 0.0F, 1.0F, alpha, u1, v1, partType, seedEnc, stateEnc, engEnc, this.tmpCross);
      }
      this.swordVerts += 6;
   }

   /** 沿已重采样的相对相机曲线挤出面向相机的全分辨率 3 股螺旋骨架光丝（响应织梭前锋截断与烧蚀退场）。 */
   private void appendCameraFilament(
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

         // 远距轻微角补偿，防止 50 格外的细骨架白丝亚像素消失
         float dist0 = Math.max(1.0F, spineRel[i].length());
         float dist1 = Math.max(1.0F, spineRel[i + 1].length());
         hw0 = Math.max(hw0, dist0 * 0.0028F);
         hw1 = Math.max(hw1, dist1 * 0.0028F);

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

   private void putSkelQuad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, float cr, float cg, float cb, float ca) {
      putSkelVert(a, cr, cg, cb, ca, 0.0F, 0.0F);
      putSkelVert(b, cr, cg, cb, ca, 0.0F, 1.0F);
      putSkelVert(c, cr, cg, cb, ca, 1.0F, 1.0F);
      putSkelVert(a, cr, cg, cb, ca, 0.0F, 0.0F);
      putSkelVert(c, cr, cg, cb, ca, 1.0F, 1.0F);
      putSkelVert(d, cr, cg, cb, ca, 1.0F, 0.0F);
      this.skelVerts += 6;
   }

   private void putSkelVert(Vector3f p, float r, float g, float b, float a, float u, float v) {
      this.skelBuilder.vertex(p.x, p.y, p.z).color(r, g, b, a).uv(u, v).endVertex();
   }

   /** 结束本帧三通道构网并分别上传至动态 VBO（零泄漏安全回收空缓冲）。 */
   public boolean uploadFrame() {
      if (!this.building) {
         return this.hasAnyUploaded();
      }
      this.building = false;
      RenderSystem.assertOnRenderThread();

      this.uploadedVolVerts = uploadOne(this.volBuilder, this.volVerts, true);
      this.uploadedSkelVerts = uploadOne(this.skelBuilder, this.skelVerts, false, true);
      this.uploadedSwordVerts = uploadOne(this.swordBuilder, this.swordVerts, false, false);
      return this.hasAnyUploaded();
   }

   private int uploadOne(BufferBuilder builder, int count, boolean isVol) {
      return uploadOne(builder, count, isVol, false);
   }

   private int uploadOne(BufferBuilder builder, int count, boolean isVol, boolean isSkel) {
      BufferBuilder.RenderedBuffer rb = builder.endOrDiscardIfEmpty();
      if (rb == null || count <= 0) {
         if (rb != null) {
            rb.release();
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

   public void destroy() {
      if (this.building) {
         discardQuiet(this.volBuilder);
         discardQuiet(this.skelBuilder);
         discardQuiet(this.swordBuilder);
         this.building = false;
      }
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
   }

   /** 自动外法线 CCW 绕序校准四边形写入（保障 GL_FRONT 正面剔除下 100% 精准命中远侧背面）。 */
   private void emitOrientedQuad(
      BufferBuilder builder,
      Vector3f a, Vector3f b, Vector3f c, Vector3f d,
      float uA, float vA, float uB, float vB, float uC, float vC, float uD, float vD,
      Vector3f outwardNormal,
      float r, float g, float bCol, float aCol,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      this.tmpE1.set(b).sub(a);
      this.tmpE2.set(c).sub(a);
      this.tmpE1.cross(this.tmpE2, this.tmpCross);
      boolean flip = this.tmpCross.dot(outwardNormal) < 0.0F;
      if (!flip) {
         putEntityVert(builder, a, r, g, bCol, aCol, uA, vA, uv1x, uv1y, uv2x, uv2y, outwardNormal);
         putEntityVert(builder, b, r, g, bCol, aCol, uB, vB, uv1x, uv1y, uv2x, uv2y, outwardNormal);
         putEntityVert(builder, c, r, g, bCol, aCol, uC, vC, uv1x, uv1y, uv2x, uv2y, outwardNormal);

         putEntityVert(builder, a, r, g, bCol, aCol, uA, vA, uv1x, uv1y, uv2x, uv2y, outwardNormal);
         putEntityVert(builder, c, r, g, bCol, aCol, uC, vC, uv1x, uv1y, uv2x, uv2y, outwardNormal);
         putEntityVert(builder, d, r, g, bCol, aCol, uD, vD, uv1x, uv1y, uv2x, uv2y, outwardNormal);
      } else {
         putEntityVert(builder, a, r, g, bCol, aCol, uA, vA, uv1x, uv1y, uv2x, uv2y, outwardNormal);
         putEntityVert(builder, c, r, g, bCol, aCol, uC, vC, uv1x, uv1y, uv2x, uv2y, outwardNormal);
         putEntityVert(builder, b, r, g, bCol, aCol, uB, vB, uv1x, uv1y, uv2x, uv2y, outwardNormal);

         putEntityVert(builder, a, r, g, bCol, aCol, uA, vA, uv1x, uv1y, uv2x, uv2y, outwardNormal);
         putEntityVert(builder, d, r, g, bCol, aCol, uD, vD, uv1x, uv1y, uv2x, uv2y, outwardNormal);
         putEntityVert(builder, c, r, g, bCol, aCol, uC, vC, uv1x, uv1y, uv2x, uv2y, outwardNormal);
      }
   }

   private static void putEntityVert(
      BufferBuilder builder,
      Vector3f pos,
      float r, float g, float b, float a,
      float u, float v,
      int uv1x, int uv1y,
      int uv2x, int uv2y,
      Vector3f normal
   ) {
      builder.vertex(pos.x, pos.y, pos.z)
         .color(r, g, b, a)
         .uv(u, v)
         .overlayCoords(uv1x, uv1y)
         .uv2(uv2x, uv2y)
         .normal(normal.x, normal.y, normal.z)
         .endVertex();
   }

   /** 向心 Catmull-Rom（α = 0.5）细分 + 累计弧长均匀重采样，返回相对相机坐标点列。 */
   private static boolean resampleCurve(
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

   private static void discardQuiet(BufferBuilder builder) {
      if (builder.building()) {
         BufferBuilder.RenderedBuffer stray = builder.endOrDiscardIfEmpty();
         if (stray != null) {
            stray.release();
         }
      }
   }

   private static void normalizeSafe(Vector3f v, Vector3f fallback) {
      float l2 = v.lengthSquared();
      if (l2 > 1.0E-8F) {
         v.mul(1.0F / (float)Math.sqrt(l2));
      } else {
         v.set(fallback);
      }
   }

   private static int encode01(float v) {
      return Math.max(0, Math.min(30000, Math.round(clamp01(v) * 30000.0F)));
   }

   private static int encode8(float v) {
      return Math.max(0, Math.min(255, Math.round(clamp01(v) * 255.0F)));
   }

   private static int encode7(float v) {
      return Math.max(0, Math.min(127, Math.round(clamp01(v) * 127.0F)));
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   private static float fract01(float v) {
      return v - (float)Math.floor(v);
   }
}
