package qwq.qingyi.annihilationblade.nightfall_dragon.visual;

import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.PowerParticleOption;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import qwq.qingyi.annihilationblade.common.SpecialEffectSupport;

import java.util.HashMap;
import java.util.Map;

/**
 * 夜临玄龙终焉形态粒子与音效控制器（带单维度单 tick 粒子预算上限，防止高频招式过载）。
 */
public final class NightfallDragonFinalVisuals {
    private static final int MAX_PARTICLES_PER_LEVEL_TICK = 500;
    private static final Vec3 UP = new Vec3(0.0D, 1.0D, 0.0D);
    private static final Map<ResourceKey<Level>, ParticleBudget> PARTICLE_BUDGETS = new HashMap<>();

    private NightfallDragonFinalVisuals() {
    }

    private static ParticleOptions dragonBreath() {
        return PowerParticleOption.create(ParticleTypes.DRAGON_BREATH, 1.0F);
    }

    private static ParticleOptions flashWhite() {
        return ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFFFF);
    }

    public static void spawnPiercingBladeWave(ServerLevel level, Player player, Vec3 start, Vec3 end) {
        Vec3 delta = end.subtract(start);
        Vec3 forward = safe(delta, player.getLookAngle());
        Vec3 right = SpecialEffectSupport.rightOf(forward);
        double length = Math.max(1.0D, delta.length());
        Vec3 center = start.add(delta.scale(0.5D));
        int samples = Math.min(48, Math.max(18, (int) (length * 0.625D)));
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.2F, 1.08F);
        level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS, 1.1F, 0.62F);

        for (int i = 0; i <= samples; i++) {
            double t = i / (double) samples;
            Vec3 base = start.lerp(end, t);
            double width = 0.45D + t * 5.2D;
            double height = 0.25D + Math.sin(t * Math.PI) * 1.35D;
            double ripple = Math.sin(i * 0.62D) * (0.18D + t * 0.9D);
            Vec3 spine = base.add(UP.scale(height * 0.18D));
            sendParticles(level, ParticleTypes.END_ROD, spine.x, spine.y, spine.z, 1, 0.025D, 0.025D, 0.025D, 0.012D);
            sendParticles(level, ParticleTypes.REVERSE_PORTAL, spine.x, spine.y, spine.z, 2, 0.08D, 0.08D, 0.08D, 0.08D);

            Vec3 leftEdge = base.subtract(right.scale(width + ripple)).add(UP.scale(height));
            Vec3 rightEdge = base.add(right.scale(width - ripple)).add(UP.scale(height));
            sendParticles(level, ParticleTypes.SWEEP_ATTACK, leftEdge.x, leftEdge.y, leftEdge.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            sendParticles(level, ParticleTypes.SWEEP_ATTACK, rightEdge.x, rightEdge.y, rightEdge.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);

            if (i % 3 == 0) {
                spawnLine(level, leftEdge, rightEdge, dragonBreath(), 3);
            }

            if (i % 8 == 0) {
                Vec3 lowerLeft = base.subtract(right.scale(width * 0.55D)).add(UP.scale(-0.18D));
                Vec3 lowerRight = base.add(right.scale(width * 0.55D)).add(UP.scale(-0.18D));
                spawnLine(level, lowerLeft, leftEdge, ParticleTypes.SQUID_INK, 2);
                spawnLine(level, lowerRight, rightEdge, ParticleTypes.SQUID_INK, 2);
                sendParticles(level, ParticleTypes.SONIC_BOOM, spine.x, spine.y, spine.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
            }
        }

        sendParticles(level, flashWhite(), center.x, center.y, center.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
    }

    public static void spawnBladeOrbitBurst(ServerLevel level, ParticleOptions particle, Vec3 center, int count) {
        sendParticles(level, particle, center.x, center.y, center.z, Math.max(1, count / 2), 0.16D, 0.16D, 0.16D, 0.04D);
    }

    public static void spawnExecutionBurst(ServerLevel level, LivingEntity target) {
        Vec3 center = SpecialEffectSupport.centerOf(target);
        sendParticles(level, flashWhite(), center.x, center.y, center.z, 2, 0.0D, 0.0D, 0.0D, 0.0D);
        sendParticles(level, dragonBreath(), center.x, center.y, center.z, 60, 1.4D, 1.0D, 1.4D, 0.16D);
        sendParticles(level, ParticleTypes.END_ROD, center.x, center.y, center.z, 40, 1.0D, 0.8D, 1.0D, 0.1D);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.WITHER_DEATH, SoundSource.PLAYERS, 1.2F, 0.75F);
    }

    private static void spawnLine(ServerLevel level, Vec3 start, Vec3 end, ParticleOptions particle, int samples) {
        for (int i = 0; i <= samples; i++) {
            Vec3 pos = start.lerp(end, i / (double) samples);
            sendParticles(level, particle, pos.x, pos.y, pos.z, 1, 0.02D, 0.02D, 0.02D, 0.01D);
        }
    }

    private static void sendParticles(
            ServerLevel level,
            ParticleOptions particle,
            double x,
            double y,
            double z,
            int count,
            double xDist,
            double yDist,
            double zDist,
            double speed
    ) {
        int allowed = reserveParticles(level, count);
        if (allowed > 0) {
            level.sendParticles(particle, x, y, z, allowed, xDist, yDist, zDist, speed);
        }
    }

    private static int reserveParticles(ServerLevel level, int requested) {
        if (requested <= 0) {
            return 0;
        }

        ResourceKey<Level> key = level.dimension();
        long gameTime = level.getGameTime();
        ParticleBudget budget = PARTICLE_BUDGETS.computeIfAbsent(key, ignored -> new ParticleBudget());
        if (budget.tick != gameTime) {
            budget.tick = gameTime;
            budget.used = 0;
        }

        int remaining = MAX_PARTICLES_PER_LEVEL_TICK - budget.used;
        if (remaining <= 0) {
            return 0;
        }

        int allowed = Math.min(requested, remaining);
        budget.used += allowed;
        return allowed;
    }

    private static Vec3 safe(Vec3 vector, Vec3 fallback) {
        return vector.lengthSqr() < 1.0E-6D ? fallback.normalize() : vector.normalize();
    }

    private static final class ParticleBudget {
        private long tick = Long.MIN_VALUE;
        private int used;
    }
}
