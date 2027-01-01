package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.EngineEffect;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePass;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxGeometry;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 永夜引擎 D1/D3 基础设施渲染宿主与调试压测沙盒（挂载于 {@link EngineManager}）。
 * <p>
 * 负责驱动全局 {@link NightfallFractureBlocks}、{@link NightfallCraterParallaxPass}、
 * {@link NightfallImpactWaves}、{@link NightfallAtmosphereEmitter} 以及
 * {@code /nightfall debug test spine|wing|fracture} 沙盒实例在标准管线与 Iris 光影回退下的渲染。
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class NightfallEngineSandboxFx extends EngineEffect {
   public static final NightfallEngineSandboxFx HOST = new NightfallEngineSandboxFx();

   private static final int SPINE_DEMO_SEGMENTS = 36;
   private static final Matrix4f IDENTITY = new Matrix4f().identity();
   private static boolean registeredInManager;

   // 沙盒测试状态（默认关闭）
   private boolean spineDemoActive;
   private Vec3 spineDemoOrigin = Vec3.ZERO;
   private float spineDemoForm = 1.0F;
   private boolean spineDemoSurge;

   private boolean wingDemoActive;
   private Vec3 wingDemoOrigin = Vec3.ZERO;
   private float wingDemoYawRad;
   private float wingDemoForm = 1.0F;
   private float wingDemoClearance = 1.0F;
   private boolean wingDemoSurge;

   // 可复用构建器与动态 VBO（左右龙翼分离存储以便同时保留两侧实时锚点供粒子与热浪使用）
   private final DraconicSpineBuilder spineBuilder = new DraconicSpineBuilder();
   private final DraconicWingMesh leftWingMesh = new DraconicWingMesh();
   private final DraconicWingMesh rightWingMesh = new DraconicWingMesh();
   private final Vec3[] spinePoints = new Vec3[SPINE_DEMO_SEGMENTS];
   private final BufferBuilder spineBuffer = new BufferBuilder(524288);
   private final BufferBuilder wingBuffer = new BufferBuilder(524288);
   @Nullable private VertexBuffer spineVbo;
   @Nullable private VertexBuffer spineFlameVbo;
   @Nullable private VertexBuffer wingVbo;
   @Nullable private VertexBuffer wingFlameVbo;
   private int spineVerts;
   private int spineFlameVerts;
   private int wingVerts;
   private int wingFlameVerts;
   private int builtFrameSeq = -1;
   @Nullable private Vec3 lastAnchorCamPos;
   private float lastWingFlapPhase;

   private final Vector3f tmpUp = new Vector3f(0.0F, 1.0F, 0.0F);
   private final Vector3f tmpRight = new Vector3f(1.0F, 0.0F, 0.0F);
   private final Vector3f tmpBack = new Vector3f(0.0F, 0.0F, 1.0F);

   private NightfallEngineSandboxFx() {
      super(Integer.MAX_VALUE / 2);
      this.bindSustained(-1, 0, 0);
      for (int i = 0; i < SPINE_DEMO_SEGMENTS; i++) {
         this.spinePoints[i] = Vec3.ZERO;
      }
   }

   public static boolean hasAnyActiveWork() {
      return !NightfallFractureBlocks.INSTANCE.isEmpty()
         || !NightfallCraterParallaxPass.INSTANCE.isEmpty()
         || NightfallImpactWaves.INSTANCE.hasActiveWork()
         || NightfallAtmosphereEmitter.INSTANCE.hasActiveDarkSmoke()
         || NightfallDragonVfxOverlay.INSTANCE.hasActiveWork()
         || NightfallWingStormVfx.INSTANCE.hasActiveWork()
         || HOST.spineDemoActive
         || HOST.wingDemoActive;
   }

   /** 若存在活跃翻块、陨坑、冲击波、暗烟或沙盒实例，确保宿主已挂载至 {@link EngineManager}。 */
   public static void ensureMountedIfActive() {
      if (!hasAnyActiveWork()) {
         return;
      }
      if (!registeredInManager || EngineManager.findActive(NightfallEngineSandboxFx.class) == null) {
         registeredInManager = true;
         EngineManager.add(HOST);
      }
   }

   public void startSpineDemo(Vec3 origin, float formState01, boolean surge) {
      this.spineDemoActive = true;
      this.spineDemoOrigin = origin;
      this.spineDemoForm = Mth.clamp(formState01, 0.0F, 1.0F);
      this.spineDemoSurge = surge;
      ensureMountedIfActive();
   }

   public void stopSpineDemo() {
      this.spineDemoActive = false;
      this.spineDemoSurge = false;
      this.spineVerts = 0;
   }

   public void startWingDemo(Vec3 origin, float yawRad, float formState01, float clearance01, boolean surge) {
      this.wingDemoActive = true;
      this.wingDemoOrigin = origin;
      this.wingDemoYawRad = yawRad;
      this.wingDemoForm = Mth.clamp(formState01, 0.0F, 1.0F);
      this.wingDemoClearance = Mth.clamp(clearance01, 0.35F, 1.0F);
      this.wingDemoSurge = surge;
      ensureMountedIfActive();
   }

   public void stopWingDemo() {
      this.wingDemoActive = false;
      this.wingDemoSurge = false;
      this.wingVerts = 0;
   }

   public void clearAll() {
      this.spineDemoActive = false;
      this.spineDemoSurge = false;
      this.wingDemoActive = false;
      this.wingDemoSurge = false;
      this.spineVerts = 0;
      this.wingVerts = 0;
      this.lastAnchorCamPos = null;
      NightfallFractureBlocks.INSTANCE.clear();
      NightfallCraterParallaxPass.INSTANCE.clear();
      NightfallImpactWaves.INSTANCE.clear();
      NightfallAtmosphereEmitter.INSTANCE.clear();
      NightfallDragonVfxOverlay.INSTANCE.clear();
      NightfallWingStormVfx.INSTANCE.clear();
      this.releaseVbos();
   }

   public String sandboxSummary() {
      StringBuilder sb = new StringBuilder(64);
      if (this.spineDemoActive) {
         sb.append("spine(f=").append(String.format(java.util.Locale.ROOT, "%.1f", this.spineDemoForm));
         if (this.spineDemoSurge) sb.append(",surge");
         sb.append(')');
      }
      if (this.wingDemoActive) {
         if (sb.length() > 0) sb.append('+');
         sb.append("wing(f=").append(String.format(java.util.Locale.ROOT, "%.1f", this.wingDemoForm))
            .append(",c=").append(String.format(java.util.Locale.ROOT, "%.2f", this.wingDemoClearance));
         if (this.wingDemoSurge) sb.append(",surge");
         sb.append(')');
      }
      return sb.length() == 0 ? "idle" : sb.toString();
   }

   @Override
   public Vec3 focus() {
      Minecraft mc = Minecraft.getInstance();
      if (mc != null && mc.player != null) {
         return mc.player.position();
      }
      return this.spineDemoActive ? this.spineDemoOrigin : this.wingDemoOrigin;
   }

   @Override
   public double cullDistance() {
      return 320.0;
   }

   @Override
   public boolean isVisuallyIdle() {
      return !hasAnyActiveWork();
   }

   @Override
   public boolean hasBody() {
      return NightfallImpactWaves.INSTANCE.activeWaveCount() > 0;
   }

   @Override
   public void renderBody(FxGeometry body, FxFrame frame) {
      NightfallImpactWaves.INSTANCE.renderBody(body, frame);
   }

   @Override
   public void renderGeometry(FxGeometry geometry, FxFrame frame) {
      NightfallImpactWaves.INSTANCE.renderGeometry(geometry, frame);
   }

   @Override
   public boolean hasCustomGeometry() {
      return this.spineDemoActive
         || this.wingDemoActive
         || !NightfallFractureBlocks.INSTANCE.isEmpty()
         || NightfallAtmosphereEmitter.INSTANCE.hasActiveDarkSmoke()
         || NightfallDragonVfxOverlay.INSTANCE.hasActiveWork()
         || NightfallWingStormVfx.INSTANCE.hasActiveWork();
   }

   @Override
   public boolean hasWarpGeometry() {
      return NightfallShaders.heatWarpReady()
         && (NightfallImpactWaves.INSTANCE.hasActiveWork() || this.spineDemoActive || this.wingDemoActive);
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.rebuildDemoMeshesIfNeeded(frame, ctx.frameCounter());
      if (this.lastAnchorCamPos != null) {
         if (this.spineDemoActive && this.spineBuilder.hasHeadAnchors()) {
            Vector3f mouth = this.spineBuilder.mouthCoreRel();
            NightfallImpactWaves.INSTANCE.submitDragonHeatWarp(
               this.lastAnchorCamPos.x + mouth.x,
               this.lastAnchorCamPos.y + mouth.y,
               this.lastAnchorCamPos.z + mouth.z,
               this.spineDemoSurge ? 1.15F : 0.78F,
               this.spineDemoSurge ? 0.96F : 0.66F,
               41
            );
            int n = this.spineBuilder.frameCount();
            int[] warpSegs = new int[]{Math.min(5, n - 1), Math.min(14, n - 1), Math.min(24, n - 1)};
            for (int k = 0; k < warpSegs.length; k++) {
               Vector3f sp = this.spineBuilder.pointAt(warpSegs[k]);
               NightfallImpactWaves.INSTANCE.submitDragonHeatWarp(
                  this.lastAnchorCamPos.x + sp.x,
                  this.lastAnchorCamPos.y + sp.y,
                  this.lastAnchorCamPos.z + sp.z,
                  this.spineDemoSurge ? 1.05F : 0.72F,
                  this.spineDemoSurge ? 0.78F : 0.50F,
                  61 + k * 23
               );
            }
         }
         if (this.wingDemoActive) {
            float downImpulse = Math.max(0.0F, Mth.cos(this.lastWingFlapPhase));
            float strength = this.wingDemoSurge ? (0.76F + downImpulse * 0.34F) : Math.max(0.32F, downImpulse * 0.78F);
            submitWingStormWarp(this.leftWingMesh, strength, this.wingDemoSurge, 17);
            submitWingStormWarp(this.rightWingMesh, strength, this.wingDemoSurge, 83);
         }
      }
      return NightfallImpactWaves.INSTANCE.renderWarpMask(frame, ctx);
   }

   private void submitWingStormWarp(DraconicWingMesh mesh, float strength, boolean surge, int seed) {
      if (this.lastAnchorCamPos == null || strength <= 0.05F) {
         return;
      }
      Vector3f tip0 = mesh.fingerTipRel(0);
      NightfallImpactWaves.INSTANCE.submitDragonHeatWarp(
         this.lastAnchorCamPos.x + tip0.x,
         this.lastAnchorCamPos.y + tip0.y,
         this.lastAnchorCamPos.z + tip0.z,
         surge ? 1.55F : 0.92F,
         strength,
         seed
      );
      if (surge) {
         Vector3f wrist = mesh.wristRel();
         Vector3f tip2 = mesh.fingerTipRel(2);
         NightfallImpactWaves.INSTANCE.submitDragonHeatWarp(
            this.lastAnchorCamPos.x + wrist.x,
            this.lastAnchorCamPos.y + wrist.y - 0.18D,
            this.lastAnchorCamPos.z + wrist.z,
            1.80F,
            strength * 0.88F,
            seed + 29
         );
         NightfallImpactWaves.INSTANCE.submitDragonHeatWarp(
            this.lastAnchorCamPos.x + tip2.x,
            this.lastAnchorCamPos.y + tip2.y - 0.12D,
            this.lastAnchorCamPos.z + tip2.z,
            1.35F,
            strength * 0.80F,
            seed + 53
         );
      }
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      NightfallCraterParallaxPass.INSTANCE.emitAmbientParticles(particles);
      if (this.lastAnchorCamPos == null) {
         return;
      }
      if (this.spineDemoActive && this.spineBuilder.frameCount() >= 2) {
         NightfallAtmosphereEmitter.INSTANCE.emitDragonSpineAtmosphere(
            this.spineBuilder, this.lastAnchorCamPos, this.spineDemoForm, this.spineDemoSurge, 1, particles
         );
         NightfallDragonVfxOverlay.INSTANCE.emitDragonSpineVfxTick(
            this.spineBuilder, this.lastAnchorCamPos, this.spineDemoForm, this.spineDemoSurge, 1
         );
      }
      if (this.wingDemoActive) {
         float downL = Math.max(0.0F, Mth.cos(this.lastWingFlapPhase));
         float downR = Math.max(0.0F, Mth.cos(this.lastWingFlapPhase + 0.14F));
         NightfallAtmosphereEmitter.INSTANCE.emitDragonWingAtmosphere(
            this.leftWingMesh, this.lastAnchorCamPos, -1.0F, downL, this.wingDemoForm, this.wingDemoSurge, 2, particles
         );
         NightfallAtmosphereEmitter.INSTANCE.emitDragonWingAtmosphere(
            this.rightWingMesh, this.lastAnchorCamPos, 1.0F, downR, this.wingDemoForm, this.wingDemoSurge, 2, particles
         );
         NightfallDragonVfxOverlay.INSTANCE.emitDragonWingVfxTick(
            this.leftWingMesh, this.lastAnchorCamPos, -1.0F, downL, this.wingDemoForm, this.wingDemoSurge, 2
         );
         NightfallDragonVfxOverlay.INSTANCE.emitDragonWingVfxTick(
            this.rightWingMesh, this.lastAnchorCamPos, 1.0F, downR, this.wingDemoForm, this.wingDemoSurge, 2
         );
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      if (this.spineDemoActive) {
         NightfallAtmosphereEmitter.INSTANCE.collectDragonSpineRibbons(frame, ribbons, this.spineDemoForm, this.spineDemoSurge, 1);
      }
      if (this.wingDemoActive) {
         float downL = Math.max(0.0F, Mth.cos(this.lastWingFlapPhase));
         float downR = Math.max(0.0F, Mth.cos(this.lastWingFlapPhase + 0.14F));
         NightfallAtmosphereEmitter.INSTANCE.collectDragonWingRibbons(frame, ribbons, -1.0F, downL, this.wingDemoForm, this.wingDemoSurge, 2);
         NightfallAtmosphereEmitter.INSTANCE.collectDragonWingRibbons(frame, ribbons, 1.0F, downR, this.wingDemoForm, this.wingDemoSurge, 2);
      }
   }

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      boolean dragonActive = this.spineDemoActive || this.wingDemoActive;
      float dragonForm = this.spineDemoActive ? this.spineDemoForm : this.wingDemoForm;
      boolean dragonSurge = (this.spineDemoActive && this.spineDemoSurge) || (this.wingDemoActive && this.wingDemoSurge);
      NightfallImpactWaves.INSTANCE.contributeOptics(frame, optics, dragonActive, dragonForm, dragonSurge);
   }

   @Override
   public void onRemoved() {
      registeredInManager = false;
      this.releaseVbos();
   }

   private void releaseVbos() {
      if (this.spineVbo != null) {
         this.spineVbo.close();
         this.spineVbo = null;
      }
      if (this.spineFlameVbo != null) {
         this.spineFlameVbo.close();
         this.spineFlameVbo = null;
      }
      if (this.wingVbo != null) {
         this.wingVbo.close();
         this.wingVbo = null;
      }
      if (this.wingFlameVbo != null) {
         this.wingFlameVbo.close();
         this.wingFlameVbo = null;
      }
      this.spineVerts = 0;
      this.spineFlameVerts = 0;
      this.wingVerts = 0;
      this.wingFlameVerts = 0;
   }

   private void rebuildDemoMeshesIfNeeded(FxFrame frame, int frameSeq) {
      if (this.builtFrameSeq == frameSeq) {
         return;
      }
      this.builtFrameSeq = frameSeq;
      this.lastAnchorCamPos = frame.camera;
      this.spineVerts = 0;
      this.spineFlameVerts = 0;
      this.wingVerts = 0;
      this.wingFlameVerts = 0;
      NightfallDragonVfxOverlay.INSTANCE.beginFrameSubmissions(frameSeq);

      if (this.spineDemoActive) {
         buildSpineDemoPoints(frame.time);
         if (this.spineBuilder.computeFrames(this.spinePoints, SPINE_DEMO_SEGMENTS, frame.camera, this.tmpUp.set(0.0F, 1.0F, 0.0F), null)) {
            DraconicSpineBuilder.SpineStyle style = DraconicSpineBuilder.SpineStyle.defaultDragon(this.spineDemoForm, 1.0F, 41, this.spineDemoSurge);
            DraconicSpineBuilder.RadiusProfile prof = u -> DraconicSpineBuilder.standardDragonRadius(u, 0.34F);
            NightfallDragonVfxOverlay.INSTANCE.submitDragonSpineHelices(this.spineBuilder, prof, this.spineDemoForm, this.spineDemoSurge, frame.time);
            this.spineBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
            try {
               this.spineVerts = this.spineBuilder.emitSweptMesh(this.spineBuffer, prof, style, frame.time);
            } finally {
               BufferBuilder.RenderedBuffer rendered = this.spineBuffer.endOrDiscardIfEmpty();
               if (rendered != null && this.spineVerts > 0) {
                  if (this.spineVbo == null) {
                     this.spineVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
                  }
                  this.spineVbo.bind();
                  this.spineVbo.upload(rendered);
                  VertexBuffer.unbind();
               } else if (rendered != null) {
                  rendered.release();
               }
            }

            this.spineBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
            try {
               this.spineFlameVerts = this.spineBuilder.emitAuraFlameMesh(this.spineBuffer, prof, style);
            } finally {
               BufferBuilder.RenderedBuffer rendered = this.spineBuffer.endOrDiscardIfEmpty();
               if (rendered != null && this.spineFlameVerts > 0) {
                  if (this.spineFlameVbo == null) {
                     this.spineFlameVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
                  }
                  this.spineFlameVbo.bind();
                  this.spineFlameVbo.upload(rendered);
                  VertexBuffer.unbind();
               } else if (rendered != null) {
                  rendered.release();
               }
            }
         }
      }

      if (this.wingDemoActive) {
         computeWingDemoBasis();
         float flapPhase = frame.time * (this.wingDemoSurge ? 3.2F : 2.3F);
         this.lastWingFlapPhase = flapPhase;
         float energy = this.wingDemoSurge ? 1.0F : 0.84F;
         float gold = this.wingDemoForm >= 0.35F ? 0.84F : 0.0F;
         DraconicWingMesh.WingSpec leftSpec = new DraconicWingMesh.WingSpec(
            this.wingDemoOrigin, this.tmpRight, this.tmpUp, this.tmpBack,
            -1.0F, 1.72F, this.wingDemoClearance, flapPhase, 0.56F, 0.65F, 0.0F,
            this.wingDemoForm, energy, gold, 1.0F, 17
         );
         DraconicWingMesh.WingSpec rightSpec = new DraconicWingMesh.WingSpec(
            this.wingDemoOrigin, this.tmpRight, this.tmpUp, this.tmpBack,
            1.0F, 1.72F, this.wingDemoClearance, flapPhase + 0.14F, 0.56F, 0.65F, 0.0F,
            this.wingDemoForm, energy, gold, 1.0F, 83
         );

         this.wingBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         try {
            this.wingVerts += this.leftWingMesh.emitWingMesh(this.wingBuffer, leftSpec, frame.camera);
            this.wingVerts += this.rightWingMesh.emitWingMesh(this.wingBuffer, rightSpec, frame.camera);
         } finally {
            BufferBuilder.RenderedBuffer rendered = this.wingBuffer.endOrDiscardIfEmpty();
            if (rendered != null && this.wingVerts > 0) {
               if (this.wingVbo == null) {
                  this.wingVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
               }
               this.wingVbo.bind();
               this.wingVbo.upload(rendered);
               VertexBuffer.unbind();
            } else if (rendered != null) {
               rendered.release();
            }
         }

         this.wingBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         try {
            this.wingFlameVerts += this.leftWingMesh.emitWingFlameMesh(this.wingBuffer, leftSpec, frame.camera);
            this.wingFlameVerts += this.rightWingMesh.emitWingFlameMesh(this.wingBuffer, rightSpec, frame.camera);
         } finally {
            BufferBuilder.RenderedBuffer rendered = this.wingBuffer.endOrDiscardIfEmpty();
            if (rendered != null && this.wingFlameVerts > 0) {
               if (this.wingFlameVbo == null) {
                  this.wingFlameVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
               }
               this.wingFlameVbo.bind();
               this.wingFlameVbo.upload(rendered);
               VertexBuffer.unbind();
            } else if (rendered != null) {
               rendered.release();
            }
         }
      }
   }

   private void buildSpineDemoPoints(float timeSec) {
      double ox = this.spineDemoOrigin.x;
      double oy = this.spineDemoOrigin.y + 1.95D;
      double oz = this.spineDemoOrigin.z;
      for (int i = 0; i < SPINE_DEMO_SEGMENTS; i++) {
         float u = (float)i / (float)(SPINE_DEMO_SEGMENTS - 1);
         float phase = timeSec * 1.15F - u * 4.8F;
         double x = ox + Math.sin(phase) * 2.25D;
         double y = oy + Math.sin(phase * 2.0F) * 0.95D + (0.5F - u) * 1.25D;
         double z = oz + Math.cos(phase) * 1.80D;
         this.spinePoints[i] = new Vec3(x, y, z);
      }
   }

   private void computeWingDemoBasis() {
      float sy = Mth.sin(this.wingDemoYawRad);
      float cy = Mth.cos(this.wingDemoYawRad);
      this.tmpUp.set(0.0F, 1.0F, 0.0F);
      this.tmpRight.set(cy, 0.0F, sy);
      this.tmpBack.set(-sy, 0.0F, cy);
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.rebuildDemoMeshesIfNeeded(frame, ctx.frameCounter());
      boolean drew = false;

      // 1. 不透明实体通道：开启 depthMask(true) 写入共享 D24 硬件深度
      if (this.spineVerts > 0 && this.spineVbo != null && NightfallShaders.dragonBody != null) {
         drawCustomVbo(this.spineVbo, NightfallShaders.dragonBody, frame, ctx, true, true, "DragonMeta", 1.0F, this.spineDemoForm, 1.0F);
         drew = true;
      }
      if (this.spineDemoActive && this.spineBuilder.hasSculptedHead()) {
         if (this.spineBuilder.renderSculptedHeadBody(frame, ctx)) {
            drew = true;
         }
      }
      if (this.wingVerts > 0 && this.wingVbo != null && NightfallShaders.dragonWing != null) {
         drawCustomVbo(this.wingVbo, NightfallShaders.dragonWing, frame, ctx, true, true, "WingMeta", 1.0F, this.wingDemoForm, 1.0F);
         drew = true;
      }
      if (NightfallFractureBlocks.INSTANCE.renderBody(frame, ctx)) {
         drew = true;
      }
      // 2. 半透明外廓暗焰通道：只读 D24（depthMask=false），避免半透明焰片遮挡实体
      if (this.spineFlameVerts > 0 && this.spineFlameVbo != null && NightfallShaders.dragonBody != null) {
         drawCustomVbo(this.spineFlameVbo, NightfallShaders.dragonBody, frame, ctx, true, false, "DragonMeta", 1.0F, this.spineDemoForm, 1.0F);
         drew = true;
      }
      if (this.wingFlameVerts > 0 && this.wingFlameVbo != null && NightfallShaders.dragonWing != null) {
         drawCustomVbo(this.wingFlameVbo, NightfallShaders.dragonWing, frame, ctx, true, false, "WingMeta", 1.0F, this.wingDemoForm, 1.0F);
         drew = true;
      }
      if (NightfallAtmosphereEmitter.INSTANCE.renderDarkSmokeCustom(frame, ctx)) {
         drew = true;
      }
      if (NightfallDragonVfxOverlay.INSTANCE.renderBody(frame, ctx)) {
         drew = true;
      }
      if (NightfallWingStormVfx.INSTANCE.renderBody(frame, ctx)) {
         drew = true;
      }
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.rebuildDemoMeshesIfNeeded(frame, ctx.frameCounter());
      boolean drew = false;

      if (this.spineVerts > 0 && this.spineVbo != null && NightfallShaders.dragonHdr != null) {
         float gain = this.spineDemoSurge ? 1.50F : 1.28F;
         drawCustomVbo(this.spineVbo, NightfallShaders.dragonHdr, frame, ctx, false, false, "DragonMeta", 1.0F, this.spineDemoForm, gain);
         drew = true;
      }
      if (this.spineDemoActive && this.spineBuilder.hasSculptedHead()) {
         float gain = this.spineDemoSurge ? 1.50F : 1.28F;
         if (this.spineBuilder.renderSculptedHeadHdr(gain, frame, ctx)) {
            drew = true;
         }
      }
      if (this.spineFlameVerts > 0 && this.spineFlameVbo != null && NightfallShaders.dragonHdr != null) {
         float gain = this.spineDemoSurge ? 1.48F : 1.26F;
         drawCustomVbo(this.spineFlameVbo, NightfallShaders.dragonHdr, frame, ctx, false, false, "DragonMeta", 1.0F, this.spineDemoForm, gain);
         drew = true;
      }
      if (this.wingVerts > 0 && this.wingVbo != null && NightfallShaders.dragonWingHdr != null) {
         float gain = this.wingDemoSurge ? 1.45F : 1.24F;
         drawCustomVbo(this.wingVbo, NightfallShaders.dragonWingHdr, frame, ctx, false, false, "WingMeta", 1.0F, this.wingDemoForm, gain);
         drew = true;
      }
      if (this.wingFlameVerts > 0 && this.wingFlameVbo != null && NightfallShaders.dragonWingHdr != null) {
         float gain = this.wingDemoSurge ? 1.45F : 1.24F;
         drawCustomVbo(this.wingFlameVbo, NightfallShaders.dragonWingHdr, frame, ctx, false, false, "WingMeta", 1.0F, this.wingDemoForm, gain);
         drew = true;
      }
      if (NightfallFractureBlocks.INSTANCE.renderHdr(frame, ctx)) {
         drew = true;
      }
      if (NightfallDragonVfxOverlay.INSTANCE.renderHdr(frame, ctx)) {
         drew = true;
      }
      if (NightfallWingStormVfx.INSTANCE.renderHdr(frame, ctx)) {
         drew = true;
      }
      return drew;
   }

   private static void drawCustomVbo(
      VertexBuffer vbo,
      ShaderInstance shader,
      FxFrame frame,
      EnginePipeline.RenderContext ctx,
      boolean bodyPass,
      boolean writeDepth,
      String metaUniform,
      float alpha,
      float form,
      float gain
   ) {
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(writeDepth);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      GlGuard.syncBlendCache();
      RenderSystem.enableBlend();
      if (bodyPass) {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      } else {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);
      }

      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      if (shader.getUniform("LocalMat") != null) {
         shader.safeGetUniform("LocalMat").set(IDENTITY);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform(metaUniform).set(alpha, form, gain, ctx.noise3dTex() > 0 ? 1.0F : 0.0F);
      shader.setSampler("Sampler0", ctx.depthTex());
      int flameTexId = NightfallShaders.vfxInkFlameTexId();
      if (flameTexId > 0) {
         shader.setSampler("Sampler1", flameTexId);
      }
      if (shader == NightfallShaders.dragonBody || shader == NightfallShaders.dragonHdr) {
         int scaleTexId = NightfallShaders.vfxDragonScaleTexId();
         if (scaleTexId > 0) {
            shader.setSampler("Sampler2", scaleTexId);
         }
      }

      vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
   }

   @Override
   public void collectPasses(FxFrame frame, EngineQuality.Spec quality, List<EnginePass> out) {
      NightfallCraterParallaxPass.INSTANCE.collectPasses(frame, out);
   }

   /** 光影包开启时的原版双轨回退通道（在 AFTER_TRANSLUCENT_BLOCKS 提交，跳过 ShadowPass）。 */
   @SubscribeEvent
   public static void onRenderLevelStage(RenderLevelStageEvent event) {
      if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
         return;
      }
      if (!FxCompat.shaderPackActive() || FxCompat.shadowPass()) {
         return;
      }
      if (!HOST.spineDemoActive && !HOST.wingDemoActive) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.level == null) {
         return;
      }

      Vec3 cam = event.getCamera().getPosition();
      float timeSec = (mc.level.getGameTime() + event.getPartialTick()) * 0.05F;
      PoseStack poseStack = event.getPoseStack();
      MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

      if (HOST.spineDemoActive) {
         HOST.buildSpineDemoPoints(timeSec);
         if (HOST.spineBuilder.computeFrames(HOST.spinePoints, SPINE_DEMO_SEGMENTS, cam, HOST.tmpUp.set(0.0F, 1.0F, 0.0F), null)) {
            DraconicSpineBuilder.SpineStyle style = DraconicSpineBuilder.SpineStyle.defaultDragon(HOST.spineDemoForm, 1.0F, 41, HOST.spineDemoSurge);
            HOST.spineBuilder.emitVanillaFallback(buffers, poseStack, u -> DraconicSpineBuilder.standardDragonRadius(u, 0.34F), style);
         }
      }
      if (HOST.wingDemoActive) {
         HOST.computeWingDemoBasis();
         float flapPhase = timeSec * (HOST.wingDemoSurge ? 3.2F : 2.3F);
         float gold = HOST.wingDemoForm >= 0.35F ? 0.84F : 0.0F;
         DraconicWingMesh.WingSpec leftSpec = new DraconicWingMesh.WingSpec(
            HOST.wingDemoOrigin, HOST.tmpRight, HOST.tmpUp, HOST.tmpBack,
            -1.0F, 1.72F, HOST.wingDemoClearance, flapPhase, 0.56F, 0.65F, 0.0F,
            HOST.wingDemoForm, HOST.wingDemoSurge ? 1.0F : 0.84F, gold, 1.0F, 17
         );
         HOST.leftWingMesh.emitVanillaFallback(buffers, poseStack, leftSpec, cam);

         DraconicWingMesh.WingSpec rightSpec = new DraconicWingMesh.WingSpec(
            HOST.wingDemoOrigin, HOST.tmpRight, HOST.tmpUp, HOST.tmpBack,
            1.0F, 1.72F, HOST.wingDemoClearance, flapPhase + 0.14F, 0.56F, 0.65F, 0.0F,
            HOST.wingDemoForm, HOST.wingDemoSurge ? 1.0F : 0.84F, gold, 1.0F, 83
         );
         HOST.rightWingMesh.emitVanillaFallback(buffers, poseStack, rightSpec, cam);
      }
      buffers.endBatch();
   }
}
