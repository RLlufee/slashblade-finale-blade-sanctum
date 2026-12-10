package QWQ.QingYi.annihilationblade.stellaris.engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.modern_ui.ModernUiInscriptionAtlas;
import QWQ.QingYi.annihilationblade.render.client.core.FxCompat;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisBladeRenderQueue;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisBladeRenderTypes;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisBladeShellCache;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisGuiHaloRenderer;
import QWQ.QingYi.annihilationblade.stellaris.debug.StellarisDiagnosticProfiler;
import QWQ.QingYi.annihilationblade.stellaris.fx.CelestialNebulaDomePass;
import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.CinematicSkyPass;
import QWQ.QingYi.annihilationblade.stellaris.fx.curvature.CurvatureDomainFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.gamma_burst.GammaBurstFx;
import QWQ.QingYi.annihilationblade.stellaris.fx.star_sea.StarSeaVeilManager;
import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisCloudHolePass;
import QWQ.QingYi.annihilationblade.stellaris.fx.curvature.StellarisCurvatureCageRenderer;
import QWQ.QingYi.annihilationblade.stellaris.fx.curvature.StellarisCurvatureGhostRenderer;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCurvatureShockwaveRenderer;
import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisCutsceneController;
import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisDirectorCamera;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisGravityFunnelRenderer;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisLightningRenderer;
import QWQ.QingYi.annihilationblade.stellaris.fx.vacuum.StellarisVacuumBubbleRenderer;
import QWQ.QingYi.annihilationblade.stellaris.optics.AutoExposure;
import QWQ.QingYi.annihilationblade.stellaris.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisTboShaders;
import QWQ.QingYi.annihilationblade.stellaris.ui.LiquidGlassTooltipPass;
import QWQ.QingYi.annihilationblade.stellaris.ui.StellarisStickyTooltipController;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

import QWQ.QingYi.annihilationblade.stellaris.engine.capture.StellarisCinemaTextures;
import QWQ.QingYi.annihilationblade.stellaris.engine.capture.StellarisProceduralAssets;
import QWQ.QingYi.annihilationblade.stellaris.engine.capture.StellarisWorldCapture;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.SkyRenderBudget;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGpuTimer;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisWarmup;
import QWQ.QingYi.annihilationblade.stellaris.engine.target.StellarisReliefArray;
import QWQ.QingYi.annihilationblade.stellaris.engine.target.StellarisShadowProxy;
import QWQ.QingYi.annihilationblade.stellaris.engine.target.StellarisTargets;
/**
 * 星穹渲染引擎（Stellaris Engine）主帧图管线顶层编排器（Step 9.2 架构分层解耦版）。
 * <p>
 * 负责维护全局状态、帧级请求收集、降级开关与公共 OpenGL 辅助，各阶段实际执行分别委托给：
 * <ul>
 *   <li>{@link StellarisPipelineGeometryStage}：Stage 1 / 1b / 2a / 2c+ Veil / 2b Warp / 4.5 TBO 粒子与丝带；</li>
 *   <li>{@link StellarisPipelineSceneStage}：Stage 0b Relief / 2e Sky+CloudHole / 3 Heavy MRT / 4 Scene / 4b Temporal / 4c Ripple / 4d Cutscene；</li>
 *   <li>{@link StellarisPipelineOpticsStage}：Stage 5a Bloom / 5b Streak / 6 God Rays / 7 Exposure / 8 AgX Composite 及满屏过场快速通道。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisPipeline {
   /** Step 3+ 统一渲染上下文：将已摄入的线性场景图、共享深度、浮雕元数据、硬件自遮挡 D24 状态及 5 项程序化 GPU 纹理一次性透传给自定义几何与扭曲通道。 */
   public record RenderContext(
      int width,
      int height,
      int sceneColorTex,
      int depthTex,
      int reliefMetaTex,
      float reliefUvMaxX,
      float reliefUvMaxY,
      boolean hasRelief,
      boolean hasGeoDepth,
      int noise3dTex,
      int blackbodyTex,
      int blueNoiseTex,
      int diskNoiseTex,
      int wingAtlasTex,
      StellarisQuality.Spec quality,
      int frameCounter
   ) {
   }

   public static final StellarisPipeline INSTANCE = new StellarisPipeline();
   /** 3D 体积噪声固定绑定的高纹理单元 GL_TEXTURE12。 */
   public static final int NOISE3D_TEXTURE_UNIT = StellarisGlGuard.NOISE3D_UNIT;

   private static final Matrix4f IDENTITY = new Matrix4f();

   private final StellarisTargets targets = new StellarisTargets();
   private final StellarisQuality quality = new StellarisQuality();
   private final StellarisGpuTimer gpuTimer = new StellarisGpuTimer();
   private final StellarisWarmup warmup = new StellarisWarmup();
   private final AutoExposure autoExposure = new AutoExposure();
   private final ImpactFrameSequencer impactSequencer = new ImpactFrameSequencer();

   private final StellarisPipelineFrameState frameState = new StellarisPipelineFrameState();
   private final StellarisPipelineGeometryStage geometryStage = new StellarisPipelineGeometryStage();
   private final StellarisPipelineSceneStage sceneStage = new StellarisPipelineSceneStage();
   private final StellarisPipelineOpticsStage opticsStage = new StellarisPipelineOpticsStage();

   private VertexBuffer fullscreenVbo;
   private boolean failed;
   private boolean heavyDegraded;
   private boolean reliefDegraded;
   private boolean veilDegraded;
   private boolean skyDegraded;
   private boolean cloudDegraded;
   private boolean cutsceneDegraded;
   private boolean loggedFailure;
   private String lastFailureSummary = "";
   private long lastFrameNs;
   private int frameCounter;

   private StellarisPipeline() {
   }

   public StellarisQuality quality() {
      return this.quality;
   }

   public StellarisGpuTimer gpuTimer() {
      return this.gpuTimer;
   }

   public StellarisWarmup warmup() {
      return this.warmup;
   }

   public ImpactFrameSequencer impactSequencer() {
      return this.impactSequencer;
   }

   public StellarisTargets targets() {
      return this.targets;
   }

   AutoExposure autoExposure() {
      return this.autoExposure;
   }

   public boolean isFailed() {
      return this.failed;
   }

   public String lastFailureSummary() {
      return this.lastFailureSummary;
   }

   public boolean isHeavyDegraded() {
      return this.heavyDegraded;
   }

   public boolean isReliefDegraded() {
      return this.reliefDegraded;
   }

   public boolean isVeilDegraded() {
      return this.veilDegraded;
   }

   public boolean isSkyDegraded() {
      return this.skyDegraded;
   }

   public boolean isCloudDegraded() {
      return this.cloudDegraded;
   }

   public boolean isCutsceneDegraded() {
      return this.cutsceneDegraded;
   }

   void markHeavyDegraded() {
      this.heavyDegraded = true;
   }

   void markReliefDegraded() {
      this.reliefDegraded = true;
   }

   void markVeilDegraded() {
      this.veilDegraded = true;
   }

   void markSkyDegraded() {
      this.skyDegraded = true;
   }

   void markCloudDegraded() {
      this.cloudDegraded = true;
   }

   void markCutsceneDegraded() {
      this.cutsceneDegraded = true;
   }

   public boolean cutsceneAllowed() {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      return !this.cutsceneDegraded
         && snap.rendererEnabled()
         && StellarisShaders.cutsceneAnyReady();
   }

   public void resetCloudHistory() {
      this.sceneStage.resetCloudHistory();
   }

   public boolean cloudHoleAllowed(StellarisQuality.Spec spec) {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      if (this.cloudDegraded || !snap.celestialNebulaDomeEnabled() || !snap.volumetricEnabled() || spec.cloudHoleSteps() <= 0 || !StellarisShaders.cloudHoleReady()) {
         return false;
      }
      return !FxCompat.shaderPackActive() || !snap.disableHeavyPassesWithShaderPack();
   }

   public boolean skyDomeAllowed(StellarisQuality.Spec spec) {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      if (this.skyDegraded || !snap.celestialNebulaDomeEnabled() || !snap.volumetricEnabled() || spec.domeSteps() <= 0 || !StellarisShaders.celestialDomeReady()) {
         return false;
      }
      return !FxCompat.shaderPackActive() || !snap.disableHeavyPassesWithShaderPack();
   }

   public boolean veilPassesAllowed(StellarisQuality.Spec spec) {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      return !this.veilDegraded && snap.starSeaVeilEnabled() && spec.veilSteps() > 0 && StellarisShaders.veilReady();
   }

   public boolean active() {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      if (this.failed || !snap.rendererEnabled() || !StellarisShaders.coreReady()) {
         return false;
      }
      if (this.quality.effectiveSpec().preset() == ModConfig.StellarisQualityPreset.FALLBACK) {
         return false;
      }
      return !FxCompat.shaderPackActive() || snap.withShaderPack();
   }

   public boolean heavyPassesAllowed(StellarisQuality.Spec spec) {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      if (this.heavyDegraded || !spec.heavyEnabled() || !StellarisShaders.mrtReady() || !snap.volumetricEnabled()) {
         return false;
      }
      return !FxCompat.shaderPackActive() || !snap.disableHeavyPassesWithShaderPack();
   }

   public boolean reliefPassesAllowed(StellarisQuality.Spec spec) {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      if (this.reliefDegraded || !snap.relief3dEnabled() || !spec.heavyEnabled() || !StellarisShaders.reliefReady()) {
         return false;
      }
      return !FxCompat.shaderPackActive() || !snap.disableHeavyPassesWithShaderPack();
   }

   public boolean isRippleSimActive() {
      return this.sceneStage.isRippleSimActive();
   }

   public void resetRippleSim() {
      this.sceneStage.resetRippleSim();
   }

   /** 立即失效局部历史帧重投影缓冲（切维、清空特效或资源重载时调用，杜绝跨维鬼影）。 */
   public void resetTemporalHistory() {
      this.sceneStage.resetTemporalHistory();
   }

   public void onShadersReloaded() {
      this.failed = false;
      this.heavyDegraded = false;
      this.reliefDegraded = false;
      this.veilDegraded = false;
      this.skyDegraded = false;
      this.cloudDegraded = false;
      this.cutsceneDegraded = false;
      this.loggedFailure = false;
      this.lastFailureSummary = "";
      this.targets.runeCache.invalidate();
      this.autoExposure.reset();
      this.resetTemporalHistory();
      this.resetRippleSim();
      this.resetCloudHistory();
      this.warmup.reset();
      StellarisWorldCapture.INSTANCE.resetDiagnostics();
      StellarisProceduralAssets.INSTANCE.resetFailure();
      StellarisCinemaTextures.INSTANCE.destroyGpu();
      StellarisCinemaTextures.INSTANCE.startBackgroundPreload();
      StellarisBladeShellCache.INSTANCE.clear();
      StellarisBladeRenderTypes.clearCaches();
      StellarisBladeRenderQueue.clearVboCache();
      StellarisHandPostPass.INSTANCE.onShadersReloaded();
      LiquidGlassTooltipPass.INSTANCE.clearDegraded();
      StellarisStickyTooltipController.INSTANCE.reset();
      ModernUiInscriptionAtlas.INSTANCE.onResourceReload();
      QWQ.QingYi.annihilationblade.stellaris.audio.StellarisProceduralAudio.onResourceReload();
   }

   public void resetDiagnostics() {
      this.failed = false;
      this.heavyDegraded = false;
      this.reliefDegraded = false;
      this.veilDegraded = false;
      this.skyDegraded = false;
      this.cloudDegraded = false;
      this.cutsceneDegraded = false;
      this.loggedFailure = false;
      this.lastFailureSummary = "";
      this.targets.runeCache.invalidate();
      this.quality.resetAdaptive();
      this.autoExposure.reset();
      this.resetTemporalHistory();
      this.resetRippleSim();
      this.resetCloudHistory();
      StellarisWorldCapture.INSTANCE.resetDiagnostics();
      LiquidGlassTooltipPass.INSTANCE.clearDegraded();
   }

   public void tickWarmupIfIdle() {
      StellarisConfigSnapshot.refresh();
      if (!this.failed && !this.warmup.isCompleted() && this.active()) {
         this.warmup.step(this);
      }
   }

   public void render(
      FxFrame frame,
      List<StellarisEffect> effects,
      StellarisOpticsState optics,
      StellarisParticles particles,
      StellarisRibbons ribbons
   ) {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.refresh();
      if (!this.active()) {
         this.gpuTimer.recordIdleFrame();
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      RenderTarget main = mc.getMainRenderTarget();
      int width = Math.max(1, main.width);
      int height = Math.max(1, main.height);

      int depthTex = FxPipeline.INSTANCE.ensureSharedDepthTexture();
      if (depthTex <= 0) {
         return;
      }
      if (!StellarisProceduralAssets.INSTANCE.ensureUploaded()) {
         return;
      }

      long nowNs = System.nanoTime();
      float dtSeconds = this.lastFrameNs == 0L ? (1.0F / 60.0F) : Math.max(1.0E-4F, Math.min(0.1F, (nowNs - this.lastFrameNs) / 1.0E9F));
      this.lastFrameNs = nowNs;
      this.frameCounter++;

      StellarisQuality.Spec spec = this.quality.effectiveSpec();
      SkyRenderBudget.updateFrame(frame.camera, effects);
      boolean allowHeavy = this.heavyPassesAllowed(spec);
      boolean allowRelief = this.reliefPassesAllowed(spec);
      boolean allowSky = this.skyDomeAllowed(spec);
      boolean allowCloudHole = this.cloudHoleAllowed(spec);

      // 提前收集三轨世界捕获请求、3D 浮雕法阵、天空穹顶/云洞请求、重型 MRT Pass（同屏上限 1 座主黑洞）、全屏场景 Pass 与 3D 丝带
      StellarisWorldCapture.Request captureReq = null;
      StellarisWorldCapture.Request prewarmCaptureReq = null;
      double bestPrewarmScore = Double.MAX_VALUE;
      StellarisPass primaryHeavyPass = null;
      double bestHeavyScore = Double.MAX_VALUE;
      List<StellarisReliefArray> rawRelief = new ArrayList<>();
      List<StellarisPass> rawPasses = new ArrayList<>();
      List<StellarisPass> effectPasses = new ArrayList<>(4);
      this.sceneStage.skyReq.reset();
      this.sceneStage.temporalReq.reset();
      this.sceneStage.rippleReq.reset();
      ribbons.resetFrame();
      for (StellarisEffect effect : effects) {
         double fxPenalty = effect.isCancelling() ? 9.0 : 1.0;
         StellarisWorldCapture.Request fxCaptureReq = allowHeavy ? effect.worldCaptureRequest(frame, spec) : null;
         if (fxCaptureReq != null) {
            double preScore = fxCaptureReq.center().distanceToSqr(frame.camera) * fxPenalty;
            if (preScore < bestPrewarmScore) {
               bestPrewarmScore = preScore;
               prewarmCaptureReq = fxCaptureReq;
            }
         }
         if (allowRelief) {
            effect.collectReliefArrays(frame, spec, rawRelief);
         }
         effect.collectSkyRequests(frame, spec, this.sceneStage.skyReq);
         effectPasses.clear();
         effect.collectPasses(frame, spec, effectPasses);
         for (int pIdx = 0; pIdx < effectPasses.size(); pIdx++) {
            StellarisPass pass = effectPasses.get(pIdx);
            if (pass.kind() == StellarisPass.Kind.HEAVY_MRT) {
               if (allowHeavy && pass.shader().get() != null && (pass.scissorRect() == null || !pass.scissorRect().empty())) {
                  Vec3 anchor = fxCaptureReq != null ? fxCaptureReq.center() : effect.focus();
                  double score = anchor.distanceToSqr(frame.camera) * fxPenalty;
                  if (score < bestHeavyScore) {
                     bestHeavyScore = score;
                     primaryHeavyPass = pass;
                     captureReq = fxCaptureReq;
                  }
               }
            } else {
               rawPasses.add(pass);
            }
         }
         effect.collectTemporalRequests(frame, spec, this.sceneStage.temporalReq);
         effect.collectRippleRequests(frame, spec, this.sceneStage.rippleReq);
         effect.collectRibbons(frame, ribbons);
      }
      if (captureReq == null && prewarmCaptureReq != null) {
         captureReq = prewarmCaptureReq;
      }

      List<StellarisPass> skyPasses = new ArrayList<>();
      if (allowSky && this.sceneStage.skyReq.hasDomeWork()) {
         StellarisPass unifiedDomePass = CelestialNebulaDomePass.buildPassFromRequest(frame, spec, this.sceneStage.skyReq);
         if (unifiedDomePass != null) {
            skyPasses.add(unifiedDomePass);
         }
      } else {
         CelestialNebulaDomePass.resetDiagnostics();
      }
      boolean hasCloudHoleWork = allowCloudHole && this.sceneStage.skyReq.hasCloudHoleWork();
      if (!hasCloudHoleWork) {
         StellarisCloudHolePass.resetDiagnostics();
      }

      List<StellarisPass> heavyPasses = new ArrayList<>(1);
      if (primaryHeavyPass != null) {
         heavyPasses.add(primaryHeavyPass);
      }
      List<StellarisPass> scenePasses = new ArrayList<>();
      for (StellarisPass pass : rawPasses) {
         if (pass.shader().get() == null) {
            continue;
         }
         if (pass.kind() == StellarisPass.Kind.SKY) {
            if (allowSky) {
               skyPasses.add(pass);
            }
         } else {
            scenePasses.add(pass);
         }
      }

      boolean hasParticles = !particles.isEmpty() && (StellarisTboShaders.INSTANCE.isReady() || StellarisShaders.particle != null);
      boolean hasRibbons = !ribbons.isEmpty();
      boolean hasBladeHdr = StellarisBladeRenderQueue.hasPending();
      boolean anyCustomGeo = false;
      boolean anyWarpGeo = false;
      boolean anyBodyRequested = false;
      boolean anyVeilRequested = false;
      boolean anySceneModulate = false;
      for (StellarisEffect effect : effects) {
         if (effect.hasBody()) {
            anyBodyRequested = true;
         }
         if (effect.hasCustomGeometry()) {
            anyCustomGeo = true;
         }
         if (effect.hasWarpGeometry()) {
            anyWarpGeo = true;
         }
         if (effect.hasVolumetricVeil()) {
            anyVeilRequested = true;
         }
         if (effect.hasSceneModulate()) {
            anySceneModulate = true;
         }
      }
      boolean hasSkyPasses = !skyPasses.isEmpty() || hasCloudHoleWork;
      boolean hasHeavyMrt = !heavyPasses.isEmpty();
      boolean hasScenePasses = !scenePasses.isEmpty();
      boolean hasRippleWork = this.sceneStage.hasRippleWork();
      StellarisCutsceneController.FrameSnapshot cutsceneSnap =
         this.cutsceneAllowed() ? StellarisCutsceneController.INSTANCE.latestSnapshot() : null;
      boolean hasCutscene = cutsceneSnap != null && cutsceneSnap.active() && cutsceneSnap.opacity() > 0.002F;
      boolean hasLetterbox = cutsceneSnap != null && cutsceneSnap.active() && cutsceneSnap.letterboxAmount() > 0.002F;
      boolean hasDirectorStage = StellarisDirectorCamera.INSTANCE.isActive() && StellarisDirectorCamera.INSTANCE.stageFxAlpha() > 0.01F;
      if (!hasCutscene) {
         CinematicSkyPass.resetDiagnostics();
      }
      if (effects.isEmpty() && !hasBladeHdr && !hasParticles && !hasRibbons && !hasSkyPasses && !hasHeavyMrt && !hasScenePasses
         && !hasRippleWork && !hasCutscene && !hasLetterbox && !hasDirectorStage && !optics.hasScreenPost()) {
         this.gpuTimer.recordIdleFrame();
         return;
      }

      StellarisGlGuard guard = StellarisGlGuard.capture();
      RenderSystem.backupProjectionMatrix();
      PoseStack modelView = RenderSystem.getModelViewStack();
      modelView.pushPose();

      this.gpuTimer.beginFrame();
      try {
         FxPipeline.syncBlendCache();
         // 世界渲染目标跨帧复用，清屏和全屏通道必须覆盖整个目标。外部裁剪由 guard 还原。
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();

         this.frameState.resetForFrame(
            width, height, dtSeconds, this.frameCounter, depthTex,
            StellarisProceduralAssets.INSTANCE.blueNoiseTexture(),
            StellarisProceduralAssets.INSTANCE.blackbodyLutTexture(),
            StellarisProceduralAssets.INSTANCE.noise3dTexture(),
            StellarisProceduralAssets.INSTANCE.diskNoiseTexture(),
            StellarisProceduralAssets.INSTANCE.wingAtlasTexture()
         );

         // 阶段 0a：三轨自适应世界捕获（仅黑洞激活或 Step 8.2 过场 58t 预热时摊销刷新）
         if (captureReq != null && (!heavyPasses.isEmpty() || (hasCutscene && cutsceneSnap.opacity() >= 0.995F))) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.WORLD_CAPTURE);
            try {
               this.frameState.worldCaptureReady = StellarisWorldCapture.INSTANCE.update(frame, captureReq, spec);
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.WORLD_CAPTURE);
            }
         } else if (captureReq != null) {
            StellarisWorldCapture.INSTANCE.keepAlive();
         }

         // Step 8.2 满屏导演过场快速通道（零世界 GPU 开销直通光学后处理与 AgX 合成）
         if (hasCutscene && cutsceneSnap.opacity() >= 0.995F) {
            if (this.opticsStage.runFullCutsceneFastPath(
               this, this.frameState, frame, cutsceneSnap, spec, snap, optics, main
            )) {
               this.gpuTimer.endFrame();
               this.quality.recordFrameGpuMs(this.gpuTimer.smoothedTotalMs(), 0.0F, width, height);
               return;
            }
            hasCutscene = false;
         }

         // Step 9.1：开启诊断模式时初始化本帧细粒度子 Pass 计时槽（关闭态 0 开销）
         StellarisDiagnosticProfiler.beginFrame(width, height, this.quality.currentVeilScale());

         // 阶段 0b：GPU 1 帧预烘焙 RuneCache + 3D 物理圆管浮雕法阵
         if (allowRelief && !rawRelief.isEmpty()) {
            this.sceneStage.runReliefStage(this, this.frameState, frame, rawRelief, spec);
         }

         // 阶段 1 & 1b：主画面线性 HDR 摄入 + 单 Pass 硬件明暗同混焦散层
         this.geometryStage.runIngest(this, this.frameState, main);
         if (anySceneModulate) {
            this.geometryStage.runModulate(this, this.frameState, frame, modelView, spec, effects);
         }

         // 阶段 2a & 2c+ & 2b：原生几何 / 3D 导演舞台 / 共享 D24 / 刀身队列 → MRT-2 星海光幕 → 复用网格空间扭曲
         this.geometryStage.runGeometry(
            this, this.frameState, frame, modelView, spec, effects,
            anyBodyRequested, anyCustomGeo, anyVeilRequested, hasBladeHdr, hasDirectorStage
         );
         if (anyVeilRequested && this.veilPassesAllowed(spec)) {
            this.geometryStage.runVeil(this, this.frameState, frame, modelView, spec, effects);
         }
         if (anyWarpGeo) {
            this.geometryStage.runWarp(this, this.frameState, frame, modelView, spec, effects);
         }

         if (!this.frameState.drewSceneModulate && !this.frameState.hasBody && !this.frameState.hasHdrGeo()
            && !this.frameState.drewWarp && !hasParticles && !hasRibbons && !this.frameState.reliefRendered
            && !hasSkyPasses && !hasHeavyMrt && !hasScenePasses && !hasCutscene && !hasLetterbox && !optics.hasScreenPost()) {
            this.gpuTimer.endFrame();
            return;
         }

         // 阶段 2e / 3 / 4 / 4b / 4c / 4d：天空与体积云洞 → 重型 MRT 黑洞 → 场景改写 → 时间重投影 → 曲率波场 → 过场交叉融合
         if (hasSkyPasses) {
            this.sceneStage.runSkyAndCloudHole(this, this.frameState, frame, spec, skyPasses, hasCloudHoleWork);
         }
         if (hasHeavyMrt) {
            this.sceneStage.runHeavyMrt(this, this.frameState, frame, spec, heavyPasses, allowSky);
         }
         if (hasScenePasses) {
            this.sceneStage.runScenePasses(this, this.frameState, frame, spec, scenePasses);
         }
         this.sceneStage.runTemporal(this, this.frameState, frame, spec);
         this.sceneStage.runRipple(this, this.frameState, frame, spec);
         if (hasCutscene) {
            this.sceneStage.runCutsceneCrossfade(this, this.frameState, cutsceneSnap, spec);
         }

         // 阶段 4.5：TBO 万级粒子 + 3D 能量丝带（三重前后深度遮挡）
         if (hasParticles || hasRibbons) {
            this.geometryStage.runTboParticlesAndRibbons(
               this, this.frameState, frame, modelView, particles, ribbons, hasParticles, hasRibbons
            );
         }

         // 阶段 5a ~ 8：6 级四源泛光 → 变形星芒 → 耶稣光 → 自动曝光 → 两阶段 AgX 电影合成
         this.opticsStage.runOpticsAndComposite(
            this, this.frameState, frame, spec, snap, optics, hasCutscene, cutsceneSnap, main
         );

         this.gpuTimer.endFrame();
         if (StellarisDiagnosticProfiler.isEnabled()) {
            StellarisDiagnosticProfiler.endFrame(
               this.gpuTimer,
               spec.preset().name(),
               this.quality.currentHeavyScale(),
               this.quality.currentVeilScale(),
               width,
               height,
               effects.size(),
               StellarisManager.summarizeActiveEffects(),
               optics,
               this.frameState.hasBody,
               this.frameState.hasEffectHdr,
               this.frameState.hasSceneEmit,
               this.frameState.heavyRendered,
               this.frameState.reliefRendered,
               hasParticles,
               hasRibbons,
               this.frameState.hasBladeHdr,
               this.frameState.temporalRan,
               this.sceneStage.isTemporalHistoryValid(),
               this.frameState.temporalZones,
               this.frameState.rippleRan,
               this.sceneStage.rippleCooldownFrames(),
               hasCutscene,
               GammaBurstFx.lastNearestCameraDist(),
               GammaBurstFx.activeStrikeCount(),
               GammaBurstFx.activeBeamCount(),
               GammaBurstFx.lastLightningBoltCount(),
               GammaBurstFx.lastDustActiveCount(),
               GammaBurstFx.lastCraterActiveCount(),
               GammaBurstFx.lastPlumeActiveCount(),
               StarSeaVeilManager.INSTANCE.activePanelCount(),
               StarSeaVeilManager.INSTANCE.activeSwordCount()
            );
         }
         float scalableGpuMs = this.gpuTimer.smoothedMs(StellarisGpuTimer.Stage.RELIEF)
            + this.gpuTimer.smoothedMs(StellarisGpuTimer.Stage.VEIL)
            + this.gpuTimer.smoothedMs(StellarisGpuTimer.Stage.HEAVY_MRT);
         this.quality.recordFrameGpuMs(this.gpuTimer.smoothedTotalMs(), scalableGpuMs, width, height);
      } catch (Throwable throwable) {
         this.fail("render", throwable);
      } finally {
         BufferBuilder globalBuilder = Tesselator.getInstance().getBuilder();
         if (globalBuilder.building()) {
            BufferBuilder.RenderedBuffer stray = globalBuilder.endOrDiscardIfEmpty();
            if (stray != null) {
               stray.release();
            }
         }
         modelView.popPose();
         RenderSystem.applyModelViewMatrix();
         RenderSystem.restoreProjectionMatrix();
         guard.restore();
         main.bindWrite(true);
      }
   }

   void setCommonUniforms(ShaderInstance shader, FxFrame frame, int outW, int outH, StellarisQuality.Spec spec) {
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("InvView").set(frame.inverseView);
      shader.safeGetUniform("ViewProj").set(frame.viewProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)outW, (float)outH);
      shader.safeGetUniform("FrameMeta").set((float)(this.frameCounter & 4095), (float)spec.blackHoleSteps(), (float)spec.auroraLayers(), (float)spec.diskSubSamples());
   }

   /** 将 64³ 3D 体积噪声绑定到高纹理单元 GL_TEXTURE12 并设置可选 uniform {@code Noise3D}。 */
   public static void bindNoise3D(int programId, int noise3dTex) {
      if (noise3dTex == 0 || programId <= 0) {
         return;
      }
      int loc = GL20.glGetUniformLocation(programId, "Noise3D");
      if (loc >= 0) {
         GL13.glActiveTexture(GL13.GL_TEXTURE0 + NOISE3D_TEXTURE_UNIT);
         GL11.glBindTexture(GL12.GL_TEXTURE_3D, noise3dTex);
         GL20.glUniform1i(loc, NOISE3D_TEXTURE_UNIT);
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      }
   }

   /** 绑定可选高槽位 2D 纹理（unit ∈ [12..15]），若着色器未声明该 uniform 则 0 开销跳过。 */
   public static void bindOptional2D(int programId, String uniformName, int textureUnit, int textureId) {
      if (programId <= 0 || textureId == 0) {
         return;
      }
      int loc = GL20.glGetUniformLocation(programId, uniformName);
      if (loc >= 0) {
         GL13.glActiveTexture(GL13.GL_TEXTURE0 + textureUnit);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
         GL20.glUniform1i(loc, textureUnit);
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      }
   }

   /** 设置可选 vec4 uniform（不强制在 .json 中声明）。 */
   public static void setOptionalVec4(int programId, String uniformName, float x, float y, float z, float w) {
      if (programId <= 0) {
         return;
      }
      int loc = GL20.glGetUniformLocation(programId, uniformName);
      if (loc >= 0) {
         GL20.glUniform4f(loc, x, y, z, w);
      }
   }

   /** 上传 vec4[] 数组 uniform（兼容 NVIDIA/AMD/Intel 驱动的 baseName 与 baseName[0] 命名习惯）。 */
   public static void uploadVec4Array(int programId, String baseName, float[] values) {
      int loc = GL20.glGetUniformLocation(programId, baseName);
      if (loc < 0) {
         loc = GL20.glGetUniformLocation(programId, baseName + "[0]");
      }
      if (loc >= 0) {
         GL20.glUniform4fv(loc, values);
      }
   }

   private void ensureFullscreenVbo() {
      if (this.fullscreenVbo != null) {
         return;
      }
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

   public void drawFullscreen(
      ShaderInstance shader,
      @Nullable IntConsumer extraGlBinder,
      @Nullable StellarisPass.ScreenRect scissorRect,
      int targetW,
      int targetH
   ) {
      this.ensureFullscreenVbo();
      for (int i = 0; i < 12; i++) {
         shader.setSampler("Sampler" + i, RenderSystem.getShaderTexture(i));
      }
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(IDENTITY);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(IDENTITY);
      }

      boolean scissorApplied = false;
      if (scissorRect != null) {
         int x0 = Math.max(0, (int)Math.floor(scissorRect.minU() * targetW) - 2);
         int y0 = Math.max(0, (int)Math.floor(scissorRect.minV() * targetH) - 2);
         int x1 = Math.min(targetW, (int)Math.ceil(scissorRect.maxU() * targetW) + 2);
         int y1 = Math.min(targetH, (int)Math.ceil(scissorRect.maxV() * targetH) + 2);
         if (x1 <= x0 || y1 <= y0) {
            return;
         }
         GL11.glEnable(GL11.GL_SCISSOR_TEST);
         GL11.glScissor(x0, y0, x1 - x0, y1 - y0);
         scissorApplied = true;
      }

      boolean blendWasEnabled = GL11.glIsEnabled(GL11.GL_BLEND);
      this.fullscreenVbo.bind();
      shader.apply();
      if (!blendWasEnabled) {
         // 防止 Mojang ShaderInstance.apply() 按着色器 JSON 的 blend 块静默重开混合，
         // 导致全屏覆写 Pass（如 Alpha 承载 Doppler 的 Bloom 金字塔）在 alpha=0 处永久冻结旧帧残像
         RenderSystem.disableBlend();
      }
      try {
         if (extraGlBinder != null) {
            extraGlBinder.accept(shader.getId());
         }
         this.fullscreenVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         if (scissorApplied) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
         }
      }
   }

   public void drawWarmupDummy(ShaderInstance shader, int dummy2dTex) {
      int diskTex = StellarisProceduralAssets.INSTANCE.ready() ? StellarisProceduralAssets.INSTANCE.diskNoiseTexture() : dummy2dTex;
      int wingTex = StellarisProceduralAssets.INSTANCE.ready() ? StellarisProceduralAssets.INSTANCE.wingAtlasTexture() : dummy2dTex;
      this.drawFullscreen(shader, programId -> {
         bindNoise3D(programId, StellarisProceduralAssets.INSTANCE.noise3dTexture());
         bindOptional2D(programId, "SceneEmitTex", StellarisGlGuard.SCENE_EMIT_UNIT, dummy2dTex);
         bindOptional2D(programId, "PrevSceneEmit", StellarisGlGuard.RELIEF_COLOR_UNIT, dummy2dTex);
         bindOptional2D(programId, "ReliefColorTex", StellarisGlGuard.RELIEF_COLOR_UNIT, dummy2dTex);
         bindOptional2D(programId, "DiskNoiseTex", StellarisGlGuard.DISK_NOISE_UNIT, diskTex);
         bindOptional2D(programId, "WingAtlasTex", StellarisGlGuard.WING_ATLAS_UNIT, wingTex);
         bindOptional2D(programId, "ReliefMetaTex", StellarisGlGuard.RELIEF_META_UNIT, dummy2dTex);
         bindOptional2D(programId, "WorldCaptureTex", StellarisGlGuard.WORLD_CAPTURE_UNIT, dummy2dTex);
         setOptionalVec4(programId, "CaptureCenter", 0.0F, 0.0F, -12.0F, 64.0F);
         setOptionalVec4(programId, "CaptureMeta", 256.0F, 0.0F, 0.0F, 0.0F);
         setOptionalVec4(programId, "WarpParams", 0.0F, 0.0F, 0.0F, 0.0F);
         setOptionalVec4(programId, "ResolveParams", 0.0F, 0.0F, 0.0F, 0.0F);
         setOptionalVec4(programId, "RelightMeta", 0.0F, 0.0F, 0.0F, 0.0F);
      }, null, 1, 1);
   }

   private void fail(String stage, Throwable throwable) {
      this.failed = true;
      this.lastFailureSummary = stage + ": " + throwable.getClass().getSimpleName()
         + (throwable.getMessage() != null ? (" - " + throwable.getMessage()) : "");
      if (!this.loggedFailure) {
         this.loggedFailure = true;
         Annihilationblade.LOGGER.error("[Stellaris Engine] Disabled after error during {}; falling back until F3+T reload.", stage, throwable);
      }
   }

   public void release() {
      this.targets.destroyAll();
      StellarisWorldCapture.INSTANCE.destroy();
      StellarisCinemaTextures.INSTANCE.destroyGpu();
      StellarisTboShaders.INSTANCE.destroyGlObjects();
      StellarisBladeShellCache.INSTANCE.clear();
      StellarisBladeRenderTypes.clearCaches();
      StellarisBladeRenderQueue.clearVboCache();
      StellarisBladeRenderQueue.beginWorldFrame();
      StellarisHandPostPass.INSTANCE.release();
      LiquidGlassTooltipPass.INSTANCE.release();
      ModernUiInscriptionAtlas.INSTANCE.destroy();
      StellarisGuiHaloRenderer.destroy();
      StellarisLightningRenderer.destroy();
      CurvatureDomainFx.destroySharedBuffers();
      StellarisGravityFunnelRenderer.destroy();
      StellarisCurvatureCageRenderer.destroy();
      StellarisCurvatureGhostRenderer.destroy();
      StellarisCurvatureShockwaveRenderer.destroy();
      StellarisVacuumBubbleRenderer.destroy();
      this.resetTemporalHistory();
      this.resetRippleSim();
      this.resetCloudHistory();
      StellarisShadowProxy.INSTANCE.clear();
      this.gpuTimer.destroy();
      StellarisDiagnosticProfiler.destroy();
      this.warmup.destroy();
      this.autoExposure.reset();
      this.impactSequencer.resetSession();
      this.lastFrameNs = 0L;
      if (this.fullscreenVbo != null) {
         RenderSystem.assertOnRenderThread();
         this.fullscreenVbo.close();
         this.fullscreenVbo = null;
      }
   }
}
