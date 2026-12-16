package QWQ.QingYi.annihilationblade.annihilation_blade.render.world_rift;

import QWQ.QingYi.annihilationblade.render_engine.mesh.MeshPlaneSlicer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 断空 3.0 → 裂界·神威 3.0 客户端无损移交总线（Step T3.2 跨 SE 共振底座）。
 * <p>
 * 解决双幕式联动（W-D2：断空第一幕齐斩合缝后间隔 11 tick 开启神威第二幕群体扭杀）中的两大视觉痛点：
 * <ol>
 *   <li><b>零双尸体重叠</b>：断空在齐斩结束后把两半已剖分、仍保留实心深渊断面与真实皮肤的 {@link MeshPlaneSlicer.SplitMesh}
 *       原位定格登记至本总线；当神威引爆认领该实体时，断空同一帧立即让出渲染与抑制权，实现 0 帧跳变的无缝接力；</li>
 *   <li><b>斩痕化作引力导轨</b>：同步移交断空战场主斩痕与路径线段，供神威在第二幕直接点亮为多奇点共鸣引力导轨与潮汐桥。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusDankongRiftBridge {
   private static final long ENTRY_TTL_NS = 3_500_000_000L;
   private static final int MAX_RAIL_SEGMENTS = 16;

   /** 单个由断空剖分完毕、静待神威接管的 3D 双半残骸快照。 */
   public record HandoffCorpse(
      int entityId,
      Vec3 feetPos,
      Vec3 centerPos,
      float bodyRadius,
      MeshPlaneSlicer.SplitMesh splitMesh,
      @Nullable ResourceLocation skinTexture,
      Vector3f slashNormal,
      Vector3f slideDir,
      float splitProgress,
      long publishedNs
   ) {
   }

   /** 断空遗留的冰青斩痕线段，供神威升级为多奇点引力导轨。 */
   public record CutRail(Vec3 start, Vec3 end, Vec3 anchor, long publishedNs) {
   }

   private static final Map<Integer, HandoffCorpse> CORPSE_POOL = new HashMap<>(64);
   private static final Map<Integer, Long> CLAIMED_BY_RIFT_NS = new HashMap<>(64);
   private static final List<CutRail> CUT_RAILS = new ArrayList<>(MAX_RAIL_SEGMENTS);

   private TerminusDankongRiftBridge() {
   }

   /** 由 {@code TerminusDankongFx} 在联动模式下实时同步已劈开的目标残骸状态（保留最新分离进度）。 */
   public static void publishCorpse(
      int entityId,
      Vec3 feetPos,
      Vec3 centerPos,
      float bodyRadius,
      MeshPlaneSlicer.SplitMesh splitMesh,
      @Nullable ResourceLocation skinTexture,
      Vector3f slashNormal,
      Vector3f slideDir,
      float splitProgress
   ) {
      if (entityId < 0 || splitMesh == null) {
         return;
      }
      long now = System.nanoTime();
      if (isClaimedInternal(entityId, now)) {
         return;
      }
      CORPSE_POOL.put(entityId, new HandoffCorpse(
         entityId,
         feetPos,
         centerPos,
         bodyRadius,
         splitMesh,
         skinTexture,
         new Vector3f(slashNormal),
         new Vector3f(slideDir),
         splitProgress,
         now
      ));
   }

   /** 由 {@code TerminusDankongFx} 同步本场断空的主斩痕线段（用于第二幕引力导轨共振）。 */
   public static void publishCutRail(Vec3 start, Vec3 end, Vec3 anchor) {
      if (start == null || end == null || start.distanceToSqr(end) < 0.04) {
         return;
      }
      long now = System.nanoTime();
      pruneExpired(now);
      if (CUT_RAILS.size() >= MAX_RAIL_SEGMENTS) {
         CUT_RAILS.remove(0);
      }
      CUT_RAILS.add(new CutRail(start, end, anchor, now));
   }

   /** 由 {@code TerminusWorldRiftFx} 在联动爆发瞬间原子认领断空残骸（同时令断空同帧让出渲染权）。 */
   @Nullable
   public static HandoffCorpse claimCorpse(int entityId) {
      if (entityId < 0) {
         return null;
      }
      long now = System.nanoTime();
      pruneExpired(now);
      HandoffCorpse corpse = CORPSE_POOL.remove(entityId);
      if (corpse != null) {
         CLAIMED_BY_RIFT_NS.put(entityId, now);
      }
      return corpse;
   }

   /** 供 {@code TerminusDankongFx} 查询该目标是否已被第二幕神威接管（避免同帧画出双尸体）。 */
   public static boolean isClaimedByRift(int entityId) {
      if (entityId < 0 || CLAIMED_BY_RIFT_NS.isEmpty()) {
         return false;
      }
      return isClaimedInternal(entityId, System.nanoTime());
   }

   /** 主动标记某实体已由神威接管（即使该目标由神威自身预抓拍而非断空移交，亦防止两套残骸重影）。 */
   public static void markClaimed(int entityId) {
      if (entityId >= 0) {
         long now = System.nanoTime();
         CORPSE_POOL.remove(entityId);
         CLAIMED_BY_RIFT_NS.put(entityId, now);
      }
   }

   /** 拷贝并消费距 {@code focus} 最近的断空引力导轨（供多奇点共鸣网络使用）。 */
   public static void collectNearbyCutRails(Vec3 focus, double maxDist, List<CutRail> out) {
      long now = System.nanoTime();
      pruneExpired(now);
      double maxDistSqr = maxDist * maxDist;
      for (int i = 0; i < CUT_RAILS.size(); i++) {
         CutRail rail = CUT_RAILS.get(i);
         if (rail.anchor.distanceToSqr(focus) <= maxDistSqr) {
            out.add(rail);
         }
      }
   }

   /** 登出、切世界或调试重置时清空总线，零显存/引用残留。 */
   public static void clear() {
      CORPSE_POOL.clear();
      CLAIMED_BY_RIFT_NS.clear();
      CUT_RAILS.clear();
   }

   private static boolean isClaimedInternal(int entityId, long now) {
      Long ts = CLAIMED_BY_RIFT_NS.get(entityId);
      if (ts == null) {
         return false;
      }
      if (now - ts > ENTRY_TTL_NS) {
         CLAIMED_BY_RIFT_NS.remove(entityId);
         return false;
      }
      return true;
   }

   private static void pruneExpired(long now) {
      if (!CORPSE_POOL.isEmpty()) {
         CORPSE_POOL.entrySet().removeIf(e -> now - e.getValue().publishedNs > ENTRY_TTL_NS);
      }
      if (!CLAIMED_BY_RIFT_NS.isEmpty()) {
         CLAIMED_BY_RIFT_NS.entrySet().removeIf(e -> now - e.getValue() > ENTRY_TTL_NS);
      }
      if (!CUT_RAILS.isEmpty()) {
         Iterator<CutRail> it = CUT_RAILS.iterator();
         while (it.hasNext()) {
            if (now - it.next().publishedNs > ENTRY_TTL_NS) {
               it.remove();
            }
         }
      }
   }
}
