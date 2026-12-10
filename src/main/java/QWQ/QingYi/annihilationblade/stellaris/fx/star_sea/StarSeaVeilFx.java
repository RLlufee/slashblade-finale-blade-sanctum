package QWQ.QingYi.annihilationblade.stellaris.fx.star_sea;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLCapabilities;

/**
 * 立体体积星海光幕 × 全分辨率骨架白丝 × 3D 星渊蓝宝石棱晶幻影剑 特效承载器（Step 3.7）。
 * <p>
 * <ul>
 *   <li>单帧仅构建上传一次 {@link StarSeaVeilMeshBuilder} 三通道 VBO；</li>
 *   <li><b>体积步进（{@link #renderVeilVolume}）</b>：开启 {@code GL_CULL_FACE(GL_FRONT) + GL_DEPTH_CLAMP}（Far-Face-Only）+ 统一 {@code (ONE, ONE)}，
 *       将封闭 3D 棱柱壳绘入动态分辨率 MRT-2 {@code veilTarget}（由管线 Resolve 回混至 {@code body} 与 {@code hdrGeo}）；</li>
 *   <li><b>全分辨率前景锐度层（{@link #renderVeilOverlayBody} / {@link #renderVeilOverlayHdr}）</b>：
 *       先在 {@code body}（写共享 D24 硬件深度）绘制星渊蓝宝石棱晶幻影剑，随后在 {@code hdrGeo}（读共享 D24 自遮挡）
 *       绘制棱晶剑自发光与全分辨率锐利星白骨架丝/破空锥光；</li>
 *   <li>沿活跃光幕曲面持续抛洒全分辨率 TBO 四角星芒雨与菱晶碎钻。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StarSeaVeilFx extends StellarisEffect {
   private final StarSeaVeilMeshBuilder meshBuilder = new StarSeaVeilMeshBuilder();
   private int lastBuiltFrame = -1;
   private boolean meshBuiltThisFrame;

   public StarSeaVeilFx() {
      super(40);
   }

   @Override
   public Vec3 focus() {
      Minecraft mc = Minecraft.getInstance();
      return mc.player != null ? mc.player.position() : Vec3.ZERO;
   }

   @Override
   public double cullDistance() {
      return 200.0;
   }

   @Override
   public void tick(ClientLevel level) {
      if (StarSeaVeilManager.INSTANCE.hasActiveVisuals()) {
         this.extendLife(20);
      }
   }

   @Override
   public void tickFallback(ClientLevel level) {
      StarSeaVeilManager.INSTANCE.tickFallback(level);
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      StarSeaVeilManager.INSTANCE.emitVeilParticles(particles);
   }

   @Override
   public boolean hasVolumetricVeil() {
      return StarSeaVeilManager.INSTANCE.hasActiveVisuals();
   }

   @Override
   public boolean isVisuallyIdle() {
      return !StarSeaVeilManager.INSTANCE.hasActiveVisuals();
   }

   private void ensureFrameBuilt(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (this.lastBuiltFrame != ctx.frameCounter()) {
         this.lastBuiltFrame = ctx.frameCounter();
         this.meshBuiltThisFrame = StarSeaVeilManager.INSTANCE.buildFrameMesh(frame, this.meshBuilder, ctx.quality());
      }
   }

   @Override
   public boolean renderVeilVolume(FxFrame frame, StellarisPipeline.RenderContext ctx, int activeW, int activeH) {
      ShaderInstance shader = StellarisShaders.starSeaVeilVol;
      if (shader == null) {
         return false;
      }
      this.ensureFrameBuilt(frame, ctx);
      VertexBuffer vbo = this.meshBuiltThisFrame ? this.meshBuilder.volumeVbo() : null;
      if (vbo == null) {
         return false;
      }

      // 世界坐标对 64 取模，令 64³ 3D 体积星云死死锚定在真实三维空间中，绕行与穿行零贴图滑动
      float camFx = wrapMod64(frame.camera.x);
      float camFy = wrapMod64(frame.camera.y);
      float camFz = wrapMod64(frame.camera.z);

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

      // Far-Face-Only 核心状态：正面剔除 + 深度钳位，玩家径直冲进光幕内部依然 100% 连续不裁切！
      RenderSystem.enableCull();
      GL11.glCullFace(GL11.GL_FRONT);
      GLCapabilities caps = GL.getCapabilities();
      boolean depthClampSupported = caps.OpenGL32 || caps.GL_ARB_depth_clamp;
      if (depthClampSupported) {
         GL11.glEnable(GL32.GL_DEPTH_CLAMP);
      }

      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.blackbodyTex());
      shader.setSampler("Sampler2", ctx.blueNoiseTex());
      shader.setSampler("Sampler3", ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)activeW, (float)activeH);
      shader.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(ctx.frameCounter() & 4095));
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      // Step 9.4：多面并发（>=6 面）时自适应下调 1 步保流畅，detailOctaveOn 仅在 ULTIMATE (>=8 步) 激活
      int activePanels = StarSeaVeilManager.INSTANCE.activePanelCount();
      int effectiveSteps = ctx.quality().veilSteps();
      if (activePanels >= 6 && effectiveSteps > 5) {
         effectiveSteps--;
      }
      float detailOctaveOn = (ctx.quality().veilSteps() >= 8 && activePanels <= 8) ? 1.0F : 0.0F;
      shader.safeGetUniform("VeilParams").set((float)effectiveSteps, 1.0F, detailOctaveOn, 0.0F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);

      vbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         if (depthClampSupported) {
            GL11.glDisable(GL32.GL_DEPTH_CLAMP);
         }
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
      }
      return true;
   }

   @Override
   @Nullable
   public StellarisPass.ScreenRect veilResolveScissorRect(FxFrame frame) {
      return this.meshBuiltThisFrame ? this.meshBuilder.resolveScissorRect() : StellarisPass.ScreenRect.EMPTY;
   }

   @Override
   public boolean renderVeilOverlayBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ShaderInstance shader = StellarisShaders.starSeaSwordBody;
      if (shader == null) {
         return false;
      }
      this.ensureFrameBuilt(frame, ctx);
      VertexBuffer swordVbo = this.meshBuiltThisFrame ? this.meshBuilder.swordVbo() : null;
      if (swordVbo == null) {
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
      GL11.glCullFace(GL11.GL_BACK);
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);

      bindSwordUniforms(shader, frame, ctx, false);
      swordVbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         swordVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
      return true;
   }

   @Override
   public boolean renderVeilOverlayHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame, ctx);
      if (!this.meshBuiltThisFrame) {
         return false;
      }
      boolean drew = false;

      // 1. 全分辨率 3D 星渊蓝宝石棱晶幻影剑 HDR 锋棱与星芒（继承共享 D24 零透穿自遮挡）
      VertexBuffer swordVbo = this.meshBuilder.swordVbo();
      ShaderInstance swordShader = StellarisShaders.starSeaSwordHdr;
      if (swordVbo != null && swordShader != null) {
         boolean useGeoDepth = ctx.hasGeoDepth();
         if (useGeoDepth) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
         } else {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
         }
         RenderSystem.enableCull();
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.enableBlend();
         RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

         bindSwordUniforms(swordShader, frame, ctx, true);
         swordVbo.bind();
         swordShader.apply();
         try {
            StellarisPipeline.bindNoise3D(swordShader.getId(), ctx.noise3dTex());
            swordVbo.draw();
            drew = true;
         } finally {
            StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
            swordShader.clear();
            VertexBuffer.unbind();
            RenderSystem.disableDepthTest();
            RenderSystem.disableCull();
         }
      }

      // 2. 全分辨率星海光幕锐利骨架白丝与幻影剑破空锥光
      VertexBuffer skelVbo = this.meshBuilder.skeletonVbo();
      ShaderInstance skelShader = StellarisShaders.starSeaSkeleton;
      if (skelVbo != null && skelShader != null) {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.enableBlend();
         RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);

         skelShader.setSampler("Sampler0", ctx.depthTex());
         skelShader.setSampler("Sampler1", ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
         if (skelShader.MODEL_VIEW_MATRIX != null) {
            skelShader.MODEL_VIEW_MATRIX.set(frame.view);
         }
         if (skelShader.PROJECTION_MATRIX != null) {
            skelShader.PROJECTION_MATRIX.set(frame.projection);
         }
         skelShader.safeGetUniform("InvProj").set(frame.inverseProjection);
         skelShader.safeGetUniform("StTime").set(frame.time);
         skelShader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
         skelShader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
         skelShader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);

         skelVbo.bind();
         skelShader.apply();
         try {
            skelVbo.draw();
            drew = true;
         } finally {
            StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
            skelShader.clear();
            VertexBuffer.unbind();
         }
      }

      return drew;
   }

   /** P5a：复用已有 volumeVbo 在 Stage 2b WARP 仅沿外廓自由边与织梭前锋写入边缘引力微折射（BALANCED 自动跳过省带宽）。 */
   @Override
   public boolean hasWarpGeometry() {
      return StellarisShaders.starSeaVeilWarp != null
         && StarSeaVeilManager.INSTANCE.activePanelCount() > 0
         && StellarisConfigSnapshot.current().starSeaVeilEnabled()
         && StellarisPipeline.INSTANCE.quality().effectiveSpec().veilSteps() >= 6;
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ShaderInstance shader = StellarisShaders.starSeaVeilWarp;
      if (shader == null || ctx.quality().veilSteps() <= 0) {
         return false;
      }
      this.ensureFrameBuilt(frame, ctx);
      VertexBuffer vbo = this.meshBuiltThisFrame ? this.meshBuilder.volumeVbo() : null;
      if (vbo == null) {
         return false;
      }

      float camFx = wrapMod64(frame.camera.x);
      float camFy = wrapMod64(frame.camera.y);
      float camFz = wrapMod64(frame.camera.z);

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      RenderSystem.enableCull();
      GL11.glCullFace(GL11.GL_FRONT);
      GLCapabilities caps = GL.getCapabilities();
      boolean depthClampSupported = caps.OpenGL32 || caps.GL_ARB_depth_clamp;
      if (depthClampSupported) {
         GL11.glEnable(GL32.GL_DEPTH_CLAMP);
      }

      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(ctx.frameCounter() & 4095));
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("WarpParams").set(1.0F, 0.0F, 0.0F, 0.0F);

      vbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         if (depthClampSupported) {
            GL11.glDisable(GL32.GL_DEPTH_CLAMP);
         }
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
      }
      return true;
   }

   /** P5b：挂入 Stage 4 SCENE，复用 stWorldRelight 以最多 8 盏星海光源同步照亮地面、崖壁、墙体与水体并投射星海焦散。 */
   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      if (quality.veilSteps() <= 0 || StellarisShaders.starSeaVeilRelight == null || !StellarisConfigSnapshot.current().starSeaVeilEnabled()) {
         return;
      }
      int count = StarSeaVeilManager.INSTANCE.prepareRelightUniforms(frame);
      if (count <= 0) {
         return;
      }
      float phase = StellarisPhaseState.bladePhase();
      out.add(StellarisPass.scene(
         () -> StellarisShaders.starSeaVeilRelight,
         shader -> shader.safeGetUniform("RelightMeta").set((float)count, 0.88F, phase, 0.0F),
         programId -> {
            StellarisPipeline.uploadVec4Array(programId, "LightPosRad", StarSeaVeilManager.INSTANCE.relightPosRadBuffer());
            StellarisPipeline.uploadVec4Array(programId, "LightColInt", StarSeaVeilManager.INSTANCE.relightColIntBuffer());
         }
      ));
   }

   /** P1 光学联动：高阈值（2.75）克制唤醒电影变形水平星芒（Step 9.4 净化为纯深空冰青/星金白，0% 粉红）。 */
   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      float streak = StarSeaVeilManager.INSTANCE.currentOpticsStreakStrength();
      if (streak > 0.01F) {
         float phase = StellarisPhaseState.bladePhase();
         int tint = (phase > 0.55F) ? 0xFFE8B0 : 0x7AEFFF;
         optics.addAnamorphicStreak(streak, 2.75F, tint);
      }
   }

   private static void bindSwordUniforms(ShaderInstance shader, FxFrame frame, StellarisPipeline.RenderContext ctx, boolean hdrPass) {
      shader.setSampler("Sampler0", ctx.sceneColorTex());
      shader.setSampler("Sampler1", ctx.depthTex());
      shader.setSampler("Sampler2", ctx.blackbodyTex());
      shader.setSampler("Sampler3", ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("SwordParams").set(hdrPass ? 1.0F : 0.0F, 1.0F, hdrPass ? 0.00025F : 0.0F, 0.0F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);
   }

   private static float wrapMod64(double v) {
      double m = v - Math.floor(v / 64.0) * 64.0;
      return (float)m;
   }

   @Override
   public void onRemoved() {
      this.meshBuilder.destroy();
   }
}
