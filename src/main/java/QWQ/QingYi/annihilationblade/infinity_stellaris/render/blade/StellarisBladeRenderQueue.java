package QWQ.QingYi.annihilationblade.infinity_stellaris.render.blade;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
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
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 3D 世界无尽星空刀身延迟本体（光影包兼容）与 HDR 泛光静态 VBO 队列（>0.65 高能阈值过滤 + 64³ Noise3D 绑定 + 共享静态 VBO）。
 * <p>
 * <ul>
 *   <li>在 Iris/Oculus 光影包激活期间，将 GBuffer 中会被 {@code DepthColorStorage.disableDepthColor()} 吞掉的 3D 世界刀体（掉落物 / 刀挂台 / 第三人称）
 *       延迟至 {@code AFTER_LEVEL} 的 {@code EngineTargets.body} 完整绘制（带共享 24-bit D24 硬件深度自遮挡 + R32F 世界深度裁剪 + 真实世界光照）；</li>
 *   <li>使用独立声明 {@code ONE, ONE} 加法混合的 {@code st_blade_hdr} 与 {@code st_blade_shell_hdr}，在片元中仅放行 {@code > 0.65}
 *       的高能主星核心、窄刃脊、拔刀星波与护手星金节点，彻底杜绝将整片刀面盲目灌入 Bloom 烧白；</li>
 *   <li>按 {@code (model, target)} 惰性缓存静态 {@link VertexBuffer} 并公开 {@link #getOrBakeBladeVbo} 供第一人称独立手部 HDR 管线零冗余复用。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisBladeRenderQueue {
   private static final int MAX_CAPTURES_PER_FRAME = 64;

   private static final class Entry {
      final Matrix4f viewSpaceModel = new Matrix4f();
      final Matrix4f projection = new Matrix4f();
      WavefrontObject model;
      String target;
      ResourceLocation texture;
      int shaderMode;
      float momentum;
      boolean includeShell;
      float shellInflate;
      boolean deferredBody;
      int packedLight;
   }

   private static final List<Entry> POOL = new ArrayList<>(MAX_CAPTURES_PER_FRAME);
   private static int count;
   private static int deferredBodyCount;
   private static final Map<String, VertexBuffer> STATIC_VBO_CACHE = new HashMap<>();
   /** 持久化复用的离堆顶点构建器，杜绝短命 BufferBuilder 被 GC 触发 ModernFix 泄漏警告。 */
   private static final BufferBuilder BAKE_BUILDER = new BufferBuilder(65536);

   private StellarisBladeRenderQueue() {
   }

   public static void beginWorldFrame() {
      count = 0;
      deferredBodyCount = 0;
   }

   public static boolean hasPending() {
      return count > 0;
   }

   public static boolean hasPendingDeferredBody() {
      return deferredBodyCount > 0;
   }

   public static boolean canEnqueue() {
      return count < MAX_CAPTURES_PER_FRAME;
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
      enqueue(currentPose, RenderSystem.getProjectionMatrix(), model, target, texture, shaderMode, momentum, includeShell, shellInflate, false, LightTexture.FULL_BRIGHT);
   }

   public static void enqueue(
      Matrix4f currentPose,
      @Nullable Matrix4f projection,
      WavefrontObject model,
      String target,
      ResourceLocation texture,
      int shaderMode,
      float momentum,
      boolean includeShell,
      float shellInflate,
      boolean deferredBody,
      int packedLight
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
      e.viewSpaceModel.set(RenderSystem.getModelViewMatrix()).mul(currentPose);
      if (projection != null) {
         e.projection.set(projection);
      } else {
         e.projection.identity();
      }
      e.model = model;
      e.target = target;
      e.texture = texture;
      e.shaderMode = shaderMode;
      e.momentum = momentum;
      e.includeShell = includeShell;
      e.shellInflate = shellInflate;
      e.deferredBody = deferredBody;
      e.packedLight = packedLight;
      count++;
      if (deferredBody) {
         deferredBodyCount++;
      }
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
      BufferBuilder.RenderedBuffer rb = null;
      BAKE_BUILDER.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      try {
         boolean emitted = StellarisSlashBladeCompat.emitGroupTriangles(BAKE_BUILDER, model, target);
         rb = BAKE_BUILDER.endOrDiscardIfEmpty();
         if (!emitted) {
            if (rb != null) {
               rb.release();
            }
            return null;
         }
      } catch (Throwable throwable) {
         if (BAKE_BUILDER.building()) {
            BufferBuilder.RenderedBuffer stray = BAKE_BUILDER.endOrDiscardIfEmpty();
            if (stray != null) {
               stray.release();
            }
         }
         throw throwable;
      }
      if (rb == null) {
         return null;
      }
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      vbo.bind();
      vbo.upload(rb);
      VertexBuffer.unbind();
      STATIC_VBO_CACHE.put(key, vbo);
      return vbo;
   }

   /**
    * 在 Stage 2a 绑定的线性 {@code EngineTargets.body}（带共享 D24 硬件深度）中完整补绘光影包下被拦截的 3D 世界无尽星空刀体与发光护手。
    */
   public static boolean flushDeferredBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (deferredBodyCount <= 0 || count <= 0 || !EngineShaders.bladeCosmicReady()) {
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      ShaderInstance bodyShader = EngineShaders.bladeCosmic;
      ShaderInstance lumShader = EngineShaders.bladeLuminous;
      if (bodyShader == null && lumShader == null) {
         return false;
      }

      int lightmapTexId = resolveLightmapTextureId(mc);
      boolean hasGeoDepth = ctx.hasGeoDepth();
      boolean drewAny = false;

      // 第 1 趟：不透明刀身 / 刀鞘 / 展示件（写共享 D24 深度 + 背面剔除 + 线性预乘 Alpha）
      if (bodyShader != null) {
         for (int i = 0; i < count; i++) {
            Entry e = POOL.get(i);
            if (!e.deferredBody || e.shaderMode == 1) {
               continue;
            }
            if (isBeyondCullDist(e, 160.0F)) {
               continue;
            }
            VertexBuffer bladeVbo = getOrBakeBladeVbo(e.model, e.target);
            if (bladeVbo == null) {
               continue;
            }
            int texId = mc.getTextureManager().getTexture(e.texture).getId();
            bodyShader.setSampler("Sampler0", texId);
            bodyShader.setSampler("Sampler1", ctx.depthTex());
            bodyShader.setSampler("Sampler2", lightmapTexId > 0 ? lightmapTexId : texId);
            bodyShader.setSampler("Sampler3", ctx.blackbodyTex());
            bodyShader.setSampler("Sampler4", ctx.blueNoiseTex());
            StellarisBladeRenderTypes.applyBladeUniforms(
               bodyShader, e.shaderMode, false, 2, false, e.momentum, e.packedLight, lightmapTexId > 0
            );
            if (bodyShader.COLOR_MODULATOR != null) {
               bodyShader.COLOR_MODULATOR.set(1.0F, 1.0F, 1.0F, 1.0F);
            }
            if (bodyShader.MODEL_VIEW_MATRIX != null) {
               bodyShader.MODEL_VIEW_MATRIX.set(e.viewSpaceModel);
            }
            if (bodyShader.PROJECTION_MATRIX != null) {
               bodyShader.PROJECTION_MATRIX.set(resolveProjection(e, frame));
            }
            bladeVbo.bind();
            bodyShader.apply();
            try {
               RenderSystem.enableBlend();
               RenderSystem.blendFuncSeparate(
                  GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                  GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
               );
               RenderSystem.enableCull();
               if (hasGeoDepth) {
                  RenderSystem.enableDepthTest();
                  GL11.glDepthFunc(GL11.GL_LEQUAL);
                  RenderSystem.depthMask(true);
               } else {
                  RenderSystem.disableDepthTest();
                  RenderSystem.depthMask(false);
               }
               EnginePipeline.bindNoise3D(bodyShader.getId(), ctx.noise3dTex());
               bladeVbo.draw();
               drewAny = true;
            } finally {
               GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
               bodyShader.clear();
               VertexBuffer.unbind();
            }
         }
      }

      // 第 2 趟：blade_luminous 护手法阵环与流光膜（读取共享 D24 自遮挡，线性加法写入 RGB 且保护背后 Alpha）
      if (lumShader != null) {
         for (int i = 0; i < count; i++) {
            Entry e = POOL.get(i);
            if (!e.deferredBody || e.shaderMode != 1) {
               continue;
            }
            if (isBeyondCullDist(e, 160.0F)) {
               continue;
            }
            VertexBuffer bladeVbo = getOrBakeBladeVbo(e.model, e.target);
            if (bladeVbo == null) {
               continue;
            }
            int texId = mc.getTextureManager().getTexture(e.texture).getId();
            lumShader.setSampler("Sampler0", texId);
            lumShader.setSampler("Sampler1", ctx.depthTex());
            lumShader.setSampler("Sampler2", texId);
            lumShader.setSampler("Sampler3", ctx.blackbodyTex());
            lumShader.setSampler("Sampler4", ctx.blueNoiseTex());
            StellarisBladeRenderTypes.applyBladeUniforms(
               lumShader, e.shaderMode, false, 2, false, e.momentum, LightTexture.FULL_BRIGHT, false
            );
            if (lumShader.COLOR_MODULATOR != null) {
               lumShader.COLOR_MODULATOR.set(1.0F, 1.0F, 1.0F, 1.0F);
            }
            if (lumShader.MODEL_VIEW_MATRIX != null) {
               lumShader.MODEL_VIEW_MATRIX.set(e.viewSpaceModel);
            }
            if (lumShader.PROJECTION_MATRIX != null) {
               lumShader.PROJECTION_MATRIX.set(resolveProjection(e, frame));
            }
            bladeVbo.bind();
            lumShader.apply();
            try {
               RenderSystem.enableBlend();
               RenderSystem.blendFuncSeparate(
                  GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE,
                  GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE
               );
               RenderSystem.disableCull();
               RenderSystem.depthMask(false);
               if (hasGeoDepth) {
                  RenderSystem.enableDepthTest();
                  GL11.glDepthFunc(GL11.GL_LEQUAL);
               } else {
                  RenderSystem.disableDepthTest();
               }
               EnginePipeline.bindNoise3D(lumShader.getId(), ctx.noise3dTex());
               bladeVbo.draw();
               drewAny = true;
            } finally {
               GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
               lumShader.clear();
               VertexBuffer.unbind();
            }
         }
      }

      RenderSystem.depthMask(false);
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      return drewAny;
   }

   /** 于 {@code EnginePipeline} Stage 2a 绑定的线性 {@code hdrGeo} 中以真加法执行 3D 刀身 >0.65 高能补绘。 */
   public static boolean flushIntoHdrGeo(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (count <= 0 || EngineShaders.bladeHdr == null) {
         count = 0;
         deferredBodyCount = 0;
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      ShaderInstance cosmicHdr = EngineShaders.bladeHdr;
      ShaderInstance shellHdr = EngineShaders.bladeShellHdr;
      boolean hasGeoDepth = ctx.hasGeoDepth();
      boolean drewAny = false;

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);

      try {
         for (int i = 0; i < count; i++) {
            Entry e = POOL.get(i);
            if (isBeyondCullDist(e, 96.0F)) {
               continue;
            }

            int texId = mc.getTextureManager().getTexture(e.texture).getId();
            Matrix4f proj = resolveProjection(e, frame);
            boolean useSharedGeoDepth = e.deferredBody && hasGeoDepth;

            // 1. 刀身星海 >0.65 高能主星与窄刃脊 -> hdrGeo（同步绑定 64³ Noise3D 与 BladePhase）
            VertexBuffer bladeVbo = getOrBakeBladeVbo(e.model, e.target);
            if (bladeVbo != null) {
               cosmicHdr.setSampler("Sampler0", texId);
               cosmicHdr.setSampler("Sampler1", ctx.depthTex());
               cosmicHdr.setSampler("Sampler2", texId);
               cosmicHdr.setSampler("Sampler3", ctx.blackbodyTex());
               cosmicHdr.setSampler("Sampler4", ctx.blueNoiseTex());
               StellarisBladeRenderTypes.applyBladeUniforms(cosmicHdr, e.shaderMode, false, true, false, e.momentum);
               if (e.deferredBody) {
                  cosmicHdr.safeGetUniform("BladeLight").set(1.0F, 1.0F, 0.0F, 1.0F);
               }
               if (cosmicHdr.COLOR_MODULATOR != null) {
                  cosmicHdr.COLOR_MODULATOR.set(1.0F, 1.0F, 1.0F, 1.0F);
               }
               if (cosmicHdr.MODEL_VIEW_MATRIX != null) {
                  cosmicHdr.MODEL_VIEW_MATRIX.set(e.viewSpaceModel);
               }
               if (cosmicHdr.PROJECTION_MATRIX != null) {
                  cosmicHdr.PROJECTION_MATRIX.set(proj);
               }
               bladeVbo.bind();
               cosmicHdr.apply();
               try {
                  RenderSystem.enableBlend();
                  RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
                  RenderSystem.disableCull();
                  RenderSystem.depthMask(false);
                  if (useSharedGeoDepth) {
                     RenderSystem.enableDepthTest();
                     GL11.glDepthFunc(GL11.GL_LEQUAL);
                     GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
                     GL11.glPolygonOffset(-0.5F, -1.0F);
                  } else {
                     RenderSystem.disableDepthTest();
                  }
                  EnginePipeline.bindNoise3D(cosmicHdr.getId(), ctx.noise3dTex());
                  bladeVbo.draw();
                  drewAny = true;
               } finally {
                  if (useSharedGeoDepth) {
                     GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
                     GL11.glPolygonOffset(0.0F, 0.0F);
                     RenderSystem.disableDepthTest();
                  }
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
                  StellarisBladeRenderTypes.applyShellUniforms(shellHdr, 0, true, e.momentum, e.deferredBody);
                  if (shellHdr.MODEL_VIEW_MATRIX != null) {
                     shellHdr.MODEL_VIEW_MATRIX.set(e.viewSpaceModel);
                  }
                  if (shellHdr.PROJECTION_MATRIX != null) {
                     shellHdr.PROJECTION_MATRIX.set(proj);
                  }
                  vbo.bind();
                  shellHdr.apply();
                  try {
                     RenderSystem.enableBlend();
                     RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
                     RenderSystem.disableCull();
                     RenderSystem.depthMask(false);
                     if (useSharedGeoDepth) {
                        RenderSystem.enableDepthTest();
                        GL11.glDepthFunc(GL11.GL_LEQUAL);
                     } else {
                        RenderSystem.disableDepthTest();
                     }
                     vbo.draw();
                     drewAny = true;
                  } finally {
                     if (useSharedGeoDepth) {
                        RenderSystem.disableDepthTest();
                     }
                     shellHdr.clear();
                     VertexBuffer.unbind();
                  }
               }
            }
         }
      } finally {
         count = 0;
         deferredBodyCount = 0;
      }
      return drewAny;
   }

   private static boolean isBeyondCullDist(Entry e, float maxDist) {
      float tx = e.viewSpaceModel.m30();
      float ty = e.viewSpaceModel.m31();
      float tz = e.viewSpaceModel.m32();
      return (tx * tx + ty * ty + tz * tz) > (maxDist * maxDist);
   }

   private static Matrix4f resolveProjection(Entry e, FxFrame frame) {
      return Math.abs(e.projection.m11()) > 1.0E-4F ? e.projection : frame.projection;
   }

   private static int resolveLightmapTextureId(Minecraft mc) {
      if (mc.gameRenderer == null) {
         return 0;
      }
      int prevTex2 = RenderSystem.getShaderTexture(2);
      mc.gameRenderer.lightTexture().turnOnLightLayer();
      int lmTex = RenderSystem.getShaderTexture(2);
      RenderSystem.setShaderTexture(2, prevTex2);
      return lmTex;
   }
}
