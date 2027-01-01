package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions;
import QWQ.QingYi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallConfigSnapshot;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeStateTracker;
import QWQ.QingYi.annihilationblade.render_engine.EngineCutsceneBridge;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 魔龙夜陨纯客户端常驻奇观总控制器。
 * <p>
 * 负责扫描 96m 内最多 {@value ShadowProxy#MAX_PLAYERS} 位持有魔龙夜陨的玩家（满槽时优先保留本地玩家与近距目标）、
 * 跨维度切换自动清理、管理 120Hz 物理实例与低频 5 射线矿洞净空探测、分配 16m 外他人简化 LOD、
 * 处理 Z 键权威龙蜕防 NBT 延迟回弹以及三态披风隐藏判定。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallPresenceController {
   public static final NightfallPresenceController INSTANCE = new NightfallPresenceController();

   private static final int MAX_TRACKED_PLAYERS = ShadowProxy.MAX_PLAYERS;
   private static final long BLADE_COMBAT_WINDOW_TICKS = 16L;
   private static final int AUTHORITATIVE_NBT_HOLD_TICKS = 14;
   private static final double EVICT_HYSTERESIS_RATIO = 0.85D;

   /** 单个被追踪玩家的常驻奇观运行时槽位。 */
   public static final class TrackedEntry {
      public final int entityId;
      public final NightfallPresencePhysics physics = new NightfallPresencePhysics();
      public Player player;
      public boolean holdingBlade;
      public int formBucket = NightfallPresenceSpecs.FORM_SEALED;
      public boolean simplifiedLod;
      public float bladeCombatSignal;
      public int missingTicks;
      long lastRenderUpdateNs;
      boolean authAscensionPending;
      int authFromForm;
      int authToForm;
      int authHoldTicks;

      TrackedEntry(int entityId, Player player) {
         this.entityId = entityId;
         this.player = player;
      }
   }

   private final Map<Integer, TrackedEntry> tracked = new HashMap<>();
   private final NightfallPresenceFloorRenderer shadowOnlyFloorRenderer = new NightfallPresenceFloorRenderer();
   private final NightfallPresenceForm1Builder shadowOnlyForm1Builder = new NightfallPresenceForm1Builder();
   private final NightfallPresenceForm2Builder shadowOnlyForm2Builder = new NightfallPresenceForm2Builder();
   private final Vector3f scratchCamLook = new Vector3f(0.0F, 0.0F, 1.0F);
   @Nullable private NightfallPresenceFx liveFx;
   @Nullable private ClientLevel lastLevel;
   private int lastUpdatedRenderFrameSeq = Integer.MIN_VALUE;

   // 正交独立调试开关（可自由叠加 form + cave + f5）
   private volatile int debugFormOverride = -1; // -1=auto, 0=form1, 1=form2, 2=form3
   private volatile boolean debugCaveOverride;
   private volatile boolean debugF5Override;

   private NightfallPresenceController() {
   }

   public void setDebugFormOverride(int formBucketOrAuto) {
      this.debugFormOverride = (formBucketOrAuto >= 0 && formBucketOrAuto <= NightfallPresenceSpecs.FORM_FINAL)
         ? formBucketOrAuto
         : -1;
   }

   public boolean toggleDebugCaveOverride() {
      this.debugCaveOverride = !this.debugCaveOverride;
      return this.debugCaveOverride;
   }

   public boolean toggleDebugF5Override() {
      this.debugF5Override = !this.debugF5Override;
      return this.debugF5Override;
   }

   public void clearDebugOverrides() {
      this.debugFormOverride = -1;
      this.debugCaveOverride = false;
      this.debugF5Override = false;
   }

   public boolean hasAnyDebugOverride() {
      return this.debugFormOverride >= 0 || this.debugCaveOverride || this.debugF5Override;
   }

   /** 供调试命令原地触发本地玩家 Z 键龙蜕状态机预览。 */
   public boolean triggerDebugAscension(int fromForm, int toForm, boolean fastPace) {
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer local = mc.player;
      if (local == null || mc.level == null) {
         return false;
      }
      int safeFrom = Mth.clamp(fromForm, NightfallPresenceSpecs.FORM_SEALED, NightfallPresenceSpecs.FORM_FINAL);
      int safeTo = Mth.clamp(toForm, NightfallPresenceSpecs.FORM_SEALED, NightfallPresenceSpecs.FORM_FINAL);
      this.debugFormOverride = safeTo;
      TrackedEntry entry = this.acquireOrEvictSlot(local, true, 0.0D, local.position(), local);
      if (entry == null) {
         return false;
      }
      entry.holdingBlade = true;
      entry.missingTicks = 0;
      entry.formBucket = safeTo;
      entry.authAscensionPending = false;
      entry.physics.triggerAscension(safeFrom, safeTo, fastPace, true);
      this.ensureLiveFx();
      return true;
   }

   /** 客户端每 tick 扫描视野内持刀玩家并推进 5 射线空间净空探测。 */
   public void tick(@Nullable ClientLevel level) {
      if (level == null) {
         this.clear();
         return;
      }
      if (this.lastLevel != level) {
         this.tracked.clear();
         this.lastUpdatedRenderFrameSeq = Integer.MIN_VALUE;
         this.lastLevel = level;
      }

      NightfallConfigSnapshot cfg = NightfallConfigSnapshot.current();
      boolean allowed = cfg.rendererEnabled() && cfg.presenceEnabled() && cfg.presenceAlpha() > 0.005F;
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer localPlayer = mc.player;
      Camera cam = mc.gameRenderer.getMainCamera();
      Vec3 camPos = cam.getPosition();
      Vector3f camLook = cam.getLookVector();
      this.scratchCamLook.set(camLook.x(), camLook.y(), camLook.z());
      CameraType camType = mc.options.getCameraType();
      boolean isFirstPerson = camType == CameraType.FIRST_PERSON && !EngineCutsceneBridge.isCameraActive();
      boolean isThirdPersonBack = camType == CameraType.THIRD_PERSON_BACK && !EngineCutsceneBridge.isCameraActive();
      long gameTime = level.getGameTime();

      for (TrackedEntry entry : this.tracked.values()) {
         entry.holdingBlade = false;
         entry.bladeCombatSignal = 0.0F;
      }

      if (allowed) {
         for (Player player : level.players()) {
            if (player == null || !player.isAlive() || player.isSpectator() || player.isInvisible()) {
               continue;
            }
            double distSq = player.position().distanceToSqr(camPos);
            if (distSq > NightfallPresenceSpecs.MAX_TRACK_DIST_SQ) {
               continue;
            }

            boolean isLocal = localPlayer != null && player.getId() == localPlayer.getId();
            ItemStack held = NightfallDragonItemSupport.heldNightfallDragon(player);
            boolean actuallyHolding = !held.isEmpty();
            boolean debugForcedLocal = isLocal && this.hasAnyDebugOverride();
            if (!actuallyHolding && !debugForcedLocal) {
               continue;
            }

            TrackedEntry entry = this.acquireOrEvictSlot(player, isLocal, distSq, camPos, localPlayer);
            if (entry == null) {
               continue;
            }

            entry.player = player;
            entry.holdingBlade = true;
            entry.missingTicks = 0;
            entry.formBucket = resolveFormBucketWithAuthority(entry, held, isLocal, this.debugFormOverride);
            // 远距切换保留两格回差，防止镜头在阈值附近移动时反复切换网格。
            double lodLimit = entry.simplifiedLod ? 14.0D * 14.0D : NightfallPresenceSpecs.SIMPLIFIED_LOD_DIST_SQ;
            entry.simplifiedLod = cfg.otherPlayersSimplified() && !isLocal && distSq > lodLimit;
            entry.bladeCombatSignal = sampleBladeCombatSignal(held, gameTime);
            BlockPos feet = player.blockPosition();
            // 未加载区块保持上一次光照，避免渲染查询触发区块加载。
            if (level.getChunkSource().getChunkNow(feet.getX() >> 4, feet.getZ() >> 4) != null) {
               entry.physics.sampleFloorLight(level.getMaxLocalRawBrightness(feet), level.dimensionType().ambientLight());
            }

            boolean caveOverride = isLocal && this.debugCaveOverride;
            boolean inProbeRange = distSq <= NightfallPresenceSpecs.CLEARANCE_PROBE_DIST_SQ;
            entry.physics.probeClearanceTick(level, player, cfg.caveAutoFoldEnabled() && inProbeRange, caveOverride);
         }
      }

      long nowNs = System.nanoTime();
      Iterator<Map.Entry<Integer, TrackedEntry>> it = this.tracked.entrySet().iterator();
      while (it.hasNext()) {
         TrackedEntry entry = it.next().getValue();
         boolean removed = entry.player == null
            || !entry.player.isAlive()
            || entry.player.isRemoved()
            || entry.player.level() != level;
         if (!entry.holdingBlade) {
            entry.missingTicks++;
            boolean settled = entry.physics.deployAlpha() <= 0.015F && !entry.physics.isAscensionActive();
            if (removed || (settled && entry.missingTicks > 6) || entry.missingTicks > 54) {
               it.remove();
               continue;
            }
         }
         // 仅在渲染帧超过 120ms 未驱动（如管线短路空转）时由 tick 保底更新，避免与渲染帧 partialTick 插值互相打架
         if (!removed && entry.player != null && (nowNs - entry.lastRenderUpdateNs) > 120_000_000L) {
            boolean isLocal = localPlayer != null && entry.entityId == localPlayer.getId();
            boolean hideFp = isFirstPerson && isLocal;
            boolean forcedF5 = isLocal && this.debugF5Override;
            boolean allowF5Fade = (isLocal && isThirdPersonBack) || forcedF5;
            entry.physics.updateForPlayer(
               entry.player,
               entry.holdingBlade,
               entry.formBucket,
               hideFp,
               1.0F,
               camPos,
               this.scratchCamLook,
               allowF5Fade,
               forcedF5,
               entry.bladeCombatSignal,
               false
            );
         }
      }

      if (!this.tracked.isEmpty()) {
         this.ensureLiveFx();
         // 第一人称无可见几何但启用光影包时，仍在 tick 中同步写入不透化 ShadowProxy 以维持脚下实时投影
         if (FxCompat.shaderPackActive() && !this.hasVisibleGeometry()) {
            ShadowProxy.INSTANCE.beginRecordFrame();
            for (TrackedEntry entry : this.tracked.values()) {
               if (entry.player != null && !entry.player.isRemoved() && entry.player.isAlive()) {
                  this.shadowOnlyFloorRenderer.recordShadowProxySkeleton(entry);
                  this.shadowOnlyForm1Builder.recordShadowProxy(entry);
                  this.shadowOnlyForm2Builder.recordShadowProxy(entry);
               }
            }
            ShadowProxy.INSTANCE.commitAndSwap();
         }
      }
   }

   /** 分配或按“本地玩家优先 + 最近距离优先（带滞回）”抢占槽位。 */
   @Nullable
   private TrackedEntry acquireOrEvictSlot(
      Player player, boolean isLocal, double distSq, Vec3 camPos, @Nullable LocalPlayer localPlayer
   ) {
      TrackedEntry existing = this.tracked.get(player.getId());
      if (existing != null) {
         return existing;
      }
      if (this.tracked.size() < MAX_TRACKED_PLAYERS) {
         TrackedEntry created = new TrackedEntry(player.getId(), player);
         this.tracked.put(player.getId(), created);
         return created;
      }

      int localId = (localPlayer != null) ? localPlayer.getId() : Integer.MIN_VALUE;
      int victimId = Integer.MIN_VALUE;
      double farthestDistSq = -1.0D;
      for (TrackedEntry candidate : this.tracked.values()) {
         if (candidate.entityId == localId) {
            continue;
         }
         double cDistSq = (candidate.player != null && candidate.player.isAlive() && !candidate.player.isRemoved())
            ? candidate.player.position().distanceToSqr(camPos)
            : Double.MAX_VALUE;
         if (cDistSq > farthestDistSq) {
            farthestDistSq = cDistSq;
            victimId = candidate.entityId;
         }
      }

      if (victimId == Integer.MIN_VALUE) {
         return null;
      }
      if (!isLocal && distSq >= farthestDistSq * EVICT_HYSTERESIS_RATIO) {
         return null;
      }

      this.tracked.remove(victimId);
      TrackedEntry created = new TrackedEntry(player.getId(), player);
      this.tracked.put(player.getId(), created);
      return created;
   }

   /** 每渲染帧以当前帧 {@code partialTick} 更新全部活跃玩家的脊背基与 120Hz 动力学状态。 */
   public void updateRenderFrame(FxFrame frame, int frameSeq) {
      if (frame == null || this.tracked.isEmpty() || this.lastUpdatedRenderFrameSeq == frameSeq) {
         return;
      }
      this.lastUpdatedRenderFrameSeq = frameSeq;

      Minecraft mc = Minecraft.getInstance();
      LocalPlayer localPlayer = mc.player;
      CameraType camType = mc.options.getCameraType();
      boolean isFirstPerson = camType == CameraType.FIRST_PERSON && !EngineCutsceneBridge.isCameraActive();
      boolean isThirdPersonBack = camType == CameraType.THIRD_PERSON_BACK && !EngineCutsceneBridge.isCameraActive();
      Camera cam = mc.gameRenderer.getMainCamera();
      Vector3f camLook = cam.getLookVector();
      this.scratchCamLook.set(camLook.x(), camLook.y(), camLook.z());

      long nowNs = System.nanoTime();
      for (TrackedEntry entry : this.tracked.values()) {
         Player player = entry.player;
         if (player == null || player.isRemoved() || !player.isAlive()) {
            continue;
         }
         boolean isLocal = localPlayer != null && entry.entityId == localPlayer.getId();
         boolean hideFp = isFirstPerson && isLocal;
         boolean forcedF5 = isLocal && this.debugF5Override;
         boolean allowF5Fade = (isLocal && isThirdPersonBack) || forcedF5;
         entry.lastRenderUpdateNs = nowNs;
         entry.physics.updateForPlayer(
            player,
            entry.holdingBlade,
            entry.formBucket,
            hideFp,
            frame.partialTick,
            frame.camera,
            this.scratchCamLook,
            allowF5Fade,
            forcedF5,
            entry.bladeCombatSignal,
            true
         );
      }
   }

   /** 接收服务端广播的 Z 键破封龙蜕演出包并分发至对应玩家物理状态机。 */
   public void onAscensionPacket(int casterId, String fromForm, String toForm, boolean fastPace, double x, double y, double z) {
      NightfallConfigSnapshot cfg = NightfallConfigSnapshot.current();
      if (!cfg.rendererEnabled() || !cfg.presenceEnabled() || cfg.presenceAlpha() <= 0.005F) {
         return;
      }
      int fromBucket = NightfallBladeStateTracker.formToBucket(fromForm);
      int toBucket = NightfallBladeStateTracker.formToBucket(toForm);

      TrackedEntry entry = this.tracked.get(casterId);
      if (entry == null) {
         Minecraft mc = Minecraft.getInstance();
         ClientLevel level = mc.level;
         if (level != null) {
            Entity ent = level.getEntity(casterId);
            if (ent instanceof Player player && player.isAlive() && !player.isSpectator()) {
               LocalPlayer local = mc.player;
               boolean isLocal = local != null && local.getId() == casterId;
               Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
               double distSq = player.position().distanceToSqr(camPos);
               if (distSq <= NightfallPresenceSpecs.MAX_TRACK_DIST_SQ) {
                  entry = this.acquireOrEvictSlot(player, isLocal, distSq, camPos, local);
                  if (entry != null) {
                     entry.holdingBlade = true;
                     this.ensureLiveFx();
                  }
               }
            }
         }
      }
      if (entry != null) {
         entry.formBucket = toBucket;
         entry.authAscensionPending = true;
         entry.authFromForm = fromBucket;
         entry.authToForm = toBucket;
         entry.authHoldTicks = AUTHORITATIVE_NBT_HOLD_TICKS;
         entry.physics.triggerAscension(fromBucket, toBucket, fastPace, cfg.ascensionRitualEnabled());
      }
   }

   /**
    * 供 {@code NightfallCapeHideMixin} 查询是否应在当前帧隐藏玩家原版披风。
    * <p>
    * 仅在奇观可见且处于三态展翼期生效，不影响鞘翅、睡眠态与第三方虚拟玩家人偶。
    */
   public static boolean shouldHideCape(@Nullable AbstractClientPlayer player) {
      if (player == null || player.isSleeping() || player.isSpectator()) {
         return false;
      }
      NightfallConfigSnapshot cfg = NightfallConfigSnapshot.current();
      if (!cfg.rendererEnabled() || !cfg.presenceEnabled() || cfg.presenceAlpha() <= 0.005F || !cfg.hideCapeInFinalForm()) {
         return false;
      }
      if (player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) {
         return false;
      }

      TrackedEntry entry = INSTANCE.tracked.get(player.getId());
      if (entry != null && entry.player == player) {
         boolean deployed = entry.physics.deployAlpha() > NightfallPresenceSpecs.CAPE_HIDE_DEPLOY_THRESHOLD
            || entry.holdingBlade;
         if (deployed && entry.physics.finalFormWeight() > NightfallPresenceSpecs.CAPE_HIDE_FINAL_THRESHOLD) {
            return true;
         }
         return entry.holdingBlade && entry.formBucket == NightfallPresenceSpecs.FORM_FINAL;
      }

      // 首帧兜底：仅对当前客户端世界的真实玩家检查，避免误伤第三方 UI 虚拟玩家模型
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || player.level() != mc.level) {
         return false;
      }
      ItemStack held = NightfallDragonItemSupport.heldNightfallDragon(player);
      return !held.isEmpty() && NightfallDragonDefinitions.isFinal(held);
   }

   private void ensureLiveFx() {
      if (this.liveFx == null || this.liveFx.finished()) {
         this.liveFx = NightfallPresenceFx.createLiveControllerFx();
         EngineManager.add(this.liveFx);
      } else {
         this.liveFx.extendLife(20);
      }
   }

   void onLiveFxRemoved(NightfallPresenceFx fx) {
      if (this.liveFx == fx) {
         this.liveFx = null;
      }
   }

   public boolean hasActiveEntries() {
      return !this.tracked.isEmpty();
   }

   /** 返回当前是否存在需要进入离屏渲染管线的可见常驻奇观玩家。 */
   public boolean hasVisibleGeometry() {
      if (this.tracked.isEmpty()) {
         return false;
      }
      NightfallConfigSnapshot cfg = NightfallConfigSnapshot.current();
      if (!cfg.rendererEnabled() || !cfg.presenceEnabled() || cfg.presenceAlpha() <= 0.005F) {
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      boolean isFirstPerson = mc.options.getCameraType() == CameraType.FIRST_PERSON && !EngineCutsceneBridge.isCameraActive();
      int localId = (mc.player != null) ? mc.player.getId() : Integer.MIN_VALUE;
      for (TrackedEntry entry : this.tracked.values()) {
         if (entry.player == null || entry.player.isRemoved() || !entry.player.isAlive()) {
            continue;
         }
         boolean localFp = isFirstPerson && entry.entityId == localId;
         if (!localFp || entry.physics.fpFadeSpring.value > 0.008F) {
            if (entry.physics.deployAlpha() > 0.008F || entry.holdingBlade) {
               return true;
            }
         }
      }
      return false;
   }

   public void destroyGpu() {
      if (this.liveFx != null) {
         this.liveFx.destroyGpu();
      }
   }

   public Collection<TrackedEntry> trackedEntries() {
      return Collections.unmodifiableCollection(this.tracked.values());
   }

   @Nullable
   public TrackedEntry entryFor(int entityId) {
      return this.tracked.get(entityId);
   }

   public void clear() {
      this.tracked.clear();
      NightfallPresenceVfxBridge.clear();
      this.lastLevel = null;
      this.clearDebugOverrides();
      this.lastUpdatedRenderFrameSeq = Integer.MIN_VALUE;
      if (this.liveFx != null) {
         this.liveFx.beginCancelFade(1);
         this.liveFx = null;
      }
   }

   public String debugSummary() {
      if (!this.hasAnyDebugOverride()) {
         return "off";
      }
      StringBuilder sb = new StringBuilder(32);
      if (this.debugFormOverride >= 0) {
         sb.append("form").append(this.debugFormOverride + 1);
      }
      if (this.debugCaveOverride) {
         if (sb.length() > 0) sb.append('+');
         sb.append("cave");
      }
      if (this.debugF5Override) {
         if (sb.length() > 0) sb.append('+');
         sb.append("f5");
      }
      return sb.toString();
   }

   /** 返回常驻奇观当前诊断摘要（供 {@code /nightfall debug status} 输出）。 */
   public String diagnosticSummary(@Nullable LocalPlayer localPlayer) {
      StringBuilder sb = new StringBuilder(144);
      sb.append("tracked=").append(this.tracked.size());
      sb.append(",debug=").append(this.debugSummary());

      TrackedEntry localEntry = (localPlayer != null) ? this.tracked.get(localPlayer.getId()) : null;
      if (localEntry != null) {
         NightfallPresencePhysics p = localEntry.physics;
         sb.append(",form=").append(NightfallPresenceSpecs.formName(localEntry.formBucket))
            .append(String.format(Locale.ROOT, "(%.2f/%.2f/%.2f)", p.sealedFormWeight(), p.awakenedFormWeight(), p.finalFormWeight()))
            .append(String.format(Locale.ROOT, ",cl=%.2f(t=%.2f,minR=%.2f)", p.clearance(), p.probedClearanceTarget(), p.minRayDistance()))
            .append(",pose=").append(p.poseTag())
            .append(String.format(Locale.ROOT, ",f5=%.2f", p.f5NearFadeVis()))
            .append(",capeHide=").append(shouldHideCape(localPlayer));
         if (p.isAscensionActive()) {
            sb.append(String.format(Locale.ROOT, ",asc=%d->%d(%.0f%%)", p.ascensionFromForm(), p.ascensionToForm(), p.ascensionProgress() * 100.0F));
         }
      } else if (localPlayer != null) {
         sb.append(",capeHide=").append(shouldHideCape(localPlayer));
      }
      return sb.toString();
   }

   private static int resolveFormBucketWithAuthority(
      TrackedEntry entry, ItemStack held, boolean isLocal, int debugFormOverride
   ) {
      if (isLocal && debugFormOverride >= 0) {
         entry.authAscensionPending = false;
         return debugFormOverride;
      }
      int observed = !held.isEmpty()
         ? NightfallBladeStateTracker.stackFormBucket(held)
         : NightfallPresenceSpecs.FORM_FINAL;

      if (entry.authAscensionPending) {
         if (observed == entry.authToForm) {
            entry.authAscensionPending = false;
            return observed;
         }
         if (observed == entry.authFromForm && (entry.physics.isAscensionActive() || entry.authHoldTicks > 0)) {
            if (entry.authHoldTicks > 0) {
               entry.authHoldTicks--;
            }
            return entry.authToForm;
         }
         entry.authAscensionPending = false;
      }
      return observed;
   }

   private static float sampleBladeCombatSignal(ItemStack held, long gameTime) {
      if (held.isEmpty()) {
         return 0.0F;
      }
      return held.getCapability(ItemSlashBlade.BLADESTATE).map(state -> {
         float signal = 0.0F;
         long dt = gameTime - state.getLastActionTime();
         if (dt >= 0L && dt <= BLADE_COMBAT_WINDOW_TICKS) {
            signal = 1.0F - (dt / (float)BLADE_COMBAT_WINDOW_TICKS) * 0.45F;
         }
         if (state.getTargetEntityId() > 0) {
            signal = Math.max(signal, 0.35F);
         }
         return Mth.clamp(signal, 0.0F, 1.0F);
      }).orElse(0.0F);
   }
}
