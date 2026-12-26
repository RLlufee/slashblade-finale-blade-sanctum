package QWQ.QingYi.annihilationblade.nightfall_dragon;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.common.SlashBladeStateSupport;
import QWQ.QingYi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import java.util.Set;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.MissingMappingsEvent;

/**
 * 魔龙夜陨老存档无损迁移与已退役实体注册项兼容处理。
 * <p>
 * 负责：
 * <ul>
 *   <li>在全局 SE 清理前先处理老存档魔龙夜陨，剥离遗留第三方失效 SE（{@code yakumoblade:*}），保留玩家移植的其他合法 SE/SA；</li>
 *   <li>对退役实体 {@code scale_guard_sword} 与 {@code nightfall_screen_shake} 执行 {@code MissingMappingsEvent.ignore()}，避免旧存档加载报错。</li>
 * </ul>
 */
@EventBusSubscriber(modid = Annihilationblade.MODID)
public final class NightfallLegacyMigration {
   private static final Set<String> RETIRED_ENTITY_PATHS = Set.of(
      "scale_guard_sword",
      "nightfall_screen_shake"
   );
   private static final Set<String> LEGACY_THIRD_PARTY_EFFECTS = Set.of(
      "yakumoblade:ghost_blade",
      "yakumoblade:sharpness_blade"
   );

   private NightfallLegacyMigration() {
   }

   /**
    * 对老存档魔龙夜陨执行无损 SE 迁移（在全局失效 SE 清理前调用）。
    * 仅存在需移除的遗留第三方条目时才写回 NBT，保留外部移植的合法 SE。
    */
   public static boolean migrateIfNeeded(ItemStack stack) {
      if (stack.isEmpty() || !NightfallDragonItemSupport.isNightfallDragon(stack)) {
         return false;
      }

      CompoundTag tag = stack.getTag();
      CompoundTag bladeState = tag != null && tag.contains("bladeState", 10) ? tag.getCompound("bladeState") : null;
      if (bladeState == null || !bladeState.contains("SpecialEffects", 9)) {
         return false;
      }

      ListTag existing = bladeState.getList("SpecialEffects", 8);
      if (existing.isEmpty()) {
         return false;
      }

      boolean dirty = false;
      for (int i = 0; i < existing.size(); i++) {
         if (LEGACY_THIRD_PARTY_EFFECTS.contains(existing.getString(i))) {
            dirty = true;
            break;
         }
      }
      if (!dirty) {
         return false;
      }

      ListTag migrated = new ListTag();
      for (int i = 0; i < existing.size(); i++) {
         String raw = existing.getString(i);
         if (!LEGACY_THIRD_PARTY_EFFECTS.contains(raw)) {
            migrated.add(StringTag.valueOf(raw));
         }
      }

      CompoundTag writableTag = stack.getOrCreateTag();
      CompoundTag writableState = writableTag.getCompound("bladeState");
      writableState.put("SpecialEffects", migrated);
      writableTag.put("bladeState", writableState);
      stack.getCapability(ItemSlashBlade.BLADESTATE).ifPresent(state -> {
         SlashBladeStateSupport.setSpecialEffects(state, migrated);
         writableTag.put("bladeState", state.serializeNBT());
      });
      return true;
   }

   @SubscribeEvent
   public static void onMissingMappings(MissingMappingsEvent event) {
      for (MissingMappingsEvent.Mapping<EntityType<?>> mapping : event.getMappings(ForgeRegistries.Keys.ENTITY_TYPES, Annihilationblade.MODID)) {
         ResourceLocation key = mapping.getKey();
         if (key != null && RETIRED_ENTITY_PATHS.contains(key.getPath())) {
            mapping.ignore();
         }
      }
   }
}
