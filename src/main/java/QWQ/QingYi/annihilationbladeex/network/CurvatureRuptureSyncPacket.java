package QWQ.QingYi.annihilationbladeex.network;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 曲率撕裂领域开关权威回执包（S2C）：由服务端校验落地后回传客户端，杜绝双端状态反相。
 */
public record CurvatureRuptureSyncPacket(boolean enabled, boolean showMessage) implements CustomPacketPayload {
   public static final Type<CurvatureRuptureSyncPacket> TYPE = new Type<>(AnnihilationBladeEX.prefix("curvature_rupture_sync"));
   public static final StreamCodec<RegistryFriendlyByteBuf, CurvatureRuptureSyncPacket> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.BOOL,
      CurvatureRuptureSyncPacket::enabled,
      ByteBufCodecs.BOOL,
      CurvatureRuptureSyncPacket::showMessage,
      CurvatureRuptureSyncPacket::new
   );

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }

   public static void handle(CurvatureRuptureSyncPacket packet, IPayloadContext context) {
      context.enqueueWork(() -> ClientSyncBridge.dispatchCurvatureRuptureSync(packet.enabled(), packet.showMessage()));
   }
}
