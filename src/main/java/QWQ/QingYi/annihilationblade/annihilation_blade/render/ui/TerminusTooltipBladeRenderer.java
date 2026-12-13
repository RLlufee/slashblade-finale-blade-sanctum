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
import java.util.List;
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
import org.lwjgl.opengl.GL11;

/**
 * 掌中终焉 6.0 · T1.6-B 断空破界三维真实 OBJ 刀体渲染层。
 * <p>
 * 在 Pass Z1（黑洞背层与吸积盘）合成之后、Pass Z2A（万花筒碎镜）之前绘制：
 * <ul>
 *   <li>保持 1:1 真实三维刚体比例（零非等比压扁变形），以圆环刀镡为局部枢轴并校准太刀反曲弦角，使刀尖与刀镡严格共线于主斩线；</li>
 *   <li>三段式剑道时序与断空物理节拍精确咬合：{@code 0.00→0.18} 破界拔刀突刺（对齐 {@code 0.14} 视界劈裂）→
 *       {@code 0.18→0.48} 断界阻尼慢推悬停（对齐 {@code 0.48} 冲击拍点）→ {@code 0.48→0.80} 奇点潮汐滑入吞没（对齐 {@code 0.76} 合缝闪光）；</li>
 *   <li>由 {@code ab_tooltip_blade} 基于史瓦西精确解析视界半径与断空错位半平面执行事件视界引力红移吞没及断面电离亮弧。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusTooltipBladeRenderer {
   private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath("annihilationblade", "model/annihilation_blade.obj");
   private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("annihilationblade", "model/annihilation_blade.png");

   /** 圆环刀镡几何中心局部坐标（刀尖位于 X=-294.5, Y=-22.1，柄尾位于 X=+41.7）。 */
   private static final float GUARD_PIVOT_X = 0.0F;
   private static final float GUARD_PIVOT_Y = 3.5F;
   private static final float MODEL_FULL_LENGTH = 336.2F;
   /** 太刀自然弯弧弦线校准角（令刀镡中心与刀尖同时精确落在主斩线上）。 */
   private static final float BLADE_CHORD_ALIGN_RAD = 0.0867F;

   private static final int PART_BLADE = 0;
   private static final int PART_HANDLE = 1;
   private static final int PART_LUMINOUS = 2;

   private static final Matrix4f MV_SCRATCH = new Matrix4f();

   @Nullable private static Mesh cachedMesh;
   @Nullable private static VertexBuffer bodyVbo;
   @Nullable private static VertexBuffer glowVbo;
   private static boolean loadAttempted;
   private static boolean vboUploaded;

   private TerminusTooltipBladeRenderer() {
   }

   /**
    * 在 Z1 黑洞背层合成后绘制三维断空刀体。返回 {@code true} 表示本帧实际写入了刀体像素，调用方应刷新碎镜折射背景。
    */
   public static boolean render(
      GuiGraphics graphics,
      FrameInteraction interaction,
      float centerX,
      float centerY,
      float clusterRadius
   ) {
      if (!TerminusShaders.tooltipBladeReady()) {
         return false;
      }
      ShaderInstance shader = TerminusShaders.tooltipBlade;
      if (shader == null) {
         return false;
      }

      TerminusTooltipShowcaseController.ShowcaseState law = interaction.showcase();
      TerminusTooltipShowcaseController.BladeMotionState motion = law.bladeMotion();
      float visibility = Mth.clamp(interaction.visibilityAlpha(), 0.0F, 1.0F)
         * smoothstep(0.015F, 0.20F, interaction.panelOpacity());
      if (!motion.active() || motion.intensity() <= 0.002F || visibility <= 0.002F) {
         return false;
      }

      float dismissSwallow = interaction.closing().active()
         ? interaction.closing().bladeSwallowPhase()
         : smoothstep(0.0F, 0.20F, Mth.clamp(interaction.singularityDismissProgress(), 0.0F, 1.0F));
      float progress = Mth.lerp(dismissSwallow, Mth.clamp(motion.progress(), 0.0F, 1.0F), 1.0F);
      float reveal = smoothstep(0.01F, 0.10F, progress) * (1.0F - smoothstep(0.74F, 0.88F, progress));
      if (reveal <= 0.004F) {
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

      float dirX = motion.dirX();
      float dirY = -motion.dirY();
      float invDir = 1.0F / Math.max(Mth.sqrt(dirX * dirX + dirY * dirY), 1.0E-4F);
      dirX *= invDir;
      dirY *= invDir;

      // 随滚轮 camDist 同步缩放三维刀体尺度，保证微距/远景下刀体与事件视界断点零滑动
      float camDist = Mth.clamp(interaction.camDist(), 6.2F, 24.0F);
      float zoomScale = Mth.clamp(TerminusStickyTooltipController.DEFAULT_CAM_DIST / camDist, 0.58F, 1.65F);
      float effectiveRadius = clusterRadius * zoomScale;

      float guardOffset = effectiveRadius * evalGuardOffsetRatio(progress);
      // T1.6-D「裂界 → 断空」引力弯折联动：三维太刀穿过涡眼区间时顺应引力偏折角微弧偏转
      float rawBend = Mth.clamp(motion.bendAngleRad(), -0.50F, 0.50F);
      float bendRamp = smoothstep(0.10F, 0.56F, progress);
      float appliedBendGui = -rawBend * bendRamp; // GL Y-up 转 GUI Z 旋转符号反转
      float angle = (float)Math.atan2(dirY, dirX) - (float)Math.PI + BLADE_CHORD_ALIGN_RAD + appliedBendGui;
      float lateralBendOffset = effectiveRadius * (rawBend * 0.28F) * Mth.sin(progress * (float)Math.PI);
      float perpGuiX = -dirY;
      float perpGuiY = dirX;
      float bendPulse = Mth.clamp(Math.abs(rawBend) / 0.32F, 0.0F, 1.0F)
         * smoothstep(0.12F, 0.28F, progress)
         * (1.0F - smoothstep(0.68F, 0.88F, progress));
      float modelScale = Mth.clamp(effectiveRadius * 1.92F / MODEL_FULL_LENGTH, 0.34F, 1.52F);
      // 赋予刀体立体斜刺纵深与微侧身倾角（展现宽阔刀面与立体圆环刀镡，沉入段向奇点深处微俯冲）
      float divePhase = smoothstep(0.46F, 0.80F, progress);
      float yaw = -0.20F - 0.14F * divePhase + interaction.orbitYawRad() * 0.34F;
      float pitch = 0.28F + interaction.orbitPitchRad() * 0.40F;

      // 0.48 冲击拍点刃纹高能共振脉冲
      float beatPulse = (float)Math.exp(-Math.abs(progress - 0.48F) * 14.0) * motion.intensity();
      float motionAlpha = motion.intensity() * (1.0F - dismissSwallow) * visibility;
      float bodyAlpha = Mth.clamp((0.84F + 0.16F * motion.intensity()) * reveal * motionAlpha, 0.0F, 1.0F);
      float glowAlpha = Mth.clamp((0.72F + 0.28F * beatPulse) * reveal * motionAlpha, 0.0F, 1.0F);
      if (bodyAlpha <= 0.003F && glowAlpha <= 0.003F) {
         return false;
      }

      // 与 Z1 ab_tooltip_blackhole.fsh 完全同源的全分辨率黑洞中心、精确事件视界半径与断空错位量
      TerminusLiquidGlassPass glassPass = TerminusLiquidGlassPass.INSTANCE;
      float bhCxFb = glassPass.lastBhCxFb();
      float bhCyFb = glassPass.lastBhCyFb();
      float fovScaleFb = glassPass.lastFovScaleFb();
      float horizonRadiusFb = computeHorizonRadiusPx(fovScaleFb, camDist, interaction.orbitSpinEnergy());
      float splitShiftFb = 0.0F;
      if (law.activeLaw() == LawType.DANKONG && law.intensity() > 0.005F) {
         float splitEnv = smoothstep(0.14F, 0.34F, law.progress())
            * (1.0F - smoothstep(0.72F, 0.94F, law.progress()))
            * law.intensity();
         splitShiftFb = fovScaleFb * 0.082F * splitEnv;
      }
      float guiScale = Math.max(1.0F, 0.5F * ((float)fbW / (float)graphics.guiWidth() + (float)fbH / (float)graphics.guiHeight()));
      float bpMix = glassPass.effectiveBlueprintMix(interaction.blueprintMix());

      // 纯享观星隐板过渡时，刀体锚点同步向屏幕正中平滑靠拢，确保与黑洞视界中心 100% 同心
      float gazeLerp = 1.0F - Mth.clamp(interaction.panelOpacity(), 0.0F, 1.0F);
      float anchorX = Mth.lerp(gazeLerp, centerX, graphics.guiWidth() * 0.5F);
      float anchorY = Mth.lerp(gazeLerp, centerY, graphics.guiHeight() * 0.5F);

      graphics.flush();
      try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusTooltipBlade")) {
         GlGuard guard = GlGuard.capture();
         try {
            GlGuard.syncBlendCache();
            AbstractTexture bladeTex = mc.getTextureManager().getTexture(TEXTURE);

            PoseStack poseStack = graphics.pose();
            poseStack.pushPose();
            try {
               poseStack.translate(
                  anchorX + dirX * guardOffset + perpGuiX * lateralBendOffset,
                  anchorY + dirY * guardOffset + perpGuiY * lateralBendOffset,
                  0.0F
               );
               poseStack.mulPose(Axis.ZP.rotation(angle));
               poseStack.mulPose(Axis.YP.rotation(yaw));
               poseStack.mulPose(Axis.XP.rotation(pitch));
               poseStack.scale(modelScale, -modelScale, modelScale);
               poseStack.translate(-GUARD_PIVOT_X, -GUARD_PIVOT_Y, 0.0F);

               MV_SCRATCH.set(RenderSystem.getModelViewMatrix()).mul(poseStack.last().pose());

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

               shader.setSampler("Sampler0", bladeTex.getId());
               if (shader.MODEL_VIEW_MATRIX != null) {
                  shader.MODEL_VIEW_MATRIX.set(MV_SCRATCH);
               }
               if (shader.PROJECTION_MATRIX != null) {
                  shader.PROJECTION_MATRIX.set(RenderSystem.getProjectionMatrix());
               }
               shader.safeGetUniform("OutSize").set((float)fbW, (float)fbH);
               shader.safeGetUniform("BhHorizonMeta").set(bhCxFb, bhCyFb, fovScaleFb, horizonRadiusFb);
               shader.safeGetUniform("SlashSplitMeta").set(motion.dirX(), motion.dirY(), splitShiftFb, beatPulse);
               shader.safeGetUniform("BladeStyleMeta").set(bpMix, guiScale, bodyAlpha, glowAlpha);
               shader.safeGetUniform("BendMeta").set(bendPulse, rawBend >= 0.0F ? 1.0F : -1.0F, 0.0F, 0.0F);

               // 1. 先写入实心刀身与刀柄（开启深度写入保证三维自遮挡正确）
               if (bodyVbo != null && bodyAlpha > 0.003F) {
                  bodyVbo.bind();
                  shader.apply();
                  try {
                     bodyVbo.draw();
                  } finally {
                     shader.clear();
                     VertexBuffer.unbind();
                  }
               }

               // 2. 再叠加半透明发光刃纹与圆环刀镡光轨（保持深度测试被刀身遮挡背面，关闭深度写入防发光层自裁切）
               if (glowVbo != null && glowAlpha > 0.003F) {
                  RenderSystem.depthMask(false);
                  glowVbo.bind();
                  shader.apply();
                  try {
                     glowVbo.draw();
                  } finally {
                     shader.clear();
                     VertexBuffer.unbind();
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

   /**
    * 三段式断空刀体推进曲线（返回圆环刀镡中心沿斩击方向距黑洞中心的归一化半径倍数）：
    * <ul>
    *   <li>{@code 0.00 → 0.18}：瞬步破界突刺（{@code -2.46R → -1.42R}，初段完整显露锋利刀尖划破光子环并触发 {@code 0.14} 视界劈裂）；</li>
    *   <li>{@code 0.18 → 0.50}：断界阻尼慢推悬停（{@code -1.42R → -1.12R}，修长弧形后段刀身、立体圆环刀镡与刀柄完整悬于视界外，前刃沉入暗部仅留孤光刃线，对齐 {@code 0.48} 冲击拍点）；</li>
    *   <li>{@code 0.50 → 0.82}：奇点潮汐加速吞没（{@code -1.12R → -0.20R}，刀身→圆环刀镡→紫晶刀柄依次滑入黑心奇点，对齐 {@code 0.76} 合缝闪光）。</li>
    * </ul>
    */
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

   /** 资源重载时丢弃 CPU 网格与静态 VBO 缓存，使下一帧从当前资源包重新解析上传 OBJ。 */
   public static void invalidate() {
      cachedMesh = null;
      loadAttempted = false;
      vboUploaded = false;
      release();
   }

   /** 释放静态 GPU VBO 资源。 */
   public static void release() {
      if (RenderSystem.isOnRenderThread()) {
         if (bodyVbo != null) {
            bodyVbo.close();
         }
         if (glowVbo != null) {
            glowVbo.close();
         }
      }
      bodyVbo = null;
      glowVbo = null;
      vboUploaded = false;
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
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      appendPartVertices(bb, m.blade(), PART_BLADE, 206, 228, 255);
      appendPartVertices(bb, m.handle(), PART_HANDLE, 224, 234, 255);
      BufferBuilder.RenderedBuffer bodyBuf = bb.end();
      bodyVbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      bodyVbo.bind();
      bodyVbo.upload(bodyBuf);
      VertexBuffer.unbind();

      if (m.bladeLuminous().vertexCount() > 0) {
         bb.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         appendPartVertices(bb, m.bladeLuminous(), PART_LUMINOUS, 170, 234, 255);
         BufferBuilder.RenderedBuffer glowBuf = bb.end();
         glowVbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
         glowVbo.bind();
         glowVbo.upload(glowBuf);
         VertexBuffer.unbind();
      }

      vboUploaded = true;
      return true;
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

   private static Mesh parse(BufferedReader reader) throws IOException {
      List<float[]> positions = new ArrayList<>(3000);
      List<float[]> texCoords = new ArrayList<>(3000);
      List<float[]> normals = new ArrayList<>(700);
      PartBuilder blade = new PartBuilder();
      PartBuilder bladeLuminous = new PartBuilder();
      PartBuilder handle = new PartBuilder();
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
      return new Mesh(blade.toPart(), bladeLuminous.toPart(), handle.toPart());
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

   private record Mesh(MeshPart blade, MeshPart bladeLuminous, MeshPart handle) {
   }

   private record MeshPart(float[] vertices) {
      int vertexCount() {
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
