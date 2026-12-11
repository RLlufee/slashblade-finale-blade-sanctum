package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.blade.StellarisGuiHaloRenderer;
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
 * 圣物级 GUI 星海光环定向钩子（Step 3.6）。
 * <p>
 * 挂载于 {@link GuiGraphics} 唯一 7 参汇流方法，首行即以 {@link InfinityStellarisItemSupport#isInfinityStellaris} 毫秒级短路；
 * 仅对「无尽星空」绘制 24×24 羽化极夜星海背衬与 18×18 表层 4/8 芒钻石星辉，其余所有物品零开销零影响。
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
      if (stack == null || stack.isEmpty() || !InfinityStellarisItemSupport.isInfinityStellaris(stack)) {
         return;
      }
      StellarisGuiHaloRenderer.renderUnderlay((GuiGraphics)(Object)this, x, y, guiOffset);
   }

   @Inject(
      method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V",
      at = @At("TAIL")
   )
   private void annihilationblade$renderRelicHaloOverlay(
      @Nullable LivingEntity entity, @Nullable Level level, ItemStack stack, int x, int y, int seed, int guiOffset, CallbackInfo ci
   ) {
      if (stack == null || stack.isEmpty() || !InfinityStellarisItemSupport.isInfinityStellaris(stack)) {
         return;
      }
      StellarisGuiHaloRenderer.renderOverlay((GuiGraphics)(Object)this, x, y, guiOffset);
   }
}
