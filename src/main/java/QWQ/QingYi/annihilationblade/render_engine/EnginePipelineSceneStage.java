package QWQ.QingYi.annihilationblade.render_engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.modern_ui.ModernUiInscriptionAtlas;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.target.FxTarget;
import QWQ.QingYi.annihilationblade.render_engine.gl.DiagnosticProfiler;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import QWQ.QingYi.annihilationblade.render_engine.capture.CinemaTextures;
import QWQ.QingYi.annihilationblade.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.gl.GpuTimer;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.gl.RenderFence;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationblade.render_engine.target.ReliefArray;
import QWQ.QingYi.annihilationblade.render_engine.target.SceneTarget;
import QWQ.QingYi.annihilationblade.render_engine.target.EngineTargets;
/**
 * 星穹主帧图世界场景与重型场阶段执行器（自 {@link EnginePipeline} 拆出）。
 * <p>
 * 负责 Stage 0b（3D 物理圆管浮雕法阵）、Stage 2e（全天体积星海穹顶 + 2×2 棋盘 Beer-Powder 体积云洞）、
 * Stage 3（3 附件动态分辨率重型 MRT 黑洞）、Stage 4（局部防互吞双输出场景改写）、Stage 4b（时间膨胀历史重投影）、
 * Stage 4c（GPU 2D Verlet 曲率波场）以及 Stage 4d（导演过场交叉融合），并内聚管理相关时域历史缓冲状态。
 */
@OnlyIn(Dist.CLIENT)
final class EnginePipelineSceneStage {
   // 复用 3D 浮雕法阵 uniform 上传缓冲（零 GC）
   private final float[] reliefCenterRadius = new float[ReliefArray.MAX_ARRAYS * 4];
   private final float[] reliefNormalSpin = new float[ReliefArray.MAX_ARRAYS * 4];
   private final float[] reliefMotion = new float[ReliefArray.MAX_ARRAYS * 4];
   private final float[] reliefColor = new float[ReliefArray.MAX_ARRAYS * 4];
   private final float[] reliefViewBounds = new float[ReliefArray.MAX_ARRAYS * 4];
   private final float[] reliefFade = new float[ReliefArray.MAX_ARRAYS * 4];

   // Stage 4b 局部历史帧时间重投影状态与零 GC 上传缓冲
   final TemporalRequest temporalReq = new TemporalRequest();
   private final float[] temporalZonePosRad = new float[TemporalRequest.MAX_ZONES * 4];
   private final float[] temporalZoneMeta = new float[TemporalRequest.MAX_ZONES * 4];
   private final Matrix4f prevViewProj = new Matrix4f();
   private double prevCamX;
   private double prevCamY;
   private double prevCamZ;
   private boolean temporalHistoryValid;
   private boolean temporalReadA = true;
   private int lastTemporalFrame = -999;
   private int lastTemporalWidth;
   private int lastTemporalHeight;

   // Stage 4c GPU 2D Verlet 物理曲率波纹求解器状态
   final RippleRequest rippleReq = new RippleRequest();
   private final float[] rippleImpulseUvRad = new float[RippleRequest.MAX_IMPULSES * 4];
   private final float[] rippleRingScreen = new float[RippleRequest.MAX_ANALYTIC_RINGS * 4];
   private final float[] rippleRingMeta = new float[RippleRequest.MAX_ANALYTIC_RINGS * 4];
   private final Matrix4f prevRippleViewProj = new Matrix4f();
   private boolean rippleHistoryValid;
   private boolean rippleReadA = true;
   private int rippleCooldownFrames;
   private float rippleStepAccum;
   private int lastRippleW;
   private int lastRippleH;
   private int lastRippleFrame = -999;

   // Stage 2e SKY 统一天空请求聚合器与 1/2 分辨率 2×2 棋盘 Beer-Powder 体积云洞时域重投影状态
   final SkyRequest skyReq = new SkyRequest();
   private final Matrix4f prevCloudViewProj = new Matrix4f();
   private double prevCloudCamX;
   private double prevCloudCamY;
   private double prevCloudCamZ;
   private boolean cloudHistoryValid;
   private boolean cloudReadA = true;
   private int lastCloudFrame = -999;
   private int lastCloudW;
   private int lastCloudH;

   EnginePipelineSceneStage() {
   }

   boolean isTemporalHistoryValid() {
      return this.temporalHistoryValid;
   }

   boolean isRippleSimActive() {
      return this.rippleCooldownFrames > 0;
   }

   int rippleCooldownFrames() {
      return this.rippleCooldownFrames;
   }

   boolean hasRippleWork() {
      return (this.rippleReq.hasImpulses() || this.rippleReq.hasAnalyticRings() || this.rippleCooldownFrames > 0)
         && EngineShaders.verletApplyReady();
   }

   void resetTemporalHistory() {
      this.temporalHistoryValid = false;
      this.lastTemporalFrame = -999;
      this.lastTemporalWidth = 0;
      this.lastTemporalHeight = 0;
   }

   void resetRippleSim() {
      this.rippleHistoryValid = false;
      this.rippleCooldownFrames = 0;
      this.rippleStepAccum = 0.0F;
      this.lastRippleFrame = -999;
      this.lastRippleW = 0;
      this.lastRippleH = 0;
      this.rippleReadA = true;
   }

   void resetCloudHistory() {
      this.cloudHistoryValid = false;
      this.cloudReadA = true;
      this.lastCloudFrame = -999;
      this.lastCloudW = 0;
      this.lastCloudH = 0;
      for (RenderModule module : EngineManager.modules()) {
         RenderModule.SkyCapability skyCap = module.skyCapability();
         if (skyCap != null) {
            skyCap.resetSkyDiagnostics();
         }
      }
   }

   /** 阶段 0b：GPU 1 帧预烘焙 RuneCache + 3D 物理圆管浮雕法阵步进通道（最多 8 座并行 + 联合 Scissor）。 */
   void runReliefStage(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      FxFrame frame,
      List<ReliefArray> rawRelief,
      EngineQuality.Spec spec
   ) {
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      gpuTimer.begin(GpuTimer.Stage.RELIEF);
      try (RenderFence ignoredFence = RenderFence.enter("relief")) {
         if (targets.runeCache.ensureBaked(pipe, spec.runeCacheSize())) {
            boolean rendered = this.runReliefPass(pipe, frame, rawRelief, st.depthTex, st.width, st.height, spec);
            st.reliefRendered = rendered;
            if (rendered) {
               st.reliefUvMaxX = targets.relief.uvMaxX();
               st.reliefUvMaxY = targets.relief.uvMaxY();
               st.reliefMetaTex = targets.relief.metaTexture();
               st.reliefColorTex = targets.relief.colorTexture();
            }
         }
      } catch (Throwable reliefError) {
         pipe.markReliefDegraded();
         st.reliefRendered = false;
         Annihilationblade.LOGGER.error("[Stellaris Engine] 3D ReliefPass degraded safely until resource reload.", reliefError);
      } finally {
         gpuTimer.end(GpuTimer.Stage.RELIEF);
      }
   }

   private boolean runReliefPass(
      EnginePipeline pipe,
      FxFrame frame,
      List<ReliefArray> rawArrays,
      int depthTex,
      int width,
      int height,
      EngineQuality.Spec spec
   ) {
      EngineTargets targets = pipe.targets();
      ShaderInstance shader = EngineShaders.relief;
      if (shader == null || !targets.runeCache.ready()) {
         return false;
      }

      int visibleCount = 0;
      float unionMinU = 1.0F;
      float unionMinV = 1.0F;
      float unionMaxU = 0.0F;
      float unionMaxV = 0.0F;

      for (int i = 0; i < rawArrays.size() && visibleCount < ReliefArray.MAX_ARRAYS; i++) {
         ReliefArray arr = rawArrays.get(i);
         if (arr.reveal() <= 0.005F || arr.intensity() <= 0.005F || arr.opacity() <= 0.002F) {
            continue;
         }
         EnginePass.ScreenRect rect = EnginePass.projectSphereRect(frame, arr.center(), arr.radius() * 1.24F);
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
      targets.relief.ensureAllocated(allocW, allocH);

      float scale = pipe.quality().currentHeavyScale();
      int activeW = Math.max(2, Math.min(allocW, Math.round(width * scale)));
      int activeH = Math.max(2, Math.min(allocH, Math.round(height * scale)));
      targets.relief.bindAndClearActive(activeW, activeH);

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.disableBlend();
      RenderSystem.setShaderTexture(0, depthTex);
      RenderSystem.setShaderTexture(1, targets.runeCache.texture());

      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("InvView").set(frame.inverseView);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)activeW, (float)activeH);
      shader.safeGetUniform("ReliefConfig").set((float)visibleCount, (float)targets.runeCache.size(), (float)spec.reliefSteps(), 0.0F);

      EnginePass.ScreenRect unionRect = (unionMinU <= 0.005F && unionMinV <= 0.005F && unionMaxU >= 0.995F && unionMaxV >= 0.995F)
         ? null
         : new EnginePass.ScreenRect(unionMinU, unionMinV, unionMaxU, unionMaxV);

      IntConsumer arrayUploader = programId -> {
         EnginePipeline.uploadVec4Array(programId, "ArrayCenterRadius", this.reliefCenterRadius);
         EnginePipeline.uploadVec4Array(programId, "ArrayNormalSpin", this.reliefNormalSpin);
         EnginePipeline.uploadVec4Array(programId, "ArrayMotion", this.reliefMotion);
         EnginePipeline.uploadVec4Array(programId, "ArrayColor", this.reliefColor);
         EnginePipeline.uploadVec4Array(programId, "ArrayViewBounds", this.reliefViewBounds);
         EnginePipeline.uploadVec4Array(programId, "ArrayFade", this.reliefFade);
      };
      pipe.drawFullscreen(shader, arrayUploader, unionRect, activeW, activeH);
      return true;
   }

   /** 阶段 2e：天空与立体体积星海穹顶 + 1/2 分辨率 2×2 棋盘 Beer-Powder 体积云洞。 */
   void runSkyAndCloudHole(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      FxFrame frame,
      EngineQuality.Spec spec,
      List<EnginePass> skyPasses,
      boolean hasCloudHoleWork
   ) {
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      gpuTimer.begin(GpuTimer.Stage.SKY);
      try (RenderFence ignoredFence = RenderFence.enter("sky")) {
         targets.sceneB.ensure(st.width, st.height);
         boolean writeB = (st.currentSceneTex == targets.sceneA.colorTexture());
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.disableBlend();

         final int finalReliefMeta = st.reliefRendered ? st.reliefMetaTex : st.depthTex;
         final float finalReliefMaxX = st.reliefUvMaxX;
         final float finalReliefMaxY = st.reliefUvMaxY;
         final boolean finalHasRelief = st.reliefRendered;

         for (EnginePass pass : skyPasses) {
            ShaderInstance shader = pass.shader().get();
            if (shader == null) {
               continue;
            }
            SceneTarget srcTarget = writeB ? targets.sceneA : targets.sceneB;
            SceneTarget out = writeB ? targets.sceneB : targets.sceneA;
            boolean dualEmit = EngineShaders.hasSceneDualEmit(shader);
            if (dualEmit) {
               out.bindWriteDual();
            } else {
               out.bindWriteSingle();
            }
            RenderSystem.setShaderTexture(0, st.currentSceneTex);
            RenderSystem.setShaderTexture(1, st.depthTex);
            RenderSystem.setShaderTexture(2, st.blackbodyTex);
            RenderSystem.setShaderTexture(3, st.blueNoiseTex);
            pipe.setCommonUniforms(shader, frame, st.width, st.height, spec);
            pass.uniforms().accept(shader);
            final int prevEmitForPass = st.currentEmitTex;
            IntConsumer combinedExtra = programId -> {
               EnginePipeline.bindNoise3D(programId, st.noise3dTex);
               EnginePipeline.bindOptional2D(programId, "PrevSceneEmit", GlGuard.RELIEF_COLOR_UNIT, prevEmitForPass);
               EnginePipeline.bindOptional2D(programId, "ReliefMetaTex", GlGuard.RELIEF_META_UNIT, finalReliefMeta);
               EnginePipeline.setOptionalVec4(programId, "ReliefParams", finalReliefMaxX, finalReliefMaxY, finalHasRelief ? 1.0F : 0.0F, 0.0F);
               if (pass.extraGlBinder() != null) {
                  pass.extraGlBinder().accept(programId);
               }
            };
            pipe.drawFullscreen(shader, combinedExtra, null, st.width, st.height);
            st.currentSceneTex = out.colorTexture();
            if (dualEmit) {
               st.currentEmitTex = out.emitTexture();
               st.hasSceneEmit = true;
            } else if (st.hasSceneEmit) {
               out.copyEmitFrom(srcTarget);
               st.currentEmitTex = out.emitTexture();
            } else {
               out.clearEmitOnly();
               st.currentEmitTex = out.emitTexture();
            }
            writeB = !writeB;
         }

         if (hasCloudHoleWork && this.skyReq.cloudHole() != null) {
            try {
               SkyRequest.CloudHoleEntry hole = this.skyReq.cloudHole();
               int traceW = Math.max(2, st.width / 2);
               int traceH = Math.max(2, st.height / 2);
               FxTarget prevCloud = this.cloudReadA ? targets.cloudA : targets.cloudB;
               FxTarget dstCloud = this.cloudReadA ? targets.cloudB : targets.cloudA;
               boolean allocPrev = prevCloud.ensure(traceW, traceH);
               boolean allocDst = dstCloud.ensure(traceW, traceH);

               double dCamX = frame.camera.x - this.prevCloudCamX;
               double dCamY = frame.camera.y - this.prevCloudCamY;
               double dCamZ = frame.camera.z - this.prevCloudCamZ;
               double jumpSq = dCamX * dCamX + dCamY * dCamY + dCamZ * dCamZ;
               boolean historyOk = this.cloudHistoryValid
                  && !allocPrev && !allocDst
                  && (st.frameCounter - this.lastCloudFrame <= 2)
                  && this.lastCloudW == traceW
                  && this.lastCloudH == traceH
                  && jumpSq < (28.0 * 28.0)
                  && prevCloud.ready();

               int historyTex = historyOk ? prevCloud.texture() : st.blueNoiseTex;

               dstCloud.bindWrite();
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.disableBlend();
               RenderSystem.setShaderTexture(0, historyTex);
               RenderSystem.setShaderTexture(1, st.depthTex);
               RenderSystem.setShaderTexture(2, st.blackbodyTex);
               RenderSystem.setShaderTexture(3, st.blueNoiseTex);
               ShaderInstance traceShader = null;
               for (RenderModule module : EngineManager.modules()) {
                  RenderModule.SkyCapability skyCap = module.skyCapability();
                  if (skyCap != null) {
                     ShaderInstance candidate = skyCap.resolveCloudTraceShader(hole);
                     if (candidate != null) {
                        traceShader = candidate;
                        break;
                     }
                  }
               }
               if (traceShader == null) {
                  traceShader = EngineShaders.cloudsHoleTrace;
               }
               if (traceShader == null) {
                  throw new IllegalStateException("No available cloud hole trace shader");
               }
               pipe.setCommonUniforms(traceShader, frame, traceW, traceH, spec);
               for (RenderModule module : EngineManager.modules()) {
                  RenderModule.SkyCapability skyCap = module.skyCapability();
                  if (skyCap != null && skyCap.applyCloudHoleTraceUniforms(
                     traceShader, frame, spec, hole, traceW, traceH, st.frameCounter,
                     historyOk, this.prevCloudViewProj, (float)dCamX, (float)dCamY, (float)dCamZ
                  )) {
                     break;
                  }
               }
               pipe.drawFullscreen(traceShader, programId -> EnginePipeline.bindNoise3D(programId, st.noise3dTex), null, traceW, traceH);

               this.prevCloudViewProj.set(frame.viewProjection);
               this.prevCloudCamX = frame.camera.x;
               this.prevCloudCamY = frame.camera.y;
               this.prevCloudCamZ = frame.camera.z;
               this.cloudHistoryValid = true;
               this.lastCloudFrame = st.frameCounter;
               this.lastCloudW = traceW;
               this.lastCloudH = traceH;
               this.cloudReadA = !this.cloudReadA;

               SceneTarget out = writeB ? targets.sceneB : targets.sceneA;
               out.bindWriteDual();
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.disableBlend();
               RenderSystem.setShaderTexture(0, st.currentSceneTex);
               RenderSystem.setShaderTexture(1, st.depthTex);
               RenderSystem.setShaderTexture(2, dstCloud.texture());
               RenderSystem.setShaderTexture(3, st.blueNoiseTex);
               ShaderInstance compShader = null;
               for (RenderModule module : EngineManager.modules()) {
                  RenderModule.SkyCapability skyCap = module.skyCapability();
                  if (skyCap != null) {
                     ShaderInstance candidate = skyCap.resolveCloudCompositeShader(hole);
                     if (candidate != null) {
                        compShader = candidate;
                        break;
                     }
                  }
               }
               if (compShader == null) {
                  compShader = EngineShaders.cloudsHoleComposite;
               }
               if (compShader == null) {
                  throw new IllegalStateException("No available cloud hole composite shader");
               }
               pipe.setCommonUniforms(compShader, frame, st.width, st.height, spec);
               for (RenderModule module : EngineManager.modules()) {
                  RenderModule.SkyCapability skyCap = module.skyCapability();
                  if (skyCap != null && skyCap.applyCloudHoleCompositeUniforms(compShader, frame, hole, traceW, traceH)) {
                     break;
                  }
               }
               final int prevEmitForCloud = st.currentEmitTex;
               pipe.drawFullscreen(compShader, programId ->
                  EnginePipeline.bindOptional2D(programId, "PrevSceneEmit", GlGuard.RELIEF_COLOR_UNIT, prevEmitForCloud),
                  null, st.width, st.height
               );

               st.currentSceneTex = out.colorTexture();
               st.currentEmitTex = out.emitTexture();
               st.hasSceneEmit = true;
            } catch (Throwable cloudError) {
               pipe.markCloudDegraded();
               this.resetCloudHistory();
               Annihilationblade.LOGGER.error("[Stellaris Engine] Volumetric Beer-Powder cloud hole pass degraded safely until resource reload.", cloudError);
            }
         } else {
            this.cloudHistoryValid = false;
         }
      } catch (Throwable skyError) {
         pipe.markSkyDegraded();
         Annihilationblade.LOGGER.error("[Stellaris Engine] Stage 2e SKY dome pass degraded safely until resource reload.", skyError);
      } finally {
         gpuTimer.end(GpuTimer.Stage.SKY);
      }
   }

   /** 阶段 3：零重建动态分辨率 3 附件重型 MRT Pass（史瓦西黑洞完整体）。 */
   void runHeavyMrt(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      FxFrame frame,
      EngineQuality.Spec spec,
      List<EnginePass> heavyPasses,
      boolean allowSky
   ) {
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      gpuTimer.begin(GpuTimer.Stage.HEAVY_MRT);
      try (RenderFence ignoredFence = RenderFence.enter("heavy_mrt")) {
         // 黑洞视界潜入彩蛋：在绑定 Heavy MRT FBO 之前按需懒烘 Modern UI 3D 铭文图集，彻底与 MRT-3 FBO 状态隔离
         final boolean interiorTierOk = spec.preset() == ModConfig.StellarisQualityPreset.CINEMATIC
            || spec.preset() == ModConfig.StellarisQualityPreset.ULTIMATE;
         final boolean finalInteriorAllowed = interiorTierOk && EngineConfigSnapshot.current().blackHoleInteriorEnabled();
         final float finalInteriorTier = spec.preset() == ModConfig.StellarisQualityPreset.ULTIMATE ? 2.0F : (interiorTierOk ? 1.0F : 0.0F);
         final int bakedInscriptionTex = finalInteriorAllowed ? ModernUiInscriptionAtlas.INSTANCE.ensureBakedTexture(true) : 0;
         final boolean finalHasInscription = bakedInscriptionTex != 0;
         final int finalInscriptionTex = finalHasInscription ? bakedInscriptionTex : st.blueNoiseTex;

         int allocW = Math.max(2, Math.round(st.width * spec.heavyScaleMax()));
         int allocH = Math.max(2, Math.round(st.height * spec.heavyScaleMax()));
         targets.heavyMrt.ensureAllocated(allocW, allocH);

         float heavyScale = pipe.quality().currentHeavyScale();
         int activeW = Math.max(2, Math.min(allocW, Math.round(st.width * heavyScale)));
         int activeH = Math.max(2, Math.min(allocH, Math.round(st.height * heavyScale)));
         targets.heavyMrt.bindAndClearActive(activeW, activeH);
         st.heavyUvMaxX = targets.heavyMrt.uvMaxX();
         st.heavyUvMaxY = targets.heavyMrt.uvMaxY();

         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.disableBlend();

         final int finalReliefMeta = st.reliefRendered ? st.reliefMetaTex : st.depthTex;
         final float finalReliefMaxX = st.reliefUvMaxX;
         final float finalReliefMaxY = st.reliefUvMaxY;
         final boolean finalHasRelief = st.reliefRendered;
         final boolean finalHasCapture = st.worldCaptureReady && WorldCapture.INSTANCE.ready();
         final int finalCaptureTex = finalHasCapture ? WorldCapture.INSTANCE.atlasTexture() : st.blueNoiseTex;
         final Vector3f captureRel = finalHasCapture ? frame.rel(WorldCapture.INSTANCE.captureCenter()) : new Vector3f();
         final float captureRadius = finalHasCapture ? WorldCapture.INSTANCE.captureRadius() : 0.0F;
         final float captureFaceSize = finalHasCapture ? (float)WorldCapture.INSTANCE.faceSize() : 256.0F;
         final float bhBladePhase = EngineManager.activeBladePhase();
         final float bhNightOverride = (allowSky && this.skyReq.fullDome() != null)
            ? Math.max(0.0F, Math.min(1.0F, this.skyReq.fullDome().nightBlend() * this.skyReq.fullDome().strength()))
            : 0.0F;

         for (EnginePass pass : heavyPasses) {
            ShaderInstance shader = pass.shader().get();
            if (shader == null) {
               continue;
            }
            RenderSystem.setShaderTexture(0, st.currentSceneTex);
            RenderSystem.setShaderTexture(1, st.depthTex);
            RenderSystem.setShaderTexture(2, st.blackbodyTex);
            RenderSystem.setShaderTexture(3, st.blueNoiseTex);
            pipe.setCommonUniforms(shader, frame, activeW, activeH, spec);
            pass.uniforms().accept(shader);
            IntConsumer combinedExtra = programId -> {
               EnginePipeline.bindNoise3D(programId, st.noise3dTex);
               EnginePipeline.bindOptional2D(programId, "InscriptionTex", GlGuard.INSCRIPTION_ATLAS_UNIT, finalInscriptionTex);
               EnginePipeline.bindOptional2D(programId, "DiskNoiseTex", GlGuard.DISK_NOISE_UNIT, st.diskNoiseTex);
               EnginePipeline.bindOptional2D(programId, "ReliefMetaTex", GlGuard.RELIEF_META_UNIT, finalReliefMeta);
               EnginePipeline.bindOptional2D(programId, "WorldCaptureTex", GlGuard.WORLD_CAPTURE_UNIT, finalCaptureTex);
               EnginePipeline.setOptionalVec4(programId, "ReliefParams", finalReliefMaxX, finalReliefMaxY, finalHasRelief ? 1.0F : 0.0F, 0.0F);
               EnginePipeline.setOptionalVec4(programId, "CaptureCenter", captureRel.x, captureRel.y, captureRel.z, captureRadius);
               EnginePipeline.setOptionalVec4(programId, "CaptureMeta", captureFaceSize, bhBladePhase, finalHasCapture ? 1.0F : 0.0F, bhNightOverride);
               EnginePipeline.setOptionalVec4(
                  programId, "InteriorMeta",
                  finalInteriorAllowed ? 1.0F : 0.0F,
                  finalHasInscription ? 1.0F : 0.0F,
                  finalInteriorTier,
                  0.0F
               );
               if (pass.extraGlBinder() != null) {
                  pass.extraGlBinder().accept(programId);
               }
            };
            pipe.drawFullscreen(shader, combinedExtra, pass.scissorRect(), activeW, activeH);
            st.heavyRendered = true;
         }
      } catch (Throwable heavyError) {
         pipe.markHeavyDegraded();
         st.heavyRendered = false;
         Annihilationblade.LOGGER.error("[Stellaris Engine] Heavy MRT pass degraded safely until resource reload.", heavyError);
      } finally {
         gpuTimer.end(GpuTimer.Stage.HEAVY_MRT);
      }
   }

   /** 阶段 4：全分辨率双输出线性 HDR 场景改写乒乓（含局部 scissorRect 防互吞回拷）。 */
   void runScenePasses(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      FxFrame frame,
      EngineQuality.Spec spec,
      List<EnginePass> scenePasses
   ) {
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      gpuTimer.begin(GpuTimer.Stage.SCENE);
      try (RenderFence ignoredFence = RenderFence.enter("scene")) {
         targets.sceneB.ensure(st.width, st.height);
         boolean writeB = (st.currentSceneTex == targets.sceneA.colorTexture());
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.disableBlend();

         final int finalReliefMeta = st.reliefRendered ? st.reliefMetaTex : st.depthTex;
         final float finalReliefMaxX = st.reliefUvMaxX;
         final float finalReliefMaxY = st.reliefUvMaxY;
         final boolean finalHasRelief = st.reliefRendered;

         for (EnginePass pass : scenePasses) {
            ShaderInstance shader = pass.shader().get();
            if (shader == null) {
               continue;
            }
            EnginePass.ScreenRect scissor = pass.scissorRect();
            if (scissor != null && scissor.empty()) {
               continue;
            }
            SceneTarget srcTarget = writeB ? targets.sceneA : targets.sceneB;
            SceneTarget out = writeB ? targets.sceneB : targets.sceneA;
            boolean dualEmit = EngineShaders.hasSceneDualEmit(shader);
            if (scissor != null) {
               out.copyColorAndEmitFrom(srcTarget, st.hasSceneEmit);
               if (!st.hasSceneEmit && dualEmit) {
                  out.clearEmitOnly();
               }
            }
            if (dualEmit) {
               out.bindWriteDual();
            } else {
               out.bindWriteSingle();
            }
            RenderSystem.setShaderTexture(0, st.currentSceneTex);
            RenderSystem.setShaderTexture(1, st.depthTex);
            RenderSystem.setShaderTexture(2, st.blackbodyTex);
            RenderSystem.setShaderTexture(3, st.blueNoiseTex);
            pipe.setCommonUniforms(shader, frame, st.width, st.height, spec);
            pass.uniforms().accept(shader);
            final int prevEmitForPass = st.currentEmitTex;
            IntConsumer combinedExtra = programId -> {
               EnginePipeline.bindNoise3D(programId, st.noise3dTex);
               EnginePipeline.bindOptional2D(programId, "PrevSceneEmit", GlGuard.RELIEF_COLOR_UNIT, prevEmitForPass);
               EnginePipeline.bindOptional2D(programId, "ReliefMetaTex", GlGuard.RELIEF_META_UNIT, finalReliefMeta);
               EnginePipeline.setOptionalVec4(programId, "ReliefParams", finalReliefMaxX, finalReliefMaxY, finalHasRelief ? 1.0F : 0.0F, 0.0F);
               if (pass.extraGlBinder() != null) {
                  pass.extraGlBinder().accept(programId);
               }
            };
            int sceneSubSpan = -1;
            if (DiagnosticProfiler.isEnabled()) {
               if (shader == EngineShaders.gammaTelemetry) {
                  sceneSubSpan = DiagnosticProfiler.beginSub(DiagnosticProfiler.SubStage.GAMMA_TELEMETRY);
               } else if (shader == EngineShaders.starSeaVeilRelight) {
                  sceneSubSpan = DiagnosticProfiler.beginSub(DiagnosticProfiler.SubStage.VEIL_RELIGHT);
               }
            }
            try {
               pipe.drawFullscreen(shader, combinedExtra, scissor, st.width, st.height);
            } finally {
               DiagnosticProfiler.endSub(sceneSubSpan);
            }
            st.currentSceneTex = out.colorTexture();
            if (dualEmit) {
               st.currentEmitTex = out.emitTexture();
               st.hasSceneEmit = true;
            } else if (st.hasSceneEmit) {
               if (scissor == null) {
                  out.copyEmitFrom(srcTarget);
               }
               st.currentEmitTex = out.emitTexture();
            } else {
               out.clearEmitOnly();
               st.currentEmitTex = out.emitTexture();
            }
            writeB = !writeB;
         }
      } finally {
         gpuTimer.end(GpuTimer.Stage.SCENE);
      }
   }

   /** 阶段 4b：局部历史帧时间重投影残影 Pass（1.5/255 死区防鬼影 + 施法者原色豁免）。 */
   void runTemporal(EnginePipeline pipe, EnginePipelineFrameState st, FxFrame frame, EngineQuality.Spec spec) {
      if (!this.temporalReq.hasWork() || !EngineShaders.temporalGhostReady()) {
         this.temporalHistoryValid = false;
         return;
      }
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      st.temporalRan = true;
      st.temporalZones = Math.min(TemporalRequest.MAX_ZONES, this.temporalReq.zoneCount);
      gpuTimer.begin(GpuTimer.Stage.TEMPORAL);
      try (RenderFence ignoredFence = RenderFence.enter("temporal")) {
         FxTarget prevTarget = this.temporalReadA ? targets.temporalA : targets.temporalB;
         FxTarget dstTarget = this.temporalReadA ? targets.temporalB : targets.temporalA;
         prevTarget.ensure(st.width, st.height);
         dstTarget.ensure(st.width, st.height);

         double dCamX = frame.camera.x - this.prevCamX;
         double dCamY = frame.camera.y - this.prevCamY;
         double dCamZ = frame.camera.z - this.prevCamZ;
         double jumpSq = dCamX * dCamX + dCamY * dCamY + dCamZ * dCamZ;
         boolean continuityOk = this.temporalHistoryValid
            && (st.frameCounter - this.lastTemporalFrame <= 2)
            && this.lastTemporalWidth == st.width
            && this.lastTemporalHeight == st.height
            && jumpSq < (24.0 * 24.0);

         int historySrcTex = (continuityOk && prevTarget.ready()) ? prevTarget.texture() : st.currentSceneTex;

         int zCount = st.temporalZones;
         Arrays.fill(this.temporalZonePosRad, 0.0F);
         Arrays.fill(this.temporalZoneMeta, 0.0F);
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

         RenderSystem.setShaderTexture(0, st.currentSceneTex);
         RenderSystem.setShaderTexture(1, st.depthTex);
         RenderSystem.setShaderTexture(2, historySrcTex);
         RenderSystem.setShaderTexture(3, st.blueNoiseTex);

         ShaderInstance tShader = EngineShaders.temporalGhost;
         pipe.setCommonUniforms(tShader, frame, st.width, st.height, spec);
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
            EngineManager.activeBladePhase()
         );
         tShader.safeGetUniform("ExemptSphere").set(exemptRel.x, exemptRel.y, exemptRel.z, this.temporalReq.exemptRadius);
         pipe.drawFullscreen(tShader, programId -> {
            EnginePipeline.uploadVec4Array(programId, "ZonePosRad", this.temporalZonePosRad);
            EnginePipeline.uploadVec4Array(programId, "ZoneMeta", this.temporalZoneMeta);
         }, null, st.width, st.height);

         st.currentSceneTex = dstTarget.texture();
         this.prevViewProj.set(frame.viewProjection);
         this.prevCamX = frame.camera.x;
         this.prevCamY = frame.camera.y;
         this.prevCamZ = frame.camera.z;
         this.temporalHistoryValid = true;
         this.lastTemporalFrame = st.frameCounter;
         this.lastTemporalWidth = st.width;
         this.lastTemporalHeight = st.height;
         this.temporalReadA = !this.temporalReadA;
      } finally {
         gpuTimer.end(GpuTimer.Stage.TEMPORAL);
      }
   }

   /** 阶段 4c：GPU 2D Verlet 物理曲率波纹 PDE 求解与柯西色散折射 Pass（兼顾 BALANCED 解析波环兜底）。 */
   void runRipple(EnginePipeline pipe, EnginePipelineFrameState st, FxFrame frame, EngineQuality.Spec spec) {
      boolean useGpuVerlet = spec.verletRippleWidth() > 0 && EngineShaders.verletStepReady() && EngineShaders.verletApplyReady();
      boolean runVerletSim = useGpuVerlet && (this.rippleReq.hasImpulses() || this.rippleCooldownFrames > 0);
      boolean runAnalyticRipple = !useGpuVerlet && this.rippleReq.hasAnalyticRings() && EngineShaders.verletApplyReady();
      if (!runVerletSim && !runAnalyticRipple) {
         this.rippleHistoryValid = false;
         return;
      }
      st.rippleRan = true;
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      gpuTimer.begin(GpuTimer.Stage.RIPPLE);
      try (RenderFence ignoredFence = RenderFence.enter("ripple")) {
         int activeRippleTex = st.blueNoiseTex;
         int rw = Math.max(64, spec.verletRippleWidth() > 0 ? spec.verletRippleWidth() : 224);
         int rh = Math.max(36, Math.round(rw * ((float)st.height / (float)Math.max(1, st.width))));
         float aspect = (float)st.width / (float)Math.max(1, st.height);

         if (runVerletSim) {
            if (this.rippleReq.hasImpulses()) {
               this.rippleCooldownFrames = 96;
            }
            boolean resized = (rw != this.lastRippleW || rh != this.lastRippleH);
            boolean ensuredA = targets.rippleA.ensure(rw, rh);
            boolean ensuredB = targets.rippleB.ensure(rw, rh);
            if (resized || ensuredA || ensuredB || !this.rippleHistoryValid || (st.frameCounter - this.lastRippleFrame > 4)) {
               targets.rippleA.clear();
               targets.rippleB.clear();
               this.rippleReadA = true;
               this.rippleHistoryValid = false;
            }

            int impCount = 0;
            Arrays.fill(this.rippleImpulseUvRad, 0.0F);
            Vector4f clipTmp = new Vector4f();
            for (int i = 0; i < this.rippleReq.impulseCount && impCount < RippleRequest.MAX_IMPULSES; i++) {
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

            this.rippleStepAccum = Math.min(0.045F, this.rippleStepAccum + Math.max(0.004F, st.dtSeconds));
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

            ShaderInstance stepShader = EngineShaders.verletStep;
            for (int step = 0; step < subSteps; step++) {
               FxTarget srcR = this.rippleReadA ? targets.rippleA : targets.rippleB;
               FxTarget dstR = this.rippleReadA ? targets.rippleB : targets.rippleA;
               dstR.bindWrite();
               RenderSystem.setShaderTexture(0, srcR.texture());
               pipe.setCommonUniforms(stepShader, frame, rw, rh, spec);
               boolean useReproj = (step == 0) && this.rippleHistoryValid;
               stepShader.safeGetUniform("PrevViewProj").set(useReproj ? this.prevRippleViewProj : frame.viewProjection);
               int stepImp = (step == 0) ? impCount : 0;
               stepShader.safeGetUniform("VerletMeta").set((float)stepImp, useReproj ? 1.0F : 0.0F, 0.215F, 0.026F);
               stepShader.safeGetUniform("VerletTexel").set(1.0F / (float)rw, 1.0F / (float)rh, (float)rw / (float)rh, frame.time);
               pipe.drawFullscreen(stepShader, programId -> EnginePipeline.uploadVec4Array(programId, "ImpulseUvRad", this.rippleImpulseUvRad), null, rw, rh);
               this.rippleReadA = !this.rippleReadA;
               this.rippleCooldownFrames = Math.max(0, this.rippleCooldownFrames - 1);
            }

            FxTarget latestR = this.rippleReadA ? targets.rippleA : targets.rippleB;
            activeRippleTex = latestR.texture();
            this.prevRippleViewProj.set(frame.viewProjection);
            this.rippleHistoryValid = true;
            this.lastRippleW = rw;
            this.lastRippleH = rh;
            this.lastRippleFrame = st.frameCounter;
            if (this.rippleCooldownFrames <= 0) {
               this.rippleHistoryValid = false;
            }
         }

         int ringCount = 0;
         if (!useGpuVerlet) {
            Arrays.fill(this.rippleRingScreen, 0.0F);
            Arrays.fill(this.rippleRingMeta, 0.0F);
            float projScale = Math.abs(frame.projection.m11());
            Vector4f clipTmp = new Vector4f();
            for (int i = 0; i < this.rippleReq.analyticRingCount && ringCount < RippleRequest.MAX_ANALYTIC_RINGS; i++) {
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

         targets.sceneB.ensure(st.width, st.height);
         boolean writeOutB = (st.currentSceneTex == targets.sceneA.colorTexture())
            || (st.currentEmitTex == targets.sceneA.emitTexture());
         SceneTarget outRippleScene = writeOutB ? targets.sceneB : targets.sceneA;
         outRippleScene.bindWriteDual();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.disableBlend();

         RenderSystem.setShaderTexture(0, st.currentSceneTex);
         RenderSystem.setShaderTexture(1, st.depthTex);
         RenderSystem.setShaderTexture(2, activeRippleTex);
         RenderSystem.setShaderTexture(3, st.blueNoiseTex);

         ShaderInstance applyShader = EngineShaders.verletApply;
         pipe.setCommonUniforms(applyShader, frame, st.width, st.height, spec);
         applyShader.safeGetUniform("RippleMeta").set(
            runVerletSim ? 1.0F : 0.0F,
            (float)ringCount,
            this.rippleReq.chromaScale,
            this.rippleReq.glowScale
         );
         applyShader.safeGetUniform("RippleTexel").set(
            1.0F / (float)rw,
            1.0F / (float)rh,
            st.hasSceneEmit ? 1.0F : 0.0F,
            EngineManager.activeBladePhase()
         );
         final int prevEmitForRipple = st.currentEmitTex;
         pipe.drawFullscreen(applyShader, programId -> {
            EnginePipeline.bindOptional2D(programId, "PrevSceneEmit", GlGuard.RELIEF_COLOR_UNIT, prevEmitForRipple);
            EnginePipeline.uploadVec4Array(programId, "RingScreen", this.rippleRingScreen);
            EnginePipeline.uploadVec4Array(programId, "RingMeta", this.rippleRingMeta);
         }, null, st.width, st.height);

         st.currentSceneTex = outRippleScene.colorTexture();
         st.currentEmitTex = outRippleScene.emitTexture();
         st.hasSceneEmit = true;
      } finally {
         gpuTimer.end(GpuTimer.Stage.RIPPLE);
      }
   }

   /** 阶段 4d：导演过场淡入/回场交叉融合通道（零自采样写入闲置场景乒乓目标，精准绑定获胜导演模块）。 */
   void runCutsceneCrossfade(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      @Nullable RenderModule.CutsceneCapability activeCutsceneCap,
      EngineCutsceneBridge.CutsceneSnapshot cutsceneSnap,
      EngineQuality.Spec spec
   ) {
      if (activeCutsceneCap == null) {
         return;
      }
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      CinemaTextures.INSTANCE.ensureAllUploaded();
      gpuTimer.begin(GpuTimer.Stage.CUTSCENE);
      try (RenderFence ignoredFence = RenderFence.enter("cutscene_crossfade")) {
         targets.sceneB.ensure(st.width, st.height);
         boolean writeOutB = (st.currentSceneTex == targets.sceneA.colorTexture())
            || (st.currentEmitTex == targets.sceneA.emitTexture());
         SceneTarget outCineScene = writeOutB ? targets.sceneB : targets.sceneA;
         if (activeCutsceneCap.renderCutscene(pipe, st, cutsceneSnap, spec, outCineScene, null, true)) {
            st.currentSceneTex = outCineScene.colorTexture();
            st.currentEmitTex = outCineScene.emitTexture();
            st.hasSceneEmit = true;
         }
      } catch (Throwable cineErr) {
         pipe.markCutsceneDegraded();
         activeCutsceneCap.onCutsceneError();
         Annihilationblade.LOGGER.error("[Stellaris Engine] Cutscene pass degraded safely until resource reload.", cineErr);
      } finally {
         gpuTimer.end(GpuTimer.Stage.CUTSCENE);
      }
   }

   private static float srgbToLinear(float c) {
      if (c <= 0.04045F) {
         return c / 12.92F;
      }
      return (float)Math.pow((c + 0.055) / 1.055, 2.4);
   }
}
