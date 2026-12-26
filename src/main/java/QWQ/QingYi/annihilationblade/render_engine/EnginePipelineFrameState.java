package QWQ.QingYi.annihilationblade.render_engine;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 星穹主帧图管线单帧可复用状态承载器（自 {@link EnginePipeline} 拆出，零每帧 GC）。
 * <p>
 * 仅在单次 {@code render} 生命周期内串行传递各阶段输出纹理句柄与活跃标记，隔离各阶段 Runner 间的巨长参数表。
 */
@OnlyIn(Dist.CLIENT)
public final class EnginePipelineFrameState {
   public int width;
   public int height;
   public float dtSeconds;
   public int frameCounter;

   public int depthTex;
   public int blueNoiseTex;
   public int blackbodyTex;
   public int noise3dTex;
   public int diskNoiseTex;
   public int wingAtlasTex;

   public int currentSceneTex;
   public int currentEmitTex;
   public boolean hasSceneEmit;

   boolean worldCaptureReady;

   public boolean isWorldCaptureReady() {
      return this.worldCaptureReady;
   }

   boolean reliefRendered;
   float reliefUvMaxX = 1.0F;
   float reliefUvMaxY = 1.0F;
   int reliefMetaTex;
   int reliefColorTex;

   boolean drewSceneModulate;
   boolean hasBody;
   boolean hasEffectHdr;
   boolean hasBladeHdr;
   boolean hasAbsorption;
   boolean drewWarp;

   boolean heavyRendered;
   float heavyUvMaxX = 1.0F;
   float heavyUvMaxY = 1.0F;

   boolean temporalRan;
   int temporalZones;
   boolean rippleRan;

   float bloomStrength;
   int bloomTex;
   int bloomDown0Tex;
   int lowestBloomTex;
   int streakTex;
   float effectiveStreak;
   int godRayTex;
   int exposureTex;

   EnginePipeline.RenderContext renderCtx;

   boolean hasHdrGeo() {
      return this.hasEffectHdr || this.hasBladeHdr || this.hasAbsorption;
   }

   void resetForFrame(
      int width,
      int height,
      float dtSeconds,
      int frameCounter,
      int depthTex,
      int blueNoiseTex,
      int blackbodyTex,
      int noise3dTex,
      int diskNoiseTex,
      int wingAtlasTex
   ) {
      this.width = width;
      this.height = height;
      this.dtSeconds = dtSeconds;
      this.frameCounter = frameCounter;
      this.depthTex = depthTex;
      this.blueNoiseTex = blueNoiseTex;
      this.blackbodyTex = blackbodyTex;
      this.noise3dTex = noise3dTex;
      this.diskNoiseTex = diskNoiseTex;
      this.wingAtlasTex = wingAtlasTex;

      this.currentSceneTex = 0;
      this.currentEmitTex = 0;
      this.hasSceneEmit = false;

      this.worldCaptureReady = false;

      this.reliefRendered = false;
      this.reliefUvMaxX = 1.0F;
      this.reliefUvMaxY = 1.0F;
      this.reliefMetaTex = 0;
      this.reliefColorTex = 0;

      this.drewSceneModulate = false;
      this.hasBody = false;
      this.hasEffectHdr = false;
      this.hasBladeHdr = false;
      this.hasAbsorption = false;
      this.drewWarp = false;

      this.heavyRendered = false;
      this.heavyUvMaxX = 1.0F;
      this.heavyUvMaxY = 1.0F;

      this.temporalRan = false;
      this.temporalZones = 0;
      this.rippleRan = false;

      this.bloomStrength = 0.0F;
      this.bloomTex = 0;
      this.bloomDown0Tex = 0;
      this.lowestBloomTex = 0;
      this.streakTex = 0;
      this.effectiveStreak = 0.0F;
      this.godRayTex = 0;
      this.exposureTex = 0;
      this.renderCtx = null;
   }
}
