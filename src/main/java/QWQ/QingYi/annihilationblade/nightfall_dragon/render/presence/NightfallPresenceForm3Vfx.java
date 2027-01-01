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
import org.joml.Vector3f;

/**
 * 三态终焉神陨「太古黑蚀龙皇」实时锚点缓存、紫霄天劫雷暴与巨翼风暴特效调度器。
 * <p>
 * 接收 {@link NightfallPresenceForm3Builder} 每帧上报的蚀日、上半 228 度 8 龙珠、9.8m 双巨翼与
 * 6.8m 太古小龙皇锚点，按 tick 驱动紫霄天劫雷暴网、天穹灭世雷柱、巨翼弯月墨风弧/空间爪痕/黑曜碎鳞、
 * 10 条顺风下洗漂移指尖浓墨长尾迹、小龙皇疾掠破空音爆环，以及背侧泼墨龙云天帛与引力虹吸丝带。
 */
@OnlyIn(Dist.CLIENT)
final class NightfallPresenceForm3Vfx {
   static final int MAX_PLAYERS = NightfallPresenceVfxBridge.MAX_VFX_PLAYERS;
   private static final int ORB_COUNT = 8;
   private static final int FINGER_COUNT = 5;
   private static final int WING_TRAILS_PER_SIDE = 5;
   private static final int WING_TRAIL_TOTAL = WING_TRAILS_PER_SIDE * 2;
   private static final int WING_TRAIL_LEN = 14;
   private static final int ARCH_PTS = 40;
   private static final int ANCHOR_STALE_TICKS = 4;
   private static final float TAU = (float)(Math.PI * 2.0D);

   // 翅膀节点打包索引（每侧 14 点 * 3 坐标）：0肩, 1肘, 2腕, 3侧腹, 4..8五指尖, 9..13五弯月后缘中点
   private static final int W_SH = 0, W_EL = 1, W_WR = 2, W_FL = 3, W_TIP0 = 4, W_SC0 = 9, W_PT_COUNT = 14;
   // 小龙皇节点打包索引（12 点 * 3 坐标）：0头, 1口, 2左角, 3右角, 4左须, 5右须, 6中脊, 7尾尖, 8前爪0, 9前爪1, 10左微翼尖, 11右微翼尖
   private static final int M_HEAD = 0, M_LH = 2, M_RH = 3, M_LW = 4, M_RW = 5, M_MID = 6, M_TAIL = 7, M_WL = 10, M_WR = 11, M_PT_COUNT = 12;

   private static final float[] CROWN_PEAK_RADII = {2.26F, 2.52F, 2.90F, 2.52F, 2.26F};
   private static final int[] TRAIL_NODE_IDX = {W_WR, W_TIP0, W_TIP0 + 1, W_TIP0 + 2, W_TIP0 + 4};

   static final class Form3Slot {
      int entityId = Integer.MIN_VALUE;
      int touchedSeq = -100;

      int eclipseUpdatedSeq = -100;
      double eclipseCx, eclipseCy, eclipseCz;
      float eclipseRadius = 1.52F;
      float crownScale = 1.0F;

      final int[] orbUpdatedSeq = new int[ORB_COUNT];
      final double[] orbPts = new double[ORB_COUNT * 3];

      int wingUpdatedSeq = -100;
      final float[] downImpulse = new float[2];
      final double[][] wingPts = new double[2][W_PT_COUNT * 3];

      final int[] trailHead = new int[WING_TRAIL_TOTAL];
      final int[] trailFilled = new int[WING_TRAIL_TOTAL];
      final int[] trailLastTick = new int[WING_TRAIL_TOTAL];
      final double[][] trailX = new double[WING_TRAIL_TOTAL][WING_TRAIL_LEN];
      final double[][] trailY = new double[WING_TRAIL_TOTAL][WING_TRAIL_LEN];
      final double[][] trailZ = new double[WING_TRAIL_TOTAL][WING_TRAIL_LEN];
      final float[] trailDrift = new float[WING_TRAIL_TOTAL * 3];

      int miniUpdatedSeq = -100;
      float miniSpeedFactor01;
      boolean miniHasHead;
      final double[] miniPts = new double[M_PT_COUNT * 3];
      float miniFwdX, miniFwdY, miniFwdZ;

      int lastSkyStrikeTick = -100;
      final int[] lastGustTick = {-100, -100};
      final int[] lastRiftTick = {-100, -100};
      int lastSonicRingTick = -100;
      int lastMiniRiftTick = -100;

      Form3Slot() { reset(Integer.MIN_VALUE); }

      void reset(int newEntityId) {
         this.entityId = newEntityId;
         this.touchedSeq = tickSeq;
         this.eclipseUpdatedSeq = -100;
         this.wingUpdatedSeq = -100;
         this.miniUpdatedSeq = -100;
         this.miniSpeedFactor01 = 0.0F;
         this.miniHasHead = false;
         for (int i = 0; i < ORB_COUNT; i++) this.orbUpdatedSeq[i] = -100;
         for (int i = 0; i < WING_TRAIL_TOTAL; i++) {
            this.trailHead[i] = 0;
            this.trailFilled[i] = 0;
            this.trailLastTick[i] = -100;
            this.trailDrift[i * 3] = 0.0F;
            this.trailDrift[i * 3 + 1] = 0.0F;
            this.trailDrift[i * 3 + 2] = 0.0F;
         }
         this.lastSkyStrikeTick = -100;
         this.lastGustTick[0] = this.lastGustTick[1] = -100;
         this.lastRiftTick[0] = this.lastRiftTick[1] = -100;
         this.lastSonicRingTick = -100;
         this.lastMiniRiftTick = -100;
      }

      boolean hasRecentEclipse() { return (tickSeq - this.eclipseUpdatedSeq) <= ANCHOR_STALE_TICKS; }
      boolean hasRecentOrb(int idx) { return idx >= 0 && idx < ORB_COUNT && (tickSeq - this.orbUpdatedSeq[idx]) <= ANCHOR_STALE_TICKS; }
      boolean hasRecentWings() { return (tickSeq - this.wingUpdatedSeq) <= ANCHOR_STALE_TICKS; }
      boolean hasRecentMini() { return (tickSeq - this.miniUpdatedSeq) <= ANCHOR_STALE_TICKS; }

      void advectWingTrails() {
         for (int t = 0; t < WING_TRAIL_TOTAL; t++) {
            int filled = this.trailFilled[t];
            if (filled <= 0) continue;
            if ((tickSeq - this.trailLastTick[t]) > 10) {
               this.trailHead[t] = 0;
               this.trailFilled[t] = 0;
               continue;
            }
            float dx = this.trailDrift[t * 3], dy = this.trailDrift[t * 3 + 1], dz = this.trailDrift[t * 3 + 2];
            int oldest = (this.trailHead[t] - filled + WING_TRAIL_LEN) % WING_TRAIL_LEN;
            for (int k = 0; k < filled; k++) {
               int idx = (oldest + k) % WING_TRAIL_LEN;
               this.trailX[t][idx] += dx;
               this.trailY[t][idx] += dy;
               this.trailZ[t][idx] += dz;
            }
         }
      }

      void pushWingTrail(int t, double wx, double wy, double wz, float dx, float dy, float dz) {
         if (this.trailFilled[t] > 0) {
            int prev = (this.trailHead[t] - 1 + WING_TRAIL_LEN) % WING_TRAIL_LEN;
            double ex = wx - this.trailX[t][prev], ey = wy - this.trailY[t][prev], ez = wz - this.trailZ[t][prev];
            if ((ex * ex + ey * ey + ez * ez) > 25.0D) {
               this.trailHead[t] = 0;
               this.trailFilled[t] = 0;
            }
         }
         int h = this.trailHead[t];
         this.trailX[t][h] = wx; this.trailY[t][h] = wy; this.trailZ[t][h] = wz;
         this.trailHead[t] = (h + 1) % WING_TRAIL_LEN;
         if (this.trailFilled[t] < WING_TRAIL_LEN) this.trailFilled[t]++;
         this.trailLastTick[t] = tickSeq;
         this.trailDrift[t * 3] = dx; this.trailDrift[t * 3 + 1] = dy; this.trailDrift[t * 3 + 2] = dz;
      }
   }

   private static final Form3Slot[] SLOTS = new Form3Slot[MAX_PLAYERS];
   private static final float[] SCRATCH_X = new float[ARCH_PTS];
   private static final float[] SCRATCH_Y = new float[ARCH_PTS];
   private static final float[] SCRATCH_Z = new float[ARCH_PTS];
   private static final double[] TMP_P0 = new double[3];
   private static final double[] TMP_P1 = new double[3];
   private static final double[] TMP_EC = new double[5]; // ecx, ecy, ecz, eclipseR, crownSc
   private static final Vector3f TMP_OUT = new Vector3f();
   private static final Vector3f TMP_DOWN = new Vector3f();
   private static final Vector3f TMP_BACK = new Vector3f();
   private static final Vector3f TMP_AXIS = new Vector3f();
   private static final Vector3f TMP_SWEEP = new Vector3f();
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
      for (Form3Slot slot : SLOTS) {
         if (slot.entityId != Integer.MIN_VALUE) slot.advectWingTrails();
      }
   }

   // ─── 构建器上报的 4 个无分配三态实时锚点方法 ───

   /** 记录三态高悬死黑蚀日球心、半径与碎冕缩放系数（输入为相机相对坐标）。 */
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

   /** 记录三态上半 228 度广弧单枚龙珠坐标（索引 0..7，输入为相机相对坐标）。 */
   static void recordForm3Orb(int entityId, int idx0to7, float rx, float ry, float rz, Vec3 cam) {
      if (cam == null || idx0to7 < 0 || idx0to7 >= ORB_COUNT) return;
      Form3Slot slot = acquireSlot(entityId);
      slot.orbUpdatedSeq[idx0to7] = tickSeq;
      int o = idx0to7 * 3;
      slot.orbPts[o] = cam.x + rx; slot.orbPts[o + 1] = cam.y + ry; slot.orbPts[o + 2] = cam.z + rz;
   }

   /** 拷贝三态双侧 9.8m 黑曜巨翼实时骨骼节点（肩、肘、腕、侧腹、5 指尖与 5 弯月后缘中点）至世界坐标槽位。 */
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

   /** 拷贝三态 6.8m 太古小龙皇实时骨骼节点与疾掠速度系数（输入为相机相对坐标）。 */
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
      pts[M_WL * 3] = cam.x + sh.x - bi.x * 0.72F + up.x * 0.16F;
      pts[M_WL * 3 + 1] = cam.y + sh.y - bi.y * 0.72F + up.y * 0.16F;
      pts[M_WL * 3 + 2] = cam.z + sh.z - bi.z * 0.72F + up.z * 0.16F;
      pts[M_WR * 3] = cam.x + sh.x + bi.x * 0.72F + up.x * 0.16F;
      pts[M_WR * 3 + 1] = cam.y + sh.y + bi.y * 0.72F + up.y * 0.16F;
      pts[M_WR * 3 + 2] = cam.z + sh.z + bi.z * 0.72F + up.z * 0.16F;

      slot.miniHasHead = spine.hasHeadAnchors();
      if (slot.miniHasHead) {
         putPt3(pts, M_HEAD, spine.headCenterRel(), cam);
         putPt3(pts, 1, spine.mouthCoreRel(), cam);
         putPt3(pts, M_LH, spine.leftHornTipRel(), cam);
         putPt3(pts, M_RH, spine.rightHornTipRel(), cam);
         putPt3(pts, M_LW, spine.leftWhiskerTipRel(), cam);
         putPt3(pts, M_RW, spine.rightWhiskerTipRel(), cam);
      }
      if (spine.clawCount() >= 2) {
         putPt3(pts, 8, spine.clawRel(0), cam);
         putPt3(pts, 9, spine.clawRel(1), cam);
      }
   }

   /** 供 {@link NightfallPresenceForm3Pass} 读取指定玩家三态蚀日中心、半径与碎冕缩放（输出写入 5 元素数组）。 */
   static void resolveEclipseParams(int entityId, NightfallPresencePhysics p, double[] out5) {
      resolveEclipse(findSlot(entityId), p.basis, p.clearance(), 1.0F - 0.14F * p.mountFactor(), out5);
   }

   // ─── 每 tick：三态紫霄天劫雷暴网、灭世天劫神雷柱、巨翼风暴与小龙皇疾掠音爆 ───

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
      float crownSc = (float)TMP_EC[4];
      float floorScale = (0.21F + 0.79F * cl * cl) * mountScale;
      float hScale = (0.24F + 0.76F * cl * cl) * mountScale;

      // 1. 双巨翼 10 条顺风下洗漂移长尾迹与四层风暴（弯月墨风弧 / 虚空紫焰爪痕 / 黑曜碎鳞）
      if (slot.hasRecentWings()) {
         emitWingTrailsAndStorm(slot, b, cl, caveFolded, combat, hover, strength, f5Vis);
      }
      // 2. 6.8m 太古小龙皇修长流丝 + speedFactor01 > 0.55 疾掠音爆气环/缠身狂雷/空间裂隙
      if (slot.hasRecentMini()) {
         emitMiniEmperorVfx(entry.entityId, slot, cl, caveFolded, combat, strength, f5Vis, particles);
      }
      // 3. 常驻紫霄天劫雷暴网（碎冕 5 棘 <-> 上半 228° 8 龙珠 <-> 巨翼腕峰/指尖 <-> 小龙皇）
      if (f5Vis > 0.36F) {
         emitForm3LightningWeb(slot, b, TMP_EC[0], TMP_EC[1], TMP_EC[2], crownSc, floorScale, caveFolded, combat, strength, f5Vis);
      }
      // 4. 自 y+7.5~9.5m 高空直劈 7.1m 崩裂神域外缘的灭世天劫神雷柱（矿洞自动收束防穿墙穿顶）
      int strikeCd = caveFolded ? 18 : (combat > 0.35F ? 5 : 8);
      if (f5Vis > 0.40F && (tickSeq - slot.lastSkyStrikeTick) >= strikeCd) {
         slot.lastSkyStrikeTick = tickSeq;
         int strikes = (!caveFolded && combat > 0.45F) ? 2 : 1;
         for (int s = 0; s < strikes; s++) {
            float goldBias = ((tickSeq + s) % 5 == 0) ? 0.84F : 0.08F;
            spawnApocalypseSkyStrike(b, floorScale, hScale, caveFolded, goldBias, strength * f5Vis, particles);
         }
      }
      // 5. 帝王魔紫为主的旋升雷晶与火星流线（古金占比 <= 18%）
      int pCount = caveFolded ? 5 : (combat > 0.35F ? 11 : 8);
      for (int i = 0; i < pCount; i++) {
         float r = nextFloat();
         double wx, wy, wz;
         boolean goldFocus = false;
         if (i < 2 && slot.hasRecentWings()) {
            double[] wp = slot.wingPts[i & 1];
            int idx = (W_TIP0 + ((tickSeq + i * 2) % FINGER_COUNT)) * 3;
            wx = wp[idx] + (nextFloat() - 0.5F) * 0.34D;
            wy = wp[idx + 1] + (nextFloat() - 0.5F) * 0.30D;
            wz = wp[idx + 2] + (nextFloat() - 0.5F) * 0.34D;
            goldFocus = (r > 0.84F);
         } else if (i < 4) {
            resolveOrb(slot, b, TMP_EC[0], TMP_EC[1], TMP_EC[2], crownSc, (tickSeq + i * 3) & 7, TMP_P0);
            wx = TMP_P0[0] + (nextFloat() - 0.5F) * 0.28D;
            wy = TMP_P0[1] + (nextFloat() - 0.5F) * 0.28D;
            wz = TMP_P0[2] + (nextFloat() - 0.5F) * 0.28D;
            goldFocus = (r > 0.72F);
         } else {
            float ang = pickNonFrontAngle(b);
            float rad = (2.10F + nextFloat() * 1.75F) * floorScale;
            wx = b.feetX + Mth.cos(ang) * rad;
            wy = b.feetY + (0.35D + nextFloat() * 5.20D) * hScale;
            wz = b.feetZ + Mth.sin(ang) * rad;
            goldFocus = (r > 0.86F);
         }
         int rgb = NightfallAtmosphereEmitter.pickAccentRgb(1.0F, goldFocus, r);
         GpuParticles.Shape shape = ((combat > 0.35F || i == pCount - 1) && r > 0.62F)
            ? GpuParticles.Shape.VELOCITY_STREAK
            : (r < 0.52F ? GpuParticles.Shape.DIAMOND_CRYSTAL : GpuParticles.Shape.STAR_CORE);
         particles.spawn(
            wx, wy, wz, (nextFloat() - 0.5F) * 0.048F, 0.062F + nextFloat() * 0.082F, (nextFloat() - 0.5F) * 0.048F,
            b.feetX, b.feetY + 4.10D * hScale, b.feetZ, 0.0F, 1.0F, 0.0F,
            0.090F, 0.036F + nextFloat() * 0.028F, shape == GpuParticles.Shape.VELOCITY_STREAK ? 2.25F : 0.38F,
            rgb, (3.2F + combat * 1.1F) * strength, 22 + (int)(nextFloat() * 18.0F),
            GpuParticles.Operator.KEPLER_VORTEX, shape
         );
      }
      // 6. 神域外缘与巨翼下外侧浓黑深紫压场暗云（远离玩家正前胸腹）
      if (f5Vis > 0.38F && ((tickSeq + entry.entityId * 3) & 1) == 0) {
         float ang = pickNonFrontAngle(b);
         float rad = (2.85F + nextFloat() * 1.25F) * floorScale;
         NightfallAtmosphereEmitter.INSTANCE.spawnDarkSmoke(
            b.feetX + Mth.cos(ang) * rad, b.feetY + 0.28D + nextFloat() * 0.85D, b.feetZ + Mth.sin(ang) * rad,
            (nextFloat() - 0.5F) * 0.030F, 0.022F + nextFloat() * 0.026F, (nextFloat() - 0.5F) * 0.030F,
            (1.05F + nextFloat() * 0.52F) * Math.max(0.45F, floorScale), 0.026F, 0.46F * strength * f5Vis, 28, 0.94F
         );
      }
   }

   private static void emitWingTrailsAndStorm(
      Form3Slot slot, NightfallPresenceSpecs.BackBasis b,
      float cl, boolean caveFolded, float combat, float hover, float strength, float f5Vis
   ) {
      float wScale = Mth.clamp(0.32F + 0.68F * cl * cl, 0.32F, 1.0F);
      float spd = (combat > 0.35F || hover > 0.45F) ? 0.96F : 0.66F;

      for (int side = 0; side < 2; side++) {
         double[] wp = slot.wingPts[side];
         float sideSign = (side == 0) ? -1.0F : 1.0F;
         float imp = slot.downImpulse[side];

         TMP_OUT.set(
            (float)(wp[W_TIP0 * 3] - wp[W_SH * 3]),
            (float)(wp[W_TIP0 * 3 + 1] - wp[W_SH * 3 + 1]),
            (float)(wp[W_TIP0 * 3 + 2] - wp[W_SH * 3 + 2])
         );
         safeNormalize(TMP_OUT, b.right.x * sideSign, 0.14F, b.back.z * 0.25F);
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

         // 顺风下洗漂移向量，确保原地展翼时 10 条腕峰与指尖浓墨尾迹也向翼外后下方飘逸延展
         float windPow = (caveFolded ? 0.048F : (0.115F + 0.055F * combat + 0.035F * hover)) * (0.76F + 0.48F * imp);
         float dx = TMP_OUT.x * (windPow * 0.56F) + TMP_BACK.x * (windPow * 0.92F);
         float dy = -windPow * (0.52F + 0.36F * imp);
         float dz = TMP_OUT.z * (windPow * 0.56F) + TMP_BACK.z * (windPow * 0.92F);

         for (int t = 0; t < WING_TRAILS_PER_SIDE; t++) {
            int o = TRAIL_NODE_IDX[t] * 3;
            float reach = (t == 0) ? 0.85F : (1.16F - t * 0.07F);
            slot.pushWingTrail(side * WING_TRAILS_PER_SIDE + t, wp[o], wp[o + 1], wp[o + 2], dx * reach, dy * reach, dz * reach);
         }

         if (f5Vis <= 0.42F) continue;

         // 1. 巨翼对称弯月裂空墨风弧（Mode 3）与漆黑虚空紫焰爪痕（Mode 4），矿洞 cl <= 0.55 自动抑制防穿墙
         if (!caveFolded) {
            int gustCd = (combat > 0.35F || hover > 0.45F) ? 7 : 11;
            if ((imp > 0.40F || combat > 0.42F || hover > 0.55F) && (tickSeq - slot.lastGustTick[side]) >= gustCd) {
               slot.lastGustTick[side] = tickSeq;
               double gx = Mth.lerp(0.62D, wp[W_WR * 3], wp[W_TIP0 * 3]) + TMP_OUT.x * 0.42D;
               double gy = Mth.lerp(0.62D, wp[W_WR * 3 + 1], wp[W_TIP0 * 3 + 1]) - 0.14D;
               double gz = Mth.lerp(0.62D, wp[W_WR * 3 + 2], wp[W_TIP0 * 3 + 2]) + TMP_BACK.z * 0.24D;
               TMP_AXIS.set(TMP_OUT).mul(0.84F).fma(0.36F, TMP_DOWN).fma(0.40F, TMP_BACK);
               safeNormalize(TMP_AXIS, b.right.x * sideSign, -0.35F, b.back.z * 0.35F);
               TMP_SWEEP.set(TMP_DOWN).mul(-0.88F).fma(0.46F, TMP_BACK);
               orthoAgainst(TMP_SWEEP, TMP_AXIS);
               float gustGold = ((tickSeq + side) % 4 == 0) ? 0.78F : 0.14F;
               float vMul = 0.14F + 0.08F * combat;
               NightfallWingStormVfx.INSTANCE.spawnPresenceCrescentGust(
                  gx, gy, gz, TMP_AXIS.x * vMul, TMP_AXIS.y * 0.12F - 0.03F, TMP_AXIS.z * vMul,
                  TMP_AXIS, TMP_SWEEP, 1.25F * wScale, (3.45F + 0.85F * combat) * wScale,
                  1.0F, gustGold, (0.80F + 0.12F * combat) * strength * f5Vis, 16
               );
               if (combat > 0.40F || imp > 0.68F) {
                  int t1 = (W_TIP0 + 1) * 3;
                  TMP_AXIS.set(TMP_OUT).mul(0.80F).fma(0.48F, TMP_DOWN).fma(0.34F, TMP_BACK);
                  safeNormalize(TMP_AXIS, b.right.x * sideSign, -0.45F, b.back.z * 0.30F);
                  TMP_SWEEP.set(TMP_BACK).mul(0.84F).fma(-0.54F, TMP_DOWN);
                  orthoAgainst(TMP_SWEEP, TMP_AXIS);
                  NightfallWingStormVfx.INSTANCE.spawnPresenceCrescentGust(
                     wp[t1] + TMP_OUT.x * 0.85D, wp[t1 + 1] - 0.48D, wp[t1 + 2] + TMP_OUT.z * 0.85D + TMP_BACK.z * 0.35D,
                     TMP_AXIS.x * 0.19F, TMP_AXIS.y * 0.15F - 0.04F, TMP_AXIS.z * 0.19F,
                     TMP_AXIS, TMP_SWEEP, 1.55F * wScale, 4.45F * wScale, 1.0F, 0.12F, 0.72F * strength * f5Vis, 18
                  );
               }
            }

            int riftCd = (combat > 0.35F) ? 8 : 14;
            if ((imp > 0.38F || combat > 0.35F) && (tickSeq - slot.lastRiftTick[side]) >= riftCd) {
               slot.lastRiftTick[side] = tickSeq;
               int pickO = (W_TIP0 + (((tickSeq + side) & 1) == 0 ? 0 : 2)) * 3;
               double off = 0.48D + nextFloat() * 0.42D;
               TMP_AXIS.set(TMP_OUT).mul(0.22F).fma(0.94F, TMP_DOWN).fma((nextFloat() - 0.5F) * 0.24F, TMP_BACK);
               safeNormalize(TMP_AXIS, sideSign * 0.20F, -0.96F, 0.08F);
               NightfallWingStormVfx.INSTANCE.spawnPresenceVoidRift(
                  wp[pickO] + TMP_OUT.x * off + TMP_BACK.x * 0.22D, wp[pickO + 1] + (nextFloat() - 0.42F) * 0.65D,
                  wp[pickO + 2] + TMP_OUT.z * off + TMP_BACK.z * 0.22D,
                  TMP_OUT.x * 0.025F, -0.010F, TMP_OUT.z * 0.025F, TMP_AXIS,
                  (0.76F + 0.28F * combat) * wScale, (1.18F + 0.38F * combat) * wScale,
                  (tickSeq + side) & 3, side == 1, 1.0F, ((tickSeq + side) % 5 == 0) ? 0.72F : 0.12F,
                  0.94F * strength * f5Vis, 16 + side * 2
               );
            }
         }

         // 2. 2x2 黑曜碎鳞与残膜碎屑（Mode 5）
         int shardN = caveFolded ? 1 : (combat > 0.35F ? 4 : (imp > 0.45F ? 3 : 2));
         for (int i = 0; i < shardN; i++) {
            int fIdx = (tickSeq + i + side * 2) % FINGER_COUNT;
            int o = (((i & 1) == 1 ? W_SC0 : W_TIP0) + fIdx) * 3;
            float outSpd = (caveFolded ? 0.04F : (0.10F + 0.10F * combat)) + nextFloat() * (caveFolded ? 0.04F : 0.12F);
            float downSpd = 0.03F + imp * 0.09F + nextFloat() * 0.05F;
            float fb = (nextFloat() - 0.35F) * 0.14F;
            NightfallWingStormVfx.INSTANCE.spawnPresenceObsidianShard(
               wp[o] + (nextFloat() - 0.5F) * 0.34D, wp[o + 1] + (nextFloat() - 0.5F) * 0.28D, wp[o + 2] + (nextFloat() - 0.5F) * 0.34D,
               TMP_OUT.x * outSpd + TMP_BACK.x * fb, TMP_OUT.y * outSpd - downSpd, TMP_OUT.z * outSpd + TMP_BACK.z * fb,
               0.006F, (0.15F + nextFloat() * 0.16F) * Math.max(0.50F, wScale), (tickSeq + i) & 3,
               1.0F, (nextFloat() > 0.82F) ? 0.78F : 0.14F, (0.86F + 0.10F * spd) * strength * f5Vis, 20 + i * 3
            );
         }
      }
   }

   private static void emitMiniEmperorVfx(
      int entityId, Form3Slot slot, float cl, boolean caveFolded,
      float combat, float strength, float f5Vis, GpuParticles particles
   ) {
      double[] mp = slot.miniPts;
      float surge01 = slot.miniSpeedFactor01;
      boolean dashing = surge01 > 0.55F;
      float wScale = Mth.clamp(0.36F + 0.64F * cl * cl, 0.36F, 1.0F);
      float spd = dashing ? 0.98F : (0.58F + 0.25F * combat);
      float tAlpha = (0.86F + 0.10F * surge01) * strength * Mth.clamp(f5Vis, 0.25F, 1.0F);
      int keyBase = 6000 + (entityId & 0xFF) * 16;

      NightfallDragonVfxOverlay ov = NightfallDragonVfxOverlay.INSTANCE;
      ov.recordPresenceTrail(keyBase, mp[M_TAIL * 3], mp[M_TAIL * 3 + 1], mp[M_TAIL * 3 + 2], 0.21F * wScale, 0.026F * wScale, 1.0F, 0.16F, spd, tAlpha, 0.19F);
      ov.recordPresenceTrail(keyBase + 5, mp[M_WL * 3], mp[M_WL * 3 + 1], mp[M_WL * 3 + 2], 0.092F * wScale, 0.014F * wScale, 1.0F, 0.12F, spd, tAlpha * 0.88F, 0.51F);
      ov.recordPresenceTrail(keyBase + 6, mp[M_WR * 3], mp[M_WR * 3 + 1], mp[M_WR * 3 + 2], 0.092F * wScale, 0.014F * wScale, 1.0F, 0.18F, spd, tAlpha * 0.88F, 0.83F);
      if (slot.miniHasHead) {
         ov.recordPresenceTrail(keyBase + 1, mp[M_LH * 3], mp[M_LH * 3 + 1], mp[M_LH * 3 + 2], 0.096F * wScale, 0.015F * wScale, 1.0F, 0.22F, spd, tAlpha * 0.92F, 0.31F);
         ov.recordPresenceTrail(keyBase + 2, mp[M_RH * 3], mp[M_RH * 3 + 1], mp[M_RH * 3 + 2], 0.096F * wScale, 0.015F * wScale, 1.0F, 0.22F, spd, tAlpha * 0.92F, 0.67F);
         ov.recordPresenceTrail(keyBase + 3, mp[M_LW * 3], mp[M_LW * 3 + 1], mp[M_LW * 3 + 2], 0.064F * wScale, 0.011F * wScale, 1.0F, 0.10F, spd, tAlpha * 0.84F, 0.41F);
         ov.recordPresenceTrail(keyBase + 4, mp[M_RW * 3], mp[M_RW * 3 + 1], mp[M_RW * 3 + 2], 0.064F * wScale, 0.011F * wScale, 1.0F, 0.10F, spd, tAlpha * 0.84F, 0.77F);
         if (f5Vis > 0.40F && (tickSeq % 3) == 0) {
            ov.spawnLightningBolt(
               mp[M_LH * 3], mp[M_LH * 3 + 1], mp[M_LH * 3 + 2], mp[M_RH * 3], mp[M_RH * 3 + 1], mp[M_RH * 3 + 2],
               0.18F * wScale, 0.092F * wScale, 0.22F, 0.94F * strength * f5Vis, 5, true
            );
         }
      }

      // 疾掠瞬间（speedFactor01 > 0.55）：沿飞行切向脉冲破空音爆古龙气环 + 缠身狂雷 + 尾后狭长空间裂痕
      if (dashing && f5Vis > 0.42F) {
         if ((tickSeq - slot.lastSonicRingTick) >= 6) {
            slot.lastSonicRingTick = tickSeq;
            TMP_AXIS.set(slot.miniFwdX, slot.miniFwdY, slot.miniFwdZ);
            safeNormalize(TMP_AXIS, 0.0F, 0.0F, 1.0F);
            int o = (slot.miniHasHead ? M_HEAD : M_MID) * 3;
            ov.spawnQiRing(new Vec3(mp[o], mp[o + 1], mp[o + 2]), TMP_AXIS,
               0.42F * wScale, (caveFolded ? 1.15F : 2.15F) * wScale, 1.0F, 13, 0.72F * strength * f5Vis, 0.34F);
         }
         if ((tickSeq & 1) == 0) {
            int o0 = (slot.miniHasHead ? M_LH : M_MID) * 3;
            ov.spawnLightningBolt(mp[o0], mp[o0 + 1], mp[o0 + 2], mp[M_MID * 3], mp[M_MID * 3 + 1], mp[M_MID * 3 + 2],
               0.30F * wScale, 0.115F * wScale, 0.12F, 0.96F * strength * f5Vis, 4, true);
            ov.spawnLightningBolt(mp[M_MID * 3], mp[M_MID * 3 + 1], mp[M_MID * 3 + 2], mp[M_TAIL * 3], mp[M_TAIL * 3 + 1], mp[M_TAIL * 3 + 2],
               0.34F * wScale, 0.105F * wScale, 0.76F, 0.92F * strength * f5Vis, 4, true);
         }
         if ((tickSeq - slot.lastMiniRiftTick) >= 10) {
            slot.lastMiniRiftTick = tickSeq;
            TMP_AXIS.set(slot.miniFwdX, slot.miniFwdY, slot.miniFwdZ);
            safeNormalize(TMP_AXIS, 0.0F, 1.0F, 0.0F);
            float sMul = caveFolded ? 0.50F : 1.0F;
            NightfallWingStormVfx.INSTANCE.spawnPresenceVoidRift(
               mp[M_TAIL * 3], mp[M_TAIL * 3 + 1], mp[M_TAIL * 3 + 2],
               -TMP_AXIS.x * 0.03F, -TMP_AXIS.y * 0.03F, -TMP_AXIS.z * 0.03F,
               TMP_AXIS, 0.42F * wScale * sMul, 1.42F * wScale * sMul, (tickSeq / 10) & 3, (tickSeq & 1) == 0,
               1.0F, 0.18F, 0.92F * strength * f5Vis, 14
            );
         }
         for (int k = 0; k < 3; k++) {
            int rgb = NightfallAtmosphereEmitter.pickAccentRgb(1.0F, k == 0, nextFloat());
            particles.spawn(
               mp[M_MID * 3] + (nextFloat() - 0.5F) * 0.45D, mp[M_MID * 3 + 1] + (nextFloat() - 0.5F) * 0.45D, mp[M_MID * 3 + 2] + (nextFloat() - 0.5F) * 0.45D,
               -slot.miniFwdX * 0.22F + (nextFloat() - 0.5F) * 0.06F, -slot.miniFwdY * 0.22F + (nextFloat() - 0.5F) * 0.06F, -slot.miniFwdZ * 0.22F + (nextFloat() - 0.5F) * 0.06F,
               mp[M_MID * 3], mp[M_MID * 3 + 1] + 1.0D, mp[M_MID * 3 + 2], 0.0F, 1.0F, 0.0F,
               0.0F, 0.034F, 2.35F, rgb, 3.8F * strength, 10,
               GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.VELOCITY_STREAK
            );
         }
      }
   }

   private static void emitForm3LightningWeb(
      Form3Slot slot, NightfallPresenceSpecs.BackBasis b,
      double ecx, double ecy, double ecz, float crownSc, float floorScale,
      boolean caveFolded, float combat, float strength, float f5Vis
   ) {
      int boltN = caveFolded ? 2 : (combat > 0.35F ? 4 : 3);
      float wScale = Mth.clamp(0.42F + 0.58F * crownSc, 0.42F, 1.15F);
      for (int k = 0; k < boltN; k++) {
         int route = (tickSeq * 3 + k) % 4;
         float boltGold = ((tickSeq + k * 2) % 6 == 0) ? 0.86F : (0.04F + 0.12F * nextFloat());

         if (route == 0) {
            // 碎裂皇冠 5 棘尖 <-> 上半 228° 8 龙珠（绕开死黑蚀日球心）
            int peakIdx = (tickSeq + k) % NightfallPresenceForm3Parts.CROWN_ANGLES.length;
            resolveCrownPeak(b, ecx, ecy, ecz, crownSc, peakIdx, TMP_P0);
            int orbIdx = Mth.clamp((peakIdx * 7) / 4 + ((k & 1) == 0 ? 0 : 1), 0, ORB_COUNT - 1);
            resolveOrb(slot, b, ecx, ecy, ecz, crownSc, orbIdx, TMP_P1);
         } else if (route == 1 && slot.hasRecentWings()) {
            // 9.8m 巨翼腕峰/指尖 <-> 同侧龙珠或碎冕外棘
            int side = (tickSeq + k) & 1;
            int node = (k == 0) ? W_WR : (W_TIP0 + ((tickSeq + k * 2) % FINGER_COUNT));
            copyPt3(slot.wingPts[side], node, TMP_P0);
            int orbIdx = (side == 0) ? (5 + ((tickSeq + k) % 3)) : ((tickSeq + k) % 3);
            if (slot.hasRecentOrb(orbIdx)) {
               resolveOrb(slot, b, ecx, ecy, ecz, crownSc, orbIdx, TMP_P1);
            } else {
               resolveCrownPeak(b, ecx, ecy, ecz, crownSc, side == 0 ? 0 : 4, TMP_P1);
            }
         } else if (route == 2 && slot.hasRecentWings()) {
            // 双巨翼内部：肘 -> 主指尖 或 跨指骨跃雷
            int side = (tickSeq + k) & 1;
            if ((tickSeq & 2) == 0) {
               copyPt3(slot.wingPts[side], W_EL, TMP_P0);
               copyPt3(slot.wingPts[side], W_TIP0, TMP_P1);
            } else {
               int fA = (tickSeq + k) % 3;
               copyPt3(slot.wingPts[side], W_TIP0 + fA, TMP_P0);
               copyPt3(slot.wingPts[side], W_TIP0 + Math.min(4, fA + 2), TMP_P1);
            }
         } else if (slot.hasRecentMini()) {
            // 6.8m 太古小龙皇 <-> 同侧巨翼指尖或自身尾尖
            copyPt3(slot.miniPts, slot.miniHasHead ? M_LH : M_MID, TMP_P0);
            if (slot.hasRecentWings()) {
               int side = ((TMP_P0[0] - ecx) * b.right.x + (TMP_P0[2] - ecz) * b.right.z) >= 0.0D ? 1 : 0;
               copyPt3(slot.wingPts[side], W_TIP0 + ((tickSeq + k) % FINGER_COUNT), TMP_P1);
            } else {
               copyPt3(slot.miniPts, M_TAIL, TMP_P1);
            }
         } else {
            int p0 = (tickSeq + k) % 4;
            resolveCrownPeak(b, ecx, ecy, ecz, crownSc, p0, TMP_P0);
            resolveCrownPeak(b, ecx, ecy, ecz, crownSc, p0 + 1, TMP_P1);
         }

         float boltW = (0.135F + 0.058F * combat) * wScale * (caveFolded ? 0.65F : 1.0F);
         float jitter = (0.40F + 0.20F * combat) * Math.max(0.45F, floorScale);
         NightfallDragonVfxOverlay.INSTANCE.spawnLightningBolt(
            TMP_P0[0], TMP_P0[1], TMP_P0[2], TMP_P1[0], TMP_P1[1], TMP_P1[2],
            jitter, boltW, boltGold, 0.96F * strength * f5Vis, 5 + (k & 1), true
         );
      }
   }

   /** 从 y+7.5~9.5m 高空向 7.1m 黑蚀崩裂神域外缘直劈灭世天劫主副雷柱 + 贴地雷环 + 空间裂痕 + 暗曜飞屑。 */
   private static void spawnApocalypseSkyStrike(
      NightfallPresenceSpecs.BackBasis b, float floorScale, float hScale,
      boolean caveFolded, float goldBias, float alpha, GpuParticles particles
   ) {
      float ang = pickNonFrontAngle(b);
      float ca = Mth.cos(ang), sa = Mth.sin(ang);
      float strikeR = (3.35F * (0.88F + nextFloat() * 0.20F)) * floorScale;
      double gx = b.feetX + ca * strikeR, gy = b.feetY + 0.12D, gz = b.feetZ + sa * strikeR;

      float skyH = caveFolded ? (2.25F + nextFloat() * 0.30F) : ((7.50F + nextFloat() * 2.00F) * hScale);
      double spread = caveFolded ? 0.40D : (1.55D * floorScale);
      double sx = gx + (nextFloat() - 0.5F) * spread, sy = b.feetY + skyH, sz = gz + (nextFloat() - 0.5F) * spread;
      float wScale = Mth.clamp(0.46F + 0.54F * floorScale, 0.46F, 1.10F);

      NightfallDragonVfxOverlay.INSTANCE.spawnLightningBolt(sx, sy, sz, gx, gy, gz, 0.62F * wScale, 0.26F * wScale, goldBias, 0.98F * alpha, 7, true);
      NightfallDragonVfxOverlay.INSTANCE.spawnLightningBolt(
         sx + (nextFloat() - 0.5F) * 1.05D * floorScale, sy - 0.65D * hScale, sz + (nextFloat() - 0.5F) * 1.05D * floorScale,
         gx + (nextFloat() - 0.5F) * 0.55D * floorScale, gy + 0.20D, gz + (nextFloat() - 0.5F) * 0.55D * floorScale,
         0.52F * wScale, 0.15F * wScale, (goldBias > 0.5F) ? 0.08F : 0.80F, 0.90F * alpha, 6, true
      );
      NightfallDragonVfxOverlay.INSTANCE.spawnQiRing(
         new Vec3(gx, gy + 0.06D, gz), UP_AXIS, 0.42F * floorScale, (caveFolded ? 1.10F : 2.35F) * floorScale, 1.0F, 14, 0.66F * alpha, goldBias
      );
      if (!caveFolded) {
         TMP_AXIS.set(ca * 0.26F, 0.95F, sa * 0.26F).normalize();
         NightfallWingStormVfx.INSTANCE.spawnPresenceVoidRift(
            gx, gy + 1.35D * hScale, gz, ca * 0.015F, 0.020F, sa * 0.015F,
            TMP_AXIS, 0.78F * floorScale, 1.55F * hScale, (int)(nextFloat() * 3.999F), nextFloat() < 0.5F,
            1.0F, goldBias, 0.92F * alpha, 17
         );
      }

      int count = caveFolded ? 5 : 10;
      for (int i = 0; i < count; i++) {
         float fa = (i / (float)count) * TAU + nextFloat() * 0.35F;
         float fc = Mth.cos(fa), fs = Mth.sin(fa);
         float spd = (caveFolded ? 0.07F : 0.13F) + nextFloat() * 0.12F;
         NightfallWingStormVfx.INSTANCE.spawnPresenceObsidianShard(
            gx, gy + 0.22D, gz, fc * spd, 0.16F + nextFloat() * 0.16F, fs * spd,
            0.012F, (0.15F + nextFloat() * 0.10F) * wScale, i & 3, 1.0F, (i == 0 ? 0.80F : 0.12F), 0.92F * alpha, 19 + (i % 7)
         );
         int rgb = NightfallAtmosphereEmitter.pickAccentRgb(1.0F, i < 2, nextFloat());
         particles.spawn(
            gx, gy + 0.22D, gz, fc * (0.22F + nextFloat() * 0.16F), 0.16F + nextFloat() * 0.20F, fs * (0.22F + nextFloat() * 0.16F),
            gx, gy + 1.0D, gz, 0.0F, 1.0F, 0.0F, 0.0F, 0.044F, 2.35F, rgb, 3.8F * alpha, 10 + (i % 6),
            GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.VELOCITY_STREAK
         );
      }
   }

   // ─── 每渲染帧：背侧浓黑深紫泼墨龙云天帛（Z < -1.2m）+ 10 条巨翼顺风漂移长尾迹 ───

   static void submitFrameHelices(FxFrame frame, Collection<NightfallPresenceController.TrackedEntry> entries, float cfgAlpha) {
      if (frame == null || entries == null || entries.isEmpty() || cfgAlpha <= 0.05F) return;
      int processed = 0;
      boolean anyForm3 = false, anyCombat = false;
      for (NightfallPresenceController.TrackedEntry entry : entries) {
         if (processed >= MAX_PLAYERS) break;
         if (entry.player == null || entry.player.isRemoved() || !entry.player.isAlive() || entry.simplifiedLod) continue;
         NightfallPresencePhysics p = entry.physics;
         float w2 = p.finalFormWeight(), eff = p.effectiveAlpha() * cfgAlpha;
         if (w2 <= 0.18F || eff <= 0.10F) continue;
         anyForm3 = true;
         anyCombat |= p.combatSpring.value > 0.35F;
         submitForm3BackCloudCanopy(frame, entry, p, eff * w2);
         submitWingDriftTrails(frame, entry, p, eff * w2);
         processed++;
      }
      if (anyForm3) {
         NightfallDragonVfxOverlay.INSTANCE.setPresenceDominantForm(1.0F, anyCombat);
      }
   }

   private static void submitForm3BackCloudCanopy(
      FxFrame frame, NightfallPresenceController.TrackedEntry entry, NightfallPresencePhysics p, float strength
   ) {
      NightfallPresenceSpecs.BackBasis b = p.basis;
      float cl = p.clearance(), mountScale = 1.0F - 0.14F * p.mountFactor();
      float caveShrink = Mth.clamp((cl - 0.35F) / 0.30F, 0.72F, 1.0F);
      float crownSc = (0.14F + 0.86F * cl * cl) * mountScale * caveShrink;
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float f5Vis = p.f5NearFadeVis(), f5Alpha = f5Vis * f5Vis;
      float widthScale = (0.56F + 0.44F * f5Vis) * (0.44F + 0.56F * crownSc);
      float t = p.periodicTimeSec(), spd = combat > 0.35F ? 0.95F : 0.64F;

      double ax = b.anchorX - frame.camera.x, ay = b.anchorY - frame.camera.y, az = b.anchorZ - frame.camera.z;
      float canopyY = (0.18F + 2.75F * cl * cl) * mountScale;

      // 1. 双层错位交错、非对称斜掠泼墨龙云流带（左高右低与右高左低反弧大波浪蛇行，局部 Z <= -1.26m）
      for (int layer = 0; layer < 2; layer++) {
         float dir = (layer == 0) ? 1.0F : -1.0F;
         float spanHalf = (layer == 0 ? 4.35F : 4.05F) * crownSc;
         float baseBackZ = (layer == 0 ? -1.48F : -1.88F) - 0.24F * crownSc;
         float phase = t * (layer == 0 ? 2.55F : -2.15F) + layer * 2.35F + (entry.entityId & 7) * 0.41F;
         float ampGain = (1.0F + 0.34F * combat) * crownSc;
         for (int i = 0; i < ARCH_PTS; i++) {
            float u = i / (float)(ARCH_PTS - 1);
            float s = (u - 0.5F) * 2.0F;
            float env = Mth.sin(u * Mth.PI);
            float endTail = Mth.clamp((Math.abs(s) - 0.55F) / 0.45F, 0.0F, 1.0F);
            // 斜向主轴 + 复合双频大振幅蛇行波 + 尾梢顺风回挑
            float xMeander = (0.36F * Mth.sin(u * 5.2F - phase) + 0.14F * Mth.cos(u * 10.6F - phase * 1.3F)) * env * crownSc;
            float lx = dir * (s * spanHalf - (layer == 0 ? 0.32F : -0.40F) * crownSc) + xMeander;
            float slantY = (layer == 0 ? (0.48F - 1.38F * s) : (0.76F - 1.24F * s)) * crownSc;
            float asymLift = (layer == 0 ? 0.92F : 1.08F) * Mth.sin(Mth.clamp(u * 0.92F + (layer == 0 ? 0.08F : 0.0F), 0.0F, 1.0F) * Mth.PI) * crownSc;
            float waveY = (0.56F * Mth.sin(u * 8.2F - phase) + 0.22F * Mth.sin(u * 14.0F - phase * 1.45F + layer * 1.4F))
               * (0.38F + 0.62F * env) * ampGain;
            float tailFlick = endTail * endTail * (s > 0.0F ? 0.42F : -0.26F) * crownSc;
            float ly = canopyY + slantY + asymLift + waveY + tailFlick;
            float waveZ = (0.40F * Mth.cos(u * 6.8F - phase) + 0.28F * endTail) * crownSc;
            float lz = Math.min(-1.26F, baseBackZ - (0.36F + 0.52F * Math.abs(s)) * crownSc - Math.abs(waveZ));
            SCRATCH_X[i] = (float)(ax + b.left.x * lx + b.up.x * ly + b.forward.x * lz);
            SCRATCH_Y[i] = (float)(ay + b.left.y * lx + b.up.y * ly + b.forward.y * lz);
            SCRATCH_Z[i] = (float)(az + b.left.z * lx + b.up.z * ly + b.forward.z * lz);
         }
         float halfW = (layer == 0 ? 0.156F : 0.142F) * widthScale;
         NightfallDragonVfxOverlay.INSTANCE.submitCustomRibbonRel(
            SCRATCH_X, SCRATCH_Y, SCRATCH_Z, ARCH_PTS, halfW,
            1.0F, layer == 0 ? 0.22F : 0.10F, spd * (layer == 0 ? 1.05F : 0.94F),
            (layer == 0 ? 0.72F : 0.64F) * strength * f5Alpha, layer == 0 ? 0.17F : 0.63F
         );
      }

      // 2. 左右错位外掠黑蚀龙云流带（高低错相与大波浪尾挑，恒在背侧局部 Z <= -1.26m）
      for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
         float side = (sideIdx == 0) ? 1.0F : -1.0F;
         float yBase = (sideIdx == 0 ? 0.28F : 0.94F) * crownSc;
         float yDrop = (sideIdx == 0 ? 1.95F : 2.30F) * crownSc;
         float phase = t * (sideIdx == 0 ? 2.85F : 2.35F) + sideIdx * 2.4F;
         for (int i = 0; i < ARCH_PTS; i++) {
            float u = i / (float)(ARCH_PTS - 1), bell = Mth.sin(u * Mth.PI);
            float lx = side * (1.42F + u * (sideIdx == 0 ? 3.25F : 3.55F) + 0.28F * Mth.sin(u * 5.8F - phase) * bell) * crownSc;
            float flick = u * u * u * (sideIdx == 0 ? 0.52F : -0.34F) * crownSc;
            float ly = canopyY + yBase - u * yDrop + flick
               + (0.42F * Mth.sin(u * 6.8F - phase) + 0.16F * Mth.cos(u * 12.2F - phase * 1.3F)) * (0.30F + 0.70F * bell) * crownSc;
            float lz = Math.min(-1.26F, -1.32F - (0.34F + u * 0.98F + 0.34F * Math.abs(Mth.sin(u * 5.0F - phase))) * crownSc);
            SCRATCH_X[i] = (float)(ax + b.left.x * lx + b.up.x * ly + b.forward.x * lz);
            SCRATCH_Y[i] = (float)(ay + b.left.y * lx + b.up.y * ly + b.forward.y * lz);
            SCRATCH_Z[i] = (float)(az + b.left.z * lx + b.up.z * ly + b.forward.z * lz);
         }
         NightfallDragonVfxOverlay.INSTANCE.submitCustomRibbonRel(
            SCRATCH_X, SCRATCH_Y, SCRATCH_Z, ARCH_PTS, (sideIdx == 0 ? 0.146F : 0.138F) * widthScale,
            1.0F, sideIdx == 0 ? 0.12F : 0.24F, spd * 1.08F, 0.66F * strength * f5Alpha, sideIdx == 0 ? 0.29F : 0.81F
         );
      }
   }

   private static void submitWingDriftTrails(
      FxFrame frame, NightfallPresenceController.TrackedEntry entry, NightfallPresencePhysics p, float strength
   ) {
      Form3Slot slot = findSlot(entry.entityId);
      if (slot == null) return;
      float cl = p.clearance(), combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float f5Vis = p.f5NearFadeVis(), f5Alpha = f5Vis * f5Vis;
      float wScale = (0.45F + 0.55F * cl * cl) * (0.55F + 0.45F * f5Vis);
      float spd = combat > 0.35F ? 0.95F : 0.62F;

      for (int idx = 0; idx < WING_TRAIL_TOTAL; idx++) {
         int filled = slot.trailFilled[idx];
         if (filled < 2) continue;
         int oldest = (slot.trailHead[idx] - filled + WING_TRAIL_LEN) % WING_TRAIL_LEN;
         for (int k = 0; k < filled; k++) {
            int pIdx = (oldest + k) % WING_TRAIL_LEN;
            SCRATCH_X[k] = (float)(slot.trailX[idx][pIdx] - frame.camera.x);
            SCRATCH_Y[k] = (float)(slot.trailY[idx][pIdx] - frame.camera.y);
            SCRATCH_Z[k] = (float)(slot.trailZ[idx][pIdx] - frame.camera.z);
         }
         int sub = idx % WING_TRAILS_PER_SIDE;
         float halfW = ((sub == 1) ? 0.145F : (sub == 0 ? 0.120F : 0.095F)) * wScale;
         NightfallDragonVfxOverlay.INSTANCE.submitCustomRibbonRel(
            SCRATCH_X, SCRATCH_Y, SCRATCH_Z, filled, halfW,
            1.0F, (sub == 1) ? 0.24F : 0.10F, spd, ((sub <= 1) ? 0.80F : 0.68F) * strength * f5Alpha, (idx * 0.113F) % 1.0F
         );
      }
   }

   // ─── RibbonParticles：上半 228 度八龙珠 <-> 碎冕 5 棘引力虹吸丝线 ───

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
         collectForm3SiphonRibbons(frame, ribbons, entry, p, eff * w2 * p.f5NearFadeVis());
         processed++;
      }
   }

   private static void collectForm3SiphonRibbons(
      FxFrame frame, RibbonParticles ribbons, NightfallPresenceController.TrackedEntry entry,
      NightfallPresencePhysics p, float alpha
   ) {
      if (alpha <= 0.04F) return;
      Form3Slot slot = findSlot(entry.entityId);
      NightfallPresenceSpecs.BackBasis b = p.basis;
      resolveEclipse(slot, b, p.clearance(), 1.0F - 0.14F * p.mountFactor(), TMP_EC);
      double ecx = TMP_EC[0], ecy = TMP_EC[1], ecz = TMP_EC[2];
      float crownSc = (float)TMP_EC[4];
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F), t = p.periodicTimeSec();

      for (int i = 0; i < ORB_COUNT; i++) {
         resolveOrb(slot, b, ecx, ecy, ecz, crownSc, i, TMP_P0);
         int peakIdx = Mth.clamp((i * 4 + 3) / 7, 0, NightfallPresenceForm3Parts.CROWN_ANGLES.length - 1);
         resolveCrownPeak(b, ecx, ecy, ecz, crownSc, peakIdx, TMP_P1);

         float mx = (float)((TMP_P0[0] + TMP_P1[0]) * 0.5D - ecx);
         float my = (float)((TMP_P0[1] + TMP_P1[1]) * 0.5D - ecy);
         float mz = (float)((TMP_P0[2] + TMP_P1[2]) * 0.5D - ecz);
         float mLen = Mth.sqrt(mx * mx + my * my + mz * mz);
         float invM = mLen > 1.0E-4F ? (0.42F * crownSc / mLen) : 0.0F;

         boolean goldAccent = (i == 3 || i == 4);
         int rgb = goldAccent ? 0xF0AC2C : ((i & 1) == 0 ? 0x9B32FF : 0xBD5CFF);
         float emit = (goldAccent ? 2.55F : 2.65F) + combat * 1.05F;
         float lineAlpha = alpha * (0.52F + 0.18F * Mth.sin(t * 3.1F + i * 0.95F));

         emitCurvedRibbonRel(
            ribbons,
            (float)(TMP_P0[0] - frame.camera.x), (float)(TMP_P0[1] - frame.camera.y), (float)(TMP_P0[2] - frame.camera.z),
            (float)(TMP_P1[0] - frame.camera.x), (float)(TMP_P1[1] - frame.camera.y), (float)(TMP_P1[2] - frame.camera.z),
            mx * invM, my * invM, mz * invM, 9, 0.026F + combat * 0.008F, rgb, emit, lineAlpha,
            RibbonParticles.Style.CELESTIAL_SIPHON, 0.11F + i * 0.11F
         );
      }
   }

   // ─── 内部几何与槽位辅助 ───

   private static void copyWingSide(double[] dst, DraconicWingMesh mesh, Vec3 cam) {
      putPt3(dst, W_SH, mesh.shoulderRel(), cam);
      putPt3(dst, W_EL, mesh.elbowRel(), cam);
      putPt3(dst, W_WR, mesh.wristRel(), cam);
      putPt3(dst, W_FL, mesh.flankRel(), cam);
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

   private static void resolveEclipse(
      @Nullable Form3Slot slot, NightfallPresenceSpecs.BackBasis b, float cl, float mountScale, double[] out5
   ) {
      if (slot != null && slot.hasRecentEclipse()) {
         out5[0] = slot.eclipseCx; out5[1] = slot.eclipseCy; out5[2] = slot.eclipseCz;
         out5[3] = slot.eclipseRadius; out5[4] = slot.crownScale;
         return;
      }
      float crownSc = (0.14F + 0.86F * cl * cl) * mountScale;
      float back = 0.48F + 0.70F * crownSc;
      out5[0] = b.anchorX - b.forward.x * back;
      out5[1] = b.anchorY + (0.12F + 2.64F * cl * cl) * mountScale;
      out5[2] = b.anchorZ - b.forward.z * back;
      out5[3] = 1.52F * crownSc;
      out5[4] = crownSc;
   }

   private static void resolveCrownPeak(
      NightfallPresenceSpecs.BackBasis b, double ecx, double ecy, double ecz, float crownSc, int peakIdx, double[] out3
   ) {
      float pAng = NightfallPresenceForm3Parts.CROWN_ANGLES[peakIdx];
      float pRad = CROWN_PEAK_RADII[peakIdx] * crownSc;
      float px = Mth.sin(pAng) * pRad, py = Mth.cos(pAng) * pRad;
      out3[0] = ecx + b.left.x * px + b.up.x * py;
      out3[1] = ecy + b.left.y * px + b.up.y * py;
      out3[2] = ecz + b.left.z * px + b.up.z * py;
   }

   private static void resolveOrb(
      @Nullable Form3Slot slot, NightfallPresenceSpecs.BackBasis b,
      double ecx, double ecy, double ecz, float crownSc, int orbIdx, double[] out3
   ) {
      if (slot != null && slot.hasRecentOrb(orbIdx)) {
         copyPt3(slot.orbPts, orbIdx, out3);
         return;
      }
      float oAng = (-24.0F + (orbIdx / 7.0F) * 228.0F) * Mth.DEG_TO_RAD;
      float oRad = 2.45F * crownSc, c = Mth.cos(oAng) * oRad, s = Mth.sin(oAng) * oRad;
      out3[0] = ecx + b.left.x * c + b.up.x * s;
      out3[1] = ecy + b.left.y * c + b.up.y * s;
      out3[2] = ecz + b.left.z * c + b.up.z * s;
   }

   @Nullable
   private static Form3Slot findSlot(int entityId) {
      for (Form3Slot slot : SLOTS) {
         if (slot.entityId == entityId) return slot;
      }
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

   private static void emitCurvedRibbonRel(
      RibbonParticles ribbons, float sx, float sy, float sz, float ex, float ey, float ez,
      float ctrlX, float ctrlY, float ctrlZ, int steps, float halfWidth, int rgb, float hdrEmission,
      float alpha, RibbonParticles.Style style, float seed01
   ) {
      if (steps < 1 || alpha <= 0.005F) return;
      float mx = (sx + ex) * 0.5F + ctrlX, my = (sy + ey) * 0.5F + ctrlY, mz = (sz + ez) * 0.5F + ctrlZ;
      float prevX = sx, prevY = sy, prevZ = sz;
      for (int i = 1; i <= steps; i++) {
         float t0 = (i - 1) / (float)steps, t1 = i / (float)steps, omt = 1.0F - t1;
         float nx = omt * omt * sx + 2.0F * omt * t1 * mx + t1 * t1 * ex;
         float ny = omt * omt * sy + 2.0F * omt * t1 * my + t1 * t1 * ey;
         float nz = omt * omt * sz + 2.0F * omt * t1 * mz + t1 * t1 * ez;
         float env0 = Mth.sin(Mth.PI * t0), env1 = Mth.sin(Mth.PI * t1);
         ribbons.addSegmentRel(
            prevX, prevY, prevZ, halfWidth * (0.32F + 0.68F * env0), alpha * (0.20F + 0.80F * env0), t0,
            nx, ny, nz, halfWidth * (0.32F + 0.68F * env1), alpha * (0.20F + 0.80F * env1), t1,
            rgb, hdrEmission, style, seed01
         );
         prevX = nx; prevY = ny; prevZ = nz;
      }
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
      return fwdAng + 0.78F + nextFloat() * (TAU - 1.56F);
   }

   private static float nextFloat() {
      int x = rngState;
      x ^= x << 13; x ^= x >>> 17; x ^= x << 5;
      rngState = x;
      return (x & 0x7FFFFFFF) / (float)0x7FFFFFFF;
   }
}
