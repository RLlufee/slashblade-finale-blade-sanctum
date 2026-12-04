package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.pipeline.FxTarget;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisSceneTarget;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * 星穹引擎 Step 8.1：导演过场双 Pass 线性 HDR 渲染通道（Chapman 物理大气 LUT → S1 破云七星星球 + 2.39:1 电影黑边）。
 * <p>
 * <ul>
 *   <li><b>Pass 1 ({@code st_sky_lut})</b>：惰性分配 256×192 {@code RGBA16F} LUT 目标（约 384 KiB），实时积分当前轨道海拔下的
 *       Rayleigh + Cornette-Shanks Mie + 臭氧层 Chapman 球面行星大气；</li>
 *   <li><b>Pass 2 ({@code st_cinematic_s1})</b>：顶点级 7-tap 零 CS 物理自动曝光 + 浦肯野夜视蓝移 + 3 八度 Beer-Powder 破云云海
 *       + 近地轨道七星星球与 7+1 道冲天星柱，以双输出（{@code outColor + outEmit}）写入线性场景乒乓缓冲，无缝共享星穹 6 级 Bloom、变形星芒与 AgX；</li>
 *   <li><b>Letterbox 2.39:1 纯黑边</b>：在 {@code st_composite} 收尾主目标后用 2 次零开销 {@code glScissor + glClear} 绘制像素级锋利纯黑边，
 *       彻底杜绝 Bloom/色差/缩放模糊污染黑边，且自动兼容 F1 无字壁纸截图与 21:9 超宽屏。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class CinematicSkyPass {
   public static final int SKY_LUT_WIDTH = 256;
   public static final int SKY_LUT_HEIGHT = 192;

   private static boolean lastRendered;
   private static int lastCloudSteps;
   private static int lastLutSteps;

   private CinematicSkyPass() {
   }

   public static void resetDiagnostics() {
      lastRendered = false;
      lastCloudSteps = 0;
      lastLutSteps = 0;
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

   /**
    * 执行 Step 8.1 双 Pass 线性 HDR 导演过场渲染，向 {@code outScene} 写入双附件（{@code outColor + outEmit}）。
    *
    * @param crossfadeWorld {@code true} 表示淡入/淡出交叉期混合 {@code prevSceneTex}；{@code false} 表示满屏全覆盖零世界开销直出
    */
   public static boolean renderS1(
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
      if (snap == null || !snap.active() || lutShader == null || s1Shader == null) {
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

      // 计算虚拟相机所在球面位置的局部天顶与太阳局部天顶余弦，确保 Chapman LUT 在任意斜角高轨道均精确球面对齐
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

      // ─────────── Pass 1：256×192 RGBA16F Chapman 物理球面大气 Sky-View LUT ───────────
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

      // ─────────── Pass 2：全分辨率 S1 破云俯瞰七星星球（双输出 outColor + outEmit，零自采样） ───────────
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
      s1Shader.safeGetUniform("CamPosLocalKm").set(snap.camLocalXKm(), snap.camLocalYKm(), snap.camLocalZKm(), 0.0F);
      s1Shader.safeGetUniform("CamRight").set(snap.camRight().x, snap.camRight().y, snap.camRight().z, snap.tanHalfFov());
      s1Shader.safeGetUniform("CamUp").set(snap.camUp().x, snap.camUp().y, snap.camUp().z, aspect);
      s1Shader.safeGetUniform("CamForward").set(snap.camForward().x, snap.camForward().y, snap.camForward().z, snap.s1Progress());
      s1Shader.safeGetUniform("CinematicState").set(
         snap.opacity(), (float)snap.envVariant().code, snap.seed01(), snap.timeSec()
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
