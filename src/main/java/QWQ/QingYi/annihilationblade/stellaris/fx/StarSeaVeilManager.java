package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisClock;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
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
 * 立体体积星海光幕总调度中心与全族原生幻影剑追踪器（Step 3.7 · 含模式 A/B 实装 + 模式 C/D 统一公共 API）。
 * <p>
 * <ul>
 *   <li><b>模式 A（近战连斩织幕）</b>：单刀利落不糊视野；在 {@code 0.85s} 连斩窗口内自第 2 刀起自动对相邻斩弧执行无交叉配对，拉出滞空立体星海绸带；</li>
 *   <li><b>模式 B（原生幻影剑全族空中银河拱桥）</b>：识别归属无尽星空的 5 类 {@link EntityAbstractSummonedSword}（支持发射后跨切槽连贯不闪变），
 *       升级为 3D 星渊蓝宝石棱晶剑体，并在相邻发射轨迹间叠加轻柔星穹弧拱实时拉伸展开巨幅立体银河光幕；</li>
 *   <li><b>模式 C / D 统一公共 API</b>：暴露 {@link #registerCustomVeil} / {@link #updateCustomVeil} / {@link #triggerCollapseWave} / {@link #fadeOutCustomVeil}，
 *       供 Step 4 SE 2「宇宙弦切」星海牢笼与 Step 7 SA A4 七星齐射星幕尾迹零返工直接复用。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StarSeaVeilManager {
   public static final StarSeaVeilManager INSTANCE = new StarSeaVeilManager();

   public enum VeilMode {
      SLASH_COMBO(0),
      SUMMONED_SWORD(1),
      STRING_CUT_CAGE(2),
      SEVEN_STAR_TRAIL(3),
      SHOWCASE(4);

      public final int id;

      VeilMode(int id) {
         this.id = id;
      }
   }

   private enum SwordFamily {
      BASIC,
      BLISTERING,
      HEAVY_RAIN,
      STORM,
      SPIRAL
   }

   /** 活跃立体星海光幕面（支持动态双轨跟随、自适应星穹弧拱、快速淡出与 SE2 剪切坍缩波）。 */
   static final class VeilPanel {
      final int id;
      final VeilMode mode;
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
      float collapseStartSec = -1.0F;
      float collapseDurationSec = 0.0F;
      float quickFadeStartSec = -1.0F;
      float quickFadeDurationSec = 0.0F;

      VeilPanel(
         int id,
         VeilMode mode,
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
         if (this.liveSwordA != null && this.liveSwordA.trail.size() >= 2) {
            this.railA.clear();
            this.railA.addAll(this.liveSwordA.trail);
         }
         if (this.liveSwordB != null && this.liveSwordB.trail.size() >= 2) {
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
         if (this.mode == VeilMode.SUMMONED_SWORD) {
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
   private static final class ShowcaseSword {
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

   private static final class LastSlashStrand {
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
   private static final class StarKnot {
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
   private static final class ImpactRing {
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

   public static final int MAX_RELIGHT_LIGHTS = 8;

   private final List<VeilPanel> panels = new ArrayList<>(24);
   private final Int2ObjectOpenHashMap<TrackedSword> trackedSwords = new Int2ObjectOpenHashMap<>(32);
   private final IntOpenHashSet stellarisSwordIds = new IntOpenHashSet(64);
   private final Int2ObjectOpenHashMap<LastSlashStrand> lastSlashByOwner = new Int2ObjectOpenHashMap<>(8);
   private final Int2ObjectOpenHashMap<TrackedSword> lastLaunchedSwordByOwner = new Int2ObjectOpenHashMap<>(8);
   private final List<ShowcaseSword> showcaseSwords = new ArrayList<>(8);
   private final List<StarKnot> starKnots = new ArrayList<>(12);
   private final List<ImpactRing> impactRings = new ArrayList<>(16);

   // 预分配零 GC Stage 4 世界重打光上传数组（最多 8 组 vec4）
   private final float[] relightPosRad = new float[MAX_RELIGHT_LIGHTS * 4];
   private final float[] relightColInt = new float[MAX_RELIGHT_LIGHTS * 4];
   private int lastRelightCount;

   @Nullable private StarSeaVeilFx activeEffect;
   private int nextPanelId = 1;
   private int seedCursor = 1;
   private int interceptedSwordRenders;
   private int particleTickCursor;

   private StarSeaVeilManager() {
   }

   // ─────────────────────────── 1. 公共模式 C / D 编织 API（供 Step 4 SE2 & Step 7 SA A4 零返工调用） ───────────────────────────

   /** 注册一面受管自定义立体星海光幕（返回句柄 ID），供 SE 2 宇宙弦切牢笼（模式 C）与 SA A4 七星尾迹（模式 D）直接调用。 */
   public int registerCustomVeil(
      VeilMode mode,
      List<Vec3> railA,
      List<Vec3> railB,
      float halfThickness,
      float durationSec,
      float energyScale,
      float archHeight,
      boolean emitStars
   ) {
      if (railA == null || railB == null || railA.size() < 2 || railB.size() < 2) {
         return -1;
      }
      if (!StellarisConfigSnapshot.current().starSeaVeilEnabled()) {
         return -1;
      }
      List<Vec3> copyA = new ArrayList<>(railA);
      List<Vec3> copyB = new ArrayList<>(railB);
      // 注册时一次性锁定第二轨翻转方向，避免动态 updateCustomVeil 在临界角反复调头引发 UV/织梭闪跳
      boolean revB = shouldReverseSecondRail(copyA, copyB);
      if (revB) {
         Collections.reverse(copyB);
      }
      float now = StellarisClock.renderTimeSeconds();
      int id = this.nextPanelId++;
      VeilPanel panel = new VeilPanel(
         id, mode, copyA, copyB, null, null, revB,
         now, durationSec, halfThickness, archHeight, energyScale, this.nextSeed(), emitStars, true
      );
      this.addPanelWithCap(panel, now);
      this.ensureEffectAlive();
      return id;
   }

   /** 动态更新一面自定义星海光幕的双轨控制点（如 SE 2 弦网随目标移动实时拉扯光幕牢笼）。 */
   public void updateCustomVeil(int veilId, List<Vec3> railA, List<Vec3> railB) {
      if (veilId <= 0 || railA == null || railB == null || railA.size() < 2 || railB.size() < 2) {
         return;
      }
      for (int i = 0; i < this.panels.size(); i++) {
         VeilPanel p = this.panels.get(i);
         if (p.id == veilId) {
            p.railA.clear();
            p.railA.addAll(railA);
            p.railB.clear();
            p.railB.addAll(railB);
            // 严格沿用注册期锁定的 reverseB，保证整段生命周期端点拓扑与 revealFront 连续
            if (p.reverseB) {
               Collections.reverse(p.railB);
            }
            return;
         }
      }
   }

   /** 触发星海光幕高频剪切撕裂坍缩波，并在崩碎瞬间沿幕面爆出大量 TBO 四角星芒与菱晶碎钻（Step 4 SE 2 拨弦崩断专用）。 */
   public void triggerCollapseWave(int veilId, float collapseDurationSec) {
      float now = StellarisClock.renderTimeSeconds();
      for (int i = 0; i < this.panels.size(); i++) {
         VeilPanel p = this.panels.get(i);
         if (p.id == veilId) {
            p.collapseStartSec = now;
            p.collapseDurationSec = Math.max(0.18F, collapseDurationSec);
            this.burstCollapseCrystals(p, StellarisManager.particles());
            return;
         }
      }
   }

   /** 平滑提前淡出一面自定义星海光幕。 */
   public void fadeOutCustomVeil(int veilId, float fadeSec) {
      float now = StellarisClock.renderTimeSeconds();
      for (int i = 0; i < this.panels.size(); i++) {
         VeilPanel p = this.panels.get(i);
         if (p.id == veilId) {
            p.quickFadeStartSec = now;
            p.quickFadeDurationSec = Math.max(0.10F, fadeSec);
            return;
         }
      }
   }

   // ─────────────────────────── 2. 模式 A：近战连斩自动织星海绸带（第 2 刀起触发） ───────────────────────────

   /**
    * 由 {@link StellarisSlashTrailManager} 在主斩弧生成时上报。
    * 单刀保持 Step 3.6 利落三阶段刀光；在 {@code 0.85s} 连续挥砍窗口内自第 2 刀起自动织出带 3D 断面的星海绸带。
    */
   public void onSlashArcObserved(int ownerId, List<Vec3> arcPoints, Vec3 center, float radius) {
      if (arcPoints == null || arcPoints.size() < 2 || !StellarisConfigSnapshot.current().starSeaVeilEnabled()) {
         return;
      }
      float now = StellarisClock.renderTimeSeconds();
      List<Vec3> snapshot = new ArrayList<>(arcPoints);
      LastSlashStrand prev = this.lastSlashByOwner.get(ownerId);
      this.lastSlashByOwner.put(ownerId, new LastSlashStrand(snapshot, center, now));

      if (prev == null || (now - prev.bornSec) > 0.85F) {
         return;
      }
      double centerDist = center.distanceTo(prev.center);
      double maxRange = Math.max(8.5, radius * 2.8);
      if (centerDist > maxRange) {
         return;
      }

      // 校验两道斩弧并非完全重合（防止原点零间距退化面）
      List<Vec3> railA = new ArrayList<>(prev.points);
      List<Vec3> railB = new ArrayList<>(snapshot);
      if (shouldReverseSecondRail(railA, railB)) {
         Collections.reverse(railB);
      }
      double avgSep = avgRailSeparation(railA, railB);
      if (avgSep < 0.22) {
         // 同一角度连续速斩时，给新轨施加极克制法向微展，令两刀间拉出飘逸的薄星海绸带
         Vec3 offset = new Vec3(0.0, 0.36, 0.0);
         for (int i = 0; i < railB.size(); i++) {
            railB.set(i, railB.get(i).add(offset));
         }
      }

      // Step 3.8：近战连斩保持克制立体半厚（0.20~0.34m）避免近身糊眼，同时在连斩接缝处点亮「星结」闪光！
      float halfThick = Mth.clamp(0.20F + (float)(avgSep * 0.055), 0.20F, 0.34F);
      float archH = Mth.clamp((float)(avgSep * 0.11), 0.12F, 0.62F);
      float duration = 2.65F + (this.seedCursor % 3) * 0.25F;
      VeilPanel panel = new VeilPanel(
         this.nextPanelId++, VeilMode.SLASH_COMBO, railA, railB, null, null, false,
         now, duration, halfThick, archH, 0.96F, this.nextSeed(), true, false
      );
      panel.hasStarKnot = true;
      this.addPanelWithCap(panel, now);

      Vec3 knotPos = samplePolyline(railA, 0.50F);
      this.spawnStarKnot(knotPos, now, 0.72F, 0.72F, false);
      this.burstStarKnotSparks(knotPos, StellarisManager.particles());
      this.ensureEffectAlive();
   }

   // ─────────────────────────── 3. 模式 B：全族原生幻影剑定向接管与空中银河拱桥编织 ───────────────────────────

   /** 供 {@link QWQ.QingYi.annihilationblade.mixin.StellarisSummonedSwordRendererMixin} 快速识别归属无尽星空的幻影剑（含发射后跨切槽连贯记忆）。 */
   public boolean isStellarisOwnedSword(@Nullable EntityAbstractSummonedSword sword) {
      // 显式排除继承自 EntityAbstractSummonedSword 的剑气 EntityDrive，防止将其误判为幻影剑纳入织幕追踪
      if (sword == null || sword instanceof EntityDrive) {
         return false;
      }
      int id = sword.getId();
      if (this.stellarisSwordIds.contains(id)) {
         return true;
      }
      Entity owner = sword.getOwner();
      if (owner == null) {
         owner = sword.getShooter();
      }
      if (owner instanceof LivingEntity living && InfinityStellarisItemSupport.isHoldingInfinityStellaris(living)) {
         this.stellarisSwordIds.add(id);
         if (this.stellarisSwordIds.size() > 256) {
            this.stellarisSwordIds.clear();
            this.stellarisSwordIds.add(id);
         }
         return true;
      }
      return false;
   }

   /** 由 Mixin 在渲染每柄无尽星空幻影剑时以 0 帧延迟上报插值位姿与飞行态。 */
   public void onSummonedSwordRender(EntityAbstractSummonedSword sword, float partialTicks) {
      float now = StellarisClock.renderTimeSeconds();
      TrackedSword tr = this.getOrCreateTrackedSword(sword, now);

      Vec3 interpPos = sword.getPosition(partialTicks);
      tr.renderPos = interpPos;
      tr.yRot = Mth.rotLerp(partialTicks, sword.yRotO, sword.getYRot());
      tr.xRot = Mth.rotLerp(partialTicks, sword.xRotO, sword.getXRot());
      tr.roll = sword.getRoll();
      Entity hit = sword.getHitEntity();
      tr.hasHitEntity = hit != null;
      if (hit != null) {
         tr.hitEntityYRot = Mth.rotLerp(partialTicks, hit.yRotO, hit.getYRot());
         tr.offsetYaw = sword.getOffsetYaw();
      }
      tr.lastSeenSec = now;
      tr.aliveInWorld = true;

      this.updateSwordFlightState(sword, tr, interpPos, now);
      this.ensureEffectAlive();
   }

   private TrackedSword getOrCreateTrackedSword(EntityAbstractSummonedSword sword, float now) {
      int id = sword.getId();
      TrackedSword tr = this.trackedSwords.get(id);
      if (tr != null) {
         return tr;
      }
      Entity owner = sword.getOwner();
      if (owner == null) {
         owner = sword.getShooter();
      }
      int ownerId = owner != null ? owner.getId() : -1;
      SwordFamily family = classifyFamily(sword);
      tr = new TrackedSword(id, ownerId, family, this.nextSeed(), sword.position(), now);
      this.trackedSwords.put(id, tr);
      return tr;
   }

   private void updateSwordFlightState(EntityAbstractSummonedSword sword, TrackedSword tr, Vec3 samplePos, float now) {
      boolean standby = isStandbyState(sword, tr.family);
      boolean hitOrStopped = sword.getHitEntity() != null;
      double speedSq = sword.getDeltaMovement().lengthSqr();

      if (!standby && !tr.launched) {
         tr.launched = true;
         tr.launchedSec = now;
         tr.trail.clear();
         // 锚定发射初点，防止极速首帧跳出 3 格导致起点断空
         Vec3 prev = new Vec3(sword.xo, sword.yo, sword.zo);
         if (prev.distanceToSqr(samplePos) > 0.04 && prev.distanceToSqr(samplePos) < 64.0) {
            tr.trail.add(prev);
         }
         tr.appendSample(samplePos);
         this.tryWeaveSwordVeil(tr, now);
      } else if (tr.launched && !tr.sealed) {
         if (hitOrStopped || (speedSq < 1.0E-4 && tr.trail.size() >= 2 && (now - tr.launchedSec) > 0.14F)) {
            Vec3 prevTail = tr.trail.isEmpty() ? samplePos.add(0.0, 0.0, -1.0) : tr.trail.get(Math.max(0, tr.trail.size() - 1));
            tr.appendSample(samplePos);
            tr.sealed = true;
            tr.sealedSec = now;
            // Step 3.8：幻影剑命中实体/方块瞬间爆出 3D 电离冲击环
            Vec3 axis = samplePos.subtract(prevTail);
            if (axis.lengthSqr() < 1.0E-5) {
               double yr = Math.toRadians(tr.yRot);
               double xr = Math.toRadians(tr.xRot);
               axis = new Vec3(Math.sin(yr) * Math.cos(xr), Math.sin(xr), Math.cos(yr) * Math.cos(xr));
            }
            this.spawnImpactRing(samplePos, axis, now, 0.44F, 1.35F, false);
         } else {
            tr.appendSample(samplePos);
         }
      }
   }

   /** 当同归属者的第 2 柄飞行幻影剑射出时，自动与前剑实时编织巨幅立体星海银河拱桥。 */
   private void tryWeaveSwordVeil(TrackedSword curr, float now) {
      if (!StellarisConfigSnapshot.current().starSeaVeilEnabled()) {
         return;
      }
      TrackedSword prev = this.lastLaunchedSwordByOwner.get(curr.ownerId);
      this.lastLaunchedSwordByOwner.put(curr.ownerId, curr);

      if (prev == null || prev == curr || prev.trail.isEmpty() || curr.trail.isEmpty()) {
         return;
      }
      float timeGap = now - prev.launchedSec;
      float maxGap = (curr.family == SwordFamily.BASIC) ? 2.40F : 1.10F;
      if (timeGap < 0.0F || timeGap > maxGap) {
         return;
      }

      Vec3 startA = prev.trail.get(0);
      Vec3 startB = curr.trail.get(0);
      double startSep = startA.distanceTo(startB);
      if (startSep < 0.18 || startSep > 38.0) {
         return;
      }

      // 暴雨剑雨单波数量极多：交错配对防止相邻全连爆面数
      if (curr.family == SwordFamily.HEAVY_RAIN && prev.pairedIntoVeil && (curr.entityId & 1) == 0) {
         return;
      }

      List<Vec3> railA = new ArrayList<>(prev.trail);
      List<Vec3> railB = new ArrayList<>(curr.trail);
      boolean revB = railA.size() >= 2 && railB.size() >= 2 && shouldReverseSecondRail(railA, railB);
      if (revB) {
         Collections.reverse(railB);
      }

      // Step 3.8：空中幻影剑银河拱桥显著加厚（半厚 0.55~1.00m → 全厚 1.1~2.0m），远观仍具深邃 3D 体积断面
      float halfThick = (curr.family == SwordFamily.HEAVY_RAIN)
         ? 0.36F
         : Mth.clamp(0.55F + (float)(startSep * 0.032), 0.55F, 1.00F);
      // 视觉放样层叠加轻柔星穹弧拱偏移（普通/急袭拱起银河拱桥；暴雨垂直瀑布取极小侧弧）
      float archHeight = (curr.family == SwordFamily.HEAVY_RAIN)
         ? 0.26F
         : Mth.clamp(0.55F + (float)(startSep * 0.16), 0.55F, 2.35F);
      float duration = (curr.family == SwordFamily.BASIC) ? 4.8F : 3.7F;

      VeilPanel panel = new VeilPanel(
         this.nextPanelId++, VeilMode.SUMMONED_SWORD, railA, railB, prev, curr, revB,
         now, duration, halfThick, archHeight, 1.08F, this.nextSeed(), true, false
      );
      prev.pairedIntoVeil = true;
      curr.pairedIntoVeil = true;
      this.addPanelWithCap(panel, now);
   }

   private static SwordFamily classifyFamily(EntityAbstractSummonedSword sword) {
      if (sword instanceof EntityBlisteringSwords) {
         return SwordFamily.BLISTERING;
      }
      if (sword instanceof EntityHeavyRainSwords) {
         return SwordFamily.HEAVY_RAIN;
      }
      if (sword instanceof EntityStormSwords) {
         return SwordFamily.STORM;
      }
      if (sword instanceof EntitySpiralSwords) {
         return SwordFamily.SPIRAL;
      }
      return SwordFamily.BASIC;
   }

   private static boolean isStandbyState(EntityAbstractSummonedSword sword, SwordFamily family) {
      if (sword.isPassenger()) {
         return true;
      }
      return switch (family) {
         case BLISTERING -> !((EntityBlisteringSwords)sword).itFired();
         case HEAVY_RAIN -> !((EntityHeavyRainSwords)sword).itFired();
         case STORM -> !((EntityStormSwords)sword).itFired();
         case SPIRAL -> !((EntitySpiralSwords)sword).itFired();
         case BASIC -> false;
      };
   }

   // ─────────────────────────── 4. 每 Tick 扫描更新、粒子抛洒与展示场 ───────────────────────────

   public void tick(@Nullable ClientLevel level) {
      float now = StellarisClock.renderTimeSeconds();
      if (level == null) {
         this.clear();
         return;
      }

      // 1. 扫描玩家周围 64 格内全部无尽星空幻影剑（兜底防止视锥边缘/尚未调用 render 时丢失初段轨迹）
      Minecraft mc = Minecraft.getInstance();
      if (mc.player != null) {
         AABB box = mc.player.getBoundingBox().inflate(64.0);
         List<EntityAbstractSummonedSword> swords = level.getEntitiesOfClass(EntityAbstractSummonedSword.class, box);
         for (int i = 0; i < swords.size(); i++) {
            EntityAbstractSummonedSword sword = swords.get(i);
            if (!sword.isAlive() || !this.isStellarisOwnedSword(sword)) {
               continue;
            }
            TrackedSword tr = this.getOrCreateTrackedSword(sword, now);
            // 若该剑尚处于首次 tick 或视锥外尚未触发 Mixin render，先同步基线位姿防初帧朝向归零
            if ((now - tr.lastSeenSec) > 0.045F || tr.trail.isEmpty()) {
               tr.renderPos = sword.position();
               tr.yRot = sword.getYRot();
               tr.xRot = sword.getXRot();
               tr.roll = sword.getRoll();
               Entity hit = sword.getHitEntity();
               tr.hasHitEntity = hit != null;
               if (hit != null) {
                  tr.hitEntityYRot = hit.getYRot();
                  tr.offsetYaw = sword.getOffsetYaw();
               }
            }
            tr.lastSeenSec = now;
            tr.aliveInWorld = true;
            this.updateSwordFlightState(sword, tr, sword.position(), now);
         }
      }

      // 2. 更新追踪剑存续态并在剑体消散瞬间爆出精致菱晶碎钻
      var swordIt = this.trackedSwords.values().iterator();
      while (swordIt.hasNext()) {
         TrackedSword tr = swordIt.next();
         Entity ent = level.getEntity(tr.entityId);
         boolean stillAlive = ent != null && ent.isAlive() && (now - tr.lastSeenSec) < 0.35F;
         if (!stillAlive) {
            if (tr.aliveInWorld) {
               tr.aliveInWorld = false;
               tr.sealed = true;
               if (tr.sealedSec < 0.0F) {
                  tr.sealedSec = now;
               }
               this.burstSwordShatterParticles(tr.renderPos, StellarisManager.particles());
            }
            // 已消失且轨迹余晖结束 → 回收
            if ((now - tr.lastSeenSec) > 3.6F) {
               if (this.lastLaunchedSwordByOwner.get(tr.ownerId) == tr) {
                  this.lastLaunchedSwordByOwner.remove(tr.ownerId);
               }
               swordIt.remove();
            }
         }
      }

      // 3. 同步动态双轨并淘汰过期光幕与展示剑
      Iterator<VeilPanel> pIt = this.panels.iterator();
      while (pIt.hasNext()) {
         VeilPanel panel = pIt.next();
         panel.syncLiveRails();
         if (panel.expired(now)) {
            pIt.remove();
         }
      }
      this.showcaseSwords.removeIf(s -> s.expired(now));
      this.starKnots.removeIf(k -> k.expired(now));
      this.impactRings.removeIf(r -> r.expired(now));

      var slashIt = this.lastSlashByOwner.values().iterator();
      while (slashIt.hasNext()) {
         if ((now - slashIt.next().bornSec) > 2.0F) {
            slashIt.remove();
         }
      }

      if (this.hasActiveVisuals()) {
         this.ensureEffectAlive();
      }
   }

   /** 沿活跃星海光幕曲面与星渊幻影剑抛洒全分辨率 TBO 四角星芒雨与星钻微屑。 */
   public void emitVeilParticles(StellarisParticles particles) {
      if (this.panels.isEmpty() && this.trackedSwords.isEmpty() && this.showcaseSwords.isEmpty()) {
         return;
      }
      float now = StellarisClock.renderTimeSeconds();
      float phase = StellarisPhaseState.bladePhase();
      this.particleTickCursor++;

      for (int i = 0; i < this.panels.size(); i++) {
         VeilPanel p = this.panels.get(i);
         if (!p.emitStars || p.railA.size() < 2 || p.railB.size() < 2) {
            continue;
         }
         float fade = p.lifeFade(now);
         if (fade <= 0.08F) {
            continue;
         }
         float revFront = p.revealFront(now);
         float disFront = p.dissolveFront(now);

         // Step 3.8 诞生织梭前锋（0~0.35s）：沿 u ≈ revealFront 向心汇聚炽亮星丝与星核
         if (revFront < 1.04F) {
            float uHead = Mth.clamp(revFront, 0.02F, 0.99F);
            Vec3 headA = samplePolyline(p.railA, uHead);
            Vec3 headB = samplePolyline(p.railB, uHead);
            double lift = p.archHeight * Math.sin(Math.PI * uHead) * 0.82;
            for (int s = 0; s < 4; s++) {
               float hs = hashFloat(this.particleTickCursor * 31 + i * 19 + s * 13);
               float hs2 = hashFloat(this.particleTickCursor * 47 + i * 23 + s * 7 + 3);
               Vec3 dst = headA.lerp(headB, hs).add(0.0, lift, 0.0);
               Vec3 jitter = new Vec3((hs2 - 0.5) * 1.1, (hs - 0.5) * 0.9, (hs - hs2) * 1.1);
               Vec3 spawnPos = dst.add(jitter);
               Vec3 pullVel = dst.subtract(spawnPos).scale(0.16);
               particles.spawn(
                  spawnPos.x, spawnPos.y, spawnPos.z,
                  (float)pullVel.x, (float)pullVel.y, (float)pullVel.z,
                  dst.x, dst.y, dst.z,
                  0.0F, 1.0F, 0.0F, 0.08F,
                  (s == 0) ? 0.068F : 0.044F, 0.08F,
                  (s == 0) ? 0xF2FDFF : pickPhaseStarColor(phase, hs),
                  (s == 0) ? 5.6F : 3.6F,
                  10 + s * 2,
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  (s & 1) == 0 ? StellarisParticles.Shape.VELOCITY_STREAK : StellarisParticles.Shape.STAR_CORE
               );
            }
         }

         // Step 3.8 消散烧蚀期：沿 Curl 旋度场抛洒星金/电紫余烬星尘
         if (disFront > 0.03F && disFront < 0.96F) {
            for (int d = 0; d < 3; d++) {
               float hd1 = hashFloat(this.particleTickCursor * 59 + i * 29 + d * 11);
               float hd2 = hashFloat(this.particleTickCursor * 71 + i * 37 + d * 17 + 5);
               float uSample = Mth.clamp(1.0F - disFront * 0.85F + (hd1 - 0.5F) * 0.45F, 0.04F, 0.96F);
               Vec3 pa = samplePolyline(p.railA, uSample);
               Vec3 pb = samplePolyline(p.railB, uSample);
               double lift = p.archHeight * Math.sin(Math.PI * uSample) * Math.sin(Math.PI * hd2) * 0.82;
               Vec3 pos = pa.lerp(pb, hd2).add(0.0, lift, 0.0);
               float curlAng = (hd1 * 6.2831853F) + now * 1.8F;
               int emberCol = ((d + i) & 1) == 0 ? (phase > 0.5F ? 0xFF4C6A : 0xFFD27D) : (phase > 0.5F ? 0xE03BFF : 0xA87BFF);
               particles.spawn(
                  pos.x, pos.y, pos.z,
                  (float)Math.cos(curlAng) * 0.036F, 0.014F + hd2 * 0.028F, (float)Math.sin(curlAng) * 0.036F,
                  pos.x, pos.y, pos.z,
                  0.0F, 1.0F, 0.0F, 0.06F,
                  0.038F + hd1 * 0.026F, 0.06F, emberCol, 4.2F * fade,
                  20 + (int)(hd2 * 16.0F),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  (d == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE
               );
            }
         }

         int count = (p.mode == VeilMode.SLASH_COMBO) ? 2 : 3;
         for (int k = 0; k < count; k++) {
            float h1 = hashFloat(this.particleTickCursor * 17 + i * 31 + k * 7);
            float h2 = hashFloat(this.particleTickCursor * 29 + i * 13 + k * 19 + 5);
            float h3 = hashFloat(this.particleTickCursor * 43 + i * 23 + k * 11 + 9);
            float uLim = Math.min(1.0F, Math.max(0.08F, revFront));
            float uPick = h1 * uLim;
            Vec3 ptA = samplePolyline(p.railA, uPick);
            Vec3 ptB = samplePolyline(p.railB, uPick);
            Vec3 pos = ptA.lerp(ptB, h2);
            double archLift = p.archHeight * Math.sin(Math.PI * uPick) * Math.sin(Math.PI * h2) * 0.85;
            pos = pos.add((h3 - 0.5) * 0.35, archLift + (h2 - 0.5) * 0.25, (h1 - 0.5) * 0.35);

            boolean isCrystal = ((this.particleTickCursor + k + i) % 5) == 0;
            boolean isBokeh = !isCrystal && ((this.particleTickCursor + k + i) % 9) == 0;
            StellarisParticles.Shape shape = isCrystal
               ? StellarisParticles.Shape.DIAMOND_CRYSTAL
               : (isBokeh ? StellarisParticles.Shape.HEX_BOKEH : StellarisParticles.Shape.STAR_CORE);

            int rgb = pickPhaseStarColor(phase, h3);
            float radius = isBokeh ? (0.055F + 0.030F * h2) : (isCrystal ? (0.032F + 0.022F * h1) : (0.044F + 0.038F * h2));
            float emit = isBokeh ? 1.55F : (3.2F + 2.4F * h1);

            particles.spawn(
               pos.x, pos.y, pos.z,
               (h1 - 0.5F) * 0.018F, -0.008F - h2 * 0.014F, (h3 - 0.5F) * 0.018F,
               pos.x, pos.y, pos.z,
               0.0F, 1.0F, 0.0F, 0.05F,
               radius, 0.05F, rgb, emit * fade * (1.0F - disFront * 0.65F),
               22 + (int)(h1 * 20.0F),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               shape
            );
         }
      }

      // 飞行态幻影剑尾流细闪星屑
      for (TrackedSword tr : this.trackedSwords.values()) {
         if (!tr.aliveInWorld || !tr.launched || tr.sealed) {
            continue;
         }
         int rgb = pickPhaseStarColor(phase, hashFloat(this.particleTickCursor + tr.entityId));
         particles.spawn(
            tr.renderPos.x, tr.renderPos.y, tr.renderPos.z,
            0.0F, 0.01F, 0.0F,
            tr.renderPos.x, tr.renderPos.y, tr.renderPos.z,
            0.0F, 1.0F, 0.0F, 0.05F,
            0.040F, 0.12F, rgb, 2.8F, 12,
            StellarisParticles.Operator.ZERO_G_DRIFT,
            StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   /** FALLBACK 降级档轻量化客户端星尘兜底。 */
   public void tickFallback(ClientLevel level) {
      if (this.panels.isEmpty()) {
         return;
      }
      for (int i = 0; i < this.panels.size(); i++) {
         VeilPanel p = this.panels.get(i);
         if (p.railA.size() >= 2 && p.railB.size() >= 2) {
            Vec3 c = p.approxCenter();
            level.addParticle(ParticleTypes.END_ROD, c.x, c.y, c.z, 0.0, 0.01, 0.0);
         }
      }
   }

   /**
    * 供 {@code /stellaris debug test veil} 调用：在玩家前方一键生成多形态立体星海光幕综合验收场
    * （含横跨空中的巨幅可穿行弯曲银河拱桥、双交叉连斩立体星海绸带、以及 4 柄 3D 星渊蓝宝石棱晶幻影剑）。
    */
   public void spawnShowcaseVeil(Vec3 feetPos, Vec3 lookDir) {
      float now = StellarisClock.renderTimeSeconds();
      Vec3 horiz = new Vec3(lookDir.x, 0.0, lookDir.z);
      if (horiz.lengthSqr() < 1.0E-4) {
         horiz = new Vec3(0.0, 0.0, 1.0);
      } else {
         horiz = horiz.normalize();
      }
      Vec3 right = horiz.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
      Vec3 up = new Vec3(0.0, 1.0, 0.0);

      // 1. 巨幅弯曲立体星海银河拱桥（新月流线首尾优雅收拢探地，中段宽阔厚实 4.2m × 1.6m，正面仰观与内部穿行皆震撼）
      Vec3 anchor = feetPos.add(horiz.scale(5.8)).add(up.scale(0.35));
      List<Vec3> archRailA = new ArrayList<>(12);
      List<Vec3> archRailB = new ArrayList<>(12);
      for (int i = 0; i <= 10; i++) {
         float t = i / 10.0F;
         float sinT = (float)Math.sin(Math.PI * t);
         float widthEnv = 0.28F + 0.72F * (float)Math.pow(sinT, 0.55);
         float x = (t - 0.5F) * 14.8F;
         float y = sinT * 5.6F + 0.10F;
         float zCurve = (float)Math.cos(Math.PI * t) * 1.45F;
         // 前沿轨略微高昂，后沿轨向纵深舒展，使拱桥正面完整向玩家敞开广袤银河面而非暴露侧壁
         archRailA.add(anchor.add(right.scale(x)).add(up.scale(y + 0.45F * widthEnv)).add(horiz.scale(zCurve - 1.55F * widthEnv)));
         archRailB.add(anchor.add(right.scale(x * 0.96F)).add(up.scale(y * 0.76F - 0.35F * widthEnv)).add(horiz.scale(zCurve + 2.35F * widthEnv)));
      }
      this.addPanelWithCap(new VeilPanel(
         this.nextPanelId++, VeilMode.SHOWCASE, archRailA, archRailB, null, null, false,
         now, 16.0F, 0.82F, 0.95F, 1.12F, this.nextSeed(), true, true
      ), now);

      // 2. 低空斜切近战连斩立体星海绸带（紧贴地面便于验证山体/草地软融合、3D 断面、地表星海焦散照明与连斩星结）
      Vec3 lowCenter = feetPos.add(horiz.scale(3.4)).add(up.scale(1.15));
      List<Vec3> slashA = new ArrayList<>(10);
      List<Vec3> slashB = new ArrayList<>(10);
      for (int i = 0; i <= 8; i++) {
         float t = i / 8.0F;
         float ang = -1.15F + 2.30F * t;
         double ca = Math.cos(ang);
         double sa = Math.sin(ang);
         slashA.add(lowCenter.add(right.scale(sa * 3.1)).add(horiz.scale(ca * 2.1)).add(up.scale(-0.55 + t * 1.65)));
         slashB.add(lowCenter.add(right.scale(sa * 3.5 + 0.35)).add(horiz.scale(ca * 2.4 + 0.65)).add(up.scale(0.45 + (1.0 - t) * 1.15)));
      }
      VeilPanel lowPanel = new VeilPanel(
         this.nextPanelId++, VeilMode.SLASH_COMBO, slashA, slashB, null, null, false,
         now, 16.0F, 0.30F, 0.34F, 1.04F, this.nextSeed(), true, true
      );
      lowPanel.hasStarKnot = true;
      this.addPanelWithCap(lowPanel, now);
      // 展示场连斩接缝处常驻脉冲「星结」
      this.spawnStarKnot(samplePolyline(slashA, 0.50F), now, 16.0F, 0.85F, true);

      // 3. 4 柄 3D 星渊蓝宝石棱晶幻影剑沿拱桥前沿悬列 + 2 处循环电离命中冲击环展示
      float baseYaw = (float)(Math.atan2(horiz.x, horiz.z) * (180.0 / Math.PI));
      for (int k = 0; k < 4; k++) {
         float side = (k - 1.5F) * 1.45F;
         Vec3 sp = feetPos.add(horiz.scale(4.2 + Math.abs(side) * 0.35)).add(right.scale(side)).add(up.scale(1.95 + (k % 2) * 0.55));
         float swYaw = baseYaw + side * 8.0F;
         float swPitch = -12.0F + k * 7.0F;
         this.showcaseSwords.add(new ShowcaseSword(
            sp, swYaw, swPitch, k * 35.0F, this.nextSeed(), now, 16.0F, true
         ));
         if (k == 1 || k == 2) {
            double yr = Math.toRadians(swYaw);
            double xr = Math.toRadians(swPitch);
            Vec3 swDir = new Vec3(Math.sin(yr) * Math.cos(xr), Math.sin(xr), Math.cos(yr) * Math.cos(xr));
            this.spawnImpactRing(sp.add(swDir.scale(1.35)), swDir, now, 16.0F, 1.45F, true);
         }
      }
      this.ensureEffectAlive();
   }

   // ─────────────────────────── 5. 每帧向 StarSeaVeilMeshBuilder 合批构网 ───────────────────────────

   public boolean buildFrameMesh(FxFrame frame, StarSeaVeilMeshBuilder builder, StellarisQuality.Spec spec) {
      if (!this.hasActiveVisuals()) {
         return false;
      }
      float now = StellarisClock.renderTimeSeconds();
      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      boolean allowVol = cfg.starSeaVeilEnabled() && spec.veilSteps() > 0;
      boolean allowSword = cfg.replaceVanillaSummonedSword();

      builder.beginFrame();
      boolean any = false;

      // 1. 构筑全部活跃立体星海光幕（封闭 3D 棱柱壳 + 全分辨率边缘星白骨架丝）
      for (int i = 0; i < this.panels.size(); i++) {
         VeilPanel panel = this.panels.get(i);
         if (panel.expired(now)) {
            continue;
         }
         panel.syncLiveRails();
         if (panel.railA.size() < 2 || panel.railB.size() < 2) {
            continue;
         }
         float fade = panel.lifeFade(now);
         if (fade <= 0.003F) {
            continue;
         }
         double dist = panel.approxCenter().distanceTo(frame.camera);
         if (dist > 160.0) {
            continue;
         }
         int segs = StarSeaVeilMeshBuilder.chooseVeilSegments(dist);
         builder.appendVeilPanel(
            frame.camera,
            panel.railA,
            panel.railB,
            segs,
            panel.halfThickness,
            panel.archHeight,
            fade,
            panel.energyScale,
            panel.collapseProgress(now),
            panel.revealFront(now),
            panel.dissolveFront(now),
            panel.ageNormalized(now),
            panel.hasStarKnot,
            panel.mode.id,
            panel.seed,
            allowVol,
            true
         );
         any = true;
      }

      // 2. 构筑全族无尽星空星渊棱晶幻影剑 + 未配对单剑全分辨率星轨白丝
      for (TrackedSword tr : this.trackedSwords.values()) {
         if (tr.aliveInWorld && allowSword) {
            if (tr.renderPos.distanceTo(frame.camera) <= 130.0) {
               builder.appendCosmicPrismSword(
                  frame.camera,
                  tr.renderPos,
                  tr.yRot, tr.xRot, tr.roll,
                  tr.hasHitEntity, tr.hitEntityYRot, tr.offsetYaw,
                  tr.stateValue(),
                  1.0F,
                  1.08F,
                  tr.seed,
                  frame.time
               );
               any = true;
            }
         }
         // 未配对成幕的飞行单剑保留优雅的全分辨率星轨丝尾迹
         if (tr.launched && !tr.pairedIntoVeil && tr.trail.size() >= 2) {
            float trailAge = tr.sealed && tr.sealedSec >= 0.0F ? (now - tr.sealedSec) : 0.0F;
            float trailFade = tr.sealed ? Math.max(0.0F, 1.0F - trailAge / 1.4F) : 1.0F;
            if (trailFade > 0.01F) {
               builder.appendStandaloneFilament(frame.camera, tr.trail, 16, 0.055F, trailFade * trailFade, 0.95F, tr.seed);
               any = true;
            }
         }
      }

      // 3. 展示场星渊棱晶幻影剑
      for (int i = 0; i < this.showcaseSwords.size(); i++) {
         ShowcaseSword sw = this.showcaseSwords.get(i);
         float a = sw.alpha(now);
         if (a <= 0.005F) {
            continue;
         }
         builder.appendCosmicPrismSword(
            frame.camera,
            sw.pos,
            sw.yRot, sw.xRot, sw.roll + frame.time * 28.0F,
            false, 0.0F, 0.0F,
            sw.flyingStyle ? 0.5F : 0.0F,
            a, 1.12F, sw.seed, frame.time
         );
         any = true;
      }

      // 4. 模式 A 连斩接缝「星结」全分辨率十字星芒
      for (int i = 0; i < this.starKnots.size(); i++) {
         StarKnot knot = this.starKnots.get(i);
         float str = knot.strength(now);
         if (str <= 0.01F || knot.pos.distanceTo(frame.camera) > 130.0) {
            continue;
         }
         builder.appendStarKnotFlare(frame.camera, knot.pos, knot.radius * (0.78F + 0.32F * str), str, 1.35F, knot.seed);
         any = true;
      }

      // 5. 模式 B 幻影剑命中 3D 电离冲击环
      for (int i = 0; i < this.impactRings.size(); i++) {
         ImpactRing ring = this.impactRings.get(i);
         float prog = ring.progress(now);
         if (prog < 0.0F || ring.pos.distanceTo(frame.camera) > 130.0) {
            continue;
         }
         builder.appendImpactShockRing(frame.camera, ring.pos, ring.axisDir, prog, ring.maxRadius, 1.25F, ring.seed);
         any = true;
      }

      return any && builder.uploadFrame();
   }

   // ─────────────────────────── 5b. Stage 4 世界重打光光源采集 & 变形星芒光学贡献（Step 3.8） ───────────────────────────

   /** 采集本帧最多 8 组星海光幕/织梭头/星结世界重打光锚点（零 GC 复用缓冲，供 {@code st_star_sea_veil_relight} 上传）。 */
   public int prepareRelightUniforms(FxFrame frame) {
      float now = StellarisClock.renderTimeSeconds();
      float phase = StellarisPhaseState.bladePhase();
      int count = 0;

      // 高饱和深空冰青/伽马电紫 ↔ 超新星炽紫/多普勒绯红，使地面草木与水面清晰泛起星海极光投影
      float cyanR = Mth.lerp(phase, 0.03F, 0.88F);
      float cyanG = Mth.lerp(phase, 0.72F, 0.14F);
      float cyanB = Mth.lerp(phase, 1.00F, 0.96F);
      float vioR  = Mth.lerp(phase, 0.34F, 0.96F);
      float vioG  = Mth.lerp(phase, 0.12F, 0.12F);
      float vioB  = Mth.lerp(phase, 1.00F, 0.42F);

      for (int i = 0; i < this.panels.size() && count < MAX_RELIGHT_LIGHTS; i++) {
         VeilPanel p = this.panels.get(i);
         if (p.expired(now) || p.railA.size() < 2 || p.railB.size() < 2) {
            continue;
         }
         float fade = p.lifeFade(now) * (1.0F - p.dissolveFront(now) * 0.78F);
         if (fade <= 0.04F) {
            continue;
         }
         Vec3 apex = p.apexWorldPos();
         if (apex.distanceTo(frame.camera) > 120.0) {
            continue;
         }
         Vector3f rel = frame.rel(apex);
         float rad = (p.mode == VeilMode.SLASH_COMBO) ? 9.5F : (14.0F + Math.min(6.0F, p.halfThickness * 5.0F));
         float inten = ((p.mode == VeilMode.SLASH_COMBO) ? 0.82F : 1.28F) * fade * p.energyScale;
         boolean altTint = ((p.id & 1) == 1);
         putRelightSlot(count++, rel.x, rel.y, rel.z, rad, altTint ? vioR : cyanR, altTint ? vioG : cyanG, altTint ? vioB : cyanB, inten);

         // 诞生织梭前锋额外投射一道高亮游走光斑
         float rev = p.revealFront(now);
         if (rev < 1.05F && count < MAX_RELIGHT_LIGHTS) {
            Vector3f sRel = frame.rel(p.shuttleWorldPos(now));
            putRelightSlot(count++, sRel.x, sRel.y, sRel.z, 9.5F, 0.65F + 0.35F * cyanR, 0.92F, 1.00F, 1.25F * fade);
         }
      }

      for (int i = 0; i < this.starKnots.size() && count < MAX_RELIGHT_LIGHTS; i++) {
         StarKnot knot = this.starKnots.get(i);
         float str = knot.strength(now);
         if (str <= 0.05F || knot.pos.distanceTo(frame.camera) > 96.0) {
            continue;
         }
         Vector3f rel = frame.rel(knot.pos);
         putRelightSlot(count++, rel.x, rel.y, rel.z, 7.5F, 0.95F, 0.85F, 0.58F + 0.42F * cyanB, 1.05F * str);
      }

      for (int i = 0; i < this.impactRings.size() && count < MAX_RELIGHT_LIGHTS; i++) {
         ImpactRing ring = this.impactRings.get(i);
         float prog = ring.progress(now);
         if (prog < 0.0F || ring.pos.distanceTo(frame.camera) > 96.0) {
            continue;
         }
         Vector3f rel = frame.rel(ring.pos);
         float amp = (1.0F - prog) * (1.0F - prog);
         putRelightSlot(count++, rel.x, rel.y, rel.z, 6.8F, cyanR, cyanG, cyanB, 1.15F * amp);
      }

      this.lastRelightCount = count;
      return count;
   }

   private void putRelightSlot(int idx, float x, float y, float z, float rad, float r, float g, float b, float inten) {
      int o = idx * 4;
      this.relightPosRad[o] = x;
      this.relightPosRad[o + 1] = y;
      this.relightPosRad[o + 2] = z;
      this.relightPosRad[o + 3] = rad;
      this.relightColInt[o] = r;
      this.relightColInt[o + 1] = g;
      this.relightColInt[o + 2] = b;
      this.relightColInt[o + 3] = inten;
   }

   public float[] relightPosRadBuffer() {
      return this.relightPosRad;
   }

   public float[] relightColIntBuffer() {
      return this.relightColInt;
   }

   public int lastRelightCount() {
      return this.lastRelightCount;
   }

   /** 返回当前光幕系统对全局变形水平星芒（Anamorphic Streak，高阈值 2.75）的克制激励强度。 */
   public float currentOpticsStreakStrength() {
      float now = StellarisClock.renderTimeSeconds();
      float best = 0.0F;
      for (int i = 0; i < this.panels.size(); i++) {
         VeilPanel p = this.panels.get(i);
         if (p.expired(now)) {
            continue;
         }
         float fade = p.lifeFade(now);
         if (fade <= 0.05F) {
            continue;
         }
         float shuttleBoost = (p.revealFront(now) < 1.06F) ? 0.32F : ((p.mode == VeilMode.SLASH_COMBO) ? 0.16F : 0.22F);
         best = Math.max(best, shuttleBoost * fade);
      }
      for (int i = 0; i < this.starKnots.size(); i++) {
         best = Math.max(best, 0.30F * this.starKnots.get(i).strength(now));
      }
      for (int i = 0; i < this.impactRings.size(); i++) {
         float pr = this.impactRings.get(i).progress(now);
         if (pr >= 0.0F) {
            best = Math.max(best, 0.28F * (1.0F - pr));
         }
      }
      return best;
   }

   // ─────────────────────────── 6. 内部工具与状态诊断 ───────────────────────────

   private void addPanelWithCap(VeilPanel panel, float now) {
      StellarisQuality.Spec spec = StellarisPipeline.INSTANCE.quality().effectiveSpec();
      int cap = spec.effectiveVeilMaxPanels(StellarisConfigSnapshot.current().starSeaVeilMaxPanels());
      int effectiveCap = Math.max(2, cap);

      int activeNotFading = 0;
      for (int i = 0; i < this.panels.size(); i++) {
         if (this.panels.get(i).quickFadeStartSec < 0.0F) {
            activeNotFading++;
         }
      }
      if (activeNotFading >= effectiveCap) {
         // 超出软上限：将最旧的非受保护光幕平滑快速淡出（0.35s），绝不 1 帧硬砍闪烁
         for (int i = 0; i < this.panels.size(); i++) {
            VeilPanel cand = this.panels.get(i);
            if (!cand.protectedCustom && cand.quickFadeStartSec < 0.0F) {
               cand.quickFadeStartSec = now;
               cand.quickFadeDurationSec = 0.35F;
               break;
            }
         }
      }
      // 物理硬保护上限防止极端并发内存膨胀
      while (this.panels.size() >= Math.max(effectiveCap + 6, 26)) {
         this.panels.remove(0);
      }
      this.panels.add(panel);
   }

   private void burstSwordShatterParticles(Vec3 pos, StellarisParticles particles) {
      float phase = StellarisPhaseState.bladePhase();
      for (int k = 0; k < 8; k++) {
         float h1 = hashFloat(k * 37 + this.particleTickCursor * 13);
         float h2 = hashFloat(k * 53 + this.particleTickCursor * 19 + 3);
         float ang = h1 * 6.2831853F;
         float spd = 0.045F + h2 * 0.095F;
         int rgb = pickPhaseStarColor(phase, h2);
         particles.spawn(
            pos.x, pos.y, pos.z,
            (float)Math.cos(ang) * spd, (h1 - 0.35F) * 0.08F, (float)Math.sin(ang) * spd,
            pos.x, pos.y, pos.z,
            0.0F, 1.0F, 0.0F, 0.08F,
            0.036F + h2 * 0.025F, 0.10F, rgb, 3.0F,
            16 + (k & 7) * 2,
            StellarisParticles.Operator.ZERO_G_DRIFT,
            (k & 1) == 0 ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE
         );
      }
   }

   private void burstCollapseCrystals(VeilPanel panel, StellarisParticles particles) {
      if (panel.railA.size() < 2 || panel.railB.size() < 2) {
         return;
      }
      float phase = StellarisPhaseState.bladePhase();
      for (int k = 0; k < 28; k++) {
         float u = hashFloat(k * 23 + panel.id * 7);
         float v = hashFloat(k * 41 + panel.id * 11 + 5);
         Vec3 pos = samplePolyline(panel.railA, u).lerp(samplePolyline(panel.railB, u), v);
         float ang = (u + v) * 6.2831853F;
         int rgb = pickPhaseStarColor(phase, u);
         particles.spawn(
            pos.x, pos.y, pos.z,
            (float)Math.cos(ang) * 0.09F, (v - 0.45F) * 0.11F, (float)Math.sin(ang) * 0.09F,
            pos.x, pos.y, pos.z,
            0.0F, 1.0F, 0.0F, 0.10F,
            0.042F + v * 0.028F, 0.14F, rgb, 3.4F,
            24 + (k % 12),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            (k % 3 == 0) ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   private void ensureEffectAlive() {
      if (this.activeEffect == null || this.activeEffect.finished() || this.activeEffect.isCancelling()) {
         this.activeEffect = new StarSeaVeilFx();
         StellarisManager.add(this.activeEffect);
      } else {
         this.activeEffect.extendLife(24);
      }
   }

   private void spawnStarKnot(Vec3 pos, float now, float durationSec, float radius, boolean loopingPulse) {
      if (this.starKnots.size() >= 12) {
         this.starKnots.remove(0);
      }
      this.starKnots.add(new StarKnot(pos, now, durationSec, radius, this.nextSeed(), loopingPulse));
   }

   private void spawnImpactRing(Vec3 pos, Vec3 axisDir, float now, float durationSec, float maxRadius, boolean loopingDemo) {
      if (this.impactRings.size() >= 16) {
         this.impactRings.remove(0);
      }
      this.impactRings.add(new ImpactRing(pos, axisDir, now, durationSec, maxRadius, this.nextSeed(), loopingDemo));
   }

   private void burstStarKnotSparks(Vec3 pos, StellarisParticles particles) {
      float phase = StellarisPhaseState.bladePhase();
      for (int k = 0; k < 12; k++) {
         float h1 = hashFloat(k * 41 + this.particleTickCursor * 17 + 7);
         float h2 = hashFloat(k * 67 + this.particleTickCursor * 23 + 11);
         float ang = h1 * 6.2831853F;
         float spd = 0.07F + h2 * 0.14F;
         int rgb = (k < 4) ? 0xF5FEFF : ((k < 8) ? 0xFFD684 : pickPhaseStarColor(phase, h2));
         particles.spawn(
            pos.x, pos.y, pos.z,
            (float)Math.cos(ang) * spd, (h2 - 0.42F) * 0.12F, (float)Math.sin(ang) * spd,
            pos.x, pos.y, pos.z,
            0.0F, 1.0F, 0.0F, 0.08F,
            0.042F + h1 * 0.030F, 0.10F, rgb, 4.8F,
            14 + (k & 7) * 2,
            StellarisParticles.Operator.ZERO_G_DRIFT,
            (k % 3 == 0) ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   public boolean hasActiveVisuals() {
      if (!this.panels.isEmpty() || !this.showcaseSwords.isEmpty() || !this.starKnots.isEmpty() || !this.impactRings.isEmpty()) {
         return true;
      }
      for (TrackedSword tr : this.trackedSwords.values()) {
         if (tr.aliveInWorld || (tr.launched && !tr.pairedIntoVeil && tr.trail.size() >= 2)) {
            return true;
         }
      }
      return false;
   }

   public int activePanelCount() {
      return this.panels.size();
   }

   public int activeKnotCount() {
      return this.starKnots.size();
   }

   public int activeImpactRingCount() {
      return this.impactRings.size();
   }

   public int activeSwordCount() {
      int n = this.showcaseSwords.size();
      for (TrackedSword tr : this.trackedSwords.values()) {
         if (tr.aliveInWorld) {
            n++;
         }
      }
      return n;
   }

   public void recordVanillaSwordIntercepted() {
      this.interceptedSwordRenders++;
   }

   public int interceptedSwordRenders() {
      return this.interceptedSwordRenders;
   }

   public void clear() {
      this.panels.clear();
      this.trackedSwords.clear();
      this.stellarisSwordIds.clear();
      this.lastSlashByOwner.clear();
      this.lastLaunchedSwordByOwner.clear();
      this.showcaseSwords.clear();
      this.starKnots.clear();
      this.impactRings.clear();
      this.lastRelightCount = 0;
      this.activeEffect = null;
   }

   /** 判定是否应反转第二条轨，以避免两条曲线在放样时交叉扭结成蝴蝶结。 */
   private static boolean shouldReverseSecondRail(List<Vec3> a, List<Vec3> b) {
      Vec3 a0 = a.get(0);
      Vec3 a1 = a.get(a.size() - 1);
      Vec3 b0 = b.get(0);
      Vec3 b1 = b.get(b.size() - 1);
      double direct = a0.distanceTo(b0) + a1.distanceTo(b1);
      double reversed = a0.distanceTo(b1) + a1.distanceTo(b0);
      return reversed + 0.05 < direct;
   }

   private static double avgRailSeparation(List<Vec3> a, List<Vec3> b) {
      Vec3 a0 = a.get(0);
      Vec3 am = a.get(a.size() / 2);
      Vec3 a1 = a.get(a.size() - 1);
      Vec3 b0 = b.get(0);
      Vec3 bm = b.get(b.size() / 2);
      Vec3 b1 = b.get(b.size() - 1);
      return (a0.distanceTo(b0) + am.distanceTo(bm) + a1.distanceTo(b1)) / 3.0;
   }

   private static Vec3 samplePolyline(List<Vec3> pts, float t01) {
      int n = pts.size();
      if (n <= 1) {
         return pts.isEmpty() ? Vec3.ZERO : pts.get(0);
      }
      float s = Mth.clamp(t01, 0.0F, 1.0F) * (n - 1);
      int i0 = Math.min(n - 2, (int)Math.floor(s));
      return pts.get(i0).lerp(pts.get(i0 + 1), s - i0);
   }

   private float nextSeed() {
      this.seedCursor = this.seedCursor * 1664525 + 1013904223;
      return ((this.seedCursor >>> 8) & 0xFFFF) / 65536.0F;
   }

   private static float hashFloat(int x) {
      int h = x ^ (x >>> 16);
      h *= 0x7feb352d;
      h ^= h >>> 15;
      h *= 0x846ca68b;
      h ^= h >>> 16;
      return (h & 0x00FFFFFF) / 16777215.0F;
   }

   /** D8 方案 A 星芒色板（常态冰湖青/星白/梦幻电紫/星金 ↔ 相变态超新星炽紫/多普勒绯红/白热）。 */
   private static int pickPhaseStarColor(float phase, float rnd) {
      int baseCol;
      if (rnd < 0.34F) {
         baseCol = 0x5CEEFF; // 冰湖星青
      } else if (rnd < 0.62F) {
         baseCol = 0x9E78FF; // 梦幻电紫
      } else if (rnd < 0.82F) {
         baseCol = 0xEFFBFF; // 恒星白热
      } else if (rnd < 0.93F) {
         baseCol = 0xE29BFF; // 星尘微粉
      } else {
         baseCol = 0xFFD27D; // 天文星金
      }
      if (phase <= 0.02F) {
         return baseCol;
      }
      int surgeCol = (rnd < 0.45F) ? 0xD938FF : ((rnd < 0.80F) ? 0xFF3B5C : 0xFFF0F4);
      int r = Math.round(((baseCol >> 16) & 0xFF) * (1.0F - phase) + ((surgeCol >> 16) & 0xFF) * phase);
      int g = Math.round(((baseCol >> 8) & 0xFF) * (1.0F - phase) + ((surgeCol >> 8) & 0xFF) * phase);
      int b = Math.round((baseCol & 0xFF) * (1.0F - phase) + (surgeCol & 0xFF) * phase);
      return (Mth.clamp(r, 0, 255) << 16) | (Mth.clamp(g, 0, 255) << 8) | Mth.clamp(b, 0, 255);
   }
}
