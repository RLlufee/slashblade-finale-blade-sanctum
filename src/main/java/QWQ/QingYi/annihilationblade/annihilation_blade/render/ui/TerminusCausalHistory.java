package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中终焉 6.0 · T1.6-D 零 GC 碎镜真实历史轨迹环形缓冲与「归墟回响」时间倒放导演。
 * <p>
 * 严格遵循以下工程与体验纪律：
 * <ol>
 *   <li><b>零 GC 定长环形缓冲</b>：固定 144 帧 @ 60Hz（覆盖 2.40 秒完整真实物理轨迹），记录全部 {@code CORE + LORE} 碎镜的
 *       自由态位置、旋转、速度、星轨归属角、3D 倾斜弹簧、重聚进度与吞噬状态/计时器；</li>
 *   <li><b>绝对隔离零二次触发</b>：倒放期间豁免触发本次归墟回响的那枚碎镜（让其完成正常视界弹弓吐出），
 *       其余碎镜严格沿真实历史双帧插值逆行；物理层完全跳过碰撞检测、外环电弧与黑洞吞噬，绝不误触任何伤痕、火星或终章诗句改字；</li>
 *   <li><b>智能碰撞锚点定位</b>：监听真实刚体碰撞时间戳，即使玩家撞飞碎镜后花费 ~1 秒再抓起归墟投入黑洞，
 *       也能精准定位并倒放回碰撞发生前的静稳姿态；倒放落地后自动截断已撤销的未来区间，避免重复回放旧历史；</li>
 *   <li><b>黑金残影与逆溯丝带真相源</b>：同步导出每片实际回溯移动碎镜的历史多边形残影姿态与轨迹采样点，
 *       供 {@link TerminusCausalVfxRenderer} 在 Z2B 零 GC 绘制。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusCausalHistory {
   public static final TerminusCausalHistory INSTANCE = new TerminusCausalHistory();

   public static final int RING_CAPACITY = 144;
   public static final int MAX_TRACKED_SHARDS = TerminusShardField.MAX_CORE_SHARDS + TerminusShardField.MAX_LORE_SHARDS;
   public static final int MAX_GHOSTS_PER_SHARD = 3;
   public static final int MAX_RIBBON_POINTS = 10;

   private static final float SAMPLE_INTERVAL_SEC = 1.0F / 60.0F;
   private static final int MAX_COLLISION_MARKS = 12;
   private static final float REWIND_FREEZE_SEC = 0.08F;
   private static final float REWIND_PLAY_END_SEC = 0.88F;
   private static final float REWIND_TOTAL_SEC = 0.96F;
   private static final TerminusShardField.SwallowPhase[] SWALLOW_PHASES = TerminusShardField.SwallowPhase.values();

   /** 单帧全部 CORE+LORE 碎镜的完整物理快照（纯原始数组，零对象碎片）。 */
   private static final class FrameRecord {
      float clockSec;
      int trackedCount;
      final boolean[] active = new boolean[MAX_TRACKED_SHARDS];
      final boolean[] freeMode = new boolean[MAX_TRACKED_SHARDS];
      final boolean[] reassembling = new boolean[MAX_TRACKED_SHARDS];
      final float[] freeOffX = new float[MAX_TRACKED_SHARDS];
      final float[] freeOffY = new float[MAX_TRACKED_SHARDS];
      final float[] curOffX = new float[MAX_TRACKED_SHARDS];
      final float[] curOffY = new float[MAX_TRACKED_SHARDS];
      final float[] freeRotRad = new float[MAX_TRACKED_SHARDS];
      final float[] curRotRad = new float[MAX_TRACKED_SHARDS];
      final float[] velX = new float[MAX_TRACKED_SHARDS];
      final float[] velY = new float[MAX_TRACKED_SHARDS];
      final float[] angVel = new float[MAX_TRACKED_SHARDS];
      final float[] orbitAngle = new float[MAX_TRACKED_SHARDS];
      final float[] tiltX = new float[MAX_TRACKED_SHARDS];
      final float[] tiltY = new float[MAX_TRACKED_SHARDS];
      final float[] liftZ = new float[MAX_TRACKED_SHARDS];
      final float[] reassembleT = new float[MAX_TRACKED_SHARDS];
      final float[] reassembleStartX = new float[MAX_TRACKED_SHARDS];
      final float[] reassembleStartY = new float[MAX_TRACKED_SHARDS];
      final float[] reassembleStartRot = new float[MAX_TRACKED_SHARDS];
      final byte[] swallowPhaseOrd = new byte[MAX_TRACKED_SHARDS];
      final float[] swallowTimer = new float[MAX_TRACKED_SHARDS];
      final float[] tidalIntensity = new float[MAX_TRACKED_SHARDS];
      final float[] curStretchX = new float[MAX_TRACKED_SHARDS];
      final float[] curStretchY = new float[MAX_TRACKED_SHARDS];
      final boolean[] swallowTriggeredLaw = new boolean[MAX_TRACKED_SHARDS];
   }

   private static final class CollisionMark {
      boolean valid;
      float clockSec;
      int slotA;
      int slotB;
   }

   /** 供 Z2B 渲染层零 GC 读取的单片回溯碎镜黑金残影与逆溯丝带快照。 */
   public static final class ShardRewindVisual {
      public boolean active;
      public int shardSlot;
      public int ghostCount;
      public final float[] ghostX = new float[MAX_GHOSTS_PER_SHARD];
      public final float[] ghostY = new float[MAX_GHOSTS_PER_SHARD];
      public final float[] ghostRot = new float[MAX_GHOSTS_PER_SHARD];
      public final float[] ghostAlpha = new float[MAX_GHOSTS_PER_SHARD];
      public int ribbonCount;
      public final float[] ribbonX = new float[MAX_RIBBON_POINTS];
      public final float[] ribbonY = new float[MAX_RIBBON_POINTS];
   }

   /** 供因果坍缩时窗只读采样的单碎镜历史时刻位姿快照（0-GC）。 */
   public static final class PastPoseSample {
      public float curOffX;
      public float curOffY;
      public float curRotRad;
      public float deltaSec;
   }

   private final FrameRecord[] ring = new FrameRecord[RING_CAPACITY];
   private final CollisionMark[] collisionMarks = new CollisionMark[MAX_COLLISION_MARKS];
   private final ShardRewindVisual[] visuals = new ShardRewindVisual[MAX_TRACKED_SHARDS];

   private int writeCursor; // 下一次写入位置
   private int frameCount;  // 当前环形缓冲内有效帧数（0..RING_CAPACITY）
   private float lastSampleClock = -10.0F;
   private int collisionCursor;

   // 倒放状态机
   private boolean rewinding;
   private int exemptSlot = -1;
   private float rewindElapsedSec;
   private float rewindFieldPulseSec; // 即使无碎镜位移时，用于支撑纯空间撤销的黑金偏折镜脉动
   private float rewindFieldDurationSec = REWIND_TOTAL_SEC;
   private float echoOriginNormX;
   private float echoOriginNormY;
   private int rewindStartLogicalIdx;  // 有效区间内的起点逻辑索引（最新）
   private int rewindTargetLogicalIdx; // 有效区间内的终点逻辑索引（过去目标）
   private int trackedLimitSnapshot;
   private final boolean[] shardMovedMask = new boolean[MAX_TRACKED_SHARDS];

   private TerminusCausalHistory() {
      for (int i = 0; i < RING_CAPACITY; i++) {
         this.ring[i] = new FrameRecord();
      }
      for (int i = 0; i < MAX_COLLISION_MARKS; i++) {
         this.collisionMarks[i] = new CollisionMark();
      }
      for (int i = 0; i < MAX_TRACKED_SHARDS; i++) {
         this.visuals[i] = new ShardRewindVisual();
      }
   }

   public boolean isRewinding() {
      return this.rewinding;
   }

   public int exemptSlot() {
      return this.exemptSlot;
   }

   public int bufferedFrames() {
      return this.frameCount;
   }

   /**
    * 0-GC 只读采样某枚碎镜在距今约 {@code secondsAgo} 秒前的真实历史位姿（不改写环形缓冲与倒放态），
    * 供「因果坍缩」局部过去时窗（{@code Ψ-0k}）在同一点同时呈现“过去”与“现在”。
    */
   public boolean samplePastPose(int shardSlot, float secondsAgo, PastPoseSample out) {
      if (out == null || shardSlot < 0 || shardSlot >= MAX_TRACKED_SHARDS || this.frameCount < 2) {
         return false;
      }
      FrameRecord latest = this.frameByLogicalIndex(this.frameCount - 1);
      float desiredClock = latest.clockSec - Math.max(0.10F, secondsAgo);
      int targetIdx = this.findLogicalIndexForClock(desiredClock);
      FrameRecord past = this.frameByLogicalIndex(targetIdx);
      if (shardSlot >= past.trackedCount || !past.active[shardSlot]) {
         return false;
      }
      out.curOffX = past.curOffX[shardSlot];
      out.curOffY = past.curOffY[shardSlot];
      out.curRotRad = past.curRotRad[shardSlot];
      out.deltaSec = Math.max(0.10F, latest.clockSec - past.clockSec);
      return true;
   }

   /** 返回供全分辨率空间着色器消费的「归墟回响」黑金时空逆流强度（0..1）。 */
   public float echoFieldMix() {
      if (this.rewinding) {
         float u = Mth.clamp(this.rewindElapsedSec / REWIND_TOTAL_SEC, 0.0F, 1.0F);
         float in = TerminusShardField.smoothstep(0.0F, 0.14F, u);
         float out = 1.0F - TerminusShardField.smoothstep(0.78F, 1.0F, u);
         return in * out;
      }
      if (this.rewindFieldPulseSec > 0.0F && this.rewindFieldPulseSec < this.rewindFieldDurationSec) {
         float u = Mth.clamp(this.rewindFieldPulseSec / Math.max(0.25F, this.rewindFieldDurationSec), 0.0F, 1.0F);
         float in = TerminusShardField.smoothstep(0.0F, 0.16F, u);
         float out = 1.0F - TerminusShardField.smoothstep(0.72F, 1.0F, u);
         return in * out * 0.88F;
      }
      return 0.0F;
   }

   public float echoProgress() {
      if (this.rewinding) {
         return Mth.clamp(this.rewindElapsedSec / REWIND_TOTAL_SEC, 0.0F, 1.0F);
      }
      if (this.rewindFieldPulseSec > 0.0F && this.rewindFieldPulseSec < this.rewindFieldDurationSec) {
         return Mth.clamp(this.rewindFieldPulseSec / Math.max(0.25F, this.rewindFieldDurationSec), 0.0F, 1.0F);
      }
      return 0.0F;
   }

   public float echoOriginNormX() {
      return this.echoOriginNormX;
   }

   public float echoOriginNormY() {
      return this.echoOriginNormY;
   }

   public ShardRewindVisual[] visuals() {
      return this.visuals;
   }

   public boolean hasActiveRewindVisuals() {
      int limit = Math.min(this.trackedLimitSnapshot, MAX_TRACKED_SHARDS);
      for (int i = 0; i < limit; i++) {
         if (this.visuals[i].active) {
            return true;
         }
      }
      return false;
   }

   /** 清除调试预览遗留的残影与脉冲状态，不触碰真实会话缓冲。 */
   public void clearDebugEchoPreview() {
      if (!this.rewinding) {
         this.rewindFieldPulseSec = 0.0F;
         this.stopRewindVisuals();
      }
   }

   /** 清空全部历史轨迹与倒放状态（按 R 重聚、关闭会话、切换物品或重置布局时调用）。 */
   public void clear() {
      this.writeCursor = 0;
      this.frameCount = 0;
      this.lastSampleClock = -10.0F;
      this.collisionCursor = 0;
      for (int i = 0; i < MAX_COLLISION_MARKS; i++) {
         this.collisionMarks[i].valid = false;
      }
      this.stopRewindVisuals();
      this.rewinding = false;
      this.exemptSlot = -1;
      this.rewindElapsedSec = 0.0F;
      this.rewindFieldPulseSec = 0.0F;
   }

   /** 推进无碎镜位移时的纯空间撤销黑金偏折镜脉冲时钟。 */
   public void tickPulse(float dtSec) {
      if (!this.rewinding && this.rewindFieldPulseSec > 0.0F) {
         this.rewindFieldPulseSec += Math.max(0.0F, dtSec);
         if (this.rewindFieldPulseSec >= this.rewindFieldDurationSec) {
            this.rewindFieldPulseSec = 0.0F;
         }
      }
   }

   /** 在物理层发生真实刚体碰撞时记下时间戳与参与槽位，辅助归墟回响精准回溯至碰撞前。 */
   public void noteCollision(float clockSec, int slotA, int slotB) {
      if (this.rewinding) {
         return;
      }
      CollisionMark m = this.collisionMarks[this.collisionCursor];
      this.collisionCursor = (this.collisionCursor + 1) % MAX_COLLISION_MARKS;
      m.valid = true;
      m.clockSec = clockSec;
      m.slotA = slotA;
      m.slotB = slotB;
   }

   /** 每帧常规交互态按 60Hz 节拍采集全部 CORE+LORE 碎镜的完整物理真相。 */
   public void recordSample(TerminusShardField field, float clockSec) {
      if (this.rewinding) {
         return;
      }
      if (clockSec < this.lastSampleClock - 0.5F) {
         this.clear();
      }
      if (this.frameCount > 0 && (clockSec - this.lastSampleClock) < SAMPLE_INTERVAL_SEC) {
         return;
      }
      this.captureCurrentIntoRing(field, clockSec);
   }

   /**
    * 启动「归墟回响」真实历史倒放：
    * 豁免当前被黑洞吞噬触发回响的碎镜 {@code exemptSlotIndex}，对其余碎镜定位最近碰撞/自由运动前态并启动平滑时间倒流。
    *
    * @return 若检测到有效碎镜轨迹并进入物理倒放则返回 {@code true}；否则返回 {@code false}（但仍激活黑金空间偏折脉冲）
    */
   public boolean beginRewind(
      TerminusShardField field,
      int exemptSlotIndex,
      float clockSec,
      float originNormX,
      float originNormY
   ) {
      this.echoOriginNormX = Float.isFinite(originNormX) ? originNormX : 0.0F;
      this.echoOriginNormY = Float.isFinite(originNormY) ? originNormY : 0.0F;
      this.rewindFieldPulseSec = 0.001F;
      this.rewindFieldDurationSec = REWIND_TOTAL_SEC;

      if (this.rewinding) {
         return true;
      }
      int limit = Math.min(field.coreCount() + field.loreCount(), MAX_TRACKED_SHARDS);
      if (limit <= 0 || this.frameCount < 3) {
         return false;
      }

      // 立刻写入此刻实时帧作为零跳变倒放起点
      this.captureCurrentIntoRing(field, clockSec);

      int latestLogical = this.frameCount - 1;
      FrameRecord startRec = this.frameByLogicalIndex(latestLogical);
      float latestClock = startRec.clockSec;

      // 1. 优先搜索最近一次涉及非豁免碎镜的真实碰撞，力求完整回溯至该碰撞发生前 ~0.28s
      float latestCollisionClock = -1.0F;
      for (int i = 0; i < MAX_COLLISION_MARKS; i++) {
         CollisionMark m = this.collisionMarks[i];
         if (!m.valid || m.clockSec > latestClock + 0.02F) {
            continue;
         }
         if (m.slotA == exemptSlotIndex && m.slotB == exemptSlotIndex) {
            continue;
         }
         if ((latestClock - m.clockSec) <= 2.35F && m.clockSec > latestCollisionClock) {
            latestCollisionClock = m.clockSec;
         }
      }

      int targetLogical;
      if (latestCollisionClock >= 0.0F) {
         float desiredClock = Math.max(this.frameByLogicalIndex(0).clockSec, latestCollisionClock - 0.28F);
         // 保底至少回退 0.55 秒，避免刚撞完瞬间回退过短看不出倒放轨迹
         desiredClock = Math.min(desiredClock, latestClock - 0.55F);
         targetLogical = this.findLogicalIndexForClock(desiredClock);
      } else {
         // 无显式碰撞标记：默认回溯约 1.10 秒真实自由运动历史
         float desiredClock = Math.max(this.frameByLogicalIndex(0).clockSec, latestClock - 1.10F);
         targetLogical = this.findLogicalIndexForClock(desiredClock);
      }

      if (targetLogical >= latestLogical - 1) {
         return false;
      }

      // 2. 检查 [targetLogical..latestLogical] 期间是否有任意非豁免碎镜产生真实位姿/自由态变化
      int movedCount = 0;
      for (int i = 0; i < limit; i++) {
         this.shardMovedMask[i] = false;
         if (i == exemptSlotIndex) {
            continue;
         }
         float maxDispSq = 0.0F;
         boolean stateChanged = false;
         boolean startFree = startRec.freeMode[i];
         float sx = startRec.curOffX[i];
         float sy = startRec.curOffY[i];
         float sRot = startRec.curRotRad[i];
         for (int li = targetLogical; li < latestLogical; li++) {
            FrameRecord r = this.frameByLogicalIndex(li);
            if (!r.active[i]) {
               continue;
            }
            if (r.freeMode[i] != startFree) {
               stateChanged = true;
            }
            float dx = r.curOffX[i] - sx;
            float dy = r.curOffY[i] - sy;
            float d2 = dx * dx + dy * dy;
            if (d2 > maxDispSq) {
               maxDispSq = d2;
            }
            if (Math.abs(TerminusShardField.wrapAngleRad(r.curRotRad[i] - sRot)) > 0.14F) {
               stateChanged = true;
            }
         }
         if (stateChanged || maxDispSq > 25.0F) {
            this.shardMovedMask[i] = true;
            movedCount++;
         }
      }

      if (movedCount == 0) {
         return false;
      }

      this.rewinding = true;
      this.exemptSlot = exemptSlotIndex;
      this.rewindElapsedSec = 0.0F;
      this.rewindStartLogicalIdx = latestLogical;
      this.rewindTargetLogicalIdx = targetLogical;
      this.trackedLimitSnapshot = limit;
      this.stopRewindVisuals();
      return true;
   }

   /**
    * 步进「归墟回响」倒放，直接驱动所有非豁免碎镜沿真实环形缓冲逆行并刷新黑金残影/逆溯丝带。
    * 调用期间物理层绝对禁止运行 SAT 碰撞、外环电弧或黑洞吞噬。
    */
   public void stepRewind(
      TerminusShardField field,
      float dtSec,
      float centerX,
      float centerY,
      float panelOp
   ) {
      if (!this.rewinding) {
         return;
      }
      this.rewindElapsedSec += Math.max(0.0F, dtSec);
      float uPlay;
      if (this.rewindElapsedSec <= REWIND_FREEZE_SEC) {
         uPlay = 0.0F;
      } else if (this.rewindElapsedSec >= REWIND_PLAY_END_SEC) {
         uPlay = 1.0F;
      } else {
         float raw = (this.rewindElapsedSec - REWIND_FREEZE_SEC) / (REWIND_PLAY_END_SEC - REWIND_FREEZE_SEC);
         uPlay = raw * raw * (3.0F - 2.0F * raw);
      }

      float posLogical = Mth.lerp(uPlay, (float)this.rewindStartLogicalIdx, (float)this.rewindTargetLogicalIdx);
      int idxLo = Mth.clamp((int)Math.floor(posLogical), 0, this.frameCount - 1);
      int idxHi = Mth.clamp(idxLo + 1, 0, this.frameCount - 1);
      float frac = Mth.clamp(posLogical - idxLo, 0.0F, 1.0F);
      FrameRecord recA = this.frameByLogicalIndex(idxLo);
      FrameRecord recB = this.frameByLogicalIndex(idxHi);

      int limit = Math.min(Math.min(field.coreCount() + field.loreCount(), this.trackedLimitSnapshot), MAX_TRACKED_SHARDS);
      float ghostVisFade = TerminusShardField.smoothstep(0.02F, 0.14F, this.rewindElapsedSec / REWIND_TOTAL_SEC)
         * (1.0F - TerminusShardField.smoothstep(0.82F, 0.99F, this.rewindElapsedSec / REWIND_TOTAL_SEC));

      for (int i = 0; i < limit; i++) {
         ShardRewindVisual vis = this.visuals[i];
         vis.active = false;
         if (i == this.exemptSlot) {
            continue;
         }
         TerminusShardField.Shard s = field.shardAt(i);
         if (!s.active || !recA.active[i] || !recB.active[i]) {
            continue;
         }

         float offX = Mth.lerp(frac, recA.curOffX[i], recB.curOffX[i]);
         float offY = Mth.lerp(frac, recA.curOffY[i], recB.curOffY[i]);
         float rotDiff = TerminusShardField.wrapAngleRad(recB.curRotRad[i] - recA.curRotRad[i]);
         float rot = TerminusShardField.wrapAngleRad(recA.curRotRad[i] + rotDiff * frac);

         s.dragged = false;
         s.freeOffX = Mth.lerp(frac, recA.freeOffX[i], recB.freeOffX[i]);
         s.freeOffY = Mth.lerp(frac, recA.freeOffY[i], recB.freeOffY[i]);
         s.curX = centerX + offX;
         s.curY = centerY + offY;
         s.curRotRad = rot;
         s.freeRotRad = TerminusShardField.wrapAngleRad(recA.freeRotRad[i] + TerminusShardField.wrapAngleRad(recB.freeRotRad[i] - recA.freeRotRad[i]) * frac);
         s.orbitAngle = TerminusShardField.wrapAngleRad(recA.orbitAngle[i] + TerminusShardField.wrapAngleRad(recB.orbitAngle[i] - recA.orbitAngle[i]) * frac);
         s.tiltX = Mth.lerp(frac, recA.tiltX[i], recB.tiltX[i]);
         s.tiltY = Mth.lerp(frac, recA.tiltY[i], recB.tiltY[i]);
         s.liftZ = Mth.lerp(frac, recA.liftZ[i], recB.liftZ[i]);
         s.tiltVelX = 0.0F;
         s.tiltVelY = 0.0F;
         s.curStretchX = Mth.lerp(frac, recA.curStretchX[i], recB.curStretchX[i]);
         s.curStretchY = Mth.lerp(frac, recA.curStretchY[i], recB.curStretchY[i]);
         s.tidalIntensity = 0.0F;
         s.trailCount = 0;
         s.meteorIntensity = 0.0F;

         if (this.shardMovedMask[i]) {
            s.highlightEnergy = Math.max(s.highlightEnergy, ghostVisFade * 0.78F);
            s.effectiveFront = true;
            if (ghostVisFade > 0.02F && panelOp > 0.08F) {
               this.populateShardRewindVisual(vis, i, posLogical, centerX, centerY, ghostVisFade);
            }
         }
      }

      if (this.rewindElapsedSec >= REWIND_TOTAL_SEC) {
         this.finishRewind(field, centerX, centerY);
      }
   }

   /** 供确定性调试预览直接构造演示级回溯残影，不污染真实会话缓冲。 */
   public void populateDebugEchoPreview(TerminusShardField field, float cycleProgress, float centerX, float centerY) {
      this.echoOriginNormX = 0.0F;
      this.echoOriginNormY = 0.0F;
      this.rewindFieldPulseSec = Mth.clamp(cycleProgress, 0.001F, 0.999F) * REWIND_TOTAL_SEC;
      this.rewindFieldDurationSec = REWIND_TOTAL_SEC;
      this.stopRewindVisuals();
      int limit = Math.min(field.coreCount() + field.loreCount(), MAX_TRACKED_SHARDS);
      this.trackedLimitSnapshot = limit;
      float env = TerminusShardField.smoothstep(0.05F, 0.18F, cycleProgress)
         * (1.0F - TerminusShardField.smoothstep(0.80F, 0.98F, cycleProgress));
      if (env <= 0.02F) {
         return;
      }
      for (int i = 0; i < Math.min(limit, 6); i++) {
         TerminusShardField.Shard s = field.shardAt(i);
         if (!s.active || s.role == TerminusShardField.CoreRole.TITLE) {
            continue;
         }
         ShardRewindVisual vis = this.visuals[i];
         vis.active = true;
         vis.shardSlot = i;
         float ang = s.polarAngle + 0.35F;
         float dirX = Mth.cos(ang);
         float dirY = -Mth.sin(ang);
         vis.ghostCount = MAX_GHOSTS_PER_SHARD;
         for (int g = 0; g < MAX_GHOSTS_PER_SHARD; g++) {
            float d = (g + 1) * 14.0F * (1.0F - cycleProgress * 0.65F);
            vis.ghostX[g] = s.curX + dirX * d;
            vis.ghostY[g] = s.curY + dirY * d;
            vis.ghostRot[g] = s.curRotRad + (g + 1) * 0.09F;
            vis.ghostAlpha[g] = env * (0.48F - g * 0.13F);
         }
         vis.ribbonCount = MAX_RIBBON_POINTS;
         for (int p = 0; p < MAX_RIBBON_POINTS; p++) {
            float f = (float)p / (float)(MAX_RIBBON_POINTS - 1);
            float d = f * 48.0F * (1.0F - cycleProgress * 0.65F);
            float arc = Mth.sin(f * (float)Math.PI) * 9.0F;
            vis.ribbonX[p] = s.curX + dirX * d - dirY * arc;
            vis.ribbonY[p] = s.curY + dirY * d + dirX * arc;
         }
      }
   }

   private void finishRewind(TerminusShardField field, float centerX, float centerY) {
      FrameRecord target = this.frameByLogicalIndex(this.rewindTargetLogicalIdx);
      int limit = Math.min(Math.min(field.coreCount() + field.loreCount(), this.trackedLimitSnapshot), MAX_TRACKED_SHARDS);

      for (int i = 0; i < limit; i++) {
         if (i == this.exemptSlot) {
            continue;
         }
         TerminusShardField.Shard s = field.shardAt(i);
         if (!s.active || !target.active[i]) {
            continue;
         }

         // 精准恢复目标历史帧的姿态、星轨归属与计时器状态，并柔刹残余瞬时速度杜绝二次碰撞或误滑入黑洞
         s.dragged = false;
         s.freeMode = target.freeMode[i];
         s.freeOffX = target.freeOffX[i];
         s.freeOffY = target.freeOffY[i];
         s.curX = centerX + target.curOffX[i];
         s.curY = centerY + target.curOffY[i];
         s.freeRotRad = target.freeRotRad[i];
         s.curRotRad = target.curRotRad[i];
         s.orbitAngle = target.orbitAngle[i];
         s.tiltX = target.tiltX[i];
         s.tiltY = target.tiltY[i];
         s.liftZ = target.liftZ[i];
         s.tiltVelX = 0.0F;
         s.tiltVelY = 0.0F;
         s.reassembling = target.reassembling[i];
         s.reassembleT = target.reassembleT[i];
         s.reassembleStartX = target.reassembleStartX[i];
         s.reassembleStartY = target.reassembleStartY[i];
         s.reassembleStartRot = target.reassembleStartRot[i];
         s.curStretchX = target.curStretchX[i];
         s.curStretchY = target.curStretchY[i];
         s.tidalIntensity = target.tidalIntensity[i];

         // 恢复吞噬阶段与计时器，但强保护 swallowTriggeredLaw 防止同一吞噬二次引爆
         int ord = Mth.clamp(target.swallowPhaseOrd[i], 0, SWALLOW_PHASES.length - 1);
         s.swallowPhase = SWALLOW_PHASES[ord];
         s.swallowTimer = target.swallowTimer[i];
         s.swallowTriggeredLaw = target.swallowTriggeredLaw[i]
            || s.swallowPhase == TerminusShardField.SwallowPhase.SWALLOWED
            || s.swallowPhase == TerminusShardField.SwallowPhase.EJECTING;

         if (s.freeMode) {
            s.velX = target.velX[i] * 0.14F;
            s.velY = target.velY[i] * 0.14F;
            s.angVel = target.angVel[i] * 0.18F;
         } else {
            s.velX = 0.0F;
            s.velY = 0.0F;
            s.angVel = 0.0F;
         }
      }

      // 截断环形缓冲中已被撤销的未来历史帧，防止连续投掷归墟回响时反复倒放同一段旧轨
      float cutoffClock = target.clockSec;
      int oldestPhysIdx = this.oldestPhysicalIndex();
      this.frameCount = Math.max(1, this.rewindTargetLogicalIdx + 1);
      this.writeCursor = (oldestPhysIdx + this.frameCount) % RING_CAPACITY;
      this.lastSampleClock = cutoffClock;

      for (int i = 0; i < MAX_COLLISION_MARKS; i++) {
         if (this.collisionMarks[i].valid && this.collisionMarks[i].clockSec >= cutoffClock - 0.02F) {
            this.collisionMarks[i].valid = false;
         }
      }

      this.stopRewindVisuals();
      this.rewinding = false;
      this.exemptSlot = -1;
      this.rewindElapsedSec = 0.0F;
      this.rewindFieldPulseSec = 0.0F;
   }

   private void populateShardRewindVisual(
      ShardRewindVisual vis,
      int slot,
      float curLogicalPos,
      float centerX,
      float centerY,
      float fade
   ) {
      vis.active = true;
      vis.shardSlot = slot;
      vis.ghostCount = 0;

      // 1. 残影落在刚刚走过的“未来轨迹”一侧（视觉呈顺着时间倒流拉出的黑金残影拖尾）
      float span = Math.max(1.0F, (float)(this.rewindStartLogicalIdx - this.rewindTargetLogicalIdx));
      for (int g = 0; g < MAX_GHOSTS_PER_SHARD; g++) {
         float leadFrames = (g + 1) * Math.max(2.5F, span * 0.085F);
         float gPos = Math.min((float)this.rewindStartLogicalIdx, curLogicalPos + leadFrames);
         int lo = Mth.clamp((int)Math.floor(gPos), 0, this.frameCount - 1);
         int hi = Mth.clamp(lo + 1, 0, this.frameCount - 1);
         float f = Mth.clamp(gPos - lo, 0.0F, 1.0F);
         FrameRecord a = this.frameByLogicalIndex(lo);
         FrameRecord b = this.frameByLogicalIndex(hi);
         vis.ghostX[g] = centerX + Mth.lerp(f, a.curOffX[slot], b.curOffX[slot]);
         vis.ghostY[g] = centerY + Mth.lerp(f, a.curOffY[slot], b.curOffY[slot]);
         vis.ghostRot[g] = TerminusShardField.wrapAngleRad(
            a.curRotRad[slot] + TerminusShardField.wrapAngleRad(b.curRotRad[slot] - a.curRotRad[slot]) * f
         );
         vis.ghostAlpha[g] = fade * (0.52F - g * 0.14F);
         vis.ghostCount++;
      }

      // 2. 逆溯因果丝带：从当前倒放点顺着真实历史一直延伸至目标过去帧
      vis.ribbonCount = MAX_RIBBON_POINTS;
      for (int k = 0; k < MAX_RIBBON_POINTS; k++) {
         float t = (float)k / (float)(MAX_RIBBON_POINTS - 1);
         float rPos = Mth.lerp(t, curLogicalPos, (float)this.rewindTargetLogicalIdx);
         int lo = Mth.clamp((int)Math.floor(rPos), 0, this.frameCount - 1);
         int hi = Mth.clamp(lo + 1, 0, this.frameCount - 1);
         float f = Mth.clamp(rPos - lo, 0.0F, 1.0F);
         FrameRecord a = this.frameByLogicalIndex(lo);
         FrameRecord b = this.frameByLogicalIndex(hi);
         vis.ribbonX[k] = centerX + Mth.lerp(f, a.curOffX[slot], b.curOffX[slot]);
         vis.ribbonY[k] = centerY + Mth.lerp(f, a.curOffY[slot], b.curOffY[slot]);
      }
   }

   private void captureCurrentIntoRing(TerminusShardField field, float clockSec) {
      int limit = Math.min(field.coreCount() + field.loreCount(), MAX_TRACKED_SHARDS);
      FrameRecord rec = this.ring[this.writeCursor];
      this.writeCursor = (this.writeCursor + 1) % RING_CAPACITY;
      if (this.frameCount < RING_CAPACITY) {
         this.frameCount++;
      }
      this.lastSampleClock = clockSec;

      float cx = field.centerX();
      float cy = field.centerY();
      rec.clockSec = clockSec;
      rec.trackedCount = limit;
      for (int i = 0; i < limit; i++) {
         TerminusShardField.Shard s = field.shardAt(i);
         rec.active[i] = s.active;
         rec.freeMode[i] = s.freeMode;
         rec.reassembling[i] = s.reassembling;
         rec.freeOffX[i] = s.freeOffX;
         rec.freeOffY[i] = s.freeOffY;
         rec.curOffX[i] = s.curX - cx;
         rec.curOffY[i] = s.curY - cy;
         rec.freeRotRad[i] = s.freeRotRad;
         rec.curRotRad[i] = s.curRotRad;
         rec.velX[i] = s.velX;
         rec.velY[i] = s.velY;
         rec.angVel[i] = s.angVel;
         rec.orbitAngle[i] = s.orbitAngle;
         rec.tiltX[i] = s.tiltX;
         rec.tiltY[i] = s.tiltY;
         rec.liftZ[i] = s.liftZ;
         rec.reassembleT[i] = s.reassembleT;
         rec.reassembleStartX[i] = s.reassembleStartX;
         rec.reassembleStartY[i] = s.reassembleStartY;
         rec.reassembleStartRot[i] = s.reassembleStartRot;
         rec.swallowPhaseOrd[i] = (byte)s.swallowPhase.ordinal();
         rec.swallowTimer[i] = s.swallowTimer;
         rec.tidalIntensity[i] = s.tidalIntensity;
         rec.curStretchX[i] = s.curStretchX;
         rec.curStretchY[i] = s.curStretchY;
         rec.swallowTriggeredLaw[i] = s.swallowTriggeredLaw;
      }
      for (int i = limit; i < MAX_TRACKED_SHARDS; i++) {
         rec.active[i] = false;
      }
   }

   private int oldestPhysicalIndex() {
      return (this.writeCursor - this.frameCount + RING_CAPACITY) % RING_CAPACITY;
   }

   private FrameRecord frameByLogicalIndex(int logicalIndex) {
      int clamped = Mth.clamp(logicalIndex, 0, Math.max(0, this.frameCount - 1));
      int phys = (this.oldestPhysicalIndex() + clamped) % RING_CAPACITY;
      return this.ring[phys];
   }

   private int findLogicalIndexForClock(float targetClock) {
      int best = 0;
      for (int i = this.frameCount - 1; i >= 0; i--) {
         FrameRecord r = this.frameByLogicalIndex(i);
         if (r.clockSec <= targetClock) {
            return i;
         }
         best = i;
      }
      return best;
   }

   private void stopRewindVisuals() {
      for (int i = 0; i < MAX_TRACKED_SHARDS; i++) {
         this.visuals[i].active = false;
         this.visuals[i].ghostCount = 0;
         this.visuals[i].ribbonCount = 0;
      }
   }
}
