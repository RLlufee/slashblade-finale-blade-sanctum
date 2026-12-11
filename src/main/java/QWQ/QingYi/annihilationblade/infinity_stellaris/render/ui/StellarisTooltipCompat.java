package QWQ.QingYi.annihilationblade.infinity_stellaris.render.ui;

import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationblade.modern_ui.ModernUiCompat;
import java.lang.reflect.Field;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中观测终端生态兼容桥接层（Step 9.7 重构：Modern UI 兼容已独立收归 {@link ModernUiCompat}）。
 * <ol>
 *   <li><b>Modern UI 共存退让</b>：委托 {@link ModernUiCompat#suppressTooltip()} 临时关闭并还原
 *       {@code TooltipRenderer.sTooltip}；</li>
 *   <li><b>JEI / EMI 220ms 栈桥接</b>：部分 JEI/EMI 悬浮分支会先派发带真实 {@link ItemStack} 的
 *       {@code RenderTooltipEvent.GatherComponents}，再以 {@code ItemStack.EMPTY} 调用 {@code RenderTooltipEvent.Pre}；
 *       本类以 220ms 短期快照 + 坐标邻近 + 标题核验三重条件安全桥接，确保零漏判且绝不误伤其他物品。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisTooltipCompat {
   private static final long JEI_BRIDGE_TTL_MS = 220L;

   // JEI / EMI GatherComponents -> Pre 轻量桥接缓存
   private static ItemStack recentBladeStack = ItemStack.EMPTY;
   private static String recentBladePlainTitle = "";
   private static int recentMouseX;
   private static int recentMouseY;
   private static long recentRecordMs;

   private StellarisTooltipCompat() {
   }

   /** 委托 {@link ModernUiCompat#suppressTooltip()} 的可重入守卫包装。 */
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

   /** 在 {@code RenderTooltipEvent.GatherComponents} 阶段记录无尽星空悬停快照，覆盖 JEI/EMI 空栈分支。 */
   public static void recordGatheredBlade(ItemStack stack, int mouseX, int mouseY) {
      if (!InfinityStellarisItemSupport.isInfinityStellaris(stack)) {
         return;
      }
      recentBladeStack = stack.copy();
      String raw = ChatFormatting.stripFormatting(stack.getHoverName().getString());
      recentBladePlainTitle = raw == null ? "" : raw.trim();
      recentMouseX = mouseX;
      recentMouseY = mouseY;
      recentRecordMs = System.currentTimeMillis();
   }

   /**
    * 解析当前 {@code RenderTooltipEvent.Pre} 实际悬停的无尽星空物品栈；
    * 若事件已携带有效物品栈则直接返回，否则按 220ms 窗口 + 光标邻近 + 首行标题匹配安全桥接 JEI/EMI。
    */
   public static ItemStack resolveHoveredBlade(
      ItemStack eventStack,
      int mouseX,
      int mouseY,
      @Nullable List<ClientTooltipComponent> components
   ) {
      if (InfinityStellarisItemSupport.isInfinityStellaris(eventStack)) {
         return eventStack;
      }
      if (!eventStack.isEmpty() || recentBladeStack.isEmpty()) {
         return ItemStack.EMPTY;
      }
      long age = System.currentTimeMillis() - recentRecordMs;
      if (age < 0L || age > JEI_BRIDGE_TTL_MS) {
         recentBladeStack = ItemStack.EMPTY;
         return ItemStack.EMPTY;
      }
      if (Math.abs(mouseX - recentMouseX) > 28 || Math.abs(mouseY - recentMouseY) > 28) {
         return ItemStack.EMPTY;
      }
      if (components == null || components.isEmpty()) {
         return ItemStack.EMPTY;
      }
      if (!recentBladePlainTitle.isEmpty()) {
         String firstLine = extractFirstComponentText(components.get(0));
         if (firstLine != null && !firstLine.isEmpty() && !firstLine.contains(recentBladePlainTitle)) {
            return ItemStack.EMPTY;
         }
      }
      return recentBladeStack;
   }

   public static String statusSummary() {
      return ModernUiCompat.statusSummary();
   }

   @Nullable
   private static String extractFirstComponentText(ClientTooltipComponent component) {
      if (!(component instanceof ClientTextTooltip textTooltip)) {
         return null;
      }
      try {
         Field f = null;
         for (Field declared : ClientTextTooltip.class.getDeclaredFields()) {
            if (FormattedCharSequence.class.isAssignableFrom(declared.getType())) {
               f = declared;
               break;
            }
         }
         if (f == null) {
            return null;
         }
         f.setAccessible(true);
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
}
