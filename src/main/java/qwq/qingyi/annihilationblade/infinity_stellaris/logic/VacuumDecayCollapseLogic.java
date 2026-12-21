package qwq.qingyi.annihilationblade.infinity_stellaris.logic;

import cn.sh1rocu.slashblade.api.extension.EntityExtension;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import qwq.qingyi.annihilationblade.annihilation_blade.logic.TerminusLogic;
import qwq.qingyi.annihilationblade.common.EntitySuspensionManager;
import qwq.qingyi.annihilationblade.common.ServerTickScheduler;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;
import qwq.qingyi.annihilationblade.common.SlashBladeTargeting;
import qwq.qingyi.annihilationblade.common.SpecialEffectSupport;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.infinity_stellaris.InfinityStellarisDefinitions;
import qwq.qingyi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import qwq.qingyi.annihilationblade.infinity_stellaris.pattern.SevenStarPattern;
import qwq.qingyi.annihilationblade.registry.ModSlashArts;
import qwq.qingyi.annihilationblade.render.FxSustained;
import qwq.qingyi.annihilationblade.render.FxTypes;
import qwq.qingyi.annihilationblade.render.network.FxEventPacket;

/**
 * SA · 真空衰变·坍缩（Vacuum Decay Collapse）服务端权威波次核心逻辑（MC 26.1.2 适配版）。
 */
public final class VacuumDecayCollapseLogic {
    public static final String NO_DROPS_TAG = "AnnihilationBladeAbsoluteAnnihilationNoDrops";
    private static final double ZONE_HEIGHT = 64.0;
    private static final int LEGACY_BOLTS_PER_TICK = 10;
    private static final int CUTSCENE_SKIP_GRACE_TICKS = 5;

    private static final Map<UUID, Long> COOLDOWNS = new HashMap<>();
    private static final Map<UUID, AnnihilationZone> ACTIVE_ZONES = new HashMap<>();
    private static final Set<UUID> INTERNAL_DAMAGE = new HashSet<>();

    private VacuumDecayCollapseLogic() {
    }

    public static boolean isInternalDamage(LivingEntity target) {
        return target != null && INTERNAL_DAMAGE.contains(target.getUUID());
    }

    public static boolean shouldCancelDrops(LivingEntity entity) {
        return entity != null && ((EntityExtension) entity).sb$getPersistentData().getBooleanOr(NO_DROPS_TAG, false);
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId != null) {
            COOLDOWNS.remove(playerId);
            AnnihilationZone active = ACTIVE_ZONES.remove(playerId);
            if (active != null) {
                abortZone(active);
            }
        }
    }

    public static void skipCutscene(ServerPlayer player) {
        if (player == null) {
            return;
        }
        AnnihilationZone zone = ACTIVE_ZONES.get(player.getUUID());
        if (zone == null || zone.cutsceneSkipped || !zone.player.isAlive() || zone.player.isRemoved() || zone.player.level() != zone.level) {
            return;
        }
        int targetAge = SevenStarPattern.TICK_FINAL_RECKONING - CUTSCENE_SKIP_GRACE_TICKS;
        if (zone.age >= targetAge) {
            return;
        }
        zone.cutsceneSkipped = true;
        zone.age = targetAge;
        pinchAndFreezeSilently(zone);
        FxSustained.fastForward(zone.fxHandle, targetAge);
    }

    private static void pinchAndFreezeSilently(AnnihilationZone zone) {
        String token = pinchTokenOf(zone.player.getUUID());
        for (LivingEntity target : findTargets(zone)) {
            target.removeAllEffects();
            target.setAbsorptionAmount(0.0F);
            target.invulnerableTime = 0;
            EntitySuspensionManager.acquire(target, token, true, true);
            zone.pinchedTargets.add(target.getUUID());
            target.setDeltaMovement(Vec3.ZERO);
            target.fallDistance = 0.0;
            target.needsSync = true;
            target.hurtMarked = true;
        }
    }

    public static void clearAll() {
        for (AnnihilationZone zone : ACTIVE_ZONES.values()) {
            releasePinchedTargets(zone);
        }
        COOLDOWNS.clear();
        ACTIVE_ZONES.clear();
        INTERNAL_DAMAGE.clear();
    }

    public static void prepareCast(Player player) {
        ItemStack blade = InfinityStellarisItemSupport.heldInfinityStellaris(player);
        if (!blade.isEmpty()) {
            InfinityStellarisDefinitions.ensureStats(blade, player.level());
        }
    }

    public static void unleash(Player player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        ModConfig.VacuumDecayConfig config = ModConfig.COMMON.infinityStellaris.vacuumDecay;
        if (!config.enabled.getValue()) {
            return;
        }

        ItemStack saBlade = InfinityStellarisItemSupport.findHeldActiveSlashArtBlade(player, ModSlashArts.VACUUM_DECAY_COLLAPSE_ID);
        if (saBlade.isEmpty()) {
            return;
        }

        UUID playerId = player.getUUID();
        if (ACTIVE_ZONES.containsKey(playerId)) {
            return;
        }
        long gameTime = level.getGameTime();
        int cooldownTicks = Math.max(0, config.cooldownTicks.getValue());
        if (!SpecialEffectSupport.tryStartCooldown(COOLDOWNS, player, gameTime, cooldownTicks)) {
            long last = COOLDOWNS.getOrDefault(playerId, gameTime);
            long remainTicks = Math.max(1L, cooldownTicks - (gameTime - last));
            double remainSec = Math.ceil(remainTicks / 2.0) / 10.0;
            player.sendOverlayMessage(
                    Component.translatable("message.annihilationbladeex.vacuum_decay_cooldown", String.format(Locale.ROOT, "%.1f", remainSec))
            );
            return;
        }

        double castRange = Math.max(16.0, config.castRange.getValue());
        double zoneRadius = Math.max(16.0, config.zoneRadius.getValue());
        int durationTicks = Math.max(SevenStarPattern.DEFAULT_DURATION, config.durationTicks.getValue());
        boolean clearDrops = config.clearDrops.getValue();
        float visualScale = (float) Mth.clamp(config.visualScale.getValue(), 0.25, 2.0);
        float basePanel = SlashBladeStateSupport.state(saBlade)
                .map(ISlashBladeState::getBaseAttackModifier)
                .filter(val -> val > 0.0F)
                .orElse(InfinityStellarisDefinitions.BASE_ATTACK_MODIFIER);

        long seed = player.getRandom().nextLong();
        Vec3 center = findCastCenter(level, player, castRange);
        playZoneOpening(level, center);
        int fxHandle = startZoneFx(level, player, center, zoneRadius, castRange, durationTicks, visualScale, seed);

        AnnihilationZone zone = new AnnihilationZone(
                level, player, center, zoneRadius, durationTicks, clearDrops, visualScale, basePanel, fxHandle, seed
        );
        ACTIVE_ZONES.put(playerId, zone);
        tickZone(zone);
    }

    private static Vec3 findCastCenter(ServerLevel level, Player player, double castRange) {
        Vec3 start = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 end = start.add(look.scale(castRange));
        boolean underNetherRoof = level.dimensionType().hasCeiling() && player.getY() < 124.0;

        BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            BlockPos pos = hit.getBlockPos();
            Vec3 c = Vec3.atCenterOf(pos);
            return underNetherRoof && c.y > 122.0 ? new Vec3(c.x, 122.0, c.z) : c;
        }

        Vec3 forward = start.add(look.scale(Math.min(64.0, castRange)));
        double probeBottom = Math.max(level.getMinY() + 1.0, forward.y - 96.0);
        BlockHitResult ground = level.clip(new ClipContext(
                forward,
                new Vec3(forward.x, probeBottom, forward.z),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                player
        ));
        if (ground.getType() == HitResult.Type.BLOCK) {
            Vec3 loc = ground.getLocation().add(0.0, 0.5, 0.0);
            return underNetherRoof && loc.y > 122.0 ? new Vec3(loc.x, 122.0, loc.z) : loc;
        }
        double clampedY = Mth.clamp(forward.y, player.getY() - 8.0, player.getY() + 12.0);
        if (underNetherRoof) {
            clampedY = Math.min(clampedY, 122.0);
        }
        return new Vec3(forward.x, clampedY, forward.z);
    }

    private static void tickZone(AnnihilationZone zone) {
        UUID playerId = zone.player.getUUID();
        if (ACTIVE_ZONES.get(playerId) != zone) {
            return;
        }
        if (!zone.player.isAlive() || zone.player.isRemoved() || zone.player.level() != zone.level) {
            ACTIVE_ZONES.remove(playerId, zone);
            abortZone(zone);
            return;
        }

        if (zone.age == SevenStarPattern.TICK_GRAVITY_LIFT) {
            executeGravityLift(zone);
        }

        if (zone.age == SevenStarPattern.TICK_PRELUDE_PULSE_1
                || zone.age == SevenStarPattern.TICK_PRELUDE_PULSE_2
                || zone.age == SevenStarPattern.TICK_PRELUDE_PULSE_3) {
            executePreludeTidalPull(zone);
        }

        int waveIndex = SevenStarPattern.volleyWaveIndex(zone.age);
        if (waveIndex >= 0) {
            executeStarVolleyWave(zone, waveIndex);
        }

        if (zone.age == SevenStarPattern.TICK_CRITICAL_PINCH) {
            executeCriticalPinch(zone);
        }

        if (zone.age == SevenStarPattern.TICK_PLUNGE_IMPACT) {
            executePlungeImpact(zone);
        }

        if (zone.age > SevenStarPattern.TICK_CRITICAL_PINCH && zone.age < SevenStarPattern.TICK_FINAL_RECKONING) {
            maintainCriticalSuspension(zone);
        }

        if (zone.age == SevenStarPattern.TICK_SHATTER_PRECAPTURE) {
            broadcastShatterPrecapture(zone);
        }

        if (zone.age == SevenStarPattern.TICK_FINAL_RECKONING) {
            releasePinchedTargets(zone);
            executeFinalReckoning(zone);
        }

        playZonePulse(zone.level, zone.center, zone.age);
        zone.age++;

        if (zone.age < zone.durationTicks) {
            ServerTickScheduler.schedule(1, () -> tickZone(zone));
        } else {
            releasePinchedTargets(zone);
            ACTIVE_ZONES.remove(playerId, zone);
        }
    }

    private static void executeGravityLift(AnnihilationZone zone) {
        for (LivingEntity target : findTargets(zone)) {
            Vec3 velocity = target.getDeltaMovement();
            target.setDeltaMovement(velocity.x * 0.25, Math.max(0.42, velocity.y + 0.42), velocity.z * 0.25);
            target.needsSync = true;
            target.hurtMarked = true;
        }
    }

    private static void executePreludeTidalPull(AnnihilationZone zone) {
        Vec3 pullFocus = zone.center.add(0.0, 3.2, 0.0);
        for (LivingEntity target : findTargets(zone)) {
            SpecialEffectSupport.pullToward(target, pullFocus, 0.36);
            Vec3 v = target.getDeltaMovement();
            target.setDeltaMovement(v.x, Math.max(v.y, 0.22), v.z);
            target.fallDistance = 0.0;
            target.needsSync = true;
            target.hurtMarked = true;
        }
    }

    private static void executeStarVolleyWave(AnnihilationZone zone, int waveIndex) {
        Vec3 spearPos = SevenStarPattern.waveImpactPos(zone.seed, waveIndex, zone.center, zone.zoneRadius);
        zone.level.playSound(
                null, spearPos.x, spearPos.y + 1.5, spearPos.z,
                SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS,
                1.65F, 0.84F + (waveIndex % SevenStarPattern.STAR_COUNT) * 0.065F
        );
        zone.level.playSound(
                null, spearPos.x, spearPos.y + 1.5, spearPos.z,
                SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS,
                1.15F, 1.32F + (waveIndex / SevenStarPattern.STAR_COUNT) * 0.18F
        );

        List<LivingEntity> allTargets = findTargets(zone);
        if (allTargets.isEmpty()) {
            return;
        }

        double impactRadius = Math.max(10.0, zone.zoneRadius * 0.25);
        double impactRadiusSqr = impactRadius * impactRadius;

        Set<LivingEntity> struck = new HashSet<>();
        for (LivingEntity candidate : allTargets) {
            double dx = candidate.getX() - spearPos.x;
            double dz = candidate.getZ() - spearPos.z;
            if (dx * dx + dz * dz <= impactRadiusSqr) {
                struck.add(candidate);
            }
        }
        struck.add(allTargets.get(waveIndex % allTargets.size()));

        DamageSource source = zone.level.damageSources().indirectMagic(zone.player, zone.player);
        for (LivingEntity target : struck) {
            if (!target.isAlive()) {
                continue;
            }
            UUID id = target.getUUID();
            float rawDamage = zone.basePanel * 0.85F + target.getMaxHealth() * 0.06F;
            float clampedDamage = Math.min(rawDamage, Math.max(0.0F, target.getHealth() - 1.0F));
            if (clampedDamage > 0.05F) {
                target.invulnerableTime = 0;
                INTERNAL_DAMAGE.add(id);
                try {
                    target.hurtServer(zone.level, source, clampedDamage);
                } finally {
                    INTERNAL_DAMAGE.remove(id);
                }
            } else {
                target.setDeltaMovement(target.getDeltaMovement().x * 0.4, Math.max(0.18, target.getDeltaMovement().y), target.getDeltaMovement().z * 0.4);
                target.hurtMarked = true;
            }

            if (target.isAlive()) {
                EntropyDissolutionLogic.applyMarksDeferred(zone.level, zone.player, target, 1);
            }
        }
    }

    private static void executeCriticalPinch(AnnihilationZone zone) {
        zone.level.playSound(null, zone.center.x, zone.center.y, zone.center.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 2.2F, 0.52F);
        String token = pinchTokenOf(zone.player.getUUID());
        for (LivingEntity target : findTargets(zone)) {
            target.removeAllEffects();
            target.setAbsorptionAmount(0.0F);
            target.invulnerableTime = 0;
            EntitySuspensionManager.acquire(target, token, true, true);
            zone.pinchedTargets.add(target.getUUID());
            SpecialEffectSupport.pullToward(target, zone.center.add(0.0, 2.5, 0.0), 0.78);
        }
    }

    private static void executePlungeImpact(AnnihilationZone zone) {
        zone.level.playSound(null, zone.center.x, zone.center.y, zone.center.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 3.2F, 0.42F);
        zone.level.playSound(null, zone.center.x, zone.center.y, zone.center.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 2.8F, 0.48F);
        String token = pinchTokenOf(zone.player.getUUID());
        Vec3 crushCore = zone.center.add(0.0, 2.0, 0.0);
        for (LivingEntity target : findTargets(zone)) {
            if (zone.pinchedTargets.add(target.getUUID())) {
                target.removeAllEffects();
                target.setAbsorptionAmount(0.0F);
                EntitySuspensionManager.acquire(target, token, true, true);
            }
            target.invulnerableTime = 0;
            SpecialEffectSupport.pullToward(target, crushCore, 1.05);
        }
    }

    private static void maintainCriticalSuspension(AnnihilationZone zone) {
        if (zone.pinchedTargets.isEmpty()) {
            return;
        }
        boolean silenceFreeze = zone.age >= SevenStarPattern.TICK_SILENCE_START;
        boolean imploding = zone.age >= SevenStarPattern.TICK_PLUNGE_IMPACT && !silenceFreeze;
        Vec3 crushCore = zone.center.add(0.0, 2.2, 0.0);
        for (UUID targetId : zone.pinchedTargets) {
            LivingEntity target = SpecialEffectSupport.findLivingEntity(zone.level, targetId);
            if (target != null && target.isAlive()) {
                if (silenceFreeze) {
                    target.setDeltaMovement(Vec3.ZERO);
                } else if (imploding) {
                    Vec3 delta = crushCore.subtract(target.position());
                    double dist = delta.length();
                    if (dist > 1.2) {
                        double pull = zone.age >= SevenStarPattern.TICK_IMPLOSION_START ? 0.42 : 0.22;
                        target.setDeltaMovement(delta.scale(Math.min(1.1, pull / Math.max(dist, 0.5)) * Math.min(dist, 4.5)));
                    } else {
                        target.setDeltaMovement(target.getDeltaMovement().scale(0.35));
                    }
                } else {
                    Vec3 v = target.getDeltaMovement();
                    target.setDeltaMovement(new Vec3(v.x * 0.72, v.y * 0.72 + 0.015, v.z * 0.72));
                }
                target.fallDistance = 0.0;
                target.needsSync = true;
                target.hurtMarked = true;
            }
        }
    }

    private static void executeFinalReckoning(AnnihilationZone zone) {
        zone.level.playSound(null, zone.center.x, zone.center.y + 2.0, zone.center.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.85F, 0.78F);
        for (LivingEntity target : findTargets(zone)) {
            if (zone.clearDrops) {
                ((EntityExtension) target).sb$getPersistentData().putBoolean(NO_DROPS_TAG, true);
            }
            EntropyDissolutionLogic.executeFinal(target, zone.player, false);
        }
    }

    private static void abortZone(AnnihilationZone zone) {
        releasePinchedTargets(zone);
        FxSustained.stop(zone.fxHandle);
    }

    private static void releasePinchedTargets(AnnihilationZone zone) {
        if (zone.pinchedTargets.isEmpty()) {
            return;
        }
        String token = pinchTokenOf(zone.player.getUUID());
        MinecraftServer server = zone.level.getServer();
        for (UUID targetId : zone.pinchedTargets) {
            LivingEntity resolved = SpecialEffectSupport.findLivingEntity(zone.level, targetId);
            if (resolved == null && server != null) {
                for (ServerLevel other : server.getAllLevels()) {
                    resolved = SpecialEffectSupport.findLivingEntity(other, targetId);
                    if (resolved != null) {
                        break;
                    }
                }
            }
            EntitySuspensionManager.release(targetId, resolved, token);
        }
        zone.pinchedTargets.clear();
    }

    private static String pinchTokenOf(UUID playerId) {
        return "vacuum_decay_pinch:" + playerId;
    }

    private static List<LivingEntity> findTargets(AnnihilationZone zone) {
        double radiusSqr = zone.zoneRadius * zone.zoneRadius;
        AABB killBox = AABB.ofSize(zone.center, zone.zoneRadius * 2.0, ZONE_HEIGHT, zone.zoneRadius * 2.0);
        return zone.level.getEntitiesOfClass(LivingEntity.class, killBox, entity -> {
            if (!SlashBladeTargeting.canAttack(zone.player, entity)) {
                return false;
            }
            double dx = entity.getX() - zone.center.x;
            double dz = entity.getZ() - zone.center.z;
            return dx * dx + dz * dz <= radiusSqr;
        });
    }

    private static void playZoneOpening(ServerLevel level, Vec3 center) {
        level.playSound(null, center.x, center.y + 4.0, center.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 2.4F, 0.58F);
        level.playSound(null, center.x, center.y + 2.0, center.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 2.6F, 0.38F);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.9F, 0.52F);
    }

    private static void playZonePulse(ServerLevel level, Vec3 center, int age) {
        if (age == 12) {
            level.playSound(null, center.x, center.y + 2.5, center.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 2.2F, 1.48F);
        } else if (age == SevenStarPattern.TICK_A2_START) {
            level.playSound(null, center.x, center.y + 2.5, center.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.9F, 0.56F);
        } else if (age == SevenStarPattern.TICK_GRAVITY_LIFT) {
            level.playSound(null, center.x, center.y + 18.0, center.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 2.8F, 0.50F);
            level.playSound(null, center.x, center.y + 12.0, center.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 2.0F, 0.65F);
        } else if (age == SevenStarPattern.TICK_PRELUDE_PULSE_1
                || age == SevenStarPattern.TICK_PRELUDE_PULSE_2
                || age == SevenStarPattern.TICK_PRELUDE_PULSE_3) {
            float pitch = age == SevenStarPattern.TICK_PRELUDE_PULSE_1 ? 0.58F
                    : (age == SevenStarPattern.TICK_PRELUDE_PULSE_2 ? 0.68F : 0.80F);
            level.playSound(null, center.x, center.y + 16.0, center.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.8F, pitch);
            level.playSound(null, center.x, center.y + 4.0, center.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.5F, pitch + 0.45F);
        } else if (age == SevenStarPattern.TICK_IMPLOSION_START) {
            level.playSound(null, center.x, center.y + 2.4, center.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.15F, 0.54F);
        } else if (age == SevenStarPattern.TICK_REDRAW_START) {
            level.playSound(null, center.x, center.y + 3.0, center.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 2.4F, 1.15F);
            level.playSound(null, center.x, center.y + 3.0, center.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.6F, 1.28F);
        }
    }

    private static int startZoneFx(
            ServerLevel level,
            Player player,
            Vec3 center,
            double zoneRadius,
            double castRange,
            int durationTicks,
            float visualScale,
            long seed
    ) {
        float heightParam = (float) Math.max(ZONE_HEIGHT, Math.max(136.0, Math.max(zoneRadius * 2.2, castRange - 120.0)));
        int packed = SevenStarPattern.packIntParam(LEGACY_BOLTS_PER_TICK, visualScale, SevenStarPattern.TICK_FINAL_RECKONING);
        return FxSustained.start(level, new FxEventPacket(
                FxTypes.STELLARIS_VACUUM_COLLAPSE,
                center,
                player.getLookAngle(),
                (float) zoneRadius,
                heightParam,
                packed,
                seed,
                player.getId(),
                new int[0]
        ), durationTicks);
    }

    private static void broadcastShatterPrecapture(AnnihilationZone zone) {
        List<LivingEntity> victims = findTargets(zone);
        if (victims.isEmpty()) {
            return;
        }
        victims.sort(Comparator.comparingDouble(e -> e.position().distanceToSqr(zone.center)));
        int count = Math.min(SevenStarPattern.MAX_SHATTER_VICTIMS, victims.size());
        int[] ids = new int[count];
        int[] metas = new int[count];
        for (int i = 0; i < count; i++) {
            LivingEntity victim = victims.get(i);
            ids[i] = victim.getId();
            metas[i] = SevenStarPattern.packVictimMeta(TerminusLogic.preservesDeathSequence(victim), victim.getBbHeight());
        }
        int packed = SevenStarPattern.packIntParam(LEGACY_BOLTS_PER_TICK, zone.visualScale, SevenStarPattern.TICK_FINAL_RECKONING);
        FxSustained.updateSnapshot(zone.fxHandle, new FxEventPacket(
                FxTypes.STELLARIS_VACUUM_COLLAPSE,
                zone.center,
                zone.player.getLookAngle(),
                (float) zone.zoneRadius,
                (float) ZONE_HEIGHT,
                packed,
                zone.seed,
                zone.player.getId(),
                ids,
                metas
        ));
    }

    private static final class AnnihilationZone {
        private final ServerLevel level;
        private final Player player;
        private final Vec3 center;
        private final double zoneRadius;
        private final int durationTicks;
        private final boolean clearDrops;
        private final float visualScale;
        private final float basePanel;
        private final int fxHandle;
        private final long seed;
        private final Set<UUID> pinchedTargets = new HashSet<>();
        private int age;
        private boolean cutsceneSkipped;

        private AnnihilationZone(
                ServerLevel level,
                Player player,
                Vec3 center,
                double zoneRadius,
                int durationTicks,
                boolean clearDrops,
                float visualScale,
                float basePanel,
                int fxHandle,
                long seed
        ) {
            this.level = level;
            this.player = player;
            this.center = center;
            this.zoneRadius = zoneRadius;
            this.durationTicks = durationTicks;
            this.clearDrops = clearDrops;
            this.visualScale = visualScale;
            this.basePanel = basePanel;
            this.fxHandle = fxHandle;
            this.seed = seed;
        }
    }
}
