package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.echo;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.EntityMeshCapture;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃 SE 4「归墟回响」攻击者过去残影与玩家冷靛居合虚影渲染器。
 * <p>
 * 按皮肤贴图分批绘制 {@link EntityMeshCapture.CapturedMesh}，使用 {@code ab_echo_ghost_{body,hdr}}
 * 渲染攻击者发动攻击瞬间的冷紫线框过去残影与玩家持刀居合穿斩黑曜冷靛虚影。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusEchoGhostRenderer {
   private static final int MAX_BATCHES = 16;

   private static final class SkinBatch {
      @Nullable final ResourceLocation skinTex;
      @Nullable ByteBufferBuilder memory;
      @Nullable BufferBuilder builder;
      @Nullable VertexBuffer vbo;
      int vertCount;
      boolean building;

      SkinBatch(@Nullable ResourceLocation skinTex) {
         this.skinTex = skinTex;
      }

      void begin() {
         this.discard();
         if (this.memory == null) this.memory = new ByteBufferBuilder(65536);
         this.builder = new BufferBuilder(this.memory, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
         this.building = true;
         this.vertCount = 0;
      }

      void upload() {
         if (!this.building) {
            return;
         }
         this.building = false;
         MeshData rendered = this.builder != null ? this.builder.build() : null;
         this.builder = null;
         if (rendered == null) {
            this.vertCount = 0;
            return;
         }
         if (this.vbo == null) {
            this.vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
         }
         this.vbo.bind();
         this.vbo.upload(rendered);
         VertexBuffer.unbind();
      }

      void discard() {
         if (this.building) {
            this.building = false;
            if (this.builder != null) {
               try {
                  MeshData rendered = this.builder.build();
                  if (rendered != null) rendered.close();
               } catch (Throwable ignored) {}
               this.builder = null;
            }
         }
         this.vertCount = 0;
      }

      void destroy() {
         this.discard();
         if (this.vbo != null) {
            this.vbo.close();
            this.vbo = null;
         }
         if (this.memory != null) {
            this.memory.close();
            this.memory = null;
         }
      }
   }

   private final List<SkinBatch> batches = new ArrayList<>(8);
   private int activeCount;
   private boolean uploadedThisFrame;

   public void beginFrame() {
      for (int i = 0; i < this.activeCount; i++) {
         this.batches.get(i).discard();
      }
      this.activeCount = 0;
      this.uploadedThisFrame = false;
   }

   /**
    * 向本帧合批队列追加一个抓取到的骨骼残影网格。
    *
    * @param ghostKind 0 = 攻击者过去残影（线框半透冷紫），1 = 玩家黑曜冷靛虚影
    */
   public void addGhostMesh(
      FxFrame frame,
      @Nullable EntityMeshCapture.CapturedMesh mesh,
      @Nullable Vec3 feetWorldPos,
      int ghostKind,
      float phase,
      float surge,
      float blueprintMix,
      float erodeProgress,
      float alpha
   ) {
      if (mesh == null || feetWorldPos == null || mesh.triCount <= 0 || alpha <= 0.004F) {
         return;
      }
      SkinBatch batch = this.acquireBatch(mesh.textureLocation);
      if (batch == null) {
         return;
      }
      float ox = (float)(feetWorldPos.x - frame.camera.x);
      float oy = (float)(feetWorldPos.y - frame.camera.y);
      float oz = (float)(feetWorldPos.z - frame.camera.z);

      int r = Math.round(Mth.clamp(phase, 0.0F, 1.0F) * 255.0F);
      int g = Math.round(Mth.clamp(surge, 0.0F, 1.0F) * 255.0F);
      int b = Math.round(Mth.clamp(blueprintMix, 0.0F, 1.0F) * 255.0F);
      int a = Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F);
      int erodeByte = Math.round(Mth.clamp(erodeProgress, 0.0F, 1.0F) * 255.0F);
      int kindVal = ghostKind & 1;

      BufferBuilder bb = batch.builder;
      for (int t = 0; t < mesh.triCount; t++) {
         int pBase = t * 9;
         int uBase = t * 6;
         int nBase = t * 3;
         float nx = mesh.triNorm[nBase];
         float ny = mesh.triNorm[nBase + 1];
         float nz = mesh.triNorm[nBase + 2];
         for (int v = 0; v < 3; v++) {
            float vx = ox + mesh.triPos[pBase + v * 3];
            float vy = oy + mesh.triPos[pBase + v * 3 + 1];
            float vz = oz + mesh.triPos[pBase + v * 3 + 2];
            float u = mesh.triUv[uBase + v * 2];
            float w = mesh.triUv[uBase + v * 2 + 1];
            bb.addVertex(vx, vy, vz)
               .setColor(r, g, b, a)
               .setUv(u, w)
               .setUv1(kindVal, 0)
               .setUv2(erodeByte, 255)
               .setNormal(nx, ny, nz);
            batch.vertCount++;
         }
      }
   }

   @Nullable
   private SkinBatch acquireBatch(@Nullable ResourceLocation tex) {
      for (int i = 0; i < this.activeCount; i++) {
         SkinBatch b = this.batches.get(i);
         if ((tex == null && b.skinTex == null) || (tex != null && tex.equals(b.skinTex))) {
            return b;
         }
      }
      if (this.activeCount >= MAX_BATCHES) {
         return null;
      }
      SkinBatch batch;
      if (this.activeCount < this.batches.size()) {
         batch = this.batches.get(this.activeCount);
         if (!((tex == null && batch.skinTex == null) || (tex != null && tex.equals(batch.skinTex)))) {
            batch.destroy();
            batch = new SkinBatch(tex);
            this.batches.set(this.activeCount, batch);
         }
      } else {
         batch = new SkinBatch(tex);
         this.batches.add(batch);
      }
      this.activeCount++;
      batch.begin();
      return batch;
   }

   private void ensureUploaded() {
      if (this.uploadedThisFrame) {
         return;
      }
      for (int i = 0; i < this.activeCount; i++) {
         this.batches.get(i).upload();
      }
      this.uploadedThisFrame = true;
   }

   public boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return this.drawPass(frame, ctx, TerminusShaders.echoGhostBody, false);
   }

   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return this.drawPass(frame, ctx, TerminusShaders.echoGhostHdr, true);
   }

   private boolean drawPass(FxFrame frame, EnginePipeline.RenderContext ctx, @Nullable ShaderInstance shader, boolean hdrPass) {
      if (this.activeCount <= 0 || shader == null) {
         return false;
      }
      this.ensureUploaded();
      boolean drew = false;
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(!hdrPass);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      if (hdrPass) {
         RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      } else {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      }
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      try {
         for (int i = 0; i < this.activeCount; i++) {
            SkinBatch b = this.batches.get(i);
            if (b.vbo == null || b.vertCount <= 0) {
               continue;
            }
            int skinId = ctx.blackbodyTex();
            if (b.skinTex != null) {
               skinId = Minecraft.getInstance().getTextureManager().getTexture(b.skinTex).getId();
            }
            shader.setSampler("Sampler0", skinId);
            shader.setSampler("Sampler1", ctx.depthTex());
            b.vbo.bind();
            shader.apply();
            try {
               EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
               b.vbo.draw();
               drew = true;
            } finally {
               GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
               shader.clear();
               VertexBuffer.unbind();
            }
         }
      } finally {
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.enableCull();
      }
      return drew;
   }

   public void destroy() {
      for (SkinBatch b : this.batches) {
         b.destroy();
      }
      this.batches.clear();
      this.activeCount = 0;
   }
}
