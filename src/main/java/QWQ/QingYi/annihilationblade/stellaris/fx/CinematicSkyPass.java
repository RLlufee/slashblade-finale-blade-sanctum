package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.pipeline.FxTarget;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisSceneTarget;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import com.mojang.blaze3d.systems.RenderSystem;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * 星穹引擎 Step 8.2：全三幕一镜到底导演过场多 Pass 线性 HDR 渲染通道
 * （Chapman 物理大气 LUT → S1 破云七星星球 → S2 超光速光行差跃迁 → S3 银河黑洞喷流俯冲 + 2.39:1 纯黑边）。
 * <p>
 * 严格遵循零活动 FBO 自采样铁律：
 * <ul>
 *   <li><b>纯 S1 阶段</b>：{@code st_sky_lut → st_cinematic_s1 → outScene}；</li>
 *   <li><b>S1 → S2 物理径向拉伸溶解期</b>：{@code st_sky_lut → st_cinematic_s1 → scratchScene → st_cinematic_s2s3 → outScene}；</li>
 *   <li><b>纯 S2 / S3 阶段</b>：自动跳过大气与云海 Pass，单 Pass 直出 {@code st_cinematic_s2s3 → outScene}（复用 {@code DiskNoiseTex}），
 *       并在回场交叉期融合实景 {@code prevSceneTex / prevEmitTex}；</li>
 *   <li><b>2.39:1 纯黑 Letterbox</b>：在 {@code st_composite} 收尾主目标后以 2 次零开销 {@code glScissor + glClear} 绘制，杜绝 Bloom/缩放模糊污染。</li>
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

   private CinematicSkyPass() {
   }

   public static void resetDiagnostics() {
      lastRendered = false;
      lastCloudSteps = 0;
      lastLutSteps = 0;
      lastBhSteps = 0;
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

   /**
    * 统一执行 Step 8.2 全三幕导演过场渲染，输出双附件（{@code outColor + outEmit}）至 {@code outScene}。
    *
    * @param scratchScene S1→S2 一镜到底拉伸溶解期使用的闲置场景缓冲（不可与 {@code outScene} 相同，确保零自采样）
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
      if (snap == null || !snap.active()) {
         lastRendered = false;
         return false;
      }

      boolean needS1 = snap.s1Weight() > 0.002F;
      boolean needS23 = snap.s2s3Weight() > 0.002F;

      if (needS1 && !needS23) {
         lastBhSteps = 0;
         return renderS1Internal(
            pipeline, snap, skyLutTarget, outScene,
            prevSceneTex, prevEmitTex, hasPrevEmit, crossfadeWorld,
            blueNoiseTex, blackbodyTex, noise3dTex,
            width, height, frameCounter, spec
         );
      }

      if (needS1 && needS23) {
         // S1 → S2 一镜到底拉伸溶解期：先将 S1 写入独立 scratchScene，再喂给 st_cinematic_s2s3 执行物理拉伸融合
         if (scratchScene == null || scratchScene == outScene || !StellarisShaders.cutsceneFullReady()) {
            lastBhSteps = 0;
            return renderS1Internal(
               pipeline, snap, skyLutTarget, outScene,
               prevSceneTex, prevEmitTex, hasPrevEmit, crossfadeWorld,
               blueNoiseTex, blackbodyTex, noise3dTex,
               width, height, frameCounter, spec
            );
         }
         boolean s1Ok = renderS1Internal(
            pipeline, snap, skyLutTarget, scratchScene,
            prevSceneTex, prevEmitTex, hasPrevEmit, false,
            blueNoiseTex, blackbodyTex, noise3dTex,
            width, height, frameCounter, spec
         );
         if (!s1Ok) {
            return false;
         }
         return renderS2S3Internal(
            pipeline, snap, outScene,
            scratchScene.colorTexture(), scratchScene.emitTexture(), true, 1.0F,
            blueNoiseTex, blackbodyTex, noise3dTex, diskNoiseTex,
            width, height, frameCounter, spec
         );
      }

      // 纯 S2 / S3 阶段：跳过大气与云海 Pass，直接单 Pass 运行 st_cinematic_s2s3
      lastLutSteps = 0;
      lastCloudSteps = 0;
      return renderS2S3Internal(
         pipeline, snap, outScene,
         prevSceneTex, prevEmitTex, hasPrevEmit, crossfadeWorld ? 2.0F : 0.0F,
         blueNoiseTex, blackbodyTex, noise3dTex, diskNoiseTex,
         width, height, frameCounter, spec
      );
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
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.disableBlend();

      lutShader.safeGetUniform("OutSize").set((float)SKY_LUT_WIDTH, (float)SKY_LUT_HEIGHT);
      lutShader.safeGetUniform("SkyPlanetParams").set(
         snap.camRadialAltKm(), planetR, atmoH, (float)snap.envVariant().code
      );
      lutShader.safeGetUniform("SkySunDir").set(sunLocalH, sunLocalY, 0.0F, snap.sunIntensity());
      lutShader.safeGetUniform("SkyAtmosphereStyle").set(0.68F, (float)lutSteps, bladePhase, snap.timeSec());
      pipeline.drawFullscreen(lutShader, null, null, SKY_LUT_WIDTH, SKY_LUT_HEIGHT);

      // Pass 2：全分辨率 S1 破云俯瞰七星星球（双输出 outColor + outEmit）
      outScene.ensure(width, height);
      outScene.bindWriteDual();
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.disableBlend();

      int safeSceneTex = crossfadeWorld && prevSceneTex > 0 ? prevSceneTex : blueNoiseTex;
      RenderSystem.setShaderTexture(0, skyLutTarget.texture());
      RenderSystem.setShaderTexture(1, blueNoiseTex);
      RenderSystem.setShaderTexture(2, blackbodyTex);
      RenderSystem.setShaderTexture(3, safeSceneTex);

      float aspect = (float)width / Math.max(1.0F, (float)height);
      s1Shader.safeGetUniform("OutSize").set((float)width, (float)height);
      s1Shader.safeGetUniform("FrameMeta").set(
         (float)(frameCounter & 4095),
         (float)cloudSteps,
         (crossfadeWorld && hasPrevEmit && prevEmitTex > 0) ? 1.0F : 0.0F,
         bladePhase
      );
      s1Shader.safeGetUniform("SkyPlanetParams").set(
         snap.camRadialAltKm(), planetR, atmoH, (float)snap.envVariant().code
      );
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

   private static boolean renderS2S3Internal(
      StellarisPipeline pipeline,
      StellarisCutsceneController.FrameSnapshot snap,
      StellarisSceneTarget outScene,
      int srcTex,
      int srcEmitTex,
      boolean hasSrcEmit,
      float blendMode,
      int blueNoiseTex,
      int blackbodyTex,
      int noise3dTex,
      int diskNoiseTex,
      int width,
      int height,
      int frameCounter,
      StellarisQuality.Spec spec
   ) {
      ShaderInstance s23Shader = StellarisShaders.cinematicS2S3;
      if (s23Shader == null) {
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
      lastBhSteps = snap.s3Weight() > 0.002F ? bhSteps : 0;

      outScene.ensure(width, height);
      outScene.bindWriteDual();
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.disableBlend();

      int safeSrcTex = (blendMode > 0.5F && srcTex > 0) ? srcTex : blueNoiseTex;
      int safeDiskTex = diskNoiseTex > 0 ? diskNoiseTex : blueNoiseTex;
      RenderSystem.setShaderTexture(0, blueNoiseTex);
      RenderSystem.setShaderTexture(1, blackbodyTex);
      RenderSystem.setShaderTexture(2, safeDiskTex);
      RenderSystem.setShaderTexture(3, safeSrcTex);

      float aspect = (float)width / Math.max(1.0F, (float)height);
      float bladePhase = StellarisPhaseState.bladePhase();
      s23Shader.safeGetUniform("OutSize").set((float)width, (float)height);
      s23Shader.safeGetUniform("FrameMeta").set(
         (float)(frameCounter & 4095),
         (float)bhSteps,
         (blendMode > 0.5F && hasSrcEmit && srcEmitTex > 0) ? 1.0F : 0.0F,
         (float)diskSub
      );
      s23Shader.safeGetUniform("CamRight").set(snap.s23CamRight().x, snap.s23CamRight().y, snap.s23CamRight().z, snap.s23TanHalfFov());
      s23Shader.safeGetUniform("CamUp").set(snap.s23CamUp().x, snap.s23CamUp().y, snap.s23CamUp().z, aspect);
      s23Shader.safeGetUniform("CamForward").set(snap.s23CamForward().x, snap.s23CamForward().y, snap.s23CamForward().z, snap.totalProgress());
      s23Shader.safeGetUniform("CinematicState").set(
         snap.opacity(),
         (float)snap.envVariant().code,
         snap.seed01(),
         snap.timeSec()
      );
      s23Shader.safeGetUniform("CinematicBlend").set(
         blendMode,
         snap.s1Weight(),
         bladePhase,
         snap.handoffFlash()
      );
      s23Shader.safeGetUniform("WarpParams").set(
         snap.s2Weight(),
         snap.warpBeta(),
         snap.warpTravelPhase(),
         snap.capturePull()
      );
      s23Shader.safeGetUniform("BhPose").set(
         snap.bhCamRel().x,
         snap.bhCamRel().y,
         snap.bhCamRel().z,
         snap.s3Weight()
      );
      s23Shader.safeGetUniform("BhAxis").set(
         snap.bhAxis().x,
         snap.bhAxis().y,
         snap.bhAxis().z,
         snap.ringTiltRad()
      );
      s23Shader.safeGetUniform("BhDiveMeta").set(
         snap.bhAwaken(),
         snap.bhDive(),
         snap.ringUnlock(),
         snap.jetSurge()
      );

      float[] ang = snap.ringSiteAngles();
      s23Shader.safeGetUniform("RingSitesA").set(ang[0], ang[1], ang[2], ang[3]);
      s23Shader.safeGetUniform("RingSitesB").set(ang[4], ang[5], ang[6], snap.camDiveBeta());

      final int bindSrcEmit = (blendMode > 0.5F && hasSrcEmit && srcEmitTex > 0) ? srcEmitTex : blueNoiseTex;
      pipeline.drawFullscreen(s23Shader, programId -> {
         StellarisPipeline.bindNoise3D(programId, noise3dTex);
         StellarisPipeline.bindOptional2D(programId, "PrevSceneEmit", StellarisGlGuard.RELIEF_COLOR_UNIT, bindSrcEmit);
      }, null, width, height);

      lastRendered = true;
      return true;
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
      // 底部电影黑边
      GL11.glScissor(0, 0, width, barPx);
      GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
      // 顶部电影黑边
      GL11.glScissor(0, Math.max(0, height - barPx), width, barPx);
      GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
      GL11.glDisable(GL11.GL_SCISSOR_TEST);
   }
}
