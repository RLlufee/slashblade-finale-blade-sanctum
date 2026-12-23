package QWQ.QingYi.annihilationblade.render_engine.gl;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render_engine.EngineFrameCoordinator;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 光影包（现代 Iris / 旧版 Coderbot Iris / Oculus / OptiFine）兼容探测中心。
 * <p>
 * <ul>
 *   <li>双包名探测 {@code net.irisshaders.iris.api.v0.IrisApi} 与 {@code net.coderbot.iris.api.v0.IrisApi}，并兼容 OptiFine {@code net.optifine.shaders.Shaders.shaderPackLoaded}；</li>
 *   <li>{@link #shaderPackActive} 带 250ms 缓存，这样避免每渲染帧重复反射；</li>
 *   <li>{@link #shadowPass}、{@link #isOverridingShaders} 与 {@link #isIrisHandRendering} 使用 {@link MethodHandle} 无装箱实时查询
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class FxCompat {
   private static final String[] IRIS_API_CLASSES = new String[]{
      "net.irisshaders.iris.api.v0.IrisApi",
      "net.coderbot.iris.api.v0.IrisApi"
   };
   private static final String[] IRIS_MAIN_CLASSES = new String[]{
      "net.irisshaders.iris.Iris",
      "net.coderbot.iris.Iris"
   };
   private static final String[] IRIS_SHADER_PIPELINE_CLASSES = new String[]{
      "net.irisshaders.iris.pipeline.ShaderRenderingPipeline",
      "net.coderbot.iris.pipeline.ShaderRenderingPipeline"
   };
   private static final String[] IRIS_HAND_RENDERER_CLASSES = new String[]{
      "net.irisshaders.iris.pathways.HandRenderer",
      "net.coderbot.iris.pipeline.HandRenderer"
   };
   private static final long PACK_CACHE_NS = 250_000_000L;

   private static boolean resolved;
   private static boolean irisLoaded;
   private static boolean optifineLoaded;
   private static Object irisApi;
   private static MethodHandle shaderPackInUseHandle;
   private static MethodHandle renderingShadowPassHandle;
   private static Field optifineShaderPackField;

   // Iris/Oculus 实时管线与 HandRenderer 探测句柄（用于感知 MixinShaderInstance.iris$lockDepthColorState 生效区间）
   private static MethodHandle getPipelineManagerHandle;
   private static MethodHandle getPipelineNullableHandle;
   private static Class<?> shaderPipelineClass;
   private static MethodHandle shouldOverrideShadersHandle;
   private static Object handRendererInstance;
   private static MethodHandle handRendererIsActiveHandle;

   private static long lastPackQueryNs;
   private static boolean cachedPackActive;
   private static boolean packCacheValid;

   private FxCompat() {
   }

   private static synchronized void resolve() {
      if (resolved) {
         return;
      }
      resolved = true;
      MethodHandles.Lookup lookup = MethodHandles.publicLookup();
      ClassLoader loader = FxCompat.class.getClassLoader();

      for (int idx = 0; idx < IRIS_API_CLASSES.length; idx++) {
         String className = IRIS_API_CLASSES[idx];
         try {
            Class<?> apiClass = Class.forName(className, false, loader);
            Object instance = apiClass.getMethod("getInstance").invoke(null);
            if (instance != null) {
               Method inUseMethod = apiClass.getMethod("isShaderPackInUse");
               shaderPackInUseHandle = lookup.unreflect(inUseMethod);
               try {
                  Method shadowMethod = apiClass.getMethod("isRenderingShadowPass");
                  renderingShadowPassHandle = lookup.unreflect(shadowMethod);
               } catch (NoSuchMethodException ignored) {
                  renderingShadowPassHandle = null;
               }
               irisApi = instance;
               irisLoaded = true;
               resolveIrisInternals(lookup, loader, idx);
               Annihilationblade.LOGGER.info(
                  "[AnnihilationBlade FX] Iris/Oculus API detected ({}), shader-pack compatibility path enabled (overrideProbe={}, handProbe={}).",
                  className, shouldOverrideShadersHandle != null, handRendererIsActiveHandle != null
               );
               return;
            }
         } catch (Throwable ignored) {
         }
      }

      try {
         Class<?> optifineClass = Class.forName("net.optifine.shaders.Shaders", false, loader);
         optifineShaderPackField = optifineClass.getField("shaderPackLoaded");
         optifineLoaded = true;
         Annihilationblade.LOGGER.info("[AnnihilationBlade FX] OptiFine shader API detected.");
      } catch (Throwable ignored) {
         optifineShaderPackField = null;
      }
   }

   private static void resolveIrisInternals(MethodHandles.Lookup lookup, ClassLoader loader, int preferredIdx) {
      int[] order = (preferredIdx == 0) ? new int[]{0, 1} : new int[]{1, 0};
      for (int i : order) {
         if (shouldOverrideShadersHandle == null) {
            try {
               Class<?> irisCls = Class.forName(IRIS_MAIN_CLASSES[i], false, loader);
               Method getPm = irisCls.getMethod("getPipelineManager");
               Class<?> pmCls = getPm.getReturnType();
               Method getPipe = pmCls.getMethod("getPipelineNullable");
               Class<?> srpCls = Class.forName(IRIS_SHADER_PIPELINE_CLASSES[i], false, loader);
               Method shouldOv = srpCls.getMethod("shouldOverrideShaders");
               getPipelineManagerHandle = lookup.unreflect(getPm);
               getPipelineNullableHandle = lookup.unreflect(getPipe);
               shaderPipelineClass = srpCls;
               shouldOverrideShadersHandle = lookup.unreflect(shouldOv);
            } catch (Throwable ignored) {
               getPipelineManagerHandle = null;
               getPipelineNullableHandle = null;
               shaderPipelineClass = null;
               shouldOverrideShadersHandle = null;
            }
         }
         if (handRendererIsActiveHandle == null) {
            try {
               Class<?> hrCls = Class.forName(IRIS_HAND_RENDERER_CLASSES[i], false, loader);
               Field instField = hrCls.getField("INSTANCE");
               Object inst = instField.get(null);
               Method isActive = hrCls.getMethod("isActive");
               if (inst != null) {
                  handRendererInstance = inst;
                  handRendererIsActiveHandle = lookup.unreflect(isActive);
               }
            } catch (Throwable ignored) {
               handRendererInstance = null;
               handRendererIsActiveHandle = null;
            }
         }
      }
   }

   /** 是否检测到 Iris 或 Oculus（用于决定是否允许启用延迟手部重绘兼容）。 */
   public static boolean isIrisLoaded() {
      resolve();
      return irisLoaded;
   }

   /** 当前是否有光影包正在启用（250ms 缓存，热路径零反射开销）。 */
   public static boolean shaderPackActive() {
      resolve();
      if (!irisLoaded && !optifineLoaded) {
         return false;
      }
      long now = System.nanoTime();
      if (packCacheValid && now - lastPackQueryNs < PACK_CACHE_NS) {
         return cachedPackActive;
      }
      lastPackQueryNs = now;
      packCacheValid = true;
      boolean active = false;
      try {
         if (irisApi != null && shaderPackInUseHandle != null) {
            active = (boolean)shaderPackInUseHandle.invoke(irisApi);
         } else if (optifineShaderPackField != null) {
            active = optifineShaderPackField.getBoolean(null);
         }
      } catch (Throwable ignored) {
         active = false;
      }
      cachedPackActive = active;
      return active;
   }

   /** 当前是否正处于光影阴影 Pass（实时查询，不跨帧缓存，MethodHandle 零反射开销）。 */
   public static boolean shadowPass() {
      resolve();
      if (irisApi == null || renderingShadowPassHandle == null) {
         return false;
      }
      try {
         return (boolean)renderingShadowPassHandle.invoke(irisApi);
      } catch (Throwable ignored) {
         return false;
      }
   }

   /**
    * 当前是否正处于光影管线强制接管着色器阶段（Iris/Oculus 会通过 {@code MixinShaderInstance.iris$lockDepthColorState}
    * 对所有非 {@code ExtendedShader/FallbackShader} 的自定义 {@code ShaderInstance} 锁死 Color/Depth Mask 使其完全隐形）。
    * <p>
    * 实时无缓存查询，确保仅在 {@code LevelRenderer.renderLevel} 内部 GBuffer 阶段返回 {@code true}，
    * 在 {@code AFTER_LEVEL}、延迟手部重绘与 GUI 阶段严格返回 {@code false}。
    */
   public static boolean isOverridingShaders() {
      resolve();
      if (shouldOverrideShadersHandle != null && getPipelineManagerHandle != null && getPipelineNullableHandle != null) {
         try {
            Object pm = getPipelineManagerHandle.invoke();
            if (pm != null) {
               Object pipe = getPipelineNullableHandle.invoke(pm);
               if (pipe != null && shaderPipelineClass.isInstance(pipe)) {
                  return (boolean)shouldOverrideShadersHandle.invoke(pipe);
               }
            }
            return false;
         } catch (Throwable ignored) {
         }
      }
      return shaderPackActive() && EngineFrameCoordinator.isInLevelRender();
   }

   /** 当前是否正处于 Iris/Oculus 内部 {@code HandRenderer.renderSolid/renderTranslucent} 提前绘手上下文中。 */
   public static boolean isIrisHandRendering() {
      resolve();
      if (handRendererInstance == null || handRendererIsActiveHandle == null) {
         return false;
      }
      try {
         return (boolean)handRendererIsActiveHandle.invoke(handRendererInstance);
      } catch (Throwable ignored) {
         return false;
      }
   }
}
