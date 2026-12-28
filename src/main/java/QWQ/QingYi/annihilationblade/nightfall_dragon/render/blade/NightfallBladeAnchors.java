package QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render_engine.gl.SlashBladeRenderCompat;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.client.renderer.model.obj.Face;
import mods.flammpfeil.slashblade.client.renderer.model.obj.GroupObject;
import mods.flammpfeil.slashblade.client.renderer.model.obj.TextureCoordinate;
import mods.flammpfeil.slashblade.client.renderer.model.obj.Vertex;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 魔龙夜陨刀体动态部件锚点缓存、单 VBO 合批烘焙器与 CPU 伴随补绘器。
 * <p>
 * 解析 {@code model/nightfall_dragon_anchors.json} 中 9 节逆鳞（180 面）与 24 枚锁链（2880 面）的精确面切片，
 * 通过顶点 {@code Color}（{@code R=partCode, G=segIndex, B=frac}）将全部分节打包至单个静态 {@link VertexBuffer}，
 * 并提供与 {@code nf_blade_pbr.vsh} 数学公式一致的 CPU 写入接口，供常规 {@code MultiBufferSource} 通路按刀独立变形。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallBladeAnchors {
   public static final NightfallBladeAnchors INSTANCE = new NightfallBladeAnchors();

   public static final String GROUP_SPINES = "dragon_spines";
   public static final String GROUP_CHAINS = "seal_chains";
   public static final int PART_BODY = 0;
   public static final int PART_SPINE = 1;
   public static final int PART_CHAIN = 2;
   public static final int SPINE_COUNT = 9;
   public static final int CHAIN_COUNT = 24;

   private static final float SLASHBLADE_UV_INSET = 5.0E-4F;
   private static final ResourceLocation ANCHORS_RES = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "model/nightfall_dragon_anchors.json"
   );

   public record SpineSegment(
      int index, int faceStart, int faceCount,
      float pivotX, float pivotY, float pivotZ,
      float frac
   ) {
   }

   public record ChainLink(
      int index, int faceStart, int faceCount,
      float cx, float cy, float cz,
      float dirX, float dirY, float dirZ,
      float delay, float seed
   ) {
   }

   private final SpineSegment[] spines = new SpineSegment[SPINE_COUNT];
   private final ChainLink[] chains = new ChainLink[CHAIN_COUNT];
   private final float[] chainDirUniform = new float[CHAIN_COUNT * 4];
   private final float[] chainCenterUniform = new float[CHAIN_COUNT * 4];
   private volatile boolean loaded;

   private final Map<String, VertexBuffer> staticVboCache = new HashMap<>();
   private final BufferBuilder bakeBuilder = new BufferBuilder(131072);
   private final Vector3f tmpPos = new Vector3f();
   private final Vector3f tmpNorm = new Vector3f();
   private final Vector3f tmpAxis = new Vector3f();
   private final Vector3f tmpRel = new Vector3f();
   private final Vector3f tmpCross = new Vector3f();

   private NightfallBladeAnchors() {
   }

   public boolean isLoaded() {
      return this.loaded;
   }

   public float[] chainDirUniform() {
      return this.chainDirUniform;
   }

   public float[] chainCenterUniform() {
      return this.chainCenterUniform;
   }

   public int cachedVboCount() {
      return this.staticVboCache.size();
   }

   /** 资源重载时解析锚点清单并清空旧模型静态 VBO 缓存。 */
   public void onResourceReload(ResourceProvider provider) {
      this.clearVboCache();
      this.loaded = false;
      try {
         Optional<Resource> opt = provider.getResource(ANCHORS_RES);
         if (opt.isEmpty()) {
            Annihilationblade.LOGGER.warn("[Nightfall Blade] Missing anchors json: {}", ANCHORS_RES);
            return;
         }
         try (InputStreamReader reader = new InputStreamReader(opt.get().open(), StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            parseSpines(root.getAsJsonObject("dragon_spines"));
            parseChains(root.getAsJsonObject("seal_chains"));
            this.loaded = true;
            Annihilationblade.LOGGER.info("[Nightfall Blade] Loaded anchors: spines={}, chains={}", SPINE_COUNT, CHAIN_COUNT);
         }
      } catch (Throwable ex) {
         Annihilationblade.LOGGER.error("[Nightfall Blade] Failed to load anchors json: {}", ex.toString());
      }
   }

   private void parseSpines(JsonObject obj) {
      JsonArray segs = obj.getAsJsonArray("segments");
      for (int i = 0; i < Math.min(SPINE_COUNT, segs.size()); i++) {
         JsonObject s = segs.get(i).getAsJsonObject();
         JsonArray piv = s.getAsJsonArray("pivot");
         this.spines[i] = new SpineSegment(
            s.get("index").getAsInt(),
            s.get("faceStart").getAsInt(),
            s.get("faceCount").getAsInt(),
            piv.get(0).getAsFloat(),
            piv.get(1).getAsFloat(),
            piv.get(2).getAsFloat(),
            s.get("frac").getAsFloat()
         );
      }
   }

   private void parseChains(JsonObject obj) {
      JsonArray links = obj.getAsJsonArray("links");
      for (int i = 0; i < Math.min(CHAIN_COUNT, links.size()); i++) {
         JsonObject l = links.get(i).getAsJsonObject();
         JsonArray c = l.getAsJsonArray("center");
         JsonArray ro = l.getAsJsonArray("radOut");
         JsonArray tg = l.getAsJsonArray("tangent");

         // 沿径向外推与切向合成锁链崩断飞散主方向并归一化
         float dx = ro.get(0).getAsFloat() * 0.72F + tg.get(0).getAsFloat() * 0.68F;
         float dy = ro.get(1).getAsFloat() * 0.72F + tg.get(1).getAsFloat() * 0.68F + 0.16F;
         float dz = ro.get(2).getAsFloat() * 0.72F + tg.get(2).getAsFloat() * 0.68F;
         float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
         if (len > 1.0E-4F) {
            dx /= len;
            dy /= len;
            dz /= len;
         } else {
            dx = 0.0F;
            dy = 1.0F;
            dz = 0.0F;
         }
         float delay = (i / (float)(CHAIN_COUNT - 1)) * 0.28F;
         float seed = (i * 0.3719F) % 1.0F;
         float cx = c.get(0).getAsFloat();
         float cy = c.get(1).getAsFloat();
         float cz = c.get(2).getAsFloat();

         this.chains[i] = new ChainLink(
            l.get("index").getAsInt(),
            l.get("faceStart").getAsInt(),
            l.get("faceCount").getAsInt(),
            cx, cy, cz, dx, dy, dz, delay, seed
         );
         int o = i * 4;
         this.chainDirUniform[o] = dx;
         this.chainDirUniform[o + 1] = dy;
         this.chainDirUniform[o + 2] = dz;
         this.chainDirUniform[o + 3] = delay;
         this.chainCenterUniform[o] = cx;
         this.chainCenterUniform[o + 1] = cy;
         this.chainCenterUniform[o + 2] = cz;
         this.chainCenterUniform[o + 3] = seed;
      }
   }

   public void clearVboCache() {
      if (this.staticVboCache.isEmpty()) {
         return;
      }
      List<VertexBuffer> toClose = new ArrayList<>(this.staticVboCache.values());
      this.staticVboCache.clear();
      Runnable closer = () -> {
         for (VertexBuffer vbo : toClose) {
            if (vbo != null) {
               vbo.close();
            }
         }
      };
      if (RenderSystem.isOnRenderThread()) {
         closer.run();
      } else {
         RenderSystem.recordRenderCall(closer::run);
      }
   }

   /** 按 {@code (model, target, partCode)} 惰性烘焙单个静态 VBO（逆鳞 9 节与锁链 24 枚各仅占 1 个 VBO）。 */
   @Nullable
   public VertexBuffer getOrBakeVbo(WavefrontObject model, String target, int partCode) {
      String key = System.identityHashCode(model) + ":" + target + ":" + partCode;
      VertexBuffer existing = this.staticVboCache.get(key);
      if (existing != null) {
         return existing;
      }
      RenderSystem.assertOnRenderThread();
      GroupObject group = SlashBladeRenderCompat.findGroup(model, target);
      if (group == null) {
         return null;
      }
      List<Face> faces = SlashBladeRenderCompat.getGroupFaces(group);
      if (faces.isEmpty()) {
         return null;
      }

      BufferBuilder.RenderedBuffer rb = null;
      this.bakeBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      boolean emitted = false;
      try {
         if (partCode == PART_SPINE && this.loaded) {
            for (int s = 0; s < SPINE_COUNT; s++) {
               SpineSegment seg = this.spines[s];
               if (seg == null) {
                  continue;
               }
               int end = Math.min(faces.size(), seg.faceStart() + seg.faceCount());
               int fracByte = Mth.clamp(Math.round(seg.frac() * 255.0F), 0, 255);
               for (int f = seg.faceStart(); f < end; f++) {
                  emitted |= emitFaceRaw(this.bakeBuilder, faces.get(f), PART_SPINE, seg.index(), fracByte);
               }
            }
         } else if (partCode == PART_CHAIN && this.loaded) {
            for (int c = 0; c < CHAIN_COUNT; c++) {
               ChainLink lk = this.chains[c];
               if (lk == null) {
                  continue;
               }
               int end = Math.min(faces.size(), lk.faceStart() + lk.faceCount());
               int fracByte = Mth.clamp(Math.round((c / (float)(CHAIN_COUNT - 1)) * 255.0F), 0, 255);
               for (int f = lk.faceStart(); f < end; f++) {
                  emitted |= emitFaceRaw(this.bakeBuilder, faces.get(f), PART_CHAIN, lk.index(), fracByte);
               }
            }
         } else {
            for (int f = 0; f < faces.size(); f++) {
               emitted |= emitFaceRaw(this.bakeBuilder, faces.get(f), PART_BODY, 0, 0);
            }
         }
         rb = this.bakeBuilder.endOrDiscardIfEmpty();
      } catch (Throwable ex) {
         if (this.bakeBuilder.building()) {
            BufferBuilder.RenderedBuffer stray = this.bakeBuilder.endOrDiscardIfEmpty();
            if (stray != null) {
               stray.release();
            }
         }
         throw ex;
      }

      if (!emitted || rb == null) {
         if (rb != null) {
            rb.release();
         }
         return null;
      }
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      try {
         vbo.bind();
         vbo.upload(rb);
      } finally {
         VertexBuffer.unbind();
      }
      this.staticVboCache.put(key, vbo);
      return vbo;
   }

   /** 常规 passMode=0 通路：将 9 节逆鳞按实时外推直接合批写入当前 {@link VertexConsumer}（每刀独立，不串台）。 */
   public void emitSpinesToConsumer(
      VertexConsumer consumer,
      PoseStack poseStack,
      WavefrontObject model,
      float[] spineLifts,
      int packedLight,
      boolean damagedBlade
   ) {
      if (!this.loaded || consumer == null || model == null) {
         return;
      }
      GroupObject group = SlashBladeRenderCompat.findGroup(model, GROUP_SPINES);
      if (group == null) {
         return;
      }
      List<Face> faces = SlashBladeRenderCompat.getGroupFaces(group);
      if (faces.isEmpty()) {
         return;
      }
      Matrix4f pose = poseStack.last().pose();
      Matrix3f normalMat = poseStack.last().normal();

      for (int s = 0; s < SPINE_COUNT; s++) {
         SpineSegment seg = this.spines[s];
         if (seg == null) {
            continue;
         }
         // 破损刀身在 x≈-119.3 处截断，跳过断刃段的逆鳞防止悬空漂浮
         if (damagedBlade && seg.pivotX() < -118.0F) {
            continue;
         }
         float liftY = (s < spineLifts.length) ? spineLifts[s] : 0.0F;
         // B 通道编码该节实际抬升归一化比，与 GPU 顶点着色器 vPartInfo.z 保持一致
         int liftByte = Mth.clamp(Math.round(Math.abs(liftY) / 3.80F * 255.0F), 0, 255);
         int end = Math.min(faces.size(), seg.faceStart() + seg.faceCount());
         for (int f = seg.faceStart(); f < end; f++) {
            emitFaceTransformed(consumer, pose, normalMat, faces.get(f), 0.0F, liftY, 0.0F, PART_SPINE, seg.index(), liftByte, 255, packedLight);
         }
      }
   }

   /** 常规 passMode=0 通路：将 24 枚锁链按实时崩散与回扣进度写入 {@link VertexConsumer}（与 GPU 顶点着色器公式一致）。 */
   public void emitChainsToConsumer(
      VertexConsumer consumer,
      PoseStack poseStack,
      WavefrontObject model,
      float chainBurst01,
      int packedLight
   ) {
      if (!this.loaded || consumer == null || model == null) {
         return;
      }
      GroupObject group = SlashBladeRenderCompat.findGroup(model, GROUP_CHAINS);
      if (group == null) {
         return;
      }
      List<Face> faces = SlashBladeRenderCompat.getGroupFaces(group);
      if (faces.isEmpty()) {
         return;
      }
      Matrix4f pose = poseStack.last().pose();
      Matrix3f normalMat = poseStack.last().normal();
      float burst = Mth.clamp(chainBurst01, 0.0F, 1.0F);
      boolean staticPose = burst <= 0.001F;

      for (int c = 0; c < CHAIN_COUNT; c++) {
         ChainLink lk = this.chains[c];
         if (lk == null) {
            continue;
         }
         int fracByte = Mth.clamp(Math.round((c / (float)(CHAIN_COUNT - 1)) * 255.0F), 0, 255);
         int end = Math.min(faces.size(), lk.faceStart() + lk.faceCount());
         if (staticPose) {
            for (int f = lk.faceStart(); f < end; f++) {
               emitFaceTransformed(consumer, pose, normalMat, faces.get(f), 0.0F, 0.0F, 0.0F, PART_CHAIN, lk.index(), fracByte, 255, packedLight);
            }
            continue;
         }

         float u = Mth.clamp((burst - lk.delay()) / Math.max(1.0F - lk.delay(), 0.08F), 0.0F, 1.0F);
         float fly = Mth.clamp((u - 0.18F) / 0.82F, 0.0F, 1.0F);
         float alpha = 1.0F - smoothstep(0.62F, 0.98F, fly);
         if (alpha <= 0.015F) {
            continue;
         }
         float easeOut = 1.0F - (1.0F - fly) * (1.0F - fly);
         float shiver = Mth.sin(u * 46.0F + lk.seed() * 19.0F) * (1.0F - fly) * 0.42F * Mth.clamp(u * 4.0F, 0.0F, 1.0F);

         this.tmpAxis.set(
            Mth.sin(lk.seed() * 17.3F + 0.7F),
            Mth.cos(lk.seed() * 23.1F - 1.1F),
            Mth.sin(lk.seed() * 11.7F + 2.2F)
         ).normalize();
         float spinFrac = (lk.seed() * 7.3F) - Mth.floor(lk.seed() * 7.3F);
         float spinAngle = fly * (5.2F + 3.6F * spinFrac);
         float cosA = Mth.cos(spinAngle);
         float sinA = Mth.sin(spinAngle);
         float dispScale = easeOut * 44.0F + shiver;
         float dx = lk.dirX() * dispScale;
         float dy = lk.dirY() * dispScale - fly * fly * 18.0F;
         float dz = lk.dirZ() * dispScale;
         float shrink = 1.0F - smoothstep(0.68F, 1.0F, fly) * 0.55F;
         int alphaByte = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);

         for (int f = lk.faceStart(); f < end; f++) {
            emitChainFaceAnimated(
               consumer, pose, normalMat, faces.get(f),
               lk.cx(), lk.cy(), lk.cz(), dx, dy, dz, shrink, cosA, sinA,
               lk.index(), fracByte, alphaByte, packedLight
            );
         }
      }
   }

   private void emitChainFaceAnimated(
      VertexConsumer consumer, Matrix4f pose, Matrix3f normalMat, Face face,
      float cx, float cy, float cz, float dx, float dy, float dz, float shrink, float cosA, float sinA,
      int segIdx, int fracByte, int alphaByte, int packedLight
   ) {
      if (face == null || face.vertices == null || face.vertices.length < 3) {
         return;
      }
      Vertex[] verts = face.vertices;
      TextureCoordinate[] uvs = face.textureCoordinates;
      Vertex[] vNormals = face.vertexNormals;
      float avgU = 0.0F;
      float avgV = 0.0F;
      boolean hasUv = computeAvgUv(uvs);
      if (hasUv) {
         int cnt = 0;
         for (TextureCoordinate tc : uvs) {
            if (tc != null) {
               avgU += tc.u;
               avgV += tc.v;
               cnt++;
            }
         }
         avgU /= cnt;
         avgV /= cnt;
      }
      float[] fn = computeFaceNormal(face);
      int n = verts.length;
      for (int t = 1; t < n - 1; t++) {
         emitChainVert(consumer, pose, normalMat, verts, uvs, vNormals, hasUv, avgU, avgV, fn, 0, cx, cy, cz, dx, dy, dz, shrink, cosA, sinA, segIdx, fracByte, alphaByte, packedLight);
         emitChainVert(consumer, pose, normalMat, verts, uvs, vNormals, hasUv, avgU, avgV, fn, t, cx, cy, cz, dx, dy, dz, shrink, cosA, sinA, segIdx, fracByte, alphaByte, packedLight);
         emitChainVert(consumer, pose, normalMat, verts, uvs, vNormals, hasUv, avgU, avgV, fn, t + 1, cx, cy, cz, dx, dy, dz, shrink, cosA, sinA, segIdx, fracByte, alphaByte, packedLight);
      }
   }

   private void emitChainVert(
      VertexConsumer consumer, Matrix4f pose, Matrix3f normalMat,
      Vertex[] verts, @Nullable TextureCoordinate[] uvs, @Nullable Vertex[] vNormals,
      boolean hasUv, float avgU, float avgV, float[] fn, int vi,
      float cx, float cy, float cz, float dx, float dy, float dz, float shrink, float cosA, float sinA,
      int segIdx, int fracByte, int alphaByte, int packedLight
   ) {
      Vertex v = verts[vi];
      this.tmpRel.set(v.x - cx, v.y - cy, v.z - cz);
      rotateRodriguesInPlace(this.tmpRel, this.tmpAxis, cosA, sinA, this.tmpCross);
      this.tmpPos.set(cx + this.tmpRel.x * shrink + dx, cy + this.tmpRel.y * shrink + dy, cz + this.tmpRel.z * shrink + dz);

      resolveNormal(vNormals, vi, fn, this.tmpNorm);
      rotateRodriguesInPlace(this.tmpNorm, this.tmpAxis, cosA, sinA, this.tmpCross);
      this.tmpNorm.mul(normalMat);
      float nLen2 = this.tmpNorm.lengthSquared();
      if (nLen2 > 1.0E-10F) {
         this.tmpNorm.mul(1.0F / Mth.sqrt(nLen2));
      } else {
         this.tmpNorm.set(0.0F, 1.0F, 0.0F);
      }

      float u = 0.0F;
      float tv = 0.0F;
      if (hasUv && vi < uvs.length && uvs[vi] != null) {
         u = uvs[vi].u + ((uvs[vi].u > avgU) ? -SLASHBLADE_UV_INSET : SLASHBLADE_UV_INSET);
         tv = uvs[vi].v + ((uvs[vi].v > avgV) ? -SLASHBLADE_UV_INSET : SLASHBLADE_UV_INSET);
      }
      consumer.vertex(pose, this.tmpPos.x, this.tmpPos.y, this.tmpPos.z)
         .color(PART_CHAIN, segIdx, fracByte, alphaByte)
         .uv(u, tv)
         .overlayCoords(OverlayTexture.NO_OVERLAY)
         .uv2(packedLight)
         .normal(this.tmpNorm.x, this.tmpNorm.y, this.tmpNorm.z)
         .endVertex();
   }

   private static void rotateRodriguesInPlace(Vector3f v, Vector3f axis, float c, float s, Vector3f crossOut) {
      float dot = axis.x * v.x + axis.y * v.y + axis.z * v.z;
      crossOut.set(
         axis.y * v.z - axis.z * v.y,
         axis.z * v.x - axis.x * v.z,
         axis.x * v.y - axis.y * v.x
      );
      float omc = 1.0F - c;
      v.set(
         v.x * c + crossOut.x * s + axis.x * dot * omc,
         v.y * c + crossOut.y * s + axis.y * dot * omc,
         v.z * c + crossOut.z * s + axis.z * dot * omc
      );
   }

   private static float smoothstep(float edge0, float edge1, float x) {
      float t = Mth.clamp((x - edge0) / Math.max(edge1 - edge0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   private static boolean emitFaceRaw(BufferBuilder builder, @Nullable Face face, int partCode, int segIdx, int fracByte) {
      if (face == null || face.vertices == null || face.vertices.length < 3) {
         return false;
      }
      Vertex[] verts = face.vertices;
      TextureCoordinate[] uvs = face.textureCoordinates;
      Vertex[] vNormals = face.vertexNormals;
      float avgU = 0.0F;
      float avgV = 0.0F;
      boolean hasUv = computeAvgUv(uvs);
      if (hasUv) {
         int cnt = 0;
         for (TextureCoordinate tc : uvs) {
            if (tc != null) {
               avgU += tc.u;
               avgV += tc.v;
               cnt++;
            }
         }
         avgU /= cnt;
         avgV /= cnt;
      }
      float[] fn = computeFaceNormal(face);
      Vector3f nScratch = new Vector3f();
      int n = verts.length;
      for (int t = 1; t < n - 1; t++) {
         emitRawVert(builder, verts, uvs, vNormals, hasUv, avgU, avgV, fn, nScratch, 0, partCode, segIdx, fracByte);
         emitRawVert(builder, verts, uvs, vNormals, hasUv, avgU, avgV, fn, nScratch, t, partCode, segIdx, fracByte);
         emitRawVert(builder, verts, uvs, vNormals, hasUv, avgU, avgV, fn, nScratch, t + 1, partCode, segIdx, fracByte);
      }
      return true;
   }

   private static void emitRawVert(
      BufferBuilder builder, Vertex[] verts, @Nullable TextureCoordinate[] uvs, @Nullable Vertex[] vNormals,
      boolean hasUv, float avgU, float avgV, float[] fn, Vector3f nScratch, int vi, int partCode, int segIdx, int fracByte
   ) {
      Vertex v = verts[vi];
      float u = 0.0F;
      float tv = 0.0F;
      if (hasUv && vi < uvs.length && uvs[vi] != null) {
         u = uvs[vi].u + ((uvs[vi].u > avgU) ? -SLASHBLADE_UV_INSET : SLASHBLADE_UV_INSET);
         tv = uvs[vi].v + ((uvs[vi].v > avgV) ? -SLASHBLADE_UV_INSET : SLASHBLADE_UV_INSET);
      }
      resolveNormal(vNormals, vi, fn, nScratch);
      builder.vertex(v.x, v.y, v.z)
         .color(partCode, segIdx, fracByte, 255)
         .uv(u, tv)
         .overlayCoords(OverlayTexture.NO_OVERLAY)
         .uv2(LightTexture.FULL_BRIGHT)
         .normal(nScratch.x, nScratch.y, nScratch.z)
         .endVertex();
   }

   private void emitFaceTransformed(
      VertexConsumer consumer, Matrix4f pose, Matrix3f normalMat, @Nullable Face face,
      float ox, float oy, float oz, int partCode, int segIdx, int fracByte, int alphaByte, int packedLight
   ) {
      if (face == null || face.vertices == null || face.vertices.length < 3) {
         return;
      }
      Vertex[] verts = face.vertices;
      TextureCoordinate[] uvs = face.textureCoordinates;
      Vertex[] vNormals = face.vertexNormals;
      float avgU = 0.0F;
      float avgV = 0.0F;
      boolean hasUv = computeAvgUv(uvs);
      if (hasUv) {
         int cnt = 0;
         for (TextureCoordinate tc : uvs) {
            if (tc != null) {
               avgU += tc.u;
               avgV += tc.v;
               cnt++;
            }
         }
         avgU /= cnt;
         avgV /= cnt;
      }
      float[] fn = computeFaceNormal(face);
      int n = verts.length;
      for (int t = 1; t < n - 1; t++) {
         emitTransVert(consumer, pose, normalMat, verts, uvs, vNormals, hasUv, avgU, avgV, fn, 0, ox, oy, oz, partCode, segIdx, fracByte, alphaByte, packedLight);
         emitTransVert(consumer, pose, normalMat, verts, uvs, vNormals, hasUv, avgU, avgV, fn, t, ox, oy, oz, partCode, segIdx, fracByte, alphaByte, packedLight);
         emitTransVert(consumer, pose, normalMat, verts, uvs, vNormals, hasUv, avgU, avgV, fn, t + 1, ox, oy, oz, partCode, segIdx, fracByte, alphaByte, packedLight);
      }
   }

   private void emitTransVert(
      VertexConsumer consumer, Matrix4f pose, Matrix3f normalMat,
      Vertex[] verts, @Nullable TextureCoordinate[] uvs, @Nullable Vertex[] vNormals,
      boolean hasUv, float avgU, float avgV, float[] fn, int vi,
      float ox, float oy, float oz, int partCode, int segIdx, int fracByte, int alphaByte, int packedLight
   ) {
      Vertex v = verts[vi];
      float u = 0.0F;
      float tv = 0.0F;
      if (hasUv && vi < uvs.length && uvs[vi] != null) {
         u = uvs[vi].u + ((uvs[vi].u > avgU) ? -SLASHBLADE_UV_INSET : SLASHBLADE_UV_INSET);
         tv = uvs[vi].v + ((uvs[vi].v > avgV) ? -SLASHBLADE_UV_INSET : SLASHBLADE_UV_INSET);
      }
      resolveNormal(vNormals, vi, fn, this.tmpNorm);
      this.tmpNorm.mul(normalMat);
      float nLen2 = this.tmpNorm.lengthSquared();
      if (nLen2 > 1.0E-10F) {
         this.tmpNorm.mul(1.0F / Mth.sqrt(nLen2));
      } else {
         this.tmpNorm.set(0.0F, 1.0F, 0.0F);
      }
      consumer.vertex(pose, v.x + ox, v.y + oy, v.z + oz)
         .color(partCode, segIdx, fracByte, alphaByte)
         .uv(u, tv)
         .overlayCoords(OverlayTexture.NO_OVERLAY)
         .uv2(packedLight)
         .normal(this.tmpNorm.x, this.tmpNorm.y, this.tmpNorm.z)
         .endVertex();
   }

   private static boolean computeAvgUv(@Nullable TextureCoordinate[] uvs) {
      if (uvs == null || uvs.length == 0) {
         return false;
      }
      for (TextureCoordinate tc : uvs) {
         if (tc != null) {
            return true;
         }
      }
      return false;
   }

   private static float[] computeFaceNormal(Face face) {
      float fnx;
      float fny;
      float fnz;
      if (face.faceNormal != null) {
         fnx = face.faceNormal.x;
         fny = face.faceNormal.y;
         fnz = face.faceNormal.z;
      } else {
         Vertex v0 = face.vertices[0];
         Vertex v1 = face.vertices[1];
         Vertex v2 = face.vertices[2];
         float e1x = v1.x - v0.x;
         float e1y = v1.y - v0.y;
         float e1z = v1.z - v0.z;
         float e2x = v2.x - v0.x;
         float e2y = v2.y - v0.y;
         float e2z = v2.z - v0.z;
         fnx = e1y * e2z - e1z * e2y;
         fny = e1z * e2x - e1x * e2z;
         fnz = e1x * e2y - e1y * e2x;
      }
      float l2 = fnx * fnx + fny * fny + fnz * fnz;
      if (l2 > 1.0E-10F) {
         float inv = 1.0F / Mth.sqrt(l2);
         return new float[]{fnx * inv, fny * inv, fnz * inv};
      }
      return new float[]{0.0F, 1.0F, 0.0F};
   }

   private static void resolveNormal(@Nullable Vertex[] vNormals, int vi, float[] fn, Vector3f out) {
      if (vNormals != null && vi < vNormals.length && vNormals[vi] != null) {
         Vertex vn = vNormals[vi];
         float l2 = vn.x * vn.x + vn.y * vn.y + vn.z * vn.z;
         if (l2 > 1.0E-10F) {
            float inv = 1.0F / Mth.sqrt(l2);
            out.set(vn.x * inv, vn.y * inv, vn.z * inv);
            return;
         }
      }
      out.set(fn[0], fn[1], fn[2]);
   }
}
