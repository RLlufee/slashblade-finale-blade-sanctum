package qwq.qingyi.annihilationblade.infinity_stellaris.item;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.entity.IShootable;
import net.minecraft.resources.Identifier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;
import qwq.qingyi.annihilationblade.infinity_stellaris.InfinityStellarisDefinitions;

/**
 * 无尽星空物品识别、服务端 10 tick 背包缓存以及 SE / SA 独立拆装判定工具（MC 26.1.2 适配版）。
 */
public final class InfinityStellarisItemSupport {
    private static final int INVENTORY_SCAN_INTERVAL = 10;
    private static final Identifier ENTROPY_DISSOLUTION = AnnihilationBladeex.prefix("entropy_dissolution");
    private static final Identifier CURVATURE_RUPTURE = AnnihilationBladeex.prefix("curvature_rupture");
    private static final Identifier GAMMA_THUNDERBURST = AnnihilationBladeex.prefix("gamma_thunderburst");
    private static final Identifier COSMIC_STRING_CUT = AnnihilationBladeex.prefix("cosmic_string_cut");

    private static final Map<UUID, Boolean> HAS_BLADE_CACHE = new HashMap<>();
    private static final Map<UUID, Integer> LAST_BLADE_SCAN_TICK = new HashMap<>();

    private InfinityStellarisItemSupport() {
    }

    public static boolean isInfinityStellaris(ItemStack stack) {
        if (!SlashBladeStateSupport.isSlashBlade(stack)) {
            return false;
        }
        return InfinityStellarisDefinitions.DESCRIPTION_ID.equals(SlashBladeStateSupport.translationKey(stack))
                || SlashBladeStateSupport.state(stack)
                .map(state -> InfinityStellarisDefinitions.DESCRIPTION_ID.equals(state.getTranslationKey())
                        || hasInfinitySpecialEffects(state.getSpecialEffects()))
                .orElse(false);
    }

    private static boolean hasInfinitySpecialEffects(Collection<Identifier> specialEffects) {
        return specialEffects.contains(ENTROPY_DISSOLUTION)
                && specialEffects.contains(CURVATURE_RUPTURE)
                && specialEffects.contains(GAMMA_THUNDERBURST)
                && specialEffects.contains(COSMIC_STRING_CUT);
    }

    /** 严格判定主手是否持有无尽星空（用于近战攻击校验与主手友伤拦截，堵死副手越权）。 */
    public static boolean isMainHandInfinityStellaris(LivingEntity entity) {
        return entity != null && isInfinityStellaris(entity.getMainHandItem());
    }

    public static boolean isHoldingInfinityStellaris(LivingEntity entity) {
        return entity != null && (isInfinityStellaris(entity.getMainHandItem()) || isInfinityStellaris(entity.getOffhandItem()));
    }

    /**
     * 检测玩家背包中是否携带无尽星空。
     * 服务端自动启用 10 tick 扫描缓存（带 {@code tickCount >= lastScan} 防切档/重生锁死），主副手命中立即短路。
     */
    public static boolean hasInfinityStellarisInInventory(Player player) {
        if (player == null) {
            return false;
        }
        if (isHoldingInfinityStellaris(player)) {
            if (!player.level().isClientSide()) {
                cacheBladeState(player, true);
            }
            return true;
        }

        if (!player.level().isClientSide()) {
            UUID id = player.getUUID();
            Integer lastScan = LAST_BLADE_SCAN_TICK.get(id);
            if (lastScan != null && player.tickCount >= lastScan && player.tickCount - lastScan < INVENTORY_SCAN_INTERVAL) {
                return HAS_BLADE_CACHE.getOrDefault(id, false);
            }
            boolean found = scanInventory(player);
            cacheBladeState(player, found);
            return found;
        }

        return scanInventory(player);
    }

    private static boolean scanInventory(Player player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (isInfinityStellaris(player.getInventory().getItem(i))) {
                return true;
            }
        }
        return false;
    }

    private static void cacheBladeState(Player player, boolean hasBlade) {
        UUID id = player.getUUID();
        HAS_BLADE_CACHE.put(id, hasBlade);
        LAST_BLADE_SCAN_TICK.put(id, player.tickCount);
    }

    public static void clearCache(UUID playerId) {
        if (playerId != null) {
            HAS_BLADE_CACHE.remove(playerId);
            LAST_BLADE_SCAN_TICK.remove(playerId);
        }
    }

    public static void clearAllCaches() {
        HAS_BLADE_CACHE.clear();
        LAST_BLADE_SCAN_TICK.clear();
    }

    public static ItemStack heldInfinityStellaris(LivingEntity entity) {
        if (entity == null) {
            return ItemStack.EMPTY;
        }
        ItemStack mainHand = entity.getMainHandItem();
        if (isInfinityStellaris(mainHand)) {
            return mainHand;
        }

        ItemStack offHand = entity.getOffhandItem();
        return isInfinityStellaris(offHand) ? offHand : ItemStack.EMPTY;
    }

    /** 严格判定主手直接近战攻击（要求 directEntity == player 且来源为 player 攻击）。 */
    public static boolean isDirectInfinityAttack(Player player, DamageSource source) {
        return isMainHandInfinityStellaris(player)
                && source != null
                && source.getDirectEntity() == player
                && "player".equals(source.getMsgId());
    }

    public static boolean isInfinitySlashEntityAttack(Player player, Entity directSource) {
        return isSlashBladeEntity(directSource) && isHoldingInfinityStellaris(player);
    }

    public static boolean isSlashBladeEntity(Entity entity) {
        return entity != null && (entity.getType().toString().contains("slashblade") || entity instanceof IShootable);
    }

    /** 校验单把拔刀剑是否处于有效态（未破损、未封印）且挂载指定 SE。 */
    public static boolean hasActiveSpecialEffect(ItemStack stack, Identifier seId) {
        if (seId == null || !SlashBladeStateSupport.isSlashBlade(stack)) {
            return false;
        }
        return SlashBladeStateSupport.state(stack)
                .map(state -> !state.isBroken() && !state.isSealed() && state.hasSpecialEffect(seId))
                .orElse(false);
    }

    public static boolean isInfinityBladeWithActiveSe(ItemStack stack, Identifier seId) {
        return isInfinityStellaris(stack) && hasActiveSpecialEffect(stack, seId);
    }

    public static boolean isInfinityAttackWithActiveSe(
            Player player,
            DamageSource source,
            Entity directSource,
            Identifier seId,
            boolean allowInternalSeSkill
    ) {
        return matchesAttackActiveSe(player, source, directSource, seId, allowInternalSeSkill, true);
    }

    public static boolean isSlashAttackWithActiveSe(
            Player player,
            DamageSource source,
            Entity directSource,
            Identifier seId,
            boolean allowInternalSeSkill
    ) {
        return matchesAttackActiveSe(player, source, directSource, seId, allowInternalSeSkill, false);
    }

    private static boolean matchesAttackActiveSe(
            Player player,
            DamageSource source,
            Entity directSource,
            Identifier seId,
            boolean allowInternalSeSkill,
            boolean requireInfinityBlade
    ) {
        if (player == null || source == null || seId == null) {
            return false;
        }
        boolean isDirectMelee = directSource == player && "player".equals(source.getMsgId());
        if (isDirectMelee) {
            ItemStack main = player.getMainHandItem();
            return requireInfinityBlade ? isInfinityBladeWithActiveSe(main, seId) : hasActiveSpecialEffect(main, seId);
        }
        if (isSlashBladeEntity(directSource) || allowInternalSeSkill) {
            ItemStack main = player.getMainHandItem();
            ItemStack off = player.getOffhandItem();
            return requireInfinityBlade
                    ? (isInfinityBladeWithActiveSe(main, seId) || isInfinityBladeWithActiveSe(off, seId))
                    : (hasActiveSpecialEffect(main, seId) || hasActiveSpecialEffect(off, seId));
        }
        return false;
    }

    public static boolean hasActiveSlashArt(ItemStack stack, Identifier saId) {
        if (saId == null || !SlashBladeStateSupport.isSlashBlade(stack)) {
            return false;
        }
        return SlashBladeStateSupport.state(stack)
                .map(state -> !state.isBroken() && !state.isSealed() && saId.equals(state.getSlashArtsKey()))
                .orElse(false);
    }

    public static boolean isHoldingActiveSpecialEffect(LivingEntity entity, Identifier seId) {
        if (entity == null || seId == null) {
            return false;
        }
        return hasActiveSpecialEffect(entity.getMainHandItem(), seId)
                || hasActiveSpecialEffect(entity.getOffhandItem(), seId);
    }

    public static Optional<ISlashBladeState> findHeldActiveSpecialEffect(LivingEntity entity, Identifier seId) {
        if (entity == null || seId == null) {
            return Optional.empty();
        }
        Optional<ISlashBladeState> main = activeSpecialEffectState(entity.getMainHandItem(), seId);
        if (main.isPresent()) {
            return main;
        }
        return activeSpecialEffectState(entity.getOffhandItem(), seId);
    }

    public static Optional<ISlashBladeState> resolveAttackSpecialEffect(
            Player player, DamageSource source, Entity directSource, Identifier seId
    ) {
        if (player == null || source == null || seId == null) {
            return Optional.empty();
        }
        boolean isDirectMelee = directSource == player && "player".equals(source.getMsgId());
        boolean isSlashEntity = isSlashBladeEntity(directSource);
        if (!isDirectMelee && !isSlashEntity) {
            return Optional.empty();
        }

        Optional<ISlashBladeState> main = activeSpecialEffectState(player.getMainHandItem(), seId);
        if (main.isPresent()) {
            return main;
        }
        if (!isDirectMelee) {
            return activeSpecialEffectState(player.getOffhandItem(), seId);
        }
        return Optional.empty();
    }

    public static ItemStack findHeldActiveSlashArtBlade(LivingEntity entity, Identifier saId) {
        if (entity == null || saId == null) {
            return ItemStack.EMPTY;
        }
        if (hasActiveSlashArt(entity.getMainHandItem(), saId)) {
            return entity.getMainHandItem();
        }
        if (hasActiveSlashArt(entity.getOffhandItem(), saId)) {
            return entity.getOffhandItem();
        }
        return ItemStack.EMPTY;
    }

    private static Optional<ISlashBladeState> activeSpecialEffectState(ItemStack stack, Identifier seId) {
        return SlashBladeStateSupport.state(stack)
                .filter(state -> !state.isBroken() && !state.isSealed() && state.hasSpecialEffect(seId));
    }
}
