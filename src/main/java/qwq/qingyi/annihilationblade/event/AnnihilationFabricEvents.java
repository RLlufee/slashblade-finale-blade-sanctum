package qwq.qingyi.annihilationblade.event;

import cn.sh1rocu.slashblade.api.event.LivingExperienceDropEvent;
import cn.sh1rocu.slashblade.api.event.PlayerTickEvent;
import java.util.UUID;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import qwq.qingyi.annihilationblade.annihilation_blade.dimension.TesseractPortalManager;
import qwq.qingyi.annihilationblade.annihilation_blade.logic.SpatialFractureExecutor;
import qwq.qingyi.annihilationblade.annihilation_blade.logic.WorldRiftChain;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.CausalityCollapse;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.Dankong;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.PhantomJudgement;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.TerminusEcho;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.VoidDominion;
import qwq.qingyi.annihilationblade.blood_prison.logic.BloodPrisonLogic;
import qwq.qingyi.annihilationblade.infinity_stellaris.logic.CosmicStringCutLogic;
import qwq.qingyi.annihilationblade.infinity_stellaris.logic.CurvatureRuptureLogic;
import qwq.qingyi.annihilationblade.infinity_stellaris.logic.EntropyDissolutionLogic;
import qwq.qingyi.annihilationblade.infinity_stellaris.logic.GammaThunderburstLogic;
import qwq.qingyi.annihilationblade.infinity_stellaris.logic.InfinityStellarisLogic;
import qwq.qingyi.annihilationblade.infinity_stellaris.logic.VacuumDecayCollapseLogic;
import qwq.qingyi.annihilationblade.loli_blade.LoliBladeDefinitions;
import qwq.qingyi.annihilationblade.loli_blade.logic.LoliBladeCombatLogic;
import qwq.qingyi.annihilationblade.loli_blade.logic.LoliBladeDefenseLogic;
import qwq.qingyi.annihilationblade.loli_blade.specialeffect.LoliFacingExecution;
import qwq.qingyi.annihilationblade.network.SaCutsceneSkipPacket;
import qwq.qingyi.annihilationblade.nightfall_dragon.logic.NightfallDragonFinalFormLogic;
import qwq.qingyi.annihilationblade.nightfall_dragon.logic.NightfallDragonReachLogic;
import qwq.qingyi.annihilationblade.nightfall_dragon.specialeffect.DemonicBloodParasite;
import qwq.qingyi.annihilationblade.nightfall_dragon.specialeffect.DragonPressureDomain;
import qwq.qingyi.annihilationblade.nightfall_dragon.specialeffect.OuterGodScar;
import qwq.qingyi.annihilationblade.nightfall_dragon.specialeffect.ReverseScaleHunt;

/**
 * 模组公共/服务端事件总控中心，统一桥接 Fabric API、SlashBlade-Refabricated 与方法级 Mixin 钩子。
 */
public final class AnnihilationFabricEvents {
    private AnnihilationFabricEvents() {
    }

    public static void register() {
        ServerLivingEntityEvents.ALLOW_DAMAGE.register(AnnihilationFabricEvents::onAllowDamage);
        ServerLivingEntityEvents.AFTER_DAMAGE.register(AnnihilationFabricEvents::onAfterDamage);
        ServerLivingEntityEvents.ALLOW_DEATH.register(AnnihilationFabricEvents::onAllowDeath);
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            SpatialFractureExecutor.onLivingDeath(entity);
            WorldRiftChain.onLivingDeath(entity);
            CausalityCollapse.onLivingDeath(entity);
            TerminusEcho.onLivingDeath(entity);
            VoidDominion.onLivingDeath(entity);
            EntropyDissolutionLogic.onLivingDeath(entity, damageSource);
            CurvatureRuptureLogic.onLivingDeath(entity);
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            WorldRiftChain.onEntityLeaveLevel(entity);
            CausalityCollapse.onEntityLeaveLevel(entity);
            TerminusEcho.onEntityLeaveLevel(entity);
            VoidDominion.onEntityLeaveLevel(entity);
            EntropyDissolutionLogic.onEntityLeaveLevel(entity);
            CurvatureRuptureLogic.onEntityLeaveLevel(entity);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            WorldRiftChain.onServerTick();
            CausalityCollapse.onServerTick();
            TerminusEcho.onServerTick();
            VoidDominion.onServerTick();
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            ModEventHandler.onPlayerRespawnOrClone(newPlayer);
            InfinityStellarisLogic.onPlayerRespawnOrClone(newPlayer);
        });
        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            ModEventHandler.onPlayerRespawnOrClone(newPlayer);
            InfinityStellarisLogic.onPlayerRespawnOrClone(newPlayer);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            ModEventHandler.onServerStopping();
            SpatialFractureExecutor.onServerStopping();
            WorldRiftChain.onServerStopping();
            Dankong.onServerStopping();
            CausalityCollapse.onServerStopping();
            TerminusEcho.onServerStopping();
            PhantomJudgement.onServerStopping();
            VoidDominion.onServerStopping();
            InfinityStellarisLogic.onServerStopping();
        });

        // 两把核心命名刀 SA 过场 ESC 权威快进处理器全部上线
        SaCutsceneSkipPacket.registerHandlers(SpatialFractureExecutor::skipCutscene, VacuumDecayCollapseLogic::skipCutscene);

        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (world.isClientSide()) {
                return InteractionResult.PASS;
            }
            return LoliBladeCombatLogic.handleEntityAttack(player, entity);
        });

        PlayerTickEvent.END.register(event -> onPlayerTick(event.getEntity()));

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> onPlayerLogout(handler.getPlayer()));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(
                (player, origin, destination) -> onPlayerChangedDimension(player)
        );

        // 湮灭之刃的断空 / 裂界 / 因果坍缩 / 虚无权域 / 幻影审判已全部由 AnnihilationInputRouter 统一仲裁，此处仅注册其余武器
        SlashBladeEvent.DO_SLASH.register(LoliFacingExecution::onDoingSlash);
        SlashBladeEvent.DO_SLASH.register(BloodPrisonLogic::onSlash);
        SlashBladeEvent.DO_SLASH.register(CosmicStringCutLogic::onDoingSlash);
        SlashBladeEvent.DO_SLASH.register(GammaThunderburstLogic::onDoingSlash);
        SlashBladeEvent.DO_SLASH.register(OuterGodScar::onDoingSlash);
        SlashBladeEvent.DO_SLASH.register(ReverseScaleHunt::onDoingSlash);
        SlashBladeEvent.DO_SLASH.register(NightfallDragonFinalFormLogic::onDoingSlash);

        LivingExperienceDropEvent.EVENT.register(event -> {
            if (VacuumDecayCollapseLogic.shouldCancelDrops(event.getEntity())) {
                event.setDroppedExperience(0);
                event.setCanceled(true);
            }
        });
    }

    private static boolean onAllowDamage(LivingEntity target, DamageSource source, float amount) {
        if (TesseractPortalManager.shouldCancelDamage(target, source)) {
            return false;
        }
        if (LoliBladeDefenseLogic.shouldCancelIncomingDamage(target, source, amount)) {
            return false;
        }
        if (LoliBladeCombatLogic.handleLivingAttack(target, source)) {
            return false;
        }
        if (NightfallDragonFinalFormLogic.shouldCancelIncomingDamage(target, source, amount)) {
            return false;
        }
        if (InfinityStellarisLogic.shouldCancelIncomingDamage(target, source)) {
            return false;
        }
        if (ModEventHandler.shouldCancelGodBladeAttack(target, source)) {
            return false;
        }
        if (ModEventHandler.shouldCancelLivingAttack(target, source, amount)) {
            return false;
        }

        BloodPrisonLogic.onAttack(target, source);
        if (EntropyDissolutionLogic.onHurt(target, source)) {
            return false;
        }
        return true;
    }

    public static float onLivingDamagePre(LivingEntity target, DamageSource source, float amount) {
        if (LoliBladeDefenseLogic.shouldCancelLivingHurt(target)) {
            return Float.NEGATIVE_INFINITY;
        }
        if (InfinityStellarisLogic.shouldCancelLivingHurt(target)) {
            return Float.NEGATIVE_INFINITY;
        }
        if (DemonicBloodParasite.onHurt(target, source, amount)) {
            return Float.NEGATIVE_INFINITY;
        }
        float modified = SpatialFractureExecutor.modifyCasterDamage(target, source, amount);
        if (modified == Float.NEGATIVE_INFINITY) {
            return Float.NEGATIVE_INFINITY;
        }
        modified = BloodPrisonLogic.onHurt(target, source, modified);
        return ModEventHandler.onHurt(target, source, modified);
    }

    private static void onAfterDamage(
            LivingEntity target,
            DamageSource source,
            float baseDamageTaken,
            float damageTaken,
            boolean blocked
    ) {
        NightfallDragonFinalFormLogic.onFinalFormDamage(target, source, damageTaken);
        LoliBladeCombatLogic.handleLivingDamage(target, source, damageTaken);
    }

    private static boolean onAllowDeath(LivingEntity target, DamageSource source, float damageAmount) {
        if (LoliBladeDefenseLogic.shouldCancelDeath(target)) {
            return false;
        }
        if (NightfallDragonFinalFormLogic.shouldCancelDeath(target)) {
            return false;
        }
        if (InfinityStellarisLogic.shouldCancelDeath(target)) {
            return false;
        }
        if (ModEventHandler.shouldCancelLivingDeath(target)) {
            return false;
        }

        BloodPrisonLogic.onDeath(target, source);
        DemonicBloodParasite.onDeath(target);
        return true;
    }

    public static boolean shouldCancelDrops(LivingEntity entity) {
        return VacuumDecayCollapseLogic.shouldCancelDrops(entity);
    }

    private static void onPlayerTick(Player player) {
        if (!player.level().isClientSide()) {
            LoliBladeDefinitions.bindUnownedStacks(player);
        }
        LoliBladeDefenseLogic.onPlayerTick(player);
        ModEventHandler.onPlayerTick(player);
        Dankong.onPlayerTick(player);
        PhantomJudgement.onPlayerTick(player);
        BloodPrisonLogic.onPlayerTick(player);
        CurvatureRuptureLogic.onPlayerTick(player);
        InfinityStellarisLogic.onPlayerTick(player);
        NightfallDragonReachLogic.onPlayerTick(player);
        DragonPressureDomain.onPlayerTick(player);
        NightfallDragonFinalFormLogic.onPlayerTick(player);
    }

    private static void onPlayerLogout(Player player) {
        UUID id = player.getUUID();
        SpatialFractureExecutor.onPlayerLoggedOut(player);
        ModEventHandler.onPlayerLogout(player);
        BloodPrisonLogic.onPlayerLogout(player);
        CurvatureRuptureLogic.clearPlayer(player);
        EntropyDissolutionLogic.clearPlayer(id);
        CosmicStringCutLogic.clearPlayer(player);
        InfinityStellarisLogic.onPlayerLogout(player);
        NightfallDragonReachLogic.onPlayerLogout(player);
        DemonicBloodParasite.onPlayerLogout(player);
        NightfallDragonFinalFormLogic.onPlayerLogout(player);
        LoliBladeDefenseLogic.clearPlayerState(player);
        LoliBladeCombatLogic.clearPlayerState(id);
    }

    private static void onPlayerChangedDimension(Player player) {
        UUID id = player.getUUID();
        SpatialFractureExecutor.onPlayerChangedDimension(player);
        ModEventHandler.onPlayerChangedDimension(player);
        BloodPrisonLogic.onPlayerChangedDimension(player);
        CurvatureRuptureLogic.clearPlayer(player);
        EntropyDissolutionLogic.clearPlayer(id);
        CosmicStringCutLogic.clearPlayer(player);
        InfinityStellarisLogic.onPlayerChangedDimension(player);
        NightfallDragonReachLogic.onPlayerChangedDimension(player);
        DemonicBloodParasite.onPlayerChangedDimension(player);
        NightfallDragonFinalFormLogic.onPlayerChangedDimension(player);
        LoliBladeDefenseLogic.onPlayerChangedDimension(player);
        LoliBladeCombatLogic.clearPlayerState(id);
    }
}
