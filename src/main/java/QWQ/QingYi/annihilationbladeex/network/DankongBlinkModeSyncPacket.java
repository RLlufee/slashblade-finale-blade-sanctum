package QWQ.QingYi.annihilationbladeex.network;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 断空位移模式权威回执包（S2C）：由服务端校验持刀状态并落地后回传客户端。
 */
public record DankongBlinkModeSyncPacket(boolean enabled, boolean showMessage) implements CustomPacketPayload {
   public static final Type<DankongBlinkModeSyncPacket> TYPE = new Type<>(AnnihilationBladeEX.prefix("dankong_blink_mode_sync"));
   public static final StreamCodec<RegistryFriendlyByteBuf, DankongBlinkModeSyncPacket> STREAM_CODEC = StreamCodec.composite(
      ByteBufCodecs.BOOL,
      DankongBlinkModeSyncPacket::enabled,
      ByteBufCodecs.BOOL,
      DankongBlinkModeSyncPacket::showMessage,
      DankongBlinkModeSyncPacket::new
   );

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }

   public static void handle(DankongBlinkModeSyncPacket packet, IPayloadContext context) {
      context.enqueueWork(() -> ClientSyncBridge.dispatchDankongBlinkSync(packet.enabled(), packet.showMessage()));
   }
}
