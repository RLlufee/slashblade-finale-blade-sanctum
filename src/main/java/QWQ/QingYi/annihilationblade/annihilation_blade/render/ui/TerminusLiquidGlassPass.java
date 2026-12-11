package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusRenderModule;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.capture.ProceduralAssets;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.gl.RenderFence;
import QWQ.QingYi.annihilationblade.render_engine.ui.LiquidGlassTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * 湮灭之刃掌中终焉档案终端六趟零自采样物理液态玻璃渲染管线（Step T1）。
 * <ol>
 *   <li><b>Pass -2</b>：全屏极渊剧场 + 16 槽悬浮旋转破碎空间镜片 + 蓝图坐标网（{@code ab_tooltip_theater}）；</li>
 *   <li><b>Pass -1</b>：背层巨型黑金逆向因果六芒阵与归墟日蚀刻度环（{@code ab_tooltip_seal}，随后被玻璃真实折射）；</li>
 *   <li><b>Pass 0 + 1</b>：零着色器硬件 {@code glBlitFramebuffer} 局部拷屏 + 1/2 双遍可分离高斯模糊 + 1/4 柔和反射；</li>
 *   <li><b>Pass 2</b>：256²/320² 实时三维破碎空间棱镜与追踪光标目光的金色纵瞳因果之眼（{@code ab_tooltip_prism}）；</li>
 *   <li><b>Pass 3</b>：超椭圆主面板 ∪ 八角空间棱镜观测舱双体 {@code sminCubic} 物理液态玻璃合成（{@code ab_liquid_glass}）；</li>
 *   <li><b>Pass 4 & 5</b>（在文本绘制完成后调用 {@link #renderPostLawAndOverlay}）：全屏 1 SA + 6 SE 空间扭曲/错位/蓝图删档后处理与顶层高光叠加。</li>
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
      ART,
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
      boolean dualBodyPod,
      float podCenterX,
      float podCenterY,
      float podOuterRadius,
      float podInnerRadius,
      float sminBridgeGuiPx,
      float mouseGuiX,
      float mouseGuiY,
      int guiWidth,
      int guiHeight,
      float timeSec,
      TerminusStickyTooltipController.FrameInteraction interaction
   ) {
   }

   private final LiquidGlassTarget targets = new LiquidGlassTarget();
   private final float[] shapeRectBuf = new float[8 * 4];
   private final float[] shapeMetaBuf = new float[8 * 4];
   private final float[] rippleLocalBuf = new float[TerminusStickyTooltipController.MAX_RIPPLES * 4];
   private final float[] shardABuf = new float[TerminusStickyTooltipController.MAX_SHARDS * 4];
   private final float[] shardBBuf = new float[TerminusStickyTooltipController.MAX_SHARDS * 4];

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
      return TerminusShaders.tooltipGlassReady();
   }

   /** 绘制 Pass -2 ~ Pass 3（极渊剧场 → 背层六芒阵 → 局部模糊 → 实时棱镜舱 → 物理液态玻璃本体）。 */
   public boolean renderGlassBackdrop(GuiGraphics graphics, LayoutSpec spec) {
      if (!this.canRender()) {
         return false;
      }
      ShaderInstance blurShader = EngineShaders.liquidGlassBlur;
      ShaderInstance glassShader = TerminusShaders.liquidGlass;
      if (blurShader == null || glassShader == null) {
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

      Matrix4f guiPose = graphics.pose().last().pose();
      float poseTx = guiPose.m30();
      float poseTy = guiPose.m31();
      double scaleX = (double)fbW / (double)spec.guiWidth();
      double scaleY = (double)fbH / (double)spec.guiHeight();
      float guiScale = (float)Math.max(1.0, 0.5 * (scaleX + scaleY));

      float minGuiX = spec.mainX() + poseTx;
      float minGuiY = spec.mainY() + poseTy;
      float maxGuiX = spec.mainX() + spec.mainW() + poseTx;
      float maxGuiY = spec.mainY() + spec.mainH() + poseTy;
      if (spec.dualBodyPod() && spec.podOuterRadius() > 1.0F) {
         float pcx = spec.podCenterX() + poseTx;
         float pcy = spec.podCenterY() + poseTy;
         minGuiX = Math.min(minGuiX, pcx - spec.podOuterRadius());
         minGuiY = Math.min(minGuiY, pcy - spec.podOuterRadius());
         maxGuiX = Math.max(maxGuiX, pcx + spec.podOuterRadius());
         maxGuiY = Math.max(maxGuiY, pcy + spec.podOuterRadius());
      }

      float padGui = 32.0F;
      int capX0 = Mth.clamp((int)Math.floor((minGuiX - padGui) * scaleX), 0, fbW - 2);
      int capX1 = Mth.clamp((int)Math.ceil((maxGuiX + padGui) * scaleX), capX0 + 2, fbW);
      int capYTopPx = Mth.clamp((int)Math.floor((minGuiY - padGui) * scaleY), 0, fbH - 2);
      int capYBotPx = Mth.clamp((int)Math.ceil((maxGuiY + padGui + 6.0F) * scaleY), capYTopPx + 2, fbH);
      int capY0 = fbH - capYBotPx;
      int capY1 = fbH - capYTopPx;
      int capW = capX1 - capX0;
      int capH = capY1 - capY0;
      if (capW < 8 || capH < 8) {
         return false;
      }

      float bpMix = this.resolveEffectiveBlueprintMix(inter.blueprintMix());
      float bpScan = inter.blueprintScanEdge();
      float artBlend = this.debugPreviewMode == DebugPreviewMode.ART ? 1.0F : inter.artPodBlend();
      TerminusTooltipShowcaseController.ShowcaseState sc = inter.showcase();

      try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusLiquidGlass")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            this.ensureFullscreenVbo();
            ProceduralAssets.INSTANCE.ensureUploaded();

            int savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            ProceduralAssets assets = ProceduralAssets.INSTANCE;
            int blueTex = assets.ready() ? assets.blueNoiseTexture() : 0;
            int bbTex = assets.ready() ? assets.blackbodyLutTexture() : blueTex;
            int artTex = TerminusTooltipArtTextures.INSTANCE.ensureArtTexture();

            float mainCxPx = (float)((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX);
            float mainCyPx = (float)(fbH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY);
            float mainHwPx = (float)(spec.mainW() * 0.5F * scaleX);
            float mainHhPx = (float)(spec.mainH() * 0.5F * scaleY);
            float podCxPx = (float)((spec.podCenterX() + poseTx) * scaleX);
            float podCyPx = (float)(fbH - (spec.podCenterY() + poseTy) * scaleY);
            float podOuterPx = spec.podOuterRadius() * guiScale;
            float podInnerPx = spec.podInnerRadius() * guiScale;
            float cursorScreenX = (float)(spec.mouseGuiX() * scaleX);
            float cursorScreenY = (float)(fbH - spec.mouseGuiY() * scaleY);
            float lawOriginScreenX = (float)((sc.originGuiX() + poseTx) * scaleX);
            float lawOriginScreenY = (float)(fbH - (sc.originGuiY() + poseTy) * scaleY);

            // ─────────── Pass -2：全屏极渊剧场 + 16 槽悬浮破碎空间镜片 + 蓝图坐标网 ───────────
            ShaderInstance theaterShader = TerminusShaders.tooltipTheater;
            float theaterA = Mth.clamp(inter.theaterAlpha(), 0.0F, 1.0F) * masterAlpha;
            if (theaterA > 0.004F && theaterShader != null) {
               int shardCount = this.packShards(inter.shardGuiPacked(), inter.shardCount(), scaleX, scaleY, fbH, guiScale);
               this.setupAlphaBlend();
               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
               GlStateManager._viewport(0, 0, fbW, fbH);
               if (blueTex != 0) {
                  theaterShader.setSampler("Sampler0", blueTex);
               }
               theaterShader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
               theaterShader.safeGetUniform("TheaterMeta").set(theaterA, spec.timeSec(), guiScale, (float)shardCount);
               theaterShader.safeGetUniform("PodCenterPx").set(podCxPx, podCyPx, Math.max(8.0F, podOuterPx), inter.pinFlash());
               theaterShader.safeGetUniform("PanelBoxPx").set(mainCxPx, mainCyPx, mainHwPx, mainHhPx);
               theaterShader.safeGetUniform("BlueprintMeta").set(bpMix, bpScan, cursorScreenX, cursorScreenY);
               theaterShader.safeGetUniform("LawMeta").set((float)sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
               theaterShader.safeGetUniform("LawOrigin").set(lawOriginScreenX, lawOriginScreenY, sc.dirX(), sc.dirY());
               final int uploadShards = shardCount;
               this.drawFullscreenTriangle(theaterShader, progId -> {
                  if (uploadShards > 0) {
                     uploadVec4Array(progId, "ShardA", this.shardABuf);
                     uploadVec4Array(progId, "ShardB", this.shardBBuf);
                  }
               });
            }

            // ─────────── Pass -1：背层巨型黑金逆向因果六芒阵（随后被液态玻璃真实物理折射） ───────────
            ShaderInstance sealShader = TerminusShaders.tooltipSeal;
            float sealExpand = Math.max(inter.sealExpand(), 0.45F);
            if (sealShader != null) {
               float sealRadiusPx = Mth.sqrt(mainHwPx * mainHwPx + mainHhPx * mainHhPx) * 1.24F;
               this.setupAlphaBlend();
               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
               GlStateManager._viewport(0, 0, fbW, fbH);
               if (blueTex != 0) {
                  sealShader.setSampler("Sampler0", blueTex);
               }
               sealShader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
               sealShader.safeGetUniform("SealCenterPx").set(mainCxPx, mainCyPx, sealRadiusPx, sealExpand);
               sealShader.safeGetUniform("SealAnim").set(spec.timeSec(), inter.sealSpinRad(), guiScale, masterAlpha * (inter.pinned() ? 0.88F : 0.46F));
               sealShader.safeGetUniform("PodAvoidPx").set(podCxPx, podCyPx, Math.max(8.0F, podOuterPx), spec.dualBodyPod() ? 1.0F : 0.0F);
               sealShader.safeGetUniform("BlueprintMeta").set(bpMix, bpScan, inter.pinFlash(), 0.0F);
               this.drawFullscreenTriangle(sealShader, null);
            }

            // ─────────── Pass 0 & 1：硬件局部拷屏 + 1/2 双遍可分离高斯模糊 + 1/4 柔和反射 ───────────
            this.targets.ensureCaptureTargets(capW, capH);
            int podTexSize = EngineConfigSnapshot.current().qualityPreset() == ModConfig.StellarisQualityPreset.ULTIMATE ? 320 : 256;
            boolean needPrism = spec.dualBodyPod() && TerminusShaders.tooltipPrismReady() && artBlend < 0.995F;
            if (needPrism) {
               this.targets.ensureBlackHolePod(podTexSize);
            }

            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();

            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.backdropSharp.framebuffer());
            GL30.glBlitFramebuffer(capX0, capY0, capX1, capY1, 0, 0, capW, capH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

            int bucketW = this.targets.bucketWidth();
            int bucketH = this.targets.bucketHeight();
            int halfCapW = Math.max(1, (capW + 1) / 2);
            int halfCapH = Math.max(1, (capH + 1) / 2);
            int blurW = this.targets.blurWidth();
            int blurH = this.targets.blurHeight();
            int qCapW = Math.max(1, (halfCapW + 1) / 2);
            int qCapH = Math.max(1, (halfCapH + 1) / 2);
            int reflW = this.targets.reflectWidth();
            int reflH = this.targets.reflectHeight();

            float sharpMinU = 0.5F / bucketW;
            float sharpMinV = 0.5F / bucketH;
            float sharpMaxU = Math.max(sharpMinU, (capW - 0.5F) / bucketW);
            float sharpMaxV = Math.max(sharpMinV, (capH - 0.5F) / bucketH);
            float blurMinU = 0.5F / blurW;
            float blurMinV = 0.5F / blurH;
            float blurMaxU = Math.max(blurMinU, (halfCapW - 0.5F) / blurW);
            float blurMaxV = Math.max(blurMinV, (halfCapH - 0.5F) / blurH);
            float reflMinU = 0.5F / reflW;
            float reflMinV = 0.5F / reflH;
            float reflMaxU = Math.max(reflMinU, (qCapW - 0.5F) / reflW);
            float reflMaxV = Math.max(reflMinV, (qCapH - 0.5F) / reflH);
            float blurSpread = Mth.clamp(0.75F + 0.35F * guiScale, 0.90F, 2.20F);

            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.blurPing.framebuffer());
            GlStateManager._viewport(0, 0, halfCapW, halfCapH);
            blurShader.setSampler("Sampler0", this.targets.backdropSharp.texture());
            blurShader.safeGetUniform("BlurDir").set(2.0F / bucketW, 0.0F, 0.0F, blurSpread);
            blurShader.safeGetUniform("UvBounds").set(sharpMinU, sharpMinV, sharpMaxU, sharpMaxV);
            this.drawFullscreenTriangle(blurShader, null);

            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.blurPong.framebuffer());
            GlStateManager._viewport(0, 0, halfCapW, halfCapH);
            blurShader.setSampler("Sampler0", this.targets.blurPing.texture());
            blurShader.safeGetUniform("BlurDir").set(0.0F, 1.0F / blurH, 0.0F, blurSpread);
            blurShader.safeGetUniform("UvBounds").set(blurMinU, blurMinV, blurMaxU, blurMaxV);
            this.drawFullscreenTriangle(blurShader, null);

            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.reflectQuarter.framebuffer());
            GlStateManager._viewport(0, 0, qCapW, qCapH);
            blurShader.setSampler("Sampler0", this.targets.blurPong.texture());
            blurShader.safeGetUniform("BlurDir").set(1.0F / blurW, 1.0F / blurH, 1.0F, 1.25F);
            blurShader.safeGetUniform("UvBounds").set(blurMinU, blurMinV, blurMaxU, blurMaxV);
            this.drawFullscreenTriangle(blurShader, null);

            // ─────────── Pass 2：256²/320² 独立实时三维破碎空间棱镜 × 终焉因果之眼 ───────────
            int safeFallbackTex = blueTex != 0 ? blueTex : this.targets.backdropSharp.texture();
            float podLocalX = podCxPx - capX0;
            float podLocalY = podCyPx - capY0;
            float mouseLocalX = cursorScreenX - capX0;
            float mouseLocalY = cursorScreenY - capY0;

            if (needPrism) {
               ShaderInstance prismShader = TerminusShaders.tooltipPrism;
               int pSz = this.targets.podSize();
               float tiltX = Mth.clamp((mouseLocalX - podLocalX) / Math.max(220.0F * guiScale, 110.0F), -1.0F, 1.0F);
               float tiltY = Mth.clamp((mouseLocalY - podLocalY) / Math.max(180.0F * guiScale, 90.0F), -1.0F, 1.0F);
               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.blackHolePod.framebuffer());
               GlStateManager._viewport(0, 0, pSz, pSz);
               prismShader.setSampler("Sampler0", safeFallbackTex);
               prismShader.setSampler("Sampler1", bbTex != 0 ? bbTex : safeFallbackTex);
               prismShader.safeGetUniform("OutSize").set((float)pSz, (float)pSz);
               prismShader.safeGetUniform("PrismMeta").set(
                  spec.timeSec(), inter.podZoom(), inter.prismPulse(), TerminusRenderModule.INSTANCE.activeBladePhase()
               );
               prismShader.safeGetUniform("LookTilt").set(tiltX, tiltY, tiltX * 0.85F, tiltY * 0.85F);
               prismShader.safeGetUniform("LawMeta").set((float)sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
               prismShader.safeGetUniform("BlueprintMeta").set(bpMix, bpScan, 0.0F, 0.0F);
               final int noise3dTex = assets.ready() ? assets.noise3dTexture() : 0;
               this.drawFullscreenTriangle(prismShader, progId -> {
                  if (noise3dTex > 0) {
                     EnginePipeline.bindNoise3D(progId, noise3dTex);
                  }
               });
               GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
            }

            // ─────────── Pass 3：双体 smin 物理液态玻璃六层合成 ───────────
            this.setupAlphaBlend();
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._viewport(capX0, capY0, capW, capH);

            int shapeCount = 1;
            this.shapeRectBuf[0] = mainCxPx - capX0;
            this.shapeRectBuf[1] = mainCyPx - capY0;
            this.shapeRectBuf[2] = mainHwPx;
            this.shapeRectBuf[3] = mainHhPx;
            this.shapeMetaBuf[0] = 11.0F * guiScale;
            this.shapeMetaBuf[1] = 0.0F; // 超椭圆主面板
            this.shapeMetaBuf[2] = 0.0F;
            this.shapeMetaBuf[3] = 0.0F;

            if (spec.dualBodyPod() && podOuterPx > 4.0F) {
               shapeCount = 2;
               this.shapeRectBuf[4] = podLocalX;
               this.shapeRectBuf[5] = podLocalY;
               this.shapeRectBuf[6] = podOuterPx;
               this.shapeRectBuf[7] = podOuterPx;
               this.shapeMetaBuf[4] = 8.5F * guiScale;
               this.shapeMetaBuf[5] = 1.0F; // 八角破碎空间棱镜轮廓
               this.shapeMetaBuf[6] = 1.0F;
               this.shapeMetaBuf[7] = spec.sminBridgeGuiPx() * guiScale;
            }

            int rippleCount = this.packRipples(inter.rippleGuiXyAgeAmp(), inter.rippleCount(), scaleX, scaleY, fbH, capX0, capY0);

            glassShader.setSampler("Sampler0", this.targets.backdropSharp.texture());
            glassShader.setSampler("Sampler1", this.targets.blurPong.texture());
            glassShader.setSampler("Sampler2", this.targets.reflectQuarter.texture());
            glassShader.setSampler("Sampler3", this.targets.blackHolePod.ready() ? this.targets.blackHolePod.texture() : safeFallbackTex);
            glassShader.setSampler("Sampler4", safeFallbackTex);
            glassShader.setSampler("Sampler5", artTex > 0 ? artTex : safeFallbackTex);

            glassShader.safeGetUniform("OutSize").set((float)capW, (float)capH);
            glassShader.safeGetUniform("LayoutMeta").set((float)shapeCount, guiScale, 18.0F * guiScale, 0.84F);
            glassShader.safeGetUniform("PodViewport").set(podLocalX, podLocalY, Math.max(4.0F, podInnerPx), spec.dualBodyPod() ? 1.0F : 0.0F);
            glassShader.safeGetUniform("CursorMeta").set(mouseLocalX, mouseLocalY, spec.timeSec(), TerminusRenderModule.INSTANCE.activeBladePhase());
            glassShader.safeGetUniform("OpticalStyle").set(22.0F * guiScale, 0.16F, 0.72F, 0.60F);
            glassShader.safeGetUniform("UvSharpLimit").set(sharpMinU, sharpMinV, sharpMaxU, sharpMaxV);
            glassShader.safeGetUniform("UvBlurLimit").set(blurMinU, blurMinV, blurMaxU, blurMaxV);
            glassShader.safeGetUniform("UvReflLimit").set(reflMinU, reflMinV, reflMaxU, reflMaxV);
            glassShader.safeGetUniform("SealMeta").set(inter.sealSpinRad(), 1.0F, inter.podZoom(), artTex > 0 ? artBlend : 0.0F);
            glassShader.safeGetUniform("PinMeta").set(inter.pinProgress(), inter.pinned() ? 1.0F : 0.0F, inter.pinFlash(), (float)rippleCount);
            glassShader.safeGetUniform("BlueprintMeta").set(bpMix, bpScan, TerminusTooltipArtTextures.INSTANCE.artAspect(), 1.25F);
            glassShader.safeGetUniform("MasterAlpha").set(masterAlpha);
            glassShader.safeGetUniform("LawMeta").set((float)sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
            glassShader.safeGetUniform("LawOrigin").set(lawOriginScreenX - capX0, lawOriginScreenY - capY0, sc.dirX(), sc.dirY());

            final int uploadRipples = rippleCount;
            this.drawFullscreenTriangle(glassShader, progId -> {
               uploadVec4Array(progId, "ShapeRect", this.shapeRectBuf);
               uploadVec4Array(progId, "ShapeMeta", this.shapeMetaBuf);
               if (uploadRipples > 0) {
                  uploadVec4Array(progId, "RippleWave", this.rippleLocalBuf);
               }
            });
            return true;
         } catch (Throwable throwable) {
            this.degraded = true;
            Annihilationblade.LOGGER.error("[Terminus UI] Liquid glass pass degraded safely until F3+T reload.", throwable);
            return false;
         } finally {
            guard.restore();
         }
      }
   }

   /** 绘制 Pass 4 & 5：全屏 1 SA + 6 SE 空间扭曲/错位/蓝图删档后处理 + 顶层光学叠加（在全部文字画完后调用）。 */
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
            this.targets.ensureScreenSliceTarget(fbW, fbH);

            // 硬件拷屏至 screenSliceCopy（严格零活动 FBO 自采样）
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.screenSliceCopy.framebuffer());
            GL30.glBlitFramebuffer(0, 0, fbW, fbH, 0, 0, fbW, fbH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

            int blueTex = ProceduralAssets.INSTANCE.ready() ? ProceduralAssets.INSTANCE.blueNoiseTexture() : this.targets.screenSliceCopy.texture();
            float originX = (float)((sc.originGuiX() + poseTx) * scaleX);
            float originY = (float)(fbH - (sc.originGuiY() + poseTy) * scaleY);
            float panelCx = (float)((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX);
            float panelCy = (float)(fbH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY);
            float panelHw = (float)(spec.mainW() * 0.5F * scaleX);
            float panelHh = (float)(spec.mainH() * 0.5F * scaleY);
            float podCx = (float)((spec.podCenterX() + poseTx) * scaleX);
            float podCy = (float)(fbH - (spec.podCenterY() + poseTy) * scaleY);
            float podR = spec.podOuterRadius() * guiScale;

            // Pass 4：全屏空间扭曲 / 错位切片 / 蓝图删档
            ShaderInstance lawPost = TerminusShaders.tooltipLawPost;
            if (lawPost != null) {
               this.setupAlphaBlend();
               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
               GlStateManager._viewport(0, 0, fbW, fbH);
               lawPost.setSampler("Sampler0", this.targets.screenSliceCopy.texture());
               lawPost.setSampler("Sampler1", blueTex);
               lawPost.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
               lawPost.safeGetUniform("LawMeta").set((float)sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
               lawPost.safeGetUniform("LawOrigin").set(originX, originY, sc.dirX(), sc.dirY());
               lawPost.safeGetUniform("PanelCenterPx").set(panelCx, panelCy, panelHw, panelHh);
               lawPost.safeGetUniform("PodCenterPx").set(podCx, podCy, Math.max(8.0F, podR), spec.dualBodyPod() ? 1.0F : 0.0F);
               lawPost.safeGetUniform("ScreenMeta").set(spec.timeSec(), guiScale, masterAlpha, 0.0F);
               this.drawFullscreenTriangle(lawPost, null);
            }

            // Pass 5：顶层加法星芒 / CRT 归零白核 / 合缝高光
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
               this.drawFullscreenTriangle(overlay, null);
            }
         } catch (Throwable throwable) {
            this.degraded = true;
            Annihilationblade.LOGGER.error("[Terminus UI] Law post-processing degraded safely until F3+T reload.", throwable);
         } finally {
            guard.restore();
         }
      }
   }

   public void release() {
      this.targets.destroyAll();
      if (this.fullscreenVbo != null && RenderSystem.isOnRenderThread()) {
         this.fullscreenVbo.close();
      }
      this.fullscreenVbo = null;
   }

   public String statusSummary() {
      return "TerminusGlass=" + (this.degraded ? "DEGRADED" : (this.canRender() ? "READY" : "OFF"))
         + " " + TerminusTooltipArtTextures.INSTANCE.statusSummary()
         + " " + TerminusStickyTooltipController.INSTANCE.statusSummary()
         + " Law=" + TerminusTooltipShowcaseController.INSTANCE.statusTag()
         + " FBO=" + this.targets.bucketSummary();
   }

   private float resolveEffectiveBlueprintMix(float liveMix) {
      if (this.debugPreviewMode == DebugPreviewMode.BLUEPRINT) {
         return 1.0F;
      }
      if (this.debugPreviewMode == DebugPreviewMode.DEFAULT) {
         return 0.0F;
      }
      return Mth.clamp(liveMix, 0.0F, 1.0F);
   }

   private int packRipples(float[] src, int count, double scaleX, double scaleY, int fbH, int capX0, int capY0) {
      int out = 0;
      for (int i = 0; i < count && out < TerminusStickyTooltipController.MAX_RIPPLES; i++) {
         int b = i * 4;
         float amp = src[b + 3];
         if (amp <= 0.002F) {
            continue;
         }
         int d = out * 4;
         this.rippleLocalBuf[d] = (float)(src[b] * scaleX) - capX0;
         this.rippleLocalBuf[d + 1] = (float)(fbH - src[b + 1] * scaleY) - capY0;
         this.rippleLocalBuf[d + 2] = src[b + 2];
         this.rippleLocalBuf[d + 3] = amp;
         out++;
      }
      return out;
   }

   private int packShards(float[] src, int count, double scaleX, double scaleY, int fbH, float guiScale) {
      int out = 0;
      for (int i = 0; i < count && out < TerminusStickyTooltipController.MAX_SHARDS; i++) {
         int s = i * TerminusStickyTooltipController.SHARD_STRIDE;
         int d = out * 4;
         this.shardABuf[d] = (float)(src[s] * scaleX);
         this.shardABuf[d + 1] = (float)(fbH - src[s + 1] * scaleY);
         this.shardABuf[d + 2] = src[s + 2];
         this.shardABuf[d + 3] = src[s + 3] * guiScale;
         this.shardBBuf[d] = src[s + 4];
         this.shardBBuf[d + 1] = -src[s + 5];
         this.shardBBuf[d + 2] = src[s + 6];
         this.shardBBuf[d + 3] = src[s + 7];
         out++;
      }
      return out;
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

   private void drawFullscreenTriangle(ShaderInstance shader, @Nullable IntConsumer extraBinder) {
      if (this.fullscreenVbo == null) {
         return;
      }
      this.fullscreenVbo.bind();
      shader.apply();
      try {
         if (extraBinder != null) {
            extraBinder.accept(shader.getId());
         }
         this.fullscreenVbo.draw();
      } finally {
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private static void uploadVec4Array(int programId, String name, float[] data) {
      int loc = GL20.glGetUniformLocation(programId, name + "[0]");
      if (loc < 0) {
         loc = GL20.glGetUniformLocation(programId, name);
      }
      if (loc >= 0) {
         GL20.glUniform4fv(loc, data);
      }
   }
}
