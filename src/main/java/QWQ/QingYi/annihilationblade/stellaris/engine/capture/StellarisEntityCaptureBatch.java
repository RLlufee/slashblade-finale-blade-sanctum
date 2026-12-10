package QWQ.QingYi.annihilationblade.stellaris.engine.capture;

import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
/**
 * 三轨世界捕获——可选轻量动态实体分桶捕获器（{@code CINEMATIC / ULTIMATE} 启用）。
 * <p>
 * 按实体的真实纹理 {@link ResourceLocation} 分桶拦截 {@link MultiBufferSource}，自动跳过描边/附魔 glint/阴影等特殊层，
 * 并将任意实体顶点格式降维适配为 {@link DefaultVertexFormat#BLOCK} 复用于 {@code st_capture} 着色器，
 * 让黑洞周围的大型生物、Boss 与玩家本体同样真实弯曲进爱因斯坦环，且保持纹理 100% 正确、异常完全隔离。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisEntityCaptureBatch implements MultiBufferSource {
   private static final double MAX_ENTITY_RADIUS = 48.0;
   private static final int MAX_CAPTURED_ENTITIES = 16;
   private static final int MAX_TEXTURE_BUCKETS = 12;

   private static Field compositeStateField;
   private static Field textureStateField;
   private static Field textureOptionalField;
   private static boolean reflectionLookedUp;

   private static final VertexConsumer NOOP_CONSUMER = new VertexConsumer() {
      @Override public VertexConsumer vertex(double x, double y, double z) { return this; }
      @Override public VertexConsumer color(int r, int g, int b, int a) { return this; }
      @Override public VertexConsumer uv(float u, float v) { return this; }
      @Override public VertexConsumer overlayCoords(int u, int v) { return this; }
      @Override public VertexConsumer uv2(int u, int v) { return this; }
      @Override public VertexConsumer normal(float x, float y, float z) { return this; }
      @Override public void endVertex() {}
      @Override public void defaultColor(int r, int g, int b, int a) {}
      @Override public void unsetDefaultColor() {}
   };

   private final Map<ResourceLocation, Bucket> buckets = new LinkedHashMap<>(16);
   private final List<Entity> scratchEntities = new ArrayList<>(32);
   private final PoseStack entityPose = new PoseStack();
   private int lastCapturedEntities;
   private boolean capturing;

   private static final class Bucket {
      final ResourceLocation texture;
      final BufferBuilder builder = new BufferBuilder(16384);
      final BlockFormatAdapter adapter;
      VertexBuffer vbo;
      boolean started;
      boolean readyForDraw;
      boolean usedThisFrame;
      int idleFrames;

      Bucket(ResourceLocation texture) {
         this.texture = texture;
         this.adapter = new BlockFormatAdapter(this.builder);
      }

      void beginFrame() {
         this.releaseStray();
         this.adapter.resetState();
         this.usedThisFrame = false;
      }

      VertexConsumer beginAndGet() {
         if (!this.started) {
            this.builder.begin(Mode.QUADS, DefaultVertexFormat.BLOCK);
            this.started = true;
         }
         this.usedThisFrame = true;
         this.idleFrames = 0;
         return this.adapter;
      }

      boolean bakeToVbo() {
         this.readyForDraw = false;
         if (!this.started || !this.builder.building()) {
            this.started = false;
            return false;
         }
         BufferBuilder.RenderedBuffer rb = this.builder.endOrDiscardIfEmpty();
         this.started = false;
         if (rb == null) {
            return false;
         }
         if (this.vbo == null) {
            this.vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
         }
         this.vbo.bind();
         this.vbo.upload(rb);
         VertexBuffer.unbind();
         this.readyForDraw = true;
         return true;
      }

      void releaseStray() {
         if (this.started && this.builder.building()) {
            BufferBuilder.RenderedBuffer stray = this.builder.endOrDiscardIfEmpty();
            if (stray != null) {
               stray.release();
            }
         }
         this.started = false;
         this.readyForDraw = false;
      }

      void closeVbo() {
         this.releaseStray();
         if (this.vbo != null) {
            this.vbo.close();
            this.vbo = null;
         }
      }
   }

   /** 将任意实体顶点顺序统一归整为 {@link DefaultVertexFormat#BLOCK}（Position, Color, UV0, UV2, Normal）。 */
   private static final class BlockFormatAdapter implements VertexConsumer {
      private final BufferBuilder dst;
      private double x, y, z;
      private int r = 255, g = 255, b = 255, a = 255;
      private float u, v;
      private int lu = 240, lv = 240;
      private float nx, ny = 1.0F, nz;
      private boolean hasDefaultColor;
      private int defR = 255, defG = 255, defB = 255, defA = 255;

      BlockFormatAdapter(BufferBuilder dst) {
         this.dst = dst;
      }

      @Override
      public VertexConsumer vertex(double x, double y, double z) {
         this.x = x;
         this.y = y;
         this.z = z;
         return this;
      }

      @Override
      public VertexConsumer color(int r, int g, int b, int a) {
         this.r = r;
         this.g = g;
         this.b = b;
         this.a = a;
         return this;
      }

      @Override
      public VertexConsumer uv(float u, float v) {
         this.u = u;
         this.v = v;
         return this;
      }

      @Override
      public VertexConsumer overlayCoords(int u, int v) {
         return this;
      }

      @Override
      public VertexConsumer uv2(int u, int v) {
         this.lu = u;
         this.lv = v;
         return this;
      }

      @Override
      public VertexConsumer normal(float x, float y, float z) {
         this.nx = x;
         this.ny = y;
         this.nz = z;
         return this;
      }

      @Override
      public void endVertex() {
         int cr = this.hasDefaultColor ? this.defR : this.r;
         int cg = this.hasDefaultColor ? this.defG : this.g;
         int cb = this.hasDefaultColor ? this.defB : this.b;
         int ca = this.hasDefaultColor ? this.defA : this.a;
         this.dst.vertex(this.x, this.y, this.z)
            .color(cr, cg, cb, ca)
            .uv(this.u, this.v)
            .uv2(this.lu, this.lv)
            .normal(this.nx, this.ny, this.nz)
            .endVertex();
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

      @Override
      public void defaultColor(int r, int g, int b, int a) {
         this.hasDefaultColor = true;
         this.defR = r;
         this.defG = g;
         this.defB = b;
         this.defA = a;
      }

      @Override
      public void unsetDefaultColor() {
         this.hasDefaultColor = false;
      }

      void resetState() {
         this.x = 0.0;
         this.y = 0.0;
         this.z = 0.0;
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
         this.hasDefaultColor = false;
         this.defR = 255;
         this.defG = 255;
         this.defB = 255;
         this.defA = 255;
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

      // 优先捕获距离捕获中心最近、视觉存在感最强的实体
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
                  b.adapter.resetState();
               }
               dispatcher.render(entity, ex, ey, ez, Mth.lerp(partialTick, entity.yRotO, entity.getYRot()), partialTick, this.entityPose, this, packedLight);
               this.lastCapturedEntities++;
            } catch (Throwable ignored) {
               // 单实体自定义渲染器抛错时静默跳过，绝不波及黑洞捕获与主帧渲染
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
      // 将本帧已收集的全部贴图桶一次性烘焙到各自的复用 VBO，并释放连续空闲超过 60 帧的桶。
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

      // 关闭背面剔除，保证玩家皮肤外层/披风/翅膀等双面平面在立方体捕获取样时不丢失背面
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
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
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
            // 优先淘汰本帧尚未使用且最闲置的旧桶，释放其 VBO 后再让位给新纹理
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
