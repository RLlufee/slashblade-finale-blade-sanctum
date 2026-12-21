package qwq.qingyi.annihilationblade.client.infinity_stellaris;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import org.lwjgl.glfw.GLFW;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.client.AnnihilationBladeexClient;
import qwq.qingyi.annihilationblade.client.network.ModClientNetwork;
import qwq.qingyi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;

/**
 * 无尽星空曲率撕裂（AI 擦除）开关按键处理（服务端权威回执同步，已移除高危 C 键永久禁用 AI 恢复机制）。
 */
public final class InfinityStellarisAiErasureKeyHandler {
    private static final Identifier CURVATURE_RUPTURE_ID = AnnihilationBladeex.prefix("curvature_rupture");
    private static final String KEY_NAME = "key.annihilationbladeex.toggle_infinity_ai_erasure";
    private static final String MESSAGE_TOGGLE = "message.annihilationbladeex.infinity_ai_erasure_toggle";
    private static final String MESSAGE_STATE_ON = "message.annihilationbladeex.infinity_ai_erasure.on";
    private static final String MESSAGE_STATE_OFF = "message.annihilationbladeex.infinity_ai_erasure.off";

    private static final KeyMapping TOGGLE_AI_ERASURE = new KeyMapping(
            KEY_NAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_I,
            AnnihilationBladeexClient.KEY_CATEGORY
    );
    private static boolean aiErasureEnabled;

    private InfinityStellarisAiErasureKeyHandler() {
    }

    public static void register() {
        KeyMappingHelper.registerKeyMapping(TOGGLE_AI_ERASURE);
        ClientTickEvents.END_CLIENT_TICK.register(InfinityStellarisAiErasureKeyHandler::onClientTick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> aiErasureEnabled = false);
    }

    /** 查询当前由服务端同步下来的曲率领域状态。 */
    public static boolean isCurvatureEnabled() {
        return aiErasureEnabled;
    }

    public static void applyServerSync(boolean enabled, boolean showMessage) {
        aiErasureEnabled = enabled;
        if (showMessage) {
            Player player = Minecraft.getInstance().player;
            if (player != null) {
                player.sendOverlayMessage(Component.translatable(
                        MESSAGE_TOGGLE,
                        Component.translatable(enabled ? MESSAGE_STATE_ON : MESSAGE_STATE_OFF)
                ));
            }
        }
    }

    private static void onClientTick(Minecraft minecraft) {
        Player player = minecraft.player;
        if (player == null) {
            return;
        }

        if (!InfinityStellarisItemSupport.isHoldingInfinityStellaris(player)
                && !InfinityStellarisItemSupport.isHoldingActiveSpecialEffect(player, CURVATURE_RUPTURE_ID)) {
            while (TOGGLE_AI_ERASURE.consumeClick()) {
            }
            return;
        }

        boolean pendingState = aiErasureEnabled;
        boolean clicked = false;
        while (TOGGLE_AI_ERASURE.consumeClick()) {
            pendingState = !pendingState;
            clicked = true;
        }
        if (clicked) {
            // 向服务端提交目标状态，等待 S2C 权威回执确认后再同步本地状态与提示
            ModClientNetwork.sendInfinityStellarisAiErasure(pendingState);
        }
    }
}
