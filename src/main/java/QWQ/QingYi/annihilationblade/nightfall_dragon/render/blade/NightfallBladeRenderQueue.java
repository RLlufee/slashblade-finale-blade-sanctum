package QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.HandPostPass;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.target.FxTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/**
 * 魔龙夜陨 3D 世界延迟本体（Iris 光影兼容）、Stage 2a {@code hdrGeo} 泛光队列与第一人称 {@code HandPostPass} 桥接器。
 * <p>
 * 静态 VBO 由 {@link NightfallBladeAnchors} 按 {@code (model, target, partCode)} 惰性烘焙共享，
 * 并在提交绘制时为锁链单 VBO 上传 24 组 {@code ChainDir/ChainCenter} 数组以与 CPU 通道保持变形一致。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallBladeRenderQueue {
   private static final int MAX_CAPTURES_PER_FRAME = 64;
   private static final int MAX_HAND_EXTRAS = 24;

   private static final class Entry {
      final Matrix4f viewSpaceModel = new Matrix4f();
      final Matrix4f projection = new Matrix4f();
      WavefrontObject model;
      String target;
      ResourceLocation texture;
      int shaderMode;
      int partCode;
      boolean deferredBody;
      int packedLight;
      float formProgress;
      float pulseEnergy;
      float swingMomentum;
      float spineLiftNorm;
      final float[] spineLifts = new float[NightfallBladeAnchors.SPINE_COUNT];
      float chainBurst01;
      float chainHeat01;
   }

   private static final class HandExtra {
      int partCode;
      float formProgress;
      float pulseEnergy;
      float spineLiftNorm;
      final float[] spineLifts = new float[NightfallBladeAnchors.SPINE_COUNT];
      float chainBurst01;
      float chainHeat01;
   }

   private static final List<Entry> POOL = new ArrayList<>(MAX_CAPTURES_PER_FRAME);
   private static final HandExtra[] HAND_EXTRAS = new HandExtra[MAX_HAND_EXTRAS];
   static {
      for (int i = 0; i < MAX_HAND_EXTRAS; i++) {
         HAND_EXTRAS[i] = new HandExtra();
      }
   }

   private static int count;
   private static int deferredBodyCount;
   private static int handExtraWriteIdx;
   private static int handExtraReadIdx;
   private static float lastFirstPersonForm = 0.0F;
   private static float lastFirstPersonMomentum = 0.0F;
   private static float lastFirstPersonPulse = 0.0F;
   private static final Matrix4f LAST_HAND_BLADE_MV = new Matrix4f();
   private static final Matrix4f LAST_HAND_BLADE_PROJ = new Matrix4f();
   private static boolean hasLastHandBladePose;

   private NightfallBladeRenderQueue() {
   }

   public static void beginWorldFrame() {
      count = 0;
      deferredBodyCount = 0;
   }

   public static void resetHandExtras() {
      handExtraWriteIdx = 0;
      handExtraReadIdx = 0;
      hasLastHandBladePose = false;
   }

   public static boolean hasLastHandBladePose() {
      return hasLastHandBladePose;
   }

   public static Matrix4f lastHandBladeModelView() {
      return LAST_HAND_BLADE_MV;
   }

   public static Matrix4f lastHandBladeProjection() {
      return LAST_HAND_BLADE_PROJ;
   }

   public static boolean hasPending() {
      return count > 0;
   }

   public static boolean hasPendingDeferredBody() {
      return deferredBodyCount > 0;
   }

   public static boolean canEnqueue(int needed) {
      return count + Math.max(1, needed) <= MAX_CAPTURES_PER_FRAME;
   }

   public static int pendingCount() {
      return count;
   }

   public static float lastFirstPersonForm() {
      return lastFirstPersonForm;
   }

   public static float lastFirstPersonMomentum() {
      return lastFirstPersonMomentum;
   }

   public static float lastFirstPersonPulse() {
      return lastFirstPersonPulse;
   }

   /** 独立记录第一人称手持刀体形态进度（不受 HandPostPass 开关或光影包影响）。 */
   public static void recordFirstPersonForm(float formProgress) {
      lastFirstPersonForm = formProgress;
   }

   /** 记录第一人称网格同步排入 {@link HandPostPass} 时的形态与变形附加状态（按提交顺序配对）。 */
   public static boolean recordHandExtra(int partCode, NightfallBladeStateTracker.RenderState state) {
      if (handExtraWriteIdx == handExtraReadIdx && handExtraWriteIdx > 0) {
         handExtraWriteIdx = 0;
         handExtraReadIdx = 0;
      }
      if (handExtraWriteIdx >= MAX_HAND_EXTRAS) {
         return false;
      }
      HandExtra ex = HAND_EXTRAS[handExtraWriteIdx++];
      ex.partCode = partCode;
      ex.formProgress = state.formProgress;
      ex.pulseEnergy = state.pulseEnergy;
      ex.spineLiftNorm = state.spineLiftNorm;
      System.arraycopy(state.spineLifts, 0, ex.spineLifts, 0, NightfallBladeAnchors.SPINE_COUNT);
      ex.chainBurst01 = state.chainBurst01;
      ex.chainHeat01 = state.chainHeat01;
      lastFirstPersonForm = state.formProgress;
      lastFirstPersonMomentum = state.swingMomentum;
      lastFirstPersonPulse = state.pulseEnergy;
      return true;
   }

   public static void enqueue(
      Matrix4f currentPose,
      @Nullable Matrix4f projection,
      WavefrontObject model,
      String target,
      ResourceLocation texture,
      int shaderMode,
      int partCode,
      boolean deferredBody,
      int packedLight,
      NightfallBladeStateTracker.RenderState state
   ) {
      if (count >= MAX_CAPTURES_PER_FRAME || model == null || target == null || texture == null) {
         return;
      }
      Entry e;
      if (count < POOL.size()) {
         e = POOL.get(count);
      } else {
         e = new Entry();
         POOL.add(e);
      }
      e.viewSpaceModel.set(RenderSystem.getModelViewMatrix()).mul(currentPose);
      if (projection != null) {
         e.projection.set(projection);
      } else {
         e.projection.identity();
      }
      e.model = model;
      e.target = target;
      e.texture = texture;
      e.shaderMode = shaderMode;
      e.partCode = partCode;
      e.deferredBody = deferredBody;
      e.packedLight = packedLight;
      e.formProgress = state.formProgress;
      e.pulseEnergy = state.pulseEnergy;
      e.swingMomentum = state.swingMomentum;
      e.spineLiftNorm = state.spineLiftNorm;
      System.arraycopy(state.spineLifts, 0, e.spineLifts, 0, NightfallBladeAnchors.SPINE_COUNT);
      e.chainBurst01 = state.chainBurst01;
      e.chainHeat01 = state.chainHeat01;
      count++;
      if (deferredBody) {
         deferredBodyCount++;
      }
   }

   /** Stage 2a Iris 光影延迟本体通道：先绘制不透明刀体/逆鳞/静止锁链写深度，再绘制崩飞半透明锁链关闭写深度。 */
   public static boolean flushDeferredBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (deferredBodyCount <= 0 || count <= 0 || !NightfallShaders.bladeReady()) {
         return false;
      }
      ShaderInstance bodyShader = NightfallShaders.bladePbr;
      if (bodyShader == null) {
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      int lightmapTexId = resolveLightmapTextureId(mc);
      int nhrTex = NightfallBladeTextures.INSTANCE.nhrTexId();
      int emkTex = NightfallBladeTextures.INSTANCE.emkTexId();
      int sealTex = NightfallBladeTextures.INSTANCE.iconDragonSealTexId();
      boolean hasGeoDepth = ctx.hasGeoDepth();
      boolean drewAny = false;

      // pass 0: 不透明刀体/鞘/逆鳞/静止锁链（写深度）；pass 1: 崩飞消隐半透明锁链（仅读深度，不遮挡后续实体或后半圈）
      for (int pass = 0; pass < 2; pass++) {
         boolean translucentPass = (pass == 1);
         for (int i = 0; i < count; i++) {
            Entry e = POOL.get(i);
            if (!e.deferredBody || isBeyondCullDist(e, 160.0F)) {
               continue;
            }
            boolean isBurstingChain = (e.partCode == NightfallBladeAnchors.PART_CHAIN && e.chainBurst01 > 0.001F);
            if (isBurstingChain != translucentPass) {
               continue;
            }
            VertexBuffer vbo = NightfallBladeAnchors.INSTANCE.getOrBakeVbo(e.model, e.target, e.partCode);
            if (vbo == null) {
               continue;
            }
            int albTex = mc.getTextureManager().getTexture(e.texture).getId();
            bodyShader.setSampler("Sampler0", albTex);
            bodyShader.setSampler("Sampler1", ctx.depthTex());
            bodyShader.setSampler("Sampler2", lightmapTexId > 0 ? lightmapTexId : albTex);
            bodyShader.setSampler("Sampler3", nhrTex > 0 ? nhrTex : albTex);
            bodyShader.setSampler("Sampler4", emkTex > 0 ? emkTex : albTex);
            bodyShader.setSampler("Sampler5", sealTex > 0 ? sealTex : albTex);
            NightfallBladeRenderTypes.applyBladeUniforms(
               bodyShader, e.shaderMode, false, 2, false,
               e.formProgress, e.pulseEnergy, e.swingMomentum, e.spineLiftNorm,
               e.spineLifts, e.chainBurst01, e.chainHeat01, true,
               e.packedLight, lightmapTexId > 0, true
            );
            if (bodyShader.COLOR_MODULATOR != null) {
               bodyShader.COLOR_MODULATOR.set(1.0F, 1.0F, 1.0F, 1.0F);
            }
            if (bodyShader.MODEL_VIEW_MATRIX != null) {
               bodyShader.MODEL_VIEW_MATRIX.set(e.viewSpaceModel);
            }
            if (bodyShader.PROJECTION_MATRIX != null) {
               bodyShader.PROJECTION_MATRIX.set(resolveProjection(e, frame));
            }
            vbo.bind();
            bodyShader.apply();
            try {
               RenderSystem.enableBlend();
               RenderSystem.blendFuncSeparate(
                  GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                  GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
               );
               RenderSystem.enableCull();
               if (hasGeoDepth) {
                  RenderSystem.enableDepthTest();
                  GL11.glDepthFunc(GL11.GL_LEQUAL);
                  RenderSystem.depthMask(!translucentPass);
               } else {
                  RenderSystem.disableDepthTest();
                  RenderSystem.depthMask(false);
               }
               EnginePipeline.bindNoise3D(bodyShader.getId(), ctx.noise3dTex());
               uploadChainArraysIfNeeded(bodyShader.getId(), e.partCode, e.chainBurst01);
               vbo.draw();
               drewAny = true;
            } finally {
               GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
               bodyShader.clear();
               VertexBuffer.unbind();
            }
         }
      }

      RenderSystem.depthMask(false);
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      return drewAny;
   }

   /** Stage 2a 3D 世界线性 HDR 高能补绘通道（仅龙晶亮面/燃脉/铭文/崩链汇入 Bloom）。 */
   public static boolean flushIntoHdrGeo(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (count <= 0 || !NightfallShaders.bladeReady()) {
         count = 0;
         deferredBodyCount = 0;
         return false;
      }
      ShaderInstance hdrShader = NightfallShaders.bladeHdr;
      if (hdrShader == null) {
         count = 0;
         deferredBodyCount = 0;
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      int emkTex = NightfallBladeTextures.INSTANCE.emkTexId();
      boolean hasGeoDepth = ctx.hasGeoDepth();
      boolean drewAny = false;

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(
         GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE,
         GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE
      );

      try {
         int savedHdrGeoFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
         float nearestDist = 96.0F;
         float nearestForm = 0.0F;
         float maxMomentum = 0.0F;
         float maxPulse = 0.0F;

         for (int i = 0; i < count; i++) {
            Entry e = POOL.get(i);
            if (isBeyondCullDist(e, 96.0F)) {
               continue;
            }
            VertexBuffer vbo = NightfallBladeAnchors.INSTANCE.getOrBakeVbo(e.model, e.target, e.partCode);
            if (vbo == null) {
               continue;
            }
            float dist = (float)Math.sqrt(
               e.viewSpaceModel.m30() * e.viewSpaceModel.m30()
               + e.viewSpaceModel.m31() * e.viewSpaceModel.m31()
               + e.viewSpaceModel.m32() * e.viewSpaceModel.m32()
            );
            if (dist < nearestDist) {
               nearestDist = dist;
               nearestForm = e.formProgress;
            }
            if (e.swingMomentum > maxMomentum) {
               maxMomentum = e.swingMomentum;
            }
            if (e.pulseEnergy > maxPulse) {
               maxPulse = e.pulseEnergy;
            }
            int albTex = mc.getTextureManager().getTexture(e.texture).getId();
            boolean useSharedGeoDepth = e.deferredBody && hasGeoDepth;
            hdrShader.setSampler("Sampler0", albTex);
            hdrShader.setSampler("Sampler1", ctx.depthTex());
            hdrShader.setSampler("Sampler4", emkTex > 0 ? emkTex : albTex);
            NightfallBladeRenderTypes.applyBladeUniforms(
               hdrShader, e.shaderMode, false, 1, false,
               e.formProgress, e.pulseEnergy, e.swingMomentum, e.spineLiftNorm,
               e.spineLifts, e.chainBurst01, e.chainHeat01, true,
               LightTexture.FULL_BRIGHT, false, e.deferredBody
            );
            if (hdrShader.MODEL_VIEW_MATRIX != null) {
               hdrShader.MODEL_VIEW_MATRIX.set(e.viewSpaceModel);
            }
            if (hdrShader.PROJECTION_MATRIX != null) {
               hdrShader.PROJECTION_MATRIX.set(resolveProjection(e, frame));
            }
            vbo.bind();
            hdrShader.apply();
            try {
               RenderSystem.enableBlend();
               RenderSystem.blendFuncSeparate(
                  GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE,
                  GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE
               );
               RenderSystem.disableCull();
               RenderSystem.depthMask(false);
               if (useSharedGeoDepth) {
                  RenderSystem.enableDepthTest();
                  GL11.glDepthFunc(GL11.GL_LEQUAL);
                  GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
                  GL11.glPolygonOffset(-0.5F, -1.0F);
               } else {
                  RenderSystem.disableDepthTest();
               }
               EnginePipeline.bindNoise3D(hdrShader.getId(), ctx.noise3dTex());
               uploadChainArraysIfNeeded(hdrShader.getId(), e.partCode, e.chainBurst01);
               vbo.draw();
               drewAny = true;
            } finally {
               if (useSharedGeoDepth) {
                  GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
                  GL11.glPolygonOffset(0.0F, 0.0F);
                  RenderSystem.disableDepthTest();
               }
               GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
               hdrShader.clear();
               VertexBuffer.unbind();
            }
         }

         // 3D 世界持刀/刀挂台环绕特效群与地面掉落物水平双龙古阵/焰柱（按视距平滑衰减防远距聚团发白）
         if (drewAny && NightfallShaders.bladeWorldVfxReady()) {
            for (int i = 0; i < count; i++) {
               Entry e = POOL.get(i);
               if (e.partCode != NightfallBladeAnchors.PART_BODY || isBeyondCullDist(e, 36.0F)) {
                  continue;
               }
               float dist = (float)Math.sqrt(
                  e.viewSpaceModel.m30() * e.viewSpaceModel.m30()
                  + e.viewSpaceModel.m31() * e.viewSpaceModel.m31()
                  + e.viewSpaceModel.m32() * e.viewSpaceModel.m32()
               );
               Matrix4f proj = resolveProjection(e, frame);
               if (e.shaderMode == 0) {
                  float vfxFade = Math.max(0.0F, Math.min(1.0F, (13.0F - dist) / 9.0F));
                  if (vfxFade > 0.03F) {
                     NightfallBladeWorldVfx.renderAroundBlade(
                        e.viewSpaceModel, proj, ctx.depthTex(),
                        e.formProgress, e.swingMomentum, e.pulseEnergy, 2, false, vfxFade * 0.48F
                     );
                  }
               } else if (e.shaderMode == 3) {
                  float dropFade = Math.max(0.25F, Math.min(1.0F, (36.0F - dist) / 24.0F));
                  NightfallBladeWorldVfx.renderDroppedItemAura(
                     e.viewSpaceModel, frame.view, proj, ctx.depthTex(), e.formProgress, dropFade * 0.62F
                  );
               }
            }
         }

         // 3D 世界全视角实时 2-Pass 屏幕空间轮廓 SDF 丝缕流焰（仅 13.5m 内渲染，远距由刀体自身 HDR 保持清晰轮廓）
         if (drewAny && nearestDist < 13.5F && NightfallShaders.handRimSdfReady() && savedHdrGeoFbo > 0 && ctx.width() >= 4 && ctx.height() >= 4) {
            FxTarget maskTarget = NightfallHandRimPass.INSTANCE.prepareWorldMaskTarget(ctx.width(), ctx.height());
            maskTarget.bindWrite();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(
               GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
               GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
            );

            boolean drewWorldMask = false;
            for (int i = 0; i < count; i++) {
               Entry e = POOL.get(i);
               if (isBeyondCullDist(e, 13.5F)) {
                  continue;
               }
               VertexBuffer vbo = NightfallBladeAnchors.INSTANCE.getOrBakeVbo(e.model, e.target, e.partCode);
               if (vbo == null) {
                  continue;
               }
               int albTex = mc.getTextureManager().getTexture(e.texture).getId();
               hdrShader.setSampler("Sampler0", albTex);
               hdrShader.setSampler("Sampler1", ctx.depthTex());
               hdrShader.setSampler("Sampler4", emkTex > 0 ? emkTex : albTex);
               NightfallBladeRenderTypes.applyBladeUniforms(
                  hdrShader, e.shaderMode, false, 3, false,
                  e.formProgress, e.pulseEnergy, e.swingMomentum, e.spineLiftNorm,
                  e.spineLifts, e.chainBurst01, e.chainHeat01, true,
                  LightTexture.FULL_BRIGHT, false, e.deferredBody
               );
               if (hdrShader.MODEL_VIEW_MATRIX != null) {
                  hdrShader.MODEL_VIEW_MATRIX.set(e.viewSpaceModel);
               }
               if (hdrShader.PROJECTION_MATRIX != null) {
                  hdrShader.PROJECTION_MATRIX.set(resolveProjection(e, frame));
               }
               vbo.bind();
               hdrShader.apply();
               try {
                  EnginePipeline.bindNoise3D(hdrShader.getId(), ctx.noise3dTex());
                  uploadChainArraysIfNeeded(hdrShader.getId(), e.partCode, e.chainBurst01);
                  vbo.draw();
                  drewWorldMask = true;
               } finally {
                  GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
                  hdrShader.clear();
                  VertexBuffer.unbind();
               }
            }

            if (drewWorldMask) {
               float fade = Math.max(0.0F, Math.min(1.0F, (13.5F - nearestDist) / 10.3F));
               float distScale = fade * Math.min(1.0F, 3.6F / Math.max(nearestDist, 1.0F));
               NightfallHandRimPass.INSTANCE.applyWorldRim(
                  savedHdrGeoFbo, ctx.width(), ctx.height(), distScale, nearestForm, maxMomentum, maxPulse
               );
            } else {
               GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, savedHdrGeoFbo);
               GL11.glViewport(0, 0, ctx.width(), ctx.height());
            }
         }
      } finally {
         count = 0;
         deferredBodyCount = 0;
      }
      return drewAny;
   }

   /** 第一人称 {@link HandPostPass} 独立 4 级线性 HDR Bloom 绘制入口。 */
   public static boolean drawHandEntry(
      HandPostPass.HandEntry entry,
      ShaderInstance bladeHdr,
      int handDepthTex,
      int noise3dTex
   ) {
      if (bladeHdr == null || entry.model == null || entry.target == null || entry.texture == null) {
         return false;
      }
      HandExtra ex = (handExtraReadIdx < handExtraWriteIdx) ? HAND_EXTRAS[handExtraReadIdx++] : null;
      int partCode = ex != null ? ex.partCode : inferPartCode(entry.target);
      if (partCode == NightfallBladeAnchors.PART_BODY && entry.shaderMode == 0) {
         LAST_HAND_BLADE_MV.set(entry.modelView);
         LAST_HAND_BLADE_PROJ.set(entry.projection);
         hasLastHandBladePose = true;
      }
      VertexBuffer vbo = NightfallBladeAnchors.INSTANCE.getOrBakeVbo(entry.model, entry.target, partCode);
      if (vbo == null) {
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      int albTex = mc.getTextureManager().getTexture(entry.texture).getId();
      int emkTex = NightfallBladeTextures.INSTANCE.emkTexId();

      bladeHdr.setSampler("Sampler0", albTex);
      bladeHdr.setSampler("Sampler1", handDepthTex);
      bladeHdr.setSampler("Sampler4", emkTex > 0 ? emkTex : albTex);
      NightfallBladeRenderTypes.applyBladeUniforms(
         bladeHdr,
         entry.shaderMode,
         false,
         1,
         true,
         ex != null ? ex.formProgress : lastFirstPersonForm,
         ex != null ? ex.pulseEnergy : 0.0F,
         entry.momentum,
         ex != null ? ex.spineLiftNorm : 0.0F,
         ex != null ? ex.spineLifts : null,
         ex != null ? ex.chainBurst01 : 0.0F,
         ex != null ? ex.chainHeat01 : 0.0F,
         true,
         LightTexture.FULL_BRIGHT,
         false,
         false
      );
      if (bladeHdr.MODEL_VIEW_MATRIX != null) {
         bladeHdr.MODEL_VIEW_MATRIX.set(entry.modelView);
      }
      if (bladeHdr.PROJECTION_MATRIX != null) {
         bladeHdr.PROJECTION_MATRIX.set(entry.projection);
      }

      vbo.bind();
      bladeHdr.apply();
      try {
         EnginePipeline.bindNoise3D(bladeHdr.getId(), noise3dTex);
         uploadChainArraysIfNeeded(bladeHdr.getId(), partCode, ex != null ? ex.chainBurst01 : 0.0F);
         vbo.draw();
         return true;
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         bladeHdr.clear();
         VertexBuffer.unbind();
      }
   }

   private static void uploadChainArraysIfNeeded(int programId, int partCode, float chainBurst01) {
      if (partCode == NightfallBladeAnchors.PART_CHAIN && chainBurst01 > 0.001F && NightfallBladeAnchors.INSTANCE.isLoaded()) {
         EnginePipeline.uploadVec4Array(programId, "ChainDir", NightfallBladeAnchors.INSTANCE.chainDirUniform());
         EnginePipeline.uploadVec4Array(programId, "ChainCenter", NightfallBladeAnchors.INSTANCE.chainCenterUniform());
      }
   }

   private static int inferPartCode(String target) {
      if (NightfallBladeAnchors.GROUP_SPINES.equalsIgnoreCase(target)) {
         return NightfallBladeAnchors.PART_SPINE;
      }
      if (NightfallBladeAnchors.GROUP_CHAINS.equalsIgnoreCase(target)) {
         return NightfallBladeAnchors.PART_CHAIN;
      }
      return NightfallBladeAnchors.PART_BODY;
   }

   private static boolean isBeyondCullDist(Entry e, float maxDist) {
      float dx = e.viewSpaceModel.m30();
      float dy = e.viewSpaceModel.m31();
      float dz = e.viewSpaceModel.m32();
      return (dx * dx + dy * dy + dz * dz) > (maxDist * maxDist);
   }

   private static Matrix4f resolveProjection(Entry e, FxFrame frame) {
      return Math.abs(e.projection.m33()) < 0.5F && Math.abs(e.projection.m00()) > 1.0E-4F
         ? e.projection
         : frame.projection;
   }

   private static int resolveLightmapTextureId(Minecraft mc) {
      if (mc == null || mc.gameRenderer == null || mc.gameRenderer.lightTexture() == null) {
         return 0;
      }
      int prevTex2 = RenderSystem.getShaderTexture(2);
      mc.gameRenderer.lightTexture().turnOnLightLayer();
      int lmTex = RenderSystem.getShaderTexture(2);
      RenderSystem.setShaderTexture(2, prevTex2);
      return lmTex;
   }
}
