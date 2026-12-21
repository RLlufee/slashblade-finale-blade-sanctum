package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui;

import java.util.List;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import qwq.qingyi.annihilationblade.modern_ui.ModernUiCompat;
import qwq.qingyi.annihilationblade.modern_ui.TooltipStackBridge;

/**
 * 掌中观测终端生态兼容桥接层（委托共享 {@link ModernUiCompat} 与 {@link TooltipStackBridge}）。
 */
public final class StellarisTooltipCompat {
    private static final TooltipStackBridge BRIDGE = new TooltipStackBridge(InfinityStellarisItemSupport::isInfinityStellaris);

    private StellarisTooltipCompat() {
    }

    public static final class Guard implements AutoCloseable {
        private final ModernUiCompat.Guard delegate;

        private Guard() {
            this.delegate = ModernUiCompat.suppressTooltip();
        }

        @Override
        public void close() {
            this.delegate.close();
        }
    }

    public static Guard suppressModernUi() {
        return new Guard();
    }

    public static boolean isModernUiDetected() {
        return ModernUiCompat.isTooltipDetected();
    }

    public static void recordGatheredBlade(ItemStack stack, int mouseX, int mouseY) {
        BRIDGE.recordHoveredStack(stack, mouseX, mouseY);
    }

    public static ItemStack resolveHoveredBlade(
            ItemStack eventStack,
            int mouseX,
            int mouseY,
            @Nullable List<ClientTooltipComponent> components
    ) {
        return BRIDGE.resolveHoveredStack(eventStack, mouseX, mouseY, components);
    }

    public static void clear() {
        BRIDGE.clear();
    }

    public static String statusSummary() {
        return ModernUiCompat.statusSummary();
    }
}
