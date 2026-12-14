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
 * 湮灭之刃纯客户端常驻奇观「裂隙牵引的游动碎镜群 × 倾斜破缺断轨」总控制器（Step T2.2 重铸版）。
 * <p>
 * <ul>
 *   <li>零服务端发包，每 tick 扫描 96m 内最多 8 位持有湮灭之刃的玩家，由单一 {@link TerminusPresenceFx} 批处理合绘；</li>
 *   <li>4 / 6 / 8 画质档分别取优先级均衡的非对称子集，彻底告别旧版低配偏斜一侧的问题；</li>
 *   <li>彻底取消碎片之间的僵硬直棍连线，改为仅在拔刀/蓄力或某片碎镜游近裂口边缘时，从裂口向该片闪现极纤细弯曲牵引微丝。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPresenceController implements TerminusPhaseState.CeremonyListener {
   public static final TerminusPresenceController INSTANCE = new TerminusPresenceController();

   private static final double MAX_TRACK_DIST_SQ = 96.0 * 96.0;
   private static final int MAX_TRACKED_PLAYERS = ShadowProxy.MAX_PLAYERS;

   private static final class TrackedEntry {
      final int entityId;
      final TerminusPresencePhysics physics = new TerminusPresencePhysics();
      final Vec3[] shardAnchors = new Vec3[TerminusPresencePhysics.MAX_SHARDS];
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
            if (removed || (animDone && entry.missingTicks > 6) || entry.missingTicks > 48) {
               it.remove();
            }
         }
      }

      if (!this.tracked.isEmpty()) {
         this.ensureLiveFx();
         // 第一人称开光影包且背后镜群淡出时，同步刷新共享 ShadowProxy 非对称游动碎镜真阴影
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

   /** 返回距离相机最近的活跃第三人称可见裂隙中心（供 B1 低载实景折射环境捕获使用）。 */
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

   /** 返回当前画质档位下均衡且非对称的碎片数量（4 / 6 / 8 片）。 */
   public static int resolveShardBudget(EngineQuality.Spec spec) {
      return switch (spec.preset()) {
         case ULTIMATE -> 8;
         case CINEMATIC -> 8;
         case BALANCED -> 6;
         default -> 4;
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
                  frame, feet, bodyYaw, entry.physics, alphaCfg, shardBudget,
                  shadowSlot, entry.shardAnchors, entry.riftCenter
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

   /**
    * 仅在拔刀、蓄力或某片碎镜游近裂口边缘的短暂瞬间，由中心裂口向该碎片发出极纤细弯曲牵引微丝；
    * 常态下完全不把碎片用直线串成僵硬框架。
    */
   void submitRiftTethers(FxFrame frame, RibbonParticles ribbons) {
      float alphaCfg = TerminusConfigSnapshot.current().presenceAlpha();
      float phase = TerminusPhaseState.liberationPhase();
      float bp = TerminusPhaseState.blueprintPhase();
      int baseRgb = (bp > 0.5F) ? 0xF2F8FF : lerpRgb(0x32E6FF, 0xE83CD8, phase * 0.60F);

      for (TrackedEntry entry : this.tracked.values()) {
         float vis = entry.physics.effectiveAlpha() * alphaCfg;
         Vec3 rift = entry.riftCenter[0];
         if (vis <= 0.08F || rift == null) {
            continue;
         }
         emitRiftTethersForActor(frame, ribbons, rift, entry.shardAnchors, entry.physics, vis, baseRgb);
      }
   }

   static void emitRiftTethersForActor(
      FxFrame frame,
      RibbonParticles ribbons,
      Vec3 rift,
      Vec3[] shardAnchors,
      TerminusPresencePhysics phys,
      float vis,
      int rgb
   ) {
      float combat = phys.combatSpring.value;
      float burst = (phys.unsheatheWaveProgress() >= 0.0F) ? (1.0F - phys.unsheatheWaveProgress()) : 0.0F;
      int emitted = 0;

      for (int i = 0; i < TerminusPresencePhysics.MAX_SHARDS && emitted < 2; i++) {
         Vec3 shard = shardAnchors[i];
         if (shard == null) {
            continue;
         }
         float aff = phys.shardRiftAffinity[i];
         // 门控：仅在真正游近裂口、蓄力连斩或拔刀弹射瞬间短暂闪现，绝非常驻硬框
         float strength = Mth.clamp((aff - 0.56F) * 2.2F + combat * 0.45F + burst * 0.85F, 0.0F, 1.0F);
         if (strength <= 0.12F) {
            continue;
         }
         emitted++;
         // 2 段轻微弯曲的裂口牵引细丝（避免直铁丝观感）
         double midX = 0.5 * (rift.x + shard.x);
         double midY = 0.5 * (rift.y + shard.y) + ((i & 1) == 0 ? 0.065 : -0.055);
         double midZ = 0.5 * (rift.z + shard.z) + 0.03 * Mth.sin(phys.simTimeSec * 2.4F + i * 1.7F);

         float w = 0.0075F * (0.75F + 0.45F * strength);
         float emit = (0.55F + 0.65F * strength) * vis;
         float alpha = vis * 0.44F * strength;
         ribbons.addSegmentRel(
            (float)(rift.x - frame.camera.x), (float)(rift.y - frame.camera.y), (float)(rift.z - frame.camera.z),
            w * 0.65F, alpha * 0.85F, 0.0F,
            (float)(midX - frame.camera.x), (float)(midY - frame.camera.y), (float)(midZ - frame.camera.z),
            w, alpha, 0.5F,
            rgb, emit, RibbonParticles.Style.FLOWING_PULSE, i * 0.27F
         );
         ribbons.addSegmentRel(
            (float)(midX - frame.camera.x), (float)(midY - frame.camera.y), (float)(midZ - frame.camera.z),
            w, alpha, 0.5F,
            (float)(shard.x - frame.camera.x), (float)(shard.y - frame.camera.y), (float)(shard.z - frame.camera.z),
            w * 0.55F, alpha * 0.72F, 1.0F,
            rgb, emit * 0.88F, RibbonParticles.Style.FLOWING_PULSE, i * 0.27F
         );
      }
   }

   void emitAmbientParticles(ClientLevel level, GpuParticles particles) {
      if (this.tracked.isEmpty()) {
         return;
      }
      float phase = TerminusPhaseState.liberationPhase();
      float bp = TerminusPhaseState.blueprintPhase();
      int colA = (bp > 0.5F) ? 0xF5FAFF : 0x32E6FF;
      int colB = (bp > 0.5F) ? 0xB8CBE8 : lerpRgb(0x5C2EE8, 0xF53ED8, phase);

      for (TrackedEntry entry : this.tracked.values()) {
         if (entry.player == null || entry.player.isRemoved() || entry.physics.effectiveAlpha() < 0.15F) {
            continue;
         }
         entry.particleTick++;
         if ((entry.particleTick % 4) != 0) {
            continue;
         }
         int slot = (entry.particleTick / 4) % (TerminusPresencePhysics.MAX_SHARDS + 2);
         Vec3 anchor = (slot < TerminusPresencePhysics.MAX_SHARDS) ? entry.shardAnchors[slot] : entry.riftCenter[0];
         if (anchor == null) {
            continue;
         }
         boolean cyan = (slot & 1) == 0;
         particles.spawn(
            anchor.x, anchor.y, anchor.z,
            0.0F, 0.011F, 0.0F,
            entry.player.getX(), entry.player.getY() + TerminusPresenceMeshBuilder.RIFT_BASE_UP, entry.player.getZ(),
            0.0F, 1.0F, 0.0F, 0.28F,
            0.020F, 0.10F,
            cyan ? colA : colB,
            1.45F, 22,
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
         TerminusPresencePhysics.ShardSpec spec = TerminusPresencePhysics.SHARD_SPECS[i];
         float l = phys.shardLocalLeft[i];
         float u = phys.shardLocalUp[i];
         float b = phys.shardLocalBack[i];
         float sw = spec.halfW * 0.80F * deploy;
         float sh = spec.halfH * 0.80F * deploy;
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
         max = Math.max(max, entry.physics.arcSweepBoost);
      }
      return max;
   }

   public float primaryRiftOpenness() {
      float max = 0.18F;
      for (TrackedEntry entry : this.tracked.values()) {
         max = Math.max(max, entry.physics.slitOpenness);
      }
      return max;
   }

   public float primaryCombatEnergy() {
      float max = 0.0F;
      for (TrackedEntry entry : this.tracked.values()) {
         max = Math.max(max, entry.physics.combatSpring.value);
      }
      return max;
   }

   public boolean hasActiveWarpPulse() {
      for (TrackedEntry entry : this.tracked.values()) {
         if (entry.physics.effectiveAlpha() > 0.05F || entry.physics.unsheatheWaveProgress() >= 0.0F) {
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
