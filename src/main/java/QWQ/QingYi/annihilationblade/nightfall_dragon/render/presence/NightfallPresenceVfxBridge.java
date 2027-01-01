package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallConfigSnapshot;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.DraconicSpineBuilder;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallAtmosphereEmitter;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonVfxOverlay;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallWingStormVfx;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import java.util.Collection;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 魔龙夜陨常驻奇观大尺度锚点缓存与雷暴大气特效桥接器。
 * <p>
 * 接收一/二态雕塑构建器上报的实时世界锚点（巨天轮、升腾八巨龙珠、十二巨剑锋尖、巨镇狱环、六镇魔巨剑碑及双巨龙骨骼），
 * 并按 tick 驱动双巨龙泼墨长尾迹、高频并发 3D 分叉雷暴网、天降神雷柱与落雷环/空间裂痕/飞屑连锁演出。
 */
@OnlyIn(Dist.CLIENT)
final class NightfallPresenceVfxBridge {
   static final int MAX_VFX_PLAYERS = 2;
   private static final int MAX_DRAGON_ANCHOR_SLOTS = MAX_VFX_PLAYERS * 2;
   private static final int FORM2_ORB_COUNT = 8;
   private static final int FORM2_BLADE_COUNT = 12;
   static final int FORM1_SWORD_COUNT = 6;
   private static final int ANCHOR_STALE_TICKS = 4;
   private static final float TAU = (float)(Math.PI * 2.0D);

   static final class DragonAnchorSlot {
      int entityId = Integer.MIN_VALUE;
      int dragonIndex;
      int updatedSeq = -100;
      boolean hasHead;
      boolean hasClaws;
      double headX, headY, headZ;
      double mouthX, mouthY, mouthZ;
      double lhX, lhY, lhZ;
      double rhX, rhY, rhZ;
      double lwX, lwY, lwZ;
      double rwX, rwY, rwZ;
      double claw0X, claw0Y, claw0Z;
      double claw1X, claw1Y, claw1Z;
      double midX, midY, midZ;
      double tailX, tailY, tailZ;
      float headTangX, headTangY, headTangZ;

      boolean isRecent() {
         return this.entityId != Integer.MIN_VALUE && (tickSeq - this.updatedSeq) <= ANCHOR_STALE_TICKS;
      }
   }

   static final class PlayerAnchorSlot {
      int entityId = Integer.MIN_VALUE;
      int touchedSeq = -100;

      // 二态雕塑实时锚点（世界坐标）
      int haloUpdatedSeq = -100;
      double haloCx, haloCy, haloCz;
      float haloRadius = 1.65F;
      float haloSpread = 1.0F;
      final int[] orbUpdatedSeq = new int[FORM2_ORB_COUNT];
      final double[] orbX = new double[FORM2_ORB_COUNT];
      final double[] orbY = new double[FORM2_ORB_COUNT];
      final double[] orbZ = new double[FORM2_ORB_COUNT];
      final int[] bladeUpdatedSeq = new int[FORM2_BLADE_COUNT];
      final double[] bladeX = new double[FORM2_BLADE_COUNT];
      final double[] bladeY = new double[FORM2_BLADE_COUNT];
      final double[] bladeZ = new double[FORM2_BLADE_COUNT];

      // 一态雕塑实时锚点（世界坐标）
      int f1UpdatedSeq = -100;
      double f1RingCx, f1RingCy, f1RingCz;
      float f1RingR = 1.52F;
      double f1MouthX, f1MouthY, f1MouthZ;
      float f1StrugglePulse;
      final int[] f1SwordUpdatedSeq = new int[FORM1_SWORD_COUNT];
      final double[] f1SwordX = new double[FORM1_SWORD_COUNT];
      final double[] f1SwordY = new double[FORM1_SWORD_COUNT];
      final double[] f1SwordZ = new double[FORM1_SWORD_COUNT];

      // 演出节奏冷却状态
      int lastSkyStrikeTick = -100;
      int lastRiftTick = -100;
      int lastDragonRingTick = -100;
      int lastGustTick = -100;
      boolean ascensionBurstFired;

      PlayerAnchorSlot() {
         reset(Integer.MIN_VALUE);
      }

      void reset(int newEntityId) {
         this.entityId = newEntityId;
         this.touchedSeq = tickSeq;
         this.haloUpdatedSeq = -100;
         this.f1UpdatedSeq = -100;
         this.f1StrugglePulse = 0.0F;
         for (int i = 0; i < FORM2_ORB_COUNT; i++) this.orbUpdatedSeq[i] = -100;
         for (int i = 0; i < FORM2_BLADE_COUNT; i++) this.bladeUpdatedSeq[i] = -100;
         for (int i = 0; i < FORM1_SWORD_COUNT; i++) this.f1SwordUpdatedSeq[i] = -100;
         this.lastSkyStrikeTick = -100;
         this.lastRiftTick = -100;
         this.lastDragonRingTick = -100;
         this.lastGustTick = -100;
         this.ascensionBurstFired = false;
      }

      boolean hasRecentForm2Halo() {
         return (tickSeq - this.haloUpdatedSeq) <= ANCHOR_STALE_TICKS;
      }

      boolean hasRecentForm2Orb(int idx) {
         return idx >= 0 && idx < FORM2_ORB_COUNT && (tickSeq - this.orbUpdatedSeq[idx]) <= ANCHOR_STALE_TICKS;
      }

      boolean hasRecentForm2Blade(int idx) {
         return idx >= 0 && idx < FORM2_BLADE_COUNT && (tickSeq - this.bladeUpdatedSeq[idx]) <= ANCHOR_STALE_TICKS;
      }

      boolean hasRecentForm1Anchor() {
         return (tickSeq - this.f1UpdatedSeq) <= ANCHOR_STALE_TICKS;
      }

      boolean hasRecentForm1Sword(int idx) {
         return idx >= 0 && idx < FORM1_SWORD_COUNT && (tickSeq - this.f1SwordUpdatedSeq[idx]) <= ANCHOR_STALE_TICKS;
      }
   }

   private static final DragonAnchorSlot[] DRAGON_SLOTS = new DragonAnchorSlot[MAX_DRAGON_ANCHOR_SLOTS];
   private static final PlayerAnchorSlot[] PLAYER_SLOTS = new PlayerAnchorSlot[MAX_VFX_PLAYERS];
   private static final Vector3f TMP_AXIS = new Vector3f();
   private static final Vector3f TMP_SWEEP = new Vector3f();
   private static final Vector3f UP_AXIS = new Vector3f(0.0F, 1.0F, 0.0F);
   private static int tickSeq;
   private static int rngState = 0x4C19A72B;

   static {
      for (int i = 0; i < MAX_DRAGON_ANCHOR_SLOTS; i++) {
         DRAGON_SLOTS[i] = new DragonAnchorSlot();
      }
      for (int i = 0; i < MAX_VFX_PLAYERS; i++) {
         PLAYER_SLOTS[i] = new PlayerAnchorSlot();
      }
   }

   private NightfallPresenceVfxBridge() {
   }

   /** 清理全部游龙与雕塑缓存锚点（切维或退出世界时调用）。 */
   static void clear() {
      for (DragonAnchorSlot slot : DRAGON_SLOTS) {
         slot.entityId = Integer.MIN_VALUE;
         slot.updatedSeq = -100;
         slot.hasHead = false;
         slot.hasClaws = false;
      }
      for (PlayerAnchorSlot slot : PLAYER_SLOTS) {
         slot.reset(Integer.MIN_VALUE);
      }
      NightfallPresenceForm3Vfx.clear();
      NightfallPresenceAuraChoreographer.clearStaticState();
   }

   /** 记录当前帧二态游龙的头、口、双角、双须、前爪、中脊与尾尖世界坐标。 */
   static void recordDragonAnchors(int entityId, int dragonIndex, DraconicSpineBuilder builder, Vec3 cameraPos) {
      if (builder == null || cameraPos == null || builder.frameCount() < 3) {
         return;
      }
      DragonAnchorSlot target = null;
      DragonAnchorSlot free = null;
      DragonAnchorSlot oldest = DRAGON_SLOTS[0];
      for (DragonAnchorSlot slot : DRAGON_SLOTS) {
         if (slot.entityId == entityId && slot.dragonIndex == dragonIndex) {
            target = slot;
            break;
         }
         if (slot.entityId == Integer.MIN_VALUE && free == null) {
            free = slot;
         }
         if (slot.updatedSeq < oldest.updatedSeq) {
            oldest = slot;
         }
      }
      if (target == null) {
         target = (free != null) ? free : oldest;
         target.entityId = entityId;
         target.dragonIndex = dragonIndex;
      }
      target.updatedSeq = tickSeq;
      Vector3f tail = builder.tailTipRel();
      target.tailX = cameraPos.x + tail.x;
      target.tailY = cameraPos.y + tail.y;
      target.tailZ = cameraPos.z + tail.z;

      int midIdx = Math.min(builder.frameCount() - 1, builder.frameCount() / 2);
      Vector3f mid = builder.pointAt(midIdx);
      target.midX = cameraPos.x + mid.x;
      target.midY = cameraPos.y + mid.y;
      target.midZ = cameraPos.z + mid.z;

      Vector3f tang0 = builder.tangentAt(0);
      target.headTangX = -tang0.x;
      target.headTangY = -tang0.y;
      target.headTangZ = -tang0.z;

      target.hasHead = builder.hasHeadAnchors();
      if (target.hasHead) {
         Vector3f hc = builder.headCenterRel();
         Vector3f mc = builder.mouthCoreRel();
         Vector3f lh = builder.leftHornTipRel();
         Vector3f rh = builder.rightHornTipRel();
         Vector3f lw = builder.leftWhiskerTipRel();
         Vector3f rw = builder.rightWhiskerTipRel();
         target.headX = cameraPos.x + hc.x;
         target.headY = cameraPos.y + hc.y;
         target.headZ = cameraPos.z + hc.z;
         target.mouthX = cameraPos.x + mc.x;
         target.mouthY = cameraPos.y + mc.y;
         target.mouthZ = cameraPos.z + mc.z;
         target.lhX = cameraPos.x + lh.x;
         target.lhY = cameraPos.y + lh.y;
         target.lhZ = cameraPos.z + lh.z;
         target.rhX = cameraPos.x + rh.x;
         target.rhY = cameraPos.y + rh.y;
         target.rhZ = cameraPos.z + rh.z;
         target.lwX = cameraPos.x + lw.x;
         target.lwY = cameraPos.y + lw.y;
         target.lwZ = cameraPos.z + lw.z;
         target.rwX = cameraPos.x + rw.x;
         target.rwY = cameraPos.y + rw.y;
         target.rwZ = cameraPos.z + rw.z;
      }

      target.hasClaws = builder.clawCount() >= 2;
      if (target.hasClaws) {
         Vector3f c0 = builder.clawRel(0);
         Vector3f c1 = builder.clawRel(1);
         target.claw0X = cameraPos.x + c0.x;
         target.claw0Y = cameraPos.y + c0.y;
         target.claw0Z = cameraPos.z + c0.z;
         target.claw1X = cameraPos.x + c1.x;
         target.claw1Y = cameraPos.y + c1.y;
         target.claw1Z = cameraPos.z + c1.z;
      }
   }

   /** 记录二态背后巨型帝王天轮的实时中心与半径（输入为相机相对坐标）。 */
   static void recordForm2Halo(int entityId, float cx, float cy, float cz, float radius, float spread, Vec3 cam) {
      if (cam == null) return;
      PlayerAnchorSlot slot = acquirePlayerSlot(entityId);
      slot.haloUpdatedSeq = tickSeq;
      slot.haloCx = cam.x + cx;
      slot.haloCy = cam.y + cy;
      slot.haloCz = cam.z + cz;
      slot.haloRadius = Math.max(0.35F, radius);
      slot.haloSpread = Mth.clamp(spread, 0.25F, 2.0F);
   }

   /** 记录二态单颗升腾巨龙珠的实时坐标（索引 0..7，输入为相机相对坐标）。 */
   static void recordForm2Orb(int entityId, int orbIndex0to7, float rx, float ry, float rz, Vec3 cam) {
      if (cam == null || orbIndex0to7 < 0 || orbIndex0to7 >= FORM2_ORB_COUNT) return;
      PlayerAnchorSlot slot = acquirePlayerSlot(entityId);
      slot.orbUpdatedSeq[orbIndex0to7] = tickSeq;
      slot.orbX[orbIndex0to7] = cam.x + rx;
      slot.orbY[orbIndex0to7] = cam.y + ry;
      slot.orbZ[orbIndex0to7] = cam.z + rz;
   }

   /** 记录二态十二巨型神剑的单柄锋尖实时坐标（索引 0..11，输入为相机相对坐标）。 */
   static void recordForm2BladeTip(int entityId, int bladeIndex0to11, float rx, float ry, float rz, Vec3 cam) {
      if (cam == null || bladeIndex0to11 < 0 || bladeIndex0to11 >= FORM2_BLADE_COUNT) return;
      PlayerAnchorSlot slot = acquirePlayerSlot(entityId);
      slot.bladeUpdatedSeq[bladeIndex0to11] = tickSeq;
      slot.bladeX[bladeIndex0to11] = cam.x + rx;
      slot.bladeY[bladeIndex0to11] = cam.y + ry;
      slot.bladeZ[bladeIndex0to11] = cam.z + rz;
   }

   /** 记录一态巨型镇狱渊环中心、半径、巨龙首口核位置与挣扎波峰权重（输入为相机相对坐标）。 */
   static void recordForm1Anchor(
      int entityId,
      float ringCx, float ringCy, float ringCz, float ringR,
      float headMouthX, float headMouthY, float headMouthZ,
      float strugglePulse01, Vec3 cam
   ) {
      if (cam == null) return;
      PlayerAnchorSlot slot = acquirePlayerSlot(entityId);
      slot.f1UpdatedSeq = tickSeq;
      slot.f1RingCx = cam.x + ringCx;
      slot.f1RingCy = cam.y + ringCy;
      slot.f1RingCz = cam.z + ringCz;
      slot.f1RingR = Math.max(0.35F, ringR);
      slot.f1MouthX = cam.x + headMouthX;
      slot.f1MouthY = cam.y + headMouthY;
      slot.f1MouthZ = cam.z + headMouthZ;
      slot.f1StrugglePulse = Mth.clamp(strugglePulse01, 0.0F, 1.0F);
   }

   /** 记录一态六柄悬浮镇魔巨剑碑的单柄锋尖坐标（索引 0..5，输入为相机相对坐标）。 */
   static void recordForm1SwordTip(int entityId, int swordIndex0to5, float rx, float ry, float rz, Vec3 cam) {
      if (cam == null || swordIndex0to5 < 0 || swordIndex0to5 >= FORM1_SWORD_COUNT) return;
      PlayerAnchorSlot slot = acquirePlayerSlot(entityId);
      slot.f1SwordUpdatedSeq[swordIndex0to5] = tickSeq;
      slot.f1SwordX[swordIndex0to5] = cam.x + rx;
      slot.f1SwordY[swordIndex0to5] = cam.y + ry;
      slot.f1SwordZ[swordIndex0to5] = cam.z + rz;
   }

   @Nullable
   static PlayerAnchorSlot findPlayerSlot(int entityId) {
      for (PlayerAnchorSlot slot : PLAYER_SLOTS) {
         if (slot.entityId == entityId) {
            return slot;
         }
      }
      return null;
   }

   @Nullable
   static DragonAnchorSlot findDragonSlot(int entityId, int dragonIndex) {
      for (DragonAnchorSlot slot : DRAGON_SLOTS) {
         if (slot.entityId == entityId && slot.dragonIndex == dragonIndex && slot.isRecent()) {
            return slot;
         }
      }
      return null;
   }

   private static PlayerAnchorSlot acquirePlayerSlot(int entityId) {
      PlayerAnchorSlot free = null;
      PlayerAnchorSlot oldest = PLAYER_SLOTS[0];
      for (PlayerAnchorSlot slot : PLAYER_SLOTS) {
         if (slot.entityId == entityId) {
            slot.touchedSeq = tickSeq;
            return slot;
         }
         if (slot.entityId == Integer.MIN_VALUE && free == null) {
            free = slot;
         }
         if (slot.touchedSeq < oldest.touchedSeq) {
            oldest = slot;
         }
      }
      PlayerAnchorSlot chosen = (free != null) ? free : oldest;
      chosen.reset(entityId);
      return chosen;
   }

   /** 每客户端 tick 为近距活跃的一态与二态常驻奇观发射大尺度雷暴与大气特效。 */
   static void emitTick(GpuParticles particles) {
      if (particles == null) {
         return;
      }
      tickSeq++;
      NightfallPresenceForm3Vfx.advanceTick();
      NightfallPresenceAuraChoreographer.tickStaticState();

      NightfallConfigSnapshot cfg = NightfallConfigSnapshot.current();
      float cfgAlpha = cfg.presenceAlpha();
      if (!cfg.rendererEnabled() || !cfg.presenceEnabled() || cfgAlpha <= 0.05F) {
         return;
      }
      Collection<NightfallPresenceController.TrackedEntry> entries = NightfallPresenceController.INSTANCE.trackedEntries();
      if (entries.isEmpty()) {
         return;
      }

      // 预扫本 tick 活跃玩家最高形态，纯一态视野下覆盖层/风暴层/暗烟保持 0.0F（0% 暖金）
      float maxForm = -1.0F;
      boolean anyCombat = false;
      for (NightfallPresenceController.TrackedEntry entry : entries) {
         if (entry.player == null || entry.player.isRemoved() || !entry.player.isAlive() || entry.simplifiedLod) {
            continue;
         }
         NightfallPresencePhysics p = entry.physics;
         if (p.effectiveAlpha() * cfgAlpha <= 0.12F) {
            continue;
         }
         if (p.finalFormWeight() > 0.20F) {
            maxForm = 1.0F;
         } else if (p.awakenedFormWeight() > 0.20F) {
            maxForm = Math.max(maxForm, 0.50F);
         } else if (p.sealedFormWeight() > 0.20F && maxForm < 0.0F) {
            maxForm = 0.0F;
         }
         anyCombat |= p.combatSpring.value > 0.35F;
      }
      if (maxForm >= 0.0F) {
         NightfallDragonVfxOverlay.INSTANCE.setPresenceDominantForm(maxForm, anyCombat);
         NightfallWingStormVfx.INSTANCE.setPresenceDominantContext(maxForm, anyCombat);
         NightfallAtmosphereEmitter.INSTANCE.setLastSmokeForm(maxForm);
      }

      int processed = 0;
      for (NightfallPresenceController.TrackedEntry entry : entries) {
         if (processed >= MAX_VFX_PLAYERS) {
            break;
         }
         if (entry.player == null || entry.player.isRemoved() || !entry.player.isAlive() || entry.simplifiedLod) {
            continue;
         }
         NightfallPresencePhysics p = entry.physics;
         float eff = p.effectiveAlpha() * cfgAlpha;
         if (eff <= 0.12F) {
            continue;
         }
         PlayerAnchorSlot slot = acquirePlayerSlot(entry.entityId);
         if (p.isAscensionActive()) {
            if (!slot.ascensionBurstFired && p.ascensionProgress() >= 0.12F) {
               slot.ascensionBurstFired = true;
               NightfallPresenceAuraChoreographer.triggerAscensionBurst(p.basis, p.clearance(), p.ascensionToForm(), eff);
            }
         } else {
            slot.ascensionBurstFired = false;
         }

         float f5Vis = p.f5NearFadeVis();
         float w0 = p.sealedFormWeight();
         float w1 = p.awakenedFormWeight();
         float w2 = p.finalFormWeight();
         if (w2 > 0.20F) {
            NightfallPresenceForm3Vfx.emitForm3Atmosphere(entry, p, eff * w2, f5Vis, particles);
            processed++;
         } else if (w0 > 0.20F) {
            emitForm1Atmosphere(entry, slot, p, eff * w0, f5Vis, particles);
            processed++;
         } else if (w1 > 0.20F) {
            emitForm2Atmosphere(entry, slot, p, eff * w1, f5Vis, particles);
            processed++;
         }
      }
   }

   private static void emitForm1Atmosphere(
      NightfallPresenceController.TrackedEntry entry,
      PlayerAnchorSlot slot,
      NightfallPresencePhysics p,
      float strength,
      float f5Vis,
      GpuParticles particles
   ) {
      NightfallPresenceSpecs.BackBasis b = p.basis;
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float struggle = Math.max(slot.hasRecentForm1Anchor() ? slot.f1StrugglePulse : 0.0F, p.strugglePulse());
      float intensity = Math.max(combat, struggle);
      float rScale = NightfallPresenceAuraChoreographer.grandRadialScale(p.clearance(), p.mountFactor());
      float hScale = NightfallPresenceAuraChoreographer.grandHeightScale(p.clearance(), p.mountFactor());
      double feetX = b.feetX;
      double feetY = b.feetY;
      double feetZ = b.feetZ;

      double ringCx = slot.hasRecentForm1Anchor() ? slot.f1RingCx : (feetX - b.forward.x * (0.92F * rScale));
      double ringCy = slot.hasRecentForm1Anchor() ? slot.f1RingCy : (feetY + 2.18D * hScale);
      double ringCz = slot.hasRecentForm1Anchor() ? slot.f1RingCz : (feetZ - b.forward.z * (0.92F * rScale));
      float ringR = slot.hasRecentForm1Anchor() ? slot.f1RingR : (1.52F * rScale);

      // 1. 巨型渊紫封魔阵（r=2.35m）外缘与 6 柄巨剑碑周围升腾冷紫/冷绯雷晶光尘（0% 暖金）
      int count = intensity > 0.35F ? 7 : 5;
      for (int i = 0; i < count; i++) {
         double wx;
         double wy;
         double wz;
         int sIdx = (tickSeq + i) % FORM1_SWORD_COUNT;
         if (i < 2 && slot.hasRecentForm1Sword(sIdx)) {
            wx = slot.f1SwordX[sIdx] + (nextFloat() - 0.5F) * 0.28D;
            wy = slot.f1SwordY[sIdx] + (nextFloat() - 0.5F) * 0.28D;
            wz = slot.f1SwordZ[sIdx] + (nextFloat() - 0.5F) * 0.28D;
         } else {
            float ang = pickNonFrontAngle(b);
            float rad = (1.55F + nextFloat() * 1.15F) * rScale;
            wx = feetX + Mth.cos(ang) * rad;
            wy = feetY + (0.18D + nextFloat() * 2.40D) * hScale;
            wz = feetZ + Mth.sin(ang) * rad;
         }
         int rgb = NightfallAtmosphereEmitter.pickAccentRgb(0.0F, false, nextFloat());
         GpuParticles.Shape shape = (intensity > 0.40F && i == count - 1)
            ? GpuParticles.Shape.VELOCITY_STREAK
            : ((i & 1) == 0 ? GpuParticles.Shape.DIAMOND_CRYSTAL : GpuParticles.Shape.STAR_CORE);
         particles.spawn(
            wx, wy, wz,
            (nextFloat() - 0.5F) * 0.036F,
            0.052F + nextFloat() * (0.062F + 0.040F * intensity),
            (nextFloat() - 0.5F) * 0.036F,
            feetX, feetY + 2.60D * hScale, feetZ,
            0.0F, 1.0F, 0.0F,
            0.068F, 0.034F + nextFloat() * 0.024F, shape == GpuParticles.Shape.VELOCITY_STREAK ? 2.15F : 0.40F,
            rgb, (2.9F + intensity * 1.2F) * strength, 22 + (int)(nextFloat() * 16.0F),
            GpuParticles.Operator.KEPLER_VORTEX, shape
         );
      }

      // 2. 高频并发粗壮冷紫 3D 分叉雷锁网（0% 暖金，每 2 tick 生成 2~3 条，常驻 6~10 道并发）
      if (f5Vis > 0.38F && ((tickSeq + entry.entityId) & 1) == 0) {
         int boltN = intensity > 0.38F ? 3 : 2;
         for (int k = 0; k < boltN; k++) {
            int sIdx = (tickSeq + k * 2) % FORM1_SWORD_COUNT;
            double sx;
            double sy;
            double sz;
            double ex;
            double ey;
            double ez;
            if (k == 0 && slot.hasRecentForm1Sword(sIdx)) {
               sx = slot.f1SwordX[sIdx];
               sy = slot.f1SwordY[sIdx];
               sz = slot.f1SwordZ[sIdx];
               float a1 = nextFloat() * TAU;
               ex = ringCx + (b.left.x * Mth.cos(a1) + b.up.x * Mth.sin(a1)) * ringR;
               ey = ringCy + (b.left.y * Mth.cos(a1) + b.up.y * Mth.sin(a1)) * ringR;
               ez = ringCz + (b.left.z * Mth.cos(a1) + b.up.z * Mth.sin(a1)) * ringR;
            } else if (k == 1 && slot.hasRecentForm1Sword(sIdx) && slot.hasRecentForm1Sword((sIdx + 1) % FORM1_SWORD_COUNT)) {
               int sNext = (sIdx + 1) % FORM1_SWORD_COUNT;
               sx = slot.f1SwordX[sIdx];
               sy = slot.f1SwordY[sIdx];
               sz = slot.f1SwordZ[sIdx];
               ex = slot.f1SwordX[sNext];
               ey = slot.f1SwordY[sNext];
               ez = slot.f1SwordZ[sNext];
            } else {
               float a0 = nextFloat() * TAU;
               float a1 = a0 + (nextFloat() < 0.5F ? 1.0F : -1.0F) * (1.05F + nextFloat() * 1.15F);
               sx = ringCx + (b.left.x * Mth.cos(a0) + b.up.x * Mth.sin(a0)) * ringR;
               sy = ringCy + (b.left.y * Mth.cos(a0) + b.up.y * Mth.sin(a0)) * ringR;
               sz = ringCz + (b.left.z * Mth.cos(a0) + b.up.z * Mth.sin(a0)) * ringR;
               ex = ringCx + (b.left.x * Mth.cos(a1) + b.up.x * Mth.sin(a1)) * ringR;
               ey = ringCy + (b.left.y * Mth.cos(a1) + b.up.y * Mth.sin(a1)) * ringR;
               ez = ringCz + (b.left.z * Mth.cos(a1) + b.up.z * Mth.sin(a1)) * ringR;
            }
            float boltW = (0.115F + 0.052F * intensity) * Math.max(0.55F, rScale);
            NightfallDragonVfxOverlay.INSTANCE.spawnLightningBolt(
               sx, sy, sz, ex, ey, ez,
               (0.32F + 0.16F * intensity) * rScale, boltW,
               0.0F, 0.94F * strength * f5Vis, 6, true
            );
         }
      }

      // 3. 一态天降冷紫镇狱神雷柱（每 14~18 tick 或挣扎波峰自 y+6.2m 直劈阵外锚碑 + 贴地雷环 + 漆黑空间爪痕）
      int strikeCd = intensity > 0.38F ? 10 : 16;
      if (f5Vis > 0.42F && (tickSeq - slot.lastSkyStrikeTick) >= strikeCd) {
         slot.lastSkyStrikeTick = tickSeq;
         spawnSkyStrikePillar(b, feetX, feetY, feetZ, rScale, hScale, 2.25F, 6.40F, 0.0F, 0.0F, strength * f5Vis, particles);
      }

      // 4. 阵外玄墨压场暗云（远离玩家胸腹，置外围 r=2.0~2.9m 压实白昼草地底色）
      if (f5Vis > 0.38F && ((tickSeq + entry.entityId * 3) % 3) == 0) {
         float ang = pickNonFrontAngle(b);
         float rad = (2.05F + nextFloat() * 0.85F) * rScale;
         NightfallAtmosphereEmitter.INSTANCE.spawnDarkSmoke(
            feetX + Mth.cos(ang) * rad, feetY + 0.24D + nextFloat() * 0.55D, feetZ + Mth.sin(ang) * rad,
            (nextFloat() - 0.5F) * 0.024F, 0.014F + nextFloat() * 0.018F, (nextFloat() - 0.5F) * 0.024F,
            (0.82F + nextFloat() * 0.40F) * rScale, 0.022F, 0.42F * strength * f5Vis, 28, 0.98F
         );
      }

      // 5. 挣扎波峰 / 战斗态额外深渊空间撕裂爪痕（0% 暖金）
      if (f5Vis > 0.48F && intensity > 0.42F && (tickSeq - slot.lastRiftTick) >= 18) {
         slot.lastRiftTick = tickSeq;
         int pickSword = (tickSeq / 18) % FORM1_SWORD_COUNT;
         double rx = slot.hasRecentForm1Sword(pickSword) ? slot.f1SwordX[pickSword] : (ringCx + b.left.x * ((pickSword < 3 ? 1.0F : -1.0F) * ringR * 1.25F));
         double ry = slot.hasRecentForm1Sword(pickSword) ? slot.f1SwordY[pickSword] : (ringCy + 0.35D * hScale);
         double rz = slot.hasRecentForm1Sword(pickSword) ? slot.f1SwordZ[pickSword] : (ringCz + b.left.z * ((pickSword < 3 ? 1.0F : -1.0F) * ringR * 1.25F));
         TMP_AXIS.set(b.up).mul(0.86F).fma(((pickSword & 1) == 0 ? 0.46F : -0.46F), b.left).normalize();
         NightfallWingStormVfx.INSTANCE.spawnPresenceVoidRift(
            rx, ry, rz, 0.0F, 0.016F, 0.0F,
            TMP_AXIS, 0.78F * rScale, 1.22F * hScale,
            pickSword & 3, (pickSword & 1) == 1,
            0.0F, 0.0F, 0.92F * strength * f5Vis, 18
         );
      }
   }

   private static void emitForm2Atmosphere(
      NightfallPresenceController.TrackedEntry entry,
      PlayerAnchorSlot slot,
      NightfallPresencePhysics p,
      float strength,
      float f5Vis,
      GpuParticles particles
   ) {
      NightfallPresenceSpecs.BackBasis b = p.basis;
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float dive = p.diveStrength();
      float rScale = NightfallPresenceAuraChoreographer.grandRadialScale(p.clearance(), p.mountFactor());
      float hScale = NightfallPresenceAuraChoreographer.grandHeightScale(p.clearance(), p.mountFactor());
      double feetX = b.feetX;
      double feetY = b.feetY;
      double feetZ = b.feetZ;

      // 1. 盘天双巨龙（6.6m）全骨骼泼墨长尾迹（左紫渊、右帝王真金）与角尖高频冠电
      for (int d = 0; d < 2; d++) {
         DragonAnchorSlot dSlot = findDragonSlot(entry.entityId, d);
         if (dSlot == null) {
            continue;
         }
         float goldBias = (d == 0) ? 0.0F : 0.96F;
         float spd = combat > 0.35F ? 0.96F : 0.62F;
         float trailAlpha = 0.90F * strength * Mth.clamp(f5Vis, 0.25F, 1.0F);
         float wScale = Math.max(0.55F, rScale);
         int keyBase = 4000 + (entry.entityId & 0xFF) * 16 + d * 8;
         NightfallDragonVfxOverlay.INSTANCE.recordPresenceTrail(
            keyBase, dSlot.tailX, dSlot.tailY, dSlot.tailZ,
            0.22F * wScale, 0.032F * wScale, 0.50F, goldBias, spd, trailAlpha, 0.21F + d * 0.37F
         );
         if (dSlot.hasHead) {
            NightfallDragonVfxOverlay.INSTANCE.recordPresenceTrail(
               keyBase + 1, dSlot.lhX, dSlot.lhY, dSlot.lhZ,
               0.095F * wScale, 0.016F * wScale, 0.50F, goldBias, spd, trailAlpha * 0.92F, 0.43F
            );
            NightfallDragonVfxOverlay.INSTANCE.recordPresenceTrail(
               keyBase + 2, dSlot.rhX, dSlot.rhY, dSlot.rhZ,
               0.095F * wScale, 0.016F * wScale, 0.50F, goldBias, spd, trailAlpha * 0.92F, 0.77F
            );
            NightfallDragonVfxOverlay.INSTANCE.recordPresenceTrail(
               keyBase + 3, dSlot.lwX, dSlot.lwY, dSlot.lwZ,
               0.064F * wScale, 0.012F * wScale, 0.50F, goldBias, spd, trailAlpha * 0.84F, 0.31F
            );
            NightfallDragonVfxOverlay.INSTANCE.recordPresenceTrail(
               keyBase + 4, dSlot.rwX, dSlot.rwY, dSlot.rwZ,
               0.064F * wScale, 0.012F * wScale, 0.50F, goldBias, spd, trailAlpha * 0.84F, 0.63F
            );
            // 双巨龙角间冠冕狂雷
            if (f5Vis > 0.42F && ((tickSeq + d) % 3) == 0) {
               NightfallDragonVfxOverlay.INSTANCE.spawnLightningBolt(
                  dSlot.lhX, dSlot.lhY, dSlot.lhZ, dSlot.rhX, dSlot.rhY, dSlot.rhZ,
                  0.18F * wScale, 0.095F * wScale, goldBias, 0.94F * strength * f5Vis, 5, true
               );
            }
         }
         if (dSlot.hasClaws) {
            NightfallDragonVfxOverlay.INSTANCE.recordPresenceTrail(
               keyBase + 5, dSlot.claw0X, dSlot.claw0Y, dSlot.claw0Z,
               0.088F * wScale, 0.014F * wScale, 0.50F, goldBias, spd, trailAlpha * 0.82F, 0.55F
            );
            NightfallDragonVfxOverlay.INSTANCE.recordPresenceTrail(
               keyBase + 6, dSlot.claw1X, dSlot.claw1Y, dSlot.claw1Z,
               0.088F * wScale, 0.014F * wScale, 0.50F, goldBias, spd, trailAlpha * 0.82F, 0.87F
            );
         }

         if (dSlot.hasHead && f5Vis > 0.48F && dive > 0.45F && (tickSeq - slot.lastDragonRingTick) >= 12) {
            slot.lastDragonRingTick = tickSeq;
            TMP_AXIS.set(dSlot.headTangX, dSlot.headTangY, dSlot.headTangZ);
            NightfallDragonVfxOverlay.INSTANCE.spawnQiRing(
               new Vec3(dSlot.headX, dSlot.headY, dSlot.headZ), TMP_AXIS,
               0.42F * rScale, 1.55F * rScale, 0.50F, 14, 0.54F * strength * f5Vis, goldBias
            );
         }
      }

      // 2. 高频并发粗壮立体紫金雷暴网（每 tick 发射 2 条，战斗态 3 条，寿命 5~7 tick，同屏常驻 10~14 道刺目分叉狂雷）
      if (f5Vis > 0.38F) {
         int boltN = combat > 0.35F ? 3 : 2;
         double hcx = slot.hasRecentForm2Halo() ? slot.haloCx : (feetX - b.forward.x * (1.05F * rScale));
         double hcy = slot.hasRecentForm2Halo() ? slot.haloCy : (feetY + 2.48D * hScale);
         double hcz = slot.hasRecentForm2Halo() ? slot.haloCz : (feetZ - b.forward.z * (1.05F * rScale));
         float haloR = slot.hasRecentForm2Halo() ? slot.haloRadius : (1.65F * rScale);
         float wScale = Math.max(0.55F, rScale);

         for (int k = 0; k < boltN; k++) {
            int modePick = (tickSeq * 3 + k) % 4;
            double sx;
            double sy;
            double sz;
            double ex;
            double ey;
            double ez;
            float boltGold;

            if (modePick == 0) {
               // 巨型神剑锋尖 <-> 同侧巨天轮外缘星棘（保持同侧连线，不横穿天轮中心空洞）
               int bIdx = (tickSeq + k * 5) % FORM2_BLADE_COUNT;
               boolean leftSide = (bIdx < 6);
               float ang = leftSide
                  ? (-1.05F + nextFloat() * 2.10F)
                  : (Mth.PI - 1.05F + nextFloat() * 2.10F);
               ex = hcx + (b.left.x * Mth.cos(ang) + b.up.x * Mth.sin(ang)) * haloR;
               ey = hcy + (b.left.y * Mth.cos(ang) + b.up.y * Mth.sin(ang)) * haloR;
               ez = hcz + (b.left.z * Mth.cos(ang) + b.up.z * Mth.sin(ang)) * haloR;
               if (slot.hasRecentForm2Blade(bIdx)) {
                  sx = slot.bladeX[bIdx];
                  sy = slot.bladeY[bIdx];
                  sz = slot.bladeZ[bIdx];
               } else {
                  float side = leftSide ? 1.0F : -1.0F;
                  sx = hcx + b.left.x * (side * 2.85F * rScale);
                  sy = hcy + (nextFloat() - 0.25F) * 1.90F * hScale;
                  sz = hcz + b.left.z * (side * 2.85F * rScale);
               }
               boltGold = leftSide ? 0.08F : 0.96F;
            } else if (modePick == 1) {
               // 凌空巨龙珠 <-> 同侧巨剑锋尖或同侧巨天轮外缘（不跨中轴横穿天轮空洞）
               int oIdx = (tickSeq + k * 3) & 7;
               if (slot.hasRecentForm2Orb(oIdx)) {
                  sx = slot.orbX[oIdx];
                  sy = slot.orbY[oIdx];
                  sz = slot.orbZ[oIdx];
               } else {
                  float ang = pickNonFrontAngle(b);
                  sx = feetX + Mth.cos(ang) * (2.80F * rScale);
                  sy = feetY + (1.20D + nextFloat() * 1.60D) * hScale;
                  sz = feetZ + Mth.sin(ang) * (2.80F * rScale);
               }
               boolean orbLeft = ((sx - feetX) * b.left.x + (sz - feetZ) * b.left.z) >= 0.0D;
               int bIdx = (orbLeft ? 0 : 6) + ((oIdx + k) % 6);
               if (slot.hasRecentForm2Blade(bIdx)) {
                  ex = slot.bladeX[bIdx];
                  ey = slot.bladeY[bIdx];
                  ez = slot.bladeZ[bIdx];
               } else {
                  float side = orbLeft ? 1.0F : -1.0F;
                  ex = hcx + b.left.x * (side * haloR);
                  ey = hcy + 0.65D * hScale;
                  ez = hcz + b.left.z * (side * haloR);
               }
               boltGold = orbLeft ? 0.14F : 0.96F;
            } else if (modePick == 2) {
               // 盘天双巨龙（角/爪/龙脊）沿各自外侧龙躯狂放弧雷，或沿巨天轮外弧短弦跃电（不穿过圆心）
               int d = (tickSeq + k) & 1;
               DragonAnchorSlot dSlot = findDragonSlot(entry.entityId, d);
               if (dSlot != null && dSlot.hasHead) {
                  sx = dSlot.hasClaws && ((tickSeq & 2) == 0) ? dSlot.claw0X : dSlot.lhX;
                  sy = dSlot.hasClaws && ((tickSeq & 2) == 0) ? dSlot.claw0Y : dSlot.lhY;
                  sz = dSlot.hasClaws && ((tickSeq & 2) == 0) ? dSlot.claw0Z : dSlot.lhZ;
                  ex = dSlot.midX + (nextFloat() - 0.5F) * 0.65D * rScale;
                  ey = dSlot.midY + (nextFloat() - 0.5F) * 0.65D * hScale;
                  ez = dSlot.midZ + (nextFloat() - 0.5F) * 0.65D * rScale;
                  boltGold = (d == 0) ? 0.04F : 0.98F;
               } else {
                  float a0 = nextFloat() * TAU;
                  float a1 = a0 + (nextFloat() < 0.5F ? 0.72F : -0.72F);
                  sx = hcx + (b.left.x * Mth.cos(a0) + b.up.x * Mth.sin(a0)) * haloR;
                  sy = hcy + (b.left.y * Mth.cos(a0) + b.up.y * Mth.sin(a0)) * haloR;
                  sz = hcz + (b.left.z * Mth.cos(a0) + b.up.z * Mth.sin(a0)) * haloR;
                  ex = hcx + (b.left.x * Mth.cos(a1) + b.up.x * Mth.sin(a1)) * haloR;
                  ey = hcy + (b.left.y * Mth.cos(a1) + b.up.y * Mth.sin(a1)) * haloR;
                  ez = hcz + (b.left.z * Mth.cos(a1) + b.up.z * Mth.sin(a1)) * haloR;
                  boltGold = (d == 0) ? 0.12F : 0.95F;
               }
            } else {
               // 高空跨翼电弧经由巨天轮 12 点钟主龙冕顶峰中继，绕开天轮中心空洞保持 F5 准星清晰
               boolean leftLeg = ((tickSeq + k) & 1) == 0;
               int bladePick = leftLeg ? (tickSeq % 3) : (6 + (tickSeq % 3));
               double crownX = hcx + b.up.x * (haloR * 1.18F);
               double crownY = hcy + b.up.y * (haloR * 1.18F);
               double crownZ = hcz + b.up.z * (haloR * 1.18F);
               sx = crownX;
               sy = crownY;
               sz = crownZ;
               if (slot.hasRecentForm2Blade(bladePick)) {
                  ex = slot.bladeX[bladePick];
                  ey = slot.bladeY[bladePick];
                  ez = slot.bladeZ[bladePick];
               } else {
                  float side = leftLeg ? 1.0F : -1.0F;
                  ex = hcx + b.left.x * (side * 2.55F * rScale) + b.up.x * (0.95F * hScale);
                  ey = hcy + b.left.y * (side * 2.55F * rScale) + b.up.y * (0.95F * hScale);
                  ez = hcz + b.left.z * (side * 2.55F * rScale) + b.up.z * (0.95F * hScale);
               }
               boltGold = leftLeg ? 0.14F : 0.96F;
            }

            float boltW = (0.125F + 0.055F * combat) * wScale;
            float jitter = (0.36F + 0.18F * combat) * wScale;
            NightfallDragonVfxOverlay.INSTANCE.spawnLightningBolt(
               sx, sy, sz, ex, ey, ez,
               jitter, boltW, boltGold, 0.95F * strength * f5Vis, 5 + (k & 1), true
            );
         }
      }

      // 3. 天降紫金神雷柱（每 11 tick，战斗态每 6 tick，自 y+7.0m 苍穹直劈圣阵外缘 + 贴地雷环 + 裂痕 + 飞屑）
      int strikeCd = combat > 0.35F ? 6 : 11;
      if (f5Vis > 0.42F && (tickSeq - slot.lastSkyStrikeTick) >= strikeCd) {
         slot.lastSkyStrikeTick = tickSeq;
         int strikes = combat > 0.45F ? 2 : 1;
         for (int s = 0; s < strikes; s++) {
            float gold = ((tickSeq + s) & 1) == 0 ? 0.96F : 0.10F;
            spawnSkyStrikePillar(b, feetX, feetY, feetZ, rScale, hScale, 2.85F, 7.20F, 0.50F, gold, strength * f5Vis, particles);
         }
      }

      // 4. 大尺度雷域紫金旋升晶尘（从 r=2.8m 外阵与 12 巨剑直冲 y+5.4m 天穹）
      int count = combat > 0.35F ? 9 : 6;
      for (int i = 0; i < count; i++) {
         float r = nextFloat();
         double wx;
         double wy;
         double wz;
         boolean goldFocus;
         if (i < 2) {
            int orbIdx = (tickSeq + i * 3) & 7;
            if (slot.hasRecentForm2Orb(orbIdx)) {
               wx = slot.orbX[orbIdx] + (nextFloat() - 0.5F) * 0.28D;
               wy = slot.orbY[orbIdx] + 0.12D + nextFloat() * 0.32D;
               wz = slot.orbZ[orbIdx] + (nextFloat() - 0.5F) * 0.28D;
            } else {
               float ang = pickNonFrontAngle(b);
               float rad = (2.45F + nextFloat() * 0.65F) * rScale;
               wx = feetX + Mth.cos(ang) * rad;
               wy = feetY + (0.60D + nextFloat() * 2.10D) * hScale;
               wz = feetZ + Mth.sin(ang) * rad;
            }
            goldFocus = true;
         } else if (i < 4) {
            int bladeIdx = (tickSeq + i * 2) % FORM2_BLADE_COUNT;
            if (slot.hasRecentForm2Blade(bladeIdx)) {
               wx = slot.bladeX[bladeIdx] + (nextFloat() - 0.5F) * 0.30D;
               wy = slot.bladeY[bladeIdx] + (nextFloat() - 0.5F) * 0.30D;
               wz = slot.bladeZ[bladeIdx] + (nextFloat() - 0.5F) * 0.30D;
            } else {
               float side = (nextFloat() < 0.5F ? -1.0F : 1.0F) * (1.60F + nextFloat() * 1.60F) * rScale;
               wx = feetX + b.left.x * side - b.forward.x * (1.05F * rScale);
               wy = feetY + (1.40D + nextFloat() * 3.20D) * hScale;
               wz = feetZ + b.left.z * side - b.forward.z * (1.05F * rScale);
            }
            goldFocus = r > 0.44F;
         } else {
            float ang = pickNonFrontAngle(b);
            float rad = (1.85F + nextFloat() * 1.55F) * rScale;
            wx = feetX + Mth.cos(ang) * rad;
            wy = feetY + (0.45D + nextFloat() * 4.65D) * hScale;
            wz = feetZ + Mth.sin(ang) * rad;
            goldFocus = r > 0.48F;
         }
         int rgb = NightfallAtmosphereEmitter.pickAccentRgb(0.50F, goldFocus, r);
         GpuParticles.Shape shape;
         float stretch = 0.38F;
         if ((combat > 0.35F || i == count - 1) && r > 0.65F) {
            shape = GpuParticles.Shape.VELOCITY_STREAK;
            stretch = 2.15F;
         } else if (r < 0.44F) {
            shape = GpuParticles.Shape.DIAMOND_CRYSTAL;
         } else if (r < 0.78F) {
            shape = GpuParticles.Shape.GROUND_EMBER;
         } else {
            shape = GpuParticles.Shape.STAR_CORE;
         }
         particles.spawn(
            wx, wy, wz,
            (nextFloat() - 0.5F) * 0.044F,
            0.056F + nextFloat() * 0.072F,
            (nextFloat() - 0.5F) * 0.044F,
            feetX, feetY + 3.40D * hScale, feetZ,
            0.0F, 1.0F, 0.0F,
            0.082F, 0.036F + nextFloat() * 0.028F, stretch,
            rgb, (3.0F + combat * 1.1F) * strength, 22 + (int)(nextFloat() * 20.0F),
            GpuParticles.Operator.KEPLER_VORTEX, shape
         );
      }

      // 5. 巨型圣阵外缘玄墨暗云（r=2.55~3.55m 远离胸腹，为前景紫金雷暴提供高对比墨底）
      if (f5Vis > 0.40F && ((tickSeq + entry.entityId * 5) % 3) == 0) {
         float ang = pickNonFrontAngle(b);
         float rad = (2.55F + nextFloat() * 1.00F) * rScale;
         NightfallAtmosphereEmitter.INSTANCE.spawnDarkSmoke(
            feetX + Mth.cos(ang) * rad, feetY + 0.25D + nextFloat() * 0.65D, feetZ + Mth.sin(ang) * rad,
            (nextFloat() - 0.5F) * 0.026F, 0.022F + nextFloat() * 0.024F, (nextFloat() - 0.5F) * 0.026F,
            (0.92F + nextFloat() * 0.48F) * rScale, 0.024F, 0.40F * strength * f5Vis, 28, 0.72F
         );
      }

      // 6. 战斗态外侧翻飞暗曜碎鳞与大尺度弯月墨风弧
      if (f5Vis > 0.48F && combat > 0.38F) {
         if ((tickSeq % 2) == 0) {
            int bIdx = tickSeq % FORM2_BLADE_COUNT;
            double sx = slot.hasRecentForm2Blade(bIdx) ? slot.bladeX[bIdx] : (feetX + b.left.x * (bIdx < 6 ? 2.5D : -2.5D) * rScale);
            double sy = slot.hasRecentForm2Blade(bIdx) ? slot.bladeY[bIdx] : (feetY + 2.60D * hScale);
            double sz = slot.hasRecentForm2Blade(bIdx) ? slot.bladeZ[bIdx] : (feetZ - b.forward.z * (1.05D * rScale));
            float outSign = (bIdx < 6) ? 1.0F : -1.0F;
            NightfallWingStormVfx.INSTANCE.spawnPresenceObsidianShard(
               sx, sy, sz,
               b.left.x * (outSign * 0.14F) + (nextFloat() - 0.5F) * 0.07F,
               0.06F + nextFloat() * 0.08F,
               b.left.z * (outSign * 0.14F) + (nextFloat() - 0.5F) * 0.07F,
               0.006F, (0.18F + nextFloat() * 0.12F) * Math.max(0.55F, rScale), bIdx & 3,
               0.50F, (bIdx < 6) ? 0.14F : 0.96F, 0.90F * strength * f5Vis, 20
            );
         }
         if ((tickSeq - slot.lastGustTick) >= 14) {
            slot.lastGustTick = tickSeq;
            float side = ((tickSeq / 14) & 1) == 0 ? 1.0F : -1.0F;
            TMP_AXIS.set(b.left).mul(side * 0.78F).fma(0.45F, b.up).fma(-0.42F, b.forward).normalize();
            TMP_SWEEP.set(b.up).mul(-0.85F).fma(-0.52F, b.forward).normalize();
            NightfallWingStormVfx.INSTANCE.spawnPresenceCrescentGust(
               feetX + b.left.x * (side * 2.35F * rScale) - b.forward.x * (0.90F * rScale),
               feetY + 2.45D * hScale,
               feetZ + b.left.z * (side * 2.35F * rScale) - b.forward.z * (0.90F * rScale),
               TMP_AXIS.x * 0.18F, TMP_AXIS.y * 0.11F, TMP_AXIS.z * 0.18F,
               TMP_AXIS, TMP_SWEEP, 0.95F * rScale, 2.65F * rScale,
               0.50F, side > 0.0F ? 0.12F : 0.96F, 0.70F * strength * f5Vis, 15
            );
         }
      }
   }

   /** 从高空向圣阵外缘（避开玩家正前窄区）直劈主副双叠天降神雷柱，并触发贴地雷环、空间裂痕与高速飞屑。 */
   private static void spawnSkyStrikePillar(
      NightfallPresenceSpecs.BackBasis b,
      double feetX, double feetY, double feetZ,
      float rScale, float hScale, float baseRingR, float baseSkyH,
      float form01, float goldBias, float alpha, GpuParticles particles
   ) {
      float ang = pickNonFrontAngle(b);
      float ca = Mth.cos(ang);
      float sa = Mth.sin(ang);
      float strikeR = (baseRingR * (0.86F + nextFloat() * 0.22F)) * rScale;
      double gx = feetX + ca * strikeR;
      double gy = feetY + 0.12D;
      double gz = feetZ + sa * strikeR;

      float skyH = (baseSkyH * (0.90F + nextFloat() * 0.22F)) * hScale;
      double sx = gx + (nextFloat() - 0.5F) * (1.35D * rScale);
      double sy = feetY + skyH;
      double sz = gz + (nextFloat() - 0.5F) * (1.35D * rScale);
      float wScale = Math.max(0.55F, rScale);

      // 主神雷柱（加宽分叉闪电）+ 伴生偏折副雷
      NightfallDragonVfxOverlay.INSTANCE.spawnLightningBolt(
         sx, sy, sz, gx, gy, gz,
         0.56F * wScale, 0.23F * wScale, goldBias, 0.98F * alpha, 7, true
      );
      NightfallDragonVfxOverlay.INSTANCE.spawnLightningBolt(
         sx + (nextFloat() - 0.5F) * 0.9D * rScale, sy - 0.5D * hScale, sz + (nextFloat() - 0.5F) * 0.9D * rScale,
         gx + (nextFloat() - 0.5F) * 0.5D * rScale, gy + 0.2D, gz + (nextFloat() - 0.5F) * 0.5D * rScale,
         0.48F * wScale, 0.14F * wScale, form01 < 0.28F ? 0.0F : (1.0F - goldBias), 0.90F * alpha, 6, true
      );

      // 落点贴地急扩雷环
      NightfallDragonVfxOverlay.INSTANCE.spawnQiRing(
         new Vec3(gx, gy + 0.06D, gz), UP_AXIS,
         0.38F * rScale, 2.05F * rScale, form01, 13, 0.62F * alpha, goldBias
      );

      // 落点上方外侧撕开一道漆黑深渊空间裂痕
      TMP_AXIS.set(ca * 0.28F, 0.94F, sa * 0.28F).normalize();
      NightfallWingStormVfx.INSTANCE.spawnPresenceVoidRift(
         gx, gy + 1.15D * hScale, gz, ca * 0.015F, 0.018F, sa * 0.015F,
         TMP_AXIS, 0.68F * rScale, 1.35F * hScale,
         (int)(nextFloat() * 3.999F), nextFloat() < 0.5F,
         form01, goldBias, 0.88F * alpha, 16
      );

      // 落点飞溅暗曜雷晶碎屑与放射高速火星流线
      for (int i = 0; i < 8; i++) {
         float fa = (i / 8.0F) * TAU + nextFloat() * 0.35F;
         float fc = Mth.cos(fa);
         float fs = Mth.sin(fa);
         float spd = 0.11F + nextFloat() * 0.12F;
         NightfallWingStormVfx.INSTANCE.spawnPresenceObsidianShard(
            gx, gy + 0.22D, gz, fc * spd, 0.14F + nextFloat() * 0.16F, fs * spd,
            0.012F, (0.14F + nextFloat() * 0.09F) * wScale, i & 3,
            form01, goldBias, 0.90F * alpha, 18 + (i % 8)
         );
         int rgb = NightfallAtmosphereEmitter.pickAccentRgb(form01, goldBias > 0.5F, nextFloat());
         particles.spawn(
            gx, gy + 0.20D, gz,
            fc * (0.20F + nextFloat() * 0.16F), 0.14F + nextFloat() * 0.18F, fs * (0.20F + nextFloat() * 0.16F),
            gx, gy + 1.0D, gz, 0.0F, 1.0F, 0.0F,
            0.0F, 0.042F, 2.25F, rgb, 3.6F * alpha, 10 + (i % 6),
            GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.VELOCITY_STREAK
         );
      }
   }

   /** 在水平 360° 避开玩家正前方 ±42° 走廊后随机采样世界方位角（弧度）。 */
   private static float pickNonFrontAngle(NightfallPresenceSpecs.BackBasis b) {
      float fwdAng = (float)Math.atan2(b.forward.z, b.forward.x);
      float offset = 0.74F + nextFloat() * (TAU - 1.48F);
      return fwdAng + offset;
   }

   private static float nextFloat() {
      int x = rngState;
      x ^= x << 13;
      x ^= x >>> 17;
      x ^= x << 5;
      rngState = x;
      return (x & 0x7FFFFFFF) / (float)0x7FFFFFFF;
   }
}
