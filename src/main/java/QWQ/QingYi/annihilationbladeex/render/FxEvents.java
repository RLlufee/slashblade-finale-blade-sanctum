package QWQ.QingYi.annihilationbladeex.render;

import QWQ.QingYi.annihilationbladeex.render.network.FxEventPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * 服务端发送特效事件的统一入口（NeoForge 1.21.1）。
 */
public final class FxEvents {
   private static final double MIN_BROADCAST_RADIUS = 128.0;
   private static final double MAX_BROADCAST_RADIUS = 512.0;

   private FxEvents() {
   }

   public static void send(ServerLevel level, FxEventPacket packet) {
      Vec3 origin = packet.origin();
      double radius = Math.min(MAX_BROADCAST_RADIUS, Math.max(MIN_BROADCAST_RADIUS, packet.radius() * 3.0 + 64.0));
      PacketDistributor.sendToPlayersNear(level, null, origin.x, origin.y, origin.z, radius, packet);
   }
}
