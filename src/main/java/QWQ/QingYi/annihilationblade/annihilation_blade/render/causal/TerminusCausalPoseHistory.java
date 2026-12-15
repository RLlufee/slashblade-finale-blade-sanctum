package QWQ.QingYi.annihilationblade.annihilation_blade.render.causal;

import QWQ.QingYi.annihilationblade.render_engine.mesh.EntityMeshCapture;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntIterator;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃能力 B3：因果历史环形缓冲与真实骨骼居合残影烘焙中心（Step T3 落地，服务断空 / 归墟回响 / SA）。
 * <p>
 * <ul>
 *   <li><b>零 GC 轻量记录</b>：每客户端 tick 仅以原始浮点数组环形记录玩家及周围 {@code <= 40m} 交战生物过去
 *       {@code 36 tick (1.8s)} 的真实空间坐标、身体/头部偏航俯仰、步态相位与挥刀进度（每实体仅 ~1.4 KiB，不拍顶点）；</li>
 *   <li><b>按需真实骨骼重演</b>：仅在断空瞬闪、归墟因果溯源或 SA 审视真正生成残影的瞬间，按指定历史时刻的真实骨骼快照
 *       （叠加居合前倾与持刀轮廓）调用 {@link EntityMeshCapture#capturePlayerIaidoPose} 一次性烘焙真 3D 网格。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusCausalPoseHistory {
   public static final TerminusCausalPoseHistory INSTANCE = new TerminusCausalPoseHistory();

   /** 环形历史深度：36 tick = 1.8 秒完整因果记忆。 */
   public static final int HISTORY_LEN = 36;
   private static final int MAX_TRACKED_ENTITIES = 40;
   private static final double TRACK_RADIUS = 40.0;
   private static final int STALE_TICKS = 45;

   /** 不可变单帧因果姿态快照（用于生成残影或回溯定位）。 */
   public record PoseSnapshot(
      double x, double y, double z,
      float bodyYaw, float headYawOffset, float headPitch,
      float limbPos, float limbSpeed, float attackAnim,
      boolean crouching, long gameTime
   ) {
      public Vec3 feetPos() {
         return new Vec3(this.x, this.y, this.z);
      }
   }

   /** 单实体零 GC 环形原始数据槽。 */
   private static final class RingTrack {
      final double[] x = new double[HISTORY_LEN];
      final double[] y = new double[HISTORY_LEN];
      final double[] z = new double[HISTORY_LEN];
      final float[] bodyYaw = new float[HISTORY_LEN];
      final float[] headYawOff = new float[HISTORY_LEN];
      final float[] headPitch = new float[HISTORY_LEN];
      final float[] limbPos = new float[HISTORY_LEN];
      final float[] limbSpeed = new float[HISTORY_LEN];
      final float[] attackAnim = new float[HISTORY_LEN];
      final boolean[] crouching = new boolean[HISTORY_LEN];
      final long[] gameTime = new long[HISTORY_LEN];
      int head = -1;
      int count;
      long lastSeenTick;

      void push(LivingEntity entity, long tick) {
         int next = (this.head + 1) % HISTORY_LEN;
         this.x[next] = entity.getX();
         this.y[next] = entity.getY();
         this.z[next] = entity.getZ();
         this.bodyYaw[next] = entity.yBodyRot;
         this.headYawOff[next] = Mth.wrapDegrees(entity.yHeadRot - entity.yBodyRot);
         this.headPitch[next] = entity.getXRot();
         this.limbPos[next] = entity.walkAnimation.position();
         this.limbSpeed[next] = Math.min(1.0F, entity.walkAnimation.speed());
         this.attackAnim[next] = entity.getAttackAnim(1.0F);
         this.crouching[next] = entity.isCrouching();
         this.gameTime[next] = tick;
         this.head = next;
         if (this.count < HISTORY_LEN) {
            this.count++;
         }
         this.lastSeenTick = tick;
      }

      @Nullable
      PoseSnapshot sampleTicksAgo(int ticksAgo) {
         if (this.count <= 0 || this.head < 0) {
            return null;
         }
         int steps = Math.max(0, Math.min(this.count - 1, ticksAgo));
         int idx = (this.head - steps + HISTORY_LEN * 2) % HISTORY_LEN;
         return new PoseSnapshot(
            this.x[idx], this.y[idx], this.z[idx],
            this.bodyYaw[idx], this.headYawOff[idx], this.headPitch[idx],
            this.limbPos[idx], this.limbSpeed[idx], this.attackAnim[idx],
            this.crouching[idx], this.gameTime[idx]
         );
      }
   }

   private final Int2ObjectOpenHashMap<RingTrack> tracks = new Int2ObjectOpenHashMap<>();
   private long lastRecordedGameTime = Long.MIN_VALUE;

   private TerminusCausalPoseHistory() {
   }

   /** 每客户端非暂停 tick 轻量采样本地玩家及附近交战实体（仅存标量，零网格开销）。 */
   public void tick(ClientLevel level) {
      if (level == null) {
         this.clear();
         return;
      }
      long gameTime = level.getGameTime();
      if (gameTime == this.lastRecordedGameTime) {
         return;
      }
      this.lastRecordedGameTime = gameTime;

      Minecraft mc = Minecraft.getInstance();
      AbstractClientPlayer local = mc.player;
      if (local == null) {
         return;
      }

      this.recordEntity(local, gameTime);

      // 采样周围 40m 内活跃生物与玩家（上限 40 个，按视野距离自然截断）
      Vec3 center = local.position();
      AABB box = new AABB(center, center).inflate(TRACK_RADIUS);
      int recorded = 1;
      for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
         if (entity.getId() == local.getId()) {
            continue;
         }
         this.recordEntity(entity, gameTime);
         if (++recorded >= MAX_TRACKED_ENTITIES) {
            break;
         }
      }

      // 周期性清理离场或超距过期实体轨道
      if ((gameTime & 15L) == 0L && !this.tracks.isEmpty()) {
         IntIterator it = this.tracks.keySet().iterator();
         while (it.hasNext()) {
            int id = it.nextInt();
            RingTrack track = this.tracks.get(id);
            if (track == null || gameTime - track.lastSeenTick > STALE_TICKS) {
               it.remove();
            }
         }
      }
   }

   private void recordEntity(LivingEntity entity, long gameTime) {
      int id = entity.getId();
      RingTrack track = this.tracks.get(id);
      if (track == null) {
         if (this.tracks.size() >= MAX_TRACKED_ENTITIES * 2) {
            return;
         }
         track = new RingTrack();
         this.tracks.put(id, track);
      }
      track.push(entity, gameTime);
   }

   /** 读取指定实体过去 {@code ticksAgo}（0..35）时刻的真实因果姿态快照。 */
   @Nullable
   public PoseSnapshot sample(int entityId, int ticksAgo) {
      RingTrack track = this.tracks.get(entityId);
      return track == null ? null : track.sampleTicksAgo(ticksAgo);
   }

   /** 按当前实时姿态兜底构造快照（若实体刚刚进入视野尚未积累历史）。 */
   public PoseSnapshot snapshotOrLive(LivingEntity entity, int ticksAgo) {
      PoseSnapshot hist = this.sample(entity.getId(), ticksAgo);
      if (hist != null) {
         return hist;
      }
      return new PoseSnapshot(
         entity.getX(), entity.getY(), entity.getZ(),
         entity.yBodyRot, Mth.wrapDegrees(entity.yHeadRot - entity.yBodyRot), entity.getXRot(),
         entity.walkAnimation.position(), Math.min(1.0F, entity.walkAnimation.speed()),
         entity.getAttackAnim(1.0F), entity.isCrouching(),
         entity.level() != null ? entity.level().getGameTime() : 0L
      );
   }

   /**
    * 基于历史骨骼快照与目标斩击朝向烘焙一尊真 3D 玩家居合因果残影网格。
    *
    * @param caster        施法玩家实体
    * @param ticksAgo      回溯的因果历史帧数（0 = 当前，3~12 = 过去 0.15~0.60s 真实起手动作）
    * @param overrideYaw   居合斩向偏航角（度）
    * @param overridePitch 居合俯仰角（度）
    * @param iaidoLean     居合前倾与挥斩张力（0..1）
    * @param slashSwingRad 挥刀手臂偏转角（弧度）
    * @param seed          确定性随机种子
    */
   @Nullable
   public EntityMeshCapture.CapturedMesh bakePlayerIaidoGhost(
      @Nullable Entity caster,
      int ticksAgo,
      float overrideYaw,
      float overridePitch,
      float iaidoLean,
      float slashSwingRad,
      long seed
   ) {
      if (!(caster instanceof AbstractClientPlayer player)) {
         return null;
      }
      PoseSnapshot snap = this.snapshotOrLive(player, ticksAgo);
      // 将真实历史步态（limbPos/limbSpeed/crouching）与本次瞬闪居合斩向融合
      float headYawOff = Mth.clamp(snap.headYawOffset * 0.35F, -24.0F, 24.0F);
      float attackProg = Math.max(0.28F, Math.min(0.85F, snap.attackAnim > 0.05F ? snap.attackAnim : 0.34F));
      return EntityMeshCapture.capturePlayerIaidoPose(
         player,
         overrideYaw,
         headYawOff,
         Mth.clamp(overridePitch, -45.0F, 45.0F),
         snap.limbPos,
         Math.max(0.25F, snap.limbSpeed),
         attackProg,
         snap.crouching,
         iaidoLean,
         slashSwingRad,
         seed
      );
   }

   public void clear() {
      this.tracks.clear();
      this.lastRecordedGameTime = Long.MIN_VALUE;
   }

   public int trackedCount() {
      return this.tracks.size();
   }
}
