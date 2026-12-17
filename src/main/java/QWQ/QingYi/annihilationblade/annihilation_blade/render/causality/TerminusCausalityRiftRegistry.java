package QWQ.QingYi.annihilationblade.annihilation_blade.render.causality;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 活跃时空裂痕跨 SE 联动注册表（Step T3.3 落地，为 Step T4 零返工铺桥）。
 * <p>
 * 实时维护当前客户端世界中所有处于活跃张开态的 3D 因果时空裂痕（剔除仅剩闭合残疤的裂痕），
 * 供后续跨 SE 联动体系零侵入查询：
 * <ul>
 *   <li><b>归墟回响 × 因果坍缩（Step T4）</b>：反击锁链检索目标周边活跃裂痕，形成贯穿多道裂口的立体因果光网；</li>
 *   <li><b>幻影审判 × 因果坍缩（Step T4）</b>：3D 棱晶幻影刃直接从悬浮的活跃裂痕内部破门射出，形成八方包围齐射；</li>
 *   <li><b>Tooltip / 诊断 HUD</b>：查询当前活跃裂痕数量与吞噬负载。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusCausalityRiftRegistry {
   private static final int MAX_PUBLISHED_RIFTS = 96;
   private static final List<ActiveRiftSnapshot> ACTIVE_RIFTS = new ArrayList<>(32);
   private static int lastUpdatedFrameSeq = Integer.MIN_VALUE;

   private TerminusCausalityRiftRegistry() {
   }

   /** 单道活跃 3D 时空裂痕的不可变空间快照。 */
   public record ActiveRiftSnapshot(
      Vec3 center,
      Vector3f spine,
      Vector3f faceNormal,
      Vector3f across,
      float halfHeight,
      float openFactor,
      float devourOverload
   ) {
   }

   /** 由 {@link TerminusCausalityFx} 每帧统一刷新活跃裂痕快照列表。 */
   static void publishFrame(int frameSeq, List<ActiveRiftSnapshot> snapshots) {
      lastUpdatedFrameSeq = frameSeq;
      ACTIVE_RIFTS.clear();
      if (snapshots == null || snapshots.isEmpty()) {
         return;
      }
      int limit = Math.min(MAX_PUBLISHED_RIFTS, snapshots.size());
      for (int i = 0; i < limit; i++) {
         ACTIVE_RIFTS.add(snapshots.get(i));
      }
   }

   /** 查询距 {@code center} 不超过 {@code maxRadius} 的全部活跃 3D 裂痕，写入 {@code out}（按距离升序）。 */
   public static int queryNearby(Vec3 center, double maxRadius, int maxCount, List<ActiveRiftSnapshot> out) {
      if (center == null || out == null || maxCount <= 0 || ACTIVE_RIFTS.isEmpty()) {
         return 0;
      }
      double rSqr = maxRadius * maxRadius;
      int added = 0;
      for (int i = 0; i < ACTIVE_RIFTS.size(); i++) {
         ActiveRiftSnapshot snap = ACTIVE_RIFTS.get(i);
         if (snap.center.distanceToSqr(center) <= rSqr) {
            out.add(snap);
            added++;
            if (added >= maxCount) {
               break;
            }
         }
      }
      if (added > 1) {
         out.sort((a, b) -> Double.compare(a.center.distanceToSqr(center), b.center.distanceToSqr(center)));
      }
      return added;
   }

   /** 当前活跃 3D 因果裂痕总数（不含已闭合残疤）。 */
   public static int activeCount() {
      return ACTIVE_RIFTS.size();
   }

   /** 最近一次刷新的渲染帧序号。 */
   public static int lastUpdatedFrameSeq() {
      return lastUpdatedFrameSeq;
   }

   /** 登出、切维度或重置诊断时清空注册表。 */
   public static void clear() {
      ACTIVE_RIFTS.clear();
      lastUpdatedFrameSeq = Integer.MIN_VALUE;
   }
}
