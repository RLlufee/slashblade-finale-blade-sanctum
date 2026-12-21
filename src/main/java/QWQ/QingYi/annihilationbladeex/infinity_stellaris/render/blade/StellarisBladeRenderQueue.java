package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.blade;

import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineShaders;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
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
 * 3D 世界无尽星空刀身 HDR 泛光静态 VBO 队列（>0.65 高能阈值过滤 + 64³ Noise3D 绑定 + 共享静态 VBO）。
 * <p>
 * <ul>
 *   <li>使用独立声明 {@code ONE, ONE} 加法混合的 {@code st_blade_hdr} 与 {@code st_blade_shell_hdr}，并在片元中仅放行 {@code > 0.65}
 *       的高能主星核心、窄刃脊、拔刀星波与护手星金节点，彻底杜绝将整片刀面盲目灌入 Bloom 烧白；</li>
 *   <li>按 {@code (model, target)} 惰性缓存静态 {@link VertexBuffer} 并公开 {@link #getOrBakeBladeVbo} 供第一人称独立手部 HDR 管线零冗余复用。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisBladeRenderQueue {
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
   /** 持久化复用的离堆顶点构建器，杜绝短命 BufferBuilder 被 GC 触发 ModernFix 泄漏警告。 */
   private static final ByteBufferBuilder BAKE_BYTE_BUFFER = new ByteBufferBuilder(65536);

   private StellarisBladeRenderQueue() {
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
      if (RenderSystem.isOnRenderThread()) {
         for (VertexBuffer vbo : STATIC_VBO_CACHE.values()) {
            if (vbo != null) {
               vbo.close();
            }
         }
      }
      STATIC_VBO_CACHE.clear();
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

   /** 按 {@code (model, target)} 惰性烘焙并缓存静态 {@link VertexBuffer}（供 3D 世界与第一人称手部 HDR 通道共用）。 */
   @Nullable
   public static VertexBuffer getOrBakeBladeVbo(WavefrontObject model, String target) {
      String key = System.identityHashCode(model) + ":" + target;
      VertexBuffer existing = STATIC_VBO_CACHE.get(key);
      if (existing != null) {
         return existing;
      }
      RenderSystem.assertOnRenderThread();
      MeshData mesh = null;
      BufferBuilder bakeBuilder = new BufferBuilder(BAKE_BYTE_BUFFER, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      try {
         boolean emitted = StellarisSlashBladeCompat.emitGroupTriangles(bakeBuilder, model, target);
         mesh = bakeBuilder.build();
         if (!emitted) {
            if (mesh != null) {
               mesh.close();
            }
            return null;
         }
      } catch (Throwable throwable) {
         try {
            MeshData stray = bakeBuilder.build();
            if (stray != null) {
               stray.close();
            }
         } catch (Throwable ignored) {
         }
         throw throwable;
      }
      if (mesh == null) {
         return null;
      }
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      vbo.bind();
      vbo.upload(mesh);
      VertexBuffer.unbind();
      STATIC_VBO_CACHE.put(key, vbo);
      return vbo;
   }

   /** 于 {@code EnginePipeline} Stage 2a 绑定的线性 {@code hdrGeo} 中以真加法执行 3D 刀身 >0.65 高能补绘。 */
   public static boolean flushIntoHdrGeo(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (count <= 0 || EngineShaders.bladeHdr == null) {
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      ShaderInstance cosmicHdr = EngineShaders.bladeHdr;
      ShaderInstance shellHdr = EngineShaders.bladeShellHdr;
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

         // 1. 刀身星海 >0.65 高能主星与窄刃脊 -> hdrGeo（同步绑定 64³ Noise3D 与 BladePhase）
         VertexBuffer bladeVbo = getOrBakeBladeVbo(e.model, e.target);
         if (bladeVbo != null) {
            cosmicHdr.setSampler("Sampler0", texId);
            cosmicHdr.setSampler("Sampler1", ctx.depthTex());
            cosmicHdr.setSampler("Sampler2", texId);
            cosmicHdr.setSampler("Sampler3", ctx.blackbodyTex());
            cosmicHdr.setSampler("Sampler4", ctx.blueNoiseTex());
            StellarisBladeRenderTypes.applyBladeUniforms(cosmicHdr, e.shaderMode, false, true, false, e.momentum);
            if (cosmicHdr.MODEL_VIEW_MATRIX != null) {
               cosmicHdr.MODEL_VIEW_MATRIX.set(e.viewSpaceModel);
            }
            if (cosmicHdr.PROJECTION_MATRIX != null) {
               cosmicHdr.PROJECTION_MATRIX.set(frame.projection);
            }
            bladeVbo.bind();
            cosmicHdr.apply();
            try {
               EnginePipeline.bindNoise3D(cosmicHdr.getId(), ctx.noise3dTex());
               bladeVbo.draw();
               drewAny = true;
            } finally {
               GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
               cosmicHdr.clear();
               VertexBuffer.unbind();
            }
         }

         // 2. 收紧后的 3D 极细星辉刃壳 -> hdrGeo（st_blade_shell_hdr 真 ONE, ONE 加法，低增益不糊白）
         if (e.includeShell && shellHdr != null) {
            StellarisBladeShellCache.ShellMesh shell = StellarisBladeShellCache.INSTANCE.getOrBuild3DShell(e.model, e.target, e.shellInflate);
            VertexBuffer vbo = shell.ensureVbo();
            if (vbo != null) {
               shellHdr.setSampler("Sampler0", texId);
               shellHdr.setSampler("Sampler1", ctx.depthTex());
               StellarisBladeRenderTypes.applyShellUniforms(shellHdr, 0, true, e.momentum);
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
