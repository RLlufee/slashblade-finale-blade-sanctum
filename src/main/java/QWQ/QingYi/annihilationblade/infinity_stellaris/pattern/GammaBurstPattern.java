package QWQ.QingYi.annihilationblade.infinity_stellaris.pattern;

import QWQ.QingYi.annihilationblade.render.FxTypes;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.render_engine.EngineEventPacket;
import net.minecraft.world.phys.Vec3;

/**
 * SE 3「伽马霆爆（Gamma Thunderburst）」双端共享确定性拓扑与网络打包工具（零客户端依赖）。
 * <p>
 * 负责在服务端与客户端之间复用 {@link FxEventPacket}（保持 {@code ModNetwork.PROTOCOL_VERSION = "17"}）
 * 精确传递地面打击锚点、实测净空高度、露天/低矮洞穴标志、三阶段时长（预警 / 贯地 / 余韵）与确定性随机种子，
 * 并统一推导高空 3 层轨道聚焦阵列、天顶星海裂口、先导凝结激波环与裂口伴生细星丝的三维空间布局。
 */
public final class GammaBurstPattern {
   public static final int DEFAULT_WARNING_TICKS = 12;
   public static final int DEFAULT_BEAM_TICKS = 18;
   public static final int DEFAULT_AFTERMATH_TICKS = 36;

   public static final int FLAG_SKY_OPEN = 1 << 24;
   public static final int FLAG_LOW_CEILING = 1 << 25;
   public static final int FLAG_SHOWCASE_SLOW = 1 << 26;

   /** 解包后的单次天基轨道炮全量参数。 */
   public record CastSpec(
      Vec3 groundPos,
      float clearanceHeight,
      float targetElevation,
      float radius,
      float visualScale,
      int warningTicks,
      int beamTicks,
      int aftermathTicks,
      boolean skyOpen,
      boolean lowCeiling,
      boolean showcaseSlow,
      long seed,
      int casterId
   ) {
      public int totalTicks() {
         return this.warningTicks + this.beamTicks + this.aftermathTicks;
      }
   }

   /** 双端一致的三维空间布局（自动适配露天苍穹、高挑洞穴与低矮矿洞/下界）。 */
   public record Layout(
      int arrayLayerCount,
      float[] arrayRelY,
      float[] arrayRadius,
      float[] arrayTubeScale,
      float skyRiftRelY,
      float skyRiftRadius,
      float beamTopRelY,
      float[] condensationRelY,
      float[] condensationRadius,
      float ceilingScale
   ) {
   }

   /** 天顶星海裂口垂向轨道阵列的克制伴生细星丝描述符。 */
   public record SatelliteFilament(
      Vec3 topWorld,
      Vec3 bottomWorld,
      float phase01,
      float delay01,
      float colorMix
   ) {
   }

   /** Step 5.3 绕柱 3D 体积分形闪电确定性锚点（顶锚锁定 3D 浮雕环缘，底锚由客户端贴合真实地表）。 */
   public record LightningAnchor(
      Vec3 topWorld,
      Vec3 bottomNominalWorld,
      float radiusScale,
      float swayScale,
      int branchCount,
      float cycleTicks,
      float phaseOffset01,
      float seedBase
   ) {
   }

   private GammaBurstPattern() {
   }

   /** 打包 32 位 {@code intParam}：低 24 位存三段 tick，高 8 位存露天/低矮净空/沙盒标志。 */
   public static int packIntParam(
      int warningTicks,
      int beamTicks,
      int aftermathTicks,
      boolean skyOpen,
      boolean lowCeiling,
      boolean showcaseSlow
   ) {
      int w = clampByte(warningTicks, 4, 180);
      int b = clampByte(beamTicks, 6, 180);
      int a = clampByte(aftermathTicks, 8, 180);
      int flags = 0;
      if (skyOpen) {
         flags |= FLAG_SKY_OPEN;
      }
      if (lowCeiling) {
         flags |= FLAG_LOW_CEILING;
      }
      if (showcaseSlow) {
         flags |= FLAG_SHOWCASE_SLOW;
      }
      return w | (b << 8) | (a << 16) | flags;
   }

   /** 构造服务端广播用的 {@link FxEventPacket}（类型 {@link FxTypes#STELLARIS_GAMMA_BURST}）。 */
   public static FxEventPacket buildPacket(
      Vec3 groundPos,
      double clearanceHeight,
      double targetElevation,
      double radius,
      double visualScale,
      int warningTicks,
      int beamTicks,
      int aftermathTicks,
      boolean skyOpen,
      boolean lowCeiling,
      boolean showcaseSlow,
      long seed,
      int casterId
   ) {
      double safeClearance = Math.max(2.6, Math.min(128.0, clearanceHeight));
      double safeElev = Math.max(-4.0, Math.min(32.0, targetElevation));
      float safeRad = (float)Math.max(2.0, Math.min(20.0, radius));
      float safeScale = (float)Math.max(0.25, Math.min(2.5, visualScale));
      int packed = packIntParam(warningTicks, beamTicks, aftermathTicks, skyOpen, lowCeiling, showcaseSlow);
      return new FxEventPacket(
         FxTypes.STELLARIS_GAMMA_BURST,
         groundPos,
         new Vec3(0.0, safeClearance, safeElev),
         safeRad,
         safeScale,
         packed,
         seed,
         casterId,
         new int[0],
         new int[0]
      );
   }

   /** 从 {@link FxEventPacket} 无损解包 {@link CastSpec}。 */
   public static CastSpec unpack(EngineEventPacket packet) {
      int p = packet.intParam();
      int w = Math.max(4, p & 0xFF);
      int b = Math.max(6, (p >>> 8) & 0xFF);
      int a = Math.max(8, (p >>> 16) & 0xFF);
      boolean skyOpen = (p & FLAG_SKY_OPEN) != 0;
      boolean lowCeiling = (p & FLAG_LOW_CEILING) != 0;
      boolean slow = (p & FLAG_SHOWCASE_SLOW) != 0;
      float clearance = (float)Math.max(2.6, Math.min(128.0, packet.direction().y));
      float elev = (float)Math.max(-4.0, Math.min(32.0, packet.direction().z));
      float radius = Math.max(2.0F, Math.min(20.0F, packet.radius()));
      float scale = Math.max(0.25F, Math.min(2.5F, packet.scale()));
      return new CastSpec(
         packet.origin(),
         clearance,
         elev,
         radius,
         scale,
         w,
         b,
         a,
         skyOpen,
         lowCeiling,
         slow,
         packet.seed(),
         packet.casterId()
      );
   }

   /** 根据净空高度与露天标志计算 3 层 3D 圆管浮雕阵列、天顶星海裂口与先导凝结环空间布局。 */
   public static Layout computeLayout(CastSpec spec) {
      float r = spec.radius() * Math.max(0.55F, Math.min(1.65F, spec.visualScale()));
      float clearance = Math.max(2.6F, spec.clearanceHeight());
      float ceilingScale = Math.max(0.42F, Math.min(1.0F, clearance / 16.0F));

      int layerCount;
      float[] relY = new float[3];
      float[] rad = new float[3];
      float[] tube = new float[3];

      if (spec.skyOpen() && clearance >= 28.0F) {
         // 露天苍穹：高空三层错落宏伟轨道聚焦阵，居中悬于裂口正下方
         layerCount = 3;
         float topAnchor = Math.min(clearance - 8.0F, Math.max(30.0F, 34.0F * Math.min(1.25F, spec.visualScale())));
         relY[0] = topAnchor;
         relY[1] = topAnchor * 0.74F;
         relY[2] = topAnchor * 0.50F;
         rad[0] = r * 2.05F;
         rad[1] = r * 1.44F;
         rad[2] = r * 0.90F;
         tube[0] = 1.25F;
         tube[1] = 1.05F;
         tube[2] = 0.92F;
      } else if (clearance >= 13.5F) {
         // 高挑洞穴 / 下界开阔岩浆穹顶：紧贴实测屋顶下方安全分布 3 层，绝不穿入方块
         layerCount = 3;
         float maxSafe = clearance - 0.85F;
         relY[0] = maxSafe;
         relY[1] = maxSafe * 0.74F;
         relY[2] = maxSafe * 0.50F;
         float indoorScale = Math.max(0.58F, Math.min(0.95F, clearance / 26.0F));
         rad[0] = r * 1.75F * indoorScale;
         rad[1] = r * 1.25F * indoorScale;
         rad[2] = r * 0.80F * indoorScale;
         tube[0] = 1.05F * indoorScale;
         tube[1] = 0.92F * indoorScale;
         tube[2] = 0.80F * indoorScale;
      } else if (clearance >= 7.2F) {
         // 中等室内/矿洞：压缩为 2 层紧凑圆管紧贴屋顶下方
         layerCount = 2;
         float maxSafe = clearance - 0.65F;
         relY[0] = maxSafe;
         relY[1] = maxSafe * 0.66F;
         relY[2] = maxSafe * 0.66F;
         rad[0] = r * 1.35F * ceilingScale;
         rad[1] = r * 0.86F * ceilingScale;
         rad[2] = rad[1];
         tube[0] = 0.85F;
         tube[1] = 0.72F;
         tube[2] = 0.72F;
      } else {
         // 极低矮矿洞：单层极紧凑聚焦透镜环贴顶悬浮，确保 100% 不穿块
         layerCount = 1;
         float maxSafe = Math.max(2.1F, clearance - 0.45F);
         relY[0] = maxSafe;
         relY[1] = maxSafe;
         relY[2] = maxSafe;
         rad[0] = Math.max(1.8F, r * 1.05F * ceilingScale);
         rad[1] = rad[0];
         rad[2] = rad[0];
         tube[0] = 0.68F;
         tube[1] = 0.68F;
         tube[2] = 0.68F;
      }

      float skyRiftY = spec.skyOpen() ? Math.max(48.0F, clearance + 4.0F) : (clearance + 12.0F);
      float skyRiftRadius = Math.max(24.0F, Math.min(48.0F, r * 5.8F));
      float beamTopY = spec.skyOpen() ? (skyRiftY + 18.0F) : Math.max(2.2F, clearance - 0.15F);

      float lowestArrayY = relY[layerCount - 1];
      float[] condY = new float[]{
         Math.max(1.2F, lowestArrayY * 0.74F),
         Math.max(0.85F, lowestArrayY * 0.46F),
         Math.max(0.45F, lowestArrayY * 0.21F)
      };
      float[] condRad = new float[]{
         r * 0.86F * ceilingScale,
         r * 1.12F * ceilingScale,
         r * 1.36F * ceilingScale
      };

      return new Layout(layerCount, relY, rad, tube, skyRiftY, skyRiftRadius, beamTopY, condY, condRad, ceilingScale);
   }

   /** 生成从露天星海裂口内缘垂落至轨道聚焦阵列的确定性伴生细星丝（克制数量、纤细通透、绝不抢主镜头）。 */
   public static SatelliteFilament[] buildSatelliteFilaments(CastSpec spec, Layout layout, int count) {
      if (!spec.skyOpen() || count <= 0) {
         return new SatelliteFilament[0];
      }
      int safeCount = Math.max(4, Math.min(16, count));
      SatelliteFilament[] result = new SatelliteFilament[safeCount];
      Vec3 g = spec.groundPos();
      float topY = layout.skyRiftRelY();
      float botY = layout.arrayRelY()[0];
      float topRingBase = layout.skyRiftRadius() * 0.56F;
      float botRingBase = layout.arrayRadius()[0] * 0.88F;

      for (int i = 0; i < safeCount; i++) {
         float h0 = hash01(spec.seed(), i * 17 + 1);
         float h1 = hash01(spec.seed(), i * 17 + 5);
         float h2 = hash01(spec.seed(), i * 17 + 11);
         float h3 = hash01(spec.seed(), i * 17 + 13);

         double ang = ((i + (h0 - 0.5) * 0.55) / safeCount) * (Math.PI * 2.0) + hash01(spec.seed(), 991) * Math.PI * 2.0;
         double angBot = ang + (h1 - 0.5) * 0.42;
         double topR = topRingBase * (0.52 + 0.58 * h1);
         double botR = botRingBase * (0.45 + 0.62 * h2);
         double topElev = topY + (h2 - 0.35) * 8.0;
         double botElev = botY - (h3 * (layout.arrayLayerCount() > 1 ? (botY - layout.arrayRelY()[layout.arrayLayerCount() - 1]) * 0.55 : 1.5));

         Vec3 topPos = new Vec3(g.x + Math.cos(ang) * topR, g.y + topElev, g.z + Math.sin(ang) * topR);
         Vec3 botPos = new Vec3(g.x + Math.cos(angBot) * botR, g.y + botElev, g.z + Math.sin(angBot) * botR);
         result[i] = new SatelliteFilament(topPos, botPos, h0, h3 * 0.45F, h2);
      }
      return result;
   }

   /** 生成绕柱 4~6 道（低矮矿洞自动缩为 3~4 道）3D 体积分形闪电确定性锚点，顶部扣死 3D 浮雕聚焦环、底部均匀分布于环形打击区。 */
   public static LightningAnchor[] buildLightningAnchors(CastSpec spec, Layout layout) {
      int count = layout.arrayLayerCount() >= 3 ? 6 : (layout.arrayLayerCount() == 2 ? 4 : 3);
      LightningAnchor[] anchors = new LightningAnchor[count];
      Vec3 g = spec.groundPos();
      float strikeR = spec.radius() * Math.max(0.55F, Math.min(1.65F, spec.visualScale()));
      float baseAngle = hash01(spec.seed(), 1301) * (float)(Math.PI * 2.0);
      int layers = Math.max(1, layout.arrayLayerCount());

      for (int i = 0; i < count; i++) {
         float h0 = hash01(spec.seed(), 1400 + i * 29 + 1);
         float h1 = hash01(spec.seed(), 1400 + i * 29 + 7);
         float h2 = hash01(spec.seed(), 1400 + i * 29 + 13);
         float h3 = hash01(spec.seed(), 1400 + i * 29 + 19);

         // 顶锚错落锁定各层 3D 圆管浮雕环（外环或中环缘，使闪电从高空金属浮雕环放电劈向大地）
         int layerIdx = (layers >= 3) ? (i % 3) : (i % layers);
         float topY = layout.arrayRelY()[layerIdx];
         float topRingR = layout.arrayRadius()[layerIdx] * (0.68F + 0.24F * h0);

         double angTop = baseAngle + (i / (double)count) * (Math.PI * 2.0) + (h1 - 0.5) * 0.32;
         // 底部稍微向顺/逆时针旋扭 16°~28°，强化绕柱立体螺旋放电张力
         double angBot = angTop + ((i % 2 == 0) ? 1.0 : -1.0) * (0.26 + 0.22 * h2);
         float botDist = strikeR * (0.82F + 0.68F * h3) * layout.ceilingScale();

         Vec3 topPos = new Vec3(g.x + Math.cos(angTop) * topRingR, g.y + topY, g.z + Math.sin(angTop) * topRingR);
         Vec3 botPos = new Vec3(g.x + Math.cos(angBot) * botDist, g.y, g.z + Math.sin(angBot) * botDist);

         float radScale = (0.88F + 0.34F * h0) * Math.max(0.62F, layout.ceilingScale());
         float swayScale = (0.85F + 0.35F * h2) * Math.max(0.55F, layout.ceilingScale());
         int branches = layout.ceilingScale() >= 0.72F ? (3 + (i % 2)) : 2;
         float cycle = 3.2F + h1 * 2.4F; // 每 3.2~5.6 tick 错峰闪击重劈
         float phaseOff = i / (float)count + h3 * 0.15F;

         anchors[i] = new LightningAnchor(topPos, botPos, radScale, swayScale, branches, cycle, phaseOff, h0 * 0.85F + 0.07F);
      }
      return anchors;
   }

   /** 基于双端确定性 64 位 SplitMix 混洗生成 {@code [0, 1)} 浮点随机数。 */
   public static float hash01(long seed, int salt) {
      long z = seed + (long)salt * 0x9E3779B97F4A7C15L;
      z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
      z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
      z ^= (z >>> 31);
      return ((int)(z >>> 40) & 0x00FFFFFF) / 16777215.0F;
   }

   private static int clampByte(int value, int min, int max) {
      return Math.max(min, Math.min(max, value)) & 0xFF;
   }
}
