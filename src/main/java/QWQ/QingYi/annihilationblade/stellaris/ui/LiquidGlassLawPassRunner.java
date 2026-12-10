package QWQ.QingYi.annihilationblade.stellaris.ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.capture.StellarisProceduralAssets;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisRenderFence;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * 物理液态玻璃观测终端五大宇宙法则 Pass 4、顶层光效叠加与 Uniform 打包器（Step 9.2 自 {@link LiquidGlassTooltipPass} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class LiquidGlassLawPassRunner {
   private LiquidGlassLawPassRunner() {
   }

   static void runLawPostPass(
      LiquidGlassTooltipPass pass,
      LiquidGlassTooltipPass.LayoutSpec spec,
      StellarisTooltipShowcaseController.ShowcaseState sc,
      StellarisProceduralAssets assets,
      int savedDrawFbo,
      int fbW,
      int fbH,
      int blueTex,
      boolean hasNoise3d,
      boolean wantPodAperture,
      float masterAlpha,
      float guiScale,
      double scaleX,
      double scaleY,
      float poseTx,
      float poseTy,
      float mainCxPx,
      float mainCyPx,
      float mainHwPx,
      float mainHhPx,
      float podCxPx,
      float podCyPx,
      float podOuterPx,
      float podInnerPx,
      float lawOriginScreenX,
      float lawOriginScreenY
   ) {
      // ─────────── Pass 4（五大原生宇宙法则激活期间）：全屏拷贝 + 独立空间后处理（零常态开销，杜绝自采样） ───────────
      ShaderInstance postShader = resolveLawPostShader(sc.lawType());
      if (sc.lawIntensity() > 0.004F && postShader != null) {
         pass.targets.ensureScreenSliceTarget(fbW, fbH);
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.disableBlend();

         GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, pass.targets.screenSliceCopy.framebuffer());
         GL30.glBlitFramebuffer(
            0, 0, fbW, fbH,
            0, 0, fbW, fbH,
            GL11.GL_COLOR_BUFFER_BIT,
            GL11.GL_NEAREST
         );

         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
         GlStateManager._viewport(0, 0, fbW, fbH);
         float effectiveLawInten = Mth.clamp(sc.lawIntensity() * masterAlpha, 0.0F, 1.0F);
         float hasPodFlag = (spec.dualBodyPod() && podOuterPx > 2.0F) ? 1.0F : 0.0F;
         float podBoxR = Math.max(4.0F, spec.dualBodyPod() ? podOuterPx : podInnerPx);

         if (sc.lawType() == 2) {
            // Law 2 宇宙弦切保持已实机验收定型的 st_tooltip_slice 零改动直通
            postShader.setSampler("Sampler0", pass.targets.screenSliceCopy.texture());
            postShader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
            postShader.safeGetUniform("SliceMeta").set(
               effectiveLawInten,
               Mth.clamp(sc.lawProgress(), 0.0F, 1.0F),
               guiScale,
               sc.lawSeed()
            );
            postShader.safeGetUniform("SliceOrigin").set(
               lawOriginScreenX,
               lawOriginScreenY,
               sc.dirX(),
               sc.dirY()
            );
            postShader.safeGetUniform("PanelBox").set(mainCxPx, mainCyPx, mainHwPx, mainHhPx);
            postShader.safeGetUniform("PodBox").set(podCxPx, podCyPx, Math.max(4.0F, podOuterPx), hasPodFlag);
            pass.drawFullscreenTriangle(postShader, null);
         } else {
            // Step 8.6：Law 1 曲率 / Law 3 熵增 / Law 4 伽马 / Law 5 真空衰变 统一全屏空间后处理协议
            postShader.setSampler("Sampler0", pass.targets.screenSliceCopy.texture());
            postShader.setSampler("Sampler1", blueTex);
            postShader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
            postShader.safeGetUniform("LawMeta").set(
               effectiveLawInten,
               Mth.clamp(sc.lawProgress(), 0.0F, 1.0F),
               guiScale,
               sc.lawSeed()
            );
            postShader.safeGetUniform("LawOrigin").set(
               lawOriginScreenX,
               lawOriginScreenY,
               sc.dirX(),
               sc.dirY()
            );
            postShader.safeGetUniform("PanelBox").set(mainCxPx, mainCyPx, mainHwPx, mainHhPx);
            postShader.safeGetUniform("PodBox").set(
               podCxPx,
               podCyPx,
               podBoxR,
               wantPodAperture ? 1.0F : 0.0F
            );
            postShader.safeGetUniform("LawExtra").set(
               hasNoise3d ? 1.0F : 0.0F,
               spec.timeSec(),
               (float)(pass.frameCounter & 1023),
               StellarisPhaseState.bladePhase()
            );
            final boolean isGammaLaw = (sc.lawType() == 4);
            final int uploadGammaCount;
            if (isGammaLaw) {
               uploadGammaCount = packGammaCannonsFullScreen(pass, sc, poseTx, poseTy, scaleX, scaleY, fbH, guiScale);
               float mouseFullX = (float)(spec.mouseGuiX() * scaleX);
               float mouseFullY = (float)(fbH - spec.mouseGuiY() * scaleY);
               float focusFullX = (float)((sc.gammaFocusGuiX() + poseTx) * scaleX);
               float focusFullY = (float)(fbH - (sc.gammaFocusGuiY() + poseTy) * scaleY);
               postShader.safeGetUniform("GammaMeta").set(
                  (float)uploadGammaCount,
                  mouseFullX,
                  mouseFullY,
                  Mth.clamp(sc.gammaCursorHitFlash(), 0.0F, 1.0F)
               );
               postShader.safeGetUniform("GammaFocus").set(
                  focusFullX,
                  focusFullY,
                  sc.gammaImpactAgeSec(),
                  Mth.clamp(sc.gammaImpactStrength(), 0.0F, 1.0F)
               );
            } else {
               uploadGammaCount = 0;
            }
            pass.drawFullscreenTriangle(postShader, progId -> {
               if (hasNoise3d) {
                  StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0 + StellarisGlGuard.NOISE3D_UNIT);
                  GL11.glBindTexture(GL12.GL_TEXTURE_3D, assets.noise3dTexture());
                  int loc = GL20.glGetUniformLocation(progId, "Noise3D");
                  if (loc >= 0) {
                     GL20.glUniform1i(loc, StellarisGlGuard.NOISE3D_UNIT);
                  }
                  StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
               }
               if (isGammaLaw && uploadGammaCount > 0) {
                  int locA = GL20.glGetUniformLocation(progId, "CannonA[0]");
                  if (locA < 0) locA = GL20.glGetUniformLocation(progId, "CannonA");
                  if (locA >= 0) GL20.glUniform4fv(locA, pass.gammaCannonABuf);
                  int locB = GL20.glGetUniformLocation(progId, "CannonB[0]");
                  if (locB < 0) locB = GL20.glGetUniformLocation(progId, "CannonB");
                  if (locB >= 0) GL20.glUniform4fv(locB, pass.gammaCannonBBuf);
                  int locC = GL20.glGetUniformLocation(progId, "CannonC[0]");
                  if (locC < 0) locC = GL20.glGetUniformLocation(progId, "CannonC");
                  if (locC >= 0) GL20.glUniform4fv(locC, pass.gammaCannonCBuf);
               }
            });
         }
      }
   }

   @Nullable
   static ShaderInstance resolveLawPostShader(int lawType) {
      return switch (lawType) {
         case 1 -> StellarisShaders.tooltipCurvature;
         case 2 -> StellarisShaders.tooltipSlice;
         case 3 -> StellarisShaders.tooltipEntropy;
         case 4 -> StellarisShaders.tooltipGamma;
         case 5 -> StellarisShaders.tooltipVacuum;
         default -> null;
      };
   }

   /**
    * Pass 5（Step 8.6 方案 B）：仅在核心爆发/停拍的 0.12~0.25s 黄金窗于顶层文字与 Readout 胶囊之上叠加极薄瞬间光学层，
    * 严格内置中心正文护罩避免糊字，零拷屏零常驻开销。
    */
   static void renderTopOverlay(LiquidGlassTooltipPass pass, GuiGraphics graphics, LiquidGlassTooltipPass.LayoutSpec spec) {
      if (pass.degraded || !pass.canRender()) {
         return;
      }
      StellarisTooltipShowcaseController.ShowcaseState sc = spec.showcase();
      ShaderInstance overlayShader = StellarisShaders.tooltipOverlay;
      if (sc == null || sc.topOverlayIntensity() <= 0.004F || overlayShader == null) {
         return;
      }
      float masterAlpha = Mth.clamp(spec.masterAlpha(), 0.0F, 1.0F);
      if (masterAlpha <= 0.002F) {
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
      double scaleX = (double)fbW / (double)spec.guiWidth();
      double scaleY = (double)fbH / (double)spec.guiHeight();
      float guiScale = (float)Math.max(1.0, 0.5 * (scaleX + scaleY));

      float mainCxPx = (float)((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX);
      float mainCyPx = (float)(fbH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY);
      float mainHwPx = (float)(spec.mainW() * 0.5F * scaleX);
      float mainHhPx = (float)(spec.mainH() * 0.5F * scaleY);
      float podCxPx = (float)((spec.podCenterX() + poseTx) * scaleX);
      float podCyPx = (float)(fbH - (spec.podCenterY() + poseTy) * scaleY);
      float podR = Math.max(4.0F, (spec.dualBodyPod() ? spec.podOuterRadius() : spec.podInnerRadius()) * guiScale);
      float lawOriginScreenX = (float)((sc.originGuiX() + poseTx) * scaleX);
      float lawOriginScreenY = (float)(fbH - (sc.originGuiY() + poseTy) * scaleY);
      if (sc.lawType() == 4) {
         lawOriginScreenX = (float)((sc.gammaFocusGuiX() + poseTx) * scaleX);
         lawOriginScreenY = (float)(fbH - (sc.gammaFocusGuiY() + poseTy) * scaleY);
      }

      try (StellarisRenderFence ignoredFence = StellarisRenderFence.enterWithProjection("LiquidGlassTopOverlay")) {
         StellarisGlGuard guard = StellarisGlGuard.capture();
         try {
            FxPipeline.syncBlendCache();
            pass.ensureFullscreenVbo();
            StellarisProceduralAssets assets = StellarisProceduralAssets.INSTANCE;
            int blueTex = assets.ready() ? assets.blueNoiseTexture() : 0;

            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(
               GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
               GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
            );
            GlStateManager._viewport(0, 0, fbW, fbH);
            if (blueTex != 0) {
               overlayShader.setSampler("Sampler0", blueTex);
            }
            overlayShader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
            overlayShader.safeGetUniform("OverlayMeta").set(
               (float)sc.lawType(),
               Mth.clamp(sc.lawProgress(), 0.0F, 1.0F),
               Mth.clamp(sc.topOverlayIntensity() * masterAlpha, 0.0F, 1.0F),
               guiScale
            );
            overlayShader.safeGetUniform("LawOrigin").set(lawOriginScreenX, lawOriginScreenY, sc.dirX(), sc.dirY());
            overlayShader.safeGetUniform("PanelBox").set(mainCxPx, mainCyPx, mainHwPx, mainHhPx);
            overlayShader.safeGetUniform("PodBox").set(podCxPx, podCyPx, podR, spec.podSlotEnabled() ? 1.0F : 0.0F);
            overlayShader.safeGetUniform("OverlayExtra").set(
               sc.lawSeed(),
               spec.timeSec(),
               masterAlpha,
               sc.lawType() == 4 ? sc.gammaImpactAgeSec() : 0.0F
            );
            pass.drawFullscreenTriangle(overlayShader, null);
         } finally {
            guard.restore();
            FxPipeline.syncBlendCache();
         }
      } catch (Throwable throwable) {
         Annihilationblade.LOGGER.warn("[Stellaris UI] TopOverlay pass skipped safely: {}", throwable.toString());
      }
   }

   static int packShapes(LiquidGlassTooltipPass pass, 
      LiquidGlassTooltipPass.LayoutSpec spec,
      float poseTx,
      float poseTy,
      double scaleX,
      double scaleY,
      int fbH,
      int capX0,
      int capY0,
      float guiScale
   ) {
      for (int i = 0; i < pass.shapeRectBuf.length; i++) {
         pass.shapeRectBuf[i] = 0.0F;
         pass.shapeMetaBuf[i] = 0.0F;
      }

      float mainCx = (float)((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX) - capX0;
      float mainCy = (float)(fbH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY) - capY0;
      float mainHw = (float)(spec.mainW() * 0.5F * scaleX);
      float mainHh = (float)(spec.mainH() * 0.5F * scaleY);
      pass.shapeRectBuf[0] = mainCx;
      pass.shapeRectBuf[1] = mainCy;
      pass.shapeRectBuf[2] = mainHw;
      pass.shapeRectBuf[3] = mainHh;
      pass.shapeMetaBuf[0] = 16.0F * guiScale;
      pass.shapeMetaBuf[1] = 4.2F;
      pass.shapeMetaBuf[2] = 0.0F;
      pass.shapeMetaBuf[3] = 0.0F;

      int count = 1;
      if (spec.dualBodyPod() && spec.podOuterRadius() > 4.0F) {
         float podCx = (float)((spec.podCenterX() + poseTx) * scaleX) - capX0;
         float podCy = (float)(fbH - (spec.podCenterY() + poseTy) * scaleY) - capY0;
         float podR = spec.podOuterRadius() * guiScale;
         pass.shapeRectBuf[4] = podCx;
         pass.shapeRectBuf[5] = podCy;
         pass.shapeRectBuf[6] = podR;
         pass.shapeRectBuf[7] = podR;
         pass.shapeMetaBuf[4] = podR;
         pass.shapeMetaBuf[5] = 2.0F;
         pass.shapeMetaBuf[6] = 1.0F;
         pass.shapeMetaBuf[7] = Math.max(8.0F, spec.sminBridgeGuiPx()) * guiScale;
         count = 2;
      }
      return count;
   }

   static int packRipples(LiquidGlassTooltipPass pass, 
      LiquidGlassTooltipPass.LayoutSpec spec,
      float poseTx,
      float poseTy,
      double scaleX,
      double scaleY,
      int fbH,
      int capX0,
      int capY0
   ) {
      for (int i = 0; i < pass.rippleLocalBuf.length; i++) {
         pass.rippleLocalBuf[i] = 0.0F;
      }
      float[] src = spec.rippleGuiXyAgeAmp();
      int req = Math.min(LiquidGlassTooltipPass.MAX_RIPPLES, Math.max(0, spec.rippleCount()));
      if (src == null || req <= 0) {
         return 0;
      }
      int outIdx = 0;
      int maxSlots = Math.min(req, src.length / 4);
      for (int i = 0; i < maxSlots; i++) {
         int sBase = i * 4;
         float amp = src[sBase + 3];
         if (amp <= 0.005F) {
            continue;
         }
         int dBase = outIdx * 4;
         pass.rippleLocalBuf[dBase] = (float)((src[sBase] + poseTx) * scaleX) - capX0;
         pass.rippleLocalBuf[dBase + 1] = (float)(fbH - (src[sBase + 1] + poseTy) * scaleY) - capY0;
         pass.rippleLocalBuf[dBase + 2] = src[sBase + 2];
         pass.rippleLocalBuf[dBase + 3] = amp;
         outIdx++;
      }
      return outIdx;
   }

   static int packMeteorsFullScreen(LiquidGlassTooltipPass pass, 
      LiquidGlassTooltipPass.LayoutSpec spec,
      double scaleX,
      double scaleY,
      int fbH
   ) {
      for (int i = 0; i < pass.meteorABuf.length; i++) {
         pass.meteorABuf[i] = 0.0F;
         pass.meteorBBuf[i] = 0.0F;
      }
      float[] src = spec.meteorGuiPacked();
      int req = Math.min(LiquidGlassTooltipPass.MAX_METEORS, Math.max(0, spec.meteorCount()));
      if (src == null || req <= 0) {
         return 0;
      }
      int outIdx = 0;
      int maxSlots = Math.min(req, src.length / 8);
      for (int i = 0; i < maxSlots; i++) {
         int sBase = i * 8;
         float inten = src[sBase + 6];
         if (inten <= 0.005F) {
            continue;
         }
         int dBase = outIdx * 4;
         pass.meteorABuf[dBase]     = (float)(src[sBase] * scaleX);
         pass.meteorABuf[dBase + 1] = (float)(fbH - src[sBase + 1] * scaleY);
         pass.meteorABuf[dBase + 2] = (float)(src[sBase + 2] * scaleX);
         pass.meteorABuf[dBase + 3] = (float)(fbH - src[sBase + 3] * scaleY);

         pass.meteorBBuf[dBase]     = (float)(src[sBase + 4] * scaleX);
         pass.meteorBBuf[dBase + 1] = (float)(fbH - src[sBase + 5] * scaleY);
         pass.meteorBBuf[dBase + 2] = inten;
         pass.meteorBBuf[dBase + 3] = src[sBase + 7];
         outIdx++;
      }
      return outIdx;
   }

   static int packGammaCannonsFullScreen(LiquidGlassTooltipPass pass, 
      StellarisTooltipShowcaseController.ShowcaseState sc,
      float poseTx,
      float poseTy,
      double scaleX,
      double scaleY,
      int fbH,
      float guiScale
   ) {
      for (int i = 0; i < pass.gammaCannonABuf.length; i++) {
         pass.gammaCannonABuf[i] = 0.0F;
         pass.gammaCannonBBuf[i] = 0.0F;
         pass.gammaCannonCBuf[i] = 0.0F;
      }
      float[] src = sc.gammaCannonPacked();
      int req = Math.min(LiquidGlassTooltipPass.MAX_GAMMA_CANNONS, Math.max(0, sc.gammaCannonCount()));
      if (src == null || req <= 0) {
         return 0;
      }
      int stride = StellarisTooltipShowcaseController.GAMMA_CANNON_STRIDE;
      int maxSlots = Math.min(req, src.length / stride);
      int outIdx = 0;
      for (int i = 0; i < maxSlots; i++) {
         int s = i * stride;
         float alpha = src[s + 7];
         if (alpha <= 0.004F) {
            continue;
         }
         int d = outIdx * 4;
         // CannonA: xy=炮体中心物理像素(GL Y-up), zw=发射方向单位向量(GL Y-up)
         pass.gammaCannonABuf[d]     = (float)((src[s] + poseTx) * scaleX);
         pass.gammaCannonABuf[d + 1] = (float)(fbH - (src[s + 1] + poseTy) * scaleY);
         pass.gammaCannonABuf[d + 2] = src[s + 2];
         pass.gammaCannonABuf[d + 3] = src[s + 3];
         // CannonB: x=物理尺度半径(22*guiScale*scale), y=jawOpen(0..1.12), z=charge01(0..1), w=alpha(0..1)
         pass.gammaCannonBBuf[d]     = 22.0F * guiScale * src[s + 4];
         pass.gammaCannonBBuf[d + 1] = src[s + 5];
         pass.gammaCannonBBuf[d + 2] = src[s + 6];
         pass.gammaCannonBBuf[d + 3] = alpha;
         // CannonC: x=beamWidthScale, y=beamIntensity, z=beamReach01, w=tier+seed
         pass.gammaCannonCBuf[d]     = src[s + 8];
         pass.gammaCannonCBuf[d + 1] = src[s + 9];
         pass.gammaCannonCBuf[d + 2] = src[s + 10];
         pass.gammaCannonCBuf[d + 3] = src[s + 11];
         outIdx++;
      }
      return outIdx;
   }
}
