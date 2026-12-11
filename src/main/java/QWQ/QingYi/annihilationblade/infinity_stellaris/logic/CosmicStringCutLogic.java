package QWQ.QingYi.annihilationblade.infinity_stellaris.logic;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.TerminusLogic;
import QWQ.QingYi.annihilationblade.common.EntitySuspensionManager;
import QWQ.QingYi.annihilationblade.common.ServerTickScheduler;
import QWQ.QingYi.annihilationblade.common.SlashBladeTargeting;
import QWQ.QingYi.annihilationblade.common.SpecialEffectSupport;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.infinity_stellaris.InfinityStellarisDefinitions;
import QWQ.QingYi.annihilationblade.registry.ModSpecialEffects;
import QWQ.QingYi.annihilationblade.render.FxEvents;
import QWQ.QingYi.annihilationblade.render.FxTypes;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.infinity_stellaris.pattern.StringCutPattern;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.event.SlashBladeEvent.DoSlashEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * SE 2 · 宇宙弦切（Cosmic String Cut）服务端权威逻辑。
 * <p>
 * <ul>
 *   <li>收敛为中远程高张力二拍拨弦（常态 32 格 / Shift 64 格，最多锁定 10 个目标），告别 128 格一刀清图架空其他技能；</li>
 *   <li>第一拍通过 {@link EntitySuspensionManager} 按独立 {@code castToken} 束缚目标 9 tick，第二拍释放束缚并结算高额弦切伤害 + 叠加 1 层熵增印记；</li>
 *   <li>彻底拆除旧版 1875 发包粒子晶格与 36 雷电实体联动，支持独立拆装至任意未破损/未封印拔刀剑。</li>
 * </ul>
 */
@EventBusSubscriber(modid = "annihilationblade")
public final class CosmicStringCutLogic {
   private static final AtomicLong CAST_SEQUENCE = new AtomicLong(1L);
   private static final Map<UUID, Long> LAST_TRIGGER_TICK = new HashMap<>();
   private static final Map<UUID, Long> COOLDOWNS = new HashMap<>();
   private static final Map<UUID, Set<PendingCast>> ACTIVE_CASTS = new HashMap<>();
   private static final Set<UUID> INTERNAL_DAMAGE = new HashSet<>();

   private CosmicStringCutLogic() {
   }

   public static boolean isInternalDamage(LivingEntity target) {
      return target != null && INTERNAL_DAMAGE.contains(target.getUUID());
   }

   public static void clearPlayer(Player player) {
      if (player == null) {
         return;
      }
      UUID playerId = player.getUUID();
      LAST_TRIGGER_TICK.remove(playerId);
      COOLDOWNS.remove(playerId);
      releaseActiveCasts(player.getServer(), playerId);
   }

   public static void clearAll() {
      LAST_TRIGGER_TICK.clear();
      COOLDOWNS.clear();
      ACTIVE_CASTS.clear();
      INTERNAL_DAMAGE.clear();
   }

   @SubscribeEvent
   public static void onDoingSlash(DoSlashEvent event) {
      if (!(event.getUser() instanceof ServerPlayer player) || player.level().isClientSide) {
         return;
      }

      ModConfig.CosmicStringCutConfig config = ModConfig.COMMON.infinityStellaris.cosmicStringCut;
      if (!config.enabled.getValue()) {
         return;
      }

      ISlashBladeState state = event.getSlashBladeState();
      if (state == null || state.isBroken() || state.isSealed()
            || !state.hasSpecialEffect(ModSpecialEffects.COSMIC_STRING_CUT.getId())) {
         return;
      }

      ServerLevel level = player.serverLevel();
      long gameTime = level.getGameTime();
      UUID playerId = player.getUUID();
      if (LAST_TRIGGER_TICK.getOrDefault(playerId, Long.MIN_VALUE) == gameTime) {
         return;
      }

      boolean shiftExtended = player.isShiftKeyDown();
      double range = shiftExtended ? config.shiftRange.getValue() : config.range.getValue();
      int maxTargets = Math.max(1, config.maxTargets.getValue());
      List<LivingEntity> targets = selectTargets(level, player, range, maxTargets);
      if (targets.isEmpty()) {
         return;
      }

      if (!SpecialEffectSupport.tryStartCooldown(COOLDOWNS, player, gameTime, Math.max(0, config.cooldownTicks.getValue()))) {
         return;
      }
      LAST_TRIGGER_TICK.put(playerId, gameTime);

      int bindTicks = Math.max(2, config.bindTicks.getValue());
      int entropyMarks = Math.max(0, config.entropyMarksApplied.getValue());
      float visualScale = Math.max(0.35F, config.visualScale.getValue().floatValue());
      float basePanel = Math.max(10.0F, state.getBaseAttackModifier() > 0.0F ? state.getBaseAttackModifier() : InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER);
      long seq = CAST_SEQUENCE.getAndIncrement();
      String castToken = "cosmic_string_cut:" + playerId + ":" + seq;
      long seed = (seq * 0x9E3779B97F4A7C15L) ^ (gameTime * 0xBF58476D1CE4E5B9L) ^ ((long)player.getId() << 32);

      Vec3 origin = SpecialEffectSupport.centerOf(player);
      Vec3 lookDir = player.getLookAngle();
      if (lookDir.lengthSqr() < 1.0E-6) {
         lookDir = new Vec3(0.0, 0.0, 1.0);
      } else {
         lookDir = lookDir.normalize();
      }
      float rollDeg = event.getRoll();

      // 首拍电影级距离衰减音效：低沉次声时空撕裂 + 极高频高张力弦鸣（音量严格 <= 1.35F）
      level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.10F, 0.52F);
      level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 1.25F, 1.38F);
      level.playSound(null, origin.x, origin.y, origin.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.15F, 1.92F);

      int count = targets.size();
      List<UUID> targetIds = new ArrayList<>(count);
      int[] entityIdArray = new int[count];
      int[] bindMetaArray = new int[count];
      for (int i = 0; i < count; i++) {
         LivingEntity target = targets.get(i);
         EntitySuspensionManager.acquire(target, castToken, true, true);
         target.setDeltaMovement(Vec3.ZERO);
         target.hasImpulse = true;
         targetIds.add(target.getUUID());
         entityIdArray[i] = target.getId();
         bindMetaArray[i] = StringCutPattern.packTargetBindMeta(
            target.getBbWidth(),
            target.getBbHeight(),
            TerminusLogic.preservesDeathSequence(target)
         );
      }

      // Step 4.3 + 4.4：首拍广播 FxTypes.STELLARIS_STRING_CUT (22) BIND_START，客户端立刻撕开贯穿天地极细宇宙弦、
      // 景深比例无畸变双像、Kaiser-Stebbins 断层与尺度 2 强反色裂缝，并对冻结目标执行静默 3D 活体网格预抓拍
      int bindIntParam = StringCutPattern.packIntParam(bindTicks, rollDeg, StringCutPattern.KIND_BIND_START, shiftExtended);
      FxEvents.send(
         level,
         new FxEventPacket(
            FxTypes.STELLARIS_STRING_CUT,
            origin,
            lookDir,
            (float)range,
            visualScale,
            bindIntParam,
            seed,
            player.getId(),
            entityIdArray,
            bindMetaArray
         )
      );

      Vec3 primaryTargetPos = targets.get(0).position();
      boolean gammaLinked = GammaThunderburstLogic.isGammaThunderburstActive(state);
      PendingCast cast = new PendingCast(
         castToken, targetIds, entityIdArray, origin, lookDir, primaryTargetPos, rollDeg,
         (float)range, visualScale, bindTicks, shiftExtended, gammaLinked, seed
      );
      ACTIVE_CASTS.computeIfAbsent(playerId, ignored -> new HashSet<>()).add(cast);

      ServerTickScheduler.schedule(bindTicks, () -> detonateCast(level, player, cast, basePanel, entropyMarks));
   }

   private static void detonateCast(ServerLevel level, ServerPlayer player, PendingCast cast, float basePanel, int entropyMarks) {
      UUID playerId = player.getUUID();
      Set<PendingCast> playerCasts = ACTIVE_CASTS.get(playerId);
      if (playerCasts == null || !playerCasts.remove(cast)) {
         // 已被离线/跨维/停服提前释放
         return;
      }
      if (playerCasts.isEmpty()) {
         ACTIVE_CASTS.remove(playerId);
      }

      boolean canResolveDamage = player.isAlive() && !player.isRemoved() && player.level() == level;
      // 使用 indirectMagic 而非 playerAttack，避免 64 格外弦切误触发裂界/其他近战直接攻击 SE
      DamageSource damageSource = canResolveDamage ? level.damageSources().indirectMagic(player, player) : null;
      boolean playedImpactSound = false;

      int count = cast.targetIds.size();
      int[] detonateMeta = new int[count];
      LivingEntity bestSurvivor = null;
      Vec3 fallbackStrikePos = null;

      for (int i = 0; i < count; i++) {
         UUID targetId = cast.targetIds.get(i);
         LivingEntity target = SpecialEffectSupport.findLivingEntity(level, targetId);
         EntitySuspensionManager.release(targetId, target, cast.token);

         if (!canResolveDamage || target == null || !target.isAlive() || !SlashBladeTargeting.canAttack(player, target)) {
            continue;
         }
         if (fallbackStrikePos == null) {
            fallbackStrikePos = target.position();
         }

         if (!playedImpactSound) {
            Vec3 soundPos = SpecialEffectSupport.centerOf(target);
            // 次拍拓扑重连崩断距离衰减音效：极高频现实脆断 + 低沉时空坍缩次声 + 晶簇裂响（音量 <= 1.45F）
            level.playSound(null, soundPos.x, soundPos.y, soundPos.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.38F, 1.82F);
            level.playSound(null, soundPos.x, soundPos.y, soundPos.z, SoundEvents.TRIDENT_THUNDER, SoundSource.PLAYERS, 0.42F, 0.62F);
            level.playSound(null, soundPos.x, soundPos.y, soundPos.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.20F, 1.70F);
            playedImpactSound = true;
         }

         boolean preserveDeath = TerminusLogic.preservesDeathSequence(target);
         float damage = basePanel * 1.5F + target.getMaxHealth() * 0.15F;
         target.invulnerableTime = 0;
         INTERNAL_DAMAGE.add(targetId);
         try {
            target.hurt(damageSource, damage);
         } finally {
            INTERNAL_DAMAGE.remove(targetId);
         }

         boolean killed = !target.isAlive() || target.isRemoved();
         detonateMeta[i] = StringCutPattern.packTargetDetonateMeta(true, killed, preserveDeath);

         if (killed && !target.isRemoved() && !preserveDeath) {
            // 延迟 1 tick 静默清除非 Boss 红尸，既完整保留原版 die() 战利品/经验结算及 SE 1 叠加同演窗口，又消除 20 tick 红尸侧翻穿模
            LivingEntity deadRef = target;
            ServerTickScheduler.schedule(1, () -> {
               if (!deadRef.isRemoved() && !deadRef.isAlive()) {
                  deadRef.discard();
               }
            });
         } else if (target.isAlive()) {
            if (bestSurvivor == null || target.getHealth() > bestSurvivor.getHealth()) {
               bestSurvivor = target;
            }
            if (entropyMarks > 0) {
               EntropyDissolutionLogic.applyMarks(level, player, target, entropyMarks);
            }
         }
      }

      // 次拍统一广播 1 次 DETONATE_SYNC（复合同 seed 精准锚定客户端崩断拍点并回传各目标命中/击杀标志，供 Step 4.3/4.4 共用）
      int detonateIntParam = StringCutPattern.packIntParam(cast.bindTicks, cast.rollDeg, StringCutPattern.KIND_DETONATE_SYNC, cast.shiftExtended);
      FxEvents.send(
         level,
         new FxEventPacket(
            FxTypes.STELLARIS_STRING_CUT,
            cast.origin,
            cast.lookDir,
            cast.range,
            cast.visualScale,
            detonateIntParam,
            cast.seed,
            player.getId(),
            cast.entityIds,
            detonateMeta
         )
      );

      // 弦切收尾联动「伽马霆爆」：以挥刀起手快照的 gammaLinked 为准，即使束缚期切走主手刀也稳定降下 1 束完整天基轨道炮
      if (canResolveDamage && cast.gammaLinked) {
         Vec3 linkedPos = bestSurvivor != null
            ? bestSurvivor.position()
            : (fallbackStrikePos != null ? fallbackStrikePos : cast.primaryTargetPos);
         if (linkedPos != null) {
            GammaThunderburstLogic.triggerLinkedStrikeAfterStringCut(level, player, linkedPos, basePanel);
         }
      }
   }

   private static List<LivingEntity> selectTargets(ServerLevel level, ServerPlayer player, double range, int maxTargets) {
      return SpecialEffectSupport.forwardWeightedTargets(level, player, range, maxTargets);
   }

   private static void releaseActiveCasts(MinecraftServer server, UUID playerId) {
      Set<PendingCast> casts = ACTIVE_CASTS.remove(playerId);
      if (casts == null || casts.isEmpty()) {
         return;
      }
      for (PendingCast cast : casts) {
         for (UUID targetId : cast.targetIds) {
            LivingEntity resolved = resolveLiving(server, targetId);
            EntitySuspensionManager.release(targetId, resolved, cast.token);
         }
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

   private record PendingCast(
      String token,
      List<UUID> targetIds,
      int[] entityIds,
      Vec3 origin,
      Vec3 lookDir,
      Vec3 primaryTargetPos,
      float rollDeg,
      float range,
      float visualScale,
      int bindTicks,
      boolean shiftExtended,
      boolean gammaLinked,
      long seed
   ) {
   }
}
