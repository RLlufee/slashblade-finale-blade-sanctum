package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.gl.RenderFence;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.nio.ByteBuffer;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * 掌中终焉 6.0 · T1.6-F 七法则跨维度共振渲染器（Pass Z1.6 全分辨率共振场 + Pass Z2B 过去虚影 / 48 棱晶千刃 / 黑金锁链）。
 * <p>
 * <ul>
 *   <li><b>惰性真过去帧快照（{@code texPastSnapshot}）</b>：仅在投入「因果坍缩」建立 {@code Ψ-0k} 时按需分配并由
 *       {@code screenCopy} 硬件 {@code glBlitFramebuffer} 冻结真实过去画面，绝不自采样活动帧缓冲，退出/重载彻底释放；</li>
 *   <li><b>Pass Z1.6（{@code ab_tooltip_resonance}）</b>：统一绘制 SA 沿真实断口拓扑分区错位、{@code Ψ-0k} 过去帧时空窗口
 *       与 {@code ∅-01} 局部球壳测绘环及域内建筑细格；无共振活跃时 0 DrawCall 零开销；</li>
 *   <li><b>Pass Z2B（单批合批矢量与立体棱晶）</b>：绘制同处可辨的金色“过去碎镜”多边形虚影（带 {@code T -0.9s} 微标与连线）、
 *       48 枚真多边形棱晶幻影刃（实时感知 {@code ∅-01} 球壳内外，域内瞬转纯黑白空心 CAD 矢量刃，域外全彩穿行零中断）
 *       以及「归墟回响 × 因果坍缩/断空」多裂口黑金因果锁链网。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusResonanceVfxRenderer {
   public static final TerminusResonanceVfxRenderer INSTANCE = new TerminusResonanceVfxRenderer();

   private int pastFbo;
   private int pastTex;
   private int pastW;
   private int pastH;
   private boolean pastSnapshotValid;

   private final float[] voidZonePxScratch = new float[4];
   private final float[] tmpNodeX = new float[8];
   private final float[] tmpNodeY = new float[8];
   private final float[] tmpPtScratch = new float[2];

   private TerminusResonanceVfxRenderer() {
   }

   /** 释放惰性过去帧离屏目标（零显存泄漏）。 */
   public void release() {
      if (RenderSystem.isOnRenderThread()) {
         if (this.pastFbo != 0) {
            GL30.glDeleteFramebuffers(this.pastFbo);
         }
         if (this.pastTex != 0) {
            GL11.glDeleteTextures(this.pastTex);
         }
      }
      this.pastFbo = 0;
      this.pastTex = 0;
      this.pastW = 0;
      this.pastH = 0;
      this.pastSnapshotValid = false;
   }

   public void invalidatePastSnapshot() {
      this.pastSnapshotValid = false;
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

            // 若刚提交新的因果坍缩时窗，或尚无有效过去帧快照，立刻从当前 screenCopy 硬件拷入惰性 texPastSnapshot！
            boolean needCapture = res.consumePendingPastSnapshotCapture()
               || (res.activeTimeWindowCount() > 0 && (!this.pastSnapshotValid || this.pastW != fbW || this.pastH != fbH));
            if (needCapture && screenTex != 0) {
               this.capturePastSnapshotFromTexture(screenTex, fbW, fbH, savedDrawFbo);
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
    * Pass Z2B 顶层矢量共振叠加（位于前排碎镜玻璃与悬浮文字之间，绝不压字）：
    * 绘制因果坍缩“过去碎镜”金色线框残影、48 枚真多边形棱晶幻影千刃（自动按 {@code ∅-01} 球壳内外切换纯黑白 CAD / 全彩）
    * 以及「归墟回响 × 因果坍缩/断空」多裂口黑金因果锁链网。
    */
   public void renderResonanceOverlayVfx(
      GuiGraphics graphics,
      Font font,
      TerminusCausalField causal,
      TerminusShardField field,
      TerminusStickyTooltipController.FrameInteraction inter,
      float masterAlpha,
      boolean globalBp,
      float timeSec
   ) {
      TerminusResonanceField res = TerminusResonanceField.INSTANCE;
      float fieldVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
      float effMaster = masterAlpha * fieldVis;
      if (effMaster <= 0.01F || !res.hasAnyOverlayWork()) {
         return;
      }

      float bhCx = field.centerX();
      float bhCy = field.centerY();
      float clusterR = Math.max(field.clusterRadius(), 48.0F);
      TerminusResonanceField.VoidZone vz = res.voidZone();
      boolean hasZone = res.hasActiveVoidZone();

      graphics.flush();
      Matrix4f mat = graphics.pose().last().pose();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
      int triCount = 0;

      // ── 1. SE 3「因果坍缩」过去碎镜金色线框虚影（与实时碎镜形成同处“过去 vs 现在”对照！） ──
      for (int wi = 0; wi < TerminusResonanceField.MAX_TIME_WINDOWS; wi++) {
         TerminusResonanceField.TimeWindow tw = res.timeWindowAt(wi);
         if (!tw.active || tw.weight <= 0.04F || tw.frozenShardCount <= 0) {
            continue;
         }
         float winA = tw.weight * effMaster;
         for (int fi = 0; fi < tw.frozenShardCount; fi++) {
            TerminusResonanceField.FrozenPastShard fp = tw.frozenShards[fi];
            if (!fp.active || fp.shardSlot < 0 || fp.shardSlot >= field.activeCount()) {
               continue;
            }
            TerminusShardField.Shard live = field.shardAt(fp.shardSlot);
            if (!live.active || live.vertexCount < 3) {
               continue;
            }
            float pastX = bhCx + fp.pastOffGuiX;
            float pastY = bhCy + fp.pastOffGuiY;
            float pNormX = fp.pastOffGuiX / clusterR;
            float pNormY = -fp.pastOffGuiY / clusterR;
            float localBp = globalBp ? 1.0F : (hasZone ? vz.evalZoneWeight(pNormX, pNormY) : 0.0F);

            float gr = Mth.lerp(localBp, 0.98F, 0.96F);
            float gg = Mth.lerp(localBp, 0.78F, 0.99F);
            float gb = Mth.lerp(localBp, 0.36F, 1.00F);
            float pulse = 0.80F + 0.20F * Mth.sin(timeSec * 3.2F + wi * 1.9F + fi);

            // 绘出极锐虚线/双线过去多边形轮廓（无实心遮挡，不压字）
            int nVerts = Math.min(live.vertexCount, TerminusShardField.MAX_POLY_VERTS);
            float cosR = Mth.cos(fp.pastRotRad);
            float sinR = Mth.sin(fp.pastRotRad);
            float sc = live.curScale;
            for (int v = 0; v < nVerts; v++) {
               int vn = (v + 1) % nVerts;
               float ax = pastX + (live.polyX[v] * sc * cosR - live.polyY[v] * sc * sinR);
               float ay = pastY + (live.polyX[v] * sc * sinR + live.polyY[v] * sc * cosR);
               float bx = pastX + (live.polyX[vn] * sc * cosR - live.polyY[vn] * sc * sinR);
               float by = pastY + (live.polyX[vn] * sc * sinR + live.polyY[vn] * sc * cosR);
               triCount += emitDashedSegment(bb, mat, ax, ay, bx, by, 0.78F, 3.6F, 2.2F, gr, gg, gb, winA * 0.62F * pulse);
            }
            // 用极细因果时差虚线连接“过去残影中心 → 现代实时碎镜中心”，强调同一物体跨时空并存
            float dLive = Mth.sqrt((live.curX - pastX) * (live.curX - pastX) + (live.curY - pastY) * (live.curY - pastY));
            if (dLive > 6.0F) {
               triCount += emitDashedSegment(bb, mat, pastX, pastY, live.curX, live.curY, 0.56F, 2.4F, 2.8F, gr, gg, gb, winA * 0.48F);
               triCount += emitDiamond(bb, mat, pastX, pastY, 2.2F, 0.62F, gr, gg, gb, winA * 0.78F);
            }
         }
      }

      // ── 2. SE 5「幻影审判」48 枚真多边形棱晶飞刃（实时按 ∅-01 球壳内外动态切换纯黑白 CAD / 全彩！） ──
      TerminusResonanceField.PhantomVolley volley = res.phantomVolley();
      if (volley.active && volley.bladeCount > 0) {
         for (int i = 0; i < volley.bladeCount; i++) {
            TerminusResonanceField.PhantomBlade b = volley.blades[i];
            if (!b.active || b.alpha <= 0.015F) {
               continue;
            }
            float bx = bhCx + b.curNormX * clusterR;
            float by = bhCy - b.curNormY * clusterR;
            float dirGuiX = b.dirNormX;
            float dirGuiY = -b.dirNormY;
            float perpX = -dirGuiY;
            float perpY = dirGuiX;
            float localBp = globalBp ? 1.0F : (hasZone ? vz.evalZoneWeight(b.curNormX, b.curNormY) : 0.0F);
            float ba = b.alpha * effMaster;

            // 分层刃色调：0=母刃黑曜紫金 / 1=子刃空间冰青 / 2=追踪刃电光靛紫；域内 100% 纯黑白瓷白！
            float wingR;
            float wingG;
            float wingB;
            if (b.tier == 0) {
               wingR = 0.96F; wingG = 0.76F; wingB = 0.42F;
            } else if (b.tier == 1) {
               wingR = 0.22F; wingG = 0.92F; wingB = 1.00F;
            } else {
               wingR = 0.56F; wingG = 0.34F; wingB = 1.00F;
            }
            wingR = Mth.lerp(localBp, wingR, 0.96F);
            wingG = Mth.lerp(localBp, wingG, 0.99F);
            wingB = Mth.lerp(localBp, wingB, 1.00F);

            // 2a. 8 点收尖追猎星流拖尾（每段独立感知 ∅-01 内外实现丝带跨边界变色！）
            if (b.trailCount >= 2) {
               for (int k = 0; k < b.trailCount - 1; k++) {
                  float f0 = 1.0F - (float)k / (float)(b.trailCount - 1);
                  float f1 = 1.0F - (float)(k + 1) / (float)(b.trailCount - 1);
                  float x0 = bhCx + b.trailNormX[k] * clusterR;
                  float y0 = bhCy - b.trailNormY[k] * clusterR;
                  float x1 = bhCx + b.trailNormX[k + 1] * clusterR;
                  float y1 = bhCy - b.trailNormY[k + 1] * clusterR;
                  float segBp = globalBp ? 1.0F : (hasZone ? vz.evalZoneWeight(b.trailNormX[k], b.trailNormY[k]) : 0.0F);
                  float sr = Mth.lerp(segBp, wingR, 0.95F);
                  float sg = Mth.lerp(segBp, wingG, 0.98F);
                  float sb = Mth.lerp(segBp, wingB, 1.00F);
                  float w0 = (1.55F * b.scale) * f0;
                  float w1 = (1.55F * b.scale) * f1;
                  triCount += emitTaperedLine(bb, mat, x0, y0, x1, y1, w0, w1, sr, sg, sb, ba * f0 * f0 * 0.42F, ba * f1 * f1 * 0.42F);
                  triCount += emitTaperedLine(bb, mat, x0, y0, x1, y1, w0 * 0.36F, w1 * 0.36F, 0.98F, 0.99F, 1.00F, ba * f0 * f0 * 0.72F, ba * f1 * f1 * 0.72F);
               }
            }

            // 2b. 立体修长多边形棱晶长剑几何（锐利剑锋 + 收腰双折棱面 + 炽白剑脊 + 微扩菱形剑锷）
            float tipLen = 17.5F * b.scale;
            float tailLen = 11.5F * b.scale;
            float halfW = 2.25F * b.scale;
            float tipX = bx + dirGuiX * tipLen;
            float tipY = by + dirGuiY * tipLen;
            float tailX = bx - dirGuiX * tailLen;
            float tailY = by - dirGuiY * tailLen;
            float shL_X = bx + dirGuiX * (2.6F * b.scale) + perpX * halfW;
            float shL_Y = by + dirGuiY * (2.6F * b.scale) + perpY * halfW;
            float shR_X = bx + dirGuiX * (2.6F * b.scale) - perpX * halfW;
            float shR_Y = by + dirGuiY * (2.6F * b.scale) - perpY * halfW;
            float grdL_X = bx - dirGuiX * (4.2F * b.scale) + perpX * (halfW * 1.48F);
            float grdL_Y = by - dirGuiY * (4.2F * b.scale) + perpY * (halfW * 1.48F);
            float grdR_X = bx - dirGuiX * (4.2F * b.scale) - perpX * (halfW * 1.48F);
            float grdR_Y = by - dirGuiY * (4.2F * b.scale) - perpY * (halfW * 1.48F);

            if (localBp > 0.55F) {
               // Ø-01 球壳内 / 蓝图域：极锐纯黑墨心 + 100% 瓷白 CAD 空心矢量剑框！
               emitTri(bb, mat, tipX, tipY, shL_X, shL_Y, tailX, tailY, 0.015F, 0.020F, 0.030F, ba * 0.88F);
               emitTri(bb, mat, tipX, tipY, tailX, tailY, shR_X, shR_Y, 0.015F, 0.020F, 0.030F, ba * 0.88F);
               emitTri(bb, mat, shL_X, shL_Y, grdL_X, grdL_Y, tailX, tailY, 0.015F, 0.020F, 0.030F, ba * 0.84F);
               emitTri(bb, mat, shR_X, shR_Y, tailX, tailY, grdR_X, grdR_Y, 0.015F, 0.020F, 0.030F, ba * 0.84F);
               triCount += 4;
               triCount += emitLine(bb, mat, tipX, tipY, shL_X, shL_Y, 0.78F, 0.96F, 0.99F, 1.00F, ba * 0.96F);
               triCount += emitLine(bb, mat, shL_X, shL_Y, grdL_X, grdL_Y, 0.72F, 0.90F, 0.95F, 1.00F, ba * 0.92F);
               triCount += emitLine(bb, mat, grdL_X, grdL_Y, tailX, tailY, 0.68F, 0.82F, 0.90F, 0.98F, ba * 0.88F);
               triCount += emitLine(bb, mat, tailX, tailY, grdR_X, grdR_Y, 0.68F, 0.82F, 0.90F, 0.98F, ba * 0.88F);
               triCount += emitLine(bb, mat, grdR_X, grdR_Y, shR_X, shR_Y, 0.72F, 0.90F, 0.95F, 1.00F, ba * 0.92F);
               triCount += emitLine(bb, mat, shR_X, shR_Y, tipX, tipY, 0.78F, 0.96F, 0.99F, 1.00F, ba * 0.96F);
               triCount += emitLine(bb, mat, tailX, tailY, tipX, tipY, 0.55F, 0.98F, 0.99F, 1.00F, ba * 0.92F);
            } else {
               // 虚空主战域：左侧深邃黑曜晶面 + 右侧迎光冷锋棱翼 + 炽白剑脊
               emitTri(bb, mat, tipX, tipY, shL_X, shL_Y, tailX, tailY, wingR * 0.24F, wingG * 0.22F, wingB * 0.36F, ba * 0.92F);
               emitTri(bb, mat, shL_X, shL_Y, grdL_X, grdL_Y, tailX, tailY, wingR * 0.34F, wingG * 0.30F, wingB * 0.46F, ba * 0.90F);
               emitTri(bb, mat, tipX, tipY, tailX, tailY, shR_X, shR_Y, wingR * 0.84F, wingG * 0.88F, wingB * 0.98F, ba * 0.94F);
               emitTri(bb, mat, shR_X, shR_Y, tailX, tailY, grdR_X, grdR_Y, wingR * 0.94F, wingG * 0.96F, wingB * 1.00F, ba * 0.90F);
               triCount += 4;
               triCount += emitLine(bb, mat, tipX, tipY, shL_X, shL_Y, 0.70F, wingR, wingG, wingB, ba * 0.92F);
               triCount += emitLine(bb, mat, tipX, tipY, shR_X, shR_Y, 0.72F, 0.96F, 0.99F, 1.00F, ba * 0.96F);
               triCount += emitLine(bb, mat, tailX, tailY, tipX, tipY, 0.78F, 0.98F, 0.99F, 1.00F, ba * 0.96F);
            }
         }
      }

      // ── 3. 「归墟回响 × 因果坍缩 / 断空」多裂口黑金立体因果锁链网 ──
      float chainMix = res.echoChainMix();
      if (chainMix > 0.01F) {
         int nodeCount = 0;
         this.tmpNodeX[nodeCount] = bhCx + res.echoChainOriginX() * clusterR;
         this.tmpNodeY[nodeCount] = bhCy - res.echoChainOriginY() * clusterR;
         nodeCount++;
         for (int wi = 0; wi < TerminusResonanceField.MAX_TIME_WINDOWS && nodeCount < 8; wi++) {
            TerminusResonanceField.TimeWindow tw = res.timeWindowAt(wi);
            if (tw.active && tw.weight > 0.05F) {
               this.tmpNodeX[nodeCount] = bhCx + tw.cx * clusterR;
               this.tmpNodeY[nodeCount] = bhCy - tw.cy * clusterR;
               nodeCount++;
            }
         }
         for (int vi = 0; vi < TerminusCausalField.MAX_RIFT_VORTICES && nodeCount < 8; vi++) {
            TerminusCausalField.RiftVortex v = causal.vortexAt(vi);
            if (v.active && v.weight > 0.05F) {
               this.tmpNodeX[nodeCount] = bhCx + v.cx * clusterR;
               this.tmpNodeY[nodeCount] = bhCy - v.cy * clusterR;
               nodeCount++;
            }
         }
         for (int ci = 0; ci < TerminusCausalField.MAX_CUT_SCARS && nodeCount < 8; ci++) {
            TerminusCausalField.CutScar c = causal.cutAt(ci);
            if (c.active && c.weight > 0.05F) {
               // 锚定断口远端两侧（t=0.22 与 t=0.78），彻底避免过圆心断口在 (0,0) 缩成短线段
               float tA = (ci % 2 == 0) ? 0.22F : 0.78F;
               c.evalPoint(tA, this.tmpPtScratch);
               this.tmpNodeX[nodeCount] = bhCx + this.tmpPtScratch[0] * clusterR;
               this.tmpNodeY[nodeCount] = bhCy - this.tmpPtScratch[1] * clusterR;
               nodeCount++;
               if (nodeCount < 8) {
                  c.evalPoint(1.0F - tA, this.tmpPtScratch);
                  this.tmpNodeX[nodeCount] = bhCx + this.tmpPtScratch[0] * clusterR;
                  this.tmpNodeY[nodeCount] = bhCy - this.tmpPtScratch[1] * clusterR;
                  nodeCount++;
               }
            }
         }
         // 严格控制星环辐射拓扑：中心节点 0 辐射连向最多 4 个外围主裂口（时窗/涡眼/断口远端）+ 外围闭环锁链，清澈不堆叠！
         int limitNodes = Math.min(nodeCount, 5);
         float ca = chainMix * effMaster;
         float chainProg = res.echoChainProgress();
         for (int idx = 1; idx < limitNodes; idx++) {
            int nextRing = (idx + 1 < limitNodes) ? (idx + 1) : 1;
            for (int mode = 0; mode < 2; mode++) {
               if (mode == 1 && limitNodes < 3) {
                  continue;
               }
               float x0 = (mode == 0) ? this.tmpNodeX[0] : this.tmpNodeX[idx];
               float y0 = (mode == 0) ? this.tmpNodeY[0] : this.tmpNodeY[idx];
               float x1 = (mode == 0) ? this.tmpNodeX[idx] : this.tmpNodeX[nextRing];
               float y1 = (mode == 0) ? this.tmpNodeY[idx] : this.tmpNodeY[nextRing];
               float cdx = x1 - x0;
               float cdy = y1 - y0;
               float cDist = Mth.sqrt(cdx * cdx + cdy * cdy);
               if (cDist < 24.0F) {
                  continue;
               }
               float cux = cdx / cDist;
               float cuy = cdy / cDist;
               float cnx = -cuy;
               float cny = cux;
               float midNx = ((x0 + x1) * 0.5F - bhCx) / clusterR;
               float midNy = -((y0 + y1) * 0.5F - bhCy) / clusterR;
               float localBp = globalBp ? 1.0F : (hasZone ? vz.evalZoneWeight(midNx, midNy) : 0.0F);
               float cr = Mth.lerp(localBp, 0.98F, 0.96F);
               float cg = Mth.lerp(localBp, 0.80F, 0.99F);
               float cb = Mth.lerp(localBp, 0.40F, 1.00F);
               float bowSign = ((idx + mode) % 2 == 0) ? 1.0F : -1.0F;
               float maxBow = Math.min(11.0F, cDist * 0.065F) * bowSign;
               float chainA = (mode == 0 ? 0.96F : 0.72F) * ca;

               // 中央炽金张力细主索 + 错落修长黑曜镶金菱环（间距 18px，清雅凌厉！）
               int links = Mth.clamp(Math.round(cDist / 18.0F), 4, 14);
               float halfL = (cDist / (float)links) * 0.38F;
               float prevX = x0;
               float prevY = y0;
               for (int s = 0; s < links; s++) {
                  float t1 = (float)(s + 1) / (float)links;
                  float tm = ((float)s + 0.5F) / (float)links;
                  float endX = Mth.lerp(t1, x0, x1) + cnx * (Mth.sin(t1 * (float)Math.PI) * maxBow);
                  float endY = Mth.lerp(t1, y0, y1) + cny * (Mth.sin(t1 * (float)Math.PI) * maxBow);
                  triCount += emitLine(bb, mat, prevX, prevY, endX, endY, 0.68F, cr, cg, cb, chainA * 0.62F);
                  prevX = endX;
                  prevY = endY;

                  float mx = Mth.lerp(tm, x0, x1) + cnx * (Mth.sin(tm * (float)Math.PI) * maxBow);
                  float my = Mth.lerp(tm, y0, y1) + cny * (Mth.sin(tm * (float)Math.PI) * maxBow);
                  float halfW = (s % 2 == 0) ? 2.05F : 0.88F;
                  float p0x = mx + cux * halfL;
                  float p0y = my + cuy * halfL;
                  float p1x = mx + cnx * halfW;
                  float p1y = my + cny * halfW;
                  float p2x = mx - cux * halfL;
                  float p2y = my - cuy * halfL;
                  float p3x = mx - cnx * halfW;
                  float p3y = my - cny * halfW;
                  emitTri(bb, mat, p0x, p0y, p1x, p1y, p2x, p2y, 0.020F, 0.018F, 0.036F, chainA * 0.86F);
                  emitTri(bb, mat, p0x, p0y, p2x, p2y, p3x, p3y, 0.020F, 0.018F, 0.036F, chainA * 0.86F);
                  triCount += 2;
                  triCount += emitLine(bb, mat, p0x, p0y, p1x, p1y, 0.70F, cr, cg, cb, chainA * 0.94F);
                  triCount += emitLine(bb, mat, p1x, p1y, p2x, p2y, 0.70F, cr, cg, cb, chainA * 0.94F);
                  triCount += emitLine(bb, mat, p2x, p2y, p3x, p3y, 0.70F, cr, cg, cb, chainA * 0.94F);
                  triCount += emitLine(bb, mat, p3x, p3y, p0x, p0y, 0.70F, cr, cg, cb, chainA * 0.94F);
               }
               // 外围节点双层空心锁扣 + 逆流光珠
               if (mode == 0) {
                  triCount += emitDiamond(bb, mat, x1, y1, 4.2F, 0.78F, cr, cg, cb, chainA * 0.95F);
                  triCount += emitDiamond(bb, mat, x1, y1, 2.2F, 0.62F, 1.0F, 0.96F, 0.82F, chainA);
               }
               float beadU = (1.0F - chainProg + idx * 0.23F) % 1.0F;
               float beadBow = Mth.sin(beadU * (float)Math.PI) * maxBow;
               float beadX = Mth.lerp(beadU, x0, x1) + cnx * beadBow;
               float beadY = Mth.lerp(beadU, y0, y1) + cny * beadBow;
               triCount += emitDiamond(bb, mat, beadX, beadY, 2.8F, 0.92F, 1.0F, 0.96F, 0.84F, chainA);
            }
         }
      }

      BufferBuilder.RenderedBuffer rendered = bb.end();
      if (triCount > 0) {
         BufferUploader.drawWithShader(rendered);
      } else {
         rendered.release();
      }
      RenderSystem.defaultBlendFunc();

      // ── 4. 因果坍缩时窗极轻无框时差微标（T -0.9s，全局蓝图态交由 Ψ-01 · -0.9s 统一接管不重复！） ──
      if (font != null && !globalBp) {
         for (int wi = 0; wi < TerminusResonanceField.MAX_TIME_WINDOWS; wi++) {
            TerminusResonanceField.TimeWindow tw = res.timeWindowAt(wi);
            if (!tw.active || tw.weight <= 0.12F) {
               continue;
            }
            float localBp = globalBp ? 1.0F : (hasZone ? vz.evalZoneWeight(tw.cx, tw.cy) : 0.0F);
            float wx = bhCx + tw.cx * clusterR;
            float wy = bhCy - tw.cy * clusterR;
            float a = tw.weight * effMaster * 0.86F;
            if (a > 0.06F) {
               String stamp = String.format(Locale.ROOT, "T -%.1fs", Math.max(0.1F, tw.capturedDeltaSec));
               float sc = 0.64F;
               float sw = font.width(stamp) * sc;
               float tx = wx - sw * 0.5F;
               float ty = wy + tw.halfWidthNorm * clusterR + 4.0F;
               int bgCol = (Math.round(a * 175.0F) << 24) | 0x03060B;
               int txtRgb = localBp > 0.5F ? 0xF5FAFF : 0xFFDF85;
               int txtCol = (Math.round(a * 240.0F) << 24) | txtRgb;
               graphics.fill(Math.round(tx - 2.5F), Math.round(ty - 1.0F), Math.round(tx + sw + 2.5F), Math.round(ty + 6.5F), bgCol);
               graphics.pose().pushPose();
               graphics.pose().translate(tx, ty, 0.0F);
               graphics.pose().scale(sc, sc, 1.0F);
               graphics.drawString(font, stamp, 0, 0, txtCol, true);
               graphics.pose().popPose();
            }
         }
      }
   }

   private void capturePastSnapshotFromTexture(int srcTex, int w, int h, int restoreDrawFbo) {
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
      // 借助临时读 FBO 将已就绪的 screenCopy 纹理安全 Blit 至 pastFbo（100% 避开活动 FBO 自采样）
      int tmpReadFbo = GL30.glGenFramebuffers();
      try {
         GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, tmpReadFbo);
         GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, srcTex, 0);
         GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.pastFbo);
         GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
         this.pastSnapshotValid = true;
      } finally {
         GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, restoreDrawFbo);
         GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, restoreDrawFbo);
         GL30.glDeleteFramebuffers(tmpReadFbo);
      }
   }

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
         shader.safeGetUniform("TimeWinPos" + slot).set(0.0F, 0.0F, 0.36F, 0.0F);
         shader.safeGetUniform("TimeWinTag" + slot).set(0.42F, 0.145F, 0.0F, 0.0F);
      }
      return packed;
   }

   private static void emitTri(
      BufferBuilder bb, Matrix4f mat,
      float x0, float y0, float x1, float y1, float x2, float y2,
      float r, float g, float b, float a
   ) {
      bb.vertex(mat, x0, y0, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x1, y1, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x2, y2, 0.0F).color(r, g, b, a).endVertex();
   }

   private static int emitLine(
      BufferBuilder bb, Matrix4f mat,
      float x0, float y0, float x1, float y1,
      float thickness, float r, float g, float b, float a
   ) {
      return emitTaperedLine(bb, mat, x0, y0, x1, y1, thickness * 0.5F, thickness * 0.5F, r, g, b, a, a);
   }

   private static int emitTaperedLine(
      BufferBuilder bb, Matrix4f mat,
      float x0, float y0, float x1, float y1,
      float hw0, float hw1,
      float r, float g, float b, float a0, float a1
   ) {
      float dx = x1 - x0;
      float dy = y1 - y0;
      float len = Mth.sqrt(dx * dx + dy * dy);
      if (len < 0.25F || (a0 <= 0.004F && a1 <= 0.004F)) {
         return 0;
      }
      float nx = -dy / len;
      float ny = dx / len;
      bb.vertex(mat, x0 - nx * hw0, y0 - ny * hw0, 0.0F).color(r, g, b, a0).endVertex();
      bb.vertex(mat, x0 + nx * hw0, y0 + ny * hw0, 0.0F).color(r, g, b, a0).endVertex();
      bb.vertex(mat, x1 + nx * hw1, y1 + ny * hw1, 0.0F).color(r, g, b, a1).endVertex();
      bb.vertex(mat, x0 - nx * hw0, y0 - ny * hw0, 0.0F).color(r, g, b, a0).endVertex();
      bb.vertex(mat, x1 + nx * hw1, y1 + ny * hw1, 0.0F).color(r, g, b, a1).endVertex();
      bb.vertex(mat, x1 - nx * hw1, y1 - ny * hw1, 0.0F).color(r, g, b, a1).endVertex();
      return 2;
   }

   private static int emitDashedSegment(
      BufferBuilder bb, Matrix4f mat,
      float x0, float y0, float x1, float y1,
      float thickness, float dashLen, float gapLen,
      float r, float g, float b, float a
   ) {
      float dx = x1 - x0;
      float dy = y1 - y0;
      float len = Mth.sqrt(dx * dx + dy * dy);
      if (len < 1.0F || a <= 0.004F) {
         return 0;
      }
      float ux = dx / len;
      float uy = dy / len;
      float step = Math.max(1.5F, dashLen + gapLen);
      int tris = 0;
      for (float d = 0.0F; d < len; d += step) {
         float dEnd = Math.min(len, d + dashLen);
         if (dEnd - d > 0.5F) {
            tris += emitLine(bb, mat, x0 + ux * d, y0 + uy * d, x0 + ux * dEnd, y0 + uy * dEnd, thickness, r, g, b, a);
         }
      }
      return tris;
   }

   private static int emitDiamond(
      BufferBuilder bb, Matrix4f mat,
      float cx, float cy, float rad, float thickness,
      float r, float g, float b, float a
   ) {
      int tris = 0;
      tris += emitLine(bb, mat, cx, cy - rad, cx + rad, cy, thickness, r, g, b, a);
      tris += emitLine(bb, mat, cx + rad, cy, cx, cy + rad, thickness, r, g, b, a);
      tris += emitLine(bb, mat, cx, cy + rad, cx - rad, cy, thickness, r, g, b, a);
      tris += emitLine(bb, mat, cx - rad, cy, cx, cy - rad, thickness, r, g, b, a);
      return tris;
   }
}
