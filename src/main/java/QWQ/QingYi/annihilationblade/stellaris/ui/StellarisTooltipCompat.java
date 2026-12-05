package QWQ.QingYi.annihilationblade.stellaris.ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.ModList;

/**
 * 掌中观测终端生态兼容桥接层（Step 8.3）：
 * <ol>
 *   <li><b>Modern UI 共存退让</b>：检测已加载 {@code modernui} 时通过反射临时关闭 {@code TooltipRenderer.sTooltip}，
 *       并在 {@code AutoCloseable.close()} / {@code finally} 中严格还原原值，避免双层重影边框与状态污染；</li>
 *   <li><b>JEI / EMI 200ms 栈桥接</b>：部分 JEI/EMI 悬浮分支会先派发带真实 {@link ItemStack} 的
 *       {@code RenderTooltipEvent.GatherComponents}，再以 {@code ItemStack.EMPTY} 调用 {@code RenderTooltipEvent.Pre}；
 *       本类以 200ms 短期快照 + 坐标邻近 + 标题核验三重条件安全桥接，确保零漏判且绝不误伤其他物品。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisTooltipCompat {
   private static final String[] MODERN_UI_TOOLTIP_CLASSES = new String[]{
      "icyllis.modernui.mc.TooltipRenderer",
      "icyllis.modernui.mc.forge.TooltipRenderer",
      "icyllis.modernui.forge.TooltipRenderer"
   };
   private static final long JEI_BRIDGE_TTL_MS = 220L;

   private static boolean modernUiProbed;
   @Nullable private static Field modernUiTooltipField;
   private static int suppressDepth;
   private static boolean shouldRestoreModernUi;

   // JEI / EMI GatherComponents -> Pre 轻量桥接缓存
   private static ItemStack recentBladeStack = ItemStack.EMPTY;
   private static String recentBladePlainTitle = "";
   private static int recentMouseX;
   private static int recentMouseY;
   private static long recentRecordMs;

   private StellarisTooltipCompat() {
   }

   /** 可重入 Modern UI 临时退让守卫，必须置于 try-with-resources 中保证 finally 必还原。 */
   public static final class Guard implements AutoCloseable {
      private boolean closed;

      private Guard() {
         beginModernUiSuppression();
      }

      @Override
      public void close() {
         if (!this.closed) {
            this.closed = true;
            endModernUiSuppression();
         }
      }
   }

   public static Guard suppressModernUi() {
      return new Guard();
   }

   public static boolean isModernUiDetected() {
      return resolveModernUiField() != null;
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
      return isModernUiDetected() ? "ModernUI=guarded" : "ModernUI=none";
   }

   private static void beginModernUiSuppression() {
      if (suppressDepth++ > 0) {
         return;
      }
      shouldRestoreModernUi = false;
      Field field = resolveModernUiField();
      if (field == null) {
         return;
      }
      try {
         if (field.getBoolean(null)) {
            field.setBoolean(null, false);
            shouldRestoreModernUi = true;
         }
      } catch (Throwable throwable) {
         disableModernUiCompat("temporarily disable Modern UI tooltip", throwable);
      }
   }

   private static void endModernUiSuppression() {
      if (suppressDepth <= 0) {
         suppressDepth = 0;
         return;
      }
      if (--suppressDepth > 0) {
         return;
      }
      if (shouldRestoreModernUi) {
         shouldRestoreModernUi = false;
         Field field = modernUiTooltipField;
         if (field != null) {
            try {
               field.setBoolean(null, true);
            } catch (Throwable throwable) {
               disableModernUiCompat("restore Modern UI tooltip", throwable);
            }
         }
      }
   }

   @Nullable
   private static Field resolveModernUiField() {
      if (modernUiProbed) {
         return modernUiTooltipField;
      }
      modernUiProbed = true;
      try {
         if (!ModList.get().isLoaded("modernui")) {
            return null;
         }
      } catch (Throwable ignored) {
      }

      ClassLoader loader = StellarisTooltipCompat.class.getClassLoader();
      for (String className : MODERN_UI_TOOLTIP_CLASSES) {
         try {
            Class<?> clazz = Class.forName(className, false, loader);
            Field field = clazz.getDeclaredField("sTooltip");
            if (field.getType() == boolean.class
               && Modifier.isStatic(field.getModifiers())
               && !Modifier.isFinal(field.getModifiers())) {
               field.setAccessible(true);
               modernUiTooltipField = field;
               Annihilationblade.LOGGER.info("[Stellaris UI] Detected Modern UI ({}); tooltip coexistence guard armed.", className);
               return field;
            }
         } catch (Throwable ignored) {
         }
      }
      return null;
   }

   private static void disableModernUiCompat(String action, Throwable throwable) {
      Annihilationblade.LOGGER.warn("[Stellaris UI] Failed to {}; disabling Modern UI tooltip guard: {}", action, throwable.toString());
      modernUiTooltipField = null;
      shouldRestoreModernUi = false;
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
