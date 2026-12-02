package QWQ.QingYi.annihilationblade.stellaris.fx;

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
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.pattern.SevenStarPattern;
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
 * SA「真空衰变·坍缩（Vacuum Decay Collapse）」星穹引擎客户端主演艺编排器（Step 7.1：A1 夺夜星穹刻蚀 + A2 真空相变泡与体积云洞）。
 * <p>
 * 完整协同星穹引擎 v4.1 多阶段帧图：
 * <ul>
 *   <li><b>Stage 2e SKY（先于黑洞）</b>：通过 {@link StellarisSkyRequest} 统一提交 360° 全天立体体积星海穹顶
 *       （径向夺夜波前、双旋臂引导星云、3 座旋涡星系、7 颗高空星座导航主星与星座连线、弧形流星）
 *       以及 1/2 分辨率 2×2 棋盘 Beer-Powder 3 八度球壳体积云洞（受天顶奇点照亮的银边积雨云墙）；</li>
 *   <li><b>Stage 2d RELIEF</b>：Slot 0 驱动巨型三轴浑天仪自施法者背后平滑脱离并螺旋升空至天顶奇点，
 *       Slots 1..7 逐一点亮 7 座贴地星座 3D 物理圆管浮雕环；</li>
 *   <li><b>Stage 1 / 2 CUSTOM GEOMETRY</b>：渲染 48×28 高精球壳 6 波长物理薄膜虹彩真空泡（含泡内通透护眼守卫）；</li>
 *   <li><b>Stage 4 SCENE（双输出 SceneEmit）</b>：运行 {@code st_vacuum_domain} 完成 3×3 体素轴吸附六边形晶格、
 *       45° 连通星轨电路、7 条高能母线、永远正立面向玩家的 {@code XX.XX ly} 七段光年读数、
 *       均衡极繁美学深蓝量子蓝图态与球面双色压缩空气折射；</li>
 *   <li><b>预留扩展槽位</b>：已内置 130t 活体预抓拍目标缓存（Step 7.3）、黑洞/极光/星枪演进时间轴（Step 7.2）与
 *       摄影机编导接管钩子 {@link #cinematicHandoffActive}（Step 8），后续演进零重构。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class VacuumCollapseFx extends StellarisEffect {
   private static final int STAR_COUNT = SevenStarPattern.STAR_COUNT;
   private static final int MAX_DOMAIN_PASSES_PER_FRAME = 2;
   private static final int SHOWCASE_SLOW_DURATION = 260;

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
   private static boolean lastSlowShowcase;

   private final Vec3 groundCenter;
   private final Vec3 zenithSingularity;
   private final Vec3[] starGroundPos = new Vec3[STAR_COUNT];
   private final Vec3[] starSkyDirs = new Vec3[STAR_COUNT];
   private final float[] starTargetLy = new float[STAR_COUNT];
   private final float[] starIgniteScratch = new float[STAR_COUNT];
   private final float[] anchorPosScratch = new float[STAR_COUNT * 4];
   private final float[] anchorDataScratch = new float[STAR_COUNT * 4];

   private final float zoneRadius;
   private final float visualScale;
   private final long seed;
   private final float seed01;
   private final int casterId;
   private final int reckoningTick;
   private final boolean slowMotionShowcase;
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
      boolean slowMotionShowcase,
      boolean debugShowcase
   ) {
      super(Math.max(40, durationTicks));
      this.zoneRadius = Mth.clamp(zoneRadius, 10.0F, 96.0F);
      this.visualScale = Mth.clamp(visualScale, 0.5F, 2.2F);
      this.seed = seed;
      this.seed01 = hash01(seed, 19);
      this.casterId = casterId;
      this.reckoningTick = Mth.clamp(reckoningTick, 80, Math.max(80, durationTicks));
      this.slowMotionShowcase = slowMotionShowcase;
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

      this.refreshCasterAnchor(probeLevel, 0.0F);
      activeInstances++;
      lastSlowShowcase = slowMotionShowcase;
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
         false,
         false
      );
   }

   /** 纯客户端调试与慢赏验收场工厂（{@code slowMotion=true} 260t 慢赏 A1+A2；{@code false} 184t 实战节奏）。 */
   public static VacuumCollapseFx createShowcase(
      @Nullable ClientLevel level,
      Vec3 center,
      float zoneRadius,
      int casterId,
      boolean slowMotion
   ) {
      long seed = System.nanoTime() ^ 0x57E11A215A71L;
      int duration = slowMotion ? SHOWCASE_SLOW_DURATION : SevenStarPattern.DEFAULT_DURATION;
      return new VacuumCollapseFx(
         level,
         center,
         Mth.clamp(zoneRadius, 18.0F, 48.0F),
         1.05F,
         seed,
         casterId,
         duration,
         SevenStarPattern.TICK_FINAL_RECKONING,
         slowMotion,
         true
      );
   }

   public static int activeCount() {
      return Math.max(0, activeInstances);
   }

   public static String lastActiveActLabel() {
      return activeInstances > 0 ? lastActLabel : "IDLE";
   }

   public static boolean isLastSlowShowcase() {
      return lastSlowShowcase;
   }

   public static void resetDiagnostics() {
      activeInstances = 0;
      lastActLabel = "IDLE";
      lastDomainFrameSeq = -1;
      domainSubmittedThisFrame = 0;
      lastSlowShowcase = false;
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
      activeInstances = Math.max(0, activeInstances - 1);
      if (activeInstances == 0) {
         lastActLabel = "IDLE";
      }
   }

   @Override
   public void onSustainedStart(int duration) {
      if (duration > 0 && !this.slowMotionShowcase) {
         this.lifetime = Math.max(40, duration);
      }
   }

   @Override
   public void onSustainedStop() {
      // SA 提前中断时以 16 tick（0.8s）平滑淡出收拢穹顶与云洞，严禁 1 帧硬断
      this.beginCancelFade(16);
   }

   @Override
   public void onSustainedUpdate(ClientLevel level, FxEventPacket packet) {
      if (packet == null) {
         return;
      }
      // Step 7.3 预抓拍接口：接收 130t 服务端广播的最多 24 名待清算活体目标
      int[] ids = packet.entityIds();
      int[] meta = packet.targetTicks();
      if (ids != null && ids.length > 0) {
         int count = Math.min(SevenStarPattern.MAX_SHATTER_VICTIMS, ids.length);
         this.precapturedVictimIds = Arrays.copyOf(ids, count);
         this.precapturedVictimMeta = (meta != null && meta.length >= count) ? Arrays.copyOf(meta, count) : new int[count];
      }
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
    *   <li>实战模式（184t）：严格 1:1 对应 {@link SevenStarPattern} 拍点；</li>
    *   <li>慢赏沙盒（260t）：将 A1（0~20t）与 A2（14~40t）放慢 ~2.4× 以便逐帧赏鉴浑天仪升空、
    *       径向夺夜、七星点亮、6 波长虹彩真空泡折射与 Beer-Powder 银边云洞开天，随后留出 5.25s 稳定巡游期。</li>
    * </ul>
    */
   private float storyTick(float partialTick) {
      float t = Math.max(0.0F, this.age(partialTick));
      if (!this.slowMotionShowcase) {
         return t;
      }
      if (t <= 50.0F) {
         return (t / 50.0F) * 20.0F;
      }
      if (t <= 118.0F) {
         return 20.0F + ((t - 50.0F) / 68.0F) * 22.0F;
      }
      if (t <= 220.0F) {
         return 42.0F + ((t - 118.0F) / 102.0F) * 54.0F;
      }
      float tail = Mth.clamp((t - 220.0F) / 40.0F, 0.0F, 1.0F);
      return 160.0F + tail * 24.0F;
   }

   private static String actLabelFor(float st) {
      if (st < 14.0F) {
         return "A1:夺夜刻蚀";
      }
      if (st < 40.0F) {
         return "A2:真空相变泡";
      }
      if (st < 96.0F) {
         return "A3~4:星穹巡游";
      }
      if (st < 134.0F) {
         return "A5:奇点预备";
      }
      if (st < 160.0F) {
         return "A6:余晖星穹";
      }
      return "A7:现实重绘";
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
      this.armillaryOuterSpinRad += dtSec * (0.48F * ascentBoost + 0.85F * nucPulse);
      this.armillaryInnerSpinRad -= dtSec * (0.86F * ascentBoost + 1.35F * nucPulse);
      this.starRingSpinRad += dtSec * (0.62F + 0.40F * nucPulse);
      this.etchClock += dtSec * (1.0F + 0.45F * nucPulse);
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
      // 施法者身后方向
      Vec3 back = new Vec3(Math.sin(yawRad), 0.0, -Math.cos(yawRad));
      if (back.lengthSqr() > 1.0E-4) {
         this.cachedCasterBackDir = back.normalize();
      }
      this.cachedCasterOrigin = new Vec3(cx, cy + 1.38, cz).add(this.cachedCasterBackDir.scale(0.54));
   }

   /** A1 浑天仪当前世界中心：0~16t 从施法者背后沿柔和螺旋上升至天顶奇点。 */
   private Vec3 armillaryWorldPos(float st) {
      float t = smoothstep(0.0F, 16.5F, st);
      float ease = quinticEase(t);
      Vec3 start = this.cachedCasterOrigin;
      Vec3 end = this.zenithSingularity;
      double x = Mth.lerp(ease, start.x, end.x);
      double y = Mth.lerp(ease, start.y, end.y);
      double z = Mth.lerp(ease, start.z, end.z);
      // 上升中段加入克制的螺旋偏摆，赋予天体仪失重浮升质感
      double spiralAmp = Math.sin(ease * Math.PI) * 1.65;
      double spiralAng = ease * Math.PI * 1.75 + this.seed01 * Math.PI * 2.0;
      x += Math.cos(spiralAng) * spiralAmp;
      z += Math.sin(spiralAng) * spiralAmp;
      // 悬停期微幅引力呼吸
      double hover = Math.sin((st * 0.09) + this.seed01 * 6.283) * 0.42 * smoothstep(14.0F, 24.0F, st);
      return new Vec3(x, y + hover, z);
   }

   /** A2 真空相变泡白热成核核心脉冲（12~16.5t）。 */
   private static float nucleationPulse(float st) {
      if (st < 11.0F || st > 19.5F) {
         return 0.0F;
      }
      float rise = smoothstep(11.5F, 14.3F, st);
      float fall = 1.0F - smoothstep(14.5F, 18.8F, st);
      return rise * fall;
   }

   /** A2 真空相变泡当前物理半径（14~40t 从 0.85m 扩张至 zoneRadius * 1.06）。 */
   private float bubbleRadius(float st) {
      if (st < 12.0F) {
         return 0.0F;
      }
      if (st < 14.0F) {
         return Mth.lerp(smoothstep(12.0F, 14.0F, st), 0.35F, 0.92F);
      }
      float p = Mth.clamp((st - 14.0F) / 26.0F, 0.0F, 1.0F);
      // 相对论泡壁：起步爆发迅速，后段沉稳吞噬至全域外沿
      float curve = 1.0F - (float)Math.pow(1.0F - p, 2.25);
      return Mth.lerp(curve, 0.92F, this.zoneRadius * 1.06F);
   }

   /** A2 真空相变泡可见透明度（扩张完毕后优雅淡出，把视野让给量子蓝图大地与星海穹顶）。 */
   private float bubbleAlpha(float st, float gAlpha) {
      if (st < 11.8F || st > 49.0F) {
         return 0.0F;
      }
      float fadeIn = smoothstep(11.8F, 14.2F, st);
      float fadeOut = 1.0F - smoothstep(35.0F, 48.0F, st);
      return fadeIn * fadeOut * gAlpha;
   }

   /** A7 现实重绘波半径与羽化宽（160~184t 平滑擦回正常世界）。 */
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

   /** 计算第 i 颗星座锚点的逐星点亮进度（A1 4~20t 顺序点燃）。 */
   private float starIgnite(float st, int idx) {
      float start = 3.8F + idx * 1.95F;
      return smoothstep(start, start + 4.4F, st);
   }

   /** 计算第 i 颗星座锚点在 A4 齐射期（44~96t）的波次共振脉冲（每 4t 轮流高亮对应星位）。 */
   private float starWavePulse(float st, int idx) {
      if (st < SevenStarPattern.TICK_VOLLEY_START - 1.0F || st > SevenStarPattern.TICK_VOLLEY_END_EXCLUSIVE + 4.0F) {
         return 0.0F;
      }
      float best = 0.0F;
      for (int round = 0; round < 2; round++) {
         int wave = round * STAR_COUNT + idx;
         float peakTick = SevenStarPattern.TICK_VOLLEY_START + wave * SevenStarPattern.TICK_VOLLEY_STEP;
         float dt = st - peakTick;
         if (dt >= -1.5F && dt <= 6.5F) {
            float p = dt < 0.0F
               ? smoothstep(-1.5F, 0.0F, dt)
               : (1.0F - smoothstep(0.0F, 6.5F, dt));
            best = Math.max(best, p);
         }
      }
      return best;
   }

   @Override
   public void tick(ClientLevel level) {
      float st = this.storyTick(0.0F);
      float gAlpha = this.globalAlpha(0.0F);
      lastActLabel = actLabelFor(st);

      // 1. 临时隐藏原版平直方云，防止切穿 360° 星海穹顶与 Beer-Powder 体积云洞
      if (!this.isCancelling() && gAlpha > 0.05F) {
         StellarisCloudSuppression.requestSuppress(4);
      }

      // 2. 联动无尽星空动态相变与常驻浑天仪翼展超频
      float nuc = nucleationPulse(st);
      if (gAlpha > 0.10F && st < SevenStarPattern.TICK_REDRAW_START) {
         StellarisPhaseState.triggerExternalSurge(0.78F + 0.22F * nuc, 0.35F);
         if (this.casterId >= 0) {
            StellarisPresenceController.INSTANCE.applySkillOverride(
               this.casterId,
               0.88F + 0.12F * nuc,
               2.6F + 1.4F * nuc,
               0.85F + 0.15F * nuc,
               0.40F
            );
         }
      }

      // 3. 持续刷新施法者位置（仅用于 A1 浑天仪自背后起飞阶段）
      if (st < 19.0F) {
         this.refreshCasterAnchor(level, 0.0F);
      }

      // 4. 仅调试慢赏沙盒补发克制的客户端空间声景提示（实战音效由服务端控制，避免重复）
      if (this.debugShowcase && !this.isCancelling()) {
         if (!this.playedA1Cue && st >= 0.5F) {
            this.playedA1Cue = true;
            level.playLocalSound(
               this.groundCenter.x, this.groundCenter.y + 4.0, this.groundCenter.z,
               SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.85F, 0.62F, false
            );
         }
         if (!this.playedA2NucleationCue && st >= 12.2F) {
            this.playedA2NucleationCue = true;
            level.playLocalSound(
               this.groundCenter.x, this.groundCenter.y + 2.5, this.groundCenter.z,
               SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.95F, 1.45F, false
            );
         }
         if (!this.playedA2BurstCue && st >= 14.3F) {
            this.playedA2BurstCue = true;
            level.playLocalSound(
               this.groundCenter.x, this.groundCenter.y + 2.5, this.groundCenter.z,
               SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.52F, 0.54F, false
            );
         }
      }
   }

   @Override
   public void tickFallback(ClientLevel level) {
      float st = this.storyTick(0.0F);
      float gAlpha = this.globalAlpha(0.0F);
      if (gAlpha <= 0.05F) {
         return;
      }
      // FALLBACK 档位极轻量原版粒子降级：边界星环 + 七星立柱 + 泡壁星尘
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
      float surge = Mth.clamp(
         0.35F * (1.0F - smoothstep(6.0F, 22.0F, st)) + 0.95F * nuc + 0.20F * smoothstep(42.0F, 56.0F, st),
         0.0F, 1.0F
      );

      for (int i = 0; i < STAR_COUNT; i++) {
         float ig = this.starIgnite(st, i);
         float wp = this.starWavePulse(st, i);
         this.starIgniteScratch[i] = Mth.clamp(ig + 0.35F * wp, 0.0F, 1.0F);
      }

      boolean cloudPassAllowed = !this.enclosedSpace && StellarisPipeline.INSTANCE.cloudHoleAllowed(quality);
      boolean analyticalCloudFallback = !this.enclosedSpace && !cloudPassAllowed;

      // 1. 360° 全天立体体积星海穹顶
      CelestialNebulaDomePass.FullDomeDesc dome = new CelestialNebulaDomePass.FullDomeDesc(
         this.zenithSingularity,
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

      // 2. 球壳双尺度 3 八度 Beer-Powder 体积云洞（室外天穹开启，14~38t 由中心向外撕裂堆起银边积雨云墙）
      if (cloudPassAllowed && st >= 13.0F) {
         float holeOpen = smoothstep(13.8F, 38.0F, st);
         float targetHoleR = Math.max(58.0F, this.zoneRadius * 1.18F);
         float wallOuterR = targetHoleR + Math.max(56.0F, this.zoneRadius * 1.20F);
         float cloudBaseRelY = Math.max(48.0F, (float)(this.zenithSingularity.y - this.groundCenter.y) + 14.0F);
         float cloudAlpha = gAlpha * smoothstep(13.0F, 19.5F, st);
         int lightRgb = blendRgb(COL_CYAN, COL_MAGENTA, StellarisPhaseState.bladePhase() * 0.72F);
         lightRgb = blendRgb(lightRgb, COL_WHITE, nuc * 0.55F);

         StellarisCloudHolePass.CloudHoleDesc hole = new StellarisCloudHolePass.CloudHoleDesc(
            this.groundCenter,
            targetHoleR,
            wallOuterR,
            cloudBaseRelY,
            26.0F,
            holeOpen,
            0.88F + 0.35F * nuc,
            cloudAlpha,
            this.zenithSingularity,
            lightRgb,
            1.45F + 1.15F * nuc,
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

      // Slot 0：A1 巨型天顶三轴浑天仪（0~16.5t 自施法者背后脱离、螺旋升空并由 1.85m 展开至 16~22m）
      float ascentT = quinticEase(smoothstep(0.0F, 16.5F, st));
      float targetGrandR = Mth.clamp(17.5F * this.visualScale, 13.0F, 22.0F);
      if (this.enclosedSpace) {
         targetGrandR = Math.min(targetGrandR, Math.max(5.5F, this.ceilingClearance * 0.42F));
      }
      float armillaryR = Mth.lerp(ascentT, 1.85F, targetGrandR);
      Vec3 armillaryPos = this.armillaryWorldPos(st);
      // 法线自施法者微倾背平面平滑转向天顶正上方，并附带天体仪慢速章动
      float tiltYaw = this.armillaryOuterSpinRad * 0.25F;
      float tiltAmt = Mth.lerp(ascentT, 0.42F, 0.085F);
      Vector3f armillaryNormal = new Vector3f(
         Mth.cos(tiltYaw) * tiltAmt,
         1.0F,
         Mth.sin(tiltYaw) * tiltAmt
      ).normalize();
      int armillaryRgb = blendRgb(COL_GOLD, COL_CYAN, 0.36F * (1.0F - phase));
      armillaryRgb = blendRgb(armillaryRgb, COL_MAGENTA, phase * 0.58F);
      armillaryRgb = blendRgb(armillaryRgb, COL_WHITE, nuc * 0.42F);

      float grandReveal = smoothstep(0.0F, 9.0F, st) * redrawFade;
      float grandOpacity = gAlpha * smoothstep(0.0F, 3.0F, st) * redrawFade;
      if (grandOpacity > 0.008F) {
         out.add(new StellarisReliefArray(
            armillaryPos,
            armillaryNormal,
            armillaryR,
            this.armillaryOuterSpinRad,
            this.armillaryInnerSpinRad,
            Mth.lerp(ascentT, 0.85F, 1.48F),
            grandReveal,
            (1.75F + 0.95F * nuc) * gAlpha,
            armillaryRgb,
            StellarisReliefArray.VARIANT_GRAND_ARMILLARY,
            grandOpacity
         ));
      }

      // Slots 1..7：7 座贴地星座锚点 3D 物理圆管浮雕环（A1 4~20t 顺序点燃，A4 齐射波次共振脉冲）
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
         float ringR = Mth.lerp(ig, 1.2F, (2.75F + 0.48F * (i % 3)) * Math.min(1.25F, this.visualScale)) * (1.0F + 0.16F * wp);
         float tilt = 0.06F + 0.05F * (i % 2);
         float ang = this.starRingSpinRad * 0.4F + i * 0.9F;
         Vector3f n = new Vector3f(Mth.cos(ang) * tilt, 1.0F, Mth.sin(ang) * tilt).normalize();
         int starRgb = blendRgb((i % 2 == 0) ? COL_CYAN : COL_GOLD, COL_CRIMSON, phase * 0.55F);
         starRgb = blendRgb(starRgb, COL_WHITE, wp * 0.55F + nuc * 0.25F);
         float dir = (i % 2 == 0) ? 1.0F : -1.0F;
         out.add(new StellarisReliefArray(
            new Vec3(base.x, base.y + floatH, base.z),
            n,
            ringR,
            this.starRingSpinRad * dir + i * 0.65F,
            -this.starRingSpinRad * 1.45F * dir - i * 0.42F,
            0.92F + 0.28F * wp,
            ig * redrawFade,
            (1.35F + 1.15F * wp + 0.45F * nuc) * gAlpha,
            starRgb,
            StellarisReliefArray.VARIANT_SEVEN_STAR_RING,
            ringOpacity
         ));
      }
   }

   @Override
   public boolean hasCustomGeometry() {
      return StellarisShaders.vacuumBubbleReady();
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
      List<StellarisVacuumBubbleRenderer.BubbleDesc> list = this.buildActiveBubble(frame.partialTick);
      if (list == null) {
         return false;
      }
      return StellarisVacuumBubbleRenderer.renderBubbles(frame, ctx, list, true) > 0;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      List<StellarisVacuumBubbleRenderer.BubbleDesc> list = this.buildActiveBubble(frame.partialTick);
      if (list == null) {
         return false;
      }
      return StellarisVacuumBubbleRenderer.renderBubbles(frame, ctx, list, false) > 0;
   }

   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      if (!StellarisShaders.vacuumDomainReady()) {
         return;
      }
      this.advanceContinuousClocks(frame.partialTick);
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.004F) {
         return;
      }

      // 每帧最多提交 2 座并发 SA 地表领域 Pass，避免极多人齐开撑爆全屏带宽
      int seq = StellarisManager.renderFrameSeq();
      if (seq != lastDomainFrameSeq) {
         lastDomainFrameSeq = seq;
         domainSubmittedThisFrame = 0;
      }
      if (domainSubmittedThisFrame >= MAX_DOMAIN_PASSES_PER_FRAME) {
         return;
      }
      domainSubmittedThisFrame++;

      float etchProg = smoothstep(0.0F, 22.0F, st);
      float etchRadius = Mth.lerp(1.0F - (float)Math.pow(1.0F - etchProg, 1.85), 1.5F, this.zoneRadius * 1.08F);
      float bRad = this.bubbleRadius(st);
      float bladePhase = StellarisPhaseState.bladePhase();
      float nuc = nucleationPulse(st);

      float etchAlpha = smoothstep(0.5F, 5.5F, st) * (1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START + 6.0F, SevenStarPattern.DEFAULT_DURATION, st));
      // 均衡极繁美学深蓝量子蓝图态：随真空泡扫过建立，柔和持稳，不喧宾夺主
      float blueprintStr = smoothstep(14.0F, 34.0F, st) * 0.92F;
      float refractStr = this.bubbleAlpha(st, 1.0F) * (0.86F + 0.14F * nuc);

      float redrawR = this.redrawRadius(st);
      float redrawFeather = Math.max(8.0F, this.zoneRadius * 0.28F);
      float redrawA = this.redrawAlpha(st);

      Vector3f centerRel = frame.rel(this.groundCenter);
      Vec3 lightWorld = st < 16.0F ? this.armillaryWorldPos(st) : this.zenithSingularity;
      Vector3f lightRel = frame.rel(lightWorld);
      float lightIntensity = (0.72F + 0.65F * nuc + 0.25F * smoothstep(14.0F, 36.0F, st)) * gAlpha;

      // 绝对世界坐标 mod 64，彻底杜绝远距离大坐标下的体素网格精度漂移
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

         // 光年测距从远端滚动收敛至该星确定性天文值（XX.XX ly）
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
      final float fRedrawR = redrawR;
      final float fRedrawF = redrawFeather;
      final float fRedrawA = redrawA;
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
            shader.safeGetUniform("RedrawMeta").set(fRedrawR, fRedrawF, fRedrawA, 0.0F);
         },
         programId -> {
            StellarisPipeline.uploadVec4Array(programId, "StarAnchorPos", posCopy);
            StellarisPipeline.uploadVec4Array(programId, "StarAnchorData", dataCopy);
         }
      ));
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

      // 2. A2 成核奇点向心虹吸高速流线粒子（11~17t）
      float nuc = nucleationPulse(st);
      if (nuc > 0.08F) {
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

      // 3. A2 真空相变泡切地锋线跃升虹彩余烬与碎钻（14~42t）
      if (st >= 14.0F && st <= 43.0F) {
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

      // 4. 七星星座锚点失重升空星光微尘（4~164t 轻盈点缀）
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
                  0.0F, 0.11F + 0.16F * wp, 0.0F,
                  this.zenithSingularity.x, this.zenithSingularity.y, this.zenithSingularity.z,
                  0.0F, 1.0F, 0.0F, 0.55F,
                  0.068F + 0.045F * wp, 0.35F,
                  (wp > 0.25F) ? COL_WHITE : ((i % 2 == 0) ? cPrimary : cAccent),
                  (1.65F + 1.8F * wp) * ig * gAlpha, 28,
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
         return;
      }
      float rateScale = SkyRenderBudget.current().particleRateScale();
      float phase = StellarisPhaseState.bladePhase();
      float redrawFade = 1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.TICK_REDRAW_START + 18.0F, st);
      int cCyan = blendRgb(COL_CYAN, COL_MAGENTA, phase * 0.65F);
      int cGold = blendRgb(COL_GOLD, COL_CRIMSON, phase * 0.50F);

      // 1. A1 施法者背后 → 升空浑天仪 3 股双螺旋星穹牵引丝带（0~22t）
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

      // 2. 七星地面浮雕环 → 天顶浑天仪星轨共振丝带（4~168t，随波次脉冲呼吸明暗）
      if (st >= 4.0F && redrawFade > 0.02F) {
         Vec3 topAnchor = this.armillaryWorldPos(st);
         int segSteps = rateScale < 0.65F ? 6 : 9;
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
            float alpha = (0.28F + 0.58F * wp) * ig * gAlpha * redrawFade;
            float width = 0.095F + 0.14F * wp;
            int rgb = (wp > 0.25F) ? COL_WHITE : ((i % 2 == 0) ? cCyan : cGold);
            ribbons.addCurvedRibbon(
               frame,
               base,
               topAnchor,
               ctrl,
               segSteps,
               width,
               rgb,
               1.65F + 2.35F * wp,
               alpha,
               (wp > 0.20F) ? StellarisRibbons.Style.FLOWING_PULSE : StellarisRibbons.Style.CELESTIAL_SIPHON,
               (this.seed01 + i * 0.137F) % 1.0F
            );
         }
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
      float redrawFade = 1.0F - smoothstep(SevenStarPattern.TICK_REDRAW_START, SevenStarPattern.TICK_REDRAW_START + 20.0F, st);

      // 1. 基准 1.0 防过曝自动曝光：保证 360° 星海、银边云洞与 6 波长真空泡层次清晰不糊白
      optics.enableAutoExposure(0.55F * gAlpha, 0.50F, 0.42F, 0.52F);
      optics.addBloomMultiplier(1.08F + 0.28F * nuc);

      // 2. 天顶奇点 / 升空浑天仪自发光径向体积光（God Rays）
      int godRgb = blendRgb(COL_CYAN, COL_MAGENTA, phase * 0.62F);
      godRgb = blendRgb(godRgb, COL_WHITE, nuc * 0.45F);
      Vec3 lightFocus = st < 16.0F ? this.armillaryWorldPos(st) : this.zenithSingularity;
      optics.addGodRaySource(frame, lightFocus, (0.36F + 0.34F * nuc) * gAlpha * redrawFade, 0.962F, godRgb);

      // 3. A2 成核奇点爆发水平变形星芒、克制色散与微幅 FOV 呼吸拉推
      if (nuc > 0.02F) {
         int streakRgb = blendRgb(COL_BLUE, COL_MAGENTA, phase * 0.55F);
         optics.addAnamorphicStreak(1.25F * nuc * gAlpha, 1.32F, streakRgb);
         optics.addAberration(0.24F * nuc * gAlpha);
      }
      if (st >= 11.5F && st <= 21.0F) {
         float pull = smoothstep(11.5F, 14.0F, st) * (1.0F - smoothstep(14.0F, 15.2F, st));
         float push = smoothstep(14.0F, 15.3F, st) * (1.0F - smoothstep(15.5F, 20.5F, st));
         optics.addFovKick((-0.038F * pull + 0.055F * push) * gAlpha);
         if (push > 0.05F) {
            optics.addZoomBlur(frame, this.groundCenter.add(0.0, 2.2, 0.0), 0.16F * push * gAlpha);
         }
      }

      // 4. 极夜压暗与暗靛暗角（克制留白，让 360° 星海穹顶与量子蓝图脱颖而出）
      float nightEnv = smoothstep(2.0F, 16.0F, st) * redrawFade * gAlpha;
      optics.addWorldDimming(0.16F * nightEnv);
      optics.addVignette(0x04071A, 0.22F * nightEnv);
   }

   @Override
   public float shake(FxFrame frame) {
      float st = this.storyTick(frame.partialTick);
      float gAlpha = this.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.01F) {
         return 0.0F;
      }
      // A1 天幕撕开首拍微震 + A2 真空相变泡成核破壳震感（克制不晕屏）
      float tearShake = (1.0F - smoothstep(0.0F, 7.5F, st)) * 0.24F;
      float burstShake = smoothstep(13.6F, 14.6F, st) * (1.0F - smoothstep(14.8F, 21.5F, st)) * 0.34F;
      return Math.max(tearShake, burstShake) * gAlpha;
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
