package QWQ.QingYi.annihilationblade.annihilation_blade.client;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.AnnihilationBladeDefinitions;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusLiquidGlassPass;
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

   private TerminusTooltipEvents() {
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
      ItemStack stack = STACK_BRIDGE.resolveHoveredStack(
         event.getItemStack(), event.getX(), event.getY(), event.getComponents()
      );
      if (!TerminusTooltipRenderer.shouldRender(stack)) {
         if (TerminusStickyTooltipController.INSTANCE.shouldSuppressOtherTooltip(currentScreen, event.getX(), event.getY())) {
            event.setCanceled(true);
         } else {
            TerminusStickyTooltipController.INSTANCE.notifyOtherTooltipThisFrame();
         }
         return;
      }

      TerminusConfigSnapshot cfg = TerminusConfigSnapshot.current();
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
         cfg.tooltipStickyPinEnabled(),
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
      if (!ModConfig.CLIENT.clientTooltips.enableAnnihilationBladeRenderer.getValue()) {
         if (TerminusStickyTooltipController.INSTANCE.phase() != TerminusStickyTooltipController.PinPhase.IDLE) {
            TerminusStickyTooltipController.INSTANCE.reset();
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
         sc = new TerminusTooltipShowcaseController.ShowcaseState(
            dbgLaw, prog, 1.0F, 3.7F,
            layout.mainX() + layout.mainW() * 0.5F, layout.mainY() + layout.mainH() * 0.55F,
            0.7071F, 0.7071F, null
         );
      } else {
         sc = TerminusTooltipShowcaseController.ShowcaseState.IDLE;
      }

      boolean pinnedPreview = mode == TerminusLiquidGlassPass.DebugPreviewMode.PINNED
         || mode == TerminusLiquidGlassPass.DebugPreviewMode.ORBIT
         || mode == TerminusLiquidGlassPass.DebugPreviewMode.CLOSEUP
         || mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT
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

      // DEFAULT 调试模式循环演示 360° 外环顺时针蓄力进度效果
      float chargeProg = pinnedPreview ? 1.0F : ((tSec * 0.35F) % 1.0F);
      TerminusStickyTooltipController.FrameInteraction inter = new TerminusStickyTooltipController.FrameInteraction(
         chargeProg,
         pinnedPreview,
         0.0F,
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
         pureGaze ? 0.0F : 1.0F,
         pureGaze,
         false,
         mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT ? 1.0F : 0.0F,
         0.0F,
         mode == TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT,
         1.0F,
         sc
      );
      TerminusTooltipRenderer.renderWithLayout(
         event.getGuiGraphics(), mc.font, debugPreviewStack, List.of(debugPreviewStack.getHoverName()),
         layout, guiW / 2, guiH / 2, inter
      );
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onRawMouseButtonPre(InputEvent.MouseButton.Pre event) {
      if (!ModConfig.CLIENT.clientTooltips.enableAnnihilationBladeRenderer.getValue()) {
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
      if (!ModConfig.CLIENT.clientTooltips.enableAnnihilationBladeRenderer.getValue()) {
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
      if (!ModConfig.CLIENT.clientTooltips.enableAnnihilationBladeRenderer.getValue()) {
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
      if (!ModConfig.CLIENT.clientTooltips.enableAnnihilationBladeRenderer.getValue()) {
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
      if (!ModConfig.CLIENT.clientTooltips.enableAnnihilationBladeRenderer.getValue()) {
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
      if (TerminusStickyTooltipController.INSTANCE.onKeyPressed(event.getKeyCode())) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenKeyReleasedPre(ScreenEvent.KeyReleased.Pre event) {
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
