package QWQ.QingYi.annihilationbladeex.render.network;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEventPacket;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 → 客户端通用特效事件载荷（NeoForge 1.21.1 {@link CustomPacketPayload}）。
 * <p>
 * 服务端只描述事件几何、类型、随机种子与关联实体，客户端经 {@link FxClientBridge} 解耦分发。
 */
public record FxEventPacket(
   int fxType,
   Vec3 origin,
   Vec3 direction,
   float radius,
   float scale,
   int intParam,
   long seed,
   int casterId,
   int[] entityIds,
   int[] targetTicks
) implements CustomPacketPayload, EngineEventPacket {
   /** 单包最多携带的关联实体数，防止异常数据撑爆缓冲区。 */
   public static final int MAX_ENTITIES = 256;

   public static final Type<FxEventPacket> TYPE = new Type<>(AnnihilationBladeEX.prefix("fx_event"));
   public static final StreamCodec<RegistryFriendlyByteBuf, FxEventPacket> STREAM_CODEC = StreamCodec.of(
      FxEventPacket::encode, FxEventPacket::decode
   );

   public FxEventPacket(int fxType, Vec3 origin, Vec3 direction, float radius, float scale, int intParam, long seed, int casterId, int[] entityIds) {
      this(fxType, origin, direction, radius, scale, intParam, seed, casterId, entityIds, new int[0]);
   }

   @Override
   public Type<? extends CustomPacketPayload> type() {
      return TYPE;
   }

   /** 拒绝非有限值或超出 Minecraft 世界坐标范围的异常几何载荷。 */
   @Override
   public boolean hasFinitePayload() {
      return this.origin != null
         && this.direction != null
         && isFinite(this.origin)
         && isFinite(this.direction)
         && Float.isFinite(this.radius)
         && Float.isFinite(this.scale);
   }

   private static boolean isFinite(Vec3 value) {
      return Double.isFinite(value.x) && Math.abs(value.x) <= 30_000_000.0
         && Double.isFinite(value.y) && Math.abs(value.y) <= 30_000_000.0
         && Double.isFinite(value.z) && Math.abs(value.z) <= 30_000_000.0;
   }

   public static void encode(FriendlyByteBuf buffer, FxEventPacket packet) {
      buffer.writeVarInt(packet.fxType);
      writeVec(buffer, packet.origin);
      writeVec(buffer, packet.direction);
      buffer.writeFloat(packet.radius);
      buffer.writeFloat(packet.scale);
      buffer.writeVarInt(packet.intParam);
      buffer.writeLong(packet.seed);
      buffer.writeVarInt(packet.casterId);
      int count = Math.min(MAX_ENTITIES, packet.entityIds == null ? 0 : packet.entityIds.length);
      buffer.writeVarInt(count);
      for (int i = 0; i < count; i++) {
         buffer.writeVarInt(packet.entityIds[i]);
      }
      int tickCount = Math.min(MAX_ENTITIES, packet.targetTicks == null ? 0 : packet.targetTicks.length);
      buffer.writeVarInt(tickCount);
      for (int i = 0; i < tickCount; i++) {
         buffer.writeVarInt(packet.targetTicks[i]);
      }
   }

   public static FxEventPacket decode(FriendlyByteBuf buffer) {
      int fxType = buffer.readVarInt();
      Vec3 origin = readVec(buffer);
      Vec3 direction = readVec(buffer);
      float radius = buffer.readFloat();
      float scale = buffer.readFloat();
      int intParam = buffer.readVarInt();
      long seed = buffer.readLong();
      int casterId = buffer.readVarInt();
      int count = Math.min(MAX_ENTITIES, Math.max(0, buffer.readVarInt()));
      int[] ids = new int[count];
      for (int i = 0; i < count; i++) {
         ids[i] = buffer.readVarInt();
      }
      int tickCount = Math.min(MAX_ENTITIES, Math.max(0, buffer.readVarInt()));
      int[] targetTicks = new int[tickCount];
      for (int i = 0; i < tickCount; i++) {
         targetTicks[i] = buffer.readVarInt();
      }
      return new FxEventPacket(fxType, origin, direction, radius, scale, intParam, seed, casterId, ids, targetTicks);
   }

   public static void handle(FxEventPacket packet, IPayloadContext context) {
      context.enqueueWork(() -> FxClientBridge.dispatch(packet));
   }

   private static void writeVec(FriendlyByteBuf buffer, Vec3 vec) {
      buffer.writeDouble(vec.x);
      buffer.writeDouble(vec.y);
      buffer.writeDouble(vec.z);
   }

   private static Vec3 readVec(FriendlyByteBuf buffer) {
      return new Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble());
   }
}
