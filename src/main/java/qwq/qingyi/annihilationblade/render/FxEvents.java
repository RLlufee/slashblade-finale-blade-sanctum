package qwq.qingyi.annihilationblade.render;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import qwq.qingyi.annihilationblade.network.ModNetwork;
import qwq.qingyi.annihilationblade.render.network.FxEventPacket;

/**
 * 服务端发送一次性特效事件的统一入口（Fabric 26.1.2）。
 */
public final class FxEvents {
    private static final double MIN_BROADCAST_RADIUS = 128.0;
    private static final double MAX_BROADCAST_RADIUS = 512.0;

    private FxEvents() {
    }

    public static void send(ServerLevel level, FxEventPacket packet) {
        Vec3 origin = packet.origin();
        double radius = Math.min(MAX_BROADCAST_RADIUS, Math.max(MIN_BROADCAST_RADIUS, packet.radius() * 3.0 + 64.0));
        ModNetwork.sendToPlayersNear(level, origin, radius, packet);
    }
}
