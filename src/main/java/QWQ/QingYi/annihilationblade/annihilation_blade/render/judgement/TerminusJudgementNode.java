package QWQ.QingYi.annihilationblade.annihilation_blade.render.judgement;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.causality.TerminusCausalityRiftRegistry;
import QWQ.QingYi.annihilationblade.render_engine.FxMath;
import QWQ.QingYi.annihilationblade.render_engine.mesh.EntityMeshCapture;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 SE 5「幻影审判·千刃星流」单次施法数据节点与多并发协调器（Step T4.2）。
 * <p>
 * 负责承载单次五幕演出的全部纯客户端零原生实体状态，并通过轻量静态 {@link Coordinator}
 * 在左键高频连发（服务端最多 4 组并发、20t 冷却）时统一仲裁：
 * <ul>
 *   <li>Stage 4 全屏锯齿晶裂切缝仅每帧合并提交 1 次（绝不叠加 3~4 次全屏切屏导致过曝与掉帧）；</li>
 *   <li>20t 内连续引爆时自适应衰减后续全屏切缝与冲击帧强度，同时保持 3D 折射碎镜与刃群满血；</li>
 *   <li>按活跃序列数平滑分配单次碎刃配额。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusJudgementNode {
   /** 二段切屏合拢与 3D 碎镜崩落黄金拍点（相对引爆 tick）。 */
   public static final float SECOND_WAVE_TICK = 7.5F;
   public static final int MAX_GLASS_PANES = 128;
   public static final int MAX_SLICED_TARGETS = 10;
   public static final int MAX_TOTAL_SLASH_STRINGS = 76;
   public static final int MAX_DEATH_CRYSTALS = 88;
   public static final int MAX_LOCK_SOUNDS = 6;
   public static final double RIFT_LINK_RADIUS = 18.0;

   public final int casterId;
   public final long seed;
   public final float seedFloat;
   public final float scale;
   public final float range;
   public final int masterCount;
   public final int subPerMaster;
   public final int trackerPerSub;
   public final int maxTotalShards;
   public final int stringsPerTarget;
   public final Vec3 initialLook;

   public Vec3 casterAnchor;
   public Vec3 casterLook;
   public Vec3 focalAnchor;

   public final List<TargetAnchor> targets = new ArrayList<>();
   public final List<ShardUnit> shards = new ArrayList<>();
   public final List<SplitPulse> splitPulses = new ArrayList<>();
   public final List<SlashString> slashStrings = new ArrayList<>();
   public final List<SlashString> echoStrings = new ArrayList<>();
   public final List<BurstArc> burstArcs = new ArrayList<>();
   public final List<ResonanceChord> resonanceChords = new ArrayList<>();
   public final List<GlassPane> glassPanes = new ArrayList<>();
   public final List<DeathCrystal> deathCrystals = new ArrayList<>();
   public final List<TerminusJudgementSliceRenderer.MultiSliceMesh> slicedTargets = new ArrayList<>();
   public final List<TerminusCausalityRiftRegistry.ActiveRiftSnapshot> linkedRifts = new ArrayList<>();

   public int detonateAt;
   public boolean detonated;
   public boolean snapTriggered;
   public boolean inhaleAudioPlayed;
   public boolean riftsQueried;
   public int cancelledAt = -1;
   public int simulatedTicks;
   /** 连发自适应衰减系数（1.0=首次/单发满血；20t 内连爆递减至 0.42..0.68 仅作用于全屏切缝与冲击帧）。 */
   public float screenAttenuation = 1.0F;
   public boolean debugForceBlueprint;
   public boolean debugAutoDetonate;

   public TerminusJudgementNode(
      int casterId, long seed, float scale, float range,
      int masterCount, int subPerMaster, int trackerPerSub, int maxTotalShards, int stringsPerTarget,
      Vec3 casterAnchor, Vec3 initialLook, int defaultDetonateTick
   ) {
      this.casterId = casterId;
      this.seed = seed;
      this.seedFloat = (float)((seed & 0xFFFFL) / 65535.0 * 97.0);
      this.scale = scale;
      this.range = range;
      this.masterCount = masterCount;
      this.subPerMaster = subPerMaster;
      this.trackerPerSub = trackerPerSub;
      this.maxTotalShards = maxTotalShards;
      this.stringsPerTarget = stringsPerTarget;
      this.casterAnchor = casterAnchor;
      this.initialLook = initialLook.lengthSqr() > 1.0E-5 ? initialLook.normalize() : new Vec3(0.0, 0.0, 1.0);
      this.casterLook = this.initialLook;
      this.focalAnchor = casterAnchor;
      this.detonateAt = defaultDetonateTick;
   }

   public void recomputeFocal() {
      if (this.targets.isEmpty()) {
         this.focalAnchor = this.casterAnchor;
         return;
      }
      double sx = 0.0;
      double sy = 0.0;
      double sz = 0.0;
      for (int i = 0; i < this.targets.size(); i++) {
         Vec3 c = this.targets.get(i).center;
         sx += c.x;
         sy += c.y;
         sz += c.z;
      }
      double inv = 1.0 / this.targets.size();
      this.focalAnchor = new Vec3(sx * inv, sy * inv, sz * inv);
   }

   public float overloadFactor(float ageF) {
      if (this.cancelledAt >= 0) {
         return 0.0F;
      }
      if (!this.detonated) {
         float start = Math.max(0.0F, this.detonateAt - 8.0F);
         return FxMath.easeInCubic(FxMath.window(ageF, start, this.detonateAt));
      }
      return 1.0F - FxMath.window(ageF, this.detonateAt, this.detonateAt + 7.0F);
   }

   public float cancelDissolve(float ageF) {
      return this.cancelledAt < 0 ? 0.0F : FxMath.window(ageF, this.cancelledAt, this.cancelledAt + 8.0F);
   }

   public static Vec3[] orthoBasis(Vec3 axis) {
      Vec3 f = axis.lengthSqr() > 1.0E-6 ? axis.normalize() : new Vec3(0.0, 0.0, 1.0);
      Vec3 ref = Math.abs(f.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
      Vec3 r = f.cross(ref).normalize();
      Vec3 u = r.cross(f).normalize();
      return new Vec3[]{r, u, f};
   }

   // ───────────────────────────── 子数据结构 ─────────────────────────────

   public static final class TargetAnchor {
      public final int entityId;
      public final float lockAt;
      public final double yawOffset;
      public Vec3 feet;
      public Vec3 center;
      public float width;
      public float height;
      @Nullable public EntityMeshCapture.CapturedMesh capturedMesh;
      @Nullable public ResourceLocation skinTex;
      public Vec3 capturedFeet;

      public TargetAnchor(int entityId, Vec3 feet, float width, float height, float lockAt, double yawOffset) {
         this.entityId = entityId;
         this.feet = feet;
         this.width = Math.max(0.6F, width);
         this.height = Math.max(0.8F, height);
         this.center = feet.add(0.0, this.height * 0.5, 0.0);
         this.lockAt = lockAt;
         this.yawOffset = yawOffset;
         this.capturedFeet = feet;
      }

      public void updateFromEntity(Entity entity) {
         this.feet = entity.position();
         this.width = Math.max(0.6F, entity.getBbWidth());
         this.height = Math.max(0.8F, entity.getBbHeight());
         this.center = this.feet.add(0.0, this.height * 0.5, 0.0);
      }

      public Vec3 top() {
         return this.feet.add(0.0, this.height, 0.0);
      }
   }

   public static final class ShardUnit {
      public final int id;
      /** 0=母刃反曲太刀, 1=子刃折面晶刃, 2=追踪崩裂针刃 */
      public final int role;
      public final int parentIdx;
      public final int slot;
      public final int targetIdx;
      public final Vec3 unsheathePos;
      public final int spawnTick;
      public final int detachTick;
      public final int arriveTick;
      public final int motionMode;
      public final int orbitLayer;
      public final double orbitPhase;
      public final double orbitOmega;
      public final double motionFreq;
      public final double motionPhase;
      public final double arcScale;
      public final double liftAmp;
      public final float lengthScale;
      public final float rollPhase;
      public final float rollSpeed;
      public final float seed01;

      public final Vec3[] trailRing;
      public int trailHead;
      public int trailCount;

      public boolean active;
      public boolean fromRift;
      public int riftIndex = -1;
      public boolean pursueStarted;
      public Vec3 pursueStartPos;
      public int pursueStartTick;

      public double orbitAngle;
      public Vec3 pos;
      public Vec3 prevPos;
      public Vec3 vel = Vec3.ZERO;
      public Vec3 dir = new Vec3(0.0, 0.0, 1.0);
      public Vec3 prevDir = new Vec3(0.0, 0.0, 1.0);

      public int recallAt = Integer.MAX_VALUE;
      public int recallDur = 12;
      public boolean recallStarted;
      public boolean recalled;
      public Vec3 recallStartPos = Vec3.ZERO;
      public Vec3 recallControlOffset = Vec3.ZERO;

      public ShardUnit(
         int id, int role, int parentIdx, int slot, int targetIdx,
         Vec3 initPos, Vec3 unsheathePos,
         int spawnTick, int detachTick, int arriveTick,
         int motionMode, int orbitLayer, double orbitPhase, double orbitOmega,
         float lengthScale, int trailCapacity, RandomSource rng
      ) {
         this.id = id;
         this.role = role;
         this.parentIdx = parentIdx;
         this.slot = slot;
         this.targetIdx = targetIdx;
         this.unsheathePos = unsheathePos;
         this.spawnTick = spawnTick;
         this.detachTick = detachTick;
         this.arriveTick = arriveTick;
         this.motionMode = motionMode;
         this.orbitLayer = orbitLayer;
         this.orbitPhase = orbitPhase;
         this.orbitAngle = orbitPhase;
         this.orbitOmega = orbitOmega;
         this.motionFreq = 0.11 + rng.nextDouble() * 0.09;
         this.motionPhase = rng.nextDouble() * FxMath.TAU;
         this.arcScale = 0.52 + rng.nextDouble() * 0.48;
         this.liftAmp = (rng.nextDouble() - 0.10) * 1.55;
         this.lengthScale = lengthScale;
         this.rollPhase = rng.nextFloat() * FxMath.TAU;
         this.rollSpeed = (rng.nextBoolean() ? 1.0F : -1.0F) * (0.14F + rng.nextFloat() * 0.20F);
         this.seed01 = rng.nextFloat();
         this.pos = initPos;
         this.prevPos = initPos;
         this.pursueStartPos = initPos;
         this.trailRing = new Vec3[trailCapacity];
         this.resetTrail(initPos);
      }

      public void resetTrail(Vec3 origin) {
         this.trailHead = 0;
         this.trailCount = 1;
         this.trailRing[0] = origin;
      }

      public void pushTrail(Vec3 p) {
         if (this.trailCount > 0 && this.trailRing[this.trailHead].distanceToSqr(p) < 1.0E-5) {
            return;
         }
         this.trailHead = (this.trailHead + 1) % this.trailRing.length;
         this.trailRing[this.trailHead] = p;
         if (this.trailCount < this.trailRing.length) {
            this.trailCount++;
         }
      }

      public Vec3 trailAt(int ageIndex) {
         int idx = this.trailHead - ageIndex;
         if (idx < 0) {
            idx += this.trailRing.length;
         }
         return this.trailRing[idx];
      }

      public Vec3 interpolatedPos(float partialTick) {
         return new Vec3(
            this.prevPos.x + (this.pos.x - this.prevPos.x) * partialTick,
            this.prevPos.y + (this.pos.y - this.prevPos.y) * partialTick,
            this.prevPos.z + (this.pos.z - this.prevPos.z) * partialTick
         );
      }

      public Vec3 interpolatedDir(float partialTick) {
         double dx = this.prevDir.x + (this.dir.x - this.prevDir.x) * partialTick;
         double dy = this.prevDir.y + (this.dir.y - this.prevDir.y) * partialTick;
         double dz = this.prevDir.z + (this.dir.z - this.prevDir.z) * partialTick;
         double l2 = dx * dx + dy * dy + dz * dz;
         if (l2 < 1.0E-7) {
            return this.dir;
         }
         double inv = 1.0 / Math.sqrt(l2);
         return new Vec3(dx * inv, dy * inv, dz * inv);
      }
   }

   public static final class SplitPulse {
      public final Vec3 pos;
      public final float tint01;
      public final float size;
      public final int maxAge;
      public final boolean fromRift;
      public int age;

      public SplitPulse(Vec3 pos, float tint01, float size, int maxAge, boolean fromRift) {
         this.pos = pos;
         this.tint01 = tint01;
         this.size = size;
         this.maxAge = maxAge;
         this.fromRift = fromRift;
      }
   }

   public record SlashString(Vec3 a, Vec3 b, float delay, boolean major, float slipSign, float weight, float tint01, float seed01) {
   }

   public record BurstArc(Vec3 center, Vector3f u, Vector3f v, float innerR, float outerR, float startAng, float endAng, float delay, float duration, float tint01, float seed01) {
   }

   public record ResonanceChord(Vec3 a, Vec3 b, float delay, float tint01, float seed01) {
   }

   /** EFN 升维版真 3D 折射碎镜穹片 / 重力翻滚下坠碎玻璃（3~5 边形不规则锋锐多面片）。 */
   public static final class GlassPane {
      public final int layer; // 0=外层穹片, 1=第二层交叠片
      public final int sides; // 3, 4, 或 5
      public final float[] localU = new float[5];
      public final float[] localV = new float[5];
      public final float[] edgeLit = new float[5]; // 仅 1~2 条迎光棱为 1.0，其余 0.0
      public final float seed01;
      public final float radius;
      public final float appearDelay;
      public final float dissolveStart;
      public final float dissolveDur;
      public final Vector3f spinAxis;
      public final float idleSpin;
      public final float fallSpin;
      public final float gravity;
      public final Vector3f baseU;
      public final Vector3f baseV;
      public final Vector3f burstVel;

      public Vec3 pos;
      public Vec3 prevPos;
      public Vec3 vel = Vec3.ZERO;
      public float angle;
      public float prevAngle;
      public boolean snapped;

      public GlassPane(
         int layer, int sides, Vec3 origin, Vector3f baseU, Vector3f baseV,
         float radius, float appearDelay, float dissolveStart, float dissolveDur,
         Vector3f spinAxis, float idleSpin, float fallSpin, float gravity, Vector3f burstVel, RandomSource rng
      ) {
         this.layer = layer;
         this.sides = Mth.clamp(sides, 3, 5);
         this.pos = origin;
         this.prevPos = origin;
         this.baseU = new Vector3f(baseU).normalize();
         this.baseV = new Vector3f(baseV).normalize();
         this.radius = radius;
         this.appearDelay = appearDelay;
         this.dissolveStart = dissolveStart;
         this.dissolveDur = dissolveDur;
         this.spinAxis = new Vector3f(spinAxis).normalize();
         this.idleSpin = idleSpin;
         this.fallSpin = fallSpin;
         this.gravity = gravity;
         this.burstVel = new Vector3f(burstVel);
         this.seed01 = rng.nextFloat();

         // 生成狭长锋锐的匕首级玻璃崩裂片（突出主尖角，告别胖菱形与绿纸板感）
         float step = (float)(Math.PI * 2.0 / this.sides);
         float baseAng = rng.nextFloat() * FxMath.TAU;
         float elong = 0.34F + rng.nextFloat() * 0.24F;
         for (int i = 0; i < this.sides; i++) {
            float a = baseAng + step * i + (rng.nextFloat() - 0.5F) * step * 0.46F;
            float rScale = 0.46F + rng.nextFloat() * 0.46F;
            if (i == 0) {
               rScale = 1.42F + rng.nextFloat() * 0.30F; // 狭长尖刺主锋
            } else if (i == this.sides / 2) {
               rScale = 0.92F + rng.nextFloat() * 0.28F;
            }
            float rawX = Mth.cos(a) * rScale;
            float rawY = Mth.sin(a) * rScale * elong;
            float cs = Mth.cos(baseAng), sn = Mth.sin(baseAng);
            this.localU[i] = rawX * cs - rawY * sn;
            this.localV[i] = rawX * sn + rawY * cs;
            this.edgeLit[i] = 0.20F; // 背光棱保留微妙蓝宝微光
         }
         // 1 条炽亮迎光主棱 + 1 条次亮相邻棱，形成宝石切面立体闪耀
         int litIdx = rng.nextInt(this.sides);
         this.edgeLit[litIdx] = 1.0F;
         this.edgeLit[(litIdx + 1) % this.sides] = rng.nextFloat() < 0.72F ? 0.68F : 0.38F;
      }

      public Vec3 interpolatedPos(float pt) {
         return new Vec3(
            this.prevPos.x + (this.pos.x - this.prevPos.x) * pt,
            this.prevPos.y + (this.pos.y - this.prevPos.y) * pt,
            this.prevPos.z + (this.pos.z - this.prevPos.z) * pt
         );
      }

      public float interpolatedAngle(float pt) {
         return this.prevAngle + (this.angle - this.prevAngle) * pt;
      }
   }

   /** 目标被斩杀后原位弹出的慢动作浮空晶化碎刃。 */
   public static final class DeathCrystal {
      public double x, y, z, px, py, pz;
      public double vx, vy, vz;
      public final int delayTick;
      public int life;
      public final int maxLife;
      public final float size;
      public final int role; // 1=子刃, 2=追踪针刃
      public final float phase;
      public final float spinSpeed;
      public final float seed01;

      public DeathCrystal(Vec3 origin, double vx, double vy, double vz, int delayTick, int life, float size, int role, float phase, float spinSpeed, float seed01) {
         this.x = this.px = origin.x;
         this.y = this.py = origin.y;
         this.z = this.pz = origin.z;
         this.vx = vx;
         this.vy = vy;
         this.vz = vz;
         this.delayTick = delayTick;
         this.life = life;
         this.maxLife = life;
         this.size = size;
         this.role = role;
         this.phase = phase;
         this.spinSpeed = spinSpeed;
         this.seed01 = seed01;
      }

      public void tick() {
         this.px = this.x;
         this.py = this.y;
         this.pz = this.z;
         this.x += this.vx;
         this.y += this.vy;
         this.z += this.vz;
         this.vx *= 0.84;
         this.vy = this.vy * 0.84 + 0.009;
         this.vz *= 0.84;
         this.life--;
      }

      public Vec3 position(float pt) {
         return new Vec3(this.px + (this.x - this.px) * pt, this.py + (this.y - this.py) * pt, this.pz + (this.z - this.pz) * pt);
      }
   }

   // ───────────────────────────── 多并发自适应协调器 ─────────────────────────────

   public static final class Coordinator {
      private static final List<TerminusJudgementFx> ACTIVE = new ArrayList<>(6);
      private static long lastDetonateMs = Long.MIN_VALUE;
      private static int consecutiveDetonates;
      private static int lastShatterFrame = Integer.MIN_VALUE;

      private Coordinator() {
      }

      public static void register(TerminusJudgementFx fx) {
         if (fx != null && !ACTIVE.contains(fx)) {
            ACTIVE.add(fx);
         }
      }

      public static void unregister(TerminusJudgementFx fx) {
         ACTIVE.remove(fx);
      }

      public static int activeCount() {
         return ACTIVE.size();
      }

      public static List<TerminusJudgementFx> activeInstances() {
         return ACTIVE;
      }

      /** 20t（~1.05s）内连续左键引爆时返回衰减后的全屏切缝/冲击帧权重（3D 碎镜与刃群不受此衰减）。 */
      public static float claimDetonateScreenWeight() {
         long now = System.currentTimeMillis();
         if (now - lastDetonateMs <= 1150L) {
            consecutiveDetonates = Math.min(4, consecutiveDetonates + 1);
         } else {
            consecutiveDetonates = 0;
         }
         lastDetonateMs = now;
         return switch (consecutiveDetonates) {
            case 0 -> 1.0F;
            case 1 -> 0.78F;
            case 2 -> 0.64F;
            default -> 0.55F;
         };
      }

      /** 确保同一渲染帧仅由一个实例提交合并后的 Stage 4 {@code ab_judgement_shatter} 通道。 */
      public static boolean tryClaimShatterPass(int frameSeq) {
         if (lastShatterFrame == frameSeq) {
            return false;
         }
         lastShatterFrame = frameSeq;
         return true;
      }

      public static void clear() {
         ACTIVE.clear();
         lastDetonateMs = Long.MIN_VALUE;
         consecutiveDetonates = 0;
         lastShatterFrame = Integer.MIN_VALUE;
      }
   }
}
