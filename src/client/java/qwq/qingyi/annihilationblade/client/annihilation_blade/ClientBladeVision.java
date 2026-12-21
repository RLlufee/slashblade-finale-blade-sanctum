package qwq.qingyi.annihilationblade.client.annihilation_blade;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.common.AnnihilationBladeItemSupport;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import qwq.qingyi.annihilationblade.render_engine.gl.FxCompat;

/**
 * 持刀永昼视界（{@code gamma = 15.0}）客户端统一管理器（3.0 语义升级版）。
 * <p>
 * <ul>
 *   <li>合并湮灭之刃与无尽星空的 10 tick 背包扫描缓存；</li>
 *   <li>受 {@code ModConfig.CLIENT.clientRenderer.bladeFullbrightVision} 开关控制；</li>
 *   <li>检测到 Iris 光影包或星穹引擎处于「夺夜 / 世界压暗 / 导演过场」演出窗口（{@link #suppressFullbrightForTicks(int)}）时
 *       自动平滑退让回玩家原始亮度，避免洗平深空暗部与黑洞 HDR 对比度；</li>
 *   <li>在断连退出时立即还原原始亮度，防止将 {@code gamma:15.0} 误写入 {@code options.txt}。</li>
 * </ul>
 */
public final class ClientBladeVision {
    private static final int INVENTORY_SCAN_INTERVAL = 10;
    private static final double FULL_BRIGHT_GAMMA = 15.0D;
    private static UUID lastPlayerId;
    private static int lastScanTick = Integer.MIN_VALUE;
    private static boolean cachedHasBlade;
    private static boolean cachedHasInfinityStellaris;
    private static int dramaticSuppressTicks;
    private static boolean gammaBoostActive;
    private static double savedGamma = -1.0D;
    private static Field gammaValueField;
    private static boolean gammaFieldLookupFailed;
    private static boolean gammaFieldWarningLogged;

    private ClientBladeVision() {
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(ClientBladeVision::onClientTick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
            dramaticSuppressTicks = 0;
            clearCache();
            applyGammaBoost(minecraft, false);
        });
    }

    /** 演出期间请求临时退让永昼亮度（供 SA 夺夜、伽马世界压暗、导演过场等每 tick 续期调用）。 */
    public static void suppressFullbrightForTicks(int ticks) {
        if (ticks > dramaticSuppressTicks) {
            dramaticSuppressTicks = ticks;
        }
    }

    public static boolean hasBladeInInventory() {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            clearCache();
            return false;
        }
        if (AnnihilationBladeItemSupport.isHoldingAnnihilationBlade(player)) {
            return true;
        }
        ensureInventoryCache(player);
        return cachedHasBlade;
    }

    public static boolean hasVisionBladeInInventory() {
        Player player = Minecraft.getInstance().player;
        if (player == null) {
            clearCache();
            return false;
        }
        if (AnnihilationBladeItemSupport.isHoldingAnnihilationBlade(player)
                || InfinityStellarisItemSupport.isHoldingInfinityStellaris(player)) {
            return true;
        }
        ensureInventoryCache(player);
        return cachedHasBlade || cachedHasInfinityStellaris;
    }

    /** 供 {@code LightmapRenderStateExtractorMixin} 查询当前帧是否允许应用无图标夜视增益。 */
    public static boolean shouldApplyNightVision() {
        if (Minecraft.getInstance().player == null) {
            return false;
        }
        if (dramaticSuppressTicks > 0 || FxCompat.shaderPackActive()) {
            return false;
        }
        return ModConfig.CLIENT.clientRenderer.bladeFullbrightVision.getValue() && hasVisionBladeInInventory();
    }

    private static void ensureInventoryCache(Player player) {
        UUID playerId = player.getUUID();
        if (playerId.equals(lastPlayerId)
                && player.tickCount >= lastScanTick
                && player.tickCount - lastScanTick < INVENTORY_SCAN_INTERVAL) {
            return;
        }

        boolean hasAnnihilation = AnnihilationBladeItemSupport.isHoldingAnnihilationBlade(player);
        boolean hasInfinity = InfinityStellarisItemSupport.isHoldingInfinityStellaris(player);
        if (!hasAnnihilation || !hasInfinity) {
            Inventory inventory = player.getInventory();
            int size = inventory.getContainerSize();
            for (int i = 0; i < size; i++) {
                ItemStack stack = inventory.getItem(i);
                if (!hasAnnihilation && AnnihilationBladeItemSupport.isAnnihilationBlade(stack)) {
                    hasAnnihilation = true;
                }
                if (!hasInfinity && InfinityStellarisItemSupport.isInfinityStellaris(stack)) {
                    hasInfinity = true;
                }
                if (hasAnnihilation && hasInfinity) {
                    break;
                }
            }
        }
        cache(player, hasAnnihilation, hasInfinity);
    }

    private static void onClientTick(Minecraft minecraft) {
        if (minecraft.player == null) {
            dramaticSuppressTicks = 0;
            clearCache();
            applyGammaBoost(minecraft, false);
            return;
        }

        boolean suppressed = dramaticSuppressTicks > 0;
        if (dramaticSuppressTicks > 0) {
            dramaticSuppressTicks--;
        }

        boolean configEnabled = ModConfig.CLIENT.clientRenderer.bladeFullbrightVision.getValue();
        boolean shaderPackYield = FxCompat.shaderPackActive();
        boolean shouldBoost = configEnabled && !suppressed && !shaderPackYield && hasVisionBladeInInventory();
        applyGammaBoost(minecraft, shouldBoost);
    }

    private static void applyGammaBoost(Minecraft minecraft, boolean shouldBoost) {
        if (minecraft == null || minecraft.options == null) {
            return;
        }
        OptionInstance<Double> gamma = minecraft.options.gamma();
        double currentGamma = gamma.get();
        double targetGamma = gammaFieldLookupFailed ? 1.0D : FULL_BRIGHT_GAMMA;
        if (shouldBoost) {
            if (!gammaBoostActive) {
                savedGamma = currentGamma;
                gammaBoostActive = true;
            } else if (!sameGamma(currentGamma, targetGamma) && !sameGamma(currentGamma, savedGamma)) {
                savedGamma = currentGamma;
            }

            if (!sameGamma(currentGamma, targetGamma)) {
                setGammaValue(gamma, FULL_BRIGHT_GAMMA);
            }
        } else if (gammaBoostActive) {
            if (savedGamma >= 0.0D && sameGamma(currentGamma, targetGamma)) {
                setGammaValue(gamma, savedGamma);
            }
            gammaBoostActive = false;
            savedGamma = -1.0D;
        }
    }

    private static void setGammaValue(OptionInstance<Double> gamma, double value) {
        Field valueField = getGammaValueField(gamma);
        if (valueField == null) {
            gamma.set(clampGamma(value));
            return;
        }

        try {
            valueField.set(gamma, value);
        } catch (IllegalAccessException | IllegalArgumentException exception) {
            gammaValueField = null;
            gammaFieldLookupFailed = true;
            if (!gammaFieldWarningLogged) {
                AnnihilationBladeex.LOGGER.warn("Failed to write gamma option value reflectively", exception);
                gammaFieldWarningLogged = true;
            }
            gamma.set(clampGamma(value));
        }
    }

    private static Field getGammaValueField(OptionInstance<Double> gamma) {
        if (gammaFieldLookupFailed) {
            return null;
        }
        if (gammaValueField != null && isGammaValueField(gammaValueField, gamma)) {
            return gammaValueField;
        }

        gammaValueField = null;
        for (Field field : gamma.getClass().getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (!Modifier.isStatic(modifiers) && canHoldGammaValue(field) && isGammaValueField(field, gamma)) {
                gammaValueField = field;
                return field;
            }
        }

        gammaFieldLookupFailed = true;
        if (!gammaFieldWarningLogged) {
            AnnihilationBladeex.LOGGER.warn("Could not locate mutable OptionInstance value field for gamma fullbright");
            gammaFieldWarningLogged = true;
        }
        return null;
    }

    private static boolean canHoldGammaValue(Field field) {
        Class<?> type = field.getType();
        return type == double.class || type == Double.class || type == Object.class || Number.class.isAssignableFrom(type);
    }

    private static boolean isGammaValueField(Field field, OptionInstance<Double> gamma) {
        try {
            field.setAccessible(true);
            Object originalValue = field.get(gamma);
            if (!(originalValue instanceof Number number) || !sameGamma(number.doubleValue(), gamma.get())) {
                return false;
            }

            double probeValue = sameGamma(gamma.get(), 0.25D) ? 0.75D : 0.25D;
            field.set(gamma, probeValue);
            boolean updatesGamma = sameGamma(gamma.get(), probeValue);
            field.set(gamma, originalValue);
            return updatesGamma && sameGamma(gamma.get(), number.doubleValue());
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return false;
        }
    }

    private static boolean sameGamma(double first, double second) {
        return Math.abs(first - second) < 1.0E-9D;
    }

    private static double clampGamma(double value) {
        return Math.max(0.0D, Math.min(1.0D, value));
    }

    private static void cache(Player player, boolean hasBlade, boolean hasInfinity) {
        lastPlayerId = player.getUUID();
        lastScanTick = player.tickCount;
        cachedHasBlade = hasBlade;
        cachedHasInfinityStellaris = hasInfinity;
    }

    private static void clearCache() {
        lastPlayerId = null;
        lastScanTick = Integer.MIN_VALUE;
        cachedHasBlade = false;
        cachedHasInfinityStellaris = false;
    }
}
