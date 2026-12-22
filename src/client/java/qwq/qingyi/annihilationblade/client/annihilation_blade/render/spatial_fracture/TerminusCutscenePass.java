package qwq.qingyi.annihilationblade.client.annihilation_blade.render.spatial_fracture;

import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;

import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;

import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.tesseract.TesseractWorldSnapshot;
import qwq.qingyi.annihilationblade.modern_ui.TerminusRedactionAtlas;
import qwq.qingyi.annihilationblade.render_engine.EngineCutsceneBridge;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.EnginePipelineFrameState;
import qwq.qingyi.annihilationblade.render_engine.capture.CinemaTextures;
import qwq.qingyi.annihilationblade.render_engine.capture.WorldCapture;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineQuality;
import qwq.qingyi.annihilationblade.render_engine.optics.OpticsState;
import qwq.qingyi.annihilationblade.render_engine.target.SceneTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import javax.annotation.Nullable;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import net.minecraft.util.Mth;
import org.lwjgl.opengl.GL11;

/**
 * 湮灭之刃 SA 五幕独立 HDR 异空间导演过场 × 专属冷靛电影合成器 × 2.39:1 纯黑 Letterbox 渲染通道。
 * <p>
 * 严格零活动 FBO 自采样铁律：
 * <ul>
 *   <li>Act I → Act II 溶解、Act II → Act III 蓝图剃刀扫描、Act III → Act IV 物理 CRT 折叠压扁均使用独立 {@code scratchScene}
 *       作为上一幕只读输出源，再写入 {@code outScene}（{@code outColor + outEmit} 双附件）；</li>
 *   <li>Prologue 46~56t 真 3D 碎屏掀开与 Act V 438~456t 破镜回场以只读方式采样实景 {@code currentSceneTex / currentEmitTex}；</li>
 *   <li>阶段 C4 通过 {@link #renderCustomComposite} 走专属 {@code ab_sa_cinematic_composite}（0% 暖金鬼影、蓝图零色散星芒、4 拍手绘居合冲击帧）。</li>
 * </ul>
 */
public final class TerminusCutscenePass {
   private TerminusCutscenePass() {
   }

   public static boolean renderCutscene(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      TerminusCutsceneController.FrameSnapshot snap,
      EngineQuality.Spec spec,
      SceneTarget outScene,
      @Nullable SceneTarget scratchScene,
      boolean crossfadeMode
   ) {
      if (snap == null || !snap.active() || snap.opacity() <= 0.002F || !TerminusShaders.spatialCutsceneReady()) {
         return false;
      }

      boolean canPingPong = scratchScene != null && scratchScene != outScene;
      int w = st.width;
      int h = st.height;
      int blueNoise = st.blueNoiseTex;
      int noise3d = st.noise3dTex;
      int frameIdx = st.frameCounter & 4095;
      float steps = switch (spec.preset()) {
         case ULTIMATE -> 64.0F;
         case CINEMATIC -> 48.0F;
         default -> 32.0F;
      };

      // 1. Act I -> Act II 十字斩碎镜群与向四周拨幕揭露（先将 Act II 碎星核渲染进只读 scratchScene，再由 Act I 在三维镜群背后折射与拨幕揭露！）
      if (snap.act1Weight() > 0.005F && snap.act2Weight() > 0.005F && canPingPong) {
         renderAct2(pipe, snap, scratchScene, blueNoise, blueNoise, 0.0F, blueNoise, noise3d, w, h, frameIdx, steps);
         renderAct1(pipe, snap, outScene, scratchScene.colorTexture(), scratchScene.emitTexture(), true, false, true,
            blueNoise, noise3d, w, h, frameIdx, steps);
         return true;
      }

      // 2. Prologue 碎屏破界 / Act I 万象碎镜裂谷
      if (snap.act1Weight() > 0.005F) {
         renderAct1(
            pipe, snap, outScene,
            crossfadeMode ? st.currentSceneTex : blueNoise,
            crossfadeMode ? st.currentEmitTex : blueNoise,
            crossfadeMode && st.hasSceneEmit,
            crossfadeMode,
            false,
            blueNoise, noise3d, w, h, frameIdx, steps
         );
         return true;
      }

      // 3. Act II 高维审视·碎星终焉核
      if (snap.act2Weight() > 0.005F) {
         renderAct2(pipe, snap, outScene, blueNoise, blueNoise, 0.0F, blueNoise, noise3d, w, h, frameIdx, steps);
         return true;
      }

      // 4. Act III 维度降维·现实格式化（先渲染 Act II 冷靛星核至 scratch，供纯白剃刀波前做实时剥色 Sobel 线稿！）
      if (snap.act3Weight() > 0.005F) {
         int srcCol = blueNoise;
         int srcEmit = blueNoise;
         if (canPingPong) {
            renderAct2(pipe, snap, scratchScene, blueNoise, blueNoise, 0.0F, blueNoise, noise3d, w, h, frameIdx, steps);
            srcCol = scratchScene.colorTexture();
            srcEmit = scratchScene.emitTexture();
         }
         renderAct3(pipe, snap, outScene, srcCol, srcEmit, blueNoise, w, h, frameIdx);
         return true;
      }

      // 5. Act IV 奇点归零·CRT 折叠压扁与四连居合（前半 CRT 压扁期将 Act III 蓝图残骸喂入 scratch）
      if (snap.act4Weight() > 0.005F) {
         int srcCol = blueNoise;
         int srcEmit = blueNoise;
         if (canPingPong && snap.act4Progress() < 0.50F) {
            renderAct3(pipe, snap, scratchScene, blueNoise, blueNoise, blueNoise, w, h, frameIdx);
            srcCol = scratchScene.colorTexture();
            srcEmit = scratchScene.emitTexture();
         }
         renderAct4(pipe, snap, outScene, srcCol, srcEmit, blueNoise, w, h, frameIdx);
         return true;
      }

      // 6. Act V 4D 拓扑魔方迎面轰砸·神识归体
      if (snap.act5Weight() > 0.005F) {
         renderAct5(
            pipe, snap, outScene,
            crossfadeMode ? st.currentSceneTex : blueNoise,
            crossfadeMode ? st.currentEmitTex : blueNoise,
            crossfadeMode,
            crossfadeMode && st.hasSceneEmit,
            blueNoise, noise3d, w, h, frameIdx
         );
         return true;
      }

      return false;
   }

   private static void renderAct1(
      EnginePipeline pipe,
      TerminusCutsceneController.FrameSnapshot snap,
      SceneTarget dst,
      int prevSceneTex, int prevEmitTex, boolean hasPrevEmit, boolean isCrossfade, boolean hasAct2Backdrop,
      int blueNoise, int noise3d, int w, int h, int frameIdx, float steps
   ) {
      EngineShaderProgram s = TerminusShaders.saAct1Mirrors;
      boolean wcLive = WorldCapture.INSTANCE.ready() && WorldCapture.INSTANCE.atlasTexture() != 0;
      TesseractWorldSnapshot snapFallback = TesseractWorldSnapshot.INSTANCE;
      boolean snapValid = !wcLive && snapFallback.isValid();
      boolean wcReady = wcLive || snapValid;
      int wcTex = wcLive ? WorldCapture.INSTANCE.atlasTexture() : (snapValid ? snapFallback.textureId() : blueNoise);
      float wcFace = wcLive ? (float)WorldCapture.INSTANCE.faceSize() : (snapValid ? snapFallback.faceSize() : 64.0F);
      int nebulaTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.TERMINUS_CAUSALITY_NEBULA, blueNoise);

      dst.bindWriteDual();
      EngineGlState.disableDepthTest();
      EngineGlState.depthMask(false);
      EngineGlState.disableCull();
      EngineGlState.disableBlend();

      EngineGlState.setShaderTexture(0, prevSceneTex > 0 ? prevSceneTex : blueNoise);
      EngineGlState.setShaderTexture(1, prevEmitTex > 0 ? prevEmitTex : blueNoise);
      EngineGlState.setShaderTexture(2, wcTex);
      EngineGlState.setShaderTexture(3, nebulaTex);
      EngineGlState.setShaderTexture(4, blueNoise);

      s.safeGetUniform("OutSize").set((float)w, (float)h);
      s.safeGetUniform("FrameMeta").set((float)frameIdx, snap.timeSec(), snap.seed01(), steps);
      s.safeGetUniform("ActMeta").set(snap.act1Progress(), snap.opacity(), wcFace, wcReady ? 1.0F : 0.0F);
      s.safeGetUniform("BreakMeta").set(
         isCrossfade ? snap.screenBreakProgress() : 0.0F,
         hasPrevEmit ? 1.0F : 0.0F,
         Mth.sin(snap.act1Progress() * Mth.PI) * 0.08F * (1.0F - snap.act1FinalePart()),
         1.0F
      );
      s.safeGetUniform("FinaleMeta").set(
         snap.act1FinaleCleave(),
         snap.act1FinalePart(),
         hasAct2Backdrop ? snap.act1Act2BackdropMix() : 0.0F,
         snap.act1CleaveFlash()
      );
      pipe.drawFullscreen(s, programId -> EnginePipeline.bindNoise3D(programId, noise3d), null, w, h);
   }

   private static void renderAct2(
      EnginePipeline pipe,
      TerminusCutsceneController.FrameSnapshot snap,
      SceneTarget dst,
      int prevSceneTex, int prevEmitTex, float prevBlendW,
      int blueNoise, int noise3d, int w, int h, int frameIdx, float steps
   ) {
      EngineShaderProgram s = TerminusShaders.saAct2StarCore;
      int nebulaTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.TERMINUS_CAUSALITY_NEBULA, blueNoise);

      dst.bindWriteDual();
      EngineGlState.disableDepthTest();
      EngineGlState.depthMask(false);
      EngineGlState.disableCull();
      EngineGlState.disableBlend();

      EngineGlState.setShaderTexture(0, prevSceneTex > 0 ? prevSceneTex : blueNoise);
      EngineGlState.setShaderTexture(1, prevEmitTex > 0 ? prevEmitTex : blueNoise);
      EngineGlState.setShaderTexture(2, nebulaTex);
      EngineGlState.setShaderTexture(3, blueNoise);

      s.safeGetUniform("OutSize").set((float)w, (float)h);
      s.safeGetUniform("FrameMeta").set((float)frameIdx, snap.timeSec(), snap.seed01(), steps);
      s.safeGetUniform("ActMeta").set(snap.act2Progress(), snap.slitOpen(), prevBlendW, snap.alertAlpha());
      s.safeGetUniform("CamMeta").set(snap.starCoreYaw(), snap.starCorePitch(), snap.starCoreDist(), snap.starCoreRoll());
      pipe.drawFullscreen(s, programId -> EnginePipeline.bindNoise3D(programId, noise3d), null, w, h);
   }

   private static void renderAct3(
      EnginePipeline pipe,
      TerminusCutsceneController.FrameSnapshot snap,
      SceneTarget dst,
      int srcColTex, int srcEmitTex, int blueNoise, int w, int h, int frameIdx
   ) {
      EngineShaderProgram s = TerminusShaders.saAct3Blueprint;
      int bakedTex = TerminusRedactionAtlas.INSTANCE.ensureBakedTexture();
      boolean atlasOk = bakedTex > 0;
      int atlasTex = atlasOk ? bakedTex : blueNoise;

      dst.bindWriteDual();
      EngineGlState.disableDepthTest();
      EngineGlState.depthMask(false);
      EngineGlState.disableCull();
      EngineGlState.disableBlend();

      EngineGlState.setShaderTexture(0, srcColTex > 0 ? srcColTex : blueNoise);
      EngineGlState.setShaderTexture(1, srcEmitTex > 0 ? srcEmitTex : blueNoise);
      EngineGlState.setShaderTexture(2, atlasTex);
      EngineGlState.setShaderTexture(3, blueNoise);

      s.safeGetUniform("OutSize").set((float)w, (float)h);
      s.safeGetUniform("FrameMeta").set((float)frameIdx, snap.timeSec(), snap.seed01(), atlasOk ? 1.0F : 0.0F);
      s.safeGetUniform("FormatMeta").set(snap.act3Progress(), snap.blueprintSweepU(), snap.blueprintSliceErase(), snap.blueprintRedactPop());
      pipe.drawFullscreen(s, null, null, w, h);
   }

   private static void renderAct4(
      EnginePipeline pipe,
      TerminusCutsceneController.FrameSnapshot snap,
      SceneTarget dst,
      int srcColTex, int srcEmitTex, int blueNoise, int w, int h, int frameIdx
   ) {
      EngineShaderProgram s = TerminusShaders.saAct4Zero;
      dst.bindWriteDual();
      EngineGlState.disableDepthTest();
      EngineGlState.depthMask(false);
      EngineGlState.disableCull();
      EngineGlState.disableBlend();

      EngineGlState.setShaderTexture(0, srcColTex > 0 ? srcColTex : blueNoise);
      EngineGlState.setShaderTexture(1, srcEmitTex > 0 ? srcEmitTex : blueNoise);
      EngineGlState.setShaderTexture(2, blueNoise);

      s.safeGetUniform("OutSize").set((float)w, (float)h);
      s.safeGetUniform("FrameMeta").set((float)frameIdx, snap.timeSec(), snap.seed01(), 0.0F);
      s.safeGetUniform("ZeroMeta").set(snap.act4Progress(), snap.crtVertSquash(), snap.crtHorizSquash(), snap.silenceMix());
      s.safeGetUniform("SlashMeta").set(snap.slashStage(), snap.slashFlash(), 0.0F, 0.0F);
      pipe.drawFullscreen(s, null, null, w, h);
   }

   private static void renderAct5(
      EnginePipeline pipe,
      TerminusCutsceneController.FrameSnapshot snap,
      SceneTarget dst,
      int worldColTex, int worldEmitTex, boolean hasWorldScene, boolean hasWorldEmit,
      int blueNoise, int noise3d, int w, int h, int frameIdx
   ) {
      EngineShaderProgram s = TerminusShaders.saAct5Supernova;
      int diskTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.TERMINUS_NEBULA_DISK, blueNoise);

      dst.bindWriteDual();
      EngineGlState.disableDepthTest();
      EngineGlState.depthMask(false);
      EngineGlState.disableCull();
      EngineGlState.disableBlend();

      EngineGlState.setShaderTexture(0, (hasWorldScene && worldColTex > 0) ? worldColTex : blueNoise);
      EngineGlState.setShaderTexture(1, (hasWorldEmit && worldEmitTex > 0) ? worldEmitTex : blueNoise);
      EngineGlState.setShaderTexture(2, diskTex);
      EngineGlState.setShaderTexture(3, blueNoise);

      s.safeGetUniform("OutSize").set((float)w, (float)h);
      s.safeGetUniform("FrameMeta").set((float)frameIdx, snap.timeSec(), snap.seed01(), 0.0F);
      s.safeGetUniform("NovaMeta").set(snap.act5Progress(), snap.curtainSplit(), snap.reentryMix(), hasWorldEmit ? 1.0F : 0.0F);
      s.safeGetUniform("SlamMeta").set(snap.slamCoil(), snap.slamBallistic(), snap.slamAftermath(), hasWorldScene ? 1.0F : 0.0F);
      pipe.drawFullscreen(s, programId -> EnginePipeline.bindNoise3D(programId, noise3d), null, w, h);
   }

   /** 专属 C4 电影终极合成通道（0% 暖金镜头鬼影、蓝图自动零色散单色星芒、4 拍递增角度冷靛居合冲击帧）。 */
   public static boolean renderCustomComposite(
      EnginePipeline pipe,
      EnginePipelineFrameState st,
      EngineCutsceneBridge.CutsceneSnapshot snap,
      EngineCutsceneBridge.CinemaPostSpec post,
      EngineConfigSnapshot cfgSnap,
      OpticsState optics,
      int sceneTex,
      int bloomTex,
      int streakTex,
      float bloomStrength,
      float effectiveStreak,
      RenderTarget main
   ) {
      EngineShaderProgram comp = TerminusShaders.saCinematicComposite;
      if (comp == null || !(snap instanceof TerminusCutsceneController.FrameSnapshot fs)) {
         return false;
      }

      float aberration = optics.aberration * cfgSnap.chromaticAberration();
      float flashStrength = Math.max(optics.flash, snap.handoffFlash()) * cfgSnap.screenFlash();
      boolean mono = post.anamorphicMonochrome();

      EngineGlBackend.bindTargetWrite(main, true);
      EngineGlState.disableDepthTest();
      EngineGlState.depthMask(false);
      EngineGlState.disableCull();
      EngineGlState.disableBlend();

      EngineGlState.setShaderTexture(0, sceneTex);
      EngineGlState.setShaderTexture(1, bloomTex != 0 ? bloomTex : st.blueNoiseTex);
      EngineGlState.setShaderTexture(2, streakTex != 0 ? streakTex : st.blueNoiseTex);
      EngineGlState.setShaderTexture(3, st.blueNoiseTex);

      comp.safeGetUniform("OutSize").set((float)st.width, (float)st.height);
      comp.safeGetUniform("FrameMeta").set((float)(st.frameCounter & 4095), snap.timeSec(), post.filmGrain(), post.exposure());
      comp.safeGetUniform("OpticsWeights").set(
         bloomTex != 0 ? bloomStrength : 0.0F,
         streakTex != 0 ? effectiveStreak : 0.0F,
         bloomTex != 0 ? post.lensGhostWeight() : 0.0F,
         Math.max(post.vignetteWeight(), optics.vignette)
      );
      comp.safeGetUniform("StreakTint").set(optics.streakTintR, optics.streakTintG, optics.streakTintB, mono ? 1.0F : 0.0F);
      comp.safeGetUniform("PostParams").set(optics.zoomBlur, aberration, post.desaturate(), post.punchyContrast());
      comp.safeGetUniform("Center").set(post.centerU(), post.centerV());
      comp.safeGetUniform("Flash").set(
         optics.flashR > 0.01F ? optics.flashR : 0.88F,
         optics.flashG > 0.01F ? optics.flashG : 0.96F,
         optics.flashB > 0.01F ? optics.flashB : 1.00F,
         Math.min(1.25F, flashStrength)
      );
      float beatOrProg = (fs.cinemaPost() != null && post.impactMode() == 3) ? fs.cinemaPost().impactBeatFloat() : snap.totalProgress();
      comp.safeGetUniform("ImpactMeta").set(post.impactStrength(), (float)post.impactMode(), beatOrProg, post.impactInkProgress());
      comp.safeGetUniform("ImpactAccent").set(post.impactAccentR(), post.impactAccentG(), post.impactAccentB(), post.impactTear());

      pipe.drawFullscreen(comp, null, null, st.width, st.height);
      return true;
   }

   /** 2.39:1 纯黑电影宽银幕黑边（2 次零开销 glScissor + glClear）。 */
   public static void renderLetterboxBars(int width, int height, float amount) {
      int barH = computeLetterboxPixelHeight(width, height, amount);
      if (barH <= 0) {
         return;
      }
      boolean prevScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
      GL11.glEnable(GL11.GL_SCISSOR_TEST);
      EngineGlState.clearColor(0.0F, 0.0F, 0.0F, 1.0F);
      GL11.glScissor(0, 0, width, barH);
      GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
      GL11.glScissor(0, Math.max(0, height - barH), width, barH);
      GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
      if (!prevScissor) {
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
      }
   }

   public static int computeLetterboxPixelHeight(int width, int height, float amount) {
      float a = Mth.clamp(amount, 0.0F, 1.0F);
      if (a <= 0.002F || width <= 0 || height <= 0) {
         return 0;
      }
      float targetH = width / 2.39F;
      float fullBar = Math.max(height * 0.095F, (height - targetH) * 0.5F);
      return Math.min(height / 3, Math.round(fullBar * a));
   }
}
