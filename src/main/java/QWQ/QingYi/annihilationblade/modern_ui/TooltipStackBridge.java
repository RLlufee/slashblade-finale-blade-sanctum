package QWQ.QingYi.annihilationblade.modern_ui;

import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderTooltipEvent;

/**
 * 多武器通用 Tooltip JEI/EMI 空栈桥接器（Step T0.6）。
 * <p>
 * 部分 JEI / EMI 悬停路径会先以真实 {@link ItemStack} 派发 {@link RenderTooltipEvent.GatherComponents}，
 * 随后以 {@link ItemStack#EMPTY} 派发 {@link RenderTooltipEvent.Pre}。
 * 本桥接器以「220ms 有效期 + 光标 ±28px 邻近 + 首行纯文本标题匹配」三重校验安全找回目标武器栈，
 * 绝不误伤其他物品；各武器独立持有一个实例即可零干扰并行工作。
 */
@OnlyIn(Dist.CLIENT)
public final class TooltipStackBridge {
   private static final long BRIDGE_TTL_MS = 220L;
   private static final int MAX_CURSOR_DELTA_PX = 28;

   @Nullable
   private static volatile Field cachedTextSequenceField;
   private static volatile boolean textFieldLookedUp;

   private final Predicate<ItemStack> matcher;
   private ItemStack recentStack = ItemStack.EMPTY;
   private String recentPlainTitle = "";
   private int recentMouseX;
   private int recentMouseY;
   private long recentRecordMs;

   public TooltipStackBridge(Predicate<ItemStack> matcher) {
      this.matcher = matcher;
   }

   /** 在 {@code RenderTooltipEvent.GatherComponents} 阶段记录匹配武器的悬停快照。 */
   public void onGatherComponents(RenderTooltipEvent.GatherComponents event) {
      if (event == null) {
         return;
      }
      ItemStack stack = event.getItemStack();
      if (stack == null || stack.isEmpty() || !this.matcher.test(stack)) {
         return;
      }
      int mx = event.getScreenWidth() / 2;
      int my = event.getScreenHeight() / 2;
      Minecraft mc = Minecraft.getInstance();
      if (mc != null && mc.getWindow() != null && mc.mouseHandler != null) {
         int guiW = mc.getWindow().getGuiScaledWidth();
         int guiH = mc.getWindow().getGuiScaledHeight();
         int winW = Math.max(1, mc.getWindow().getScreenWidth());
         int winH = Math.max(1, mc.getWindow().getScreenHeight());
         mx = (int)(mc.mouseHandler.xpos() * guiW / (double)winW);
         my = (int)(mc.mouseHandler.ypos() * guiH / (double)winH);
      }
      this.recentStack = stack.copy();
      String raw = ChatFormatting.stripFormatting(stack.getHoverName().getString());
      this.recentPlainTitle = raw == null ? "" : raw.trim();
      this.recentMouseX = mx;
      this.recentMouseY = my;
      this.recentRecordMs = System.currentTimeMillis();
   }

   /** 解析 {@code RenderTooltipEvent.Pre} 实际悬停的目标武器栈（完整覆盖 JEI/EMI 空栈分支）。 */
   public ItemStack resolveHoveredStack(
      ItemStack eventStack,
      int mouseX,
      int mouseY,
      @Nullable List<ClientTooltipComponent> components
   ) {
      if (eventStack != null && !eventStack.isEmpty()) {
         if (this.matcher.test(eventStack)) {
            return eventStack;
         }
         // 玩家已切到其他真实物品，立即清空旧缓存，防止 220ms 窗口内串台到无栈自定义控件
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
      try {
         Field f = resolveTextSequenceField();
         if (f == null) {
            return null;
         }
         FormattedCharSequence seq = (FormattedCharSequence)f.get(textTooltip);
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
      } catch (Throwable ignored) {
         return null;
      }
   }

   @Nullable
   private static Field resolveTextSequenceField() {
      if (textFieldLookedUp) {
         return cachedTextSequenceField;
      }
      textFieldLookedUp = true;
      for (Field declared : ClientTextTooltip.class.getDeclaredFields()) {
         if (FormattedCharSequence.class.isAssignableFrom(declared.getType())) {
            declared.setAccessible(true);
            cachedTextSequenceField = declared;
            return declared;
         }
      }
      return null;
   }
}
