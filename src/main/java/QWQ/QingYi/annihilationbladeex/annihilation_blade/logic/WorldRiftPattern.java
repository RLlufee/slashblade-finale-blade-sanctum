package QWQ.QingYi.annihilationbladeex.annihilation_blade.logic;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * SE「裂界·神威绞杀」服务端与客户端共用的时间轴、锚点与空间跃迁曲线。
 * <p>
 * 仅引用双端通用的 Minecraft 数学与实体坐标类型，禁止引用任何客户端渲染类。
 */
public final class WorldRiftPattern {
   // ───────── 独立模式（断空关闭）：单链神威跳跃 Route A 四拍电影节拍（收 → 凝 → 裂 → 寂） ─────────
   /** 第 1 拍：真空骤收 —— 空间猛然向奇点内攥完成（tick）。 */
   public static final int OPEN_END_TICK = 3;
   /** 第 3 拍：临界裂界斩断 —— 活体强扭达极限并沿斜轴撕开空间断口，服务端同步抹除目标（tick）。 */
   public static final int SNAP_TICK = 14;
   /** 单链跃迁拍点：待前一枚目标完成裂界斩断并吞噬大半残骸后（+7t 清晰呼吸拍）再射出空间裂丝猎杀下一目标（tick）。 */
   public static final int HOP_TICK = 21;
   /** 第 4 拍：被拧断的 3D Voronoi 残骸完全抽缩归零进入纯黑视界（tick）。 */
   public static final int SUCK_END_TICK = 24;
   /** 奇点坍缩成冷青光针熄灭与空间弹性复原起点（tick）。 */
   public static final int SEAL_START_TICK = 23;
   /** 单节点自真空骤收至空间归寂淡出完毕总时长（tick）。 */
   public static final int NODE_LIFETIME = 29;

   // ───────── 断空联动模式：两幕分明（第一幕断空齐斩合缝后间隔 11 tick 开启第二幕群体神威） ─────────
   /** 断空齐斩处决后延迟 11 tick（对应断空客户端 sheatheT = 5 + 11 = 16t，世界切片刚合缝完毕），开启清晰可辨的第二幕群体神威。 */
   public static final int LINKAGE_DELAY_TICKS = 11;
   /** 断空联动群体目标按距离由近到远错峰展开神威的最大跨度（tick）。 */
   public static final int LINKAGE_STAGGER_MAX = 5;
   /** 断空联动单个残骸奇点短暂蓄压卷吸后触发裂界斩断的时间点（相对该目标起爆 tick）。 */
   public static final int LINKAGE_SNAP_OFFSET = 3;
   /** 断空联动单个残骸完全被吸穿归零的时间点（相对该目标起爆 tick）。 */
   public static final int LINKAGE_SUCK_END = 20;
   /** 断空联动单个残骸自爆发至奇点归零回弹淡出完毕总时长（tick）。 */
   public static final int LINKAGE_NODE_LIFETIME = 27;

   private WorldRiftPattern() {
   }

   /** 神威奇点锚点：落在实体胸口偏上位置（高度 56%），更契合扭曲躯干与头颈的视觉重心。 */
   public static Vec3 vortexCenter(Entity entity) {
      return vortexCenter(entity.position(), entity.getBbHeight());
   }

   /** 由脚底坐标与身高推导神威奇点中心。 */
   public static Vec3 vortexCenter(Vec3 foot, double height) {
      return foot.add(0.0, Math.max(0.6, height) * 0.56, 0.0);
   }

   /** 独立模式单节点最大持续时长估算（服务端持续特效基础寿命）。 */
   public static int singleChainDuration(int maxChain) {
      int clamped = Math.max(1, Math.min(16, maxChain));
      return clamped * HOP_TICK + NODE_LIFETIME + 8;
   }

   /** 断空联动模式计算按距离分布的错峰起爆 tick（0 .. LINKAGE_STAGGER_MAX）。 */
   public static int linkageStaggerTick(double distance, double maxDistance) {
      double norm = Mth.clamp(distance / Math.max(4.0, maxDistance), 0.0, 1.0);
      return Mth.clamp((int)Math.round(norm * LINKAGE_STAGGER_MAX), 0, LINKAGE_STAGGER_MAX);
   }

   /** 独立模式活体扭曲阶段进度（0..1，前段沉稳蓄压、后段急剧加速冲向临界裂界斩断）。 */
   public static float liveTwistProgress(float localAge) {
      float t = Mth.clamp(localAge / (float)SNAP_TICK, 0.0F, 1.0F);
      return t * (0.38F + 0.62F * t);
   }

   /** 临界裂界前的“绷弦预备拍”张力曲线（0..1，在抵达 SNAP_TICK 前最后 3.5 tick 急剧绷紧赤道空间裂线）。 */
   public static float preSnapTension(float localAge, boolean linkage) {
      float snapAt = linkage ? (float)LINKAGE_SNAP_OFFSET : (float)SNAP_TICK;
      float lead = linkage ? 2.2F : 3.6F;
      if (localAge >= snapAt || localAge <= snapAt - lead) {
         return 0.0F;
      }
      float k = Mth.clamp((localAge - (snapAt - lead)) / lead, 0.0F, 1.0F);
      return k * k * (3.0F - 2.0F * k);
   }

   /** 拧断后 3D 躯壳沿螺旋急速抽缩进奇点黑洞的进度（0..1）。 */
   public static float implodeProgress(float sinceSnap, float duration) {
      float t = Mth.clamp(sinceSnap / Math.max(1.0F, duration), 0.0F, 1.0F);
      return t * t * (2.2F - 1.2F * t);
   }

   /** 临界拧断后的 3D Voronoi 晶胞外崩包络（前 18% 短促爆裂微崩，随后被奇点引力强行拉回归零）。 */
   public static float voronoiExplodeEnvelope(float sinceSnap, float duration) {
      float t = Mth.clamp(sinceSnap / Math.max(1.0F, duration), 0.0F, 1.0F);
      if (t <= 0.0F || t >= 1.0F) {
         return 0.0F;
      }
      if (t < 0.22F) {
         float k = t / 0.22F;
         return 1.0F - (1.0F - k) * (1.0F - k) * (1.0F - k);
      }
      float k = (t - 0.22F) / 0.78F;
      float inv = 1.0F - k;
      return inv * inv * (0.45F + 0.55F * inv);
   }

   /** 奇点吞噬归零后（无因果接管时）的空间弹性回弹波包络（0..1）。 */
   public static float sealReboundPulse(float localAge, boolean linkage, boolean causalityHandoff) {
      if (causalityHandoff) {
         return 0.0F;
      }
      float sealStart = linkage ? (LINKAGE_SUCK_END - 1.0F) : (float)SEAL_START_TICK;
      float dt = localAge - sealStart;
      if (dt < 0.0F || dt > 8.0F) {
         return 0.0F;
      }
      float k = dt / 8.0F;
      return (float)Math.sin(k * Math.PI) * (1.0F - 0.45F * k);
   }

   /** 单链跃迁折线弧采样点：在两点间加入轻微偏置弧度，增强空间裂线折跃感。 */
   public static Vec3 hopArcPoint(Vec3 from, Vec3 to, double t, long seed) {
      double clamped = Mth.clamp(t, 0.0, 1.0);
      Vec3 linear = from.lerp(to, clamped);
      Vec3 diff = to.subtract(from);
      double dist = diff.length();
      if (dist < 1.0E-4) {
         return linear;
      }
      Vec3 dir = diff.scale(1.0 / dist);
      Vec3 side = dir.cross(new Vec3(0.0, 1.0, 0.0));
      if (side.lengthSqr() < 1.0E-5) {
         side = new Vec3(1.0, 0.0, 0.0);
      } else {
         side = side.normalize();
      }
      Vec3 up = side.cross(dir).normalize();
      double sign = (seed & 1L) == 0L ? 1.0 : -1.0;
      double arch = Math.sin(Math.PI * clamped) * Math.min(2.2, dist * 0.16);
      return linear.add(side.scale(arch * 0.65 * sign)).add(up.scale(arch * 0.45));
   }
}
