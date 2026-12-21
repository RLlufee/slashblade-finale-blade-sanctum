package QWQ.QingYi.annihilationbladeex.network;

import QWQ.QingYi.annihilationbladeex.render.network.FxEventPacket;
import QWQ.QingYi.annihilationbladeex.render.network.FxSustainPacket;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * 模组统一网络协议注册表（NeoForge 1.21.1 · 协议版本 18）。
 * <p>
 * 涵盖全部 9 个 {@code CustomPacketPayload}：
 * <ul>
 *   <li>S2C（5 个）：BloodPrisonDomain / CurvatureRuptureSync / DankongBlinkModeSync / FxEvent / FxSustain；</li>
 *   <li>C2S（4 个）：DankongBlinkMode / InfinityStellarisAiErasure / NightfallDragonModeSwitch / SaCutsceneSkip。</li>
 * </ul>
 */
public final class ModNetwork {
   public static final String PROTOCOL_VERSION = "18";

   private ModNetwork() {
   }

   public static void registerPayloads(RegisterPayloadHandlersEvent event) {
      event.registrar(PROTOCOL_VERSION)
         .playToClient(BloodPrisonDomainPacket.TYPE, BloodPrisonDomainPacket.STREAM_CODEC, BloodPrisonDomainPacket::handle)
         .playToClient(CurvatureRuptureSyncPacket.TYPE, CurvatureRuptureSyncPacket.STREAM_CODEC, CurvatureRuptureSyncPacket::handle)
         .playToClient(DankongBlinkModeSyncPacket.TYPE, DankongBlinkModeSyncPacket.STREAM_CODEC, DankongBlinkModeSyncPacket::handle)
         .playToClient(FxEventPacket.TYPE, FxEventPacket.STREAM_CODEC, FxEventPacket::handle)
         .playToClient(FxSustainPacket.TYPE, FxSustainPacket.STREAM_CODEC, FxSustainPacket::handle)
         .playToServer(DankongBlinkModePacket.TYPE, DankongBlinkModePacket.STREAM_CODEC, DankongBlinkModePacket::handle)
         .playToServer(InfinityStellarisAiErasurePacket.TYPE, InfinityStellarisAiErasurePacket.STREAM_CODEC, InfinityStellarisAiErasurePacket::handle)
         .playToServer(NightfallDragonModeSwitchPacket.TYPE, NightfallDragonModeSwitchPacket.STREAM_CODEC, NightfallDragonModeSwitchPacket::handle)
         .playToServer(SaCutsceneSkipPacket.TYPE, SaCutsceneSkipPacket.STREAM_CODEC, SaCutsceneSkipPacket::handle);
   }

   public static void sendBloodPrisonDomain(ServerPlayer player, int ticks) {
      PacketDistributor.sendToPlayer(player, new BloodPrisonDomainPacket(ticks));
   }

   public static void sendDankongBlinkModeSync(ServerPlayer player, boolean enabled, boolean showMessage) {
      PacketDistributor.sendToPlayer(player, new DankongBlinkModeSyncPacket(enabled, showMessage));
   }

   public static void sendCurvatureRuptureSync(ServerPlayer player, boolean enabled, boolean showMessage) {
      PacketDistributor.sendToPlayer(player, new CurvatureRuptureSyncPacket(enabled, showMessage));
   }

   public static void sendDankongBlinkMode(boolean enabled) {
      PacketDistributor.sendToServer(new DankongBlinkModePacket(enabled));
   }

   public static void sendInfinityStellarisAiErasure(boolean enabled) {
      PacketDistributor.sendToServer(new InfinityStellarisAiErasurePacket(enabled));
   }

   public static void sendNightfallDragonModeSwitch(String requestedForm) {
      PacketDistributor.sendToServer(new NightfallDragonModeSwitchPacket(requestedForm == null ? "" : requestedForm));
   }

   public static void sendSaCutsceneSkip(int saType) {
      PacketDistributor.sendToServer(new SaCutsceneSkipPacket(saType));
   }
}
