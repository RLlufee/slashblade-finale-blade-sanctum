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
 * 湮灭之刃纯客户端常驻奇观「破碎镜界光轮 × 逆向空间因果日晷 × 拔/纳刀震荡」总控制器（Step T2.2）。
 * <p>
 * <ul>
 *   <li>零服务端发包，每 tick 扫描 96m 内最多 8 位持有湮灭之刃的玩家，由单一 {@link TerminusPresenceFx} 批处理合绘；</li>
 *   <li>第一人称本地玩家自动柔和隐去背后镜片（0% 准星遮挡），拔/纳刀空间震荡波依然可感知，开启光影时持续向共享 {@link ShadowProxy} 投射脚下碎镜真阴影；</li>
 *   <li>与无尽星空常驻奇观在多武器/双持同屏下 100% 和谐共存不互清阴影。</li>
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
            if (removed || (animDone && entry.missingTicks > 6) || entry.missingTicks > 40) {
               it.remove();
            }
         }
      }

      if (!this.tracked.isEmpty()) {
         this.ensureLiveFx();
         // 第一人称开光影包且背后镜片已淡出时，同步刷新共享 ShadowProxy 纯碎镜阴影，低头仍见脚下真实碎镜剪影
         if (FxCompat.shaderPackActive() && !this.hasVisibleGeometry()) {
            ShadowProxy.INSTANCE.beginRecordFrame();
            for (TrackedEntry entry : this.tracked.values()) {
               if (entry.player != null && !entry.player.isRemoved() && entry.player.isAlive()) {
                  entry.physics.updateForPlayer(entry.player, entry.holdingBlade, true, 1.0F);
                  if (entry.physics.deploySpring.value > 0.05F) {
                     ShadowProxy.PlayerSlot slot = ShadowProxy.INSTANCE.acquireForRecord(entry.entityId);
                     recordShadowOnlyShards(slot, entry.physics);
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

   /** 返回距离相机最近的活跃第三人称可见镜界中心（供 B1 低载实景折射环境捕获使用）。 */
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
         Vec3 c = entry.player.position().add(0.0, 1.38, 0.0);
         double dSq = c.distanceToSqr(cameraPos);
         if (dSq < bestDistSq) {
            bestDistSq = dSq;
            best = c;
         }
      }
      return best;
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
      int shardBudget = switch (spec.preset()) {
         case ULTIMATE -> 8;
         case CINEMATIC -> 8;
         case BALANCED -> 6;
         default -> 4;
      };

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
               builder.appendPresence(frame, feet, bodyYaw, entry.physics, alphaCfg, shardBudget, shadowSlot, entry.shardAnchors);
               visible++;
            } else if (shadowSlot != null) {
               recordShadowOnlyShards(shadowSlot, entry.physics);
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

   void submitCausalFilaments(FxFrame frame, RibbonParticles ribbons) {
      float alphaCfg = TerminusConfigSnapshot.current().presenceAlpha();
      float phase = TerminusPhaseState.liberationPhase();
      float bp = TerminusPhaseState.blueprintPhase();
      int baseRgb = (bp > 0.5F) ? 0xF2F8FF : lerpRgb(0x32E6FF, 0xE83CD8, phase * 0.65F);

      for (TrackedEntry entry : this.tracked.values()) {
         float vis = entry.physics.effectiveAlpha() * alphaCfg;
         if (vis <= 0.08F) {
            continue;
         }
         float combat = entry.physics.combatSpring.value;
         // 仅在相邻的破碎空间镜片之间牵连极纤细的断续空间张力细丝
         for (int i = 0; i < TerminusPresencePhysics.MAX_SHARDS - 1; i++) {
            if (i == 3) {
               continue; // 保留左右翼上方负空间开口
            }
            Vec3 a = entry.shardAnchors[i];
            Vec3 b = entry.shardAnchors[i + 1];
            if (a == null || b == null) {
               continue;
            }
            float w = 0.012F * (0.85F + 0.35F * combat);
            float emit = (0.85F + 0.55F * combat) * vis;
            ribbons.addSegmentRel(
               (float)(a.x - frame.camera.x), (float)(a.y - frame.camera.y), (float)(a.z - frame.camera.z),
               w, vis * 0.58F, 0.0F,
               (float)(b.x - frame.camera.x), (float)(b.y - frame.camera.y), (float)(b.z - frame.camera.z),
               w, vis * 0.58F, 1.0F,
               baseRgb, emit,
               RibbonParticles.Style.FLOWING_PULSE,
               i * 0.21F
            );
         }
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
         if ((entry.particleTick % 3) != 0) {
            continue;
         }
         int idx = (entry.particleTick / 3) % TerminusPresencePhysics.MAX_SHARDS;
         Vec3 anchor = entry.shardAnchors[idx];
         if (anchor == null) {
            continue;
         }
         boolean cyan = (idx & 1) == 0;
         particles.spawn(
            anchor.x, anchor.y, anchor.z,
            0.0F, 0.014F, 0.0F,
            entry.player.getX(), entry.player.getY() + 1.35, entry.player.getZ(),
            0.0F, 1.0F, 0.0F, 0.35F,
            0.024F, 0.12F,
            cyan ? colA : colB,
            1.85F, 24,
            GpuParticles.Operator.KEPLER_VORTEX,
            GpuParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   private static void recordShadowOnlyShards(ShadowProxy.PlayerSlot slot, TerminusPresencePhysics phys) {
      float deploy = Mth.clamp(phys.deploySpring.value, 0.0F, 1.0F);
      if (deploy < 0.05F) {
         return;
      }
      float[] angles = new float[]{-140.0F, -90.0F, -45.0F, 45.0F, 90.0F, 140.0F};
      for (float deg : angles) {
         float rad = (float)Math.toRadians(deg);
         float l = Mth.sin(rad) * 1.08F * deploy;
         float u = 1.38F + Mth.cos(rad) * 0.88F * deploy;
         float b = 0.56F;
         float s = 0.24F * deploy;
         ShadowProxy.INSTANCE.addQuadBodyLocal(
            slot,
            l - s, u - s, b,
            l + s, u - s, b + 0.02F,
            l + s, u + s, b,
            l - s, u + s, b - 0.02F
         );
      }
   }

   public float primaryDialSpinA() {
      for (TrackedEntry entry : this.tracked.values()) {
         return entry.physics.dialSpinA;
      }
      return 0.0F;
   }

   public float primaryDialSpinB() {
      for (TrackedEntry entry : this.tracked.values()) {
         return entry.physics.dialSpinB;
      }
      return 0.0F;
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
         if (entry.physics.unsheatheWaveProgress() >= 0.0F) {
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
