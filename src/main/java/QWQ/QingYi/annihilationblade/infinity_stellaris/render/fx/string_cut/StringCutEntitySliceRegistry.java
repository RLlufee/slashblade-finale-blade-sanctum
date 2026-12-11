package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.string_cut;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * SE 2「宇宙弦切 2.0」客户端真实实体切裂接管注册表（Step 9.5）。
 * <p>
 * 仅当某非玩家、非 Boss 的标准生物正在由 {@link StringCutFx} 渲染带真实皮肤贴图与实心无尽星海横截面的
 * 精确 3D 平面切裂刚体时（包括击杀碎裂全程与存活目标 5 tick 错位定格窗），才在此注册其 {@code entityId}，
 * 供 {@code StellarisStringSliceEntityMixin} 以 O(1) 零分配开销临时静默原版渲染避免重叠重影。
 * 一旦特效结束、退场、跨维或玩家关闭配置，立即释放，绝不残留隐形生物。
 */
@OnlyIn(Dist.CLIENT)
public final class StringCutEntitySliceRegistry {
   private static final Int2IntOpenHashMap SUPPRESSED_UNTIL_FRAME = new Int2IntOpenHashMap();
   private static int lastPruneFrame = Integer.MIN_VALUE;

   private StringCutEntitySliceRegistry() {
   }

   /** 标记某实体在当前渲染帧及下一帧应由星穹 3D 实心贴图切片渲染器接管（避免首帧闪烁与结束残留）。 */
   public static void markSuppressed(int entityId, int currentFrameSeq) {
      if (entityId < 0) {
         return;
      }
      int expireFrame = currentFrameSeq + 1;
      int existing = SUPPRESSED_UNTIL_FRAME.getOrDefault(entityId, Integer.MIN_VALUE);
      if (expireFrame > existing) {
         SUPPRESSED_UNTIL_FRAME.put(entityId, expireFrame);
      }
   }

   /** 立即撤销单个实体的原版渲染屏蔽（例如存活目标咔哒合拢瞬间立刻恢复原版模型）。 */
   public static void unmark(int entityId) {
      if (entityId >= 0) {
         SUPPRESSED_UNTIL_FRAME.remove(entityId);
      }
   }

   /** 按帧清理已过期的屏蔽条目，保证特效结束后绝无隐形残留。 */
   public static void prune(int currentFrameSeq) {
      if (SUPPRESSED_UNTIL_FRAME.isEmpty() || lastPruneFrame == currentFrameSeq) {
         return;
      }
      lastPruneFrame = currentFrameSeq;
      SUPPRESSED_UNTIL_FRAME.int2IntEntrySet().removeIf(e -> e.getIntValue() < currentFrameSeq);
   }

   /** Mixin 热路径 O(1) 零分配判定：当无活跃弦切时直接单次 isEmpty 短路返回 false。 */
   public static boolean isSuppressed(int entityId, int currentFrameSeq) {
      if (SUPPRESSED_UNTIL_FRAME.isEmpty() || entityId < 0) {
         return false;
      }
      int until = SUPPRESSED_UNTIL_FRAME.getOrDefault(entityId, Integer.MIN_VALUE);
      if (until < currentFrameSeq) {
         if (until != Integer.MIN_VALUE) {
            SUPPRESSED_UNTIL_FRAME.remove(entityId);
         }
         return false;
      }
      return true;
   }

   public static void clear() {
      SUPPRESSED_UNTIL_FRAME.clear();
      lastPruneFrame = Integer.MIN_VALUE;
   }

   public static int activeSuppressedCount() {
      return SUPPRESSED_UNTIL_FRAME.size();
   }
}
