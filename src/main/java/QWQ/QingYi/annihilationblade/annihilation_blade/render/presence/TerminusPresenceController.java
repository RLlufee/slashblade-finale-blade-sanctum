package QWQ.QingYi.annihilationblade.annihilation_blade.render.presence;

import QWQ.QingYi.annihilationblade.annihilation_blade.item.AnnihilationBladeItemSupport;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationblade.render_engine.EngineCutsceneBridge;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃纯客户端常驻奇观「多层空间破裂」总控制器（Step T2.3 五层全量重铸版）。
 * <p>
 * <ul>
 *   <li>零服务端发包，扫描 96m 内最多 8 位持有湮灭之刃的玩家并合批绘制五层几何；</li>
 *   <li>画质阶梯智能控载：主碎镜 4/6/8 片、小碎晶 6/10/14/16 枚，低配保留关键轨位与标志主弧轮廓；</li>
 *   <li>7 段平滑贝塞尔弯曲牵引丝（逐段燃亮 → 触镜微闪 → 尾部断开消失）+ 剥离/拔刀小碎晶短促流光轨迹。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPresenceController implements TerminusPhaseState.CeremonyListener {
   public static final TerminusPresenceController INSTANCE = new TerminusPresenceController();

   private static final double MAX_TRACK_DIST_SQ = 96.0 * 96.0;
   private static final int MAX_TRACKED_PLAYERS = ShadowProxy.MAX_PLAYERS;
   private static final int TETHER_SEGMENTS = 7;

   private static final class TrackedEntry {
      final int entityId;
      final TerminusPresencePhysics physics = new TerminusPresencePhysics();
      final Vec3[] shardAnchors = new Vec3[TerminusPresencePhysics.MAX_SHARDS];
      final Vec3[] microAnchors = new Vec3[TerminusPresencePhysics.MAX_MICRO_SHARDS];
      final Vec3[] microPrevAnchors = new Vec3[TerminusPresencePhysics.MAX_MICRO_SHARDS];
      final Vec3[] riftCenter = new Vec3[1];
      Player player;
      boolean holdingBlade;
      int missingTicks;
      int particleTick;

      TrackedEntry(int entityId, Player player) {
         this.entityId = entityId;
         this.player = player;
      }
   }

   private final Map<Integer, TrackedEntry> tracked = new HashMap<>();
   @Nullable private TerminusPresenceFx liveFx;
   private int lastVisibleCount;

   private TerminusPresenceController() {
   }

   @Override
   public void onUnsheathe(LocalPlayer player) {
      if (player == null) {
         return;
      }
      TrackedEntry entry = this.tracked.get(player.getId());
      if (entry == null && this.tracked.size() < MAX_TRACKED_PLAYERS) {
         entry = new TrackedEntry(player.getId(), player);
         this.tracked.put(player.getId(), entry);
      }
      if (entry != null) {
         entry.player = player;
         entry.holdingBlade = true;
         entry.missingTicks = 0;
         entry.physics.triggerUnsheatheBurst();
         this.ensureLiveFx();
      }
   }

   @Override
   public void onSheathe(LocalPlayer player) {
      if (player == null) {
         return;
      }
      TrackedEntry entry = this.tracked.get(player.getId());
      if (entry != null) {
         entry.physics.triggerSheatheSeal();
      }
   }

   public void tick(@Nullable ClientLevel level) {
      if (level == null) {
         this.clear();
         return;
      }
      TerminusConfigSnapshot cfg = TerminusConfigSnapshot.current();
      boolean allowed = EngineConfigSnapshot.current().rendererEnabled()
         && cfg.presenceEnabled()
         && cfg.presenceAlpha() > 0.005F;

      for (TrackedEntry entry : this.tracked.values()) {
         entry.holdingBlade = false;
      }

      if (allowed) {
         Minecraft mc = Minecraft.getInstance();
         Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
         for (Player player : level.players()) {
            if (player == null || !player.isAlive() || player.isSpectator() || player.isInvisible()) {
               continue;
            }
            if (player.position().distanceToSqr(camPos) > MAX_TRACK_DIST_SQ) {
               continue;
            }
            if (!AnnihilationBladeItemSupport.isHoldingAnnihilationBlade(player)) {
               continue;
            }
            TrackedEntry entry = this.tracked.get(player.getId());
            if (entry == null) {
               if (this.tracked.size() >= MAX_TRACKED_PLAYERS) {
                  continue;
               }
               entry = new TrackedEntry(player.getId(), player);
               this.tracked.put(player.getId(), entry);
            }
            entry.player = player;
            entry.holdingBlade = true;
            entry.missingTicks = 0;
         }
      }

      Iterator<Map.Entry<Integer, TrackedEntry>> it = this.tracked.entrySet().iterator();
      while (it.hasNext()) {
         TrackedEntry entry = it.next().getValue();
         if (!entry.holdingBlade) {
            entry.missingTicks++;
            boolean removed = entry.player == null || !entry.player.isAlive() || entry.player.isRemoved();
            boolean animDone = entry.physics.deploySpring.value <= 0.015F
               && entry.physics.unsheatheWaveProgress() < 0.0F
               && entry.physics.sheatheSealStrength() <= 0.01F;
            if (removed || (animDone && entry.missingTicks > 6) || entry.missingTicks > 54) {
               it.remove();
            }
         }
      }

      if (!this.tracked.isEmpty()) {
         this.ensureLiveFx();
         if (FxCompat.shaderPackActive() && !this.hasVisibleGeometry()) {
            ShadowProxy.INSTANCE.beginRecordFrame();
            for (TrackedEntry entry : this.tracked.values()) {
               if (entry.player != null && !entry.player.isRemoved() && entry.player.isAlive()) {
                  entry.physics.updateForPlayer(entry.player, entry.holdingBlade, true, 1.0F);
                  if (entry.physics.deploySpring.value > 0.05F) {
                     ShadowProxy.PlayerSlot slot = ShadowProxy.INSTANCE.acquireForRecord(entry.entityId);
                     recordShadowOnlyShards(slot, entry.physics, 6);
                  }
               }
            }
            ShadowProxy.INSTANCE.commitAndSwap();
         }
      } else {
         this.lastVisibleCount = 0;
      }
   }

   private void ensureLiveFx() {
      if (this.liveFx == null || this.liveFx.finished()) {
         this.liveFx = TerminusPresenceFx.createLiveControllerFx();
         EngineManager.add(this.liveFx);
      } else {
         this.liveFx.extendLife(20);
      }
   }

   void onLiveFxRemoved(TerminusPresenceFx fx) {
      if (this.liveFx == fx) {
         this.liveFx = null;
      }
   }

   public boolean hasActiveEntries() {
      return !this.tracked.isEmpty();
   }

   public boolean hasVisibleGeometry() {
      if (this.tracked.isEmpty()) {
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      boolean isFirstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON && !EngineCutsceneBridge.isCameraActive();
      int localId = mc.player != null ? mc.player.getId() : Integer.MIN_VALUE;
      for (TrackedEntry entry : this.tracked.values()) {
         if (entry.player == null || entry.player.isRemoved()) {
            continue;
         }
         boolean localFp = isFirstPerson && entry.entityId == localId;
         boolean hasPulse = entry.physics.unsheatheWaveProgress() >= 0.0F || entry.physics.sheatheSealStrength() > 0.01F;
         if (!localFp || entry.physics.fpFadeSpring.value > 0.008F || hasPulse) {
            return true;
         }
      }
      return false;
   }

   @Nullable
   public Vec3 primaryMirrorCaptureCenter(Vec3 cameraPos) {
      if (this.tracked.isEmpty()) {
         return null;
      }
      Minecraft mc = Minecraft.getInstance();
      boolean isFirstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON && !EngineCutsceneBridge.isCameraActive();
      int localId = mc.player != null ? mc.player.getId() : Integer.MIN_VALUE;
      Vec3 best = null;
      double bestDistSq = 36.0 * 36.0;
      for (TrackedEntry entry : this.tracked.values()) {
         if (entry.player == null || entry.player.isRemoved() || !entry.player.isAlive()) {
            continue;
         }
         if (isFirstPerson && entry.entityId == localId && entry.physics.fpFadeSpring.value <= 0.05F) {
            continue;
         }
         if (entry.physics.effectiveAlpha() <= 0.05F) {
            continue;
         }
         Vec3 c = entry.player.position().add(0.0, TerminusPresenceMeshBuilder.RIFT_BASE_UP, 0.0);
         double dSq = c.distanceToSqr(cameraPos);
         if (dSq < bestDistSq) {
            bestDistSq = dSq;
            best = c;
         }
      }
      return best;
   }

   /** 主碎镜画质预算（4 / 6 / 8 片）。 */
   public static int resolveShardBudget(EngineQuality.Spec spec) {
      return switch (spec.preset()) {
         case ULTIMATE, CINEMATIC -> 8;
         case BALANCED -> 6;
         default -> 4;
      };
   }

   /** 小碎晶画质预算（Low 6 / Balanced 10 / Cinematic 14 / Ultimate 16 枚）。 */
   public static int resolveMicroShardBudget(EngineQuality.Spec spec) {
      return switch (spec.preset()) {
         case ULTIMATE -> 16;
         case CINEMATIC -> 14;
         case BALANCED -> 10;
         default -> 6;
      };
   }

   boolean buildFrameBatch(FxFrame frame, TerminusPresenceMeshBuilder builder, EngineQuality.Spec spec) {
      if (this.tracked.isEmpty()) {
         this.lastVisibleCount = 0;
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      boolean isFirstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON && !EngineCutsceneBridge.isCameraActive();
      int localId = mc.player != null ? mc.player.getId() : Integer.MIN_VALUE;
      float alphaCfg = TerminusConfigSnapshot.current().presenceAlpha();
      int shardBudget = resolveShardBudget(spec);
      int microBudget = resolveMicroShardBudget(spec);

      ShadowProxy.INSTANCE.beginRecordFrame();
      builder.beginFrame();
      int visible = 0;
      boolean uploaded = false;
      try {
         for (TrackedEntry entry : this.tracked.values()) {
            Player player = entry.player;
            if (player == null || player.isRemoved() || !player.isAlive()) {
               continue;
            }
            boolean hideInFp = isFirstPerson && entry.entityId == localId;
            entry.physics.updateForPlayer(player, entry.holdingBlade, hideInFp, frame.partialTick);

            boolean needShadow = entry.physics.deploySpring.value > 0.05F;
            boolean hasPulse = entry.physics.unsheatheWaveProgress() >= 0.0F || entry.physics.sheatheSealStrength() > 0.01F;
            boolean visibleInCam = (entry.physics.effectiveAlpha() * alphaCfg > 0.005F) || hasPulse;
            if (!visibleInCam && !needShadow) {
               continue;
            }

            double fx = Mth.lerp(frame.partialTick, player.xo, player.getX());
            double fy = Mth.lerp(frame.partialTick, player.yo, player.getY());
            double fz = Mth.lerp(frame.partialTick, player.zo, player.getZ());
            float bodyYaw = Mth.rotLerp(frame.partialTick, player.yBodyRotO, player.yBodyRot);
            Vec3 feet = new Vec3(fx, fy, fz);

            ShadowProxy.PlayerSlot shadowSlot = needShadow ? ShadowProxy.INSTANCE.acquireForRecord(entry.entityId) : null;
            if (visibleInCam) {
               builder.appendPresence(
                  frame, feet, bodyYaw, entry.physics, alphaCfg, shardBudget, microBudget,
                  shadowSlot, entry.shardAnchors, entry.riftCenter, entry.microAnchors, entry.microPrevAnchors
               );
               visible++;
            } else if (shadowSlot != null) {
               recordShadowOnlyShards(shadowSlot, entry.physics, shardBudget);
            }
         }

         if (visible > 0) {
            uploaded = builder.uploadFrame();
         } else {
            builder.discardFrame();
         }
      } finally {
         if (builder.isBuilding()) {
            builder.discardFrame();
         }
         ShadowProxy.INSTANCE.commitAndSwap();
      }
      this.lastVisibleCount = visible;
      return uploaded;
   }

   /** 提交 7 段平滑贝塞尔弯曲牵引丝（逐段燃亮后断开）与高速小碎晶的细锐流光短轨迹。 */
   void submitRiftTethersAndTrails(FxFrame frame, RibbonParticles ribbons) {
      float alphaCfg = TerminusConfigSnapshot.current().presenceAlpha();
      float phase = TerminusPhaseState.liberationPhase();
      float bp = TerminusPhaseState.blueprintPhase();
      int tetherRgb = (bp > 0.5F) ? 0xF5FAFF : lerpRgb(0x32ECFF, 0x6A3BFF, 0.22F + phase * 0.28F);
      int hotRgb = (bp > 0.5F) ? 0xFFFFFF : lerpRgb(0x62F4FF, 0xF23CD8, 0.35F + phase * 0.55F);

      for (TrackedEntry entry : this.tracked.values()) {
         float vis = entry.physics.effectiveAlpha() * alphaCfg;
         Vec3 rift = entry.riftCenter[0];
         if (vis <= 0.08F || rift == null) {
            continue;
         }
         emitTethersAndTrailsForActor(
            frame, ribbons, rift, entry.shardAnchors, entry.microAnchors, entry.microPrevAnchors,
            entry.physics, vis, tetherRgb, hotRgb
         );
      }
   }

   static void emitTethersAndTrailsForActor(
      FxFrame frame,
      RibbonParticles ribbons,
      Vec3 rift,
      Vec3[] shardAnchors,
      @Nullable Vec3[] microAnchors,
      @Nullable Vec3[] microPrevAnchors,
      TerminusPresencePhysics phys,
      float vis,
      int baseRgb,
      int hotRgb
   ) {
      float tear = phys.unsheatheTearFlash();
      // ── 1. 7 段平滑贝塞尔弯曲牵引丝（从裂口不同折角出发 → 逐段燃亮 → 尾部断开消失） ──
      for (int i = 0; i < TerminusPresencePhysics.MAX_TETHERS; i++) {
         TerminusPresenceSpecs.TetherState ts = phys.tethers[i];
         if (!ts.active || ts.targetShard < 0 || ts.targetShard >= shardAnchors.length) {
            continue;
         }
         Vec3 target = shardAnchors[ts.targetShard];
         if (target == null) {
            continue;
         }
         float headU = ts.headU();
         float tailU = ts.tailU();
         if (headU - tailU <= 0.03F) {
            continue;
         }

         double sx = rift.x - frame.camera.x;
         double sy = rift.y - frame.camera.y + (ts.riftAnchorT * 2.0F - 1.0F) * 0.46;
         double sz = rift.z - frame.camera.z;
         double ex = target.x - frame.camera.x;
         double ey = target.y - frame.camera.y;
         double ez = target.z - frame.camera.z;

         double dx = ex - sx, dy = ey - sy, dz = ez - sz;
         double len = Math.max(0.08, Math.sqrt(dx * dx + dy * dy + dz * dz));
         // 垂直于连线的三维优雅弓形弯曲控制点（显著优美空间弧度，杜绝笔直铁丝）
         double perpX = -dz / len;
         double perpZ = dx / len;
         double bow = ts.bowAmp * ts.bowSign * (0.90 + 0.26 * Math.sin(phys.simTimeSec * 2.8 + ts.seed * 6.28));
         double mx = (sx + ex) * 0.5 + perpX * bow * 0.82;
         double my = (sy + ey) * 0.5 + ts.bowAmp * 1.15 * ((i & 1) == 0 ? 1.0 : -0.88);
         double mz = (sz + ez) * 0.5 + perpZ * bow * 0.82;

         RibbonParticles.Style style = (tear > 0.25F || ts.intensity > 1.05F)
            ? RibbonParticles.Style.LIGHTNING_FILAMENT
            : RibbonParticles.Style.FLOWING_PULSE;
         int rgb = (tear > 0.25F) ? hotRgb : baseRgb;

         double prevX = sx, prevY = sy, prevZ = sz;
         for (int s = 1; s <= TETHER_SEGMENTS; s++) {
            float u0 = (float)(s - 1) / (float)TETHER_SEGMENTS;
            float u1 = (float)s / (float)TETHER_SEGMENTS;
            float omt = 1.0F - u1;
            double nx = omt * omt * sx + 2.0 * omt * u1 * mx + u1 * u1 * ex;
            double ny = omt * omt * sy + 2.0 * omt * u1 * my + u1 * u1 * ey;
            double nz = omt * omt * sz + 2.0 * omt * u1 * mz + u1 * u1 * ez;

            float w0 = evalTetherWindow(u0, headU, tailU);
            float w1 = evalTetherWindow(u1, headU, tailU);
            if (w0 > 0.015F || w1 > 0.015F) {
               float widthBase = 0.0098F * (0.76F + 0.45F * ts.intensity);
               float env0 = 0.52F + 0.48F * Mth.sin(u0 * Mth.PI);
               float env1 = 0.52F + 0.48F * Mth.sin(u1 * Mth.PI);
               float emit = (1.65F + 1.15F * ts.intensity + tear * 1.25F) * vis;
               // 从裂口端电靛蓝平滑过渡到前沿冰青白高能冲击头
               int segRgb = (u1 > headU - 0.16F) ? hotRgb : lerpRgb(0x4E32F5, rgb, Mth.clamp(u1 * 1.25F, 0.0F, 1.0F));
               ribbons.addSegmentRel(
                  (float)prevX, (float)prevY, (float)prevZ, widthBase * env0, vis * 0.86F * w0, u0,
                  (float)nx, (float)ny, (float)nz, widthBase * env1, vis * 0.86F * w1, u1,
                  segRgb, emit, style, ts.seed
               );
            }
            prevX = nx; prevY = ny; prevZ = nz;
         }
      }

      // ── 2. 方案 C：16 枚小碎晶 6~7 段丝滑弯曲星弧彗尾（待机贴环灵动微弧 → 奔跑/急转/拔刀璀璨流星弧） ──
      TerminusPresenceTrailHistory hist = phys.trailHistory;
      float combat = phys.combatSpring.value;
      float now = phys.simTimeSec;
      for (int i = 0; i < TerminusPresencePhysics.MAX_MICRO_SHARDS; i++) {
         int nCnt = hist.microNodeCount(i);
         if (nCnt < 2 || phys.microAlpha[i] <= 0.05F) {
            continue;
         }
         TerminusPresenceSpecs.MicroShardSpec ms = TerminusPresenceSpecs.MICRO_SPECS[i];
         float spd = hist.microSmoothSpeed(i);
         float flash = phys.microFlash[i];
         boolean isOrbitOrEject = (ms.group != TerminusPresencePhysics.MICRO_GROUP_OUTER);
         // 轨道/剥离组待机即具轻盈微弧；外围游离组仅在移动/转身/战斗时苏醒，绝不杂乱
         float speedGate = Mth.clamp((spd - (isOrbitOrEject ? 0.18F : 1.05F)) / 2.20F, 0.0F, 1.0F);
         float baseGate = isOrbitOrEject ? Math.max(0.42F, speedGate) : speedGate;
         float trailGain = Mth.clamp(Math.max(baseGate, flash * 1.15F + combat * 0.35F), 0.0F, 1.0F);
         if (trailGain <= 0.03F) {
            continue;
         }
         float maxLife = (ms.group == TerminusPresencePhysics.MICRO_GROUP_EJECT ? 0.24F : 0.20F)
            + 0.06F * flash + 0.05F * combat;
         float headW = 0.0086F * (0.88F + 0.34F * flash + 0.22F * speedGate);

         int lastV = 1;
         for (int k = 1; k < nCnt; k++) {
            lastV = k;
            if ((now - hist.microNodeTime(i, k)) >= maxLife) {
               break;
            }
         }
         double pX = 0.0, pY = 0.0, pZ = 0.0;
         float pU = 0.0F, pA = 0.0F, pW = 0.0F;
         boolean hasPrev = false;

         for (int k = 0; k < lastV; k++) {
            float age0 = (now - hist.microNodeTime(i, k)) / maxLife;
            float age1 = (now - hist.microNodeTime(i, k + 1)) / maxLife;
            if (age0 >= 1.0F) {
               break;
            }
            int i0 = Math.max(0, k - 1), i1 = k, i2 = k + 1, i3 = Math.min(nCnt - 1, k + 2);
            double dSq = (hist.microX(i, i2) - hist.microX(i, i1)) * (hist.microX(i, i2) - hist.microX(i, i1))
               + (hist.microY(i, i2) - hist.microY(i, i1)) * (hist.microY(i, i2) - hist.microY(i, i1))
               + (hist.microZ(i, i2) - hist.microZ(i, i1)) * (hist.microZ(i, i2) - hist.microZ(i, i1));
            if (dSq > 1.8) {
               hasPrev = false;
               continue;
            }
            int subs = (k < lastV - 1) ? 2 : 1;
            for (int sb = hasPrev ? 1 : 0; sb <= subs; sb++) {
               float f = (float)sb / (float)subs;
               float uNorm = (k + f) / (float)Math.max(1, lastV);
               float uCur = Mth.clamp(Math.max(Mth.lerp(f, age0, age1), uNorm), 0.0F, 1.0F);
               double t2 = f * f, t3 = t2 * f;
               double cx = 0.5 * ((2.0 * hist.microX(i, i1)) + (-hist.microX(i, i0) + hist.microX(i, i2)) * f
                  + (2.0 * hist.microX(i, i0) - 5.0 * hist.microX(i, i1) + 4.0 * hist.microX(i, i2) - hist.microX(i, i3)) * t2
                  + (-hist.microX(i, i0) + 3.0 * hist.microX(i, i1) - 3.0 * hist.microX(i, i2) + hist.microX(i, i3)) * t3);
               double cy = 0.5 * ((2.0 * hist.microY(i, i1)) + (-hist.microY(i, i0) + hist.microY(i, i2)) * f
                  + (2.0 * hist.microY(i, i0) - 5.0 * hist.microY(i, i1) + 4.0 * hist.microY(i, i2) - hist.microY(i, i3)) * t2
                  + (-hist.microY(i, i0) + 3.0 * hist.microY(i, i1) - 3.0 * hist.microY(i, i2) + hist.microY(i, i3)) * t3);
               double cz = 0.5 * ((2.0 * hist.microZ(i, i1)) + (-hist.microZ(i, i0) + hist.microZ(i, i2)) * f
                  + (2.0 * hist.microZ(i, i0) - 5.0 * hist.microZ(i, i1) + 4.0 * hist.microZ(i, i2) - hist.microZ(i, i3)) * t2
                  + (-hist.microZ(i, i0) + 3.0 * hist.microZ(i, i1) - 3.0 * hist.microZ(i, i2) + hist.microZ(i, i3)) * t3);

               float env = (1.0F - uCur) * (1.0F - uCur * 0.30F);
               float aCur = vis * phys.microAlpha[i] * trailGain * env * 0.84F;
               float wCur = Mth.lerp(uCur, headW, 0.0020F);
               if (hasPrev && (pA > 0.006F || aCur > 0.006F)) {
                  float f0 = Math.max(flash, hist.microNodeFlash(i, i1));
                  int headCol = (f0 > 0.45F || tear > 0.30F) ? hotRgb : baseRgb;
                  int segCol = lerpRgb(headCol, 0x3A24C8, Mth.clamp(pU * 1.15F, 0.0F, 0.85F));
                  float emit = (1.18F + f0 * 1.55F + speedGate * 0.65F + combat * 0.40F) * vis;
                  ribbons.addSegmentRel(
                     (float)(pX - frame.camera.x), (float)(pY - frame.camera.y), (float)(pZ - frame.camera.z),
                     pW, pA, pU,
                     (float)(cx - frame.camera.x), (float)(cy - frame.camera.y), (float)(cz - frame.camera.z),
                     wCur, aCur, uCur,
                     segCol, emit, RibbonParticles.Style.SOLID_ENERGY, ms.seed
                  );
               }
               pX = cx; pY = cy; pZ = cz; pU = uCur; pA = aCur; pW = wCur;
               hasPrev = true;
               if (uCur >= 1.0F) {
                  break;
               }
            }
         }
      }
   }

   private static float evalTetherWindow(float u, float headU, float tailU) {
      float behindHead = 1.0F - Mth.clamp((u - headU) / 0.10F, 0.0F, 1.0F);
      float aheadTail = Mth.clamp((u - tailU) / 0.14F, 0.0F, 1.0F);
      // 头部前沿更亮，尾端柔顺断消
      float headAccent = 1.0F + 0.45F * (float)Math.exp(-Math.pow((u - headU) / 0.12, 2.0));
      return Mth.clamp(behindHead * aheadTail * headAccent, 0.0F, 1.0F);
   }

   void emitAmbientParticles(ClientLevel level, GpuParticles particles) {
      if (this.tracked.isEmpty()) {
         return;
      }
      float phase = TerminusPhaseState.liberationPhase();
      float bp = TerminusPhaseState.blueprintPhase();
      int colA = (bp > 0.5F) ? 0xF5FAFF : 0x36EAFF;
      int colB = (bp > 0.5F) ? 0xB8CBE8 : lerpRgb(0x5C2EE8, 0xF53ED8, phase);

      for (TrackedEntry entry : this.tracked.values()) {
         if (entry.player == null || entry.player.isRemoved() || entry.physics.effectiveAlpha() < 0.15F) {
            continue;
         }
         entry.particleTick++;
         int stride = (entry.physics.combatSpring.value > 0.45F || entry.physics.unsheatheTearFlash() > 0.15F) ? 2 : 3;
         if ((entry.particleTick % stride) != 0) {
            continue;
         }
         int slot = (entry.particleTick / stride) % (TerminusPresencePhysics.MAX_SHARDS + 4);
         Vec3 anchor = (slot < TerminusPresencePhysics.MAX_SHARDS) ? entry.shardAnchors[slot] : entry.riftCenter[0];
         if (anchor == null) {
            continue;
         }
         boolean cyan = (slot & 1) == 0;
         particles.spawn(
            anchor.x, anchor.y, anchor.z,
            0.0F, 0.012F, 0.0F,
            entry.player.getX(), entry.player.getY() + TerminusPresenceMeshBuilder.RIFT_BASE_UP, entry.player.getZ(),
            0.0F, 1.0F, 0.0F, 0.32F,
            0.019F, 0.11F,
            cyan ? colA : colB,
            1.75F, 24,
            GpuParticles.Operator.KEPLER_VORTEX,
            GpuParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   private static void recordShadowOnlyShards(ShadowProxy.PlayerSlot slot, TerminusPresencePhysics phys, int shardBudget) {
      float deploy = Mth.clamp(phys.deploySpring.value, 0.0F, 1.0F);
      if (deploy < 0.05F) {
         return;
      }
      int count = Math.max(4, Math.min(TerminusPresencePhysics.MAX_SHARDS, shardBudget));
      for (int i = 0; i < count; i++) {
         TerminusPresenceSpecs.ShardSpec spec = TerminusPresenceSpecs.SHARD_SPECS[i];
         float l = phys.shardLocalLeft[i], u = phys.shardLocalUp[i], b = phys.shardLocalBack[i];
         float sw = spec.halfW * 0.82F * deploy;
         float sh = spec.halfH * 0.82F * deploy;
         ShadowProxy.INSTANCE.addQuadBodyLocal(
            slot,
            l - sw, u - sh * 0.85F, b,
            l + sw, u - sh * 0.65F, b + 0.02F,
            l + sw * 0.85F, u + sh, b,
            l - sw * 0.75F, u + sh * 0.85F, b - 0.02F
         );
      }
   }

   public float primaryArcSweepBoost() {
      float max = 0.0F;
      for (TrackedEntry entry : this.tracked.values()) {
         max = Math.max(max, Math.max(entry.physics.arcSweepBoost, entry.physics.arcIgniteMain - 0.25F));
      }
      return Mth.clamp(max, 0.0F, 1.5F);
   }

   public float primaryRiftOpenness() {
      float max = 0.26F;
      for (TrackedEntry entry : this.tracked.values()) {
         max = Math.max(max, entry.physics.slitOpenness);
      }
      return max;
   }

   public float primaryCombatEnergy() {
      float max = 0.0F;
      for (TrackedEntry entry : this.tracked.values()) {
         max = Math.max(max, Math.max(entry.physics.combatSpring.value, entry.physics.chargeSpring.value));
      }
      return max;
   }

   public float primaryUnsheatheAnticipation() {
      float max = 0.0F;
      for (TrackedEntry entry : this.tracked.values()) {
         max = Math.max(max, entry.physics.unsheatheAnticipationStrength());
      }
      return max;
   }

   public float primaryUnsheatheTearFlash() {
      float max = 0.0F;
      for (TrackedEntry entry : this.tracked.values()) {
         max = Math.max(max, entry.physics.unsheatheTearFlash());
      }
      return max;
   }

   public float primarySheatheSeal() {
      float max = 0.0F;
      for (TrackedEntry entry : this.tracked.values()) {
         max = Math.max(max, entry.physics.sheatheSealStrength());
      }
      return max;
   }

   @Nullable
   public Vec3 primaryRiftWorldPos() {
      for (TrackedEntry entry : this.tracked.values()) {
         if (entry.riftCenter[0] != null) {
            return entry.riftCenter[0];
         }
      }
      return null;
   }

   public boolean hasActiveWarpPulse() {
      for (TrackedEntry entry : this.tracked.values()) {
         if (entry.physics.effectiveAlpha() > 0.05F
            || entry.physics.unsheatheWaveProgress() >= 0.0F
            || entry.physics.sheatheSealStrength() > 0.01F) {
            return true;
         }
      }
      return false;
   }

   public int lastVisibleCount() {
      return this.lastVisibleCount;
   }

   public void clear() {
      this.tracked.clear();
      this.lastVisibleCount = 0;
      this.liveFx = null;
   }

   static int lerpRgb(int c0, int c1, float t) {
      float k = Mth.clamp(t, 0.0F, 1.0F);
      int r = Math.round(((c0 >> 16) & 0xFF) * (1.0F - k) + ((c1 >> 16) & 0xFF) * k);
      int g = Math.round(((c0 >> 8) & 0xFF) * (1.0F - k) + ((c1 >> 8) & 0xFF) * k);
      int b = Math.round((c0 & 0xFF) * (1.0F - k) + (c1 & 0xFF) * k);
      return (r << 16) | (g << 8) | b;
   }
}
