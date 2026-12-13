package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.capture.CinemaTextures;
import QWQ.QingYi.annihilationblade.render_engine.capture.ProceduralAssets;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.gl.RenderFence;
import QWQ.QingYi.annihilationblade.render_engine.target.FxTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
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
 *   <li><b>Pass Z2</b>：由 {@link QWQ.QingYi.annihilationblade.annihilation_blade.client.TerminusTooltipRenderer} 绘制极薄透明档案面板与清晰矢量文字；</li>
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
   @Nullable private VertexBuffer fullscreenVbo;
   @Nullable private VertexBuffer shardVbo;
   private boolean degraded;
   private DebugPreviewMode debugPreviewMode = DebugPreviewMode.OFF;

   // 记录本帧 Z1 计算好的屏幕像素黑洞中心与视场缩放，供 Z1 引力折射与 Z2A/Z2B 万花筒碎镜直接复用
   private float lastBhCxFb;
   private float lastBhCyFb;
   private float lastFovScaleFb = 256.0F;
   private boolean mrtPopulatedThisFrame;
   private boolean shardBackdropCapturedThisFrame;

   // 0-GC 3D 碎镜顶面/底面透视顶点缓存（避免每帧在渲染循环内分配任何临时数组）
   private final float[] shardTopX = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] shardTopY = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] shardBotX = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] shardBotY = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] shardProjTmp = new float[2];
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

            // 4. 全分辨率零频闪合成写回主画面（原生 1:1 MC 背景 + 解析克制引力折射 + AgX 纯黑洞与三尺度光学柔光 + T1.6-C 闭幕暗幕细刃）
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
            Annihilationblade.LOGGER.error("[Terminus UI] BlackHole Z1 MRT pass degraded safely until F3+T reload.", throwable);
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
            Annihilationblade.LOGGER.error("[Terminus UI] BlackHole Z3 front pass degraded safely until F3+T reload.", throwable);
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
      if (!this.canRender() || !this.shardBackdropCapturedThisFrame || !TerminusShaders.tooltipShardsReady()) {
         return;
      }
      ShaderInstance shardShader = TerminusShaders.tooltipShards;
      if (shardShader == null) {
         return;
      }
      TerminusStickyTooltipController.FrameInteraction inter = spec.interaction();
      float masterAlpha = Mth.clamp(inter.visibilityAlpha(), 0.0F, 1.0F);
      if (masterAlpha <= 0.002F || inter.shardDeployProgress() <= 0.002F) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 2 || fbH <= 2 || spec.guiWidth() <= 2 || spec.guiHeight() <= 2) {
         return;
      }

      graphics.flush();
      Matrix4f guiPose = graphics.pose().last().pose();
      float poseTx = guiPose.m30();
      float poseTy = guiPose.m31();
      double scaleX = (double)fbW / (double)spec.guiWidth();
      double scaleY = (double)fbH / (double)spec.guiHeight();
      float guiScale = (float)Math.max(1.0, 0.5 * (scaleX + scaleY));

      // 按 MICRO → LORE → CORE(常态) → 正被拖拽碎镜 顺序收集本夹层 3D 厚度侧壁与顶面三角形
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int triCount = 0;
      int total = field.activeCount();
      for (int pass = 0; pass < 4; pass++) {
         boolean draggedOnly = (pass == 3);
         TerminusShardField.ShardKind targetKind = pass == 0
            ? TerminusShardField.ShardKind.MICRO
            : (pass == 1 ? TerminusShardField.ShardKind.LORE : TerminusShardField.ShardKind.CORE);
         for (int i = 0; i < total; i++) {
            TerminusShardField.Shard s = field.shardAt(i);
            if (!s.active || s.effectiveFront != frontLayer
               || s.shardAlpha <= 0.005F || s.curScale <= 0.05F || s.vertexCount < 3) {
               continue;
            }
            if (draggedOnly) {
               if (!s.dragged) {
                  continue;
               }
            } else {
               if (s.dragged || s.kind != targetKind) {
                  continue;
               }
            }

            // 计算 3D 透视投影后的顶面中心与全部顶面/底面顶点
            s.projectLocalPoint3D(0.0F, 0.0F, 0.0F, this.shardProjTmp);
            float cxPx = (float)((s.curX + this.shardProjTmp[0] + poseTx) * scaleX);
            float cyPx = (float)(fbH - (s.curY + this.shardProjTmp[1] + poseTy) * scaleY);
            int ovX = Mth.clamp(Math.round(cxPx), -32760, 32760);
            int ovY = Mth.clamp(Math.round(cyPx), -32760, 32760);
            float wrappedRot = s.curRotRad % Mth.TWO_PI;
            if (wrappedRot < 0.0F) {
               wrappedRot += Mth.TWO_PI;
            }
            int rotEnc = Mth.clamp(Math.round((wrappedRot / Mth.TWO_PI) * 30000.0F), 0, 30000);
            int focusEnc = Mth.clamp(Math.round(Mth.clamp(s.focusWeight, 0.0F, 1.0F) * 30000.0F), 0, 30000);
            float centerPersp = TerminusShardField.PERSPECTIVE_FOCAL_GUI / Math.max(90.0F, TerminusShardField.PERSPECTIVE_FOCAL_GUI - s.liftZ);
            float inradPx = Math.max(1.5F, s.inradiusGui * s.curScale * centerPersp * guiScale);

            float kindCode = s.kind.shaderCode;
            float sideKindCode = -(kindCode + 1.0F);
            float r = Mth.clamp(s.kaleidoSeed, 0.0F, 1.0F);
            boolean bpFocusedSe = TerminusBlueprintInspector.INSTANCE.hasActiveFocus()
               && s.role == TerminusShardField.CoreRole.SE
               && TerminusBlueprintInspector.INSTANCE.isSeLawHighlighted(s.lawType);
            float g = Mth.clamp(bpFocusedSe ? Math.max(s.highlightEnergy, 0.88F) : s.highlightEnergy, 0.0F, 1.0F);
            float b = Mth.clamp(s.tintCode, 0.0F, 1.0F);
            float bpDim = TerminusBlueprintInspector.INSTANCE.shardReadoutAlphaMul(s);
            float a = Mth.clamp(s.shardAlpha * bpDim, 0.0F, 1.0F);

            int vc = Math.min(s.vertexCount, TerminusShardField.MAX_POLY_VERTS);
            boolean extrudeWalls = (s.kind != TerminusShardField.ShardKind.MICRO || s.boxW >= 8.5F)
               && s.thicknessGui > 0.4F && s.curScale > 0.28F;
            float thickZ = -s.thicknessGui;

            for (int v = 0; v < vc; v++) {
               s.projectLocalPoint3D(s.polyX[v], s.polyY[v], 0.0F, this.shardProjTmp);
               this.shardTopX[v] = (float)((s.curX + this.shardProjTmp[0] + poseTx) * scaleX);
               this.shardTopY[v] = (float)(fbH - (s.curY + this.shardProjTmp[1] + poseTy) * scaleY);
               if (extrudeWalls) {
                  s.projectLocalPoint3D(s.polyX[v], s.polyY[v], thickZ, this.shardProjTmp);
                  this.shardBotX[v] = (float)((s.curX + this.shardProjTmp[0] + poseTx) * scaleX);
                  this.shardBotY[v] = (float)(fbH - (s.curY + this.shardProjTmp[1] + poseTy) * scaleY);
               }
            }

            // 1. 先绘制真 3D 玻璃厚度切面侧壁（半透明顶面叠加其上时，外露侧壁晶莹闪耀、背侧壁透出柔和内全反射！）
            if (extrudeWalls) {
               float cosR = Mth.cos(s.curRotRad);
               float sinR = Mth.sin(s.curRotRad);
               float cosY = Mth.cos(s.tiltY);
               float sinY = Mth.sin(s.tiltY);
               float cosX = Mth.cos(s.tiltX);
               float sinX = Mth.sin(s.tiltX);

               for (int v = 0; v < vc; v++) {
                  int vNext = (v + 1) % vc;
                  // GUI 正向 CCW 下的边局部外法线 = (ey, -ex) 归一化
                  float ex = s.polyX[vNext] - s.polyX[v];
                  float ey = s.polyY[vNext] - s.polyY[v];
                  float eLen = Math.max(1.0E-4F, Mth.sqrt(ex * ex + ey * ey));
                  float ox = ey / eLen;
                  float oy = -ex / eLen;

                  // 将侧壁局部外法线按 curRotRad -> tiltY -> tiltX 旋转到观察空间（并转为 GL Y-up）
                  float rnx = ox * cosR - oy * sinR;
                  float rny = ox * sinR + oy * cosR;
                  float nx1 = rnx * cosY;
                  float nz1 = -rnx * sinY;
                  float ny2 = rny * cosX - nz1 * sinX;
                  float nz2 = rny * sinX + nz1 * cosX;
                  float snx = nx1;
                  float snyGl = -ny2;
                  float snz = nz2;
                  float sLen = Math.max(1.0E-4F, Mth.sqrt(snx * snx + snyGl * snyGl + snz * snz));
                  snx /= sLen;
                  snyGl /= sLen;
                  snz /= sLen;

                  // 外露迎光侧壁 (snz > 0) 亮度饱满，背向内壁 (snz <= 0) 保留柔和内反射轮廓
                  float sideFacing = Mth.clamp(snz * 1.45F + 0.36F, 0.14F, 1.0F);
                  float t0x = this.shardTopX[v];
                  float t0y = this.shardTopY[v];
                  float t1x = this.shardTopX[vNext];
                  float t1y = this.shardTopY[vNext];
                  float b0x = this.shardBotX[v];
                  float b0y = this.shardBotY[v];
                  float b1x = this.shardBotX[vNext];
                  float b1y = this.shardBotY[vNext];

                  bb.vertex(t0x, t0y, sideKindCode).color(r, g, b, a).uv(1.0F, sideFacing).overlayCoords(ovX, ovY).uv2(rotEnc, focusEnc).normal(snx, snyGl, snz).endVertex();
                  bb.vertex(b0x, b0y, sideKindCode).color(r, g, b, a).uv(0.0F, sideFacing).overlayCoords(ovX, ovY).uv2(rotEnc, focusEnc).normal(snx, snyGl, snz).endVertex();
                  bb.vertex(b1x, b1y, sideKindCode).color(r, g, b, a).uv(0.0F, sideFacing).overlayCoords(ovX, ovY).uv2(rotEnc, focusEnc).normal(snx, snyGl, snz).endVertex();

                  bb.vertex(t0x, t0y, sideKindCode).color(r, g, b, a).uv(1.0F, sideFacing).overlayCoords(ovX, ovY).uv2(rotEnc, focusEnc).normal(snx, snyGl, snz).endVertex();
                  bb.vertex(b1x, b1y, sideKindCode).color(r, g, b, a).uv(0.0F, sideFacing).overlayCoords(ovX, ovY).uv2(rotEnc, focusEnc).normal(snx, snyGl, snz).endVertex();
                  bb.vertex(t1x, t1y, sideKindCode).color(r, g, b, a).uv(1.0F, sideFacing).overlayCoords(ovX, ovY).uv2(rotEnc, focusEnc).normal(snx, snyGl, snz).endVertex();
                  triCount += 2;
               }
            }

            // 2. 再绘制真 3D 透视顶面（扇心三角剖分，与厚度侧壁严丝合缝零缝隙！）
            for (int v = 0; v < vc; v++) {
               int vNext = (v + 1) % vc;
               float p0x = this.shardTopX[v];
               float p0y = this.shardTopY[v];
               float p1x = this.shardTopX[vNext];
               float p1y = this.shardTopY[vNext];

               bb.vertex(cxPx, cyPx, kindCode).color(r, g, b, a).uv(inradPx, 0.0F).overlayCoords(ovX, ovY).uv2(rotEnc, focusEnc).normal(s.nx, s.ny, s.nz).endVertex();
               bb.vertex(p0x, p0y, kindCode).color(r, g, b, a).uv(0.0F, 1.0F).overlayCoords(ovX, ovY).uv2(rotEnc, focusEnc).normal(s.nx, s.ny, s.nz).endVertex();
               bb.vertex(p1x, p1y, kindCode).color(r, g, b, a).uv(0.0F, 1.0F).overlayCoords(ovX, ovY).uv2(rotEnc, focusEnc).normal(s.nx, s.ny, s.nz).endVertex();
               triCount++;
            }
         }
      }

      BufferBuilder.RenderedBuffer rendered = bb.end();
      if (triCount == 0) {
         rendered.release();
         return;
      }

      try (RenderFence ignoredFence = RenderFence.enterWithProjection(frontLayer ? "TerminusShardsFront" : "TerminusShardsBack")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            if (this.shardVbo == null) {
               this.shardVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            }
            this.shardVbo.bind();
            this.shardVbo.upload(rendered);

            this.setupPremultAlphaBlend();
            int blueTex = ProceduralAssets.INSTANCE.ready() ? ProceduralAssets.INSTANCE.blueNoiseTexture() : this.targets.screenCopy.texture();
            float cursorPxX = (float)((spec.mouseGuiX() + poseTx) * scaleX);
            float cursorPxY = (float)(fbH - (spec.mouseGuiY() + poseTy) * scaleY);
            float bpMix = this.resolveEffectiveBlueprintMix(inter.blueprintMix());

            shardShader.setSampler("Sampler0", this.targets.screenCopy.texture());
            shardShader.setSampler("Sampler1", blueTex);
            shardShader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
            shardShader.safeGetUniform("BhCenterPx").set(this.lastBhCxFb, this.lastBhCyFb, (float)(field.clusterRadius() * scaleX), masterAlpha);
            shardShader.safeGetUniform("CursorPx").set(cursorPxX, cursorPxY, guiScale, inter.pinFlash());
            shardShader.safeGetUniform("ShardState").set(spec.timeSec(), bpMix, inter.blueprintScanEdge(), frontLayer ? 1.0F : 0.0F);
            float shardCausalVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
            TerminusResonanceField.INSTANCE.fillVoidZonePxUniform(
               this.lastBhCxFb,
               this.lastBhCyFb,
               (float)(field.clusterRadius() * scaleX),
               (float)(field.clusterRadius() * scaleY),
               shardCausalVis,
               this.voidZonePxScratch
            );
            shardShader.safeGetUniform("VoidZonePx").set(
               this.voidZonePxScratch[0],
               this.voidZonePxScratch[1],
               this.voidZonePxScratch[2],
               this.voidZonePxScratch[3]
            );

            // T1.6-C 终章诗句碎镜（「执此刃者 → 无需胜利」）精确中心像素与因果黑金蚀刻扫线参数
            TerminusShardField.Shard fv = field.finalVerseShard();
            if (fv != null && fv.active && fv.effectiveFront == frontLayer && fv.shardAlpha > 0.01F) {
               fv.projectLocalPoint3D(0.0F, 0.0F, 0.0F, this.shardProjTmp);
               float fvCx = (float)((fv.curX + this.shardProjTmp[0] + poseTx) * scaleX);
               float fvCy = (float)(fbH - (fv.curY + this.shardProjTmp[1] + poseTy) * scaleY);
               float fvHalfW = Math.max(16.0F, (float)(fv.boxW * 0.5F * fv.curScale * scaleX));
               TerminusPoemDirector pd = TerminusPoemDirector.INSTANCE;
               shardShader.safeGetUniform("PoemEtchGeom").set(fvCx, fvCy, fvHalfW, 1.0F);
               shardShader.safeGetUniform("PoemEtchMeta").set(
                  pd.etchSweepProgress(),
                  pd.isFinalVerseMutated() ? 1.0F : 0.0F,
                  pd.isEtchSweepActive() ? 1.0F : 0.0F,
                  pd.hushEnvelope()
               );
            } else {
               shardShader.safeGetUniform("PoemEtchGeom").set(0.0F, 0.0F, 48.0F, 0.0F);
               shardShader.safeGetUniform("PoemEtchMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
            }

            shardShader.apply();
            try {
               this.shardVbo.draw();
            } finally {
               shardShader.clear();
               VertexBuffer.unbind();
            }
         } catch (Throwable throwable) {
            this.degraded = true;
            Annihilationblade.LOGGER.error("[Terminus UI] Kaleidoscope shard pass degraded safely until F3+T reload.", throwable);
         } finally {
            guard.restore();
            GlGuard.syncBlendCache();
         }
      }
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
      if (masterAlpha <= 0.01F) {
         return;
      }
      int total = field.activeCount();
      boolean anyTrail = false;
      for (int i = 0; i < total; i++) {
         TerminusShardField.Shard s = field.shardAt(i);
         if (s.active && s.effectiveFront == frontLayer && s.trailCount >= 2 && s.meteorIntensity > 0.025F && s.shardAlpha > 0.02F) {
            anyTrail = true;
            break;
         }
      }
      if (!anyTrail) {
         return;
      }

      graphics.flush();
      Matrix4f mat = graphics.pose().last().pose();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
      int triCount = 0;

      for (int i = 0; i < total; i++) {
         TerminusShardField.Shard s = field.shardAt(i);
         if (!s.active || s.effectiveFront != frontLayer || s.trailCount < 2 || s.meteorIntensity <= 0.025F || s.shardAlpha <= 0.02F) {
            continue;
         }
         float inten = s.meteorIntensity * masterAlpha * Math.min(1.0F, s.shardAlpha * 1.25F);
         if (inten <= 0.015F) {
            continue;
         }

         // 按碎镜色板解析彗尾色调（冰青 / 电光紫 / 极克制洋红 / 蓝图纯白）
         float r;
         float g;
         float b;
         if (bpVisual) {
            r = 0.94F; g = 0.97F; b = 1.00F;
         } else if (s.tintCode < 0.34F) {
            float u = s.tintCode / 0.34F;
            r = Mth.lerp(u, 0.20F, 0.48F);
            g = Mth.lerp(u, 0.92F, 0.36F);
            b = 1.00F;
         } else if (s.tintCode < 0.68F) {
            float u = (s.tintCode - 0.34F) / 0.34F;
            r = Mth.lerp(u, 0.48F, 0.94F);
            g = Mth.lerp(u, 0.36F, 0.28F);
            b = Mth.lerp(u, 1.00F, 0.86F);
         } else if (s.tintCode >= 0.76F && s.tintCode <= 0.88F) {
            r = 0.98F; g = 0.84F; b = 0.52F;
         } else {
            r = 0.90F; g = 0.96F; b = 1.00F;
         }

         float headHaloW = s.kind == TerminusShardField.ShardKind.CORE ? 4.4F
                         : (s.kind == TerminusShardField.ShardKind.LORE ? 3.2F : (1.6F + s.kaleidoSeed * 2.2F));
         float headCoreW = headHaloW * 0.34F;
         int n = s.trailCount;

         for (int k = 0; k < n - 1; k++) {
            float x0 = s.trailX[k];
            float y0 = s.trailY[k];
            float x1 = s.trailX[k + 1];
            float y1 = s.trailY[k + 1];
            float dx = x1 - x0;
            float dy = y1 - y0;
            float segLen = Mth.sqrt(dx * dx + dy * dy);
            if (segLen < 0.25F) {
               continue;
            }
            float nx = -dy / segLen;
            float ny = dx / segLen;

            float f0 = 1.0F - (float)k / (n - 1);
            float f1 = 1.0F - (float)(k + 1) / (n - 1);
            float a0 = f0 * f0 * inten;
            float a1 = f1 * f1 * inten;

            // 外层彩光流云彗尾（头部宽 -> 尾尖收细归零）
            emitTaperedQuad(bb, mat, x0, y0, x1, y1, nx, ny, headHaloW * f0, headHaloW * f1, r, g, b, a0 * 0.42F, a1 * 0.42F);
            // 内层炽白流星光丝
            float cr = Mth.lerp(0.68F, r, 1.0F);
            float cg = Mth.lerp(0.68F, g, 1.0F);
            float cb = Mth.lerp(0.68F, b, 1.0F);
            emitTaperedQuad(bb, mat, x0, y0, x1, y1, nx, ny, headCoreW * f0, headCoreW * f1, cr, cg, cb, a0 * 0.92F, a1 * 0.85F);
            triCount += 4;
         }

         // 流星头部收尖四芒菱形星耀 + 沿速度切线拉长的炽白水滴光核（彻底告别死板小加号！）
         if (inten > 0.22F) {
            float hx = s.trailX[0];
            float hy = s.trailY[0];
            float tx = hx - s.trailX[1];
            float ty = hy - s.trailY[1];
            float tLen = Mth.sqrt(tx * tx + ty * ty);
            float dirX = tLen > 0.01F ? (tx / tLen) : 1.0F;
            float dirY = tLen > 0.01F ? (ty / tLen) : 0.0F;
            float perpX = -dirY;
            float perpY = dirX;
            float rayLong = headHaloW * (1.9F + inten * 1.6F);
            float rayShort = rayLong * 0.52F;
            float coreW = Math.max(0.75F, headHaloW * 0.32F);
            float sa = inten * 0.90F;
            // 沿飞行方向前冲后拖的收尖菱形光矛
            emitTaperedQuad(bb, mat, hx, hy, hx + dirX * rayLong * 0.55F, hy + dirY * rayLong * 0.55F, perpX, perpY, coreW, 0.0F, 0.98F, 0.99F, 1.0F, sa, 0.0F);
            emitTaperedQuad(bb, mat, hx, hy, hx - dirX * rayLong, hy - dirY * rayLong, perpX, perpY, coreW, 0.0F, r, g, b, sa * 0.85F, 0.0F);
            // 垂直于飞行方向的极细收尖透镜星芒
            emitTaperedQuad(bb, mat, hx, hy, hx + perpX * rayShort, hy + perpY * rayShort, -dirX, -dirY, coreW * 0.65F, 0.0F, 0.96F, 0.99F, 1.0F, sa * 0.72F, 0.0F);
            emitTaperedQuad(bb, mat, hx, hy, hx - perpX * rayShort, hy - perpY * rayShort, -dirX, -dirY, coreW * 0.65F, 0.0F, 0.96F, 0.99F, 1.0F, sa * 0.72F, 0.0F);
            triCount += 8;
         }
      }

      BufferBuilder.RenderedBuffer rendered = bb.end();
      if (triCount > 0) {
         BufferUploader.drawWithShader(rendered);
      } else {
         rendered.release();
      }
      RenderSystem.defaultBlendFunc();
   }

   private static void emitTaperedQuad(
      BufferBuilder bb, Matrix4f mat,
      float x0, float y0, float x1, float y1,
      float nx, float ny, float w0, float w1,
      float r, float g, float b, float a0, float a1
   ) {
      float ox0 = nx * w0;
      float oy0 = ny * w0;
      float ox1 = nx * w1;
      float oy1 = ny * w1;
      bb.vertex(mat, x0 - ox0, y0 - oy0, 0.0F).color(r, g, b, a0).endVertex();
      bb.vertex(mat, x0 + ox0, y0 + oy0, 0.0F).color(r, g, b, a0).endVertex();
      bb.vertex(mat, x1 + ox1, y1 + oy1, 0.0F).color(r, g, b, a1).endVertex();
      bb.vertex(mat, x0 - ox0, y0 - oy0, 0.0F).color(r, g, b, a0).endVertex();
      bb.vertex(mat, x1 + ox1, y1 + oy1, 0.0F).color(r, g, b, a1).endVertex();
      bb.vertex(mat, x1 - ox1, y1 - oy1, 0.0F).color(r, g, b, a1).endVertex();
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
      if (sourceSe == null || !sourceSe.active || masterAlpha <= 0.02F) {
         return;
      }
      int coreN = field.coreCount();
      boolean anyLink = false;
      for (int i = 0; i < coreN; i++) {
         TerminusShardField.Shard target = field.shardAt(i);
         if (target != sourceSe && target.active && target.role == TerminusShardField.CoreRole.SE && target.linkedHighlight) {
            anyLink = true;
            break;
         }
      }
      if (!anyLink) {
         return;
      }

      graphics.flush();
      Matrix4f mat = graphics.pose().last().pose();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
      float bhCx = field.centerX();
      float bhCy = field.centerY();
      float bhR = field.clusterRadius();
      final int segs = 22;

      float cr = bpVisual ? 0.96F : 0.24F;
      float cg = bpVisual ? 0.98F : 0.92F;
      float cb = bpVisual ? 1.00F : 1.00F;
      float mr = bpVisual ? 0.96F : 0.94F;
      float mg = bpVisual ? 0.98F : 0.28F;
      float mb = bpVisual ? 1.00F : 0.84F;

      int drawnLinks = 0;
      int maxLinks = bpVisual ? 2 : 6;
      for (int i = 0; i < coreN && drawnLinks < maxLinks; i++) {
         TerminusShardField.Shard dst = field.shardAt(i);
         if (dst == sourceSe || !dst.active || dst.role != TerminusShardField.CoreRole.SE || !dst.linkedHighlight) {
            continue;
         }
         drawnLinks++;
         float x0 = sourceSe.curX;
         float y0 = sourceSe.curY;
         float x2 = dst.curX;
         float y2 = dst.curY;
         float midX = (x0 + x2) * 0.5F;
         float midY = (y0 + y2) * 0.5F;
         // 将贝塞尔控制点沿远离黑洞中心的方向优雅推出，让弧线顺着引力场绕过视界
         float outX = midX - bhCx;
         float outY = midY - bhCy;
         float outLen = Mth.sqrt(outX * outX + outY * outY);
         float bendDist = Math.max(bhR * 0.42F, 42.0F);
         float x1;
         float y1;
         if (outLen > 2.0F) {
            x1 = midX + (outX / outLen) * bendDist;
            y1 = midY + (outY / outLen) * bendDist;
         } else {
            x1 = midX;
            y1 = midY + bendDist;
         }

         float prevX = x0;
         float prevY = y0;
         for (int s = 1; s <= segs; s++) {
            float t = (float)s / segs;
            float omt = 1.0F - t;
            float px = omt * omt * x0 + 2.0F * omt * t * x1 + t * t * x2;
            float py = omt * omt * y0 + 2.0F * omt * t * y1 + t * t * y2;
            float dx = px - prevX;
            float dy = py - prevY;
            float len = Math.max(0.001F, Mth.sqrt(dx * dx + dy * dy));
            float nx = -dy / len;
            float ny = dx / len;

            float env = Mth.sin(t * (float)Math.PI);
            float pulse = 0.55F + 0.45F * (float)Math.exp(-Math.pow(((t - (timeSec * 0.85F % 1.0F)) + 1.5F) % 1.0F - 0.5F, 2.0) * 32.0);
            float r = Mth.lerp(t, cr, mr);
            float g = Mth.lerp(t, cg, mg);
            float b = Mth.lerp(t, cb, mb);

            // 宽柔外晕
            float haloW = 2.8F * (0.45F + 0.55F * env);
            float haloA = 0.32F * env * pulse * masterAlpha;
            emitArcQuad(bb, mat, prevX, prevY, px, py, nx * haloW, ny * haloW, r, g, b, haloA);
            // 炽白细光芯
            float coreW = 0.85F * (0.55F + 0.45F * env);
            float coreA = 0.88F * env * pulse * masterAlpha;
            emitArcQuad(bb, mat, prevX, prevY, px, py, nx * coreW, ny * coreW,
               Mth.lerp(0.65F, r, 1.0F), Mth.lerp(0.65F, g, 1.0F), Mth.lerp(0.65F, b, 1.0F), coreA);

            prevX = px;
            prevY = py;
         }
      }

      BufferUploader.drawWithShader(bb.end());
      RenderSystem.defaultBlendFunc();
   }

   /**
    * T1.6-C：为当前沿短弧依次排开的同句诗句碎镜绘制极纤细的顺序阅读因果丝光（0 -> 1 -> 2）。
    * 丝光顺阅读方向轻柔流淌，带极克制的星尘微光珠与句首四芒微标，自然引导阅读顺序且绝不压盖文字。
    */
   public void renderPoemSequenceArcs(
      GuiGraphics graphics,
      TerminusShardField field,
      float masterAlpha,
      boolean bpVisual,
      float timeSec
   ) {
      float presence = field.activePoemPresence();
      int count = field.activePoemLineCount();
      if (presence <= 0.03F || count < 2 || masterAlpha <= 0.02F) {
         return;
      }

      graphics.flush();
      Matrix4f mat = graphics.pose().last().pose();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
      int triCount = 0;

      float cr = bpVisual ? 0.95F : 0.34F;
      float cg = bpVisual ? 0.98F : 0.90F;
      float cb = 1.00F;
      float lr = bpVisual ? 0.95F : 0.78F;
      float lg = bpVisual ? 0.98F : 0.64F;
      float lb = 1.00F;

      final int segs = 14;
      float flowHead = (timeSec * 0.62F) % 1.0F;

      for (int i = 0; i < count - 1; i++) {
         TerminusShardField.Shard a = field.activePoemLineShard(i);
         TerminusShardField.Shard b = field.activePoemLineShard(i + 1);
         if (a == null || b == null || !a.active || !b.active) {
            continue;
         }
         float segAlpha = Math.min(a.poemArcWeight, b.poemArcWeight) * presence * masterAlpha;
         if (segAlpha <= 0.02F) {
            continue;
         }
         // 起止点落在相邻两片碎镜的内侧边缘附近，避免光丝穿透正文区域
         float dirX = b.curX - a.curX;
         float dirY = b.curY - a.curY;
         float dist = Mth.sqrt(dirX * dirX + dirY * dirY);
         if (dist < 14.0F) {
            continue;
         }
         float ux = dirX / dist;
         float uy = dirY / dist;
         float trimA = Math.min(dist * 0.35F, a.boxW * 0.44F);
         float trimB = Math.min(dist * 0.35F, b.boxW * 0.44F);
         float x0 = a.curX + ux * trimA;
         float y0 = a.curY + uy * trimA;
         float x2 = b.curX - ux * trimB;
         float y2 = b.curY - uy * trimB;
         float midX = (x0 + x2) * 0.5F;
         float midY = (y0 + y2) * 0.5F;
         float outY = (midY <= field.centerY()) ? -5.0F : 5.0F;
         float x1 = midX;
         float y1 = midY + outY;

         float prevX = x0;
         float prevY = y0;
         for (int s = 1; s <= segs; s++) {
            float t = (float)s / segs;
            float omt = 1.0F - t;
            float px = omt * omt * x0 + 2.0F * omt * t * x1 + t * t * x2;
            float py = omt * omt * y0 + 2.0F * omt * t * y1 + t * t * y2;
            float dx = px - prevX;
            float dy = py - prevY;
            float len = Math.max(0.01F, Mth.sqrt(dx * dx + dy * dy));
            float nx = -dy / len;
            float ny = dx / len;

            float globalT = ((float)i + t) / (count - 1);
            float bead = (float)Math.exp(-Math.pow(((globalT - flowHead) + 1.5F) % 1.0F - 0.5F, 2.0) * 42.0);
            float env = Mth.sin(t * (float)Math.PI);
            float rr = Mth.lerp(globalT, cr, lr);
            float gg = Mth.lerp(globalT, cg, lg);
            float bbCol = Mth.lerp(globalT, cb, lb);

            float haloA = (0.18F + 0.30F * bead) * env * segAlpha;
            float coreA = (0.48F + 0.46F * bead) * env * segAlpha;
            emitArcQuad(bb, mat, prevX, prevY, px, py, nx * 1.85F, ny * 1.85F, rr, gg, bbCol, haloA);
            emitArcQuad(bb, mat, prevX, prevY, px, py, nx * 0.55F, ny * 0.55F, 0.96F, 0.99F, 1.0F, coreA);
            triCount += 4;
            prevX = px;
            prevY = py;
         }
      }

      // 句首极微弱四芒引星标（一眼识别诗句起点，极克制不喧宾夺主）
      TerminusShardField.Shard first = field.activePoemLineShard(0);
      if (first != null && first.active && first.poemArcWeight > 0.25F) {
         float sx = first.curX - first.boxW * 0.54F - 5.5F;
         float sy = first.curY;
         float sa = first.poemArcWeight * presence * masterAlpha * 0.80F;
         float rLong = 4.2F;
         float rShort = 2.6F;
         emitTaperedQuad(bb, mat, sx, sy, sx + rLong, sy, 0.0F, 1.0F, 0.72F, 0.0F, 0.96F, 0.99F, 1.0F, sa, 0.0F);
         emitTaperedQuad(bb, mat, sx, sy, sx - rLong, sy, 0.0F, 1.0F, 0.72F, 0.0F, cr, cg, cb, sa * 0.85F, 0.0F);
         emitTaperedQuad(bb, mat, sx, sy, sx, sy + rShort, 1.0F, 0.0F, 0.62F, 0.0F, 0.96F, 0.99F, 1.0F, sa * 0.8F, 0.0F);
         emitTaperedQuad(bb, mat, sx, sy, sx, sy - rShort, 1.0F, 0.0F, 0.62F, 0.0F, 0.96F, 0.99F, 1.0F, sa * 0.8F, 0.0F);
         triCount += 8;
      }

      BufferBuilder.RenderedBuffer rendered = bb.end();
      if (triCount > 0) {
         BufferUploader.drawWithShader(rendered);
      } else {
         rendered.release();
      }
      RenderSystem.defaultBlendFunc();
   }

   private static void emitArcQuad(
      BufferBuilder bb, Matrix4f mat,
      float x0, float y0, float x1, float y1,
      float ox, float oy,
      float r, float g, float b, float a
   ) {
      bb.vertex(mat, x0 - ox, y0 - oy, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x0 + ox, y0 + oy, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x1 + ox, y1 + oy, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x0 - ox, y0 - oy, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x1 + ox, y1 + oy, 0.0F).color(r, g, b, a).endVertex();
      bb.vertex(mat, x1 - ox, y1 - oy, 0.0F).color(r, g, b, a).endVertex();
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
      if (masterAlpha <= 0.01F && singularityDismissProgress <= 0.01F) {
         return;
      }
      TerminusShardPhysics phys = field.physics();
      TerminusShardPhysics.SparkParticle[] sparks = phys.sparks();
      TerminusShardPhysics.ImpactRing[] rings = phys.impactRings();
      TerminusShardField.Shard dragging = phys.draggingShard();

      boolean hasSingularityPinpoint = false; // T1.6-C 起闭幕白点与太刀细刃已由全分辨率 GPU ab_tooltip_hdr_post 接管渲染，防叠重影
      boolean anyVfx = (dragging != null) || hasSingularityPinpoint;
      if (!anyVfx) {
         for (int i = 0; i < sparks.length; i++) {
            if (sparks[i].active) { anyVfx = true; break; }
         }
      }
      if (!anyVfx) {
         for (int i = 0; i < rings.length; i++) {
            if (rings[i].active) { anyVfx = true; break; }
         }
      }
      int loreEnd = field.coreCount() + field.loreCount();
      if (!anyVfx) {
         for (int i = 0; i < loreEnd; i++) {
            TerminusShardField.Shard s = field.shardAt(i);
            if (s.active && s.swallowPhase == TerminusShardField.SwallowPhase.TIDAL_PULL && s.tidalIntensity > 0.04F) {
               anyVfx = true;
               break;
            }
         }
      }
      if (!anyVfx) {
         return;
      }

      graphics.flush();
      Matrix4f mat = graphics.pose().last().pose();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      RenderSystem.setShader(GameRenderer::getPositionColorShader);

      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR);
      int triCount = 0;

      // 1. 碰撞/奇点碎晶火星（沿速度方向拉长的收尖菱形光刃）
      for (int i = 0; i < sparks.length; i++) {
         TerminusShardPhysics.SparkParticle p = sparks[i];
         if (!p.active) {
            continue;
         }
         float u = Mth.clamp(p.age / Math.max(0.01F, p.maxAge), 0.0F, 1.0F);
         float life = (1.0F - u) * (1.0F - u);
         float a = life * masterAlpha * 0.95F;
         if (a <= 0.01F) {
            continue;
         }
         float spd = Mth.sqrt(p.vx * p.vx + p.vy * p.vy);
         float dirX = spd > 1.0F ? (p.vx / spd) : 1.0F;
         float dirY = spd > 1.0F ? (p.vy / spd) : 0.0F;
         float perpX = -dirY;
         float perpY = dirX;
         float tailLen = Math.min(26.0F, p.size * 2.2F + spd * 0.036F) * (0.45F + 0.55F * life);
         float headLen = p.size * 1.15F;
         float halfW = Math.max(0.55F, p.size * 0.42F * (0.4F + 0.6F * life));

         float r, g, b;
         if (bpVisual) {
            r = 0.96F; g = 0.98F; b = 1.00F;
         } else if (p.tintCode > 0.85F) {
            r = 0.96F; g = 0.99F; b = 1.00F;
         } else if (p.tintCode < 0.34F) {
            r = 0.24F; g = 0.92F; b = 1.00F;
         } else {
            r = 0.84F; g = 0.34F; b = 0.98F;
         }

         emitTaperedQuad(bb, mat, p.x, p.y, p.x + dirX * headLen, p.y + dirY * headLen, perpX, perpY, halfW, 0.0F, 0.98F, 0.99F, 1.0F, a, 0.0F);
         emitTaperedQuad(bb, mat, p.x, p.y, p.x - dirX * tailLen, p.y - dirY * tailLen, perpX, perpY, halfW, 0.0F, r, g, b, a * 0.88F, 0.0F);
         triCount += 4;
      }

      // 2. 碰撞与奇点扩散光波微环
      final int ringSegs = 28;
      for (int i = 0; i < rings.length; i++) {
         TerminusShardPhysics.ImpactRing ring = rings[i];
         if (!ring.active) {
            continue;
         }
         float u = Mth.clamp(ring.age / Math.max(0.01F, ring.maxAge), 0.0F, 1.0F);
         float ease = 1.0F - (1.0F - u) * (1.0F - u);
         float rad = Mth.lerp(ease, ring.startR, ring.endR);
         float a = (1.0F - u) * (1.0F - u) * ring.intensity * masterAlpha * 0.68F;
         if (a <= 0.01F || rad <= 1.0F) {
            continue;
         }
         float r = bpVisual ? 0.96F : (ring.tintCode >= 0.76F && ring.tintCode <= 0.88F ? 0.98F : (ring.tintCode < 0.34F ? 0.22F : 0.78F));
         float g = bpVisual ? 0.99F : (ring.tintCode >= 0.76F && ring.tintCode <= 0.88F ? 0.84F : (ring.tintCode < 0.34F ? 0.92F : 0.36F));
         float b = bpVisual ? 1.00F : (ring.tintCode >= 0.76F && ring.tintCode <= 0.88F ? 0.52F : 1.00F);
         float halfW = Math.max(0.55F, 1.35F * (1.0F - u * 0.55F));

         float prevX = ring.x + rad;
         float prevY = ring.y;
         for (int s = 1; s <= ringSegs; s++) {
            float ang = ((float)s / ringSegs) * Mth.TWO_PI;
            float nxP = ring.x + Mth.cos(ang) * rad;
            float nyP = ring.y + Mth.sin(ang) * rad;
            float dx = nxP - prevX;
            float dy = nyP - prevY;
            float len = Math.max(0.01F, Mth.sqrt(dx * dx + dy * dy));
            float ox = -dy / len * halfW;
            float oy = dx / len * halfW;
            emitArcQuad(bb, mat, prevX, prevY, nxP, nyP, ox, oy, r, g, b, a);
            prevX = nxP;
            prevY = nyP;
            triCount += 2;
         }
      }

      // 3. 拖拽碎镜时的极细引力牵引光丝（提示当前正通过引力线牵引该水晶块）
      if (dragging != null && dragging.active && dragging.dragged) {
         float ax = dragging.curX + phys.dragGrabOffX() * 0.55F;
         float ay = dragging.curY + phys.dragGrabOffY() * 0.55F;
         float bx = phys.dragCursorX();
         float by = phys.dragCursorY();
         float dx = bx - ax;
         float dy = by - ay;
         float dist = Mth.sqrt(dx * dx + dy * dy);
         if (dist > 2.5F) {
            float nx = -dy / dist;
            float ny = dx / dist;
            float r = bpVisual ? 0.96F : 0.28F;
            float g = bpVisual ? 0.99F : 0.92F;
            float b = 1.00F;
            float alpha = Mth.clamp(dist / 24.0F, 0.25F, 0.85F) * masterAlpha;
            emitTaperedQuad(bb, mat, ax, ay, bx, by, nx, ny, 1.8F, 0.9F, r, g, b, alpha * 0.38F, alpha * 0.20F);
            emitTaperedQuad(bb, mat, ax, ay, bx, by, nx, ny, 0.65F, 0.35F, 0.96F, 0.99F, 1.0F, alpha * 0.90F, alpha * 0.55F);
            triCount += 4;
         }
      }

      // 4. 碎镜逼近黑洞事件视界时的跃动紫青潮汐拉扯电弧（视觉预告“继续推入即将被黑洞吞噬！”）
      float bhCx = field.centerX();
      float bhCy = field.centerY();
      float horR = field.clusterRadius() * TerminusShardPhysics.HORIZON_RADIUS_MUL;
      for (int i = 0; i < loreEnd; i++) {
         TerminusShardField.Shard s = field.shardAt(i);
         if (!s.active || s.swallowPhase != TerminusShardField.SwallowPhase.TIDAL_PULL || s.tidalIntensity <= 0.05F) {
            continue;
         }
         float ti = s.tidalIntensity;
         float dx = s.curX - bhCx;
         float dy = s.curY - bhCy;
         float d = Math.max(8.0F, Mth.sqrt(dx * dx + dy * dy));
         float dirX = dx / d;
         float dirY = dy / d;
         float tangX = -dirY;
         float tangY = dirX;
         float arcR = bpVisual ? 0.96F : (dirX >= 0.0F ? 0.22F : 0.90F);
         float arcG = bpVisual ? 0.99F : (dirX >= 0.0F ? 0.92F : 0.34F);
         float arcB = 1.00F;

         for (int strand = 0; strand < 2; strand++) {
            float sign = strand == 0 ? 1.0F : -1.0F;
            float x0 = s.curX + tangX * (sign * Math.min(s.boxW * 0.25F, 16.0F));
            float y0 = s.curY + tangY * (sign * Math.min(s.boxH * 0.25F, 12.0F));
            float x2 = bhCx + dirX * (horR * 0.86F) + tangX * (sign * horR * 0.22F);
            float y2 = bhCy + dirY * (horR * 0.86F) + tangY * (sign * horR * 0.22F);
            float wave = Mth.sin(timeSec * 22.0F + i * 3.1F + strand * 2.4F) * (12.0F * ti);
            float x1 = (x0 + x2) * 0.5F + tangX * (sign * 14.0F * ti + wave);
            float y1 = (y0 + y2) * 0.5F + tangY * (sign * 14.0F * ti + wave);

            float prevX = x0;
            float prevY = y0;
            final int arcSegs = 10;
            for (int k = 1; k <= arcSegs; k++) {
               float t = (float)k / arcSegs;
               float omt = 1.0F - t;
               float px = omt * omt * x0 + 2.0F * omt * t * x1 + t * t * x2;
               float py = omt * omt * y0 + 2.0F * omt * t * y1 + t * t * y2;
               float sdx = px - prevX;
               float sdy = py - prevY;
               float slen = Math.max(0.01F, Mth.sqrt(sdx * sdx + sdy * sdy));
               float onx = -sdy / slen;
               float ony = sdx / slen;
               float env = Mth.sin(t * (float)Math.PI);
               float a = env * ti * masterAlpha * 0.85F;
               emitArcQuad(bb, mat, prevX, prevY, px, py, onx * (2.2F * env), ony * (2.2F * env), arcR, arcG, arcB, a * 0.42F);
               emitArcQuad(bb, mat, prevX, prevY, px, py, onx * (0.75F * env), ony * (0.75F * env), 0.98F, 0.99F, 1.0F, a);
               prevX = px;
               prevY = py;
               triCount += 4;
            }
         }
      }

      // 5. E 键奇点坍缩末段（0.44 -> 0.99）：黑洞缩成极亮白炽宇宙奇点四芒星核，最后骤然收细熄灭！
      if (hasSingularityPinpoint) {
         // 0.44 -> 0.84 随黑洞缩小逐渐聚亮成针尖奇点，0.84 -> 0.99 骤然收细归零消失
         float rise = TerminusShardField.smoothstep(0.44F, 0.80F, singularityDismissProgress);
         float vanish = 1.0F - TerminusShardField.smoothstep(0.84F, 0.992F, singularityDismissProgress);
         float flashPeak = (float)Math.exp(-Math.pow((singularityDismissProgress - 0.86F) / 0.065F, 2.0));
         float coreInten = Mth.clamp((rise * 0.72F + flashPeak * 0.95F) * vanish, 0.0F, 1.25F);
         if (coreInten > 0.015F) {
            float shrink = 1.0F - TerminusShardField.smoothstep(0.50F, 0.96F, singularityDismissProgress) * 0.78F;
            float rayH = (12.0F + flashPeak * 34.0F) * shrink * vanish;
            float rayV = (7.0F + flashPeak * 18.0F) * shrink * vanish;
            float beamW = Math.max(0.65F, (2.4F + flashPeak * 2.2F) * shrink * vanish);
            float haloR = Math.max(1.2F, (9.0F + flashPeak * 8.0F) * shrink * vanish);
            float cr = bpVisual ? 0.96F : 0.36F;
            float cg = bpVisual ? 0.99F : 0.94F;
            float cb = 1.00F;

            // 炽白中心核光晕（16 瓣径向柔晕收束成原点）
            final int haloSegs = 16;
            for (int k = 0; k < haloSegs; k++) {
               float a0 = ((float)k / haloSegs) * Mth.TWO_PI;
               float a1 = ((float)(k + 1) / haloSegs) * Mth.TWO_PI;
               bb.vertex(mat, bhCx, bhCy, 0.0F).color(1.0F, 1.0F, 1.0F, Mth.clamp(coreInten, 0.0F, 1.0F)).endVertex();
               bb.vertex(mat, bhCx + Mth.cos(a0) * haloR, bhCy + Mth.sin(a0) * haloR, 0.0F).color(cr, cg, cb, 0.0F).endVertex();
               bb.vertex(mat, bhCx + Mth.cos(a1) * haloR, bhCy + Mth.sin(a1) * haloR, 0.0F).color(cr, cg, cb, 0.0F).endVertex();
               triCount++;
            }
            // 水平与垂直收尖四芒星耀（奇点最终熄灭前的那一瞬宇宙微光）
            float aCore = Mth.clamp(coreInten * 0.95F, 0.0F, 1.0F);
            emitTaperedQuad(bb, mat, bhCx, bhCy, bhCx + rayH, bhCy, 0.0F, 1.0F, beamW, 0.0F, 0.98F, 0.99F, 1.0F, aCore, 0.0F);
            emitTaperedQuad(bb, mat, bhCx, bhCy, bhCx - rayH, bhCy, 0.0F, 1.0F, beamW, 0.0F, 0.98F, 0.99F, 1.0F, aCore, 0.0F);
            emitTaperedQuad(bb, mat, bhCx, bhCy, bhCx, bhCy + rayV, 1.0F, 0.0F, beamW * 0.72F, 0.0F, cr, cg, cb, aCore * 0.85F, 0.0F);
            emitTaperedQuad(bb, mat, bhCx, bhCy, bhCx, bhCy - rayV, 1.0F, 0.0F, beamW * 0.72F, 0.0F, cr, cg, cb, aCore * 0.85F, 0.0F);
            triCount += 8;
         }
      }

      BufferBuilder.RenderedBuffer rendered = bb.end();
      if (triCount > 0) {
         BufferUploader.drawWithShader(rendered);
      } else {
         rendered.release();
      }
      RenderSystem.defaultBlendFunc();
   }

   /** Pass Z4：点击 1 SA + 6 SE 芯片时的全屏空间变形/错位/蓝图归零后处理与顶层星芒叠加。 */
   public void renderPostLawAndOverlay(GuiGraphics graphics, LayoutSpec spec) {
      TerminusTooltipShowcaseController.ShowcaseState sc = spec.interaction().showcase();
      if (this.degraded || !sc.isLawActive() || !TerminusShaders.tooltipLawPostReady()) {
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
            Annihilationblade.LOGGER.error("[Terminus UI] Law post-processing degraded safely until F3+T reload.", throwable);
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

      // T1.6-D 持久化空间因果干涉场 Uniform（纯享观星/闭幕时 fieldVis == 0，零性能开销与画面干扰）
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
      if (this.fullscreenVbo != null && RenderSystem.isOnRenderThread()) {
         this.fullscreenVbo.close();
      }
      if (this.shardVbo != null && RenderSystem.isOnRenderThread()) {
         this.shardVbo.close();
      }
      this.fullscreenVbo = null;
      this.shardVbo = null;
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
      BufferBuilder bb = Tesselator.getInstance().getBuilder();
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION);
      bb.vertex(-1.0, -1.0, 0.0).endVertex();
      bb.vertex(3.0, -1.0, 0.0).endVertex();
      bb.vertex(-1.0, 3.0, 0.0).endVertex();
      this.fullscreenVbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      this.fullscreenVbo.bind();
      this.fullscreenVbo.upload(bb.end());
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
