package QWQ.QingYi.annihilationblade.annihilation_blade.render.void_dominion;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃 3.0 空间蓝图域实时注册表（Step T4.3 · 跨 SE 联动共振底座）。
 * <p>
 * 取代旧版 {@code TerminusPhaseState} 仅基于玩家眼睛与单座领域静态满半径的全局标量判定：
 * <ul>
 *   <li>支持最多 {@value #MAX_DOMAINS} 座并发「虚无权域」同时上报；</li>
 *   <li>精确跟踪每座领域的<b>实时动态外边界 {@code outerR}</b>、<b>删档蓝图波前 {@code voidR}</b>、
 *       <b>现实重绘波前 {@code restoreR}</b> 与阶段权重；</li>
 *   <li>供全刀体、常驻神明环、刀光、3D 幻影刃及 SE 1~5 按各自<b>真实世界坐标</b>独立采样蓝图混合权重，
 *       即使玩家站在球外观察球内技能，或技能横跨球壳边界，均能实现准确的「球内纯黑瓷白 CAD × 球外冷靛原色」联动。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusBlueprintField {
   public static final int MAX_DOMAINS = 4;
   private static final long ENTRY_TTL_NS = 260_000_000L;
   private static final float EDGE_SOFTNESS = 0.90F;

   private static final class Slot {
      int ownerId = Integer.MIN_VALUE;
      double cx, cy, cz;
      float outerR;
      float voidR;
      float restoreR;
      float weight;
      int phase;
      long updatedNs;
   }

   private static final Slot[] SLOTS = new Slot[MAX_DOMAINS];
   static {
      for (int i = 0; i < MAX_DOMAINS; i++) {
         SLOTS[i] = new Slot();
      }
   }

   private TerminusBlueprintField() {
   }

   /**
    * 上报一座活跃虚无权域的实时动态球壳状态（每 tick 或每渲染帧调用）。
    *
    * @param ownerId  唯一实例标识（如 {@code System.identityHashCode(fx)} 或服务端句柄）
    * @param center   穹顶球心（世界绝对坐标）
    * @param outerR   当前外边界半径（展开期 0→R，随后保持 R）
    * @param voidR    当前已删档蓝图内半径（扫描期 0→R，坍缩期 R→0）
    * @param restoreR 当前现实重绘半径（重绘期 0→R，其余 0）
    * @param weight   总存在权重（0..1）
    * @param phase    阶段编号（0 展开 / 1 编目 / 2 扫描 / 3 坍缩 / 4 重绘）
    */
   public static void reportDomain(
      int ownerId,
      @Nullable Vec3 center,
      float outerR,
      float voidR,
      float restoreR,
      float weight,
      int phase
   ) {
      if (center == null || outerR <= 0.1F || weight <= 0.005F) {
         return;
      }
      long now = System.nanoTime();
      Slot chosen = null;
      Slot weakest = null;
      for (int i = 0; i < MAX_DOMAINS; i++) {
         Slot s = SLOTS[i];
         if (s.ownerId == ownerId) {
            chosen = s;
            break;
         }
         if (s.updatedNs == 0L || (now - s.updatedNs) > ENTRY_TTL_NS) {
            if (chosen == null) {
               chosen = s;
            }
         } else if (weakest == null || s.weight < weakest.weight) {
            weakest = s;
         }
      }
      if (chosen == null) {
         if (weakest != null && weight >= weakest.weight) {
            chosen = weakest;
         } else {
            return;
         }
      }
      chosen.ownerId = ownerId;
      chosen.cx = center.x;
      chosen.cy = center.y;
      chosen.cz = center.z;
      chosen.outerR = outerR;
      chosen.voidR = Math.max(0.0F, voidR);
      chosen.restoreR = Math.max(0.0F, restoreR);
      chosen.weight = Mth.clamp(weight, 0.0F, 1.0F);
      chosen.phase = phase;
      chosen.updatedNs = now;
   }

   /** 注销指定实例的蓝图球壳上报（特效销毁或切维时调用）。 */
   public static void removeDomain(int ownerId) {
      for (int i = 0; i < MAX_DOMAINS; i++) {
         if (SLOTS[i].ownerId == ownerId) {
            SLOTS[i].ownerId = Integer.MIN_VALUE;
            SLOTS[i].updatedNs = 0L;
            SLOTS[i].weight = 0.0F;
         }
      }
   }

   /** 采样指定世界坐标处的蓝图覆写强度（0..1，受实时外边界与重绘波前精确裁切）。 */
   public static float sampleAt(@Nullable Vec3 worldPos) {
      if (worldPos == null) {
         return 0.0F;
      }
      return sampleAt(worldPos.x, worldPos.y, worldPos.z);
   }

   /** 采样指定世界坐标处的蓝图覆写强度（0..1，零分配热路径）。 */
   public static float sampleAt(double x, double y, double z) {
      if (!TerminusConfigSnapshot.current().blueprintOverrideEnabled()) {
         return 0.0F;
      }
      long now = System.nanoTime();
      float best = 0.0F;
      for (int i = 0; i < MAX_DOMAINS; i++) {
         Slot s = SLOTS[i];
         if (s.updatedNs == 0L || (now - s.updatedNs) > ENTRY_TTL_NS || s.weight <= 0.005F) {
            continue;
         }
         double dx = x - s.cx;
         double dy = y - s.cy;
         double dz = z - s.cz;
         double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
         if (dist >= s.outerR + EDGE_SOFTNESS) {
            continue;
         }
         float inOuter = Mth.clamp((float)((s.outerR + EDGE_SOFTNESS * 0.5 - dist) / EDGE_SOFTNESS), 0.0F, 1.0F);
         float restored = 0.0F;
         if (s.phase >= 4 && s.restoreR > 0.05F) {
            restored = Mth.clamp((float)((s.restoreR + EDGE_SOFTNESS * 0.5 - dist) / EDGE_SOFTNESS), 0.0F, 1.0F);
         }
         float val = inOuter * (1.0F - restored) * s.weight;
         if (val > best) {
            best = val;
            if (best >= 0.999F) {
               return 1.0F;
            }
         }
      }
      return best;
   }

   /** 采样指定世界坐标处的“已删档深度蓝图”强度（仅扫描波前扫过且未坍缩的区域为 1，用于精细层次区分）。 */
   public static float sampleErasedAt(double x, double y, double z) {
      if (!TerminusConfigSnapshot.current().blueprintOverrideEnabled()) {
         return 0.0F;
      }
      long now = System.nanoTime();
      float best = 0.0F;
      for (int i = 0; i < MAX_DOMAINS; i++) {
         Slot s = SLOTS[i];
         if (s.updatedNs == 0L || (now - s.updatedNs) > ENTRY_TTL_NS || s.voidR <= 0.05F || s.weight <= 0.005F) {
            continue;
         }
         double dx = x - s.cx;
         double dy = y - s.cy;
         double dz = z - s.cz;
         double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
         float inVoid = Mth.clamp((float)((s.voidR + 0.45 - dist) / 0.90), 0.0F, 1.0F) * s.weight;
         if (inVoid > best) {
            best = inVoid;
         }
      }
      return best;
   }

   /**
    * 供 SE 1~5 跨 SE 联动统一调用：严格按该特效自身世界坐标决定蓝图强度（仅在调试强制蓝图态下全局返回 1.0）。
    */
   public static float sampleForEffect(@Nullable Vec3 worldPos, boolean debugForcedBlueprint) {
      if (debugForcedBlueprint) {
         return 1.0F;
      }
      if (!TerminusConfigSnapshot.current().comboResonanceEnabled()) {
         return 0.0F;
      }
      return sampleAt(worldPos);
   }

   public static boolean hasAnyActive() {
      long now = System.nanoTime();
      for (int i = 0; i < MAX_DOMAINS; i++) {
         Slot s = SLOTS[i];
         if (s.updatedNs != 0L && (now - s.updatedNs) <= ENTRY_TTL_NS && s.weight > 0.005F) {
            return true;
         }
      }
      return false;
   }

   public static int activeCount() {
      long now = System.nanoTime();
      int count = 0;
      for (int i = 0; i < MAX_DOMAINS; i++) {
         Slot s = SLOTS[i];
         if (s.updatedNs != 0L && (now - s.updatedNs) <= ENTRY_TTL_NS && s.weight > 0.005F) {
            count++;
         }
      }
      return count;
   }

   public static void clear() {
      for (int i = 0; i < MAX_DOMAINS; i++) {
         SLOTS[i].ownerId = Integer.MIN_VALUE;
         SLOTS[i].updatedNs = 0L;
         SLOTS[i].weight = 0.0F;
      }
   }
}
