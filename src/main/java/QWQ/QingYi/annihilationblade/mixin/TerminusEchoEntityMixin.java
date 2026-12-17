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
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 归墟回响因果定格 / 打击停帧实体渲染微颤单职责客户端 Mixin（Step T4.1）。
 * <p>
 * 挂载于 {@link EntityRenderDispatcher#render}（排在静默取消钩子之后）：
 * 仅当实体处于因果锁印/凝滞态且未被剖分接管时，对其施加因果高频微颤与停帧压栈，
 * 并在 {@code RETURN} 时严格对称弹栈；无活跃钩子时 O(1) 零分配短路。
 */
@Mixin(value = EntityRenderDispatcher.class, priority = 1100)
public abstract class TerminusEchoEntityMixin {
   @Unique
   private int annihilationblade$stasisPushDepth;

   @Inject(method = "render", at = @At("HEAD"))
   private <E extends Entity> void annihilationblade$pushCausalStasisPose(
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
      if (ci.isCancelled() || entity == null || entity instanceof Player || !EnginePipeline.INSTANCE.active()) {
         return;
      }
      int frameSeq = EngineManager.renderFrameSeq();
      if (EngineHookRegistry.tryPushEntityStasis(entity, frameSeq, poseStack)) {
         this.annihilationblade$stasisPushDepth++;
      }
   }

   @Inject(method = "render", at = @At("RETURN"))
   private <E extends Entity> void annihilationblade$popCausalStasisPose(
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
      if (this.annihilationblade$stasisPushDepth > 0 && poseStack != null) {
         this.annihilationblade$stasisPushDepth--;
         poseStack.popPose();
      }
   }
}
