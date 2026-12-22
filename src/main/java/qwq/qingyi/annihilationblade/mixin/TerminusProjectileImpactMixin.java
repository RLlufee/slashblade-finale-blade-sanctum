package qwq.qingyi.annihilationblade.mixin;

import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.TerminusEcho;

/**
 * 归墟回响（SE 4）敌对投射物拦截与倒演反噬公共 Mixin。
 */
@Mixin(Projectile.class)
public abstract class TerminusProjectileImpactMixin {
    @Inject(
            method = "hitTargetOrDeflectSelf(Lnet/minecraft/world/phys/HitResult;)Lnet/minecraft/world/entity/projectile/ProjectileDeflection;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void annihilationbladeex$onProjectileImpact(
            HitResult hitResult,
            CallbackInfoReturnable<ProjectileDeflection> cir
    ) {
        Projectile self = (Projectile) (Object) this;
        if (self.level().isClientSide()) {
            return;
        }
        if (TerminusEcho.tryInterceptProjectileImpact(self, hitResult)) {
            cir.setReturnValue(ProjectileDeflection.NONE);
        }
    }
}
