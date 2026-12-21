package qwq.qingyi.annihilationblade.render;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import qwq.qingyi.annihilationblade.network.ModNetwork;
import qwq.qingyi.annihilationblade.render.network.FxEventPacket;
import qwq.qingyi.annihilationblade.render.network.FxSustainPacket;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.UUID;

/**
 * 持续特效的服务端权威管理（Fabric 26.1.2）。
 * <p>
 * 负责维护所有活跃持续特效的句柄、时间轴进度、动态进出视野同步以及 ESC 跳过快进广播。
 */
public final class FxSustained {
    private static final int SYNC_INTERVAL = 10;
    private static final double VIEW_MARGIN = 192.0;
    private static final Int2ObjectOpenHashMap<Entry> ACTIVE = new Int2ObjectOpenHashMap<>();
    private static int nextHandle = 1;

    private FxSustained() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> onServerTick());
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> removeViewer(handler.getPlayer().getUUID()));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> removeViewer(player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ACTIVE.clear());
    }

    public static int start(ServerLevel level, FxEventPacket event, int duration) {
        return startInternal(level, event, Math.max(1, duration), false);
    }

    public static int startIndefinite(ServerLevel level, FxEventPacket event) {
        return startInternal(level, event, 0, true);
    }

    private static int startInternal(ServerLevel level, FxEventPacket event, int duration, boolean indefinite) {
        int handle = nextHandle++;
        if (nextHandle == Integer.MAX_VALUE) {
            nextHandle = 1;
        }
        Entry entry = new Entry(handle, level, event, duration, indefinite);
        ACTIVE.put(handle, entry);
        entry.syncViewers();
        return handle;
    }

    public static void update(int handle, FxEventPacket event) {
        Entry entry = ACTIVE.get(handle);
        if (entry == null) {
            return;
        }
        entry.latestUpdate = event;
        FxSustainPacket packet = FxSustainPacket.update(handle, event);
        for (ServerPlayer player : entry.onlineViewers()) {
            ModNetwork.sendToPlayer(player, packet);
        }
    }

    public static void updateSnapshot(int handle, FxEventPacket event) {
        Entry entry = ACTIVE.get(handle);
        if (entry == null) {
            return;
        }
        entry.startEvent = event;
        entry.latestUpdate = null;
        FxSustainPacket packet = FxSustainPacket.update(handle, event);
        for (ServerPlayer player : entry.onlineViewers()) {
            ModNetwork.sendToPlayer(player, packet);
        }
    }

    public static void stop(int handle) {
        Entry entry = ACTIVE.remove(handle);
        if (entry == null) {
            return;
        }
        FxSustainPacket packet = FxSustainPacket.stop(handle);
        for (ServerPlayer player : entry.onlineViewers()) {
            ModNetwork.sendToPlayer(player, packet);
        }
    }

    public static void fastForward(int handle, int targetAge) {
        Entry entry = ACTIVE.get(handle);
        if (entry == null) {
            return;
        }
        int clamped = entry.indefinite ? Math.max(0, targetAge) : Math.max(0, Math.min(targetAge, Math.max(0, entry.duration - 1)));
        if (clamped <= entry.age) {
            return;
        }
        entry.age = clamped;
        FxSustainPacket packet = FxSustainPacket.syncAge(handle, entry.age, entry.duration);
        for (ServerPlayer player : entry.onlineViewers()) {
            ModNetwork.sendToPlayer(player, packet);
        }
    }

    public static boolean isActive(int handle) {
        return ACTIVE.containsKey(handle);
    }

    private static void onServerTick() {
        if (ACTIVE.isEmpty()) {
            return;
        }
        Iterator<Entry> iterator = ACTIVE.values().iterator();
        while (iterator.hasNext()) {
            Entry entry = iterator.next();
            entry.age++;
            if (!entry.indefinite && entry.age >= entry.duration) {
                iterator.remove();
            } else if (entry.age % SYNC_INTERVAL == 0) {
                entry.syncViewers();
            }
        }
    }

    private static void removeViewer(UUID id) {
        for (Entry entry : ACTIVE.values()) {
            entry.viewers.remove(id);
        }
    }

    private static final class Entry {
        final int handle;
        final ServerLevel level;
        final int duration;
        final boolean indefinite;
        final Set<UUID> viewers = new HashSet<>();
        FxEventPacket startEvent;
        FxEventPacket latestUpdate;
        int age;

        Entry(int handle, ServerLevel level, FxEventPacket event, int duration, boolean indefinite) {
            this.handle = handle;
            this.level = level;
            this.startEvent = event;
            this.duration = duration;
            this.indefinite = indefinite;
        }

        double viewRange() {
            FxEventPacket ref = this.latestUpdate != null ? this.latestUpdate : this.startEvent;
            return Math.max(Math.max(this.startEvent.radius(), ref.radius()), Math.max(this.startEvent.scale(), ref.scale())) + VIEW_MARGIN;
        }

        void syncViewers() {
            FxEventPacket ref = this.latestUpdate != null ? this.latestUpdate : this.startEvent;
            Vec3 origin = ref.origin();
            double range = this.viewRange();
            double rangeSqr = range * range;
            double leaveRange = range + 32.0;
            double leaveRangeSqr = leaveRange * leaveRange;

            if (!this.viewers.isEmpty()) {
                Iterator<UUID> it = this.viewers.iterator();
                while (it.hasNext()) {
                    UUID id = it.next();
                    ServerPlayer existing = this.level.getServer().getPlayerList().getPlayer(id);
                    if (existing == null || existing.level() != this.level) {
                        it.remove();
                        continue;
                    }
                    double dx = existing.getX() - origin.x;
                    double dz = existing.getZ() - origin.z;
                    if (dx * dx + dz * dz > leaveRangeSqr) {
                        it.remove();
                        ModNetwork.sendToPlayer(existing, FxSustainPacket.stop(this.handle));
                    }
                }
            }

            for (ServerPlayer player : this.level.players()) {
                if (this.viewers.contains(player.getUUID())) {
                    continue;
                }
                double dx = player.getX() - origin.x;
                double dz = player.getZ() - origin.z;
                if (dx * dx + dz * dz <= rangeSqr) {
                    this.viewers.add(player.getUUID());
                    ModNetwork.sendToPlayer(player, FxSustainPacket.start(this.handle, this.age, this.duration, this.startEvent));
                    if (this.latestUpdate != null) {
                        ModNetwork.sendToPlayer(player, FxSustainPacket.update(this.handle, this.latestUpdate));
                    }
                }
            }
        }

        Iterable<ServerPlayer> onlineViewers() {
            Set<ServerPlayer> players = new HashSet<>();
            for (UUID id : this.viewers) {
                ServerPlayer player = this.level.getServer().getPlayerList().getPlayer(id);
                if (player != null && player.level() == this.level) {
                    players.add(player);
                }
            }
            return players;
        }
    }
}
