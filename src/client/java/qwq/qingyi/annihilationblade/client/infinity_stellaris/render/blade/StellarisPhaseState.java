package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade;

import mods.flammpfeil.slashblade.capability.concentrationrank.CapabilityConcentrationRank;
import mods.flammpfeil.slashblade.capability.concentrationrank.IConcentrationRank;
import mods.flammpfeil.slashblade.capability.slashblade.ISlashBladeState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.presence.StellarisPresenceController;
import qwq.qingyi.annihilationblade.common.SlashBladeStateSupport;
import qwq.qingyi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineClock;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;

/**
 * 无尽星空连续双色域相变（{@code BladePhase ∈ [0, 1]}）与拔刀星海光波客户端状态中心（MC 26.1.2 CCA 适配版）。
 */
public final class StellarisPhaseState {
    private static final float DRAW_WAVE_DURATION_SEC = 0.68F;
    private static final float SHEATH_PULSE_DURATION_SEC = 0.88F;

    private static float targetPhase;
    private static float currentPhase;
    private static float externalSurgeTarget;
    private static float externalSurgeRemainSec;
    @Nullable private static Float debugPhaseOverride;

    private static boolean wasHoldingBlade;
    private static int lastHotbarSlot = -1;
    @Nullable private static Identifier lastComboSeq;
    private static float drawWaveElapsedSec = -1.0F;
    private static float sheathPulseElapsedSec = -1.0F;

    private static long lastFrameNs;
    private static float cachedChargeRatio;

    private StellarisPhaseState() {
    }

    public static void tick(@Nullable ClientLevel level, boolean paused) {
        if (level == null) {
            reset();
            return;
        }
        if (paused) {
            return;
        }
        if (externalSurgeRemainSec > 0.0F) {
            externalSurgeRemainSec = Math.max(0.0F, externalSurgeRemainSec - 0.05F);
            if (externalSurgeRemainSec <= 0.0F) {
                externalSurgeTarget = 0.0F;
            }
        }

        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            targetPhase = 0.0F;
            cachedChargeRatio = 0.0F;
            wasHoldingBlade = false;
            lastHotbarSlot = -1;
            lastComboSeq = null;
            return;
        }

        ItemStack held = InfinityStellarisItemSupport.heldInfinityStellaris(player);
        boolean holding = !held.isEmpty();
        int slot = player.getInventory().getSelectedSlot();

        if (holding && (!wasHoldingBlade || slot != lastHotbarSlot)) {
            triggerDrawWave();
        }
        wasHoldingBlade = holding;
        lastHotbarSlot = slot;

        float rankDrive = 0.0F;
        float chargeDrive = 0.0F;
        if (holding) {
            // 读取 SlashBlade-Refabricated 26.1.2 CCA 集中连段评价
            try {
                IConcentrationRank rank = CapabilityConcentrationRank.RANK_POINT.maybeGet(player).orElse(null);
                if (rank != null) {
                    float lvl = rank.getRankLevel(level.getGameTime());
                    if (lvl >= 6.8F) {
                        rankDrive = 0.92F;
                    } else if (lvl >= 5.8F) {
                        rankDrive = 0.65F;
                    } else if (lvl >= 4.8F) {
                        rankDrive = 0.35F;
                    } else if (lvl >= 3.8F) {
                        rankDrive = 0.14F;
                    }
                }
            } catch (Throwable ignored) {
                rankDrive = 0.0F;
            }

            try {
                ISlashBladeState state = SlashBladeStateSupport.state(held).orElse(null);
                if (state != null) {
                    Identifier combo = state.getComboSeq();
                    boolean wasIdleCombo = lastComboSeq == null || isIdleCombo(lastComboSeq);
                    boolean nowActiveCombo = combo != null && !isIdleCombo(combo);
                    if (wasIdleCombo && nowActiveCombo && drawWaveElapsedSec < 0.0F) {
                        triggerDrawWave();
                    }
                    lastComboSeq = combo;

                    if (player.isUsingItem() && InfinityStellarisItemSupport.isInfinityStellaris(player.getUseItem())) {
                        int fullCharge = Math.max(8, state.getFullChargeTicks(player));
                        int used = Math.max(0, player.getTicksUsingItem());
                        float ratio = Mth.clamp((float) used / (float) fullCharge, 0.0F, 1.0F);
                        cachedChargeRatio = ratio;
                        chargeDrive = ratio * 0.85F;
                        if (state.isCharged(player)) {
                            chargeDrive = Math.max(chargeDrive, 0.88F);
                        }
                    } else {
                        cachedChargeRatio *= 0.72F;
                    }
                }
            } catch (Throwable ignored) {
                cachedChargeRatio = 0.0F;
            }
        } else {
            cachedChargeRatio = 0.0F;
            lastComboSeq = null;
        }

        float skillOverrideDrive = StellarisPresenceController.INSTANCE.localSkillOverrideEnergy();
        float momentumDrive = Math.max(0.0F, (StellarisBladeRenderTypes.swingMomentum() - 0.55F) / 0.45F) * 0.22F;

        if (!EngineConfigSnapshot.current().dynamicPhaseShiftEnabled()) {
            targetPhase = 0.0F;
        } else {
            targetPhase = Mth.clamp(
                    Math.max(Math.max(rankDrive, chargeDrive), Math.max(Math.max(externalSurgeTarget, skillOverrideDrive), momentumDrive)),
                    0.0F,
                    1.0F
            );
        }
    }

    public static void advanceFrame() {
        long nowNs = System.nanoTime();
        float dt = lastFrameNs == 0L ? (1.0F / 60.0F) : Mth.clamp((nowNs - lastFrameNs) / 1.0E9F, 0.0F, 0.05F);
        lastFrameNs = nowNs;
        if (Minecraft.getInstance().isPaused()) {
            return;
        }

        float desired = debugPhaseOverride != null
                ? debugPhaseOverride
                : (EngineConfigSnapshot.current().dynamicPhaseShiftEnabled() ? targetPhase : 0.0F);
        float tau = desired > currentPhase ? 0.22F : 1.15F;
        float alpha = 1.0F - (float) Math.exp(-dt / tau);
        currentPhase = Mth.clamp(currentPhase + (desired - currentPhase) * alpha, 0.0F, 1.0F);
        if (Math.abs(desired - currentPhase) < 1.0E-4F) {
            currentPhase = desired;
        }

        if (drawWaveElapsedSec >= 0.0F) {
            drawWaveElapsedSec += dt;
            if (drawWaveElapsedSec >= DRAW_WAVE_DURATION_SEC) {
                drawWaveElapsedSec = -1.0F;
            }
        }
        if (sheathPulseElapsedSec >= 0.0F) {
            sheathPulseElapsedSec += dt;
            if (sheathPulseElapsedSec >= SHEATH_PULSE_DURATION_SEC) {
                sheathPulseElapsedSec = -1.0F;
            }
        }
    }

    public static void triggerExternalSurge(float target, float holdSeconds) {
        externalSurgeTarget = Math.max(externalSurgeTarget, Mth.clamp(target, 0.0F, 1.0F));
        externalSurgeRemainSec = Math.max(externalSurgeRemainSec, Math.max(0.1F, holdSeconds));
    }

    public static void triggerDrawWave() {
        drawWaveElapsedSec = 0.0F;
        sheathPulseElapsedSec = 0.0F;
    }

    public static void setDebugPhaseOverride(@Nullable Float value) {
        debugPhaseOverride = value == null ? null : Mth.clamp(value, 0.0F, 1.0F);
        if (debugPhaseOverride != null) {
            currentPhase = debugPhaseOverride;
        }
    }

    @Nullable
    public static Float debugPhaseOverride() {
        return debugPhaseOverride;
    }

    public static float bladePhase() {
        advanceFrame();
        return currentPhase;
    }

    public static float drawWavePos() {
        if (drawWaveElapsedSec < 0.0F) {
            return -1.0F;
        }
        float t = Mth.clamp(drawWaveElapsedSec / DRAW_WAVE_DURATION_SEC, 0.0F, 1.0F);
        float eased = 1.0F - (1.0F - t) * (1.0F - t);
        return eased * 1.35F;
    }

    public static float sheathPulse() {
        if (sheathPulseElapsedSec < 0.0F) {
            return 0.0F;
        }
        float t = Mth.clamp(sheathPulseElapsedSec / SHEATH_PULSE_DURATION_SEC, 0.0F, 1.0F);
        return (float) Math.sin(t * Math.PI) * (1.0F - t * 0.45F);
    }

    public static float relicPulseEnergy() {
        float t = EngineClock.renderTimeSeconds();
        float idleBreath = 0.12F + 0.08F * Mth.sin(t * 2.1F);
        return Mth.clamp(Math.max(Math.max(currentPhase, cachedChargeRatio), idleBreath), 0.0F, 1.0F);
    }

    public static void reset() {
        targetPhase = 0.0F;
        currentPhase = 0.0F;
        externalSurgeTarget = 0.0F;
        externalSurgeRemainSec = 0.0F;
        wasHoldingBlade = false;
        lastHotbarSlot = -1;
        lastComboSeq = null;
        drawWaveElapsedSec = -1.0F;
        sheathPulseElapsedSec = -1.0F;
        cachedChargeRatio = 0.0F;
        lastFrameNs = 0L;
    }

    private static boolean isIdleCombo(Identifier combo) {
        String path = combo.getPath();
        return path.isEmpty() || "none".equals(path) || "idle".equals(path);
    }
}
