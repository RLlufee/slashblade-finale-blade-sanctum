package QWQ.QingYi.annihilationblade.stellaris.fx.cutscene;

import QWQ.QingYi.annihilationblade.render.client.pipeline.FxTarget;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.capture.StellarisCinemaTextures;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.target.StellarisSceneTarget;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import com.mojang.blaze3d.systems.RenderSystem;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * 星穹引擎 Step 9.6：四幕独立深空导演过场多 Pass 线性 HDR 渲染通道
 * （Chapman 大气 LUT → Act II S1 破云七星与假真空泡 → Act III S2 跨星系超光速跃迁
 * → Act IV 行星级浑天星穹大圣殿 → Act V 双镜卡冈图雅超级黑洞 + 2.39:1 纯黑 Letterbox）。
 * <p>
 * 严格遵循零活动 FBO 自采样铁律：
 * <ul>
 *   <li>任意单幕独播：直接全屏写入 {@code outScene}（{@code outColor + outEmit} 双附件）；</li>
 *   <li>任意相邻两幕交叠转场（{@code S1→S2}、{@code S2→Sanctum}、{@code Sanctum→S3}）：
 *       先将前一幕渲染至独立的 {@code scratchScene}，再作为只读纹理喂给后一幕渲染至 {@code outScene}，严禁读写同一 FBO；</li>
 *   <li>入太空（40~44t）与回实景（452~460t）交叉期：直接采样只读的实景 {@code prevSceneTex / prevEmitTex} 融合输出；</li>
 *   <li>2.39:1 纯黑 Letterbox：由 {@link #renderLetterboxBars} 在最终合成后用 2 次零开销 {@code glScissor + glClear} 裁出锐利纯黑边。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class CinematicSkyPass {
   public static final int SKY_LUT_WIDTH = 256;
   public static final int SKY_LUT_HEIGHT = 192;

   private static boolean lastRendered;
   private static int lastCloudSteps;
   private static int lastLutSteps;
   private static int lastBhSteps;
   private static String lastActiveShaderTag = "--";

   private CinematicSkyPass() {
   }

   public static void resetDiagnostics() {
      lastRendered = false;
      lastCloudSteps = 0;
      lastLutSteps = 0;
      lastBhSteps = 0;
      lastActiveShaderTag = "--";
   }

   public static boolean lastRendered() {
      return lastRendered;
   }

   public static int lastCloudSteps() {
      return lastCloudSteps;
   }

   public static int lastLutSteps() {
      return lastLutSteps;
   }

   public static int lastBhSteps() {
      return lastBhSteps;
   }

   public static String lastActiveShaderTag() {
      return lastActiveShaderTag;
   }

   /**
    * 统一执行 Step 9.6 四幕独立深空导演过场渲染，输出双附件（{@code outColor + outEmit}）至 {@code outScene}。
    *
    * @param scratchScene 幕间转场期使用的独立闲置场景缓冲（必须与 {@code outScene} 不同，确保零自采样）
    */
   public static boolean renderCutscene(
      StellarisPipeline pipeline,
      StellarisCutsceneController.FrameSnapshot snap,
      FxTarget skyLutTarget,
      StellarisSceneTarget outScene,
      @Nullable StellarisSceneTarget scratchScene,
      int prevSceneTex,
      int prevEmitTex,
      boolean hasPrevEmit,
      boolean crossfadeWorld,
      int blueNoiseTex,
      int blackbodyTex,
      int noise3dTex,
      int diskNoiseTex,
      int width,
      int height,
      int frameCounter,
      StellarisQuality.Spec spec
   ) {
      if (snap == null || !snap.active() || snap.opacity() <= 0.002F) {
         lastRendered = false;
         return false;
      }

      boolean needS1 = snap.s1Weight() > 0.002F;
      boolean needS2 = snap.s2Weight() > 0.002F;
      boolean needSanctum = snap.sanctumWeight() > 0.002F;
      boolean needS3 = snap.s3Weight() > 0.002F;
      boolean canPingPong = scratchScene != null && scratchScene != outScene;

      // 1. S1 → S2 径向拉伸溶解转场
      if (needS1 && needS2) {
         if (canPingPong && StellarisShaders.cutsceneS1Ready() && StellarisShaders.cutsceneS2Ready()) {
            lastBhSteps = 0;
            if (!renderS1Internal(pipeline, snap, skyLutTarget, scratchScene, prevSceneTex, prevEmitTex, hasPrevEmit, false,
               blueNoiseTex, blackbodyTex, noise3dTex, width, height, frameCounter, spec)) {
               return false;
            }
            lastActiveShaderTag = "S1>S2";
            return renderS2Internal(pipeline, snap, outScene, scratchScene.colorTexture(), scratchScene.emitTexture(), true,
               1.0F, snap.s1Weight(), blueNoiseTex, blackbodyTex, noise3dTex, width, height, frameCounter);
         }
         needS2 = false;
      }

      // 2. S2 → Act IV 浑天圣殿星闪溶解转场
      if (needS2 && needSanctum) {
         lastLutSteps = 0;
         lastCloudSteps = 0;
         lastBhSteps = 0;
         if (canPingPong && StellarisShaders.cutsceneS2Ready() && StellarisShaders.cutsceneSanctumReady()) {
            if (!renderS2Internal(pipeline, snap, scratchScene, 0, 0, false, 0.0F, 0.0F,
               blueNoiseTex, blackbodyTex, noise3dTex, width, height, frameCounter)) {
               return false;
            }
            lastActiveShaderTag = "S2>SN";
            return renderSanctumInternal(pipeline, snap, outScene, scratchScene.colorTexture(), scratchScene.emitTexture(), true,
               1.0F, snap.s2Weight(), blueNoiseTex, blackbodyTex, noise3dTex, width, height, frameCounter);
         }
         needS2 = false;
      }

      // 3. Act IV 浑天圣殿 → Act V 卡冈图雅黑洞同心引力溶解转场
      if (needSanctum && needS3) {
         lastLutSteps = 0;
         lastCloudSteps = 0;
         if (canPingPong && StellarisShaders.cutsceneSanctumReady() && StellarisShaders.cutsceneS3Ready()) {
            if (!renderSanctumInternal(pipeline, snap, scratchScene, 0, 0, false, 0.0F, 0.0F,
               blueNoiseTex, blackbodyTex, noise3dTex, width, height, frameCounter)) {
               return false;
            }
            lastActiveShaderTag = "SN>S3";
            return renderS3Internal(pipeline, snap, outScene, scratchScene.colorTexture(), scratchScene.emitTexture(), true,
               1.0F, snap.sanctumWeight(), blueNoiseTex, blackbodyTex, noise3dTex, diskNoiseTex, width, height, frameCounter, spec);
         }
         needSanctum = false;
      }

      // 4. 单幕直出派发
      if (needS1) {
         lastBhSteps = 0;
         lastActiveShaderTag = "S1";
         return renderS1Internal(
            pipeline, snap, skyLutTarget, outScene,
            prevSceneTex, prevEmitTex, hasPrevEmit, crossfadeWorld,
            blueNoiseTex, blackbodyTex, noise3dTex,
            width, height, frameCounter, spec
         );
      }
      if (needS2) {
         lastLutSteps = 0;
         lastCloudSteps = 0;
         lastBhSteps = 0;
         lastActiveShaderTag = "S2";
         return renderS2Internal(
            pipeline, snap, outScene,
            prevSceneTex, prevEmitTex, hasPrevEmit,
            0.0F, 0.0F,
            blueNoiseTex, blackbodyTex, noise3dTex,
            width, height, frameCounter
         );
      }
      if (needSanctum) {
         lastLutSteps = 0;
         lastCloudSteps = 0;
         lastBhSteps = 0;
         lastActiveShaderTag = "SANCTUM";
         return renderSanctumInternal(
            pipeline, snap, outScene,
            prevSceneTex, prevEmitTex, hasPrevEmit,
            0.0F, 0.0F,
            blueNoiseTex, blackbodyTex, noise3dTex,
            width, height, frameCounter
         );
      }
      if (needS3) {
         lastLutSteps = 0;
         lastCloudSteps = 0;
         lastActiveShaderTag = "S3";
         return renderS3Internal(
            pipeline, snap, outScene,
            prevSceneTex, prevEmitTex, hasPrevEmit,
            crossfadeWorld ? 2.0F : 0.0F, 0.0F,
            blueNoiseTex, blackbodyTex, noise3dTex, diskNoiseTex,
            width, height, frameCounter, spec
         );
      }

      lastRendered = false;
      return false;
   }

   private static boolean renderS1Internal(
      StellarisPipeline pipeline,
      StellarisCutsceneController.FrameSnapshot snap,
      FxTarget skyLutTarget,
      StellarisSceneTarget outScene,
      int prevSceneTex,
      int prevEmitTex,
      boolean hasPrevEmit,
      boolean crossfadeWorld,
      int blueNoiseTex,
      int blackbodyTex,
      int noise3dTex,
      int width,
      int height,
      int frameCounter,
      StellarisQuality.Spec spec
   ) {
      ShaderInstance lutShader = StellarisShaders.skyLut;
      ShaderInstance s1Shader = StellarisShaders.cinematicS1;
      if (lutShader == null || s1Shader == null) {
         lastRendered = false;
         return false;
      }

      int lutSteps = switch (spec.preset()) {
         case ULTIMATE -> 26;
         case CINEMATIC -> 22;
         default -> 16;
      };
      int cloudSteps = switch (spec.preset()) {
         case ULTIMATE -> 26;
         case CINEMATIC -> 20;
         default -> 14;
      };
      lastLutSteps = lutSteps;
      lastCloudSteps = cloudSteps;

      float planetR = StellarisCutsceneController.PLANET_RADIUS_KM;
      float atmoH = StellarisCutsceneController.ATMO_HEIGHT_KM;
      float bladePhase = StellarisPhaseState.bladePhase();

      float roX = snap.camLocalXKm();
      float roY = planetR + snap.camLocalYKm();
      float roZ = snap.camLocalZKm();
      float rCam = (float)Math.max(planetR + 0.15, Math.sqrt((double)roX * roX + (double)roY * roY + (double)roZ * roZ));
      float localUpX = roX / rCam;
      float localUpY = roY / rCam;
      float localUpZ = roZ / rCam;
      Vector3f sunWorld = snap.sunDirWorld();
      float sunLocalY = Math.max(-0.999F, Math.min(0.999F, localUpX * sunWorld.x + localUpY * sunWorld.y + localUpZ * sunWorld.z));
      float sunLocalH = (float)Math.sqrt(Math.max(0.0, 1.0 - (double)sunLocalY * sunLocalY));

      // Pass 1：256×192 RGBA16F Chapman 物理球面大气 Sky-View LUT
      skyLutTarget.ensure(SKY_LUT_WIDTH, SKY_LUT_HEIGHT);
      skyLutTarget.bindWrite();
      prepareFullscreenState();

      lutShader.safeGetUniform("OutSize").set((float)SKY_LUT_WIDTH, (float)SKY_LUT_HEIGHT);
      lutShader.safeGetUniform("SkyPlanetParams").set(snap.camRadialAltKm(), planetR, atmoH, (float)snap.envVariant().code);
      lutShader.safeGetUniform("SkySunDir").set(sunLocalH, sunLocalY, 0.0F, snap.sunIntensity());
      lutShader.safeGetUniform("SkyAtmosphereStyle").set(0.68F, (float)lutSteps, bladePhase, snap.timeSec());
      pipeline.drawFullscreen(lutShader, null, null, SKY_LUT_WIDTH, SKY_LUT_HEIGHT);

      // Pass 2：全分辨率 S1 破云七星与星球假真空相变泡（双输出 outColor + outEmit）
      outScene.ensure(width, height);
      outScene.bindWriteDual();
      prepareFullscreenState();

      int safeSceneTex = crossfadeWorld && prevSceneTex > 0 ? prevSceneTex : blueNoiseTex;
      int panoTex = StellarisCinemaTextures.INSTANCE.textureOrFallback(StellarisCinemaTextures.Asset.MILKY_WAY_PANO, blueNoiseTex);
      RenderSystem.setShaderTexture(0, skyLutTarget.texture());
      RenderSystem.setShaderTexture(1, blueNoiseTex);
      RenderSystem.setShaderTexture(2, blackbodyTex);
      RenderSystem.setShaderTexture(3, safeSceneTex);
      RenderSystem.setShaderTexture(4, panoTex);

      float aspect = (float)width / Math.max(1.0F, (float)height);
      s1Shader.safeGetUniform("OutSize").set((float)width, (float)height);
      s1Shader.safeGetUniform("FrameMeta").set(
         (float)(frameCounter & 4095),
         (float)cloudSteps,
         (crossfadeWorld && hasPrevEmit && prevEmitTex > 0) ? 1.0F : 0.0F,
         bladePhase
      );
      s1Shader.safeGetUniform("SkyPlanetParams").set(snap.camRadialAltKm(), planetR, atmoH, (float)snap.envVariant().code);
      s1Shader.safeGetUniform("SkySunDir").set(sunWorld.x, sunWorld.y, sunWorld.z, snap.sunIntensity());
      s1Shader.safeGetUniform("CamPosLocalKm").set(snap.camLocalXKm(), snap.camLocalYKm(), snap.camLocalZKm(), snap.warpPull());
      s1Shader.safeGetUniform("CamRight").set(snap.camRight().x, snap.camRight().y, snap.camRight().z, snap.tanHalfFov());
      s1Shader.safeGetUniform("CamUp").set(snap.camUp().x, snap.camUp().y, snap.camUp().z, aspect);
      s1Shader.safeGetUniform("CamForward").set(snap.camForward().x, snap.camForward().y, snap.camForward().z, snap.s1Progress());
      s1Shader.safeGetUniform("CinematicState").set(
         crossfadeWorld ? snap.opacity() : 1.0F,
         (float)snap.envVariant().code,
         snap.seed01(),
         snap.timeSec()
      );
      s1Shader.safeGetUniform("CinematicBlend").set(
         crossfadeWorld ? 1.0F : 0.0F,
         snap.cloudBreakBurst(),
         snap.pillarSurge(),
         snap.speedNorm()
      );

      float[] sites = snap.starSitesPacked();
      s1Shader.safeGetUniform("StarSiteA").set(sites[0], sites[1], sites[2], sites[3]);
      s1Shader.safeGetUniform("StarSiteB").set(sites[4], sites[5], sites[6], sites[7]);
      s1Shader.safeGetUniform("StarSiteC").set(sites[8], sites[9], sites[10], sites[11]);
      s1Shader.safeGetUniform("StarSiteD").set(sites[12], sites[13], 820.0F, 1.0F);

      final int bindPrevEmit = (crossfadeWorld && hasPrevEmit && prevEmitTex > 0) ? prevEmitTex : blueNoiseTex;
      pipeline.drawFullscreen(s1Shader, programId -> {
         StellarisPipeline.bindNoise3D(programId, noise3dTex);
         StellarisPipeline.bindOptional2D(programId, "PrevSceneEmit", StellarisGlGuard.RELIEF_COLOR_UNIT, bindPrevEmit);
      }, null, width, height);

      lastRendered = true;
      return true;
   }

   private static boolean renderS2Internal(
      StellarisPipeline pipeline,
      StellarisCutsceneController.FrameSnapshot snap,
      StellarisSceneTarget outScene,
      int srcTex,
      int srcEmitTex,
      boolean hasSrcEmit,
      float blendMode,
      float prevWeight,
      int blueNoiseTex,
      int blackbodyTex,
      int noise3dTex,
      int width,
      int height,
      int frameCounter
   ) {
      ShaderInstance s2Shader = StellarisShaders.cinematicS2;
      if (s2Shader == null) {
         lastRendered = false;
         return false;
      }

      outScene.ensure(width, height);
      outScene.bindWriteDual();
      prepareFullscreenState();

      int safeSrcTex = (blendMode > 0.5F && srcTex > 0) ? srcTex : blueNoiseTex;
      StellarisCinemaTextures ct = StellarisCinemaTextures.INSTANCE;
      RenderSystem.setShaderTexture(0, blueNoiseTex);
      RenderSystem.setShaderTexture(1, blackbodyTex);
      RenderSystem.setShaderTexture(2, ct.textureOrFallback(StellarisCinemaTextures.Asset.MILKY_WAY_PANO, blueNoiseTex));
      RenderSystem.setShaderTexture(3, safeSrcTex);
      RenderSystem.setShaderTexture(4, ct.textureOrFallback(StellarisCinemaTextures.Asset.NEBULA_CLIFFS, blueNoiseTex));
      RenderSystem.setShaderTexture(5, ct.textureOrFallback(StellarisCinemaTextures.Asset.NEBULA_PILLAR, blueNoiseTex));
      RenderSystem.setShaderTexture(6, ct.textureOrFallback(StellarisCinemaTextures.Asset.GALAXY_M51, blueNoiseTex));
      RenderSystem.setShaderTexture(7, ct.textureOrFallback(StellarisCinemaTextures.Asset.GALAXY_NGC300, blueNoiseTex));
      RenderSystem.setShaderTexture(8, ct.textureOrFallback(StellarisCinemaTextures.Asset.GALAXY_BARRED, blueNoiseTex));

      float aspect = (float)width / Math.max(1.0F, (float)height);
      s2Shader.safeGetUniform("OutSize").set((float)width, (float)height);
      s2Shader.safeGetUniform("FrameMeta").set(
         (float)(frameCounter & 4095),
         0.0F,
         (blendMode > 0.5F && hasSrcEmit && srcEmitTex > 0) ? 1.0F : 0.0F,
         0.0F
      );
      s2Shader.safeGetUniform("CamRight").set(snap.s2CamRight().x, snap.s2CamRight().y, snap.s2CamRight().z, snap.s2TanHalfFov());
      s2Shader.safeGetUniform("CamUp").set(snap.s2CamUp().x, snap.s2CamUp().y, snap.s2CamUp().z, aspect);
      s2Shader.safeGetUniform("CamForward").set(snap.s2CamForward().x, snap.s2CamForward().y, snap.s2CamForward().z, snap.totalProgress());
      s2Shader.safeGetUniform("CinematicState").set(snap.opacity(), (float)snap.envVariant().code, snap.seed01(), snap.timeSec());
      s2Shader.safeGetUniform("CinematicBlend").set(blendMode, prevWeight, StellarisPhaseState.bladePhase(), snap.handoffFlash());
      s2Shader.safeGetUniform("WarpParams").set(snap.s2FocusBoost(), snap.warpBeta(), snap.warpTravelPhase(), snap.capturePull());

      final int bindSrcEmit = (blendMode > 0.5F && hasSrcEmit && srcEmitTex > 0) ? srcEmitTex : blueNoiseTex;
      pipeline.drawFullscreen(s2Shader, programId -> {
         StellarisPipeline.bindNoise3D(programId, noise3dTex);
         StellarisPipeline.bindOptional2D(programId, "PrevSceneEmit", StellarisGlGuard.RELIEF_COLOR_UNIT, bindSrcEmit);
      }, null, width, height);

      lastRendered = true;
      return true;
   }

   private static boolean renderSanctumInternal(
      StellarisPipeline pipeline,
      StellarisCutsceneController.FrameSnapshot snap,
      StellarisSceneTarget outScene,
      int srcTex,
      int srcEmitTex,
      boolean hasSrcEmit,
      float blendMode,
      float prevWeight,
      int blueNoiseTex,
      int blackbodyTex,
      int noise3dTex,
      int width,
      int height,
      int frameCounter
   ) {
      ShaderInstance sanShader = StellarisShaders.cinematicSanctum;
      if (sanShader == null) {
         lastRendered = false;
         return false;
      }

      outScene.ensure(width, height);
      outScene.bindWriteDual();
      prepareFullscreenState();

      int safeSrcTex = (blendMode > 0.5F && srcTex > 0) ? srcTex : blueNoiseTex;
      StellarisCinemaTextures ct = StellarisCinemaTextures.INSTANCE;
      RenderSystem.setShaderTexture(0, blueNoiseTex);
      RenderSystem.setShaderTexture(1, blackbodyTex);
      RenderSystem.setShaderTexture(2, ct.textureOrFallback(StellarisCinemaTextures.Asset.MILKY_WAY_PANO, blueNoiseTex));
      RenderSystem.setShaderTexture(3, safeSrcTex);
      RenderSystem.setShaderTexture(4, ct.textureOrFallback(StellarisCinemaTextures.Asset.NEBULA_CLIFFS, blueNoiseTex));

      float aspect = (float)width / Math.max(1.0F, (float)height);
      sanShader.safeGetUniform("OutSize").set((float)width, (float)height);
      sanShader.safeGetUniform("FrameMeta").set(
         (float)(frameCounter & 4095),
         snap.vacuumWarningAlpha(),
         (blendMode > 0.5F && hasSrcEmit && srcEmitTex > 0) ? 1.0F : 0.0F,
         snap.wallBreachPulse()
      );
      sanShader.safeGetUniform("CamRight").set(snap.sanctumCamRight().x, snap.sanctumCamRight().y, snap.sanctumCamRight().z, snap.sanctumTanHalfFov());
      sanShader.safeGetUniform("CamUp").set(snap.sanctumCamUp().x, snap.sanctumCamUp().y, snap.sanctumCamUp().z, aspect);
      sanShader.safeGetUniform("CamForward").set(snap.sanctumCamForward().x, snap.sanctumCamForward().y, snap.sanctumCamForward().z, snap.totalProgress());
      sanShader.safeGetUniform("CinematicState").set(snap.opacity(), (float)snap.envVariant().code, snap.seed01(), snap.timeSec());
      sanShader.safeGetUniform("CinematicBlend").set(blendMode, prevWeight, StellarisPhaseState.bladePhase(), snap.handoffFlash());
      // Step 9.6d 统一物理契约：SanctumPose.w = vacuumBubbleRadius, SanctumAxis.w = bigCrunchImplosion,
      // SanctumMeta = (nucleationProg, bubbleExpandProg, breachPulse, newLawMix),
      // SanctumAngles = (bigCrunchProg, universePhase, highDimPhase, decayShotFloat)
      sanShader.safeGetUniform("SanctumPose").set(
         snap.sanctumCamRel().x,
         snap.sanctumCamRel().y,
         snap.sanctumCamRel().z,
         snap.vacuumBubbleRadius()
      );
      sanShader.safeGetUniform("SanctumAxis").set(snap.sanctumAxis().x, snap.sanctumAxis().y, snap.sanctumAxis().z, snap.sanctumImplosion());
      sanShader.safeGetUniform("SanctumMeta").set(
         snap.nucleationProg(),
         snap.bubbleExpandProg(),
         snap.breachPulse(),
         snap.newLawMix()
      );
      sanShader.safeGetUniform("SanctumAngles").set(
         snap.bigCrunchProg(),
         snap.universePhase(),
         snap.highDimPhase(),
         snap.decayShotFloat()
      );
      float[] ang = snap.ringSiteAngles();
      sanShader.safeGetUniform("RingSitesA").set(ang[0], ang[1], ang[2], ang[3]);
      sanShader.safeGetUniform("RingSitesB").set(ang[4], ang[5], ang[6], snap.sanctumAnchorSpin());

      final int bindSrcEmit = (blendMode > 0.5F && hasSrcEmit && srcEmitTex > 0) ? srcEmitTex : blueNoiseTex;
      pipeline.drawFullscreen(sanShader, programId -> {
         StellarisPipeline.bindNoise3D(programId, noise3dTex);
         StellarisPipeline.bindOptional2D(programId, "PrevSceneEmit", StellarisGlGuard.RELIEF_COLOR_UNIT, bindSrcEmit);
      }, null, width, height);

      lastRendered = true;
      return true;
   }

   private static boolean renderS3Internal(
      StellarisPipeline pipeline,
      StellarisCutsceneController.FrameSnapshot snap,
      StellarisSceneTarget outScene,
      int srcTex,
      int srcEmitTex,
      boolean hasSrcEmit,
      float blendMode,
      float prevWeight,
      int blueNoiseTex,
      int blackbodyTex,
      int noise3dTex,
      int diskNoiseTex,
      int width,
      int height,
      int frameCounter,
      StellarisQuality.Spec spec
   ) {
      ShaderInstance s3Shader = StellarisShaders.cinematicS3;
      if (s3Shader == null) {
         lastRendered = false;
         return false;
      }

      int bhSteps = switch (spec.preset()) {
         case ULTIMATE -> 112;
         case CINEMATIC -> 96;
         default -> 80;
      };
      int diskSub = switch (spec.preset()) {
         case ULTIMATE -> 20;
         case CINEMATIC -> 16;
         default -> 12;
      };
      lastBhSteps = bhSteps;

      outScene.ensure(width, height);
      outScene.bindWriteDual();
      prepareFullscreenState();

      int safeSrcTex = (blendMode > 0.5F && srcTex > 0) ? srcTex : blueNoiseTex;
      StellarisCinemaTextures ct = StellarisCinemaTextures.INSTANCE;
      int safeDiskTex = ct.textureOrFallback(
         StellarisCinemaTextures.Asset.DISK_MHD_DETAIL,
         diskNoiseTex > 0 ? diskNoiseTex : blueNoiseTex
      );
      RenderSystem.setShaderTexture(0, blueNoiseTex);
      RenderSystem.setShaderTexture(1, blackbodyTex);
      RenderSystem.setShaderTexture(2, safeDiskTex);
      RenderSystem.setShaderTexture(3, safeSrcTex);
      RenderSystem.setShaderTexture(4, ct.textureOrFallback(StellarisCinemaTextures.Asset.MILKY_WAY_PANO, blueNoiseTex));
      RenderSystem.setShaderTexture(5, ct.textureOrFallback(StellarisCinemaTextures.Asset.NEBULA_HORSEHEAD, blueNoiseTex));

      float aspect = (float)width / Math.max(1.0F, (float)height);
      s3Shader.safeGetUniform("OutSize").set((float)width, (float)height);
      s3Shader.safeGetUniform("FrameMeta").set(
         (float)(frameCounter & 4095),
         (float)bhSteps,
         (blendMode > 0.5F && hasSrcEmit && srcEmitTex > 0) ? 1.0F : 0.0F,
         (float)diskSub
      );
      s3Shader.safeGetUniform("CamRight").set(snap.s3CamRight().x, snap.s3CamRight().y, snap.s3CamRight().z, snap.s3TanHalfFov());
      s3Shader.safeGetUniform("CamUp").set(snap.s3CamUp().x, snap.s3CamUp().y, snap.s3CamUp().z, aspect);
      s3Shader.safeGetUniform("CamForward").set(snap.s3CamForward().x, snap.s3CamForward().y, snap.s3CamForward().z, snap.totalProgress());
      s3Shader.safeGetUniform("CinematicState").set(snap.opacity(), (float)snap.envVariant().code, snap.seed01(), snap.timeSec());
      s3Shader.safeGetUniform("CinematicBlend").set(blendMode, prevWeight, StellarisPhaseState.bladePhase(), snap.handoffFlash());
      s3Shader.safeGetUniform("BhPose").set(snap.bhCamRel().x, snap.bhCamRel().y, snap.bhCamRel().z, snap.bhBirthProg());
      s3Shader.safeGetUniform("BhAxis").set(snap.bhAxis().x, snap.bhAxis().y, snap.bhAxis().z, snap.ringTiltRad());
      s3Shader.safeGetUniform("BhDiveMeta").set(snap.bhAwaken(), snap.bhDive(), snap.ringUnlock(), snap.jetSurge());

      float[] ang = snap.ringSiteAngles();
      s3Shader.safeGetUniform("RingSitesA").set(ang[0], ang[1], ang[2], ang[3]);
      s3Shader.safeGetUniform("RingSitesB").set(ang[4], ang[5], ang[6], snap.camDiveBeta());

      final int bindSrcEmit = (blendMode > 0.5F && hasSrcEmit && srcEmitTex > 0) ? srcEmitTex : blueNoiseTex;
      pipeline.drawFullscreen(s3Shader, programId -> {
         StellarisPipeline.bindNoise3D(programId, noise3dTex);
         StellarisPipeline.bindOptional2D(programId, "PrevSceneEmit", StellarisGlGuard.RELIEF_COLOR_UNIT, bindSrcEmit);
      }, null, width, height);

      lastRendered = true;
      return true;
   }

   private static void prepareFullscreenState() {
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.disableBlend();
   }

   /**
    * 在主画面最终合成完毕后，用 2 次零开销 {@code glScissor + glClear} 裁出绝对纯黑锐利的 2.39:1 宽银幕电影黑边。
    * 严格在调用完毕后关闭 {@code GL_SCISSOR_TEST} 并由外层 {@link StellarisGlGuard} 对称兜底。
    */
   public static void renderLetterboxBars(int width, int height, float letterboxAmount) {
      int barPx = StellarisCutsceneController.computeLetterboxPixelHeight(width, height, letterboxAmount);
      if (barPx <= 0) {
         return;
      }
      GL11.glEnable(GL11.GL_SCISSOR_TEST);
      GL11.glClearColor(0.0F, 0.0F, 0.0F, 1.0F);
      GL11.glScissor(0, 0, width, barPx);
      GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
      GL11.glScissor(0, Math.max(0, height - barPx), width, barPx);
      GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
      GL11.glDisable(GL11.GL_SCISSOR_TEST);
   }
}
