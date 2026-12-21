package QWQ.QingYi.annihilationbladeex.infinity_stellaris.logic;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.TerminusLogic;
import QWQ.QingYi.annihilationbladeex.common.ServerTickScheduler;
import QWQ.QingYi.annihilationbladeex.common.SlashBladeStateSupport;
import QWQ.QingYi.annihilationbladeex.common.SlashBladeTargeting;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationbladeex.registry.ModSpecialEffects;
import QWQ.QingYi.annihilationbladeex.render.FxEvents;
import QWQ.QingYi.annihilationbladeex.render.FxTypes;
import QWQ.QingYi.annihilationbladeex.render.network.FxEventPacket;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * SE 1 · 熵增蚀解（Entropy Dissolution）与安全热寂处决核心逻辑。
 * <p>
 * <ul>
 *   <li>完整支持 SE 独立拆装（读取 {@code ISlashBladeState.hasSpecialEffect} 且校验未破损/未封印）；</li>
 *   <li>作为无尽星空整套战斗闭环的终结核心，对外暴露 {@link #applyMarks} 供弦切、伽马、曲率与 SA 统一叠熵；</li>
 *   <li>{@link #executeFinal} 纳入与 {@link TerminusLogic} 同级的 Boss 死亡序列保护（豁免 {@code Player}、{@code EnderDragon} 与 {@code forge:bosses}），
 *       补齐 {@code setLastHurtByPlayer}、杀敌计数兜底，并让 {@code entropy_blacklist_ticks} 真实生效；</li>
 *   <li>保留 {@code executeFinal(LivingEntity, Player)} 方法签名，魔龙夜陨调用时自动获益于 Boss 保护且零回归。</li>
 * </ul>
 */
@EventBusSubscriber(modid = "annihilationbladeex")
public final class EntropyDissolutionLogic {
   private static final float EXECUTION_DAMAGE = 1.0E9F;
   /** 同一玩家同一 tick 内最多播放的主热寂音效次数（防止群杀 / SA 134t 集体处决爆音）。 */
   private static final int MAX_HEAT_DEATH_SOUNDS_PER_TICK = 2;
   private static final Map<UUID, Map<UUID, Integer>> MARKS = new HashMap<>();
   private static final Map<UUID, Long> BLACKLISTED_UNTIL = new HashMap<>();
   private static final Set<UUID> INTERNAL_EXECUTION = new HashSet<>();
   private static long lastThrottleGameTime = Long.MIN_VALUE;
   private static final Set<UUID> HEAT_DEATH_FX_SENT_THIS_TICK = new HashSet<>();
   private static final Map<UUID, Integer> KILL_FX_COUNT_THIS_TICK = new HashMap<>();
   private static final Map<UUID, Integer> SOUND_COUNT_THIS_TICK = new HashMap<>();

   private EntropyDissolutionLogic() {
   }

   @SubscribeEvent(priority = EventPriority.HIGH)
   public static void onHurt(LivingIncomingDamageEvent event) {
      LivingEntity target = event.getEntity();
      if (event.isCanceled()
            || target.level().isClientSide
            || isInternalExecution(target)
            || TerminusLogic.isExecuting()
            || CosmicStringCutLogic.isInternalDamage(target)
            || GammaThunderburstLogic.isInternalDamage(target)
            || CurvatureRuptureLogic.isInternalDamage(target)
            || VacuumDecayCollapseLogic.isInternalDamage(target)) {
         return;
      }

      ModConfig.EntropyDissolutionConfig config = ModConfig.COMMON.infinityStellaris.entropyDissolution;
      if (!config.enabled.getValue()) {
         return;
      }

      long gameTime = target.level().getGameTime();
      purgeBlacklist(gameTime);
      if (isBlacklisted(target, gameTime)) {
         return;
      }

      Entity source = event.getSource().getEntity();
      Entity directSource = event.getSource().getDirectEntity();
      if (!(source instanceof Player player)) {
         return;
      }
      if (InfinityStellarisItemSupport.resolveAttackSpecialEffect(
            player, event.getSource(), directSource, ModSpecialEffects.ENTROPY_DISSOLUTION.getId()).isEmpty()) {
         return;
      }
      if (!SlashBladeTargeting.canAttack(player, target)) {
         return;
      }

      // 修复低血量反治疗边界：仅在目标当前血量高于 1.0F 时才做百分比削减，防止 < 1.0F 被抬回 1.0F
      double percent = config.entropyPercent.getValue();
      float entropyDamage = (float) (target.getMaxHealth() * percent);
      float currentHealth = target.getHealth();
      if (entropyDamage > 0.0F && currentHealth > 1.0F) {
         target.setHealth(Math.max(1.0F, currentHealth - entropyDamage));
      }

      if (target.level() instanceof ServerLevel level) {
         applyMarksInternal(level, player, target, 1, false, true);
         // 若在 HIGH 优先级已触发热寂终结杀死目标（含保留死亡序列的 Boss），必须取消外层受击事件防止原版 actuallyHurt 二次调用 die
         if (!target.isAlive() || target.isRemoved()) {
            event.setCanceled(true);
         }
      }
   }

   /**
    * 统一叠熵入口：供宇宙弦切(+1)、伽马霆爆(+2)、曲率坍缩(+2)等 SE 联动调用。
    * 严格遵守 SE 独立拆装规范：仅当持刀者当前主/副手挂载有效 {@code entropy_dissolution} SE 时才叠加印记并触发热寂归零。
    *
    * @return 叠加后的当前层数（触发热寂归零或未挂载 SE 时返回 0）
    */
   public static int applyMarks(ServerLevel level, Player player, LivingEntity target, int delta) {
      return applyMarksInternal(level, player, target, delta, true, true);
   }

   /**
    * 延迟终结叠熵入口：供 SA「真空衰变·坍缩」七星齐射阶段调用。
    * 仅累加至满层前 1 层并输出反馈，不提前处决目标，把全场集体热寂晶化爆碎完整留给第 122 tick 终幕。
    */
   public static int applyMarksDeferred(ServerLevel level, Player player, LivingEntity target, int delta) {
      return applyMarksInternal(level, player, target, delta, false, false);
   }

   private static int applyMarksInternal(
      ServerLevel level, Player player, LivingEntity target, int delta, boolean requireSe, boolean allowExecution
   ) {
      if (level == null || player == null || target == null || delta <= 0) {
         return 0;
      }
      ModConfig.EntropyDissolutionConfig config = ModConfig.COMMON.infinityStellaris.entropyDissolution;
      if (!config.enabled.getValue() || !target.isAlive() || !SlashBladeTargeting.canAttack(player, target)) {
         return 0;
      }
      if (requireSe && !InfinityStellarisItemSupport.isHoldingActiveSpecialEffect(player, ModSpecialEffects.ENTROPY_DISSOLUTION.getId())) {
         return 0;
      }
      long gameTime = level.getGameTime();
      purgeBlacklist(gameTime);
      if (isBlacklisted(target, gameTime)) {
         return 0;
      }

      int required = Math.max(1, config.entropyMarks.getValue());
      int marks = addMarks(player, target, delta);
      if (allowExecution && marks >= required) {
         clearMark(player, target);
         executeFinal(target, player, true);
         return 0;
      }
      if (!allowExecution && marks >= required) {
         marks = Math.max(1, required - 1);
         setMarks(player, target, marks);
      }
      sendEntropyStackEvent(level, player, target, marks, required, config.visualScale.getValue().floatValue());
      return marks;
   }

   private static void sendEntropyStackEvent(
      ServerLevel level,
      Player attacker,
      LivingEntity target,
      int marks,
      int required,
      float visualScale
   ) {
      Vec3 targetCenter = target.position().add(0.0, target.getBbHeight() * 0.55, 0.0);
      Vec3 bladeOrigin = attacker.getEyePosition()
         .add(attacker.getLookAngle().scale(0.9))
         .subtract(0.0, 0.26, 0.0);
      int packedMarks = (Math.min(255, Math.max(1, marks)) & 0xFF) | ((Math.min(255, Math.max(1, required)) & 0xFF) << 8);
      long seed = ((long)target.getId() << 32) ^ (level.getGameTime() * 0x9E3779B97F4A7C15L);
      FxEvents.send(
         level,
         new FxEventPacket(
            FxTypes.STELLARIS_ENTROPY_STACK,
            bladeOrigin,
            targetCenter,
            Math.max(0.42F, target.getBbWidth()),
            Math.max(0.35F, visualScale),
            packedMarks,
            seed,
            attacker.getId(),
            new int[]{target.getId()},
            new int[]{Math.max(40, Math.round(target.getBbHeight() * 100.0F))}
         )
      );
   }

   public static int getMarks(Player player, LivingEntity target) {
      if (player == null || target == null) {
         return 0;
      }
      Map<UUID, Integer> playerMarks = MARKS.get(player.getUUID());
      return playerMarks == null ? 0 : playerMarks.getOrDefault(target.getUUID(), 0);
   }

   /** 兼容辅助方法：严格判断是否为无尽星空主手直接攻击或拔刀剑实体攻击。 */
   public static boolean isInfinityDamage(Player player, DamageSource source, Entity directSource) {
      return InfinityStellarisItemSupport.isDirectInfinityAttack(player, source)
         || InfinityStellarisItemSupport.isInfinitySlashEntityAttack(player, directSource);
   }

   public static boolean isInternalExecution(LivingEntity target) {
      return target != null && INTERNAL_EXECUTION.contains(target.getUUID());
   }

   public static boolean isBlacklisted(LivingEntity target) {
      return target != null && isBlacklisted(target, target.level().getGameTime());
   }

   private static boolean isBlacklisted(LivingEntity target, long gameTime) {
      Long expiry = BLACKLISTED_UNTIL.get(target.getUUID());
      return expiry != null && expiry > gameTime;
   }

   /**
    * 外部兼容入口（供魔龙夜陨等跨刀模块复用 Boss 死亡序列保护与安全斩杀，不串台播放无尽星空专属热寂视效）。
    */
   public static void executeFinal(LivingEntity target, Player attacker) {
      executeFinal(target, attacker, false);
   }

   /**
    * 安全热寂终结处决。
    * <ul>
    *   <li>对 {@code Player}、{@code EnderDragon} 及 {@code forge:bosses} 完整保留原生 {@code tickDeath} 死亡序列
    *       不设 {@code NoAi}、不强制 {@code discard}，确保龙蛋、经验与末地传送门 100% 正常结算；</li>
    *   <li>强制死亡前补齐 {@code setLastHurtByPlayer(attacker)} 保留玩家击杀战利品与经验；</li>
    *   <li>兜底保障拔刀剑杀敌数递增；</li>
    *   <li>仅当 {@code playHeatDeathFx = true} 时触发无尽星空冰青热寂音效与视觉占位/事件，彻底隔离魔龙夜陨跨刀调用。</li>
    * </ul>
    */
   public static void executeFinal(LivingEntity target, Player attacker, boolean playHeatDeathFx) {
      if (target == null || attacker == null || target.level().isClientSide) {
         return;
      }
      if (!SlashBladeTargeting.canAttack(attacker, target) || isInternalExecution(target)) {
         return;
      }

      long gameTime = target.level().getGameTime();
      purgeBlacklist(gameTime);
      if (isBlacklisted(target, gameTime)) {
         return;
      }

      boolean preserveDeath = TerminusLogic.preservesDeathSequence(target);
      ItemStack scoringBlade = findScoringBlade(attacker);
      int killCountBefore = getKillCount(scoringBlade);

      if (playHeatDeathFx && target.level() instanceof ServerLevel level) {
         sendHeatDeathEventAndAudio(level, attacker, target, preserveDeath);
      }

      UUID targetId = target.getUUID();
      INTERNAL_EXECUTION.add(targetId);
      try {
         target.invulnerableTime = 0;
         DamageSource source = target.level().damageSources().playerAttack(attacker);
         target.hurt(source, EXECUTION_DAMAGE);
         if (target.isAlive()) {
            target.invulnerableTime = 0;
            // 兜底死亡前必须补齐玩家击杀归属，避免被免疫 hurt 的目标丢失经验与 killed_by_player 战利品
            target.setLastHurtByPlayer(attacker);
            target.setHealth(0.0F);
            target.die(source);
         }

         if (!preserveDeath) {
            if (target.isAlive()) {
               // 仅针对锁血/防死常规非 Boss 实体做硬移除兜底
               eraseNonBossTarget(target);
               ServerTickScheduler.schedule(1, () -> {
                  if (!target.isRemoved() && !TerminusLogic.preservesDeathSequence(target)) {
                     eraseNonBossTarget(target);
                  }
               });
            } else if (!target.isRemoved()) {
               target.discard();
            }
            blacklist(target);
         }

         if (!target.isAlive() || target.isRemoved()) {
            ensureKillCountIncremented(scoringBlade, killCountBefore);
         }
      } finally {
         INTERNAL_EXECUTION.remove(targetId);
      }
   }

   public static void clearPlayer(UUID playerId) {
      if (playerId != null) {
         MARKS.remove(playerId);
      }
   }

   public static void clearAll() {
      MARKS.clear();
      BLACKLISTED_UNTIL.clear();
      INTERNAL_EXECUTION.clear();
      lastThrottleGameTime = Long.MIN_VALUE;
      HEAT_DEATH_FX_SENT_THIS_TICK.clear();
      KILL_FX_COUNT_THIS_TICK.clear();
      SOUND_COUNT_THIS_TICK.clear();
   }

   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onLivingDeath(LivingDeathEvent event) {
      LivingEntity target = event.getEntity();
      if (target.level().isClientSide) {
         return;
      }
      UUID targetId = target.getUUID();
      if (!event.isCanceled()) {
         removeTargetFromAllMarks(targetId);
      }
      if (event.isCanceled()
            || isInternalExecution(target)
            || TerminusLogic.isExecuting()
            || VacuumDecayCollapseLogic.isInternalDamage(target)) {
         return;
      }

      ModConfig.EntropyDissolutionConfig config = ModConfig.COMMON.infinityStellaris.entropyDissolution;
      if (!config.enabled.getValue() || !config.triggerFxOnKill.getValue()) {
         return;
      }
      if (!(target.level() instanceof ServerLevel level)) {
         return;
      }

      DamageSource source = event.getSource();
      Entity attackerEntity = source != null ? source.getEntity() : null;
      if (!(attackerEntity instanceof Player player)) {
         return;
      }
      if (!canTriggerKillFinale(player, target)) {
         return;
      }

      boolean isInternalSeSkill = CosmicStringCutLogic.isInternalDamage(target)
         || GammaThunderburstLogic.isInternalDamage(target)
         || CurvatureRuptureLogic.isInternalDamage(target);
      // 只要持有效挂载 entropy_dissolution SE 的拔刀剑（含无尽星空本体及移植刀）击杀目标，均以「热寂归零」终幕收尾
      if (!InfinityStellarisItemSupport.isSlashAttackWithActiveSe(
            player, source, source.getDirectEntity(), ModSpecialEffects.ENTROPY_DISSOLUTION.getId(), isInternalSeSkill)) {
         return;
      }

      long gameTime = level.getGameTime();
      resetTickThrottlesIfNeeded(gameTime);
      if (HEAT_DEATH_FX_SENT_THIS_TICK.contains(targetId)) {
         return;
      }
      int maxPerTick = Math.max(1, config.maxKillHeatDeathPerTick.getValue());
      int sentForPlayer = KILL_FX_COUNT_THIS_TICK.getOrDefault(player.getUUID(), 0);
      if (sentForPlayer >= maxPerTick) {
         return;
      }
      KILL_FX_COUNT_THIS_TICK.put(player.getUUID(), sentForPlayer + 1);

      boolean preserveDeath = TerminusLogic.preservesDeathSequence(target);
      sendHeatDeathEventAndAudio(level, player, target, preserveDeath);

      // 非 Boss 常规击杀延迟 1 tick 移除尸体：保证原版 die 完整结算掉落物、经验与任务统计，同时消除 20 tick 红尸侧翻穿模
      if (!preserveDeath) {
         ServerTickScheduler.schedule(1, () -> {
            if (!target.isAlive() && !target.isRemoved() && !TerminusLogic.preservesDeathSequence(target)) {
               target.discard();
            }
         });
      }
   }

   @SubscribeEvent
   public static void onEntityLeaveLevel(EntityLeaveLevelEvent event) {
      if (!event.getLevel().isClientSide && event.getEntity() instanceof LivingEntity living) {
         removeTargetFromAllMarks(living.getUUID());
      }
   }

   @SubscribeEvent
   public static void onServerStopping(ServerStoppingEvent event) {
      clearAll();
   }

   /**
    * 死亡事件专属击杀演播目标校验：
    * 注意在 {@link LivingDeathEvent} 触发时目标生命值已归零，{@code target.isAlive} 恒为 {@code false}
    * 因此绝不可复用要求存活的 {@link SlashBladeTargeting#canAttack}，改为校验非自杀、未移除、非友军且非普通盔甲架。
    */
   private static boolean canTriggerKillFinale(Player player, LivingEntity target) {
      if (player == null || target == null || player == target || target.isRemoved() || player.isAlliedTo(target)) {
         return false;
      }
      if (target instanceof ArmorStand stand && !stand.isMarker()) {
         return false;
      }
      return true;
   }

   private static void removeTargetFromAllMarks(UUID targetId) {
      if (MARKS.isEmpty()) {
         return;
      }
      Iterator<Map.Entry<UUID, Map<UUID, Integer>>> it = MARKS.entrySet().iterator();
      while (it.hasNext()) {
         Map<UUID, Integer> playerMarks = it.next().getValue();
         playerMarks.remove(targetId);
         if (playerMarks.isEmpty()) {
            it.remove();
         }
      }
   }

   private static int addMarks(Player player, LivingEntity target, int delta) {
      Map<UUID, Integer> playerMarks = MARKS.computeIfAbsent(player.getUUID(), ignored -> new HashMap<>());
      int marks = playerMarks.getOrDefault(target.getUUID(), 0) + delta;
      playerMarks.put(target.getUUID(), marks);
      return marks;
   }

   private static void setMarks(Player player, LivingEntity target, int marks) {
      Map<UUID, Integer> playerMarks = MARKS.computeIfAbsent(player.getUUID(), ignored -> new HashMap<>());
      playerMarks.put(target.getUUID(), marks);
   }

   private static void clearMark(Player player, LivingEntity target) {
      Map<UUID, Integer> playerMarks = MARKS.get(player.getUUID());
      if (playerMarks != null) {
         playerMarks.remove(target.getUUID());
         if (playerMarks.isEmpty()) {
            MARKS.remove(player.getUUID());
         }
      }
   }

   private static void disableNonBossTarget(LivingEntity target) {
      target.stopRiding();
      target.ejectPassengers();
      target.setDeltaMovement(Vec3.ZERO);
      target.hasImpulse = true;
      if (target instanceof Mob mob) {
         mob.setTarget(null);
         mob.getNavigation().stop();
         mob.setNoAi(true);
      }
   }

   private static void eraseNonBossTarget(LivingEntity target) {
      if (TerminusLogic.preservesDeathSequence(target)) {
         return;
      }
      disableNonBossTarget(target);
      target.remove(Entity.RemovalReason.KILLED);
      target.discard();
   }

   private static void blacklist(LivingEntity target) {
      int duration = ModConfig.COMMON.infinityStellaris.entropyDissolution.entropyBlacklistTicks.getValue();
      if (duration <= 0) {
         return;
      }
      long expiry = target.level().getGameTime() + duration;
      BLACKLISTED_UNTIL.put(target.getUUID(), expiry);
   }

   private static void purgeBlacklist(long gameTime) {
      if (BLACKLISTED_UNTIL.isEmpty()) {
         return;
      }
      BLACKLISTED_UNTIL.entrySet().removeIf(entry -> entry.getValue() <= gameTime);
   }

   private static ItemStack findScoringBlade(Player attacker) {
      ItemStack main = attacker.getMainHandItem();
      if (SlashBladeStateSupport.isSlashBlade(main)) {
         return main;
      }
      ItemStack off = attacker.getOffhandItem();
      if (SlashBladeStateSupport.isSlashBlade(off)) {
         return off;
      }
      ItemStack anyBlade = ItemStack.EMPTY;
      for (ItemStack stack : attacker.getInventory().items) {
         if (InfinityStellarisItemSupport.isInfinityStellaris(stack)) {
            return stack;
         }
         if (anyBlade.isEmpty() && SlashBladeStateSupport.isSlashBlade(stack)) {
            anyBlade = stack;
         }
      }
      return anyBlade.isEmpty() ? main : anyBlade;
   }

   private static int getKillCount(ItemStack blade) {
      return SlashBladeStateSupport.isSlashBlade(blade) ? SlashBladeStateSupport.killCount(blade) : -1;
   }

   private static void ensureKillCountIncremented(ItemStack blade, int killCountBefore) {
      if (killCountBefore >= 0) {
         SlashBladeStateSupport.state(blade).ifPresent(state -> {
            if (state.getKillCount() == killCountBefore) {
               state.setKillCount(killCountBefore + 1);
            }
         });
      }
   }

   private static void resetTickThrottlesIfNeeded(long gameTime) {
      if (lastThrottleGameTime != gameTime) {
         lastThrottleGameTime = gameTime;
         HEAT_DEATH_FX_SENT_THIS_TICK.clear();
         KILL_FX_COUNT_THIS_TICK.clear();
         SOUND_COUNT_THIS_TICK.clear();
      }
   }

   /**
    * 先广播 {@code FxTypes.STELLARIS_HEAT_DEATH (21)} 网络事件再执行处决，并播放三层距离衰减音效。
    * <p>
    * <ul>
    *   <li>内置同 tick 目标去重与玩家级音效节流（同 tick 最多 2 声主音效），防止满层处决双发与群体/SA 清算炸耳；</li>
    *   <li>{@code t = 0}：高频晶体骤停冻结 + 次声抽空（音量严格 {@code <= 1.35F}，绝不使用 10000 音量）；</li>
    *   <li>{@code t = 6}：经 {@link ServerTickScheduler} 精准卡点心脏 4/8 芒衍射星芒与视界薄盘爆裂，奏响晶钟爆碎与冰冷星尘余响。</li>
    * </ul>
    */
   private static void sendHeatDeathEventAndAudio(ServerLevel level, Player attacker, LivingEntity target, boolean preserveDeath) {
      long gameTime = level.getGameTime();
      resetTickThrottlesIfNeeded(gameTime);
      if (!HEAT_DEATH_FX_SENT_THIS_TICK.add(target.getUUID())) {
         return;
      }

      ModConfig.EntropyDissolutionConfig config = ModConfig.COMMON.infinityStellaris.entropyDissolution;
      Vec3 feet = target.position();
      Vec3 heart = feet.add(0.0, target.getBbHeight() * 0.55, 0.0);
      float width = Math.max(0.45F, target.getBbWidth());
      float height = Math.max(0.55F, target.getBbHeight());
      float visualScale = Math.max(0.35F, config.visualScale.getValue().floatValue());
      int requiredMarks = Math.max(1, config.entropyMarks.getValue());

      int heightCm = Math.max(40, Math.min(0xFFFF, Math.round(height * 100.0F)));
      float wrappedYaw = ((target.yBodyRot % 360.0F) + 360.0F) % 360.0F;
      int yawBits = Math.max(0, Math.min(3599, Math.round(wrappedYaw * 10.0F)));
      int packedParam = (heightCm & 0xFFFF) | ((yawBits & 0x7FFF) << 16) | (preserveDeath ? (1 << 31) : 0);
      long seed = ((long)target.getId() << 32) ^ (gameTime * 0x9E3779B97F4A7C15L) ^ 0x4EA7D3A7L;

      FxEvents.send(
         level,
         new FxEventPacket(
            FxTypes.STELLARIS_HEAT_DEATH,
            feet,
            heart,
            width,
            visualScale,
            packedParam,
            seed,
            attacker.getId(),
            new int[]{target.getId()},
            new int[]{requiredMarks}
         )
      );

      // 玩家级同 tick 音效节流（防止群杀或 SA 134t 批量处决时音效叠加炸耳）
      UUID attackerId = attacker.getUUID();
      int soundsPlayed = SOUND_COUNT_THIS_TICK.getOrDefault(attackerId, 0);
      if (soundsPlayed >= MAX_HEAT_DEATH_SOUNDS_PER_TICK) {
         return;
      }
      SOUND_COUNT_THIS_TICK.put(attackerId, soundsPlayed + 1);
      float volScale = soundsPlayed == 0 ? 1.0F : 0.65F;

      // 第一/二层（t = 0）：高频晶体骤停冻结 + 次声空间抽空
      level.playSound(null, heart.x, heart.y, heart.z, SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS, 1.10F * volScale, 1.85F);
      level.playSound(null, heart.x, heart.y, heart.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.55F * volScale, 1.95F);
      level.playSound(null, heart.x, heart.y, heart.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.30F * volScale, 0.46F);

      // 第三层（t = 6）：精准卡点心脏爆裂的晶钟碎裂与冰冷星尘余响（按固定坐标播音，不依赖已移除目标）
      double hx = heart.x;
      double hy = heart.y;
      double hz = heart.z;
      ServerTickScheduler.schedule(6, () -> {
         if (level.getServer() == null || !level.getServer().isRunning()) {
            return;
         }
         level.playSound(null, hx, hy, hz, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.35F * volScale, 1.62F);
         level.playSound(null, hx, hy, hz, SoundEvents.AMETHYST_BLOCK_BREAK, SoundSource.PLAYERS, 1.15F * volScale, 1.22F);
         level.playSound(null, hx, hy, hz, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.75F * volScale, 1.58F);
      });
   }
}
