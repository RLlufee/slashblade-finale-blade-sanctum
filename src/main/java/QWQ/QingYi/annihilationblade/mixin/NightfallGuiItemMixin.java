package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.gui.NightfallGuiItemFboPass;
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
 * 魔龙夜陨 GUI 物品图标离屏 HDR FBO 实时流焰与双级 Bloom 接管钩子。
 * <p>
 * 优先级高于 {@link StellarisGuiItemMixin}：命中魔龙夜陨且离屏管线就绪时，
 * 接管单次图标绘制（绘制底层深渊双龙圣环、离屏捕获 3D 本体与重构耐久框、实时 SDF 流焰与双级 Bloom 并贴回活动目标）；
 * 未命中或引擎关闭/降级时直接放行原有渲染管线。
 */
@Mixin(value = GuiGraphics.class, priority = 950)
public abstract class NightfallGuiItemMixin {
   @Inject(
      method = "renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;IIII)V",
      at = @At("HEAD"),
      cancellable = true
   )
   private void annihilationblade$renderNightfallGuiItemWithFbo(
      @Nullable LivingEntity entity,
      @Nullable Level level,
      ItemStack stack,
      int x,
      int y,
      int seed,
      int guiOffset,
      CallbackInfo ci
   ) {
      if (stack == null || stack.isEmpty() || NightfallGuiItemFboPass.isCapturing()) {
         return;
      }
      if (!NightfallDragonItemSupport.isNightfallDragon(stack)) {
         return;
      }
      if (NightfallGuiItemFboPass.INSTANCE.renderIcon((GuiGraphics)(Object)this, entity, level, stack, x, y, seed, guiOffset)) {
         ci.cancel();
      }
   }
}
