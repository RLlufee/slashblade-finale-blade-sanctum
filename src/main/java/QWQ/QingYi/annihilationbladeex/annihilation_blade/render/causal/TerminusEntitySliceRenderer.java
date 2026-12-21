package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.causal;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineHookRegistry;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.MeshPlaneSlicer;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃专属 3D 活体单平面刚体剖分与实心深渊断面渲染器（落地，服务断空 / 归墟等居合斩断演出）。
 * <p>
 * 实现<b>极致居合三段式节奏</b>与<b>纯冷靛色板（0% 暖金）</b>：
 * <ol>
 *   <li><b>瞬闪滞留定格态（{@code splitProgress == 0}）</b>：模型保留真实皮肤与被斩瞬态，沿斜切面浮现 2px 冰青→恒星白灼亮切缝
 *       及极微 1~2cm 空间震颤（压抑张力拉满）；</li>
 *   <li><b>纳刀齐斩错位态（{@code splitProgress: 0 → 1}）</b>：合鞘瞬间两半刚体沿真实切面切向干脆滑移并失重微倾，
 *       双侧实心横截面（Cap）完全显露极夜渊蓝星渊与冰青锋边，零空心纸壳穿帮；</li>
 *   <li><b>空间晶化消散态（{@code dissolveProgress: 0 → 1}）</b>：按 3D Voronoi 晶胞由外缘向内逐晶烧蚀化为冰青空间星尘。</li>
 * </ol>
 * 同步作为 {@link EngineHookRegistry.EntitySuppressionHook} 按帧序列 O(1) 屏蔽原版渲染避免重影，结束后零残留。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusEntitySliceRenderer implements EngineHookRegistry.EntitySuppressionHook {
   public static final TerminusEntitySliceRenderer SUPPRESSION_HOOK = new TerminusEntitySliceRenderer();

   private static final Int2IntOpenHashMap SUPPRESSED_UNTIL_FRAME = new Int2IntOpenHashMap();
   private static int lastPruneFrame = Integer.MIN_VALUE;

   /** 供按皮肤贴图分批绘制的子批次。 */
   private static final class SkinBatch {
      @Nullable final ResourceLocation skinTex;
      @Nullable ByteBufferBuilder memory;
      @Nullable BufferBuilder builder;
      @Nullable VertexBuffer vbo;
      int vertCount;
      boolean building;

      SkinBatch(@Nullable ResourceLocation skinTex) {
         this.skinTex = skinTex;
      }

      void begin() {
         this.discard();
         if (this.memory == null) this.memory = new ByteBufferBuilder(131072);
         this.builder = new BufferBuilder(this.memory, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         this.building = true;
         this.vertCount = 0;
      }

      void upload() {
         if (!this.building) {
            return;
         }
         this.building = false;
         MeshData rendered = this.builder != null ? this.builder.build() : null;
         this.builder = null;
         if (rendered == null) {
            this.vertCount = 0;
            return;
         }
         if (this.vbo == null) {
            this.vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
         }
         this.vbo.bind();
         this.vbo.upload(rendered);
         VertexBuffer.unbind();
      }

      void discard() {
         if (this.building) {
            this.building = false;
            if (this.builder != null) {
               try {
                  MeshData rendered = this.builder.build();
                  if (rendered != null) {
                     rendered.close();
                  }
               } catch (Throwable ignored) {
               }
               this.builder = null;
            }
         }
         this.vertCount = 0;
      }

      void destroy() {
         this.discard();
         if (this.memory != null) {
            this.memory.close();
            this.memory = null;
         }
         if (this.vbo != null) {
            this.vbo.close();
            this.vbo = null;
         }
      }
   }

   /** 同屏支持最多 32 种独立生物皮肤贴图（按需惰性分配）；极端混刷超出时回退冷靛星渊代理材质而非错采他人贴图导致透明丢弃。 */
   private static final int MAX_SKIN_BATCHES = 32;

   private final List<SkinBatch> skinBatches = new ArrayList<>(12);
   private final SkinBatch capBatch = new SkinBatch(null);
   private int activeBatchCount;

   public TerminusEntitySliceRenderer() {
   }

   // ───────────────────────────── 原版实体渲染静默注册（零重影） ─────────────────────────────

   @Override
   public String hookId() {
      return "terminus_entity_slice";
   }

   @Override
   public boolean isSuppressed(Entity entity, int renderFrameSeq) {
      if (entity == null || SUPPRESSED_UNTIL_FRAME.isEmpty()) {
         return false;
      }
      int id = entity.getId();
      int until = SUPPRESSED_UNTIL_FRAME.getOrDefault(id, Integer.MIN_VALUE);
      if (until < renderFrameSeq) {
         if (until != Integer.MIN_VALUE) {
            SUPPRESSED_UNTIL_FRAME.remove(id);
         }
         return false;
      }
      return true;
   }

   public static void markEntitySuppressed(int entityId, int currentFrameSeq) {
      if (entityId < 0) {
         return;
      }
      int expire = currentFrameSeq + 1;
      int existing = SUPPRESSED_UNTIL_FRAME.getOrDefault(entityId, Integer.MIN_VALUE);
      if (expire > existing) {
         SUPPRESSED_UNTIL_FRAME.put(entityId, expire);
      }
   }

   public static void unmarkEntity(int entityId) {
      if (entityId >= 0) {
         SUPPRESSED_UNTIL_FRAME.remove(entityId);
      }
   }

   public static void pruneSuppressions(int currentFrameSeq) {
      if (SUPPRESSED_UNTIL_FRAME.isEmpty() || lastPruneFrame == currentFrameSeq) {
         return;
      }
      lastPruneFrame = currentFrameSeq;
      SUPPRESSED_UNTIL_FRAME.int2IntEntrySet().removeIf(e -> e.getIntValue() < currentFrameSeq);
   }

   public static void clearAllSuppressions() {
      SUPPRESSED_UNTIL_FRAME.clear();
      lastPruneFrame = Integer.MIN_VALUE;
   }

   // ───────────────────────────── 每帧合批构网与提交 ─────────────────────────────

   public void beginFrame() {
      this.activeBatchCount = 0;
      for (int i = 0; i < this.skinBatches.size(); i++) {
         this.skinBatches.get(i).discard();
      }
      this.capBatch.begin();
   }

   @Nullable
   private SkinBatch acquireSkinBatch(@Nullable ResourceLocation skinTex) {
      for (int i = 0; i < this.activeBatchCount; i++) {
         SkinBatch b = this.skinBatches.get(i);
         if ((b.skinTex == null && skinTex == null) || (b.skinTex != null && b.skinTex.equals(skinTex))) {
            return b;
         }
      }
      // 复用历史槽或按需扩容（最多 MAX_SKIN_BATCHES 种同屏独立皮肤）
      SkinBatch batch;
      if (this.activeBatchCount < MAX_SKIN_BATCHES) {
         if (this.activeBatchCount < this.skinBatches.size()) {
            SkinBatch old = this.skinBatches.get(this.activeBatchCount);
            if ((old.skinTex == null && skinTex == null) || (old.skinTex != null && old.skinTex.equals(skinTex))) {
               batch = old;
            } else {
               old.destroy();
               batch = new SkinBatch(skinTex);
               this.skinBatches.set(this.activeBatchCount, batch);
            }
         } else {
            batch = new SkinBatch(skinTex);
            this.skinBatches.add(batch);
         }
         batch.begin();
         this.activeBatchCount++;
         return batch;
      }
      // 若同屏皮肤种类极端超出上限：对真实贴图返回 null 令调用方切回代理材质（mode=0），绝不把 UV 塞进其他生物的贴图槽里被 alpha<0.12 discard！
      if (skinTex != null) {
         return null;
      }
      return this.skinBatches.get(0);
   }

   /**
    * 向本帧动态 VBO 提交一个被断空斩断的目标 3D 刚体切片实例。
    *
    * @param split            预剖分完成的单平面 1→2 网格
    * @param skinTex          原生物皮肤贴图（可为 null，自动使用冷靛星渊代理材质）
    * @param feetWorldPos     实体被斩定格脚底世界坐标
    * @param slideDirWorld    沿切面切向的刚体滑移单位方向
    * @param seamCharge       瞬闪期与纳刀前切缝灼亮能量 [0..2.0]
    * @param splitProgress    纳刀齐斩错位滑移进度 [0..1]（0 = 滞留定格微颤，1 = 完全错位滑开）
    * @param dissolveProgress 末尾空间晶化消散进度 [0..1]
    * @param linkageMagenta   神威联动洋红脉冲强度 [0..1]
    * @param blueprintMix     虚无权域蓝图球壳覆盖权重 [0..1]
    * @param overallAlpha     总透明度 [0..1]
    */
   public void addSlicedTarget(
      FxFrame frame,
      MeshPlaneSlicer.SplitMesh split,
      @Nullable ResourceLocation skinTex,
      Vec3 feetWorldPos,
      Vector3f slideDirWorld,
      float seamCharge,
      float splitProgress,
      float dissolveProgress,
      float linkageMagenta,
      float blueprintMix,
      float overallAlpha
   ) {
      if (split == null || overallAlpha <= 0.004F) {
         return;
      }
      float ox = (float)(feetWorldPos.x - frame.camera.x);
      float oy = (float)(feetWorldPos.y - frame.camera.y);
      float oz = (float)(feetWorldPos.z - frame.camera.z);

      float sp = Mth.clamp(splitProgress, 0.0F, 1.0F);
      float dp = Mth.clamp(dissolveProgress, 0.0F, 1.0F);
      // 爆裂居合错位滑移曲线：合鞘瞬间前 20%（~1 tick）轰然弹开 85% 错位，随后失重惯性扬翻！
      float invSp = 1.0F - sp;
      float slideEase = 1.0F - invSp * invSp * invSp * invSp;
      float tremor = (sp < 0.02F) ? (0.018F * Mth.clamp(seamCharge, 0.0F, 1.6F) * (float)Math.sin(frame.time * 68.0F)) : 0.0F;

      // 构造垂直于滑移方向与切面法线的刚体翻倾旋转轴
      float nx = split.planeNx, ny = split.planeNy, nz = split.planeNz;
      float tx = slideDirWorld.x, ty = slideDirWorld.y, tz = slideDirWorld.z;
      float tDotN = tx * nx + ty * ny + tz * nz;
      tx -= nx * tDotN; ty -= ny * tDotN; tz -= nz * tDotN;
      float tLen = (float)Math.sqrt(tx * tx + ty * ty + tz * tz);
      if (tLen < 1.0E-4F) {
         tx = -nz; ty = 0.0F; tz = nx;
         tLen = (float)Math.sqrt(tx * tx + tz * tz);
         if (tLen < 1.0E-4F) {
            tx = 1.0F; ty = 0.0F; tz = 0.0F; tLen = 1.0F;
         }
      }
      tx /= tLen; ty /= tLen; tz /= tLen;

      float ax = ty * nz - tz * ny;
      float ay = tz * nx - tx * nz;
      float az = tx * ny - ty * nx;
      float aLen = (float)Math.sqrt(ax * ax + ay * ay + az * az);
      if (aLen > 1.0E-4F) {
         ax /= aLen; ay /= aLen; az /= aLen;
      } else {
         ax = 0.0F; ay = 0.0F; az = 1.0F;
      }

      // 两半刚体各自偏移与旋转角（按实体体型自适应缩放：上半暴烈弹射错位并大幅仰翻 41° 完整亮出深渊星海横截面！）
      float refHeight = Math.max(split.halfCenterY[1], split.halfCenterY[0] + 0.35F);
      float entityScale = Mth.clamp(refHeight * 1.15F, 0.65F, 1.52F);
      float[] hOffX = new float[2];
      float[] hOffY = new float[2];
      float[] hOffZ = new float[2];
      float[] hAng = new float[2];
      float upperSlide = 1.24F * entityScale * slideEase + tremor;
      float lowerSlide = -0.34F * entityScale * slideEase - tremor * 0.45F;
      float gapSep = 0.36F * entityScale * slideEase;

      hOffX[1] = tx * upperSlide + nx * gapSep;
      hOffY[1] = ty * upperSlide + ny * gapSep + 0.38F * entityScale * slideEase - 0.18F * dp * dp;
      hOffZ[1] = tz * upperSlide + nz * gapSep;
      hAng[1] = 0.72F * slideEase + 0.30F * dp;

      hOffX[0] = tx * lowerSlide - nx * (gapSep * 0.65F);
      hOffY[0] = ty * lowerSlide - ny * (gapSep * 0.65F);
      hOffZ[0] = tz * lowerSlide - nz * (gapSep * 0.65F);
      hAng[0] = -0.22F * slideEase;

      boolean useSkin = split.hasSkinTexture && skinTex != null;
      SkinBatch skinBatch = this.acquireSkinBatch(useSkin ? skinTex : null);
      if (skinBatch == null) {
         useSkin = false;
         skinBatch = this.acquireSkinBatch(null);
      }
      if (skinBatch == null) {
         return;
      }
      BufferBuilder sb = skinBatch.builder;

      int rMag = Math.round(Mth.clamp(linkageMagenta, 0.0F, 1.0F) * 255.0F);
      int bBlue = Math.round(Mth.clamp(blueprintMix, 0.0F, 1.0F) * 255.0F);
      int aBase = Math.round(Mth.clamp(overallAlpha, 0.0F, 1.0F) * 255.0F);
      int modeShell = useSkin ? 1 : 0; // 0=代理晶化外壳, 1=真实生物皮肤外壳, 2=实心深渊星海横截面

      // 1. 提交外壳三角形（两半刚体精确裁剪）
      for (int t = 0; t < split.shellTriCount; t++) {
         int half = split.shellHalf[t] & 1;
         int cid = split.shellCellHash[t];
         float rnd = EntityMeshCapture.hashU32Float(cid + 19);
         float cellDissolve = Mth.clamp((dp * 1.48F - rnd * 0.45F), 0.0F, 1.0F);
         if (cellDissolve >= 0.995F) {
            continue;
         }
         float cellAlpha = overallAlpha * (1.0F - cellDissolve * cellDissolve);
         if (cellAlpha <= 0.005F) {
            continue;
         }

         float peelDrift = cellDissolve * cellDissolve * 0.88F;
         float scale = 1.0F - cellDissolve * 0.52F;
         float cx = split.halfCenterX[half];
         float cy = split.halfCenterY[half];
         float cz = split.halfCenterZ[half];

         int o9 = t * 9;
         int o6 = t * 6;
         int o3 = t * 3;
         float fnx = split.shellNorm[o3], fny = split.shellNorm[o3 + 1], fnz = split.shellNorm[o3 + 2];
         float ccx = split.shellCellCenter[o3], ccy = split.shellCellCenter[o3 + 1], ccz = split.shellCellCenter[o3 + 2];

         float ang = hAng[half];
         float cosA = (float)Math.cos(ang);
         float sinA = (float)Math.sin(ang);
         // 旋转法线
         float rnx = rotX(fnx, fny, fnz, ax, ay, az, cosA, sinA);
         float rny = rotY(fnx, fny, fnz, ax, ay, az, cosA, sinA);
         float rnz = rotZ(fnx, fny, fnz, ax, ay, az, cosA, sinA);

         int aVert = Math.round(Mth.clamp(cellAlpha, 0.0F, 1.0F) * 255.0F);
         int uv1U = modeShell;
         int uv1V = Math.round(Mth.clamp(cellDissolve, 0.0F, 1.0F) * 255.0F);
         int uv2U = Math.round(Mth.clamp(seamCharge * 0.5F, 0.0F, 1.0F) * 255.0F);
         int uv2V = Math.round(Mth.clamp(sp, 0.0F, 1.0F) * 255.0F);

         for (int v = 0; v < 3; v++) {
            float vSeam = split.shellSeamProx[o3 + v];
            int gSeam = Math.round(Mth.clamp(vSeam, 0.0F, 1.0F) * 255.0F);
            float vx = split.shellPos[o9 + v * 3];
            float vy = split.shellPos[o9 + v * 3 + 1];
            float vz = split.shellPos[o9 + v * 3 + 2];
            // 消散阶段按所属晶胞微缩飘散
            if (cellDissolve > 0.002F) {
               vx = ccx + (vx - ccx) * scale + fnx * peelDrift;
               vy = ccy + (vy - ccy) * scale + fny * peelDrift + peelDrift * 0.35F;
               vz = ccz + (vz - ccz) * scale + fnz * peelDrift;
            }
            float rx = vx - cx, ry = vy - cy, rz = vz - cz;
            float px = ox + cx + rotX(rx, ry, rz, ax, ay, az, cosA, sinA) + hOffX[half];
            float py = oy + cy + rotY(rx, ry, rz, ax, ay, az, cosA, sinA) + hOffY[half];
            float pz = oz + cz + rotZ(rx, ry, rz, ax, ay, az, cosA, sinA) + hOffZ[half];

            float vu = split.shellUv[o6 + v * 2];
            float vv = split.shellUv[o6 + v * 2 + 1];
            sb.addVertex(px, py, pz)
               .setColor(rMag, gSeam, bBlue, aVert)
               .setUv(vu, vv)
               .setUv1(uv1U, uv1V)
               .setUv2(uv2U, uv2V)
               .setNormal(rnx, rny, rnz);
         }
         skinBatch.vertCount += 3;
      }

      // 2. 提交双侧实心深渊星海横截面（仅在错位开始显现时绘制，彻底杜绝滞留期内部 Z-fighting）
      if (sp > 0.015F && split.capTriCount > 0) {
         BufferBuilder cb = this.capBatch.builder;
         float capVis = overallAlpha * Mth.clamp(sp * 4.5F, 0.0F, 1.0F) * (1.0F - dp * dp);
         if (capVis > 0.005F) {
            int aCap = Math.round(Mth.clamp(capVis, 0.0F, 1.0F) * 255.0F);
            int uv1V = Math.round(dp * 255.0F);
            int uv2U = Math.round(Mth.clamp(seamCharge * 0.5F, 0.0F, 1.0F) * 255.0F);
            int uv2V = Math.round(sp * 255.0F);

            for (int t = 0; t < split.capTriCount; t++) {
               int half = split.capHalf[t] & 1;
               float cx = split.halfCenterX[half];
               float cy = split.halfCenterY[half];
               float cz = split.halfCenterZ[half];
               float ang = hAng[half];
               float cosA = (float)Math.cos(ang);
               float sinA = (float)Math.sin(ang);

               int o9 = t * 9;
               int o6 = t * 6;
               int o3 = t * 3;
               float cnx = rotX(split.capNorm[o3], split.capNorm[o3 + 1], split.capNorm[o3 + 2], ax, ay, az, cosA, sinA);
               float cny = rotY(split.capNorm[o3], split.capNorm[o3 + 1], split.capNorm[o3 + 2], ax, ay, az, cosA, sinA);
               float cnz = rotZ(split.capNorm[o3], split.capNorm[o3 + 1], split.capNorm[o3 + 2], ax, ay, az, cosA, sinA);

               for (int v = 0; v < 3; v++) {
                  float rx = split.capPos[o9 + v * 3] - cx;
                  float ry = split.capPos[o9 + v * 3 + 1] - cy;
                  float rz = split.capPos[o9 + v * 3 + 2] - cz;
                  float px = ox + cx + rotX(rx, ry, rz, ax, ay, az, cosA, sinA) + hOffX[half];
                  float py = oy + cy + rotY(rx, ry, rz, ax, ay, az, cosA, sinA) + hOffY[half];
                  float pz = oz + cz + rotZ(rx, ry, rz, ax, ay, az, cosA, sinA) + hOffZ[half];

                  cb.addVertex(px, py, pz)
                     .setColor(rMag, 255, bBlue, aCap)
                     .setUv(split.capPlaneUv[o6 + v * 2], split.capPlaneUv[o6 + v * 2 + 1])
                     .setUv1(2, uv1V) // mode=2: 实心深渊星海断面
                     .setUv2(uv2U, uv2V)
                     .setNormal(cnx, cny, cnz);
               }
               this.capBatch.vertCount += 3;
            }
         }
      }
   }

   public boolean uploadFrame() {
      int total = 0;
      for (int i = 0; i < this.activeBatchCount; i++) {
         SkinBatch b = this.skinBatches.get(i);
         b.upload();
         total += b.vertCount;
      }
      this.capBatch.upload();
      total += this.capBatch.vertCount;
      return total > 0;
   }

   public boolean hasGeometry() {
      if (this.capBatch.vertCount > 0) {
         return true;
      }
      for (int i = 0; i < this.activeBatchCount; i++) {
         if (this.skinBatches.get(i).vertCount > 0) {
            return true;
         }
      }
      return false;
   }

   /** Body Pass：写共享 D24 硬件深度（零透穿自遮挡），绘制真实生物皮肤外壳与实心深渊星海断面。 */
   public boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.dankongEntityBody;
      if (shader == null || !this.hasGeometry()) {
         return false;
      }
      return this.drawInternal(shader, frame, ctx, false);
   }

   /** HDR Pass：读共享 D24 深度不写深度，真加法叠加切缝极锐冰青锋芒与断面星海高光（驱动 6 级 Bloom & 星芒）。 */
   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.dankongEntityHdr;
      if (shader == null || !this.hasGeometry()) {
         return false;
      }
      return this.drawInternal(shader, frame, ctx, true);
   }

   private boolean drawInternal(ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx, boolean hdrPass) {
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(!hdrPass);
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
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      shader.safeGetUniform("CamPos").set((float)frame.camera.x, (float)frame.camera.y, (float)frame.camera.z);

      boolean drew = false;
      for (int i = 0; i < this.activeBatchCount; i++) {
         SkinBatch b = this.skinBatches.get(i);
         if (b.vertCount <= 0 || b.vbo == null) {
            continue;
         }
         int skinId = resolveTextureId(b.skinTex, ctx.blueNoiseTex());
         bindAndDraw(shader, b.vbo, skinId, ctx);
         drew = true;
      }
      if (this.capBatch.vertCount > 0 && this.capBatch.vbo != null) {
         bindAndDraw(shader, this.capBatch.vbo, ctx.blueNoiseTex(), ctx);
         drew = true;
      }

      RenderSystem.depthMask(false);
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      return drew;
   }

   private static void bindAndDraw(ShaderInstance shader, VertexBuffer vbo, int skinTexId, EnginePipeline.RenderContext ctx) {
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", skinTexId);
      shader.setSampler("Sampler2", ctx.blueNoiseTex());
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

   private static int resolveTextureId(@Nullable ResourceLocation loc, int fallbackTex) {
      if (loc == null) {
         return fallbackTex;
      }
      try {
         AbstractTexture tex = Minecraft.getInstance().getTextureManager().getTexture(loc);
         return tex != null ? tex.getId() : fallbackTex;
      } catch (Throwable ignored) {
         return fallbackTex;
      }
   }

   public void destroy() {
      for (int i = 0; i < this.skinBatches.size(); i++) {
         this.skinBatches.get(i).destroy();
      }
      this.skinBatches.clear();
      this.activeBatchCount = 0;
      this.capBatch.destroy();
   }

   private static float rotX(float x, float y, float z, float ax, float ay, float az, float c, float s) {
      float dot = ax * x + ay * y + az * z;
      return x * c + (ay * z - az * y) * s + ax * dot * (1.0F - c);
   }

   private static float rotY(float x, float y, float z, float ax, float ay, float az, float c, float s) {
      float dot = ax * x + ay * y + az * z;
      return y * c + (az * x - ax * z) * s + ay * dot * (1.0F - c);
   }

   private static float rotZ(float x, float y, float z, float ax, float ay, float az, float c, float s) {
      float dot = ax * x + ay * y + az * z;
      return z * c + (ax * y - ay * x) * s + az * dot * (1.0F - c);
   }
}
