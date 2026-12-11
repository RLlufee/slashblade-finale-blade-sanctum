package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.render_engine.EngineHookRegistry;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 多武器圣物级 GUI 光环通用定向钩子（Step 3.6 → Step T0.1 多武器泛化）。
 * <p>
 * 挂载于 {@link GuiGraphics} 唯一 7 参汇流方法，委托 {@link EngineHookRegistry} 按注册顺序路由至对应武器光环渲染器；
 * 未匹配或无注册钩子时首行 O(1) 短路，对其余所有物品零开销零影响。
 */
@Mixin(GuiGraphics.class)
public abstract class StellarisGuiItemMixin {
   @Inject(
      method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V",
      at = @At("HEAD")
   )
   private void annihilationblade$renderRelicHaloUnderlay(
      @Nullable LivingEntity entity, @Nullable Level level, ItemStack stack, int x, int y, int seed, int guiOffset, CallbackInfo ci
   ) {
      if (stack == null || stack.isEmpty()) {
         return;
      }
      EngineHookRegistry.renderGuiHaloUnderlay((GuiGraphics)(Object)this, entity, level, stack, x, y, guiOffset);
   }

   @Inject(
      method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V",
      at = @At("TAIL")
   )
   private void annihilationblade$renderRelicHaloOverlay(
      @Nullable LivingEntity entity, @Nullable Level level, ItemStack stack, int x, int y, int seed, int guiOffset, CallbackInfo ci
   ) {
      if (stack == null || stack.isEmpty()) {
         return;
      }
      EngineHookRegistry.renderGuiHaloOverlay((GuiGraphics)(Object)this, entity, level, stack, x, y, guiOffset);
   }
}
