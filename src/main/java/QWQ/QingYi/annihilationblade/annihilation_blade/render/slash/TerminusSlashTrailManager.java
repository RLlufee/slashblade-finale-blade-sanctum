package QWQ.QingYi.annihilationblade.annihilation_blade.render.slash;

import QWQ.QingYi.annihilationblade.annihilation_blade.item.AnnihilationBladeItemSupport;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusBladeRenderer;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.pose.TerminusCameraDynamics;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.pose.TerminusFirstPersonHandDynamics;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.entity.EntitySlashEffect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃三阶段「空间玻璃撕裂」居合刀光管理器（Step T2.4 连续逐点丝带重构版）。
 * <p>
 * <ul>
 *   <li><b>连续逐点刀尖丝带（{@link RibbonTrail}）</b>：彻底废除按 {@code bornSec} 到点整条强杀机制，
 *       每个采样点独立计时衰减，并在 30/60/144/240 FPS 下基于累积位移采样 + 实时锚头紧贴刀锋；
 *       平时走路/归鞘移动时平滑拉出纤细优雅的冷青空间流光带，高速挥斩瞬间无缝拓宽为满刃宽空间玻璃撕裂拖尾，全程 100% 不断流；</li>
 *   <li><b>原生斩击实体升格（{@link LiveArc}）</b>：拦截归属湮灭之刃的 {@link EntitySlashEffect}，
 *       成对生成主空间撕裂斩弧 + ±6.5° 纤细回声切线，并联动第一人称手腕收劲回弹与电影镜头微倾；</li>
 *   <li>提供 {@link #spawnDebugShowcaseArc} 供 {@code /terminus debug test slash} 慢赏对比。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusSlashTrailManager implements TerminusBladeRenderer.BladeEdgeSink {
   public static final TerminusSlashTrailManager INSTANCE = new TerminusSlashTrailManager();

   private static final int MAX_LIVE_ARCS = 24;
   private static final int MAX_DETACHED_RIBBONS = 12;
   static final int MAX_RIBBON_POINTS = 40;

   private static final double MIN_START_SPEED = 0.72;
   private static final double MIN_CONTINUE_SPEED = 0.42;
   private static final double SAMPLE_MIN_SPACING = 0.032;
   private static final float SAMPLE_MAX_INTERVAL_SEC = 0.018F;
   private static final double TELEPORT_BREAK_DIST = 4.2;

   /** 运动学大月牙斩弧（由 EntitySlashEffect 拦截或 debug 指令生成）。 */
   static final class LiveArc {
      final float bornSec;
      final float durationSec;
      final float energyBoost;
      final float warpStrength;
      final boolean companionArc;
      @Nullable Vec3 center;
      @Nullable Vec3 axisU;
      @Nullable Vec3 axisV;
      float innerR;
      float outerR;
      float startAng;
      float sweepAng;
      int particleCursor;

      LiveArc(float bornSec, float durationSec, float energyBoost, float warpStrength, boolean companionArc) {
         this.bornSec = bornSec;
         this.durationSec = Math.max(0.12F, durationSec);
         this.energyBoost = energyBoost;
         this.warpStrength = warpStrength;
         this.companionArc = companionArc;
      }

      boolean expired(float nowSec) {
         return (nowSec - this.bornSec) >= this.durationSec;
      }

      float lifeFade(float nowSec) {
         float p = (nowSec - this.bornSec) / this.durationSec;
         if (p <= 0.0F) {
            return 1.0F;
         }
         if (p >= 1.0F) {
            return 0.0F;
         }
         float in = Math.min(1.0F, p / 0.08F);
         float rem = 1.0F - Math.max(0.0F, (p - 0.24F) / 0.76F);
         return in * rem * rem;
      }
   }

   /** 零 GC 连续逐点刀尖丝带：每点各自记录诞生时刻、能量、宽度比例与扭曲权重，永不因总寿命到点把活跃挥刀整条斩断。 */
   static final class RibbonTrail {
      final double[] tipX = new double[MAX_RIBBON_POINTS];
      final double[] tipY = new double[MAX_RIBBON_POINTS];
      final double[] tipZ = new double[MAX_RIBBON_POINTS];
      final double[] baseX = new double[MAX_RIBBON_POINTS];
      final double[] baseY = new double[MAX_RIBBON_POINTS];
      final double[] baseZ = new double[MAX_RIBBON_POINTS];
      final float[] sampleSec = new float[MAX_RIBBON_POINTS];
      final float[] energy = new float[MAX_RIBBON_POINTS];
      final float[] warp = new float[MAX_RIBBON_POINTS];
      int count;
      float lifetimeSec = 0.30F;

      // 实时渲染锚头（确保 144/240 FPS 亚帧位移期间丝带前端始终紧贴刀尖，0 像素脱节）
      boolean hasLiveHead;
      double headTipX, headTipY, headTipZ;
      double headBaseX, headBaseY, headBaseZ;
      float headSec;
      float headEnergy;
      float headWarp;
      int particleStep;

      void pushPoint(Vec3 tip, Vec3 base, float sec, float e, float w) {
         if (this.count >= MAX_RIBBON_POINTS) {
            int keep = MAX_RIBBON_POINTS - 1;
            System.arraycopy(this.tipX, 1, this.tipX, 0, keep);
            System.arraycopy(this.tipY, 1, this.tipY, 0, keep);
            System.arraycopy(this.tipZ, 1, this.tipZ, 0, keep);
            System.arraycopy(this.baseX, 1, this.baseX, 0, keep);
            System.arraycopy(this.baseY, 1, this.baseY, 0, keep);
            System.arraycopy(this.baseZ, 1, this.baseZ, 0, keep);
            System.arraycopy(this.sampleSec, 1, this.sampleSec, 0, keep);
            System.arraycopy(this.energy, 1, this.energy, 0, keep);
            System.arraycopy(this.warp, 1, this.warp, 0, keep);
            this.count = keep;
         }
         int idx = this.count++;
         this.tipX[idx] = tip.x;
         this.tipY[idx] = tip.y;
         this.tipZ[idx] = tip.z;
         this.baseX[idx] = base.x;
         this.baseY[idx] = base.y;
         this.baseZ[idx] = base.z;
         this.sampleSec[idx] = sec;
         this.energy[idx] = e;
         this.warp[idx] = w;
      }

      void setLiveHead(Vec3 tip, Vec3 base, float sec, float e, float w) {
         this.hasLiveHead = true;
         this.headTipX = tip.x;
         this.headTipY = tip.y;
         this.headTipZ = tip.z;
         this.headBaseX = base.x;
         this.headBaseY = base.y;
         this.headBaseZ = base.z;
         this.headSec = sec;
         this.headEnergy = e;
         this.headWarp = w;
      }

      double distanceToLastTip(Vec3 tip) {
         if (this.count <= 0) {
            return Double.MAX_VALUE;
         }
         int last = this.count - 1;
         double dx = tip.x - this.tipX[last];
         double dy = tip.y - this.tipY[last];
         double dz = tip.z - this.tipZ[last];
         return Math.sqrt(dx * dx + dy * dy + dz * dz);
      }

      float lastSampleSec() {
         return this.count > 0 ? this.sampleSec[this.count - 1] : -1000.0F;
      }

      void pruneExpired(float nowSec) {
         int drop = 0;
         while (drop < this.count && (nowSec - this.sampleSec[drop]) >= this.lifetimeSec) {
            drop++;
         }
         if (drop > 0) {
            int remain = this.count - drop;
            if (remain > 0) {
               System.arraycopy(this.tipX, drop, this.tipX, 0, remain);
               System.arraycopy(this.tipY, drop, this.tipY, 0, remain);
               System.arraycopy(this.tipZ, drop, this.tipZ, 0, remain);
               System.arraycopy(this.baseX, drop, this.baseX, 0, remain);
               System.arraycopy(this.baseY, drop, this.baseY, 0, remain);
               System.arraycopy(this.baseZ, drop, this.baseZ, 0, remain);
               System.arraycopy(this.sampleSec, drop, this.sampleSec, 0, remain);
               System.arraycopy(this.energy, drop, this.energy, 0, remain);
               System.arraycopy(this.warp, drop, this.warp, 0, remain);
            }
            this.count = remain;
         }
         if (this.hasLiveHead && (nowSec - this.headSec) >= this.lifetimeSec) {
            this.hasLiveHead = false;
         }
      }

      int renderPointCount() {
         if (this.count == 0) {
            return 0;
         }
         if (!this.hasLiveHead) {
            return this.count;
         }
         int last = this.count - 1;
         double dx = this.headTipX - this.tipX[last];
         double dy = this.headTipY - this.tipY[last];
         double dz = this.headTipZ - this.tipZ[last];
         return (dx * dx + dy * dy + dz * dz) > 1.6E-5 ? (this.count + 1) : this.count;
      }

      boolean hasRenderableStrip() {
         return this.renderPointCount() >= 2;
      }

      RibbonTrail snapshotDetached() {
         RibbonTrail copy = new RibbonTrail();
         copy.count = this.count;
         copy.lifetimeSec = this.lifetimeSec;
         if (this.count > 0) {
            System.arraycopy(this.tipX, 0, copy.tipX, 0, this.count);
            System.arraycopy(this.tipY, 0, copy.tipY, 0, this.count);
            System.arraycopy(this.tipZ, 0, copy.tipZ, 0, this.count);
            System.arraycopy(this.baseX, 0, copy.baseX, 0, this.count);
            System.arraycopy(this.baseY, 0, copy.baseY, 0, this.count);
            System.arraycopy(this.baseZ, 0, copy.baseZ, 0, this.count);
            System.arraycopy(this.sampleSec, 0, copy.sampleSec, 0, this.count);
            System.arraycopy(this.energy, 0, copy.energy, 0, this.count);
            System.arraycopy(this.warp, 0, copy.warp, 0, this.count);
         }
         if (this.hasLiveHead) {
            copy.setLiveHead(
               new Vec3(this.headTipX, this.headTipY, this.headTipZ),
               new Vec3(this.headBaseX, this.headBaseY, this.headBaseZ),
               this.headSec, this.headEnergy, this.headWarp
            );
         }
         return copy;
      }

      void clear() {
         this.count = 0;
         this.hasLiveHead = false;
      }
   }

   private static final class StackTracker {
      final RibbonTrail ribbon = new RibbonTrail();
      @Nullable Vec3 prevTip;
      @Nullable Vec3 prevBase;
      @Nullable Vec3 prevMomentumPos;
      float prevSec;
      float momentum;
      float smoothTrailSpeed;
      float smoothEnergy = 0.58F;
      float smoothWidthRatio = 0.40F;
      float smoothWarp;
      boolean ribbonActive;
   }

   private final List<LiveArc> liveArcs = new ArrayList<>(MAX_LIVE_ARCS);
   private final List<RibbonTrail> detachedRibbons = new ArrayList<>(MAX_DETACHED_RIBBONS);
   private final List<RibbonTrail> frameRibbonList = new ArrayList<>(20);
   private final IntOpenHashSet trackedSlashEntities = new IntOpenHashSet(32);
   private final Int2ObjectOpenHashMap<StackTracker> stackTrackers = new Int2ObjectOpenHashMap<>(8);

   @Nullable private TerminusSlashTrailFx activeEffect;
   private float microStreakPeakSec = -10.0F;
   private float microStreakPeakAmp;
   private int interceptedVanillaSlashes;

   // 调试展示相位覆写（-1 表示跟随实时相变）
   private float debugLibOverride = -1.0F;
   private float debugBpOverride = -1.0F;

   private TerminusSlashTrailManager() {
   }

   @Override
   public void accept(int stackKey, Vec3 tipWorld, Vec3 baseWorld, Vec3 momentumPos, boolean firstPerson) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.isPaused()) {
         return;
      }
      if (this.recordSampleAtTime(stackKey, tipWorld, baseWorld, momentumPos, firstPerson, EngineClock.renderTimeSeconds())) {
         this.ensureEffectAlive();
      }
   }

   /**
    * 确定性刀尖/刀根连续采样内核（公开同包供生产字节码单元测试在 30/60/144/240 FPS 下验证 0 断流）。
    *
    * @return 本次更新后该刀存在可渲染刀光丝带则返回 {@code true}
    */
   boolean recordSampleAtTime(
      int stackKey, Vec3 tipWorld, Vec3 baseWorld, Vec3 momentumPos, boolean firstPerson, float now
   ) {
      StackTracker tr = this.stackTrackers.get(stackKey);
      if (tr == null) {
         if (this.stackTrackers.size() >= 12) {
            this.stackTrackers.clear();
         }
         tr = new StackTracker();
         this.stackTrackers.put(stackKey, tr);
      }

      tr.ribbon.pruneExpired(now);

      if (tr.prevTip != null && tr.prevBase != null && tr.prevMomentumPos != null) {
         float dt = now - tr.prevSec;
         if (dt > 0.0005F && dt < 0.25F) {
            double localSpeed = momentumPos.distanceTo(tr.prevMomentumPos) / dt;
            double tipMove = tipWorld.distanceTo(tr.prevTip);
            double worldSpeed = tipMove / dt;

            // 1. 战斗挥刀动量仅由相对局部挥速驱动（保证走路不误触发刀身战斗解放相变）
            double baseThresh = firstPerson ? 2.8 : 2.4;
            double fullSpan = firstPerson ? 11.5 : 10.0;
            float instantMomentum = (float)Math.max(0.0, Math.min(1.0, (localSpeed - baseThresh) / fullSpan));
            float smoothM = 1.0F - (float)Math.exp(-dt * 13.0);
            tr.momentum += (instantMomentum - tr.momentum) * smoothM;
            if (tr.momentum < 0.002F) {
               tr.momentum = 0.0F;
            }
            if (firstPerson) {
               TerminusPhaseState.setSwingMomentum(tr.momentum);
            }

            // 2. 瞬移保护（如断空闪现或传送 > 4.2m）：分离旧丝带让其原地自然淡出，绝不跨图拉丝
            if (tipMove > TELEPORT_BREAK_DIST || (tr.ribbon.count > 0 && tr.ribbon.distanceToLastTip(tipWorld) > TELEPORT_BREAK_DIST)) {
               this.detachTrackerRibbon(tr);
               tr.smoothTrailSpeed = 0.0F;
               tr.ribbonActive = false;
            } else {
               // 3. 连续丝带速度门控：平时走路/归鞘移动（worldSpeed）与主动挥砍（localSpeed）皆无缝衔接
               double rawTrailSpeed = Math.max(localSpeed, worldSpeed);
               float speedSmooth = 1.0F - (float)Math.exp(-dt * (rawTrailSpeed > tr.smoothTrailSpeed ? 22.0 : 12.0));
               tr.smoothTrailSpeed += ((float)rawTrailSpeed - tr.smoothTrailSpeed) * speedSmooth;

               // 带迟滞的启停门控，避免速度恰好卡在临界值时反复通断
               boolean shouldFlow = tr.ribbonActive
                  ? (tr.smoothTrailSpeed >= MIN_CONTINUE_SPEED)
                  : (tr.smoothTrailSpeed >= MIN_START_SPEED);
               tr.ribbonActive = shouldFlow;

               if (shouldFlow) {
                  // 根据挥速与行走态平滑过渡：走路/归鞘呈纤细清冷流光，挥砍瞬间拓宽满刃空间撕裂带
                  float walkRatio = Mth.clamp((tr.smoothTrailSpeed - 0.72F) / 4.80F, 0.0F, 1.0F);
                  float swingRatio = Mth.clamp(Math.max(tr.momentum, (float)((localSpeed - 2.6) / 7.5)), 0.0F, 1.0F);
                  float targetEnergy = 0.56F + walkRatio * 0.24F + swingRatio * 0.66F;
                  float targetWidth = firstPerson
                     ? (0.28F + walkRatio * 0.10F + swingRatio * 0.62F)
                     : (0.36F + walkRatio * 0.14F + swingRatio * 0.50F);
                  float targetWarp = swingRatio > 0.22F ? Mth.clamp((swingRatio - 0.22F) / 0.65F, 0.0F, 0.92F) : 0.0F;

                  float blend = 1.0F - (float)Math.exp(-dt * 18.0);
                  tr.smoothEnergy += (targetEnergy - tr.smoothEnergy) * blend;
                  tr.smoothWidthRatio += (targetWidth - tr.smoothWidthRatio) * blend;
                  tr.smoothWarp += (targetWarp - tr.smoothWarp) * blend;
                  tr.ribbon.lifetimeSec = 0.28F + swingRatio * 0.12F;

                  Vec3 effBase = tipWorld.lerp(baseWorld, tr.smoothWidthRatio);
                  if (tr.ribbon.count == 0) {
                     Vec3 prevEffBase = tr.prevTip.lerp(tr.prevBase, tr.smoothWidthRatio);
                     tr.ribbon.pushPoint(tr.prevTip, prevEffBase, Math.max(0.0F, now - dt), tr.smoothEnergy * 0.85F, tr.smoothWarp);
                     tr.ribbon.pushPoint(tipWorld, effBase, now, tr.smoothEnergy, tr.smoothWarp);
                  } else {
                     // 基于累积位移（相对上一已入队控制点）采样，144/240 FPS 绝不丢弃亚帧微位移！
                     double distFromLast = tr.ribbon.distanceToLastTip(tipWorld);
                     float sinceLast = now - tr.ribbon.lastSampleSec();
                     if (distFromLast >= SAMPLE_MIN_SPACING || sinceLast >= SAMPLE_MAX_INTERVAL_SEC) {
                        tr.ribbon.pushPoint(tipWorld, effBase, now, tr.smoothEnergy, tr.smoothWarp);
                     }
                  }
                  tr.ribbon.setLiveHead(tipWorld, effBase, now, tr.smoothEnergy, tr.smoothWarp);
               }
            }
         } else if (dt >= 0.25F || dt < -0.05F) {
            tr.momentum *= 0.80F;
            tr.smoothTrailSpeed = 0.0F;
            tr.ribbonActive = false;
            this.detachTrackerRibbon(tr);
         }
      }

      tr.prevTip = tipWorld;
      tr.prevBase = baseWorld;
      tr.prevMomentumPos = momentumPos;
      tr.prevSec = now;
      return tr.ribbon.hasRenderableStrip();
   }

   private void detachTrackerRibbon(StackTracker tr) {
      if (tr.ribbon.hasRenderableStrip()) {
         if (this.detachedRibbons.size() >= MAX_DETACHED_RIBBONS) {
            this.detachedRibbons.remove(0);
         }
         this.detachedRibbons.add(tr.ribbon.snapshotDetached());
      }
      tr.ribbon.clear();
   }

   /** 拦截归属湮灭之刃的原生 {@link EntitySlashEffect}，升格为主空间撕裂斩弧 + ±6.5° 回声伴生切线。 */
   public void onEntitySlashObserved(EntitySlashEffect slash) {
      if (slash == null) {
         return;
      }
      if (!this.trackedSlashEntities.add(slash.getId())) {
         return;
      }
      float now = EngineClock.renderTimeSeconds();
      Vec3 center = slash.position();
      float yawRad = (float)Math.toRadians(-slash.getYRot() - 90.0F);
      float pitchRad = (float)Math.toRadians(slash.getXRot());
      float rollRad = (float)Math.toRadians(slash.getRotationRoll());
      float offsetRad = (float)Math.toRadians(slash.getRotationOffset());

      org.joml.Quaternionf q = new org.joml.Quaternionf()
         .rotateY(yawRad)
         .rotateZ(pitchRad)
         .rotateX(rollRad);
      org.joml.Vector3f u = new org.joml.Vector3f(1.0F, 0.0F, 0.0F).rotate(q);
      org.joml.Vector3f v = new org.joml.Vector3f(0.0F, 0.0F, 1.0F).rotate(q);

      Vec3 planeU = new Vec3(u.x, u.y, u.z).normalize();
      Vec3 planeV = new Vec3(v.x, v.y, v.z).normalize();
      Vec3 planeN = planeU.cross(planeV).normalize();

      float baseScale = Math.max(1.15F, slash.getBaseSize() * 1.48F);
      float outerR = Mth.clamp(baseScale * 1.28F, 1.65F, 5.20F);
      float innerR = outerR * 0.42F;
      float duration = Math.max(0.32F, slash.getLifetime() * 0.05F + 0.16F);
      float sweepDir = (slash.getId() & 1) == 0 ? 1.0F : -1.0F;

      LiveArc mainArc = new LiveArc(now, duration, 1.38F, 1.0F, false);
      mainArc.center = center;
      mainArc.axisU = planeU;
      mainArc.axisV = planeV;
      mainArc.innerR = innerR;
      mainArc.outerR = outerR;
      mainArc.startAng = offsetRad - 1.48F * sweepDir;
      mainArc.sweepAng = 2.56F * sweepDir;
      this.addArc(mainArc);

      float tiltRad = (float)Math.toRadians(6.5F * sweepDir);
      Vec3 compV = planeV.scale(Mth.cos(tiltRad)).add(planeN.scale(Mth.sin(tiltRad))).normalize();
      LiveArc compArc = new LiveArc(now + 0.015F, 0.38F, 1.12F, 0.45F, true);
      compArc.center = center.add(planeN.scale(0.06 * sweepDir));
      compArc.axisU = planeU;
      compArc.axisV = compV;
      compArc.innerR = outerR * 0.84F;
      compArc.outerR = outerR * 1.10F;
      compArc.startAng = -1.18F * sweepDir;
      compArc.sweepAng = 2.42F * sweepDir;
      this.addArc(compArc);

      this.microStreakPeakSec = now;
      this.microStreakPeakAmp = Math.max(this.microStreakPeakAmp, 0.58F);

      Minecraft mc = Minecraft.getInstance();
      Entity owner = slash.getOwner() != null ? slash.getOwner() : slash.getShooter();
      if (mc.player != null && owner != null && owner.getId() == mc.player.getId()) {
         TerminusCameraDynamics.INSTANCE.kickSlashTilt(sweepDir, 0.78F);
         TerminusFirstPersonHandDynamics.INSTANCE.kickSlashRecoil(0.75F);
      }

      this.debugLibOverride = -1.0F;
      this.debugBpOverride = -1.0F;
      this.ensureEffectAlive();
   }

   /** 供 {@code /terminus debug test slash [idle|awakened|blueprint]} 在玩家前方生成 2.4s 慢赏空间撕裂刀光弧。 */
   public void spawnDebugShowcaseArc(Player player, float liberation, float blueprint) {
      float now = EngineClock.renderTimeSeconds();
      Vec3 look = player.getLookAngle().normalize();
      Vec3 worldUp = Math.abs(look.y) < 0.94 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
      Vec3 right = look.cross(worldUp).normalize();
      Vec3 up = right.cross(look).normalize();
      Vec3 center = player.getEyePosition().add(look.scale(2.85));

      float tilt = (float)Math.toRadians(22.0F);
      Vec3 planeU = look;
      Vec3 planeV = right.scale(Mth.cos(tilt)).add(up.scale(Mth.sin(tilt))).normalize();
      Vec3 planeN = planeU.cross(planeV).normalize();

      LiveArc mainArc = new LiveArc(now, 2.40F, 1.48F, 1.0F, false);
      mainArc.center = center;
      mainArc.axisU = planeU;
      mainArc.axisV = planeV;
      mainArc.innerR = 1.15F;
      mainArc.outerR = 2.65F;
      mainArc.startAng = -1.32F;
      mainArc.sweepAng = 2.64F;
      this.addArc(mainArc);

      float echoTilt = (float)Math.toRadians(-7.0F);
      Vec3 compV = planeV.scale(Mth.cos(echoTilt)).add(planeN.scale(Mth.sin(echoTilt))).normalize();
      LiveArc compArc = new LiveArc(now, 2.25F, 1.18F, 0.50F, true);
      compArc.center = center.add(planeN.scale(0.09));
      compArc.axisU = planeU;
      compArc.axisV = compV;
      compArc.innerR = 2.25F;
      compArc.outerR = 2.90F;
      compArc.startAng = -1.20F;
      compArc.sweepAng = 2.48F;
      this.addArc(compArc);

      this.debugLibOverride = liberation;
      this.debugBpOverride = blueprint;
      this.microStreakPeakSec = now;
      this.microStreakPeakAmp = 0.72F;
      this.ensureEffectAlive();
   }

   public void tick(@Nullable ClientLevel level) {
      float now = EngineClock.renderTimeSeconds();
      this.pruneAtTime(now);

      if (level == null) {
         this.trackedSlashEntities.clear();
         return;
      }
      if (this.trackedSlashEntities.size() > 96) {
         this.trackedSlashEntities.clear();
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.player != null) {
         AABB search = mc.player.getBoundingBox().inflate(48.0);
         List<EntitySlashEffect> slashes = level.getEntitiesOfClass(EntitySlashEffect.class, search);
         for (EntitySlashEffect slash : slashes) {
            Entity owner = slash.getOwner() != null ? slash.getOwner() : slash.getShooter();
            if (owner instanceof LivingEntity living && AnnihilationBladeItemSupport.isHoldingAnnihilationBlade(living)) {
               this.onEntitySlashObserved(slash);
            }
         }
      }
      if (this.hasActiveArcs()) {
         this.ensureEffectAlive();
      }
   }

   /** 同包确定性修剪入口（供单元测试与每 tick 调用，绝不强杀仍活跃的丝带）。 */
   void pruneAtTime(float now) {
      float maxMomentum = 0.0F;
      var trIt = this.stackTrackers.values().iterator();
      while (trIt.hasNext()) {
         StackTracker tr = trIt.next();
         tr.momentum *= 0.86F;
         if (tr.momentum > maxMomentum) {
            maxMomentum = tr.momentum;
         }
         tr.ribbon.pruneExpired(now);
         if (now - tr.prevSec > 3.0F && !tr.ribbon.hasRenderableStrip()) {
            trIt.remove();
         }
      }
      TerminusPhaseState.setSwingMomentum(maxMomentum);

      Iterator<RibbonTrail> dIt = this.detachedRibbons.iterator();
      while (dIt.hasNext()) {
         RibbonTrail r = dIt.next();
         r.pruneExpired(now);
         if (!r.hasRenderableStrip()) {
            dIt.remove();
         }
      }

      Iterator<LiveArc> it = this.liveArcs.iterator();
      while (it.hasNext()) {
         if (it.next().expired(now)) {
            it.remove();
         }
      }
      if (this.liveArcs.isEmpty()) {
         this.debugLibOverride = -1.0F;
         this.debugBpOverride = -1.0F;
      }
   }

   void emitSlashParticles(GpuParticles particles) {
      float now = EngineClock.renderTimeSeconds();
      float lib = this.effectiveLiberation();
      float bp = this.effectiveBlueprint();
      int colCyan = (bp > 0.5F) ? 0xF5FAFF : 0x32E6FF;
      int colAccent = (bp > 0.5F) ? 0xB8CBE8 : ((lib > 0.4F) ? 0xF53ED8 : 0x5C2EE8);

      for (int i = 0; i < this.liveArcs.size(); i++) {
         LiveArc arc = this.liveArcs.get(i);
         if (arc.companionArc || arc.center == null || arc.axisU == null || arc.axisV == null) {
            continue;
         }
         float fade = arc.lifeFade(now);
         if (fade < 0.25F) {
            continue;
         }
         arc.particleCursor++;
         if (arc.particleCursor > 8) {
            continue;
         }
         float frac = arc.particleCursor / 8.0F;
         float ang = arc.startAng + arc.sweepAng * frac;
         float cs = Mth.cos(ang), sn = Mth.sin(ang);
         Vec3 dir = arc.axisU.scale(cs).add(arc.axisV.scale(sn));
         Vec3 tan = arc.axisU.scale(-sn).add(arc.axisV.scale(cs)).scale(arc.sweepAng >= 0.0F ? 1.0F : -1.0F);
         Vec3 p = arc.center.add(dir.scale(arc.outerR * 0.96));
         Vec3 vel = tan.scale(0.18).add(dir.scale(0.06));
         boolean isShard = (arc.particleCursor & 1) == 0;
         particles.spawn(
            p.x, p.y, p.z,
            (float)vel.x, (float)vel.y, (float)vel.z,
            arc.center.x, arc.center.y, arc.center.z,
            0.0F, 1.0F, 0.0F, 0.12F,
            isShard ? 0.032F : 0.022F, 0.14F,
            isShard ? colCyan : colAccent,
            2.35F * fade, 14,
            GpuParticles.Operator.ZERO_G_DRIFT,
            isShard ? GpuParticles.Shape.DIAMOND_CRYSTAL : GpuParticles.Shape.VELOCITY_STREAK
         );
      }

      // 高速连续挥刀丝带沿刀尖抛洒克制的微缩冰晶与星丝
      for (StackTracker tr : this.stackTrackers.values()) {
         RibbonTrail r = tr.ribbon;
         if (r.count < 2 || tr.smoothEnergy < 0.95F) {
            continue;
         }
         r.particleStep++;
         if ((r.particleStep & 1) != 0) {
            continue;
         }
         int n = r.count;
         double tx = r.tipX[n - 1], ty = r.tipY[n - 1], tz = r.tipZ[n - 1];
         double vx = (tx - r.tipX[n - 2]) * 0.30;
         double vy = (ty - r.tipY[n - 2]) * 0.30 + 0.008;
         double vz = (tz - r.tipZ[n - 2]) * 0.30;
         particles.spawn(
            tx, ty, tz,
            (float)vx, (float)vy, (float)vz,
            tx, ty, tz,
            0.0F, 1.0F, 0.0F, 0.10F,
            0.024F, 0.10F,
            ((r.particleStep & 2) == 0) ? colCyan : colAccent,
            2.10F, 10,
            GpuParticles.Operator.ZERO_G_DRIFT,
            GpuParticles.Shape.VELOCITY_STREAK
         );
      }
   }

   boolean buildFrameMesh(FxFrame frame, TerminusSlashArcMeshBuilder builder) {
      float now = EngineClock.renderTimeSeconds();
      this.frameRibbonList.clear();
      for (StackTracker tr : this.stackTrackers.values()) {
         tr.ribbon.pruneExpired(now);
         if (tr.ribbon.hasRenderableStrip()) {
            this.frameRibbonList.add(tr.ribbon);
         }
      }
      for (int i = 0; i < this.detachedRibbons.size(); i++) {
         RibbonTrail r = this.detachedRibbons.get(i);
         r.pruneExpired(now);
         if (r.hasRenderableStrip()) {
            this.frameRibbonList.add(r);
         }
      }
      return builder.buildAndUpload(frame, this.liveArcs, this.frameRibbonList, now);
   }

   boolean hasActiveArcs() {
      if (!this.liveArcs.isEmpty() || !this.detachedRibbons.isEmpty()) {
         return true;
      }
      for (StackTracker tr : this.stackTrackers.values()) {
         if (tr.ribbon.hasRenderableStrip()) {
            return true;
         }
      }
      return false;
   }

   boolean hasActiveWarp() {
      if (!this.liveArcs.isEmpty()) {
         return true;
      }
      for (StackTracker tr : this.stackTrackers.values()) {
         if (tr.ribbon.hasRenderableStrip() && (tr.smoothWarp > 0.02F || tr.ribbon.headWarp > 0.02F)) {
            return true;
         }
      }
      for (int i = 0; i < this.detachedRibbons.size(); i++) {
         RibbonTrail r = this.detachedRibbons.get(i);
         if (r.hasRenderableStrip() && r.headWarp > 0.02F) {
            return true;
         }
      }
      return false;
   }

   int activeRibbonPointCount(int stackKey) {
      StackTracker tr = this.stackTrackers.get(stackKey);
      return tr != null ? tr.ribbon.renderPointCount() : 0;
   }

   int detachedRibbonCount() {
      return this.detachedRibbons.size();
   }

   float currentMicroStreakStrength() {
      float age = EngineClock.renderTimeSeconds() - this.microStreakPeakSec;
      if (age < 0.0F || age > 0.24F) {
         return 0.0F;
      }
      float k = 1.0F - age / 0.24F;
      return this.microStreakPeakAmp * k * k;
   }

   float effectiveLiberation() {
      return this.debugLibOverride >= 0.0F ? this.debugLibOverride : TerminusPhaseState.liberationPhase();
   }

   float effectiveBlueprint() {
      return this.debugBpOverride >= 0.0F ? this.debugBpOverride : TerminusPhaseState.blueprintPhase();
   }

   public void recordVanillaSlashIntercepted() {
      this.interceptedVanillaSlashes++;
   }

   public int interceptedVanillaSlashes() {
      return this.interceptedVanillaSlashes;
   }

   private void addArc(LiveArc arc) {
      if (this.liveArcs.size() >= MAX_LIVE_ARCS) {
         this.liveArcs.remove(0);
      }
      this.liveArcs.add(arc);
   }

   private void ensureEffectAlive() {
      if (this.activeEffect == null || this.activeEffect.finished()) {
         this.activeEffect = new TerminusSlashTrailFx();
         EngineManager.add(this.activeEffect);
      } else {
         this.activeEffect.extendLife(20);
      }
   }

   public void clear() {
      this.liveArcs.clear();
      this.detachedRibbons.clear();
      this.frameRibbonList.clear();
      this.trackedSlashEntities.clear();
      this.stackTrackers.clear();
      this.activeEffect = null;
      this.debugLibOverride = -1.0F;
      this.debugBpOverride = -1.0F;
      this.microStreakPeakAmp = 0.0F;
   }
}
