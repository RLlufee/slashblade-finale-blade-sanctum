package QWQ.QingYi.annihilationblade.network;

import QWQ.QingYi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallRenderModule;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent.Context;

/**
 * S2C 魔龙夜陨 Z 键形态切换（破封龙蜕）演出广播包。
 * <p>
 * 携带施法者实体 ID、切换前后形态编号、脱战/激战节奏标记与触发点世界坐标，
 * 供客户端永夜引擎驱动实景锁链崩碎、16 格日蚀压暗与草木伏拜演出。
 */
public record NightfallAscensionPacket(
   int casterId,
   byte fromForm,
   byte toForm,
   boolean fastPace,
   double x,
   double y,
   double z
) {
   public static final byte FORM_CODE_SEALED = 0;
   public static final byte FORM_CODE_AWAKENED = 1;
   public static final byte FORM_CODE_FINAL = 2;

   public static byte encodeForm(String form) {
      if (NightfallDragonDefinitions.FORM_FINAL.equals(form)) {
         return FORM_CODE_FINAL;
      }
      return NightfallDragonDefinitions.FORM_AWAKENED.equals(form) ? FORM_CODE_AWAKENED : FORM_CODE_SEALED;
   }

   public static String decodeForm(byte code) {
      if (code == FORM_CODE_FINAL) {
         return NightfallDragonDefinitions.FORM_FINAL;
      }
      return code == FORM_CODE_AWAKENED ? NightfallDragonDefinitions.FORM_AWAKENED : NightfallDragonDefinitions.FORM_SEALED;
   }

   public static void encode(NightfallAscensionPacket packet, FriendlyByteBuf buffer) {
      buffer.writeVarInt(packet.casterId);
      buffer.writeByte(packet.fromForm);
      buffer.writeByte(packet.toForm);
      buffer.writeBoolean(packet.fastPace);
      buffer.writeDouble(packet.x);
      buffer.writeDouble(packet.y);
      buffer.writeDouble(packet.z);
   }

   public static NightfallAscensionPacket decode(FriendlyByteBuf buffer) {
      int casterId = buffer.readVarInt();
      byte fromForm = buffer.readByte();
      byte toForm = buffer.readByte();
      boolean fastPace = buffer.readBoolean();
      double x = buffer.readDouble();
      double y = buffer.readDouble();
      double z = buffer.readDouble();
      return new NightfallAscensionPacket(casterId, fromForm, toForm, fastPace, x, y, z);
   }

   public static void handle(NightfallAscensionPacket packet, Supplier<Context> context) {
      Context ctx = context.get();
      ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
         NightfallRenderModule.INSTANCE.onAscensionPacket(
            packet.casterId,
            decodeForm(packet.fromForm),
            decodeForm(packet.toForm),
            packet.fastPace,
            packet.x,
            packet.y,
            packet.z
         )
      ));
      ctx.setPacketHandled(true);
   }
}
