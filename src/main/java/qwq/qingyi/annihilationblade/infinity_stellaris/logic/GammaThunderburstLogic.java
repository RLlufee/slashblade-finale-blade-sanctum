package qwq.qingyi.annihilationblade.infinity_stellaris.logic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.event.SlashBladeEvent.DoSlashEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import qwq.qingyi.annihilationblade.common.ServerTickScheduler;
import qwq.qingyi.annihilationblade.common.SlashBladeTargeting;
import qwq.qingyi.annihilationblade.common.SpecialEffectSupport;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.infinity_stellaris.InfinityStellarisDefinitions;
import qwq.qingyi.annihilationblade.infinity_stellaris.entity.GammaThunderboltEntity;
import qwq.qingyi.annihilationblade.infinity_stellaris.pattern.GammaBurstPattern;
import qwq.qingyi.annihilationblade.registry.ModEntities;
import qwq.qingyi.annihilationblade.registry.ModSpecialEffects;
import qwq.qingyi.annihilationblade.render.FxEvents;

/**
 * SE 3 · 伽马霆爆（Gamma Thunderburst）—— 天基轨道炮服务端权威逻辑（MC 26.1.2 适配版）。
 */
public final class GammaThunderburstLogic {
    private static final int BEAM_DAMAGE_INTERVAL = 3;
    private static final int STANDALONE_MAX_TARGETS = 5;
    private static final int SALVO_BATCH_SIZE = 2;
    private static final double STANDALONE_RANGE = 32.0;
    private static final double STANDALONE_SHIFT_RANGE = 64.0;
    private static final Map<UUID, Long> COOLDOWNS = new HashMap<>();
    private static final Map<UUID, Long> LAST_TRIGGER_TICK = new HashMap<>();
    private static final Set<UUID> INTERNAL_DAMAGE = new HashSet<>();

    private GammaThunderburstLogic() {
    }

    public static boolean isInternalDamage(LivingEntity target) {
        return target != null && INTERNAL_DAMAGE.contains(target.getUUID());
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId != null) {
            COOLDOWNS.remove(playerId);
            LAST_TRIGGER_TICK.remove(playerId);
        }
    }

    public static void clearAll() {
        COOLDOWNS.clear();
        LAST_TRIGGER_TICK.clear();
        INTERNAL_DAMAGE.clear();
    }

    /** 未开启宇宙弦切时：挥刀即复用前向加权索敌，在周围最多 5 名敌人头顶分批降下天基轨道炮。 */
    public static void onDoingSlash(DoSlashEvent event) {
        if (!(event.getUser() instanceof ServerPlayer player) || player.level().isClientSide()) {
            return;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        ModConfig.GammaThunderburstConfig config = ModConfig.COMMON.infinityStellaris.gammaThunderburst;
        ISlashBladeState state = event.getSlashBladeState();
        if (!isGammaThunderburstActive(state)) {
            return;
        }

        if (isCosmicStringCutActive(state)) {
            return;
        }

        long gameTime = level.getGameTime();
        UUID playerId = player.getUUID();
        if (LAST_TRIGGER_TICK.getOrDefault(playerId, Long.MIN_VALUE) == gameTime) {
            return;
        }

        double range = player.isShiftKeyDown() ? STANDALONE_SHIFT_RANGE : STANDALONE_RANGE;
        List<LivingEntity> targets = SpecialEffectSupport.forwardWeightedTargets(level, player, range, STANDALONE_MAX_TARGETS);
        if (targets.isEmpty()) {
            return;
        }

        if (!SpecialEffectSupport.tryStartCooldown(COOLDOWNS, player, gameTime, Math.max(0, config.cooldownTicks.getValue()))) {
            return;
        }
        LAST_TRIGGER_TICK.put(playerId, gameTime);

        float rawPanel = state.getBaseAttackModifier();
        float basePanel = Math.max(10.0F, rawPanel > 0.0F ? rawPanel : InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER);
        scheduleStaggeredSalvo(level, player, targets, basePanel, config);
    }

    public static boolean isGammaThunderburstActive(ISlashBladeState state) {
        return ModConfig.COMMON.infinityStellaris.gammaThunderburst.enabled.getValue()
                && state != null
                && !state.isBroken()
                && !state.isSealed()
                && state.hasSpecialEffect(ModSpecialEffects.GAMMA_THUNDERBURST_ID);
    }

    public static void triggerLinkedStrikeAfterStringCut(
            ServerLevel level, ServerPlayer player, Vec3 strikePos, float basePanel
    ) {
        if (level == null || player == null || strikePos == null
                || !player.isAlive() || player.isRemoved() || player.level() != level) {
            return;
        }
        ModConfig.GammaThunderburstConfig config = ModConfig.COMMON.infinityStellaris.gammaThunderburst;
        if (!config.enabled.getValue()) {
            return;
        }
        long gameTime = level.getGameTime();
        UUID playerId = player.getUUID();
        if (LAST_TRIGGER_TICK.getOrDefault(playerId, Long.MIN_VALUE) == gameTime) {
            return;
        }
        LAST_TRIGGER_TICK.put(playerId, gameTime);
        float resolvedPanel = Math.max(10.0F, basePanel > 0.0F ? basePanel : InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER);
        scheduleOrbitalStrike(level, player, strikePos, resolvedPanel, config, true, 0L);
    }

    private static boolean isCosmicStringCutActive(ISlashBladeState state) {
        return ModConfig.COMMON.infinityStellaris.cosmicStringCut.enabled.getValue()
                && state != null
                && !state.isBroken()
                && !state.isSealed()
                && state.hasSpecialEffect(ModSpecialEffects.COSMIC_STRING_CUT_ID);
    }

    private static void scheduleStaggeredSalvo(
            ServerLevel level,
            ServerPlayer player,
            List<LivingEntity> targets,
            float basePanel,
            ModConfig.GammaThunderburstConfig config
    ) {
        int warningTicks = Math.max(4, config.warningTicks.getValue());
        int beamTicks = Math.max(6, config.beamTicks.getValue());
        int waveInterval = Math.max(15, warningTicks + Math.max(6, beamTicks / 2) - 1);

        List<SalvoTarget> snapshots = new ArrayList<>(targets.size());
        for (LivingEntity target : targets) {
            snapshots.add(new SalvoTarget(target.getUUID(), target.position()));
        }

        int total = snapshots.size();
        for (int waveStart = 0; waveStart < total; waveStart += SALVO_BATCH_SIZE) {
            int waveEnd = Math.min(total, waveStart + SALVO_BATCH_SIZE);
            int delay = (waveStart / SALVO_BATCH_SIZE) * waveInterval;
            if (delay == 0) {
                for (int i = waveStart; i < waveEnd; i++) {
                    scheduleOrbitalStrike(level, player, snapshots.get(i).fallbackPos(), basePanel, config, i == waveStart, i * 17L);
                }
            } else {
                final int startIdx = waveStart;
                final int endIdx = waveEnd;
                ServerTickScheduler.schedule(delay, () -> {
                    if (!player.isAlive() || player.isRemoved() || player.level() != level) {
                        return;
                    }
                    for (int i = startIdx; i < endIdx; i++) {
                        SalvoTarget snapshot = snapshots.get(i);
                        LivingEntity current = SpecialEffectSupport.findLivingEntity(level, snapshot.targetId());
                        Vec3 strikePos = (current != null && current.isAlive() && !current.isRemoved())
                                ? current.position()
                                : snapshot.fallbackPos();
                        scheduleOrbitalStrike(level, player, strikePos, basePanel, config, i == startIdx, i * 17L);
                    }
                });
            }
        }
    }

    private static void scheduleOrbitalStrike(
            ServerLevel level,
            ServerPlayer player,
            Vec3 targetPos,
            float basePanel,
            ModConfig.GammaThunderburstConfig config,
            boolean playAudio,
            long seedSalt
    ) {
        int warningTicks = Math.max(4, config.warningTicks.getValue());
        int beamTicks = Math.max(6, config.beamTicks.getValue());
        double radius = Math.max(2.0, config.radius.getValue());
        double visualScale = Math.max(0.25, config.visualScale.getValue());
        int entropyMarks = Math.max(0, config.entropyMarksApplied.getValue());

        StrikeAnchor anchor = resolveStrikeAnchor(level, targetPos);
        Vec3 groundPos = anchor.groundPos();
        double clearance = anchor.clearance();
        boolean skyOpen = anchor.skyOpen();
        boolean lowCeiling = !skyOpen && clearance < 14.0;
        double targetElev = targetPos.y - groundPos.y;

        long seed = mixSeed(level.getGameTime() ^ seedSalt, groundPos, player.getId());
        FxEvents.send(
                level,
                GammaBurstPattern.buildPacket(
                        groundPos,
                        clearance,
                        targetElev,
                        radius,
                        visualScale,
                        warningTicks,
                        beamTicks,
                        GammaBurstPattern.DEFAULT_AFTERMATH_TICKS,
                        skyOpen,
                        lowCeiling,
                        false,
                        seed,
                        player.getId()
                )
        );

        if (playAudio) {
            level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.45F, 1.55F);
            level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 1.05F, 0.78F);

            int precursorTick = Math.max(2, warningTicks - 3);
            if (precursorTick < warningTicks) {
                ServerTickScheduler.schedule(precursorTick, () -> {
                    if (player.isAlive() && !player.isRemoved() && player.level() == level) {
                        level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.35F, 1.82F);
                    }
                });
            }
        }

        Set<UUID> markedTargets = new HashSet<>();
        for (int offset = 0; offset < beamTicks; offset += BEAM_DAMAGE_INTERVAL) {
            boolean firstPulse = playAudio && offset == 0;
            int delay = warningTicks + offset;
            ServerTickScheduler.schedule(delay, () -> executeBeamPulse(level, player, anchor, radius, basePanel, entropyMarks, markedTargets, firstPulse));
        }

        if (playAudio) {
            int coolingTick = warningTicks + beamTicks;
            ServerTickScheduler.schedule(coolingTick, () -> {
                if (player.level() == level) {
                    level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.45F, 0.62F);
                    level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.LAVA_EXTINGUISH, SoundSource.PLAYERS, 1.15F, 0.72F);
                    level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 0.90F, 0.58F);
                }
            });
        }
    }

    private static StrikeAnchor resolveStrikeAnchor(ServerLevel level, Vec3 targetPos) {
        double minProbeY = Math.max(level.getMinY() + 1.0, targetPos.y - 48.0);
        BlockHitResult floorHit = level.clip(new ClipContext(
                targetPos.add(0.0, 1.0, 0.0),
                new Vec3(targetPos.x, minProbeY, targetPos.z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()
        ));
        Vec3 groundPos = floorHit.getType() == HitResult.Type.BLOCK
                ? floorHit.getLocation()
                : targetPos;

        double worldTop = level.getMaxY() - 2.0;
        double maxProbeY = Math.min(worldTop, groundPos.y + 72.0);
        BlockHitResult ceilingHit = level.clip(new ClipContext(
                groundPos.add(0.0, 0.8, 0.0),
                new Vec3(groundPos.x, maxProbeY, groundPos.z),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()
        ));

        boolean hasCeilingDim = level.dimensionType().hasCeiling();
        if (ceilingHit.getType() == HitResult.Type.BLOCK) {
            double ceilingBlockY = ceilingHit.getLocation().y;
            double clearance = Math.max(2.6, ceilingBlockY - groundPos.y - 0.35);
            double damageTopY = Math.min(ceilingBlockY - 0.05, groundPos.y + 36.0);
            return new StrikeAnchor(groundPos, clearance, Math.max(groundPos.y + 2.2, damageTopY), false);
        }

        if (hasCeilingDim) {
            double safeTop = Math.min(124.0, maxProbeY);
            double clearance = Math.max(6.0, safeTop - groundPos.y);
            return new StrikeAnchor(groundPos, clearance, Math.min(safeTop, groundPos.y + 36.0), false);
        }

        double clearance = Math.max(30.0, Math.min(54.0, worldTop - groundPos.y - 2.0));
        double damageTopY = Math.max(groundPos.y + 36.0, groundPos.y + clearance);
        return new StrikeAnchor(groundPos, clearance, damageTopY, true);
    }

    private static void executeBeamPulse(
            ServerLevel level,
            ServerPlayer player,
            StrikeAnchor anchor,
            double radius,
            float basePanel,
            int entropyMarks,
            Set<UUID> markedTargets,
            boolean firstPulse
    ) {
        if (!player.isAlive() || player.isRemoved() || player.level() != level) {
            return;
        }

        Vec3 groundPos = anchor.groundPos();
        if (firstPulse) {
            level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 3.0F, 0.72F);
            level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 1.35F, 1.38F);
            level.playSound(null, groundPos.x, groundPos.y, groundPos.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.65F, 1.18F);
        }

        double topY = anchor.damageTopY();
        AABB column = new AABB(
                groundPos.x - radius, groundPos.y - 2.0, groundPos.z - radius,
                groundPos.x + radius, topY, groundPos.z + radius
        );
        double radiusSqr = radius * radius;
        List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, column, entity -> {
            if (!SlashBladeTargeting.canAttack(player, entity)) {
                return false;
            }
            double dx = entity.getX() - groundPos.x;
            double dz = entity.getZ() - groundPos.z;
            return dx * dx + dz * dz <= radiusSqr;
        });

        DamageSource source = level.damageSources().indirectMagic(player, player);
        for (LivingEntity target : targets) {
            UUID targetId = target.getUUID();
            float pulseDamage = basePanel * 0.65F + target.getMaxHealth() * 0.05F;
            target.invulnerableTime = 0;
            INTERNAL_DAMAGE.add(targetId);
            try {
                target.hurtServer(level, source, pulseDamage);
            } finally {
                INTERNAL_DAMAGE.remove(targetId);
            }

            if (target.isAlive() && entropyMarks > 0 && markedTargets.add(targetId)) {
                EntropyDissolutionLogic.applyMarks(level, player, target, entropyMarks);
            }
        }
    }

    private static long mixSeed(long gameTime, Vec3 pos, int casterId) {
        long h = gameTime * 0x9E3779B97F4A7C15L;
        h ^= Double.doubleToLongBits(Math.floor(pos.x * 16.0)) * 0xBF58476D1CE4E5B9L;
        h ^= Double.doubleToLongBits(Math.floor(pos.z * 16.0)) * 0x94D049BB133111EBL;
        h ^= (long) casterId * 0x517CC1B727220A95L;
        return h == 0L ? 0x57E11A515CA11001L : h;
    }

    private record StrikeAnchor(Vec3 groundPos, double clearance, double damageTopY, boolean skyOpen) {
    }

    private record SalvoTarget(UUID targetId, Vec3 fallbackPos) {
    }

    /** 兼容外壳：保留供魔龙夜陨 {@code NightfallDragonFinalFormLogic} 生成固定色雷电。 */
    public static void spawnBolt(ServerLevel level, Vec3 position) {
        spawnBolt(level, position, -1);
    }

    public static void spawnBolt(ServerLevel level, Vec3 position, int fixedColor) {
        GammaThunderboltEntity bolt = ModEntities.GAMMA_THUNDERBOLT.create(level, EntitySpawnReason.TRIGGERED);
        if (bolt != null) {
            bolt.setFixedColor(fixedColor);
            bolt.snapTo(position.x, position.y, position.z);
            level.addFreshEntity(bolt);
        }
    }
}
