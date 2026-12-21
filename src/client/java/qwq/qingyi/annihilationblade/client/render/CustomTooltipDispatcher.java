package qwq.qingyi.annihilationblade.client.render;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.client.annihilation_blade.TerminusTooltipEvents;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.InfinityStellarisTooltipEvents;
import qwq.qingyi.annihilationblade.client.nightfall_dragon.NightfallDragonTooltipEvents;
import qwq.qingyi.annihilationblade.modern_ui.ModernUiCompat;
import qwq.qingyi.annihilationblade.modern_ui.TooltipStackBridge;

/**
 * 模组自定义 Tooltip 统一调度中枢。
 * <p>
 * <ul>
 *   <li>支持 Phase 5~7 通过 {@link #registerHandler(CustomTooltipHandler)} 幂等注册 3.0 自定义渲染器，
 *       并保持对既有 2.9.4 三把武器渲染器的 100% 向后兼容；</li>
 *   <li>内置 {@link TooltipStackBridge} 空栈回溯机制，完整覆盖 JEI 29.54 / EMI / 第三方模组的组件 Tooltip 路径；</li>
 *   <li>绘制期自动启用可重入 {@link ModernUiCompat#suppressTooltip()} 退让守卫与重入保护，杜绝双层重影与递归死循环。</li>
 * </ul>
 */
public final class CustomTooltipDispatcher {
    /** 可插拔自定义 Tooltip 渲染处理器（供 3.0 武器模块按 {@code handlerId} 幂等注册）。 */
    public interface CustomTooltipHandler {
        String handlerId();

        boolean shouldHandle(ItemStack stack);

        /**
         * 执行当前帧自定义 Tooltip 渲染（调用方已切换至独立 Stratum 并处于 Modern UI 退让守卫内）。
         * 返回 {@code true} 表示本处理器已接管绘制。
         */
        boolean tryRender(
                GuiGraphicsExtractor graphics,
                Font font,
                ItemStack stack,
                int x,
                int y,
                @Nullable List<ClientTooltipComponent> vanillaComponents
        );
    }

    /** 其他物品 Tooltip 抑制拦截器（用于在粘滞锁定走廊内静默抑制相邻槽位提示，或通知外部提示到达以加速交叉淡出）。 */
    public interface OtherTooltipGuard {
        String guardId();

        /** 返回 {@code true} 表示静默抑制该无关物品 Tooltip；否则可记录通知并放行。 */
        boolean shouldSuppressOtherTooltip(int mouseX, int mouseY);
    }

    private static final List<CustomTooltipHandler> HANDLERS = new CopyOnWriteArrayList<>();
    private static final List<OtherTooltipGuard> OTHER_GUARDS = new CopyOnWriteArrayList<>();
    private static final TooltipStackBridge SHARED_BRIDGE = new TooltipStackBridge(CustomTooltipDispatcher::shouldIntercept);
    private static boolean dispatchingCustomTooltip;

    private CustomTooltipDispatcher() {
    }

    /** 按 {@code handlerId} 幂等注册高优先级 3.0 自定义 Tooltip 处理器。 */
    public static void registerHandler(@Nullable CustomTooltipHandler handler) {
        if (handler == null) {
            return;
        }
        HANDLERS.removeIf(existing -> existing.handlerId().equals(handler.handlerId()));
        HANDLERS.add(handler);
    }

    /** 按 {@code guardId} 幂等注册粘滞锁定期间的杂项 Tooltip 抑制守卫。 */
    public static void registerOtherTooltipGuard(@Nullable OtherTooltipGuard guard) {
        if (guard == null) {
            return;
        }
        OTHER_GUARDS.removeIf(existing -> existing.guardId().equals(guard.guardId()));
        OTHER_GUARDS.add(guard);
    }

    private static boolean shouldSuppressOtherTooltip(int x, int y) {
        if (OTHER_GUARDS.isEmpty()) {
            return false;
        }
        for (int i = 0; i < OTHER_GUARDS.size(); i++) {
            if (OTHER_GUARDS.get(i).shouldSuppressOtherTooltip(x, y)) {
                return true;
            }
        }
        return false;
    }

    /** 在任何知晓真实 {@link ItemStack} 的 Tooltip 入口刷新空栈桥接快照。 */
    public static void onItemTooltipSeen(@Nullable ItemStack stack, int mouseX, int mouseY) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        SHARED_BRIDGE.recordHoveredStack(stack, mouseX, mouseY);
    }

    /** 屏幕关闭或切换时清空空栈桥接快照，避免跨界面残留。 */
    public static void clearTransientState() {
        SHARED_BRIDGE.clear();
    }

    /** 拦截持有真实 {@link ItemStack} 的原版 / 容器 / JEI Tooltip 并调度至延迟渲染层。 */
    public static boolean scheduleTooltip(
            GuiGraphicsExtractor graphics,
            Font font,
            @Nullable ItemStack stack,
            int x,
            int y
    ) {
        return scheduleTooltip(graphics, font, stack, x, y, null);
    }

    private static boolean scheduleTooltip(
            GuiGraphicsExtractor graphics,
            Font font,
            @Nullable ItemStack stack,
            int x,
            int y,
            @Nullable List<ClientTooltipComponent> components
    ) {
        if (dispatchingCustomTooltip || graphics == null || font == null || stack == null || stack.isEmpty()) {
            return false;
        }
        if (!shouldIntercept(stack)) {
            return shouldSuppressOtherTooltip(x, y);
        }
        ItemStack snapshot = stack.copy();
        List<ClientTooltipComponent> componentSnapshot = components == null ? null : List.copyOf(components);
        ((GuiGraphicsExtractorAccess) graphics).annihilationbladeex$setDeferredTooltip(() ->
                renderGuarded(graphics, font, snapshot, x, y, componentSnapshot)
        );
        return true;
    }

    /**
     * 拦截底层无 {@link ItemStack} 的组件 Tooltip（供 EMI 或未直接命中 JEI Mixin 的模组路径兜底）。
     * 通过 {@link TooltipStackBridge} 三重校验安全找回目标武器栈，绝不误伤无关物品。
     */
    public static boolean tryInterceptComponentTooltip(
            GuiGraphicsExtractor graphics,
            Font font,
            @Nullable List<ClientTooltipComponent> components,
            int x,
            int y,
            boolean deferred
    ) {
        if (dispatchingCustomTooltip || graphics == null || font == null || components == null || components.isEmpty()) {
            return false;
        }
        ItemStack recovered = SHARED_BRIDGE.resolveHoveredStack(ItemStack.EMPTY, x, y, components);
        if (recovered.isEmpty() || !shouldIntercept(recovered)) {
            return shouldSuppressOtherTooltip(x, y);
        }
        if (deferred) {
            return scheduleTooltip(graphics, font, recovered, x, y, components);
        }
        renderGuarded(graphics, font, recovered.copy(), x, y, List.copyOf(components));
        return true;
    }

    public static List<Component> collectVanillaLines(ItemStack stack) {
        Minecraft minecraft = Minecraft.getInstance();
        TooltipFlag tooltipFlag = minecraft.options.advancedItemTooltips ? TooltipFlag.ADVANCED : TooltipFlag.NORMAL;
        Item.TooltipContext context = minecraft.level == null
                ? Item.TooltipContext.EMPTY
                : Item.TooltipContext.of(minecraft.level);
        return stack.getTooltipLines(context, minecraft.player, tooltipFlag);
    }

    public static boolean shouldIntercept(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        for (int i = 0; i < HANDLERS.size(); i++) {
            if (HANDLERS.get(i).shouldHandle(stack)) {
                return true;
            }
        }
        return InfinityStellarisTooltipEvents.shouldHandle(stack)
                || NightfallDragonTooltipEvents.shouldHandle(stack)
                || TerminusTooltipEvents.shouldHandle(stack);
    }

    private static void renderGuarded(
            GuiGraphicsExtractor graphics,
            Font font,
            ItemStack stack,
            int x,
            int y,
            @Nullable List<ClientTooltipComponent> vanillaComponents
    ) {
        if (dispatchingCustomTooltip) {
            return;
        }
        dispatchingCustomTooltip = true;
        try (ModernUiCompat.Guard ignored = ModernUiCompat.suppressTooltip()) {
            graphics.nextStratum();
            render(graphics, font, stack, x, y, vanillaComponents);
        } finally {
            dispatchingCustomTooltip = false;
        }
    }

    private static void render(
            GuiGraphicsExtractor graphics,
            Font font,
            ItemStack stack,
            int x,
            int y,
            @Nullable List<ClientTooltipComponent> vanillaComponents
    ) {
        for (int i = 0; i < HANDLERS.size(); i++) {
            CustomTooltipHandler handler = HANDLERS.get(i);
            if (handler.shouldHandle(stack)
                    && handler.tryRender(graphics, font, stack, x, y, vanillaComponents)) {
                return;
            }
        }
        if (InfinityStellarisTooltipEvents.tryRender(graphics, font, stack, x, y)) {
            return;
        }
        if (NightfallDragonTooltipEvents.tryRender(graphics, font, stack, x, y)) {
            return;
        }
        TerminusTooltipEvents.tryRender(graphics, font, stack, x, y);
    }
}
