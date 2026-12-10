package QWQ.QingYi.annihilationblade.mixin;

import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.fx.string_cut.StringCutEntitySliceRegistry;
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
 * SE 2「宇宙弦切 2.0」客户端真实实体切裂渲染静默钩子（Step 9.5）。
 * <p>
 * 当某非玩家、非 Boss 的标准生物正被 {@code StringCutFx} 经精确 3D Sutherland–Hodgman 平面剖分、
 * 以真实生物皮肤贴图 + 实心无尽星海横截面重绘（击杀碎裂全程 / 存活目标 4~6t 错位定格窗）时，
 * 临时屏蔽原版 {@link EntityRenderDispatcher#render} 以彻底杜绝“原版实体与切裂残躯重叠重影”。
 * <p>
 * 性能与安全保障：
 * <ul>
 *   <li>无弦切活跃时单次 {@code isEmpty()} O(1) 零分配直接返回；</li>
 *   <li>玩家本体永远豁免；</li>
 *   <li>注册表按帧序自动过期，且特效退场/世界切换/管线熔断/关闭配置项时瞬间恢复原版渲染，绝不残留隐形实体。</li>
 * </ul>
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
      if (entity == null || entity instanceof Player) {
         return;
      }
      int frameSeq = StellarisManager.renderFrameSeq();
      if (!StringCutEntitySliceRegistry.isSuppressed(entity.getId(), frameSeq)) {
         return;
      }
      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      if (!cfg.stringCutEntitySliceEnabled() || !StellarisPipeline.INSTANCE.active() || !StellarisShaders.shatterReady()) {
         return;
      }
      ci.cancel();
   }
}
