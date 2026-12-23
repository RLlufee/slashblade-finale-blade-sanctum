package QWQ.QingYi.annihilationbladeex.render_engine.gl;

import QWQ.QingYi.annihilationbladeex.render_engine.gl.FxCompat;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import QWQ.QingYi.annihilationbladeex.render_engine.EngineManager;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.RenderModule;
/**
 * Iris / Oculus 光影包下第一人称手部延迟重绘兼容桥。
 * <p>
 * 开启 Iris/Oculus 光影包时，光影管线会在 {@code LevelRenderer.renderLevel} 内部提前绘制第一人称手部，
 * 导致随后在 {@code AFTER_LEVEL} 执行的星穹后处理（冲击帧、黑洞折射、压暗、色差）直接糊在玩家持握的刀身上。
 * 本桥接类仅在「光影包激活 + 配置开启延迟手部 + 当前帧确实存在活跃星穹渲染 + 引擎未熔断」四重条件同时满足时生效；
 * 原版无光影或零星穹特效时恒返回 {@code false}，零开销直通放行。
 */
@OnlyIn(Dist.CLIENT)
public final class HandCompat {
   /** 标记当前是否正在由 {@code StellarisGameRendererMixin} 执行延迟后的第一人称手部重绘。 */
   public static boolean renderingLateHand;

   private HandCompat() {
   }

   /** 当前帧是否应取消 Iris 提前绘手，改在 {@code AFTER_LEVEL} 之后的 {@code GameRenderer#renderItemInHand} 中重绘。 */
   public static boolean shouldDeferIrisHand() {
      if (renderingLateHand) {
         return false;
      }
      EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
      if (!cfg.irisDeferHandWithShaderPack() || !cfg.rendererEnabled() || !cfg.withShaderPack()) {
         return false;
      }
      if (!FxCompat.isIrisLoaded() || !FxCompat.shaderPackActive() || EnginePipeline.INSTANCE.isFailed()) {
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
         return false;
      }
      if (EngineManager.hasWorkToRender(mc.gameRenderer.getMainCamera().getPosition())) {
         return true;
      }
      if (mc.player != null && mc.options.getCameraType().isFirstPerson()) {
         for (RenderModule module : EngineManager.modules()) {
            if (module.needsDeferredIrisHand(mc.player)) {
               return true;
            }
         }
      }
      return false;
   }
}
