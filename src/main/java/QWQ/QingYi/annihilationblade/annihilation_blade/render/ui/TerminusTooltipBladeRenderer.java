package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusStickyTooltipController.FrameInteraction;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipShowcaseController.LawType;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.gl.RenderFence;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import com.mojang.math.Axis;
import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * 掌中终焉 6.0 · T1.6-B/E 三维真实 OBJ 刀体 & 蓝图刀身×刀鞘微分离工程解剖渲染层。
 * <p>
 * 在 Pass Z1（黑洞背层与吸积盘）合成之后、Pass Z1.5（空间因果场）与 Z2A（碎镜）之前绘制：
 * <ul>
 *   <li><b>四组真实 OBJ 几何与二面角特征边提取</b>：解析 {@code blade}、{@code handle}、{@code blade_luminous}
 *       与 {@code sheath}（541 面）四组，量化焊接共享边并按二面角阈值剔除共面三角对角脏线，构建静态 CAD 特征边 VBO；</li>
 *   <li><b>硬件隐藏线消隐（Hidden-Line Removal）</b>：先由 {@code ab_tooltip_blade} 绘制实心刀身/刀柄与深墨刀鞘消隐壳写入深度缓冲，
 *       再由 {@code ab_tooltip_blade_wire} 在屏幕空间自适应扩宽抗锯齿绘制正面特征棱线，自动隐藏背面杂线；</li>
 *   <li><b>双模式平滑衔接</b>：
 *       (1) 断空突刺态延续 T1.6-B/D 三段剑道推刺与弯折偏转，蓝图下同步叠出特征线稿与后退刀鞘；
 *       (2) 蓝图结构分解常态在扫描波经过后优雅展开「刀身 × 刀鞘轻微分离」，刀鞘 100% 纯黑白 CAD 线稿，
 *       刀身与星环刀镡保留克制的幽蓝冰青原色线索，悬停断口时自动对齐该断口的真实斩入方向与弯折角。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusTooltipBladeRenderer {
   private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath("annihilationblade", "model/annihilation_blade.obj");
   private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("annihilationblade", "model/annihilation_blade.png");

   /** 圆环刀镡几何中心局部坐标（刀尖位于 X=-294.5, Y=-22.1，柄尾位于 X=+41.7，鞘口 X=-37.02）。 */
   private static final float GUARD_PIVOT_X = 0.0F;
   private static final float GUARD_PIVOT_Y = 3.5F;
   private static final float MODEL_FULL_LENGTH = 336.2F;
   /** 太刀自然弯弧弦线校准角（令刀镡中心与刀尖同时精确落在主斩线上）。 */
   private static final float BLADE_CHORD_ALIGN_RAD = 0.0867F;

   private static final int PART_BLADE = 0;
   private static final int PART_HANDLE = 1;
   private static final int PART_LUMINOUS = 2;
   private static final int PART_SHEATH = 3;

   private static final float CREASE_COS_SOLID = (float)Math.cos(Math.toRadians(30.0));
   private static final float MAJOR_COS_SOLID = (float)Math.cos(Math.toRadians(55.0));
   private static final float CREASE_COS_LUM = (float)Math.cos(Math.toRadians(58.0));
   private static final float MAJOR_COS_LUM = (float)Math.cos(Math.toRadians(78.0));

   /** 蓝图常态下刀体测绘引导参数（由 TerminusBlueprintInspector 平滑求解）。 */
   public record BlueprintBladeGuide(
      boolean alignedToCut,
      float dirXGl,
      float dirYGl,
      float bendAngleRad,
      float focusGlow,
      float visibilityWeight
   ) {
      public static final BlueprintBladeGuide DEFAULT = new BlueprintBladeGuide(false, 0.8988F, 0.4384F, 0.0F, 0.0F, 1.0F);
   }

   /** 本帧蓝图刀身×刀鞘分离在屏幕 GUI 空间的精确投影锚点（供 CAD 爆炸拆解虚线导轨使用，0-GC）。 */
   public static final class DisassemblyAnchor {
      public boolean valid;
      public float separationMix;
      public float bladeCollarGuiX;
      public float bladeCollarGuiY;
      public float sheathMouthGuiX;
      public float sheathMouthGuiY;
      public float bladeMidGuiX;
      public float bladeMidGuiY;
      public float sheathMidGuiX;
      public float sheathMidGuiY;
      public float guardGuiX;
      public float guardGuiY;
      public float tipGuiX;
      public float tipGuiY;

      void clear() {
         this.valid = false;
         this.separationMix = 0.0F;
      }
   }

   private static final Matrix4f MV_BLADE_SCRATCH = new Matrix4f();
   private static final Matrix4f MV_SHEATH_SCRATCH = new Matrix4f();
   private static final Matrix4f GUI_BLADE_MAT_SCRATCH = new Matrix4f();
   private static final Matrix4f GUI_SHEATH_MAT_SCRATCH = new Matrix4f();
   private static final Vector3f VEC_SCRATCH = new Vector3f();
   private static final float[] VOID_ZONE_PX_SCRATCH = new float[4];
   private static final DisassemblyAnchor LAST_DISASSEMBLY_ANCHOR = new DisassemblyAnchor();

   @Nullable private static Mesh cachedMesh;
   @Nullable private static VertexBuffer bodyVbo;
   @Nullable private static VertexBuffer glowVbo;
   @Nullable private static VertexBuffer sheathBodyVbo;
   @Nullable private static VertexBuffer bladeWireVbo;
   @Nullable private static VertexBuffer sheathWireVbo;
   private static boolean loadAttempted;
   private static boolean vboUploaded;

   private TerminusTooltipBladeRenderer() {
   }

   public static DisassemblyAnchor lastDisassemblyAnchor() {
      return LAST_DISASSEMBLY_ANCHOR;
   }

   /** 兼容无蓝图引导的旧调用入口。 */
   public static boolean render(
      GuiGraphics graphics,
      FrameInteraction interaction,
      float centerX,
      float centerY,
      float clusterRadius
   ) {
      return render(graphics, interaction, centerX, centerY, clusterRadius, 0.0F, BlueprintBladeGuide.DEFAULT);
   }

   /**
    * 在 Z1 黑洞背层合成后绘制三维刀体（断空突刺优先；蓝图常态下呈现刀身×刀鞘微分离工程解剖与 CAD 特征线稿）。
    * 返回 {@code true} 表示本帧实际写入了像素，调用方应刷新碎镜折射背景。
    */
   public static boolean render(
      GuiGraphics graphics,
      FrameInteraction interaction,
      float centerX,
      float centerY,
      float clusterRadius,
      float timeSec,
      BlueprintBladeGuide bpGuide
   ) {
      LAST_DISASSEMBLY_ANCHOR.clear();
      if (!TerminusShaders.tooltipBladeReady()) {
         return false;
      }
      ShaderInstance shader = TerminusShaders.tooltipBlade;
      if (shader == null) {
         return false;
      }

      TerminusLiquidGlassPass glassPass = TerminusLiquidGlassPass.INSTANCE;
      float bpMix = glassPass.effectiveBlueprintMix(interaction.blueprintMix());
      float bpScanEdge = Mth.clamp(interaction.blueprintScanEdge(), 0.0F, 1.0F);

      TerminusTooltipShowcaseController.ShowcaseState law = interaction.showcase();
      TerminusTooltipShowcaseController.BladeMotionState motion = law.bladeMotion();
      // 低透明门限防数百条特征边叠加在 masterAlpha=0.005 时产生微弱残影，严格守住零频闪
      float masterGate = smoothstep(0.015F, 0.14F, Mth.clamp(interaction.visibilityAlpha(), 0.0F, 1.0F));
      float visibility = Mth.clamp(interaction.visibilityAlpha(), 0.0F, 1.0F)
         * masterGate
         * smoothstep(0.015F, 0.20F, interaction.panelOpacity());
      if (visibility <= 0.002F) {
         return false;
      }

      float dismissSwallow = interaction.closing().active()
         ? interaction.closing().bladeSwallowPhase()
         : smoothstep(0.0F, 0.20F, Mth.clamp(interaction.singularityDismissProgress(), 0.0F, 1.0F));

      boolean activeSlashMode = motion.active() && motion.intensity() > 0.002F;
      boolean bpShowcaseMode = !activeSlashMode
         && bpMix > 0.008F
         && dismissSwallow < 0.96F
         && interaction.shardDeployProgress() > 0.12F
         && bpGuide.visibilityWeight() > 0.004F;

      if (!activeSlashMode && !bpShowcaseMode) {
         return false;
      }

      Minecraft mc = Minecraft.getInstance();
      int fbW = mc.getWindow().getWidth();
      int fbH = mc.getWindow().getHeight();
      if (fbW <= 2 || fbH <= 2 || graphics.guiWidth() <= 2 || graphics.guiHeight() <= 2) {
         return false;
      }
      if (!ensureGpuBuffers()) {
         return false;
      }

      float camDist = Mth.clamp(interaction.camDist(), 6.2F, 24.0F);
      float zoomScale = Mth.clamp(TerminusStickyTooltipController.DEFAULT_CAM_DIST / camDist, 0.58F, 1.65F);
      float effectiveRadius = clusterRadius * zoomScale;

      float gazeLerp = 1.0F - Mth.clamp(interaction.panelOpacity(), 0.0F, 1.0F);
      float anchorX = Mth.lerp(gazeLerp, centerX, graphics.guiWidth() * 0.5F);
      float anchorY = Mth.lerp(gazeLerp, centerY, graphics.guiHeight() * 0.5F);

      // ── 统一求解刀体与刀鞘的三维姿态、透明度与微分离参数 ──
      float dirXGl;
      float dirYGl;
      float dirGuiX;
      float dirGuiY;
      float rawBend;
      float bendPulse;
      float beatPulse;
      float bodyAlpha;
      float glowAlpha;
      float sheathBodyAlpha;
      float bladeWireAlpha;
      float sheathWireAlpha;
      float focusGlow = Mth.clamp(bpGuide.focusGlow(), 0.0F, 1.0F);
      float modelScale;
      float angle;
      float yaw;
      float pitch;
      float guardWorldX;
      float guardWorldY;
      float sepProgress;
      float sheathShiftLocalX;
      float sheathShiftLocalY;
      float sheathShiftLocalZ;
      float sheathTiltZRad;

      if (activeSlashMode) {
         float progress = Mth.lerp(dismissSwallow, Mth.clamp(motion.progress(), 0.0F, 1.0F), 1.0F);
         float reveal = smoothstep(0.01F, 0.10F, progress) * (1.0F - smoothstep(0.74F, 0.88F, progress));
         if (reveal <= 0.004F) {
            return false;
         }
         dirXGl = motion.dirX();
         dirYGl = motion.dirY();
         float invDir = 1.0F / Math.max(Mth.sqrt(dirXGl * dirXGl + dirYGl * dirYGl), 1.0E-4F);
         dirXGl *= invDir;
         dirYGl *= invDir;
         dirGuiX = dirXGl;
         dirGuiY = -dirYGl;

         float guardOffset = effectiveRadius * evalGuardOffsetRatio(progress);
         rawBend = Mth.clamp(motion.bendAngleRad(), -0.50F, 0.50F);
         float bendRamp = smoothstep(0.10F, 0.56F, progress);
         float appliedBendGui = -rawBend * bendRamp;
         angle = (float)Math.atan2(dirGuiY, dirGuiX) - (float)Math.PI + BLADE_CHORD_ALIGN_RAD + appliedBendGui;
         float lateralBendOffset = effectiveRadius * (rawBend * 0.28F) * Mth.sin(progress * (float)Math.PI);
         float perpGuiX = -dirGuiY;
         float perpGuiY = dirGuiX;
         bendPulse = Mth.clamp(Math.abs(rawBend) / 0.32F, 0.0F, 1.0F)
            * smoothstep(0.12F, 0.28F, progress)
            * (1.0F - smoothstep(0.68F, 0.88F, progress));
         modelScale = Mth.clamp(effectiveRadius * 1.92F / MODEL_FULL_LENGTH, 0.34F, 1.52F);
         float divePhase = smoothstep(0.46F, 0.80F, progress);
         yaw = -0.20F - 0.14F * divePhase + interaction.orbitYawRad() * 0.34F;
         pitch = 0.28F + interaction.orbitPitchRad() * 0.40F;

         guardWorldX = anchorX + dirGuiX * guardOffset + perpGuiX * lateralBendOffset;
         guardWorldY = anchorY + dirGuiY * guardOffset + perpGuiY * lateralBendOffset;

         beatPulse = (float)Math.exp(-Math.abs(progress - 0.48F) * 14.0) * motion.intensity();
         float motionAlpha = motion.intensity() * (1.0F - dismissSwallow) * visibility;
         bodyAlpha = Mth.clamp((0.84F + 0.16F * motion.intensity()) * reveal * motionAlpha, 0.0F, 1.0F);
         glowAlpha = Mth.clamp((0.72F + 0.28F * beatPulse) * reveal * motionAlpha, 0.0F, 1.0F);

         // 断空处于蓝图态时同步显现微后退分离的纯黑白刀鞘 CAD 线稿
         float sheathReveal = bpMix * (1.0F - smoothstep(0.56F, 0.82F, progress));
         sepProgress = Mth.clamp(0.45F + progress * 0.95F, 0.0F, 1.35F);
         sheathShiftLocalX = -28.0F * sepProgress;
         sheathShiftLocalY = -15.0F * sepProgress;
         sheathShiftLocalZ = -9.0F * sepProgress;
         sheathTiltZRad = -0.028F * sepProgress;
         sheathBodyAlpha = Mth.clamp(0.58F * sheathReveal * reveal * motionAlpha, 0.0F, 1.0F);
         float zoneWireBoost = TerminusResonanceField.INSTANCE.hasActiveVoidZone() ? 1.0F : 0.0F;
         bladeWireAlpha = Mth.clamp(0.82F * Math.max(bpMix, zoneWireBoost) * reveal * motionAlpha, 0.0F, 1.0F);
         sheathWireAlpha = Mth.clamp(0.86F * sheathReveal * reveal * motionAlpha, 0.0F, 1.0F);
      } else {
         // T1.6-E 蓝图工程分解常态：刀身 × 刀鞘轻微分离，刀鞘纯黑白 CAD 线稿，刀身保留克制幽蓝冰青原色线索
         float deployFade = smoothstep(0.12F, 0.56F, interaction.shardDeployProgress());
         float bpAlpha = (1.0F - dismissSwallow) * visibility * deployFade * Mth.clamp(bpGuide.visibilityWeight(), 0.0F, 1.0F);
         if (bpAlpha <= 0.004F) {
            return false;
         }

         dirXGl = bpGuide.dirXGl();
         dirYGl = bpGuide.dirYGl();
         float invDir = 1.0F / Math.max(Mth.sqrt(dirXGl * dirXGl + dirYGl * dirYGl), 1.0E-4F);
         dirXGl *= invDir;
         dirYGl *= invDir;
         dirGuiX = dirXGl;
         dirGuiY = -dirYGl;
         rawBend = Mth.clamp(bpGuide.bendAngleRad(), -0.46F, 0.46F);
         bendPulse = 0.0F;
         beatPulse = 0.0F;

         // 轻盈缓震呼吸感，确保分解工程图“活着”而不僵硬
         float breath = Mth.sin(timeSec * 1.15F);
         float perpGuiX = -dirGuiY;
         float perpGuiY = dirGuiX;
         modelScale = Mth.clamp(effectiveRadius * (bpGuide.alignedToCut() ? 1.56F : 1.48F) / MODEL_FULL_LENGTH, 0.30F, 1.28F);

         if (bpGuide.alignedToCut()) {
            // 对齐具体断口：护手落在入射外缘 (-0.88R) 避开外环亮带交点，锋刃顺斩轴贴合弯折方向
            float guardDist = -effectiveRadius * 0.88F;
            float sideOff = effectiveRadius * (rawBend * 0.14F + 0.04F);
            guardWorldX = anchorX + dirGuiX * guardDist + perpGuiX * sideOff;
            guardWorldY = anchorY + dirGuiY * guardDist + perpGuiY * sideOff;
            angle = (float)Math.atan2(dirGuiY, dirGuiX) - (float)Math.PI + BLADE_CHORD_ALIGN_RAD - rawBend * 0.56F;
         } else {
            // 无断口常态：沿黄金下弦斜轴横掠黑洞下缘外侧（严守纯黑视界中心、顶部标题与底部 SE 留白）
            float chordOffset = effectiveRadius * 0.50F;
            float alongShift = -effectiveRadius * 0.72F;
            guardWorldX = anchorX + dirGuiX * alongShift + perpGuiX * chordOffset;
            guardWorldY = anchorY + dirGuiY * alongShift + perpGuiY * chordOffset;
            angle = (float)Math.atan2(dirGuiY, dirGuiX) - (float)Math.PI + BLADE_CHORD_ALIGN_RAD;
         }

         yaw = -0.24F + interaction.orbitYawRad() * 0.42F + breath * 0.032F;
         pitch = 0.24F + interaction.orbitPitchRad() * 0.45F + Mth.cos(timeSec * 0.92F) * 0.025F;

         // 刀身与刀鞘轻微分离量严格跟随局部扫描波推进（扫描波扫过刀身中心时，刀鞘优雅滑开错位！）
         float bladeCenterU = Mth.clamp((guardWorldX + dirGuiX * effectiveRadius * 0.52F) / Math.max(1.0F, (float)graphics.guiWidth()), 0.0F, 1.0F);
         float localWave = TerminusTooltipProjection.evalBlueprintWave(bladeCenterU, bpMix, bpScanEdge);
         float sepEase = smoothstep(0.08F, 0.94F, localWave);
         sepProgress = sepEase * (0.94F + 0.06F * breath + 0.16F * focusGlow);

         // 刀鞘向刀尖方向轴向微抽离 38 单位 + 沿垂向工程爆炸图平行错开 24.5 单位，令双体结构层次一眼清晰
         sheathShiftLocalX = -38.0F * sepProgress;
         sheathShiftLocalY = -24.5F * sepProgress;
         sheathShiftLocalZ = -11.0F * sepProgress;
         sheathTiltZRad = -0.036F * sepProgress;

         // 蓝图工程分解常态：刀身保留克制清透幽蓝冰青原色线索，刀鞘 100% 纯黑白 CAD 主轮廓线加锐清晰
         float prominence = bpGuide.alignedToCut() ? (0.80F + 0.20F * focusGlow) : 0.76F;
         bodyAlpha = Mth.clamp(0.68F * prominence * bpAlpha, 0.0F, 1.0F);
         glowAlpha = Mth.clamp((0.24F + 0.10F * focusGlow) * prominence * bpAlpha, 0.0F, 1.0F);
         sheathBodyAlpha = Mth.clamp(0.46F * prominence * bpAlpha * smoothstep(0.02F, 0.35F, sepEase), 0.0F, 1.0F);
         bladeWireAlpha = Mth.clamp((0.86F + 0.14F * focusGlow) * prominence * bpAlpha, 0.0F, 1.0F);
         sheathWireAlpha = Mth.clamp((0.94F + 0.06F * focusGlow) * prominence * bpAlpha * smoothstep(0.02F, 0.28F, sepEase), 0.0F, 1.0F);
      }

      if (bodyAlpha <= 0.003F && glowAlpha <= 0.003F && bladeWireAlpha <= 0.003F && sheathWireAlpha <= 0.003F) {
         return false;
      }

      float bhCxFb = glassPass.lastBhCxFb();
      float bhCyFb = glassPass.lastBhCyFb();
      float fovScaleFb = glassPass.lastFovScaleFb();
      float horizonRadiusFb = computeHorizonRadiusPx(fovScaleFb, camDist, interaction.orbitSpinEnergy());
      float splitShiftFb = 0.0F;
      if (activeSlashMode && law.activeLaw() == LawType.DANKONG && law.intensity() > 0.005F) {
         float splitEnv = smoothstep(0.14F, 0.34F, law.progress())
            * (1.0F - smoothstep(0.72F, 0.94F, law.progress()))
            * law.intensity();
         splitShiftFb = fovScaleFb * 0.082F * splitEnv;
      }
      float guiScale = Math.max(1.0F, 0.5F * ((float)fbW / (float)graphics.guiWidth() + (float)fbH / (float)graphics.guiHeight()));

      graphics.flush();
      try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusTooltipBlade")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            AbstractTexture bladeTex = mc.getTextureManager().getTexture(TEXTURE);

            PoseStack poseStack = graphics.pose();
            poseStack.pushPose();
            try {
               poseStack.translate(guardWorldX, guardWorldY, 0.0F);
               poseStack.mulPose(Axis.ZP.rotation(angle));
               poseStack.mulPose(Axis.YP.rotation(yaw));
               poseStack.mulPose(Axis.XP.rotation(pitch));
               poseStack.scale(modelScale, -modelScale, modelScale);
               poseStack.translate(-GUARD_PIVOT_X, -GUARD_PIVOT_Y, 0.0F);

               GUI_BLADE_MAT_SCRATCH.set(poseStack.last().pose());
               MV_BLADE_SCRATCH.set(RenderSystem.getModelViewMatrix()).mul(GUI_BLADE_MAT_SCRATCH);

               // 刀鞘工程分离矩阵（严格相对刀身局部坐标系微滑离，零漂移）
               poseStack.pushPose();
               poseStack.translate(sheathShiftLocalX, sheathShiftLocalY, sheathShiftLocalZ);
               if (Math.abs(sheathTiltZRad) > 1.0E-4F) {
                  poseStack.mulPose(Axis.ZP.rotation(sheathTiltZRad));
               }
               GUI_SHEATH_MAT_SCRATCH.set(poseStack.last().pose());
               MV_SHEATH_SCRATCH.set(RenderSystem.getModelViewMatrix()).mul(GUI_SHEATH_MAT_SCRATCH);
               poseStack.popPose();

               // 缓存本帧刀身×刀鞘分离的精确 GUI 投影锚点（供蓝图拆解导轨虚线使用）
               if (sheathWireAlpha > 0.04F && sepProgress > 0.08F) {
                  captureDisassemblyAnchor(GUI_BLADE_MAT_SCRATCH, GUI_SHEATH_MAT_SCRATCH, sepProgress);
               }

               GL11.glDisable(GL11.GL_SCISSOR_TEST);
               RenderSystem.disableCull();
               RenderSystem.enableDepthTest();
               RenderSystem.depthFunc(GL11.GL_LEQUAL);
               RenderSystem.depthMask(true);
               RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
               RenderSystem.enableBlend();
               RenderSystem.blendFuncSeparate(
                  GlStateManager.SourceFactor.ONE,
                  GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                  GlStateManager.SourceFactor.ONE,
                  GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
               );

               // ── Pass 1：实心刀身/刀柄与刀鞘消隐壳写入深度缓冲 + 发光刃纹/星环刀镡 ──
               float fieldVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(interaction);
               float rPxX = clusterRadius * ((float)fbW / (float)graphics.guiWidth());
               float rPxY = clusterRadius * ((float)fbH / (float)graphics.guiHeight());
               TerminusResonanceField.INSTANCE.fillVoidZonePxUniform(bhCxFb, bhCyFb, rPxX, rPxY, fieldVis, VOID_ZONE_PX_SCRATCH);
               bindSolidBladeUniforms(
                  shader, bladeTex.getId(), fbW, fbH,
                  bhCxFb, bhCyFb, fovScaleFb, horizonRadiusFb,
                  dirXGl, dirYGl, splitShiftFb, beatPulse,
                  bpMix, guiScale, bodyAlpha, glowAlpha,
                  bendPulse, rawBend >= 0.0F ? 1.0F : -1.0F, sheathBodyAlpha, focusGlow,
                  bpScanEdge, timeSec, bpShowcaseMode ? 1.0F : 0.0F
               );
               shader.safeGetUniform("VoidZonePx").set(
                  VOID_ZONE_PX_SCRATCH[0], VOID_ZONE_PX_SCRATCH[1], VOID_ZONE_PX_SCRATCH[2], VOID_ZONE_PX_SCRATCH[3]
               );

               if (bodyVbo != null && bodyAlpha > 0.003F) {
                  drawVboWithMatrix(shader, bodyVbo, MV_BLADE_SCRATCH);
               }
               if (sheathBodyVbo != null && sheathBodyAlpha > 0.003F) {
                  drawVboWithMatrix(shader, sheathBodyVbo, MV_SHEATH_SCRATCH);
               }
               if (glowVbo != null && glowAlpha > 0.003F) {
                  RenderSystem.depthMask(false);
                  drawVboWithMatrix(shader, glowVbo, MV_BLADE_SCRATCH);
               }

               // ── Pass 2：蓝图 CAD 特征边线稿（依赖 Pass 1 深度缓冲自动实现硬件隐藏线消隐！） ──
               ShaderInstance wireShader = TerminusShaders.tooltipBladeWire;
               boolean allowWire = bpMix > 0.008F || VOID_ZONE_PX_SCRATCH[3] > 0.008F;
               if (wireShader != null && allowWire && (bladeWireAlpha > 0.004F || sheathWireAlpha > 0.004F)) {
                  RenderSystem.depthMask(false);
                  if (wireShader.PROJECTION_MATRIX != null) {
                     wireShader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
                  }
                  wireShader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
                  wireShader.safeGetUniform("BhHorizonMeta").set(bhCxFb, bhCyFb, fovScaleFb, horizonRadiusFb);
                  wireShader.safeGetUniform("SlashSplitMeta").set(dirXGl, dirYGl, splitShiftFb, beatPulse);
                  wireShader.safeGetUniform("WireStyleMeta").set(bpMix, bpScanEdge, timeSec, guiScale);
                  wireShader.safeGetUniform("WireAlphaMeta").set(bladeWireAlpha, sheathWireAlpha, focusGlow, bpShowcaseMode ? 1.0F : 0.0F);
                  wireShader.safeGetUniform("VoidZonePx").set(
                     VOID_ZONE_PX_SCRATCH[0], VOID_ZONE_PX_SCRATCH[1], VOID_ZONE_PX_SCRATCH[2], VOID_ZONE_PX_SCRATCH[3]
                  );

                  if (bladeWireVbo != null && bladeWireAlpha > 0.004F) {
                     drawVboWithMatrix(wireShader, bladeWireVbo, MV_BLADE_SCRATCH);
                  }
                  if (sheathWireVbo != null && sheathWireAlpha > 0.004F) {
                     drawVboWithMatrix(wireShader, sheathWireVbo, MV_SHEATH_SCRATCH);
                  }
               }
            } finally {
               poseStack.popPose();
            }
         } finally {
            guard.restore();
            GlGuard.syncBlendCache();
         }
      }
      return true;
   }

   private static void bindSolidBladeUniforms(
      ShaderInstance shader,
      int texId,
      int fbW,
      int fbH,
      float bhCxFb,
      float bhCyFb,
      float fovScaleFb,
      float horizonRadiusFb,
      float dirXGl,
      float dirYGl,
      float splitShiftFb,
      float beatPulse,
      float bpMix,
      float guiScale,
      float bodyAlpha,
      float glowAlpha,
      float bendPulse,
      float bendSign,
      float sheathAlpha,
      float focusGlow,
      float bpScanEdge,
      float timeSec,
      float showcaseMode
   ) {
      shader.setSampler("Sampler0", texId);
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
      }
      shader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
      shader.safeGetUniform("BhHorizonMeta").set(bhCxFb, bhCyFb, fovScaleFb, horizonRadiusFb);
      shader.safeGetUniform("SlashSplitMeta").set(dirXGl, dirYGl, splitShiftFb, beatPulse);
      shader.safeGetUniform("BladeStyleMeta").set(bpMix, guiScale, bodyAlpha, glowAlpha);
      shader.safeGetUniform("BendMeta").set(bendPulse, bendSign, sheathAlpha, focusGlow);
      shader.safeGetUniform("BlueprintWaveMeta").set(bpScanEdge, timeSec, showcaseMode, 0.0F);
   }

   private static void drawVboWithMatrix(ShaderInstance shader, VertexBuffer vbo, Matrix4f mvMatrix) {
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(mvMatrix);
      }
      vbo.bind();
      shader.apply();
      try {
         vbo.draw();
      } finally {
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private static void captureDisassemblyAnchor(Matrix4f bladeGuiMat, Matrix4f sheathGuiMat, float sepProgress) {
      DisassemblyAnchor a = LAST_DISASSEMBLY_ANCHOR;
      a.valid = true;
      a.separationMix = Mth.clamp(sepProgress, 0.0F, 1.0F);

      VEC_SCRATCH.set(-37.0F, -3.5F, 0.0F).mulPosition(bladeGuiMat);
      a.bladeCollarGuiX = VEC_SCRATCH.x;
      a.bladeCollarGuiY = VEC_SCRATCH.y;

      VEC_SCRATCH.set(-37.0F, -3.5F, 0.0F).mulPosition(sheathGuiMat);
      a.sheathMouthGuiX = VEC_SCRATCH.x;
      a.sheathMouthGuiY = VEC_SCRATCH.y;

      VEC_SCRATCH.set(-168.0F, -7.5F, 0.0F).mulPosition(bladeGuiMat);
      a.bladeMidGuiX = VEC_SCRATCH.x;
      a.bladeMidGuiY = VEC_SCRATCH.y;

      VEC_SCRATCH.set(-168.0F, -7.5F, 0.0F).mulPosition(sheathGuiMat);
      a.sheathMidGuiX = VEC_SCRATCH.x;
      a.sheathMidGuiY = VEC_SCRATCH.y;

      VEC_SCRATCH.set(GUARD_PIVOT_X, GUARD_PIVOT_Y, 0.0F).mulPosition(bladeGuiMat);
      a.guardGuiX = VEC_SCRATCH.x;
      a.guardGuiY = VEC_SCRATCH.y;

      VEC_SCRATCH.set(-291.0F, -21.5F, 0.0F).mulPosition(bladeGuiMat);
      a.tipGuiX = VEC_SCRATCH.x;
      a.tipGuiY = VEC_SCRATCH.y;
   }

   /** 三段式断空刀体推进曲线（返回圆环刀镡中心沿斩击方向距黑洞中心的归一化半径倍数）。 */
   public static float evalGuardOffsetRatio(float progress) {
      float p = Mth.clamp(progress, 0.0F, 1.0F);
      if (p <= 0.18F) {
         float u = p / 0.18F;
         float easeOut = 1.0F - (1.0F - u) * (1.0F - u) * (1.0F - u);
         return Mth.lerp(easeOut, -2.46F, -1.42F);
      }
      if (p <= 0.50F) {
         float u = (p - 0.18F) / 0.32F;
         float damped = u * (2.0F - u);
         return Mth.lerp(damped, -1.42F, -1.12F);
      }
      float u = Mth.clamp((p - 0.50F) / 0.32F, 0.0F, 1.0F);
      float pullIn = u * u * (2.2F - 1.2F * u);
      return Mth.lerp(pullIn, -1.12F, -0.20F);
   }

   /** 与 {@code ab_tooltip_blackhole.fsh} 史瓦西零测地线有效势垒严格一致的事件视界阴影物理像素半径。 */
   public static float computeHorizonRadiusPx(float fovScaleFb, float camDist, float spinEnergy) {
      float d = Mth.clamp(camDist, 6.2F, 24.0F);
      float focalLen = 2.18F - Mth.clamp(spinEnergy, 0.0F, 1.0F) * 0.15F;
      float hCrit = 1.0F / Mth.sqrt((4.0F / 27.0F) + 1.0F / (d * d * d));
      float horizonNorm = focalLen * hCrit / Mth.sqrt(Math.max(d * d - hCrit * hCrit, 1.0E-4F));
      return Math.max(8.0F, fovScaleFb * horizonNorm);
   }

   /** 资源重载时丢弃 CPU 网格与静态 VBO 缓存。 */
   public static void invalidate() {
      cachedMesh = null;
      loadAttempted = false;
      vboUploaded = false;
      release();
   }

   /** 释放全部静态 GPU VBO 资源（零显存泄漏）。 */
   public static void release() {
      if (RenderSystem.isOnRenderThread()) {
         closeVbo(bodyVbo);
         closeVbo(glowVbo);
         closeVbo(sheathBodyVbo);
         closeVbo(bladeWireVbo);
         closeVbo(sheathWireVbo);
      }
      bodyVbo = null;
      glowVbo = null;
      sheathBodyVbo = null;
      bladeWireVbo = null;
      sheathWireVbo = null;
      vboUploaded = false;
   }

   private static void closeVbo(@Nullable VertexBuffer vbo) {
      if (vbo != null) {
         vbo.close();
      }
   }

   private static boolean ensureGpuBuffers() {
      Mesh m = mesh();
      if (m == null || m.blade().vertexCount() == 0 || m.handle().vertexCount() == 0) {
         return false;
      }
      if (vboUploaded && bodyVbo != null) {
         return true;
      }
      release();

      BufferBuilder bb = Tesselator.getInstance().getBuilder();

      // 1. 实心刀身 + 刀柄
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      appendPartVertices(bb, m.blade(), PART_BLADE, 206, 228, 255);
      appendPartVertices(bb, m.handle(), PART_HANDLE, 224, 234, 255);
      bodyVbo = uploadStatic(bb.end());

      // 2. 半透明发光刃纹 + 星环刀镡
      if (m.bladeLuminous().vertexCount() > 0) {
         bb.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         appendPartVertices(bb, m.bladeLuminous(), PART_LUMINOUS, 170, 234, 255);
         glowVbo = uploadStatic(bb.end());
      }

      // 3. 刀鞘消隐实体（仅蓝图态写入深度供隐藏线消隐）
      if (m.sheath().vertexCount() > 0) {
         bb.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         appendPartVertices(bb, m.sheath(), PART_SHEATH, 220, 230, 245);
         sheathBodyVbo = uploadStatic(bb.end());
      }

      // 4. 刀身/刀柄/发光星环 CAD 特征边线框 VBO（剔除共面对角线！）
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int bladeEdges = 0;
      bladeEdges += appendFeatureEdges(bb, m.bladeEdges(), PART_BLADE, 1.02F, 245, 252, 255, 255);
      bladeEdges += appendFeatureEdges(bb, m.handleEdges(), PART_HANDLE, 0.96F, 230, 242, 255, 242);
      bladeEdges += appendFeatureEdges(bb, m.luminousEdges(), PART_LUMINOUS, 0.78F, 180, 236, 255, 210);
      BufferBuilder.RenderedBuffer bladeWireBuf = bb.end();
      if (bladeEdges > 0) {
         bladeWireVbo = uploadStatic(bladeWireBuf);
      } else {
         bladeWireBuf.release();
      }

      // 5. 刀鞘纯黑白 CAD 特征边线框 VBO
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int sheathEdges = appendFeatureEdges(bb, m.sheathEdges(), PART_SHEATH, 1.00F, 244, 250, 255, 245);
      BufferBuilder.RenderedBuffer sheathWireBuf = bb.end();
      if (sheathEdges > 0) {
         sheathWireVbo = uploadStatic(sheathWireBuf);
      } else {
         sheathWireBuf.release();
      }

      vboUploaded = true;
      return true;
   }

   private static VertexBuffer uploadStatic(BufferBuilder.RenderedBuffer buf) {
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      vbo.bind();
      vbo.upload(buf);
      VertexBuffer.unbind();
      return vbo;
   }

   private static void appendPartVertices(
      BufferBuilder consumer,
      MeshPart part,
      int partKind,
      int red,
      int green,
      int blue
   ) {
      float[] vertices = part.vertices();
      for (int offset = 0; offset + 7 < vertices.length; offset += 8) {
         consumer.vertex(vertices[offset], vertices[offset + 1], vertices[offset + 2])
            .color(red, green, blue, 255)
            .uv(vertices[offset + 3], 1.0F - vertices[offset + 4])
            .overlayCoords(partKind, 0)
            .uv2(LightTexture.FULL_BRIGHT)
            .normal(vertices[offset + 5], vertices[offset + 6], vertices[offset + 7])
            .endVertex();
      }
   }

   /** 将提取出的锐角特征边扩展为屏幕空间自适应扩宽退化 Quad（每边 2 三角形 / 6 顶点）。 */
   private static int appendFeatureEdges(
      BufferBuilder consumer,
      FeatureEdge[] edges,
      int partKind,
      float widthFactor,
      int red,
      int green,
      int blue,
      int alpha
   ) {
      int count = 0;
      for (int i = 0; i < edges.length; i++) {
         FeatureEdge e = edges[i];
         float dx = e.bx() - e.ax();
         float dy = e.by() - e.ay();
         float dz = e.bz() - e.az();
         float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
         if (len < 1.0E-3F) {
            continue;
         }
         float tx = dx / len;
         float ty = dy / len;
         float tz = dz / len;
         int major = e.major() ? 1 : 0;

         // 三角形 1: (A, -1) -> (A, +1) -> (B, +1)
         emitWireVert(consumer, e.ax(), e.ay(), e.az(), red, green, blue, alpha, widthFactor, -1.0F, partKind, major, tx, ty, tz);
         emitWireVert(consumer, e.ax(), e.ay(), e.az(), red, green, blue, alpha, widthFactor,  1.0F, partKind, major, tx, ty, tz);
         emitWireVert(consumer, e.bx(), e.by(), e.bz(), red, green, blue, alpha, widthFactor,  1.0F, partKind, major, tx, ty, tz);
         // 三角形 2: (A, -1) -> (B, +1) -> (B, -1)
         emitWireVert(consumer, e.ax(), e.ay(), e.az(), red, green, blue, alpha, widthFactor, -1.0F, partKind, major, tx, ty, tz);
         emitWireVert(consumer, e.bx(), e.by(), e.bz(), red, green, blue, alpha, widthFactor,  1.0F, partKind, major, tx, ty, tz);
         emitWireVert(consumer, e.bx(), e.by(), e.bz(), red, green, blue, alpha, widthFactor, -1.0F, partKind, major, tx, ty, tz);
         count++;
      }
      return count;
   }

   private static void emitWireVert(
      BufferBuilder consumer,
      float x, float y, float z,
      int r, int g, int b, int a,
      float widthFactor, float sideSign,
      int partKind, int major,
      float tx, float ty, float tz
   ) {
      consumer.vertex(x, y, z)
         .color(r, g, b, a)
         .uv(widthFactor, sideSign)
         .overlayCoords(partKind, major)
         .uv2(LightTexture.FULL_BRIGHT)
         .normal(tx, ty, tz)
         .endVertex();
   }

   @Nullable
   private static Mesh mesh() {
      if (loadAttempted) {
         return cachedMesh;
      }
      loadAttempted = true;
      Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(MODEL);
      if (resource.isEmpty()) {
         Annihilationblade.LOGGER.warn("[Terminus UI] Blade OBJ resource is unavailable: {}", MODEL);
         return null;
      }
      try (BufferedReader reader = resource.get().openAsReader()) {
         cachedMesh = parse(reader);
      } catch (IOException | RuntimeException exception) {
         Annihilationblade.LOGGER.error("[Terminus UI] Failed to parse blade OBJ {}", MODEL, exception);
         cachedMesh = null;
      }
      return cachedMesh;
   }

   /** 解析 OBJ 四组（blade/blade_luminous/handle/sheath）并提取二面角 CAD 特征边（公开供生产字节码测试调用）。 */
   public static Mesh parse(BufferedReader reader) throws IOException {
      List<float[]> positions = new ArrayList<>(3000);
      List<float[]> texCoords = new ArrayList<>(3000);
      List<float[]> normals = new ArrayList<>(700);
      PartBuilder blade = new PartBuilder();
      PartBuilder bladeLuminous = new PartBuilder();
      PartBuilder handle = new PartBuilder();
      PartBuilder sheath = new PartBuilder();
      PartBuilder activePart = null;

      String line;
      while ((line = reader.readLine()) != null) {
         String trimmed = line.trim();
         if (trimmed.isEmpty() || trimmed.charAt(0) == '#') {
            continue;
         }
         String[] fields = trimmed.split("\\s+");
         switch (fields[0]) {
            case "v" -> {
               if (fields.length >= 4) {
                  positions.add(new float[]{parseFloat(fields[1]), parseFloat(fields[2]), parseFloat(fields[3])});
               }
            }
            case "vt" -> {
               if (fields.length >= 3) {
                  texCoords.add(new float[]{parseFloat(fields[1]), parseFloat(fields[2])});
               }
            }
            case "vn" -> {
               if (fields.length >= 4) {
                  normals.add(new float[]{parseFloat(fields[1]), parseFloat(fields[2]), parseFloat(fields[3])});
               }
            }
            case "g" -> activePart = fields.length > 1 ? switch (fields[1]) {
               case "blade" -> blade;
               case "blade_luminous" -> bladeLuminous;
               case "handle" -> handle;
               case "sheath" -> sheath;
               default -> null;
            } : null;
            case "f" -> {
               if (activePart != null && fields.length >= 4) {
                  ObjIndex first = parseIndex(fields[1], positions.size(), texCoords.size(), normals.size());
                  ObjIndex previous = parseIndex(fields[2], positions.size(), texCoords.size(), normals.size());
                  for (int i = 3; i < fields.length; i++) {
                     ObjIndex current = parseIndex(fields[i], positions.size(), texCoords.size(), normals.size());
                     appendVertex(activePart, first, positions, texCoords, normals);
                     appendVertex(activePart, previous, positions, texCoords, normals);
                     appendVertex(activePart, current, positions, texCoords, normals);
                     previous = current;
                  }
               }
            }
            default -> {
            }
         }
      }
      MeshPart bladePart = blade.toPart();
      MeshPart lumPart = bladeLuminous.toPart();
      MeshPart handlePart = handle.toPart();
      MeshPart sheathPart = sheath.toPart();
      return new Mesh(
         bladePart,
         lumPart,
         handlePart,
         sheathPart,
         extractFeatureEdges(bladePart, CREASE_COS_SOLID, MAJOR_COS_SOLID, 0.05F),
         extractFeatureEdges(handlePart, CREASE_COS_SOLID, MAJOR_COS_SOLID, 0.05F),
         extractFeatureEdges(lumPart, CREASE_COS_LUM, MAJOR_COS_LUM, 5.2F),
         extractFeatureEdges(sheathPart, CREASE_COS_SOLID, MAJOR_COS_SOLID, 0.05F)
      );
   }

   /** 按量化焊接顶点、二面角阈值与最小边长从三角网格中提取真实 CAD 轮廓/折棱特征边（彻底剔除共面对角线与亚像素微碎短边）。 */
   static FeatureEdge[] extractFeatureEdges(MeshPart part, float creaseCosThreshold, float majorCosThreshold, float minEdgeLen) {
      float[] verts = part.vertices();
      int triCount = verts.length / 24;
      if (triCount <= 0) {
         return new FeatureEdge[0];
      }
      float minLen2 = Math.max(1.0E-6F, minEdgeLen * minEdgeLen);
      Map<EdgeKey, EdgeAccum> map = new HashMap<>(triCount * 2);
      for (int t = 0; t < triCount; t++) {
         int o0 = t * 24;
         int o1 = o0 + 8;
         int o2 = o0 + 16;
         float x0 = verts[o0], y0 = verts[o0 + 1], z0 = verts[o0 + 2];
         float x1 = verts[o1], y1 = verts[o1 + 1], z1 = verts[o1 + 2];
         float x2 = verts[o2], y2 = verts[o2 + 1], z2 = verts[o2 + 2];

         float ux = x1 - x0, uy = y1 - y0, uz = z1 - z0;
         float vx = x2 - x0, vy = y2 - y0, vz = z2 - z0;
         float nx = uy * vz - uz * vy;
         float ny = uz * vx - ux * vz;
         float nz = ux * vy - uy * vx;
         float nLen = Mth.sqrt(nx * nx + ny * ny + nz * nz);
         if (nLen < 1.0E-6F) {
            continue;
         }
         nx /= nLen;
         ny /= nLen;
         nz /= nLen;

         accumEdge(map, x0, y0, z0, x1, y1, z1, nx, ny, nz);
         accumEdge(map, x1, y1, z1, x2, y2, z2, nx, ny, nz);
         accumEdge(map, x2, y2, z2, x0, y0, z0, nx, ny, nz);
      }

      List<FeatureEdge> result = new ArrayList<>(map.size() / 2);
      for (EdgeAccum acc : map.values()) {
         float dx = acc.bx - acc.ax;
         float dy = acc.by - acc.ay;
         float dz = acc.bz - acc.az;
         if (dx * dx + dy * dy + dz * dz < minLen2) {
            continue;
         }
         if (acc.faceCount == 1) {
            result.add(new FeatureEdge(acc.ax, acc.ay, acc.az, acc.bx, acc.by, acc.bz, true));
         } else if (acc.minNormalDot < creaseCosThreshold) {
            boolean major = acc.minNormalDot < majorCosThreshold;
            result.add(new FeatureEdge(acc.ax, acc.ay, acc.az, acc.bx, acc.by, acc.bz, major));
         }
      }
      return result.toArray(new FeatureEdge[0]);
   }

   private static void accumEdge(
      Map<EdgeKey, EdgeAccum> map,
      float ax, float ay, float az,
      float bx, float by, float bz,
      float nx, float ny, float nz
   ) {
      long ka = quantizeKey(ax, ay, az);
      long kb = quantizeKey(bx, by, bz);
      if (ka == kb) {
         return;
      }
      EdgeKey key = ka < kb ? new EdgeKey(ka, kb) : new EdgeKey(kb, ka);
      EdgeAccum acc = map.get(key);
      if (acc == null) {
         acc = new EdgeAccum(ax, ay, az, bx, by, bz, nx, ny, nz);
         map.put(key, acc);
      } else {
         float dot = acc.firstNx * nx + acc.firstNy * ny + acc.firstNz * nz;
         if (dot < acc.minNormalDot) {
            acc.minNormalDot = dot;
         }
         acc.faceCount++;
      }
   }

   private static long quantizeKey(float x, float y, float z) {
      long qx = Math.round(x * 100.0F) + 500000L;
      long qy = Math.round(y * 100.0F) + 500000L;
      long qz = Math.round(z * 100.0F) + 500000L;
      return (qx & 0x1FFFFFL) | ((qy & 0x1FFFFFL) << 21) | ((qz & 0x1FFFFFL) << 42);
   }

   private static ObjIndex parseIndex(String token, int positionCount, int uvCount, int normalCount) {
      String[] fields = token.split("/", -1);
      return new ObjIndex(
         resolveIndex(fields[0], positionCount),
         fields.length > 1 && !fields[1].isEmpty() ? resolveIndex(fields[1], uvCount) : -1,
         fields.length > 2 && !fields[2].isEmpty() ? resolveIndex(fields[2], normalCount) : -1
      );
   }

   private static int resolveIndex(String value, int count) {
      int index = Integer.parseInt(value);
      return index > 0 ? index - 1 : count + index;
   }

   private static void appendVertex(
      PartBuilder target,
      ObjIndex index,
      List<float[]> positions,
      List<float[]> texCoords,
      List<float[]> normals
   ) {
      if (index.position() < 0 || index.position() >= positions.size()) {
         return;
      }
      float[] position = positions.get(index.position());
      float[] uv = index.uv() >= 0 && index.uv() < texCoords.size() ? texCoords.get(index.uv()) : PartBuilder.ZERO_UV;
      float[] normal = index.normal() >= 0 && index.normal() < normals.size() ? normals.get(index.normal()) : PartBuilder.DEFAULT_NORMAL;
      target.add(position[0], position[1], position[2], uv[0], uv[1], normal[0], normal[1], normal[2]);
   }

   private static float parseFloat(String value) {
      return Float.parseFloat(value);
   }

   private static float smoothstep(float edge0, float edge1, float value) {
      float t = Mth.clamp((value - edge0) / (edge1 - edge0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   private record ObjIndex(int position, int uv, int normal) {
   }

   private record EdgeKey(long a, long b) {
   }

   private static final class EdgeAccum {
      final float ax, ay, az;
      final float bx, by, bz;
      final float firstNx, firstNy, firstNz;
      float minNormalDot = 1.0F;
      int faceCount = 1;

      EdgeAccum(float ax, float ay, float az, float bx, float by, float bz, float nx, float ny, float nz) {
         this.ax = ax; this.ay = ay; this.az = az;
         this.bx = bx; this.by = by; this.bz = bz;
         this.firstNx = nx; this.firstNy = ny; this.firstNz = nz;
      }
   }

   public record FeatureEdge(float ax, float ay, float az, float bx, float by, float bz, boolean major) {
   }

   public record Mesh(
      MeshPart blade,
      MeshPart bladeLuminous,
      MeshPart handle,
      MeshPart sheath,
      FeatureEdge[] bladeEdges,
      FeatureEdge[] handleEdges,
      FeatureEdge[] luminousEdges,
      FeatureEdge[] sheathEdges
   ) {
   }

   public record MeshPart(float[] vertices) {
      public int vertexCount() {
         return this.vertices.length / 8;
      }
   }

   private static final class PartBuilder {
      private static final float[] ZERO_UV = new float[]{0.0F, 0.0F};
      private static final float[] DEFAULT_NORMAL = new float[]{0.0F, 0.0F, 1.0F};
      private float[] values = new float[1024];
      private int size;

      void add(float x, float y, float z, float u, float v, float nx, float ny, float nz) {
         this.ensureCapacity(8);
         this.values[this.size++] = x;
         this.values[this.size++] = y;
         this.values[this.size++] = z;
         this.values[this.size++] = u;
         this.values[this.size++] = v;
         this.values[this.size++] = nx;
         this.values[this.size++] = ny;
         this.values[this.size++] = nz;
      }

      MeshPart toPart() {
         float[] exact = new float[this.size];
         System.arraycopy(this.values, 0, exact, 0, this.size);
         return new MeshPart(exact);
      }

      private void ensureCapacity(int additional) {
         if (this.size + additional <= this.values.length) {
            return;
         }
         float[] grown = new float[Math.max(this.values.length * 2, this.size + additional)];
         System.arraycopy(this.values, 0, grown, 0, this.size);
         this.values = grown;
      }
   }
}
