package qwq.qingyi.annihilationblade.infinity_stellaris.logic;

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
import qwq.qingyi.annihilationblade.annihilation_blade.logic.TerminusLogic;
import qwq.qingyi.annihilationblade.common.ServerTickScheduler;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;
import qwq.qingyi.annihilationblade.common.SlashBladeTargeting;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import qwq.qingyi.annihilationblade.registry.ModSpecialEffects;
import qwq.qingyi.annihilationblade.render.FxEvents;
import qwq.qingyi.annihilationblade.render.FxTypes;
import qwq.qingyi.annihilationblade.render.network.FxEventPacket;

/**
 * SE 1 · 熵增蚀解（Entropy Dissolution）与安全热寂处决核心逻辑（MC 26.1.2 适配版）。
 */
public final class EntropyDissolutionLogic {
    private static final float EXECUTION_DAMAGE = 1.0E9F;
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

    /**
     * 对应 HIGH 优先级受击入口；若已触发热寂终结杀死目标返回 {@code true}，
     * 调用方应取消外层受击事件以防原版 {@code actuallyHurt} 二次调用 {@code die}。
     */
    public static boolean onHurt(LivingEntity target, DamageSource damageSource) {
        if (target == null
                || damageSource == null
                || target.level().isClientSide()
                || isInternalExecution(target)
                || TerminusLogic.isExecuting()
                || CosmicStringCutLogic.isInternalDamage(target)
                || GammaThunderburstLogic.isInternalDamage(target)
                || CurvatureRuptureLogic.isInternalDamage(target)
                || VacuumDecayCollapseLogic.isInternalDamage(target)) {
            return false;
        }

        ModConfig.EntropyDissolutionConfig config = ModConfig.COMMON.infinityStellaris.entropyDissolution;
        if (!config.enabled.getValue()) {
            return false;
        }

        long gameTime = target.level().getGameTime();
        purgeBlacklist(gameTime);
        if (isBlacklisted(target, gameTime)) {
            return false;
        }

        Entity source = damageSource.getEntity();
        Entity directSource = damageSource.getDirectEntity();
        if (!(source instanceof Player player)) {
            return false;
        }
        if (InfinityStellarisItemSupport.resolveAttackSpecialEffect(
                player, damageSource, directSource, ModSpecialEffects.ENTROPY_DISSOLUTION_ID).isEmpty()) {
            return false;
        }
        if (!SlashBladeTargeting.canAttack(player, target)) {
            return false;
        }

        double percent = config.entropyPercent.getValue();
        float entropyDamage = (float) (target.getMaxHealth() * percent);
        float currentHealth = target.getHealth();
        if (entropyDamage > 0.0F && currentHealth > 1.0F) {
            target.setHealth(Math.max(1.0F, currentHealth - entropyDamage));
        }

        if (target.level() instanceof ServerLevel level) {
            applyMarksInternal(level, player, target, 1, false, true);
            if (!target.isAlive() || target.isRemoved()) {
                return true;
            }
        }
        return false;
    }

    public static int applyMarks(ServerLevel level, Player player, LivingEntity target, int delta) {
        return applyMarksInternal(level, player, target, delta, true, true);
    }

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
        if (requireSe && !InfinityStellarisItemSupport.isHoldingActiveSpecialEffect(player, ModSpecialEffects.ENTROPY_DISSOLUTION_ID)) {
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
        sendEntropyStackEvent(level, player, target, marks, required, (float) config.visualScale.getValue());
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
        long seed = ((long) target.getId() << 32) ^ (level.getGameTime() * 0x9E3779B97F4A7C15L);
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

    /** 外部兼容入口（供魔龙夜陨等跨刀模块复用 Boss 死亡序列保护与安全斩杀，不播放无尽星空热寂视效）。 */
    public static void executeFinal(LivingEntity target, Player attacker) {
        executeFinal(target, attacker, false);
    }

    public static void executeFinal(LivingEntity target, Player attacker, boolean playHeatDeathFx) {
        if (target == null || attacker == null || target.level().isClientSide()) {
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
            if (target.level() instanceof ServerLevel serverLevel) {
                target.hurtServer(serverLevel, source, EXECUTION_DAMAGE);
            }
            if (target.isAlive()) {
                target.invulnerableTime = 0;
                target.setLastHurtByPlayer(attacker, 100);
                target.setHealth(0.0F);
                target.die(source);
            }

            if (!preserveDeath) {
                if (target.isAlive()) {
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

    /** 对应 {@code ServerLivingEntityEvents.AFTER_DEATH}（击杀直触热寂归零终幕）。 */
    public static void onLivingDeath(LivingEntity target, DamageSource source) {
        if (target == null || target.level().isClientSide()) {
            return;
        }
        UUID targetId = target.getUUID();
        removeTargetFromAllMarks(targetId);
        if (isInternalExecution(target)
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
        if (!InfinityStellarisItemSupport.isSlashAttackWithActiveSe(
                player, source, source.getDirectEntity(), ModSpecialEffects.ENTROPY_DISSOLUTION_ID, isInternalSeSkill)) {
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

        if (!preserveDeath) {
            ServerTickScheduler.schedule(1, () -> {
                if (!target.isAlive() && !target.isRemoved() && !TerminusLogic.preservesDeathSequence(target)) {
                    target.discard();
                }
            });
        }
    }

    public static void onEntityLeaveLevel(Entity entity) {
        if (entity instanceof LivingEntity living && !living.level().isClientSide()) {
            removeTargetFromAllMarks(living.getUUID());
        }
    }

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
        target.needsSync = true;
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
        for (int i = 0; i < attacker.getInventory().getContainerSize(); i++) {
            ItemStack stack = attacker.getInventory().getItem(i);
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
        float visualScale = Math.max(0.35F, (float) config.visualScale.getValue());
        int requiredMarks = Math.max(1, config.entropyMarks.getValue());

        int heightCm = Math.max(40, Math.min(0xFFFF, Math.round(height * 100.0F)));
        float wrappedYaw = ((target.yBodyRot % 360.0F) + 360.0F) % 360.0F;
        int yawBits = Math.max(0, Math.min(3599, Math.round(wrappedYaw * 10.0F)));
        int packedParam = (heightCm & 0xFFFF) | ((yawBits & 0x7FFF) << 16) | (preserveDeath ? (1 << 31) : 0);
        long seed = ((long) target.getId() << 32) ^ (gameTime * 0x9E3779B97F4A7C15L) ^ 0x4EA7D3A7L;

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

        UUID attackerId = attacker.getUUID();
        int soundsPlayed = SOUND_COUNT_THIS_TICK.getOrDefault(attackerId, 0);
        if (soundsPlayed >= MAX_HEAT_DEATH_SOUNDS_PER_TICK) {
            return;
        }
        SOUND_COUNT_THIS_TICK.put(attackerId, soundsPlayed + 1);
        float volScale = soundsPlayed == 0 ? 1.0F : 0.65F;

        level.playSound(null, heart.x, heart.y, heart.z, SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.PLAYERS, 1.10F * volScale, 1.85F);
        level.playSound(null, heart.x, heart.y, heart.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.55F * volScale, 1.95F);
        level.playSound(null, heart.x, heart.y, heart.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.30F * volScale, 0.46F);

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
