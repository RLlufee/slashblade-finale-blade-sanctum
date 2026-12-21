package qwq.qingyi.annihilationblade.client.render;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Fabric 26.1.2 屏幕渲染与鼠标/键盘/滚轮输入统一路由器（替代 NeoForge {@code ScreenEvent.*}）。
 * <p>
 * <ul>
 *   <li>基于 {@link ScreenEvents#AFTER_INIT} 为每个界面绑定提取前后回调、关闭回调以及点击/滚轮/按键拦截；</li>
 *   <li>无活跃监听器时 O(1) 返回 {@code true} 放行，与 JEI 29.54、MouseTweaks 与原版容器快捷键零冲突；</li>
 *   <li>屏幕关闭时自动清理 {@link CustomTooltipDispatcher} 的临时空栈桥接快照。</li>
 * </ul>
 */
public final class ScreenInputRouter {
    /** 屏幕级交互与钉住 Tooltip 监听器（由各武器 3.0 Tooltip 模块按 {@code listenerId} 幂等注册）。 */
    public interface ScreenInteractionListener {
        String listenerId();

        default void onBeforeExtract(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float tickDelta) {
        }

        default void onAfterExtract(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float tickDelta) {
        }

        default void onScreenRemove(Screen screen) {
        }

        /** 返回 {@code true} 表示消费本次点击事件并阻止透传给底层容器 / JEI。 */
        default boolean onMouseClick(Screen screen, MouseButtonEvent event) {
            return false;
        }

        /** 返回 {@code true} 表示消费本次鼠标抬起事件（与按下成对拦截，防止 JEI 查配方等抬起触发误穿）。 */
        default boolean onMouseRelease(Screen screen, MouseButtonEvent event) {
            return false;
        }

        /** 返回 {@code true} 表示消费本次鼠标拖拽事件。 */
        default boolean onMouseDrag(Screen screen, MouseButtonEvent event, double horizontalAmount, double verticalAmount) {
            return false;
        }

        /** 返回 {@code true} 表示消费本次滚轮事件并阻止透传给底层容器 / MouseTweaks / JEI 翻页。 */
        default boolean onMouseScroll(
                Screen screen,
                double mouseX,
                double mouseY,
                double horizontalAmount,
                double verticalAmount
        ) {
            return false;
        }

        /** 返回 {@code true} 表示消费本次按键事件并阻止透传给原版界面。 */
        default boolean onKeyPress(Screen screen, KeyEvent event) {
            return false;
        }

        /** 返回 {@code true} 表示消费本次按键抬起事件（与按下成对拦截，防 ESC 误关容器）。 */
        default boolean onKeyRelease(Screen screen, KeyEvent event) {
            return false;
        }
    }

    private static final List<ScreenInteractionListener> LISTENERS = new CopyOnWriteArrayList<>();
    private static boolean registered;

    private ScreenInputRouter() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            ScreenEvents.beforeExtract(screen).register((scr, graphics, mouseX, mouseY, tickDelta) -> {
                if (LISTENERS.isEmpty()) {
                    return;
                }
                for (int i = 0; i < LISTENERS.size(); i++) {
                    LISTENERS.get(i).onBeforeExtract(scr, graphics, mouseX, mouseY, tickDelta);
                }
            });

            ScreenEvents.afterExtract(screen).register((scr, graphics, mouseX, mouseY, tickDelta) -> {
                if (LISTENERS.isEmpty()) {
                    return;
                }
                for (int i = 0; i < LISTENERS.size(); i++) {
                    LISTENERS.get(i).onAfterExtract(scr, graphics, mouseX, mouseY, tickDelta);
                }
            });

            ScreenEvents.remove(screen).register(scr -> {
                CustomTooltipDispatcher.clearTransientState();
                if (LISTENERS.isEmpty()) {
                    return;
                }
                for (int i = 0; i < LISTENERS.size(); i++) {
                    LISTENERS.get(i).onScreenRemove(scr);
                }
            });

            ScreenMouseEvents.allowMouseClick(screen).register((scr, event) -> {
                if (LISTENERS.isEmpty()) {
                    return true;
                }
                for (int i = 0; i < LISTENERS.size(); i++) {
                    if (LISTENERS.get(i).onMouseClick(scr, event)) {
                        return false;
                    }
                }
                return true;
            });

            ScreenMouseEvents.allowMouseRelease(screen).register((scr, event) -> {
                if (LISTENERS.isEmpty()) {
                    return true;
                }
                for (int i = 0; i < LISTENERS.size(); i++) {
                    if (LISTENERS.get(i).onMouseRelease(scr, event)) {
                        return false;
                    }
                }
                return true;
            });

            ScreenMouseEvents.allowMouseDrag(screen).register((scr, event, horizontalAmount, verticalAmount) -> {
                if (LISTENERS.isEmpty()) {
                    return true;
                }
                for (int i = 0; i < LISTENERS.size(); i++) {
                    if (LISTENERS.get(i).onMouseDrag(scr, event, horizontalAmount, verticalAmount)) {
                        return false;
                    }
                }
                return true;
            });

            ScreenMouseEvents.allowMouseScroll(screen).register((scr, mouseX, mouseY, horizontalAmount, verticalAmount) -> {
                if (LISTENERS.isEmpty()) {
                    return true;
                }
                for (int i = 0; i < LISTENERS.size(); i++) {
                    if (LISTENERS.get(i).onMouseScroll(scr, mouseX, mouseY, horizontalAmount, verticalAmount)) {
                        return false;
                    }
                }
                return true;
            });

            ScreenKeyboardEvents.allowKeyPress(screen).register((scr, event) -> {
                if (LISTENERS.isEmpty()) {
                    return true;
                }
                for (int i = 0; i < LISTENERS.size(); i++) {
                    if (LISTENERS.get(i).onKeyPress(scr, event)) {
                        return false;
                    }
                }
                return true;
            });

            ScreenKeyboardEvents.allowKeyRelease(screen).register((scr, event) -> {
                if (LISTENERS.isEmpty()) {
                    return true;
                }
                for (int i = 0; i < LISTENERS.size(); i++) {
                    if (LISTENERS.get(i).onKeyRelease(scr, event)) {
                        return false;
                    }
                }
                return true;
            });
        });
    }

    public static void registerListener(@Nullable ScreenInteractionListener listener) {
        if (listener == null) {
            return;
        }
        LISTENERS.removeIf(existing -> existing.listenerId().equals(listener.listenerId()));
        LISTENERS.add(listener);
    }

    public static int listenerCount() {
        return LISTENERS.size();
    }
}
