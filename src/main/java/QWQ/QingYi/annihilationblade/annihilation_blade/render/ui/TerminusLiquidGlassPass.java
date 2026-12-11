package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.capture.CinemaTextures;
import QWQ.QingYi.annihilationblade.render_engine.capture.ProceduralAssets;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.gl.RenderFence;
import QWQ.QingYi.annihilationblade.render_engine.target.FxTarget;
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
import org.lwjgl.opengl.GL30;

/**
 * 湮灭之刃电影级零测地线史瓦西黑洞 HDR Tooltip 渲染引擎（Z1 背层 → Z2 透明面板 → Z3 前景穿插 → Z4 法则后处理）。
 * <ol>
 *   <li><b>Pass Z1（{@link #renderBlackHoleBack}）</b>：
 *       硬件 {@code glBlitFramebuffer} 拷屏快照 → 在 {@code RGBA16F} 离屏目标执行 3D RK4 零测地线史瓦西黑洞光线追踪
 *       （真实弯曲银河星空 + 背后 MC 界面引力折射 + 多普勒增亮发光吸积盘 + 解析临界参数 $b_c$ 光子环 + 360° 外环抱星渊环后半圈）
 *       → 5 级可分离高斯 Bloom + 双遍水平变形电影星芒（Anamorphic Flare）→ AgX 电影合成回主缓冲；</li>
 *   <li><b>Pass Z2</b>：由 {@link QWQ.QingYi.annihilationblade.annihilation_blade.client.TerminusTooltipRenderer} 在其上直接渲染极薄透明面板与锐利矢量文字（不进 Bloom 零模糊）；</li>
 *   <li><b>Pass Z3（{@link #renderBlackHoleFront}）</b>：
 *       在文字绘制完成后渲染吸积盘前半弧 + 360° 外环抱星渊环前半圈进 {@code RGBA16F} → 轻柔光学溢光 Bloom/星芒 → 透明叠合于文字板前方；</li>
 *   <li><b>Pass Z4（{@link #renderPostLawAndOverlay}）</b>：
 *       点击 1 SA + 6 SE 芯片时执行全屏空间切裂/涡眼/蓝图 CRT 归零后处理与顶层星芒。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusLiquidGlassPass {
   public static final TerminusLiquidGlassPass INSTANCE = new TerminusLiquidGlassPass();

   public enum DebugPreviewMode {
      OFF,
      DEFAULT,
      BLUEPRINT,
      PINNED,
      ORBIT,
      CLOSEUP,
      CLASSIC,
      LAW_SA,
      LAW_DANKONG,
      LAW_RIFT,
      LAW_CAUSALITY,
      LAW_ECHO,
      LAW_PHANTOM,
      LAW_VOID;

      public TerminusTooltipShowcaseController.LawType debugLawType() {
         return switch (this) {
            case LAW_SA -> TerminusTooltipShowcaseController.LawType.SPATIAL_FRACTURE;
            case LAW_DANKONG -> TerminusTooltipShowcaseController.LawType.DANKONG;
            case LAW_RIFT -> TerminusTooltipShowcaseController.LawType.WORLD_RIFT;
            case LAW_CAUSALITY -> TerminusTooltipShowcaseController.LawType.CAUSALITY_COLLAPSE;
            case LAW_ECHO -> TerminusTooltipShowcaseController.LawType.TERMINUS_ECHO;
            case LAW_PHANTOM -> TerminusTooltipShowcaseController.LawType.PHANTOM_JUDGEMENT;
            case LAW_VOID -> TerminusTooltipShowcaseController.LawType.VOID_DOMINION;
            default -> TerminusTooltipShowcaseController.LawType.NONE;
         };
      }
   }

   public record LayoutSpec(
      float mainX,
      float mainY,
      float mainW,
      float mainH,
      float mouseGuiX,
      float mouseGuiY,
      int guiWidth,
      int guiHeight,
      float timeSec,
      TerminusStickyTooltipController.FrameInteraction interaction
   ) {
   }

   private final TerminusBlackHoleTargets targets = new TerminusBlackHoleTargets();
   @Nullable private VertexBuffer fullscreenVbo;
   private boolean degraded;
   private DebugPreviewMode debugPreviewMode = DebugPreviewMode.OFF;

   private TerminusLiquidGlassPass() {
   }

   public DebugPreviewMode debugPreviewMode() {
      return this.debugPreviewMode;
   }

   public void setDebugPreviewMode(@Nullable DebugPreviewMode mode) {
      this.debugPreviewMode = mode == null ? DebugPreviewMode.OFF : mode;
   }

   public void clearDegraded() {
      this.degraded = false;
   }

   public boolean canRender() {
      if (this.degraded || this.debugPreviewMode == DebugPreviewMode.CLASSIC) {
         return false;
      }
      EngineConfigSnapshot engineCfg = EngineConfigSnapshot.current();
      if (!engineCfg.rendererEnabled() || engineCfg.qualityPreset() == ModConfig.StellarisQualityPreset.FALLBACK) {
         return false;
      }
      TerminusConfigSnapshot tCfg = TerminusConfigSnapshot.current();
      if (this.debugPreviewMode == DebugPreviewMode.OFF && !tCfg.usesLiquidGlassTooltip()) {
         return false;
      }
      return TerminusShaders.tooltipBlackHoleReady();
   }

   /**
    * Pass Z1：全屏无框 RK4 零测地线史瓦西黑洞背层 + 弯曲银河星空 + 背后 MC 引力折射 + 外环抱星渊环后半圈
    * + RGBA16F 多级高斯 Bloom + 水平变形电影星芒 + AgX 合成。
    */
   public boolean renderBlackHoleBack(GuiGraphics graphics, LayoutSpec spec) {
      if (!this.canRender()) {
         return false;
      }
      ShaderInstance bhShader = TerminusShaders.tooltipBlackHole;
      ShaderInstance postShader = TerminusShaders.tooltipHdrPost;
      if (bhShader == null || postShader == null) {
         return false;
      }

      TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
      float masterAlpha = Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);
      if (masterAlpha <= 0.002F) {
         return true;
      }

      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
         return false;
      }

      graphics.flush();
      float renderScale = resolveHdrRenderScale();
      int maxSteps = resolveRaymarchSteps();

      try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusBlackHoleBack")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            this.ensureFullscreenVbo();
            ProceduralAssets.INSTANCE.ensureUploaded();
            CinemaTextures.INSTANCE.startBackgroundPreload();

            int savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            this.targets.ensure(fbW, fbH, renderScale);

            // 1. 零着色器硬件拷屏（用于史瓦西引力透镜弯曲背后真实 MC 背包界面，彻底零活动 FBO 自采样）
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();

            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.screenCopy.framebuffer());
            GL30.glBlitFramebuffer(0, 0, fbW, fbH, 0, 0, fbW, fbH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

            int hdrW = this.targets.hdrWidth();
            int hdrH = this.targets.hdrHeight();
            int blueTex = ProceduralAssets.INSTANCE.ready() ? ProceduralAssets.INSTANCE.blueNoiseTexture() : this.targets.screenCopy.texture();
            int mhdTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.DISK_MHD_DETAIL, blueTex);
            int milkyTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.MILKY_WAY_PANO, blueTex);

            // 2. 在 RGBA16F hdrScene 中运行 Z1 背层零测地线黑洞光追
            this.targets.hdrScene.clear();
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.hdrScene.framebuffer());
            GlStateManager._viewport(0, 0, hdrW, hdrH);
            this.bindBlackHoleUniforms(bhShader, graphics, spec, fbW, fbH, hdrW, hdrH,
               this.targets.screenCopy.texture(), mhdTex, blueTex, milkyTex, 0.0F, maxSteps);
            this.drawFullscreenTriangle(bhShader);

            // 3. 高阈值多级可分离高斯 Bloom + 双遍水平变形电影星芒（严格仅光子环与蓝移炽锋泛光）
            this.runBloomAndAnamorphicFlare(postShader, 2.15F);

            // 4. AgX 电影合成写回主画面（不透明替换，因为背层已完整包含弯曲的真实 MC 画面并按 masterAlpha 丝滑混合）
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._viewport(0, 0, fbW, fbH);
            RenderSystem.disableBlend();
            this.drawPostComposite(postShader, fbW, fbH, blueTex, 0.28F, 0.14F, 0.0F, 1.03F);
            return true;
         } catch (Throwable throwable) {
            this.degraded = true;
            Annihilationblade.LOGGER.error("[Terminus UI] BlackHole Z1 pass degraded safely until F3+T reload.", throwable);
            return false;
         } finally {
            guard.restore();
         }
      }
   }

   /**
    * Pass Z3：在极薄透明面板与全部文字绘制完成后，叠合吸积盘前半弧 + 360° 外环抱星渊环前半弧（带真 HDR 轻柔光学溢光）。
    */
   public void renderBlackHoleFront(GuiGraphics graphics, LayoutSpec spec) {
      if (!this.canRender()) {
         return;
      }
      TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
      float masterAlpha = Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);
      // 当面板与星渊环均已完全隐去（纯享观星模式）时，Z1 已单遍无缝渲染完完整黑洞，无需额外 Z3 Pass！
      if (masterAlpha <= 0.002F || (inter.panelOpacity() <= 0.01F && inter.ringAlphaScale() <= 0.01F)) {
         return;
      }

      ShaderInstance bhShader = TerminusShaders.tooltipBlackHole;
      ShaderInstance postShader = TerminusShaders.tooltipHdrPost;
      if (bhShader == null || postShader == null || !this.targets.hdrScene.ready()) {
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
         return;
      }

      graphics.flush();
      int maxSteps = resolveRaymarchSteps();

      try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusBlackHoleFront")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            this.ensureFullscreenVbo();

            int savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int hdrW = this.targets.hdrWidth();
            int hdrH = this.targets.hdrHeight();
            int blueTex = ProceduralAssets.INSTANCE.ready() ? ProceduralAssets.INSTANCE.blueNoiseTexture() : this.targets.screenCopy.texture();
            int mhdTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.DISK_MHD_DETAIL, blueTex);
            int milkyTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.MILKY_WAY_PANO, blueTex);

            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();

            // 1. 清空 hdrScene 并渲染 Z3 前景穿插层（吸积盘前弧 + 外环抱星渊环前半弧）
            this.targets.hdrScene.clear();
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.hdrScene.framebuffer());
            GlStateManager._viewport(0, 0, hdrW, hdrH);
            this.bindBlackHoleUniforms(bhShader, graphics, spec, fbW, fbH, hdrW, hdrH,
               this.targets.screenCopy.texture(), mhdTex, blueTex, milkyTex, 1.0F, maxSteps);
            this.drawFullscreenTriangle(bhShader);

            // 2. 前景轻柔光学溢光 Bloom & 变形星芒
            this.runBloomAndAnamorphicFlare(postShader, 2.05F);

            // 3. 透明叠合到文字板之上
            this.setupAlphaBlend();
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._viewport(0, 0, fbW, fbH);
            this.drawPostComposite(postShader, fbW, fbH, blueTex, 0.22F, 0.10F, 1.0F, 1.03F);
         } catch (Throwable throwable) {
            this.degraded = true;
            Annihilationblade.LOGGER.error("[Terminus UI] BlackHole Z3 pass degraded safely until F3+T reload.", throwable);
         } finally {
            guard.restore();
         }
      }
   }

   /** Pass Z4：点击 1 SA + 6 SE 芯片时的全屏空间变形/错位/蓝图归零后处理与顶层星芒叠加。 */
   public void renderPostLawAndOverlay(GuiGraphics graphics, LayoutSpec spec) {
      TerminusTooltipShowcaseController.ShowcaseState sc = spec.interaction().showcase();
      if (this.degraded || !sc.isLawActive() || !TerminusShaders.tooltipLawPostReady()) {
         return;
      }
      float masterAlpha = Mth.clamp(spec.interaction().visibilityAlpha(), 0.0F, 1.0F);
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

      try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusLawPost")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            this.ensureFullscreenVbo();
            ProceduralAssets.INSTANCE.ensureUploaded();

            int savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            this.targets.ensure(fbW, fbH, resolveHdrRenderScale());

            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.screenCopy.framebuffer());
            GL30.glBlitFramebuffer(0, 0, fbW, fbH, 0, 0, fbW, fbH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

            int blueTex = ProceduralAssets.INSTANCE.ready() ? ProceduralAssets.INSTANCE.blueNoiseTexture() : this.targets.screenCopy.texture();
            float originX = (float)((sc.originGuiX() + poseTx) * scaleX);
            float originY = (float)(fbH - (sc.originGuiY() + poseTy) * scaleY);
            float panelCx = (float)((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX);
            float panelCy = (float)(fbH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY);
            float panelHw = (float)(spec.mainW() * 0.5F * scaleX);
            float panelHh = (float)(spec.mainH() * 0.5F * scaleY);

            ShaderInstance lawPost = TerminusShaders.tooltipLawPost;
            if (lawPost != null) {
               this.setupAlphaBlend();
               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
               GlStateManager._viewport(0, 0, fbW, fbH);
               lawPost.setSampler("Sampler0", this.targets.screenCopy.texture());
               lawPost.setSampler("Sampler1", blueTex);
               lawPost.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
               lawPost.safeGetUniform("LawMeta").set((float)sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
               lawPost.safeGetUniform("LawOrigin").set(originX, originY, sc.dirX(), sc.dirY());
               lawPost.safeGetUniform("PanelCenterPx").set(panelCx, panelCy, panelHw, panelHh);
               lawPost.safeGetUniform("PodCenterPx").set(panelCx, panelCy, Math.max(panelHw, panelHh), 0.0F);
               lawPost.safeGetUniform("ScreenMeta").set(spec.timeSec(), guiScale, masterAlpha, 0.0F);
               this.drawFullscreenTriangle(lawPost);
            }

            ShaderInstance overlay = TerminusShaders.tooltipOverlay;
            if (overlay != null) {
               RenderSystem.enableBlend();
               RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
               GlStateManager._viewport(0, 0, fbW, fbH);
               overlay.setSampler("Sampler0", blueTex);
               overlay.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
               overlay.safeGetUniform("LawMeta").set((float)sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
               overlay.safeGetUniform("LawOrigin").set(originX, originY, sc.dirX(), sc.dirY());
               overlay.safeGetUniform("ScreenMeta").set(spec.timeSec(), guiScale, masterAlpha, spec.interaction().pinFlash());
               this.drawFullscreenTriangle(overlay);
            }
         } catch (Throwable throwable) {
            this.degraded = true;
            Annihilationblade.LOGGER.error("[Terminus UI] Law post-processing degraded safely until F3+T reload.", throwable);
         } finally {
            guard.restore();
         }
      }
   }

   private void bindBlackHoleUniforms(
      ShaderInstance shader,
      GuiGraphics graphics,
      LayoutSpec spec,
      int fbW,
      int fbH,
      int hdrW,
      int hdrH,
      int screenCopyTex,
      int mhdTex,
      int blueTex,
      int milkyTex,
      float passMode,
      int maxSteps
   ) {
      Matrix4f guiPose = graphics.pose().last().pose();
      float poseTx = guiPose.m30();
      float poseTy = guiPose.m31();
      double scaleX = (double)hdrW / (double)spec.guiWidth();
      double scaleY = (double)hdrH / (double)spec.guiHeight();

      TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
      TerminusTooltipShowcaseController.ShowcaseState sc = inter.showcase();

      float panelCx = (float)((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX);
      float panelCy = (float)(hdrH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY);
      float panelHw = (float)(spec.mainW() * 0.5F * scaleX);
      float panelHh = (float)(spec.mainH() * 0.5F * scaleY);
      float panelDiag = Mth.sqrt(panelHw * panelHw + panelHh * panelHh);

      // 纯享观星/拖拽态下黑洞中心丝滑向屏幕正中靠拢，普通态居中微偏右上完全覆盖透明面板！
      float gazeLerp = 1.0F - Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F);
      float defaultBhCx = panelCx + panelHw * 0.09F;
      float defaultBhCy = panelCy + panelHh * 0.12F;
      float bhCx = Mth.lerp(gazeLerp, defaultBhCx, hdrW * 0.5F);
      float bhCy = Mth.lerp(gazeLerp, defaultBhCy, hdrH * 0.5F);

      // 视场基准缩放随面板对角线与屏幕高度自适应，确保 720p / 1080p / 2K / 4K 下黑洞均稳稳覆盖整张透明面板！
      float fovScale = Math.max(panelDiag * 1.04F, Math.min(hdrW, hdrH) * 0.42F);

      float bpMix = this.resolveEffectiveBlueprintMix(inter.blueprintMix());
      float lawOriginX = (float)((sc.originGuiX() + poseTx) * scaleX);
      float lawOriginY = (float)(hdrH - (sc.originGuiY() + poseTy) * scaleY);

      shader.setSampler("Sampler0", screenCopyTex);
      shader.setSampler("Sampler1", mhdTex);
      shader.setSampler("Sampler2", blueTex);
      shader.setSampler("Sampler3", milkyTex);

      shader.safeGetUniform("OutSize").set((float)hdrW, (float)hdrH);
      shader.safeGetUniform("BhCenterScale").set(bhCx, bhCy, fovScale, passMode);
      shader.safeGetUniform("PanelRect").set(panelCx, panelCy, panelHw, panelHh);
      shader.safeGetUniform("OrbitCam").set(inter.orbitYawRad(), inter.orbitPitchRad(), inter.camDist(), inter.rollRad());
      shader.safeGetUniform("StateMeta").set(spec.timeSec(), bpMix, inter.panelOpacity(), inter.ringAlphaScale());
      shader.safeGetUniform("QualityMeta").set((float)maxSteps, inter.visibilityAlpha(), inter.blueprintScanEdge(), inter.pinFlash());
      shader.safeGetUniform("LawMeta").set((float)sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
      shader.safeGetUniform("LawOrigin").set(lawOriginX, lawOriginY, sc.dirX(), sc.dirY());
   }

   private void runBloomAndAnamorphicFlare(ShaderInstance postShader, float threshold) {
      RenderSystem.disableBlend();

      // 1. 高阈值提取 -> 1/2 bloomHalfA
      this.drawPostStep(postShader, this.targets.bloomHalfA, this.targets.hdrScene, 0.0F, 0.0F, 0.0F, threshold);

      // 2. 1/2 精细可分离高斯
      this.drawPostStep(postShader, this.targets.bloomHalfB, this.targets.bloomHalfA, 1.0F, 1.0F, 0.0F, 1.6F);
      this.drawPostStep(postShader, this.targets.bloomHalfA, this.targets.bloomHalfB, 1.0F, 0.0F, 1.0F, 1.6F);

      // 3. 1/4 宽柔光学 Halation（双轮四遍可分离高斯）
      this.drawPostStep(postShader, this.targets.bloomQuarterB, this.targets.bloomHalfA, 1.0F, 1.0F, 0.0F, 2.4F);
      this.drawPostStep(postShader, this.targets.bloomQuarterA, this.targets.bloomQuarterB, 1.0F, 0.0F, 1.0F, 2.4F);
      this.drawPostStep(postShader, this.targets.bloomQuarterB, this.targets.bloomQuarterA, 1.0F, 1.0F, 0.0F, 3.6F);
      this.drawPostStep(postShader, this.targets.bloomQuarterA, this.targets.bloomQuarterB, 1.0F, 0.0F, 1.0F, 3.6F);

      // 4. 双遍水平变形电影星芒（Anamorphic Lens Flare）
      this.drawPostStep(postShader, this.targets.flareQuarterA, this.targets.bloomHalfA, 2.0F, 1.0F, 0.0F, 2.8F);
      this.drawPostStep(postShader, this.targets.flareQuarterB, this.targets.flareQuarterA, 2.0F, 1.0F, 0.0F, 5.2F);
   }

   private void drawPostStep(ShaderInstance postShader, FxTarget dst, FxTarget src, float mode, float dx, float dy, float strength) {
      GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.framebuffer());
      GlStateManager._viewport(0, 0, dst.width(), dst.height());
      postShader.setSampler("Sampler0", src.texture());
      postShader.setSampler("Sampler1", src.texture());
      postShader.setSampler("Sampler2", src.texture());
      postShader.setSampler("Sampler3", src.texture());
      postShader.safeGetUniform("OutSize").set((float)dst.width(), (float)dst.height());
      postShader.safeGetUniform("TexelSize").set(1.0F / Math.max(1, src.width()), 1.0F / Math.max(1, src.height()));
      postShader.safeGetUniform("PostMeta").set(mode, dx, dy, strength);
      postShader.safeGetUniform("CompMeta").set(0.0F, 0.0F, 0.0F, 1.0F);
      this.drawFullscreenTriangle(postShader);
   }

   private void drawPostComposite(
      ShaderInstance postShader,
      int outW,
      int outH,
      int blueTex,
      float bloomGain,
      float flareGain,
      float isFg,
      float exposure
   ) {
      postShader.setSampler("Sampler0", this.targets.hdrScene.texture());
      postShader.setSampler("Sampler1", this.targets.bloomQuarterA.texture());
      postShader.setSampler("Sampler2", this.targets.flareQuarterB.texture());
      postShader.setSampler("Sampler3", blueTex);
      postShader.safeGetUniform("OutSize").set((float)outW, (float)outH);
      postShader.safeGetUniform("TexelSize").set(1.0F / Math.max(1, outW), 1.0F / Math.max(1, outH));
      postShader.safeGetUniform("PostMeta").set(3.0F, 0.0F, 0.0F, 1.0F);
      postShader.safeGetUniform("CompMeta").set(bloomGain, flareGain, isFg, exposure);
      this.drawFullscreenTriangle(postShader);
   }

   public void release() {
      this.targets.destroyAll();
      if (this.fullscreenVbo != null && RenderSystem.isOnRenderThread()) {
         this.fullscreenVbo.close();
      }
      this.fullscreenVbo = null;
   }

   public String statusSummary() {
      return "TerminusBlackHole=" + (this.degraded ? "DEGRADED" : (this.canRender() ? "READY" : "OFF"))
         + " " + TerminusStickyTooltipController.INSTANCE.statusSummary()
         + " Law=" + TerminusTooltipShowcaseController.INSTANCE.statusTag()
         + " FBO=" + this.targets.summary();
   }

   private float resolveEffectiveBlueprintMix(float liveMix) {
      if (this.debugPreviewMode == DebugPreviewMode.BLUEPRINT) {
         return 1.0F;
      }
      if (this.debugPreviewMode == DebugPreviewMode.DEFAULT || this.debugPreviewMode == DebugPreviewMode.ORBIT || this.debugPreviewMode == DebugPreviewMode.CLOSEUP) {
         return 0.0F;
      }
      return Mth.clamp(liveMix, 0.0F, 1.0F);
   }

   private static float resolveHdrRenderScale() {
      ModConfig.StellarisQualityPreset preset = EngineConfigSnapshot.current().qualityPreset();
      return switch (preset) {
         case ULTIMATE -> 1.0F;
         case CINEMATIC -> 0.85F;
         default -> 0.65F;
      };
   }

   private static int resolveRaymarchSteps() {
      ModConfig.StellarisQualityPreset preset = EngineConfigSnapshot.current().qualityPreset();
      return switch (preset) {
         case ULTIMATE -> 124;
         case CINEMATIC -> 96;
         default -> 68;
      };
   }

   private void setupAlphaBlend() {
      GL11.glDisable(GL11.GL_SCISSOR_TEST);
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(
         GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
         GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
      );
   }

   private void ensureFullscreenVbo() {
      if (this.fullscreenVbo != null) {
         return;
      }
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION);
      bb.vertex(-1.0, -1.0, 0.0).endVertex();
      bb.vertex(3.0, -1.0, 0.0).endVertex();
      bb.vertex(-1.0, 3.0, 0.0).endVertex();
      this.fullscreenVbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      this.fullscreenVbo.bind();
      this.fullscreenVbo.upload(bb.end());
      VertexBuffer.unbind();
   }

   private void drawFullscreenTriangle(ShaderInstance shader) {
      if (this.fullscreenVbo == null) {
         return;
      }
      this.fullscreenVbo.bind();
      shader.apply();
      try {
         this.fullscreenVbo.draw();
      } finally {
         shader.clear();
         VertexBuffer.unbind();
      }
   }
}
