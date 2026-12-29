package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.nightfall_dragon.client.NightfallTooltipEvents;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 魔龙夜陨 Tooltip 3.0 {@code GuiGraphics#renderTooltipInternal} 前置接管钩子。
 * <p>
 * 以较高优先级在 Modern UI 与原版 Tooltip 背景绘制之前判定魔龙夜陨悬停帧，
 * 避免双层边框重影并覆盖绕过部分事件层的特殊渲染路径；未命中时放行原流程。
 */
@Mixin(value = GuiGraphics.class, priority = 950)
public abstract class NightfallGuiTooltipMixin {
   @Shadow(remap = false)
   private ItemStack tooltipStack;

   @Inject(
      method = "renderTooltipInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;)V",
      at = @At("HEAD"),
      cancellable = true
   )
   private void annihilationblade$interceptNightfallTooltip(
      Font font,
      List<ClientTooltipComponent> components,
      int x,
      int y,
      ClientTooltipPositioner positioner,
      CallbackInfo ci
   ) {
      if (NightfallTooltipEvents.tryInterceptGuiTooltip(
         (GuiGraphics)(Object)this, font, this.tooltipStack, components, x, y
      )) {
         ci.cancel();
      }
   }
}
