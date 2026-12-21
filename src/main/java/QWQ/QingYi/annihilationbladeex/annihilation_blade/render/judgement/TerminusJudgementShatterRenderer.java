package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.judgement;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePass;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.FxMath;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃 SE 5「幻影审判」双层混合碎界渲染器（借鉴并超越 EFN 阎魔刀 SpaceBroken）。
 * <ul>
 *   <li><b>层 A（Stage 2a {@code renderCustomBody} + HDR）</b>：双层交叠真 3D 折射碎镜穹片 + {@code 7.5t} 重力翻滚下坠碎玻璃
 *       （{@code ab_judgement_glass_{body,hdr}}）。每片由质心扇形三角构成，外棱 {@code edgeDist=0}、质心 {@code edgeDist=1}，
 *       仅 1~2 条迎光棱赋予 {@code litEdgeWeight}，写入共享 D24 深度并采样 {@code sceneA} 做逐片独立缩放/微旋/柯西色散折射；</li>
 *   <li><b>层 B（Stage 4 {@code EnginePass.Kind.SCENE}）</b>：合并全部活跃并发实例的最高权重斩绝线，
 *       每帧仅提交 1 次 {@code ab_judgement_shatter} 双输出 MRT 锯齿晶裂全屏切缝与多边形分区错位。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusJudgementShatterRenderer {
   private static final int MAX_SCREEN_CUTS = 10;

   @Nullable private ByteBufferBuilder layer0Mem;
   @Nullable private ByteBufferBuilder layer1Mem;
   @Nullable private BufferBuilder layer0Builder;
   @Nullable private BufferBuilder layer1Builder;
   @Nullable private VertexBuffer layer0Vbo;
   @Nullable private VertexBuffer layer1Vbo;
   private int layer0Verts;
   private int layer1Verts;
   private boolean building;
   private boolean uploaded;

   void beginFrame() {
      this.discardBuffers();
      this.layer0Verts = 0;
      this.layer1Verts = 0;
      if (this.layer0Mem == null) this.layer0Mem = new ByteBufferBuilder(131072);
      if (this.layer1Mem == null) this.layer1Mem = new ByteBufferBuilder(131072);
      this.layer0Builder = new BufferBuilder(this.layer0Mem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.layer1Builder = new BufferBuilder(this.layer1Mem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
      this.uploaded = false;
   }

   void buildGlassPanes(FxFrame frame, TerminusJudgementNode node, float ageF, float bp) {
      if (!node.detonated || node.glassPanes.isEmpty()) {
         return;
      }
      float post = ageF - node.detonateAt;
      if (post < 0.0F || post >= 28.0F) {
         return;
      }

      Vector3f uRot = new Vector3f();
      Vector3f vRot = new Vector3f();
      Vector3f norm = new Vector3f();
      for (int i = 0; i < node.glassPanes.size(); i++) {
         TerminusJudgementNode.GlassPane gp = node.glassPanes.get(i);
         float t = post - gp.appearDelay;
         if (t < 0.0F) {
            continue;
         }
         float dissolve = FxMath.window(post, gp.dissolveStart, gp.dissolveStart + gp.dissolveDur);
         if (dissolve >= 0.995F) {
            continue;
         }
         float appear = FxMath.easeOutCubic(FxMath.window(t, 0.0F, 1.35F));
         float fadeOut = 1.0F - FxMath.easeInCubic(FxMath.window(dissolve, 0.72F, 1.0F));
         Vec3 posW = gp.interpolatedPos(frame.partialTick);
         float cx = (float)(posW.x - frame.camera.x);
         float cy = (float)(posW.y - frame.camera.y);
         float cz = (float)(posW.z - frame.camera.z);
         float dist = (float)Math.sqrt(cx * cx + cy * cy + cz * cz);
         float nf = FxMath.window(dist, 1.15F, 2.35F);
         float alpha = appear * fadeOut * nf;
         if (alpha <= 0.01F) {
            continue;
         }

         float ang = gp.interpolatedAngle(frame.partialTick);
         uRot.set(gp.baseU).rotateAxis(ang, gp.spinAxis.x, gp.spinAxis.y, gp.spinAxis.z);
         vRot.set(gp.baseV).rotateAxis(ang, gp.spinAxis.x, gp.spinAxis.y, gp.spinAxis.z);
         norm.set(uRot).cross(vRot);
         if (norm.lengthSquared() < 1.0E-5F) {
            continue;
         }
         norm.normalize();

         float fallProg = gp.snapped ? FxMath.window(post, TerminusJudgementNode.SECOND_WAVE_TICK, TerminusJudgementNode.SECOND_WAVE_TICK + 12.0F) : 0.0F;
         float shatterStr = appear * (1.0F - dissolve * 0.65F);
         float rad = gp.radius * (0.68F + 0.32F * appear) * (1.0F - dissolve * 0.25F);
         int partId = gp.snapped ? 2 : (gp.layer == 1 ? 1 : 0);
         int cr = TerminusJudgementMeshBuilder.toByte(shatterStr);
         int cg = TerminusJudgementMeshBuilder.toByte(fallProg);
         int cb = TerminusJudgementMeshBuilder.toByte(bp);
         int ca = TerminusJudgementMeshBuilder.toByte(alpha);
         int uv1x = TerminusJudgementMeshBuilder.packUv1(partId, gp.seed01);
         int uv1y = TerminusJudgementMeshBuilder.packU14(dissolve);

         BufferBuilder buf = gp.layer == 1 ? this.layer1Builder : this.layer0Builder;
         int added = 0;
         for (int s = 0; s < gp.sides; s++) {
            int next = (s + 1) % gp.sides;
            float lu0 = gp.localU[s], lv0 = gp.localV[s];
            float lu1 = gp.localU[next], lv1 = gp.localV[next];
            float x0 = cx + (uRot.x * lu0 + vRot.x * lv0) * rad;
            float y0 = cy + (uRot.y * lu0 + vRot.y * lv0) * rad;
            float z0 = cz + (uRot.z * lu0 + vRot.z * lv0) * rad;
            float x1 = cx + (uRot.x * lu1 + vRot.x * lv1) * rad;
            float y1 = cy + (uRot.y * lu1 + vRot.y * lv1) * rad;
            float z1 = cz + (uRot.z * lu1 + vRot.z * lv1) * rad;
            int litU = TerminusJudgementMeshBuilder.packU14(gp.edgeLit[s]);
            int zero = 0;
            int one = 16383;
            // 质心 edgeDist = 1（auxA），外棱两顶点 edgeDist = 0（auxA），同扇面共享常量 seed/norm 实现锐利断镜
            buf.addVertex(cx, cy, cz).setColor(cr, cg, cb, ca).setUv(0.0F, 0.0F).setUv1(uv1x, uv1y).setUv2(one, zero).setNormal(norm.x, norm.y, norm.z);
            buf.addVertex(x0, y0, z0).setColor(cr, cg, cb, ca).setUv(lu0, lv0).setUv1(uv1x, uv1y).setUv2(zero, litU).setNormal(norm.x, norm.y, norm.z);
            buf.addVertex(x1, y1, z1).setColor(cr, cg, cb, ca).setUv(lu1, lv1).setUv1(uv1x, uv1y).setUv2(zero, litU).setNormal(norm.x, norm.y, norm.z);
            added += 3;
         }
         if (gp.layer == 1) {
            this.layer1Verts += added;
         } else {
            this.layer0Verts += added;
         }
      }
   }

   private void ensureUploaded() {
      if (this.uploaded) {
         return;
      }
      this.uploaded = true;
      if (this.building) {
         this.building = false;
         this.layer0Vbo = TerminusJudgementMeshBuilder.uploadSingle(this.layer0Builder, this.layer0Vbo);
         this.layer1Vbo = TerminusJudgementMeshBuilder.uploadSingle(this.layer1Builder, this.layer1Vbo);
         this.layer0Builder = null;
         this.layer1Builder = null;
      }
   }

   boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureUploaded();
      if ((this.layer0Verts <= 0 && this.layer1Verts <= 0) || TerminusShaders.judgementGlassBody == null) {
         return false;
      }
      boolean drew = false;
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(true);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      try {
         ShaderInstance shader = TerminusShaders.judgementGlassBody;
         shader.setSampler("Sampler0", ctx.sceneColorTex());
         shader.setSampler("Sampler1", ctx.depthTex());
         shader.setSampler("Sampler2", ctx.worldCaptureReady() ? ctx.worldCaptureTex() : ctx.blueNoiseTex());
         shader.safeGetUniform("ModelViewMat").set(frame.view);
         shader.safeGetUniform("ProjMat").set(frame.projection);
         shader.safeGetUniform("InvProj").set(frame.inverseProjection);
         shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
         shader.safeGetUniform("AbTime").set(frame.time);
         shader.safeGetUniform("CaptureMeta").set(
            ctx.worldCaptureReady() ? 1.0F : 0.0F,
            ctx.worldCaptureFaceSize(),
            ctx.noise3dTex() != 0 ? 1.0F : 0.0F,
            0.0F
         );
         // 先画层 0 再画层 1，借助共享 D24 深度实现双层交叠锐利断镜
         if (this.layer0Verts > 0 && this.layer0Vbo != null) {
            drew |= drawBound(this.layer0Vbo, shader, ctx.noise3dTex());
         }
         if (this.layer1Verts > 0 && this.layer1Vbo != null) {
            drew |= drawBound(this.layer1Vbo, shader, ctx.noise3dTex());
         }
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.enableCull();
      }
      return drew;
   }

   boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureUploaded();
      if ((this.layer0Verts <= 0 && this.layer1Verts <= 0) || TerminusShaders.judgementGlassHdr == null) {
         return false;
      }
      boolean drew = false;
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      try {
         ShaderInstance shader = TerminusShaders.judgementGlassHdr;
         shader.setSampler("Sampler1", ctx.depthTex());
         shader.safeGetUniform("ModelViewMat").set(frame.view);
         shader.safeGetUniform("ProjMat").set(frame.projection);
         shader.safeGetUniform("InvProj").set(frame.inverseProjection);
         shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
         shader.safeGetUniform("AbTime").set(frame.time);
         if (this.layer0Verts > 0 && this.layer0Vbo != null) {
            drew |= drawBound(this.layer0Vbo, shader, ctx.noise3dTex());
         }
         if (this.layer1Verts > 0 && this.layer1Vbo != null) {
            drew |= drawBound(this.layer1Vbo, shader, ctx.noise3dTex());
         }
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         RenderSystem.disableDepthTest();
         RenderSystem.enableCull();
      }
      return drew;
   }

   private static boolean drawBound(VertexBuffer vbo, ShaderInstance shader, int noise3dTex) {
      vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), noise3dTex);
         vbo.draw();
         return true;
      } finally {
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   /** 合并本帧全部活跃并发实例的锯齿晶裂切线，仅提交 1 次 Stage 4 双输出 MRT 全屏通道。 */
   static void collectCombinedShatterPass(FxFrame frame, List<EnginePass> out) {
      if (!TerminusShaders.judgementShatterReady()) {
         return;
      }
      List<TerminusJudgementFx> instances = TerminusJudgementNode.Coordinator.activeInstances();
      if (instances.isEmpty()) {
         return;
      }

      List<CutCandidate> candidates = new ArrayList<>(32);
      float maxVeil = 0.0F;
      float maxCa = 0.0F;
      float maxBp = 0.0F;
      float maxMag = 0.0F;
      float maxSnap = 0.0F;
      float maxFullCut = 0.0F;

      for (int idx = 0; idx < instances.size(); idx++) {
         TerminusJudgementFx fx = instances.get(idx);
         TerminusJudgementNode node = fx.node();
         float ageF = fx.currentAge(frame.partialTick);
         float att = fx.blastAttenuation(frame) * node.screenAttenuation;
         if (att <= 0.02F) {
            continue;
         }
         float bp = fx.blueprintMix();
         maxBp = Math.max(maxBp, bp);

         // 51~56t 抽气预压暗
         if (!node.detonated && node.cancelledAt < 0 && ageF >= node.detonateAt - 5.0F) {
            float inhale = FxMath.easeInCubic(FxMath.window(ageF, node.detonateAt - 5.0F, node.detonateAt));
            maxVeil = Math.max(maxVeil, 0.56F * inhale * att);
            maxCa = Math.max(maxCa, 0.24F * inhale * att);
            continue;
         }

         if (!node.detonated) {
            continue;
         }
         float post = ageF - node.detonateAt;
         if (post < 0.0F || post >= 18.0F) {
            continue;
         }

         float snap = post < 1.1F
            ? FxMath.easeOutCubic(post / 1.1F)
            : 1.0F - FxMath.easeInCubic(FxMath.window(post, TerminusJudgementNode.SECOND_WAVE_TICK + 0.8F, 18.0F));
         if (snap <= 0.01F) {
            continue;
         }
         float fullCut = 1.0F - FxMath.window(post, TerminusJudgementNode.SECOND_WAVE_TICK + 1.0F, 13.0F);
         maxSnap = Math.max(maxSnap, snap * att);
         maxFullCut = Math.max(maxFullCut, fullCut);
         maxVeil = Math.max(maxVeil, 0.88F * snap * att);
         float burst1 = post < 3.8F ? (1.0F - post / 3.8F) : 0.0F;
         float burst2 = (post >= TerminusJudgementNode.SECOND_WAVE_TICK && post < TerminusJudgementNode.SECOND_WAVE_TICK + 3.2F)
            ? (1.0F - (post - TerminusJudgementNode.SECOND_WAVE_TICK) / 3.2F) * 0.82F : 0.0F;
         maxCa = Math.max(maxCa, Math.max(burst1, burst2) * att);
         maxMag = Math.max(maxMag, Math.max(burst1 * 0.72F, burst2 * 0.95F) * att);

         // 严格防止全部切线汇聚成一点变“米字星”：为近战兜底与过近切线赋予错开屏幕中心的非共点截距，切出真实不规则碎玻璃多边形！
         float[] focalUv = frame.screenUv(node.focalAnchor);
         float fxU = focalUv != null ? Mth.clamp(focalUv[0], 0.22F, 0.78F) : 0.5F;
         float fxV = focalUv != null ? Mth.clamp(focalUv[1], 0.24F, 0.76F) : 0.5F;
         float[][] presetAnglesAndOff = {
            {0.46F, -0.14F}, {-0.58F, 0.18F}, {1.24F, -0.22F}, {-1.18F, 0.26F}, {0.14F, 0.08F}, {1.68F, -0.06F}
         };

         int addedForNode = 0;
         for (int k = 0; k < node.slashStrings.size(); k++) {
            TerminusJudgementNode.SlashString line = node.slashStrings.get(k);
            if (post < line.delay()) {
               continue;
            }
            float[] uvA = frame.screenUv(line.a());
            float[] uvB = frame.screenUv(line.b());
            if (uvA == null || uvB == null) {
               continue;
            }
            float dx = uvB[0] - uvA[0];
            float dy = uvB[1] - uvA[1];
            float len = (float)Math.sqrt(dx * dx + dy * dy);
            if (len < 0.04F) {
               continue;
            }
            // 对主切线施加温和非共点法向偏移（避免多条世界斩线投影在屏幕同一点变成廉价米字星）
            float nx = -dy / len, ny = dx / len;
            float spread = line.major() ? ((line.seed01() - 0.5F) * 0.28F) : 0.0F;
            float ax = uvA[0] + nx * spread, ay = uvA[1] + ny * spread;
            float bx = uvB[0] + nx * spread, by = uvB[1] + ny * spread;
            float mx = (ax + bx) * 0.5F - 0.5F;
            float my = (ay + by) * 0.5F - 0.5F;
            float centerW = 1.0F / (1.0F + 2.2F * (mx * mx + my * my));
            float score = len * centerW * (line.major() ? 1.85F : 1.0F) * att;
            float influence = Math.min(1.0F, Math.max(0.55F, len * 3.4F)) * snap * att;
            candidates.add(new CutCandidate(ax, ay, bx, by, line.slipSign(), line.seed01(), score, influence, fullCut));
            addedForNode++;
         }
         // 近战贴脸导致有效投影切线不足 5 条时，补充错落非共点的非对称裂天切线（每条独立偏移截距，绝不共点！）
         if (addedForNode < 5) {
            for (int p = addedForNode; p < 5; p++) {
               float ang = presetAnglesAndOff[p][0] + (node.seedFloat % 0.65F) - 0.32F;
               float off = presetAnglesAndOff[p][1];
               float cs = Mth.cos(ang), sn = Mth.sin(ang);
               float cx = fxU - sn * off, cy = fxV + cs * off;
               float ax = cx - cs * 0.85F, ay = cy - sn * 0.85F;
               float bx = cx + cs * 0.85F, by = cy + sn * 0.85F;
               float sign = (p & 1) == 0 ? 1.0F : -1.0F;
               candidates.add(new CutCandidate(ax, ay, bx, by, sign, (node.seedFloat * 0.13F + p * 0.19F) % 1.0F, (1.4F - p * 0.12F) * att, snap * att, fullCut));
            }
         }
      }

      if (candidates.isEmpty() && maxVeil <= 0.01F) {
         return;
      }

      candidates.sort(Comparator.comparingDouble((CutCandidate c) -> c.score).reversed());
      int count = Math.min(MAX_SCREEN_CUTS, candidates.size());
      float[][] packed = new float[5][16];
      float[] nonConcurrentOffsets = {-0.13F, 0.16F, -0.22F, 0.24F, 0.06F};
      for (int i = 0; i < count; i++) {
         CutCandidate c = candidates.get(i);
         float infinite = i < 5 ? c.fullCut : 0.0F;
         float slip = (0.024F + 0.036F * infinite) * c.slipSign * c.influence;
         float halfW = 0.00095F + 0.00045F * infinite;
         float ax = c.ax, ay = c.ay, bx = c.bx, by = c.by;
         if (i < 5) {
            float dx = bx - ax, dy = by - ay;
            float l = (float)Math.sqrt(dx * dx + dy * dy);
            if (l > 1.0E-4F) {
               float nx = -dy / l, ny = dx / l;
               float off = nonConcurrentOffsets[i] * (0.75F + 0.5F * c.seed);
               ax += nx * off; ay += ny * off; bx += nx * off; by += ny * off;
            }
         }
         float[] m = packed[i / 2];
         int base = (i % 2) * 8;
         m[base] = ax;
         m[base + 1] = ay;
         m[base + 2] = bx;
         m[base + 3] = by;
         m[base + 4] = slip;
         m[base + 5] = halfW;
         m[base + 6] = infinite;
         m[base + 7] = c.seed;
      }

      final int fCount = count;
      final float fGap = Mth.clamp(0.88F + 0.12F * maxFullCut, 0.0F, 1.0F) * (count > 0 ? 1.0F : 0.0F);
      final float fGlow = Mth.clamp(0.85F + 0.40F * maxFullCut, 0.0F, 1.45F) * maxSnap;
      final float fZoom = Mth.clamp(maxSnap * (0.45F + 0.55F * maxFullCut), 0.0F, 1.0F);
      final float fVeil = maxVeil;
      final float fCa = maxCa;
      final float fBp = maxBp;
      final float fMag = maxMag;
      final Matrix4f cA = new Matrix4f().set(packed[0]);
      final Matrix4f cB = new Matrix4f().set(packed[1]);
      final Matrix4f cC = new Matrix4f().set(packed[2]);
      final Matrix4f cD = new Matrix4f().set(packed[3]);
      final Matrix4f cE = new Matrix4f().set(packed[4]);

      out.add(new EnginePass(EnginePass.Kind.SCENE, () -> TerminusShaders.judgementShatter, shader -> {
         shader.safeGetUniform("ShatterMeta").set((float)fCount, fGap, fGlow, fZoom);
         shader.safeGetUniform("ShatterMood").set(fVeil, fCa, fBp, fMag);
         shader.safeGetUniform("CutsA").set(cA);
         shader.safeGetUniform("CutsB").set(cB);
         shader.safeGetUniform("CutsC").set(cC);
         shader.safeGetUniform("CutsD").set(cD);
         shader.safeGetUniform("CutsE").set(cE);
      }, null, null));
   }

   private void discardBuffers() {
      if (this.building) {
         this.building = false;
         TerminusJudgementMeshBuilder.discardSingle(this.layer0Builder);
         TerminusJudgementMeshBuilder.discardSingle(this.layer1Builder);
         this.layer0Builder = null;
         this.layer1Builder = null;
      }
   }

   void destroy() {
      this.discardBuffers();
      if (this.layer0Vbo != null) { this.layer0Vbo.close(); this.layer0Vbo = null; }
      if (this.layer1Vbo != null) { this.layer1Vbo.close(); this.layer1Vbo = null; }
      if (this.layer0Mem != null) { this.layer0Mem.close(); this.layer0Mem = null; }
      if (this.layer1Mem != null) { this.layer1Mem.close(); this.layer1Mem = null; }
   }

   private record CutCandidate(float ax, float ay, float bx, float by, float slipSign, float seed, float score, float influence, float fullCut) {
   }
}
