package qwq.qingyi.annihilationblade.client.infinity_stellaris;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.StellarisStickyTooltipController;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui.StellarisTooltipCompat;
import qwq.qingyi.annihilationblade.client.render.CustomTooltipDispatcher;
import qwq.qingyi.annihilationblade.client.render.ScreenInputRouter;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;

/**
 * 无尽星空掌中观测终端 Tooltip 与策略游戏式粘滞锁定事件路由
 * （MC 26.1.2 {@link CustomTooltipDispatcher} + {@link ScreenInputRouter} 适配版）。
 */
public final class InfinityStellarisTooltipEvents {
    private static boolean registered;

    private InfinityStellarisTooltipEvents() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;

        CustomTooltipDispatcher.registerHandler(new CustomTooltipDispatcher.CustomTooltipHandler() {
            @Override
            public String handlerId() {
                return "infinity_stellaris_30";
            }

            @Override
            public boolean shouldHandle(ItemStack stack) {
                return InfinityStellarisTooltipEvents.shouldHandle(stack);
            }

            @Override
            public boolean tryRender(
                    GuiGraphicsExtractor graphics,
                    Font font,
                    ItemStack stack,
                    int x,
                    int y,
                    @Nullable List<ClientTooltipComponent> vanillaComponents
            ) {
                return InfinityStellarisTooltipEvents.tryRender(graphics, font, stack, x, y);
            }
        });

        CustomTooltipDispatcher.registerOtherTooltipGuard(new CustomTooltipDispatcher.OtherTooltipGuard() {
            @Override
            public String guardId() {
                return "infinity_stellaris_sticky";
            }

            @Override
            public boolean shouldSuppressOtherTooltip(int mouseX, int mouseY) {
                if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
                    if (StellarisStickyTooltipController.INSTANCE.phase() != StellarisStickyTooltipController.PinPhase.IDLE) {
                        StellarisStickyTooltipController.INSTANCE.reset();
                    }
                    return false;
                }
                Minecraft mc = Minecraft.getInstance();
                Screen currentScreen = mc != null ? mc.screen : null;
                if (StellarisStickyTooltipController.INSTANCE.shouldSuppressOtherTooltip(currentScreen, mouseX, mouseY)) {
                    return true;
                }
                StellarisStickyTooltipController.INSTANCE.notifyOtherTooltipThisFrame();
                return false;
            }
        });

        ScreenInputRouter.registerListener(new ScreenInputRouter.ScreenInteractionListener() {
            @Override
            public String listenerId() {
                return "infinity_stellaris_sticky";
            }

            @Override
            public void onAfterExtract(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float tickDelta) {
                handleScreenRenderPost(screen, graphics, mouseX, mouseY);
            }

            @Override
            public void onScreenRemove(Screen screen) {
                StellarisStickyTooltipController.INSTANCE.reset();
                StellarisTooltipCompat.clear();
            }

            @Override
            public boolean onMouseClick(Screen screen, MouseButtonEvent event) {
                if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
                    return false;
                }
                EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
                return StellarisStickyTooltipController.INSTANCE.onMouseButtonPressed(
                        screen,
                        event.x(),
                        event.y(),
                        event.button(),
                        cfg.tooltipStickyPinEnabled(),
                        cfg.tooltipBlackHolePreviewEnabled()
                );
            }

            @Override
            public boolean onMouseRelease(Screen screen, MouseButtonEvent event) {
                if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
                    return false;
                }
                return StellarisStickyTooltipController.INSTANCE.onMouseButtonReleased(
                        screen,
                        event.x(),
                        event.y(),
                        event.button()
                );
            }

            @Override
            public boolean onMouseDrag(Screen screen, MouseButtonEvent event, double horizontalAmount, double verticalAmount) {
                if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
                    return false;
                }
                return StellarisStickyTooltipController.INSTANCE.onMouseDragged(
                        screen,
                        event.x(),
                        event.y(),
                        event.button()
                );
            }

            @Override
            public boolean onMouseScroll(
                    Screen screen,
                    double mouseX,
                    double mouseY,
                    double horizontalAmount,
                    double verticalAmount
            ) {
                if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
                    return false;
                }
                EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
                return StellarisStickyTooltipController.INSTANCE.onMouseScrolled(
                        screen,
                        mouseX,
                        mouseY,
                        verticalAmount,
                        cfg.tooltipStickyPinEnabled()
                );
            }

            @Override
            public boolean onKeyPress(Screen screen, KeyEvent event) {
                return StellarisStickyTooltipController.INSTANCE.onKeyPressed(event.key());
            }

            @Override
            public boolean onKeyRelease(Screen screen, KeyEvent event) {
                return StellarisStickyTooltipController.INSTANCE.onKeyReleased(event.key());
            }
        });
    }

    public static boolean shouldHandle(ItemStack stack) {
        return ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()
                && InfinityStellarisItemSupport.isInfinityStellaris(stack);
    }

    public static boolean tryRender(GuiGraphicsExtractor graphics, Font font, ItemStack stack, int x, int y) {
        if (!shouldHandle(stack)) {
            if (StellarisStickyTooltipController.INSTANCE.phase() != StellarisStickyTooltipController.PinPhase.IDLE) {
                StellarisStickyTooltipController.INSTANCE.reset();
            }
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        Screen currentScreen = mc != null ? mc.screen : null;
        EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
        boolean stickyEnabled = cfg.tooltipStickyPinEnabled();
        float chargeSec = cfg.tooltipStickyChargeSeconds();
        boolean liveBhAllowed = cfg.tooltipBlackHolePreviewEnabled();
        List<Component> titleOnly = List.of(stack.getHoverName());

        InfinityStellarisTooltipRenderer.ComputedLayout layout = InfinityStellarisTooltipRenderer.computeLayout(
                graphics.guiWidth(),
                graphics.guiHeight(),
                font,
                stack,
                x,
                y
        );

        boolean delegatedToPinnedPost = StellarisStickyTooltipController.INSTANCE.onBladeTooltipHovered(
                currentScreen,
                stack,
                titleOnly,
                layout.geometry(),
                x,
                y,
                stickyEnabled,
                chargeSec,
                liveBhAllowed
        );

        if (delegatedToPinnedPost) {
            return true;
        }

        try (StellarisTooltipCompat.Guard ignored = StellarisTooltipCompat.suppressModernUi()) {
            StellarisStickyTooltipController.FrameInteraction interaction =
                    StellarisStickyTooltipController.INSTANCE.snapshotInteraction(liveBhAllowed);
            InfinityStellarisTooltipRenderer.renderWithLayout(
                    graphics,
                    font,
                    stack,
                    titleOnly,
                    layout,
                    x,
                    y,
                    interaction
            );
            return true;
        }
    }

    private static void handleScreenRenderPost(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
            if (StellarisStickyTooltipController.INSTANCE.phase() != StellarisStickyTooltipController.PinPhase.IDLE) {
                StellarisStickyTooltipController.INSTANCE.reset();
            }
            return;
        }

        EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
        boolean liveBhAllowed = cfg.tooltipBlackHolePreviewEnabled();
        boolean shouldDrawPinned = StellarisStickyTooltipController.INSTANCE.tickOnScreenRenderPost(
                screen,
                mouseX,
                mouseY,
                cfg.tooltipStickyPinEnabled(),
                liveBhAllowed
        );
        if (!shouldDrawPinned) {
            return;
        }

        StellarisStickyTooltipController controller = StellarisStickyTooltipController.INSTANCE;
        StellarisStickyTooltipController.PinnedGeometry geom = controller.renderPostGeometry();
        ItemStack postStack = controller.renderPostStack();
        Minecraft mc = Minecraft.getInstance();
        if (geom == null || postStack.isEmpty() || mc == null || mc.font == null) {
            controller.unpin();
            return;
        }

        try (StellarisTooltipCompat.Guard ignored = StellarisTooltipCompat.suppressModernUi()) {
            StellarisStickyTooltipController.FrameInteraction interaction = controller.snapshotInteraction(liveBhAllowed);
            if (interaction.visibilityAlpha() <= 0.002F) {
                return;
            }
            InfinityStellarisTooltipRenderer.renderPinned(
                    graphics,
                    mc.font,
                    postStack,
                    controller.renderPostTitle(),
                    geom,
                    mouseX,
                    mouseY,
                    interaction
            );
            if (controller.isPinned()) {
                controller.markRenderedPinnedThisFrame();
            }
        }
    }
}
