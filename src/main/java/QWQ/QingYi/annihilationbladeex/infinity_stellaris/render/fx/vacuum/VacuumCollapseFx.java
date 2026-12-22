package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.vacuum;

import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.FxGeometry;
import QWQ.QingYi.annihilationbladeex.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEventPacket;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEffect;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineManager;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePass;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.RippleRequest;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.SkyRequest;
import QWQ.QingYi.annihilationbladeex.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.AudioSilencer;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.AudioEngine;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.RibbonParticles;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.pattern.SevenStarPattern;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.StellarisEntityShatterRenderer;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.StellarisLightningRenderer;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.StellarisCurvatureShockwaveRenderer;
/**
 * SA「真空衰变·坍缩（Vacuum Decay Collapse）」星穹引擎客户端主演艺编排器（全面重构 · 引擎 v4.5）。
 * <p>
 * 完整协同星穹引擎 v4.5 全部渲染与音频管线，实现无粉紫漂染、320m+ 远景震慑、光速/音速双拍终幕与 30s/75s 悠长余韵交接：
 * <ul>
 *   <li><b>全域标准深空蓝青金白色板</b>：极夜蓝黑 / 皇家深蓝 / 切伦科夫冰青 / 炽星白 / 极光深靛（R&lt;=0.34）/ &lt;5% 克制天文星金，彻底剔除洋红粉紫；</li>
 *   <li><b>夺夜星图与清透真空泡</b>：释放 64m+ 真实尺度，触发极简天文幕标并铺开清爽深空星图大地，清透冰白薄膜真空泡收紧于 12~36t 零遮挡；</li>
 *   <li><b>巨型黑洞、星矢齐射与七星连线</b>：10~14m 级天顶史瓦西黑洞外环极细中空天文刻度环（不含发白主法阵盘与雾幕）
 *       14 波 1m 级巨型 3D 星矢 + 64m 满域斐波那契天雷流星雨 + 90~100t 七星星座激光收敛引爆坠落；</li>
 *   <li><b>坠地→过载→真空倒吸→5t 绝对死寂凝滞</b>：蓝青再入激波锥与轨道拖尾 → 1.72 × 过载 + 42 枚 3D 黑曜冰晶碎刃倒灌 +
 *       124~129t 内存 PCM 真空倒吸并于 129.0t 精准硬切 → 129~134t 分通道静音 + 粒子时间流速 0.05× 空中凝滞 + 针尖奇点；</li>
 *   <li><b>光速/音速双拍终幕（地震弹节拍）</b>：134t 光速拍瞬发韦布 8 芒星核、100m 对数旋涡星系盘、140m 双极伽马喷流、85m 三轴正交超细浑天环
 *       54 枚弹射黑曜冰晶、24 活体 3D Voronoi 晶化、&lt;=8m 低贴地冰雾压波与深蓝 3D 视差陨坑；
 *       随后按物理距离延迟（施法者 5t，旁观者 160m/s 最多 45t）触发音速拍次低频重力轰鸣 + 3.0s 耳鸣回升 + 5 波源 Verlet 引力波 + trauma² 主震；</li>
 *   <li><b>168t 无缝双周期交接</b>：经历 134t 终幕且未中途打断时，于 168t 将天穹/云洞/焦痕/陨坑零跳变交接至独立 {@link VacuumAftermathFx} 演播 30s 主余韵与 75s 漂移云洞伤疤。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class VacuumCollapseFx extends EngineEffect {
   public enum ShowcaseMode {
      LIVE(SevenStarPattern.DEFAULT_DURATION),
      SLOW_FULL(580),
      FAST_A1A2(180),
      FAST_A3A4(240),
      FAST_A5A7(260),
      FAST_AFTERMATH(86);

      final int durationTicks;

      ShowcaseMode(int durationTicks) {
         this.durationTicks = durationTicks;
      }
   }

   /** 5 点十字探测与维度识别出的 SA 战场环境分类。 */
   public enum EnvironmentKind {
      OVERWORLD_OPEN("OPEN"),
      CAVE_ENCLOSED("CAVE"),
      NETHER_CAVERN("NETHER"),
      END_VOID("END");

      public final String tag;

      EnvironmentKind(String tag) {
         this.tag = tag;
      }
   }

   /** 23.0s 跨宇宙五幕双栖史诗导演过场实时锚点、施法者定位与回场契约快照。 */
   public record CinematicAnchor(
      Vec3 groundCenter,
      Vec3 zenithSingularity,
      Vec3 blackHoleCenter,
      float blackHoleRadius,
      Vector3f blackHoleAxis,
      float zoneRadius,
      float storyTick,
      long seed,
      float bladePhase,
      EnvironmentKind environmentKind,
      float ceilingClearance,
      float handoffBlend,
      int casterId,
      Vec3 casterOrigin,
      Vec3 casterBackDir,
      float cloudBaseRelY
   ) {
   }


   static final int STAR_COUNT = SevenStarPattern.STAR_COUNT;
   static final int VOLLEY_WAVES = SevenStarPattern.VOLLEY_WAVES;
   static final int MAX_DOMAIN_PASSES_PER_FRAME = 2;
   static final int MAX_ACTIVE_LIGHTNING = 6;
   static final int MAX_AMBIENT_STRIKES = 84;
   static final int INWARD_SHARD_COUNT = 42;
   static final int EJECT_SHARD_COUNT = 54;

   // 标准深空星穹统一色板（彻底剔除 COL_MAGENTA / COL_CRIMSON）
   static final int COL_SAPPHIRE = 0x1E6BFF;
   static final int COL_CYAN = 0x1DF5FF;
   static final int COL_INDIGO = 0x263EBA;
   static final int COL_GOLD = 0xF4C86A;
   static final int COL_WHITE = 0xF2FAFF;

   static int activeInstances;
   static String lastActLabel = "IDLE";
   static int lastDomainFrameSeq = -1;
   static int domainSubmittedThisFrame;
   static int telemetryFrameSeq = -1;
   static double telemetryBestDistSq = Double.MAX_VALUE;
   static boolean lastBlackHoleActive;
   static boolean lastAuroraActive;
   static int lastActiveSpears;
   static int lastActiveLightning;
   static float lastDarkVeil;
   static boolean lastSilenced;
   static int lastShatterCount;
   static boolean lastCraterActive;
   static String lastEnvTag = "OPEN";
   static float lastClearanceMeters = 132.0F;
   static String lastObserverRole = "--";
   static boolean lastCinematicSuppressed;
   static int lastBoomDelayTicks;

   final Vec3 groundCenter;
   final Vec3 zenithSingularity;
   final Vec3[] starGroundPos = new Vec3[STAR_COUNT];
   final Vec3[] starSkyDirs = new Vec3[STAR_COUNT];
   final float[] starIgniteScratch = new float[STAR_COUNT];
   final float[] anchorPosScratch = new float[STAR_COUNT * 4];
   final float[] anchorDataScratch = new float[STAR_COUNT * 4];

   // 14 波共享种子确定性星矢轨道 + 满域蓝噪天雷/流星雨池
   final Vec3[] waveImpactGround = new Vec3[VOLLEY_WAVES];
   final Vec3[] waveLaunchSky = new Vec3[VOLLEY_WAVES];
   final float[] waveSeeds = new float[VOLLEY_WAVES];
   final boolean[] waveImpacted = new boolean[VOLLEY_WAVES];
   final List<StarSpearMeshBuilder.SpearSnapshot> spearSnapshots = new ArrayList<>(VOLLEY_WAVES);
   final StarSpearMeshBuilder spearBuilder = new StarSpearMeshBuilder();
   int spearsBuiltFrameSeq = -1;
   final List<StellarisLightningRenderer.BoltDesc> boltScratch = new ArrayList<>(MAX_ACTIVE_LIGHTNING + 2);
   final VacuumCollapseEnvironment.AmbientStrike[] ambientStrikes;

   // 黑洞 BobOffset 与平滑相机速度
   final Vector3f bobScratch = new Vector3f();
   final Vector3f smoothCamVel = new Vector3f();
   @Nullable Vec3 prevCamPos;
   long prevVelFrameNs;

   // 零 GC 复用几何向量工作区
   final Vector3f tmpA = new Vector3f();
   final Vector3f tmpB = new Vector3f();
   final Vector3f tmpC = new Vector3f();
   final Vector3f tmpD = new Vector3f();
   final Vector3f tmpE = new Vector3f();
   final Vector3f tmpF = new Vector3f();

   final float zoneRadius;
   final float visualScale;
   final long seed;
   final float seed01;
   final int casterId;
   final int reckoningTick;
   final ShowcaseMode showcaseMode;
   final boolean debugShowcase;
   final boolean forceSpectator;
   final EnvironmentKind environmentKind;
   final boolean enclosedSpace;
   final float ceilingClearance;
   final float safeZenithHeight;

   // 连续速度积分时钟
   float orbitalSpinRad;
   float etchClock;
   float lastRenderAge = -1.0F;
   Vec3 cachedCasterOrigin;
   Vec3 cachedCasterBackDir = new Vec3(0.0, 0.0, 1.0);

   // 音效与幕标单次触发标记
   boolean openingBannerTriggered;
   boolean playedA1Cue;
   boolean playedA2NucleationCue;
   boolean playedA2BurstCue;
   boolean playedA3BlackHoleCue;
   boolean playedA5PlungeCue;
   boolean playedA5ImpactCue;
   boolean playedA6LightCrackCue;
   boolean playedA7RedrawCue;

   // 真空倒吸内存 PCM 句柄（129.0t 精确硬切制造绝对死寂）
   @Nullable AudioEngine.Handle inhaleAudioHandle;
   boolean inhaleAudioStarted;

   // 终幕 状态与地震弹光声双拍延迟状态
   int[] precapturedVictimIds = new int[0];
   int[] precapturedVictimMeta = new int[0];
   final List<VacuumCollapseEnvironment.CapturedVictim> capturedVictims = new ArrayList<>(SevenStarPattern.MAX_SHATTER_VICTIMS);
   final StellarisEntityShatterRenderer shatterRenderer = new StellarisEntityShatterRenderer();
   int shatterBuiltFrameSeq = -1;
   boolean shatterActiveThisFrame;
   final List<StellarisCurvatureShockwaveRenderer.ShockwaveDesc> shockwaveScratch = new ArrayList<>(16);

   // 终幕毁灭级冲天巨柱切向热浪空气畸变动态 VBO（按帧复用，onRemoved 严格释放）
   @Nullable VertexBuffer climaxWarpVbo;
   int climaxWarpBuiltSeq = -1;
   int climaxWarpVertexCount;
   float climaxWarpOuterRadius;

   float climaxRealAgeStart = -1.0F;
   int soundBoomDelayTicks = -1;
   boolean soundBoomFired;
   float soundBoomRealAge = -1.0F;
   boolean silenceTriggered;
   boolean silenceRestored;
   boolean silenceOwnedByThis;
   boolean victimsCaptured;
   boolean plungeRippleInjected;
   boolean plungeSparksBurst;
   boolean climaxRippleInjected;
   boolean climaxSparksBurst;

   // 168t 双生命周期交接标记（一旦交接成功，天穹/云洞/焦痕/陨坑全权交由 VacuumAftermathFx 接管零重绘零跳变）
   boolean aftermathHandedOff;

   // captureCancel 冻结剧本拍点 + 2.4s 过场接管抑制系数
   float cancelFrozenStoryTick = -1.0F;
   boolean cinematicHandoffActive;
   float cinematicSuppression;

   VacuumCollapseFx(
      @Nullable ClientLevel level,
      Vec3 origin,
      float zoneRadius,
      float visualScale,
      long seed,
      int casterId,
      int durationTicks,
      int reckoningTick,
      ShowcaseMode showcaseMode,
      boolean debugShowcase,
      boolean forceSpectator
   ) {
      super(Math.max(40, durationTicks));
      AudioEngine.ensurePrebakedAsync();

      this.zoneRadius = Mth.clamp(zoneRadius, 16.0F, 96.0F);
      this.visualScale = Mth.clamp(visualScale, 0.65F, 2.2F);
      this.seed = seed;
      this.seed01 = VacuumCollapseEnvironment.hash01(seed, 19);
      this.casterId = casterId;
      this.reckoningTick = Mth.clamp(reckoningTick, 80, Math.max(80, durationTicks));
      this.showcaseMode = showcaseMode;
      this.debugShowcase = debugShowcase;
      this.forceSpectator = forceSpectator;

      ClientLevel probeLevel = level != null ? level : Minecraft.getInstance().level;
      this.groundCenter = VacuumCollapseEnvironment.probeGroundY(probeLevel, origin, 8.0, 16.0);
      VacuumAftermathFx.softenOverlapping(this.groundCenter, Math.max(36.0, this.zoneRadius * 1.05));

      // 5 点十字中位数净空探测 + 维度识别
      double robustClearance = VacuumCollapseEnvironment.probeCeilingClearanceRobust(probeLevel, this.groundCenter, this.zoneRadius);
      boolean isEndDim = probeLevel != null && probeLevel.dimension() == Level.END;
      boolean isNetherRoof = probeLevel != null && probeLevel.dimensionType().hasCeiling() && this.groundCenter.y < 124.0;
      if (isNetherRoof) {
         double roofCap = Math.max(5.5, 126.0 - this.groundCenter.y);
         robustClearance = Math.min(robustClearance, roofCap);
         this.environmentKind = EnvironmentKind.NETHER_CAVERN;
         this.enclosedSpace = true;
      } else if (isEndDim) {
         this.environmentKind = EnvironmentKind.END_VOID;
         this.enclosedSpace = robustClearance < 48.0;
      } else if (robustClearance < 52.0) {
         this.environmentKind = EnvironmentKind.CAVE_ENCLOSED;
         this.enclosedSpace = true;
      } else {
         this.environmentKind = EnvironmentKind.OVERWORLD_OPEN;
         this.enclosedSpace = false;
      }
      this.ceilingClearance = (float)Math.max(5.5, robustClearance);

      // 精调：按真实结界半径抬升天顶高度至高空（64m → ~75.5m，上限 92m），确保黑洞/吸积盘/透镜球彻底脱离树梢，洞穴自动压低严防穿顶
      double openZenith = Mth.clamp(this.zoneRadius * 1.18, 56.0, 92.0);
      double safeTop = this.enclosedSpace
         ? Mth.clamp(this.ceilingClearance - Math.max(2.2, this.ceilingClearance * 0.22), 4.0, 42.0)
         : Math.min(openZenith, Math.max(14.0, this.ceilingClearance - 8.0));
      this.safeZenithHeight = (float)safeTop;
      this.zenithSingularity = new Vec3(this.groundCenter.x, this.groundCenter.y + safeTop, this.groundCenter.z);
      this.cachedCasterOrigin = this.groundCenter.add(0.0, 1.55, 0.0);

      double skyDirHeight = Math.max(36.0, this.zenithSingularity.y - this.groundCenter.y);
      for (int i = 0; i < STAR_COUNT; i++) {
         Vec3 offset = SevenStarPattern.starAnchorOffset(seed, i, this.zoneRadius);
         Vec3 approx = new Vec3(this.groundCenter.x + offset.x, this.groundCenter.y, this.groundCenter.z + offset.z);
         this.starGroundPos[i] = VacuumCollapseEnvironment.probeGroundY(probeLevel, approx, 10.0, 14.0);
         this.starSkyDirs[i] = SevenStarPattern.starSkyDirection(seed, i, this.zoneRadius, skyDirHeight);
      }

      // 预计算 14 波共享种子巨型星矢落点与发射点（横跨整片 64m 战场）
      double launchMinY = this.enclosedSpace
         ? (this.groundCenter.y + Math.max(3.5, safeTop * 0.74))
         : (this.groundCenter.y + 12.0);
      double launchMaxY = this.enclosedSpace
         ? (this.groundCenter.y + Math.max(4.0, this.ceilingClearance - 1.1))
         : Math.min(probeLevel != null ? (probeLevel.getMaxBuildHeight() - 3.0) : (this.zenithSingularity.y + 22.0), this.zenithSingularity.y + 18.0);
      double caveHorizShrink = this.enclosedSpace
         ? Mth.clamp(this.ceilingClearance / Math.max(18.0, this.zoneRadius * 0.85), 0.35, 1.0)
         : 1.0;

      for (int w = 0; w < VOLLEY_WAVES; w++) {
         int starIdx = w % STAR_COUNT;
         int round = w / STAR_COUNT;
         Vec3 rawImpact = SevenStarPattern.waveImpactPos(seed, w, this.groundCenter, this.zoneRadius);
         this.waveImpactGround[w] = VacuumCollapseEnvironment.probeGroundY(probeLevel, rawImpact, 10.0, 14.0);

         Vec3 starOff = SevenStarPattern.starAnchorOffset(seed, starIdx, this.zoneRadius);
         double skyScale = ((round == 0) ? 1.08 : 0.78) * caveHorizShrink;
         double rawLaunchY = this.zenithSingularity.y + (this.enclosedSpace
            ? ((round == 0 ? 0.6 : -0.4) + (starIdx % 2) * 0.5)
            : ((round == 0 ? 10.0 : 4.5) + (starIdx % 2) * 4.8));
         double launchY = Mth.clamp(rawLaunchY, Math.min(launchMinY, launchMaxY), Math.max(launchMinY, launchMaxY));
         this.waveLaunchSky[w] = new Vec3(
            this.groundCenter.x + starOff.x * skyScale,
            launchY,
            this.groundCenter.z + starOff.z * skyScale
         );
         this.waveSeeds[w] = VacuumCollapseEnvironment.hash01(seed, 1200 + w * 23);

         StarSpearMeshBuilder.SpearSnapshot snap = new StarSpearMeshBuilder.SpearSnapshot();
         snap.launchWorld = this.waveLaunchSky[w];
         snap.impactWorld = this.waveImpactGround[w];
         snap.seed01 = this.waveSeeds[w];
         snap.visualScale = this.enclosedSpace ? Math.min(this.visualScale, Math.max(0.68F, this.ceilingClearance * 0.052F)) : this.visualScale;
         this.spearSnapshots.add(snap);
      }

      // 预烘焙 满域斐波那契蓝噪天雷与流星补充阵列（44~92t 均匀铺满整片 64m 结界）
      this.ambientStrikes = new VacuumCollapseEnvironment.AmbientStrike[MAX_AMBIENT_STRIKES];
      final double goldenAngle = 2.399963229728653;
      double ambSkyY = this.enclosedSpace
         ? (this.groundCenter.y + Math.max(4.5, this.ceilingClearance - 1.2))
         : (this.zenithSingularity.y + 14.0);
      for (int i = 0; i < MAX_AMBIENT_STRIKES; i++) {
         float frac = (i + 0.5F) / (float)MAX_AMBIENT_STRIKES;
         double rad = this.zoneRadius * Mth.lerp((float)Math.sqrt(frac), 0.16F, 0.94F) * caveHorizShrink;
         double ang = i * goldenAngle + this.seed01 * Math.PI * 2.0;
         Vec3 approxG = new Vec3(this.groundCenter.x + Math.cos(ang) * rad, this.groundCenter.y, this.groundCenter.z + Math.sin(ang) * rad);
         Vec3 gPos = VacuumCollapseEnvironment.probeGroundY(probeLevel, approxG, 8.0, 12.0);
         double slantX = (VacuumCollapseEnvironment.hash01(seed + 4100L, i * 7) - 0.5) * 14.0 * caveHorizShrink;
         double slantZ = (VacuumCollapseEnvironment.hash01(seed + 4300L, i * 11) - 0.5) * 14.0 * caveHorizShrink;
         Vec3 sPos = new Vec3(gPos.x + slantX, ambSkyY + (i % 5) * 2.4, gPos.z + slantZ);
         float fireTick = SevenStarPattern.TICK_VOLLEY_START + VacuumCollapseEnvironment.hash01(seed + 4700L, i * 13) * 48.0F;
         this.ambientStrikes[i] = new VacuumCollapseEnvironment.AmbientStrike(sPos, gPos, fireTick, VacuumCollapseEnvironment.hash01(seed + 4900L, i * 17));
      }

      this.refreshCasterAnchor(probeLevel, 0.0F);
      activeInstances++;
      lastEnvTag = this.environmentKind.tag;
      lastClearanceMeters = this.ceilingClearance;
   }

   /** 服务端 {@code FxTypes.STELLARIS_VACUUM_COLLAPSE (27)} 持续事件包工厂。 */
   public static VacuumCollapseFx fromPacket(ClientLevel level, EngineEventPacket packet) {
      float rad = packet.radius() > 1.0F ? packet.radius() : 64.0F;
      float vScale = SevenStarPattern.unpackVisualScale(packet.intParam());
      int reckon = SevenStarPattern.unpackReckoningTick(packet.intParam(), SevenStarPattern.DEFAULT_DURATION);
      return new VacuumCollapseFx(
         level,
         packet.origin(),
         rad,
         vScale,
         packet.seed(),
         packet.casterId(),
         SevenStarPattern.DEFAULT_DURATION,
         reckon,
         ShowcaseMode.LIVE,
         false,
         false
      );
   }

   /** 纯客户端调试与慢放演示场景工厂（支持全模式，解除旧 48m 半径封顶）。 */
   public static VacuumCollapseFx createShowcase(
      @Nullable ClientLevel level,
      Vec3 center,
      float zoneRadius,
      int casterId,
      ShowcaseMode mode
   ) {
      return createShowcase(level, center, zoneRadius, casterId, mode, 0, false);
   }

   public static VacuumCollapseFx createShowcase(
      @Nullable ClientLevel level,
      Vec3 center,
      float zoneRadius,
      int casterId,
      ShowcaseMode mode,
      int initialAgeTicks
   ) {
      return createShowcase(level, center, zoneRadius, casterId, mode, initialAgeTicks, false);
   }

   /** 完整调试/并发/远景旁观压测工厂（{@code forceSpectator = true} 强制以旁观视角演播真实 160m/s 光声双拍延迟）。 */
   public static VacuumCollapseFx createShowcase(
      @Nullable ClientLevel level,
      Vec3 center,
      float zoneRadius,
      int casterId,
      ShowcaseMode mode,
      int initialAgeTicks,
      boolean forceSpectator
   ) {
      ShowcaseMode useMode = mode != null ? mode : ShowcaseMode.SLOW_FULL;
      long seed = System.nanoTime() ^ 0x57E11A215A72L ^ ((long)initialAgeTicks * 0x9E3779B97F4A7C15L);
      VacuumCollapseFx fx = new VacuumCollapseFx(
         level,
         center,
         Mth.clamp(zoneRadius, 16.0F, 96.0F),
         1.05F,
         seed,
         forceSpectator ? -1 : casterId,
         useMode.durationTicks,
         SevenStarPattern.TICK_FINAL_RECKONING,
         useMode,
         true,
         forceSpectator
      );
      if (initialAgeTicks > 0) {
         fx.age = Math.min(useMode.durationTicks - 20, initialAgeTicks);
      }
      return fx;
   }

   public static VacuumCollapseFx createShowcase(
      @Nullable ClientLevel level,
      Vec3 center,
      float zoneRadius,
      int casterId,
      boolean slowMotion
   ) {
      return createShowcase(level, center, zoneRadius, casterId, slowMotion ? ShowcaseMode.SLOW_FULL : ShowcaseMode.LIVE, 0, false);
   }

   /** 触发当前全部活跃 SA 进入 16t 冻结平滑打断淡出（供调试 {@code vacuum_collapse cancel} 压测）。 */
   public static int cancelAllActive() {
      List<VacuumCollapseFx> active = new ArrayList<>();
      EngineManager.collectActive(VacuumCollapseFx.class, active);
      int count = 0;
      for (int i = 0; i < active.size(); i++) {
         VacuumCollapseFx fx = active.get(i);
         if (!fx.isCancelling()) {
            fx.triggerSmoothCancel(16);
            count++;
         }
      }
      return count;
   }

   /** 过场调用：查找属于本地施法者且未取消的最优先活跃 SA 实例。 */
   @Nullable
   public static VacuumCollapseFx findLocalCasterActive() {
      List<VacuumCollapseFx> active = new ArrayList<>();
      EngineManager.collectActive(VacuumCollapseFx.class, active);
      for (int i = 0; i < active.size(); i++) {
         VacuumCollapseFx fx = active.get(i);
         if (!fx.isCancelling() && !fx.finished() && fx.isLocalCaster()) {
            return fx;
         }
      }
      return null;
   }

   static void beginTelemetryFrameIfNeeded() {
      int seq = EngineManager.renderFrameSeq();
      if (seq == telemetryFrameSeq) {
         return;
      }
      telemetryFrameSeq = seq;
      telemetryBestDistSq = Double.MAX_VALUE;
      lastBlackHoleActive = false;
      lastAuroraActive = false;
      lastActiveSpears = 0;
      lastActiveLightning = 0;
      lastDarkVeil = 0.0F;
      lastShatterCount = 0;
      lastCraterActive = false;
      lastCinematicSuppressed = false;
   }

   void recordPrimaryFocusTelemetry(Vec3 cameraPos, float st) {
      double distSq = this.groundCenter.distanceToSqr(cameraPos) * (this.isCancelling() ? 9.0 : 1.0);
      if (this.isLocalCaster()) {
         distSq *= 0.25;
      }
      if (distSq < telemetryBestDistSq) {
         telemetryBestDistSq = distSq;
         lastActLabel = this.isCancelling() ? ("CANCEL:" + VacuumCollapseEnvironment.actLabelFor(st)) : VacuumCollapseEnvironment.actLabelFor(st);
         lastEnvTag = this.environmentKind.tag;
         lastClearanceMeters = this.ceilingClearance;
         lastObserverRole = this.isLocalCaster() ? "CASTER" : "SPEC";
         if (this.soundBoomDelayTicks >= 0) {
            lastBoomDelayTicks = this.soundBoomDelayTicks;
         }
      }
      if (this.cinematicSuppression > 0.01F) {
         lastCinematicSuppressed = true;
      }
   }

   public static int activeCount() { return Math.max(0, activeInstances); }
   public static String lastActiveActLabel() { return activeInstances > 0 ? lastActLabel : "IDLE"; }
   public static boolean lastBlackHoleActive() { return activeInstances > 0 && lastBlackHoleActive; }
   public static boolean lastAuroraActive() { return activeInstances > 0 && lastAuroraActive; }
   public static int lastActiveSpearCount() { return activeInstances > 0 ? lastActiveSpears : 0; }
   public static int lastActiveLightningCount() { return activeInstances > 0 ? lastActiveLightning : 0; }
   public static int lastStarlinkEdgeCount() { return 0; }
   public static float lastDarkVeil() { return activeInstances > 0 ? lastDarkVeil : 0.0F; }
   public static boolean lastSilenced() { return activeInstances > 0 && lastSilenced; }
   public static int lastShatterCount() { return activeInstances > 0 ? lastShatterCount : 0; }
   public static boolean lastCraterActive() { return activeInstances > 0 && lastCraterActive; }
   public static boolean lastDustActive() { return false; }
   public static String lastEnvTag() { return activeInstances > 0 ? lastEnvTag : "--"; }
   public static float lastClearanceMeters() { return activeInstances > 0 ? lastClearanceMeters : 0.0F; }
   public static String lastObserverRole() { return activeInstances > 0 ? lastObserverRole : "--"; }
   public static boolean lastCinematicSuppressed() { return activeInstances > 0 && lastCinematicSuppressed; }
   public static int lastBoomDelayTicks() { return lastBoomDelayTicks; }

   public static void resetDiagnostics() {
      activeInstances = 0;
      lastActLabel = "IDLE";
      lastDomainFrameSeq = -1;
      domainSubmittedThisFrame = 0;
      telemetryFrameSeq = -1;
      telemetryBestDistSq = Double.MAX_VALUE;
      lastBlackHoleActive = false;
      lastAuroraActive = false;
      lastActiveSpears = 0;
      lastActiveLightning = 0;
      lastDarkVeil = 0.0F;
      lastSilenced = false;
      lastShatterCount = 0;
      lastCraterActive = false;
      lastEnvTag = "--";
      lastClearanceMeters = 0.0F;
      lastObserverRole = "--";
      lastCinematicSuppressed = false;
      lastBoomDelayTicks = 0;
   }

   public void setCinematicHandoffActive(boolean active) {
      this.setCinematicSuppression(active ? 1.0F : 0.0F);
   }

   public boolean isCinematicHandoffActive() {
      return this.cinematicHandoffActive;
   }

   public void setCinematicSuppression(float suppress01) {
      this.cinematicSuppression = Mth.clamp(suppress01, 0.0F, 1.0F);
      this.cinematicHandoffActive = this.cinematicSuppression > 0.01F;
   }

   public float cinematicSuppression() {
      return this.cinematicSuppression;
   }

   boolean isCinematicFullySuppressed() {
      return this.cinematicSuppression >= 0.99F;
   }

   public boolean shouldAutoOfferCutscene() {
      return this.isLocalCaster()
         && !this.isCancelling()
         && this.showcaseMode == ShowcaseMode.LIVE
         && EngineConfigSnapshot.current().saCinematicMode() != ModConfig.SaCinematicMode.OFF;
   }

   public CinematicAnchor snapshotCinematicAnchor(float partialTick) {
      float st = this.storyTick(partialTick);
      float bhR = Math.max(3.2F, this.currentBlackHoleRadius(Math.max(st, 36.0F)));
      return new CinematicAnchor(
         this.groundCenter,
         this.zenithSingularity,
         this.currentBlackHoleCenter(Math.max(st, 28.0F)),
         bhR,
         this.computeBlackHoleAxis(st),
         this.zoneRadius,
         st,
         this.seed,
         StellarisPhaseState.bladePhase(),
         this.environmentKind,
         this.ceilingClearance,
         1.0F - this.cinematicSuppression,
         this.casterId,
         this.cachedCasterOrigin,
         this.cachedCasterBackDir,
         this.cloudBaseRelY()
      );
   }

   public EnvironmentKind environmentKind() {
      return this.environmentKind;
   }

   public float ceilingClearance() {
      return this.ceilingClearance;
   }

   public int[] precapturedVictimIds() {
      return this.precapturedVictimIds;
   }

   public int[] precapturedVictimMeta() {
      return this.precapturedVictimMeta;
   }

   @Override
   public void onRemoved() {
      this.stopInhaleAudio();
      this.restoreSilenceIfOwned();
      this.spearBuilder.destroy();
      this.shatterRenderer.close();
      if (this.climaxWarpVbo != null && RenderSystem.isOnRenderThread()) {
         this.climaxWarpVbo.close();
         this.climaxWarpVbo = null;
      }
      this.climaxWarpVertexCount = 0;
      this.capturedVictims.clear();
      activeInstances = Math.max(0, activeInstances - 1);
      if (activeInstances == 0) {
         resetDiagnostics();
      }
   }

   @Override
   public void onSustainedStart(int duration) {
      if (duration > 0 && this.showcaseMode == ShowcaseMode.LIVE) {
         this.lifetime = Math.max(40, duration);
      }
   }

   /** 进入取消淡出瞬间锁死当前 storyTick，立即硬停倒吸并还原静音，且绝不生成独立余韵。 */
   public void triggerSmoothCancel(int fadeTicks) {
      if (this.cancelFrozenStoryTick < 0.0F) {
         this.cancelFrozenStoryTick = this.storyTick(0.0F);
      }
      this.cinematicSuppression = 0.0F;
      this.cinematicHandoffActive = false;
      this.stopInhaleAudio();
      this.restoreSilenceIfOwned();
      this.beginCancelFade(fadeTicks);
   }

   @Override
   public void onSustainedStop() {
      this.triggerSmoothCancel(16);
   }

   @Override
   public void onSustainedResync(int elapsed, int duration) {
      if (elapsed >= SevenStarPattern.TICK_A1_END) {
         this.openingBannerTriggered = true;
         this.playedA1Cue = true;
         this.playedA2NucleationCue = true;
         this.playedA2BurstCue = true;
      }
      if (elapsed >= SevenStarPattern.TICK_GRAVITY_LIFT) {
         this.playedA3BlackHoleCue = true;
      }
      if (elapsed >= SevenStarPattern.TICK_VOLLEY_START) {
         Arrays.fill(this.waveImpacted, true);
         if (this.ambientStrikes != null) {
            for (VacuumCollapseEnvironment.AmbientStrike strike : this.ambientStrikes) {
               if (strike != null && strike.fireStoryTick <= elapsed) {
                  strike.sparked = true;
               }
            }
         }
      }
      if (elapsed >= SevenStarPattern.TICK_PLUNGE_IMPACT) {
         this.plungeSparksBurst = true;
         this.playedA5PlungeCue = true;
         this.playedA5ImpactCue = true;
      }
      if (elapsed >= SevenStarPattern.TICK_SILENCE_START) {
         // 跳过过场后不补放倒吸音频且不二次静音，让 ESC 恢复的操控/声场平稳过渡 5 tick 后直接迎来终幕爆裂
         this.inhaleAudioStarted = true;
         this.stopInhaleAudio();
         this.silenceTriggered = true;
         this.silenceOwnedByThis = false;
         this.silenceRestored = true;
         this.cinematicSuppression = 0.0F;
         this.cinematicHandoffActive = false;
      }
   }

   @Override
   public void onSustainedUpdate(ClientLevel level, EngineEventPacket packet) {
      if (packet == null) {
         return;
      }
      int[] ids = packet.entityIds();
      int[] meta = packet.targetTicks();
      if (ids != null && ids.length > 0) {
         int count = Math.min(SevenStarPattern.MAX_SHATTER_VICTIMS, ids.length);
         this.precapturedVictimIds = Arrays.copyOf(ids, count);
         this.precapturedVictimMeta = (meta != null && meta.length >= count) ? Arrays.copyOf(meta, count) : new int[count];
         VacuumCollapseEnvironment.captureVictimsFromServerSnapshot(this, level);
      }
   }

   void stopInhaleAudio() {
      if (this.inhaleAudioHandle != null) {
         this.inhaleAudioHandle.stopNow();
         this.inhaleAudioHandle = null;
      }
   }

   void restoreSilenceIfOwned() {
      if (this.silenceOwnedByThis && !this.silenceRestored) {
         this.silenceRestored = true;
         this.silenceOwnedByThis = false;
         AudioSilencer.restoreNow();
         lastSilenced = false;
      }
   }

   boolean aftermathConfigured() {
      EngineConfigSnapshot snap = EngineConfigSnapshot.current();
      boolean hasAft = snap.saAftermathSeconds() > 0.1F;
      boolean hasScar = this.environmentKind == EnvironmentKind.OVERWORLD_OPEN && snap.saCloudScarSeconds() > 0.1F;
      return hasAft || hasScar;
   }

   /** 168t 仅当经历 134t 终幕且未被提前打断时，无缝将天穹/云洞/焦痕/3D 视差陨坑交接给独立 {@link VacuumAftermathFx}。 */
   void handoffToAftermathIfEligible() {
      if (this.aftermathHandedOff || this.isCancelling() || !this.climaxSparksBurst) {
         return;
      }
      if (this.showcaseMode == ShowcaseMode.FAST_A1A2 || this.showcaseMode == ShowcaseMode.FAST_A3A4) {
         return;
      }
      if (!this.aftermathConfigured()) {
         return;
      }
      this.aftermathHandedOff = true;
      VacuumAftermathFx.spawnFromCollapse(
         this.groundCenter,
         this.zoneRadius,
         this.visualScale,
         this.craterMouthRadius(),
         this.seed,
         this.environmentKind,
         this.ceilingClearance,
         this.cloudBaseRelY(),
         this.starSkyDirs,
         0.30F,
         0.68F
      );
   }


   @Override
   public Vec3 focus() {
      return this.groundCenter;
   }

   @Override
   public double cullDistance() {
      return Math.max(340.0, this.zoneRadius * 5.2);
   }

   @Override
   public float skyBudgetWeight() {
      return 1.0F;
   }

   @Override
   protected float currentVisibilityAlpha(float partialTick) {
      float rawAge = this.age(partialTick);
      float inEnv = VacuumCollapseEnvironment.smoothstep(0.0F, 3.2F, rawAge);
      float outEnv = 1.0F - VacuumCollapseEnvironment.smoothstep(this.lifetime - 14.0F, (float)this.lifetime, rawAge);
      return Mth.clamp(inEnv * outEnv, 0.0F, 1.0F);
   }

   float globalAlpha(float partialTick) {
      return this.currentVisibilityAlpha(partialTick) * this.cancelAlpha(partialTick);
   }

   float storyTick(float partialTick) { return VacuumCollapseTimeline.storyTick(this, partialTick); }
   Vec3 currentBlackHoleCenter(float st) { return VacuumCollapseTimeline.currentBlackHoleCenter(this, st); }
   float currentBlackHoleRadius(float st) { return VacuumCollapseTimeline.currentBlackHoleRadius(this, st); }
   float blackHoleFadeEnv(float st, float gAlpha) { return VacuumCollapseTimeline.blackHoleFadeEnv(this, st, gAlpha); }
   float pinpointSingularityStrength(float st) { return VacuumCollapseTimeline.pinpointSingularityStrength(this, st); }
   float selectiveDarkVeilStrength(float st, float gAlpha) { return VacuumCollapseTimeline.selectiveDarkVeilStrength(this, st, gAlpha); }
   float auroraInfallProgress(float st) { return VacuumCollapseTimeline.auroraInfallProgress(this, st); }
   boolean isLocalCaster() { return VacuumCollapseTimeline.isLocalCaster(this); }
   float spectatorProximity(Vec3 cameraPos) { return VacuumCollapseTimeline.spectatorProximity(this, cameraPos); }
   boolean isLocalListenerInSilenceZone() { return VacuumCollapseTimeline.isLocalListenerInSilenceZone(this); }
   Vector3f computeBlackHoleAxis(float st) { return VacuumCollapseTimeline.computeBlackHoleAxis(this, st); }
   void advanceContinuousClocks(float partialTick) { VacuumCollapseTimeline.advanceContinuousClocks(this, partialTick); }
   void updateCameraVelocity(Vec3 camPos) { VacuumCollapseTimeline.updateCameraVelocity(this, camPos); }
   void refreshCasterAnchor(@Nullable ClientLevel level, float partialTick) { VacuumCollapseTimeline.refreshCasterAnchor(this, level, partialTick); }
   Vec3 armillaryWorldPos(float st) { return VacuumCollapseTimeline.armillaryWorldPos(this, st); }
   float bubbleRadius(float st) { return VacuumCollapseTimeline.bubbleRadius(this, st); }
   float bubbleAlpha(float st, float gAlpha) { return VacuumCollapseTimeline.bubbleAlpha(this, st, gAlpha); }
   boolean usesFallbackRedraw() { return VacuumCollapseTimeline.usesFallbackRedraw(this); }
   float redrawRadius(float st) { return VacuumCollapseTimeline.redrawRadius(this, st); }
   float redrawAlpha(float st) { return VacuumCollapseTimeline.redrawAlpha(this, st); }
   float starIgnite(float st, int idx) { return VacuumCollapseTimeline.starIgnite(st, idx); }
   float starWavePulse(float st, int idx) { return VacuumCollapseTimeline.starWavePulse(st, idx); }
   void syncSpearsAndBuild(FxFrame frame) { VacuumCollapseTimeline.syncSpearsAndBuild(this, frame); }
   int effectiveAmbientStrikeBudget(EngineQuality.Spec spec) { return VacuumCollapseTimeline.effectiveAmbientStrikeBudget(spec); }

   @Override
   public boolean hasBody() {
      return true;
   }

   float cloudBaseRelY() { return VacuumCollapseTimeline.cloudBaseRelY(this); }
   float climaxJetMaxHeight() { return VacuumCollapseTimeline.climaxJetMaxHeight(this); }
   float climaxJetCurrentHeight(float cAge) { return VacuumCollapseTimeline.climaxJetCurrentHeight(this, cAge); }
   float climaxJetOuterRadius(float cAge) { return VacuumCollapseTimeline.climaxJetOuterRadius(this, cAge); }
   float climaxJetCollapseProgress(float cAge) { return VacuumCollapseTimeline.climaxJetCollapseProgress(cAge); }
   float climaxJetEnvelope(float cAge, float gAlpha) { return VacuumCollapseTimeline.climaxJetEnvelope(cAge, gAlpha); }
   float clampedDomeVScale(float radius, float desiredVScale) { return VacuumCollapseTimeline.clampedDomeVScale(this, radius, desiredVScale); }
   float craterMouthRadius() { return VacuumCollapseTimeline.craterMouthRadius(this); }
   float craterOpenScale(float st) { return VacuumCollapseTimeline.craterOpenScale(this, st); }

   @Override
   public boolean hasWarpGeometry() {
      if (this.showcaseMode == ShowcaseMode.FAST_A1A2) {
         return false;
      }
      return EngineShaders.starSpearWarpReady() || EngineShaders.gammaBeamWarpReady();
   }

   @Override
   public boolean hasCustomGeometry() {
      return EngineShaders.vacuumBubbleReady()
         || EngineShaders.starSpearReady()
         || EngineShaders.lightningReady()
         || EngineShaders.curvatureShockwaveReady()
         || EngineShaders.craterAbyssReady()
         || EngineShaders.shatterReady();
   }

   int currentAge() {
      return this.age;
   }

   int totalLifetime() {
      return this.lifetime;
   }

   @Override
   public void tick(ClientLevel level) {
      VacuumCollapseParticlesAndAudio.tick(this, level);
   }

   @Override
   public void tickFallback(ClientLevel level) {
      VacuumCollapseParticlesAndAudio.tickFallback(this, level);
   }

   @Override
   @Nullable
   public WorldCapture.Request worldCaptureRequest(FxFrame frame, EngineQuality.Spec quality) {
      return VacuumCollapseSceneAndOptics.worldCaptureRequest(this, frame, quality);
   }

   @Override
   public void collectSkyRequests(FxFrame frame, EngineQuality.Spec quality, SkyRequest out) {
      VacuumCollapseSceneAndOptics.collectSkyRequests(this, frame, quality, out);
   }

   @Override
   public void collectRippleRequests(FxFrame frame, EngineQuality.Spec quality, RippleRequest out) {
      VacuumCollapseSceneAndOptics.collectRippleRequests(this, frame, quality, out);
   }

   @Override
   public void renderBody(FxGeometry geo, FxFrame frame) {
      VacuumCollapseGeometryPass.renderBody(this, geo, frame);
   }

   @Override
   public void renderGeometry(FxGeometry geo, FxFrame frame) {
      VacuumCollapseGeometryPass.renderGeometry(this, geo, frame);
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return VacuumCollapseGeometryPass.renderWarpMask(this, frame, ctx);
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return VacuumCollapseCustomPass.renderCustomBody(this, frame, ctx);
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return VacuumCollapseCustomPass.renderCustomHdr(this, frame, ctx);
   }

   @Override
   public void collectPasses(FxFrame frame, EngineQuality.Spec quality, List<EnginePass> out) {
      VacuumCollapseSceneAndOptics.collectPasses(this, frame, quality, out);
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      VacuumCollapseParticlesAndAudio.emitParticles(this, level, particles);
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      VacuumCollapseParticlesAndAudio.collectRibbons(this, frame, ribbons);
   }

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      VacuumCollapseSceneAndOptics.contributeOptics(this, frame, optics);
   }

   @Override
   public float shake(FxFrame frame) {
      return VacuumCollapseSceneAndOptics.shake(this, frame);
   }
}
