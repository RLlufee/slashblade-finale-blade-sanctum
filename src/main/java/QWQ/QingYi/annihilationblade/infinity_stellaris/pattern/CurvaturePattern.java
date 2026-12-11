package QWQ.QingYi.annihilationblade.infinity_stellaris.pattern;

import net.minecraft.world.phys.Vec3;

/**
 * SE 4「曲率撕裂（Curvature Rupture）」双端共享协议与拓扑位打包工具（零客户端依赖）。
 * <p>
 * 复用现有 {@code FxEventPacket} / {@code FxSustainPacket}，严格保持 {@code ModNetwork.PROTOCOL_VERSION = "17"}：
 * <ul>
 *   <li>{@code FxTypes.STELLARIS_CURVATURE_DOMAIN (24)}（持续随身领域）：
 *     <ul>
 *       <li>{@code origin} = 领域中心世界坐标（施法者脚下）；</li>
 *       <li>{@code direction} = 施法者水平运动/视线前向单位向量（驱动阿库别瑞泡前蓝后红双极主轴）；</li>
 *       <li>{@code radius} = 领域作用半径（默认 22.0m）；</li>
 *       <li>{@code scale} = {@code visualScale}；</li>
 *       <li>{@code intParam} = 位打包元数据（见 {@link #packDomainMeta}）；</li>
 *       <li>{@code casterId} = 施法者实体 ID（客户端据此 60~240fps 亚帧级平滑追踪，零网络跳变）；</li>
 *       <li>{@code entityIds[i]} = 按应力与距离排序的被俘获目标实体 ID（至多 {@value #MAX_SYNC_TARGETS}）；</li>
 *       <li>{@code targetTicks[i]} = 对应目标的实时应力层数、子进度与坍缩标志（见 {@link #packTargetStrain}）。</li>
 *     </ul>
 *   </li>
 *   <li>{@code FxTypes.STELLARIS_CURVATURE_COLLAPSE (25)}（Step 6.3 预留：6 tick 虫洞捏缩与崩断引力波）。</li>
 * </ul>
 */
public final class CurvaturePattern {
   /** 单领域网络快照最多同步的俘获目标数。 */
   public static final int MAX_SYNC_TARGETS = 32;
   /** 单领域高频 3D 重力井 / 硬件焦散与 3D 漏斗可视上限。 */
   public static final int MAX_VISUAL_WELLS = 8;
   /** 同屏合批渲染的最大并发曲率领域数。 */
   public static final int MAX_CONCURRENT_DOMAINS = 2;
   /** 领域展开波前时长（tick，约 0.60 s）。 */
   public static final int EXPAND_TICKS = 12;
   /** 领域关闭或打断时的平滑退场时长（tick，约 0.70 s）。 */
   public static final int DEFAULT_FADE_TICKS = 14;
   /** Step 6.3 满层虫洞捏缩蓄力前摇时长（tick，0.30 s，与服务端伤害/剥盾/拉拽严格同步）。 */
   public static final int COLLAPSE_PINCH_TICKS = 6;
   /** Step 6.3 实战虫洞坍缩总视觉时长（tick，1.70 s：0~6t 捏缩 + 6~26t 3D 压波与 Verlet 波纹 + 尾韵）。 */
   public static final int COLLAPSE_TOTAL_TICKS = 34;
   /** Step 6.3 调试慢赏虫洞坍缩时长（tick，3.80 s）。 */
   public static final int COLLAPSE_SHOWCASE_TICKS = 76;
   /** 同屏允许并发渲染的最大解析虫洞透镜数量（由远及近排序防互吞）。 */
   public static final int MAX_CONCURRENT_WORMHOLES = 4;

   private CurvaturePattern() {
   }

   /**
    * 打包曲率领域静态/配置元数据至 {@code FxEventPacket.intParam}：
    * <ul>
    *   <li>{@code bits 0..7}  ：满层坍缩阈值 {@code burstMarks}（1..20）；</li>
    *   <li>{@code bits 8..15} ：叠层周期 {@code tickInterval}（4..100）；</li>
    *   <li>{@code bits 16..23}：可视重力井上限 {@code maxWells}（1..16）；</li>
    *   <li>{@code bit 24}     ：是否为调试验收静态展示场。</li>
    * </ul>
    */
   public static int packDomainMeta(int burstMarks, int tickInterval, int maxWells, boolean debugShowcase) {
      int b = Math.max(1, Math.min(255, burstMarks));
      int iv = Math.max(4, Math.min(255, tickInterval));
      int mw = Math.max(1, Math.min(16, maxWells));
      return (b & 0xFF) | ((iv & 0xFF) << 8) | ((mw & 0xFF) << 16) | (debugShowcase ? (1 << 24) : 0);
   }

   public static int unpackBurstMarks(int packed) {
      int v = packed & 0xFF;
      return v <= 0 ? 4 : v;
   }

   public static int unpackTickInterval(int packed) {
      int v = (packed >>> 8) & 0xFF;
      return v < 4 ? 20 : v;
   }

   public static int unpackMaxWells(int packed) {
      int v = (packed >>> 16) & 0xFF;
      return v <= 0 ? MAX_VISUAL_WELLS : Math.min(MAX_VISUAL_WELLS, v);
   }

   public static boolean isDebugShowcase(int packed) {
      return ((packed >>> 24) & 1) != 0;
   }

   /**
    * 打包单个被俘获目标的实时应力信息至 {@code FxEventPacket.targetTicks[i]}：
    * <ul>
    *   <li>{@code bits 0..7}  ：当前曲率应力层数（0..255）；</li>
    *   <li>{@code bits 8..15} ：距下一次叠层的子周期归一化进度（0..255）；</li>
    *   <li>{@code bit 16}     ：是否处于 6t 虫洞坍缩捏缩态（供 Step 6.3 预留）。</li>
    * </ul>
    */
   public static int packTargetStrain(int marks, int subProgress255, boolean collapsingPending) {
      int m = Math.max(0, Math.min(255, marks));
      int p = Math.max(0, Math.min(255, subProgress255));
      return (m & 0xFF) | ((p & 0xFF) << 8) | (collapsingPending ? (1 << 16) : 0);
   }

   public static int unpackStrainMarks(int packed) {
      return packed & 0xFF;
   }

   public static float unpackStrainSubProgress(int packed) {
      return ((packed >>> 8) & 0xFF) / 255.0F;
   }

   public static boolean isCollapsingPending(int packed) {
      return ((packed >>> 16) & 1) != 0;
   }

   /**
    * Step 6.3 坍缩虫洞发包（{@code FxTypes.STELLARIS_CURVATURE_COLLAPSE = 25}）的元数据位打包：
    * <ul>
    *   <li>{@code bits 0..7}  ：捏缩蓄力前摇时长 {@code pinchTicks}（默认 6）；</li>
    *   <li>{@code bits 8..15} ：触发坍缩时的应力层数 {@code strainLevel}；</li>
    *   <li>{@code bit 16}     ：是否为同 tick 齐爆中的主虫洞（仅主虫洞触发冲击帧 / Hold-Frame，防群爆闪屏）；</li>
    *   <li>{@code bit 17}     ：是否为调试验收慢赏模式。</li>
    * </ul>
    */
   public static int packCollapseMeta(int pinchTicks, int strainLevel, boolean primaryFx, boolean debugSlowMo) {
      int p = Math.max(1, Math.min(60, pinchTicks));
      int s = Math.max(1, Math.min(255, strainLevel));
      return (p & 0xFF)
         | ((s & 0xFF) << 8)
         | (primaryFx ? (1 << 16) : 0)
         | (debugSlowMo ? (1 << 17) : 0);
   }

   public static int unpackCollapsePinchTicks(int packed) {
      int v = packed & 0xFF;
      return v <= 0 ? COLLAPSE_PINCH_TICKS : Math.min(60, v);
   }

   public static int unpackCollapseStrain(int packed) {
      int v = (packed >>> 8) & 0xFF;
      return v <= 0 ? 4 : v;
   }

   public static boolean isCollapsePrimaryFx(int packed) {
      return ((packed >>> 16) & 1) != 0;
   }

   public static boolean isCollapseDebugSlowMo(int packed) {
      return ((packed >>> 17) & 1) != 0;
   }

   /** 归一化水平前向单位向量，避免零向量或 NaN 污染阿库别瑞双极主轴。 */
   public static Vec3 safeHorizontalForward(Vec3 raw) {
      if (raw == null) {
         return new Vec3(0.0, 0.0, 1.0);
      }
      double x = raw.x;
      double z = raw.z;
      double lenSq = x * x + z * z;
      if (!Double.isFinite(lenSq) || lenSq < 1.0E-6) {
         return new Vec3(0.0, 0.0, 1.0);
      }
      double inv = 1.0 / Math.sqrt(lenSq);
      return new Vec3(x * inv, 0.0, z * inv);
   }
}
