package qwq.qingyi.annihilationblade.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import qwq.qingyi.annihilationblade.annihilation_blade.logic.SpatialFractureExecutor;
import qwq.qingyi.annihilationblade.event.AnnihilationFabricEvents;

/**
 * 在 {@link LivingEntity#actuallyHurt(ServerLevel, DamageSource, float)} 进入护甲减伤前，
 * 拦截并回调模组伤害修改与取消逻辑，同时承接 SA 施法霸体防击退。
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityDamageMixin {

   @Inject(method = "knockback(DDD)V", at = @At("HEAD"), cancellable = true)
   private void annihilationblade$cancelSpatialFractureKnockback(double strength, double x, double z, CallbackInfo ci) {
      LivingEntity self = (LivingEntity) (Object) this;
      if (!self.level().isClientSide() && SpatialFractureExecutor.shouldCancelKnockback(self)) {
         ci.cancel();
      }
   }

   @WrapOperation(
      method = "actuallyHurt",
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/entity/LivingEntity;getDamageAfterArmorAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F"
      )
   )
   private float annihilationblade$onLivingDamagePre(
      LivingEntity instance,
      DamageSource source,
      float amount,
      Operation<Float> original,
      @Share("annihilationbladeCancelPre") LocalBooleanRef canceledRef
   ) {
      float modified = AnnihilationFabricEvents.onLivingDamagePre(instance, source, amount);
      if (modified == Float.NEGATIVE_INFINITY) {
         canceledRef.set(true);
         return 0.0F;
      }
      return original.call(instance, source, modified);
   }

   @Inject(
      method = "actuallyHurt",
      at = @At(
         value = "INVOKE",
         target = "Lnet/minecraft/world/entity/LivingEntity;getDamageAfterMagicAbsorb(Lnet/minecraft/world/damagesource/DamageSource;F)F"
      ),
      cancellable = true
   )
   private void annihilationblade$cancelAfterPre(
      ServerLevel level,
      DamageSource source,
      float amount,
      CallbackInfo ci,
      @Share("annihilationbladeCancelPre") LocalBooleanRef canceledRef
   ) {
      if (canceledRef.get()) {
         ci.cancel();
      }
   }
}
