package QWQ.QingYi.annihilationblade.infinity_stellaris.pattern;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * SE 2「真·物理宇宙弦切（Cosmic String Cut）」双端共享拓扑、相对论扭结与拓扑重连契约（Step 4.3 + 4.4 合并定案 · 零客户端依赖）。
 * <p>
 * 服务端 {@code CosmicStringCutLogic} 与客户端 {@code StringCutFx} 共用同一 {@code seed}、{@code origin}、
 * {@code lookDir}、{@code rollDeg} 与锁定目标群：
 * <ul>
 *   <li>方案 B 纯空间破缺：无魔法镰月与光幕，直接围绕每个目标胸腹构筑 2 条按挥刀 {@code roll} 自然共振的
 *       3D 立体交叉<b>贯穿天地宇宙弦</b>（向上探入云霄 36~56m，向下扎入地表 18~30m）；单挑时在左右远侧补 2 条通天边界弦；</li>
 *   <li>每目标的 2 道真实 3D 斜切面（{@link SlicePlaneData}）直接由贯穿该目标的两条宇宙弦轴向推导，
 *       与 {@code STRING_SLICE} 四瓣刚体滑移 100% 像素级重合；</li>
 *   <li>达朗贝尔尖锐三角扭结（Kink）高速来回反射传播，扭结之间保持绝对绷直硬线段；</li>
 *   <li>到达 {@code bindTicks} 时在目标交叉点执行真实<b>拓扑重连（Intercommutation）</b>：
 *       双弦自交点切断并交叉拼接为左右高速弹开的 {@code <} / {@code >} 分支，同时在交点甩出 1 枚倾斜 3D 闭合宇宙弦环；</li>
 *   <li>沿用既有 {@code FxEventPacket} 32-bit 无损位打包契约，保持 {@code PROTOCOL_VERSION = "17"} 零破坏。</li>
 * </ul>
 */
public final class StringCutPattern {
   /** 首拍束缚启弦事件类型（t = 0，触发贯穿天地宇宙弦与首拍 3D 活体网格预抓拍）。 */
   public static final int KIND_BIND_START = 0;
   /** 次拍崩断确认同步事件类型（t = bindTicks，按 seed 匹配并携带各目标真实命中/击杀/Boss 保留标记）。 */
   public static final int KIND_DETONATE_SYNC = 1;

   /** 默认束缚蓄弦时长（tick，与 ModConfig 默认 20t 对齐）。 */
   public static final int DEFAULT_BIND_TICKS = 20;
   /** 全屏 st_string_cut Pass 单帧最大 3D 世界空间切割平面数（1 主贯天平面 + 最多 5 副连斩平面）。 */
   public static final int MAX_SEVER_PLANES = 6;
   /** 全屏 st_string_cut Pass 单帧硬上限折线段数（供局部 Gott 景深双像与扭结弦丝使用）。 */
   public static final int MAX_SCREEN_SEGMENTS = 24;
   /** 解析 3D 闭合宇宙弦环与四极引力波最大槽位数。 */
   public static final int MAX_LOOPS = 8;
   /** 无破坏 3D 视差星海地裂斩痕最大条数。 */
   public static final int MAX_GROUND_SCARS = 4;

   /** 段类型标记（写入 SegMeta.w 整数部）。 */
   public static final int SEG_KIND_PRIMARY = 0;
   public static final int SEG_KIND_BOUNDARY = 1;
   public static final int SEG_KIND_RECOIL = 2;

   private StringCutPattern() {
   }

   // ─────────────────────────── 1. FxEventPacket 零协议破坏无损位打包（保持 PROTOCOL_VERSION = "17"） ───────────────────────────

   /**
    * 打包 {@code FxEventPacket.intParam}（32 位）：
    * <ul>
    *   <li>{@code bits 0..5}（6 bit）：{@code bindTicks}（2..63）；</li>
    *   <li>{@code bits 6..17}（12 bit）：{@code rollDeg}（[-180°, +180°] 量化至 0..4095，精度约 0.088°）；</li>
    *   <li>{@code bits 18..21}（4 bit）：{@code packetKind}（0=BIND_START, 1=DETONATE_SYNC）；</li>
    *   <li>{@code bit 22}（1 bit）：{@code shiftExtended}（1=Shift 64 格远距模式）。</li>
    * </ul>
    */
   public static int packIntParam(int bindTicks, float rollDeg, int packetKind, boolean shiftExtended) {
      int clampedBind = Mth.clamp(bindTicks, 2, 63);
      float wrappedRoll = Mth.wrapDegrees(rollDeg);
      int rollQuant = Mth.clamp(Math.round(((wrappedRoll + 180.0F) / 360.0F) * 4095.0F), 0, 4095);
      int kindBits = Mth.clamp(packetKind, 0, 15);
      int shiftBit = shiftExtended ? 1 : 0;
      return clampedBind | (rollQuant << 6) | (kindBits << 18) | (shiftBit << 22);
   }

   public static int unpackBindTicks(int intParam) {
      return Mth.clamp(intParam & 0x3F, 2, 63);
   }

   public static float unpackRollDeg(int intParam) {
      int rollQuant = (intParam >>> 6) & 0xFFF;
      return (rollQuant / 4095.0F) * 360.0F - 180.0F;
   }

   public static int unpackPacketKind(int intParam) {
      return (intParam >>> 18) & 0xF;
   }

   public static boolean unpackShiftExtended(int intParam) {
      return ((intParam >>> 22) & 1) != 0;
   }

   /**
    * 打包 {@code BIND_START} 阶段单目标身形兜底信息至 {@code targetTicks[i]}：
    * {@code bits 0..9 = widthCm(35..1023)}，{@code bits 10..19 = heightCm(45..1023)}，{@code bit 20 = preserveDeath}。
    */
   public static int packTargetBindMeta(float width, float height, boolean preserveDeath) {
      int wCm = Mth.clamp(Math.round(width * 100.0F), 35, 1023);
      int hCm = Mth.clamp(Math.round(height * 100.0F), 45, 1023);
      return wCm | (hCm << 10) | (preserveDeath ? (1 << 20) : 0);
   }

   public static float unpackTargetWidth(int meta) {
      int wCm = meta & 0x3FF;
      return wCm < 35 ? 0.85F : wCm / 100.0F;
   }

   public static float unpackTargetHeight(int meta) {
      int hCm = (meta >>> 10) & 0x3FF;
      return hCm < 45 ? 1.85F : hCm / 100.0F;
   }

   public static boolean unpackTargetBindPreserve(int meta) {
      return ((meta >>> 20) & 1) != 0;
   }

   /** 打包 {@code DETONATE_SYNC} 阶段单目标权威结算标志至 {@code targetTicks[i]}。 */
   public static int packTargetDetonateMeta(boolean hitConfirmed, boolean killed, boolean preserveDeath) {
      return (hitConfirmed ? 1 : 0) | (killed ? 2 : 0) | (preserveDeath ? 4 : 0);
   }

   public static boolean unpackDetonateHit(int meta) {
      return (meta & 1) != 0;
   }

   public static boolean unpackDetonateKilled(int meta) {
      return (meta & 2) != 0;
   }

   public static boolean unpackDetonatePreserve(int meta) {
      return (meta & 4) != 0;
   }

   // ─────────────────────────── 2. 挥刀倾角空间参考标架（零发光弧，仅用于与挥砍姿态共振） ───────────────────────────

   /** 挥刀 3D 轴向标架（用于让贯穿天地的宇宙弦群倾角随玩家出刀 {@code roll} 自然响应）。 */
   public record SlashAxisFrame(
      Vec3 origin,
      Vec3 forward,
      Vec3 rightAxis,
      Vec3 upAxis,
      float rollRad,
      float visualScale
   ) {
   }

   public static SlashAxisFrame buildSlashAxisFrame(
      Vec3 origin,
      Vec3 lookDir,
      float rollDeg,
      float visualScale,
      long seed
   ) {
      Vec3 fwd = lookDir != null && lookDir.lengthSqr() > 1.0E-6 ? lookDir.normalize() : new Vec3(0.0, 0.0, 1.0);
      Vec3 worldUp = Math.abs(fwd.y) > 0.94 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
      Vec3 right0 = fwd.cross(worldUp).normalize();
      Vec3 up0 = right0.cross(fwd).normalize();

      float rollRad = (float)Math.toRadians(rollDeg) + (float)((hash01(seed, 11) - 0.5) * 0.14);
      double cr = Math.cos(rollRad);
      double sr = Math.sin(rollRad);
      Vec3 rightAxis = right0.scale(cr).add(up0.scale(sr)).normalize();
      Vec3 upAxis = rightAxis.cross(fwd).normalize();
      return new SlashAxisFrame(origin, fwd, rightAxis, upAxis, rollRad, Mth.clamp(visualScale, 0.55F, 1.65F));
   }

   // ─────────────────────────── 3. 贯穿天地宇宙弦、3D 切面与重连闭合环拓扑 ───────────────────────────

   /** 单目标 2 道真实 3D 斜切面参数（实体脚底局部坐标系，与贯穿双弦 100% 几何同源）。 */
   public record SlicePlaneData(
      float n1x, float n1y, float n1z, float d1,
      float n2x, float n2y, float n2z, float d2
   ) {
   }

   /** 目标几何输入项（不含任何客户端或服务端实体类引用）。 */
   public record TargetAnchorInput(
      int index,
      Vec3 centerPos,
      float width,
      float height
   ) {
   }

   /**
    * 单条贯穿天地宇宙弦描述符。
    * <ul>
    *   <li>{@code targetSlot >= 0}：穿刺目标胸腹的主宇宙弦（每目标成对生成 {@code branchIndex = 0 / 1}，
    *       并在 {@code t = bindTicks} 于交点执行拓扑重连）；</li>
    *   <li>{@code targetSlot < 0}：单挑时于左右远侧自动补充的倾斜贯穿天地边界弦，撑起宏大空间割裂感。</li>
    * </ul>
    */
   public record SkyStringSpec(
      int targetSlot,
      int branchIndex,
      Vec3 fixedAnchor,
      Vec3 axisDir,
      Vec3 kinkPerpA,
      Vec3 kinkPerpB,
      float upExtend,
      float downExtend,
      float deficitPx,
      float ksDirSign,
      float seed01,
      float kinkSpeed,
      float kinkPhaseLo,
      float kinkPhaseHi,
      float kinkAmp
   ) {
      public boolean isBoundary() {
         return this.targetSlot < 0;
      }
   }

   /** 目标胸腹双弦拓扑重连后甩出的 3D 闭合宇宙弦环初始平面与方向描述符。 */
   public record ReconnectLoopSpec(
      int targetSlot,
      Vec3 basisU,
      Vec3 basisV,
      Vec3 leftRecoilDir,
      Vec3 rightRecoilDir,
      float initialRadius,
      float maxGwRadius,
      float seed01
   ) {
   }

   /**
    * 真实 3D 世界空间切割平面描述符（Step 9.5 次元裁界核心）：
    * <ul>
    *   <li>{@code isMaster == true}：贯穿整个天穹与山川的主宇宙弦切面，在第三幕将整片世界劈成错位滑移的时空板块并撕开宽阔星海裂缝；</li>
    *   <li>{@code isMaster == false}：第一幕逐拍凌厉连斩织界（{@code revealNorm ∈ [0.02, 0.54]}）的副切面，
    *       劈出瞬时局部错位与 3D 星海裂幕，并在第三幕共同将战场切为多面体错位时空板块。</li>
    * </ul>
    */
   public record SeverPlaneSpec(
      Vec3 origin,
      Vec3 planeNormal,
      Vec3 slipTangent,
      Vec3 spanAxis,
      float halfLength,
      float revealNorm,
      float slipScale,
      float seed01,
      boolean isMaster
   ) {
   }

   /** 完整宇宙弦空间拓扑结果。 */
   public record StringFieldTopology(
      int[] sortedInputIndices,
      List<SkyStringSpec> strings,
      List<SeverPlaneSpec> severPlanes,
      ReconnectLoopSpec[] loopSpecsByInput,
      SlicePlaneData[] slicePlanesByInput
   ) {
   }

   /**
    * 构建确定性「贯穿天地宇宙弦群 + 真实双斜切面 + 拓扑重连闭合环」完整空间拓扑。
    */
   public static StringFieldTopology buildTopology(
      SlashAxisFrame frame,
      List<TargetAnchorInput> inputs,
      long seed,
      boolean shiftExtended
   ) {
      int n = inputs.size();
      int[] sortedIndices = new int[n];
      List<Integer> order = new ArrayList<>(n);
      for (int i = 0; i < n; i++) {
         order.add(i);
      }
      // 按距施法者由近及远排序，保证屏上最关键目标优先获得最高折线段与闭合环槽位
      order.sort(Comparator.comparingDouble(idx -> inputs.get(idx).centerPos().distanceToSqr(frame.origin())));
      for (int i = 0; i < n; i++) {
         sortedIndices[i] = order.get(i);
      }

      List<SkyStringSpec> strings = new ArrayList<>(n * 2 + 2);
      ReconnectLoopSpec[] loopSpecs = new ReconnectLoopSpec[n];
      SlicePlaneData[] slicePlanes = new SlicePlaneData[n];

      float scale = frame.visualScale();
      // 从挥刀 roll 提取克制的空间倾角偏置（±14°），让横斩/斜斩/竖斩自然影响宇宙弦交错姿态
      double rollBias = Math.sin(frame.rollRad()) * 0.24;

      for (int rank = 0; rank < n; rank++) {
         int inputIdx = sortedIndices[rank];
         TargetAnchorInput in = inputs.get(inputIdx);
         Vec3 center = in.centerPos();
         Vec3 toTarget = center.subtract(frame.origin());
         if (toTarget.lengthSqr() < 1.0E-4) {
            toTarget = frame.forward();
         } else {
            toTarget = toTarget.normalize();
         }

         Vec3 refUp = Math.abs(toTarget.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
         Vec3 viewRight = toTarget.cross(refUp).normalize();
         Vec3 viewUp = viewRight.cross(toTarget).normalize();
         // 75% 锚定世界竖直轴 + 25% 响应视角上轴，保证即使高空俯视挥刀，宇宙弦依然昂首直插云霄、下贯大地而不全歪向一侧
         Vec3 skyAnchorUp = new Vec3(0.0, 0.75, 0.0).add(viewUp.scale(0.25)).normalize();
         Vec3 skyRight = toTarget.cross(skyAnchorUp);
         if (skyRight.lengthSqr() < 1.0E-4) {
            skyRight = viewRight;
         } else {
            skyRight = skyRight.normalize();
         }
         Vec3 skyDepth = skyRight.cross(skyAnchorUp).normalize();

         // 每目标两条三维交叉贯穿天地长弦：绕竖直轴呈 ±22°..±38° 凌厉交叉并叠加多方位深浅纵斜，群战各目标互不平行呆板
         double ang0 = Math.toRadians(22.0 + hash01(seed, 101 + inputIdx * 31) * 16.0) + rollBias * 0.75;
         double ang1 = Math.toRadians(23.0 + hash01(seed, 157 + inputIdx * 37) * 16.0) - rollBias * 0.75;
         double skew0 = (hash01(seed, 211 + inputIdx * 17) - 0.5) * 0.56;
         double skew1 = -(hash01(seed, 251 + inputIdx * 19) - 0.5) * 0.56;

         Vec3 dir0 = skyAnchorUp.scale(Math.cos(ang0))
            .add(skyRight.scale(Math.sin(ang0)))
            .add(skyDepth.scale(skew0))
            .normalize();
         if (dir0.y < 0.0) {
            dir0 = dir0.scale(-1.0);
         }

         Vec3 dir1 = skyAnchorUp.scale(Math.cos(ang1))
            .subtract(skyRight.scale(Math.sin(ang1)))
            .add(skyDepth.scale(skew1))
            .normalize();
         if (dir1.y < 0.0) {
            dir1 = dir1.scale(-1.0);
         }

         float upExt0 = (shiftExtended ? 46.0F : 38.0F) + (float)hash01(seed, 307 + inputIdx * 13) * 14.0F;
         float downExt0 = 20.0F + (float)hash01(seed, 331 + inputIdx * 13) * 10.0F;
         float upExt1 = (shiftExtended ? 44.0F : 36.0F) + (float)hash01(seed, 367 + inputIdx * 13) * 14.0F;
         float downExt1 = 20.0F + (float)hash01(seed, 397 + inputIdx * 13) * 10.0F;

         Vec3[] basis0 = new Vec3[2];
         Vec3[] basis1 = new Vec3[2];
         buildStringOrthoBasis(dir0, basis0);
         buildStringOrthoBasis(dir1, basis1);

         float seed0 = (float)hash01(seed, 421 + inputIdx * 23);
         float seed1 = (float)hash01(seed, 463 + inputIdx * 29);
         float ksSign0 = (seed0 > 0.5F ? 1.0F : -1.0F) * (0.90F + 0.35F * seed1);
         float ksSign1 = -ksSign0 * (0.85F + 0.30F * seed0);

         // 基础锥形亏角无穷远双像分离像素（主穿刺弦 28~40px，视觉极具冲击力且保持 1:1 清晰无畸变）
         float deficit0 = (29.0F + 10.0F * seed0) * Mth.clamp(scale, 0.75F, 1.35F);
         float deficit1 = (27.0F + 10.0F * seed1) * Mth.clamp(scale, 0.75F, 1.35F);

         strings.add(new SkyStringSpec(
            inputIdx, 0, center, dir0, basis0[0], basis0[1],
            upExt0, downExt0, deficit0, ksSign0, seed0,
            1.75F + 0.95F * seed0,
            (float)hash01(seed, 503 + inputIdx * 11),
            (float)hash01(seed, 541 + inputIdx * 11),
            (0.72F + 0.42F * seed1) * Mth.clamp(scale, 0.75F, 1.35F)
         ));
         strings.add(new SkyStringSpec(
            inputIdx, 1, center, dir1, basis1[0], basis1[1],
            upExt1, downExt1, deficit1, ksSign1, seed1,
            1.90F + 1.00F * seed1,
            (float)hash01(seed, 577 + inputIdx * 13),
            (float)hash01(seed, 613 + inputIdx * 13),
            (0.68F + 0.42F * seed0) * Mth.clamp(scale, 0.75F, 1.35F)
         ));

         // ── 拓扑重连（Intercommutation）左右弹开角平分线 + 甩出 3D 闭合宇宙弦环平面 ──
         Vec3 leftRecoil = dir1.subtract(dir0);
         if (leftRecoil.lengthSqr() < 1.0E-4) {
            leftRecoil = viewRight.scale(-1.0);
         } else {
            leftRecoil = leftRecoil.normalize();
         }
         Vec3 rightRecoil = leftRecoil.scale(-1.0);

         // 闭合环平面沿双弦张成平面略微绕视角偏斜，确保从玩家视角看呈优雅立体的倾斜 3D 环而非纯纸面圆圈
         Vec3 loopN = dir0.cross(dir1);
         if (loopN.lengthSqr() < 1.0E-4) {
            loopN = toTarget;
         } else {
            loopN = loopN.normalize();
         }
         // 向视角方向适度混入 35% + 随机斜倾，避免环面恰好与视线平行成一条线
         if (loopN.dot(toTarget) < 0.0) {
            loopN = loopN.scale(-1.0);
         }
         Vec3 tiltAxis = viewUp.scale((hash01(seed, 647 + inputIdx * 17) - 0.5) * 0.70)
            .add(viewRight.scale((hash01(seed, 673 + inputIdx * 19) - 0.5) * 0.70));
         loopN = loopN.scale(0.65).add(toTarget.scale(0.35)).add(tiltAxis).normalize();
         Vec3[] loopBasis = new Vec3[2];
         buildStringOrthoBasis(loopN, loopBasis);

         float bodySize = Math.max(in.width(), in.height() * 0.65F);
         // 扩大重连闭合宇宙弦环初始半径（1.65~3.40m），保证即使与 SE1 热寂冰泡同演时环体与尖点爆发依然跃然画面之外
         float initLoopR = Mth.clamp(bodySize * 1.15F + 1.05F, 1.65F, 3.45F) * Mth.clamp(scale, 0.78F, 1.35F);
         float maxGwR = Mth.clamp(8.5F + bodySize * 1.65F, 9.0F, 15.5F) * Mth.clamp(scale, 0.78F, 1.35F);
         loopSpecs[inputIdx] = new ReconnectLoopSpec(
            inputIdx, loopBasis[0], loopBasis[1], leftRecoil, rightRecoil,
            initLoopR, maxGwR, seed0
         );

         // ── 2 道真实 3D 切割平面：直接由贯穿目标的 dir0 / dir1 与视线张成，100% 严丝合缝！ ──
         Vec3 n1 = dir0.cross(toTarget);
         if (n1.lengthSqr() < 1.0E-4) {
            n1 = new Vec3(0.45, 0.85, 0.25);
         }
         n1 = n1.normalize();
         if (n1.y < 0.0) {
            n1 = n1.scale(-1.0);
         }

         Vec3 n2 = toTarget.cross(dir1);
         if (n2.lengthSqr() < 1.0E-4) {
            n2 = new Vec3(-0.45, 0.85, -0.25);
         }
         n2 = n2.normalize();
         if (n2.y < 0.0) {
            n2 = n2.scale(-1.0);
         }

         float h = Math.max(0.55F, in.height());
         float cutY1 = h * (0.56F + (float)((hash01(seed, 727 + inputIdx * 13) - 0.5) * 0.06));
         float cutY2 = h * (0.44F + (float)((hash01(seed, 761 + inputIdx * 17) - 0.5) * 0.06));
         slicePlanes[inputIdx] = new SlicePlaneData(
            (float)n1.x, (float)n1.y, (float)n1.z, cutY1 * (float)n1.y,
            (float)n2.x, (float)n2.y, (float)n2.z, cutY2 * (float)n2.y
         );
      }

      // 单挑（仅 1 目标）补足：在目标左右远侧自动增加 2 条带扭结的倾斜贯穿天地边界弦，撑起撕裂整片天空的宏大构图
      if (n == 1) {
         Vec3 tCenter = inputs.get(0).centerPos();
         Vec3 toTarget = tCenter.subtract(frame.origin());
         double tDist = Math.max(4.0, toTarget.length());
         Vec3 dirFwd = toTarget.lengthSqr() > 1.0E-4 ? toTarget.normalize() : frame.forward();
         Vec3 refUp = Math.abs(dirFwd.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
         Vec3 sideRight = dirFwd.cross(refUp).normalize();
         Vec3 sideUp = sideRight.cross(dirFwd).normalize();
         double lateral = Mth.clamp(tDist * 0.42, 3.8, 9.5);

         for (int b = 0; b < 2; b++) {
            double sign = (b == 0) ? -1.0 : 1.0;
            double fwdShift = (b == 0 ? 2.4 : 3.2) + hash01(seed, 809 + b * 23) * 2.5;
            Vec3 bAnchor = tCenter.add(sideRight.scale(sign * lateral)).add(dirFwd.scale(fwdShift));
            double bAng = Math.toRadians(14.0 + hash01(seed, 853 + b * 29) * 14.0) * sign;
            Vec3 bDir = sideUp.scale(Math.cos(bAng))
               .add(sideRight.scale(Math.sin(bAng)))
               .add(dirFwd.scale((b == 0 ? -0.14 : 0.16)))
               .normalize();
            if (bDir.y < 0.0) {
               bDir = bDir.scale(-1.0);
            }
            Vec3[] bBasis = new Vec3[2];
            buildStringOrthoBasis(bDir, bBasis);
            float bSeed = (float)hash01(seed, 907 + b * 31);
            strings.add(new SkyStringSpec(
               -1, b, bAnchor, bDir, bBasis[0], bBasis[1],
               46.0F, 24.0F, 24.0F * Mth.clamp(scale, 0.75F, 1.35F),
               (float)(-sign * 0.95), bSeed,
               1.65F + 0.85F * bSeed,
               (float)hash01(seed, 947 + b * 17),
               (float)hash01(seed, 983 + b * 19),
               0.82F * Mth.clamp(scale, 0.75F, 1.35F)
            ));
         }
      }

      // 构建 Step 9.5 真实 3D 世界空间切割平面组（Plane 0 = 贯天主切面；Plane 1..5 = 第一幕逐拍连斩副切面）
      List<SeverPlaneSpec> severPlanes = buildSeverPlanes(frame, inputs, sortedIndices, seed, shiftExtended);

      return new StringFieldTopology(sortedIndices, strings, severPlanes, loopSpecs, slicePlanes);
   }

   private static List<SeverPlaneSpec> buildSeverPlanes(
      SlashAxisFrame frame,
      List<TargetAnchorInput> inputs,
      int[] sortedIndices,
      long seed,
      boolean shiftExtended
   ) {
      List<SeverPlaneSpec> planes = new ArrayList<>(MAX_SEVER_PLANES);
      if (inputs.isEmpty()) {
         return planes;
      }

      // 主切面锚定在最关键目标群重心（加权偏向最近主目标），保证玩家视线中心直击主裂口
      Vec3 primaryPos = inputs.get(sortedIndices[0]).centerPos();
      Vec3 avgPos = Vec3.ZERO;
      for (int i = 0; i < inputs.size(); i++) {
         avgPos = avgPos.add(inputs.get(i).centerPos());
      }
      avgPos = avgPos.scale(1.0 / inputs.size());
      Vec3 masterOrigin = primaryPos.scale(0.62).add(avgPos.scale(0.38));

      Vec3 toMaster = masterOrigin.subtract(frame.origin());
      Vec3 viewFwd = toMaster.lengthSqr() > 1.0E-4 ? toMaster.normalize() : frame.forward();
      Vec3 refUp = Math.abs(viewFwd.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
      Vec3 viewRight = viewFwd.cross(refUp).normalize();
      Vec3 viewUp = viewRight.cross(viewFwd).normalize();

      // 主切面严格遵循挥刀 roll 倾角（偏斜 14°~34° 凌厉居合斩角，既壮阔横贯天地又极富动势）
      double baseRoll = Math.sin(frame.rollRad()) * 0.42 + (hash01(seed, 1103) > 0.5 ? 0.24 : -0.24);
      double masterAng = Mth.clamp(baseRoll, -0.62, 0.62);
      Vec3 masterSlip = viewRight.scale(Math.cos(masterAng)).add(viewUp.scale(Math.sin(masterAng))).normalize();
      // 让主切面法线微向前倾，确保穿过大地与远处山脉时形成宏大蜿蜒的 3D 地貌切线
      Vec3 masterNormal = masterSlip.cross(viewFwd).normalize();
      masterNormal = masterNormal.scale(0.95).add(viewFwd.scale((hash01(seed, 1129) - 0.5) * 0.28)).normalize();
      // 重新正交化滑移切向，严格与法线垂直
      masterSlip = masterSlip.subtract(masterNormal.scale(masterSlip.dot(masterNormal))).normalize();
      Vec3 masterSpan = masterNormal.cross(masterSlip).normalize();

      float masterHalfLen = (shiftExtended ? 78.0F : 58.0F) * Mth.clamp(frame.visualScale(), 0.78F, 1.45F);
      planes.add(new SeverPlaneSpec(
         masterOrigin, masterNormal, masterSlip, masterSpan,
         masterHalfLen, 0.58F, 1.0F, (float)hash01(seed, 1151), true
      ));

      // 5 道第一幕逐拍连斩副切面（角度错落如精密水晶多面体，依次切过各个锁定目标）
      double[] slashAnglesDeg = { 54.0, -62.0, 112.0, -28.0, 78.0 };
      int subCount = Math.min(MAX_SEVER_PLANES - 1, Math.max(4, Math.min(5, inputs.size() + 2)));
      for (int k = 0; k < subCount; k++) {
         int targetIdx = sortedIndices[k % sortedIndices.length];
         TargetAnchorInput ti = inputs.get(targetIdx);
         Vec3 tCenter = ti.centerPos();
         Vec3 jitter = viewRight.scale((hash01(seed, 1201 + k * 29) - 0.5) * 0.85)
            .add(viewUp.scale((hash01(seed, 1237 + k * 31) - 0.5) * 0.65));
         Vec3 pOrigin = (k < inputs.size()) ? tCenter : tCenter.add(jitter);

         double angRad = masterAng + Math.toRadians(slashAnglesDeg[k]) + (hash01(seed, 1277 + k * 37) - 0.5) * 0.24;
         Vec3 pSlip = viewRight.scale(Math.cos(angRad)).add(viewUp.scale(Math.sin(angRad))).normalize();
         Vec3 pNorm = pSlip.cross(viewFwd);
         if (pNorm.lengthSqr() < 1.0E-4) {
            pNorm = viewUp;
         } else {
            pNorm = pNorm.normalize();
         }
         double depthTilt = (hash01(seed, 1307 + k * 41) - 0.5) * 0.42;
         pNorm = pNorm.scale(0.92).add(viewFwd.scale(depthTilt)).normalize();
         pSlip = pSlip.subtract(pNorm.scale(pSlip.dot(pNorm))).normalize();
         Vec3 pSpan = pNorm.cross(pSlip).normalize();

         // 逐拍在 0.02 .. 0.46 之间高速劈出，形成爽快的“刷刷刷刷刷 → 主弦贯穹”节奏
         float revealNorm = 0.02F + k * 0.095F;
         float halfLen = (24.0F + 16.0F * (float)hash01(seed, 1361 + k * 19)) * Mth.clamp(frame.visualScale(), 0.78F, 1.40F);
         float slipScale = (0.52F + 0.24F * (float)hash01(seed, 1399 + k * 23)) * ((k & 1) == 0 ? 1.0F : -1.0F);
         planes.add(new SeverPlaneSpec(
            pOrigin, pNorm, pSlip, pSpan,
            halfLen, revealNorm, slipScale, (float)hash01(seed, 1433 + k * 17), false
         ));
      }

      return planes;
   }

   // ─────────────────────────── 4. 达朗贝尔尖锐扭结（Kink）折线求值 & 拓扑重连弹开求值 ───────────────────────────

   /**
    * 为单条贯穿天地宇宙弦构建<b>局部锐利 Z/V 形相对论行波扭结（Kink）</b>折线顶点（折点间严格绷直如钢丝，零软正弦波）。
    * <p>
    * 与缓慢浅折不同，真实高张力宇宙弦的扭结是沿绷直弦高速飞驰的<b>紧致局部锐角折痕</b>（沿弦跨度仅 2.2~3.4m、横向急折 0.7~1.3m，
    * 视觉夹角达 22°~36°），令高空直弦一眼即现相对论张力震荡感：
    * <ul>
    *   <li>{@code highDetail == true}（5 顶点 / 4 段）：{@code endLo → 胸腹钉死穿刺点 → 紧致 Z 扭结左峰 → 紧致 Z 扭结反峰 → endHi}；</li>
    *   <li>{@code highDetail == false}（4 顶点 / 3 段）：{@code endLo → 胸腹钉死穿刺点 → 锐利单 V 扭结峰 → endHi}。</li>
    * </ul>
    *
    * @return 实际写入 {@code outPts} 的顶点数（4 或 5）
    */
   public static int buildKinkPolyline(
      SkyStringSpec spec,
      Vec3 liveAnchor,
      float tau01,
      float ageSec,
      boolean highDetail,
      Vec3[] outPts
   ) {
      float tau = Mth.clamp(tau01, 0.0F, 1.0F);
      // 相对论行波相位：蓄弦越紧，扭结沿弦往返反射越迅猛
      float travelPhase = ageSec * spec.kinkSpeed() * (1.0F + 1.45F * tau * tau);
      float tensionAmp = spec.kinkAmp() * (0.78F + 0.56F * tau);

      Vec3 endLo = liveAnchor.subtract(spec.axisDir().scale(spec.downExtend()));
      Vec3 endHi = liveAnchor.add(spec.axisDir().scale(spec.upExtend()));

      // 目标胸腹钉死穿刺点仅保极微弱高频震颤（< 0.035m），确保 X 交点死死咬住躯干中心
      float microAmp = 0.032F * (0.35F + 0.65F * tau);
      Vec3 ptCenter = liveAnchor.add(spec.kinkPerpA().scale(microAmp * Math.sin(travelPhase * 18.0 + spec.seed01() * 19.0)));

      // 在玩家视野最清晰的高空区段 [+2.2m .. +14.5m] 内高速往返飞驰的紧致锐角扭结脉冲
      float wavePos = spec.kinkPhaseHi() + travelPhase * 0.92F;
      float triHi = triangleWave(wavePos);
      float sKink = Mth.lerp(triHi, 2.20F, Math.min(spec.upExtend() * 0.36F, 14.5F));
      float flipSign = (((int)Math.floor(wavePos) & 1) == 0) ? 1.0F : -1.0F;
      float env = 0.58F + 0.42F * (float)Math.sin(Math.PI * triHi);
      float spinAng = travelPhase * 2.4F + spec.seed01() * Mth.TWO_PI;
      Vec3 kinkDir = spec.kinkPerpA().scale(Math.cos(spinAng) * flipSign)
         .add(spec.kinkPerpB().scale(Math.sin(spinAng) * 0.72F * flipSign));

      if (!highDetail) {
         Vec3 ptPeak = liveAnchor.add(spec.axisDir().scale(sKink)).add(kinkDir.scale(tensionAmp * env));
         outPts[0] = endLo;
         outPts[1] = ptCenter;
         outPts[2] = ptPeak;
         outPts[3] = endHi;
         return 4;
      }

      // 紧致 Z 形双峰相对论扭结：仅相距 2.6m 却做正反急折（单边 +0.95A、反边 -0.72A），形成凌厉肉眼可见的 25°~36° 折角脉冲！
      float zSpan = 2.45F + 0.75F * spec.seed01();
      Vec3 ptKinkA = liveAnchor.add(spec.axisDir().scale(sKink)).add(kinkDir.scale(tensionAmp * 0.95F * env));
      Vec3 ptKinkB = liveAnchor.add(spec.axisDir().scale(sKink + zSpan)).add(kinkDir.scale(-tensionAmp * 0.72F * env));

      outPts[0] = endLo;
      outPts[1] = ptCenter;
      outPts[2] = ptKinkA;
      outPts[3] = ptKinkB;
      outPts[4] = endHi;
      return 5;
   }

   /**
    * 拓扑重连（Intercommutation）后两根交错宇宙弦 {@code (spec0, spec1)} 的 {@code <  O  >} 交叉拼接弹开求值：
    * <ul>
    *   <li>左分支 {@code outLeft[0..2]}：{@code spec0.endLo → 左弹尖折点 → spec1.endHi}；</li>
    *   <li>右分支 {@code outRight[0..2]}：{@code spec1.endLo → 右弹尖折点 → spec0.endHi}。</li>
    * </ul>
    * 随着 {@code postSnapSec} 推进，左右尖折点以相对论张力高速向外拉开，为中央甩出的闭合宇宙弦环让出舞台。
    */
   public static void buildIntercommutationBranches(
      SkyStringSpec spec0,
      SkyStringSpec spec1,
      ReconnectLoopSpec loopSpec,
      Vec3 center,
      float postSnapSec,
      Vec3[] outLeft,
      Vec3[] outRight
   ) {
      float t = Math.max(0.0F, postSnapSec);
      // 0 ~ 0.35s 极速向外弹射拉开（初速度极快，呈现强张力绷断质感）
      float recoilDist = 0.55F + (float)(1.0 - Math.exp(-t * 9.5)) * 4.85F + t * 5.2F;
      float whip = (float)(Math.sin(t * 52.0 + loopSpec.seed01() * 6.283) * Math.exp(-t * 5.5)) * 0.32F;

      Vec3 apexL = center.add(loopSpec.leftRecoilDir().scale(recoilDist))
         .add(spec0.kinkPerpB().scale(whip));
      Vec3 apexR = center.add(loopSpec.rightRecoilDir().scale(recoilDist))
         .add(spec1.kinkPerpB().scale(-whip));

      outLeft[0] = center.subtract(spec0.axisDir().scale(spec0.downExtend()));
      outLeft[1] = apexL;
      outLeft[2] = center.add(spec1.axisDir().scale(spec1.upExtend()));

      outRight[0] = center.subtract(spec1.axisDir().scale(spec1.downExtend()));
      outRight[1] = apexR;
      outRight[2] = center.add(spec0.axisDir().scale(spec0.upExtend()));
   }

   /** 三角往返波 [0, 1]，用于尖锐达朗贝尔扭结折点在弦上等速来回反射。 */
   public static float triangleWave(float x) {
      float f = x - (float)Math.floor(x);
      return f < 0.5F ? (f * 2.0F) : (2.0F - f * 2.0F);
   }

   /** 为给定线段方向构造确定性正交双偏振基向量（输出至 2 元素数组）。 */
   public static void buildStringOrthoBasis(Vec3 dirNorm, Vec3[] outBasis) {
      Vec3 refUp = Math.abs(dirNorm.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
      Vec3 perpA = dirNorm.cross(refUp).normalize();
      Vec3 perpB = dirNorm.cross(perpA).normalize();
      outBasis[0] = perpA;
      outBasis[1] = perpB;
   }

   /** 无状态 SplitMix64 哈希，返回 [0, 1) 均匀分布。 */
   public static double hash01(long seed, int salt) {
      long z = seed + 0x9E3779B97F4A7C15L * (salt + 1L);
      z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
      z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
      z = z ^ (z >>> 31);
      return ((z >>> 11) & 0x1FFFFFFFFFFFFFL) / (double)(1L << 53);
   }
}
