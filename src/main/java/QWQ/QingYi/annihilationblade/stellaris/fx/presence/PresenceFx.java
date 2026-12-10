package QWQ.QingYi.annihilationblade.stellaris.fx.presence;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 背后精密双轨三轴浑天仪 × 立体多翎极星神翼 × 物理双面蓝宝石星晶 特效承载器（Step 3.5）。
 * <p>
 * <ul>
 *   <li><b>硬件 24-bit 深度自遮挡分层渲染（彻底消灭穿模与正背面乱叠！）</b>：
 *       <ol>
 *         <li>{@code body}（{@code st_armillary_body.json} 真预乘 {@code ONE, 1-SRC_ALPHA}）：
 *             先绘 {@code solidVbo}（双轨环/桁架/星枢/立体翼骨，开 {@code depthMask(true) + GL_BACK} 写入 D24）
 *             → 再绘 {@code crystalVbo}（{@code GL_FRONT} 剔除正面，仅画内壁背面深空 TIR）
 *             → 再绘 {@code glassVbo}（观测星窗与 18 枚副星羽，读 D24 双面可见）
 *             → 最后绘 {@code crystalVbo}（{@code GL_BACK} 外壁正面柯西色散折射与锋利棱线）；</li>
 *         <li>{@code hdrGeo}（{@code st_armillary_wing.json} 真加法 {@code ONE, ONE}）：
 *             继承同一 24-bit D24 深度并开启 {@code GL_DEPTH_TEST + GL_LEQUAL + depthMask(false)} + 微量 NDC 负偏置，
 *             实现 100% 硬件自遮挡的零透穿 HDR 泛光！</li>
 *       </ol>
 *   </li>
 *   <li>6 条 16 节点世界空间弹簧光带（上主翼双螺旋虹吸 {@code DOUBLE_HELIX} + 中/下翼脉冲流线）与轨星尘粒子协同。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class PresenceFx extends StellarisEffect {
   private final boolean liveMode;
   private final Vec3 showcaseFeetPos;
   private final float showcaseYawDeg;
   private final StellarisPresencePhysics showcasePhysics;
   private final Vec3[] showcaseWingTips;

   private final StellarisPresenceMeshBuilder meshBuilder = new StellarisPresenceMeshBuilder();
   private float lastBuiltFrameTime = Float.NaN;
   private boolean meshBuiltThisFrame;
   private long lastRibbonNs;

   private PresenceFx(boolean liveMode, Vec3 showcaseFeetPos, float showcaseYawDeg, int lifetimeTicks) {
      super(lifetimeTicks);
      this.liveMode = liveMode;
      this.showcaseFeetPos = showcaseFeetPos;
      this.showcaseYawDeg = showcaseYawDeg;
      this.showcasePhysics = liveMode ? null : new StellarisPresencePhysics();
      this.showcaseWingTips = liveMode ? null : new Vec3[StellarisPresencePhysics.WING_COUNT];
   }

   public static PresenceFx createLiveControllerFx() {
      return new PresenceFx(true, Vec3.ZERO, 0.0F, 60);
   }

   public static PresenceFx createShowcase(Vec3 feetPos, float yawDeg, int durationTicks) {
      return new PresenceFx(false, feetPos, yawDeg, Math.max(40, durationTicks));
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
      if (this.liveMode && StellarisPresenceController.INSTANCE.hasActiveEntries()) {
         this.extendLife(20);
      }
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      if (this.liveMode) {
         StellarisPresenceController.INSTANCE.emitAmbientParticles(level, particles);
         return;
      }
      if (this.showcasePhysics == null || this.showcasePhysics.effectiveAlpha() < 0.1F) {
         return;
      }
      if ((this.age & 1) == 0) {
         float ang = this.age * 0.42F;
         double rad = 0.68 + (this.age % 5) * 0.16;
         double px = this.showcaseFeetPos.x + Math.cos(ang) * rad;
         double py = this.showcaseFeetPos.y + 1.18 + Math.sin(ang * 1.4F) * 0.36;
         double pz = this.showcaseFeetPos.z + Math.sin(ang) * rad;
         int kind = this.age % 6;
         StellarisParticles.Shape shape = (kind == 0)
            ? StellarisParticles.Shape.HEX_BOKEH
            : ((kind == 2 || kind == 4) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE);
         particles.spawn(
            px, py, pz,
            (float)(-Math.sin(ang) * 0.032), 0.018F, (float)(Math.cos(ang) * 0.032),
            this.showcaseFeetPos.x, this.showcaseFeetPos.y + 1.33, this.showcaseFeetPos.z,
            0.0F, 1.0F, 0.0F, 0.56F,
            shape == StellarisParticles.Shape.HEX_BOKEH ? 0.048F : 0.030F,
            0.14F,
            (kind == 4) ? 0xA88BFF : 0x62F0FF,
            shape == StellarisParticles.Shape.HEX_BOKEH ? 1.55F : 2.35F,
            28,
            StellarisParticles.Operator.KEPLER_VORTEX,
            shape
         );
      }
   }

   @Override
   public boolean hasCustomGeometry() {
      if (!StellarisShaders.armillaryWingReady()) {
         return false;
      }
      if (this.liveMode) {
         return StellarisPresenceController.INSTANCE.hasVisibleGeometry();
      }
      return true;
   }

   @Override
   public boolean isVisuallyIdle() {
      return this.liveMode && !this.hasCustomGeometry();
   }

   private void ensureFrameBuilt(FxFrame frame) {
      if (this.lastBuiltFrameTime == frame.time) {
         return;
      }
      this.lastBuiltFrameTime = frame.time;

      long nowNs = System.nanoTime();
      float dtSec = this.lastRibbonNs == 0L ? (1.0F / 60.0F) : Mth.clamp((nowNs - this.lastRibbonNs) / 1.0E9F, 0.001F, 0.045F);
      this.lastRibbonNs = nowNs;

      if (this.liveMode) {
         this.meshBuiltThisFrame = StellarisPresenceController.INSTANCE.buildFrameBatch(frame, this.meshBuilder, dtSec);
      } else {
         float ageSec = this.age(frame.partialTick) / 20.0F;
         float remainSec = Math.max(0.0F, (this.lifetime - this.age(frame.partialTick)) / 20.0F);
         float deployTarget = Math.min(1.0F, remainSec * 2.2F) * this.cancelAlpha(frame.partialTick);
         this.showcasePhysics.updateForShowcase(ageSec, deployTarget);
         this.meshBuilder.beginFrame();
         this.meshBuilder.appendPresence(
            frame,
            this.showcaseFeetPos,
            this.showcaseYawDeg,
            this.showcasePhysics,
            1.0F,
            null,
            this.showcaseWingTips
         );
         this.meshBuiltThisFrame = this.meshBuilder.uploadFrame();
         if (this.meshBuiltThisFrame) {
            this.showcasePhysics.updateWingtipRibbons(this.showcaseWingTips, dtSec);
         }
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, StellarisRibbons ribbons) {
      if (!this.hasCustomGeometry()) {
         return;
      }
      this.ensureFrameBuilt(frame);
      if (!this.meshBuiltThisFrame) {
         return;
      }
      if (this.liveMode) {
         StellarisPresenceController.INSTANCE.submitWingtipRibbons(frame, ribbons);
      } else if (this.showcasePhysics != null) {
         submitPhysicsRibbons(frame, ribbons, this.showcasePhysics, 1.0F);
      }
   }

   static void submitPhysicsRibbons(FxFrame frame, StellarisRibbons ribbons, StellarisPresencePhysics phys, float alphaScale) {
      float vis = phys.effectiveAlpha() * alphaScale;
      if (vis <= 0.03F) {
         return;
      }
      float combat = Mth.clamp(phys.combatSpring.value, 0.0F, 1.0F);
      float phase = StellarisPhaseState.bladePhase();
      int nodes = StellarisPresencePhysics.RIBBON_NODES;
      for (int w = 0; w < StellarisPresencePhysics.WING_COUNT; w++) {
         if (!phys.ribbonInitialized[w]) {
            continue;
         }
         int tier = w / 2;
         float baseW = (tier == 0 ? 0.040F : (tier == 1 ? 0.030F : 0.022F)) * (0.85F + 0.34F * combat);
         int rgb = (tier == 0)
            ? lerpRgb(0x2CEBFF, 0xE64BFF, phase)
            : ((tier == 1) ? lerpRgb(0x6AA8FF, 0xFF4278, phase) : lerpRgb(0x8C62FF, 0xFFB84D, phase));
         float emit = (1.05F + 0.62F * combat) * vis;
         // 上主翼采用星穹双螺旋虹吸光带，中/下翼采用高速流脉冲波节，层次分明
         StellarisRibbons.Style style = (tier == 0) ? StellarisRibbons.Style.CELESTIAL_SIPHON : StellarisRibbons.Style.FLOWING_PULSE;
         double[] rx = phys.ribbonX[w];
         double[] ry = phys.ribbonY[w];
         double[] rz = phys.ribbonZ[w];

         for (int n = 0; n < nodes - 1; n++) {
            float u0 = (float)n / (float)(nodes - 1);
            float u1 = (float)(n + 1) / (float)(nodes - 1);
            float fade0 = (1.0F - u0) * (1.0F - u0);
            float fade1 = (1.0F - u1) * (1.0F - u1);
            ribbons.addSegmentRel(
               (float)(rx[n] - frame.camera.x), (float)(ry[n] - frame.camera.y), (float)(rz[n] - frame.camera.z),
               baseW * (0.22F + 0.78F * (1.0F - u0)), vis * fade0 * 0.88F, u0,
               (float)(rx[n + 1] - frame.camera.x), (float)(ry[n + 1] - frame.camera.y), (float)(rz[n + 1] - frame.camera.z),
               baseW * (0.22F + 0.78F * (1.0F - u1)), vis * fade1 * 0.88F, u1,
               rgb, emit,
               style,
               w * 0.16F
            );
         }
      }
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ShaderInstance shader = StellarisShaders.armillaryBody;
      if (shader == null) {
         return false;
      }
      this.ensureFrameBuilt(frame);
      if (!this.meshBuiltThisFrame) {
         return false;
      }
      float globalAlpha = this.liveMode ? StellarisConfigSnapshot.current().auraAlpha() : 1.0F;
      if (globalAlpha <= 0.005F) {
         return false;
      }

      VertexBuffer solid = this.meshBuilder.solidVbo();
      VertexBuffer glass = this.meshBuilder.glassVbo();
      VertexBuffer crystal = this.meshBuilder.crystalVbo();
      if (solid == null && glass == null && crystal == null) {
         return false;
      }

      boolean useDepth = ctx.hasGeoDepth();
      boolean drewAny = false;
      this.prepareCommonUniforms(shader, frame, ctx, false, globalAlpha);

      try {
         RenderSystem.enableBlend();
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
         if (useDepth) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
         } else {
            RenderSystem.disableDepthTest();
         }

         // Sub-pass A：立体金属骨架（双轨浑天仪、桁架连桥、星枢底座、有厚度翼框）——开启深度写入与背面剔除！
         if (solid != null) {
            RenderSystem.depthMask(useDepth);
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_BACK);
            shader.safeGetUniform("WingExtra").set(0.0F, 0.0F, 0.0F, 0.0F);
            this.drawVbo(shader, solid, ctx);
            drewAny = true;
         }

         // Sub-pass B：凸包蓝宝石星晶内壁背面（GL_FRONT 剔除正面，仅画内壁深空 TIR 光斑，读深度不写深度）
         if (crystal != null) {
            RenderSystem.depthMask(false);
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_FRONT);
            shader.safeGetUniform("WingExtra").set(1.0F, 0.0F, 0.0F, 0.0F);
            this.drawVbo(shader, crystal, ctx);
            drewAny = true;
         }

         // Sub-pass C：偏振观测星窗与 18 枚悬浮副星羽（读 D24 深度不写深度、双面可见）
         if (glass != null) {
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            shader.safeGetUniform("WingExtra").set(0.0F, 0.0F, 0.0F, 0.0F);
            this.drawVbo(shader, glass, ctx);
            drewAny = true;
         }

         // Sub-pass D：凸包蓝宝石星晶外壁正面（GL_BACK 剔除背面，柯西 RGB 色散折射 + 切面高光 + 刀锋棱线，并写入 D24 供 hdrGeo 精准自遮挡）
         if (crystal != null) {
            RenderSystem.depthMask(useDepth);
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_BACK);
            shader.safeGetUniform("WingExtra").set(2.0F, 0.0F, 0.0F, 0.0F);
            this.drawVbo(shader, crystal, ctx);
            drewAny = true;
         }
      } finally {
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return drewAny;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ShaderInstance shader = StellarisShaders.armillaryWing;
      if (shader == null) {
         return false;
      }
      this.ensureFrameBuilt(frame);
      if (!this.meshBuiltThisFrame) {
         return false;
      }
      float globalAlpha = this.liveMode ? StellarisConfigSnapshot.current().auraAlpha() : 1.0F;
      if (globalAlpha <= 0.005F) {
         return false;
      }

      VertexBuffer solid = this.meshBuilder.solidVbo();
      VertexBuffer glass = this.meshBuilder.glassVbo();
      VertexBuffer crystal = this.meshBuilder.crystalVbo();
      if (solid == null && glass == null && crystal == null) {
         return false;
      }

      boolean useDepth = ctx.hasGeoDepth();
      boolean drewAny = false;
      this.prepareCommonUniforms(shader, frame, ctx, true, globalAlpha);

      try {
         RenderSystem.enableBlend();
         RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
         RenderSystem.depthMask(false);
         if (useDepth) {
            // 继承刚刚 body 写入的共享 24-bit D24 硬件深度，配合极微 NDC 负偏置彻底消除背面透穿发光与共面 Z-Fighting！
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
         } else {
            RenderSystem.disableDepthTest();
         }

         float bias = useDepth ? 1.5E-5F : 0.0F;
         if (solid != null) {
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_BACK);
            shader.safeGetUniform("WingExtra").set(0.0F, bias, 0.0F, 0.0F);
            this.drawVbo(shader, solid, ctx);
            drewAny = true;
         }
         if (glass != null) {
            RenderSystem.disableCull();
            shader.safeGetUniform("WingExtra").set(0.0F, bias, 0.0F, 0.0F);
            this.drawVbo(shader, glass, ctx);
            drewAny = true;
         }
         if (crystal != null) {
            RenderSystem.enableCull();
            GL11.glCullFace(GL11.GL_BACK);
            shader.safeGetUniform("WingExtra").set(2.0F, bias, 0.0F, 0.0F);
            this.drawVbo(shader, crystal, ctx);
            drewAny = true;
         }
      } finally {
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return drewAny;
   }

   private void prepareCommonUniforms(
      ShaderInstance shader, FxFrame frame, StellarisPipeline.RenderContext ctx, boolean hdrPass, float globalAlpha
   ) {
      shader.setSampler("Sampler0", ctx.sceneColorTex());
      shader.setSampler("Sampler1", ctx.depthTex());
      shader.setSampler("Sampler2", ctx.blackbodyTex());
      shader.setSampler("Sampler3", ctx.blueNoiseTex());
      shader.setSampler("Sampler4", ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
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
      float projY = Math.max(0.25F, Math.abs(frame.projection.m11()));
      float aaK = 1.40F / Math.max(1.0F, ctx.height() * 0.5F * projY);
      shader.safeGetUniform("WingParams").set(hdrPass ? 1.0F : 0.0F, globalAlpha, 1.00F, aaK);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);
   }

   private static int lerpRgb(int rgbA, int rgbB, float t) {
      float k = Mth.clamp(t, 0.0F, 1.0F);
      int r = Mth.clamp(Math.round(((rgbA >> 16) & 255) * (1.0F - k) + ((rgbB >> 16) & 255) * k), 0, 255);
      int g = Mth.clamp(Math.round(((rgbA >> 8) & 255) * (1.0F - k) + ((rgbB >> 8) & 255) * k), 0, 255);
      int b = Mth.clamp(Math.round((rgbA & 255) * (1.0F - k) + (rgbB & 255) * k), 0, 255);
      return (r << 16) | (g << 8) | b;
   }

   private void drawVbo(ShaderInstance shader, VertexBuffer vbo, StellarisPipeline.RenderContext ctx) {
      vbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         StellarisPipeline.bindOptional2D(shader.getId(), "WingAtlasTex", StellarisGlGuard.WING_ATLAS_UNIT, ctx.wingAtlasTex());
         vbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   @Override
   public void onRemoved() {
      this.meshBuilder.destroy();
      if (this.liveMode) {
         StellarisPresenceController.INSTANCE.onLiveFxRemoved(this);
      }
   }
}
