package QWQ.QingYi.annihilationblade.annihilation_blade.render.presence;

import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃背部奇观「方案 C」世界空间姿态历史环形缓冲（Step T2.6 零 GC 实现）。
 * <p>
 * <ul>
 *   <li><b>8 片主碎镜（每片 14 节点）</b>：记录每片碎镜真实上下主锋尖的世界坐标（{@code top / bot}）、
 *       时间戳、速度归一化值与过载强度，用于扫掠出随碎镜翻转自然扭转的「断界墨影绸带 × 锋尖双细丝」；</li>
 *   <li><b>16 枚小碎晶（每枚 8 节点）</b>：记录世界坐标与闪光强度，用于绘制 6~7 段丝滑弯曲的冷青星弧彗尾；</li>
 *   <li><b>严格 FPS 无关与防拉丝保护</b>：0 号槽永远锚定本帧实时尖端（零脱节），按固定 {@code ~16ms} 节拍推进历史环；
 *       单帧位移超过 {@code 12m}（瞬移/切维/重生）或长时间停帧自动清空，待机静止时通过平滑速度门控保持主碎镜 0 杂乱留白。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPresenceTrailHistory {
   public static final int MAX_SHARDS = TerminusPresenceSpecs.MAX_SHARDS;
   public static final int MAX_MICROS = TerminusPresenceSpecs.MAX_MICRO_SHARDS;
   public static final int SHARD_NODES = 14;
   public static final int MICRO_NODES = 8;

   /** 历史点固定步进节拍（约 60Hz），保证 30/60/144/240 FPS 拖尾弧长与曲率一致。 */
   private static final float SHARD_COMMIT_INTERVAL = 0.016F;
   private static final float MICRO_COMMIT_INTERVAL = 0.015F;
   /** 单帧瞬移防拉丝阈值平方（12m^2 = 144）。 */
   private static final double TELEPORT_DIST_SQ = 144.0;

   // ── 8 片主碎镜双锋尖历史环表（0 = 本帧实时位置，1..count-1 = 由新到旧的历史点） ──
   private final double[][] shTopX = new double[MAX_SHARDS][SHARD_NODES];
   private final double[][] shTopY = new double[MAX_SHARDS][SHARD_NODES];
   private final double[][] shTopZ = new double[MAX_SHARDS][SHARD_NODES];
   private final double[][] shBotX = new double[MAX_SHARDS][SHARD_NODES];
   private final double[][] shBotY = new double[MAX_SHARDS][SHARD_NODES];
   private final double[][] shBotZ = new double[MAX_SHARDS][SHARD_NODES];
   private final float[][] shTime = new float[MAX_SHARDS][SHARD_NODES];
   private final float[][] shSpeedNorm = new float[MAX_SHARDS][SHARD_NODES];
   private final float[][] shOvercharge = new float[MAX_SHARDS][SHARD_NODES];
   private final int[] shCount = new int[MAX_SHARDS];
   private final float[] shLastCommitTime = new float[MAX_SHARDS];
   private final float[] shLastSampleTime = new float[MAX_SHARDS];
   private final double[] shPrevMidX = new double[MAX_SHARDS];
   private final double[] shPrevMidY = new double[MAX_SHARDS];
   private final double[] shPrevMidZ = new double[MAX_SHARDS];
   private final float[] shSmoothSpeed = new float[MAX_SHARDS];
   private final float[] shSmoothGain = new float[MAX_SHARDS];

   // ── 16 枚小碎晶弯曲星弧历史环表 ──
   private final double[][] miX = new double[MAX_MICROS][MICRO_NODES];
   private final double[][] miY = new double[MAX_MICROS][MICRO_NODES];
   private final double[][] miZ = new double[MAX_MICROS][MICRO_NODES];
   private final float[][] miTime = new float[MAX_MICROS][MICRO_NODES];
   private final float[][] miFlash = new float[MAX_MICROS][MICRO_NODES];
   private final int[] miCount = new int[MAX_MICROS];
   private final float[] miLastCommitTime = new float[MAX_MICROS];
   private final float[] miLastSampleTime = new float[MAX_MICROS];
   private final float[] miSmoothSpeed = new float[MAX_MICROS];

   /** 清空所有历史轨迹（切换状态、离场隐藏或重新部署时调用）。 */
   public void clearAll() {
      for (int i = 0; i < MAX_SHARDS; i++) {
         this.clearShard(i);
      }
      for (int i = 0; i < MAX_MICROS; i++) {
         this.clearMicro(i);
      }
   }

   public void clearShard(int idx) {
      if (idx < 0 || idx >= MAX_SHARDS) {
         return;
      }
      this.shCount[idx] = 0;
      this.shLastCommitTime[idx] = -1.0F;
      this.shLastSampleTime[idx] = -1.0F;
      this.shSmoothSpeed[idx] = 0.0F;
      this.shSmoothGain[idx] = 0.0F;
   }

   public void clearMicro(int idx) {
      if (idx < 0 || idx >= MAX_MICROS) {
         return;
      }
      this.miCount[idx] = 0;
      this.miLastCommitTime[idx] = -1.0F;
      this.miLastSampleTime[idx] = -1.0F;
      this.miSmoothSpeed[idx] = 0.0F;
   }

   /**
    * 记录第 {@code idx} 片主碎镜本帧的上下主锋尖世界坐标，并更新速度平滑门控与过载记忆。
    */
   public void sampleShard(
      int idx, float simTimeSec,
      double topX, double topY, double topZ,
      double botX, double botY, double botZ,
      float kickStrength, float tearFlash, float flipRate, float tetherFlash
   ) {
      if (idx < 0 || idx >= MAX_SHARDS) {
         return;
      }
      double midX = 0.5 * (topX + botX);
      double midY = 0.5 * (topY + botY);
      double midZ = 0.5 * (topZ + botZ);

      int cnt = this.shCount[idx];
      float prevT = this.shLastSampleTime[idx];
      if (cnt == 0 || prevT < 0.0F || simTimeSec < prevT - 0.05F || (simTimeSec - prevT) > 0.65F) {
         this.initShardHead(idx, simTimeSec, topX, topY, topZ, botX, botY, botZ, midX, midY, midZ);
         return;
      }

      double dx = midX - this.shPrevMidX[idx];
      double dy = midY - this.shPrevMidY[idx];
      double dz = midZ - this.shPrevMidZ[idx];
      double distSq = dx * dx + dy * dy + dz * dz;
      if (distSq > TELEPORT_DIST_SQ) {
         this.initShardHead(idx, simTimeSec, topX, topY, topZ, botX, botY, botZ, midX, midY, midZ);
         return;
      }

      float dt = simTimeSec - prevT;
      if (dt > 1.0E-4F) {
         float instSpeed = (float)(Math.sqrt(distSq) / dt);
         float alphaSpd = 1.0F - (float)Math.exp(-dt * 16.0);
         this.shSmoothSpeed[idx] += (Math.min(instSpeed, 24.0F) - this.shSmoothSpeed[idx]) * alphaSpd;

         // 速度平滑门控：待机呼吸漂移 (~0.08m/s) 严格归零；行走/奔跑/急转/拔刀爆散丝滑苏醒！
         float spd = this.shSmoothSpeed[idx];
         float speedGate = smoothstep(0.65F, 3.20F, spd);
         float burstGate = Mth.clamp(kickStrength * 1.45F + tearFlash * 1.20F, 0.0F, 1.0F);
         float flipGate = Mth.clamp(smoothstep(0.95F, 2.80F, Math.abs(flipRate)) * 0.42F, 0.0F, 0.42F);
         float targetGain = Mth.clamp(Math.max(speedGate, Math.max(burstGate, flipGate)), 0.0F, 1.0F);
         float rate = (targetGain > this.shSmoothGain[idx]) ? 18.0F : 7.5F;
         this.shSmoothGain[idx] += (targetGain - this.shSmoothGain[idx]) * (1.0F - (float)Math.exp(-dt * rate));
      }

      float speedNorm = Mth.clamp((this.shSmoothSpeed[idx] - 0.55F) / 5.20F, 0.0F, 1.0F);
      float overcharge = Mth.clamp(tearFlash * 1.25F + kickStrength * 0.65F + tetherFlash * 0.55F, 0.0F, 1.0F);

      // 到达固定采样节拍或产生足够位移时推进历史环（节点 0 始终保活为本帧实时尖端）
      float sinceCommit = simTimeSec - this.shLastCommitTime[idx];
      double cDx = midX - 0.5 * (this.shTopX[idx][1 < cnt ? 1 : 0] + this.shBotX[idx][1 < cnt ? 1 : 0]);
      double cDy = midY - 0.5 * (this.shTopY[idx][1 < cnt ? 1 : 0] + this.shBotY[idx][1 < cnt ? 1 : 0]);
      double cDz = midZ - 0.5 * (this.shTopZ[idx][1 < cnt ? 1 : 0] + this.shBotZ[idx][1 < cnt ? 1 : 0]);
      double commitDistSq = cDx * cDx + cDy * cDy + cDz * cDz;

      if (sinceCommit >= SHARD_COMMIT_INTERVAL || commitDistSq >= 0.022) {
         int newCnt = Math.min(SHARD_NODES, cnt + 1);
         for (int k = newCnt - 1; k >= 1; k--) {
            this.shTopX[idx][k] = this.shTopX[idx][k - 1];
            this.shTopY[idx][k] = this.shTopY[idx][k - 1];
            this.shTopZ[idx][k] = this.shTopZ[idx][k - 1];
            this.shBotX[idx][k] = this.shBotX[idx][k - 1];
            this.shBotY[idx][k] = this.shBotY[idx][k - 1];
            this.shBotZ[idx][k] = this.shBotZ[idx][k - 1];
            this.shTime[idx][k] = this.shTime[idx][k - 1];
            this.shSpeedNorm[idx][k] = this.shSpeedNorm[idx][k - 1];
            this.shOvercharge[idx][k] = this.shOvercharge[idx][k - 1];
         }
         this.shCount[idx] = newCnt;
         this.shLastCommitTime[idx] = simTimeSec;
      }

      // 更新 0 号槽为本帧精确实时位置（头端与实体尖端 0mm 脱节！）
      this.shTopX[idx][0] = topX;
      this.shTopY[idx][0] = topY;
      this.shTopZ[idx][0] = topZ;
      this.shBotX[idx][0] = botX;
      this.shBotY[idx][0] = botY;
      this.shBotZ[idx][0] = botZ;
      this.shTime[idx][0] = simTimeSec;
      this.shSpeedNorm[idx][0] = Math.max(speedNorm, kickStrength * 0.85F);
      this.shOvercharge[idx][0] = overcharge;

      this.shPrevMidX[idx] = midX;
      this.shPrevMidY[idx] = midY;
      this.shPrevMidZ[idx] = midZ;
      this.shLastSampleTime[idx] = simTimeSec;
   }

   private void initShardHead(
      int idx, float simTimeSec,
      double topX, double topY, double topZ,
      double botX, double botY, double botZ,
      double midX, double midY, double midZ
   ) {
      this.shTopX[idx][0] = topX;
      this.shTopY[idx][0] = topY;
      this.shTopZ[idx][0] = topZ;
      this.shBotX[idx][0] = botX;
      this.shBotY[idx][0] = botY;
      this.shBotZ[idx][0] = botZ;
      this.shTime[idx][0] = simTimeSec;
      this.shSpeedNorm[idx][0] = 0.0F;
      this.shOvercharge[idx][0] = 0.0F;
      this.shCount[idx] = 1;
      this.shLastCommitTime[idx] = simTimeSec;
      this.shLastSampleTime[idx] = simTimeSec;
      this.shPrevMidX[idx] = midX;
      this.shPrevMidY[idx] = midY;
      this.shPrevMidZ[idx] = midZ;
      this.shSmoothSpeed[idx] = 0.0F;
      this.shSmoothGain[idx] = 0.0F;
   }

   /** 记录第 {@code idx} 枚小碎晶本帧世界坐标，驱动 6~7 段弯曲星弧彗尾。 */
   public void sampleMicro(int idx, float simTimeSec, double wx, double wy, double wz, float flash, float microAlpha) {
      if (idx < 0 || idx >= MAX_MICROS) {
         return;
      }
      if (microAlpha <= 0.04F) {
         this.clearMicro(idx);
         return;
      }
      int cnt = this.miCount[idx];
      float prevT = this.miLastSampleTime[idx];
      if (cnt == 0 || prevT < 0.0F || simTimeSec < prevT - 0.05F || (simTimeSec - prevT) > 0.50F) {
         this.initMicroHead(idx, simTimeSec, wx, wy, wz, flash);
         return;
      }
      double dx = wx - this.miX[idx][0];
      double dy = wy - this.miY[idx][0];
      double dz = wz - this.miZ[idx][0];
      double distSq = dx * dx + dy * dy + dz * dz;
      // 剥离组重生跳回裂口（位移 > 0.48m）或玩家瞬移时立刻清空防拉长线！
      if (distSq > 0.23 && TerminusPresenceSpecs.MICRO_SPECS[idx].group == TerminusPresenceSpecs.MICRO_GROUP_EJECT) {
         this.initMicroHead(idx, simTimeSec, wx, wy, wz, flash);
         return;
      }
      if (distSq > TELEPORT_DIST_SQ) {
         this.initMicroHead(idx, simTimeSec, wx, wy, wz, flash);
         return;
      }

      float dt = simTimeSec - prevT;
      if (dt > 1.0E-4F) {
         float instSpd = (float)(Math.sqrt(distSq) / dt);
         this.miSmoothSpeed[idx] += (Math.min(instSpd, 26.0F) - this.miSmoothSpeed[idx]) * (1.0F - (float)Math.exp(-dt * 16.0));
      }

      float sinceCommit = simTimeSec - this.miLastCommitTime[idx];
      if (sinceCommit >= MICRO_COMMIT_INTERVAL) {
         int newCnt = Math.min(MICRO_NODES, cnt + 1);
         for (int k = newCnt - 1; k >= 1; k--) {
            this.miX[idx][k] = this.miX[idx][k - 1];
            this.miY[idx][k] = this.miY[idx][k - 1];
            this.miZ[idx][k] = this.miZ[idx][k - 1];
            this.miTime[idx][k] = this.miTime[idx][k - 1];
            this.miFlash[idx][k] = this.miFlash[idx][k - 1];
         }
         this.miCount[idx] = newCnt;
         this.miLastCommitTime[idx] = simTimeSec;
      }

      this.miX[idx][0] = wx;
      this.miY[idx][0] = wy;
      this.miZ[idx][0] = wz;
      this.miTime[idx][0] = simTimeSec;
      this.miFlash[idx][0] = flash;
      this.miLastSampleTime[idx] = simTimeSec;
   }

   private void initMicroHead(int idx, float simTimeSec, double wx, double wy, double wz, float flash) {
      this.miX[idx][0] = wx;
      this.miY[idx][0] = wy;
      this.miZ[idx][0] = wz;
      this.miTime[idx][0] = simTimeSec;
      this.miFlash[idx][0] = flash;
      this.miCount[idx] = 1;
      this.miLastCommitTime[idx] = simTimeSec;
      this.miLastSampleTime[idx] = simTimeSec;
      this.miSmoothSpeed[idx] = 0.0F;
   }

   // ── 只读访问器（供 MeshBuilder 与 Controller 零分配遍历） ──
   public int shardNodeCount(int idx) { return this.shCount[idx]; }
   public float shardGain(int idx) { return this.shSmoothGain[idx]; }
   public float shardSmoothSpeed(int idx) { return this.shSmoothSpeed[idx]; }
   public double shardTopX(int idx, int k) { return this.shTopX[idx][k]; }
   public double shardTopY(int idx, int k) { return this.shTopY[idx][k]; }
   public double shardTopZ(int idx, int k) { return this.shTopZ[idx][k]; }
   public double shardBotX(int idx, int k) { return this.shBotX[idx][k]; }
   public double shardBotY(int idx, int k) { return this.shBotY[idx][k]; }
   public double shardBotZ(int idx, int k) { return this.shBotZ[idx][k]; }
   public float shardNodeTime(int idx, int k) { return this.shTime[idx][k]; }
   public float shardNodeSpeed(int idx, int k) { return this.shSpeedNorm[idx][k]; }
   public float shardNodeOvercharge(int idx, int k) { return this.shOvercharge[idx][k]; }

   public int microNodeCount(int idx) { return this.miCount[idx]; }
   public float microSmoothSpeed(int idx) { return this.miSmoothSpeed[idx]; }
   public double microX(int idx, int k) { return this.miX[idx][k]; }
   public double microY(int idx, int k) { return this.miY[idx][k]; }
   public double microZ(int idx, int k) { return this.miZ[idx][k]; }
   public float microNodeTime(int idx, int k) { return this.miTime[idx][k]; }
   public float microNodeFlash(int idx, int k) { return this.miFlash[idx][k]; }

   private static float smoothstep(float edge0, float edge1, float x) {
      float t = Mth.clamp((x - edge0) / Math.max(1.0E-5F, edge1 - edge0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
