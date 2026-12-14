package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃·终焉 Tooltip 5.0 零 GC 万花筒立体碎镜星群状态容器与驱动中枢。
 * <p>
 * 架构职责拆分：
 * <ul>
 *   <li><b>动态 360° 碎裂求解</b>：委托 {@link TerminusFractureLayoutSolver} 基于会话级 {@code fractureSeed}
 *       生成全 360° 随机落位、5~7 边不规则水晶轮廓、{@code ±3° ~ ±6°} 自然倾角、物理质量及 24 轮防重叠/视界镂空/屏幕边界约束；</li>
 *   <li><b>2.5D 刚体碰撞与奇点吞噬</b>：为 M3/M4 预留完整零 GC 刚体速度、角速度、实体压按 3D 弹簧与黑洞吞噬状态字段；</li>
 *   <li><b>实时交互与分层驱动</b>：核心碎镜平时保持自然倾角、光标靠近自动扶正；中层铭文实现相互避让与屏幕边界保护彻底告别叠字裁切。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusShardField {
   public static final TerminusShardField INSTANCE = new TerminusShardField();

   public static final int MAX_CORE_SHARDS = 16;
   public static final int MAX_LORE_SHARDS = 32;
   public static final int MAX_MICRO_SHARDS = 260;
   public static final int MAX_TOTAL_SHARDS = MAX_CORE_SHARDS + MAX_LORE_SHARDS + MAX_MICRO_SHARDS;
   public static final int MAX_POLY_VERTS = 7;
   public static final int TRAIL_SAMPLES = 10;

   /** 局部针孔透视焦距（GUI 像素），顶面/厚度侧壁/悬浮文字统一使用同一焦距保证 100% 透视对齐。 */
   public static final float PERSPECTIVE_FOCAL_GUI = 360.0F;

   public enum ShardKind {
      CORE(0.0F),
      LORE(0.5F),
      MICRO(1.0F);

      public final float shaderCode;

      ShardKind(float shaderCode) {
         this.shaderCode = shaderCode;
      }
   }

   public enum CoreRole {
      NONE,
      TITLE,
      SA,
      AUTH_DMG,
      STAT_KILLS,
      STAT_SOULS,
      STAT_REFINE,
      SE
   }

   /** 黑洞事件视界潮汐吞噬状态机阶段（供 M4 使用）。 */
   public enum SwallowPhase {
      NORMAL,
      TIDAL_PULL,
      SWALLOWED,
      EJECTING
   }

   /** 核心碎镜构建载荷（由渲染器按真实刀体数据填充；落位由求解器按会话种子全 360° 动态生成）。 */
   public record CoreSpec(
      CoreRole role,
      String hitId,
      String badgeText,
      String primaryText,
      String secondaryText,
      float boxW,
      float boxH,
      float anchorOffX,
      float anchorOffY,
      float tintCode,
      boolean defaultFront,
      @Nullable ResourceLocation effectId,
      TerminusTooltipShowcaseController.LawType lawType,
      int seIndex
   ) {
   }

   /** 中层流动铭文分类（稳定结构标识，严禁依赖下标或汉字匹配）。 */
   public enum LoreCategory {
      POEM_VERSE,
      POEM_FINAL_VERSE,
      ENCHANT,
      ARCHIVE
   }

   /** 中层散花铭文碎镜载荷（前三句诗意短句 / 第 4 句终章孤片 / 附魔词条 / 蓝图删档符）。 */
   public record LoreSpec(
      String text,
      String altText,
      float boxW,
      float boxH,
      float tintCode,
      LoreCategory category,
      int poemLine,
      int poemClauseIndex,
      int poemClauseTotal
   ) {
      public boolean isEnchant() {
         return this.category == LoreCategory.ENCHANT;
      }
   }

   /** 预分配 0-GC 单片 3D 立体水晶碎镜对象。 */
   public static final class Shard {
      public boolean active;
      public ShardKind kind = ShardKind.MICRO;
      public CoreRole role = CoreRole.NONE;
      public int slotIndex;
      public int seIndex = -1;
      public String hitId = "";
      public String badgeText = "";
      public String primaryText = "";
      public String secondaryText = "";
      @Nullable public ResourceLocation effectId;
      public TerminusTooltipShowcaseController.LawType lawType = TerminusTooltipShowcaseController.LawType.NONE;

      // 凸多边形局部顶点（GUI 像素，最多 7 顶点，正向 CCW 围绕 (0,0)）
      public final float[] polyX = new float[MAX_POLY_VERTS];
      public final float[] polyY = new float[MAX_POLY_VERTS];
      public int vertexCount;
      public float inradiusGui;
      public float boundRadius;
      public float boxW;
      public float boxH;

      // 3D 水晶物理属性（厚度、片内折痕、自然碎裂倾角、质量与转动惯量）
      public float thicknessGui = 4.2F;
      public float facetAngleRad;
      public float facetOffsetNorm;
      public float restTiltRad;
      public float mass = 1.0F;
      public float invMass = 1.0F;
      public float inertia = 240.0F;
      public float invInertia = 1.0F / 240.0F;

      // 星轨与动画基准参数
      public float homeOffX;
      public float homeOffY;
      public float orbitRadius;
      public float orbitAngle;
      public float orbitSpeed;
      public float baseRotRad;
      public float deployDelay;
      public float deploySpan = 0.68F;
      public float burstDirAng;
      public float burstSpawnR;
      public float burstApexR;
      public float burstSwingDist;
      public float burstTumbleRad;
      public float kaleidoSeed;
      public float tintCode;
      public float floatPhase;
      public float floatAmp;
      public boolean defaultFront;
      public boolean isEnchantLore;
      public LoreCategory loreCategory = LoreCategory.ENCHANT;
      public int poemLine = -1;
      public int poemClauseIndex = -1;
      public int poemClauseTotal;

      // 诗句短弧联动排开插值态（0-GC，不破坏自由态 freeOffX/Y）
      public float poemArcWeight;
      public float poemArcTargetX;
      public float poemArcTargetY;
      public float poemArcCurX;
      public float poemArcCurY;
      public boolean poemArcPosInit;

      public boolean isPoemVerse() {
         return this.kind == ShardKind.LORE && this.loreCategory == LoreCategory.POEM_VERSE;
      }

      public boolean isFinalVerse() {
         return this.kind == ShardKind.LORE && this.loreCategory == LoreCategory.POEM_FINAL_VERSE;
      }

      public boolean isAnyPoem() {
         return this.isPoemVerse() || this.isFinalVerse();
      }

      // 每帧实时求解的 2.5D/3D 姿态与输出
      public float curX;
      public float curY;
      public float curRotRad;
      public float curScale = 1.0F;
      public float curStretchX = 1.0F;
      public float curStretchY = 1.0F;
      public float stretchDirAng;

      // 真 3D 实体压按欧拉角与 Z 轴悬浮弹簧（M2 核心：按哪侧哪侧下沉、对侧翘起）
      public float tiltX;
      public float tiltY;
      public float tiltVelX;
      public float tiltVelY;
      public float liftZ;
      public float liftZVel;

      // 实时计算后的 3D 表面法线（GL Y-up 约定，驱动双色温背光、镜面星火与柯西折射）
      public float nx;
      public float ny;
      public float nz = 1.0F;

      // 3D 透视投影后的顶面屏幕相对多边形（相对于 curX, curY，确保点击/碰撞与立体视觉 1:1 吻合）
      public final float[] projPolyX = new float[MAX_POLY_VERTS];
      public final float[] projPolyY = new float[MAX_POLY_VERTS];
      public boolean hasProjectedPoly;

      public float focusWeight;
      public float straightenWeight; // 光标靠近扶正权重（0=自然倾角, 1=0° 水平锐利阅读）
      public float highlightEnergy;
      public float shardAlpha;
      public float textAlpha;
      public float polarAngle;
      public boolean effectiveFront;
      public boolean linkedHighlight;

      // 2.5D 自由太空悬浮与刚体碰撞物理状态（M3 核心）
      public boolean freeMode;
      public float freeOffX;
      public float freeOffY;
      public float velX;
      public float velY;
      public float freeRotRad;
      public float angVel;
      public boolean dragged;
      public float grabLocalX;
      public float grabLocalY;
      public float impactFlash;
      public float ringSparkCooldown;
      public boolean ringSideInit;
      public boolean wasInsideRing;

      // 引力重聚复原状态（按 R / 双击黑洞空白区）
      public boolean reassembling;
      public float reassembleT;
      public float reassembleStartX;
      public float reassembleStartY;
      public float reassembleStartRot;

      // 黑洞事件视界潮汐吞噬状态机（M4 核心）
      public SwallowPhase swallowPhase = SwallowPhase.NORMAL;
      public float tidalIntensity;
      public float swallowTimer;
      public float swallowStartR;
      public float swallowStartAng;
      /** 吞噬前最后一段有效 GUI 投掷方向，屏幕 Y 轴向下。 */
      public float swallowDirX;
      public float swallowDirY;
      public float ejectP0X;
      public float ejectP0Y;
      public float ejectP1X;
      public float ejectP1Y;
      public float ejectP2X;
      public float ejectP2Y;
      public float ejectTargetX;
      public float ejectTargetY;
      public boolean swallowTriggeredLaw;

      // E 键奇点全吸闭幕演出缓存（记录触发刹那的真实屏幕极坐标，令 280+ 碎镜无缝螺旋吸入原点！）
      public float absorbStartR;
      public float absorbStartAng;
      public float absorbStartRot;
      public float absorbStartScale;
      public float absorbStartAlpha;
      public float absorbStartTextAlpha;
      public float absorbDelay;

      // 帧率无关解析流星光尾缓冲（0=碎镜当前头端 -> TRAIL_SAMPLES-1=尾尖）
      public final float[] trailX = new float[TRAIL_SAMPLES];
      public final float[] trailY = new float[TRAIL_SAMPLES];
      public int trailCount;
      public float meteorIntensity;

      // 局部弹簧/惯性扰动状态（光标引力拨动 & 外环脉冲多米诺）
      float cursorPushX;
      float cursorPushY;
      float cursorTiltX;
      float cursorTiltY;
      float pulseKick;
      float cometFlash;
      float loreRepelX;
      float loreRepelY;

      void resetTopologyFields() {
         this.vertexCount = 0;
         this.hasProjectedPoly = false;
         this.curStretchX = 1.0F;
         this.curStretchY = 1.0F;
         this.stretchDirAng = 0.0F;
         this.resetDynamicState();
      }

      void resetDynamicState() {
         this.cursorPushX = 0.0F;
         this.cursorPushY = 0.0F;
         this.cursorTiltX = 0.0F;
         this.cursorTiltY = 0.0F;
         this.pulseKick = 0.0F;
         this.cometFlash = 0.0F;
         this.loreRepelX = 0.0F;
         this.loreRepelY = 0.0F;
         this.focusWeight = 0.0F;
         this.straightenWeight = 0.0F;
         this.tiltX = 0.0F;
         this.tiltY = 0.0F;
         this.tiltVelX = 0.0F;
         this.tiltVelY = 0.0F;
         this.liftZ = 0.0F;
         this.liftZVel = 0.0F;
         this.trailCount = 0;
         this.meteorIntensity = 0.0F;
         this.textAlpha = 0.0F;
         this.freeMode = false;
         this.velX = 0.0F;
         this.velY = 0.0F;
         this.angVel = 0.0F;
         this.dragged = false;
         this.impactFlash = 0.0F;
         this.ringSparkCooldown = 0.0F;
         this.ringSideInit = false;
         this.reassembling = false;
         this.reassembleT = 0.0F;
         this.swallowPhase = SwallowPhase.NORMAL;
         this.tidalIntensity = 0.0F;
         this.swallowTimer = 0.0F;
         this.swallowDirX = 0.0F;
         this.swallowDirY = 0.0F;
         this.swallowTriggeredLaw = false;
         this.curStretchX = 1.0F;
         this.curStretchY = 1.0F;
         this.poemArcWeight = 0.0F;
         this.poemArcPosInit = false;
      }

      /**
       * 将局部 3D 点 {@code (lx, ly, lz)} 按当前碎镜的平面旋转、3D 实体压按倾角与 Z 轴悬浮高度做针孔透视投影，
       * 输出相对碎镜中心 {@code (curX, curY)} 的屏幕 GUI 偏移 {@code outXY[0], outXY[1]}。
       * <p>
       * 玻璃顶面、厚度侧壁挤出、文字视差与点击命中全部共用此函数，保证严格 1:1 几何吻合。
       */
      public void projectLocalPoint3D(float lx, float ly, float lz, float[] outXY) {
         float sx = lx * this.curScale;
         float sy = ly * this.curScale;
         float sz = lz * this.curScale;

         // 先应用黑洞潮汐意大利面化拉伸（常态 curStretchX/Y == 1.0 零开销）
         if (Math.abs(this.curStretchX - 1.0F) > 0.002F || Math.abs(this.curStretchY - 1.0F) > 0.002F) {
            float cs = Mth.cos(-this.stretchDirAng);
            float ss = Mth.sin(-this.stretchDirAng);
            float ax = sx * cs - sy * ss;
            float ay = sx * ss + sy * cs;
            ax *= this.curStretchX;
            ay *= this.curStretchY;
            sx = ax * cs + ay * ss;
            sy = -ax * ss + ay * cs;
         }

         float cosR = Mth.cos(this.curRotRad);
         float sinR = Mth.sin(this.curRotRad);
         float rx = sx * cosR - sy * sinR;
         float ry = sx * sinR + sy * cosR;

         // 绕 Y 轴偏航（tiltY > 0 -> 右侧下沉、左侧翘起）
         float cosY = Mth.cos(this.tiltY);
         float sinY = Mth.sin(this.tiltY);
         float x1 = rx * cosY + sz * sinY;
         float z1 = -rx * sinY + sz * cosY;

         // 绕 X 轴俯仰（tiltX < 0 -> 下侧下沉、上侧翘起）
         float cosX = Mth.cos(this.tiltX);
         float sinX = Mth.sin(this.tiltX);
         float y2 = ry * cosX - z1 * sinX;
         float z2 = ry * sinX + z1 * cosX;

         float zFinal = z2 + this.liftZ;
         float denom = Math.max(90.0F, PERSPECTIVE_FOCAL_GUI - zFinal);
         float persp = PERSPECTIVE_FOCAL_GUI / denom;
         outXY[0] = x1 * persp;
         outXY[1] = y2 * persp;
      }

      /** 刷新本帧 3D 透视投影后的屏幕多边形顶点缓存（0-GC）。 */
      public void refreshProjectedPolygon(float[] tmpXY) {
         int n = this.vertexCount;
         for (int i = 0; i < n; i++) {
            this.projectLocalPoint3D(this.polyX[i], this.polyY[i], 0.0F, tmpXY);
            this.projPolyX[i] = tmpXY[0];
            this.projPolyY[i] = tmpXY[1];
         }
         this.hasProjectedPoly = (n >= 3);
      }

      /** 精确点-凸多边形包含测试（优先使用实时 3D 透视投影后的屏幕多边形，视觉与点击 1:1 对齐）。 */
      public boolean containsGuiPoint(float mx, float my, float pad) {
         if (!this.active || this.shardAlpha <= 0.05F || this.curScale <= 0.25F || this.vertexCount < 3
            || this.swallowPhase == SwallowPhase.SWALLOWED || this.swallowPhase == SwallowPhase.EJECTING) {
            return false;
         }
         float dx = mx - this.curX;
         float dy = my - this.curY;
         float maxR = this.boundRadius * this.curScale * 1.18F + pad + 4.0F;
         if (dx * dx + dy * dy > maxR * maxR) {
            return false;
         }

         if (this.hasProjectedPoly) {
            int n = this.vertexCount;
            // 校验投影后多边形绕序方向
            float area2 = 0.0F;
            for (int i = 0; i < n; i++) {
               int j = (i + 1) % n;
               area2 += this.projPolyX[i] * this.projPolyY[j] - this.projPolyX[j] * this.projPolyY[i];
            }
            float sign = area2 >= 0.0F ? 1.0F : -1.0F;
            for (int i = 0; i < n; i++) {
               int j = (i + 1) % n;
               float ex = this.projPolyX[j] - this.projPolyX[i];
               float ey = this.projPolyY[j] - this.projPolyY[i];
               float eLen = Math.max(1.0E-4F, Mth.sqrt(ex * ex + ey * ey));
               float cross = (ex * (dy - this.projPolyY[i]) - ey * (dx - this.projPolyX[i])) * sign;
               if (cross < -pad * eLen) {
                  return false;
               }
            }
            return true;
         }

         // 回退至局部逆旋转检测
         float cosR = Mth.cos(-this.curRotRad);
         float sinR = Mth.sin(-this.curRotRad);
         float invS = 1.0F / Math.max(this.curScale, 0.25F);
         float lx = (dx * cosR - dy * sinR) * invS;
         float ly = (dx * sinR + dy * cosR) * invS;
         for (int i = 0; i < this.vertexCount; i++) {
            int j = (i + 1) % this.vertexCount;
            float ex = this.polyX[j] - this.polyX[i];
            float ey = this.polyY[j] - this.polyY[i];
            float eLen = Math.max(1.0E-4F, Mth.sqrt(ex * ex + ey * ey));
            float cross = ex * (ly - this.polyY[i]) - ey * (lx - this.polyX[i]);
            if (cross < -pad * eLen) {
               return false;
            }
         }
         return true;
      }
   }

   final Shard[] shards = new Shard[MAX_TOTAL_SHARDS];
   private final TerminusFractureLayoutSolver layoutSolver = new TerminusFractureLayoutSolver();
   final TerminusShardPhysics physics = new TerminusShardPhysics();
   private final TerminusShardMotionUpdater motionUpdater = new TerminusShardMotionUpdater();
   private final TerminusShardSpringSolver springSolver = new TerminusShardSpringSolver();
   private final int[] countScratch = new int[3];
   private float lastTimeSec;
   final boolean[] hoveredCoreFlags = new boolean[MAX_TOTAL_SHARDS];
   final float[] localUFlags = new float[MAX_TOTAL_SHARDS];
   final float[] burstRotFlags = new float[MAX_TOTAL_SHARDS];
   final float[] meteorGlowFlags = new float[MAX_TOTAL_SHARDS];

   int coreCount;
   int loreCount;
   int microCount;
   int activeCount;

   float lastCenterX;
   float lastCenterY;
   float lastRadius = 128.0F;
   int lastScreenW = 640;
   int lastScreenH = 360;
   private int fractureSeed = 0x517CC1B7;
   private int lastAppliedSeed = Integer.MIN_VALUE;
   private int lastLayoutHash = Integer.MIN_VALUE;
   private int lastQualityMicroTarget = -1;
   private float prevClockSec = -1.0F;
   float prevChargeProgress = -1.0F;

   @Nullable Shard focusedLoreShard;
   @Nullable Shard draggedShard;
   @Nullable Shard finalVerseShard;

   // T1.6-C：前三句同句诗句短弧顺序排开状态（0-GC）
   int activePoemLine = -1;
   int debugPoemLineOverride = -1;
   float activePoemAnchorX;
   float activePoemAnchorY;
   float activePoemHoldSec;
   float activePoemPresence;
   final Shard[] activePoemLineShards = new Shard[4];
   int activePoemLineCount;
   final float[] poemArcOutX = new float[4];
   final float[] poemArcOutY = new float[4];

   private TerminusShardField() {
      for (int i = 0; i < MAX_TOTAL_SHARDS; i++) {
         this.shards[i] = new Shard();
         this.shards[i].slotIndex = i;
      }
      this.fractureSeed = this.layoutSolver.nextFractureSeed();
   }

   public int activeCount() {
      return this.activeCount;
   }

   public int coreCount() {
      return this.coreCount;
   }

   public int loreCount() {
      return this.loreCount;
   }

   public int microCount() {
      return this.microCount;
   }

   public Shard shardAt(int idx) {
      return this.shards[idx];
   }

   @Nullable
   public Shard focusedLoreShard() {
      return this.focusedLoreShard;
   }

   @Nullable
   public Shard draggedShard() {
      return this.draggedShard;
   }

   @Nullable
   public Shard finalVerseShard() {
      return this.finalVerseShard;
   }

   public int activePoemLine() {
      return this.activePoemLine;
   }

   public int activePoemLineCount() {
      return this.activePoemLineCount;
   }

   @Nullable
   public Shard activePoemLineShard(int index) {
      return (index >= 0 && index < this.activePoemLineCount) ? this.activePoemLineShards[index] : null;
   }

   public float activePoemPresence() {
      return this.activePoemPresence;
   }

   /** 调试预览覆盖：固定展开指定诗行（0..2），传 -1 解除覆盖。 */
   public void setDebugPoemLineOverride(int poemLine) {
      this.debugPoemLineOverride = poemLine;
   }

   public void setDraggedShard(@Nullable Shard shard) {
      this.draggedShard = shard;
   }

   public float centerX() {
      return this.lastCenterX;
   }

   public float centerY() {
      return this.lastCenterY;
   }

   public float clusterRadius() {
      return this.lastRadius;
   }

   public int screenWidth() {
      return this.lastScreenW;
   }

   public int screenHeight() {
      return this.lastScreenH;
   }

   public int fractureSeed() {
      return this.fractureSeed;
   }

   public float lastTimeSec() {
      return this.lastTimeSec;
   }

   public TerminusShardPhysics physics() {
      return this.physics;
   }

   public void beginDragShard(Shard shard, float mouseGuiX, float mouseGuiY, TerminusTooltipFeedbackSink sink) {
      this.physics.beginDrag(this, shard, mouseGuiX, mouseGuiY, sink);
   }

   public void updateDragShardCursor(float mouseGuiX, float mouseGuiY) {
      this.physics.updateDragCursor(mouseGuiX, mouseGuiY);
   }

   public void endDragShard(TerminusTooltipFeedbackSink sink) {
      this.physics.endDrag(this, sink);
   }

   public void triggerReassembleAll(TerminusTooltipFeedbackSink sink) {
      this.physics.triggerReassembleAll(this, sink);
   }

   /**
    * 触发 E 键奇点全吸闭幕演出：快照此刻全部活跃碎镜（含自由悬浮态）的真实屏幕极坐标，
    * 供随后 0.74s 内 280+ 片碎镜同步化作漫天螺旋流星洪流涌入中央黑洞奇点！
    */
   public void beginSingularityAbsorbAll() {
      this.draggedShard = null;
      this.focusedLoreShard = null;
      this.activePoemLine = -1;
      this.activePoemLineCount = 0;
      this.activePoemHoldSec = 0.0F;
      this.activePoemPresence = 0.0F;
      this.physics.resetAll();
      float cx = this.lastCenterX;
      float cy = this.lastCenterY;
      for (int i = 0; i < this.activeCount; i++) {
         Shard s = this.shards[i];
         if (!s.active) {
            continue;
         }
         s.dragged = false;
         s.reassembling = false;
         s.swallowPhase = SwallowPhase.NORMAL;
         float dx = s.curX - cx;
         float dy = s.curY - cy;
         s.absorbStartR = Math.max(4.0F, Mth.sqrt(dx * dx + dy * dy));
         s.absorbStartAng = (float)Math.atan2(dy, dx);
         s.absorbStartRot = s.curRotRad;
         // 提前按 E 时保留各片真实可见程度，避免未出生的碎镜和文字闪现。
         s.absorbStartScale = s.curScale;
         s.absorbStartAlpha = s.shardAlpha;
         s.absorbStartTextAlpha = s.textAlpha;
         // 错峰卷入：内圈与核心略先动身，外圈微镜紧随形成连绵螺旋星河洪流
         if (s.kind == ShardKind.CORE) {
            s.absorbDelay = s.kaleidoSeed * 0.14F;
         } else if (s.kind == ShardKind.LORE) {
            s.absorbDelay = 0.04F + s.kaleidoSeed * 0.16F;
         } else {
            s.absorbDelay = 0.06F + s.kaleidoSeed * 0.22F;
         }
      }
   }

   /** E 键奇点全吸完毕瞬间在黑洞中心爆发收束光环与奇点星火。 */
   public void triggerSingularityAbsorbCompleteBurst() {
      this.physics.spawnSingularityCollapseBurst(this.lastCenterX, this.lastCenterY, this.lastRadius);
   }

   /** 检查当前是否有正在拖拽、正在被黑洞吞噬、刚被甩飞或正在执行归墟倒放的碎镜（用于动态粘滞防误解锁）。 */
   public boolean hasActivePhysicsInteraction() {
      if (this.draggedShard != null || TerminusCausalHistory.INSTANCE.isRewinding()) {
         return true;
      }
      int limit = this.coreCount + this.loreCount;
      for (int i = 0; i < limit; i++) {
         Shard s = this.shards[i];
         if (!s.active) {
            continue;
         }
         if (s.dragged || s.reassembling
            || s.swallowPhase == SwallowPhase.SWALLOWED
            || s.swallowPhase == SwallowPhase.EJECTING) {
            return true;
         }
      }
      return false;
   }

   /** 检测光标是否落在任意一片当前动态碎镜（含拖到远处自由悬浮的碎镜）的扩展安全范围内。 */
   public boolean containsAnyInteractiveShard(float mx, float my, float pad) {
      return this.findInteractiveShardAt(mx, my, pad) != null;
   }

   /** 开启新一次 Tooltip 碎裂会话：刷新随机种子，使下次展示获得完全不同的 360° 玻璃碎裂布局与轮廓！ */
   public void rollNewFractureSession() {
      this.fractureSeed = this.layoutSolver.nextFractureSeed();
      this.draggedShard = null;
      this.activePoemLine = -1;
      this.activePoemLineCount = 0;
      this.activePoemHoldSec = 0.0F;
      this.activePoemPresence = 0.0F;
      this.physics.resetAll();
      TerminusPoemDirector.INSTANCE.resetSession();
      TerminusCausalField.INSTANCE.resetSessionImmediate();
      TerminusCausalHistory.INSTANCE.clear();
   }

   /** 指定确定性种子（供离屏对比审片或固定调试复现使用）。 */
   public void setFractureSeedForDebug(int seed) {
      this.fractureSeed = seed == 0 ? 1 : seed;
   }

   public void resetDynamics() {
      this.prevClockSec = -1.0F;
      this.prevChargeProgress = -1.0F;
      this.focusedLoreShard = null;
      this.draggedShard = null;
      this.activePoemLine = -1;
      this.activePoemLineCount = 0;
      this.activePoemHoldSec = 0.0F;
      this.activePoemPresence = 0.0F;
      this.physics.resetAll();
      TerminusCausalHistory.INSTANCE.clear();
      for (int i = 0; i < MAX_TOTAL_SHARDS; i++) {
         this.shards[i].resetDynamicState();
      }
   }

   /** 检测屏幕坐标是否落在任意一片当前可见的核心/铭文碎镜上（按前层优先返回最顶层命中碎镜）。 */
   @Nullable
   public Shard findInteractiveShardAt(float mx, float my, float pad) {
      int limit = this.coreCount + this.loreCount;
      // 第一轮：前夹层优先（CORE 优于 LORE）
      for (int i = this.coreCount - 1; i >= 0; i--) {
         Shard s = this.shards[i];
         if (s.active && s.effectiveFront && s.containsGuiPoint(mx, my, pad)) {
            return s;
         }
      }
      for (int i = limit - 1; i >= this.coreCount; i--) {
         Shard s = this.shards[i];
         if (s.active && s.effectiveFront && s.containsGuiPoint(mx, my, pad)) {
            return s;
         }
      }
      // 第二轮：后夹层（CORE 优于 LORE）
      for (int i = this.coreCount - 1; i >= 0; i--) {
         Shard s = this.shards[i];
         if (s.active && !s.effectiveFront && s.containsGuiPoint(mx, my, pad)) {
            return s;
         }
      }
      for (int i = limit - 1; i >= this.coreCount; i--) {
         Shard s = this.shards[i];
         if (s.active && !s.effectiveFront && s.containsGuiPoint(mx, my, pad)) {
            return s;
         }
      }
      return null;
   }

   /** 兼容重载（供未传屏幕尺寸的旧调用方使用）。 */
   public void update(
      float centerX,
      float centerY,
      float clusterRadius,
      int layoutHash,
      List<CoreSpec> coreSpecs,
      List<LoreSpec> loreSpecs,
      float mouseGuiX,
      float mouseGuiY,
      float timeSec,
      TerminusStickyTooltipController.FrameInteraction inter
   ) {
      this.update(centerX, centerY, clusterRadius, Math.max(480, Math.round(centerX * 2.0F)), Math.max(270, Math.round(centerY * 2.0F)),
         layoutHash, coreSpecs, loreSpecs, mouseGuiX, mouseGuiY, timeSec, inter);
   }

   public void update(
      float centerX,
      float centerY,
      float clusterRadius,
      int screenW,
      int screenH,
      int layoutHash,
      List<CoreSpec> coreSpecs,
      List<LoreSpec> loreSpecs,
      float mouseGuiX,
      float mouseGuiY,
      float timeSec,
      TerminusStickyTooltipController.FrameInteraction inter
   ) {
      this.update(centerX, centerY, clusterRadius, screenW, screenH, layoutHash, coreSpecs, loreSpecs,
         mouseGuiX, mouseGuiY, timeSec, inter, TerminusTooltipFeedbackSink.NOOP);
   }

   /**
    * 每帧更新整片万花筒立体碎镜星群：
    * 1) 动态 360° 布局与自然倾角扶正；
    * 2) 2.5D 自由太空悬浮、SAT 刚体碰撞、破冰尾波与黑洞事件视界潮汐吞噬；
    * 3) 3D 实体压按二阶弹簧、法线求解与透视投影命中缓存刷新。
    */
   public void update(
      float centerX,
      float centerY,
      float clusterRadius,
      int screenW,
      int screenH,
      int layoutHash,
      List<CoreSpec> coreSpecs,
      List<LoreSpec> loreSpecs,
      float mouseGuiX,
      float mouseGuiY,
      float timeSec,
      TerminusStickyTooltipController.FrameInteraction inter,
      TerminusTooltipFeedbackSink sink
   ) {
      this.lastCenterX = centerX;
      this.lastCenterY = centerY;
      this.lastRadius = Math.max(96.0F, clusterRadius);
      this.lastScreenW = Math.max(240, screenW);
      this.lastScreenH = Math.max(180, screenH);
      this.lastTimeSec = timeSec;

      int targetMicro = resolveMicroShardBudget();
      if (layoutHash != this.lastLayoutHash
         || this.fractureSeed != this.lastAppliedSeed
         || targetMicro != this.lastQualityMicroTarget) {
         // 布局重建会重置所有碎镜的吞噬状态：先把途中未走完的改字结算掉，并清空历史轨防槽位错配
         TerminusPoemDirector.INSTANCE.finalizePendingMutationIfNeeded();
         TerminusCausalHistory.INSTANCE.clear();
         this.activeCount = this.layoutSolver.rebuildAll(
            this.shards,
            this.lastCenterX,
            this.lastCenterY,
            this.lastRadius,
            this.lastScreenW,
            this.lastScreenH,
            this.fractureSeed,
            coreSpecs,
            loreSpecs,
            targetMicro,
            this.countScratch
         );
         this.coreCount = this.countScratch[0];
         this.loreCount = this.countScratch[1];
         this.microCount = this.countScratch[2];
         this.lastLayoutHash = layoutHash;
         this.lastAppliedSeed = this.fractureSeed;
         this.lastQualityMicroTarget = targetMicro;
         this.focusedLoreShard = null;
         this.draggedShard = null;
         this.finalVerseShard = null;
         this.activePoemLine = -1;
         this.activePoemLineCount = 0;
         this.activePoemHoldSec = 0.0F;
         this.activePoemPresence = 0.0F;
         for (int li = this.coreCount; li < this.coreCount + this.loreCount; li++) {
            Shard ls = this.shards[li];
            if (ls.active && ls.isFinalVerse()) {
               this.finalVerseShard = ls;
               TerminusPoemDirector.INSTANCE.applyCurrentFinalVerseText(ls);
               break;
            }
         }
      }

      if (this.finalVerseShard != null && this.finalVerseShard.active) {
         TerminusPoemDirector.INSTANCE.applyCurrentFinalVerseText(this.finalVerseShard);
      }

      float dt = this.prevClockSec < 0.0F ? (1.0F / 60.0F) : Mth.clamp(timeSec - this.prevClockSec, 0.001F, 0.05F);
      this.prevClockSec = timeSec;

      // E 键奇点全吸闭幕演出分支：0.00~0.74s 全元素螺旋吸入黑洞，随后坍缩成白点与细刃并落句！
      TerminusPoemDirector.ClosingSnapshot closing = inter.closing();
      if (closing.active() || inter.singularityDismissProgress() > 0.001F) {
         float absorbPhase = closing.active()
            ? closing.absorbPhase()
            : Mth.clamp(inter.singularityDismissProgress() / 0.50F, 0.0F, 1.0F);
         this.springSolver.stepAllShardsSingularityAbsorb(this, absorbPhase, centerX, centerY, dt);
         TerminusPoemDirector.INSTANCE.stepAmbient(dt, false);
         return;
      }

      boolean interactiveReady = this.motionUpdater.stepKinematicsAndPostPhysics(
         this, centerX, centerY, dt, timeSec, mouseGuiX, mouseGuiY, inter, sink
      );
      this.springSolver.solvePostPhysicsSpringsAndNormals(
         this, centerX, centerY, mouseGuiX, mouseGuiY, timeSec, dt, interactiveReady
      );
   }

   private static int resolveMicroShardBudget() {
      ModConfig.StellarisQualityPreset preset = EngineConfigSnapshot.current().qualityPreset();
      return switch (preset) {
         case ULTIMATE -> 260;
         case CINEMATIC -> 180;
         default -> 112;
      };
   }

   static float smoothstep(float edge0, float edge1, float x) {
      float t = Mth.clamp((x - edge0) / Math.max(edge1 - edge0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   static float fract(float value, float period) {
      float r = value % period;
      if (r < 0.0F) {
         r += period;
      }
      return r / period;
   }

   static float wrapAngleRad(float a) {
      float r = (a + (float)Math.PI) % Mth.TWO_PI;
      if (r < 0.0F) {
         r += Mth.TWO_PI;
      }
      return r - (float)Math.PI;
   }
}
