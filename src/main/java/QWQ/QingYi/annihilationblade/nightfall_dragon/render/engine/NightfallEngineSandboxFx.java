package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.EngineEffect;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePass;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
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
import org.lwjgl.opengl.GL14;

/**
 * 永夜引擎 D1/D3 基础设施渲染宿主与调试压测沙盒（挂载于 {@link EngineManager}）。
 * <p>
 * 负责驱动全局 {@link NightfallFractureBlocks}、{@link NightfallCraterParallaxPass} 与
 * {@code /nightfall debug test spine|wing|fracture} 沙盒实例在标准管线与 Iris 光影回退下的渲染。
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class NightfallEngineSandboxFx extends EngineEffect {
   public static final NightfallEngineSandboxFx HOST = new NightfallEngineSandboxFx();

   private static final int SPINE_DEMO_SEGMENTS = 32;
   private static boolean registeredInManager;

   // 沙盒测试状态（默认关闭）
   private boolean spineDemoActive;
   private Vec3 spineDemoOrigin = Vec3.ZERO;
   private float spineDemoForm = 1.0F;

   private boolean wingDemoActive;
   private Vec3 wingDemoOrigin = Vec3.ZERO;
   private float wingDemoYawRad;
   private float wingDemoForm = 1.0F;
   private float wingDemoClearance = 1.0F;

   // 可复用构建器与动态 VBO
   private final DraconicSpineBuilder spineBuilder = new DraconicSpineBuilder();
   private final DraconicWingMesh wingMesh = new DraconicWingMesh();
   private final Vec3[] spinePoints = new Vec3[SPINE_DEMO_SEGMENTS];
   private final BufferBuilder spineBuffer = new BufferBuilder(262144);
   private final BufferBuilder wingBuffer = new BufferBuilder(262144);
   @Nullable private VertexBuffer spineVbo;
   @Nullable private VertexBuffer wingVbo;
   private int spineVerts;
   private int wingVerts;
   private int builtFrameSeq = -1;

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
         || HOST.spineDemoActive
         || HOST.wingDemoActive;
   }

   /** 若存在活跃翻块、陨坑或沙盒测试实例，确保宿主已挂载至 {@link EngineManager}。 */
   public static void ensureMountedIfActive() {
      if (!hasAnyActiveWork()) {
         return;
      }
      if (!registeredInManager || EngineManager.findActive(NightfallEngineSandboxFx.class) == null) {
         registeredInManager = true;
         EngineManager.add(HOST);
      }
   }

   public void startSpineDemo(Vec3 origin, float formState01) {
      this.spineDemoActive = true;
      this.spineDemoOrigin = origin;
      this.spineDemoForm = Mth.clamp(formState01, 0.0F, 1.0F);
      ensureMountedIfActive();
   }

   public void stopSpineDemo() {
      this.spineDemoActive = false;
      this.spineVerts = 0;
   }

   public void startWingDemo(Vec3 origin, float yawRad, float formState01, float clearance01) {
      this.wingDemoActive = true;
      this.wingDemoOrigin = origin;
      this.wingDemoYawRad = yawRad;
      this.wingDemoForm = Mth.clamp(formState01, 0.0F, 1.0F);
      this.wingDemoClearance = Mth.clamp(clearance01, 0.35F, 1.0F);
      ensureMountedIfActive();
   }

   public void stopWingDemo() {
      this.wingDemoActive = false;
      this.wingVerts = 0;
   }

   public void clearAll() {
      this.spineDemoActive = false;
      this.wingDemoActive = false;
      this.spineVerts = 0;
      this.wingVerts = 0;
      NightfallFractureBlocks.INSTANCE.clear();
      NightfallCraterParallaxPass.INSTANCE.clear();
      this.releaseVbos();
   }

   public String sandboxSummary() {
      StringBuilder sb = new StringBuilder(64);
      if (this.spineDemoActive) {
         sb.append("spine(f=").append(String.format(java.util.Locale.ROOT, "%.1f", this.spineDemoForm)).append(')');
      }
      if (this.wingDemoActive) {
         if (sb.length() > 0) sb.append('+');
         sb.append("wing(f=").append(String.format(java.util.Locale.ROOT, "%.1f", this.wingDemoForm))
            .append(",c=").append(String.format(java.util.Locale.ROOT, "%.2f", this.wingDemoClearance)).append(')');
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
   public boolean hasCustomGeometry() {
      return hasAnyActiveWork();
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
      if (this.wingVbo != null) {
         this.wingVbo.close();
         this.wingVbo = null;
      }
      this.spineVerts = 0;
      this.wingVerts = 0;
   }

   private void rebuildDemoMeshesIfNeeded(FxFrame frame, int frameSeq) {
      if (this.builtFrameSeq == frameSeq) {
         return;
      }
      this.builtFrameSeq = frameSeq;
      this.spineVerts = 0;
      this.wingVerts = 0;

      if (this.spineDemoActive) {
         buildSpineDemoPoints(frame.time);
         if (this.spineBuilder.computeFrames(this.spinePoints, SPINE_DEMO_SEGMENTS, frame.camera, this.tmpUp.set(0.0F, 1.0F, 0.0F), null)) {
            DraconicSpineBuilder.SpineStyle style = DraconicSpineBuilder.SpineStyle.defaultDragon(this.spineDemoForm, 1.0F, 41);
            this.spineBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
            try {
               this.spineVerts = this.spineBuilder.emitSweptMesh(this.spineBuffer, u -> DraconicSpineBuilder.standardDragonRadius(u, 0.28F), style);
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
         }
      }

      if (this.wingDemoActive) {
         computeWingDemoBasis();
         float flapPhase = frame.time * 2.4F;
         this.wingBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         try {
            for (int side = -1; side <= 1; side += 2) {
               DraconicWingMesh.WingSpec spec = new DraconicWingMesh.WingSpec(
                  this.wingDemoOrigin,
                  this.tmpRight, this.tmpUp, this.tmpBack,
                  (float)side,
                  1.70F,
                  this.wingDemoClearance,
                  flapPhase + (side < 0 ? 0.0F : 0.14F),
                  0.55F,
                  0.65F,
                  0.0F,
                  this.wingDemoForm,
                  0.85F,
                  this.wingDemoForm >= 0.35F ? 0.78F : 0.0F,
                  1.0F,
                  side < 0 ? 17 : 83
               );
               this.wingVerts += this.wingMesh.emitWingMesh(this.wingBuffer, spec, frame.camera);
            }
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
      }
   }

   private void buildSpineDemoPoints(float timeSec) {
      double ox = this.spineDemoOrigin.x;
      double oy = this.spineDemoOrigin.y + 1.95D;
      double oz = this.spineDemoOrigin.z;
      for (int i = 0; i < SPINE_DEMO_SEGMENTS; i++) {
         float u = (float)i / (float)(SPINE_DEMO_SEGMENTS - 1);
         float phase = timeSec * 1.15F - u * 4.8F;
         // 立体 8 字盘升巡游曲线（索引 0 为龙首领航端），验证 RMF 在攀升/俯冲拐点的无扭转标架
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

      if (this.spineVerts > 0 && this.spineVbo != null && NightfallShaders.dragonBody != null) {
         drawCustomVbo(this.spineVbo, NightfallShaders.dragonBody, frame, ctx, true, "DragonMeta", 1.0F, this.spineDemoForm, 1.0F);
         drew = true;
      }
      if (this.wingVerts > 0 && this.wingVbo != null && NightfallShaders.dragonWing != null) {
         drawCustomVbo(this.wingVbo, NightfallShaders.dragonWing, frame, ctx, true, "WingMeta", 1.0F, this.wingDemoForm, 1.0F);
         drew = true;
      }
      if (NightfallFractureBlocks.INSTANCE.renderBody(frame, ctx)) {
         drew = true;
      }
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.rebuildDemoMeshesIfNeeded(frame, ctx.frameCounter());
      boolean drew = false;

      if (this.spineVerts > 0 && this.spineVbo != null && NightfallShaders.dragonHdr != null) {
         drawCustomVbo(this.spineVbo, NightfallShaders.dragonHdr, frame, ctx, false, "DragonMeta", 1.0F, this.spineDemoForm, 1.25F);
         drew = true;
      }
      if (this.wingVerts > 0 && this.wingVbo != null && NightfallShaders.dragonWingHdr != null) {
         drawCustomVbo(this.wingVbo, NightfallShaders.dragonWingHdr, frame, ctx, false, "WingMeta", 1.0F, this.wingDemoForm, 1.25F);
         drew = true;
      }
      if (NightfallFractureBlocks.INSTANCE.renderHdr(frame, ctx)) {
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
      String metaUniform,
      float alpha,
      float form,
      float gain
   ) {
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(bodyPass);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      if (bodyPass) {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      } else {
         GL14.glBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
      }

      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform(metaUniform).set(alpha, form, gain, ctx.noise3dTex() > 0 ? 1.0F : 0.0F);
      shader.setSampler("Sampler0", ctx.depthTex());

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
            DraconicSpineBuilder.SpineStyle style = DraconicSpineBuilder.SpineStyle.defaultDragon(HOST.spineDemoForm, 1.0F, 41);
            HOST.spineBuilder.emitVanillaFallback(buffers, poseStack, u -> DraconicSpineBuilder.standardDragonRadius(u, 0.28F), style);
         }
      }
      if (HOST.wingDemoActive) {
         HOST.computeWingDemoBasis();
         float flapPhase = timeSec * 2.4F;
         for (int side = -1; side <= 1; side += 2) {
            DraconicWingMesh.WingSpec spec = new DraconicWingMesh.WingSpec(
               HOST.wingDemoOrigin, HOST.tmpRight, HOST.tmpUp, HOST.tmpBack,
               (float)side, 1.70F, HOST.wingDemoClearance,
               flapPhase + (side < 0 ? 0.0F : 0.14F), 0.55F, 0.65F, 0.0F,
               HOST.wingDemoForm, 0.85F, HOST.wingDemoForm >= 0.35F ? 0.78F : 0.0F, 1.0F, side < 0 ? 17 : 83
            );
            HOST.wingMesh.emitVanillaFallback(buffers, poseStack, spec, cam);
         }
      }
      buffers.endBatch();
   }
}
