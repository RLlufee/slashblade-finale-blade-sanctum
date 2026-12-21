package QWQ.QingYi.annihilationbladeex.infinity_stellaris.client;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationbladeex.network.ModNetwork;
import QWQ.QingYi.annihilationbladeex.registry.ModSpecialEffects;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.EventBusSubscriber.Bus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/**
 * 曲率撕裂领域单键 {@code I} 客户端按键处理器（服务端权威回执同步，已移除高危 C 键绑定）。
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = AnnihilationBladeEX.MODID, value = Dist.CLIENT)
public final class InfinityStellarisAiErasureKeyHandler {
   private static final String KEY_NAME = "key.annihilationbladeex.toggle_infinity_ai_erasure";
   private static final String KEY_CATEGORY = "key.categories.annihilationbladeex";
   private static final String MESSAGE_TOGGLE = "message.annihilationbladeex.infinity_ai_erasure_toggle";
   private static final String MESSAGE_STATE_ON = "message.annihilationbladeex.infinity_ai_erasure.on";
   private static final String MESSAGE_STATE_OFF = "message.annihilationbladeex.infinity_ai_erasure.off";

   private static final KeyMapping TOGGLE_AI_ERASURE = new KeyMapping(
      KEY_NAME, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, KEY_CATEGORY
   );
   private static boolean curvatureEnabled;

   private InfinityStellarisAiErasureKeyHandler() {
   }

   /** 查询当前由服务端同步下来的曲率领域状态。 */
   public static boolean isCurvatureEnabled() {
      return curvatureEnabled;
   }

   @SubscribeEvent
   public static void onClientTick(ClientTickEvent.Post event) {
      Minecraft minecraft = Minecraft.getInstance();
      Player player = minecraft.player;
      if (player == null) {
         return;
      }

      boolean holdingCurvature = InfinityStellarisItemSupport.isHoldingActiveSpecialEffect(
         player, ModSpecialEffects.CURVATURE_RUPTURE.getId()
      );
      boolean pendingState = curvatureEnabled;
      boolean clicked = false;
      while (TOGGLE_AI_ERASURE.consumeClick()) {
         if (!holdingCurvature) {
            continue;
         }
         pendingState = !pendingState;
         clicked = true;
      }

      if (clicked) {
         // 仅提交目标状态，等待服务端 S2C 权威回执确认后再更新本地状态与提示
         ModNetwork.sendInfinityStellarisAiErasure(pendingState);
      }
   }

   public static void applyServerSync(boolean enabled, boolean showMessage) {
      curvatureEnabled = enabled;
      if (showMessage) {
         Player player = Minecraft.getInstance().player;
         if (player != null) {
            player.displayClientMessage(
               Component.translatable(MESSAGE_TOGGLE, Component.translatable(enabled ? MESSAGE_STATE_ON : MESSAGE_STATE_OFF)),
               true
            );
         }
      }
   }

   @SubscribeEvent
   public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
      curvatureEnabled = false;
   }

   @EventBusSubscriber(modid = AnnihilationBladeEX.MODID, bus = Bus.MOD, value = Dist.CLIENT)
   public static final class ModBusEvents {
      private ModBusEvents() {
      }

      @SubscribeEvent
      public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
         event.register(TOGGLE_AI_ERASURE);
      }
   }
}
