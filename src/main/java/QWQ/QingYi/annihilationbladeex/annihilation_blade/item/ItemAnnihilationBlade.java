package QWQ.QingYi.annihilationbladeex.annihilation_blade.item;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.AnnihilationBladeDefinitions;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

public class ItemAnnihilationBlade extends ItemSlashBlade {
   public ItemAnnihilationBlade() {
      super(Tiers.NETHERITE, 100, -2.4F, new Properties().fireResistant().stacksTo(1));
   }

   @Override
   public boolean isDamageable(@NotNull ItemStack stack) {
      return false;
   }

   @Override
   public @NotNull ItemStack getDefaultInstance() {
      return AnnihilationBladeDefinitions.createStack();
   }

   @Override
   public void inventoryTick(@NotNull ItemStack stack, @NotNull Level level, @NotNull Entity entity, int slotId, boolean isSelected) {
      // 在 super.inventoryTick 触发 SlashBladeEvent.UpdateEvent 前清理旧版或未注册的本模组 SE
      if (!level.isClientSide) {
         AnnihilationBladeDefinitions.sanitizeSpecialEffects(stack);
      }
      super.inventoryTick(stack, level, entity, slotId, isSelected);
      // 玩家背包中的周期校准已由 ModEventHandler 统一处理；此处仅兜底非玩家实体持有场景
      if (!level.isClientSide && !(entity instanceof Player) && entity.tickCount % 20 == 0) {
         AnnihilationBladeDefinitions.ensureStats(stack, level);
      }
   }

   @Override
   public void releaseUsing(@NotNull ItemStack stack, @NotNull Level level, @NotNull LivingEntity entityLiving, int timeLeft) {
      AnnihilationBladeDefinitions.refreshHeldStats(stack, entityLiving);
      super.releaseUsing(stack, level, entityLiving, timeLeft);
   }
}
