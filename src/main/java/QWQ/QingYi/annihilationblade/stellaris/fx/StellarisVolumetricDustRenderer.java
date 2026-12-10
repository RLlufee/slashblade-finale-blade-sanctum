package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLCapabilities;

import QWQ.QingYi.annihilationblade.stellaris.fx.gamma_burst.GammaBurstFx;
/**
 * 星穹引擎可复用 Far-Face-Only 双通道翻卷电离尘浪渲染器（Step 5.3 · 供 SE 3 与 Step 7 SA A6 复用）。
 * <p>
 * 直接复用 {@link StellarisLightningRenderer#ensureUnitCubeVbo()} 的静态 36 顶点单位立方体（零每帧 VBO 构建）：
 * <ul>
 *   <li>{@code bodyPass}：向预乘 {@code body} 目标绘制 6~10 步深靛烟灰比尔-朗伯消光（禁深写），白昼下呈现厚重实体气浪体积；</li>
 *   <li>{@code hdrPass}：向线性 {@code hdrGeo} 目标绘制 8~16 步环面翻卷涡流 + 朝向白热主柱 1-Tap 自阴影 + Beer-Powder 背光银边；</li>
 *   <li>全程开启 {@code GL_FRONT + GL_DEPTH_CLAMP} 穿行安全，配合片元 6-ALU 解析主柱圆柱遮挡，实现柱前包裹、柱后遮挡、步入内部零裁切。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisVolumetricDustRenderer {
   /** 翻卷电离尘浪描述符（shapeMode = 0）。 */
   public record DustWaveDesc(
      Vec3 groundCenterWorld,
      float innerRadius,
      float torusRadius,
      float outerRadius,
      float maxHeight,
      float botRelY,
      float expandProg,
      float beamPower,
      float seed01,
      float alpha,
      float solidCoreRadius,
      double coreBotWorldY,
      double coreTopWorldY
   ) {
   }

   /** 高空扭曲电离残云柱描述符（Step 5.4 · shapeMode = 1，主柱抽丝熄灭后沿原柱轴缓慢上升扭曲消散）。 */
   public record ResidualPlumeDesc(
      Vec3 groundCenterWorld,
      float baseColumnRadius,
      float swayAmplitude,
      float outerRadius,
      float maxHeight,
      float botRelY,
      float aftermathProg,
      float riftTopGlow,
      float seed01,
      float alpha,
      float solidCoreRadius,
      double coreBotWorldY,
      double coreTopWorldY
   ) {
   }

   private StellarisVolumetricDustRenderer() {
   }

   /** 渲染双通道翻卷电离尘浪（{@code bodyPass = true} 画深靛暗尘消光，{@code false} 画主柱照亮 Beer-Powder 银边气浪）。 */
   public static boolean renderDust(
      FxFrame frame,
      StellarisPipeline.RenderContext ctx,
      DustWaveDesc desc,
      boolean bodyPass
   ) {
      if (desc == null || desc.alpha() <= 0.003F) {
         return false;
      }
      return renderVolume(
         frame, ctx, bodyPass,
         desc.groundCenterWorld(), desc.outerRadius(),
         desc.innerRadius(), desc.torusRadius(), desc.maxHeight(), desc.botRelY(),
         desc.expandProg(), desc.alpha(), desc.beamPower(), desc.seed01(),
         desc.solidCoreRadius(), desc.coreBotWorldY(), desc.coreTopWorldY(),
         0.0F
      );
   }

   /** 渲染双通道高空扭曲上升电离残云柱（复用同一 Far-Face-Only 单位立方体与双通道体积管线）。 */
   public static boolean renderResidualPlume(
      FxFrame frame,
      StellarisPipeline.RenderContext ctx,
      ResidualPlumeDesc desc,
      boolean bodyPass
   ) {
      if (desc == null || desc.alpha() <= 0.003F) {
         return false;
      }
      return renderVolume(
         frame, ctx, bodyPass,
         desc.groundCenterWorld(), desc.outerRadius(),
         desc.baseColumnRadius(), desc.swayAmplitude(), desc.maxHeight(), desc.botRelY(),
         desc.aftermathProg(), desc.alpha(), desc.riftTopGlow(), desc.seed01(),
         desc.solidCoreRadius(), desc.coreBotWorldY(), desc.coreTopWorldY(),
         1.0F
      );
   }

   private static boolean renderVolume(
      FxFrame frame,
      StellarisPipeline.RenderContext ctx,
      boolean bodyPass,
      Vec3 groundCenterWorld,
      float outerRadius,
      float extentX,
      float extentY,
      float maxHeight,
      float botRelY,
      float progress,
      float alpha,
      float lightingPower,
      float seed01,
      float solidCoreRadius,
      double coreBotWorldY,
      double coreTopWorldY,
      float shapeMode
   ) {
      ShaderInstance shader = bodyPass ? StellarisShaders.gammaDustBody : StellarisShaders.gammaDustHdr;
      int dustSteps = ctx.quality().dustSteps();
      if (shader == null || dustSteps <= 0) {
         return false;
      }
      VertexBuffer vbo = StellarisLightningRenderer.ensureUnitCubeVbo();
      if (vbo == null) {
         return false;
      }

      Vector3f centerRel = frame.rel(groundCenterWorld);

      // Step 9.3 CPU 背向剔除：体积外接球完全在相机后方时直接跳过 draw call
      float halfH = Math.max(0.5F, (maxHeight - botRelY) * 0.5F);
      float boundR = (float)Math.sqrt(2.0 * outerRadius * outerRadius + halfH * halfH) + 0.5F;
      Vector3f boxCenterView = new Vector3f(centerRel.x, centerRel.y + (botRelY + maxHeight) * 0.5F, centerRel.z);
      frame.view.transformPosition(boxCenterView);
      if (boxCenterView.z > boundR) {
         return false;
      }

      // 双炮并发且贴脸穿行体积内部时温和收紧 HDR 步数，单发或中远距维持 100% 满配步数
      int effectiveSteps = dustSteps;
      if (!bodyPass && GammaBurstFx.lastActiveCount >= 2) {
         float horizDistSq = centerRel.x * centerRel.x + centerRel.z * centerRel.z;
         float nearThresh = outerRadius * 1.15F;
         if (horizDistSq < nearThresh * nearThresh) {
            effectiveSteps = Math.max(7, Math.round(dustSteps * 0.78F));
         }
      }

      float coreBotRelY = (float)(coreBotWorldY - frame.camera.y);
      float coreTopRelY = (float)(coreTopWorldY - frame.camera.y);

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableCull();
      GL11.glCullFace(GL11.GL_FRONT);
      GLCapabilities caps = GL.getCapabilities();
      boolean depthClampSupported = caps.OpenGL32 || caps.GL_ARB_depth_clamp;
      if (depthClampSupported) {
         GL11.glEnable(GL32.GL_DEPTH_CLAMP);
      }
      RenderSystem.enableBlend();
      if (bodyPass) {
         RenderSystem.blendFuncSeparate(
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
         );
      } else {
         RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
      }

      FxPipeline.syncBlendCache();
      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, ctx.reliefMetaTex());
      RenderSystem.setShaderTexture(2, ctx.blueNoiseTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
      shader.setSampler("Sampler2", ctx.blueNoiseTex());

      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("CameraFrac").set(
         wrapMod64(frame.camera.x), wrapMod64(frame.camera.y), wrapMod64(frame.camera.z), (float)(ctx.frameCounter() & 4095)
      );
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("DustBoxCenter").set(centerRel.x, centerRel.y, centerRel.z, outerRadius);
      shader.safeGetUniform("DustBoxExtents").set(extentX, extentY, maxHeight, botRelY);
      shader.safeGetUniform("DustParams").set(bodyPass ? 0.0F : 1.0F, (float)effectiveSteps, progress, alpha);
      shader.safeGetUniform("DustLighting").set(
         lightingPower, seed01, StellarisPhaseState.bladePhase(), solidCoreRadius
      );
      shader.safeGetUniform("DustBeamSpan").set(coreBotRelY, coreTopRelY, shapeMode, 0.0F);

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

   private static float wrapMod64(double value) {
      return (float)(value - Math.floor(value / 64.0) * 64.0);
   }
}
