package qwq.qingyi.annihilationblade.annihilation_blade.logic;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import mods.flammpfeil.slashblade.event.SlashBladeEvent;
import mods.flammpfeil.slashblade.event.SlashBladeEvent.DoSlashEvent;
import mods.flammpfeil.slashblade.event.handler.InputCommandEvent;
import mods.flammpfeil.slashblade.util.InputCommand;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.CausalityCollapse;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.Dankong;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.PhantomJudgement;
import qwq.qingyi.annihilationblade.annihilation_blade.specialeffect.VoidDominion;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.registry.ModSpecialEffects;

/**
 * 湮灭之刃服务端输入并发路由器（MC 26.1.2 SlashBlade-Refabricated 原生强类型事件版）。
 * <p>
 * 负责统一监听拔刀剑 {@link InputCommandEvent#EVENT}（左/右键按键状态）与 {@link SlashBladeEvent#DO_SLASH}，
 * 在「虚无权域（左键 + 右键同时按）」就绪时提供默认 2 tick 并发缓冲窗口，避免人类按键相差 1~2 帧时
 * 误先起手「断空」、「因果坍缩」或「幻影审判」；当虚无权域未挂载、关闭或处于冷却期时，全部单键 SE 保持 0 帧直出。
 */
public final class AnnihilationInputRouter {
    private static final Map<UUID, PlayerInputState> STATES = new HashMap<>();
    private static boolean registered;

    private AnnihilationInputRouter() {
    }

    /** 幂等注册输入并发路由监听器（直连 SlashBlade-Refabricated 26.1.2 原生事件）。 */
    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        InputCommandEvent.EVENT.register(event ->
                handleInputCommand(event.getEntity(), event.getOld(), event.getCurrent())
        );
        SlashBladeEvent.DO_SLASH.register(AnnihilationInputRouter::onDoingSlash);
        ServerTickEvents.END_SERVER_TICK.register(AnnihilationInputRouter::onServerTick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> STATES.clear());
        AnnihilationBladeex.LOGGER.info("[AnnihilationBlade] InputRouter bound natively to SlashBlade InputCommandEvent.");
    }

    public static void registerInputListener() {
        register();
    }

    public static void clearPlayer(UUID playerId) {
        STATES.remove(playerId);
    }

    /** 处于虚无权域 2t 双键等待窗且断空就绪时，暂护面前生物不被第 0t 原生挥砍误杀露红尸。 */
    public static boolean isPendingDankongWindow(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        PlayerInputState input = STATES.get(player.getUUID());
        if (input == null || input.pendingSlashExpireTick < 0L) {
            return false;
        }
        ISlashBladeState state = activeBladeState(player);
        return state != null && !Dankong.isDisabledFor(player, state);
    }

    private static void handleInputCommand(ServerPlayer player, EnumSet<InputCommand> oldCommands, EnumSet<InputCommand> currentCommands) {
        if (player == null || oldCommands == null || currentCommands == null || player.isSpectator() || !player.isAlive()) {
            return;
        }
        boolean oldLeft = oldCommands.contains(InputCommand.L_DOWN);
        boolean oldRight = oldCommands.contains(InputCommand.R_DOWN);
        boolean curLeft = currentCommands.contains(InputCommand.L_DOWN);
        boolean curRight = currentCommands.contains(InputCommand.R_DOWN);

        PlayerInputState input = STATES.computeIfAbsent(player.getUUID(), ignored -> new PlayerInputState());
        input.player = player;
        input.leftDown = curLeft;
        input.rightDown = curRight;

        ISlashBladeState bladeState = activeBladeState(player);
        if (bladeState == null) {
            input.clearPending();
            return;
        }

        long now = player.level().getGameTime();
        int chordWindow = Math.max(0, ModConfig.COMMON.annihilationBlade.voidDominion.chordWindowTicks.getValue());
        boolean bothOld = oldLeft && oldRight;
        boolean bothNow = curLeft && curRight;

        // 1. 左键 + 右键同时成立上升沿：最高优先级尝试触发「虚无权域」
        if (bothNow && !bothOld) {
            if (Dankong.isActive(player)) {
                return;
            }
            if (VoidDominion.canAcceptChord(player, bladeState) && VoidDominion.tryTriggerFromChord(player, bladeState)) {
                input.clearPending();
                input.chordConsumedUntilTick = now + Math.max(2, chordWindow);
                return;
            }
        }

        // 2. 左键按下沿：未凑成有效虚无权域时触发「幻影审判」，虚无权域就绪时延迟 chordWindow 等待是否凑成双键
        if (!oldLeft && curLeft && (!curRight || !VoidDominion.canAcceptChord(player, bladeState))) {
            if (now <= input.chordConsumedUntilTick || Dankong.isActive(player)) {
                return;
            }
            if (!bladeState.hasSpecialEffect(ModSpecialEffects.PHANTOM_JUDGEMENT_ID)
                    || !ModConfig.COMMON.annihilationBlade.phantomJudgement.enabled.getValue()) {
                return;
            }
            if (!curRight && chordWindow > 0 && VoidDominion.canAcceptChord(player, bladeState)) {
                if (input.pendingLeftExpireTick < 0L) {
                    input.pendingLeftExpireTick = now + chordWindow;
                }
            } else {
                PhantomJudgement.tryTriggerFromInput(player);
            }
        }
    }

    public static void onDoingSlash(DoSlashEvent event) {
        if (event.isCanceled() || !(event.getUser() instanceof ServerPlayer player) || player.level().isClientSide() || Dankong.isActive(player)) {
            return;
        }
        ISlashBladeState state = event.getSlashBladeState();
        if (state == null || state.isBroken() || state.isSealed()) {
            return;
        }
        boolean hasDankong = state.hasSpecialEffect(ModSpecialEffects.DANKONG_ID);
        boolean hasCausality = state.hasSpecialEffect(ModSpecialEffects.CAUSALITY_COLLAPSE_ID);
        boolean hasVoid = state.hasSpecialEffect(ModSpecialEffects.VOID_DOMINION_ID);
        if (!hasDankong && !hasCausality && !hasVoid) {
            return;
        }

        long now = player.level().getGameTime();
        PlayerInputState input = STATES.computeIfAbsent(player.getUUID(), ignored -> new PlayerInputState());
        input.player = player;
        if (now <= input.chordConsumedUntilTick) {
            return;
        }

        int chordWindow = Math.max(0, ModConfig.COMMON.annihilationBlade.voidDominion.chordWindowTicks.getValue());
        boolean needsRiftHitWait = hasCausality
                && state.hasSpecialEffect(ModSpecialEffects.WORLD_RIFT_ID)
                && Dankong.isDisabledFor(player, state)
                && WorldRiftChain.isStandaloneReady(player, now)
                && !CausalityCollapse.hasRemoteAimTarget(player, state);

        if (chordWindow > 0 && VoidDominion.canAcceptChord(player, state)) {
            if (input.leftDown && input.rightDown && VoidDominion.tryTriggerFromChord(player, state)) {
                input.clearPending();
                input.chordConsumedUntilTick = now + Math.max(2, chordWindow);
                return;
            }
            int waitTicks = needsRiftHitWait ? Math.max(chordWindow, 2) : chordWindow;
            if (input.pendingSlashExpireTick < 0L) {
                input.pendingSlashExpireTick = now + waitTicks;
            } else if (needsRiftHitWait) {
                input.pendingSlashExpireTick = Math.max(input.pendingSlashExpireTick, now + 2L);
            }
            return;
        }

        if (needsRiftHitWait) {
            if (input.pendingSlashExpireTick < 0L) {
                input.pendingSlashExpireTick = now + 2L;
            }
            return;
        }

        // 断空成功启动后立刻取消本次原生 DoSlashEvent，防止起手大范围 EntitySlashEffect 把面前怪直接砍死露红尸
        if (dispatchSlashEffects(player, state)) {
            event.setCanceled(true);
        }
    }

    private static void onServerTick(MinecraftServer server) {
        if (STATES.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, PlayerInputState>> iterator = STATES.entrySet().iterator();
        while (iterator.hasNext()) {
            PlayerInputState input = iterator.next().getValue();
            ServerPlayer player = input.player;
            if (player == null || player.isRemoved() || !player.isAlive()) {
                iterator.remove();
                continue;
            }

            long now = player.level().getGameTime();
            boolean hasLeftPending = input.pendingLeftExpireTick >= 0L;
            boolean hasSlashPending = input.pendingSlashExpireTick >= 0L;
            if (!hasLeftPending && !hasSlashPending) {
                continue;
            }

            ISlashBladeState bladeState = activeBladeState(player);
            if (bladeState == null) {
                input.clearPending();
                continue;
            }

            if (hasLeftPending && now >= input.pendingLeftExpireTick) {
                input.pendingLeftExpireTick = -1L;
                if (!input.rightDown && now > input.chordConsumedUntilTick && !Dankong.isActive(player)) {
                    PhantomJudgement.tryTriggerFromInput(player);
                }
            }

            if (hasSlashPending && now >= input.pendingSlashExpireTick) {
                input.pendingSlashExpireTick = -1L;
                if (!(input.leftDown && input.rightDown) && now > input.chordConsumedUntilTick && !Dankong.isActive(player)) {
                    dispatchSlashEffects(player, bladeState);
                }
            }
        }
    }

    private static boolean dispatchSlashEffects(ServerPlayer player, ISlashBladeState state) {
        if (Dankong.tryTriggerFromSlash(player, state)) {
            return true;
        }
        if (!WorldRiftChain.isActiveFor(player)) {
            CausalityCollapse.tryStandaloneSlash(player, state);
        }
        return false;
    }

    private static ISlashBladeState activeBladeState(ServerPlayer player) {
        ItemStack blade = player.getMainHandItem();
        if (blade.isEmpty()) {
            return null;
        }
        ISlashBladeState state = SlashBladeStateSupport.state(blade).orElse(null);
        if (state == null || state.isBroken() || state.isSealed()) {
            return null;
        }
        return state;
    }

    private static final class PlayerInputState {
        ServerPlayer player;
        boolean leftDown;
        boolean rightDown;
        long pendingLeftExpireTick = -1L;
        long pendingSlashExpireTick = -1L;
        long chordConsumedUntilTick = -1L;

        void clearPending() {
            this.pendingLeftExpireTick = -1L;
            this.pendingSlashExpireTick = -1L;
        }
    }
}
