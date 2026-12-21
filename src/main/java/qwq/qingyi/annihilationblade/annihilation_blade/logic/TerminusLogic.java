package qwq.qingyi.annihilationblade.annihilation_blade.logic;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;
import qwq.qingyi.annihilationblade.common.SlashBladeTargeting;
import qwq.qingyi.annihilationblade.common.SpecialEffectSupport;

/**
 * 终焉处决逻辑：标记濒死、执行必杀结算并保护玩家/末影龙/Boss 原生死亡序列（MC 26.1.2 适配版）。
 */
public class TerminusLogic {
    private static final float EXECUTION_DAMAGE = 1.0E9F;
    private static final TagKey<EntityType<?>> COMMON_BOSSES =
            TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("c", "bosses"));
    private static final TagKey<EntityType<?>> FORGE_BOSSES =
            TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("forge", "bosses"));
    private static int executionDepth;

    /** 当前服务端线程是否正处于 TerminusLogic 终焉处决调用栈内。 */
    public static boolean isExecuting() {
        return executionDepth > 0;
    }

    public static void markForDeath(LivingEntity target) {
        if (target.getHealth() > 0.0F) {
            target.setHealth(0.1F);
            target.invulnerableTime = 0;
        }
    }

    public static boolean isMarkedForDeath(LivingEntity target) {
        return target.getHealth() <= 0.1F && target.invulnerableTime == 0;
    }

    public static void execute(LivingEntity target, Player attacker) {
        if (!target.level().isClientSide() && SlashBladeTargeting.canAttack(attacker, target)) {
            executionDepth++;
            try {
                target.invulnerableTime = 0;
                DamageSource source = target.level().damageSources().playerAttack(attacker);
                ItemStack blade = findScoringBlade(attacker);
                int killCountBefore = getKillCount(blade);
                if (target.level() instanceof ServerLevel serverLevel) {
                    target.hurtServer(serverLevel, source, EXECUTION_DAMAGE);
                }
                if (target.isAlive()) {
                    target.invulnerableTime = 0;
                    target.setLastHurtByPlayer(attacker, 100);
                    target.setHealth(0.0F);
                    target.die(source);
                }

                if (target.isAlive() && !preservesDeathSequence(target)) {
                    target.discard();
                }

                if (!target.isAlive()) {
                    ensureKillCountIncremented(blade, killCountBefore);
                }
            } finally {
                executionDepth--;
            }
        }
    }

    /** 静默终焉处决：保留玩家/末影龙/Boss 原生 tickDeath，非 Boss 立即清除红尸防穿帮。 */
    public static void executeSilent(LivingEntity target, Player attacker) {
        execute(target, attacker);
        if (!target.level().isClientSide() && !preservesDeathSequence(target) && !target.isAlive() && !target.isRemoved()) {
            target.discard();
        }
    }

    /** 判断实体是否依赖原生死亡动画/tickDeath 结算（玩家、末影龙、c:bosses / forge:bosses 标签实体）。 */
    public static boolean preservesDeathSequence(LivingEntity target) {
        if (target instanceof Player || target instanceof EnderDragon) {
            return true;
        }
        var holder = BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(target.getType());
        return holder.is(COMMON_BOSSES) || holder.is(FORGE_BOSSES);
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
        for (ItemStack stack : attacker.getInventory().getNonEquipmentItems()) {
            if (SpecialEffectSupport.isAnnihilationBlade(stack)) {
                return stack;
            }
        }
        return main;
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
}
