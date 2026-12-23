package QWQ.QingYi.annihilationblade.annihilation_blade.render.blade;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.gl.SlashBladeRenderCompat;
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
 * 3D 世界湮灭之刃延迟本体（光影包兼容）与 HDR 泛光静态 VBO 队列（>0.65 高能门控 + 64³ Noise3D 绑定 + 共享静态 VBO）。
 * <p>
 * <ul>
 *   <li>按 {@code (model, target)} 惰性烘焙静态 {@link VertexBuffer}，供 3D 世界本体、{@code hdrGeo} 与第一人称 {@code HandPostPass} 共享零冗余绘制；</li>
 *   <li>在 Iris/Oculus 光影包激活期间，GBuffer 阶段非 Iris 自定义 {@code ShaderInstance} 会被 {@code DepthColorStorage.disableDepthColor()} 锁死隐形；
 *       本队列将 3D 世界刀体（掉落物 / 刀挂台 / 第三人称）安全延迟至 {@code AFTER_LEVEL} 的 {@code EngineTargets.body}，
 *       依托共享 24-bit 硬件深度自遮挡 + R32F 世界深度裁剪 + 真实世界光照图 100% 完整还原自定义星渊材质。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusBladeRenderQueue {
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
   private static final BufferBuilder BAKE_BUILDER = new BufferBuilder(65536);

   private TerminusBladeRenderQueue() {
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

   /** 按 {@code (model, target)} 惰性烘焙并缓存静态 {@link VertexBuffer}（供 3D 世界与第一人称手部 HDR 共用）。 */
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
         boolean emitted = SlashBladeRenderCompat.emitGroupTriangles(BAKE_BUILDER, model, target);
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
      try {
         vbo.bind();
         vbo.upload(rb);
      } finally {
         VertexBuffer.unbind();
      }
      STATIC_VBO_CACHE.put(key, vbo);
      return vbo;
   }

   /**
    * 在 Stage 2a 绑定的线性 {@code EngineTargets.body}（带共享 D24 硬件深度）中完整补绘光影包下被拦截的 3D 世界刀体本体与发光层。
    * <p>
    * 两趟执行：第 1 趟绘制不透明刀身/刀鞘/刀柄写入共享 D24 深度与线性预乘色彩；第 2 趟开启 {@code GL_LEQUAL} 硬件深度测试叠加绘制 {@code blade_luminous}（护手双大环/能翼/奇点球/光膜），
    * 保证世界方块深度精确裁剪与刀体自身 3D 前后穿插自遮挡完全无穿帮。注意本方法不清空队列，留待紧随其后的 {@link #flushIntoHdrGeo} 复用。
    */
   public static boolean flushDeferredBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (deferredBodyCount <= 0 || count <= 0 || !TerminusShaders.bladeReady()) {
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      ShaderInstance bodyShader = TerminusShaders.bladeVoid;
      ShaderInstance lumShader = TerminusShaders.bladeLuminous;
      if (bodyShader == null && lumShader == null) {
         return false;
      }

      int lightmapTexId = resolveLightmapTextureId(mc);
      boolean hasGeoDepth = ctx.hasGeoDepth();
      boolean drewAny = false;

      // 第 1 趟：不透明刀身 / 刀鞘 / 刀柄 / 展示件（写共享 D24 深度 + 背面剔除 + 线性预乘 Alpha）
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
            TerminusBladeRenderTypes.applyBladeUniforms(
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

      // 第 2 趟：blade_luminous 半透明发光件（读取共享 D24 被刀身/刀鞘精确遮挡后半圈，线性加法写入 RGB 且保护背后 Alpha）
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
            TerminusBladeRenderTypes.applyBladeUniforms(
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

   /** 在 Stage 2a 线性 {@code hdrGeo} 中以真加法执行 3D 世界刀体 >0.65 高能补绘。 */
   public static boolean flushIntoHdrGeo(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (count <= 0 || !TerminusShaders.bladeReady()) {
         count = 0;
         deferredBodyCount = 0;
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      ShaderInstance bodyHdr = TerminusShaders.bladeHdr;
      ShaderInstance lumHdr = TerminusShaders.bladeLuminousHdr;
      ShaderInstance shellHdr = TerminusShaders.bladeShellHdr;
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
                  if (e.deferredBody) {
                     shader.safeGetUniform("BladeLight").set(1.0F, 1.0F, 0.0F, 1.0F);
                  }
                  if (shader.COLOR_MODULATOR != null) {
                     shader.COLOR_MODULATOR.set(1.0F, 1.0F, 1.0F, 1.0F);
                  }
                  if (shader.MODEL_VIEW_MATRIX != null) {
                     shader.MODEL_VIEW_MATRIX.set(e.viewSpaceModel);
                  }
                  if (shader.PROJECTION_MATRIX != null) {
                     shader.PROJECTION_MATRIX.set(proj);
                  }
                  bladeVbo.bind();
                  shader.apply();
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
                     EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
                     bladeVbo.draw();
                     drewAny = true;
                  } finally {
                     if (useSharedGeoDepth) {
                        GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
                        GL11.glPolygonOffset(0.0F, 0.0F);
                        RenderSystem.disableDepthTest();
                     }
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
                  TerminusBladeRenderTypes.applyShellUniforms(shellHdr, 0, true, e.momentum, e.deferredBody);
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
