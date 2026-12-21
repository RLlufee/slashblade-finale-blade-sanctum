package qwq.qingyi.annihilationblade.render_engine;

import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.target.FxTarget;
import qwq.qingyi.annihilationblade.render_engine.gl.DiagnosticProfiler;
import qwq.qingyi.annihilationblade.render_engine.optics.AutoExposure;
import qwq.qingyi.annihilationblade.render_engine.optics.ImpactFrameSequencer;
import qwq.qingyi.annihilationblade.render_engine.optics.OpticsState;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.function.IntConsumer;
import javax.annotation.Nullable;

import qwq.qingyi.annihilationblade.render_engine.capture.CinemaTextures;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gl.GpuTimer;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineQuality;
import qwq.qingyi.annihilationblade.render_engine.gl.RenderFence;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.target.SceneTarget;
import qwq.qingyi.annihilationblade.render_engine.target.EngineTargets;
/**
 * 星穹主帧图光学后处理与 AgX 合成阶段执行器（自 {@link EnginePipeline} 拆出）。
 * <p>
 * 负责 Stage 5a（6 级四源合流双频泛光金字塔）、Stage 5b（1/4 分辨率变形水平星芒）、Stage 6（深度+浮雕遮挡耶稣光）、
 * Stage 7（1×1 GPU 异步自动曝光）、Stage 8（两阶段 AgX 电影合成 + Letterbox），以及满屏三幕导演过场快速通道。
 */
final class EnginePipelineOpticsStage {
   EnginePipelineOpticsStage() {
   }

   /** 执行阶段 5a ~ 阶段 8 全套光学后处理与最终合成。 */
   void runOpticsAndComposite(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      FxFrame frame,
      EngineQuality.Spec spec,
      EngineConfigSnapshot snap,
      OpticsState optics,
      boolean hasCutscene,
      @Nullable RenderModule.CutsceneCapability activeCutsceneCap,
      @Nullable EngineCutsceneBridge.CutsceneSnapshot cutsceneSnap,
      RenderTarget main
   ) {
      GpuTimer gpuTimer = pipe.gpuTimer();
      boolean hasHdrGeo = st.hasHdrGeo();
      boolean anyEmissiveSource = hasHdrGeo || st.heavyRendered || st.reliefRendered || st.hasSceneEmit;

      // 阶段 5a：6 级四源合流 HDR 双频泛光金字塔
      st.bloomStrength = snap.bloomEnabled() ? (snap.bloomStrength() * optics.bloomMultiplier) : 0.0F;
      if (anyEmissiveSource && st.bloomStrength > 0.001F && EngineShaders.bloomDown != null && EngineShaders.bloomUp != null) {
         gpuTimer.begin(GpuTimer.Stage.BLOOM);
         int[] bloomResult = this.runBloomPyramid(
            pipe, st.width, st.height,
            hasHdrGeo, st.heavyRendered, st.reliefRendered, st.hasSceneEmit,
            st.heavyUvMaxX, st.heavyUvMaxY, st.reliefUvMaxX, st.reliefUvMaxY,
            st.heavyRendered ? pipe.targets().heavyMrt.emissiveTexture() : st.currentEmitTex,
            st.reliefColorTex, st.currentEmitTex
         );
         st.bloomTex = bloomResult[0];
         st.lowestBloomTex = bloomResult[1];
         st.bloomDown0Tex = bloomResult[2];
         gpuTimer.end(GpuTimer.Stage.BLOOM);
      }

      // 阶段 5b：1/4 分辨率 4 趟四源合流变形水平星芒
      st.effectiveStreak = snap.anamorphicStreaks() ? optics.streakStrength : 0.0F;
      if (anyEmissiveSource && st.effectiveStreak > 0.001F && EngineShaders.anamorphic != null) {
         gpuTimer.begin(GpuTimer.Stage.STREAK);
         st.streakTex = this.runAnamorphicStreak(
            pipe, st.width, st.height,
            hasHdrGeo, st.heavyRendered, st.reliefRendered, st.hasSceneEmit,
            st.heavyUvMaxX, st.heavyUvMaxY, st.reliefUvMaxX, st.reliefUvMaxY,
            st.reliefColorTex, st.currentEmitTex, optics
         );
         gpuTimer.end(GpuTimer.Stage.STREAK);
      }

      // 阶段 6：连续世界深度 + 3D 浮雕遮挡径向体积光（耶稣光）
      if (anyEmissiveSource && optics.godRayCount > 0 && spec.godRaySteps() > 0 && EngineShaders.godRays != null) {
         gpuTimer.begin(GpuTimer.Stage.GOD_RAYS);
         st.godRayTex = this.runGodRays(
            pipe, frame, st.width, st.height, st.depthTex, st.blueNoiseTex, st.bloomDown0Tex,
            hasHdrGeo, st.heavyRendered, st.reliefRendered, st.hasSceneEmit,
            st.heavyUvMaxX, st.heavyUvMaxY, st.reliefUvMaxX, st.reliefUvMaxY,
            st.reliefColorTex, st.reliefMetaTex, st.currentEmitTex, optics, spec, st.frameCounter
         );
         gpuTimer.end(GpuTimer.Stage.GOD_RAYS);
      }

      // 阶段 7：基准 1.0 全 GPU 1×1 异步自动曝光（4 源一致测光）
      if (optics.autoExposureWeight > 0.001F && EngineShaders.exposure != null) {
         gpuTimer.begin(GpuTimer.Stage.EXPOSURE);
         st.exposureTex = this.runAutoExposure(
            pipe, st.currentSceneTex, st.lowestBloomTex,
            hasHdrGeo, st.heavyRendered, st.reliefRendered, st.hasSceneEmit,
            st.heavyUvMaxX, st.heavyUvMaxY, st.reliefUvMaxX, st.reliefUvMaxY,
            st.reliefColorTex, st.currentEmitTex, st.dtSeconds, optics
         );
         gpuTimer.end(GpuTimer.Stage.EXPOSURE);
      }

      // 阶段 8：两阶段 AgX 电影合成
      this.runComposite(pipe, st, frame, spec, snap, optics, hasCutscene, activeCutsceneCap, cutsceneSnap, main);
   }

   private void runComposite(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      FxFrame frame,
      EngineQuality.Spec spec,
      EngineConfigSnapshot snap,
      OpticsState optics,
      boolean hasCutscene,
      @Nullable RenderModule.CutsceneCapability activeCutsceneCap,
      @Nullable EngineCutsceneBridge.CutsceneSnapshot cutsceneSnap,
      RenderTarget main
   ) {
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      gpuTimer.begin(GpuTimer.Stage.COMPOSITE);
      ImpactFrameSequencer.ResolvedBeat beat = pipe.impactSequencer().resolve(optics);
      float aberration = optics.aberration * snap.chromaticAberration();
      boolean needTwoPassPost = optics.zoomBlur > 0.001F || aberration > 0.001F || beat.strength() > 0.001F;

      EngineShaderProgram comp = EngineShaders.composite;
      boolean hasHdrGeo = st.hasHdrGeo();
      int fallbackTex = st.currentSceneTex;
      EngineGlState.disableDepthTest();
      EngineGlState.depthMask(false);
      EngineGlState.disableCull();
      EngineGlState.disableBlend();

      EngineGlState.setShaderTexture(0, st.currentSceneTex);
      EngineGlState.setShaderTexture(1, hasHdrGeo ? targets.hdrGeo.texture() : fallbackTex);
      EngineGlState.setShaderTexture(2, st.heavyRendered ? targets.heavyMrt.colorTexture() : fallbackTex);
      EngineGlState.setShaderTexture(3, st.heavyRendered ? targets.heavyMrt.auxTexture() : fallbackTex);
      EngineGlState.setShaderTexture(4, st.heavyRendered ? targets.heavyMrt.emissiveTexture() : fallbackTex);
      EngineGlState.setShaderTexture(5, st.bloomTex != 0 ? st.bloomTex : fallbackTex);
      EngineGlState.setShaderTexture(6, st.streakTex != 0 ? st.streakTex : fallbackTex);
      EngineGlState.setShaderTexture(7, st.godRayTex != 0 ? st.godRayTex : fallbackTex);
      EngineGlState.setShaderTexture(8, st.hasBody ? targets.body.texture() : fallbackTex);
      EngineGlState.setShaderTexture(9, st.exposureTex != 0 ? st.exposureTex : fallbackTex);
      EngineGlState.setShaderTexture(10, st.depthTex);
      EngineGlState.setShaderTexture(11, st.blueNoiseTex);

      pipe.setCommonUniforms(comp, frame, st.width, st.height, spec);
      comp.safeGetUniform("HeavySize").set(
         st.heavyRendered ? (float)targets.heavyMrt.width() : (float)st.width,
         st.heavyRendered ? (float)targets.heavyMrt.height() : (float)st.height
      );
      comp.safeGetUniform("HeavyUvMax").set(st.heavyUvMaxX, st.heavyUvMaxY);
      comp.safeGetUniform("ReliefSize").set(
         st.reliefRendered ? (float)targets.relief.width() : (float)st.width,
         st.reliefRendered ? (float)targets.relief.height() : (float)st.height
      );
      comp.safeGetUniform("ReliefUvMax").set(st.reliefUvMaxX, st.reliefUvMaxY);
      comp.safeGetUniform("LayerWeights").set(
         (st.hasBody && !DiagnosticProfiler.isBodyMuted()) ? 1.0F : 0.0F,
         (hasHdrGeo && !DiagnosticProfiler.isHdrGeoMuted()) ? 1.0F : 0.0F,
         st.heavyRendered ? 1.0F : 0.0F,
         optics.detailPreservation
      );
      float erasureFlareStrength = Math.min(1.0F, optics.erasureFlare * snap.screenFlash());
      comp.safeGetUniform("ExtraLayerWeights").set(
         st.reliefRendered ? 1.0F : 0.0F,
         (st.hasSceneEmit && !DiagnosticProfiler.isSceneEmitMuted()) ? 1.0F : 0.0F,
         optics.selectiveDarkVeil,
         erasureFlareStrength
      );
      comp.safeGetUniform("OpticsWeights").set(
         (st.bloomTex != 0 && !DiagnosticProfiler.isBloomMuted()) ? st.bloomStrength : 0.0F,
         st.streakTex != 0 ? st.effectiveStreak : 0.0F,
         st.godRayTex != 0 ? 1.0F : 0.0F,
         st.exposureTex != 0 ? optics.autoExposureWeight : 0.0F
      );
      comp.safeGetUniform("StreakTint").set(optics.streakTintR, optics.streakTintG, optics.streakTintB, 1.0F);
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

      final int compSceneEmit = st.hasSceneEmit ? st.currentEmitTex : fallbackTex;
      final int compReliefColor = st.reliefRendered ? st.reliefColorTex : fallbackTex;
      final int compReliefMeta = st.reliefRendered ? st.reliefMetaTex : fallbackTex;
      IntConsumer compExtraBinder = programId -> {
         EnginePipeline.bindOptional2D(programId, "SceneEmitTex", GlGuard.SCENE_EMIT_UNIT, compSceneEmit);
         EnginePipeline.bindOptional2D(programId, "ReliefColorTex", GlGuard.RELIEF_COLOR_UNIT, compReliefColor);
         EnginePipeline.bindOptional2D(programId, "ReliefMetaTex", GlGuard.RELIEF_META_UNIT, compReliefMeta);
      };

      if (needTwoPassPost) {
         // 严格避开同时作为主色或 SceneEmit 输入的乒乓 FBO，根绝 temporal 无 ripple 路径下的同 FBO 附件自采样
         boolean sceneAInUse = (st.currentSceneTex == targets.sceneA.colorTexture())
            || (st.hasSceneEmit && st.currentEmitTex == targets.sceneA.emitTexture());
         SceneTarget precompTarget = sceneAInUse ? targets.sceneB : targets.sceneA;
         precompTarget.ensure(st.width, st.height);
         precompTarget.bindWriteSingle();
         EngineGlState.disableDepthTest();
         EngineGlState.depthMask(false);
         EngineGlState.disableCull();
         EngineGlState.disableBlend();
         comp.safeGetUniform("PostMode").set(1.0F);
         pipe.drawFullscreen(comp, compExtraBinder, null, st.width, st.height);

         EngineGlBackend.bindTargetWrite(main, true);
         EngineGlState.disableDepthTest();
         EngineGlState.depthMask(false);
         EngineGlState.disableCull();
         EngineGlState.disableBlend();
         EngineGlState.setShaderTexture(0, precompTarget.colorTexture());
         EngineGlState.setShaderTexture(1, precompTarget.colorTexture());
         EngineGlState.setShaderTexture(11, st.blueNoiseTex);
         comp.safeGetUniform("PostMode").set(2.0F);
         pipe.drawFullscreen(comp, null, null, st.width, st.height);
      } else {
         EngineGlBackend.bindTargetWrite(main, true);
         EngineGlState.disableDepthTest();
         EngineGlState.depthMask(false);
         EngineGlState.disableCull();
         EngineGlState.disableBlend();
         comp.safeGetUniform("PostMode").set(0.0F);
         pipe.drawFullscreen(comp, compExtraBinder, null, st.width, st.height);
      }
      if (cutsceneSnap != null && activeCutsceneCap != null && cutsceneSnap.active() && cutsceneSnap.letterboxAmount() > 0.002F) {
         activeCutsceneCap.renderCutsceneLetterboxBars(st.width, st.height, cutsceneSnap.letterboxAmount());
      }
      gpuTimer.end(GpuTimer.Stage.COMPOSITE);
   }

   /** 满屏电影导演过场零世界开销独立 HDR 光学管线（主画面 → 穿隙体积光 → 双频 Bloom/星芒 → 纯正 AgX 电影合成 + 12fps 冲击帧）。 */
   boolean runFullCutsceneFastPath(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      FxFrame frame,
      @Nullable RenderModule.CutsceneCapability activeCutsceneCap,
      EngineCutsceneBridge.CutsceneSnapshot cutsceneSnap,
      EngineQuality.Spec spec,
      EngineConfigSnapshot snap,
      OpticsState optics,
      RenderTarget main
   ) {
      if (activeCutsceneCap == null) {
         return false;
      }
      GpuTimer gpuTimer = pipe.gpuTimer();
      EngineTargets targets = pipe.targets();
      CinemaTextures.INSTANCE.ensureAllUploaded();

      gpuTimer.begin(GpuTimer.Stage.CUTSCENE);
      boolean rendered = false;
      try (RenderFence ignoredFence = RenderFence.enter("cutscene_full")) {
         targets.sceneA.ensure(st.width, st.height);
         targets.sceneB.ensure(st.width, st.height);
         rendered = activeCutsceneCap.renderCutscene(pipe, st, cutsceneSnap, spec, targets.sceneA, targets.sceneB, false);
      } catch (Throwable cineErr) {
         pipe.markCutsceneDegraded();
         activeCutsceneCap.onCutsceneError();
         AnnihilationBladeex.LOGGER.error("[Stellaris Engine] Fullscreen cutscene fast-path degraded safely until resource reload.", cineErr);
         rendered = false;
      } finally {
         gpuTimer.end(GpuTimer.Stage.CUTSCENE);
      }
      if (!rendered) {
         return false;
      }

      EngineCutsceneBridge.CinemaPostSpec post = cutsceneSnap.cinemaPost() != null
         ? cutsceneSnap.cinemaPost()
         : EngineCutsceneBridge.CinemaPostSpec.DEFAULT;

      int sceneTex = targets.sceneA.colorTexture();
      int emitTex = targets.sceneA.emitTexture();

      // 阶段 C1：专属线性 HDR 穿隙径向体积光（严格乒乓 sceneA → sceneB，零自采样）
      if ((post.ray0Strength() > 0.002F || post.ray1Strength() > 0.002F) && EngineShaders.cinematicGodRays != null) {
         gpuTimer.begin(GpuTimer.Stage.GOD_RAYS);
         int raySteps = switch (spec.preset()) {
            case ULTIMATE -> 48;
            case CINEMATIC -> 40;
            default -> 28;
         };
         targets.sceneB.ensure(st.width, st.height);
         targets.sceneB.bindWriteSingle();
         EngineGlState.disableDepthTest();
         EngineGlState.depthMask(false);
         EngineGlState.disableCull();
         EngineGlState.disableBlend();
         EngineGlState.setShaderTexture(0, sceneTex);
         EngineGlState.setShaderTexture(1, st.blueNoiseTex);
         EngineShaderProgram gr = EngineShaders.cinematicGodRays;
         gr.safeGetUniform("OutSize").set((float)st.width, (float)st.height);
         gr.safeGetUniform("FrameMeta").set((float)(st.frameCounter & 4095), (float)raySteps, post.rayThreshold(), cutsceneSnap.timeSec());
         gr.safeGetUniform("RayLight0").set(post.ray0U(), post.ray0V(), post.ray0Strength(), post.ray0Decay());
         gr.safeGetUniform("RayTint0").set(post.ray0R(), post.ray0G(), post.ray0B(), post.ray0Reach());
         gr.safeGetUniform("RayLight1").set(post.ray1U(), post.ray1V(), post.ray1Strength(), post.ray1Decay());
         gr.safeGetUniform("RayTint1").set(post.ray1R(), post.ray1G(), post.ray1B(), post.ray1Reach());
         pipe.drawFullscreen(gr, null, null, st.width, st.height);
         sceneTex = targets.sceneB.colorTexture();
         gpuTimer.end(GpuTimer.Stage.GOD_RAYS);
      }

      // 阶段 C2：6 级物理双频 Bloom（将 emitTex 经 HeavyEmit 槽喂入以同步启用 Alpha 通道多普勒聚束光晕金字塔）
      float bloomStrength = snap.bloomEnabled() ? (snap.bloomStrength() * optics.bloomMultiplier * post.bloomWeight()) : 0.0F;
      int bloomTex = 0;
      if (bloomStrength > 0.001F && EngineShaders.bloomDown != null && EngineShaders.bloomUp != null) {
         gpuTimer.begin(GpuTimer.Stage.BLOOM);
         int[] bloomResult = this.runBloomPyramid(
            pipe, st.width, st.height,
            false, true, false, false,
            1.0F, 1.0F, 1.0F, 1.0F,
            emitTex, emitTex, emitTex
         );
         bloomTex = bloomResult[0];
         gpuTimer.end(GpuTimer.Stage.BLOOM);
      }

      // 阶段 C3：1/4 分辨率变形水平星芒（仅从超高能 BrightEmit 提取，支持蓝图/CRT 零色散单色星芒）
      int streakTex = 0;
      float effectiveStreak = snap.anamorphicStreaks() ? (optics.streakStrength * post.streakWeight()) : 0.0F;
      if (effectiveStreak > 0.001F && EngineShaders.anamorphic != null) {
         gpuTimer.begin(GpuTimer.Stage.STREAK);
         boolean prevMono = optics.anamorphicMonochrome;
         if (post.anamorphicMonochrome()) {
            optics.anamorphicMonochrome = true;
         }
         try {
            streakTex = this.runAnamorphicStreak(
               pipe, st.width, st.height,
               false, false, false, true,
               1.0F, 1.0F, 1.0F, 1.0F,
               emitTex, emitTex, optics
            );
         } finally {
            optics.anamorphicMonochrome = prevMono;
         }
         gpuTimer.end(GpuTimer.Stage.STREAK);
      }

      // 阶段 C4：纯正 AgX Punchy 电影级终极合成（优先委托获胜导演专属合成器，否则回退标准 st_cinematic_composite）
      gpuTimer.begin(GpuTimer.Stage.COMPOSITE);
      float aberration = optics.aberration * snap.chromaticAberration();
      float flashStrength = Math.max(optics.flash, cutsceneSnap.handoffFlash()) * snap.screenFlash();

      boolean customCompositeDone = activeCutsceneCap.renderCustomCutsceneComposite(
         pipe, st, cutsceneSnap, post, spec, snap, optics,
         sceneTex, bloomTex, streakTex, bloomStrength, effectiveStreak, main
      );
      if (customCompositeDone) {
         activeCutsceneCap.renderCutsceneLetterboxBars(st.width, st.height, cutsceneSnap.letterboxAmount());
         gpuTimer.end(GpuTimer.Stage.COMPOSITE);
         return true;
      }

      if (EngineShaders.cinematicComposite != null) {
         EngineShaderProgram cComp = EngineShaders.cinematicComposite;
         EngineGlBackend.bindTargetWrite(main, true);
         EngineGlState.disableDepthTest();
         EngineGlState.depthMask(false);
         EngineGlState.disableCull();
         EngineGlState.disableBlend();

         EngineGlState.setShaderTexture(0, sceneTex);
         EngineGlState.setShaderTexture(1, bloomTex != 0 ? bloomTex : st.blueNoiseTex);
         EngineGlState.setShaderTexture(2, streakTex != 0 ? streakTex : st.blueNoiseTex);
         EngineGlState.setShaderTexture(3, st.blueNoiseTex);

         cComp.safeGetUniform("OutSize").set((float)st.width, (float)st.height);
         cComp.safeGetUniform("FrameMeta").set(
            (float)(st.frameCounter & 4095),
            cutsceneSnap.timeSec(),
            post.filmGrain(),
            post.exposure()
         );
         cComp.safeGetUniform("OpticsWeights").set(
            bloomTex != 0 ? bloomStrength : 0.0F,
            streakTex != 0 ? effectiveStreak : 0.0F,
            bloomTex != 0 ? post.lensGhostWeight() : 0.0F,
            Math.max(post.vignetteWeight(), optics.vignette)
         );
         cComp.safeGetUniform("StreakTint").set(optics.streakTintR, optics.streakTintG, optics.streakTintB, 1.0F);
         cComp.safeGetUniform("PostParams").set(
            optics.zoomBlur,
            aberration,
            post.desaturate(),
            post.punchyContrast()
         );
         cComp.safeGetUniform("Center").set(post.centerU(), post.centerV());
         cComp.safeGetUniform("Flash").set(
            optics.flashR > 0.01F ? optics.flashR : 0.94F,
            optics.flashG > 0.01F ? optics.flashG : 0.98F,
            optics.flashB > 0.01F ? optics.flashB : 1.00F,
            Math.min(1.35F, flashStrength)
         );
         cComp.safeGetUniform("ImpactMeta").set(
            post.impactStrength(),
            (float)post.impactMode(),
            cutsceneSnap.totalProgress(),
            post.impactInkProgress()
         );
         cComp.safeGetUniform("ImpactAccent").set(
            post.impactAccentR(),
            post.impactAccentG(),
            post.impactAccentB(),
            post.impactTear()
         );
         pipe.drawFullscreen(cComp, null, null, st.width, st.height);
      } else {
         // 兜底兼容：若 cinematicComposite 未加载，平滑退回标准合成器
         EngineShaderProgram comp = EngineShaders.composite;
         EngineGlBackend.bindTargetWrite(main, true);
         EngineGlState.disableDepthTest();
         EngineGlState.depthMask(false);
         EngineGlState.disableCull();
         EngineGlState.disableBlend();
         EngineGlState.setShaderTexture(0, sceneTex);
         EngineGlState.setShaderTexture(1, sceneTex);
         EngineGlState.setShaderTexture(2, sceneTex);
         EngineGlState.setShaderTexture(3, sceneTex);
         EngineGlState.setShaderTexture(4, sceneTex);
         EngineGlState.setShaderTexture(5, bloomTex != 0 ? bloomTex : sceneTex);
         EngineGlState.setShaderTexture(6, streakTex != 0 ? streakTex : sceneTex);
         EngineGlState.setShaderTexture(7, sceneTex);
         EngineGlState.setShaderTexture(8, sceneTex);
         EngineGlState.setShaderTexture(9, sceneTex);
         EngineGlState.setShaderTexture(10, st.depthTex);
         EngineGlState.setShaderTexture(11, st.blueNoiseTex);
         pipe.setCommonUniforms(comp, frame, st.width, st.height, spec);
         comp.safeGetUniform("HeavySize").set((float)st.width, (float)st.height);
         comp.safeGetUniform("HeavyUvMax").set(1.0F, 1.0F);
         comp.safeGetUniform("ReliefSize").set((float)st.width, (float)st.height);
         comp.safeGetUniform("ReliefUvMax").set(1.0F, 1.0F);
         comp.safeGetUniform("LayerWeights").set(0.0F, 0.0F, 0.0F, 0.0F);
         comp.safeGetUniform("ExtraLayerWeights").set(0.0F, 0.0F, optics.selectiveDarkVeil, 0.0F);
         comp.safeGetUniform("OpticsWeights").set(
            bloomTex != 0 ? bloomStrength : 0.0F,
            streakTex != 0 ? effectiveStreak : 0.0F,
            0.0F,
            0.0F
         );
         comp.safeGetUniform("StreakTint").set(optics.streakTintR, optics.streakTintG, optics.streakTintB, 1.0F);
         comp.safeGetUniform("Flash").set(optics.flashR, optics.flashG, optics.flashB, Math.min(1.0F, flashStrength));
         comp.safeGetUniform("Vignette").set(0.01F, 0.02F, 0.06F, optics.vignette);
         comp.safeGetUniform("PostParams").set(0.0F, 0.0F, aberration, optics.zoomBlur);
         comp.safeGetUniform("Center").set(post.centerU(), post.centerV());
         comp.safeGetUniform("ImpactMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
         comp.safeGetUniform("ImpactFg").set(1.0F, 1.0F, 1.0F, 0.0F);
         comp.safeGetUniform("ImpactBg").set(0.0F, 0.0F, 0.0F, 0.0F);
         comp.safeGetUniform("PostMode").set(0.0F);
         pipe.drawFullscreen(comp, null, null, st.width, st.height);
      }

      activeCutsceneCap.renderCutsceneLetterboxBars(st.width, st.height, cutsceneSnap.letterboxAmount());
      gpuTimer.end(GpuTimer.Stage.COMPOSITE);
      return true;
   }

   /** 运行 6 级四源合流双频泛光金字塔，返回 {@code {最终升采样纹理, 最低级降采样纹理, 首级降采样纹理 bloomDown[0]}}。 */
   private int[] runBloomPyramid(
      EnginePipeline pipe,
      int width, int height,
      boolean hasHdrGeo, boolean hasHeavyMrt, boolean hasRelief, boolean hasSceneEmit,
      float heavyUvMaxX, float heavyUvMaxY, float reliefUvMaxX, float reliefUvMaxY,
      int heavyEmitTex, int reliefColorTex, int sceneEmitTex
   ) {
      EngineTargets targets = pipe.targets();
      EngineShaderProgram down = EngineShaders.bloomDown;
      EngineShaderProgram up = EngineShaders.bloomUp;
      int levels = 0;
      int srcW = width;
      int srcH = height;
      int safeFallback = hasHdrGeo ? targets.hdrGeo.texture()
         : (hasHeavyMrt ? heavyEmitTex
         : (hasRelief ? reliefColorTex : sceneEmitTex));
      int srcTex = hasHdrGeo ? targets.hdrGeo.texture() : safeFallback;
      int heavyEmissiveTex = hasHeavyMrt ? heavyEmitTex : safeFallback;
      int reliefTex = hasRelief ? reliefColorTex : safeFallback;
      int emitTex = hasSceneEmit ? sceneEmitTex : safeFallback;
      EngineGlState.disableBlend();

      for (int i = 0; i < EngineTargets.BLOOM_LEVELS; i++) {
         int w = width >> (i + 1);
         int h = height >> (i + 1);
         if (w < 2 || h < 2) {
            break;
         }
         FxTarget target = targets.bloomDown[i];
         target.ensure(w, h);
         target.bindWrite();
         EngineGlState.setShaderTexture(0, srcTex);
         EngineGlState.setShaderTexture(1, i == 0 ? heavyEmissiveTex : srcTex);
         EngineGlState.setShaderTexture(2, i == 0 ? reliefTex : srcTex);
         EngineGlState.setShaderTexture(3, i == 0 ? emitTex : srcTex);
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
         pipe.drawFullscreen(down, null, null, w, h);
         srcTex = target.texture();
         srcW = w;
         srcH = h;
         levels++;
      }

      if (levels == 0) {
         return new int[]{0, 0, 0};
      }
      int down0Tex = targets.bloomDown[0].texture();
      int lowestTex = targets.bloomDown[levels - 1].texture();
      int lowerTex = lowestTex;
      int lowerW = targets.bloomDown[levels - 1].width();
      int lowerH = targets.bloomDown[levels - 1].height();

      for (int i = levels - 2; i >= 0; i--) {
         FxTarget target = targets.bloomUp[i];
         int tw = targets.bloomDown[i].width();
         int th = targets.bloomDown[i].height();
         target.ensure(tw, th);
         target.bindWrite();
         EngineGlState.setShaderTexture(0, lowerTex);
         EngineGlState.setShaderTexture(1, targets.bloomDown[i].texture());
         up.safeGetUniform("TexelSize").set(1.0F / lowerW, 1.0F / lowerH);
         float scatter = i >= 2 ? 0.72F : 0.54F;
         float radius = i >= 2 ? 1.15F : 0.92F;
         up.safeGetUniform("BlendParams").set(radius, scatter);
         pipe.drawFullscreen(up, null, null, tw, th);
         lowerTex = target.texture();
         lowerW = tw;
         lowerH = th;
      }
      return new int[]{lowerTex, lowestTex, down0Tex};
   }

   /** 运行 1/4 分辨率 4 趟四源合流屏宽归一化变形水平星芒（Anamorphic Streak）。 */
   private int runAnamorphicStreak(
      EnginePipeline pipe,
      int width, int height,
      boolean hasHdrGeo, boolean hasHeavyMrt, boolean hasRelief, boolean hasSceneEmit,
      float heavyUvMaxX, float heavyUvMaxY, float reliefUvMaxX, float reliefUvMaxY,
      int reliefColorTex, int sceneEmitTex,
      OpticsState optics
   ) {
      EngineTargets targets = pipe.targets();
      EngineShaderProgram shader = EngineShaders.anamorphic;
      int sw = Math.max(4, width / 4);
      int sh = Math.max(4, height / 4);
      targets.streakA.ensure(sw, sh);
      targets.streakB.ensure(sw, sh);
      EngineGlState.disableBlend();

      targets.streakA.bindWrite();
      int safeFallback = hasHdrGeo ? targets.hdrGeo.texture()
         : (hasHeavyMrt ? targets.heavyMrt.emissiveTexture()
         : (hasRelief ? reliefColorTex : sceneEmitTex));
      EngineGlState.setShaderTexture(0, hasHdrGeo ? targets.hdrGeo.texture() : safeFallback);
      EngineGlState.setShaderTexture(1, hasHeavyMrt ? targets.heavyMrt.emissiveTexture() : safeFallback);
      EngineGlState.setShaderTexture(2, hasRelief ? reliefColorTex : safeFallback);
      EngineGlState.setShaderTexture(3, hasSceneEmit ? sceneEmitTex : safeFallback);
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
      pipe.drawFullscreen(shader, null, null, sw, sh);

      float resScale = Math.max(0.5F, sw / 480.0F);
      float[] strides = new float[]{1.0F, 2.2F, 4.8F, 10.5F};
      float[] decays = new float[]{0.84F, 0.82F, 0.78F, 0.74F};
      boolean readA = true;
      for (int p = 0; p < strides.length; p++) {
         FxTarget src = readA ? targets.streakA : targets.streakB;
         FxTarget dst = readA ? targets.streakB : targets.streakA;
         dst.bindWrite();
         EngineGlState.setShaderTexture(0, src.texture());
         EngineGlState.setShaderTexture(1, src.texture());
         EngineGlState.setShaderTexture(2, src.texture());
         EngineGlState.setShaderTexture(3, src.texture());
         shader.safeGetUniform("TexelSize").set(1.0F / sw, 1.0F / sh);
         shader.safeGetUniform("HeavyUvMax").set(1.0F, 1.0F);
         shader.safeGetUniform("ReliefUvMax").set(1.0F, 1.0F);
         shader.safeGetUniform("PassParams").set(1.0F, strides[p] * resScale, decays[p], optics.anamorphicMonochrome ? 1.0F : 0.0F);
         shader.safeGetUniform("LayerWeights").set(1.0F, 0.0F, 0.0F, 0.0F);
         pipe.drawFullscreen(shader, null, null, sw, sh);
         readA = !readA;
      }
      return (readA ? targets.streakA : targets.streakB).texture();
   }

   /** 运行带连续世界深度 + 3D 浮雕法阵遮挡的自发光专属径向体积光（耶稣光）。 */
   private int runGodRays(
      EnginePipeline pipe,
      FxFrame frame, int width, int height, int depthTex, int blueNoiseTex, int bloomDown0Tex,
      boolean hasHdrGeo, boolean hasHeavyMrt, boolean hasRelief, boolean hasSceneEmit,
      float heavyUvMaxX, float heavyUvMaxY, float reliefUvMaxX, float reliefUvMaxY,
      int reliefColorTex, int reliefMetaTex, int sceneEmitTex,
      OpticsState optics, EngineQuality.Spec spec, int frameCounter
   ) {
      EngineTargets targets = pipe.targets();
      EngineShaderProgram shader = EngineShaders.godRays;
      int gw = spec.fullResGodRays() ? width : Math.max(2, width / 2);
      int gh = spec.fullResGodRays() ? height : Math.max(2, height / 2);
      targets.godRays.ensure(gw, gh);
      targets.godRays.bindWrite();
      EngineGlState.disableBlend();

      boolean usePrefiltered = bloomDown0Tex != 0;
      int safeFallback = usePrefiltered ? bloomDown0Tex
         : (hasHdrGeo ? targets.hdrGeo.texture()
         : (hasHeavyMrt ? targets.heavyMrt.emissiveTexture()
         : (hasRelief ? reliefColorTex : sceneEmitTex)));
      int primaryTex = usePrefiltered ? bloomDown0Tex : (hasHdrGeo ? targets.hdrGeo.texture() : safeFallback);
      EngineGlState.setShaderTexture(0, primaryTex);
      EngineGlState.setShaderTexture(1, hasHeavyMrt ? targets.heavyMrt.emissiveTexture() : safeFallback);
      EngineGlState.setShaderTexture(2, blueNoiseTex);
      EngineGlState.setShaderTexture(3, depthTex);
      EngineGlState.setShaderTexture(4, hasRelief ? reliefMetaTex : depthTex);
      EngineGlState.setShaderTexture(5, hasRelief ? reliefColorTex : safeFallback);
      EngineGlState.setShaderTexture(6, hasSceneEmit ? sceneEmitTex : safeFallback);

      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)gw, (float)gh);
      shader.safeGetUniform("HeavyUvMax").set(heavyUvMaxX, heavyUvMaxY);
      shader.safeGetUniform("ReliefUvMax").set(reliefUvMaxX, reliefUvMaxY);
      shader.safeGetUniform("Meta").set(
         (float)spec.godRaySteps(),
         (float)(frameCounter & 1023),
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
      pipe.drawFullscreen(shader, null, null, gw, gh);
      return targets.godRays.texture();
   }

   /** 在 1×1 RG16F 双缓冲目标上纯 GPU 计算基准 1.0 防过曝自动曝光（4 源一致测光）。 */
   private int runAutoExposure(
      EnginePipeline pipe,
      int sceneTex, int lowestBloomTex,
      boolean hasHdrGeo, boolean hasHeavyMrt, boolean hasRelief, boolean hasSceneEmit,
      float heavyUvMaxX, float heavyUvMaxY, float reliefUvMaxX, float reliefUvMaxY,
      int reliefColorTex, int sceneEmitTex,
      float dtSeconds, OpticsState optics
   ) {
      EngineTargets targets = pipe.targets();
      AutoExposure autoExposure = pipe.autoExposure();
      EngineShaderProgram shader = EngineShaders.exposure;
      FxTarget prev = autoExposure.previousTarget(targets);
      FxTarget curr = autoExposure.currentTarget(targets);
      prev.ensure(1, 1);
      curr.ensure(1, 1);
      curr.bindWrite();
      EngineGlState.disableBlend();

      boolean hasBloom = lowestBloomTex != 0;
      EngineGlState.setShaderTexture(0, sceneTex);
      EngineGlState.setShaderTexture(1, hasBloom ? lowestBloomTex : (hasHdrGeo ? targets.hdrGeo.texture() : sceneTex));
      EngineGlState.setShaderTexture(2, prev.texture());
      EngineGlState.setShaderTexture(3, hasHeavyMrt ? targets.heavyMrt.emissiveTexture() : sceneTex);
      EngineGlState.setShaderTexture(4, hasRelief ? reliefColorTex : sceneTex);
      EngineGlState.setShaderTexture(5, hasSceneEmit ? sceneEmitTex : sceneTex);
      shader.safeGetUniform("HeavyUvMax").set(heavyUvMaxX, heavyUvMaxY);
      shader.safeGetUniform("ReliefUvMax").set(reliefUvMaxX, reliefUvMaxY);
      shader.safeGetUniform("AdaptParams").set(
         dtSeconds,
         AutoExposure.TAU_DARKEN,
         AutoExposure.TAU_BRIGHTEN,
         autoExposure.initialized() ? 1.0F : 0.0F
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
      pipe.drawFullscreen(shader, null, null, 1, 1);
      autoExposure.markUpdated();
      return autoExposure.readableTexture(targets);
   }
}
