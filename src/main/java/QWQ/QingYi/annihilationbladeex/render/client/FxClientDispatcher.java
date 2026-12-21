package QWQ.QingYi.annihilationbladeex.render.client;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.render.client.core.FxInstance;
import QWQ.QingYi.annihilationbladeex.render.client.core.FxManager;
import QWQ.QingYi.annihilationbladeex.render.network.FxEventPacket;
import QWQ.QingYi.annihilationbladeex.render.network.FxSustainPacket;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineClientDispatcher;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.function.BiFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 旧版特效事件 → 客户端特效实例的动态工厂表。
 * <p>
 * 改由各武器模块在客户端初始化时通过 {@link #registerFactory(int, BiFunction)} 动态注册工厂，
 * 解除 {@code render.client} 公共底座对具体武器特效包的静态反向依赖。
 */
@OnlyIn(Dist.CLIENT)
public final class FxClientDispatcher {
   private static final Int2ObjectOpenHashMap<BiFunction<ClientLevel, FxEventPacket, FxInstance>> FACTORIES = new Int2ObjectOpenHashMap<>();

   private FxClientDispatcher() {
   }

   /** 动态注册旧版特效工厂（幂等覆盖，供 Phase 3 血狱/黑龙/萝莉等武器模块按需注册）。 */
   public static void registerFactory(int fxType, BiFunction<ClientLevel, FxEventPacket, FxInstance> factory) {
      if (factory != null) {
         FACTORIES.put(fxType, factory);
      }
   }

   public static void handle(FxEventPacket packet) {
      if (EngineClientDispatcher.handleEvent(packet)) {
         return;
      }
      FxInstance instance = create(packet);
      if (instance != null) {
         FxManager.add(instance);
      }
   }

   public static void handleSustain(FxSustainPacket packet) {
      if (packet == null) {
         return;
      }
      if (EngineClientDispatcher.handleSustain(packet)) {
         return;
      }
      ClientLevel level = Minecraft.getInstance().level;
      if (level == null) {
         return;
      }
      if (packet.event() != null && !packet.event().hasFinitePayload()) {
         AnnihilationBladeEX.LOGGER.warn("[AnnihilationBladeEX FX] Rejected sustain packet with non-finite geometry");
         return;
      }
      if ((packet.action() == FxSustainPacket.START
            || packet.action() == FxSustainPacket.UPDATE
            || packet.action() == FxSustainPacket.SYNC_AGE)
         && (packet.elapsed() < 0 || packet.duration() < 0)) {
         AnnihilationBladeEX.LOGGER.warn("[AnnihilationBladeEX FX] Rejected sustain packet with negative timing");
         return;
      }
      switch (packet.action()) {
         case FxSustainPacket.START -> {
            if (packet.event() == null) {
               return;
            }
            FxInstance instance = create(packet.event(), packet.elapsed());
            if (instance != null) {
               instance.bindSustained(packet.handle(), packet.elapsed(), packet.duration());
               FxManager.add(instance);
            }
         }
         case FxSustainPacket.UPDATE -> {
            FxInstance instance = FxManager.sustained(packet.handle());
            if (instance != null && packet.event() != null) {
               instance.onSustainedUpdate(level, packet.event());
            }
         }
         case FxSustainPacket.STOP -> {
            FxInstance instance = FxManager.sustained(packet.handle());
            if (instance != null) {
               instance.onSustainedStop();
            }
         }
         case FxSustainPacket.SYNC_AGE -> {
            // 遗留 FxInstance 不使用服务端快进语义，安全忽略以免刷未知动作日志
         }
         default -> AnnihilationBladeEX.LOGGER.warn("[AnnihilationBladeEX FX] Unknown sustain action {}", packet.action());
      }
   }

   private static FxInstance create(FxEventPacket packet) {
      return create(packet, 0);
   }

   private static FxInstance create(FxEventPacket packet, int initialAge) {
      if (packet == null || !packet.hasFinitePayload() || initialAge < 0) {
         AnnihilationBladeEX.LOGGER.warn("[AnnihilationBladeEX FX] Rejected event packet with invalid geometry or age");
         return null;
      }
      ClientLevel level = Minecraft.getInstance().level;
      if (level == null) {
         return null;
      }
      BiFunction<ClientLevel, FxEventPacket, FxInstance> factory = FACTORIES.get(packet.fxType());
      if (factory == null) {
         AnnihilationBladeEX.LOGGER.warn("[AnnihilationBladeEX FX] Unknown effect type {}", packet.fxType());
         return null;
      }
      FxInstance.setPendingInitialAge(initialAge);
      try {
         return factory.apply(level, packet);
      } finally {
         FxInstance.clearPendingInitialAge();
      }
   }
}
