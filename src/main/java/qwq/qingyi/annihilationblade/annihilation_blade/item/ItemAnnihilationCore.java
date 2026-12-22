package qwq.qingyi.annihilationblade.annihilation_blade.item;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import qwq.qingyi.annihilationblade.annihilation_blade.AnnihilationBladeDefinitions;

public class ItemAnnihilationCore extends Item {
    public ItemAnnihilationCore(Item.Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public @NotNull InteractionResult use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
        ItemStack itemStack = player.getItemInHand(hand);
        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        ItemStack godSword = AnnihilationBladeDefinitions.createStack(level);
        if (godSword.isEmpty()) {
            return InteractionResult.FAIL;
        }
        // 核心默认不可堆叠：直接替换当前手持槽位，彻底解决满背包时核心占最后一格导致唤醒失败的问题
        if (itemStack.getCount() <= 1) {
            player.setItemInHand(hand, godSword);
            return InteractionResult.CONSUME;
        }
        itemStack.shrink(1);
        if (!player.getInventory().add(godSword)) {
            player.drop(godSword, false);
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(
            @NotNull ItemStack stack,
            @NotNull Item.TooltipContext context,
            @NotNull TooltipDisplay display,
            @NotNull Consumer<Component> tooltip,
            @NotNull TooltipFlag flag
    ) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        tooltip.accept(Component.translatable("item.annihilationbladeex.annihilation_core.tip"));
    }
}
