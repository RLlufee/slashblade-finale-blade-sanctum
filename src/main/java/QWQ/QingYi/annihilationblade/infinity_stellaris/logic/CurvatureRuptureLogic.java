package QWQ.QingYi.annihilationblade.infinity_stellaris.logic;

import QWQ.QingYi.annihilationblade.common.EntitySuspensionManager;
import QWQ.QingYi.annihilationblade.common.SlashBladeTargeting;
import QWQ.QingYi.annihilationblade.common.SpecialEffectSupport;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.infinity_stellaris.InfinityStellarisDefinitions;
import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationblade.network.ModNetwork;
import QWQ.QingYi.annihilationblade.registry.ModSpecialEffects;
import QWQ.QingYi.annihilationblade.render.FxEvents;
import QWQ.QingYi.annihilationblade.render.FxSustained;
import QWQ.QingYi.annihilationblade.render.FxTypes;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.infinity_stellaris.pattern.CurvaturePattern;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * SE 4 · 曲率撕裂（Curvature Rupture）服务端权威逻辑。
 * <p>
 * <ul>
 *   <li>全面接入全局 {@link EntitySuspensionManager}（Token：{@code curvature_rupture:<ownerId>}），
 *       离圈、关闭、切手、死亡、跨维、停服全部精确还原原始 {@code NoAi}/{@code NoGravity}，彻底根治永久木桩；</li>
 *   <li>支持 SE 独立拆装至任意未破损/未封印拔刀剑；</li>
 *   <li>默认开启（持有挂载此 SE 的拔刀剑即自动展开领域），仍支持单键 {@code I} + S2C 权威回执切换关闭/重开，杜绝双端反相；移除每 2 tick 72 粒子炸服粒子海；</li>
 *   <li>满应力层数触发度规撕裂坍缩：剥离增益与吸收盾、清无敌帧、向心捏压、高额曲率震荡伤害 + 叠 2 层熵增印记。</li>
 * </ul>
 */
@EventBusSubscriber(modid = "annihilationblade")
public final class CurvatureRuptureLogic {
   /** 当前正在运行曲率领域的玩家集合（运行态）。 */
   private static final Set<UUID> DOMAIN_ACTIVE = new HashSet<>();
   /** 玩家显式切换偏好（未记录时默认 true，即默认开启）。 */
   private static final Map<UUID, Boolean> DOMAIN_PREFERENCE = new HashMap<>();
   private static final Map<UUID, Set<UUID>> HELD_TARGETS = new HashMap<>();
   private static final Map<UUID, Map<UUID, Integer>> STRAIN_MARKS = new HashMap<>();
   private static final Map<UUID, Map<UUID, PendingCollapse>> PENDING_COLLAPSES = new HashMap<>();
   private static final Map<UUID, DomainSyncState> DOMAIN_FX = new HashMap<>();
   private static final Set<UUID> INTERNAL_DAMAGE = new HashSet<>();

   /** Step 6.3：服务端 6 tick 同步虫洞捏缩蓄力条目（蓄力结束准点结算伤害/剥盾/拉拽/叠熵，实现声画伤毫秒级同步）。 */
   private static final class PendingCollapse {
      final UUID targetUuid;
      int targetEntityId;
      int remainingTicks;
      final int strainLevel;
      final float basePanel;
      Vec3 lastCenter;
      boolean primaryFx;

      PendingCollapse(UUID targetUuid, int targetEntityId, int remainingTicks, int strainLevel, float basePanel, Vec3 lastCenter, boolean primaryFx) {
         this.targetUuid = targetUuid;
         this.targetEntityId = targetEntityId;
         this.remainingTicks = remainingTicks;
         this.strainLevel = strainLevel;
         this.basePanel = basePanel;
         this.lastCenter = lastCenter;
         this.primaryFx = primaryFx;
      }
   }

   private static final class DomainSyncState {
      int handle;
      ServerLevel level;
      Vec3 lastOrigin;
      float lastRadius;
      int lastPayloadHash;
      long lastSyncTick;
      long seed;
   }

   private CurvatureRuptureLogic() {
   }

   public static boolean isInternalDamage(LivingEntity target) {
      return target != null && INTERNAL_DAMAGE.contains(target.getUUID());
   }

   @SubscribeEvent
   public static void onPlayerTick(PlayerTickEvent event) {
      if (event.phase != Phase.END || event.player.level().isClientSide) {
         return;
      }
      if (!(event.player instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level)) {
         return;
      }

      ModConfig.CurvatureRuptureConfig config = ModConfig.COMMON.infinityStellaris.curvatureRupture;
      Optional<ISlashBladeState> heldState = config.enabled.getValue()
         ? InfinityStellarisItemSupport.findHeldActiveSpecialEffect(player, ModSpecialEffects.CURVATURE_RUPTURE.getId())
         : Optional.empty();

      UUID playerId = player.getUUID();
      if (heldState.isEmpty()) {
         if (DOMAIN_ACTIVE.contains(playerId)) {
            // 切手收刀或总开关关闭时安全停止领域与压制，但保留玩家的开关偏好（默认仍为开启）
            deactivateDomain(player, false, false);
         } else {
            releaseAllForPlayer(player.getServer(), playerId);
         }
         return;
      }

      if (isPreferenceEnabled(playerId)) {
         if (DOMAIN_ACTIVE.add(playerId)) {
            // 默认自动展开时静默同步客户端状态，保证按 I 一按即关且切刀不刷提示音
            ModNetwork.sendCurvatureRuptureSync(player, true, false);
         }
         float rawPanel = heldState.get().getBaseAttackModifier();
         float basePanel = Math.max(10.0F, rawPanel > 0.0F ? rawPanel : InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER);
         tickDomain(level, player, basePanel, config);
      } else {
         if (DOMAIN_ACTIVE.contains(playerId)) {
            deactivateDomain(player, false, false);
         } else {
            releaseAllForPlayer(player.getServer(), playerId);
         }
      }
   }

   @SubscribeEvent
   public static void onLivingDeath(LivingDeathEvent event) {
      if (event.getEntity().level().isClientSide) {
         return;
      }
      if (event.getEntity() instanceof ServerPlayer player) {
         DOMAIN_PREFERENCE.remove(player.getUUID());
         if (DOMAIN_ACTIVE.contains(player.getUUID())) {
            deactivateDomain(player, false, false);
         } else {
            clearPlayer(player);
         }
      }
      pruneTargetFromTracking(event.getEntity().getUUID());
   }

   @SubscribeEvent
   public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
      if (!event.getLevel().isClientSide && event.getEntity() instanceof LivingEntity living) {
         pruneTargetFromTracking(living.getUUID());
      }
   }

   public static boolean isAiErasureEnabled(Player player) {
      return player != null && DOMAIN_ACTIVE.contains(player.getUUID());
   }

   private static boolean isPreferenceEnabled(UUID playerId) {
      return playerId != null && DOMAIN_PREFERENCE.getOrDefault(playerId, true);
   }

   /**
    * 处理来自客户端单键 {@code I} 的权威切换请求并回传最终落地状态。
    */
   public static boolean handleToggleRequest(ServerPlayer player, boolean requested) {
      ModConfig.CurvatureRuptureConfig config = ModConfig.COMMON.infinityStellaris.curvatureRupture;
      boolean canEnable = config.enabled.getValue()
         && InfinityStellarisItemSupport.isHoldingActiveSpecialEffect(player, ModSpecialEffects.CURVATURE_RUPTURE.getId());
      UUID playerId = player.getUUID();

      if (requested && canEnable) {
         DOMAIN_PREFERENCE.put(playerId, true);
         boolean wasActive = !DOMAIN_ACTIVE.add(playerId);
         ModNetwork.sendCurvatureRuptureSync(player, true, true);
         if (!wasActive && player.level() instanceof ServerLevel serverLevel) {
            playDomainToggleSound(serverLevel, player.position(), true);
         }
         return true;
      }

      boolean wasActive = DOMAIN_ACTIVE.contains(playerId);
      if (!requested && canEnable) {
         // 玩家主动按 I 关闭时记录关闭偏好，防止下一 tick 自动重新开启
         DOMAIN_PREFERENCE.put(playerId, false);
      }
      boolean showToggleFeedback = !requested && canEnable && wasActive;
      deactivateDomain(player, showToggleFeedback, showToggleFeedback);
      return false;
   }

   public static void clearPlayer(Player player) {
      if (player == null) {
         return;
      }
      UUID playerId = player.getUUID();
      DOMAIN_PREFERENCE.remove(playerId);
      boolean wasActive = DOMAIN_ACTIVE.remove(playerId);
      STRAIN_MARKS.remove(playerId);
      PENDING_COLLAPSES.remove(playerId);
      stopDomainFx(playerId, null, null);
      releaseAllForPlayer(player.getServer(), playerId);
      if (wasActive && player instanceof ServerPlayer serverPlayer) {
         ModNetwork.sendCurvatureRuptureSync(serverPlayer, false, false);
      }
   }

   public static void clearAll() {
      for (DomainSyncState state : DOMAIN_FX.values()) {
         if (state != null && state.handle > 0) {
            FxSustained.stop(state.handle);
         }
      }
      DOMAIN_FX.clear();
      DOMAIN_ACTIVE.clear();
      DOMAIN_PREFERENCE.clear();
      HELD_TARGETS.clear();
      STRAIN_MARKS.clear();
      PENDING_COLLAPSES.clear();
      INTERNAL_DAMAGE.clear();
   }

   private static void deactivateDomain(ServerPlayer player, boolean showMessage, boolean playSound) {
      UUID playerId = player.getUUID();
      boolean wasActive = DOMAIN_ACTIVE.remove(playerId);
      STRAIN_MARKS.remove(playerId);
      PENDING_COLLAPSES.remove(playerId);
      ServerLevel soundLevel = (playSound && wasActive && player.level() instanceof ServerLevel sl) ? sl : null;
      Vec3 soundPos = (playSound && wasActive) ? player.position() : null;
      stopDomainFx(playerId, soundLevel, soundPos);
      releaseAllForPlayer(player.getServer(), playerId);
      ModNetwork.sendCurvatureRuptureSync(player, false, showMessage);
   }

   private static void tickDomain(
      ServerLevel level, ServerPlayer player, float basePanel, ModConfig.CurvatureRuptureConfig config
   ) {
      UUID playerId = player.getUUID();
      String token = tokenOf(playerId);
      double radius = Math.max(4.0, config.curvatureRadius.getValue());
      int maxTargets = Math.max(1, config.curvatureMaxTargets.getValue());

      List<LivingEntity> targets = SpecialEffectSupport.limit(
         SpecialEffectSupport.radialTargets(level, player, player.position(), radius),
         maxTargets
      );

      Set<UUID> currentIds = new HashSet<>(targets.size());
      for (LivingEntity target : targets) {
         currentIds.add(target.getUUID());
      }

      // 关键修复：立即释放已走出范围或死亡的目标，杜绝离圈/卸区块导致永久木桩
      Set<UUID> held = HELD_TARGETS.computeIfAbsent(playerId, ignored -> new HashSet<>());
      if (!held.isEmpty()) {
         Iterator<UUID> it = held.iterator();
         while (it.hasNext()) {
            UUID prevId = it.next();
            if (!currentIds.contains(prevId)) {
               releaseSingleTarget(player.getServer(), prevId, token, config.legacyKeepNoAiOnRelease.getValue());
               it.remove();
            }
         }
      }

      long gameTime = level.getGameTime();
      int interval = Math.max(4, config.curvatureTickInterval.getValue());
      boolean strainTick = gameTime % interval == 0L;

      // Step 6.3：先推进已在 6 tick 虫洞捏缩蓄力期的目标，准点执行崩断伤害/剥盾/拉拽/叠熵
      tickPendingCollapses(level, player, config);

      int newlyCollapsedThisTick = 0;
      for (LivingEntity target : targets) {
         UUID targetId = target.getUUID();
         EntitySuspensionManager.acquire(target, token, true, true);
         held.add(targetId);

         // 清空惯性动量与仇恨寻路
         target.stopRiding();
         target.ejectPassengers();
         target.setDeltaMovement(Vec3.ZERO);
         target.fallDistance = 0.0F;
         target.hasImpulse = true;
         if (target instanceof Mob mob) {
            mob.setTarget(null);
            mob.getNavigation().stop();
         }

         if (strainTick && !isPendingCollapse(playerId, targetId)) {
            if (applyCurvatureStrain(level, player, target, basePanel, config, newlyCollapsedThisTick == 0)) {
               newlyCollapsedThisTick++;
            }
         }
      }

      if (strainTick) {
         clearMissingStrainMarks(playerId, currentIds);
      }
      // Step 6.1~6.3：同步星穹引擎持续句柄 FxTypes.STELLARIS_CURVATURE_DOMAIN (24)，含 6t 虫洞捏缩标记位
      syncDomainFx(level, player, radius, interval, gameTime, targets, STRAIN_MARKS.get(playerId), PENDING_COLLAPSES.get(playerId), config);
      if (held.isEmpty()) {
         HELD_TARGETS.remove(playerId);
      }
   }

   private static void syncDomainFx(
      ServerLevel level,
      ServerPlayer player,
      double radius,
      int interval,
      long gameTime,
      List<LivingEntity> targets,
      Map<UUID, Integer> strainMarks,
      Map<UUID, PendingCollapse> pendingCollapses,
      ModConfig.CurvatureRuptureConfig config
   ) {
      UUID playerId = player.getUUID();
      DomainSyncState state = DOMAIN_FX.get(playerId);
      if (state != null && (state.level != level || !FxSustained.isActive(state.handle))) {
         if (state.handle > 0) {
            FxSustained.stop(state.handle);
         }
         DOMAIN_FX.remove(playerId);
         state = null;
      }

      int burstMarks = Math.max(1, config.curvatureBurstMarks.getValue());
      // 按“是否正在虫洞捏缩 > 应力层数降序 > 距施法者距离升序”挑选最多 32 名俘获目标同步至客户端
      List<LivingEntity> sortedTargets = targets;
      if (targets.size() > 1) {
         sortedTargets = new ArrayList<>(targets);
         Vec3 ownerPos = player.position();
         sortedTargets.sort(
            Comparator.<LivingEntity>comparingInt(t -> (pendingCollapses != null && pendingCollapses.containsKey(t.getUUID())) ? 0 : 1)
               .thenComparingInt(t -> -(strainMarks == null ? 0 : strainMarks.getOrDefault(t.getUUID(), 0)))
               .thenComparingDouble(t -> t.position().distanceToSqr(ownerPos))
         );
      }

      int syncCount = Math.min(CurvaturePattern.MAX_SYNC_TARGETS, sortedTargets.size());
      int[] entityIds = new int[syncCount];
      int[] targetTicks = new int[syncCount];
      int subProgress255 = (int)Math.max(0L, Math.min(255L, ((gameTime % interval) * 255L) / Math.max(1, interval)));
      int payloadHash = syncCount * 31;
      for (int i = 0; i < syncCount; i++) {
         LivingEntity t = sortedTargets.get(i);
         boolean collapsing = pendingCollapses != null && pendingCollapses.containsKey(t.getUUID());
         int marks = collapsing ? burstMarks : (strainMarks == null ? 0 : strainMarks.getOrDefault(t.getUUID(), 0));
         int sub = collapsing ? 255 : subProgress255;
         entityIds[i] = t.getId();
         targetTicks[i] = CurvaturePattern.packTargetStrain(marks, sub, collapsing);
         payloadHash = payloadHash * 31 + entityIds[i];
         payloadHash = payloadHash * 31 + (marks & 0xFF) + (collapsing ? 512 : 0);
      }

      int meta = CurvaturePattern.packDomainMeta(burstMarks, interval, CurvaturePattern.MAX_VISUAL_WELLS, false);
      float visualScale = (float)Math.max(0.25, config.visualScale.getValue());
      Vec3 origin = player.position();
      // 优先以真实水平运动方向驱动阿库别瑞泡前蓝后红双极主轴；静止时平稳回落至玩家视线水平前向
      Vec3 vel = player.getDeltaMovement();
      Vec3 forwardRaw = (vel.x * vel.x + vel.z * vel.z > 0.0025) ? vel : player.getLookAngle();
      Vec3 forward = CurvaturePattern.safeHorizontalForward(forwardRaw);

      if (state == null) {
         state = new DomainSyncState();
         state.level = level;
         state.seed = (playerId.getMostSignificantBits() ^ (gameTime * 0x9E3779B97F4A7C15L));
         FxEventPacket startPacket = new FxEventPacket(
            FxTypes.STELLARIS_CURVATURE_DOMAIN,
            origin,
            forward,
            (float)radius,
            visualScale,
            meta,
            state.seed,
            player.getId(),
            entityIds,
            targetTicks
         );
         state.handle = FxSustained.startIndefinite(level, startPacket);
         state.lastOrigin = origin;
         state.lastRadius = (float)radius;
         state.lastPayloadHash = payloadHash;
         state.lastSyncTick = gameTime;
         DOMAIN_FX.put(playerId, state);
         return;
      }

      boolean moved = state.lastOrigin == null || state.lastOrigin.distanceToSqr(origin) > 0.2025;
      boolean radiusChanged = Math.abs(state.lastRadius - (float)radius) > 0.05F;
      boolean targetsChanged = state.lastPayloadHash != payloadHash;
      boolean heartbeat = (gameTime - state.lastSyncTick) >= 6L;
      if (moved || radiusChanged || targetsChanged || heartbeat) {
         FxEventPacket updatePacket = new FxEventPacket(
            FxTypes.STELLARIS_CURVATURE_DOMAIN,
            origin,
            forward,
            (float)radius,
            visualScale,
            meta,
            state.seed,
            player.getId(),
            entityIds,
            targetTicks
         );
         FxSustained.updateSnapshot(state.handle, updatePacket);
         state.lastOrigin = origin;
         state.lastRadius = (float)radius;
         state.lastPayloadHash = payloadHash;
         state.lastSyncTick = gameTime;
      }
   }

   private static void stopDomainFx(UUID playerId, ServerLevel soundLevel, Vec3 soundPos) {
      DomainSyncState state = DOMAIN_FX.remove(playerId);
      if (state != null && state.handle > 0) {
         FxSustained.stop(state.handle);
      }
      if (soundLevel != null && soundPos != null) {
         playDomainToggleSound(soundLevel, soundPos, false);
      }
   }

   private static void playDomainToggleSound(ServerLevel level, Vec3 pos, boolean enable) {
      if (enable) {
         level.playSound(null, pos.x, pos.y + 1.0, pos.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.15F, 0.52F);
         level.playSound(null, pos.x, pos.y + 1.0, pos.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.85F, 0.45F);
      } else {
         level.playSound(null, pos.x, pos.y + 1.0, pos.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.95F, 0.62F);
      }
   }

   private static boolean isPendingCollapse(UUID playerId, UUID targetId) {
      Map<UUID, PendingCollapse> map = PENDING_COLLAPSES.get(playerId);
      return map != null && map.containsKey(targetId);
   }

   private static boolean applyCurvatureStrain(
      ServerLevel level,
      ServerPlayer player,
      LivingEntity target,
      float basePanel,
      ModConfig.CurvatureRuptureConfig config,
      boolean primaryFx
   ) {
      if (!target.isAlive() || !SlashBladeTargeting.canAttack(player, target)) {
         return false;
      }
      int marks = addStrainMark(player.getUUID(), target.getUUID());
      int threshold = Math.max(1, config.curvatureBurstMarks.getValue());
      if (marks >= threshold) {
         clearStrainMark(player.getUUID(), target.getUUID());
         scheduleMetricCollapse(level, player, target, threshold, basePanel, config, primaryFx);
         return true;
      }
      return false;
   }

   /**
    * Step 6.3：启动 6 tick（0.30 s）同步虫洞捏缩前摇，先广播 {@code FxTypes.STELLARIS_CURVATURE_COLLAPSE (25)}
    * 与奇点收束吸气音，待第 6 tick 客户端虫洞崩断瞬间精准同步结算高额伤害、剥盾、拉拽与叠熵。
    */
   private static void scheduleMetricCollapse(
      ServerLevel level,
      ServerPlayer player,
      LivingEntity target,
      int strainLevel,
      float basePanel,
      ModConfig.CurvatureRuptureConfig config,
      boolean primaryFx
   ) {
      Vec3 center = SpecialEffectSupport.centerOf(target);
      int pinchTicks = CurvaturePattern.COLLAPSE_PINCH_TICKS;
      PENDING_COLLAPSES
         .computeIfAbsent(player.getUUID(), ignored -> new HashMap<>())
         .put(
            target.getUUID(),
            new PendingCollapse(target.getUUID(), target.getId(), pinchTicks, strainLevel, basePanel, center, primaryFx)
         );

      // 计算目标指向施法者的向心拉拽单位向量（驱动虫洞帧拖曳倾斜轴与压波偏振方向）
      Vec3 toOwner = player.position().add(0.0, 1.0, 0.0).subtract(center);
      Vec3 pullDir = toOwner.lengthSqr() > 1.0E-4 ? toOwner.normalize() : new Vec3(0.0, 1.0, 0.0);
      float lensRadius = (float)Math.max(1.35, Math.min(3.20, Math.max(1.35, target.getBbWidth() * 1.45)));
      float visualScale = (float)Math.max(0.25, config.visualScale.getValue());
      int meta = CurvaturePattern.packCollapseMeta(pinchTicks, strainLevel, primaryFx, false);
      int heightCm = Math.max(40, Math.min(1200, Math.round(target.getBbHeight() * 100.0F)));
      long seed = ((long)target.getId() << 32) ^ (level.getGameTime() * 0x9E3779B97F4A7C15L) ^ 0xC011A95EL;

      FxEvents.send(
         level,
         new FxEventPacket(
            FxTypes.STELLARIS_CURVATURE_COLLAPSE,
            center,
            pullDir,
            lensRadius,
            visualScale,
            meta,
            seed,
            player.getId(),
            new int[]{target.getId()},
            new int[]{heightCm}
         )
      );

      // 第一段音效（t = 0）：奇点捏缩吸气与时空收紧音（同 tick 多怪齐爆仅主虫洞满额播音，防爆音叠响）
      float volScale = primaryFx ? 1.0F : 0.45F;
      level.playSound(null, center.x, center.y, center.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.92F * volScale, 0.42F);
      level.playSound(null, center.x, center.y, center.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 0.78F * volScale, 1.38F);
   }

   private static void tickPendingCollapses(ServerLevel level, ServerPlayer player, ModConfig.CurvatureRuptureConfig config) {
      Map<UUID, PendingCollapse> pending = PENDING_COLLAPSES.get(player.getUUID());
      if (pending == null || pending.isEmpty()) {
         return;
      }
      int detonatedSoundsThisTick = 0;
      Iterator<Map.Entry<UUID, PendingCollapse>> it = pending.entrySet().iterator();
      while (it.hasNext()) {
         PendingCollapse entry = it.next().getValue();
         LivingEntity target = SpecialEffectSupport.findLivingEntity(level, entry.targetUuid);
         if (target != null && target.isAlive()) {
            entry.lastCenter = SpecialEffectSupport.centerOf(target);
         }
         entry.remainingTicks--;
         if (entry.remainingTicks > 0) {
            continue;
         }
         it.remove();
         boolean fullSound = (detonatedSoundsThisTick < 2);
         float soundScale = detonatedSoundsThisTick == 0 ? 1.0F : 0.58F;
         detonatedSoundsThisTick++;
         if (target != null && target.isAlive()) {
            executeMetricCollapse(level, player, target, entry.basePanel, config, fullSound, soundScale);
         } else if (fullSound && entry.lastCenter != null) {
            // 目标虽在 6t 蓄力期内提前阵亡，仍在原位播清脆收尾晶裂音避免声画断层（绝不补空伤害）
            playCollapseBurstSound(level, entry.lastCenter, soundScale * 0.75F);
         }
      }
      if (pending.isEmpty()) {
         PENDING_COLLAPSES.remove(player.getUUID());
      }
   }

   private static void executeMetricCollapse(
      ServerLevel level,
      ServerPlayer player,
      LivingEntity target,
      float basePanel,
      ModConfig.CurvatureRuptureConfig config,
      boolean playSound,
      float soundScale
   ) {
      if (!target.isAlive() || !SlashBladeTargeting.canAttack(player, target)) {
         return;
      }

      // 剥离全部药水增益与吸收盾、清无敌帧并执行向心捏压（绝不绕过 EntitySuspensionManager 私写 setNoAi）
      target.stopRiding();
      target.ejectPassengers();
      target.removeAllEffects();
      target.setAbsorptionAmount(0.0F);
      target.invulnerableTime = 0;
      SpecialEffectSupport.pullToward(target, player.position().add(0.0, 1.0, 0.0), 0.55);
      target.hurtMarked = true;

      Vec3 center = SpecialEffectSupport.centerOf(target);
      if (playSound) {
         playCollapseBurstSound(level, center, soundScale);
      }

      float damage = basePanel * 2.0F + target.getMaxHealth() * 0.20F;
      DamageSource source = level.damageSources().indirectMagic(player, player);
      UUID targetId = target.getUUID();
      INTERNAL_DAMAGE.add(targetId);
      try {
         target.hurt(source, damage);
      } finally {
         INTERNAL_DAMAGE.remove(targetId);
      }

      int entropyMarks = Math.max(0, config.entropyMarksApplied.getValue());
      if (target.isAlive() && entropyMarks > 0) {
         EntropyDissolutionLogic.applyMarks(level, player, target, entropyMarks);
      }
   }

   /** 第二/三段音效（t = 6）：清脆时空晶格崩断 + 凝练引力震荡波回响（严格限幅 <= 1.35F 防爆音）。 */
   private static void playCollapseBurstSound(ServerLevel level, Vec3 center, float scale) {
      float s = Math.max(0.25F, Math.min(1.0F, scale));
      level.playSound(null, center.x, center.y, center.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.15F * s, 1.65F);
      level.playSound(null, center.x, center.y, center.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.62F * s, 1.82F);
      level.playSound(null, center.x, center.y, center.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.25F * s, 0.92F);
      level.playSound(null, center.x, center.y, center.z, SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.PLAYERS, 0.85F * s, 0.54F);
   }

   private static void releaseAllForPlayer(MinecraftServer server, UUID playerId) {
      STRAIN_MARKS.remove(playerId);
      PENDING_COLLAPSES.remove(playerId);
      Set<UUID> held = HELD_TARGETS.remove(playerId);
      if (held == null || held.isEmpty()) {
         return;
      }
      boolean keepNoAi = ModConfig.COMMON.infinityStellaris.curvatureRupture.legacyKeepNoAiOnRelease.getValue();
      String token = tokenOf(playerId);
      for (UUID targetId : held) {
         releaseSingleTarget(server, targetId, token, keepNoAi);
      }
   }

   private static void releaseSingleTarget(MinecraftServer server, UUID targetId, String token, boolean legacyKeepNoAi) {
      LivingEntity resolved = resolveLiving(server, targetId);
      EntitySuspensionManager.release(targetId, resolved, token);
      // 仅当管理员显式开启历史高危兼容项时保留不恢复 AI 行为；默认 false 100% 安全还原
      if (legacyKeepNoAi && resolved instanceof Mob mob && mob.isAlive() && !EntitySuspensionManager.isManaged(targetId)) {
         mob.setNoAi(true);
      }
   }

   private static LivingEntity resolveLiving(MinecraftServer server, UUID uuid) {
      if (server == null) {
         return null;
      }
      for (ServerLevel level : server.getAllLevels()) {
         LivingEntity living = SpecialEffectSupport.findLivingEntity(level, uuid);
         if (living != null) {
            return living;
         }
      }
      return null;
   }

   private static String tokenOf(UUID playerId) {
      return "curvature_rupture:" + playerId;
   }

   private static int addStrainMark(UUID playerId, UUID targetId) {
      Map<UUID, Integer> playerMarks = STRAIN_MARKS.computeIfAbsent(playerId, ignored -> new HashMap<>());
      int marks = playerMarks.getOrDefault(targetId, 0) + 1;
      playerMarks.put(targetId, marks);
      return marks;
   }

   private static void clearStrainMark(UUID playerId, UUID targetId) {
      Map<UUID, Integer> playerMarks = STRAIN_MARKS.get(playerId);
      if (playerMarks != null) {
         playerMarks.remove(targetId);
         if (playerMarks.isEmpty()) {
            STRAIN_MARKS.remove(playerId);
         }
      }
   }

   private static void clearMissingStrainMarks(UUID playerId, Set<UUID> activeTargets) {
      Map<UUID, Integer> playerMarks = STRAIN_MARKS.get(playerId);
      if (playerMarks != null) {
         playerMarks.keySet().removeIf(id -> !activeTargets.contains(id));
         if (playerMarks.isEmpty()) {
            STRAIN_MARKS.remove(playerId);
         }
      }
   }

   private static void pruneTargetFromTracking(UUID targetId) {
      if (targetId == null) {
         return;
      }
      if (!STRAIN_MARKS.isEmpty()) {
         Iterator<Map.Entry<UUID, Map<UUID, Integer>>> it = STRAIN_MARKS.entrySet().iterator();
         while (it.hasNext()) {
            Map<UUID, Integer> marks = it.next().getValue();
            marks.remove(targetId);
            if (marks.isEmpty()) {
               it.remove();
            }
         }
      }
      if (!PENDING_COLLAPSES.isEmpty()) {
         Iterator<Map.Entry<UUID, Map<UUID, PendingCollapse>>> it = PENDING_COLLAPSES.entrySet().iterator();
         while (it.hasNext()) {
            Map<UUID, PendingCollapse> pending = it.next().getValue();
            pending.remove(targetId);
            if (pending.isEmpty()) {
               it.remove();
            }
         }
      }
      if (!HELD_TARGETS.isEmpty()) {
         Iterator<Map.Entry<UUID, Set<UUID>>> it = HELD_TARGETS.entrySet().iterator();
         while (it.hasNext()) {
            Set<UUID> held = it.next().getValue();
            held.remove(targetId);
            if (held.isEmpty()) {
               it.remove();
            }
         }
      }
   }
}
