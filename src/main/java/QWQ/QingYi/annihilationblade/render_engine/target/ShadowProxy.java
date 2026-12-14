package QWQ.QingYi.annihilationblade.render_engine.target;

import java.util.Arrays;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 光影阴影同步零开销双缓冲代理几何仓库（Step 3.3 · 0 Mixin）。
 * <p>
 * 背后三轴浑天仪与 6 片偏振观测翼在主场景 {@code AFTER_LEVEL} 由星穹离线管线绘制，
 * 原版/光影包阴影贴图（Shadow Pass）不会执行 {@code AFTER_LEVEL}。
 * 本仓库以零 GC 双缓冲保存每位玩家最新一帧的简化双面轮廓四边形（已预变换至 {@code PlayerModel} 局部躯干空间，每点仅 3 float），
 * 供 {@link ShadowProxyLayer} 在 Iris/Oculus {@code shadowPass() == true} 时直接重放进阴影贴图，
 * 令玩家脚下在阳光下实时投射与极星翼同步舒展、与浑天仪同步旋转的真实剪影！
 */
@OnlyIn(Dist.CLIENT)
public final class ShadowProxy {
   public static final ShadowProxy INSTANCE = new ShadowProxy();

   public static final int MAX_PLAYERS = 8;
   /** 每玩家最多记录 160 个阴影代理四边形（640 顶点 × 3 float = 7.6 KB，零压力）。 */
   public static final int MAX_QUADS_PER_PLAYER = 160;
   private static final int FLOATS_PER_QUAD = 12; // 4 vertices * 3 floats
   private static final int STALE_FRAMES = 120;

   public static final class PlayerSlot {
      int entityId = Integer.MIN_VALUE;
      int lastUpdatedFrame;
      boolean active;
      final float[] bufA = new float[MAX_QUADS_PER_PLAYER * FLOATS_PER_QUAD];
      final float[] bufB = new float[MAX_QUADS_PER_PLAYER * FLOATS_PER_QUAD];
      int countA;
      int countB;
      /** true 表示 bufA 是供 Shadow Pass 读取的前台缓冲、bufB 是主帧写入的后台缓冲。 */
      boolean aIsFront = true;

      public float[] frontBuffer() {
         return this.aIsFront ? this.bufA : this.bufB;
      }

      public int frontQuadCount() {
         return this.aIsFront ? this.countA : this.countB;
      }

      float[] backBuffer() {
         return this.aIsFront ? this.bufB : this.bufA;
      }

      void setBackQuadCount(int count) {
         if (this.aIsFront) {
            this.countB = count;
         } else {
            this.countA = count;
         }
      }

      int backQuadCount() {
         return this.aIsFront ? this.countB : this.countA;
      }

      void swap() {
         this.aIsFront = !this.aIsFront;
      }
   }

   private final PlayerSlot[] slots = new PlayerSlot[MAX_PLAYERS];
   private int frameCounter;
   private int lastTotalFrontQuads;
   /** Step T2：多武器同帧共享写影会话状态（防止无尽星空与湮灭之刃同屏/双持互相清空阴影）。 */
   private boolean frameSessionOpen;
   private int frameSessionSeq = Integer.MIN_VALUE;
   private boolean frameSessionDirty;
   private long lastWriteNs;

   private ShadowProxy() {
      for (int i = 0; i < MAX_PLAYERS; i++) {
         this.slots[i] = new PlayerSlot();
      }
   }

   /** 由 {@code EngineManager} 在渲染帧或 tick 周期开启多武器共享写影会话；同序号内重复调用幂等。 */
   public void beginFrameSession(int frameSeq) {
      if (this.frameSessionOpen && this.frameSessionSeq == frameSeq) {
         return;
      }
      this.frameSessionOpen = true;
      this.frameSessionSeq = frameSeq;
      this.frameSessionDirty = false;
      this.resetBackBuffersForFrame();
   }

   /** 由 {@code EngineManager} 在渲染帧或 tick 周期结束时统一翻面；超过 0.55s 无任何武器写入时自动清空残影（抗低帧率闪烁）。 */
   public void commitFrameSession() {
      if (!this.frameSessionOpen) {
         return;
      }
      this.frameSessionOpen = false;
      if (this.frameSessionDirty) {
         this.lastWriteNs = System.nanoTime();
         this.performSwap();
         this.frameSessionDirty = false;
      } else if (this.lastTotalFrontQuads > 0 && this.lastWriteNs != 0L && (System.nanoTime() - this.lastWriteNs) > 550_000_000L) {
         this.clear();
      }
   }

   /** 每帧主场景开始向后台缓冲记录轮廓前调用；若引擎已开启共享帧会话则仅标记脏位不重复清零。 */
   public void beginRecordFrame() {
      if (this.frameSessionOpen) {
         this.frameSessionDirty = true;
         return;
      }
      this.resetBackBuffersForFrame();
   }

   private void resetBackBuffersForFrame() {
      this.frameCounter++;
      for (PlayerSlot slot : this.slots) {
         if (slot.active) {
            if (this.frameCounter - slot.lastUpdatedFrame > STALE_FRAMES) {
               slot.active = false;
               slot.entityId = Integer.MIN_VALUE;
               slot.countA = 0;
               slot.countB = 0;
            } else {
               slot.setBackQuadCount(0);
            }
         }
      }
   }

   /** 为指定玩家实体获取（或分配）本帧后台写入槽位。 */
   public PlayerSlot acquireForRecord(int entityId) {
      PlayerSlot freeSlot = null;
      PlayerSlot oldestSlot = this.slots[0];
      for (PlayerSlot slot : this.slots) {
         if (slot.active && slot.entityId == entityId) {
            slot.lastUpdatedFrame = this.frameCounter;
            return slot;
         }
         if (!slot.active && freeSlot == null) {
            freeSlot = slot;
         }
         if (slot.lastUpdatedFrame < oldestSlot.lastUpdatedFrame) {
            oldestSlot = slot;
         }
      }
      PlayerSlot chosen = freeSlot != null ? freeSlot : oldestSlot;
      chosen.entityId = entityId;
      chosen.active = true;
      chosen.lastUpdatedFrame = this.frameCounter;
      chosen.countA = 0;
      chosen.countB = 0;
      return chosen;
   }

   /**
    * 向玩家槽位后台缓冲追加一个 {@code PlayerModel} 局部空间轮廓四边形（零分配）。
    * 坐标约定（由 {@code LivingEntityRenderer} 躯干矩阵精确反推）：
    * <ul>
    *   <li>{@code mx = left / 0.9375}</li>
    *   <li>{@code my = 1.501 - upFromFeet / 0.9375}</li>
    *   <li>{@code mz = back / 0.9375}</li>
    * </ul>
    */
   public void addQuadModelSpace(
      PlayerSlot slot,
      float x0, float y0, float z0,
      float x1, float y1, float z1,
      float x2, float y2, float z2,
      float x3, float y3, float z3
   ) {
      if (slot == null) {
         return;
      }
      int q = slot.backQuadCount();
      if (q >= MAX_QUADS_PER_PLAYER) {
         return;
      }
      float[] buf = slot.backBuffer();
      int o = q * FLOATS_PER_QUAD;
      buf[o]      = x0; buf[o + 1]  = y0; buf[o + 2]  = z0;
      buf[o + 3]  = x1; buf[o + 4]  = y1; buf[o + 5]  = z1;
      buf[o + 6]  = x2; buf[o + 7]  = y2; buf[o + 8]  = z2;
      buf[o + 9]  = x3; buf[o + 10] = y3; buf[o + 11] = z3;
      slot.setBackQuadCount(q + 1);
   }

   /** 将玩家躯干直角坐标 {@code (left, upFromFeet, back)} 自动换算为 {@code PlayerModel} 空间并写入四边形。 */
   public void addQuadBodyLocal(
      PlayerSlot slot,
      float l0, float u0, float b0,
      float l1, float u1, float b1,
      float l2, float u2, float b2,
      float l3, float u3, float b3
   ) {
      final float invScale = 1.0F / 0.9375F;
      this.addQuadModelSpace(
         slot,
         l0 * invScale, 1.501F - u0 * invScale, b0 * invScale,
         l1 * invScale, 1.501F - u1 * invScale, b1 * invScale,
         l2 * invScale, 1.501F - u2 * invScale, b2 * invScale,
         l3 * invScale, 1.501F - u3 * invScale, b3 * invScale
      );
   }

   /** 主帧全部玩家浑天仪与破碎镜界构建完成后原子翻面；处于共享帧会话中时延后至帧末统一翻面。 */
   public void commitAndSwap() {
      if (this.frameSessionOpen) {
         this.frameSessionDirty = true;
         return;
      }
      this.performSwap();
   }

   private void performSwap() {
      int total = 0;
      for (PlayerSlot slot : this.slots) {
         if (slot.active) {
            slot.swap();
            total += slot.frontQuadCount();
         }
      }
      this.lastTotalFrontQuads = total;
   }

   /** 供 {@link ShadowProxyLayer} 在 Shadow Pass 中按实体 ID 零分配查询前台轮廓。 */
   public PlayerSlot findFrontSlot(int entityId) {
      for (PlayerSlot slot : this.slots) {
         if (slot.active && slot.entityId == entityId && slot.frontQuadCount() > 0) {
            return slot;
         }
      }
      return null;
   }

   public int activeShadowQuads() {
      return this.lastTotalFrontQuads;
   }

   public int activeShadowTriangles() {
      return this.lastTotalFrontQuads * 2;
   }

   public void clear() {
      this.frameSessionOpen = false;
      this.frameSessionDirty = false;
      this.lastWriteNs = 0L;
      for (PlayerSlot slot : this.slots) {
         slot.active = false;
         slot.entityId = Integer.MIN_VALUE;
         slot.countA = 0;
         slot.countB = 0;
         Arrays.fill(slot.bufA, 0.0F);
         Arrays.fill(slot.bufB, 0.0F);
      }
      this.lastTotalFrontQuads = 0;
   }
}
