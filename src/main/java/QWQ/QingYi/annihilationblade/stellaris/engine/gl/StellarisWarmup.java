package QWQ.QingYi.annihilationblade.stellaris.engine.gl;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.capture.StellarisProceduralAssets;
import QWQ.QingYi.annihilationblade.stellaris.engine.target.StellarisMrtTarget;
/**
 * 星穹着色器 1×1 离屏分帧预热器（Step 1.6：全对称 {@link StellarisGlGuard} 隔离，安全预热含 {@code st_rune_cache} / {@code st_relief} 在内的全部着色器）。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisWarmup {
   private static final int SHADERS_PER_FRAME = 2;

   private final StellarisMrtTarget warmupTarget = new StellarisMrtTarget();
   private List<ShaderInstance> queue = Collections.emptyList();
   private int nextIndex;
   private boolean completed;

   public void reset() {
      this.queue = Collections.emptyList();
      this.nextIndex = 0;
      this.completed = false;
   }

   public boolean isCompleted() {
      return this.completed;
   }

   public int warmedCount() {
      return this.nextIndex;
   }

   public int totalCount() {
      return this.queue.size();
   }

   /** 每渲染帧最多推进 2 个着色器的 1×1 预热，全部完成后自动释放 1×1 临时目标。 */
   public void step(StellarisPipeline pipeline) {
      if (this.completed || !StellarisShaders.coreReady()) {
         return;
      }
      if (this.queue.isEmpty()) {
         this.queue = StellarisShaders.warmupCandidates();
         this.nextIndex = 0;
         if (this.queue.isEmpty()) {
            this.completed = true;
            return;
         }
      }

      StellarisProceduralAssets.INSTANCE.ensureUploaded();

      StellarisGlGuard guard = StellarisGlGuard.capture();
      try {
         FxPipeline.syncBlendCache();
         this.warmupTarget.ensure(1, 1);
         this.warmupTarget.bindWrite();
         RenderSystem.disableBlend();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();

         int dummyTex = StellarisProceduralAssets.INSTANCE.ready()
            ? StellarisProceduralAssets.INSTANCE.blueNoiseTexture()
            : Minecraft.getInstance().getMainRenderTarget().getColorTextureId();
         for (int i = 0; i < 12; i++) {
            RenderSystem.setShaderTexture(i, dummyTex);
         }

         int budget = SHADERS_PER_FRAME;
         while (this.nextIndex < this.queue.size() && budget-- > 0) {
            ShaderInstance shader = this.queue.get(this.nextIndex++);
            if (shader != null) {
               if (shader == StellarisShaders.relief) {
                  shader.safeGetUniform("ReliefConfig").set(0.0F, 1024.0F, 36.0F, 0.0F);
               } else if (shader == StellarisShaders.blackHole) {
                  shader.safeGetUniform("BhParams").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.heatDeathBubble) {
                  shader.safeGetUniform("BubbleMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.celestialDome) {
                  shader.safeGetUniform("DomeMeta").set(0.0F, 8.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.gammaTelemetry) {
                  shader.safeGetUniform("TeleMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.stringCut) {
                  shader.safeGetUniform("StringMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.curvatureDomain) {
                  shader.safeGetUniform("DomainMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.temporalGhost) {
                  shader.safeGetUniform("TemporalMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.curvatureWormhole) {
                  shader.safeGetUniform("WormholeMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.verletStep) {
                  shader.safeGetUniform("VerletMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.verletApply) {
                  shader.safeGetUniform("RippleMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.cloudsHoleTrace) {
                  shader.safeGetUniform("CloudMeta").set(8.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.cloudsHoleComposite) {
                  shader.safeGetUniform("CloudTraceSize").set(1.0F, 1.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.vacuumDomain) {
                  shader.safeGetUniform("VacMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.vacuumAurora) {
                  shader.safeGetUniform("AuroraParams").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.skyLut) {
                  shader.safeGetUniform("SkyPlanetParams").set(2.5F, 6360.0F, 100.0F, 0.0F);
                  shader.safeGetUniform("SkyAtmosphereStyle").set(0.65F, 16.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.cinematicS1) {
                  shader.safeGetUniform("CinematicState").set(0.0F, 0.0F, 0.37F, 0.0F);
                  shader.safeGetUniform("SkyPlanetParams").set(2.5F, 6360.0F, 100.0F, 0.0F);
               } else if (shader == StellarisShaders.cinematicS2) {
                  shader.safeGetUniform("CinematicState").set(0.0F, 0.0F, 0.37F, 0.0F);
                  shader.safeGetUniform("WarpParams").set(1.0F, 0.5F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.cinematicSanctum) {
                  shader.safeGetUniform("CinematicState").set(0.0F, 0.0F, 0.37F, 0.0F);
                  shader.safeGetUniform("SanctumPose").set(0.0F, 2.2F, 10.6F, 1.0F);
                  shader.safeGetUniform("SanctumMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.cinematicS3) {
                  shader.safeGetUniform("CinematicState").set(0.0F, 0.0F, 0.37F, 0.0F);
                  shader.safeGetUniform("BhPose").set(0.0F, 2.0F, 12.0F, 1.0F);
               } else if (shader == StellarisShaders.cinematicGodRays) {
                  shader.safeGetUniform("OutSize").set(1.0F, 1.0F);
                  shader.safeGetUniform("FrameMeta").set(0.0F, 24.0F, 0.38F, 0.0F);
                  shader.safeGetUniform("RayLight0").set(0.5F, 0.5F, 0.0F, 0.96F);
                  shader.safeGetUniform("RayLight1").set(0.5F, 0.5F, 0.0F, 0.94F);
               } else if (shader == StellarisShaders.cinematicComposite) {
                  shader.safeGetUniform("OutSize").set(1.0F, 1.0F);
                  shader.safeGetUniform("FrameMeta").set(0.0F, 0.0F, 0.014F, 1.0F);
                  shader.safeGetUniform("OpticsWeights").set(0.0F, 0.0F, 0.0F, 0.0F);
                  shader.safeGetUniform("PostParams").set(0.0F, 0.0F, 0.0F, 0.10F);
                  shader.safeGetUniform("ImpactMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.liquidGlassBlur) {
                  shader.safeGetUniform("BlurDir").set(0.002F, 0.0F, 0.0F, 1.0F);
                  shader.safeGetUniform("UvBounds").set(0.01F, 0.01F, 0.99F, 0.99F);
               } else if (shader == StellarisShaders.tooltipBlackHole) {
                  shader.safeGetUniform("OutSize").set(1.0F, 1.0F);
                  shader.safeGetUniform("PodParams").set(0.0F, 0.0F, 0.0F, 24.0F);
                  shader.safeGetUniform("PodTilt").set(0.0F, 0.0F, 0.0F, 1.0F);
                  shader.safeGetUniform("PodFx").set(0.0F, 0.0F, 0.0F, 0.0F);
                  shader.safeGetUniform("PodFx2").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.tooltipArmillary) {
                  shader.safeGetUniform("OutSize").set(1.0F, 1.0F);
                  shader.safeGetUniform("PanelGeom").set(0.5F, 0.5F, 0.25F, 0.25F);
                  shader.safeGetUniform("PodGeom").set(0.0F, 0.0F, 0.0F, 0.0F);
                  shader.safeGetUniform("ArmMeta").set(0.0F, 1.0F, 0.0F, 0.56F);
                  shader.safeGetUniform("LawMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
                  shader.safeGetUniform("LawOrigin").set(0.5F, 0.5F, 0.7071F, 0.7071F);
                  shader.safeGetUniform("ArmExtra").set(0.0F, 0.0F, 0.0F, 0.0F);
               } else if (shader == StellarisShaders.tooltipTheater) {
                  shader.safeGetUniform("OutSize").set(1.0F, 1.0F);
                  shader.safeGetUniform("TheaterMeta").set(0.0F, 1.0F, 0.0F, 0.0F);
                  shader.safeGetUniform("FocusGeom").set(0.5F, 0.5F, 0.25F, 0.25F);
                  shader.safeGetUniform("CursorParallax").set(0.0F, 0.0F, 0.0F, 0.0F);
                  shader.safeGetUniform("PodAttractor").set(0.0F, 0.0F, 0.0F, 0.0F);
                  shader.safeGetUniform("LawMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
                  shader.safeGetUniform("LawOrigin").set(0.5F, 0.5F, 0.7071F, 0.7071F);
               } else if (shader == StellarisShaders.tooltipSlice) {
                  shader.safeGetUniform("OutSize").set(1.0F, 1.0F);
                  shader.safeGetUniform("SliceMeta").set(0.0F, 0.0F, 1.0F, 0.0F);
                  shader.safeGetUniform("SliceOrigin").set(0.5F, 0.5F, 0.7071F, 0.7071F);
                  shader.safeGetUniform("PanelBox").set(0.5F, 0.5F, 0.25F, 0.25F);
                  shader.safeGetUniform("PodBox").set(0.0F, 0.0F, 0.1F, 0.0F);
               } else if (shader == StellarisShaders.tooltipCurvature
                  || shader == StellarisShaders.tooltipEntropy
                  || shader == StellarisShaders.tooltipGamma
                  || shader == StellarisShaders.tooltipVacuum) {
                  shader.safeGetUniform("OutSize").set(1.0F, 1.0F);
                  shader.safeGetUniform("LawMeta").set(0.0F, 0.0F, 1.0F, 0.0F);
                  shader.safeGetUniform("LawOrigin").set(0.5F, 0.5F, 0.7071F, 0.7071F);
                  shader.safeGetUniform("PanelBox").set(0.5F, 0.5F, 0.25F, 0.25F);
                  shader.safeGetUniform("PodBox").set(0.0F, 0.0F, 0.1F, 0.0F);
                  shader.safeGetUniform("LawExtra").set(0.0F, 0.0F, 0.0F, 0.0F);
                  if (shader == StellarisShaders.tooltipGamma) {
                     shader.safeGetUniform("GammaMeta").set(0.0F, 0.5F, 0.5F, 0.0F);
                     shader.safeGetUniform("GammaFocus").set(0.5F, 0.5F, -1.0F, 0.0F);
                  }
               } else if (shader == StellarisShaders.tooltipOverlay) {
                  shader.safeGetUniform("OutSize").set(1.0F, 1.0F);
                  shader.safeGetUniform("OverlayMeta").set(0.0F, 0.0F, 0.0F, 1.0F);
                  shader.safeGetUniform("LawOrigin").set(0.5F, 0.5F, 0.7071F, 0.7071F);
                  shader.safeGetUniform("PanelBox").set(0.5F, 0.5F, 0.25F, 0.25F);
                  shader.safeGetUniform("PodBox").set(0.0F, 0.0F, 0.1F, 0.0F);
                  shader.safeGetUniform("OverlayExtra").set(0.0F, 0.0F, 1.0F, 0.0F);
               } else if (shader == StellarisShaders.liquidGlass) {
                  shader.safeGetUniform("OutSize").set(1.0F, 1.0F);
                  shader.safeGetUniform("LayoutMeta").set(1.0F, 1.0F, 8.0F, 0.85F);
                  shader.safeGetUniform("PodViewport").set(0.0F, 0.0F, 4.0F, 0.0F);
                  shader.safeGetUniform("StarMapMeta").set(0.0F, 0.0F, 1.0F, 0.0F);
                  shader.safeGetUniform("PinMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
                  shader.safeGetUniform("ArtStyle").set(1.5F, 0.70F, 1.45F, 907.0F);
                  shader.safeGetUniform("MasterAlpha").set(1.0F);
                  shader.safeGetUniform("LawMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
                  shader.safeGetUniform("LawOrigin").set(0.5F, 0.5F, 0.7071F, 0.7071F);
               }
               pipeline.drawWarmupDummy(shader, dummyTex);
            }
         }

         if (this.nextIndex >= this.queue.size()) {
            this.completed = true;
            this.warmupTarget.destroy();
            Annihilationblade.LOGGER.info("[Stellaris Engine] Shader warmup completed ({} shaders precompiled on 1x1 FBO).", this.queue.size());
         }
      } catch (Throwable throwable) {
         this.completed = true;
         this.warmupTarget.destroy();
         Annihilationblade.LOGGER.warn("[Stellaris Engine] Shader warmup aborted safely: {}", throwable.toString());
      } finally {
         guard.restore();
      }
   }

   public void destroy() {
      this.warmupTarget.destroy();
      this.reset();
   }
}
