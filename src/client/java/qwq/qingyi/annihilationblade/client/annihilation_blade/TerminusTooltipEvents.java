package qwq.qingyi.annihilationblade.client.annihilation_blade;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.annihilation_blade.AnnihilationBladeDefinitions;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusConfigSnapshot;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusBlueprintInspector;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusCausalField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusCausalHistory;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusGuiColorPass;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusLiquidGlassPass;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusPoemDirector;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusResonanceField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusResonanceVfxRenderer;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusShardField;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusStickyTooltipController;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui.TerminusTooltipShowcaseController;
import qwq.qingyi.annihilationblade.client.render.CustomTooltipDispatcher;
import qwq.qingyi.annihilationblade.client.render.ScreenInputRouter;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.modern_ui.ModernUiCompat;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gui.CutsceneHudGuard;

/**
 * 湮灭之刃交互式黑洞碎镜 Tooltip 档案终端事件路由
 * （MC 26.1.2 {@link CustomTooltipDispatcher} + {@link ScreenInputRouter} + {@link CutsceneHudGuard} 适配版）。
 */
public final class TerminusTooltipEvents {
    private static boolean registered;
    private static ItemStack debugPreviewStack = ItemStack.EMPTY;
    private static int lastDebugBurstCycleIdx = -1;
    private static int lastDebugDismissCycleIdx = -1;
    private static TerminusLiquidGlassPass.DebugPreviewMode lastDebugCausalMode = TerminusLiquidGlassPass.DebugPreviewMode.OFF;
    private static int lastDebugEchoCycleIdx = -1;
    private static float lastDebugCausalTimeSec = -1.0F;

    private TerminusTooltipEvents() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;

        CustomTooltipDispatcher.registerHandler(new CustomTooltipDispatcher.CustomTooltipHandler() {
            @Override
            public String handlerId() {
                return "annihilation_blade_terminus_60";
            }

            @Override
            public boolean shouldHandle(ItemStack stack) {
                return TerminusTooltipEvents.shouldHandle(stack);
            }

            @Override
            public boolean tryRender(
                    GuiGraphicsExtractor graphics,
                    Font font,
                    ItemStack stack,
                    int x,
                    int y,
                    @Nullable List<ClientTooltipComponent> vanillaComponents
            ) {
                return TerminusTooltipEvents.tryRender(graphics, font, stack, x, y);
            }
        });

        CustomTooltipDispatcher.registerOtherTooltipGuard(new CustomTooltipDispatcher.OtherTooltipGuard() {
            @Override
            public String guardId() {
                return "annihilation_blade_terminus_sticky";
            }

            @Override
            public boolean shouldSuppressOtherTooltip(int mouseX, int mouseY) {
                TerminusStickyTooltipController ctrl = TerminusStickyTooltipController.INSTANCE;
                if (!ModConfig.CLIENT.clientTooltips.enableAnnihilationBladeRenderer.getValue()) {
                    if (ctrl.phase() != TerminusStickyTooltipController.PinPhase.IDLE) {
                        ctrl.reset();
                    }
                    return false;
                }
                if (ctrl.isSingularityDismissActive()) {
                    return true;
                }
                Minecraft mc = Minecraft.getInstance();
                Screen currentScreen = mc != null ? mc.screen : null;
                if (ctrl.shouldSuppressOtherTooltip(currentScreen, mouseX, mouseY)) {
                    return true;
                }
                ctrl.notifyOtherTooltipThisFrame();
                return false;
            }
        });

        ScreenInputRouter.registerListener(new ScreenInputRouter.ScreenInteractionListener() {
            @Override
            public String listenerId() {
                return "annihilation_blade_terminus_sticky";
            }

            @Override
            public void onAfterExtract(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY, float tickDelta) {
                handleScreenRenderPost(screen, graphics, mouseX, mouseY);
            }

            @Override
            public void onScreenRemove(Screen screen) {
                TerminusStickyTooltipController.INSTANCE.reset();
            }

            @Override
            public boolean onMouseClick(Screen screen, MouseButtonEvent event) {
                if (!isInteractiveTooltipAvailable()) {
                    return false;
                }
                return TerminusStickyTooltipController.INSTANCE.onMouseButtonPressed(
                        screen,
                        event.x(),
                        event.y(),
                        event.button(),
                        TerminusConfigSnapshot.current().tooltipStickyPinEnabled()
                );
            }

            @Override
            public boolean onMouseRelease(Screen screen, MouseButtonEvent event) {
                if (!isInteractiveTooltipAvailable()) {
                    return false;
                }
                return TerminusStickyTooltipController.INSTANCE.onMouseButtonReleased(
                        screen,
                        event.x(),
                        event.y(),
                        event.button()
                );
            }

            @Override
            public boolean onMouseDrag(Screen screen, MouseButtonEvent event, double horizontalAmount, double verticalAmount) {
                if (!isInteractiveTooltipAvailable()) {
                    return false;
                }
                return TerminusStickyTooltipController.INSTANCE.onMouseDragged(
                        screen,
                        event.x(),
                        event.y(),
                        event.button()
                );
            }

            @Override
            public boolean onMouseScroll(
                    Screen screen,
                    double mouseX,
                    double mouseY,
                    double horizontalAmount,
                    double verticalAmount
            ) {
                if (!isInteractiveTooltipAvailable()) {
                    return false;
                }
                return TerminusStickyTooltipController.INSTANCE.onMouseScrolled(
                        screen,
                        mouseX,
                        mouseY,
                        verticalAmount,
                        TerminusConfigSnapshot.current().tooltipStickyPinEnabled()
                );
            }

            @Override
            public boolean onKeyPress(Screen screen, KeyEvent event) {
                if (!isInteractiveTooltipAvailable()) {
                    return false;
                }
                return TerminusStickyTooltipController.INSTANCE.onKeyPressed(screen, event.key());
            }

            @Override
            public boolean onKeyRelease(Screen screen, KeyEvent event) {
                if (!isInteractiveTooltipAvailable()) {
                    return false;
                }
                return TerminusStickyTooltipController.INSTANCE.onKeyReleased(event.key());
            }
        });

        // 注册 /terminus debug test tooltip <mode> HUD 顶层居中调试预览层
        CutsceneHudGuard.registerPostOverlay(
                "terminus_tooltip_debug_preview",
                (graphics, deltaTracker) -> renderDebugHudPreview(graphics)
        );
    }

    /** 清理全部调试预览静态游标与缓存栈（切回 OFF、切换模式或登出世界时调用）。 */
    public static void clearDebugPreviewState() {
        debugPreviewStack = ItemStack.EMPTY;
        lastDebugBurstCycleIdx = -1;
        lastDebugDismissCycleIdx = -1;
        lastDebugCausalMode = TerminusLiquidGlassPass.DebugPreviewMode.OFF;
        lastDebugEchoCycleIdx = -1;
        lastDebugCausalTimeSec = -1.0F;
    }

    private static boolean isInteractiveTooltipAvailable() {
        return ModConfig.CLIENT.clientTooltips.enableAnnihilationBladeRenderer.getValue()
                && TerminusLiquidGlassPass.INSTANCE.canRender();
    }

    public static boolean shouldHandle(ItemStack stack) {
        if (!ModConfig.CLIENT.clientTooltips.enableAnnihilationBladeRenderer.getValue()
                || !TerminusTooltipRenderer.shouldRender(stack)) {
            return false;
        }
        TerminusStickyTooltipController ctrl = TerminusStickyTooltipController.INSTANCE;
        if (ctrl.isTemporarilyDisabled()) {
            Minecraft mc = Minecraft.getInstance();
            ctrl.noteDisabledBladeHovered(mc != null ? mc.screen : null);
            // 若已启用 Modern UI Tooltip 则放行给 Modern UI；否则仍由本处理器拦截隐藏
            return !ModernUiCompat.isTooltipEnabled();
        }
        return true;
    }

    public static boolean tryRender(GuiGraphicsExtractor graphics, Font font, ItemStack stack, int x, int y) {
        TerminusStickyTooltipController ctrl = TerminusStickyTooltipController.INSTANCE;
        if (!ModConfig.CLIENT.clientTooltips.enableAnnihilationBladeRenderer.getValue()) {
            if (ctrl.phase() != TerminusStickyTooltipController.PinPhase.IDLE) {
                ctrl.reset();
            }
            return false;
        }
        if (ctrl.isSingularityDismissActive()) {
            return true;
        }

        Minecraft mc = Minecraft.getInstance();
        Screen currentScreen = mc != null ? mc.screen : null;

        // E 键奇点坍缩后的「暂时禁用特殊 Tooltip」模式：
        //   - 已安装并启用 Modern UI Tooltip -> 返回 false 交由 Modern UI 渲染；
        //   - 未安装 Modern UI（或未开启其 Tooltip）-> 返回 true 拦截原版 Tooltip，彻底不显示！
        if (ctrl.isTemporarilyDisabled()) {
            ctrl.noteDisabledBladeHovered(currentScreen);
            return !ModernUiCompat.isTooltipEnabled();
        }

        TerminusConfigSnapshot cfg = TerminusConfigSnapshot.current();
        boolean liquidReady = TerminusLiquidGlassPass.INSTANCE.canRender();
        if (!liquidReady && (ctrl.phase() != TerminusStickyTooltipController.PinPhase.IDLE || ctrl.isSingularityDismissActive())) {
            ctrl.reset();
        }
        float chargeSec = EngineConfigSnapshot.current().tooltipStickyChargeSeconds();
        List<Component> titleOnly = List.of(stack.getHoverName());
        TerminusTooltipRenderer.ComputedLayout layout = TerminusTooltipRenderer.computeLayout(
                graphics.guiWidth(),
                graphics.guiHeight(),
                font,
                stack,
                x,
                y
        );

        boolean delegatedToPinnedPost = ctrl.onBladeTooltipHovered(
                currentScreen,
                stack,
                titleOnly,
                layout.geometry(),
                x,
                y,
                liquidReady && cfg.tooltipStickyPinEnabled(),
                chargeSec
        );
        if (delegatedToPinnedPost) {
            return true;
        }

        try (ModernUiCompat.Guard ignored = ModernUiCompat.suppressTooltip()) {
            TerminusStickyTooltipController.FrameInteraction inter = ctrl.snapshotInteraction();
            TerminusTooltipRenderer.renderWithLayout(graphics, font, stack, titleOnly, layout, x, y, inter);
            return true;
        }
    }

    private static void handleScreenRenderPost(Screen screen, GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (!isInteractiveTooltipAvailable()) {
            TerminusStickyTooltipController ctrl = TerminusStickyTooltipController.INSTANCE;
            if (ctrl.phase() != TerminusStickyTooltipController.PinPhase.IDLE || ctrl.isSingularityDismissActive()) {
                ctrl.reset();
            }
            return;
        }

        TerminusConfigSnapshot cfg = TerminusConfigSnapshot.current();
        TerminusStickyTooltipController ctrl = TerminusStickyTooltipController.INSTANCE;
        boolean shouldDraw = ctrl.tickOnScreenRenderPost(screen, mouseX, mouseY, cfg.tooltipStickyPinEnabled());
        if (!shouldDraw) {
            return;
        }

        TerminusStickyTooltipController.PinnedGeometry geom = ctrl.renderPostGeometry();
        ItemStack postStack = ctrl.renderPostStack();
        Minecraft mc = Minecraft.getInstance();
        if (geom == null || postStack.isEmpty() || mc == null || mc.font == null) {
            ctrl.unpin();
            return;
        }

        int curGuiW = graphics.guiWidth();
        int curGuiH = graphics.guiHeight();
        if (geom.screenW() != curGuiW || geom.screenH() != curGuiH) {
            if (ctrl.isSingularityDismissActive()) {
                ctrl.recenterDismissGeometry(curGuiW, curGuiH);
                geom = ctrl.renderPostGeometry();
                if (geom == null) {
                    return;
                }
            } else {
                ctrl.reset();
                return;
            }
        }

        try (ModernUiCompat.Guard ignored = ModernUiCompat.suppressTooltip()) {
            TerminusStickyTooltipController.FrameInteraction inter = ctrl.snapshotInteraction();
            if (inter.visibilityAlpha() <= 0.002F) {
                return;
            }
            TerminusTooltipRenderer.renderPinned(
                    graphics, mc.font, postStack, ctrl.renderPostTitle(),
                    geom, mouseX, mouseY, inter
            );
            if (ctrl.isPinned()) {
                ctrl.markRenderedPinnedThisFrame();
            }
        }
    }

    /** 调试指令预览层（开启 /terminus debug test tooltip <mode> 时在 HUD 顶层居中展示）。 */
    private static void renderDebugHudPreview(GuiGraphicsExtractor graphics) {
        TerminusLiquidGlassPass.DebugPreviewMode mode = TerminusLiquidGlassPass.INSTANCE.debugPreviewMode();
        if (mode == TerminusLiquidGlassPass.DebugPreviewMode.OFF) {
            if (lastDebugCausalMode != TerminusLiquidGlassPass.DebugPreviewMode.OFF
                    || !debugPreviewStack.isEmpty()
                    || lastDebugBurstCycleIdx != -1
                    || lastDebugDismissCycleIdx != -1
                    || lastDebugEchoCycleIdx != -1) {
                clearDebugPreviewState();
            }
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null || mc.screen != null) {
            return;
        }
        if (debugPreviewStack.isEmpty()) {
            debugPreviewStack = AnnihilationBladeDefinitions.createStack(mc.level);
        }
        int guiW = graphics.guiWidth();
        int guiH = graphics.guiHeight();
        TerminusTooltipRenderer.ComputedLayout layout = TerminusTooltipRenderer.computeCenteredDebugLayout(guiW, guiH, mc.font, debugPreviewStack);

        TerminusTooltipShowcaseController.LawType dbgLaw = mode.debugLawType();
        TerminusTooltipShowcaseController.ShowcaseState sc;
        if (dbgLaw != TerminusTooltipShowcaseController.LawType.NONE) {
            float prog = (float) ((System.currentTimeMillis() % (long) (dbgLaw.durationSec * 1000.0F)) / (dbgLaw.durationSec * 1000.0F));
            float inten = TerminusTooltipShowcaseController.evalLawIntensity(prog);
            float originY = dbgLaw == TerminusTooltipShowcaseController.LawType.DANKONG
                    ? (layout.mainY() + layout.mainH() * 0.5F)
                    : (layout.mainY() + layout.mainH() * 0.55F);
            sc = new TerminusTooltipShowcaseController.ShowcaseState(
                    dbgLaw, prog, inten, 3.7F,
                    layout.mainX() + layout.mainW() * 0.5F, originY,
                    0.7071F, 0.7071F, null
            );
        } else {
            sc = TerminusTooltipShowcaseController.ShowcaseState.IDLE;
        }

        boolean bpInspectPreview = mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_SCAN
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_CUT_RIFT
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_RIFT_CUT;
        boolean resPreview = mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_FRACTURE
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_TIME_PHANTOM
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_VOID_ZONE
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_ECHO_CHAIN
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_HARMONIC;
        boolean causalPreview = mode == TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_CUT_RIFT
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_RIFT_CUT
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_ECHO
                || bpInspectPreview
                || resPreview;
        boolean pinnedPreview = mode == TerminusLiquidGlassPass.DebugPreviewMode.PINNED
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.ORBIT
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.CLOSEUP
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.POEM
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.DISMISS
                || causalPreview
                || dbgLaw != TerminusTooltipShowcaseController.LawType.NONE;
        float tSec = (float) (System.currentTimeMillis() % 3600000L) / 1000.0F;
        float orbitYaw = mode == TerminusLiquidGlassPass.DebugPreviewMode.ORBIT
                ? (0.92F + tSec * 0.22F)
                : (mode == TerminusLiquidGlassPass.DebugPreviewMode.CLOSEUP ? -0.22F : TerminusStickyTooltipController.DEFAULT_ORBIT_YAW);
        float orbitPitch = mode == TerminusLiquidGlassPass.DebugPreviewMode.ORBIT
                ? 0.62F
                : (mode == TerminusLiquidGlassPass.DebugPreviewMode.CLOSEUP ? 0.11F : TerminusStickyTooltipController.DEFAULT_ORBIT_PITCH);
        float camDist = mode == TerminusLiquidGlassPass.DebugPreviewMode.CLOSEUP
                ? 8.4F
                : (mode == TerminusLiquidGlassPass.DebugPreviewMode.ORBIT ? 13.4F : TerminusStickyTooltipController.DEFAULT_CAM_DIST);
        boolean pureGaze = mode == TerminusLiquidGlassPass.DebugPreviewMode.ORBIT
                || mode == TerminusLiquidGlassPass.DebugPreviewMode.CLOSEUP;

        float chargeProg = pinnedPreview ? 1.0F : ((tSec * 0.35F) % 1.0F);
        float bhBirthScale = 1.0F;
        float shardDeploy = 1.0F;
        float visAlpha = 1.0F;
        float burstPinFlash = 0.0F;
        float ringAlpha = pureGaze ? 0.0F : 1.0F;
        float dismissProg = 0.0F;
        TerminusPoemDirector.ClosingSnapshot closingSnap = TerminusPoemDirector.ClosingSnapshot.INACTIVE;

        if (mode == TerminusLiquidGlassPass.DebugPreviewMode.POEM) {
            int lineIdx = ((int) (tSec / 4.2F)) % TerminusPoemDirector.DRIFTING_POEM_LINE_COUNT;
            float etchCycle = (tSec % 4.2F) / 4.2F;
            float etchP = Mth.clamp((etchCycle - 0.15F) / 0.55F, 0.0F, 1.0F);
            boolean mut = etchP >= 0.48F;
            TerminusShardField.INSTANCE.setDebugPoemLineOverride(lineIdx);
            TerminusPoemDirector.INSTANCE.setDebugOverride(etchP, mut);
        } else {
            TerminusShardField.INSTANCE.setDebugPoemLineOverride(-1);
            TerminusPoemDirector.INSTANCE.setDebugOverride(-1.0F, false);
        }

        float previewBpMix = mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT ? 1.0F : 0.0F;
        float previewBpEdge = 0.0F;
        if (causalPreview) {
            if (mode != lastDebugCausalMode) {
                lastDebugCausalMode = mode;
                lastDebugEchoCycleIdx = -1;
                TerminusCausalHistory.INSTANCE.clearDebugEchoPreview();
                TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
                if (mode == TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_CUT_RIFT
                        || mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_SCAN
                        || mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_CUT_RIFT) {
                    TerminusCausalField.INSTANCE.populateDebugCutThenRift();
                } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_RIFT_CUT
                        || mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_RIFT_CUT) {
                    TerminusCausalField.INSTANCE.populateDebugRiftThenCut();
                } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_ECHO) {
                    TerminusCausalField.INSTANCE.populateDebugCutThenRift();
                } else if (resPreview) {
                    TerminusCausalField.INSTANCE.resetSessionImmediate();
                    TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
                }
            }
            if (resPreview) {
                lastDebugCausalTimeSec = tSec;
                if (mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_FRACTURE) {
                    float cycU = (tSec % TerminusResonanceField.PARTITION_TOTAL_SEC) / TerminusResonanceField.PARTITION_TOTAL_SEC;
                    TerminusResonanceField.INSTANCE.populateDebugFracture(TerminusCausalField.INSTANCE, cycU);
                } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_TIME_PHANTOM) {
                    float cycU = (tSec % TerminusResonanceField.PHANTOM_TOTAL_SEC) / TerminusResonanceField.PHANTOM_TOTAL_SEC;
                    TerminusResonanceField.INSTANCE.populateDebugTimePhantom(
                            TerminusCausalField.INSTANCE, TerminusShardField.INSTANCE, TerminusCausalHistory.INSTANCE, cycU
                    );
                } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_VOID_ZONE) {
                    float cycU = (tSec % TerminusResonanceField.PHANTOM_TOTAL_SEC) / TerminusResonanceField.PHANTOM_TOTAL_SEC;
                    TerminusResonanceField.INSTANCE.populateDebugVoidZone(
                            TerminusCausalField.INSTANCE, TerminusShardField.INSTANCE, TerminusCausalHistory.INSTANCE, cycU
                    );
                } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_ECHO_CHAIN) {
                    float cycU = (tSec % 3.2F) / 3.2F;
                    TerminusResonanceField.INSTANCE.populateDebugEchoChain(
                            TerminusCausalField.INSTANCE, TerminusShardField.INSTANCE, TerminusCausalHistory.INSTANCE, cycU
                    );
                    TerminusCausalHistory.INSTANCE.populateDebugEchoPreview(
                            TerminusShardField.INSTANCE, cycU, layout.clusterCx(), layout.clusterCy()
                    );
                } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_HARMONIC) {
                    float cycU = (tSec % TerminusResonanceField.PHANTOM_TOTAL_SEC) / TerminusResonanceField.PHANTOM_TOTAL_SEC;
                    TerminusResonanceField.INSTANCE.populateDebugHarmonic(
                            TerminusCausalField.INSTANCE, TerminusShardField.INSTANCE, TerminusCausalHistory.INSTANCE, cycU
                    );
                }
                if (TerminusGuiColorPass.isShiftDown()) {
                    previewBpMix = 1.0F;
                    if (mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_TIME_PHANTOM) {
                        TerminusBlueprintInspector.INSTANCE.setDebugFocusOverride(TerminusBlueprintInspector.FocusKind.TIME_WINDOW, 1);
                    } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_VOID_ZONE
                            || mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_HARMONIC) {
                        int step = ((int) (tSec / 2.6F)) % 2;
                        TerminusBlueprintInspector.INSTANCE.setDebugFocusOverride(
                                step == 0 ? TerminusBlueprintInspector.FocusKind.VOID_ZONE : TerminusBlueprintInspector.FocusKind.TIME_WINDOW, 1
                        );
                    }
                } else {
                    TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
                }
            } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_SCAN) {
                float cyc = tSec % 4.4F;
                float u;
                if (cyc < 0.70F) {
                    u = cyc / 0.70F;
                } else if (cyc < 2.20F) {
                    u = 1.0F;
                } else if (cyc < 2.90F) {
                    u = 1.0F - (cyc - 2.20F) / 0.70F;
                } else {
                    u = 0.0F;
                }
                previewBpMix = u * u * (3.0F - 2.0F * u);
                previewBpEdge = 4.0F * u * (1.0F - u);
                TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
                lastDebugCausalTimeSec = tSec;
            } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_CUT_RIFT) {
                previewBpMix = 1.0F;
                int step = ((int) (tSec / 2.8F)) % 4;
                if (step == 0) {
                    TerminusBlueprintInspector.INSTANCE.setDebugFocusOverride(TerminusBlueprintInspector.FocusKind.CUT, 1);
                } else if (step == 1) {
                    TerminusBlueprintInspector.INSTANCE.setDebugFocusOverride(TerminusBlueprintInspector.FocusKind.VORTEX, 1);
                } else if (step == 2) {
                    TerminusBlueprintInspector.INSTANCE.setDebugFocusOverride(TerminusBlueprintInspector.FocusKind.CUT, 2);
                } else {
                    TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
                }
                lastDebugCausalTimeSec = tSec;
            } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_RIFT_CUT) {
                previewBpMix = 1.0F;
                int step = ((int) (tSec / 2.8F)) % 3;
                if (step == 0) {
                    TerminusBlueprintInspector.INSTANCE.setDebugFocusOverride(TerminusBlueprintInspector.FocusKind.CUT, 1);
                } else if (step == 1) {
                    TerminusBlueprintInspector.INSTANCE.setDebugFocusOverride(TerminusBlueprintInspector.FocusKind.VORTEX, 1);
                } else {
                    TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
                }
                lastDebugCausalTimeSec = tSec;
            } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_RIFT_CUT) {
                float cycle = tSec % 3.6F;
                if (cycle < 1.95F) {
                    float prog = cycle / 1.95F;
                    float inten = TerminusTooltipShowcaseController.evalLawIntensity(prog);
                    TerminusTooltipShowcaseController.BladeMotionState bm = new TerminusTooltipShowcaseController.BladeMotionState(
                            true, prog, inten, 0.84F, 0.542F, 0.34F
                    );
                    sc = new TerminusTooltipShowcaseController.ShowcaseState(
                            TerminusTooltipShowcaseController.LawType.DANKONG, prog, inten, 3.7F,
                            layout.clusterCx(), layout.clusterCy(), 0.84F, 0.542F, null, bm
                    );
                }
                if (TerminusGuiColorPass.isShiftDown()) {
                    previewBpMix = 1.0F;
                }
            } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_ECHO) {
                int echoCycle = (int) (tSec / 3.8F);
                float cycleU = (tSec % 3.8F) / 3.8F;
                if (echoCycle != lastDebugEchoCycleIdx) {
                    lastDebugEchoCycleIdx = echoCycle;
                    TerminusCausalField.INSTANCE.populateDebugCutThenRift();
                    TerminusCausalField.INSTANCE.undoLastIntervention();
                }
                float echoDt = lastDebugCausalTimeSec < 0.0F ? 0.016F : Mth.clamp(tSec - lastDebugCausalTimeSec, 0.0F, 0.05F);
                lastDebugCausalTimeSec = tSec;
                TerminusCausalField.INSTANCE.tick(echoDt);
                TerminusCausalHistory.INSTANCE.populateDebugEchoPreview(
                        TerminusShardField.INSTANCE, cycleU, layout.clusterCx(), layout.clusterCy()
                );
                if (TerminusGuiColorPass.isShiftDown()) {
                    previewBpMix = 1.0F;
                }
            } else {
                lastDebugCausalTimeSec = tSec;
                if (TerminusGuiColorPass.isShiftDown()) {
                    previewBpMix = 1.0F;
                }
            }
        } else if (lastDebugCausalMode != TerminusLiquidGlassPass.DebugPreviewMode.OFF) {
            lastDebugCausalMode = TerminusLiquidGlassPass.DebugPreviewMode.OFF;
            lastDebugCausalTimeSec = -1.0F;
            TerminusCausalField.INSTANCE.resetSessionImmediate();
            TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
            TerminusCausalHistory.INSTANCE.clearDebugEchoPreview();
            TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
        }

        if (mode == TerminusLiquidGlassPass.DebugPreviewMode.DISMISS) {
            int dismissCycleIdx = (int) (tSec / 4.2F);
            float cycle = tSec % 4.2F;
            if (cycle >= 0.60F && cycle < 0.60F + TerminusPoemDirector.DISMISS_TOTAL_SEC) {
                float dSec = cycle - 0.60F;
                if (dismissCycleIdx != lastDebugDismissCycleIdx) {
                    lastDebugDismissCycleIdx = dismissCycleIdx;
                    TerminusShardField.INSTANCE.beginSingularityAbsorbAll();
                }
                closingSnap = TerminusPoemDirector.evaluateClosing(dSec, 1.0F, true);
                dismissProg = closingSnap.progressNorm();
                visAlpha = closingSnap.masterAlpha();
                bhBirthScale = closingSnap.blackHoleScale();
                shardDeploy = closingSnap.absorbPhase() < 0.999F ? 1.0F : 0.0F;
                ringAlpha = closingSnap.ringAlphaScale();
                float spinPhase = Mth.clamp(dSec / TerminusPoemDirector.DISMISS_COLLAPSE_END_SEC, 0.0F, 1.0F);
                orbitYaw += spinPhase * 2.4F;
                camDist += spinPhase * 3.8F;
            } else if (cycle >= 0.60F + TerminusPoemDirector.DISMISS_TOTAL_SEC) {
                visAlpha = 0.0F;
            }
        } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.BURST) {
            int cycleIdx = (int) (tSec / 4.8F);
            if (cycleIdx != lastDebugBurstCycleIdx) {
                lastDebugBurstCycleIdx = cycleIdx;
                TerminusShardField.INSTANCE.rollNewFractureSession();
            }
            float cycle = tSec % 4.8F;
            if (cycle < 4.0F) {
                visAlpha = Mth.clamp(cycle / 0.16F, 0.0F, 1.0F);
                bhBirthScale = TerminusStickyTooltipController.evalBlackHoleBirthScale(cycle);
                shardDeploy = TerminusStickyTooltipController.evalShardDeployProgress(cycle);
                float introU = Mth.clamp(cycle / TerminusStickyTooltipController.ACT2_SHARD_BURST_START_SEC, 0.0F, 1.0F);
                float introInv = (1.0F - introU) * (1.0F - introU) * (1.0F - introU);
                orbitYaw -= introInv * 0.44F;
                orbitPitch -= introInv * 0.14F;
                camDist += introInv * 4.4F;
                if (cycle >= TerminusStickyTooltipController.ACT2_SHARD_BURST_START_SEC) {
                    burstPinFlash = (float) Math.exp(-(cycle - TerminusStickyTooltipController.ACT2_SHARD_BURST_START_SEC) * 5.0) * 0.85F;
                }
            } else {
                float colU = Mth.clamp(1.0F - (cycle - 4.0F) / 0.58F, 0.0F, 1.0F);
                visAlpha = colU * colU * (3.0F - 2.0F * colU);
                bhBirthScale = Mth.lerp(visAlpha * visAlpha, 0.06F, 1.0F);
                float fastS = Mth.clamp((visAlpha - 0.18F) / 0.82F, 0.0F, 1.0F);
                shardDeploy = fastS * fastS;
            }
        }
        boolean previewBp = previewBpMix >= 0.5F;
        TerminusStickyTooltipController.FrameInteraction inter = new TerminusStickyTooltipController.FrameInteraction(
                chargeProg,
                pinnedPreview,
                burstPinFlash,
                pinnedPreview ? 1.0F : 0.0F,
                true,
                0.0F,
                0.0F,
                0.0F,
                0.0F,
                false,
                orbitYaw,
                orbitPitch,
                camDist,
                TerminusStickyTooltipController.DEFAULT_ROLL_RAD,
                mode == TerminusLiquidGlassPass.DebugPreviewMode.ORBIT ? 0.25F : 0.0F,
                0.0F,
                0.0F,
                0.0F,
                pureGaze ? 0.0F : 1.0F,
                ringAlpha,
                pureGaze,
                false,
                previewBpMix,
                previewBpEdge,
                previewBp,
                visAlpha,
                bhBirthScale,
                shardDeploy,
                sc,
                dismissProg,
                closingSnap
        );
        TerminusTooltipRenderer.renderWithLayout(
                graphics, mc.font, debugPreviewStack, List.of(debugPreviewStack.getHoverName()),
                layout, guiW / 2, guiH / 2, inter
        );
    }
}
