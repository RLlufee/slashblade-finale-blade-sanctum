package QWQ.QingYi.annihilationblade.stellaris.engine.gl;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
/**
 * 256 格多人并发天空/体积步长预算守卫（Step 7.1 · 吸收 {@code SkyRenderBudget} 公开思想 100% 原创实现）。
 * <p>
 * <ul>
 *   <li>单人单大招（{@code load <= 1.25}）保持 {@code 1.00} 满血画质，零视觉妥协；</li>
 *   <li>多人 256 格内同时释放多座 SA 或 SA + 多发轨道炮时，按并发负载平滑缩放星海穹顶步数、
 *       Beer-Powder 体积云洞步数、极光层数与粒子发射率，彻底防止帧率雪崩。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class SkyRenderBudget {
   public static final double RADIUS_BLOCKS = 256.0;
   private static final double RADIUS_SQ = RADIUS_BLOCKS * RADIUS_BLOCKS;

   public record Snapshot(
      float concurrentLoad,
      int activeHeavySkyCount,
      float domeStepScale,
      float cloudStepScale,
      float particleRateScale,
      float auroraLayerScale
   ) {
      public static final Snapshot FULL = new Snapshot(0.0F, 0, 1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static Snapshot current = Snapshot.FULL;

   private SkyRenderBudget() {
   }

   /** 每渲染帧在 {@code StellarisPipeline.render} 开头根据 256 格内活跃大招实时计算预算快照。 */
   public static Snapshot updateFrame(Vec3 cameraPos, List<StellarisEffect> effects) {
      if (cameraPos == null || effects == null || effects.isEmpty()) {
         current = Snapshot.FULL;
         return current;
      }
      float load = 0.0F;
      int count = 0;
      for (int i = 0; i < effects.size(); i++) {
         StellarisEffect fx = effects.get(i);
         if (fx == null || fx.finished()) {
            continue;
         }
         float w = fx.skyBudgetWeight();
         if (w <= 1.0E-4F) {
            continue;
         }
         if (fx.focus().distanceToSqr(cameraPos) <= RADIUS_SQ) {
            // 正在平滑取消淡出的实例减半计权，避免二次释放衔接时误降质
            load += fx.isCancelling() ? (w * 0.45F) : w;
            count++;
         }
      }

      if (load <= 1.25F) {
         current = new Snapshot(load, count, 1.0F, 1.0F, 1.0F, 1.0F);
      } else if (load <= 2.25F) {
         current = new Snapshot(load, count, 0.75F, 0.72F, 0.65F, 0.75F);
      } else {
         current = new Snapshot(load, count, 0.55F, 0.55F, 0.40F, 0.55F);
      }
      return current;
   }

   public static Snapshot current() {
      return current;
   }

   public static void reset() {
      current = Snapshot.FULL;
   }
}
