package qwq.qingyi.annihilationblade.render_engine.gl;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;

/**
 * 光影包（Iris 1.11.4+ / 旧版 Coderbot Iris / OptiFine）零硬依赖兼容探测中心（26.1.2 增强版）。
 * <p>
 * <ul>
 *   <li>支持双包名探测 {@code IrisApi} 与 250ms 缓存热路径查询 {@link #shaderPackActive()}；</li>
 *   <li>{@link #shadowPass()} 与 {@link #isIrisReverseZ()} 均使用 {@link MethodHandle} 零反射实时查询；</li>
 *   <li>{@link #isReverseZ()} 联合探测 {@code GpuDevice#isZZeroToOne()} 与 Iris 1.11.4 {@code isReverseZDuringShaders()}，
 *       供 Phase 3 深度重建与线性深度采样自适应正/反向 Z 缓冲。</li>
 * </ul>
 */
public final class FxCompat {
    private static final String[] IRIS_API_CLASSES = new String[]{
            "net.irisshaders.iris.api.v0.IrisApi",
            "net.coderbot.iris.api.v0.IrisApi"
    };
    private static final long PACK_CACHE_NS = 250_000_000L;

    private static boolean resolved;
    private static boolean irisLoaded;
    private static boolean optifineLoaded;
    private static Object irisApi;
    private static MethodHandle shaderPackInUseHandle;
    private static MethodHandle renderingShadowPassHandle;
    private static MethodHandle reverseZHandle;
    private static Field optifineShaderPackField;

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

        for (String className : IRIS_API_CLASSES) {
            try {
                Class<?> apiClass = Class.forName(className, false, FxCompat.class.getClassLoader());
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
                    try {
                        Method revZMethod = apiClass.getMethod("isReverseZDuringShaders");
                        reverseZHandle = lookup.unreflect(revZMethod);
                    } catch (NoSuchMethodException ignored) {
                        reverseZHandle = null;
                    }
                    irisApi = instance;
                    irisLoaded = true;
                    AnnihilationBladeex.LOGGER.info(
                            "[AnnihilationBlade FX] Iris API detected ({}, reverseZApi={}), shader-pack compatibility path enabled.",
                            className, reverseZHandle != null
                    );
                    return;
                }
            } catch (Throwable ignored) {
            }
        }

        try {
            Class<?> optifineClass = Class.forName("net.optifine.shaders.Shaders", false, FxCompat.class.getClassLoader());
            optifineShaderPackField = optifineClass.getField("shaderPackLoaded");
            optifineLoaded = true;
            AnnihilationBladeex.LOGGER.info("[AnnihilationBlade FX] OptiFine shader API detected.");
        } catch (Throwable ignored) {
            optifineShaderPackField = null;
        }
    }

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
                active = (boolean) shaderPackInUseHandle.invoke(irisApi);
            } else if (optifineShaderPackField != null) {
                active = optifineShaderPackField.getBoolean(null);
            }
        } catch (Throwable ignored) {
            active = false;
        }
        cachedPackActive = active;
        return active;
    }

    /** 当前是否正处于光影阴影 Pass（实时查询，不跨帧缓存）。 */
    public static boolean shadowPass() {
        resolve();
        if (irisApi == null || renderingShadowPassHandle == null) {
            return false;
        }
        try {
            return (boolean) renderingShadowPassHandle.invoke(irisApi);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 查询 Iris 1.11.4+ 当前光影管线是否使用反向 Z 深度缓冲。 */
    public static boolean isIrisReverseZ() {
        resolve();
        if (irisApi == null || reverseZHandle == null) {
            return false;
        }
        try {
            return (boolean) reverseZHandle.invoke(irisApi);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 综合判断当前主深度缓冲是否处于 0..1 反向深度空间。 */
    public static boolean isReverseZ() {
        return EngineGlBackend.isZZeroToOne() || (shaderPackActive() && isIrisReverseZ());
    }
}
