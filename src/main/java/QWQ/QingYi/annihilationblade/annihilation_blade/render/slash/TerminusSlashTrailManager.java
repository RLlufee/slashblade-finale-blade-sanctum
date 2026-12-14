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
 * 湮灭之刃三阶段「空间玻璃撕裂」居合刀光管理器（Step T2.4）。
 * <p>
 * <ul>
 *   <li>接收 {@link TerminusBladeRenderer} 实时捕捉的三维刀尖/刀根轨迹，剥离步行平移噪声并平滑输出挥刀动量；</li>
 *   <li>拦截归属湮灭之刃的 {@link EntitySlashEffect}，成对生成<b>主空间撕裂斩弧 + ±6.5° 纤细回声切线</b>，
 *       并联动触发第一人称手腕收劲回弹与顺斩向电影镜头微倾；</li>
 *   <li>提供 {@link #spawnDebugShowcaseArc} 供 {@code /terminus debug test slash} 慢赏对比。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusSlashTrailManager implements TerminusBladeRenderer.BladeEdgeSink {
   public static final TerminusSlashTrailManager INSTANCE = new TerminusSlashTrailManager();

   private static final int MAX_LIVE_ARCS = 24;
   private static final int MAX_POINTS_PER_ARC = 24;

   static final class LiveArc {
      final List<Vec3> tips = new ArrayList<>(MAX_POINTS_PER_ARC);
      final List<Vec3> bases = new ArrayList<>(MAX_POINTS_PER_ARC);
      final float bornSec;
      final float durationSec;
      final float energyBoost;
      final float warpStrength;
      final boolean kinematicSweep;
      final boolean companionArc;
      @Nullable Vec3 center;
      @Nullable Vec3 axisU;
      @Nullable Vec3 axisV;
      float innerR;
      float outerR;
      float startAng;
      float sweepAng;
      float lastSampleSec;
      boolean sealed;
      int particleCursor;

      LiveArc(float bornSec, float durationSec, float energyBoost, float warpStrength, boolean kinematicSweep, boolean companionArc) {
         this.bornSec = bornSec;
         this.durationSec = Math.max(0.12F, durationSec);
         this.energyBoost = energyBoost;
         this.warpStrength = warpStrength;
         this.kinematicSweep = kinematicSweep;
         this.companionArc = companionArc;
         this.lastSampleSec = bornSec;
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

   private static final class StackTracker {
      @Nullable LiveArc activeArc;
      @Nullable Vec3 prevTip;
      @Nullable Vec3 prevBase;
      @Nullable Vec3 prevMomentumPos;
      float prevSec;
      float momentum;
   }

   private final List<LiveArc> liveArcs = new ArrayList<>(MAX_LIVE_ARCS);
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
      float now = EngineClock.renderTimeSeconds();
      StackTracker tr = this.stackTrackers.get(stackKey);
      if (tr == null) {
         if (this.stackTrackers.size() >= 12) {
            this.stackTrackers.clear();
         }
         tr = new StackTracker();
         this.stackTrackers.put(stackKey, tr);
      }

      if (tr.prevTip != null && tr.prevBase != null && tr.prevMomentumPos != null) {
         float dt = now - tr.prevSec;
         if (dt > 0.0005F && dt < 0.20F) {
            double localSpeed = momentumPos.distanceTo(tr.prevMomentumPos) / dt;
            double tipMove = tipWorld.distanceTo(tr.prevTip);
            double worldSpeed = tipMove / dt;

            double baseThresh = firstPerson ? 2.9 : 2.5;
            double fullSpan = firstPerson ? 12.0 : 10.5;
            float instant = (float)Math.max(0.0, Math.min(1.0, (localSpeed - baseThresh) / fullSpan));
            float smooth = 1.0F - (float)Math.exp(-dt * 13.0);
            tr.momentum += (instant - tr.momentum) * smooth;
            if (tr.momentum < 0.002F) {
               tr.momentum = 0.0F;
            }
            if (firstPerson) {
               TerminusPhaseState.setSwingMomentum(tr.momentum);
            }

            double triggerSpeed = firstPerson ? 4.5 : 6.0;
            double effSpeed = firstPerson ? localSpeed : worldSpeed;
            if (effSpeed >= triggerSpeed && tipMove >= 0.05 && tipMove <= 5.5) {
               if (tr.activeArc == null || tr.activeArc.sealed || (now - tr.activeArc.lastSampleSec) > 0.095F) {
                  tr.activeArc = new LiveArc(now, 0.34F, 0.92F, 0.88F, false, false);
                  tr.activeArc.tips.add(tr.prevTip);
                  tr.activeArc.bases.add(tr.prevBase);
                  this.addArc(tr.activeArc);
               }
               if (tr.activeArc.tips.size() < MAX_POINTS_PER_ARC) {
                  tr.activeArc.tips.add(tipWorld);
                  tr.activeArc.bases.add(baseWorld);
               } else {
                  tr.activeArc.tips.remove(0);
                  tr.activeArc.bases.remove(0);
                  tr.activeArc.tips.add(tipWorld);
                  tr.activeArc.bases.add(baseWorld);
               }
               tr.activeArc.lastSampleSec = now;
               this.ensureEffectAlive();
            } else if (tr.activeArc != null && (now - tr.activeArc.lastSampleSec) > 0.085F) {
               tr.activeArc.sealed = true;
               tr.activeArc = null;
            }
         } else if (dt >= 0.20F || dt < -0.05F) {
            tr.momentum *= 0.80F;
            if (tr.activeArc != null) {
               tr.activeArc.sealed = true;
               tr.activeArc = null;
            }
         }
      }
      tr.prevTip = tipWorld;
      tr.prevBase = baseWorld;
      tr.prevMomentumPos = momentumPos;
      tr.prevSec = now;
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

      // 严格匹配 SlashBlade EntitySlashEffect 局部旋转坐标系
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

      LiveArc mainArc = new LiveArc(now, duration, 1.38F, 1.0F, true, false);
      mainArc.center = center;
      mainArc.axisU = planeU;
      mainArc.axisV = planeV;
      mainArc.innerR = innerR;
      mainArc.outerR = outerR;
      mainArc.startAng = offsetRad - 1.48F * sweepDir;
      mainArc.sweepAng = 2.56F * sweepDir;
      this.addArc(mainArc);

      // ±6.5° 伴生纤细空间回声切线（强化居合断界立体层次）
      float tiltRad = (float)Math.toRadians(6.5F * sweepDir);
      Vec3 compV = planeV.scale(Mth.cos(tiltRad)).add(planeN.scale(Mth.sin(tiltRad))).normalize();
      LiveArc compArc = new LiveArc(now + 0.015F, 0.38F, 1.12F, 0.45F, true, true);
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

      LiveArc mainArc = new LiveArc(now, 2.40F, 1.48F, 1.0F, true, false);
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
      LiveArc compArc = new LiveArc(now, 2.25F, 1.18F, 0.50F, true, true);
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
      float maxMomentum = 0.0F;
      var trIt = this.stackTrackers.values().iterator();
      while (trIt.hasNext()) {
         StackTracker tr = trIt.next();
         tr.momentum *= 0.86F;
         if (tr.momentum > maxMomentum) {
            maxMomentum = tr.momentum;
         }
         if (now - tr.prevSec > 3.0F) {
            trIt.remove();
         }
      }
      TerminusPhaseState.setSwingMomentum(maxMomentum);

      Iterator<LiveArc> it = this.liveArcs.iterator();
      while (it.hasNext()) {
         LiveArc arc = it.next();
         if (arc.expired(now)) {
            for (StackTracker tr : this.stackTrackers.values()) {
               if (tr.activeArc == arc) {
                  tr.activeArc = null;
               }
            }
            it.remove();
         }
      }
      if (this.liveArcs.isEmpty()) {
         this.debugLibOverride = -1.0F;
         this.debugBpOverride = -1.0F;
      }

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
   }

   void emitSlashParticles(GpuParticles particles) {
      if (this.liveArcs.isEmpty()) {
         return;
      }
      float now = EngineClock.renderTimeSeconds();
      float lib = this.effectiveLiberation();
      float bp = this.effectiveBlueprint();
      int colCyan = (bp > 0.5F) ? 0xF5FAFF : 0x32E6FF;
      int colAccent = (bp > 0.5F) ? 0xB8CBE8 : ((lib > 0.4F) ? 0xF53ED8 : 0x5C2EE8);

      for (int i = 0; i < this.liveArcs.size(); i++) {
         LiveArc arc = this.liveArcs.get(i);
         if (arc.companionArc || !arc.kinematicSweep || arc.center == null || arc.axisU == null || arc.axisV == null) {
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
         Vec3 tan = arc.axisU.scale(-sn).add(arc.axisV.scale(cs)).scale(arc.sweepAng >= 0.0F ? 1.0 : -1.0);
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
   }

   boolean buildFrameMesh(FxFrame frame, TerminusSlashArcMeshBuilder builder) {
      return builder.buildAndUpload(frame, this.liveArcs, EngineClock.renderTimeSeconds());
   }

   boolean hasActiveArcs() {
      return !this.liveArcs.isEmpty();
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
      this.trackedSlashEntities.clear();
      this.stackTrackers.clear();
      this.activeEffect = null;
      this.debugLibOverride = -1.0F;
      this.debugBpOverride = -1.0F;
      this.microStreakPeakAmp = 0.0F;
   }
}
