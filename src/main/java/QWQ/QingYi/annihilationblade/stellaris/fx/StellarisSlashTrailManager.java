package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisBladeRenderTypes;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisClock;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.entity.EntitySlashEffect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import QWQ.QingYi.annihilationblade.stellaris.fx.star_sea.StarSeaVeilManager;
/**
 * 无尽星空三阶段立体刀光与挥砍弧管理器（Step 3.5）：
 * <ol>
 *   <li>接收 {@code StellarisBladeRenderer} 实时捕捉的 FOV 校正三维刀尖/刀根轨迹，高速挥砍自动织出深空暗核 + 星海双脊 + 雅可比折射；</li>
 *   <li>免 Mixin 自动捕捉归属无尽星空持刀者的 {@link EntitySlashEffect}，成对生成<b>主星海月牙弧 + 微倾角（±7.5°）伴生极细星轨弧</b>建立震撼立体交叉感；</li>
 *   <li>自动沿活跃斩弧外缘抛洒切向高速 TBO {@code VELOCITY_STREAK} 与 {@code DIAMOND_CRYSTAL} 星屑，并在斩击首帧注入克制的瞬时微变形水平星芒。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisSlashTrailManager {
   public static final StellarisSlashTrailManager INSTANCE = new StellarisSlashTrailManager();

   private static final int MAX_LIVE_ARCS = 24;
   private static final int MAX_POINTS_PER_ARC = 24;

   static final class LiveArc {
      final List<Vec3> tips = new ArrayList<>(MAX_POINTS_PER_ARC);
      final List<Vec3> bases = new ArrayList<>(MAX_POINTS_PER_ARC);
      final float bornSec;
      final float durationSec;
      final float energyBoost;
      final float warpStrength;
      final float chromaSpread;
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
      int particleStep;

      LiveArc(float bornSec, float durationSec, float energyBoost, float warpStrength, float chromaSpread, boolean kinematicSweep, boolean companionArc) {
         this.bornSec = bornSec;
         this.durationSec = Math.max(0.12F, durationSec);
         this.energyBoost = energyBoost;
         this.warpStrength = warpStrength;
         this.chromaSpread = chromaSpread;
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
         float in = Math.min(1.0F, p / 0.10F);
         float rem = 1.0F - Math.max(0.0F, (p - 0.22F) / 0.78F);
         return in * rem * rem;
      }

      Vec3 approxCenter() {
         if (this.center != null) {
            return this.center;
         }
         if (this.tips.isEmpty()) {
            return Vec3.ZERO;
         }
         return this.tips.get(this.tips.size() / 2);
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

   @Nullable private StellarisSlashTrailFx activeEffect;
   private float microStreakPeakSec = -10.0F;
   private float microStreakPeakAmp;
   private int interceptedVanillaSlashes;

   private StellarisSlashTrailManager() {
   }

   public void recordBladeEdgeSample(int stackKey, Vec3 tipWorld, Vec3 baseWorld, boolean firstPerson) {
      this.recordBladeEdgeSample(stackKey, tipWorld, baseWorld, tipWorld.subtract(baseWorld), firstPerson);
   }

   /**
    * 记录实时刀尖/刀根三维轨迹与玩家局部挥刀动量采样点。
    * <p>
    * 使用 {@code momentumPos}（第一人称为视角局部刀尖、第三人称为相对刀根方向向量）计算挥刀动量，
    * 彻底剥离玩家走路、奔跑、坠落与转视角带来的世界位移噪声，防止护手法阵环抖动。
    */
   public void recordBladeEdgeSample(int stackKey, Vec3 tipWorld, Vec3 baseWorld, Vec3 momentumPos, boolean firstPerson) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.isPaused()) {
         return;
      }
      float now = StellarisClock.renderTimeSeconds();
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
            double localMove = momentumPos.distanceTo(tr.prevMomentumPos);
            double localSpeed = localMove / dt;
            double tipMove = tipWorld.distanceTo(tr.prevTip);
            double worldSpeed = tipMove / dt;

            // 仅由局部挥刀速度驱动 momentum，并使用帧率无关指数平滑消除高/低帧率抖动
            double baseThresh = firstPerson ? 3.0 : 2.6;
            double fullSpan = firstPerson ? 12.5 : 11.0;
            float instantMomentum = (float)Math.max(0.0, Math.min(1.0, (localSpeed - baseThresh) / fullSpan));
            float smoothAlpha = 1.0F - (float)Math.exp(-dt * 12.0);
            tr.momentum += (instantMomentum - tr.momentum) * smoothAlpha;
            if (tr.momentum < 0.002F) {
               tr.momentum = 0.0F;
            }
            if (firstPerson) {
               StellarisBladeRenderTypes.setSwingMomentum(tr.momentum);
            }

            // 第一人称改以局部挥刀速度触发刀光，避免单纯疾跑误刷挥砍弧
            double triggerSpeed = firstPerson ? 4.6 : 6.2;
            double effectiveSpeed = firstPerson ? localSpeed : worldSpeed;
            if (effectiveSpeed >= triggerSpeed && tipMove >= 0.05 && tipMove <= 5.5) {
               if (tr.activeArc == null || tr.activeArc.sealed || (now - tr.activeArc.lastSampleSec) > 0.095F) {
                  tr.activeArc = new LiveArc(now, 0.36F, 0.78F, 0.90F, 0.78F, false, false);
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
            tr.momentum *= 0.82F;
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

   public void tick(ClientLevel level) {
      float now = StellarisClock.renderTimeSeconds();
      float maxMomentum = 0.0F;
      var trIt = this.stackTrackers.values().iterator();
      while (trIt.hasNext()) {
         StackTracker tr = trIt.next();
         tr.momentum *= 0.88F;
         if (tr.momentum > maxMomentum) {
            maxMomentum = tr.momentum;
         }
         if (now - tr.prevSec > 3.0F) {
            trIt.remove();
         }
      }
      StellarisBladeRenderTypes.setSwingMomentum(maxMomentum);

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

      if (level == null) {
         this.trackedSlashEntities.clear();
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      if (mc.player != null) {
         AABB searchBox = mc.player.getBoundingBox().inflate(48.0);
         List<EntitySlashEffect> slashes = level.getEntitiesOfClass(EntitySlashEffect.class, searchBox);
         for (EntitySlashEffect slash : slashes) {
            Entity owner = slash.getOwner();
            if (owner == null) {
               owner = slash.getShooter();
            }
            if (owner instanceof LivingEntity living && InfinityStellarisItemSupport.isHoldingInfinityStellaris(living)) {
               this.onEntitySlashObserved(slash);
            }
         }
         if (this.trackedSlashEntities.size() > 128) {
            this.trackedSlashEntities.clear();
         }
      }

      if (!this.liveArcs.isEmpty()) {
         this.ensureEffectAlive();
      }
   }

   /** 立即登记归属无尽星空的 {@link EntitySlashEffect}（支持 Mixin 0 帧零延迟触发与 tick 扫描幂等去重）。 */
   public void onEntitySlashObserved(@Nullable EntitySlashEffect slash) {
      if (slash == null) {
         return;
      }
      int id = slash.getId();
      if (this.trackedSlashEntities.contains(id)) {
         return;
      }
      this.trackedSlashEntities.add(id);
      this.spawnEntitySlashArc(slash, StellarisClock.renderTimeSeconds());
      this.ensureEffectAlive();
   }

   /** 记录一次原版 SlashEffectRenderer 定向静默拦截（供调试面板观测）。 */
   public void recordVanillaSlashIntercepted() {
      this.interceptedVanillaSlashes++;
   }

   public int interceptedVanillaSlashes() {
      return this.interceptedVanillaSlashes;
   }

   /** 返回当前极克制的斩击瞬时微变形水平星芒强度（仅持续 ~0.22s，上限 0.28F）。 */
   public float currentMicroStreakStrength() {
      float elapsed = StellarisClock.renderTimeSeconds() - this.microStreakPeakSec;
      if (elapsed < 0.0F || elapsed > 0.24F) {
         return 0.0F;
      }
      float k = 1.0F - (elapsed / 0.24F);
      return this.microStreakPeakAmp * k * k;
   }

   private void triggerMicroStreak(float amp) {
      this.microStreakPeakSec = StellarisClock.renderTimeSeconds();
      this.microStreakPeakAmp = Math.max(this.microStreakPeakAmp * 0.5F, Math.min(0.28F, amp));
   }

   /** 沿活跃主斩弧外锋抛洒高速切向 TBO 星丝与菱晶碎钻（克制优雅、强化空间动势）。 */
   public void emitSlashParticles(StellarisParticles particles) {
      if (this.liveArcs.isEmpty()) {
         return;
      }
      float now = StellarisClock.renderTimeSeconds();
      for (int i = 0; i < this.liveArcs.size(); i++) {
         LiveArc arc = this.liveArcs.get(i);
         if (arc.companionArc || now < arc.bornSec || arc.expired(now)) {
            continue;
         }
         float p = (now - arc.bornSec) / arc.durationSec;
         if (p > 0.62F) {
            continue;
         }
         arc.particleStep++;
         if (arc.kinematicSweep && arc.center != null && arc.axisU != null && arc.axisV != null) {
            float headFrac = (float)(1.0 - Math.pow(1.0 - Math.min(1.0F, p / 0.34F), 3.0));
            for (int k = 0; k < 3; k++) {
               float t = Math.max(0.05F, headFrac - k * 0.14F);
               float ang = arc.startAng + arc.sweepAng * t;
               float ca = (float)Math.cos(ang);
               float sa = (float)Math.sin(ang);
               double rx = arc.axisU.x * ca + arc.axisV.x * sa;
               double ry = arc.axisU.y * ca + arc.axisV.y * sa;
               double rz = arc.axisU.z * ca + arc.axisV.z * sa;
               // 沿斩弧切向高速甩出
               double tx = -arc.axisU.x * sa + arc.axisV.x * ca;
               double ty = -arc.axisU.y * sa + arc.axisV.y * ca;
               double tz = -arc.axisU.z * sa + arc.axisV.z * ca;
               double rad = arc.outerR * (0.86 + 0.18 * ((arc.particleStep + k) % 3) * 0.5);
               double px = arc.center.x + rx * rad;
               double py = arc.center.y + ry * rad;
               double pz = arc.center.z + rz * rad;
               float spd = 0.24F + 0.12F * k;
               boolean streak = ((arc.particleStep + k) & 1) == 0;
               particles.spawn(
                  px, py, pz,
                  (float)(tx * spd + rx * 0.06), (float)(ty * spd + ry * 0.06 + 0.015), (float)(tz * spd + rz * 0.06),
                  arc.center.x, arc.center.y, arc.center.z,
                  0.0F, 1.0F, 0.0F, 0.15F,
                  streak ? 0.065F : 0.036F, 0.08F,
                  (k == 0) ? 0xD8FCFF : ((k == 1) ? 0x2CEEFF : 0x8E74FF),
                  streak ? 3.2F : 2.6F,
                  10 + k * 3,
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  streak ? StellarisParticles.Shape.VELOCITY_STREAK : StellarisParticles.Shape.DIAMOND_CRYSTAL
               );
            }
         } else if (arc.tips.size() >= 2 && (arc.particleStep & 1) == 0) {
            Vec3 tip = arc.tips.get(arc.tips.size() - 1);
            Vec3 prev = arc.tips.get(arc.tips.size() - 2);
            Vec3 vel = tip.subtract(prev).scale(0.32);
            particles.spawn(
               tip.x, tip.y, tip.z,
               (float)vel.x, (float)vel.y + 0.01F, (float)vel.z,
               tip.x, tip.y, tip.z,
               0.0F, 1.0F, 0.0F, 0.1F,
               0.045F, 0.08F, 0x5CEEFF, 2.6F, 10,
               StellarisParticles.Operator.ZERO_G_DRIFT,
               StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
      }
   }

   /** 供 {@code /stellaris debug test slash} 调用：生成 3 组立体双层交叉星海斩弧。 */
   public void spawnShowcaseSlashes(Vec3 center, Vec3 lookDir) {
      float now = StellarisClock.renderTimeSeconds();
      Vec3 fwd = lookDir.lengthSqr() > 1.0E-5 ? lookDir.normalize() : new Vec3(0.0, 0.0, 1.0);
      Vec3 worldUp = Math.abs(fwd.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
      Vec3 right = fwd.cross(worldUp).normalize();
      Vec3 up = right.cross(fwd).normalize();

      // 1. 水平主横斩 + 微倾伴生星轨弧
      this.spawnPairedCrescent(
         center,
         right,
         fwd.scale(0.95).add(up.scale(0.31)).normalize(),
         1.35F, 3.85F, -1.68F, 3.36F, now, 1.25F, 0.98F, 1.0F, 0.94F
      );
      // 2. 48° 右上斜劈（验证任意非水平仰角下 2×2 UV 雅可比折射）
      Vec3 diagU = right.scale(0.67).add(up.scale(0.74)).normalize();
      Vec3 diagV = fwd.scale(0.92).add(right.scale(-0.28)).add(up.scale(0.25)).normalize();
      this.spawnPairedCrescent(
         center.add(0.0, 0.25, 0.0),
         diagU, diagV,
         1.22F, 3.55F, -1.58F, 3.16F, now + 0.14F, 1.25F, 0.94F, 1.0F, 0.92F
      );
      // 3. 反向竖挑十字斩
      Vec3 vertU = up.scale(0.88).add(right.scale(-0.47)).normalize();
      Vec3 vertV = fwd;
      this.spawnPairedCrescent(
         center.add(0.0, -0.15, 0.0),
         vertU, vertV,
         1.12F, 3.35F, -1.52F, 3.04F, now + 0.28F, 1.25F, 0.92F, 1.0F, 0.90F
      );
      this.triggerMicroStreak(0.26F);
      this.ensureEffectAlive();
   }

   private void spawnEntitySlashArc(EntitySlashEffect slash, float nowSec) {
      float yawRad = (float)Math.toRadians(-slash.getYRot() - 90.0F);
      float pitchRad = (float)Math.toRadians(slash.getXRot());
      float rollRad = (float)Math.toRadians(slash.getRotationRoll());

      org.joml.Quaternionf q = new org.joml.Quaternionf()
         .rotateY(yawRad)
         .rotateZ(pitchRad)
         .rotateX(rollRad);
      org.joml.Vector3f u = new org.joml.Vector3f(1.0F, 0.0F, 0.0F).rotate(q);
      org.joml.Vector3f v = new org.joml.Vector3f(0.0F, 0.0F, 1.0F).rotate(q);

      float size = Math.max(1.25F, slash.getBaseSize() * 1.52F);
      float duration = Math.max(0.32F, slash.getLifetime() * 0.05F + 0.16F);
      float offsetRad = (float)Math.toRadians(slash.getRotationOffset());

      Vec3 center = slash.position();
      Vec3 axisU = new Vec3(u.x, u.y, u.z);
      Vec3 axisV = new Vec3(v.x, v.y, v.z);
      float innerR = size * 0.40F;
      float outerR = size * 1.24F;
      float startAng = offsetRad - 1.58F;
      float sweepAng = 3.06F;

      this.spawnPairedCrescent(
         center,
         axisU,
         axisV,
         innerR,
         outerR,
         startAng,
         sweepAng,
         nowSec,
         duration,
         0.92F,
         0.98F,
         0.88F
      );
      this.triggerMicroStreak(0.22F);

      // Step 3.7 模式 A：上报主斩弧中脊控制点，0.85s 连斩窗口内自第 2 刀起自动编织滞空立体星海绸带
      Entity owner = slash.getOwner();
      if (owner == null) {
         owner = slash.getShooter();
      }
      int ownerId = owner != null ? owner.getId() : -1;
      Vec3 uNorm = axisU.normalize();
      Vec3 vNorm = axisV.normalize();
      double midR = outerR * 0.82;
      List<Vec3> veilStrand = new ArrayList<>(11);
      for (int i = 0; i <= 10; i++) {
         float frac = i / 10.0F;
         float ang = startAng + sweepAng * frac;
         double ca = Math.cos(ang);
         double sa = Math.sin(ang);
         veilStrand.add(new Vec3(
            center.x + (uNorm.x * ca + vNorm.x * sa) * midR,
            center.y + (uNorm.y * ca + vNorm.y * sa) * midR,
            center.z + (uNorm.z * ca + vNorm.z * sa) * midR
         ));
      }
      StarSeaVeilManager.INSTANCE.onSlashArcObserved(ownerId, veilStrand, center, outerR);
   }

   /** 成对生成：主宽深空星海月牙弧 + 微倾角（7.5°）极细切伦科夫伴生星轨辅助弧，建立震撼 3D 立体层次！ */
   private void spawnPairedCrescent(
      Vec3 center, Vec3 axisU, Vec3 axisV,
      float innerR, float outerR, float startAng, float sweepAng,
      float bornSec, float durationSec, float energyBoost, float warpStrength, float chromaSpread
   ) {
      Vec3 uNorm = axisU.normalize();
      Vec3 vNorm = axisV.normalize();
      this.spawnKinematicCrescent(center, uNorm, vNorm, innerR, outerR, startAng, sweepAng, bornSec, durationSec, energyBoost, warpStrength, chromaSpread, false);

      // 构造绕主斩面法线微倾 7.5° 的立体伴生星轨细弧（半径外扩 1.07x，宽度更窄更凌厉，低暗核权重不遮主弧）
      Vec3 planeN = uNorm.cross(vNorm);
      if (planeN.lengthSqr() > 1.0E-5) {
         planeN = planeN.normalize();
         float tilt = 0.132F; // ~7.5°
         Vec3 compV = vNorm.scale(Math.cos(tilt)).add(planeN.scale(Math.sin(tilt))).normalize();
         float compOuter = outerR * 1.07F;
         float compInner = outerR * 0.86F;
         this.spawnKinematicCrescent(
            center.add(planeN.scale(0.05)),
            uNorm, compV,
            compInner, compOuter,
            startAng + 0.08F, sweepAng * 0.94F,
            bornSec + 0.02F, durationSec * 0.88F,
            energyBoost * 0.85F, 0.22F, chromaSpread * 0.8F, true
         );
      }
   }

   private void spawnKinematicCrescent(
      Vec3 center, Vec3 axisU, Vec3 axisV,
      float innerR, float outerR, float startAng, float sweepAng,
      float bornSec, float durationSec, float energyBoost, float warpStrength, float chromaSpread, boolean companion
   ) {
      LiveArc arc = new LiveArc(bornSec, durationSec, energyBoost, warpStrength, chromaSpread, true, companion);
      arc.center = center;
      arc.axisU = axisU.normalize();
      arc.axisV = axisV.normalize();
      arc.innerR = innerR;
      arc.outerR = outerR;
      arc.startAng = startAng;
      arc.sweepAng = sweepAng;
      this.addArc(arc);
   }

   private void addArc(LiveArc arc) {
      while (this.liveArcs.size() >= MAX_LIVE_ARCS) {
         LiveArc removed = this.liveArcs.remove(0);
         for (StackTracker tr : this.stackTrackers.values()) {
            if (tr.activeArc == removed) {
               tr.activeArc = null;
            }
         }
      }
      this.liveArcs.add(arc);
   }

   private void ensureEffectAlive() {
      if (this.activeEffect == null || this.activeEffect.finished() || this.activeEffect.isCancelling()) {
         this.activeEffect = new StellarisSlashTrailFx();
         StellarisManager.add(this.activeEffect);
      } else {
         this.activeEffect.extendLife(20);
      }
   }

   public boolean hasActiveArcs() {
      return !this.liveArcs.isEmpty();
   }

   public int activeArcCount() {
      return this.liveArcs.size();
   }

   public boolean buildFrameMesh(FxFrame frame, StellarisArcMeshBuilder meshBuilder) {
      if (this.liveArcs.isEmpty()) {
         return false;
      }
      float now = StellarisClock.renderTimeSeconds();
      meshBuilder.beginFrame();
      boolean any = false;

      for (int i = 0; i < this.liveArcs.size(); i++) {
         LiveArc arc = this.liveArcs.get(i);
         if (now < arc.bornSec || arc.expired(now)) {
            continue;
         }
         float fade = arc.lifeFade(now);
         if (fade <= 0.002F) {
            continue;
         }
         double dist = arc.approxCenter().distanceTo(frame.camera);
         if (dist > 140.0) {
            continue;
         }
         int lodSegs = StellarisArcMeshBuilder.chooseLodSegments(dist);

         if (arc.kinematicSweep && arc.center != null && arc.axisU != null && arc.axisV != null) {
            float p = Math.max(0.0F, Math.min(1.0F, (now - arc.bornSec) / arc.durationSec));
            float headFrac = (float)(1.0 - Math.pow(1.0 - Math.min(1.0F, p / 0.32F), 3.0));
            float tailFrac = Math.max(0.0F, (p - 0.34F) / 0.66F) * 0.58F;
            if (headFrac <= tailFrac + 0.04F) {
               continue;
            }
            arc.tips.clear();
            arc.bases.clear();
            int ctrlCount = 14;
            for (int k = 0; k < ctrlCount; k++) {
               float t = tailFrac + (headFrac - tailFrac) * (k / (float)(ctrlCount - 1));
               float ang = arc.startAng + arc.sweepAng * t;
               float ca = (float)Math.cos(ang);
               float sa = (float)Math.sin(ang);
               float kNorm = k / (float)(ctrlCount - 1);
               // 前沿饱满锋利、尾部收尖的星穹弯月包络
               float crescent = (float)Math.pow(Math.sin(Math.PI * Math.pow(kNorm, 0.82)), 0.78);
               float rOut = arc.outerR * (0.94F + 0.08F * crescent);
               float rIn = arc.outerR - (arc.outerR - arc.innerR) * (0.24F + 0.76F * crescent);
               double dx = arc.axisU.x * ca + arc.axisV.x * sa;
               double dy = arc.axisU.y * ca + arc.axisV.y * sa;
               double dz = arc.axisU.z * ca + arc.axisV.z * sa;
               arc.tips.add(new Vec3(arc.center.x + dx * rOut, arc.center.y + dy * rOut, arc.center.z + dz * rOut));
               arc.bases.add(new Vec3(arc.center.x + dx * rIn, arc.center.y + dy * rIn, arc.center.z + dz * rIn));
            }
            meshBuilder.addDualRailArc(frame.camera, arc.tips, arc.bases, fade, arc.energyBoost, arc.warpStrength, arc.chromaSpread, lodSegs);
            any = true;
         } else if (arc.tips.size() >= 2) {
            meshBuilder.addDualRailArc(frame.camera, arc.tips, arc.bases, fade, arc.energyBoost, arc.warpStrength, arc.chromaSpread, lodSegs);
            any = true;
         }
      }

      return any && meshBuilder.finishAndUpload() != null;
   }

   public void clear() {
      this.liveArcs.clear();
      this.trackedSlashEntities.clear();
      this.stackTrackers.clear();
      this.activeEffect = null;
      this.microStreakPeakSec = -10.0F;
      this.microStreakPeakAmp = 0.0F;
   }
}
