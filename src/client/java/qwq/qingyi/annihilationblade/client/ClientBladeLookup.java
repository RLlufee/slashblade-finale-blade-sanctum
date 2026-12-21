package qwq.qingyi.annihilationblade.client;

import mods.flammpfeil.slashblade.client.renderer.model.BladeModelManager;
import mods.flammpfeil.slashblade.registry.slashblade.SlashBladeDefinition;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;

import javax.annotation.Nullable;
import java.util.Map.Entry;

/**
 * 客户端拔刀剑命名刀定义查询工具（适配 MC 26.1.2 Identifier 与 SlashBlade-Refabricated 26.1.2）。
 */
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

        for (Entry<ResourceKey<SlashBladeDefinition>, SlashBladeDefinition> entry : registry.entrySet()) {
            if (entry.getKey() != null) {
                Identifier id = entry.getKey().identifier();
                if (id.getNamespace().equals(AnnihilationBladeex.MODID) && id.getPath().equals(bladeName)) {
                    ItemStack stack = bladeItem == null
                            ? entry.getValue().getBlade()
                            : entry.getValue().getBlade(bladeItem);
                    return stack.copy();
                }
            }
        }
        return ItemStack.EMPTY;
    }
}
