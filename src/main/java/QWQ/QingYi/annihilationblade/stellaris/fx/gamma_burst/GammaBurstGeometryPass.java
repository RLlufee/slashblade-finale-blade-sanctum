package QWQ.QingYi.annihilationblade.stellaris.fx.gamma_burst;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.debug.StellarisDiagnosticProfiler;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisCloudSuppression;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.target.StellarisReliefArray;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.pattern.GammaBurstPattern;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisLightningRenderer;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisVolumetricDustRenderer;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisCraterAbyssRenderer;
/**
 * SE 3「伽马霆爆」三桶光柱、热浪扭曲、天雷、尘浪、深渊炮坑与先导几何通道（Step 9.2 自 {@link GammaBurstFx} 拆出，完整保留 Step 9.1 细粒度诊断探针）。
 */
@OnlyIn(Dist.CLIENT)
final class GammaBurstGeometryPass {
   private GammaBurstGeometryPass() {
   }

   /** 同帧一次构筑 Step 5.2 三桶动态 VBO（Bucket 0 热浪 / Bucket 1 实心柱 / Bucket 2 螺旋条码蓝图）。 */
   private static void ensureBeamMeshesBuilt(GammaBurstFx fx, FxFrame frame) {
      int frameSeq = StellarisManager.renderFrameSeq();
      if (fx.beamBuiltFrame == frameSeq) {
         return;
      }
      fx.beamBuiltFrame = frameSeq;

      float t = fx.age(frame.partialTick);
      float cancel = fx.cancelAlpha(frame.partialTick);
      double camDist = fx.spec.groundPos().distanceTo(frame.camera);
      fx.lastBeamState = GammaBeamMeshBuilder.evaluateState(
         fx.spec, fx.layout, fx.stepDownDepth, t, frame.time, fx.seed01, cancel, camDist
      );
      if (!fx.lastBeamState.active()) {
         fx.coreVertexCount = 0;
         fx.fxVertexCount = 0;
         // Step 5.4 余韵高空残云柱热空气微颤扭曲（Stage 2b WARP，仅主柱熄灭后前 20t 平滑淡出）
         float beamEnd = fx.spec.warningTicks() + fx.spec.beamTicks();
         float total = fx.spec.totalTicks();
         float residualWindow = Math.min(22.0F, Math.max(8.0F, (total - beamEnd) * 0.65F));
         if (t >= beamEnd && t < beamEnd + residualWindow && cancel > 0.004F) {
            float resProg = GammaBurstFx.clamp01((t - beamEnd) / residualWindow);
            float resEnv = (1.0F - GammaBurstFx.smoothstep(0.15F, 1.0F, resProg)) * 0.34F * cancel;
            float strikeR = fx.spec.radius() * Math.max(0.55F, Math.min(1.65F, fx.spec.visualScale()));
            float resCoreR = Math.max(0.65F, strikeR * 0.34F * fx.layout.ceilingScale());
            float resRadF = 0.85F + 0.40F * resProg;
            fx.lastWarpRadius = resCoreR * resRadF * 1.92F;
            GammaBeamMeshBuilder.BeamState resState = new GammaBeamMeshBuilder.BeamState(
               true, resEnv, 0.0F, resRadF, 0.0F, 0.0F, -0.5F,
               Math.max(2.6F, fx.layout.beamTopRelY()), resCoreR, 1.5F, 0.0F, 0.0F, 0.0F
            );
            BufferBuilder.RenderedBuffer warpBuf = fx.beamMeshBuilder.buildWarpTube(
               frame, fx.spec.groundPos(), resState, 0.5F, fx.seed01, fx.vertScratch
            );
            fx.warpVertexCount = fx.vertScratch[0];
            if (warpBuf != null) {
               if (fx.warpVertexCount > 0) {
                  fx.warpVbo = GammaBeamMeshBuilder.uploadToDynamicVbo(fx.warpVbo, warpBuf);
               } else {
                  warpBuf.release();
               }
            }
         } else {
            fx.warpVertexCount = 0;
         }
         return;
      }
      fx.lastWarpRadius = fx.lastBeamState.coreRadius() * Math.max(0.45F, fx.lastBeamState.radiusFactor()) * 1.92F;

      // Bucket 0: 切向热浪管
      BufferBuilder.RenderedBuffer warpBuf = fx.beamMeshBuilder.buildWarpTube(
         frame, fx.spec.groundPos(), fx.lastBeamState, fx.stepDownDepth, fx.seed01, fx.vertScratch
      );
      fx.warpVertexCount = fx.vertScratch[0];
      if (warpBuf != null) {
         if (fx.warpVertexCount > 0) {
            fx.warpVbo = GammaBeamMeshBuilder.uploadToDynamicVbo(fx.warpVbo, warpBuf);
         } else {
            warpBuf.release();
         }
      }

      // Bucket 1: 不透光实心白热主柱
      BufferBuilder.RenderedBuffer coreBuf = fx.beamMeshBuilder.buildCoreColumn(
         frame, fx.spec.groundPos(), fx.lastBeamState, fx.stepDownDepth, fx.seed01, fx.vertScratch
      );
      fx.coreVertexCount = fx.vertScratch[0];
      if (coreBuf != null) {
         if (fx.coreVertexCount > 0) {
            fx.coreVbo = GammaBeamMeshBuilder.uploadToDynamicVbo(fx.coreVbo, coreBuf);
         } else {
            coreBuf.release();
         }
      }

      // Bucket 2: 外雾鞘 + 3 螺旋带 + 5 条码壳 + 空中蓝图与光谱标尺 + 冲击激波环
      BufferBuilder.RenderedBuffer fxBuf = fx.beamMeshBuilder.buildFxLayer(
         frame, fx.spec, fx.layout, fx.lastBeamState, fx.stepDownDepth, t, fx.seed01, fx.vertScratch
      );
      fx.fxVertexCount = fx.vertScratch[0];
      if (fxBuf != null) {
         if (fx.fxVertexCount > 0) {
            fx.fxVbo = GammaBeamMeshBuilder.uploadToDynamicVbo(fx.fxVbo, fxBuf);
         } else {
            fxBuf.release();
         }
      }
   }


   static boolean renderWarpMask(GammaBurstFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ShaderInstance shader = StellarisShaders.gammaBeamWarp;
      if (shader == null) {
         return false;
      }
      ensureBeamMeshesBuilt(fx, frame);
      if (fx.warpVbo == null || fx.warpVertexCount <= 0) {
         return false;
      }

      float warpR = fx.lastWarpRadius;
      double horizDist = Math.hypot(frame.camera.x - fx.spec.groundPos().x, frame.camera.z - fx.spec.groundPos().z);
      boolean insideWarp = horizDist <= warpR + 0.35;

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableCull();
      GL11.glCullFace(insideWarp ? GL11.GL_FRONT : GL11.GL_BACK);
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);

      FxPipeline.syncBlendCache();
      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, ctx.reliefMetaTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());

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
         GammaBurstFx.wrapMod64(frame.camera.x), GammaBurstFx.wrapMod64(frame.camera.y), GammaBurstFx.wrapMod64(frame.camera.z), (float)(ctx.frameCounter() & 4095)
      );
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("WarpParams").set(1.0F, 1.05F, 0.0F, 0.0F);

      int diagSpan = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_WARP);
      fx.warpVbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         fx.warpVbo.draw();
      } finally {
         StellarisDiagnosticProfiler.endSub(diagSpan);
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
      }
      return true;
   }


   static boolean renderCustomBody(GammaBurstFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      int frameSeq = StellarisManager.renderFrameSeq();
      if (GammaBurstFx.lastStep53DiagFrame != frameSeq) {
         GammaBurstFx.lastStep53DiagFrame = frameSeq;
         GammaBurstFx.lastLightningBoltCount = 0;
         GammaBurstFx.lastDustActiveCount = 0;
         GammaBurstFx.lastCraterActiveCount = 0;
         GammaBurstFx.lastPlumeActiveCount = 0;
         GammaBurstFx.lastNearestCameraDist = -1.0F;
      }
      float camDist = (float)frame.camera.distanceTo(fx.spec.groundPos());
      if (GammaBurstFx.lastNearestCameraDist < 0.0F || camDist < GammaBurstFx.lastNearestCameraDist) {
         GammaBurstFx.lastNearestCameraDist = camDist;
      }

      boolean drew = false;
      // 0. Step 5.4 无破坏延迟星渊炮坑暗核掩膜（严格先于 Bucket 1 实心主柱绘制且 depthMask=false，令主柱稳立坑心）
      StellarisCraterAbyssRenderer.CraterDesc craterDesc = buildCraterDesc(fx, frame);
      if (craterDesc != null) {
         int span = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_CRATER_BODY);
         try {
            if (StellarisCraterAbyssRenderer.renderCrater(frame, ctx, craterDesc, true)) {
               GammaBurstFx.lastCraterActiveCount++;
               drew = true;
            }
         } finally {
            StellarisDiagnosticProfiler.endSub(span);
         }
      }
      // 1. 先绘制 Bucket 1 不透光实心主柱（唯一允许 depthMask=true 写入共享 D24 硬件深度！）
      int coreBodySpan = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_CORE_BODY);
      try {
         if (renderBeamCorePass(fx, frame, ctx, true)) {
            drew = true;
         }
      } finally {
         StellarisDiagnosticProfiler.endSub(coreBodySpan);
      }
      // 2. 再以 depthMask=false 绘制 Bucket 2 空中蓝图微暗托底（读 D24 自动躲在实心柱后、不污染深度）
      int fxBodySpan = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_FX_BODY);
      try {
         if (renderBeamFxPass(fx, frame, ctx, true)) {
            drew = true;
         }
      } finally {
         StellarisDiagnosticProfiler.endSub(fxBodySpan);
      }
      // 3. Step 5.3 Far-Face-Only 翻卷电离尘浪深靛烟灰吸光（禁用 D24 测试改由解析圆柱遮挡，绝不被实心柱掏洞）
      StellarisVolumetricDustRenderer.DustWaveDesc dustDesc = buildDustDesc(fx, frame);
      if (dustDesc != null) {
         int span = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_DUST_BODY);
         try {
            if (StellarisVolumetricDustRenderer.renderDust(frame, ctx, dustDesc, true)) {
               GammaBurstFx.lastDustActiveCount++;
               drew = true;
            }
         } finally {
            StellarisDiagnosticProfiler.endSub(span);
         }
      }
      // 3b. Step 5.4 高空扭曲电离残云柱深靛烟体（余韵期缓慢上升消散）
      StellarisVolumetricDustRenderer.ResidualPlumeDesc plumeDesc = buildResidualPlumeDesc(fx, frame);
      if (plumeDesc != null) {
         int span = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_PLUME_BODY);
         try {
            if (StellarisVolumetricDustRenderer.renderResidualPlume(frame, ctx, plumeDesc, true)) {
               GammaBurstFx.lastPlumeActiveCount++;
               drew = true;
            }
         } finally {
            StellarisDiagnosticProfiler.endSub(span);
         }
      }
      // 4. 最后以 depthMask=false 绘制先导校准几何暗核，彻底杜绝半透明凝结环误写深度反切主柱
      int preBodySpan = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_PRECURSOR_BODY);
      try {
         if (renderPrecursorPass(fx, frame, ctx, true)) {
            drew = true;
         }
      } finally {
         StellarisDiagnosticProfiler.endSub(preBodySpan);
      }
      return drew;
   }

   static boolean renderCustomHdr(GammaBurstFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      boolean drew = false;
      // 1. Bucket 1：不透光实心白热主柱（读共享 D24 + 自适应面剔除）
      int coreHdrSpan = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_CORE_HDR);
      try {
         if (renderBeamCorePass(fx, frame, ctx, false)) {
            drew = true;
         }
      } finally {
         StellarisDiagnosticProfiler.endSub(coreHdrSpan);
      }
      // 2. Bucket 2：外雾鞘 + 3 螺旋带 + 5 反旋条码壳 + 空中蓝图与动态光谱标尺 + 冲击环（读 D24 实现绕柱真前后遮挡）
      int fxHdrSpan = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_FX_HDR);
      try {
         if (renderBeamFxPass(fx, frame, ctx, false)) {
            drew = true;
         }
      } finally {
         StellarisDiagnosticProfiler.endSub(fxHdrSpan);
      }
      // 2b. Step 5.4 无破坏延迟星渊炮坑 3D 视差星海 + 阶梯黑曜岩壁熔脉 + 黑体唇缘（内置 6-ALU 实心主柱遮挡零穿柱）
      StellarisCraterAbyssRenderer.CraterDesc craterDesc = buildCraterDesc(fx, frame);
      if (craterDesc != null) {
         int span = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_CRATER_HDR);
         try {
            if (StellarisCraterAbyssRenderer.renderCrater(frame, ctx, craterDesc, false)) {
               drew = true;
            }
         } finally {
            StellarisDiagnosticProfiler.endSub(span);
         }
      }
      // 3. Step 5.3 Far-Face-Only 翻卷电离尘浪（主柱照亮内壁 + 1-Tap 自阴影 + Beer-Powder 银边 + 解析柱心遮挡）
      StellarisVolumetricDustRenderer.DustWaveDesc dustDesc = buildDustDesc(fx, frame);
      if (dustDesc != null) {
         int span = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_DUST_HDR);
         try {
            if (StellarisVolumetricDustRenderer.renderDust(frame, ctx, dustDesc, false)) {
               drew = true;
            }
         } finally {
            StellarisDiagnosticProfiler.endSub(span);
         }
      }
      // 3b. Step 5.4 高空扭曲电离残云柱 HDR 电离微光与顶部裂口反照
      StellarisVolumetricDustRenderer.ResidualPlumeDesc plumeDesc = buildResidualPlumeDesc(fx, frame);
      if (plumeDesc != null) {
         int span = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_PLUME_HDR);
         try {
            if (StellarisVolumetricDustRenderer.renderResidualPlume(frame, ctx, plumeDesc, false)) {
               drew = true;
            }
         } finally {
            StellarisDiagnosticProfiler.endSub(span);
         }
      }
      // 4. Step 5.3 可复用 octLod 3D 体积分形闪电（绕柱 3~6 道，顶扣 3D 浮雕环、底钉真实地表、解析柱心遮挡）
      int lgtSpan = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_LIGHTNING);
      try {
         if (renderVolumetricLightning(fx, frame, ctx)) {
            drew = true;
         }
      } finally {
         StellarisDiagnosticProfiler.endSub(lgtSpan);
      }
      // 5. Step 5.1 先导校准几何
      int preHdrSpan = StellarisDiagnosticProfiler.beginSub(StellarisDiagnosticProfiler.SubStage.GAMMA_PRECURSOR_HDR);
      try {
         if (renderPrecursorPass(fx, frame, ctx, false)) {
            drew = true;
         }
      } finally {
         StellarisDiagnosticProfiler.endSub(preHdrSpan);
      }
      return drew;
   }

   /** 构建 Step 5.4 可复用无破坏延迟星渊炮坑描述符（贯地瞬间撕开、光柱抽丝熄灭后展现无底深渊、余韵末段以维度缝合线平滑愈合）。 */
   @Nullable
   private static StellarisCraterAbyssRenderer.CraterDesc buildCraterDesc(GammaBurstFx fx, FxFrame frame) {
      if (!StellarisShaders.craterAbyssReady()) {
         return null;
      }
      float t = fx.age(frame.partialTick);
      float warn = fx.spec.warningTicks();
      float beamEnd = warn + fx.spec.beamTicks();
      float total = fx.spec.totalTicks();
      float cancel = fx.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F || t < warn - 0.1F || t > total - 0.5F) {
         return null;
      }

      ensureBeamMeshesBuilt(fx, frame);
      float afterProg = (t >= beamEnd) ? GammaBurstFx.clamp01((t - beamEnd) / Math.max(1.0F, total - beamEnd)) : 0.0F;
      float openScale = GammaBurstFx.smoothstep(0.0F, 2.8F, t - warn) * (1.0F - GammaBurstFx.smoothstep(0.58F, 0.98F, afterProg));
      if (openScale <= 0.004F) {
         return null;
      }

      float closureFrac = GammaBurstFx.clamp01((afterProg - 0.54F) / 0.44F);
      float sutureGlow = (afterProg > 0.54F) ? (float)Math.sin(closureFrac * Math.PI) : 0.0F;
      float coolingProg = GammaBurstFx.clamp01(afterProg / 0.94F);
      float alpha = GammaBurstFx.smoothstep(-0.1F, 1.1F, t - warn) * (1.0F - GammaBurstFx.smoothstep(0.92F, 1.0F, afterProg)) * cancel;
      if (alpha <= 0.003F) {
         return null;
      }

      float strikeR = fx.spec.radius() * Math.max(0.55F, Math.min(1.65F, fx.spec.visualScale()));
      float craterR = Math.max(1.25F, strikeR * 0.56F * Math.max(0.65F, fx.layout.ceilingScale()));
      float outerR = craterR * 1.78F;
      float pitDepth = Math.max(4.5F, craterR * 2.55F);
      float topLift = Math.min(3.2F, Math.max(1.8F, strikeR * 0.45F));
      float botDepth = Math.min(8.2F, Math.max(2.6F, fx.stepDownDepth + 1.4F));

      float activeCoreR = fx.lastBeamState.active()
         ? Math.max(0.08F, fx.lastBeamState.coreRadius() * fx.lastBeamState.radiusFactor())
         : 0.0F;

      Vec3 g = fx.spec.groundPos();
      return new StellarisCraterAbyssRenderer.CraterDesc(
         g,
         outerR,
         craterR,
         pitDepth,
         topLift,
         botDepth,
         openScale,
         coolingProg,
         alpha,
         fx.seed01,
         sutureGlow,
         activeCoreR,
         g.y - fx.stepDownDepth,
         g.y + fx.layout.beamTopRelY(),
         true
      );
   }

   /** 构建 Step 5.4 高空扭曲电离残云柱描述符（与主柱收尾抽丝无缝交接，沿原柱轴缓慢上升扭曲散逸）。 */
   @Nullable
   private static StellarisVolumetricDustRenderer.ResidualPlumeDesc buildResidualPlumeDesc(GammaBurstFx fx, FxFrame frame) {
      if (!StellarisShaders.gammaDustReady()) {
         return null;
      }
      float t = fx.age(frame.partialTick);
      float warn = fx.spec.warningTicks();
      float beamEnd = warn + fx.spec.beamTicks();
      float total = fx.spec.totalTicks();
      float cancel = fx.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F || t < beamEnd - 2.2F || t > total - 0.5F) {
         return null;
      }

      ensureBeamMeshesBuilt(fx, frame);
      float afterProg = GammaBurstFx.clamp01((t - beamEnd) / Math.max(10.0F, total - beamEnd));
      float alpha = GammaBurstFx.smoothstep(beamEnd - 2.2F, beamEnd + 2.6F, t) * (1.0F - GammaBurstFx.smoothstep(0.60F, 1.0F, afterProg)) * cancel;
      if (alpha <= 0.003F) {
         return null;
      }

      float strikeR = fx.spec.radius() * Math.max(0.55F, Math.min(1.65F, fx.spec.visualScale()));
      float baseColR = Math.max(0.85F, strikeR * 0.30F * fx.layout.ceilingScale());
      float swayAmp = Math.min(2.35F, Math.max(0.45F, strikeR * 0.34F * fx.layout.ceilingScale()));
      float outerR = Math.max(3.4F, baseColR * 2.2F + swayAmp * 1.35F);
      float maxH = Math.max(3.2F, fx.layout.beamTopRelY());
      float riftTopGlow = fx.spec.skyOpen() ? (1.05F * (1.0F - afterProg * 0.85F)) : (0.28F * (1.0F - afterProg));

      float activeCoreR = fx.lastBeamState.active()
         ? Math.max(0.08F, fx.lastBeamState.coreRadius() * fx.lastBeamState.radiusFactor())
         : 0.0F;

      Vec3 g = fx.spec.groundPos();
      return new StellarisVolumetricDustRenderer.ResidualPlumeDesc(
         g,
         baseColR,
         swayAmp,
         outerR,
         maxH,
         -0.45F,
         afterProg,
         riftTopGlow,
         fx.seed01,
         alpha,
         activeCoreR,
         g.y - fx.stepDownDepth,
         g.y + fx.layout.beamTopRelY()
      );
   }

   /** 构建 Step 5.3 翻卷电离尘浪实时描述符（贯地首帧炸开外推至 2.35×R，并在余韵期继续翻涌散去）。 */
   @Nullable
   private static StellarisVolumetricDustRenderer.DustWaveDesc buildDustDesc(GammaBurstFx fx, FxFrame frame) {
      if (!StellarisShaders.gammaDustReady()) {
         return null;
      }
      float t = fx.age(frame.partialTick);
      float warn = fx.spec.warningTicks();
      float beamEnd = warn + fx.spec.beamTicks();
      float total = fx.spec.totalTicks();
      float dustEnd = Math.min(total - 1.0F, beamEnd + 16.0F);
      float cancel = fx.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F || t < warn - 0.35F || t > dustEnd) {
         return null;
      }

      ensureBeamMeshesBuilt(fx, frame);
      float sinceIgn = Math.max(0.0F, t - warn);
      float expandProg = GammaBurstFx.clamp01(sinceIgn / Math.max(8.0F, dustEnd - warn));
      float expandEase = 1.0F - (float)Math.pow(1.0F - expandProg, 2.35);

      float strikeR = fx.spec.radius() * Math.max(0.55F, Math.min(1.65F, fx.spec.visualScale()));
      float activeCoreR = fx.lastBeamState.active()
         ? Math.max(0.08F, fx.lastBeamState.coreRadius() * fx.lastBeamState.radiusFactor())
         : 0.0F;

      float innerR = Math.max(0.65F, activeCoreR * 0.88F);
      float torusR = strikeR * (0.58F + 1.38F * expandEase);
      float outerR = torusR + strikeR * (0.48F + 0.34F * expandEase);
      float maxH = Math.min(
         Math.max(1.8F, fx.layout.beamTopRelY() * 0.78F),
         Math.max(2.1F, strikeR * (0.72F + 0.30F * expandEase) * fx.layout.ceilingScale())
      );
      float botRelY = -Math.min(2.6F, fx.stepDownDepth * 0.48F);

      float beamPower = fx.lastBeamState.active()
         ? (0.35F + 1.05F * fx.lastBeamState.beamEnv() + 0.35F * fx.lastBeamState.ignFlash())
         : (0.28F * (1.0F - expandProg));
      float alpha = GammaBurstFx.smoothstep(-0.35F, 1.35F, t - warn) * (1.0F - GammaBurstFx.smoothstep(0.58F, 1.0F, expandProg)) * cancel;
      if (alpha <= 0.003F) {
         return null;
      }

      Vec3 g = fx.spec.groundPos();
      return new StellarisVolumetricDustRenderer.DustWaveDesc(
         g,
         innerR,
         torusR,
         outerR,
         maxH,
         botRelY,
         expandProg,
         beamPower,
         fx.seed01,
         alpha,
         activeCoreR,
         g.y - fx.stepDownDepth,
         g.y + fx.layout.beamTopRelY()
      );
   }

   /** 构建并绘制绕柱 3~6 道可复用 octLod 3D 体积分形闪电（错峰高频重劈，顶扣浮雕环、底钉真实地形）。 */
   private static boolean renderVolumetricLightning(GammaBurstFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (!StellarisShaders.lightningReady() || fx.lightningAnchors.length == 0) {
         return false;
      }
      float t = fx.age(frame.partialTick);
      float warn = fx.spec.warningTicks();
      float beamEnd = warn + fx.spec.beamTicks();
      float cancel = fx.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F || t < warn - 0.4F || t > beamEnd + 3.0F) {
         return false;
      }

      ensureBeamMeshesBuilt(fx, frame);
      float macroEnv = GammaBurstFx.smoothstep(-0.35F, 0.85F, t - warn) * (1.0F - GammaBurstFx.smoothstep(beamEnd - 1.5F, beamEnd + 3.0F, t)) * cancel;
      if (macroEnv <= 0.004F) {
         return false;
      }

      Vec3 g = fx.spec.groundPos();
      float activeCoreR = fx.lastBeamState.active()
         ? Math.max(0.08F, fx.lastBeamState.coreRadius() * fx.lastBeamState.radiusFactor())
         : 0.0F;
      float occBotY = (float)(g.y - fx.stepDownDepth);
      float occTopY = (float)(g.y + fx.layout.beamTopRelY());

      GammaBurstFx.BOLT_SCRATCH.clear();
      float sinceIgn = Math.max(0.0F, t - warn);
      float firstImpactBoost = 1.0F - GammaBurstFx.clamp01(sinceIgn / 3.0F);

      for (int i = 0; i < fx.lightningAnchors.length; i++) {
         GammaBurstPattern.LightningAnchor anchor = fx.lightningAnchors[i];
         Vec3 topPos = anchor.topWorld();
         Vec3 botPos = fx.lightningGroundSnapped[i];
         float boltLen = (float)topPos.distanceTo(botPos);
         if (boltLen < 1.2F) {
            continue;
         }

         // 无缝时钟：首拍齐发（各自锁死 strikeIdx=0 持续 2.6~4.8t 后平滑收尾），再自然转入错峰高频重劈（零路径跳变与亮度断层）
         float firstDelay = anchor.phaseOffset01() * 0.35F;
         float firstStrikeDur = 2.6F + anchor.phaseOffset01() * 2.2F;
         int strikeIdx;
         float leaderProg;
         float pulseEnv;
         if (sinceIgn < firstStrikeDur) {
            strikeIdx = 0;
            float localAge = Math.max(0.0F, sinceIgn - firstDelay);
            float localFrac = GammaBurstFx.clamp01(sinceIgn / firstStrikeDur);
            leaderProg = GammaBurstFx.clamp01((localAge + 0.15F) / 0.72F);
            pulseEnv = GammaBurstFx.smoothstep(0.0F, 0.04F, localFrac)
               * (1.0F - GammaBurstFx.smoothstep(0.66F, 0.98F, localFrac))
               * (1.0F + 0.38F * firstImpactBoost);
         } else {
            float restrikeT = (sinceIgn - firstStrikeDur) / anchor.cycleTicks();
            int subIdx = (int)Math.floor(restrikeT);
            float cycleFrac = restrikeT - subIdx;
            strikeIdx = 1 + subIdx;
            leaderProg = GammaBurstFx.clamp01(cycleFrac / 0.16F);
            pulseEnv = GammaBurstFx.smoothstep(0.0F, 0.05F, cycleFrac) * (1.0F - GammaBurstFx.smoothstep(0.58F, 0.96F, cycleFrac));
         }
         float boltAlpha = macroEnv * pulseEnv;
         if (boltAlpha <= 0.008F) {
            continue;
         }

         float boltSeed = anchor.seedBase() * 23.7F + strikeIdx * 7.31F + i * 3.17F;
         float baseRadius = 0.072F * anchor.radiusScale() * (1.0F + 0.25F * firstImpactBoost);
         float swayAmp = Math.min(2.65F, boltLen * 0.115F) * anchor.swayScale();
         float boxHalfW = Math.max(2.6F, swayAmp * 2.35F);
         int tintRgb = (i % 2 == 0) ? GammaBurstFx.COL_CYAN : GammaBurstFx.COL_VIOLET;
         float hdrGain = (1.15F + 0.45F * firstImpactBoost) * (0.82F + 0.36F * pulseEnv);

         GammaBurstFx.BOLT_SCRATCH.add(new StellarisLightningRenderer.BoltDesc(
            topPos,
            botPos,
            baseRadius,
            swayAmp,
            boxHalfW,
            anchor.branchCount(),
            boltSeed,
            leaderProg,
            tintRgb,
            hdrGain,
            boltAlpha,
            activeCoreR > 0.02F ? g : null,
            activeCoreR,
            occBotY,
            occTopY
         ));
      }

      if (GammaBurstFx.BOLT_SCRATCH.isEmpty()) {
         return false;
      }
      boolean drew = StellarisLightningRenderer.renderBolts(frame, ctx, GammaBurstFx.BOLT_SCRATCH);
      if (drew) {
         GammaBurstFx.lastLightningBoltCount += GammaBurstFx.BOLT_SCRATCH.size();
      }
      GammaBurstFx.BOLT_SCRATCH.clear();
      return drew;
   }

   /** Bucket 1 渲染入口：自适应背面剔除（柱外 GL_BACK 防重绘发灰，柱内自动切 GL_FRONT 防消失）+ 共享 D24 读写。 */
   private static boolean renderBeamCorePass(GammaBurstFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx, boolean bodyPass) {
      ShaderInstance shader = bodyPass ? StellarisShaders.gammaBeamCoreBody : StellarisShaders.gammaBeamCoreHdr;
      if (shader == null) {
         return false;
      }
      ensureBeamMeshesBuilt(fx, frame);
      if (fx.coreVbo == null || fx.coreVertexCount <= 0 || !fx.lastBeamState.active()) {
         return false;
      }

      float activeCoreR = Math.max(0.08F, fx.lastBeamState.coreRadius() * fx.lastBeamState.radiusFactor());
      double horizDist = Math.hypot(frame.camera.x - fx.spec.groundPos().x, frame.camera.z - fx.spec.groundPos().z);
      boolean insideCore = horizDist <= activeCoreR + 0.35;

      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(bodyPass);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }

      RenderSystem.enableCull();
      GL11.glCullFace(insideCore ? GL11.GL_FRONT : GL11.GL_BACK);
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
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
      shader.setSampler("Sampler2", ctx.blackbodyTex());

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
         GammaBurstFx.wrapMod64(frame.camera.x), GammaBurstFx.wrapMod64(frame.camera.y), GammaBurstFx.wrapMod64(frame.camera.z), (float)(ctx.frameCounter() & 4095)
      );
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("BeamParams").set(
         bodyPass ? 0.0F : 1.0F,
         1.0F,
         bodyPass ? 0.0F : 0.00028F,
         insideCore ? 1.0F : 0.0F
      );
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);

      fx.coreVbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         fx.coreVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   /** Bucket 2 渲染入口：外雾鞘 + 3 螺旋带 + 5 条码壳 + 空中毫米级蓝图/光谱标尺 + 冲击激波环（始终读 D24 且禁深写）。 */
   private static boolean renderBeamFxPass(GammaBurstFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx, boolean bodyPass) {
      ShaderInstance shader = bodyPass ? StellarisShaders.gammaBeamFxBody : StellarisShaders.gammaBeamFxHdr;
      if (shader == null) {
         return false;
      }
      ensureBeamMeshesBuilt(fx, frame);
      if (fx.fxVbo == null || fx.fxVertexCount <= 0 || !fx.lastBeamState.active()) {
         return false;
      }
      if (bodyPass && fx.lastBeamState.schematicUnfold() <= 0.01F) {
         return false;
      }

      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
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
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
      shader.setSampler("Sampler2", ctx.blackbodyTex());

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
         GammaBurstFx.wrapMod64(frame.camera.x), GammaBurstFx.wrapMod64(frame.camera.y), GammaBurstFx.wrapMod64(frame.camera.z), (float)(ctx.frameCounter() & 4095)
      );
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("FxParams").set(
         bodyPass ? 0.0F : 1.0F,
         1.0F,
         0.0F,
         fx.lastBeamState.schematicHalfW()
      );
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);

      fx.fxVbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         fx.fxVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   private static boolean renderPrecursorPass(GammaBurstFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx, boolean bodyPass) {
      ShaderInstance shader = bodyPass ? StellarisShaders.gammaPrecursorBody : StellarisShaders.gammaPrecursorHdr;
      if (shader == null) {
         return false;
      }

      int frameSeq = StellarisManager.renderFrameSeq();
      if (fx.precursorBuiltFrame != frameSeq) {
         fx.precursorBuiltFrame = frameSeq;
         GammaBurstPrecursorMesh.rebuildPrecursorMesh(fx, frame);
      }
      if (fx.precursorVbo == null || fx.precursorVertexCount <= 0) {
         return false;
      }

      // 先导校准几何均为半透明/细光丝：始终只读共享 D24（depthMask=false），绝不误写深度反切 Bucket 1 实心主柱
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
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
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());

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
      shader.safeGetUniform("PrecParams").set(bodyPass ? 0.0F : 1.0F, 1.0F, bodyPass ? 0.0F : 0.00022F, 0.0F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), 0.0F, 0.0F, 0.0F);

      fx.precursorVbo.bind();
      shader.apply();
      try {
         fx.precursorVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   /** 每帧重建一次先导校准几何 VBO（body 与 hdr 零重传共享）：激光标线 + 先导能量弹 + 阵列星芒 + 3 层凝结激波环 + 裂口伴生细星丝。 */
}
