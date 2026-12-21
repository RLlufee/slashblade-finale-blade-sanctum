package qwq.qingyi.annihilationblade.render_engine.gl;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;

/**
 * ImmediatelyFast（1.15.4+26.1 Fabric）零硬依赖兼容桥接层。
 * <p>
 * MC 26.1.2 切换至 Retained-Mode {@code GuiRenderer} 后，ImmediatelyFast 1.15.4 已移除旧版
 * {@code BatchingBuffers} HUD 批处理，改为通过 {@code avoid_redundant_framebuffer_switching} 跳过
 * {@code GlCommandEncoder#finishRenderPass} 的 FBO 解绑；本类既保留对旧式 {@code BatchingBuffers}
 * 的可选探针，也向 {@link GlGuard} 标明 ImmediatelyFast 存在，确保所有 FBO 切换均经由
 * {@code GlStateManager._glBindFramebuffer} 维持状态一致。
 */
public final class ImmediatelyFastCompat {
    private static boolean resolved;
    private static boolean modLoaded;
    private static boolean hudBatchingAvailable;
    private static MethodHandle isHudBatchingHandle;
    private static MethodHandle tryForceDrawHudBuffersHandle;

    private ImmediatelyFastCompat() {
    }

    private static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            modLoaded = FabricLoader.getInstance().isModLoaded("immediatelyfast");
            if (!modLoaded) {
                return;
            }
            try {
                Class<?> cls = Class.forName(
                        "net.raphimc.immediatelyfast.feature.batching.BatchingBuffers",
                        false,
                        ImmediatelyFastCompat.class.getClassLoader()
                );
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                isHudBatchingHandle = lookup.findStatic(cls, "isHudBatching", MethodType.methodType(boolean.class));
                tryForceDrawHudBuffersHandle = lookup.findStatic(cls, "tryForceDrawHudBuffers", MethodType.methodType(void.class));
                hudBatchingAvailable = true;
            } catch (ClassNotFoundException | NoSuchMethodException ignored) {
                // ImmediatelyFast 1.15.4+26.1 已移除 BatchingBuffers，属正常预期
                hudBatchingAvailable = false;
            }
            AnnihilationBladeex.LOGGER.info(
                    "[AnnihilationBlade FX] ImmediatelyFast detected (legacyHudBatching={}, fboSyncGuarded=true).",
                    hudBatchingAvailable
            );
        } catch (Throwable ignored) {
            hudBatchingAvailable = false;
        }
    }

    public static boolean isLoaded() {
        resolve();
        return modLoaded;
    }

    public static boolean isAvailable() {
        resolve();
        return hudBatchingAvailable;
    }

    /** 若存在旧式 HUD 批处理缓冲则立即冲刷；26.1.2 Retained-Mode 下为零开销安全空操作。 */
    public static void flushHudBatchingIfActive() {
        resolve();
        if (!hudBatchingAvailable || isHudBatchingHandle == null || tryForceDrawHudBuffersHandle == null) {
            return;
        }
        try {
            boolean active = (boolean) isHudBatchingHandle.invokeExact();
            if (active) {
                tryForceDrawHudBuffersHandle.invokeExact();
            }
        } catch (Throwable ignored) {
        }
    }
}
