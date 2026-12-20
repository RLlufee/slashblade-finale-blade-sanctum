package QWQ.QingYi.annihilationblade.render.client.pipeline;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.core.FxInstance;
import QWQ.QingYi.annihilationblade.render.client.core.FxPass;
import QWQ.QingYi.annihilationblade.render.client.core.FxScreenState;
import QWQ.QingYi.annihilationblade.render_engine.FxGeometry;
import QWQ.QingYi.annihilationblade.render_engine.target.FxTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.gl.SharedDepthProvider;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;

/**
 * 专属渲染管线。每帧（仅在有可见特效时）执行：
 * <ol>
 *   <li>深度捕获：在 Fabulous 透明度后处理覆盖主深度之前，把场景深度复制到 R32F 纹理（AFTER_WEATHER）。</li>
 *   <li>预乘 Alpha 本体/暗部层（按需）：绘制暗黑空间切口、深色烟壳、半透明能量膜，不直接进入全屏泛光。</li>
 *   <li>网格 HDR 特效层：法阵、3D 刀光弧、3D 嵌套光柱、大气再入火壳、闪电等写入 RGBA16F 层。</li>
 *   <li>场景通道（B 档）：复制主画面后串行执行空间碎裂折射 / 黑洞透镜 / 冲击波扭曲。</li>
 *   <li>体积通道（B 档）：IGN 抖动光线步进的体积裂隙与雾效，低分辨率累积。</li>
 *   <li>泛光：仅对 HDR 特效层 + 体积层做带 Soft-Knee 阈值与 Karis Average 的 6 级降/升采样。</li>
 *   <li>合成：场景 + 本体暗部层 + 线性空间 HDR 发光与泛光，同步施加径向/速度线模糊、色差、过曝爆闪、冲击帧与 Bayer8 消色带。</li>
 * </ol>
 * 整个流程在 AFTER_LEVEL 执行，天然兼容光影包且不影响第一人称手持物。
 */
@OnlyIn(Dist.CLIENT)
public final class FxPipeline {
   public static final FxPipeline INSTANCE = new FxPipeline();
   private static final int BLOOM_LEVELS = 6;
   private static final Matrix4f IDENTITY = new Matrix4f();
   private static final ResourceLocation FLOW_NOISE = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "textures/fx/fx_flow_noise.png");

   private final FxTarget depth = new FxTarget(FxTarget.Format.R32F);
   private final FxTarget body = new FxTarget(FxTarget.Format.RGBA16F);
   private final FxTarget fx = new FxTarget(FxTarget.Format.RGBA16F);
   private final FxTarget volume = new FxTarget(FxTarget.Format.RGBA16F);
   private final FxTarget sceneA = new FxTarget(FxTarget.Format.RGBA8);
   private final FxTarget sceneB = new FxTarget(FxTarget.Format.RGBA8);
   private final FxTarget[] bloomDown = new FxTarget[BLOOM_LEVELS];
   private final FxTarget[] bloomUp = new FxTarget[BLOOM_LEVELS];

   private VertexBuffer fullscreenVbo;
   private boolean depthCaptured;
   private boolean failed;
   private boolean loggedFailure;

   private FxPipeline() {
      for (int i = 0; i < BLOOM_LEVELS; i++) {
         this.bloomDown[i] = new FxTarget(FxTarget.Format.RGBA16F);
         this.bloomUp[i] = new FxTarget(FxTarget.Format.RGBA16F);
      }
      EnginePipeline.registerSharedDepthProvider(new SharedDepthProvider() {
         @Override
         public int ensureSharedDepthTexture() {
            return FxPipeline.this.ensureSharedDepthTexture();
         }

         @Override
         public ShaderInstance depthCopyShader() {
            return FxShaders.depthCopy;
         }
      });
   }

   /** 渲染器当前是否可用（配置开启、着色器就绪、未发生运行时错误、光影包策略允许）。 */
   public boolean active() {
      ModConfig.ClientRenderer config = ModConfig.CLIENT.clientRenderer;
      if (this.failed || !config.enabled.getValue() || !FxShaders.coreReady()) {
         return false;
      }
      return !FxCompat.shaderPackActive() || config.withShaderPack.getValue();
   }

   public boolean volumetricEnabled() {
      return ModConfig.CLIENT.clientRenderer.volumetric.getValue();
   }

   /** 体积光线步进步数，由画质档位决定。 */
   public int volumeSteps() {
      return switch (ModConfig.CLIENT.clientRenderer.volumetricQuality.getValue()) {
         case 1 -> 12;
         case 3 -> 32;
         default -> 22;
      };
   }

   private float volumeScale() {
      return ModConfig.CLIENT.clientRenderer.volumetricQuality.getValue() >= 3 ? 1.0F : 0.5F;
   }

   void onShadersReloaded() {
      this.failed = false;
      this.loggedFailure = false;
   }

   public void beginFrame() {
      this.depthCaptured = false;
   }

   /**
    * 强制把原版 {@link BlendMode} 静态缓存 {@code lastApplied} 对齐到标准 core shader 混合模式。
    * 原版 {@code BlendMode.apply()} 仅在 {@code opaque} 翻转时更新 {@code lastApplied}，
    * 因此先切一次不透明再切回标准混合，确保此后全部 20 个 {@code fx_*.json} 的 {@code shader.apply()}
    * 命中相等缓存成为空操作，不再覆盖 {@code RenderSystem} 显式设置的禁用/预乘/加法混合状态。
    */
   public static void syncBlendCache() {
      GlGuard.syncBlendCache();
   }

   /**
    * 供星穹引擎（Stellaris Engine）跨包共享本帧已捕获的 R32F 深度纹理。
    * 独立于旧管线 {@code failed} 熔断标志，防止旧管线偶发异常连坐星穹引擎；捕获失败时返回 0。
    */
   public int ensureSharedDepthTexture() {
      if (!this.depthCaptured) {
         this.captureDepthInternal(true);
      }
      return this.depthCaptured ? this.depth.texture() : 0;
   }

   /** 当前帧是否已经完成 R32F 深度捕获。 */
   public boolean isDepthCaptured() {
      return this.depthCaptured;
   }

   /** 在整帧（含星穹引擎）全部渲染结束后归零本帧深度捕获标记。 */
   public void endFrame() {
      this.depthCaptured = false;
   }

   /**
    * 复制当前主深度。会完整恢复调用前的帧缓冲绑定、混合因子与视口（Fabulous 下此时绑定的是天气目标）。
    */
   public void captureDepth() {
      this.captureDepthInternal(false);
   }

   /** 复制当前主深度；当 {@code allowWhenOldFailed} 为 true 时，即便旧管线熔断仍为星穹引擎抢先抓取不透明深度。 */
   public void captureDepth(boolean allowWhenOldFailed) {
      this.captureDepthInternal(allowWhenOldFailed);
   }

   private void captureDepthInternal(boolean allowWhenOldFailed) {
      ShaderInstance shader = FxShaders.depthCopy;
      if (shader == null || (!allowWhenOldFailed && this.failed)) {
         return;
      }
      RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
      if (main.getDepthTextureId() <= 0) {
         return;
      }
      int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
      int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
      int[] viewport = new int[4];
      GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
      StateGuard guard = StateGuard.capture();
      int savedTexture = RenderSystem.getShaderTexture(0);
      boolean samplerSupported = GlGuard.supportsSamplerObjects();
      int savedSampler0 = samplerSupported ? GL33.glGetIntegeri(GL33.GL_SAMPLER_BINDING, 0) : 0;
      int mainDepthTex = main.getDepthTextureId();
      int prevDepthCompareMode = GL11.GL_NONE;
      boolean depthCompareModified = false;
      try {
         if (samplerSupported && savedSampler0 != 0) {
            GL33.glBindSampler(0, 0);
         }
         // 显式关闭主深度纹理的硬件阴影比较模式（GL_TEXTURE_COMPARE_MODE = GL_NONE），杜绝部分光影/驱动返回 0/1 比较值
         int prevBound2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, mainDepthTex);
         prevDepthCompareMode = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE);
         if (prevDepthCompareMode != GL11.GL_NONE) {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
            depthCompareModified = true;
         }
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevBound2d);

         syncBlendCache();
         this.depth.ensure(main.width, main.height);
         this.depth.bindWrite();
         RenderSystem.disableBlend();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.setShaderTexture(0, mainDepthTex);
         this.fullscreen(shader);

         // Fabulous! 模式下 ITEM_ENTITY_TARGET 拥有独立深度附件（含刚冲刷的刀挂台与第三人称拔刀剑），
         // 用硬件 GL_MIN 合并至共享 R32F 深度（同时仍排除尚未绘制的 translucent 遮光玻璃与水层）。
         if (Minecraft.useShaderTransparency() && Minecraft.getInstance().levelRenderer != null) {
            RenderTarget itemTarget = Minecraft.getInstance().levelRenderer.getItemEntityTarget();
            int itemDepthTex = itemTarget != null ? itemTarget.getDepthTextureId() : 0;
            if (itemDepthTex > 0 && itemDepthTex != mainDepthTex) {
               int prevItem2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
               GL11.glBindTexture(GL11.GL_TEXTURE_2D, itemDepthTex);
               int prevItemCompare = GL11.glGetTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE);
               boolean itemCompareMod = (prevItemCompare != GL11.GL_NONE);
               if (itemCompareMod) {
                  GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
               }
               GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevItem2d);
               try {
                  RenderSystem.enableBlend();
                  GL14.glBlendEquation(GL14.GL_MIN);
                  RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
                  RenderSystem.setShaderTexture(0, itemDepthTex);
                  this.fullscreen(shader);
               } finally {
                  GL14.glBlendEquation(GL14.GL_FUNC_ADD);
                  RenderSystem.disableBlend();
                  if (itemCompareMod) {
                     int curItem2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
                     GL11.glBindTexture(GL11.GL_TEXTURE_2D, itemDepthTex);
                     GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, prevItemCompare);
                     GL11.glBindTexture(GL11.GL_TEXTURE_2D, curItem2d);
                  }
               }
            }
         }
         this.depthCaptured = true;
      } catch (Throwable throwable) {
         if (!allowWhenOldFailed) {
            this.fail("depth capture", throwable);
         } else {
            Annihilationblade.LOGGER.error("[Stellaris Engine] Shared depth capture failed.", throwable);
         }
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
         RenderSystem.setShaderTexture(0, savedTexture);
         guard.restore();
         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
         GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
         GlStateManager._viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
      }
   }

   /**
    * 执行整帧特效渲染并合成回主画面。
    */
   public void render(FxFrame frame, List<FxInstance> instances, FxScreenState screen) {
      if (this.failed || FxShaders.world == null || FxShaders.composite == null) {
         return;
      }
      Minecraft minecraft = Minecraft.getInstance();
      RenderTarget main = minecraft.getMainRenderTarget();
      int width = main.width;
      int height = main.height;
      if (!this.depthCaptured) {
         this.captureDepth();
         if (!this.depthCaptured) {
            return;
         }
      }

      ModConfig.ClientRenderer config = ModConfig.CLIENT.clientRenderer;
      StateGuard guard = StateGuard.capture();
      int[] savedTextures = new int[6];
      for (int i = 0; i < savedTextures.length; i++) {
         savedTextures[i] = RenderSystem.getShaderTexture(i);
      }
      RenderSystem.backupProjectionMatrix();
      PoseStack modelView = RenderSystem.getModelViewStack();
      modelView.pushPose();
      try {
         syncBlendCache();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.setShaderTexture(0, this.depth.texture());
         RenderSystem.setShaderTexture(1, FLOW_NOISE);
         RenderSystem.setProjectionMatrix(frame.projection, VertexSorting.DISTANCE_TO_ORIGIN);
         modelView.setIdentity();
         modelView.mulPoseMatrix(frame.view);
         RenderSystem.applyModelViewMatrix();

         // 0. 预乘 Alpha 本体/暗部层（按需启用：暗芯刀弧、深色烟壳、半透明护盾膜）
         boolean anyBodyRequested = false;
         for (FxInstance instance : instances) {
            if (!instance.isRenderFailed() && instance.hasBody()) {
               anyBodyRequested = true;
               break;
            }
         }
         boolean hasBody = false;
         if (anyBodyRequested) {
            this.body.ensure(width, height);
            this.body.clear();
            this.body.bindWrite();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
            FxGeometry bodyGeometry = new FxGeometry(frame, true);
            for (FxInstance instance : instances) {
               if (!instance.isRenderFailed() && instance.hasBody()) {
                  try {
                     instance.renderBody(bodyGeometry, frame);
                     bodyGeometry.clearOccluder();
                     bodyGeometry.clearGeoCenter();
                  } catch (RuntimeException ex) {
                     bodyGeometry.abortBatch();
                     instance.markRenderFailed();
                     Annihilationblade.LOGGER.error("[AnnihilationBlade FX] Isolated renderBody failure in {}; keeping pipeline active for other effects.", instance.getClass().getSimpleName(), ex);
                  }
               }
            }
            hasBody = bodyGeometry.drawCalls() > 0;
         }

         // 1. 网格 HDR 特效层
         this.fx.ensure(width, height);
         this.fx.clear();
         this.fx.bindWrite();
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.enableBlend();
         RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
         FxGeometry geometry = new FxGeometry(frame, false);
         for (FxInstance instance : instances) {
            if (instance.isRenderFailed()) {
               continue;
            }
            try {
               instance.renderGeometry(geometry, frame);
               geometry.clearOccluder();
               geometry.clearGeoCenter();
            } catch (RuntimeException ex) {
               geometry.abortBatch();
               instance.markRenderFailed();
               Annihilationblade.LOGGER.error("[AnnihilationBlade FX] Isolated renderGeometry failure in {}; keeping pipeline active for other effects.", instance.getClass().getSimpleName(), ex);
            }
         }
         boolean hasGeometry = geometry.drawCalls() > 0;
         modelView.setIdentity();
         RenderSystem.applyModelViewMatrix();

         // 2. 收集 B 档通道
         List<FxPass> scenePasses = new ArrayList<>();
         List<FxPass> volumePasses = new ArrayList<>();
         if (this.volumetricEnabled()) {
            List<FxPass> passes = new ArrayList<>();
            for (FxInstance instance : instances) {
               if (instance.isRenderFailed()) {
                  continue;
               }
               try {
                  instance.collectPasses(frame, passes);
               } catch (RuntimeException ex) {
                  instance.markRenderFailed();
                  Annihilationblade.LOGGER.error("[AnnihilationBlade FX] Isolated collectPasses failure in {}; keeping pipeline active for other effects.", instance.getClass().getSimpleName(), ex);
               }
            }
            for (FxPass pass : passes) {
               if (pass.shader().get() != null) {
                  (pass.kind() == FxPass.Kind.SCENE ? scenePasses : volumePasses).add(pass);
               }
            }
         }

         // 若所有层与屏幕效果都为空，直接退出，避免无谓的全屏 Blit 与合成
         if (!hasBody && !hasGeometry && scenePasses.isEmpty() && volumePasses.isEmpty() && screen.idle()) {
            return;
         }

         // 3. 场景通道：复制主画面后串行处理
         this.sceneA.ensure(width, height);
         GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.sceneA.framebuffer());
         GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
         int sceneTexture = this.sceneA.texture();
         if (!scenePasses.isEmpty()) {
            this.sceneB.ensure(width, height);
            boolean writeB = true;
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            for (FxPass pass : scenePasses) {
               FxTarget out = writeB ? this.sceneB : this.sceneA;
               out.bindWrite();
               ShaderInstance shader = pass.shader().get();
               RenderSystem.setShaderTexture(0, sceneTexture);
               RenderSystem.setShaderTexture(1, this.depth.texture());
               this.commonUniforms(shader, frame, out.width(), out.height());
               pass.uniforms().accept(shader);
               this.fullscreen(shader);
               sceneTexture = out.texture();
               writeB = !writeB;
            }
         }

         // 4. 体积通道：加法累积
         boolean hasVolume = !volumePasses.isEmpty();
         if (hasVolume) {
            float scale = this.volumeScale();
            this.volume.ensure(Math.max(1, (int)(width * scale)), Math.max(1, (int)(height * scale)));
            this.volume.clear();
            this.volume.bindWrite();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
            for (FxPass pass : volumePasses) {
               ShaderInstance shader = pass.shader().get();
               RenderSystem.setShaderTexture(0, this.depth.texture());
               RenderSystem.setShaderTexture(1, this.depth.texture());
               this.commonUniforms(shader, frame, this.volume.width(), this.volume.height());
               pass.uniforms().accept(shader);
               this.fullscreen(shader);
            }
            RenderSystem.disableBlend();
         }

         // 5. 泛光（仅当本帧存在 HDR 网格或体积发光时才执行，空层跳过整条泛光链）
         float bloomStrength = config.bloom.getValue() ? (float)(config.bloomStrength.getValue() * (1.0 + screen.bloomBoost)) : 0.0F;
         int bloomTexture = 0;
         if ((hasGeometry || hasVolume) && bloomStrength > 0.001F && FxShaders.bloomDown != null && FxShaders.bloomUp != null) {
            bloomTexture = this.bloom(width, height, hasVolume);
         }

         // 6. 合成回主画面（当启用径向模糊/速度线/色差时，拆成 HDR 预合成 + 单纹理后处理两阶段，把最重帧采样量降到 1/4 以下）
         ShaderInstance composite = FxShaders.composite;
         float aberration = (float)(screen.aberration * config.chromaticAberration.getValue());
         boolean multiTapPost = screen.zoomBlur > 0.001F || screen.dashBlur > 0.001F || aberration > 0.001F;
         float bodyWeight = hasBody ? 1.0F : 0.0F;
         float volumeWeight = hasVolume ? 1.0F : 0.0F;
         float activeBloom = bloomTexture != 0 ? bloomStrength : 0.0F;

         RenderSystem.setShaderTexture(0, sceneTexture);
         RenderSystem.setShaderTexture(1, this.fx.texture());
         RenderSystem.setShaderTexture(2, hasVolume ? this.volume.texture() : this.fx.texture());
         RenderSystem.setShaderTexture(3, bloomTexture != 0 ? bloomTexture : this.fx.texture());
         RenderSystem.setShaderTexture(4, hasBody ? this.body.texture() : this.fx.texture());
         this.commonUniforms(composite, frame, width, height);
         composite.safeGetUniform("BodyWeight").set(bodyWeight);
         composite.safeGetUniform("VolumeWeight").set(volumeWeight);
         composite.safeGetUniform("BloomStrength").set(activeBloom);

         int finalSceneTexture = sceneTexture;
         if (multiTapPost) {
            // 复用另一张闲置的场景缓冲（sceneA/sceneB 乒乓切换）存放单次 HDR 预合成结果，零新增显存
            FxTarget precompTarget = sceneTexture == this.sceneA.texture() ? this.sceneB : this.sceneA;
            precompTarget.ensure(width, height);
            precompTarget.bindWrite();
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            composite.safeGetUniform("PostMode").set(1.0F);
            this.fullscreen(composite);
            finalSceneTexture = precompTarget.texture();
         }

         // 每次 ensure/resize 可能由原版 RenderTarget._resize() 重新开启深度测试，回写主画面前必须显式关闭
         main.bindWrite(true);
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.disableBlend();
         RenderSystem.setShaderTexture(0, finalSceneTexture);
         float flash = (float)(screen.flash * config.screenFlash.getValue());
         composite.safeGetUniform("PostMode").set(multiTapPost ? 2.0F : 0.0F);
         composite.safeGetUniform("Flash").set(screen.flashR, screen.flashG, screen.flashB, Math.min(1.0F, flash));
         composite.safeGetUniform("FlashExtra").set(screen.flashBoost, 0.0F);
         composite.safeGetUniform("Aberration").set(aberration);
         composite.safeGetUniform("ZoomBlur").set(screen.zoomBlur);
         composite.safeGetUniform("DashBlur").set(screen.dashBlur);
         composite.safeGetUniform("Center").set(screen.centerX, screen.centerY);
         composite.safeGetUniform("Vignette").set(screen.vignetteR, screen.vignetteG, screen.vignetteB, screen.vignette);
         composite.safeGetUniform("Desaturate").set(screen.desaturate);
         // 冲击帧属于强闪烁画面，受「闪白强度」配置约束（设为 0 即关闭）
         float impact = (float)(screen.impactFrame * config.screenFlash.getValue());
         composite.safeGetUniform("ImpactFrame").set(Math.min(1.0F, impact), screen.impactInvert ? 1.0F : 0.0F);
         this.fullscreen(composite);
      } catch (Throwable throwable) {
         this.fail("frame", throwable);
      } finally {
         // 若某特效在 FxGeometry.begin()~end() 间抛异常，必须调用 endOrDiscardIfEmpty() 真正重置 building=false，防止后续原版渲染抛 Already building! 硬崩
         BufferBuilder globalBuilder = Tesselator.getInstance().getBuilder();
         if (globalBuilder.building()) {
            BufferBuilder.RenderedBuffer stray = globalBuilder.endOrDiscardIfEmpty();
            if (stray != null) {
               stray.release();
            }
         }
         modelView.popPose();
         RenderSystem.applyModelViewMatrix();
         RenderSystem.restoreProjectionMatrix();
         for (int i = 0; i < savedTextures.length; i++) {
            RenderSystem.setShaderTexture(i, savedTextures[i]);
         }
         guard.restore();
         main.bindWrite(true);
      }
   }

   private int bloom(int width, int height, boolean hasVolume) {
      ShaderInstance down = FxShaders.bloomDown;
      ShaderInstance up = FxShaders.bloomUp;
      int levels = 0;
      int sourceWidth = width;
      int sourceHeight = height;
      int source = this.fx.texture();
      RenderSystem.disableBlend();
      for (int i = 0; i < BLOOM_LEVELS; i++) {
         int w = width >> (i + 1);
         int h = height >> (i + 1);
         if (w < 2 || h < 2) {
            break;
         }
         FxTarget target = this.bloomDown[i];
         target.ensure(w, h);
         target.bindWrite();
         RenderSystem.setShaderTexture(0, source);
         RenderSystem.setShaderTexture(1, i == 0 && hasVolume ? this.volume.texture() : source);
         down.safeGetUniform("TexelSize").set(1.0F / sourceWidth, 1.0F / sourceHeight);
         down.safeGetUniform("Prefilter").set(i == 0 ? 1.0F : 0.0F);
         down.safeGetUniform("VolumeWeight").set(i == 0 && hasVolume ? 1.0F : 0.0F);
         this.fullscreen(down);
         source = target.texture();
         sourceWidth = w;
         sourceHeight = h;
         levels++;
      }
      if (levels == 0) {
         return 0;
      }
      int lower = this.bloomDown[levels - 1].texture();
      int lowerWidth = this.bloomDown[levels - 1].width();
      int lowerHeight = this.bloomDown[levels - 1].height();
      for (int i = levels - 2; i >= 0; i--) {
         FxTarget target = this.bloomUp[i];
         target.ensure(this.bloomDown[i].width(), this.bloomDown[i].height());
         target.bindWrite();
         RenderSystem.setShaderTexture(0, lower);
         RenderSystem.setShaderTexture(1, this.bloomDown[i].texture());
         up.safeGetUniform("TexelSize").set(1.0F / lowerWidth, 1.0F / lowerHeight);
         up.safeGetUniform("Radius").set(1.0F);
         this.fullscreen(up);
         lower = target.texture();
         lowerWidth = target.width();
         lowerHeight = target.height();
      }
      return lower;
   }

   private void commonUniforms(ShaderInstance shader, FxFrame frame, int outWidth, int outHeight) {
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("InvView").set(frame.inverseView);
      shader.safeGetUniform("ViewProj").set(frame.viewProjection);
      shader.safeGetUniform("FxTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)outWidth, (float)outHeight);
      shader.safeGetUniform("Steps").set((float)this.volumeSteps());
   }

   private void ensureFullscreenVbo() {
      if (this.fullscreenVbo != null) {
         return;
      }
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      builder.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION);
      // 单个全屏大三角形覆盖 [-1,1]x[-1,1]，零对角线辅助像素浪费且避免每 Pass 重新上传 VBO
      builder.vertex(-1.0, -1.0, 0.0).endVertex();
      builder.vertex(3.0, -1.0, 0.0).endVertex();
      builder.vertex(-1.0, 3.0, 0.0).endVertex();
      vbo.bind();
      vbo.upload(builder.end());
      VertexBuffer.unbind();
      this.fullscreenVbo = vbo;
   }

   private void fullscreen(ShaderInstance shader) {
      this.ensureFullscreenVbo();
      this.fullscreenVbo.bind();
      this.fullscreenVbo.drawWithShader(IDENTITY, IDENTITY, shader);
      VertexBuffer.unbind();
   }

   private void fail(String stage, Throwable throwable) {
      this.failed = true;
      if (!this.loggedFailure) {
         this.loggedFailure = true;
         Annihilationblade.LOGGER.error("[AnnihilationBlade FX] Renderer disabled after an error during {}; falling back to particles until resources reload.", stage, throwable);
      }
   }

   /** 释放全部离屏目标与静态全屏 VBO（断开世界时调用，节省显存）。 */
   public void release() {
      this.depth.destroy();
      this.body.destroy();
      this.fx.destroy();
      this.volume.destroy();
      this.sceneA.destroy();
      this.sceneB.destroy();
      for (int i = 0; i < BLOOM_LEVELS; i++) {
         this.bloomDown[i].destroy();
         this.bloomUp[i].destroy();
      }
      if (this.fullscreenVbo != null) {
         RenderSystem.assertOnRenderThread();
         this.fullscreenVbo.close();
         this.fullscreenVbo = null;
      }
   }

   /**
    * 读取真实 GL 状态（含分离混合因子）并在结束时通过 RenderSystem 恢复，保证原版状态缓存与真实状态一致。
    */
   public record StateGuard(boolean blend, boolean depthTest, boolean cull, boolean depthMask, int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
      public static StateGuard capture() {
         return new StateGuard(
            GL11.glIsEnabled(GL11.GL_BLEND),
            GL11.glIsEnabled(GL11.GL_DEPTH_TEST),
            GL11.glIsEnabled(GL11.GL_CULL_FACE),
            GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK),
            GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB),
            GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),
            GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA),
            GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA)
         );
      }

      public void restore() {
         RenderSystem.blendFuncSeparate(this.srcRgb, this.dstRgb, this.srcAlpha, this.dstAlpha);
         if (this.blend) {
            RenderSystem.enableBlend();
         } else {
            RenderSystem.disableBlend();
         }
         if (this.depthTest) {
            RenderSystem.enableDepthTest();
         } else {
            RenderSystem.disableDepthTest();
         }
         if (this.cull) {
            RenderSystem.enableCull();
         } else {
            RenderSystem.disableCull();
         }
         RenderSystem.depthMask(this.depthMask);
      }
   }
}
