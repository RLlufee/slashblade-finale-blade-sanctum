package QWQ.QingYi.annihilationblade.config;

import com.iafenvoy.jupiter.config.container.AutoInitConfigContainer;
import com.iafenvoy.jupiter.config.entry.BooleanEntry;
import com.iafenvoy.jupiter.config.entry.DoubleEntry;

import static QWQ.QingYi.annihilationblade.config.ConfigEntries.boolValue;
import static QWQ.QingYi.annihilationblade.config.ConfigEntries.doubleKey;

/**
 * 魔龙夜陨永夜引擎客户端视觉与常驻奇观配置。
 */
public final class NightfallEngineConfig extends AutoInitConfigContainer.AutoInitConfigCategoryBase {
   /** 启用三态常驻背后奇观与脚下双龙圣环。 */
   public final BooleanEntry presenceEnabled = boolValue(
      "nightfall_presence_enabled", true, "config.annihilationblade.nightfall_presence_enabled.tooltip"
   );
   /** 常驻背后奇观与脚下法阵整体不透明度（0.0 ~ 1.0）。 */
   public final DoubleEntry presenceAlpha = doubleKey("nightfall_presence_alpha", 1.0, 0.0, 1.0);
   /** 启用 3 格室内/矿洞 5 射线空间净空探测并平滑收翼压冕。 */
   public final BooleanEntry caveAutoFoldEnabled = boolValue(
      "nightfall_cave_auto_fold_enabled", true, "config.annihilationblade.nightfall_cave_auto_fold_enabled.tooltip"
   );
   /** 在终焉三态展翼期间隐藏玩家原版披风（不影响鞘翅）。 */
   public final BooleanEntry hideCapeInFinalForm = boolValue(
      "nightfall_hide_cape_in_final_form", true, "config.annihilationblade.nightfall_hide_cape_in_final_form.tooltip"
   );
   /** 对距离超过 16m 的其他玩家自动启用常驻奇观简化 LOD 档位。 */
   public final BooleanEntry otherPlayersSimplified = boolValue(
      "nightfall_other_players_simplified", true, "config.annihilationblade.nightfall_other_players_simplified.tooltip"
   );
   /** 第一人称屏幕极外缘暗烟呼吸、拍翼风压影与 Z 键扫缘强度（0.0 ~ 1.5）。 */
   public final DoubleEntry firstPersonEdgeStrength = doubleKey("nightfall_first_person_edge_strength", 1.0, 0.0, 1.5);
   /** 启用 Z 键切换形态时的实景破封龙蜕演出。 */
   public final BooleanEntry ascensionRitualEnabled = boolValue(
      "nightfall_ascension_ritual_enabled", true, "config.annihilationblade.nightfall_ascension_ritual_enabled.tooltip"
   );
   /** 启用二态切三态时的 16 格 1.0s 局部日蚀压暗与草木伏拜波纹。 */
   public final BooleanEntry localEclipseEnabled = boolValue(
      "nightfall_local_eclipse_enabled", true, "config.annihilationblade.nightfall_local_eclipse_enabled.tooltip"
   );

   NightfallEngineConfig() {
      super("nightfall_engine", "config.annihilationblade.nightfall_engine.title");
   }
}
