package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexBuffer.Usage;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 常驻奇观独立半透明神性光学层（{@code nf_presence_sacred}）的合批上传与双通道绘制器。
 * <p>
 * 承载立式双龙神光轮、浮空神刃灵光羽膜、升腾龙珠光幕与古龙诏纹飘带，
 * 在不透明雕塑与活体双龙写入共享 D24 深度后以只读深度、双面渲染执行 Body 预乘与 HDR 加法两趟绘制。
 */
@OnlyIn(Dist.CLIENT)
final class NightfallPresenceSacredPass {
   private static final int MAX_FADED_SLOTS = ShadowProxy.MAX_PLAYERS;

   private static final class FadedSlot {
      @Nullable VertexBuffer vbo;
      int verts;
      float f5Vis = 1.0F;
      float floorLight = 0.72F;
      float combat;
   }

   private final BufferBuilder sacredBuilder = new BufferBuilder(131072);
   @Nullable private VertexBuffer normalVbo;
   private int normalVerts;
   private float normalFloorLight = 0.72F;
   private float normalCombat;

   private final FadedSlot[] fadedSlots = new FadedSlot[MAX_FADED_SLOTS];
   private int activeFadedCount;

   NightfallPresenceSacredPass() {
      for (int i = 0; i < MAX_FADED_SLOTS; i++) {
         this.fadedSlots[i] = new FadedSlot();
      }
   }

   void resetFrame() {
      this.normalVerts = 0;
      this.normalFloorLight = 0.72F;
      this.normalCombat = 0.0F;
      this.activeFadedCount = 0;
      for (int i = 0; i < MAX_FADED_SLOTS; i++) {
         this.fadedSlots[i].verts = 0;
      }
   }

   BufferBuilder beginBatch() {
      this.sacredBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
      return this.sacredBuilder;
   }

   void finishNormalBatch(int vertexCount, float floorLight, float combat) {
      this.normalFloorLight = Mth.clamp(floorLight, 0.0F, 1.0F);
      this.normalCombat = Mth.clamp(combat, 0.0F, 1.0F);
      this.normalVerts = uploadOrDiscard(this.sacredBuilder, vertexCount, vertexCount > 0 ? ensureNormalVbo() : null);
   }

   void finishFadedBatch(int vertexCount, float f5Vis, float floorLight, float combat) {
      if (this.activeFadedCount >= MAX_FADED_SLOTS) {
         uploadOrDiscard(this.sacredBuilder, 0, null);
         return;
      }
      FadedSlot slot = this.fadedSlots[this.activeFadedCount];
      int uploaded = uploadOrDiscard(this.sacredBuilder, vertexCount, vertexCount > 0 ? ensureFadedVbo(slot) : null);
      if (uploaded > 0) {
         slot.verts = uploaded;
         slot.f5Vis = Mth.clamp(f5Vis, 0.0F, 1.0F);
         slot.floorLight = Mth.clamp(floorLight, 0.0F, 1.0F);
         slot.combat = Mth.clamp(combat, 0.0F, 1.0F);
         this.activeFadedCount++;
      }
   }

   boolean hasAnyDraw() {
      return this.normalVerts > 0 || this.activeFadedCount > 0;
   }

   boolean renderBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return renderPass(frame, ctx, false);
   }

   boolean renderHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return renderPass(frame, ctx, true);
   }

   private boolean renderPass(FxFrame frame, EnginePipeline.RenderContext ctx, boolean hdrPass) {
      if (!NightfallShaders.presenceSacredReady() || !hasAnyDraw()) {
         return false;
      }
      ShaderInstance shader = NightfallShaders.presenceSacred;
      if (shader == null) {
         return false;
      }
      int haloTex = NightfallShaders.presenceDragonHaloTexId();
      int runeTex = NightfallShaders.vfxRuneRingTexId();
      int flameTex = NightfallShaders.vfxInkFlameTexId();
      int coronaTex = NightfallShaders.presenceForm3CoronaTexId();
      if (haloTex <= 0 || runeTex <= 0 || flameTex <= 0) {
         return false;
      }

      boolean hasNoise = ctx.noise3dTex() > 0;
      float mode = hdrPass ? 1.0F : 0.0F;
      float gain = hdrPass ? 1.05F : 1.0F;
      boolean drew = false;

      try {
         if (this.normalVerts > 0 && this.normalVbo != null) {
            drawVbo(
               shader, this.normalVbo, frame, ctx, haloTex, runeTex, flameTex, coronaTex,
               mode, 1.0F, hasNoise, gain, this.normalFloorLight, this.normalCombat, hdrPass
            );
            drew = true;
         }
         for (int i = 0; i < this.activeFadedCount; i++) {
            FadedSlot slot = this.fadedSlots[i];
            if (slot.verts > 0 && slot.vbo != null) {
               drawVbo(
                  shader, slot.vbo, frame, ctx, haloTex, runeTex, flameTex, coronaTex,
                  mode, slot.f5Vis, hasNoise, gain, slot.floorLight, slot.combat, hdrPass
               );
               drew = true;
            }
         }
      } finally {
         RenderSystem.depthMask(false);
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
      return drew;
   }

   private static void drawVbo(
      ShaderInstance shader,
      VertexBuffer vbo,
      FxFrame frame,
      EnginePipeline.RenderContext ctx,
      int haloTex,
      int runeTex,
      int flameTex,
      int coronaTex,
      float passMode,
      float f5Vis,
      boolean hasNoise,
      float gain,
      float floorLight,
      float combat,
      boolean hdrPass
   ) {
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
      } else {
         RenderSystem.disableDepthTest();
      }
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      GlGuard.syncBlendCache();
      RenderSystem.enableBlend();
      if (hdrPass) {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);
      } else {
         RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      }

      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, haloTex);
      RenderSystem.setShaderTexture(2, runeTex);
      RenderSystem.setShaderTexture(3, flameTex);
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", haloTex);
      shader.setSampler("Sampler2", runeTex);
      shader.setSampler("Sampler3", flameTex);
      if (coronaTex > 0) {
         RenderSystem.setShaderTexture(4, coronaTex);
         shader.setSampler("Sampler4", coronaTex);
      }
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("SacredMeta").set(passMode, f5Vis, hasNoise ? 1.0F : 0.0F, gain);
      shader.safeGetUniform("LightMeta").set(Mth.lerp(floorLight, 0.42F, 1.0F), 1.0F, 0.0F, combat);

      vbo.bind();
      shader.apply();
      try {
         // shader.apply 会按 JSON 配置恢复 Body 预乘混合，HDR 趟在此显式切回加法混合并锁 Alpha
         if (hdrPass) {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);
         }
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private VertexBuffer ensureNormalVbo() {
      if (this.normalVbo == null) {
         this.normalVbo = new VertexBuffer(Usage.DYNAMIC);
      }
      return this.normalVbo;
   }

   private static VertexBuffer ensureFadedVbo(FadedSlot slot) {
      if (slot.vbo == null) {
         slot.vbo = new VertexBuffer(Usage.DYNAMIC);
      }
      return slot.vbo;
   }

   private static int uploadOrDiscard(BufferBuilder builder, int vertexCount, @Nullable VertexBuffer vbo) {
      BufferBuilder.RenderedBuffer rendered = builder.endOrDiscardIfEmpty();
      if (rendered == null) {
         return 0;
      }
      if (vbo == null || vertexCount <= 0 || vertexCount != rendered.drawState().vertexCount()) {
         rendered.release();
         if (vertexCount > 0 && vbo != null) {
            throw new IllegalStateException("常驻神性层顶点计数与批次不一致");
         }
         return 0;
      }
      vbo.bind();
      try {
         vbo.upload(rendered);
      } finally {
         VertexBuffer.unbind();
      }
      return vertexCount;
   }

   void destroyGpu() {
      if (this.normalVbo != null) {
         this.normalVbo.close();
         this.normalVbo = null;
      }
      for (FadedSlot slot : this.fadedSlots) {
         if (slot.vbo != null) {
            slot.vbo.close();
            slot.vbo = null;
         }
         slot.verts = 0;
      }
      this.normalVerts = 0;
      this.activeFadedCount = 0;
   }
}
