package qwq.qingyi.annihilationblade.annihilation_blade.item;

import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import qwq.qingyi.annihilationblade.annihilation_blade.AnnihilationBladeDefinitions;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;
import qwq.qingyi.annihilationblade.registry.ModItems;

/**
 * 湮灭之刃（Annihilation Blade）物品与持刀识别公共工具类（MC 26.1.2 CCA 适配版，双端安全、热路径零分配）。
 */
public final class AnnihilationBladeItemSupport {
    private AnnihilationBladeItemSupport() {
    }

    /** 判定指定物品栈是否为湮灭之刃（支持专属物品注册项及旧存档命名刀翻译键标识）。 */
    public static boolean isAnnihilationBlade(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.is(ModItems.ANNIHILATION_BLADE)) {
            return true;
        }
        if (AnnihilationBladeDefinitions.DESCRIPTION_ID.equals(stack.getItem().getDescriptionId())) {
            return true;
        }
        return SlashBladeStateSupport.state(stack)
                .map(state -> AnnihilationBladeDefinitions.DESCRIPTION_ID.equals(state.getTranslationKey()))
                .orElse(false);
    }

    /** 判断生物主手或副手是否持有湮灭之刃。 */
    public static boolean isHoldingAnnihilationBlade(@Nullable LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        return isAnnihilationBlade(entity.getMainHandItem()) || isAnnihilationBlade(entity.getOffhandItem());
    }

    /** 返回生物当前主手（优先）或副手持有的湮灭之刃物品栈；未持有时返回 {@link ItemStack#EMPTY}。 */
    public static ItemStack heldAnnihilationBlade(@Nullable LivingEntity entity) {
        if (entity == null) {
            return ItemStack.EMPTY;
        }
        ItemStack main = entity.getMainHandItem();
        if (isAnnihilationBlade(main)) {
            return main;
        }
        ItemStack off = entity.getOffhandItem();
        if (isAnnihilationBlade(off)) {
            return off;
        }
        return ItemStack.EMPTY;
    }
}
