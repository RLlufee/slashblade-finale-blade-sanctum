package QWQ.QingYi.annihilationbladeex.annihilation_blade.item;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.AnnihilationBladeDefinitions;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

public class ItemAnnihilationCore extends Item {
   public ItemAnnihilationCore() {
      super(new Properties().stacksTo(1));
   }

   @Override
   public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
      ItemStack itemStack = player.getItemInHand(hand);
      if (level.isClientSide) {
         return InteractionResultHolder.sidedSuccess(itemStack, true);
      }
      ItemStack godSword = getGodBladeFromManager(level);
      if (godSword.isEmpty()) {
         return InteractionResultHolder.fail(itemStack);
      }
      // 核心默认不可堆叠：直接替换当前手持槽位，彻底解决满背包时核心占最后一格导致唤醒失败的问题
      if (itemStack.getCount() <= 1) {
         player.setItemInHand(hand, godSword);
         return InteractionResultHolder.consume(godSword);
      }
      itemStack.shrink(1);
      if (!player.getInventory().add(godSword)) {
         player.drop(godSword, false);
      }
      return InteractionResultHolder.consume(itemStack);
   }

   @Override
   public void appendHoverText(@NotNull ItemStack stack, @NotNull Item.TooltipContext context, @NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
      super.appendHoverText(stack, context, tooltip, flag);
      tooltip.add(Component.translatable("item.annihilationbladeex.annihilation_core.tip"));
   }

   private static ItemStack getGodBladeFromManager(Level level) {
      return AnnihilationBladeDefinitions.createStack(level);
   }
}
