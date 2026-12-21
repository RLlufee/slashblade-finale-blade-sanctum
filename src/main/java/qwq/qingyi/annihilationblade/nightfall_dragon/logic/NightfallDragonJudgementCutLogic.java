package qwq.qingyi.annihilationblade.nightfall_dragon.logic;

import mods.flammpfeil.slashblade.entity.EntityJudgementCut;
import mods.flammpfeil.slashblade.init.SBEntityTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import qwq.qingyi.annihilationblade.common.ServerTickScheduler;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;
import qwq.qingyi.annihilationblade.common.SlashBladeTargeting;
import qwq.qingyi.annihilationblade.common.SpecialEffectSupport;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions;
import qwq.qingyi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import qwq.qingyi.annihilationblade.render.FxEvents;
import qwq.qingyi.annihilationblade.render.FxSustained;
import qwq.qingyi.annihilationblade.render.FxTypes;
import qwq.qingyi.annihilationblade.render.network.FxEventPacket;

import java.util.ArrayList;
import java.util.List;

/**
 * 夜临玄龙封印形态 SA 逻辑：在周身目标脚下或地面连续展开带紫电的暗夜次元斩。
 */
public final class NightfallDragonJudgementCutLogic {
    private static final int RANDOM_POSITION_ATTEMPTS = 16;
    private static final int TOTAL_RANDOM_POSITION_ATTEMPTS = 320;

    private NightfallDragonJudgementCutLogic() {
    }

    private static double getRadius() {
        return ModConfig.COMMON.nightfallDragon.judgementCutRange.getValue();
    }

    private static int getTotalCuts() {
        return ModConfig.COMMON.nightfallDragon.judgementCutTotalCuts.getValue();
    }

    private static int getIntervalTicks() {
        return ModConfig.COMMON.nightfallDragon.judgementCutIntervalTicks.getValue();
    }

    private static double getDamage() {
        return ModConfig.COMMON.nightfallDragon.judgementCutDamage.getValue();
    }

    private static float getScale() {
        return (float) ModConfig.COMMON.nightfallDragon.judgementCutScale.getValue();
    }

    public static void prepareCast(Player player) {
        if (player instanceof ServerPlayer serverPlayer && canUseSealedArt(serverPlayer)) {
            ServerLevel level = (ServerLevel) serverPlayer.level();
            Vec3 center = serverPlayer.position().add(0.0D, serverPlayer.getBbHeight() * 0.5D, 0.0D);
            level.sendParticles(ParticleTypes.REVERSE_PORTAL, center.x, center.y, center.z, 18, 1.2D, 0.45D, 1.2D, 0.08D);
            level.playSound(null, center.x, center.y, center.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 0.75F);
        }
    }

    public static void unleash(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer) || !canUseSealedArt(serverPlayer)) {
            return;
        }

        ServerLevel level = (ServerLevel) serverPlayer.level();
        List<CutAnchor> anchors = collectAnchors(level, serverPlayer);
        Vec3 center = serverPlayer.position().add(0.0D, serverPlayer.getBbHeight() * 0.5D, 0.0D);
        level.playSound(null, center.x, center.y, center.z, SoundEvents.END_PORTAL_FRAME_FILL, SoundSource.PLAYERS, 1.3F, 0.55F);

        // 启动客户端持续特效：夜陨法阵、次元边界与「次元斩·终」碎裂终幕（JudgementDomainFx）
        int interval = getIntervalTicks();
        int duration = Math.max(1, (anchors.size() - 1) * interval) + 2;
        int fxHandle = FxSustained.start(level, new FxEventPacket(
                FxTypes.JUDGEMENT_DOMAIN,
                serverPlayer.position(),
                serverPlayer.getLookAngle(),
                (float) getRadius(),
                getScale(),
                anchors.size(),
                serverPlayer.getRandom().nextLong(),
                serverPlayer.getId(),
                new int[0]
        ), duration);

        for (int i = 0; i < anchors.size(); i++) {
            int index = i;
            ServerTickScheduler.schedule(index * interval, () -> spawnScheduledCut(serverPlayer, anchors.get(index), index, fxHandle));
        }
    }

    private static boolean canUseSealedArt(ServerPlayer player) {
        ItemStack stack = player.getMainHandItem();
        return NightfallDragonItemSupport.isNightfallDragon(stack)
                && NightfallDragonDefinitions.FORM_SEALED.equals(NightfallDragonDefinitions.getForm(stack));
    }

    private static List<CutAnchor> collectAnchors(ServerLevel level, ServerPlayer player) {
        int totalCuts = getTotalCuts();
        double radius = getRadius();
        List<CutAnchor> anchors = new ArrayList<>(totalCuts);
        Vec3 center = player.position();

        List<LivingEntity> targets = SpecialEffectSupport.radialTargets(level, player, center, radius);
        for (LivingEntity target : targets) {
            anchors.add(CutAnchor.target(target.getId(), target.position()));
            if (anchors.size() >= totalCuts) {
                return anchors;
            }
        }

        RandomSource random = player.getRandom();
        int attempts = 0;
        while (anchors.size() < totalCuts && attempts++ < TOTAL_RANDOM_POSITION_ATTEMPTS) {
            Vec3 position = randomPosition(level, player, random);
            if (position != null) {
                anchors.add(CutAnchor.fixed(position));
            }
        }

        Vec3 fallback = findNearbyFloor(level, player.getX(), player.getY(), player.getZ());
        while (anchors.size() < totalCuts && fallback != null) {
            anchors.add(CutAnchor.fixed(fallback));
        }

        return anchors;
    }

    private static Vec3 randomPosition(ServerLevel level, ServerPlayer player, RandomSource random) {
        double radius = getRadius();
        for (int attempt = 0; attempt < RANDOM_POSITION_ATTEMPTS; attempt++) {
            double distance = radius * Math.sqrt(random.nextDouble());
            double angle = random.nextDouble() * Math.PI * 2.0D;
            double x = player.getX() + Math.cos(angle) * distance;
            double z = player.getZ() + Math.sin(angle) * distance;
            Vec3 position = findNearbyFloor(level, x, player.getY(), z);
            if (position != null) {
                return position;
            }
        }

        return null;
    }

    private static Vec3 findNearbyFloor(ServerLevel level, double x, double baseY, double z) {
        BlockPos origin = BlockPos.containing(x, baseY, z);
        for (int dy = 0; dy >= -10; dy--) {
            BlockPos floor = origin.offset(0, dy, 0);
            if (hasClearCutSpace(level, floor)) {
                return new Vec3(x, floor.getY() + 1.0D, z);
            }
        }

        for (int dy = 1; dy <= 8; dy++) {
            BlockPos floor = origin.offset(0, dy, 0);
            if (hasClearCutSpace(level, floor)) {
                return new Vec3(x, floor.getY() + 1.0D, z);
            }
        }

        return null;
    }

    private static boolean hasClearCutSpace(ServerLevel level, BlockPos floor) {
        BlockState floorState = level.getBlockState(floor);
        if (!floorState.getFluidState().isEmpty() || !floorState.isFaceSturdy(level, floor, Direction.UP)) {
            return false;
        }

        for (int height = 1; height <= 3; height++) {
            BlockPos space = floor.above(height);
            BlockState state = level.getBlockState(space);
            if (!state.getFluidState().isEmpty() || !state.getCollisionShape(level, space).isEmpty()) {
                return false;
            }
        }

        return true;
    }

    private static void spawnScheduledCut(ServerPlayer player, CutAnchor anchor, int index, int fxHandle) {
        if (!player.isAlive() || !canUseSealedArt(player)) {
            FxSustained.stop(fxHandle);
            return;
        }

        ServerLevel level = (ServerLevel) player.level();
        Vec3 position = resolveAnchor(level, player, anchor);
        if (position == null) {
            return;
        }

        spawnJudgementCut(level, player, position, index);
    }

    private static Vec3 resolveAnchor(ServerLevel level, ServerPlayer player, CutAnchor anchor) {
        if (anchor.targetId >= 0 && level.getEntity(anchor.targetId) instanceof LivingEntity target && SlashBladeTargeting.canAttack(player, target)) {
            return target.position();
        }

        return anchor.position;
    }

    private static void spawnJudgementCut(ServerLevel level, ServerPlayer player, Vec3 position, int index) {
        EntityJudgementCut cut = new EntityJudgementCut(SBEntityTypes.JUDGEMENT_CUT, level);
        cut.setOwner(player);
        cut.setShooter(player);
        int color = SlashBladeStateSupport.state(player.getMainHandItem())
                .map(state -> state.getColorCode())
                .orElse(NightfallDragonDefinitions.SEALED_SUMMONED_SWORD_COLOR);
        cut.setColor(color);
        cut.setDamage(getDamage());
        cut.setLifetime(20);
        cut.setRank(getScale());
        cut.setIsCritical(index % 3 == 0);
        cut.setNoGravity(true);
        cut.setPos(position.x, position.y + 0.15D, position.z);

        level.addFreshEntity(cut);

        // 切痕、空间裂片与紫电由客户端 JudgementCutFx 绘制；种子低 24 位携带刀色，高 32 位为随机种子
        long seed = ((long) player.getRandom().nextInt() << 32) | (color & 0xFFFFFFL);
        FxEvents.send(level, new FxEventPacket(
                FxTypes.JUDGEMENT_CUT,
                position,
                Vec3.ZERO,
                getScale(),
                1.0F,
                index,
                seed,
                player.getId(),
                new int[0]
        ));
        level.playSound(null, position.x, position.y, position.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.45F, 0.85F + index % 4 * 0.08F);
    }

    private record CutAnchor(int targetId, Vec3 position) {
        private static CutAnchor target(int targetId, Vec3 position) {
            return new CutAnchor(targetId, position);
        }

        private static CutAnchor fixed(Vec3 position) {
            return new CutAnchor(-1, position);
        }
    }
}
