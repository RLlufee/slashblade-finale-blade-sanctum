package QWQ.QingYi.annihilationbladeex.render_engine.capture;

import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL13;

/**
 * 三轨世界捕获——可选轻量动态实体分桶捕获器（{@code CINEMATIC / ULTIMATE} 启用，1.21.1 延迟发射 VertexConsumer 适配版）。
 * <p>
 * 按实体的真实纹理 {@link ResourceLocation} 分桶拦截 {@link MultiBufferSource}，自动跳过描边/附魔 glint/阴影等特殊层，
 * 并将任意实体顶点格式降维适配为 {@link DefaultVertexFormat#BLOCK} 复用于 {@code st_capture} 着色器，
 * 让黑洞周围的大型生物、Boss 与玩家本体同样真实弯曲进爱因斯坦环，且保持纹理 100% 正确、异常完全隔离。
 */
@OnlyIn(Dist.CLIENT)
public final class EntityCaptureBatch implements MultiBufferSource {
   private static final double MAX_ENTITY_RADIUS = 48.0;
   private static final int MAX_CAPTURED_ENTITIES = 16;
   private static final int MAX_TEXTURE_BUCKETS = 12;

   private static Field compositeStateField;
   private static Field textureStateField;
   private static Field textureOptionalField;
   private static boolean reflectionLookedUp;

   private static final VertexConsumer NOOP_CONSUMER = new VertexConsumer() {
      @Override public VertexConsumer addVertex(float x, float y, float z) { return this; }
      @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
      @Override public VertexConsumer setUv(float u, float v) { return this; }
      @Override public VertexConsumer setUv1(int u, int v) { return this; }
      @Override public VertexConsumer setUv2(int u, int v) { return this; }
      @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
   };

   private final Map<ResourceLocation, Bucket> buckets = new LinkedHashMap<>(16);
   private final List<Entity> scratchEntities = new ArrayList<>(32);
   private final PoseStack entityPose = new PoseStack();
   private int lastCapturedEntities;
   private boolean capturing;

   private static final class Bucket {
      final ResourceLocation texture;
      final BlockFormatAdapter adapter = new BlockFormatAdapter();
      @Nullable ByteBufferBuilder alloc;
      @Nullable BufferBuilder builder;
      @Nullable VertexBuffer vbo;
      boolean readyForDraw;
      boolean usedThisFrame;
      int idleFrames;

      Bucket(ResourceLocation texture) {
         this.texture = texture;
      }

      void beginFrame() {
         this.releaseStray();
         this.adapter.resetState();
         this.usedThisFrame = false;
      }

      VertexConsumer beginAndGet() {
         if (this.builder == null) {
            if (this.alloc == null) {
               this.alloc = new ByteBufferBuilder(16384);
            }
            this.builder = new BufferBuilder(this.alloc, Mode.QUADS, DefaultVertexFormat.BLOCK);
            this.adapter.setTarget(this.builder);
         }
         this.usedThisFrame = true;
         this.idleFrames = 0;
         return this.adapter;
      }

      boolean bakeToVbo() {
         this.readyForDraw = false;
         this.adapter.finish();
         this.adapter.setTarget(null);
         BufferBuilder current = this.builder;
         this.builder = null;
         if (current == null) {
            return false;
         }
         MeshData mesh = current.build();
         if (mesh == null) {
            if (this.alloc != null) {
               this.alloc.discard();
            }
            return false;
         }
         if (this.vbo == null) {
            this.vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
         }
         this.vbo.bind();
         this.vbo.upload(mesh);
         VertexBuffer.unbind();
         this.readyForDraw = true;
         return true;
      }

      void releaseStray() {
         this.adapter.resetState();
         this.adapter.setTarget(null);
         BufferBuilder current = this.builder;
         this.builder = null;
         if (current != null) {
            try {
               MeshData stray = current.build();
               if (stray != null) {
                  stray.close();
               }
            } catch (Throwable ignored) {
            }
         }
         if (this.alloc != null) {
            this.alloc.discard();
         }
         this.readyForDraw = false;
      }

      void closeVbo() {
         this.releaseStray();
         if (this.vbo != null) {
            this.vbo.close();
            this.vbo = null;
         }
         if (this.alloc != null) {
            this.alloc.close();
            this.alloc = null;
         }
      }
   }

   /**
    * 将任意实体顶点顺序统一归整为 {@link DefaultVertexFormat#BLOCK}（Position, Color, UV0, UV2, Normal）。
    * <p>
    * 1.21.1 {@link VertexConsumer} 已移除 {@code endVertex()}，采用延迟发射模型：
    * 每次 {@link #addVertex(float, float, float)} 自动冲刷上一个待发射顶点，并在实体结束/烘焙前由 {@link #finish()} 冲刷最后一个顶点。
    */
   private static final class BlockFormatAdapter implements VertexConsumer {
      @Nullable private BufferBuilder dst;
      private boolean hasPending;
      private float x, y, z;
      private int r = 255, g = 255, b = 255, a = 255;
      private float u, v;
      private int lu = 240, lv = 240;
      private float nx, ny = 1.0F, nz;

      void setTarget(@Nullable BufferBuilder dst) {
         this.dst = dst;
      }

      @Override
      public VertexConsumer addVertex(float x, float y, float z) {
         this.flushPending();
         this.x = x;
         this.y = y;
         this.z = z;
         this.r = 255;
         this.g = 255;
         this.b = 255;
         this.a = 255;
         this.u = 0.0F;
         this.v = 0.0F;
         this.lu = 240;
         this.lv = 240;
         this.nx = 0.0F;
         this.ny = 1.0F;
         this.nz = 0.0F;
         this.hasPending = true;
         return this;
      }

      @Override
      public VertexConsumer setColor(int r, int g, int b, int a) {
         this.r = r;
         this.g = g;
         this.b = b;
         this.a = a;
         return this;
      }

      @Override
      public VertexConsumer setUv(float u, float v) {
         this.u = u;
         this.v = v;
         return this;
      }

      @Override
      public VertexConsumer setUv1(int u, int v) {
         return this;
      }

      @Override
      public VertexConsumer setUv2(int u, int v) {
         this.lu = u;
         this.lv = v;
         return this;
      }

      @Override
      public VertexConsumer setNormal(float x, float y, float z) {
         this.nx = x;
         this.ny = y;
         this.nz = z;
         return this;
      }

      void finish() {
         this.flushPending();
      }

      private void flushPending() {
         if (!this.hasPending) {
            return;
         }
         this.hasPending = false;
         if (this.dst != null) {
            this.dst.addVertex(this.x, this.y, this.z)
               .setColor(this.r, this.g, this.b, this.a)
               .setUv(this.u, this.v)
               .setUv2(this.lu, this.lv)
               .setNormal(this.nx, this.ny, this.nz);
         }
      }

      void resetState() {
         this.hasPending = false;
         this.x = 0.0F;
         this.y = 0.0F;
         this.z = 0.0F;
         this.r = 255;
         this.g = 255;
         this.b = 255;
         this.a = 255;
         this.u = 0.0F;
         this.v = 0.0F;
         this.lu = 240;
         this.lv = 240;
         this.nx = 0.0F;
         this.ny = 1.0F;
         this.nz = 0.0F;
      }
   }

   /** 收集捕获中心附近可见实体至按贴图分桶的 {@code BLOCK} 缓冲（每帧只需收集 1 次，可跨面复绘）。 */
   public boolean captureNearby(ClientLevel level, Vec3 captureCenter, float partialTick) {
      if (this.capturing) {
         return false;
      }
      this.beginFrameBuckets();
      this.lastCapturedEntities = 0;
      if (level == null) {
         return this.finishFrameBuckets();
      }

      Minecraft mc = Minecraft.getInstance();
      EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
      AABB box = new AABB(
         captureCenter.x - MAX_ENTITY_RADIUS, captureCenter.y - MAX_ENTITY_RADIUS, captureCenter.z - MAX_ENTITY_RADIUS,
         captureCenter.x + MAX_ENTITY_RADIUS, captureCenter.y + MAX_ENTITY_RADIUS, captureCenter.z + MAX_ENTITY_RADIUS
      );

      this.scratchEntities.clear();
      for (Entity e : level.getEntities((Entity)null, box, ent -> ent != null && ent.isAlive() && !ent.isInvisible() && (ent instanceof LivingEntity))) {
         this.scratchEntities.add(e);
      }
      if (this.scratchEntities.isEmpty()) {
         return this.finishFrameBuckets();
      }

      this.scratchEntities.sort(Comparator.comparingDouble(e -> e.distanceToSqr(captureCenter)));
      int limit = Math.min(MAX_CAPTURED_ENTITIES, this.scratchEntities.size());

      this.capturing = true;
      dispatcher.setRenderShadow(false);
      try {
         for (int i = 0; i < limit; i++) {
            Entity entity = this.scratchEntities.get(i);
            double ex = Mth.lerp(partialTick, entity.xOld, entity.getX()) - captureCenter.x;
            double ey = Mth.lerp(partialTick, entity.yOld, entity.getY()) - captureCenter.y;
            double ez = Mth.lerp(partialTick, entity.zOld, entity.getZ()) - captureCenter.z;
            if (ex * ex + ey * ey + ez * ez < 1.5) {
               continue;
            }

            this.entityPose.pushPose();
            try {
               this.entityPose.setIdentity();
               int packedLight = dispatcher.getPackedLightCoords(entity, partialTick);
               if (packedLight <= 0) {
                  packedLight = LightTexture.FULL_BRIGHT;
               }
               for (Bucket b : this.buckets.values()) {
                  b.adapter.finish();
                  b.adapter.resetState();
               }
               dispatcher.render(entity, ex, ey, ez, Mth.lerp(partialTick, entity.yRotO, entity.getYRot()), partialTick, this.entityPose, this, packedLight);
               for (Bucket b : this.buckets.values()) {
                  b.adapter.finish();
               }
               this.lastCapturedEntities++;
            } catch (Throwable ignored) {
               for (Bucket b : this.buckets.values()) {
                  b.adapter.resetState();
               }
            } finally {
               while (!this.entityPose.clear()) {
                  this.entityPose.popPose();
               }
            }
         }
      } finally {
         dispatcher.setRenderShadow(true);
         this.capturing = false;
      }

      return this.finishFrameBuckets();
   }

   private boolean finishFrameBuckets() {
      boolean anyBaked = false;
      Iterator<Map.Entry<ResourceLocation, Bucket>> it = this.buckets.entrySet().iterator();
      while (it.hasNext()) {
         Bucket b = it.next().getValue();
         if (b.usedThisFrame) {
            if (b.bakeToVbo()) {
               anyBaked = true;
            }
         } else {
            b.idleFrames++;
            if (b.idleFrames > 60) {
               b.closeVbo();
               it.remove();
            }
         }
      }
      return anyBaked;
   }

   /** 将已烘焙的实体贴图桶绘制至当前绑定且开启了 {@code st_capture} 的立方体面（支持跨 6 面重复调用）。 */
   public void drawToCurrentFace(ShaderInstance captureShader, int lightTexId, org.joml.Matrix4f viewMat, org.joml.Matrix4f projMat) {
      if (this.buckets.isEmpty()) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();

      RenderSystem.disableCull();
      try {
         captureShader.safeGetUniform("CaptureParams").set(0.08F, 0.0F, 1.0F, 1.0F);
         Uniform offset = captureShader.CHUNK_OFFSET;
         if (offset != null) {
            offset.set(0.0F, 0.0F, 0.0F);
         }
         if (captureShader.MODEL_VIEW_MATRIX != null) {
            captureShader.MODEL_VIEW_MATRIX.set(viewMat);
         }
         if (captureShader.PROJECTION_MATRIX != null) {
            captureShader.PROJECTION_MATRIX.set(projMat);
         }
         captureShader.setSampler("Sampler1", lightTexId);

         for (Bucket b : this.buckets.values()) {
            if (!b.readyForDraw || b.vbo == null) {
               continue;
            }
            int texId = mc.getTextureManager().getTexture(b.texture).getId();
            if (texId <= 0) {
               continue;
            }
            captureShader.setSampler("Sampler0", texId);
            b.vbo.bind();
            captureShader.apply();
            if (offset != null) {
               offset.set(0.0F, 0.0F, 0.0F);
               offset.upload();
            }
            b.vbo.draw();
            captureShader.clear();
            VertexBuffer.unbind();
         }
      } catch (Throwable ignored) {
      } finally {
         RenderSystem.enableCull();
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      }
   }

   @Override
   public VertexConsumer getBuffer(RenderType renderType) {
      if (renderType == null || renderType.mode() != Mode.QUADS) {
         return NOOP_CONSUMER;
      }
      String name = renderType.toString();
      if (name.contains("glint") || name.contains("outline") || name.contains("shadow") || name.contains("eyes") || name.contains("lightning")) {
         return NOOP_CONSUMER;
      }
      ResourceLocation tex = extractTexture(renderType);
      if (tex == null) {
         return NOOP_CONSUMER;
      }
      Bucket bucket = this.buckets.get(tex);
      if (bucket == null) {
         if (this.buckets.size() >= MAX_TEXTURE_BUCKETS) {
            ResourceLocation evictKey = null;
            int maxIdle = -1;
            for (Map.Entry<ResourceLocation, Bucket> entry : this.buckets.entrySet()) {
               Bucket cand = entry.getValue();
               if (!cand.usedThisFrame && cand.idleFrames > maxIdle) {
                  maxIdle = cand.idleFrames;
                  evictKey = entry.getKey();
               }
            }
            if (evictKey == null) {
               return NOOP_CONSUMER;
            }
            Bucket evicted = this.buckets.remove(evictKey);
            if (evicted != null) {
               evicted.closeVbo();
            }
         }
         bucket = new Bucket(tex);
         this.buckets.put(tex, bucket);
      }
      return bucket.beginAndGet();
   }

   @Nullable
   private static ResourceLocation extractTexture(RenderType renderType) {
      ensureReflection();
      if (compositeStateField == null || textureStateField == null || textureOptionalField == null) {
         return null;
      }
      try {
         if (!compositeStateField.getDeclaringClass().isInstance(renderType)) {
            return null;
         }
         Object state = compositeStateField.get(renderType);
         if (state == null) {
            return null;
         }
         Object texShard = textureStateField.get(state);
         if (texShard == null || !textureOptionalField.getDeclaringClass().isInstance(texShard)) {
            return null;
         }
         Object opt = textureOptionalField.get(texShard);
         if (opt instanceof Optional<?> o && o.isPresent() && o.get() instanceof ResourceLocation rl) {
            return rl;
         }
      } catch (Throwable ignored) {
      }
      return null;
   }

   private static void ensureReflection() {
      if (reflectionLookedUp) {
         return;
      }
      reflectionLookedUp = true;
      try {
         Class<?> compositeCls = Class.forName("net.minecraft.client.renderer.RenderType$CompositeRenderType");
         for (Field f : compositeCls.getDeclaredFields()) {
            if (f.getType().getName().endsWith("CompositeState")) {
               f.setAccessible(true);
               compositeStateField = f;
               break;
            }
         }
         if (compositeStateField != null) {
            Class<?> stateCls = compositeStateField.getType();
            for (Field f : stateCls.getDeclaredFields()) {
               if (RenderStateShard.EmptyTextureStateShard.class.isAssignableFrom(f.getType())) {
                  f.setAccessible(true);
                  textureStateField = f;
                  break;
               }
            }
         }
         for (Field f : RenderStateShard.TextureStateShard.class.getDeclaredFields()) {
            if (f.getType() == Optional.class) {
               f.setAccessible(true);
               textureOptionalField = f;
               break;
            }
         }
      } catch (Throwable ignored) {
      }
   }

   private void beginFrameBuckets() {
      for (Bucket b : this.buckets.values()) {
         b.beginFrame();
      }
   }

   public int lastCapturedEntities() {
      return this.lastCapturedEntities;
   }

   public void destroy() {
      if (RenderSystem.isOnRenderThread()) {
         for (Bucket b : this.buckets.values()) {
            b.closeVbo();
         }
      }
      this.buckets.clear();
   }
}
