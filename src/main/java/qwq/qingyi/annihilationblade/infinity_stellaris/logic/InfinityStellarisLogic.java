package qwq.qingyi.annihilationblade.infinity_stellaris.logic;

import java.util.UUID;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import qwq.qingyi.annihilationblade.common.BladeFlightManager;
import qwq.qingyi.annihilationblade.common.SlashBladeTargeting;
import qwq.qingyi.annihilationblade.common.VoidRescueSupport;
import qwq.qingyi.annihilationblade.infinity_stellaris.InfinityStellarisDefinitions;
import qwq.qingyi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;

/**
 * 无尽星空常驻护主、跨刀共享飞行、维度安全虚空救助、主手友伤拦截与生命周期清理中枢（MC 26.1.2 适配版）。
 * <p>
 * 已彻底移除旧版每 2 tick 发送 9 粒服务端龙息/附魔/末地烛的粒子海（由纯客户端浑天仪星翼接管）。
 */
public final class InfinityStellarisLogic {
    private static final int BLADE_REFRESH_INTERVAL = 20;
    private static final String FLIGHT_TOKEN = "infinity_stellaris";

    private InfinityStellarisLogic() {
    }

    /** 对应 HIGHEST 优先级 LivingIncomingDamageEvent（护主免伤 + 主手/拔刀实体友伤拦截）。 */
    public static boolean shouldCancelIncomingDamage(LivingEntity target, DamageSource source) {
        if (target == null || target.level().isClientSide()) {
            return false;
        }
        if (target instanceof Player defender && InfinityStellarisItemSupport.hasInfinityStellarisInInventory(defender)) {
            restoreFinalWeaponBearer(defender);
            return true;
        }
        if (source != null
                && source.getEntity() instanceof Player attacker
                && (InfinityStellarisItemSupport.isMainHandInfinityStellaris(attacker)
                || InfinityStellarisItemSupport.isInfinitySlashEntityAttack(attacker, source.getDirectEntity()))
                && !SlashBladeTargeting.canAttack(attacker, target)) {
            return true;
        }
        return false;
    }

    /** 兼容旧单参签名。 */
    public static boolean shouldCancelIncomingDamage(LivingEntity target) {
        return shouldCancelIncomingDamage(target, null);
    }

    /** 对应 HIGHEST 优先级 LivingDamagePre 兜底取消扣血。 */
    public static boolean shouldCancelLivingHurt(LivingEntity target) {
        if (target != null && !target.level().isClientSide()
                && target instanceof Player player
                && InfinityStellarisItemSupport.hasInfinityStellarisInInventory(player)) {
            restoreFinalWeaponBearer(player);
            return true;
        }
        return false;
    }

    /** 对应 HIGHEST 优先级 LivingDeathEvent。 */
    public static boolean shouldCancelDeath(LivingEntity target) {
        if (target != null && !target.level().isClientSide()
                && target instanceof Player player
                && InfinityStellarisItemSupport.hasInfinityStellarisInInventory(player)) {
            restoreFinalWeaponBearer(player);
            return true;
        }
        return false;
    }

    public static void onPlayerTick(Player player) {
        if (player == null || player.level().isClientSide()) {
            return;
        }
        boolean holding = InfinityStellarisItemSupport.isHoldingInfinityStellaris(player);
        boolean inInventory = InfinityStellarisItemSupport.hasInfinityStellarisInInventory(player);

        if (holding && player.tickCount % BLADE_REFRESH_INTERVAL == 0) {
            refreshHeldStats(player);
        }

        if (inInventory) {
            if (player.getHealth() < player.getMaxHealth()) {
                player.setHealth(player.getMaxHealth());
            }
            player.getFoodData().setFoodLevel(20);
            player.getFoodData().setSaturation(20.0F);
            player.fallDistance = 0.0;
            BladeFlightManager.syncToken(player, FLIGHT_TOKEN, true);
            VoidRescueSupport.rescueIfInVoid(player);
        } else {
            BladeFlightManager.syncToken(player, FLIGHT_TOKEN, false);
        }
    }

    public static void onPlayerLogout(Player player) {
        if (player != null && !player.level().isClientSide()) {
            clearPlayer(player);
        }
    }

    public static void onPlayerChangedDimension(Player player) {
        if (player != null && !player.level().isClientSide()) {
            // 跨维仅清背包缓存与技能状态，不关闭 BladeFlightManager 飞行防止过传送门断飞坠落
            clearPlayer(player);
        }
    }

    public static void onPlayerRespawnOrClone(Player player) {
        if (player != null && !player.level().isClientSide()) {
            InfinityStellarisItemSupport.clearCache(player.getUUID());
        }
    }

    public static void onServerStopping() {
        InfinityStellarisItemSupport.clearAllCaches();
        EntropyDissolutionLogic.clearAll();
        CosmicStringCutLogic.clearAll();
        GammaThunderburstLogic.clearAll();
        CurvatureRuptureLogic.clearAll();
        VacuumDecayCollapseLogic.clearAll();
    }

    private static void refreshHeldStats(Player player) {
        if (InfinityStellarisItemSupport.isInfinityStellaris(player.getMainHandItem())) {
            InfinityStellarisDefinitions.ensureStats(player.getMainHandItem(), player.level());
        }
        if (InfinityStellarisItemSupport.isInfinityStellaris(player.getOffhandItem())) {
            InfinityStellarisDefinitions.ensureStats(player.getOffhandItem(), player.level());
        }
    }

    private static void clearPlayer(Player player) {
        UUID id = player.getUUID();
        InfinityStellarisItemSupport.clearCache(id);
        EntropyDissolutionLogic.clearPlayer(id);
        CosmicStringCutLogic.clearPlayer(player);
        GammaThunderburstLogic.clearPlayer(id);
        CurvatureRuptureLogic.clearPlayer(player);
        VacuumDecayCollapseLogic.clearPlayer(id);
    }

    private static void restoreFinalWeaponBearer(Player player) {
        player.invulnerableTime = Math.max(player.invulnerableTime, 20);
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        player.getFoodData().setSaturation(20.0F);
        player.deathTime = 0;
    }
}
