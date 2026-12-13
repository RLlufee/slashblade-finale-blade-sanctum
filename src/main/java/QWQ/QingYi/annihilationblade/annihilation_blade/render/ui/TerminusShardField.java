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

   private final Shard[] shards = new Shard[MAX_TOTAL_SHARDS];
   private final TerminusFractureLayoutSolver layoutSolver = new TerminusFractureLayoutSolver();
   private final TerminusShardPhysics physics = new TerminusShardPhysics();
   private final int[] countScratch = new int[3];
   private final float[] projScratch = new float[2];
   private final float[] causalMicroScratch = new float[4];
   private final float[] partitionScratch = new float[3];
   private float lastTimeSec;
   private final boolean[] hoveredCoreFlags = new boolean[MAX_TOTAL_SHARDS];
   private final float[] localUFlags = new float[MAX_TOTAL_SHARDS];
   private final float[] burstRotFlags = new float[MAX_TOTAL_SHARDS];
   private final float[] meteorGlowFlags = new float[MAX_TOTAL_SHARDS];

   private int coreCount;
   private int loreCount;
   private int microCount;
   private int activeCount;

   private float lastCenterX;
   private float lastCenterY;
   private float lastRadius = 128.0F;
   private int lastScreenW = 640;
   private int lastScreenH = 360;
   private int fractureSeed = 0x517CC1B7;
   private int lastAppliedSeed = Integer.MIN_VALUE;
   private int lastLayoutHash = Integer.MIN_VALUE;
   private int lastQualityMicroTarget = -1;
   private float prevClockSec = -1.0F;
   private float prevChargeProgress = -1.0F;

   @Nullable private Shard focusedLoreShard;
   @Nullable private Shard draggedShard;
   @Nullable private Shard finalVerseShard;

   // T1.6-C：前三句同句诗句短弧顺序排开状态（0-GC）
   private int activePoemLine = -1;
   private int debugPoemLineOverride = -1;
   private float activePoemAnchorX;
   private float activePoemAnchorY;
   private float activePoemHoldSec;
   private float activePoemPresence;
   private final Shard[] activePoemLineShards = new Shard[4];
   private int activePoemLineCount;
   private final float[] poemArcOutX = new float[4];
   private final float[] poemArcOutY = new float[4];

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
         this.stepAllShardsSingularityAbsorb(absorbPhase, centerX, centerY, dt);
         TerminusPoemDirector.INSTANCE.stepAmbient(dt, false);
         return;
      }

      float deploy = Mth.clamp(inter.shardDeployProgress(), 0.0F, 1.0F);
      float panelOp = Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F);
      float centrifugal = 1.0F - smoothstep(0.0F, 1.0F, panelOp);
      boolean pinned = inter.pinned();
      boolean interactiveReady = deploy > 0.45F && panelOp > 0.35F && !inter.pureGazeActive() && !inter.draggingOrbit();

      // 外环顺时针蓄力彗星头当前角度（与 ab_tooltip_blackhole.fsh 的 headAng = PI - pinProg * TAU 1:1 对应）
      float pinProg = Mth.clamp(inter.pinProgress(), 0.0F, 1.0F);
      float prevPin = this.prevChargeProgress < 0.0F ? pinProg : this.prevChargeProgress;
      this.prevChargeProgress = pinProg;
      float cometAngleGl = (float)Math.PI - pinProg * Mth.TWO_PI;

      // 单击外环双向对撞脉冲波前
      float pulseAge = Mth.clamp(inter.ringPulseAge(), 0.0F, 1.0F);
      float pulseOrig = inter.ringPulseOriginAng();
      boolean pulseRunning = pulseAge > 0.002F && pulseAge < 0.995F;
      float pulseTravel = pulseAge * (float)Math.PI;

      // 悬停核心碎镜与 6 SE 因果联动识别
      TerminusTooltipShowcaseController.ShowcaseState sc = inter.showcase();
      TerminusTooltipShowcaseController.HitEntry hoveredHit = pinned ? sc.hoveredEntry() : null;
      TerminusTooltipShowcaseController.LawType hoveredSeLaw =
         (hoveredHit != null && hoveredHit.kind() == TerminusTooltipShowcaseController.HitKind.SE)
            ? hoveredHit.lawType()
            : TerminusTooltipShowcaseController.LawType.NONE;
      boolean hasAnyCoreHover = hoveredHit != null
         && (hoveredHit.kind() == TerminusTooltipShowcaseController.HitKind.SE
            || hoveredHit.kind() == TerminusTooltipShowcaseController.HitKind.SA
            || hoveredHit.kind() == TerminusTooltipShowcaseController.HitKind.TAG
            || hoveredHit.kind() == TerminusTooltipShowcaseController.HitKind.STAT);

      // 判定中层流动铭文碎镜的「因果凝滞」与前三句诗句联动短弧排开（附 0.42s 阅读滞留宽限）
      int nearestLoreIdx = -1;
      float nearestLoreDistSq = 58.0F * 58.0F;
      boolean cursorOnActivePoemLine = false;
      if (this.debugPoemLineOverride >= 0 && this.debugPoemLineOverride < TerminusPoemDirector.DRIFTING_POEM_LINE_COUNT) {
         if (this.activePoemLine != this.debugPoemLineOverride) {
            this.activePoemLine = this.debugPoemLineOverride;
            this.activePoemAnchorX = centerX;
            this.activePoemAnchorY = centerY - this.lastRadius * 0.92F;
         }
         this.activePoemHoldSec = 0.50F;
         cursorOnActivePoemLine = true;
      } else if (interactiveReady && hoveredHit == null && this.draggedShard == null) {
         // 若当前已有展开的诗句短弧，先检测光标是否仍在该句任意分句的舒适阅读带上，防止横扫读字时突然散开
         if (this.activePoemLine >= 0 && this.activePoemLineCount > 0) {
            float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
            float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (int pi = 0; pi < this.activePoemLineCount; pi++) {
               Shard ps = this.activePoemLineShards[pi];
               if (ps == null || !ps.active || ps.swallowPhase != SwallowPhase.NORMAL) {
                  continue;
               }
               float hw = ps.boxW * 0.56F + 26.0F;
               float hh = ps.boxH * 0.65F + 24.0F;
               minX = Math.min(minX, ps.curX - hw);
               maxX = Math.max(maxX, ps.curX + hw);
               minY = Math.min(minY, ps.curY - hh);
               maxY = Math.max(maxY, ps.curY + hh);
               if (ps.containsGuiPoint(mouseGuiX, mouseGuiY, 24.0F)) {
                  cursorOnActivePoemLine = true;
               }
            }
            if (!cursorOnActivePoemLine && minX <= maxX
               && mouseGuiX >= minX && mouseGuiX <= maxX
               && mouseGuiY >= minY && mouseGuiY <= maxY) {
               cursorOnActivePoemLine = true;
            }
         }

         for (int i = this.coreCount; i < this.coreCount + this.loreCount; i++) {
            Shard s = this.shards[i];
            if (!s.active || s.shardAlpha < 0.15F || s.swallowPhase != SwallowPhase.NORMAL) {
               continue;
            }
            float dx = mouseGuiX - s.curX;
            float dy = mouseGuiY - s.curY;
            float d2 = dx * dx + dy * dy;
            boolean insidePad = s.containsGuiPoint(mouseGuiX, mouseGuiY, 12.0F);
            // 正在阅读已展开诗句时，仅在同句分句内找最近焦点，避免底层掠过的附魔词条抢走焦点
            if (cursorOnActivePoemLine && (!s.isPoemVerse() || s.poemLine != this.activePoemLine)) {
               continue;
            }
            if ((insidePad || d2 < nearestLoreDistSq) && d2 < nearestLoreDistSq + (insidePad ? 1200.0F : 0.0F)) {
               nearestLoreDistSq = d2;
               nearestLoreIdx = i;
            }
         }
      }
      this.focusedLoreShard = nearestLoreIdx >= 0 ? this.shards[nearestLoreIdx] : null;

      if (this.debugPoemLineOverride < 0) {
         if (!interactiveReady || hoveredHit != null || this.draggedShard != null) {
            this.activePoemHoldSec = Math.max(0.0F, this.activePoemHoldSec - dt * 2.5F);
            if (this.activePoemHoldSec <= 0.0F) {
               this.activePoemLine = -1;
            }
         } else if (cursorOnActivePoemLine) {
            this.activePoemHoldSec = 0.42F;
         } else if (this.focusedLoreShard != null && this.focusedLoreShard.isPoemVerse()) {
            int hitLine = this.focusedLoreShard.poemLine;
            if (hitLine != this.activePoemLine) {
               this.activePoemLine = hitLine;
               this.activePoemAnchorX = this.focusedLoreShard.curX;
               this.activePoemAnchorY = this.focusedLoreShard.curY;
            }
            this.activePoemHoldSec = 0.42F;
         } else if (this.focusedLoreShard != null && this.focusedLoreShard.isFinalVerse()) {
            this.activePoemLine = -1;
            this.activePoemHoldSec = 0.0F;
         } else {
            this.activePoemHoldSec = Math.max(0.0F, this.activePoemHoldSec - dt);
            if (this.activePoemHoldSec <= 0.0F) {
               this.activePoemLine = -1;
            }
         }
      }

      // 收集当前活跃诗行的全部分句并按 clauseIndex 升序求解阅读短弧坐标
      this.activePoemLineCount = 0;
      if (this.activePoemLine >= 0) {
         for (int i = this.coreCount; i < this.coreCount + this.loreCount; i++) {
            Shard s = this.shards[i];
            if (s.active && s.isPoemVerse() && s.poemLine == this.activePoemLine
               && this.activePoemLineCount < this.activePoemLineShards.length) {
               this.activePoemLineShards[this.activePoemLineCount++] = s;
            }
         }
         // 插入排序确保 100% 按 poemClauseIndex 升序（0 -> 1 -> 2）
         for (int a = 1; a < this.activePoemLineCount; a++) {
            Shard key = this.activePoemLineShards[a];
            int b = a - 1;
            while (b >= 0 && this.activePoemLineShards[b].poemClauseIndex > key.poemClauseIndex) {
               this.activePoemLineShards[b + 1] = this.activePoemLineShards[b];
               b--;
            }
            this.activePoemLineShards[b + 1] = key;
         }
         if (this.activePoemLineCount > 0) {
            TerminusPoemDirector.solvePoemReadingArc(
               this.activePoemLineShards, this.activePoemLineCount,
               this.activePoemAnchorX, this.activePoemAnchorY,
               centerX, centerY, this.lastRadius,
               this.lastScreenW, this.lastScreenH,
               this.poemArcOutX, this.poemArcOutY
            );
            for (int pi = 0; pi < this.activePoemLineCount; pi++) {
               Shard ps = this.activePoemLineShards[pi];
               ps.poemArcTargetX = this.poemArcOutX[pi];
               ps.poemArcTargetY = this.poemArcOutY[pi];
            }
         } else {
            this.activePoemLine = -1;
         }
      }

      float targetPoemPres = (this.activePoemLine >= 0 && this.activePoemLineCount > 0 && interactiveReady) ? 1.0F : 0.0F;
      float poemPresK = 1.0F - (float)Math.exp(-dt * (targetPoemPres > this.activePoemPresence ? 9.5F : 6.2F));
      this.activePoemPresence = Mth.lerp(poemPresK, this.activePoemPresence, targetPoemPres);
      if (Math.abs(this.activePoemPresence - targetPoemPres) < 0.004F) {
         this.activePoemPresence = targetPoemPres;
      }

      boolean finalVerseHovered = interactiveReady && hoveredHit == null && this.draggedShard == null
         && this.finalVerseShard != null && this.finalVerseShard.active
         && this.finalVerseShard.swallowPhase == SwallowPhase.NORMAL
         && (this.focusedLoreShard == this.finalVerseShard || this.finalVerseShard.containsGuiPoint(mouseGuiX, mouseGuiY, 10.0F));
      TerminusPoemDirector.INSTANCE.stepAmbient(dt, finalVerseHovered);

      // 3D 视差微移（随光标营造前后夹层纵深差）
      float parX = Mth.clamp((mouseGuiX - centerX) / Math.max(this.lastRadius * 1.4F, 120.0F), -1.0F, 1.0F);
      float parY = Mth.clamp((mouseGuiY - centerY) / Math.max(this.lastRadius * 1.3F, 110.0F), -1.0F, 1.0F);

      int lawCode = sc.isLawActive() ? sc.activeLaw().shaderCode : 0;
      float lawProg = sc.progress();
      float lawInten = sc.intensity();
      float lawOriginX = sc.originGuiX();
      float lawOriginY = sc.originGuiY();
      float lawCutDirX = sc.dirX();
      float lawCutDirY = -sc.dirY();
      float lawCutInv = 1.0F / Math.max(Mth.sqrt(lawCutDirX * lawCutDirX + lawCutDirY * lawCutDirY), 1.0E-4F);
      lawCutDirX *= lawCutInv;
      lawCutDirY *= lawCutInv;

      float dampFast = (float)Math.exp(-dt * 11.0);
      float dampMed = (float)Math.exp(-dt * 7.5);
      float marginX = 12.0F;
      float marginY = 10.0F;

      for (int i = 0; i < this.activeCount; i++) {
         Shard s = this.shards[i];
         if (!s.active) {
            continue;
         }

         // 1. 计算目标星轨位置与自然倾角（CORE 平时带 ±3° ~ ±6° 自然碎裂倾角，鼠标靠近/悬停时自动扶正至 0°！）
         float targetOffX;
         float targetOffY;
         float targetRot = s.baseRotRad;
         float targetFocus = 0.0F;
         float targetStraighten = 0.0F;
         boolean isHoveredCore = false;
         boolean isLinkedSe = false;

         if (s.kind == ShardKind.CORE) {
            float floatX = Mth.sin(timeSec * 0.85F + s.floatPhase) * s.floatAmp;
            float floatY = Mth.cos(timeSec * 1.08F + s.floatPhase * 1.37F) * (s.floatAmp * 1.15F);
            targetOffX = s.homeOffX + floatX;
            targetOffY = s.homeOffY + floatY;

            // 光标靠近判定（距离核心碎镜扩展包络 26px 内开始平滑扶正，移到碎镜本体上 100% 扶正至 0°！）
            boolean directlyHovered = hoveredHit != null && s.hitId.equals(hoveredHit.id());
            boolean nearCursor = false;
            if (interactiveReady) {
               if (directlyHovered || s.containsGuiPoint(mouseGuiX, mouseGuiY, 10.0F)) {
                  nearCursor = true;
                  targetStraighten = 1.0F;
               } else {
                  float approxX = s.freeMode ? (centerX + s.freeOffX) : (centerX + targetOffX);
                  float approxY = s.freeMode ? (centerY + s.freeOffY) : (centerY + targetOffY);
                  float cdx = Math.abs(mouseGuiX - approxX) - s.boxW * 0.5F;
                  float cdy = Math.abs(mouseGuiY - approxY) - s.boxH * 0.5F;
                  float edgeDist = Mth.sqrt(Math.max(0.0F, cdx) * Math.max(0.0F, cdx) + Math.max(0.0F, cdy) * Math.max(0.0F, cdy));
                  if (edgeDist < 34.0F) {
                     targetStraighten = 1.0F - smoothstep(4.0F, 34.0F, edgeDist);
                     nearCursor = targetStraighten > 0.25F;
                  }
               }
            }

            if (directlyHovered) {
               isHoveredCore = true;
               targetFocus = 1.0F;
               targetStraighten = 1.0F;
            } else if (s.role == CoreRole.TITLE && interactiveReady && s.containsGuiPoint(mouseGuiX, mouseGuiY, 6.0F)) {
               isHoveredCore = true;
               targetFocus = 0.85F;
               targetStraighten = 1.0F;
            } else if (s.role == CoreRole.SE && hoveredSeLaw != TerminusTooltipShowcaseController.LawType.NONE
               && TerminusTooltipShowcaseController.areLawsLinked(hoveredSeLaw, s.lawType)) {
               isLinkedSe = true;
               targetFocus = 0.65F;
               targetStraighten = 0.85F;
            } else if (sc.isLawActive() && s.lawType == sc.activeLaw() && s.lawType != TerminusTooltipShowcaseController.LawType.NONE) {
               targetFocus = 0.90F;
               targetStraighten = 0.90F;
            } else if (nearCursor) {
               targetFocus = Math.max(targetFocus, targetStraighten * 0.35F);
            }

            float strK = 1.0F - (float)Math.exp(-dt * (targetStraighten > s.straightenWeight ? 13.0F : 6.0F));
            s.straightenWeight = Mth.lerp(strK, s.straightenWeight, targetStraighten);
            if (Math.abs(s.straightenWeight - targetStraighten) < 0.004F) {
               s.straightenWeight = targetStraighten;
            }
            float restBreathTilt = s.restTiltRad + Mth.sin(timeSec * 0.70F + s.floatPhase) * 0.012F;
            targetRot = Mth.lerp(smoothstep(0.0F, 1.0F, s.straightenWeight), restBreathTilt, 0.0F);
         } else if (s.kind == ShardKind.LORE) {
            boolean inActivePoemArc = s.isPoemVerse() && s.poemLine == this.activePoemLine && this.activePoemLine >= 0
               && !s.dragged && !s.reassembling && s.swallowPhase == SwallowPhase.NORMAL;
            boolean isFocusedLore = (i == nearestLoreIdx)
               || (s.isFinalVerse() && finalVerseHovered);
            targetFocus = isFocusedLore ? 1.0F : (inActivePoemArc ? 0.88F : 0.0F);

            float targetArcW = inActivePoemArc ? 1.0F : 0.0F;
            float arcK = 1.0F - (float)Math.exp(-dt * (targetArcW > s.poemArcWeight ? 10.5F : 6.8F));
            s.poemArcWeight = Mth.lerp(arcK, s.poemArcWeight, targetArcW);
            if (Math.abs(s.poemArcWeight - targetArcW) < 0.004F) {
               s.poemArcWeight = targetArcW;
            }

            float speedScale = 1.0F - smoothstep(0.05F, 0.85F, Math.max(s.focusWeight, s.poemArcWeight));
            s.orbitAngle += s.orbitSpeed * speedScale * dt;
            // 椭圆半轴自适应当前屏幕比例，防出屏裁断
            float maxRx = Math.max(this.lastRadius * 1.10F, Math.min(centerX, this.lastScreenW - centerX) - s.boxW * 0.5F - 18.0F);
            float maxRy = Math.max(this.lastRadius * 0.92F, Math.min(centerY, this.lastScreenH - centerY) - s.boxH * 0.5F - 14.0F);
            float rx = Math.min(s.orbitRadius * 1.12F, maxRx);
            float ry = Math.min(s.orbitRadius * 0.86F, maxRy);
            float bob = Mth.sin(timeSec * 0.92F + s.floatPhase) * (2.6F * speedScale);
            targetOffX = Mth.cos(s.orbitAngle) * rx + bob * 0.45F;
            targetOffY = Mth.sin(s.orbitAngle) * ry + bob;
            float driftRot = s.restTiltRad + Mth.sin(timeSec * 0.55F + s.floatPhase) * 0.055F;
            float straighten = Math.max(s.focusWeight, s.poemArcWeight);
            targetRot = Mth.lerp(smoothstep(0.0F, 1.0F, straighten), driftRot, 0.0F);
            s.straightenWeight = straighten;
         } else {
            s.orbitAngle += s.orbitSpeed * dt;
            float rx = s.orbitRadius * (1.16F + 0.12F * Mth.sin(s.floatPhase));
            float ry = s.orbitRadius * (0.86F + 0.10F * Mth.cos(s.floatPhase));
            float spiral = Mth.sin(timeSec * 1.15F + s.floatPhase) * s.floatAmp;
            targetOffX = Mth.cos(s.orbitAngle) * rx + spiral * 0.6F;
            targetOffY = Mth.sin(s.orbitAngle) * ry + Mth.cos(timeSec * 0.95F + s.floatPhase) * s.floatAmp;
            targetRot = s.baseRotRad + timeSec * (s.orbitSpeed * 2.2F);
         }

         float focusK = 1.0F - (float)Math.exp(-dt * (targetFocus > s.focusWeight ? 11.5F : 6.2F));
         s.focusWeight = Mth.lerp(focusK, s.focusWeight, targetFocus);
         if (Math.abs(s.focusWeight - targetFocus) < 0.004F) {
            s.focusWeight = targetFocus;
         }
         s.linkedHighlight = isLinkedSe;

         // 2. Act II & III：混沌炸碎超调大弧流星轨
         float localU = Mth.clamp((deploy - s.deployDelay) / Math.max(0.22F, s.deploySpan), 0.0F, 1.0F);
         float swirledOffX;
         float swirledOffY;
         float burstRotDelta = 0.0F;
         float meteorGlow = 0.0F;
         float settleTextVis = 1.0F;
         s.trailCount = 0;
         s.meteorIntensity = 0.0F;

         if (localU <= 0.001F) {
            swirledOffX = Mth.cos(s.burstDirAng) * s.burstSpawnR;
            swirledOffY = Mth.sin(s.burstDirAng) * s.burstSpawnR;
            settleTextVis = 0.0F;
         } else if (localU >= 0.999F) {
            swirledOffX = targetOffX;
            swirledOffY = targetOffY;
            settleTextVis = 1.0F;
         } else {
            float dirX = Mth.cos(s.burstDirAng);
            float dirY = Mth.sin(s.burstDirAng);
            float p0x = dirX * s.burstSpawnR;
            float p0y = dirY * s.burstSpawnR;
            float p1x = dirX * s.burstApexR;
            float p1y = dirY * s.burstApexR;

            float midX = (p1x + targetOffX) * 0.52F;
            float midY = (p1y + targetOffY) * 0.52F;
            float tangX = -dirY;
            float tangY = dirX;
            float p2x = midX + tangX * s.burstSwingDist;
            float p2y = midY + tangY * s.burstSwingDist;

            float bT = mapBurstTimeCurve(localU);
            swirledOffX = evalCubicBezier(p0x, p1x, p2x, targetOffX, bT);
            swirledOffY = evalCubicBezier(p0y, p1y, p2y, targetOffY, bT);

            float spinRemain = 1.0F - smoothstep(0.0F, 0.92F, localU);
            burstRotDelta = spinRemain * spinRemain * s.burstTumbleRad;
            settleTextVis = smoothstep(0.60F, 0.93F, localU);

            float trailWin = s.kind == ShardKind.MICRO ? 0.165F : 0.140F;
            float prevU = Math.max(0.0F, localU - 0.025F);
            float prevBT = mapBurstTimeCurve(prevU);
            float prevOx = evalCubicBezier(p0x, p1x, p2x, targetOffX, prevBT);
            float prevOy = evalCubicBezier(p0y, p1y, p2y, targetOffY, prevBT);
            float stepDist = Mth.sqrt((swirledOffX - prevOx) * (swirledOffX - prevOx) + (swirledOffY - prevOy) * (swirledOffY - prevOy));
            float speedNorm = Mth.clamp(stepDist / 16.0F, 0.0F, 1.0F);
            float fadeTail = smoothstep(0.01F, 0.09F, localU) * (1.0F - smoothstep(0.76F, 0.99F, localU));
            meteorGlow = Mth.clamp(speedNorm * 1.15F * fadeTail, 0.0F, 1.0F);
            if (meteorGlow > 0.02F) {
               s.trailCount = TRAIL_SAMPLES;
               s.meteorIntensity = meteorGlow;
               for (int k = 0; k < TRAIL_SAMPLES; k++) {
                  float frac = (float)k / (TRAIL_SAMPLES - 1);
                  float sampleU = Math.max(0.0F, localU - frac * trailWin);
                  float sampleBT = mapBurstTimeCurve(sampleU);
                  s.trailX[k] = evalCubicBezier(p0x, p1x, p2x, targetOffX, sampleBT);
                  s.trailY[k] = evalCubicBezier(p0y, p1y, p2y, targetOffY, sampleBT);
               }
            }
         }

         // 3. 360° 观星离心散华
         float centX = 0.0F;
         float centY = 0.0F;
         float centRot = 0.0F;
         if (centrifugal > 0.002F) {
            float c2 = centrifugal * centrifugal;
            float sLen = Math.max(1.0F, Mth.sqrt(swirledOffX * swirledOffX + swirledOffY * swirledOffY));
            float dirX = swirledOffX / sLen;
            float dirY = swirledOffY / sLen;
            float tangX = -dirY;
            float tangY = dirX;
            float radialKick = (this.lastRadius * 1.45F + s.kaleidoSeed * 90.0F) * c2;
            float tangKick = (this.lastRadius * 0.65F) * c2 * (s.defaultFront ? 1.0F : -1.0F);
            centX = dirX * radialKick + tangX * tangKick;
            centY = dirY * radialKick + tangY * tangKick;
            centRot = c2 * (s.kind == ShardKind.CORE ? 0.35F : 1.45F) * (s.kaleidoSeed > 0.5F ? 1.0F : -1.0F);
         }

         // 4. 3D 视差偏移 + LORE/MICRO 对核心文字与 LORE 彼此之间的柔性避让 + 屏幕边界保护
         float depthParallax = s.defaultFront ? 6.5F : -3.2F;
         if (s.kind == ShardKind.MICRO) {
            depthParallax *= 1.45F;
         }
         float px = centerX + swirledOffX + centX + parX * depthParallax;
         float py = centerY + swirledOffY + centY + parY * depthParallax;

         float coreOverlapFade = 1.0F;
         if (s.kind != ShardKind.CORE && localU > 0.72F && s.focusWeight < 0.25F && centrifugal < 0.15F) {
            // 4a. 避让 CORE 核心主字
            for (int ci = 0; ci < this.coreCount; ci++) {
               Shard c = this.shards[ci];
               if (!c.active) {
                  continue;
               }
               float cPadX = (c.boxW * 0.5F) + (s.kind == ShardKind.LORE ? (s.boxW * 0.46F + 10.0F) : 10.0F);
               float cPadY = (c.boxH * 0.5F) + (s.kind == ShardKind.LORE ? (s.boxH * 0.54F + 8.0F) : 8.0F);
               float odx = px - c.curX;
               float ody = py - c.curY;
               if (Math.abs(odx) < cPadX && Math.abs(ody) < cPadY) {
                  if (s.kind == ShardKind.LORE) {
                     float rxDir = px - centerX;
                     float ryDir = py - centerY;
                     float rLen = Math.max(1.0F, Mth.sqrt(rxDir * rxDir + ryDir * ryDir));
                     float pen = Math.min(cPadX - Math.abs(odx), cPadY - Math.abs(ody));
                     px += (rxDir / rLen) * (pen * 0.92F + 7.0F);
                     py += (ryDir / rLen) * (pen * 0.92F + 7.0F);
                     coreOverlapFade = Math.min(coreOverlapFade, 0.56F);
                  } else {
                     coreOverlapFade = Math.min(coreOverlapFade, 0.14F);
                  }
               }
            }
            // 4b. LORE 铭文碎镜互避（根治截图顶部“归墟余响 / 亡灵杀手”叠字！）
            if (s.kind == ShardKind.LORE) {
               float targetRepX = 0.0F;
               float targetRepY = 0.0F;
               for (int li = this.coreCount; li < i; li++) {
                  Shard other = this.shards[li];
                  if (!other.active) {
                     continue;
                  }
                  float minDx = (s.boxW + other.boxW) * 0.48F + 10.0F;
                  float minDy = (s.boxH + other.boxH) * 0.55F + 8.0F;
                  float ldx = (px + s.loreRepelX) - other.curX;
                  float ldy = (py + s.loreRepelY) - other.curY;
                  float ovX = minDx - Math.abs(ldx);
                  float ovY = minDy - Math.abs(ldy);
                  if (ovX > 0.0F && ovY > 0.0F) {
                     if (ovX < ovY) {
                        targetRepX += (ldx >= 0.0F ? 1.0F : -1.0F) * (ovX + 3.0F);
                     } else {
                        targetRepY += (ldy >= 0.0F ? 1.0F : -1.0F) * (ovY + 3.0F);
                     }
                  }
               }
               float repK = 1.0F - (float)Math.exp(-dt * 8.5F);
               s.loreRepelX = Mth.lerp(repK, s.loreRepelX, Mth.clamp(targetRepX, -42.0F, 42.0F));
               s.loreRepelY = Mth.lerp(repK, s.loreRepelY, Mth.clamp(targetRepY, -36.0F, 36.0F));
               px += s.loreRepelX;
               py += s.loreRepelY;

               // 4c. 屏幕安全软边界（防止右侧“经验修补 / 抢夺”贴边被裁断）
               float halfW = s.boxW * 0.52F + marginX;
               float halfH = s.boxH * 0.58F + marginY;
               px = Mth.clamp(px, halfW, Math.max(halfW, this.lastScreenW - halfW));
               py = Mth.clamp(py, halfH, Math.max(halfH, this.lastScreenH - halfH));
            }
         } else if (s.kind == ShardKind.LORE) {
            s.loreRepelX *= dampMed;
            s.loreRepelY *= dampMed;
         }

         // 5. 外环方位角（GL Y-up 约定）→ 彗星点亮 & 单击脉冲多米诺震颤
         float angGl = (float)Math.atan2(-(py - centerY), px - centerX);
         s.polarAngle = angGl;

         float cometBoost = 0.0F;
         if (inter.stickyEnabled() && !pinned) {
            float cwFrac = fract((float)Math.PI - angGl, Mth.TWO_PI);
            if (pinProg >= cwFrac && prevPin < cwFrac && pinProg > 0.015F) {
               s.cometFlash = 1.0F;
            }
            float dComet = Math.abs(wrapAngleRad(angGl - cometAngleGl));
            cometBoost = (float)Math.exp(-(dComet * dComet) * 14.0) * (pinProg > 0.02F ? 0.85F : 0.0F);
         }
         s.cometFlash *= dampMed;

         if (pulseRunning) {
            float dP1 = Math.abs(wrapAngleRad(angGl - (pulseOrig + pulseTravel)));
            float dP2 = Math.abs(wrapAngleRad(angGl - (pulseOrig - pulseTravel)));
            float wave = (float)Math.exp(-(dP1 * dP1) * 28.0) + (float)Math.exp(-(dP2 * dP2) * 28.0);
            float env = smoothstep(0.0F, 0.08F, pulseAge) * (1.0F - smoothstep(0.65F, 1.0F, pulseAge));
            float kick = wave * env;
            if (kick > s.pulseKick) {
               s.pulseKick = Mth.clamp(kick, 0.0F, 1.4F);
            }
         }
         s.pulseKick *= dampFast;

         float pulseOffX = Mth.cos(angGl) * (s.pulseKick * (s.kind == ShardKind.MICRO ? 9.5F : 4.2F));
         float pulseOffY = -Mth.sin(angGl) * (s.pulseKick * (s.kind == ShardKind.MICRO ? 9.5F : 4.2F));

         // 6. 光标引力拨动微镜星火波
         float targetPushX = 0.0F;
         float targetPushY = 0.0F;
         float targetTiltX = 0.0F;
         float targetTiltY = 0.0F;
         if (interactiveReady && s.kind == ShardKind.MICRO) {
            float cdx = px - mouseGuiX;
            float cdy = py - mouseGuiY;
            float cd2 = cdx * cdx + cdy * cdy;
            float maxR = 96.0F;
            if (cd2 > 1.0F && cd2 < maxR * maxR) {
               float cd = Mth.sqrt(cd2);
               float fall = 1.0F - cd / maxR;
               float fall2 = fall * fall;
               float invD = 1.0F / cd;
               targetPushX = (cdx * invD * 0.78F - cdy * invD * 0.45F) * (18.0F * fall2);
               targetPushY = (cdy * invD * 0.78F + cdx * invD * 0.45F) * (18.0F * fall2);
               targetTiltX = cdx * invD * (0.68F * fall);
               targetTiltY = -cdy * invD * (0.68F * fall);
            }
         }
         float pushK = 1.0F - (float)Math.exp(-dt * 9.5);
         s.cursorPushX = Mth.lerp(pushK, s.cursorPushX, targetPushX);
         s.cursorPushY = Mth.lerp(pushK, s.cursorPushY, targetPushY);
         s.cursorTiltX = Mth.lerp(pushK, s.cursorTiltX, targetTiltX);
         s.cursorTiltY = Mth.lerp(pushK, s.cursorTiltY, targetTiltY);

         // 7. 7 种法则点击演出对碎镜群的实时物理冲击
         float lawOffX = 0.0F;
         float lawOffY = 0.0F;
         float lawRot = 0.0F;
         float lawFlash = 0.0F;
         if (lawCode > 0 && lawInten > 0.005F) {
            float env = Mth.sin(lawProg * (float)Math.PI) * lawInten;
            if (lawCode == 1) {
               if (TerminusResonanceField.INSTANCE.partition().active) {
                  // T1.6-F 真实拓扑分区已接管板块刚体错位与重组，避免旧随机爆散叠加破坏几何断口对齐
                  lawFlash = TerminusResonanceField.INSTANCE.partition().seamGlow * 0.45F
                     + TerminusResonanceField.INSTANCE.partition().snapFlash * 0.72F;
               } else {
                  float burst = smoothstep(0.28F, 0.44F, lawProg) * (1.0F - smoothstep(0.68F, 1.0F, lawProg)) * lawInten;
                  float outDist = (26.0F + s.kaleidoSeed * 34.0F) * burst;
                  lawOffX = Mth.cos(angGl) * outDist;
                  lawOffY = -Mth.sin(angGl) * outDist;
                  lawRot = (s.kaleidoSeed - 0.5F) * 1.4F * burst;
                  lawFlash = burst * 0.85F;
               }
            } else if (lawCode == 2) {
               float split = smoothstep(0.14F, 0.34F, lawProg) * (1.0F - smoothstep(0.72F, 0.92F, lawProg)) * lawInten;
               float side = ((px - centerX) * lawCutDirY - (py - centerY) * lawCutDirX) >= 0.0F ? 1.0F : -1.0F;
               lawOffX = lawCutDirX * side * 24.0F * split;
               lawOffY = lawCutDirY * side * 24.0F * split;
               lawFlash = (float)Math.exp(-Math.abs(lawProg - 0.76F) * 20.0) * lawInten;
            } else if (lawCode == 3) {
               float dxL = px - lawOriginX;
               float dyL = py - lawOriginY;
               float twist = 0.65F * env / (Mth.sqrt(dxL * dxL + dyL * dyL) / Math.max(this.lastRadius, 80.0F) + 0.55F);
               float ct = Mth.cos(twist);
               float st = Mth.sin(twist);
               float nxL = dxL * ct - dyL * st;
               float nyL = dxL * st + dyL * ct;
               lawOffX = (nxL * (1.0F - 0.18F * env) - dxL);
               lawOffY = (nyL * (1.0F - 0.18F * env) - dyL);
               lawRot = twist * 0.65F;
               lawFlash = env * 0.55F;
            } else if (lawCode == 6 && s.kind == ShardKind.MICRO) {
               TerminusResonanceField.PhantomVolley volley = TerminusResonanceField.INSTANCE.phantomVolley();
               if (volley.active && volley.emergedFromTimeWindow) {
                  // T1.6-F 「因果坍缩 × 幻影审判」门扉齐射模式：真正的 48 枚飞刃由 Ψ-0k 裂隙口破门而出，外围微镜仅作高频共振轻颤
                  float gatePulse = smoothstep(0.05F, 0.25F, lawProg) * (1.0F - smoothstep(0.75F, 1.0F, lawProg)) * lawInten;
                  float portalGuiX = centerX + volley.primaryOriginNormX * this.lastRadius;
                  float portalGuiY = centerY - volley.primaryOriginNormY * this.lastRadius;
                  float toPortalAng = (float)Math.atan2(portalGuiY - py, portalGuiX - px);
                  targetRot = Mth.lerp(gatePulse * 0.55F, targetRot, toPortalAng);
                  lawFlash = gatePulse * 0.52F;
               } else {
                  float aimEnv = smoothstep(0.08F, 0.28F, lawProg) * (1.0F - smoothstep(0.78F, 1.0F, lawProg)) * lawInten;
                  float strike = smoothstep(0.42F, 0.58F, lawProg) * (1.0F - smoothstep(0.68F, 0.95F, lawProg)) * lawInten;
                  float toCenterAng = (float)Math.atan2(centerY - py, centerX - px);
                  targetRot = Mth.lerp(aimEnv, targetRot, toCenterAng);
                  lawOffX = Mth.cos(toCenterAng) * (strike * this.lastRadius * 0.55F);
                  lawOffY = Mth.sin(toCenterAng) * (strike * this.lastRadius * 0.55F);
                  lawFlash = (aimEnv * 0.45F + strike * 0.95F);
               }
            } else {
               lawOffX = Mth.cos(angGl) * (env * 8.0F);
               lawOffY = -Mth.sin(angGl) * (env * 8.0F);
               lawFlash = env * 0.50F;
            }
         }

         // 7b. T1.6-D 持久化空间断口与裂界涡眼对外围微镜（MICRO）的实时物理错位与螺旋牵引（纯享观星时严格为 0）
         float causalMicroOffX = 0.0F;
         float causalMicroOffY = 0.0F;
         float causalMicroRot = 0.0F;
         float causalMicroFlash = 0.0F;
         if (s.kind == ShardKind.MICRO && localU > 0.78F && TerminusCausalField.INSTANCE.hasAnyVisualFeature()) {
            float causalVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
            if (causalVis > 0.01F) {
               TerminusCausalField.INSTANCE.sampleMicroFieldResponse(
                  px, py, centerX, centerY, this.lastRadius, causalVis, this.causalMicroScratch
               );
               causalMicroOffX = this.causalMicroScratch[0];
               causalMicroOffY = this.causalMicroScratch[1];
               causalMicroRot = this.causalMicroScratch[2];
               causalMicroFlash = this.causalMicroScratch[3];
            }
         }

         s.curX = px + pulseOffX + s.cursorPushX + lawOffX + causalMicroOffX;
         s.curY = py + pulseOffY + s.cursorPushY + lawOffY + causalMicroOffY;
         s.curRotRad = targetRot + burstRotDelta + centRot + lawRot + causalMicroRot;

         if (s.trailCount > 0) {
            float shiftX = s.curX - swirledOffX;
            float shiftY = s.curY - swirledOffY;
            for (int k = 0; k < s.trailCount; k++) {
               s.trailX[k] += shiftX;
               s.trailY[k] += shiftY;
            }
         }

         float birthScale;
         if (s.kind == ShardKind.CORE) {
            birthScale = 0.16F + 0.20F * smoothstep(0.0F, 0.35F, localU) + 0.64F * smoothstep(0.48F, 0.88F, localU);
         } else if (s.kind == ShardKind.LORE) {
            birthScale = 0.22F + 0.22F * smoothstep(0.0F, 0.35F, localU) + 0.56F * smoothstep(0.52F, 0.90F, localU);
         } else {
            birthScale = 0.26F + 0.74F * smoothstep(0.0F, 0.22F, localU);
         }
         float focusScale = 1.0F + Math.max(s.focusWeight, s.poemArcWeight) * (s.kind == ShardKind.LORE ? (s.poemArcWeight > 0.2F ? 0.11F : 0.15F) : 0.055F);
         s.curScale = birthScale * focusScale * (1.0F - centrifugal * 0.35F);

         // 缓存运动学中段参数，待物理引擎（自由悬浮/刚体碰撞/黑洞吞噬）完成后再统一求 3D 压按弹簧与投影！
         this.hoveredCoreFlags[i] = isHoveredCore;
         this.localUFlags[i] = localU;
         this.burstRotFlags[i] = burstRotDelta;
         this.meteorGlowFlags[i] = meteorGlow;

         float depthDim = (hasAnyCoreHover && s.kind == ShardKind.CORE && !isHoveredCore && !isLinkedSe) ? 0.76F : 1.0F;
         // 阅读某句诗句短弧时，非同句 LORE 碎镜柔退让出清爽画布，不干扰主读字体验
         if (this.activePoemPresence > 0.03F && s.kind == ShardKind.LORE && s.poemArcWeight < 0.15F && !s.dragged) {
            depthDim *= Mth.lerp(this.activePoemPresence, 1.0F, 0.44F);
         }
         float lockGlow = inter.pinFlash() * 0.75F;
         s.impactFlash *= dampFast;
         float finalVerseBreath = 0.0F;
         if (s.isFinalVerse() && s.swallowPhase == SwallowPhase.NORMAL) {
            float pulse = 0.5F + 0.5F * Mth.sin(timeSec * 1.65F + s.floatPhase);
            finalVerseBreath = TerminusPoemDirector.INSTANCE.isFinalVerseMutated()
               ? (0.28F + 0.16F * pulse)
               : (0.10F + 0.10F * pulse);
         }
         float harmonicSeSheen = 0.0F;
         if (s.role == CoreRole.SE && s.swallowPhase == SwallowPhase.NORMAL) {
            float harmBlend = TerminusResonanceField.INSTANCE.harmonicRevealBlend();
            if (harmBlend > 0.02F) {
               harmonicSeSheen = 0.18F * harmBlend * (0.62F + 0.38F * Mth.sin(timeSec * 2.2F + s.floatPhase));
            }
         }
         s.highlightEnergy = Mth.clamp(
            Math.max(s.focusWeight, s.poemArcWeight * 0.92F) * 0.95F + meteorGlow * 0.92F + s.cometFlash * 0.85F + cometBoost * 0.55F
               + s.pulseKick * 0.78F + lockGlow + lawFlash + causalMicroFlash + s.impactFlash + finalVerseBreath + harmonicSeSheen,
            0.0F, 1.0F
         );

         float chargeVis = 1.0F;
         if (inter.stickyEnabled() && !pinned) {
            float cwFrac = fract((float)Math.PI - angGl, Mth.TWO_PI);
            float lit = smoothstep(cwFrac - 0.04F, cwFrac + 0.02F, pinProg);
            chargeVis = s.kind == ShardKind.CORE ? Mth.lerp(lit, 0.84F, 1.0F)
               : (s.kind == ShardKind.LORE ? Mth.lerp(lit, 0.58F, 0.95F) : Mth.lerp(lit, 0.42F, 1.0F));
         }
         float effectiveOverlapFade = s.poemArcWeight > 0.15F ? Mth.lerp(s.poemArcWeight, coreOverlapFade, 1.0F) : coreOverlapFade;
         float baseAlpha = s.kind == ShardKind.CORE ? 0.98F
            : (s.kind == ShardKind.LORE ? Mth.lerp(Math.max(s.focusWeight, s.poemArcWeight), s.isFinalVerse() ? 0.84F : 0.74F, 1.0F) : (0.52F + 0.36F * s.kaleidoSeed));
         float deployAlpha = smoothstep(0.0F, 0.10F, localU);
         s.shardAlpha = Mth.clamp(baseAlpha * deployAlpha * (1.0F - centrifugal * 0.96F) * chargeVis * depthDim * effectiveOverlapFade, 0.0F, 1.0F);
         s.textAlpha = Mth.clamp(s.shardAlpha * settleTextVis, 0.0F, 1.0F);

         s.effectiveFront = (s.kind == ShardKind.LORE)
            ? (s.focusWeight > 0.15F || s.poemArcWeight > 0.12F || s.dragged || s.freeMode)
            : (s.defaultFront || s.focusWeight > 0.18F || isHoveredCore || isLinkedSe || s.dragged);
      }

      // 8. 步进 2.5D 自由太空悬浮、拖拽追随、SAT 刚体碰撞、破冰尾波、外环电弧与黑洞事件视界潮汐吞噬！
      TerminusTooltipFeedbackSink safeSink = sink != null ? sink : TerminusTooltipFeedbackSink.NOOP;
      this.physics.stepPostKinematics(this, dt, timeSec, mouseGuiX, mouseGuiY, inter, safeSink);

      // 8b. T1.6-C 前三句短弧顺序排开融合（在物理步进之后执行，既让星轨与自由态分句优雅排开，又绝不篡改玩家自由摆布坐标）
      for (int i = this.coreCount; i < this.coreCount + this.loreCount; i++) {
         Shard s = this.shards[i];
         if (!s.active || !s.isPoemVerse()) {
            continue;
         }
         if (s.dragged || s.reassembling || s.swallowPhase != SwallowPhase.NORMAL || this.localUFlags[i] < 0.78F) {
            s.poemArcWeight = 0.0F;
            s.poemArcPosInit = false;
            continue;
         }
         if (s.poemArcWeight > 0.003F) {
            if (!s.poemArcPosInit) {
               s.poemArcCurX = s.curX;
               s.poemArcCurY = s.curY;
               s.poemArcPosInit = true;
            }
            float followK = 1.0F - (float)Math.exp(-dt * 12.5);
            s.poemArcCurX = Mth.lerp(followK, s.poemArcCurX, s.poemArcTargetX);
            s.poemArcCurY = Mth.lerp(followK, s.poemArcCurY, s.poemArcTargetY);
            float ease = smoothstep(0.0F, 1.0F, s.poemArcWeight);
            s.curX = Mth.lerp(ease, s.curX, s.poemArcCurX);
            s.curY = Mth.lerp(ease, s.curY, s.poemArcCurY);
            s.curRotRad = Mth.lerp(ease, s.curRotRad, 0.0F);
            s.effectiveFront = true;
            s.shardAlpha = Math.max(s.shardAlpha, ease * (1.0F - centrifugal * 0.96F));
            s.textAlpha = Math.max(s.textAlpha, s.shardAlpha);
         } else {
            s.poemArcPosInit = false;
         }
      }

      // 8c. T1.6-F SA「空间破碎」拓扑板块刚体错位同步（在物理步进后作临时渲染偏移，绝不污染 freeOffX/Y，重组归零零残留！）
      if (TerminusResonanceField.INSTANCE.partition().active
         && TerminusResonanceField.INSTANCE.partition().plateSplitMix > 0.002F) {
         float partVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
         if (partVis > 0.01F) {
            for (int i = 0; i < this.activeCount; i++) {
               Shard s = this.shards[i];
               if (!s.active || s.dragged || s.reassembling || s.swallowPhase != SwallowPhase.NORMAL || this.localUFlags[i] < 0.78F) {
                  continue;
               }
               TerminusResonanceField.INSTANCE.sampleShardPartitionOffset(
                  s.curX, s.curY, centerX, centerY, this.lastRadius, partVis, this.partitionScratch
               );
               s.curX += this.partitionScratch[0];
               s.curY += this.partitionScratch[1];
               s.curRotRad += this.partitionScratch[2];
            }
         }
      }

      // 9. 在最终真实物理位置上统一求解 3D 实体压按二阶弹簧、法线与 3D 透视投影命中多边形
      for (int i = 0; i < this.activeCount; i++) {
         Shard s = this.shards[i];
         if (!s.active) {
            continue;
         }
         updateShard3DSpring(s, centerX, centerY, mouseGuiX, mouseGuiY, timeSec, dt, interactiveReady, this.hoveredCoreFlags[i], this.localUFlags[i]);

         float burstRotDelta = this.burstRotFlags[i];
         float meteorGlow = Math.max(this.meteorGlowFlags[i], s.meteorIntensity);
         float angGl = (float)Math.atan2(-(s.curY - centerY), s.curX - centerX);
         s.polarAngle = angGl;

         float wobbleX = Mth.sin(timeSec * (1.2F + s.kaleidoSeed * 1.4F) + s.floatPhase + burstRotDelta * 0.85F)
            * (s.kind == ShardKind.MICRO ? 0.38F : (0.06F + meteorGlow * 0.30F));
         float wobbleY = Mth.cos(timeSec * (1.0F + s.kaleidoSeed * 1.1F) + s.floatPhase * 1.3F - burstRotDelta * 0.75F)
            * (s.kind == ShardKind.MICRO ? 0.38F : (0.06F + meteorGlow * 0.30F));
         float cosTY = Mth.cos(s.tiltY);
         float sinTY = Mth.sin(s.tiltY);
         float cosTX = Mth.cos(s.tiltX);
         float sinTX = Mth.sin(s.tiltX);
         float fnx = sinTY + wobbleX + s.cursorTiltX + Mth.cos(angGl) * (s.pulseKick * 0.35F);
         float fny = cosTY * sinTX + wobbleY + s.cursorTiltY - Mth.sin(angGl) * (s.pulseKick * 0.35F);
         float fnz = Math.max(0.25F, cosTY * cosTX);
         float invN = 1.0F / Mth.sqrt(fnx * fnx + fny * fny + fnz * fnz);
         s.nx = fnx * invN;
         s.ny = fny * invN;
         s.nz = fnz * invN;

         if (s.kind != ShardKind.MICRO) {
            s.refreshProjectedPolygon(this.projScratch);
         }
         // 碰撞/吞噬瞬间叠加最高棱边闪耀能量
         if (s.impactFlash > 0.01F || s.tidalIntensity > 0.01F) {
            s.highlightEnergy = Mth.clamp(Math.max(s.highlightEnergy, s.impactFlash + s.tidalIntensity * 0.85F), 0.0F, 1.0F);
         }
      }
   }

   /**
    * 更新单片碎镜的真 3D 实体压按二阶阻尼弹簧（tiltX 俯仰、tiltY 偏航、liftZ 悬浮高度）：
    * <ul>
    *   <li><b>常态三维纵深</b>：围绕黑洞中心自然呈轻微碗状引力内倾 + 失重呼吸波，每片水晶始终露出微妙的 3D 厚度切面；</li>
    *   <li><b>实体压按倾斜</b>：光标移入碎镜任意角落时，按压侧自然下沉、对侧翘起并浮升脱离背层（黄金阻尼比 ζ≈0.70 沉稳回弹）。</li>
    * </ul>
    */
   private void updateShard3DSpring(
      Shard s,
      float centerX,
      float centerY,
      float mouseGuiX,
      float mouseGuiY,
      float timeSec,
      float dt,
      boolean interactiveReady,
      boolean isHoveredCore,
      float localU
   ) {
      if (s.kind == ShardKind.MICRO) {
         // 微镜星屑直接受光标引力拨动与自转驱动 3D 翻面闪烁
         float mTargetY = Mth.clamp(s.cursorTiltX * 0.65F + Mth.sin(timeSec * 1.4F + s.floatPhase) * 0.24F, -0.75F, 0.75F);
         float mTargetX = Mth.clamp(s.cursorTiltY * 0.65F + Mth.cos(timeSec * 1.2F + s.floatPhase * 1.3F) * 0.24F, -0.75F, 0.75F);
         float mk = 1.0F - (float)Math.exp(-dt * 9.0);
         s.tiltY = Mth.lerp(mk, s.tiltY, mTargetY);
         s.tiltX = Mth.lerp(mk, s.tiltX, mTargetX);
         s.liftZ = s.defaultFront ? 3.0F : -2.5F;
         return;
      }

      // 1. 常态黑洞引力碗状微倾（离奇点越远，越朝视界方向微微内倾，形成环绕球面纵深感）+ 慢速失重起伏
      float normR = Math.max(this.lastRadius, 96.0F);
      float relBhX = Mth.clamp((s.curX - centerX) / (normR * 1.35F), -1.2F, 1.2F);
      float relBhY = Mth.clamp((s.curY - centerY) / (normR * 1.25F), -1.2F, 1.2F);
      float bowlTiltY = -relBhX * 0.088F; // 右侧碎镜左沉右翘，呈环抱黑洞弧面感
      float bowlTiltX =  relBhY * 0.082F; // 下侧碎镜上沉下翘，同样面向中心奇点
      float idleWaveY = Mth.sin(timeSec * 0.72F + s.floatPhase) * 0.042F;
      float idleWaveX = Mth.cos(timeSec * 0.86F + s.floatPhase * 1.29F) * 0.038F;

      float targetTiltY = bowlTiltY + idleWaveY;
      float targetTiltX = bowlTiltX + idleWaveX;
      float targetLiftZ = (s.defaultFront ? 2.8F : -2.2F) + Mth.sin(timeSec * 0.95F + s.floatPhase) * 1.4F;

      // 2. 光标实体压按倾斜（鼠标压哪一侧，哪一侧下沉、对侧翘起，同时整片水晶轻盈浮升）
      if (interactiveReady && localU > 0.75F && s.swallowPhase == SwallowPhase.NORMAL) {
         float dx = mouseGuiX - s.curX;
         float dy = mouseGuiY - s.curY;
         float cosR = Mth.cos(-s.curRotRad);
         float sinR = Mth.sin(-s.curRotRad);
         float invS = 1.0F / Math.max(s.curScale, 0.35F);
         float lx = (dx * cosR - dy * sinR) * invS;
         float ly = (dx * sinR + dy * cosR) * invS;

         float hw = Math.max(s.boxW * 0.50F + 6.0F, 16.0F);
         float hh = Math.max(s.boxH * 0.54F + 4.0F, 11.0F);
         float outX = Math.max(0.0F, Math.abs(lx) - hw);
         float outY = Math.max(0.0F, Math.abs(ly) - hh);
         float edgeDist = Mth.sqrt(outX * outX + outY * outY);

         float pressWeight = 0.0F;
         if (s.dragged) {
            pressWeight = 1.0F;
         } else if (isHoveredCore || edgeDist <= 2.0F) {
            pressWeight = 1.0F;
         } else if (edgeDist < 24.0F) {
            pressWeight = (1.0F - smoothstep(2.0F, 24.0F, edgeDist)) * 0.55F;
         }

         if (pressWeight > 0.005F) {
            float u = Mth.clamp(lx / hw, -1.0F, 1.0F);
            float v = Mth.clamp(ly / hh, -1.0F, 1.0F);
            // 实体压按感：u>0(压右侧)->tiltY>0(右沉左翘)；v>0(压下侧)->tiltX<0(下沉上翘)
            float maxY = s.kind == ShardKind.CORE ? 0.31F : 0.36F;
            float maxX = s.kind == ShardKind.CORE ? 0.28F : 0.33F;
            float pressY = u * maxY;
            float pressX = -v * maxX;
            targetTiltY = Mth.lerp(pressWeight, targetTiltY, pressY + idleWaveY * 0.35F);
            targetTiltX = Mth.lerp(pressWeight, targetTiltX, pressX + idleWaveX * 0.35F);
            float liftBoost = s.dragged ? 21.0F : (s.kind == ShardKind.LORE ? 13.5F : 11.5F);
            targetLiftZ = Mth.lerp(pressWeight, targetLiftZ, liftBoost);
         }
      }

      // 3. 临界偏欠阻尼二阶弹簧积分（ζ ≈ 0.70，赋予厚水晶沉稳压按与细腻弹性回摆）
      float stiff = s.dragged ? 190.0F : 152.0F;
      float damp = s.dragged ? 20.0F : 17.4F;
      float subDt = Math.min(dt, 0.033F);

      float accX = (targetTiltX - s.tiltX) * stiff - s.tiltVelX * damp;
      s.tiltVelX = Mth.clamp(s.tiltVelX + accX * subDt, -6.5F, 6.5F);
      s.tiltX = Mth.clamp(s.tiltX + s.tiltVelX * subDt, -0.44F, 0.44F);

      float accY = (targetTiltY - s.tiltY) * stiff - s.tiltVelY * damp;
      s.tiltVelY = Mth.clamp(s.tiltVelY + accY * subDt, -6.5F, 6.5F);
      s.tiltY = Mth.clamp(s.tiltY + s.tiltVelY * subDt, -0.44F, 0.44F);

      float accZ = (targetLiftZ - s.liftZ) * 145.0F - s.liftZVel * 18.5F;
      s.liftZVel = Mth.clamp(s.liftZVel + accZ * subDt, -180.0F, 180.0F);
      s.liftZ = Mth.clamp(s.liftZ + s.liftZVel * subDt, -14.0F, 34.0F);
   }

   /**
    * E 键奇点全吸闭幕推进（absorbPhase ∈ [0, 1]，对应 0.00 -> 0.74s）：
    * 全部已出生碎镜错峰高速螺旋坠向黑洞中心、沿向心轴意大利面化拉长并拖曳 10 点炽亮流星尾；
    * 0.74s 之后全部没入黑暗，交由白点、细刃与落句接棒。
    */
   private void stepAllShardsSingularityAbsorb(float absorbPhaseIn, float centerX, float centerY, float dt) {
      this.physics.stepParticlesOnly(dt, centerX, centerY, this.lastRadius);
      float absorbPhase = Mth.clamp(absorbPhaseIn, 0.0F, 1.0F);

      for (int i = 0; i < this.activeCount; i++) {
         Shard s = this.shards[i];
         if (!s.active) {
            continue;
         }
         if (absorbPhase >= 0.999F || s.absorbStartAlpha <= 0.001F) {
            s.curX = centerX;
            s.curY = centerY;
            s.shardAlpha = 0.0F;
            s.textAlpha = 0.0F;
            s.trailCount = 0;
            s.meteorIntensity = 0.0F;
            continue;
         }
         float span = Math.max(0.45F, 1.0F - s.absorbDelay);
         float u = Mth.clamp((absorbPhase - s.absorbDelay) / span, 0.0F, 1.0F);
         float easeIn = u * u * u;
         float swirlTotal = s.kind == ShardKind.MICRO ? 5.2F : (s.kind == ShardKind.LORE ? 4.1F : 3.4F);
         float swirlSign = (s.kaleidoSeed > 0.5F) ? 1.0F : -1.0F;
         float curR = s.absorbStartR * (1.0F - easeIn);
         float curAng = s.absorbStartAng + swirlSign * (u * u * swirlTotal);

         s.curX = centerX + Mth.cos(curAng) * curR;
         s.curY = centerY + Mth.sin(curAng) * curR;
         s.polarAngle = (float)Math.atan2(-(s.curY - centerY), s.curX - centerX);

         // 意大利面化沿向心方向极速拉伸并螺旋狂翻
         s.stretchDirAng = curAng + (float)Math.PI;
         s.curStretchX = 1.0F + u * (s.kind == ShardKind.MICRO ? 2.8F : 2.15F);
         s.curStretchY = Math.max(0.15F, 1.0F - u * 0.85F);
         s.curRotRad = s.absorbStartRot + swirlSign * u * u * (s.kind == ShardKind.MICRO ? 8.5F : 4.6F);
         s.curScale = Mth.lerp(easeIn, s.absorbStartScale, 0.08F);
         s.tiltX = Mth.sin(curAng) * (0.42F * u);
         s.tiltY = -Mth.cos(curAng) * (0.42F * u);
         s.liftZ = -10.0F * easeIn;

         float cosTY = Mth.cos(s.tiltY);
         float sinTY = Mth.sin(s.tiltY);
         float cosTX = Mth.cos(s.tiltX);
         float sinTX = Mth.sin(s.tiltX);
         s.nx = sinTY;
         s.ny = cosTY * sinTX;
         s.nz = Math.max(0.25F, cosTY * cosTX);

         float alphaFade = 1.0F - smoothstep(0.76F, 1.0F, u);
         s.shardAlpha = alphaFade * s.absorbStartAlpha;
         // 文字在吸入前段干脆隐去，避免高速螺旋拉伸糊字
         s.textAlpha = s.absorbStartTextAlpha * alphaFade * (1.0F - smoothstep(0.04F, 0.34F, u));
         s.highlightEnergy = Mth.clamp(0.45F + u * 0.85F, 0.0F, 1.0F);
         s.effectiveFront = true;

         // 10 点弯曲螺旋流星光丝，呈现万象归墟奔涌吸入黑洞的电影级星河洪流！
         float tailEnv = smoothstep(0.02F, 0.14F, u) * (1.0F - smoothstep(0.84F, 1.0F, u));
         if (tailEnv > 0.02F) {
            s.meteorIntensity = tailEnv * (s.kind == ShardKind.MICRO ? 0.82F : 0.96F);
            s.trailCount = TRAIL_SAMPLES;
            float trailWin = s.kind == ShardKind.MICRO ? 0.28F : 0.24F;
            for (int k = 0; k < TRAIL_SAMPLES; k++) {
               float frac = (float)k / (TRAIL_SAMPLES - 1);
               float pu = Math.max(0.0F, u - frac * trailWin);
               float pe = pu * pu * pu;
               float pr = s.absorbStartR * (1.0F - pe);
               float pa = s.absorbStartAng + swirlSign * (pu * pu * swirlTotal);
               s.trailX[k] = centerX + Mth.cos(pa) * pr;
               s.trailY[k] = centerY + Mth.sin(pa) * pr;
            }
         } else {
            s.trailCount = 0;
            s.meteorIntensity = 0.0F;
         }
      }
   }

   private static float mapBurstTimeCurve(float u) {
      float x = Mth.clamp(u, 0.0F, 1.0F);
      float inv = 1.0F - x;
      return 1.0F - inv * inv * inv * (1.0F + 0.35F * x);
   }

   private static float evalCubicBezier(float p0, float p1, float p2, float p3, float t) {
      float omt = 1.0F - t;
      float omt2 = omt * omt;
      float t2 = t * t;
      return omt2 * omt * p0 + 3.0F * omt2 * t * p1 + 3.0F * omt * t2 * p2 + t2 * t * p3;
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
