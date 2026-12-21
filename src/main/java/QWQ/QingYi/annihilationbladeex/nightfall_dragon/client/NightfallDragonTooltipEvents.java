package QWQ.QingYi.annihilationbladeex.nightfall_dragon.client;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.modern_ui.ModernUiCompat;
import QWQ.QingYi.annihilationbladeex.modern_ui.TooltipStackBridge;
import QWQ.QingYi.annihilationbladeex.nightfall_dragon.NightfallDragonDefinitions;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.ImmediatelyFastCompat;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

/**
 * 魔龙夜陨 1.21.1 专属 Tooltip 事件接管器（兼容 JEI/EMI 空栈桥接、ImmediatelyFast 批处理冲刷与 Modern UI 退让）。
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = AnnihilationBladeEX.MODID, value = Dist.CLIENT)
public final class NightfallDragonTooltipEvents {
   private static final TooltipStackBridge STACK_BRIDGE = new TooltipStackBridge(NightfallDragonDefinitions::isNightfallDragon);

   private NightfallDragonTooltipEvents() {
   }

   @SubscribeEvent
   public static void onGatherTooltipComponents(RenderTooltipEvent.GatherComponents event) {
      if (!ModConfig.CLIENT.clientTooltips.enableNightfallDragonRenderer.getValue()) {
         return;
      }
      STACK_BRIDGE.onGatherComponents(event);
   }

   @SubscribeEvent
   public static void onRenderTooltipPre(RenderTooltipEvent.Pre event) {
      if (!ModConfig.CLIENT.clientTooltips.enableNightfallDragonRenderer.getValue()) {
         return;
      }

      ItemStack stack = STACK_BRIDGE.resolveHoveredStack(
         event.getItemStack(), event.getX(), event.getY(), event.getComponents()
      );
      if (stack.isEmpty() || !NightfallDragonDefinitions.isNightfallDragon(stack)) {
         return;
      }

      Minecraft minecraft = Minecraft.getInstance();
      TooltipFlag tooltipFlag = minecraft.options.advancedItemTooltips ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL;
      Item.TooltipContext context = minecraft.level == null ? Item.TooltipContext.EMPTY : Item.TooltipContext.of(minecraft.level);
      List<Component> vanillaLines = stack.getTooltipLines(context, minecraft.player, tooltipFlag);
      ImmediatelyFastCompat.flushHudBatchingIfActive();
      try (ModernUiCompat.Guard ignored = ModernUiCompat.suppressTooltip()) {
         NightfallDragonTooltipRenderer.render(event.getGraphics(), event.getFont(), stack, vanillaLines, event.getX(), event.getY());
      }
      event.setCanceled(true);
   }
}
