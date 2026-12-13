package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.gl.RenderFence;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.nio.ByteBuffer;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * 掌中终焉 6.0 · T1.6-F 2.0 电影级七法则跨维度共振渲染器：
 * <ol>
 *   <li><b>3 槽轻量真实过去帧环形缓冲（{@code ringFbos[3]} @ 0.30s/帧 → 真 {@code T -0.90s} 快照）</b>：
 *       锁定态期间低开销硬件 Blit 录制历史画面，投入「因果坍缩」瞬间直接冻结约 {@code 0.90s} 前的真实过去帧，
 *       复用持久 {@code blitReadFbo} 零每帧创建销毁、严格零活动 FBO 自采样；</li>
 *   <li><b>Pass Z1.6（{@code ab_tooltip_resonance}）</b>：全 4 断口真旋转+平移拓扑板块与深渊星海裂谷、
 *       {@code Ψ-0k} 立体镜廊与钟表纵瞳、{@code Ø-01} 真 3D 球面测地线穹壳与 Sobel 建筑图纸重构、
 *       以及隐藏「六律共鸣」黑金天文法典星环；</li>
 *   <li><b>Pass Z2A / Z2B 双夹层 GPU 解析立体几何（{@code ab_tooltip_resonance_geo}）</b>：
 *       彻底淘汰 CPU 锯齿 2D 贴片，单 VBO 批处理渲染真 3D 前后穿插棱晶幻影千刃与丝绸剑尾、
 *       绕视界外缘悬链弧线排布的 3D 金属浮雕黑金因果锁链与六芒锚扣、以及双层全息琥珀时序残影切片，
 *       全员逐像素响应 {@code Ø-01} 局部球壳边界切割并严格置于核心文字之前（100% 永不压字）。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusResonanceVfxRenderer {
   public static final TerminusResonanceVfxRenderer INSTANCE = new TerminusResonanceVfxRenderer();

   private static final int PAST_RING_SLOTS = 3;
   private static final float PAST_RING_INTERVAL_SEC = 0.30F;

   private int blitReadFbo;
   private int pastFbo;
   private int pastTex;
   private int pastW;
   private int pastH;
   private boolean pastSnapshotValid;

   // 3 槽 1/2 分辨率真实历史帧环形缓冲（存储约 0.3s / 0.6s / 0.9s 前真实画面）
   private final int[] ringFbos = new int[PAST_RING_SLOTS];
   private final int[] ringTexs = new int[PAST_RING_SLOTS];
   private int ringW;
   private int ringH;
   private int ringWriteIdx;
   private int ringFilledCount;
   private float lastRingCaptureSec = -99.0F;

   @Nullable private VertexBuffer geoVbo;

   private final float[] voidZonePxScratch = new float[4];
   private final float[] tmpNodeX = new float[8];
   private final float[] tmpNodeY = new float[8];
   private final float[] tmpPtScratch = new float[2];
   private final float[] tmpPolyPxX = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] tmpPolyPxY = new float[TerminusShardField.MAX_POLY_VERTS];

   private TerminusResonanceVfxRenderer() {
   }

   /** 释放全部离屏历史帧目标、持久读 FBO 与动态 VBO（零显存泄漏）。 */
   public void release() {
      if (RenderSystem.isOnRenderThread()) {
         if (this.blitReadFbo != 0) {
            GL30.glDeleteFramebuffers(this.blitReadFbo);
         }
         if (this.pastFbo != 0) {
            GL30.glDeleteFramebuffers(this.pastFbo);
         }
         if (this.pastTex != 0) {
            GL11.glDeleteTextures(this.pastTex);
         }
         for (int i = 0; i < PAST_RING_SLOTS; i++) {
            if (this.ringFbos[i] != 0) {
               GL30.glDeleteFramebuffers(this.ringFbos[i]);
            }
            if (this.ringTexs[i] != 0) {
               GL11.glDeleteTextures(this.ringTexs[i]);
            }
            this.ringFbos[i] = 0;
            this.ringTexs[i] = 0;
         }
         if (this.geoVbo != null) {
            this.geoVbo.close();
         }
      }
      this.blitReadFbo = 0;
      this.pastFbo = 0;
      this.pastTex = 0;
      this.pastW = 0;
      this.pastH = 0;
      this.pastSnapshotValid = false;
      this.ringW = 0;
      this.ringH = 0;
      this.ringWriteIdx = 0;
      this.ringFilledCount = 0;
      this.lastRingCaptureSec = -99.0F;
      this.geoVbo = null;
   }

   public void invalidatePastSnapshot() {
      this.pastSnapshotValid = false;
      this.ringFilledCount = 0;
      this.ringWriteIdx = 0;
      this.lastRingCaptureSec = -99.0F;
   }

   /**
    * 在锁定交互态定期录制一张轻量历史画面存入 3 槽环形缓冲（每 0.30s 仅一次 GPU Blit），
    * 供「因果坍缩」投入瞬间直接冻结约 {@code 0.90s} 前的真实过去帧！
    */
   public void recordHistoryRingIfDue(TerminusLiquidGlassPass.LayoutSpec spec) {
      TerminusLiquidGlassPass glassPass = TerminusLiquidGlassPass.INSTANCE;
      TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
      if (!glassPass.canRender() || !inter.pinned() || inter.pureGazeActive() || inter.visibilityAlpha() < 0.80F) {
         return;
      }
      float timeSec = spec.timeSec();
      if (this.lastRingCaptureSec >= 0.0F && Math.abs(timeSec - this.lastRingCaptureSec) < PAST_RING_INTERVAL_SEC) {
         return;
      }
      int srcTex = glassPass.screenCopyTexture();
      if (srcTex == 0) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 4 || fbH <= 4) {
         return;
      }
      int targetW = Math.max(2, fbW / 2);
      int targetH = Math.max(2, fbH / 2);

      GlGuard guard = GlGuard.capture();
      try {
         int savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
         this.ensureHistoryRingTargets(targetW, targetH);
         this.ensureBlitReadFbo();

         int slot = this.ringWriteIdx;
         GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, this.blitReadFbo);
         GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, srcTex, 0);
         GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.ringFbos[slot]);
         GL30.glBlitFramebuffer(0, 0, fbW, fbH, 0, 0, targetW, targetH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);

         GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
         GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);

         this.ringWriteIdx = (this.ringWriteIdx + 1) % PAST_RING_SLOTS;
         if (this.ringFilledCount < PAST_RING_SLOTS) {
            this.ringFilledCount++;
         }
         this.lastRingCaptureSec = timeSec;
      } catch (Throwable ignored) {
      } finally {
         guard.restore();
         GlGuard.syncBlendCache();
      }
   }

   /**
    * Pass Z1.6：在 Pass Z1.5（断空/裂界/归墟日晷）并刷新 {@code screenCopy} 之后、Z2A 碎镜之前运行。
    * 返回 {@code true} 表示本帧向主帧缓冲写入了像素，调用方应同步执行一次 {@code recaptureShardBackdrop()} 供碎镜折射。
    */
   public boolean renderResonanceFieldPass(
      GuiGraphics graphics,
      TerminusLiquidGlassPass.LayoutSpec spec,
      TerminusShardField field
   ) {
      TerminusLiquidGlassPass glassPass = TerminusLiquidGlassPass.INSTANCE;
      if (!glassPass.canRender() || !TerminusShaders.tooltipResonanceReady()) {
         return false;
      }
      TerminusResonanceField res = TerminusResonanceField.INSTANCE;
      TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
      float masterAlpha = Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);
      float fieldVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
      if (masterAlpha <= 0.002F || fieldVis <= 0.002F || !res.hasActiveResonancePassWork()) {
         return false;
      }

      ShaderInstance shader = TerminusShaders.tooltipResonance;
      if (shader == null) {
         return false;
      }

      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
         return false;
      }

      graphics.flush();
      Matrix4f guiPose = graphics.pose().last().pose();
      float poseTx = guiPose.m30();
      float poseTy = guiPose.m31();
      double scaleX = (double)fbW / (double)spec.guiWidth();
      double scaleY = (double)fbH / (double)spec.guiHeight();
      float guiScale = (float)Math.max(1.0, 0.5 * (scaleX + scaleY));

      float gazeLerp = 1.0F - Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F);
      float bhCxPx = Mth.lerp(gazeLerp, (float)((field.centerX() + poseTx) * scaleX), (float)(fbW * 0.5 + poseTx * scaleX));
      float bhCyPx = Mth.lerp(gazeLerp, (float)(fbH - (field.centerY() + poseTy) * scaleY), (float)(fbH * 0.5 - poseTy * scaleY));
      float rPxX = (float)(field.clusterRadius() * scaleX);
      float rPxY = (float)(field.clusterRadius() * scaleY);

      try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusResonanceField")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            glassPass.ensureFullscreenVboReady();

            int savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int screenTex = glassPass.screenCopyTexture();
            int blueTex = glassPass.blueNoiseTextureOrFallback();
            float bpMix = glassPass.effectiveBlueprintMix(inter.blueprintMix());

            // 投入新因果坍缩时窗时优先冻结环形缓冲中最老帧（约 T -0.90s 真过去帧），若无历史则回退 screenCopy
            boolean needCapture = res.consumePendingPastSnapshotCapture()
               || (res.activeTimeWindowCount() > 0 && (!this.pastSnapshotValid || this.pastW != fbW || this.pastH != fbH));
            if (needCapture && screenTex != 0) {
               this.capturePastSnapshotFromRingOrScreen(screenTex, fbW, fbH, savedDrawFbo);
            }

            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            glassPass.setupPremultAlphaBlendInternal();
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._viewport(0, 0, fbW, fbH);

            int pastSamplerTex = (this.pastSnapshotValid && this.pastTex != 0) ? this.pastTex : screenTex;
            shader.setSampler("Sampler0", screenTex);
            shader.setSampler("Sampler1", pastSamplerTex);
            shader.setSampler("Sampler2", blueTex);
            shader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
            shader.safeGetUniform("CausalCoordMeta").set(bhCxPx, bhCyPx, rPxX, rPxY);
            shader.safeGetUniform("ResStyleMeta").set(spec.timeSec(), bpMix, inter.blueprintScanEdge(), guiScale);

            TerminusResonanceField.SpatialPartition part = res.partition();
            int partCuts = part.active ? part.cutCount : 0;
            int packedWins = bindTimeWindows(shader, res);
            bindPartitionUniforms(shader, part);

            res.fillVoidZonePxUniform(bhCxPx, bhCyPx, rPxX, rPxY, fieldVis, this.voidZonePxScratch);
            shader.safeGetUniform("VoidZonePx").set(
               this.voidZonePxScratch[0], this.voidZonePxScratch[1], this.voidZonePxScratch[2], this.voidZonePxScratch[3]
            );
            shader.safeGetUniform("ResGlobal").set((float)partCuts, (float)packedWins, fieldVis, masterAlpha);
            shader.safeGetUniform("PartMeta").set(
               part.active ? part.plateSplitMix : 0.0F,
               part.active ? part.seamGlow : 0.0F,
               part.active ? part.snapFlash : 0.0F,
               res.harmonicRevealBlend()
            );
            float focusedWinSlot = TerminusBlueprintInspector.INSTANCE.focusedTimeWindowPackedSlot(res);
            shader.safeGetUniform("ResExtraMeta").set(
               this.pastSnapshotValid ? 1.0F : 0.0F,
               res.voidZone().pulseGlow,
               focusedWinSlot,
               TerminusBlueprintInspector.INSTANCE.focusBlend()
            );

            glassPass.drawFullscreenTriangleInternal(shader);
            return true;
         } catch (Throwable throwable) {
            Annihilationblade.LOGGER.error("[Terminus UI] Resonance field pass failed safely.", throwable);
            return false;
         } finally {
            guard.restore();
            GlGuard.syncBlendCache();
         }
      }
   }

   /**
    * Pass Z2A / Z2B 双夹层电影级 GPU 立体几何渲染（{@code ab_tooltip_resonance_geo}，单次动态 VBO 批处理）：
    * <ul>
    *   <li>{@code frontLayer == false}（Z2A 环后层，位于 360° 外环与环后碎镜之前）：绘制背半程 {@code curDepthZ < 0} 的 3D 棱晶幻影千刃与流光剑尾；</li>
    *   <li>{@code frontLayer == true}（Z2B 环前层，位于环前碎镜玻璃之后、核心文字之前，100% 永不压字！）：绘制全息琥珀双层时序残影与轨迹光丝、
    *       前半程 {@code curDepthZ >= 0} 的 3D 棱晶幻影千刃、以及绕黑洞外缘悬链弧线的 3D 金属浮雕黑金因果锁链与六芒锚扣。</li>
    * </ul>
    */
   public void renderResonanceGeometryLayer(
      GuiGraphics graphics,
      TerminusLiquidGlassPass.LayoutSpec spec,
      TerminusCausalField causal,
      TerminusShardField field,
      boolean frontLayer
   ) {
      TerminusLiquidGlassPass glassPass = TerminusLiquidGlassPass.INSTANCE;
      if (!glassPass.canRender() || !TerminusShaders.tooltipResonanceGeoReady()) {
         return;
      }
      TerminusResonanceField res = TerminusResonanceField.INSTANCE;
      TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
      float masterAlpha = Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);
      float fieldVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
      if (masterAlpha <= 0.005F || fieldVis <= 0.005F || !res.hasAnyOverlayWork()) {
         return;
      }
      if (!frontLayer && (!res.phantomVolley().active || res.phantomVolley().bladeCount <= 0)) {
         return;
      }

      ShaderInstance shader = TerminusShaders.tooltipResonanceGeo;
      if (shader == null) {
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
         return;
      }

      graphics.flush();
      Matrix4f guiPose = graphics.pose().last().pose();
      float poseTx = guiPose.m30();
      float poseTy = guiPose.m31();
      float scaleX = (float)fbW / (float)spec.guiWidth();
      float scaleY = (float)fbH / (float)spec.guiHeight();
      float guiScale = Math.max(1.0F, 0.5F * (scaleX + scaleY));

      float gazeLerp = 1.0F - Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F);
      float bhCxPx = Mth.lerp(gazeLerp, (field.centerX() + poseTx) * scaleX, fbW * 0.5F + poseTx * scaleX);
      float bhCyPx = Mth.lerp(gazeLerp, fbH - (field.centerY() + poseTy) * scaleY, fbH * 0.5F - poseTy * scaleY);
      float rPxX = Math.max(48.0F, field.clusterRadius()) * scaleX;
      float rPxY = Math.max(48.0F, field.clusterRadius()) * scaleY;

      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int triCount = 0;

      // 1. 仅在 Z2B（frontLayer=true）绘制全息琥珀双层时序残影玻璃（Kind 4）与过去→现在弯曲光丝（Kind 5）
      if (frontLayer) {
         triCount += this.emitChronoPastGhosts(bb, res, field, poseTx, poseTy, scaleX, scaleY, fbH, guiScale, spec.timeSec());
      }

      // 2. 3D 立体棱晶幻影千刃（Kind 0 剑身 + Kind 1 高斯丝绸剑尾），按 curDepthZ 分 Z2A 环后 / Z2B 环前双夹层立体穿插！
      triCount += this.emitPhantomBladesLayer(bb, res, bhCxPx, bhCyPx, rPxX, rPxY, guiScale, frontLayer);

      // 3. 仅在 Z2B（frontLayer=true）绘制绕视界外缘悬链弧线的 3D 金属浮雕黑金因果锁链（Kind 2）与六芒锚扣/星珠（Kind 3）
      if (frontLayer) {
         triCount += this.emitEchoCausalChains(bb, res, causal, bhCxPx, bhCyPx, rPxX, rPxY, guiScale);
      }

      BufferBuilder.RenderedBuffer rendered = bb.end();
      if (triCount == 0) {
         rendered.release();
         return;
      }

      boolean uploaded = false;
      try (RenderFence ignoredFence = RenderFence.enterWithProjection(frontLayer ? "TerminusResGeoFront" : "TerminusResGeoBack")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            if (this.geoVbo == null) {
               this.geoVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            }
            this.geoVbo.bind();
            this.geoVbo.upload(rendered);
            uploaded = true;

            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            glassPass.setupPremultAlphaBlendInternal();

            int screenTex = glassPass.screenCopyTexture();
            int blueTex = glassPass.blueNoiseTextureOrFallback();
            float bpMix = glassPass.effectiveBlueprintMix(inter.blueprintMix());

            shader.setSampler("Sampler0", screenTex);
            shader.setSampler("Sampler1", blueTex);
            shader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
            shader.safeGetUniform("ResGeoStyle").set(spec.timeSec(), bpMix, inter.blueprintScanEdge(), guiScale);
            shader.safeGetUniform("ResGeoGlobal").set(masterAlpha, fieldVis, res.harmonicRevealBlend(), frontLayer ? 1.0F : 0.0F);
            res.fillVoidZonePxUniform(bhCxPx, bhCyPx, rPxX, rPxY, fieldVis, this.voidZonePxScratch);
            shader.safeGetUniform("VoidZonePx").set(
               this.voidZonePxScratch[0], this.voidZonePxScratch[1], this.voidZonePxScratch[2], this.voidZonePxScratch[3]
            );

            shader.apply();
            try {
               this.geoVbo.draw();
            } finally {
               shader.clear();
               VertexBuffer.unbind();
            }
         } catch (Throwable throwable) {
            Annihilationblade.LOGGER.error("[Terminus UI] Resonance GPU geometry pass failed safely.", throwable);
         } finally {
            if (!uploaded) {
               rendered.release();
            }
            guard.restore();
            GlGuard.syncBlendCache();
         }
      }
   }

   /**
    * 在文字层绘出因果坍缩时窗极轻无框时差微标（{@code T -0.9s}）：
    * 精确按旋转狭缝外包围盒定位至外缘下方，绝不压盖狭缝纵瞳本身（全局蓝图态交由 {@code Ψ-01 · -0.9s} 统一接管不重复）。
    */
   public void renderTimeWindowStamps(
      GuiGraphics graphics,
      Font font,
      TerminusShardField field,
      TerminusStickyTooltipController.FrameInteraction inter,
      float masterAlpha,
      boolean globalBp
   ) {
      if (font == null || globalBp) {
         return;
      }
      TerminusResonanceField res = TerminusResonanceField.INSTANCE;
      float fieldVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
      float effMaster = masterAlpha * fieldVis;
      if (effMaster <= 0.05F || res.activeTimeWindowCount() <= 0) {
         return;
      }
      float bhCx = field.centerX();
      float bhCy = field.centerY();
      float clusterR = Math.max(field.clusterRadius(), 48.0F);
      TerminusResonanceField.VoidZone vz = res.voidZone();
      boolean hasZone = res.hasActiveVoidZone();

      for (int wi = 0; wi < TerminusResonanceField.MAX_TIME_WINDOWS; wi++) {
         TerminusResonanceField.TimeWindow tw = res.timeWindowAt(wi);
         if (!tw.active || tw.weight <= 0.12F) {
            continue;
         }
         float localBp = hasZone ? vz.evalZoneWeight(tw.cx, tw.cy) : 0.0F;
         float wx = bhCx + tw.cx * clusterR;
         float wy = bhCy - tw.cy * clusterR;
         // 精确计算旋转后狭缝的垂直半高（修复旧版忽略 angleRad 导致标签压在斜狭缝上的问题！）
         float halfLenGui = tw.halfLenNorm * clusterR;
         float halfWidGui = tw.halfWidthNorm * clusterR;
         float extY = Math.abs(Mth.sin(tw.angleRad)) * halfLenGui + Math.abs(Mth.cos(tw.angleRad)) * halfWidGui;
         float a = tw.weight * effMaster * 0.88F;
         if (a > 0.06F) {
            String stamp = String.format(Locale.ROOT, "Ψ-%02d · T -%.1fs", Math.max(1, tw.displayIndex), Math.max(0.1F, tw.capturedDeltaSec));
            float sc = 0.62F;
            float sw = font.width(stamp) * sc;
            float tx = Mth.clamp(wx - sw * 0.5F, 12.0F, Math.max(12.0F, graphics.guiWidth() - sw - 12.0F));
            float ty = Mth.clamp(wy + extY + 5.0F, 12.0F, Math.max(12.0F, graphics.guiHeight() - 14.0F));
            int bgCol = (Math.round(a * 175.0F) << 24) | 0x03060B;
            int txtRgb = localBp > 0.5F ? 0xF5FAFF : 0xFFDF85;
            int txtCol = (Math.round(a * 242.0F) << 24) | txtRgb;
            graphics.fill(Math.round(tx - 3.0F), Math.round(ty - 1.0F), Math.round(tx + sw + 3.0F), Math.round(ty + 6.5F), bgCol);
            graphics.pose().pushPose();
            graphics.pose().translate(tx, ty, 0.0F);
            graphics.pose().scale(sc, sc, 1.0F);
            graphics.drawString(font, stamp, 0, 0, txtCol, true);
            graphics.pose().popPose();
         }
      }
   }

   // ==================== GPU 解析立体几何发射器（全物理像素 GL Y-up 坐标） ====================

   private int emitChronoPastGhosts(
      BufferBuilder bb,
      TerminusResonanceField res,
      TerminusShardField field,
      float poseTx,
      float poseTy,
      float scaleX,
      float scaleY,
      int fbH,
      float guiScale,
      float timeSec
   ) {
      int triCount = 0;
      float bhCxGui = field.centerX();
      float bhCyGui = field.centerY();

      for (int wi = 0; wi < TerminusResonanceField.MAX_TIME_WINDOWS; wi++) {
         TerminusResonanceField.TimeWindow tw = res.timeWindowAt(wi);
         if (!tw.active || tw.weight <= 0.04F || tw.frozenShardCount <= 0) {
            continue;
         }
         float winA = tw.weight;
         for (int fi = 0; fi < tw.frozenShardCount; fi++) {
            TerminusResonanceField.FrozenPastShard fp = tw.frozenShards[fi];
            if (!fp.active || fp.shardSlot < 0 || fp.shardSlot >= field.activeCount()) {
               continue;
            }
            TerminusShardField.Shard live = field.shardAt(fp.shardSlot);
            if (!live.active || live.vertexCount < 3) {
               continue;
            }
            float pulse = 0.84F + 0.16F * Mth.sin(timeSec * 3.0F + wi * 1.9F + fi);

            // 1a. 绘出两层全息琥珀时序残影玻璃切片（Layer 1=T-0.45s 过渡拖影, Layer 0=T-0.90s 主冻结残影）
            for (int layer = 1; layer >= 0; layer--) {
               float gx = bhCxGui + (layer == 0 ? fp.pastOffGuiX : fp.midOffGuiX);
               float gy = bhCyGui + (layer == 0 ? fp.pastOffGuiY : fp.midOffGuiY);
               float gRot = (layer == 0) ? fp.pastRotRad : fp.midRotRad;
               float cxPx = (gx + poseTx) * scaleX;
               float cyPx = fbH - (gy + poseTy) * scaleY;
               int nVerts = Math.min(live.vertexCount, TerminusShardField.MAX_POLY_VERTS);
               float cosR = Mth.cos(gRot);
               float sinR = Mth.sin(gRot);
               float sc = live.curScale;
               for (int v = 0; v < nVerts; v++) {
                  float lx = live.polyX[v] * sc;
                  float ly = live.polyY[v] * sc;
                  float vxGui = gx + (lx * cosR - ly * sinR);
                  float vyGui = gy + (lx * sinR + ly * cosR);
                  this.tmpPolyPxX[v] = (vxGui + poseTx) * scaleX;
                  this.tmpPolyPxY[v] = fbH - (vyGui + poseTy) * scaleY;
               }
               float inradPx = Math.max(4.0F, live.inradiusGui * sc * guiScale);
               float a = winA * 0.86F * pulse;
               int hwEnc = Math.round(inradPx * 100.0F);
               for (int v = 0; v < nVerts; v++) {
                  int vn = (v + 1) % nVerts;
                  emitGeoVert(bb, cxPx, cyPx, 4.0F, 0.96F, 0.76F, 0.36F, a, inradPx, 0.0F, layer, 0, hwEnc, 0, 1.0F, 0.0F, 1.0F);
                  emitGeoVert(bb, this.tmpPolyPxX[v], this.tmpPolyPxY[v], 4.0F, 0.96F, 0.76F, 0.36F, a, 0.0F, 1.0F, layer, 0, hwEnc, 0, 1.0F, 0.0F, 1.0F);
                  emitGeoVert(bb, this.tmpPolyPxX[vn], this.tmpPolyPxY[vn], 4.0F, 0.96F, 0.76F, 0.36F, a, 0.0F, 1.0F, layer, 0, hwEnc, 0, 1.0F, 0.0F, 1.0F);
                  triCount++;
               }
            }

            // 1b. 绘出弯曲的“T-0.9s 过去 → T-0.45s 中段 → 当前实时碎镜”全息时序轨迹光丝（Kind 5）
            float p0x = (bhCxGui + fp.pastOffGuiX + poseTx) * scaleX;
            float p0y = fbH - (bhCyGui + fp.pastOffGuiY + poseTy) * scaleY;
            float p1x = (bhCxGui + fp.midOffGuiX + poseTx) * scaleX;
            float p1y = fbH - (bhCyGui + fp.midOffGuiY + poseTy) * scaleY;
            float p2x = (live.curX + poseTx) * scaleX;
            float p2y = fbH - (live.curY + poseTy) * scaleY;
            float spanPx = Mth.sqrt((p2x - p0x) * (p2x - p0x) + (p2y - p0y) * (p2y - p0y));
            if (spanPx > 10.0F * guiScale) {
               // 反解过中点的二次贝塞尔控制点，呈现自然星轨曲线
               float cx = 2.0F * p1x - 0.5F * (p0x + p2x);
               float cy = 2.0F * p1y - 0.5F * (p0y + p2y);
               float hwRibbon = 2.4F * guiScale;
               final int segs = 10;
               float prevX = p0x;
               float prevY = p0y;
               for (int s = 1; s <= segs; s++) {
                  float u0 = (float)(s - 1) / (float)segs;
                  float u1 = (float)s / (float)segs;
                  float omt = 1.0F - u1;
                  float curX = omt * omt * p0x + 2.0F * omt * u1 * cx + u1 * u1 * p2x;
                  float curY = omt * omt * p0y + 2.0F * omt * u1 * cy + u1 * u1 * p2y;
                  triCount += emitGeoRibbonSeg(bb, prevX, prevY, curX, curY, hwRibbon, hwRibbon, 5.0F,
                     0.98F, 0.78F, 0.36F, winA * 0.78F, u0, u1, 0, 0, Math.round(hwRibbon * 100.0F), 0, fi * 0.7F);
                  prevX = curX;
                  prevY = curY;
               }
            }
         }
      }
      return triCount;
   }

   private int emitPhantomBladesLayer(
      BufferBuilder bb,
      TerminusResonanceField res,
      float bhCxPx,
      float bhCyPx,
      float rPxX,
      float rPxY,
      float guiScale,
      boolean frontLayer
   ) {
      TerminusResonanceField.PhantomVolley volley = res.phantomVolley();
      if (!volley.active || volley.bladeCount <= 0) {
         return 0;
      }
      int triCount = 0;
      for (int i = 0; i < volley.bladeCount; i++) {
         TerminusResonanceField.PhantomBlade b = volley.blades[i];
         if (!b.active || b.alpha <= 0.015F) {
            continue;
         }
         boolean isBladeFront = b.curDepthZ >= 0.0F;
         if (isBladeFront != frontLayer) {
            continue;
         }
         // 3D 透视缩放 + 破门初段丝滑拔出（杜绝 Ψ-0k 门框处堆叠爆白！）
         float perspScale = Mth.lerp((b.curDepthZ + 1.0F) * 0.5F, 0.76F, 1.14F);
         float emergeScale = b.emergedFromWindow ? Mth.lerp(TerminusTooltipProjection.smoothstep(0.0F, 0.16F, b.progress), 0.42F, 1.0F) : 1.0F;
         float effScale = b.scale * perspScale * emergeScale;

         float rTint;
         float gTint;
         float bTint;
         if (b.tier == 0) {
            rTint = 1.00F; gTint = 0.70F; bTint = 0.18F; // 终焉母刃：纯正黑曜鎏金
         } else if (b.tier == 1) {
            rTint = 0.18F; gTint = 0.92F; bTint = 1.00F; // 断空子刃：空间冰青
         } else {
            rTint = 0.54F; gTint = 0.32F; bTint = 1.00F; // 虚空星针：电光靛紫
         }

         // 2a. 水墨丝绸空间裂痕剑气长拖尾（Kind 1，平滑收尖无锯齿！）
         if (b.trailCount >= 2) {
            float maxTailHw = (b.tier == 0 ? 4.4F : (b.tier == 1 ? 3.2F : 2.3F)) * effScale * guiScale;
            for (int k = 0; k < b.trailCount - 1; k++) {
               float u0 = 1.0F - (float)k / (float)(b.trailCount - 1);
               float u1 = 1.0F - (float)(k + 1) / (float)(b.trailCount - 1);
               float x0 = bhCxPx + b.trailNormX[k] * rPxX;
               float y0 = bhCyPx + b.trailNormY[k] * rPxY;
               float x1 = bhCxPx + b.trailNormX[k + 1] * rPxX;
               float y1 = bhCyPx + b.trailNormY[k + 1] * rPxY;
               triCount += emitGeoRibbonSeg(bb, x1, y1, x0, y0, maxTailHw, maxTailHw, 1.0F,
                  rTint, gTint, bTint, b.alpha * 0.84F, u1, u0, b.tier, 0, Math.round(maxTailHw * 100.0F), 0, i * 0.31F);
            }
         }

         // 2b. 东方拔刀剑·反曲太刀（Kind 0：6.4:1 修长凌厉纵横比，片元精雕反曲 Sori + 切先 + 菱形刀镡 + 刃纹！）
         float bx = bhCxPx + b.curNormX * rPxX;
         float by = bhCyPx + b.curNormY * rPxY;
         float dirX = b.dirNormX;
         float dirY = b.dirNormY;
         float perpX = -dirY;
         float perpY = dirX;

         float halfLenPx = (b.tier == 0 ? 34.0F : (b.tier == 1 ? 26.0F : 19.5F)) * effScale * guiScale;
         float halfWidPx = (b.tier == 0 ? 5.6F : (b.tier == 1 ? 4.3F : 3.2F)) * effScale * guiScale;

         float tailX = bx - dirX * halfLenPx;
         float tailY = by - dirY * halfLenPx;
         float tipX = bx + dirX * halfLenPx;
         float tipY = by + dirY * halfLenPx;

         float rollWrap = ((b.rollPhaseRad % Mth.TWO_PI) + Mth.TWO_PI) % Mth.TWO_PI;
         int rollEnc = Mth.clamp(Math.round((rollWrap / Mth.TWO_PI) * 7999.0F), 0, 7999);
         int metaA = b.tier * 8000 + rollEnc;
         int depthEnc = Mth.clamp(Math.round((b.curDepthZ + 1.0F) * 10000.0F), 0, 20000);
         int hwEnc = Mth.clamp(Math.round(halfWidPx * 100.0F), 50, 32000);
         int pulseEnc = Mth.clamp(Math.round(Mth.clamp(1.0F - b.progress * 0.7F, 0.25F, 1.0F) * 10000.0F), 0, 15000);
         float scaleNorm = Mth.clamp(effScale * 0.5F, 0.1F, 1.0F);

         // Quad 顶点 (u=-1 尾..+1 尖, v=-1 左..+1 右)
         float v0x = tailX - perpX * halfWidPx, v0y = tailY - perpY * halfWidPx;
         float v1x = tailX + perpX * halfWidPx, v1y = tailY + perpY * halfWidPx;
         float v2x = tipX + perpX * halfWidPx,  v2y = tipY + perpY * halfWidPx;
         float v3x = tipX - perpX * halfWidPx,  v3y = tipY - perpY * halfWidPx;

         emitGeoVert(bb, v0x, v0y, 0.0F, rTint, gTint, bTint, b.alpha, -1.0F, -1.0F, metaA, depthEnc, hwEnc, pulseEnc, dirX, dirY, scaleNorm);
         emitGeoVert(bb, v1x, v1y, 0.0F, rTint, gTint, bTint, b.alpha, -1.0F,  1.0F, metaA, depthEnc, hwEnc, pulseEnc, dirX, dirY, scaleNorm);
         emitGeoVert(bb, v2x, v2y, 0.0F, rTint, gTint, bTint, b.alpha,  1.0F,  1.0F, metaA, depthEnc, hwEnc, pulseEnc, dirX, dirY, scaleNorm);
         emitGeoVert(bb, v0x, v0y, 0.0F, rTint, gTint, bTint, b.alpha, -1.0F, -1.0F, metaA, depthEnc, hwEnc, pulseEnc, dirX, dirY, scaleNorm);
         emitGeoVert(bb, v2x, v2y, 0.0F, rTint, gTint, bTint, b.alpha,  1.0F,  1.0F, metaA, depthEnc, hwEnc, pulseEnc, dirX, dirY, scaleNorm);
         emitGeoVert(bb, v3x, v3y, 0.0F, rTint, gTint, bTint, b.alpha,  1.0F, -1.0F, metaA, depthEnc, hwEnc, pulseEnc, dirX, dirY, scaleNorm);
         triCount += 2;
      }
      return triCount;
   }

   private int emitEchoCausalChains(
      BufferBuilder bb,
      TerminusResonanceField res,
      TerminusCausalField causal,
      float bhCxPx,
      float bhCyPx,
      float rPxX,
      float rPxY,
      float guiScale
   ) {
      float chainMix = res.echoChainMix();
      if (chainMix <= 0.01F) {
         return 0;
      }
      // 收集外围异常裂口节点（严格按外围星轨顺时针排序，绝不横穿黑洞漆黑圆心破坏负空间！）
      int nodeCount = 0;
      for (int wi = 0; wi < TerminusResonanceField.MAX_TIME_WINDOWS && nodeCount < 6; wi++) {
         TerminusResonanceField.TimeWindow tw = res.timeWindowAt(wi);
         if (tw.active && tw.weight > 0.05F) {
            this.tmpNodeX[nodeCount] = bhCxPx + tw.cx * rPxX;
            this.tmpNodeY[nodeCount] = bhCyPx + tw.cy * rPxY;
            nodeCount++;
         }
      }
      for (int vi = 0; vi < TerminusCausalField.MAX_RIFT_VORTICES && nodeCount < 6; vi++) {
         TerminusCausalField.RiftVortex v = causal.vortexAt(vi);
         if (v.active && v.weight > 0.05F) {
            this.tmpNodeX[nodeCount] = bhCxPx + v.cx * rPxX;
            this.tmpNodeY[nodeCount] = bhCyPx + v.cy * rPxY;
            nodeCount++;
         }
      }
      for (int ci = 0; ci < TerminusCausalField.MAX_CUT_SCARS && nodeCount < 6; ci++) {
         TerminusCausalField.CutScar c = causal.cutAt(ci);
         if (c.active && c.weight > 0.05F) {
            c.evalPoint(0.18F, this.tmpPtScratch);
            this.tmpNodeX[nodeCount] = bhCxPx + this.tmpPtScratch[0] * rPxX;
            this.tmpNodeY[nodeCount] = bhCyPx + this.tmpPtScratch[1] * rPxY;
            nodeCount++;
            if (nodeCount < 6) {
               c.evalPoint(0.82F, this.tmpPtScratch);
               this.tmpNodeX[nodeCount] = bhCxPx + this.tmpPtScratch[0] * rPxX;
               this.tmpNodeY[nodeCount] = bhCyPx + this.tmpPtScratch[1] * rPxY;
               nodeCount++;
            }
         }
      }
      if (nodeCount < 2) {
         return 0;
      }

      // 按相对黑洞中心的极角升序排列外围锚点，使锁链形成极具秩序感与张力的“环视界因果星锁网”！
      for (int i = 0; i < nodeCount - 1; i++) {
         for (int j = i + 1; j < nodeCount; j++) {
            float ai = (float)Math.atan2(this.tmpNodeY[i] - bhCyPx, this.tmpNodeX[i] - bhCxPx);
            float aj = (float)Math.atan2(this.tmpNodeY[j] - bhCyPx, this.tmpNodeX[j] - bhCxPx);
            if (aj < ai) {
               float tx = this.tmpNodeX[i]; this.tmpNodeX[i] = this.tmpNodeX[j]; this.tmpNodeX[j] = tx;
               float ty = this.tmpNodeY[i]; this.tmpNodeY[i] = this.tmpNodeY[j]; this.tmpNodeY[j] = ty;
            }
         }
      }

      int triCount = 0;
      float chainProg = res.echoChainProgress();
      int flowEnc = Math.round(chainProg * 10000.0F);
      float chainHalfW = 5.4F * guiScale;
      float minOrbitR = Math.min(rPxX, rPxY) * 0.78F;

      for (int i = 0; i < nodeCount; i++) {
         int next = (i + 1) % nodeCount;
         if (nodeCount == 2 && i == 1) {
            break;
         }
         float x0 = this.tmpNodeX[i];
         float y0 = this.tmpNodeY[i];
         float x1 = this.tmpNodeX[next];
         float y1 = this.tmpNodeY[next];
         float chordLen = Mth.sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0));
         if (chordLen < 36.0F * guiScale) {
            continue;
         }

         // 计算二次贝塞尔控制点：严格向外推出至 >= 0.78R 环抱黑洞外缘，且以交错非对称重力悬链弧打破呆板方形框！
         float midX = (x0 + x1) * 0.5F;
         float midY = (y0 + y1) * 0.5F;
         float outDx = midX - bhCxPx;
         float outDy = midY - bhCyPx;
         float outR = Mth.sqrt(outDx * outDx + outDy * outDy);
         float archMod = ((i & 1) == 0) ? 1.24F : 1.04F;
         float ctrlX;
         float ctrlY;
         if (outR < 6.0F) {
            float perpX = -(y1 - y0) / chordLen;
            float perpY = (x1 - x0) / chordLen;
            ctrlX = bhCxPx + perpX * (minOrbitR * 1.18F);
            ctrlY = bhCyPx + perpY * (minOrbitR * 1.18F);
         } else {
            float targetR = Math.max(outR * (1.12F * archMod), minOrbitR * (1.02F * archMod));
            float tangShift = ((i & 1) == 0 ? 0.08F : -0.07F) * minOrbitR;
            float ux = outDx / outR;
            float uy = outDy / outR;
            ctrlX = bhCxPx + ux * targetR - uy * tangShift;
            ctrlY = bhCyPx + uy * targetR + ux * tangShift;
         }

         int totalLinks = Mth.clamp(Math.round(chordLen / (13.0F * guiScale)), 6, 30);
         int segs = 16;
         float prevX = x0;
         float prevY = y0;
         for (int s = 1; s <= segs; s++) {
            float t0 = (float)(s - 1) / (float)segs;
            float t1 = (float)s / (float)segs;
            float omt = 1.0F - t1;
            float curX = omt * omt * x0 + 2.0F * omt * t1 * ctrlX + t1 * t1 * x1;
            float curY = omt * omt * y0 + 2.0F * omt * t1 * ctrlY + t1 * t1 * y1;
            triCount += emitGeoRibbonSeg(bb, prevX, prevY, curX, curY, chainHalfW, chainHalfW, 2.0F,
               1.00F, 0.70F, 0.18F, chainMix * 0.96F, t0 * totalLinks, t1 * totalLinks,
               flowEnc, totalLinks, Math.round(chainHalfW * 100.0F), 0, i * 1.3F);
            prevX = curX;
            prevY = curY;
         }

         // 外围裂口精雕双层六芒锚扣（Kind 3, mode=0）
         triCount += emitGeoSprite(bb, x0, y0, 12.5F * guiScale, 3.0F, 1.00F, 0.72F, 0.22F, chainMix, 0, i * 1.1F);

         // 沿锁链弧线逆向飞驰的炽金因果星芒光珠（Kind 3, mode=1）
         float beadU = (1.0F - chainProg + i * 0.21F) % 1.0F;
         if (beadU < 0.0F) {
            beadU += 1.0F;
         }
         float omtB = 1.0F - beadU;
         float bx = omtB * omtB * x0 + 2.0F * omtB * beadU * ctrlX + beadU * beadU * x1;
         float by = omtB * omtB * y0 + 2.0F * omtB * beadU * ctrlY + beadU * beadU * y1;
         triCount += emitGeoSprite(bb, bx, by, 9.0F * guiScale, 3.0F, 1.00F, 0.92F, 0.62F, chainMix, 1, i * 0.7F);
      }
      return triCount;
   }

   // ==================== 过去帧历史缓冲管理（零自采样、持久 FBO 复用） ====================

   private void ensureBlitReadFbo() {
      if (this.blitReadFbo == 0) {
         this.blitReadFbo = GL30.glGenFramebuffers();
      }
   }

   private void ensureHistoryRingTargets(int w, int h) {
      if (this.ringW == w && this.ringH == h && this.ringFbos[0] != 0) {
         return;
      }
      for (int i = 0; i < PAST_RING_SLOTS; i++) {
         if (this.ringFbos[i] != 0) {
            GL30.glDeleteFramebuffers(this.ringFbos[i]);
         }
         if (this.ringTexs[i] != 0) {
            GL11.glDeleteTextures(this.ringTexs[i]);
         }
         int tex = GL11.glGenTextures();
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, tex);
         GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer)null);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
         int fbo = GL30.glGenFramebuffers();
         GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
         GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, tex, 0);
         this.ringTexs[i] = tex;
         this.ringFbos[i] = fbo;
      }
      this.ringW = w;
      this.ringH = h;
      this.ringWriteIdx = 0;
      this.ringFilledCount = 0;
   }

   private void capturePastSnapshotFromRingOrScreen(int fallbackScreenTex, int w, int h, int restoreDrawFbo) {
      if (this.pastFbo == 0 || this.pastTex == 0 || this.pastW != w || this.pastH != h) {
         if (this.pastFbo != 0) {
            GL30.glDeleteFramebuffers(this.pastFbo);
         }
         if (this.pastTex != 0) {
            GL11.glDeleteTextures(this.pastTex);
         }
         this.pastTex = GL11.glGenTextures();
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.pastTex);
         GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer)null);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

         this.pastFbo = GL30.glGenFramebuffers();
         GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.pastFbo);
         GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, this.pastTex, 0);
         this.pastW = w;
         this.pastH = h;
      }

      this.ensureBlitReadFbo();
      try {
         // 若环形缓冲已有历史录制，抽取最老一帧（约 T -0.60s ~ -0.90s 真过去帧！）
         if (this.ringFilledCount > 0 && this.ringW > 2 && this.ringH > 2) {
            int oldestSlot = (this.ringFilledCount >= PAST_RING_SLOTS) ? this.ringWriteIdx : 0;
            int ringFbo = this.ringFbos[oldestSlot];
            if (ringFbo != 0) {
               GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, ringFbo);
               GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.pastFbo);
               GL30.glBlitFramebuffer(0, 0, this.ringW, this.ringH, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
               this.pastSnapshotValid = true;
               return;
            }
         }
         GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, this.blitReadFbo);
         GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, fallbackScreenTex, 0);
         GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.pastFbo);
         GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
         this.pastSnapshotValid = true;
      } finally {
         GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, restoreDrawFbo);
         GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, restoreDrawFbo);
      }
   }

   // ==================== 底层顶点与 Uniform 绑定辅助 ====================

   private static void bindPartitionUniforms(ShaderInstance shader, TerminusResonanceField.SpatialPartition part) {
      int cutN = part.active ? Math.min(part.cutCount, TerminusResonanceField.MAX_PARTITION_CUTS) : 0;
      for (int i = 0; i < TerminusResonanceField.MAX_PARTITION_CUTS; i++) {
         if (i < cutN) {
            shader.safeGetUniform("PartCutEnd" + i).set(part.startX[i], part.startY[i], part.endX[i], part.endY[i]);
            shader.safeGetUniform("PartCutCtrl" + i).set(part.ctrlX[i], part.ctrlY[i], 0.0F, 1.0F);
         } else {
            shader.safeGetUniform("PartCutEnd" + i).set(0.0F, 0.0F, 0.0F, 0.0F);
            shader.safeGetUniform("PartCutCtrl" + i).set(0.0F, 0.0F, 0.0F, 0.0F);
         }
      }
      for (int i = 0; i < 4; i++) {
         int s0 = i * 2;
         int s1 = s0 + 1;
         shader.safeGetUniform("PartOffset" + i).set(
            part.active ? part.curOffX[s0] : 0.0F,
            part.active ? part.curOffY[s0] : 0.0F,
            part.active ? part.curOffX[s1] : 0.0F,
            part.active ? part.curOffY[s1] : 0.0F
         );
      }
      shader.safeGetUniform("PartRot0").set(
         part.active ? part.curRotRad[0] : 0.0F,
         part.active ? part.curRotRad[1] : 0.0F,
         part.active ? part.curRotRad[2] : 0.0F,
         part.active ? part.curRotRad[3] : 0.0F
      );
      shader.safeGetUniform("PartRot1").set(
         part.active ? part.curRotRad[4] : 0.0F,
         part.active ? part.curRotRad[5] : 0.0F,
         part.active ? part.curRotRad[6] : 0.0F,
         part.active ? part.curRotRad[7] : 0.0F
      );
   }

   private static int bindTimeWindows(ShaderInstance shader, TerminusResonanceField res) {
      int packed = 0;
      for (int i = 0; i < TerminusResonanceField.MAX_TIME_WINDOWS; i++) {
         TerminusResonanceField.TimeWindow tw = res.timeWindowAt(i);
         if (!tw.active || tw.weight <= 0.002F) {
            continue;
         }
         int slot = packed++;
         shader.safeGetUniform("TimeWinPos" + slot).set(tw.cx, tw.cy, tw.halfLenNorm, tw.weight);
         float rev = (tw.closing && tw.reverseClosing) ? 1.0F : 0.0F;
         shader.safeGetUniform("TimeWinTag" + slot).set(tw.angleRad, tw.halfWidthNorm, tw.portalFlarePulse, rev);
      }
      for (int slot = packed; slot < TerminusResonanceField.MAX_TIME_WINDOWS; slot++) {
         shader.safeGetUniform("TimeWinPos" + slot).set(0.0F, 0.0F, 0.46F, 0.0F);
         shader.safeGetUniform("TimeWinTag" + slot).set(0.42F, 0.195F, 0.0F, 0.0F);
      }
      return packed;
   }

   private static void emitGeoVert(
      BufferBuilder bb,
      float xPx, float yPx, float kindCode,
      float r, float g, float b, float a,
      float u0, float v0,
      int metaA, int metaB,
      int hwEnc, int pulseEnc,
      float nx, float ny, float nz
   ) {
      bb.vertex(xPx, yPx, kindCode)
         .color(Mth.clamp(r, 0.0F, 1.0F), Mth.clamp(g, 0.0F, 1.0F), Mth.clamp(b, 0.0F, 1.0F), Mth.clamp(a, 0.0F, 1.0F))
         .uv(u0, v0)
         .overlayCoords(Mth.clamp(metaA, -32000, 32000), Mth.clamp(metaB, -32000, 32000))
         .uv2(Mth.clamp(hwEnc, 50, 32000), Mth.clamp(pulseEnc, 0, 32000))
         .normal(Mth.clamp(nx, -1.0F, 1.0F), Mth.clamp(ny, -1.0F, 1.0F), Mth.clamp(nz, -1.0F, 1.0F))
         .endVertex();
   }

   private static int emitGeoRibbonSeg(
      BufferBuilder bb,
      float x0, float y0, float x1, float y1,
      float hw0, float hw1, float kindCode,
      float r, float g, float b, float a,
      float u0, float u1,
      int metaA, int metaB, int hwEnc, int pulseEnc, float seed
   ) {
      float dx = x1 - x0;
      float dy = y1 - y0;
      float len = Mth.sqrt(dx * dx + dy * dy);
      if (len < 0.35F || a <= 0.005F) {
         return 0;
      }
      float ux = dx / len;
      float uy = dy / len;
      float nx = -uy;
      float ny = ux;
      float seedNorm = Mth.sin(seed);
      emitGeoVert(bb, x0 - nx * hw0, y0 - ny * hw0, kindCode, r, g, b, a, u0, -1.0F, metaA, metaB, hwEnc, pulseEnc, ux, uy, seedNorm);
      emitGeoVert(bb, x0 + nx * hw0, y0 + ny * hw0, kindCode, r, g, b, a, u0,  1.0F, metaA, metaB, hwEnc, pulseEnc, ux, uy, seedNorm);
      emitGeoVert(bb, x1 + nx * hw1, y1 + ny * hw1, kindCode, r, g, b, a, u1,  1.0F, metaA, metaB, hwEnc, pulseEnc, ux, uy, seedNorm);
      emitGeoVert(bb, x0 - nx * hw0, y0 - ny * hw0, kindCode, r, g, b, a, u0, -1.0F, metaA, metaB, hwEnc, pulseEnc, ux, uy, seedNorm);
      emitGeoVert(bb, x1 + nx * hw1, y1 + ny * hw1, kindCode, r, g, b, a, u1,  1.0F, metaA, metaB, hwEnc, pulseEnc, ux, uy, seedNorm);
      emitGeoVert(bb, x1 - nx * hw1, y1 - ny * hw1, kindCode, r, g, b, a, u1, -1.0F, metaA, metaB, hwEnc, pulseEnc, ux, uy, seedNorm);
      return 2;
   }

   private static int emitGeoSprite(
      BufferBuilder bb,
      float cxPx, float cyPx, float halfSzPx, float kindCode,
      float r, float g, float b, float a,
      int mode, float seed
   ) {
      int hwEnc = Mth.clamp(Math.round(halfSzPx * 100.0F), 50, 32000);
      float seedNorm = Mth.sin(seed);
      emitGeoVert(bb, cxPx - halfSzPx, cyPx - halfSzPx, kindCode, r, g, b, a, -1.0F, -1.0F, mode, 0, hwEnc, 0, 1.0F, 0.0F, seedNorm);
      emitGeoVert(bb, cxPx + halfSzPx, cyPx - halfSzPx, kindCode, r, g, b, a,  1.0F, -1.0F, mode, 0, hwEnc, 0, 1.0F, 0.0F, seedNorm);
      emitGeoVert(bb, cxPx + halfSzPx, cyPx + halfSzPx, kindCode, r, g, b, a,  1.0F,  1.0F, mode, 0, hwEnc, 0, 1.0F, 0.0F, seedNorm);
      emitGeoVert(bb, cxPx - halfSzPx, cyPx - halfSzPx, kindCode, r, g, b, a, -1.0F, -1.0F, mode, 0, hwEnc, 0, 1.0F, 0.0F, seedNorm);
      emitGeoVert(bb, cxPx + halfSzPx, cyPx + halfSzPx, kindCode, r, g, b, a,  1.0F,  1.0F, mode, 0, hwEnc, 0, 1.0F, 0.0F, seedNorm);
      emitGeoVert(bb, cxPx - halfSzPx, cyPx + halfSzPx, kindCode, r, g, b, a, -1.0F,  1.0F, mode, 0, hwEnc, 0, 1.0F, 0.0F, seedNorm);
      return 2;
   }
}
