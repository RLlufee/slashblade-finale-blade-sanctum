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

/**
 * 星穹引擎可复用无破坏延迟局部星渊炮坑渲染器（Step 5.4 · 供 SE 3「伽马霆爆」与 Step 7 SA「真空衰变·坍缩」A6 直接复用）。
 * <p>
 * <ul>
 *   <li>零世界方块破坏、零每帧 VBO 构建：复用 {@link StellarisLightningRenderer#ensureUnitCubeVbo()} 全局静态 36 顶点单位立方体；</li>
 *   <li>消费 {@code AFTER_BLOCK_ENTITIES} 纯净 R32F 不透明深度 + {@code GL_FRONT + GL_DEPTH_CLAMP} 穿行安全，
 *       玩家直接站在炮坑正上方低头俯视脚下深渊依然 100% 连续无近平面裁切，且天然支持浅水河床开坑与光影包；</li>
 *   <li>{@code bodyPass} 于 Bucket 1 实心主柱之前铺设 0.995 绝对深渊吸光暗底与焦黑唇缘（禁深写）；
 *       {@code hdrPass} 于 Bucket 1 之后绘制 3D 视差阶梯黑曜岩壁/黑体熔脉/无底星海与 6-ALU 实心主柱遮挡。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisCraterAbyssRenderer {
   /** 无破坏延迟局部星渊炮坑实时描述符。 */
   public record CraterDesc(
      Vec3 groundCenterWorld,
      float outerRadius,
      float craterRadius,
      float pitDepth,
      float topLift,
      float botDepth,
      float openScale,
      float coolingProg,
      float alpha,
      float seed01,
      float sutureGlow,
      float solidCoreRadius,
      double coreBotWorldY,
      double coreTopWorldY,
      boolean terracedWalls,
      boolean avaritiaCosmic
   ) {
      public CraterDesc(
         Vec3 groundCenterWorld,
         float outerRadius,
         float craterRadius,
         float pitDepth,
         float topLift,
         float botDepth,
         float openScale,
         float coolingProg,
         float alpha,
         float seed01,
         float sutureGlow,
         float solidCoreRadius,
         double coreBotWorldY,
         double coreTopWorldY,
         boolean terracedWalls
      ) {
         this(
            groundCenterWorld, outerRadius, craterRadius, pitDepth, topLift, botDepth,
            openScale, coolingProg, alpha, seed01, sutureGlow, solidCoreRadius,
            coreBotWorldY, coreTopWorldY, terracedWalls, false
         );
      }
   }

   private StellarisCraterAbyssRenderer() {
   }

   /** 渲染双通道无破坏延迟星渊炮坑（{@code bodyPass = true} 画吸光暗底与焦黑唇缘，{@code false} 画 3D 视差星渊与黑体熔脉）。 */
   public static boolean renderCrater(
      FxFrame frame,
      StellarisPipeline.RenderContext ctx,
      CraterDesc desc,
      boolean bodyPass
   ) {
      if (desc == null || desc.alpha() <= 0.003F || desc.openScale() <= 0.004F) {
         return false;
      }
      int craterSteps = ctx.quality().craterSteps();
      if (craterSteps <= 0) {
         return false;
      }
      ShaderInstance shader = bodyPass ? StellarisShaders.craterAbyssBody : StellarisShaders.craterAbyssHdr;
      if (shader == null) {
         return false;
      }
      VertexBuffer vbo = StellarisLightningRenderer.ensureUnitCubeVbo();
      if (vbo == null) {
         return false;
      }

      Vector3f centerRel = frame.rel(desc.groundCenterWorld());
      float coreBotRelY = (float)(desc.coreBotWorldY() - frame.camera.y);
      float coreTopRelY = (float)(desc.coreTopWorldY() - frame.camera.y);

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
      RenderSystem.setShaderTexture(2, ctx.blackbodyTex());
      RenderSystem.setShaderTexture(3, ctx.blueNoiseTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
      shader.setSampler("Sampler2", ctx.blackbodyTex());
      shader.setSampler("Sampler3", ctx.blueNoiseTex());

      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("InvView").set(frame.inverseView);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("CraterBox").set(centerRel.x, centerRel.y, centerRel.z, desc.outerRadius());
      shader.safeGetUniform("CraterGeom").set(desc.craterRadius(), desc.pitDepth(), desc.topLift(), desc.botDepth());
      shader.safeGetUniform("CraterState").set(bodyPass ? 0.0F : 1.0F, (float)craterSteps, desc.openScale(), desc.coolingProg());
      shader.safeGetUniform("CraterStyle").set(desc.alpha(), desc.seed01(), StellarisPhaseState.bladePhase(), desc.sutureGlow());
      float wallMode = desc.terracedWalls() ? (desc.avaritiaCosmic() ? 2.0F : 1.0F) : (desc.avaritiaCosmic() ? 0.25F : 0.0F);
      shader.safeGetUniform("CraterOccluder").set(
         desc.solidCoreRadius(),
         coreBotRelY,
         coreTopRelY,
         wallMode
      );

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
}
