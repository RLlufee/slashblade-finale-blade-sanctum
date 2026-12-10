package QWQ.QingYi.annihilationblade.stellaris.fx.star_sea;

import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisClock;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.entity.EntityBlisteringSwords;
import mods.flammpfeil.slashblade.entity.EntityDrive;
import mods.flammpfeil.slashblade.entity.EntityHeavyRainSwords;
import mods.flammpfeil.slashblade.entity.EntitySpiralSwords;
import mods.flammpfeil.slashblade.entity.EntityStormSwords;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 立体体积星海光幕运行时数据结构与曲线/相变色辅助（Step 9.2 自 {@link StarSeaVeilManager} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class StarSeaVeilData {
   private StarSeaVeilData() {
   }

   enum SwordFamily {
      BASIC,
      BLISTERING,
      HEAVY_RAIN,
      STORM,
      SPIRAL
   }

   /** 活跃立体星海光幕面（支持动态双轨跟随、自适应星穹弧拱、快速淡出与 SE2 剪切坍缩波）。 */
   static final class VeilPanel {
      final int id;
      final StarSeaVeilManager.VeilMode mode;
      final List<Vec3> railA;
      final List<Vec3> railB;
      @Nullable final TrackedSword liveSwordA;
      @Nullable final TrackedSword liveSwordB;
      final boolean reverseB;
      final float bornSec;
      float durationSec;
      final float halfThickness;
      final float archHeight;
      final float energyScale;
      final float seed;
      final boolean emitStars;
      boolean protectedCustom;
      boolean hasStarKnot;
      // Step 9.4：共享中剑无缝焊接标记 + 骨架去重 + 动态混合远端分叉宽带阈值
      boolean seamA;
      boolean seamB;
      boolean drawRailASkeleton = true;
      boolean drawRailBSkeleton = true;
      boolean standaloneRibbon;
      float splitSpanStart = 5.4F;
      float splitSpanHard = 9.8F;
      float collapseStartSec = -1.0F;
      float collapseDurationSec = 0.0F;
      float quickFadeStartSec = -1.0F;
      float quickFadeDurationSec = 0.0F;

      VeilPanel(
         int id,
         StarSeaVeilManager.VeilMode mode,
         List<Vec3> railA,
         List<Vec3> railB,
         @Nullable TrackedSword liveSwordA,
         @Nullable TrackedSword liveSwordB,
         boolean reverseB,
         float bornSec,
         float durationSec,
         float halfThickness,
         float archHeight,
         float energyScale,
         float seed,
         boolean emitStars,
         boolean protectedCustom
      ) {
         this.id = id;
         this.mode = mode;
         this.railA = railA;
         this.railB = railB;
         this.liveSwordA = liveSwordA;
         this.liveSwordB = liveSwordB;
         this.reverseB = reverseB;
         this.bornSec = bornSec;
         this.durationSec = Math.max(0.25F, durationSec);
         this.halfThickness = halfThickness;
         this.archHeight = archHeight;
         this.energyScale = energyScale;
         this.seed = seed;
         this.emitStars = emitStars;
         this.protectedCustom = protectedCustom;
      }

      void syncLiveRails() {
         if (this.liveSwordA == null && this.liveSwordB == null) {
            return;
         }
         boolean hasA = this.liveSwordA != null && this.liveSwordA.trail.size() >= 2;
         boolean hasB = this.liveSwordB != null && this.liveSwordB.trail.size() >= 2;
         if (hasA && hasB) {
            double lenA = polylineLength(this.liveSwordA.trail);
            double lenB = polylineLength(this.liveSwordB.trail);
            double minLen = Math.min(lenA, lenB);
            // 若两柄幻影剑飞行长度差距悬殊（如一柄撞怪/撞墙提前停止），桥接段平滑截断至 minLen*1.20+1.6m，
            // 超出部分由长剑自动接续为单剑独立星海尾羽，彻底杜绝畸形斜梯形拉扯。
            double bridgeCap = Math.max(2.6, minLen * 1.20 + 1.6);
            if (lenA > bridgeCap + 0.85) {
               clipPolylineToLength(this.liveSwordA.trail, bridgeCap, this.railA);
               this.liveSwordA.overflowStartDist = (float)Math.max(0.4, bridgeCap - 0.8);
               this.liveSwordA.hasOverflowTail = true;
            } else {
               this.railA.clear();
               this.railA.addAll(this.liveSwordA.trail);
            }
            if (lenB > bridgeCap + 0.85) {
               clipPolylineToLength(this.liveSwordB.trail, bridgeCap, this.railB);
               this.liveSwordB.overflowStartDist = (float)Math.max(0.4, bridgeCap - 0.8);
               this.liveSwordB.hasOverflowTail = true;
            } else {
               this.railB.clear();
               this.railB.addAll(this.liveSwordB.trail);
            }
            if (this.reverseB) {
               Collections.reverse(this.railB);
            }
            return;
         }
         if (hasA) {
            this.railA.clear();
            this.railA.addAll(this.liveSwordA.trail);
         }
         if (hasB) {
            this.railB.clear();
            if (this.reverseB) {
               for (int i = this.liveSwordB.trail.size() - 1; i >= 0; i--) {
                  this.railB.add(this.liveSwordB.trail.get(i));
               }
            } else {
               this.railB.addAll(this.liveSwordB.trail);
            }
         }
      }

      boolean expired(float nowSec) {
         if (this.quickFadeStartSec >= 0.0F && (nowSec - this.quickFadeStartSec) >= this.quickFadeDurationSec) {
            return true;
         }
         if (this.collapseStartSec >= 0.0F && (nowSec - this.collapseStartSec) >= this.collapseDurationSec) {
            return true;
         }
         return (nowSec - this.bornSec) >= this.durationSec;
      }

      float lifeFade(float nowSec) {
         float p = (nowSec - this.bornSec) / this.durationSec;
         if (p <= 0.0F || p >= 1.0F) {
            return 0.0F;
         }
         // Step 3.8：诞生由织梭前锋（revealFront）推进、退场由噪声烧蚀（dissolveFront）侵蚀，lifeFade 仅做首尾安全包络
         float fadeIn = Math.min(1.0F, p / 0.04F);
         float tailGuard = 1.0F - Mth.clamp((p - 0.90F) / 0.10F, 0.0F, 1.0F);
         float base = fadeIn * tailGuard;
         if (this.quickFadeStartSec >= 0.0F) {
            float q = 1.0F - Mth.clamp((nowSec - this.quickFadeStartSec) / Math.max(0.10F, this.quickFadeDurationSec), 0.0F, 1.0F);
            base *= Math.min(1.0F, q / 0.18F);
         }
         if (this.collapseStartSec >= 0.0F) {
            float c = 1.0F - Mth.clamp((nowSec - this.collapseStartSec) / Math.max(0.05F, this.collapseDurationSec), 0.0F, 1.0F);
            base *= (0.35F + 0.65F * c);
         }
         return base;
      }

      /** 织幕诞生前锋（0..1.25）：0~0.35s 沿 u=0→1 炽亮电离织梭拉幕，>1.12 表示织梭电离余波已收束。 */
      float revealFront(float nowSec) {
         float age = Math.max(0.0F, nowSec - this.bornSec);
         if (this.mode == StarSeaVeilManager.VeilMode.SUMMONED_SWORD) {
            // 幻影剑双轨随飞行动态拉长，首 0.42s 叠加炽亮发射织梭追逐前沿
            float p = Mth.clamp(age / 0.42F, 0.0F, 1.0F);
            float ease = 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
            return 0.18F + ease * 1.05F;
         }
         if (age < 0.35F) {
            float p = age / 0.35F;
            return 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
         }
         float after = Mth.clamp((age - 0.35F) / 0.16F, 0.0F, 1.0F);
         return 1.0F + after * 0.24F;
      }

      /** 消散噪声烧蚀前锋（0..1）：驻留期为 0，末尾 34% 寿命或快速退场时按 3D 噪声阈值烧出星金/电紫燃边。 */
      float dissolveFront(float nowSec) {
         float d = 0.0F;
         float p = (nowSec - this.bornSec) / this.durationSec;
         if (p > 0.66F) {
            float t = Mth.clamp((p - 0.66F) / 0.34F, 0.0F, 1.0F);
            d = t * t * (3.0F - 2.0F * t);
         }
         if (this.quickFadeStartSec >= 0.0F) {
            float q = Mth.clamp((nowSec - this.quickFadeStartSec) / Math.max(0.12F, this.quickFadeDurationSec), 0.0F, 1.0F);
            d = Math.max(d, q);
         }
         return d;
      }

      float ageNormalized(float nowSec) {
         return Mth.clamp((nowSec - this.bornSec) / this.durationSec, 0.0F, 1.0F);
      }

      float collapseProgress(float nowSec) {
         if (this.collapseStartSec < 0.0F || this.collapseDurationSec <= 1.0E-4F) {
            return 0.0F;
         }
         return Mth.clamp((nowSec - this.collapseStartSec) / this.collapseDurationSec, 0.0F, 1.0F);
      }

      Vec3 approxCenter() {
         if (this.railA.isEmpty() || this.railB.isEmpty()) {
            return Vec3.ZERO;
         }
         Vec3 a = this.railA.get(this.railA.size() / 2);
         Vec3 b = this.railB.get(this.railB.size() / 2);
         return a.add(b).scale(0.5);
      }

      /** 计算拱桥/光幕中脊顶部世界坐标（供 Stage 4 世界重打光与焦散投影定位）。 */
      Vec3 apexWorldPos() {
         if (this.railA.size() < 2 || this.railB.size() < 2) {
            return this.approxCenter();
         }
         Vec3 a = samplePolyline(this.railA, 0.5F);
         Vec3 b = samplePolyline(this.railB, 0.5F);
         return a.lerp(b, 0.5).add(0.0, this.archHeight * 0.80, 0.0);
      }

      /** 计算当前织梭前锋（u ≈ revealFront）的世界坐标。 */
      Vec3 shuttleWorldPos(float nowSec) {
         float u = Mth.clamp(this.revealFront(nowSec), 0.0F, 1.0F);
         Vec3 a = samplePolyline(this.railA, u);
         Vec3 b = samplePolyline(this.railB, u);
         double lift = this.archHeight * Math.sin(Math.PI * u) * 0.80;
         return a.lerp(b, 0.5).add(0.0, lift, 0.0);
      }
   }

   /** 被星穹引擎追踪与升级的无尽星空幻影剑记录（含待机/飞行/钉入状态与平滑轨迹链）。 */
   static final class TrackedSword {
      final int entityId;
      final int ownerId;
      final SwordFamily family;
      final float seed;
      final List<Vec3> trail = new ArrayList<>(32);
      Vec3 renderPos = Vec3.ZERO;
      float yRot;
      float xRot;
      float roll;
      boolean hasHitEntity;
      float hitEntityYRot;
      float offsetYaw;
      boolean launched;
      boolean sealed;
      boolean pairedIntoVeil;
      boolean hasOverflowTail;
      float overflowStartDist;
      Vec3 launchDir = Vec3.ZERO;
      float launchedSec = -1.0F;
      float lastSeenSec;
      float sealedSec = -1.0F;
      boolean aliveInWorld = true;

      TrackedSword(int entityId, int ownerId, SwordFamily family, float seed, Vec3 initPos, float nowSec) {
         this.entityId = entityId;
         this.ownerId = ownerId;
         this.family = family;
         this.seed = seed;
         this.renderPos = initPos;
         this.lastSeenSec = nowSec;
      }

      void appendSample(Vec3 pos) {
         if (this.trail.isEmpty()) {
            this.trail.add(pos);
            return;
         }
         Vec3 last = this.trail.get(this.trail.size() - 1);
         double d2 = last.distanceToSqr(pos);
         if (d2 < 0.05 * 0.05) {
            return;
         }
         // 高速幻影剑单 tick 飞 3~4 格时自动线性加密中点，保障 Catmull-Rom 放样曲线紧贴飞轨
         if (d2 > 1.6 * 1.6 && this.trail.size() < 28) {
            int sub = Math.min(3, (int)Math.ceil(Math.sqrt(d2) / 1.1));
            for (int k = 1; k < sub; k++) {
               double f = k / (double)sub;
               this.trail.add(last.lerp(pos, f));
            }
         }
         if (this.trail.size() >= 30) {
            // 保留发射起点，压缩中段避免尾部被切短
            this.trail.remove(1);
         }
         this.trail.add(pos);
      }

      float stateValue() {
         if (this.hasHitEntity || (this.launched && this.sealed)) {
            return 1.0F;
         }
         return this.launched ? 0.5F : 0.0F;
      }
   }

   /** 纯客户端展示场悬浮星渊棱晶幻影剑（用于 /stellaris debug test veil）。 */
   static final class ShowcaseSword {
      final Vec3 pos;
      final float yRot;
      final float xRot;
      final float roll;
      final float seed;
      final float bornSec;
      final float durationSec;
      final boolean flyingStyle;

      ShowcaseSword(Vec3 pos, float yRot, float xRot, float roll, float seed, float bornSec, float durationSec, boolean flyingStyle) {
         this.pos = pos;
         this.yRot = yRot;
         this.xRot = xRot;
         this.roll = roll;
         this.seed = seed;
         this.bornSec = bornSec;
         this.durationSec = durationSec;
         this.flyingStyle = flyingStyle;
      }

      boolean expired(float now) {
         return (now - this.bornSec) >= this.durationSec;
      }

      float alpha(float now) {
         float p = (now - this.bornSec) / this.durationSec;
         if (p <= 0.0F || p >= 1.0F) {
            return 0.0F;
         }
         float in = Math.min(1.0F, p / 0.10F);
         float out = 1.0F - Math.max(0.0F, (p - 0.78F) / 0.22F);
         return in * out * out;
      }
   }

   static final class LastSlashStrand {
      final List<Vec3> points;
      final Vec3 center;
      final float bornSec;

      LastSlashStrand(List<Vec3> points, Vec3 center, float bornSec) {
         this.points = points;
         this.center = center;
         this.bornSec = bornSec;
      }
   }

   /** 模式 A 连斩双光幕接缝处的璀璨「星结」闪光（Step 3.8）。 */
   static final class StarKnot {
      final Vec3 pos;
      final float bornSec;
      final float durationSec;
      final float radius;
      final float seed;
      final boolean loopingPulse;

      StarKnot(Vec3 pos, float bornSec, float durationSec, float radius, float seed, boolean loopingPulse) {
         this.pos = pos;
         this.bornSec = bornSec;
         this.durationSec = Math.max(0.25F, durationSec);
         this.radius = radius;
         this.seed = seed;
         this.loopingPulse = loopingPulse;
      }

      boolean expired(float now) {
         return (now - this.bornSec) >= this.durationSec;
      }

      float strength(float now) {
         float p = (now - this.bornSec) / this.durationSec;
         if (p <= 0.0F || p >= 1.0F) {
            return 0.0F;
         }
         if (this.loopingPulse) {
            float cyc = (float)((now - this.bornSec) % 2.4F) / 2.4F;
            float env = Math.min(1.0F, p / 0.06F) * (1.0F - Mth.clamp((p - 0.88F) / 0.12F, 0.0F, 1.0F));
            float beat = 0.48F + 0.52F * (float)Math.pow(Math.max(0.0, Math.sin(Math.PI * Math.min(1.0F, cyc / 0.45F))), 2.0);
            return env * beat;
         }
         float in = Math.min(1.0F, p / 0.10F);
         float rem = 1.0F - Mth.clamp((p - 0.16F) / 0.84F, 0.0F, 1.0F);
         return in * rem * rem;
      }
   }

   /** 模式 B 幻影剑命中实体/方块瞬间爆出的 3D 电离冲击环（Step 3.8）。 */
   static final class ImpactRing {
      final Vec3 pos;
      final Vec3 axisDir;
      final float bornSec;
      final float durationSec;
      final float maxRadius;
      final float seed;
      final boolean loopingDemo;

      ImpactRing(Vec3 pos, Vec3 axisDir, float bornSec, float durationSec, float maxRadius, float seed, boolean loopingDemo) {
         this.pos = pos;
         this.axisDir = axisDir.lengthSqr() > 1.0E-5 ? axisDir.normalize() : new Vec3(0.0, 0.0, 1.0);
         this.bornSec = bornSec;
         this.durationSec = Math.max(0.22F, durationSec);
         this.maxRadius = maxRadius;
         this.seed = seed;
         this.loopingDemo = loopingDemo;
      }

      boolean expired(float now) {
         return (now - this.bornSec) >= this.durationSec;
      }

      float progress(float now) {
         if (this.loopingDemo) {
            float cyc = (float)(((now - this.bornSec) + this.seed * 1.4F) % 2.2F);
            return cyc < 0.58F ? (cyc / 0.58F) : -1.0F;
         }
         float p = (now - this.bornSec) / this.durationSec;
         return (p >= 0.0F && p <= 1.0F) ? p : -1.0F;
      }
   }

   /** 判定是否应反转第二条轨，以避免两条曲线在放样时交叉扭结成蝴蝶结。 */
   static boolean shouldReverseSecondRail(List<Vec3> a, List<Vec3> b) {
      Vec3 a0 = a.get(0);
      Vec3 a1 = a.get(a.size() - 1);
      Vec3 b0 = b.get(0);
      Vec3 b1 = b.get(b.size() - 1);
      double direct = a0.distanceTo(b0) + a1.distanceTo(b1);
      double reversed = a0.distanceTo(b1) + a1.distanceTo(b0);
      return reversed + 0.05 < direct;
   }

   static double avgRailSeparation(List<Vec3> a, List<Vec3> b) {
      Vec3 a0 = a.get(0);
      Vec3 am = a.get(a.size() / 2);
      Vec3 a1 = a.get(a.size() - 1);
      Vec3 b0 = b.get(0);
      Vec3 bm = b.get(b.size() / 2);
      Vec3 b1 = b.get(b.size() - 1);
      return (a0.distanceTo(b0) + am.distanceTo(bm) + a1.distanceTo(b1)) / 3.0;
   }

   static Vec3 samplePolyline(List<Vec3> pts, float t01) {
      int n = pts.size();
      if (n <= 1) {
         return pts.isEmpty() ? Vec3.ZERO : pts.get(0);
      }
      float s = Mth.clamp(t01, 0.0F, 1.0F) * (n - 1);
      int i0 = Math.min(n - 2, (int)Math.floor(s));
      return pts.get(i0).lerp(pts.get(i0 + 1), s - i0);
   }

   /** 计算三维折线总弧长（m）。 */
   static double polylineLength(List<Vec3> pts) {
      int n = pts.size();
      if (n < 2) {
         return 0.0;
      }
      double sum = 0.0;
      for (int i = 1; i < n; i++) {
         sum += pts.get(i - 1).distanceTo(pts.get(i));
      }
      return sum;
   }

   /** 将三维折线按精确弧长截断到 maxLen（m），写入目标列表 dst。 */
   static void clipPolylineToLength(List<Vec3> src, double maxLen, List<Vec3> dst) {
      dst.clear();
      int n = src.size();
      if (n == 0) {
         return;
      }
      dst.add(src.get(0));
      if (n == 1 || maxLen <= 1.0E-4) {
         return;
      }
      double acc = 0.0;
      for (int i = 1; i < n; i++) {
         Vec3 p0 = src.get(i - 1);
         Vec3 p1 = src.get(i);
         double seg = p0.distanceTo(p1);
         if (acc + seg >= maxLen) {
            double frac = seg > 1.0E-5 ? Mth.clamp((maxLen - acc) / seg, 0.0, 1.0) : 0.0;
            dst.add(p0.lerp(p1, frac));
            return;
         }
         dst.add(p1);
         acc += seg;
      }
   }

   /** 截取三维折线自 startLen（m）之后的剩余飞段，供长剑接续独立立体星海尾羽。 */
   static boolean slicePolylineFromLength(List<Vec3> src, double startLen, List<Vec3> dst) {
      dst.clear();
      int n = src.size();
      if (n < 2) {
         return false;
      }
      double acc = 0.0;
      boolean started = startLen <= 1.0E-4;
      if (started) {
         dst.add(src.get(0));
      }
      for (int i = 1; i < n; i++) {
         Vec3 p0 = src.get(i - 1);
         Vec3 p1 = src.get(i);
         double seg = p0.distanceTo(p1);
         if (!started) {
            if (acc + seg >= startLen) {
               double frac = seg > 1.0E-5 ? Mth.clamp((startLen - acc) / seg, 0.0, 1.0) : 0.0;
               dst.add(p0.lerp(p1, frac));
               dst.add(p1);
               started = true;
            }
         } else {
            dst.add(p1);
         }
         acc += seg;
      }
      return dst.size() >= 2 && polylineLength(dst) > 0.35;
   }

   /** 为单柄幻影剑（孤剑 / 大夹角发散剑 / 截断后剩余长剑飞段）沿飞行轨迹构造始终面向相机的饱满立体星海彗尾双轨（零扁黑斑马纹）。 */
   static boolean buildStandaloneRibbonRails(
      List<Vec3> spine,
      Vec3 cameraPos,
      float maxHalfWidth,
      List<Vec3> outA,
      List<Vec3> outB
   ) {
      outA.clear();
      outB.clear();
      int n = spine.size();
      if (n < 2) {
         return false;
      }
      Vec3 prevSide = null;
      for (int i = 0; i < n; i++) {
         Vec3 c = spine.get(i);
         Vec3 pPrev = spine.get(Math.max(0, i - 1));
         Vec3 pNext = spine.get(Math.min(n - 1, i + 1));
         Vec3 tan = pNext.subtract(pPrev);
         if (tan.lengthSqr() < 1.0E-6) {
            tan = spine.get(n - 1).subtract(spine.get(0));
         }
         if (tan.lengthSqr() < 1.0E-6) {
            return false;
         }
         Vec3 toCam = cameraPos.subtract(c);
         Vec3 side = tan.cross(toCam);
         if (side.lengthSqr() < 1.0E-6) {
            Vec3 refUp = Math.abs(tan.normalize().y) > 0.90 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
            side = tan.cross(refUp);
         }
         side = side.normalize();
         if (prevSide != null && side.dot(prevSide) < 0.0) {
            side = side.scale(-1.0);
         }
         prevSide = side;

         float u = i / (float)(n - 1);
         // 饱满流畅彗羽包络：中前段厚实璀璨，首尾优雅收尖融入深空星海
         float swell = (float)Math.pow(Math.sin(Math.PI * u), 0.65);
         float taper = 0.22F + 0.78F * (1.0F - u * 0.48F);
         double hw = Math.max(0.10, maxHalfWidth * swell * taper);
         outA.add(c.add(side.scale(-hw)));
         outB.add(c.add(side.scale(hw)));
      }
      return outA.size() >= 2;
   }


   static float hashFloat(int x) {
      int h = x ^ (x >>> 16);
      h *= 0x7feb352d;
      h ^= h >>> 15;
      h *= 0x846ca68b;
      h ^= h >>> 16;
      return (h & 0x00FFFFFF) / 16777215.0F;
   }

   /** Step 9.4 净化：全域统一纯深空星穹星芒色板（极夜蓝青/皇家深蓝/恒星冷白/克制星金，0% 粉紫绯红）。 */
   static int pickPhaseStarColor(float phase, float rnd) {
      int baseCol;
      if (rnd < 0.36F) {
         baseCol = 0x3CEBFF; // 切伦科夫冰青
      } else if (rnd < 0.62F) {
         baseCol = 0x2674FF; // 深宝石皇家蓝
      } else if (rnd < 0.84F) {
         baseCol = 0xEEF9FF; // 恒星冷白
      } else if (rnd < 0.93F) {
         baseCol = 0x8AF4FF; // 高能浅冰青
      } else {
         baseCol = 0xFFD47E; // 天文星金
      }
      if (phase <= 0.02F) {
         return baseCol;
      }
      int surgeCol = (rnd < 0.48F) ? 0x6AF6FF : ((rnd < 0.80F) ? 0xF5FCFF : 0xFFE18E);
      int r = Math.round(((baseCol >> 16) & 0xFF) * (1.0F - phase) + ((surgeCol >> 16) & 0xFF) * phase);
      int g = Math.round(((baseCol >> 8) & 0xFF) * (1.0F - phase) + ((surgeCol >> 8) & 0xFF) * phase);
      int b = Math.round((baseCol & 0xFF) * (1.0F - phase) + (surgeCol & 0xFF) * phase);
      return (Mth.clamp(r, 0, 255) << 16) | (Mth.clamp(g, 0, 255) << 8) | Mth.clamp(b, 0, 255);
   }
}
