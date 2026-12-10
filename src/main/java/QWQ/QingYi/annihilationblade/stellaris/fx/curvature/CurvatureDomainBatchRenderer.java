package QWQ.QingYi.annihilationblade.stellaris.fx.curvature;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisTemporalRequest;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.pattern.CurvaturePattern;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLCapabilities;

import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisEntityMeshCapture;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisLightningRenderer;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisGravityFunnelRenderer;
/**
 * SE 4「曲率撕裂」单帧合批焦散调制、漏斗/约束环/量子重影/赤道环网格、时间重投影与场景/光学提交器（Step 9.2 自 {@link CurvatureDomainFx} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class CurvatureDomainBatchRenderer {
   private CurvatureDomainBatchRenderer() {
   }

   static boolean renderSceneModulate(CurvatureDomainFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ShaderInstance shader = StellarisShaders.curvatureCaustic;
      if (shader == null || ctx.quality().curvatureDetailTier() <= 0) {
         return false;
      }
      float alpha = fx.effectiveAlpha(frame.partialTick);
      float expand = fx.effectiveExpandProgress(frame.partialTick);
      if (alpha <= 0.002F || expand <= 0.005F) {
         return false;
      }
      VertexBuffer cubeVbo = StellarisLightningRenderer.ensureUnitCubeVbo();
      if (cubeVbo == null) {
         return false;
      }

      ClientLevel level = Minecraft.getInstance().level;
      Vec3 center = fx.resolveCenter(level, frame.partialTick);
      float activeR = fx.radius * expand;
      StellarisPass.ScreenRect visRect = StellarisPass.projectSphereRect(frame, center, activeR * 1.15F);
      if (visRect != null && visRect.empty()) {
         return false;
      }

      Vector3f centerRel = frame.rel(center);
      int maxWells = Math.min(fx.maxWellsCap, ctx.quality().curvatureMaxWells());
      int wellCount = 0;
      Arrays.fill(CurvatureDomainFx.BUF_CAUSTIC_POS_RAD, 0.0F);
      Arrays.fill(CurvatureDomainFx.BUF_CAUSTIC_STATE, 0.0F);
      for (int i = 0; i < fx.wells.size() && wellCount < maxWells; i++) {
         CurvatureDomainFx.WellSlot slot = fx.wells.get(i);
         Vec3 wf = fx.resolveWellFeet(level, slot, frame.partialTick);
         Vector3f wRel = frame.rel(wf);
         float strainNorm = Mth.clamp(slot.strainMarks / (float)Math.max(1, fx.burstMarksThreshold), 0.0F, 1.0F);
         int o = wellCount * 4;
         CurvatureDomainFx.BUF_CAUSTIC_POS_RAD[o]     = wRel.x;
         CurvatureDomainFx.BUF_CAUSTIC_POS_RAD[o + 1] = wRel.y;
         CurvatureDomainFx.BUF_CAUSTIC_POS_RAD[o + 2] = wRel.z;
         CurvatureDomainFx.BUF_CAUSTIC_POS_RAD[o + 3] = slot.wellRadius;

         CurvatureDomainFx.BUF_CAUSTIC_STATE[o]     = strainNorm;
         CurvatureDomainFx.BUF_CAUSTIC_STATE[o + 1] = slot.subProgress;
         CurvatureDomainFx.BUF_CAUSTIC_STATE[o + 2] = 1.0F;
         CurvatureDomainFx.BUF_CAUSTIC_STATE[o + 3] = slot.seed01;
         wellCount++;
      }

      float camFx = (float)(frame.camera.x - Math.floor(frame.camera.x / 64.0) * 64.0);
      float camFy = (float)(frame.camera.y - Math.floor(frame.camera.y / 64.0) * 64.0);
      float camFz = (float)(frame.camera.z - Math.floor(frame.camera.z / 64.0) * 64.0);

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableCull();
      GL11.glCullFace(GL11.GL_FRONT);
      GLCapabilities caps = GL.getCapabilities();
      boolean depthClampSupported = caps.OpenGL32 || caps.GL_ARB_depth_clamp;
      if (depthClampSupported) {
         GL11.glEnable(GL32.GL_DEPTH_CLAMP);
      }

      RenderSystem.setShaderTexture(0, ctx.depthTex());
      shader.setSampler("Sampler0", ctx.depthTex());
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
      shader.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(ctx.frameCounter() & 4095));
      shader.safeGetUniform("DomainBox").set(centerRel.x, centerRel.y, centerRel.z, fx.radius);
      shader.safeGetUniform("DomainExt").set(Math.min(18.0F, fx.radius * 0.78F), Math.min(24.0F, fx.radius * 0.92F), expand, alpha);
      shader.safeGetUniform("CausticMeta").set(
         (float)wellCount,
         StellarisPhaseState.bladePhase(),
         (float)ctx.quality().curvatureDetailTier(),
         fx.seed01
      );

      cubeVbo.bind();
      shader.apply();
      try {
         // 双保险锁死单 Pass 硬件明暗同混方程（out = dst * (srcRGB + srcA)）
         RenderSystem.enableBlend();
         GL14.glBlendFuncSeparate(GL11.GL_DST_COLOR, GL11.GL_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
         int programId = shader.getId();
         StellarisPipeline.bindNoise3D(programId, ctx.noise3dTex());
         StellarisPipeline.uploadVec4Array(programId, "WellPosRad", CurvatureDomainFx.BUF_CAUSTIC_POS_RAD);
         StellarisPipeline.uploadVec4Array(programId, "WellState", CurvatureDomainFx.BUF_CAUSTIC_STATE);
         cubeVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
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

   // ───────────────────────────── Stage 2a GEOMETRY：全场景单帧合批（3D 漏斗 / 双交叉囚笼 / 层 A 量子重影 / 赤道环） ─────────────────────────────


   static boolean renderCustomBody(CurvatureDomainFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      int seq = StellarisManager.renderFrameSeq();
      if (CurvatureDomainFx.lastCustomBodyFrame == seq) {
         return false;
      }
      CurvatureDomainFx.lastCustomBodyFrame = seq;
      if (ctx.quality().curvatureDetailTier() <= 0) {
         return false;
      }
      prepareCustomBatch(frame, ctx.quality());
      boolean drew = false;
      // ① 64×64 真 3D 爱因斯坦重力漏斗（写共享 D24，实现深邃漏斗壁前后硬件真自遮挡）
      if (!CurvatureDomainFx.FUNNEL_DESCS.isEmpty() && StellarisShaders.curvatureFunnelReady()) {
         int n = StellarisGravityFunnelRenderer.renderFunnels(frame, ctx, CurvatureDomainFx.FUNNEL_DESCS, true);
         CurvatureDomainFx.lastFunnelCount = n;
         drew |= (n > 0);
      } else {
         CurvatureDomainFx.lastFunnelCount = 0;
      }
      // ② 双交叉倾斜自旋 3D 约束环 × 锁扣（同帧构建单 VBO 并写共享 D24）
      if (!CurvatureDomainFx.CAGE_DESCS.isEmpty() && StellarisShaders.curvatureCageReady()) {
         int n = StellarisCurvatureCageRenderer.renderCages(frame, ctx, CurvatureDomainFx.CAGE_DESCS, true);
         CurvatureDomainFx.lastCageCount = n;
         drew |= (n > 0);
      } else {
         CurvatureDomainFx.lastCageCount = 0;
      }
      // ③ 领域赤道 144 刻度游标环 & 4 方位锚桩（全场景合批 VBO）
      drew |= renderBatchedRings(frame, ctx, true);
      return drew;
   }

   static boolean renderCustomHdr(CurvatureDomainFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      int seq = StellarisManager.renderFrameSeq();
      if (CurvatureDomainFx.lastCustomHdrFrame == seq) {
         return false;
      }
      CurvatureDomainFx.lastCustomHdrFrame = seq;
      if (ctx.quality().curvatureDetailTier() <= 0) {
         return false;
      }
      prepareCustomBatch(frame, ctx.quality());
      boolean drew = false;
      // ① 64×64 真 3D 重力漏斗 HDR 弯曲时空网格与喉底漩涡（GL_LEQUAL 读共享 D24 自遮挡）
      if (!CurvatureDomainFx.FUNNEL_DESCS.isEmpty() && StellarisShaders.curvatureFunnelReady()) {
         drew |= (StellarisGravityFunnelRenderer.renderFunnels(frame, ctx, CurvatureDomainFx.FUNNEL_DESCS, false) > 0);
      }
      // ② 双交叉倾斜自旋 3D 约束环 HDR 充能弧与 6 谱薄膜（复用同帧 VBO，GL_LEQUAL 读共享 D24）
      if (!CurvatureDomainFx.CAGE_DESCS.isEmpty() && StellarisShaders.curvatureCageReady()) {
         drew |= (StellarisCurvatureCageRenderer.renderCages(frame, ctx, CurvatureDomainFx.CAGE_DESCS, false) > 0);
      }
      // ③ 层 A · 真 3D 活体/晶化量子时间相移重影（前导冷青蓝移 + 滞后多普勒红移双切片）
      if (!CurvatureDomainFx.GHOST_DESCS.isEmpty() && StellarisShaders.curvatureGhostReady()) {
         int n = StellarisCurvatureGhostRenderer.renderGhosts(frame, ctx, CurvatureDomainFx.GHOST_DESCS);
         CurvatureDomainFx.lastGhostCount = n;
         drew |= (n > 0);
      } else {
         CurvatureDomainFx.lastGhostCount = 0;
      }
      // ④ 领域赤道 144 刻度游标环 & 4 方位锚桩 HDR
      drew |= renderBatchedRings(frame, ctx, false);
      return drew;
   }

   /** 同帧一次性收集全部活跃曲率领域的重力漏斗、双交叉约束环与层 A 量子重影描述符（零 GC 复用列表）。 */
   private static void prepareCustomBatch(FxFrame frame, StellarisQuality.Spec quality) {
      int seq = StellarisManager.renderFrameSeq();
      if (CurvatureDomainFx.lastGeoPrepFrame == seq) {
         return;
      }
      CurvatureDomainFx.lastGeoPrepFrame = seq;
      CurvatureDomainFx.FUNNEL_DESCS.clear();
      CurvatureDomainFx.CAGE_DESCS.clear();
      CurvatureDomainFx.GHOST_DESCS.clear();
      CurvatureDomainFx.GEO_DOMAINS.clear();

      StellarisManager.collectActive(CurvatureDomainFx.class, CurvatureDomainFx.GEO_DOMAINS);
      if (CurvatureDomainFx.GEO_DOMAINS.isEmpty()) {
         return;
      }
      CurvatureDomainFx.GEO_DOMAINS.sort((a, b) -> {
         int c = Boolean.compare(a.isCancelling(), b.isCancelling());
         if (c != 0) {
            return c;
         }
         return Double.compare(a.targetOrigin.distanceToSqr(frame.camera), b.targetOrigin.distanceToSqr(frame.camera));
      });

      ClientLevel level = Minecraft.getInstance().level;
      long gameTick = level != null ? level.getGameTime() : 0L;
      int globalWellCap = Math.min(CurvatureDomainFx.MAX_WELLS, quality.curvatureMaxWells());
      int tier = quality.curvatureDetailTier();
      int totalWells = 0;
      int domUsed = 0;

      for (int i = 0; i < CurvatureDomainFx.GEO_DOMAINS.size() && domUsed < CurvatureDomainFx.MAX_DOMAINS; i++) {
         CurvatureDomainFx dom = CurvatureDomainFx.GEO_DOMAINS.get(i);
         float alpha = dom.effectiveAlpha(frame.partialTick);
         float expand = dom.effectiveExpandProgress(frame.partialTick);
         if (alpha <= 0.003F || expand <= 0.04F) {
            continue;
         }
         domUsed++;
         int perDomLimit = Math.min(dom.maxWellsCap, globalWellCap);
         int addedForDom = 0;
         for (int w = 0; w < dom.wells.size() && totalWells < globalWellCap && addedForDom < perDomLimit; w++) {
            CurvatureDomainFx.WellSlot slot = dom.wells.get(w);
            Vec3 wf = dom.resolveWellFeet(level, slot, frame.partialTick);
            float strainNorm = Mth.clamp(slot.strainMarks / (float)Math.max(1, dom.burstMarksThreshold), 0.0F, 1.0F);
            float expandFactor = Mth.lerp(expand, 0.38F, 1.0F);
            // Step 6.3：实时融合服务端 collapsingPending 与 CurvatureCollapseFx 亚帧级虫洞捏缩进度
            float livePinch = Math.max(
               slot.pinchProgress,
               CurvatureCollapseFx.queryActivePinchProgress(slot.entityId, frame.partialTick)
            );

            // 1) 64×64 真 3D 爱因斯坦橡胶膜重力漏斗
            float funnelRadius = slot.wellRadius * 1.55F * Mth.lerp(expand, 0.50F, 1.0F);
            float sinkDepth = Mth.lerp(strainNorm, 1.55F, 4.65F) * expandFactor;
            float neckRadius = Mth.lerp(strainNorm, 0.54F, 0.32F);
            CurvatureDomainFx.FUNNEL_DESCS.add(new StellarisGravityFunnelRenderer.FunnelDesc(
               wf,
               funnelRadius,
               sinkDepth,
               neckRadius,
               strainNorm,
               slot.subProgress,
               alpha,
               slot.seed01,
               livePinch,
               slot.terrainGrid16
            ));

            // 2) 双交叉倾斜自旋 3D 约束环 × 锁扣
            Vec3 bodyCenter = wf.add(0.0, slot.targetHeight * 0.54, 0.0);
            float cageRadius = Math.max(0.74F, slot.targetWidth * 0.92F + 0.36F);
            CurvatureDomainFx.CAGE_DESCS.add(new StellarisCurvatureCageRenderer.CageDesc(
               bodyCenter,
               cageRadius,
               strainNorm,
               slot.subProgress,
               livePinch,
               alpha,
               slot.seed01
            ));

            // 3) 层 A · 3D 活体量子时间相移重影（前导蓝移 + 滞后红移双切片）
            StellarisEntityMeshCapture.CapturedMesh mesh = null;
            if (slot.virtualDebug) {
               mesh = slot.virtualProxyMesh;
            } else {
               Entity e = level != null ? level.getEntity(slot.entityId) : null;
               LivingEntity living = (e instanceof LivingEntity le && le.isAlive()) ? le : null;
               long entitySeed = dom.seed ^ (slot.entityId * 0x9E3779B9L);
               mesh = StellarisCurvatureGhostRenderer.obtainOrCapture(
                  living, slot.entityId, slot.targetWidth, slot.targetHeight, entitySeed, gameTick
               );
            }
            if (mesh != null && mesh.triCount > 0) {
               float ghostAlpha = alpha * (tier >= 2 ? 1.0F : 0.78F);
               CurvatureDomainFx.GHOST_DESCS.add(new StellarisCurvatureGhostRenderer.GhostDesc(
                  mesh,
                  wf,
                  strainNorm,
                  ghostAlpha,
                  slot.seed01
               ));
            }

            totalWells++;
            addedForDom++;
         }
      }
   }

   private static boolean renderBatchedRings(FxFrame frame, StellarisPipeline.RenderContext ctx, boolean bodyPass) {
      if (ctx.quality().curvatureDetailTier() <= 0) {
         return false;
      }
      ShaderInstance shader = bodyPass ? StellarisShaders.curvatureRingBody : StellarisShaders.curvatureRingHdr;
      if (shader == null) {
         return false;
      }
      int seq = StellarisManager.renderFrameSeq();
      if (CurvatureDomainFx.builtRingBatchFrame != seq) {
         CurvatureDomainFx.builtRingBatchFrame = seq;
         CurvatureDomainFx.builtRingBatchHasGeo = buildRingBatchForFrame(frame);
      }
      if (!CurvatureDomainFx.builtRingBatchHasGeo || CurvatureDomainFx.sharedRingVbo == null || CurvatureDomainFx.builtRingBatchAlpha <= 0.002F) {
         return false;
      }

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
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
      shader.safeGetUniform("RingParams").set(bodyPass ? 0.0F : 1.0F, 1.0F, CurvatureDomainFx.builtRingBatchCamInside ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), 0.0F, 0.0F, 0.0F);

      CurvatureDomainFx.sharedRingVbo.bind();
      shader.apply();
      try {
         CurvatureDomainFx.sharedRingVbo.draw();
      } finally {
         shader.clear();
         VertexBuffer.unbind();
      }
      return true;
   }

   private static boolean buildRingBatchForFrame(FxFrame frame) {
      CurvatureDomainFx.builtRingBatchAlpha = 0.0F;
      CurvatureDomainFx.builtRingBatchCamInside = false;
      if (CurvatureDomainFx.GEO_DOMAINS.isEmpty()) {
         return false;
      }

      ClientLevel level = Minecraft.getInstance().level;
      if (CurvatureDomainFx.sharedRingVbo == null) {
         CurvatureDomainFx.sharedRingVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      builder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);

      int emitted = 0;
      for (int d = 0; d < CurvatureDomainFx.GEO_DOMAINS.size() && emitted < CurvatureDomainFx.MAX_DOMAINS; d++) {
         CurvatureDomainFx dom = CurvatureDomainFx.GEO_DOMAINS.get(d);
         float alpha = dom.effectiveAlpha(frame.partialTick);
         float expand = dom.effectiveExpandProgress(frame.partialTick);
         if (alpha <= 0.002F || expand <= 0.08F) {
            continue;
         }
         Vec3 center = dom.resolveCenter(level, frame.partialTick);
         Vec3 fwd = dom.resolveForward(level, frame.partialTick);
         float activeR = dom.radius * expand;
         StellarisPass.ScreenRect visRect = StellarisPass.projectSphereRect(frame, center, activeR * 1.12F);
         if (visRect != null && visRect.empty()) {
            continue;
         }

         Vector3f cRel = frame.rel(center);
         if (cRel.lengthSquared() < (activeR * activeR)) {
            CurvatureDomainFx.builtRingBatchCamInside = true;
         }
         CurvatureDomainFx.builtRingBatchAlpha = Math.max(CurvatureDomainFx.builtRingBatchAlpha, alpha);

         // 1. 赤道悬浮双轨 144 刻度游标环（带微倾外展面，各领域自身 alpha 编码进顶点透明度）
         float ringR = activeR * 0.992F;
         float ringHalfH = Mth.clamp(activeR * 0.028F, 0.26F, 0.62F);
         float eqY = cRel.y + 1.15F;
         float ringA = 0.92F * alpha;
         for (int i = 0; i < CurvatureDomainFx.RING_SEGMENTS; i++) {
            float u0 = i / (float)CurvatureDomainFx.RING_SEGMENTS;
            float u1 = (i + 1) / (float)CurvatureDomainFx.RING_SEGMENTS;
            double a0 = u0 * Math.PI * 2.0;
            double a1 = u1 * Math.PI * 2.0;
            float c0 = (float)Math.cos(a0);
            float s0 = (float)Math.sin(a0);
            float c1 = (float)Math.cos(a1);
            float s1 = (float)Math.sin(a1);

            float dip0 = Mth.clamp((float)(c0 * fwd.x + s0 * fwd.z) * 0.5F + 0.5F, 0.0F, 1.0F);
            float dip1 = Mth.clamp((float)(c1 * fwd.x + s1 * fwd.z) * 0.5F + 0.5F, 0.0F, 1.0F);

            float x0 = cRel.x + c0 * ringR;
            float z0 = cRel.z + s0 * ringR;
            float x1 = cRel.x + c1 * ringR;
            float z1 = cRel.z + s1 * ringR;

            emitQuad(
               builder,
               x0, eqY - ringHalfH, z0, u0, 0.0F, dip0, 0.12F, expand, ringA, c0, 0.15F, s0,
               x1, eqY - ringHalfH, z1, u1, 0.0F, dip1, 0.12F, expand, ringA, c1, 0.15F, s1,
               x1, eqY + ringHalfH, z1, u1, 1.0F, dip1, 0.12F, expand, ringA, c1, 0.15F, s1,
               x0, eqY + ringHalfH, z0, u0, 1.0F, dip0, 0.12F, expand, ringA, c0, 0.15F, s0
            );
         }

         // 2. 4 方位悬浮菱形度规锚桩（绕领域缓慢公转，内置双正交十字面片零薄片死角）
         double anchorSpin = frame.time * 0.045 + dom.seed01 * Math.PI * 2.0;
         float pillarHalfH = Mth.clamp(activeR * 0.125F, 1.35F, 2.75F);
         float pillarHalfW = Mth.clamp(activeR * 0.022F, 0.22F, 0.44F);
         float pillarA = 0.96F * alpha;
         float nodeA = 0.95F * alpha;
         for (int p = 0; p < 4; p++) {
            double a = anchorSpin + p * (Math.PI * 0.5);
            float ca = (float)Math.cos(a);
            float sa = (float)Math.sin(a);
            float dip = Mth.clamp((float)(ca * fwd.x + sa * fwd.z) * 0.5F + 0.5F, 0.0F, 1.0F);
            float hover = (float)Math.sin(frame.time * 1.4 + p * 1.57) * 0.22F;
            float cx = cRel.x + ca * (ringR + 0.18F);
            float cy = eqY + 0.45F + hover;
            float cz = cRel.z + sa * (ringR + 0.18F);

            float tx = -sa * pillarHalfW;
            float tz = ca * pillarHalfW;
            emitQuad(
               builder,
               cx - tx, cy - pillarHalfH, cz - tz, 0.0F, 0.0F, dip, 0.50F, expand, pillarA, ca, 0.0F, sa,
               cx + tx, cy - pillarHalfH, cz + tz, 1.0F, 0.0F, dip, 0.50F, expand, pillarA, ca, 0.0F, sa,
               cx + tx, cy + pillarHalfH, cz + tz, 1.0F, 1.0F, dip, 0.50F, expand, pillarA, ca, 0.0F, sa,
               cx - tx, cy + pillarHalfH, cz - tz, 0.0F, 1.0F, dip, 0.50F, expand, pillarA, ca, 0.0F, sa
            );
            float rx = ca * pillarHalfW;
            float rz = sa * pillarHalfW;
            emitQuad(
               builder,
               cx - rx, cy - pillarHalfH, cz - rz, 0.0F, 0.0F, dip, 0.50F, expand, pillarA, -sa, 0.0F, ca,
               cx + rx, cy - pillarHalfH, cz + rz, 1.0F, 0.0F, dip, 0.50F, expand, pillarA, -sa, 0.0F, ca,
               cx + rx, cy + pillarHalfH, cz + rz, 1.0F, 1.0F, dip, 0.50F, expand, pillarA, -sa, 0.0F, ca,
               cx - rx, cy + pillarHalfH, cz - rz, 0.0F, 1.0F, dip, 0.50F, expand, pillarA, -sa, 0.0F, ca
            );

            // 锚桩顶部高能游标节点公告板（FxFrame.left 为相机左向，故取 -left 作为右向）
            float nodeS = Mth.clamp(activeR * 0.025F, 0.24F, 0.52F);
            Vector3f camL = frame.left;
            Vector3f camU = frame.up;
            float rxN = -camL.x * nodeS;
            float ryN = -camL.y * nodeS;
            float rzN = -camL.z * nodeS;
            float uxN = camU.x * nodeS;
            float uyN = camU.y * nodeS;
            float uzN = camU.z * nodeS;
            float nx = cx;
            float ny = cy + pillarHalfH + 0.28F;
            float nz = cz;
            emitQuad(
               builder,
               nx - rxN - uxN, ny - ryN - uyN, nz - rzN - uzN, 0.0F, 0.0F, dip, 0.85F, expand, nodeA, 0.0F, 1.0F, 0.0F,
               nx + rxN - uxN, ny + ryN - uyN, nz + rzN - uzN, 1.0F, 0.0F, dip, 0.85F, expand, nodeA, 0.0F, 1.0F, 0.0F,
               nx + rxN + uxN, ny + ryN + uyN, nz + rzN + uzN, 1.0F, 1.0F, dip, 0.85F, expand, nodeA, 0.0F, 1.0F, 0.0F,
               nx - rxN + uxN, ny - ryN + uyN, nz - rzN + uzN, 0.0F, 1.0F, dip, 0.85F, expand, nodeA, 0.0F, 1.0F, 0.0F
            );
         }
         emitted++;
      }

      BufferBuilder.RenderedBuffer rendered = builder.endOrDiscardIfEmpty();
      if (rendered == null || emitted <= 0) {
         return false;
      }
      CurvatureDomainFx.sharedRingVbo.bind();
      CurvatureDomainFx.sharedRingVbo.upload(rendered);
      VertexBuffer.unbind();
      return true;
   }

   // ───────────────────────────── Stage 4b TEMPORAL：层 B 局部历史帧时间重投影（1.5/255 严苛死区 + 施法者 100% 豁免） ─────────────────────────────

   static void collectTemporalRequests(CurvatureDomainFx fx, FxFrame frame, StellarisQuality.Spec quality, StellarisTemporalRequest out) {
      if (quality.curvatureDetailTier() <= 0 || !StellarisShaders.temporalGhostReady()) {
         return;
      }
      int seq = StellarisManager.renderFrameSeq();
      if (CurvatureDomainFx.lastTemporalFrame != seq) {
         CurvatureDomainFx.lastTemporalFrame = seq;
         CurvatureDomainFx.lastTemporalZoneCount = 0;
      }
      float alpha = fx.effectiveAlpha(frame.partialTick);
      float expand = fx.effectiveExpandProgress(frame.partialTick);
      if (alpha <= 0.02F || expand <= 0.1F) {
         return;
      }
      ClientLevel level = Minecraft.getInstance().level;
      int cap = Math.min(fx.maxWellsCap, quality.curvatureMaxWells());
      for (int i = 0; i < fx.wells.size() && i < cap && out.zoneCount < StellarisTemporalRequest.MAX_ZONES; i++) {
         CurvatureDomainFx.WellSlot slot = fx.wells.get(i);
         Vec3 wf = fx.resolveWellFeet(level, slot, frame.partialTick);
         float strainNorm = Mth.clamp(slot.strainMarks / (float)Math.max(1, fx.burstMarksThreshold), 0.0F, 1.0F);
         Vec3 bodyCenter = wf.add(0.0, slot.targetHeight * 0.52, 0.0);
         float zoneR = Math.max(2.15F, slot.wellRadius * 1.48F);
         float strength = alpha * (0.58F + 0.34F * strainNorm);
         out.addZone(bodyCenter, zoneR, strength, strainNorm);
      }
      CurvatureDomainFx.lastTemporalZoneCount = out.zoneCount;

      // 100% 保护施法者（与本地玩家自身）本体原色锐利零拖影、零脏污
      Minecraft mc = Minecraft.getInstance();
      Entity exemptEntity = null;
      if (!fx.debugShowcase && fx.casterId >= 0 && level != null) {
         exemptEntity = level.getEntity(fx.casterId);
      }
      if (exemptEntity == null && mc.player != null) {
         exemptEntity = mc.player;
      }
      if (exemptEntity != null && exemptEntity.isAlive()) {
         Vec3 ePos = exemptEntity.getPosition(frame.partialTick).add(0.0, exemptEntity.getBbHeight() * 0.5, 0.0);
         float exemptR = Math.max(1.30F, exemptEntity.getBbWidth() * 1.45F);
         out.setExemptSphere(ePos, exemptR);
      }
   }

   private static void emitQuad(
      BufferBuilder b,
      float x0, float y0, float z0, float u0, float v0, float r0, float g0, float b0, float a0, float nx0, float ny0, float nz0,
      float x1, float y1, float z1, float u1, float v1, float r1, float g1, float b1, float a1, float nx1, float ny1, float nz1,
      float x2, float y2, float z2, float u2, float v2, float r2, float g2, float b2, float a2, float nx2, float ny2, float nz2,
      float x3, float y3, float z3, float u3, float v3, float r3, float g3, float b3, float a3, float nx3, float ny3, float nz3
   ) {
      putVert(b, x0, y0, z0, u0, v0, r0, g0, b0, a0, nx0, ny0, nz0);
      putVert(b, x1, y1, z1, u1, v1, r1, g1, b1, a1, nx1, ny1, nz1);
      putVert(b, x2, y2, z2, u2, v2, r2, g2, b2, a2, nx2, ny2, nz2);

      putVert(b, x0, y0, z0, u0, v0, r0, g0, b0, a0, nx0, ny0, nz0);
      putVert(b, x2, y2, z2, u2, v2, r2, g2, b2, a2, nx2, ny2, nz2);
      putVert(b, x3, y3, z3, u3, v3, r3, g3, b3, a3, nx3, ny3, nz3);
   }

   private static void putVert(
      BufferBuilder b,
      float x, float y, float z,
      float u, float v,
      float r, float g, float bl, float a,
      float nx, float ny, float nz
   ) {
      b.vertex(x, y, z)
         .color(r, g, bl, a)
         .uv(u, v)
         .overlayCoords(0, 10)
         .uv2(240, 240)
         .normal(nx, ny, nz)
         .endVertex();
   }

   // ───────────────────────────── Stage 4 SCENE：双输出星盘 / 阿库别瑞泡壁 / 12 棱解析框线合批 ─────────────────────────────

   static void collectPasses(CurvatureDomainFx fx, FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      if (!StellarisShaders.curvatureDomainReady() || quality.curvatureDetailTier() <= 0) {
         return;
      }
      int seq = StellarisManager.renderFrameSeq();
      if (CurvatureDomainFx.lastSubmittedFrame == seq) {
         return;
      }
      CurvatureDomainFx.lastSubmittedFrame = seq;

      CurvatureDomainFx.FRAME_DOMAINS.clear();
      StellarisManager.collectActive(CurvatureDomainFx.class, CurvatureDomainFx.FRAME_DOMAINS);
      if (CurvatureDomainFx.FRAME_DOMAINS.isEmpty()) {
         CurvatureDomainFx.lastBatchedDomainCount = 0;
         CurvatureDomainFx.lastBatchedWellCount = 0;
         return;
      }

      // 优先挑选未淡出与离相机最近的最多 2 座领域合批
      CurvatureDomainFx.FRAME_DOMAINS.sort((a, b) -> {
         int c = Boolean.compare(a.isCancelling(), b.isCancelling());
         if (c != 0) {
            return c;
         }
         return Double.compare(a.targetOrigin.distanceToSqr(frame.camera), b.targetOrigin.distanceToSqr(frame.camera));
      });

      ClientLevel level = Minecraft.getInstance().level;
      Arrays.fill(CurvatureDomainFx.BUF_DOM_POS_RAD, 0.0F);
      Arrays.fill(CurvatureDomainFx.BUF_DOM_FORWARD, 0.0F);
      Arrays.fill(CurvatureDomainFx.BUF_DOM_TIMING, 0.0F);
      Arrays.fill(CurvatureDomainFx.BUF_DOM_SCREEN, 0.0F);
      Arrays.fill(CurvatureDomainFx.BUF_WELL_POS_RAD, 0.0F);
      Arrays.fill(CurvatureDomainFx.BUF_WELL_STATE, 0.0F);

      int domCount = 0;
      int wellCount = 0;
      int wellCap = quality.curvatureMaxWells();
      float aspect = frame.height > 0 ? ((float)frame.width / (float)frame.height) : 1.7778F;
      Vector4f clip = new Vector4f();

      for (int i = 0; i < CurvatureDomainFx.FRAME_DOMAINS.size() && domCount < CurvatureDomainFx.MAX_DOMAINS; i++) {
         CurvatureDomainFx dom = CurvatureDomainFx.FRAME_DOMAINS.get(i);
         float alpha = dom.effectiveAlpha(frame.partialTick);
         float expand = dom.effectiveExpandProgress(frame.partialTick);
         if (alpha <= 0.002F || expand <= 0.005F) {
            continue;
         }
         Vec3 center = dom.resolveCenter(level, frame.partialTick);
         float activeR = dom.radius * expand;
         StellarisPass.ScreenRect rect = StellarisPass.projectSphereRect(frame, center, activeR * 1.45F);
         if (rect != null && rect.empty()) {
            continue;
         }

         Vector3f cRel = frame.rel(center);
         Vec3 fwd = dom.resolveForward(level, frame.partialTick);
         boolean camInside = cRel.lengthSquared() < (activeR * 1.18F) * (activeR * 1.18F);

         float scrU = 0.5F;
         float scrV = 0.5F;
         float scrR = 2.0F;
         if (!camInside) {
            frame.viewProjection.transform(clip.set(cRel.x, cRel.y, cRel.z, 1.0F));
            if (clip.w > 0.05F) {
               scrU = (clip.x / clip.w) * 0.5F + 0.5F;
               scrV = (clip.y / clip.w) * 0.5F + 0.5F;
               float dist = Math.max(0.5F, cRel.length());
               float projScale = Math.abs(frame.projection.m11());
               scrR = Math.min(2.5F, (activeR * 1.55F * projScale) / dist + 0.14F * Math.max(1.0F, aspect));
            } else {
               camInside = true;
            }
         }

         int o = domCount * 4;
         CurvatureDomainFx.BUF_DOM_POS_RAD[o]     = cRel.x;
         CurvatureDomainFx.BUF_DOM_POS_RAD[o + 1] = cRel.y;
         CurvatureDomainFx.BUF_DOM_POS_RAD[o + 2] = cRel.z;
         CurvatureDomainFx.BUF_DOM_POS_RAD[o + 3] = dom.radius;

         CurvatureDomainFx.BUF_DOM_FORWARD[o]     = (float)fwd.x;
         CurvatureDomainFx.BUF_DOM_FORWARD[o + 1] = (float)fwd.y;
         CurvatureDomainFx.BUF_DOM_FORWARD[o + 2] = (float)fwd.z;
         CurvatureDomainFx.BUF_DOM_FORWARD[o + 3] = (float)dom.wells.size();

         CurvatureDomainFx.BUF_DOM_TIMING[o]     = expand;
         CurvatureDomainFx.BUF_DOM_TIMING[o + 1] = alpha;
         CurvatureDomainFx.BUF_DOM_TIMING[o + 2] = dom.seed01;
         CurvatureDomainFx.BUF_DOM_TIMING[o + 3] = Mth.clamp(dom.visualScale, 0.5F, 1.5F);

         CurvatureDomainFx.BUF_DOM_SCREEN[o]     = scrU;
         CurvatureDomainFx.BUF_DOM_SCREEN[o + 1] = scrV;
         CurvatureDomainFx.BUF_DOM_SCREEN[o + 2] = scrR;
         CurvatureDomainFx.BUF_DOM_SCREEN[o + 3] = camInside ? 1.0F : 0.0F;

         int perDomWellLimit = Math.min(dom.maxWellsCap, wellCap);
         int addedForDom = 0;
         for (int w = 0; w < dom.wells.size() && wellCount < CurvatureDomainFx.MAX_WELLS && addedForDom < perDomWellLimit; w++) {
            CurvatureDomainFx.WellSlot slot = dom.wells.get(w);
            Vec3 wf = dom.resolveWellFeet(level, slot, frame.partialTick);
            Vector3f wRel = frame.rel(wf);
            float strainNorm = Mth.clamp(slot.strainMarks / (float)Math.max(1, dom.burstMarksThreshold), 0.0F, 1.0F);
            int wo = wellCount * 4;
            CurvatureDomainFx.BUF_WELL_POS_RAD[wo]     = wRel.x;
            CurvatureDomainFx.BUF_WELL_POS_RAD[wo + 1] = wRel.y;
            CurvatureDomainFx.BUF_WELL_POS_RAD[wo + 2] = wRel.z;
            CurvatureDomainFx.BUF_WELL_POS_RAD[wo + 3] = slot.wellRadius;

            CurvatureDomainFx.BUF_WELL_STATE[wo]     = strainNorm;
            CurvatureDomainFx.BUF_WELL_STATE[wo + 1] = slot.subProgress;
            CurvatureDomainFx.BUF_WELL_STATE[wo + 2] = 1.0F;
            CurvatureDomainFx.BUF_WELL_STATE[wo + 3] = (float)domCount;
            wellCount++;
            addedForDom++;
         }
         domCount++;
      }

      CurvatureDomainFx.lastBatchedDomainCount = domCount;
      CurvatureDomainFx.lastBatchedWellCount = wellCount;
      if (domCount <= 0) {
         return;
      }

      final int finalDomCount = domCount;
      final int finalWellCount = wellCount;
      final float finalTier = (float)quality.curvatureDetailTier();
      final float finalPhase = StellarisPhaseState.bladePhase();
      final float camFx = (float)(frame.camera.x - Math.floor(frame.camera.x / 64.0) * 64.0);
      final float camFy = (float)(frame.camera.y - Math.floor(frame.camera.y / 64.0) * 64.0);
      final float camFz = (float)(frame.camera.z - Math.floor(frame.camera.z / 64.0) * 64.0);
      final float frameSeq = (float)(StellarisManager.renderFrameSeq() & 4095);

      out.add(StellarisPass.scene(
         () -> StellarisShaders.curvatureDomain,
         shader -> {
            shader.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, frameSeq);
            shader.safeGetUniform("BladePhase").set(finalPhase, 0.0F, 0.0F, 0.0F);
            shader.safeGetUniform("DomainMeta").set((float)finalDomCount, (float)finalWellCount, finalTier, 0.0F);
         },
         programId -> {
            StellarisPipeline.uploadVec4Array(programId, "DomainPosRad", CurvatureDomainFx.BUF_DOM_POS_RAD);
            StellarisPipeline.uploadVec4Array(programId, "DomainForward", CurvatureDomainFx.BUF_DOM_FORWARD);
            StellarisPipeline.uploadVec4Array(programId, "DomainTiming", CurvatureDomainFx.BUF_DOM_TIMING);
            StellarisPipeline.uploadVec4Array(programId, "DomainScreen", CurvatureDomainFx.BUF_DOM_SCREEN);
            StellarisPipeline.uploadVec4Array(programId, "WellPosRad", CurvatureDomainFx.BUF_WELL_POS_RAD);
            StellarisPipeline.uploadVec4Array(programId, "WellState", CurvatureDomainFx.BUF_WELL_STATE);
         }
      ));
   }

   static void contributeOptics(CurvatureDomainFx fx, FxFrame frame, StellarisOpticsState optics) {
      float alpha = fx.effectiveAlpha(frame.partialTick);
      if (alpha <= 0.02F) {
         return;
      }
      // 领域开启首拍给予极克制冷青变形星芒与轻微动态护眼自动曝光，常态绝不喧宾夺主
      float expandBurst = 1.0F - Mth.clamp((fx.currentAge() + frame.partialTick) / 14.0F, 0.0F, 1.0F);
      optics.addAnamorphicStreak(0.16F + expandBurst * 0.24F, 2.55F, 0x59E0FF);
      optics.enableAutoExposure(0.35F * alpha, 0.48F, 0.62F, 0.55F);
   }
}
