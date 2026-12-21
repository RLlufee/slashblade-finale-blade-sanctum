package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.render_engine.capture.CinemaTextures;
import QWQ.QingYi.annihilationbladeex.render_engine.capture.ProceduralAssets;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.ImmediatelyFastCompat;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.RenderFence;
import QWQ.QingYi.annihilationbladeex.render_engine.target.FxTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * 湮灭之刃电影级零测地线史瓦西黑洞 HDR Tooltip 渲染引擎（MRT 单遍双输出 × 零频闪原生 sRGB 合成）。
 * <ol>
 *   <li><b>Pass Z1（{@link #renderBlackHoleBack}）</b>：
 *       原生 1:1 {@code glBlitFramebuffer} 拷屏 → 单遍 MRT 3D RK4 零测地线黑洞光追同时写出
 *       {@code hdrDual.colorTexture}（Z1 背层完整单路能量守恒黑洞/吸积盘/弯曲银河/外环后半）与 {@code hdrDual.emitTexture}（Z3 前层 360° 环抱外环前半与断空刀痕）
 *       → 仅对纯黑洞辐射跑三尺度高斯 Bloom/Halation + 双遍水平变形星芒 → 在全分辨率与原生 1:1 未降采样、未经 AgX 的 {@code screenCopy} 丝滑合成，
 *       确保 {@code masterAlpha → 0} 时零偏色、零暗角跳变、零频闪；</li>
 *   <li><b>Pass Z2</b>：由 {@link QWQ.QingYi.annihilationbladeex.annihilation_blade.client.TerminusTooltipRenderer} 绘制极薄透明档案面板与清晰矢量文字；</li>
 *   <li><b>Pass Z3（{@link #renderBlackHoleFront}）</b>：
 *       零二次光追！直接消费 Z1 产出的 {@code hdrDual.emitTexture}（360° 环抱外环前半圈与断空刀痕）跑前景轻柔 Bloom/星芒，以物理预乘 Alpha 叠合于文字板前方；</li>
 *   <li><b>Pass Z4（{@link #renderPostLawAndOverlay}）</b>：
 *       点击 1 SA + 6 SE 芯片时执行全屏空间变形/斜斩错位/蓝图 CRT 归零后处理与顶层星芒。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusLiquidGlassPass {
   public static final TerminusLiquidGlassPass INSTANCE = new TerminusLiquidGlassPass();

   private static final float[] CLEAR_ZERO = new float[]{0.0F, 0.0F, 0.0F, 0.0F};

   public enum DebugPreviewMode {
      OFF,
      DEFAULT,
      BURST,
      BLUEPRINT,
      BLUEPRINT_SCAN,
      BLUEPRINT_CUT_RIFT,
      BLUEPRINT_RIFT_CUT,
      PINNED,
      ORBIT,
      CLOSEUP,
      CLASSIC,
      POEM,
      DISMISS,
      CAUSAL_CUT_RIFT,
      CAUSAL_RIFT_CUT,
      CAUSAL_ECHO,
      RES_FRACTURE,
      RES_TIME_PHANTOM,
      RES_VOID_ZONE,
      RES_ECHO_CHAIN,
      RES_HARMONIC,
      LAW_SA,
      LAW_DANKONG,
      LAW_RIFT,
      LAW_CAUSALITY,
      LAW_ECHO,
      LAW_PHANTOM,
      LAW_VOID;

      public TerminusTooltipShowcaseController.LawType debugLawType() {
         return switch (this) {
            case LAW_SA -> TerminusTooltipShowcaseController.LawType.SPATIAL_FRACTURE;
            case LAW_DANKONG -> TerminusTooltipShowcaseController.LawType.DANKONG;
            case LAW_RIFT -> TerminusTooltipShowcaseController.LawType.WORLD_RIFT;
            case LAW_CAUSALITY -> TerminusTooltipShowcaseController.LawType.CAUSALITY_COLLAPSE;
            case LAW_ECHO -> TerminusTooltipShowcaseController.LawType.TERMINUS_ECHO;
            case LAW_PHANTOM -> TerminusTooltipShowcaseController.LawType.PHANTOM_JUDGEMENT;
            case LAW_VOID -> TerminusTooltipShowcaseController.LawType.VOID_DOMINION;
            default -> TerminusTooltipShowcaseController.LawType.NONE;
         };
      }
   }

   public record LayoutSpec(
      float mainX,
      float mainY,
      float mainW,
      float mainH,
      float mouseGuiX,
      float mouseGuiY,
      int guiWidth,
      int guiHeight,
      float timeSec,
      TerminusStickyTooltipController.FrameInteraction interaction
   ) {
   }

   private final TerminusBlackHoleTargets targets = new TerminusBlackHoleTargets();
   private final TerminusShardBatchRenderer shardBatchRenderer = new TerminusShardBatchRenderer();
   @Nullable private VertexBuffer fullscreenVbo;
   private boolean degraded;
   private DebugPreviewMode debugPreviewMode = DebugPreviewMode.OFF;

   // 记录本帧 Z1 计算好的屏幕像素黑洞中心与视场缩放，供 Z1 引力折射与 Z2A/Z2B 万花筒碎镜直接复用
   private float lastBhCxFb;
   private float lastBhCyFb;
   private float lastFovScaleFb = 256.0F;
   private boolean mrtPopulatedThisFrame;
   private boolean shardBackdropCapturedThisFrame;
   private final float[] voidZonePxScratch = new float[4];

   private TerminusLiquidGlassPass() {
   }

   public DebugPreviewMode debugPreviewMode() {
      return this.debugPreviewMode;
   }

   public void setDebugPreviewMode(@Nullable DebugPreviewMode mode) {
      this.debugPreviewMode = mode == null ? DebugPreviewMode.OFF : mode;
   }

   public void clearDegraded() {
      this.degraded = false;
   }

   public float lastBhCxFb() {
      return this.lastBhCxFb;
   }

   public float lastBhCyFb() {
      return this.lastBhCyFb;
   }

   public float lastFovScaleFb() {
      return this.lastFovScaleFb;
   }

   public float effectiveBlueprintMix(float liveMix) {
      return this.resolveEffectiveBlueprintMix(liveMix);
   }

   /** 当 Z1 合成后又叠加了真实三维刀体时，刷新 screenCopy 折射源使 Z2A/Z2B 万花筒碎镜折射出刀身刃影（零活动 FBO 自采样）。 */
   public void recaptureShardBackdrop() {
      if (!this.shardBackdropCapturedThisFrame || !this.targets.screenCopy.ready()) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 2 || fbH <= 2) {
         return;
      }
      GlGuard guard = GlGuard.capture();
      try {
         int savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
         GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.screenCopy.framebuffer());
         GL30.glBlitFramebuffer(0, 0, fbW, fbH, 0, 0, fbW, fbH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
      } finally {
         guard.restore();
         GlGuard.syncBlendCache();
      }
   }

   public boolean canRender() {
      if (this.degraded || this.debugPreviewMode == DebugPreviewMode.CLASSIC) {
         return false;
      }
      EngineConfigSnapshot engineCfg = EngineConfigSnapshot.current();
      if (!engineCfg.rendererEnabled() || engineCfg.qualityPreset() == ModConfig.StellarisQualityPreset.FALLBACK) {
         return false;
      }
      TerminusConfigSnapshot tCfg = TerminusConfigSnapshot.current();
      if (this.debugPreviewMode == DebugPreviewMode.OFF && !tCfg.usesLiquidGlassTooltip()) {
         return false;
      }
      return TerminusShaders.tooltipBlackHoleReady();
   }

   /**
    * Pass Z1：单遍 MRT 零测地线史瓦西黑洞光追（同步产出 Z1 背层与 Z3 前层）+ 纯黑洞多级 Bloom/星芒 + 零频闪 1:1 原生背景合成。
    */
   public boolean renderBlackHoleBack(GuiGraphics graphics, LayoutSpec spec) {
      this.mrtPopulatedThisFrame = false;
      this.shardBackdropCapturedThisFrame = false;
      if (!this.canRender()) {
         return false;
      }
      ShaderInstance bhShader = TerminusShaders.tooltipBlackHole;
      ShaderInstance postShader = TerminusShaders.tooltipHdrPost;
      if (bhShader == null || postShader == null) {
         return false;
      }

      TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
      float masterAlpha = Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);
      if (masterAlpha <= 0.002F) {
         return true;
      }

      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
         return false;
      }

      graphics.flush();
      ImmediatelyFastCompat.flushHudBatchingIfActive();
      float renderScale = resolveHdrRenderScale();
      int maxSteps = resolveRaymarchSteps();

      try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusBlackHoleBack")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            this.ensureFullscreenVbo();
            ProceduralAssets.INSTANCE.ensureUploaded();
            CinemaTextures.INSTANCE.startBackgroundPreload();

            int savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            this.targets.ensure(fbW, fbH, renderScale);

            // 1. 硬件拷屏原生 1:1 sRGB MC 背包快照（绝不送进 AgX 或降采样缓冲！）
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            RenderSystem.colorMask(true, true, true, true);
            GL11.glColorMask(true, true, true, true);

            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.screenCopy.framebuffer());
            GL30.glBlitFramebuffer(0, 0, fbW, fbH, 0, 0, fbW, fbH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

            int hdrW = this.targets.hdrWidth();
            int hdrH = this.targets.hdrHeight();
            ProceduralAssets assets = ProceduralAssets.INSTANCE;
            int blueTex = assets.ready() ? assets.blueNoiseTexture() : this.targets.screenCopy.texture();
            int diskNoiseTex = assets.ready() ? assets.diskNoiseTexture() : blueTex;
            int nebulaDiskTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.TERMINUS_NEBULA_DISK, diskNoiseTex);
            int milkyTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.MILKY_WAY_PANO, blueTex);
            int noise3dTex = assets.noise3dTexture();

            // 2. 单遍 MRT 零测地线体积光追：同步写出 Attachment 0 (Z1 背层) 与 Attachment 1 (Z3 前层)
            this.targets.hdrDual.bindWriteDual();
            GL30.glClearBufferfv(GL11.GL_COLOR, 0, CLEAR_ZERO);
            GL30.glClearBufferfv(GL11.GL_COLOR, 1, CLEAR_ZERO);
            this.bindBlackHoleUniforms(bhShader, graphics, spec, fbW, fbH, hdrW, hdrH, nebulaDiskTex, blueTex, milkyTex, diskNoiseTex, maxSteps);
            this.drawFullscreenTriangleWithNoise3D(bhShader, noise3dTex);
            this.mrtPopulatedThisFrame = true;

            // 3. 仅对纯黑洞/外环背层线性 HDR 跑三尺度电影级 Bloom（1/2 紧致核晕 + 1/4 中距泛光 + 1/8 宽柔大气 Halation）+ 变形星芒
            this.runBloomAndAnamorphicFlare(postShader, this.targets.hdrDual.colorTexture(), hdrW, hdrH, 1.55F);

            // 4. 全分辨率零频闪合成写回主画面（原生 1:1 MC 背景 + 解析克制引力折射 + AgX 纯黑洞与三尺度光学柔光 + 闭幕暗幕细刃）
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._viewport(0, 0, fbW, fbH);
            RenderSystem.disableBlend();
            float guiScaleFb = Math.max(1.0F, 0.5F * ((float)fbW / (float)spec.guiWidth() + (float)fbH / (float)spec.guiHeight()));
            float bpMixEff = this.resolveEffectiveBlueprintMix(inter.blueprintMix());
            this.drawPostComposite(
               postShader,
               this.targets.hdrDual.colorTexture(),
               this.targets.screenCopy.texture(),
               fbW, fbH, blueTex,
               0.26F, 0.09F, 0.0F, 1.04F,
               masterAlpha, inter.lockExpand(), inter.panelOpacity(),
               TerminusPoemDirector.INSTANCE.hushEnvelope(),
               inter.closing(), bpMixEff, guiScaleFb
            );

            // 5. 硬件 1:1 拷屏刚合成完毕的 Z1 黑洞画面至 screenCopy，供 Z2A/Z2B 万花筒碎镜做零自采样光学折射！
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.screenCopy.framebuffer());
            GL30.glBlitFramebuffer(0, 0, fbW, fbH, 0, 0, fbW, fbH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
            this.shardBackdropCapturedThisFrame = true;
            return true;
         } catch (Throwable throwable) {
            this.degraded = true;
            AnnihilationBladeEX.LOGGER.error("[Terminus UI] BlackHole Z1 MRT pass degraded safely until F3+T reload.", throwable);
            return false;
         } finally {
            guard.restore();
            GlGuard.syncBlendCache();
         }
      }
   }

   /**
    * Pass Z3：零二次光追！直接消费 Z1 MRT 产出的 {@code hdrDual.emitTexture}（360° 环抱外环前半圈 + 断空空间刀痕），
    * 经轻柔光学 Bloom/星芒后以物理预乘 Alpha 叠合于文字板前方（彻底根绝双路拆盘造成的对角线过曝与糊字）。
    */
   public void renderBlackHoleFront(GuiGraphics graphics, LayoutSpec spec) {
      if (!this.canRender() || !this.mrtPopulatedThisFrame) {
         return;
      }
      TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
      float masterAlpha = Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);
      // 纯享观星/拖拽隐板期间，Z1 已单遍绘制完整黑洞，零额外 Z3 开销
      if (masterAlpha <= 0.002F || (inter.panelOpacity() <= 0.01F && inter.ringAlphaScale() <= 0.01F)) {
         return;
      }

      ShaderInstance postShader = TerminusShaders.tooltipHdrPost;
      if (postShader == null || !this.targets.hdrDual.ready()) {
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
         return;
      }

      graphics.flush();
      ImmediatelyFastCompat.flushHudBatchingIfActive();

      try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusBlackHoleFront")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            this.ensureFullscreenVbo();

            int savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            int hdrW = this.targets.hdrWidth();
            int hdrH = this.targets.hdrHeight();
            int blueTex = ProceduralAssets.INSTANCE.ready() ? ProceduralAssets.INSTANCE.blueNoiseTexture() : this.targets.screenCopy.texture();

            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();

            // 1. 直接读取 Z1 已写好的 Attachment 1 前景纹理跑三尺度柔光 Bloom & 变形星芒
            this.runBloomAndAnamorphicFlare(postShader, this.targets.hdrDual.emitTexture(), hdrW, hdrH, 1.75F);

            // 2. 物理预乘 Alpha 叠合（ONE, ONE_MINUS_SRC_ALPHA）：实体遮挡精确覆盖，纯辉光零压暗叠加于文字上方
            this.setupPremultAlphaBlend();
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._viewport(0, 0, fbW, fbH);
            this.drawPostComposite(
               postShader,
               this.targets.hdrDual.emitTexture(),
               blueTex,
               fbW, fbH, blueTex,
               0.19F, 0.07F, 1.0F, 1.02F,
               masterAlpha, inter.lockExpand(), inter.panelOpacity(),
               0.0F, TerminusPoemDirector.ClosingSnapshot.INACTIVE, 0.0F, 1.0F
            );
         } catch (Throwable throwable) {
            this.degraded = true;
            AnnihilationBladeEX.LOGGER.error("[Terminus UI] BlackHole Z3 front pass degraded safely until F3+T reload.", throwable);
         } finally {
            guard.restore();
            GlGuard.syncBlendCache();
         }
      }
   }

   /**
    * Pass Z2A / Z2B：单次动态 VBO 批处理渲染整层万花筒碎镜（frontLayer=false 为外环后夹层，true 为外环前夹层）。
    * 直接采样 Z1 拷屏后的 {@code screenCopy} 执行旋转/镜像/柯西色散折射与 3D 法线星火闪光，严格零活动 FBO 自采样！
    */
   public void renderShardPass(GuiGraphics graphics, LayoutSpec spec, TerminusShardField field, boolean frontLayer) {
      this.shardBatchRenderer.renderShardPass(this, graphics, spec, field, frontLayer);
   }

   /**
    * 绘制高速飞驰碎镜身后的物理流星光尾（Act II 炸碎流星雨 & 退场奇点坍缩光丝 · 帧率无关解析弯曲彗尾）。
    * 同样按 {@code frontLayer} 分 Z2A/Z2B 两夹层提交，令漫天玻璃流星真实穿梭于 360° 外环前后！
    */
   public void renderShardMeteorTrails(
      GuiGraphics graphics,
      TerminusShardField field,
      float masterAlpha,
      boolean bpVisual,
      boolean frontLayer
   ) {
      TerminusShardVfxOverlayRenderer.renderShardMeteorTrails(graphics, field, masterAlpha, bpVisual, frontLayer);
   }

   /** 绘制绕黑洞视界外缘弯曲的发光引力因果共振弧线（悬停 SE 核心碎镜时触发，彻底告别呆板直角折线）。 */
   public void renderCurvedCausalArcs(
      GuiGraphics graphics,
      TerminusShardField field,
      TerminusShardField.Shard sourceSe,
      float masterAlpha,
      boolean bpVisual,
      float timeSec
   ) {
      TerminusShardVfxOverlayRenderer.renderCurvedCausalArcs(graphics, field, sourceSe, masterAlpha, bpVisual, timeSec);
   }

   /**
    * 为当前沿短弧依次排开的同句诗句碎镜绘制极纤细的顺序阅读因果丝光（0 -> 1 -> 2）。
    * 丝光顺阅读方向轻柔流淌，带极克制的星尘微光珠与句首四芒微标，自然引导阅读顺序且绝不压盖文字。
    */
   public void renderPoemSequenceArcs(
      GuiGraphics graphics,
      TerminusShardField field,
      float masterAlpha,
      boolean bpVisual,
      float timeSec
   ) {
      TerminusShardVfxOverlayRenderer.renderPoemSequenceArcs(graphics, field, masterAlpha, bpVisual, timeSec);
   }

   /**
    * Pass Z2B 物理交互微光层：单批次合批渲染
    * 1) 刚体碰撞迸发的收尖菱形玻璃火星；
    * 2) 碰撞/穿越外环/吞噬爆发的极细光波圆环；
    * 3) 玩家拖拽碎镜时的冰青引力牵引丝；
    * 4) 碎镜逼近中央黑洞事件视界时跃动的紫青潮汐拉扯电弧。
    */
   public void renderPhysicsVfx(
      GuiGraphics graphics,
      TerminusShardField field,
      float masterAlpha,
      boolean bpVisual,
      float timeSec
   ) {
      this.renderPhysicsVfx(graphics, field, masterAlpha, bpVisual, timeSec, 0.0F);
   }

   public void renderPhysicsVfx(
      GuiGraphics graphics,
      TerminusShardField field,
      float masterAlpha,
      boolean bpVisual,
      float timeSec,
      float singularityDismissProgress
   ) {
      TerminusShardVfxOverlayRenderer.renderPhysicsVfx(graphics, field, masterAlpha, bpVisual, timeSec, singularityDismissProgress);
   }

   /** Pass Z4：点击 1 SA + 6 SE 芯片时的全屏空间变形/错位/蓝图归零后处理与顶层星芒叠加。 */
   public void renderPostLawAndOverlay(GuiGraphics graphics, LayoutSpec spec) {
      TerminusTooltipShowcaseController.ShowcaseState sc = spec.interaction().showcase();
      if (!this.canRender() || !sc.isLawActive() || !TerminusShaders.tooltipLawPostReady()) {
         return;
      }
      float masterAlpha = Mth.clamp(spec.interaction().visibilityAlpha(), 0.0F, 1.0F);
      if (masterAlpha <= 0.002F) {
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
         return;
      }

      graphics.flush();
      ImmediatelyFastCompat.flushHudBatchingIfActive();
      Matrix4f guiPose = graphics.pose().last().pose();
      float poseTx = guiPose.m30();
      float poseTy = guiPose.m31();
      double scaleX = (double)fbW / (double)spec.guiWidth();
      double scaleY = (double)fbH / (double)spec.guiHeight();
      float guiScale = (float)Math.max(1.0, 0.5 * (scaleX + scaleY));

      try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusLawPost")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            this.ensureFullscreenVbo();
            ProceduralAssets.INSTANCE.ensureUploaded();

            int savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            this.targets.ensure(fbW, fbH, resolveHdrRenderScale());

            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, savedDrawFbo);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.targets.screenCopy.framebuffer());
            GL30.glBlitFramebuffer(0, 0, fbW, fbH, 0, 0, fbW, fbH, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

            int blueTex = ProceduralAssets.INSTANCE.ready() ? ProceduralAssets.INSTANCE.blueNoiseTexture() : this.targets.screenCopy.texture();
            float originX = (float)((sc.originGuiX() + poseTx) * scaleX);
            float originY = (float)(fbH - (sc.originGuiY() + poseTy) * scaleY);
            float panelCx = (float)((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX);
            float panelCy = (float)(fbH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY);
            float panelHw = (float)(spec.mainW() * 0.5F * scaleX);
            float panelHh = (float)(spec.mainH() * 0.5F * scaleY);

            ShaderInstance lawPost = TerminusShaders.tooltipLawPost;
            if (lawPost != null) {
               this.setupAlphaBlend();
               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
               GlStateManager._viewport(0, 0, fbW, fbH);
               lawPost.setSampler("Sampler0", this.targets.screenCopy.texture());
               lawPost.setSampler("Sampler1", blueTex);
               lawPost.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
               lawPost.safeGetUniform("LawMeta").set((float)sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
               lawPost.safeGetUniform("LawOrigin").set(originX, originY, sc.dirX(), sc.dirY());
               lawPost.safeGetUniform("PanelCenterPx").set(panelCx, panelCy, panelHw, panelHh);
               lawPost.safeGetUniform("PodCenterPx").set(this.lastBhCxFb, this.lastBhCyFb, Math.max(panelHw, panelHh), 1.0F);
               float resonanceYield = TerminusResonanceField.INSTANCE.shouldYieldLegacyLawPost(sc.activeLaw(), TerminusCausalField.INSTANCE)
                  ? 1.0F : 0.0F;
               lawPost.safeGetUniform("ScreenMeta").set(spec.timeSec(), guiScale, masterAlpha, resonanceYield);
               this.drawFullscreenTriangle(lawPost);
            }

            ShaderInstance overlay = TerminusShaders.tooltipOverlay;
            if (overlay != null) {
               RenderSystem.enableBlend();
               RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
               GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, savedDrawFbo);
               GlStateManager._viewport(0, 0, fbW, fbH);
               overlay.setSampler("Sampler0", blueTex);
               overlay.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
               overlay.safeGetUniform("LawMeta").set((float)sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
               overlay.safeGetUniform("LawOrigin").set(originX, originY, sc.dirX(), sc.dirY());
               overlay.safeGetUniform("ScreenMeta").set(spec.timeSec(), guiScale, masterAlpha, spec.interaction().pinFlash());
               this.drawFullscreenTriangle(overlay);
            }
         } catch (Throwable throwable) {
            this.degraded = true;
            AnnihilationBladeEX.LOGGER.error("[Terminus UI] Law post-processing degraded safely until F3+T reload.", throwable);
         } finally {
            guard.restore();
            GlGuard.syncBlendCache();
         }
      }
   }

   private void bindBlackHoleUniforms(
      ShaderInstance shader,
      GuiGraphics graphics,
      LayoutSpec spec,
      int fbW,
      int fbH,
      int hdrW,
      int hdrH,
      int mhdTex,
      int blueTex,
      int milkyTex,
      int diskNoiseTex,
      int maxSteps
   ) {
      Matrix4f guiPose = graphics.pose().last().pose();
      float poseTx = guiPose.m30();
      float poseTy = guiPose.m31();
      double scaleX = (double)hdrW / (double)spec.guiWidth();
      double scaleY = (double)hdrH / (double)spec.guiHeight();
      double fbScaleX = (double)fbW / (double)spec.guiWidth();
      double fbScaleY = (double)fbH / (double)spec.guiHeight();

      TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
      TerminusTooltipShowcaseController.ShowcaseState sc = inter.showcase();

      float panelCx = (float)((spec.mainX() + spec.mainW() * 0.5F + poseTx) * scaleX);
      float panelCy = (float)(hdrH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * scaleY);
      float panelHw = (float)(spec.mainW() * 0.5F * scaleX);
      float panelHh = (float)(spec.mainH() * 0.5F * scaleY);
      float panelDiag = Mth.sqrt(panelHw * panelHw + panelHh * panelHh);

      // 纯享观星/拖拽态下黑洞中心丝滑向屏幕正中靠拢；常态精准锚定于镂空碎镜星群正中央！
      float gazeLerp = 1.0F - Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F);
      float birthScale = Mth.clamp(inter.blackHoleBirthScale(), 0.02F, 1.08F);
      float recoilMul = (1.0F - Mth.clamp(inter.lockRecoilPulse(), 0.0F, 1.0F) * 0.026F) * birthScale;
      float defaultBhCx = panelCx;
      float defaultBhCy = panelCy;
      float gazeBhCx = (float)(hdrW * 0.5 + poseTx * scaleX);
      float gazeBhCy = (float)(hdrH * 0.5 - poseTy * scaleY);
      float bhCx = Mth.lerp(gazeLerp, defaultBhCx, gazeBhCx);
      float bhCy = Mth.lerp(gazeLerp, defaultBhCy, gazeBhCy);
      float fovScale = Math.max(panelDiag * 1.04F, Math.min(hdrW, hdrH) * 0.42F) * recoilMul;

      // 同步记录全分辨率屏幕像素的黑洞中心与缩放，供 Z1 最终合成引力透镜与 Z2 万花筒碎镜精确对齐
      float fbPanelCx = (float)((spec.mainX() + spec.mainW() * 0.5F + poseTx) * fbScaleX);
      float fbPanelCy = (float)(fbH - (spec.mainY() + spec.mainH() * 0.5F + poseTy) * fbScaleY);
      float fbPanelHw = (float)(spec.mainW() * 0.5F * fbScaleX);
      float fbPanelHh = (float)(spec.mainH() * 0.5F * fbScaleY);
      float fbPanelDiag = Mth.sqrt(fbPanelHw * fbPanelHw + fbPanelHh * fbPanelHh);
      float fbGazeCx = (float)(fbW * 0.5 + poseTx * fbScaleX);
      float fbGazeCy = (float)(fbH * 0.5 - poseTy * fbScaleY);
      this.lastBhCxFb = Mth.lerp(gazeLerp, fbPanelCx, fbGazeCx);
      this.lastBhCyFb = Mth.lerp(gazeLerp, fbPanelCy, fbGazeCy);
      this.lastFovScaleFb = Math.max(fbPanelDiag * 1.04F, Math.min(fbW, fbH) * 0.42F) * recoilMul;

      float bpMix = this.resolveEffectiveBlueprintMix(inter.blueprintMix());
      float lawOriginX = (float)((sc.originGuiX() + poseTx) * scaleX);
      float lawOriginY = (float)(hdrH - (sc.originGuiY() + poseTy) * scaleY);

      shader.setSampler("Sampler0", mhdTex);
      shader.setSampler("Sampler1", blueTex);
      shader.setSampler("Sampler2", milkyTex);
      shader.setSampler("Sampler3", diskNoiseTex);

      shader.safeGetUniform("OutSize").set((float)hdrW, (float)hdrH);
      shader.safeGetUniform("BhCenterScale").set(bhCx, bhCy, fovScale, Mth.clamp(inter.orbitSpinEnergy(), 0.0F, 1.0F));
      shader.safeGetUniform("PanelRect").set(panelCx, panelCy, panelHw, panelHh);
      shader.safeGetUniform("OrbitCam").set(inter.orbitYawRad(), inter.orbitPitchRad(), inter.camDist(), inter.rollRad());
      // 蓄力环跟随黑洞出生，默认 0.65 秒锁定时碎镜尚未出现。非粘滞展示仍随碎镜入场。
      float ringBirth = inter.stickyEnabled() ? birthScale : inter.shardDeployProgress();
      float ringOpacity = inter.ringAlphaScale() * Mth.clamp(ringBirth * 3.0F, 0.0F, 1.0F);
      shader.safeGetUniform("StateMeta").set(spec.timeSec(), bpMix, inter.panelOpacity(), ringOpacity);
      shader.safeGetUniform("QualityMeta").set((float)maxSteps, inter.visibilityAlpha(), inter.blueprintScanEdge(), Math.max(inter.pinFlash(), (1.0F - Mth.clamp(inter.blackHoleBirthScale(), 0.0F, 1.0F)) * 0.65F));
      shader.safeGetUniform("LawMeta").set((float)sc.activeLaw().shaderCode, sc.progress(), sc.intensity(), sc.seed());
      shader.safeGetUniform("LawOrigin").set(lawOriginX, lawOriginY, sc.dirX(), sc.dirY());
      shader.safeGetUniform("RingPinMeta").set(
         Mth.clamp(inter.pinProgress(), 0.0F, 1.0F),
         (inter.pinned() || inter.pinProgress() >= 1.0F) ? 1.0F : 0.0F,
         Mth.clamp(inter.ringHoverStrength(), 0.0F, 1.0F),
         inter.ringHoverAngleRad()
      );
      shader.safeGetUniform("RingPulseMeta").set(
         Mth.clamp(inter.ringPulseAge(), 0.0F, 1.0F),
         inter.ringPulseOriginAng(),
         Mth.clamp(inter.lockExpand(), 0.0F, 1.0F),
         inter.stickyEnabled() ? 1.0F : 0.0F
      );

      // 持久化空间因果干涉场 Uniform（纯享观星/闭幕时 fieldVis == 0，零性能开销与画面干扰）
      float rGui = TerminusShardField.INSTANCE.clusterRadius() > 8.0F
         ? TerminusShardField.INSTANCE.clusterRadius()
         : (spec.mainW() / 2.18F);
      float rHdrX = (float)(rGui * scaleX);
      float rHdrY = (float)(rGui * scaleY);
      float causalVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
      shader.safeGetUniform("CausalCoordMeta").set(bhCx, bhCy, rHdrX, rHdrY);
      TerminusCausalVfxRenderer.bindCausalFieldUniforms(
         shader,
         TerminusCausalField.INSTANCE,
         causalVis,
         TerminusCausalHistory.INSTANCE.echoFieldMix()
      );
      TerminusResonanceField.INSTANCE.fillVoidZonePxUniform(bhCx, bhCy, rHdrX, rHdrY, causalVis, this.voidZonePxScratch);
      shader.safeGetUniform("VoidZonePx").set(
         this.voidZonePxScratch[0],
         this.voidZonePxScratch[1],
         this.voidZonePxScratch[2],
         this.voidZonePxScratch[3]
      );
      shader.safeGetUniform("HarmonicMeta").set(
         TerminusResonanceField.INSTANCE.harmonicRevealBlend() * causalVis,
         0.0F, 0.0F, 0.0F
      );
   }

   private void runBloomAndAnamorphicFlare(ShaderInstance postShader, int srcTex, int srcW, int srcH, float threshold) {
      RenderSystem.disableBlend();

      // 1. 柔和膝部高光提取 -> 1/2 bloomHalfA（直接读取纯黑洞 HDR，绝不混入 MC 背包亮格）
      this.drawPostStepRaw(postShader, this.targets.bloomHalfA, srcTex, srcW, srcH, 0.0F, 0.0F, 0.0F, threshold);

      // 2. 1/2 紧致核晕（Tight Core Glow：赋予日蚀光子环与前盘切锋滚烫炽白内晕）
      this.drawPostStep(postShader, this.targets.bloomHalfB, this.targets.bloomHalfA, 1.0F, 1.0F, 0.0F, 1.45F);
      this.drawPostStep(postShader, this.targets.bloomHalfA, this.targets.bloomHalfB, 1.0F, 0.0F, 1.0F, 1.45F);

      // 3. 1/4 中距光学柔光（双轮四遍可分离高斯）
      this.drawPostStep(postShader, this.targets.bloomQuarterB, this.targets.bloomHalfA, 1.0F, 1.0F, 0.0F, 2.2F);
      this.drawPostStep(postShader, this.targets.bloomQuarterA, this.targets.bloomQuarterB, 1.0F, 0.0F, 1.0F, 2.2F);
      this.drawPostStep(postShader, this.targets.bloomQuarterB, this.targets.bloomQuarterA, 1.0F, 1.0F, 0.0F, 3.6F);
      this.drawPostStep(postShader, this.targets.bloomQuarterA, this.targets.bloomQuarterB, 1.0F, 0.0F, 1.0F, 3.6F);

      // 4. 1/8 宽柔电影大气 Halation（双轮四遍超宽半径高斯，营造青紫空间空气辉光）
      this.drawPostStep(postShader, this.targets.bloomEighthB, this.targets.bloomQuarterA, 1.0F, 1.0F, 0.0F, 2.8F);
      this.drawPostStep(postShader, this.targets.bloomEighthA, this.targets.bloomEighthB, 1.0F, 0.0F, 1.0F, 2.8F);
      this.drawPostStep(postShader, this.targets.bloomEighthB, this.targets.bloomEighthA, 1.0F, 1.0F, 0.0F, 4.6F);
      this.drawPostStep(postShader, this.targets.bloomEighthA, this.targets.bloomEighthB, 1.0F, 0.0F, 1.0F, 4.6F);

      // 5. 双遍水平变形电影星芒（Anamorphic Lens Flare）
      this.drawPostStep(postShader, this.targets.flareQuarterA, this.targets.bloomHalfA, 2.0F, 1.0F, 0.0F, 2.6F);
      this.drawPostStep(postShader, this.targets.flareQuarterB, this.targets.flareQuarterA, 2.0F, 1.0F, 0.0F, 4.8F);
   }

   private void drawPostStep(ShaderInstance postShader, FxTarget dst, FxTarget src, float mode, float dx, float dy, float strength) {
      this.drawPostStepRaw(postShader, dst, src.texture(), src.width(), src.height(), mode, dx, dy, strength);
   }

   private void drawPostStepRaw(ShaderInstance postShader, FxTarget dst, int srcTex, int srcW, int srcH, float mode, float dx, float dy, float strength) {
      GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, dst.framebuffer());
      GlStateManager._viewport(0, 0, dst.width(), dst.height());
      postShader.setSampler("Sampler0", srcTex);
      postShader.setSampler("Sampler1", srcTex);
      postShader.setSampler("Sampler2", srcTex);
      postShader.setSampler("Sampler3", srcTex);
      postShader.setSampler("Sampler4", srcTex);
      postShader.setSampler("Sampler5", srcTex);
      postShader.setSampler("Sampler6", srcTex);
      postShader.safeGetUniform("OutSize").set((float)dst.width(), (float)dst.height());
      postShader.safeGetUniform("TexelSize").set(1.0F / Math.max(1, srcW), 1.0F / Math.max(1, srcH));
      postShader.safeGetUniform("PostMeta").set(mode, dx, dy, strength);
      postShader.safeGetUniform("CompMeta").set(0.0F, 0.0F, 0.0F, 1.0F);
      postShader.safeGetUniform("FadeLensMeta").set(1.0F, 0.0F, 1.0F, 0.0F);
      postShader.safeGetUniform("BhLensMeta").set(this.lastBhCxFb, this.lastBhCyFb, this.lastFovScaleFb, 1.0F);
      postShader.safeGetUniform("DismissVeilMeta").set(0.0F, 0.0F, 0.0F, -0.25F);
      postShader.safeGetUniform("DismissStyleMeta").set(0.0F, 0.0F, 1.0F, 0.0F);
      this.drawFullscreenTriangle(postShader);
   }

   private void drawPostComposite(
      ShaderInstance postShader,
      int hdrTex,
      int screenCopyTex,
      int outW,
      int outH,
      int blueTex,
      float bloomGain,
      float flareGain,
      float isFg,
      float exposure,
      float masterAlpha,
      float lockExpand,
      float panelOpacity,
      float poemHushEnvelope,
      TerminusPoemDirector.ClosingSnapshot closing,
      float bpMix,
      float guiScale
   ) {
      postShader.setSampler("Sampler0", hdrTex);
      postShader.setSampler("Sampler1", this.targets.bloomQuarterA.texture());
      postShader.setSampler("Sampler2", this.targets.flareQuarterB.texture());
      postShader.setSampler("Sampler3", blueTex);
      postShader.setSampler("Sampler4", screenCopyTex);
      postShader.setSampler("Sampler5", this.targets.bloomHalfA.texture());
      postShader.setSampler("Sampler6", this.targets.bloomEighthA.texture());
      postShader.safeGetUniform("OutSize").set((float)outW, (float)outH);
      postShader.safeGetUniform("TexelSize").set(1.0F / Math.max(1, outW), 1.0F / Math.max(1, outH));
      postShader.safeGetUniform("PostMeta").set(3.0F, 0.0F, 0.0F, 1.0F);
      postShader.safeGetUniform("CompMeta").set(bloomGain, flareGain, isFg, exposure);
      postShader.safeGetUniform("FadeLensMeta").set(masterAlpha, lockExpand, panelOpacity, poemHushEnvelope);
      boolean closingBack = isFg < 0.5F && closing != null && closing.active();
      postShader.safeGetUniform("BhLensMeta").set(
         this.lastBhCxFb, this.lastBhCyFb, this.lastFovScaleFb,
         closingBack ? closing.blackHoleOpacity() : 1.0F
      );
      if (closingBack) {
         postShader.safeGetUniform("DismissVeilMeta").set(
            closing.darkVeilAlpha(),
            closing.pinpointIntensity(),
            closing.bladeExtent(),
            closing.bladeSweepPos()
         );
         postShader.safeGetUniform("DismissStyleMeta").set(
            closing.goldEchoWeight(),
            Mth.clamp(bpMix, 0.0F, 1.0F),
            Math.max(1.0F, guiScale),
            1.0F
         );
      } else {
         postShader.safeGetUniform("DismissVeilMeta").set(0.0F, 0.0F, 0.0F, -0.25F);
         postShader.safeGetUniform("DismissStyleMeta").set(0.0F, 0.0F, Math.max(1.0F, guiScale), 0.0F);
      }
      this.drawFullscreenTriangle(postShader);
   }

   public void release() {
      this.targets.destroyAll();
      VertexBuffer vbo = this.fullscreenVbo;
      this.fullscreenVbo = null;
      if (vbo != null) {
         if (RenderSystem.isOnRenderThread()) {
            vbo.close();
         } else {
            RenderSystem.recordRenderCall(vbo::close);
         }
      }
      this.shardBatchRenderer.release();
   }

   public String statusSummary() {
      return "TerminusBlackHole=" + (this.degraded ? "DEGRADED" : (this.canRender() ? "READY(MRT)" : "OFF"))
         + " " + TerminusStickyTooltipController.INSTANCE.statusSummary()
         + " Law=" + TerminusTooltipShowcaseController.INSTANCE.statusTag()
         + " Causal=(" + TerminusCausalField.INSTANCE.statusTag()
         + (TerminusCausalHistory.INSTANCE.isRewinding() ? ",REWINDING" : "") + ")"
         + " Res=(" + TerminusResonanceField.INSTANCE.statusTag() + ")"
         + " FBO=" + this.targets.summary();
   }

   boolean isShardBackdropCaptured() {
      return this.shardBackdropCapturedThisFrame;
   }

   void markDegraded() {
      this.degraded = true;
   }

   int screenCopyTexture() {
      return this.targets.screenCopy.texture();
   }

   int blueNoiseTextureOrFallback() {
      return ProceduralAssets.INSTANCE.ready()
         ? ProceduralAssets.INSTANCE.blueNoiseTexture()
         : this.targets.screenCopy.texture();
   }

   void ensureFullscreenVboReady() {
      this.ensureFullscreenVbo();
   }

   void setupPremultAlphaBlendInternal() {
      this.setupPremultAlphaBlend();
   }

   void drawFullscreenTriangleInternal(ShaderInstance shader) {
      this.drawFullscreenTriangle(shader);
   }

   private float resolveEffectiveBlueprintMix(float liveMix) {
      if (this.debugPreviewMode == DebugPreviewMode.BLUEPRINT
         || this.debugPreviewMode == DebugPreviewMode.BLUEPRINT_CUT_RIFT
         || this.debugPreviewMode == DebugPreviewMode.BLUEPRINT_RIFT_CUT) {
         return 1.0F;
      }
      if (this.debugPreviewMode == DebugPreviewMode.BLUEPRINT_SCAN) {
         return Mth.clamp(liveMix, 0.0F, 1.0F);
      }
      if (this.debugPreviewMode == DebugPreviewMode.DEFAULT
         || this.debugPreviewMode == DebugPreviewMode.BURST
         || this.debugPreviewMode == DebugPreviewMode.ORBIT
         || this.debugPreviewMode == DebugPreviewMode.CLOSEUP
         || this.debugPreviewMode == DebugPreviewMode.POEM
         || this.debugPreviewMode == DebugPreviewMode.DISMISS) {
         return 0.0F;
      }
      return Mth.clamp(liveMix, 0.0F, 1.0F);
   }

   private static float resolveHdrRenderScale() {
      ModConfig.StellarisQualityPreset preset = EngineConfigSnapshot.current().qualityPreset();
      return switch (preset) {
         case ULTIMATE -> 1.0F;
         case CINEMATIC -> 0.85F;
         default -> 0.65F;
      };
   }

   private static int resolveRaymarchSteps() {
      ModConfig.StellarisQualityPreset preset = EngineConfigSnapshot.current().qualityPreset();
      return switch (preset) {
         case ULTIMATE -> 124;
         case CINEMATIC -> 96;
         default -> 68;
      };
   }

   private void setupAlphaBlend() {
      GL11.glDisable(GL11.GL_SCISSOR_TEST);
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(
         GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
         GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
      );
   }

   private void setupPremultAlphaBlend() {
      GL11.glDisable(GL11.GL_SCISSOR_TEST);
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(
         GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
         GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
      );
   }

   private void ensureFullscreenVbo() {
      if (this.fullscreenVbo != null) {
         return;
      }
      BufferBuilder bb = Tesselator.getInstance().begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION);
      bb.addVertex(-1.0F, -1.0F, 0.0F);
      bb.addVertex(3.0F, -1.0F, 0.0F);
      bb.addVertex(-1.0F, 3.0F, 0.0F);
      this.fullscreenVbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      this.fullscreenVbo.bind();
      this.fullscreenVbo.upload(bb.buildOrThrow());
      VertexBuffer.unbind();
   }

   private void drawFullscreenTriangle(ShaderInstance shader) {
      if (this.fullscreenVbo == null) {
         return;
      }
      this.fullscreenVbo.bind();
      shader.apply();
      try {
         this.fullscreenVbo.draw();
      } finally {
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   /** 附带 64³ 3D 体积噪声（Noise3D -> GL_TEXTURE_3D）的全屏绘制，严格恢复纹理单元。 */
   private void drawFullscreenTriangleWithNoise3D(ShaderInstance shader, int noise3dTex) {
      if (this.fullscreenVbo == null) {
         return;
      }
      this.fullscreenVbo.bind();
      shader.apply();
      try {
         if (noise3dTex > 0) {
            int progId = shader.getId();
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0 + GlGuard.NOISE3D_UNIT);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, noise3dTex);
            int loc = GL20.glGetUniformLocation(progId, "Noise3D");
            if (loc >= 0) {
               GL20.glUniform1i(loc, GlGuard.NOISE3D_UNIT);
            }
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         }
         this.fullscreenVbo.draw();
      } finally {
         shader.clear();
         VertexBuffer.unbind();
      }
   }
}
