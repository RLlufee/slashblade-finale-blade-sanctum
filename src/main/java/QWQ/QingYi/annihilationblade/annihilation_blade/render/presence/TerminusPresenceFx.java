package QWQ.QingYi.annihilationblade.annihilation_blade.render.presence;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.EngineEffect;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃「裂隙牵引的游动碎镜群 × 倾斜破缺断轨 × 拔/纳刀演出」特效承载器（Step T2.2 重铸版）。
 * <p>
 * <ul>
 *   <li>低载 {@link WorldCapture.Request#ambientMirror} 为中心裂口与游动碎镜提供实时错位实景折射，重型黑洞激活时无条件礼让并退回带深度防鬼影的 SSR；</li>
 *   <li>共享 D24 硬件深度自遮挡：Body Pass 先写入断轨弧片与裂口深黑凹槽腔，再写入 8 片游动碎镜，最后以只读深度绘制前后错位双层裂口切面与分叉；</li>
 *   <li>支持 {@code /terminus debug test presence [idle|awakened|blueprint]} 自动轮播「待机 → 转身惯性 → 蓄力翻面 → 拔刀」360° 审片。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPresenceFx extends EngineEffect {
   private final boolean liveMode;
   private final Vec3 showcaseFeetPos;
   private final float showcaseYawDeg;
   private final float showcaseLiberation;
   private final float showcaseBlueprint;
   @Nullable private final TerminusPresencePhysics showcasePhysics;
   @Nullable private final Vec3[] showcaseAnchors;
   @Nullable private final Vec3[] showcaseRiftCenter;

   private final TerminusPresenceMeshBuilder meshBuilder = new TerminusPresenceMeshBuilder();
   private int lastBuiltFrame = -1;
   private boolean meshBuiltThisFrame;

   private TerminusPresenceFx(
      boolean liveMode,
      Vec3 showcaseFeetPos,
      float showcaseYawDeg,
      int lifetimeTicks,
      float showcaseLiberation,
      float showcaseBlueprint
   ) {
      super(lifetimeTicks);
      this.liveMode = liveMode;
      this.showcaseFeetPos = showcaseFeetPos;
      this.showcaseYawDeg = showcaseYawDeg;
      this.showcaseLiberation = showcaseLiberation;
      this.showcaseBlueprint = showcaseBlueprint;
      this.showcasePhysics = liveMode ? null : new TerminusPresencePhysics();
      this.showcaseAnchors = liveMode ? null : new Vec3[TerminusPresencePhysics.MAX_SHARDS];
      this.showcaseRiftCenter = liveMode ? null : new Vec3[1];
      if (this.showcasePhysics != null) {
         this.showcasePhysics.triggerUnsheatheBurst();
      }
   }

   public static TerminusPresenceFx createLiveControllerFx() {
      return new TerminusPresenceFx(true, Vec3.ZERO, 0.0F, 60, 0.0F, 0.0F);
   }

   public static TerminusPresenceFx createShowcase(
      Vec3 feetPos, float yawDeg, int durationTicks, float liberation, float blueprint
   ) {
      return new TerminusPresenceFx(false, feetPos, yawDeg, Math.max(60, durationTicks), liberation, blueprint);
   }

   @Override
   public Vec3 focus() {
      if (!this.liveMode) {
         return this.showcaseFeetPos;
      }
      Minecraft mc = Minecraft.getInstance();
      return mc.player != null ? mc.player.position() : Vec3.ZERO;
   }

   @Override
   public double cullDistance() {
      return 128.0;
   }

   @Override
   public void tick(ClientLevel level) {
      if (this.liveMode && TerminusPresenceController.INSTANCE.hasActiveEntries()) {
         this.extendLife(20);
      }
   }

   @Nullable
   @Override
   public WorldCapture.Request worldCaptureRequest(FxFrame frame, EngineQuality.Spec quality) {
      if (!TerminusConfigSnapshot.current().multiPortalRefractionEnabled()) {
         return null;
      }
      ModConfig.StellarisQualityPreset preset = quality.preset();
      if (quality.captureFaceSize() <= 0
         || (preset != ModConfig.StellarisQualityPreset.ULTIMATE && preset != ModConfig.StellarisQualityPreset.CINEMATIC)) {
         return null;
      }
      if (!this.hasCustomGeometry()) {
         return null;
      }
      Vec3 center = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryMirrorCaptureCenter(frame.camera)
         : this.showcaseFeetPos.add(0.0, TerminusPresenceMeshBuilder.RIFT_BASE_UP, 0.0);
      if (center == null) {
         return null;
      }
      return WorldCapture.Request.ambientMirror(center, 44.0F);
   }

   @Override
   public boolean hasCustomGeometry() {
      if (!TerminusShaders.presenceReady()) {
         return false;
      }
      return !this.liveMode || TerminusPresenceController.INSTANCE.hasVisibleGeometry();
   }

   @Override
   public boolean hasWarpGeometry() {
      if (!TerminusShaders.presenceReady()) {
         return false;
      }
      if (this.liveMode) {
         return TerminusPresenceController.INSTANCE.hasActiveWarpPulse();
      }
      return this.showcasePhysics != null
         && (this.showcasePhysics.effectiveAlpha() > 0.05F || this.showcasePhysics.unsheatheWaveProgress() >= 0.0F);
   }

   @Override
   public boolean isVisuallyIdle() {
      return this.liveMode && !this.hasCustomGeometry();
   }

   private void ensureFrameBuilt(FxFrame frame, EngineQuality.Spec spec, int frameCounter) {
      if (this.lastBuiltFrame == frameCounter) {
         return;
      }
      this.lastBuiltFrame = frameCounter;
      if (this.liveMode) {
         this.meshBuiltThisFrame = TerminusPresenceController.INSTANCE.buildFrameBatch(frame, this.meshBuilder, spec);
      } else if (this.showcasePhysics != null) {
         float ageSec = this.age(frame.partialTick) / 20.0F;
         float remainSec = Math.max(0.0F, (this.lifetime - this.age(frame.partialTick)) / 20.0F);
         float deployTarget = Math.min(1.0F, remainSec * 2.2F) * this.cancelAlpha(frame.partialTick);
         this.showcasePhysics.updateForShowcase(ageSec, deployTarget, this.showcaseLiberation);
         int budget = TerminusPresenceController.resolveShardBudget(spec);
         this.meshBuilder.beginFrame();
         this.meshBuilder.appendPresence(
            frame, this.showcaseFeetPos, this.showcaseYawDeg, this.showcasePhysics,
            1.0F, budget, null, this.showcaseAnchors, this.showcaseRiftCenter
         );
         this.meshBuiltThisFrame = this.meshBuilder.uploadFrame();
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      if (!this.hasCustomGeometry()) {
         return;
      }
      this.ensureFrameBuilt(frame, EnginePipeline.INSTANCE.quality().effectiveSpec(), QWQ.QingYi.annihilationblade.render_engine.EngineManager.renderFrameSeq());
      if (!this.meshBuiltThisFrame) {
         return;
      }
      if (this.liveMode) {
         TerminusPresenceController.INSTANCE.submitRiftTethers(frame, ribbons);
         return;
      }
      if (this.showcaseAnchors == null || this.showcaseRiftCenter == null || this.showcaseRiftCenter[0] == null || this.showcasePhysics == null) {
         return;
      }
      float vis = this.showcasePhysics.effectiveAlpha();
      if (vis <= 0.08F) {
         return;
      }
      int rgb = (this.showcaseBlueprint > 0.5F)
         ? 0xF2F8FF
         : TerminusPresenceController.lerpRgb(0x32E6FF, 0xE83CD8, this.showcaseLiberation * 0.60F);
      TerminusPresenceController.emitRiftTethersForActor(
         frame, ribbons, this.showcaseRiftCenter[0], this.showcaseAnchors, this.showcasePhysics, vis, rgb
      );
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      if (this.liveMode) {
         TerminusPresenceController.INSTANCE.emitAmbientParticles(level, particles);
         return;
      }
      if (this.showcaseAnchors == null || (this.age % 4) != 0) {
         return;
      }
      int slot = (this.age / 4) % (TerminusPresencePhysics.MAX_SHARDS + 2);
      Vec3 anchor = (slot < TerminusPresencePhysics.MAX_SHARDS)
         ? this.showcaseAnchors[slot]
         : (this.showcaseRiftCenter != null ? this.showcaseRiftCenter[0] : null);
      if (anchor == null) {
         return;
      }
      int col = (this.showcaseBlueprint > 0.5F) ? 0xF5FAFF : (((this.age & 1) == 0) ? 0x32E6FF : 0x5C2EE8);
      particles.spawn(
         anchor.x, anchor.y, anchor.z, 0.0F, 0.012F, 0.0F,
         this.showcaseFeetPos.x, this.showcaseFeetPos.y + TerminusPresenceMeshBuilder.RIFT_BASE_UP, this.showcaseFeetPos.z,
         0.0F, 1.0F, 0.0F, 0.28F,
         0.020F, 0.10F, col, 1.45F, 22,
         GpuParticles.Operator.KEPLER_VORTEX, GpuParticles.Shape.DIAMOND_CRYSTAL
      );
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.mirrorHaloBody;
      if (shader == null) {
         return false;
      }
      this.ensureFrameBuilt(frame, ctx.quality(), ctx.frameCounter());
      if (!this.meshBuiltThisFrame) {
         return false;
      }
      VertexBuffer orbitCavity = this.meshBuilder.orbitCavityVbo();
      VertexBuffer shards = this.meshBuilder.shardVbo();
      VertexBuffer riftLip = this.meshBuilder.riftLipVbo();
      if (orbitCavity == null && shards == null && riftLip == null) {
         return false;
      }

      boolean useGeoDepth = ctx.hasGeoDepth();
      if (useGeoDepth) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(true);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.enableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);

      applyCommonUniforms(shader, frame, ctx, false, false);
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.sceneColorTex());
      shader.setSampler("Sampler2", ctx.worldCaptureReady() ? ctx.worldCaptureTex() : ctx.blueNoiseTex());
      shader.setSampler("Sampler3", ctx.blueNoiseTex());

      boolean drew = false;
      try {
         // 1. 倾斜断轨弧片 + 背后交错短弧 + 中心裂口深黑空间腔底壳写入 D24（彼此精确前后遮挡）
         if (orbitCavity != null) {
            drawVboWithNoise(shader, orbitCavity, ctx.noise3dTex());
            drew = true;
         }
         // 2. 游动碎镜群写入 D24（掠过裂口前方的自然盖住裂口、游到后方的被断轨与裂口遮挡）
         if (shards != null) {
            drawVboWithNoise(shader, shards, ctx.noise3dTex());
            drew = true;
         }
         // 3. 中心裂口前后错位双层切面、短分叉与拔/纳刀瞬态带（读 D24 不写深度，双面可见）
         if (riftLip != null) {
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            drawVboWithNoise(shader, riftLip, ctx.noise3dTex());
            drew = true;
         }
      } finally {
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.mirrorHaloHdr;
      if (shader == null) {
         return false;
      }
      this.ensureFrameBuilt(frame, ctx.quality(), ctx.frameCounter());
      if (!this.meshBuiltThisFrame) {
         return false;
      }
      VertexBuffer orbitCavity = this.meshBuilder.orbitCavityVbo();
      VertexBuffer shards = this.meshBuilder.shardVbo();
      VertexBuffer riftLip = this.meshBuilder.riftLipVbo();
      if (orbitCavity == null && shards == null && riftLip == null) {
         return false;
      }

      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
      } else {
         RenderSystem.disableDepthTest();
      }
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

      applyCommonUniforms(shader, frame, ctx, true, false);
      shader.setSampler("Sampler0", ctx.depthTex());

      boolean drew = false;
      try {
         if (orbitCavity != null) {
            drawVboWithNoise(shader, orbitCavity, ctx.noise3dTex());
            drew = true;
         }
         if (shards != null) {
            drawVboWithNoise(shader, shards, ctx.noise3dTex());
            drew = true;
         }
         if (riftLip != null) {
            drawVboWithNoise(shader, riftLip, ctx.noise3dTex());
            drew = true;
         }
      } finally {
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
      return drew;
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.mirrorHaloHdr;
      VertexBuffer riftLip = this.meshBuilder.riftLipVbo();
      if (shader == null || !this.meshBuiltThisFrame || riftLip == null) {
         return false;
      }
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

      applyCommonUniforms(shader, frame, ctx, true, true);
      shader.setSampler("Sampler0", ctx.depthTex());
      drawVboWithNoise(shader, riftLip, ctx.noise3dTex());
      return true;
   }

   private void applyCommonUniforms(
      ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx, boolean hdrPass, boolean warpPass
   ) {
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      float lib = this.liveMode ? TerminusPhaseState.liberationPhase() : this.showcaseLiberation;
      float bp = this.liveMode ? TerminusPhaseState.blueprintPhase() : this.showcaseBlueprint;
      float combat = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryCombatEnergy()
         : (this.showcasePhysics != null ? this.showcasePhysics.combatSpring.value : 0.25F);
      float sweepBoost = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryArcSweepBoost()
         : (this.showcasePhysics != null ? this.showcasePhysics.arcSweepBoost : 0.0F);
      float openness = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryRiftOpenness()
         : (this.showcasePhysics != null ? this.showcasePhysics.slitOpenness : 0.20F);

      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("HaloParams").set(
         hdrPass ? 1.0F : 0.0F,
         warpPass ? 1.0F : 0.0F,
         hdrPass ? 0.00018F : 0.0F,
         1.0F
      );
      shader.safeGetUniform("PhaseState").set(lib, bp, combat, ctx.noise3dTex() > 0 ? 1.0F : 0.0F);
      shader.safeGetUniform("CaptureMeta").set(
         (ctx.worldCaptureReady() && TerminusConfigSnapshot.current().multiPortalRefractionEnabled()) ? 1.0F : 0.0F,
         Math.max(64.0F, ctx.worldCaptureFaceSize()),
         sweepBoost,
         openness
      );
   }

   private static void drawVboWithNoise(ShaderInstance shader, VertexBuffer vbo, int noise3dTex) {
      vbo.bind();
      shader.apply();
      try {
         if (noise3dTex > 0) {
            EnginePipeline.bindNoise3D(shader.getId(), noise3dTex);
         }
         vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   @Override
   public void onRemoved() {
      this.meshBuilder.destroy();
      if (this.liveMode) {
         TerminusPresenceController.INSTANCE.onLiveFxRemoved(this);
      }
   }
}
