package qwq.qingyi.annihilationblade.client.mixin;

import com.mojang.datafixers.util.Either;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.client.render.CustomTooltipDispatcher;

/**
 * JEI 29.54+ Fabric 可选 Tooltip 桥接 Mixin（{@link Pseudo} + {@code require = 0}，未安装 JEI 时零开销静默跳过）。
 * <p>
 * JEI Fabric 26.1.2 的 {@code RenderHelper#renderTooltip} 两个重载直接持有真实 {@link ItemStack}，
 * 随后会展开为 {@code List<ClientTooltipComponent>} 走底层 {@code setTooltipForNextFrameInternal / tooltip}，
 * 绕过原版 {@code ItemStack} 重载。此处同步喂入空栈桥接快照并在命中模组武器时直接接管，彻底消除双层重影边框。
 */
@Pseudo
@Mixin(targets = "mezz.jei.fabric.platform.RenderHelper", remap = false)
public abstract class JeiTooltipBridgeMixin {
    @Inject(
            method = "renderTooltip(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Ljava/util/List;IILnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void annihilationbladeex$interceptJeiTooltip6(
            GuiGraphicsExtractor graphics,
            List<Either<FormattedText, TooltipComponent>> elements,
            int x,
            int y,
            Font font,
            ItemStack stack,
            CallbackInfo ci
    ) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        CustomTooltipDispatcher.onItemTooltipSeen(stack, x, y);
        if (CustomTooltipDispatcher.scheduleTooltip(graphics, font, stack, x, y)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "renderTooltip(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Ljava/util/List;IILnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private void annihilationbladeex$interceptJeiTooltip7(
            GuiGraphicsExtractor graphics,
            List<Either<FormattedText, TooltipComponent>> elements,
            int x,
            int y,
            Font font,
            ItemStack stack,
            ClientTooltipPositioner positioner,
            CallbackInfo ci
    ) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        CustomTooltipDispatcher.onItemTooltipSeen(stack, x, y);
        if (CustomTooltipDispatcher.scheduleTooltip(graphics, font, stack, x, y)) {
            ci.cancel();
        }
    }
}
