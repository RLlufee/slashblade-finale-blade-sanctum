package QWQ.QingYi.annihilationbladeex.render.network;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineSustainPacket;
import javax.annotation.Nullable;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 持续特效控制载荷（服务端 → 客户端，支持 START / UPDATE / STOP / SYNC_AGE）。
 */
public record FxSustainPacket(int action, int handle, int elapsed, int duration, @Nullable FxEventPacket event)
   implements CustomPacketPayload, EngineSustainPacket {
   public static final int START = 0;
   public static final int UPDATE = 1;
   public static final int STOP = 2;
   public static final int SYNC_AGE = 3;

   public static final Type<FxSustainPacket> TYPE = new Type<>(AnnihilationBladeEX.prefix("fx_sustain"));
   public static final StreamCodec<RegistryFriendlyByteBuf, FxSustainPacket> STREAM_CODEC = StreamCodec.of(
      FxSustainPacket::encode, FxSustainPacket::decode
   );

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }

   public static FxSustainPacket start(int handle, int elapsed, int duration, FxEventPacket event) {
      return new FxSustainPacket(START, handle, elapsed, duration, event);
   }

   public static FxSustainPacket update(int handle, FxEventPacket event) {
      return new FxSustainPacket(UPDATE, handle, 0, 0, event);
   }

   public static FxSustainPacket stop(int handle) {
      return new FxSustainPacket(STOP, handle, 0, 0, null);
   }

   public static FxSustainPacket syncAge(int handle, int elapsed, int duration) {
      return new FxSustainPacket(SYNC_AGE, handle, Math.max(0, elapsed), Math.max(0, duration), null);
   }

   public static void encode(FriendlyByteBuf buffer, FxSustainPacket packet) {
      buffer.writeVarInt(packet.action);
      buffer.writeVarInt(packet.handle);
      buffer.writeVarInt(packet.elapsed);
      buffer.writeVarInt(packet.duration);
      buffer.writeBoolean(packet.event != null);
      if (packet.event != null) {
         FxEventPacket.encode(buffer, packet.event);
      }
   }

   public static FxSustainPacket decode(FriendlyByteBuf buffer) {
      int action = buffer.readVarInt();
      int handle = buffer.readVarInt();
      int elapsed = buffer.readVarInt();
      int duration = buffer.readVarInt();
      FxEventPacket event = buffer.readBoolean() ? FxEventPacket.decode(buffer) : null;
      return new FxSustainPacket(action, handle, elapsed, duration, event);
   }

   public static void handle(FxSustainPacket packet, IPayloadContext context) {
      context.enqueueWork(() -> FxClientBridge.dispatchSustain(packet));
   }
}
