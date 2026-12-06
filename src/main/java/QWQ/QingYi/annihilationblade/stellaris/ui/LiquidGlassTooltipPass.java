package QWQ.QingYi.annihilationblade.stellaris.ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisProceduralAssets;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisRenderFence;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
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
 * 掌中观测终端物理液态玻璃四趟零自采样渲染管线（Step 8.3 融合升级版）。
 * <ol>
 *   <li><b>Pass 0（局部硬件拷贝）</b>：{@code graphics.flush()} 后通过 {@code glBlitFramebuffer} 拷贝 Tooltip 外接区域
 *       （含前置绘制的背层透明 72 刻度浑天仪）至 64px 分桶 {@code backdropSharp}；</li>
 *   <li><b>Pass 1a/1b/1c（双遍可分离模糊 + 1/4 反射柔化）</b>：1/2 分辨率 H+V 13-tap 高斯核 + 1/4 菲涅尔反射图；</li>
 *   <li><b>Pass 2（实时 32 步 Binet 微缩黑洞）</b>：独立 {@code 256²/320²} 离屏目标实时运行卡冈图雅黑洞与鼠标微视差倾角
 *       （纯手绘原画模式自动跳过本趟实现 0 光追开销）；</li>
 *   <li><b>Pass 3（物理液态玻璃六层合成）</b>：经 {@code GL20.glUniform4fv} 上传 {@code ShapeRect[16]}、{@code ShapeMeta[16]} 与
 *       12 槽解析液态水波 {@code RippleWave[12]}，融合旋转六芒星 Mipmap 夹层（{@code Sampler5}）、双模黑洞观测舱（{@code Sampler3 ↔ Sampler6}）、
 *       观测舱外环顺时针蓄力光弧与满环锁止脉冲。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class LiquidGlassTooltipPass {
   public static final LiquidGlassTooltipPass INSTANCE = new LiquidGlassTooltipPass();
   public static final int MAX_SHAPES = 16;
   public static final int MAX_RIPPLES = StellarisStickyTooltipController.MAX_RIPPLES;
   public static final int MAX_METEORS = StellarisStickyTooltipController.MAX_METEORS;
   public static final int MAX_GAMMA_CANNONS = StellarisTooltipShowcaseController.MAX_GAMMA_CANNONS;

   /** 调试预览覆盖模式（供 /stellaris debug test tooltip 使用）。 */
   public enum DebugPreviewMode {
      OFF,
      DUAL,
      COMPACT,
      PINNED,
      PURE,
      ART,
      CLASSIC,
      LAW_CURVATURE,
      LAW_STRING,
      LAW_ENTROPY,
      LAW_GAMMA,
      LAW_VACUUM;

      public boolean isPinnedPreview() {
         return this == PINNED || this == ART || this.debugLawType() != StellarisTooltipShowcaseController.LawType.NONE;
      }

      public StellarisTooltipShowcaseController.LawType debugLawType() {
         return switch (this) {
            case LAW_CURVATURE -> StellarisTooltipShowcaseController.LawType.CURVATURE_RUPTURE;
            case LAW_STRING -> StellarisTooltipShowcaseController.LawType.COSMIC_STRING_CUT;
            case LAW_ENTROPY -> StellarisTooltipShowcaseController.LawType.ENTROPY_DISSOLUTION;
            case LAW_GAMMA -> StellarisTooltipShowcaseController.LawType.GAMMA_THUNDERBURST;
            case LAW_VACUUM -> StellarisTooltipShowcaseController.LawType.VACUUM_DECAY_COLLAPSE;
            default -> StellarisTooltipShowcaseController.LawType.NONE;
         };
      }
   }

   /** 单个观测终端帧的完整几何布局与交互状态描述（GUI 逻辑坐标，原点左上 Y-down）。 */
   public record LayoutSpec(
      float mainX,
      float mainY,
      float mainW,
      float mainH,
      boolean dualBodyPod,
      boolean podSlotEnabled,
      boolean liveBlackHoleAllowed,
      boolean starMapInterlayer,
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
      float pinProgress,
      boolean pinned,
      float pinFlash,
      float armillaryExpand,
      float theaterAlpha,
      float podCaptureFlash,
      float artPodBlend,
      float podTiltMultiplier,
      float podZoom,
      float starRotRad,
      float armSpinOffsetRad,
      float bhClockSec,
      float masterAlpha,
      StellarisTooltipShowcaseController.ShowcaseState showcase,
      @Nullable float[] rippleGuiXyAgeAmp,
      int rippleCount,
      @Nullable float[] meteorGuiPacked,
      int meteorCount
   ) {
   }

   private final StellarisLiquidGlassTarget targets = new StellarisLiquidGlassTarget();
   private final float[] shapeRectBuf = new float[MAX_SHAPES * 4];
   private final float[] shapeMetaBuf = new float[MAX_SHAPES * 4];
   private final float[] rippleLocalBuf = new float[MAX_RIPPLES * 4];
   private final float[] meteorABuf = new float[MAX_METEORS * 4];
   private final float[] meteorBBuf = new float[MAX_METEORS * 4];
   private final float[] gammaCannonABuf = new float[MAX_GAMMA_CANNONS * 4];
   private final float[] gammaCannonBBuf = new float[MAX_GAMMA_CANNONS * 4];
   private final float[] gammaCannonCBuf = new float[MAX_GAMMA_CANNONS * 4];

   private VertexBuffer fullscreenVbo;
   private boolean degraded;
   private int frameCounter;
   private DebugPreviewMode debugPreviewMode = DebugPreviewMode.OFF;

   private LiquidGlassTooltipPass() {
   }

   public DebugPreviewMode debugPreviewMode() {
      return this.debugPreviewMode;
   }

   public void setDebugPreviewMode(DebugPreviewMode mode) {
      this.debugPreviewMode = mode == null ? DebugPreviewMode.OFF : mode;
   }

   public boolean isDegraded() {
      return this.degraded;
   }

   public void clearDegraded() {
      this.degraded = false;
   }

   public String statusSummary() {
      String sh = StellarisShaders.liquidGlassReady() ? "OK" : "MISSING";
      String bh = StellarisShaders.tooltipBlackHoleReady() ? "OK" : "MISSING";
      String lp = StellarisShaders.tooltipLawPostReady() ? "5/5" : "PARTIAL";
      String state = this.degraded ? "DEGRADED" : "READY";
      return String.format(
         "Glass=%s(%s/%s/P4:%s) %s %s Law=%s FBO=%s %s",
         state,
         sh,
         bh,
         lp,
         StellarisTooltipArtTextures.INSTANCE.statusSummary(),
         StellarisStickyTooltipController.INSTANCE.statusSummary(),
         StellarisTooltipShowcaseController.INSTANCE.statusTag(),
         this.targets.bucketSummary(),
         StellarisTooltipCompat.statusSummary()
      );
   }

   /** 判断当前配置、画质档、视觉风格与着色器状态是否允许运行物理液态玻璃管线。 */
   public boolean canRender() {
      if (this.degraded || this.debugPreviewMode == DebugPreviewMode.CLASSIC) {
         return false;
      }
      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      if (!cfg.rendererEnabled() || !cfg.tooltipLiquidGlassEnabled()) {
         return false;
      }
      if (cfg.qualityPreset() == ModConfig.StellarisQualityPreset.FALLBACK) {
         return false;
      }
      if (this.debugPreviewMode == DebugPreviewMode.OFF && !cfg.usesLiquidGlassTooltip()) {
         return false;
      }
      return StellarisShaders.liquidGlassReady();
   }

   /**
    * 执行完整 4-Pass 物理液态玻璃、旋转六芒星夹层、双模微缩黑洞与解析水波合成绘制。
    *
    * @return {@code true} 表示成功写入当前目标；{@code false} 表示回退至经典星盘底板。
    */
   public boolean render(GuiGraphics graphics, LayoutSpec spec) {
      if (!this.canRender()) {
         return false;
      }
      ShaderInstance blurShader = StellarisShaders.liquidGlassBlur;
      ShaderInstance glassShader = StellarisShaders.liquidGlass;
      ShaderInstance bhShader = StellarisShaders.tooltipBlackHole;
      if (blurShader == null || glassShader == null) {
         return false;
      }

      float masterAlpha = Mth.clamp(spec.masterAlpha(), 0.0F, 1.0F);
      if (masterAlpha <= 0.002F) {
         return true;
      }

      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
         return false;
      }

      // 1. 冲刷前置全部 GUI 批处理（包含前置绘制的背层镂空透明浑天仪！），确保主 FBO 完整
      graphics.flush();

      Matrix4f guiPose = graphics.pose().last().pose();
      float poseTx = guiPose.m30();
      float poseTy = guiPose.m31();

      double scaleX = (double)fbW / (double)spec.guiWidth();
      double scaleY = (double)fbH / (double)spec.guiHeight();
      float guiScale = (float)Math.max(1.0, 0.5 * (scaleX + scaleY));

      // 2. 计算覆盖主面板 ∪ 黑洞观测舱 ∪ 软投影/折射安全裕量（32 GUI px）的物理像素局部捕获包围盒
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

      // 确保高质量 Mipmap 手绘艺术纹理已非阻塞就绪
      StellarisTooltipArtTextures artTextures = StellarisTooltipArtTextures.INSTANCE;
      artTextures.ensureUploadedNonBlocking();

      boolean hasArtBh = artTextures.blackHoleArtReady();
      boolean canLiveBh = spec.liveBlackHoleAllowed() && bhShader != null;
      float effectiveArtBlend = canLiveBh
         ? (hasArtBh ? Mth.clamp(spec.artPodBlend(), 0.0F, 1.0F) : 0.0F)
         : (hasArtBh ? 1.0F : 0.0F);
      boolean wantPodAperture = spec.podSlotEnabled()
         && spec.podInnerRadius() > 4.0F
         && (canLiveBh || hasArtBh);
      boolean needLiveBlackHolePass = wantPodAperture && canLiveBh && effectiveArtBlend < 0.995F;

      this.frameCounter++;
      try (StellarisRenderFence ignoredFence = StellarisRenderFence.enterWithProjection("LiquidGlassTooltip")) {
         StellarisGlGuard guard = StellarisGlGuard.capture();
         try {
            FxPipeline.syncBlendCache();
            this.ensureFullscreenVbo();
            StellarisProceduralAssets.INSTANCE.ensureUploaded();

            int savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            StellarisProceduralAssets assets = StellarisProceduralAssets.INSTANCE;
            int blueTexFallback = assets.ready() ? assets.blueNoiseTexture() : 0;

            float mainCxPx = (float)((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX);
            float mainCyPx = (float)(fbH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY);
            float mainHwPx = (float)(spec.mainW() * 0.5F * scaleX);
            float mainHhPx = (float)(spec.mainH() * 0.5F * scaleY);
            float podCxPx = (float)((spec.podCenterX() + poseTx) * scaleX);
            float podCyPx = (float)(fbH - (spec.podCenterY() + poseTy) * scaleY);
            float podOuterPx = spec.podOuterRadius() * guiScale;
            StellarisTooltipShowcaseController.ShowcaseState sc =
               spec.showcase() != null ? spec.showcase() : StellarisTooltipShowcaseController.ShowcaseState.IDLE;
            float lawOriginScreenX = (float)((sc.originGuiX() + poseTx) * scaleX);
            float lawOriginScreenY = (float)(fbH - (sc.originGuiY() + poseTy) * scaleY);

            // ─────────── Pass -2：锁定态全屏极夜观测剧场暗角 × 视差星尘 × 黑洞引力弯折流星群 ───────────
            // 严格先于 Pass -1（浑天仪）与 Pass 0（局部拷屏）执行，使划过液态玻璃背后的流星真实折断色散！
            ShaderInstance theaterShader = StellarisShaders.tooltipTheater;
            float effectiveTheaterAlpha = Mth.clamp(spec.theaterAlpha(), 0.0F, 1.0F) * masterAlpha;
            if (effectiveTheaterAlpha > 0.004F && theaterShader != null) {
               int activeMeteors = this.packMeteorsFullScreen(spec, scaleX, scaleY, fbH);
               GL11.glDisable(GL11.GL_SCISSOR_TEST);
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.enableBlend();
               RenderSystem.blendFuncSeparate(
                  GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                  GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
               );
               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
               GlStateManager._viewport(0, 0, fbW, fbH);
               if (blueTexFallback != 0) {
                  theaterShader.setSampler("Sampler0", blueTexFallback);
               }
               float parX = Mth.clamp((spec.mouseGuiX() / Math.max(1.0F, spec.guiWidth())) * 2.0F - 1.0F, -1.0F, 1.0F);
               float parY = Mth.clamp(1.0F - (spec.mouseGuiY() / Math.max(1.0F, spec.guiHeight())) * 2.0F, -1.0F, 1.0F);
               float podAttractorR = spec.dualBodyPod() ? podOuterPx : (spec.podInnerRadius() * guiScale);

               theaterShader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
               theaterShader.safeGetUniform("TheaterMeta").set(
                  effectiveTheaterAlpha,
                  guiScale,
                  spec.timeSec(),
                  (float)activeMeteors
               );
               theaterShader.safeGetUniform("FocusGeom").set(mainCxPx, mainCyPx, mainHwPx, mainHhPx);
               theaterShader.safeGetUniform("CursorParallax").set(parX, parY, Mth.clamp(spec.podCaptureFlash(), 0.0F, 1.0F), 0.0F);
               theaterShader.safeGetUniform("PodAttractor").set(
                  podCxPx,
                  podCyPx,
                  Math.max(4.0F, podAttractorR),
                  wantPodAperture ? 1.0F : 0.0F
               );
               theaterShader.safeGetUniform("LawMeta").set(
                  (float)sc.lawType(),
                  sc.lawProgress(),
                  sc.lawIntensity(),
                  sc.lawSeed()
               );
               theaterShader.safeGetUniform("LawOrigin").set(
                  lawOriginScreenX,
                  lawOriginScreenY,
                  sc.dirX(),
                  sc.dirY()
               );
               final int uploadMeteors = activeMeteors;
               this.drawFullscreenTriangle(theaterShader, progId -> {
                  if (uploadMeteors > 0) {
                     int locA = GL20.glGetUniformLocation(progId, "MeteorA[0]");
                     if (locA < 0) locA = GL20.glGetUniformLocation(progId, "MeteorA");
                     if (locA >= 0) GL20.glUniform4fv(locA, this.meteorABuf);
                     int locB = GL20.glGetUniformLocation(progId, "MeteorB[0]");
                     if (locB < 0) locB = GL20.glGetUniformLocation(progId, "MeteorB");
                     if (locB >= 0) GL20.glUniform4fv(locB, this.meteorBBuf);
                  }
               });
            }

            // ─────────── Pass -1：GPU 外域巨型发光浑天仪（3D 斜椭圆星轨 × 双体连轨 × 巡游六芒星符 × 径向气场） ───────────
            ShaderInstance armShader = StellarisShaders.tooltipArmillary;
            if (spec.starMapInterlayer() && armShader != null) {
               float diagHalfPx = Mth.sqrt(mainHwPx * mainHwPx + mainHhPx * mainHhPx);
               float armHalfExtentX = diagHalfPx * 1.38F + 28.0F * guiScale;
               float armHalfExtentY = diagHalfPx * 1.32F + 28.0F * guiScale;

               float aMinX = mainCxPx - armHalfExtentX;
               float aMaxX = mainCxPx + armHalfExtentX;
               float aMinY = mainCyPx - armHalfExtentY;
               float aMaxY = mainCyPx + armHalfExtentY;

               if (spec.dualBodyPod() && podOuterPx > 2.0F) {
                  float podReach = podOuterPx * 2.10F + 20.0F * guiScale;
                  aMinX = Math.min(aMinX, podCxPx - podReach);
                  aMaxX = Math.max(aMaxX, podCxPx + podReach);
                  aMinY = Math.min(aMinY, podCyPx - podReach);
                  aMaxY = Math.max(aMaxY, podCyPx + podReach);
               }

               int armX0 = Mth.clamp((int)Math.floor(aMinX), 0, fbW - 2);
               int armX1 = Mth.clamp((int)Math.ceil(aMaxX), armX0 + 2, fbW);
               int armY0 = Mth.clamp((int)Math.floor(aMinY), 0, fbH - 2);
               int armY1 = Mth.clamp((int)Math.ceil(aMaxY), armY0 + 2, fbH);
               int armW = armX1 - armX0;
               int armH = armY1 - armY0;
               if (armW >= 8 && armH >= 8) {
                  GL11.glDisable(GL11.GL_SCISSOR_TEST);
                  RenderSystem.disableDepthTest();
                  RenderSystem.depthMask(false);
                  RenderSystem.disableCull();
                  RenderSystem.enableBlend();
                  RenderSystem.blendFuncSeparate(
                     GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                     GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
                  );
                  GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
                  GlStateManager._viewport(armX0, armY0, armW, armH);
                  if (blueTexFallback != 0) {
                     armShader.setSampler("Sampler0", blueTexFallback);
                  }
                  armShader.safeGetUniform("OutSize").set((float)armW, (float)armH);
                  armShader.safeGetUniform("PanelGeom").set(mainCxPx - armX0, mainCyPx - armY0, mainHwPx, mainHhPx);
                  armShader.safeGetUniform("PodGeom").set(
                     podCxPx - armX0,
                     podCyPx - armY0,
                     podOuterPx,
                     (spec.dualBodyPod() && podOuterPx > 2.0F) ? 1.0F : 0.0F
                  );
                  float armExpand = Mth.clamp(spec.armillaryExpand(), 0.0F, 1.15F);
                  float armVis = (0.58F + 0.42F * Mth.clamp(armExpand, 0.0F, 1.0F)) * masterAlpha;
                  armShader.safeGetUniform("ArmMeta").set(
                     spec.timeSec(),
                     guiScale,
                     armExpand,
                     armVis
                  );
                  armShader.safeGetUniform("LawMeta").set(
                     (float)sc.lawType(),
                     sc.lawProgress(),
                     sc.lawIntensity(),
                     sc.lawSeed()
                  );
                  armShader.safeGetUniform("LawOrigin").set(
                     lawOriginScreenX - armX0,
                     lawOriginScreenY - armY0,
                     sc.dirX(),
                     sc.dirY()
                  );
                  armShader.safeGetUniform("ArmExtra").set(
                     spec.armSpinOffsetRad(),
                     sc.armPinch(),
                     sc.frostLock(),
                     0.0F
                  );
                  this.drawFullscreenTriangle(armShader, null);
               }
            }

            this.targets.ensureCaptureTargets(capW, capH);
            int podTexSize = StellarisConfigSnapshot.current().qualityPreset() == ModConfig.StellarisQualityPreset.ULTIMATE ? 320 : 256;
            if (needLiveBlackHolePass) {
               this.targets.ensureBlackHolePod(podTexSize);
            }

            // ─────────── Pass 0：零着色器硬件 glBlitFramebuffer 局部捕获屏幕背景（含背层透明浑天仪） ───────────
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();

            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.backdropSharp.framebuffer());
            GL30.glBlitFramebuffer(
               capX0, capY0, capX1, capY1,
               0, 0, capW, capH,
               GL11.GL_COLOR_BUFFER_BIT,
               GL11.GL_NEAREST
            );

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

            // ─────────── Pass 1a：1/2 分辨率水平 13-tap 可分离高斯模糊 ───────────
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.blurPing.framebuffer());
            GlStateManager._viewport(0, 0, halfCapW, halfCapH);
            blurShader.setSampler("Sampler0", this.targets.backdropSharp.texture());
            blurShader.safeGetUniform("BlurDir").set(2.0F / bucketW, 0.0F, 0.0F, blurSpread);
            blurShader.safeGetUniform("UvBounds").set(sharpMinU, sharpMinV, sharpMaxU, sharpMaxV);
            this.drawFullscreenTriangle(blurShader, null);

            // ─────────── Pass 1b：1/2 分辨率垂直 13-tap 可分离高斯模糊 ───────────
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.blurPong.framebuffer());
            GlStateManager._viewport(0, 0, halfCapW, halfCapH);
            blurShader.setSampler("Sampler0", this.targets.blurPing.texture());
            blurShader.safeGetUniform("BlurDir").set(0.0F, 1.0F / blurH, 0.0F, blurSpread);
            blurShader.safeGetUniform("UvBounds").set(blurMinU, blurMinV, blurMaxU, blurMaxV);
            this.drawFullscreenTriangle(blurShader, null);

            // ─────────── Pass 1c：1/4 分辨率广域菲涅尔环境反射图 ───────────
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.reflectQuarter.framebuffer());
            GlStateManager._viewport(0, 0, qCapW, qCapH);
            blurShader.setSampler("Sampler0", this.targets.blurPong.texture());
            blurShader.safeGetUniform("BlurDir").set(1.0F / blurW, 1.0F / blurH, 1.0F, 1.25F);
            blurShader.safeGetUniform("UvBounds").set(blurMinU, blurMinV, blurMaxU, blurMaxV);
            this.drawFullscreenTriangle(blurShader, null);

            // ─────────── Pass 2：独立 256²/320² 实时 32 步 2D Binet 微缩黑洞观测舱（纯原画模式自动跳过） ───────────
            int blueTex = assets.ready() ? assets.blueNoiseTexture() : this.targets.backdropSharp.texture();
            int bbTex = assets.ready() ? assets.blackbodyLutTexture() : blueTex;
            int diskTex = assets.ready() ? assets.diskNoiseTexture() : blueTex;
            boolean hasNoise3d = assets.ready() && assets.noise3dTexture() > 0;

            float podCenterLocalPxX = (float)((spec.podCenterX() + poseTx) * scaleX) - capX0;
            float podCenterLocalPxY = (float)(fbH - (spec.podCenterY() + poseTy) * scaleY) - capY0;
            float mouseLocalPxX = (float)(spec.mouseGuiX() * scaleX) - capX0;
            float mouseLocalPxY = (float)(fbH - spec.mouseGuiY() * scaleY) - capY0;

            if (needLiveBlackHolePass) {
               int pSz = this.targets.podSize();
               int binetSteps = switch (StellarisConfigSnapshot.current().qualityPreset()) {
                  case ULTIMATE -> 40;
                  case CINEMATIC -> 32;
                  default -> 28;
               };
               float tiltMul = Mth.clamp(spec.podTiltMultiplier(), 0.5F, 2.2F);
               float normDx = Mth.clamp((mouseLocalPxX - podCenterLocalPxX) / Math.max(220.0F * guiScale, 120.0F), -1.0F, 1.0F);
               float normDy = Mth.clamp((mouseLocalPxY - podCenterLocalPxY) / Math.max(180.0F * guiScale, 100.0F), -1.0F, 1.0F);
               float tiltYaw = Mth.clamp(normDx * 0.14F * tiltMul, -0.22F, 0.22F);
               float tiltPitch = Mth.clamp(normDy * 0.085F * tiltMul, -0.11F, 0.15F);

               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.blackHolePod.framebuffer());
               GlStateManager._viewport(0, 0, pSz, pSz);
               bhShader.setSampler("Sampler0", blueTex);
               bhShader.setSampler("Sampler1", bbTex);
               bhShader.setSampler("Sampler2", diskTex);
               bhShader.safeGetUniform("OutSize").set((float)pSz, (float)pSz);
               bhShader.safeGetUniform("PodParams").set(
                  spec.bhClockSec(),
                  StellarisPhaseState.bladePhase(),
                  hasNoise3d ? 1.0F : 0.0F,
                  (float)binetSteps
               );
               float podZoomClamped = Mth.clamp(spec.podZoom(), 0.75F, 1.85F);
               bhShader.safeGetUniform("PodTilt").set(tiltYaw, tiltPitch, (float)(this.frameCounter & 1023), podZoomClamped);
               bhShader.safeGetUniform("PodFx").set(
                  sc.bhAccretionSurge(),
                  sc.bhJetBoost(),
                  sc.bhFrostTint(),
                  Mth.clamp(spec.podCaptureFlash(), 0.0F, 1.0F)
               );
               bhShader.safeGetUniform("PodFx2").set(
                  sc.bhSpinFreeze(),
                  sc.bhCollapsePinch(),
                  sc.bhTidalPulse(),
                  sc.bhGammaOverdrive()
               );
               this.drawFullscreenTriangle(bhShader, progId -> {
                  if (hasNoise3d) {
                     StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0 + StellarisGlGuard.NOISE3D_UNIT);
                     GL11.glBindTexture(GL12.GL_TEXTURE_3D, assets.noise3dTexture());
                     int loc = GL20.glGetUniformLocation(progId, "Noise3D");
                     if (loc >= 0) {
                        GL20.glUniform1i(loc, StellarisGlGuard.NOISE3D_UNIT);
                     }
                     StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
                  }
               });
            }

            // ─────────── Pass 3：双体 smin 物理液态玻璃 + 旋转六芒星夹层 + 12 槽解析水波合成 ───────────
            int shapeCount = this.packShapes(spec, poseTx, poseTy, scaleX, scaleY, fbH, capX0, capY0, guiScale);
            int activeRipples = this.packRipples(spec, poseTx, poseTy, scaleX, scaleY, fbH, capX0, capY0);

            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._viewport(capX0, capY0, capW, capH);
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(
               GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
               GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
            );

            int starTex = (spec.starMapInterlayer() && artTextures.starMapReady()) ? artTextures.starMapForkTexture() : blueTex;
            int bhArtTex = hasArtBh ? artTextures.blackHoleArtTexture() : blueTex;
            float starMixAlpha = (spec.starMapInterlayer() && artTextures.starMapReady()) ? (spec.pinned() ? 0.64F : 0.56F) : 0.0F;
            float starRotRad = spec.starRotRad();

            glassShader.setSampler("Sampler0", this.targets.backdropSharp.texture());
            glassShader.setSampler("Sampler1", this.targets.blurPong.texture());
            glassShader.setSampler("Sampler2", this.targets.reflectQuarter.texture());
            glassShader.setSampler("Sampler3", needLiveBlackHolePass ? this.targets.blackHolePod.texture() : blueTex);
            glassShader.setSampler("Sampler4", blueTex);
            glassShader.setSampler("Sampler5", starTex);
            glassShader.setSampler("Sampler6", bhArtTex);

            float bevelPx = 12.5F * guiScale;
            float podInnerPx = spec.podInnerRadius() * guiScale;

            glassShader.safeGetUniform("OutSize").set((float)capW, (float)capH);
            glassShader.safeGetUniform("LayoutMeta").set((float)shapeCount, guiScale, bevelPx, 0.88F);
            glassShader.safeGetUniform("PodViewport").set(
               podCenterLocalPxX,
               podCenterLocalPxY,
               Math.max(4.0F, podInnerPx),
               wantPodAperture ? 1.0F : 0.0F
            );
            glassShader.safeGetUniform("CursorMeta").set(
               mouseLocalPxX,
               mouseLocalPxY,
               spec.timeSec(),
               StellarisPhaseState.bladePhase()
            );
            glassShader.safeGetUniform("OpticalStyle").set(
               15.5F * guiScale,
               0.22F,
               0.56F,
               0.56F
            );
            glassShader.safeGetUniform("UvSharpLimit").set(sharpMinU, sharpMinV, sharpMaxU, sharpMaxV);
            glassShader.safeGetUniform("UvBlurLimit").set(blurMinU, blurMinV, blurMaxU, blurMaxV);
            glassShader.safeGetUniform("UvReflLimit").set(reflMinU, reflMinV, reflMaxU, reflMaxV);
            glassShader.safeGetUniform("StarMapMeta").set(
               starRotRad,
               starMixAlpha,
               Mth.clamp(spec.podZoom(), 0.75F, 1.85F),
               effectiveArtBlend
            );
            glassShader.safeGetUniform("PinMeta").set(
               Mth.clamp(spec.pinProgress(), 0.0F, 1.0F),
               spec.pinned() ? 1.0F : 0.0F,
               Mth.clamp(spec.pinFlash(), 0.0F, 1.0F),
               (float)activeRipples
            );
            glassShader.safeGetUniform("ArtStyle").set(
               artTextures.blackHoleArtAspect(),
               0.70F,
               1.45F,
               (float)artTextures.starMapWidth()
            );
            glassShader.safeGetUniform("MasterAlpha").set(masterAlpha);
            glassShader.safeGetUniform("LawMeta").set(
               (float)sc.lawType(),
               sc.lawProgress(),
               sc.lawIntensity(),
               sc.lawSeed()
            );
            glassShader.safeGetUniform("LawOrigin").set(
               lawOriginScreenX - capX0,
               lawOriginScreenY - capY0,
               sc.dirX(),
               sc.dirY()
            );

            final int uploadShapeCount = shapeCount;
            final int uploadRippleCount = activeRipples;
            this.drawFullscreenTriangle(glassShader, progId -> {
               int rectLoc = GL20.glGetUniformLocation(progId, "ShapeRect[0]");
               if (rectLoc < 0) {
                  rectLoc = GL20.glGetUniformLocation(progId, "ShapeRect");
               }
               if (rectLoc >= 0) {
                  GL20.glUniform4fv(rectLoc, this.shapeRectBuf);
               }
               int metaLoc = GL20.glGetUniformLocation(progId, "ShapeMeta[0]");
               if (metaLoc < 0) {
                  metaLoc = GL20.glGetUniformLocation(progId, "ShapeMeta");
               }
               if (metaLoc >= 0) {
                  GL20.glUniform4fv(metaLoc, this.shapeMetaBuf);
               }
               if (uploadRippleCount > 0) {
                  int ripLoc = GL20.glGetUniformLocation(progId, "RippleWave[0]");
                  if (ripLoc < 0) {
                     ripLoc = GL20.glGetUniformLocation(progId, "RippleWave");
                  }
                  if (ripLoc >= 0) {
                     GL20.glUniform4fv(ripLoc, this.rippleLocalBuf);
                  }
               }
               int layoutLoc = GL20.glGetUniformLocation(progId, "LayoutMeta");
               if (layoutLoc >= 0) {
                  GL20.glUniform4f(layoutLoc, (float)uploadShapeCount, guiScale, bevelPx, 0.88F);
               }
            });

            // ─────────── Pass 4（五大原生宇宙法则激活期间）：全屏拷贝 + 独立空间后处理（零常态开销，杜绝自采样） ───────────
            ShaderInstance postShader = this.resolveLawPostShader(sc.lawType());
            if (sc.lawIntensity() > 0.004F && postShader != null) {
               this.targets.ensureScreenSliceTarget(fbW, fbH);
               GL11.glDisable(GL11.GL_SCISSOR_TEST);
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.disableBlend();

               GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.screenSliceCopy.framebuffer());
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
                  postShader.setSampler("Sampler0", this.targets.screenSliceCopy.texture());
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
                  this.drawFullscreenTriangle(postShader, null);
               } else {
                  // Step 8.6：Law 1 曲率 / Law 3 熵增 / Law 4 伽马 / Law 5 真空衰变 统一全屏空间后处理协议
                  postShader.setSampler("Sampler0", this.targets.screenSliceCopy.texture());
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
                     (float)(this.frameCounter & 1023),
                     StellarisPhaseState.bladePhase()
                  );
                  final boolean isGammaLaw = (sc.lawType() == 4);
                  final int uploadGammaCount;
                  if (isGammaLaw) {
                     uploadGammaCount = this.packGammaCannonsFullScreen(sc, poseTx, poseTy, scaleX, scaleY, fbH, guiScale);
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
                  this.drawFullscreenTriangle(postShader, progId -> {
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
                        if (locA >= 0) GL20.glUniform4fv(locA, this.gammaCannonABuf);
                        int locB = GL20.glGetUniformLocation(progId, "CannonB[0]");
                        if (locB < 0) locB = GL20.glGetUniformLocation(progId, "CannonB");
                        if (locB >= 0) GL20.glUniform4fv(locB, this.gammaCannonBBuf);
                        int locC = GL20.glGetUniformLocation(progId, "CannonC[0]");
                        if (locC < 0) locC = GL20.glGetUniformLocation(progId, "CannonC");
                        if (locC >= 0) GL20.glUniform4fv(locC, this.gammaCannonCBuf);
                     }
                  });
               }
            }

            return true;
         } finally {
            guard.restore();
            FxPipeline.syncBlendCache();
         }
      } catch (Throwable throwable) {
         this.degraded = true;
         Annihilationblade.LOGGER.error("[Stellaris UI] LiquidGlassTooltipPass tripped circuit breaker; falling back to classic tooltip.", throwable);
         return false;
      }
   }

   @Nullable
   private ShaderInstance resolveLawPostShader(int lawType) {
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
   public void renderTopOverlay(GuiGraphics graphics, LayoutSpec spec) {
      if (this.degraded || !this.canRender()) {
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
            this.ensureFullscreenVbo();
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
            this.drawFullscreenTriangle(overlayShader, null);
         } finally {
            guard.restore();
            FxPipeline.syncBlendCache();
         }
      } catch (Throwable throwable) {
         Annihilationblade.LOGGER.warn("[Stellaris UI] TopOverlay pass skipped safely: {}", throwable.toString());
      }
   }

   private int packShapes(
      LayoutSpec spec,
      float poseTx,
      float poseTy,
      double scaleX,
      double scaleY,
      int fbH,
      int capX0,
      int capY0,
      float guiScale
   ) {
      for (int i = 0; i < this.shapeRectBuf.length; i++) {
         this.shapeRectBuf[i] = 0.0F;
         this.shapeMetaBuf[i] = 0.0F;
      }

      float mainCx = (float)((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX) - capX0;
      float mainCy = (float)(fbH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY) - capY0;
      float mainHw = (float)(spec.mainW() * 0.5F * scaleX);
      float mainHh = (float)(spec.mainH() * 0.5F * scaleY);
      this.shapeRectBuf[0] = mainCx;
      this.shapeRectBuf[1] = mainCy;
      this.shapeRectBuf[2] = mainHw;
      this.shapeRectBuf[3] = mainHh;
      this.shapeMetaBuf[0] = 16.0F * guiScale;
      this.shapeMetaBuf[1] = 4.2F;
      this.shapeMetaBuf[2] = 0.0F;
      this.shapeMetaBuf[3] = 0.0F;

      int count = 1;
      if (spec.dualBodyPod() && spec.podOuterRadius() > 4.0F) {
         float podCx = (float)((spec.podCenterX() + poseTx) * scaleX) - capX0;
         float podCy = (float)(fbH - (spec.podCenterY() + poseTy) * scaleY) - capY0;
         float podR = spec.podOuterRadius() * guiScale;
         this.shapeRectBuf[4] = podCx;
         this.shapeRectBuf[5] = podCy;
         this.shapeRectBuf[6] = podR;
         this.shapeRectBuf[7] = podR;
         this.shapeMetaBuf[4] = podR;
         this.shapeMetaBuf[5] = 2.0F;
         this.shapeMetaBuf[6] = 1.0F;
         this.shapeMetaBuf[7] = Math.max(8.0F, spec.sminBridgeGuiPx()) * guiScale;
         count = 2;
      }
      return count;
   }

   private int packRipples(
      LayoutSpec spec,
      float poseTx,
      float poseTy,
      double scaleX,
      double scaleY,
      int fbH,
      int capX0,
      int capY0
   ) {
      for (int i = 0; i < this.rippleLocalBuf.length; i++) {
         this.rippleLocalBuf[i] = 0.0F;
      }
      float[] src = spec.rippleGuiXyAgeAmp();
      int req = Math.min(MAX_RIPPLES, Math.max(0, spec.rippleCount()));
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
         this.rippleLocalBuf[dBase] = (float)((src[sBase] + poseTx) * scaleX) - capX0;
         this.rippleLocalBuf[dBase + 1] = (float)(fbH - (src[sBase + 1] + poseTy) * scaleY) - capY0;
         this.rippleLocalBuf[dBase + 2] = src[sBase + 2];
         this.rippleLocalBuf[dBase + 3] = amp;
         outIdx++;
      }
      return outIdx;
   }

   private int packMeteorsFullScreen(
      LayoutSpec spec,
      double scaleX,
      double scaleY,
      int fbH
   ) {
      for (int i = 0; i < this.meteorABuf.length; i++) {
         this.meteorABuf[i] = 0.0F;
         this.meteorBBuf[i] = 0.0F;
      }
      float[] src = spec.meteorGuiPacked();
      int req = Math.min(MAX_METEORS, Math.max(0, spec.meteorCount()));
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
         this.meteorABuf[dBase]     = (float)(src[sBase] * scaleX);
         this.meteorABuf[dBase + 1] = (float)(fbH - src[sBase + 1] * scaleY);
         this.meteorABuf[dBase + 2] = (float)(src[sBase + 2] * scaleX);
         this.meteorABuf[dBase + 3] = (float)(fbH - src[sBase + 3] * scaleY);

         this.meteorBBuf[dBase]     = (float)(src[sBase + 4] * scaleX);
         this.meteorBBuf[dBase + 1] = (float)(fbH - src[sBase + 5] * scaleY);
         this.meteorBBuf[dBase + 2] = inten;
         this.meteorBBuf[dBase + 3] = src[sBase + 7];
         outIdx++;
      }
      return outIdx;
   }

   private int packGammaCannonsFullScreen(
      StellarisTooltipShowcaseController.ShowcaseState sc,
      float poseTx,
      float poseTy,
      double scaleX,
      double scaleY,
      int fbH,
      float guiScale
   ) {
      for (int i = 0; i < this.gammaCannonABuf.length; i++) {
         this.gammaCannonABuf[i] = 0.0F;
         this.gammaCannonBBuf[i] = 0.0F;
         this.gammaCannonCBuf[i] = 0.0F;
      }
      float[] src = sc.gammaCannonPacked();
      int req = Math.min(MAX_GAMMA_CANNONS, Math.max(0, sc.gammaCannonCount()));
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
         this.gammaCannonABuf[d]     = (float)((src[s] + poseTx) * scaleX);
         this.gammaCannonABuf[d + 1] = (float)(fbH - (src[s + 1] + poseTy) * scaleY);
         this.gammaCannonABuf[d + 2] = src[s + 2];
         this.gammaCannonABuf[d + 3] = src[s + 3];
         // CannonB: x=物理尺度半径(22*guiScale*scale), y=jawOpen(0..1.12), z=charge01(0..1), w=alpha(0..1)
         this.gammaCannonBBuf[d]     = 22.0F * guiScale * src[s + 4];
         this.gammaCannonBBuf[d + 1] = src[s + 5];
         this.gammaCannonBBuf[d + 2] = src[s + 6];
         this.gammaCannonBBuf[d + 3] = alpha;
         // CannonC: x=beamWidthScale, y=beamIntensity, z=beamReach01, w=tier+seed
         this.gammaCannonCBuf[d]     = src[s + 8];
         this.gammaCannonCBuf[d + 1] = src[s + 9];
         this.gammaCannonCBuf[d + 2] = src[s + 10];
         this.gammaCannonCBuf[d + 3] = src[s + 11];
         outIdx++;
      }
      return outIdx;
   }

   private void drawFullscreenTriangle(ShaderInstance shader, @Nullable java.util.function.IntConsumer extraGlBinder) {
      this.fullscreenVbo.bind();
      shader.apply();
      try {
         if (extraGlBinder != null) {
            extraGlBinder.accept(shader.getId());
         }
         this.fullscreenVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private void ensureFullscreenVbo() {
      if (this.fullscreenVbo != null) {
         return;
      }
      RenderSystem.assertOnRenderThread();
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      builder.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION);
      builder.vertex(-1.0, -1.0, 0.0).endVertex();
      builder.vertex(3.0, -1.0, 0.0).endVertex();
      builder.vertex(-1.0, 3.0, 0.0).endVertex();
      vbo.bind();
      vbo.upload(builder.end());
      VertexBuffer.unbind();
      this.fullscreenVbo = vbo;
   }

   public void release() {
      this.targets.destroyAll();
      StellarisTooltipArtTextures.INSTANCE.destroy();
      StellarisStickyTooltipController.INSTANCE.reset();
      this.degraded = false;
      if (this.fullscreenVbo != null && RenderSystem.isOnRenderThread()) {
         this.fullscreenVbo.close();
         this.fullscreenVbo = null;
      }
   }
}
