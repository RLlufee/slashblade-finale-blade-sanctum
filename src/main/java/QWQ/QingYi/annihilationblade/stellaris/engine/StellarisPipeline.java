package QWQ.QingYi.annihilationblade.stellaris.engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render.client.core.FxCompat;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.geometry.FxGeometry;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxTarget;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisBladeRenderQueue;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisBladeRenderTypes;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisBladeShellCache;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisGuiHaloRenderer;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.optics.AutoExposure;
import QWQ.QingYi.annihilationblade.stellaris.optics.HoldFrame;
import QWQ.QingYi.annihilationblade.stellaris.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisTboShaders;
import QWQ.QingYi.annihilationblade.stellaris.ui.LiquidGlassTooltipPass;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;

/**
 * 星穹渲染引擎（Stellaris Engine）主帧图管线（Step 1.6 终极升格版）。
 * <p>
 * 完整 9 阶段帧图顺序：
 * <ol>
 *   <li><b>RuneCache + ReliefPass</b>：GPU 1 帧预烘焙 2048²/4096² 星穹浑天距离场 + 8 座 3D 物理圆管浮雕法阵步进，输出 {@code ReliefColor} + {@code ReliefMeta}；</li>
 *   <li><b>Geometry + TBO Particles + TBO Ribbons</b>：暗部本体层 + 全分辨率线性 HDR 几何 + 万级 GPU 实例化 5 形态粒子与 3D 能量丝带，全部自动接入 {@code ReliefMeta} 真实穿孔遮挡；</li>
 *   <li><b>Scene Ingest</b>：主画面精确 IEC 线性 HDR 摄入 {@code sceneA.colorTex} 并清零 {@code sceneA.emitTex}；</li>
 *   <li><b>Heavy MRT</b>：零重建动态分辨率 3 附件重型 MRT（如 2D 共面 Binet RK4 史瓦西黑洞），可读 {@code Noise3D} + {@code ReliefMeta}；</li>
 *   <li><b>Scene Rewrite (Dual Output)</b>：全分辨率线性 HDR 场景改写乒乓（{@code outColor + outEmit}），让夺夜亮星、极光、遥测、熔融裂纹与虫洞环正式进入泛光与星芒；</li>
 *   <li><b>Bloom (4-source) + Anamorphic Streak (4-source)</b>：同步吸收 {@code hdrGeo + heavyEmit + reliefColor + sceneEmit}；</li>
 *   <li><b>God Rays (Depth + Relief Occluded)</b>：连续平滑世界深度 + 3D 浮雕法阵管壁遮挡的物理耶稣光；</li>
 *   <li><b>Async Auto Exposure</b>：基准 1.0 全 GPU 1×1 异步防过曝测光（开/关泛光 4 源一致）；</li>
 *   <li><b>Two-Stage AgX Filmic Composite + Full Hold-Frame Capture</b>：斜坡自适应双边升采样、Heavy×Relief 前后真深度互穿、AgX 色调映射，以及完整预合成 Hold-Frame 捕获。</li>
 * </ol>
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
   private static final ResourceLocation FLOW_NOISE = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "textures/fx/fx_flow_noise.png");

   private final StellarisTargets targets = new StellarisTargets();
   private final StellarisQuality quality = new StellarisQuality();
   private final StellarisGpuTimer gpuTimer = new StellarisGpuTimer();
   private final StellarisWarmup warmup = new StellarisWarmup();
   private final AutoExposure autoExposure = new AutoExposure();
   private final HoldFrame holdFrame = new HoldFrame();
   private final ImpactFrameSequencer impactSequencer = new ImpactFrameSequencer();

   // 复用 3D 浮雕法阵 uniform 上传缓冲（零 GC）
   private final float[] reliefCenterRadius = new float[StellarisReliefArray.MAX_ARRAYS * 4];
   private final float[] reliefNormalSpin = new float[StellarisReliefArray.MAX_ARRAYS * 4];
   private final float[] reliefMotion = new float[StellarisReliefArray.MAX_ARRAYS * 4];
   private final float[] reliefColor = new float[StellarisReliefArray.MAX_ARRAYS * 4];
   private final float[] reliefViewBounds = new float[StellarisReliefArray.MAX_ARRAYS * 4];
   private final float[] reliefFade = new float[StellarisReliefArray.MAX_ARRAYS * 4];

   // Step 6.2：Stage 4b 局部历史帧时间重投影状态与零 GC 上传缓冲
   private final StellarisTemporalRequest temporalReq = new StellarisTemporalRequest();
   private final float[] temporalZonePosRad = new float[StellarisTemporalRequest.MAX_ZONES * 4];
   private final float[] temporalZoneMeta = new float[StellarisTemporalRequest.MAX_ZONES * 4];
   private final Matrix4f prevViewProj = new Matrix4f();
   private double prevCamX;
   private double prevCamY;
   private double prevCamZ;
   private boolean temporalHistoryValid;
   private boolean temporalReadA = true;
   private int lastTemporalFrame = -999;
   private int lastTemporalWidth;
   private int lastTemporalHeight;

   // Step 6.3：Stage 4c GPU 2D Verlet 物理曲率波纹求解器状态（零活跃能量自动休眠 0 开销）
   private final StellarisRippleRequest rippleReq = new StellarisRippleRequest();
   private final float[] rippleImpulseUvRad = new float[StellarisRippleRequest.MAX_IMPULSES * 4];
   private final float[] rippleRingScreen = new float[StellarisRippleRequest.MAX_ANALYTIC_RINGS * 4];
   private final float[] rippleRingMeta = new float[StellarisRippleRequest.MAX_ANALYTIC_RINGS * 4];
   private final Matrix4f prevRippleViewProj = new Matrix4f();
   private boolean rippleHistoryValid;
   private boolean rippleReadA = true;
   private int rippleCooldownFrames;
   private float rippleStepAccum;
   private int lastRippleW;
   private int lastRippleH;
   private int lastRippleFrame = -999;

   // Step 7.1：Stage 2e SKY 统一天空请求聚合器与 1/2 分辨率 2×2 棋盘 Beer-Powder 体积云洞时域重投影状态
   private final StellarisSkyRequest skyReq = new StellarisSkyRequest();
   private final Matrix4f prevCloudViewProj = new Matrix4f();
   private double prevCloudCamX;
   private double prevCloudCamY;
   private double prevCloudCamZ;
   private boolean cloudHistoryValid;
   private boolean cloudReadA = true;
   private int lastCloudFrame = -999;
   private int lastCloudW;
   private int lastCloudH;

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

   public HoldFrame holdFrame() {
      return this.holdFrame;
   }

   public StellarisTargets targets() {
      return this.targets;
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

   public boolean cutsceneAllowed() {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      return !this.cutsceneDegraded
         && snap.rendererEnabled()
         && (StellarisShaders.cutsceneS1Ready() || StellarisShaders.cutsceneS2S3Ready());
   }

   public void resetCloudHistory() {
      this.cloudHistoryValid = false;
      this.cloudReadA = true;
      this.lastCloudFrame = -999;
      this.lastCloudW = 0;
      this.lastCloudH = 0;
      QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCloudHolePass.resetDiagnostics();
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
      return this.rippleCooldownFrames > 0;
   }

   public void resetRippleSim() {
      this.rippleHistoryValid = false;
      this.rippleCooldownFrames = 0;
      this.rippleStepAccum = 0.0F;
      this.lastRippleFrame = -999;
      this.lastRippleW = 0;
      this.lastRippleH = 0;
      this.rippleReadA = true;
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
      this.holdFrame.reset();
      this.resetTemporalHistory();
      this.resetRippleSim();
      this.resetCloudHistory();
      this.warmup.reset();
      StellarisWorldCapture.INSTANCE.resetDiagnostics();
      StellarisProceduralAssets.INSTANCE.resetFailure();
      StellarisBladeShellCache.INSTANCE.clear();
      StellarisBladeRenderTypes.clearCaches();
      StellarisBladeRenderQueue.clearVboCache();
      StellarisHandPostPass.INSTANCE.onShadersReloaded();
      QWQ.QingYi.annihilationblade.stellaris.ui.LiquidGlassTooltipPass.INSTANCE.clearDegraded();
      QWQ.QingYi.annihilationblade.stellaris.ui.StellarisStickyTooltipController.INSTANCE.reset();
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
      this.holdFrame.reset();
      this.resetTemporalHistory();
      this.resetRippleSim();
      this.resetCloudHistory();
      StellarisWorldCapture.INSTANCE.resetDiagnostics();
      LiquidGlassTooltipPass.INSTANCE.clearDegraded();
   }

   /** 立即失效局部历史帧重投影缓冲（切维、清空特效或资源重载时调用，杜绝跨维鬼影）。 */
   public void resetTemporalHistory() {
      this.temporalHistoryValid = false;
      this.lastTemporalFrame = -999;
      this.lastTemporalWidth = 0;
      this.lastTemporalHeight = 0;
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
      // Step 7.4：强制 WorldCapture 与 HEAVY_MRT 主黑洞 1:1 同拥有者绑定，彻底防止多人多 SA 并发时黑洞采样错位立方图集
      StellarisWorldCapture.Request captureReq = null;
      StellarisWorldCapture.Request prewarmCaptureReq = null;
      double bestPrewarmScore = Double.MAX_VALUE;
      StellarisPass primaryHeavyPass = null;
      double bestHeavyScore = Double.MAX_VALUE;
      List<StellarisReliefArray> rawRelief = new ArrayList<>();
      List<StellarisPass> rawPasses = new ArrayList<>();
      List<StellarisPass> effectPasses = new ArrayList<>(4);
      this.skyReq.reset();
      this.temporalReq.reset();
      this.rippleReq.reset();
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
         effect.collectSkyRequests(frame, spec, this.skyReq);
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
         effect.collectTemporalRequests(frame, spec, this.temporalReq);
         effect.collectRippleRequests(frame, spec, this.rippleReq);
         effect.collectRibbons(frame, ribbons);
      }
      if (captureReq == null && prewarmCaptureReq != null) {
         captureReq = prewarmCaptureReq;
      }

      List<StellarisPass> skyPasses = new ArrayList<>();
      if (allowSky && this.skyReq.hasDomeWork()) {
         StellarisPass unifiedDomePass = QWQ.QingYi.annihilationblade.stellaris.fx.CelestialNebulaDomePass.buildPassFromRequest(frame, spec, this.skyReq);
         if (unifiedDomePass != null) {
            skyPasses.add(unifiedDomePass);
         }
      } else {
         QWQ.QingYi.annihilationblade.stellaris.fx.CelestialNebulaDomePass.resetDiagnostics();
      }
      boolean hasCloudHoleWork = allowCloudHole && this.skyReq.hasCloudHoleWork();
      if (!hasCloudHoleWork) {
         QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCloudHolePass.resetDiagnostics();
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

      boolean captureHoldThisFrame = this.holdFrame.update(optics, dtSeconds);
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
      boolean hasHoldActive = this.holdFrame.active();
      boolean hasRippleWork = (this.rippleReq.hasImpulses() || this.rippleReq.hasAnalyticRings() || this.rippleCooldownFrames > 0)
         && StellarisShaders.verletApplyReady();
      QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCutsceneController.FrameSnapshot cutsceneSnap =
         this.cutsceneAllowed() ? QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCutsceneController.INSTANCE.latestSnapshot() : null;
      boolean hasCutscene = cutsceneSnap != null && cutsceneSnap.active() && cutsceneSnap.opacity() > 0.002F;
      if (!hasCutscene) {
         QWQ.QingYi.annihilationblade.stellaris.fx.CinematicSkyPass.resetDiagnostics();
      }
      if (effects.isEmpty() && !hasBladeHdr && !hasParticles && !hasRibbons && !hasSkyPasses && !hasHeavyMrt && !hasScenePasses && !hasHoldActive && !hasRippleWork && !hasCutscene && !optics.hasScreenPost()) {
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
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();

         int blueNoiseTex = StellarisProceduralAssets.INSTANCE.blueNoiseTexture();
         int blackbodyTex = StellarisProceduralAssets.INSTANCE.blackbodyLutTexture();
         int noise3dTex = StellarisProceduralAssets.INSTANCE.noise3dTexture();
         int diskNoiseTex = StellarisProceduralAssets.INSTANCE.diskNoiseTexture();
         int wingAtlasTex = StellarisProceduralAssets.INSTANCE.wingAtlasTexture();

         // ───────────────── 阶段 0a：三轨自适应世界捕获（仅黑洞激活或 Step 8.2 过场 58t 预热时摊销刷新） ─────────────────
         boolean worldCaptureReady = false;
         if (captureReq != null && (!heavyPasses.isEmpty() || (hasCutscene && cutsceneSnap.opacity() >= 0.995F))) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.WORLD_CAPTURE);
            try {
               worldCaptureReady = StellarisWorldCapture.INSTANCE.update(frame, captureReq, spec);
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.WORLD_CAPTURE);
            }
         } else if (captureReq != null) {
            // 黑洞仍在世界中但暂离视锥/裁剪区时保活缓存，避免背对视角 10 秒后误销毁全部 VBO
            StellarisWorldCapture.INSTANCE.keepAlive();
         }

         // ───────────────── Step 8.2 满屏导演过场快速通道（零世界 GPU 开销直通 6 级 Bloom + 变形星芒 + 径向缩放模糊/色差 + AgX + 2.39:1 黑边） ─────────────────
         if (hasCutscene && cutsceneSnap.opacity() >= 0.995F) {
            if (this.runFullCutsceneFastPath(
               frame, cutsceneSnap, depthTex, blueNoiseTex, blackbodyTex, noise3dTex, diskNoiseTex,
               width, height, spec, snap, optics, main
            )) {
               this.gpuTimer.endFrame();
               this.quality.recordFrameGpuMs(this.gpuTimer.smoothedTotalMs(), 0.0F, width, height);
               return;
            }
            hasCutscene = false;
         }

         // ───────────────── 阶段 0b：GPU 1 帧预烘焙 RuneCache + 3D 物理圆管浮雕法阵（ReliefPass） ─────────────────
         boolean reliefRendered = false;
         float reliefUvMaxX = 1.0F;
         float reliefUvMaxY = 1.0F;
         int reliefMetaTex = 0;
         int reliefColorTex = 0;
         if (allowRelief && !rawRelief.isEmpty()) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.RELIEF);
            try (StellarisRenderFence ignoredFence = StellarisRenderFence.enter("relief")) {
               if (this.targets.runeCache.ensureBaked(this, spec.runeCacheSize())) {
                  reliefRendered = this.runReliefPass(frame, rawRelief, depthTex, width, height, spec);
                  if (reliefRendered) {
                     reliefUvMaxX = this.targets.relief.uvMaxX();
                     reliefUvMaxY = this.targets.relief.uvMaxY();
                     reliefMetaTex = this.targets.relief.metaTexture();
                     reliefColorTex = this.targets.relief.colorTexture();
                  }
               }
            } catch (Throwable reliefError) {
               this.reliefDegraded = true;
               reliefRendered = false;
               Annihilationblade.LOGGER.error("[Stellaris Engine] 3D ReliefPass degraded safely until resource reload.", reliefError);
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.RELIEF);
            }
         }

         // ───────────────── 阶段 1：主画面精确 IEC 线性 HDR 摄入（Main RGBA8 → SceneA.color RGBA16F，早于折射几何零自采样） ─────────────────
         this.gpuTimer.begin(StellarisGpuTimer.Stage.INGEST);
         this.targets.sceneA.ensure(width, height);
         this.targets.sceneA.clearEmitOnly();
         this.targets.sceneA.bindWriteSingle();
         RenderSystem.disableBlend();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.setShaderTexture(0, main.getColorTextureId());
         this.drawFullscreen(StellarisShaders.sceneIngest, null, null, width, height);
         int currentSceneTex = this.targets.sceneA.colorTexture();
         int currentEmitTex = this.targets.sceneA.emitTexture();
         boolean hasSceneEmit = false;
         this.gpuTimer.end(StellarisGpuTimer.Stage.INGEST);

         // ───────────────── 阶段 1b：单 Pass 硬件明暗同混焦散层（GL_DST_COLOR, GL_SRC_ALPHA 直混于线性 sceneA，不自采样 sceneA） ─────────────────
         boolean drewSceneModulate = false;
         if (anySceneModulate) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.MODULATE);
            try (StellarisRenderFence ignoredFence = StellarisRenderFence.enterWithProjection("modulate")) {
               this.targets.sceneA.bindWriteSingle();
               RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
               modelView.setIdentity();
               modelView.mulPoseMatrix(frame.view);
               RenderSystem.applyModelViewMatrix();
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.enableBlend();
               // 单 Pass 明暗同混：out = dst * (srcRGB + srcA)，覆盖压暗阴影 (f<1) 与棱镜焦散提亮 (f∈(1,2])
               GL14.glBlendFuncSeparate(GL11.GL_DST_COLOR, GL11.GL_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);

               // 严格防自采样：modulateCtx 不暴露当前绑定的 sceneA 纹理，改以 blueNoiseTex 占位
               RenderContext modulateCtx = new RenderContext(
                  width, height,
                  blueNoiseTex, depthTex,
                  reliefRendered ? reliefMetaTex : depthTex,
                  reliefUvMaxX, reliefUvMaxY, reliefRendered,
                  false,
                  noise3dTex, blackbodyTex, blueNoiseTex, diskNoiseTex, wingAtlasTex,
                  spec, this.frameCounter
               );

               for (StellarisEffect effect : effects) {
                  if (effect.hasSceneModulate()) {
                     if (effect.renderSceneModulate(frame, modulateCtx)) {
                        drewSceneModulate = true;
                     }
                  }
               }
               GL14.glBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
               RenderSystem.disableBlend();
               RenderSystem.disableCull();
               FxPipeline.syncBlendCache();
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.MODULATE);
            }
         }

         // ───────────────── 阶段 2a：星穹原生线性暗部/折射本体层 + 共享 D24 硬件深度自遮挡 + 自定义高级几何 + 3D 刀身 HDR 泛光队列 ─────────────────
         this.gpuTimer.begin(StellarisGpuTimer.Stage.GEOMETRY);
         boolean hasBody = false;
         boolean hasHdrGeo = false;
         this.targets.hdrGeo.ensure(width, height);
         boolean hasGeoDepth = false;
         if (anyBodyRequested || anyCustomGeo || anyVeilRequested) {
            this.targets.body.ensure(width, height);
            hasGeoDepth = this.targets.ensureGeoDepthShared(width, height);
         }
         RenderContext renderCtx = new RenderContext(
            width, height,
            currentSceneTex, depthTex,
            reliefRendered ? reliefMetaTex : depthTex,
            reliefUvMaxX, reliefUvMaxY, reliefRendered,
            hasGeoDepth,
            noise3dTex, blackbodyTex, blueNoiseTex, diskNoiseTex, wingAtlasTex,
            spec, this.frameCounter
         );

         try (StellarisRenderFence ignoredFence = StellarisRenderFence.enterWithProjection("geometry")) {
            RenderSystem.setShaderTexture(0, depthTex);
            RenderSystem.setShaderTexture(1, FLOW_NOISE);
            RenderSystem.setShaderTexture(2, reliefRendered ? reliefMetaTex : depthTex);
            if (StellarisShaders.geometry != null) {
               StellarisShaders.geometry.safeGetUniform("FxOutSize").set((float)width, (float)height);
               StellarisShaders.geometry.safeGetUniform("FxReliefParams").set(reliefUvMaxX, reliefUvMaxY, reliefRendered ? 1.0F : 0.0F, 0.0F);
            }

            RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
            modelView.setIdentity();
            modelView.mulPoseMatrix(frame.view);
            RenderSystem.applyModelViewMatrix();

            if (anyBodyRequested || anyCustomGeo || anyVeilRequested) {
               this.targets.body.clear();
               this.targets.body.bindWrite();
               if (hasGeoDepth) {
                  // 清空共享 24-bit 硬件深度缓冲为 1.0，供 body 不透明骨架写入并供后续 hdrGeo 精确自遮挡读取
                  this.targets.clearGeoDepthOnBoundFbo();
               }
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.enableBlend();
               RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
               if (anyBodyRequested) {
                  FxGeometry bodyGeo = new FxGeometry(frame, true, StellarisShaders.geometry);
                  for (StellarisEffect effect : effects) {
                     if (effect.hasBody()) {
                        effect.renderBody(bodyGeo, frame);
                        bodyGeo.clearOccluder();
                        bodyGeo.clearGeoCenter();
                     }
                  }
                  if (bodyGeo.drawCalls() > 0) {
                     hasBody = true;
                  }
               }
               if (anyCustomGeo) {
                  for (StellarisEffect effect : effects) {
                     if (effect.hasCustomGeometry()) {
                        if (effect.renderCustomBody(frame, renderCtx)) {
                           hasBody = true;
                        }
                     }
                  }
                  RenderSystem.depthMask(false);
                  RenderSystem.disableDepthTest();
                  RenderSystem.disableCull();
               }
            }

            // 注意：hdrGeo.clear() 仅清 GL_COLOR_BUFFER_BIT，完整保留刚写入的共享 24-bit 硬件深度！
            this.targets.hdrGeo.clear();
            this.targets.hdrGeo.bindWrite();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

            // 还原 FxGeometry 默认绑定（防止自定义 body Pass 改变了纹理槽）
            RenderSystem.setShaderTexture(0, depthTex);
            RenderSystem.setShaderTexture(1, FLOW_NOISE);
            RenderSystem.setShaderTexture(2, reliefRendered ? reliefMetaTex : depthTex);
            RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
            modelView.setIdentity();
            modelView.mulPoseMatrix(frame.view);
            RenderSystem.applyModelViewMatrix();

            FxGeometry hdrGeo = new FxGeometry(frame, false, StellarisShaders.geometry);
            for (StellarisEffect effect : effects) {
               effect.renderGeometry(hdrGeo, frame);
               hdrGeo.clearOccluder();
               hdrGeo.clearGeoCenter();
            }
            if (hdrGeo.drawCalls() > 0) {
               hasHdrGeo = true;
            }
            if (anyCustomGeo) {
               for (StellarisEffect effect : effects) {
                  if (effect.hasCustomGeometry()) {
                     if (effect.renderCustomHdr(frame, renderCtx)) {
                        hasHdrGeo = true;
                     }
                  }
               }
               RenderSystem.depthMask(false);
               RenderSystem.disableDepthTest();
               RenderSystem.disableCull();
            }
            if (hasBladeHdr) {
               if (StellarisBladeRenderQueue.flushIntoHdrGeo(frame, renderCtx)) {
                  hasHdrGeo = true;
               }
            }
            RenderSystem.disableBlend();
         } finally {
            this.gpuTimer.end(StellarisGpuTimer.Stage.GEOMETRY);
         }

         // ───────────────── 阶段 2c+：立体体积星海光幕 Pass（MRT-2 Far-Face-Only 体积步进 → 双边升采样 Resolve → 全分辨率棱晶剑与骨架白丝） ─────────────────
         if (anyVeilRequested) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.VEIL);
            try (StellarisRenderFence ignoredFence = StellarisRenderFence.enterWithProjection("veil")) {
               boolean drewVeilVol = false;
               int veilActiveW = width;
               int veilActiveH = height;
               if (this.veilPassesAllowed(spec)) {
                  try {
                     int allocW = Math.max(2, Math.round(width * spec.veilScaleMax()));
                     int allocH = Math.max(2, Math.round(height * spec.veilScaleMax()));
                     this.targets.veil.ensureAllocated(allocW, allocH);

                     float veilScale = this.quality.currentVeilScale();
                     veilActiveW = Math.max(2, Math.min(allocW, Math.round(width * veilScale)));
                     veilActiveH = Math.max(2, Math.min(allocH, Math.round(height * veilScale)));
                     this.targets.veil.bindAndClearActive(veilActiveW, veilActiveH);

                     RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
                     modelView.setIdentity();
                     modelView.mulPoseMatrix(frame.view);
                     RenderSystem.applyModelViewMatrix();

                     RenderContext veilCtx = (veilActiveW == width && veilActiveH == height) ? renderCtx : new RenderContext(
                        veilActiveW, veilActiveH,
                        currentSceneTex, depthTex,
                        reliefRendered ? reliefMetaTex : depthTex,
                        reliefUvMaxX, reliefUvMaxY, reliefRendered,
                        false,
                        noise3dTex, blackbodyTex, blueNoiseTex, diskNoiseTex, wingAtlasTex,
                        spec, this.frameCounter
                     );
                     for (StellarisEffect effect : effects) {
                        if (effect.hasVolumetricVeil()) {
                           if (effect.renderVeilVolume(frame, veilCtx, veilActiveW, veilActiveH)) {
                              drewVeilVol = true;
                           }
                        }
                     }
                     RenderSystem.disableBlend();
                     RenderSystem.disableCull();
                  } catch (Throwable veilError) {
                     this.veilDegraded = true;
                     drewVeilVol = false;
                     Annihilationblade.LOGGER.error("[Stellaris Engine] Volumetric Star-Sea Veil pass degraded safely until resource reload.", veilError);
                  }
               }

               if (drewVeilVol && StellarisShaders.starSeaVeilResolveBody != null && StellarisShaders.starSeaVeilResolveHdr != null) {
                  float veilUvMaxX = this.targets.veil.uvMaxX();
                  float veilUvMaxY = this.targets.veil.uvMaxY();
                  int veilEmitTex = this.targets.veil.emitTexture();
                  int veilMetaTex = this.targets.veil.metaTexture();
                  float camFx = (float)(frame.camera.x - Math.floor(frame.camera.x / 64.0) * 64.0);
                  float camFy = (float)(frame.camera.y - Math.floor(frame.camera.y / 64.0) * 64.0);
                  float camFz = (float)(frame.camera.z - Math.floor(frame.camera.z / 64.0) * 64.0);

                  // Resolve 1: 按比尔-朗伯定律 1 - exp(-sumTau) 回混极夜深靛吸光托底至 body
                  this.targets.body.bindWrite();
                  RenderSystem.disableDepthTest();
                  RenderSystem.depthMask(false);
                  RenderSystem.disableCull();
                  RenderSystem.enableBlend();
                  RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
                  RenderSystem.setShaderTexture(0, veilEmitTex);
                  RenderSystem.setShaderTexture(1, veilMetaTex);
                  RenderSystem.setShaderTexture(2, depthTex);
                  RenderSystem.setShaderTexture(3, blackbodyTex);
                  ShaderInstance resBody = StellarisShaders.starSeaVeilResolveBody;
                  resBody.safeGetUniform("InvProj").set(frame.inverseProjection);
                  resBody.safeGetUniform("InvView").set(frame.inverseView);
                  resBody.safeGetUniform("StTime").set(frame.time);
                  resBody.safeGetUniform("OutSize").set((float)width, (float)height);
                  resBody.safeGetUniform("VeilActiveSize").set((float)veilActiveW, (float)veilActiveH);
                  resBody.safeGetUniform("VeilUvMax").set(veilUvMaxX, veilUvMaxY);
                  resBody.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(this.frameCounter & 4095));
                  resBody.safeGetUniform("ResolveParams").set(0.0F, 1.0F, 0.0F, 0.0F);
                  this.drawFullscreen(resBody, null, null, width, height);
                  hasBody = true;

                  // Resolve 2: 全分辨率斜坡双边升采样 + 像素级 3D 视差深空星海 + 保色相软膝盖写入 hdrGeo（入 6 级 Bloom & AgX）
                  this.targets.hdrGeo.bindWrite();
                  RenderSystem.disableDepthTest();
                  RenderSystem.depthMask(false);
                  RenderSystem.disableCull();
                  RenderSystem.enableBlend();
                  RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
                  RenderSystem.setShaderTexture(0, veilEmitTex);
                  RenderSystem.setShaderTexture(1, veilMetaTex);
                  RenderSystem.setShaderTexture(2, depthTex);
                  RenderSystem.setShaderTexture(3, blackbodyTex);
                  ShaderInstance resHdr = StellarisShaders.starSeaVeilResolveHdr;
                  resHdr.safeGetUniform("InvProj").set(frame.inverseProjection);
                  resHdr.safeGetUniform("InvView").set(frame.inverseView);
                  resHdr.safeGetUniform("StTime").set(frame.time);
                  resHdr.safeGetUniform("OutSize").set((float)width, (float)height);
                  resHdr.safeGetUniform("VeilActiveSize").set((float)veilActiveW, (float)veilActiveH);
                  resHdr.safeGetUniform("VeilUvMax").set(veilUvMaxX, veilUvMaxY);
                  resHdr.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(this.frameCounter & 4095));
                  resHdr.safeGetUniform("ResolveParams").set(1.0F, 1.0F, 0.0F, 0.0F);
                  this.drawFullscreen(resHdr, null, null, width, height);
                  hasHdrGeo = true;
               }

               // 全分辨率前景锐度层：星渊蓝宝石棱晶幻影剑（body 写 D24 → hdrGeo 读 D24）+ 全分辨率星白骨架丝与破空锥光
               RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
               modelView.setIdentity();
               modelView.mulPoseMatrix(frame.view);
               RenderSystem.applyModelViewMatrix();

               this.targets.body.bindWrite();
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.enableBlend();
               RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
               for (StellarisEffect effect : effects) {
                  if (effect.hasVolumetricVeil()) {
                     if (effect.renderVeilOverlayBody(frame, renderCtx)) {
                        hasBody = true;
                     }
                  }
               }

               this.targets.hdrGeo.bindWrite();
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.enableBlend();
               RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
               for (StellarisEffect effect : effects) {
                  if (effect.hasVolumetricVeil()) {
                     if (effect.renderVeilOverlayHdr(frame, renderCtx)) {
                        hasHdrGeo = true;
                     }
                  }
               }
               RenderSystem.depthMask(false);
               RenderSystem.disableDepthTest();
               RenderSystem.disableCull();
               RenderSystem.disableBlend();
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.VEIL);
            }
         }

         // ───────────────── 阶段 2b：双阶段复用网格空间扭曲 Pass（WarpMask RGBA16F → st_warp_apply 写回 SceneB） ─────────────────
         boolean drewWarp = false;
         if (anyWarpGeo && StellarisShaders.warpReady()) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.WARP);
            try (StellarisRenderFence ignoredFence = StellarisRenderFence.enterWithProjection("warp")) {
               int warpW = (spec.preset() == ModConfig.StellarisQualityPreset.BALANCED) ? Math.max(2, width / 2) : width;
               int warpH = (spec.preset() == ModConfig.StellarisQualityPreset.BALANCED) ? Math.max(2, height / 2) : height;
               this.targets.warpMask.ensure(warpW, warpH);
               this.targets.warpMask.clear();
               this.targets.warpMask.bindWrite();

               RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
               modelView.setIdentity();
               modelView.mulPoseMatrix(frame.view);
               RenderSystem.applyModelViewMatrix();
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.enableBlend();
               RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

               RenderContext warpCtx = (warpW == width && warpH == height) ? renderCtx : new RenderContext(
                  warpW, warpH,
                  currentSceneTex, depthTex,
                  reliefRendered ? reliefMetaTex : depthTex,
                  reliefUvMaxX, reliefUvMaxY, reliefRendered,
                  false,
                  noise3dTex, blackbodyTex, blueNoiseTex, diskNoiseTex, wingAtlasTex,
                  spec, this.frameCounter
               );

               for (StellarisEffect effect : effects) {
                  if (effect.hasWarpGeometry()) {
                     if (effect.renderWarpMask(frame, warpCtx)) {
                        drewWarp = true;
                     }
                  }
               }
               RenderSystem.disableBlend();

               if (drewWarp && StellarisShaders.warpApply != null) {
                  this.targets.sceneB.ensure(width, height);
                  this.targets.sceneB.clearEmitOnly();
                  this.targets.sceneB.bindWriteSingle();
                  RenderSystem.disableDepthTest();
                  RenderSystem.depthMask(false);
                  RenderSystem.disableCull();
                  RenderSystem.disableBlend();

                  RenderSystem.setShaderTexture(0, currentSceneTex);
                  RenderSystem.setShaderTexture(1, depthTex);
                  RenderSystem.setShaderTexture(2, this.targets.warpMask.texture());
                  RenderSystem.setShaderTexture(3, reliefRendered ? reliefMetaTex : depthTex);
                  ShaderInstance warpApply = StellarisShaders.warpApply;
                  warpApply.safeGetUniform("InvProj").set(frame.inverseProjection);
                  warpApply.safeGetUniform("OutSize").set((float)width, (float)height);
                  warpApply.safeGetUniform("ReliefParams").set(reliefUvMaxX, reliefUvMaxY, reliefRendered ? 1.0F : 0.0F, 0.0F);
                  warpApply.safeGetUniform("WarpParams").set(1.0F, 1.0F, 0.0F, 0.0F);
                  this.drawFullscreen(warpApply, null, null, width, height);

                  currentSceneTex = this.targets.sceneB.colorTexture();
                  currentEmitTex = this.targets.sceneB.emitTexture();
               }
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.WARP);
            }
         }

         if (!drewSceneModulate && !hasBody && !hasHdrGeo && !drewWarp && !hasParticles && !hasRibbons && !reliefRendered && !hasSkyPasses && !hasHeavyMrt && !hasScenePasses && !hasHoldActive && !optics.hasScreenPost()) {
            this.gpuTimer.endFrame();
            return;
         }

         // ───────────────── 阶段 2e：天空与立体体积星海穹顶段（严格位于 WARP 之后、HEAVY_MRT 黑洞之前，零槽位冲突且可供黑洞 Tier 3 逃逸天空借景） ─────────────────
         if (hasSkyPasses) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.SKY);
            try (StellarisRenderFence ignoredFence = StellarisRenderFence.enter("sky")) {
               this.targets.sceneB.ensure(width, height);
               boolean writeB = (currentSceneTex == this.targets.sceneA.colorTexture());
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.disableBlend();

               final int finalReliefMeta = reliefRendered ? reliefMetaTex : depthTex;
               final float finalReliefMaxX = reliefUvMaxX;
               final float finalReliefMaxY = reliefUvMaxY;
               final boolean finalHasRelief = reliefRendered;

               for (StellarisPass pass : skyPasses) {
                  ShaderInstance shader = pass.shader().get();
                  if (shader == null) {
                     continue;
                  }
                  StellarisSceneTarget srcTarget = writeB ? this.targets.sceneA : this.targets.sceneB;
                  StellarisSceneTarget out = writeB ? this.targets.sceneB : this.targets.sceneA;
                  boolean dualEmit = StellarisShaders.hasSceneDualEmit(shader);
                  if (dualEmit) {
                     out.bindWriteDual();
                  } else {
                     out.bindWriteSingle();
                  }
                  RenderSystem.setShaderTexture(0, currentSceneTex);
                  RenderSystem.setShaderTexture(1, depthTex);
                  RenderSystem.setShaderTexture(2, blackbodyTex);
                  RenderSystem.setShaderTexture(3, blueNoiseTex);
                  this.setCommonUniforms(shader, frame, width, height, spec);
                  pass.uniforms().accept(shader);
                  final int prevEmitForPass = currentEmitTex;
                  IntConsumer combinedExtra = programId -> {
                     bindNoise3D(programId, noise3dTex);
                     bindOptional2D(programId, "PrevSceneEmit", StellarisGlGuard.RELIEF_COLOR_UNIT, prevEmitForPass);
                     bindOptional2D(programId, "ReliefMetaTex", StellarisGlGuard.RELIEF_META_UNIT, finalReliefMeta);
                     setOptionalVec4(programId, "ReliefParams", finalReliefMaxX, finalReliefMaxY, finalHasRelief ? 1.0F : 0.0F, 0.0F);
                     if (pass.extraGlBinder() != null) {
                        pass.extraGlBinder().accept(programId);
                     }
                  };
                  this.drawFullscreen(shader, combinedExtra, null, width, height);
                  currentSceneTex = out.colorTexture();
                  if (dualEmit) {
                     currentEmitTex = out.emitTexture();
                     hasSceneEmit = true;
                  } else if (hasSceneEmit) {
                     out.copyEmitFrom(srcTarget);
                     currentEmitTex = out.emitTexture();
                  } else {
                     out.clearEmitOnly();
                     currentEmitTex = out.emitTexture();
                  }
                  writeB = !writeB;
               }

               // Step 7.1：球壳双尺度 3 八度 Beer-Powder 体积云洞（1/2 分辨率 2×2 棋盘时域追踪 → 全分辨率双输出合成，早于黑洞零自采样）
               if (hasCloudHoleWork && this.skyReq.cloudHole() != null) {
                  try {
                     QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCloudHolePass.CloudHoleDesc hole = this.skyReq.cloudHole();
                     int traceW = Math.max(2, width / 2);
                     int traceH = Math.max(2, height / 2);
                     FxTarget prevCloud = this.cloudReadA ? this.targets.cloudA : this.targets.cloudB;
                     FxTarget dstCloud = this.cloudReadA ? this.targets.cloudB : this.targets.cloudA;
                     boolean allocPrev = prevCloud.ensure(traceW, traceH);
                     boolean allocDst = dstCloud.ensure(traceW, traceH);

                     double dCamX = frame.camera.x - this.prevCloudCamX;
                     double dCamY = frame.camera.y - this.prevCloudCamY;
                     double dCamZ = frame.camera.z - this.prevCloudCamZ;
                     double jumpSq = dCamX * dCamX + dCamY * dCamY + dCamZ * dCamZ;
                     boolean historyOk = this.cloudHistoryValid
                        && !allocPrev && !allocDst
                        && (this.frameCounter - this.lastCloudFrame <= 2)
                        && this.lastCloudW == traceW
                        && this.lastCloudH == traceH
                        && jumpSq < (28.0 * 28.0)
                        && prevCloud.ready();

                     int historyTex = historyOk ? prevCloud.texture() : blueNoiseTex;

                     // 子 Pass 1：1/2 分辨率球壳云洞光线步进（2×2 棋盘 + 5-tap Catmull-Rom 重投影，读 prevCloud 写 dstCloud 零自采样）
                     dstCloud.bindWrite();
                     RenderSystem.disableDepthTest();
                     RenderSystem.depthMask(false);
                     RenderSystem.disableCull();
                     RenderSystem.disableBlend();
                     RenderSystem.setShaderTexture(0, historyTex);
                     RenderSystem.setShaderTexture(1, depthTex);
                     RenderSystem.setShaderTexture(2, blackbodyTex);
                     RenderSystem.setShaderTexture(3, blueNoiseTex);
                     ShaderInstance traceShader = StellarisShaders.cloudsHoleTrace;
                     this.setCommonUniforms(traceShader, frame, traceW, traceH, spec);
                     QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCloudHolePass.applyTraceUniforms(
                        traceShader, frame, spec, hole, traceW, traceH, this.frameCounter,
                        historyOk, this.prevCloudViewProj, (float)dCamX, (float)dCamY, (float)dCamZ
                     );
                     this.drawFullscreen(traceShader, programId -> bindNoise3D(programId, noise3dTex), null, traceW, traceH);

                     this.prevCloudViewProj.set(frame.viewProjection);
                     this.prevCloudCamX = frame.camera.x;
                     this.prevCloudCamY = frame.camera.y;
                     this.prevCloudCamZ = frame.camera.z;
                     this.cloudHistoryValid = true;
                     this.lastCloudFrame = this.frameCounter;
                     this.lastCloudW = traceW;
                     this.lastCloudH = traceH;
                     this.cloudReadA = !this.cloudReadA;

                     // 子 Pass 2：全分辨率双输出合成到 Stage 2e SKY（叠加在 st_celestial_dome 立体星海之上、黑洞之前）
                     StellarisSceneTarget out = writeB ? this.targets.sceneB : this.targets.sceneA;
                     out.bindWriteDual();
                     RenderSystem.disableDepthTest();
                     RenderSystem.depthMask(false);
                     RenderSystem.disableCull();
                     RenderSystem.disableBlend();
                     RenderSystem.setShaderTexture(0, currentSceneTex);
                     RenderSystem.setShaderTexture(1, depthTex);
                     RenderSystem.setShaderTexture(2, dstCloud.texture());
                     RenderSystem.setShaderTexture(3, blueNoiseTex);
                     ShaderInstance compShader = StellarisShaders.cloudsHoleComposite;
                     this.setCommonUniforms(compShader, frame, width, height, spec);
                     QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCloudHolePass.applyCompositeUniforms(
                        compShader, frame, hole, traceW, traceH
                     );
                     final int prevEmitForCloud = currentEmitTex;
                     this.drawFullscreen(compShader, programId -> {
                        bindOptional2D(programId, "PrevSceneEmit", StellarisGlGuard.RELIEF_COLOR_UNIT, prevEmitForCloud);
                     }, null, width, height);

                     currentSceneTex = out.colorTexture();
                     currentEmitTex = out.emitTexture();
                     hasSceneEmit = true;
                     writeB = !writeB;
                  } catch (Throwable cloudError) {
                     this.cloudDegraded = true;
                     this.resetCloudHistory();
                     Annihilationblade.LOGGER.error("[Stellaris Engine] Volumetric Beer-Powder cloud hole pass degraded safely until resource reload.", cloudError);
                  }
               } else {
                  this.cloudHistoryValid = false;
               }
            } catch (Throwable skyError) {
               this.skyDegraded = true;
               Annihilationblade.LOGGER.error("[Stellaris Engine] Stage 2e SKY dome pass degraded safely until resource reload.", skyError);
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.SKY);
            }
         }

         // ───────────────── 阶段 3：零重建动态分辨率 3 附件重型 MRT Pass（史瓦西黑洞完整体） ─────────────────
         boolean heavyRendered = false;
         float heavyUvMaxX = 1.0F;
         float heavyUvMaxY = 1.0F;
         if (hasHeavyMrt) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.HEAVY_MRT);
            try (StellarisRenderFence ignoredFence = StellarisRenderFence.enter("heavy_mrt")) {
               int allocW = Math.max(2, Math.round(width * spec.heavyScaleMax()));
               int allocH = Math.max(2, Math.round(height * spec.heavyScaleMax()));
               this.targets.heavyMrt.ensureAllocated(allocW, allocH);

               float heavyScale = this.quality.currentHeavyScale();
               int activeW = Math.max(2, Math.min(allocW, Math.round(width * heavyScale)));
               int activeH = Math.max(2, Math.min(allocH, Math.round(height * heavyScale)));
               this.targets.heavyMrt.bindAndClearActive(activeW, activeH);
               heavyUvMaxX = this.targets.heavyMrt.uvMaxX();
               heavyUvMaxY = this.targets.heavyMrt.uvMaxY();

               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.disableBlend();

               final int finalReliefMeta = reliefRendered ? reliefMetaTex : depthTex;
               final float finalReliefMaxX = reliefUvMaxX;
               final float finalReliefMaxY = reliefUvMaxY;
               final boolean finalHasRelief = reliefRendered;
               final boolean finalHasCapture = worldCaptureReady && StellarisWorldCapture.INSTANCE.ready();
               final int finalCaptureTex = finalHasCapture ? StellarisWorldCapture.INSTANCE.atlasTexture() : blueNoiseTex;
               final Vector3f captureRel = finalHasCapture ? frame.rel(StellarisWorldCapture.INSTANCE.captureCenter()) : new Vector3f();
               final float captureRadius = finalHasCapture ? StellarisWorldCapture.INSTANCE.captureRadius() : 0.0F;
               final float captureFaceSize = finalHasCapture ? (float)StellarisWorldCapture.INSTANCE.faceSize() : 256.0F;
               final float bhBladePhase = StellarisPhaseState.bladePhase();
               final float bhNightOverride = (allowSky && this.skyReq.fullDome() != null)
                  ? Math.max(0.0F, Math.min(1.0F, this.skyReq.fullDome().nightBlend() * this.skyReq.fullDome().strength()))
                  : 0.0F;

               for (StellarisPass pass : heavyPasses) {
                  ShaderInstance shader = pass.shader().get();
                  if (shader == null) {
                     continue;
                  }
                  RenderSystem.setShaderTexture(0, currentSceneTex);
                  RenderSystem.setShaderTexture(1, depthTex);
                  RenderSystem.setShaderTexture(2, blackbodyTex);
                  RenderSystem.setShaderTexture(3, blueNoiseTex);
                  this.setCommonUniforms(shader, frame, activeW, activeH, spec);
                  pass.uniforms().accept(shader);
                  IntConsumer combinedExtra = programId -> {
                     bindNoise3D(programId, noise3dTex);
                     bindOptional2D(programId, "DiskNoiseTex", StellarisGlGuard.DISK_NOISE_UNIT, diskNoiseTex);
                     bindOptional2D(programId, "ReliefMetaTex", StellarisGlGuard.RELIEF_META_UNIT, finalReliefMeta);
                     bindOptional2D(programId, "WorldCaptureTex", StellarisGlGuard.WORLD_CAPTURE_UNIT, finalCaptureTex);
                     setOptionalVec4(programId, "ReliefParams", finalReliefMaxX, finalReliefMaxY, finalHasRelief ? 1.0F : 0.0F, 0.0F);
                     setOptionalVec4(programId, "CaptureCenter", captureRel.x, captureRel.y, captureRel.z, captureRadius);
                     setOptionalVec4(programId, "CaptureMeta", captureFaceSize, bhBladePhase, finalHasCapture ? 1.0F : 0.0F, bhNightOverride);
                     if (pass.extraGlBinder() != null) {
                        pass.extraGlBinder().accept(programId);
                     }
                  };
                  this.drawFullscreen(shader, combinedExtra, pass.scissorRect(), activeW, activeH);
                  heavyRendered = true;
               }
            } catch (Throwable heavyError) {
               this.heavyDegraded = true;
               heavyRendered = false;
               Annihilationblade.LOGGER.error("[Stellaris Engine] Heavy MRT pass degraded safely until resource reload.", heavyError);
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.HEAVY_MRT);
            }
         }

         // ───────────────── 阶段 4：全分辨率线性 HDR 场景改写 Pass（双输出 SceneA↔B 乒乓，支持 SceneEmit 合流） ─────────────────
         if (hasScenePasses) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.SCENE);
            try (StellarisRenderFence ignoredFence = StellarisRenderFence.enter("scene")) {
               this.targets.sceneB.ensure(width, height);
               // 若 Stage 2b Warp 已将结果写入 sceneB，则首趟场景改写须回写 sceneA，彻底杜绝 FBO 自采样 UB
               boolean writeB = (currentSceneTex == this.targets.sceneA.colorTexture());
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.disableBlend();

               final int finalReliefMeta = reliefRendered ? reliefMetaTex : depthTex;
               final float finalReliefMaxX = reliefUvMaxX;
               final float finalReliefMaxY = reliefUvMaxY;
               final boolean finalHasRelief = reliefRendered;

               for (StellarisPass pass : scenePasses) {
                  ShaderInstance shader = pass.shader().get();
                  if (shader == null) {
                     continue;
                  }
                  StellarisPass.ScreenRect scissor = pass.scissorRect();
                  if (scissor != null && scissor.empty()) {
                     continue;
                  }
                  StellarisSceneTarget srcTarget = writeB ? this.targets.sceneA : this.targets.sceneB;
                  StellarisSceneTarget out = writeB ? this.targets.sceneB : this.targets.sceneA;
                  boolean dualEmit = StellarisShaders.hasSceneDualEmit(shader);
                  // Step 6.3：若为局部子矩形场景改写（如重叠解析虫洞由远及近防互吞），先完整回拷框外 Color+Emit
                  if (scissor != null) {
                     out.copyColorAndEmitFrom(srcTarget, hasSceneEmit);
                     if (!hasSceneEmit && dualEmit) {
                        out.clearEmitOnly();
                     }
                  }
                  if (dualEmit) {
                     out.bindWriteDual();
                  } else {
                     out.bindWriteSingle();
                  }
                  RenderSystem.setShaderTexture(0, currentSceneTex);
                  RenderSystem.setShaderTexture(1, depthTex);
                  RenderSystem.setShaderTexture(2, blackbodyTex);
                  RenderSystem.setShaderTexture(3, blueNoiseTex);
                  this.setCommonUniforms(shader, frame, width, height, spec);
                  pass.uniforms().accept(shader);
                  final int prevEmitForPass = currentEmitTex;
                  IntConsumer combinedExtra = programId -> {
                     bindNoise3D(programId, noise3dTex);
                     bindOptional2D(programId, "PrevSceneEmit", StellarisGlGuard.RELIEF_COLOR_UNIT, prevEmitForPass);
                     bindOptional2D(programId, "ReliefMetaTex", StellarisGlGuard.RELIEF_META_UNIT, finalReliefMeta);
                     setOptionalVec4(programId, "ReliefParams", finalReliefMaxX, finalReliefMaxY, finalHasRelief ? 1.0F : 0.0F, 0.0F);
                     if (pass.extraGlBinder() != null) {
                        pass.extraGlBinder().accept(programId);
                     }
                  };
                  this.drawFullscreen(shader, combinedExtra, scissor, width, height);
                  currentSceneTex = out.colorTexture();
                  if (dualEmit) {
                     currentEmitTex = out.emitTexture();
                     hasSceneEmit = true;
                  } else if (hasSceneEmit) {
                     if (scissor == null) {
                        out.copyEmitFrom(srcTarget);
                     }
                     currentEmitTex = out.emitTexture();
                  } else {
                     out.clearEmitOnly();
                     currentEmitTex = out.emitTexture();
                  }
                  writeB = !writeB;
               }
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.SCENE);
            }
         }

         // ───────────────── 阶段 4b：局部历史帧时间重投影残影 Pass（Stage 4b TEMPORAL · 1.5/255 死区防鬼影 + 施法者原色豁免） ─────────────────
         if (this.temporalReq.hasWork() && StellarisShaders.temporalGhostReady()) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.TEMPORAL);
            try (StellarisRenderFence ignoredFence = StellarisRenderFence.enter("temporal")) {
               FxTarget prevTarget = this.temporalReadA ? this.targets.temporalA : this.targets.temporalB;
               FxTarget dstTarget = this.temporalReadA ? this.targets.temporalB : this.targets.temporalA;
               prevTarget.ensure(width, height);
               dstTarget.ensure(width, height);

               double dCamX = frame.camera.x - this.prevCamX;
               double dCamY = frame.camera.y - this.prevCamY;
               double dCamZ = frame.camera.z - this.prevCamZ;
               double jumpSq = dCamX * dCamX + dCamY * dCamY + dCamZ * dCamZ;
               boolean continuityOk = this.temporalHistoryValid
                  && (this.frameCounter - this.lastTemporalFrame <= 2)
                  && this.lastTemporalWidth == width
                  && this.lastTemporalHeight == height
                  && jumpSq < (24.0 * 24.0);

               int historySrcTex = (continuityOk && prevTarget.ready()) ? prevTarget.texture() : currentSceneTex;

               int zCount = Math.min(StellarisTemporalRequest.MAX_ZONES, this.temporalReq.zoneCount);
               java.util.Arrays.fill(this.temporalZonePosRad, 0.0F);
               java.util.Arrays.fill(this.temporalZoneMeta, 0.0F);
               for (int z = 0; z < zCount; z++) {
                  Vector3f zRel = frame.rel(this.temporalReq.zoneCenters[z]);
                  int o = z * 4;
                  this.temporalZonePosRad[o]     = zRel.x;
                  this.temporalZonePosRad[o + 1] = zRel.y;
                  this.temporalZonePosRad[o + 2] = zRel.z;
                  this.temporalZonePosRad[o + 3] = this.temporalReq.zoneRadii[z];

                  this.temporalZoneMeta[o]     = this.temporalReq.zoneStrengths[z];
                  this.temporalZoneMeta[o + 1] = this.temporalReq.zoneStrains[z];
                  this.temporalZoneMeta[o + 2] = 0.0F;
                  this.temporalZoneMeta[o + 3] = 0.0F;
               }
               Vector3f exemptRel = (this.temporalReq.exemptRadius > 0.05F)
                  ? frame.rel(this.temporalReq.exemptCenter)
                  : new Vector3f(0.0F, -9999.0F, 0.0F);

               dstTarget.bindWrite();
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.disableBlend();

               RenderSystem.setShaderTexture(0, currentSceneTex);
               RenderSystem.setShaderTexture(1, depthTex);
               RenderSystem.setShaderTexture(2, historySrcTex);
               RenderSystem.setShaderTexture(3, blueNoiseTex);

               ShaderInstance tShader = StellarisShaders.temporalGhost;
               this.setCommonUniforms(tShader, frame, width, height, spec);
               tShader.safeGetUniform("PrevViewProj").set(continuityOk ? this.prevViewProj : frame.viewProjection);
               tShader.safeGetUniform("DeltaCam").set(
                  continuityOk ? (float)dCamX : 0.0F,
                  continuityOk ? (float)dCamY : 0.0F,
                  continuityOk ? (float)dCamZ : 0.0F,
                  continuityOk ? 1.0F : 0.0F
               );
               tShader.safeGetUniform("TemporalMeta").set(
                  (float)zCount,
                  this.temporalReq.decayFactor,
                  this.temporalReq.tintMix,
                  QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState.bladePhase()
               );
               tShader.safeGetUniform("ExemptSphere").set(exemptRel.x, exemptRel.y, exemptRel.z, this.temporalReq.exemptRadius);
               this.drawFullscreen(tShader, programId -> {
                  uploadVec4Array(programId, "ZonePosRad", this.temporalZonePosRad);
                  uploadVec4Array(programId, "ZoneMeta", this.temporalZoneMeta);
               }, null, width, height);

               currentSceneTex = dstTarget.texture();
               this.prevViewProj.set(frame.viewProjection);
               this.prevCamX = frame.camera.x;
               this.prevCamY = frame.camera.y;
               this.prevCamZ = frame.camera.z;
               this.temporalHistoryValid = true;
               this.lastTemporalFrame = this.frameCounter;
               this.lastTemporalWidth = width;
               this.lastTemporalHeight = height;
               this.temporalReadA = !this.temporalReadA;
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.TEMPORAL);
            }
         } else {
            this.temporalHistoryValid = false;
         }

         // ───────────────── 阶段 4c：GPU 2D Verlet 物理曲率波纹 PDE 求解与柯西色散折射 Pass（Stage 4c RIPPLE） ─────────────────
         boolean useGpuVerlet = spec.verletRippleWidth() > 0 && StellarisShaders.verletStepReady() && StellarisShaders.verletApplyReady();
         boolean runVerletSim = useGpuVerlet && (this.rippleReq.hasImpulses() || this.rippleCooldownFrames > 0);
         boolean runAnalyticRipple = !useGpuVerlet && this.rippleReq.hasAnalyticRings() && StellarisShaders.verletApplyReady();
         if (runVerletSim || runAnalyticRipple) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.RIPPLE);
            try (StellarisRenderFence ignoredFence = StellarisRenderFence.enter("ripple")) {
               int activeRippleTex = blueNoiseTex;
               int rw = Math.max(64, spec.verletRippleWidth() > 0 ? spec.verletRippleWidth() : 224);
               int rh = Math.max(36, Math.round(rw * ((float)height / (float)Math.max(1, width))));
               float aspect = (float)width / (float)Math.max(1, height);

               if (runVerletSim) {
                  if (this.rippleReq.hasImpulses()) {
                     // 注入新波源后保持约 1.6s（96 物理帧）自由传播衰减，衰减完毕自动 0 开销休眠
                     this.rippleCooldownFrames = 96;
                  }
                  boolean resized = (rw != this.lastRippleW || rh != this.lastRippleH);
                  boolean ensuredA = this.targets.rippleA.ensure(rw, rh);
                  boolean ensuredB = this.targets.rippleB.ensure(rw, rh);
                  if (resized || ensuredA || ensuredB || !this.rippleHistoryValid || (this.frameCounter - this.lastRippleFrame > 4)) {
                     this.targets.rippleA.clear();
                     this.targets.rippleB.clear();
                     this.rippleReadA = true;
                     this.rippleHistoryValid = false;
                  }

                  // 打包本帧新注入脉冲的屏幕投影坐标（仅在第 1 子步注入一次，防止多子步重复叠能）
                  int impCount = 0;
                  java.util.Arrays.fill(this.rippleImpulseUvRad, 0.0F);
                  Vector4f clipTmp = new Vector4f();
                  for (int i = 0; i < this.rippleReq.impulseCount && impCount < StellarisRippleRequest.MAX_IMPULSES; i++) {
                     Vector3f rel = frame.rel(this.rippleReq.impulseWorldPos[i]);
                     frame.viewProjection.transform(clipTmp.set(rel.x, rel.y, rel.z, 1.0F));
                     if (clipTmp.w <= 0.05F) {
                        continue;
                     }
                     float u = (clipTmp.x / clipTmp.w) * 0.5F + 0.5F;
                     float v = (clipTmp.y / clipTmp.w) * 0.5F + 0.5F;
                     if (u < -0.35F || u > 1.35F || v < -0.35F || v > 1.35F) {
                        continue;
                     }
                     int o = impCount * 4;
                     this.rippleImpulseUvRad[o]     = u;
                     this.rippleImpulseUvRad[o + 1] = v;
                     this.rippleImpulseUvRad[o + 2] = this.rippleReq.impulseRadius[i];
                     this.rippleImpulseUvRad[o + 3] = this.rippleReq.impulseAmplitude[i];
                     impCount++;
                  }

                  // 60Hz 固定步长累加器（每渲染帧至多 2 子步，同时支持高刷与低帧率稳定波速）
                  this.rippleStepAccum = Math.min(0.045F, this.rippleStepAccum + Math.max(0.004F, dtSeconds));
                  int subSteps = 0;
                  while (this.rippleStepAccum >= (1.0F / 60.0F) && subSteps < 2) {
                     this.rippleStepAccum -= (1.0F / 60.0F);
                     subSteps++;
                  }
                  if (subSteps == 0 && (impCount > 0 || !this.rippleHistoryValid)) {
                     subSteps = 1;
                  }

                  RenderSystem.disableDepthTest();
                  RenderSystem.depthMask(false);
                  RenderSystem.disableCull();
                  RenderSystem.disableBlend();

                  ShaderInstance stepShader = StellarisShaders.verletStep;
                  for (int step = 0; step < subSteps; step++) {
                     FxTarget srcR = this.rippleReadA ? this.targets.rippleA : this.targets.rippleB;
                     FxTarget dstR = this.rippleReadA ? this.targets.rippleB : this.targets.rippleA;
                     dstR.bindWrite();
                     RenderSystem.setShaderTexture(0, srcR.texture());
                     this.setCommonUniforms(stepShader, frame, rw, rh, spec);
                     boolean useReproj = (step == 0) && this.rippleHistoryValid;
                     stepShader.safeGetUniform("PrevViewProj").set(useReproj ? this.prevRippleViewProj : frame.viewProjection);
                     int stepImp = (step == 0) ? impCount : 0;
                     stepShader.safeGetUniform("VerletMeta").set((float)stepImp, useReproj ? 1.0F : 0.0F, 0.215F, 0.026F);
                     stepShader.safeGetUniform("VerletTexel").set(1.0F / (float)rw, 1.0F / (float)rh, (float)rw / (float)rh, frame.time);
                     this.drawFullscreen(stepShader, programId -> uploadVec4Array(programId, "ImpulseUvRad", this.rippleImpulseUvRad), null, rw, rh);
                     this.rippleReadA = !this.rippleReadA;
                     this.rippleCooldownFrames = Math.max(0, this.rippleCooldownFrames - 1);
                  }

                  FxTarget latestR = this.rippleReadA ? this.targets.rippleA : this.targets.rippleB;
                  activeRippleTex = latestR.texture();
                  this.prevRippleViewProj.set(frame.viewProjection);
                  this.rippleHistoryValid = true;
                  this.lastRippleW = rw;
                  this.lastRippleH = rh;
                  this.lastRippleFrame = this.frameCounter;
                  if (this.rippleCooldownFrames <= 0) {
                     this.rippleHistoryValid = false;
                  }
               }

               // 打包 BALANCED 档解析波环参数（当 useGpuVerlet == false 时启用）
               int ringCount = 0;
               if (!useGpuVerlet) {
                  java.util.Arrays.fill(this.rippleRingScreen, 0.0F);
                  java.util.Arrays.fill(this.rippleRingMeta, 0.0F);
                  float projScale = Math.abs(frame.projection.m11());
                  Vector4f clipTmp = new Vector4f();
                  for (int i = 0; i < this.rippleReq.analyticRingCount && ringCount < StellarisRippleRequest.MAX_ANALYTIC_RINGS; i++) {
                     Vector3f rel = frame.rel(this.rippleReq.ringWorldPos[i]);
                     frame.viewProjection.transform(clipTmp.set(rel.x, rel.y, rel.z, 1.0F));
                     if (clipTmp.w <= 0.08F) {
                        continue;
                     }
                     float u = (clipTmp.x / clipTmp.w) * 0.5F + 0.5F;
                     float v = (clipTmp.y / clipTmp.w) * 0.5F + 0.5F;
                     float dist = Math.max(0.5F, rel.length());
                     float rUv = Math.min(1.45F, (this.rippleReq.ringWorldRadius[i] * projScale) / dist);
                     int o = ringCount * 4;
                     this.rippleRingScreen[o]     = u;
                     this.rippleRingScreen[o + 1] = v;
                     this.rippleRingScreen[o + 2] = rUv;
                     this.rippleRingScreen[o + 3] = this.rippleReq.ringStrength[i];

                     this.rippleRingMeta[o]     = dist;
                     this.rippleRingMeta[o + 1] = this.rippleReq.ringProgress[i];
                     this.rippleRingMeta[o + 2] = aspect;
                     this.rippleRingMeta[o + 3] = 0.0F;
                     ringCount++;
                  }
               }

               // 双输出应用折射、RGB 柯西色散与波峰曲率焦散（严格挑选与 currentSceneTex/currentEmitTex 双异的乒乓目标，0 自采样）
               this.targets.sceneB.ensure(width, height);
               boolean writeOutB = (currentSceneTex == this.targets.sceneA.colorTexture())
                  || (currentEmitTex == this.targets.sceneA.emitTexture());
               StellarisSceneTarget outRippleScene = writeOutB ? this.targets.sceneB : this.targets.sceneA;
               outRippleScene.bindWriteDual();
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.disableBlend();

               RenderSystem.setShaderTexture(0, currentSceneTex);
               RenderSystem.setShaderTexture(1, depthTex);
               RenderSystem.setShaderTexture(2, activeRippleTex);
               RenderSystem.setShaderTexture(3, blueNoiseTex);

               ShaderInstance applyShader = StellarisShaders.verletApply;
               this.setCommonUniforms(applyShader, frame, width, height, spec);
               applyShader.safeGetUniform("RippleMeta").set(
                  runVerletSim ? 1.0F : 0.0F,
                  (float)ringCount,
                  this.rippleReq.chromaScale,
                  this.rippleReq.glowScale
               );
               applyShader.safeGetUniform("RippleTexel").set(
                  1.0F / (float)rw,
                  1.0F / (float)rh,
                  hasSceneEmit ? 1.0F : 0.0F,
                  QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState.bladePhase()
               );
               final int prevEmitForRipple = currentEmitTex;
               this.drawFullscreen(applyShader, programId -> {
                  bindOptional2D(programId, "PrevSceneEmit", StellarisGlGuard.RELIEF_COLOR_UNIT, prevEmitForRipple);
                  uploadVec4Array(programId, "RingScreen", this.rippleRingScreen);
                  uploadVec4Array(programId, "RingMeta", this.rippleRingMeta);
               }, null, width, height);

               currentSceneTex = outRippleScene.colorTexture();
               currentEmitTex = outRippleScene.emitTexture();
               hasSceneEmit = true;
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.RIPPLE);
            }
         } else {
            this.rippleHistoryValid = false;
         }

         // ───────────────── 阶段 4d：Step 8.2 导演过场淡入/回场交叉融合通道（零自采样写入闲置场景乒乓目标） ─────────────────
         if (hasCutscene) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.CUTSCENE);
            try (StellarisRenderFence ignoredFence = StellarisRenderFence.enter("cutscene_crossfade")) {
               this.targets.sceneB.ensure(width, height);
               boolean writeOutB = (currentSceneTex == this.targets.sceneA.colorTexture())
                  || (currentEmitTex == this.targets.sceneA.emitTexture());
               StellarisSceneTarget outCineScene = writeOutB ? this.targets.sceneB : this.targets.sceneA;
               if (QWQ.QingYi.annihilationblade.stellaris.fx.CinematicSkyPass.renderCutscene(
                  this, cutsceneSnap, this.targets.skyLut, outCineScene, null,
                  currentSceneTex, currentEmitTex, hasSceneEmit, true,
                  blueNoiseTex, blackbodyTex, noise3dTex, diskNoiseTex,
                  width, height, this.frameCounter, spec
               )) {
                  currentSceneTex = outCineScene.colorTexture();
                  currentEmitTex = outCineScene.emitTexture();
                  hasSceneEmit = true;
               }
            } catch (Throwable cineErr) {
               this.cutsceneDegraded = true;
               QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCutsceneController.INSTANCE.clear();
               QWQ.QingYi.annihilationblade.stellaris.fx.CinematicSkyPass.resetDiagnostics();
               Annihilationblade.LOGGER.error("[Stellaris Engine] Cutscene pass degraded safely until resource reload.", cineErr);
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.CUTSCENE);
            }
         }

         // ───────────────── 阶段 4.5（2f）：TBO 万级粒子 + 3D 能量丝带（叠加进 hdrGeo，同步接入 SceneDepth + ReliefMeta + HeavyAux 真前后绕行黑洞） ─────────────────
         if (hasParticles || hasRibbons) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.TBO);
            try (StellarisRenderFence ignoredFence = StellarisRenderFence.enterWithProjection("tbo_particles_ribbons")) {
               this.targets.hdrGeo.bindWrite();
               RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
               modelView.setIdentity();
               modelView.mulPoseMatrix(frame.view);
               RenderSystem.applyModelViewMatrix();
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.enableBlend();
               RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

               int heavyAuxTex = heavyRendered ? this.targets.heavyMrt.auxTexture() : depthTex;
               if (hasParticles) {
                  int drawnParticles = particles.render(
                     frame, depthTex,
                     reliefMetaTex, reliefUvMaxX, reliefUvMaxY, reliefRendered,
                     heavyAuxTex, heavyUvMaxX, heavyUvMaxY, heavyRendered
                  );
                  if (drawnParticles > 0) {
                     hasHdrGeo = true;
                  }
               }
               if (hasRibbons) {
                  int drawnRibbons = ribbons.render(
                     frame, depthTex,
                     reliefMetaTex, reliefUvMaxX, reliefUvMaxY, reliefRendered,
                     heavyAuxTex, heavyUvMaxX, heavyUvMaxY, heavyRendered
                  );
                  if (drawnRibbons > 0) {
                     hasHdrGeo = true;
                  }
               }
               RenderSystem.disableBlend();
            } finally {
               this.gpuTimer.end(StellarisGpuTimer.Stage.TBO);
            }
         }

         boolean anyEmissiveSource = hasHdrGeo || heavyRendered || reliefRendered || hasSceneEmit;

         // ───────────────── 阶段 5a：6 级四源合流 HDR 双频泛光金字塔 ─────────────────
         float bloomStrength = snap.bloomEnabled() ? (snap.bloomStrength() * optics.bloomMultiplier) : 0.0F;
         int bloomTex = 0;
         int bloomDown0Tex = 0;
         int lowestBloomTex = 0;
         if (anyEmissiveSource && bloomStrength > 0.001F && StellarisShaders.bloomDown != null && StellarisShaders.bloomUp != null) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.BLOOM);
            int[] bloomResult = this.runBloomPyramid(
               width, height,
               hasHdrGeo, heavyRendered, reliefRendered, hasSceneEmit,
               heavyUvMaxX, heavyUvMaxY, reliefUvMaxX, reliefUvMaxY,
               reliefColorTex, currentEmitTex
            );
            bloomTex = bloomResult[0];
            lowestBloomTex = bloomResult[1];
            bloomDown0Tex = bloomResult[2];
            this.gpuTimer.end(StellarisGpuTimer.Stage.BLOOM);
         }

         // ───────────────── 阶段 5b：1/4 分辨率 4 趟四源合流变形水平星芒 ─────────────────
         int streakTex = 0;
         float effectiveStreak = snap.anamorphicStreaks() ? optics.streakStrength : 0.0F;
         if (anyEmissiveSource && effectiveStreak > 0.001F && StellarisShaders.anamorphic != null) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.STREAK);
            streakTex = this.runAnamorphicStreak(
               width, height,
               hasHdrGeo, heavyRendered, reliefRendered, hasSceneEmit,
               heavyUvMaxX, heavyUvMaxY, reliefUvMaxX, reliefUvMaxY,
               reliefColorTex, currentEmitTex, optics
            );
            this.gpuTimer.end(StellarisGpuTimer.Stage.STREAK);
         }

         // ───────────────── 阶段 6：连续世界深度 + 3D 浮雕遮挡径向体积光（耶稣光） ─────────────────
         int godRayTex = 0;
         if (anyEmissiveSource && optics.godRayCount > 0 && spec.godRaySteps() > 0 && StellarisShaders.godRays != null) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.GOD_RAYS);
            godRayTex = this.runGodRays(
               frame, width, height, depthTex, blueNoiseTex, bloomDown0Tex,
               hasHdrGeo, heavyRendered, reliefRendered, hasSceneEmit,
               heavyUvMaxX, heavyUvMaxY, reliefUvMaxX, reliefUvMaxY,
               reliefColorTex, reliefMetaTex, currentEmitTex, optics, spec
            );
            this.gpuTimer.end(StellarisGpuTimer.Stage.GOD_RAYS);
         }

         // ───────────────── 阶段 7：基准 1.0 全 GPU 1×1 异步自动曝光（4 源一致测光） ─────────────────
         int exposureTex = 0;
         if (optics.autoExposureWeight > 0.001F && StellarisShaders.exposure != null) {
            this.gpuTimer.begin(StellarisGpuTimer.Stage.EXPOSURE);
            exposureTex = this.runAutoExposure(
               currentSceneTex, lowestBloomTex,
               hasHdrGeo, heavyRendered, reliefRendered, hasSceneEmit,
               heavyUvMaxX, heavyUvMaxY, reliefUvMaxX, reliefUvMaxY,
               reliefColorTex, currentEmitTex, dtSeconds, optics
            );
            this.gpuTimer.end(StellarisGpuTimer.Stage.EXPOSURE);
         }

         // ───────────────── 阶段 8：两阶段 AgX 电影合成 + 完整预合成 Hold-Frame 残像捕获 ─────────────────
         this.gpuTimer.begin(StellarisGpuTimer.Stage.COMPOSITE);
         ImpactFrameSequencer.ResolvedBeat beat = this.impactSequencer.resolve(optics);
         float aberration = optics.aberration * snap.chromaticAberration();
         boolean holdReady = this.holdFrame.active() && (captureHoldThisFrame || this.targets.holdFrame.ready());
         boolean needTwoPassPost = captureHoldThisFrame || optics.zoomBlur > 0.001F || aberration > 0.001F || holdReady || beat.strength() > 0.001F;

         ShaderInstance comp = StellarisShaders.composite;
         int fallbackTex = currentSceneTex;
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.disableBlend();

         RenderSystem.setShaderTexture(0, currentSceneTex);
         RenderSystem.setShaderTexture(1, hasHdrGeo ? this.targets.hdrGeo.texture() : fallbackTex);
         RenderSystem.setShaderTexture(2, heavyRendered ? this.targets.heavyMrt.colorTexture() : fallbackTex);
         RenderSystem.setShaderTexture(3, heavyRendered ? this.targets.heavyMrt.auxTexture() : fallbackTex);
         RenderSystem.setShaderTexture(4, heavyRendered ? this.targets.heavyMrt.emissiveTexture() : fallbackTex);
         RenderSystem.setShaderTexture(5, bloomTex != 0 ? bloomTex : fallbackTex);
         RenderSystem.setShaderTexture(6, streakTex != 0 ? streakTex : fallbackTex);
         RenderSystem.setShaderTexture(7, godRayTex != 0 ? godRayTex : fallbackTex);
         RenderSystem.setShaderTexture(8, hasBody ? this.targets.body.texture() : fallbackTex);
         RenderSystem.setShaderTexture(9, exposureTex != 0 ? exposureTex : fallbackTex);
         RenderSystem.setShaderTexture(10, depthTex);
         RenderSystem.setShaderTexture(11, blueNoiseTex);

         this.setCommonUniforms(comp, frame, width, height, spec);
         comp.safeGetUniform("HeavySize").set(
            heavyRendered ? (float)this.targets.heavyMrt.width() : (float)width,
            heavyRendered ? (float)this.targets.heavyMrt.height() : (float)height
         );
         comp.safeGetUniform("HeavyUvMax").set(heavyUvMaxX, heavyUvMaxY);
         comp.safeGetUniform("ReliefSize").set(
            reliefRendered ? (float)this.targets.relief.width() : (float)width,
            reliefRendered ? (float)this.targets.relief.height() : (float)height
         );
         comp.safeGetUniform("ReliefUvMax").set(reliefUvMaxX, reliefUvMaxY);
         comp.safeGetUniform("LayerWeights").set(
            hasBody ? 1.0F : 0.0F,
            hasHdrGeo ? 1.0F : 0.0F,
            heavyRendered ? 1.0F : 0.0F,
            optics.detailPreservation
         );
         float erasureFlareStrength = Math.min(1.0F, optics.erasureFlare * snap.screenFlash());
         comp.safeGetUniform("ExtraLayerWeights").set(
            reliefRendered ? 1.0F : 0.0F,
            hasSceneEmit ? 1.0F : 0.0F,
            optics.selectiveDarkVeil,
            erasureFlareStrength
         );
         comp.safeGetUniform("OpticsWeights").set(
            bloomTex != 0 ? bloomStrength : 0.0F,
            streakTex != 0 ? effectiveStreak : 0.0F,
            godRayTex != 0 ? 1.0F : 0.0F,
            exposureTex != 0 ? optics.autoExposureWeight : 0.0F
         );
         comp.safeGetUniform("StreakTint").set(optics.streakTintR, optics.streakTintG, optics.streakTintB, 1.0F);
         comp.safeGetUniform("HoldState").set(
            this.holdFrame.tintR(), this.holdFrame.tintG(), this.holdFrame.tintB(), holdReady ? this.holdFrame.strength() : 0.0F
         );
         float flashStrength = optics.flash * snap.screenFlash();
         comp.safeGetUniform("Flash").set(optics.flashR, optics.flashG, optics.flashB, Math.min(1.0F, flashStrength));
         comp.safeGetUniform("Vignette").set(optics.vignetteR, optics.vignetteG, optics.vignetteB, optics.vignette);
         comp.safeGetUniform("PostParams").set(optics.worldDimming, optics.desaturate, aberration, optics.zoomBlur);
         comp.safeGetUniform("Center").set(optics.centerU, optics.centerV);
         comp.safeGetUniform("ImpactMeta").set(
            beat.strength(),
            beat.invert() ? 1.0F : 0.0F,
            beat.edgeWeight(),
            beat.halftoneWeight()
         );
         comp.safeGetUniform("ImpactFg").set(beat.fgR(), beat.fgG(), beat.fgB(), beat.tearOffset());
         comp.safeGetUniform("ImpactBg").set(beat.bgR(), beat.bgG(), beat.bgB(), (float)(beat.beatIndex() & 63));

         final int compSceneEmit = hasSceneEmit ? currentEmitTex : fallbackTex;
         final int compReliefColor = reliefRendered ? reliefColorTex : fallbackTex;
         final int compReliefMeta = reliefRendered ? reliefMetaTex : fallbackTex;
         IntConsumer compExtraBinder = programId -> {
            bindOptional2D(programId, "SceneEmitTex", StellarisGlGuard.SCENE_EMIT_UNIT, compSceneEmit);
            bindOptional2D(programId, "ReliefColorTex", StellarisGlGuard.RELIEF_COLOR_UNIT, compReliefColor);
            bindOptional2D(programId, "ReliefMetaTex", StellarisGlGuard.RELIEF_META_UNIT, compReliefMeta);
         };

         if (needTwoPassPost) {
            StellarisSceneTarget precompTarget = (currentSceneTex == this.targets.sceneA.colorTexture()) ? this.targets.sceneB : this.targets.sceneA;
            precompTarget.ensure(width, height);
            precompTarget.bindWriteSingle();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            comp.safeGetUniform("PostMode").set(1.0F);
            this.drawFullscreen(comp, compExtraBinder, null, width, height);

            // 爆发瞬间直接从完整线性 HDR 预合成画面（含 Body / 3D 浮雕 / 泛光 / 星芒 / 体积光）捕获视网膜残像！
            if (captureHoldThisFrame && StellarisShaders.holdCopy != null) {
               int hw = Math.max(2, width / 2);
               int hh = Math.max(2, height / 2);
               this.targets.holdFrame.ensure(hw, hh);
               this.targets.holdFrame.bindWrite();
               RenderSystem.disableBlend();
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.setShaderTexture(0, precompTarget.colorTexture());
               ShaderInstance holdCopy = StellarisShaders.holdCopy;
               holdCopy.safeGetUniform("TexelSize").set(1.0F / width, 1.0F / height);
               this.drawFullscreen(holdCopy, null, null, hw, hh);
            }

            main.bindWrite(true);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            RenderSystem.setShaderTexture(0, precompTarget.colorTexture());
            RenderSystem.setShaderTexture(1, (holdReady && this.targets.holdFrame.ready()) ? this.targets.holdFrame.texture() : precompTarget.colorTexture());
            RenderSystem.setShaderTexture(11, blueNoiseTex);
            comp.safeGetUniform("PostMode").set(2.0F);
            this.drawFullscreen(comp, null, null, width, height);
         } else {
            main.bindWrite(true);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            comp.safeGetUniform("PostMode").set(0.0F);
            this.drawFullscreen(comp, compExtraBinder, null, width, height);
         }
         if (hasCutscene && cutsceneSnap.letterboxAmount() > 0.002F) {
            QWQ.QingYi.annihilationblade.stellaris.fx.CinematicSkyPass.renderLetterboxBars(width, height, cutsceneSnap.letterboxAmount());
         }
         this.gpuTimer.end(StellarisGpuTimer.Stage.COMPOSITE);

         this.gpuTimer.endFrame();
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

   /**
    * Step 8.2 满屏三幕导演过场零世界开销快速通道：
    * 跳过全部世界场景/几何/MRT/粒子阶段，执行 S1 / S1→S2 拉伸溶解 / S2 / S3 双输出渲染，
    * 完整接入 6 级 Bloom、变形星芒、10-tap 径向缩放模糊、RGB 微色差、选择性保高光黑丝绒暗帷幕与 AgX 电影合成，
    * 最后以零开销 {@code glScissor} 裁出绝对锋利无污染的 2.39:1 纯黑电影边。
    */
   private boolean runFullCutsceneFastPath(
      FxFrame frame,
      QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCutsceneController.FrameSnapshot cutsceneSnap,
      int depthTex,
      int blueNoiseTex,
      int blackbodyTex,
      int noise3dTex,
      int diskNoiseTex,
      int width,
      int height,
      StellarisQuality.Spec spec,
      StellarisConfigSnapshot snap,
      StellarisOpticsState optics,
      RenderTarget main
   ) {
      this.gpuTimer.begin(StellarisGpuTimer.Stage.CUTSCENE);
      boolean rendered = false;
      try (StellarisRenderFence ignoredFence = StellarisRenderFence.enter("cutscene_full")) {
         this.targets.sceneA.ensure(width, height);
         this.targets.sceneB.ensure(width, height);
         rendered = QWQ.QingYi.annihilationblade.stellaris.fx.CinematicSkyPass.renderCutscene(
            this, cutsceneSnap, this.targets.skyLut, this.targets.sceneA, this.targets.sceneB,
            0, 0, false, false,
            blueNoiseTex, blackbodyTex, noise3dTex, diskNoiseTex,
            width, height, this.frameCounter, spec
         );
      } catch (Throwable cineErr) {
         this.cutsceneDegraded = true;
         QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCutsceneController.INSTANCE.clear();
         QWQ.QingYi.annihilationblade.stellaris.fx.CinematicSkyPass.resetDiagnostics();
         Annihilationblade.LOGGER.error("[Stellaris Engine] Fullscreen cutscene fast-path degraded safely until resource reload.", cineErr);
         rendered = false;
      } finally {
         this.gpuTimer.end(StellarisGpuTimer.Stage.CUTSCENE);
      }
      if (!rendered) {
         return false;
      }

      int sceneTex = this.targets.sceneA.colorTexture();
      int emitTex = this.targets.sceneA.emitTexture();

      // 6 级双频泛光（吸收过场高能自发光 outEmit）
      float bloomStrength = snap.bloomEnabled() ? (snap.bloomStrength() * optics.bloomMultiplier) : 0.0F;
      int bloomTex = 0;
      if (bloomStrength > 0.001F && StellarisShaders.bloomDown != null && StellarisShaders.bloomUp != null) {
         this.gpuTimer.begin(StellarisGpuTimer.Stage.BLOOM);
         int[] bloomResult = this.runBloomPyramid(
            width, height,
            false, false, false, true,
            1.0F, 1.0F, 1.0F, 1.0F,
            emitTex, emitTex
         );
         bloomTex = bloomResult[0];
         this.gpuTimer.end(StellarisGpuTimer.Stage.BLOOM);
      }

      // 1/4 分辨率电影级变形水平星芒
      int streakTex = 0;
      float effectiveStreak = snap.anamorphicStreaks() ? optics.streakStrength : 0.0F;
      if (effectiveStreak > 0.001F && StellarisShaders.anamorphic != null) {
         this.gpuTimer.begin(StellarisGpuTimer.Stage.STREAK);
         streakTex = this.runAnamorphicStreak(
            width, height,
            false, false, false, true,
            1.0F, 1.0F, 1.0F, 1.0F,
            emitTex, emitTex, optics
         );
         this.gpuTimer.end(StellarisGpuTimer.Stage.STREAK);
      }

      // AgX 电影合成（支持 S2/S3 10-tap 蓝噪径向缩放模糊与微色差两阶段后处理）+ 零开销 2.39:1 纯黑宽银幕黑边
      this.gpuTimer.begin(StellarisGpuTimer.Stage.COMPOSITE);
      ShaderInstance comp = StellarisShaders.composite;
      float aberration = optics.aberration * snap.chromaticAberration();
      boolean needTwoPassPost = optics.zoomBlur > 0.001F || aberration > 0.001F;
      float flashStrength = optics.flash * snap.screenFlash();

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.disableBlend();

      RenderSystem.setShaderTexture(0, sceneTex);
      RenderSystem.setShaderTexture(1, sceneTex);
      RenderSystem.setShaderTexture(2, sceneTex);
      RenderSystem.setShaderTexture(3, sceneTex);
      RenderSystem.setShaderTexture(4, sceneTex);
      RenderSystem.setShaderTexture(5, bloomTex != 0 ? bloomTex : sceneTex);
      RenderSystem.setShaderTexture(6, streakTex != 0 ? streakTex : sceneTex);
      RenderSystem.setShaderTexture(7, sceneTex);
      RenderSystem.setShaderTexture(8, sceneTex);
      RenderSystem.setShaderTexture(9, sceneTex);
      RenderSystem.setShaderTexture(10, depthTex);
      RenderSystem.setShaderTexture(11, blueNoiseTex);

      this.setCommonUniforms(comp, frame, width, height, spec);
      comp.safeGetUniform("HeavySize").set((float)width, (float)height);
      comp.safeGetUniform("HeavyUvMax").set(1.0F, 1.0F);
      comp.safeGetUniform("ReliefSize").set((float)width, (float)height);
      comp.safeGetUniform("ReliefUvMax").set(1.0F, 1.0F);
      comp.safeGetUniform("LayerWeights").set(0.0F, 0.0F, 0.0F, 0.0F);
      comp.safeGetUniform("ExtraLayerWeights").set(0.0F, 1.0F, optics.selectiveDarkVeil, 0.0F);
      comp.safeGetUniform("OpticsWeights").set(
         bloomTex != 0 ? bloomStrength : 0.0F,
         streakTex != 0 ? effectiveStreak : 0.0F,
         0.0F,
         0.0F
      );
      comp.safeGetUniform("StreakTint").set(optics.streakTintR, optics.streakTintG, optics.streakTintB, 1.0F);
      comp.safeGetUniform("HoldState").set(1.0F, 1.0F, 1.0F, 0.0F);
      comp.safeGetUniform("Flash").set(optics.flashR, optics.flashG, optics.flashB, Math.min(1.0F, flashStrength));
      comp.safeGetUniform("Vignette").set(0.01F, 0.02F, 0.06F, optics.vignette);
      comp.safeGetUniform("PostParams").set(0.0F, 0.0F, aberration, optics.zoomBlur);
      comp.safeGetUniform("Center").set(optics.centerU, optics.centerV);
      comp.safeGetUniform("ImpactMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
      comp.safeGetUniform("ImpactFg").set(1.0F, 1.0F, 1.0F, 0.0F);
      comp.safeGetUniform("ImpactBg").set(0.0F, 0.0F, 0.0F, 0.0F);

      IntConsumer extraBinder = programId -> {
         bindOptional2D(programId, "SceneEmitTex", StellarisGlGuard.SCENE_EMIT_UNIT, emitTex);
         bindOptional2D(programId, "ReliefColorTex", StellarisGlGuard.RELIEF_COLOR_UNIT, sceneTex);
         bindOptional2D(programId, "ReliefMetaTex", StellarisGlGuard.RELIEF_META_UNIT, depthTex);
      };

      if (needTwoPassPost) {
         // 阶段 1：写入闲置 sceneB（绝不自采样 sceneA）
         this.targets.sceneB.ensure(width, height);
         this.targets.sceneB.bindWriteSingle();
         comp.safeGetUniform("PostMode").set(1.0F);
         this.drawFullscreen(comp, extraBinder, null, width, height);

         // 阶段 2：在主目标执行 10-tap 蓝噪径向缩放模糊 + RGB 微色差 + IEC sRGB 输出
         main.bindWrite(true);
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.disableBlend();
         RenderSystem.setShaderTexture(0, this.targets.sceneB.colorTexture());
         RenderSystem.setShaderTexture(1, this.targets.sceneB.colorTexture());
         RenderSystem.setShaderTexture(11, blueNoiseTex);
         comp.safeGetUniform("PostMode").set(2.0F);
         this.drawFullscreen(comp, null, null, width, height);
      } else {
         main.bindWrite(true);
         comp.safeGetUniform("PostMode").set(0.0F);
         this.drawFullscreen(comp, extraBinder, null, width, height);
      }

      QWQ.QingYi.annihilationblade.stellaris.fx.CinematicSkyPass.renderLetterboxBars(width, height, cutsceneSnap.letterboxAmount());
      this.gpuTimer.end(StellarisGpuTimer.Stage.COMPOSITE);
      return true;
   }

   /** 执行 3D 物理圆管浮雕法阵步进通道（最多 8 座并行 + 视锥外裁剪 + 联合 Scissor）。 */
   private boolean runReliefPass(
      FxFrame frame,
      List<StellarisReliefArray> rawArrays,
      int depthTex,
      int width,
      int height,
      StellarisQuality.Spec spec
   ) {
      ShaderInstance shader = StellarisShaders.relief;
      if (shader == null || !this.targets.runeCache.ready()) {
         return false;
      }

      int visibleCount = 0;
      float unionMinU = 1.0F;
      float unionMinV = 1.0F;
      float unionMaxU = 0.0F;
      float unionMaxV = 0.0F;

      for (int i = 0; i < rawArrays.size() && visibleCount < StellarisReliefArray.MAX_ARRAYS; i++) {
         StellarisReliefArray arr = rawArrays.get(i);
         if (arr.reveal() <= 0.005F || arr.intensity() <= 0.005F || arr.opacity() <= 0.002F) {
            continue;
         }
         StellarisPass.ScreenRect rect = StellarisPass.projectSphereRect(frame, arr.center(), arr.radius() * 1.24F);
         if (rect != null && rect.empty()) {
            continue;
         }
         float minU = rect == null ? 0.0F : Math.max(0.0F, rect.minU() - 0.015F);
         float minV = rect == null ? 0.0F : Math.max(0.0F, rect.minV() - 0.015F);
         float maxU = rect == null ? 1.0F : Math.min(1.0F, rect.maxU() + 0.015F);
         float maxV = rect == null ? 1.0F : Math.min(1.0F, rect.maxV() + 0.015F);

         unionMinU = Math.min(unionMinU, minU);
         unionMinV = Math.min(unionMinV, minV);
         unionMaxU = Math.max(unionMaxU, maxU);
         unionMaxV = Math.max(unionMaxV, maxV);

         Vector3f rel = frame.rel(arr.center());
         int o = visibleCount * 4;
         this.reliefCenterRadius[o]     = rel.x;
         this.reliefCenterRadius[o + 1] = rel.y;
         this.reliefCenterRadius[o + 2] = rel.z;
         this.reliefCenterRadius[o + 3] = arr.radius();

         this.reliefNormalSpin[o]     = arr.normal().x;
         this.reliefNormalSpin[o + 1] = arr.normal().y;
         this.reliefNormalSpin[o + 2] = arr.normal().z;
         this.reliefNormalSpin[o + 3] = arr.outerSpinRad();

         this.reliefMotion[o]     = arr.innerSpinRad();
         this.reliefMotion[o + 1] = arr.tubeScale();
         this.reliefMotion[o + 2] = arr.reveal();
         this.reliefMotion[o + 3] = arr.intensity();

         this.reliefColor[o]     = srgbToLinear(((arr.rgb() >> 16) & 0xFF) / 255.0F);
         this.reliefColor[o + 1] = srgbToLinear(((arr.rgb() >> 8) & 0xFF) / 255.0F);
         this.reliefColor[o + 2] = srgbToLinear((arr.rgb() & 0xFF) / 255.0F);
         this.reliefColor[o + 3] = (float)arr.variant();

         this.reliefViewBounds[o]     = minU;
         this.reliefViewBounds[o + 1] = minV;
         this.reliefViewBounds[o + 2] = maxU;
         this.reliefViewBounds[o + 3] = maxV;

         this.reliefFade[o]     = arr.opacity();
         this.reliefFade[o + 1] = arr.innerClearRadius();
         this.reliefFade[o + 2] = 0.0F;
         this.reliefFade[o + 3] = 0.0F;

         visibleCount++;
      }

      if (visibleCount <= 0 || unionMaxU <= unionMinU || unionMaxV <= unionMinV) {
         return false;
      }

      int allocW = Math.max(2, Math.round(width * spec.heavyScaleMax()));
      int allocH = Math.max(2, Math.round(height * spec.heavyScaleMax()));
      this.targets.relief.ensureAllocated(allocW, allocH);

      float scale = this.quality.currentHeavyScale();
      int activeW = Math.max(2, Math.min(allocW, Math.round(width * scale)));
      int activeH = Math.max(2, Math.min(allocH, Math.round(height * scale)));
      this.targets.relief.bindAndClearActive(activeW, activeH);

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.disableBlend();
      RenderSystem.setShaderTexture(0, depthTex);
      RenderSystem.setShaderTexture(1, this.targets.runeCache.texture());

      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("InvView").set(frame.inverseView);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)activeW, (float)activeH);
      shader.safeGetUniform("ReliefConfig").set((float)visibleCount, (float)this.targets.runeCache.size(), (float)spec.reliefSteps(), 0.0F);

      StellarisPass.ScreenRect unionRect = (unionMinU <= 0.005F && unionMinV <= 0.005F && unionMaxU >= 0.995F && unionMaxV >= 0.995F)
         ? null
         : new StellarisPass.ScreenRect(unionMinU, unionMinV, unionMaxU, unionMaxV);

      IntConsumer arrayUploader = programId -> {
         uploadVec4Array(programId, "ArrayCenterRadius", this.reliefCenterRadius);
         uploadVec4Array(programId, "ArrayNormalSpin", this.reliefNormalSpin);
         uploadVec4Array(programId, "ArrayMotion", this.reliefMotion);
         uploadVec4Array(programId, "ArrayColor", this.reliefColor);
         uploadVec4Array(programId, "ArrayViewBounds", this.reliefViewBounds);
         uploadVec4Array(programId, "ArrayFade", this.reliefFade);
      };
      this.drawFullscreen(shader, arrayUploader, unionRect, activeW, activeH);
      return true;
   }

   /** 运行 6 级四源合流双频泛光金字塔，返回 {@code {最终升采样纹理, 最低级降采样纹理, 首级降采样纹理 bloomDown[0]}}。 */
   private int[] runBloomPyramid(
      int width, int height,
      boolean hasHdrGeo, boolean hasHeavyMrt, boolean hasRelief, boolean hasSceneEmit,
      float heavyUvMaxX, float heavyUvMaxY, float reliefUvMaxX, float reliefUvMaxY,
      int reliefColorTex, int sceneEmitTex
   ) {
      ShaderInstance down = StellarisShaders.bloomDown;
      ShaderInstance up = StellarisShaders.bloomUp;
      int levels = 0;
      int srcW = width;
      int srcH = height;
      int safeFallback = hasHdrGeo ? this.targets.hdrGeo.texture()
         : (hasHeavyMrt ? this.targets.heavyMrt.emissiveTexture()
         : (hasRelief ? reliefColorTex : sceneEmitTex));
      int srcTex = hasHdrGeo ? this.targets.hdrGeo.texture() : safeFallback;
      int heavyEmissiveTex = hasHeavyMrt ? this.targets.heavyMrt.emissiveTexture() : safeFallback;
      int reliefTex = hasRelief ? reliefColorTex : safeFallback;
      int emitTex = hasSceneEmit ? sceneEmitTex : safeFallback;
      RenderSystem.disableBlend();

      for (int i = 0; i < StellarisTargets.BLOOM_LEVELS; i++) {
         int w = width >> (i + 1);
         int h = height >> (i + 1);
         if (w < 2 || h < 2) {
            break;
         }
         FxTarget target = this.targets.bloomDown[i];
         target.ensure(w, h);
         target.bindWrite();
         RenderSystem.setShaderTexture(0, srcTex);
         RenderSystem.setShaderTexture(1, i == 0 ? heavyEmissiveTex : srcTex);
         RenderSystem.setShaderTexture(2, i == 0 ? reliefTex : srcTex);
         RenderSystem.setShaderTexture(3, i == 0 ? emitTex : srcTex);
         down.safeGetUniform("TexelSize").set(1.0F / srcW, 1.0F / srcH);
         down.safeGetUniform("HeavyUvMax").set(heavyUvMaxX, heavyUvMaxY);
         down.safeGetUniform("ReliefUvMax").set(reliefUvMaxX, reliefUvMaxY);
         down.safeGetUniform("Prefilter").set(i == 0 ? 1.0F : 0.0F);
         if (i == 0) {
            down.safeGetUniform("LayerWeights").set(
               hasHdrGeo ? 1.0F : 0.0F,
               hasHeavyMrt ? 1.0F : 0.0F,
               hasRelief ? 1.0F : 0.0F,
               hasSceneEmit ? 1.0F : 0.0F
            );
         } else {
            down.safeGetUniform("LayerWeights").set(1.0F, 0.0F, 0.0F, 0.0F);
         }
         this.drawFullscreen(down, null, null, w, h);
         srcTex = target.texture();
         srcW = w;
         srcH = h;
         levels++;
      }

      if (levels == 0) {
         return new int[]{0, 0, 0};
      }
      int down0Tex = this.targets.bloomDown[0].texture();
      int lowestTex = this.targets.bloomDown[levels - 1].texture();
      int lowerTex = lowestTex;
      int lowerW = this.targets.bloomDown[levels - 1].width();
      int lowerH = this.targets.bloomDown[levels - 1].height();

      for (int i = levels - 2; i >= 0; i--) {
         FxTarget target = this.targets.bloomUp[i];
         int tw = this.targets.bloomDown[i].width();
         int th = this.targets.bloomDown[i].height();
         target.ensure(tw, th);
         target.bindWrite();
         RenderSystem.setShaderTexture(0, lowerTex);
         RenderSystem.setShaderTexture(1, this.targets.bloomDown[i].texture());
         up.safeGetUniform("TexelSize").set(1.0F / lowerW, 1.0F / lowerH);
         float scatter = i >= 2 ? 0.72F : 0.54F;
         float radius = i >= 2 ? 1.15F : 0.92F;
         up.safeGetUniform("BlendParams").set(radius, scatter);
         this.drawFullscreen(up, null, null, tw, th);
         lowerTex = target.texture();
         lowerW = tw;
         lowerH = th;
      }
      return new int[]{lowerTex, lowestTex, down0Tex};
   }

   /** 运行 1/4 分辨率 4 趟四源合流屏宽归一化变形水平星芒（Anamorphic Streak）。 */
   private int runAnamorphicStreak(
      int width, int height,
      boolean hasHdrGeo, boolean hasHeavyMrt, boolean hasRelief, boolean hasSceneEmit,
      float heavyUvMaxX, float heavyUvMaxY, float reliefUvMaxX, float reliefUvMaxY,
      int reliefColorTex, int sceneEmitTex,
      StellarisOpticsState optics
   ) {
      ShaderInstance shader = StellarisShaders.anamorphic;
      int sw = Math.max(4, width / 4);
      int sh = Math.max(4, height / 4);
      this.targets.streakA.ensure(sw, sh);
      this.targets.streakB.ensure(sw, sh);
      RenderSystem.disableBlend();

      this.targets.streakA.bindWrite();
      int safeFallback = hasHdrGeo ? this.targets.hdrGeo.texture()
         : (hasHeavyMrt ? this.targets.heavyMrt.emissiveTexture()
         : (hasRelief ? reliefColorTex : sceneEmitTex));
      RenderSystem.setShaderTexture(0, hasHdrGeo ? this.targets.hdrGeo.texture() : safeFallback);
      RenderSystem.setShaderTexture(1, hasHeavyMrt ? this.targets.heavyMrt.emissiveTexture() : safeFallback);
      RenderSystem.setShaderTexture(2, hasRelief ? reliefColorTex : safeFallback);
      RenderSystem.setShaderTexture(3, hasSceneEmit ? sceneEmitTex : safeFallback);
      shader.safeGetUniform("TexelSize").set(1.0F / sw, 1.0F / sh);
      shader.safeGetUniform("HeavyUvMax").set(heavyUvMaxX, heavyUvMaxY);
      shader.safeGetUniform("ReliefUvMax").set(reliefUvMaxX, reliefUvMaxY);
      shader.safeGetUniform("PassParams").set(0.0F, optics.streakThreshold, 0.0F, 0.0F);
      shader.safeGetUniform("LayerWeights").set(
         hasHdrGeo ? 1.0F : 0.0F,
         hasHeavyMrt ? 1.0F : 0.0F,
         hasRelief ? 1.0F : 0.0F,
         hasSceneEmit ? 1.0F : 0.0F
      );
      this.drawFullscreen(shader, null, null, sw, sh);

      float resScale = Math.max(0.5F, sw / 480.0F);
      float[] strides = new float[]{1.0F, 2.2F, 4.8F, 10.5F};
      float[] decays = new float[]{0.84F, 0.82F, 0.78F, 0.74F};
      boolean readA = true;
      for (int p = 0; p < strides.length; p++) {
         FxTarget src = readA ? this.targets.streakA : this.targets.streakB;
         FxTarget dst = readA ? this.targets.streakB : this.targets.streakA;
         dst.bindWrite();
         RenderSystem.setShaderTexture(0, src.texture());
         RenderSystem.setShaderTexture(1, src.texture());
         RenderSystem.setShaderTexture(2, src.texture());
         RenderSystem.setShaderTexture(3, src.texture());
         shader.safeGetUniform("TexelSize").set(1.0F / sw, 1.0F / sh);
         shader.safeGetUniform("HeavyUvMax").set(1.0F, 1.0F);
         shader.safeGetUniform("ReliefUvMax").set(1.0F, 1.0F);
         shader.safeGetUniform("PassParams").set(1.0F, strides[p] * resScale, decays[p], 0.0F);
         shader.safeGetUniform("LayerWeights").set(1.0F, 0.0F, 0.0F, 0.0F);
         this.drawFullscreen(shader, null, null, sw, sh);
         readA = !readA;
      }
      return (readA ? this.targets.streakA : this.targets.streakB).texture();
   }

   /** 运行带连续世界深度 + 3D 浮雕法阵遮挡的自发光专属径向体积光（耶稣光）。 */
   private int runGodRays(
      FxFrame frame, int width, int height, int depthTex, int blueNoiseTex, int bloomDown0Tex,
      boolean hasHdrGeo, boolean hasHeavyMrt, boolean hasRelief, boolean hasSceneEmit,
      float heavyUvMaxX, float heavyUvMaxY, float reliefUvMaxX, float reliefUvMaxY,
      int reliefColorTex, int reliefMetaTex, int sceneEmitTex,
      StellarisOpticsState optics, StellarisQuality.Spec spec
   ) {
      ShaderInstance shader = StellarisShaders.godRays;
      int gw = spec.fullResGodRays() ? width : Math.max(2, width / 2);
      int gh = spec.fullResGodRays() ? height : Math.max(2, height / 2);
      this.targets.godRays.ensure(gw, gh);
      this.targets.godRays.bindWrite();
      RenderSystem.disableBlend();

      boolean usePrefiltered = bloomDown0Tex != 0;
      int safeFallback = usePrefiltered ? bloomDown0Tex
         : (hasHdrGeo ? this.targets.hdrGeo.texture()
         : (hasHeavyMrt ? this.targets.heavyMrt.emissiveTexture()
         : (hasRelief ? reliefColorTex : sceneEmitTex)));
      int primaryTex = usePrefiltered ? bloomDown0Tex : (hasHdrGeo ? this.targets.hdrGeo.texture() : safeFallback);
      RenderSystem.setShaderTexture(0, primaryTex);
      RenderSystem.setShaderTexture(1, hasHeavyMrt ? this.targets.heavyMrt.emissiveTexture() : safeFallback);
      RenderSystem.setShaderTexture(2, blueNoiseTex);
      RenderSystem.setShaderTexture(3, depthTex);
      RenderSystem.setShaderTexture(4, hasRelief ? reliefMetaTex : depthTex);
      RenderSystem.setShaderTexture(5, hasRelief ? reliefColorTex : safeFallback);
      RenderSystem.setShaderTexture(6, hasSceneEmit ? sceneEmitTex : safeFallback);

      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)gw, (float)gh);
      shader.safeGetUniform("HeavyUvMax").set(heavyUvMaxX, heavyUvMaxY);
      shader.safeGetUniform("ReliefUvMax").set(reliefUvMaxX, reliefUvMaxY);
      shader.safeGetUniform("Meta").set(
         (float)spec.godRaySteps(),
         (float)(this.frameCounter & 1023),
         usePrefiltered ? 1.0F : 0.0F,
         hasRelief ? 1.0F : 0.0F
      );
      shader.safeGetUniform("FallbackWeights").set(
         hasHdrGeo ? 1.0F : 0.0F,
         hasHeavyMrt ? 1.0F : 0.0F,
         hasRelief ? 1.0F : 0.0F,
         hasSceneEmit ? 1.0F : 0.0F
      );
      shader.safeGetUniform("Source0").set(optics.godRayU[0], optics.godRayV[0], optics.godRayStrength[0], optics.godRayDecay[0]);
      shader.safeGetUniform("Color0").set(optics.godRayR[0], optics.godRayG[0], optics.godRayB[0], optics.godRayDist[0]);
      float s1 = optics.godRayCount >= 2 ? optics.godRayStrength[1] : 0.0F;
      shader.safeGetUniform("Source1").set(optics.godRayU[1], optics.godRayV[1], s1, optics.godRayDecay[1]);
      shader.safeGetUniform("Color1").set(optics.godRayR[1], optics.godRayG[1], optics.godRayB[1], optics.godRayDist[1]);
      this.drawFullscreen(shader, null, null, gw, gh);
      return this.targets.godRays.texture();
   }

   /** 在 1×1 RG16F 双缓冲目标上纯 GPU 计算基准 1.0 防过曝自动曝光（4 源一致测光）。 */
   private int runAutoExposure(
      int sceneTex, int lowestBloomTex,
      boolean hasHdrGeo, boolean hasHeavyMrt, boolean hasRelief, boolean hasSceneEmit,
      float heavyUvMaxX, float heavyUvMaxY, float reliefUvMaxX, float reliefUvMaxY,
      int reliefColorTex, int sceneEmitTex,
      float dtSeconds, StellarisOpticsState optics
   ) {
      ShaderInstance shader = StellarisShaders.exposure;
      FxTarget prev = this.autoExposure.previousTarget(this.targets);
      FxTarget curr = this.autoExposure.currentTarget(this.targets);
      prev.ensure(1, 1);
      curr.ensure(1, 1);
      curr.bindWrite();
      RenderSystem.disableBlend();

      boolean hasBloom = lowestBloomTex != 0;
      RenderSystem.setShaderTexture(0, sceneTex);
      RenderSystem.setShaderTexture(1, hasBloom ? lowestBloomTex : (hasHdrGeo ? this.targets.hdrGeo.texture() : sceneTex));
      RenderSystem.setShaderTexture(2, prev.texture());
      RenderSystem.setShaderTexture(3, hasHeavyMrt ? this.targets.heavyMrt.emissiveTexture() : sceneTex);
      RenderSystem.setShaderTexture(4, hasRelief ? reliefColorTex : sceneTex);
      RenderSystem.setShaderTexture(5, hasSceneEmit ? sceneEmitTex : sceneTex);
      shader.safeGetUniform("HeavyUvMax").set(heavyUvMaxX, heavyUvMaxY);
      shader.safeGetUniform("ReliefUvMax").set(reliefUvMaxX, reliefUvMaxY);
      shader.safeGetUniform("AdaptParams").set(
         dtSeconds,
         AutoExposure.TAU_DARKEN,
         AutoExposure.TAU_BRIGHTEN,
         this.autoExposure.initialized() ? 1.0F : 0.0F
      );
      shader.safeGetUniform("ExposureBounds").set(
         optics.exposureThreshold,
         optics.exposureMin,
         optics.exposureSlope,
         0.0F
      );
      shader.safeGetUniform("SourceFlags").set(
         hasBloom ? 1.0F : 0.0F,
         hasHdrGeo ? 1.0F : 0.0F,
         hasHeavyMrt ? 1.0F : 0.0F,
         hasRelief ? 1.0F : 0.0F
      );
      shader.safeGetUniform("ExtraFlags").set(hasSceneEmit ? 1.0F : 0.0F, 0.0F, 0.0F, 0.0F);
      this.drawFullscreen(shader, null, null, 1, 1);
      this.autoExposure.markUpdated();
      return this.autoExposure.readableTexture(this.targets);
   }

   private void setCommonUniforms(ShaderInstance shader, FxFrame frame, int outW, int outH, StellarisQuality.Spec spec) {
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

   private static float srgbToLinear(float c) {
      if (c <= 0.04045F) {
         return c / 12.92F;
      }
      return (float)Math.pow((c + 0.055) / 1.055, 2.4);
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
         if (scissorApplied) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
         }
      }
   }

   void drawWarmupDummy(ShaderInstance shader, int dummy2dTex) {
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
      StellarisTboShaders.INSTANCE.destroyGlObjects();
      StellarisBladeShellCache.INSTANCE.clear();
      StellarisBladeRenderTypes.clearCaches();
      StellarisBladeRenderQueue.clearVboCache();
      StellarisBladeRenderQueue.beginWorldFrame();
      StellarisHandPostPass.INSTANCE.release();
      QWQ.QingYi.annihilationblade.stellaris.ui.LiquidGlassTooltipPass.INSTANCE.release();
      StellarisGuiHaloRenderer.destroy();
      QWQ.QingYi.annihilationblade.stellaris.fx.StellarisLightningRenderer.destroy();
      QWQ.QingYi.annihilationblade.stellaris.fx.CurvatureDomainFx.destroySharedBuffers();
      QWQ.QingYi.annihilationblade.stellaris.fx.StellarisGravityFunnelRenderer.destroy();
      QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCurvatureCageRenderer.destroy();
      QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCurvatureGhostRenderer.destroy();
      QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCurvatureShockwaveRenderer.destroy();
      QWQ.QingYi.annihilationblade.stellaris.fx.StellarisVacuumBubbleRenderer.destroy();
      this.resetTemporalHistory();
      this.resetRippleSim();
      this.resetCloudHistory();
      StellarisShadowProxy.INSTANCE.clear();
      this.gpuTimer.destroy();
      this.warmup.destroy();
      this.autoExposure.reset();
      this.holdFrame.reset();
      this.impactSequencer.resetSession();
      this.lastFrameNs = 0L;
      if (this.fullscreenVbo != null) {
         RenderSystem.assertOnRenderThread();
         this.fullscreenVbo.close();
         this.fullscreenVbo = null;
      }
   }
}
