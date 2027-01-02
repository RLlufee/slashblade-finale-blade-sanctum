package QWQ.QingYi.annihilationblade.render_engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxGeometry;
import QWQ.QingYi.annihilationblade.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationblade.render_engine.gl.DiagnosticProfiler;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.List;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import QWQ.QingYi.annihilationblade.render_engine.gl.GpuTimer;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.gl.RenderFence;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.target.EngineTargets;
/**
 * 星穹主帧图几何与前段阶段执行器（自 {@link EnginePipeline} 拆出）。
 * <p>
 * 负责 Stage 1（主画面线性 HDR 摄入）、Stage 1b（硬件明暗焦散）、Stage 2a（本体/共享 D24/自定义几何/刀身 HDR 队列）、
 * Stage 2c+（MRT-2 立体星海光幕与双边 Resolve）、Stage 2b（复用网格空间扭曲）以及 Stage 4.5（TBO 万级粒子与 3D 丝带）。
 */
@OnlyIn(Dist.CLIENT)
final class EnginePipelineGeometryStage {
   private static final ResourceLocation FLOW_NOISE = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "textures/fx/fx_flow_noise.png");

   EnginePipelineGeometryStage() {
   }

   /** 阶段 1：主画面精确 IEC 线性 HDR 摄入（Main RGBA8 → SceneA.color RGBA16F）。 */
   void runIngest(EnginePipeline pipe, EnginePipelineFrameState st, RenderTarget main) {
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      gpuTimer.begin(GpuTimer.Stage.INGEST);
      targets.sceneA.ensure(st.width, st.height);
      targets.sceneA.clearEmitOnly();
      targets.sceneA.bindWriteSingle();
      RenderSystem.disableBlend();
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.setShaderTexture(0, main.getColorTextureId());
      pipe.drawFullscreen(EngineShaders.sceneIngest, null, null, st.width, st.height);
      st.currentSceneTex = targets.sceneA.colorTexture();
      st.currentEmitTex = targets.sceneA.emitTexture();
      st.hasSceneEmit = false;
      gpuTimer.end(GpuTimer.Stage.INGEST);
   }

   /** 阶段 1b：单 Pass 硬件明暗同混焦散层（GL_DST_COLOR, GL_SRC_ALPHA 直混于线性 sceneA，不自采样 sceneA）。 */
   void runModulate(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      FxFrame frame,
      PoseStack modelView,
      EngineQuality.Spec spec,
      List<EngineEffect> effects
   ) {
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      gpuTimer.begin(GpuTimer.Stage.MODULATE);
      try (RenderFence ignoredFence = RenderFence.enterWithProjection("modulate")) {
         targets.sceneA.bindWriteSingle();
         RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
         modelView.setIdentity();
         modelView.mulPoseMatrix(frame.view);
         RenderSystem.applyModelViewMatrix();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.enableBlend();
         GL14.glBlendFuncSeparate(GL11.GL_DST_COLOR, GL11.GL_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);

         // 严格防自采样：modulateCtx 不暴露当前绑定的 sceneA 纹理，改以 blueNoiseTex 占位
         EnginePipeline.RenderContext modulateCtx = new EnginePipeline.RenderContext(
            st.width, st.height,
            st.blueNoiseTex, st.depthTex,
            st.reliefRendered ? st.reliefMetaTex : st.depthTex,
            st.reliefUvMaxX, st.reliefUvMaxY, st.reliefRendered,
            false,
            st.noise3dTex, st.blackbodyTex, st.blueNoiseTex, st.diskNoiseTex, st.wingAtlasTex,
            false, 0, 0.0F, 0.0, 0.0, 0.0,
            spec, st.frameCounter
         );

         for (EngineEffect effect : effects) {
            if (effect.hasSceneModulate()) {
               if (effect.renderSceneModulate(frame, modulateCtx)) {
                  st.drewSceneModulate = true;
               }
            }
         }
         GlGuard.syncBlendCache();
         RenderSystem.blendFuncSeparate(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ZERO);
         RenderSystem.disableBlend();
         RenderSystem.disableCull();
      } finally {
         gpuTimer.end(GpuTimer.Stage.MODULATE);
      }
   }

   /** 阶段 2a：星穹原生线性暗部/折射本体层 + 3D 导演舞台几何 + 共享 D24 硬件深度自遮挡 + 自定义高级几何 + 3D 刀身 HDR 泛光队列。 */
   void runGeometry(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      FxFrame frame,
      PoseStack modelView,
      EngineQuality.Spec spec,
      List<EngineEffect> effects,
      boolean anyBodyRequested,
      boolean anyCustomGeo,
      boolean anyVeilRequested,
      boolean hasBladeHdr,
      boolean hasDirectorStage,
      boolean hasDirectorCustomStage
   ) {
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      gpuTimer.begin(GpuTimer.Stage.GEOMETRY);
      targets.hdrGeo.ensure(st.width, st.height);
      boolean hasDeferredBladeBody = false;
      if (hasBladeHdr) {
         for (RenderModule module : EngineManager.modules()) {
            RenderModule.HandHdrCapability handCap = module.handHdrCapability();
            if (handCap != null && handCap.hasPendingDeferredBody()) {
               hasDeferredBladeBody = true;
               break;
            }
         }
      }
      boolean needBodyPass = anyBodyRequested || hasDirectorStage;
      boolean hasGeoDepth = false;
      if (needBodyPass || anyCustomGeo || hasDirectorCustomStage || anyVeilRequested || hasDeferredBladeBody) {
         targets.body.ensure(st.width, st.height);
         hasGeoDepth = targets.ensureGeoDepthShared(st.width, st.height);
      }
      boolean wcReady = st.worldCaptureReady && WorldCapture.INSTANCE.ready();
      int wcTex = wcReady ? WorldCapture.INSTANCE.atlasTexture() : st.blueNoiseTex;
      float wcFace = wcReady ? (float)WorldCapture.INSTANCE.faceSize() : 64.0F;
      net.minecraft.world.phys.Vec3 wcCenter = wcReady ? WorldCapture.INSTANCE.captureCenter() : net.minecraft.world.phys.Vec3.ZERO;
      st.renderCtx = new EnginePipeline.RenderContext(
         st.width, st.height,
         st.currentSceneTex, st.depthTex,
         st.reliefRendered ? st.reliefMetaTex : st.depthTex,
         st.reliefUvMaxX, st.reliefUvMaxY, st.reliefRendered,
         hasGeoDepth,
         st.noise3dTex, st.blackbodyTex, st.blueNoiseTex, st.diskNoiseTex, st.wingAtlasTex,
         wcReady, wcTex, wcFace, wcCenter.x, wcCenter.y, wcCenter.z,
         spec, st.frameCounter
      );

      try (RenderFence ignoredFence = RenderFence.enterWithProjection("geometry")) {
         RenderSystem.setShaderTexture(0, st.depthTex);
         RenderSystem.setShaderTexture(1, FLOW_NOISE);
         RenderSystem.setShaderTexture(2, st.reliefRendered ? st.reliefMetaTex : st.depthTex);
         if (EngineShaders.geometry != null) {
            EngineShaders.geometry.safeGetUniform("FxOutSize").set((float)st.width, (float)st.height);
            EngineShaders.geometry.safeGetUniform("FxReliefParams").set(st.reliefUvMaxX, st.reliefUvMaxY, st.reliefRendered ? 1.0F : 0.0F, 0.0F);
         }

         RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
         modelView.setIdentity();
         modelView.mulPoseMatrix(frame.view);
         RenderSystem.applyModelViewMatrix();

         if (needBodyPass || anyCustomGeo || hasDirectorCustomStage || anyVeilRequested || hasDeferredBladeBody) {
            targets.body.clear();
            targets.body.bindWrite();
            RenderSystem.colorMask(true, true, true, true);
            if (hasGeoDepth) {
               // 清空共享 24-bit 硬件深度缓冲为 1.0，供 body 不透明骨架写入并供后续 hdrGeo 精确自遮挡读取
               targets.clearGeoDepthOnBoundFbo();
            }
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            GlGuard.syncBlendCache();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
            if (needBodyPass) {
               FxGeometry bodyGeo = new FxGeometry(frame, true, EngineShaders.geometry);
               for (EngineEffect effect : effects) {
                  if (effect.hasBody()) {
                     effect.renderBody(bodyGeo, frame);
                     bodyGeo.clearOccluder();
                     bodyGeo.clearGeoCenter();
                  }
               }
               if (hasDirectorStage) {
                  for (RenderModule module : EngineManager.modules()) {
                     RenderModule.CutsceneCapability cutsceneCap = module.cutsceneCapability();
                     if (cutsceneCap != null) {
                        cutsceneCap.renderCutsceneStageBody(bodyGeo, frame);
                     }
                  }
                  bodyGeo.clearOccluder();
                  bodyGeo.clearGeoCenter();
               }
               if (bodyGeo.drawCalls() > 0) {
                  st.hasBody = true;
               }
            }
            if (anyCustomGeo || hasDirectorCustomStage) {
               if (anyCustomGeo) {
                  for (EngineEffect effect : effects) {
                     if (effect.hasCustomGeometry()) {
                        if (effect.renderCustomBody(frame, st.renderCtx)) {
                           st.hasBody = true;
                        }
                     }
                  }
               }
               if (hasDirectorCustomStage) {
                  for (RenderModule module : EngineManager.modules()) {
                     RenderModule.CutsceneCapability cutsceneCap = module.cutsceneCapability();
                     if (cutsceneCap != null && cutsceneCap.hasCutsceneStageCustomFx()) {
                        if (cutsceneCap.renderCutsceneStageCustomBody(frame, st.renderCtx)) {
                           st.hasBody = true;
                        }
                     }
                  }
               }
               RenderSystem.depthMask(false);
               RenderSystem.disableDepthTest();
               RenderSystem.disableCull();
            }
            if (hasDeferredBladeBody) {
               for (RenderModule module : EngineManager.modules()) {
                  RenderModule.HandHdrCapability handCap = module.handHdrCapability();
                  if (handCap != null && handCap.flushDeferredBody(frame, st.renderCtx)) {
                     st.hasBody = true;
                  }
               }
               RenderSystem.depthMask(false);
               RenderSystem.disableDepthTest();
               RenderSystem.disableCull();
               GlGuard.syncBlendCache();
               RenderSystem.disableBlend();
            }
         } else if (targets.body.ready()) {
            // 防御性清零闲置的 body 缓冲，彻底杜绝历史帧暗核像素跨阶段残留
            targets.body.clear();
         }

         // hdrGeo.clear 仅清零 Attachment 0，保留刚写入的共享 24-bit 硬件深度
         targets.hdrGeo.clear();
         targets.hdrGeo.bindWrite();
         // 常规 HDR 写入期间锁死 Alpha 通道，保留 hdrGeo.a 给后续吞光吸收子通道
         RenderSystem.colorMask(true, true, true, false);
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         GlGuard.syncBlendCache();
         RenderSystem.enableBlend();
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);

         // 还原 FxGeometry 默认绑定（防止自定义 body Pass 改变了纹理槽）
         RenderSystem.setShaderTexture(0, st.depthTex);
         RenderSystem.setShaderTexture(1, FLOW_NOISE);
         RenderSystem.setShaderTexture(2, st.reliefRendered ? st.reliefMetaTex : st.depthTex);
         RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
         modelView.setIdentity();
         modelView.mulPoseMatrix(frame.view);
         RenderSystem.applyModelViewMatrix();

         FxGeometry hdrGeo = new FxGeometry(frame, false, EngineShaders.geometry);
         for (EngineEffect effect : effects) {
            effect.renderGeometry(hdrGeo, frame);
            hdrGeo.clearOccluder();
            hdrGeo.clearGeoCenter();
         }
         if (hasDirectorStage) {
            for (RenderModule module : EngineManager.modules()) {
               RenderModule.CutsceneCapability cutsceneCap = module.cutsceneCapability();
               if (cutsceneCap != null) {
                  cutsceneCap.renderCutsceneStageHdr(hdrGeo, frame);
               }
            }
            hdrGeo.clearOccluder();
            hdrGeo.clearGeoCenter();
         }
         if (hdrGeo.drawCalls() > 0) {
            st.hasEffectHdr = true;
         }
         if (anyCustomGeo || hasDirectorCustomStage) {
            if (anyCustomGeo) {
               for (EngineEffect effect : effects) {
                  if (effect.hasCustomGeometry()) {
                     if (effect.renderCustomHdr(frame, st.renderCtx)) {
                        st.hasEffectHdr = true;
                     }
                  }
               }
            }
            if (hasDirectorCustomStage) {
               for (RenderModule module : EngineManager.modules()) {
                  RenderModule.CutsceneCapability cutsceneCap = module.cutsceneCapability();
                  if (cutsceneCap != null && cutsceneCap.hasCutsceneStageCustomFx()) {
                     if (cutsceneCap.renderCutsceneStageCustomHdr(frame, st.renderCtx)) {
                        st.hasEffectHdr = true;
                     }
                  }
               }
            }
            RenderSystem.depthMask(false);
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
         }
         if (hasBladeHdr) {
            for (RenderModule module : EngineManager.modules()) {
               RenderModule.HandHdrCapability handCap = module.handHdrCapability();
               if (handCap != null && handCap.flushIntoHdrGeo(frame, st.renderCtx)) {
                  st.hasBladeHdr = true;
               }
            }
         }

         // 吞光吸收子通道：仅对声明 hasAbsorption() 的特效开放 hdrGeo.a 写入，避免新增 FBO
         boolean anyAbsorption = false;
         for (EngineEffect effect : effects) {
            if (effect.hasAbsorption()) {
               anyAbsorption = true;
               break;
            }
         }
         RenderSystem.colorMask(true, true, true, true);
         if (anyAbsorption) {
            GlGuard.syncBlendCache();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
            for (EngineEffect effect : effects) {
               if (effect.hasAbsorption() && effect.renderAbsorption(frame, st.renderCtx)) {
                  st.hasAbsorption = true;
               }
            }
            RenderSystem.depthMask(false);
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
         }
         GlGuard.syncBlendCache();
         RenderSystem.blendFuncSeparate(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ZERO);
         RenderSystem.disableBlend();
      } finally {
         RenderSystem.colorMask(true, true, true, true);
         gpuTimer.end(GpuTimer.Stage.GEOMETRY);
      }
   }

   /** 阶段 2c+：立体体积星海光幕 Pass（MRT-2 Far-Face-Only 体积步进 → 双边升采样 Resolve → 全分辨率棱晶剑与骨架白丝）。 */
   void runVeil(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      FxFrame frame,
      PoseStack modelView,
      EngineQuality.Spec spec,
      List<EngineEffect> effects
   ) {
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      gpuTimer.begin(GpuTimer.Stage.VEIL);
      try (RenderFence ignoredFence = RenderFence.enterWithProjection("veil")) {
         boolean drewVeilVol = false;
         int veilActiveW = st.width;
         int veilActiveH = st.height;
         if (pipe.veilPassesAllowed(spec)) {
            try {
               int allocW = Math.max(2, Math.round(st.width * spec.veilScaleMax()));
               int allocH = Math.max(2, Math.round(st.height * spec.veilScaleMax()));
               targets.veil.ensureAllocated(allocW, allocH);

               float veilScale = pipe.quality().currentVeilScale();
               veilActiveW = Math.max(2, Math.min(allocW, Math.round(st.width * veilScale)));
               veilActiveH = Math.max(2, Math.min(allocH, Math.round(st.height * veilScale)));
               targets.veil.bindAndClearActive(veilActiveW, veilActiveH);

               RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
               modelView.setIdentity();
               modelView.mulPoseMatrix(frame.view);
               RenderSystem.applyModelViewMatrix();

               EnginePipeline.RenderContext veilCtx = (veilActiveW == st.width && veilActiveH == st.height)
                  ? st.renderCtx
                  : new EnginePipeline.RenderContext(
                     veilActiveW, veilActiveH,
                     st.currentSceneTex, st.depthTex,
                     st.reliefRendered ? st.reliefMetaTex : st.depthTex,
                     st.reliefUvMaxX, st.reliefUvMaxY, st.reliefRendered,
                     false,
                     st.noise3dTex, st.blackbodyTex, st.blueNoiseTex, st.diskNoiseTex, st.wingAtlasTex,
                     st.renderCtx.worldCaptureReady(), st.renderCtx.worldCaptureTex(), st.renderCtx.worldCaptureFaceSize(),
                     st.renderCtx.worldCaptureCenterX(), st.renderCtx.worldCaptureCenterY(), st.renderCtx.worldCaptureCenterZ(),
                     spec, st.frameCounter
                  );
               int veilVolSpan = DiagnosticProfiler.beginSub(DiagnosticProfiler.SubStage.VEIL_VOL);
               try {
                  for (EngineEffect effect : effects) {
                     if (effect.hasVolumetricVeil()) {
                        if (effect.renderVeilVolume(frame, veilCtx, veilActiveW, veilActiveH)) {
                           drewVeilVol = true;
                        }
                     }
                  }
               } finally {
                  DiagnosticProfiler.endSub(veilVolSpan);
               }
               RenderSystem.disableBlend();
               RenderSystem.disableCull();
            } catch (Throwable veilError) {
               pipe.markVeilDegraded();
               drewVeilVol = false;
               Annihilationblade.LOGGER.error("[Stellaris Engine] Volumetric Star-Sea Veil pass degraded safely until resource reload.", veilError);
            }
         }

         if (drewVeilVol && EngineShaders.starSeaVeilResolveBody != null && EngineShaders.starSeaVeilResolveHdr != null) {
            // 汇聚活跃光幕的保守屏幕空间裁剪矩形，避开屏幕上完全无光幕覆盖的空白像素；任意实例穿行/跨近平面则回退全屏 null
            boolean veilFullScreen = false;
            boolean anyScissor = false;
            float sMinU = 1.0F;
            float sMinV = 1.0F;
            float sMaxU = 0.0F;
            float sMaxV = 0.0F;
            for (EngineEffect effect : effects) {
               if (!effect.hasVolumetricVeil()) {
                  continue;
               }
               EnginePass.ScreenRect rect = effect.veilResolveScissorRect(frame);
               if (rect == null) {
                  veilFullScreen = true;
                  break;
               }
               if (!rect.empty()) {
                  anyScissor = true;
                  if (rect.minU() < sMinU) sMinU = rect.minU();
                  if (rect.minV() < sMinV) sMinV = rect.minV();
                  if (rect.maxU() > sMaxU) sMaxU = rect.maxU();
                  if (rect.maxV() > sMaxV) sMaxV = rect.maxV();
               }
            }
            boolean skipResolve = !veilFullScreen && !anyScissor;
            EnginePass.ScreenRect veilScissor = veilFullScreen ? null : EnginePass.ScreenRect.ofClamped(sMinU, sMinV, sMaxU, sMaxV);

            if (!skipResolve) {
               float veilUvMaxX = targets.veil.uvMaxX();
               float veilUvMaxY = targets.veil.uvMaxY();
               int veilEmitTex = targets.veil.emitTexture();
               int veilMetaTex = targets.veil.metaTexture();
               float camFx = (float)(frame.camera.x - Math.floor(frame.camera.x / 64.0) * 64.0);
               float camFy = (float)(frame.camera.y - Math.floor(frame.camera.y / 64.0) * 64.0);
               float camFz = (float)(frame.camera.z - Math.floor(frame.camera.z / 64.0) * 64.0);

               // Resolve 1: 按比尔-朗伯定律 1 - exp(-sumTau) 回混极夜墨黑宇宙吸光托底至 body
               targets.body.bindWrite();
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               RenderSystem.enableBlend();
               RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
               RenderSystem.setShaderTexture(0, veilEmitTex);
               RenderSystem.setShaderTexture(1, veilMetaTex);
               RenderSystem.setShaderTexture(2, st.depthTex);
               RenderSystem.setShaderTexture(3, st.blackbodyTex);
               ShaderInstance resBody = EngineShaders.starSeaVeilResolveBody;
               resBody.safeGetUniform("InvProj").set(frame.inverseProjection);
               resBody.safeGetUniform("InvView").set(frame.inverseView);
               resBody.safeGetUniform("StTime").set(frame.time);
               resBody.safeGetUniform("OutSize").set((float)st.width, (float)st.height);
               resBody.safeGetUniform("VeilActiveSize").set((float)veilActiveW, (float)veilActiveH);
               resBody.safeGetUniform("VeilUvMax").set(veilUvMaxX, veilUvMaxY);
               resBody.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(st.frameCounter & 4095));
               resBody.safeGetUniform("ResolveParams").set(0.0F, 1.0F, 0.0F, 0.0F);
               int veilResBodySpan = DiagnosticProfiler.beginSub(DiagnosticProfiler.SubStage.VEIL_RESOLVE_BODY);
               try {
                  pipe.drawFullscreen(resBody, null, veilScissor, st.width, st.height);
               } finally {
                  DiagnosticProfiler.endSub(veilResBodySpan);
               }
               st.hasBody = true;

               // Resolve 2: 全分辨率斜坡双边升采样与视差星海写入 hdrGeo（锁定 Alpha 保护吞光吸收掩码）
               targets.hdrGeo.bindWrite();
               RenderSystem.colorMask(true, true, true, false);
               RenderSystem.disableDepthTest();
               RenderSystem.depthMask(false);
               RenderSystem.disableCull();
               GlGuard.syncBlendCache();
               RenderSystem.enableBlend();
               RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);
               RenderSystem.setShaderTexture(0, veilEmitTex);
               RenderSystem.setShaderTexture(1, veilMetaTex);
               RenderSystem.setShaderTexture(2, st.depthTex);
               RenderSystem.setShaderTexture(3, st.blackbodyTex);
               ShaderInstance resHdr = EngineShaders.starSeaVeilResolveHdr;
               resHdr.safeGetUniform("InvProj").set(frame.inverseProjection);
               resHdr.safeGetUniform("InvView").set(frame.inverseView);
               resHdr.safeGetUniform("StTime").set(frame.time);
               resHdr.safeGetUniform("OutSize").set((float)st.width, (float)st.height);
               resHdr.safeGetUniform("VeilActiveSize").set((float)veilActiveW, (float)veilActiveH);
               resHdr.safeGetUniform("VeilUvMax").set(veilUvMaxX, veilUvMaxY);
               resHdr.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(st.frameCounter & 4095));
               resHdr.safeGetUniform("ResolveParams").set(1.0F, 1.0F, 0.0F, 0.0F);
               int veilResHdrSpan = DiagnosticProfiler.beginSub(DiagnosticProfiler.SubStage.VEIL_RESOLVE_HDR);
               try {
                  pipe.drawFullscreen(resHdr, null, veilScissor, st.width, st.height);
               } finally {
                  RenderSystem.colorMask(true, true, true, true);
                  DiagnosticProfiler.endSub(veilResHdrSpan);
               }
               st.hasEffectHdr = true;
            }
         }

         // 全分辨率前景锐度层：星渊蓝宝石棱晶幻影剑 + 全分辨率星白骨架丝与破空锥光
         RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
         modelView.setIdentity();
         modelView.mulPoseMatrix(frame.view);
         RenderSystem.applyModelViewMatrix();

         targets.body.bindWrite();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         GlGuard.syncBlendCache();
         RenderSystem.enableBlend();
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
         int veilOvBodySpan = DiagnosticProfiler.beginSub(DiagnosticProfiler.SubStage.VEIL_OVERLAY_BODY);
         try {
            for (EngineEffect effect : effects) {
               if (effect.hasVolumetricVeil()) {
                  if (effect.renderVeilOverlayBody(frame, st.renderCtx)) {
                     st.hasBody = true;
                  }
               }
            }
         } finally {
            DiagnosticProfiler.endSub(veilOvBodySpan);
         }

         targets.hdrGeo.bindWrite();
         RenderSystem.colorMask(true, true, true, false);
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         GlGuard.syncBlendCache();
         RenderSystem.enableBlend();
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);
         int veilOvHdrSpan = DiagnosticProfiler.beginSub(DiagnosticProfiler.SubStage.VEIL_OVERLAY_HDR);
         try {
            for (EngineEffect effect : effects) {
               if (effect.hasVolumetricVeil()) {
                  if (effect.renderVeilOverlayHdr(frame, st.renderCtx)) {
                     st.hasEffectHdr = true;
                  }
               }
            }
         } finally {
            RenderSystem.colorMask(true, true, true, true);
            GlGuard.syncBlendCache();
            RenderSystem.blendFuncSeparate(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ZERO);
            DiagnosticProfiler.endSub(veilOvHdrSpan);
         }
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
         RenderSystem.disableBlend();
      } finally {
         RenderSystem.colorMask(true, true, true, true);
         gpuTimer.end(GpuTimer.Stage.VEIL);
      }
   }

   /** 阶段 2b：双阶段复用网格空间扭曲 Pass（WarpMask RGBA16F → st_warp_apply 写回 SceneB）。 */
   void runWarp(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      FxFrame frame,
      PoseStack modelView,
      EngineQuality.Spec spec,
      List<EngineEffect> effects,
      boolean hasDirectorCustomStage
   ) {
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      gpuTimer.begin(GpuTimer.Stage.WARP);
      try (RenderFence ignoredFence = RenderFence.enterWithProjection("warp")) {
         int warpW = (spec.preset() == ModConfig.StellarisQualityPreset.BALANCED) ? Math.max(2, st.width / 2) : st.width;
         int warpH = (spec.preset() == ModConfig.StellarisQualityPreset.BALANCED) ? Math.max(2, st.height / 2) : st.height;
         targets.warpMask.ensure(warpW, warpH);
         targets.warpMask.clear();
         targets.warpMask.bindWrite();

         RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
         modelView.setIdentity();
         modelView.mulPoseMatrix(frame.view);
         RenderSystem.applyModelViewMatrix();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.enableBlend();
         RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

         EnginePipeline.RenderContext warpCtx = (warpW == st.width && warpH == st.height)
            ? st.renderCtx
            : new EnginePipeline.RenderContext(
               warpW, warpH,
               st.currentSceneTex, st.depthTex,
               st.reliefRendered ? st.reliefMetaTex : st.depthTex,
               st.reliefUvMaxX, st.reliefUvMaxY, st.reliefRendered,
               false,
               st.noise3dTex, st.blackbodyTex, st.blueNoiseTex, st.diskNoiseTex, st.wingAtlasTex,
               st.renderCtx.worldCaptureReady(), st.renderCtx.worldCaptureTex(), st.renderCtx.worldCaptureFaceSize(),
               st.renderCtx.worldCaptureCenterX(), st.renderCtx.worldCaptureCenterY(), st.renderCtx.worldCaptureCenterZ(),
               spec, st.frameCounter
            );

         for (EngineEffect effect : effects) {
            if (effect.hasWarpGeometry()) {
               if (effect.renderWarpMask(frame, warpCtx)) {
                  st.drewWarp = true;
               }
            }
         }
         if (hasDirectorCustomStage) {
            for (RenderModule module : EngineManager.modules()) {
               RenderModule.CutsceneCapability cutsceneCap = module.cutsceneCapability();
               if (cutsceneCap != null && cutsceneCap.hasCutsceneStageCustomFx()) {
                  if (cutsceneCap.renderCutsceneStageWarp(frame, warpCtx)) {
                     st.drewWarp = true;
                  }
               }
            }
         }
         RenderSystem.disableBlend();

         if (st.drewWarp && EngineShaders.warpApply != null) {
            targets.sceneB.ensure(st.width, st.height);
            targets.sceneB.clearEmitOnly();
            targets.sceneB.bindWriteSingle();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();

            RenderSystem.setShaderTexture(0, st.currentSceneTex);
            RenderSystem.setShaderTexture(1, st.depthTex);
            RenderSystem.setShaderTexture(2, targets.warpMask.texture());
            RenderSystem.setShaderTexture(3, st.reliefRendered ? st.reliefMetaTex : st.depthTex);
            ShaderInstance warpApply = EngineShaders.warpApply;
            warpApply.safeGetUniform("InvProj").set(frame.inverseProjection);
            warpApply.safeGetUniform("OutSize").set((float)st.width, (float)st.height);
            warpApply.safeGetUniform("ReliefParams").set(st.reliefUvMaxX, st.reliefUvMaxY, st.reliefRendered ? 1.0F : 0.0F, 0.0F);
            warpApply.safeGetUniform("WarpParams").set(1.0F, 1.0F, 0.0F, 0.0F);
            pipe.drawFullscreen(warpApply, null, null, st.width, st.height);

            st.currentSceneTex = targets.sceneB.colorTexture();
            st.currentEmitTex = targets.sceneB.emitTexture();
         }
      } finally {
         gpuTimer.end(GpuTimer.Stage.WARP);
      }
   }

   /** 阶段 4.5（2f）：TBO 万级粒子 + 3D 能量丝带（叠加进 hdrGeo，接入三重真前后深度遮挡）。 */
   void runTboParticlesAndRibbons(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      FxFrame frame,
      PoseStack modelView,
      GpuParticles particles,
      RibbonParticles ribbons,
      boolean hasParticles,
      boolean hasRibbons
   ) {
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      gpuTimer.begin(GpuTimer.Stage.TBO);
      try (RenderFence ignoredFence = RenderFence.enterWithProjection("tbo_particles_ribbons")) {
         targets.hdrGeo.bindWrite();
         RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
         modelView.setIdentity();
         modelView.mulPoseMatrix(frame.view);
         RenderSystem.applyModelViewMatrix();
         RenderSystem.colorMask(true, true, true, false);
         boolean useGeoDepth = st.hasAbsorption && st.renderCtx != null && st.renderCtx.hasGeoDepth();
         if (useGeoDepth) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
         } else {
            RenderSystem.disableDepthTest();
         }
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         GlGuard.syncBlendCache();
         RenderSystem.enableBlend();
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);

         int heavyAuxTex = st.heavyRendered ? targets.heavyMrt.auxTexture() : st.depthTex;
         if (hasParticles) {
            int drawnParticles = particles.render(
               frame, st.depthTex,
               st.reliefMetaTex, st.reliefUvMaxX, st.reliefUvMaxY, st.reliefRendered,
               heavyAuxTex, st.heavyUvMaxX, st.heavyUvMaxY, st.heavyRendered
            );
            if (drawnParticles > 0) {
               st.hasEffectHdr = true;
            }
         }
         if (hasRibbons) {
            int drawnRibbons = ribbons.render(
               frame, st.depthTex,
               st.reliefMetaTex, st.reliefUvMaxX, st.reliefUvMaxY, st.reliefRendered,
               heavyAuxTex, st.heavyUvMaxX, st.heavyUvMaxY, st.heavyRendered
            );
            if (drawnRibbons > 0) {
               st.hasEffectHdr = true;
            }
         }
         RenderSystem.disableDepthTest();
         RenderSystem.colorMask(true, true, true, true);
         GlGuard.syncBlendCache();
         RenderSystem.blendFuncSeparate(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ZERO);
         RenderSystem.disableBlend();
      } finally {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.colorMask(true, true, true, true);
         gpuTimer.end(GpuTimer.Stage.TBO);
      }
   }
}
