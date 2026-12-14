package QWQ.QingYi.annihilationblade.annihilation_blade.client;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.AnnihilationBladeDefinitions;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusBlueprintInspector;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusCausalField;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusCausalHistory;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusLiquidGlassPass;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusPoemDirector;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusResonanceField;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusResonanceVfxRenderer;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusShardField;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusStickyTooltipController;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusTooltipShowcaseController;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.modern_ui.ModernUiCompat;
import QWQ.QingYi.annihilationblade.modern_ui.TooltipStackBridge;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.lwjgl.glfw.GLFW;

/**
 * 湮灭之刃掌中终焉档案终端事件路由（Step T1 精修版）：
 * <ul>
 *   <li>{@link EventPriority#HIGHEST} + {@link ModernUiCompat#suppressTooltip()} + {@link TooltipStackBridge} 根治 Modern UI 重影与 JEI 空栈；</li>
 *   <li>托管 360° 外环蓄力锁定、独立平滑淡入淡出、蓝图双态瞬切、左键 360° 轨道拖拽、滚轮缩放与 1 SA + 6 SE 微缩法则演示；</li>
 *   <li>最前置 {@link InputEvent.MouseButton.Pre} 成对拦截按下与抬起，零误吞外部点击、零穿透背后容器/JEI；</li>
 *   <li>支持 {@code /terminus debug test tooltip} 实机居中调试预览。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class TerminusTooltipEvents {
   private static final TooltipStackBridge STACK_BRIDGE = new TooltipStackBridge(TerminusTooltipRenderer::shouldRender);
   private static ItemStack debugPreviewStack = ItemStack.EMPTY;
   private static int lastDebugBurstCycleIdx = -1;
   private static int lastDebugDismissCycleIdx = -1;
   private static TerminusLiquidGlassPass.DebugPreviewMode lastDebugCausalMode = TerminusLiquidGlassPass.DebugPreviewMode.OFF;
   private static int lastDebugEchoCycleIdx = -1;
   private static float lastDebugCausalTimeSec = -1.0F;

   private TerminusTooltipEvents() {
   }

   /** 清理全部调试预览静态游标与缓存栈（切回 OFF、切换模式或登出世界时调用，杜绝同模式再次开启失灵）。 */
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

   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onGatherTooltipComponents(RenderTooltipEvent.GatherComponents event) {
      if (!ModConfig.CLIENT.clientTooltips.enableAnnihilationBladeRenderer.getValue()) {
         return;
      }
      STACK_BRIDGE.onGatherComponents(event);
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onRenderTooltipPre(RenderTooltipEvent.Pre event) {
      if (!ModConfig.CLIENT.clientTooltips.enableAnnihilationBladeRenderer.getValue()) {
         if (TerminusStickyTooltipController.INSTANCE.phase() != TerminusStickyTooltipController.PinPhase.IDLE) {
            TerminusStickyTooltipController.INSTANCE.reset();
         }
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      Screen currentScreen = mc != null ? mc.screen : null;
      TerminusStickyTooltipController ctrl = TerminusStickyTooltipController.INSTANCE;

      // E 键奇点全吸闭幕演出进行期间，屏保式独占画布，防止其他物品 Tooltip 打断闭幕大片
      if (ctrl.isSingularityDismissActive()) {
         event.setCanceled(true);
         return;
      }

      ItemStack stack = STACK_BRIDGE.resolveHoveredStack(
         event.getItemStack(), event.getX(), event.getY(), event.getComponents()
      );
      if (!TerminusTooltipRenderer.shouldRender(stack)) {
         if (ctrl.shouldSuppressOtherTooltip(currentScreen, event.getX(), event.getY())) {
            event.setCanceled(true);
         } else {
            ctrl.notifyOtherTooltipThisFrame();
         }
         return;
      }

      // E 键奇点坍缩后的「暂时禁用特殊 Tooltip」模式：
      //   - 已安装并启用 Modern UI Tooltip -> 不取消事件，无缝交由 Modern UI 渲染；
      //   - 未安装 Modern UI（或未开启其 Tooltip）-> 直接取消事件，彻底不显示任何 Tooltip！
      if (ctrl.isTemporarilyDisabled()) {
         ctrl.noteDisabledBladeHovered(currentScreen);
         if (!ModernUiCompat.isTooltipEnabled()) {
            event.setCanceled(true);
         }
         return;
      }

      TerminusConfigSnapshot cfg = TerminusConfigSnapshot.current();
      boolean liquidReady = TerminusLiquidGlassPass.INSTANCE.canRender();
      if (!liquidReady && (ctrl.phase() != TerminusStickyTooltipController.PinPhase.IDLE || ctrl.isSingularityDismissActive())) {
         ctrl.reset();
      }
      float chargeSec = EngineConfigSnapshot.current().tooltipStickyChargeSeconds();
      List<Component> titleOnly = List.of(stack.getHoverName());
      TerminusTooltipRenderer.ComputedLayout layout = TerminusTooltipRenderer.computeLayout(
         event.getGraphics().guiWidth(),
         event.getGraphics().guiHeight(),
         event.getFont(),
         stack,
         event.getX(),
         event.getY()
      );

      boolean delegatedToPinnedPost = TerminusStickyTooltipController.INSTANCE.onBladeTooltipHovered(
         currentScreen,
         stack,
         titleOnly,
         layout.geometry(),
         event.getX(),
         event.getY(),
         liquidReady && cfg.tooltipStickyPinEnabled(),
         chargeSec
      );
      if (delegatedToPinnedPost) {
         event.setCanceled(true);
         return;
      }

      try (ModernUiCompat.Guard ignored = ModernUiCompat.suppressTooltip()) {
         TerminusStickyTooltipController.FrameInteraction inter = TerminusStickyTooltipController.INSTANCE.snapshotInteraction();
         TerminusTooltipRenderer.renderWithLayout(
            event.getGraphics(), event.getFont(), stack, titleOnly, layout, event.getX(), event.getY(), inter
         );
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onScreenRenderPost(ScreenEvent.Render.Post event) {
      if (!isInteractiveTooltipAvailable()) {
         TerminusStickyTooltipController ctrl = TerminusStickyTooltipController.INSTANCE;
         if (ctrl.phase() != TerminusStickyTooltipController.PinPhase.IDLE || ctrl.isSingularityDismissActive()) {
            ctrl.reset();
         }
         return;
      }

      TerminusConfigSnapshot cfg = TerminusConfigSnapshot.current();
      TerminusStickyTooltipController ctrl = TerminusStickyTooltipController.INSTANCE;
      boolean shouldDraw = ctrl.tickOnScreenRenderPost(
         event.getScreen(), event.getMouseX(), event.getMouseY(), cfg.tooltipStickyPinEnabled()
      );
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

      // 窗口缩放 / F11 切换全屏 / 修改 GUI 缩放时，避免旧分辨率坐标造成黑洞与命中盒错位
      int curGuiW = event.getGuiGraphics().guiWidth();
      int curGuiH = event.getGuiGraphics().guiHeight();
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
            event.getGuiGraphics(), mc.font, postStack, ctrl.renderPostTitle(),
            geom, event.getMouseX(), event.getMouseY(), inter
         );
         if (ctrl.isPinned()) {
            ctrl.markRenderedPinnedThisFrame();
         }
      }
   }

   /** 调试指令预览层（开启 /terminus debug test tooltip <mode> 时在 HUD 顶层居中展示）。 */
   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onRenderGuiOverlayPost(RenderGuiOverlayEvent.Post event) {
      if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) {
         return;
      }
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
      int guiW = event.getGuiGraphics().guiWidth();
      int guiH = event.getGuiGraphics().guiHeight();
      TerminusTooltipRenderer.ComputedLayout layout = TerminusTooltipRenderer.computeCenteredDebugLayout(guiW, guiH, mc.font, debugPreviewStack);

      TerminusTooltipShowcaseController.LawType dbgLaw = mode.debugLawType();
      TerminusTooltipShowcaseController.ShowcaseState sc;
      if (dbgLaw != TerminusTooltipShowcaseController.LawType.NONE) {
         float prog = (float)((System.currentTimeMillis() % (long)(dbgLaw.durationSec * 1000.0F)) / (dbgLaw.durationSec * 1000.0F));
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
      float tSec = (float)(System.currentTimeMillis() % 3600000L) / 1000.0F;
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

      // DEFAULT 调试模式循环演示 360° 外环顺时针蓄力；BURST 演示 4.8s 三幕；POEM 演示诗句短弧与蚀刻改字；DISMISS 演示 2.95s 闭幕落句
      float chargeProg = pinnedPreview ? 1.0F : ((tSec * 0.35F) % 1.0F);
      float bhBirthScale = 1.0F;
      float shardDeploy = 1.0F;
      float visAlpha = 1.0F;
      float burstPinFlash = 0.0F;
      float ringAlpha = pureGaze ? 0.0F : 1.0F;
      float dismissProg = 0.0F;
      TerminusPoemDirector.ClosingSnapshot closingSnap = TerminusPoemDirector.ClosingSnapshot.INACTIVE;

      if (mode == TerminusLiquidGlassPass.DebugPreviewMode.POEM) {
         // 每 4.2s 轮播三句短弧排开 + 同步循环演示终章「执此刃者 → 无需胜利」金银刃线蚀刻改字
         int lineIdx = ((int)(tSec / 4.2F)) % TerminusPoemDirector.DRIFTING_POEM_LINE_COUNT;
         float etchCycle = (tSec % 4.2F) / 4.2F;
         float etchP = net.minecraft.util.Mth.clamp((etchCycle - 0.15F) / 0.55F, 0.0F, 1.0F);
         boolean mut = etchP >= 0.48F;
         TerminusShardField.INSTANCE.setDebugPoemLineOverride(lineIdx);
         TerminusPoemDirector.INSTANCE.setDebugOverride(etchP, mut);
      } else {
         TerminusShardField.INSTANCE.setDebugPoemLineOverride(-1);
         TerminusPoemDirector.INSTANCE.setDebugOverride(-1.0F, false);
      }

      // T1.6-D/E 空间因果联动与蓝图结构溯源调试预览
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
            if (Screen.hasShiftDown()) {
               previewBpMix = 1.0F;
               if (mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_TIME_PHANTOM) {
                  TerminusBlueprintInspector.INSTANCE.setDebugFocusOverride(TerminusBlueprintInspector.FocusKind.TIME_WINDOW, 1);
               } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_VOID_ZONE
                  || mode == TerminusLiquidGlassPass.DebugPreviewMode.RES_HARMONIC) {
                  int step = ((int)(tSec / 2.6F)) % 2;
                  TerminusBlueprintInspector.INSTANCE.setDebugFocusOverride(
                     step == 0 ? TerminusBlueprintInspector.FocusKind.VOID_ZONE : TerminusBlueprintInspector.FocusKind.TIME_WINDOW, 1
                  );
               }
            } else {
               TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
            }
         } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_SCAN) {
            // 4.4s 扫描波完整循环：0..0.7s 正扫入 -> 1.5s 蓝图刀鞘分离与编号驻留 -> 0.7s 反扫退回 -> 1.5s 虚空对照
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
            int step = ((int)(tSec / 2.8F)) % 4;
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
            int step = ((int)(tSec / 2.8F)) % 3;
            if (step == 0) {
               TerminusBlueprintInspector.INSTANCE.setDebugFocusOverride(TerminusBlueprintInspector.FocusKind.CUT, 1);
            } else if (step == 1) {
               TerminusBlueprintInspector.INSTANCE.setDebugFocusOverride(TerminusBlueprintInspector.FocusKind.VORTEX, 1);
            } else {
               TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
            }
            lastDebugCausalTimeSec = tSec;
         } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_RIFT_CUT) {
            // 每 3.6s 循环叠加一次弯折三维刀体突刺展示，直观看清“裂界 → 断空”弯折联动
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
            if (Screen.hasShiftDown()) {
               previewBpMix = 1.0F;
            }
         } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_ECHO) {
            int echoCycle = (int)(tSec / 3.8F);
            float cycleU = (tSec % 3.8F) / 3.8F;
            if (echoCycle != lastDebugEchoCycleIdx) {
               lastDebugEchoCycleIdx = echoCycle;
               TerminusCausalField.INSTANCE.populateDebugCutThenRift();
               TerminusCausalField.INSTANCE.undoLastIntervention();
            }
            float echoDt = lastDebugCausalTimeSec < 0.0F ? 0.016F : net.minecraft.util.Mth.clamp(tSec - lastDebugCausalTimeSec, 0.0F, 0.05F);
            lastDebugCausalTimeSec = tSec;
            TerminusCausalField.INSTANCE.tick(echoDt);
            TerminusCausalHistory.INSTANCE.populateDebugEchoPreview(
               TerminusShardField.INSTANCE, cycleU, layout.clusterCx(), layout.clusterCy()
            );
            if (Screen.hasShiftDown()) {
               previewBpMix = 1.0F;
            }
         } else {
            lastDebugCausalTimeSec = tSec;
            if (Screen.hasShiftDown()) {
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
         // 每 4.2s 循环播放：前 0.6s 满展定格 -> 2.95s 完整闭幕五幕（全吸/坍缩/停顿细刃/落句/熄灭）-> 0.65s 静默重来
         int dismissCycleIdx = (int)(tSec / 4.2F);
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
            float spinPhase = net.minecraft.util.Mth.clamp(dSec / TerminusPoemDirector.DISMISS_COLLAPSE_END_SEC, 0.0F, 1.0F);
            orbitYaw += spinPhase * 2.4F;
            camDist += spinPhase * 3.8F;
         } else if (cycle >= 0.60F + TerminusPoemDirector.DISMISS_TOTAL_SEC) {
            visAlpha = 0.0F;
         }
      } else if (mode == TerminusLiquidGlassPass.DebugPreviewMode.BURST) {
         int cycleIdx = (int)(tSec / 4.8F);
         if (cycleIdx != lastDebugBurstCycleIdx) {
            lastDebugBurstCycleIdx = cycleIdx;
            TerminusShardField.INSTANCE.rollNewFractureSession();
         }
         float cycle = tSec % 4.8F;
         if (cycle < 4.0F) {
            visAlpha = net.minecraft.util.Mth.clamp(cycle / 0.16F, 0.0F, 1.0F);
            bhBirthScale = TerminusStickyTooltipController.evalBlackHoleBirthScale(cycle);
            shardDeploy = TerminusStickyTooltipController.evalShardDeployProgress(cycle);
            float introU = net.minecraft.util.Mth.clamp(cycle / TerminusStickyTooltipController.ACT2_SHARD_BURST_START_SEC, 0.0F, 1.0F);
            float introInv = (1.0F - introU) * (1.0F - introU) * (1.0F - introU);
            orbitYaw -= introInv * 0.44F;
            orbitPitch -= introInv * 0.14F;
            camDist += introInv * 4.4F;
            if (cycle >= TerminusStickyTooltipController.ACT2_SHARD_BURST_START_SEC) {
               burstPinFlash = (float)Math.exp(-(cycle - TerminusStickyTooltipController.ACT2_SHARD_BURST_START_SEC) * 5.0) * 0.85F;
            }
         } else {
            float colU = net.minecraft.util.Mth.clamp(1.0F - (cycle - 4.0F) / 0.58F, 0.0F, 1.0F);
            visAlpha = colU * colU * (3.0F - 2.0F * colU);
            bhBirthScale = net.minecraft.util.Mth.lerp(visAlpha * visAlpha, 0.06F, 1.0F);
            float fastS = net.minecraft.util.Mth.clamp((visAlpha - 0.18F) / 0.82F, 0.0F, 1.0F);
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
         event.getGuiGraphics(), mc.font, debugPreviewStack, List.of(debugPreviewStack.getHoverName()),
         layout, guiW / 2, guiH / 2, inter
      );
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onRawMouseButtonPre(InputEvent.MouseButton.Pre event) {
      if (!isInteractiveTooltipAvailable()) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.screen == null || mc.getOverlay() != null || mc.getWindow() == null || mc.mouseHandler == null) {
         return;
      }
      int winW = Math.max(1, mc.getWindow().getScreenWidth());
      int winH = Math.max(1, mc.getWindow().getScreenHeight());
      double mx = mc.mouseHandler.xpos() * (double)mc.getWindow().getGuiScaledWidth() / (double)winW;
      double my = mc.mouseHandler.ypos() * (double)mc.getWindow().getGuiScaledHeight() / (double)winH;

      if (event.getAction() == GLFW.GLFW_PRESS) {
         boolean consumed = TerminusStickyTooltipController.INSTANCE.onMouseButtonPressed(
            mc.screen, mx, my, event.getButton(), TerminusConfigSnapshot.current().tooltipStickyPinEnabled()
         );
         if (consumed) {
            event.setCanceled(true);
         }
      } else if (event.getAction() == GLFW.GLFW_RELEASE) {
         if (TerminusStickyTooltipController.INSTANCE.onMouseButtonReleased(mc.screen, mx, my, event.getButton())) {
            event.setCanceled(true);
         }
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenMousePressedPre(ScreenEvent.MouseButtonPressed.Pre event) {
      if (!isInteractiveTooltipAvailable()) {
         return;
      }
      if (TerminusStickyTooltipController.INSTANCE.onMouseButtonPressed(
         event.getScreen(), event.getMouseX(), event.getMouseY(), event.getButton(),
         TerminusConfigSnapshot.current().tooltipStickyPinEnabled()
      )) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenMouseReleasedPre(ScreenEvent.MouseButtonReleased.Pre event) {
      if (!isInteractiveTooltipAvailable()) {
         return;
      }
      if (TerminusStickyTooltipController.INSTANCE.onMouseButtonReleased(
         event.getScreen(), event.getMouseX(), event.getMouseY(), event.getButton()
      )) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenMouseDraggedPre(ScreenEvent.MouseDragged.Pre event) {
      if (!isInteractiveTooltipAvailable()) {
         return;
      }
      if (TerminusStickyTooltipController.INSTANCE.onMouseDragged(
         event.getScreen(), event.getMouseX(), event.getMouseY(), event.getMouseButton()
      )) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenMouseScrolledPre(ScreenEvent.MouseScrolled.Pre event) {
      if (!isInteractiveTooltipAvailable()) {
         return;
      }
      if (TerminusStickyTooltipController.INSTANCE.onMouseScrolled(
         event.getScreen(), event.getMouseX(), event.getMouseY(), event.getScrollDelta(),
         TerminusConfigSnapshot.current().tooltipStickyPinEnabled()
      )) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenKeyPressedPre(ScreenEvent.KeyPressed.Pre event) {
      if (!isInteractiveTooltipAvailable()) {
         return;
      }
      if (TerminusStickyTooltipController.INSTANCE.onKeyPressed(event.getScreen(), event.getKeyCode())) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenKeyReleasedPre(ScreenEvent.KeyReleased.Pre event) {
      if (!isInteractiveTooltipAvailable()) {
         return;
      }
      if (TerminusStickyTooltipController.INSTANCE.onKeyReleased(event.getKeyCode())) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onScreenClosing(ScreenEvent.Closing event) {
      STACK_BRIDGE.clear();
      TerminusStickyTooltipController.INSTANCE.reset();
   }
}
