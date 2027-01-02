package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallConfigSnapshot;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.DraconicSpineBuilder;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.DraconicWingMesh;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallAtmosphereEmitter;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonVfxOverlay;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallWingStormVfx;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import java.util.Collection;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 三态终焉神陨「太古黑蚀龙皇」实时锚点缓存与秩序天劫宏景 VFX 调度器。
 * <p>
 * 接收三态构建器上报的死黑蚀日、拱穹碎冕 5 棘、倾斜吸积星环局部基、上半 228 度 8 龙珠、
 * 11m 巨翼双侧骨骼、8 座悬浮黑曜神柱顶峰与 7.4m 太古小龙皇锚点，按 tick 驱动：
 * <ul>
 *   <li>贴合 34 度倾斜星环外缘滑行的深靛紫/古金 {@link RibbonParticles} 引力流光弧；</li>
 *   <li>同屏 4~6 条外周秩序雷链（碎冕↔同侧龙珠、巨翼腕峰/指尖↔高耸断柱顶峰）；</li>
 *   <li>节奏型 10~13m 擎天灭世主雷柱（落点浓黑焦烟、深黑紫裂地波、空间爪痕与碎块）；</li>
 *   <li>外域贴地浓黑压境墨岚（{@code nf_dark_smoke}）、重墨骨巨翼弯月大弧（Mode 3）与外旋长拖尾星穹流线粒子；</li>
 *   <li>所有粒子、丝带与雷电均遵守以死黑蚀日为圆心、半径 {@code >= 1.55 * R} 的球心排斥禁区。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class NightfallPresenceForm3Vfx {
   static final int MAX_PLAYERS = NightfallPresenceVfxBridge.MAX_VFX_PLAYERS;
   private static final int CROWN_COUNT = 5;
   private static final int ORB_COUNT = 8;
   private static final int PILLAR_COUNT = 8;
   private static final int FINGER_COUNT = 5;
   private static final int ANCHOR_STALE_TICKS = 4;
   private static final float TAU = (float)(Math.PI * 2.0D);
   private static final float ECLIPSE_EXCLUDE_MUL = 1.55F;

   // 翅膀节点打包索引（每侧 14 点 * 3 坐标）：0肩, 1肘, 2腕, 3侧腹, 4..8五指尖, 9..13五弯月后缘中点
   private static final int W_SH = 0, W_EL = 1, W_WR = 2, W_FL = 3, W_TIP0 = 4, W_SC0 = 9, W_PT_COUNT = 14;
   // 小龙皇节点打包索引（7 点 * 3 坐标）：0头, 1左角, 2右角, 3中脊, 4尾尖, 5左微翼尖, 6右微翼尖
   private static final int M_HEAD = 0, M_LH = 1, M_RH = 2, M_MID = 3, M_TAIL = 4, M_WL = 5, M_WR = 6, M_PT_COUNT = 7;

   private static final float[] CROWN_PEAK_RADII = {2.35F, 2.68F, 3.05F, 2.68F, 2.35F};

   static final class Form3Slot {
      int entityId = Integer.MIN_VALUE;
      int touchedSeq = -100;

      // 死黑蚀日球体世界坐标与缩放
      int eclipseUpdatedSeq = -100;
      double eclipseCx, eclipseCy, eclipseCz;
      float eclipseRadius = 1.62F;
      float crownScale = 1.0F;

      // 5 段三维拱穹碎冕真实棘尖世界坐标（索引 0..4 与构建器一致）
      int crownPeaksUpdatedSeq = -100;
      int crownPeakCount;
      final double[] crownPeakPts = new double[CROWN_COUNT * 3];

      // 34 度倾斜三维吸积星环世界基（原点 + 正交平面右/前两轴 + 内外径）
      int accretionUpdatedSeq = -100;
      double ringCx, ringCy, ringCz;
      final Vector3f ringAxisX = new Vector3f(1.0F, 0.0F, 0.0F);
      final Vector3f ringAxisY = new Vector3f(0.0F, 0.0F, 1.0F);
      float ringInnerR = 1.88F;
      float ringOuterR = 3.70F;

      // 上半 228 度 8 龙珠世界坐标（索引 0..7）
      final int[] orbUpdatedSeq = new int[ORB_COUNT];
      final double[] orbPts = new double[ORB_COUNT * 3];

      // 地面 8 座悬浮黑曜神柱顶峰世界坐标（索引 0..7）
      final int[] pillarUpdatedSeq = new int[PILLAR_COUNT];
      final double[] pillarPts = new double[PILLAR_COUNT * 3];

      // 双侧 11m 黑曜巨翼实时骨骼快照（0=左翼, 1=右翼）
      int wingUpdatedSeq = -100;
      final float[] downImpulse = new float[2];
      final double[][] wingPts = new double[2][W_PT_COUNT * 3];

      // 7.4m 太古小龙皇实时骨骼快照与疾掠速度系数
      int miniUpdatedSeq = -100;
      float miniSpeedFactor01;
      boolean miniHasHead;
      final double[] miniPts = new double[M_PT_COUNT * 3];
      float miniFwdX, miniFwdY, miniFwdZ;

      // 大开大合呼吸节拍冷却
      int lastSkyStrikeTick = -100;
      final int[] lastGustTick = {-100, -100};
      final int[] lastRiftTick = {-100, -100};
      int lastSonicRingTick = -100;
      int lastMiniRiftTick = -100;
      int lastMiniBoltTick = -100;

      Form3Slot() { reset(Integer.MIN_VALUE); }

      void reset(int newEntityId) {
         this.entityId = newEntityId;
         this.touchedSeq = tickSeq;
         this.eclipseUpdatedSeq = this.crownPeaksUpdatedSeq = this.accretionUpdatedSeq = -100;
         this.wingUpdatedSeq = this.miniUpdatedSeq = -100;
         this.crownPeakCount = 0;
         this.miniSpeedFactor01 = 0.0F;
         this.miniHasHead = false;
         for (int i = 0; i < ORB_COUNT; i++) this.orbUpdatedSeq[i] = -100;
         for (int i = 0; i < PILLAR_COUNT; i++) this.pillarUpdatedSeq[i] = -100;
         this.lastSkyStrikeTick = this.lastSonicRingTick = this.lastMiniRiftTick = this.lastMiniBoltTick = -100;
         this.lastGustTick[0] = this.lastGustTick[1] = this.lastRiftTick[0] = this.lastRiftTick[1] = -100;
      }

      boolean hasRecentEclipse() { return (tickSeq - this.eclipseUpdatedSeq) <= ANCHOR_STALE_TICKS; }
      boolean hasRecentCrownPeaks() { return this.crownPeakCount >= 2 && (tickSeq - this.crownPeaksUpdatedSeq) <= ANCHOR_STALE_TICKS; }
      boolean hasRecentAccretion() { return (tickSeq - this.accretionUpdatedSeq) <= ANCHOR_STALE_TICKS; }
      boolean hasRecentOrb(int idx) { return idx >= 0 && idx < ORB_COUNT && (tickSeq - this.orbUpdatedSeq[idx]) <= ANCHOR_STALE_TICKS; }
      boolean hasRecentPillar(int idx) { return idx >= 0 && idx < PILLAR_COUNT && (tickSeq - this.pillarUpdatedSeq[idx]) <= ANCHOR_STALE_TICKS; }
      boolean hasRecentWings() { return (tickSeq - this.wingUpdatedSeq) <= ANCHOR_STALE_TICKS; }
      boolean hasRecentMini() { return (tickSeq - this.miniUpdatedSeq) <= ANCHOR_STALE_TICKS; }
   }

   private static final Form3Slot[] SLOTS = new Form3Slot[MAX_PLAYERS];
   private static final double[] TMP_P0 = new double[3];
   private static final double[] TMP_P1 = new double[3];
   private static final double[] TMP_EC = new double[5];
   private static final Vector3f TMP_V0 = new Vector3f();
   private static final Vector3f TMP_OUT = new Vector3f();
   private static final Vector3f TMP_DOWN = new Vector3f();
   private static final Vector3f TMP_BACK = new Vector3f();
   private static final Vector3f TMP_AXIS = new Vector3f();
   private static final Vector3f TMP_SWEEP = new Vector3f();
   private static final Vector3f TMP_RING_X = new Vector3f();
   private static final Vector3f TMP_RING_Y = new Vector3f();
   private static final Vector3f UP_AXIS = new Vector3f(0.0F, 1.0F, 0.0F);
   private static int tickSeq;
   private static int rngState = 0x3B91E4D7;

   static {
      for (int i = 0; i < MAX_PLAYERS; i++) SLOTS[i] = new Form3Slot();
   }

   private NightfallPresenceForm3Vfx() {}

   static void clear() {
      for (Form3Slot slot : SLOTS) slot.reset(Integer.MIN_VALUE);
   }

   static void advanceTick() {
      tickSeq++;
   }

   // ─── 构建器与地阵上报的 7 个无分配三态实时锚点方法 ───

   /** 记录三态高悬死黑蚀日球心、半径与碎冕缩放系数（相机相对坐标）。 */
   static void recordForm3Eclipse(int entityId, float cx, float cy, float cz, float radius, float crownScale, Vec3 cam) {
      if (cam == null) return;
      Form3Slot slot = acquireSlot(entityId);
      slot.eclipseUpdatedSeq = tickSeq;
      slot.eclipseCx = cam.x + cx;
      slot.eclipseCy = cam.y + cy;
      slot.eclipseCz = cam.z + cz;
      slot.eclipseRadius = Math.max(0.35F, radius);
      slot.crownScale = Mth.clamp(crownScale, 0.14F, 1.50F);
   }

   /** 记录三态三维拱穹碎冕真实 3D 棘尖坐标（相机相对坐标，消除双侧手算角度反转）。 */
   static void recordForm3CrownPeaks(int entityId, Vector3f[] peaksRel, int count, Vec3 cam) {
      if (cam == null || peaksRel == null || count <= 0) return;
      Form3Slot slot = acquireSlot(entityId);
      int n = Math.min(Math.min(count, peaksRel.length), CROWN_COUNT);
      for (int i = 0; i < n; i++) {
         Vector3f p = peaksRel[i];
         if (p != null) putPt3(slot.crownPeakPts, i, p, cam);
      }
      slot.crownPeakCount = n;
      slot.crownPeaksUpdatedSeq = tickSeq;
   }

   /** 记录三态倾斜 34 度三维吸积星环的相机相对局部矩阵与内外径（局部 XZ 平面或 XY 平面自动兼容）。 */
   static void recordForm3AccretionFrame(int entityId, Matrix4f ringMatRel, float innerR, float outerR, Vec3 cam) {
      if (cam == null || ringMatRel == null) return;
      Form3Slot slot = acquireSlot(entityId);
      ringMatRel.transformPosition(0.0F, 0.0F, 0.0F, TMP_V0);
      slot.ringCx = cam.x + TMP_V0.x;
      slot.ringCy = cam.y + TMP_V0.y;
      slot.ringCz = cam.z + TMP_V0.z;
      ringMatRel.transformDirection(1.0F, 0.0F, 0.0F, slot.ringAxisX);
      safeNormalize(slot.ringAxisX, 1.0F, 0.0F, 0.0F);
      // 倾斜盘面在局部 XZ 平面展开（旋转后 Y 为法向、X/Z 为盘面双正交基）
      ringMatRel.transformDirection(0.0F, 0.0F, 1.0F, slot.ringAxisY);
      orthoAgainst(slot.ringAxisY, slot.ringAxisX);
      slot.ringInnerR = Math.max(0.30F, innerR);
      slot.ringOuterR = Math.max(slot.ringInnerR + 0.15F, outerR);
      slot.accretionUpdatedSeq = tickSeq;
   }

   /** 记录三态上半 228 度广弧单枚龙珠坐标（索引 0..7，相机相对坐标）。 */
   static void recordForm3Orb(int entityId, int idx0to7, float rx, float ry, float rz, Vec3 cam) {
      if (cam == null || idx0to7 < 0 || idx0to7 >= ORB_COUNT) return;
      Form3Slot slot = acquireSlot(entityId);
      slot.orbUpdatedSeq[idx0to7] = tickSeq;
      int o = idx0to7 * 3;
      slot.orbPts[o] = cam.x + rx; slot.orbPts[o + 1] = cam.y + ry; slot.orbPts[o + 2] = cam.z + rz;
   }

   /** 记录三态地面 8 座悬浮黑曜神柱单座顶峰坐标（索引 0..7，相机相对坐标）。 */
   static void recordForm3PillarTip(int entityId, int idx0to7, float rx, float ry, float rz, Vec3 cam) {
      if (cam == null || idx0to7 < 0 || idx0to7 >= PILLAR_COUNT) return;
      Form3Slot slot = acquireSlot(entityId);
      slot.pillarUpdatedSeq[idx0to7] = tickSeq;
      int o = idx0to7 * 3;
      slot.pillarPts[o] = cam.x + rx; slot.pillarPts[o + 1] = cam.y + ry; slot.pillarPts[o + 2] = cam.z + rz;
   }

   /** 拷贝三态双侧 11m 黑曜巨翼实时骨骼节点至世界坐标槽位。 */
   static void recordForm3WingPair(
      int entityId, DraconicWingMesh leftWing, DraconicWingMesh rightWing,
      float downImpulseL, float downImpulseR, Vec3 cam
   ) {
      if (cam == null || leftWing == null || rightWing == null) return;
      Form3Slot slot = acquireSlot(entityId);
      slot.wingUpdatedSeq = tickSeq;
      slot.downImpulse[0] = Mth.clamp(downImpulseL, 0.0F, 1.0F);
      slot.downImpulse[1] = Mth.clamp(downImpulseR, 0.0F, 1.0F);
      copyWingSide(slot.wingPts[0], leftWing, cam);
      copyWingSide(slot.wingPts[1], rightWing, cam);
   }

   /** 拷贝三态 7.4m 太古小龙皇实时骨骼节点与疾掠速度系数（相机相对坐标）。 */
   static void recordForm3MiniEmperor(int entityId, DraconicSpineBuilder spine, float speedFactor01, Vec3 cam) {
      if (cam == null || spine == null || spine.frameCount() < 3) return;
      Form3Slot slot = acquireSlot(entityId);
      slot.miniUpdatedSeq = tickSeq;
      slot.miniSpeedFactor01 = Mth.clamp(speedFactor01, 0.0F, 1.0F);
      double[] pts = slot.miniPts;
      int n = spine.frameCount();

      putPt3(pts, M_TAIL, spine.tailTipRel(), cam);
      putPt3(pts, M_MID, spine.pointAt(Math.min(n - 1, n / 2)), cam);
      Vector3f tang0 = spine.tangentAt(0);
      slot.miniFwdX = -tang0.x; slot.miniFwdY = -tang0.y; slot.miniFwdZ = -tang0.z;

      int shIdx = Math.min(n - 2, Math.max(1, n / 6));
      Vector3f sh = spine.pointAt(shIdx), bi = spine.binormalAt(shIdx), up = spine.normalAt(shIdx);
      pts[M_WL * 3] = cam.x + sh.x - bi.x * 0.85F + up.x * 0.20F;
      pts[M_WL * 3 + 1] = cam.y + sh.y - bi.y * 0.85F + up.y * 0.20F;
      pts[M_WL * 3 + 2] = cam.z + sh.z - bi.z * 0.85F + up.z * 0.20F;
      pts[M_WR * 3] = cam.x + sh.x + bi.x * 0.85F + up.x * 0.20F;
      pts[M_WR * 3 + 1] = cam.y + sh.y + bi.y * 0.85F + up.y * 0.20F;
      pts[M_WR * 3 + 2] = cam.z + sh.z + bi.z * 0.85F + up.z * 0.20F;

      slot.miniHasHead = spine.hasHeadAnchors();
      if (slot.miniHasHead) {
         putPt3(pts, M_HEAD, spine.headCenterRel(), cam);
         putPt3(pts, M_LH, spine.leftHornTipRel(), cam);
         putPt3(pts, M_RH, spine.rightHornTipRel(), cam);
      }
   }

   /** 供 {@link NightfallPresenceForm3Pass} 读取指定玩家三态蚀日中心、半径与碎冕缩放（输出 5 元素数组）。 */
   static void resolveEclipseParams(int entityId, NightfallPresencePhysics p, double[] out5) {
      resolveEclipse(findSlot(entityId), p.basis, p.clearance(), 1.0F - 0.14F * p.mountFactor(), out5);
   }

   // ─── 每 tick：秩序天劫雷链、10~13m 节奏型灭世雷柱、外域压境浓墨岚、重墨骨弯月大弧与外旋星穹流线粒子 ───

   static void emitForm3Atmosphere(
      NightfallPresenceController.TrackedEntry entry, NightfallPresencePhysics p,
      float strength, float f5Vis, GpuParticles particles
   ) {
      Form3Slot slot = acquireSlot(entry.entityId);
      NightfallPresenceSpecs.BackBasis b = p.basis;
      float cl = p.clearance();
      boolean caveFolded = cl <= 0.55F;
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float hover = Mth.clamp(p.hoverSpring.value, 0.0F, 1.0F);
      float mountScale = 1.0F - 0.14F * p.mountFactor();
      resolveEclipse(slot, b, cl, mountScale, TMP_EC);
      double ecx = TMP_EC[0], ecy = TMP_EC[1], ecz = TMP_EC[2];
      float eclipseR = (float)TMP_EC[3], crownSc = (float)TMP_EC[4];
      float safeR = eclipseR * ECLIPSE_EXCLUDE_MUL;
      float floorScale = form3FloorScale(cl, mountScale);
      float hScale = (0.24F + 0.76F * cl * cl) * mountScale;

      // 1. 巨翼重墨骨弯月大弧（Mode 3）、漆黑虚空爪痕（Mode 4）与稀疏黑曜碎鳞（Mode 5）
      if (slot.hasRecentWings()) {
         emitWingStorm(slot, b, ecx, ecy, ecz, safeR, cl, caveFolded, combat, hover, strength, f5Vis);
      }

      // 2. 7.4m 太古小龙皇双角/尾尖流丝 + 疾掠瞬间（speedFactor01 > 0.60）音爆环/龙脊主雷/狭长空间裂痕
      if (slot.hasRecentMini()) {
         emitMiniEmperorVfx(entry.entityId, slot, b, ecx, ecy, ecz, eclipseR, safeR, cl, caveFolded, combat, strength, f5Vis);
      }

      // 3. 秩序外周天劫雷链（同屏控在 4~6 条，避开死黑蚀日球心禁区与 F5 背面视线走廊）
      if (f5Vis > 0.38F && ((tickSeq + entry.entityId) & 1) == 0) {
         emitOrderlyLightningChain(
            slot, b, ecx, ecy, ecz, eclipseR, safeR, crownSc, floorScale, caveFolded, combat, strength, f5Vis
         );
      }

      // 4. 节奏型 10~13m 擎天灭世主雷柱（常态 18~22t / 战斗 10~12t，拉开大开大合呼吸节拍）
      int strikeCd = caveFolded ? 28 : (combat > 0.35F ? 11 : 20);
      if (f5Vis > 0.42F && (tickSeq - slot.lastSkyStrikeTick) >= strikeCd) {
         slot.lastSkyStrikeTick = tickSeq;
         spawnApocalypseSkyStrike(
            b, ecx, ecy, ecz, eclipseR, safeR, floorScale, hScale, caveFolded, combat, strength * f5Vis, particles
         );
      }

      // 5. 外域长拖尾粒子流（VELOCITY_STREAK，绕神域外缘与翼尖运动，避开蚀日球心禁区）
      emitOuterStreamParticles(
         slot, b, ecx, ecy, ecz, safeR, floorScale, hScale, caveFolded, combat, strength, particles
      );

      // 6. 外域贴地浓黑压境墨岚（r=4.0~6.2m，高黑芯深靛紫暗边；矿洞态按 0.55x 缩尺降频保持视野清晰）
      int smokePeriod = caveFolded ? 4 : 2;
      if (f5Vis > 0.38F && ((tickSeq + entry.entityId * 3) % smokePeriod) == 0) {
         float ang = pickNonFrontAngle(b);
         float rad = (caveFolded ? (0.86F + nextFloat() * 0.22F) : ((4.00F + nextFloat() * 2.20F) * floorScale));
         double sx = b.feetX + Mth.cos(ang) * rad;
         double sy = b.feetY + (caveFolded ? (0.18D + nextFloat() * 0.22D) : (0.32D + nextFloat() * 0.95D));
         double sz = b.feetZ + Mth.sin(ang) * rad;
         if (!insideSphere(sx, sy, sz, ecx, ecy, ecz, safeR)) {
            float size = caveFolded ? (0.40F + nextFloat() * 0.16F) : ((1.40F + nextFloat() * 0.80F) * Math.max(0.55F, floorScale));
            float smokeAlpha = caveFolded
               ? (0.36F + nextFloat() * 0.08F) * strength * f5Vis
               : (0.72F + nextFloat() * 0.10F) * strength * f5Vis;
            NightfallAtmosphereEmitter.INSTANCE.spawnDarkSmoke(
               sx, sy, sz,
               (nextFloat() - 0.5F) * 0.022F, (caveFolded ? 0.008F : 0.015F) + nextFloat() * 0.012F, (nextFloat() - 0.5F) * 0.022F,
               size, caveFolded ? 0.012F : 0.022F, smokeAlpha, caveFolded ? 22 : 34, 0.98F
            );
         }
      }
   }

   private static void emitWingStorm(
      Form3Slot slot, NightfallPresenceSpecs.BackBasis b,
      double ecx, double ecy, double ecz, float safeR,
      float cl, boolean caveFolded, float combat, float hover, float strength, float f5Vis
   ) {
      if (f5Vis <= 0.42F) return;
      float wScale = Mth.clamp(0.32F + 0.68F * cl * cl, 0.32F, 1.0F);

      for (int side = 0; side < 2; side++) {
         double[] wp = slot.wingPts[side];
         float sideSign = (side == 0) ? -1.0F : 1.0F;
         float imp = slot.downImpulse[side];

         TMP_OUT.set(
            (float)(wp[W_TIP0 * 3] - wp[W_SH * 3]),
            (float)(wp[W_TIP0 * 3 + 1] - wp[W_SH * 3 + 1]),
            (float)(wp[W_TIP0 * 3 + 2] - wp[W_SH * 3 + 2])
         );
         safeNormalize(TMP_OUT, b.right.x * sideSign, 0.16F, b.back.z * 0.25F);
         TMP_DOWN.set(
            (float)(wp[W_FL * 3] - wp[W_WR * 3]),
            (float)(wp[W_FL * 3 + 1] - wp[W_WR * 3 + 1]),
            (float)(wp[W_FL * 3 + 2] - wp[W_WR * 3 + 2])
         );
         safeNormalize(TMP_DOWN, 0.0F, -1.0F, 0.0F);
         TMP_BACK.set(TMP_OUT).cross(TMP_DOWN).mul(-sideSign);
         safeNormalize(TMP_BACK, b.back.x, b.back.y, b.back.z);
         TMP_DOWN.set(TMP_BACK).cross(TMP_OUT).mul(-sideSign);
         safeNormalize(TMP_DOWN, 0.0F, -1.0F, 0.0F);

         if (!caveFolded) {
            // 1. 降频增幅的重墨骨弯月大弧（Mode 3，rEnd 4.5~5.2m，仅在最外翼尖顺风劈出，左右错拍保持画面疏朗）
            int gustCd = (combat > 0.35F || hover > 0.45F) ? 14 : 22;
            boolean sideOffsetReady = (slot.lastGustTick[side] > -50) || (((tickSeq + side * 6) % 12) == 0);
            if ((imp > 0.45F || combat > 0.45F || hover > 0.58F) && sideOffsetReady && (tickSeq - slot.lastGustTick[side]) >= gustCd) {
               slot.lastGustTick[side] = tickSeq;
               double gx = wp[W_TIP0 * 3] + TMP_OUT.x * 0.65D;
               double gy = wp[W_TIP0 * 3 + 1] - 0.18D;
               double gz = wp[W_TIP0 * 3 + 2] + TMP_BACK.z * 0.30D;
               if (!insideSphere(gx, gy, gz, ecx, ecy, ecz, safeR)) {
                  TMP_AXIS.set(TMP_OUT).mul(0.86F).fma(0.32F, TMP_DOWN).fma(0.38F, TMP_BACK);
                  safeNormalize(TMP_AXIS, b.right.x * sideSign, -0.32F, b.back.z * 0.35F);
                  TMP_SWEEP.set(TMP_DOWN).mul(-0.88F).fma(0.46F, TMP_BACK);
                  orthoAgainst(TMP_SWEEP, TMP_AXIS);
                  float vMul = 0.16F + 0.07F * combat;
                  NightfallWingStormVfx.INSTANCE.spawnPresenceCrescentGust(
                     gx, gy, gz, TMP_AXIS.x * vMul, TMP_AXIS.y * 0.11F - 0.025F, TMP_AXIS.z * vMul,
                     TMP_AXIS, TMP_SWEEP, 1.65F * wScale, (4.50F + 0.70F * combat) * wScale,
                     1.0F, ((tickSeq + side) % 4 == 0) ? 0.68F : 0.10F, (0.86F + 0.08F * combat) * strength * f5Vis, 18
                  );
               }
            }

            // 2. 翼尖克制利落的漆黑虚空紫焰空间爪痕（Mode 4）
            int riftCd = (combat > 0.35F) ? 14 : 22;
            if ((imp > 0.42F || combat > 0.40F) && (tickSeq - slot.lastRiftTick[side]) >= riftCd) {
               slot.lastRiftTick[side] = tickSeq;
               int pickO = (W_TIP0 + (((tickSeq + side) & 1) == 0 ? 0 : 2)) * 3;
               double off = 0.62D + nextFloat() * 0.48D;
               double rx = wp[pickO] + TMP_OUT.x * off + TMP_BACK.x * 0.25D;
               double ry = wp[pickO + 1] + (nextFloat() - 0.45F) * 0.55D;
               double rz = wp[pickO + 2] + TMP_OUT.z * off + TMP_BACK.z * 0.25D;
               if (!insideSphere(rx, ry, rz, ecx, ecy, ecz, safeR)) {
                  TMP_AXIS.set(TMP_OUT).mul(0.20F).fma(0.95F, TMP_DOWN).fma((nextFloat() - 0.5F) * 0.22F, TMP_BACK);
                  safeNormalize(TMP_AXIS, sideSign * 0.20F, -0.96F, 0.08F);
                  NightfallWingStormVfx.INSTANCE.spawnPresenceVoidRift(
                     rx, ry, rz, TMP_OUT.x * 0.022F, -0.008F, TMP_OUT.z * 0.022F, TMP_AXIS,
                     (0.84F + 0.24F * combat) * wScale, (1.35F + 0.32F * combat) * wScale,
                     (tickSeq + side) & 3, side == 1, 1.0F, 0.12F, 0.94F * strength * f5Vis, 17
                  );
               }
            }
         }

         // 3. 稀疏黑曜碎鳞（Mode 5，减量避免画面碎渣）
         if (((tickSeq + side) % 3) == 0) {
            int fIdx = (tickSeq + side * 2) % FINGER_COUNT;
            int o = (W_SC0 + fIdx) * 3;
            double sx = wp[o] + (nextFloat() - 0.5F) * 0.28D;
            double sy = wp[o + 1] + (nextFloat() - 0.5F) * 0.24D;
            double sz = wp[o + 2] + (nextFloat() - 0.5F) * 0.28D;
            if (!insideSphere(sx, sy, sz, ecx, ecy, ecz, safeR)) {
               float outSpd = caveFolded ? 0.04F : (0.11F + 0.09F * combat);
               NightfallWingStormVfx.INSTANCE.spawnPresenceObsidianShard(
                  sx, sy, sz, TMP_OUT.x * outSpd, TMP_OUT.y * outSpd - 0.05F - imp * 0.06F, TMP_OUT.z * outSpd,
                  0.006F, (0.17F + nextFloat() * 0.14F) * Math.max(0.50F, wScale), (tickSeq + side) & 3,
                  1.0F, (nextFloat() > 0.86F) ? 0.72F : 0.10F, 0.88F * strength * f5Vis, 20
               );
            }
         }
      }
   }

   private static void emitMiniEmperorVfx(
      int entityId, Form3Slot slot, NightfallPresenceSpecs.BackBasis b,
      double ecx, double ecy, double ecz, float eclipseR, float safeR,
      float cl, boolean caveFolded, float combat, float strength, float f5Vis
   ) {
      double[] mp = slot.miniPts;
      float surge01 = slot.miniSpeedFactor01;
      boolean dashing = surge01 > 0.60F;
      float wScale = Mth.clamp(0.36F + 0.64F * cl * cl, 0.36F, 1.0F);
      float spd = dashing ? 0.96F : (0.54F + 0.22F * combat);
      float tAlpha = (0.76F + 0.14F * surge01) * strength * Mth.clamp(f5Vis, 0.25F, 1.0F);
      int keyBase = 6000 + (entityId & 0xFF) * 16;

      // 仅保留双角与尾尖 3 条墨紫流丝，保持东方太古龙皇剪影清晰
      NightfallDragonVfxOverlay ov = NightfallDragonVfxOverlay.INSTANCE;
      ov.recordPresenceTrail(keyBase, mp[M_TAIL * 3], mp[M_TAIL * 3 + 1], mp[M_TAIL * 3 + 2],
         0.16F * wScale, 0.020F * wScale, 1.0F, 0.12F, spd, tAlpha, 0.19F);
      if (slot.miniHasHead) {
         ov.recordPresenceTrail(keyBase + 1, mp[M_LH * 3], mp[M_LH * 3 + 1], mp[M_LH * 3 + 2],
            0.068F * wScale, 0.010F * wScale, 1.0F, 0.28F, spd, tAlpha * 0.88F, 0.31F);
         ov.recordPresenceTrail(keyBase + 2, mp[M_RH * 3], mp[M_RH * 3 + 1], mp[M_RH * 3 + 2],
            0.068F * wScale, 0.010F * wScale, 1.0F, 0.28F, spd, tAlpha * 0.88F, 0.67F);
      }

      // 仅在 speedFactor01 > 0.60 疾掠瞬间触发：1 道切向音爆环 + 1 束龙脊主雷锋 + 尾后狭长空间裂痕
      if (dashing && f5Vis > 0.42F) {
         if ((tickSeq - slot.lastSonicRingTick) >= 10) {
            slot.lastSonicRingTick = tickSeq;
            int o = (slot.miniHasHead ? M_HEAD : M_MID) * 3;
            if (!insideSphere(mp[o], mp[o + 1], mp[o + 2], ecx, ecy, ecz, safeR)) {
               TMP_AXIS.set(slot.miniFwdX, slot.miniFwdY, slot.miniFwdZ);
               safeNormalize(TMP_AXIS, 0.0F, 0.0F, 1.0F);
               ov.spawnQiRing(new Vec3(mp[o], mp[o + 1], mp[o + 2]), TMP_AXIS,
                  0.44F * wScale, (caveFolded ? 1.05F : 2.10F) * wScale, 1.0F, 13, 0.72F * strength * f5Vis, 0.14F);
            }
         }
         if ((tickSeq - slot.lastMiniBoltTick) >= 4) {
            slot.lastMiniBoltTick = tickSeq;
            int o0 = (slot.miniHasHead ? M_HEAD : M_MID) * 3;
            if (!segmentBlocksEclipseView(
               b, mp[o0], mp[o0 + 1], mp[o0 + 2], mp[M_TAIL * 3], mp[M_TAIL * 3 + 1], mp[M_TAIL * 3 + 2],
               ecx, ecy, ecz, eclipseR, safeR
            )) {
               ov.spawnLightningBolt(
                  mp[o0], mp[o0 + 1], mp[o0 + 2], mp[M_TAIL * 3], mp[M_TAIL * 3 + 1], mp[M_TAIL * 3 + 2],
                  0.28F * wScale, 0.095F * wScale, 0.14F, 0.90F * strength * f5Vis, 4, false
               );
            }
         }
         if ((tickSeq - slot.lastMiniRiftTick) >= 14) {
            slot.lastMiniRiftTick = tickSeq;
            if (!insideSphere(mp[M_TAIL * 3], mp[M_TAIL * 3 + 1], mp[M_TAIL * 3 + 2], ecx, ecy, ecz, safeR)) {
               TMP_AXIS.set(slot.miniFwdX, slot.miniFwdY, slot.miniFwdZ);
               safeNormalize(TMP_AXIS, 0.0F, 1.0F, 0.0F);
               float sMul = caveFolded ? 0.48F : 1.0F;
               NightfallWingStormVfx.INSTANCE.spawnPresenceVoidRift(
                  mp[M_TAIL * 3], mp[M_TAIL * 3 + 1], mp[M_TAIL * 3 + 2],
                  -TMP_AXIS.x * 0.03F, -TMP_AXIS.y * 0.03F, -TMP_AXIS.z * 0.03F,
                  TMP_AXIS, 0.40F * wScale * sMul, 1.45F * wScale * sMul, (tickSeq / 14) & 3, (tickSeq & 1) == 0,
                  1.0F, 0.12F, 0.90F * strength * f5Vis, 14
               );
            }
         }
      }
   }

   /**
    * 秩序外周天劫雷链（每 2 tick 发射 1~2 条、寿命 5 tick，同屏常驻控在 4~6 条）：
    * 路线 A：拱穹碎冕真实棘尖 <-> 同侧对应龙珠（消除索引反向，避免横穿死黑球心）；
    * 路线 B：11m 巨翼腕峰/主指尖 <-> 同侧高耸黑曜神柱顶峰大跨度天劫落差主雷。
    */
   private static void emitOrderlyLightningChain(
      Form3Slot slot, NightfallPresenceSpecs.BackBasis b,
      double ecx, double ecy, double ecz, float eclipseR, float safeR, float crownSc, float floorScale,
      boolean caveFolded, float combat, float strength, float f5Vis
   ) {
      int boltN = (!caveFolded && combat > 0.40F) ? 2 : 1;
      float wScale = Mth.clamp(0.42F + 0.58F * crownSc, 0.42F, 1.10F);

      for (int k = 0; k < boltN; k++) {
         boolean wingToPillar = ((tickSeq / 2 + k) & 1) == 1 && slot.hasRecentWings();
         boolean valid = false;
         float boltGold = ((tickSeq + k * 3) % 7 == 0) ? 0.78F : 0.06F;

         if (wingToPillar) {
            // 巨翼高耸腕峰或主指尖 <-> 同侧外围高耸黑曜神柱顶峰（仅同侧相连，不跨左右翼）
            int side = ((tickSeq / 4) + k) & 1;
            int wNode = ((tickSeq & 4) == 0) ? W_WR : W_TIP0;
            copyPt3(slot.wingPts[side], wNode, TMP_P0);
            if (pickSameSidePillar(slot, b, side == 1, TMP_P1)) {
               valid = true;
            } else {
               copyPt3(slot.wingPts[side], W_EL, TMP_P0);
               copyPt3(slot.wingPts[side], W_TIP0, TMP_P1);
               valid = true;
            }
         } else {
            // 碎冕真实 3D 棘尖 <-> 与其空间距离最近的同侧龙珠（不跨中轴连线）
            int peakIdx = (tickSeq / 2 + k) % CROWN_COUNT;
            resolveCrownPeak(slot, b, ecx, ecy, ecz, crownSc, peakIdx, TMP_P0);
            if (pickNearestOrb(slot, b, ecx, ecy, ecz, crownSc, TMP_P0, TMP_P1)) {
               valid = true;
            }
         }

         if (valid && !segmentBlocksEclipseView(
            b, TMP_P0[0], TMP_P0[1], TMP_P0[2], TMP_P1[0], TMP_P1[1], TMP_P1[2],
            ecx, ecy, ecz, eclipseR, safeR
         )) {
            float boltW = (0.095F + 0.038F * combat) * wScale * (caveFolded ? 0.65F : 1.0F);
            float jitter = (0.34F + 0.16F * combat) * Math.max(0.45F, floorScale);
            NightfallDragonVfxOverlay.INSTANCE.spawnLightningBolt(
               TMP_P0[0], TMP_P0[1], TMP_P0[2], TMP_P1[0], TMP_P1[1], TMP_P1[2],
               jitter, boltW, boltGold, 0.90F * strength * f5Vis, 5, true
            );
         }
      }
   }

   /** 节奏型 10~13m 擎天灭世主雷柱 + 落点浓黑焦烟环 + 深黑紫裂地波（goldBias<=0.08）+ 漆黑空间爪痕 + 碎块。 */
   private static void spawnApocalypseSkyStrike(
      NightfallPresenceSpecs.BackBasis b, double ecx, double ecy, double ecz, float eclipseR, float safeR,
      float floorScale, float hScale, boolean caveFolded, float combat, float alpha, GpuParticles particles
   ) {
      float ang = pickNonFrontAngle(b);
      float ca = Mth.cos(ang), sa = Mth.sin(ang);
      float strikeR = caveFolded
         ? (0.92F + nextFloat() * 0.24F)
         : ((4.25F + nextFloat() * 0.65F) * floorScale);
      double gx = b.feetX + ca * strikeR, gy = b.feetY + 0.12D, gz = b.feetZ + sa * strikeR;

      float skyH = caveFolded ? (2.00F + nextFloat() * 0.20F) : ((10.2F + nextFloat() * 2.8F) * hScale);
      double spread = caveFolded ? 0.30D : (1.20D * floorScale);
      double sx = gx + (nextFloat() - 0.5F) * spread, sy = b.feetY + skyH, sz = gz + (nextFloat() - 0.5F) * spread;
      if (segmentBlocksEclipseView(b, sx, sy, sz, gx, gy, gz, ecx, ecy, ecz, eclipseR, safeR)) {
         return;
      }

      float wScale = Mth.clamp(0.46F + 0.54F * floorScale, 0.46F, 1.15F);
      float mainGold = (nextFloat() > 0.84F) ? 0.72F : 0.06F;

      // 单道宏伟擎天主雷柱（带自然分叉，不再乱叠双柱）
      NightfallDragonVfxOverlay.INSTANCE.spawnLightningBolt(
         sx, sy, sz, gx, gy, gz, 0.58F * wScale, (0.21F + 0.04F * combat) * wScale, mainGold, 0.96F * alpha, 7, true
      );

      // 落点深黑紫裂地冲击波（goldBias <= 0.08，避免草地上出现泥黄色环）
      NightfallDragonVfxOverlay.INSTANCE.spawnQiRing(
         new Vec3(gx, gy + 0.06D, gz), UP_AXIS,
         0.48F * floorScale, (caveFolded ? 1.05F : 2.65F) * floorScale, 1.0F, 15, 0.78F * alpha, 0.06F
      );

      // 落点浓黑裂地焦烟（压暗亮绿草地衬托裂地紫波；矿洞态按 0.55x 缩尺降浓）
      int smokeN = caveFolded ? 1 : 4;
      for (int i = 0; i < smokeN; i++) {
         float fa = (i / (float)smokeN) * TAU + nextFloat() * 0.6F;
         NightfallAtmosphereEmitter.INSTANCE.spawnDarkSmoke(
            gx + Mth.cos(fa) * 0.55D, gy + 0.28D, gz + Mth.sin(fa) * 0.55D,
            Mth.cos(fa) * 0.045F, 0.025F + nextFloat() * 0.022F, Mth.sin(fa) * 0.045F,
            (caveFolded ? 0.40F : 1.35F) * Math.max(0.50F, floorScale), 0.028F,
            (caveFolded ? 0.42F : 0.78F) * alpha, caveFolded ? 20 : 28, 0.96F
         );
      }

      if (!caveFolded) {
         TMP_AXIS.set(ca * 0.24F, 0.96F, sa * 0.24F).normalize();
         NightfallWingStormVfx.INSTANCE.spawnPresenceVoidRift(
            gx, gy + 1.45D * hScale, gz, ca * 0.014F, 0.018F, sa * 0.014F,
            TMP_AXIS, 0.82F * floorScale, 1.65F * hScale, (int)(nextFloat() * 3.999F), nextFloat() < 0.5F,
            1.0F, 0.08F, 0.94F * alpha, 18
         );
      }

      // 落点黑曜碎块与少量长拖尾深紫流线
      int count = caveFolded ? 3 : 6;
      for (int i = 0; i < count; i++) {
         float fa = (i / (float)count) * TAU + nextFloat() * 0.35F;
         float fc = Mth.cos(fa), fs = Mth.sin(fa);
         float spd = (caveFolded ? 0.06F : 0.14F) + nextFloat() * 0.10F;
         NightfallWingStormVfx.INSTANCE.spawnPresenceObsidianShard(
            gx, gy + 0.24D, gz, fc * spd, 0.18F + nextFloat() * 0.14F, fs * spd,
            0.012F, (0.17F + nextFloat() * 0.10F) * wScale, i & 3, 1.0F, (i == 0 ? 0.72F : 0.08F), 0.92F * alpha, 20 + (i % 6)
         );
         int rgb = (i == 0) ? 0xD99824 : 0x7A24F0;
         particles.spawn(
            gx, gy + 0.22D, gz, fc * (0.24F + nextFloat() * 0.14F), 0.18F + nextFloat() * 0.18F, fs * (0.24F + nextFloat() * 0.14F),
            gx, gy + 1.0D, gz, 0.0F, 1.0F, 0.0F, 0.0F, 0.036F, 2.65F, rgb, 2.8F * alpha, 11 + (i % 5),
            GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.VELOCITY_STREAK
         );
      }
   }

   /** 外域长拖尾流线粒子：深靛紫与少量暗金，避开死黑蚀日球心禁区。 */
   private static void emitOuterStreamParticles(
      Form3Slot slot, NightfallPresenceSpecs.BackBasis b,
      double ecx, double ecy, double ecz, float safeR,
      float floorScale, float hScale, boolean caveFolded, float combat, float strength, GpuParticles particles
   ) {
      int pCount = caveFolded ? 2 : (combat > 0.35F ? 5 : 4);
      for (int i = 0; i < pCount; i++) {
         double wx, wy, wz;
         float vx, vy, vz;
         boolean fromWing = (i == 0 && slot.hasRecentWings() && !caveFolded);
         if (fromWing) {
            int side = (tickSeq + i) & 1;
            double[] wp = slot.wingPts[side];
            int fIdx = (tickSeq + i) % 3;
            int o = (W_TIP0 + fIdx) * 3;
            wx = wp[o] + (nextFloat() - 0.5F) * 0.30D;
            wy = wp[o + 1] + (nextFloat() - 0.5F) * 0.24D;
            wz = wp[o + 2] + (nextFloat() - 0.5F) * 0.30D;
            float sideSign = (side == 0) ? -1.0F : 1.0F;
            vx = b.right.x * (sideSign * 0.14F) + b.back.x * 0.08F;
            vy = 0.04F + nextFloat() * 0.05F;
            vz = b.right.z * (sideSign * 0.14F) + b.back.z * 0.08F;
         } else {
            // 沿 r=4.0~5.8m 外域避正前螺旋缓升，避开蚀日前景
            float ang = pickNonFrontAngle(b);
            float rad = caveFolded ? (0.95F + nextFloat() * 0.25F) : ((4.00F + nextFloat() * 1.80F) * floorScale);
            float ca = Mth.cos(ang), sa = Mth.sin(ang);
            wx = b.feetX + ca * rad;
            wy = b.feetY + (0.25D + nextFloat() * 3.10D) * hScale;
            wz = b.feetZ + sa * rad;
            vx = -sa * 0.085F;
            vy = 0.095F + nextFloat() * 0.065F;
            vz = ca * 0.085F;
         }

         if (insideSphere(wx, wy, wz, ecx, ecy, ecz, safeR)) {
            continue;
         }
         boolean goldAccent = (nextFloat() > 0.86F);
         int rgb = goldAccent ? 0xD69422 : (nextFloat() > 0.45F ? 0x6D1EE8 : 0x8F34FA);
         particles.spawn(
            wx, wy, wz, vx, vy, vz,
            b.feetX, b.feetY + 1.80D * hScale, b.feetZ, 0.0F, 1.0F, 0.0F,
            0.0F, 0.028F + nextFloat() * 0.016F, 2.75F,
            rgb, (2.25F + combat * 0.75F) * strength, 18 + (int)(nextFloat() * 14.0F),
            GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.VELOCITY_STREAK
         );
      }
   }

   /** 每渲染帧同步三态主导形态（已砍除全部白昼发灰橡胶丝带与堆叠翼尖拖带）。 */
   static void submitFrameHelices(FxFrame frame, Collection<NightfallPresenceController.TrackedEntry> entries, float cfgAlpha) {
      if (frame == null || entries == null || entries.isEmpty() || cfgAlpha <= 0.05F) return;
      boolean anyForm3 = false, anyCombat = false;
      for (NightfallPresenceController.TrackedEntry entry : entries) {
         if (entry.player == null || entry.player.isRemoved() || !entry.player.isAlive() || entry.simplifiedLod) continue;
         NightfallPresencePhysics p = entry.physics;
         if (p.finalFormWeight() > 0.18F && p.effectiveAlpha() * cfgAlpha > 0.10F) {
            anyForm3 = true;
            anyCombat |= p.combatSpring.value > 0.35F;
         }
      }
      if (anyForm3) {
         NightfallDragonVfxOverlay.INSTANCE.setPresenceDominantForm(1.0F, anyCombat);
      }
   }

   // ─── RibbonParticles：3~4 条贴合 34 度倾斜吸积星环外缘切向滑行的引力流光弧 ───

   static void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      if (frame == null || ribbons == null) return;
      NightfallConfigSnapshot cfg = NightfallConfigSnapshot.current();
      float cfgAlpha = cfg.presenceAlpha();
      if (!cfg.rendererEnabled() || !cfg.presenceEnabled() || cfgAlpha <= 0.05F) return;
      Collection<NightfallPresenceController.TrackedEntry> entries = NightfallPresenceController.INSTANCE.trackedEntries();
      if (entries.isEmpty()) return;

      int processed = 0;
      for (NightfallPresenceController.TrackedEntry entry : entries) {
         if (processed >= MAX_PLAYERS) break;
         if (entry.player == null || entry.player.isRemoved() || !entry.player.isAlive() || entry.simplifiedLod) continue;
         NightfallPresencePhysics p = entry.physics;
         float w2 = p.finalFormWeight(), eff = p.effectiveAlpha() * cfgAlpha;
         if (w2 <= 0.20F || eff <= 0.12F) continue;
         collectAccretionOrbitRibbons(frame, ribbons, entry, p, eff * w2 * p.f5NearFadeVis());
         processed++;
      }
   }

   private static void collectAccretionOrbitRibbons(
      FxFrame frame, RibbonParticles ribbons, NightfallPresenceController.TrackedEntry entry,
      NightfallPresencePhysics p, float alpha
   ) {
      if (alpha <= 0.04F) return;
      Form3Slot slot = findSlot(entry.entityId);
      NightfallPresenceSpecs.BackBasis b = p.basis;
      float cl = p.clearance(), mountScale = 1.0F - 0.14F * p.mountFactor();
      resolveEclipse(slot, b, cl, mountScale, TMP_EC);
      double rcx, rcy, rcz;
      float innerR, outerR;
      if (slot != null && slot.hasRecentAccretion()) {
         rcx = slot.ringCx; rcy = slot.ringCy; rcz = slot.ringCz;
         TMP_RING_X.set(slot.ringAxisX);
         TMP_RING_Y.set(slot.ringAxisY);
         innerR = slot.ringInnerR;
         outerR = slot.ringOuterR;
      } else {
         // 兜底：与建筑师约定的 pitch=+34°, roll=-12° 倾斜星环平面保持一致
         float crownSc = (float)TMP_EC[4];
         rcx = TMP_EC[0]; rcy = TMP_EC[1]; rcz = TMP_EC[2];
         float pSin = Mth.sin(34.0F * Mth.DEG_TO_RAD), pCos = Mth.cos(34.0F * Mth.DEG_TO_RAD);
         float rSin = Mth.sin(-12.0F * Mth.DEG_TO_RAD), rCos = Mth.cos(-12.0F * Mth.DEG_TO_RAD);
         TMP_RING_X.set(b.left).mul(rCos).fma(rSin, b.up).normalize();
         TMP_RING_Y.set(b.forward).mul(pCos).fma(-pSin, b.up).normalize();
         orthoAgainst(TMP_RING_Y, TMP_RING_X);
         innerR = 1.88F * crownSc;
         outerR = 3.70F * crownSc;
      }

      float minArcR = Math.max(innerR * 1.12F, (float)TMP_EC[3] * ECLIPSE_EXCLUDE_MUL);
      float maxArcR = Math.max(minArcR + 0.18F, outerR * 1.02F);
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float t = p.periodicTimeSec();

      // 4 条长幅切向引力弧沿倾斜星环外域公转（3 条深靛帝紫 + 1 条细古暗金）
      int strands = (cl <= 0.55F) ? 2 : 4;
      int segs = 14;
      for (int s = 0; s < strands; s++) {
         float frac = (s + 0.5F) / strands;
         float orbitR = Mth.lerp(frac, minArcR, maxArcR);
         float speed = (s == 0 ? 0.52F : (0.42F - s * 0.04F)) * (1.0F + 0.28F * combat);
         float startAng = t * speed + s * (TAU / strands) + (entry.entityId & 7) * 0.43F;
         float arcSpan = (s == 0) ? 1.55F : 1.85F;
         boolean goldStrand = (s == 0);
         int rgb = goldStrand ? 0xD89824 : ((s & 1) == 1 ? 0x7420EE : 0x9238FF);
         float emit = (goldStrand ? 2.15F : 2.25F) + combat * 0.70F;
         float halfW = (goldStrand ? 0.018F : 0.025F) * (0.55F + 0.45F * cl);
         float lineAlpha = alpha * (goldStrand ? 0.56F : 0.52F);

         float prevX = 0.0F, prevY = 0.0F, prevZ = 0.0F;
         for (int k = 0; k <= segs; k++) {
            float u = k / (float)segs;
            float a = startAng + u * arcSpan;
            float rMod = orbitR * (1.0F + 0.035F * Mth.sin(u * Mth.PI * 2.0F - t * 2.0F));
            float ca = Mth.cos(a) * rMod, sa = Mth.sin(a) * rMod;
            float px = (float)(rcx - frame.camera.x) + TMP_RING_X.x * ca + TMP_RING_Y.x * sa;
            float py = (float)(rcy - frame.camera.y) + TMP_RING_X.y * ca + TMP_RING_Y.y * sa;
            float pz = (float)(rcz - frame.camera.z) + TMP_RING_X.z * ca + TMP_RING_Y.z * sa;
            if (k > 0) {
               float u0 = (k - 1) / (float)segs;
               float e0 = Mth.sin(Mth.PI * u0), e1 = Mth.sin(Mth.PI * u);
               ribbons.addSegmentRel(
                  prevX, prevY, prevZ, halfW * (0.28F + 0.72F * e0), lineAlpha * e0, u0,
                  px, py, pz, halfW * (0.28F + 0.72F * e1), lineAlpha * e1, u,
                  rgb, emit, RibbonParticles.Style.CELESTIAL_SIPHON, 0.17F + s * 0.21F
               );
            }
            prevX = px; prevY = py; prevZ = pz;
         }
      }
   }

   // ─── 内部几何、球心禁区判定与槽位辅助 ───

   private static boolean insideSphere(double x, double y, double z, double cx, double cy, double cz, float r) {
      double dx = x - cx, dy = y - cy, dz = z - cz;
      return (dx * dx + dy * dy + dz * dz) < (double)r * (double)r;
   }

   /** 判定线段 AB 是否侵入蚀日球心禁区、跨左右中轴或穿过 F5 背面蚀日走廊（|x| < 1.85*R）。 */
   private static boolean segmentBlocksEclipseView(
      NightfallPresenceSpecs.BackBasis b, double ax, double ay, double az, double bx, double by, double bz,
      double ecx, double ecy, double ecz, float eclipseR, float safeR
   ) {
      if (segmentHitsSphere(ax, ay, az, bx, by, bz, ecx, ecy, ecz, safeR)) return true;
      double lax = ax - ecx, laz = az - ecz, lbx = bx - ecx, lbz = bz - ecz;
      double xa = lax * b.right.x + laz * b.right.z, xb = lbx * b.right.x + lbz * b.right.z;
      double ya = ay - ecy, yb = by - ecy;
      double ba = lax * b.back.x + laz * b.back.z, bb = lbx * b.back.x + lbz * b.back.z;
      double bandX = eclipseR * 1.85D, bandY = eclipseR * 1.35D;
      if (xa * xb < -0.04D && Math.min(ya, yb) < bandY && Math.max(ya, yb) > -bandY) return true;
      for (int s = 0; s <= 4; s++) {
         double u = s * 0.25D;
         if ((ba + (bb - ba) * u) > 0.10D && Math.abs(xa + (xb - xa) * u) < bandX && Math.abs(ya + (yb - ya) * u) < bandY) return true;
      }
      return false;
   }

   /** 判定线段 AB 是否侵入死黑蚀日球心禁区（半径 r）。 */
   private static boolean segmentHitsSphere(
      double ax, double ay, double az, double bx, double by, double bz, double cx, double cy, double cz, float r
   ) {
      double abx = bx - ax, aby = by - ay, abz = bz - az, len2 = abx * abx + aby * aby + abz * abz;
      double t = len2 > 1.0E-8D ? Math.max(0.0D, Math.min(1.0D, ((cx - ax) * abx + (cy - ay) * aby + (cz - az) * abz) / len2)) : 0.0D;
      double px = ax + abx * t - cx, py = ay + aby * t - cy, pz = az + abz * t - cz;
      return (px * px + py * py + pz * pz) < (double)r * (double)r;
   }

   private static boolean pickSameSidePillar(Form3Slot slot, NightfallPresenceSpecs.BackBasis b, boolean rightSide, double[] out3) {
      int chosen = -1;
      double bestY = -Double.MAX_VALUE;
      for (int i = 0; i < PILLAR_COUNT; i++) {
         if (!slot.hasRecentPillar(i)) continue;
         int o = i * 3;
         double sideDot = (slot.pillarPts[o] - b.feetX) * b.right.x + (slot.pillarPts[o + 2] - b.feetZ) * b.right.z;
         if (rightSide ? (sideDot < 0.35D) : (sideDot > -0.35D)) continue;
         double py = slot.pillarPts[o + 1];
         if ((py - b.feetY) > 1.25D && (chosen < 0 || py > bestY && ((tickSeq + i) & 1) == 0)) {
            chosen = i;
            bestY = py;
         }
      }
      if (chosen < 0) return false;
      copyPt3(slot.pillarPts, chosen, out3);
      return true;
   }

   private static boolean pickNearestOrb(
      Form3Slot slot, NightfallPresenceSpecs.BackBasis b,
      double ecx, double ecy, double ecz, float crownSc, double[] from3, double[] out3
   ) {
      int bestIdx = -1;
      double bestD2 = Double.MAX_VALUE;
      for (int i = 0; i < ORB_COUNT; i++) {
         resolveOrb(slot, b, ecx, ecy, ecz, crownSc, i, TMP_P1);
         double dx = TMP_P1[0] - from3[0], dy = TMP_P1[1] - from3[1], dz = TMP_P1[2] - from3[2];
         double d2 = dx * dx + dy * dy + dz * dz;
         if (d2 > 0.08D && d2 < bestD2) { bestD2 = d2; bestIdx = i; }
      }
      if (bestIdx < 0) return false;
      resolveOrb(slot, b, ecx, ecy, ecz, crownSc, bestIdx, out3);
      return true;
   }

   private static void copyWingSide(double[] dst, DraconicWingMesh mesh, Vec3 cam) {
      putPt3(dst, W_SH, mesh.shoulderRel(), cam); putPt3(dst, W_EL, mesh.elbowRel(), cam);
      putPt3(dst, W_WR, mesh.wristRel(), cam); putPt3(dst, W_FL, mesh.flankRel(), cam);
      for (int f = 0; f < FINGER_COUNT; f++) {
         putPt3(dst, W_TIP0 + f, mesh.fingerTipRel(f), cam);
         putPt3(dst, W_SC0 + f, mesh.scallopMidRel(f), cam);
      }
   }

   private static void putPt3(double[] dst, int ptIdx, Vector3f rel, Vec3 cam) {
      int o = ptIdx * 3;
      dst[o] = cam.x + rel.x; dst[o + 1] = cam.y + rel.y; dst[o + 2] = cam.z + rel.z;
   }

   private static void copyPt3(double[] src, int ptIdx, double[] out3) {
      int o = ptIdx * 3;
      out3[0] = src[o]; out3[1] = src[o + 1]; out3[2] = src[o + 2];
   }

   private static float form3FloorScale(float cl, float mountScale) { return (0.12F + 0.88F * cl * cl) * mountScale; }

   private static void resolveEclipse(
      @Nullable Form3Slot slot, NightfallPresenceSpecs.BackBasis b, float cl, float mountScale, double[] out5
   ) {
      if (slot != null && slot.hasRecentEclipse()) {
         out5[0] = slot.eclipseCx; out5[1] = slot.eclipseCy; out5[2] = slot.eclipseCz;
         out5[3] = slot.eclipseRadius; out5[4] = slot.crownScale;
         return;
      }
      float crownSc = (0.068F + 0.932F * cl * cl) * mountScale, back = 0.34F + 1.01F * crownSc;
      out5[0] = b.anchorX - b.forward.x * back;
      out5[1] = b.anchorY + (0.04F + 3.02F * cl * cl) * mountScale;
      out5[2] = b.anchorZ - b.forward.z * back;
      out5[3] = 1.62F * crownSc; out5[4] = crownSc;
   }

   private static void resolveCrownPeak(
      @Nullable Form3Slot slot, NightfallPresenceSpecs.BackBasis b,
      double ecx, double ecy, double ecz, float crownSc, int peakIdx, double[] out3
   ) {
      if (slot != null && slot.hasRecentCrownPeaks() && peakIdx < slot.crownPeakCount) { copyPt3(slot.crownPeakPts, peakIdx, out3); return; }
      float pAng = NightfallPresenceForm3Parts.CROWN_ANGLES[peakIdx], pRad = CROWN_PEAK_RADII[peakIdx] * crownSc;
      float px = Mth.sin(pAng) * pRad, py = Mth.cos(pAng) * pRad;
      out3[0] = ecx + b.left.x * px + b.up.x * py;
      out3[1] = ecy + b.left.y * px + b.up.y * py;
      out3[2] = ecz + b.left.z * px + b.up.z * py;
   }

   private static void resolveOrb(
      @Nullable Form3Slot slot, NightfallPresenceSpecs.BackBasis b,
      double ecx, double ecy, double ecz, float crownSc, int orbIdx, double[] out3
   ) {
      if (slot != null && slot.hasRecentOrb(orbIdx)) { copyPt3(slot.orbPts, orbIdx, out3); return; }
      float oAng = (-24.0F + (orbIdx / 7.0F) * 228.0F) * Mth.DEG_TO_RAD;
      float oRad = 2.70F * crownSc, c = Mth.cos(oAng) * oRad, s = Mth.sin(oAng) * oRad;
      out3[0] = ecx + b.left.x * c + b.up.x * s;
      out3[1] = ecy + b.left.y * c + b.up.y * s;
      out3[2] = ecz + b.left.z * c + b.up.z * s;
   }

   @Nullable
   private static Form3Slot findSlot(int entityId) {
      for (Form3Slot slot : SLOTS) if (slot.entityId == entityId) return slot;
      return null;
   }

   private static Form3Slot acquireSlot(int entityId) {
      Form3Slot free = null, oldest = SLOTS[0];
      for (Form3Slot slot : SLOTS) {
         if (slot.entityId == entityId) { slot.touchedSeq = tickSeq; return slot; }
         if (slot.entityId == Integer.MIN_VALUE && free == null) free = slot;
         if (slot.touchedSeq < oldest.touchedSeq) oldest = slot;
      }
      Form3Slot chosen = (free != null) ? free : oldest;
      chosen.reset(entityId);
      return chosen;
   }

   private static void safeNormalize(Vector3f v, float fx, float fy, float fz) {
      float len2 = v.lengthSquared();
      if (len2 > 1.0E-8F) v.mul(1.0F / Mth.sqrt(len2));
      else v.set(fx, fy, fz).normalize();
   }

   private static void orthoAgainst(Vector3f v, Vector3f axis) {
      v.fma(-v.dot(axis), axis);
      if (v.lengthSquared() < 1.0E-6F) {
         v.set(0.0F, 1.0F, 0.0F);
         v.fma(-v.dot(axis), axis);
         if (v.lengthSquared() < 1.0E-6F) v.set(1.0F, 0.0F, 0.0F);
      }
      v.normalize();
   }

   private static float pickNonFrontAngle(NightfallPresenceSpecs.BackBasis b) {
      float fwdAng = (float)Math.atan2(b.forward.z, b.forward.x);
      return fwdAng + 0.82F + nextFloat() * (TAU - 1.64F);
   }

   private static float nextFloat() {
      int x = rngState;
      x ^= x << 13; x ^= x >>> 17; x ^= x << 5;
      rngState = x;
      return (x & 0x7FFFFFFF) / (float)0x7FFFFFFF;
   }
}
