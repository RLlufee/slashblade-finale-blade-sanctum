package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.SkyRenderBudget;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisCloudSuppression;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisReliefArray;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisSkyRequest;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisWorldCapture;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisStarlink;
import QWQ.QingYi.annihilationblade.stellaris.pattern.SevenStarPattern;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * SA「真空衰变·坍缩（Vacuum Decay Collapse）」星穹引擎客户端主演艺编排器（Step 7.1 A1/A2 + Step 7.2 A3/A4 完整耦合）。
 * <p>
 * 完整协同星穹引擎 v4.2 多阶段帧图：
 * <ul>
 *   <li><b>Stage 2e SKY（先于黑洞）</b>：360° 全天立体体积星海穹顶 + 1/2 分辨率 2×2 棋盘 Beer-Powder 银边体积云洞；</li>
 *   <li><b>Stage 3 HEAVY_MRT（同屏上限 1）</b>：A3 电影级史瓦西测地线黑洞（实时耦合 {@link StellarisWorldCapture} 三轨捕获、
 *       {@code BobOffset} 零抖动、{@code CaptureMeta.w} 零白昼蓝天渗边与 {@code CaptureMeta.y} 动态相变）；</li>
 *   <li><b>Stage 2d RELIEF</b>：Slot 0 巨型三轴浑天仪自施法者背后螺旋升空并在 A3 倾斜 32° 斜抱黑洞视界前后穿插，
 *       Slots 1..7 点亮 7 座贴地星座 3D 圆管浮雕环；</li>
 *   <li><b>Stage 2a/2b/2c+ CUSTOM / WARP / VEIL</b>：A2 48×28 6 波长薄膜虹彩真空泡 + A4 14 波 ZSWJ 三层分桶分层星矢
 *       （切向热浪 {@code WARP} / 写共享 D24 暗核晶矛 / 读共享 D24 白热芯与 6 波长切地激波环）+ {@code StarSeaVeilManager}
 *       模式 D 立体星海光幕尾迹 + {@link StellarisLightningRenderer} {@code octLod} 3D 体积天雷；</li>
 *   <li><b>Stage 4 SCENE（双输出 SceneEmit）</b>：{@code st_vacuum_domain}（六边形晶格/45° 星轨/光年读数/量子蓝图大地/球面折射）
 *       → {@code st_vacuum_aurora}（360° 双层域扭曲极光帷幕软穿插山川与高空极光冠）；</li>
 *   <li><b>Stage 5 PARTICLES / RIBBONS</b>：绕黑洞高速开普勒吸积星尘、6 股吸积虹吸丝带与 {@link StellarisStarlink}
 *       64 节点螺旋倒灌星座星链（自动接入 {@code SceneDepth + ReliefMeta + HeavyAux} 四重真前后互穿）。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class VacuumCollapseFx extends StellarisEffect {
   public enum ShowcaseMode {
      LIVE(SevenStarPattern.DEFAULT_DURATION),
      SLOW_FULL(320),
      FAST_A3A4(240);

      final int durationTicks;

      ShowcaseMode(int durationTicks) {
         this.durationTicks = durationTicks;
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
   private static boolean lastBlackHoleActive;
   private static boolean lastAuroraActive;
   private static int lastActiveSpears;
   private static int lastActiveLightning;
   private static int lastStarlinkEdges;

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
   private final boolean enclosedSpace;
   private final float ceilingClearance;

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

   // Step 7.3 预留：130t 服务端静默广播的待清算活体目标缓存
   private int[] precapturedVictimIds = new int[0];
   private int[] precapturedVictimMeta = new int[0];

   // Step 8 预留：电影级摄影机编导接管状态位
   private boolean cinematicHandoffActive;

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

      double ceilingY = probeCeilingY(probeLevel, this.groundCenter, 92.0);
      double clearance = ceilingY - this.groundCenter.y;
      this.enclosedSpace = clearance < 58.0;
      this.ceilingClearance = (float)Math.max(8.0, clearance);

      double zenithHeight = this.enclosedSpace
         ? Mth.clamp(clearance - 7.5, 10.0, 46.0)
         : Math.min(46.0 * Math.min(1.15, 0.88 + 0.14 * this.visualScale), clearance - 6.0);
      this.zenithSingularity = new Vec3(this.groundCenter.x, this.groundCenter.y + Math.max(10.0, zenithHeight), this.groundCenter.z);
      this.cachedCasterOrigin = this.groundCenter.add(0.0, 1.55, 0.0);

      double skyDirHeight = Math.max(36.0, this.zenithSingularity.y - this.groundCenter.y);
      for (int i = 0; i < STAR_COUNT; i++) {
         Vec3 offset = SevenStarPattern.starAnchorOffset(seed, i, this.zoneRadius);
         Vec3 approx = new Vec3(this.groundCenter.x + offset.x, this.groundCenter.y, this.groundCenter.z + offset.z);
         this.starGroundPos[i] = probeGroundY(probeLevel, approx, 10.0, 14.0);
         this.starSkyDirs[i] = SevenStarPattern.starSkyDirection(seed, i, this.zoneRadius, skyDirHeight);
         this.starTargetLy[i] = SevenStarPattern.starDistanceLightYears(seed, i);
      }

      // 预计算 14 波共享种子星矢的精确落点（与服务端 SevenStarPattern.waveImpactPos 100% 同源）与高空发射锚点
      double maxLaunchY = this.enclosedSpace
         ? Math.max(this.groundCenter.y + 9.0, ceilingY - 2.2)
         : Math.min(probeLevel != null ? (probeLevel.getMaxBuildHeight() - 3.0) : (this.zenithSingularity.y + 18.0), this.zenithSingularity.y + 14.0);
      for (int w = 0; w < VOLLEY_WAVES; w++) {
         int starIdx = w % STAR_COUNT;
         int round = w / STAR_COUNT;
         Vec3 rawImpact = SevenStarPattern.waveImpactPos(seed, w, this.groundCenter, this.zoneRadius);
         this.waveImpactGround[w] = probeGroundY(probeLevel, rawImpact, 10.0, 14.0);

         Vec3 starOff = SevenStarPattern.starAnchorOffset(seed, starIdx, this.zoneRadius);
         double skyScale = (round == 0) ? 1.06 : 0.78;
         double launchY = Math.min(maxLaunchY, this.zenithSingularity.y + (round == 0 ? 4.5 : -2.0) + (starIdx % 2) * 3.8);
         this.waveLaunchSky[w] = new Vec3(
            this.groundCenter.x + starOff.x * skyScale,
            Math.max(this.groundCenter.y + 9.0, launchY),
            this.groundCenter.z + starOff.z * skyScale
         );
         this.waveSeeds[w] = hash01(seed, 1200 + w * 23);

         StarSpearMeshBuilder.SpearSnapshot snap = new StarSpearMeshBuilder.SpearSnapshot();
         snap.launchWorld = this.waveLaunchSky[w];
         snap.impactWorld = this.waveImpactGround[w];
         snap.seed01 = this.waveSeeds[w];
         snap.visualScale = this.visualScale;
         this.spearSnapshots.add(snap);
      }

      this.refreshCasterAnchor(probeLevel, 0.0F);
      activeInstances++;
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

   /** 纯客户端调试与慢赏验收场工厂（支持 {@code SLOW_FULL / FAST_A3A4 / LIVE} 三种节奏）。 */
   public static VacuumCollapseFx createShowcase(
      @Nullable ClientLevel level,
      Vec3 center,
      float zoneRadius,
      int casterId,
      ShowcaseMode mode
   ) {
      ShowcaseMode useMode = mode != null ? mode : ShowcaseMode.SLOW_FULL;
      long seed = System.nanoTime() ^ 0x57E11A215A72L;
      return new VacuumCollapseFx(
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
   }

   /** 兼容 Step 7.1 布尔签名。 */
   public static VacuumCollapseFx createShowcase(
      @Nullable ClientLevel level,
      Vec3 center,
      float zoneRadius,
      int casterId,
      boolean slowMotion
   ) {
      return createShowcase(level, center, zoneRadius, casterId, slowMotion ? ShowcaseMode.SLOW_FULL : ShowcaseMode.LIVE);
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

   public static void resetDiagnostics() {
      activeInstances = 0;
      lastActLabel = "IDLE";
      lastDomainFrameSeq = -1;
      domainSubmittedThisFrame = 0;
      lastBlackHoleActive = false;
      lastAuroraActive = false;
      lastActiveSpears = 0;
      lastActiveLightning = 0;
      lastStarlinkEdges = 0;
   }

   public void setCinematicHandoffActive(boolean active) {
      this.cinematicHandoffActive = active;
   }

   public boolean isCinematicHandoffActive() {
      return this.cinematicHandoffActive;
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
      this.spearBuilder.destroy();
      activeInstances = Math.max(0, activeInstances - 1);
      if (activeInstances == 0) {
         lastActLabel = "IDLE";
         lastBlackHoleActive = false;
         lastAuroraActive = false;
         lastActiveSpears = 0;
         lastActiveLightning = 0;
         lastStarlinkEdges = 0;
      }
   }

   @Override
   public void onSustainedStart(int duration) {
      if (duration > 0 && this.showcaseMode == ShowcaseMode.LIVE) {
         this.lifetime = Math.max(40, duration);
      }
   }

   @Override
   public void onSustainedStop() {
      this.releaseManagedVeils(0.45F);
      this.beginCancelFade(16);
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
      }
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
    *   <li>{@code LIVE (184t)}：严格 1:1 对齐服务端 {@link SevenStarPattern} 拍点；</li>
    *   <li>{@code SLOW_FULL (320t)}：0~72t 演播 A1+A2+A3 诞生（0→40t），72~272t 以 ~1.8× 慢放演播 A3 黑洞/极光 + 全部 14 波 A4 七星星幕齐射（40→98t），272~320t 重绘收尾；</li>
    *   <li>{@code FAST_A3A4 (240t)}：0~16t 迅速就位星穹/云洞并引爆 A3 黑洞（28→42t），16~208t 慢赏全部 14 波 A4 齐射与星链（42→98t），208~240t 重绘收尾。</li>
    * </ul>
    */
   private float storyTick(float partialTick) {
      float t = Math.max(0.0F, this.age(partialTick));
      if (this.showcaseMode == ShowcaseMode.LIVE) {
         return t;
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
      // SLOW_FULL (320t)
      if (t <= 72.0F) {
         return (t / 72.0F) * 40.0F;
      }
      if (t <= 272.0F) {
         return 40.0F + ((t - 72.0F) / 200.0F) * 72.0F;
      }
      float tail = Mth.clamp((t - 272.0F) / 48.0F, 0.0F, 1.0F);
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
      if (st < 104.0F) {
         return "A4:七星星幕齐射";
      }
      if (st < 134.0F) {
         return "A5:奇点预备";
      }
      if (st < 160.0F) {
         return "A6:余晖星穹";
      }
      return "A7:现实重绘";
   }

   /** A3 天穹史瓦西黑洞当前世界坐标（使用单调渲染时钟驱动微浮，确保慢赏模式跨幕零跳变；Step 7.3 叠加 96~116t 坠地轨迹）。 */
   private Vec3 currentBlackHoleCenter(float st) {
      double bob = Math.sin(this.etchClock * 1.35 + this.seed01 * 6.283) * 0.35;
      return new Vec3(this.zenithSingularity.x, this.zenithSingularity.y + bob, this.zenithSingularity.z);
   }

   /** A3 天穹史瓦西黑洞当前物理基准半径 R（露天 ~5.4m×scale，洞穴按净空等比防穿顶）。 */
   private float currentBlackHoleRadius(float st) {
      if (st < 26.2F) {
         return 0.0F;
      }
      float baseR = Mth.clamp(5.4F * this.visualScale, 3.8F, 7.6F);
      if (this.enclosedSpace) {
         baseR = Math.min(baseR, Math.max(2.0F, this.ceilingClearance * 0.19F));
      }
      float birthT = smoothstep(26.2F, 37.0F, st);
      float birthEase = 1.0F - (float)Math.pow(1.0F - birthT, 2.6);
      float closeT = smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.DEFAULT_DURATION - 4.0F, st);
      float closeScale = 1.0F - 0.94F * (closeT * closeT * closeT);
      return baseR * (0.06F + 0.94F * birthEase) * closeScale;
   }

   private float blackHoleFadeEnv(float st, float gAlpha) {
      if (st < 26.2F) {
         return 0.0F;
      }
      float fadeIn = smoothstep(26.2F, 31.5F, st);
      float closeRemain = 1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.DEFAULT_DURATION - 2.0F, st);
      return fadeIn * closeRemain * closeRemain * gAlpha;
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
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || st < 11.8F || st > 49.0F) {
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

   /** 刷新本帧全部 14 发星矢动画状态并按需构建 3 桶 VBO。 */
   private void syncSpearsAndBuild(FxFrame frame) {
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
      lastActiveSpears = activeCount;
      this.spearBuilder.ensureBuiltForFrame(StellarisManager.renderFrameSeq(), frame, this.spearSnapshots);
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
         while (this.managedVeilIds.size() > MAX_MANAGED_VEILS) {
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
      lastActLabel = actLabelFor(st);

      // 1. 临时隐藏原版平直方云
      if (!this.isCancelling() && gAlpha > 0.05F) {
         StellarisCloudSuppression.requestSuppress(4);
      }

      // 2. 联动无尽星空动态相变（A3~A4 全程推高至 0.96~1.0）与常驻浑天仪翼展超频
      float nuc = nucleationPulse(st);
      float bhSurge = smoothstep(26.0F, 36.0F, st);
      if (gAlpha > 0.10F && st < SevenStarPattern.TICK_REDRAW_START) {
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
      if (st < 19.0F) {
         this.refreshCasterAnchor(level, 0.0F);
      }

      // 4. A4 14 波事件触发：模式 D 星海光幕编织 + 贯地星链节点注入 + 调试空间音效
      if (!this.isCancelling() && gAlpha > 0.05F) {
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
                     0.62F, 0.86F + (w % 7) * 0.06F, false
                  );
               }
            }
         }
      }

      // 5. 推进开普勒星链倒灌节点；A7 重绘期收拢全部模式 D 光幕
      this.tickStarlinkNodes(st);
      if (st >= SevenStarPattern.TICK_REDRAW_START - 2.0F) {
         this.releaseManagedVeils(0.55F);
      }

      // 6. 调试沙盒空间声景提示（实战由服务端发声）
      if (this.debugShowcase && !this.isCancelling()) {
         if (!this.playedA1Cue && st >= 0.5F && this.showcaseMode != ShowcaseMode.FAST_A3A4) {
            this.playedA1Cue = true;
            level.playLocalSound(
               this.groundCenter.x, this.groundCenter.y + 4.0, this.groundCenter.z,
               SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.85F, 0.62F, false
            );
         }
         if (!this.playedA2NucleationCue && st >= 12.2F && this.showcaseMode != ShowcaseMode.FAST_A3A4) {
            this.playedA2NucleationCue = true;
            level.playLocalSound(
               this.groundCenter.x, this.groundCenter.y + 2.5, this.groundCenter.z,
               SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.95F, 1.45F, false
            );
         }
         if (!this.playedA2BurstCue && st >= 14.3F && this.showcaseMode != ShowcaseMode.FAST_A3A4) {
            this.playedA2BurstCue = true;
            level.playLocalSound(
               this.groundCenter.x, this.groundCenter.y + 2.5, this.groundCenter.z,
               SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.52F, 0.54F, false
            );
         }
         if (!this.playedA3BlackHoleCue && st >= 27.5F) {
            this.playedA3BlackHoleCue = true;
            level.playLocalSound(
               this.zenithSingularity.x, this.zenithSingularity.y, this.zenithSingularity.z,
               SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 0.72F, 0.58F, false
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
      // 提前 3t 预热三轨世界捕获，令黑洞 28t 诞生瞬间 3×2 周边世界图集已就绪
      if (gAlpha <= 0.01F || st < 23.0F || st >= SevenStarPattern.DEFAULT_DURATION - 4.0F) {
         return null;
      }
      float bhR = Math.max(3.5F, this.currentBlackHoleRadius(Math.max(st, 36.0F)));
      float capR = Math.min((float)quality.captureRadius(), Math.max(58.0F, bhR * 22.0F));
      return new StellarisWorldCapture.Request(this.currentBlackHoleCenter(st), capR, quality.captureEntities());
   }

   @Override
   public void collectSkyRequests(FxFrame frame, StellarisQuality.Spec quality, StellarisSkyRequest out) {
      float st = this.storyTick(frame.partialTick);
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

      boolean cloudPassAllowed = !this.enclosedSpace && StellarisPipeline.INSTANCE.cloudHoleAllowed(quality);
      boolean analyticalCloudFallback = !this.enclosedSpace && !cloudPassAllowed;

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
         analyticalCloudFallback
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
      if (out.size() >= StellarisReliefArray.MAX_ARRAYS) {
         return;
      }
      this.advanceContinuousClocks(frame.partialTick);
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.005F) {
         return;
      }
      if (st < 19.0F) {
         this.refreshCasterAnchor(Minecraft.getInstance().level, frame.partialTick);
      }

      float phase = StellarisPhaseState.bladePhase();
      float nuc = nucleationPulse(st);
      float redrawFade = 1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.TICK_REDRAW_START + 16.0F, st);

      // Slot 0：A1 升空天顶浑天仪 → A3 黑洞诞生时保持绝对水平正圆并外扩至吸积盘外围、中心平滑掏空，
      // 化作宏伟庄严的苍穹天文星盘稳稳环抱整颗史瓦西黑洞（零歪斜、零内环糊挡视界！）
      float ascentT = quinticEase(smoothstep(0.0F, 16.5F, st));
      float bhEmbraceT = smoothstep(25.0F, 37.0F, st);
      float targetGrandR = Mth.clamp(17.5F * this.visualScale, 13.0F, 22.0F);
      float bhR = this.currentBlackHoleRadius(Math.max(st, 37.0F));
      float bhRingR = Math.max(22.5F, bhR * 4.65F);
      if (this.enclosedSpace) {
         targetGrandR = Math.min(targetGrandR, Math.max(5.5F, this.ceilingClearance * 0.42F));
         bhRingR = Math.min(bhRingR, Math.max(7.5F, this.ceilingClearance * 0.56F));
      }
      float armillaryR = Mth.lerp(bhEmbraceT, Mth.lerp(ascentT, 1.85F, targetGrandR), bhRingR);
      // A3 时略置于黑洞中心上方 +0.45*bhR，令黑洞事件视界、光子环与多普勒吸积盘居最前景称王
      Vec3 armillaryPos = this.armillaryWorldPos(st).add(0.0, bhR * 0.45 * bhEmbraceT, 0.0);

      // 仅在升空离体首 12t 带轻微优雅抬头角，就位天顶后全程严格水平 (0, 1, 0)，抬头仰望永远是端正威严的正圆！
      float ascentTilt = (1.0F - ascentT) * 0.18F;
      float tiltYaw = this.armillaryOuterSpinRad * 0.22F;
      Vector3f armillaryNormal = (ascentTilt > 0.002F)
         ? new Vector3f(Mth.cos(tiltYaw) * ascentTilt, 1.0F, Mth.sin(tiltYaw) * ascentTilt).normalize()
         : new Vector3f(0.0F, 1.0F, 0.0F);

      // 高对比天文星金 × 深邃切伦科夫青（相变仅低占比缀深电紫，彻底告别发灰浅粉白）
      int armillaryRgb = blendRgb(COL_GOLD, COL_CYAN, 0.34F + 0.14F * bhEmbraceT);
      armillaryRgb = blendRgb(armillaryRgb, COL_VIOLET, phase * 0.22F);
      armillaryRgb = blendRgb(armillaryRgb, COL_WHITE, nuc * 0.28F);

      float grandReveal = smoothstep(0.0F, 9.0F, st) * redrawFade;
      float grandOpacity = gAlpha * smoothstep(0.0F, 3.0F, st) * redrawFade;
      float innerClear = smoothstep(25.5F, 35.5F, st) * 0.68F;
      float tubeScale = Mth.lerp(bhEmbraceT, Mth.lerp(ascentT, 0.78F, 1.05F), 0.88F);
      if (grandOpacity > 0.008F) {
         out.add(new StellarisReliefArray(
            armillaryPos,
            armillaryNormal,
            armillaryR,
            this.armillaryOuterSpinRad,
            this.armillaryInnerSpinRad,
            tubeScale,
            grandReveal,
            (1.22F + 0.55F * nuc + 0.22F * bhEmbraceT) * gAlpha,
            armillaryRgb,
            StellarisReliefArray.VARIANT_GRAND_ARMILLARY,
            grandOpacity,
            innerClear
         ));
      }

      // Slots 1..7：7 座贴地星座锚点 3D 物理圆管浮雕环（A4 齐射波次过载炽白脉冲）
      for (int i = 0; i < STAR_COUNT && out.size() < StellarisReliefArray.MAX_ARRAYS; i++) {
         float ig = this.starIgnite(st, i);
         if (ig <= 0.01F) {
            continue;
         }
         float wp = this.starWavePulse(st, i);
         float ringOpacity = ig * gAlpha * redrawFade;
         if (ringOpacity <= 0.01F) {
            continue;
         }
         Vec3 base = this.starGroundPos[i];
         double floatH = 1.35 + 0.35 * (i % 2) + Math.sin(st * 0.14 + i * 1.1) * 0.18;
         float ringR = Mth.lerp(ig, 1.2F, (2.75F + 0.48F * (i % 3)) * Math.min(1.25F, this.visualScale)) * (1.0F + 0.22F * wp);
         float tilt = 0.06F + 0.05F * (i % 2);
         float ang = this.starRingSpinRad * 0.4F + i * 0.9F;
         Vector3f n = new Vector3f(Mth.cos(ang) * tilt, 1.0F, Mth.sin(ang) * tilt).normalize();
         int starRgb = blendRgb((i % 2 == 0) ? COL_CYAN : COL_GOLD, COL_CRIMSON, phase * 0.55F);
         starRgb = blendRgb(starRgb, COL_WHITE, wp * 0.72F + nuc * 0.25F);
         float dir = (i % 2 == 0) ? 1.0F : -1.0F;
         out.add(new StellarisReliefArray(
            new Vec3(base.x, base.y + floatH, base.z),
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
      }
   }

   @Override
   public boolean hasWarpGeometry() {
      return StellarisShaders.starSpearWarpReady();
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      this.syncSpearsAndBuild(frame);
      return this.spearBuilder.renderWarp(frame, ctx, 0.92F);
   }

   @Override
   public boolean hasCustomGeometry() {
      return StellarisShaders.vacuumBubbleReady() || StellarisShaders.starSpearReady() || StellarisShaders.lightningReady();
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

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      boolean drew = false;
      List<StellarisVacuumBubbleRenderer.BubbleDesc> list = this.buildActiveBubble(frame.partialTick);
      if (list != null && StellarisVacuumBubbleRenderer.renderBubbles(frame, ctx, list, true) > 0) {
         drew = true;
      }
      this.syncSpearsAndBuild(frame);
      if (this.spearBuilder.renderBody(frame, ctx)) {
         drew = true;
      }
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      boolean drew = false;
      List<StellarisVacuumBubbleRenderer.BubbleDesc> list = this.buildActiveBubble(frame.partialTick);
      if (list != null && StellarisVacuumBubbleRenderer.renderBubbles(frame, ctx, list, false) > 0) {
         drew = true;
      }
      this.syncSpearsAndBuild(frame);
      if (this.spearBuilder.renderHdr(frame, ctx)) {
         drew = true;
      }

      // A4 伴生 octLod 3D 体积分形天雷：沿刚轰坠的活跃星矢轨道缠绕劈落（严格限流 ≤5 道）
      this.boltScratch.clear();
      if (StellarisShaders.lightningReady() && ctx.quality().lightningSteps() > 0) {
         float st = this.storyTick(frame.partialTick);
         float gAlpha = this.globalAlpha(frame.partialTick);
         int maxBolts = Math.max(2, Math.round(MAX_ACTIVE_LIGHTNING * SkyRenderBudget.current().particleRateScale()));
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
            // 每 2 tick 跳变一次分形种子，呈现真实高压闪电高频重劈质感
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
         lastActiveLightning = this.boltScratch.size();
         if (!this.boltScratch.isEmpty() && StellarisLightningRenderer.renderBolts(frame, ctx, this.boltScratch)) {
            drew = true;
         }
      } else {
         lastActiveLightning = 0;
      }
      return drew;
   }

   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      this.advanceContinuousClocks(frame.partialTick);
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.004F) {
         lastBlackHoleActive = false;
         lastAuroraActive = false;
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
            float hawking = (st >= SevenStarPattern.TICK_REDRAW_START)
               ? (float)Math.exp(-Math.pow((st - (SevenStarPattern.TICK_REDRAW_START + 10.0F)) / 5.5F, 2.0)) * 0.65F
               : 0.0F;
            float nominalEnergy = 1.44F + birthFlash;
            float jetStr = 1.08F * smoothstep(28.0F, 36.0F, st);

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
         } else {
            lastBlackHoleActive = false;
         }
      } else {
         lastBlackHoleActive = false;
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
         float bRad = (this.showcaseMode == ShowcaseMode.FAST_A3A4) ? (this.zoneRadius * 1.06F) : this.bubbleRadius(st);
         float etchAlpha = smoothstep(0.5F, 5.5F, st) * (1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START + 6.0F, SevenStarPattern.DEFAULT_DURATION, st));
         float blueprintStr = smoothstep(14.0F, 34.0F, st) * 0.92F;
         float refractStr = this.bubbleAlpha(st, 1.0F) * (0.86F + 0.14F * nuc);

         Vector3f centerRel = frame.rel(this.groundCenter);
         Vec3 lightWorld = st < 16.0F ? this.armillaryWorldPos(st) : this.currentBlackHoleCenter(st);
         Vector3f lightRel = frame.rel(lightWorld);
         float lightIntensity = (0.76F + 0.65F * nuc + 0.32F * smoothstep(26.0F, 40.0F, st)) * gAlpha;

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
               shader.safeGetUniform("AftermathMeta").set(0.0F, 0.0F, 0.0F, 0.0F);
               shader.safeGetUniform("RedrawMeta").set(redrawR, redrawFeather, redrawA, 0.0F);
            },
            programId -> {
               StellarisPipeline.uploadVec4Array(programId, "StarAnchorPos", posCopy);
               StellarisPipeline.uploadVec4Array(programId, "StarAnchorData", dataCopy);
            }
         ));
      }

      // ─────────── 3. Stage 4 SCENE：A3 360° 双层域扭曲极光帷幕（24t 起浮现，与山川软深度穿插） ───────────
      float auroraAlpha = smoothstep(24.0F, 37.5F, st) * gAlpha;
      if (StellarisShaders.vacuumAuroraReady() && auroraAlpha > 0.004F && quality.auroraLayers() > 0) {
         Vector3f aCenterRel = frame.rel(this.groundCenter);
         float auroraBudget = SkyRenderBudget.current().auroraLayerScale();
         int canopyLayers = (quality.preset() == ModConfig.StellarisQualityPreset.BALANCED || this.enclosedSpace)
            ? 0
            : Math.max(12, Math.min(20, Math.round(quality.auroraLayers() * 0.72F * auroraBudget)));
         float bhRelY = (float)(this.currentBlackHoleCenter(st).y - this.groundCenter.y);
         float curtainBaseY = this.enclosedSpace ? 2.5F : 5.0F;
         float curtainH = this.enclosedSpace ? Math.min(34.0F, this.ceilingClearance * 0.82F) : 56.0F;

         final float fAurAlpha = auroraAlpha;
         final float fAurPhase = bladePhase;
         final float fCanopy = (float)canopyLayers;
         final float fZoneR = this.zoneRadius;
         final float fSeed = this.seed01;

         out.add(StellarisPass.scene(
            () -> StellarisShaders.vacuumAurora,
            shader -> {
               shader.safeGetUniform("AuroraCenterRad").set(aCenterRel.x, aCenterRel.y, aCenterRel.z, fZoneR);
               shader.safeGetUniform("AuroraParams").set(fAurAlpha, fAurPhase, fCanopy, fSeed);
               shader.safeGetUniform("AuroraInfall").set(0.0F, bhRelY, curtainBaseY, curtainH);
               shader.safeGetUniform("RedrawMeta").set(redrawR, redrawFeather, redrawA, 0.0F);
            },
            null
         ));
         lastAuroraActive = true;
      } else {
         lastAuroraActive = false;
      }
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      float st = this.storyTick(0.0F);
      float gAlpha = this.globalAlpha(0.0F);
      if (gAlpha <= 0.05F) {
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

      // 5. 七星星座锚点失重升空星光微尘（4~164t）
      if (st >= 4.0F && st < SevenStarPattern.TICK_REDRAW_START + 4.0F) {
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
   }

   @Override
   public void collectRibbons(FxFrame frame, StellarisRibbons ribbons) {
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.01F) {
         lastStarlinkEdges = 0;
         return;
      }
      float rateScale = SkyRenderBudget.current().particleRateScale();
      float phase = StellarisPhaseState.bladePhase();
      float redrawFade = 1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.TICK_REDRAW_START + 18.0F, st);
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
         lastStarlinkEdges = StellarisStarlink.emitConstellation(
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
            2,
            0.036F,
            slPrimary,
            slSecondary,
            1.45F,
            gAlpha * redrawFade * 0.58F,
            StellarisRibbons.Style.CELESTIAL_SIPHON
         );
      } else {
         lastStarlinkEdges = 0;
      }
   }

   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.005F) {
         return;
      }
      float phase = StellarisPhaseState.bladePhase();
      float nuc = nucleationPulse(st);
      float bhBirthPulse = (st >= 26.5F && st <= 37.0F) ? (float)Math.exp(-Math.pow((st - 29.5F) / 3.0F, 2.0)) : 0.0F;
      float redrawFade = 1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.TICK_REDRAW_START + 20.0F, st);

      // 计算当前最近一发贯地星矢的瞬态闪光脉冲
      float spearImpactPulse = 0.0F;
      for (int w = 0; w < VOLLEY_WAVES; w++) {
         float dt = st - (SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP);
         if (dt >= -0.3F && dt <= 3.2F) {
            float p = (dt < 0.0F) ? smoothstep(-0.3F, 0.0F, dt) : (1.0F - smoothstep(0.0F, 3.2F, dt));
            spearImpactPulse = Math.max(spearImpactPulse, p);
         }
      }

      // 1. 基准 1.0 防过曝自动曝光
      optics.enableAutoExposure(0.62F * gAlpha, 0.48F, 0.40F, 0.54F);
      optics.addBloomMultiplier(1.12F + 0.28F * nuc + 0.24F * bhBirthPulse + 0.14F * spearImpactPulse);

      // 2. 天顶黑洞/奇点自发光径向体积光（God Rays）
      int godRgb = blendRgb(COL_CYAN, COL_MAGENTA, phase * 0.62F);
      godRgb = blendRgb(godRgb, COL_GOLD, bhBirthPulse * 0.42F);
      godRgb = blendRgb(godRgb, COL_WHITE, nuc * 0.45F);
      Vec3 lightFocus = st < 16.0F ? this.armillaryWorldPos(st) : this.currentBlackHoleCenter(st);
      optics.addGodRaySource(frame, lightFocus, (0.42F + 0.34F * nuc + 0.36F * bhBirthPulse) * gAlpha * redrawFade, 0.964F, godRgb);

      // 3. A2 成核 / A3 黑洞诞生 / A4 星矢贯地水平变形星芒与克制色散
      float streakPeak = Math.max(1.25F * nuc, Math.max(0.95F * bhBirthPulse, 0.58F * spearImpactPulse));
      if (streakPeak > 0.03F) {
         int streakRgb = blendRgb(COL_BLUE, COL_MAGENTA, phase * 0.55F);
         optics.addAnamorphicStreak(streakPeak * gAlpha, 1.38F, streakRgb);
         optics.addAberration((0.24F * nuc + 0.18F * bhBirthPulse + 0.08F * spearImpactPulse) * gAlpha);
      }

      if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= 11.5F && st <= 21.0F) {
         float pull = smoothstep(11.5F, 14.0F, st) * (1.0F - smoothstep(14.0F, 15.2F, st));
         float push = smoothstep(14.0F, 15.3F, st) * (1.0F - smoothstep(15.5F, 20.5F, st));
         optics.addFovKick((-0.038F * pull + 0.055F * push) * gAlpha);
         if (push > 0.05F) {
            optics.addZoomBlur(frame, this.groundCenter.add(0.0, 2.2, 0.0), 0.16F * push * gAlpha);
         }
      } else if (bhBirthPulse > 0.05F) {
         optics.addFovKick(0.036F * bhBirthPulse * gAlpha);
      }

      // 4. 极夜压暗与暗靛暗角（为黑洞吸积盘、双层极光与白热星矢留出充足明暗对比）
      float nightEnv = smoothstep(2.0F, 16.0F, st) * redrawFade * gAlpha;
      optics.addWorldDimming((0.18F + 0.08F * smoothstep(26.0F, 40.0F, st)) * nightEnv);
      optics.addVignette(0x04071A, 0.24F * nightEnv);
   }

   @Override
   public float shake(FxFrame frame) {
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.01F) {
         return 0.0F;
      }
      float tearShake = (this.showcaseMode == ShowcaseMode.FAST_A3A4) ? 0.0F : ((1.0F - smoothstep(0.0F, 7.5F, st)) * 0.24F);
      float burstShake = (this.showcaseMode == ShowcaseMode.FAST_A3A4)
         ? 0.0F
         : (smoothstep(13.6F, 14.6F, st) * (1.0F - smoothstep(14.8F, 21.5F, st)) * 0.34F);
      float bhBirthShake = smoothstep(26.8F, 28.4F, st) * (1.0F - smoothstep(29.0F, 35.0F, st)) * 0.32F;

      // A4 每次星矢贯地注入轻脆脉冲微震（克制不晕屏）
      float volleyShake = 0.0F;
      for (int w = 0; w < VOLLEY_WAVES; w++) {
         float dt = st - (SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP);
         if (dt >= 0.0F && dt <= 3.2F) {
            volleyShake = Math.max(volleyShake, (1.0F - smoothstep(0.0F, 3.2F, dt)) * 0.22F);
         }
      }
      return Math.max(Math.max(tearShake, burstShake), Math.max(bhBirthShake, volleyShake)) * gAlpha;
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
