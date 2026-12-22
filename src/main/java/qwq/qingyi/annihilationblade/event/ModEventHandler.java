package qwq.qingyi.annihilationblade.event;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import qwq.qingyi.annihilationblade.annihilation_blade.AnnihilationBladeDefinitions;
import qwq.qingyi.annihilationblade.annihilation_blade.logic.AnnihilationInputRouter;
import qwq.qingyi.annihilationblade.annihilation_blade.logic.TerminusLogic;
import qwq.qingyi.annihilationblade.annihilation_blade.logic.WorldRiftChain;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.CausalityCollapse;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.Dankong;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.PhantomJudgement;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.TerminusEcho;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.VoidDominion;
import qwq.qingyi.annihilationblade.blood_prison.logic.BloodPrisonLogic;
import qwq.qingyi.annihilationblade.common.BladeFlightManager;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;
import qwq.qingyi.annihilationblade.common.SlashBladeTargeting;
import qwq.qingyi.annihilationblade.common.SpecialEffectSupport;
import qwq.qingyi.annihilationblade.common.VoidRescueSupport;
import qwq.qingyi.annihilationblade.infinity_stellaris.logic.CosmicStringCutLogic;
import qwq.qingyi.annihilationblade.infinity_stellaris.logic.CurvatureRuptureLogic;
import qwq.qingyi.annihilationblade.infinity_stellaris.logic.EntropyDissolutionLogic;
import qwq.qingyi.annihilationblade.infinity_stellaris.logic.GammaThunderburstLogic;
import qwq.qingyi.annihilationblade.infinity_stellaris.logic.VacuumDecayCollapseLogic;
import qwq.qingyi.annihilationblade.registry.ModSpecialEffects;

/**
 * 湮灭之刃核心事件逻辑处理器（3.0 公共/服务端对齐版）。
 */
public final class ModEventHandler {
    private static final int INVENTORY_SCAN_INTERVAL = 10;
    private static final int BLADE_REFRESH_INTERVAL = 20;
    private static final String FLIGHT_TOKEN = "annihilation_blade";
    private static final Map<UUID, Boolean> HAS_BLADE_CACHE = new HashMap<>();
    private static final Map<UUID, Integer> LAST_BLADE_SCAN_TICK = new HashMap<>();

    private ModEventHandler() {
    }

    private static boolean isGodBlade(ItemStack stack) {
        return SpecialEffectSupport.isAnnihilationBlade(stack);
    }

    private static boolean hasBladeInInventory(Player player) {
        if (!isGodBlade(player.getMainHandItem()) && !isGodBlade(player.getOffhandItem())) {
            UUID id = player.getUUID();
            Integer lastScan = LAST_BLADE_SCAN_TICK.get(id);
            if (lastScan != null && player.tickCount >= lastScan && player.tickCount - lastScan < INVENTORY_SCAN_INTERVAL) {
                return HAS_BLADE_CACHE.getOrDefault(id, false);
            }

            for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
                if (isGodBlade(stack)) {
                    cacheBladeState(player, true);
                    return true;
                }
            }

            cacheBladeState(player, false);
            return false;
        } else {
            cacheBladeState(player, true);
            return true;
        }
    }

    private static void cacheBladeState(Player player, boolean hasBlade) {
        UUID id = player.getUUID();
        HAS_BLADE_CACHE.put(id, hasBlade);
        LAST_BLADE_SCAN_TICK.put(id, player.tickCount);
    }

    private static void refreshBladeGrowthData(Player player) {
        refreshBladeGrowthData(player.getMainHandItem(), player);
        refreshBladeGrowthData(player.getOffhandItem(), player);

        for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
            refreshBladeGrowthData(stack, player);
        }
    }

    private static void refreshBladeGrowthData(ItemStack stack, Player player) {
        if (isGodBlade(stack)) {
            AnnihilationBladeDefinitions.ensureStats(stack, player.level());
        }
    }

    /** 生物受击伤害前置回调：断空关闭时触发独立单链裂界并钳制首击免红尸。 */
    public static float onHurt(LivingEntity target, DamageSource damageSource, float amount) {
        if (TerminusLogic.isExecuting() || WorldRiftChain.isExecutingChain()) {
            return amount;
        }
        if (BloodPrisonLogic.isPhantomBurstDamage(target)
                || EntropyDissolutionLogic.isInternalExecution(target)
                || CosmicStringCutLogic.isInternalDamage(target)
                || GammaThunderburstLogic.isInternalDamage(target)
                || CurvatureRuptureLogic.isInternalDamage(target)
                || VacuumDecayCollapseLogic.isInternalDamage(target)) {
            return amount;
        }

        Entity source = damageSource.getEntity();
        Entity directSource = damageSource.getDirectEntity();
        if (source instanceof ServerPlayer player && SlashBladeTargeting.canAttack(player, target)) {
            boolean isDirect = directSource == player && "player".equals(damageSource.getMsgId());
            boolean isSlashEntity = directSource != null && directSource.getType().toString().contains("slashblade");
            if (isDirect || isSlashEntity) {
                ItemStack main = player.getMainHandItem();
                ItemStack off = player.getOffhandItem();
                ISlashBladeState mainState = SlashBladeStateSupport.state(main).orElse(null);
                ISlashBladeState state = (mainState != null && !mainState.isBroken() && !mainState.isSealed()
                        && mainState.hasSpecialEffect(ModSpecialEffects.WORLD_RIFT_ID))
                        ? mainState
                        : (!isDirect ? SlashBladeStateSupport.state(off).orElse(null) : null);
                if (state != null
                        && !state.isBroken()
                        && !state.isSealed()
                        && state.hasSpecialEffect(ModSpecialEffects.WORLD_RIFT_ID)
                        && !Dankong.isActive(player)
                        && Dankong.isDisabledFor(player, state)
                        && target.level() instanceof ServerLevel level) {
                    return WorldRiftChain.tryTriggerFromHit(level, player, target, amount);
                }
            }
        }
        return amount;
    }

    /** 持有湮灭之刃误伤不可攻击目标时拦截伤害（HIGHEST）。 */
    public static boolean shouldCancelGodBladeAttack(LivingEntity target, DamageSource damageSource) {
        return damageSource.getEntity() instanceof Player player
                && isGodBlade(player.getMainHandItem())
                && !SlashBladeTargeting.canAttack(player, target);
    }

    /**
     * 3.0 绝对庇护 + 归墟回响因果反噬 + 断空定格防偷杀（HIGHEST）。
     * 返回 {@code true} 表示取消本次来袭伤害。
     */
    public static boolean shouldCancelLivingAttack(LivingEntity target, DamageSource source, float amount) {
        if (target.level().isClientSide()) {
            return false;
        }
        if (target instanceof ServerPlayer player) {
            if (hasBladeInInventory(player)) {
                TerminusEcho.onAbsorbedAttack(player, source, amount, null, false);
                return true;
            }
            return TerminusEcho.tryInterceptExternalAttack(player, source, amount);
        }
        // 断空滞留定格态保护：非终焉处决执行栈内，拦截对断空定格目标的外部偷杀与玩家残留刀光波及，0 红尸泄漏
        if (!TerminusLogic.isExecuting()) {
            if (Dankong.isEntityHeldByDankong(target.getUUID())) {
                return true;
            }
            if (source.getEntity() instanceof ServerPlayer attacker
                    && (Dankong.isActive(attacker) || AnnihilationInputRouter.isPendingDankongWindow(attacker))) {
                return true;
            }
        }
        return false;
    }

    /** 背包持有湮灭之刃时拦截死亡事件并回满生命（HIGHEST）。 */
    public static boolean shouldCancelLivingDeath(LivingEntity target) {
        if (!target.level().isClientSide() && target instanceof Player player && hasBladeInInventory(player)) {
            player.setHealth(player.getMaxHealth());
            return true;
        }
        return false;
    }

    public static void onPlayerTick(Player player) {
        if (!player.level().isClientSide()) {
            boolean hasBlade = hasBladeInInventory(player);
            if (hasBlade && player.tickCount % BLADE_REFRESH_INTERVAL == 0) {
                refreshBladeGrowthData(player);
            }

            if (hasBlade) {
                if (player.getHealth() < player.getMaxHealth()) {
                    player.setHealth(player.getMaxHealth());
                }

                player.getFoodData().setFoodLevel(20);
                player.getFoodData().setSaturation(20.0F);
                BladeFlightManager.syncToken(player, FLIGHT_TOKEN, true);
                VoidRescueSupport.rescueIfInVoid(player);
            } else {
                BladeFlightManager.syncToken(player, FLIGHT_TOKEN, false);
            }
        }
    }

    public static void onPlayerLogout(Player player) {
        clearPlayerState(player);
        Dankong.clearBlinkMode(player.getUUID());
    }

    public static void onPlayerChangedDimension(Player player) {
        clearPlayerState(player);
    }

    public static void onPlayerRespawnOrClone(Player player) {
        if (player == null) {
            return;
        }
        UUID id = player.getUUID();
        HAS_BLADE_CACHE.remove(id);
        LAST_BLADE_SCAN_TICK.remove(id);
    }

    public static void onServerStopping() {
        HAS_BLADE_CACHE.clear();
        LAST_BLADE_SCAN_TICK.clear();
    }

    private static void clearPlayerState(Player player) {
        UUID id = player.getUUID();
        HAS_BLADE_CACHE.remove(id);
        LAST_BLADE_SCAN_TICK.remove(id);
        AnnihilationInputRouter.clearPlayer(id);
        Dankong.clearPlayer(id);
        WorldRiftChain.clearPlayer(id);
        TerminusEcho.clearPlayer(id);
        PhantomJudgement.clearPlayer(player.level(), id);
        CausalityCollapse.clearPlayer(id);
        VoidDominion.clearPlayer(id);
    }
}
