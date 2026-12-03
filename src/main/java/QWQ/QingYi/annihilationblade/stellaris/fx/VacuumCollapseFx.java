package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.annihilation_blade.client.ClientBladeVision;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.SkyRenderBudget;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisCloudSuppression;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisReliefArray;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisRippleRequest;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisSkyRequest;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisWorldCapture;
import QWQ.QingYi.annihilationblade.stellaris.optics.AudioSilencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisStarlink;
import QWQ.QingYi.annihilationblade.stellaris.pattern.SevenStarPattern;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * SA「真空衰变·坍缩（Vacuum Decay Collapse）」星穹引擎客户端主演艺编排器（Step 7.1~7.4 全七幕终极收官 · 引擎 v4.4）。
 * <p>
 * 完整协同星穹引擎 v4.4 多阶段帧图：
 * <ul>
 *   <li><b>Stage 2e SKY（先于黑洞）</b>：360° 全天立体体积星海穹顶 + 1/2 分辨率 2×2 棋盘 Beer-Powder 银边体积云洞（末地/下界/洞穴智能退让）；</li>
 *   <li><b>Stage 3 HEAVY_MRT（主 1 黑洞与 WorldCapture 1:1 绑定）</b>：A3/A5 电影级史瓦西测地线黑洞（5 点十字净空防穿顶、脱轨坠地、1.72× 过载与 5t 极速内爆）；</li>
 *   <li><b>Stage 2d RELIEF</b>：Slot 0 绝对水平正圆外扩苍穹主法阵（中心留空）+ Slots 1..7 星座环（多 SA 并发自动礼让保留各自主法阵）；</li>
 *   <li><b>Stage 2a/2b/2c+ CUSTOM / WARP / VEIL</b>：A2 薄膜真空泡 + A4 14 波 ZSWJ 分层星矢 / 模式 D 星海光幕 / {@code octLod} 天雷 + A6 3D 视差深渊陨坑 / Far-Face 尘墙 / 切地压波 / 最多 24 目标统一 3D Voronoi 活体晶化；</li>
 *   <li><b>Stage 4/4c SCENE + RIPPLE</b>：{@code st_vacuum_domain}（蓝图/奇点/防闪烁焦痕/6 波长棱镜重绘）→ {@code st_vacuum_aurora}（双层极光与 A5 碎裂倒灌）→ 5 波源 GPU 2D Verlet 引力波干涉；</li>
 *   <li><b>Stage 8 COMPOSITE & 联机礼仪 / Step 8 过场契约</b>：选择性保高光暗帷幕、D3 冲击帧/Hold-Frame 施法者专属隔离、距离衰减旁观礼仪、{@code captureCancel} 冻结 16t 溶解及 {@link CinematicAnchor} 2.4s 过场零返工接管。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class VacuumCollapseFx extends StellarisEffect {
   public enum ShowcaseMode {
      LIVE(SevenStarPattern.DEFAULT_DURATION),
      SLOW_FULL(380),
      FAST_A1A2(180),
      FAST_A3A4(240),
      FAST_A5A7(260);

      final int durationTicks;

      ShowcaseMode(int durationTicks) {
         this.durationTicks = durationTicks;
      }
   }

   /** Step 7.4：5 点十字探测与维度识别出的 SA 战场环境分类。 */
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

   /** Step 8 预留：2.4s「星海跃迁」导演过场（client tick 20~68）实时锚点与回场契约快照。 */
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
      float handoffBlend
   ) {
   }

   /** Step 7.3：130t 绝对死寂拍静默预抓拍的活体/晶化代理体记录（零竞态直驱 134t 统一 3D Voronoi 晶化）。 */
   private static final class CapturedVictim {
      final int entityId;
      final StellarisEntityMeshCapture.CapturedMesh mesh;
      final Vec3 feetWorld;
      final boolean boss;

      CapturedVictim(int entityId, StellarisEntityMeshCapture.CapturedMesh mesh, Vec3 feetWorld, boolean boss) {
         this.entityId = entityId;
         this.mesh = mesh;
         this.feetWorld = feetWorld;
         this.boss = boss;
      }
   }

   private static final int STAR_COUNT = SevenStarPattern.STAR_COUNT;
   private static final int VOLLEY_WAVES = SevenStarPattern.VOLLEY_WAVES;
   private static final int MAX_DOMAIN_PASSES_PER_FRAME = 2;
   private static final int MAX_MANAGED_VEILS = 4;
   private static final int MAX_ACTIVE_LIGHTNING = 5;
   private static final int STARLINK_CAPACITY = 64;

   private static final int COL_CYAN = 0x1DF5FF;
   private static final int COL_BLUE = 0x459BFF;
   private static final int COL_GOLD = 0xFFD27D;
   private static final int COL_VIOLET = 0x8F63FF;
   private static final int COL_MAGENTA = 0xFF47B8;
   private static final int COL_CRIMSON = 0xFF3E6C;
   private static final int COL_WHITE = 0xF2FCFF;

   private static int activeInstances;
   private static String lastActLabel = "IDLE";
   private static int lastDomainFrameSeq = -1;
   private static int domainSubmittedThisFrame;
   private static int telemetryFrameSeq = -1;
   private static double telemetryBestDistSq = Double.MAX_VALUE;
   private static boolean lastBlackHoleActive;
   private static boolean lastAuroraActive;
   private static int lastActiveSpears;
   private static int lastActiveLightning;
   private static int lastStarlinkEdges;
   private static float lastDarkVeil;
   private static boolean lastSilenced;
   private static int lastShatterCount;
   private static boolean lastCraterActive;
   private static boolean lastDustActive;
   private static String lastEnvTag = "OPEN";
   private static float lastClearanceMeters = 92.0F;
   private static String lastObserverRole = "--";
   private static boolean lastCinematicSuppressed;

   private final Vec3 groundCenter;
   private final Vec3 zenithSingularity;
   private final Vec3[] starGroundPos = new Vec3[STAR_COUNT];
   private final Vec3[] starSkyDirs = new Vec3[STAR_COUNT];
   private final float[] starTargetLy = new float[STAR_COUNT];
   private final float[] starIgniteScratch = new float[STAR_COUNT];
   private final float[] anchorPosScratch = new float[STAR_COUNT * 4];
   private final float[] anchorDataScratch = new float[STAR_COUNT * 4];

   // Step 7.2 A4 14 波共享种子确定性轨道与动画快照（构造期一次性贴地，零每帧射线开销）
   private final Vec3[] waveImpactGround = new Vec3[VOLLEY_WAVES];
   private final Vec3[] waveLaunchSky = new Vec3[VOLLEY_WAVES];
   private final float[] waveSeeds = new float[VOLLEY_WAVES];
   private final boolean[] waveLaunched = new boolean[VOLLEY_WAVES];
   private final boolean[] waveImpacted = new boolean[VOLLEY_WAVES];
   private final List<StarSpearMeshBuilder.SpearSnapshot> spearSnapshots = new ArrayList<>(VOLLEY_WAVES);
   private final StarSpearMeshBuilder spearBuilder = new StarSpearMeshBuilder();
   private int spearsBuiltFrameSeq = -1;
   private final List<StellarisLightningRenderer.BoltDesc> boltScratch = new ArrayList<>(MAX_ACTIVE_LIGHTNING);
   private final List<Integer> managedVeilIds = new ArrayList<>(MAX_MANAGED_VEILS + 2);
   private boolean veilsReleased;

   // Step 7.2 A3 黑洞 BobOffset 与平滑相机速度（供抵近相对论光行差与三波长多普勒谱移）
   private final Vector3f bobScratch = new Vector3f();
   private final Vector3f smoothCamVel = new Vector3f();
   @Nullable private Vec3 prevCamPos;
   private long prevVelFrameNs;

   // Step 7.2 A4 零 GC 64 节点开普勒倒灌星链池
   private final double[] slX = new double[STARLINK_CAPACITY];
   private final double[] slY = new double[STARLINK_CAPACITY];
   private final double[] slZ = new double[STARLINK_CAPACITY];
   private final float[] slAngle = new float[STARLINK_CAPACITY];
   private final float[] slRadius = new float[STARLINK_CAPACITY];
   private final float[] slStartY = new float[STARLINK_CAPACITY];
   private final float[] slAge = new float[STARLINK_CAPACITY];
   private final float[] slMaxAge = new float[STARLINK_CAPACITY];
   private final float[] slSeed = new float[STARLINK_CAPACITY];
   private final float[] slAlpha = new float[STARLINK_CAPACITY];
   private int slCount;
   private final StellarisStarlink.Scratch starlinkScratch = new StellarisStarlink.Scratch();

   private final float zoneRadius;
   private final float visualScale;
   private final long seed;
   private final float seed01;
   private final int casterId;
   private final int reckoningTick;
   private final ShowcaseMode showcaseMode;
   private final boolean debugShowcase;
   private final EnvironmentKind environmentKind;
   private final boolean enclosedSpace;
   private final float ceilingClearance;
   private final float safeZenithHeight;

   // 连续速度积分时钟（绝不发生变速跳帧或倒转）
   private float armillaryOuterSpinRad;
   private float armillaryInnerSpinRad;
   private float starRingSpinRad;
   private float etchClock;
   private float lastRenderAge = -1.0F;
   private Vec3 cachedCasterOrigin;
   private Vec3 cachedCasterBackDir = new Vec3(0.0, 0.0, 1.0);

   // 音效单次触发标记（仅调试慢赏沙盒补发，实战音效由服务端统一控制）
   private boolean playedA1Cue;
   private boolean playedA2NucleationCue;
   private boolean playedA2BurstCue;
   private boolean playedA3BlackHoleCue;
   private boolean playedA5PlungeCue;
   private boolean playedA5ImpactCue;
   private boolean playedA5ImplodeCue;
   private boolean playedA6ClimaxCue;
   private boolean playedA7RedrawCue;

   // Step 7.3：A5 坍缩/死寂/预抓拍 + A6 超新星大爆裂/统一 3D Voronoi 活体晶化 + A7 重绘波状态
   private int[] precapturedVictimIds = new int[0];
   private int[] precapturedVictimMeta = new int[0];
   private final List<CapturedVictim> capturedVictims = new ArrayList<>(SevenStarPattern.MAX_SHATTER_VICTIMS);
   private final StellarisEntityShatterRenderer shatterRenderer = new StellarisEntityShatterRenderer();
   private int shatterBuiltFrameSeq = -1;
   private boolean shatterActiveThisFrame;
   private float climaxRealAgeStart = -1.0F;
   private final List<StellarisCurvatureShockwaveRenderer.ShockwaveDesc> shockwaveScratch = new ArrayList<>(3);
   private boolean veilsCollapsed;
   private boolean silenceTriggered;
   private boolean silenceRestored;
   private boolean silenceOwnedByThis;
   private boolean victimsCaptured;
   private boolean plungeRippleInjected;
   private boolean climaxRippleInjected;
   private boolean holdFrameTriggered;
   private boolean climaxSparksBurst;

   // Step 7.4：captureCancel 冻结剧本拍点 + Step 8 2.4s 导演过场接管抑制系数（0 = 正常实景，1 = 过场全屏覆盖）
   private float cancelFrozenStoryTick = -1.0F;
   private boolean cinematicHandoffActive;
   private float cinematicSuppression;

   private VacuumCollapseFx(
      @Nullable ClientLevel level,
      Vec3 origin,
      float zoneRadius,
      float visualScale,
      long seed,
      int casterId,
      int durationTicks,
      int reckoningTick,
      ShowcaseMode showcaseMode,
      boolean debugShowcase
   ) {
      super(Math.max(40, durationTicks));
      this.zoneRadius = Mth.clamp(zoneRadius, 10.0F, 96.0F);
      this.visualScale = Mth.clamp(visualScale, 0.5F, 2.2F);
      this.seed = seed;
      this.seed01 = hash01(seed, 19);
      this.casterId = casterId;
      this.reckoningTick = Mth.clamp(reckoningTick, 80, Math.max(80, durationTicks));
      this.showcaseMode = showcaseMode;
      this.debugShowcase = debugShowcase;

      ClientLevel probeLevel = level != null ? level : Minecraft.getInstance().level;
      this.groundCenter = probeGroundY(probeLevel, origin, 8.0, 16.0);

      // Step 7.4：5 点十字中位数净空探测 + 维度特征识别（防单棵树叶误判室内，也防单格天窗漏判洞顶，严守下界基岩顶与末地深空特性）
      double robustClearance = probeCeilingClearanceRobust(probeLevel, this.groundCenter, this.zoneRadius);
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

      double safeTop = this.enclosedSpace
         ? Mth.clamp(this.ceilingClearance - Math.max(2.0, this.ceilingClearance * 0.22), 3.6, 42.0)
         : Math.min(46.0 * Math.min(1.15, 0.88 + 0.14 * this.visualScale), Math.max(12.0, this.ceilingClearance - 6.0));
      this.safeZenithHeight = (float)safeTop;
      this.zenithSingularity = new Vec3(this.groundCenter.x, this.groundCenter.y + safeTop, this.groundCenter.z);
      this.cachedCasterOrigin = this.groundCenter.add(0.0, 1.55, 0.0);

      double skyDirHeight = Math.max(36.0, this.zenithSingularity.y - this.groundCenter.y);
      for (int i = 0; i < STAR_COUNT; i++) {
         Vec3 offset = SevenStarPattern.starAnchorOffset(seed, i, this.zoneRadius);
         Vec3 approx = new Vec3(this.groundCenter.x + offset.x, this.groundCenter.y, this.groundCenter.z + offset.z);
         this.starGroundPos[i] = probeGroundY(probeLevel, approx, 10.0, 14.0);
         this.starSkyDirs[i] = SevenStarPattern.starSkyDirection(seed, i, this.zoneRadius, skyDirHeight);
         this.starTargetLy[i] = SevenStarPattern.starDistanceLightYears(seed, i);
      }

      // 预计算 14 波共享种子星矢的精确落点（与服务端 SevenStarPattern.waveImpactPos 100% 同源）与防穿顶发射锚点
      double launchMinY = this.enclosedSpace
         ? (this.groundCenter.y + Math.max(3.2, safeTop * 0.72))
         : (this.groundCenter.y + 9.0);
      double launchMaxY = this.enclosedSpace
         ? (this.groundCenter.y + Math.max(3.6, this.ceilingClearance - 1.1))
         : Math.min(probeLevel != null ? (probeLevel.getMaxBuildHeight() - 3.0) : (this.zenithSingularity.y + 18.0), this.zenithSingularity.y + 14.0);
      double caveHorizShrink = this.enclosedSpace
         ? Mth.clamp(this.ceilingClearance / Math.max(18.0, this.zoneRadius * 0.85), 0.35, 1.0)
         : 1.0;
      for (int w = 0; w < VOLLEY_WAVES; w++) {
         int starIdx = w % STAR_COUNT;
         int round = w / STAR_COUNT;
         Vec3 rawImpact = SevenStarPattern.waveImpactPos(seed, w, this.groundCenter, this.zoneRadius);
         this.waveImpactGround[w] = probeGroundY(probeLevel, rawImpact, 10.0, 14.0);

         Vec3 starOff = SevenStarPattern.starAnchorOffset(seed, starIdx, this.zoneRadius);
         double skyScale = ((round == 0) ? 1.06 : 0.78) * caveHorizShrink;
         double rawLaunchY = this.zenithSingularity.y + (this.enclosedSpace ? ((round == 0 ? 0.6 : -0.4) + (starIdx % 2) * 0.5) : ((round == 0 ? 4.5 : -2.0) + (starIdx % 2) * 3.8));
         double launchY = Mth.clamp(rawLaunchY, Math.min(launchMinY, launchMaxY), Math.max(launchMinY, launchMaxY));
         this.waveLaunchSky[w] = new Vec3(
            this.groundCenter.x + starOff.x * skyScale,
            launchY,
            this.groundCenter.z + starOff.z * skyScale
         );
         this.waveSeeds[w] = hash01(seed, 1200 + w * 23);

         StarSpearMeshBuilder.SpearSnapshot snap = new StarSpearMeshBuilder.SpearSnapshot();
         snap.launchWorld = this.waveLaunchSky[w];
         snap.impactWorld = this.waveImpactGround[w];
         snap.seed01 = this.waveSeeds[w];
         snap.visualScale = this.enclosedSpace ? Math.min(this.visualScale, Math.max(0.62F, this.ceilingClearance * 0.048F)) : this.visualScale;
         this.spearSnapshots.add(snap);
      }

      this.refreshCasterAnchor(probeLevel, 0.0F);
      activeInstances++;
      lastEnvTag = this.environmentKind.tag;
      lastClearanceMeters = this.ceilingClearance;
   }

   /** 服务端 {@code FxTypes.STELLARIS_VACUUM_COLLAPSE (27)} 持续事件包工厂。 */
   public static VacuumCollapseFx fromPacket(ClientLevel level, FxEventPacket packet) {
      float rad = packet.radius() > 1.0F ? packet.radius() : 28.0F;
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
         false
      );
   }

   /** 纯客户端调试与慢赏验收场工厂（支持 {@code SLOW_FULL / FAST_A1A2 / FAST_A3A4 / FAST_A5A7 / LIVE} 全模式）。 */
   public static VacuumCollapseFx createShowcase(
      @Nullable ClientLevel level,
      Vec3 center,
      float zoneRadius,
      int casterId,
      ShowcaseMode mode
   ) {
      return createShowcase(level, center, zoneRadius, casterId, mode, 0);
   }

   /** 纯客户端调试与并发压测工厂（支持指定起始 {@code initialAgeTicks} 错峰排布多座 SA）。 */
   public static VacuumCollapseFx createShowcase(
      @Nullable ClientLevel level,
      Vec3 center,
      float zoneRadius,
      int casterId,
      ShowcaseMode mode,
      int initialAgeTicks
   ) {
      ShowcaseMode useMode = mode != null ? mode : ShowcaseMode.SLOW_FULL;
      long seed = System.nanoTime() ^ 0x57E11A215A72L ^ ((long)initialAgeTicks * 0x9E3779B97F4A7C15L);
      VacuumCollapseFx fx = new VacuumCollapseFx(
         level,
         center,
         Mth.clamp(zoneRadius, 20.0F, 48.0F),
         1.05F,
         seed,
         casterId,
         useMode.durationTicks,
         SevenStarPattern.TICK_FINAL_RECKONING,
         useMode,
         true
      );
      if (initialAgeTicks > 0) {
         fx.age = Math.min(useMode.durationTicks - 20, initialAgeTicks);
      }
      return fx;
   }

   /** 兼容 Step 7.1 布尔签名。 */
   public static VacuumCollapseFx createShowcase(
      @Nullable ClientLevel level,
      Vec3 center,
      float zoneRadius,
      int casterId,
      boolean slowMotion
   ) {
      return createShowcase(level, center, zoneRadius, casterId, slowMotion ? ShowcaseMode.SLOW_FULL : ShowcaseMode.LIVE, 0);
   }

   /** 触发当前全部活跃 SA 进入 16t 冻结平滑打断淡出（供调试 {@code vacuum_collapse cancel} 压测）。 */
   public static int cancelAllActive() {
      List<VacuumCollapseFx> active = new ArrayList<>();
      StellarisManager.collectActive(VacuumCollapseFx.class, active);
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

   /** Step 8 过场调用：查找属于本地施法者且未取消的最优先活跃 SA 实例。 */
   @Nullable
   public static VacuumCollapseFx findLocalCasterActive() {
      List<VacuumCollapseFx> active = new ArrayList<>();
      StellarisManager.collectActive(VacuumCollapseFx.class, active);
      for (int i = 0; i < active.size(); i++) {
         VacuumCollapseFx fx = active.get(i);
         if (!fx.isCancelling() && !fx.finished() && fx.isLocalCaster()) {
            return fx;
         }
      }
      return null;
   }

   /** 每渲染帧首个调用时清零帧级聚合遥测，杜绝多 SA 并发时后绘制实例覆盖前绘制实例的遥测位。 */
   private static void beginTelemetryFrameIfNeeded() {
      int seq = StellarisManager.renderFrameSeq();
      if (seq == telemetryFrameSeq) {
         return;
      }
      telemetryFrameSeq = seq;
      telemetryBestDistSq = Double.MAX_VALUE;
      lastBlackHoleActive = false;
      lastAuroraActive = false;
      lastActiveSpears = 0;
      lastActiveLightning = 0;
      lastStarlinkEdges = 0;
      lastDarkVeil = 0.0F;
      lastShatterCount = 0;
      lastCraterActive = false;
      lastDustActive = false;
      lastCinematicSuppressed = false;
   }

   private void recordPrimaryFocusTelemetry(Vec3 cameraPos, float st) {
      double distSq = this.groundCenter.distanceToSqr(cameraPos) * (this.isCancelling() ? 9.0 : 1.0);
      if (this.isLocalCaster()) {
         distSq *= 0.25;
      }
      if (distSq < telemetryBestDistSq) {
         telemetryBestDistSq = distSq;
         lastActLabel = this.isCancelling() ? ("CANCEL:" + actLabelFor(st)) : actLabelFor(st);
         lastEnvTag = this.environmentKind.tag;
         lastClearanceMeters = this.ceilingClearance;
         lastObserverRole = this.isLocalCaster() ? "CASTER" : "SPEC";
      }
      if (this.cinematicSuppression > 0.01F) {
         lastCinematicSuppressed = true;
      }
   }

   public static int activeCount() {
      return Math.max(0, activeInstances);
   }

   public static String lastActiveActLabel() {
      return activeInstances > 0 ? lastActLabel : "IDLE";
   }

   public static boolean lastBlackHoleActive() {
      return activeInstances > 0 && lastBlackHoleActive;
   }

   public static boolean lastAuroraActive() {
      return activeInstances > 0 && lastAuroraActive;
   }

   public static int lastActiveSpearCount() {
      return activeInstances > 0 ? lastActiveSpears : 0;
   }

   public static int lastActiveLightningCount() {
      return activeInstances > 0 ? lastActiveLightning : 0;
   }

   public static int lastStarlinkEdgeCount() {
      return activeInstances > 0 ? lastStarlinkEdges : 0;
   }

   public static float lastDarkVeil() {
      return activeInstances > 0 ? lastDarkVeil : 0.0F;
   }

   public static boolean lastSilenced() {
      return activeInstances > 0 && lastSilenced;
   }

   public static int lastShatterCount() {
      return activeInstances > 0 ? lastShatterCount : 0;
   }

   public static boolean lastCraterActive() {
      return activeInstances > 0 && lastCraterActive;
   }

   public static boolean lastDustActive() {
      return activeInstances > 0 && lastDustActive;
   }

   public static String lastEnvTag() {
      return activeInstances > 0 ? lastEnvTag : "--";
   }

   public static float lastClearanceMeters() {
      return activeInstances > 0 ? lastClearanceMeters : 0.0F;
   }

   public static String lastObserverRole() {
      return activeInstances > 0 ? lastObserverRole : "--";
   }

   public static boolean lastCinematicSuppressed() {
      return activeInstances > 0 && lastCinematicSuppressed;
   }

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
      lastStarlinkEdges = 0;
      lastDarkVeil = 0.0F;
      lastSilenced = false;
      lastShatterCount = 0;
      lastCraterActive = false;
      lastDustActive = false;
      lastEnvTag = "--";
      lastClearanceMeters = 0.0F;
      lastObserverRole = "--";
      lastCinematicSuppressed = false;
   }

   /** Step 8 兼容入口：布尔快速开启/关闭过场全屏接管抑制。 */
   public void setCinematicHandoffActive(boolean active) {
      this.setCinematicSuppression(active ? 1.0F : 0.0F);
   }

   public boolean isCinematicHandoffActive() {
      return this.cinematicHandoffActive;
   }

   /**
    * Step 8「2.4s 星海跃迁」过场接管抑制系数（{@code 0.0} = 正常实景，{@code 1.0} = 过场全屏覆盖）：
    * 当 {@code >= 0.99} 时跳过昂贵世界空间 Pass 释放 100% GPU 给全屏过场，但于 {@code st >= 58t} 仍提前预热 6 面世界捕获确保 68t 回场零黑屏。
    */
   public void setCinematicSuppression(float suppress01) {
      this.cinematicSuppression = Mth.clamp(suppress01, 0.0F, 1.0F);
      this.cinematicHandoffActive = this.cinematicSuppression > 0.01F;
   }

   public float cinematicSuppression() {
      return this.cinematicSuppression;
   }

   private boolean isCinematicFullySuppressed() {
      return this.cinematicSuppression >= 0.99F;
   }

   /** Step 8 判断本 SA 是否应向本地施法者自动提供 2.4s 导演过场（多人旁观者严格返回 false）。 */
   public boolean shouldAutoOfferCutscene() {
      return this.isLocalCaster()
         && !this.isCancelling()
         && this.showcaseMode == ShowcaseMode.LIVE
         && StellarisConfigSnapshot.current().saCinematicMode() != ModConfig.SaCinematicMode.OFF;
   }

   /** Step 8 导出当前精确黑洞 3D 坐标/半径/进动轴/七星种子，供 S3 喷流俯冲毫米级落回实景 A3 零跳变。 */
   public CinematicAnchor snapshotCinematicAnchor(float partialTick) {
      float st = this.storyTick(partialTick);
      float bhR = Math.max(2.2F, this.currentBlackHoleRadius(Math.max(st, 36.0F)));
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
         1.0F - this.cinematicSuppression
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
      this.releaseManagedVeils(0.28F);
      this.restoreSilenceIfOwned();
      this.spearBuilder.destroy();
      this.shatterRenderer.close();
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

   /** Step 7.4：进入取消淡出瞬间锁死当前 storyTick，立即还原静音并淡出光幕，16t 内原地丝滑溶解绝不误触后续幕。 */
   public void triggerSmoothCancel(int fadeTicks) {
      if (this.cancelFrozenStoryTick < 0.0F) {
         this.cancelFrozenStoryTick = this.storyTick(0.0F);
      }
      this.cinematicSuppression = 0.0F;
      this.cinematicHandoffActive = false;
      this.releaseManagedVeils(0.45F);
      this.restoreSilenceIfOwned();
      this.beginCancelFade(fadeTicks);
   }

   @Override
   public void onSustainedStop() {
      this.triggerSmoothCancel(16);
   }

   @Override
   public void onSustainedUpdate(ClientLevel level, FxEventPacket packet) {
      if (packet == null) {
         return;
      }
      int[] ids = packet.entityIds();
      int[] meta = packet.targetTicks();
      if (ids != null && ids.length > 0) {
         int count = Math.min(SevenStarPattern.MAX_SHATTER_VICTIMS, ids.length);
         this.precapturedVictimIds = Arrays.copyOf(ids, count);
         this.precapturedVictimMeta = (meta != null && meta.length >= count) ? Arrays.copyOf(meta, count) : new int[count];
         // 130t 收到服务端快照立即在主线程静默执行 3D 活体预抓拍，彻底消灭 134t 实体 discard 竞态
         this.captureVictimsFromServerSnapshot(level);
      }
   }

   private void restoreSilenceIfOwned() {
      if (this.silenceOwnedByThis && !this.silenceRestored) {
         this.silenceRestored = true;
         this.silenceOwnedByThis = false;
         AudioSilencer.restoreNow();
         lastSilenced = false;
      }
   }

   /** A5 124t 极速内爆瞬间：向全部活跃模式 D 星海光幕发射高频剪切坍缩波崩碎成漫天星钻。 */
   private void triggerCollapseOnManagedVeils() {
      if (this.veilsCollapsed || this.managedVeilIds.isEmpty()) {
         return;
      }
      this.veilsCollapsed = true;
      this.veilsReleased = true;
      for (int i = 0; i < this.managedVeilIds.size(); i++) {
         StarSeaVeilManager.INSTANCE.triggerCollapseWave(this.managedVeilIds.get(i), 0.28F);
      }
      this.managedVeilIds.clear();
   }

   /** 实战模式 130t 静默抓拍服务端广播的最多 24 名待清算活体目标 3D 网格（含 Boss 标识与兜底晶化代理）。 */
   private void captureVictimsFromServerSnapshot(@Nullable ClientLevel level) {
      if (this.victimsCaptured || this.precapturedVictimIds.length == 0) {
         return;
      }
      this.victimsCaptured = true;
      this.capturedVictims.clear();
      for (int i = 0; i < this.precapturedVictimIds.length && this.capturedVictims.size() < SevenStarPattern.MAX_SHATTER_VICTIMS; i++) {
         int eid = this.precapturedVictimIds[i];
         int packedMeta = (i < this.precapturedVictimMeta.length) ? this.precapturedVictimMeta[i] : 0;
         boolean isBoss = SevenStarPattern.unpackVictimIsBoss(packedMeta);
         float fallbackH = SevenStarPattern.unpackVictimHeightMeters(packedMeta);
         LivingEntity living = null;
         Vec3 feetPos = null;
         if (level != null) {
            Entity e = level.getEntity(eid);
            if (e instanceof LivingEntity le && !e.isRemoved()) {
               living = le;
               feetPos = le.position();
            }
         }
         if (feetPos == null) {
            double ang = hash01(this.seed + eid * 31L, i * 17) * Math.PI * 2.0;
            double rad = 3.5 + hash01(this.seed + eid * 13L, i * 29) * Math.min(14.0, this.zoneRadius * 0.42);
            feetPos = this.groundCenter.add(Math.cos(ang) * rad, 0.2, Math.sin(ang) * rad);
         }
         long vSeed = this.seed ^ ((long)eid * 0x9E3779B97F4A7C15L) ^ (i * 0xBF58476D1CE4E5B9L);
         StellarisEntityMeshCapture.CapturedMesh mesh = StellarisEntityMeshCapture.captureOrProxy(
            living,
            Math.max(0.55F, fallbackH * 0.42F),
            Math.max(0.85F, fallbackH),
            vSeed
         );
         if (mesh != null && mesh.triCount > 0) {
            this.capturedVictims.add(new CapturedVictim(eid, mesh, feetPos, isBoss));
         }
      }
      lastShatterCount = this.capturedVictims.size();
   }

   /** 纯客户端调试慢赏场 130t 静默抓拍：优先抓拍周边真实活体；若空地无怪则自动生成 6 座多体型高精晶化代理体供直观验收。 */
   private void captureShowcaseVictims(@Nullable ClientLevel level) {
      if (this.victimsCaptured) {
         return;
      }
      this.victimsCaptured = true;
      this.capturedVictims.clear();

      if (level != null) {
         double scanR = Math.min(28.0, this.zoneRadius * 0.72);
         AABB box = AABB.ofSize(this.groundCenter, scanR * 2.0, 28.0, scanR * 2.0);
         List<LivingEntity> nearby = level.getEntitiesOfClass(
            LivingEntity.class,
            box,
            e -> e.isAlive() && !e.isRemoved() && e.getId() != this.casterId && !(e instanceof net.minecraft.world.entity.player.Player)
         );
         nearby.sort(Comparator.comparingDouble(e -> e.position().distanceToSqr(this.groundCenter)));
         int cap = Math.min(12, nearby.size());
         for (int i = 0; i < cap; i++) {
            LivingEntity le = nearby.get(i);
            long vSeed = this.seed ^ ((long)le.getId() * 0x9E3779B97F4A7C15L) ^ (i * 197L);
            StellarisEntityMeshCapture.CapturedMesh mesh = StellarisEntityMeshCapture.captureOrProxy(
               le, le.getBbWidth(), le.getBbHeight(), vSeed
            );
            if (mesh != null && mesh.triCount > 0) {
               this.capturedVictims.add(new CapturedVictim(le.getId(), mesh, le.position(), false));
            }
         }
      }

      if (this.capturedVictims.isEmpty()) {
         // 空地无生物时，围绕爆心 6 方位生成不同体型的多面体高精晶化代理体，确保空地也能完整检验 A6 3D Voronoi 晶化瓦解
         float[] heights = new float[]{1.85F, 2.55F, 1.35F, 2.15F, 1.65F, 2.80F};
         float[] widths = new float[]{0.68F, 1.05F, 0.72F, 0.84F, 0.62F, 1.20F};
         for (int i = 0; i < 6; i++) {
            double ang = (Math.PI * 2.0 * i / 6.0) + this.seed01 * 1.4;
            double dist = 5.6 + (i % 2) * 3.8;
            Vec3 approx = new Vec3(this.groundCenter.x + Math.cos(ang) * dist, this.groundCenter.y, this.groundCenter.z + Math.sin(ang) * dist);
            Vec3 grounded = probeGroundY(level, approx, 8.0, 12.0).add(0.0, 0.35, 0.0);
            long vSeed = this.seed + 9100L + i * 313L;
            StellarisEntityMeshCapture.CapturedMesh proxy = StellarisEntityMeshCapture.createCrystalProxy(
               widths[i], heights[i], (float)Math.toDegrees(ang + Math.PI), vSeed
            );
            if (proxy != null && proxy.triCount > 0) {
               this.capturedVictims.add(new CapturedVictim(-(i + 1), proxy, grounded, false));
            }
         }
      }
      lastShatterCount = this.capturedVictims.size();
   }

   private void releaseManagedVeils(float fadeSec) {
      if (this.veilsReleased || this.managedVeilIds.isEmpty()) {
         return;
      }
      this.veilsReleased = true;
      for (int i = 0; i < this.managedVeilIds.size(); i++) {
         StarSeaVeilManager.INSTANCE.fadeOutCustomVeil(this.managedVeilIds.get(i), fadeSec);
      }
      this.managedVeilIds.clear();
   }

   @Override
   public Vec3 focus() {
      return this.groundCenter;
   }

   @Override
   public double cullDistance() {
      return 256.0;
   }

   @Override
   public float skyBudgetWeight() {
      return 1.0F;
   }

   @Override
   protected float currentVisibilityAlpha(float partialTick) {
      float rawAge = this.age(partialTick);
      float inEnv = smoothstep(0.0F, 3.5F, rawAge);
      float outEnv = 1.0F - smoothstep(this.lifetime - 18.0F, (float)this.lifetime, rawAge);
      return Mth.clamp(inEnv * outEnv, 0.0F, 1.0F);
   }

   private float globalAlpha(float partialTick) {
      return this.currentVisibilityAlpha(partialTick) * this.cancelAlpha(partialTick);
   }

   /**
    * 将实际播放 tick 映射为统一 184t 剧本时钟 {@code storyTick}：
    * <ul>
    *   <li>{@code LIVE (184t)}：严格 1:1 对齐服务端 {@link SevenStarPattern} 全部七幕拍点；</li>
    *   <li>{@code SLOW_FULL (380t)}：0~64t 播 A1~A3 诞生（0→40t），64~200t 慢赏 A3+A4 14 波齐射（40→96t），200~336t 精赏 A5 坠地/1.72× 过载/5t 死寂 + A6 超新星大爆裂/3D 晶化（96→160t），336~380t 慢赏 A7 棱镜现实重绘（160→184t）；</li>
    *   <li>{@code FAST_A3A4 (240t)}：0~16t 迅速就位并诞生黑洞（27→42t），16~208t 慢赏全部 14 波 A4 齐射与星链（42→112t），208~240t 重绘收尾；</li>
    *   <li>{@code FAST_A5A7 (260t)}：0~14t 快速建立天穹黑洞/极光/星盘（90→96t），14~216t 电影慢赏 A5 坠地→过载→内爆→5t 死寂→A6 超新星爆裂/晶化（96→160t），216~260t 慢赏 A7 棱镜重绘（160→184t）。</li>
    * </ul>
    */
   private float storyTick(float partialTick) {
      // Step 7.4：captureCancel 进入平滑退场瞬间锁死当前剧本拍点，16t 内原地溶解绝不跨幕误触终幕冲击/深坑
      if (this.isCancelling() && this.cancelFrozenStoryTick >= 0.0F) {
         return this.cancelFrozenStoryTick;
      }
      float t = Math.max(0.0F, this.age(partialTick));
      if (this.showcaseMode == ShowcaseMode.LIVE) {
         return t;
      }
      if (this.showcaseMode == ShowcaseMode.FAST_A1A2) {
         if (t <= 136.0F) {
            return (t / 136.0F) * 42.0F;
         }
         float tail = Mth.clamp((t - 136.0F) / 44.0F, 0.0F, 1.0F);
         return 160.0F + tail * 24.0F;
      }
      if (this.showcaseMode == ShowcaseMode.FAST_A5A7) {
         if (t <= 14.0F) {
            return 90.0F + (t / 14.0F) * 6.0F;
         }
         if (t <= 216.0F) {
            return 96.0F + ((t - 14.0F) / 202.0F) * 64.0F;
         }
         float tail = Mth.clamp((t - 216.0F) / 44.0F, 0.0F, 1.0F);
         return 160.0F + tail * 24.0F;
      }
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4) {
         if (t <= 16.0F) {
            return 27.0F + (t / 16.0F) * 15.0F;
         }
         if (t <= 208.0F) {
            return 42.0F + ((t - 16.0F) / 192.0F) * 70.0F;
         }
         float tail = Mth.clamp((t - 208.0F) / 32.0F, 0.0F, 1.0F);
         return 160.0F + tail * 24.0F;
      }
      // SLOW_FULL (380t)：完整七幕一镜到底慢赏
      if (t <= 64.0F) {
         return (t / 64.0F) * 40.0F;
      }
      if (t <= 200.0F) {
         return 40.0F + ((t - 64.0F) / 136.0F) * 56.0F;
      }
      if (t <= 336.0F) {
         return 96.0F + ((t - 200.0F) / 136.0F) * 64.0F;
      }
      float tail = Mth.clamp((t - 336.0F) / 44.0F, 0.0F, 1.0F);
      return 160.0F + tail * 24.0F;
   }

   private static String actLabelFor(float st) {
      if (st < 14.0F) {
         return "A1:夺夜刻蚀";
      }
      if (st < 28.0F) {
         return "A2:真空相变泡";
      }
      if (st < 44.0F) {
         return "A3:黑洞×极光";
      }
      if (st < 96.0F) {
         return "A4:七星星幕齐射";
      }
      if (st < 116.0F) {
         return "A5:黑洞脱轨坠地";
      }
      if (st < 124.0F) {
         return "A5:接地过载1.72x";
      }
      if (st < 129.0F) {
         return "A5:重力极速内爆";
      }
      if (st < 134.0F) {
         return "A5:5t绝对死寂";
      }
      if (st < 160.0F) {
         return "A6:超新星热寂终幕";
      }
      return "A7:棱镜现实重绘";
   }

   /** A3/A5 测地线黑洞动态 3D 世界坐标：96t 前悬于天顶奇点，96~116t 沿引力俯冲曲线加速坠向地面爆心 (+2.7m，低矮洞穴自适应压低)，116~129t 锁地蓄压。 */
   private Vec3 currentBlackHoleCenter(float st) {
      double bob = Math.sin(this.etchClock * 1.35 + this.seed01 * 6.283) * (this.enclosedSpace ? 0.16 : 0.35);
      Vec3 zenith = new Vec3(this.zenithSingularity.x, this.zenithSingularity.y + bob, this.zenithSingularity.z);
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2 || st <= SevenStarPattern.TICK_PLUNGE_START) {
         return zenith;
      }
      double groundCoreH = this.enclosedSpace ? Math.min(2.7, Math.max(1.5, this.ceilingClearance * 0.36)) : 2.7;
      Vec3 groundCore = this.groundCenter.add(0.0, groundCoreH, 0.0);
      if (st < SevenStarPattern.TICK_PLUNGE_IMPACT) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_START) / (SevenStarPattern.TICK_PLUNGE_IMPACT - SevenStarPattern.TICK_PLUNGE_START), 0.0F, 1.0F);
         // 先慢蓄势后急坠砸地（t^2.35）叠加轻微压境回旋收敛
         float plungeEase = (float)Math.pow(p, 2.35);
         double swirlAmp = Math.sin(p * Math.PI) * 1.35 * (1.0 - plungeEase);
         double swirlAng = p * Math.PI * 1.5 + this.seed01 * Math.PI * 2.0;
         return new Vec3(
            Mth.lerp(plungeEase, zenith.x, groundCore.x) + Math.cos(swirlAng) * swirlAmp,
            Mth.lerp(plungeEase, zenith.y, groundCore.y),
            Mth.lerp(plungeEase, zenith.z, groundCore.z) + Math.sin(swirlAng) * swirlAmp
         );
      }
      // 116~129t 接地过载与内爆微颤（129t 后彻底静止成针尖奇点）
      float tremble = (st < SevenStarPattern.TICK_SILENCE_START)
         ? (0.14F * (1.0F - smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st)))
         : 0.0F;
      return groundCore.add(
         Math.sin(this.etchClock * 38.0) * tremble,
         Math.cos(this.etchClock * 31.0) * tremble * 0.6,
         Math.sin(this.etchClock * 27.0 + 1.1) * tremble
      );
   }

   /** A3/A5 史瓦西黑洞物理基准半径 R：26~37t 诞生 → 96~116t 压境 → 116~124t 接地过载暴涨 1.72× → 124~129t 极速内爆成针尖（洞穴防穿顶自适应缩放）。 */
   private float currentBlackHoleRadius(float st) {
      if (this.showcaseMode == ShowcaseMode.FAST_A1A2 || st < 26.2F) {
         return 0.0F;
      }
      float baseR = Mth.clamp(5.4F * this.visualScale, 3.8F, 7.6F);
      if (this.enclosedSpace) {
         baseR = Math.min(baseR, Mth.clamp(this.safeZenithHeight * 0.24F, 1.05F, 5.2F));
      }
      float birthT = smoothstep(26.2F, 37.0F, st);
      float birthEase = 1.0F - (float)Math.pow(1.0F - birthT, 2.6);
      float radius = baseR * (0.06F + 0.94F * birthEase);

      if (this.showcaseMode == ShowcaseMode.FAST_A3A4) {
         float closeT = smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.DEFAULT_DURATION - 4.0F, st);
         return radius * (1.0F - 0.94F * (closeT * closeT * closeT));
      }
      if (st >= SevenStarPattern.TICK_SILENCE_START + 0.35F) {
         return 0.0F;
      }
      float maxMult = !this.enclosedSpace ? 1.72F : (this.ceilingClearance < 16.0F ? 1.22F : 1.38F);
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_IMPLOSION_START) {
         // 116~124t 接地过载暴涨 1.72×（洞穴环境受净空安全保护）
         float ovT = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / (SevenStarPattern.TICK_IMPLOSION_START - SevenStarPattern.TICK_PLUNGE_IMPACT), 0.0F, 1.0F);
         float ovEase = 1.0F - (float)Math.pow(1.0F - ovT, 2.2);
         return radius * Mth.lerp(ovEase, 1.0F, maxMult);
      }
      if (st >= SevenStarPattern.TICK_IMPLOSION_START) {
         // 124~129t 5t 极速重力内爆：从 1.72× 急剧捏缩为针尖奇点（0.045×）
         float impT = Mth.clamp((st - SevenStarPattern.TICK_IMPLOSION_START) / (SevenStarPattern.TICK_SILENCE_START - SevenStarPattern.TICK_IMPLOSION_START), 0.0F, 1.0F);
         float impEase = impT * impT * impT;
         return radius * Mth.lerp(impEase, maxMult, 0.045F);
      }
      return radius;
   }

   private float blackHoleFadeEnv(float st, float gAlpha) {
      if (this.showcaseMode == ShowcaseMode.FAST_A1A2 || st < 26.2F) {
         return 0.0F;
      }
      float fadeIn = smoothstep(26.2F, 31.5F, st);
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4) {
         float closeRemain = 1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.DEFAULT_DURATION - 2.0F, st);
         return fadeIn * closeRemain * closeRemain * gAlpha;
      }
      if (st >= SevenStarPattern.TICK_SILENCE_START + 0.35F) {
         return 0.0F;
      }
      float impFade = 1.0F - smoothstep(SevenStarPattern.TICK_SILENCE_START - 1.1F, SevenStarPattern.TICK_SILENCE_START + 0.35F, st);
      return fadeIn * impFade * gAlpha;
   }

   /** A5 125~134.8t 爆心绝对炽白针尖奇点强度（峰值锁于 129~134t 5t 绝对死寂呼吸拍）。 */
   private float pinpointSingularityStrength(float st) {
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || st < 125.0F || st > 135.2F) {
         return 0.0F;
      }
      float rise = smoothstep(125.0F, SevenStarPattern.TICK_SILENCE_START, st);
      float drop = 1.0F - smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, SevenStarPattern.TICK_FINAL_RECKONING + 1.2F, st);
      return rise * drop;
   }

   /** A5 100~134t 选择性保高光黑丝绒暗帷幕强度（129~134t 死寂拍峰值 0.92，134~141t 随超新星爆裂顺滑解封）。 */
   private float selectiveDarkVeilStrength(float st, float gAlpha) {
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || st < SevenStarPattern.TICK_CRITICAL_PINCH || st > 142.0F) {
         return 0.0F;
      }
      float pre = smoothstep(SevenStarPattern.TICK_CRITICAL_PINCH, SevenStarPattern.TICK_IMPLOSION_START, st) * 0.28F;
      float imp = smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st) * 0.64F;
      float release = 1.0F - smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, 141.5F, st);
      return Mth.clamp((pre + imp) * release * gAlpha, 0.0F, 0.94F);
   }

   /** A5 100~129t 极光帷幕剥离倒灌进度（0→1）。 */
   private float auroraInfallProgress(float st) {
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || st < SevenStarPattern.TICK_CRITICAL_PINCH) {
         return 0.0F;
      }
      return smoothstep(SevenStarPattern.TICK_CRITICAL_PINCH, SevenStarPattern.TICK_SILENCE_START, st);
   }

   /** 判断本地玩家是否为本 SA 施法者本人（调试沙盒恒视为施法者本尊以验收全通道）。 */
   private boolean isLocalCaster() {
      if (this.debugShowcase) {
         return true;
      }
      Minecraft mc = Minecraft.getInstance();
      return mc.player != null && mc.player.getId() == this.casterId;
   }

   /**
    * Step 7.4 多人联机旁观者距离衰减系数：
    * <ul>
    *   <li>施法者本尊（含调试沙盒）：恒为 {@code 1.0}；</li>
    *   <li>结界圈内旁观者（{@code <= 1.05×zoneR}）：平滑 {@code 1.0 → 0.55}；</li>
    *   <li>结界圈外至 {@code 2.4×zoneR}：三次平滑滚落至 {@code 0.0}（3D 奇观本体仍 100% 满血可见）。</li>
    * </ul>
    */
   private float spectatorProximity(Vec3 cameraPos) {
      if (this.isLocalCaster()) {
         return 1.0F;
      }
      double dist = cameraPos.distanceTo(this.groundCenter);
      double coreR = Math.max(26.0, this.zoneRadius * 1.05);
      double outerR = Math.max(84.0, this.zoneRadius * 2.4);
      if (dist <= coreR) {
         return (float)Mth.lerp(dist / coreR, 1.0, 0.55);
      }
      if (dist >= outerR) {
         return 0.0F;
      }
      float t = (float)((dist - coreR) / (outerR - coreR));
      float remain = 1.0F - t;
      return 0.55F * remain * remain * remain;
   }

   /** 判断当前本地玩家是否位于本 SA 核心静音听觉区（施法者或结界圈内 <= 1.15×zoneR 触发静音，礼仪隔离远距旁观者）。 */
   private boolean isLocalListenerInSilenceZone() {
      if (this.isLocalCaster()) {
         return true;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.player == null) {
         return false;
      }
      double maxDist = Math.max(30.0, this.zoneRadius * 1.15);
      return mc.player.position().distanceToSqr(this.groundCenter) <= maxDist * maxDist;
   }

   private Vector3f computeBlackHoleAxis(float st) {
      float precess = this.etchClock * 0.22F + this.seed01 * Mth.TWO_PI;
      return new Vector3f(
         0.28F * Mth.cos(precess),
         0.92F,
         0.26F * Mth.sin(precess)
      ).normalize();
   }

   private void advanceContinuousClocks(float partialTick) {
      float curAge = this.age(partialTick);
      if (this.lastRenderAge < 0.0F) {
         this.lastRenderAge = curAge;
         return;
      }
      float dtTicks = curAge - this.lastRenderAge;
      this.lastRenderAge = curAge;
      if (dtTicks <= 0.0F || dtTicks > 6.0F) {
         return;
      }
      float dtSec = dtTicks * 0.05F;
      float st = this.storyTick(partialTick);
      float ascentBoost = 1.0F + 2.4F * (1.0F - smoothstep(0.0F, 22.0F, st));
      float nucPulse = nucleationPulse(st);
      float bhSpinBoost = smoothstep(26.0F, 40.0F, st) * 0.55F;
      this.armillaryOuterSpinRad += dtSec * (0.48F * ascentBoost + 0.85F * nucPulse + bhSpinBoost);
      this.armillaryInnerSpinRad -= dtSec * (0.86F * ascentBoost + 1.35F * nucPulse + bhSpinBoost * 1.4F);
      this.starRingSpinRad += dtSec * (0.62F + 0.40F * nucPulse);
      this.etchClock += dtSec * (1.0F + 0.45F * nucPulse);
   }

   private void updateCameraVelocity(Vec3 camPos) {
      long now = System.nanoTime();
      if (this.prevCamPos != null && this.prevVelFrameNs != 0L) {
         double dt = (now - this.prevVelFrameNs) / 1.0E9;
         if (dt > 1.0E-4 && dt < 0.25) {
            float vx = (float)((camPos.x - this.prevCamPos.x) / dt);
            float vy = (float)((camPos.y - this.prevCamPos.y) / dt);
            float vz = (float)((camPos.z - this.prevCamPos.z) / dt);
            float blend = (float)(1.0 - Math.exp(-dt * 9.0));
            this.smoothCamVel.lerp(new Vector3f(vx, vy, vz), blend);
         } else if (dt >= 0.25) {
            this.smoothCamVel.set(0.0F, 0.0F, 0.0F);
         }
      }
      this.prevCamPos = camPos;
      this.prevVelFrameNs = now;
   }

   private void refreshCasterAnchor(@Nullable ClientLevel level, float partialTick) {
      if (level == null || this.casterId < 0) {
         return;
      }
      Entity caster = level.getEntity(this.casterId);
      if (caster == null || caster.isRemoved()) {
         return;
      }
      double cx = Mth.lerp(partialTick, caster.xo, caster.getX());
      double cy = Mth.lerp(partialTick, caster.yo, caster.getY());
      double cz = Mth.lerp(partialTick, caster.zo, caster.getZ());
      float yawRad = (float)Math.toRadians(Mth.rotLerp(partialTick, caster.yRotO, caster.getYRot()));
      Vec3 back = new Vec3(Math.sin(yawRad), 0.0, -Math.cos(yawRad));
      if (back.lengthSqr() > 1.0E-4) {
         this.cachedCasterBackDir = back.normalize();
      }
      this.cachedCasterOrigin = new Vec3(cx, cy + 1.38, cz).add(this.cachedCasterBackDir.scale(0.54));
   }

   private Vec3 armillaryWorldPos(float st) {
      if (st >= 24.0F) {
         return this.currentBlackHoleCenter(st);
      }
      float t = smoothstep(0.0F, 16.5F, st);
      float ease = quinticEase(t);
      Vec3 start = this.cachedCasterOrigin;
      Vec3 end = this.zenithSingularity;
      double x = Mth.lerp(ease, start.x, end.x);
      double y = Mth.lerp(ease, start.y, end.y);
      double z = Mth.lerp(ease, start.z, end.z);
      double spiralAmp = Math.sin(ease * Math.PI) * 1.65;
      double spiralAng = ease * Math.PI * 1.75 + this.seed01 * Math.PI * 2.0;
      x += Math.cos(spiralAng) * spiralAmp;
      z += Math.sin(spiralAng) * spiralAmp;
      double hover = Math.sin((st * 0.09) + this.seed01 * 6.283) * 0.42 * smoothstep(14.0F, 24.0F, st);
      return new Vec3(x, y + hover, z);
   }

   private static float nucleationPulse(float st) {
      if (st < 11.0F || st > 19.5F) {
         return 0.0F;
      }
      float rise = smoothstep(11.5F, 14.3F, st);
      float fall = 1.0F - smoothstep(14.5F, 18.8F, st);
      return rise * fall;
   }

   private float bubbleRadius(float st) {
      if (st < 12.0F) {
         return 0.0F;
      }
      if (st < 14.0F) {
         return Mth.lerp(smoothstep(12.0F, 14.0F, st), 0.35F, 0.92F);
      }
      float p = Mth.clamp((st - 14.0F) / 26.0F, 0.0F, 1.0F);
      float curve = 1.0F - (float)Math.pow(1.0F - p, 2.25);
      return Mth.lerp(curve, 0.92F, this.zoneRadius * 1.06F);
   }

   private float bubbleAlpha(float st, float gAlpha) {
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A5A7 || st < 11.8F || st > 49.0F) {
         return 0.0F;
      }
      float fadeIn = smoothstep(11.8F, 14.2F, st);
      float fadeOut = 1.0F - smoothstep(35.0F, 48.0F, st);
      return fadeIn * fadeOut * gAlpha;
   }

   private float redrawRadius(float st) {
      if (st < SevenStarPattern.TICK_REDRAW_START) {
         return 0.0F;
      }
      float p = Mth.clamp((st - SevenStarPattern.TICK_REDRAW_START) / 24.0F, 0.0F, 1.0F);
      float ease = p * p * (3.0F - 2.0F * p);
      return ease * Math.max(150.0F, this.zoneRadius * 2.4F);
   }

   private float redrawAlpha(float st) {
      if (st < SevenStarPattern.TICK_REDRAW_START) {
         return 0.0F;
      }
      float p = Mth.clamp((st - SevenStarPattern.TICK_REDRAW_START) / 24.0F, 0.0F, 1.0F);
      return smoothstep(0.0F, 0.14F, p) * (1.0F - smoothstep(0.84F, 1.0F, p));
   }

   private float starIgnite(float st, int idx) {
      float start = 3.8F + idx * 1.95F;
      return smoothstep(start, start + 4.4F, st);
   }

   private float starWavePulse(float st, int idx) {
      if (st < SevenStarPattern.TICK_VOLLEY_START - 6.0F || st > SevenStarPattern.TICK_VOLLEY_END_EXCLUSIVE + 8.0F) {
         return 0.0F;
      }
      float best = 0.0F;
      for (int round = 0; round < 2; round++) {
         int wave = round * STAR_COUNT + idx;
         float peakTick = SevenStarPattern.TICK_VOLLEY_START + wave * SevenStarPattern.TICK_VOLLEY_STEP;
         float dt = st - peakTick;
         if (dt >= -5.5F && dt <= 6.5F) {
            float p = dt < 0.0F
               ? smoothstep(-5.5F, 0.0F, dt)
               : (1.0F - smoothstep(0.0F, 6.5F, dt));
            best = Math.max(best, p);
         }
      }
      return best;
   }

   /** 刷新本帧全部 14 发星矢动画状态并按需构建 3 桶 VBO（同帧只评估与计数一次，三通道复用零重复开销）。 */
   private void syncSpearsAndBuild(FxFrame frame) {
      int seq = StellarisManager.renderFrameSeq();
      if (this.spearsBuiltFrameSeq == seq) {
         return;
      }
      this.spearsBuiltFrameSeq = seq;
      beginTelemetryFrameIfNeeded();
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      int activeCount = 0;
      for (int w = 0; w < VOLLEY_WAVES; w++) {
         float impactTick = SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP;
         StarSpearMeshBuilder.SpearSnapshot snap = this.spearSnapshots.get(w);
         snap.relTick = st - impactTick;
         snap.globalAlpha = gAlpha;
         if (StarSpearMeshBuilder.evaluateSnapshot(snap)) {
            activeCount++;
         }
      }
      lastActiveSpears += activeCount;
      this.spearBuilder.ensureBuiltForFrame(seq, frame, this.spearSnapshots);
   }

   /** 为第 {@code w} 波与其前一发星矢间编织模式 D 立体星海光幕尾迹（半厚克制不挡黑洞）。 */
   private void weaveModeDVeilForWave(int w) {
      if (w <= 0 || this.veilsReleased || this.isCancelling()) {
         return;
      }
      // 取星矢轨迹中上段 12%..86% 编织优雅空中银河光幕垂帘，既具宏伟空间感又不遮蔽地面与天顶黑洞核
      List<Vec3> railA = buildSpearVeilRail(this.waveLaunchSky[w - 1], this.waveImpactGround[w - 1]);
      List<Vec3> railB = buildSpearVeilRail(this.waveLaunchSky[w], this.waveImpactGround[w]);
      float durationSec = (this.showcaseMode == ShowcaseMode.LIVE) ? 1.55F : 2.65F;
      int id = StarSeaVeilManager.INSTANCE.registerCustomVeil(
         StarSeaVeilManager.VeilMode.SEVEN_STAR_TRAIL,
         railA,
         railB,
         0.26F,
         durationSec,
         0.72F,
         1.45F,
         true
      );
      if (id > 0) {
         this.managedVeilIds.add(id);
         int dynamicCap = SkyRenderBudget.current().concurrentLoad() > 1.8F ? 2 : MAX_MANAGED_VEILS;
         while (this.managedVeilIds.size() > dynamicCap) {
            int oldest = this.managedVeilIds.remove(0);
            StarSeaVeilManager.INSTANCE.fadeOutCustomVeil(oldest, 0.35F);
         }
      }
   }

   private static List<Vec3> buildSpearVeilRail(Vec3 skyLaunch, Vec3 groundImpact) {
      List<Vec3> pts = new ArrayList<>(5);
      for (int i = 0; i < 5; i++) {
         float t = Mth.lerp(i / 4.0F, 0.14F, 0.86F);
         pts.add(skyLaunch.lerp(groundImpact, t));
      }
      return pts;
   }

   /** 星矢命中瞬间向 64 节点开普勒倒灌星链池注入 5 枚向黑洞螺旋升腾的星核节点。 */
   private void injectStarlinkSiphonNodes(int waveIdx, Vec3 impactPos) {
      Vec3 offset = impactPos.subtract(this.groundCenter);
      float baseAngle = (float)Math.atan2(offset.z, offset.x);
      float baseRad = (float)Math.max(3.5, Math.hypot(offset.x, offset.z));
      float maxLife = (this.showcaseMode == ShowcaseMode.LIVE) ? 46.0F : 76.0F;

      for (int k = 0; k < 5; k++) {
         int slot;
         if (this.slCount < STARLINK_CAPACITY) {
            slot = this.slCount++;
         } else {
            // 回收年龄最大的旧节点
            slot = 0;
            float oldestFrac = -1.0F;
            for (int i = 0; i < STARLINK_CAPACITY; i++) {
               float f = this.slAge[i] / Math.max(1.0F, this.slMaxAge[i]);
               if (f > oldestFrac) {
                  oldestFrac = f;
                  slot = i;
               }
            }
         }
         float h1 = hash01(this.seed + waveIdx * 71L, k * 11 + 3);
         float h2 = hash01(this.seed + waveIdx * 97L, k * 17 + 9);
         this.slAngle[slot] = baseAngle + (h1 - 0.5F) * 0.55F;
         this.slRadius[slot] = baseRad * (0.78F + 0.32F * h2);
         this.slStartY[slot] = (float)(impactPos.y + 0.8 + h1 * 3.5);
         this.slAge[slot] = 0.0F;
         this.slMaxAge[slot] = maxLife * (0.78F + 0.36F * h2);
         this.slSeed[slot] = hash01(this.seed + waveIdx * 131L, k * 29);
         this.slAlpha[slot] = 0.0F;
         this.slX[slot] = impactPos.x;
         this.slY[slot] = this.slStartY[slot];
         this.slZ[slot] = impactPos.z;
      }
   }

   /** 每客户端 tick 推进 64 节点开普勒漏斗向天顶黑洞视界螺旋倒灌。 */
   private void tickStarlinkNodes(float st) {
      if (this.slCount <= 0) {
         return;
      }
      Vec3 bhCenter = this.currentBlackHoleCenter(st);
      // 半径随高度收拢至黑洞吸积外环下方（绝不乱穿黑洞正中央与天顶主法阵脸面）
      float bhR = Math.max(3.8F, this.currentBlackHoleRadius(Math.max(st, 36.0F)));
      float targetR = Math.max(9.0F, bhR * 1.95F);
      double targetY = Math.max(this.groundCenter.y + 8.0, bhCenter.y - bhR * 1.45);
      int i = 0;
      while (i < this.slCount) {
         this.slAge[i] += 1.0F;
         if (this.slAge[i] >= this.slMaxAge[i]) {
            int last = --this.slCount;
            if (i < last) {
               this.slX[i] = this.slX[last];
               this.slY[i] = this.slY[last];
               this.slZ[i] = this.slZ[last];
               this.slAngle[i] = this.slAngle[last];
               this.slRadius[i] = this.slRadius[last];
               this.slStartY[i] = this.slStartY[last];
               this.slAge[i] = this.slAge[last];
               this.slMaxAge[i] = this.slMaxAge[last];
               this.slSeed[i] = this.slSeed[last];
               this.slAlpha[i] = this.slAlpha[last];
            }
            continue;
         }
         float u = Mth.clamp(this.slAge[i] / Math.max(1.0F, this.slMaxAge[i]), 0.0F, 1.0F);
         // 半径向吸积外环优雅收拢，角速度随高度温和提速
         float curR = Mth.lerp(u * u, Math.max(this.slRadius[i], targetR), targetR);
         this.slAngle[i] += (0.040F + 0.11F * u) * (0.85F + 0.3F * this.slSeed[i]);
         double curY = Mth.lerp(smoothstep(0.0F, 1.0F, u), this.slStartY[i], targetY);
         this.slX[i] = bhCenter.x + Math.cos(this.slAngle[i]) * curR;
         this.slY[i] = curY + Math.sin(this.slAngle[i] * 2.0F) * (1.1F * (1.0F - u));
         this.slZ[i] = bhCenter.z + Math.sin(this.slAngle[i]) * curR;
         this.slAlpha[i] = smoothstep(0.0F, 0.14F, u) * (1.0F - smoothstep(0.72F, 1.0F, u));
         i++;
      }
   }

   @Override
   public void tick(ClientLevel level) {
      float st = this.storyTick(0.0F);
      float gAlpha = this.globalAlpha(0.0F);
      if (activeInstances <= 1) {
         lastActLabel = this.isCancelling() ? ("CANCEL:" + actLabelFor(st)) : actLabelFor(st);
         lastEnvTag = this.environmentKind.tag;
         lastClearanceMeters = this.ceilingClearance;
         lastObserverRole = this.isLocalCaster() ? "CASTER" : "SPEC";
      }

      // 1. Step 7.4 全环境云层与永昼退让礼仪：
      //    - 主世界露天且处于 A1~A7 重绘波完成前（st < 166t）且在观景区内：隐藏原版平直方云并同步退让 gamma=15 永昼；
      //    - 洞穴/下界/末地无主世界云层：仅对施法者与圈内旁观者退让永昼，避免 gamma=15 洗平深空对比度；A7 166t 后平滑放回原版白云。
      if (!this.isCancelling() && gAlpha > 0.05F && st < SevenStarPattern.TICK_REDRAW_START + 6.0F) {
         Minecraft mc = Minecraft.getInstance();
         boolean inViewZone = this.isLocalCaster()
            || (mc.player != null && mc.player.position().distanceToSqr(this.groundCenter) <= Math.pow(Math.max(84.0, this.zoneRadius * 2.4), 2.0));
         if (inViewZone) {
            if (this.environmentKind == EnvironmentKind.OVERWORLD_OPEN) {
               StellarisCloudSuppression.requestSuppress(4);
            } else {
               ClientBladeVision.suppressFullbrightForTicks(4);
            }
         }
      }

      // 2. 联动无尽星空动态相变（A3~A4 全程推高至 0.96~1.0）与常驻浑天仪翼展超频
      float nuc = nucleationPulse(st);
      float bhSurge = smoothstep(26.0F, 36.0F, st);
      if (!this.isCancelling() && gAlpha > 0.10F && st < SevenStarPattern.TICK_REDRAW_START) {
         StellarisPhaseState.triggerExternalSurge(Math.max(0.80F + 0.20F * nuc, 0.96F * bhSurge), 0.35F);
         if (this.casterId >= 0) {
            StellarisPresenceController.INSTANCE.applySkillOverride(
               this.casterId,
               0.90F + 0.10F * Math.max(nuc, bhSurge),
               2.8F + 1.4F * nuc + 0.8F * bhSurge,
               0.88F + 0.12F * Math.max(nuc, bhSurge),
               0.40F
            );
         }
      }

      // 3. A1 期间持续刷新施法者位置
      if (st < 19.0F && !this.isCancelling()) {
         this.refreshCasterAnchor(level, 0.0F);
      }

      // 4. A4 14 波事件触发：模式 D 星海光幕编织 + 贯地星链节点注入 + 调试空间音效（FAST_A1A2 / FAST_A5A7 专项场跳过）
      if (!this.isCancelling() && gAlpha > 0.05F
         && this.showcaseMode != ShowcaseMode.FAST_A5A7
         && this.showcaseMode != ShowcaseMode.FAST_A1A2) {
         for (int w = 0; w < VOLLEY_WAVES; w++) {
            float impactTick = SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP;
            if (!this.waveLaunched[w] && st >= impactTick - 2.2F) {
               this.waveLaunched[w] = true;
               this.weaveModeDVeilForWave(w);
            }
            if (!this.waveImpacted[w] && st >= impactTick) {
               this.waveImpacted[w] = true;
               Vec3 imp = this.waveImpactGround[w];
               this.injectStarlinkSiphonNodes(w, imp);
               this.burstSpearImpactSparks(imp, StellarisManager.particles(), gAlpha);
               if (this.debugShowcase) {
                  level.playLocalSound(
                     imp.x, imp.y + 1.5, imp.z,
                     SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS,
                     0.64F, 0.84F + (w % 7) * 0.065F, false
                  );
                  level.playLocalSound(
                     imp.x, imp.y + 1.5, imp.z,
                     SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS,
                     0.46F, 1.32F + (w / 7) * 0.18F, false
                  );
               }
            }
         }
      }

      // 5. 推进开普勒星链倒灌节点；A5 124t 内爆触发星海光幕高频剪切坍缩波，A7 兜底淡出
      this.tickStarlinkNodes(st);
      if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2
         && !this.isCancelling() && st >= SevenStarPattern.TICK_IMPLOSION_START) {
         this.triggerCollapseOnManagedVeils();
      }
      if (st >= SevenStarPattern.TICK_REDRAW_START - 2.0F) {
         this.releaseManagedVeils(0.55F);
      }

      // 5b. Step 7.3/7.4 A5 5t 绝对死寂呼吸拍（127.6~133.2t 按拍持续续期，133.2t 提前恢复防误吞 134t 终幕音爆）
      if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2 && !this.isCancelling()) {
         if (st >= SevenStarPattern.TICK_SILENCE_START - 1.4F && st < SevenStarPattern.TICK_FINAL_RECKONING - 0.8F) {
            if (!this.silenceTriggered) {
               this.silenceTriggered = true;
               this.silenceOwnedByThis = this.isLocalListenerInSilenceZone();
            }
            if (this.silenceOwnedByThis && !this.silenceRestored) {
               AudioSilencer.requestSilence(2);
            }
         }
         if (this.silenceOwnedByThis && !this.silenceRestored && st >= SevenStarPattern.TICK_FINAL_RECKONING - 0.8F) {
            this.restoreSilenceIfOwned();
         }
         lastSilenced = AudioSilencer.isSilenced();

         // 5c. 130t 静默 3D 活体预抓拍（实战由 onSustainedUpdate 触发并在此兜底；调试场自动抓拍附近活体或生成 6 座多体型代理体）
         if (!this.victimsCaptured && st >= SevenStarPattern.TICK_SHATTER_PRECAPTURE) {
            if (this.debugShowcase) {
               this.captureShowcaseVictims(level);
            } else if (this.precapturedVictimIds.length > 0) {
               this.captureVictimsFromServerSnapshot(level);
            }
         }

         // 5d. 134.0t 超新星终幕瞬间单次喷发爆心万级星流与晶化目标零重力冰晶
         if (!this.climaxSparksBurst && st >= SevenStarPattern.TICK_FINAL_RECKONING) {
            this.climaxSparksBurst = true;
            this.burstClimaxSupernovaParticles(StellarisManager.particles(), gAlpha);
         }
      }

      // 6. 调试沙盒空间声景提示（与服务端 VacuumDecayCollapseLogic 7 幕声谱 100% 同源对齐）
      if (this.debugShowcase && !this.isCancelling()) {
         boolean playIntroCues = this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A5A7;
         if (!this.playedA1Cue && st >= 0.5F && playIntroCues) {
            this.playedA1Cue = true;
            level.playLocalSound(
               this.groundCenter.x, this.groundCenter.y + 4.0, this.groundCenter.z,
               SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.85F, 0.58F, false
            );
            level.playLocalSound(
               this.groundCenter.x, this.groundCenter.y + 2.0, this.groundCenter.z,
               SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.80F, 0.38F, false
            );
         }
         if (!this.playedA2NucleationCue && st >= 12.0F && playIntroCues) {
            this.playedA2NucleationCue = true;
            level.playLocalSound(
               this.groundCenter.x, this.groundCenter.y + 2.5, this.groundCenter.z,
               SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.92F, 1.48F, false
            );
         }
         if (!this.playedA2BurstCue && st >= 14.2F && playIntroCues) {
            this.playedA2BurstCue = true;
            level.playLocalSound(
               this.groundCenter.x, this.groundCenter.y + 2.5, this.groundCenter.z,
               SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.58F, 0.56F, false
            );
         }
         if (!this.playedA3BlackHoleCue && st >= 27.8F && this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_A1A2) {
            this.playedA3BlackHoleCue = true;
            level.playLocalSound(
               this.zenithSingularity.x, this.zenithSingularity.y, this.zenithSingularity.z,
               SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 0.78F, 0.50F, false
            );
            level.playLocalSound(
               this.zenithSingularity.x, this.zenithSingularity.y, this.zenithSingularity.z,
               SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.65F, 0.65F, false
            );
         }
         if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2) {
            if (!this.playedA5PlungeCue && st >= SevenStarPattern.TICK_CRITICAL_PINCH) {
               this.playedA5PlungeCue = true;
               level.playLocalSound(
                  this.groundCenter.x, this.groundCenter.y + 6.0, this.groundCenter.z,
                  SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.85F, 0.52F, false
               );
            }
            if (!this.playedA5ImpactCue && st >= SevenStarPattern.TICK_PLUNGE_IMPACT) {
               this.playedA5ImpactCue = true;
               level.playLocalSound(
                  this.groundCenter.x, this.groundCenter.y + 2.0, this.groundCenter.z,
                  SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.02F, 0.44F, false
               );
            }
            if (!this.playedA5ImplodeCue && st >= SevenStarPattern.TICK_IMPLOSION_START) {
               this.playedA5ImplodeCue = true;
               level.playLocalSound(
                  this.groundCenter.x, this.groundCenter.y + 2.4, this.groundCenter.z,
                  SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.88F, 0.45F, false
               );
               level.playLocalSound(
                  this.groundCenter.x, this.groundCenter.y + 2.4, this.groundCenter.z,
                  SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.72F, 0.52F, false
               );
            }
            if (!this.playedA6ClimaxCue && st >= SevenStarPattern.TICK_FINAL_RECKONING) {
               this.playedA6ClimaxCue = true;
               this.restoreSilenceIfOwned();
               level.playLocalSound(
                  this.groundCenter.x, this.groundCenter.y + 2.5, this.groundCenter.z,
                  SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 1.18F, 0.42F, false
               );
               level.playLocalSound(
                  this.groundCenter.x, this.groundCenter.y + 2.5, this.groundCenter.z,
                  SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.12F, 0.38F, false
               );
               level.playLocalSound(
                  this.groundCenter.x, this.groundCenter.y + 2.0, this.groundCenter.z,
                  SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.90F, 0.62F, false
               );
            }
         }
         if (!this.playedA7RedrawCue && st >= SevenStarPattern.TICK_REDRAW_START) {
            this.playedA7RedrawCue = true;
            level.playLocalSound(
               this.groundCenter.x, this.groundCenter.y + 3.0, this.groundCenter.z,
               SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.88F, 1.15F, false
            );
            level.playLocalSound(
               this.groundCenter.x, this.groundCenter.y + 3.0, this.groundCenter.z,
               SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.58F, 1.28F, false
            );
         }
      }
   }

   /** A6 134t 超新星大爆裂瞬间：自爆心与全部预抓拍目标爆出高速流速星流与零重力升华冰晶星骸。 */
   private void burstClimaxSupernovaParticles(StellarisParticles particles, float gAlpha) {
      float rateScale = SkyRenderBudget.current().particleRateScale();
      float phase = StellarisPhaseState.bladePhase();
      int cCyan = blendRgb(COL_CYAN, COL_MAGENTA, phase * 0.48F);
      int cGold = blendRgb(COL_GOLD, COL_WHITE, 0.35F);
      Vec3 core = this.groundCenter.add(0.0, 2.5, 0.0);

      // 1. 爆心半球高速超新星星流爆发（最多 ~220 枚高速流线 + 星核）
      int radialCount = Math.max(48, Math.round(210 * rateScale));
      for (int i = 0; i < radialCount; i++) {
         double theta = hash01(this.seed + 7100L, i * 11) * Math.PI * 2.0;
         double elev = Math.pow(hash01(this.seed + 7300L, i * 17 + 3), 1.35) * (Math.PI * 0.48);
         double dx = Math.cos(elev) * Math.cos(theta);
         double dy = Math.sin(elev);
         double dz = Math.cos(elev) * Math.sin(theta);
         float speed = 0.55F + hash01(this.seed + 7700L, i * 23) * 1.65F;
         boolean streak = (i % 4) != 0;
         int rgb = (i % 5 == 0) ? COL_WHITE : ((i % 3 == 0) ? cGold : ((i % 2 == 0) ? cCyan : COL_VIOLET));
         particles.spawn(
            core.x + dx * 1.2, core.y + dy * 1.0, core.z + dz * 1.2,
            (float)(dx * speed), (float)(dy * speed * 0.85 + 0.12), (float)(dz * speed),
            core.x, core.y + 16.0, core.z,
            0.0F, 1.0F, 0.0F, 0.35F,
            streak ? 0.095F : 0.125F,
            streak ? 3.2F : 0.35F,
            rgb,
            (streak ? 4.4F : 3.6F) * gAlpha,
            34 + (i % 24),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            streak ? StellarisParticles.Shape.VELOCITY_STREAK : StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }

      // 2. 每名预抓拍晶化目标周围爆出零重力上升冰蓝/星白晶骸
      int perVictim = Math.max(6, Math.round(18 * rateScale));
      for (int v = 0; v < this.capturedVictims.size(); v++) {
         CapturedVictim cv = this.capturedVictims.get(v);
         Vec3 vc = cv.feetWorld.add(0.0, cv.mesh.height * 0.55, 0.0);
         for (int k = 0; k < perVictim; k++) {
            double ang = (Math.PI * 2.0 * k / perVictim) + hash01(this.seed + v * 97L, k * 7) * 0.5;
            double rad = 0.25 + hash01(this.seed + v * 131L, k * 13) * Math.max(0.65, cv.mesh.width * 0.9);
            float spd = 0.08F + hash01(this.seed + v * 173L, k * 19) * 0.22F;
            particles.spawn(
               vc.x + Math.cos(ang) * rad,
               vc.y + (hash01(this.seed + v * 41L, k * 5) - 0.4) * cv.mesh.height * 0.7,
               vc.z + Math.sin(ang) * rad,
               (float)(Math.cos(ang) * spd), 0.12F + hash01(this.seed + v * 61L, k * 3) * 0.22F, (float)(Math.sin(ang) * spd),
               vc.x, vc.y + 12.0, vc.z,
               0.0F, 1.0F, 0.0F, 0.28F,
               0.072F + (k % 3) * 0.022F,
               0.25F,
               (k % 3 == 0) ? COL_WHITE : ((k % 2 == 0) ? COL_CYAN : COL_BLUE),
               3.4F * gAlpha,
               40 + (k % 22),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               (k % 2 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE
            );
         }
      }
   }

   private void burstSpearImpactSparks(Vec3 impactPos, StellarisParticles particles, float gAlpha) {
      float rateScale = SkyRenderBudget.current().particleRateScale();
      int count = Math.max(8, Math.round(28 * rateScale));
      float phase = StellarisPhaseState.bladePhase();
      int cA = blendRgb(COL_CYAN, COL_MAGENTA, phase * 0.60F);
      int cB = blendRgb(COL_GOLD, COL_WHITE, 0.45F);
      Vec3 bhCenter = this.zenithSingularity;

      for (int i = 0; i < count; i++) {
         double ang = (Math.PI * 2.0 * i / count) + hash01(this.seed + this.age * 17L, i) * 0.35;
         float speed = 0.22F + hash01(this.seed + this.age * 31L, i + 7) * 0.46F;
         float vy = 0.16F + hash01(this.seed + this.age * 53L, i + 13) * 0.42F;
         boolean streak = (i % 3) != 0;
         particles.spawn(
            impactPos.x + Math.cos(ang) * 0.65,
            impactPos.y + 0.45,
            impactPos.z + Math.sin(ang) * 0.65,
            (float)(Math.cos(ang) * speed), vy, (float)(Math.sin(ang) * speed),
            bhCenter.x, bhCenter.y, bhCenter.z,
            0.0F, 1.0F, 0.0F, 0.55F,
            streak ? 0.068F : 0.092F,
            streak ? 2.4F : 0.2F,
            (i % 4 == 0) ? COL_WHITE : ((i % 2 == 0) ? cA : cB),
            (streak ? 3.8F : 2.9F) * gAlpha,
            24 + (i % 16),
            (i % 2 == 0) ? StellarisParticles.Operator.KEPLER_VORTEX : StellarisParticles.Operator.ZERO_G_DRIFT,
            streak ? StellarisParticles.Shape.VELOCITY_STREAK : StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   @Override
   public void tickFallback(ClientLevel level) {
      float st = this.storyTick(0.0F);
      float gAlpha = this.globalAlpha(0.0F);
      if (gAlpha <= 0.05F) {
         return;
      }
      float r = st < 14.0F
         ? Mth.lerp(smoothstep(0.0F, 14.0F, st), 2.0F, this.zoneRadius)
         : this.bubbleRadius(st);
      if (r > 1.0F && st < 46.0F) {
         for (int k = 0; k < 14; k++) {
            double ang = (this.age * 0.17) + k * (Math.PI * 2.0 / 14.0);
            double px = this.groundCenter.x + Math.cos(ang) * r;
            double pz = this.groundCenter.z + Math.sin(ang) * r;
            level.addParticle(ParticleTypes.END_ROD, px, this.groundCenter.y + 0.6, pz, 0.0, 0.08, 0.0);
         }
      }
      for (int i = 0; i < STAR_COUNT; i++) {
         if (this.starIgnite(st, i) > 0.3F && ((this.age + i) % 3 == 0)) {
            Vec3 p = this.starGroundPos[i];
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, p.x, p.y + 1.2, p.z, 0.0, 0.14, 0.0);
         }
      }
      if (st >= 42.0F && st <= 104.0F && (this.age % 2 == 0)) {
         for (int w = 0; w < VOLLEY_WAVES; w++) {
            float dt = st - (SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP);
            if (dt >= -2.0F && dt <= 6.0F) {
               Vec3 p = this.waveImpactGround[w];
               level.addParticle(ParticleTypes.FLASH, p.x, p.y + 0.8, p.z, 0.0, 0.0, 0.0);
            }
         }
      }
   }

   @Override
   @Nullable
   public StellarisWorldCapture.Request worldCaptureRequest(FxFrame frame, StellarisQuality.Spec quality) {
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (this.showcaseMode == ShowcaseMode.FAST_A1A2) {
         return null;
      }
      // Step 8 过场全屏覆盖期：20~58t 彻底跳过捕获取得零开销，58t 起提前预热 6 面立方图集确保 68t 喷流俯冲落回实景 A3 第一帧无黑屏！
      if (this.isCinematicFullySuppressed() && st < 58.0F) {
         return null;
      }
      // 提前 3t 预热三轨世界捕获；A5 坠地全程实时追随黑洞中心，129t 内爆收束后停止捕获零开销
      boolean expired = (this.showcaseMode == ShowcaseMode.FAST_A3A4)
         ? (st >= SevenStarPattern.DEFAULT_DURATION - 4.0F)
         : (st >= SevenStarPattern.TICK_SILENCE_START + 0.5F);
      if (gAlpha <= 0.01F || st < 23.0F || expired) {
         return null;
      }
      float bhR = Math.max(2.0F, this.currentBlackHoleRadius(Math.min(Math.max(st, 36.0F), 123.0F)));
      float capR = Math.min((float)quality.captureRadius(), Math.max(58.0F, bhR * 22.0F));
      return new StellarisWorldCapture.Request(this.currentBlackHoleCenter(st), capR, quality.captureEntities());
   }

   @Override
   public void collectSkyRequests(FxFrame frame, StellarisQuality.Spec quality, StellarisSkyRequest out) {
      beginTelemetryFrameIfNeeded();
      float st = this.storyTick(frame.partialTick);
      this.recordPrimaryFocusTelemetry(frame.camera, st);
      if (this.isCinematicFullySuppressed()) {
         return;
      }
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.004F) {
         return;
      }

      float redrawR = this.redrawRadius(st);
      float redrawFeather = Math.max(10.0F, this.zoneRadius * 0.35F);
      float openProg = smoothstep(0.0F, 18.0F, st);
      float nightBlend = smoothstep(1.2F, 15.5F, st);
      float starReveal = smoothstep(3.8F, 20.0F, st);
      float nuc = nucleationPulse(st);
      float bhBirthPulse = (st >= 26.0F && st <= 38.0F) ? (float)Math.exp(-Math.pow((st - 29.0F) / 3.4F, 2.0)) : 0.0F;
      float surge = Mth.clamp(
         0.35F * (1.0F - smoothstep(6.0F, 22.0F, st)) + 0.95F * nuc + 0.65F * bhBirthPulse + 0.24F * smoothstep(42.0F, 56.0F, st),
         0.0F, 1.0F
      );

      for (int i = 0; i < STAR_COUNT; i++) {
         float ig = this.starIgnite(st, i);
         float wp = this.starWavePulse(st, i);
         this.starIgniteScratch[i] = Mth.clamp(ig + 0.40F * wp, 0.0F, 1.0F);
      }

      // Step 7.4 全环境云层门控：仅主世界露天启用体积云洞（或解析云洞回退）；末地与下界走 deepSpaceVoid 纯深空模式不叠主世界云
      boolean allowOverworldClouds = (this.environmentKind == EnvironmentKind.OVERWORLD_OPEN);
      boolean deepSpaceVoid = (this.environmentKind == EnvironmentKind.END_VOID || this.environmentKind == EnvironmentKind.NETHER_CAVERN);
      boolean cloudPassAllowed = allowOverworldClouds && StellarisPipeline.INSTANCE.cloudHoleAllowed(quality);
      boolean analyticalCloudFallback = allowOverworldClouds && !cloudPassAllowed;

      // 1. 360° 全天立体体积星海穹顶
      CelestialNebulaDomePass.FullDomeDesc dome = new CelestialNebulaDomePass.FullDomeDesc(
         this.currentBlackHoleCenter(st),
         Math.max(125.0F, this.zoneRadius * 3.4F),
         gAlpha * smoothstep(0.0F, 2.5F, st),
         openProg,
         surge,
         this.seed01,
         nightBlend,
         starReveal,
         redrawR,
         redrawFeather,
         this.starSkyDirs,
         Arrays.copyOf(this.starIgniteScratch, STAR_COUNT),
         analyticalCloudFallback,
         deepSpaceVoid
      );
      out.submitFullDome(dome, frame.camera, this.isCancelling());

      // 2. 球壳双尺度 3 八度 Beer-Powder 体积云洞
      if (cloudPassAllowed && st >= 13.0F) {
         float holeOpen = smoothstep(13.8F, 38.0F, st);
         float targetHoleR = Math.max(58.0F, this.zoneRadius * 1.18F);
         float wallOuterR = targetHoleR + Math.max(56.0F, this.zoneRadius * 1.20F);
         float cloudBaseRelY = Math.max(48.0F, (float)(this.zenithSingularity.y - this.groundCenter.y) + 14.0F);
         float cloudAlpha = gAlpha * smoothstep(13.0F, 19.5F, st);
         int lightRgb = blendRgb(COL_CYAN, COL_MAGENTA, StellarisPhaseState.bladePhase() * 0.72F);
         lightRgb = blendRgb(lightRgb, COL_GOLD, bhBirthPulse * 0.45F);
         lightRgb = blendRgb(lightRgb, COL_WHITE, nuc * 0.55F);

         StellarisCloudHolePass.CloudHoleDesc hole = new StellarisCloudHolePass.CloudHoleDesc(
            this.groundCenter,
            targetHoleR,
            wallOuterR,
            cloudBaseRelY,
            26.0F,
            holeOpen,
            0.90F + 0.35F * Math.max(nuc, bhBirthPulse),
            cloudAlpha,
            this.currentBlackHoleCenter(st),
            lightRgb,
            1.55F + 1.15F * Math.max(nuc, bhBirthPulse),
            this.seed01,
            redrawR,
            redrawFeather
         );
         out.submitCloudHole(hole, frame.camera, this.isCancelling());
      }
   }

   @Override
   public void collectReliefArrays(FxFrame frame, StellarisQuality.Spec quality, List<StellarisReliefArray> out) {
      if (this.isCinematicFullySuppressed() || out.size() >= StellarisReliefArray.MAX_ARRAYS) {
         return;
      }
      this.advanceContinuousClocks(frame.partialTick);
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.005F) {
         return;
      }
      if (st < 19.0F && !this.isCancelling()) {
         this.refreshCasterAnchor(Minecraft.getInstance().level, frame.partialTick);
      }

      float phase = StellarisPhaseState.bladePhase();
      float nuc = nucleationPulse(st);
      float redrawFade = 1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.TICK_REDRAW_START + 16.0F, st);
      // A5 124~129t 重力极速内爆：天顶星盘与 7 座贴地星座环同步向爆心捏缩淡出，为 5t 绝对死寂与超新星留白
      float implosionShrink = (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2)
         ? 0.0F
         : smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st);
      float implosionRemain = 1.0F - implosionShrink;
      if (implosionRemain <= 0.005F) {
         return;
      }

      // Slot 0：A1 升空天顶浑天仪 → A3 黑洞诞生时保持绝对水平正圆并外扩至吸积盘外围、中心平滑掏空 → A5 随黑洞下坠收束内爆
      float ascentT = quinticEase(smoothstep(0.0F, 16.5F, st));
      float bhEmbraceT = (this.showcaseMode == ShowcaseMode.FAST_A1A2) ? 0.0F : smoothstep(25.0F, 37.0F, st);
      float targetGrandR = Mth.clamp(17.5F * this.visualScale, 13.0F, 22.0F);
      float bhR = Math.max(1.2F, this.currentBlackHoleRadius(Math.min(Math.max(st, 37.0F), 115.0F)));
      float bhRingR = Math.max(22.5F, bhR * 4.65F);
      if (this.enclosedSpace) {
         targetGrandR = Math.min(targetGrandR, Mth.clamp(this.ceilingClearance * 0.36F, 2.8F, 14.0F));
         bhRingR = Math.min(bhRingR, Mth.clamp(this.ceilingClearance * 0.52F, 3.4F, 22.5F));
      }
      float plungeCompress = (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2)
         ? 0.0F
         : smoothstep(SevenStarPattern.TICK_PLUNGE_START, SevenStarPattern.TICK_PLUNGE_IMPACT, st);
      float armillaryR = Mth.lerp(bhEmbraceT, Mth.lerp(ascentT, 1.85F, targetGrandR), bhRingR)
         * Mth.lerp(plungeCompress, 1.0F, 0.72F)
         * Mth.lerp(implosionShrink * implosionShrink, 1.0F, 0.08F);
      // A3 时略置于黑洞中心上方 +0.45*bhR；洞穴/下界严格钳制高度在顶岩下方，绝不穿透洞顶！
      Vec3 rawArmPos = this.armillaryWorldPos(st).add(0.0, bhR * 0.45 * bhEmbraceT * (1.0F - plungeCompress * 0.8F), 0.0);
      Vec3 armillaryPos = this.enclosedSpace
         ? new Vec3(rawArmPos.x, Math.min(rawArmPos.y, this.groundCenter.y + Math.max(3.2, this.ceilingClearance - 1.2)), rawArmPos.z)
         : rawArmPos;

      // 仅在升空离体首 12t 带轻微优雅抬头角，就位天顶后全程严格水平 (0, 1, 0)，抬头仰望永远是端正威严的正圆！
      float ascentTilt = (1.0F - ascentT) * 0.18F;
      float tiltYaw = this.armillaryOuterSpinRad * 0.22F;
      Vector3f armillaryNormal = (ascentTilt > 0.002F)
         ? new Vector3f(Mth.cos(tiltYaw) * ascentTilt, 1.0F, Mth.sin(tiltYaw) * ascentTilt).normalize()
         : new Vector3f(0.0F, 1.0F, 0.0F);

      // 高对比天文星金 × 深邃切伦科夫青（相变仅低占比缀深电紫，彻底告别发灰浅粉白）
      int armillaryRgb = blendRgb(COL_GOLD, COL_CYAN, 0.34F + 0.14F * bhEmbraceT);
      armillaryRgb = blendRgb(armillaryRgb, COL_VIOLET, phase * 0.22F);
      armillaryRgb = blendRgb(armillaryRgb, COL_WHITE, nuc * 0.28F + implosionShrink * 0.45F);

      float grandReveal = smoothstep(0.0F, 9.0F, st) * redrawFade;
      float grandOpacity = gAlpha * smoothstep(0.0F, 3.0F, st) * redrawFade * implosionRemain;
      float innerClear = (this.showcaseMode == ShowcaseMode.FAST_A1A2)
         ? 0.0F
         : (smoothstep(25.5F, 35.5F, st) * 0.68F * (1.0F - implosionShrink * 0.5F));
      float tubeScale = Mth.lerp(bhEmbraceT, Mth.lerp(ascentT, 0.78F, 1.05F), 0.88F);
      if (grandOpacity > 0.008F && armillaryR > 0.55F) {
         out.add(new StellarisReliefArray(
            armillaryPos,
            armillaryNormal,
            armillaryR,
            this.armillaryOuterSpinRad,
            this.armillaryInnerSpinRad,
            tubeScale,
            grandReveal,
            (1.22F + 0.55F * nuc + 0.22F * bhEmbraceT + 0.65F * implosionShrink) * gAlpha,
            armillaryRgb,
            StellarisReliefArray.VARIANT_GRAND_ARMILLARY,
            grandOpacity,
            innerClear
         ));
      }

      // Slots 1..7：7 座贴地星座锚点 3D 物理圆管浮雕环；Step 7.4 多 SA 并发时每座礼让为最多 3 座精选环，确保每座 SA 均保住标志性天顶主法阵！
      int maxStarRings = activeInstances >= 2 ? 3 : STAR_COUNT;
      int addedRings = 0;
      Vec3 crushCore = this.groundCenter.add(0.0, 2.5, 0.0);
      for (int i = 0; i < STAR_COUNT && addedRings < maxStarRings && out.size() < StellarisReliefArray.MAX_ARRAYS; i++) {
         if (activeInstances >= 2 && (i % 2 != 0)) {
            continue;
         }
         float ig = this.starIgnite(st, i);
         if (ig <= 0.01F) {
            continue;
         }
         float wp = this.starWavePulse(st, i);
         float ringOpacity = ig * gAlpha * redrawFade * implosionRemain;
         if (ringOpacity <= 0.01F) {
            continue;
         }
         Vec3 base = this.starGroundPos[i];
         double floatH = 1.35 + 0.35 * (i % 2) + Math.sin(this.etchClock * 2.2 + i * 1.1) * 0.18;
         Vec3 ringPos = new Vec3(base.x, base.y + floatH, base.z).lerp(crushCore, implosionShrink * implosionShrink * 0.78);
         float ringR = Mth.lerp(ig, 1.2F, (2.75F + 0.48F * (i % 3)) * Math.min(1.25F, this.visualScale))
            * (1.0F + 0.22F * wp) * Mth.lerp(implosionShrink, 1.0F, 0.18F);
         if (ringR < 0.52F) {
            continue;
         }
         float tilt = 0.06F + 0.05F * (i % 2);
         float ang = this.starRingSpinRad * 0.4F + i * 0.9F;
         Vector3f n = new Vector3f(Mth.cos(ang) * tilt, 1.0F, Mth.sin(ang) * tilt).normalize();
         int starRgb = blendRgb((i % 2 == 0) ? COL_CYAN : COL_GOLD, COL_CRIMSON, phase * 0.55F);
         starRgb = blendRgb(starRgb, COL_WHITE, wp * 0.72F + nuc * 0.25F + implosionShrink * 0.5F);
         float dir = (i % 2 == 0) ? 1.0F : -1.0F;
         out.add(new StellarisReliefArray(
            ringPos,
            n,
            ringR,
            this.starRingSpinRad * dir + i * 0.65F,
            -this.starRingSpinRad * 1.45F * dir - i * 0.42F,
            0.92F + 0.35F * wp,
            ig * redrawFade,
            (1.35F + 1.45F * wp + 0.45F * nuc) * gAlpha,
            starRgb,
            StellarisReliefArray.VARIANT_SEVEN_STAR_RING,
            ringOpacity
         ));
         addedRings++;
      }
   }

   @Override
   public void collectRippleRequests(FxFrame frame, StellarisQuality.Spec quality, StellarisRippleRequest out) {
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2
         || this.isCancelling() || this.isCinematicFullySuppressed()) {
         return;
      }
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.02F || st < SevenStarPattern.TICK_PLUNGE_IMPACT) {
         return;
      }
      Vec3 core = this.groundCenter.add(0.0, 2.4, 0.0);

      // 1. A5 116t 黑洞轰然坠地：单次注入 Verlet 前置引力波脉冲 + BALANCED 解析波环
      if (!this.plungeRippleInjected && st >= SevenStarPattern.TICK_PLUNGE_IMPACT) {
         this.plungeRippleInjected = true;
         out.addImpulse(core, 0.068F, 1.38F, 0.25F);
      }
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 12.0F) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / 12.0F, 0.0F, 1.0F);
         float r = Mth.lerp(1.0F - (1.0F - p) * (1.0F - p), 2.0F, this.zoneRadius * 0.72F);
         out.addAnalyticRing(core, r, (1.0F - p) * 0.72F * gAlpha, p);
      }

      // 2. A6 134t 超新星大爆裂：爆心主强脉冲 + 4 方位外圈次生波源共振干涉 + BALANCED 双解析环兜底
      if (!this.climaxRippleInjected && st >= SevenStarPattern.TICK_FINAL_RECKONING) {
         this.climaxRippleInjected = true;
         out.addImpulse(core, 0.088F, 2.10F, 0.85F);
         double ringR = Math.min(11.0, this.zoneRadius * 0.28);
         for (int k = 0; k < 4; k++) {
            double ang = k * (Math.PI * 0.5) + this.seed01 * Math.PI * 2.0;
            out.addImpulse(core.add(Math.cos(ang) * ringR, 0.5, Math.sin(ang) * ringR), 0.056F, 1.15F, 0.35F + k * 0.18F);
         }
      }
      if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= SevenStarPattern.TICK_FINAL_RECKONING + 26.0F) {
         float fade = 1.0F - Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 26.0F, 0.0F, 1.0F);
         out.chromaScale = Math.max(out.chromaScale, 1.0F + 0.35F * fade);
         out.glowScale = Math.max(out.glowScale, 1.0F + 0.25F * fade);
         float p1 = Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 22.0F, 0.0F, 1.0F);
         if (p1 < 1.0F) {
            float r1 = Mth.lerp(1.0F - (float)Math.pow(1.0F - p1, 2.2), 2.5F, this.zoneRadius * 1.18F);
            out.addAnalyticRing(core, r1, (1.0F - p1) * 1.15F * gAlpha, p1);
         }
         float p2 = Mth.clamp((st - (SevenStarPattern.TICK_FINAL_RECKONING + 3.5F)) / 22.0F, 0.0F, 1.0F);
         if (p2 > 0.0F && p2 < 1.0F) {
            float r2 = Mth.lerp(1.0F - (float)Math.pow(1.0F - p2, 2.0), 1.8F, this.zoneRadius * 0.90F);
            out.addAnalyticRing(core, r2, (1.0F - p2) * 0.82F * gAlpha, p2);
         }
      }
   }

   @Override
   public boolean hasWarpGeometry() {
      return this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_A1A2
         && StellarisShaders.starSpearWarpReady();
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (this.isCinematicFullySuppressed()
         || this.showcaseMode == ShowcaseMode.FAST_A5A7
         || this.showcaseMode == ShowcaseMode.FAST_A1A2) {
         return false;
      }
      this.syncSpearsAndBuild(frame);
      return this.spearBuilder.renderWarp(frame, ctx, 0.92F);
   }

   @Override
   public boolean hasCustomGeometry() {
      return StellarisShaders.vacuumBubbleReady()
         || StellarisShaders.starSpearReady()
         || StellarisShaders.lightningReady()
         || StellarisShaders.curvatureShockwaveReady()
         || StellarisShaders.gammaDustReady()
         || StellarisShaders.craterAbyssReady()
         || StellarisShaders.shatterReady();
   }

   private float craterMouthRadius() {
      return Mth.clamp(this.zoneRadius * 0.27F, 7.2F, 13.5F);
   }

   @Nullable
   private List<StellarisVacuumBubbleRenderer.BubbleDesc> buildActiveBubble(float partialTick) {
      float st = this.storyTick(partialTick);
      float gAlpha = this.globalAlpha(partialTick);
      float bAlpha = this.bubbleAlpha(st, gAlpha);
      if (bAlpha <= 0.004F) {
         return null;
      }
      float rad = this.bubbleRadius(st);
      if (rad <= 0.18F) {
         return null;
      }
      float prog = Mth.clamp((st - 14.0F) / 26.0F, 0.0F, 1.0F);
      float nuc = nucleationPulse(st);
      Vec3 bubbleCenter = this.groundCenter.add(0.0, 2.2, 0.0);
      return Collections.singletonList(new StellarisVacuumBubbleRenderer.BubbleDesc(
         bubbleCenter,
         rad,
         bAlpha,
         prog,
         this.seed01,
         nuc
      ));
   }

   @Nullable
   private StellarisCraterAbyssRenderer.CraterDesc buildActiveCrater(float partialTick) {
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2 || !StellarisShaders.craterAbyssReady()) {
         return null;
      }
      float st = this.storyTick(partialTick);
      float gAlpha = this.globalAlpha(partialTick);
      if (gAlpha <= 0.005F || st < SevenStarPattern.TICK_FINAL_RECKONING || st > SevenStarPattern.DEFAULT_DURATION - 0.5F) {
         return null;
      }
      float openIn = smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, SevenStarPattern.TICK_FINAL_RECKONING + 5.0F, st);
      float closeOut = 1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.DEFAULT_DURATION - 2.0F, st);
      float openScale = openIn * closeOut;
      if (openScale <= 0.005F) {
         return null;
      }
      float cooling = Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 36.0F, 0.0F, 1.0F);
      float suture = smoothstep(SevenStarPattern.TICK_REDRAW_START - 1.0F, SevenStarPattern.TICK_REDRAW_START + 8.0F, st)
         * (1.0F - smoothstep(SevenStarPattern.DEFAULT_DURATION - 6.0F, SevenStarPattern.DEFAULT_DURATION, st));
      float mouthR = this.craterMouthRadius();
      lastCraterActive = true;
      return new StellarisCraterAbyssRenderer.CraterDesc(
         this.groundCenter,
         mouthR * 1.48F,
         mouthR,
         26.0F,
         4.5F,
         10.0F,
         openScale,
         cooling,
         gAlpha,
         this.seed01,
         suture * 1.15F,
         0.0F,
         this.groundCenter.y - 2.0,
         this.groundCenter.y - 1.0,
         true
      );
   }

   @Nullable
   private StellarisVolumetricDustRenderer.DustWaveDesc buildActiveDust(float partialTick) {
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2 || !StellarisShaders.gammaDustReady()) {
         return null;
      }
      float st = this.storyTick(partialTick);
      float gAlpha = this.globalAlpha(partialTick);
      if (gAlpha <= 0.005F || st < SevenStarPattern.TICK_FINAL_RECKONING || st > 168.0F) {
         return null;
      }
      float prog = Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 32.0F, 0.0F, 1.0F);
      float fadeIn = smoothstep(0.0F, 0.08F, prog);
      float fadeOut = 1.0F - smoothstep(0.58F, 1.0F, prog);
      float alpha = fadeIn * fadeOut * gAlpha;
      if (alpha <= 0.005F) {
         return null;
      }
      float ease = 1.0F - (float)Math.pow(1.0F - prog, 2.15);
      float outerR = Mth.lerp(ease, 4.5F, this.zoneRadius * 1.10F);
      float torusR = Math.max(2.6F, outerR * (0.28F + 0.14F * prog));
      float innerR = Math.max(0.8F, outerR - torusR * 1.85F);
      float maxH = this.enclosedSpace
         ? Math.min(18.5F, Math.max(3.6F, this.ceilingClearance * 0.62F))
         : Mth.lerp(ease, 6.5F, 18.5F);
      float beamPower = (1.0F - prog * 0.72F) * 1.35F;
      lastDustActive = true;
      return new StellarisVolumetricDustRenderer.DustWaveDesc(
         this.groundCenter,
         innerR,
         torusR,
         outerR,
         maxH,
         -1.5F,
         prog,
         beamPower,
         this.seed01,
         alpha,
         0.0F,
         this.groundCenter.y - 2.0,
         this.groundCenter.y - 1.0
      );
   }

   private List<StellarisCurvatureShockwaveRenderer.ShockwaveDesc> buildActiveShockwaves(float partialTick) {
      this.shockwaveScratch.clear();
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2 || !StellarisShaders.curvatureShockwaveReady()) {
         return this.shockwaveScratch;
      }
      float st = this.storyTick(partialTick);
      float gAlpha = this.globalAlpha(partialTick);
      if (gAlpha <= 0.005F) {
         return this.shockwaveScratch;
      }
      Vec3 core = this.groundCenter.add(0.0, 2.2, 0.0);

      // 1. A5 116~126t 黑洞轰然坠地马赫切地压波
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st <= 126.5F) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / 10.5F, 0.0F, 1.0F);
         float ease = 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
         float alpha = smoothstep(0.0F, 0.08F, p) * (1.0F - smoothstep(0.45F, 1.0F, p)) * gAlpha * 0.88F;
         if (alpha > 0.01F) {
            this.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
               core, Mth.lerp(ease, 1.8F, this.zoneRadius * 0.64F), alpha, p, this.seed01
            ));
         }
      }

      // 2. A6 134~152t 超新星主球形 6 波长切地大压波
      if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= 152.5F) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 18.5F, 0.0F, 1.0F);
         float ease = 1.0F - (float)Math.pow(1.0F - p, 2.6);
         float alpha = smoothstep(0.0F, 0.06F, p) * (1.0F - smoothstep(0.52F, 1.0F, p)) * gAlpha;
         if (alpha > 0.01F) {
            this.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
               core, Mth.lerp(ease, 2.2F, this.zoneRadius * 1.16F), alpha, p, fract(this.seed01 + 0.31F)
            ));
         }
      }

      // 3. A6 137.5~158t 超新星次生虹彩球形余波
      if (st >= SevenStarPattern.TICK_FINAL_RECKONING + 3.5F && st <= 158.5F) {
         float p = Mth.clamp((st - (SevenStarPattern.TICK_FINAL_RECKONING + 3.5F)) / 21.0F, 0.0F, 1.0F);
         float ease = 1.0F - (float)Math.pow(1.0F - p, 2.2);
         float alpha = smoothstep(0.0F, 0.08F, p) * (1.0F - smoothstep(0.48F, 1.0F, p)) * gAlpha * 0.78F;
         if (alpha > 0.01F) {
            this.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
               core, Mth.lerp(ease, 1.6F, this.zoneRadius * 0.90F), alpha, p, fract(this.seed01 + 0.67F)
            ));
         }
      }
      return this.shockwaveScratch;
   }

   /** A6 134~164t 单帧合批构筑全部预抓拍活体的 3D Voronoi 晶化瓦解 VBO（同帧复用于 body 写 D24 与 hdr 读 D24）。 */
   private void ensureShatterBuiltForFrame(FxFrame frame) {
      int seq = StellarisManager.renderFrameSeq();
      if (this.shatterBuiltFrameSeq == seq) {
         return;
      }
      this.shatterBuiltFrameSeq = seq;
      this.shatterActiveThisFrame = false;
      if (this.capturedVictims.isEmpty() || !StellarisShaders.shatterReady()) {
         return;
      }
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.005F || st < SevenStarPattern.TICK_FINAL_RECKONING - 0.5F || st > 164.0F) {
         return;
      }
      float prog = Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 28.0F, 0.0F, 1.0F);
      this.shatterRenderer.beginFrame();
      for (int i = 0; i < this.capturedVictims.size(); i++) {
         CapturedVictim cv = this.capturedVictims.get(i);
         // Boss 完整保留原生死亡序列，晶化渲染改为 0.62 半透星晶蜕壳叠加，不遮死 Boss 本体
         float victimAlpha = (cv.boss ? 0.62F : 1.0F) * gAlpha;
         this.shatterRenderer.addFrostCrack(frame, cv.mesh, cv.feetWorld, prog, 1.25F, victimAlpha);
      }
      this.shatterRenderer.finishAndUpload();
      this.shatterActiveThisFrame = this.shatterRenderer.hasUploadedGeometry();
      if (this.shatterActiveThisFrame) {
         lastShatterCount += this.capturedVictims.size();
      }
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (this.isCinematicFullySuppressed()) {
         return false;
      }
      boolean drew = false;
      // 1. 无破坏延迟 3D 视差星渊炮坑暗底（禁深写）
      StellarisCraterAbyssRenderer.CraterDesc crater = this.buildActiveCrater(frame.partialTick);
      if (crater != null && StellarisCraterAbyssRenderer.renderCrater(frame, ctx, crater, true)) {
         drew = true;
      }
      // 2. Far-Face-Only 翻卷电离尘浪深靛气浪暗影（禁深写）
      StellarisVolumetricDustRenderer.DustWaveDesc dust = this.buildActiveDust(frame.partialTick);
      if (dust != null && StellarisVolumetricDustRenderer.renderDust(frame, ctx, dust, true)) {
         drew = true;
      }
      // 3. A2 6 波长薄膜虹彩真空泡（写 D24）
      List<StellarisVacuumBubbleRenderer.BubbleDesc> list = this.buildActiveBubble(frame.partialTick);
      if (list != null && StellarisVacuumBubbleRenderer.renderBubbles(frame, ctx, list, true) > 0) {
         drew = true;
      }
      // 4. A4 ZSWJ 三层分桶暗核晶矛（写 D24）
      if (this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_A1A2) {
         this.syncSpearsAndBuild(frame);
         if (this.spearBuilder.renderBody(frame, ctx)) {
            drew = true;
         }
      }
      // 5. A5/A6 3D 球形切地冲击压波壳
      List<StellarisCurvatureShockwaveRenderer.ShockwaveDesc> waves = this.buildActiveShockwaves(frame.partialTick);
      if (!waves.isEmpty() && StellarisCurvatureShockwaveRenderer.renderShockwaves(frame, ctx, waves, true) > 0) {
         drew = true;
      }
      // 6. A6 最多 24 名预抓拍目标统一 3D Voronoi 活体晶化暗壳（写 D24）
      this.ensureShatterBuiltForFrame(frame);
      if (this.shatterActiveThisFrame && this.shatterRenderer.drawBody(frame, ctx, 1.15F)) {
         drew = true;
      }
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (this.isCinematicFullySuppressed()) {
         return false;
      }
      boolean drew = false;
      // 1. 无破坏 3D 视差星渊深渊与黑体熔脉
      StellarisCraterAbyssRenderer.CraterDesc crater = this.buildActiveCrater(frame.partialTick);
      if (crater != null && StellarisCraterAbyssRenderer.renderCrater(frame, ctx, crater, false)) {
         drew = true;
      }
      // 2. Far-Face-Only Beer-Powder 银边翻卷虹彩尘墙
      StellarisVolumetricDustRenderer.DustWaveDesc dust = this.buildActiveDust(frame.partialTick);
      if (dust != null && StellarisVolumetricDustRenderer.renderDust(frame, ctx, dust, false)) {
         drew = true;
      }
      // 3. A2 6 波长薄膜虹彩真空泡
      List<StellarisVacuumBubbleRenderer.BubbleDesc> list = this.buildActiveBubble(frame.partialTick);
      if (list != null && StellarisVacuumBubbleRenderer.renderBubbles(frame, ctx, list, false) > 0) {
         drew = true;
      }
      // 4. A4 星矢白热芯 + octLod 3D 体积天雷
      if (this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_A1A2) {
         this.syncSpearsAndBuild(frame);
         if (this.spearBuilder.renderHdr(frame, ctx)) {
            drew = true;
         }

         this.boltScratch.clear();
         if (StellarisShaders.lightningReady() && ctx.quality().lightningSteps() > 0) {
            float st = this.storyTick(frame.partialTick);
            float gAlpha = this.globalAlpha(frame.partialTick);
            int baseBoltCap = SkyRenderBudget.current().concurrentLoad() > 1.8F ? 3 : MAX_ACTIVE_LIGHTNING;
            int maxBolts = Math.max(2, Math.round(baseBoltCap * SkyRenderBudget.current().particleRateScale()));
            float phase = StellarisPhaseState.bladePhase();
            int boltColor = blendRgb(COL_CYAN, COL_MAGENTA, phase * 0.55F);

            for (int w = VOLLEY_WAVES - 1; w >= 0 && this.boltScratch.size() < maxBolts; w--) {
               StarSpearMeshBuilder.SpearSnapshot snap = this.spearSnapshots.get(w);
               if (!snap.active || snap.relTick < -1.8F || snap.relTick > 6.2F) {
                  continue;
               }
               float bIn = smoothstep(-1.8F, -0.3F, snap.relTick);
               float bOut = 1.0F - smoothstep(2.2F, 6.2F, snap.relTick);
               float bAlpha = bIn * bOut * gAlpha;
               if (bAlpha <= 0.03F) {
                  continue;
               }
               float leader = Mth.clamp((snap.relTick + 1.8F) / 1.8F, 0.15F, 1.0F);
               float reStrikeSeed = fract(this.waveSeeds[w] + (int)(Math.max(0.0F, st) * 0.5F) * 0.271F);
               Vec3 top = this.waveLaunchSky[w];
               Vec3 bot = this.waveImpactGround[w];
               this.boltScratch.add(new StellarisLightningRenderer.BoltDesc(
                  top,
                  bot,
                  0.14F * this.visualScale,
                  2.35F,
                  4.2F,
                  3,
                  reStrikeSeed,
                  leader,
                  (w % 2 == 0) ? boltColor : COL_WHITE,
                  2.85F,
                  bAlpha * 0.92F,
                  null,
                  0.0F,
                  0.0F,
                  0.0F
               ));
            }
            lastActiveLightning += this.boltScratch.size();
            if (!this.boltScratch.isEmpty() && StellarisLightningRenderer.renderBolts(frame, ctx, this.boltScratch)) {
               drew = true;
            }
         }
      }
      // 5. A5/A6 3D 球形 6 波长切地冲击压波 HDR
      List<StellarisCurvatureShockwaveRenderer.ShockwaveDesc> waves = this.buildActiveShockwaves(frame.partialTick);
      if (!waves.isEmpty() && StellarisCurvatureShockwaveRenderer.renderShockwaves(frame, ctx, waves, false) > 0) {
         drew = true;
      }
      // 6. A6 统一 3D Voronoi 活体晶化 HDR 晶脉（读共享 D24 零自透穿）
      this.ensureShatterBuiltForFrame(frame);
      if (this.shatterActiveThisFrame && this.shatterRenderer.drawHdr(frame, ctx, 1.35F)) {
         drew = true;
      }
      return drew;
   }

   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      beginTelemetryFrameIfNeeded();
      this.advanceContinuousClocks(frame.partialTick);
      float st = this.storyTick(frame.partialTick);
      this.recordPrimaryFocusTelemetry(frame.camera, st);
      if (this.isCinematicFullySuppressed()) {
         return;
      }
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.004F) {
         return;
      }

      // ─────────── 1. Stage 3 HEAVY_MRT：A3 电影级史瓦西测地线黑洞完整体（26.2t 起撕裂诞生） ───────────
      float bhFade = this.blackHoleFadeEnv(st, gAlpha);
      float bhR = this.currentBlackHoleRadius(st);
      if (StellarisShaders.blackHoleReady() && bhFade > 0.003F && bhR > 0.08F) {
         Vec3 bhCenter = this.currentBlackHoleCenter(st);
         StellarisPass.ScreenRect bhRect = StellarisPass.projectSphereRect(frame, bhCenter, bhR * 6.05F);
         if (bhRect == null || !bhRect.empty()) {
            BlackHoleFx.solveBobOffset(frame.viewProjection, this.bobScratch);
            this.updateCameraVelocity(frame.camera);
            float camSpeed = this.smoothCamVel.length();
            float beta = Math.min(0.42F, camSpeed * 0.022F);
            float velX = camSpeed > 1.0E-4F ? (this.smoothCamVel.x / camSpeed) : 0.0F;
            float velY = camSpeed > 1.0E-4F ? (this.smoothCamVel.y / camSpeed) : 0.0F;
            float velZ = camSpeed > 1.0E-4F ? (this.smoothCamVel.z / camSpeed) : 0.0F;

            Vector3f bhRel = frame.rel(bhCenter);
            Vector3f bhAxis = this.computeBlackHoleAxis(st);
            float birthFlash = (st >= 26.2F && st <= 38.0F)
               ? (float)Math.exp(-Math.pow((st - 29.8F) / 3.2F, 2.0)) * 0.45F
               : 0.0F;
            float overloadBoost = (this.showcaseMode == ShowcaseMode.FAST_A3A4)
               ? 0.0F
               : smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_IMPLOSION_START, st) * 0.72F
                  + smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st) * 0.65F;
            float hawking;
            if (this.showcaseMode == ShowcaseMode.FAST_A3A4) {
               hawking = (st >= SevenStarPattern.TICK_REDRAW_START)
                  ? (float)Math.exp(-Math.pow((st - (SevenStarPattern.TICK_REDRAW_START + 10.0F)) / 5.5F, 2.0)) * 0.65F
                  : 0.0F;
            } else {
               hawking = smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_IMPLOSION_START, st) * 0.55F
                  + smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st) * 0.45F;
            }
            float nominalEnergy = 1.44F + birthFlash + overloadBoost;
            float jetCollapse = (this.showcaseMode == ShowcaseMode.FAST_A3A4)
               ? 1.0F
               : (1.0F - smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st));
            float jetStr = 1.08F * smoothstep(28.0F, 36.0F, st) * (1.0F + 0.35F * smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_IMPLOSION_START, st)) * jetCollapse;

            final float bx = bhRel.x, by = bhRel.y, bz = bhRel.z, br = bhR;
            final float ax = bhAxis.x, ay = bhAxis.y, az = bhAxis.z;
            final float bobX = this.bobScratch.x, bobY = this.bobScratch.y, bobZ = this.bobScratch.z;

            out.add(StellarisPass.heavyMrt(
               () -> StellarisShaders.blackHole,
               shader -> {
                  shader.safeGetUniform("BhSphere").set(bx, by, bz, br);
                  shader.safeGetUniform("BhAxis").set(ax, ay, az, 1.05F);
                  shader.safeGetUniform("BhParams").set(nominalEnergy, bhFade, jetStr, hawking);
                  shader.safeGetUniform("BobOffset").set(bobX, bobY, bobZ, 1.0F);
                  shader.safeGetUniform("CamVel").set(velX, velY, velZ, beta);
               },
               null,
               bhRect
            ));
            lastBlackHoleActive = true;
         }
      }

      // ─────────── 2. Stage 4 SCENE：地表星穹刻蚀 × 均衡美学量子蓝图大地 × 球面压缩空气折射 ───────────
      int seq = StellarisManager.renderFrameSeq();
      if (seq != lastDomainFrameSeq) {
         lastDomainFrameSeq = seq;
         domainSubmittedThisFrame = 0;
      }
      if (domainSubmittedThisFrame >= MAX_DOMAIN_PASSES_PER_FRAME) {
         return;
      }
      domainSubmittedThisFrame++;

      float redrawR = this.redrawRadius(st);
      float redrawFeather = Math.max(8.0F, this.zoneRadius * 0.28F);
      float redrawA = this.redrawAlpha(st);
      float bladePhase = StellarisPhaseState.bladePhase();
      float nuc = nucleationPulse(st);

      if (StellarisShaders.vacuumDomainReady()) {
         float etchProg = smoothstep(0.0F, 22.0F, st);
         float etchRadius = Mth.lerp(1.0F - (float)Math.pow(1.0F - etchProg, 1.85), 1.5F, this.zoneRadius * 1.08F);
         float bRad = (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A5A7)
            ? (this.zoneRadius * 1.06F)
            : this.bubbleRadius(st);
         // A5 129t 死寂后地表刻蚀让位给超新星熔融焦痕与重绘波；A5 100~129t 剥离期强化电路脉冲后随内爆收束
         float etchImplode = (this.showcaseMode == ShowcaseMode.FAST_A3A4)
            ? 1.0F
            : (1.0F - smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START + 1.0F, st));
         float etchAlpha = smoothstep(0.5F, 5.5F, st)
            * (1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START + 6.0F, SevenStarPattern.DEFAULT_DURATION, st))
            * etchImplode;
         float blueprintStr = smoothstep(14.0F, 34.0F, st) * 0.92F;
         float refractStr = this.bubbleAlpha(st, 1.0F) * (0.86F + 0.14F * nuc);

         // A5 125~135t 针尖奇点精准锚定爆心 (+2.5m)；A6 爆裂期间爆心强光源照亮整片大地与焦痕
         float singStr = this.pinpointSingularityStrength(st);
         Vec3 lightWorld;
         if (st < 16.0F) {
            lightWorld = this.armillaryWorldPos(st);
         } else if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_IMPLOSION_START) {
            lightWorld = this.groundCenter.add(0.0, 2.5, 0.0);
         } else {
            lightWorld = this.currentBlackHoleCenter(st);
         }
         Vector3f centerRel = frame.rel(this.groundCenter);
         Vector3f lightRel = frame.rel(lightWorld);
         float climaxLight = (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_FINAL_RECKONING)
            ? (float)Math.exp(-(st - SevenStarPattern.TICK_FINAL_RECKONING) * 0.14F) * 1.55F
            : 0.0F;
         float silenceLightCut = (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_SILENCE_START && st < SevenStarPattern.TICK_FINAL_RECKONING)
            ? 0.25F
            : 1.0F;
         float lightIntensity = (0.76F + 0.65F * nuc + 0.32F * smoothstep(26.0F, 40.0F, st) + climaxLight) * silenceLightCut * gAlpha;

         // A6 134~184t 掠射防闪烁非 Voronoi 黑体熔融焦痕参数（AftermathMeta）
         float scorchReveal = 0.0F;
         float scorchCool = 0.0F;
         float scorchAlpha = 0.0F;
         float craterMouthR = this.craterMouthRadius();
         if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_FINAL_RECKONING) {
            scorchReveal = smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, SevenStarPattern.TICK_FINAL_RECKONING + 7.5F, st);
            scorchCool = Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 42.0F, 0.0F, 1.0F);
            scorchAlpha = smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, SevenStarPattern.TICK_FINAL_RECKONING + 2.0F, st)
               * (1.0F - smoothstep(SevenStarPattern.DEFAULT_DURATION - 6.0F, SevenStarPattern.DEFAULT_DURATION, st));
         }

         float camModX = positiveMod64(frame.camera.x);
         float camModY = positiveMod64(frame.camera.y);
         float camModZ = positiveMod64(frame.camera.z);

         for (int i = 0; i < STAR_COUNT; i++) {
            float ig = this.starIgnite(st, i);
            float wp = this.starWavePulse(st, i);
            Vector3f aRel = frame.rel(this.starGroundPos[i]);
            int o = i * 4;
            this.anchorPosScratch[o] = aRel.x;
            this.anchorPosScratch[o + 1] = aRel.y;
            this.anchorPosScratch[o + 2] = aRel.z;
            this.anchorPosScratch[o + 3] = ig;

            float lock = smoothstep(0.15F, 0.92F, ig);
            float lyRolling = this.starTargetLy[i] + (1.0F - lock) * (27.4F * (0.5F + 0.5F * Mth.sin(this.etchClock * 11.0F + i * 2.1F)));
            float ringR = Mth.lerp(ig, 1.8F, 3.35F + 0.45F * (i % 2));
            this.anchorDataScratch[o] = Mth.clamp(lyRolling, 0.01F, 99.99F);
            this.anchorDataScratch[o + 1] = ringR;
            this.anchorDataScratch[o + 2] = wp;
            this.anchorDataScratch[o + 3] = 0.0F;
         }

         final float fZoneR = this.zoneRadius;
         final float fAlpha = gAlpha;
         final float fEtchR = etchRadius;
         final float fBubbleR = bRad;
         final float fPhase = bladePhase;
         final float fEtchA = etchAlpha;
         final float fBlue = blueprintStr;
         final float fRefract = refractStr;
         final float fSeed = this.seed01;
         final float fClock = this.etchClock;
         final float fScorchRev = scorchReveal;
         final float fScorchCool = scorchCool;
         final float fCraterR = craterMouthR;
         final float fScorchA = scorchAlpha;
         final float fSingStr = singStr;
         final float[] posCopy = Arrays.copyOf(this.anchorPosScratch, this.anchorPosScratch.length);
         final float[] dataCopy = Arrays.copyOf(this.anchorDataScratch, this.anchorDataScratch.length);

         out.add(StellarisPass.scene(
            () -> StellarisShaders.vacuumDomain,
            shader -> {
               shader.safeGetUniform("VacCenterRad").set(centerRel.x, centerRel.y, centerRel.z, fZoneR);
               shader.safeGetUniform("VacMeta").set(fAlpha, fEtchR, fBubbleR, fPhase);
               shader.safeGetUniform("VacTimeline").set(fEtchA, fBlue, fRefract, fSeed);
               shader.safeGetUniform("VacLight").set(lightRel.x, lightRel.y, lightRel.z, lightIntensity);
               shader.safeGetUniform("VacCamFrac").set(camModX, camModY, camModZ, fClock);
               shader.safeGetUniform("AftermathMeta").set(fScorchRev, fScorchCool, fCraterR, fScorchA);
               shader.safeGetUniform("RedrawMeta").set(redrawR, redrawFeather, redrawA, fSingStr);
            },
            programId -> {
               StellarisPipeline.uploadVec4Array(programId, "StarAnchorPos", posCopy);
               StellarisPipeline.uploadVec4Array(programId, "StarAnchorData", dataCopy);
            }
         ));
      }

      // ─────────── 3. Stage 4 SCENE：A3 360° 双层域扭曲极光帷幕 → A5 100~129t 剥离碎裂成星河漩涡倒灌入奇点 ───────────
      float auroraInfall = this.auroraInfallProgress(st);
      float auroraEndFade = (this.showcaseMode == ShowcaseMode.FAST_A3A4)
         ? 1.0F
         : (1.0F - smoothstep(SevenStarPattern.TICK_IMPLOSION_START + 1.5F, SevenStarPattern.TICK_SILENCE_START + 0.5F, st));
      float auroraAlpha = (this.showcaseMode == ShowcaseMode.FAST_A1A2)
         ? 0.0F
         : (smoothstep(24.0F, 37.5F, st) * auroraEndFade * gAlpha);
      if (StellarisShaders.vacuumAuroraReady() && auroraAlpha > 0.004F && quality.auroraLayers() > 0) {
         Vector3f aCenterRel = frame.rel(this.groundCenter);
         float auroraBudget = SkyRenderBudget.current().auroraLayerScale();
         int canopyLayers = (quality.preset() == ModConfig.StellarisQualityPreset.BALANCED || this.enclosedSpace)
            ? 0
            : Math.max(12, Math.min(20, Math.round(quality.auroraLayers() * 0.72F * auroraBudget)));
         float bhRelY = (float)(this.currentBlackHoleCenter(st).y - this.groundCenter.y);
         float curtainBaseY = this.enclosedSpace ? 1.8F : 5.0F;
         float curtainH = this.enclosedSpace ? Math.max(4.0F, Math.min(34.0F, this.ceilingClearance * 0.78F)) : 56.0F;

         final float fAurAlpha = auroraAlpha;
         final float fAurPhase = bladePhase;
         final float fCanopy = (float)canopyLayers;
         final float fZoneR = this.zoneRadius;
         final float fSeed = this.seed01;
         final float fInfall = auroraInfall;

         out.add(StellarisPass.scene(
            () -> StellarisShaders.vacuumAurora,
            shader -> {
               shader.safeGetUniform("AuroraCenterRad").set(aCenterRel.x, aCenterRel.y, aCenterRel.z, fZoneR);
               shader.safeGetUniform("AuroraParams").set(fAurAlpha, fAurPhase, fCanopy, fSeed);
               shader.safeGetUniform("AuroraInfall").set(fInfall, bhRelY, curtainBaseY, curtainH);
               shader.safeGetUniform("RedrawMeta").set(redrawR, redrawFeather, redrawA, 0.0F);
            },
            null
         ));
         lastAuroraActive = true;
      }
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      if (this.isCinematicFullySuppressed() || this.isCancelling()) {
         return;
      }
      float st = this.storyTick(0.0F);
      float gAlpha = this.globalAlpha(0.0F);
      if (gAlpha <= 0.05F) {
         return;
      }
      // 129~134t 5t 绝对死寂呼吸拍：暂停一切杂乱新粒子发射，将凝滞压迫感拉到极致！
      if (this.showcaseMode != ShowcaseMode.FAST_A3A4
         && st >= SevenStarPattern.TICK_SILENCE_START
         && st < SevenStarPattern.TICK_FINAL_RECKONING) {
         return;
      }
      float rateScale = SkyRenderBudget.current().particleRateScale();
      float phase = StellarisPhaseState.bladePhase();
      int cPrimary = blendRgb(COL_CYAN, COL_MAGENTA, phase * 0.65F);
      int cAccent = blendRgb(COL_GOLD, COL_CRIMSON, phase * 0.55F);

      // 1. A1 浑天仪升空螺旋星尘流（0~22t）
      if (st < 24.0F) {
         Vec3 armPos = this.armillaryWorldPos(st);
         int n = Math.max(2, Math.round(7 * rateScale));
         for (int k = 0; k < n; k++) {
            float ang = (this.age * 0.62F) + k * (Mth.TWO_PI / n) + this.seed01 * 6.28F;
            float r = Mth.lerp(smoothstep(0.0F, 16.5F, st), 1.6F, 8.5F);
            double px = armPos.x + Math.cos(ang) * r;
            double py = armPos.y + (Math.sin(ang * 2.0F) * 0.55);
            double pz = armPos.z + Math.sin(ang) * r;
            StellarisParticles.Shape shape = (k % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE;
            particles.spawn(
               px, py, pz,
               (float)(-Math.sin(ang) * 0.14), 0.18F, (float)(Math.cos(ang) * 0.14),
               armPos.x, armPos.y + 4.0, armPos.z,
               0.0F, 1.0F, 0.0F, 1.25F,
               0.075F + 0.045F * (k % 2), 0.45F,
               (k % 2 == 0) ? cPrimary : cAccent,
               2.4F * gAlpha, 22,
               StellarisParticles.Operator.KEPLER_VORTEX,
               shape
            );
         }
      }

      // 2. A2 成核奇点向心虹吸流线（11~17t）
      float nuc = nucleationPulse(st);
      if (nuc > 0.08F && this.showcaseMode != ShowcaseMode.FAST_A3A4) {
         Vec3 core = this.groundCenter.add(0.0, 2.2, 0.0);
         int n = Math.max(3, Math.round(14 * nuc * rateScale));
         for (int k = 0; k < n; k++) {
            double theta = hash01(this.seed + this.age * 31L, k * 7) * Math.PI * 2.0;
            double phi = (hash01(this.seed + this.age * 17L, k * 13 + 3) - 0.5) * Math.PI * 0.85;
            double rad = 5.0 + hash01(this.seed + this.age * 11L, k * 19 + 5) * 14.0;
            double dx = Math.cos(phi) * Math.cos(theta);
            double dy = Math.sin(phi);
            double dz = Math.cos(phi) * Math.sin(theta);
            particles.spawn(
               core.x + dx * rad, core.y + dy * rad, core.z + dz * rad,
               (float)(-dx * 0.55), (float)(-dy * 0.55), (float)(-dz * 0.55),
               core.x, core.y, core.z,
               0.0F, 1.0F, 0.0F, 6.5F,
               0.065F, 2.8F,
               (k % 3 == 0) ? COL_WHITE : cPrimary,
               3.6F * nuc * gAlpha, 12,
               StellarisParticles.Operator.GRAVITY_PULL,
               StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
      }

      // 3. A2 真空相变泡切地锋线虹彩余烬（14~42t）
      if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= 14.0F && st <= 43.0F) {
         float bR = this.bubbleRadius(st);
         float bA = this.bubbleAlpha(st, gAlpha);
         if (bA > 0.08F && bR > 1.2F) {
            int n = Math.max(4, Math.round(16 * rateScale));
            for (int k = 0; k < n; k++) {
               double ang = (this.age * 0.23) + k * (Math.PI * 2.0 / n) + hash01(this.seed, this.age * 13 + k) * 0.35;
               double px = this.groundCenter.x + Math.cos(ang) * bR;
               double pz = this.groundCenter.z + Math.sin(ang) * bR;
               double py = this.groundCenter.y + 0.25 + hash01(this.seed, this.age * 29 + k) * 1.4;
               int rgb = (k % 3 == 0) ? COL_WHITE : ((k % 3 == 1) ? cPrimary : COL_VIOLET);
               particles.spawn(
                  px, py, pz,
                  (float)(Math.cos(ang) * 0.16), 0.14F + 0.10F * (k % 2), (float)(Math.sin(ang) * 0.16),
                  this.groundCenter.x, this.groundCenter.y + 8.0, this.groundCenter.z,
                  0.0F, 1.0F, 0.0F, 0.85F,
                  0.070F + 0.045F * (k % 2), 0.85F,
                  rgb,
                  2.8F * bA, 20,
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  (k % 2 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.GROUND_EMBER
               );
            }
         }
      }

      // 4. A3 史瓦西黑洞吸积盘开普勒高速绕行星尘（28~158t，经 HeavyAux 自动真前后绕行视界！）
      float bhR = this.currentBlackHoleRadius(st);
      if (st >= 28.0F && st < SevenStarPattern.TICK_REDRAW_START && bhR > 0.8F) {
         Vec3 bhCenter = this.currentBlackHoleCenter(st);
         Vector3f axis = this.computeBlackHoleAxis(st);
         Vector3f u = new Vector3f();
         Vector3f v = new Vector3f();
         buildOrthoBasis(axis, u, v);

         int orbitCount = Math.max(6, Math.round(22 * rateScale));
         for (int k = 0; k < orbitCount; k++) {
            double ang = hash01(this.seed + this.age * 41L, k * 13) * Math.PI * 2.0;
            double radial = bhR * (1.75 + hash01(this.seed + this.age * 23L, k * 19 + 3) * 2.75);
            double height = (hash01(this.seed + this.age * 17L, k * 7 + 5) - 0.5) * bhR * 0.55;
            double cosA = Math.cos(ang);
            double sinA = Math.sin(ang);

            double px = bhCenter.x + (u.x * cosA + v.x * sinA) * radial + axis.x * height;
            double py = bhCenter.y + (u.y * cosA + v.y * sinA) * radial + axis.y * height;
            double pz = bhCenter.z + (u.z * cosA + v.z * sinA) * radial + axis.z * height;

            float tangSpeed = (float)(0.42 / Math.sqrt(Math.max(radial / bhR, 0.8)));
            float vx = (float)((-u.x * sinA + v.x * cosA) * tangSpeed);
            float vy = (float)((-u.y * sinA + v.y * cosA) * tangSpeed);
            float vz = (float)((-u.z * sinA + v.z * cosA) * tangSpeed);

            int rgb = (k % 4 == 0) ? COL_WHITE : ((k % 3 == 0) ? cAccent : cPrimary);
            StellarisParticles.Shape shape = (k % 2 == 0)
               ? StellarisParticles.Shape.VELOCITY_STREAK
               : ((k % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE);
            particles.spawn(
               px, py, pz,
               vx, vy, vz,
               bhCenter.x, bhCenter.y, bhCenter.z,
               axis.x, axis.y, axis.z,
               0.52F,
               shape == StellarisParticles.Shape.VELOCITY_STREAK ? 0.062F : 0.085F,
               shape == StellarisParticles.Shape.VELOCITY_STREAK ? 2.4F : 0.25F,
               rgb,
               (2.8F + (k % 3) * 1.1F) * gAlpha,
               44 + (k % 24),
               StellarisParticles.Operator.KEPLER_VORTEX,
               shape
            );
         }
      }

      // 5. 七星星座锚点失重升空星光微尘（4~129t）
      if (st >= 4.0F && st < (this.showcaseMode == ShowcaseMode.FAST_A3A4 ? SevenStarPattern.TICK_REDRAW_START + 4.0F : SevenStarPattern.TICK_SILENCE_START)) {
         int stepMod = rateScale < 0.65F ? 2 : 1;
         if ((this.age % stepMod) == 0) {
            for (int i = 0; i < STAR_COUNT; i++) {
               float ig = this.starIgnite(st, i);
               if (ig < 0.25F || ((this.age + i) % 2 != 0)) {
                  continue;
               }
               Vec3 anchor = this.starGroundPos[i];
               double ang = this.age * 0.41 + i * 1.37;
               double rad = 0.8 + (i % 3) * 0.75;
               float wp = this.starWavePulse(st, i);
               particles.spawn(
                  anchor.x + Math.cos(ang) * rad,
                  anchor.y + 0.6 + hash01(this.seed + this.age, i) * 1.8,
                  anchor.z + Math.sin(ang) * rad,
                  0.0F, 0.14F + 0.20F * wp, 0.0F,
                  this.zenithSingularity.x, this.zenithSingularity.y, this.zenithSingularity.z,
                  0.0F, 1.0F, 0.0F, 0.65F,
                  0.068F + 0.045F * wp, 0.35F,
                  (wp > 0.25F) ? COL_WHITE : ((i % 2 == 0) ? cPrimary : cAccent),
                  (1.65F + 2.0F * wp) * ig * gAlpha, 30,
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  ((this.age + i) % 3 == 0) ? StellarisParticles.Shape.HEX_BOKEH : StellarisParticles.Shape.STAR_CORE
               );
            }
         }
      }

      // 6. A5 100~129t 极光/电路剥离星河狂暴倒灌流线（直奔坠地黑洞爆心）
      if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_CRITICAL_PINCH && st < SevenStarPattern.TICK_SILENCE_START) {
         Vec3 bhTarget = this.currentBlackHoleCenter(st);
         float inf = this.auroraInfallProgress(st);
         int pullCount = Math.max(8, Math.round((16 + 22 * inf) * rateScale));
         for (int k = 0; k < pullCount; k++) {
            double ang = hash01(this.seed + this.age * 67L, k * 13) * Math.PI * 2.0;
            double dist = Mth.lerp(inf, this.zoneRadius * 0.85, 11.0) * (0.55 + 0.55 * hash01(this.seed + this.age * 43L, k * 7));
            double py = this.groundCenter.y + 1.0 + hash01(this.seed + this.age * 29L, k * 19) * (this.enclosedSpace ? Math.min(18.0, this.ceilingClearance * 0.6) : 28.0);
            double px = this.groundCenter.x + Math.cos(ang) * dist;
            double pz = this.groundCenter.z + Math.sin(ang) * dist;
            Vec3 dir = bhTarget.subtract(px, py, pz);
            double dLen = Math.max(1.0, dir.length());
            float spd = 0.55F + 0.95F * inf;
            int col = (k % 4 == 0) ? COL_WHITE : ((k % 2 == 0) ? cPrimary : COL_VIOLET);
            particles.spawn(
               px, py, pz,
               (float)(dir.x / dLen * spd), (float)(dir.y / dLen * spd), (float)(dir.z / dLen * spd),
               bhTarget.x, bhTarget.y, bhTarget.z,
               0.0F, 1.0F, 0.0F, 4.8F + 4.0F * inf,
               0.068F, 2.8F,
               col,
               (2.6F + 1.6F * inf) * gAlpha,
               14 + (k % 8),
               StellarisParticles.Operator.GRAVITY_PULL,
               StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
      }

      // 7. A6 135~164t 漫天慢动作零重力升腾星尘与星渊裂坑升华余烬
      if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_FINAL_RECKONING + 1.0F && st <= 164.0F) {
         float afterFade = 1.0F - smoothstep(154.0F, 164.0F, st);
         int floatCount = Math.max(6, Math.round(18 * afterFade * rateScale));
         for (int k = 0; k < floatCount; k++) {
            double ang = hash01(this.seed + this.age * 83L, k * 11) * Math.PI * 2.0;
            double rad = hash01(this.seed + this.age * 59L, k * 17) * this.zoneRadius * 0.78;
            double px = this.groundCenter.x + Math.cos(ang) * rad;
            double pz = this.groundCenter.z + Math.sin(ang) * rad;
            double py = this.groundCenter.y + 0.4 + hash01(this.seed + this.age * 37L, k * 23) * 7.5;
            int rgb = (k % 4 == 0) ? COL_WHITE : ((k % 3 == 0) ? COL_GOLD : ((k % 2 == 0) ? COL_CYAN : COL_VIOLET));
            particles.spawn(
               px, py, pz,
               (float)((hash01(this.seed + this.age, k + 1) - 0.5) * 0.06),
               0.06F + hash01(this.seed + this.age * 13L, k + 5) * 0.14F,
               (float)((hash01(this.seed + this.age, k + 9) - 0.5) * 0.06),
               this.groundCenter.x, this.groundCenter.y + 24.0, this.groundCenter.z,
               0.0F, 1.0F, 0.0F, 0.20F,
               0.072F + (k % 3) * 0.025F, 0.25F,
               rgb,
               (2.2F * afterFade) * gAlpha,
               36 + (k % 24),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               (k % 3 == 0) ? StellarisParticles.Shape.HEX_BOKEH : ((k % 2 == 0) ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.DIAMOND_CRYSTAL)
            );
         }
      }

      // 8. A7 160~182t 现实重绘波前缘温柔升腾的 6 色棱镜微星辉
      if (st >= SevenStarPattern.TICK_REDRAW_START && st <= SevenStarPattern.DEFAULT_DURATION - 2.0F) {
         float rWave = this.redrawRadius(st);
         float rA = this.redrawAlpha(st);
         if (rWave > 1.5F && rWave < this.zoneRadius * 1.45F && rA > 0.06F) {
            int n = Math.max(4, Math.round(14 * rA * rateScale));
            for (int k = 0; k < n; k++) {
               double ang = (this.age * 0.27) + (Math.PI * 2.0 * k / n) + hash01(this.seed + this.age * 19L, k) * 0.3;
               double px = this.groundCenter.x + Math.cos(ang) * rWave;
               double pz = this.groundCenter.z + Math.sin(ang) * rWave;
               double py = this.groundCenter.y + 0.5 + hash01(this.seed + this.age * 31L, k) * 3.2;
               int rgb = (k % 3 == 0) ? COL_WHITE : ((k % 3 == 1) ? COL_CYAN : COL_GOLD);
               particles.spawn(
                  px, py, pz,
                  0.0F, 0.11F + 0.08F * (k % 2), 0.0F,
                  this.groundCenter.x, this.groundCenter.y + 18.0, this.groundCenter.z,
                  0.0F, 1.0F, 0.0F, 0.18F,
                  0.065F, 0.25F,
                  rgb,
                  2.1F * rA * gAlpha,
                  24 + (k % 12),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  StellarisParticles.Shape.STAR_CORE
               );
            }
         }
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, StellarisRibbons ribbons) {
      if (this.isCinematicFullySuppressed()) {
         return;
      }
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.01F || (this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2 && st >= SevenStarPattern.TICK_SILENCE_START)) {
         return;
      }
      float rateScale = SkyRenderBudget.current().particleRateScale();
      float phase = StellarisPhaseState.bladePhase();
      float implosionFade = (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2)
         ? 1.0F
         : (1.0F - smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st));
      float redrawFade = (1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.TICK_REDRAW_START + 18.0F, st)) * implosionFade;
      if (redrawFade <= 0.01F) {
         return;
      }
      int cCyan = blendRgb(COL_CYAN, COL_MAGENTA, phase * 0.65F);
      int cGold = blendRgb(COL_GOLD, COL_CRIMSON, phase * 0.50F);

      // 1. A1 施法者背后 → 升空浑天仪 3 股双螺旋牵引丝带（0~22t）
      if (st < 23.0F) {
         float ascAlpha = smoothstep(0.0F, 3.0F, st) * (1.0F - smoothstep(15.0F, 22.5F, st)) * gAlpha;
         if (ascAlpha > 0.02F) {
            Vec3 armPos = this.armillaryWorldPos(st);
            int strands = rateScale < 0.65F ? 2 : 3;
            for (int s = 0; s < strands; s++) {
               double ang = this.etchClock * 2.4 + s * (Math.PI * 2.0 / strands);
               Vec3 ctrl = new Vec3(Math.cos(ang) * 4.2, 3.2, Math.sin(ang) * 4.2);
               ribbons.addCurvedRibbon(
                  frame,
                  this.cachedCasterOrigin,
                  armPos,
                  ctrl,
                  10,
                  0.14F,
                  (s == 0) ? cGold : cCyan,
                  2.45F,
                  ascAlpha * 0.82F,
                  StellarisRibbons.Style.CELESTIAL_SIPHON,
                  (this.seed01 + s * 0.31F) % 1.0F
               );
            }
         }
      }

      // 2. A3 黑洞吸积盘 6 股螺旋虹吸能量丝带（28~164t，经 HeavyAux 真前后绕行视界！）
      float bhR = this.currentBlackHoleRadius(st);
      if (st >= 28.0F && bhR > 0.8F && redrawFade > 0.02F) {
         Vec3 bhCenter = this.currentBlackHoleCenter(st);
         Vector3f axis = this.computeBlackHoleAxis(st);
         Vector3f u = new Vector3f();
         Vector3f v = new Vector3f();
         buildOrthoBasis(axis, u, v);

         int strands = rateScale < 0.65F ? 4 : 6;
         float env = smoothstep(28.0F, 36.0F, st) * gAlpha * redrawFade;
         for (int i = 0; i < strands; i++) {
            double a0 = (Math.PI * 2.0 * i / strands) + this.etchClock * 0.42;
            double a1 = a0 + 1.95;
            double rOut = bhR * 3.45;
            double rIn = bhR * 1.18;

            Vec3 start = bhCenter.add(
               (u.x * Math.cos(a0) + v.x * Math.sin(a0)) * rOut + axis.x * Math.sin(a0 * 1.5) * bhR * 0.62,
               (u.y * Math.cos(a0) + v.y * Math.sin(a0)) * rOut + axis.y * Math.sin(a0 * 1.5) * bhR * 0.62,
               (u.z * Math.cos(a0) + v.z * Math.sin(a0)) * rOut + axis.z * Math.sin(a0 * 1.5) * bhR * 0.62
            );
            Vec3 end = bhCenter.add(
               (u.x * Math.cos(a1) + v.x * Math.sin(a1)) * rIn + axis.x * Math.cos(a1 * 1.2) * bhR * 0.25,
               (u.y * Math.cos(a1) + v.y * Math.sin(a1)) * rIn + axis.y * Math.cos(a1 * 1.2) * bhR * 0.25,
               (u.z * Math.cos(a1) + v.z * Math.sin(a1)) * rIn + axis.z * Math.cos(a1 * 1.2) * bhR * 0.25
            );
            Vec3 ctrl = new Vec3(
               (u.x * Math.sin(a0 + 0.8) - v.x * Math.cos(a0 + 0.8)) * bhR * 1.38 + axis.x * 0.7,
               (u.y * Math.sin(a0 + 0.8) - v.y * Math.cos(a0 + 0.8)) * bhR * 1.38 + axis.y * 0.7,
               (u.z * Math.sin(a0 + 0.8) - v.z * Math.cos(a0 + 0.8)) * bhR * 1.38 + axis.z * 0.7
            );
            int rgb = (i % 3 == 0) ? cCyan : ((i % 3 == 1) ? COL_VIOLET : cGold);
            StellarisRibbons.Style style = (i % 2 == 0) ? StellarisRibbons.Style.CELESTIAL_SIPHON : StellarisRibbons.Style.FLOWING_PULSE;
            ribbons.addCurvedRibbon(frame, start, end, ctrl, 12, 0.11F, rgb, 2.85F, 0.78F * env, style, i * 0.163F);
         }
      }

      // 3. 七星地面浮雕环 → 天顶奇点星轨共振丝带（4~168t）
      if (st >= 4.0F && redrawFade > 0.02F) {
         Vec3 topAnchor = this.armillaryWorldPos(st);
         int segSteps = rateScale < 0.65F ? 6 : 8;
         for (int i = 0; i < STAR_COUNT; i++) {
            float ig = this.starIgnite(st, i);
            if (ig <= 0.12F) {
               continue;
            }
            float wp = this.starWavePulse(st, i);
            Vec3 base = this.starGroundPos[i].add(0.0, 1.55, 0.0);
            Vec3 outward = base.subtract(this.groundCenter);
            Vec3 horiz = new Vec3(outward.x, 0.0, outward.z);
            if (horiz.lengthSqr() > 1.0E-4) {
               horiz = horiz.normalize();
            }
            double sway = Math.sin(this.etchClock * 1.15 + i * 1.2) * 2.4;
            Vec3 ctrl = new Vec3(
               horiz.x * 5.2 - horiz.z * sway,
               6.5,
               horiz.z * 5.2 + horiz.x * sway
            );
            float alpha = (0.24F + 0.62F * wp) * ig * gAlpha * redrawFade;
            float width = 0.090F + 0.15F * wp;
            int rgb = (wp > 0.25F) ? COL_WHITE : ((i % 2 == 0) ? cCyan : cGold);
            ribbons.addCurvedRibbon(
               frame,
               base,
               topAnchor,
               ctrl,
               segSteps,
               width,
               rgb,
               1.65F + 2.45F * wp,
               alpha,
               (wp > 0.20F) ? StellarisRibbons.Style.FLOWING_PULSE : StellarisRibbons.Style.CELESTIAL_SIPHON,
               (this.seed01 + i * 0.137F) % 1.0F
            );
         }
      }

      // 4. A4 StellarisStarlink 近邻星座星链倒灌（纤细星青/电紫丝流环绕黑洞外缘下方升腾，杜绝刺眼纯白三角线框）
      if (this.slCount >= 2 && redrawFade > 0.02F) {
         int slPrimary = blendRgb(COL_CYAN, COL_BLUE, 0.42F);
         int slSecondary = blendRgb(COL_VIOLET, COL_CYAN, 0.35F);
         int maxNeighbors = SkyRenderBudget.current().concurrentLoad() > 1.8F ? 1 : 2;
         lastStarlinkEdges += StellarisStarlink.emitConstellation(
            frame,
            ribbons,
            this.starlinkScratch,
            this.slCount,
            this.slX,
            this.slY,
            this.slZ,
            this.slAlpha,
            this.slSeed,
            1.8F,
            9.2F,
            maxNeighbors,
            0.036F,
            slPrimary,
            slSecondary,
            1.45F,
            gAlpha * redrawFade * 0.58F,
            StellarisRibbons.Style.CELESTIAL_SIPHON
         );
      }
   }

   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      beginTelemetryFrameIfNeeded();
      float st = this.storyTick(frame.partialTick);
      this.recordPrimaryFocusTelemetry(frame.camera, st);
      float gAlpha = this.globalAlpha(frame.partialTick) * (1.0F - this.cinematicSuppression);
      if (gAlpha <= 0.005F) {
         return;
      }
      boolean isCaster = this.isLocalCaster();
      float prox = this.spectatorProximity(frame.camera);
      float spectatorGentle = isCaster ? 1.0F : (prox * 0.35F);
      float spectatorEnv = isCaster ? 1.0F : Math.max(0.18F, prox);
      float phase = StellarisPhaseState.bladePhase();
      float nuc = nucleationPulse(st);
      float bhBirthPulse = (this.showcaseMode != ShowcaseMode.FAST_A1A2 && st >= 26.5F && st <= 37.0F)
         ? (float)Math.exp(-Math.pow((st - 29.5F) / 3.0F, 2.0))
         : 0.0F;
      float redrawFade = 1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.TICK_REDRAW_START + 22.0F, st);
      boolean allowClimax = this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2;
      Vec3 groundCore = this.groundCenter.add(0.0, 2.5, 0.0);

      // 计算当前最近一发贯地星矢的瞬态闪光脉冲
      float spearImpactPulse = 0.0F;
      if (this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_A1A2) {
         for (int w = 0; w < VOLLEY_WAVES; w++) {
            float dt = st - (SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP);
            if (dt >= -0.3F && dt <= 3.2F) {
               float p = (dt < 0.0F) ? smoothstep(-0.3F, 0.0F, dt) : (1.0F - smoothstep(0.0F, 3.2F, dt));
               spearImpactPulse = Math.max(spearImpactPulse, p);
            }
         }
      }

      // A5/A6 关键光学包络：坠地冲击、极速内爆、5t 死寂针尖奇点与 134t 超新星大爆裂
      float plungeImpactPulse = (allowClimax && st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st <= 123.0F)
         ? (float)Math.exp(-(st - SevenStarPattern.TICK_PLUNGE_IMPACT) * 0.42F)
         : 0.0F;
      float singStr = allowClimax ? this.pinpointSingularityStrength(st) : 0.0F;
      float rawDarkVeil = allowClimax ? this.selectiveDarkVeilStrength(st, gAlpha) : 0.0F;
      // Step 7.4 联机旁观者礼仪：施法者享 100% 绒黑暗帷幕；圈内旁观者上限 0.52 随距衰减，圈外远距旁观者不黑屏打断建造/战斗
      float darkVeil = isCaster ? rawDarkVeil : Math.min(0.52F, rawDarkVeil * prox);
      lastDarkVeil = Math.max(lastDarkVeil, darkVeil);
      if (darkVeil > 0.003F) {
         optics.addSelectiveDarkVeil(darkVeil);
      }

      float climaxAge = allowClimax ? (st - SevenStarPattern.TICK_FINAL_RECKONING) : -1.0F;
      float climaxPulse = (climaxAge >= 0.0F && climaxAge <= 26.0F)
         ? (float)Math.exp(-climaxAge * 0.16F)
         : 0.0F;

      // 1. 基准 1.0 防过曝自动曝光与泛光倍率（Step 7.4：A7 随 redrawFade 平滑回归 0.0 / 1.0，杜绝 184t 终帧跳变）
      float aeWeight = (0.62F + 0.34F * climaxPulse) * gAlpha * redrawFade * spectatorEnv;
      if (aeWeight > 0.01F) {
         optics.enableAutoExposure(aeWeight, 0.46F, 0.34F, 0.56F);
      }
      float bloomBoost = (0.12F + 0.28F * nuc + 0.24F * bhBirthPulse + 0.14F * spearImpactPulse + 0.42F * plungeImpactPulse + 0.72F * climaxPulse) * redrawFade * spectatorEnv;
      optics.addBloomMultiplier(1.0F + bloomBoost);

      // 2. 天顶黑洞/爆心奇点自发光径向体积光（God Rays；5t 死寂收敛成极静微芒，134t 爆裂绽放冲天耶稣光）
      int godRgb = blendRgb(COL_CYAN, COL_MAGENTA, phase * 0.62F);
      godRgb = blendRgb(godRgb, COL_GOLD, Math.max(bhBirthPulse, climaxPulse) * 0.45F);
      godRgb = blendRgb(godRgb, COL_WHITE, Math.max(nuc, climaxPulse) * 0.55F);
      Vec3 lightFocus = st < 16.0F ? this.armillaryWorldPos(st) : (st >= SevenStarPattern.TICK_IMPLOSION_START && allowClimax ? groundCore : this.currentBlackHoleCenter(st));
      float godStr = (0.42F + 0.34F * nuc + 0.36F * bhBirthPulse + 0.45F * plungeImpactPulse + 1.05F * climaxPulse)
         * (1.0F - darkVeil * 0.78F) * gAlpha * redrawFade * spectatorEnv;
      if (godStr > 0.02F) {
         optics.addGodRaySource(frame, lightFocus, godStr, 0.964F, godRgb);
      }

      // 3. 水平变形星芒与克制色散（A5 5t 死寂针尖超细星芒 1.50 + A6 134t 终幕超宽变形星芒 1.85）
      float streakPeak = Math.max(
         Math.max(1.25F * nuc, Math.max(0.95F * bhBirthPulse, 0.58F * spearImpactPulse)),
         Math.max(1.10F * plungeImpactPulse, Math.max(1.50F * singStr, 1.85F * climaxPulse))
      );
      if (streakPeak > 0.03F) {
         int streakRgb = (singStr > 0.35F)
            ? blendRgb(COL_CYAN, COL_WHITE, 0.72F)
            : (climaxPulse > 0.25F ? blendRgb(COL_CYAN, COL_GOLD, 0.38F) : blendRgb(COL_BLUE, COL_MAGENTA, phase * 0.55F));
         float streakThresh = (singStr > 0.35F || climaxPulse > 0.25F) ? 1.15F : 1.38F;
         optics.addAnamorphicStreak(streakPeak * gAlpha * spectatorEnv, streakThresh, streakRgb);
         optics.addAberration((0.24F * nuc + 0.18F * bhBirthPulse + 0.08F * spearImpactPulse + 0.32F * plungeImpactPulse + 0.85F * climaxPulse) * gAlpha * spectatorGentle);
      }

      // 4. A6 134.0t 帧级同步：VACUUM_CLIMAX 冲击帧与 Hold-Frame 严格施法者专属（取消态零触发），FOV/缩放模糊/屏闪按旁观距离柔和礼仪衰减
      if (!this.isCancelling() && allowClimax && climaxAge >= 0.0F) {
         float curRealAge = this.age(frame.partialTick);
         if (this.climaxRealAgeStart < 0.0F) {
            this.climaxRealAgeStart = curRealAge;
         }
         float realClimaxTicks = Math.max(0.0F, curRealAge - this.climaxRealAgeStart);
         float elapsedSec = realClimaxTicks * 0.05F;
         if (isCaster) {
            if (elapsedSec <= 0.68F) {
               float impEnv = 1.0F - smoothstep(0.42F, 0.68F, elapsedSec);
               optics.requestImpactFrame(ImpactFrameSequencer.Preset.VACUUM_CLIMAX, elapsedSec, impEnv * gAlpha);
            }
            if (!this.holdFrameTriggered && realClimaxTicks <= 2.5F) {
               this.holdFrameTriggered = true;
               optics.triggerHoldFrame(0.82F * gAlpha, 1.15F, 0xE4FBFF);
            }
         }
         if (climaxAge <= 14.0F && spectatorGentle > 0.01F) {
            float zoomAmt = (float)Math.exp(-climaxAge * 0.24F) * 0.88F * gAlpha * spectatorGentle;
            optics.addZoomBlur(frame, groundCore, zoomAmt);
            float fovPush = (float)Math.exp(-climaxAge * 0.22F) * 0.145F * gAlpha * spectatorGentle;
            optics.addFovKick(fovPush);
         }
         if (realClimaxTicks <= 4.5F && spectatorGentle > 0.01F) {
            float flashEnv = (1.0F - smoothstep(0.0F, 4.5F, realClimaxTicks)) * 0.62F * gAlpha * spectatorGentle;
            optics.addFlash(0xECF9FF, flashEnv);
         }
      } else if (!this.isCancelling() && allowClimax && st >= SevenStarPattern.TICK_IMPLOSION_START && st < SevenStarPattern.TICK_FINAL_RECKONING) {
         // 124~129t 极速内爆向心 FOV 拉弓 + 轻微向心径向拉伸；129~134t 死寂拍稳定微负焦距蓄势
         if (spectatorGentle > 0.01F) {
            float pullIn = smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st);
            optics.addFovKick(-0.115F * pullIn * gAlpha * spectatorGentle);
            if (st < SevenStarPattern.TICK_SILENCE_START) {
               optics.addZoomBlur(frame, groundCore, 0.34F * pullIn * gAlpha * spectatorGentle);
            }
         }
      } else if (!this.isCancelling() && plungeImpactPulse > 0.05F && spectatorGentle > 0.01F) {
         optics.addFovKick(0.068F * plungeImpactPulse * gAlpha * spectatorGentle);
         optics.addZoomBlur(frame, groundCore, 0.28F * plungeImpactPulse * gAlpha * spectatorGentle);
      } else if (!this.isCancelling() && this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A5A7 && st >= 11.5F && st <= 21.0F && spectatorGentle > 0.01F) {
         float pull = smoothstep(11.5F, 14.0F, st) * (1.0F - smoothstep(14.0F, 15.2F, st));
         float push = smoothstep(14.0F, 15.3F, st) * (1.0F - smoothstep(15.5F, 20.5F, st));
         optics.addFovKick((-0.038F * pull + 0.055F * push) * gAlpha * spectatorGentle);
         if (push > 0.05F) {
            optics.addZoomBlur(frame, this.groundCenter.add(0.0, 2.2, 0.0), 0.16F * push * gAlpha * spectatorGentle);
         }
      } else if (!this.isCancelling() && bhBirthPulse > 0.05F && spectatorGentle > 0.01F) {
         optics.addFovKick(0.036F * bhBirthPulse * gAlpha * spectatorGentle);
      }

      // 5. 极夜压暗与暗靛暗角（A5 死寂拍叠加冷暗丝绒暗角，A7 随重绘波退清；旁观者按距离礼仪柔化）
      float nightEnv = smoothstep(2.0F, 16.0F, st) * redrawFade * gAlpha * (isCaster ? 1.0F : prox);
      optics.addWorldDimming((0.18F + 0.08F * smoothstep(26.0F, 40.0F, st)) * nightEnv);
      optics.addVignette(0x030616, Math.max(0.24F * nightEnv, 0.56F * darkVeil));
   }

   @Override
   public float shake(FxFrame frame) {
      if (this.isCinematicFullySuppressed() || this.isCancelling()) {
         return 0.0F;
      }
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick) * (1.0F - this.cinematicSuppression);
      if (gAlpha <= 0.01F) {
         return 0.0F;
      }
      float shakeScale = this.isLocalCaster() ? 1.0F : (this.spectatorProximity(frame.camera) * 0.55F);
      if (shakeScale <= 0.01F) {
         return 0.0F;
      }
      boolean allowClimax = this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2;
      // 129~134t 5 tick 绝对死寂呼吸拍：绝对零震屏，与第 134 tick 超新星天崩地裂形成极致反差！
      if (allowClimax && st >= SevenStarPattern.TICK_SILENCE_START && st < SevenStarPattern.TICK_FINAL_RECKONING) {
         return 0.0F;
      }

      boolean playIntro = this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A5A7;
      float tearShake = playIntro ? ((1.0F - smoothstep(0.0F, 7.5F, st)) * 0.24F) : 0.0F;
      float burstShake = playIntro
         ? (smoothstep(13.6F, 14.6F, st) * (1.0F - smoothstep(14.8F, 21.5F, st)) * 0.34F)
         : 0.0F;
      float bhBirthShake = (this.showcaseMode == ShowcaseMode.FAST_A5A7 || this.showcaseMode == ShowcaseMode.FAST_A1A2)
         ? 0.0F
         : (smoothstep(26.8F, 28.4F, st) * (1.0F - smoothstep(29.0F, 35.0F, st)) * 0.32F);

      float volleyShake = 0.0F;
      if (this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_A1A2) {
         for (int w = 0; w < VOLLEY_WAVES; w++) {
            float dt = st - (SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP);
            if (dt >= 0.0F && dt <= 3.2F) {
               volleyShake = Math.max(volleyShake, (1.0F - smoothstep(0.0F, 3.2F, dt)) * 0.22F);
            }
         }
      }

      // A5 116t 黑洞轰然坠地重震 + A6 134t 超新星爆裂 trauma² 强震
      float plungeShake = 0.0F;
      float climaxShake = 0.0F;
      if (allowClimax) {
         if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_SILENCE_START) {
            float dtP = st - SevenStarPattern.TICK_PLUNGE_IMPACT;
            float baseP = (float)Math.exp(-dtP * 0.28F) * 0.68F;
            float rumble = smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START - 0.8F, st) * 0.26F;
            plungeShake = Math.max(baseP, rumble);
         }
         if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= 156.0F) {
            float dtC = st - SevenStarPattern.TICK_FINAL_RECKONING;
            float decay = 1.0F - Mth.clamp(dtC / 22.0F, 0.0F, 1.0F);
            climaxShake = decay * decay * 0.96F;
         }
      }

      return Math.max(
         Math.max(Math.max(tearShake, burstShake), Math.max(bhBirthShake, volleyShake)),
         Math.max(plungeShake, climaxShake)
      ) * gAlpha * shakeScale;
   }

   private static void buildOrthoBasis(Vector3f axis, Vector3f outU, Vector3f outV) {
      if (Math.abs(axis.y) < 0.92F) {
         outU.set(0.0F, 1.0F, 0.0F).cross(axis).normalize();
      } else {
         outU.set(1.0F, 0.0F, 0.0F).cross(axis).normalize();
      }
      outV.set(axis).cross(outU).normalize();
   }

   private static Vec3 probeGroundY(@Nullable ClientLevel level, Vec3 approx, double upRange, double downRange) {
      if (level == null) {
         return approx;
      }
      double topY = Math.min(level.getMaxBuildHeight() - 2.0, approx.y + upRange);
      double botY = Math.max(level.getMinBuildHeight() + 1.0, approx.y - downRange);
      BlockHitResult hit = level.clip(new ClipContext(
         new Vec3(approx.x, topY, approx.z),
         new Vec3(approx.x, botY, approx.z),
         ClipContext.Block.COLLIDER,
         ClipContext.Fluid.NONE,
         null
      ));
      if (hit.getType() == HitResult.Type.BLOCK) {
         return new Vec3(approx.x, hit.getLocation().y, approx.z);
      }
      return approx;
   }

   /** Step 7.4：5 点十字头顶净空探测（排序取第 4 高值，既防单棵树枝误判室内，又防洞顶单格天窗漏判洞穴）。 */
   private static double probeCeilingClearanceRobust(@Nullable ClientLevel level, Vec3 ground, float zoneRadius) {
      if (level == null) {
         return 92.0;
      }
      double spread = Math.min(8.0, Math.max(3.5, zoneRadius * 0.25));
      double[] samples = new double[5];
      samples[0] = probeCeilingY(level, ground, 92.0) - ground.y;
      samples[1] = probeCeilingY(level, ground.add(spread, 0.0, 0.0), 92.0) - ground.y;
      samples[2] = probeCeilingY(level, ground.add(-spread, 0.0, 0.0), 92.0) - ground.y;
      samples[3] = probeCeilingY(level, ground.add(0.0, 0.0, spread), 92.0) - ground.y;
      samples[4] = probeCeilingY(level, ground.add(0.0, 0.0, -spread), 92.0) - ground.y;
      Arrays.sort(samples);
      return Math.max(4.0, samples[3]);
   }

   private static double probeCeilingY(@Nullable ClientLevel level, Vec3 ground, double maxProbe) {
      if (level == null) {
         return ground.y + maxProbe;
      }
      double startY = Math.min(level.getMaxBuildHeight() - 3.0, ground.y + 2.2);
      double endY = Math.min(level.getMaxBuildHeight() - 1.0, ground.y + maxProbe);
      if (endY <= startY + 2.0) {
         return endY;
      }
      BlockHitResult hit = level.clip(new ClipContext(
         new Vec3(ground.x, startY, ground.z),
         new Vec3(ground.x, endY, ground.z),
         ClipContext.Block.COLLIDER,
         ClipContext.Fluid.NONE,
         null
      ));
      if (hit.getType() == HitResult.Type.BLOCK) {
         return hit.getLocation().y;
      }
      return endY;
   }

   private static float positiveMod64(double value) {
      double m = value - Math.floor(value / 64.0) * 64.0;
      return (float)m;
   }

   private static float fract(float x) {
      return x - (float)Math.floor(x);
   }

   private static float smoothstep(float edge0, float edge1, float x) {
      if (edge1 <= edge0) {
         return x >= edge1 ? 1.0F : 0.0F;
      }
      float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   private static float quinticEase(float t) {
      float x = Mth.clamp(t, 0.0F, 1.0F);
      return x * x * x * (x * (x * 6.0F - 15.0F) + 10.0F);
   }

   private static float hash01(long seed, int salt) {
      long z = seed + 0x9E3779B97F4A7C15L * (salt + 1L);
      z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
      z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
      z = z ^ (z >>> 31);
      return (float)(((z >>> 11) & 0x1FFFFFFFFFFFFFL) / (double)(1L << 53));
   }

   private static int blendRgb(int rgbA, int rgbB, float t) {
      float k = Mth.clamp(t, 0.0F, 1.0F);
      int r = Mth.clamp(Math.round(((rgbA >> 16) & 255) * (1.0F - k) + ((rgbB >> 16) & 255) * k), 0, 255);
      int g = Mth.clamp(Math.round(((rgbA >> 8) & 255) * (1.0F - k) + ((rgbB >> 8) & 255) * k), 0, 255);
      int b = Mth.clamp(Math.round((rgbA & 255) * (1.0F - k) + (rgbB & 255) * k), 0, 255);
      return (r << 16) | (g << 8) | b;
   }
}
