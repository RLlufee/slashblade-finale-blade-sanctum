package QWQ.QingYi.annihilationblade.nightfall_dragon.client;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.modern_ui.ModernUiCompat;
import QWQ.QingYi.annihilationblade.modern_ui.TooltipStackBridge;
import QWQ.QingYi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions;
import QWQ.QingYi.annihilationblade.nightfall_dragon.item.NightfallDragonItemSupport;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallConfigSnapshot;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip.NightfallTooltipLayout;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip.NightfallTooltipRenderer;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip.NightfallTooltipState;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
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
 * 魔龙夜陨 Tooltip 3.0「立体黑曜囚龙封诏」客户端事件路由与双 Mixin 协作入口。
 * <p>
 * <ul>
 *   <li>与 {@code NightfallGuiTooltipMixin}（{@code GuiGraphics#renderTooltipInternal} 前置接管）及
 *       {@code NightfallTooltipInputMixin}（{@code KeyboardHandler#keyPress} 前置输入拦截）协同，规避 Modern UI 重影与 JEI 键位抢占；</li>
 *   <li>通过 {@link TooltipStackBridge} 兼容 JEI/EMI 空栈悬停路径；</li>
 *   <li>支持 1A 即时悬停、按住 Shift 展开副碑、悬停按 Z 纯客户端切态预览（聚焦 EditBox 自动放行）以及中键/Alt 轻钉选。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class NightfallTooltipEvents {
   public enum DebugPreviewMode {
      OFF(-1, false, false),
      SEALED(0, false, false),
      AWAKENED(1, false, false),
      FINAL(2, false, false),
      DETAIL(2, true, false),
      NARROW(2, true, true);

      public final int formId;
      public final boolean showDetail;
      public final boolean forceNarrow;

      DebugPreviewMode(int formId, boolean showDetail, boolean forceNarrow) {
         this.formId = formId;
         this.showDetail = showDetail;
         this.forceNarrow = forceNarrow;
      }
   }

   private static final TooltipStackBridge STACK_BRIDGE = new TooltipStackBridge(NightfallDragonItemSupport::isNightfallDragon);
   private static volatile DebugPreviewMode debugMode = DebugPreviewMode.OFF;
   private static ItemStack debugPreviewStack = ItemStack.EMPTY;

   private NightfallTooltipEvents() {
   }

   public static void setDebugPreviewMode(DebugPreviewMode mode) {
      debugMode = mode != null ? mode : DebugPreviewMode.OFF;
      if (debugMode == DebugPreviewMode.OFF) {
         debugPreviewStack = ItemStack.EMPTY;
      }
   }

   public static DebugPreviewMode debugPreviewMode() {
      return debugMode;
   }

   public static boolean isEnabledAndReady() {
      return ModConfig.CLIENT.clientTooltips.enableNightfallDragonRenderer.getValue()
         && NightfallConfigSnapshot.current().rendererEnabled()
         && NightfallTooltipRenderer.canRender();
   }

   /**
    * 供 {@code NightfallGuiTooltipMixin} 在 {@code GuiGraphics#renderTooltipInternal} HEAD 调用的底层前置拦截入口。
    * 返回 {@code true} 表示本帧已由魔龙立体封诏渲染器接管（或由轻钉选态静默抑制），应立即取消原版/Modern UI 后续绘制。
    */
   public static boolean tryInterceptGuiTooltip(
      GuiGraphics graphics,
      Font font,
      @Nullable ItemStack rawStack,
      List<ClientTooltipComponent> components,
      int x,
      int y
   ) {
      if (!isEnabledAndReady()) {
         if (NightfallTooltipState.INSTANCE.isPinned()) {
            NightfallTooltipState.INSTANCE.unpin();
         }
         return false;
      }
      ItemStack safeRaw = rawStack != null ? rawStack : ItemStack.EMPTY;
      ItemStack resolved = STACK_BRIDGE.resolveHoveredStack(safeRaw, x, y, components);
      return handleTooltipDispatch(graphics, font, resolved, x, y);
   }

   /**
    * 供 {@code NightfallTooltipInputMixin} 在 {@code KeyboardHandler#keyPress} HEAD 调用的键盘前置路由。
    * 聚焦任何 {@link EditBox} 时放行，避免影响聊天框、铁砧或 JEI 搜索框打字。
    */
   public static boolean tryConsumeKeyPress(@Nullable Screen screen, int key, int action, int modifiers) {
      if (action != GLFW.GLFW_PRESS || screen == null || !isEnabledAndReady()) {
         return false;
      }
      if (isTextInputFocused(screen)) {
         return false;
      }
      NightfallTooltipState state = NightfallTooltipState.INSTANCE;
      if (!state.isInteractiveActive(screen)) {
         return false;
      }
      if (key == GLFW.GLFW_KEY_ESCAPE && state.isPinned()) {
         state.unpin();
         return true;
      }
      if (key == GLFW.GLFW_KEY_Z) {
         state.cyclePreviewForm();
         return true;
      }
      if (key == GLFW.GLFW_KEY_LEFT_ALT || key == GLFW.GLFW_KEY_RIGHT_ALT) {
         Minecraft mc = Minecraft.getInstance();
         if (mc != null && mc.getWindow() != null && mc.mouseHandler != null) {
            int guiW = mc.getWindow().getGuiScaledWidth();
            int guiH = mc.getWindow().getGuiScaledHeight();
            int winW = Math.max(1, mc.getWindow().getScreenWidth());
            int winH = Math.max(1, mc.getWindow().getScreenHeight());
            float mx = (float)(mc.mouseHandler.xpos() * (double)guiW / (double)winW);
            float my = (float)(mc.mouseHandler.ypos() * (double)guiH / (double)winH);
            return state.togglePin(screen, guiW, guiH, mx, my);
         }
      }
      return false;
   }

   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onGatherTooltipComponents(RenderTooltipEvent.GatherComponents event) {
      if (!ModConfig.CLIENT.clientTooltips.enableNightfallDragonRenderer.getValue()) {
         return;
      }
      STACK_BRIDGE.onGatherComponents(event);
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onRenderTooltipPre(RenderTooltipEvent.Pre event) {
      if (!isEnabledAndReady()) {
         if (NightfallTooltipState.INSTANCE.isPinned()) {
            NightfallTooltipState.INSTANCE.unpin();
         }
         return;
      }
      ItemStack resolved = STACK_BRIDGE.resolveHoveredStack(
         event.getItemStack(), event.getX(), event.getY(), event.getComponents()
      );
      if (handleTooltipDispatch(event.getGraphics(), event.getFont(), resolved, event.getX(), event.getY())) {
         event.setCanceled(true);
      }
   }

   private static boolean handleTooltipDispatch(GuiGraphics graphics, Font font, ItemStack resolved, int x, int y) {
      Minecraft mc = Minecraft.getInstance();
      Screen currentScreen = mc != null ? mc.screen : null;
      NightfallTooltipState state = NightfallTooltipState.INSTANCE;

      if (!NightfallDragonItemSupport.isNightfallDragon(resolved)) {
         return state.shouldSuppressOtherTooltip(currentScreen, x, y);
      }

      int guiW = graphics.guiWidth();
      int guiH = graphics.guiHeight();
      // 轻钉选态下由 ScreenEvent.Render.Post 顶层单次绘制，避免双绘闪烁
      if (state.isPinned()) {
         return true;
      }

      NightfallTooltipLayout.ComputedLayout layout = state.onHovered(currentScreen, resolved, guiW, guiH, x, y);
      try (ModernUiCompat.Guard ignored = ModernUiCompat.suppressTooltip()) {
         NightfallTooltipRenderer.INSTANCE.render(graphics, font, resolved, layout, state);
      }
      return true;
   }

   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onScreenRenderPost(ScreenEvent.Render.Post event) {
      if (!isEnabledAndReady()) {
         if (NightfallTooltipState.INSTANCE.isPinned()) {
            NightfallTooltipState.INSTANCE.unpin();
         }
         return;
      }
      NightfallTooltipState state = NightfallTooltipState.INSTANCE;
      int guiW = event.getGuiGraphics().guiWidth();
      int guiH = event.getGuiGraphics().guiHeight();
      boolean shouldDrawPinned = state.tickOnScreenRenderPost(
         event.getScreen(), guiW, guiH, event.getMouseX(), event.getMouseY()
      );
      if (!shouldDrawPinned) {
         return;
      }
      NightfallTooltipLayout.ComputedLayout pinnedLayout = state.pinnedLayout();
      ItemStack stack = state.activeStack();
      Minecraft mc = Minecraft.getInstance();
      if (pinnedLayout == null || stack.isEmpty() || mc == null) {
         state.unpin();
         return;
      }
      try (ModernUiCompat.Guard ignored = ModernUiCompat.suppressTooltip()) {
         NightfallTooltipRenderer.INSTANCE.render(event.getGuiGraphics(), mc.font, stack, pinnedLayout, state);
      }
   }

   /** 最前置鼠标按键隔离屏障：响应中键轻钉选与钉选石碑内热区点击，避免误点穿透背后容器或 JEI。 */
   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onRawMouseButtonPre(InputEvent.MouseButton.Pre event) {
      if (event.getAction() != GLFW.GLFW_PRESS || !isEnabledAndReady()) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.screen == null || mc.getOverlay() != null || mc.getWindow() == null || mc.mouseHandler == null) {
         return;
      }
      int guiW = mc.getWindow().getGuiScaledWidth();
      int guiH = mc.getWindow().getGuiScaledHeight();
      int winW = Math.max(1, mc.getWindow().getScreenWidth());
      int winH = Math.max(1, mc.getWindow().getScreenHeight());
      double mx = mc.mouseHandler.xpos() * (double)guiW / (double)winW;
      double my = mc.mouseHandler.ypos() * (double)guiH / (double)winH;
      if (NightfallTooltipState.INSTANCE.onMouseButtonPressed(mc.screen, mx, my, event.getButton(), guiW, guiH)) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenMousePressedPre(ScreenEvent.MouseButtonPressed.Pre event) {
      if (!isEnabledAndReady()) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      int guiW = (mc != null && mc.getWindow() != null) ? mc.getWindow().getGuiScaledWidth() : event.getScreen().width;
      int guiH = (mc != null && mc.getWindow() != null) ? mc.getWindow().getGuiScaledHeight() : event.getScreen().height;
      if (NightfallTooltipState.INSTANCE.onMouseButtonPressed(
         event.getScreen(), event.getMouseX(), event.getMouseY(), event.getButton(), guiW, guiH
      )) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onScreenClosing(ScreenEvent.Closing event) {
      STACK_BRIDGE.clear();
      NightfallTooltipState.INSTANCE.resetAll();
   }

   /** 供 /nightfall debug test tooltip 在无 GUI 时居中实时预览三态与双碑展开效果。 */
   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onRenderGuiOverlayPost(RenderGuiOverlayEvent.Post event) {
      if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) {
         return;
      }
      DebugPreviewMode mode = debugMode;
      if (mode == DebugPreviewMode.OFF || !isEnabledAndReady()) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.font == null || mc.screen != null) {
         return;
      }
      if (debugPreviewStack.isEmpty()) {
         debugPreviewStack = NightfallDragonDefinitions.createStack(mc.level);
      }
      int guiW = event.getGuiGraphics().guiWidth();
      int guiH = event.getGuiGraphics().guiHeight();
      NightfallTooltipState state = NightfallTooltipState.INSTANCE;
      state.stepDebugPreview(mode.formId, mode.showDetail, guiW, guiH);
      NightfallTooltipLayout.ComputedLayout layout = NightfallTooltipLayout.computeCentered(
         guiW, guiH, mode.showDetail ? 1.0F : 0.0F, mode.forceNarrow
      );
      NightfallTooltipRenderer.INSTANCE.render(event.getGuiGraphics(), mc.font, debugPreviewStack, layout, state);
   }

   private static boolean isTextInputFocused(Screen screen) {
      GuiEventListener focused = screen.getFocused();
      if (focused instanceof EditBox editBox && editBox.canConsumeInput()) {
         return true;
      }
      // 兼容 JEI/EMI 等自定义搜索框：只要当前聚焦控件类名含 Search/TextField/EditBox 即视为文本输入态
      if (focused != null) {
         String name = focused.getClass().getSimpleName();
         if (name.contains("TextField") || name.contains("EditBox") || name.contains("Search")) {
            return true;
         }
      }
      return false;
   }
}
