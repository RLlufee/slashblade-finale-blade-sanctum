package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃·终焉 Tooltip 5.0 零 GC 2.5D 刚体碰撞物理 × 自由太空悬浮 × 黑洞事件视界潮汐吞噬引擎。
 * <p>
 * 独立承担全部高阶物理交互动力学，与 {@link TerminusShardField} 严格解耦：
 * <ol>
 *   <li><b>自由太空悬浮与拖拽甩飞</b>：拖拽任意 CORE/LORE 碎镜脱离星轨进入自由太空悬浮，伴随 3D 拖拽加速度倾摆；松手注入末速度甩出；</li>
 *   <li><b>精确凸多边形 SAT 刚体碰撞</b>：碎镜互撞触发真实弹性动量交换、偏心旋转力矩、3D 受撞压弯颤动、冰青玻璃火花与光波涟漪，碰撞静止星轨碎镜可瞬间唤醒连锁弹飞；</li>
 *   <li><b>微镜破冰尾波与外环电弧</b>：高速碎镜穿过 260 片外围微镜时将其轰然冲散翻滚，掠过 360° 外环激发电弧火花；</li>
 *   <li><b>黑洞事件视界潮汐吞噬</b>：拖近或甩入中央黑洞视界触发潮汐拉扯颤动 → 意大利面化螺旋吸入 → 吞掉 SA/SE 直接引爆对应法则全屏特效 → 1 秒后自黑洞另一侧流星喷射归位；</li>
 *   <li><b>引力重聚复原</b>：按 {@code R} 或双击空白黑洞时，所有自由散落的碎镜拉着光尾沿螺旋轨优雅重聚归阵。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusShardPhysics {
   public static final int MAX_SPARKS = 180;
   public static final int MAX_IMPACT_RINGS = 24;

   private static final float SCREEN_WALL_MARGIN = 14.0F;
   private static final float COLLISION_RESTITUTION = 0.62F;
   private static final float SPACE_LINEAR_DAMP = 1.95F;
   private static final float SPACE_ANGULAR_DAMP = 2.45F;
   private static final float MAX_LINEAR_SPEED = 1180.0F;
   private static final float MAX_ANGULAR_SPEED = 6.2F;

   // 黑洞事件视界吞噬参数（与中央红框漆黑视界尺寸 1:1 匹配）
   public static final float HORIZON_RADIUS_MUL = 0.44F;
   public static final float TIDAL_OUTER_RADIUS_MUL = 0.68F;
   private static final float SWALLOW_SPIRAL_SEC = 0.34F;
   private static final float SWALLOW_HIDDEN_END_SEC = 1.02F;
   private static final float EJECT_FLIGHT_SEC = 0.78F;
   private static final float FINAL_VERSE_EJECT_FLIGHT_SEC = 1.06F;

   /** 0-GC 碰撞/电弧/奇点碎晶火星粒子。 */
   public static final class SparkParticle {
      public boolean active;
      public float x;
      public float y;
      public float vx;
      public float vy;
      public float age;
      public float maxAge;
      public float size;
      public float tintCode;
      public boolean frontLayer;
   }

   /** 0-GC 碰撞/吞噬微光扩散涟漪。 */
   public static final class ImpactRing {
      public boolean active;
      public float x;
      public float y;
      public float age;
      public float maxAge;
      public float startR;
      public float endR;
      public float tintCode;
      public float intensity;
   }

   // 0-GC 粒子池与 SAT 临时工作顶点缓冲
   private final SparkParticle[] sparks = new SparkParticle[MAX_SPARKS];
   private final ImpactRing[] impactRings = new ImpactRing[MAX_IMPACT_RINGS];
   private int sparkCursor;
   private int ringCursor;

   private final float[] satAx = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] satAy = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] satBx = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] satBy = new float[TerminusShardField.MAX_POLY_VERTS];
   private final float[] satResult = new float[5]; // [0]=pen, [1]=nx, [2]=ny, [3]=cx, [4]=cy

   // 当前拖拽碎镜牵引速度跟踪（平滑末速度用于爽快的松手甩飞）
   @Nullable private TerminusShardField.Shard draggingShard;
   private float dragSmoothVx;
   private float dragSmoothVy;
   private float dragPrevX;
   private float dragPrevY;
   private float dragCursorX;
   private float dragCursorY;
   private float dragGrabOffX;
   private float dragGrabOffY;
   private long sparkRng = 0x7F4A7C159E3779B9L;

   public TerminusShardPhysics() {
      for (int i = 0; i < MAX_SPARKS; i++) {
         this.sparks[i] = new SparkParticle();
      }
      for (int i = 0; i < MAX_IMPACT_RINGS; i++) {
         this.impactRings[i] = new ImpactRing();
      }
   }

   public SparkParticle[] sparks() {
      return this.sparks;
   }

   public ImpactRing[] impactRings() {
      return this.impactRings;
   }

   @Nullable
   public TerminusShardField.Shard draggingShard() {
      return this.draggingShard;
   }

   public float dragCursorX() {
      return this.dragCursorX;
   }

   public float dragCursorY() {
      return this.dragCursorY;
   }

   public float dragGrabOffX() {
      return this.dragGrabOffX;
   }

   public float dragGrabOffY() {
      return this.dragGrabOffY;
   }

   public void resetAll() {
      if (this.draggingShard != null) {
         this.draggingShard.dragged = false;
         this.draggingShard = null;
      }
      this.dragSmoothVx = 0.0F;
      this.dragSmoothVy = 0.0F;
      for (int i = 0; i < MAX_SPARKS; i++) {
         this.sparks[i].active = false;
      }
      for (int i = 0; i < MAX_IMPACT_RINGS; i++) {
         this.impactRings[i].active = false;
      }
   }

   /** 检查当前是否有任意碎镜处于自由悬浮态、吞噬态或重聚态。 */
   public boolean hasAnyModifiedShard(TerminusShardField field) {
      int limit = field.coreCount() + field.loreCount();
      for (int i = 0; i < limit; i++) {
         TerminusShardField.Shard s = field.shardAt(i);
         if (s.active && (s.freeMode || s.reassembling || s.swallowPhase != TerminusShardField.SwallowPhase.NORMAL)) {
            return true;
         }
      }
      return false;
   }

   /** 开始抓取拖拽某片碎镜（将其切换至自由太空悬浮刚体，解除星轨束缚）。 */
   public void beginDrag(
      TerminusShardField field,
      TerminusShardField.Shard s,
      float mouseGuiX,
      float mouseGuiY,
      TerminusTooltipFeedbackSink sink
   ) {
      if (s == null || !s.active || s.swallowPhase == TerminusShardField.SwallowPhase.SWALLOWED
         || s.swallowPhase == TerminusShardField.SwallowPhase.EJECTING) {
         return;
      }
      if (this.draggingShard != null && this.draggingShard != s) {
         this.draggingShard.dragged = false;
      }
      this.draggingShard = s;
      s.dragged = true;
      s.reassembling = false;
      if (!s.freeMode) {
         s.freeMode = true;
         s.freeOffX = s.curX - field.centerX();
         s.freeOffY = s.curY - field.centerY();
         s.freeRotRad = s.curRotRad;
      }
      s.velX = 0.0F;
      s.velY = 0.0F;
      s.angVel *= 0.25F;
      this.dragGrabOffX = Mth.clamp(mouseGuiX - s.curX, -s.boxW * 0.45F, s.boxW * 0.45F);
      this.dragGrabOffY = Mth.clamp(mouseGuiY - s.curY, -s.boxH * 0.45F, s.boxH * 0.45F);
      s.grabLocalX = this.dragGrabOffX;
      s.grabLocalY = this.dragGrabOffY;
      this.dragCursorX = mouseGuiX;
      this.dragCursorY = mouseGuiY;
      this.dragPrevX = s.curX;
      this.dragPrevY = s.curY;
      this.dragSmoothVx = 0.0F;
      this.dragSmoothVy = 0.0F;
      s.impactFlash = Math.max(s.impactFlash, 0.55F);
      field.setDraggedShard(s);
      sink.onShardGrabbed(s);
   }

   /** 更新拖拽目标光标位置（实际物理追随与碰撞在每帧 {@link #stepPhysics} 中统一求解）。 */
   public void updateDragCursor(float mouseGuiX, float mouseGuiY) {
      this.dragCursorX = mouseGuiX;
      this.dragCursorY = mouseGuiY;
   }

   /** 松手释放正在拖拽的碎镜，注入平滑甩出初速度；若已在黑洞视界核心内则即刻触发吞噬！ */
   public void endDrag(TerminusShardField field, TerminusTooltipFeedbackSink sink) {
      TerminusShardField.Shard s = this.draggingShard;
      if (s == null) {
         return;
      }
      this.draggingShard = null;
      s.dragged = false;
      field.setDraggedShard(null);

      if (s.swallowPhase == TerminusShardField.SwallowPhase.SWALLOWED
         || s.swallowPhase == TerminusShardField.SwallowPhase.EJECTING) {
         return;
      }

      s.velX = Mth.clamp(this.dragSmoothVx, -MAX_LINEAR_SPEED, MAX_LINEAR_SPEED);
      s.velY = Mth.clamp(this.dragSmoothVy, -MAX_LINEAR_SPEED, MAX_LINEAR_SPEED);
      float speed = Mth.sqrt(s.velX * s.velX + s.velY * s.velY);

      // 若松手时碎镜已经拖入中央黑洞事件视界边界内，立刻启动意大利面化吞噬！
      float distC = Mth.sqrt(s.freeOffX * s.freeOffX + s.freeOffY * s.freeOffY);
      float horizonR = field.clusterRadius() * HORIZON_RADIUS_MUL;
      if (distC < horizonR * 1.06F) {
         this.triggerSwallow(field, s, sink);
         return;
      }
      sink.onShardReleased(s, speed);
   }

   /** 一键触发全部自由散落碎镜的「引力重聚复原」（按 R 或双击空白黑洞）。 */
   public void triggerReassembleAll(TerminusShardField field, TerminusTooltipFeedbackSink sink) {
      if (this.draggingShard != null) {
         this.draggingShard.dragged = false;
         this.draggingShard = null;
         field.setDraggedShard(null);
      }
      int limit = field.coreCount() + field.loreCount();
      boolean any = false;
      for (int i = 0; i < limit; i++) {
         TerminusShardField.Shard s = field.shardAt(i);
         if (!s.active) {
            continue;
         }
         if (s.freeMode && s.swallowPhase != TerminusShardField.SwallowPhase.SWALLOWED
            && s.swallowPhase != TerminusShardField.SwallowPhase.EJECTING) {
            s.reassembling = true;
            s.reassembleT = 0.0F;
            s.reassembleStartX = s.freeOffX;
            s.reassembleStartY = s.freeOffY;
            s.reassembleStartRot = s.freeRotRad;
            s.velX = 0.0F;
            s.velY = 0.0F;
            s.angVel = 0.0F;
            s.swallowPhase = TerminusShardField.SwallowPhase.NORMAL;
            s.tidalIntensity = 0.0F;
            s.curStretchX = 1.0F;
            s.curStretchY = 1.0F;
            s.impactFlash = Math.max(s.impactFlash, 0.72F);
            any = true;
         }
      }
      TerminusPoemDirector.INSTANCE.finalizePendingMutationIfNeeded();
      TerminusPoemDirector.INSTANCE.clearTransientVisualsKeepMutation();
      if (any) {
         this.spawnImpactRing(field.centerX(), field.centerY(), field.clusterRadius() * 0.48F, field.clusterRadius() * 1.42F, 0.08F, 0.75F, 0.52F);
         sink.onClusterReassemble();
      }
   }

   /**
    * 在每帧常规运动学算完基础目标后，执行 2.5D 自由太空悬浮、拖拽追随、SAT 刚体碰撞、
    * 微镜破冰尾波、360° 外环电弧与黑洞潮汐吞噬/流星喷出状态机。
    */
   public void stepPostKinematics(
      TerminusShardField field,
      float dt,
      float timeSec,
      float mouseGuiX,
      float mouseGuiY,
      TerminusStickyTooltipController.FrameInteraction inter,
      TerminusTooltipFeedbackSink sink
   ) {
      float cx = field.centerX();
      float cy = field.centerY();
      float R = field.clusterRadius();
      float sw = field.screenWidth();
      float sh = field.screenHeight();
      float deploy = Mth.clamp(inter.shardDeployProgress(), 0.0F, 1.0F);
      float panelOp = Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F);
      float centrifugal = 1.0F - TerminusShardField.smoothstep(0.0F, 1.0F, panelOp);

      // 更新背景粒子火花与冲击光环（任何状态下都平滑燃尽）
      this.stepParticles(dt, cx, cy, R);

      if (deploy < 0.85F) {
         return;
      }

      // T1.6-D「归墟回响」真实历史倒放期绝对硬隔离：
      //   - 安全松手不甩飞、不触发吞噬；
      //   - 仅允许触发本次回响的豁免碎镜继续完成视界弹出归位；
      //   - 其余碎镜严格按真实环形缓冲插值倒放，完全跳过 SAT 碰撞、外环电弧与黑洞潮汐吞噬（0 二次触发！）。
      TerminusCausalHistory history = TerminusCausalHistory.INSTANCE;
      if (history.isRewinding()) {
         if (this.draggingShard != null) {
            this.draggingShard.dragged = false;
            this.draggingShard = null;
            field.setDraggedShard(null);
         }
         int exempt = history.exemptSlot();
         if (exempt >= 0 && exempt < field.coreCount() + field.loreCount()) {
            TerminusShardField.Shard exemptShard = field.shardAt(exempt);
            if (exemptShard.active
               && (exemptShard.swallowPhase == TerminusShardField.SwallowPhase.SWALLOWED
                  || exemptShard.swallowPhase == TerminusShardField.SwallowPhase.EJECTING)) {
               this.stepSwallowOrEject(field, exemptShard, dt, cx, cy, R, panelOp, sink);
            }
         }
         history.stepRewind(field, dt, cx, cy, panelOp);
         return;
      }

      // 若进入观星甩飞态，安全释放正在拖拽的碎镜
      if ((inter.pureGazeActive() || inter.draggingOrbit()) && this.draggingShard != null) {
         this.endDrag(field, sink);
      }

      int coreN = field.coreCount();
      int loreEnd = coreN + field.loreCount();
      float horizonR = R * HORIZON_RADIUS_MUL;
      float tidalOuterR = R * TIDAL_OUTER_RADIUS_MUL;

      // ===================== 1. 步进拖拽追随、自由漂移、引力重聚与黑洞吞噬状态机 =====================
      for (int i = 0; i < loreEnd; i++) {
         TerminusShardField.Shard s = field.shardAt(i);
         if (!s.active) {
            continue;
         }
         if (s.ringSparkCooldown > 0.0F) {
            s.ringSparkCooldown = Math.max(0.0F, s.ringSparkCooldown - dt);
         }

         // A. 正在黑洞事件视界吞噬或对侧流星吐出
         if (s.swallowPhase == TerminusShardField.SwallowPhase.SWALLOWED
            || s.swallowPhase == TerminusShardField.SwallowPhase.EJECTING) {
            this.stepSwallowOrEject(field, s, dt, cx, cy, R, panelOp, sink);
            continue;
         }

         // B. 正在执行「引力重聚复原」（R 键 / 双击黑洞）
         if (s.reassembling) {
            this.stepReassemble(s, dt, cx, cy, R, panelOp);
            continue;
         }

         if (!s.freeMode) {
            // 尚未脱离星轨的碎镜保持默认运动学位置，仅记录外环内外侧以便唤醒后精准检测穿越
            this.trackOuterRingCrossing(field, s, inter, 0.0F, sink);
            continue;
         }

         // C. 自由太空悬浮刚体积分（拖拽态 vs 自由甩出/悬浮态）
         if (s.dragged) {
            float targetX = this.dragCursorX - this.dragGrabOffX;
            float targetY = this.dragCursorY - this.dragGrabOffY;
            float followK = 1.0F - (float)Math.exp(-dt * 28.0);
            float prevX = cx + s.freeOffX;
            float prevY = cy + s.freeOffY;
            float nextX = Mth.lerp(followK, prevX, targetX);
            float nextY = Mth.lerp(followK, prevY, targetY);
            float safeDt = Math.max(dt, 0.004F);
            float instVx = (nextX - prevX) / safeDt;
            float instVy = (nextY - prevY) / safeDt;
            float ema = 1.0F - (float)Math.exp(-safeDt * 18.0);
            float prevSmoothVx = this.dragSmoothVx;
            float prevSmoothVy = this.dragSmoothVy;
            this.dragSmoothVx = Mth.lerp(ema, this.dragSmoothVx, instVx);
            this.dragSmoothVy = Mth.lerp(ema, this.dragSmoothVy, instVy);

            // 拖拽加速度注入 3D 倾斜弹簧：猛拽厚水晶时自然产生惯性压摆！
            float accelX = Mth.clamp((this.dragSmoothVx - prevSmoothVx) / safeDt, -4200.0F, 4200.0F);
            float accelY = Mth.clamp((this.dragSmoothVy - prevSmoothVy) / safeDt, -4200.0F, 4200.0F);
            s.tiltVelY = Mth.clamp(s.tiltVelY - accelX * 0.00055F * dt * 60.0F, -6.0F, 6.0F);
            s.tiltVelX = Mth.clamp(s.tiltVelX - accelY * 0.00055F * dt * 60.0F, -6.0F, 6.0F);

            // 偏心抓持产生细腻自然微旋转
            float crossTorque = (this.dragGrabOffX * instVy - this.dragGrabOffY * instVx) * 0.000018F;
            s.angVel = Mth.clamp(s.angVel * (float)Math.exp(-dt * 9.0) + crossTorque, -3.6F, 3.6F);
            s.freeRotRad = TerminusShardField.wrapAngleRad(s.freeRotRad + s.angVel * dt);

            s.freeOffX = nextX - cx;
            s.freeOffY = nextY - cy;
            s.velX = this.dragSmoothVx;
            s.velY = this.dragSmoothVy;
            this.dragPrevX = nextX;
            this.dragPrevY = nextY;
         } else {
            // 自由太空滑行 + 温和太空黏性阻尼
            s.freeOffX += s.velX * dt;
            s.freeOffY += s.velY * dt;
            float linDamp = (float)Math.exp(-dt * SPACE_LINEAR_DAMP);
            float angDamp = (float)Math.exp(-dt * SPACE_ANGULAR_DAMP);
            s.velX *= linDamp;
            s.velY *= linDamp;
            s.angVel *= angDamp;
            if (Math.abs(s.velX) < 1.2F) s.velX = 0.0F;
            if (Math.abs(s.velY) < 1.2F) s.velY = 0.0F;
            if (Math.abs(s.angVel) < 0.008F) s.angVel = 0.0F;
            s.freeRotRad = TerminusShardField.wrapAngleRad(s.freeRotRad + s.angVel * dt);

            // 屏幕四边软弹性墙碰撞（绝不飞出画面丢失！）
            this.resolveScreenWallBounce(s, cx, cy, sw, sh);
         }

         // D. 黑洞事件视界潮汐拉扯与强制吞噬判定（红框中央奇点互动！）
         float distC = Mth.sqrt(s.freeOffX * s.freeOffX + s.freeOffY * s.freeOffY);
         if (centrifugal < 0.15F && distC < tidalOuterR) {
            boolean wasTidal = (s.swallowPhase == TerminusShardField.SwallowPhase.TIDAL_PULL);
            s.swallowPhase = TerminusShardField.SwallowPhase.TIDAL_PULL;
            float tidal = TerminusShardField.smoothstep(tidalOuterR, horizonR * 0.85F, distC);
            s.tidalIntensity = tidal;
            float toCenterAng = (float)Math.atan2(-s.freeOffY, -s.freeOffX);
            s.stretchDirAng = toCenterAng;
            // 接近视界产生渐进潮汐拉伸与向心倾斜震颤
            s.curStretchX = 1.0F + tidal * 0.24F;
            s.curStretchY = 1.0F - tidal * 0.12F;
            s.highlightEnergy = Math.max(s.highlightEnergy, 0.35F + tidal * 0.65F);

            if (!wasTidal && tidal > 0.15F) {
               sink.onShardTidalEnter(s);
            }

            if (!s.dragged) {
               // 未抓持状态进入潮汐带：黑洞真实引力急剧向心拉扯 + 螺旋切向弯折！
               float invD = 1.0F / Math.max(distC, 4.0F);
               float rx = -s.freeOffX * invD;
               float ry = -s.freeOffY * invD;
               float tx = -ry;
               float ty = rx;
               float pullAccel = (260.0F + tidal * 980.0F);
               s.velX += (rx * pullAccel + tx * (120.0F * tidal)) * dt;
               s.velY += (ry * pullAccel + ty * (120.0F * tidal)) * dt;
               s.angVel = Mth.clamp(s.angVel + (2.6F * tidal) * dt, -MAX_ANGULAR_SPEED, MAX_ANGULAR_SPEED);
               // 越过事件视界外缘即刻螺旋吞噬！
               if (distC < horizonR * 0.94F) {
                  this.triggerSwallow(field, s, sink);
                  continue;
               }
            } else {
               // 玩家拖拽硬按进红框深处核心：直接被黑洞奇点夺走吞噬！
               float trem = tidal * 2.2F;
               s.tiltVelX += Mth.sin(timeSec * 52.0F + s.floatPhase) * trem * 8.0F * dt;
               s.tiltVelY += Mth.cos(timeSec * 47.0F + s.floatPhase) * trem * 8.0F * dt;
               if (distC < horizonR * 0.64F) {
                  this.triggerSwallow(field, s, sink);
                  continue;
               }
            }
         } else {
            s.swallowPhase = TerminusShardField.SwallowPhase.NORMAL;
            s.tidalIntensity *= (float)Math.exp(-dt * 12.0);
            float relaxK = 1.0F - (float)Math.exp(-dt * 12.0);
            s.curStretchX = Mth.lerp(relaxK, s.curStretchX, 1.0F);
            s.curStretchY = Mth.lerp(relaxK, s.curStretchY, 1.0F);
         }

         // E. 合成自由太空悬浮的最终位置（叠加上 360° 观星离心散华，观星结束后完美回到玩家摆布好的位置！）
         float floatX = s.dragged ? 0.0F : Mth.sin(timeSec * 0.85F + s.floatPhase) * (s.floatAmp * 0.85F);
         float floatY = s.dragged ? 0.0F : Mth.cos(timeSec * 1.08F + s.floatPhase * 1.37F) * (s.floatAmp * 0.95F);
         float baseOffX = s.freeOffX + floatX;
         float baseOffY = s.freeOffY + floatY;
         float centX = 0.0F;
         float centY = 0.0F;
         float centRot = 0.0F;
         if (centrifugal > 0.002F) {
            float c2 = centrifugal * centrifugal;
            float sLen = Math.max(1.0F, Mth.sqrt(baseOffX * baseOffX + baseOffY * baseOffY));
            float dirX = baseOffX / sLen;
            float dirY = baseOffY / sLen;
            centX = dirX * (R * 1.45F + s.kaleidoSeed * 90.0F) * c2 + (-dirY) * (R * 0.65F) * c2 * (s.defaultFront ? 1.0F : -1.0F);
            centY = dirY * (R * 1.45F + s.kaleidoSeed * 90.0F) * c2 + ( dirX) * (R * 0.65F) * c2 * (s.defaultFront ? 1.0F : -1.0F);
            centRot = c2 * 0.45F * (s.kaleidoSeed > 0.5F ? 1.0F : -1.0F);
         }

         // 拖拽或高速飞驰带极轻微颤动
         float tidalJitterX = s.tidalIntensity > 0.05F ? Mth.sin(timeSec * 64.0F + s.slotIndex) * (s.tidalIntensity * 1.8F) : 0.0F;
         float tidalJitterY = s.tidalIntensity > 0.05F ? Mth.cos(timeSec * 58.0F + s.slotIndex * 1.7F) * (s.tidalIntensity * 1.8F) : 0.0F;

         s.curX = cx + baseOffX + centX + tidalJitterX;
         s.curY = cy + baseOffY + centY + tidalJitterY;

         // 自由态停稳后，光标靠近时临时平滑扶正方便阅读文字，移走或撞旋后保持自由旋转角！
         float speedNow = Mth.sqrt(s.velX * s.velX + s.velY * s.velY);
         float hoverStraighten = (!s.dragged && speedNow < 30.0F) ? s.straightenWeight : 0.0F;
         float dispRot = Mth.lerp(TerminusShardField.smoothstep(0.0F, 1.0F, hoverStraighten), s.freeRotRad, 0.0F);
         s.curRotRad = dispRot + centRot;

         // 高速甩飞时（> 240 px/s）自动点亮短促流星光尾，爽感拉满！
         if (!s.dragged && speedNow > 220.0F && centrifugal < 0.1F) {
            float mGlow = Mth.clamp((speedNow - 220.0F) / 620.0F, 0.0F, 0.92F);
            s.meteorIntensity = Math.max(s.meteorIntensity, mGlow);
            s.trailCount = TerminusShardField.TRAIL_SAMPLES;
            float invSp = 1.0F / speedNow;
            float tailLen = Math.min(72.0F, speedNow * 0.085F);
            for (int k = 0; k < TerminusShardField.TRAIL_SAMPLES; k++) {
               float f = (float)k / (TerminusShardField.TRAIL_SAMPLES - 1);
               s.trailX[k] = s.curX - s.velX * invSp * (tailLen * f);
               s.trailY[k] = s.curY - s.velY * invSp * (tailLen * f);
            }
         }

         this.trackOuterRingCrossing(field, s, inter, speedNow, sink);
      }

      // ===================== 2. 精确凸多边形 SAT 刚体弹性碰撞（仅常规可见态） =====================
      if (centrifugal < 0.15F) {
         this.solveShardCollisions(field, loreEnd, cx, cy, timeSec, sink);
         this.applyMicroWakePush(field, loreEnd, dt);
         // 常规物理求解完毕后按 60Hz 采样写入真实历史环形缓冲（纯享隐板与倒放期间不采样）
         TerminusCausalHistory.INSTANCE.recordSample(field, timeSec);
      }
   }

   /** 凸多边形分离轴定理（SAT）刚体碰撞检测与冲量/角动量交换（2 轮迭代防堆叠穿模）。 */
   private void solveShardCollisions(
      TerminusShardField field,
      int loreEnd,
      float cx,
      float cy,
      float timeSec,
      TerminusTooltipFeedbackSink sink
   ) {
      for (int iter = 0; iter < 2; iter++) {
         for (int i = 0; i < loreEnd; i++) {
            TerminusShardField.Shard a = field.shardAt(i);
            if (!isCollidable(a)) {
               continue;
            }
            for (int j = i + 1; j < loreEnd; j++) {
               TerminusShardField.Shard b = field.shardAt(j);
               if (!isCollidable(b)) {
                  continue;
               }
               // 至少有一方处于自由运动/拖拽态才进行刚体碰撞（静态星轨碎镜不互相自触发）
               if (!a.freeMode && !b.freeMode) {
                  continue;
               }
               // LORE 与未觉醒的静止 CORE 不强行撞醒核心布局，除非 LORE 速度极快或正被拖拽
               if (a.kind == TerminusShardField.ShardKind.CORE && !a.freeMode && b.kind == TerminusShardField.ShardKind.LORE && !b.dragged) {
                  float bSp2 = b.velX * b.velX + b.velY * b.velY;
                  if (bSp2 < 140.0F * 140.0F) {
                     continue;
                  }
               }
               if (b.kind == TerminusShardField.ShardKind.CORE && !b.freeMode && a.kind == TerminusShardField.ShardKind.LORE && !a.dragged) {
                  float aSp2 = a.velX * a.velX + a.velY * a.velY;
                  if (aSp2 < 140.0F * 140.0F) {
                     continue;
                  }
               }

               // 宽相外接圆快速剔除
               float dx = b.curX - a.curX;
               float dy = b.curY - a.curY;
               float rSum = (a.boundRadius * a.curScale + b.boundRadius * b.curScale) * 0.94F;
               if (dx * dx + dy * dy > rSum * rSum) {
                  continue;
               }

               if (!testConvexSAT(a, b)) {
                  continue;
               }

               float pen = this.satResult[0];
               float nx = this.satResult[1];
               float ny = this.satResult[2];
               float contactX = this.satResult[3];
               float contactY = this.satResult[4];

               // 唤醒被撞到的星轨碎镜进入自由太空悬浮刚体！
               if (!a.freeMode) {
                  wakeIntoFreeMode(a, cx, cy);
               }
               if (!b.freeMode) {
                  wakeIntoFreeMode(b, cx, cy);
               }

               // 被玩家抓在手里的碎片作为“高惯性推土机”，不被轻松撞偏
               float invMA = a.dragged ? (a.invMass * 0.06F) : a.invMass;
               float invMB = b.dragged ? (b.invMass * 0.06F) : b.invMass;
               float invIA = a.dragged ? (a.invInertia * 0.12F) : a.invInertia;
               float invIB = b.dragged ? (b.invInertia * 0.12F) : b.invInertia;
               float invSum = Math.max(1.0E-5F, invMA + invMB);

               // 位置分离修正（带微小柔和余量防止颤抖）
               float corr = Math.max(0.0F, pen - 0.35F) * 0.82F;
               float sepX = nx * corr / invSum;
               float sepY = ny * corr / invSum;
               if (!a.dragged) {
                  a.freeOffX -= sepX * invMA;
                  a.freeOffY -= sepY * invMA;
                  a.curX -= sepX * invMA;
                  a.curY -= sepY * invMA;
               }
               if (!b.dragged) {
                  b.freeOffX += sepX * invMB;
                  b.freeOffY += sepY * invMB;
                  b.curX += sepX * invMB;
                  b.curY += sepY * invMB;
               }

               // 仅在第 0 轮执行动量交换与火星迸发，防止双轮叠加过强冲量
               if (iter == 0) {
                  float rAx = contactX - a.curX;
                  float rAy = contactY - a.curY;
                  float rBx = contactX - b.curX;
                  float rBy = contactY - b.curY;

                  float vAx = a.velX - a.angVel * rAy;
                  float vAy = a.velY + a.angVel * rAx;
                  float vBx = b.velX - b.angVel * rBy;
                  float vBy = b.velY + b.angVel * rBx;

                  float rvX = vBx - vAx;
                  float rvY = vBy - vAy;
                  float velAlongN = rvX * nx + rvY * ny;
                  if (velAlongN < 0.0F) {
                     float rACrossN = rAx * ny - rAy * nx;
                     float rBCrossN = rBx * ny - rBy * nx;
                     float denom = invMA + invMB + (rACrossN * rACrossN) * invIA + (rBCrossN * rBCrossN) * invIB;
                     float jImp = -(1.0F + COLLISION_RESTITUTION) * velAlongN / Math.max(1.0E-5F, denom);
                     float impX = jImp * nx;
                     float impY = jImp * ny;

                     if (!a.dragged) {
                        a.velX = Mth.clamp(a.velX - impX * invMA, -MAX_LINEAR_SPEED, MAX_LINEAR_SPEED);
                        a.velY = Mth.clamp(a.velY - impY * invMA, -MAX_LINEAR_SPEED, MAX_LINEAR_SPEED);
                        a.angVel = Mth.clamp(a.angVel - (rAx * impY - rAy * impX) * invIA, -MAX_ANGULAR_SPEED, MAX_ANGULAR_SPEED);
                     }
                     if (!b.dragged) {
                        b.velX = Mth.clamp(b.velX + impX * invMB, -MAX_LINEAR_SPEED, MAX_LINEAR_SPEED);
                        b.velY = Mth.clamp(b.velY + impY * invMB, -MAX_LINEAR_SPEED, MAX_LINEAR_SPEED);
                        b.angVel = Mth.clamp(b.angVel + (rBx * impY - rBy * impX) * invIB, -MAX_ANGULAR_SPEED, MAX_ANGULAR_SPEED);
                     }

                     // 碰撞冲击注入 3D 实体倾斜弹簧 + 棱边闪耀 + 冰青星白玻璃火星！
                     float hitStrength = Mth.clamp(Math.abs(velAlongN) / 360.0F, 0.0F, 1.0F);
                     if (hitStrength > 0.06F) {
                        float tiltKick = hitStrength * 3.8F;
                        a.tiltVelY = Mth.clamp(a.tiltVelY - nx * tiltKick, -6.5F, 6.5F);
                        a.tiltVelX = Mth.clamp(a.tiltVelX + ny * tiltKick, -6.5F, 6.5F);
                        b.tiltVelY = Mth.clamp(b.tiltVelY + nx * tiltKick, -6.5F, 6.5F);
                        b.tiltVelX = Mth.clamp(b.tiltVelX - ny * tiltKick, -6.5F, 6.5F);

                        boolean hushedFinalVerse = (a.isFinalVerse() && (a.dragged || a.swallowPhase == TerminusShardField.SwallowPhase.TIDAL_PULL))
                           || (b.isFinalVerse() && (b.dragged || b.swallowPhase == TerminusShardField.SwallowPhase.TIDAL_PULL));
                        if (hushedFinalVerse) {
                           // 送入视界途中的终章诗句碎镜收掉刺眼强闪与密集火星，保持沉静仪式感
                           a.impactFlash = Math.max(a.impactFlash, 0.14F + hitStrength * 0.16F);
                           b.impactFlash = Math.max(b.impactFlash, 0.14F + hitStrength * 0.16F);
                           this.spawnImpactRing(contactX, contactY, 3.0F, 12.0F + hitStrength * 10.0F, TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, 0.24F, 0.26F);
                        } else {
                           a.impactFlash = Math.max(a.impactFlash, 0.35F + hitStrength * 0.65F);
                           b.impactFlash = Math.max(b.impactFlash, 0.35F + hitStrength * 0.65F);

                           int sparkN = 4 + Math.round(hitStrength * 10.0F);
                           float mixTint = (a.tintCode + b.tintCode) * 0.5F;
                           this.spawnCollisionSparks(contactX, contactY, nx, ny, hitStrength, mixTint, sparkN, a.effectiveFront || b.effectiveFront);
                           this.spawnImpactRing(contactX, contactY, 3.0F, 16.0F + hitStrength * 26.0F, mixTint, 0.45F + hitStrength * 0.55F, 0.28F + hitStrength * 0.14F);
                           TerminusCausalHistory.INSTANCE.noteCollision(timeSec, a.slotIndex, b.slotIndex);
                           sink.onShardCollided(a, b, contactX, contactY, hitStrength);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   /** 精确凸多边形分离轴测试（SAT，带 0.90 紧致碰撞系数防止空气墙）。 */
   private boolean testConvexSAT(TerminusShardField.Shard a, TerminusShardField.Shard b) {
      int nA = Math.min(a.vertexCount, TerminusShardField.MAX_POLY_VERTS);
      int nB = Math.min(b.vertexCount, TerminusShardField.MAX_POLY_VERTS);
      if (nA < 3 || nB < 3) {
         return false;
      }

      float scaleA = a.curScale * 0.90F;
      float cosA = Mth.cos(a.curRotRad);
      float sinA = Mth.sin(a.curRotRad);
      for (int i = 0; i < nA; i++) {
         float lx = a.polyX[i] * scaleA;
         float ly = a.polyY[i] * scaleA;
         this.satAx[i] = a.curX + (lx * cosA - ly * sinA);
         this.satAy[i] = a.curY + (lx * sinA + ly * cosA);
      }

      float scaleB = b.curScale * 0.90F;
      float cosB = Mth.cos(b.curRotRad);
      float sinB = Mth.sin(b.curRotRad);
      for (int i = 0; i < nB; i++) {
         float lx = b.polyX[i] * scaleB;
         float ly = b.polyY[i] * scaleB;
         this.satBx[i] = b.curX + (lx * cosB - ly * sinB);
         this.satBy[i] = b.curY + (lx * sinB + ly * cosB);
      }

      float minOverlap = Float.MAX_VALUE;
      float bestNx = 1.0F;
      float bestNy = 0.0F;

      // 遍历 A 和 B 的全部边法线作为分离轴
      for (int shape = 0; shape < 2; shape++) {
         float[] vx = (shape == 0) ? this.satAx : this.satBx;
         float[] vy = (shape == 0) ? this.satAy : this.satBy;
         int count = (shape == 0) ? nA : nB;
         for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            float ex = vx[j] - vx[i];
            float ey = vy[j] - vy[i];
            float len = Mth.sqrt(ex * ex + ey * ey);
            if (len < 1.0E-4F) {
               continue;
            }
            float ax = -ey / len;
            float ay = ex / len;

            float minA = Float.MAX_VALUE, maxA = -Float.MAX_VALUE;
            for (int k = 0; k < nA; k++) {
               float p = this.satAx[k] * ax + this.satAy[k] * ay;
               if (p < minA) minA = p;
               if (p > maxA) maxA = p;
            }
            float minB = Float.MAX_VALUE, maxB = -Float.MAX_VALUE;
            for (int k = 0; k < nB; k++) {
               float p = this.satBx[k] * ax + this.satBy[k] * ay;
               if (p < minB) minB = p;
               if (p > maxB) maxB = p;
            }

            float overlap = Math.min(maxA, maxB) - Math.max(minA, minB);
            if (overlap <= 0.0F) {
               return false;
            }
            if (overlap < minOverlap) {
               minOverlap = overlap;
               bestNx = ax;
               bestNy = ay;
            }
         }
      }

      // 确保法线指向由 A -> B
      float dCx = b.curX - a.curX;
      float dCy = b.curY - a.curY;
      if (dCx * bestNx + dCy * bestNy < 0.0F) {
         bestNx = -bestNx;
         bestNy = -bestNy;
      }

      // 估算接触点：取 A 沿 +bestN 最深入顶点与 B 沿 -bestN 最深入顶点的中点
      float bestAProj = -Float.MAX_VALUE;
      float suppAx = a.curX, suppAy = a.curY;
      for (int i = 0; i < nA; i++) {
         float p = this.satAx[i] * bestNx + this.satAy[i] * bestNy;
         if (p > bestAProj) {
            bestAProj = p;
            suppAx = this.satAx[i];
            suppAy = this.satAy[i];
         }
      }
      float bestBProj = Float.MAX_VALUE;
      float suppBx = b.curX, suppBy = b.curY;
      for (int i = 0; i < nB; i++) {
         float p = this.satBx[i] * bestNx + this.satBy[i] * bestNy;
         if (p < bestBProj) {
            bestBProj = p;
            suppBx = this.satBx[i];
            suppBy = this.satBy[i];
         }
      }

      this.satResult[0] = minOverlap;
      this.satResult[1] = bestNx;
      this.satResult[2] = bestNy;
      this.satResult[3] = (suppAx + suppBx) * 0.5F;
      this.satResult[4] = (suppAy + suppBy) * 0.5F;
      return true;
   }

   /** 高速/被拖拽碎镜穿过外围 260 片微镜群时产生的“破冰船尾波”冲散效应。 */
   private void applyMicroWakePush(TerminusShardField field, int loreEnd, float dt) {
      int total = field.activeCount();
      if (total <= loreEnd) {
         return;
      }
      for (int i = 0; i < loreEnd; i++) {
         TerminusShardField.Shard big = field.shardAt(i);
         if (!big.active || !big.freeMode || big.swallowPhase == TerminusShardField.SwallowPhase.SWALLOWED) {
            continue;
         }
         float sp2 = big.velX * big.velX + big.velY * big.velY;
         if (!big.dragged && sp2 < 900.0F) {
            continue;
         }
         float wakeR = big.boundRadius * big.curScale + 42.0F;
         float wakeR2 = wakeR * wakeR;
         float speedNorm = Mth.clamp(Mth.sqrt(sp2) / 360.0F, 0.25F, 1.4F);

         for (int m = loreEnd; m < total; m++) {
            TerminusShardField.Shard micro = field.shardAt(m);
            if (!micro.active) {
               continue;
            }
            float dx = micro.curX - big.curX;
            float dy = micro.curY - big.curY;
            float d2 = dx * dx + dy * dy;
            if (d2 > 1.0F && d2 < wakeR2) {
               float d = Mth.sqrt(d2);
               float fall = 1.0F - d / wakeR;
               float fall2 = fall * fall;
               float invD = 1.0F / d;
               float pushMag = (26.0F * speedNorm) * fall2;
               float kPush = Math.min(1.0F, dt * 16.0F);
               float prevPx = micro.cursorPushX;
               float prevPy = micro.cursorPushY;
               micro.cursorPushX = Mth.clamp(micro.cursorPushX + (dx * invD * pushMag + big.velX * 0.025F * fall) * kPush, -46.0F, 46.0F);
               micro.cursorPushY = Mth.clamp(micro.cursorPushY + (dy * invD * pushMag + big.velY * 0.025F * fall) * kPush, -46.0F, 46.0F);
               micro.curX += (micro.cursorPushX - prevPx);
               micro.curY += (micro.cursorPushY - prevPy);
               micro.cursorTiltX = Mth.clamp(micro.cursorTiltX + dx * invD * fall * 0.9F, -1.2F, 1.2F);
               micro.cursorTiltY = Mth.clamp(micro.cursorTiltY - dy * invD * fall * 0.9F, -1.2F, 1.2F);
               micro.pulseKick = Math.max(micro.pulseKick, fall * 0.85F * speedNorm);
            }
         }
      }
   }

   /** 触发黑洞事件视界吞噬（强制脱手 + 进入意大利面化螺旋吸入阶段）。 */
   private void triggerSwallow(
      TerminusShardField field,
      TerminusShardField.Shard s,
      TerminusTooltipFeedbackSink sink
   ) {
      if (this.draggingShard == s) {
         this.draggingShard = null;
         field.setDraggedShard(null);
      }
      s.dragged = false;
      s.freeMode = true;
      s.reassembling = false;
      s.swallowPhase = TerminusShardField.SwallowPhase.SWALLOWED;
      s.swallowTimer = 0.0F;
      s.swallowTriggeredLaw = false;
      s.swallowStartR = Math.max(8.0F, Mth.sqrt(s.freeOffX * s.freeOffX + s.freeOffY * s.freeOffY));
      s.swallowStartAng = (float)Math.atan2(s.freeOffY, s.freeOffX);
      float speed = Mth.sqrt(s.velX * s.velX + s.velY * s.velY);
      if (speed >= 42.0F) {
         s.swallowDirX = s.velX / speed;
         s.swallowDirY = s.velY / speed;
      } else {
         float radialInv = 1.0F / Math.max(s.swallowStartR, 1.0F);
         s.swallowDirX = -s.freeOffX * radialInv;
         s.swallowDirY = -s.freeOffY * radialInv;
         if (s.swallowDirX * s.swallowDirX + s.swallowDirY * s.swallowDirY < 1.0E-4F) {
            s.swallowDirX = -Mth.cos(s.swallowStartAng);
            s.swallowDirY = -Mth.sin(s.swallowStartAng);
         }
      }
      s.velX = 0.0F;
      s.velY = 0.0F;
      s.angVel = 0.0F;
      if (s.isFinalVerse()) {
         // 终章诗句「执此刃者」静默没入视界：收掉强闪与爆发星火，仅留一道极克制的向心微涟漪
         s.impactFlash = 0.26F;
         this.spawnImpactRing(field.centerX() + s.freeOffX, field.centerY() + s.freeOffY, 16.0F, 3.0F,
            TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, 0.38F, 0.36F);
      } else {
         s.impactFlash = 1.0F;
         // 吞噬边缘迸发向心吸附光弧粒子
         this.spawnCollisionSparks(field.centerX() + s.freeOffX, field.centerY() + s.freeOffY,
            -Mth.cos(s.swallowStartAng), -Mth.sin(s.swallowStartAng), 0.95F, s.tintCode, 12, true);
      }
   }

   /** 步进黑洞吞噬（螺旋意大利面化吸入 → 引爆 SA/SE 法则 → 1 秒后自视界另一侧流星弹弓喷出归位）。 */
   private void stepSwallowOrEject(
      TerminusShardField field,
      TerminusShardField.Shard s,
      float dt,
      float cx,
      float cy,
      float R,
      float panelOp,
      TerminusTooltipFeedbackSink sink
   ) {
      s.swallowTimer += dt;

      if (s.swallowPhase == TerminusShardField.SwallowPhase.SWALLOWED) {
         // 0.00s ~ 0.34s：意大利面化螺旋急剧吸入奇点
         if (s.swallowTimer < SWALLOW_SPIRAL_SEC) {
            float u = Mth.clamp(s.swallowTimer / SWALLOW_SPIRAL_SEC, 0.0F, 1.0F);
            float easeIn = u * u * u;
            float rNow = s.swallowStartR * (1.0F - easeIn);
            float angNow = s.swallowStartAng + u * u * 3.1F;
            s.freeOffX = Mth.cos(angNow) * rNow;
            s.freeOffY = Mth.sin(angNow) * rNow;
            s.curX = cx + s.freeOffX;
            s.curY = cy + s.freeOffY;
            s.stretchDirAng = angNow + (float)Math.PI;
            s.curStretchX = 1.0F + u * 1.95F;
            s.curStretchY = Math.max(0.16F, 1.0F - u * 0.84F);
            s.curRotRad = s.freeRotRad + u * 4.2F;
            s.curScale = Mth.lerp(easeIn, 1.0F, 0.14F);
            s.shardAlpha = (1.0F - TerminusShardField.smoothstep(0.68F, 1.0F, u)) * panelOp;
            s.textAlpha = (1.0F - TerminusShardField.smoothstep(0.05F, 0.45F, u)) * s.shardAlpha;
            s.highlightEnergy = 1.0F;
            s.effectiveFront = true;

            // 吸入高速流星尾
            s.meteorIntensity = 0.88F * (1.0F - easeIn * 0.4F);
            s.trailCount = TerminusShardField.TRAIL_SAMPLES;
            for (int k = 0; k < TerminusShardField.TRAIL_SAMPLES; k++) {
               float f = (float)k / (TerminusShardField.TRAIL_SAMPLES - 1);
               float pastU = Math.max(0.0F, u - f * 0.28F);
               float pastR = s.swallowStartR * (1.0F - pastU * pastU * pastU);
               float pastAng = s.swallowStartAng + pastU * pastU * 3.1F;
               s.trailX[k] = cx + Mth.cos(pastAng) * pastR;
               s.trailY[k] = cy + Mth.sin(pastAng) * pastR;
            }
         } else {
            // 吞入奇点核心爆发瞬间：仅触发一次！命中 SA/SE 引爆法则；命中终章诗句则静默屏息、收掉强闪与密集星火！
            if (!s.swallowTriggeredLaw) {
               s.swallowTriggeredLaw = true;
               if (s.isFinalVerse()) {
                  TerminusPoemDirector.INSTANCE.onFinalVerseSwallowed();
                  this.spawnImpactRing(cx, cy, R * 0.62F, R * 0.14F, TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, 0.42F, 0.56F);
                  sink.onShardSwallowed(s, false);
               } else {
                  boolean isLawShard = (s.role == TerminusShardField.CoreRole.SA || s.role == TerminusShardField.CoreRole.SE)
                     && s.lawType != TerminusTooltipShowcaseController.LawType.NONE;
                  this.spawnImpactRing(cx, cy, R * 0.36F, R * 1.18F, s.tintCode, 1.0F, 0.46F);
                  this.spawnRadialBurstSparks(cx, cy, R * 0.42F, s.tintCode, isLawShard ? 28 : 18);
                  sink.onShardSwallowed(s, isLawShard);
               }
            }
            s.curX = cx;
            s.curY = cy;
            s.shardAlpha = 0.0F;
            s.textAlpha = 0.0F;
            s.trailCount = 0;
            s.meteorIntensity = 0.0F;
         }

         // 满 1.02 秒：准备自黑洞对侧沿弹弓轨流星吐出！
         if (s.swallowTimer >= SWALLOW_HIDDEN_END_SEC) {
            s.swallowPhase = TerminusShardField.SwallowPhase.EJECTING;
            s.swallowTimer = 0.0F;
            float ejectAng = s.swallowStartAng + (float)Math.PI + (nextRand01() - 0.5F) * 0.65F;
            float dx = Mth.cos(ejectAng);
            float dy = Mth.sin(ejectAng);
            float tx = -dy;
            float ty = dx;

            // 计算安全的对侧落点（核心尽量回安全环带/原锚位，确保在屏幕内且绝不落回视界里）
            float targetOffX;
            float targetOffY;
            if (s.kind == TerminusShardField.ShardKind.CORE) {
               targetOffX = s.homeOffX;
               targetOffY = s.homeOffY;
            } else {
               float targetR = R * 1.24F;
               targetOffX = dx * targetR;
               targetOffY = dy * targetR * 0.86F;
            }
            float marginX = s.boxW * 0.54F + SCREEN_WALL_MARGIN;
            float marginY = s.boxH * 0.58F + SCREEN_WALL_MARGIN;
            targetOffX = Mth.clamp(cx + targetOffX, marginX, Math.max(marginX, field.screenWidth() - marginX)) - cx;
            targetOffY = Mth.clamp(cy + targetOffY, marginY, Math.max(marginY, field.screenHeight() - marginY)) - cy;

            s.ejectP0X = dx * (R * 0.28F);
            s.ejectP0Y = dy * (R * 0.28F);
            s.ejectP1X = dx * (R * 1.92F);
            s.ejectP1Y = dy * (R * 1.92F);
            float swing = (nextRand01() > 0.5F ? 1.0F : -1.0F) * (R * 0.72F);
            s.ejectP2X = (s.ejectP1X + targetOffX) * 0.5F + tx * swing;
            s.ejectP2Y = (s.ejectP1Y + targetOffY) * 0.5F + ty * swing;
            s.ejectTargetX = targetOffX;
            s.ejectTargetY = targetOffY;

            if (s.isFinalVerse()) {
               TerminusPoemDirector.INSTANCE.onFinalVerseEjectStarted();
               this.spawnImpactRing(cx + s.ejectP0X, cy + s.ejectP0Y, 6.0F, R * 0.48F, TerminusPoemDirector.FINAL_VERSE_TINT_MUTATED, 0.45F, 0.48F);
               sink.onShardEjected(s);
            } else {
               this.spawnImpactRing(cx + s.ejectP0X, cy + s.ejectP0Y, 8.0F, R * 0.78F, s.tintCode, 0.92F, 0.38F);
               this.spawnCollisionSparks(cx + s.ejectP0X, cy + s.ejectP0Y, dx, dy, 1.0F, s.tintCode, 16, true);
               sink.onShardEjected(s);
            }
         }
         return;
      }

      // EJECTING：普通碎镜 0.78s 炽白弹弓吐出；终章诗句 1.06s 从容滑出并同步推进金银刃线蚀刻改字！
      float ejectDur = s.isFinalVerse() ? FINAL_VERSE_EJECT_FLIGHT_SEC : EJECT_FLIGHT_SEC;
      float u = Mth.clamp(s.swallowTimer / ejectDur, 0.0F, 1.0F);
      if (s.isFinalVerse()) {
         TerminusPoemDirector.INSTANCE.advanceEjectEtchSweep(u, s);
      }
      float inv = 1.0F - u;
      float bT = 1.0F - inv * inv * inv * (1.0F + 0.28F * u);
      float ox = evalCubic(s.ejectP0X, s.ejectP1X, s.ejectP2X, s.ejectTargetX, bT);
      float oy = evalCubic(s.ejectP0Y, s.ejectP1Y, s.ejectP2Y, s.ejectTargetY, bT);
      s.freeOffX = ox;
      s.freeOffY = oy;
      s.curX = cx + ox;
      s.curY = cy + oy;

      float spinRemain = 1.0F - TerminusShardField.smoothstep(0.0F, 0.90F, u);
      float spinTurns = s.isFinalVerse() ? 2.2F : 5.2F;
      s.curRotRad = s.restTiltRad + spinRemain * spinRemain * spinTurns;
      s.freeRotRad = s.restTiltRad;
      s.curStretchX = Mth.lerp(TerminusShardField.smoothstep(0.0F, 0.45F, u), s.isFinalVerse() ? 1.26F : 1.48F, 1.0F);
      s.curStretchY = Mth.lerp(TerminusShardField.smoothstep(0.0F, 0.45F, u), s.isFinalVerse() ? 0.84F : 0.72F, 1.0F);
      s.curScale = 0.24F + 0.76F * TerminusShardField.smoothstep(0.0F, 0.65F, u);
      s.shardAlpha = TerminusShardField.smoothstep(0.0F, 0.12F, u) * panelOp;
      // 终章碎镜提前清晰显出字面，让玩家清楚目睹金银刃线扫过「执此刃者」改写成「无需胜利」的完整瞬间！
      float textReveal = s.isFinalVerse()
         ? TerminusShardField.smoothstep(0.18F, 0.42F, u)
         : TerminusShardField.smoothstep(0.55F, 0.92F, u);
      s.textAlpha = s.shardAlpha * textReveal;
      s.highlightEnergy = Mth.clamp((1.0F - u) * (s.isFinalVerse() ? 0.75F : 1.15F), 0.0F, 1.0F);
      s.effectiveFront = true;

      float tailFade = TerminusShardField.smoothstep(0.02F, 0.10F, u) * (1.0F - TerminusShardField.smoothstep(0.68F, 0.99F, u));
      if (tailFade > 0.02F) {
         s.meteorIntensity = s.isFinalVerse() ? (tailFade * 0.58F) : tailFade;
         s.trailCount = TerminusShardField.TRAIL_SAMPLES;
         for (int k = 0; k < TerminusShardField.TRAIL_SAMPLES; k++) {
            float f = (float)k / (TerminusShardField.TRAIL_SAMPLES - 1);
            float su = Math.max(0.0F, u - f * 0.22F);
            float si = 1.0F - su;
            float sbt = 1.0F - si * si * si * (1.0F + 0.28F * su);
            s.trailX[k] = cx + evalCubic(s.ejectP0X, s.ejectP1X, s.ejectP2X, s.ejectTargetX, sbt);
            s.trailY[k] = cy + evalCubic(s.ejectP0Y, s.ejectP1Y, s.ejectP2Y, s.ejectTargetY, sbt);
         }
      }

      if (u >= 0.999F) {
         if (s.isFinalVerse()) {
            TerminusPoemDirector.INSTANCE.finalizePendingMutationIfNeeded();
            TerminusPoemDirector.INSTANCE.applyCurrentFinalVerseText(s);
         }
         if (s.kind == TerminusShardField.ShardKind.LORE) {
            // 同步更新 LORE 轨角与半径，令吐出归位接管星轨时零瞬移
            s.orbitAngle = (float)Math.atan2(s.ejectTargetY / 0.86F, s.ejectTargetX / 1.12F);
         }
         s.swallowPhase = TerminusShardField.SwallowPhase.NORMAL;
         s.tidalIntensity = 0.0F;
         s.curStretchX = 1.0F;
         s.curStretchY = 1.0F;
         s.freeMode = false; // 吐出归位后自然回到整洁星轨，等待下次交互
         s.velX = 0.0F;
         s.velY = 0.0F;
         s.angVel = 0.0F;
      }
   }

   /** 步进一键「引力重聚复原」（螺旋拉回星轨并带清雅流星光丝）。 */
   private void stepReassemble(
      TerminusShardField.Shard s,
      float dt,
      float cx,
      float cy,
      float R,
      float panelOp
   ) {
      s.reassembleT = Math.min(1.0F, s.reassembleT + dt / 0.68F);
      float u = s.reassembleT;
      float ease = 1.0F - (1.0F - u) * (1.0F - u) * (1.0F - u);
      float targetOffX = s.kind == TerminusShardField.ShardKind.CORE ? s.homeOffX : (Mth.cos(s.orbitAngle) * s.orbitRadius);
      float targetOffY = s.kind == TerminusShardField.ShardKind.CORE ? s.homeOffY : (Mth.sin(s.orbitAngle) * s.orbitRadius * 0.86F);

      // 旋涡弧度偏移（中段略微绕黑洞弯折再丝滑归位）
      float swirlAmp = Mth.sin(u * (float)Math.PI) * 0.36F;
      float lx = Mth.lerp(ease, s.reassembleStartX, targetOffX);
      float ly = Mth.lerp(ease, s.reassembleStartY, targetOffY);
      float cs = Mth.cos(swirlAmp);
      float sn = Mth.sin(swirlAmp);
      float ox = lx * cs - ly * sn;
      float oy = lx * sn + ly * cs;

      s.freeOffX = ox;
      s.freeOffY = oy;
      s.curX = cx + ox;
      s.curY = cy + oy;
      float diffRot = TerminusShardField.wrapAngleRad(s.restTiltRad - s.reassembleStartRot);
      s.curRotRad = s.reassembleStartRot + diffRot * ease;
      s.highlightEnergy = Math.max(s.highlightEnergy, Mth.sin(u * (float)Math.PI) * 0.72F);

      float glow = Mth.sin(u * (float)Math.PI) * 0.65F * panelOp;
      if (glow > 0.03F) {
         s.meteorIntensity = glow;
         s.trailCount = TerminusShardField.TRAIL_SAMPLES;
         for (int k = 0; k < TerminusShardField.TRAIL_SAMPLES; k++) {
            float f = (float)k / (TerminusShardField.TRAIL_SAMPLES - 1);
            float pu = Math.max(0.0F, u - f * 0.16F);
            float pe = 1.0F - (1.0F - pu) * (1.0F - pu) * (1.0F - pu);
            float pSwirl = Mth.sin(pu * (float)Math.PI) * 0.36F;
            float plx = Mth.lerp(pe, s.reassembleStartX, targetOffX);
            float ply = Mth.lerp(pe, s.reassembleStartY, targetOffY);
            float pcs = Mth.cos(pSwirl);
            float psn = Mth.sin(pSwirl);
            s.trailX[k] = cx + (plx * pcs - ply * psn);
            s.trailY[k] = cy + (plx * psn + ply * pcs);
         }
      }

      if (u >= 0.999F) {
         s.reassembling = false;
         s.freeMode = false;
         s.velX = 0.0F;
         s.velY = 0.0F;
         s.angVel = 0.0F;
         s.freeRotRad = s.restTiltRad;
      }
   }

   /** 屏幕四边弹性软墙反弹（防止碎片甩出屏幕找不回来）。 */
   private void resolveScreenWallBounce(TerminusShardField.Shard s, float cx, float cy, float sw, float sh) {
      float padX = s.boxW * 0.50F + SCREEN_WALL_MARGIN;
      float padY = s.boxH * 0.52F + SCREEN_WALL_MARGIN;
      float wx = cx + s.freeOffX;
      float wy = cy + s.freeOffY;
      boolean hit = false;
      float nx = 0.0F, ny = 0.0F;
      float hitSpeed = 0.0F;

      if (wx < padX) {
         wx = padX;
         if (s.velX < 0.0F) {
            hitSpeed = Math.abs(s.velX);
            s.velX = -s.velX * 0.55F;
            nx = 1.0F; hit = true;
         }
      } else if (wx > sw - padX) {
         wx = sw - padX;
         if (s.velX > 0.0F) {
            hitSpeed = Math.abs(s.velX);
            s.velX = -s.velX * 0.55F;
            nx = -1.0F; hit = true;
         }
      }
      if (wy < padY) {
         wy = padY;
         if (s.velY < 0.0F) {
            hitSpeed = Math.max(hitSpeed, Math.abs(s.velY));
            s.velY = -s.velY * 0.55F;
            ny = 1.0F; hit = true;
         }
      } else if (wy > sh - padY) {
         wy = sh - padY;
         if (s.velY > 0.0F) {
            hitSpeed = Math.max(hitSpeed, Math.abs(s.velY));
            s.velY = -s.velY * 0.55F;
            ny = -1.0F; hit = true;
         }
      }
      s.freeOffX = wx - cx;
      s.freeOffY = wy - cy;
      if (hit && hitSpeed > 85.0F) {
         float str = Mth.clamp(hitSpeed / 420.0F, 0.15F, 0.85F);
         s.impactFlash = Math.max(s.impactFlash, str * 0.65F);
         this.spawnCollisionSparks(wx - nx * (s.boxW * 0.45F), wy - ny * (s.boxH * 0.45F), nx, ny, str, s.tintCode, 5, true);
      }
   }

   /** 监测自由态/拖拽碎镜穿越 360° 星渊外环瞬间，激起局部电弧火星。 */
   private void trackOuterRingCrossing(
      TerminusShardField field,
      TerminusShardField.Shard s,
      TerminusStickyTooltipController.FrameInteraction inter,
      float speedNow,
      TerminusTooltipFeedbackSink sink
   ) {
      if (inter.ringAlphaScale() < 0.35F) {
         return;
      }
      float panelHw = field.clusterRadius() * 1.09F;
      float panelHh = field.clusterRadius() * 0.94F;
      float panelDiag = Mth.sqrt(panelHw * panelHw + panelHh * panelHh);
      float relX = s.curX - field.centerX();
      float relYGl = -(s.curY - field.centerY());
      float roll = 0.55F + Mth.sin(inter.orbitYawRad()) * 0.14F;
      float cosR = Mth.cos(roll);
      float sinR = Mth.sin(roll);
      float qx = cosR * relX - sinR * relYGl;
      float qy = sinR * relX + cosR * relYGl;
      float rx = panelDiag * 1.44F;
      float ry = panelHh * (0.60F + 0.14F * Math.abs(Mth.sin(inter.orbitPitchRad())));
      float er = Mth.sqrt((qx / Math.max(rx, 1.0F)) * (qx / Math.max(rx, 1.0F)) + (qy / Math.max(ry, 1.0F)) * (qy / Math.max(ry, 1.0F)));
      boolean insideNow = er < 1.0F;
      if (!s.ringSideInit) {
         s.ringSideInit = true;
         s.wasInsideRing = insideNow;
         return;
      }
      if (insideNow != s.wasInsideRing) {
         s.wasInsideRing = insideNow;
         if ((s.freeMode || s.dragged) && (s.dragged || speedNow > 120.0F) && s.ringSparkCooldown <= 0.0F) {
            s.ringSparkCooldown = 0.24F;
            float ringAng = (float)Math.atan2(qy / Math.max(ry, 1.0F), qx / Math.max(rx, 1.0F));
            s.impactFlash = Math.max(s.impactFlash, 0.72F);
            this.spawnCollisionSparks(s.curX, s.curY, Mth.cos(ringAng), -Mth.sin(ringAng), 0.75F, 0.08F, 7, true);
            this.spawnImpactRing(s.curX, s.curY, 4.0F, 22.0F, 0.08F, 0.62F, 0.26F);
            sink.onShardCrossedRing(s, ringAng, speedNow);
         }
      }
   }

   private void spawnCollisionSparks(float x, float y, float nx, float ny, float strength, float tintCode, int count, boolean front) {
      float baseAng = (float)Math.atan2(ny, nx);
      for (int i = 0; i < count; i++) {
         SparkParticle p = this.sparks[this.sparkCursor];
         this.sparkCursor = (this.sparkCursor + 1) % MAX_SPARKS;
         p.active = true;
         p.x = x + (nextRand01() - 0.5F) * 4.0F;
         p.y = y + (nextRand01() - 0.5F) * 4.0F;
         // 沿碰撞切线和法线双侧飞溅
         float spread = (nextRand01() - 0.5F) * 2.5F + ((i & 1) == 0 ? 0.0F : (float)Math.PI);
         float ang = baseAng + spread;
         float spd = (65.0F + nextRand01() * 210.0F) * (0.55F + strength * 0.75F);
         p.vx = Mth.cos(ang) * spd;
         p.vy = Mth.sin(ang) * spd;
         p.age = 0.0F;
         p.maxAge = 0.24F + nextRand01() * 0.28F;
         p.size = 1.4F + nextRand01() * 2.4F * (0.6F + strength * 0.5F);
         p.tintCode = nextRand01() > 0.35F ? tintCode : 0.96F;
         p.frontLayer = front;
      }
   }

   private void spawnRadialBurstSparks(float cx, float cy, float ringR, float tintCode, int count) {
      for (int i = 0; i < count; i++) {
         SparkParticle p = this.sparks[this.sparkCursor];
         this.sparkCursor = (this.sparkCursor + 1) % MAX_SPARKS;
         float ang = ((float)i / count) * Mth.TWO_PI + (nextRand01() - 0.5F) * 0.3F;
         p.active = true;
         p.x = cx + Mth.cos(ang) * ringR;
         p.y = cy + Mth.sin(ang) * ringR;
         float spd = 110.0F + nextRand01() * 260.0F;
         p.vx = Mth.cos(ang) * spd;
         p.vy = Mth.sin(ang) * spd;
         p.age = 0.0F;
         p.maxAge = 0.34F + nextRand01() * 0.32F;
         p.size = 2.0F + nextRand01() * 2.6F;
         p.tintCode = (i % 3 == 0) ? 0.96F : tintCode;
         p.frontLayer = true;
      }
   }

   private void spawnImpactRing(float x, float y, float startR, float endR, float tintCode, float intensity, float maxAge) {
      ImpactRing r = this.impactRings[this.ringCursor];
      this.ringCursor = (this.ringCursor + 1) % MAX_IMPACT_RINGS;
      r.active = true;
      r.x = x;
      r.y = y;
      r.age = 0.0F;
      r.maxAge = maxAge;
      r.startR = startR;
      r.endR = endR;
      r.tintCode = tintCode;
      r.intensity = intensity;
   }

   /** 仅推进背景火星粒子与扩散光环（供 E 键奇点全吸闭幕演出期间维持粒子燃尽）。 */
   public void stepParticlesOnly(float dt, float cx, float cy, float R) {
      this.stepParticles(dt, cx, cy, R);
   }

   /** T1.6-D 空间因果共振节点（断空×裂界交点或归墟回响逆向合缝处）爆发精致光环与星火。 */
   public void spawnCausalResonanceBurst(float guiX, float guiY, float tintCode, float ringEndR, int sparkCount) {
      this.spawnImpactRing(guiX, guiY, 6.0F, Math.max(24.0F, ringEndR), tintCode, 0.88F, 0.48F);
      this.spawnImpactRing(guiX, guiY, Math.max(12.0F, ringEndR * 0.45F), 4.0F, 0.96F, 0.52F, 0.34F);
      this.spawnRadialBurstSparks(guiX, guiY, 10.0F, tintCode, Math.max(6, Math.min(28, sparkCount)));
   }

   /** E 键奇点全吸完毕瞬间，在黑洞中心爆发收束冲击环与 32 颗星火。 */
   public void spawnSingularityCollapseBurst(float cx, float cy, float R) {
      this.spawnImpactRing(cx, cy, R * 0.92F, 4.0F, 0.08F, 1.0F, 0.42F);
      this.spawnImpactRing(cx, cy, R * 0.34F, R * 1.15F, 0.96F, 0.95F, 0.46F);
      this.spawnRadialBurstSparks(cx, cy, R * 0.28F, 0.08F, 32);
   }

   private void stepParticles(float dt, float cx, float cy, float R) {
      float damp = (float)Math.exp(-dt * 3.8);
      for (int i = 0; i < MAX_SPARKS; i++) {
         SparkParticle p = this.sparks[i];
         if (!p.active) {
            continue;
         }
         p.age += dt;
         if (p.age >= p.maxAge) {
            p.active = false;
            continue;
         }
         // 受到极其微妙的黑洞弯曲引力牵引
         float dx = cx - p.x;
         float dy = cy - p.y;
         float d = Math.max(24.0F, Mth.sqrt(dx * dx + dy * dy));
         float gPull = (R * 1.1F) / d * 42.0F;
         p.vx = (p.vx + (dx / d) * gPull * dt) * damp;
         p.vy = (p.vy + (dy / d) * gPull * dt) * damp;
         p.x += p.vx * dt;
         p.y += p.vy * dt;
      }
      for (int i = 0; i < MAX_IMPACT_RINGS; i++) {
         ImpactRing r = this.impactRings[i];
         if (!r.active) {
            continue;
         }
         r.age += dt;
         if (r.age >= r.maxAge) {
            r.active = false;
         }
      }
   }

   private static boolean isCollidable(TerminusShardField.Shard s) {
      return s.active && s.shardAlpha > 0.12F && s.curScale > 0.35F
         && !s.reassembling
         && s.swallowPhase != TerminusShardField.SwallowPhase.SWALLOWED
         && s.swallowPhase != TerminusShardField.SwallowPhase.EJECTING;
   }

   private static void wakeIntoFreeMode(TerminusShardField.Shard s, float cx, float cy) {
      s.freeMode = true;
      s.freeOffX = s.curX - cx;
      s.freeOffY = s.curY - cy;
      s.freeRotRad = s.curRotRad;
      s.velX = 0.0F;
      s.velY = 0.0F;
      s.angVel = 0.0F;
   }

   private static float evalCubic(float p0, float p1, float p2, float p3, float t) {
      float omt = 1.0F - t;
      float omt2 = omt * omt;
      float t2 = t * t;
      return omt2 * omt * p0 + 3.0F * omt2 * t * p1 + 3.0F * omt * t2 * p2 + t2 * t * p3;
   }

   private float nextRand01() {
      this.sparkRng += 0x9E3779B97F4A7C15L;
      long z = this.sparkRng;
      z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
      z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
      z = z ^ (z >>> 31);
      return ((z >>> 40) & 0xFFFFFFL) * (1.0F / 16777216.0F);
   }
}
