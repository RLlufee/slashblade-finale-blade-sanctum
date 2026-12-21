package qwq.qingyi.annihilationblade.common;

import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 全局跨刀共享飞行权限（{@code mayfly}）引用计数管理器（Fabric 26.1.2）。
 * <p>
 * 供「湮灭之刃」「无尽星空」「萝莉之刃」「魔龙夜陨」等赋予生存飞行的武器共享使用：
 * <ul>
 *   <li>按武器来源 {@code token} 维护引用集合，仅当所有武器持锁归零时才撤销本模组赋予的飞行；</li>
 *   <li>仅当首次由本模组开启飞行时标记 {@code grantedByMod = true}，避免剥夺创造模式或其他飞行模组的权限；</li>
 *   <li>跨维度时不主动清零 {@code mayfly}，避免过传送门瞬间高空坠落。</li>
 * </ul>
 */
public final class BladeFlightManager {
    private static final Map<UUID, FlightEntry> ENTRIES = new HashMap<>();

    private BladeFlightManager() {
    }

    public static void register() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ENTRIES.remove(handler.getPlayer().getUUID()));
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> ENTRIES.remove(newPlayer.getUUID()));
        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> ENTRIES.remove(newPlayer.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ENTRIES.clear());
    }

    /** 幂等同步指定武器对玩家的飞行持锁状态。 */
    public static void syncToken(Player player, String token, boolean active) {
        if (player == null || token == null || player.level().isClientSide()) {
            return;
        }
        if (active) {
            acquire(player, token);
        } else {
            release(player, token);
        }
    }

    public static void acquire(Player player, String token) {
        if (player == null || token == null || player.level().isClientSide()) {
            return;
        }
        UUID id = player.getUUID();
        FlightEntry entry = ENTRIES.computeIfAbsent(id, ignored -> new FlightEntry());
        entry.tokens.add(token);

        if (!player.isCreative() && !player.isSpectator() && !player.getAbilities().mayfly) {
            player.getAbilities().mayfly = true;
            entry.grantedByMod = true;
            player.onUpdateAbilities();
        }
    }

    public static void release(Player player, String token) {
        if (player == null || token == null || player.level().isClientSide()) {
            return;
        }
        UUID id = player.getUUID();
        FlightEntry entry = ENTRIES.get(id);
        if (entry == null || !entry.tokens.remove(token)) {
            return;
        }
        if (!entry.tokens.isEmpty()) {
            return;
        }

        ENTRIES.remove(id);
        if (entry.grantedByMod && !player.isCreative() && !player.isSpectator()) {
            if (player.getAbilities().mayfly || player.getAbilities().flying) {
                player.getAbilities().mayfly = false;
                player.getAbilities().flying = false;
                player.onUpdateAbilities();
            }
        }
    }

    public static boolean hasAnyToken(UUID playerId) {
        FlightEntry entry = playerId == null ? null : ENTRIES.get(playerId);
        return entry != null && !entry.tokens.isEmpty();
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId != null) {
            ENTRIES.remove(playerId);
        }
    }

    private static final class FlightEntry {
        final Set<String> tokens = new HashSet<>();
        boolean grantedByMod;
    }
}
