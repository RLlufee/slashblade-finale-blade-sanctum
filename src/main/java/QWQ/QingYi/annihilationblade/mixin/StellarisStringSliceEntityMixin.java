package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.render_engine.EngineHookRegistry;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 多武器 3D 实体切裂 / 绞拧 / 蓝图蒸发原版渲染静默钩子（Step 9.5 → Step T0.1 泛化）。
 * <p>
 * 委托 {@link EngineHookRegistry#isEntityRenderSuppressed} 判定是否由当前活跃 3D 实体网格渲染器接管
 * （覆盖无尽星空宇宙弦切剖分，以及湮灭之刃断空剖分、神威活体绞拧与虚无权域水平切片蒸发）；
 * 玩家本体永远豁免，无活跃接管时 O(1) 零分配短路。
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class StellarisStringSliceEntityMixin {
   @Inject(method = "render", at = @At("HEAD"), cancellable = true)
   private <E extends Entity> void annihilationblade$suppressSlicedEntityVanillaRender(
      E entity,
      double x,
      double y,
      double z,
      float rotationYaw,
      float partialTicks,
      PoseStack poseStack,
      MultiBufferSource buffer,
      int packedLight,
      CallbackInfo ci
   ) {
      if (entity == null || entity instanceof Player || !EnginePipeline.INSTANCE.active()) {
         return;
      }
      int frameSeq = EngineManager.renderFrameSeq();
      if (EngineHookRegistry.isEntityRenderSuppressed(entity, frameSeq)) {
         ci.cancel();
      }
   }
}
