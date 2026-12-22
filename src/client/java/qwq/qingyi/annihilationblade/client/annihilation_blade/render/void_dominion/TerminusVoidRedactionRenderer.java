package qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion;

import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;

import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.annihilation_blade.logic.VoidDominionPattern;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
import qwq.qingyi.annihilationblade.modern_ui.TerminusRedactionAtlas;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.FxMath;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.Collection;
import java.util.Set;
import javax.annotation.Nullable;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import static qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion.TerminusVoidDominionNode.*;

/**
 * 虚无权域 {@code [REDACTED]} 交错涂黑封条、编目倒计时铭牌与中枢 3D 判决铭文弧渲染器。
 * <p>
 * <ul>
 *   <li>取代旧版素面纯黑立方体：处决瞬间拍上 2~3 条微倾交错的纯黑机密封条（矢量 {@code [REDACTED]} + 条形码）；</li>
 *   <li>编目期于目标顶角悬停 {@code OBJ-XX // 0.XX} 实时倒计时铭牌；</li>
 *   <li>中枢 ∅ 外围悬停两条微倾 3D 曲面判决铭文弧：装有 Modern UI 时自动采样 {@link TerminusRedactionAtlas}
 *       4 槽四语言高清矢量 SDF 图集，未安装时无缝回退 {@code ab_void_glyphs.glsl} 纯矢量字形。</li>
 * </ul>
 */
public final class TerminusVoidRedactionRenderer {
   @Nullable private ByteBufferBuilder memory;
   @Nullable private BufferBuilder builder;
   @Nullable private EngineVertexBuffer vbo;
   private final boolean[] hasData = new boolean[1];
   private final int[] vertCount = new int[1];
   private int diagErrorLogs;
   private int diagDrawLogs;
   private float lastArcAlpha;

   void build(
      FxFrame frame,
      Vector3f domeRel,
      Vector3f basisRight,
      Vector3f basisUp,
      Vector3f basisFwd,
      float scale,
      float t,
      float alpha,
      float vSquish,
      Collection<TargetEntry> targets,
      Set<Integer> activeIds
   ) {
      this.hasData[0] = false;
      if (alpha <= 0.003F || vSquish > 0.85F) {
         return;
      }
      float crtFade = 1.0F - FxMath.window(vSquish, 0.20F, 0.85F);
      float masterA = alpha * crtFade;
      Vector3f camRight = new Vector3f(frame.left).negate().normalize();
      Vector3f camUp = new Vector3f(frame.up).normalize();
      Vector3f camFwd = new Vector3f(camRight).cross(camUp).normalize();

      discardSingle(this.builder); this.builder = null;
      if (this.memory == null) this.memory = new ByteBufferBuilder(131072);
      this.builder = new BufferBuilder(this.memory, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      try {
         // 1. 中枢 ∅ 外围前后对称双对微倾 3D 曲面判决铭文弧（覆盖四语言 0..3 全部槽位，360° 绕行均可正读）
         float arcIn = FxMath.window(t, VoidDominionPattern.EXPAND_END_TICK - 2.0F, VoidDominionPattern.EXPAND_END_TICK + 4.0F);
         float arcOut = 1.0F - FxMath.window(t, VoidDominionPattern.COLLAPSE_TICK + 2.0F, VoidDominionPattern.COLLAPSE_TICK + 8.0F);
         float arcAlpha = masterA * arcIn * arcOut;
         this.lastArcAlpha = arcAlpha;
         if (arcAlpha > 0.01F) {
            float arcR = 4.22F * scale;
            emitInscriptionArc(this.builder, domeRel, basisRight, basisUp, basisFwd,
               arcR, 0.56F * scale, 0.24F, 0.14F, 0, t * 0.0042F, 0.0F, arcAlpha * 0.96F);
            emitInscriptionArc(this.builder, domeRel, basisRight, basisUp, basisFwd,
               arcR * 0.94F, 0.48F * scale, -0.28F, -0.16F, 1, -t * 0.0036F, 0.0F, arcAlpha * 0.88F);
            emitInscriptionArc(this.builder, domeRel, basisRight, basisUp, basisFwd,
               arcR, 0.56F * scale, 0.24F, 0.14F, 2, t * 0.0042F, (float)Math.PI, arcAlpha * 0.96F);
            emitInscriptionArc(this.builder, domeRel, basisRight, basisUp, basisFwd,
               arcR * 0.94F, 0.48F * scale, -0.28F, -0.16F, 3, -t * 0.0036F, (float)Math.PI, arcAlpha * 0.88F);
         }

         float catalogIn = FxMath.window(t, VoidDominionPattern.EXPAND_END_TICK + 1.0F, VoidDominionPattern.EXPAND_END_TICK + 4.5F);
         for (TargetEntry target : targets) {
            boolean aliveInDomain = activeIds.contains(target.entityId) && target.impactAge < 0;
            // 2. 编目期 OBJ-XX // 0.XX 实时倒计时铭牌（Tier 0 & Tier 1）
            if (aliveInDomain && target.tier <= 1 && catalogIn > 0.01F && t < VoidDominionPattern.COLLAPSE_TICK) {
               float remSec = Math.max(0.0F, (target.eraseTick - t) / 20.0F);
               int cs = Mth.clamp(Math.round(remSec * 100.0F), 0, 999);
               float bw = (target.tier == 0 ? 1.24F : 0.96F) * scale;
               float bh = 0.22F * scale;
               // 左缘严格对齐 45° 引线折角 (0.34*scale)，底缘轻坐于水平托线 (h + 0.42*scale) 之上
               Vector3f pos = frame.rel(target.foot.add(0.0, target.height + 0.44F * scale + bh * 0.5F, 0.0))
                  .fma(0.34F * scale + bw * 0.5F, camRight);
               // 远距离（如球外俯视）柔和淡出小铭牌，消除黑地面上洒满白芝麻 'T' 字点
               float distFade = 1.0F - FxMath.window(pos.length(), 22.0F, 34.0F);
               if (distFade > 0.04F) {
                  float reveal = FxMath.easeOutCubic(catalogIn);
                  emitStrip(this.builder, pos, camRight, camUp, camFwd, bw, bh, 0.0F,
                     packUv1(1, target.catalogIndex), packU14(reveal), cs, 0, masterA * distFade * (target.tier == 0 ? 0.95F : 0.72F));
               }
            }

            // 3. 处决期交错 [REDACTED] 纯黑涂黑封条（Tier 0=3条 / Tier 1=2条 / Tier 2=1条）
            if (target.impactAge >= 0) {
               float elapsed = t - target.impactAge;
               if (elapsed < 0.0F || elapsed > 12.0F) {
                  continue;
               }
               int stripCount = (target.tier == 0) ? 3 : ((target.tier == 1) ? 2 : 1);
               float baseW = Math.max(1.25F, target.width * 1.85F) * scale;
               float baseH = Mth.clamp(target.height * 0.19F, 0.20F, 0.34F) * scale;
               for (int s = 0; s < stripCount; s++) {
                  float delay = s * 0.55F;
                  float localT = elapsed - delay;
                  if (localT < 0.0F) continue;
                  float reveal = FxMath.easeOutCubic(FxMath.window(localT, 0.0F, 1.15F));
                  float dissolve = FxMath.window(localT, 7.6F, 11.4F);
                  float yFrac = (stripCount == 1) ? 0.0F : ((stripCount == 2) ? (s == 0 ? 0.24F : -0.22F) : ((s - 1) * 0.28F));
                  float tiltDeg = (s == 0 ? -5.5F : (s == 1 ? 3.8F : -2.2F)) + (target.seed01 - 0.5F) * 4.0F;
                  float xOff = (s == 1 ? 0.10F : -0.06F) * target.width;
                  // 严格拉出至实体前表面外侧（避免被共享 D24 切片实体网格遮挡中部文字！）
                  float frontPull = target.width * 0.64F + 0.14F + s * 0.045F;
                  Vector3f pos = frame.rel(target.center.add(0.0, yFrac * target.height, 0.0))
                     .fma(xOff, camRight)
                     .fma(-frontPull, camFwd);
                  float w = baseW * (s == 0 ? 1.05F : (s == 1 ? 0.92F : 0.78F));
                  emitStrip(this.builder, pos, camRight, camUp, camFwd, w, baseH, (float)Math.toRadians(tiltDeg),
                     packUv1(0, (target.catalogIndex + s * 17) & 255), packU14(reveal), 0, packU14(dissolve), masterA * 0.98F);
               }
            }
         }

         this.vbo = uploadSingle(this.builder, this.vbo, this.hasData, this.vertCount);
         this.builder = null;
      } catch (Throwable err) {
         if (this.diagErrorLogs < 5) {
            this.diagErrorLogs++;
            AnnihilationBladeex.LOGGER.error("[VoidDominion Diag] redaction.build EXCEPTION at t=" + t, err);
         }
         discardSingle(this.builder);
         this.builder = null;
      }
   }

   boolean hasGeometry() {
      return this.hasData[0];
   }

   boolean renderBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return this.draw(TerminusShaders.voidRedactionBody, frame, ctx);
   }

   boolean renderHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return this.draw(TerminusShaders.voidRedactionHdr, frame, ctx);
   }

   private boolean draw(@Nullable EngineShaderProgram shader, FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (shader == null || !this.hasData[0] || this.vbo == null) {
         return false;
      }
      int atlasTex = TerminusRedactionAtlas.INSTANCE.ensureBakedTexture();
      boolean atlasReady = atlasTex != 0;
      if (ctx.hasGeoDepth()) {
         EngineGlState.enableDepthTest();
         EngineGlState.depthFunc(GL11.GL_LEQUAL);
         EngineGlState.depthMask(false);
      }
      EngineGlState.disableCull();
      // 修复：必须调用 shader.setSampler 而非 RenderSystem.setShaderTexture，确保 Sampler1 真正绑定场景深度！
      shader.setSampler("Sampler1", ctx.depthTex());
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      shader.safeGetUniform("AtlasMeta").set(atlasReady ? 1.0F : 0.0F, (float)TerminusRedactionAtlas.SLOT_COUNT, 0.0F, 0.0F);
      boolean log = this.diagDrawLogs < 2;
      if (log) this.diagDrawLogs++;
      this.vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindOptional2D(shader.getId(), "AtlasTex", GlGuard.WING_ATLAS_UNIT, atlasReady ? atlasTex : ctx.blueNoiseTex());
         this.vbo.draw();
         if (log) {
            AnnihilationBladeex.LOGGER.info(
               "[VoidDominion Diag] redaction.draw: prog={} depthTex={} atlasReady={} atlasTex={} verts={} arcAlpha={} glErr={}",
               shader.getId(), ctx.depthTex(), atlasReady, atlasTex, this.vertCount[0],
               Math.round(this.lastArcAlpha * 1000.0F) / 1000.0F, GL11.glGetError()
            );
         }
         return true;
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         EngineVertexBuffer.unbind();
         EngineGlState.disableDepthTest();
      }
   }

   int vertCount() {
      return this.vertCount[0];
   }

   void destroy() {
      discardSingle(this.builder);
      this.builder = null;
      closeVbo(this.vbo);
      this.vbo = null;
      if (this.memory != null) { this.memory.close(); this.memory = null; }
   }

   private static void emitStrip(
      BufferBuilder bb, Vector3f c, Vector3f camR, Vector3f camU, Vector3f camF,
      float width, float height, float tiltRad,
      int uv1x, int uv1y, int uv2x, int uv2y, float alpha
   ) {
      int aByte = toByte(alpha);
      if (aByte <= 2) return;
      float ct = (float)Math.cos(tiltRad), st = (float)Math.sin(tiltRad);
      Vector3f rx = new Vector3f(camR).mul(ct).fma(st, camU).mul(width * 0.5F);
      Vector3f ry = new Vector3f(camR).mul(-st).fma(ct, camU).mul(height * 0.5F);
      emitQuad(
         bb,
         c.x - rx.x - ry.x, c.y - rx.y - ry.y, c.z - rx.z - ry.z, 0.0F, 0.0F,
         c.x + rx.x - ry.x, c.y + rx.y - ry.y, c.z + rx.z - ry.z, 1.0F, 0.0F,
         c.x + rx.x + ry.x, c.y + rx.y + ry.y, c.z + rx.z + ry.z, 1.0F, 1.0F,
         c.x - rx.x + ry.x, c.y - rx.y + ry.y, c.z - rx.z + ry.z, 0.0F, 1.0F,
         255, 255, 255, aByte, uv1x, uv1y, uv2x, uv2y, -camF.x, -camF.y, -camF.z
      );
   }

   private static void emitInscriptionArc(
      BufferBuilder bb, Vector3f c, Vector3f baseR, Vector3f baseU, Vector3f baseF,
      float radius, float bandH, float tiltX, float tiltZ, int slotIdx, float spin, float phaseOffsetRad, float alpha
   ) {
      int aByte = toByte(alpha);
      if (aByte <= 2) return;
      Matrix3f rot = new Matrix3f().rotationYXZ(0.0F, tiltX, tiltZ);
      Vector3f r = new Vector3f(baseR).mul(rot).normalize();
      Vector3f u = new Vector3f(baseU).mul(rot).normalize();
      Vector3f f = new Vector3f(baseF).mul(rot).normalize();
      int segs = 48;
      float halfH = bandH * 0.5F;
      float spanRad = (float)Math.toRadians(124.0);
      // 面向 +basisFwd（施法者）居中，且角位置递减使 f=0..1 严格从左至右正读（绝不镜像！）
      float centerA = (float)(Math.PI * 0.5) + spin * FxMath.TAU + phaseOffsetRad;
      int uv1x = packUv1(2, slotIdx & 3);
      for (int i = 0; i < segs; i++) {
         float f0 = (float)i / segs;
         float f1 = (float)(i + 1) / segs;
         float a0 = centerA + (0.5F - f0) * spanRad;
         float a1 = centerA + (0.5F - f1) * spanRad;
         // 两端柔和渐隐
         float fade0 = Math.min(f0 / 0.14F, (1.0F - f0) / 0.14F);
         float fade1 = Math.min(f1 / 0.14F, (1.0F - f1) / 0.14F);
         int ab0 = toByte(alpha * Mth.clamp(fade0, 0.0F, 1.0F));
         int ab1 = toByte(alpha * Mth.clamp(fade1, 0.0F, 1.0F));
         float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
         float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
         Vector3f p0 = new Vector3f(c).fma(c0 * radius, r).fma(s0 * radius, f);
         Vector3f p1 = new Vector3f(c).fma(c1 * radius, r).fma(s1 * radius, f);
         Vector3f n0 = new Vector3f(r).mul(c0).fma(s0, f);
         Vector3f n1 = new Vector3f(r).mul(c1).fma(s1, f);
         emitVert(bb, p0.x - u.x * halfH, p0.y - u.y * halfH, p0.z - u.z * halfH, 255, 255, 255, ab0, f0, 0.0F, uv1x, 16383, slotIdx, 0, n0.x, n0.y, n0.z);
         emitVert(bb, p1.x - u.x * halfH, p1.y - u.y * halfH, p1.z - u.z * halfH, 255, 255, 255, ab1, f1, 0.0F, uv1x, 16383, slotIdx, 0, n1.x, n1.y, n1.z);
         emitVert(bb, p1.x + u.x * halfH, p1.y + u.y * halfH, p1.z + u.z * halfH, 255, 255, 255, ab1, f1, 1.0F, uv1x, 16383, slotIdx, 0, n1.x, n1.y, n1.z);
         emitVert(bb, p0.x - u.x * halfH, p0.y - u.y * halfH, p0.z - u.z * halfH, 255, 255, 255, ab0, f0, 0.0F, uv1x, 16383, slotIdx, 0, n0.x, n0.y, n0.z);
         emitVert(bb, p1.x + u.x * halfH, p1.y + u.y * halfH, p1.z + u.z * halfH, 255, 255, 255, ab1, f1, 1.0F, uv1x, 16383, slotIdx, 0, n1.x, n1.y, n1.z);
         emitVert(bb, p0.x + u.x * halfH, p0.y + u.y * halfH, p0.z + u.z * halfH, 255, 255, 255, ab0, f0, 1.0F, uv1x, 16383, slotIdx, 0, n0.x, n0.y, n0.z);
      }
   }
}
