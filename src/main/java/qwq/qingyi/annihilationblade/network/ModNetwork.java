package qwq.qingyi.annihilationblade.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import qwq.qingyi.annihilationblade.render.network.FxEventPacket;
import qwq.qingyi.annihilationblade.render.network.FxSustainPacket;

/**
 * 模组双端网络通道注册与服务端发送入口（协议 v18 · 9 个 CustomPacketPayload）。
 * 客户端发送与 S2C 接收器位于 {@code client.network.ModClientNetwork}，严格隔离服务端类加载。
 */
public final class ModNetwork {
    private ModNetwork() {
    }

    public static void register() {
        // S2C（5 个）
        PayloadTypeRegistry.clientboundPlay().register(BloodPrisonDomainPacket.TYPE, BloodPrisonDomainPacket.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CurvatureRuptureSyncPacket.TYPE, CurvatureRuptureSyncPacket.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(DankongBlinkModeSyncPacket.TYPE, DankongBlinkModeSyncPacket.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FxEventPacket.TYPE, FxEventPacket.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FxSustainPacket.TYPE, FxSustainPacket.STREAM_CODEC);

        // C2S（4 个）
        PayloadTypeRegistry.serverboundPlay().register(DankongBlinkModePacket.TYPE, DankongBlinkModePacket.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(InfinityStellarisAiErasurePacket.TYPE, InfinityStellarisAiErasurePacket.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(NightfallDragonModeSwitchPacket.TYPE, NightfallDragonModeSwitchPacket.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SaCutsceneSkipPacket.TYPE, SaCutsceneSkipPacket.STREAM_CODEC);

        ServerPlayNetworking.registerGlobalReceiver(DankongBlinkModePacket.TYPE, (payload, context) ->
                context.server().execute(() -> payload.handleOnServer(context.player())));
        ServerPlayNetworking.registerGlobalReceiver(InfinityStellarisAiErasurePacket.TYPE, (payload, context) ->
                context.server().execute(() -> payload.handleOnServer(context.player())));
        ServerPlayNetworking.registerGlobalReceiver(NightfallDragonModeSwitchPacket.TYPE, (payload, context) ->
                context.server().execute(() -> payload.handleOnServer(context.player())));
        ServerPlayNetworking.registerGlobalReceiver(SaCutsceneSkipPacket.TYPE, (payload, context) ->
                context.server().execute(() -> payload.handleOnServer(context.player())));
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        if (player != null && payload != null) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    public static void sendToPlayersNear(ServerLevel level, Vec3 origin, double radius, CustomPacketPayload payload) {
        if (level == null || origin == null || payload == null) {
            return;
        }
        for (ServerPlayer player : PlayerLookup.around(level, origin, radius)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    public static void sendToPlayersTracking(Entity entity, CustomPacketPayload payload) {
        if (entity == null || payload == null) {
            return;
        }
        for (ServerPlayer player : PlayerLookup.tracking(entity)) {
            ServerPlayNetworking.send(player, payload);
        }
    }

    public static void sendBloodPrisonDomain(ServerPlayer player, int ticks) {
        sendToPlayer(player, new BloodPrisonDomainPacket(ticks));
    }

    public static void sendCurvatureRuptureSync(ServerPlayer player, boolean enabled, boolean showMessage) {
        sendToPlayer(player, new CurvatureRuptureSyncPacket(enabled, showMessage));
    }

    public static void sendDankongBlinkModeSync(ServerPlayer player, boolean enabled, boolean showMessage) {
        sendToPlayer(player, new DankongBlinkModeSyncPacket(enabled, showMessage));
    }
}
