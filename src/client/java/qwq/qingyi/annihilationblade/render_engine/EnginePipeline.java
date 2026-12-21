package qwq.qingyi.annihilationblade.render_engine;

import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.render_engine.gl.FxCompat;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.gl.DiagnosticProfiler;
import qwq.qingyi.annihilationblade.render_engine.gl.SharedDepthProvider;
import qwq.qingyi.annihilationblade.render_engine.optics.AutoExposure;
import qwq.qingyi.annihilationblade.render_engine.optics.ImpactFrameSequencer;
import qwq.qingyi.annihilationblade.render_engine.optics.OpticsState;
import qwq.qingyi.annihilationblade.render_engine.particles.GpuParticles;
import qwq.qingyi.annihilationblade.render_engine.particles.RibbonParticles;
import qwq.qingyi.annihilationblade.render_engine.particles.TboShaders;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

import qwq.qingyi.annihilationblade.render_engine.capture.CinemaTextures;
import qwq.qingyi.annihilationblade.render_engine.capture.ProceduralAssets;
import qwq.qingyi.annihilationblade.render_engine.capture.WorldCapture;
import qwq.qingyi.annihilationblade.render_engine.gl.SkyRenderBudget;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gl.GpuTimer;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineQuality;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.ShaderWarmup;
import qwq.qingyi.annihilationblade.render_engine.target.ReliefArray;
import qwq.qingyi.annihilationblade.render_engine.target.ShadowProxy;
import qwq.qingyi.annihilationblade.render_engine.target.EngineTargets;
/**
 * 星穹渲染引擎（Stellaris Engine）主帧图管线顶层编排器（架构分层解耦版）。
 * <p>
 * 负责维护全局状态、帧级请求收集、降级开关与公共 OpenGL 辅助，各阶段实际执行分别委托给：
 * <ul>
 *   <li>{@link EnginePipelineGeometryStage}：Stage 1 / 1b / 2a / 2c+ Veil / 2b Warp / 4.5 TBO 粒子与丝带；</li>
 *   <li>{@link EnginePipelineSceneStage}：Stage 0b Relief / 2e Sky+CloudHole / 3 Heavy MRT / 4 Scene / 4b Temporal / 4c Ripple / 4d Cutscene；</li>
 *   <li>{@link EnginePipelineOpticsStage}：Stage 5a Bloom / 5b Streak / 6 God Rays / 7 Exposure / 8 AgX Composite 及满屏过场快速通道。</li>
 * </ul>
 */
public final class EnginePipeline {
   /** + → 统一渲染上下文：将已摄入的线性场景图、共享深度、浮雕元数据、硬件自遮挡 D24、 世界环境图集及 5 项程序化 GPU 纹理透传给自定义几何与扭曲通道。 */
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
      boolean worldCaptureReady,
      int worldCaptureTex,
      float worldCaptureFaceSize,
      double worldCaptureCenterX,
      double worldCaptureCenterY,
      double worldCaptureCenterZ,
      EngineQuality.Spec quality,
      int frameCounter
   ) {
   }

   public static final EnginePipeline INSTANCE = new EnginePipeline();
   /** 3D 体积噪声固定绑定的高纹理单元 GL_TEXTURE12。 */
   public static final int NOISE3D_TEXTURE_UNIT = GlGuard.NOISE3D_UNIT;

   private static final Matrix4f IDENTITY = new Matrix4f();
   /** 可选 Modern UI 黑洞内部 3D 铭文图集提供者（由 Phase 6 Modern UI 模块按需注册，默认零开销空实现）。 */
   public interface InscriptionAtlasProvider {
      int ensureBakedTexture(boolean allowInterior);
      void onResourceReload();
      void destroy();
   }

   @Nullable
   private static volatile SharedDepthProvider sharedDepthProvider;
   @Nullable
   private static volatile InscriptionAtlasProvider inscriptionAtlasProvider;

   public static void registerInscriptionAtlasProvider(@Nullable InscriptionAtlasProvider provider) {
      inscriptionAtlasProvider = provider;
   }

   public static int ensureInscriptionAtlasTexture(boolean allowInterior) {
      InscriptionAtlasProvider provider = inscriptionAtlasProvider;
      return provider == null ? 0 : provider.ensureBakedTexture(allowInterior);
   }

   public static void registerSharedDepthProvider(@Nullable SharedDepthProvider provider) {
      sharedDepthProvider = provider;
   }

   public static int ensureSharedDepthTexture() {
      SharedDepthProvider provider = sharedDepthProvider;
      return provider == null ? 0 : provider.ensureSharedDepthTexture();
   }

   @Nullable
   public static EngineShaderProgram depthCopyShader() {
      SharedDepthProvider provider = sharedDepthProvider;
      return provider == null ? null : provider.depthCopyShader();
   }

   private final EngineTargets targets = new EngineTargets();
   private final EngineQuality quality = new EngineQuality();
   private final GpuTimer gpuTimer = new GpuTimer();
   private final ShaderWarmup warmup = new ShaderWarmup();
   private final AutoExposure autoExposure = new AutoExposure();
   private final ImpactFrameSequencer impactSequencer = new ImpactFrameSequencer();

   private final EnginePipelineFrameState frameState = new EnginePipelineFrameState();
   private final EnginePipelineGeometryStage geometryStage = new EnginePipelineGeometryStage();
   private final EnginePipelineSceneStage sceneStage = new EnginePipelineSceneStage();
   private final EnginePipelineOpticsStage opticsStage = new EnginePipelineOpticsStage();

   private EngineVertexBuffer fullscreenVbo;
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

   private EnginePipeline() {
   }

   public EngineQuality quality() {
      return this.quality;
   }

   public GpuTimer gpuTimer() {
      return this.gpuTimer;
   }

   public ShaderWarmup warmup() {
      return this.warmup;
   }

   public ImpactFrameSequencer impactSequencer() {
      return this.impactSequencer;
   }

   public EngineTargets targets() {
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
      EngineConfigSnapshot snap = EngineConfigSnapshot.current();
      if (this.cutsceneDegraded || !snap.rendererEnabled()) {
         return false;
      }
      for (RenderModule module : EngineManager.modules()) {
         RenderModule.CutsceneCapability cap = module.cutsceneCapability();
         if (cap != null && cap.isCutsceneShaderReady()) {
            return true;
         }
      }
      return EngineShaders.cutsceneAnyReady();
   }

   public void resetCloudHistory() {
      this.sceneStage.resetCloudHistory();
   }

   public boolean cloudHoleAllowed(EngineQuality.Spec spec) {
      EngineConfigSnapshot snap = EngineConfigSnapshot.current();
      if (this.cloudDegraded || !snap.celestialNebulaDomeEnabled() || !snap.volumetricEnabled() || spec.cloudHoleSteps() <= 0 || !EngineShaders.cloudHoleReady()) {
         return false;
      }
      return !FxCompat.shaderPackActive() || !snap.disableHeavyPassesWithShaderPack();
   }

   public boolean skyDomeAllowed(EngineQuality.Spec spec) {
      EngineConfigSnapshot snap = EngineConfigSnapshot.current();
      if (this.skyDegraded || !snap.celestialNebulaDomeEnabled() || !snap.volumetricEnabled() || spec.domeSteps() <= 0 || !EngineShaders.celestialDomeReady()) {
         return false;
      }
      return !FxCompat.shaderPackActive() || !snap.disableHeavyPassesWithShaderPack();
   }

   public boolean veilPassesAllowed(EngineQuality.Spec spec) {
      EngineConfigSnapshot snap = EngineConfigSnapshot.current();
      return !this.veilDegraded && snap.starSeaVeilEnabled() && spec.veilSteps() > 0 && EngineShaders.veilReady();
   }

   public boolean active() {
      EngineConfigSnapshot snap = EngineConfigSnapshot.current();
      if (this.failed || !snap.rendererEnabled() || !EngineShaders.coreReady()) {
         return false;
      }
      if (this.quality.effectiveSpec().preset() == ModConfig.StellarisQualityPreset.FALLBACK) {
         return false;
      }
      return !FxCompat.shaderPackActive() || snap.withShaderPack();
   }

   public boolean heavyPassesAllowed(EngineQuality.Spec spec) {
      EngineConfigSnapshot snap = EngineConfigSnapshot.current();
      if (this.heavyDegraded || !spec.heavyEnabled() || !EngineShaders.mrtReady() || !snap.volumetricEnabled()) {
         return false;
      }
      return !FxCompat.shaderPackActive() || !snap.disableHeavyPassesWithShaderPack();
   }

   public boolean reliefPassesAllowed(EngineQuality.Spec spec) {
      EngineConfigSnapshot snap = EngineConfigSnapshot.current();
      if (this.reliefDegraded || !snap.relief3dEnabled() || !spec.heavyEnabled() || !EngineShaders.reliefReady()) {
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
      WorldCapture.INSTANCE.resetDiagnostics();
      ProceduralAssets.INSTANCE.resetFailure();
      CinemaTextures.INSTANCE.destroyGpu();
      CinemaTextures.INSTANCE.startBackgroundPreload();
      HandPostPass.INSTANCE.onShadersReloaded();
      InscriptionAtlasProvider inscription = inscriptionAtlasProvider;
      if (inscription != null) {
         inscription.onResourceReload();
      }
      qwq.qingyi.annihilationblade.render_engine.audio.AudioEngine.onResourceReload();
      for (RenderModule module : EngineManager.modules()) {
         module.onShadersReloaded();
      }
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
      WorldCapture.INSTANCE.resetDiagnostics();
      for (RenderModule module : EngineManager.modules()) {
         module.onShadersReloaded();
      }
   }

   public void tickWarmupIfIdle() {
      EngineConfigSnapshot.refresh();
      if (!this.failed && !this.warmup.isCompleted() && this.active()) {
         this.warmup.step(this);
      }
   }

   public void render(
      FxFrame frame,
      List<EngineEffect> effects,
      OpticsState optics,
      GpuParticles particles,
      RibbonParticles ribbons
   ) {
      EngineConfigSnapshot snap = EngineConfigSnapshot.refresh();
      if (!this.active()) {
         this.gpuTimer.recordIdleFrame();
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      RenderTarget main = mc.getMainRenderTarget();
      int width = Math.max(1, main.width);
      int height = Math.max(1, main.height);

      int depthTex = ensureSharedDepthTexture();
      if (depthTex <= 0) {
         return;
      }
      if (!ProceduralAssets.INSTANCE.ensureUploaded()) {
         return;
      }

      long nowNs = System.nanoTime();
      float dtSeconds = this.lastFrameNs == 0L ? (1.0F / 60.0F) : Math.max(1.0E-4F, Math.min(0.1F, (nowNs - this.lastFrameNs) / 1.0E9F));
      this.lastFrameNs = nowNs;
      this.frameCounter++;

      EngineQuality.Spec spec = this.quality.effectiveSpec();
      SkyRenderBudget.updateFrame(frame.camera, effects);
      boolean allowHeavy = this.heavyPassesAllowed(spec);
      boolean allowRelief = this.reliefPassesAllowed(spec);
      boolean allowSky = this.skyDomeAllowed(spec);
      boolean allowCloudHole = this.cloudHoleAllowed(spec);

      // 提前收集三轨世界捕获请求（优先级：主黑洞 HEAVY_MRT > 过场预热 > 常驻镜面折射）、3D 浮雕法阵、天空穹顶/云洞请求、全屏场景 Pass 与 3D 丝带
      WorldCapture.Request captureReq = null;
      WorldCapture.Request prewarmCaptureReq = null;
      WorldCapture.Request ambientCaptureReq = null;
      double bestPrewarmScore = Double.MAX_VALUE;
      double bestAmbientScore = Double.MAX_VALUE;
      EnginePass primaryHeavyPass = null;
      double bestHeavyScore = Double.MAX_VALUE;
      List<ReliefArray> rawRelief = new ArrayList<>();
      List<EnginePass> rawPasses = new ArrayList<>();
      List<EnginePass> effectPasses = new ArrayList<>(4);
      this.sceneStage.skyReq.reset();
      this.sceneStage.temporalReq.reset();
      this.sceneStage.rippleReq.reset();
      ribbons.resetFrame();
      for (EngineEffect effect : effects) {
         double fxPenalty = effect.isCancelling() ? 9.0 : 1.0;
         WorldCapture.Request fxCaptureReq = allowHeavy ? effect.worldCaptureRequest(frame, spec) : null;
         if (fxCaptureReq != null) {
            double reqScore = fxCaptureReq.center().distanceToSqr(frame.camera) * fxPenalty;
            if (fxCaptureReq.ambientMirror()) {
               if (reqScore < bestAmbientScore) {
                  bestAmbientScore = reqScore;
                  ambientCaptureReq = fxCaptureReq;
               }
            } else if (reqScore < bestPrewarmScore) {
               bestPrewarmScore = reqScore;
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
            EnginePass pass = effectPasses.get(pIdx);
            if (pass.kind() == EnginePass.Kind.HEAVY_MRT) {
               if (allowHeavy && pass.shader().get() != null && (pass.scissorRect() == null || !pass.scissorRect().empty())) {
                  Vec3 anchor = (fxCaptureReq != null && !fxCaptureReq.ambientMirror()) ? fxCaptureReq.center() : effect.focus();
                  double score = anchor.distanceToSqr(frame.camera) * fxPenalty;
                  if (score < bestHeavyScore) {
                     bestHeavyScore = score;
                     primaryHeavyPass = pass;
                     captureReq = (fxCaptureReq != null && !fxCaptureReq.ambientMirror()) ? fxCaptureReq : null;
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
      if (captureReq == null && ambientCaptureReq != null) {
         captureReq = ambientCaptureReq;
      }

      List<EnginePass> skyPasses = new ArrayList<>();
      if (allowSky && this.sceneStage.skyReq.hasDomeWork()) {
         for (RenderModule module : EngineManager.modules()) {
            RenderModule.SkyCapability skyCap = module.skyCapability();
            if (skyCap == null) {
               continue;
            }
            EnginePass unifiedDomePass = skyCap.buildSkyDomePass(frame, spec, this.sceneStage.skyReq);
            if (unifiedDomePass != null) {
               skyPasses.add(unifiedDomePass);
            }
         }
      } else {
         for (RenderModule module : EngineManager.modules()) {
            RenderModule.SkyCapability skyCap = module.skyCapability();
            if (skyCap != null) {
               skyCap.resetSkyDiagnostics();
            }
         }
      }
      boolean hasCloudHoleWork = allowCloudHole && this.sceneStage.skyReq.hasCloudHoleWork();
      if (!hasCloudHoleWork) {
         for (RenderModule module : EngineManager.modules()) {
            RenderModule.SkyCapability skyCap = module.skyCapability();
            if (skyCap != null) {
               skyCap.resetSkyDiagnostics();
            }
         }
      }

      List<EnginePass> heavyPasses = new ArrayList<>(1);
      if (primaryHeavyPass != null) {
         heavyPasses.add(primaryHeavyPass);
      }
      List<EnginePass> scenePasses = new ArrayList<>();
      for (EnginePass pass : rawPasses) {
         if (pass.shader().get() == null) {
            continue;
         }
         if (pass.kind() == EnginePass.Kind.SKY) {
            if (allowSky) {
               skyPasses.add(pass);
            }
         } else {
            scenePasses.add(pass);
         }
      }

      boolean hasParticles = !particles.isEmpty() && (TboShaders.INSTANCE.isReady() || EngineShaders.particle != null);
      boolean hasRibbons = !ribbons.isEmpty();
      boolean hasBladeHdr = false;
      for (RenderModule module : EngineManager.modules()) {
         RenderModule.HandHdrCapability handCap = module.handHdrCapability();
         if (handCap != null && handCap.hasPendingHandHdr()) {
            hasBladeHdr = true;
            break;
         }
      }
      boolean anyCustomGeo = false;
      boolean anyWarpGeo = false;
      boolean anyBodyRequested = false;
      boolean anyVeilRequested = false;
      boolean anySceneModulate = false;
      for (EngineEffect effect : effects) {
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
      EngineCutsceneBridge.CutsceneSnapshot cutsceneSnap = null;
      RenderModule.CutsceneCapability activeCutsceneCap = null;
      long bestCutsceneOrder = Long.MIN_VALUE;
      boolean hasDirectorStage = false;
      boolean hasDirectorCustomStage = false;
      if (this.cutsceneAllowed()) {
         for (RenderModule module : EngineManager.modules()) {
            RenderModule.CutsceneCapability cutsceneCap = module.cutsceneCapability();
            if (cutsceneCap == null || !cutsceneCap.isCutsceneShaderReady()) {
               continue;
            }
            EngineCutsceneBridge.CutsceneSnapshot snapCandidate = cutsceneCap.latestCutsceneSnapshot();
            if (snapCandidate != null && snapCandidate.active()) {
               long order = cutsceneCap.cutsceneActivationOrder();
               if (cutsceneSnap == null || order >= bestCutsceneOrder) {
                  cutsceneSnap = snapCandidate;
                  activeCutsceneCap = cutsceneCap;
                  bestCutsceneOrder = order;
               }
            }
         }
      }
      for (RenderModule module : EngineManager.modules()) {
         RenderModule.CutsceneCapability cutsceneCap = module.cutsceneCapability();
         if (cutsceneCap != null) {
            if (cutsceneCap.hasCutsceneStageFx()) {
               hasDirectorStage = true;
            }
            if (cutsceneCap.hasCutsceneStageCustomFx()) {
               hasDirectorCustomStage = true;
            }
         }
      }
      boolean hasCutscene = cutsceneSnap != null && activeCutsceneCap != null && cutsceneSnap.active() && cutsceneSnap.opacity() > 0.002F;
      boolean hasLetterbox = cutsceneSnap != null && activeCutsceneCap != null && cutsceneSnap.active() && cutsceneSnap.letterboxAmount() > 0.002F;
      if (!hasCutscene) {
         for (RenderModule module : EngineManager.modules()) {
            RenderModule.SkyCapability skyCap = module.skyCapability();
            if (skyCap != null) {
               skyCap.resetSkyDiagnostics();
            }
         }
      }
      if (effects.isEmpty() && !hasBladeHdr && !hasParticles && !hasRibbons && !hasSkyPasses && !hasHeavyMrt && !hasScenePasses
         && !hasRippleWork && !hasCutscene && !hasLetterbox && !hasDirectorStage && !hasDirectorCustomStage && !optics.hasScreenPost()) {
         this.gpuTimer.recordIdleFrame();
         return;
      }

      GlGuard guard = GlGuard.capture();
      EngineGlState.backupProjectionMatrix();
      Matrix4fStack modelView = RenderSystem.getModelViewStack();
      modelView.pushMatrix();

      this.gpuTimer.beginFrame();
      try {
         GlGuard.syncBlendCache();
         // 世界渲染目标跨帧复用，清屏和全屏通道必须覆盖整个目标。外部裁剪由 guard 还原。
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
         EngineGlState.disableDepthTest();
         EngineGlState.depthMask(false);
         EngineGlState.disableCull();

         this.frameState.resetForFrame(
            width, height, dtSeconds, this.frameCounter, depthTex,
            ProceduralAssets.INSTANCE.blueNoiseTexture(),
            ProceduralAssets.INSTANCE.blackbodyLutTexture(),
            ProceduralAssets.INSTANCE.noise3dTexture(),
            ProceduralAssets.INSTANCE.diskNoiseTexture(),
            ProceduralAssets.INSTANCE.wingAtlasTexture()
         );

         // 阶段 0a：三轨自适应世界捕获（主黑洞激活、 常驻镜面折射、实景导演舞台或过场预热时按预算摊销刷新）
         if (captureReq != null && (!heavyPasses.isEmpty() || captureReq.ambientMirror() || hasDirectorCustomStage || hasCutscene)) {
            this.gpuTimer.begin(GpuTimer.Stage.WORLD_CAPTURE);
            try {
               this.frameState.worldCaptureReady = WorldCapture.INSTANCE.update(frame, captureReq, spec);
            } finally {
               this.gpuTimer.end(GpuTimer.Stage.WORLD_CAPTURE);
            }
         } else if (captureReq != null) {
            WorldCapture.INSTANCE.keepAlive();
         }

         // 满屏导演过场快速通道（零世界 GPU 开销直通光学后处理与 AgX 合成）
         if (hasCutscene && cutsceneSnap.opacity() >= 0.995F) {
            if (this.opticsStage.runFullCutsceneFastPath(
               this, this.frameState, frame, activeCutsceneCap, cutsceneSnap, spec, snap, optics, main
            )) {
               this.gpuTimer.endFrame();
               this.quality.recordFrameGpuMs(this.gpuTimer.smoothedTotalMs(), 0.0F, width, height);
               return;
            }
            hasCutscene = false;
         }

         // 开启诊断模式时初始化本帧细粒度子 Pass 计时槽（关闭态 0 开销）
         DiagnosticProfiler.beginFrame(width, height, this.quality.currentVeilScale());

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
            anyBodyRequested, anyCustomGeo, anyVeilRequested, hasBladeHdr, hasDirectorStage, hasDirectorCustomStage
         );
         if (anyVeilRequested && this.veilPassesAllowed(spec)) {
            this.geometryStage.runVeil(this, this.frameState, frame, modelView, spec, effects);
         }
         if (anyWarpGeo || hasDirectorCustomStage) {
            this.geometryStage.runWarp(this, this.frameState, frame, modelView, spec, effects, hasDirectorCustomStage);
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
            this.sceneStage.runCutsceneCrossfade(this, this.frameState, activeCutsceneCap, cutsceneSnap, spec);
         }

         // 阶段 4.5：TBO 万级粒子 + 3D 能量丝带（三重前后深度遮挡）
         if (hasParticles || hasRibbons) {
            this.geometryStage.runTboParticlesAndRibbons(
               this, this.frameState, frame, modelView, particles, ribbons, hasParticles, hasRibbons
            );
         }

         // 阶段 5a ~ 8：6 级四源泛光 → 变形星芒 → 耶稣光 → 自动曝光 → 两阶段 AgX 电影合成
         this.opticsStage.runOpticsAndComposite(
            this, this.frameState, frame, spec, snap, optics, hasCutscene, activeCutsceneCap, cutsceneSnap, main
         );

         this.gpuTimer.endFrame();
         if (DiagnosticProfiler.isEnabled()) {
            float[] nearestDist = new float[]{Float.POSITIVE_INFINITY};
            int[] profStats = new int[8];
            for (RenderModule module : EngineManager.modules()) {
               RenderModule.ProfilerCapability profCap = module.profilerCapability();
               if (profCap != null) {
                  profCap.collectProfilerStats(nearestDist, profStats);
               }
            }
            DiagnosticProfiler.endFrame(
               this.gpuTimer,
               spec.preset().name(),
               this.quality.currentHeavyScale(),
               this.quality.currentVeilScale(),
               width,
               height,
               effects.size(),
               EngineManager.summarizeActiveEffects(),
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
               nearestDist[0],
               profStats[0],
               profStats[1],
               profStats[2],
               profStats[3],
               profStats[4],
               profStats[5],
               profStats[6],
               profStats[7]
            );
         }
         float scalableGpuMs = this.gpuTimer.smoothedMs(GpuTimer.Stage.RELIEF)
            + this.gpuTimer.smoothedMs(GpuTimer.Stage.VEIL)
            + this.gpuTimer.smoothedMs(GpuTimer.Stage.HEAVY_MRT);
         this.quality.recordFrameGpuMs(this.gpuTimer.smoothedTotalMs(), scalableGpuMs, width, height);
      } catch (Throwable throwable) {
         this.fail("render", throwable);
      } finally {
         // 26.1.2 Tesselator allocates per-mesh ByteBufferBuilder; no clear() needed
         modelView.popMatrix();
         EngineGlState.applyModelViewMatrix();
         EngineGlState.restoreProjectionMatrix();
         guard.restore();
         EngineGlBackend.bindTargetWrite(main, true);
      }
   }

   void setCommonUniforms(EngineShaderProgram shader, FxFrame frame, int outW, int outH, EngineQuality.Spec spec) {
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
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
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
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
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
      EngineVertexBuffer vbo = new EngineVertexBuffer();
      BufferBuilder builder = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION);
      builder.addVertex(-1.0F, -1.0F, 0.0F);
      builder.addVertex(3.0F, -1.0F, 0.0F);
      builder.addVertex(-1.0F, 3.0F, 0.0F);
      vbo.bind();
      vbo.upload(builder.buildOrThrow());
      EngineVertexBuffer.unbind();
      this.fullscreenVbo = vbo;
   }

   public void drawFullscreen(
      EngineShaderProgram shader,
      @Nullable IntConsumer extraGlBinder,
      @Nullable EnginePass.ScreenRect scissorRect,
      int targetW,
      int targetH
   ) {
      this.ensureFullscreenVbo();
      for (int i = 0; i < 12; i++) {
         shader.setSampler("Sampler" + i, EngineGlState.getShaderTexture(i));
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
         // 防止 Mojang EngineShaderProgram.apply 按着色器 JSON 的 blend 块静默重开混合，
         // 导致全屏覆写 Pass（如 Alpha 承载 Doppler 的 Bloom 金字塔）在 alpha=0 处永久冻结旧帧残像
         EngineGlState.disableBlend();
      }
      try {
         if (extraGlBinder != null) {
            extraGlBinder.accept(shader.getId());
         }
         this.fullscreenVbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         EngineVertexBuffer.unbind();
         if (scissorApplied) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
         }
      }
   }

   public void drawWarmupDummy(EngineShaderProgram shader, int dummy2dTex) {
      int diskTex = ProceduralAssets.INSTANCE.ready() ? ProceduralAssets.INSTANCE.diskNoiseTexture() : dummy2dTex;
      int wingTex = ProceduralAssets.INSTANCE.ready() ? ProceduralAssets.INSTANCE.wingAtlasTexture() : dummy2dTex;
      this.drawFullscreen(shader, programId -> {
         bindNoise3D(programId, ProceduralAssets.INSTANCE.noise3dTexture());
         bindOptional2D(programId, "SceneEmitTex", GlGuard.SCENE_EMIT_UNIT, dummy2dTex);
         bindOptional2D(programId, "PrevSceneEmit", GlGuard.RELIEF_COLOR_UNIT, dummy2dTex);
         bindOptional2D(programId, "ReliefColorTex", GlGuard.RELIEF_COLOR_UNIT, dummy2dTex);
         bindOptional2D(programId, "DiskNoiseTex", GlGuard.DISK_NOISE_UNIT, diskTex);
         bindOptional2D(programId, "WingAtlasTex", GlGuard.WING_ATLAS_UNIT, wingTex);
         bindOptional2D(programId, "ReliefMetaTex", GlGuard.RELIEF_META_UNIT, dummy2dTex);
         bindOptional2D(programId, "WorldCaptureTex", GlGuard.WORLD_CAPTURE_UNIT, dummy2dTex);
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
         AnnihilationBladeex.LOGGER.error("[Stellaris Engine] Disabled after error during {}; falling back until F3+T reload.", stage, throwable);
      }
   }

   public void release() {
      this.targets.destroyAll();
      WorldCapture.INSTANCE.destroy();
      CinemaTextures.INSTANCE.destroyGpu();
      TboShaders.INSTANCE.destroyGlObjects();
      HandPostPass.INSTANCE.release();
      InscriptionAtlasProvider inscription = inscriptionAtlasProvider;
      if (inscription != null) {
         inscription.destroy();
      }
      for (RenderModule module : EngineManager.modules()) {
         module.onDestroyGpuResources();
      }
      this.resetTemporalHistory();
      this.resetRippleSim();
      this.resetCloudHistory();
      ShadowProxy.INSTANCE.clear();
      this.gpuTimer.destroy();
      DiagnosticProfiler.destroy();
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
