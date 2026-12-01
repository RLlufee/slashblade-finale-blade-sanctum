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
   private static final float[] TELE_POS_RAD = new float[MAX_CONCURRENT * 4];
   private static final float[] TELE_PHASE = new float[MAX_CONCURRENT * 4];
   private static final float[] TELE_READOUT = new float[MAX_CONCURRENT * 4];
   private static final float[] TELE_FACING = new float[MAX_CONCURRENT * 4];
   private static final float[] TELE_BEAM = new float[MAX_CONCURRENT * 4];
   private static int lastActiveBeamCount;
   private static float lastStepDownSample;

   private final GammaBurstPattern.CastSpec spec;
   private final GammaBurstPattern.Layout layout;
   private final GammaBurstPattern.SatelliteFilament[] filaments;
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
   private final int[] vertScratch = new int[1];

   private boolean impactBurstEmitted;

   public GammaBurstFx(@Nullable ClientLevel level, GammaBurstPattern.CastSpec spec, @Nullable Runnable followUpShowcase) {
      super(Math.max(24, spec.totalTicks()));
      this.spec = spec;
      this.layout = GammaBurstPattern.computeLayout(spec);
      this.filaments = GammaBurstPattern.buildSatelliteFilaments(spec, this.layout, 12);
      this.seed01 = GammaBurstPattern.hash01(spec.seed(), 31);
      ClientLevel probeLevel = level != null ? level : Minecraft.getInstance().level;
      this.stepDownDepth = probeGroundStepDown(probeLevel, spec.groundPos(), spec.radius());
      lastStepDownSample = this.stepDownDepth;
      this.followUpShowcase = followUpShowcase;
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
         48, // 第 1 幕：2.4s 慢赏预警 + 3.5s 慢赏贯地主柱 + 1.5s 余韵（完整覆盖 Step 5.1 + 5.2 联合实机验收）
         70,
         30,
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
         if (!this.impactBurstEmitted) {
            // 贯地首帧爆发：高速切伦科夫速度流线火花向外横扫
            this.impactBurstEmitted = true;
            for (int i = 0; i < 48; i++) {
               double ang = (i / 48.0) * Math.PI * 2.0 + (level.random.nextDouble() - 0.5) * 0.16;
               double spd = 0.45 + level.random.nextDouble() * 0.72;
               particles.spawn(
                  g.x + Math.cos(ang) * 0.5, g.y + 0.35, g.z + Math.sin(ang) * 0.5,
                  (float)(Math.cos(ang) * spd), 0.18F + level.random.nextFloat() * 0.56F, (float)(Math.sin(ang) * spd),
                  g.x, g.y + 0.5, g.z,
                  0.0F, 1.0F, 0.0F,
                  0.0F,
                  0.11F + level.random.nextFloat() * 0.10F, 2.4F,
                  (i % 4 == 0) ? COL_WHITE : ((i % 3 == 0) ? COL_VIOLET : COL_CYAN),
                  2.65F,
                  12 + level.random.nextInt(12),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  StellarisParticles.Shape.VELOCITY_STREAK
               );
            }
         }
         // 贯地持续期：沿实心主柱热边界层持续卷起高速电离星屑与接地飞溅火花
         double coreR = r * 0.44 * this.layout.ceilingScale();
         double maxH = Math.min(28.0, this.layout.beamTopRelY());
         for (int i = 0; i < 4; i++) {
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            double spawnR = coreR * (1.05 + level.random.nextDouble() * 0.65);
            double py = g.y + 0.3 + level.random.nextDouble() * maxH * 0.65;
            particles.spawn(
               g.x + Math.cos(ang) * spawnR, py, g.z + Math.sin(ang) * spawnR,
               (float)(Math.cos(ang) * 0.12), 0.28F + level.random.nextFloat() * 0.42F, (float)(Math.sin(ang) * 0.12),
               g.x, py + 4.0, g.z,
               0.0F, 1.0F, 0.0F,
               0.55F,
               0.08F + level.random.nextFloat() * 0.07F, 1.8F,
               (i == 0) ? COL_WHITE : ((i == 1) ? COL_GOLD : COL_CYAN),
               2.10F,
               10 + level.random.nextInt(8),
               StellarisParticles.Operator.KEPLER_VORTEX,
               StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
         for (int i = 0; i < 4; i++) {
            double ang = level.random.nextDouble() * Math.PI * 2.0;
            double spd = 0.28 + level.random.nextDouble() * 0.42;
            particles.spawn(
               g.x + Math.cos(ang) * coreR * 0.9, g.y + 0.22, g.z + Math.sin(ang) * coreR * 0.9,
               (float)(Math.cos(ang) * spd), 0.14F + level.random.nextFloat() * 0.34F, (float)(Math.sin(ang) * spd),
               g.x, g.y + 0.5, g.z,
               0.0F, 1.0F, 0.0F,
               0.0F,
               0.09F + level.random.nextFloat() * 0.07F, 1.6F,
               (i % 2 == 0) ? COL_CYAN : COL_VIOLET,
               2.25F,
               10 + level.random.nextInt(10),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               StellarisParticles.Shape.DIAMOND_CRYSTAL
            );
         }
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, StellarisRibbons ribbons) {
      // 预警临爆（最后 25% 预警期）：从最下层聚焦环外缘向中心炮口拉出 3 道纤细高速聚能弧丝
      float t = this.age(frame.partialTick);
      float warn = this.spec.warningTicks();
      if (t >= warn) {
         return;
      }
      float warnProg = clamp01(t / Math.max(1.0F, warn));
      float surge = smoothstep(0.62F, 1.0F, warnProg);
      if (surge <= 0.01F) {
         return;
      }
      int bottomIdx = this.layout.arrayLayerCount() - 1;
      Vec3 g = this.spec.groundPos();
      double hubY = g.y + this.layout.arrayRelY()[bottomIdx];
      double ringR = this.layout.arrayRadius()[bottomIdx] * 0.92;
      float alpha = surge * this.cancelAlpha(frame.partialTick);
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
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      int frameSeq = StellarisManager.renderFrameSeq();

      // 1. 同帧去重：由首个活跃 GammaBurstFx 一次性合批提交 Stage 2e SKY 局部星海裂口
      if (lastSkySubmitFrame != frameSeq) {
         lastSkySubmitFrame = frameSeq;
         FRAME_SCRATCH.clear();
         RIFT_SCRATCH.clear();
         StellarisManager.collectActive(GammaBurstFx.class, FRAME_SCRATCH);
         lastActiveCount = FRAME_SCRATCH.size();

         for (GammaBurstFx fx : FRAME_SCRATCH) {
            if (!fx.spec.skyOpen()) {
               continue;
            }
            CelestialNebulaDomePass.RiftDesc rift = fx.buildRiftDesc(frame);
            if (rift != null && RIFT_SCRATCH.size() < CelestialNebulaDomePass.MAX_RIFTS) {
               RIFT_SCRATCH.add(rift);
            }
         }
         StellarisPass skyPass = CelestialNebulaDomePass.buildPass(frame, quality, RIFT_SCRATCH, null);
         if (skyPass != null) {
            out.add(skyPass);
         }
      }

      // 2. 同帧去重：由首个活跃 GammaBurstFx 一次性合批提交 Stage 4 SCENE 地表 3×3 轴吸附精密遥测
      if (lastTeleSubmitFrame != frameSeq && StellarisShaders.gammaTelemetryReady()) {
         lastTeleSubmitFrame = frameSeq;
         FRAME_SCRATCH.clear();
         StellarisManager.collectActive(GammaBurstFx.class, FRAME_SCRATCH);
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
         float alpha = smoothstep(0.0F, 0.10F, warnProg) * (1.0F - smoothstep(0.55F, 1.0F, afterFade)) * cancel;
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

      return StellarisPass.scene(
         () -> StellarisShaders.gammaTelemetry,
         shader -> shader.safeGetUniform("TeleMeta").set((float)finalCount, phase, 0.0F, 0.0F),
         programId -> {
            StellarisPipeline.uploadVec4Array(programId, "StrikePosRad", posCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikePhase", phaseCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikeReadout", readCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikeFacing", faceCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikeBeam", beamCopy);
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
         this.warpVertexCount = 0;
         this.coreVertexCount = 0;
         this.fxVertexCount = 0;
         return;
      }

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
      if (this.warpVbo == null || this.warpVertexCount <= 0 || !this.lastBeamState.active()) {
         return false;
      }

      float warpR = this.lastBeamState.coreRadius() * Math.max(0.45F, this.lastBeamState.radiusFactor()) * 1.92F;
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
      return StellarisShaders.gammaPrecursorReady() || StellarisShaders.gammaBeamReady();
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      boolean drew = false;
      // 1. 先绘制 Bucket 1 不透光实心主柱（唯一允许 depthMask=true 写入共享 D24 硬件深度！）
      if (this.renderBeamCorePass(frame, ctx, true)) {
         drew = true;
      }
      // 2. 再以 depthMask=false 绘制 Bucket 2 空中蓝图微暗托底（读 D24 自动躲在实心柱后、不污染深度）
      if (this.renderBeamFxPass(frame, ctx, true)) {
         drew = true;
      }
      // 3. 最后以 depthMask=false 绘制先导校准几何暗核，彻底杜绝半透明凝结环误写深度反切主柱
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
      // 3. Step 5.1 先导校准几何
      if (this.renderPrecursorPass(frame, ctx, false)) {
         drew = true;
      }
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

      // 2. Step 5.2 贯地期：双点体积光（落点 + 高空炮口）+ 强水平变形星芒 + 异步防过曝自动曝光（Step 5.4 将再补 GAMMA_IMPACT 冲击帧）
      if (bs.active() && bs.beamEnv() > 0.01F) {
         float env = bs.beamEnv();
         float ign = bs.ignFlash();
         Vec3 impactOrigin = new Vec3(g.x, g.y + 1.6, g.z);
         Vec3 muzzleOrigin = new Vec3(g.x, g.y + this.layout.arrayRelY()[this.layout.arrayLayerCount() - 1], g.z);
         optics.addGodRaySource(frame, impactOrigin, (1.15F + 0.55F * ign) * env, 0.968F, COL_CYAN);
         optics.addGodRaySource(frame, muzzleOrigin, (0.82F + 0.35F * ign) * env, 0.964F, COL_VIOLET);
         optics.addAnamorphicStreak((0.92F + 0.65F * ign) * env, 2.25F, COL_CYAN);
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
      float beamEnd = warn + this.spec.beamTicks();
      if (t >= warn && t < beamEnd) {
         double dist = this.spec.groundPos().distanceTo(frame.camera);
         float distAtten = clamp01(1.0F - (float)(dist / 68.0));
         if (t < warn + 5.0F) {
            float env = 1.0F - clamp01((t - warn) / 5.0F);
            return (0.14F + 0.44F * env) * distAtten;
         }
         // 贯地持续期保留克制低频轰鸣微震，增强天基炮持续冲压质感
         return 0.11F * distAtten * this.cancelAlpha(frame.partialTick);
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
