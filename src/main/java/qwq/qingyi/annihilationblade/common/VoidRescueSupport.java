package qwq.qingyi.annihilationblade.common;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * 维度自适应虚空救助工具（MC 26.1.2 适配版，使用 {@link Level#getMinY()} / {@link Level#getMaxY()}）。
 * <p>
 * 供「湮灭之刃」「无尽星空」「萝莉之刃」「魔龙夜陨」共享使用：
 * <ul>
 *   <li>下界等带基岩顶盖维度优先在顶盖下方扫描安全无流体双格空腔；</li>
 *   <li>主世界/末地等无顶盖维度安全送回最高建筑高度并拉起飞行态。</li>
 * </ul>
 */
public final class VoidRescueSupport {
    private VoidRescueSupport() {
    }

    public static boolean rescueIfInVoid(Player player) {
        if (player == null || player.level().isClientSide()) {
            return false;
        }
        int minBuildY = player.level().getMinY();
        if (player.getY() >= (double) minBuildY) {
            return false;
        }

        double targetY = resolveVoidRescueY(player);
        player.teleportTo(player.getX(), targetY, player.getZ());
        player.setDeltaMovement(0.0, 0.0, 0.0);
        player.resetFallDistance();
        if (!player.getAbilities().flying && (player.getAbilities().mayfly || player.isCreative() || player.isSpectator())) {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        }
        return true;
    }

    public static double resolveVoidRescueY(Player player) {
        Level level = player.level();
        if (!level.dimensionType().hasCeiling()) {
            return level.getMaxY();
        }

        int minY = level.getMinY() + 8;
        int maxSafeY = Math.max(minY, level.getMinY() + level.dimensionType().logicalHeight() - 12);
        int preferredY = Math.min(maxSafeY, Math.max(minY, level.getMinY() + 64));
        BlockPos base = BlockPos.containing(player.getX(), preferredY, player.getZ());

        for (int offset = 0; offset <= maxSafeY - minY; offset++) {
            int up = preferredY + offset;
            if (up <= maxSafeY && isDryAirHeadroom(level, base.atY(up))) {
                return up;
            }
            int down = preferredY - offset;
            if (offset > 0 && down >= minY && isDryAirHeadroom(level, base.atY(down))) {
                return down;
            }
        }

        for (int offset = 0; offset <= maxSafeY - minY; offset++) {
            int up = preferredY + offset;
            if (up <= maxSafeY && isAirHeadroom(level, base.atY(up))) {
                return up;
            }
            int down = preferredY - offset;
            if (offset > 0 && down >= minY && isAirHeadroom(level, base.atY(down))) {
                return down;
            }
        }
        return preferredY;
    }

    private static boolean isDryAirHeadroom(Level level, BlockPos feet) {
        return isAirHeadroom(level, feet)
                && level.getFluidState(feet).isEmpty()
                && level.getFluidState(feet.above()).isEmpty();
    }

    private static boolean isAirHeadroom(Level level, BlockPos feet) {
        return level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty();
    }
}
