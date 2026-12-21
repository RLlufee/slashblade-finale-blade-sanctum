package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.presence;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEffect;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineManager;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.RibbonParticles;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃「多层空间破裂」五层常驻奇观渲染承载器。
 * <p>
 * <ul>
 *   <li><b>硬件 D24 深度自遮挡 × 物理双面厚晶分离</b>：
 *       Body Pass 按「① 裂口凹谷腔与三层宽断轨（写 D24）→ ② 后景 3 片透明折射薄片（读 D24）→ ③ 8 主镜 + 16 微晶 {@code GL_FRONT} 内壁深渊 TIR →
 *       ④ 8 主镜 + 16 微晶 {@code GL_BACK} 外晶面冷靛错位折射与宽倒角（写 D24）→ ⑤ 裂口前后翻卷唇口与分叉（读 D24 双面）」严格分层绘制；</li>
 *   <li><b>真 Warp 空间剪切</b>：后景 3 片透明折射薄片与中心裂口、拔刀斜切痕/波纹写入精确深度加权的 {@code WarpMask}，让背景地形方块产生真实块状错位与棱镜色散；</li>
 *   <li><b>光学导演联动（{@link #contributeOptics}）</b>：拔刀 75ms 极短暗场顿挫（{@code selectiveDarkVeil} 保高光压暗 + 轻暗角 + 微 FOV 内吸）→ 撕开瞬间冷青变形星芒 → 纳刀合缝终结星芒。</li>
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
   @Nullable private final Vec3[] showcaseMicroAnchors;
   @Nullable private final Vec3[] showcaseMicroPrevAnchors;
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
      this.showcaseMicroAnchors = liveMode ? null : new Vec3[TerminusPresencePhysics.MAX_MICRO_SHARDS];
      this.showcaseMicroPrevAnchors = liveMode ? null : new Vec3[TerminusPresencePhysics.MAX_MICRO_SHARDS];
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
      return new TerminusPresenceFx(false, feetPos, yawDeg, Math.max(80, durationTicks), liberation, blueprint);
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

   /**
    * 光学导演联动：
    * <ul>
    *   <li>拔刀 0~75ms 极短暗场顿挫：启用保高光暗丝绒压暗 {@code selectiveDarkVeil} + 冷黑暗角 + 极轻 FOV 内吸（按需求不设冷却限制供实机测试）；</li>
    *   <li>拔刀 75~340ms 撕裂峰值：触发切伦科夫冰青/裂界洋红变形水平星芒与极轻径向色差；</li>
    *   <li>纳刀合缝终结瞬间：在合缝冷白线上叠加一记极锐水平星芒。</li>
    * </ul>
    */
   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      if (!this.hasCustomGeometry()) {
         return;
      }
      float antic = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryUnsheatheAnticipation()
         : (this.showcasePhysics != null ? this.showcasePhysics.unsheatheAnticipationStrength() : 0.0F);
      float tear = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryUnsheatheTearFlash()
         : (this.showcasePhysics != null ? this.showcasePhysics.unsheatheTearFlash() : 0.0F);
      float seal = this.liveMode
         ? TerminusPresenceController.INSTANCE.primarySheatheSeal()
         : (this.showcasePhysics != null ? this.showcasePhysics.sheatheSealStrength() : 0.0F);
      float combat = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryCombatEnergy()
         : (this.showcasePhysics != null ? this.showcasePhysics.combatSpring.value : 0.0F);
      float lib = this.liveMode ? TerminusPhaseState.liberationPhase() : this.showcaseLiberation;
      float bp = this.liveMode ? TerminusPhaseState.blueprintPhase() : this.showcaseBlueprint;

      // 1. 拔刀 Phase 1：极短暗场顿挫（选择性压暗环境，完整保留刀锋与高光星芒）
      if (antic > 0.01F) {
         optics.addSelectiveDarkVeil(0.46F * antic);
         optics.addVignette(0x020514, 0.30F * antic);
         optics.addFovKick(-0.026F * antic);
      }

      // 2. 拔刀 Phase 2：空间撕裂峰值（冰青/洋红水平变形星芒 + 轻微径向色差 + 泛光抬升）
      if (tear > 0.01F) {
         int streakRgb = (bp > 0.5F) ? 0xF5FAFF : TerminusPresenceController.lerpRgb(0x4EEBFF, 0xF044DC, lib * 0.55F);
         optics.addAnamorphicStreak(0.84F * tear, 1.12F, streakRgb);
         optics.addAberration(0.28F * tear);
         optics.addBloomMultiplier(1.0F + 0.24F * tear);
         optics.addFovKick(0.018F * tear);
      } else if (combat > 0.20F) {
         optics.addBloomMultiplier(1.0F + 0.12F * combat);
      }

      // 3. 纳刀合缝收尾：窄锐冷白合缝光附带一记清晰利落的冷银水平电影星芒
      if (seal > 0.05F) {
         int sealRgb = (bp > 0.5F) ? 0xFFFFFF : 0xB8F0FF;
         optics.addAnamorphicStreak(0.82F * seal, 0.90F, sealRgb);
      }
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
         int shardBudget = TerminusPresenceController.resolveShardBudget(spec);
         int microBudget = TerminusPresenceController.resolveMicroShardBudget(spec);
         this.meshBuilder.beginFrame();
         this.meshBuilder.appendPresence(
            frame, this.showcaseFeetPos, this.showcaseYawDeg, this.showcasePhysics,
            1.0F, shardBudget, microBudget, null,
            this.showcaseAnchors, this.showcaseRiftCenter, this.showcaseMicroAnchors, this.showcaseMicroPrevAnchors
         );
         this.meshBuiltThisFrame = this.meshBuilder.uploadFrame();
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      if (!this.hasCustomGeometry()) {
         return;
      }
      this.ensureFrameBuilt(frame, EnginePipeline.INSTANCE.quality().effectiveSpec(), EngineManager.renderFrameSeq());
      if (!this.meshBuiltThisFrame) {
         return;
      }
      if (this.liveMode) {
         TerminusPresenceController.INSTANCE.submitRiftTethersAndTrails(frame, ribbons);
         return;
      }
      if (this.showcaseAnchors == null || this.showcaseRiftCenter == null || this.showcaseRiftCenter[0] == null || this.showcasePhysics == null) {
         return;
      }
      float vis = this.showcasePhysics.effectiveAlpha();
      if (vis <= 0.08F) {
         return;
      }
      int baseRgb = (this.showcaseBlueprint > 0.5F)
         ? 0xF5FAFF
         : TerminusPresenceController.lerpRgb(0x32ECFF, 0x6A3BFF, 0.22F + this.showcaseLiberation * 0.28F);
      int hotRgb = (this.showcaseBlueprint > 0.5F)
         ? 0xFFFFFF
         : TerminusPresenceController.lerpRgb(0x62F4FF, 0xF23CD8, 0.35F + this.showcaseLiberation * 0.55F);
      TerminusPresenceController.emitTethersAndTrailsForActor(
         frame, ribbons, this.showcaseRiftCenter[0], this.showcaseAnchors,
         this.showcaseMicroAnchors, this.showcaseMicroPrevAnchors,
         this.showcasePhysics, vis, baseRgb, hotRgb
      );
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      if (this.liveMode) {
         TerminusPresenceController.INSTANCE.emitAmbientParticles(level, particles);
         return;
      }
      if (this.showcaseAnchors == null || (this.age % 3) != 0) {
         return;
      }
      int slot = (this.age / 3) % (TerminusPresencePhysics.MAX_SHARDS + 3);
      Vec3 anchor = (slot < TerminusPresencePhysics.MAX_SHARDS)
         ? this.showcaseAnchors[slot]
         : (this.showcaseRiftCenter != null ? this.showcaseRiftCenter[0] : null);
      if (anchor == null) {
         return;
      }
      int col = (this.showcaseBlueprint > 0.5F) ? 0xF5FAFF : (((this.age & 1) == 0) ? 0x36EAFF : 0x5C2EE8);
      particles.spawn(
         anchor.x, anchor.y, anchor.z, 0.0F, 0.012F, 0.0F,
         this.showcaseFeetPos.x, this.showcaseFeetPos.y + TerminusPresenceMeshBuilder.RIFT_BASE_UP, this.showcaseFeetPos.z,
         0.0F, 1.0F, 0.0F, 0.32F,
         0.019F, 0.11F, col, 1.75F, 24,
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
      VertexBuffer shearPanes = this.meshBuilder.shearPaneVbo();
      VertexBuffer shards = this.meshBuilder.shardVbo();
      VertexBuffer riftLip = this.meshBuilder.riftLipVbo();
      VertexBuffer trails = this.meshBuilder.trailVbo();
      if (orbitCavity == null && shearPanes == null && shards == null && riftLip == null && trails == null) {
         return false;
      }

      boolean useGeoDepth = ctx.hasGeoDepth();
      if (useGeoDepth) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
      } else {
         RenderSystem.disableDepthTest();
      }
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);

      applyCommonUniforms(shader, frame, ctx, false, false, 0.0F);
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.sceneColorTex());
      shader.setSampler("Sampler2", ctx.worldCaptureReady() ? ctx.worldCaptureTex() : ctx.blueNoiseTex());
      shader.setSampler("Sampler3", ctx.blueNoiseTex());

      boolean drew = false;
      try {
         // SubPass 1：中心裂口三维深黑凹谷腔 + 三层宽断轨（写 D24 深度，GL_BACK 剔除）
         if (orbitCavity != null) {
            RenderSystem.depthMask(useGeoDepth);
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_BACK);
            setSubPassMode(shader, 0.0F);
            drawVboWithNoise(shader, orbitCavity, ctx.noise3dTex());
            drew = true;
         }
         // SubPass 2：裂口后方 3 片透明折射薄片（读 D24 不写深度，双面仅出极细断裂锐边与短裂纹）
         if (shearPanes != null) {
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            setSubPassMode(shader, 0.0F);
            drawVboWithNoise(shader, shearPanes, ctx.noise3dTex());
            drew = true;
         }
         // SubPass 3：8 片非凸厚晶主碎镜 + 16 枚立体小碎晶【内壁背面 TIR】（GL_FRONT 剔除正面，不写深度）
         if (shards != null) {
            RenderSystem.depthMask(false);
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_FRONT);
            setSubPassMode(shader, 1.0F);
            drawVboWithNoise(shader, shards, ctx.noise3dTex());

            // SubPass 4：【外壁正面折射与宽倒角色散壁】（GL_BACK 剔除背面，写入 D24 深度供 HDR 精确自遮挡）
            RenderSystem.depthMask(useGeoDepth);
            GL11.glCullFace(GL11.GL_BACK);
            setSubPassMode(shader, 2.0F);
            drawVboWithNoise(shader, shards, ctx.noise3dTex());
            drew = true;
         }
         // SubPass 5：裂口前后错位翻卷唇口、3 条分叉与拔/纳刀瞬态带（读 D24 不写深度，双面可见）
         if (riftLip != null) {
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            setSubPassMode(shader, 0.0F);
            drawVboWithNoise(shader, riftLip, ctx.noise3dTex());
            drew = true;
         }
         // SubPass 6：8 片主碎镜 3D 扭转「断界墨影 × 锋尖双细丝」拖尾带（读 D24 防穿人物，不写深度，双面无剔除）
         if (trails != null) {
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            setSubPassMode(shader, 0.0F);
            drawVboWithNoise(shader, trails, ctx.noise3dTex());
            drew = true;
         }
      } finally {
         GL11.glCullFace(GL11.GL_BACK);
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
      VertexBuffer shearPanes = this.meshBuilder.shearPaneVbo();
      VertexBuffer shards = this.meshBuilder.shardVbo();
      VertexBuffer riftLip = this.meshBuilder.riftLipVbo();
      VertexBuffer trails = this.meshBuilder.trailVbo();
      if (orbitCavity == null && shearPanes == null && shards == null && riftLip == null && trails == null) {
         return false;
      }

      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
      } else {
         RenderSystem.disableDepthTest();
      }
      RenderSystem.depthMask(false);
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

      applyCommonUniforms(shader, frame, ctx, true, false, 0.0F);
      shader.setSampler("Sampler0", ctx.depthTex());

      boolean drew = false;
      try {
         if (orbitCavity != null) {
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_BACK);
            setSubPassMode(shader, 0.0F);
            drawVboWithNoise(shader, orbitCavity, ctx.noise3dTex());
            drew = true;
         }
         if (shearPanes != null) {
            RenderSystem.disableCull();
            setSubPassMode(shader, 0.0F);
            drawVboWithNoise(shader, shearPanes, ctx.noise3dTex());
            drew = true;
         }
         if (shards != null) {
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_BACK);
            setSubPassMode(shader, 2.0F);
            drawVboWithNoise(shader, shards, ctx.noise3dTex());
            drew = true;
         }
         if (riftLip != null) {
            RenderSystem.disableCull();
            setSubPassMode(shader, 0.0F);
            drawVboWithNoise(shader, riftLip, ctx.noise3dTex());
            drew = true;
         }
         if (trails != null) {
            RenderSystem.disableCull();
            setSubPassMode(shader, 0.0F);
            drawVboWithNoise(shader, trails, ctx.noise3dTex());
            drew = true;
         }
      } finally {
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
      return drew;
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.mirrorHaloHdr;
      VertexBuffer shearPanes = this.meshBuilder.shearPaneVbo();
      VertexBuffer riftLip = this.meshBuilder.riftLipVbo();
      if (shader == null || !this.meshBuiltThisFrame || (shearPanes == null && riftLip == null)) {
         return false;
      }
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

      applyCommonUniforms(shader, frame, ctx, true, true, 0.0F);
      shader.setSampler("Sampler0", ctx.depthTex());
      boolean drew = false;
      if (shearPanes != null) {
         drawVboWithNoise(shader, shearPanes, ctx.noise3dTex());
         drew = true;
      }
      if (riftLip != null) {
         drawVboWithNoise(shader, riftLip, ctx.noise3dTex());
         drew = true;
      }
      return drew;
   }

   private void applyCommonUniforms(
      ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx, boolean hdrPass, boolean warpPass, float subPassMode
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
         : (this.showcasePhysics != null ? this.showcasePhysics.combatSpring.value : 0.20F);
      float sweepBoost = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryArcSweepBoost()
         : (this.showcasePhysics != null ? this.showcasePhysics.arcSweepBoost : 0.0F);
      float openness = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryRiftOpenness()
         : (this.showcasePhysics != null ? this.showcasePhysics.slitOpenness : 0.28F);
      float tear = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryUnsheatheTearFlash()
         : (this.showcasePhysics != null ? this.showcasePhysics.unsheatheTearFlash() : 0.0F);
      float seal = this.liveMode
         ? TerminusPresenceController.INSTANCE.primarySheatheSeal()
         : (this.showcasePhysics != null ? this.showcasePhysics.sheatheSealStrength() : 0.0F);
      float antic = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryUnsheatheAnticipation()
         : (this.showcasePhysics != null ? this.showcasePhysics.unsheatheAnticipationStrength() : 0.0F);

      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("HaloParams").set(
         hdrPass ? 1.0F : 0.0F,
         warpPass ? 1.0F : 0.0F,
         hdrPass ? 0.00016F : 0.0F,
         1.0F
      );
      shader.safeGetUniform("PhaseState").set(lib, bp, combat, ctx.noise3dTex() > 0 ? 1.0F : 0.0F);
      shader.safeGetUniform("CaptureMeta").set(
         (ctx.worldCaptureReady() && TerminusConfigSnapshot.current().multiPortalRefractionEnabled()) ? 1.0F : 0.0F,
         Math.max(64.0F, ctx.worldCaptureFaceSize()),
         sweepBoost,
         openness
      );
      shader.safeGetUniform("SubPassParams").set(subPassMode, tear, seal, antic);
   }

   private void setSubPassMode(ShaderInstance shader, float subPassMode) {
      float tear = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryUnsheatheTearFlash()
         : (this.showcasePhysics != null ? this.showcasePhysics.unsheatheTearFlash() : 0.0F);
      float seal = this.liveMode
         ? TerminusPresenceController.INSTANCE.primarySheatheSeal()
         : (this.showcasePhysics != null ? this.showcasePhysics.sheatheSealStrength() : 0.0F);
      float antic = this.liveMode
         ? TerminusPresenceController.INSTANCE.primaryUnsheatheAnticipation()
         : (this.showcasePhysics != null ? this.showcasePhysics.unsheatheAnticipationStrength() : 0.0F);
      shader.safeGetUniform("SubPassParams").set(subPassMode, tear, seal, antic);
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
