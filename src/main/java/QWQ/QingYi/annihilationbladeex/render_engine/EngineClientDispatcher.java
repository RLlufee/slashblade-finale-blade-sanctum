package QWQ.QingYi.annihilationbladeex.render_engine;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 星穹引擎（Stellaris Engine）客户端网络特效事件分发中心（公共底座）。
 * <p>
 * 负责将服务端广播的 {@link FxEventPacket} 与 {@link FxSustainPacket} 中归属星穹引擎的
 * {@link FxTypes}{@code .STELLARIS_*} 编号路由至 {@link EngineManager}，
 * 完整支持池化单例吸收、一次性瞬发与持续句柄 {@code START / UPDATE / STOP} 生命周期，
 * 与旧版 {@code FxPipeline} 彻底隔离且沿用协议版本 {@code "17"}。
 */
@OnlyIn(Dist.CLIENT)
public final class EngineClientDispatcher {
   /** 池化单例吸收器表（接收事件包后自行复用现有池化实例或向 EngineManager 注册新实例）。 */
   private static final Int2ObjectOpenHashMap<BiConsumer<ClientLevel, EngineEventPacket>> POOLED_HANDLERS = new Int2ObjectOpenHashMap<>();
   /** 标准一次性 / 持续特效工厂表。 */
   private static final Int2ObjectOpenHashMap<BiFunction<ClientLevel, EngineEventPacket, EngineEffect>> FACTORIES = new Int2ObjectOpenHashMap<>();

   private EngineClientDispatcher() {
   }

   public static void registerPooledHandler(int fxType, BiConsumer<ClientLevel, EngineEventPacket> handler) {
      if (handler != null) {
         POOLED_HANDLERS.put(fxType, handler);
      }
   }

   public static void registerFactory(int fxType, BiFunction<ClientLevel, EngineEventPacket, EngineEffect> factory) {
      if (factory != null) {
         FACTORIES.put(fxType, factory);
      }
   }

   /** 判断给定特效类型编号是否已由星穹引擎接管分发。 */
   public static boolean handles(int fxType) {
      return POOLED_HANDLERS.containsKey(fxType) || FACTORIES.containsKey(fxType);
   }

   /** 分发一次性（或池化吸收型）特效事件包；返回 {@code true} 表示已由星穹引擎消费。 */
   public static boolean handleEvent(EngineEventPacket packet) {
      if (packet == null || !handles(packet.fxType())) {
         return false;
      }
      if (!packet.hasFinitePayload()) {
         AnnihilationBladeEX.LOGGER.warn("[Stellaris Engine] Rejected event packet type={} with non-finite geometry", packet.fxType());
         return true;
      }
      ClientLevel level = Minecraft.getInstance().level;
      if (level == null) {
         return true;
      }
      BiConsumer<ClientLevel, EngineEventPacket> pooled = POOLED_HANDLERS.get(packet.fxType());
      if (pooled != null) {
         pooled.accept(level, packet);
         return true;
      }
      BiFunction<ClientLevel, EngineEventPacket, EngineEffect> factory = FACTORIES.get(packet.fxType());
      if (factory != null) {
         EngineEffect effect = factory.apply(level, packet);
         if (effect != null) {
            EngineManager.add(effect);
         }
         return true;
      }
      return false;
   }

   /**
    * 分发持续同步特效包（{@code START / UPDATE / STOP}）；
    * 返回 {@code true} 表示该句柄或事件类型归属星穹引擎且已被消费。
    */
   public static boolean handleSustain(EngineSustainPacket packet) {
      if (packet == null) {
         return false;
      }
      boolean isStellarisStart = packet.action() == EngineSustainPacket.START
         && packet.event() != null
         && handles(packet.event().fxType());
      EngineEffect existing = EngineManager.sustained(packet.handle());
      if (!isStellarisStart && existing == null) {
         return false;
      }

      ClientLevel level = Minecraft.getInstance().level;
      if (level == null) {
         return true;
      }
      if (packet.event() != null && !packet.event().hasFinitePayload()) {
         AnnihilationBladeEX.LOGGER.warn("[Stellaris Engine] Rejected sustain packet handle={} with non-finite geometry", packet.handle());
         return true;
      }
      if ((packet.action() == EngineSustainPacket.START
            || packet.action() == EngineSustainPacket.UPDATE
            || packet.action() == EngineSustainPacket.SYNC_AGE)
         && (packet.elapsed() < 0 || packet.duration() < 0)) {
         AnnihilationBladeEX.LOGGER.warn("[Stellaris Engine] Rejected sustain packet handle={} with negative timing", packet.handle());
         return true;
      }

      switch (packet.action()) {
         case EngineSustainPacket.START -> {
            EngineEventPacket event = packet.event();
            if (event == null) {
               return true;
            }
            EngineEffect created = createFromFactory(level, event);
            if (created != null) {
               created.bindSustained(packet.handle(), packet.elapsed(), packet.duration());
               EngineManager.add(created);
            }
         }
         case EngineSustainPacket.UPDATE -> {
            if (existing != null && packet.event() != null) {
               existing.onSustainedUpdate(level, packet.event());
            }
         }
         case EngineSustainPacket.STOP -> {
            if (existing != null) {
               existing.onSustainedStop();
            }
         }
         case EngineSustainPacket.SYNC_AGE -> {
            if (existing != null) {
               existing.syncAgeFromServer(packet.elapsed(), packet.duration());
            }
         }
         default -> AnnihilationBladeEX.LOGGER.warn("[Stellaris Engine] Unknown sustain action {}", packet.action());
      }
      return true;
   }

   @Nullable
   private static EngineEffect createFromFactory(ClientLevel level, EngineEventPacket packet) {
      BiFunction<ClientLevel, EngineEventPacket, EngineEffect> factory = FACTORIES.get(packet.fxType());
      return factory == null ? null : factory.apply(level, packet);
   }
}
