package qwq.qingyi.annihilationblade.client.network;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import qwq.qingyi.annihilationblade.client.blood_prison.BloodPrisonClientEffects;
import qwq.qingyi.annihilationblade.network.BloodPrisonDomainPacket;
import qwq.qingyi.annihilationblade.network.ClientSyncBridge;
import qwq.qingyi.annihilationblade.network.CurvatureRuptureSyncPacket;
import qwq.qingyi.annihilationblade.network.DankongBlinkModePacket;
import qwq.qingyi.annihilationblade.network.DankongBlinkModeSyncPacket;
import qwq.qingyi.annihilationblade.network.InfinityStellarisAiErasurePacket;
import qwq.qingyi.annihilationblade.network.NightfallDragonModeSwitchPacket;
import qwq.qingyi.annihilationblade.network.SaCutsceneSkipPacket;
import qwq.qingyi.annihilationblade.render.network.FxClientBridge;
import qwq.qingyi.annihilationblade.render.network.FxEventPacket;
import qwq.qingyi.annihilationblade.render.network.FxSustainPacket;

/**
 * 客户端网络收发入口（协议 v18）：注册 5 个 S2C 数据包处理器并向服务端发送 4 个 C2S 控制请求。
 */
public final class ModClientNetwork {
    private ModClientNetwork() {
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(BloodPrisonDomainPacket.TYPE, (payload, context) ->
                context.client().execute(() -> BloodPrisonClientEffects.setDomainTicks(payload.ticks())));
        ClientPlayNetworking.registerGlobalReceiver(CurvatureRuptureSyncPacket.TYPE, (payload, context) ->
                context.client().execute(() -> ClientSyncBridge.dispatchCurvatureRuptureSync(payload.enabled(), payload.showMessage())));
        ClientPlayNetworking.registerGlobalReceiver(DankongBlinkModeSyncPacket.TYPE, (payload, context) ->
                context.client().execute(() -> ClientSyncBridge.dispatchDankongBlinkSync(payload.enabled(), payload.showMessage())));
        ClientPlayNetworking.registerGlobalReceiver(FxEventPacket.TYPE, (payload, context) ->
                context.client().execute(() -> FxClientBridge.dispatch(payload)));
        ClientPlayNetworking.registerGlobalReceiver(FxSustainPacket.TYPE, (payload, context) ->
                context.client().execute(() -> FxClientBridge.dispatchSustain(payload)));
    }

    public static void sendDankongBlinkMode(boolean enabled) {
        if (ClientPlayNetworking.canSend(DankongBlinkModePacket.TYPE)) {
            ClientPlayNetworking.send(new DankongBlinkModePacket(enabled));
        }
    }

    public static void sendInfinityStellarisAiErasure(boolean enabled) {
        if (ClientPlayNetworking.canSend(InfinityStellarisAiErasurePacket.TYPE)) {
            ClientPlayNetworking.send(new InfinityStellarisAiErasurePacket(enabled));
        }
    }

    public static void sendNightfallDragonModeSwitch(String requestedForm) {
        if (ClientPlayNetworking.canSend(NightfallDragonModeSwitchPacket.TYPE)) {
            ClientPlayNetworking.send(new NightfallDragonModeSwitchPacket(requestedForm));
        }
    }

    public static void sendSaCutsceneSkip(int saType) {
        if (ClientPlayNetworking.canSend(SaCutsceneSkipPacket.TYPE)) {
            ClientPlayNetworking.send(new SaCutsceneSkipPacket(saType));
        }
    }
}
