package QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip;

import QWQ.QingYi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions;
import QWQ.QingYi.annihilationblade.registry.ModSpecialEffects;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IllegalFormatException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.registry.SpecialEffectsRegistry;
import mods.flammpfeil.slashblade.slasharts.SlashArts;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.RegistryManager;

/**
 * 魔龙夜陨 Tooltip 3.0 实时数据快照解析器。
 * <p>
 * 优先直接读取 {@link ItemStack} 的 {@code ISlashBladeState}、NBT 与实际附魔，
 * 支持按 Z 键纯客户端切态预览时映射目标形态对应的原生 SA 与 SE 激活集合，并完整保留外部移植 SE 与 9+ 项附魔。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTooltipData {
   private static final Pattern LEGACY_COLOR_PATTERN = Pattern.compile("§[0-9a-fA-Fk-oK-OrR]");
   private static ItemStack cachedStack = ItemStack.EMPTY;
   @Nullable private static CompoundTag cachedTag;
   private static int cachedPreviewForm = Integer.MIN_VALUE;
   private static String cachedLang = "";
   @Nullable private static Snapshot cachedSnapshot;

   /** 副碑单条龙权谱系展示项。 */
   public record PowerRow(String tag, String name, String brief, boolean active, boolean core, boolean transplanted) {
   }

   /** 供渲染器直接消费的一帧不可变文案与数值快照。 */
   public record Snapshot(
      int formId,
      String formKey,
      String titleMain,
      String formBadge,
      String enSub,
      String saName,
      String saBrief,
      String coreSeName,
      String coreSeBrief,
      String attackText,
      String killsText,
      String soulsText,
      String refineText,
      int activePowerCount,
      int totalPowerCount,
      List<PowerRow> powers,
      List<String> enchantTexts,
      String verse
   ) {
   }

   private NightfallTooltipData() {
   }

   /** 解析物品栈与可选预览形态（{@code previewFormOverride < 0} 时按物品实际形态），相同 NBT 与语言下复用缓存快照。 */
   public static Snapshot build(ItemStack stack, int previewFormOverride) {
      String lang = currentLanguageCode();
      CompoundTag curTag = stack.getTag();
      if (cachedSnapshot != null
         && cachedPreviewForm == previewFormOverride
         && Objects.equals(cachedLang, lang)
         && ItemStack.isSameItem(cachedStack, stack)
         && Objects.equals(cachedTag, curTag)) {
         return cachedSnapshot;
      }

      int stackForm = formStringToId(NightfallDragonDefinitions.getForm(stack));
      int activeForm = (previewFormOverride >= 0 && previewFormOverride <= 2) ? previewFormOverride : stackForm;
      String formKey = formIdToString(activeForm);
      boolean previewingOtherForm = activeForm != stackForm;

      // 1. 刀身四格核心数值（攻击、杀敌、耀魂、精炼）
      float baseAtk = NightfallDragonDefinitions.BASE_ATTACK_DAMAGE;
      int kills = 0;
      int souls = 0;
      int refine = 0;
      ResourceLocation stackSaId = null;

      ISlashBladeState state = stack.getCapability(ItemSlashBlade.BLADESTATE).orElse(null);
      if (state != null) {
         baseAtk = state.getBaseAttackModifier();
         kills = state.getKillCount();
         souls = state.getProudSoulCount();
         refine = state.getRefine();
         stackSaId = state.getSlashArtsKey();
      } else if (stack.hasTag()) {
         CompoundTag tag = stack.getTag();
         CompoundTag bs = tag.getCompound("bladeState");
         if (bs.contains("baseAttackModifier")) {
            baseAtk = bs.getFloat("baseAttackModifier");
         }
         kills = bs.contains("killCount") ? bs.getInt("killCount") : tag.getInt("killCount");
         souls = bs.contains("proudSoul") ? bs.getInt("proudSoul") : tag.getInt("proudSoul");
         refine = bs.contains("RepairCounter") ? bs.getInt("RepairCounter") : tag.getInt("RepairCounter");
         String rawSa = bs.contains("SpecialAttackType") ? bs.getString("SpecialAttackType") : tag.getString("SlashArts");
         stackSaId = ResourceLocation.tryParse(rawSa);
      }

      // 2. 当前形态 SA 解析（非预览态优先读实际绑定 SA；预览其他形态时取该形态原生 SA）
      ResourceLocation saId = previewingOtherForm
         ? nativeSlashArtForForm(activeForm)
         : (isValidSa(stackSaId) ? stackSaId : nativeSlashArtForForm(activeForm));
      String saName = resolveSlashArtName(saId, activeForm);
      String saBrief = resolveSlashArtBrief(saId, activeForm);

      // 3. 实际挂载的 SE + 外部移植 SE 解析
      List<ResourceLocation> stackEffects = readSpecialEffects(stack, state);
      Set<ResourceLocation> activeNativeIds = previewingOtherForm
         ? nativeEffectsForForm(activeForm)
         : new LinkedHashSet<>(stackEffects);
      if (activeNativeIds.isEmpty()) {
         activeNativeIds = nativeEffectsForForm(activeForm);
      }

      List<ResourceLocation> transplanted = new ArrayList<>();
      Set<ResourceLocation> allNative = allManagedNativeEffects();
      for (ResourceLocation id : stackEffects) {
         if (!allNative.contains(id)) {
            transplanted.add(id);
         }
      }

      // 4. 构建副碑龙权谱系（原生 8 项按形态阶梯排列 + 外部移植 SE）
      List<PowerRow> powers = new ArrayList<>(10);
      int activeCount = 0;

      // 本命龙权
      ResourceLocation coreId = ModSpecialEffects.DEMONIC_BLOOD_PARASITE.getId();
      boolean coreActive = activeNativeIds.contains(coreId);
      if (coreActive) {
         activeCount++;
      }
      String coreName = resolveEffectName(coreId);
      String coreBrief = resolveEffectBrief(coreId, activeForm);
      powers.add(new PowerRow(tr("item.annihilationblade.nightfall_dragon.tooltip.tag.core", "本命"), coreName, coreBrief, coreActive, true, false));

      // 形态专属 7 项原生龙权（按当前真实注册 ID 映射到一/二/三态）
      ResourceLocation[][] formGroups = {
         { ModSpecialEffects.OUTER_GOD_SCAR.getId() },
         { ModSpecialEffects.DRAGON_PRESSURE_DOMAIN.getId(), ModSpecialEffects.REVERSE_SCALE_HUNT.getId() },
         {
            ModSpecialEffects.DRAGON_GOD_BODY.getId(),
            ModSpecialEffects.ABSOLUTE_ANNIHILATION_DOMAIN.getId(),
            ModSpecialEffects.MYRIAD_DRAGON_BLADE_STORM.getId(),
            ModSpecialEffects.WORLD_CLEAVING_SLASH.getId()
         }
      };
      String[] formTags = {
         tr("item.annihilationblade.nightfall_dragon.tooltip.tag.sealed", "一态"),
         tr("item.annihilationblade.nightfall_dragon.tooltip.tag.awakened", "二态"),
         tr("item.annihilationblade.nightfall_dragon.tooltip.tag.final", "三态")
      };

      for (int f = 0; f < formGroups.length; f++) {
         for (ResourceLocation id : formGroups[f]) {
            boolean act = activeNativeIds.contains(id);
            if (act) {
               activeCount++;
            }
            powers.add(new PowerRow(formTags[f], resolveEffectName(id), resolveEffectBrief(id, activeForm), act, false, false));
         }
      }

      // 外部移植 SE（完整保留并标明来源）
      String extTag = tr("item.annihilationblade.nightfall_dragon.tooltip.tag.ext", "移植");
      for (ResourceLocation extId : transplanted) {
         activeCount++;
         powers.add(new PowerRow(extTag, resolveEffectName(extId), resolveEffectBrief(extId, activeForm), true, false, true));
      }

      // 5. 实际附魔列表（清洗 § 颜色码并稳定排序）
      List<String> enchantTexts = readEnchantTexts(stack);

      // 6. 主标题、形态徽章、副标与古龙誓文
      String titleMain = tr("item.annihilationblade.nightfall_dragon.tooltip.name", "魔龙夜陨");
      String formBadge = switch (activeForm) {
         case 1 -> tr("item.annihilationblade.nightfall_dragon.tooltip.badge.awakened", "二态・龙魂复苏");
         case 2 -> tr("item.annihilationblade.nightfall_dragon.tooltip.badge.final", "三态・神陨夜陨");
         default -> tr("item.annihilationblade.nightfall_dragon.tooltip.badge.sealed", "一态・封印淬血");
      };
      String enSub = switch (activeForm) {
         case 1 -> "AWAKENED · KINTSUGI SOVEREIGN";
         case 2 -> "FINAL · ECLIPSE APOCALYPSE";
         default -> "SEALED · CHAINED OBSIDIAN";
      };
      String verse = switch (activeForm) {
         case 1 -> tr("item.annihilationblade.nightfall_dragon.tooltip.verse.awakened", "逆鳞初燃，双龙破契，铠甲披星护君临");
         case 2 -> tr("item.annihilationblade.nightfall_dragon.tooltip.verse.final", "永夜天倾，星陨为祭，诸神俯首听龙吟");
         default -> tr("item.annihilationblade.nightfall_dragon.tooltip.verse.sealed", "血狱铸骨，暗锁囚渊，泣石无声藏龙恨");
      };

      Snapshot built = new Snapshot(
         activeForm,
         formKey,
         titleMain,
         formBadge,
         enSub,
         saName,
         saBrief,
         coreName,
         coreBrief,
         formatAttack(baseAtk),
         formatCompactInt(kills),
         formatCompactInt(souls),
         String.valueOf(refine),
         activeCount,
         powers.size(),
         powers,
         enchantTexts,
         verse
      );
      cachedStack = stack.copy();
      cachedTag = curTag != null ? curTag.copy() : null;
      cachedPreviewForm = previewFormOverride;
      cachedLang = lang;
      cachedSnapshot = built;
      return built;
   }

   private static String currentLanguageCode() {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getLanguageManager() == null) {
         return "zh_cn";
      }
      String sel = mc.getLanguageManager().getSelected();
      return sel != null ? sel : "zh_cn";
   }

   public static int formStringToId(@Nullable String form) {
      if (NightfallDragonDefinitions.FORM_FINAL.equals(form)) {
         return 2;
      }
      if (NightfallDragonDefinitions.FORM_AWAKENED.equals(form)) {
         return 1;
      }
      return 0;
   }

   public static String formIdToString(int id) {
      if (id == 2) {
         return NightfallDragonDefinitions.FORM_FINAL;
      }
      if (id == 1) {
         return NightfallDragonDefinitions.FORM_AWAKENED;
      }
      return NightfallDragonDefinitions.FORM_SEALED;
   }

   private static ResourceLocation nativeSlashArtForForm(int formId) {
      if (formId == 2) {
         return NightfallDragonDefinitions.FINAL_SLASH_ART;
      }
      if (formId == 1) {
         return NightfallDragonDefinitions.AWAKENED_SLASH_ART;
      }
      return NightfallDragonDefinitions.SEALED_SLASH_ART;
   }

   private static boolean isValidSa(@Nullable ResourceLocation id) {
      if (id == null || "none".equals(id.getPath())) {
         return false;
      }
      IForgeRegistry<?> reg = RegistryManager.ACTIVE.getRegistry(SlashArts.REGISTRY_KEY);
      return reg == null || reg.containsKey(id);
   }

   private static Set<ResourceLocation> nativeEffectsForForm(int formId) {
      Set<ResourceLocation> set = new LinkedHashSet<>();
      set.add(ModSpecialEffects.DEMONIC_BLOOD_PARASITE.getId());
      if (formId == 0) {
         set.add(ModSpecialEffects.OUTER_GOD_SCAR.getId());
      } else if (formId == 1) {
         set.add(ModSpecialEffects.OUTER_GOD_SCAR.getId());
         set.add(ModSpecialEffects.DRAGON_PRESSURE_DOMAIN.getId());
         set.add(ModSpecialEffects.REVERSE_SCALE_HUNT.getId());
      } else {
         set.add(ModSpecialEffects.DRAGON_PRESSURE_DOMAIN.getId());
         set.add(ModSpecialEffects.DRAGON_GOD_BODY.getId());
         set.add(ModSpecialEffects.ABSOLUTE_ANNIHILATION_DOMAIN.getId());
         set.add(ModSpecialEffects.MYRIAD_DRAGON_BLADE_STORM.getId());
         set.add(ModSpecialEffects.WORLD_CLEAVING_SLASH.getId());
      }
      return set;
   }

   private static Set<ResourceLocation> allManagedNativeEffects() {
      Set<ResourceLocation> set = new LinkedHashSet<>();
      set.add(ModSpecialEffects.DEMONIC_BLOOD_PARASITE.getId());
      set.add(ModSpecialEffects.OUTER_GOD_SCAR.getId());
      set.add(ModSpecialEffects.DRAGON_PRESSURE_DOMAIN.getId());
      set.add(ModSpecialEffects.REVERSE_SCALE_HUNT.getId());
      set.add(ModSpecialEffects.DRAGON_GOD_BODY.getId());
      set.add(ModSpecialEffects.ABSOLUTE_ANNIHILATION_DOMAIN.getId());
      set.add(ModSpecialEffects.MYRIAD_DRAGON_BLADE_STORM.getId());
      set.add(ModSpecialEffects.WORLD_CLEAVING_SLASH.getId());
      return set;
   }

   private static List<ResourceLocation> readSpecialEffects(ItemStack stack, @Nullable ISlashBladeState state) {
      List<ResourceLocation> out = new ArrayList<>();
      IForgeRegistry<?> reg = SpecialEffectsRegistry.REGISTRY.get();
      CompoundTag bs = null;
      if (stack.hasTag() && stack.getTag().contains("bladeState", 10)) {
         bs = stack.getTag().getCompound("bladeState");
      }
      if ((bs == null || !bs.contains("SpecialEffects", 9)) && state != null) {
         bs = state.serializeNBT();
      }
      if (bs == null || !bs.contains("SpecialEffects", 9)) {
         return out;
      }
      ListTag list = bs.getList("SpecialEffects", 8);
      for (int i = 0; i < list.size(); i++) {
         ResourceLocation id = ResourceLocation.tryParse(list.getString(i));
         if (id != null && !out.contains(id) && (reg == null || reg.containsKey(id))) {
            out.add(id);
         }
      }
      return out;
   }

   private static List<String> readEnchantTexts(ItemStack stack) {
      Map<Enchantment, Integer> map = EnchantmentHelper.getEnchantments(stack);
      if (map.isEmpty()) {
         return List.of();
      }
      List<Map.Entry<Enchantment, Integer>> entries = new ArrayList<>(map.entrySet());
      entries.sort(Comparator.comparing(e -> e.getKey().getDescriptionId()));
      List<String> out = new ArrayList<>(entries.size());
      for (Map.Entry<Enchantment, Integer> e : entries) {
         String s = stripColor(e.getKey().getFullname(e.getValue()).getString()).trim();
         if (!s.isEmpty()) {
            out.add(s);
         }
      }
      return out;
   }

   private static String resolveSlashArtName(ResourceLocation saId, int formId) {
      String resolved = trOrNull("slash_art." + saId.getNamespace() + "." + saId.getPath());
      if (resolved != null) {
         return resolved;
      }
      return switch (formId) {
         case 1 -> tr("item.annihilationblade.nightfall_dragon.tooltip.chip.scale_guard", "鳞之卫");
         case 2 -> "神陨・终焉降临";
         default -> "夜陨次元斩・黯星轮舞";
      };
   }

   private static String resolveSlashArtBrief(ResourceLocation saId, int formId) {
      String resolvedShort = trOrNull("item.annihilationblade.nightfall_dragon.tooltip.sa_brief." + saId.getPath());
      if (resolvedShort != null) {
         return resolvedShort;
      }
      String full = trOrNull("slash_art." + saId.getNamespace() + "." + saId.getPath() + ".desc");
      if (full != null) {
         int cut = findSentenceBreak(full, 28);
         return cut < full.length() ? full.substring(0, cut) + "…" : full;
      }
      return switch (formId) {
         case 1 -> "十六柄直立幻影剑环绕外展并升空砸落震屏";
         case 2 -> "百米焦域暗星坍缩・十五轮星雨与紫霄落雷";
         default -> "二十格索敌连续释放二十道黯星次元斩";
      };
   }

   private static String resolveEffectName(ResourceLocation id) {
      String resolved = trOrNull("se." + id.getNamespace() + "." + id.getPath());
      return resolved != null ? resolved : id.getPath();
   }

   private static String resolveEffectBrief(ResourceLocation id, int formId) {
      String formBrief = trOrNull("item.annihilationblade.nightfall_dragon.tooltip.se_brief." + id.getPath() + "." + formId);
      if (formBrief != null) {
         return formBrief;
      }
      String brief = trOrNull("item.annihilationblade.nightfall_dragon.tooltip.se_brief." + id.getPath());
      if (brief != null) {
         return brief;
      }
      String full = trOrNull("se." + id.getNamespace() + "." + id.getPath() + ".desc");
      if (full != null) {
         int cut = findSentenceBreak(full, 26);
         return cut < full.length() ? full.substring(0, cut) + "…" : full;
      }
      return "";
   }

   private static int findSentenceBreak(String text, int maxChars) {
      if (text.length() <= maxChars) {
         return text.length();
      }
      for (int i = maxChars; i >= Math.max(8, maxChars - 10); i--) {
         char c = text.charAt(i - 1);
         if (c == '。' || c == '，' || c == '；' || c == '、' || c == ' ' || c == ',') {
            return i - 1;
         }
      }
      return maxChars;
   }

   @Nullable
   private static String trOrNull(String key) {
      Language lang = Language.getInstance();
      if (lang != null && lang.has(key)) {
         return stripColor(lang.getOrDefault(key, ""));
      }
      return null;
   }

   /** 直接读取原始翻译文本并剥离旧版颜色码，不经 {@code String.format}，避免字面百分号触发格式化异常。 */
   public static String tr(String key, String fallback) {
      String resolved = trOrNull(key);
      return resolved != null ? resolved : fallback;
   }

   /** 读取翻译模板并按给定参数执行单次格式化；若语言包模板占位符异常则回退到内置模板。 */
   public static String trFormat(String key, String fallback, Object... args) {
      String pattern = tr(key, fallback);
      if (args == null || args.length == 0) {
         return pattern;
      }
      try {
         return String.format(Locale.ROOT, pattern, args);
      } catch (IllegalFormatException ignored) {
         try {
            return String.format(Locale.ROOT, fallback, args);
         } catch (IllegalFormatException ignored2) {
            return fallback;
         }
      }
   }

   public static String stripColor(@Nullable String raw) {
      if (raw == null || raw.isEmpty()) {
         return "";
      }
      return LEGACY_COLOR_PATTERN.matcher(raw).replaceAll("");
   }

   private static String formatAttack(float atk) {
      if (Math.abs(atk - Math.round(atk)) < 0.05F) {
         return String.format(Locale.ROOT, "+%.1f", atk);
      }
      return String.format(Locale.ROOT, "+%.1f", atk);
   }

   private static String formatCompactInt(int val) {
      if (val >= 1_000_000) {
         return String.format(Locale.ROOT, "%.1fM", val / 1_000_000.0F);
      }
      if (val >= 10_000) {
         return String.format(Locale.ROOT, "%.1fk", val / 1_000.0F);
      }
      return String.valueOf(val);
   }
}
