package QWQ.QingYi.annihilationblade.network;

import QWQ.QingYi.annihilationblade.common.SpecialEffectSupport;
import QWQ.QingYi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions;
import QWQ.QingYi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import QWQ.QingYi.annihilationblade.nightfall_dragon.logic.NightfallDragonFinalFormLogic;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent.Context;

/**
 * C2S 魔龙夜陨 Z 键三形态切换请求包。
 * <p>
 * 服务端强制施加 10 tick（0.5s）切换防抖冷却，切态时原子释放旧态活跃会话，
 * 随后向周围 64 格内客户端广播 {@link NightfallAscensionPacket} 触发形态切换演出。
 */
public record NightfallDragonModeSwitchPacket() {
   private static final long SWITCH_COOLDOWN_TICKS = 10L;
   private static final int COMBAT_HURT_WINDOW_TICKS = 40;
   private static final double COMBAT_SCAN_RADIUS = 12.0D;
   private static final Map<UUID, Long> LAST_SWITCH_TICK = new HashMap<>();

   public static void encode(NightfallDragonModeSwitchPacket packet, FriendlyByteBuf buffer) {
   }

   public static NightfallDragonModeSwitchPacket decode(FriendlyByteBuf buffer) {
      return new NightfallDragonModeSwitchPacket();
   }

   public static void handle(NightfallDragonModeSwitchPacket packet, Supplier<Context> context) {
      Context ctx = context.get();
      ctx.enqueueWork(() -> {
         ServerPlayer player = ctx.getSender();
         if (player == null || !NightfallDragonItemSupport.isHoldingNightfallDragon(player)) {
            return;
         }

         long now = player.serverLevel().getGameTime();
         UUID playerId = player.getUUID();
         Long last = LAST_SWITCH_TICK.get(playerId);
         if (last != null && now >= last && (now - last) < SWITCH_COOLDOWN_TICKS) {
            return;
         }
         LAST_SWITCH_TICK.put(playerId, now);

         ItemStack stack = NightfallDragonItemSupport.heldNightfallDragon(player);
         String fromForm = NightfallDragonDefinitions.getForm(stack);
         NightfallDragonFinalFormLogic.onFormSwitched(player);
         String toForm = NightfallDragonDefinitions.toggleForm(stack);
         boolean fastPace = isInActiveCombat(player);
         ModNetwork.sendNightfallAscension(player, fromForm, toForm, fastPace);
      });
      ctx.setPacketHandled(true);
   }

   private static boolean isInActiveCombat(ServerPlayer player) {
      int lastHurt = player.getLastHurtByMobTimestamp();
      if (lastHurt > 0 && player.tickCount >= lastHurt && (player.tickCount - lastHurt) <= COMBAT_HURT_WINDOW_TICKS) {
         return true;
      }
      return !SpecialEffectSupport.radialTargets(player.serverLevel(), player, player.position(), COMBAT_SCAN_RADIUS).isEmpty();
   }

   public static void clearPlayer(UUID playerId) {
      LAST_SWITCH_TICK.remove(playerId);
   }

   public static void clearAll() {
      LAST_SWITCH_TICK.clear();
   }
}
