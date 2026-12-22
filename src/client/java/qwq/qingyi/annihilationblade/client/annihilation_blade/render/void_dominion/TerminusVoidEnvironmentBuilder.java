package qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion;

import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;

import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.annihilation_blade.logic.VoidDominionPattern;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.FxMath;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import static qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion.TerminusVoidDominionNode.*;

/**
 * 虚无权域 3D 粗野主义建筑档案穹殿环境构建与渲染器。
 * <p>
 * 复用 {@code ab_void_monolith.vsh} 与 {@code ab_void_monolith_{body,hdr}.fsh}（{@code partId = 6 / 7 / 8}，零新增 JSON），
 * 在共享 D24 硬件深度上于领域内部立起纯黑 × 瓷白 × 暗银三层空间建筑测绘结构（彻底消除平坦超平坦世界的空泛黑锅盖感）：
 * <ol>
 *   <li><b>{@code partId = 6} · 8 座高耸现实测绘铅垂柱列（Datum Pylons）</b>：沿 {@code 0.90×R} 夹道对称矗立直插穹顶，带 2m 标尺刻槽与顶部内倾弓臂；</li>
 *   <li><b>{@code partId = 7} · 18 块悬空错落建筑断层巨碑（Monolith Slabs）</b>：分布于外环高低双层（避开正中视野走廊），随扫描波前逐座点亮锋棱；</li>
 *   <li><b>{@code partId = 8} · 大尺度空间轨道经环 × 中枢地心铅垂轴 × 悬浮测绘准星锚标</b>：把天球、柱列、中枢 ∅ 与地面罗盘编织为一座大尺度精密仪器。</li>
 * </ol>
 */
public final class TerminusVoidEnvironmentBuilder {
   @Nullable private ByteBufferBuilder solidMem;
   @Nullable private ByteBufferBuilder wireMem;
   @Nullable private BufferBuilder solidBuilder;
   @Nullable private BufferBuilder wireBuilder;
   @Nullable private EngineVertexBuffer solidVbo;
   @Nullable private EngineVertexBuffer wireVbo;
   private final boolean[] hasSolid = new boolean[1];
   private final boolean[] hasWire = new boolean[1];
   private final int[] solidVerts = new int[1];
   private final int[] wireVerts = new int[1];
   private int diagErrorLogs;

   private final Vector3f[] slabDirs;
   private final float[] slabDistFrac;
   private final float[] slabElev;
   private final float[] slabW;
   private final float[] slabH;
   private final float[] slabD;
   private final float[] slabPhase;
   private final int[] slabStyle;

   private final Vector3f[] anchorPos;
   private final float[] anchorSize;

   TerminusVoidEnvironmentBuilder(long seed) {
      RandomSource rng = RandomSource.create(seed ^ 0x41524348L);
      int slabCount = 18;
      this.slabDirs = new Vector3f[slabCount];
      this.slabDistFrac = new float[slabCount];
      this.slabElev = new float[slabCount];
      this.slabW = new float[slabCount];
      this.slabH = new float[slabCount];
      this.slabD = new float[slabCount];
      this.slabPhase = new float[slabCount];
      this.slabStyle = new int[slabCount];

      for (int i = 0; i < slabCount; i++) {
         // 沿圆周均匀交错布局，高低双层错位形成雄浑建筑断层群
         float baseAz = FxMath.TAU * i / slabCount + (rng.nextFloat() - 0.5F) * 0.16F;
         this.slabDirs[i] = new Vector3f((float)Math.cos(baseAz), 0.0F, (float)Math.sin(baseAz));
         boolean upper = (i % 3 == 1);
         this.slabDistFrac[i] = upper ? (0.68F + rng.nextFloat() * 0.16F) : (0.58F + rng.nextFloat() * 0.24F);
         this.slabElev[i] = upper ? (0.26F + rng.nextFloat() * 0.24F) : (0.04F + rng.nextFloat() * 0.14F);
         int style = i % 3; // 0=窄高碑柱, 1=横置悬梁, 2=阶梯断层块
         this.slabStyle[i] = style;
         if (style == 0) {
            this.slabW[i] = 0.55F + rng.nextFloat() * 0.42F;
            this.slabH[i] = 2.60F + rng.nextFloat() * 2.10F;
            this.slabD[i] = 0.36F + rng.nextFloat() * 0.28F;
         } else if (style == 1) {
            this.slabW[i] = 1.95F + rng.nextFloat() * 1.45F;
            this.slabH[i] = 0.42F + rng.nextFloat() * 0.34F;
            this.slabD[i] = 0.42F + rng.nextFloat() * 0.30F;
         } else {
            this.slabW[i] = 0.95F + rng.nextFloat() * 0.72F;
            this.slabH[i] = 1.10F + rng.nextFloat() * 0.95F;
            this.slabD[i] = 0.65F + rng.nextFloat() * 0.48F;
         }
         this.slabPhase[i] = rng.nextFloat() * FxMath.TAU;
      }

      int anchorCount = 10;
      this.anchorPos = new Vector3f[anchorCount];
      this.anchorSize = new float[anchorCount];
      for (int i = 0; i < anchorCount; i++) {
         float az = FxMath.TAU * i / anchorCount + 0.31F;
         float rF = 0.42F + (i % 3) * 0.16F;
         float yF = 0.10F + ((i * 7) % 5) * 0.11F;
         this.anchorPos[i] = new Vector3f((float)Math.cos(az) * rF, yF, (float)Math.sin(az) * rF);
         this.anchorSize[i] = 0.22F + (i % 2) * 0.14F;
      }
   }

   void build(
      FxFrame frame,
      Vec3 domeCenter,
      float radius,
      float outerR,
      float frontR,
      float voidR,
      float restoreR,
      float lift,
      float t,
      float presence,
      float vSquish,
      int phase
   ) {
      this.hasSolid[0] = false;
      this.hasWire[0] = false;
      this.solidVerts[0] = 0;
      this.wireVerts[0] = 0;

      // CRT 压扁启动后环境干净迅速沉暗退场，突出中枢 ∅ 独立纵→横压扁效果
      float crtFade = 1.0F - FxMath.window(vSquish, 0.01F, 0.36F);
      float restoreFade = (phase >= 4) ? (1.0F - FxMath.easeInOutSine(FxMath.window(restoreR / Math.max(radius, 1.0F), 0.15F, 0.96F))) : 1.0F;
      float masterA = presence * crtFade * restoreFade;
      if (masterA <= 0.008F || outerR <= 1.5F) {
         return;
      }

      float deploy = FxMath.easeOutCubic(FxMath.window(t, 1.5F, VoidDominionPattern.EXPAND_END_TICK + 2.0F));
      float collapseP = FxMath.easeInCubic(FxMath.window(t, VoidDominionPattern.COLLAPSE_TICK, VoidDominionPattern.ZERO_SNAP_TICK - 1.5F));
      if (deploy <= 0.01F || collapseP >= 0.99F) {
         return;
      }
      masterA *= (1.0F - collapseP * 0.85F);

      Vector3f domeRel = frame.rel(domeCenter);
      float groundY = domeRel.y - lift;
      float timeSec = t * 0.05F;
      float curR = Math.max(2.0F, outerR * (1.0F - collapseP * 0.18F));
      // 默认基准方向（让建筑正交于世界轴，形成庄重建筑秩序感）
      Vector3f worldX = new Vector3f(1.0F, 0.0F, 0.0F);
      Vector3f worldY = new Vector3f(0.0F, 1.0F, 0.0F);
      Vector3f worldZ = new Vector3f(0.0F, 0.0F, 1.0F);

      // 略微向中枢旋转整体建筑经环，制造精密仪器活体呼吸
      float slowYaw = timeSec * 0.045F;

      discardSingle(this.solidBuilder); this.solidBuilder = null;
      discardSingle(this.wireBuilder); this.wireBuilder = null;
      if (this.solidMem == null) this.solidMem = new ByteBufferBuilder(196608);
      if (this.wireMem == null) this.wireMem = new ByteBufferBuilder(65536);
      this.solidBuilder = new BufferBuilder(this.solidMem, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      this.wireBuilder = new BufferBuilder(this.wireMem, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      try {
         // 1. 8 座拔地而起的「现实测绘铅垂柱列」（严格遵循球面解析净空高度，绝不戳出穹顶！）
         float pylonDist = radius * 0.85F;
         if (pylonDist <= outerR * 1.02F) {
            float pylonVis = FxMath.window(outerR, pylonDist * 0.72F, pylonDist * 1.00F);
            if (pylonVis > 0.02F) {
               float pylonWave = waveBoost(pylonDist, frontR, voidR, phase);
               int pylonA = toByte(masterA * pylonVis * 0.98F);
               int pylonG = toByte(0.16F + pylonWave * 0.84F);
               float effDist = pylonDist * (1.0F - collapseP * 0.22F);
               float domeCeil = lift + (float)Math.sqrt(Math.max(0.0F, curR * curR - effDist * effDist));
               float maxPylonH = Math.max(2.2F, Math.min(radius * 0.64F, domeCeil - 1.15F));
               float riseH = maxPylonH * FxMath.easeOutCubic(pylonVis) * (1.0F - collapseP * 0.45F);
               for (int i = 0; i < 8; i++) {
                  float ang = (float)Math.toRadians(22.5 + i * 45.0);
                  float ca = (float)Math.cos(ang), sa = (float)Math.sin(ang);
                  Vector3f rad = new Vector3f(ca, 0.0F, sa);
                  Vector3f tan = new Vector3f(-sa, 0.0F, ca);
                  Vector3f basePos = new Vector3f(domeRel.x + ca * effDist, groundY, domeRel.z + sa * effDist);
                  emitDatumPylon(this.solidBuilder, basePos, rad, tan, worldY, riseH, i / 8.0F, pylonA, pylonG);
               }
            }
         }

         // 2. 18 块悬空错落「纯黑线框建筑断层巨碑」（赋予超平坦草地大尺度 3D 空间纵深，严格包络于球壳内！）
         for (int i = 0; i < this.slabDirs.length; i++) {
            float dist = this.slabDistFrac[i] * radius;
            if (dist > outerR * 0.98F) {
               continue;
            }
            float vis = FxMath.window(outerR, dist * 0.76F, dist * 0.98F);
            if (vis <= 0.02F) {
               continue;
            }
            float wave = waveBoost(dist, frontR, voidR, phase);
            float scaleF = Mth.clamp(radius / 24.0F, 0.52F, 1.40F);
            float bob = (float)Math.sin(timeSec * 0.85F + this.slabPhase[i]) * 0.28F * scaleF;
            float riseOffset = (1.0F - FxMath.easeOutCubic(vis)) * -2.6F * scaleF;
            float effDist = Math.min(dist * (1.0F - collapseP * 0.42F), curR * 0.86F);
            Vector3f dir = this.slabDirs[i];
            Vector3f tan = new Vector3f(-dir.z, 0.0F, dir.x);

            float hw = this.slabW[i] * 0.5F * scaleF * (0.45F + 0.55F * FxMath.easeOutCubic(vis));
            float hh = this.slabH[i] * 0.5F * scaleF * (0.45F + 0.55F * FxMath.easeOutCubic(vis));
            float hd = this.slabD[i] * 0.5F * scaleF * (0.45F + 0.55F * FxMath.easeOutCubic(vis));

            float domeCeilY = domeRel.y + (float)Math.sqrt(Math.max(0.0F, curR * curR - effDist * effDist)) - 1.25F;
            float minY = groundY + hh + 0.35F;
            float maxY = Math.max(minY, domeCeilY - hh);
            float cy = Mth.clamp(groundY + (this.slabElev[i] * radius) + bob + riseOffset, minY, maxY);
            if (domeCeilY - groundY < hh * 2.0F + 1.0F) {
               hh = Math.max(0.25F, (domeCeilY - groundY - 1.0F) * 0.42F);
               cy = groundY + hh + 0.40F;
            }
            Vector3f c = new Vector3f(domeRel.x + dir.x * effDist, cy, domeRel.z + dir.z * effDist);

            int aByte = toByte(masterA * vis * 0.96F);
            int gByte = toByte(0.14F + wave * 0.86F);
            int accent = toByte(wave);
            int seedUv = packUv1(7, (i * 19) & 255);
            emitEnvBox(this.solidBuilder, c, tan, worldY, dir, hw, hh, hd, seedUv, aByte, gByte, accent, 0.25F);

            // 阶梯断层块附加错位副翼块
            if (this.slabStyle[i] == 2 && cy + hh * 1.25F < domeCeilY) {
               Vector3f subC = new Vector3f(c).fma(hw * 0.72F, tan).add(0.0F, hh * 0.68F, 0.0F);
               emitEnvBox(this.solidBuilder, subC, tan, worldY, dir, hw * 0.55F, hh * 0.52F, hd * 0.78F, seedUv, aByte, gByte, accent, 0.55F);
            } else if (this.slabStyle[i] == 0) {
               // 窄高碑柱下方引出极细垂直测绘悬吊铅垂线直落地面
               float topY = c.y - hh;
               if (topY > groundY + 0.3F) {
                  emitThinLine(this.wireBuilder, new Vector3f(c.x, groundY, c.z), new Vector3f(c.x, topY, c.z), 0.016F * scaleF,
                     packUv1(8, (i * 13) & 255), toByte(masterA * vis * 0.38F), toByte(0.10F + wave * 0.55F));
               }
            }
         }

         // 3. 大尺度空间测绘轨道经环 × 地心铅垂基准轴 × 中空对焦准星锚标
         float ringAlpha = masterA * deploy;
         int rA = toByte(ringAlpha * 0.78F);
         int rG = toByte(0.24F + (phase == 2 ? 0.28F : 0.0F));
         emitDatumRing(this.wireBuilder, domeRel, worldX, worldY, worldZ,
            curR * 0.76F, 0.056F, 0.38F, slowYaw, 0.16F, rA, rG);
         emitDatumRing(this.wireBuilder, domeRel, worldX, worldY, worldZ,
            curR * 0.86F, 0.046F, -0.52F, -slowYaw * 0.75F, 0.42F, toByte(ringAlpha * 0.60F), rG);

         // 中枢 ∅ 正下方直插地心的极细垂直基准铅垂线 + 地面 4 向十字拉索
         float plumbTop = domeRel.y - 1.05F;
         if (plumbTop > groundY + 0.3F) {
            emitThinLine(this.wireBuilder, new Vector3f(domeRel.x, groundY + 0.02F, domeRel.z), new Vector3f(domeRel.x, plumbTop, domeRel.z),
               0.024F, packUv1(8, 0.85F), toByte(ringAlpha * 0.76F), toByte(0.42F));
            for (int k = 0; k < 4; k++) {
               float a = k * (float)(Math.PI * 0.5) + slowYaw * 0.5F;
               float gx = domeRel.x + (float)Math.cos(a) * Math.min(curR * 0.36F, 8.5F);
               float gz = domeRel.z + (float)Math.sin(a) * Math.min(curR * 0.36F, 8.5F);
               emitThinLine(this.wireBuilder, new Vector3f(gx, groundY + 0.03F, gz), new Vector3f(domeRel.x, domeRel.y - 3.6F, domeRel.z),
                  0.014F, packUv1(8, 0.30F), toByte(ringAlpha * 0.26F), toByte(0.16F));
            }
         }

         // 10 枚精细中空测绘对焦准星锚标（中心留空四臂细标，克制提供空间视差，绝不成突兀大米字）
         for (int i = 0; i < this.anchorPos.length; i++) {
            Vector3f ap = this.anchorPos[i];
            float dist = ap.length() * radius;
            if (dist > outerR * 0.92F) continue;
            float vis = FxMath.window(outerR, dist * 0.80F, dist * 0.96F);
            float sz = this.anchorSize[i] * 0.65F * Mth.clamp(radius / 24.0F, 0.55F, 1.20F);
            float gap = sz * 0.38F;
            float effR = 1.0F - collapseP * 0.45F;
            float px = domeRel.x + ap.x * radius * effR;
            float pz = domeRel.z + ap.z * radius * effR;
            float hDist = (float)Math.hypot(px - domeRel.x, pz - domeRel.z);
            float maxAy = domeRel.y + (float)Math.sqrt(Math.max(0.0F, curR * curR - hDist * hDist)) - 1.2F;
            float py = Math.min(groundY + ap.y * radius + (float)Math.sin(timeSec * 1.1F + i * 1.9F) * 0.20F, maxAy);
            if (py < groundY + 0.8F) continue;
            int aa = toByte(masterA * vis * 0.46F);
            int gg = toByte(0.18F + waveBoost(dist, frontR, voidR, phase) * 0.55F);
            int uvA = packUv1(8, (i * 23) & 255);
            emitThinLine(this.wireBuilder, new Vector3f(px - sz, py, pz), new Vector3f(px - gap, py, pz), 0.011F, uvA, aa, gg);
            emitThinLine(this.wireBuilder, new Vector3f(px + gap, py, pz), new Vector3f(px + sz, py, pz), 0.011F, uvA, aa, gg);
            emitThinLine(this.wireBuilder, new Vector3f(px, py - sz, pz), new Vector3f(px, py - gap, pz), 0.011F, uvA, aa, gg);
            emitThinLine(this.wireBuilder, new Vector3f(px, py + gap, pz), new Vector3f(px, py + sz, pz), 0.011F, uvA, aa, gg);
            emitThinLine(this.wireBuilder, new Vector3f(px, py, pz - sz), new Vector3f(px, py, pz - gap), 0.011F, uvA, aa, gg);
            emitThinLine(this.wireBuilder, new Vector3f(px, py, pz + gap), new Vector3f(px, py, pz + sz), 0.011F, uvA, aa, gg);
         }

         this.solidVbo = uploadSingle(this.solidBuilder, this.solidVbo, this.hasSolid, this.solidVerts);
         this.wireVbo = uploadSingle(this.wireBuilder, this.wireVbo, this.hasWire, this.wireVerts);
         this.solidBuilder = null;
         this.wireBuilder = null;
      } catch (Throwable err) {
         if (this.diagErrorLogs < 5) {
            this.diagErrorLogs++;
            AnnihilationBladeex.LOGGER.error("[VoidDominion Diag] env.build EXCEPTION at t=" + t, err);
         }
         discardSingle(this.solidBuilder);
         discardSingle(this.wireBuilder);
         this.solidBuilder = null;
         this.wireBuilder = null;
      }
   }

   boolean hasGeometry() {
      return this.hasSolid[0] || this.hasWire[0];
   }

   int solidVertCount() {
      return this.solidVerts[0];
   }

   int wireVertCount() {
      return this.wireVerts[0];
   }

   boolean renderBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      EngineShaderProgram shader = TerminusShaders.voidMonolithBody;
      if (shader == null || !this.hasGeometry()) {
         return false;
      }
      boolean drew = false;
      if (this.hasSolid[0] && this.solidVbo != null) {
         if (ctx.hasGeoDepth()) {
            EngineGlState.enableDepthTest();
            EngineGlState.depthFunc(GL11.GL_LEQUAL);
            EngineGlState.depthMask(true);
         }
         EngineGlState.disableCull();
         drew |= this.drawNoCrt(shader, this.solidVbo, frame, ctx);
      }
      if (this.hasWire[0] && this.wireVbo != null) {
         if (ctx.hasGeoDepth()) {
            EngineGlState.enableDepthTest();
            EngineGlState.depthFunc(GL11.GL_LEQUAL);
            EngineGlState.depthMask(false);
         }
         EngineGlState.disableCull();
         drew |= this.drawNoCrt(shader, this.wireVbo, frame, ctx);
      }
      EngineGlState.depthMask(false);
      EngineGlState.disableDepthTest();
      return drew;
   }

   boolean renderHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      EngineShaderProgram shader = TerminusShaders.voidMonolithHdr;
      if (shader == null || !this.hasGeometry()) {
         return false;
      }
      boolean drew = false;
      if (ctx.hasGeoDepth()) {
         EngineGlState.enableDepthTest();
         EngineGlState.depthFunc(GL11.GL_LEQUAL);
         EngineGlState.depthMask(false);
      }
      EngineGlState.disableCull();
      if (this.hasSolid[0] && this.solidVbo != null) {
         drew |= this.drawNoCrt(shader, this.solidVbo, frame, ctx);
      }
      if (this.hasWire[0] && this.wireVbo != null) {
         drew |= this.drawNoCrt(shader, this.wireVbo, frame, ctx);
      }
      EngineGlState.disableDepthTest();
      return drew;
   }

   private boolean drawNoCrt(EngineShaderProgram shader, EngineVertexBuffer vbo, FxFrame frame, EnginePipeline.RenderContext ctx) {
      shader.setSampler("Sampler1", ctx.depthTex());
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      shader.safeGetUniform("CrtOrigin").set(0.0F, 0.0F, 0.0F, 0.0F);
      shader.safeGetUniform("CrtRight").set(1.0F, 0.0F, 0.0F, 1.0F);
      shader.safeGetUniform("CrtUp").set(0.0F, 1.0F, 0.0F, 1.0F);
      shader.safeGetUniform("CrtFwd").set(0.0F, 0.0F, 1.0F, 1.0F);
      vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
         return true;
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         EngineVertexBuffer.unbind();
      }
   }

   void destroy() {
      discardSingle(this.solidBuilder);
      discardSingle(this.wireBuilder);
      this.solidBuilder = null;
      this.wireBuilder = null;
      closeVbo(this.solidVbo);
      closeVbo(this.wireVbo);
      this.solidVbo = null;
      this.wireVbo = null;
      if (this.solidMem != null) { this.solidMem.close(); this.solidMem = null; }
      if (this.wireMem != null) { this.wireMem.close(); this.wireMem = null; }
   }

   // ───────────────────────────── 建筑测绘原语 ─────────────────────────────

   private static float waveBoost(float dist, float frontR, float voidR, int phase) {
      if (phase == 2 && frontR > 0.5F) {
         return (float)Math.exp(-Math.abs(dist - frontR) / 2.2F);
      }
      if (phase == 3 && voidR > 0.5F) {
         return (float)Math.exp(-Math.abs(dist - voidR) / 2.4F) * 0.85F;
      }
      return 0.0F;
   }

   private static void emitDatumPylon(
      BufferBuilder bb, Vector3f base, Vector3f rad, Vector3f tan, Vector3f up,
      float height, float seed01, int aByte, int gByte
   ) {
      int uv1x = packUv1(6, seed01);
      // 底座基台（宽厚纯黑钢墩）
      Vector3f plinthC = new Vector3f(base).add(0.0F, 0.42F, 0.0F);
      emitEnvBox(bb, plinthC, tan, up, rad, 0.62F, 0.42F, 0.34F, uv1x, aByte, gByte, 0, 0.15F);
      // 主竖向标尺塔身（高耸粗野主义方柱，UV0.y 按米映射每 2m 标尺刻槽）
      Vector3f shaftC = new Vector3f(base).add(0.0F, 0.84F + height * 0.5F, 0.0F);
      emitPylonShaft(bb, shaftC, tan, up, rad, 0.32F, height * 0.5F, 0.22F, height, uv1x, aByte, gByte);
      // 顶部内倾拱臂（指向天顶罗盘穹眼）
      Vector3f capC = new Vector3f(base).add(0.0F, 0.84F + height + 0.26F, 0.0F).fma(-0.55F, rad);
      emitEnvBox(bb, capC, tan, up, rad, 0.16F, 0.22F, 0.82F, uv1x, aByte, gByte, 80, 0.65F);
   }

   private static void emitPylonShaft(
      BufferBuilder bb, Vector3f c, Vector3f ax, Vector3f ay, Vector3f az,
      float hx, float hy, float hz, float metersTall, int uv1x, int aByte, int gByte
   ) {
      Vector3f[] v = new Vector3f[8];
      for (int i = 0; i < 8; i++) {
         v[i] = new Vector3f(c)
            .fma((i & 1) == 0 ? -hx : hx, ax)
            .fma((i & 2) == 0 ? -hy : hy, ay)
            .fma((i & 4) == 0 ? -hz : hz, az);
      }
      int[][] faces = { {0,1,5,4}, {2,6,7,3}, {0,4,6,2}, {1,3,7,5}, {0,2,3,1}, {4,5,7,6} };
      Vector3f[] norms = { new Vector3f(ay).negate(), ay, new Vector3f(ax).negate(), ax, new Vector3f(az).negate(), az };
      float vTop = Math.max(1.0F, metersTall * 0.5F); // 每 1.0 UV = 2 米
      for (int f = 0; f < 6; f++) {
         Vector3f n = norms[f];
         Vector3f p0 = v[faces[f][0]], p1 = v[faces[f][1]], p2 = v[faces[f][2]], p3 = v[faces[f][3]];
         boolean verticalFace = f >= 2;
         float va = 0.0F, vb = verticalFace && f >= 4 ? vTop : 0.0F, vc = verticalFace ? vTop : 1.0F, vd = verticalFace && f < 4 ? vTop : 1.0F;
         // 简化精确 UV：vertFace 的 y 分量统一映射 [0..vTop]
         if (f == 2 || f == 3) {
            emitQuad(bb, p0.x,p0.y,p0.z, 0,0, p1.x,p1.y,p1.z, 1,0, p2.x,p2.y,p2.z, 1,vTop, p3.x,p3.y,p3.z, 0,vTop,
               255, gByte, 0, aByte, uv1x, packU14(f == 2 ? 0.85F : 0.65F), packU14(0.85F), packU14(1.0F), n.x, n.y, n.z);
         } else if (f == 4 || f == 5) {
            emitQuad(bb, p0.x,p0.y,p0.z, 0,0, p1.x,p1.y,p1.z, 0,vTop, p2.x,p2.y,p2.z, 1,vTop, p3.x,p3.y,p3.z, 1,0,
               255, gByte, 120, aByte, uv1x, packU14(f == 4 ? 1.0F : 0.45F), packU14(f == 4 ? 1.0F : 0.45F), packU14(1.0F), n.x, n.y, n.z);
         } else {
            emitQuad(bb, p0.x,p0.y,p0.z, 0,0, p1.x,p1.y,p1.z, 1,0, p2.x,p2.y,p2.z, 1,1, p3.x,p3.y,p3.z, 0,1,
               255, gByte, 0, aByte, uv1x, 0, packU14(0.35F), 0, n.x, n.y, n.z);
         }
         voidUse(va + vb + vc + vd);
      }
   }

   private static void voidUse(float unused) {
      // 占位避免编译警告
   }

   private static void emitEnvBox(
      BufferBuilder bb, Vector3f c, Vector3f ax, Vector3f ay, Vector3f az,
      float hx, float hy, float hz, int uv1x, int aByte, int gByte, int accent, float auxB
   ) {
      Vector3f[] v = new Vector3f[8];
      for (int i = 0; i < 8; i++) {
         v[i] = new Vector3f(c)
            .fma((i & 1) == 0 ? -hx : hx, ax)
            .fma((i & 2) == 0 ? -hy : hy, ay)
            .fma((i & 4) == 0 ? -hz : hz, az);
      }
      int[][] faces = { {0,1,5,4}, {2,6,7,3}, {0,4,6,2}, {1,3,7,5}, {0,2,3,1}, {4,5,7,6} };
      Vector3f[] norms = { new Vector3f(ay).negate(), ay, new Vector3f(ax).negate(), ax, new Vector3f(az).negate(), az };
      int uB = packU14(auxB);
      for (int f = 0; f < 6; f++) {
         Vector3f n = norms[f];
         Vector3f p0 = v[faces[f][0]], p1 = v[faces[f][1]], p2 = v[faces[f][2]], p3 = v[faces[f][3]];
         int auxA = packU14(f == 4 || f == 1 ? 0.90F : 0.45F);
         emitQuad(bb, p0.x,p0.y,p0.z, 0,0, p1.x,p1.y,p1.z, 1,0, p2.x,p2.y,p2.z, 1,1, p3.x,p3.y,p3.z, 0,1,
            255, gByte, accent, aByte, uv1x, 0, auxA, uB, n.x, n.y, n.z);
      }
   }

   private static void emitDatumRing(
      BufferBuilder bb, Vector3f c, Vector3f baseR, Vector3f baseU, Vector3f baseF,
      float radius, float halfW, float tiltX, float yawY, float seed01, int aByte, int gByte
   ) {
      Matrix3f rot = new Matrix3f().rotationYXZ(yawY, tiltX, 0.22F);
      Vector3f r = new Vector3f(baseR).mul(rot).normalize();
      Vector3f u = new Vector3f(baseU).mul(rot).normalize();
      Vector3f f = new Vector3f(baseF).mul(rot).normalize();
      int segs = 96;
      int uv1x = packUv1(8, seed01);
      for (int i = 0; i < segs; i++) {
         float u0 = (float)i / segs, u1 = (float)(i + 1) / segs;
         float a0 = u0 * FxMath.TAU, a1 = u1 * FxMath.TAU;
         Vector3f rad0 = new Vector3f(r).mul((float)Math.cos(a0)).fma((float)Math.sin(a0), f);
         Vector3f rad1 = new Vector3f(r).mul((float)Math.cos(a1)).fma((float)Math.sin(a1), f);
         Vector3f p0 = new Vector3f(c).fma(radius, rad0);
         Vector3f p1 = new Vector3f(c).fma(radius, rad1);
         emitQuad(bb,
            p0.x - u.x * halfW, p0.y - u.y * halfW, p0.z - u.z * halfW, u0, 0.0F,
            p1.x - u.x * halfW, p1.y - u.y * halfW, p1.z - u.z * halfW, u1, 0.0F,
            p1.x + u.x * halfW, p1.y + u.y * halfW, p1.z + u.z * halfW, u1, 1.0F,
            p0.x + u.x * halfW, p0.y + u.y * halfW, p0.z + u.z * halfW, u0, 1.0F,
            255, gByte, 0, aByte, uv1x, packU14(1.0F), packU14(0.55F), 0, rad0.x, rad0.y, rad0.z);
      }
   }

   private static void emitThinLine(
      BufferBuilder bb, Vector3f a, Vector3f b, float halfW, int uv1x, int aByte, int gByte
   ) {
      emitCameraRibbon(bb, a, b, halfW, 0.0F, 1.0F, 255, gByte, 0, aByte, uv1x, 0, packU14(0.85F), 0);
   }
}
