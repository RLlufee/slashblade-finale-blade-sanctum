package QWQ.QingYi.annihilationblade.modern_ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import javax.annotation.Nullable;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.ModList;

/**
 * Modern UI 双向兼容统一门面（独立收敛于 {@code modern_ui/} 子包，降低全仓维护耦合）。
 * <p>
 * 负责两项核心兼容职责：
 * <ol>
 *   <li><b>Tooltip 共存退让</b>：检测已加载 {@code modernui} 时，通过可重入 {@link Guard} 临时关闭
 *       {@code TooltipRenderer.sTooltip} 并在 {@code finally} 中严格还原，杜绝双层重影边框；</li>
 *   <li><b>现代矢量文本引擎探测</b>：安全探测 Modern UI 及其现代文本引擎（{@code isTextEngineEnabled()}）是否启用，
 *       仅在已装且启用时解锁黑洞视界内部 3D 潮汐拉伸圣典铭文彩蛋，未安装或关闭文本引擎时零开销静默跳过。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class ModernUiCompat {
   private static final String MOD_ID = "modernui";

   private static final String[] TOOLTIP_RENDERER_CLASSES = new String[]{
      "icyllis.modernui.mc.TooltipRenderer",
      "icyllis.modernui.mc.forge.TooltipRenderer",
      "icyllis.modernui.forge.TooltipRenderer"
   };

   private static final String[] MODERN_UI_MOD_CLASSES = new String[]{
      "icyllis.modernui.mc.ModernUIMod",
      "icyllis.modernui.mc.forge.ModernUIForge",
      "icyllis.modernui.forge.ModernUIForge"
   };

   private static final String[] TEXT_RENDERER_CLASSES = new String[]{
      "icyllis.modernui.mc.text.ModernTextRenderer",
      "icyllis.modernui.textmc.ModernTextRenderer"
   };

   private static boolean modChecked;
   private static boolean modLoaded;

   private static boolean tooltipProbed;
   @Nullable private static Field tooltipEnabledField;
   private static int suppressDepth;
   private static boolean shouldRestoreTooltip;

   private static boolean textEngineProbed;
   private static boolean textEngineActive;

   private ModernUiCompat() {
   }

   /** 可重入 Modern UI Tooltip 临时退让守卫，必须置于 try-with-resources 中确保 finally 必还原。 */
   public static final class Guard implements AutoCloseable {
      private boolean closed;

      private Guard() {
         beginTooltipSuppression();
      }

      @Override
      public void close() {
         if (!this.closed) {
            this.closed = true;
            endTooltipSuppression();
         }
      }
   }

   /** 检测当前客户端整合包是否已加载 Modern UI 模组。 */
   public static boolean isModLoaded() {
      if (!modChecked) {
         modChecked = true;
         try {
            modLoaded = ModList.get().isLoaded(MOD_ID);
         } catch (Throwable ignored) {
            modLoaded = false;
         }
      }
      return modLoaded;
   }

   /** 是否成功定位到 Modern UI 的 Tooltip 开关字段（可用于共存退让）。 */
   public static boolean isTooltipDetected() {
      return resolveTooltipField() != null;
   }

   /**
    * 判断当前客户端是否安装了 Modern UI 且其原生 Tooltip 渲染处于启用状态。
    * <p>
    * 用于湮灭之刃 Tooltip 经 E 键奇点坍缩暂时禁用后的回退分流：
    * 若返回 {@code true} 则放行由 Modern UI 接管渲染；返回 {@code false} 则彻底不显示 Tooltip。
    */
   public static boolean isTooltipEnabled() {
      if (!isModLoaded()) {
         return false;
      }
      Field field = resolveTooltipField();
      if (field == null) {
         // 已安装 Modern UI 但字段名可能随改版变动时，默认视为启用并交还给 Modern UI
         return true;
      }
      try {
         // 若恰处于本 Mod 临时退让守卫内，按退让前记录的真实开启状态返回
         if (suppressDepth > 0) {
            return shouldRestoreTooltip;
         }
         return field.getBoolean(null);
      } catch (Throwable ignored) {
         return true;
      }
   }

   /**
    * 检测 Modern UI 现代矢量文本引擎是否处于可用开启状态。
    * <p>
    * 仅当整合包已安装 {@code modernui} 且玩家未在其配置中禁用现代文本引擎时返回 {@code true}。
    */
   public static boolean isTextEngineActive() {
      if (textEngineProbed) {
         return textEngineActive;
      }
      textEngineProbed = true;
      textEngineActive = probeTextEngineActive();
      return textEngineActive;
   }

   /** 临时退让 Modern UI Tooltip 渲染（支持嵌套调用，退出作用域时还原）。 */
   public static Guard suppressTooltip() {
      return new Guard();
   }

   /** 返回供调试指令与日志使用的简明兼容状态摘要。 */
   public static String statusSummary() {
      if (!isModLoaded()) {
         return "ModernUI=none";
      }
      boolean tip = isTooltipDetected();
      boolean text = isTextEngineActive();
      if (tip && text) {
         return "ModernUI=tooltip+text";
      }
      if (tip) {
         return "ModernUI=tooltip-only";
      }
      return text ? "ModernUI=text-only" : "ModernUI=loaded";
   }

   private static void beginTooltipSuppression() {
      if (suppressDepth++ > 0) {
         return;
      }
      shouldRestoreTooltip = false;
      Field field = resolveTooltipField();
      if (field == null) {
         return;
      }
      try {
         if (field.getBoolean(null)) {
            field.setBoolean(null, false);
            shouldRestoreTooltip = true;
         }
      } catch (Throwable throwable) {
         disableTooltipCompat("temporarily disable Modern UI tooltip", throwable);
      }
   }

   private static void endTooltipSuppression() {
      if (suppressDepth <= 0) {
         suppressDepth = 0;
         return;
      }
      if (--suppressDepth > 0) {
         return;
      }
      if (shouldRestoreTooltip) {
         shouldRestoreTooltip = false;
         Field field = tooltipEnabledField;
         if (field != null) {
            try {
               field.setBoolean(null, true);
            } catch (Throwable throwable) {
               disableTooltipCompat("restore Modern UI tooltip", throwable);
            }
         }
      }
   }

   @Nullable
   private static Field resolveTooltipField() {
      if (tooltipProbed) {
         return tooltipEnabledField;
      }
      tooltipProbed = true;
      if (!isModLoaded()) {
         return null;
      }

      ClassLoader loader = ModernUiCompat.class.getClassLoader();
      for (String className : TOOLTIP_RENDERER_CLASSES) {
         try {
            Class<?> clazz = Class.forName(className, false, loader);
            Field field = clazz.getDeclaredField("sTooltip");
            if (field.getType() == boolean.class
               && Modifier.isStatic(field.getModifiers())
               && !Modifier.isFinal(field.getModifiers())) {
               field.setAccessible(true);
               tooltipEnabledField = field;
               Annihilationblade.LOGGER.info("[ModernUI Compat] Detected Modern UI ({}); tooltip coexistence guard armed.", className);
               return field;
            }
         } catch (Throwable ignored) {
         }
      }
      return null;
   }

   private static boolean probeTextEngineActive() {
      if (!isModLoaded()) {
         return false;
      }

      ClassLoader loader = ModernUiCompat.class.getClassLoader();
      for (String className : MODERN_UI_MOD_CLASSES) {
         try {
            Class<?> clazz = Class.forName(className, false, loader);
            Method method = clazz.getDeclaredMethod("isTextEngineEnabled");
            if (Modifier.isStatic(method.getModifiers())
               && (method.getReturnType() == boolean.class || method.getReturnType() == Boolean.class)) {
               method.setAccessible(true);
               Object result = method.invoke(null);
               boolean enabled = Boolean.TRUE.equals(result);
               Annihilationblade.LOGGER.info(
                  "[ModernUI Compat] Text engine probe via {}#isTextEngineEnabled() -> {}.",
                  className, enabled
               );
               return enabled;
            }
         } catch (Throwable ignored) {
         }
      }

      // 若个别旧版/改版缺少 isTextEngineEnabled()，退回探测现代文本渲染器类存在性
      for (String className : TEXT_RENDERER_CLASSES) {
         try {
            Class.forName(className, false, loader);
            Annihilationblade.LOGGER.info(
               "[ModernUI Compat] Fallback text engine probe detected {}; enabling HD 3D inscription.",
               className
            );
            return true;
         } catch (Throwable ignored) {
         }
      }
      return false;
   }

   private static void disableTooltipCompat(String action, Throwable throwable) {
      Annihilationblade.LOGGER.warn("[ModernUI Compat] Failed to {}; disabling tooltip guard: {}", action, throwable.toString());
      tooltipEnabledField = null;
      shouldRestoreTooltip = false;
   }
}
