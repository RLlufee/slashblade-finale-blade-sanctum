package QWQ.QingYi.annihilationblade.stellaris.fx.gamma_burst;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.debug.StellarisDiagnosticProfiler;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisCloudSuppression;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.target.StellarisReliefArray;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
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

import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisLightningRenderer;
import QWQ.QingYi.annihilationblade.stellaris.fx.CelestialNebulaDomePass;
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

   static final int COL_CYAN = 0x1DF5FF;
   static final int COL_GOLD = 0xFFD27D;
   static final int COL_VIOLET = 0x7C5CFF;
   static final int COL_WHITE = 0xEFFBFF;

   static int lastSkySubmitFrame = -1;
   static int lastTeleSubmitFrame = -1;
   public static int lastActiveCount;
   static int lastBatchedTeleCount;

   static final List<GammaBurstFx> FRAME_SCRATCH = new ArrayList<>(4);
   static final List<CelestialNebulaDomePass.RiftDesc> RIFT_SCRATCH = new ArrayList<>(MAX_CONCURRENT);
   static final List<StellarisLightningRenderer.BoltDesc> BOLT_SCRATCH = new ArrayList<>(8);
   static final float[] TELE_POS_RAD = new float[MAX_CONCURRENT * 4];
   static final float[] TELE_PHASE = new float[MAX_CONCURRENT * 4];
   static final float[] TELE_READOUT = new float[MAX_CONCURRENT * 4];
   static final float[] TELE_FACING = new float[MAX_CONCURRENT * 4];
   static final float[] TELE_BEAM = new float[MAX_CONCURRENT * 4];
   static final float[] TELE_CRATER = new float[MAX_CONCURRENT * 4];
   static int lastActiveBeamCount;
   static float lastStepDownSample;
   static int lastLightningBoltCount;
   static int lastDustActiveCount;
   static int lastCraterActiveCount;
   static int lastPlumeActiveCount;
   static float lastNearestCameraDist = -1.0F;
   static int lastStep53DiagFrame = -1;

   final GammaBurstPattern.CastSpec spec;
   final GammaBurstPattern.Layout layout;
   final GammaBurstPattern.SatelliteFilament[] filaments;
   final GammaBurstPattern.LightningAnchor[] lightningAnchors;
   final Vec3[] lightningGroundSnapped;
   final float seed01;
   final float stepDownDepth;
   final GammaBeamMeshBuilder beamMeshBuilder = new GammaBeamMeshBuilder();

   /** 调试沙盒两幕自动续播：第 1 幕慢赏结束后自动派发实战节奏第 2 幕。 */
   @Nullable
   final Runnable followUpShowcase;
   boolean followUpSpawned;

   @Nullable
   VertexBuffer precursorVbo;
   int precursorVertexCount;
   int precursorBuiltFrame = -1;

   @Nullable
   VertexBuffer warpVbo;
   int warpVertexCount;
   @Nullable
   VertexBuffer coreVbo;
   int coreVertexCount;
   @Nullable
   VertexBuffer fxVbo;
   int fxVertexCount;
   int beamBuiltFrame = -1;
   GammaBeamMeshBuilder.BeamState lastBeamState = GammaBeamMeshBuilder.BeamState.INACTIVE;
   float lastWarpRadius = 2.5F;
   final int[] vertScratch = new int[1];

   boolean impactBurstEmitted;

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
   static Vec3[] snapLightningAnchorsToGround(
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
   static float probeGroundStepDown(@Nullable ClientLevel level, Vec3 groundPos, float radius) {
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
   static void enforceConcurrencyCap() {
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
   static int countNonCancellingActive() {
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

   static ShowcaseAnchor probeClientAnchor(ClientLevel level, Vec3 approxPos) {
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

   record ShowcaseAnchor(Vec3 groundPos, double clearance, boolean skyOpen) {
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

   public static float lastNearestCameraDist() {
      return lastStep53DiagFrame == StellarisManager.renderFrameSeq() ? lastNearestCameraDist : -1.0F;
   }

   public static void resetDiagnostics() {
      lastActiveCount = 0;
      lastActiveBeamCount = 0;
      lastBatchedTeleCount = 0;
      lastLightningBoltCount = 0;
      lastDustActiveCount = 0;
      lastCraterActiveCount = 0;
      lastPlumeActiveCount = 0;
      lastNearestCameraDist = -1.0F;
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
   public float skyBudgetWeight() {
      return this.spec.skyOpen() ? 0.45F : 0.0F;
   }


   @Override
   public boolean hasWarpGeometry() {
      return StellarisShaders.gammaBeamWarpReady();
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

   static float wrapMod64(double value) {
      return (float)(value - Math.floor(value / 64.0) * 64.0);
   }

   static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   static float smoothstep(float edge0, float edge1, float x) {
      if (Math.abs(edge1 - edge0) < 1.0E-5F) {
         return x >= edge1 ? 1.0F : 0.0F;
      }
      float t = clamp01((x - edge0) / (edge1 - edge0));
      return t * t * (3.0F - 2.0F * t);
   }

   static int lerpRgb(int a, int b, float t) {
      float k = clamp01(t);
      int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
      int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
      int r = Math.round(ar + (br - ar) * k);
      int g = Math.round(ag + (bg - ag) * k);
      int bl = Math.round(ab + (bb - ab) * k);
      return (r << 16) | (g << 8) | bl;
   }

   int currentAge() { return this.age; }
   int totalLifetime() { return this.lifetime; }

   @Override
   public void tick(ClientLevel level) {
      GammaBurstParticles.tick(this, level);
   }

   @Override
   public void tickFallback(ClientLevel level) {
      GammaBurstParticles.tickFallback(this, level);
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      GammaBurstParticles.emitParticles(this, level, particles);
   }

   @Override
   public void collectRibbons(FxFrame frame, StellarisRibbons ribbons) {
      GammaBurstParticles.collectRibbons(this, frame, ribbons);
   }

   @Override
   public void collectReliefArrays(FxFrame frame, StellarisQuality.Spec quality, List<StellarisReliefArray> out) {
      GammaBurstTelemetryAndOptics.collectReliefArrays(this, frame, quality, out);
   }

   @Override
   public void collectSkyRequests(FxFrame frame, StellarisQuality.Spec quality, QWQ.QingYi.annihilationblade.stellaris.engine.StellarisSkyRequest out) {
      GammaBurstTelemetryAndOptics.collectSkyRequests(this, frame, quality, out);
   }

   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      GammaBurstTelemetryAndOptics.collectPasses(this, frame, quality, out);
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      return GammaBurstGeometryPass.renderWarpMask(this, frame, ctx);
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      return GammaBurstGeometryPass.renderCustomBody(this, frame, ctx);
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      return GammaBurstGeometryPass.renderCustomHdr(this, frame, ctx);
   }

   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      GammaBurstTelemetryAndOptics.contributeOptics(this, frame, optics);
   }

   @Override
   public float shake(FxFrame frame) {
      return GammaBurstTelemetryAndOptics.shake(this, frame);
   }
}
