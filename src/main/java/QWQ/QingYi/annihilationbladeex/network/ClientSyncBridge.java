package QWQ.QingYi.annihilationbladeex.network;

import java.util.function.BiConsumer;
import javax.annotation.Nullable;

/**
 * 服务端安全隔离的 S2C 按键状态同步桥接层。
 * <p>
 * 避免 S2C {@code CustomPacketPayload} 类在专用服务端直接引用 {@code @OnlyIn(Dist.CLIENT)} 的按键处理器类。
 * 客户端在 {@code FMLClientSetupEvent} 中注入真实回调。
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

   static void dispatchDankongBlinkSync(boolean enabled, boolean showMessage) {
      BiConsumer<Boolean, Boolean> handler = dankongBlinkSyncHandler;
      if (handler != null) {
         handler.accept(enabled, showMessage);
      }
   }

   static void dispatchCurvatureRuptureSync(boolean enabled, boolean showMessage) {
      BiConsumer<Boolean, Boolean> handler = curvatureRuptureSyncHandler;
      if (handler != null) {
         handler.accept(enabled, showMessage);
      }
   }
}
