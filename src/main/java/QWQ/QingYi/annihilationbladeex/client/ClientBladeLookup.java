package QWQ.QingYi.annihilationbladeex.client;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import java.util.Map.Entry;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.client.renderer.model.BladeModelManager;
import mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition;
import net.minecraft.client.Minecraft;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 客户端拔刀剑命名刀定义查询工具（适配 1.21.1 HolderLookup.Provider 与 annihilationbladeex 命名空间）。
 */
@OnlyIn(Dist.CLIENT)
public final class ClientBladeLookup {
   private ClientBladeLookup() {
   }

   public static ItemStack getNamedBladeFromManager(String bladeName) {
      return getNamedBladeFromManager(bladeName, null);
   }

   public static ItemStack getNamedBladeFromManager(String bladeName, @Nullable Item bladeItem) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.getConnection() == null) {
         return ItemStack.EMPTY;
      }

      Registry<SlashBladeDefinition> registry;
      try {
         registry = BladeModelManager.getClientSlashBladeRegistry();
      } catch (RuntimeException ignored) {
         return ItemStack.EMPTY;
      }
      if (registry == null) {
         return ItemStack.EMPTY;
      }

      HolderLookup.Provider registries = mc.level != null ? mc.level.registryAccess() : mc.getConnection().registryAccess();
      for (Entry<ResourceKey<SlashBladeDefinition>, SlashBladeDefinition> entry : registry.entrySet()) {
         if (entry.getKey() != null) {
            ResourceLocation id = entry.getKey().location();
            if (id.getNamespace().equals(AnnihilationBladeEX.MODID) && id.getPath().equals(bladeName)) {
               ItemStack stack;
               if (registries != null) {
                  stack = bladeItem == null
                     ? entry.getValue().getBlade(registries)
                     : entry.getValue().getBlade(bladeItem, registries);
               } else {
                  stack = bladeItem == null ? entry.getValue().getBlade() : entry.getValue().getBlade(bladeItem);
               }
               return stack.copy();
            }
         }
      }

      return ItemStack.EMPTY;
   }
}
