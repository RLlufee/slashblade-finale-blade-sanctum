package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusStickyTooltipController.FrameInteraction;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipShowcaseController.LawType;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.gl.RenderFence;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** 将本模组真实 OBJ 刀身作为事件视界演出的独立三维层绘制。 */
@OnlyIn(Dist.CLIENT)
public final class TerminusTooltipBladeRenderer {
   private static final ResourceLocation MODEL = ResourceLocation.fromNamespaceAndPath("annihilationblade", "model/annihilation_blade.obj");
   private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath("annihilationblade", "model/annihilation_blade.png");
   private static final float MODEL_CENTER_X = -126.0F;
   private static final float MODEL_CENTER_Y = 3.0F;
   private static final float MODEL_LENGTH = 334.0F;

   @Nullable private static Mesh cachedMesh;
   private static boolean loadAttempted;

   private TerminusTooltipBladeRenderer() {
   }

   /**
    * 在环后碎镜与事件视界前半圈之间绘制真实刀体。返回 true 表示调用方应重新拷贝折射背景。
    */
   public static boolean render(
      GuiGraphics graphics,
      FrameInteraction interaction,
      float centerX,
      float centerY,
      float clusterRadius
   ) {
      TerminusTooltipShowcaseController.ShowcaseState law = interaction.showcase();
      if (law.activeLaw() != LawType.DANKONG || interaction.panelOpacity() <= 0.02F) {
         return false;
      }

      float progress = law.progress();
      float reveal = smoothstep(0.025F, 0.15F, progress) * (1.0F - smoothstep(0.47F, 0.64F, progress));
      if (reveal <= 0.004F) {
         return false;
      }

      Mesh mesh = mesh();
      if (mesh == null || mesh.blade().vertexCount() == 0 || mesh.handle().vertexCount() == 0) {
         return false;
      }

      float dirX = law.dirX();
      float dirY = -law.dirY();
      float invDir = 1.0F / Math.max(Mth.sqrt(dirX * dirX + dirY * dirY), 1.0E-4F);
      dirX *= invDir;
      dirY *= invDir;
      float travel = smoothstep(0.05F, 0.39F, progress);
      float offset = clusterRadius * (-1.18F + 1.80F * travel);
      float angle = (float)Math.atan2(dirY, dirX) - (float)Math.PI;
      float modelScale = Mth.clamp(clusterRadius * 1.76F / MODEL_LENGTH, 0.42F, 1.06F);
      float yaw = interaction.orbitYawRad() * 0.36F;
      float pitch = interaction.orbitPitchRad() * 0.42F;
      float bodyAlpha = Mth.clamp((0.72F + 0.28F * law.intensity()) * reveal, 0.0F, 1.0F);
      float glowAlpha = Mth.clamp((0.42F + 0.42F * law.intensity()) * reveal, 0.0F, 1.0F);

      graphics.flush();
      try (RenderFence ignoredFence = RenderFence.enterWithProjection("TerminusTooltipBlade")) {
         GlGuard guard = GlGuard.capture();
         try {
            Minecraft mc = Minecraft.getInstance();
            MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
            PoseStack poseStack = graphics.pose();
            poseStack.pushPose();
            try {
               poseStack.translate(centerX + dirX * offset, centerY + dirY * offset, 0.0F);
               poseStack.mulPose(Axis.ZP.rotation(angle));
               poseStack.mulPose(Axis.YP.rotation(yaw));
               poseStack.mulPose(Axis.XP.rotation(pitch));
               poseStack.scale(modelScale, -modelScale, modelScale);
               poseStack.translate(-MODEL_CENTER_X, -MODEL_CENTER_Y, 0.0F);

               RenderType bodyType = RenderType.entityTranslucent(TEXTURE);
               VertexConsumer bodyConsumer = buffers.getBuffer(bodyType);
               PoseStack.Pose pose = poseStack.last();
               Matrix4f poseMatrix = pose.pose();
               Matrix3f normalMatrix = pose.normal();
               int bodyA = Mth.clamp(Math.round(bodyAlpha * 255.0F), 0, 255);
               writeTriangles(bodyConsumer, mesh.blade(), poseMatrix, normalMatrix, 198, 222, 255, bodyA);
               writeTriangles(bodyConsumer, mesh.handle(), poseMatrix, normalMatrix, 218, 230, 255, bodyA);
               buffers.endBatch(bodyType);

               RenderType glowType = RenderType.entityTranslucent(TEXTURE);
               VertexConsumer glowConsumer = buffers.getBuffer(glowType);
               int glowA = Mth.clamp(Math.round(glowAlpha * 220.0F), 0, 220);
               writeTriangles(glowConsumer, mesh.bladeLuminous(), poseMatrix, normalMatrix, 155, 226, 255, glowA);
               buffers.endBatch(glowType);
            } finally {
               poseStack.popPose();
            }
         } finally {
            guard.restore();
            GlGuard.syncBlendCache();
         }
      }
      graphics.flush();
      return true;
   }

   /** 资源重载时丢弃 CPU 网格缓存，使下一帧从当前资源包重新解析 OBJ。 */
   public static void invalidate() {
      cachedMesh = null;
      loadAttempted = false;
   }

   private static void writeTriangles(
      VertexConsumer consumer,
      MeshPart part,
      Matrix4f poseMatrix,
      Matrix3f normalMatrix,
      int red,
      int green,
      int blue,
      int alpha
   ) {
      float[] vertices = part.vertices();
      for (int offset = 0; offset + 23 < vertices.length; offset += 24) {
         for (int vertex = 0; vertex < 3; vertex++) {
            int base = offset + vertex * 8;
            consumer.vertex(poseMatrix, vertices[base], vertices[base + 1], vertices[base + 2])
               .color(red, green, blue, alpha)
               .uv(vertices[base + 3], 1.0F - vertices[base + 4])
               .overlayCoords(OverlayTexture.NO_OVERLAY)
               .uv2(LightTexture.FULL_BRIGHT)
               .normal(normalMatrix, vertices[base + 5], vertices[base + 6], vertices[base + 7])
               .endVertex();
         }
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
