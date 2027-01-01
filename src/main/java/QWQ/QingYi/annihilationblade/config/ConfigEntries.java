package QWQ.QingYi.annihilationblade.config;

import com.iafenvoy.jupiter.config.entry.BooleanEntry;
import com.iafenvoy.jupiter.config.entry.DoubleEntry;
import com.iafenvoy.jupiter.config.entry.EnumEntry;
import com.iafenvoy.jupiter.config.entry.IntegerEntry;
import net.minecraft.network.chat.Component;

/** 同一配置命名空间中的条目工厂。 */
final class ConfigEntries {
   private ConfigEntries() {}

   static DoubleEntry visualScale(double defaultValue) {
      return doubleValue("visual_scale", defaultValue, 0.25, 2.0, "视觉倍率，只影响低风险视觉半径/粒子密度，建议 0.5-1.25。", "Visual scale; only affects low-risk visual radius/particle density. Suggested: 0.5-1.25.");
   }

   static IntegerEntry intValue(
      String name, int defaultValue, int min, int max, String chineseComment, String englishComment
   ) {
      return IntegerEntry.builder("config.annihilationblade." + name, defaultValue)
         .range(min, max)
         .key(name)
         .tooltip(Component.literal(chineseComment + " 推荐最小/最大值: " + min + "-" + max + ".\n" + englishComment + " Suggested min/max: " + min + "-" + max + "."))
         .build();
   }

   static DoubleEntry doubleValue(
      String name, double defaultValue, double min, double max, String chineseComment, String englishComment
   ) {
      return DoubleEntry.builder("config.annihilationblade." + name, defaultValue)
         .range(min, max)
         .key(name)
         .tooltip(Component.literal(chineseComment + " 推荐最小/最大值: " + min + "-" + max + ".\n" + englishComment + " Suggested min/max: " + min + "-" + max + "."))
         .build();
   }

   /** 名称与提示均使用本地化键：config.annihilationblade.{name} / config.annihilationblade.{name}.tooltip。 */
   static IntegerEntry intKey(String name, int defaultValue, int min, int max) {
      return IntegerEntry.builder("config.annihilationblade." + name, defaultValue)
         .range(min, max)
         .key(name)
         .tooltip("config.annihilationblade." + name + ".tooltip")
         .build();
   }

   /** 名称与提示均使用本地化键：config.annihilationblade.{name} / config.annihilationblade.{name}.tooltip。 */
   static DoubleEntry doubleKey(String name, double defaultValue, double min, double max) {
      return DoubleEntry.builder("config.annihilationblade." + name, defaultValue)
         .range(min, max)
         .key(name)
         .tooltip("config.annihilationblade." + name + ".tooltip")
         .build();
   }

   static BooleanEntry seEnabled(String seId) {
      return BooleanEntry.builder("config.annihilationblade.se_enabled", true)
         .key("enabled")
         .tooltip("config.annihilationblade.annihilation_blade." + seId + ".enabled.tooltip")
         .build();
   }

   static BooleanEntry infinitySeEnabled(String seId) {
      return BooleanEntry.builder("config.annihilationblade.se_enabled", true)
         .key("enabled")
         .tooltip("config.annihilationblade.infinity_stellaris." + seId + ".enabled.tooltip")
         .build();
   }

   static <T extends Enum<T>> EnumEntry<T> enumKey(
      String name, T defaultValue, java.util.function.Function<T, String> keyProvider
   ) {
      return EnumEntry.builder("config.annihilationblade." + name, defaultValue)
         .key(name)
         .tooltip("config.annihilationblade." + name + ".tooltip")
         .nameProvider(value -> Component.translatable(keyProvider.apply(value)))
         .build();
   }

   static BooleanEntry boolValue(String name, boolean defaultValue, String tooltipKey) {
      return BooleanEntry.builder("config.annihilationblade." + name, defaultValue)
         .key(name)
         .tooltip(tooltipKey)
         .build();
   }
}
