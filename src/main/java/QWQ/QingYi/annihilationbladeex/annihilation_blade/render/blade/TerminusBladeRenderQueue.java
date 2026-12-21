package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.blade;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.SlashBladeRenderCompat;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL13;

/**
 * 3D 世界湮灭之刃 HDR 泛光静态 VBO 队列（>0.65 高能门控 + 64³ Noise3D 绑定 + 共享静态 VBO）。
 * <p>
 * 按 {@code (model, target)} 惰性烘焙静态 {@link VertexBuffer}，同时供 3D 世界 {@code hdrGeo} 与第一人称 {@code HandPostPass} 共享零冗余绘制。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusBladeRenderQueue {
   private static final int MAX_CAPTURES_PER_FRAME = 16;

   private static final class Entry {
      final Matrix4f viewSpaceModel = new Matrix4f();
      WavefrontObject model;
      String target;
      ResourceLocation texture;
      int shaderMode;
      float momentum;
      boolean includeShell;
      float shellInflate;
   }

   private static final List<Entry> POOL = new ArrayList<>(MAX_CAPTURES_PER_FRAME);
   private static int count;
   private static final Map<String, VertexBuffer> STATIC_VBO_CACHE = new HashMap<>();
   private static final ByteBufferBuilder BAKE_MEMORY = new ByteBufferBuilder(65536);

   private TerminusBladeRenderQueue() {
   }

   public static void beginWorldFrame() {
      count = 0;
   }

   public static boolean hasPending() {
      return count > 0;
   }

   public static int pendingCount() {
      return count;
   }

   public static void clearVboCache() {
      if (STATIC_VBO_CACHE.isEmpty()) {
         return;
      }
      List<VertexBuffer> toClose = new ArrayList<>(STATIC_VBO_CACHE.values());
      STATIC_VBO_CACHE.clear();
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

   public static void enqueue(
      Matrix4f currentPose,
      WavefrontObject model,
      String target,
      ResourceLocation texture,
      int shaderMode,
      float momentum,
      boolean includeShell,
      float shellInflate
   ) {
      if (count >= MAX_CAPTURES_PER_FRAME || model == null || target == null || texture == null) {
         return;
      }
      Entry e;
      if (count < POOL.size()) {
         e = POOL.get(count);
      } else {
         e = new Entry();
         POOL.add(e);
      }
      e.viewSpaceModel.set(currentPose);
      e.model = model;
      e.target = target;
      e.texture = texture;
      e.shaderMode = shaderMode;
      e.momentum = momentum;
      e.includeShell = includeShell;
      e.shellInflate = shellInflate;
      count++;
   }

   /** 按 {@code (model, target)} 惰性烘焙并缓存静态 {@link VertexBuffer}（供 3D 世界与第一人称手部 HDR 共用）。 */
   @Nullable
   public static VertexBuffer getOrBakeBladeVbo(WavefrontObject model, String target) {
      String key = System.identityHashCode(model) + ":" + target;
      VertexBuffer existing = STATIC_VBO_CACHE.get(key);
      if (existing != null) {
         return existing;
      }
      RenderSystem.assertOnRenderThread();
      MeshData rb = null;
      BufferBuilder builder = new BufferBuilder(BAKE_MEMORY, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      try {
         boolean emitted = SlashBladeRenderCompat.emitGroupTriangles(builder, model, target);
         rb = builder.build();
         if (!emitted) {
            if (rb != null) {
               rb.close();
            }
            return null;
         }
      } catch (Throwable throwable) {
         try {
            MeshData stray = builder.build();
            if (stray != null) {
               stray.close();
            }
         } catch (Throwable ignored) {
         }
         throw throwable;
      }
      if (rb == null) {
         return null;
      }
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      try {
         vbo.bind();
         vbo.upload(rb);
      } finally {
         VertexBuffer.unbind();
      }
      STATIC_VBO_CACHE.put(key, vbo);
      return vbo;
   }

   /** 在 Stage 2a 线性 {@code hdrGeo} 中以真加法执行 3D 世界刀体 >0.65 高能补绘。 */
   public static boolean flushIntoHdrGeo(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (count <= 0 || !TerminusShaders.bladeReady()) {
         count = 0;
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      ShaderInstance bodyHdr = TerminusShaders.bladeHdr;
      ShaderInstance lumHdr = TerminusShaders.bladeLuminousHdr;
      ShaderInstance shellHdr = TerminusShaders.bladeShellHdr;
      boolean drewAny = false;

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);

      for (int i = 0; i < count; i++) {
         Entry e = POOL.get(i);
         float tx = e.viewSpaceModel.m30();
         float ty = e.viewSpaceModel.m31();
         float tz = e.viewSpaceModel.m32();
         if (tx * tx + ty * ty + tz * tz > 96.0F * 96.0F) {
            continue;
         }

         int texId = mc.getTextureManager().getTexture(e.texture).getId();
         ShaderInstance shader = (e.shaderMode == 1) ? lumHdr : bodyHdr;
         if (shader != null) {
            VertexBuffer bladeVbo = getOrBakeBladeVbo(e.model, e.target);
            if (bladeVbo != null) {
               shader.setSampler("Sampler0", texId);
               shader.setSampler("Sampler1", ctx.depthTex());
               shader.setSampler("Sampler2", texId);
               shader.setSampler("Sampler3", ctx.blackbodyTex());
               shader.setSampler("Sampler4", ctx.blueNoiseTex());
               TerminusBladeRenderTypes.applyBladeUniforms(shader, e.shaderMode, false, true, false, e.momentum);
               if (shader.MODEL_VIEW_MATRIX != null) {
                  shader.MODEL_VIEW_MATRIX.set(e.viewSpaceModel);
               }
               if (shader.PROJECTION_MATRIX != null) {
                  shader.PROJECTION_MATRIX.set(frame.projection);
               }
               bladeVbo.bind();
               shader.apply();
               try {
                  EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
                  bladeVbo.draw();
                  drewAny = true;
               } finally {
                  GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
                  shader.clear();
                  VertexBuffer.unbind();
               }
            }
         }

         if (e.includeShell && shellHdr != null) {
            TerminusBladeShellCache.ShellMesh shell = TerminusBladeShellCache.INSTANCE.getOrBuild3DShell(e.model, e.target, e.shellInflate);
            VertexBuffer vbo = shell.ensureVbo();
            if (vbo != null) {
               shellHdr.setSampler("Sampler0", texId);
               shellHdr.setSampler("Sampler1", ctx.depthTex());
               TerminusBladeRenderTypes.applyShellUniforms(shellHdr, 0, true, e.momentum);
               if (shellHdr.MODEL_VIEW_MATRIX != null) {
                  shellHdr.MODEL_VIEW_MATRIX.set(e.viewSpaceModel);
               }
               if (shellHdr.PROJECTION_MATRIX != null) {
                  shellHdr.PROJECTION_MATRIX.set(frame.projection);
               }
               vbo.bind();
               shellHdr.apply();
               try {
                  vbo.draw();
                  drewAny = true;
               } finally {
                  shellHdr.clear();
                  VertexBuffer.unbind();
               }
            }
         }
      }

      count = 0;
      return drewAny;
   }
}
