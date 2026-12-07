package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisRippleRequest;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.pattern.CurvaturePattern;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * SE 4「曲率撕裂」满层虫洞坍缩终幕编排器（Step 6.3 · {@code FxTypes.STELLARIS_CURVATURE_COLLAPSE = 25}）。
 * <p>
 * 完整协同四大物理渲染层级，实现与服务端 6 tick 结算严格咬合的广义相对论奇观：
 * <ol>
 *   <li><b>0 ~ 6 tick 捏缩奇点形成</b>：实时同步回传 {@link #queryActivePinchProgress(int, float)} 给 {@link CurvatureDomainFx}，
 *       驱动目标双交叉 3D 约束环猛烈收紧至 {@code 0.16×}、64×64 漏斗喉口泛白，同时在目标中心撕开零步进解析点质量引力透镜（倒像 + 吞光黑核 + 通量守恒三重爱因斯坦环）；</li>
 *   <li><b>多虫洞由远及近防互吞局部回拷乒乓（≤ 4 座）</b>：按 {@code (dist - outerR)} 从远到近排序；若屏幕投影矩形重叠，则逐座以
 *       {@link StellarisPass#sceneScissored} 局部回拷 Color+Emit 后渲染，令近虫洞真实二次折射远虫洞及其爱因斯坦环，彻底杜绝互相吞噬；</li>
 *   <li><b>t = 6 tick 精确同步崩断引爆</b>：触发带冷却的 {@code CURVATURE_COLLAPSE} 冲击帧（严守 D3）、单次冰青 {@code Hold-Frame}、10-tap 落点径向缩放模糊、
 *       FOV 吸缩回弹、160~260 枚多形态 TBO 晶裂星屑、空间崩断微电弧，并向 {@code Stage 4c RIPPLE} 注入 GPU 2D Verlet 波动方程脉冲；</li>
 *   <li><b>6 ~ 26 tick 3D 切地压波 × 2D Verlet 物理曲率波纹干涉</b>：{@link StellarisCurvatureShockwaveRenderer} 渲染切地/切墙发光 3D 压波壳，
 *       配合 GPU 2D Verlet 波场实现多虫洞真实水波纹叠加干涉、RGB 柯西棱镜色散与波峰曲率高光进 Bloom。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class CurvatureCollapseFx extends StellarisEffect {
   private static final int MAX_LENSES = CurvaturePattern.MAX_CONCURRENT_WORMHOLES;
   private static final int MAX_ACTIVE_COLLAPSES = 8;

   // 全局共享单帧合批零 GC 缓冲与遥测计数器
   private static int lastPassFrame = -1;
   private static int lastBodyFrame = -1;
   private static int lastHdrFrame = -1;
   private static int lastWormholeCount;
   private static int lastShockwaveCount;
   private static int lastOverlapSplits;
   private static long lastImpactBurstGameTick = -100L;

   private static final List<CurvatureCollapseFx> FRAME_COLLAPSES = new ArrayList<>(8);
   private static final List<CurvatureCollapseFx> QUERY_LIST = new ArrayList<>(8);
   private static final List<StellarisCurvatureShockwaveRenderer.ShockwaveDesc> WAVE_DESCS = new ArrayList<>(8);

   /** 排序后单个虫洞快照（用于重叠判定与分批上传）。 */
   private static final class LensItem {
      final float[] posRad = new float[4];
      final float[] screen = new float[4];
      final float[] state = new float[4];
      final float[] axis = new float[4];
      float sortKey;
      StellarisPass.ScreenRect rect;
   }

   private static final LensItem[] LENS_POOL = new LensItem[]{
      new LensItem(), new LensItem(), new LensItem(), new LensItem()
   };
   private static final List<LensItem> SORTED_LENSES = new ArrayList<>(MAX_LENSES);

   private final int targetEntityId;
   private final int pinchTicks;
   private final float baseLensRadius;
   private final float visualScale;
   private final boolean primaryFx;
   private final boolean debugSlowMo;
   private final float seed01;
   private final Vec3 pullAxis;
   private final Random rng;

   private Vec3 prevCenter;
   private Vec3 center;
   private boolean burstParticlesSpawned;
   private boolean rippleImpulseInjected;
   private boolean holdTriggered;
   private boolean impactAllowedForThis;

   private CurvatureCollapseFx(
      int lifetime,
      int targetEntityId,
      Vec3 center,
      Vec3 pullAxis,
      float baseLensRadius,
      float visualScale,
      int pinchTicks,
      boolean primaryFx,
      boolean debugSlowMo,
      long seed
   ) {
      super(lifetime);
      this.targetEntityId = targetEntityId;
      this.prevCenter = center;
      this.center = center;
      this.pullAxis = pullAxis != null && pullAxis.lengthSqr() > 1.0E-4 ? pullAxis.normalize() : new Vec3(0.0, 1.0, 0.0);
      this.baseLensRadius = Mth.clamp(baseLensRadius, 1.15F, 3.60F);
      this.visualScale = Mth.clamp(visualScale, 0.35F, 1.85F);
      this.pinchTicks = Math.max(2, pinchTicks);
      this.primaryFx = primaryFx;
      this.debugSlowMo = debugSlowMo;
      this.seed01 = (float)((seed & 0xFFFFL) / 65535.0);
      this.rng = new Random(seed ^ 0x63C011A9L);
   }

   /** 网络事件分发入口（支持并发管治上限 MAX_ACTIVE_COLLAPSES）。 */
   public static void handlePacket(ClientLevel level, FxEventPacket packet) {
      if (packet == null) {
         return;
      }
      int meta = packet.intParam();
      int pinch = CurvaturePattern.unpackCollapsePinchTicks(meta);
      boolean primary = CurvaturePattern.isCollapsePrimaryFx(meta);
      boolean slowMo = CurvaturePattern.isCollapseDebugSlowMo(meta);
      int targetId = (packet.entityIds() != null && packet.entityIds().length > 0) ? packet.entityIds()[0] : -1;
      int life = slowMo ? CurvaturePattern.COLLAPSE_SHOWCASE_TICKS : CurvaturePattern.COLLAPSE_TOTAL_TICKS;

      // 控制同屏坍缩总数，避免极端刷怪笼压垮粒子与压波池
      QUERY_LIST.clear();
      StellarisManager.collectActive(CurvatureCollapseFx.class, QUERY_LIST);
      if (QUERY_LIST.size() >= MAX_ACTIVE_COLLAPSES) {
         CurvatureCollapseFx oldest = QUERY_LIST.get(0);
         for (int i = 1; i < QUERY_LIST.size(); i++) {
            if (QUERY_LIST.get(i).ageTicks() > oldest.ageTicks()) {
               oldest = QUERY_LIST.get(i);
            }
         }
         oldest.beginCancelFade(4);
      }

      CurvatureCollapseFx fx = new CurvatureCollapseFx(
         life,
         targetId,
         packet.origin(),
         packet.direction(),
         packet.radius(),
         packet.scale(),
         pinch,
         primary,
         slowMo,
         packet.seed()
      );
      StellarisManager.add(fx);
   }

   /** 供 {@link CurvatureDomainFx} 调试场或本地触发单次完整虫洞坍缩。 */
   public static void spawnLocal(Vec3 center, Vec3 pullAxis, int targetEntityId, float lensRadius, int pinchTicks, boolean primaryFx, boolean slowMo, long seed) {
      int life = slowMo ? CurvaturePattern.COLLAPSE_SHOWCASE_TICKS : CurvaturePattern.COLLAPSE_TOTAL_TICKS;
      StellarisManager.add(new CurvatureCollapseFx(
         life,
         targetEntityId,
         center,
         pullAxis,
         lensRadius,
         1.0F,
         pinchTicks,
         primaryFx,
         slowMo,
         seed
      ));
   }

   /**
    * 调试验收场工厂（{@code /stellaris debug test curvature_collapse}）：
    * 在玩家前方 9~16m 纵深位置生成 3 座前后错落、屏幕部分重叠的慢赏虫洞（18 tick 捏缩 + 58 tick 崩断压波与 Verlet 干涉），
    * 一次性直观检验：由远及近二次透镜防互吞、三重深度防前景鬼影、3D 切地压波光环与三波源 GPU 2D Verlet 物理水波纹干涉！
    */
   public static void spawnShowcase(ClientLevel level, Vec3 playerFeet, Vec3 horizForward) {
      Vec3 fwd = CurvaturePattern.safeHorizontalForward(horizForward);
      Vec3 right = new Vec3(-fwd.z, 0.0, fwd.x);
      long baseSeed = System.nanoTime() ^ 0x63C011A95EL;

      // 3 座故意在屏幕上有显著空间重叠的前/中/远纵深虫洞
      double[][] layout = new double[][]{
         // {distFwd, offsetRight, heightOff, lensRadius, pinchTicks}
         {15.5, -0.55, 2.15, 2.35, 16.0}, // 远虫洞（先渲染，爱因斯坦环将被中/近虫洞二次弯曲！）
         {12.2,  0.45, 1.85, 2.10, 19.0}, // 中虫洞（与远、近均有重叠）
         { 9.2, -0.15, 1.55, 1.85, 22.0}  // 近虫洞（最前，二次折射远/中虫洞并最后引爆三波源干涉）
      };
      for (int i = 0; i < layout.length; i++) {
         Vec3 pos = playerFeet
            .add(fwd.scale(layout[i][0]))
            .add(right.scale(layout[i][1]))
            .add(0.0, layout[i][2], 0.0);
         Vec3 pull = playerFeet.add(0.0, 1.2, 0.0).subtract(pos);
         spawnLocal(
            pos,
            pull,
            -(9701 + i),
            (float)layout[i][3],
            (int)layout[i][4],
            i == 2,
            true,
            baseSeed ^ ((i + 1L) * 0x9E3779B97F4A7C15L)
         );
      }
   }

   /** 供 {@link CurvatureDomainFx} 实时查询某目标的精确亚帧虫洞捏缩进度 {@code [0, 1]}，直驱双交叉约束环与 64×64 漏斗联动。 */
   public static float queryActivePinchProgress(int entityId, float partialTick) {
      if (entityId == -1) {
         return 0.0F;
      }
      QUERY_LIST.clear();
      StellarisManager.collectActive(CurvatureCollapseFx.class, QUERY_LIST);
      float best = 0.0F;
      for (int i = 0; i < QUERY_LIST.size(); i++) {
         CurvatureCollapseFx fx = QUERY_LIST.get(i);
         if (fx.targetEntityId != entityId) {
            continue;
         }
         float t = fx.age(partialTick);
         if (t <= fx.pinchTicks) {
            float p = Mth.clamp(t / (float)fx.pinchTicks, 0.0F, 1.0F);
            best = Math.max(best, p * p * (3.0F - 2.0F * p));
         } else {
            float decay = 1.0F - Mth.clamp((t - fx.pinchTicks) / 5.0F, 0.0F, 1.0F);
            best = Math.max(best, decay);
         }
      }
      return best;
   }

   public static void resetDiagnostics() {
      lastPassFrame = -1;
      lastBodyFrame = -1;
      lastHdrFrame = -1;
      lastWormholeCount = 0;
      lastShockwaveCount = 0;
      lastOverlapSplits = 0;
      lastImpactBurstGameTick = -100L;
      FRAME_COLLAPSES.clear();
      QUERY_LIST.clear();
      WAVE_DESCS.clear();
      SORTED_LENSES.clear();
   }

   public static int activeCollapseCount() {
      QUERY_LIST.clear();
      StellarisManager.collectActive(CurvatureCollapseFx.class, QUERY_LIST);
      return QUERY_LIST.size();
   }

   public static int lastWormholeCount() {
      return lastWormholeCount;
   }

   public static int lastShockwaveCount() {
      return lastShockwaveCount;
   }

   public static int lastOverlapSplits() {
      return lastOverlapSplits;
   }

   @Override
   public Vec3 focus() {
      return this.center;
   }

   @Override
   public double cullDistance() {
      return 180.0;
   }

   private Vec3 resolveCenter(float partialTick) {
      return this.prevCenter.lerp(this.center, partialTick);
   }

   @Override
   public void tick(ClientLevel level) {
      this.prevCenter = this.center;
      if (this.age < this.pinchTicks && this.targetEntityId >= 0 && level != null) {
         Entity e = level.getEntity(this.targetEntityId);
         if (e != null && e.isAlive()) {
            this.center = e.position().add(0.0, e.getBbHeight() * 0.52, 0.0);
         }
      }
      // 在到达崩断帧的瞬间检查全局冲击帧冷却（12 tick 内仅放行 1 次，杜绝群怪连爆闪屏）
      if (this.age == this.pinchTicks && this.primaryFx && level != null) {
         long gt = level.getGameTime();
         if (gt - lastImpactBurstGameTick >= 12L) {
            lastImpactBurstGameTick = gt;
            this.impactAllowedForThis = true;
         }
      }
   }

   @Override
   public void tickFallback(ClientLevel level) {
      if (level == null) {
         return;
      }
      if (this.age < this.pinchTicks) {
         for (int i = 0; i < 4; i++) {
            double a = this.rng.nextDouble() * Math.PI * 2.0;
            double r = 1.6 * (1.0 - this.age / (double)this.pinchTicks) + 0.25;
            level.addParticle(
               ParticleTypes.END_ROD,
               this.center.x + Math.cos(a) * r,
               this.center.y + (this.rng.nextDouble() - 0.5) * 0.9,
               this.center.z + Math.sin(a) * r,
               -Math.cos(a) * 0.12, 0.0, -Math.sin(a) * 0.12
            );
         }
      } else if (this.age == this.pinchTicks) {
         level.addParticle(ParticleTypes.FLASH, this.center.x, this.center.y, this.center.z, 0.0, 0.0, 0.0);
         for (int i = 0; i < 16; i++) {
            double a = i * (Math.PI * 2.0 / 16.0);
            level.addParticle(ParticleTypes.END_ROD, this.center.x, this.center.y, this.center.z, Math.cos(a) * 0.32, 0.05, Math.sin(a) * 0.32);
         }
      }
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      float phase = StellarisPhaseState.bladePhase();
      if (this.age < this.pinchTicks) {
         // 0 ~ pinchTicks：向心高速吸入的时空微粒与切伦科夫流光
         float p = Mth.clamp(this.age / (float)this.pinchTicks, 0.0F, 1.0F);
         int count = 6 + Math.round(p * 6.0F);
         for (int i = 0; i < count; i++) {
            double theta = this.rng.nextDouble() * Math.PI * 2.0;
            double cosPhi = this.rng.nextDouble() * 2.0 - 1.0;
            double sinPhi = Math.sqrt(Math.max(0.0, 1.0 - cosPhi * cosPhi));
            double dx = Math.cos(theta) * sinPhi;
            double dy = cosPhi;
            double dz = Math.sin(theta) * sinPhi;
            double spawnR = this.baseLensRadius * (1.15 + this.rng.nextDouble() * 1.15) * (1.0 - 0.35 * p);
            int rgb = (p > 0.65F) ? 0xFFE39B : (phase > 0.5F ? 0xD87AFF : 0x2CEEFF);
            particles.spawn(
               this.center.x + dx * spawnR,
               this.center.y + dy * spawnR,
               this.center.z + dz * spawnR,
               (float)(-dx * (0.14 + 0.16 * p)),
               (float)(-dy * (0.14 + 0.16 * p)),
               (float)(-dz * (0.14 + 0.16 * p)),
               this.center.x, this.center.y, this.center.z,
               (float)this.pullAxis.x, (float)this.pullAxis.y, (float)this.pullAxis.z,
               1.85F + p * 1.4F,
               0.055F + this.rng.nextFloat() * 0.035F,
               0.95F,
               rgb,
               2.0F + p * 1.6F,
               7 + this.rng.nextInt(5),
               StellarisParticles.Operator.GRAVITY_PULL,
               StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
         return;
      }

      // t == pinchTicks：奇点崩断爆发 160~240 枚多形态时空晶裂碎片 + 径向高速流光 + 残星！
      if (!this.burstParticlesSpawned && this.age >= this.pinchTicks) {
         this.burstParticlesSpawned = true;
         int burstCount = this.primaryFx ? 210 : 130;
         for (int i = 0; i < burstCount; i++) {
            double theta = this.rng.nextDouble() * Math.PI * 2.0;
            double cosPhi = this.rng.nextDouble() * 2.0 - 1.0;
            double sinPhi = Math.sqrt(Math.max(0.0, 1.0 - cosPhi * cosPhi));
            double dx = Math.cos(theta) * sinPhi;
            double dy = cosPhi;
            double dz = Math.sin(theta) * sinPhi;
            boolean equatorial = (i % 3 == 0);
            if (equatorial) {
               dy *= 0.28;
               double inv = 1.0 / Math.max(0.001, Math.sqrt(dx * dx + dy * dy + dz * dz));
               dx *= inv;
               dy *= inv;
               dz *= inv;
            }
            float spd = (equatorial ? 0.42F : 0.26F) + this.rng.nextFloat() * 0.36F;
            int mode = i % 5;
            int rgb = switch (mode) {
               case 0 -> 0xEFFBFF;
               case 1 -> phase > 0.5F ? 0xFF6BA8 : 0x22F2FF;
               case 2 -> 0xFFD984;
               case 3 -> 0x916BFF;
               default -> 0x5CE8FF;
            };
            StellarisParticles.Shape shape = switch (mode) {
               case 0, 2 -> StellarisParticles.Shape.STAR_CORE;
               case 1, 4 -> StellarisParticles.Shape.VELOCITY_STREAK;
               default -> StellarisParticles.Shape.DIAMOND_CRYSTAL;
            };
            particles.spawn(
               this.center.x + dx * 0.22,
               this.center.y + dy * 0.22,
               this.center.z + dz * 0.22,
               (float)(dx * spd),
               (float)(dy * spd),
               (float)(dz * spd),
               this.center.x, this.center.y, this.center.z,
               0.0F, 1.0F, 0.0F,
               0.35F,
               0.052F + this.rng.nextFloat() * 0.055F,
               0.94F,
               rgb,
               2.4F + this.rng.nextFloat() * 2.2F,
               14 + this.rng.nextInt(16),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               shape
            );
         }
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, StellarisRibbons ribbons) {
      float t = this.age(frame.partialTick);
      Vec3 c = this.resolveCenter(frame.partialTick);
      float alpha = this.cancelAlpha(frame.partialTick);
      if (alpha <= 0.02F) {
         return;
      }

      if (t >= this.pinchTicks && t < this.pinchTicks + 12.0F) {
         // 崩断瞬间向外裂射 8 条时空晶格电弧丝带（LIGHTNING_FILAMENT）
         float post = (t - this.pinchTicks) / 12.0F;
         float fade = (1.0F - post) * (1.0F - post) * alpha;
         int strands = this.primaryFx ? 10 : 6;
         float reach = this.baseLensRadius * (1.15F + 2.35F * Mth.sqrt(post));
         for (int s = 0; s < strands; s++) {
            double ang = this.seed01 * Math.PI * 2.0 + s * (Math.PI * 2.0 / strands) + post * 0.45;
            double elev = Math.sin(s * 2.31 + this.seed01 * 19.0) * 0.65;
            double ce = Math.cos(elev);
            Vec3 dir = new Vec3(Math.cos(ang) * ce, Math.sin(elev), Math.sin(ang) * ce);
            Vec3 start = c.add(dir.scale(0.15 + post * 0.35));
            Vec3 end = c.add(dir.scale(reach));
            Vec3 perp = new Vec3(-dir.z, 0.25, dir.x).scale(0.45 * (1.0F - post));
            int rgb = (s % 2 == 0) ? 0x35F2FF : 0xFFDC82;
            ribbons.addCurvedRibbon(
               frame,
               start,
               end,
               perp,
               6,
               0.026F * (1.0F - 0.55F * post),
               rgb,
               2.6F * fade,
               fade * 0.92F,
               StellarisRibbons.Style.LIGHTNING_FILAMENT,
               (this.seed01 + s * 0.17F) % 1.0F
            );
         }
      }
   }

   // ───────────────────────────── Stage 2a GEOMETRY：真 3D 球形时空压波壳（全场景单帧合批） ─────────────────────────────

   @Override
   public boolean hasCustomGeometry() {
      return StellarisShaders.curvatureShockwaveReady();
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      int seq = StellarisManager.renderFrameSeq();
      if (lastBodyFrame == seq) {
         return false;
      }
      lastBodyFrame = seq;
      prepareShockwaveBatch(frame);
      if (WAVE_DESCS.isEmpty()) {
         lastShockwaveCount = 0;
         return false;
      }
      lastShockwaveCount = StellarisCurvatureShockwaveRenderer.renderShockwaves(frame, ctx, WAVE_DESCS, true);
      return lastShockwaveCount > 0;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      int seq = StellarisManager.renderFrameSeq();
      if (lastHdrFrame == seq) {
         return false;
      }
      lastHdrFrame = seq;
      prepareShockwaveBatch(frame);
      if (WAVE_DESCS.isEmpty()) {
         return false;
      }
      return StellarisCurvatureShockwaveRenderer.renderShockwaves(frame, ctx, WAVE_DESCS, false) > 0;
   }

   private static void prepareShockwaveBatch(FxFrame frame) {
      WAVE_DESCS.clear();
      FRAME_COLLAPSES.clear();
      StellarisManager.collectActive(CurvatureCollapseFx.class, FRAME_COLLAPSES);
      for (int i = 0; i < FRAME_COLLAPSES.size(); i++) {
         CurvatureCollapseFx fx = FRAME_COLLAPSES.get(i);
         float t = fx.age(frame.partialTick);
         float waveDur = fx.debugSlowMo ? 40.0F : 20.0F;
         if (t < fx.pinchTicks || t > fx.pinchTicks + waveDur) {
            continue;
         }
         float prog = Mth.clamp((t - fx.pinchTicks) / waveDur, 0.0F, 1.0F);
         // 迅猛前冲、后段减速阻尼扩张：0.55m → 6.8m
         float easeOut = 1.0F - (1.0F - prog) * (1.0F - prog) * (1.0F - prog);
         float rad = Mth.lerp(easeOut, 0.55F, 6.85F * fx.visualScale);
         float fadeIn = Mth.clamp((t - fx.pinchTicks) / 1.5F, 0.0F, 1.0F);
         float fadeOut = (1.0F - prog) * (1.0F - prog);
         float alpha = fadeIn * fadeOut * fx.cancelAlpha(frame.partialTick);
         if (alpha > 0.004F) {
            WAVE_DESCS.add(new StellarisCurvatureShockwaveRenderer.ShockwaveDesc(
               fx.resolveCenter(frame.partialTick), rad, alpha, prog, fx.seed01
            ));
         }
      }
   }

   // ───────────────────────────── Stage 4 SCENE：多虫洞由远及近防互吞解析引力透镜（≤ 4 座） ─────────────────────────────

   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      int maxLenses = Math.min(MAX_LENSES, quality.maxWormholeLenses());
      if (maxLenses <= 0 || !StellarisShaders.curvatureWormholeReady()) {
         return;
      }
      int seq = StellarisManager.renderFrameSeq();
      if (lastPassFrame == seq) {
         return;
      }
      lastPassFrame = seq;

      FRAME_COLLAPSES.clear();
      StellarisManager.collectActive(CurvatureCollapseFx.class, FRAME_COLLAPSES);
      if (FRAME_COLLAPSES.isEmpty()) {
         lastWormholeCount = 0;
         lastOverlapSplits = 0;
         return;
      }

      SORTED_LENSES.clear();
      float projScale = Math.abs(frame.projection.m11());
      Vector4f clip = new Vector4f();
      int used = 0;

      for (int i = 0; i < FRAME_COLLAPSES.size() && used < MAX_LENSES; i++) {
         CurvatureCollapseFx fx = FRAME_COLLAPSES.get(i);
         float t = fx.age(frame.partialTick);
         float scarDur = fx.debugSlowMo ? 26.0F : 12.0F;
         if (t > fx.pinchTicks + scarDur) {
            continue;
         }

         Vec3 cWorld = fx.resolveCenter(frame.partialTick);
         Vector3f cRel = frame.rel(cWorld);
         frame.viewProjection.transform(clip.set(cRel.x, cRel.y, cRel.z, 1.0F));
         if (clip.w <= 0.12F) {
            continue;
         }
         float scrU = (clip.x / clip.w) * 0.5F + 0.5F;
         float scrV = (clip.y / clip.w) * 0.5F + 0.5F;
         float dist = Math.max(0.45F, cRel.length());

         float pinch01;
         float burstStage;
         float physOuterR;
         float einsteinWorldR;
         float alpha = fx.cancelAlpha(frame.partialTick);

         if (t <= fx.pinchTicks) {
            float rawP = Mth.clamp(t / (float)fx.pinchTicks, 0.0F, 1.0F);
            pinch01 = rawP * rawP * (3.0F - 2.0F * rawP);
            burstStage = 0.0F;
            // 撕裂膨胀 → 临界骤缩压实：0.42 → 1.28 → 0.88×
            float swell = Mth.sin(Mth.clamp(rawP * 1.18F, 0.0F, 1.0F) * Mth.PI * 0.65F);
            float squeeze = Mth.lerp(rawP * rawP * rawP, 1.0F, 0.56F);
            physOuterR = fx.baseLensRadius * (0.48F + 1.05F * swell) * squeeze * fx.visualScale;
            einsteinWorldR = physOuterR * Mth.lerp(pinch01, 0.40F, 0.28F);
            alpha *= Mth.clamp(rawP / 0.16F, 0.18F, 1.0F);
         } else {
            pinch01 = 1.0F;
            burstStage = Mth.clamp((t - fx.pinchTicks) / scarDur, 0.0F, 1.0F);
            physOuterR = fx.baseLensRadius * Mth.lerp(burstStage, 0.82F, 0.35F) * fx.visualScale;
            einsteinWorldR = physOuterR * 0.18F * (1.0F - burstStage);
         }

         float outerRuv = Mth.clamp((physOuterR * projScale * 0.58F) / dist, 0.025F, 0.58F);
         float einsteinRuv = Mth.clamp((einsteinWorldR * projScale * 0.58F) / dist, 0.010F, outerRuv * 0.62F);

         StellarisPass.ScreenRect rect = StellarisPass.projectSphereRect(frame, cWorld, physOuterR * 1.32F);
         if (rect != null && rect.empty()) {
            continue;
         }

         LensItem item = LENS_POOL[used++];
         item.posRad[0] = cRel.x;
         item.posRad[1] = cRel.y;
         item.posRad[2] = cRel.z;
         item.posRad[3] = physOuterR;

         item.screen[0] = scrU;
         item.screen[1] = scrV;
         item.screen[2] = einsteinRuv;
         item.screen[3] = outerRuv;

         item.state[0] = pinch01;
         item.state[1] = burstStage;
         item.state[2] = alpha;
         item.state[3] = fx.seed01;

         item.axis[0] = (float)fx.pullAxis.x;
         item.axis[1] = (float)fx.pullAxis.y;
         item.axis[2] = (float)fx.pullAxis.z;
         item.axis[3] = dist;

         item.sortKey = dist - physOuterR;
         item.rect = rect;
         SORTED_LENSES.add(item);
      }

      if (SORTED_LENSES.isEmpty()) {
         lastWormholeCount = 0;
         lastOverlapSplits = 0;
         return;
      }

      // 严格按 (相机距离 - 球半径) 从远到近降序排序，截取当前画质上限
      SORTED_LENSES.sort((a, b) -> Float.compare(b.sortKey, a.sortKey));
      while (SORTED_LENSES.size() > maxLenses) {
         SORTED_LENSES.remove(SORTED_LENSES.size() - 1);
      }

      int n = SORTED_LENSES.size();
      lastWormholeCount = n;

      // 检测屏幕包围框是否存在任意两座虫洞重叠
      boolean hasOverlap = false;
      for (int i = 0; i < n && !hasOverlap; i++) {
         for (int j = i + 1; j < n; j++) {
            if (rectsOverlap(SORTED_LENSES.get(i).rect, SORTED_LENSES.get(j).rect)) {
               hasOverlap = true;
               break;
            }
         }
      }

      final float phase = StellarisPhaseState.bladePhase();
      final float tier = (float)quality.curvatureDetailTier();

      if (!hasOverlap || n == 1) {
         // 互不重叠（或单虫洞）：1 次合批 Pass 零回拷直出！
         lastOverlapSplits = 0;
         final float[] arrPos = new float[MAX_LENSES * 4];
         final float[] arrScr = new float[MAX_LENSES * 4];
         final float[] arrSt  = new float[MAX_LENSES * 4];
         final float[] arrAx  = new float[MAX_LENSES * 4];
         for (int i = 0; i < n; i++) {
            LensItem it = SORTED_LENSES.get(i);
            System.arraycopy(it.posRad, 0, arrPos, i * 4, 4);
            System.arraycopy(it.screen, 0, arrScr, i * 4, 4);
            System.arraycopy(it.state,  0, arrSt,  i * 4, 4);
            System.arraycopy(it.axis,   0, arrAx,  i * 4, 4);
         }
         final int finalN = n;
         out.add(StellarisPass.scene(
            () -> StellarisShaders.curvatureWormhole,
            shader -> {
               shader.safeGetUniform("BladePhase").set(phase, 0.0F, 0.0F, 0.0F);
               shader.safeGetUniform("WormholeMeta").set((float)finalN, 1.0F, tier, 0.0F);
            },
            programId -> {
               StellarisPipeline.uploadVec4Array(programId, "WormholePosRad", arrPos);
               StellarisPipeline.uploadVec4Array(programId, "WormholeScreen", arrScr);
               StellarisPipeline.uploadVec4Array(programId, "WormholeState", arrSt);
               StellarisPipeline.uploadVec4Array(programId, "WormholeAxis", arrAx);
            }
         ));
      } else {
         // 存在屏幕重叠：严格按由远及近逐座发射带 scissorRect 的局部回拷乒乓 Pass！
         // 远虫洞先写 sceneB（含其扭曲世界与爱因斯坦环 outEmit），近虫洞读 sceneB 二次折射，100% 杜绝相互吞噬！
         lastOverlapSplits = n;
         for (int i = 0; i < n; i++) {
            LensItem it = SORTED_LENSES.get(i);
            final float[] arrPos = new float[MAX_LENSES * 4];
            final float[] arrScr = new float[MAX_LENSES * 4];
            final float[] arrSt  = new float[MAX_LENSES * 4];
            final float[] arrAx  = new float[MAX_LENSES * 4];
            System.arraycopy(it.posRad, 0, arrPos, 0, 4);
            System.arraycopy(it.screen, 0, arrScr, 0, 4);
            System.arraycopy(it.state,  0, arrSt,  0, 4);
            System.arraycopy(it.axis,   0, arrAx,  0, 4);
            out.add(StellarisPass.sceneScissored(
               () -> StellarisShaders.curvatureWormhole,
               shader -> {
                  shader.safeGetUniform("BladePhase").set(phase, 0.0F, 0.0F, 0.0F);
                  shader.safeGetUniform("WormholeMeta").set(1.0F, 1.0F, tier, 0.0F);
               },
               programId -> {
                  StellarisPipeline.uploadVec4Array(programId, "WormholePosRad", arrPos);
                  StellarisPipeline.uploadVec4Array(programId, "WormholeScreen", arrScr);
                  StellarisPipeline.uploadVec4Array(programId, "WormholeState", arrSt);
                  StellarisPipeline.uploadVec4Array(programId, "WormholeAxis", arrAx);
               },
               it.rect
            ));
         }
      }
   }

   private static boolean rectsOverlap(StellarisPass.ScreenRect a, StellarisPass.ScreenRect b) {
      if (a == null || b == null) {
         return true;
      }
      return !(a.maxU() < b.minU() || b.maxU() < a.minU() || a.maxV() < b.minV() || b.maxV() < a.minV());
   }

   // ───────────────────────────── Stage 4c RIPPLE：注入 GPU 2D Verlet 脉冲与 BALANCED 解析波环 ─────────────────────────────

   @Override
   public void collectRippleRequests(FxFrame frame, StellarisQuality.Spec quality, StellarisRippleRequest out) {
      if (quality.curvatureDetailTier() <= 0) {
         return;
      }
      float t = this.age(frame.partialTick);
      Vec3 c = this.resolveCenter(frame.partialTick);

      // 1. 在崩断首帧一次性向 GPU 2D Verlet 波动方程注入高能墨西哥帽环形波源
      if (!this.rippleImpulseInjected && t >= this.pinchTicks) {
         this.rippleImpulseInjected = true;
         float dist = Math.max(1.5F, frame.rel(c).length());
         float screenRad = Mth.clamp(0.45F / dist, 0.026F, 0.095F);
         float amp = (this.primaryFx ? 1.55F : 1.15F) * Mth.clamp(14.0F / dist, 0.55F, 1.35F);
         out.addImpulse(c, screenRad, amp, this.seed01);
      }

      // 2. 同步提供解析引力波环描述符（供 BALANCED 档零 FBO 优雅降级使用）
      float waveDur = this.debugSlowMo ? 38.0F : 20.0F;
      if (t >= this.pinchTicks && t <= this.pinchTicks + waveDur) {
         float prog = Mth.clamp((t - this.pinchTicks) / waveDur, 0.0F, 1.0F);
         float easeOut = 1.0F - (1.0F - prog) * (1.0F - prog);
         float worldR = Mth.lerp(easeOut, 0.65F, 7.6F * this.visualScale);
         float strength = (1.0F - prog) * (1.0F - prog) * this.cancelAlpha(frame.partialTick);
         out.addAnalyticRing(c, worldR, strength, prog);
      }
   }

   // ───────────────────────────── 光学终幕、冲击帧、FOV 冲压与震屏 ─────────────────────────────

   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      float t = this.age(frame.partialTick);
      Vec3 c = this.resolveCenter(frame.partialTick);
      float dist = Math.max(1.0F, frame.rel(c).length());
      float distAtten = Mth.clamp(1.0F - (dist - 8.0F) / 38.0F, 0.15F, 1.0F);
      float alpha = this.cancelAlpha(frame.partialTick) * distAtten;

      if (t < this.pinchTicks) {
         // 捏缩吸气：轻微负向 FOV 吸缩 + 克制冰青星芒
         float p = Mth.clamp(t / (float)this.pinchTicks, 0.0F, 1.0F);
         if (this.primaryFx) {
            optics.addFovKick(-0.042F * p * p * alpha);
         }
         optics.addAnamorphicStreak((0.28F + 0.42F * p) * alpha, 2.25F, 0x45EEFF);
         optics.enableAutoExposure(0.45F * alpha, 0.48F, 0.56F, 0.58F);
         return;
      }

      float postT = t - this.pinchTicks;
      float burstFade = 1.0F - Mth.clamp(postT / 10.0F, 0.0F, 1.0F);
      if (burstFade > 0.01F) {
         // 引爆首拍 10-tap 落点径向缩放模糊 + 色差 + FOV 正向弹开 + 变形星芒
         optics.addZoomBlur(frame, c, 0.48F * burstFade * burstFade * alpha);
         optics.addAberration(0.42F * burstFade * alpha);
         optics.addAnamorphicStreak(0.88F * burstFade * alpha, 1.85F, 0xFFE296);
         optics.enableAutoExposure(0.68F * burstFade * alpha, 0.46F, 0.48F, 0.65F);

         if (this.primaryFx) {
            optics.addFovKick(0.068F * burstFade * burstFade * alpha);
            // 单次冰青 Hold-Frame（仅主虫洞触发，防群怪叠刷）
            if (!this.holdTriggered && this.impactAllowedForThis && postT <= 1.2F) {
               this.holdTriggered = true;
               optics.triggerHoldFrame(0.36F * alpha, 0.60F, 0x8EF7FF, "CURVATURE_COLLAPSE");
            }
            // D3 合规 2 拍时空晶裂冲击帧（0 ~ 3.5 tick）
            if (this.impactAllowedForThis && postT <= 3.5F) {
               float impStr = (1.0F - postT / 3.5F) * 0.92F * alpha;
               optics.requestImpactFrame(ImpactFrameSequencer.Preset.CURVATURE_COLLAPSE, postT / 20.0F, impStr);
            }
         }
      }
   }

   @Override
   public float shake(FxFrame frame) {
      float t = this.age(frame.partialTick);
      if (t < this.pinchTicks) {
         return 0.0F;
      }
      float post = t - this.pinchTicks;
      if (post > 9.0F) {
         return 0.0F;
      }
      float dist = frame.rel(this.resolveCenter(frame.partialTick)).length();
      float distAtten = Mth.clamp(1.0F - (dist - 10.0F) / 42.0F, 0.0F, 1.0F);
      float env = (1.0F - post / 9.0F);
      return (this.primaryFx ? 0.56F : 0.28F) * env * env * distAtten * this.cancelAlpha(frame.partialTick);
   }
}
