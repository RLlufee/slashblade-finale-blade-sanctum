package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.RenderFence;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.ImmediatelyFastCompat;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * 交互式黑洞碎镜 Tooltip · 电影级七法则跨维度共振渲染器：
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

   private final TerminusResonanceGeoEmitter geoEmitter = new TerminusResonanceGeoEmitter();
   private final float[] voidZonePxScratch = new float[4];

   private TerminusResonanceVfxRenderer() {
   }

   /** 释放全部离屏历史帧目标、持久读 FBO 与动态 VBO（零显存泄漏，非渲染线程安全延后销毁）。 */
   public void release() {
      int rFbo = this.blitReadFbo;
      int pFbo = this.pastFbo;
      int pTex = this.pastTex;
      int[] rfCopy = this.ringFbos.clone();
      int[] rtCopy = this.ringTexs.clone();
      VertexBuffer vbo = this.geoVbo;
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
      for (int i = 0; i < PAST_RING_SLOTS; i++) {
         this.ringFbos[i] = 0;
         this.ringTexs[i] = 0;
      }
      Runnable cleanup = () -> {
         if (rFbo != 0) {
            GL30.glDeleteFramebuffers(rFbo);
         }
         if (pFbo != 0) {
            GL30.glDeleteFramebuffers(pFbo);
         }
         if (pTex != 0) {
            GL11.glDeleteTextures(pTex);
         }
         for (int i = 0; i < PAST_RING_SLOTS; i++) {
            if (rfCopy[i] != 0) {
               GL30.glDeleteFramebuffers(rfCopy[i]);
            }
            if (rtCopy[i] != 0) {
               GL11.glDeleteTextures(rtCopy[i]);
            }
         }
         if (vbo != null) {
            vbo.close();
         }
      };
      if (RenderSystem.isOnRenderThread()) {
         cleanup.run();
      } else {
         RenderSystem.recordRenderCall(cleanup::run);
      }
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
         GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, 0, 0);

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
    * 返回 {@code true} 表示本帧向主帧缓冲写入了像素，调用方应同步执行一次 {@code recaptureShardBackdrop} 供碎镜折射。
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
      ImmediatelyFastCompat.flushHudBatchingIfActive();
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
            AnnihilationBladeEX.LOGGER.error("[Terminus UI] Resonance field pass failed safely.", throwable);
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
      ImmediatelyFastCompat.flushHudBatchingIfActive();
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

      BufferBuilder bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int triCount = 0;

      // 1. 仅在 Z2B（frontLayer=true）绘制全息琥珀双层时序残影玻璃（Kind 4）与过去→现在弯曲光丝（Kind 5）
      if (frontLayer) {
         triCount += this.geoEmitter.emitChronoPastGhosts(bb, res, field, poseTx, poseTy, scaleX, scaleY, fbH, guiScale, spec.timeSec());
      }

      // 2. 3D 立体棱晶幻影千刃（Kind 0 剑身 + Kind 1 高斯丝绸剑尾），按 curDepthZ 分 Z2A 环后 / Z2B 环前双夹层立体穿插！
      triCount += this.geoEmitter.emitPhantomBladesLayer(bb, res, bhCxPx, bhCyPx, rPxX, rPxY, guiScale, frontLayer);

      // 3. 仅在 Z2B（frontLayer=true）绘制绕视界外缘悬链弧线的 3D 金属浮雕黑金因果锁链（Kind 2）与六芒锚扣/星珠（Kind 3）
      if (frontLayer) {
         triCount += this.geoEmitter.emitEchoCausalChains(bb, res, causal, bhCxPx, bhCyPx, rPxX, rPxY, guiScale);
      }

      MeshData rendered = bb.build();
      if (rendered == null || triCount == 0) {
         if (rendered != null) {
            rendered.close();
         }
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
            AnnihilationBladeEX.LOGGER.error("[Terminus UI] Resonance GPU geometry pass failed safely.", throwable);
         } finally {
            if (!uploaded) {
               rendered.close();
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
         GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, 0, 0);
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
}
