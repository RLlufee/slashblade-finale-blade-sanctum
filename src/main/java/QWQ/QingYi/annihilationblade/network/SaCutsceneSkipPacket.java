package QWQ.QingYi.annihilationblade.network;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.SpatialFractureExecutor;
import QWQ.QingYi.annihilationblade.infinity_stellaris.logic.VacuumDecayCollapseLogic;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

/**
 * 玩家按 ESC 跳过奥义 SA 导演过场时的 C2S 请求包。
 * <p>
 * 仅携带 SA 类型枚举编号；服务端严格从 {@code ctx.getSender()} 定位当前施法者自身会话，
 * 将时间轴快进至终幕清算前 5 tick（0.25s 缓冲），不接受客户端传入的任何实体 ID 或坐标。
 */
public record SaCutsceneSkipPacket(int saType) {
   public static final int SA_TERMINUS_SPATIAL_FRACTURE = 0;
   public static final int SA_STELLARIS_VACUUM_DECAY = 1;
   public static final int SA_NIGHTFALL_APOCALYPSE = 2;

   public static void encode(SaCutsceneSkipPacket packet, FriendlyByteBuf buffer) {
      buffer.writeVarInt(packet.saType);
   }

   public static SaCutsceneSkipPacket decode(FriendlyByteBuf buffer) {
      return new SaCutsceneSkipPacket(buffer.readVarInt());
   }

   public static void handle(SaCutsceneSkipPacket packet, Supplier<Context> context) {
      Context ctx = context.get();
      ctx.enqueueWork(() -> {
         ServerPlayer player = ctx.getSender();
         if (player == null) {
            return;
         }
         switch (packet.saType) {
            case SA_TERMINUS_SPATIAL_FRACTURE -> SpatialFractureExecutor.skipCutscene(player);
            case SA_STELLARIS_VACUUM_DECAY -> VacuumDecayCollapseLogic.skipCutscene(player);
            case SA_NIGHTFALL_APOCALYPSE -> {
               // Step N4 接入三态 SA 服务端过场快进
            }
            default -> {
            }
         }
      });
      ctx.setPacketHandled(true);
   }
}
