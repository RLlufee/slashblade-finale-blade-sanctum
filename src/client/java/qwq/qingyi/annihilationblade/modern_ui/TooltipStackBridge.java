package qwq.qingyi.annihilationblade.modern_ui;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 多武器通用 Tooltip JEI / EMI 空栈桥接器（Fabric 26.1.2 零反射版）。
 * <p>
 * 部分 JEI / EMI / 第三方模组悬停路径会先在高层持有真实 {@link ItemStack}，随后仅携带
 * {@code List<ClientTooltipComponent>} 调用底层 {@code setTooltipForNextFrameInternal / tooltip}。
 * 本桥接器以「220ms 有效期 + 光标 ±28px 邻近 + 首行纯文本标题匹配」三重校验安全找回目标武器栈，
 * 绝不误伤其他物品；借助 {@code annihilationbladeex.classtweaker} 直接读取 {@link ClientTextTooltip#text} 实现零反射。
 */
public final class TooltipStackBridge {
    private static final long BRIDGE_TTL_MS = 220L;
    private static final int MAX_CURSOR_DELTA_PX = 28;

    private final Predicate<ItemStack> matcher;
    private ItemStack recentStack = ItemStack.EMPTY;
    private String recentPlainTitle = "";
    private int recentMouseX;
    private int recentMouseY;
    private long recentRecordMs;

    public TooltipStackBridge(Predicate<ItemStack> matcher) {
        this.matcher = matcher;
    }

    /** 记录匹配目标武器的悬停快照（若坐标无效则自动从客户端鼠标位置反推 GUI 逻辑坐标）。 */
    public void recordHoveredStack(@Nullable ItemStack stack, int mouseX, int mouseY) {
        if (stack == null || stack.isEmpty() || !this.matcher.test(stack)) {
            return;
        }
        int mx = mouseX;
        int my = mouseY;
        if (mx < 0 || my < 0) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getWindow() != null && mc.mouseHandler != null) {
                int guiW = mc.getWindow().getGuiScaledWidth();
                int guiH = mc.getWindow().getGuiScaledHeight();
                int winW = Math.max(1, mc.getWindow().getScreenWidth());
                int winH = Math.max(1, mc.getWindow().getScreenHeight());
                mx = (int) (mc.mouseHandler.xpos() * guiW / (double) winW);
                my = (int) (mc.mouseHandler.ypos() * guiH / (double) winH);
            }
        }
        this.recentStack = stack.copy();
        String raw = ChatFormatting.stripFormatting(stack.getHoverName().getString());
        this.recentPlainTitle = raw == null ? "" : raw.trim();
        this.recentMouseX = mx;
        this.recentMouseY = my;
        this.recentRecordMs = System.currentTimeMillis();
    }

    /** 解析实际悬停的目标武器栈（完整覆盖 JEI / EMI / 第三方模组空栈分支）。 */
    public ItemStack resolveHoveredStack(
            @Nullable ItemStack eventStack,
            int mouseX,
            int mouseY,
            @Nullable List<ClientTooltipComponent> components
    ) {
        if (eventStack != null && !eventStack.isEmpty()) {
            if (this.matcher.test(eventStack)) {
                return eventStack;
            }
            this.recentStack = ItemStack.EMPTY;
            return ItemStack.EMPTY;
        }
        if (this.recentStack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        long age = System.currentTimeMillis() - this.recentRecordMs;
        if (age < 0L || age > BRIDGE_TTL_MS) {
            this.recentStack = ItemStack.EMPTY;
            return ItemStack.EMPTY;
        }
        if (Math.abs(mouseX - this.recentMouseX) > MAX_CURSOR_DELTA_PX
                || Math.abs(mouseY - this.recentMouseY) > MAX_CURSOR_DELTA_PX) {
            return ItemStack.EMPTY;
        }
        if (components == null || components.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (!this.recentPlainTitle.isEmpty()) {
            String firstLine = null;
            int scanLimit = Math.min(2, components.size());
            for (int i = 0; i < scanLimit && firstLine == null; i++) {
                firstLine = extractFirstComponentText(components.get(i));
            }
            if (firstLine != null && !firstLine.isEmpty() && !firstLine.contains(this.recentPlainTitle)) {
                return ItemStack.EMPTY;
            }
        }
        return this.recentStack;
    }

    public void clear() {
        this.recentStack = ItemStack.EMPTY;
        this.recentPlainTitle = "";
        this.recentRecordMs = 0L;
    }

    @Nullable
    private static String extractFirstComponentText(ClientTooltipComponent component) {
        if (!(component instanceof ClientTextTooltip textTooltip)) {
            return null;
        }
        FormattedCharSequence seq = textTooltip.text;
        if (seq == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        seq.accept((idx, style, codePoint) -> {
            sb.appendCodePoint(codePoint);
            return true;
        });
        String plain = ChatFormatting.stripFormatting(sb.toString());
        return plain == null ? null : plain.trim();
    }
}
