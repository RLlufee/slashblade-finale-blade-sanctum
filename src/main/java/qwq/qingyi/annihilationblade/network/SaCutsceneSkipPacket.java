package qwq.qingyi.annihilationblade.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;

import javax.annotation.Nullable;
import java.util.function.Consumer;

/**
 * 玩家按 ESC 跳过终极 SA 导演过场时的 C2S 请求包。
 * <p>
 * 仅携带 SA 类型枚举编号；服务端严格从发包玩家自身定位当前会话，将时间轴快进至终幕清算前 5 tick 缓冲窗口。
 * 实际快进处理器将在 Phase 6 / Phase 7 接入双终极刀 3.0 逻辑时通过 {@link #registerHandlers} 注入。
 */
public record SaCutsceneSkipPacket(int saType) implements CustomPacketPayload {
    public static final int SA_TERMINUS_SPATIAL_FRACTURE = 0;
    public static final int SA_STELLARIS_VACUUM_DECAY = 1;

    public static final Type<SaCutsceneSkipPacket> TYPE = new Type<>(AnnihilationBladeex.prefix("sa_cutscene_skip"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SaCutsceneSkipPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,
            SaCutsceneSkipPacket::saType,
            SaCutsceneSkipPacket::new
    );

    @Nullable
    private static volatile Consumer<ServerPlayer> terminusSkipHandler;
    @Nullable
    private static volatile Consumer<ServerPlayer> stellarisSkipHandler;

    public static void registerHandlers(
            @Nullable Consumer<ServerPlayer> onTerminusSkip,
            @Nullable Consumer<ServerPlayer> onStellarisSkip
    ) {
        if (onTerminusSkip != null) {
            terminusSkipHandler = onTerminusSkip;
        }
        if (onStellarisSkip != null) {
            stellarisSkipHandler = onStellarisSkip;
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void handleOnServer(ServerPlayer player) {
        if (player == null) {
            return;
        }
        switch (this.saType) {
            case SA_TERMINUS_SPATIAL_FRACTURE -> {
                Consumer<ServerPlayer> handler = terminusSkipHandler;
                if (handler != null) {
                    handler.accept(player);
                }
            }
            case SA_STELLARIS_VACUUM_DECAY -> {
                Consumer<ServerPlayer> handler = stellarisSkipHandler;
                if (handler != null) {
                    handler.accept(player);
                }
            }
            default -> {
            }
        }
    }
}
