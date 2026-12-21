package qwq.qingyi.annihilationblade.network;

import javax.annotation.Nullable;
import java.util.function.BiConsumer;

/**
 * 服务端安全隔离的 S2C 按键状态同步桥接层。
 * <p>
 * 客户端初始化时注入真实处理器，避免公共载荷层反向依赖客户端类。
 */
public final class ClientSyncBridge {
    @Nullable
    private static volatile BiConsumer<Boolean, Boolean> dankongBlinkSyncHandler;
    @Nullable
    private static volatile BiConsumer<Boolean, Boolean> curvatureRuptureSyncHandler;

    private ClientSyncBridge() {
    }

    public static void registerHandlers(
            @Nullable BiConsumer<Boolean, Boolean> onDankongBlinkSync,
            @Nullable BiConsumer<Boolean, Boolean> onCurvatureRuptureSync
    ) {
        dankongBlinkSyncHandler = onDankongBlinkSync;
        curvatureRuptureSyncHandler = onCurvatureRuptureSync;
    }

    public static void dispatchDankongBlinkSync(boolean enabled, boolean showMessage) {
        BiConsumer<Boolean, Boolean> handler = dankongBlinkSyncHandler;
        if (handler != null) {
            handler.accept(enabled, showMessage);
        }
    }

    public static void dispatchCurvatureRuptureSync(boolean enabled, boolean showMessage) {
        BiConsumer<Boolean, Boolean> handler = curvatureRuptureSyncHandler;
        if (handler != null) {
            handler.accept(enabled, showMessage);
        }
    }
}
