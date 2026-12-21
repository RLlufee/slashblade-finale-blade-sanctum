package QWQ.QingYi.annihilationbladeex.render.network;

import java.util.function.Consumer;
import javax.annotation.Nullable;

/**
 * 网络包与客户端特效渲染调度器之间的回调解耦桥接层。
 * <p>
 * 专用服务端不会注册任何客户端处理器，彻底杜绝服务端误加载客户端渲染类；
 * 客户端渲染底座（Phase 2 {@code FxClientDispatcher}）在初始化时通过 {@link #registerHandlers} 注入真实分发逻辑。
 */
public final class FxClientBridge {
   @Nullable
   private static volatile Consumer<FxEventPacket> eventHandler;
   @Nullable
   private static volatile Consumer<FxSustainPacket> sustainHandler;

   private FxClientBridge() {
   }

   public static void registerHandlers(
      @Nullable Consumer<FxEventPacket> onEvent,
      @Nullable Consumer<FxSustainPacket> onSustain
   ) {
      eventHandler = onEvent;
      sustainHandler = onSustain;
   }

   static void dispatch(FxEventPacket packet) {
      Consumer<FxEventPacket> handler = eventHandler;
      if (handler != null) {
         handler.accept(packet);
      }
   }

   static void dispatchSustain(FxSustainPacket packet) {
      Consumer<FxSustainPacket> handler = sustainHandler;
      if (handler != null) {
         handler.accept(packet);
      }
   }
}
