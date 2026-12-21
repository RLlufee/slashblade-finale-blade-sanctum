package qwq.qingyi.annihilationblade.render_engine.gui;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.EngineCutsceneBridge;

/**
 * Fabric 26.1.2 电影过场原版 HUD 守卫与后置覆层注册中心（替代 NeoForge {@code RenderGuiLayerEvent / RenderGuiEvent}）。
 * <p>
 * <ul>
 *   <li>通过 {@link HudElementRegistry#replaceElement} 无侵入包装 13 个原版战斗/状态 HUD 层
 *       （完整覆盖 1.21.1 过场抑制清单，同时保留聊天栏、字幕与暂停菜单不受破坏）；</li>
 *   <li>自动联动 {@link EngineCutsceneBridge#isAnyCutsceneActive()}，并允许各武器注册独立抑制谓词；</li>
 *   <li>通过 {@link HudElementRegistry#addLast} 暴露统一过场后置 HUD 叠加层入口，供 2.39:1 电影遥测、
 *       深红真空坍缩警报与现实格式化告警横幅挂载。</li>
 * </ul>
 */
public final class CutsceneHudGuard {
    private record SuppressEntry(String id, BooleanSupplier condition) {
    }

    private record OverlayEntry(String id, HudElement element) {
    }

    private static final List<Identifier> GUARDED_VANILLA_LAYERS = List.of(
            VanillaHudElements.MISC_OVERLAYS,
            VanillaHudElements.CROSSHAIR,
            VanillaHudElements.HOTBAR,
            VanillaHudElements.ARMOR_BAR,
            VanillaHudElements.HEALTH_BAR,
            VanillaHudElements.FOOD_BAR,
            VanillaHudElements.AIR_BAR,
            VanillaHudElements.MOUNT_HEALTH,
            VanillaHudElements.INFO_BAR,
            VanillaHudElements.EXPERIENCE_LEVEL,
            VanillaHudElements.HELD_ITEM_TOOLTIP,
            VanillaHudElements.MOB_EFFECTS,
            VanillaHudElements.BOSS_BAR
    );

    private static final List<SuppressEntry> SUPPRESS_CONDITIONS = new CopyOnWriteArrayList<>();
    private static final List<OverlayEntry> POST_OVERLAYS = new CopyOnWriteArrayList<>();
    private static boolean registered;
    private static int wrappedLayerCount;

    private CutsceneHudGuard() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        int wrapped = 0;
        for (Identifier layerId : GUARDED_VANILLA_LAYERS) {
            HudElementRegistry.replaceElement(layerId, original -> (graphics, deltaTracker) -> {
                if (shouldSuppressVanillaHud()) {
                    return;
                }
                original.extractRenderState(graphics, deltaTracker);
            });
            wrapped++;
        }
        wrappedLayerCount = wrapped;

        HudElementRegistry.addLast(
                AnnihilationBladeex.prefix("cutscene_hud_overlay"),
                (graphics, deltaTracker) -> {
                    if (POST_OVERLAYS.isEmpty()) {
                        return;
                    }
                    for (int i = 0; i < POST_OVERLAYS.size(); i++) {
                        POST_OVERLAYS.get(i).element().extractRenderState(graphics, deltaTracker);
                    }
                }
        );
    }

    public static void registerSuppressCondition(String id, @Nullable BooleanSupplier condition) {
        if (id == null || id.isEmpty() || condition == null) {
            return;
        }
        SUPPRESS_CONDITIONS.removeIf(entry -> entry.id().equals(id));
        SUPPRESS_CONDITIONS.add(new SuppressEntry(id, condition));
    }

    public static void registerPostOverlay(String id, @Nullable HudElement overlay) {
        if (id == null || id.isEmpty() || overlay == null) {
            return;
        }
        POST_OVERLAYS.removeIf(entry -> entry.id().equals(id));
        POST_OVERLAYS.add(new OverlayEntry(id, overlay));
    }

    public static boolean shouldSuppressVanillaHud() {
        if (EngineCutsceneBridge.isAnyCutsceneActive()) {
            return true;
        }
        for (int i = 0; i < SUPPRESS_CONDITIONS.size(); i++) {
            if (SUPPRESS_CONDITIONS.get(i).condition().getAsBoolean()) {
                return true;
            }
        }
        return false;
    }

    public static int wrappedLayerCount() {
        return wrappedLayerCount;
    }

    public static String statusSummary() {
        return "CutsceneHudGuard(layers=" + wrappedLayerCount + ", overlays=" + POST_OVERLAYS.size() + ")";
    }
}
