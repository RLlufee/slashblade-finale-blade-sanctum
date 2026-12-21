package QWQ.QingYi.annihilationbladeex.network;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.SpatialFractureExecutor;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.logic.VacuumDecayCollapseLogic;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 玩家按 ESC 跳过终极 SA 导演过场时的 C2S 请求包。
 * <p>
 * 仅携带 SA 类型枚举编号；服务端严格从 {@code context.player()} 定位当前施法者自身会话，
 * 将时间轴快进至终幕清算前 5 tick 缓冲窗口。
 */
public record SaCutsceneSkipPacket(int saType) implements CustomPacketPayload {
   public static final int SA_TERMINUS_SPATIAL_FRACTURE = 0;
   public static final int SA_STELLARIS_VACUUM_DECAY = 1;

   public static final Type<SaCutsceneSkipPacket> TYPE = new Type<>(AnnihilationBladeEX.prefix("sa_cutscene_skip"));
   public static final StreamCodec<RegistryFriendlyByteBuf, SaCutsceneSkipPacket> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.VAR_INT,
      SaCutsceneSkipPacket::saType,
      SaCutsceneSkipPacket::new
   );

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }

   public static void handle(SaCutsceneSkipPacket packet, IPayloadContext context) {
      context.enqueueWork(() -> {
         if (!(context.player() instanceof ServerPlayer player)) {
            return;
         }
         switch (packet.saType()) {
            case SA_TERMINUS_SPATIAL_FRACTURE -> SpatialFractureExecutor.skipCutscene(player);
            case SA_STELLARIS_VACUUM_DECAY -> VacuumDecayCollapseLogic.skipCutscene(player);
            default -> {
            }
         }
      });
   }
}
