package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisSlashTrailManager;
import com.mojang.blaze3d.vertex.PoseStack;
import mods.flammpfeil.slashblade.client.renderer.entity.SlashEffectRenderer;
import mods.flammpfeil.slashblade.entity.EntitySlashEffect;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 原版拔刀剑 {@link SlashEffectRenderer} 定向静默钩子（Step 3.6）。
 * <p>
 * 仅当：
 * <ol>
 *   <li>星穹渲染管线活跃（含总开关、未熔断、非 FALLBACK 且满足当前光影策略）、{@code replaceVanillaSlashEffect=true}、且三阶段刀光着色器就绪；</li>
 *   <li>该 {@link EntitySlashEffect} 的归属实体（{@code getOwner()} / {@code getShooter()}）正在持有「无尽星空」</li>
 * </ol>
 * 时，零延迟唤醒星穹三阶段双层星海剑气并取消旧版扁平贴图渲染；其余 4 把刀及任意第三方拔刀剑 100% 零影响。
 */
@Mixin(value = SlashEffectRenderer.class, remap = false)
public abstract class StellarisSlashEffectRendererMixin {
   @Inject(
      method = "render(Lmods/flammpfeil/slashblade/entity/EntitySlashEffect;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
      at = @At("HEAD"),
      cancellable = true,
      remap = false
   )
   private void annihilationblade$suppressVanillaSlashForStellaris(
      EntitySlashEffect entity,
      float entityYaw,
      float partialTicks,
      PoseStack matrixStackIn,
      MultiBufferSource bufferIn,
      int packedLightIn,
      CallbackInfo ci
   ) {
      if (entity == null) {
         return;
      }
      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      if (!cfg.replaceVanillaSlashEffect() || !StellarisShaders.warpReady() || !StellarisPipeline.INSTANCE.active()) {
         return;
      }
      Entity owner = entity.getOwner();
      if (owner == null) {
         owner = entity.getShooter();
      }
      if (owner instanceof LivingEntity living && InfinityStellarisItemSupport.isHoldingInfinityStellaris(living)) {
         StellarisSlashTrailManager.INSTANCE.onEntitySlashObserved(entity);
         StellarisSlashTrailManager.INSTANCE.recordVanillaSlashIntercepted();
         ci.cancel();
      }
   }
}
