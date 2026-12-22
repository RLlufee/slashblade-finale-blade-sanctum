package qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion;

import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;

import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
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
import javax.annotation.Nullable;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import static qwq.qingyi.annihilationblade.client.annihilation_blade.render.void_dominion.TerminusVoidDominionNode.*;

/**
 * 中枢 ∅ 真 3D 粗野主义精密天文测绘巨构构建与渲染器（共享 D24 硬件自遮挡）。
 * <p>
 * 锚定施法瞬间水平前向（非永远贴脸 billboard），允许玩家 360° 绕行观测，五层结构：
 * <ol>
 *   <li><b>绝对黑曜日蚀球核</b>（24×36 平滑球，写 D24，彻底消除旧版灰雾）；</li>
 *   <li><b>双半错位厚壁 ∅ 建筑主环</b>（8 顶点倒角纯黑钢环，72 段/半，两处 45° 机械断口 + 端面高亮）；</li>
 *   <li><b>三轴非对称浑天仪钢轨</b>（3 道异面极细纯黑六棱钢轨，仅短段游标弧发光）；</li>
 *   <li><b>72/12 瑞士腕表级解析刻度盘</b>（不写深度 {@code dialVbo}，彻底取代旧版模糊 48 段轮胎）；</li>
 *   <li><b>4 组立体倒角 {@code L/[} 黑钢卡钳块</b> + <b>贯穿「/」纯黑实心终焉裁切巨刃</b>。</li>
 * </ol>
 */
public final class TerminusVoidMeshBuilder {
   @Nullable private ByteBufferBuilder solidMem;
   @Nullable private ByteBufferBuilder dialMem;
   @Nullable private BufferBuilder solidBuilder;
   @Nullable private BufferBuilder dialBuilder;
   @Nullable private EngineVertexBuffer solidVbo;
   @Nullable private EngineVertexBuffer dialVbo;
   private final boolean[] hasSolid = new boolean[1];
   private final boolean[] hasDial = new boolean[1];
   private final int[] solidVerts = new int[1];
   private final int[] dialVerts = new int[1];
   private int diagBuildLogs;
   private int diagBodyLogs;
   private int diagHdrLogs;
   private int diagErrorLogs;
   private int lastDiagStage = -1;

   // 10 顶点严格对称倒角八边形厚壁主环截面（CCW，大面保持哑光纯黑钢体，仅外尖棱 auxA=1 与内凹槽 auxB=1 勾勒锐利白锋）
   private static final float[] RING_U = {  1.00F,  0.72F, -0.72F, -1.00F, -0.78F, -0.78F, -1.00F, -0.72F,  0.72F,  1.00F };
   private static final float[] RING_V = {  0.52F,  1.00F,  1.00F,  0.52F,  0.18F, -0.18F, -0.52F, -1.00F, -1.00F, -0.52F };
   private static final float[] RING_A = {  1.00F,  0.22F,  0.10F,  0.14F,  0.00F,  0.00F,  0.14F,  0.10F,  0.22F,  1.00F };
   private static final float[] RING_B = {  0.00F,  0.00F,  0.00F,  0.08F,  1.00F,  1.00F,  0.08F,  0.00F,  0.00F,  0.00F };

   // 缓存当前帧 CRT 变形参数
   private final Vector3f crtOrigin = new Vector3f();
   private final Vector3f crtRight = new Vector3f(1.0F, 0.0F, 0.0F);
   private final Vector3f crtUp = new Vector3f(0.0F, 1.0F, 0.0F);
   private final Vector3f crtFwd = new Vector3f(0.0F, 0.0F, 1.0F);
   private float crtActive;
   private float crtScaleX = 1.0F;
   private float crtScaleY = 1.0F;
   private float crtScaleZ = 1.0F;

   /** 根据当前动画状态重建巨构双 VBO（每渲染帧至多 1 次）。 */
   void build(
      FxFrame frame,
      Vector3f centerRel,
      Vector3f basisRight,
      Vector3f basisUp,
      Vector3f basisFwd,
      float scale,
      float t,
      float alpha,
      float deploy01,
      float glowBoost01,
      float vSquish,
      float hSquish,
      float collapseProg
   ) {
      this.hasSolid[0] = false;
      this.hasDial[0] = false;
      this.solidVerts[0] = 0;
      this.dialVerts[0] = 0;
      if (alpha <= 0.003F || deploy01 <= 0.003F) {
         if (this.diagBuildLogs < 3) {
            this.diagBuildLogs++;
            AnnihilationBladeex.LOGGER.info(
               "[VoidDominion Diag] monolith.build skipped: t={} alpha={} deploy01={} scale={} centerRel=({},{},{})",
               round2(t), round3(alpha), round3(deploy01), round3(scale),
               round2(centerRel.x), round2(centerRel.y), round2(centerRel.z)
            );
         }
         return;
      }

      // 更新物理 CRT 变形轴（严格对齐相机屏幕横/纵轴，确保压成绝对水平白炽线）
      this.crtOrigin.set(centerRel);
      this.crtRight.set(frame.left).negate().normalize();
      this.crtUp.set(frame.up).normalize();
      this.crtFwd.set(this.crtRight).cross(this.crtUp).normalize();
      this.crtActive = (vSquish > 0.001F || hSquish > 0.001F) ? 1.0F : 0.0F;
      this.crtScaleY = Mth.lerp(vSquish, 1.0F, 0.0035F);
      this.crtScaleX = Mth.lerp(hSquish, 1.0F, 0.0025F);
      this.crtScaleZ = Mth.lerp(Math.max(vSquish, hSquish), 1.0F, 0.10F);

      float s = scale * deploy01;
      int aByte = toByte(alpha);
      int gByte = toByte(glowBoost01);

      discardSingle(this.solidBuilder); this.solidBuilder = null;
      discardSingle(this.dialBuilder); this.dialBuilder = null;
      if (this.solidMem == null) this.solidMem = new ByteBufferBuilder(262144);
      if (this.dialMem == null) this.dialMem = new ByteBufferBuilder(16384);
      this.solidBuilder = new BufferBuilder(this.solidMem, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      this.dialBuilder = new BufferBuilder(this.dialMem, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);
      try {
         // 1. 绝对黑曜日蚀球核（24×36）
         float coreR = 0.90F * s * (1.0F + 0.14F * collapseProg);
         emitEclipseSphere(this.solidBuilder, centerRel, coreR, 24, 36, aByte, gByte);

         // 2. 双半错位厚壁 ∅ 建筑主环（两处 45° 机械断口，前后错开 ±0.19*s 立体纵深）
         float ringR = 2.42F * s * (1.0F + 0.03F * (float)Math.sin(t * 0.24F));
         float halfRad = 0.120F * s;
         float halfAx = 0.092F * s;
         float breakAngle = (float)Math.toRadians(132.0); // 45° 斜轴对齐贯穿巨刃
         float gapHalf = (float)Math.toRadians(13.5) * (1.0F + 0.55F * (1.0F - deploy01));
         float spinMain = t * 0.006F;

         Vector3f frontOff = new Vector3f(centerRel).fma(0.19F * s, basisFwd);
         Vector3f backOff = new Vector3f(centerRel).fma(-0.19F * s, basisFwd);
         emitSplitOctRing(this.solidBuilder, frontOff, basisRight, basisUp, basisFwd,
            ringR, halfRad, halfAx, breakAngle + gapHalf + spinMain, breakAngle + (float)Math.PI - gapHalf + spinMain,
            64, 0.12F, aByte, gByte);
         emitSplitOctRing(this.solidBuilder, backOff, basisRight, basisUp, basisFwd,
            ringR, halfRad, halfAx, breakAngle + (float)Math.PI + gapHalf + spinMain, breakAngle + FxMath.TAU - gapHalf + spinMain,
            64, 0.62F, aByte, gByte);

         // 3. 三轴非对称浑天仪钢轨（极细六棱黑钢，局部短游标弧发光）
         emitArmillaryTrack(this.solidBuilder, centerRel, basisRight, basisUp, basisFwd,
            1.88F * s, 0.024F * s, 0.62F + t * 0.018F, -0.45F + t * 0.011F, 0.25F, 0.18F, aByte, gByte);
         emitArmillaryTrack(this.solidBuilder, centerRel, basisRight, basisUp, basisFwd,
            2.82F * s, 0.028F * s, -0.78F - t * 0.014F, 0.58F + t * 0.009F, -0.35F, 0.54F, aByte, gByte);
         emitArmillaryTrack(this.solidBuilder, centerRel, basisRight, basisUp, basisFwd,
            3.18F * s, 0.022F * s, 0.34F + t * 0.021F, 0.92F - t * 0.013F, 0.80F, 0.83F, aByte, gByte);

         // 4. 72/12 瑞士腕表级解析刻度盘（不写深度 dialVbo）
         float dialR = 3.55F * s;
         Vector3f du = new Vector3f(basisRight).mul(dialR);
         Vector3f dv = new Vector3f(basisUp).mul(dialR);
         emitQuad(
            this.dialBuilder,
            centerRel.x - du.x - dv.x, centerRel.y - du.y - dv.y, centerRel.z - du.z - dv.z, -1.0F, -1.0F,
            centerRel.x + du.x - dv.x, centerRel.y + du.y - dv.y, centerRel.z + du.z - dv.z,  1.0F, -1.0F,
            centerRel.x + du.x + dv.x, centerRel.y + du.y + dv.y, centerRel.z + du.z + dv.z,  1.0F,  1.0F,
            centerRel.x - du.x + dv.x, centerRel.y - du.y + dv.y, centerRel.z - du.z + dv.z, -1.0F,  1.0F,
            255, gByte, 0, aByte,
            packUv1(3, 0.0F), 0, 0, 0,
            basisFwd.x, basisFwd.y, basisFwd.z
         );

         // 5. 4 组立体倒角 L/[ 黑钢卡钳块（取代旧版火柴棍 T）
         float clampR = (3.66F + 0.12F * (float)Math.sin(t * 0.22F) - 0.55F * collapseProg) * s;
         for (int i = 0; i < 4; i++) {
            float ang = i * (float)(Math.PI * 0.5) + spinMain * 1.4F;
            emitCaliperClamp(this.solidBuilder, centerRel, basisRight, basisUp, basisFwd, clampR, ang, s, aByte, gByte);
         }

         // 6. 贯穿「/」终焉裁切巨刃（双面纯黑实心 + 单侧剃刀白锋，穿越双半主环 45° 断口）
         float slashAng = (float)Math.toRadians(132.0) + spinMain * 0.5F;
         Vector3f bladeDir = new Vector3f(basisRight).mul((float)Math.cos(slashAng)).fma((float)Math.sin(slashAng), basisUp).normalize();
         Vector3f bladeSide = new Vector3f(basisFwd).cross(bladeDir).normalize();
         emitGuillotineBlade(this.solidBuilder, centerRel, bladeDir, bladeSide, basisFwd, 3.92F * s, 0.185F * s, 0.086F * s, aByte, gByte);

         this.solidVbo = uploadSingle(this.solidBuilder, this.solidVbo, this.hasSolid, this.solidVerts);
         this.dialVbo = uploadSingle(this.dialBuilder, this.dialVbo, this.hasDial, this.dialVerts);
         this.solidBuilder = null;
         this.dialBuilder = null;
         int stage = t < 16.0F ? 0 : (t < 30.0F ? 1 : (t < 61.0F ? 2 : (t < 78.0F ? 3 : 4)));
         if (this.diagBuildLogs < 6 && (stage != this.lastDiagStage || !this.hasSolid[0])) {
            this.lastDiagStage = stage;
            this.diagBuildLogs++;
            AnnihilationBladeex.LOGGER.info(
               "[VoidDominion Diag] monolith.build OK: t={} stage={} s={} alpha={} deploy={} glow={} vSq={} hSq={} centerRel=({},{},{}) solid={}(verts={}) dial={}(verts={}) basisR=({},{},{}) basisU=({},{},{}) basisF=({},{},{})",
               round2(t), stage, round3(s), round3(alpha), round3(deploy01), round3(glowBoost01),
               round3(vSquish), round3(hSquish),
               round2(centerRel.x), round2(centerRel.y), round2(centerRel.z),
               this.hasSolid[0], this.solidVerts[0], this.hasDial[0], this.dialVerts[0],
               round2(basisRight.x), round2(basisRight.y), round2(basisRight.z),
               round2(basisUp.x), round2(basisUp.y), round2(basisUp.z),
               round2(basisFwd.x), round2(basisFwd.y), round2(basisFwd.z)
            );
         }
      } catch (Throwable err) {
         if (this.diagErrorLogs < 5) {
            this.diagErrorLogs++;
            AnnihilationBladeex.LOGGER.error("[VoidDominion Diag] monolith.build EXCEPTION at t=" + round2(t), err);
         }
         discardSingle(this.solidBuilder);
         discardSingle(this.dialBuilder);
         this.solidBuilder = null;
         this.dialBuilder = null;
      }
   }

   boolean hasGeometry() {
      return this.hasSolid[0] || this.hasDial[0];
   }

   boolean renderBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      EngineShaderProgram shader = TerminusShaders.voidMonolithBody;
      if (shader == null || !this.hasGeometry()) {
         if (this.diagBodyLogs < 3) {
            this.diagBodyLogs++;
            AnnihilationBladeex.LOGGER.warn(
               "[VoidDominion Diag] monolith.renderBody skipped: shaderNull={} hasSolid={} hasDial={} solidVerts={} dialVerts={}",
               shader == null, this.hasSolid[0], this.hasDial[0], this.solidVerts[0], this.dialVerts[0]
            );
         }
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
         drew |= this.drawVbo("body/solid", shader, this.solidVbo, frame, ctx);
      }
      if (this.hasDial[0] && this.dialVbo != null) {
         if (ctx.hasGeoDepth()) {
            EngineGlState.enableDepthTest();
            EngineGlState.depthFunc(GL11.GL_LEQUAL);
            EngineGlState.depthMask(false);
         }
         EngineGlState.disableCull();
         drew |= this.drawVbo("body/dial", shader, this.dialVbo, frame, ctx);
      }
      EngineGlState.depthMask(false);
      EngineGlState.disableDepthTest();
      return drew;
   }

   boolean renderHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      EngineShaderProgram shader = TerminusShaders.voidMonolithHdr;
      if (shader == null || !this.hasGeometry()) {
         if (this.diagHdrLogs < 3) {
            this.diagHdrLogs++;
            AnnihilationBladeex.LOGGER.warn(
               "[VoidDominion Diag] monolith.renderHdr skipped: shaderNull={} hasSolid={} hasDial={} solidVerts={} dialVerts={}",
               shader == null, this.hasSolid[0], this.hasDial[0], this.solidVerts[0], this.dialVerts[0]
            );
         }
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
         drew |= this.drawVbo("hdr/solid", shader, this.solidVbo, frame, ctx);
      }
      if (this.hasDial[0] && this.dialVbo != null) {
         drew |= this.drawVbo("hdr/dial", shader, this.dialVbo, frame, ctx);
      }
      EngineGlState.disableDepthTest();
      return drew;
   }

   private boolean drawVbo(String tag, EngineShaderProgram shader, EngineVertexBuffer vbo, FxFrame frame, EnginePipeline.RenderContext ctx) {
      // 修复：必须调用 shader.setSampler 而非 RenderSystem.setShaderTexture，确保 MC EngineShaderProgram.apply 真正绑定 Sampler1 深度图！
      shader.setSampler("Sampler1", ctx.depthTex());
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      shader.safeGetUniform("CrtOrigin").set(this.crtOrigin.x, this.crtOrigin.y, this.crtOrigin.z, this.crtActive);
      shader.safeGetUniform("CrtRight").set(this.crtRight.x, this.crtRight.y, this.crtRight.z, this.crtScaleX);
      shader.safeGetUniform("CrtUp").set(this.crtUp.x, this.crtUp.y, this.crtUp.z, this.crtScaleY);
      shader.safeGetUniform("CrtFwd").set(this.crtFwd.x, this.crtFwd.y, this.crtFwd.z, this.crtScaleZ);
      boolean isBody = tag.startsWith("body/");
      boolean shouldLog = isBody ? (this.diagBodyLogs < 2) : (this.diagHdrLogs < 2);
      if (shouldLog) {
         if (isBody) this.diagBodyLogs++;
         else this.diagHdrLogs++;
      }
      int errBefore = shouldLog ? GL11.glGetError() : 0;
      vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
         if (shouldLog) {
            int errAfter = GL11.glGetError();
            AnnihilationBladeex.LOGGER.info(
               "[VoidDominion Diag] monolith.draw {}: prog={} hasGeoDepth={} depthTex={} noise3dTex={} size={}x{} glErrBefore={} glErrAfter={} solidVerts={} dialVerts={} crtActive={}",
               tag, shader.getId(), ctx.hasGeoDepth(), ctx.depthTex(), ctx.noise3dTex(),
               ctx.width(), ctx.height(), errBefore, errAfter, this.solidVerts[0], this.dialVerts[0], round3(this.crtActive)
            );
         }
         return true;
      } catch (Throwable err) {
         if (this.diagErrorLogs < 5) {
            this.diagErrorLogs++;
            AnnihilationBladeex.LOGGER.error("[VoidDominion Diag] monolith.draw EXCEPTION tag=" + tag, err);
         }
         return false;
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         EngineVertexBuffer.unbind();
      }
   }

   int solidVertCount() {
      return this.solidVerts[0];
   }

   int dialVertCount() {
      return this.dialVerts[0];
   }

   private static float round2(float v) {
      return Math.round(v * 100.0F) / 100.0F;
   }

   private static float round3(float v) {
      return Math.round(v * 1000.0F) / 1000.0F;
   }

   void destroy() {
      discardSingle(this.solidBuilder);
      discardSingle(this.dialBuilder);
      this.solidBuilder = null;
      this.dialBuilder = null;
      closeVbo(this.solidVbo);
      closeVbo(this.dialVbo);
      this.solidVbo = null;
      this.dialVbo = null;
      if (this.solidMem != null) { this.solidMem.close(); this.solidMem = null; }
      if (this.dialMem != null) { this.dialMem.close(); this.dialMem = null; }
   }

   // ───────────────────────────── 精密 3D 几何原语 ─────────────────────────────

   private static void emitEclipseSphere(BufferBuilder bb, Vector3f c, float r, int stacks, int slices, int aByte, int gByte) {
      int uv1x = packUv1(0, 0.0F);
      for (int i = 0; i < stacks; i++) {
         float v0 = (float)i / stacks;
         float v1 = (float)(i + 1) / stacks;
         float phi0 = v0 * (float)Math.PI;
         float phi1 = v1 * (float)Math.PI;
         float sp0 = (float)Math.sin(phi0), cp0 = (float)Math.cos(phi0);
         float sp1 = (float)Math.sin(phi1), cp1 = (float)Math.cos(phi1);
         for (int j = 0; j < slices; j++) {
            float u0 = (float)j / slices;
            float u1 = (float)(j + 1) / slices;
            float th0 = u0 * FxMath.TAU;
            float th1 = u1 * FxMath.TAU;
            float ct0 = (float)Math.cos(th0), st0 = (float)Math.sin(th0);
            float ct1 = (float)Math.cos(th1), st1 = (float)Math.sin(th1);

            float nx00 = sp0 * ct0, ny00 = cp0, nz00 = sp0 * st0;
            float nx10 = sp0 * ct1, ny10 = cp0, nz10 = sp0 * st1;
            float nx11 = sp1 * ct1, ny11 = cp1, nz11 = sp1 * st1;
            float nx01 = sp1 * ct0, ny01 = cp1, nz01 = sp1 * st0;

            emitVert(bb, c.x + nx00 * r, c.y + ny00 * r, c.z + nz00 * r, 255, gByte, 0, aByte, u0, v0, uv1x, 0, 0, 0, nx00, ny00, nz00);
            emitVert(bb, c.x + nx01 * r, c.y + ny01 * r, c.z + nz01 * r, 255, gByte, 0, aByte, u0, v1, uv1x, 0, 0, 0, nx01, ny01, nz01);
            emitVert(bb, c.x + nx11 * r, c.y + ny11 * r, c.z + nz11 * r, 255, gByte, 0, aByte, u1, v1, uv1x, 0, 0, 0, nx11, ny11, nz11);

            emitVert(bb, c.x + nx00 * r, c.y + ny00 * r, c.z + nz00 * r, 255, gByte, 0, aByte, u0, v0, uv1x, 0, 0, 0, nx00, ny00, nz00);
            emitVert(bb, c.x + nx11 * r, c.y + ny11 * r, c.z + nz11 * r, 255, gByte, 0, aByte, u1, v1, uv1x, 0, 0, 0, nx11, ny11, nz11);
            emitVert(bb, c.x + nx10 * r, c.y + ny10 * r, c.z + nz10 * r, 255, gByte, 0, aByte, u1, v0, uv1x, 0, 0, 0, nx10, ny10, nz10);
         }
      }
   }

   private static void emitSplitOctRing(
      BufferBuilder bb, Vector3f c, Vector3f right, Vector3f up, Vector3f fwd,
      float radius, float halfRad, float halfAx, float startAng, float endAng,
      int segs, float seed01, int aByte, int gByte
   ) {
      int sides = RING_U.length;
      int uv1x = packUv1(1, seed01);
      Vector3f rad0 = new Vector3f(), rad1 = new Vector3f();
      for (int i = 0; i < segs; i++) {
         float f0 = (float)i / segs;
         float f1 = (float)(i + 1) / segs;
         float a0 = Mth.lerp(f0, startAng, endAng);
         float a1 = Mth.lerp(f1, startAng, endAng);
         rad0.set(right).mul((float)Math.cos(a0)).fma((float)Math.sin(a0), up);
         rad1.set(right).mul((float)Math.cos(a1)).fma((float)Math.sin(a1), up);

         for (int k = 0; k < sides; k++) {
            int kn = (k + 1) % sides;
            float rOff0 = radius + RING_U[k] * halfRad;
            float zOff0 = RING_V[k] * halfAx;
            float rOff1 = radius + RING_U[kn] * halfRad;
            float zOff1 = RING_V[kn] * halfAx;

            float du = RING_U[kn] - RING_U[k];
            float dv = RING_V[kn] - RING_V[k];
            float nLen = (float)Math.sqrt(du * du + dv * dv);
            // CCW 截面严格外法线：(+dv, -du)
            float nRad = nLen > 1.0E-5F ? (dv / nLen) : 1.0F;
            float nAx = nLen > 1.0E-5F ? (-du / nLen) : 0.0F;

            float nx0 = rad0.x * nRad + fwd.x * nAx;
            float ny0 = rad0.y * nRad + fwd.y * nAx;
            float nz0 = rad0.z * nRad + fwd.z * nAx;
            float nx1 = rad1.x * nRad + fwd.x * nAx;
            float ny1 = rad1.y * nRad + fwd.y * nAx;
            float nz1 = rad1.z * nRad + fwd.z * nAx;

            float x00 = c.x + rad0.x * rOff0 + fwd.x * zOff0;
            float y00 = c.y + rad0.y * rOff0 + fwd.y * zOff0;
            float z00 = c.z + rad0.z * rOff0 + fwd.z * zOff0;
            float x01 = c.x + rad0.x * rOff1 + fwd.x * zOff1;
            float y01 = c.y + rad0.y * rOff1 + fwd.y * zOff1;
            float z01 = c.z + rad0.z * rOff1 + fwd.z * zOff1;
            float x11 = c.x + rad1.x * rOff1 + fwd.x * zOff1;
            float y11 = c.y + rad1.y * rOff1 + fwd.y * zOff1;
            float z11 = c.z + rad1.z * rOff1 + fwd.z * zOff1;
            float x10 = c.x + rad1.x * rOff0 + fwd.x * zOff0;
            float y10 = c.y + rad1.y * rOff0 + fwd.y * zOff0;
            float z10 = c.z + rad1.z * rOff0 + fwd.z * zOff0;

            float vk0 = (float)k / sides;
            float vk1 = (float)(k + 1) / sides;
            int auxA0 = packU14(RING_A[k]), auxB0 = packU14(RING_B[k]);
            int auxA1 = packU14(RING_A[kn]), auxB1 = packU14(RING_B[kn]);
            int bEnd = (i == 0 || i == segs - 1) ? 180 : 0;

            emitVert(bb, x00, y00, z00, 255, gByte, bEnd, aByte, f0, vk0, uv1x, 0, auxA0, auxB0, nx0, ny0, nz0);
            emitVert(bb, x01, y01, z01, 255, gByte, bEnd, aByte, f0, vk1, uv1x, 0, auxA1, auxB1, nx0, ny0, nz0);
            emitVert(bb, x11, y11, z11, 255, gByte, bEnd, aByte, f1, vk1, uv1x, 0, auxA1, auxB1, nx1, ny1, nz1);
            emitVert(bb, x00, y00, z00, 255, gByte, bEnd, aByte, f0, vk0, uv1x, 0, auxA0, auxB0, nx0, ny0, nz0);
            emitVert(bb, x11, y11, z11, 255, gByte, bEnd, aByte, f1, vk1, uv1x, 0, auxA1, auxB1, nx1, ny1, nz1);
            emitVert(bb, x10, y10, z10, 255, gByte, bEnd, aByte, f1, vk0, uv1x, 0, auxA0, auxB0, nx1, ny1, nz1);
         }
      }
      // 封闭两端 45° 机械断口端盖（带瓷白切面微光）
      emitRingCap(bb, c, right, up, fwd, radius, halfRad, halfAx, startAng, -1.0F, uv1x, aByte, gByte);
      emitRingCap(bb, c, right, up, fwd, radius, halfRad, halfAx, endAng, 1.0F, uv1x, aByte, gByte);
   }

   private static void emitRingCap(
      BufferBuilder bb, Vector3f c, Vector3f right, Vector3f up, Vector3f fwd,
      float radius, float halfRad, float halfAx, float ang, float sign, int uv1x, int aByte, int gByte
   ) {
      float ca = (float)Math.cos(ang), sa = (float)Math.sin(ang);
      Vector3f rad = new Vector3f(right).mul(ca).fma(sa, up);
      Vector3f tan = new Vector3f(right).mul(-sa * sign).fma(ca * sign, up);
      float cx = c.x + rad.x * radius, cy = c.y + rad.y * radius, cz = c.z + rad.z * radius;
      int sides = RING_U.length;
      for (int k = 0; k < sides; k++) {
         int kn = (k + 1) % sides;
         float x0 = c.x + rad.x * (radius + RING_U[k] * halfRad) + fwd.x * (RING_V[k] * halfAx);
         float y0 = c.y + rad.y * (radius + RING_U[k] * halfRad) + fwd.y * (RING_V[k] * halfAx);
         float z0 = c.z + rad.z * (radius + RING_U[k] * halfRad) + fwd.z * (RING_V[k] * halfAx);
         float x1 = c.x + rad.x * (radius + RING_U[kn] * halfRad) + fwd.x * (RING_V[kn] * halfAx);
         float y1 = c.y + rad.y * (radius + RING_U[kn] * halfRad) + fwd.y * (RING_V[kn] * halfAx);
         float z1 = c.z + rad.z * (radius + RING_U[kn] * halfRad) + fwd.z * (RING_V[kn] * halfAx);
         emitVert(bb, cx, cy, cz, 255, gByte, 235, aByte, 0.5F, 0.5F, uv1x, 0, packU14(0.85F), 0, tan.x, tan.y, tan.z);
         emitVert(bb, x0, y0, z0, 255, gByte, 255, aByte, 0.0F, 0.0F, uv1x, 0, packU14(1.0F), 0, tan.x, tan.y, tan.z);
         emitVert(bb, x1, y1, z1, 255, gByte, 255, aByte, 1.0F, 0.0F, uv1x, 0, packU14(1.0F), 0, tan.x, tan.y, tan.z);
      }
   }

   private static void emitArmillaryTrack(
      BufferBuilder bb, Vector3f c, Vector3f baseR, Vector3f baseU, Vector3f baseF,
      float radius, float tubeR, float rx, float ry, float rz, float seed01, int aByte, int gByte
   ) {
      Matrix3f rot = new Matrix3f().rotationYXZ(ry, rx, rz);
      Vector3f r = new Vector3f(baseR).mul(rot).normalize();
      Vector3f u = new Vector3f(baseU).mul(rot).normalize();
      Vector3f f = new Vector3f(baseF).mul(rot).normalize();
      int segs = 72;
      int sides = 6;
      int uv1x = packUv1(2, seed01);
      Vector3f rad0 = new Vector3f(), rad1 = new Vector3f();
      for (int i = 0; i < segs; i++) {
         float u0 = (float)i / segs;
         float u1 = (float)(i + 1) / segs;
         float a0 = u0 * FxMath.TAU, a1 = u1 * FxMath.TAU;
         rad0.set(r).mul((float)Math.cos(a0)).fma((float)Math.sin(a0), u);
         rad1.set(r).mul((float)Math.cos(a1)).fma((float)Math.sin(a1), u);
         for (int k = 0; k < sides; k++) {
            float pa = FxMath.TAU * k / sides;
            float pb = FxMath.TAU * (k + 1) / sides;
            float ca = (float)Math.cos(pa), sa = (float)Math.sin(pa);
            float cb = (float)Math.cos(pb), sb = (float)Math.sin(pb);
            float nx0 = rad0.x * ca + f.x * sa, ny0 = rad0.y * ca + f.y * sa, nz0 = rad0.z * ca + f.z * sa;
            float nx1 = rad0.x * cb + f.x * sb, ny1 = rad0.y * cb + f.y * sb, nz1 = rad0.z * cb + f.z * sb;
            float mx0 = rad1.x * ca + f.x * sa, my0 = rad1.y * ca + f.y * sa, mz0 = rad1.z * ca + f.z * sa;
            float mx1 = rad1.x * cb + f.x * sb, my1 = rad1.y * cb + f.y * sb, mz1 = rad1.z * cb + f.z * sb;
            int aux0 = packU14(k == 0 ? 1.0F : 0.1F);
            int aux1 = packU14(((k + 1) % sides) == 0 ? 1.0F : 0.1F);
            emitVert(bb, c.x + rad0.x * radius + nx0 * tubeR, c.y + rad0.y * radius + ny0 * tubeR, c.z + rad0.z * radius + nz0 * tubeR, 255, gByte, 0, aByte, u0, 0.0F, uv1x, 0, aux0, 0, nx0, ny0, nz0);
            emitVert(bb, c.x + rad0.x * radius + nx1 * tubeR, c.y + rad0.y * radius + ny1 * tubeR, c.z + rad0.z * radius + nz1 * tubeR, 255, gByte, 0, aByte, u0, 1.0F, uv1x, 0, aux1, 0, nx1, ny1, nz1);
            emitVert(bb, c.x + rad1.x * radius + mx1 * tubeR, c.y + rad1.y * radius + my1 * tubeR, c.z + rad1.z * radius + mz1 * tubeR, 255, gByte, 0, aByte, u1, 1.0F, uv1x, 0, aux1, 0, mx1, my1, mz1);
            emitVert(bb, c.x + rad0.x * radius + nx0 * tubeR, c.y + rad0.y * radius + ny0 * tubeR, c.z + rad0.z * radius + nz0 * tubeR, 255, gByte, 0, aByte, u0, 0.0F, uv1x, 0, aux0, 0, nx0, ny0, nz0);
            emitVert(bb, c.x + rad1.x * radius + mx1 * tubeR, c.y + rad1.y * radius + my1 * tubeR, c.z + rad1.z * radius + mz1 * tubeR, 255, gByte, 0, aByte, u1, 1.0F, uv1x, 0, aux1, 0, mx1, my1, mz1);
            emitVert(bb, c.x + rad1.x * radius + mx0 * tubeR, c.y + rad1.y * radius + my0 * tubeR, c.z + rad1.z * radius + mz0 * tubeR, 255, gByte, 0, aByte, u1, 0.0F, uv1x, 0, aux0, 0, mx0, my0, mz0);
         }
      }
   }

   /** 立体斜切倒角黑钢卡钳块（主横梁 + 两个向心尖牙 + 外侧尾翼）。 */
   private static void emitCaliperClamp(
      BufferBuilder bb, Vector3f c, Vector3f right, Vector3f up, Vector3f fwd,
      float radius, float ang, float s, int aByte, int gByte
   ) {
      float ca = (float)Math.cos(ang), sa = (float)Math.sin(ang);
      Vector3f rad = new Vector3f(right).mul(ca).fma(sa, up);
      Vector3f tan = new Vector3f(right).mul(-sa).fma(ca, up);
      Vector3f base = new Vector3f(c).fma(radius, rad);
      int uv1x = packUv1(4, ang / FxMath.TAU);
      // 主横梁（厚黑钢体，内侧面亮 1px 棱）
      emitBox(bb, base, tan, rad, fwd, 0.42F * s, 0.075F * s, 0.068F * s, uv1x, aByte, gByte, true);
      // 左/右向心咬合卡牙
      Vector3f jawL = new Vector3f(base).fma(-0.34F * s, tan).fma(-0.18F * s, rad);
      Vector3f jawR = new Vector3f(base).fma( 0.34F * s, tan).fma(-0.18F * s, rad);
      emitBox(bb, jawL, tan, rad, fwd, 0.068F * s, 0.14F * s, 0.052F * s, uv1x, aByte, gByte, true);
      emitBox(bb, jawR, tan, rad, fwd, 0.068F * s, 0.14F * s, 0.052F * s, uv1x, aByte, gByte, true);
      // 中心向心尖牙指针
      Vector3f tooth = new Vector3f(base).fma(-0.19F * s, rad);
      emitBox(bb, tooth, tan, rad, fwd, 0.026F * s, 0.15F * s, 0.036F * s, uv1x, aByte, gByte, true);
   }

   private static void emitBox(
      BufferBuilder bb, Vector3f c, Vector3f ax, Vector3f ay, Vector3f az,
      float hx, float hy, float hz, int uv1x, int aByte, int gByte, boolean highlightNegY
   ) {
      Vector3f[] v = new Vector3f[8];
      for (int i = 0; i < 8; i++) {
         v[i] = new Vector3f(c)
            .fma((i & 1) == 0 ? -hx : hx, ax)
            .fma((i & 2) == 0 ? -hy : hy, ay)
            .fma((i & 4) == 0 ? -hz : hz, az);
      }
      int[][] faces = {
         {0, 1, 5, 4}, // -Y (内侧咬合面)
         {2, 6, 7, 3}, // +Y
         {0, 4, 6, 2}, // -X
         {1, 3, 7, 5}, // +X
         {0, 2, 3, 1}, // -Z
         {4, 5, 7, 6}  // +Z
      };
      Vector3f[] norms = {
         new Vector3f(ay).negate(), ay, new Vector3f(ax).negate(), ax, new Vector3f(az).negate(), az
      };
      for (int f = 0; f < 6; f++) {
         int auxA = (f == 0 && highlightNegY) ? packU14(0.98F) : packU14(0.12F);
         Vector3f n = norms[f];
         Vector3f p0 = v[faces[f][0]], p1 = v[faces[f][1]], p2 = v[faces[f][2]], p3 = v[faces[f][3]];
         emitQuad(bb,
            p0.x, p0.y, p0.z, 0, 0, p1.x, p1.y, p1.z, 1, 0, p2.x, p2.y, p2.z, 1, 1, p3.x, p3.y, p3.z, 0, 1,
            255, gByte, 0, aByte, uv1x, 0, auxA, 0, n.x, n.y, n.z);
      }
   }

   /** 贯穿「/」纯黑实心终焉裁切巨刃（4 面棱晶尖锥 × 2，仅单侧刃口亮 1px 白锋）。 */
   private static void emitGuillotineBlade(
      BufferBuilder bb, Vector3f c, Vector3f dir, Vector3f side, Vector3f fwd,
      float halfLen, float halfW, float halfT, int aByte, int gByte
   ) {
      int uv1x = packUv1(5, 0.0F);
      Vector3f tipP = new Vector3f(c).fma(halfLen, dir);
      Vector3f tipN = new Vector3f(c).fma(-halfLen, dir);
      Vector3f edgeLit = new Vector3f(c).fma(halfW, side);
      Vector3f edgeSpine = new Vector3f(c).fma(-halfW * 0.72F, side);
      Vector3f ridgeF = new Vector3f(c).fma(halfT, fwd);
      Vector3f ridgeB = new Vector3f(c).fma(-halfT, fwd);

      Vector3f[] ring = { edgeLit, ridgeF, edgeSpine, ridgeB };
      int[] auxA = { packU14(1.0F), packU14(0.12F), packU14(0.05F), packU14(0.12F) };
      int[] auxB = { packU14(0.0F), packU14(1.00F), packU14(0.45F), packU14(1.00F) };
      Vector3f e1 = new Vector3f(), e2 = new Vector3f(), n = new Vector3f();
      for (int i = 0; i < 4; i++) {
         int in = (i + 1) % 4;
         Vector3f a = ring[i], b = ring[in];
         // 正尖端
         e1.set(a).sub(tipP); e2.set(b).sub(tipP); e1.cross(e2, n).normalize();
         emitVert(bb, tipP.x, tipP.y, tipP.z, 255, gByte, 0, aByte, 1.0F, 0.5F, uv1x, packU14(1.0F), packU14(1.0F), packU14(0.5F), n.x, n.y, n.z);
         emitVert(bb, a.x, a.y, a.z, 255, gByte, 0, aByte, 0.5F, 0.0F, uv1x, 0, auxA[i], auxB[i], n.x, n.y, n.z);
         emitVert(bb, b.x, b.y, b.z, 255, gByte, 0, aByte, 0.5F, 1.0F, uv1x, 0, auxA[in], auxB[in], n.x, n.y, n.z);
         // 负尖端
         e1.set(b).sub(tipN); e2.set(a).sub(tipN); e1.cross(e2, n).normalize();
         emitVert(bb, tipN.x, tipN.y, tipN.z, 255, gByte, 0, aByte, 0.0F, 0.5F, uv1x, packU14(1.0F), packU14(1.0F), packU14(0.5F), n.x, n.y, n.z);
         emitVert(bb, b.x, b.y, b.z, 255, gByte, 0, aByte, 0.5F, 1.0F, uv1x, 0, auxA[in], auxB[in], n.x, n.y, n.z);
         emitVert(bb, a.x, a.y, a.z, 255, gByte, 0, aByte, 0.5F, 0.0F, uv1x, 0, auxA[i], auxB[i], n.x, n.y, n.z);
      }
   }
}
