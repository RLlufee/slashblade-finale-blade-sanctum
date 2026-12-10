package QWQ.QingYi.annihilationblade.stellaris.engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render.client.core.FxCompat;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxShaders;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxTarget;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisBladeRenderQueue;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisBladeRenderTypes;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import java.util.ArrayList;
import java.util.List;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL33;

import QWQ.QingYi.annihilationblade.stellaris.engine.capture.StellarisProceduralAssets;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisRenderFence;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.engine.target.StellarisHandTarget;
/**
 * 第一人称独立真 HDR 手持刀光与 4 级局部 Bloom 管线（Step 3.6）。
 * <p>
 * 挂载于 {@code GameRenderer#renderItemInHand} 内部 {@code ItemInHandRenderer#renderHandsWithItems} 之后：
 * <ol>
 *   <li>先将含手部本体的 {@code mainRenderTarget} 线性摄入至 {@code backdrop (RGBA16F)}（杜绝 FBO 自采样）；</li>
 *   <li>带 {@code GL_TEXTURE_COMPARE_MODE=GL_NONE} 保护将主深度拷贝至 {@code handDepth (R32F)}；</li>
 *   <li>在 {@code handEmit (RGBA16F)} 中以 {@code glDepthRange(0.0, 0.05)} + {@code st_blade_hdr} 仅重绘 {@code >0.65} 高能星芒/窄刃脊/护手星金；</li>
 *   <li>零新增着色器复用 {@code st_bloom_down/up} 执行 4 级局部 Bloom，并按配置可选执行 1/4 分辨率高阈值微变形水平星芒；</li>
 *   <li>通过 {@code st_hand_composite} 以 AgX 局部恒等保真回写 {@code mainRenderTarget}；</li>
 *   <li>Iris/Oculus 光影包开启或配置关闭时自动安全退让，异常局部隔离（{@code handFailed}）绝不拖垮主引擎或原版渲染。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisHandPostPass {
   public static final StellarisHandPostPass INSTANCE = new StellarisHandPostPass();

   private static final int MAX_HAND_MESHES = 12;

   private static final class HandEntry {
      final Matrix4f modelView = new Matrix4f();
      final Matrix4f projection = new Matrix4f();
      WavefrontObject model;
      String target;
      ResourceLocation texture;
      int shaderMode;
      float momentum;
   }

   private final StellarisHandTarget targets = new StellarisHandTarget();
   private final List<HandEntry> pool = new ArrayList<>(MAX_HAND_MESHES);

   private int count;
   private boolean capturing;
   private boolean handFailed;
   private boolean loggedFailure;
   private int frameCounter;
   private int lastProcessedMeshes;

   private StellarisHandPostPass() {
   }

   /** 判定当前帧是否满足 5 重激活条件。 */
   public boolean shouldActivate() {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      if (this.handFailed || !snap.rendererEnabled() || !snap.firstPersonHandHdrBloom()) {
         return false;
      }
      if (FxCompat.shaderPackActive()) {
         return false;
      }
      if (!StellarisShaders.handPostReady() || !StellarisShaders.bladeCosmicReady() || FxShaders.depthCopy == null) {
         return false;
      }
      return StellarisPipeline.INSTANCE.quality().effectiveSpec().preset() != ModConfig.StellarisQualityPreset.FALLBACK;
   }

   public void beginHandCapture() {
      this.count = 0;
      this.capturing = this.shouldActivate();
   }

   public boolean isCapturing() {
      return this.capturing;
   }

   /** 接收来自 {@code StellarisBladeRenderer} 的第一人称刀身/护手/刀鞘网格（自动复合当前 ModelViewMatrix 确保逐像素对齐）。 */
   public void enqueueHandMesh(
      Matrix4f currentPose,
      Matrix4f handProj,
      WavefrontObject model,
      String target,
      ResourceLocation texture,
      int shaderMode,
      float momentum
   ) {
      if (!this.capturing || this.count >= MAX_HAND_MESHES || model == null || target == null || texture == null) {
         return;
      }
      HandEntry entry;
      if (this.count < this.pool.size()) {
         entry = this.pool.get(this.count);
      } else {
         entry = new HandEntry();
         this.pool.add(entry);
      }
      entry.modelView.set(RenderSystem.getModelViewMatrix()).mul(currentPose);
      entry.projection.set(handProj);
      entry.model = model;
      entry.target = target;
      entry.texture = texture;
      entry.shaderMode = shaderMode;
      entry.momentum = momentum;
      this.count++;
   }

   /** 在第一人称手部全部刷出到主帧缓冲后立即执行独立真 HDR Bloom 与 AgX 局部回写。 */
   public void finishAndComposite(Minecraft mc) {
      this.capturing = false;
      if (this.count <= 0) {
         this.lastProcessedMeshes = 0;
         return;
      }
      if (mc == null || !this.shouldActivate()) {
         this.count = 0;
         this.lastProcessedMeshes = 0;
         return;
      }
      if (!StellarisProceduralAssets.INSTANCE.ensureUploaded()) {
         this.count = 0;
         this.lastProcessedMeshes = 0;
         return;
      }

      RenderTarget main = mc.getMainRenderTarget();
      if (main == null || main.getColorTextureId() <= 0 || main.getDepthTextureId() <= 0) {
         this.count = 0;
         this.lastProcessedMeshes = 0;
         return;
      }
      int width = Math.max(1, main.width);
      int height = Math.max(1, main.height);
      int processed = this.count;

      StellarisGlGuard guard = StellarisGlGuard.capture();
      try (StellarisRenderFence ignoredFence = StellarisRenderFence.enterWithProjection("stellaris_hand_hdr")) {
         FxPipeline.syncBlendCache();
         StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
         int blackbodyTex = StellarisProceduralAssets.INSTANCE.blackbodyLutTexture();
         int blueNoiseTex = StellarisProceduralAssets.INSTANCE.blueNoiseTexture();
         int noise3dTex = StellarisProceduralAssets.INSTANCE.noise3dTexture();

         // 1. 线性摄入主画面（含刚绘制完毕的第一人称刀体）-> backdrop (RGBA16F)
         this.targets.backdrop.ensure(width, height);
         this.targets.backdrop.bindWrite();
         RenderSystem.disableBlend();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.setShaderTexture(0, main.getColorTextureId());
         StellarisPipeline.INSTANCE.drawFullscreen(StellarisShaders.sceneIngest, null, null, width, height);

         // 2. 保护性复制主深度（已含第一人称 glDepthRange(0.0, 0.05) 写入的手部深度）-> handDepth (R32F)
         this.copyMainDepthSafe(main.getDepthTextureId(), width, height);

         // 3. 在 handEmit 中以 >0.65 高能阈值 + 窗口空间精确自遮挡重绘排队的第一人称网格
         this.targets.handEmit.ensure(width, height);
         this.targets.handEmit.clear();
         this.targets.handEmit.bindWrite();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.enableBlend();
         RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);

         boolean useDepthSlice = StellarisBladeRenderTypes.allowFirstPersonDepthSlice();
         if (useDepthSlice) {
            GL11.glDepthRange(0.0, 0.05);
         }

         boolean drewAnyEmit = false;
         ShaderInstance bladeHdr = StellarisShaders.bladeHdr;
         try {
            for (int i = 0; i < processed; i++) {
               HandEntry e = this.pool.get(i);
               VertexBuffer vbo = StellarisBladeRenderQueue.getOrBakeBladeVbo(e.model, e.target);
               if (vbo == null) {
                  continue;
               }
               int texId = mc.getTextureManager().getTexture(e.texture).getId();
               bladeHdr.setSampler("Sampler0", texId);
               bladeHdr.setSampler("Sampler1", this.targets.handDepth.texture());
               bladeHdr.setSampler("Sampler2", texId);
               bladeHdr.setSampler("Sampler3", blackbodyTex);
               bladeHdr.setSampler("Sampler4", blueNoiseTex);
               StellarisBladeRenderTypes.applyBladeUniforms(bladeHdr, e.shaderMode, false, true, true, e.momentum);
               if (bladeHdr.MODEL_VIEW_MATRIX != null) {
                  bladeHdr.MODEL_VIEW_MATRIX.set(e.modelView);
               }
               if (bladeHdr.PROJECTION_MATRIX != null) {
                  bladeHdr.PROJECTION_MATRIX.set(e.projection);
               }
               vbo.bind();
               bladeHdr.apply();
               try {
                  StellarisPipeline.bindNoise3D(bladeHdr.getId(), noise3dTex);
                  vbo.draw();
                  drewAnyEmit = true;
               } finally {
                  StellarisGlGuard.syncActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
                  bladeHdr.clear();
                  VertexBuffer.unbind();
               }
            }
         } finally {
            if (useDepthSlice) {
               GL11.glDepthRange(0.0, 1.0);
            }
         }

         if (!drewAnyEmit) {
            this.lastProcessedMeshes = 0;
            return;
         }

         // 4. 4 级局部手部 Bloom（零新增着色器，直接复用 st_bloom_down / st_bloom_up）
         int handBloomTex = this.runHandBloom(width, height);
         if (handBloomTex == 0) {
            handBloomTex = this.targets.handEmit.texture();
         }

         // 5. 可选 1/4 分辨率高阈值微变形水平星芒（仅从针尖/4芒星核抽出克制水平丝芒）
         int handStreakTex = 0;
         if (snap.anamorphicStreaks() && StellarisShaders.anamorphic != null) {
            handStreakTex = this.runHandMicroStreak(width, height);
         }

         // 6. AgX 局部恒等保真回写 -> mainRenderTarget
         main.bindWrite(true);
         RenderSystem.disableBlend();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();

         RenderSystem.setShaderTexture(0, this.targets.backdrop.texture());
         RenderSystem.setShaderTexture(1, this.targets.handEmit.texture());
         RenderSystem.setShaderTexture(2, handBloomTex);
         RenderSystem.setShaderTexture(3, handStreakTex != 0 ? handStreakTex : handBloomTex);
         RenderSystem.setShaderTexture(4, blueNoiseTex);

         float bloomScale = Math.max(0.0F, Math.min(2.0F, snap.bloomStrength()));
         boolean hasStreak = handStreakTex != 0;
         float phase = StellarisPhaseState.bladePhase();
         float tintR = 0.14F * (1.0F - phase) + 0.92F * phase;
         float tintG = 0.88F * (1.0F - phase) + 0.32F * phase;
         float tintB = 1.00F * (1.0F - phase) + 0.96F * phase;

         ShaderInstance composite = StellarisShaders.handComposite;
         composite.safeGetUniform("HandParams").set(
            0.72F,
            0.52F * bloomScale,
            hasStreak ? (0.14F * bloomScale) : 0.0F,
            (float)(++this.frameCounter & 1023)
         );
         composite.safeGetUniform("StreakTint").set(tintR, tintG, tintB, hasStreak ? 1.0F : 0.0F);
         StellarisPipeline.INSTANCE.drawFullscreen(composite, null, null, width, height);
         this.lastProcessedMeshes = processed;
      } catch (Throwable throwable) {
         this.handFailed = true;
         this.lastProcessedMeshes = 0;
         if (!this.loggedFailure) {
            this.loggedFailure = true;
            Annihilationblade.LOGGER.error(
               "[Stellaris Engine] First-person Hand HDR Bloom failed and isolated cleanly; falling back until F3+T reload.",
               throwable
            );
         }
      } finally {
         this.count = 0;
         guard.restore();
         main.bindWrite(true);
      }
   }

   private void copyMainDepthSafe(int mainDepthTex, int width, int height) {
      boolean samplerSupported = StellarisGlGuard.supportsSamplerObjects();
      int savedSampler0 = samplerSupported ? GL33.glGetIntegeri(GL33.GL_SAMPLER_BINDING, 0) : 0;
      int prevDepthCompareMode = GL11.GL_NONE;
      boolean depthCompareModified = false;
      try {
         if (samplerSupported && savedSampler0 != 0) {
            GL33.glBindSampler(0, 0);
         }
         int prevBound2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, mainDepthTex);
         prevDepthCompareMode = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE);
         if (prevDepthCompareMode != GL11.GL_NONE) {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
            depthCompareModified = true;
         }
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevBound2d);

         this.targets.handDepth.ensure(width, height);
         this.targets.handDepth.bindWrite();
         RenderSystem.disableBlend();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.setShaderTexture(0, mainDepthTex);
         StellarisPipeline.INSTANCE.drawFullscreen(FxShaders.depthCopy, null, null, width, height);
      } finally {
         if (depthCompareModified) {
            int cur2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, mainDepthTex);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, prevDepthCompareMode);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, cur2d);
         }
         if (samplerSupported) {
            GL33.glBindSampler(0, savedSampler0);
         }
      }
   }

   private int runHandBloom(int width, int height) {
      ShaderInstance down = StellarisShaders.bloomDown;
      ShaderInstance up = StellarisShaders.bloomUp;
      if (down == null || up == null) {
         return 0;
      }

      int levels = 0;
      int srcTex = this.targets.handEmit.texture();
      int srcW = width;
      int srcH = height;
      RenderSystem.disableBlend();

      for (int i = 0; i < StellarisHandTarget.HAND_BLOOM_LEVELS; i++) {
         int w = width >> (i + 1);
         int h = height >> (i + 1);
         if (w < 2 || h < 2) {
            break;
         }
         FxTarget target = this.targets.bloomDown[i];
         target.ensure(w, h);
         target.bindWrite();
         RenderSystem.setShaderTexture(0, srcTex);
         RenderSystem.setShaderTexture(1, srcTex);
         RenderSystem.setShaderTexture(2, srcTex);
         RenderSystem.setShaderTexture(3, srcTex);
         down.safeGetUniform("TexelSize").set(1.0F / srcW, 1.0F / srcH);
         down.safeGetUniform("HeavyUvMax").set(1.0F, 1.0F);
         down.safeGetUniform("ReliefUvMax").set(1.0F, 1.0F);
         down.safeGetUniform("Prefilter").set(i == 0 ? 1.0F : 0.0F);
         down.safeGetUniform("LayerWeights").set(1.0F, 0.0F, 0.0F, 0.0F);
         StellarisPipeline.INSTANCE.drawFullscreen(down, null, null, w, h);
         srcTex = target.texture();
         srcW = w;
         srcH = h;
         levels++;
      }

      if (levels == 0) {
         return 0;
      }

      int lowerTex = this.targets.bloomDown[levels - 1].texture();
      int lowerW = this.targets.bloomDown[levels - 1].width();
      int lowerH = this.targets.bloomDown[levels - 1].height();
      for (int i = levels - 2; i >= 0; i--) {
         FxTarget target = this.targets.bloomUp[i];
         int tw = this.targets.bloomDown[i].width();
         int th = this.targets.bloomDown[i].height();
         target.ensure(tw, th);
         target.bindWrite();
         RenderSystem.setShaderTexture(0, lowerTex);
         RenderSystem.setShaderTexture(1, this.targets.bloomDown[i].texture());
         up.safeGetUniform("TexelSize").set(1.0F / lowerW, 1.0F / lowerH);
         float radius = i >= 1 ? 1.02F : 0.86F;
         float scatter = i >= 1 ? 0.62F : 0.48F;
         up.safeGetUniform("BlendParams").set(radius, scatter);
         StellarisPipeline.INSTANCE.drawFullscreen(up, null, null, tw, th);
         lowerTex = target.texture();
         lowerW = tw;
         lowerH = th;
      }
      return lowerTex;
   }

   private int runHandMicroStreak(int width, int height) {
      ShaderInstance shader = StellarisShaders.anamorphic;
      int sw = Math.max(4, width / 4);
      int sh = Math.max(4, height / 4);
      this.targets.streakA.ensure(sw, sh);
      this.targets.streakB.ensure(sw, sh);
      RenderSystem.disableBlend();

      int emitTex = this.targets.handEmit.texture();
      this.targets.streakA.bindWrite();
      RenderSystem.setShaderTexture(0, emitTex);
      RenderSystem.setShaderTexture(1, emitTex);
      RenderSystem.setShaderTexture(2, emitTex);
      RenderSystem.setShaderTexture(3, emitTex);
      shader.safeGetUniform("TexelSize").set(1.0F / sw, 1.0F / sh);
      shader.safeGetUniform("HeavyUvMax").set(1.0F, 1.0F);
      shader.safeGetUniform("ReliefUvMax").set(1.0F, 1.0F);
      shader.safeGetUniform("PassParams").set(0.0F, 1.85F, 0.0F, 0.0F);
      shader.safeGetUniform("LayerWeights").set(1.0F, 0.0F, 0.0F, 0.0F);
      StellarisPipeline.INSTANCE.drawFullscreen(shader, null, null, sw, sh);

      float resScale = Math.max(0.5F, sw / 480.0F);
      float[] strides = new float[]{1.0F, 2.2F, 4.8F};
      float[] decays = new float[]{0.80F, 0.76F, 0.70F};
      boolean readA = true;
      for (int p = 0; p < strides.length; p++) {
         FxTarget src = readA ? this.targets.streakA : this.targets.streakB;
         FxTarget dst = readA ? this.targets.streakB : this.targets.streakA;
         dst.bindWrite();
         RenderSystem.setShaderTexture(0, src.texture());
         RenderSystem.setShaderTexture(1, src.texture());
         RenderSystem.setShaderTexture(2, src.texture());
         RenderSystem.setShaderTexture(3, src.texture());
         shader.safeGetUniform("TexelSize").set(1.0F / sw, 1.0F / sh);
         shader.safeGetUniform("HeavyUvMax").set(1.0F, 1.0F);
         shader.safeGetUniform("ReliefUvMax").set(1.0F, 1.0F);
         shader.safeGetUniform("PassParams").set(1.0F, strides[p] * resScale, decays[p], 0.0F);
         shader.safeGetUniform("LayerWeights").set(1.0F, 0.0F, 0.0F, 0.0F);
         StellarisPipeline.INSTANCE.drawFullscreen(shader, null, null, sw, sh);
         readA = !readA;
      }
      return (readA ? this.targets.streakA : this.targets.streakB).texture();
   }

   public void onShadersReloaded() {
      this.handFailed = false;
      this.loggedFailure = false;
      this.count = 0;
      this.capturing = false;
      this.lastProcessedMeshes = 0;
   }

   public void release() {
      this.targets.destroyAll();
      this.count = 0;
      this.capturing = false;
      this.lastProcessedMeshes = 0;
   }

   public String statusTag() {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      if (this.handFailed) {
         return "FAILED(F3+T恢复)";
      }
      if (!snap.rendererEnabled()) {
         return "OFF(引擎关)";
      }
      if (!snap.firstPersonHandHdrBloom()) {
         return "OFF(配置关)";
      }
      if (FxCompat.shaderPackActive()) {
         return "IRIS-FALLBACK";
      }
      if (StellarisPipeline.INSTANCE.quality().effectiveSpec().preset() == ModConfig.StellarisQualityPreset.FALLBACK) {
         return "FALLBACK";
      }
      if (!StellarisShaders.handPostReady()) {
         return "SHADERS-WAIT";
      }
      return "ON(4级Bloom" + (snap.anamorphicStreaks() ? "+微星芒" : "") + ", meshes=" + this.lastProcessedMeshes + ")";
   }
}
