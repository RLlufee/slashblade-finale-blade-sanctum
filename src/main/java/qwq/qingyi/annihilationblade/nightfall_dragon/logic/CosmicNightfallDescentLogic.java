package qwq.qingyi.annihilationblade.nightfall_dragon.logic;

import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.init.SBEntityTypes;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.PowerParticleOption;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import qwq.qingyi.annihilationblade.common.ServerTickScheduler;
import qwq.qingyi.annihilationblade.common.SlashBladeTargeting;
import qwq.qingyi.annihilationblade.common.SpecialEffectSupport;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.infinity_stellaris.logic.EntropyDissolutionLogic;
import qwq.qingyi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions;
import qwq.qingyi.annihilationblade.nightfall_dragon.entity.NightfallDragonScreenShakeEntity;
import qwq.qingyi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import qwq.qingyi.annihilationblade.nightfall_dragon.specialeffect.DemonicBloodParasite;
import qwq.qingyi.annihilationblade.nightfall_dragon.visual.NightfallDragonFinalVisuals;
import qwq.qingyi.annihilationblade.render.FxSustained;
import qwq.qingyi.annihilationblade.render.FxTypes;
import qwq.qingyi.annihilationblade.render.network.FxEventPacket;

import java.util.List;

/**
 * 永夜神降 SA 逻辑（终焉形态）：牵引目标至焦点后降下多波星陨剑雨并引爆终焉坍缩核心。
 */
public final class CosmicNightfallDescentLogic {
    private static final float COLLAPSE_MAX_HEALTH_RATIO = 0.15F;

    private CosmicNightfallDescentLogic() {
    }

    private static double getMaxTargetDistance() {
        return ModConfig.COMMON.nightfallDragon.cosmicDescentMaxDistance.getValue();
    }

    private static double getVortexRadius() {
        return ModConfig.COMMON.nightfallDragon.cosmicDescentVortexRadius.getValue();
    }

    private static double getExplosionRadius() {
        return ModConfig.COMMON.nightfallDragon.cosmicDescentExplosionRadius.getValue();
    }

    private static int getMeteorWaves() {
        return ModConfig.COMMON.nightfallDragon.cosmicDescentMeteorWaves.getValue();
    }

    private static int getSwordsPerWave() {
        return ModConfig.COMMON.nightfallDragon.cosmicDescentSwordsPerWave.getValue();
    }

    private static float getMeteorDamage() {
        return (float) ModConfig.COMMON.nightfallDragon.cosmicDescentMeteorDamage.getValue();
    }

    private static float getCollapsePanelMultiplier() {
        return (float) ModConfig.COMMON.nightfallDragon.cosmicDescentCollapsePanelMultiplier.getValue();
    }

    public static void prepareCast(Player player) {
        if (player instanceof ServerPlayer serverPlayer && canUseFinalArt(serverPlayer)) {
            ServerLevel level = (ServerLevel) serverPlayer.level();
            Vec3 center = serverPlayer.position().add(0.0D, serverPlayer.getBbHeight() * 0.5D, 0.0D);
            level.playSound(null, center.x, center.y, center.z, SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 1.5F, 0.65F);
            level.playSound(null, center.x, center.y, center.z, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, 1.8F, 0.5F);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, center.x, center.y, center.z, 96, 4.5D, 2.0D, 4.5D, 0.2D);
            level.sendParticles(PowerParticleOption.create(ParticleTypes.DRAGON_BREATH, 1.0F), center.x, center.y, center.z, 72, 3.5D, 1.2D, 3.5D, 0.1D);
        }
    }

    public static void unleash(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer) || !canUseFinalArt(serverPlayer)) {
            return;
        }

        ServerLevel level = (ServerLevel) serverPlayer.level();
        Vec3 focalPoint = findFocalPoint(level, serverPlayer);

        level.playSound(null, focalPoint.x, focalPoint.y, focalPoint.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 2.5F, 0.5F);
        level.playSound(null, focalPoint.x, focalPoint.y, focalPoint.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 2.2F, 0.6F);

        // 启动客户端持续特效（裂隙、暗星、星雨、坍缩全部由 CosmicDescentFx 绘制），同一种子保证两端落点一致
        int waves = getMeteorWaves();
        int swordsPerWave = getSwordsPerWave();
        long seed = serverPlayer.getRandom().nextLong();
        RandomSource meteorRandom = RandomSource.create(seed);
        int fxHandle = FxSustained.start(level, new FxEventPacket(
                FxTypes.COSMIC_DESCENT,
                focalPoint,
                serverPlayer.getLookAngle(),
                (float) getExplosionRadius(),
                (float) getVortexRadius(),
                CosmicDescentPattern.pack(waves, swordsPerWave),
                seed,
                serverPlayer.getId(),
                new int[0]
        ), CosmicDescentPattern.duration(waves) + 1);

        pullTargetsToFocalPoint(level, serverPlayer, focalPoint);

        for (int wave = 0; wave < waves; wave++) {
            int waveIndex = wave;
            ServerTickScheduler.schedule(CosmicDescentPattern.waveTick(wave), () -> {
                if (serverPlayer.isAlive()) {
                    spawnMeteorWave(level, serverPlayer, focalPoint, waveIndex, swordsPerWave, meteorRandom);
                } else {
                    FxSustained.stop(fxHandle);
                }
            });
        }

        ServerTickScheduler.schedule(CosmicDescentPattern.COLLAPSE_TICK, () -> {
            if (serverPlayer.isAlive()) {
                triggerCoreCollapse(level, serverPlayer, focalPoint);
            } else {
                FxSustained.stop(fxHandle);
            }
        });
    }

    private static boolean canUseFinalArt(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        return NightfallDragonItemSupport.isNightfallDragon(stack)
                && NightfallDragonDefinitions.FORM_FINAL.equals(NightfallDragonDefinitions.getForm(stack));
    }

    private static Vec3 findFocalPoint(ServerLevel level, ServerPlayer player) {
        Vec3 start = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();
        double maxDist = getMaxTargetDistance();
        Vec3 end = start.add(look.scale(maxDist));

        List<LivingEntity> targets = SpecialEffectSupport.beamTargets(level, player, start, look, maxDist, 12.0D, 32);
        if (!targets.isEmpty()) {
            return SpecialEffectSupport.centerOf(targets.get(0));
        }

        return end;
    }

    private static void pullTargetsToFocalPoint(ServerLevel level, ServerPlayer player, Vec3 focalPoint) {
        List<LivingEntity> targets = SpecialEffectSupport.radialTargets(level, player, focalPoint, getVortexRadius());
        for (LivingEntity target : targets) {
            target.invulnerableTime = 0;
            SpecialEffectSupport.pullToward(target, focalPoint, 1.85D);
            target.setDeltaMovement(target.getDeltaMovement().add(0.0D, 0.35D, 0.0D));
            target.needsSync = true;
        }
    }

    private static void spawnMeteorWave(
            ServerLevel level,
            ServerPlayer player,
            Vec3 focalPoint,
            int waveIndex,
            int swordsPerWave,
            RandomSource meteorRandom
    ) {
        for (int s = 0; s < swordsPerWave; s++) {
            Vec3 meteorImpact = CosmicDescentPattern.impact(focalPoint, waveIndex, s, swordsPerWave, meteorRandom);
            Vec3 meteorOrigin = meteorImpact.add(0.0D, 32.0D, 0.0D);

            EntityAbstractSummonedSword sword = new EntityAbstractSummonedSword(SBEntityTypes.SUMMONED_SWORD, level);
            sword.setOwner(player);
            sword.setShooter(player);
            sword.setColor(waveIndex % 2 == 0 ? NightfallDragonDefinitions.FINAL_SUMMONED_SWORD_COLOR : NightfallDragonDefinitions.FINAL_VOID_PURPLE);
            sword.setDamage(0.0D);
            sword.setPierce((byte) 0);
            sword.setDelay(20);
            sword.setPos(meteorOrigin.x, meteorOrigin.y, meteorOrigin.z);
            sword.snapTo(meteorOrigin.x, meteorOrigin.y, meteorOrigin.z, 0.0F, -90.0F);
            sword.shoot(0.0D, -3.5D, 0.0D, 3.5F, 0.0F);
            level.addFreshEntity(sword);

            // 流星、落地闪光与冲击环由客户端 CosmicDescentFx 统一绘制
            level.playSound(null, meteorImpact.x, meteorImpact.y, meteorImpact.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.0F, 1.1F);

            AABB area = new AABB(meteorImpact.x - 12.0D, meteorImpact.y - 6.0D, meteorImpact.z - 12.0D, meteorImpact.x + 12.0D, meteorImpact.y + 6.0D, meteorImpact.z + 12.0D);
            List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class, area, target -> SlashBladeTargeting.canAttack(player, target));
            for (LivingEntity target : targets) {
                target.invulnerableTime = 0;
                target.hurtServer(level, level.damageSources().indirectMagic(player, player), getMeteorDamage());
                DemonicBloodParasite.applySummonedSwordMark(player, target);
            }
        }

        NightfallDragonScreenShakeEntity.spawn(level, focalPoint, 48.0F, 0.20F, 2, 10);
    }

    private static void triggerCoreCollapse(ServerLevel level, ServerPlayer player, Vec3 focalPoint) {
        level.playSound(null, focalPoint.x, focalPoint.y, focalPoint.z, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 3.0F, 0.5F);
        level.playSound(null, focalPoint.x, focalPoint.y, focalPoint.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 3.0F, 0.5F);
        NightfallDragonScreenShakeEntity.spawn(level, focalPoint, 96.0F, 0.35F, 5, 30);

        // 坍缩爆发、冲击波与三重环 24 道落雷均由客户端 CosmicDescentFx 统一绘制

        float baseDamage = NightfallDragonDefinitions.BASE_ATTACK_DAMAGE * getCollapsePanelMultiplier();
        List<LivingEntity> targets = SpecialEffectSupport.radialTargets(level, player, focalPoint, getExplosionRadius());
        for (LivingEntity target : targets) {
            target.invulnerableTime = 0;
            target.setAbsorptionAmount(0.0F);

            float damage = baseDamage + (float) (target.getMaxHealth() * COLLAPSE_MAX_HEALTH_RATIO);
            target.hurtServer(level, level.damageSources().indirectMagic(player, player), damage);

            if (target.isAlive() && target.getHealth() <= target.getMaxHealth() * 0.5F) {
                NightfallDragonFinalVisuals.spawnExecutionBurst(level, target);
                EntropyDissolutionLogic.executeFinal(target, player);
            }
        }
    }
}
