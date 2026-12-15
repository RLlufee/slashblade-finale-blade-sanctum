package QWQ.QingYi.annihilationblade.annihilation_blade.specialeffect;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.TerminusLogic;
import QWQ.QingYi.annihilationblade.annihilation_blade.logic.WorldRiftChain;
import QWQ.QingYi.annihilationblade.annihilation_blade.visual.AnnihilationFxEvents;
import QWQ.QingYi.annihilationblade.common.EntitySuspensionManager;
import QWQ.QingYi.annihilationblade.common.SpecialEffectSupport;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.registry.ModSpecialEffects;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.item.ItemSlashBlade;
import mods.flammpfeil.slashblade.registry.specialeffects.SpecialEffect;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid = "annihilationblade")
public class Dankong extends SpecialEffect {
   private static final String SUSPENSION_PREFIX = "dankong:";
   /** 客户端 SHEATHE_FREEZE_END = 4.5F，服务端纳刀 5 tick 同步齐斩处决，音画与掉落物 0 割裂。 */
   private static final int SHEATHE_DETONATE_TICKS = 5;
   private static final int MAX_SWEEP_BONUS = 24;

   private static final Map<UUID, Dankong.Sequence> ACTIVE = new HashMap<>();
   private static final Map<UUID, Long> LAST_TRIGGER = new HashMap<>();
   private static final Map<UUID, Boolean> BLINK_ENABLED = new HashMap<>();

   public Dankong() {
      super(0, false, false);
   }

   public static boolean isActive(Player player) {
      return player != null && ACTIVE.containsKey(player.getUUID());
   }

   /** 目标当前是否正被断空索敌因果定身/锁血等待齐斩处决（供外部伤害拦截防红尸）。 */
   public static boolean isEntityHeldByDankong(UUID entityUuid) {
      return EntitySuspensionManager.isHeldByPrefix(entityUuid, SUSPENSION_PREFIX);
   }

   public static boolean isBlinkEnabled(Player player) {
      return BLINK_ENABLED.getOrDefault(player.getUUID(), true);
   }

   /** 判断玩家主手或副手是否持有未损坏、未封印且挂载了「断空」SE 的任意拔刀剑（支持 SE 独立移植）。 */
   public static boolean isHoldingDankongBlade(Player player) {
      if (player == null) {
         return false;
      }
      return hasDankongEffect(player.getMainHandItem()) || hasDankongEffect(player.getOffhandItem());
   }

   private static boolean hasDankongEffect(net.minecraft.world.item.ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return false;
      }
      ISlashBladeState state = stack.getCapability(ItemSlashBlade.BLADESTATE).orElse(null);
      return state != null && !state.isBroken() && !state.isSealed() && state.hasSpecialEffect(ModSpecialEffects.DANKONG.getId());
   }

   /**
    * 判断玩家当前是否处于「断空关闭状态」：
    * 配置禁用、按住 Shift 临时抑制、Left Ctrl 临时切关闪现、或刀上未挂载断空 SE 均视为关闭。
    */
   public static boolean isDisabledFor(Player player, ISlashBladeState state) {
      return !ModConfig.COMMON.annihilationBlade.dankong.enabled.getValue()
         || player.isShiftKeyDown()
         || !isBlinkEnabled(player)
         || state == null
         || !state.hasSpecialEffect(ModSpecialEffects.DANKONG.getId());
   }

   public static void setBlinkEnabled(Player player, boolean enabled) {
      BLINK_ENABLED.put(player.getUUID(), enabled);
      if (!enabled && player instanceof ServerPlayer serverPlayer) {
         Dankong.Sequence sequence = ACTIVE.get(player.getUUID());
         if (sequence != null) {
            abortOrDetonateSequence(serverPlayer, sequence);
         }
      }
   }

   public static void clearBlinkMode(UUID playerId) {
      BLINK_ENABLED.remove(playerId);
   }

   public static void clearPlayer(UUID playerId) {
      cancelActiveSequence(playerId);
      LAST_TRIGGER.remove(playerId);
   }

   @SubscribeEvent
   public static void onServerStopping(ServerStoppingEvent event) {
      for (Dankong.Sequence sequence : ACTIVE.values()) {
         releaseAllSuspensions(sequence);
         AnnihilationFxEvents.dankongFinish(sequence.fxHandle);
      }
      ACTIVE.clear();
      LAST_TRIGGER.clear();
      BLINK_ENABLED.clear();
   }

   /**
    * 由 {@code AnnihilationInputRouter} 在确认非左+右虚无权域双键后调用。
    *
    * @return 若成功启动断空闪斩序列则返回 true（阻断同次挥刀触发独立空气版因果坍缩与原生刀光误杀）
    */
   public static boolean tryTriggerFromSlash(ServerPlayer player, ISlashBladeState state) {
      if (player == null || state == null || player.level().isClientSide() || !ModConfig.COMMON.annihilationBlade.dankong.enabled.getValue()) {
         return false;
      }
      if (!state.hasSpecialEffect(ModSpecialEffects.DANKONG.getId()) || player.isShiftKeyDown() || !isBlinkEnabled(player)) {
         return false;
      }
      if (ACTIVE.containsKey(player.getUUID())) {
         return false;
      }
      long gameTime = player.level().getGameTime();
      int cooldown = ModConfig.COMMON.annihilationBlade.dankong.cooldownTicks.getValue();
      long last = LAST_TRIGGER.getOrDefault(player.getUUID(), -cooldown * 2L);
      if (gameTime - last < cooldown) {
         return false;
      }

      ServerLevel level = player.serverLevel();
      Vec3 origin = player.position();
      List<LivingEntity> lockedEntities = collectTargets(player, origin);
      if (lockedEntities.isEmpty()) {
         return false;
      }

      LAST_TRIGGER.put(player.getUUID(), gameTime);
      boolean linkWorldRift = state.hasSpecialEffect(ModSpecialEffects.WORLD_RIFT.getId())
         && ModConfig.COMMON.annihilationBlade.worldRift.enabled.getValue()
         && ModConfig.COMMON.annihilationBlade.worldRift.dankongLinkage.getValue();

      List<UUID> targets = new ArrayList<>(lockedEntities.size());
      String token = SUSPENSION_PREFIX + player.getUUID();
      Dankong.Sequence sequence = new Dankong.Sequence(level, origin, player.getYRot(), player.getXRot(), targets, token, linkWorldRift);

      // 索敌即刻禁用所有锁定目标 AI + 重力（玩家豁免），冻结位置与速度，杜绝排队期乱跑乱跳
      int[] ids = new int[Math.min(lockedEntities.size(), 256)];
      int idCount = 0;
      for (LivingEntity target : lockedEntities) {
         targets.add(target.getUUID());
         sequence.knownUuids.add(target.getUUID());
         suspendTarget(sequence, target);
         if (idCount < ids.length) {
            ids[idCount++] = target.getId();
         }
      }
      int[] openIds = (idCount == ids.length) ? ids : java.util.Arrays.copyOf(ids, idCount);

      ACTIVE.put(player.getUUID(), sequence);
      int stepInterval = ModConfig.COMMON.annihilationBlade.dankong.stepInterval.getValue();
      sequence.fxHandle = AnnihilationFxEvents.dankongOpen(
         level,
         player,
         chestOf(player, origin),
         ModConfig.COMMON.annihilationBlade.dankong.range.getValue(),
         ModConfig.COMMON.annihilationBlade.dankong.visualScale.getValue(),
         targets.size() * stepInterval + stepInterval * 2 + 28,
         openIds,
         linkWorldRift
      );
      level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 1.2F, 1.8F);
      return true;
   }

   @SubscribeEvent
   public static void onPlayerTick(PlayerTickEvent event) {
      if (event.phase != Phase.END || !(event.player instanceof ServerPlayer player)) {
         return;
      }
      Dankong.Sequence sequence = ACTIVE.get(player.getUUID());
      if (sequence == null) {
         return;
      }

      ServerLevel level = player.serverLevel();
      if (level != sequence.level || !player.isAlive() || player.isRemoved()) {
         abortOrDetonateSequence(player, sequence);
         return;
      }

      // 维持全部受控锁定目标速度归零，防外部推挤或水流漂移
      maintainSuspendedTargets(level, sequence);

      if (sequence.sheathing) {
         sequence.sheatheTicksRemaining--;
         if (sequence.sheatheTicksRemaining <= 0) {
            detonateAndComplete(player, sequence);
         }
         return;
      }

      if (!ModConfig.COMMON.annihilationBlade.dankong.enabled.getValue() || player.isShiftKeyDown() || !isBlinkEnabled(player)) {
         abortOrDetonateSequence(player, sequence);
         return;
      }

      sequence.age++;
      int stepInterval = Math.max(1, ModConfig.COMMON.annihilationBlade.dankong.stepInterval.getValue());
      if (sequence.age % stepInterval == 0) {
         while (sequence.index < sequence.targets.size()) {
            UUID targetUuid = sequence.targets.get(sequence.index++);
            LivingEntity target = findTarget(level, targetUuid);
            if (target != null && canTarget(player, target)) {
               strikeTarget(level, player, target, sequence);
               return;
            }
            sequence.suspendedUuids.remove(targetUuid);
            EntitySuspensionManager.release(targetUuid, target, sequence.suspensionToken);
         }
         beginSheathePhase(player, sequence);
      }
   }

   private static void cancelActiveSequence(UUID playerId) {
      Dankong.Sequence sequence = ACTIVE.remove(playerId);
      if (sequence != null) {
         // 若已有已斩中目标且玩家可解析，优先补全终焉处决（防止吞伤害）；释放其余目标 AI
         ServerPlayer owner = sequence.level.getServer() != null ? sequence.level.getServer().getPlayerList().getPlayer(playerId) : null;
         if (owner != null && !sequence.pendingExecutions.isEmpty()) {
            executePendingTargets(sequence.level, owner, sequence);
         }
         releaseAllSuspensions(sequence);
         AnnihilationFxEvents.dankongFinish(sequence.fxHandle);
         if (sequence.riftLinkage) {
            WorldRiftChain.cancelDankongLinkage(playerId);
         }
      }
   }

   /** 中途主动中断：对已斩中目标立即补清算处决，未斩中目标全部安全解锁 AI。 */
   private static void abortOrDetonateSequence(ServerPlayer player, Dankong.Sequence sequence) {
      ServerLevel level = sequence.level;
      if (!sequence.sheathing) {
         player.teleportTo(level, sequence.origin.x, sequence.origin.y, sequence.origin.z, sequence.yRot, sequence.xRot);
         player.setDeltaMovement(Vec3.ZERO);
         AnnihilationFxEvents.dankongFinish(sequence.fxHandle);
      }
      executePendingTargets(level, player, sequence);
      releaseAllSuspensions(sequence);
      ACTIVE.remove(player.getUUID());
      if (sequence.riftLinkage) {
         if (sequence.strikes > 0) {
            WorldRiftChain.scheduleDankongLinkage(player, sequence.origin);
         } else {
            WorldRiftChain.cancelDankongLinkage(player.getUUID());
         }
      }
   }

   /** 所有瞬闪结束，瞬回原点并触发客户端 4.5t 纳刀死寂拍；第 5 tick 由服务端统一齐斩处决。 */
   private static void beginSheathePhase(ServerPlayer player, Dankong.Sequence sequence) {
      ServerLevel level = sequence.level;
      player.teleportTo(level, sequence.origin.x, sequence.origin.y, sequence.origin.z, sequence.yRot, sequence.xRot);
      player.setDeltaMovement(Vec3.ZERO);
      level.playSound(null, sequence.origin.x, sequence.origin.y, sequence.origin.z, SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.PLAYERS, 1.4F, 0.6F);
      AnnihilationFxEvents.dankongFinish(sequence.fxHandle);
      sequence.sheathing = true;
      sequence.sheatheTicksRemaining = SHEATHE_DETONATE_TICKS;
   }

   /** 纳刀齐斩「咔！」爆点：全员统一 TerminusLogic.executeSilent（0 红尸、掉落物与实体劈裂同帧爆发）。 */
   private static void detonateAndComplete(ServerPlayer player, Dankong.Sequence sequence) {
      ServerLevel level = sequence.level;
      executePendingTargets(level, player, sequence);
      releaseAllSuspensions(sequence);
      ACTIVE.remove(player.getUUID());
      if (sequence.riftLinkage) {
         if (sequence.strikes > 0) {
            WorldRiftChain.scheduleDankongLinkage(player, sequence.origin);
         } else {
            WorldRiftChain.cancelDankongLinkage(player.getUUID());
         }
      }
   }

   private static void executePendingTargets(ServerLevel level, ServerPlayer player, Dankong.Sequence sequence) {
      for (UUID uuid : sequence.pendingExecutions) {
         LivingEntity target = findTarget(level, uuid);
         sequence.suspendedUuids.remove(uuid);
         EntitySuspensionManager.release(uuid, target, sequence.suspensionToken);
         if (target != null && target.isAlive() && !target.isRemoved() && canTarget(player, target)) {
            TerminusLogic.executeSilent(target, player);
         }
      }
      sequence.pendingExecutions.clear();
   }

   private static void suspendTarget(Dankong.Sequence sequence, LivingEntity target) {
      if (target instanceof Player) {
         return;
      }
      EntitySuspensionManager.acquire(target, sequence.suspensionToken, true, true);
      target.setDeltaMovement(Vec3.ZERO);
      target.fallDistance = 0.0F;
      target.hurtMarked = true;
      sequence.suspendedUuids.add(target.getUUID());
   }

   private static void maintainSuspendedTargets(ServerLevel level, Dankong.Sequence sequence) {
      if (sequence.suspendedUuids.isEmpty()) {
         return;
      }
      for (UUID uuid : sequence.suspendedUuids) {
         LivingEntity entity = findTarget(level, uuid);
         if (entity != null && entity.isAlive() && !(entity instanceof Player)) {
            if (entity.getDeltaMovement().lengthSqr() > 1.0E-5) {
               entity.setDeltaMovement(Vec3.ZERO);
               entity.hurtMarked = true;
            }
            entity.fallDistance = 0.0F;
         }
      }
   }

   private static void releaseAllSuspensions(Dankong.Sequence sequence) {
      if (sequence.suspendedUuids.isEmpty()) {
         return;
      }
      for (UUID uuid : sequence.suspendedUuids) {
         LivingEntity resolved = findTarget(sequence.level, uuid);
         EntitySuspensionManager.release(uuid, resolved, sequence.suspensionToken);
      }
      sequence.suspendedUuids.clear();
   }

   private static Vec3 chestOf(Player player, Vec3 feet) {
      return feet.add(0.0, player.getBbHeight() * 0.5, 0.0);
   }

   /**
    * 索敌改进（P3）：
    * 1. 先按【从近到远】排序截取前 maxTargets 个目标，确保面前最扎堆的近身敌人 100% 入锁；
    * 2. 再将已锁定列表反转为由远及近或保持连贯路线演出，避免扎堆时丢弃近身怪。
    */
   private static List<LivingEntity> collectTargets(ServerPlayer player, Vec3 origin) {
      double range = ModConfig.COMMON.annihilationBlade.dankong.range.getValue();
      int maxTargets = ModConfig.COMMON.annihilationBlade.dankong.maxTargets.getValue();
      AABB area = new AABB(origin, origin).inflate(range);
      List<LivingEntity> entities = player.serverLevel()
         .getEntitiesOfClass(
            LivingEntity.class,
            area,
            entityx -> SpecialEffectSupport.canTarget(player, entityx) && SpecialEffectSupport.distanceToBoxSqr(origin, entityx.getBoundingBox()) <= range * range
         );
      // 由近到远优先锁定
      entities.sort(Comparator.comparingDouble(a -> SpecialEffectSupport.distanceToBoxSqr(origin, a.getBoundingBox())));
      if (entities.size() > maxTargets) {
         entities = new ArrayList<>(entities.subList(0, maxTargets));
      }
      // 闪现演出保持由远及近拉回重心（或单怪无影响）
      java.util.Collections.reverse(entities);
      return entities;
   }

   private static LivingEntity findTarget(ServerLevel level, UUID uuid) {
      return SpecialEffectSupport.findLivingEntity(level, uuid);
   }

   private static void strikeTarget(ServerLevel level, ServerPlayer player, LivingEntity target, Dankong.Sequence sequence) {
      Vec3 origin = sequence.origin;
      Vec3 targetCenter = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
      Vec3 away = target.position().subtract(origin);
      if (away.lengthSqr() < 0.01) {
         away = player.getLookAngle();
      }

      Vec3 attackPos = resolveSafeStrikePos(level, player, target, away);
      float yaw = yawToFace(attackPos, targetCenter);
      float pitch = pitchToFace(attackPos, targetCenter);
      Vec3 travelStart = chestOf(player, player.position());
      Vec3 travelEnd = chestOf(player, attackPos);
      player.teleportTo(level, attackPos.x, attackPos.y, attackPos.z, yaw, pitch);
      player.setDeltaMovement(Vec3.ZERO);

      // 沿途顺斩收编（D3）：若超限扎堆，沿本次瞬闪轨迹与落点至主目标段 1.85m 碰到的其他未锁定敌人一并收编同步零红尸处决！
      List<LivingEntity> sweptExtras = collectSweptCollateral(level, player, sequence, travelStart, travelEnd, targetCenter);
      int[] hitIds = new int[1 + sweptExtras.size()];
      int[] packedOffsets = new int[hitIds.length];
      hitIds[0] = target.getId();
      packedOffsets[0] = AnnihilationFxEvents.packDankongTargetOffset(target.position(), travelEnd);
      sequence.pendingExecutions.add(target.getUUID());

      if (sequence.riftLinkage) {
         WorldRiftChain.recordDankongStrike(player, level, target, sequence.origin, targetCenter.subtract(attackPos));
      }
      for (int i = 0; i < sweptExtras.size(); i++) {
         LivingEntity extra = sweptExtras.get(i);
         hitIds[1 + i] = extra.getId();
         packedOffsets[1 + i] = AnnihilationFxEvents.packDankongTargetOffset(extra.position(), travelEnd);
         sequence.knownUuids.add(extra.getUUID());
         sequence.pendingExecutions.add(extra.getUUID());
         suspendTarget(sequence, extra);
         if (sequence.riftLinkage) {
            Vec3 exCenter = extra.position().add(0.0, extra.getBbHeight() * 0.5, 0.0);
            WorldRiftChain.recordDankongStrike(player, level, extra, sequence.origin, exCenter.subtract(attackPos));
         }
      }

      // 下发单次瞬闪包（entityIds[0] 为主目标，[1..N] 为沿途顺带劈中之敌；packedOffsets 兜底精确世界坐标防远距追踪空指针消失）
      AnnihilationFxEvents.dankongStrikeBatch(
         sequence.fxHandle, level, player, travelStart, travelEnd, hitIds, packedOffsets, target.getBbHeight(),
         sequence.strikes++, ModConfig.COMMON.annihilationBlade.dankong.visualScale.getValue()
      );
      level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 1.9F);
      player.swing(InteractionHand.MAIN_HAND, true);
   }

   private static List<LivingEntity> collectSweptCollateral(
      ServerLevel level,
      ServerPlayer player,
      Dankong.Sequence sequence,
      Vec3 segStart,
      Vec3 segEnd,
      Vec3 targetCenter
   ) {
      int maxTotal = ModConfig.COMMON.annihilationBlade.dankong.maxTargets.getValue() + MAX_SWEEP_BONUS;
      int remainingBudget = maxTotal - sequence.pendingExecutions.size();
      if (remainingBudget <= 0) {
         return List.of();
      }
      double sweepRadius = 1.85;
      double sweepRadiusSqr = sweepRadius * sweepRadius;
      AABB box = new AABB(
         Math.min(Math.min(segStart.x, segEnd.x), targetCenter.x),
         Math.min(Math.min(segStart.y, segEnd.y), targetCenter.y),
         Math.min(Math.min(segStart.z, segEnd.z), targetCenter.z),
         Math.max(Math.max(segStart.x, segEnd.x), targetCenter.x),
         Math.max(Math.max(segStart.y, segEnd.y), targetCenter.y),
         Math.max(Math.max(segStart.z, segEnd.z), targetCenter.z)
      ).inflate(sweepRadius);

      List<LivingEntity> candidates = level.getEntitiesOfClass(
         LivingEntity.class,
         box,
         e -> {
            if (sequence.knownUuids.contains(e.getUUID())
               || sequence.pendingExecutions.contains(e.getUUID())
               || !canTarget(player, e)) {
               return false;
            }
            Vec3 c = e.position().add(0.0, e.getBbHeight() * 0.5, 0.0);
            return distancePointToSegmentSqr(c, segStart, segEnd) <= sweepRadiusSqr
               || distancePointToSegmentSqr(c, segEnd, targetCenter) <= sweepRadiusSqr;
         }
      );
      if (candidates.size() > remainingBudget) {
         return new ArrayList<>(candidates.subList(0, remainingBudget));
      }
      return candidates;
   }

   private static double distancePointToSegmentSqr(Vec3 p, Vec3 a, Vec3 b) {
      Vec3 ab = b.subtract(a);
      double len2 = ab.lengthSqr();
      if (len2 < 1.0E-6) {
         return p.distanceToSqr(a);
      }
      double t = Mth.clamp(p.subtract(a).dot(ab) / len2, 0.0, 1.0);
      Vec3 proj = a.add(ab.scale(t));
      return p.distanceToSqr(proj);
   }

   private static boolean canTarget(Player player, LivingEntity candidate) {
      return SpecialEffectSupport.canTarget(player, candidate);
   }

   /**
    * 瞬移落点碰撞安全检测：依次尝试理想外侧、近距、反侧、左右侧向及目标原位，
    * 避免在矿洞或贴墙战斗时把玩家传送进实心方块内部导致窒息或黑屏。
    */
   private static Vec3 resolveSafeStrikePos(ServerLevel level, ServerPlayer player, LivingEntity target, Vec3 away) {
      Vec3 horiz = new Vec3(away.x, 0.0, away.z);
      Vec3 dir = horiz.lengthSqr() > 1.0E-4 ? horiz.normalize() : new Vec3(player.getLookAngle().x, 0.0, player.getLookAngle().z);
      if (dir.lengthSqr() <= 1.0E-4) {
         dir = new Vec3(0.0, 0.0, 1.0);
      } else {
         dir = dir.normalize();
      }
      Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
      Vec3 base = target.position().add(0.0, 0.15, 0.0);
      Vec3[] candidates = new Vec3[]{
         base.add(dir.scale(1.8)),
         base.add(dir.scale(1.1)),
         base.add(dir.scale(-1.5)),
         base.add(side.scale(1.4)),
         base.add(side.scale(-1.4)),
         target.position().add(0.0, 0.25, 0.0)
      };
      Vec3 playerPos = player.position();
      AABB playerBox = player.getBoundingBox();
      for (Vec3 candidate : candidates) {
         AABB moved = playerBox.move(candidate.x - playerPos.x, candidate.y - playerPos.y, candidate.z - playerPos.z);
         if (level.noCollision(player, moved)) {
            return candidate;
         }
      }
      return playerPos;
   }

   private static float yawToFace(Vec3 from, Vec3 to) {
      Vec3 diff = to.subtract(from);
      return (float)(Mth.atan2(diff.z, diff.x) * 180.0F / (float)Math.PI) - 90.0F;
   }

   private static float pitchToFace(Vec3 from, Vec3 to) {
      Vec3 diff = to.subtract(from);
      double horizontal = Math.sqrt(diff.x * diff.x + diff.z * diff.z);
      return (float)(-(Mth.atan2(diff.y, horizontal) * 180.0F / (float)Math.PI));
   }

   private static final class Sequence {
      private final ServerLevel level;
      private final Vec3 origin;
      private final float yRot;
      private final float xRot;
      private final List<UUID> targets;
      private final String suspensionToken;
      private final boolean riftLinkage;
      private final Set<UUID> knownUuids = new HashSet<>();
      private final Set<UUID> suspendedUuids = new HashSet<>();
      private final Set<UUID> pendingExecutions = new LinkedHashSet<>();
      private int index;
      private int age;
      private int strikes;
      private int fxHandle = -1;
      private boolean sheathing;
      private int sheatheTicksRemaining;

      private Sequence(
         ServerLevel level, Vec3 origin, float yRot, float xRot,
         List<UUID> targets, String suspensionToken, boolean riftLinkage
      ) {
         this.level = level;
         this.origin = origin;
         this.yRot = yRot;
         this.xRot = xRot;
         this.targets = targets;
         this.suspensionToken = suspensionToken;
         this.riftLinkage = riftLinkage;
      }
   }
}
