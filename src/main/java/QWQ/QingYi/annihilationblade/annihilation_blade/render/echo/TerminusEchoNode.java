package QWQ.QingYi.annihilationblade.annihilation_blade.render.echo;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.TerminusEchoPattern;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.causality.TerminusCausalityRiftRegistry;
import QWQ.QingYi.annihilationblade.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationblade.render_engine.mesh.MeshPlaneSlicer;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 SE 4「归墟回响·因果反噬」单次实例状态容器（Step T4.1b 电影级升格）。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusEchoNode {
   public static final int MIRROR_SHARD_COUNT = 12;
   public static final int MAX_LINKED_RIFTS = 3;
   public static final int TRACE_RING_COUNT = 4;
   public static final int DASH_LINE_COUNT = 10;

   public final int casterId;
   public final long seed;
   public final float scale;
   public final boolean projectileIntercepted;
   public final boolean deflectOnly;

   public final boolean hasMirror;
   public final Vec3 mirrorCenter;
   public final Vec3 mirrorNormal;
   public final Vec3 mirrorRight;
   public final Vec3 mirrorUp;

   public final Vec3[] shardDir = new Vec3[MIRROR_SHARD_COUNT];
   public final Vec3[] shardVel = new Vec3[MIRROR_SHARD_COUNT];
   public final float[] shardSpin = new float[MIRROR_SHARD_COUNT];
   public final float[] shardSize = new float[MIRROR_SHARD_COUNT];
   public final Vec3[] dashOffsets = new Vec3[DASH_LINE_COUNT];
   public final float[] dashPhases = new float[DASH_LINE_COUNT];
   public final boolean[] traceRingBursted = new boolean[TRACE_RING_COUNT];

   public int targetEntityId = -1;
   public Vec3 targetCenter;
   public float targetWidth = 0.8F;
   public float targetHeight = 1.8F;

   /** 跨 SE 联动：目标周边活跃 3D 因果坍缩裂痕快照（最多 3 座形成立体因果光网）。 */
   public final List<TerminusCausalityRiftRegistry.ActiveRiftSnapshot> linkedRifts = new ArrayList<>(MAX_LINKED_RIFTS);
   public boolean riftsQueried;

   /** B3 能力：攻击者发动攻击瞬间的过去残影。 */
   @Nullable public EntityMeshCapture.CapturedMesh attackerPastMesh;
   @Nullable public Vec3 attackerPastFeet;
   public boolean attackerPastTried;
   public boolean pastGhostShattered;

   /** 玩家冷靛虚影双姿态（起手蓄势 + 穿斩收刀）与敌后 B1 空间断面门。 */
   @Nullable public EntityMeshCapture.CapturedMesh playerReadyMesh;
   @Nullable public EntityMeshCapture.CapturedMesh playerFinishMesh;
   public Vec3 ghostStartFeet = Vec3.ZERO;
   public Vec3 ghostEndFeet = Vec3.ZERO;
   public float ghostHeight = 1.8F;
   public boolean playerGhostTried;

   /** 处决同步态与 3D 活体平面剖分数据（支持逐寸真实网格 GPU 粒子化消散）。 */
   public boolean executed;
   public float executeAge = TerminusEchoPattern.EXECUTE_TICK;
   public int abortedAt = -1;
   public Vec3 execCenter = Vec3.ZERO;
   public Vec3 slashDir = new Vec3(0.0, 0.0, 1.0);
   public Vec3 slashNormal = new Vec3(0.0, 1.0, 0.0);
   public Vec3 slashAltDir = new Vec3(1.0, 0.0, 0.0);
   public Vec3 slashA = Vec3.ZERO;
   public Vec3 slashB = Vec3.ZERO;
   public Vec3 slashAltA = Vec3.ZERO;
   public Vec3 slashAltB = Vec3.ZERO;
   public float slashLength = 3.6F;
   @Nullable public MeshPlaneSlicer.SplitMesh targetSplitMesh;
   @Nullable public ResourceLocation targetSkinTex;
   @Nullable public Vec3 targetFeetPos;
   public Vector3f sliceSlideDir = new Vector3f(1.0F, 0.25F, 0.0F);
   public boolean sliceAttempted;
   public boolean mirrorBurstEmitted;
   public boolean executeBurstEmitted;
   public boolean splitBurstEmitted;
   public boolean postKillRiftSpawned;
   public int dissolvedCursor;

   public TerminusEchoNode(
      int casterId,
      long seed,
      float scale,
      boolean projectileIntercepted,
      boolean deflectOnly,
      boolean hasMirror,
      Vec3 mirrorCenter,
      Vec3 mirrorNormal,
      Vec3 targetCenter
   ) {
      this.casterId = casterId;
      this.seed = seed;
      this.scale = Mth.clamp(scale, 0.5F, 2.2F);
      this.projectileIntercepted = projectileIntercepted;
      this.deflectOnly = deflectOnly;
      this.hasMirror = hasMirror;
      this.mirrorCenter = mirrorCenter;
      this.mirrorNormal = TerminusEchoPattern.safeNormalize(mirrorNormal, new Vec3(0.0, 0.0, 1.0));
      Vec3[] basis = buildPlaneBasis(this.mirrorNormal);
      this.mirrorRight = basis[0];
      this.mirrorUp = basis[1];
      this.targetCenter = targetCenter;
      this.initRandomKinematics();
   }

   private void initRandomKinematics() {
      RandomSource rand = RandomSource.create(this.seed ^ 0x4E6F6465L);
      for (int i = 0; i < MIRROR_SHARD_COUNT; i++) {
         double ang = (i + 0.5) / MIRROR_SHARD_COUNT * Math.PI * 2.0 + (rand.nextDouble() - 0.5) * 0.26;
         Vec3 radial = this.mirrorRight.scale(Math.cos(ang)).add(this.mirrorUp.scale(Math.sin(ang)));
         this.shardDir[i] = radial.normalize();
         double speed = 0.036 + rand.nextDouble() * 0.056;
         double driftN = (rand.nextDouble() - 0.30) * 0.045;
         this.shardVel[i] = this.shardDir[i].scale(speed).add(this.mirrorNormal.scale(driftN)).add(0.0, -0.006, 0.0);
         this.shardSpin[i] = (rand.nextFloat() - 0.5F) * 0.36F;
         this.shardSize[i] = (0.16F + rand.nextFloat() * 0.18F) * this.scale;
      }
      for (int i = 0; i < DASH_LINE_COUNT; i++) {
         double a = (i / (double)DASH_LINE_COUNT) * Math.PI * 2.0 + rand.nextDouble() * 0.35;
         double r = (0.28 + rand.nextDouble() * 0.62) * this.scale;
         this.dashOffsets[i] = new Vec3(Math.cos(a) * r, (rand.nextDouble() - 0.42) * 1.15 * this.scale, Math.sin(a) * r);
         this.dashPhases[i] = rand.nextFloat();
      }
   }

   /** 计算第 i 枚碎裂黑曜镜片在碎裂进度 shatterT 下的实时世界位置（供 GPU 粒子尾迹与网格共用）。 */
   public Vec3 resolveShardWorldPos(int idx, float radius, float shatterT) {
      float flight = shatterT * 19.0F;
      return this.mirrorCenter
         .add(this.shardDir[idx].scale(radius * 0.68F))
         .add(this.shardVel[idx].scale(flight));
   }

   public static Vec3[] buildPlaneBasis(Vec3 normal) {
      Vec3 n = TerminusEchoPattern.safeNormalize(normal, new Vec3(0.0, 0.0, 1.0));
      Vec3 upHint = Math.abs(n.y) > 0.90 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
      Vec3 right = TerminusEchoPattern.safeNormalize(n.cross(upHint), new Vec3(1.0, 0.0, 0.0));
      Vec3 up = TerminusEchoPattern.safeNormalize(right.cross(n), new Vec3(0.0, 1.0, 0.0));
      return new Vec3[]{right, up};
   }
}
