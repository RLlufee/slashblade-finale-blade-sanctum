package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.annihilation_blade.client.ClientBladeVision;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.geometry.FxGeometry;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.SkyRenderBudget;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisCloudSuppression;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisRippleRequest;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisSkyRequest;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisWorldCapture;
import QWQ.QingYi.annihilationblade.stellaris.optics.AudioSilencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisProceduralAudio;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.pattern.SevenStarPattern;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * SA「真空衰变·坍缩（Vacuum Decay Collapse）」星穹引擎客户端主演艺编排器（Step 7.5 全面重构 · 引擎 v4.5）。
 * <p>
 * 完整协同星穹引擎 v4.5 全部渲染与音频管线，实现无粉紫漂染、320m+ 远景震慑、光速/音速双拍终幕与 30s/75s 悠长余韵交接：
 * <ul>
 *   <li><b>全域纯正深空蓝青金白色板</b>：极夜蓝黑 / 皇家深蓝 / 切伦科夫冰青 / 炽星白 / 极光深靛（R&lt;=0.34）/ &lt;5% 克制天文星金，彻底剔除洋红粉紫；</li>
 *   <li><b>A1~A2 夺夜星图与清透真空泡</b>：释放 64m+ 真实尺度，A1 触发极简天文幕标并铺开清爽深空星图大地，A2 清透冰白薄膜真空泡收紧于 12~36t 零遮挡；</li>
 *   <li><b>A3~A4 巨型黑洞、星矢齐射与七星连线</b>：10~14m 级天顶史瓦西黑洞外环极细中空天文刻度环（已移除发白主法阵盘与模式 D 雾幕），
 *       14 波 1m 级巨型 3D 星矢 + 64m 满域斐波那契天雷流星雨 + 90~100t 七星星座激光收敛引爆坠落；</li>
 *   <li><b>A5 坠地→过载→真空倒吸→5t 绝对死寂凝滞</b>：蓝青再入激波锥与轨道拖尾 → 1.72× 过载 + 42 枚 3D 黑曜冰晶碎刃倒灌 +
 *       124~129t 内存 PCM 真空倒吸并于 129.0t 精准硬切 → 129~134t 分通道静音 + 粒子时间流速 0.05× 空中凝滞 + 针尖奇点；</li>
 *   <li><b>A6 光速/音速双拍终幕（地震弹节拍）</b>：134t 光速拍瞬发韦布 8 芒星核、100m 对数旋涡星系盘、140m 双极伽马喷流、85m 三轴正交超细浑天环、
 *       54 枚弹射黑曜冰晶、24 活体 3D Voronoi 晶化、&lt;=8m 低贴地冰雾压波与深蓝 3D 视差陨坑 + 2.0s 视网膜残像；
 *       随后按物理距离延迟（施法者 5t，旁观者 160m/s 最多 45t）触发音速拍次低频重力轰鸣 + 3.0s 耳鸣回升 + 5 波源 Verlet 引力波 + trauma² 主震；</li>
 *   <li><b>A7 168t 无缝双周期交接</b>：经历 134t 终幕且未中途打断时，于 168t 将天穹/云洞/焦痕/陨坑零跳变交接至独立 {@link VacuumAftermathFx} 演播 30s 主余韵与 75s 漂移云洞伤疤。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class VacuumCollapseFx extends StellarisEffect {
   public enum ShowcaseMode {
      LIVE(SevenStarPattern.DEFAULT_DURATION),
      SLOW_FULL(380),
      FAST_A1A2(180),
      FAST_A3A4(240),
      FAST_A5A7(260),
      FAST_AFTERMATH(86);

      final int durationTicks;

      ShowcaseMode(int durationTicks) {
         this.durationTicks = durationTicks;
      }
   }

   /** Step 7.4/7.5：5 点十字探测与维度识别出的 SA 战场环境分类。 */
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

   /** 130t 绝对死寂拍静默预抓拍的活体/晶化代理体记录（零竞态直驱 134t 统一 3D Voronoi 晶化）。 */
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

   /** A4 64m 满域斐波那契蓝噪天雷/流星补充节点（构造期一次性贴地，零每帧射线开销）。 */
   private static final class AmbientStrike {
      final Vec3 skyPos;
      final Vec3 groundPos;
      final float fireStoryTick;
      final float seed01;
      boolean sparked;

      AmbientStrike(Vec3 skyPos, Vec3 groundPos, float fireStoryTick, float seed01) {
         this.skyPos = skyPos;
         this.groundPos = groundPos;
         this.fireStoryTick = fireStoryTick;
         this.seed01 = seed01;
      }
   }

   private static final int STAR_COUNT = SevenStarPattern.STAR_COUNT;
   private static final int VOLLEY_WAVES = SevenStarPattern.VOLLEY_WAVES;
   private static final int MAX_DOMAIN_PASSES_PER_FRAME = 2;
   private static final int MAX_ACTIVE_LIGHTNING = 6;
   private static final int MAX_AMBIENT_STRIKES = 84;
   private static final int INWARD_SHARD_COUNT = 42;
   private static final int EJECT_SHARD_COUNT = 54;

   // Step 7.5 纯正深空星穹统一色板（彻底剔除 COL_MAGENTA / COL_CRIMSON）
   private static final int COL_SAPPHIRE = 0x1E6BFF;
   private static final int COL_CYAN = 0x1DF5FF;
   private static final int COL_INDIGO = 0x263EBA;
   private static final int COL_GOLD = 0xF4C86A;
   private static final int COL_WHITE = 0xF2FAFF;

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
   private static float lastDarkVeil;
   private static boolean lastSilenced;
   private static int lastShatterCount;
   private static boolean lastCraterActive;
   private static String lastEnvTag = "OPEN";
   private static float lastClearanceMeters = 132.0F;
   private static String lastObserverRole = "--";
   private static boolean lastCinematicSuppressed;
   private static int lastBoomDelayTicks;

   private final Vec3 groundCenter;
   private final Vec3 zenithSingularity;
   private final Vec3[] starGroundPos = new Vec3[STAR_COUNT];
   private final Vec3[] starSkyDirs = new Vec3[STAR_COUNT];
   private final float[] starIgniteScratch = new float[STAR_COUNT];
   private final float[] anchorPosScratch = new float[STAR_COUNT * 4];
   private final float[] anchorDataScratch = new float[STAR_COUNT * 4];

   // A4 14 波共享种子确定性星矢轨道 + 满域蓝噪天雷/流星雨池
   private final Vec3[] waveImpactGround = new Vec3[VOLLEY_WAVES];
   private final Vec3[] waveLaunchSky = new Vec3[VOLLEY_WAVES];
   private final float[] waveSeeds = new float[VOLLEY_WAVES];
   private final boolean[] waveImpacted = new boolean[VOLLEY_WAVES];
   private final List<StarSpearMeshBuilder.SpearSnapshot> spearSnapshots = new ArrayList<>(VOLLEY_WAVES);
   private final StarSpearMeshBuilder spearBuilder = new StarSpearMeshBuilder();
   private int spearsBuiltFrameSeq = -1;
   private final List<StellarisLightningRenderer.BoltDesc> boltScratch = new ArrayList<>(MAX_ACTIVE_LIGHTNING + 2);
   private final AmbientStrike[] ambientStrikes;

   // A3 黑洞 BobOffset 与平滑相机速度
   private final Vector3f bobScratch = new Vector3f();
   private final Vector3f smoothCamVel = new Vector3f();
   @Nullable private Vec3 prevCamPos;
   private long prevVelFrameNs;

   // 零 GC 复用几何向量工作区
   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();
   private final Vector3f tmpC = new Vector3f();
   private final Vector3f tmpD = new Vector3f();
   private final Vector3f tmpE = new Vector3f();
   private final Vector3f tmpF = new Vector3f();

   private final float zoneRadius;
   private final float visualScale;
   private final long seed;
   private final float seed01;
   private final int casterId;
   private final int reckoningTick;
   private final ShowcaseMode showcaseMode;
   private final boolean debugShowcase;
   private final boolean forceSpectator;
   private final EnvironmentKind environmentKind;
   private final boolean enclosedSpace;
   private final float ceilingClearance;
   private final float safeZenithHeight;

   // 连续速度积分时钟
   private float orbitalSpinRad;
   private float etchClock;
   private float lastRenderAge = -1.0F;
   private Vec3 cachedCasterOrigin;
   private Vec3 cachedCasterBackDir = new Vec3(0.0, 0.0, 1.0);

   // 音效与幕标单次触发标记
   private boolean openingBannerTriggered;
   private boolean playedA1Cue;
   private boolean playedA2NucleationCue;
   private boolean playedA2BurstCue;
   private boolean playedA3BlackHoleCue;
   private boolean playedA5PlungeCue;
   private boolean playedA5ImpactCue;
   private boolean playedA6LightCrackCue;
   private boolean playedA7RedrawCue;

   // A5b 真空倒吸内存 PCM 句柄（129.0t 精确硬切制造绝对死寂）
   @Nullable private StellarisProceduralAudio.Handle inhaleAudioHandle;
   private boolean inhaleAudioStarted;

   // A5/A6 状态与地震弹光声双拍延迟状态
   private int[] precapturedVictimIds = new int[0];
   private int[] precapturedVictimMeta = new int[0];
   private final List<CapturedVictim> capturedVictims = new ArrayList<>(SevenStarPattern.MAX_SHATTER_VICTIMS);
   private final StellarisEntityShatterRenderer shatterRenderer = new StellarisEntityShatterRenderer();
   private int shatterBuiltFrameSeq = -1;
   private boolean shatterActiveThisFrame;
   private final List<StellarisCurvatureShockwaveRenderer.ShockwaveDesc> shockwaveScratch = new ArrayList<>(16);

   // Step 7.6：A6 毁灭级冲天巨柱切向热浪空气畸变动态 VBO（按帧复用，onRemoved 严格释放）
   @Nullable private VertexBuffer climaxWarpVbo;
   private int climaxWarpBuiltSeq = -1;
   private int climaxWarpVertexCount;
   private float climaxWarpOuterRadius;

   private float climaxRealAgeStart = -1.0F;
   private int soundBoomDelayTicks = -1;
   private boolean soundBoomFired;
   private float soundBoomRealAge = -1.0F;
   private boolean silenceTriggered;
   private boolean silenceRestored;
   private boolean silenceOwnedByThis;
   private boolean victimsCaptured;
   private boolean plungeRippleInjected;
   private boolean plungeSparksBurst;
   private boolean climaxRippleInjected;
   private boolean holdFrameTriggered;
   private boolean climaxSparksBurst;

   // A7 168t 双生命周期交接标记（一旦交接成功，天穹/云洞/焦痕/陨坑全权交由 VacuumAftermathFx 接管零重绘零跳变）
   private boolean aftermathHandedOff;

   // captureCancel 冻结剧本拍点 + Step 8 2.4s 过场接管抑制系数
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
      boolean debugShowcase,
      boolean forceSpectator
   ) {
      super(Math.max(40, durationTicks));
      StellarisProceduralAudio.ensurePrebakedAsync();

      this.zoneRadius = Mth.clamp(zoneRadius, 16.0F, 96.0F);
      this.visualScale = Mth.clamp(visualScale, 0.65F, 2.2F);
      this.seed = seed;
      this.seed01 = hash01(seed, 19);
      this.casterId = casterId;
      this.reckoningTick = Mth.clamp(reckoningTick, 80, Math.max(80, durationTicks));
      this.showcaseMode = showcaseMode;
      this.debugShowcase = debugShowcase;
      this.forceSpectator = forceSpectator;

      ClientLevel probeLevel = level != null ? level : Minecraft.getInstance().level;
      this.groundCenter = probeGroundY(probeLevel, origin, 8.0, 16.0);
      VacuumAftermathFx.softenOverlapping(this.groundCenter, Math.max(36.0, this.zoneRadius * 1.05));

      // 5 点十字中位数净空探测 + 维度识别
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

      // Step 7.6 精调：按真实结界半径抬升天顶高度至高空（64m → ~75.5m，上限 92m），确保黑洞/吸积盘/透镜球彻底脱离树梢，洞穴自动压低严防穿顶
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
         this.starGroundPos[i] = probeGroundY(probeLevel, approx, 10.0, 14.0);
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
         this.waveImpactGround[w] = probeGroundY(probeLevel, rawImpact, 10.0, 14.0);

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
         this.waveSeeds[w] = hash01(seed, 1200 + w * 23);

         StarSpearMeshBuilder.SpearSnapshot snap = new StarSpearMeshBuilder.SpearSnapshot();
         snap.launchWorld = this.waveLaunchSky[w];
         snap.impactWorld = this.waveImpactGround[w];
         snap.seed01 = this.waveSeeds[w];
         snap.visualScale = this.enclosedSpace ? Math.min(this.visualScale, Math.max(0.68F, this.ceilingClearance * 0.052F)) : this.visualScale;
         this.spearSnapshots.add(snap);
      }

      // 预烘焙 A4 满域斐波那契蓝噪天雷与流星补充阵列（44~92t 均匀铺满整片 64m 结界）
      this.ambientStrikes = new AmbientStrike[MAX_AMBIENT_STRIKES];
      final double goldenAngle = 2.399963229728653;
      double ambSkyY = this.enclosedSpace
         ? (this.groundCenter.y + Math.max(4.5, this.ceilingClearance - 1.2))
         : (this.zenithSingularity.y + 14.0);
      for (int i = 0; i < MAX_AMBIENT_STRIKES; i++) {
         float frac = (i + 0.5F) / (float)MAX_AMBIENT_STRIKES;
         double rad = this.zoneRadius * Mth.lerp((float)Math.sqrt(frac), 0.16F, 0.94F) * caveHorizShrink;
         double ang = i * goldenAngle + this.seed01 * Math.PI * 2.0;
         Vec3 approxG = new Vec3(this.groundCenter.x + Math.cos(ang) * rad, this.groundCenter.y, this.groundCenter.z + Math.sin(ang) * rad);
         Vec3 gPos = probeGroundY(probeLevel, approxG, 8.0, 12.0);
         double slantX = (hash01(seed + 4100L, i * 7) - 0.5) * 14.0 * caveHorizShrink;
         double slantZ = (hash01(seed + 4300L, i * 11) - 0.5) * 14.0 * caveHorizShrink;
         Vec3 sPos = new Vec3(gPos.x + slantX, ambSkyY + (i % 5) * 2.4, gPos.z + slantZ);
         float fireTick = SevenStarPattern.TICK_VOLLEY_START + hash01(seed + 4700L, i * 13) * 48.0F;
         this.ambientStrikes[i] = new AmbientStrike(sPos, gPos, fireTick, hash01(seed + 4900L, i * 17));
      }

      this.refreshCasterAnchor(probeLevel, 0.0F);
      activeInstances++;
      lastEnvTag = this.environmentKind.tag;
      lastClearanceMeters = this.ceilingClearance;
   }

   /** 服务端 {@code FxTypes.STELLARIS_VACUUM_COLLAPSE (27)} 持续事件包工厂。 */
   public static VacuumCollapseFx fromPacket(ClientLevel level, FxEventPacket packet) {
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

   /** 纯客户端调试与慢赏验收场工厂（支持全模式，解除旧 48m 半径封顶）。 */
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
      lastDarkVeil = 0.0F;
      lastShatterCount = 0;
      lastCraterActive = false;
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
         if (this.soundBoomDelayTicks >= 0) {
            lastBoomDelayTicks = this.soundBoomDelayTicks;
         }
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
      return 0;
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
      return false;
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

   public static int lastBoomDelayTicks() {
      return lastBoomDelayTicks;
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

   private boolean isCinematicFullySuppressed() {
      return this.cinematicSuppression >= 0.99F;
   }

   public boolean shouldAutoOfferCutscene() {
      return this.isLocalCaster()
         && !this.isCancelling()
         && this.showcaseMode == ShowcaseMode.LIVE
         && StellarisConfigSnapshot.current().saCinematicMode() != ModConfig.SaCinematicMode.OFF;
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
         this.captureVictimsFromServerSnapshot(level);
      }
   }

   private void stopInhaleAudio() {
      if (this.inhaleAudioHandle != null) {
         this.inhaleAudioHandle.stopNow();
         this.inhaleAudioHandle = null;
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

   private boolean aftermathConfigured() {
      StellarisConfigSnapshot snap = StellarisConfigSnapshot.current();
      boolean hasAft = snap.saAftermathSeconds() > 0.1F;
      boolean hasScar = this.environmentKind == EnvironmentKind.OVERWORLD_OPEN && snap.saCloudScarSeconds() > 0.1F;
      return hasAft || hasScar;
   }

   /** 168t 仅当经历 134t 终幕且未被提前打断时，无缝将天穹/云洞/焦痕/3D 视差陨坑交接给独立 {@link VacuumAftermathFx}。 */
   private void handoffToAftermathIfEligible() {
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
            double rad = 3.5 + hash01(this.seed + eid * 13L, i * 29) * Math.min(18.0, this.zoneRadius * 0.36);
            feetPos = this.groundCenter.add(Math.cos(ang) * rad, 0.2, Math.sin(ang) * rad);
         }
         long vSeed = this.seed ^ ((long)eid * 0x9E3779B97F4A7C15L) ^ (i * 0xBF58476D1CE4E5B9L);
         StellarisEntityMeshCapture.CapturedMesh mesh = StellarisEntityMeshCapture.captureOrProxy(
            living, Math.max(0.55F, fallbackH * 0.42F), Math.max(0.85F, fallbackH), vSeed
         );
         if (mesh != null && mesh.triCount > 0) {
            this.capturedVictims.add(new CapturedVictim(eid, mesh, feetPos, isBoss));
         }
      }
      lastShatterCount = this.capturedVictims.size();
   }

   private void captureShowcaseVictims(@Nullable ClientLevel level) {
      if (this.victimsCaptured) {
         return;
      }
      this.victimsCaptured = true;
      this.capturedVictims.clear();

      if (level != null) {
         double scanR = Math.min(34.0, this.zoneRadius * 0.65);
         AABB box = AABB.ofSize(this.groundCenter, scanR * 2.0, 28.0, scanR * 2.0);
         List<LivingEntity> nearby = level.getEntitiesOfClass(
            LivingEntity.class, box,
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
         float[] heights = new float[]{1.85F, 2.55F, 1.35F, 2.15F, 1.65F, 2.80F};
         float[] widths = new float[]{0.68F, 1.05F, 0.72F, 0.84F, 0.62F, 1.20F};
         for (int i = 0; i < 6; i++) {
            double ang = (Math.PI * 2.0 * i / 6.0) + this.seed01 * 1.4;
            double dist = 7.2 + (i % 2) * 4.5;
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
      float inEnv = smoothstep(0.0F, 3.2F, rawAge);
      float outEnv = 1.0F - smoothstep(this.lifetime - 14.0F, (float)this.lifetime, rawAge);
      return Mth.clamp(inEnv * outEnv, 0.0F, 1.0F);
   }

   private float globalAlpha(float partialTick) {
      return this.currentVisibilityAlpha(partialTick) * this.cancelAlpha(partialTick);
   }

   private float storyTick(float partialTick) {
      if (this.isCancelling() && this.cancelFrozenStoryTick >= 0.0F) {
         return this.cancelFrozenStoryTick;
      }
      float t = Math.max(0.0F, this.age(partialTick));
      if (this.showcaseMode == ShowcaseMode.LIVE) {
         return t;
      }
      if (this.showcaseMode == ShowcaseMode.FAST_AFTERMATH) {
         // 0~14t: A5b 倒吸内爆 (122→129t) | 14~24t: 5t 绝对死寂凝滞 (129→134t) | 24~72t: A6 光声双拍终幕 (134→168t) | 72~86t: 交接余韵 (168→184t)
         if (t <= 14.0F) {
            return 122.0F + (t / 14.0F) * 7.0F;
         }
         if (t <= 24.0F) {
            return 129.0F + ((t - 14.0F) / 10.0F) * 5.0F;
         }
         if (t <= 72.0F) {
            return 134.0F + ((t - 24.0F) / 48.0F) * 34.0F;
         }
         return 168.0F + Mth.clamp((t - 72.0F) / 14.0F, 0.0F, 1.0F) * 16.0F;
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
      // SLOW_FULL (380t)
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
      if (st < 12.0F) return "A1:夺夜星图";
      if (st < 28.0F) return "A2:清透真空泡";
      if (st < 44.0F) return "A3:巨型黑洞诞生";
      if (st < 90.0F) return "A4:满域星矢天雷";
      if (st < 96.0F) return "A4:七星连线收敛";
      if (st < 116.0F) return "A5a:黑洞再入坠地";
      if (st < 124.0F) return "A5b:1.72x过载倒灌";
      if (st < 129.0F) return "A5b:真空倒吸内爆";
      if (st < 134.0F) return "A5c:5t死寂凝滞";
      if (st < 168.0F) return "A6:光声双拍终幕";
      return "A7:余韵无缝交接";
   }

   private Vec3 currentBlackHoleCenter(float st) {
      double bob = Math.sin(this.etchClock * 1.25 + this.seed01 * 6.283) * (this.enclosedSpace ? 0.16 : 0.42);
      Vec3 zenith = new Vec3(this.zenithSingularity.x, this.zenithSingularity.y + bob, this.zenithSingularity.z);
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2 || st <= SevenStarPattern.TICK_PLUNGE_START) {
         return zenith;
      }
      double groundCoreH = this.enclosedSpace ? Math.min(2.8, Math.max(1.6, this.ceilingClearance * 0.36)) : 3.2;
      Vec3 groundCore = this.groundCenter.add(0.0, groundCoreH, 0.0);
      if (st < SevenStarPattern.TICK_PLUNGE_IMPACT) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_START) / (SevenStarPattern.TICK_PLUNGE_IMPACT - SevenStarPattern.TICK_PLUNGE_START), 0.0F, 1.0F);
         float plungeEase = (float)Math.pow(p, 2.35);
         double swirlAmp = Math.sin(p * Math.PI) * 1.45 * (1.0 - plungeEase);
         double swirlAng = p * Math.PI * 1.5 + this.seed01 * Math.PI * 2.0;
         return new Vec3(
            Mth.lerp(plungeEase, zenith.x, groundCore.x) + Math.cos(swirlAng) * swirlAmp,
            Mth.lerp(plungeEase, zenith.y, groundCore.y),
            Mth.lerp(plungeEase, zenith.z, groundCore.z) + Math.sin(swirlAng) * swirlAmp
         );
      }
      float tremble = (st < SevenStarPattern.TICK_SILENCE_START)
         ? (0.16F * (1.0F - smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st)))
         : 0.0F;
      return groundCore.add(
         Math.sin(this.etchClock * 38.0) * tremble,
         Math.cos(this.etchClock * 31.0) * tremble * 0.6,
         Math.sin(this.etchClock * 27.0 + 1.1) * tremble
      );
   }

   /** Step 7.6 精调：天穹史瓦西黑洞基准半径 R（64m 结界 → baseR ≈ 9.07m，配合 ~75m 高空悬挂，避免透镜球吃穿地面/树冠）。 */
   private float currentBlackHoleRadius(float st) {
      if (this.showcaseMode == ShowcaseMode.FAST_A1A2 || st < 26.2F) {
         return 0.0F;
      }
      float baseR = Mth.clamp(this.zoneRadius * 0.135F * this.visualScale, 5.5F, 11.2F);
      if (this.enclosedSpace) {
         baseR = Math.min(baseR, Mth.clamp(this.safeZenithHeight * 0.25F, 1.25F, 6.2F));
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
      float maxMult = !this.enclosedSpace ? 1.72F : (this.ceilingClearance < 16.0F ? 1.20F : 1.38F);
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_IMPLOSION_START) {
         float ovT = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / (SevenStarPattern.TICK_IMPLOSION_START - SevenStarPattern.TICK_PLUNGE_IMPACT), 0.0F, 1.0F);
         float ovEase = 1.0F - (float)Math.pow(1.0F - ovT, 2.2);
         return radius * Mth.lerp(ovEase, 1.0F, maxMult);
      }
      if (st >= SevenStarPattern.TICK_IMPLOSION_START) {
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

   private float pinpointSingularityStrength(float st) {
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2 || st < 125.0F || st > 135.2F) {
         return 0.0F;
      }
      float rise = smoothstep(125.0F, SevenStarPattern.TICK_SILENCE_START, st);
      float drop = 1.0F - smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, SevenStarPattern.TICK_FINAL_RECKONING + 1.2F, st);
      return rise * drop;
   }

   private float selectiveDarkVeilStrength(float st, float gAlpha) {
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2 || st < SevenStarPattern.TICK_CRITICAL_PINCH || st > 142.0F) {
         return 0.0F;
      }
      float pre = smoothstep(SevenStarPattern.TICK_CRITICAL_PINCH, SevenStarPattern.TICK_IMPLOSION_START, st) * 0.28F;
      float imp = smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st) * 0.64F;
      float release = 1.0F - smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, 141.5F, st);
      return Mth.clamp((pre + imp) * release * gAlpha, 0.0F, 0.94F);
   }

   private float auroraInfallProgress(float st) {
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2 || st < SevenStarPattern.TICK_CRITICAL_PINCH) {
         return 0.0F;
      }
      return smoothstep(SevenStarPattern.TICK_CRITICAL_PINCH, SevenStarPattern.TICK_SILENCE_START, st);
   }

   private boolean isLocalCaster() {
      if (this.forceSpectator) {
         return false;
      }
      if (this.debugShowcase) {
         return true;
      }
      Minecraft mc = Minecraft.getInstance();
      return mc.player != null && mc.player.getId() == this.casterId;
   }

   private float spectatorProximity(Vec3 cameraPos) {
      if (this.isLocalCaster()) {
         return 1.0F;
      }
      double dist = cameraPos.distanceTo(this.groundCenter);
      double coreR = Math.max(32.0, this.zoneRadius * 1.10);
      double outerR = Math.max(120.0, this.zoneRadius * 3.0);
      if (dist <= coreR) {
         return (float)Mth.lerp(dist / coreR, 1.0, 0.58);
      }
      if (dist >= outerR) {
         return 0.0F;
      }
      float t = (float)((dist - coreR) / (outerR - coreR));
      float remain = 1.0F - t;
      return 0.58F * remain * remain * remain;
   }

   private boolean isLocalListenerInSilenceZone() {
      if (this.isLocalCaster()) {
         return true;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.player == null) {
         return false;
      }
      double maxDist = Math.max(42.0, this.zoneRadius * 1.35);
      return mc.player.position().distanceToSqr(this.groundCenter) <= maxDist * maxDist;
   }

   private Vector3f computeBlackHoleAxis(float st) {
      float precess = this.etchClock * 0.22F + this.seed01 * Mth.TWO_PI;
      return new Vector3f(
         0.26F * Mth.cos(precess),
         0.93F,
         0.24F * Mth.sin(precess)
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
      float nucPulse = nucleationPulse(st);
      this.orbitalSpinRad += dtSec * (0.52F + 0.65F * nucPulse);
      this.etchClock += dtSec * (1.0F + 0.42F * nucPulse);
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
      return new Vec3(x, y, z);
   }

   private static float nucleationPulse(float st) {
      if (st < 11.0F || st > 19.0F) {
         return 0.0F;
      }
      float rise = smoothstep(11.4F, 14.0F, st);
      float fall = 1.0F - smoothstep(14.3F, 18.2F, st);
      return rise * fall;
   }

   /** 决策 2：保留 A2 白色清透真空泡，但收紧至 12~36t（44t 星矢降临前完全收净），半径覆盖 zoneRadius * 1.15。 */
   private float bubbleRadius(float st) {
      if (st < 12.0F) {
         return 0.0F;
      }
      if (st < 14.0F) {
         return Mth.lerp(smoothstep(12.0F, 14.0F, st), 0.45F, 1.20F);
      }
      float p = Mth.clamp((st - 14.0F) / 22.0F, 0.0F, 1.0F);
      float curve = 1.0F - (float)Math.pow(1.0F - p, 2.20);
      return Mth.lerp(curve, 1.20F, this.zoneRadius * 1.15F);
   }

   private float bubbleAlpha(float st, float gAlpha) {
      if (this.showcaseMode == ShowcaseMode.FAST_A3A4
         || this.showcaseMode == ShowcaseMode.FAST_A5A7
         || this.showcaseMode == ShowcaseMode.FAST_AFTERMATH
         || st < 11.8F || st > 37.5F) {
         return 0.0F;
      }
      float fadeIn = smoothstep(11.8F, 14.0F, st);
      float fadeOut = 1.0F - smoothstep(28.5F, 36.5F, st);
      return fadeIn * fadeOut * gAlpha;
   }

   private boolean usesFallbackRedraw() {
      return this.showcaseMode == ShowcaseMode.FAST_A1A2
         || this.showcaseMode == ShowcaseMode.FAST_A3A4
         || !this.aftermathConfigured();
   }

   private float redrawRadius(float st) {
      if (!this.usesFallbackRedraw() || st < SevenStarPattern.TICK_REDRAW_START) {
         return 0.0F;
      }
      float p = Mth.clamp((st - SevenStarPattern.TICK_REDRAW_START) / 24.0F, 0.0F, 1.0F);
      float ease = p * p * (3.0F - 2.0F * p);
      return ease * Math.max(150.0F, this.zoneRadius * 2.4F);
   }

   private float redrawAlpha(float st) {
      if (!this.usesFallbackRedraw() || st < SevenStarPattern.TICK_REDRAW_START) {
         return 0.0F;
      }
      float p = Mth.clamp((st - SevenStarPattern.TICK_REDRAW_START) / 24.0F, 0.0F, 1.0F);
      return smoothstep(0.0F, 0.14F, p) * (1.0F - smoothstep(0.84F, 1.0F, p));
   }

   private float starIgnite(float st, int idx) {
      float start = 3.8F + idx * 1.85F;
      return smoothstep(start, start + 4.2F, st);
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

   private int effectiveAmbientStrikeBudget(StellarisQuality.Spec spec) {
      return switch (spec.preset()) {
         case ULTIMATE -> MAX_AMBIENT_STRIKES;
         case CINEMATIC -> 64;
         case BALANCED -> 42;
         default -> 24;
      };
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

      // 0. A1 触发极简天文幕标（192 格内所有玩家可见；A3A4 / A5A7 / AFTERMATH 专项跳过开场幕标）
      if (!this.openingBannerTriggered && !this.isCancelling() && st >= 0.2F) {
         this.openingBannerTriggered = true;
         boolean showOpen = this.showcaseMode == ShowcaseMode.LIVE
            || this.showcaseMode == ShowcaseMode.SLOW_FULL
            || this.showcaseMode == ShowcaseMode.FAST_A1A2;
         if (showOpen) {
            StellarisCastBanner.triggerOpening(this.groundCenter);
         }
      }

      // 1. 全环境云层与永昼退让礼仪（交接至 VacuumAftermathFx 后即放权给余韵接管）
      if (!this.isCancelling() && !this.aftermathHandedOff && gAlpha > 0.05F) {
         Minecraft mc = Minecraft.getInstance();
         boolean inViewZone = this.isLocalCaster()
            || (mc.player != null && mc.player.position().distanceToSqr(this.groundCenter) <= Math.pow(Math.max(120.0, this.zoneRadius * 3.0), 2.0));
         if (inViewZone) {
            if (this.environmentKind == EnvironmentKind.OVERWORLD_OPEN) {
               StellarisCloudSuppression.requestSuppress(4);
            } else {
               ClientBladeVision.suppressFullbrightForTicks(4);
            }
         }
      }

      // 2. 联动无尽星空动态相变与常驻浑天仪翼展超频
      float nuc = nucleationPulse(st);
      float bhSurge = smoothstep(26.0F, 36.0F, st);
      if (!this.isCancelling() && gAlpha > 0.10F && st < SevenStarPattern.TICK_REDRAW_START) {
         StellarisPhaseState.triggerExternalSurge(Math.max(0.75F + 0.25F * nuc, 0.94F * bhSurge), 0.35F);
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

      if (st < 19.0F && !this.isCancelling()) {
         this.refreshCasterAnchor(level, 0.0F);
      }

      // 3. A4 14 波巨型星矢 + 64m 满域斐波那契天雷/流星火花触发（已移除模式 D 星海光幕与 Starlink 杂网）
      if (!this.isCancelling() && gAlpha > 0.05F
         && this.showcaseMode != ShowcaseMode.FAST_A5A7
         && this.showcaseMode != ShowcaseMode.FAST_A1A2
         && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH) {
         for (int w = 0; w < VOLLEY_WAVES; w++) {
            float impactTick = SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP;
            if (!this.waveImpacted[w] && st >= impactTick) {
               this.waveImpacted[w] = true;
               Vec3 imp = this.waveImpactGround[w];
               this.burstSpearImpactSparks(imp, StellarisManager.particles(), gAlpha);
               if (this.debugShowcase) {
                  level.playLocalSound(imp.x, imp.y + 1.5, imp.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.62F, 0.84F + (w % 7) * 0.06F, false);
                  level.playLocalSound(imp.x, imp.y + 1.5, imp.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.45F, 1.32F + (w / 7) * 0.16F, false);
               }
            }
         }
         int ambBudget = this.effectiveAmbientStrikeBudget(StellarisPipeline.INSTANCE.quality().effectiveSpec());
         for (int i = 0; i < ambBudget; i++) {
            AmbientStrike s = this.ambientStrikes[i];
            if (!s.sparked && st >= s.fireStoryTick) {
               s.sparked = true;
               this.burstAmbientStrikeSparks(s.groundPos, StellarisManager.particles(), gAlpha);
            }
         }
      }

      // 4. A5a 116t 坠地瞬间压爆火花 + A5b 真空倒吸 PCM (124t) + 129.0t 准时硬切 + A5c 5t 绝对死寂（分通道静音 + 粒子时间凝滞 0.05×）
      boolean allowClimax = this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2;
      if (allowClimax && !this.isCancelling()) {
         if (!this.plungeSparksBurst && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH
            && st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_SILENCE_START) {
            this.plungeSparksBurst = true;
            this.burstPlungeImpactSparks(StellarisManager.particles(), gAlpha);
         }

         if (!this.inhaleAudioStarted && st >= SevenStarPattern.TICK_IMPLOSION_START && st < SevenStarPattern.TICK_SILENCE_START) {
            this.inhaleAudioStarted = true;
            this.inhaleAudioHandle = StellarisProceduralAudio.playVacuumInhale(this.groundCenter.add(0.0, 3.0, 0.0), 1.0F);
         }

         if (st >= SevenStarPattern.TICK_SILENCE_START && st < SevenStarPattern.TICK_FINAL_RECKONING) {
            // 129.0t 刀切般截断真空倒吸，瞬间陷入真空死寂
            this.stopInhaleAudio();
            // 令全场空中星尘粒子流速降至 0.05×，视觉凝固悬浮于黑洞针尖奇点周围！
            StellarisManager.particles().requestMotionScale(0.05F);
            if (!this.silenceTriggered) {
               this.silenceTriggered = true;
               this.silenceOwnedByThis = this.isLocalListenerInSilenceZone();
            }
            if (this.silenceOwnedByThis && !this.silenceRestored) {
               AudioSilencer.requestSilence(3);
            }
         }
         lastSilenced = AudioSilencer.isSilenced();

         // 130t 静默 3D 活体预抓拍
         if (!this.victimsCaptured && st >= SevenStarPattern.TICK_SHATTER_PRECAPTURE) {
            if (this.debugShowcase) {
               this.captureShowcaseVictims(level);
            } else if (this.precapturedVictimIds.length > 0) {
               this.captureVictimsFromServerSnapshot(level);
            }
         }

         // 5. A6 Beat 1 — 光速断裂拍（134.0t 瞬间）：光爆星流 + 决定本客户端物理音速延迟拍数
         if (!this.climaxSparksBurst && st >= SevenStarPattern.TICK_FINAL_RECKONING) {
            this.climaxSparksBurst = true;
            this.stopInhaleAudio();
            if (this.climaxRealAgeStart < 0.0F) {
               this.climaxRealAgeStart = (float)this.age;
            }
            Minecraft mc = Minecraft.getInstance();
            double dist = (mc.player != null) ? mc.player.position().distanceTo(this.groundCenter) : 0.0;
            this.soundBoomDelayTicks = this.isLocalCaster()
               ? 5
               : Mth.clamp(5 + (int)Math.round(dist / 8.0), 5, 45);
            lastBoomDelayTicks = this.soundBoomDelayTicks;

            this.burstClimaxSupernovaParticles(StellarisManager.particles(), gAlpha);
            if (this.debugShowcase && !this.playedA6LightCrackCue) {
               this.playedA6LightCrackCue = true;
               level.playLocalSound(this.groundCenter.x, this.groundCenter.y + 2.5, this.groundCenter.z,
                  SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.25F, 0.78F, false);
            }
         }

         // 6. A6 Beat 2 — 音速延迟重力轰鸣拍（地震弹节拍：134t + delayTicks）
         if (this.climaxSparksBurst && !this.soundBoomFired && this.soundBoomDelayTicks >= 0) {
            float realSinceClimax = this.age - this.climaxRealAgeStart;
            if (realSinceClimax >= this.soundBoomDelayTicks) {
               this.soundBoomFired = true;
               this.soundBoomRealAge = (float)this.age;
               StellarisProceduralAudio.playGraviticBoom(this.groundCenter.add(0.0, 3.0, 0.0), 1.15F);
               if (this.silenceOwnedByThis && !this.silenceRestored) {
                  this.silenceRestored = true;
                  this.silenceOwnedByThis = false;
                  // 音速轰鸣炸响瞬间：外界 7 路通道以 12% 维持 2t 后经 3.0s (60t) 耳鸣斜坡缓缓复苏
                  AudioSilencer.requestTinnitusRecovery(2, 60);
               }
            }
         }

         // 7. A7 168t 无缝交接独立余韵（30s 主余韵 + 75s 漂移云洞伤疤）
         if (!this.aftermathHandedOff && st >= 168.0F) {
            this.handoffToAftermathIfEligible();
         }
      }

      // 8. 调试沙盒基础声景补发（A1~A5a 与关闭余韵时的 A7）
      if (this.debugShowcase && !this.isCancelling()) {
         boolean playIntro = this.showcaseMode != ShowcaseMode.FAST_A3A4
            && this.showcaseMode != ShowcaseMode.FAST_A5A7
            && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH;
         if (!this.playedA1Cue && st >= 0.5F && playIntro) {
            this.playedA1Cue = true;
            level.playLocalSound(this.groundCenter.x, this.groundCenter.y + 4.0, this.groundCenter.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.85F, 0.58F, false);
            level.playLocalSound(this.groundCenter.x, this.groundCenter.y + 2.0, this.groundCenter.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.80F, 0.38F, false);
         }
         if (!this.playedA2NucleationCue && st >= 12.0F && playIntro) {
            this.playedA2NucleationCue = true;
            level.playLocalSound(this.groundCenter.x, this.groundCenter.y + 2.5, this.groundCenter.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.92F, 1.48F, false);
         }
         if (!this.playedA2BurstCue && st >= 14.2F && playIntro) {
            this.playedA2BurstCue = true;
            level.playLocalSound(this.groundCenter.x, this.groundCenter.y + 2.5, this.groundCenter.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.55F, 0.56F, false);
         }
         if (!this.playedA3BlackHoleCue && st >= 27.8F && this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_A1A2 && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH) {
            this.playedA3BlackHoleCue = true;
            level.playLocalSound(this.zenithSingularity.x, this.zenithSingularity.y, this.zenithSingularity.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 0.78F, 0.50F, false);
            level.playLocalSound(this.zenithSingularity.x, this.zenithSingularity.y, this.zenithSingularity.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.65F, 0.65F, false);
         }
         if (allowClimax && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH) {
            if (!this.playedA5PlungeCue && st >= SevenStarPattern.TICK_CRITICAL_PINCH) {
               this.playedA5PlungeCue = true;
               level.playLocalSound(this.groundCenter.x, this.groundCenter.y + 6.0, this.groundCenter.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.85F, 0.52F, false);
            }
            if (!this.playedA5ImpactCue && st >= SevenStarPattern.TICK_PLUNGE_IMPACT) {
               this.playedA5ImpactCue = true;
               level.playLocalSound(this.groundCenter.x, this.groundCenter.y + 2.0, this.groundCenter.z, SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 1.02F, 0.44F, false);
            }
         }
         if (!this.playedA7RedrawCue && this.usesFallbackRedraw() && st >= SevenStarPattern.TICK_REDRAW_START) {
            this.playedA7RedrawCue = true;
            level.playLocalSound(this.groundCenter.x, this.groundCenter.y + 3.0, this.groundCenter.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.88F, 1.15F, false);
         }
      }
   }

   /** A5a 116t 黑洞轰然坠地瞬间：贴地高速溅射压爆星流。 */
   private void burstPlungeImpactSparks(StellarisParticles particles, float gAlpha) {
      float rateScale = SkyRenderBudget.current().particleRateScale();
      Vec3 core = this.groundCenter.add(0.0, 1.4, 0.0);
      int count = Math.max(24, Math.round(78 * rateScale));
      for (int i = 0; i < count; i++) {
         double theta = (Math.PI * 2.0 * i / count) + hash01(this.seed + 6100L, i * 13) * 0.25;
         double elev = 0.05 + hash01(this.seed + 6300L, i * 19) * 0.38;
         double dx = Math.cos(elev) * Math.cos(theta);
         double dy = Math.sin(elev);
         double dz = Math.cos(elev) * Math.sin(theta);
         float speed = 0.55F + hash01(this.seed + 6700L, i * 29) * 1.35F;
         int rgb = (i % 4 == 0) ? COL_WHITE : ((i % 2 == 0) ? COL_CYAN : COL_SAPPHIRE);
         particles.spawn(
            core.x + dx * 2.4, core.y + dy * 0.8, core.z + dz * 2.4,
            (float)(dx * speed), (float)(dy * speed * 0.72 + 0.08), (float)(dz * speed),
            core.x, core.y + 8.0, core.z,
            0.0F, 1.0F, 0.0F, 0.35F,
            0.092F, 3.2F, rgb, 3.8F * gAlpha, 22 + (i % 12),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            (i % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.VELOCITY_STREAK
         );
      }
   }

   private void burstClimaxSupernovaParticles(StellarisParticles particles, float gAlpha) {
      float rateScale = SkyRenderBudget.current().particleRateScale();
      Vec3 core = this.groundCenter.add(0.0, 3.0, 0.0);

      // 1. 爆心半球高速纯正蓝青星白星流爆发（零粉红紫）
      int radialCount = Math.max(64, Math.round(240 * rateScale));
      for (int i = 0; i < radialCount; i++) {
         double theta = hash01(this.seed + 7100L, i * 11) * Math.PI * 2.0;
         double elev = Math.pow(hash01(this.seed + 7300L, i * 17 + 3), 1.35) * (Math.PI * 0.48);
         double dx = Math.cos(elev) * Math.cos(theta);
         double dy = Math.sin(elev);
         double dz = Math.cos(elev) * Math.sin(theta);
         float speed = 0.78F + hash01(this.seed + 7700L, i * 23) * 2.25F;
         boolean streak = (i % 4) != 0;
         int rgb = (i % 6 == 0) ? COL_WHITE : ((i % 15 == 0) ? COL_GOLD : ((i % 2 == 0) ? COL_CYAN : COL_SAPPHIRE));
         particles.spawn(
            core.x + dx * 1.8, core.y + dy * 1.2, core.z + dz * 1.8,
            (float)(dx * speed), (float)(dy * speed * 0.85 + 0.14), (float)(dz * speed),
            core.x, core.y + 20.0, core.z,
            0.0F, 1.0F, 0.0F, 0.32F,
            streak ? 0.115F : 0.145F,
            streak ? 3.8F : 0.35F,
            rgb,
            (streak ? 4.8F : 3.8F) * gAlpha,
            40 + (i % 26),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            streak ? StellarisParticles.Shape.VELOCITY_STREAK : StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }

      // 1b. Step 7.6：沿冲天巨柱狂暴垂直轰射的 96 枚炽白×切伦科夫冰青电离速度流线洪流
      int pillarCount = Math.max(32, Math.round(96 * rateScale));
      float baseJetR = Math.max(4.5F, this.zoneRadius * 0.13F);
      for (int i = 0; i < pillarCount; i++) {
         double ang = hash01(this.seed + 7900L, i * 17) * Math.PI * 2.0;
         double rad = (0.35 + hash01(this.seed + 7950L, i * 23) * 1.15) * baseJetR;
         double startY = this.groundCenter.y + 0.8 + hash01(this.seed + 7980L, i * 31) * 14.0;
         float upSpd = 1.65F + hash01(this.seed + 8010L, i * 37) * 2.85F;
         float spread = 0.10F + hash01(this.seed + 8040L, i * 41) * 0.28F;
         int rgb = (i % 3 == 0) ? COL_WHITE : ((i % 2 == 0) ? COL_CYAN : COL_SAPPHIRE);
         particles.spawn(
            this.groundCenter.x + Math.cos(ang) * rad, startY, this.groundCenter.z + Math.sin(ang) * rad,
            (float)(Math.cos(ang) * spread), upSpd, (float)(Math.sin(ang) * spread),
            this.groundCenter.x, this.groundCenter.y + 120.0, this.groundCenter.z,
            0.0F, 1.0F, 0.0F, 0.45F,
            0.125F, 4.4F, rgb, 5.2F * gAlpha, 24 + (i % 18),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            StellarisParticles.Shape.VELOCITY_STREAK
         );
      }

      // 2. 每名预抓拍晶化目标周围爆出零重力上升冰青/星白晶骸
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
               0.0F, 1.0F, 0.0F, 0.26F,
               0.072F + (k % 3) * 0.022F, 0.25F,
               (k % 3 == 0) ? COL_WHITE : ((k % 2 == 0) ? COL_CYAN : COL_SAPPHIRE),
               3.4F * gAlpha, 42 + (k % 22),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               (k % 2 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE
            );
         }
      }
   }

   private void burstSpearImpactSparks(Vec3 impactPos, StellarisParticles particles, float gAlpha) {
      float rateScale = SkyRenderBudget.current().particleRateScale();
      int count = Math.max(10, Math.round(32 * rateScale));
      Vec3 bhCenter = this.zenithSingularity;

      for (int i = 0; i < count; i++) {
         double ang = (Math.PI * 2.0 * i / count) + hash01(this.seed + this.age * 17L, i) * 0.35;
         float speed = 0.28F + hash01(this.seed + this.age * 31L, i + 7) * 0.56F;
         float vy = 0.20F + hash01(this.seed + this.age * 53L, i + 13) * 0.46F;
         boolean streak = (i % 3) != 0;
         int rgb = (i % 5 == 0) ? COL_WHITE : ((i % 12 == 0) ? COL_GOLD : ((i % 2 == 0) ? COL_CYAN : COL_SAPPHIRE));
         particles.spawn(
            impactPos.x + Math.cos(ang) * 1.1, impactPos.y + 0.5, impactPos.z + Math.sin(ang) * 1.1,
            (float)(Math.cos(ang) * speed), vy, (float)(Math.sin(ang) * speed),
            bhCenter.x, bhCenter.y, bhCenter.z,
            0.0F, 1.0F, 0.0F, 0.52F,
            streak ? 0.075F : 0.100F, streak ? 2.6F : 0.25F,
            rgb, (streak ? 3.8F : 2.9F) * gAlpha, 26 + (i % 16),
            (i % 2 == 0) ? StellarisParticles.Operator.KEPLER_VORTEX : StellarisParticles.Operator.ZERO_G_DRIFT,
            streak ? StellarisParticles.Shape.VELOCITY_STREAK : StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   private void burstAmbientStrikeSparks(Vec3 impactPos, StellarisParticles particles, float gAlpha) {
      float rateScale = SkyRenderBudget.current().particleRateScale();
      int count = Math.max(3, Math.round(8 * rateScale));
      for (int i = 0; i < count; i++) {
         double ang = (Math.PI * 2.0 * i / count) + hash01(this.seed + this.age * 19L, i * 5) * 0.4;
         float spd = 0.16F + hash01(this.seed + this.age * 23L, i * 7) * 0.32F;
         float vy = 0.18F + hash01(this.seed + this.age * 29L, i * 11) * 0.30F;
         particles.spawn(
            impactPos.x, impactPos.y + 0.35, impactPos.z,
            (float)(Math.cos(ang) * spd), vy, (float)(Math.sin(ang) * spd),
            this.zenithSingularity.x, this.zenithSingularity.y, this.zenithSingularity.z,
            0.0F, 1.0F, 0.0F, 0.28F,
            0.068F, 2.2F,
            (i % 3 == 0) ? COL_WHITE : COL_CYAN,
            3.1F * gAlpha, 18 + (i % 10),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            StellarisParticles.Shape.VELOCITY_STREAK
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
      float r = st < 14.0F ? Mth.lerp(smoothstep(0.0F, 14.0F, st), 2.0F, this.zoneRadius) : this.bubbleRadius(st);
      if (r > 1.0F && st < 38.0F) {
         for (int k = 0; k < 14; k++) {
            double ang = (this.age * 0.17) + k * (Math.PI * 2.0 / 14.0);
            level.addParticle(ParticleTypes.END_ROD, this.groundCenter.x + Math.cos(ang) * r, this.groundCenter.y + 0.6, this.groundCenter.z + Math.sin(ang) * r, 0.0, 0.08, 0.0);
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
      if (this.isCinematicFullySuppressed() && st < 58.0F) {
         return null;
      }
      boolean expired = (this.showcaseMode == ShowcaseMode.FAST_A3A4)
         ? (st >= SevenStarPattern.DEFAULT_DURATION - 4.0F)
         : (st >= SevenStarPattern.TICK_SILENCE_START + 0.5F);
      if (gAlpha <= 0.01F || st < 23.0F || expired) {
         return null;
      }
      float bhR = Math.max(3.0F, this.currentBlackHoleRadius(Math.min(Math.max(st, 36.0F), 123.0F)));
      float capR = Math.min((float)quality.captureRadius(), Math.max(72.0F, bhR * 18.0F));
      return new StellarisWorldCapture.Request(this.currentBlackHoleCenter(st), capR, quality.captureEntities());
   }

   @Override
   public void collectSkyRequests(FxFrame frame, StellarisQuality.Spec quality, StellarisSkyRequest out) {
      beginTelemetryFrameIfNeeded();
      float st = this.storyTick(frame.partialTick);
      this.recordPrimaryFocusTelemetry(frame.camera, st);
      // 一旦 168t 交接给 VacuumAftermathFx，立即放权天空与云洞由余韵无缝续播（杜绝双次提交）
      if (this.isCinematicFullySuppressed() || this.aftermathHandedOff) {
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
         0.32F * (1.0F - smoothstep(6.0F, 22.0F, st)) + 0.90F * nuc + 0.62F * bhBirthPulse + 0.22F * smoothstep(42.0F, 56.0F, st),
         0.0F, 1.0F
      );

      for (int i = 0; i < STAR_COUNT; i++) {
         float ig = this.starIgnite(st, i);
         float wp = this.starWavePulse(st, i);
         this.starIgniteScratch[i] = Mth.clamp(ig + 0.40F * wp, 0.0F, 1.0F);
      }

      boolean allowOverworldClouds = (this.environmentKind == EnvironmentKind.OVERWORLD_OPEN);
      boolean deepSpaceVoid = (this.environmentKind == EnvironmentKind.END_VOID || this.environmentKind == EnvironmentKind.NETHER_CAVERN);
      boolean cloudPassAllowed = allowOverworldClouds && StellarisPipeline.INSTANCE.cloudHoleAllowed(quality);
      boolean analyticalCloudFallback = allowOverworldClouds && !cloudPassAllowed;

      // 1. 360° 全天立体体积星海穹顶（纯净深空蓝青金白，已修复高空地平线橙黄渗色）
      CelestialNebulaDomePass.FullDomeDesc dome = new CelestialNebulaDomePass.FullDomeDesc(
         this.currentBlackHoleCenter(st),
         Math.max(140.0F, this.zoneRadius * 3.2F),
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

      // 2. 球壳双尺度 3 八度 Beer-Powder 银边体积云洞（开口半径对齐 64m+ 真实结界尺度）
      if (cloudPassAllowed && st >= 12.5F) {
         float holeOpen = smoothstep(13.2F, 36.0F, st);
         float targetHoleR = Math.max(54.0F, this.zoneRadius * 1.15F);
         float wallOuterR = targetHoleR + Math.max(60.0F, this.zoneRadius * 1.25F);
         float cloudBaseRelY = this.cloudBaseRelY();
         float cloudAlpha = gAlpha * smoothstep(12.5F, 18.5F, st);
         int lightRgb = blendRgb(COL_CYAN, COL_WHITE, Math.max(nuc, bhBirthPulse) * 0.55F);

         StellarisCloudHolePass.CloudHoleDesc hole = new StellarisCloudHolePass.CloudHoleDesc(
            this.groundCenter,
            targetHoleR,
            wallOuterR,
            cloudBaseRelY,
            26.0F,
            holeOpen,
            0.88F + 0.32F * Math.max(nuc, bhBirthPulse),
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
      Vec3 core = this.groundCenter.add(0.0, 3.0, 0.0);

      // 1. A5 116t 黑洞轰然坠地前置引力波脉冲
      if (!this.plungeRippleInjected && st >= SevenStarPattern.TICK_PLUNGE_IMPACT) {
         this.plungeRippleInjected = true;
         out.addImpulse(core, 0.068F, 1.38F, 0.25F);
      }
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 12.0F) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / 12.0F, 0.0F, 1.0F);
         float r = Mth.lerp(1.0F - (1.0F - p) * (1.0F - p), 2.5F, this.zoneRadius * 0.72F);
         out.addAnalyticRing(core, r, (1.0F - p) * 0.72F * gAlpha, p);
      }

      // 2. A6 Beat 2 — 音速重力轰鸣到达瞬间注入 5 波源 GPU 2D Verlet 物理引力波干涉（与次低频轰鸣毫米级对齐！）
      if (this.soundBoomFired && !this.climaxRippleInjected) {
         this.climaxRippleInjected = true;
         out.addImpulse(core, 0.092F, 2.25F, 0.88F);
         double ringR = Math.min(16.0, this.zoneRadius * 0.28);
         for (int k = 0; k < 4; k++) {
            double ang = k * (Math.PI * 0.5) + this.seed01 * Math.PI * 2.0;
            out.addImpulse(core.add(Math.cos(ang) * ringR, 0.6, Math.sin(ang) * ringR), 0.058F, 1.20F, 0.35F + k * 0.18F);
         }
      }
      if (this.soundBoomFired && this.soundBoomRealAge >= 0.0F) {
         float boomAge = this.age(frame.partialTick) - this.soundBoomRealAge;
         if (boomAge >= 0.0F && boomAge <= 26.0F) {
            float fade = 1.0F - Mth.clamp(boomAge / 26.0F, 0.0F, 1.0F);
            out.chromaScale = Math.max(out.chromaScale, 1.0F + 0.38F * fade);
            out.glowScale = Math.max(out.glowScale, 1.0F + 0.26F * fade);
            float p1 = Mth.clamp(boomAge / 22.0F, 0.0F, 1.0F);
            if (p1 < 1.0F) {
               float r1 = Mth.lerp(1.0F - (float)Math.pow(1.0F - p1, 2.2), 3.0F, this.zoneRadius * 1.18F);
               out.addAnalyticRing(core, r1, (1.0F - p1) * 1.15F * gAlpha, p1);
            }
            float p2 = Mth.clamp((boomAge - 3.5F) / 22.0F, 0.0F, 1.0F);
            if (p2 > 0.0F && p2 < 1.0F) {
               float r2 = Mth.lerp(1.0F - (float)Math.pow(1.0F - p2, 2.0), 2.2F, this.zoneRadius * 0.90F);
               out.addAnalyticRing(core, r2, (1.0F - p2) * 0.82F * gAlpha, p2);
            }
         }
      }
   }

   @Override
   public boolean hasBody() {
      return true;
   }

   // ─────────── Step 7.6 毁灭级冲天伽马巨柱与抹除核爆同源几何函数（Body/HDR/Warp/丝带/闪电严格对齐） ───────────

   private float cloudBaseRelY() {
      return Math.max(54.0F, (float)(this.zenithSingularity.y - this.groundCenter.y) + 10.0F);
   }

   private float climaxJetMaxHeight() {
      return this.enclosedSpace
         ? Math.min(58.0F, Math.max(12.0F, this.ceilingClearance - 0.8F))
         : Mth.clamp(this.zoneRadius * 2.85F, 136.0F, 196.0F);
   }

   /** 2.6 tick 瞬刺苍穹的爆发式升空曲线，彻底消除旧版缓慢爬升的绵软感。 */
   private float climaxJetCurrentHeight(float cAge) {
      float reach = 1.0F - (float)Math.pow(1.0F - smoothstep(0.0F, 2.6F, cAge), 3.0);
      return this.climaxJetMaxHeight() * reach;
   }

   /** 0~3.2t 瞬间炮口过载膨胀至 ~19m 直径擎天巨柱 → 稳态雄伟喷发 → 18~33.6t 极限捏缩成发丝白射线干脆截断。 */
   private float climaxJetOuterRadius(float cAge) {
      float peakR = Math.max(5.6F, this.zoneRadius * 0.145F) * Math.min(1.35F, this.visualScale);
      if (this.enclosedSpace) {
         peakR = Math.min(peakR, Math.max(2.6F, this.ceilingClearance * 0.24F));
      }
      float burstExpand = smoothstep(0.0F, 1.4F, cAge);
      float settle = Mth.lerp(smoothstep(2.2F, 7.5F, cAge), 1.0F, 0.78F);
      float pinchT = smoothstep(17.5F, 33.4F, cAge);
      float pinchScale = Mth.lerp(pinchT * pinchT, 1.0F, 0.11F);
      return peakR * (0.28F + 0.72F * burstExpand) * settle * pinchScale;
   }

   private float climaxJetCollapseProgress(float cAge) {
      return smoothstep(18.0F, 33.6F, cAge);
   }

   private float climaxJetEnvelope(float cAge, float gAlpha) {
      if (cAge < 0.0F || cAge > 33.8F) {
         return 0.0F;
      }
      return smoothstep(0.0F, 0.75F, cAge) * (1.0F - smoothstep(30.5F, 33.8F, cAge)) * gAlpha;
   }

   /** 洞穴/下界环境下自动压扁核爆波穹纵横比，防止高穹顶穿破岩顶露馅。 */
   private float clampedDomeVScale(float radius, float desiredVScale) {
      if (!this.enclosedSpace || radius <= 0.1F) {
         return desiredVScale;
      }
      float maxH = Math.max(2.6F, this.ceilingClearance * 0.84F);
      return Math.min(desiredVScale, maxH / radius);
   }

   /**
    * 线性预乘暗部本体层（Body Pass）：
    * 为 A5b 42 枚倒灌黑曜冰晶、A6 毁灭级实心冲天巨柱极夜暗核（96% 不透光）与 54 枚弹射黑曜冰晶立住高对比轮廓，确保正午白昼下依然锋利不发灰。
    */
   @Override
   public void renderBody(FxGeometry geo, FxFrame frame) {
      if (this.isCinematicFullySuppressed()) {
         return;
      }
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      boolean allowClimax = this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2;
      if (!allowClimax || gAlpha <= 0.005F) {
         return;
      }

      // 1. A5b (116~129t) 42 枚 3D 黑曜冰晶碎刃螺旋吸入奇点（深空暗黑曜本体）
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_SILENCE_START) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / (SevenStarPattern.TICK_SILENCE_START - SevenStarPattern.TICK_PLUNGE_IMPACT), 0.0F, 1.0F);
         float alpha = smoothstep(0.0F, 0.14F, p) * (1.0F - smoothstep(0.88F, 1.0F, p)) * gAlpha;
         if (alpha > 0.01F) {
            this.drawInwardCrystalShards(geo, frame, st, p, alpha, true);
         }
      }

      // 2. A6 (134~168t) 毁灭级实心冲天巨柱极夜暗核 + 爆心喷发基座暗壳 + 54 枚弹射烧蚀 3D 黑曜冰晶暗体
      if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= 168.0F) {
         float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
         float jetEnv = this.climaxJetEnvelope(cAge, gAlpha);
         if (jetEnv > 0.01F) {
            float curH = this.climaxJetCurrentHeight(cAge);
            float outerR = this.climaxJetOuterRadius(cAge);
            float collapseP = this.climaxJetCollapseProgress(cAge);
            float wavePos = Mth.clamp(cAge / 7.5F, 0.0F, 1.0F);
            this.tmpA.set((float)(this.groundCenter.x - frame.camera.x), (float)(this.groundCenter.y - 0.6 - frame.camera.y), (float)(this.groundCenter.z - frame.camera.z));
            this.tmpB.set(this.tmpA.x, this.tmpA.y + curH + 0.6F, this.tmpA.z);
            // 启用 stStylePlasmaBeam 的 Annihilation Pillar 模式（FxParams.x = -2.0F），94~96% 实心极夜暗核托底
            geo.begin(FxGeometry.Style.PLASMA_BEAM, 1.0F, 0.6F, -2.0F, -6.2F, collapseP, wavePos);
            geo.cylinder(this.tmpA, this.tmpB, outerR * 0.92F, outerR * 1.18F, 20, frame.time * 0.85F, 0.04F, 0.16F, 0.42F, jetEnv * 0.96F);
            geo.end();

            // 爆心底座倒喇叭形等离子喷发暗核（压住地面背景，让柱基沸腾火裙立体厚重）
            float baseH = Math.min(curH * 0.55F, this.enclosedSpace ? Math.max(4.5F, this.ceilingClearance * 0.38F) : 22.0F);
            this.tmpB.set(this.tmpA.x, this.tmpA.y + baseH, this.tmpA.z);
            geo.begin(FxGeometry.Style.SHOCK_CONE, 0.95F, 0.8F, Mth.clamp(cAge / 14.0F, 0.0F, 1.0F), 4.2F, 0.72F, 0.95F);
            geo.cylinder(this.tmpA, this.tmpB, outerR * 2.45F, outerR * 1.02F, 24, -frame.time * 0.9F, 0.03F, 0.10F, 0.28F, jetEnv * 0.82F);
            geo.end();
         }

         float shardProg = Mth.clamp(cAge / 30.0F, 0.0F, 1.0F);
         float shardAlpha = smoothstep(0.0F, 0.06F, shardProg) * (1.0F - smoothstep(0.75F, 1.0F, shardProg)) * gAlpha;
         if (shardAlpha > 0.01F) {
            this.drawEjectedCrystalShards(geo, frame, shardProg, shardAlpha, true);
         }
      }
   }

   /**
    * 全分辨率线性 HDR 3D 几何奇观层（Step 7.5 核心视觉盛宴）：
    * <ul>
    *   <li>A3~A5a：黑洞吸积盘外围 2 道极细中空天文轨道刻度环（彻底取代笨重发白浮雕盘）；</li>
    *   <li>A4：满域天雷落点锐利冰青激波环；</li>
    *   <li>A5a：黑洞再入大气蓝青燃烧激波锥（REENTRY）+ 天顶等离子轨尾（PLASMA_BEAM）+ 116t 接地马赫激波裙（SHOCK_CONE）；</li>
    *   <li>A5b：42 枚 3D 黑曜冰晶碎刃螺旋倒灌（CRYSTAL_SHARD）；</li>
    *   <li>A6（134~168t）七大极锐宇宙奇观：韦布 8 芒星核（GLOW）、100m 对数旋涡星系盘（DISK）、140m 双极伽马喷流（PLASMA_BEAM）、
    *       85m 三轴正交超细浑天星环（RIBBON torus）、54 枚弹射烧蚀冰晶（CRYSTAL_SHARD）、&lt;=8m 贴地冰雾低矮激波环（SHOCK_CONE + RING）。</li>
    * </ul>
    */
   @Override
   public void renderGeometry(FxGeometry geo, FxFrame frame) {
      if (this.isCinematicFullySuppressed()) {
         return;
      }
      this.advanceContinuousClocks(frame.partialTick);
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.005F) {
         return;
      }
      boolean allowClimax = this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2;

      // ─── 1. A3~A5a：巨型黑洞吸积盘外围 2 道极细中空天文轨道刻度环（零发白盘面，纯正冰青 + <5% 克制星金刻度） ───
      float bhR = this.currentBlackHoleRadius(st);
      float bhFade = this.blackHoleFadeEnv(st, gAlpha);
      if (bhR > 0.8F && bhFade > 0.01F && st < SevenStarPattern.TICK_IMPLOSION_START + 2.0F) {
         float ringFade = bhFade * (1.0F - smoothstep(SevenStarPattern.TICK_IMPLOSION_START - 2.0F, SevenStarPattern.TICK_IMPLOSION_START + 2.0F, st));
         if (ringFade > 0.01F) {
            Vec3 bhC = this.currentBlackHoleCenter(st);
            Vector3f bhRel = frame.rel(bhC);
            Vector3f bhAxis = this.computeBlackHoleAxis(st);
            float outerR1 = bhR * 3.15F;
            float outerR2 = bhR * 3.65F;
            geo.occluder(bhRel, bhR * 0.72F);
            // 内刻度环：极细切伦科夫冰青 72 刻度天文游标环
            geo.begin(FxGeometry.Style.RIBBON, 1.95F * ringFade, 0.5F, 5.5F, 72.0F, 0.06F, 0.42F);
            geo.torus(bhRel, bhAxis, outerR1, Math.max(0.08F, bhR * 0.014F), 64, 5, this.orbitalSpinRad * 0.35F, 0.14F, 0.88F, 1.00F, ringFade * 0.88F);
            geo.end();
            // 外刻度环：微微斜交 14° 的极细星金×冰白赤经辅助环
            Vector3f tiltedAxis = this.tmpA.set(bhAxis.x * 0.65F + 0.22F, bhAxis.y, bhAxis.z * 0.65F - 0.18F).normalize();
            geo.begin(FxGeometry.Style.RIBBON, 1.55F * ringFade, 0.5F, 6.2F, 36.0F, -0.04F, 0.28F);
            geo.torus(bhRel, tiltedAxis, outerR2, Math.max(0.06F, bhR * 0.010F), 64, 5, -this.orbitalSpinRad * 0.24F, 0.95F, 0.80F, 0.44F, ringFade * 0.56F);
            geo.end();
            geo.clearOccluder();
         }
      }

      // ─── 2. A4：满域斐波那契天雷落点锐利冰青激波环 ───
      if (this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_A1A2 && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH
         && st >= SevenStarPattern.TICK_VOLLEY_START && st <= 104.0F) {
         int ambBudget = this.effectiveAmbientStrikeBudget(StellarisPipeline.INSTANCE.quality().effectiveSpec());
         boolean opened = false;
         for (int i = 0; i < ambBudget; i++) {
            AmbientStrike s = this.ambientStrikes[i];
            float dt = st - s.fireStoryTick;
            if (dt < 0.0F || dt > 7.5F) {
               continue;
            }
            float p = Mth.clamp(dt / 7.5F, 0.0F, 1.0F);
            float a = smoothstep(0.0F, 0.12F, p) * (1.0F - smoothstep(0.45F, 1.0F, p)) * gAlpha;
            if (a <= 0.02F) {
               continue;
            }
            if (!opened) {
               opened = true;
               geo.begin(FxGeometry.Style.RING, 2.4F, 0.25F, 0.86F, 0.045F, 0.0F, 0.0F);
            }
            float rad = Mth.lerp(1.0F - (1.0F - p) * (1.0F - p), 1.4F, 7.6F);
            Vector3f pRel = frame.rel(s.groundPos.add(0.0, 0.18, 0.0));
            geo.quad(pRel, this.tmpA.set(rad, 0.0F, 0.0F), this.tmpB.set(0.0F, 0.0F, rad), 0.16F, 0.90F, 1.00F, a * 0.78F);
         }
         if (opened) {
            geo.end();
         }
      }

      if (!allowClimax) {
         return;
      }

      // ─── 3. A5a (96~116t)：黑洞再入燃烧激波锥（REENTRY）+ 天顶等离子轨尾（PLASMA_BEAM）+ 收紧锁地环 ───
      if (st >= SevenStarPattern.TICK_PLUNGE_START && st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 6.0F) {
         float pPlunge = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_START) / (SevenStarPattern.TICK_PLUNGE_IMPACT - SevenStarPattern.TICK_PLUNGE_START), 0.0F, 1.0F);
         Vec3 bhC = this.currentBlackHoleCenter(st);
         Vector3f bhRel = frame.rel(bhC);
         if (st < SevenStarPattern.TICK_PLUNGE_IMPACT + 0.5F) {
            float reentryA = smoothstep(0.04F, 0.22F, pPlunge) * gAlpha;
            float coneR = Math.max(4.5F, bhR * 1.48F);
            this.tmpA.set(bhRel.x, bhRel.y - bhR * 0.85F, bhRel.z);
            this.tmpB.set(bhRel.x, bhRel.y + bhR * 2.15F, bhRel.z);
            geo.begin(FxGeometry.Style.REENTRY, 2.25F * reentryA, 0.8F, 1.35F, 2.0F, 2.6F, pPlunge);
            geo.cylinder(this.tmpA, this.tmpB, coneR * 0.45F, coneR * 1.65F, 20, frame.time * 1.4F, 0.14F, 0.72F, 1.00F, reentryA * 0.88F);
            geo.end();

            // 垂直天顶→黑洞离子尾迹光柱
            Vector3f zenRel = frame.rel(this.zenithSingularity);
            if (zenRel.y > bhRel.y + 2.0F) {
               geo.begin(FxGeometry.Style.PLASMA_BEAM, 1.85F * reentryA, 1.2F, 2.0F, -4.0F, 0.0F, pPlunge);
               geo.cylinder(bhRel, zenRel, Math.max(1.2F, bhR * 0.34F), Math.max(2.6F, bhR * 0.68F), 14, frame.time * 1.1F, 0.14F, 0.86F, 1.00F, reentryA * 0.68F);
               geo.end();
            }

            // 地面向心收紧锁地警示双环（外环切伦科夫冰青刻度 + 内环炽白压迫缩圈）
            float lockR = Mth.lerp(pPlunge * pPlunge, this.zoneRadius * 0.62F, 4.2F);
            Vector3f gRel = frame.rel(this.groundCenter.add(0.0, 0.22, 0.0));
            geo.begin(FxGeometry.Style.RING, 2.6F * reentryA, 0.3F, 0.90F, 0.022F, 36.0F, 0.55F);
            geo.quad(gRel, this.tmpA.set(lockR, 0.0F, 0.0F), this.tmpB.set(0.0F, 0.0F, lockR), 0.16F, 0.92F, 1.00F, reentryA * 0.88F);
            geo.end();

            float innerLockR = Mth.lerp(pPlunge, this.zoneRadius * 0.32F, 2.2F);
            geo.begin(FxGeometry.Style.RING, 3.2F * reentryA, 0.3F, 0.92F, 0.028F, 0.0F, 0.0F);
            geo.quad(gRel, this.tmpA.set(innerLockR, 0.0F, 0.0F), this.tmpB.set(0.0F, 0.0F, innerLockR), 0.82F, 0.97F, 1.00F, reentryA * 0.85F);
            geo.end();
         }

         // 116t 接地瞬间：重型 3D 马赫冲击波裙（SHOCK_CONE）+ 贴地炽白冲击锋环
         if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 8.0F) {
            float mP = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / 8.0F, 0.0F, 1.0F);
            float mEase = 1.0F - (float)Math.pow(1.0F - mP, 2.4);
            float mA = smoothstep(0.0F, 0.10F, mP) * (1.0F - smoothstep(0.42F, 1.0F, mP)) * gAlpha;
            float skirtR = Mth.lerp(mEase, 4.2F, this.zoneRadius * 0.68F);
            float skirtH = this.enclosedSpace ? Math.min(8.5F, Math.max(3.2F, this.ceilingClearance * 0.48F)) : 9.6F;
            Vector3f gBase = frame.rel(this.groundCenter.add(0.0, 0.25, 0.0));
            Vector3f gTop = frame.rel(this.groundCenter.add(0.0, skirtH, 0.0));
            geo.begin(FxGeometry.Style.SHOCK_CONE, 3.4F * mA, 0.8F, mP, 4.0F, 0.68F, 0.95F);
            geo.cylinder(gBase, gTop, skirtR, skirtR * 0.44F, 32, frame.time * 1.1F, 0.22F, 0.92F, 1.00F, mA * 0.95F);
            geo.end();

            geo.begin(FxGeometry.Style.RING, 3.8F * mA, 0.35F, 0.94F, 0.022F, 0.0F, 0.0F);
            geo.quad(gBase, this.tmpA.set(skirtR * 1.12F, 0.0F, 0.0F), this.tmpB.set(0.0F, 0.0F, skirtR * 1.12F), 0.86F, 0.98F, 1.00F, mA * 0.92F);
            geo.end();
         }
      }

      // ─── 4. A5b (116~129t)：42 枚 3D 黑曜冰晶碎刃螺旋倒灌（发光青白晶脉边缘） ───
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_SILENCE_START) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / (SevenStarPattern.TICK_SILENCE_START - SevenStarPattern.TICK_PLUNGE_IMPACT), 0.0F, 1.0F);
         float alpha = smoothstep(0.0F, 0.14F, p) * (1.0F - smoothstep(0.88F, 1.0F, p)) * gAlpha;
         if (alpha > 0.01F) {
            this.drawInwardCrystalShards(geo, frame, st, p, alpha, false);
         }
      }

      // ─── 5. A6 (134~168t)：DE 抹除式大爆炸 × 毁灭级五层冲天伽马巨柱 × 星系深渊降临 ───
      if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= 172.0F) {
         float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
         Vector3f coreRel = frame.rel(this.groundCenter.add(0.0, 3.6, 0.0));

         // 奇观 (1)：超锐韦布望远镜 8 芒针尖衍射爆心星核（伴随初爆耀斑炸裂天地）
         float coreA = smoothstep(0.0F, 0.6F, cAge) * (1.0F - smoothstep(8.0F, 24.0F, cAge)) * gAlpha;
         if (coreA > 0.008F) {
            float coreSize = Mth.lerp(smoothstep(0.0F, 12.0F, cAge), 28.0F, 48.0F) * this.visualScale;
            geo.begin(FxGeometry.Style.GLOW, 4.8F * coreA, 0.6F, 3.8F, 2.2F, 1.15F, 2.40F);
            geo.billboard(coreRel, coreSize, cAge * 0.014F, 0.82F, 0.98F, 1.00F, coreA);
            geo.end();
         }

         // 奇观 (2)：90~100m 级赤道对数旋涡星系盘（随白炽抹除闪光退潮缓缓显露，168t 与 Aftermath L1 无缝衔接！）
         float galUnfurl = 1.0F - (float)Math.pow(1.0F - smoothstep(1.5F, 14.0F, cAge), 2.4);
         float galFade = smoothstep(1.8F, 5.5F, cAge) * (this.aftermathHandedOff ? (1.0F - smoothstep(34.0F, 38.0F, cAge)) : (1.0F - smoothstep(24.0F, 36.0F, cAge))) * gAlpha;
         if (galFade > 0.008F) {
            float galR = Math.max(46.0F, this.zoneRadius * 1.52F) * (0.24F + 0.76F * galUnfurl);
            float discY = this.enclosedSpace ? Math.min(4.2F, this.ceilingClearance * 0.35F) : 4.2F;
            Vector3f discRel = frame.rel(this.groundCenter.add(0.0, discY, 0.0));
            this.tmpA.set(galR, galR * 0.09F, 0.0F);
            this.tmpB.set(0.0F, -galR * 0.07F, galR);
            float galAlpha = Mth.lerp(smoothstep(18.0F, 34.0F, cAge), 0.92F, 0.48F) * galFade;
            geo.begin(FxGeometry.Style.DISK, 2.30F * galFade, 1.4F, 0.08F, 0.48F, this.seed01, -1.25F);
            geo.quad(discRel, this.tmpA, this.tmpB, 0.14F, 0.66F, 1.00F, galAlpha);
            geo.end();
         }

         // 奇观 (3)：Step 7.6 毁灭级五层冲天伽马巨柱（2.6t 瞬刺 195m 苍穹 · 19m 级粗度 · 底座沸腾喷发裙 · 5 道高速升空马赫环 · 贯天穿穹顶爆环）
         float jetEnv = this.climaxJetEnvelope(cAge, gAlpha);
         if (jetEnv > 0.008F) {
            float curH = this.climaxJetCurrentHeight(cAge);
            float outerJetR = this.climaxJetOuterRadius(cAge);
            float innerJetR = outerJetR * 0.56F;
            float sheathJetR = outerJetR * 1.46F;
            float collapseP = this.climaxJetCollapseProgress(cAge);
            float wavePos = Mth.clamp(cAge / 7.5F, 0.0F, 1.0F);
            float ignBoost = 1.0F + 0.65F * (1.0F - smoothstep(0.0F, 5.5F, cAge));
            float pinchBoost = 1.0F + 0.95F * smoothstep(20.0F, 31.5F, cAge);

            this.tmpA.set((float)(this.groundCenter.x - frame.camera.x), (float)(this.groundCenter.y - 0.5 - frame.camera.y), (float)(this.groundCenter.z - frame.camera.z));
            this.tmpB.set(this.tmpA.x, this.tmpA.y + curH + 0.5F, this.tmpA.z);

            // 3a. 外层高速螺旋电离等离子巨鞘（扩口至天穹，赋予巨柱翻涌的电离边界）
            geo.begin(FxGeometry.Style.PLASMA_BEAM, 2.85F * jetEnv * ignBoost, 1.2F, -1.0F, -4.8F, collapseP, wavePos);
            geo.cylinder(this.tmpA, this.tmpB, sheathJetR * 0.88F, sheathJetR * 1.38F, 20, frame.time * 1.35F, 0.14F, 0.82F, 1.00F, jetEnv * 0.84F);
            geo.end();

            // 3b. 主柱实心白热核（Annihilation Pillar 模式：高能切伦科夫冰青包裹 14~20 HDR 绝对星白轴芯）
            geo.begin(FxGeometry.Style.PLASMA_BEAM, 4.65F * jetEnv * ignBoost * pinchBoost, 0.7F, -2.0F, -7.6F, collapseP, wavePos);
            geo.cylinder(this.tmpA, this.tmpB, outerJetR * 0.95F, outerJetR * 1.12F, 20, -frame.time * 1.9F, 0.42F, 0.95F, 1.00F, jetEnv);
            geo.end();

            // 3c. 最核心极炽星白奇点脊柱（保证无论远近 320m+ 都能看到刺破苍穹的绝对白热脊线！）
            geo.begin(FxGeometry.Style.PLASMA_BEAM, 6.20F * jetEnv * pinchBoost, 0.4F, -2.0F, -10.5F, collapseP, wavePos);
            geo.cylinder(this.tmpA, this.tmpB, innerJetR * 0.85F, innerJetR * 0.96F, 14, frame.time * 2.8F, 0.94F, 0.99F, 1.00F, jetEnv);
            geo.end();

            // 3d. 爆心底座倒喇叭形沸腾等离子喷发裙（焊接巨柱与大地陨坑，消除“光柱直插地面”的生硬感！）
            float baseH = Math.min(curH * 0.55F, this.enclosedSpace ? Math.max(4.5F, this.ceilingClearance * 0.40F) : 23.0F);
            float baseFade = jetEnv * (1.0F - smoothstep(22.0F, 33.2F, cAge));
            if (baseFade > 0.01F) {
               this.tmpC.set(this.tmpA.x, this.tmpA.y + baseH, this.tmpA.z);
               geo.begin(FxGeometry.Style.SHOCK_CONE, 3.95F * baseFade * ignBoost, 0.9F, Mth.clamp(cAge / 12.0F, 0.0F, 1.0F), 5.2F, 0.78F, 1.15F);
               geo.cylinder(this.tmpA, this.tmpC, outerJetR * 2.75F, outerJetR * 1.06F, 28, frame.time * 1.4F, 0.24F, 0.92F, 1.00F, baseFade * 0.95F);
               geo.end();

               // 爆心底座二次炽白熔融喷口环
               this.tmpD.set(this.tmpA.x, this.tmpA.y + 0.35F, this.tmpA.z);
               float meltR = outerJetR * (2.95F + 0.45F * Mth.sin(frame.time * 14.0F));
               geo.begin(FxGeometry.Style.RING, 4.4F * baseFade * ignBoost, 0.4F, 0.78F, 0.085F, 0.0F, 0.0F);
               geo.quad(this.tmpD, this.tmpE.set(meltR, 0.0F, 0.0F), this.tmpF.set(0.0F, 0.0F, meltR), 0.80F, 0.97F, 1.00F, baseFade * 0.94F);
               geo.end();
            }

            // 3e. 5 道沿柱身超音速呼啸升空的马赫爆震星环（从爆心不断炸出直冲云霄，赋予光束惊人的上冲速度与力量感！）
            if (cAge <= 26.0F) {
               for (int k = 0; k < 5; k++) {
                  float launchT = k * 3.4F;
                  float localAge = cAge - launchT;
                  if (localAge < 0.0F || localAge > 11.5F) {
                     continue;
                  }
                  float mp = Mth.clamp(localAge / 11.5F, 0.0F, 1.0F);
                  float mEase = 1.0F - (float)Math.pow(1.0F - mp, 1.85);
                  float mA = smoothstep(0.0F, 0.10F, mp) * (1.0F - smoothstep(0.55F, 1.0F, mp)) * jetEnv;
                  if (mA <= 0.015F) {
                     continue;
                  }
                  float ringY = Math.min(curH * 0.94F, 2.2F + mEase * Math.min(curH * 0.92F, 138.0F));
                  float ringR = outerJetR * (1.25F + mEase * 2.15F);
                  float tubeR = Math.max(0.28F, outerJetR * 0.14F * (1.0F - mp * 0.45F));
                  this.tmpC.set(this.tmpA.x, this.tmpA.y + ringY, this.tmpA.z);
                  this.tmpD.set(0.0F, 1.0F, 0.0F);

                  geo.begin(FxGeometry.Style.RIBBON, 4.2F * mA, 0.4F, 3.2F, 0.0F, 0.0F, 0.68F);
                  geo.torus(this.tmpC, this.tmpD, ringR, tubeR, 36, 5, frame.time * (k % 2 == 0 ? 1.8F : -1.8F),
                     (k % 2 == 0) ? 0.82F : 0.18F, 0.96F, 1.00F, mA * 0.96F);
                  geo.end();

                  geo.begin(FxGeometry.Style.RING, 3.6F * mA, 0.35F, 0.88F, 0.036F, 0.0F, 0.0F);
                  geo.quad(this.tmpC, this.tmpE.set(ringR * 1.48F, 0.0F, 0.0F), this.tmpF.set(0.0F, 0.0F, ringR * 1.48F),
                     0.34F, 0.94F, 1.00F, mA * 0.86F);
                  geo.end();
               }
            }

            // 3f. 贯天穿穹顶爆环（Sky-Pierce Impact Halo：光柱直刺天穹/云洞瞬间在高空炸开直径百米的苍穹冲击环！）
            if (cAge >= 1.4F && cAge <= 26.0F) {
               float skyAge = cAge - 1.4F;
               float sp = Mth.clamp(skyAge / 24.6F, 0.0F, 1.0F);
               float sEase = 1.0F - (float)Math.pow(1.0F - sp, 2.6);
               float sA = smoothstep(0.0F, 0.06F, sp) * (1.0F - smoothstep(0.45F, 1.0F, sp)) * gAlpha;
               if (sA > 0.01F) {
                  float pierceH = this.enclosedSpace
                     ? Math.max(4.0F, this.ceilingClearance - 1.1F)
                     : Math.min(curH * 0.92F, Math.max(66.0F, (float)(this.zenithSingularity.y - this.groundCenter.y) + 22.0F));
                  float haloR1 = Mth.lerp(sEase, outerJetR * 1.5F, this.enclosedSpace ? Math.min(28.0F, this.zoneRadius * 0.65F) : Math.max(48.0F, this.zoneRadius * 0.98F));
                  float haloR2 = haloR1 * 0.68F;
                  this.tmpC.set(this.tmpA.x, this.tmpA.y + pierceH, this.tmpA.z);

                  geo.begin(FxGeometry.Style.RING, 4.4F * sA, 0.8F, 0.91F, 0.030F, 0.0F, 0.0F);
                  geo.quad(this.tmpC, this.tmpE.set(haloR1, 0.0F, 0.0F), this.tmpF.set(0.0F, 0.0F, haloR1), 0.24F, 0.92F, 1.00F, sA * 0.92F);
                  geo.end();

                  geo.begin(FxGeometry.Style.RING, 3.8F * sA, 0.8F, 0.86F, 0.042F, 48.0F, 0.45F);
                  geo.quad(this.tmpC, this.tmpE.set(haloR2, 0.0F, 0.0F), this.tmpF.set(0.0F, 0.0F, haloR2), 0.88F, 0.98F, 1.00F, sA * 0.86F);
                  geo.end();

                  if (!this.enclosedSpace) {
                     this.tmpD.set(this.tmpC.x, this.tmpC.y - 14.0F, this.tmpC.z);
                     geo.begin(FxGeometry.Style.SHOCK_CONE, 2.8F * sA, 1.4F, sp, 3.2F, 0.65F, 0.80F);
                     geo.cylinder(this.tmpC, this.tmpD, haloR1 * 0.86F, outerJetR * 1.55F, 32, -frame.time * 0.7F, 0.16F, 0.86F, 1.00F, sA * 0.76F);
                     geo.end();
                  }
               }
            }
         }

         // 奇观 (4)：80~90m 三轴正交超细浑天星环（Style.RIBBON torus，0.22m 纤细钢丝光环，恢弘却零遮挡）
         float armEnv = smoothstep(0.0F, 2.4F, cAge) * (1.0F - smoothstep(18.0F, 34.0F, cAge)) * gAlpha;
         if (armEnv > 0.01F && (!this.enclosedSpace || this.ceilingClearance >= 18.0F)) {
            float armExpand = 1.0F - (float)Math.pow(1.0F - smoothstep(0.0F, 12.0F, cAge), 2.5);
            float maxArmR = this.enclosedSpace
               ? Math.min(28.0F, this.ceilingClearance * 0.48F)
               : Mth.clamp(this.zoneRadius * 0.68F, 34.0F, 45.0F);
            float r1 = maxArmR * (0.20F + 0.80F * armExpand);
            float r2 = r1 * 0.86F;
            float r3 = r1 * 0.72F;
            float tubeR = Math.max(0.14F, r1 * 0.0062F);
            Vector3f armCenter = frame.rel(this.groundCenter.add(0.0, this.enclosedSpace ? (this.ceilingClearance * 0.45) : Math.min(26.0, maxArmR * 0.56), 0.0));
            float spin = frame.time * 0.52F;

            // 环 1：切伦科夫冰青主经圈
            geo.begin(FxGeometry.Style.RIBBON, 2.35F * armEnv, 0.5F, 5.2F, 72.0F, 0.14F, 0.45F);
            geo.torus(armCenter, this.tmpA.set(0.32F, 0.91F, 0.25F).normalize(), r1, tubeR, 72, 5, spin, 0.14F, 0.92F, 1.00F, armEnv * 0.92F);
            geo.end();
            // 环 2：正交皇家深蓝副经圈
            geo.begin(FxGeometry.Style.RIBBON, 2.15F * armEnv, 0.5F, 5.6F, 48.0F, -0.18F, 0.38F);
            geo.torus(armCenter, this.tmpA.set(-0.88F, 0.34F, 0.33F).normalize(), r2, tubeR * 0.88F, 72, 5, -spin * 1.25F, 0.18F, 0.52F, 1.00F, armEnv * 0.86F);
            geo.end();
            // 环 3：克制天文星金细游标环
            geo.begin(FxGeometry.Style.RIBBON, 1.85F * armEnv, 0.5F, 6.4F, 36.0F, 0.22F, 0.30F);
            geo.torus(armCenter, this.tmpA.set(0.24F, -0.28F, 0.93F).normalize(), r3, tubeR * 0.72F, 64, 5, spin * 1.55F, 0.96F, 0.80F, 0.44F, armEnv * 0.62F);
            geo.end();
         }

         // 奇观 (5)：54 枚弹射烧蚀 3D 黑曜冰晶碎刃（发光青白晶脉与尾烧蚀）
         float shardProg = Mth.clamp(cAge / 30.0F, 0.0F, 1.0F);
         float shardAlpha = smoothstep(0.0F, 0.06F, shardProg) * (1.0F - smoothstep(0.75F, 1.0F, shardProg)) * gAlpha;
         if (shardAlpha > 0.01F) {
            this.drawEjectedCrystalShards(geo, frame, shardProg, shardAlpha, false);
         }

         // 奇观 (6)：双波次高速贴地高压冲击锋环（配合 DE 多层 3D 扁球波穹横扫整片 1.48× 战场！）
         if (cAge <= 26.0F) {
            for (int waveIdx = 0; waveIdx < 2; waveIdx++) {
               float wStart = waveIdx * 3.2F;
               float wAge = cAge - wStart;
               if (wAge < 0.0F || wAge > 22.0F) {
                  continue;
               }
               float wP = Mth.clamp(wAge / 22.0F, 0.0F, 1.0F);
               float wEase = 1.0F - (float)Math.pow(1.0F - wP, 2.5);
               float wAlpha = smoothstep(0.0F, 0.06F, wP) * (1.0F - smoothstep(0.52F, 1.0F, wP)) * gAlpha;
               if (wAlpha <= 0.01F) {
                  continue;
               }
               float wR = Mth.lerp(wEase, 5.0F, this.zoneRadius * (waveIdx == 0 ? 1.46F : 1.18F));
               float wallH = this.enclosedSpace
                  ? Math.min(8.5F, Math.max(2.8F, this.ceilingClearance * 0.45F))
                  : (4.8F + 7.2F * wEase);
               Vector3f gBot = frame.rel(this.groundCenter.add(0.0, 0.22, 0.0));
               Vector3f gTop = frame.rel(this.groundCenter.add(0.0, wallH, 0.0));
               geo.begin(FxGeometry.Style.SHOCK_CONE, (waveIdx == 0 ? 3.2F : 2.5F) * wAlpha, 1.1F, wP, 3.6F, 0.65F, 0.82F);
               geo.cylinder(gBot, gTop, wR, Math.max(2.5F, wR * 0.80F), 44, frame.time * (waveIdx == 0 ? 0.55F : -0.45F),
                  (waveIdx == 0) ? 0.30F : 0.14F, 0.92F, 1.00F, wAlpha * 0.82F);
               geo.end();

               geo.begin(FxGeometry.Style.RING, (waveIdx == 0 ? 4.2F : 3.4F) * wAlpha, 0.35F, 0.94F, 0.020F, 0.0F, 0.0F);
               geo.quad(gBot, this.tmpA.set(wR, 0.0F, 0.0F), this.tmpB.set(0.0F, 0.0F, wR), 0.86F, 0.98F, 1.00F, wAlpha * 0.96F);
               geo.end();
            }
         }
      }
   }

   /** A5b 42 枚 3D 黑曜冰晶碎刃螺旋向心倒灌。 */
   private void drawInwardCrystalShards(FxGeometry geo, FxFrame frame, float st, float prog, float alpha, boolean bodyPass) {
      Vec3 bhC = this.currentBlackHoleCenter(st);
      float overload = smoothstep(0.45F, 1.0F, prog);
      geo.begin(FxGeometry.Style.CRYSTAL_SHARD, bodyPass ? 0.95F : 2.65F, 0.4F, 2.2F, 2.6F, overload, 0.0F);
      for (int i = 0; i < INWARD_SHARD_COUNT; i++) {
         float s0 = hash01(this.seed + 8100L, i * 11);
         float s1 = hash01(this.seed + 8300L, i * 17);
         float s2 = hash01(this.seed + 8500L, i * 23);
         float localP = Mth.clamp((prog * 1.28F) - s0 * 0.28F, 0.0F, 1.0F);
         if (localP <= 0.01F || localP >= 0.99F) {
            continue;
         }
         float ease = localP * localP;
         double startR = Math.min(this.zoneRadius * 0.78, 18.0 + s1 * 34.0);
         double r = Mth.lerp(ease, startR, 1.2);
         double ang = s0 * Math.PI * 2.0 + localP * (4.2 + s2 * 2.6);
         double hOff = Mth.lerp(ease, (s2 - 0.15) * (this.enclosedSpace ? Math.min(12.0, this.ceilingClearance * 0.45) : 24.0), 0.0);

         double wx = bhC.x + Math.cos(ang) * r;
         double wy = Math.max(this.groundCenter.y + 0.8, bhC.y + hOff);
         double wz = bhC.z + Math.sin(ang) * r;
         this.tmpA.set((float)(wx - frame.camera.x), (float)(wy - frame.camera.y), (float)(wz - frame.camera.z));
         // 刃尖沿螺旋切线+向心方向直指奇点
         this.tmpB.set((float)(bhC.x - wx - Math.sin(ang) * r * 0.45), (float)(bhC.y - wy), (float)(bhC.z - wz + Math.cos(ang) * r * 0.45)).normalize();
         buildOrthoBasis(this.tmpB, this.tmpC, this.tmpD);
         float scale = (0.75F + 0.95F * s1) * (1.0F - ease * 0.65F);
         float cr = bodyPass ? 0.05F : ((i % 4 == 0) ? 0.88F : 0.14F);
         float cg = bodyPass ? 0.16F : ((i % 4 == 0) ? 0.96F : 0.86F);
         float cb = bodyPass ? 0.42F : 1.00F;
         geo.bladeShard(this.tmpA, this.tmpB, this.tmpC, this.tmpD, 2.2F * scale, 1.1F * scale, 0.34F * scale, 0.18F * scale, cr, cg, cb, alpha);
      }
      geo.end();
   }

   /** A6 54 枚 3D 黑曜冰晶碎刃高速弹射并在飞行中烧蚀瓦解。 */
   private void drawEjectedCrystalShards(FxGeometry geo, FxFrame frame, float prog, float alpha, boolean bodyPass) {
      Vec3 core = this.groundCenter.add(0.0, 3.0, 0.0);
      float dissolve = smoothstep(0.45F, 1.0F, prog);
      geo.begin(FxGeometry.Style.CRYSTAL_SHARD, bodyPass ? 0.95F : 2.95F, 0.4F, 2.0F, 3.4F, 1.0F - prog * 0.65F, dissolve);
      for (int i = 0; i < EJECT_SHARD_COUNT; i++) {
         float s0 = hash01(this.seed + 9100L, i * 13);
         float s1 = hash01(this.seed + 9300L, i * 19);
         float s2 = hash01(this.seed + 9500L, i * 29);
         double az = s0 * Math.PI * 2.0;
         double el = 0.12 + s1 * 0.92;
         double dirX = Math.cos(el) * Math.cos(az);
         double dirY = Math.sin(el);
         double dirZ = Math.cos(el) * Math.sin(az);
         double speed = (22.0 + s2 * 44.0) * Math.min(1.35, this.zoneRadius / 48.0);
         double t = prog * 1.45;
         double dragDist = speed * (1.0 - Math.exp(-t * 1.65)) / 1.65;
         double wx = core.x + dirX * dragDist;
         double wy = Math.max(this.groundCenter.y + 0.5, core.y + dirY * dragDist - 5.2 * t * t);
         double wz = core.z + dirZ * dragDist;
         if (this.enclosedSpace) {
            wy = Math.min(wy, this.groundCenter.y + this.ceilingClearance - 0.8);
         }
         this.tmpA.set((float)(wx - frame.camera.x), (float)(wy - frame.camera.y), (float)(wz - frame.camera.z));
         this.tmpB.set((float)dirX, (float)(dirY - 0.35 * t), (float)dirZ).normalize();
         buildOrthoBasis(this.tmpB, this.tmpC, this.tmpD);
         // 弹射自旋滚转
         float roll = prog * (6.0F + s0 * 8.0F) + i;
         float crRoll = Mth.cos(roll);
         float srRoll = Mth.sin(roll);
         this.tmpE.set(this.tmpC).mul(crRoll).fma(srRoll, this.tmpD);
         this.tmpF.set(this.tmpD).mul(crRoll).fma(-srRoll, this.tmpC);
         float scale = (0.85F + 1.15F * s2) * (1.0F - dissolve * 0.45F);
         float cr = bodyPass ? 0.05F : ((i % 5 == 0) ? 0.94F : ((i % 14 == 0) ? 0.96F : 0.14F));
         float cg = bodyPass ? 0.15F : ((i % 5 == 0) ? 0.98F : ((i % 14 == 0) ? 0.82F : 0.88F));
         float cb = bodyPass ? 0.42F : ((i % 14 == 0) ? 0.46F : 1.00F);
         geo.bladeShard(this.tmpA, this.tmpB, this.tmpE, this.tmpF, 2.5F * scale, 1.2F * scale, 0.38F * scale, 0.20F * scale, cr, cg, cb, alpha);
      }
      geo.end();
   }

   @Override
   public boolean hasWarpGeometry() {
      if (this.showcaseMode == ShowcaseMode.FAST_A1A2) {
         return false;
      }
      return StellarisShaders.starSpearWarpReady() || StellarisShaders.gammaBeamWarpReady();
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (this.isCinematicFullySuppressed() || this.showcaseMode == ShowcaseMode.FAST_A1A2) {
         return false;
      }
      boolean drew = false;
      if (this.showcaseMode != ShowcaseMode.FAST_A5A7
         && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH
         && StellarisShaders.starSpearWarpReady()) {
         this.syncSpearsAndBuild(frame);
         if (this.spearBuilder.renderWarp(frame, ctx, 0.92F)) {
            drew = true;
         }
      }
      // Step 7.6：A6 134~167.8t 毁灭级冲天巨柱切向热浪空气畸变与棱镜色散鞘
      if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && StellarisShaders.gammaBeamWarpReady()) {
         if (this.renderClimaxBeamWarp(frame, ctx)) {
            drew = true;
         }
      }
      return drew;
   }

   /** 构建并绘制 A6 毁灭冲天巨柱外围热浪空气扭曲鞘（零新着色器，直接复用 st_gamma_beam_warp）。 */
   private boolean renderClimaxBeamWarp(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (st < SevenStarPattern.TICK_FINAL_RECKONING || st > 168.0F || gAlpha <= 0.01F) {
         return false;
      }
      float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
      float jetEnv = this.climaxJetEnvelope(cAge, gAlpha);
      if (jetEnv <= 0.01F) {
         return false;
      }
      ShaderInstance shader = StellarisShaders.gammaBeamWarp;
      if (shader == null) {
         return false;
      }

      int seq = StellarisManager.renderFrameSeq();
      if (this.climaxWarpBuiltSeq != seq) {
         this.climaxWarpBuiltSeq = seq;
         this.climaxWarpVertexCount = 0;
         float curH = this.climaxJetCurrentHeight(cAge);
         float outerR = this.climaxJetOuterRadius(cAge);
         float warpR = outerR * 1.85F;
         this.climaxWarpOuterRadius = warpR;
         if (curH > 1.0F && warpR > 0.25F) {
            int segs = 20;
            float baseX = (float)(this.groundCenter.x - frame.camera.x);
            float baseY = (float)(this.groundCenter.y - 0.5 - frame.camera.y);
            float baseZ = (float)(this.groundCenter.z - frame.camera.z);
            float topY = baseY + curH + 0.5F;
            float topR = warpR * 1.32F;
            float pinch = this.climaxJetCollapseProgress(cAge);

            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
            for (int i = 0; i < segs; i++) {
               float u0 = i / (float)segs;
               float u1 = (i + 1) / (float)segs;
               float a0 = u0 * Mth.TWO_PI;
               float a1 = u1 * Mth.TWO_PI;
               float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
               float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

               // 严格外法线逆时针 CCW 绕序（(top0-base0) × (base1-base0) 指向柱外），确保外部 GL_BACK 剔除正常显示
               putWarpVert(b, baseX + c0 * warpR, baseY, baseZ + s0 * warpR, c0, 0.0F, s0, u0, 0.0F, jetEnv, pinch, this.seed01, 1.0F);
               putWarpVert(b, baseX + c0 * topR, topY, baseZ + s0 * topR, c0, 0.0F, s0, u0, 1.0F, jetEnv, pinch, this.seed01, 0.85F);
               putWarpVert(b, baseX + c1 * topR, topY, baseZ + s1 * topR, c1, 0.0F, s1, u1, 1.0F, jetEnv, pinch, this.seed01, 0.85F);

               putWarpVert(b, baseX + c0 * warpR, baseY, baseZ + s0 * warpR, c0, 0.0F, s0, u0, 0.0F, jetEnv, pinch, this.seed01, 1.0F);
               putWarpVert(b, baseX + c1 * topR, topY, baseZ + s1 * topR, c1, 0.0F, s1, u1, 1.0F, jetEnv, pinch, this.seed01, 0.85F);
               putWarpVert(b, baseX + c1 * warpR, baseY, baseZ + s1 * warpR, c1, 0.0F, s1, u1, 0.0F, jetEnv, pinch, this.seed01, 1.0F);
            }
            BufferBuilder.RenderedBuffer rendered = b.endOrDiscardIfEmpty();
            if (rendered != null) {
               if (this.climaxWarpVbo == null) {
                  this.climaxWarpVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
               }
               this.climaxWarpVbo.bind();
               this.climaxWarpVbo.upload(rendered);
               VertexBuffer.unbind();
               this.climaxWarpVertexCount = segs * 6;
            }
         }
      }

      if (this.climaxWarpVbo == null || this.climaxWarpVertexCount <= 0) {
         return false;
      }
      double horizDist = Math.hypot(frame.camera.x - this.groundCenter.x, frame.camera.z - this.groundCenter.z);
      boolean insideWarp = horizDist <= this.climaxWarpOuterRadius + 0.5;

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableCull();
      GL11.glCullFace(insideWarp ? GL11.GL_FRONT : GL11.GL_BACK);
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
      FxPipeline.syncBlendCache();

      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, ctx.reliefMetaTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("CameraFrac").set(
         positiveMod64(frame.camera.x), positiveMod64(frame.camera.y), positiveMod64(frame.camera.z), (float)(ctx.frameCounter() & 4095)
      );
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      float burstHeat = 1.25F + 0.55F * (1.0F - smoothstep(0.0F, 10.0F, cAge));
      shader.safeGetUniform("WarpParams").set(1.0F, burstHeat, 0.0F, 0.0F);

      this.climaxWarpVbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         this.climaxWarpVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
      }
      return true;
   }

   private static void putWarpVert(
      BufferBuilder b, float x, float y, float z, float nx, float ny, float nz,
      float u, float along, float env, float pinch, float seed, float edgeFade
   ) {
      int packedFade = Mth.clamp(Math.round(edgeFade * 30000.0F), 0, 30000);
      b.vertex(x, y, z)
         .color(env, pinch, seed, 1.0F)
         .uv(u, along)
         .overlayCoords(0, 10)
         .uv2(packedFade, 240)
         .normal(nx, ny, nz)
         .endVertex();
   }

   @Override
   public boolean hasCustomGeometry() {
      return StellarisShaders.vacuumBubbleReady()
         || StellarisShaders.starSpearReady()
         || StellarisShaders.lightningReady()
         || StellarisShaders.curvatureShockwaveReady()
         || StellarisShaders.craterAbyssReady()
         || StellarisShaders.shatterReady();
   }

   private float craterMouthRadius() {
      return Mth.clamp(this.zoneRadius * 0.20F, 6.5F, 13.0F);
   }

   private float craterOpenScale(float st) {
      if (st < SevenStarPattern.TICK_PLUNGE_IMPACT || st > SevenStarPattern.DEFAULT_DURATION - 0.5F) {
         return 0.0F;
      }
      // 116t 黑洞坠地瞬间即刻撕开无尽贪婪星空破口 → 124~129t 随内爆收束 → 134t 终幕全开至 1.0
      float plungeOpen = smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_PLUNGE_IMPACT + 5.5F, st) * 0.76F;
      float implodePinch = smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st);
      float preClimaxScale = Mth.lerp(implodePinch, plungeOpen, 0.48F);
      float climaxExpand = smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, SevenStarPattern.TICK_FINAL_RECKONING + 3.2F, st);
      float openIn = Mth.lerp(climaxExpand, preClimaxScale, 1.0F);
      // 若配置开启独立余韵，保持满口 openScale = 1.0 直至 168t 零跳变交接；若用户关闭余韵，则 160~182t 自行优雅闭合
      float closeOut = this.usesFallbackRedraw()
         ? (1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.DEFAULT_DURATION - 2.0F, st))
         : 1.0F;
      return openIn * closeOut;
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
      float prog = Mth.clamp((st - 14.0F) / 22.0F, 0.0F, 1.0F);
      float nuc = nucleationPulse(st);
      return Collections.singletonList(new StellarisVacuumBubbleRenderer.BubbleDesc(
         this.groundCenter.add(0.0, 2.2, 0.0), rad, bAlpha, prog, this.seed01, nuc
      ));
   }

   @Nullable
   private StellarisCraterAbyssRenderer.CraterDesc buildActiveCrater(float partialTick) {
      if (this.aftermathHandedOff || this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A1A2 || !StellarisShaders.craterAbyssReady()) {
         return null;
      }
      float st = this.storyTick(partialTick);
      float gAlpha = this.globalAlpha(partialTick);
      if (gAlpha <= 0.005F || st < SevenStarPattern.TICK_PLUNGE_IMPACT || st > SevenStarPattern.DEFAULT_DURATION - 0.5F) {
         return null;
      }
      float openScale = this.craterOpenScale(st);
      if (openScale <= 0.005F) {
         return null;
      }
      float cooling = (st >= SevenStarPattern.TICK_FINAL_RECKONING)
         ? Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 112.0F, 0.0F, 0.30F)
         : 0.08F;
      float suture = this.usesFallbackRedraw()
         ? smoothstep(SevenStarPattern.TICK_REDRAW_START - 1.0F, SevenStarPattern.TICK_REDRAW_START + 8.0F, st)
            * (1.0F - smoothstep(SevenStarPattern.DEFAULT_DURATION - 6.0F, SevenStarPattern.DEFAULT_DURATION, st))
         : 0.0F;
      float solidCoreR = 0.0F;
      double coreTopY = this.groundCenter.y - 1.0;
      if (st >= SevenStarPattern.TICK_FINAL_RECKONING) {
         float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
         float jetEnv = this.climaxJetEnvelope(cAge, gAlpha);
         if (jetEnv > 0.05F) {
            solidCoreR = this.climaxJetOuterRadius(cAge) * 0.88F;
            coreTopY = this.groundCenter.y + this.climaxJetCurrentHeight(cAge);
         }
      }
      float mouthR = this.craterMouthRadius();
      lastCraterActive = true;
      return new StellarisCraterAbyssRenderer.CraterDesc(
         this.groundCenter,
         mouthR * 1.75F,
         mouthR,
         28.0F,
         4.8F,
         10.0F,
         openScale,
         cooling,
         gAlpha,
         this.seed01,
         suture * 1.25F,
         solidCoreR,
         this.groundCenter.y - 2.0,
         coreTopY,
         true,
         true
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

      // ─── 1. A5a 116t 黑洞轰然坠地重击：压爆沸腾扁球 + 先导贴地切割刃 + 经典时空压波壳 ───
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st <= 126.5F) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / 10.5F, 0.0F, 1.0F);
         float ease = 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
         float alpha = smoothstep(0.0F, 0.08F, p) * (1.0F - smoothstep(0.45F, 1.0F, p)) * gAlpha * 0.85F;
         if (alpha > 0.01F) {
            this.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(core, Mth.lerp(ease, 2.4F, this.zoneRadius * 0.68F), alpha, p, this.seed01));
         }
         // 坠地沸腾核心扁球（116~123.5t）
         if (st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 7.5F) {
            float cp = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / 7.5F, 0.0F, 1.0F);
            float cEase = 1.0F - (float)Math.pow(1.0F - cp, 2.3);
            float cA = smoothstep(0.0F, 0.08F, cp) * (1.0F - smoothstep(0.55F, 1.0F, cp)) * gAlpha;
            if (cA > 0.01F) {
               float rCore = Mth.lerp(cEase, 3.2F, this.zoneRadius * 0.42F);
               float vScale = this.clampedDomeVScale(rCore, 0.46F);
               this.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                  core, rCore, cA * 0.92F, cp, fract(this.seed01 + 0.13F), vScale,
                  StellarisCurvatureShockwaveRenderer.MODE_ANNIHILATION_CORE, 1.15F
               ));
            }
         }
         // 坠地超高速先导水平切割刃（116~124t）
         if (st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 8.0F) {
            float lp = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / 8.0F, 0.0F, 1.0F);
            float lEase = 1.0F - (float)Math.pow(1.0F - lp, 2.6);
            float lA = smoothstep(0.0F, 0.06F, lp) * (1.0F - smoothstep(0.45F, 1.0F, lp)) * gAlpha;
            if (lA > 0.01F) {
               float rLead = Mth.lerp(lEase, 3.6F, this.zoneRadius * 0.86F);
               this.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                  this.groundCenter.add(0.0, 1.1, 0.0), rLead, lA * 0.90F, lp, fract(this.seed01 + 0.27F), 0.08F,
                  StellarisCurvatureShockwaveRenderer.MODE_LEADING_BLADE, 1.25F
               ));
            }
         }
      }

      // ─── 2. A6 134t 抹除式宇宙大爆炸（DE CoreEffect + 3×LeadingWave + 5×BlastWave + 3×WhiteoutVeil） ───
      if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= 167.5F) {
         float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
         boolean highDetail = SkyRenderBudget.current().concurrentLoad() <= 1.65F
            && StellarisPipeline.INSTANCE.quality().effectiveSpec().preset() != ModConfig.StellarisQualityPreset.BALANCED;

         // 2a. 苍白抹除压迫光雾穹壳（0~11t · 3 层同心瞬间淹没天际，4t 起丝滑退潮显露冲天巨柱）
         if (cAge <= 11.0F) {
            int veilLayers = highDetail ? 3 : 2;
            for (int v = 0; v < veilLayers; v++) {
               float vp = Mth.clamp(cAge / (8.2F + v * 1.4F), 0.0F, 1.0F);
               if (vp >= 1.0F) {
                  continue;
               }
               float vEase = 1.0F - (float)Math.pow(1.0F - vp, 2.8);
               float vA = smoothstep(0.0F, 0.12F, vp) * (1.0F - smoothstep(0.32F, 1.0F, vp)) * gAlpha * (0.48F - v * 0.08F);
               if (vA > 0.008F) {
                  float rVeil = Mth.lerp(vEase, 6.0F + v * 3.0F, this.zoneRadius * (0.92F + v * 0.42F));
                  float vScale = this.clampedDomeVScale(rVeil, 0.72F - v * 0.12F);
                  this.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                     core, rVeil, vA, vp, fract(this.seed01 + 0.07F * v), vScale,
                     StellarisCurvatureShockwaveRenderer.MODE_WHITEOUT_VEIL, 1.25F
                  ));
               }
            }
         }

         // 2b. 抹除式沸腾核心巨球（0~21t · 扁球吞噬核心，初期高遮挡黑曜/炽白吞天，后期按噪声撕裂瓦解露出巨柱）
         if (cAge <= 21.0F) {
            float cp = Mth.clamp(cAge / 21.0F, 0.0F, 1.0F);
            float cEase = 1.0F - (float)Math.pow(1.0F - cp, 2.4);
            float cA = smoothstep(0.0F, 0.05F, cp) * (1.0F - smoothstep(0.68F, 1.0F, cp)) * gAlpha;
            if (cA > 0.01F) {
               float rCore = Mth.lerp(cEase, 4.2F, this.zoneRadius * 0.58F);
               float vScale = this.clampedDomeVScale(rCore, 0.64F);
               this.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                  core, rCore, cA, cp, fract(this.seed01 + 0.37F), vScale,
                  StellarisCurvatureShockwaveRenderer.MODE_ANNIHILATION_CORE, 1.45F
               ));
            }
         }

         // 2c. 3 波超高速先导水平切割刃波（0.0t / 2.2t / 4.8t 错峰横扫 1.48× 战场，如空间刀片抹平地平线！）
         int leadCount = highDetail ? 3 : 2;
         for (int l = 0; l < leadCount; l++) {
            float startT = (l == 0) ? 0.0F : ((l == 1) ? 2.2F : 4.8F);
            float dur = 13.0F + l * 1.4F;
            float lAge = cAge - startT;
            if (lAge < 0.0F || lAge > dur) {
               continue;
            }
            float lp = Mth.clamp(lAge / dur, 0.0F, 1.0F);
            float lEase = 1.0F - (float)Math.pow(1.0F - lp, 2.7);
            float lA = smoothstep(0.0F, 0.06F, lp) * (1.0F - smoothstep(0.45F, 1.0F, lp)) * gAlpha * (1.0F - l * 0.10F);
            if (lA > 0.01F) {
               float rLead = Mth.lerp(lEase, 4.5F, this.zoneRadius * (1.50F - l * 0.12F));
               float vScale = 0.055F + l * 0.022F;
               this.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                  this.groundCenter.add(0.0, 1.3 + l * 0.45, 0.0), rLead, lA, lp, fract(this.seed01 + 0.49F + l * 0.17F), vScale,
                  StellarisCurvatureShockwaveRenderer.MODE_LEADING_BLADE, 1.45F - l * 0.12F
               ));
            }
         }

         // 2d. 5 层错峰拉伸立体毁灭沸腾波穹（1.4t 起每 1.5t 炸开一层，递进垂直纵横比 0.16..0.76 层层推涌！）
         int domeCount = highDetail ? 5 : 3;
         for (int d = 0; d < domeCount; d++) {
            float startT = 1.4F + d * 1.55F;
            float dur = 20.5F + d * 0.9F;
            float dAge = cAge - startT;
            if (dAge < 0.0F || dAge > dur) {
               continue;
            }
            float dp = Mth.clamp(dAge / dur, 0.0F, 1.0F);
            float dEase = 1.0F - (float)Math.pow(1.0F - dp, 2.25);
            float dA = smoothstep(0.0F, 0.10F, dp) * (1.0F - smoothstep(0.54F, 1.0F, dp)) * gAlpha * (0.94F - d * 0.07F);
            if (dA > 0.01F) {
               float rDome = Mth.lerp(dEase, 5.5F + d * 1.2F, this.zoneRadius * (1.36F - d * 0.07F));
               float desiredV = 0.16F + d * (highDetail ? 0.15F : 0.24F);
               float vScale = this.clampedDomeVScale(rDome, desiredV);
               this.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                  core, rDome, dA, dp, fract(this.seed01 + 0.61F + d * 0.19F), vScale,
                  StellarisCurvatureShockwaveRenderer.MODE_BLAST_DOME, 1.25F
               ));
            }
         }

         // 2e. 经典 6 谱薄膜曲率冲击薄壳压阵（外圈度规虹彩余韵，与波穹形成精致层次反差）
         if (cAge <= 22.0F) {
            float p = Mth.clamp(cAge / 22.0F, 0.0F, 1.0F);
            float ease = 1.0F - (float)Math.pow(1.0F - p, 2.5);
            float alpha = smoothstep(0.0F, 0.06F, p) * (1.0F - smoothstep(0.50F, 1.0F, p)) * gAlpha * 0.88F;
            if (alpha > 0.01F) {
               this.shockwaveScratch.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
                  core, Mth.lerp(ease, 4.0F, this.zoneRadius * 1.26F), alpha, p, fract(this.seed01 + 0.31F)
               ));
            }
         }
      }
      return this.shockwaveScratch;
   }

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
      if (gAlpha <= 0.005F || st < SevenStarPattern.TICK_FINAL_RECKONING - 0.5F || st > 165.0F) {
         return;
      }
      float prog = Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 28.0F, 0.0F, 1.0F);
      this.shatterRenderer.beginFrame();
      for (int i = 0; i < this.capturedVictims.size(); i++) {
         CapturedVictim cv = this.capturedVictims.get(i);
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
      // 1. 3D 视差星渊陨坑暗底（交接后由 VacuumAftermathFx 接管）
      StellarisCraterAbyssRenderer.CraterDesc crater = this.buildActiveCrater(frame.partialTick);
      if (crater != null && StellarisCraterAbyssRenderer.renderCrater(frame, ctx, crater, true)) {
         drew = true;
      }
      // 2. A2 清透冰白薄膜真空泡 (12~36t)
      List<StellarisVacuumBubbleRenderer.BubbleDesc> list = this.buildActiveBubble(frame.partialTick);
      if (list != null && StellarisVacuumBubbleRenderer.renderBubbles(frame, ctx, list, true) > 0) {
         drew = true;
      }
      // 3. A4 14 波巨型 3D 星矢暗核（写 D24）
      if (this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_A1A2 && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH) {
         this.syncSpearsAndBuild(frame);
         if (this.spearBuilder.renderBody(frame, ctx)) {
            drew = true;
         }
      }
      // 4. A5/A6 3D 球形切地冲击压波壳
      List<StellarisCurvatureShockwaveRenderer.ShockwaveDesc> waves = this.buildActiveShockwaves(frame.partialTick);
      if (!waves.isEmpty() && StellarisCurvatureShockwaveRenderer.renderShockwaves(frame, ctx, waves, true) > 0) {
         drew = true;
      }
      // 5. A6 最多 24 目标统一 3D Voronoi 活体晶化暗壳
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
      StellarisCraterAbyssRenderer.CraterDesc crater = this.buildActiveCrater(frame.partialTick);
      if (crater != null && StellarisCraterAbyssRenderer.renderCrater(frame, ctx, crater, false)) {
         drew = true;
      }
      List<StellarisVacuumBubbleRenderer.BubbleDesc> list = this.buildActiveBubble(frame.partialTick);
      if (list != null && StellarisVacuumBubbleRenderer.renderBubbles(frame, ctx, list, false) > 0) {
         drew = true;
      }
      this.boltScratch.clear();
      if (this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_A1A2 && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH) {
         this.syncSpearsAndBuild(frame);
         if (this.spearBuilder.renderHdr(frame, ctx)) {
            drew = true;
         }

         if (StellarisShaders.lightningReady() && ctx.quality().lightningSteps() > 0) {
            float st = this.storyTick(frame.partialTick);
            float gAlpha = this.globalAlpha(frame.partialTick);
            int maxBolts = Math.max(2, Math.round((SkyRenderBudget.current().concurrentLoad() > 1.8F ? 3 : MAX_ACTIVE_LIGHTNING) * SkyRenderBudget.current().particleRateScale()));

            // 优先伴随活跃巨型星矢发射纯正冰青/星白 3D 体积天雷
            for (int w = VOLLEY_WAVES - 1; w >= 0 && this.boltScratch.size() < maxBolts; w--) {
               StarSpearMeshBuilder.SpearSnapshot snap = this.spearSnapshots.get(w);
               if (!snap.active || snap.relTick < -1.8F || snap.relTick > 5.8F) {
                  continue;
               }
               float bAlpha = smoothstep(-1.8F, -0.3F, snap.relTick) * (1.0F - smoothstep(2.0F, 5.8F, snap.relTick)) * gAlpha;
               if (bAlpha <= 0.03F) {
                  continue;
               }
               float leader = Mth.clamp((snap.relTick + 1.8F) / 1.8F, 0.15F, 1.0F);
               float reStrikeSeed = fract(this.waveSeeds[w] + (int)(Math.max(0.0F, st) * 0.5F) * 0.271F);
               // 伴随星矢的闪电起点略做侧向偏移并适当收细，避免与星矢主干叠成一团过曝白柱
               double sideAng = this.waveSeeds[w] * Math.PI * 2.0;
               Vec3 boltStart = this.waveLaunchSky[w].add(Math.cos(sideAng) * 1.15, 0.0, Math.sin(sideAng) * 1.15);
               this.boltScratch.add(new StellarisLightningRenderer.BoltDesc(
                  boltStart, this.waveImpactGround[w],
                  0.11F * this.visualScale, 1.75F, 3.2F, 3, reStrikeSeed, leader,
                  (w % 2 == 0) ? COL_CYAN : COL_WHITE, 2.25F, bAlpha * 0.80F,
                  null, 0.0F, 0.0F, 0.0F
               ));
            }
            // 补充满域斐波那契天雷覆盖 64m 战场每个角落
            int ambBudget = this.effectiveAmbientStrikeBudget(ctx.quality());
            for (int i = 0; i < ambBudget && this.boltScratch.size() < maxBolts; i++) {
               AmbientStrike s = this.ambientStrikes[i];
               float dt = st - s.fireStoryTick;
               if (dt < -1.0F || dt > 3.6F) {
                  continue;
               }
               float bAlpha = smoothstep(-1.0F, 0.0F, dt) * (1.0F - smoothstep(1.2F, 3.6F, dt)) * gAlpha;
               if (bAlpha <= 0.04F) {
                  continue;
               }
               this.boltScratch.add(new StellarisLightningRenderer.BoltDesc(
                  s.skyPos, s.groundPos,
                  0.12F * this.visualScale, 2.2F, 4.0F, 2, s.seed01, Mth.clamp((dt + 1.0F) / 1.0F, 0.2F, 1.0F),
                  (i % 3 == 0) ? COL_WHITE : COL_SAPPHIRE, 2.65F, bAlpha * 0.85F,
                  null, 0.0F, 0.0F, 0.0F
               ));
            }
         }
      }

      // Step 7.6：A5a 临触地地磁击穿高压电弧（110~118t） + A6 毁灭冲天巨柱柱周高压爬升闪电（134~162t）
      if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2
         && StellarisShaders.lightningReady() && ctx.quality().lightningSteps() > 0) {
         float st = this.storyTick(frame.partialTick);
         float gAlpha = this.globalAlpha(frame.partialTick);
         int climaxMaxBolts = Math.max(2, Math.round((SkyRenderBudget.current().concurrentLoad() > 1.8F ? 3 : MAX_ACTIVE_LIGHTNING) * SkyRenderBudget.current().particleRateScale()));

         if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT - 6.0F && st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 3.0F && gAlpha > 0.03F) {
            float arcA = smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT - 6.0F, SevenStarPattern.TICK_PLUNGE_IMPACT - 2.0F, st)
               * (1.0F - smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT + 0.8F, SevenStarPattern.TICK_PLUNGE_IMPACT + 3.0F, st)) * gAlpha;
            Vec3 bhC = this.currentBlackHoleCenter(st);
            int arcCount = Math.min(4, climaxMaxBolts - this.boltScratch.size());
            int stepBucket = (int)Math.floor(st * 1.4F);
            for (int k = 0; k < arcCount; k++) {
               double ang = (Math.PI * 2.0 * k / Math.max(1, arcCount)) + stepBucket * 0.91 + this.seed01 * 6.28;
               double rad = 3.5 + hash01(this.seed + stepBucket * 29L, k * 17) * 9.5;
               Vec3 gPt = this.groundCenter.add(Math.cos(ang) * rad, 0.25, Math.sin(ang) * rad);
               float boltSeed = fract(this.seed01 + k * 0.237F + stepBucket * 0.193F);
               this.boltScratch.add(new StellarisLightningRenderer.BoltDesc(
                  bhC, gPt, 0.19F * this.visualScale, 2.8F, 4.8F, 3, boltSeed, 1.0F,
                  (k % 2 == 0) ? COL_WHITE : COL_CYAN, 3.6F, arcA * 0.95F,
                  null, 0.0F, 0.0F, 0.0F
               ));
            }
         }

         if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= 162.0F && gAlpha > 0.03F) {
            float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
            float jetEnv = this.climaxJetEnvelope(cAge, gAlpha) * (1.0F - smoothstep(20.0F, 28.0F, cAge));
            if (jetEnv > 0.03F) {
               float curH = this.climaxJetCurrentHeight(cAge);
               float outerR = this.climaxJetOuterRadius(cAge);
               int pillarBolts = Math.min(5, climaxMaxBolts - this.boltScratch.size());
               int stepBucket = (int)Math.floor(cAge * 1.65F);
               for (int k = 0; k < pillarBolts; k++) {
                  double a0 = (Math.PI * 2.0 * k / Math.max(1, pillarBolts)) + stepBucket * 0.77 + this.seed01 * 6.28;
                  double a1 = a0 + 0.85 + hash01(this.seed + stepBucket * 37L, k * 13) * 0.85;
                  double rBase = outerR * (1.55 + hash01(this.seed + stepBucket * 19L, k * 23) * 1.45);
                  double rTop = outerR * (1.15 + hash01(this.seed + stepBucket * 43L, k * 29) * 0.85);
                  double y0 = 0.4 + hash01(this.seed + stepBucket * 11L, k * 7) * Math.min(18.0, curH * 0.25);
                  double y1 = Math.min(curH * 0.92, y0 + Math.max(14.0, curH * (0.38 + hash01(this.seed + stepBucket * 53L, k * 31) * 0.42)));
                  Vec3 start = this.groundCenter.add(Math.cos(a0) * rBase, y0, Math.sin(a0) * rBase);
                  Vec3 end = this.groundCenter.add(Math.cos(a1) * rTop, y1, Math.sin(a1) * rTop);
                  float boltSeed = fract(this.seed01 + k * 0.191F + stepBucket * 0.271F);
                  this.boltScratch.add(new StellarisLightningRenderer.BoltDesc(
                     start, end, 0.22F * this.visualScale, 3.2F, 5.4F, 3, boltSeed, 1.0F,
                     (k % 3 == 0) ? COL_WHITE : ((k % 2 == 0) ? COL_CYAN : COL_SAPPHIRE), 4.1F, jetEnv * 0.96F,
                     null, 0.0F, 0.0F, 0.0F
                  ));
               }
            }
         }
      }

      if (!this.boltScratch.isEmpty()) {
         lastActiveLightning += this.boltScratch.size();
         if (StellarisLightningRenderer.renderBolts(frame, ctx, this.boltScratch)) {
            drew = true;
         }
      }
      List<StellarisCurvatureShockwaveRenderer.ShockwaveDesc> waves = this.buildActiveShockwaves(frame.partialTick);
      if (!waves.isEmpty() && StellarisCurvatureShockwaveRenderer.renderShockwaves(frame, ctx, waves, false) > 0) {
         drew = true;
      }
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

      // ─────────── 1. Stage 3 HEAVY_MRT：巨型天穹史瓦西测地线黑洞（10~14m 级，26.2t~129t） ───────────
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
            float birthFlash = (st >= 26.2F && st <= 38.0F) ? (float)Math.exp(-Math.pow((st - 29.8F) / 3.2F, 2.0)) * 0.45F : 0.0F;
            float overloadBoost = (this.showcaseMode == ShowcaseMode.FAST_A3A4) ? 0.0F
               : smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_IMPLOSION_START, st) * 0.72F
                  + smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st) * 0.65F;
            float hawking = (this.showcaseMode == ShowcaseMode.FAST_A3A4)
               ? ((st >= SevenStarPattern.TICK_REDRAW_START) ? (float)Math.exp(-Math.pow((st - (SevenStarPattern.TICK_REDRAW_START + 10.0F)) / 5.5F, 2.0)) * 0.65F : 0.0F)
               : (smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_IMPLOSION_START, st) * 0.55F
                  + smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st) * 0.45F);
            float nominalEnergy = 1.48F + birthFlash + overloadBoost;
            float jetCollapse = (this.showcaseMode == ShowcaseMode.FAST_A3A4) ? 1.0F
               : (1.0F - smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st));
            float jetStr = 1.15F * smoothstep(28.0F, 36.0F, st) * (1.0F + 0.35F * smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_IMPLOSION_START, st)) * jetCollapse;

            final float bx = bhRel.x, by = bhRel.y, bz = bhRel.z, br = bhR;
            final float ax = bhAxis.x, ay = bhAxis.y, az = bhAxis.z;
            final float bobX = this.bobScratch.x, bobY = this.bobScratch.y, bobZ = this.bobScratch.z;

            out.add(StellarisPass.heavyMrt(
               () -> StellarisShaders.blackHole,
               shader -> {
                  shader.safeGetUniform("BhSphere").set(bx, by, bz, br);
                  shader.safeGetUniform("BhAxis").set(ax, ay, az, 1.08F);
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

      // 168t 交接后地表与焦痕全权由 VacuumAftermathFx 接管（避免双重叠加）
      if (this.aftermathHandedOff) {
         return;
      }

      // ─────────── 2. Stage 4 SCENE：清爽深空星图大地 × A2 球面折射 × A5c 针尖奇点 × A6 冷黑曜焦痕 ───────────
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
         float etchRadius = Mth.lerp(1.0F - (float)Math.pow(1.0F - etchProg, 1.85), 2.0F, this.zoneRadius * 1.06F);
         float bRad = (this.showcaseMode == ShowcaseMode.FAST_A3A4 || this.showcaseMode == ShowcaseMode.FAST_A5A7 || this.showcaseMode == ShowcaseMode.FAST_AFTERMATH)
            ? (this.zoneRadius * 1.15F)
            : this.bubbleRadius(st);
         float etchImplode = (this.showcaseMode == ShowcaseMode.FAST_A3A4) ? 1.0F
            : (1.0F - smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START + 1.0F, st));
         float etchAlpha = smoothstep(0.5F, 5.5F, st)
            * (1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START + 6.0F, SevenStarPattern.DEFAULT_DURATION, st))
            * etchImplode;
         // 星图大地在 A2~A6 保持清爽低噪，于 134~168t 缓慢淡降至 0.68，与 VacuumAftermathFx 无缝对齐！
         float bpPostFade = (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_FINAL_RECKONING)
            ? Mth.lerp(smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, 168.0F, st), 0.90F, 0.68F)
            : 0.90F;
         float blueprintStr = smoothstep(13.0F, 32.0F, st) * bpPostFade;
         float refractStr = this.bubbleAlpha(st, 1.0F) * (0.86F + 0.14F * nuc);

         float singStr = this.pinpointSingularityStrength(st);
         Vec3 lightWorld;
         if (st < 16.0F) {
            lightWorld = this.armillaryWorldPos(st);
         } else if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_IMPLOSION_START) {
            lightWorld = this.groundCenter.add(0.0, 3.0, 0.0);
         } else {
            lightWorld = this.currentBlackHoleCenter(st);
         }
         Vector3f centerRel = frame.rel(this.groundCenter);
         Vector3f lightRel = frame.rel(lightWorld);
         float climaxLight = (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_FINAL_RECKONING)
            ? (float)Math.exp(-(st - SevenStarPattern.TICK_FINAL_RECKONING) * 0.14F) * 1.45F : 0.0F;
         float silenceLightCut = (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_SILENCE_START && st < SevenStarPattern.TICK_FINAL_RECKONING) ? 0.22F : 1.0F;
         float lightIntensity = (0.72F + 0.60F * nuc + 0.30F * smoothstep(26.0F, 40.0F, st) + climaxLight) * silenceLightCut * gAlpha;

         float scorchReveal = 0.0F;
         float scorchCool = 0.0F;
         float scorchAlpha = 0.0F;
         float craterMouthR = Math.max(1.5F, this.craterMouthRadius() * this.craterOpenScale(st));
         if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2 && st >= SevenStarPattern.TICK_PLUNGE_IMPACT) {
            float plungeProg = smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_PLUNGE_IMPACT + 7.5F, st);
            float climaxProg = smoothstep(SevenStarPattern.TICK_FINAL_RECKONING, SevenStarPattern.TICK_FINAL_RECKONING + 6.0F, st);
            scorchReveal = Mth.lerp(climaxProg, plungeProg * 0.62F, 1.0F);
            scorchCool = (st >= SevenStarPattern.TICK_FINAL_RECKONING)
               ? Mth.clamp((st - SevenStarPattern.TICK_FINAL_RECKONING) / 112.0F, 0.0F, 0.30F)
               : 0.08F;
            scorchAlpha = smoothstep(SevenStarPattern.TICK_PLUNGE_IMPACT, SevenStarPattern.TICK_PLUNGE_IMPACT + 2.5F, st)
               * Mth.lerp(climaxProg, 0.85F, 1.0F)
               * (this.usesFallbackRedraw() ? (1.0F - smoothstep(SevenStarPattern.DEFAULT_DURATION - 6.0F, SevenStarPattern.DEFAULT_DURATION, st)) : 1.0F);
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
            this.anchorDataScratch[o] = 0.0F;
            this.anchorDataScratch[o + 1] = 2.0F;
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

      // ─────────── 3. Stage 4 SCENE：低密度纯净深空蓝青边界极光 ───────────
      float auroraInfall = this.auroraInfallProgress(st);
      float auroraEndFade = (this.showcaseMode == ShowcaseMode.FAST_A3A4) ? 1.0F
         : (1.0F - smoothstep(SevenStarPattern.TICK_IMPLOSION_START + 1.5F, SevenStarPattern.TICK_SILENCE_START + 0.5F, st));
      float auroraAlpha = (this.showcaseMode == ShowcaseMode.FAST_A1A2) ? 0.0F
         : (smoothstep(24.0F, 37.5F, st) * auroraEndFade * gAlpha);
      if (StellarisShaders.vacuumAuroraReady() && auroraAlpha > 0.004F && quality.auroraLayers() > 0) {
         Vector3f aCenterRel = frame.rel(this.groundCenter);
         float auroraBudget = SkyRenderBudget.current().auroraLayerScale();
         int canopyLayers = (quality.preset() == ModConfig.StellarisQualityPreset.BALANCED || this.enclosedSpace)
            ? 0 : Math.max(12, Math.min(20, Math.round(quality.auroraLayers() * 0.72F * auroraBudget)));
         float bhRelY = (float)(this.currentBlackHoleCenter(st).y - this.groundCenter.y);
         float curtainBaseY = this.enclosedSpace ? 1.8F : 6.0F;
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
      // 129~134t 5t 绝对死寂凝滞期：禁止新粒子生成（已有空中粒子以 0.05× 时间凝滞悬浮！）
      if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && st >= SevenStarPattern.TICK_SILENCE_START && st < SevenStarPattern.TICK_FINAL_RECKONING) {
         return;
      }
      float rateScale = SkyRenderBudget.current().particleRateScale();

      // 1. A1 浑天仪升空螺旋星尘流 (0~22t)
      if (st < 24.0F) {
         Vec3 armPos = this.armillaryWorldPos(st);
         int n = Math.max(2, Math.round(7 * rateScale));
         for (int k = 0; k < n; k++) {
            float ang = (this.age * 0.62F) + k * (Mth.TWO_PI / n) + this.seed01 * 6.28F;
            float r = Mth.lerp(smoothstep(0.0F, 16.5F, st), 1.8F, 9.5F);
            particles.spawn(
               armPos.x + Math.cos(ang) * r, armPos.y + Math.sin(ang * 2.0F) * 0.6, armPos.z + Math.sin(ang) * r,
               (float)(-Math.sin(ang) * 0.14), 0.18F, (float)(Math.cos(ang) * 0.14),
               armPos.x, armPos.y + 4.0, armPos.z,
               0.0F, 1.0F, 0.0F, 1.25F,
               0.078F + 0.042F * (k % 2), 0.45F,
               (k % 5 == 0) ? COL_GOLD : ((k % 2 == 0) ? COL_CYAN : COL_WHITE),
               2.4F * gAlpha, 22,
               StellarisParticles.Operator.KEPLER_VORTEX,
               (k % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE
            );
         }
      }

      // 2. A2 成核奇点向心虹吸流线 (11~17t)
      float nuc = nucleationPulse(st);
      if (nuc > 0.08F && this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH) {
         Vec3 core = this.groundCenter.add(0.0, 2.2, 0.0);
         int n = Math.max(3, Math.round(14 * nuc * rateScale));
         for (int k = 0; k < n; k++) {
            double theta = hash01(this.seed + this.age * 31L, k * 7) * Math.PI * 2.0;
            double phi = (hash01(this.seed + this.age * 17L, k * 13 + 3) - 0.5) * Math.PI * 0.85;
            double rad = 5.5 + hash01(this.seed + this.age * 11L, k * 19 + 5) * 16.0;
            double dx = Math.cos(phi) * Math.cos(theta);
            double dy = Math.sin(phi);
            double dz = Math.cos(phi) * Math.sin(theta);
            particles.spawn(
               core.x + dx * rad, core.y + dy * rad, core.z + dz * rad,
               (float)(-dx * 0.55), (float)(-dy * 0.55), (float)(-dz * 0.55),
               core.x, core.y, core.z, 0.0F, 1.0F, 0.0F, 6.5F,
               0.068F, 2.8F, (k % 2 == 0) ? COL_WHITE : COL_CYAN,
               3.6F * nuc * gAlpha, 12,
               StellarisParticles.Operator.GRAVITY_PULL, StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
      }

      // 3. A3~A5 巨型史瓦西黑洞吸积盘开普勒绕行星尘 (28~129t)
      float bhR = this.currentBlackHoleRadius(st);
      if (st >= 28.0F && st < SevenStarPattern.TICK_SILENCE_START && bhR > 0.8F) {
         Vec3 bhCenter = this.currentBlackHoleCenter(st);
         Vector3f axis = this.computeBlackHoleAxis(st);
         buildOrthoBasis(axis, this.tmpA, this.tmpB);

         int orbitCount = Math.max(8, Math.round(26 * rateScale));
         for (int k = 0; k < orbitCount; k++) {
            double ang = hash01(this.seed + this.age * 41L, k * 13) * Math.PI * 2.0;
            double radial = bhR * (1.75 + hash01(this.seed + this.age * 23L, k * 19 + 3) * 2.85);
            double height = (hash01(this.seed + this.age * 17L, k * 7 + 5) - 0.5) * bhR * 0.52;
            double cosA = Math.cos(ang);
            double sinA = Math.sin(ang);

            double px = bhCenter.x + (this.tmpA.x * cosA + this.tmpB.x * sinA) * radial + axis.x * height;
            double py = bhCenter.y + (this.tmpA.y * cosA + this.tmpB.y * sinA) * radial + axis.y * height;
            double pz = bhCenter.z + (this.tmpA.z * cosA + this.tmpB.z * sinA) * radial + axis.z * height;

            float tangSpeed = (float)(0.45 / Math.sqrt(Math.max(radial / bhR, 0.8)));
            float vx = (float)((-this.tmpA.x * sinA + this.tmpB.x * cosA) * tangSpeed);
            float vy = (float)((-this.tmpA.y * sinA + this.tmpB.y * cosA) * tangSpeed);
            float vz = (float)((-this.tmpA.z * sinA + this.tmpB.z * cosA) * tangSpeed);

            int rgb = (k % 5 == 0) ? COL_WHITE : ((k % 12 == 0) ? COL_GOLD : ((k % 2 == 0) ? COL_CYAN : COL_SAPPHIRE));
            StellarisParticles.Shape shape = (k % 2 == 0) ? StellarisParticles.Shape.VELOCITY_STREAK
               : ((k % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE);
            particles.spawn(
               px, py, pz, vx, vy, vz,
               bhCenter.x, bhCenter.y, bhCenter.z, axis.x, axis.y, axis.z, 0.52F,
               shape == StellarisParticles.Shape.VELOCITY_STREAK ? 0.068F : 0.092F,
               shape == StellarisParticles.Shape.VELOCITY_STREAK ? 2.6F : 0.25F,
               rgb, (2.8F + (k % 3) * 1.1F) * gAlpha, 46 + (k % 24),
               StellarisParticles.Operator.KEPLER_VORTEX, shape
            );
         }
      }

      // 4. A5 100~129t 全场蓝青星河狂暴倒灌流线（129t 进入死寂瞬间将在空中凝固！）
      if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2
         && st >= SevenStarPattern.TICK_CRITICAL_PINCH && st < SevenStarPattern.TICK_SILENCE_START) {
         Vec3 bhTarget = this.currentBlackHoleCenter(st);
         float inf = this.auroraInfallProgress(st);
         int pullCount = Math.max(10, Math.round((20 + 26 * inf) * rateScale));
         for (int k = 0; k < pullCount; k++) {
            double ang = hash01(this.seed + this.age * 67L, k * 13) * Math.PI * 2.0;
            double dist = Mth.lerp(inf, this.zoneRadius * 0.88, 12.0) * (0.52 + 0.56 * hash01(this.seed + this.age * 43L, k * 7));
            double py = this.groundCenter.y + 1.0 + hash01(this.seed + this.age * 29L, k * 19) * (this.enclosedSpace ? Math.min(18.0, this.ceilingClearance * 0.6) : 34.0);
            double px = this.groundCenter.x + Math.cos(ang) * dist;
            double pz = this.groundCenter.z + Math.sin(ang) * dist;
            Vec3 dir = bhTarget.subtract(px, py, pz);
            double dLen = Math.max(1.0, dir.length());
            float spd = 0.58F + 0.98F * inf;
            int col = (k % 4 == 0) ? COL_WHITE : ((k % 2 == 0) ? COL_CYAN : COL_SAPPHIRE);
            particles.spawn(
               px, py, pz,
               (float)(dir.x / dLen * spd), (float)(dir.y / dLen * spd), (float)(dir.z / dLen * spd),
               bhTarget.x, bhTarget.y, bhTarget.z, 0.0F, 1.0F, 0.0F, 4.8F + 4.2F * inf,
               0.072F, 3.0F, col, (2.6F + 1.6F * inf) * gAlpha, 18 + (k % 10),
               StellarisParticles.Operator.GRAVITY_PULL, StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
      }

      // 5. A6 134~168t 冲天巨柱高速垂直喷涌火花洪流 + 漫天慢动作升腾冰青星尘（168t 起自然过渡给 VacuumAftermathFx）
      if (this.showcaseMode != ShowcaseMode.FAST_A3A4 && !this.aftermathHandedOff && st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= 168.0F) {
         float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
         float jetEnv = this.climaxJetEnvelope(cAge, gAlpha);
         if (jetEnv > 0.06F && cAge <= 28.0F) {
            float outerR = this.climaxJetOuterRadius(cAge);
            int jetSparks = Math.max(6, Math.round(18 * jetEnv * rateScale));
            for (int k = 0; k < jetSparks; k++) {
               double ang = hash01(this.seed + this.age * 71L, k * 19) * Math.PI * 2.0;
               double rad = outerR * (0.65 + hash01(this.seed + this.age * 53L, k * 23) * 1.10);
               double py = this.groundCenter.y + 0.6 + hash01(this.seed + this.age * 41L, k * 13) * 12.0;
               float vy = 1.45F + hash01(this.seed + this.age * 29L, k * 7) * 2.40F;
               int rgb = (k % 3 == 0) ? COL_WHITE : ((k % 2 == 0) ? COL_CYAN : COL_SAPPHIRE);
               particles.spawn(
                  this.groundCenter.x + Math.cos(ang) * rad, py, this.groundCenter.z + Math.sin(ang) * rad,
                  (float)(Math.cos(ang) * 0.14), vy, (float)(Math.sin(ang) * 0.14),
                  this.groundCenter.x, this.groundCenter.y + 120.0, this.groundCenter.z,
                  0.0F, 1.0F, 0.0F, 0.36F,
                  0.105F, 4.0F, rgb, 4.4F * jetEnv, 18 + (k % 14),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  StellarisParticles.Shape.VELOCITY_STREAK
               );
            }
         }

         float afterFade = 1.0F - smoothstep(156.0F, 168.0F, st);
         int floatCount = Math.max(5, Math.round(16 * afterFade * rateScale));
         for (int k = 0; k < floatCount; k++) {
            double ang = hash01(this.seed + this.age * 83L, k * 11) * Math.PI * 2.0;
            double rad = hash01(this.seed + this.age * 59L, k * 17) * this.zoneRadius * 0.78;
            double py = this.groundCenter.y + 0.5 + hash01(this.seed + this.age * 37L, k * 23) * 9.0;
            int rgb = (k % 5 == 0) ? COL_WHITE : ((k % 14 == 0) ? COL_GOLD : ((k % 2 == 0) ? COL_CYAN : COL_INDIGO));
            particles.spawn(
               this.groundCenter.x + Math.cos(ang) * rad, py, this.groundCenter.z + Math.sin(ang) * rad,
               (float)((hash01(this.seed + this.age, k + 1) - 0.5) * 0.06),
               0.06F + hash01(this.seed + this.age * 13L, k + 5) * 0.14F,
               (float)((hash01(this.seed + this.age, k + 9) - 0.5) * 0.06),
               this.groundCenter.x, this.groundCenter.y + 24.0, this.groundCenter.z,
               0.0F, 1.0F, 0.0F, 0.20F,
               0.075F + (k % 3) * 0.025F, 0.25F,
               rgb, (2.2F * afterFade) * gAlpha, 40 + (k % 24),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               (k % 3 == 0) ? StellarisParticles.Shape.HEX_BOKEH : StellarisParticles.Shape.STAR_CORE
            );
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
      if (gAlpha <= 0.01F) {
         return;
      }
      float rateScale = SkyRenderBudget.current().particleRateScale();
      boolean allowClimax = this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2;

      // 1. A1 施法者背后 → 天顶奇点 3 股纯青/星金双螺旋牵引丝带 (0~22t)
      if (st < 23.0F && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH) {
         float ascAlpha = smoothstep(0.0F, 3.0F, st) * (1.0F - smoothstep(15.0F, 22.5F, st)) * gAlpha;
         if (ascAlpha > 0.02F) {
            Vec3 armPos = this.armillaryWorldPos(st);
            int strands = rateScale < 0.65F ? 2 : 3;
            for (int s = 0; s < strands; s++) {
               double ang = this.etchClock * 2.4 + s * (Math.PI * 2.0 / strands);
               Vec3 ctrl = new Vec3(Math.cos(ang) * 4.5, 3.5, Math.sin(ang) * 4.5);
               ribbons.addCurvedRibbon(frame, this.cachedCasterOrigin, armPos, ctrl, 10, 0.14F,
                  (s == 0) ? COL_GOLD : COL_CYAN, 2.45F, ascAlpha * 0.82F,
                  StellarisRibbons.Style.CELESTIAL_SIPHON, (this.seed01 + s * 0.31F) % 1.0F);
            }
         }
      }

      // 2. A3~A5a 黑洞吸积盘 6 股纯正蓝青/白螺旋虹吸能量丝带 (28~116t)
      float bhR = this.currentBlackHoleRadius(st);
      if (st >= 28.0F && st < SevenStarPattern.TICK_PLUNGE_IMPACT && bhR > 0.8F) {
         Vec3 bhCenter = this.currentBlackHoleCenter(st);
         Vector3f axis = this.computeBlackHoleAxis(st);
         buildOrthoBasis(axis, this.tmpA, this.tmpB);
         int strands = rateScale < 0.65F ? 4 : 6;
         float env = smoothstep(28.0F, 36.0F, st) * gAlpha;
         for (int i = 0; i < strands; i++) {
            double a0 = (Math.PI * 2.0 * i / strands) + this.etchClock * 0.42;
            double a1 = a0 + 1.95;
            double rOut = bhR * 3.45;
            double rIn = bhR * 1.18;
            Vec3 start = bhCenter.add(
               (this.tmpA.x * Math.cos(a0) + this.tmpB.x * Math.sin(a0)) * rOut + axis.x * Math.sin(a0 * 1.5) * bhR * 0.6,
               (this.tmpA.y * Math.cos(a0) + this.tmpB.y * Math.sin(a0)) * rOut + axis.y * Math.sin(a0 * 1.5) * bhR * 0.6,
               (this.tmpA.z * Math.cos(a0) + this.tmpB.z * Math.sin(a0)) * rOut + axis.z * Math.sin(a0 * 1.5) * bhR * 0.6
            );
            Vec3 end = bhCenter.add(
               (this.tmpA.x * Math.cos(a1) + this.tmpB.x * Math.sin(a1)) * rIn,
               (this.tmpA.y * Math.cos(a1) + this.tmpB.y * Math.sin(a1)) * rIn,
               (this.tmpA.z * Math.cos(a1) + this.tmpB.z * Math.sin(a1)) * rIn
            );
            Vec3 ctrl = new Vec3(
               (this.tmpA.x * Math.sin(a0 + 0.8) - this.tmpB.x * Math.cos(a0 + 0.8)) * bhR * 1.38 + axis.x * 0.8,
               (this.tmpA.y * Math.sin(a0 + 0.8) - this.tmpB.y * Math.cos(a0 + 0.8)) * bhR * 1.38 + axis.y * 0.8,
               (this.tmpA.z * Math.sin(a0 + 0.8) - this.tmpB.z * Math.cos(a0 + 0.8)) * bhR * 1.38 + axis.z * 0.8
            );
            int rgb = (i % 3 == 0) ? COL_CYAN : ((i % 3 == 1) ? COL_SAPPHIRE : COL_WHITE);
            ribbons.addCurvedRibbon(frame, start, end, ctrl, 12, 0.12F, rgb, 2.75F, 0.78F * env,
               (i % 2 == 0) ? StellarisRibbons.Style.CELESTIAL_SIPHON : StellarisRibbons.Style.FLOWING_PULSE, i * 0.163F);
         }
      }

      // 3. A4 尾声 (88~100t)：七星星座连线激光依次勾勒北斗七星并向天顶奇点强力收敛，触发黑洞脱轨俯冲！
      if (st >= 88.0F && st <= 101.0F && this.showcaseMode != ShowcaseMode.FAST_A1A2 && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH) {
         float linkIn = smoothstep(88.0F, 91.5F, st);
         float linkOut = 1.0F - smoothstep(97.0F, 101.0F, st);
         float linkA = linkIn * linkOut * gAlpha;
         if (linkA > 0.02F) {
            Vec3 converge = this.currentBlackHoleCenter(st);
            for (int i = 0; i < STAR_COUNT; i++) {
               Vec3 pA = this.waveLaunchSky[i];
               Vec3 pB = this.waveLaunchSky[(i + 1) % STAR_COUNT];
               if (i < STAR_COUNT - 1) {
                  ribbons.addCurvedRibbon(frame, pA, pB, Vec3.ZERO, 4, 0.16F, COL_CYAN, 3.2F, linkA * 0.90F,
                     StellarisRibbons.Style.FLOWING_PULSE, i * 0.13F);
               }
               // 93~100t 七星齐向黑洞中心射出锐利星白聚焦激光
               float convStr = smoothstep(92.5F, 96.5F, st) * linkOut * gAlpha;
               if (convStr > 0.02F) {
                  ribbons.addCurvedRibbon(frame, pA, converge, new Vec3(0.0, 2.4, 0.0), 6, 0.20F,
                     (i % 2 == 0) ? COL_WHITE : COL_CYAN, 3.8F, convStr * 0.95F,
                     StellarisRibbons.Style.SOLID_ENERGY, i * 0.17F);
               }
            }
         }
      }

      // 4. A5b (116~129t)：24 股高对比冰青/星白螺旋重力倒灌丝带疯狂抽向黑洞爆心
      if (allowClimax && st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_SILENCE_START) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / (SevenStarPattern.TICK_SILENCE_START - SevenStarPattern.TICK_PLUNGE_IMPACT), 0.0F, 1.0F);
         float env = smoothstep(0.0F, 0.14F, p) * (1.0F - smoothstep(0.88F, 1.0F, p)) * gAlpha;
         if (env > 0.02F) {
            Vec3 bhC = this.currentBlackHoleCenter(st);
            int count = rateScale < 0.65F ? 14 : 24;
            for (int i = 0; i < count; i++) {
               double ang = (Math.PI * 2.0 * i / count) + this.etchClock * (1.4 + 1.8 * p);
               double startR = Mth.lerp(p * p, Math.min(this.zoneRadius * 0.72, 38.0), 4.5);
               double startY = this.groundCenter.y + 1.5 + (i % 5) * (this.enclosedSpace ? 1.8 : 4.2) * (1.0 - p * 0.6);
               Vec3 start = new Vec3(bhC.x + Math.cos(ang) * startR, startY, bhC.z + Math.sin(ang) * startR);
               Vec3 ctrl = new Vec3(-Math.sin(ang) * startR * 0.42, 3.5 * (1.0 - p), Math.cos(ang) * startR * 0.42);
               int rgb = (i % 4 == 0) ? COL_WHITE : ((i % 2 == 0) ? COL_CYAN : COL_SAPPHIRE);
               ribbons.addCurvedRibbon(frame, start, bhC, ctrl, 8, 0.11F + 0.07F * p, rgb, 3.1F + 1.4F * p, env * 0.86F,
                  StellarisRibbons.Style.CELESTIAL_SIPHON, i * 0.041F);
            }
         }
      }

      // 5. A6 (134~167.8t)：6 股粗壮 MHD 双旋磁流体能量洪流紧缠 195m 毁灭巨柱狂暴上冲
      if (allowClimax && st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= 167.8F) {
         float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
         float jetEnv = this.climaxJetEnvelope(cAge, gAlpha);
         if (jetEnv > 0.02F) {
            float curH = this.climaxJetCurrentHeight(cAge);
            float outerR = this.climaxJetOuterRadius(cAge);
            int strands = rateScale < 0.65F ? 4 : 6;
            for (int k = 0; k < strands; k++) {
               float dirSign = (k % 2 == 0) ? 1.0F : -1.0F;
               double baseAng = (Math.PI * 2.0 * k / strands) + frame.time * 3.2 * dirSign;
               int segs = 16;
               float prevX = 0.0F, prevY = 0.0F, prevZ = 0.0F;
               for (int s = 0; s <= segs; s++) {
                  float f = s / (float)segs;
                  double ang = baseAng + f * Math.PI * 4.2 * dirSign;
                  double r = outerR * (1.28 + f * 0.65) + Math.sin(f * Math.PI) * 1.4;
                  float rx = (float)(this.groundCenter.x + Math.cos(ang) * r - frame.camera.x);
                  float ry = (float)(this.groundCenter.y + 0.8 + f * curH - frame.camera.y);
                  float rz = (float)(this.groundCenter.z + Math.sin(ang) * r - frame.camera.z);
                  if (s > 0) {
                     float fPrev = (s - 1) / (float)segs;
                     float a0 = jetEnv * (1.0F - fPrev * 0.55F);
                     float a1 = jetEnv * (1.0F - f * 0.55F);
                     float w0 = (0.58F - fPrev * 0.18F) * Math.min(1.25F, this.visualScale);
                     float w1 = (0.58F - f * 0.18F) * Math.min(1.25F, this.visualScale);
                     int rgb = (k % 3 == 0) ? COL_WHITE : ((k % 2 == 0) ? COL_CYAN : COL_SAPPHIRE);
                     ribbons.addSegmentRel(prevX, prevY, prevZ, w0, a0, fPrev, rx, ry, rz, w1, a1, f,
                        rgb, 4.4F, (k % 2 == 0) ? StellarisRibbons.Style.FLOWING_PULSE : StellarisRibbons.Style.SOLID_ENERGY, k * 0.17F);
                  }
                  prevX = rx;
                  prevY = ry;
                  prevZ = rz;
               }
            }
         }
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
      float spectatorGentle = isCaster ? 1.0F : (prox * 0.42F);
      float spectatorEnv = isCaster ? 1.0F : Math.max(0.22F, prox);
      float nuc = nucleationPulse(st);
      float bhBirthPulse = (this.showcaseMode != ShowcaseMode.FAST_A1A2 && st >= 26.5F && st <= 37.0F)
         ? (float)Math.exp(-Math.pow((st - 29.5F) / 3.0F, 2.0)) : 0.0F;
      float redrawFade = this.usesFallbackRedraw()
         ? (1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.TICK_REDRAW_START + 22.0F, st))
         : (this.aftermathHandedOff ? (1.0F - smoothstep(168.0F, 180.0F, st)) : 1.0F);
      boolean allowClimax = this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2;
      Vec3 groundCore = this.groundCenter.add(0.0, 3.0, 0.0);

      float spearImpactPulse = 0.0F;
      if (this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_A1A2 && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH) {
         for (int w = 0; w < VOLLEY_WAVES; w++) {
            float dt = st - (SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP);
            if (dt >= -0.3F && dt <= 3.2F) {
               float p = (dt < 0.0F) ? smoothstep(-0.3F, 0.0F, dt) : (1.0F - smoothstep(0.0F, 3.2F, dt));
               spearImpactPulse = Math.max(spearImpactPulse, p);
            }
         }
      }

      float plungeImpactPulse = (allowClimax && st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st <= 123.0F)
         ? (float)Math.exp(-(st - SevenStarPattern.TICK_PLUNGE_IMPACT) * 0.42F) : 0.0F;
      float singStr = allowClimax ? this.pinpointSingularityStrength(st) : 0.0F;
      float rawDarkVeil = allowClimax ? this.selectiveDarkVeilStrength(st, gAlpha) : 0.0F;
      float darkVeil = isCaster ? rawDarkVeil : Math.min(0.55F, rawDarkVeil * prox);
      lastDarkVeil = Math.max(lastDarkVeil, darkVeil);
      if (darkVeil > 0.003F) {
         optics.addSelectiveDarkVeil(darkVeil);
      }

      // A5c 5t 绝对死寂拍叠加冷冽退饱和（desaturate = 0.52），让 134t 爆彩反差直冲天灵盖
      if (allowClimax && st >= SevenStarPattern.TICK_SILENCE_START && st < SevenStarPattern.TICK_FINAL_RECKONING) {
         float silDesat = smoothstep(SevenStarPattern.TICK_SILENCE_START, SevenStarPattern.TICK_SILENCE_START + 1.2F, st) * 0.52F;
         optics.addDesaturate(silDesat * gAlpha * (isCaster ? 1.0F : prox * 0.65F));
      }

      float climaxAge = allowClimax ? (st - SevenStarPattern.TICK_FINAL_RECKONING) : -1.0F;
      float climaxPulse = (climaxAge >= 0.0F && climaxAge <= 28.0F) ? (float)Math.exp(-climaxAge * 0.14F) : 0.0F;

      // 音速轰鸣拍包络（独立于 134t 光爆拍，按物理距离精准延后驱动色散与推焦！）
      float boomPulse = 0.0F;
      if (this.soundBoomFired && this.soundBoomRealAge >= 0.0F) {
         float bAge = this.age(frame.partialTick) - this.soundBoomRealAge;
         if (bAge >= 0.0F && bAge <= 22.0F) {
            boomPulse = (float)Math.exp(-bAge * 0.18F);
         }
      }

      // 1. 基准 1.0 防过曝自动曝光与克制泛光倍率
      float aeWeight = (0.58F + 0.34F * climaxPulse) * gAlpha * redrawFade * spectatorEnv;
      if (aeWeight > 0.01F) {
         optics.enableAutoExposure(aeWeight, 0.46F, 0.34F, 0.56F);
      }
      float bloomBoost = (0.10F + 0.24F * nuc + 0.22F * bhBirthPulse + 0.12F * spearImpactPulse + 0.38F * plungeImpactPulse + 0.62F * climaxPulse) * redrawFade * spectatorEnv;
      optics.addBloomMultiplier(1.0F + bloomBoost);

      // 2. 纯正冰青×星白径向体积光（God Rays）：A6 启用双光源（爆心 + 冲天巨柱中段），赋予整根巨柱神圣穿透耶稣光！
      int godRgb = blendRgb(COL_CYAN, COL_WHITE, Math.max(nuc, climaxPulse) * 0.65F);
      Vec3 lightFocus = st < 16.0F ? this.armillaryWorldPos(st) : (st >= SevenStarPattern.TICK_IMPLOSION_START && allowClimax ? groundCore : this.currentBlackHoleCenter(st));
      float godStr = (0.38F + 0.30F * nuc + 0.36F * bhBirthPulse + 0.52F * plungeImpactPulse + 1.48F * climaxPulse)
         * (1.0F - darkVeil * 0.78F) * gAlpha * redrawFade * spectatorEnv;
      if (godStr > 0.02F) {
         optics.addGodRaySource(frame, lightFocus, godStr, 0.968F, godRgb);
      }
      if (allowClimax && climaxAge >= 0.0F && climaxAge <= 32.0F) {
         float jetEnv = this.climaxJetEnvelope(climaxAge, gAlpha);
         float pillarGod = jetEnv * 1.15F * spectatorEnv;
         if (pillarGod > 0.03F) {
            float midY = Math.min(this.climaxJetCurrentHeight(climaxAge) * 0.42F, this.enclosedSpace ? this.ceilingClearance * 0.55F : 48.0F);
            optics.addGodRaySource(frame, this.groundCenter.add(0.0, Math.max(6.0, midY), 0.0), pillarGod, 0.965F, blendRgb(COL_CYAN, COL_WHITE, 0.58F));
         }
      }

      // 3. 电影水平变形星芒（纯正冰青/星白）+ 音速轰鸣拍驱动强冰青色散
      float streakPeak = Math.max(
         Math.max(1.20F * nuc, Math.max(0.92F * bhBirthPulse, 0.52F * spearImpactPulse)),
         Math.max(1.30F * plungeImpactPulse, Math.max(1.55F * singStr, 2.00F * climaxPulse))
      );
      if (streakPeak > 0.03F) {
         int streakRgb = (singStr > 0.35F || climaxPulse > 0.20F) ? blendRgb(COL_CYAN, COL_WHITE, 0.72F) : blendRgb(COL_SAPPHIRE, COL_CYAN, 0.65F);
         float streakThresh = (singStr > 0.35F || climaxPulse > 0.20F) ? 1.05F : 1.40F;
         optics.addAnamorphicStreak(streakPeak * gAlpha * spectatorEnv, streakThresh, streakRgb);
      }
      float aberr = (0.20F * nuc + 0.15F * bhBirthPulse + 0.06F * spearImpactPulse + 0.36F * plungeImpactPulse + 0.55F * climaxPulse + 0.98F * boomPulse) * gAlpha * spectatorGentle;
      if (aberr > 0.01F) {
         optics.addAberration(aberr);
      }

      // 4. A6 Beat 1 (134.0t 抹除光爆拍)：DE 风格爆心放射耀斑单波极速冲顶→宏大丝滑退潮 + 施法者冲击帧 + 2.0s 视网膜烙印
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
               // Step 7.5/7.6：2.0s 冷白视网膜残像缓缓褪入毁灭巨柱、沸腾波穹与深蓝旋涡星系盘
               optics.triggerHoldFrame(0.88F * gAlpha, 2.00F, 0xE8FCFF);
            }
         }
         // DE explosion_flash 单波抹除曲线：0~2.2t 极速白炽冲顶淹没视野 → 2.2~16.0t 宏大丝滑退潮（严守单波零高频闪变！）
         if (realClimaxTicks <= 16.5F && spectatorGentle > 0.01F) {
            float flareEnv;
            if (realClimaxTicks < 2.2F) {
               float rise = smoothstep(0.0F, 2.2F, realClimaxTicks);
               flareEnv = 0.45F + 0.55F * rise;
            } else {
               float retreat = Mth.clamp((realClimaxTicks - 2.2F) / 14.3F, 0.0F, 1.0F);
               flareEnv = (float)Math.pow(1.0F - retreat, 1.75);
            }
            float flareStrength = flareEnv * 0.94F * gAlpha * (isCaster ? 1.0F : Math.min(0.68F, spectatorGentle * 1.45F));
            optics.addErasureFlare(frame, groundCore, flareStrength);
            if (realClimaxTicks <= 7.5F) {
               float flashEnv = (1.0F - smoothstep(0.0F, 7.5F, realClimaxTicks)) * 0.78F * gAlpha * spectatorGentle;
               optics.addFlash(0xECF9FF, flashEnv);
            }
         }
         // Beat 2 音速到达时叠加径向推焦与强力 FOV 扩张冲击！
         if (boomPulse > 0.04F && spectatorGentle > 0.01F) {
            optics.addZoomBlur(frame, groundCore, 0.88F * boomPulse * gAlpha * spectatorGentle);
            optics.addFovKick(0.165F * boomPulse * gAlpha * spectatorGentle);
         }
      } else if (!this.isCancelling() && allowClimax && st >= SevenStarPattern.TICK_IMPLOSION_START && st < SevenStarPattern.TICK_FINAL_RECKONING) {
         if (spectatorGentle > 0.01F) {
            float pullIn = smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START, st);
            optics.addFovKick(-0.120F * pullIn * gAlpha * spectatorGentle);
            if (st < SevenStarPattern.TICK_SILENCE_START) {
               optics.addZoomBlur(frame, groundCore, 0.34F * pullIn * gAlpha * spectatorGentle);
            }
         }
      } else if (!this.isCancelling() && plungeImpactPulse > 0.05F && spectatorGentle > 0.01F) {
         optics.addFovKick(0.088F * plungeImpactPulse * gAlpha * spectatorGentle);
         optics.addZoomBlur(frame, groundCore, 0.38F * plungeImpactPulse * gAlpha * spectatorGentle);
         optics.addErasureFlare(frame, groundCore, 0.32F * plungeImpactPulse * gAlpha * spectatorGentle);
      } else if (!this.isCancelling() && this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH
         && st >= 11.5F && st <= 21.0F && spectatorGentle > 0.01F) {
         float pull = smoothstep(11.5F, 14.0F, st) * (1.0F - smoothstep(14.0F, 15.2F, st));
         float push = smoothstep(14.0F, 15.3F, st) * (1.0F - smoothstep(15.5F, 20.5F, st));
         optics.addFovKick((-0.038F * pull + 0.055F * push) * gAlpha * spectatorGentle);
      } else if (!this.isCancelling() && bhBirthPulse > 0.05F && spectatorGentle > 0.01F) {
         optics.addFovKick(0.036F * bhBirthPulse * gAlpha * spectatorGentle);
      }

      // 5. 极夜压暗与暗靛暗角（交接至 VacuumAftermathFx 后平滑交棒）
      float nightEnv = smoothstep(2.0F, 16.0F, st) * redrawFade * gAlpha * (isCaster ? 1.0F : prox);
      optics.addWorldDimming((0.18F + 0.08F * smoothstep(26.0F, 40.0F, st)) * nightEnv);
      optics.addVignette(0x03081A, Math.max(0.22F * nightEnv, 0.56F * darkVeil));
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
      double camDist = frame.camera.distanceTo(this.groundCenter);
      // 远景旁观者即便在 220m 外，于音速到达瞬间依然能感受到低沉的大地远震！
      float boomDistScale = this.isLocalCaster()
         ? 1.0F
         : (float)Mth.clamp(1.0 / (1.0 + camDist / 95.0), 0.14, 0.72) * (1.0F - smoothstep(260.0F, 340.0F, (float)camDist));
      float nearScale = this.isLocalCaster() ? 1.0F : (this.spectatorProximity(frame.camera) * 0.55F);

      boolean allowClimax = this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A1A2;
      // 129~134t 5t 绝对死寂拍：绝对零震屏！
      if (allowClimax && st >= SevenStarPattern.TICK_SILENCE_START && st < SevenStarPattern.TICK_FINAL_RECKONING) {
         return 0.0F;
      }

      boolean playIntro = this.showcaseMode != ShowcaseMode.FAST_A3A4 && this.showcaseMode != ShowcaseMode.FAST_A5A7 && this.showcaseMode != ShowcaseMode.FAST_AFTERMATH;
      float tearShake = playIntro ? ((1.0F - smoothstep(0.0F, 7.5F, st)) * 0.22F) : 0.0F;
      float burstShake = playIntro ? (smoothstep(13.6F, 14.6F, st) * (1.0F - smoothstep(14.8F, 21.5F, st)) * 0.30F) : 0.0F;
      float bhBirthShake = (this.showcaseMode == ShowcaseMode.FAST_A5A7 || this.showcaseMode == ShowcaseMode.FAST_A1A2 || this.showcaseMode == ShowcaseMode.FAST_AFTERMATH)
         ? 0.0F : (smoothstep(26.8F, 28.4F, st) * (1.0F - smoothstep(29.0F, 35.0F, st)) * 0.32F);

      float volleyShake = 0.0F;
      if (playIntro || this.showcaseMode == ShowcaseMode.FAST_A3A4) {
         for (int w = 0; w < VOLLEY_WAVES; w++) {
            float dt = st - (SevenStarPattern.TICK_VOLLEY_START + w * SevenStarPattern.TICK_VOLLEY_STEP);
            if (dt >= 0.0F && dt <= 3.0F) {
               volleyShake = Math.max(volleyShake, (1.0F - smoothstep(0.0F, 3.0F, dt)) * 0.22F);
            }
         }
      }

      float plungeShake = 0.0F;
      float climaxBoomShake = 0.0F;
      if (allowClimax) {
         if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_SILENCE_START) {
            float dtP = st - SevenStarPattern.TICK_PLUNGE_IMPACT;
            float baseP = (float)Math.exp(-dtP * 0.24F) * 0.82F;
            float rumble = smoothstep(SevenStarPattern.TICK_IMPLOSION_START, SevenStarPattern.TICK_SILENCE_START - 0.8F, st) * 0.28F;
            plungeShake = Math.max(baseP, rumble);
         }
         // Step 7.5 地震弹音速主震：精准在 soundBoomFired 瞬间爆发 trauma² 强震（光爆瞬间保持极克制微颤，突出先见光后闻雷震撼！）
         if (this.soundBoomFired && this.soundBoomRealAge >= 0.0F) {
            float dtB = this.age(frame.partialTick) - this.soundBoomRealAge;
            if (dtB >= 0.0F && dtB <= 26.0F) {
               float decay = 1.0F - Mth.clamp(dtB / 26.0F, 0.0F, 1.0F);
               climaxBoomShake = decay * decay * 1.00F * boomDistScale;
            }
         } else if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= SevenStarPattern.TICK_FINAL_RECKONING + 4.0F) {
            climaxBoomShake = 0.14F * nearScale;
         }
      }

      float preClimax = Math.max(Math.max(tearShake, burstShake), Math.max(bhBirthShake, Math.max(volleyShake, plungeShake))) * nearScale;
      return Math.max(preClimax, climaxBoomShake) * gAlpha;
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
      double curTopY = Math.min(level.getMaxBuildHeight() - 2.0, approx.y + upRange);
      double botY = Math.max(level.getMinBuildHeight() + 1.0, approx.y - downRange);
      // 逐层跳过树叶碰撞箱，避免森林/樱花树冠被误当成地面
      for (int skip = 0; skip < 14 && curTopY > botY + 0.05; skip++) {
         BlockHitResult hit = level.clip(new ClipContext(
            new Vec3(approx.x, curTopY, approx.z), new Vec3(approx.x, botY, approx.z),
            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null
         ));
         if (hit.getType() != HitResult.Type.BLOCK) {
            return approx;
         }
         BlockPos hitPos = hit.getBlockPos();
         BlockState state = level.getBlockState(hitPos);
         if (!state.is(BlockTags.LEAVES)) {
            return new Vec3(approx.x, hit.getLocation().y, approx.z);
         }
         curTopY = hitPos.getY() - 0.02;
      }
      return approx;
   }

   private static double probeCeilingClearanceRobust(@Nullable ClientLevel level, Vec3 ground, float zoneRadius) {
      if (level == null) {
         return 132.0;
      }
      double spread = Math.min(8.0, Math.max(3.5, zoneRadius * 0.25));
      double[] samples = new double[5];
      samples[0] = probeCeilingY(level, ground, 132.0) - ground.y;
      samples[1] = probeCeilingY(level, ground.add(spread, 0.0, 0.0), 132.0) - ground.y;
      samples[2] = probeCeilingY(level, ground.add(-spread, 0.0, 0.0), 132.0) - ground.y;
      samples[3] = probeCeilingY(level, ground.add(0.0, 0.0, spread), 132.0) - ground.y;
      samples[4] = probeCeilingY(level, ground.add(0.0, 0.0, -spread), 132.0) - ground.y;
      Arrays.sort(samples);
      return Math.max(4.0, samples[3]);
   }

   private static double probeCeilingY(@Nullable ClientLevel level, Vec3 ground, double maxProbe) {
      if (level == null) {
         return ground.y + maxProbe;
      }
      double curStartY = Math.min(level.getMaxBuildHeight() - 3.0, ground.y + 2.2);
      double endY = Math.min(level.getMaxBuildHeight() - 1.0, ground.y + maxProbe);
      // 向上跳过树叶冠层，避免露天树林被误判为封闭洞穴而压低黑洞
      for (int skip = 0; skip < 14 && endY > curStartY + 1.0; skip++) {
         BlockHitResult hit = level.clip(new ClipContext(
            new Vec3(ground.x, curStartY, ground.z), new Vec3(ground.x, endY, ground.z),
            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null
         ));
         if (hit.getType() != HitResult.Type.BLOCK) {
            return endY;
         }
         BlockPos hitPos = hit.getBlockPos();
         BlockState state = level.getBlockState(hitPos);
         if (!state.is(BlockTags.LEAVES)) {
            return hit.getLocation().y;
         }
         curStartY = hitPos.getY() + 1.02;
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
