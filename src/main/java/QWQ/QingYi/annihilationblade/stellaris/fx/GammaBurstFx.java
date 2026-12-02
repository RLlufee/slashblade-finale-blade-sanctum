package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisCloudSuppression;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisReliefArray;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.pattern.GammaBurstPattern;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * SE 3「伽马霆爆（Gamma Thunderburst）」星穹客户端主特效编排器（Step 5.1 预警全貌 + Step 5.2~5.4 演进骨架）。
 * <p>
 * Step 5.1 完整交付：
 * <ul>
 *   <li><b>Stage 2e SKY 局部有机天顶星海裂口</b>（{@link CelestialNebulaDomePass}，同帧最多 2 座合批，自动调用 {@link StellarisCloudSuppression} 临时隐去原版方云）；</li>
 *   <li><b>高空 3 层错落反旋 3D 物理圆管浮雕轨道聚焦阵列</b>（直接复用 {@code RuneCache + ReliefPass} {@link StellarisReliefArray#VARIANT_ORBITAL_FOCUS}，逐段由冰青→天文星金→炽白点燃，低矮洞穴自动缩层贴顶防穿块）；</li>
 *   <li><b>共享 D24 双通道先导校准几何</b>（{@code st_gamma_precursor_{body,hdr}}：天顶激光标线、9~12t 白热先导能量弹、阵列中心 8 芒 {@code stGlint} 星芒、3 层圆锥凝结激波环与裂口克制伴生细星丝）；</li>
 *   <li><b>Stage 4 SCENE 3×3 轴吸附地表精密遥测</b>（{@code st_gamma_telemetry}，同帧最多 2 座合批：极夜暗底、蜂巢格、双反向收缩环与 72 刻度游标、四角斜切锁定括弧、雷达扇面、45° 连通电路与过孔、永远正向面向玩家的七段双行倒计时/功率读数，以及命中前 3t 提前亮起的 {@code stWorldRelight} 焦散预照亮）。</li>
 * </ul>
 * <p>
 * 后续 Step 5.2（三层分桶不透光实心主柱与热浪）、Step 5.3（{@code octLod} 体积天雷与翻卷电离尘浪）、
 * Step 5.4（无破坏延迟星渊炮坑、黑体熔裂纹与 {@code GAMMA_IMPACT} 光学终幕）将直接挂载到本类的预留钩子上，零重构。
 */
@OnlyIn(Dist.CLIENT)
public final class GammaBurstFx extends StellarisEffect {
   /** 同屏最大并发独立轨道炮阵列数（2 × 3 层 = 6 ≤ Relief MAX_ARRAYS 8，且对齐 Sky/Telemetry 合批槽位）。 */
   public static final int MAX_CONCURRENT = 2;

   private static final int COL_CYAN = 0x1DF5FF;
   private static final int COL_GOLD = 0xFFD27D;
   private static final int COL_VIOLET = 0x7C5CFF;
   private static final int COL_WHITE = 0xEFFBFF;

   private static int lastSkySubmitFrame = -1;
   private static int lastTeleSubmitFrame = -1;
   private static int lastActiveCount;
   private static int lastBatchedTeleCount;

   private static final List<GammaBurstFx> FRAME_SCRATCH = new ArrayList<>(4);
   private static final List<CelestialNebulaDomePass.RiftDesc> RIFT_SCRATCH = new ArrayList<>(MAX_CONCURRENT);
   private static final List<StellarisLightningRenderer.BoltDesc> BOLT_SCRATCH = new ArrayList<>(8);
   private static final float[] TELE_POS_RAD = new float[MAX_CONCURRENT * 4];
   private static final float[] TELE_PHASE = new float[MAX_CONCURRENT * 4];
   private static final float[] TELE_READOUT = new float[MAX_CONCURRENT * 4];
   private static final float[] TELE_FACING = new float[MAX_CONCURRENT * 4];
   private static final float[] TELE_BEAM = new float[MAX_CONCURRENT * 4];
   private static final float[] TELE_CRATER = new float[MAX_CONCURRENT * 4];
   private static int lastActiveBeamCount;
   private static float lastStepDownSample;
   private static int lastLightningBoltCount;
   private static int lastDustActiveCount;
   private static int lastCraterActiveCount;
   private static int lastPlumeActiveCount;
   private static int lastStep53DiagFrame = -1;

   private final GammaBurstPattern.CastSpec spec;
   private final GammaBurstPattern.Layout layout;
   private final GammaBurstPattern.SatelliteFilament[] filaments;
   private final GammaBurstPattern.LightningAnchor[] lightningAnchors;
   private final Vec3[] lightningGroundSnapped;
   private final float seed01;
   private final float stepDownDepth;
   private final GammaBeamMeshBuilder beamMeshBuilder = new GammaBeamMeshBuilder();

   /** 调试沙盒两幕自动续播：第 1 幕慢赏结束后自动派发实战节奏第 2 幕。 */
   @Nullable
   private final Runnable followUpShowcase;
   private boolean followUpSpawned;

   @Nullable
   private VertexBuffer precursorVbo;
   private int precursorVertexCount;
   private int precursorBuiltFrame = -1;

   @Nullable
   private VertexBuffer warpVbo;
   private int warpVertexCount;
   @Nullable
   private VertexBuffer coreVbo;
   private int coreVertexCount;
   @Nullable
   private VertexBuffer fxVbo;
   private int fxVertexCount;
   private int beamBuiltFrame = -1;
   private GammaBeamMeshBuilder.BeamState lastBeamState = GammaBeamMeshBuilder.BeamState.INACTIVE;
   private float lastWarpRadius = 2.5F;
   private final int[] vertScratch = new int[1];

   private boolean impactBurstEmitted;
   private boolean holdFrameTriggered;

   public GammaBurstFx(@Nullable ClientLevel level, GammaBurstPattern.CastSpec spec, @Nullable Runnable followUpShowcase) {
      super(Math.max(24, spec.totalTicks()));
      this.spec = spec;
      this.layout = GammaBurstPattern.computeLayout(spec);
      this.filaments = GammaBurstPattern.buildSatelliteFilaments(spec, this.layout, 12);
      this.lightningAnchors = GammaBurstPattern.buildLightningAnchors(spec, this.layout);
      this.seed01 = GammaBurstPattern.hash01(spec.seed(), 31);
      ClientLevel probeLevel = level != null ? level : Minecraft.getInstance().level;
      this.stepDownDepth = probeGroundStepDown(probeLevel, spec.groundPos(), spec.radius());
      this.lightningGroundSnapped = snapLightningAnchorsToGround(probeLevel, spec.groundPos(), this.lightningAnchors);
      lastStepDownSample = this.stepDownDepth;
      this.followUpShowcase = followUpShowcase;
   }

   /** 构造期一次性将每道 3D 体积闪电的底锚钉死到真实地形方块表面（斜坡/楼梯/屋顶零悬空，零每帧开销）。 */
   private static Vec3[] snapLightningAnchorsToGround(
      @Nullable ClientLevel level,
      Vec3 groundCenter,
      GammaBurstPattern.LightningAnchor[] anchors
   ) {
      Vec3[] snapped = new Vec3[anchors.length];
      for (int i = 0; i < anchors.length; i++) {
         Vec3 nom = anchors[i].bottomNominalWorld();
         if (level == null) {
            snapped[i] = nom;
            continue;
         }
         double topY = Math.min(level.getMaxBuildHeight() - 2.0, groundCenter.y + 7.5);
         double botY = Math.max(level.getMinBuildHeight() + 1.0, groundCenter.y - 9.5);
         BlockHitResult hit = level.clip(new ClipContext(
            new Vec3(nom.x, topY, nom.z),
            new Vec3(nom.x, botY, nom.z),
            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null
         ));
         if (hit.getType() == HitResult.Type.BLOCK) {
            double hitY = Math.max(groundCenter.y - 7.5, Math.min(groundCenter.y + 6.5, hit.getLocation().y));
            snapped[i] = new Vec3(nom.x, hitY, nom.z);
         } else {
            snapped[i] = nom;
         }
      }
      return snapped;
   }

   /** 网络事件工厂入口（注册至 {@code StellarisClientDispatcher}，{@code FxTypes.STELLARIS_GAMMA_BURST = 23}）。 */
   public static GammaBurstFx fromPacket(ClientLevel level, FxEventPacket packet) {
      enforceConcurrencyCap();
      GammaBurstPattern.CastSpec spec = GammaBurstPattern.unpack(packet);
      return new GammaBurstFx(level, spec, null);
   }

   /** 调试指令双幕验收场入口（{@code /stellaris debug test gamma_burst}）：第 1 幕慢赏 48t 预警 + 70t 贯地主柱 + 30t 余韵，第 2 幕自动续播 12t/18t/22t 实战原速。 */
   public static void spawnShowcase(ClientLevel level, Vec3 groundPos, double radius) {
      enforceConcurrencyCap();
      ShowcaseAnchor anchor = probeClientAnchor(level, groundPos);
      long baseSeed = System.nanoTime() ^ 0x6A33A0B057E11L;

      GammaBurstPattern.CastSpec slowSpec = new GammaBurstPattern.CastSpec(
         anchor.groundPos,
         (float)anchor.clearance,
         0.0F,
         (float)radius,
         1.0F,
         48, // 第 1 幕：2.4s 慢赏预警 + 3.5s 慢赏贯地主柱 + 4.0s 慢赏余韵（完整覆盖 Step 5.1 ~ 5.4 全程绕坑实机验收）
         70,
         80,
         anchor.skyOpen,
         !anchor.skyOpen && anchor.clearance < 14.0,
         true,
         baseSeed,
         -1
      );

      Runnable secondAct = () -> {
         ClientLevel current = Minecraft.getInstance().level;
         if (current == null) {
            return;
         }
         enforceConcurrencyCap();
         GammaBurstPattern.CastSpec combatSpec = new GammaBurstPattern.CastSpec(
            anchor.groundPos,
            (float)anchor.clearance,
            0.0F,
            (float)radius,
            1.0F,
            GammaBurstPattern.DEFAULT_WARNING_TICKS, // 第 2 幕：标准 12t 预警 + 18t 贯地 + 22t 余韵实战节奏
            GammaBurstPattern.DEFAULT_BEAM_TICKS,
            GammaBurstPattern.DEFAULT_AFTERMATH_TICKS,
            anchor.skyOpen,
            !anchor.skyOpen && anchor.clearance < 14.0,
            false,
            baseSeed ^ 0x51A7F00DCAFE1234L,
            -1
         );
         StellarisManager.add(new GammaBurstFx(current, combatSpec, null));
      };

      StellarisManager.add(new GammaBurstFx(level, slowSpec, secondAct));
   }

   /** 构造期一次性 8 方位地形落差探测，推导 stepDown 柱底延展深度，彻底杜绝斜坡/楼梯柱底悬空（零每帧开销）。 */
   private static float probeGroundStepDown(@Nullable ClientLevel level, Vec3 groundPos, float radius) {
      if (level == null) {
         return 4.5F;
      }
      double maxDrop = 1.6;
      double rInner = Math.max(1.2, radius * 0.44);
      double rOuter = Math.max(2.4, radius * 0.85);
      double minY = Math.max(level.getMinBuildHeight() + 1.0, groundPos.y - 11.0);
      for (int i = 0; i < 8; i++) {
         double ang = i * (Math.PI * 0.25);
         double probeR = (i % 2 == 0) ? rInner : rOuter;
         double px = groundPos.x + Math.cos(ang) * probeR;
         double pz = groundPos.z + Math.sin(ang) * probeR;
         BlockHitResult hit = level.clip(new ClipContext(
            new Vec3(px, groundPos.y + 1.8, pz),
            new Vec3(px, minY, pz),
            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null
         ));
         if (hit.getType() == HitResult.Type.BLOCK) {
            double drop = groundPos.y - hit.getLocation().y;
            if (drop > maxDrop && drop <= 8.5) {
               maxDrop = drop;
            }
         }
      }
      return (float)Math.max(3.2, Math.min(9.5, maxDrop + 1.5));
   }

   /** 若活跃轨道炮超过并发上限，令最旧那座平滑淡出退场，确保同屏 ≤ 2 座（6 层浮雕 ≤ 8 上限）。 */
   private static void enforceConcurrencyCap() {
      FRAME_SCRATCH.clear();
      StellarisManager.collectActive(GammaBurstFx.class, FRAME_SCRATCH);
      int nonCancelling = 0;
      GammaBurstFx oldest = null;
      for (GammaBurstFx fx : FRAME_SCRATCH) {
         if (!fx.isCancelling()) {
            nonCancelling++;
            if (oldest == null || fx.ageTicks() > oldest.ageTicks()) {
               oldest = fx;
            }
         }
      }
      if (nonCancelling >= MAX_CONCURRENT && oldest != null) {
         oldest.beginCancelFade(6);
      }
      FRAME_SCRATCH.clear();
   }

   /** 统计当前未进入退场淡出的活跃轨道炮数量，避免与 {@link #FRAME_SCRATCH} 复用冲突。 */
   private static int countNonCancellingActive() {
      List<GammaBurstFx> temp = new ArrayList<>(4);
      StellarisManager.collectActive(GammaBurstFx.class, temp);
      int count = 0;
      for (GammaBurstFx fx : temp) {
         if (!fx.isCancelling()) {
            count++;
         }
      }
      return count;
   }

   private static ShowcaseAnchor probeClientAnchor(ClientLevel level, Vec3 approxPos) {
      double minY = Math.max(level.getMinBuildHeight() + 1.0, approxPos.y - 32.0);
      BlockHitResult floorHit = level.clip(new ClipContext(
         approxPos.add(0.0, 2.0, 0.0),
         new Vec3(approxPos.x, minY, approxPos.z),
         ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null
      ));
      Vec3 ground = floorHit.getType() == HitResult.Type.BLOCK ? floorHit.getLocation() : approxPos;

      double maxY = Math.min(level.getMaxBuildHeight() - 2.0, ground.y + 72.0);
      BlockHitResult ceilHit = level.clip(new ClipContext(
         ground.add(0.0, 0.8, 0.0),
         new Vec3(ground.x, maxY, ground.z),
         ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null
      ));
      if (ceilHit.getType() == HitResult.Type.BLOCK) {
         double clearance = Math.max(2.6, ceilHit.getLocation().y - ground.y - 0.35);
         return new ShowcaseAnchor(ground, clearance, false);
      }
      if (level.dimensionType().hasCeiling()) {
         return new ShowcaseAnchor(ground, Math.max(6.0, Math.min(48.0, 124.0 - ground.y)), false);
      }
      double openClearance = Math.max(30.0, Math.min(54.0, level.getMaxBuildHeight() - 4.0 - ground.y));
      return new ShowcaseAnchor(ground, openClearance, true);
   }

   private record ShowcaseAnchor(Vec3 groundPos, double clearance, boolean skyOpen) {
   }

   public static int activeStrikeCount() {
      return lastActiveCount;
   }

   public static int activeBeamCount() {
      return lastActiveBeamCount;
   }

   public static float lastStepDownDepth() {
      return lastStepDownSample;
   }

   public static int lastLightningBoltCount() {
      return lastStep53DiagFrame == StellarisManager.renderFrameSeq() ? lastLightningBoltCount : 0;
   }

   public static int lastDustActiveCount() {
      return lastStep53DiagFrame == StellarisManager.renderFrameSeq() ? lastDustActiveCount : 0;
   }

   public static int lastCraterActiveCount() {
      return lastStep53DiagFrame == StellarisManager.renderFrameSeq() ? lastCraterActiveCount : 0;
   }

   public static int lastPlumeActiveCount() {
      return lastStep53DiagFrame == StellarisManager.renderFrameSeq() ? lastPlumeActiveCount : 0;
   }

   public static void resetDiagnostics() {
      lastActiveCount = 0;
      lastActiveBeamCount = 0;
      lastBatchedTeleCount = 0;
      lastLightningBoltCount = 0;
      lastDustActiveCount = 0;
      lastCraterActiveCount = 0;
      lastPlumeActiveCount = 0;
      lastStep53DiagFrame = -1;
   }

   public static int lastBatchedTelemetryCount() {
      return lastBatchedTeleCount;
   }

   @Override
   public Vec3 focus() {
      return this.spec.groundPos();
   }

   @Override
   public double cullDistance() {
      return 240.0;
   }

   @Override
   public void tick(ClientLevel level) {
      // 露天开裂期间持续请求隐去原版方云，确保天顶立体星海裂口 100% 纯净无方云穿插（已由实机决策确认）
      int beamEnd = this.spec.warningTicks() + this.spec.beamTicks();
      if (this.spec.skyOpen() && !this.isCancelling() && this.age < beamEnd + 6) {
         StellarisCloudSuppression.requestSuppress(4);
      }

      // 调试第 1 幕尾声自动衔接第 2 幕标准实战节奏
      if (this.followUpShowcase != null && !this.followUpSpawned && this.age >= this.lifetime - 4) {
         this.followUpSpawned = true;
         this.followUpShowcase.run();
      }
   }

   @Override
   public void tickFallback(ClientLevel level) {
      // FALLBACK 档或引擎熔断时的纯客户端轻量粒子保底（零服务端发包）
      Vec3 g = this.spec.groundPos();
      double rad = this.spec.radius();
      int warn = this.spec.warningTicks();
      int beamEnd = warn + this.spec.beamTicks();
      if (this.age < warn && (this.age % 2 == 0)) {
         float p = this.age / (float)Math.max(1, warn);
         double ringR = rad * (1.35 - 0.55 * p);
         for (int k = 0; k < 6; k++) {
            double a = (k / 6.0) * Math.PI * 2.0 + this.age * 0.25;
            level.addParticle(ParticleTypes.ELECTRIC_SPARK, g.x + Math.cos(a) * ringR, g.y + 0.3, g.z + Math.sin(a) * ringR, 0.0, 0.04, 0.0);
         }
         double topY = Math.min(28.0, this.layout.arrayRelY()[0]);
         for (int k = 1; k <= 4; k++) {
            level.addParticle(ParticleTypes.END_ROD, g.x, g.y + topY * (k * 0.25), g.z, 0.0, -0.05, 0.0);
         }
      } else if (this.age >= warn && this.age < beamEnd) {
         if (this.age == warn) {
            level.addParticle(ParticleTypes.FLASH, g.x, g.y + 1.0, g.z, 0.0, 0.0, 0.0);
         }
         double topY = Math.min(30.0, this.layout.beamTopRelY());
         for (int k = 0; k < 5; k++) {
            level.addParticle(ParticleTypes.END_ROD, g.x + (level.random.nextDouble() - 0.5) * 0.8, g.y + level.random.nextDouble() * topY, g.z + (level.random.nextDouble() - 0.5) * 0.8, 0.0, -0.25, 0.0);
         }
      } else if (this.age >= beamEnd && (this.age % 2 == 0)) {
         // FALLBACK 余韵冷却兜底：星渊微粒与上升冷却青烟
         double cr = rad * 0.55;
         for (int k = 0; k < 3; k++) {
            double a = level.random.nextDouble() * Math.PI * 2.0;
            double d = level.random.nextDouble() * cr;
            level.addParticle(ParticleTypes.PORTAL, g.x + Math.cos(a) * d, g.y + 0.15, g.z + Math.sin(a) * d, 0.0, 0.08, 0.0);
         }
         level.addParticle(ParticleTypes.LARGE_SMOKE, g.x + (level.random.nextDouble() - 0.5) * 1.4, g.y + 0.5 + level.random.nextDouble() * 3.0, g.z + (level.random.nextDouble() - 0.5) * 1.4, 0.0, 0.09, 0.0);
      }
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      Vec3 g = this.spec.groundPos();
      int warn = this.spec.warningTicks();
      int beamEnd = warn + this.spec.beamTicks();
      float r = this.spec.radius();

      if (this.age < warn) {
         float warnProg = this.age / (float)Math.max(1, warn);
         // 1. 地表向靶心引力吸聚的星穹校准棱晶碎钻（GRAVITY_PULL 物理加速向心汇聚）
         int groundSpawns = warnProg > 0.72F ? 5 : 2;
         for (int i = 0; i < groundSpawns; i++) {
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            double dist = r * (0.45 + level.random.nextDouble() * 0.95);
            double px = g.x + Math.cos(ang) * dist;
            double py = g.y + 0.15 + level.random.nextDouble() * 0.45;
            double pz = g.z + Math.sin(ang) * dist;
            float vx = (float)(-Math.cos(ang) * (0.06 + 0.12 * warnProg));
            float vy = 0.05F + level.random.nextFloat() * 0.10F;
            float vz = (float)(-Math.sin(ang) * (0.06 + 0.12 * warnProg));
            int rgb = (i % 3 == 0) ? COL_GOLD : COL_CYAN;
            particles.spawn(
               px, py, pz,
               vx, vy, vz,
               g.x, g.y + 0.65, g.z,
               0.0F, 1.0F, 0.0F,
               0.42F + 0.55F * warnProg,
               0.07F + level.random.nextFloat() * 0.06F, 0.35F,
               rgb, 1.45F + 0.65F * warnProg,
               10 + level.random.nextInt(8),
               StellarisParticles.Operator.GRAVITY_PULL,
               StellarisParticles.Shape.DIAMOND_CRYSTAL
            );
         }

         // 2. 高空 3D 浮雕聚焦阵列开普勒旋流聚拢的电离星尘（KEPLER_VORTEX 沿环旋降）
         int topLayer = 0;
         double arrY = g.y + this.layout.arrayRelY()[topLayer];
         double arrR = this.layout.arrayRadius()[topLayer];
         for (int i = 0; i < 3; i++) {
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            double px = g.x + Math.cos(ang) * arrR * (0.55 + 0.45 * level.random.nextDouble());
            double pz = g.z + Math.sin(ang) * arrR * (0.55 + 0.45 * level.random.nextDouble());
            particles.spawn(
               px, arrY + (level.random.nextDouble() - 0.5) * 1.4, pz,
               (float)((g.x - px) * 0.03), -0.18F - level.random.nextFloat() * 0.16F, (float)((g.z - pz) * 0.03),
               g.x, arrY - 1.5, g.z,
               0.0F, 1.0F, 0.0F,
               0.65F,
               0.08F + level.random.nextFloat() * 0.07F, 0.25F,
               (i == 0) ? COL_GOLD : COL_CYAN, 1.55F,
               12 + level.random.nextInt(8),
               StellarisParticles.Operator.KEPLER_VORTEX,
               StellarisParticles.Shape.STAR_CORE
            );
         }
      } else if (this.age >= warn && this.age < beamEnd) {
         float strikeR = r * Math.max(0.55F, Math.min(1.65F, this.spec.visualScale()));
         double coreR = strikeR * 0.44 * this.layout.ceilingScale();
         double maxH = Math.min(28.0, this.layout.beamTopRelY());

         if (!this.impactBurstEmitted) {
            // 贯地首帧爆发（Step 5.3 升级：三形态同步炸裂——速度流线 × 棱晶残片 × 贴地余烬）
            this.impactBurstEmitted = true;
            for (int i = 0; i < 64; i++) {
               double ang = (i / 64.0) * Math.PI * 2.0 + (level.random.nextDouble() - 0.5) * 0.14;
               double spd = 0.52 + level.random.nextDouble() * 0.85;
               particles.spawn(
                  g.x + Math.cos(ang) * 0.65, g.y + 0.35, g.z + Math.sin(ang) * 0.65,
                  (float)(Math.cos(ang) * spd), 0.16F + level.random.nextFloat() * 0.58F, (float)(Math.sin(ang) * spd),
                  g.x, g.y + 0.5, g.z,
                  0.0F, 1.0F, 0.0F,
                  0.0F,
                  0.11F + level.random.nextFloat() * 0.11F, 2.6F,
                  (i % 4 == 0) ? COL_WHITE : ((i % 3 == 0) ? COL_VIOLET : COL_CYAN),
                  2.95F,
                  12 + level.random.nextInt(12),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  StellarisParticles.Shape.VELOCITY_STREAK
               );
            }
            for (int i = 0; i < 32; i++) {
               double ang = level.random.nextDouble() * Math.PI * 2.0;
               double spd = 0.34 + level.random.nextDouble() * 0.55;
               particles.spawn(
                  g.x + Math.cos(ang) * coreR, g.y + 0.45, g.z + Math.sin(ang) * coreR,
                  (float)(Math.cos(ang) * spd), 0.25F + level.random.nextFloat() * 0.55F, (float)(Math.sin(ang) * spd),
                  g.x, g.y + 1.0, g.z,
                  0.0F, 1.0F, 0.0F,
                  0.0F,
                  0.12F + level.random.nextFloat() * 0.09F, 1.4F,
                  (i % 3 == 0) ? COL_GOLD : ((i % 2 == 0) ? COL_CYAN : COL_VIOLET),
                  2.55F,
                  16 + level.random.nextInt(14),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  StellarisParticles.Shape.DIAMOND_CRYSTAL
               );
            }
            for (int i = 0; i < 48; i++) {
               double ang = level.random.nextDouble() * Math.PI * 2.0;
               double dist = coreR * 0.75 + level.random.nextDouble() * strikeR * 0.85;
               double spd = 0.22 + level.random.nextDouble() * 0.42;
               particles.spawn(
                  g.x + Math.cos(ang) * dist, g.y + 0.14, g.z + Math.sin(ang) * dist,
                  (float)(Math.cos(ang) * spd), 0.04F + level.random.nextFloat() * 0.14F, (float)(Math.sin(ang) * spd),
                  g.x, g.y + 0.2, g.z,
                  0.0F, 1.0F, 0.0F,
                  0.0F,
                  0.13F + level.random.nextFloat() * 0.10F, 0.4F,
                  (i % 3 == 0) ? COL_GOLD : COL_CYAN,
                  2.35F,
                  18 + level.random.nextInt(16),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  StellarisParticles.Shape.GROUND_EMBER
               );
            }
         }

         // 1. 沿实心主柱热边界层高速螺旋卷升的电离星屑与速度流线
         for (int i = 0; i < 6; i++) {
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            double spawnR = coreR * (1.05 + level.random.nextDouble() * 0.70);
            double py = g.y + 0.3 + level.random.nextDouble() * maxH * 0.72;
            particles.spawn(
               g.x + Math.cos(ang) * spawnR, py, g.z + Math.sin(ang) * spawnR,
               (float)(Math.cos(ang) * 0.14), 0.32F + level.random.nextFloat() * 0.48F, (float)(Math.sin(ang) * 0.14),
               g.x, py + 4.5, g.z,
               0.0F, 1.0F, 0.0F,
               0.62F,
               0.08F + level.random.nextFloat() * 0.07F, 2.0F,
               (i == 0) ? COL_WHITE : ((i == 1) ? COL_GOLD : ((i % 2 == 0) ? COL_CYAN : COL_VIOLET)),
               2.25F,
               10 + level.random.nextInt(8),
               StellarisParticles.Operator.KEPLER_VORTEX,
               (i % 3 == 0) ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
         // 2. 随翻卷电离尘浪外推的贴地炽热余烬与尘顶电影六边形散景光斑
         float dustProg = clamp01((this.age - warn) / (float)Math.max(8, this.spec.beamTicks() + 12));
         double dustFrontR = strikeR * (0.65 + 1.45 * (1.0 - Math.pow(1.0 - dustProg, 2.2)));
         for (int i = 0; i < 5; i++) {
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            double spd = 0.24 + level.random.nextDouble() * 0.38;
            particles.spawn(
               g.x + Math.cos(ang) * dustFrontR * 0.88, g.y + 0.18 + level.random.nextDouble() * 0.35, g.z + Math.sin(ang) * dustFrontR * 0.88,
               (float)(Math.cos(ang) * spd), 0.06F + level.random.nextFloat() * 0.18F, (float)(Math.sin(ang) * spd),
               g.x, g.y + 0.4, g.z,
               0.0F, 1.0F, 0.0F,
               0.0F,
               0.11F + level.random.nextFloat() * 0.09F, 0.5F,
               (i % 3 == 0) ? COL_GOLD : ((i % 2 == 0) ? COL_CYAN : COL_VIOLET),
               2.15F,
               12 + level.random.nextInt(12),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               (i == 0) ? StellarisParticles.Shape.HEX_BOKEH : StellarisParticles.Shape.GROUND_EMBER
            );
         }
         // 3. 3D 体积闪电真实落点处激溅高压棱晶电弧火花
         if (this.lightningGroundSnapped.length > 0) {
            for (int k = 0; k < 2; k++) {
               Vec3 lp = this.lightningGroundSnapped[level.random.nextInt(this.lightningGroundSnapped.length)];
               for (int j = 0; j < 3; j++) {
                  double ang = level.random.nextDouble() * Math.PI * 2.0;
                  double spd = 0.24 + level.random.nextDouble() * 0.46;
                  particles.spawn(
                     lp.x, lp.y + 0.16, lp.z,
                     (float)(Math.cos(ang) * spd), 0.18F + level.random.nextFloat() * 0.42F, (float)(Math.sin(ang) * spd),
                     lp.x, lp.y + 0.6, lp.z,
                     0.0F, 1.0F, 0.0F,
                     0.0F,
                     0.09F + level.random.nextFloat() * 0.07F, 2.2F,
                     (j == 0) ? COL_WHITE : ((j == 1) ? COL_CYAN : COL_VIOLET),
                     2.80F,
                     8 + level.random.nextInt(8),
                     StellarisParticles.Operator.ZERO_G_DRIFT,
                     (j == 0) ? StellarisParticles.Shape.VELOCITY_STREAK : StellarisParticles.Shape.DIAMOND_CRYSTAL
                  );
               }
            }
         }
      } else if (this.age >= beamEnd && this.age < this.lifetime - 4) {
         // 余韵期：星渊炮坑微粒、黑体冷却余烬与沿高空残云柱上升的零重力焦外光斑
         float strikeR = r * Math.max(0.55F, Math.min(1.65F, this.spec.visualScale()));
         float afterProg = clamp01((this.age - beamEnd) / (float)Math.max(1, this.spec.aftermathTicks()));
         int count = afterProg < 0.55F ? 4 : 2;
         for (int i = 0; i < count; i++) {
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            boolean fromCrater = (i == 0);
            double dist = fromCrater ? (strikeR * level.random.nextDouble() * 0.52) : (strikeR * (0.45 + level.random.nextDouble() * 1.35));
            double py = g.y + (fromCrater ? (0.12 + level.random.nextDouble() * 0.45) : (0.18 + level.random.nextDouble() * (1.2 + afterProg * 4.5)));
            int col = fromCrater
               ? ((this.age % 2 == 0) ? COL_CYAN : COL_VIOLET)
               : ((afterProg > 0.45F && i % 2 == 0) ? 0xFF6832 : ((i == 1) ? COL_GOLD : COL_VIOLET));
            particles.spawn(
               g.x + Math.cos(ang) * dist, py, g.z + Math.sin(ang) * dist,
               (float)(Math.cos(ang) * 0.03), 0.06F + level.random.nextFloat() * 0.14F, (float)(Math.sin(ang) * 0.03),
               g.x, g.y + 5.0, g.z,
               0.0F, 1.0F, 0.0F,
               0.0F,
               0.085F + level.random.nextFloat() * 0.065F, 0.22F,
               col,
               1.75F * (1.0F - afterProg * 0.55F),
               16 + level.random.nextInt(14),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               fromCrater ? StellarisParticles.Shape.STAR_CORE : ((i == 1) ? StellarisParticles.Shape.HEX_BOKEH : StellarisParticles.Shape.GROUND_EMBER)
            );
         }
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, StellarisRibbons ribbons) {
      float t = this.age(frame.partialTick);
      float warn = this.spec.warningTicks();
      float beamEnd = warn + this.spec.beamTicks();
      float cancel = this.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F) {
         return;
      }
      Vec3 g = this.spec.groundPos();

      // 1. 预警临爆（最后 25% 预警期）：从最下层聚焦环外缘向中心炮口拉出 3 道纤细高速聚能弧丝
      if (t < warn) {
         float warnProg = clamp01(t / Math.max(1.0F, warn));
         float surge = smoothstep(0.62F, 1.0F, warnProg);
         if (surge <= 0.01F) {
            return;
         }
         int bottomIdx = this.layout.arrayLayerCount() - 1;
         double hubY = g.y + this.layout.arrayRelY()[bottomIdx];
         double ringR = this.layout.arrayRadius()[bottomIdx] * 0.92;
         float alpha = surge * cancel;
         Vec3 hubCenter = new Vec3(g.x, hubY - 0.1, g.z);
         for (int i = 0; i < 3; i++) {
            double baseAng = frame.time * 3.8 + i * (Math.PI * 2.0 / 3.0) + this.seed01 * 6.28318;
            Vec3 p0 = new Vec3(g.x + Math.cos(baseAng) * ringR, hubY + 0.5, g.z + Math.sin(baseAng) * ringR);
            Vec3 ctrlOffset = new Vec3(
               Math.cos(baseAng + 0.85) * ringR * 0.35,
               -0.55 * this.layout.ceilingScale(),
               Math.sin(baseAng + 0.85) * ringR * 0.35
            );
            int col = (i == 0) ? COL_GOLD : COL_CYAN;
            ribbons.addCurvedRibbon(
               frame, p0, hubCenter, ctrlOffset,
               8,
               0.072F * this.layout.ceilingScale(),
               col,
               2.15F * alpha,
               0.92F * alpha,
               StellarisRibbons.Style.CELESTIAL_SIPHON,
               (this.seed01 + i * 0.31F) % 1.0F
            );
         }
         return;
      }

      // 2. Step 5.3 贯地期：柱周高速跃迁高压电弧（Style.LIGHTNING_FILAMENT），连接 3D 浮雕环 / 主柱 / 条码壳 / 地表雷击点！
      if (t <= beamEnd + 2.0F) {
         float env = smoothstep(0.0F, 1.2F, t - warn) * (1.0F - smoothstep(beamEnd - 2.0F, beamEnd + 2.0F, t)) * cancel;
         if (env <= 0.01F) {
            return;
         }
         int arcStep = (int)Math.floor(frame.time * 9.5F);
         float strikeR = this.spec.radius() * Math.max(0.55F, Math.min(1.65F, this.spec.visualScale()));
         double coreR = Math.max(0.6, strikeR * 0.42 * this.layout.ceilingScale());
         int bottomLayer = this.layout.arrayLayerCount() - 1;
         double botRingY = g.y + this.layout.arrayRelY()[bottomLayer];
         double botRingR = this.layout.arrayRadius()[bottomLayer] * 0.82;

         // (a) 3 道上段浮雕环 ↔ 实心主柱跃迁高压电弧
         for (int i = 0; i < 3; i++) {
            float h0 = GammaBurstPattern.hash01(this.spec.seed() + arcStep * 131L, 2100 + i * 17);
            float h1 = GammaBurstPattern.hash01(this.spec.seed() + arcStep * 131L, 2107 + i * 17);
            double ang0 = h0 * Math.PI * 2.0;
            double ang1 = ang0 + (h1 - 0.5) * 1.1;
            Vec3 p0 = new Vec3(g.x + Math.cos(ang0) * botRingR, botRingY, g.z + Math.sin(ang0) * botRingR);
            Vec3 p1 = new Vec3(
               g.x + Math.cos(ang1) * coreR * 1.12,
               botRingY - (2.2 + h1 * 4.5) * this.layout.ceilingScale(),
               g.z + Math.sin(ang1) * coreR * 1.12
            );
            Vec3 ctrl = new Vec3(Math.cos(ang0 + 0.4) * 1.25, -0.85 * this.layout.ceilingScale(), Math.sin(ang0 + 0.4) * 1.25);
            ribbons.addCurvedRibbon(
               frame, p0, p1, ctrl,
               7, 0.088F * this.layout.ceilingScale(),
               (i == 0) ? COL_WHITE : COL_CYAN,
               3.8F * env, 0.94F * env,
               StellarisRibbons.Style.LIGHTNING_FILAMENT, h0
            );
         }

         // (b) 3 道中段绕柱条码壳 ↔ 螺旋带切向高压跃迁弧
         double topBeamY = Math.min(22.0, this.layout.beamTopRelY() * 0.78);
         for (int i = 0; i < 3; i++) {
            float h0 = GammaBurstPattern.hash01(this.spec.seed() + arcStep * 197L, 2200 + i * 23);
            float h1 = GammaBurstPattern.hash01(this.spec.seed() + arcStep * 197L, 2211 + i * 23);
            double ang0 = h0 * Math.PI * 2.0;
            double ang1 = ang0 + (0.65 + h1 * 0.75) * ((i % 2 == 0) ? 1.0 : -1.0);
            double y0 = g.y + 1.2 + topBeamY * (0.18 + i * 0.25 + h0 * 0.12);
            double y1 = y0 + (h1 - 0.5) * 2.6 * this.layout.ceilingScale();
            double r0 = coreR * (1.28 + h0 * 0.45);
            double r1 = coreR * (1.42 + h1 * 0.52);
            Vec3 p0 = new Vec3(g.x + Math.cos(ang0) * r0, y0, g.z + Math.sin(ang0) * r0);
            Vec3 p1 = new Vec3(g.x + Math.cos(ang1) * r1, y1, g.z + Math.sin(ang1) * r1);
            double midA = 0.5 * (ang0 + ang1);
            Vec3 ctrl = new Vec3(Math.cos(midA) * coreR * 0.65, (h0 - 0.5) * 1.1, Math.sin(midA) * coreR * 0.65);
            ribbons.addCurvedRibbon(
               frame, p0, p1, ctrl,
               6, 0.076F * this.layout.ceilingScale(),
               (i == 1) ? COL_VIOLET : COL_CYAN,
               3.4F * env, 0.88F * env,
               StellarisRibbons.Style.LIGHTNING_FILAMENT, h1
            );
         }

         // (c) 2~3 道贴地爬行电弧（自 3D 体积闪电落点爬向遥测外环，增强地表电离击穿临场感）
         int crawlCount = Math.min(3, this.lightningGroundSnapped.length);
         for (int i = 0; i < crawlCount; i++) {
            int idx = (i + arcStep) % this.lightningGroundSnapped.length;
            Vec3 start = this.lightningGroundSnapped[idx].add(0.0, 0.18, 0.0);
            float h0 = GammaBurstPattern.hash01(this.spec.seed() + arcStep * 251L, 2300 + i * 19);
            double outAng = Math.atan2(start.z - g.z, start.x - g.x) + (h0 - 0.5) * 0.95;
            double outDist = strikeR * (1.25 + 0.55 * h0);
            Vec3 end = new Vec3(g.x + Math.cos(outAng) * outDist, start.y + 0.12, g.z + Math.sin(outAng) * outDist);
            Vec3 ctrl = new Vec3((h0 - 0.5) * 0.8, 0.65 * this.layout.ceilingScale(), (0.5 - h0) * 0.8);
            ribbons.addCurvedRibbon(
               frame, start, end, ctrl,
               6, 0.072F * this.layout.ceilingScale(),
               (i == 0) ? COL_WHITE : COL_VIOLET,
               3.2F * env, 0.86F * env,
               StellarisRibbons.Style.LIGHTNING_FILAMENT, h0
            );
         }
      }
   }

   @Override
   public void collectReliefArrays(FxFrame frame, StellarisQuality.Spec quality, List<StellarisReliefArray> out) {
      float t = this.age(frame.partialTick);
      float warn = this.spec.warningTicks();
      float beamEnd = warn + this.spec.beamTicks();
      float total = this.spec.totalTicks();
      float cancel = this.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F) {
         return;
      }
      // 若处于平滑淡出期且当前已有满额活跃轨道炮，主动让出 3D 浮雕槽位给新发射批次
      if (this.isCancelling() && countNonCancellingActive() >= MAX_CONCURRENT) {
         return;
      }

      float warnProg = clamp01(t / Math.max(1.0F, warn));
      float surge = smoothstep(0.68F, 1.0F, warnProg);
      float afterProg = t > beamEnd ? clamp01((t - beamEnd) / Math.max(1.0F, total - beamEnd)) : 0.0F;
      float fadeOut = 1.0F - smoothstep(0.18F, 0.92F, afterProg);
      float opacity = smoothstep(0.0F, 0.14F, warnProg) * fadeOut * cancel;
      if (opacity <= 0.003F) {
         return;
      }

      float phase = StellarisPhaseState.bladePhase();
      Vec3 g = this.spec.groundPos();
      int layers = this.layout.arrayLayerCount();

      // 连续速度积分相位：预警期随倒计时逐渐提速，贯地期全速运转，余韵期缓慢降速停摆
      float spinClock = frame.time * (0.95F + 0.75F * warnProg) + this.seed01 * 6.28318F;

      for (int layer = 0; layer < layers; layer++) {
         // 3 层自上而下依次错峰点燃：顶层 0.00 → 中层 0.14 → 底层 0.28，极富天基武器逐级解锁仪式感
         float layerDelay = layer * 0.14F;
         float reveal = clamp01((warnProg - layerDelay) / Math.max(0.22F, 0.68F - layerDelay));
         if (reveal <= 0.005F) {
            continue;
         }

         // 底层聚焦环临近发射时向落点轻微垂降蓄能（1.6m × ceilingScale）
         float dropOffset = (layer == layers - 1)
            ? (smoothstep(0.60F, 1.0F, warnProg) * (1.0F - afterProg) * 1.55F * this.layout.ceilingScale())
            : 0.0F;
         Vec3 center = new Vec3(g.x, g.y + this.layout.arrayRelY()[layer] - dropOffset, g.z);

         // 反旋排布：层 0 正旋、层 1 逆旋、层 2 高速正旋；内星阵永远与外环反旋
         float dir = (layer % 2 == 0) ? 1.0F : -1.0F;
         float speedMult = 1.0F + layer * 0.42F;
         float outerSpin = spinClock * dir * speedMult;
         float innerSpin = -spinClock * dir * (speedMult * 1.55F);

         // 三层渐进色温：顶层切伦科夫冰青 → 中层天文星金校准 → 底层冰青→星金→白热（同步响应 BladePhase）
         int rgb;
         if (layer == 0) {
            rgb = lerpRgb(COL_CYAN, COL_VIOLET, phase * 0.55F);
         } else if (layer == 1) {
            rgb = lerpRgb(COL_GOLD, 0xFF9442, phase * 0.45F);
         } else {
            int baseLow = lerpRgb(COL_CYAN, COL_GOLD, smoothstep(0.35F, 0.85F, warnProg));
            rgb = lerpRgb(baseLow, COL_WHITE, surge * 0.65F);
         }

         float intensity = (1.15F + 0.55F * surge + (t >= warn && t < beamEnd ? 0.55F : 0.0F))
            * (1.0F - afterProg * 0.45F);

         // 轻微动态倾角（< 3.5°）让仰视时 3D 物理圆管的金属受光层次更立体
         float tiltAmt = 0.045F * (layer == 1 ? -1.0F : 1.0F);
         Vector3f normal = new Vector3f(
            (float)Math.cos(this.seed01 * 6.28 + layer * 2.1) * tiltAmt,
            1.0F,
            (float)Math.sin(this.seed01 * 6.28 + layer * 2.1) * tiltAmt
         ).normalize();

         out.add(new StellarisReliefArray(
            center,
            normal,
            this.layout.arrayRadius()[layer],
            outerSpin,
            innerSpin,
            this.layout.arrayTubeScale()[layer],
            reveal,
            intensity,
            rgb,
            StellarisReliefArray.VARIANT_ORBITAL_FOCUS,
            opacity
         ));
      }
   }

   @Override
   public float skyBudgetWeight() {
      return this.spec.skyOpen() ? 0.45F : 0.0F;
   }

   @Override
   public void collectSkyRequests(FxFrame frame, StellarisQuality.Spec quality, QWQ.QingYi.annihilationblade.stellaris.engine.StellarisSkyRequest out) {
      int frameSeq = StellarisManager.renderFrameSeq();
      if (lastSkySubmitFrame == frameSeq) {
         return;
      }
      lastSkySubmitFrame = frameSeq;
      FRAME_SCRATCH.clear();
      StellarisManager.collectActive(GammaBurstFx.class, FRAME_SCRATCH);
      FRAME_SCRATCH.sort((a, b) -> Boolean.compare(a.isCancelling(), b.isCancelling()));
      lastActiveCount = FRAME_SCRATCH.size();
      for (GammaBurstFx fx : FRAME_SCRATCH) {
         if (!fx.spec.skyOpen()) {
            continue;
         }
         CelestialNebulaDomePass.RiftDesc rift = fx.buildRiftDesc(frame);
         if (rift != null) {
            out.addRift(rift);
         }
      }
      FRAME_SCRATCH.clear();
   }

   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      int frameSeq = StellarisManager.renderFrameSeq();

      // 同帧去重：由首个活跃 GammaBurstFx 一次性合批提交 Stage 4 SCENE 地表 3×3 轴吸附精密遥测
      if (lastTeleSubmitFrame != frameSeq && StellarisShaders.gammaTelemetryReady()) {
         lastTeleSubmitFrame = frameSeq;
         FRAME_SCRATCH.clear();
         StellarisManager.collectActive(GammaBurstFx.class, FRAME_SCRATCH);
         FRAME_SCRATCH.sort((a, b) -> Boolean.compare(a.isCancelling(), b.isCancelling()));
         lastActiveCount = FRAME_SCRATCH.size();
         StellarisPass telePass = buildBatchedTelemetryPass(frame, FRAME_SCRATCH);
         if (telePass != null) {
            out.add(telePass);
         }
      }
      FRAME_SCRATCH.clear();
      RIFT_SCRATCH.clear();
   }

   @Nullable
   private CelestialNebulaDomePass.RiftDesc buildRiftDesc(FxFrame frame) {
      float t = this.age(frame.partialTick);
      float warn = this.spec.warningTicks();
      float beamEnd = warn + this.spec.beamTicks();
      float total = this.spec.totalTicks();
      float cancel = this.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F) {
         return null;
      }

      // 0~10t 骤然撕开满半径，贯地期维持炽烈满开，30~50t 缓缓缝合闭合
      float openProg;
      float fadeClosure = 0.0F;
      float alpha;
      if (t < warn) {
         openProg = clamp01(t / Math.max(3.0F, warn * 0.78F));
         alpha = smoothstep(0.0F, 0.12F, openProg) * cancel;
      } else if (t < beamEnd) {
         openProg = 1.0F;
         alpha = cancel;
      } else {
         fadeClosure = clamp01((t - beamEnd) / Math.max(1.0F, total - beamEnd));
         openProg = Math.max(0.08F, 1.0F - smoothstep(0.10F, 0.96F, fadeClosure) * 0.92F);
         alpha = (1.0F - smoothstep(0.45F, 1.0F, fadeClosure)) * cancel;
      }
      if (alpha <= 0.002F) {
         return null;
      }

      float warnProg = clamp01(t / Math.max(1.0F, warn));
      float surge = (t < warn)
         ? smoothstep(0.60F, 1.0F, warnProg)
         : (t < beamEnd ? (0.85F - 0.25F * clamp01((t - warn) / Math.max(1.0F, this.spec.beamTicks()))) : (1.0F - fadeClosure) * 0.35F);

      Vec3 g = this.spec.groundPos();
      // 确保哪怕玩家低空悬浮，天顶星海裂口也稳悬于合理天穹高度
      double riftY = Math.max(g.y + this.layout.skyRiftRelY(), frame.camera.y + 34.0);
      Vec3 skyCenter = new Vec3(g.x, riftY, g.z);
      return new CelestialNebulaDomePass.RiftDesc(
         skyCenter,
         this.layout.skyRiftRadius(),
         openProg,
         surge,
         alpha,
         this.seed01,
         26.0F,
         118.0F,
         fadeClosure
      );
   }

   @Nullable
   private static StellarisPass buildBatchedTelemetryPass(FxFrame frame, List<GammaBurstFx> list) {
      Arrays.fill(TELE_POS_RAD, 0.0F);
      Arrays.fill(TELE_PHASE, 0.0F);
      Arrays.fill(TELE_READOUT, 0.0F);
      Arrays.fill(TELE_FACING, 0.0F);
      Arrays.fill(TELE_BEAM, 0.0F);
      Arrays.fill(TELE_CRATER, 0.0F);

      int count = 0;
      int activeBeams = 0;
      for (int i = 0; i < list.size() && count < MAX_CONCURRENT; i++) {
         GammaBurstFx fx = list.get(i);
         float t = fx.age(frame.partialTick);
         float warn = fx.spec.warningTicks();
         float beamEnd = warn + fx.spec.beamTicks();
         float total = fx.spec.totalTicks();
         float cancel = fx.cancelAlpha(frame.partialTick);
         if (cancel <= 0.002F) {
            continue;
         }

         float warnProg = clamp01(t / Math.max(1.0F, warn));
         float beamActive = (t >= warn && t < beamEnd) ? 1.0F : 0.0F;
         float afterFade = t >= beamEnd ? clamp01((t - beamEnd) / Math.max(1.0F, total - beamEnd)) : 0.0F;
         // 维持总 Alpha 直至余韵末段，让非 Voronoi 黑体冷却熔裂纹完整走完冰青→电紫→暗绯红熄灭曲线
         float alpha = smoothstep(0.0F, 0.10F, warnProg) * (1.0F - smoothstep(0.84F, 1.0F, afterFade)) * cancel;
         if (alpha <= 0.002F) {
            continue;
         }

         // 实时倒计时（秒）与相对轨道炮输出功率（12.40 → 99.99）
         float remainTicks = Math.max(0.0F, warn - t);
         float countdownSec = remainTicks * 0.05F;
         float powerPct = (t < warn)
            ? (12.40F + 87.59F * (warnProg * warnProg))
            : (t < beamEnd ? 99.99F : Math.max(0.0F, 99.99F * (1.0F - afterFade * 1.15F)));

         // 命中前 3 tick（9~12t，或慢赏模式最后 25%）提前点亮 stWorldRelight 地表焦散预照亮环！
         float prelightStart = fx.spec.showcaseSlow() ? (warn * 0.72F) : Math.max(0.0F, warn - 3.5F);
         float prelight;
         if (t < warn) {
            prelight = smoothstep(prelightStart, warn, t);
         } else if (t < beamEnd) {
            prelight = 1.25F;
         } else {
            prelight = (1.0F - afterFade) * 0.65F;
         }

         float critPulse = (t < warn)
            ? smoothstep(prelightStart, warn, t)
            : (t < beamEnd ? 0.90F : 0.0F);

         Vec3 g = fx.spec.groundPos();
         Vector3f rel = frame.rel(g);
         double camDist = g.distanceTo(frame.camera);
         GammaBeamMeshBuilder.BeamState bs = GammaBeamMeshBuilder.evaluateState(
            fx.spec, fx.layout, fx.stepDownDepth, t, frame.time, fx.seed01, cancel, camDist
         );
         if (bs.active()) {
            activeBeams++;
         }

         // 计算从落点指向相机的水平单位前向向量，令七段数码管永远正面朝向玩家
         double dx = frame.camera.x - g.x;
         double dz = frame.camera.z - g.z;
         double len = Math.hypot(dx, dz);
         float fwdX = len > 1.0E-4 ? (float)(dx / len) : 0.0F;
         float fwdZ = len > 1.0E-4 ? (float)(dz / len) : 1.0F;

         int o = count * 4;
         TELE_POS_RAD[o]     = rel.x;
         TELE_POS_RAD[o + 1] = rel.y;
         TELE_POS_RAD[o + 2] = rel.z;
         TELE_POS_RAD[o + 3] = fx.spec.radius() * Math.max(0.55F, Math.min(1.65F, fx.spec.visualScale()));

         TELE_PHASE[o]     = warnProg;
         TELE_PHASE[o + 1] = beamActive;
         TELE_PHASE[o + 2] = afterFade;
         TELE_PHASE[o + 3] = alpha;

         TELE_READOUT[o]     = countdownSec;
         TELE_READOUT[o + 1] = powerPct;
         TELE_READOUT[o + 2] = prelight;
         TELE_READOUT[o + 3] = fx.seed01;

         TELE_FACING[o]     = fwdX;
         TELE_FACING[o + 1] = fwdZ;
         TELE_FACING[o + 2] = critPulse;
         TELE_FACING[o + 3] = Math.max(10.0F, fx.spec.radius() * 2.2F);

         TELE_BEAM[o]     = bs.active() ? bs.beamEnv() : 0.0F;
         TELE_BEAM[o + 1] = bs.active() ? bs.topRelY() : fx.layout.beamTopRelY();
         TELE_BEAM[o + 2] = bs.active() ? bs.coreRadius() : 2.0F;
         TELE_BEAM[o + 3] = bs.active() ? bs.dimStrength() : 0.0F;

         // Step 5.4：非 Voronoi 黑体冷却熔裂纹参数（与星渊炮坑开口同源对齐）
         float crackReveal = (t >= warn) ? smoothstep(0.0F, 3.6F, t - warn) : 0.0F;
         float coolingProg = (t >= beamEnd) ? clamp01((t - beamEnd) / Math.max(1.0F, total - beamEnd)) : 0.0F;
         float craterOpenScale = (t >= warn)
            ? smoothstep(0.0F, 2.8F, t - warn) * (1.0F - smoothstep(0.58F, 0.98F, coolingProg))
            : 0.0F;
         float mouthNorm = 0.56F * Math.max(0.65F, fx.layout.ceilingScale()) * craterOpenScale;
         float crackAlpha = (t >= warn - 0.1F)
            ? smoothstep(-0.1F, 1.4F, t - warn) * (1.0F - smoothstep(0.84F, 1.0F, coolingProg)) * cancel
            : 0.0F;
         TELE_CRATER[o]     = crackReveal;
         TELE_CRATER[o + 1] = coolingProg;
         TELE_CRATER[o + 2] = mouthNorm;
         TELE_CRATER[o + 3] = crackAlpha;
         count++;
      }

      lastBatchedTeleCount = count;
      lastActiveBeamCount = activeBeams;
      if (count <= 0) {
         return null;
      }

      final int finalCount = count;
      final float phase = StellarisPhaseState.bladePhase();
      final float[] posCopy = Arrays.copyOf(TELE_POS_RAD, TELE_POS_RAD.length);
      final float[] phaseCopy = Arrays.copyOf(TELE_PHASE, TELE_PHASE.length);
      final float[] readCopy = Arrays.copyOf(TELE_READOUT, TELE_READOUT.length);
      final float[] faceCopy = Arrays.copyOf(TELE_FACING, TELE_FACING.length);
      final float[] beamCopy = Arrays.copyOf(TELE_BEAM, TELE_BEAM.length);
      final float[] craterCopy = Arrays.copyOf(TELE_CRATER, TELE_CRATER.length);

      return StellarisPass.scene(
         () -> StellarisShaders.gammaTelemetry,
         shader -> shader.safeGetUniform("TeleMeta").set((float)finalCount, phase, 0.0F, 0.0F),
         programId -> {
            StellarisPipeline.uploadVec4Array(programId, "StrikePosRad", posCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikePhase", phaseCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikeReadout", readCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikeFacing", faceCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikeBeam", beamCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikeCrater", craterCopy);
         }
      );
   }

   /** 同帧一次构筑 Step 5.2 三桶动态 VBO（Bucket 0 热浪 / Bucket 1 实心柱 / Bucket 2 螺旋条码蓝图）。 */
   private void ensureBeamMeshesBuilt(FxFrame frame) {
      int frameSeq = StellarisManager.renderFrameSeq();
      if (this.beamBuiltFrame == frameSeq) {
         return;
      }
      this.beamBuiltFrame = frameSeq;

      float t = this.age(frame.partialTick);
      float cancel = this.cancelAlpha(frame.partialTick);
      double camDist = this.spec.groundPos().distanceTo(frame.camera);
      this.lastBeamState = GammaBeamMeshBuilder.evaluateState(
         this.spec, this.layout, this.stepDownDepth, t, frame.time, this.seed01, cancel, camDist
      );
      if (!this.lastBeamState.active()) {
         this.coreVertexCount = 0;
         this.fxVertexCount = 0;
         // Step 5.4 余韵高空残云柱热空气微颤扭曲（Stage 2b WARP，仅主柱熄灭后前 20t 平滑淡出）
         float beamEnd = this.spec.warningTicks() + this.spec.beamTicks();
         float total = this.spec.totalTicks();
         float residualWindow = Math.min(22.0F, Math.max(8.0F, (total - beamEnd) * 0.65F));
         if (t >= beamEnd && t < beamEnd + residualWindow && cancel > 0.004F) {
            float resProg = clamp01((t - beamEnd) / residualWindow);
            float resEnv = (1.0F - smoothstep(0.15F, 1.0F, resProg)) * 0.34F * cancel;
            float strikeR = this.spec.radius() * Math.max(0.55F, Math.min(1.65F, this.spec.visualScale()));
            float resCoreR = Math.max(0.65F, strikeR * 0.34F * this.layout.ceilingScale());
            float resRadF = 0.85F + 0.40F * resProg;
            this.lastWarpRadius = resCoreR * resRadF * 1.92F;
            GammaBeamMeshBuilder.BeamState resState = new GammaBeamMeshBuilder.BeamState(
               true, resEnv, 0.0F, resRadF, 0.0F, 0.0F, -0.5F,
               Math.max(2.6F, this.layout.beamTopRelY()), resCoreR, 1.5F, 0.0F, 0.0F, 0.0F
            );
            BufferBuilder.RenderedBuffer warpBuf = this.beamMeshBuilder.buildWarpTube(
               frame, this.spec.groundPos(), resState, 0.5F, this.seed01, this.vertScratch
            );
            this.warpVertexCount = this.vertScratch[0];
            if (warpBuf != null) {
               if (this.warpVertexCount > 0) {
                  this.warpVbo = GammaBeamMeshBuilder.uploadToDynamicVbo(this.warpVbo, warpBuf);
               } else {
                  warpBuf.release();
               }
            }
         } else {
            this.warpVertexCount = 0;
         }
         return;
      }
      this.lastWarpRadius = this.lastBeamState.coreRadius() * Math.max(0.45F, this.lastBeamState.radiusFactor()) * 1.92F;

      // Bucket 0: 切向热浪管
      BufferBuilder.RenderedBuffer warpBuf = this.beamMeshBuilder.buildWarpTube(
         frame, this.spec.groundPos(), this.lastBeamState, this.stepDownDepth, this.seed01, this.vertScratch
      );
      this.warpVertexCount = this.vertScratch[0];
      if (warpBuf != null) {
         if (this.warpVertexCount > 0) {
            this.warpVbo = GammaBeamMeshBuilder.uploadToDynamicVbo(this.warpVbo, warpBuf);
         } else {
            warpBuf.release();
         }
      }

      // Bucket 1: 不透光实心白热主柱
      BufferBuilder.RenderedBuffer coreBuf = this.beamMeshBuilder.buildCoreColumn(
         frame, this.spec.groundPos(), this.lastBeamState, this.stepDownDepth, this.seed01, this.vertScratch
      );
      this.coreVertexCount = this.vertScratch[0];
      if (coreBuf != null) {
         if (this.coreVertexCount > 0) {
            this.coreVbo = GammaBeamMeshBuilder.uploadToDynamicVbo(this.coreVbo, coreBuf);
         } else {
            coreBuf.release();
         }
      }

      // Bucket 2: 外雾鞘 + 3 螺旋带 + 5 条码壳 + 空中蓝图与光谱标尺 + 冲击激波环
      BufferBuilder.RenderedBuffer fxBuf = this.beamMeshBuilder.buildFxLayer(
         frame, this.spec, this.layout, this.lastBeamState, this.stepDownDepth, t, this.seed01, this.vertScratch
      );
      this.fxVertexCount = this.vertScratch[0];
      if (fxBuf != null) {
         if (this.fxVertexCount > 0) {
            this.fxVbo = GammaBeamMeshBuilder.uploadToDynamicVbo(this.fxVbo, fxBuf);
         } else {
            fxBuf.release();
         }
      }
   }

   @Override
   public boolean hasWarpGeometry() {
      return StellarisShaders.gammaBeamWarpReady();
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ShaderInstance shader = StellarisShaders.gammaBeamWarp;
      if (shader == null) {
         return false;
      }
      this.ensureBeamMeshesBuilt(frame);
      if (this.warpVbo == null || this.warpVertexCount <= 0) {
         return false;
      }

      float warpR = this.lastWarpRadius;
      double horizDist = Math.hypot(frame.camera.x - this.spec.groundPos().x, frame.camera.z - this.spec.groundPos().z);
      boolean insideWarp = horizDist <= warpR + 0.35;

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
         wrapMod64(frame.camera.x), wrapMod64(frame.camera.y), wrapMod64(frame.camera.z), (float)(ctx.frameCounter() & 4095)
      );
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("WarpParams").set(1.0F, 1.05F, 0.0F, 0.0F);

      this.warpVbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         this.warpVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
      }
      return true;
   }

   @Override
   public boolean hasCustomGeometry() {
      return StellarisShaders.gammaPrecursorReady()
         || StellarisShaders.gammaBeamReady()
         || StellarisShaders.gammaDustReady()
         || StellarisShaders.lightningReady()
         || StellarisShaders.craterAbyssReady();
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      int frameSeq = StellarisManager.renderFrameSeq();
      if (lastStep53DiagFrame != frameSeq) {
         lastStep53DiagFrame = frameSeq;
         lastLightningBoltCount = 0;
         lastDustActiveCount = 0;
         lastCraterActiveCount = 0;
         lastPlumeActiveCount = 0;
      }

      boolean drew = false;
      // 0. Step 5.4 无破坏延迟星渊炮坑暗核掩膜（严格先于 Bucket 1 实心主柱绘制且 depthMask=false，令主柱稳立坑心）
      StellarisCraterAbyssRenderer.CraterDesc craterDesc = this.buildCraterDesc(frame);
      if (craterDesc != null && StellarisCraterAbyssRenderer.renderCrater(frame, ctx, craterDesc, true)) {
         lastCraterActiveCount++;
         drew = true;
      }
      // 1. 先绘制 Bucket 1 不透光实心主柱（唯一允许 depthMask=true 写入共享 D24 硬件深度！）
      if (this.renderBeamCorePass(frame, ctx, true)) {
         drew = true;
      }
      // 2. 再以 depthMask=false 绘制 Bucket 2 空中蓝图微暗托底（读 D24 自动躲在实心柱后、不污染深度）
      if (this.renderBeamFxPass(frame, ctx, true)) {
         drew = true;
      }
      // 3. Step 5.3 Far-Face-Only 翻卷电离尘浪深靛烟灰吸光（禁用 D24 测试改由解析圆柱遮挡，绝不被实心柱掏洞）
      StellarisVolumetricDustRenderer.DustWaveDesc dustDesc = this.buildDustDesc(frame);
      if (dustDesc != null && StellarisVolumetricDustRenderer.renderDust(frame, ctx, dustDesc, true)) {
         lastDustActiveCount++;
         drew = true;
      }
      // 3b. Step 5.4 高空扭曲电离残云柱深靛烟体（余韵期缓慢上升消散）
      StellarisVolumetricDustRenderer.ResidualPlumeDesc plumeDesc = this.buildResidualPlumeDesc(frame);
      if (plumeDesc != null && StellarisVolumetricDustRenderer.renderResidualPlume(frame, ctx, plumeDesc, true)) {
         lastPlumeActiveCount++;
         drew = true;
      }
      // 4. 最后以 depthMask=false 绘制先导校准几何暗核，彻底杜绝半透明凝结环误写深度反切主柱
      if (this.renderPrecursorPass(frame, ctx, true)) {
         drew = true;
      }
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      boolean drew = false;
      // 1. Bucket 1：不透光实心白热主柱（读共享 D24 + 自适应面剔除）
      if (this.renderBeamCorePass(frame, ctx, false)) {
         drew = true;
      }
      // 2. Bucket 2：外雾鞘 + 3 螺旋带 + 5 反旋条码壳 + 空中蓝图与动态光谱标尺 + 冲击环（读 D24 实现绕柱真前后遮挡）
      if (this.renderBeamFxPass(frame, ctx, false)) {
         drew = true;
      }
      // 2b. Step 5.4 无破坏延迟星渊炮坑 3D 视差星海 + 阶梯黑曜岩壁熔脉 + 黑体唇缘（内置 6-ALU 实心主柱遮挡零穿柱）
      StellarisCraterAbyssRenderer.CraterDesc craterDesc = this.buildCraterDesc(frame);
      if (craterDesc != null && StellarisCraterAbyssRenderer.renderCrater(frame, ctx, craterDesc, false)) {
         drew = true;
      }
      // 3. Step 5.3 Far-Face-Only 翻卷电离尘浪（主柱照亮内壁 + 1-Tap 自阴影 + Beer-Powder 银边 + 解析柱心遮挡）
      StellarisVolumetricDustRenderer.DustWaveDesc dustDesc = this.buildDustDesc(frame);
      if (dustDesc != null && StellarisVolumetricDustRenderer.renderDust(frame, ctx, dustDesc, false)) {
         drew = true;
      }
      // 3b. Step 5.4 高空扭曲电离残云柱 HDR 电离微光与顶部裂口反照
      StellarisVolumetricDustRenderer.ResidualPlumeDesc plumeDesc = this.buildResidualPlumeDesc(frame);
      if (plumeDesc != null && StellarisVolumetricDustRenderer.renderResidualPlume(frame, ctx, plumeDesc, false)) {
         drew = true;
      }
      // 4. Step 5.3 可复用 octLod 3D 体积分形闪电（绕柱 3~6 道，顶扣 3D 浮雕环、底钉真实地表、解析柱心遮挡）
      if (this.renderVolumetricLightning(frame, ctx)) {
         drew = true;
      }
      // 5. Step 5.1 先导校准几何
      if (this.renderPrecursorPass(frame, ctx, false)) {
         drew = true;
      }
      return drew;
   }

   /** 构建 Step 5.4 可复用无破坏延迟星渊炮坑描述符（贯地瞬间撕开、光柱抽丝熄灭后展现无底深渊、余韵末段以维度缝合线平滑愈合）。 */
   @Nullable
   private StellarisCraterAbyssRenderer.CraterDesc buildCraterDesc(FxFrame frame) {
      if (!StellarisShaders.craterAbyssReady()) {
         return null;
      }
      float t = this.age(frame.partialTick);
      float warn = this.spec.warningTicks();
      float beamEnd = warn + this.spec.beamTicks();
      float total = this.spec.totalTicks();
      float cancel = this.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F || t < warn - 0.1F || t > total - 0.5F) {
         return null;
      }

      this.ensureBeamMeshesBuilt(frame);
      float afterProg = (t >= beamEnd) ? clamp01((t - beamEnd) / Math.max(1.0F, total - beamEnd)) : 0.0F;
      float openScale = smoothstep(0.0F, 2.8F, t - warn) * (1.0F - smoothstep(0.58F, 0.98F, afterProg));
      if (openScale <= 0.004F) {
         return null;
      }

      float closureFrac = clamp01((afterProg - 0.54F) / 0.44F);
      float sutureGlow = (afterProg > 0.54F) ? (float)Math.sin(closureFrac * Math.PI) : 0.0F;
      float coolingProg = clamp01(afterProg / 0.94F);
      float alpha = smoothstep(-0.1F, 1.1F, t - warn) * (1.0F - smoothstep(0.92F, 1.0F, afterProg)) * cancel;
      if (alpha <= 0.003F) {
         return null;
      }

      float strikeR = this.spec.radius() * Math.max(0.55F, Math.min(1.65F, this.spec.visualScale()));
      float craterR = Math.max(1.25F, strikeR * 0.56F * Math.max(0.65F, this.layout.ceilingScale()));
      float outerR = craterR * 1.78F;
      float pitDepth = Math.max(4.5F, craterR * 2.55F);
      float topLift = Math.min(3.2F, Math.max(1.8F, strikeR * 0.45F));
      float botDepth = Math.min(8.2F, Math.max(2.6F, this.stepDownDepth + 1.4F));

      float activeCoreR = this.lastBeamState.active()
         ? Math.max(0.08F, this.lastBeamState.coreRadius() * this.lastBeamState.radiusFactor())
         : 0.0F;

      Vec3 g = this.spec.groundPos();
      return new StellarisCraterAbyssRenderer.CraterDesc(
         g,
         outerR,
         craterR,
         pitDepth,
         topLift,
         botDepth,
         openScale,
         coolingProg,
         alpha,
         this.seed01,
         sutureGlow,
         activeCoreR,
         g.y - this.stepDownDepth,
         g.y + this.layout.beamTopRelY(),
         true
      );
   }

   /** 构建 Step 5.4 高空扭曲电离残云柱描述符（与主柱收尾抽丝无缝交接，沿原柱轴缓慢上升扭曲散逸）。 */
   @Nullable
   private StellarisVolumetricDustRenderer.ResidualPlumeDesc buildResidualPlumeDesc(FxFrame frame) {
      if (!StellarisShaders.gammaDustReady()) {
         return null;
      }
      float t = this.age(frame.partialTick);
      float warn = this.spec.warningTicks();
      float beamEnd = warn + this.spec.beamTicks();
      float total = this.spec.totalTicks();
      float cancel = this.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F || t < beamEnd - 2.2F || t > total - 0.5F) {
         return null;
      }

      this.ensureBeamMeshesBuilt(frame);
      float afterProg = clamp01((t - beamEnd) / Math.max(10.0F, total - beamEnd));
      float alpha = smoothstep(beamEnd - 2.2F, beamEnd + 2.6F, t) * (1.0F - smoothstep(0.60F, 1.0F, afterProg)) * cancel;
      if (alpha <= 0.003F) {
         return null;
      }

      float strikeR = this.spec.radius() * Math.max(0.55F, Math.min(1.65F, this.spec.visualScale()));
      float baseColR = Math.max(0.85F, strikeR * 0.30F * this.layout.ceilingScale());
      float swayAmp = Math.min(2.35F, Math.max(0.45F, strikeR * 0.34F * this.layout.ceilingScale()));
      float outerR = Math.max(3.4F, baseColR * 2.2F + swayAmp * 1.35F);
      float maxH = Math.max(3.2F, this.layout.beamTopRelY());
      float riftTopGlow = this.spec.skyOpen() ? (1.05F * (1.0F - afterProg * 0.85F)) : (0.28F * (1.0F - afterProg));

      float activeCoreR = this.lastBeamState.active()
         ? Math.max(0.08F, this.lastBeamState.coreRadius() * this.lastBeamState.radiusFactor())
         : 0.0F;

      Vec3 g = this.spec.groundPos();
      return new StellarisVolumetricDustRenderer.ResidualPlumeDesc(
         g,
         baseColR,
         swayAmp,
         outerR,
         maxH,
         -0.45F,
         afterProg,
         riftTopGlow,
         this.seed01,
         alpha,
         activeCoreR,
         g.y - this.stepDownDepth,
         g.y + this.layout.beamTopRelY()
      );
   }

   /** 构建 Step 5.3 翻卷电离尘浪实时描述符（贯地首帧炸开外推至 2.35×R，并在余韵期继续翻涌散去）。 */
   @Nullable
   private StellarisVolumetricDustRenderer.DustWaveDesc buildDustDesc(FxFrame frame) {
      if (!StellarisShaders.gammaDustReady()) {
         return null;
      }
      float t = this.age(frame.partialTick);
      float warn = this.spec.warningTicks();
      float beamEnd = warn + this.spec.beamTicks();
      float total = this.spec.totalTicks();
      float dustEnd = Math.min(total - 1.0F, beamEnd + 16.0F);
      float cancel = this.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F || t < warn - 0.35F || t > dustEnd) {
         return null;
      }

      this.ensureBeamMeshesBuilt(frame);
      float sinceIgn = Math.max(0.0F, t - warn);
      float expandProg = clamp01(sinceIgn / Math.max(8.0F, dustEnd - warn));
      float expandEase = 1.0F - (float)Math.pow(1.0F - expandProg, 2.35);

      float strikeR = this.spec.radius() * Math.max(0.55F, Math.min(1.65F, this.spec.visualScale()));
      float activeCoreR = this.lastBeamState.active()
         ? Math.max(0.08F, this.lastBeamState.coreRadius() * this.lastBeamState.radiusFactor())
         : 0.0F;

      float innerR = Math.max(0.65F, activeCoreR * 0.88F);
      float torusR = strikeR * (0.58F + 1.38F * expandEase);
      float outerR = torusR + strikeR * (0.48F + 0.34F * expandEase);
      float maxH = Math.min(
         Math.max(1.8F, this.layout.beamTopRelY() * 0.78F),
         Math.max(2.1F, strikeR * (0.72F + 0.30F * expandEase) * this.layout.ceilingScale())
      );
      float botRelY = -Math.min(2.6F, this.stepDownDepth * 0.48F);

      float beamPower = this.lastBeamState.active()
         ? (0.35F + 1.05F * this.lastBeamState.beamEnv() + 0.35F * this.lastBeamState.ignFlash())
         : (0.28F * (1.0F - expandProg));
      float alpha = smoothstep(-0.35F, 1.35F, t - warn) * (1.0F - smoothstep(0.58F, 1.0F, expandProg)) * cancel;
      if (alpha <= 0.003F) {
         return null;
      }

      Vec3 g = this.spec.groundPos();
      return new StellarisVolumetricDustRenderer.DustWaveDesc(
         g,
         innerR,
         torusR,
         outerR,
         maxH,
         botRelY,
         expandProg,
         beamPower,
         this.seed01,
         alpha,
         activeCoreR,
         g.y - this.stepDownDepth,
         g.y + this.layout.beamTopRelY()
      );
   }

   /** 构建并绘制绕柱 3~6 道可复用 octLod 3D 体积分形闪电（错峰高频重劈，顶扣浮雕环、底钉真实地形）。 */
   private boolean renderVolumetricLightning(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (!StellarisShaders.lightningReady() || this.lightningAnchors.length == 0) {
         return false;
      }
      float t = this.age(frame.partialTick);
      float warn = this.spec.warningTicks();
      float beamEnd = warn + this.spec.beamTicks();
      float cancel = this.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F || t < warn - 0.4F || t > beamEnd + 3.0F) {
         return false;
      }

      this.ensureBeamMeshesBuilt(frame);
      float macroEnv = smoothstep(-0.35F, 0.85F, t - warn) * (1.0F - smoothstep(beamEnd - 1.5F, beamEnd + 3.0F, t)) * cancel;
      if (macroEnv <= 0.004F) {
         return false;
      }

      Vec3 g = this.spec.groundPos();
      float activeCoreR = this.lastBeamState.active()
         ? Math.max(0.08F, this.lastBeamState.coreRadius() * this.lastBeamState.radiusFactor())
         : 0.0F;
      float occBotY = (float)(g.y - this.stepDownDepth);
      float occTopY = (float)(g.y + this.layout.beamTopRelY());

      BOLT_SCRATCH.clear();
      float sinceIgn = Math.max(0.0F, t - warn);
      float firstImpactBoost = 1.0F - clamp01(sinceIgn / 3.0F);

      for (int i = 0; i < this.lightningAnchors.length; i++) {
         GammaBurstPattern.LightningAnchor anchor = this.lightningAnchors[i];
         Vec3 topPos = anchor.topWorld();
         Vec3 botPos = this.lightningGroundSnapped[i];
         float boltLen = (float)topPos.distanceTo(botPos);
         if (boltLen < 1.2F) {
            continue;
         }

         // 无缝时钟：首拍齐发（各自锁死 strikeIdx=0 持续 2.6~4.8t 后平滑收尾），再自然转入错峰高频重劈（零路径跳变与亮度断层）
         float firstDelay = anchor.phaseOffset01() * 0.35F;
         float firstStrikeDur = 2.6F + anchor.phaseOffset01() * 2.2F;
         int strikeIdx;
         float leaderProg;
         float pulseEnv;
         if (sinceIgn < firstStrikeDur) {
            strikeIdx = 0;
            float localAge = Math.max(0.0F, sinceIgn - firstDelay);
            float localFrac = clamp01(sinceIgn / firstStrikeDur);
            leaderProg = clamp01((localAge + 0.15F) / 0.72F);
            pulseEnv = smoothstep(0.0F, 0.04F, localFrac)
               * (1.0F - smoothstep(0.66F, 0.98F, localFrac))
               * (1.0F + 0.38F * firstImpactBoost);
         } else {
            float restrikeT = (sinceIgn - firstStrikeDur) / anchor.cycleTicks();
            int subIdx = (int)Math.floor(restrikeT);
            float cycleFrac = restrikeT - subIdx;
            strikeIdx = 1 + subIdx;
            leaderProg = clamp01(cycleFrac / 0.16F);
            pulseEnv = smoothstep(0.0F, 0.05F, cycleFrac) * (1.0F - smoothstep(0.58F, 0.96F, cycleFrac));
         }
         float boltAlpha = macroEnv * pulseEnv;
         if (boltAlpha <= 0.008F) {
            continue;
         }

         float boltSeed = anchor.seedBase() * 23.7F + strikeIdx * 7.31F + i * 3.17F;
         float baseRadius = 0.072F * anchor.radiusScale() * (1.0F + 0.25F * firstImpactBoost);
         float swayAmp = Math.min(2.65F, boltLen * 0.115F) * anchor.swayScale();
         float boxHalfW = Math.max(2.8F, swayAmp * 2.55F);
         int tintRgb = (i % 2 == 0) ? COL_CYAN : COL_VIOLET;
         float hdrGain = (1.15F + 0.45F * firstImpactBoost) * (0.82F + 0.36F * pulseEnv);

         BOLT_SCRATCH.add(new StellarisLightningRenderer.BoltDesc(
            topPos,
            botPos,
            baseRadius,
            swayAmp,
            boxHalfW,
            anchor.branchCount(),
            boltSeed,
            leaderProg,
            tintRgb,
            hdrGain,
            boltAlpha,
            activeCoreR > 0.02F ? g : null,
            activeCoreR,
            occBotY,
            occTopY
         ));
      }

      if (BOLT_SCRATCH.isEmpty()) {
         return false;
      }
      boolean drew = StellarisLightningRenderer.renderBolts(frame, ctx, BOLT_SCRATCH);
      if (drew) {
         lastLightningBoltCount += BOLT_SCRATCH.size();
      }
      BOLT_SCRATCH.clear();
      return drew;
   }

   /** Bucket 1 渲染入口：自适应背面剔除（柱外 GL_BACK 防重绘发灰，柱内自动切 GL_FRONT 防消失）+ 共享 D24 读写。 */
   private boolean renderBeamCorePass(FxFrame frame, StellarisPipeline.RenderContext ctx, boolean bodyPass) {
      ShaderInstance shader = bodyPass ? StellarisShaders.gammaBeamCoreBody : StellarisShaders.gammaBeamCoreHdr;
      if (shader == null) {
         return false;
      }
      this.ensureBeamMeshesBuilt(frame);
      if (this.coreVbo == null || this.coreVertexCount <= 0 || !this.lastBeamState.active()) {
         return false;
      }

      float activeCoreR = Math.max(0.08F, this.lastBeamState.coreRadius() * this.lastBeamState.radiusFactor());
      double horizDist = Math.hypot(frame.camera.x - this.spec.groundPos().x, frame.camera.z - this.spec.groundPos().z);
      boolean insideCore = horizDist <= activeCoreR + 0.35;

      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(bodyPass);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }

      RenderSystem.enableCull();
      GL11.glCullFace(insideCore ? GL11.GL_FRONT : GL11.GL_BACK);
      RenderSystem.enableBlend();
      if (bodyPass) {
         RenderSystem.blendFuncSeparate(
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
         );
      } else {
         RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
      }

      FxPipeline.syncBlendCache();
      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, ctx.reliefMetaTex());
      RenderSystem.setShaderTexture(2, ctx.blackbodyTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
      shader.setSampler("Sampler2", ctx.blackbodyTex());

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
         wrapMod64(frame.camera.x), wrapMod64(frame.camera.y), wrapMod64(frame.camera.z), (float)(ctx.frameCounter() & 4095)
      );
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("BeamParams").set(
         bodyPass ? 0.0F : 1.0F,
         1.0F,
         bodyPass ? 0.0F : 0.00028F,
         insideCore ? 1.0F : 0.0F
      );
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);

      this.coreVbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         this.coreVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   /** Bucket 2 渲染入口：外雾鞘 + 3 螺旋带 + 5 条码壳 + 空中毫米级蓝图/光谱标尺 + 冲击激波环（始终读 D24 且禁深写）。 */
   private boolean renderBeamFxPass(FxFrame frame, StellarisPipeline.RenderContext ctx, boolean bodyPass) {
      ShaderInstance shader = bodyPass ? StellarisShaders.gammaBeamFxBody : StellarisShaders.gammaBeamFxHdr;
      if (shader == null) {
         return false;
      }
      this.ensureBeamMeshesBuilt(frame);
      if (this.fxVbo == null || this.fxVertexCount <= 0 || !this.lastBeamState.active()) {
         return false;
      }
      if (bodyPass && this.lastBeamState.schematicUnfold() <= 0.01F) {
         return false;
      }

      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      if (bodyPass) {
         RenderSystem.blendFuncSeparate(
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
         );
      } else {
         RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
      }

      FxPipeline.syncBlendCache();
      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, ctx.reliefMetaTex());
      RenderSystem.setShaderTexture(2, ctx.blackbodyTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
      shader.setSampler("Sampler2", ctx.blackbodyTex());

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
         wrapMod64(frame.camera.x), wrapMod64(frame.camera.y), wrapMod64(frame.camera.z), (float)(ctx.frameCounter() & 4095)
      );
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("FxParams").set(
         bodyPass ? 0.0F : 1.0F,
         1.0F,
         0.0F,
         this.lastBeamState.schematicHalfW()
      );
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);

      this.fxVbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         this.fxVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   private boolean renderPrecursorPass(FxFrame frame, StellarisPipeline.RenderContext ctx, boolean bodyPass) {
      ShaderInstance shader = bodyPass ? StellarisShaders.gammaPrecursorBody : StellarisShaders.gammaPrecursorHdr;
      if (shader == null) {
         return false;
      }

      int frameSeq = StellarisManager.renderFrameSeq();
      if (this.precursorBuiltFrame != frameSeq) {
         this.precursorBuiltFrame = frameSeq;
         this.rebuildPrecursorMesh(frame);
      }
      if (this.precursorVbo == null || this.precursorVertexCount <= 0) {
         return false;
      }

      // 先导校准几何均为半透明/细光丝：始终只读共享 D24（depthMask=false），绝不误写深度反切 Bucket 1 实心主柱
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      if (bodyPass) {
         RenderSystem.blendFuncSeparate(
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
         );
      } else {
         RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
      }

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
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("PrecParams").set(bodyPass ? 0.0F : 1.0F, 1.0F, bodyPass ? 0.0F : 0.00022F, 0.0F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), 0.0F, 0.0F, 0.0F);

      this.precursorVbo.bind();
      shader.apply();
      try {
         this.precursorVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   /** 每帧重建一次先导校准几何 VBO（body 与 hdr 零重传共享）：激光标线 + 先导能量弹 + 阵列星芒 + 3 层凝结激波环 + 裂口伴生细星丝。 */
   private void rebuildPrecursorMesh(FxFrame frame) {
      float t = this.age(frame.partialTick);
      float warn = this.spec.warningTicks();
      float beamEnd = warn + this.spec.beamTicks();
      float cancel = this.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F || t > beamEnd + 6.0F) {
         this.precursorVertexCount = 0;
         return;
      }

      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int verts = 0;

      Vec3 g = this.spec.groundPos();
      float warnProg = clamp01(t / Math.max(1.0F, warn));
      float surge = smoothstep(0.62F, 1.0F, warnProg);
      float topArrayY = this.layout.arrayRelY()[0];
      float botArrayY = this.layout.arrayRelY()[this.layout.arrayLayerCount() - 1];

      // ── 1. 天顶极细激光校准标线（0 ~ warningTicks + 1.5t，由高空主阵笔直贯地） ──
      if (t <= warn + 1.5F) {
         float lineAlpha = smoothstep(0.0F, 0.14F, warnProg)
            * (t > warn ? (1.0F - clamp01((t - warn) / 1.5F)) : 1.0F) * cancel;
         if (lineAlpha > 0.004F) {
            Vec3 top = new Vec3(g.x, g.y + topArrayY + 1.2, g.z);
            Vec3 bot = new Vec3(g.x, g.y + 0.05, g.z);
            // 距相机自适应半宽（保证 60 格远看仍不断线）
            float dist = (float)g.distanceTo(frame.camera);
            float halfW = Math.max(0.14F, dist * 0.0052F) * (1.0F + 0.45F * surge);
            verts += emitBillboardRibbon(builder, frame, top, bot, halfW, warnProg, surge, this.seed01, lineAlpha, 0, 0, 0);
         }
      }

      // ── 2. 9~12t（或慢赏模式最后 25% 预警期）白热先导能量弹 + 阵列中心 8 芒星芒 + 3 层凝结激波环 ──
      float dropStart = this.spec.showcaseSlow() ? (warn * 0.72F) : Math.max(2.0F, warn - 3.4F);
      float dropDur = Math.max(2.5F, warn - dropStart);
      if (t >= dropStart && t <= warn + 4.5F) {
         float dropT = clamp01((t - dropStart) / dropDur);
         // 阵列中心 8 芒光学星芒（在先导离弦瞬间爆发，持续 ~5t）
         float glintProg = clamp01((t - dropStart) / Math.max(4.0F, dropDur * 1.15F));
         float glintAlpha = (float)Math.sin(glintProg * Math.PI) * cancel;
         if (glintAlpha > 0.005F) {
            Vec3 muzzle = new Vec3(g.x, g.y + botArrayY - 0.8 * this.layout.ceilingScale(), g.z);
            float glintHalf = (2.6F + 2.4F * (float)Math.sin(glintProg * Math.PI)) * this.layout.ceilingScale();
            verts += emitCameraBillboardQuad(builder, frame, muzzle, glintHalf, glintProg, 1.0F, this.seed01, glintAlpha, 2);
         }

         // 白热先导能量弹（二次加速高速轰坠落点）
         if (t <= warn + 1.2F) {
            float accel = dropT * dropT;
            double startY = g.y + botArrayY;
            double endY = g.y + 0.15;
            double headY = startY + (endY - startY) * accel;
            double tailLen = Math.min(Math.max(4.5, (startY - endY) * 0.48), Math.max(2.4, (startY - headY) + 1.8));
            double tailY = Math.min(startY + 1.5, headY + tailLen);
            float boltAlpha = smoothstep(0.0F, 0.12F, dropT) * (t > warn ? (1.0F - clamp01((t - warn) / 1.2F)) : 1.0F) * cancel;
            if (boltAlpha > 0.005F) {
               float boltHalfW = Math.max(0.42F, this.spec.radius() * 0.14F) * this.layout.ceilingScale();
               verts += emitBillboardRibbon(
                  builder, frame,
                  new Vec3(g.x, tailY, g.z),
                  new Vec3(g.x, headY, g.z),
                  boltHalfW, dropT, 1.0F, this.seed01, boltAlpha, 1, 0, 0
               );
            }
         }

         // 3 层圆锥凝结激波环（先导击穿每层高度瞬间撑开消散）
         for (int rIdx = 0; rIdx < 3; rIdx++) {
            float ringRelY = this.layout.condensationRelY()[rIdx];
            float heightFrac = clamp01(1.0F - ringRelY / Math.max(1.5F, botArrayY));
            float triggerT = dropStart + dropDur * (float)Math.sqrt(heightFrac);
            float ringAge = (t - triggerT) / 4.2F;
            if (ringAge > 0.0F && ringAge < 1.0F) {
               float ringAlpha = (1.0F - smoothstep(0.32F, 1.0F, ringAge)) * smoothstep(0.0F, 0.12F, ringAge) * cancel;
               float baseRad = this.layout.condensationRadius()[rIdx];
               float innerR = baseRad * (0.28F + 0.56F * ringAge);
               float outerR = innerR + baseRad * (0.48F + 0.35F * ringAge);
               float coneSlope = 0.55F * this.layout.ceilingScale();
               verts += emitCondensationConeRing(
                  builder, frame,
                  new Vec3(g.x, g.y + ringRelY, g.z),
                  innerR, outerR, coneSlope,
                  ringAge, surge, GammaBurstPattern.hash01(this.spec.seed(), 700 + rIdx),
                  ringAlpha
               );
            }
         }
      }

      // ── 3. 露天星海裂口垂落的克制伴生细星丝（0 ~ beamEnd，作为节奏铺垫绝不抢主镜头） ──
      if (this.spec.skyOpen() && this.filaments.length > 0 && t < beamEnd + 4.0F) {
         float baseFade = (t >= beamEnd) ? (1.0F - clamp01((t - beamEnd) / 4.0F)) : 1.0F;
         float camDist = (float)g.distanceTo(frame.camera);
         float silkHalfW = Math.max(0.11F, camDist * 0.0036F);
         for (int i = 0; i < this.filaments.length; i++) {
            GammaBurstPattern.SatelliteFilament fil = this.filaments[i];
            float fReveal = clamp01((warnProg - fil.delay01()) / 0.42F);
            if (fReveal <= 0.01F) {
               continue;
            }
            Vec3 curBot = fil.topWorld().lerp(fil.bottomWorld(), fReveal);
            float fAlpha = smoothstep(0.0F, 0.25F, fReveal) * baseFade * 0.72F * cancel;
            int exA = Math.round(clamp01(fil.phase01()) * 30000.0F);
            int exB = Math.round(clamp01(fil.colorMix()) * 30000.0F);
            verts += emitBillboardRibbon(
               builder, frame,
               fil.topWorld(), curBot,
               silkHalfW, fReveal, surge * 0.45F, fil.phase01(),
               fAlpha, 4, exA, exB
            );
         }
      }

      BufferBuilder.RenderedBuffer rendered = builder.endOrDiscardIfEmpty();
      this.precursorVertexCount = verts;
      if (rendered == null || verts <= 0) {
         if (rendered != null) {
            rendered.release();
         }
         return;
      }
      if (this.precursorVbo == null) {
         this.precursorVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      this.precursorVbo.bind();
      this.precursorVbo.upload(rendered);
      VertexBuffer.unbind();
   }

   /** 向 NEW_ENTITY 缓冲提交一条面向相机侧向展开的 3D 条带（6 顶点）。 */
   private static int emitBillboardRibbon(
      BufferBuilder builder,
      FxFrame frame,
      Vec3 startWorld,
      Vec3 endWorld,
      float halfWidth,
      float rCol, float gCol, float bCol, float aCol,
      int partType,
      int uv2x, int uv2y
   ) {
      Vector3f a = frame.rel(startWorld);
      Vector3f b = frame.rel(endWorld);
      Vector3f axis = new Vector3f(b).sub(a);
      if (axis.lengthSquared() < 1.0E-6F) {
         return 0;
      }
      axis.normalize();
      Vector3f mid = new Vector3f(a).add(b).mul(0.5F);
      Vector3f toCam = new Vector3f(-mid.x, -mid.y, -mid.z);
      if (toCam.lengthSquared() < 1.0E-6F) {
         toCam.set(0.0F, 0.0F, 1.0F);
      } else {
         toCam.normalize();
      }
      Vector3f side = new Vector3f(axis).cross(toCam);
      if (side.lengthSquared() < 1.0E-6F) {
         side.set(1.0F, 0.0F, 0.0F);
      } else {
         side.normalize();
      }
      side.mul(halfWidth);

      Vector3f aL = new Vector3f(a).sub(side);
      Vector3f aR = new Vector3f(a).add(side);
      Vector3f bL = new Vector3f(b).sub(side);
      Vector3f bR = new Vector3f(b).add(side);

      putVertex(builder, aL, rCol, gCol, bCol, aCol, 0.0F, 0.0F, partType, uv2x, uv2y, toCam);
      putVertex(builder, aR, rCol, gCol, bCol, aCol, 1.0F, 0.0F, partType, uv2x, uv2y, toCam);
      putVertex(builder, bR, rCol, gCol, bCol, aCol, 1.0F, 1.0F, partType, uv2x, uv2y, toCam);

      putVertex(builder, aL, rCol, gCol, bCol, aCol, 0.0F, 0.0F, partType, uv2x, uv2y, toCam);
      putVertex(builder, bR, rCol, gCol, bCol, aCol, 1.0F, 1.0F, partType, uv2x, uv2y, toCam);
      putVertex(builder, bL, rCol, gCol, bCol, aCol, 0.0F, 1.0F, partType, uv2x, uv2y, toCam);
      return 6;
   }

   /** 提交一张严格垂直于相机的公告板四边形（6 顶点），用于阵列中心 8 芒星芒。 */
   private static int emitCameraBillboardQuad(
      BufferBuilder builder,
      FxFrame frame,
      Vec3 centerWorld,
      float halfSize,
      float rCol, float gCol, float bCol, float aCol,
      int partType
   ) {
      Vector3f c = frame.rel(centerWorld);
      Vector3f camRight = new Vector3f(1.0F, 0.0F, 0.0F);
      Vector3f camUp = new Vector3f(0.0F, 1.0F, 0.0F);
      Vector3f camFwd = new Vector3f(0.0F, 0.0F, 1.0F);
      frame.inverseView.transformDirection(camRight).normalize();
      frame.inverseView.transformDirection(camUp).normalize();
      frame.inverseView.transformDirection(camFwd).normalize();

      Vector3f rx = new Vector3f(camRight).mul(halfSize);
      Vector3f uy = new Vector3f(camUp).mul(halfSize);

      Vector3f p00 = new Vector3f(c).sub(rx).sub(uy);
      Vector3f p10 = new Vector3f(c).add(rx).sub(uy);
      Vector3f p11 = new Vector3f(c).add(rx).add(uy);
      Vector3f p01 = new Vector3f(c).sub(rx).add(uy);

      putVertex(builder, p00, rCol, gCol, bCol, aCol, 0.0F, 0.0F, partType, 0, 0, camFwd);
      putVertex(builder, p10, rCol, gCol, bCol, aCol, 1.0F, 0.0F, partType, 0, 0, camFwd);
      putVertex(builder, p11, rCol, gCol, bCol, aCol, 1.0F, 1.0F, partType, 0, 0, camFwd);

      putVertex(builder, p00, rCol, gCol, bCol, aCol, 0.0F, 0.0F, partType, 0, 0, camFwd);
      putVertex(builder, p11, rCol, gCol, bCol, aCol, 1.0F, 1.0F, partType, 0, 0, camFwd);
      putVertex(builder, p01, rCol, gCol, bCol, aCol, 0.0F, 1.0F, partType, 0, 0, camFwd);
      return 6;
   }

   /** 提交一座 32 段 3D 圆锥凝结激波环（外缘略微上翘呈超音速音爆圆锥裙边）。 */
   private static int emitCondensationConeRing(
      BufferBuilder builder,
      FxFrame frame,
      Vec3 centerWorld,
      float innerR,
      float outerR,
      float outerRiseY,
      float ringAge,
      float surge,
      float seed,
      float alpha
   ) {
      final int segs = 32;
      Vector3f c = frame.rel(centerWorld);
      Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
      int verts = 0;

      for (int i = 0; i < segs; i++) {
         float u0 = i / (float)segs;
         float u1 = (i + 1) / (float)segs;
         double a0 = u0 * Math.PI * 2.0;
         double a1 = u1 * Math.PI * 2.0;
         float c0 = (float)Math.cos(a0);
         float s0 = (float)Math.sin(a0);
         float c1 = (float)Math.cos(a1);
         float s1 = (float)Math.sin(a1);

         Vector3f i0 = new Vector3f(c.x + c0 * innerR, c.y, c.z + s0 * innerR);
         Vector3f i1 = new Vector3f(c.x + c1 * innerR, c.y, c.z + s1 * innerR);
         Vector3f o0 = new Vector3f(c.x + c0 * outerR, c.y + outerRiseY, c.z + s0 * outerR);
         Vector3f o1 = new Vector3f(c.x + c1 * outerR, c.y + outerRiseY, c.z + s1 * outerR);

         putVertex(builder, i0, ringAge, surge, seed, alpha, u0, 0.0F, 3, 0, 0, up);
         putVertex(builder, o0, ringAge, surge, seed, alpha, u0, 1.0F, 3, 0, 0, up);
         putVertex(builder, o1, ringAge, surge, seed, alpha, u1, 1.0F, 3, 0, 0, up);

         putVertex(builder, i0, ringAge, surge, seed, alpha, u0, 0.0F, 3, 0, 0, up);
         putVertex(builder, o1, ringAge, surge, seed, alpha, u1, 1.0F, 3, 0, 0, up);
         putVertex(builder, i1, ringAge, surge, seed, alpha, u1, 0.0F, 3, 0, 0, up);
         verts += 6;
      }
      return verts;
   }

   private static void putVertex(
      BufferBuilder builder,
      Vector3f pos,
      float r, float g, float b, float a,
      float u, float v,
      int partType,
      int uv2x, int uv2y,
      Vector3f normal
   ) {
      builder.vertex(pos.x, pos.y, pos.z)
         .color(clamp01(r), clamp01(g), clamp01(b), clamp01(a))
         .uv(u, v)
         .overlayCoords(partType & 15, 0)
         .uv2(Math.max(0, Math.min(30000, uv2x)), Math.max(0, Math.min(30000, uv2y)))
         .normal(normal.x, normal.y, normal.z)
         .endVertex();
   }

   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      float t = this.age(frame.partialTick);
      float warn = this.spec.warningTicks();
      float beamEnd = warn + this.spec.beamTicks();
      float cancel = this.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F) {
         return;
      }

      float warnProg = clamp01(t / Math.max(1.0F, warn));
      float dropStart = this.spec.showcaseSlow() ? (warn * 0.72F) : Math.max(2.0F, warn - 3.4F);
      Vec3 g = this.spec.groundPos();
      double dist = g.distanceTo(frame.camera);
      float distAtten = clamp01(1.0F - (float)(dist / 104.0));
      GammaBeamMeshBuilder.BeamState bs = GammaBeamMeshBuilder.evaluateState(
         this.spec, this.layout, this.stepDownDepth, t, frame.time, this.seed01, cancel, dist
      );

      // 1. 预警尾声先导离弦 → 阵列炮口微星芒与体积光
      if (t >= dropStart && t < warn) {
         float surge = smoothstep(dropStart, warn, t);
         Vec3 muzzle = new Vec3(g.x, g.y + this.layout.arrayRelY()[this.layout.arrayLayerCount() - 1], g.z);
         optics.addGodRaySource(frame, muzzle, 0.72F * surge * cancel, 0.962F, COL_CYAN);
         optics.addAnamorphicStreak(0.68F * surge * cancel, 2.15F, COL_CYAN);
      }

      // 2. Step 5.2 + 5.4 贯地终幕光学：GAMMA_IMPACT 冲击帧（D3 合规）+ 10-tap 落点锚定径向模糊 + Hold-Frame + 超宽星芒 + 双点耶稣光 + 自动曝光
      float sinceIgn = t - warn;
      Vec3 impactOrigin = new Vec3(g.x, g.y + 1.6, g.z);
      if (sinceIgn >= 0.0F && sinceIgn < 7.2F && distAtten > 0.01F) {
         Vector3f relImp = frame.rel(impactOrigin);
         float relLen = Math.max(1.0E-4F, relImp.length());
         Vector4f viewImp = frame.view.transform(new Vector4f(relImp.x, relImp.y, relImp.z, 1.0F));
         float viewCos = -viewImp.z / relLen;
         float viewFront = smoothstep(-0.15F, 0.35F, viewCos);
         float screenScale = (float)Math.max(0.0, Math.min(1.0, Minecraft.getInstance().options.screenEffectScale().get()));

         // 2a. GAMMA_IMPACT 2~4 帧冲击帧（0.28s，52 格内且非纯背向时触发，严守 D3 SAFE/FULL 分档）
         float impactDistAtten = clamp01(1.0F - (float)(dist / 52.0));
         if (sinceIgn < 5.6F && impactDistAtten > 0.02F && viewFront > 0.05F) {
            float impactEnv = (1.0F - smoothstep(3.8F, 5.6F, sinceIgn)) * impactDistAtten * viewFront * cancel;
            optics.requestImpactFrame(ImpactFrameSequencer.Preset.GAMMA_IMPACT, sinceIgn * 0.05F, 0.95F * impactEnv);
         }

         // 2b. 锚定落点投影的 10-tap 径向缩放模糊 + 非对称色差脉冲 + FOV 冲压回弹（全部尊重 screenEffectScale）
         if (sinceIgn < 6.0F && screenScale > 0.01F) {
            float zDecay = 1.0F - clamp01(sinceIgn / 6.0F);
            float zCurve = zDecay * zDecay;
            optics.addZoomBlur(frame, impactOrigin, 0.74F * zCurve * distAtten * screenScale * cancel);
            optics.addAberration(0.85F * zCurve * distAtten * screenScale * cancel);
         }
         if (sinceIgn < 1.5F) {
            float punch = (float)Math.sin(clamp01(sinceIgn / 1.5F) * Math.PI);
            optics.addFovKick(-0.058F * punch * distAtten * cancel);
         } else {
            float recoil = (1.0F - clamp01((sinceIgn - 1.5F) / 5.7F));
            optics.addFovKick(0.036F * recoil * recoil * distAtten * cancel);
         }

         // 2c. 极短冷青白爆闪 + 主柱满展瞬间（0.85t）轻度 Hold-Frame 视网膜残像（受 flashBlindnessEnabled 约束）
         if (sinceIgn < 3.2F && viewFront > 0.05F) {
            float fDecay = 1.0F - clamp01(sinceIgn / 3.2F);
            optics.addFlash(COL_WHITE, 0.36F * fDecay * fDecay * distAtten * viewFront * cancel);
         }
         if (!this.holdFrameTriggered && sinceIgn >= 0.85F && sinceIgn < 2.5F) {
            this.holdFrameTriggered = true;
            if (impactDistAtten > 0.05F && viewFront > 0.25F) {
               optics.triggerHoldFrame(0.30F * impactDistAtten * viewFront * cancel, 0.50F, COL_CYAN);
            }
         }
      }

      if (bs.active() && bs.beamEnv() > 0.01F) {
         float env = bs.beamEnv();
         float ign = bs.ignFlash();
         Vec3 muzzleOrigin = new Vec3(g.x, g.y + this.layout.arrayRelY()[this.layout.arrayLayerCount() - 1], g.z);
         optics.addGodRaySource(frame, impactOrigin, (1.20F + 0.62F * ign) * env, 0.968F, COL_CYAN);
         optics.addGodRaySource(frame, muzzleOrigin, (0.85F + 0.38F * ign) * env, 0.964F, COL_VIOLET);
         optics.addAnamorphicStreak((1.02F + 0.68F * ign) * env, 2.25F - 0.38F * ign, COL_CYAN);
         optics.enableAutoExposure(0.38F * env * distAtten, 0.52F, 0.52F, 0.50F);
      }

      // 3. 预警临爆微压暗（贯地期空间压暗已由 Stage 4 st_gamma_telemetry 精细执行并保护天顶裂口，此处仅留轻柔边缘暗角）
      if (distAtten > 0.01F) {
         if (t < warn) {
            float dim = 0.14F * smoothstep(0.45F, 1.0F, warnProg);
            optics.addWorldDimming(dim * distAtten * cancel);
         } else if (bs.active()) {
            optics.addVignette(0x040A1C, 0.24F * bs.beamEnv() * distAtten);
         }
      }
   }

   @Override
   public float shake(FxFrame frame) {
      float t = this.age(frame.partialTick);
      float warn = this.spec.warningTicks();
      float beamDur = Math.max(1.0F, this.spec.beamTicks());
      float beamEnd = warn + beamDur;
      if (t >= warn && t < beamEnd) {
         float sinceIgn = t - warn;
         float dist = (float)this.spec.groundPos().distanceTo(frame.camera);
         // 12 格内保持满额近身震感，12~64 格平滑衰减
         float distAtten = 1.0F - smoothstep(12.0F, 64.0F, dist);
         if (distAtten <= 1.0E-3F) {
            return 0.0F;
         }
         // 1. 贯地首拍重击（0~5.5t）：快速压出“砸穿地面”的顿挫震感
         float impactEnv = 1.0F - clamp01(sinceIgn / 5.5F);
         float impactBoost = 0.42F * impactEnv * impactEnv;
         // 2. 贯地持续期低频轰鸣 + 3 tick 脉冲节拍（呼应每 3 tick 一次的伤害脉冲，尾声 4t 平滑收束）
         float pulseFrac = (sinceIgn % 3.0F) / 3.0F;
         float pulseBump = (1.0F - pulseFrac) * (1.0F - pulseFrac);
         float tailFade = 1.0F - smoothstep(Math.max(4.0F, beamDur - 4.0F), beamDur, sinceIgn);
         float sustain = (0.36F + 0.11F * pulseBump) * tailFade;
         float total = Math.min(0.84F, sustain + impactBoost);
         return total * distAtten * this.cancelAlpha(frame.partialTick);
      }
      return 0.0F;
   }

   @Override
   public void onRemoved() {
      boolean onRt = RenderSystem.isOnRenderThread();
      if (this.precursorVbo != null) {
         if (onRt) {
            this.precursorVbo.close();
         }
         this.precursorVbo = null;
      }
      if (this.warpVbo != null) {
         if (onRt) {
            this.warpVbo.close();
         }
         this.warpVbo = null;
      }
      if (this.coreVbo != null) {
         if (onRt) {
            this.coreVbo.close();
         }
         this.coreVbo = null;
      }
      if (this.fxVbo != null) {
         if (onRt) {
            this.fxVbo.close();
         }
         this.fxVbo = null;
      }
      this.precursorVertexCount = 0;
      this.warpVertexCount = 0;
      this.coreVertexCount = 0;
      this.fxVertexCount = 0;
      if (StellarisManager.findActive(GammaBurstFx.class) == null) {
         resetDiagnostics();
      }
   }

   private static float wrapMod64(double value) {
      return (float)(value - Math.floor(value / 64.0) * 64.0);
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   private static float smoothstep(float edge0, float edge1, float x) {
      if (Math.abs(edge1 - edge0) < 1.0E-5F) {
         return x >= edge1 ? 1.0F : 0.0F;
      }
      float t = clamp01((x - edge0) / (edge1 - edge0));
      return t * t * (3.0F - 2.0F * t);
   }

   private static int lerpRgb(int a, int b, float t) {
      float k = clamp01(t);
      int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
      int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
      int r = Math.round(ar + (br - ar) * k);
      int g = Math.round(ag + (bg - ag) * k);
      int bl = Math.round(ab + (bb - ab) * k);
      return (r << 16) | (g << 8) | bl;
   }
}
