package QWQ.QingYi.annihilationblade.nightfall_dragon;

import QWQ.QingYi.annihilationblade.common.NamedBladeStacks;
import QWQ.QingYi.annihilationblade.common.SlashBladeStateSupport;
import QWQ.QingYi.annihilationblade.registry.ModSpecialEffects;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.init.SBItems;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;

public final class NightfallDragonDefinitions {
   public static final String NAME = "nightfall_dragon";
   public static final String DESCRIPTION_ID = "item.annihilationblade.nightfall_dragon";
   public static final String AWAKENED_DESCRIPTION_ID = "item.annihilationblade.nightfall_dragon.awakened";
   public static final String FINAL_DESCRIPTION_ID = "item.annihilationblade.nightfall_dragon.final";
   public static final String IDENTITY_TAG = "AnnihilationBladeNightfallDragon";
   public static final String FORM_TAG = "NightfallDragonForm";
   public static final String FORM_SEALED = "sealed";
   public static final String FORM_AWAKENED = "awakened";
   public static final String FORM_FINAL = "final";
   public static final ResourceLocation BLADE_MODEL = ResourceLocation.fromNamespaceAndPath("annihilationblade", "model/nightfall_dragon.obj");
   public static final ResourceLocation BLADE_TEXTURE = ResourceLocation.fromNamespaceAndPath("annihilationblade", "model/nightfall_dragon.png");
   public static final ResourceLocation HALO_TEXTURE = ResourceLocation.fromNamespaceAndPath("annihilationblade", "model/nightfall_dragon_halo.png");
   private static final ResourceLocation EMPTY_SLASH_ART = ResourceLocation.fromNamespaceAndPath("slashblade", "none");
   private static final ResourceLocation SEALED_SLASH_ART = ResourceLocation.fromNamespaceAndPath("annihilationblade", "nightfall_judgement_cut");
   private static final ResourceLocation AWAKENED_SLASH_ART = ResourceLocation.fromNamespaceAndPath("annihilationblade", "scale_guard");
   private static final ResourceLocation FINAL_SLASH_ART = ResourceLocation.fromNamespaceAndPath("annihilationblade", "cosmic_nightfall_descent");
   public static final float BASE_ATTACK_DAMAGE = 22.0F;
   public static final int SEALED_SUMMONED_SWORD_COLOR = 11158783;
   public static final int AWAKENED_SUMMONED_SWORD_COLOR = 16443135;
   public static final int FINAL_SUMMONED_SWORD_COLOR = 13938487;
   public static final int FINAL_VOID_PURPLE = 11544319;
   private static final Set<String> FORM_TRANSLATION_KEYS = Set.of(DESCRIPTION_ID, AWAKENED_DESCRIPTION_ID, FINAL_DESCRIPTION_ID);

   private NightfallDragonDefinitions() {
   }

   public static ItemStack createStack() {
      return createStack(null);
   }

   public static ItemStack createStack(@Nullable Level level) {
      ItemStack datapackStack = NamedBladeStacks.get(level, NAME);
      if (!datapackStack.isEmpty()) {
         ensureStats(datapackStack);
         return datapackStack;
      }

      ItemStack stack = new ItemStack(SBItems.slashblade);
      applyFallbackStats(stack);
      return stack;
   }

   public static void ensureStats(ItemStack stack) {
      if (!stack.isEmpty()) {
         applyRuntimeStats(stack);
      }
   }

   public static void ensureStats(ItemStack stack, @Nullable Level level) {
      if (!stack.isEmpty()) {
         String form = getForm(stack);
         applyRuntimeStats(stack, form);
      }
   }

   public static boolean isNightfallDragon(ItemStack stack) {
      if (stack.isEmpty()) {
         return false;
      }

      boolean stateMatch = stack.getCapability(ItemSlashBlade.BLADESTATE).map(state ->
         FORM_TRANSLATION_KEYS.contains(state.getTranslationKey())
            || state.getModel().map(BLADE_MODEL::equals).orElse(false)
            || state.getTexture().map(BLADE_TEXTURE::equals).orElse(false)
      ).orElse(false);
      if (stateMatch) {
         return true;
      }

      CompoundTag tag = stack.getTag();
      return tag != null
         && (BLADE_MODEL.toString().equals(tag.getString("ModelName"))
            || BLADE_TEXTURE.toString().equals(tag.getString("TextureName")));
   }

   private static void applyFallbackStats(ItemStack stack) {
      if (!stack.isEmpty()) {
         CompoundTag tag = stack.getOrCreateTag();
         tag.putString("SlashArts", SEALED_SLASH_ART.toString());
         tag.putBoolean("Unbreakable", true);
         tag.putString(FORM_TAG, FORM_SEALED);
         applyEnchantments(stack);
         applyRuntimeStats(stack);
      }
   }

   private static void applyRuntimeStats(ItemStack stack) {
      applyRuntimeStats(stack, getForm(stack));
   }

   public static String getForm(ItemStack stack) {
      if (stack.isEmpty()) {
         return FORM_SEALED;
      }

      CompoundTag tag = stack.getTag();
      if (tag != null) {
         String form = tag.getString(FORM_TAG);
         if (FORM_FINAL.equals(form)) {
            return FORM_FINAL;
         }

         if (FORM_AWAKENED.equals(form)) {
            return FORM_AWAKENED;
         }
      }

      return stack.getCapability(ItemSlashBlade.BLADESTATE)
         .map(state -> {
            if (FINAL_DESCRIPTION_ID.equals(state.getTranslationKey())) {
               return FORM_FINAL;
            }

            return AWAKENED_DESCRIPTION_ID.equals(state.getTranslationKey()) ? FORM_AWAKENED : FORM_SEALED;
         })
         .orElse(FORM_SEALED);
   }

   public static boolean isAwakened(ItemStack stack) {
      return FORM_AWAKENED.equals(getForm(stack));
   }

   public static boolean isFinal(ItemStack stack) {
      return FORM_FINAL.equals(getForm(stack));
   }

   public static void applyForm(ItemStack stack, String form) {
      if (!stack.isEmpty()) {
         applyRuntimeStats(stack, normalizeForm(form));
      }
   }

   public static String toggleForm(ItemStack stack) {
      String current = getForm(stack);
      String next = FORM_SEALED;
      if (FORM_SEALED.equals(current)) {
         next = FORM_AWAKENED;
      } else if (FORM_AWAKENED.equals(current)) {
         next = FORM_FINAL;
      }

      applyForm(stack, next);
      return next;
   }

   private static void applyRuntimeStats(ItemStack stack, String form) {
      String normalizedForm = normalizeForm(form);
      boolean awakened = FORM_AWAKENED.equals(normalizedForm);
      boolean finalForm = FORM_FINAL.equals(normalizedForm);
      ResourceLocation slashArt = finalForm ? FINAL_SLASH_ART : awakened ? AWAKENED_SLASH_ART : SEALED_SLASH_ART;
      String expectedTransKey = finalForm ? FINAL_DESCRIPTION_ID : awakened ? AWAKENED_DESCRIPTION_ID : DESCRIPTION_ID;
      int expectedColor = finalForm ? FINAL_SUMMONED_SWORD_COLOR : awakened ? AWAKENED_SUMMONED_SWORD_COLOR : SEALED_SUMMONED_SWORD_COLOR;
      String expectedModel = BLADE_MODEL.toString();
      String expectedTexture = BLADE_TEXTURE.toString();
      String expectedSlashArtStr = slashArt.toString();

      CompoundTag existingTag = stack.getTag();
      boolean tagDirty = existingTag == null
         || !expectedModel.equals(existingTag.getString("ModelName"))
         || !expectedTexture.equals(existingTag.getString("TextureName"))
         || !expectedSlashArtStr.equals(existingTag.getString("SlashArts"))
         || existingTag.getInt("SummonedSwordColor") != expectedColor
         || !existingTag.getBoolean("Unbreakable")
         || !existingTag.getBoolean(IDENTITY_TAG)
         || !normalizedForm.equals(existingTag.getString(FORM_TAG));

      ISlashBladeState state = stack.getCapability(ItemSlashBlade.BLADESTATE).orElse(null);
      ListTag mergedEffects = mergeFormSpecialEffects(stack, state, normalizedForm);
      boolean stateDirty = false;
      if (state != null) {
         stateDirty = !expectedTransKey.equals(state.getTranslationKey())
            || !slashArt.equals(state.getSlashArtsKey())
            || Math.abs(state.getBaseAttackModifier() - BASE_ATTACK_DAMAGE) > 1.0E-4F
            || state.getMaxDamage() != 2400
            || !state.isDefaultBewitched()
            || !state.getModel().map(BLADE_MODEL::equals).orElse(false)
            || !state.getTexture().map(BLADE_TEXTURE::equals).orElse(false)
            || state.getColorCode() != expectedColor
            || state.isBroken()
            || !specialEffectsEqual(readExistingSpecialEffects(stack, state), mergedEffects);
      }

      if (!tagDirty && !stateDirty) {
         return;
      }

      CompoundTag tag = stack.getOrCreateTag();
      if (tagDirty) {
         tag.putString("ModelName", expectedModel);
         tag.putString("TextureName", expectedTexture);
         tag.putString("SlashArts", expectedSlashArtStr);
         tag.putInt("SummonedSwordColor", expectedColor);
         tag.putBoolean("Unbreakable", true);
         tag.putBoolean(IDENTITY_TAG, true);
         tag.putString(FORM_TAG, normalizedForm);
      }
      if (state != null && stateDirty) {
         state.setTranslationKey(expectedTransKey);
         state.setSlashArtsKey(slashArt);
         state.setBaseAttackModifier(BASE_ATTACK_DAMAGE);
         state.setMaxDamage(2400);
         state.setDefaultBewitched(true);
         state.setModel(BLADE_MODEL);
         state.setTexture(BLADE_TEXTURE);
         state.setColorCode(expectedColor);
         SlashBladeStateSupport.setSpecialEffects(state, mergedEffects);
         state.setBroken(false);
         tag.put("bladeState", state.serializeNBT());
      }
   }

   private static void applyEnchantments(ItemStack stack) {
      Map<Enchantment, Integer> enchantments = EnchantmentHelper.getEnchantments(stack);
      putMaxEnchant(enchantments, Enchantments.SHARPNESS, 10);
      putMaxEnchant(enchantments, Enchantments.POWER_ARROWS, 10);
      putMaxEnchant(enchantments, Enchantments.INFINITY_ARROWS, 10);
      putMaxEnchant(enchantments, Enchantments.MENDING, 10);
      putMaxEnchant(enchantments, Enchantments.UNBREAKING, 10);
      putMaxEnchant(enchantments, Enchantments.MOB_LOOTING, 10);
      putMaxEnchant(enchantments, Enchantments.MULTISHOT, 10);
      putMaxEnchant(enchantments, Enchantments.FALL_PROTECTION, 10);
      putMaxEnchant(enchantments, Enchantments.SWEEPING_EDGE, 10);
      EnchantmentHelper.setEnchantments(enchantments, stack);
   }

   private static void putMaxEnchant(Map<Enchantment, Integer> enchantments, Enchantment enchantment, int level) {
      enchantments.put(enchantment, Math.max(level, enchantments.getOrDefault(enchantment, 0)));
   }

   private static String normalizeForm(String form) {
      if (FORM_FINAL.equals(form)) {
         return FORM_FINAL;
      }

      return FORM_AWAKENED.equals(form) ? FORM_AWAKENED : FORM_SEALED;
   }

   private static Set<String> managedFormEffectIds() {
      return Set.of(
         ModSpecialEffects.DEMONIC_BLOOD_PARASITE.getId().toString(),
         ModSpecialEffects.OUTER_GOD_SCAR.getId().toString(),
         ModSpecialEffects.DRAGON_PRESSURE_DOMAIN.getId().toString(),
         ModSpecialEffects.REVERSE_SCALE_HUNT.getId().toString(),
         ModSpecialEffects.DRAGON_GOD_BODY.getId().toString(),
         ModSpecialEffects.ABSOLUTE_ANNIHILATION_DOMAIN.getId().toString(),
         ModSpecialEffects.MYRIAD_DRAGON_BLADE_STORM.getId().toString(),
         ModSpecialEffects.WORLD_CLEAVING_SLASH.getId().toString()
      );
   }

   private static List<String> readExistingSpecialEffects(ItemStack stack, @Nullable ISlashBladeState state) {
      List<String> list = new ArrayList<>();
      CompoundTag tag = stack.getTag();
      CompoundTag bladeState = tag != null && tag.contains("bladeState", 10) ? tag.getCompound("bladeState") : null;
      if ((bladeState == null || !bladeState.contains("SpecialEffects", 9)) && state != null) {
         bladeState = state.serializeNBT();
      }
      if (bladeState != null && bladeState.contains("SpecialEffects", 9)) {
         ListTag raw = bladeState.getList("SpecialEffects", 8);
         for (int i = 0; i < raw.size(); i++) {
            list.add(raw.getString(i));
         }
      }
      return list;
   }

   /** 差量合并当前形态的魔龙原生 SE 与玩家外部移植的其他合法 SE，避免切态或刷新洗掉移植 SE。 */
   private static ListTag mergeFormSpecialEffects(ItemStack stack, @Nullable ISlashBladeState state, String form) {
      Set<String> managed = managedFormEffectIds();
      LinkedHashSet<String> merged = new LinkedHashSet<>();

      ListTag formNative = createSpecialEffects(form);
      for (int i = 0; i < formNative.size(); i++) {
         merged.add(formNative.getString(i));
      }
      for (String existing : readExistingSpecialEffects(stack, state)) {
         if (existing == null || existing.isEmpty()) {
            continue;
         }
         if (managed.contains(existing) || existing.startsWith("yakumoblade:")) {
            continue;
         }
         merged.add(existing);
      }

      ListTag result = new ListTag();
      for (String id : merged) {
         result.add(StringTag.valueOf(id));
      }
      return result;
   }

   private static boolean specialEffectsEqual(List<String> current, ListTag target) {
      if (current.size() != target.size()) {
         return false;
      }
      for (int i = 0; i < current.size(); i++) {
         if (!current.get(i).equals(target.getString(i))) {
            return false;
         }
      }
      return true;
   }

   private static ListTag createSpecialEffects(String form) {
      ListTag specialEffects = new ListTag();
      if (FORM_FINAL.equals(form)) {
         addFinalInheritedEffects(specialEffects);
         specialEffects.add(StringTag.valueOf(ModSpecialEffects.DRAGON_GOD_BODY.getId().toString()));
         specialEffects.add(StringTag.valueOf(ModSpecialEffects.ABSOLUTE_ANNIHILATION_DOMAIN.getId().toString()));
         specialEffects.add(StringTag.valueOf(ModSpecialEffects.MYRIAD_DRAGON_BLADE_STORM.getId().toString()));
         specialEffects.add(StringTag.valueOf(ModSpecialEffects.WORLD_CLEAVING_SLASH.getId().toString()));
      } else if (FORM_AWAKENED.equals(form)) {
         addAwakenedEffects(specialEffects);
      } else {
         addSealedEffects(specialEffects);
      }

      return specialEffects;
   }

   private static void addSealedEffects(ListTag specialEffects) {
      specialEffects.add(StringTag.valueOf(ModSpecialEffects.DEMONIC_BLOOD_PARASITE.getId().toString()));
      specialEffects.add(StringTag.valueOf(ModSpecialEffects.OUTER_GOD_SCAR.getId().toString()));
   }

   private static void addAwakenedEffects(ListTag specialEffects) {
      addSealedEffects(specialEffects);
      specialEffects.add(StringTag.valueOf(ModSpecialEffects.DRAGON_PRESSURE_DOMAIN.getId().toString()));
      specialEffects.add(StringTag.valueOf(ModSpecialEffects.REVERSE_SCALE_HUNT.getId().toString()));
   }

   private static void addFinalInheritedEffects(ListTag specialEffects) {
      specialEffects.add(StringTag.valueOf(ModSpecialEffects.DEMONIC_BLOOD_PARASITE.getId().toString()));
      specialEffects.add(StringTag.valueOf(ModSpecialEffects.DRAGON_PRESSURE_DOMAIN.getId().toString()));
   }
}
