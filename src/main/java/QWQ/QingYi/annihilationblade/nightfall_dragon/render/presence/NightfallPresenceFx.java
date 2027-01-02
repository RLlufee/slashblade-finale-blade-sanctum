package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallConfigSnapshot;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallAtmosphereEmitter;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonHeadMesh;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonVfxOverlay;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallWingStormVfx;
import QWQ.QingYi.annihilationblade.render_engine.EngineEffect;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexBuffer.Usage;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.Collection;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;

/**
 * 魔龙夜陨三态常驻奇观的 {@link EngineEffect} 渲染承载器。
 * <p>
 * 负责调度 Stage 1b 贴地动态暗影、Stage 2a Body（脚下双龙原画法阵 + 3D 雕塑常态直出 +
 * F5 近距两步 Depth Pre-Pass 表层平滑预乘衰减）、Stage 2a HDR 焦点泛光以及 Iris 光影 {@link ShadowProxy} 同步。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallPresenceFx extends EngineEffect {
   private static final int MAX_FADED_BATCHES = ShadowProxy.MAX_PLAYERS;
   private static final int MAX_HEADS_PER_PLAYER = 3;
   private static final int MAX_NORMAL_HEADS = ShadowProxy.MAX_PLAYERS * MAX_HEADS_PER_PLAYER;
   private static final Matrix4f IDENTITY = new Matrix4f().identity();

   private static final class FadedSolidBatch {
      @Nullable VertexBuffer vbo;
      int vertexCount;
      @Nullable VertexBuffer dragonVbo;
      int dragonVerts;
      float f5Vis = 1.0F;
      float heatFactor;
      float floorLight = 0.72F;
      float combat;
      final NightfallPresenceSpecs.HeadRenderSlot[] headSlots = new NightfallPresenceSpecs.HeadRenderSlot[MAX_HEADS_PER_PLAYER];
      int headCount;

      FadedSolidBatch() {
         for (int i = 0; i < MAX_HEADS_PER_PLAYER; i++) {
            this.headSlots[i] = new NightfallPresenceSpecs.HeadRenderSlot();
         }
      }

      void resetHeads() {
         for (int i = 0; i < MAX_HEADS_PER_PLAYER; i++) {
            this.headSlots[i].reset();
         }
         this.headCount = 0;
      }
   }

   private final NightfallPresenceFloorRenderer floorRenderer = new NightfallPresenceFloorRenderer();
   private final NightfallPresenceForm1Builder form1Builder = new NightfallPresenceForm1Builder();
   private final NightfallPresenceForm2Builder form2Builder = new NightfallPresenceForm2Builder();
   private final NightfallPresenceForm2Builder.BuildCounts form2Counts = new NightfallPresenceForm2Builder.BuildCounts();
   private final NightfallPresenceForm3Builder form3Builder = new NightfallPresenceForm3Builder();
   private final NightfallPresenceForm3Builder.Form3BuildCounts form3Counts = new NightfallPresenceForm3Builder.Form3BuildCounts();
   private final NightfallPresenceForm3Pass form3Pass = new NightfallPresenceForm3Pass();
   private final NightfallPresenceSacredPass sacredPass = new NightfallPresenceSacredPass();
   private final NightfallPresenceAuraChoreographer auraChoreographer = new NightfallPresenceAuraChoreographer();
   private final BufferBuilder solidBuilder = new BufferBuilder(262144);
   private final BufferBuilder dragonBuilder = new BufferBuilder(262144);
   private final BufferBuilder floorDiscBuilder = new BufferBuilder(2048);
   private final BufferBuilder shadowBuilder = new BufferBuilder(1024);

   @Nullable private VertexBuffer normalSolidVbo;
   private int normalSolidVerts;
   @Nullable private VertexBuffer normalDragonVbo;
   private int normalDragonVerts;
   private float normalHeatFactor;
   private float normalFloorLight = 0.72F;
   private float normalCombat;

   private final NightfallPresenceSpecs.HeadRenderSlot[] normalHeadSlots =
      new NightfallPresenceSpecs.HeadRenderSlot[MAX_NORMAL_HEADS];
   private int activeNormalHeadCount;

   private final FadedSolidBatch[] fadedBatches = new FadedSolidBatch[MAX_FADED_BATCHES];
   private int activeFadedCount;

   @Nullable private VertexBuffer floorDiscVbo;
   private int floorDiscVerts;
   private boolean hasForm3FloorDisc;

   @Nullable private VertexBuffer shadowVbo;
   private int shadowVerts;

   private int lastBuiltFrameSeq = Integer.MIN_VALUE;
   private boolean frameHasAnyDraw;

   private NightfallPresenceFx() {
      super(60);
      for (int i = 0; i < MAX_NORMAL_HEADS; i++) {
         this.normalHeadSlots[i] = new NightfallPresenceSpecs.HeadRenderSlot();
      }
      for (int i = 0; i < MAX_FADED_BATCHES; i++) {
         this.fadedBatches[i] = new FadedSolidBatch();
      }
   }

   public static NightfallPresenceFx createLiveControllerFx() {
      return new NightfallPresenceFx();
   }

   @Override
   public Vec3 focus() {
      Minecraft mc = Minecraft.getInstance();
      if (mc != null && mc.gameRenderer != null) {
         return mc.gameRenderer.getMainCamera().getPosition();
      }
      return (mc != null && mc.player != null) ? mc.player.position() : Vec3.ZERO;
   }

   @Override
   public double cullDistance() {
      return 128.0D;
   }

   @Override
   public void tick(ClientLevel level) {
      if (NightfallPresenceController.INSTANCE.hasActiveEntries()) {
         this.extendLife(20);
      }
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      NightfallPresenceVfxBridge.emitTick(particles);
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      this.auraChoreographer.collectRibbons(frame, ribbons);
      NightfallPresenceForm3Vfx.collectRibbons(frame, ribbons);
   }

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      this.auraChoreographer.contributeOptics(optics);
   }

   @Override
   public boolean hasWarpGeometry() {
      return this.auraChoreographer.hasWarpWork();
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      boolean drew = this.auraChoreographer.renderWarpMask(frame, ctx);
      if (this.form3Pass.renderForm3WarpMask(frame, ctx)) {
         drew = true;
      }
      return drew;
   }

   @Override
   public boolean hasAbsorption() {
      return this.form3Pass.hasEclipse();
   }

   @Override
   public boolean renderAbsorption(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      return this.form3Pass.renderAbsorption(frame, ctx);
   }

   @Override
   public boolean hasSceneModulate() {
      return NightfallShaders.presenceReady()
         && !FxCompat.shaderPackActive()
         && NightfallPresenceController.INSTANCE.hasVisibleGeometry();
   }

   @Override
   public boolean hasCustomGeometry() {
      return NightfallShaders.presenceReady()
         && (NightfallPresenceController.INSTANCE.hasVisibleGeometry()
             || this.form3Pass.hasAnyDraw()
             || this.sacredPass.hasAnyDraw()
             || NightfallDragonVfxOverlay.INSTANCE.hasActiveWork()
             || NightfallWingStormVfx.INSTANCE.hasActiveWork()
             || NightfallAtmosphereEmitter.INSTANCE.hasActiveDarkSmoke());
   }

   @Override
   public boolean isVisuallyIdle() {
      return !this.hasCustomGeometry();
   }

   /** 按帧序号构建脚下法阵、立体雕塑（分常规与 F5 近距透化批次）、贴地暗影与光影代理几何。 */
   private void ensureFrameBuilt(FxFrame frame) {
      int frameSeq = EngineManager.renderFrameSeq();
      if (this.lastBuiltFrameSeq == frameSeq) {
         return;
      }
      this.lastBuiltFrameSeq = frameSeq;
      this.normalSolidVerts = 0;
      this.normalDragonVerts = 0;
      this.normalHeatFactor = 0.0F;
      this.normalFloorLight = 0.72F;
      this.normalCombat = 0.0F;
      this.activeNormalHeadCount = 0;
      this.activeFadedCount = 0;
      this.floorDiscVerts = 0;
      this.hasForm3FloorDisc = false;
      this.shadowVerts = 0;
      this.form3Pass.resetFrame();
      this.sacredPass.resetFrame();
      this.frameHasAnyDraw = false;
      for (int i = 0; i < MAX_NORMAL_HEADS; i++) {
         this.normalHeadSlots[i].reset();
      }
      for (int i = 0; i < MAX_FADED_BATCHES; i++) {
         this.fadedBatches[i].resetHeads();
      }

      NightfallConfigSnapshot cfg = NightfallConfigSnapshot.current();
      float cfgAlpha = cfg.presenceAlpha();
      if (!cfg.rendererEnabled() || !cfg.presenceEnabled() || cfgAlpha <= 0.005F) {
         return;
      }

      Collection<NightfallPresenceController.TrackedEntry> entries = NightfallPresenceController.INSTANCE.trackedEntries();
      if (entries.isEmpty()) {
         this.frameHasAnyDraw = NightfallDragonVfxOverlay.INSTANCE.hasActiveWork()
            || NightfallWingStormVfx.INSTANCE.hasActiveWork()
            || NightfallAtmosphereEmitter.INSTANCE.hasActiveDarkSmoke();
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      int localId = (mc != null && mc.player != null) ? mc.player.getId() : Integer.MIN_VALUE;
      boolean hasNormalLightOwner = false;

      boolean writeShadowProxy = FxCompat.shaderPackActive();
      if (writeShadowProxy) {
         ShadowProxy.INSTANCE.beginRecordFrame();
      }

      // 1. 常规不透明立体件、活体龙躯与三态双翼/蚀日合批（f5Vis >= 0.99F）
      this.solidBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.dragonBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.form3Pass.beginBatch();
      int nVerts = 0;
      int nDragonVerts = 0;
      int nWingBodyVerts = 0;
      int nWingFlameVerts = 0;
      int nEclipseVerts = 0;
      int nAccretionVerts = 0;
      for (NightfallPresenceController.TrackedEntry entry : entries) {
         if (entry.player == null || entry.player.isRemoved() || !entry.player.isAlive()) {
            continue;
         }
         if (writeShadowProxy) {
            this.floorRenderer.recordShadowProxySkeleton(entry);
            this.form1Builder.recordShadowProxy(entry);
            this.form2Builder.recordShadowProxy(entry);
            this.form3Builder.recordShadowProxy(entry);
         }
         if (entry.physics.effectiveAlpha() * cfgAlpha <= 0.005F) {
            continue;
         }
         if (!entry.physics.needsNearDepthPrePass()) {
            if (!hasNormalLightOwner || entry.entityId == localId) {
               this.normalFloorLight = entry.physics.floorLight();
               this.normalCombat = Mth.clamp(entry.physics.combatSpring.value, 0.0F, 1.0F);
               hasNormalLightOwner = true;
            }
            nVerts += this.floorRenderer.appendFloorSolids(this.solidBuilder, frame, entry, cfgAlpha);
            NightfallPresenceSpecs.HeadRenderSlot headSlot =
               (this.activeNormalHeadCount < MAX_NORMAL_HEADS) ? this.normalHeadSlots[this.activeNormalHeadCount] : null;
            nVerts += this.form1Builder.appendForm1Back(this.solidBuilder, frame, entry, cfgAlpha, headSlot);
            if (headSlot != null && headSlot.active) {
               this.activeNormalHeadCount++;
            }
            this.form2Builder.appendForm2Back(
               this.solidBuilder, this.dragonBuilder, frame, entry, cfgAlpha,
               this.normalHeadSlots, this.activeNormalHeadCount, MAX_NORMAL_HEADS, this.form2Counts
            );
            nVerts += this.form2Counts.solidVerts;
            nDragonVerts += this.form2Counts.dragonVerts;
            this.activeNormalHeadCount += this.form2Counts.headsAdded;
            this.form3Builder.appendForm3Back(
               this.solidBuilder, this.dragonBuilder,
               this.form3Pass.wingBodyBuilder(), this.form3Pass.wingFlameBuilder(), this.form3Pass.eclipseBuilder(),
               frame, entry, cfgAlpha, this.normalHeadSlots, this.activeNormalHeadCount, MAX_NORMAL_HEADS, this.form3Counts
            );
            nVerts += this.form3Counts.solidVerts;
            nDragonVerts += this.form3Counts.dragonVerts;
            nWingBodyVerts += this.form3Counts.wingBodyVerts;
            nWingFlameVerts += this.form3Counts.wingFlameVerts;
            nEclipseVerts += this.form3Counts.eclipseVerts;
            nAccretionVerts += this.form3Builder.appendForm3Accretion(
               this.form3Pass.accretionBuilder(), frame, entry, cfgAlpha
            );
            this.activeNormalHeadCount += this.form3Counts.headsAdded;
         }
      }
      this.normalSolidVerts = uploadOrDiscard(this.solidBuilder, nVerts, nVerts > 0 ? (this.normalSolidVbo = ensureVbo(this.normalSolidVbo)) : null);
      this.normalDragonVerts = uploadOrDiscard(this.dragonBuilder, nDragonVerts, nDragonVerts > 0 ? (this.normalDragonVbo = ensureVbo(this.normalDragonVbo)) : null);
      this.form3Pass.finishNormalBatch(
         nWingBodyVerts, nWingFlameVerts, nEclipseVerts, nAccretionVerts, this.normalFloorLight, this.normalCombat
      );

      // 1b. 常规半透明神性光学层合批
      if (NightfallShaders.presenceSacredReady()) {
         BufferBuilder sacredBb = this.sacredPass.beginBatch();
         int nSacredVerts = 0;
         for (NightfallPresenceController.TrackedEntry entry : entries) {
            if (isAliveRenderable(entry, cfgAlpha) && !entry.physics.needsNearDepthPrePass()) {
               nSacredVerts += appendAllSacred(sacredBb, frame, entry, cfgAlpha);
            }
         }
         this.sacredPass.finishNormalBatch(nSacredVerts, this.normalFloorLight, this.normalCombat);
      }

      // 2. F5 近距透化玩家独立分批（雕塑、活体龙躯、三态双翼/蚀日与 V4 龙首合入同一两步 Depth Pre-Pass）
      for (NightfallPresenceController.TrackedEntry entry : entries) {
         if (this.activeFadedCount >= MAX_FADED_BATCHES) break;
         if (!isAliveRenderable(entry, cfgAlpha) || !entry.physics.needsNearDepthPrePass()) continue;
         FadedSolidBatch batch = this.fadedBatches[this.activeFadedCount];
         batch.resetHeads();
         this.solidBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         this.dragonBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         this.form3Pass.beginBatch();
         int fVerts = this.floorRenderer.appendFloorSolids(this.solidBuilder, frame, entry, cfgAlpha);
         NightfallPresenceSpecs.HeadRenderSlot f1Head = batch.headSlots[0];
         fVerts += this.form1Builder.appendForm1Back(this.solidBuilder, frame, entry, cfgAlpha, f1Head);
         if (f1Head.active) batch.headCount++;
         this.form2Builder.appendForm2Back(
            this.solidBuilder, this.dragonBuilder, frame, entry, cfgAlpha,
            batch.headSlots, batch.headCount, MAX_HEADS_PER_PLAYER, this.form2Counts
         );
         fVerts += this.form2Counts.solidVerts;
         int fDragonVerts = this.form2Counts.dragonVerts;
         batch.headCount += this.form2Counts.headsAdded;
         this.form3Builder.appendForm3Back(
            this.solidBuilder, this.dragonBuilder,
            this.form3Pass.wingBodyBuilder(), this.form3Pass.wingFlameBuilder(), this.form3Pass.eclipseBuilder(),
            frame, entry, cfgAlpha, batch.headSlots, batch.headCount, MAX_HEADS_PER_PLAYER, this.form3Counts
         );
         fVerts += this.form3Counts.solidVerts;
         fDragonVerts += this.form3Counts.dragonVerts;
         int fAccretionVerts = this.form3Builder.appendForm3Accretion(
            this.form3Pass.accretionBuilder(), frame, entry, cfgAlpha
         );
         batch.headCount += this.form3Counts.headsAdded;

         float pLight = entry.physics.floorLight();
         float pCombat = Mth.clamp(entry.physics.combatSpring.value, 0.0F, 1.0F);
         float pF5Vis = entry.physics.f5NearFadeVis();
         if (NightfallShaders.presenceSacredReady()) {
            BufferBuilder sacredBb = this.sacredPass.beginBatch();
            this.sacredPass.finishFadedBatch(appendAllSacred(sacredBb, frame, entry, cfgAlpha), pF5Vis, pLight, pCombat);
         }

         int uploadedSolid = uploadOrDiscard(this.solidBuilder, fVerts, fVerts > 0 ? (batch.vbo = ensureVbo(batch.vbo)) : null);
         int uploadedDragon = uploadOrDiscard(this.dragonBuilder, fDragonVerts, fDragonVerts > 0 ? (batch.dragonVbo = ensureVbo(batch.dragonVbo)) : null);
         boolean hasForm3Faded = this.form3Pass.finishFadedBatch(
            this.activeFadedCount, this.form3Counts.wingBodyVerts, this.form3Counts.wingFlameVerts,
            this.form3Counts.eclipseVerts, fAccretionVerts, pF5Vis, pLight, pCombat
         );
         if (uploadedSolid > 0 || uploadedDragon > 0 || batch.headCount > 0 || hasForm3Faded) {
            batch.vertexCount = uploadedSolid;
            batch.dragonVerts = uploadedDragon;
            batch.f5Vis = pF5Vis;
            batch.heatFactor = 0.0F;
            batch.floorLight = pLight;
            batch.combat = pCombat;
            this.activeFadedCount++;
         }
      }

      // 2b. 向水墨绸带覆盖层提交环身盘旋水墨龙云带与三态主导形态同步
      this.auraChoreographer.submitFrameHelices(frame, entries, cfgAlpha);
      NightfallPresenceForm3Vfx.submitFrameHelices(frame, entries, cfgAlpha);

      // 3. 脚下三态双龙原画盘面合批
      this.floorDiscBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
      int dVerts = 0;
      for (NightfallPresenceController.TrackedEntry entry : entries) {
         if (!isAliveRenderable(entry, cfgAlpha)) continue;
         if (entry.physics.finalFormWeight() > 0.02F) this.hasForm3FloorDisc = true;
         dVerts += this.floorRenderer.appendFloorHaloDiscs(this.floorDiscBuilder, frame, entry, cfgAlpha);
      }
      this.floorDiscVerts = uploadOrDiscard(this.floorDiscBuilder, dVerts, dVerts > 0 ? (this.floorDiscVbo = ensureVbo(this.floorDiscVbo)) : null);

      // 4. 无光影 Stage 1b 贴地动态暗影合批
      if (!writeShadowProxy) {
         this.shadowBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
         int sVerts = 0;
         for (NightfallPresenceController.TrackedEntry entry : entries) {
            if (isAliveRenderable(entry, cfgAlpha)) {
               sVerts += this.floorRenderer.appendGroundShadowQuad(this.shadowBuilder, frame, entry, cfgAlpha);
            }
         }
         this.shadowVerts = uploadOrDiscard(this.shadowBuilder, sVerts, sVerts > 0 ? (this.shadowVbo = ensureVbo(this.shadowVbo)) : null);
      } else {
         ShadowProxy.INSTANCE.commitAndSwap();
      }

      this.frameHasAnyDraw = this.normalSolidVerts > 0
         || this.normalDragonVerts > 0
         || this.activeNormalHeadCount > 0
         || this.activeFadedCount > 0
         || this.floorDiscVerts > 0
         || this.shadowVerts > 0
         || this.form3Pass.hasAnyDraw()
         || this.sacredPass.hasAnyDraw()
         || NightfallDragonVfxOverlay.INSTANCE.hasActiveWork()
         || NightfallWingStormVfx.INSTANCE.hasActiveWork()
         || NightfallAtmosphereEmitter.INSTANCE.hasActiveDarkSmoke();
   }

   @Override
   public boolean renderSceneModulate(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance floorShd = NightfallShaders.presenceFloor;
      if (floorShd == null) {
         return false;
      }
      this.ensureFrameBuilt(frame);
      if (this.shadowVerts <= 0 || this.shadowVbo == null) {
         return false;
      }

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      int haloTex = NightfallShaders.presenceDragonHaloTexId();
      int form3FloorTex = NightfallShaders.presenceForm3FloorTexId();
      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, haloTex);
      floorShd.setSampler("Sampler0", ctx.depthTex());
      floorShd.setSampler("Sampler1", haloTex);
      if (form3FloorTex > 0) {
         RenderSystem.setShaderTexture(2, form3FloorTex);
         floorShd.setSampler("Sampler2", form3FloorTex);
      } else {
         floorShd.setSampler("Sampler2", haloTex);
      }
      bindFrameUniforms(floorShd, frame, ctx);
      floorShd.safeGetUniform("FloorMeta").set(2.0F, 1.0F, ctx.noise3dTex() > 0 ? 1.0F : 0.0F, 1.0F);
      floorShd.safeGetUniform("FloorExtra").set(0.0F, 0.0F, 0.0F, 0.0F);

      this.shadowVbo.bind();
      floorShd.apply();
      try {
         // 在 shader.apply() 后显式锁定单 Pass 硬件明暗同混方程（out = dst * (srcRGB + srcA)）
         RenderSystem.enableBlend();
         GL14.glBlendFuncSeparate(GL11.GL_DST_COLOR, GL11.GL_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
         EnginePipeline.bindNoise3D(floorShd.getId(), ctx.noise3dTex());
         this.shadowVbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         GlGuard.syncBlendCache();
         floorShd.clear();
         VertexBuffer.unbind();
      }
      return true;
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance solidShd = NightfallShaders.presenceSolid;
      ShaderInstance floorShd = NightfallShaders.presenceFloor;
      if (solidShd == null || floorShd == null) {
         return false;
      }
      this.ensureFrameBuilt(frame);
      if (!this.frameHasAnyDraw) {
         return false;
      }

      ShaderInstance dragonBodyShd = NightfallShaders.dragonBody;
      boolean drew = false;
      int scaleTex = NightfallShaders.vfxDragonScaleTexId();
      int haloTex = NightfallShaders.presenceDragonHaloTexId();
      boolean hasNoise = ctx.noise3dTex() > 0;

      try {
         // 1. 先绘制贴地双龙原画盘面（Body 预乘压底 + 线稿）
         if (haloTex > 0 && this.floorDiscVerts > 0 && this.floorDiscVbo != null) {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            GlGuard.syncBlendCache();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
            drawFloorDiscPass(floorShd, this.floorDiscVbo, frame, ctx, haloTex, 0.0F, 1.0F, hasNoise, this.hasForm3FloorDisc);
            drew = true;
         }

         // 2. 常规不透明 3D 雕塑件（单趟写共享 D24 + Body）
         if (this.normalSolidVerts > 0 && this.normalSolidVbo != null) {
            applySolidGlState(false, true, ctx.hasGeoDepth());
            drawSolidPass(
               solidShd, this.normalSolidVbo, frame, ctx, scaleTex,
               1.0F, this.normalHeatFactor, this.normalFloorLight, this.normalCombat, hasNoise, false
            );
            drew = true;
         }

         // 2b. 常态不透明 D1 活体双神龙躯（同批支持紫渊/熔金双形态，写共享 D24）
         if (this.normalDragonVerts > 0 && this.normalDragonVbo != null && dragonBodyShd != null) {
            drawDragonSpinePass(dragonBodyShd, this.normalDragonVbo, frame, ctx, 1.0F, 1.0F, true, false, ctx.hasGeoDepth());
            drew = true;
         }

         // 2c. 常态不透明 V4 雕塑魔龙首（静态 VBO，与常规雕塑共写 D24）
         for (int i = 0; i < this.activeNormalHeadCount; i++) {
            NightfallPresenceSpecs.HeadRenderSlot hs = this.normalHeadSlots[i];
            if (hs.active && NightfallDragonHeadMesh.INSTANCE.renderPresenceBody(
               hs.skullMat, hs.jawMat, hs.toSpineStyle(1.0F), false, true, frame, ctx
            )) {
               drew = true;
            }
         }

         // 2d. 常态不透明三态巨翼实体与死黑蚀日扁球（写入共享 D24 与极暗底）
         if (this.form3Pass.renderNormalOpaqueBody(frame, ctx)) {
            drew = true;
         }

         // 3. F5 近距透化玩家：雕塑、活体龙躯、三态双翼/蚀日与 V4 龙首合并在同一两步 Depth Pre-Pass 中
         for (int i = 0; i < this.activeFadedCount; i++) {
            FadedSolidBatch batch = this.fadedBatches[i];
            setNearVisibility(dragonBodyShd, batch.f5Vis);
            boolean hasSolid = batch.vertexCount > 0 && batch.vbo != null;
            boolean hasDragon = batch.dragonVerts > 0 && batch.dragonVbo != null && dragonBodyShd != null;
            boolean hasHeads = batch.headCount > 0;
            boolean hasForm3 = this.form3Pass.hasFadedSlot(i);
            if (!hasSolid && !hasDragon && !hasHeads && !hasForm3) {
               continue;
            }
            if (ctx.hasGeoDepth()) {
               // Pass A：将同玩家的动态雕塑、活体龙躯、三态双翼/蚀日与静态龙首最前表层一并写入共享 D24
               if (hasSolid) {
                  applySolidGlState(true, true, true);
                  drawSolidPass(
                     solidShd, batch.vbo, frame, ctx, scaleTex,
                     batch.f5Vis, batch.heatFactor, batch.floorLight, batch.combat, hasNoise, true
                  );
               }
               if (hasDragon) {
                  drawDragonSpinePass(dragonBodyShd, batch.dragonVbo, frame, ctx, 1.0F, 1.0F, true, true, true);
               }
               for (int h = 0; h < batch.headCount; h++) {
                  NightfallPresenceSpecs.HeadRenderSlot hs = batch.headSlots[h];
                  if (hs.active) {
                     NightfallDragonHeadMesh.INSTANCE.renderPresenceBody(
                        hs.skullMat, hs.jawMat, hs.toSpineStyle(1.0F), true, true, frame, ctx
                     );
                  }
               }
               if (hasForm3) {
                  this.form3Pass.renderFadedDepthPrePass(i, frame, ctx);
               }
            }

            // Pass B：按 GL_LEQUAL 仅对最前可见表层输出平滑预乘透化
            if (hasSolid) {
               applySolidGlState(false, true, false);
               drawSolidPass(
                  solidShd, batch.vbo, frame, ctx, scaleTex,
                  batch.f5Vis, batch.heatFactor, batch.floorLight, batch.combat, hasNoise, false
               );
               drew = true;
            }
            if (hasDragon) {
               drawDragonSpinePass(dragonBodyShd, batch.dragonVbo, frame, ctx, batch.f5Vis, 1.0F, true, false, false);
               drew = true;
            }
            for (int h = 0; h < batch.headCount; h++) {
               NightfallPresenceSpecs.HeadRenderSlot hs = batch.headSlots[h];
               if (hs.active && NightfallDragonHeadMesh.INSTANCE.renderPresenceBody(
                  hs.skullMat, hs.jawMat, hs.toSpineStyle(batch.f5Vis), false, false, frame, ctx
               )) {
                  drew = true;
               }
            }
            if (hasForm3 && this.form3Pass.renderFadedOpaqueBody(i, frame, ctx)) {
               drew = true;
            }
         }

         // 3a. 三态巨翼弯月暗焰拖裙（只读共享 D24，位于全部不透明件之后）
         if (this.form3Pass.renderWingFlamesBody(frame, ctx)) {
            drew = true;
         }

         // 3b. 半透明神性光学层 Body 预乘压底（位于 3D 雕塑与双龙写完共享 D24 之后，只读深度双面绘制）
         if (this.sacredPass.renderBody(frame, ctx)) {
            drew = true;
         }

         // 4. 挂载永夜引擎水墨暗烟、龙气绸带与风暴层 Body 预乘通道（按帧序号去重避免与沙盒重复绘制）
         if (NightfallAtmosphereEmitter.INSTANCE.renderDarkSmokeCustom(frame, ctx)) drew = true;
         if (NightfallDragonVfxOverlay.INSTANCE.renderBody(frame, ctx)) drew = true;
         if (NightfallWingStormVfx.INSTANCE.renderBody(frame, ctx)) drew = true;
      } finally {
         setNearVisibility(dragonBodyShd, 1.0F);
         NightfallPresenceForm3Pass.resetWingUniformDefaults(NightfallShaders.dragonWing);
         RenderSystem.colorMask(true, true, true, true);
         RenderSystem.depthMask(false);
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance hdrShd = NightfallShaders.presenceHdr;
      ShaderInstance floorShd = NightfallShaders.presenceFloor;
      if (hdrShd == null || floorShd == null) {
         return false;
      }
      this.ensureFrameBuilt(frame);
      if (!this.frameHasAnyDraw) {
         return false;
      }

      ShaderInstance dragonHdrShd = NightfallShaders.dragonHdr;
      boolean drew = false;
      int haloTex = NightfallShaders.presenceDragonHaloTexId();
      boolean hasNoise = ctx.noise3dTex() > 0;

      try {
         // 1. 脚下双龙法阵焦点流芒（读共享 D24 让上方 3D 黑曜石弧与三爪座遮挡下方光阵）
         if (haloTex > 0 && this.floorDiscVerts > 0 && this.floorDiscVbo != null) {
            if (ctx.hasGeoDepth()) {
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
            drawFloorDiscPass(floorShd, this.floorDiscVbo, frame, ctx, haloTex, 1.0F, 1.05F, hasNoise, this.hasForm3FloorDisc);
            drew = true;
         }

         // 2. 立体雕塑 HDR 焦点高光（读共享 D24 自遮挡，F5 近距批次自动按 vis^2 压制）
         if (this.normalSolidVerts > 0 && this.normalSolidVbo != null) {
            applySolidGlState(false, false, false);
            drawSolidPass(
               hdrShd, this.normalSolidVbo, frame, ctx, 0,
               1.0F, this.normalHeatFactor, this.normalFloorLight, this.normalCombat, hasNoise, false
            );
            drew = true;
         }

         if (this.normalDragonVerts > 0 && this.normalDragonVbo != null && dragonHdrShd != null) {
            drawDragonSpinePass(dragonHdrShd, this.normalDragonVbo, frame, ctx, 1.0F, 0.96F, false, false, false);
            drew = true;
         }

         for (int i = 0; i < this.activeFadedCount; i++) {
            FadedSolidBatch batch = this.fadedBatches[i];
            setNearVisibility(dragonHdrShd, batch.f5Vis);
            if (batch.vertexCount > 0 && batch.vbo != null) {
               applySolidGlState(false, false, false);
               drawSolidPass(
                  hdrShd, batch.vbo, frame, ctx, 0,
                  batch.f5Vis, batch.heatFactor, batch.floorLight, batch.combat, hasNoise, false
               );
               drew = true;
            }
            if (batch.dragonVerts > 0 && batch.dragonVbo != null && dragonHdrShd != null) {
               drawDragonSpinePass(dragonHdrShd, batch.dragonVbo, frame, ctx, batch.f5Vis, 0.96F, false, false, false);
               drew = true;
            }
            for (int h = 0; h < batch.headCount; h++) {
               NightfallPresenceSpecs.HeadRenderSlot hs = batch.headSlots[h];
               if (hs.active && NightfallDragonHeadMesh.INSTANCE.renderHdr(
                  hs.skullMat, hs.jawMat, hs.toSpineStyle(batch.f5Vis), 0.92F, frame, ctx
               )) {
                  drew = true;
               }
            }
         }

         setNearVisibility(dragonHdrShd, 1.0F);
         for (int i = 0; i < this.activeNormalHeadCount; i++) {
            NightfallPresenceSpecs.HeadRenderSlot hs = this.normalHeadSlots[i];
            if (hs.active && NightfallDragonHeadMesh.INSTANCE.renderHdr(
               hs.skullMat, hs.jawMat, hs.toSpineStyle(1.0F), 0.92F, frame, ctx
            )) {
               drew = true;
            }
         }

         // 2a. 三态巨翼主体与弯月暗焰裙 HDR 通道（离开恢复 NearVisibility=1.0F）
         if (this.form3Pass.renderHdr(frame, ctx)) {
            drew = true;
         }

         // 2b. 半透明神性光学层 HDR 加法辉光（只读共享 D24，F5 近距透化由着色器按 vis^2 衰减）
         if (this.sacredPass.renderHdr(frame, ctx)) {
            drew = true;
         }

         // 3. 挂载永夜引擎水墨流光绸带、古龙气环、3D 雷电弧与风暴层 HDR 通道（按帧序号去重）
         if (NightfallDragonVfxOverlay.INSTANCE.renderHdr(frame, ctx)) drew = true;
         if (NightfallWingStormVfx.INSTANCE.renderHdr(frame, ctx)) drew = true;
      } finally {
         setNearVisibility(dragonHdrShd, 1.0F);
         NightfallPresenceForm3Pass.resetWingUniformDefaults(NightfallShaders.dragonWingHdr);
         RenderSystem.depthMask(false);
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
      return drew;
   }

   private static boolean isAliveRenderable(NightfallPresenceController.TrackedEntry entry, float cfgAlpha) {
      return entry.player != null && !entry.player.isRemoved() && entry.player.isAlive()
         && entry.physics.effectiveAlpha() * cfgAlpha > 0.005F;
   }

   private int appendAllSacred(BufferBuilder bb, FxFrame frame, NightfallPresenceController.TrackedEntry entry, float cfgAlpha) {
      return this.floorRenderer.appendFloorSacred(bb, frame, entry, cfgAlpha)
         + this.form1Builder.appendForm1Sacred(bb, frame, entry, cfgAlpha)
         + this.form2Builder.appendForm2Sacred(bb, frame, entry, cfgAlpha)
         + this.form3Builder.appendForm3Sacred(bb, frame, entry, cfgAlpha);
   }

   private static void applySolidGlState(boolean depthPrePass, boolean bodyPass, boolean writeDepth) {
      applyMeshGlState(depthPrePass, bodyPass, writeDepth, true, true);
   }

   private static void applyMeshGlState(boolean depthPrePass, boolean bodyPass, boolean writeDepth, boolean cull, boolean hasDepth) {
      if (depthPrePass) {
         RenderSystem.colorMask(false, false, false, false);
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LESS);
         RenderSystem.depthMask(true);
         if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
         RenderSystem.disableBlend();
         return;
      }
      RenderSystem.colorMask(true, true, true, bodyPass);
      if (hasDepth) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(bodyPass && writeDepth);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      if (cull) RenderSystem.enableCull(); else RenderSystem.disableCull();
      GlGuard.syncBlendCache();
      RenderSystem.enableBlend();
      if (bodyPass) {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      } else {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);
      }
   }

   // 龙首和脊线共用 D1 着色器，离开近距批次时恢复常规可见度。
   private static void setNearVisibility(ShaderInstance shader, float visibility) {
      if (shader != null) {
         shader.safeGetUniform("NearVisibility").set(visibility);
      }
   }

   private static void bindFrameUniforms(ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (shader.MODEL_VIEW_MATRIX != null) shader.MODEL_VIEW_MATRIX.set(frame.view);
      if (shader.PROJECTION_MATRIX != null) shader.PROJECTION_MATRIX.set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("StTime").set(frame.time);
   }

   private static void drawFloorDiscPass(
      ShaderInstance shader, VertexBuffer vbo, FxFrame frame, EnginePipeline.RenderContext ctx,
      int haloTex, float mode, float hdrGain, boolean hasNoise, boolean hasForm3Floor
   ) {
      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, haloTex);
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", haloTex);
      int form3FloorTex = NightfallShaders.presenceForm3FloorTexId();
      if (form3FloorTex > 0) {
         RenderSystem.setShaderTexture(2, form3FloorTex);
         shader.setSampler("Sampler2", form3FloorTex);
      }
      bindFrameUniforms(shader, frame, ctx);
      shader.safeGetUniform("FloorMeta").set(mode, 1.0F, hasNoise ? 1.0F : 0.0F, hdrGain);
      shader.safeGetUniform("FloorExtra").set((hasForm3Floor && form3FloorTex > 0) ? 1.0F : 0.0F, 0.0F, 0.0F, 0.0F);

      vbo.bind();
      shader.apply();
      try {
         // shader.apply 会按 JSON 混合配置改写混合状态，HDR 模式下显式恢复加法并锁 Alpha
         if (mode > 0.5F && mode < 1.5F) {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);
         }
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private static void drawSolidPass(
      ShaderInstance shader, VertexBuffer vbo, FxFrame frame, EnginePipeline.RenderContext ctx,
      int scaleTex, float f5Vis, float heatFactor, float floorLight, float combat, boolean hasNoise, boolean depthPrePass
   ) {
      RenderSystem.setShaderTexture(0, ctx.depthTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      if (scaleTex > 0) {
         RenderSystem.setShaderTexture(1, scaleTex);
         shader.setSampler("Sampler1", scaleTex);
      }
      bindFrameUniforms(shader, frame, ctx);
      shader.safeGetUniform("LocalMat").set(IDENTITY);
      shader.safeGetUniform("PresenceMeta").set(1.0F, f5Vis, heatFactor, hasNoise ? 1.0F : 0.0F);
      shader.safeGetUniform("LightMeta").set(Mth.lerp(floorLight, 0.42F, 1.0F), 1.0F, depthPrePass ? 1.0F : 0.0F, combat);

      vbo.bind();
      shader.apply();
      try {
         if (depthPrePass) {
            RenderSystem.disableBlend();
         }
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private static void drawDragonSpinePass(
      ShaderInstance shader, VertexBuffer vbo, FxFrame frame, EnginePipeline.RenderContext ctx,
      float alphaScale, float gain, boolean bodyPass, boolean depthPrePass, boolean writeDepth
   ) {
      applyMeshGlState(depthPrePass, bodyPass, writeDepth, false, ctx.hasGeoDepth());
      bindFrameUniforms(shader, frame, ctx);
      shader.safeGetUniform("LocalMat").set(IDENTITY);
      // DragonMeta.y = -1.0 使着色器读取每顶点 vColor.g，实现同批次双龙一紫一古金分离
      shader.safeGetUniform("DragonMeta").set(alphaScale, -1.0F, gain, ctx.noise3dTex() > 0 ? 1.0F : 0.0F);
      shader.safeGetUniform("HeadState").set(0.0F, 0.0F, 0.0F, depthPrePass ? 1.0F : 0.0F);
      shader.setSampler("Sampler0", ctx.depthTex());
      int flameTexId = NightfallShaders.vfxInkFlameTexId();
      if (flameTexId > 0) shader.setSampler("Sampler1", flameTexId);
      int scaleTexId = NightfallShaders.vfxDragonScaleTexId();
      if (scaleTexId > 0) shader.setSampler("Sampler2", scaleTexId);

      vbo.bind();
      shader.apply();
      try {
         if (depthPrePass) RenderSystem.disableBlend();
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         RenderSystem.colorMask(true, true, true, bodyPass);
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private static int uploadOrDiscard(BufferBuilder builder, int vertexCount, @Nullable VertexBuffer vbo) {
      BufferBuilder.RenderedBuffer rendered = builder.endOrDiscardIfEmpty();
      if (rendered == null) return 0;
      if (vbo == null || vertexCount != rendered.drawState().vertexCount()) {
         rendered.release();
         throw new IllegalStateException("常驻奇观顶点计数与批次不一致");
      }
      vbo.bind();
      try {
         vbo.upload(rendered);
      } finally {
         VertexBuffer.unbind();
      }
      return vertexCount;
   }

   private static VertexBuffer ensureVbo(@Nullable VertexBuffer existing) {
      return existing != null ? existing : new VertexBuffer(Usage.DYNAMIC);
   }

   /** 释放全部动态 VBO 资源（资源重载、退出世界或销毁引擎时调用）。 */
   public void destroyGpu() {
      this.normalSolidVbo = closeVbo(this.normalSolidVbo);
      this.normalDragonVbo = closeVbo(this.normalDragonVbo);
      for (FadedSolidBatch batch : this.fadedBatches) {
         batch.vbo = closeVbo(batch.vbo);
         batch.dragonVbo = closeVbo(batch.dragonVbo);
         batch.vertexCount = 0;
         batch.dragonVerts = 0;
         batch.resetHeads();
      }
      this.floorDiscVbo = closeVbo(this.floorDiscVbo);
      this.shadowVbo = closeVbo(this.shadowVbo);
      this.form3Pass.destroyGpu();
      this.sacredPass.destroyGpu();
      this.auraChoreographer.destroyGpu();
      this.normalSolidVerts = 0;
      this.normalDragonVerts = 0;
      this.activeNormalHeadCount = 0;
      this.activeFadedCount = 0;
      this.floorDiscVerts = 0;
      this.hasForm3FloorDisc = false;
      this.shadowVerts = 0;
      this.frameHasAnyDraw = false;
      this.lastBuiltFrameSeq = Integer.MIN_VALUE;
   }

   @Nullable
   private static VertexBuffer closeVbo(@Nullable VertexBuffer vbo) {
      if (vbo != null) vbo.close();
      return null;
   }

   @Override
   public void onRemoved() {
      this.destroyGpu();
      NightfallPresenceController.INSTANCE.onLiveFxRemoved(this);
   }
}
