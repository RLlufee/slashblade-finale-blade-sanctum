package QWQ.QingYi.annihilationblade.infinity_stellaris.client;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.ui.StellarisStickyTooltipController;
import QWQ.QingYi.annihilationblade.stellaris.ui.StellarisTooltipCompat;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.lwjgl.glfw.GLFW;

/**
 * 无尽星空掌中观测终端 Tooltip 与策略游戏式粘滞锁定事件路由（Step 8.3 融合升级版）：
 * <ul>
 *   <li>{@link RenderTooltipEvent.GatherComponents}：记录 220ms 悬停快照，完整覆盖 JEI / EMI 传入空栈分支；</li>
 *   <li>{@link RenderTooltipEvent.Pre}：命中无尽星空时驱动蓄力进度；若已锁定则交由 {@link ScreenEvent.Render.Post} 统一绘制，
 *       并在光标沿安全走廊/面板移动时静默抑制路过杂项 Tooltip 防止遮挡；</li>
 *   <li>{@link ScreenEvent.Render.Post}：每帧驱动粘滞状态机、12 槽液态水波尾迹、透明浑天仪舒展动画并顶层接管绘制；</li>
 *   <li>{@link ScreenEvent.MouseButtonPressed.Pre} / {@link ScreenEvent.KeyPressed.Pre} / {@link ScreenEvent.Closing}：
 *       响应中键瞬锁、面板内点击深水波（防误点穿透背后容器）、黑洞舱点击切换实时/手绘原画及 0ms 外部/切屏解锁。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class InfinityStellarisTooltipEvents {
   private InfinityStellarisTooltipEvents() {
   }

   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onGatherTooltipComponents(RenderTooltipEvent.GatherComponents event) {
      if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
         return;
      }
      ItemStack stack = event.getItemStack();
      if (InfinityStellarisItemSupport.isInfinityStellaris(stack)) {
         int mx = event.getScreenWidth() / 2;
         int my = event.getScreenHeight() / 2;
         Minecraft mc = Minecraft.getInstance();
         if (mc != null && mc.getWindow() != null && mc.mouseHandler != null) {
            int guiW = mc.getWindow().getGuiScaledWidth();
            int guiH = mc.getWindow().getGuiScaledHeight();
            int winW = Math.max(1, mc.getWindow().getScreenWidth());
            int winH = Math.max(1, mc.getWindow().getScreenHeight());
            mx = (int)(mc.mouseHandler.xpos() * guiW / (double)winW);
            my = (int)(mc.mouseHandler.ypos() * guiH / (double)winH);
         }
         StellarisTooltipCompat.recordGatheredBlade(stack, mx, my);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onRenderTooltipPre(RenderTooltipEvent.Pre event) {
      if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
         if (StellarisStickyTooltipController.INSTANCE.phase() != StellarisStickyTooltipController.PinPhase.IDLE) {
            StellarisStickyTooltipController.INSTANCE.reset();
         }
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      Screen currentScreen = mc != null ? mc.screen : null;
      ItemStack stack = StellarisTooltipCompat.resolveHoveredBlade(
         event.getItemStack(), event.getX(), event.getY(), event.getComponents()
      );
      if (!InfinityStellarisItemSupport.isInfinityStellaris(stack)) {
         // 若已锁定观测终端，判定是静默抑制路过的相邻槽位 Tooltip，还是立即解锁放行
         if (StellarisStickyTooltipController.INSTANCE.shouldSuppressOtherTooltip(currentScreen, event.getX(), event.getY())) {
            event.setCanceled(true);
         } else {
            // 通知控制器已有相邻物品的提示正在展示，使退场淡出自动提速避免遮挡阅读
            StellarisStickyTooltipController.INSTANCE.notifyOtherTooltipThisFrame();
         }
         return;
      }

      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      boolean stickyEnabled = cfg.tooltipStickyPinEnabled();
      float chargeSec = cfg.tooltipStickyChargeSeconds();
      boolean liveBhAllowed = cfg.tooltipBlackHolePreviewEnabled();
      List<Component> titleOnly = List.of(stack.getHoverName());

      InfinityStellarisTooltipRenderer.ComputedLayout layout = InfinityStellarisTooltipRenderer.computeLayout(
         event.getGraphics().guiWidth(),
         event.getGraphics().guiHeight(),
         event.getFont(),
         stack,
         event.getX(),
         event.getY()
      );

      boolean delegatedToPinnedPost = StellarisStickyTooltipController.INSTANCE.onBladeTooltipHovered(
         currentScreen,
         stack,
         titleOnly,
         layout.geometry(),
         event.getX(),
         event.getY(),
         stickyEnabled,
         chargeSec,
         liveBhAllowed
      );

      if (delegatedToPinnedPost) {
         // 满环进入锁定或已处于锁定态：交由本帧随后的 ScreenEvent.Render.Post 顶层单次绘制，零双绘零闪烁
         event.setCanceled(true);
         return;
      }

      try (StellarisTooltipCompat.Guard ignored = StellarisTooltipCompat.suppressModernUi()) {
         StellarisStickyTooltipController.FrameInteraction interaction =
            StellarisStickyTooltipController.INSTANCE.snapshotInteraction(liveBhAllowed);
         InfinityStellarisTooltipRenderer.renderWithLayout(
            event.getGraphics(),
            event.getFont(),
            stack,
            titleOnly,
            layout,
            event.getX(),
            event.getY(),
            interaction
         );
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onScreenRenderPost(ScreenEvent.Render.Post event) {
      if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
         if (StellarisStickyTooltipController.INSTANCE.phase() != StellarisStickyTooltipController.PinPhase.IDLE) {
            StellarisStickyTooltipController.INSTANCE.reset();
         }
         return;
      }

      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      boolean liveBhAllowed = cfg.tooltipBlackHolePreviewEnabled();
      boolean shouldDrawPinned = StellarisStickyTooltipController.INSTANCE.tickOnScreenRenderPost(
         event.getScreen(),
         event.getMouseX(),
         event.getMouseY(),
         cfg.tooltipStickyPinEnabled(),
         liveBhAllowed
      );
      if (!shouldDrawPinned) {
         return;
      }

      StellarisStickyTooltipController controller = StellarisStickyTooltipController.INSTANCE;
      StellarisStickyTooltipController.PinnedGeometry geom = controller.renderPostGeometry();
      ItemStack postStack = controller.renderPostStack();
      Minecraft mc = Minecraft.getInstance();
      if (geom == null || postStack.isEmpty() || mc == null || mc.font == null) {
         controller.unpin();
         return;
      }

      try (StellarisTooltipCompat.Guard ignored = StellarisTooltipCompat.suppressModernUi()) {
         StellarisStickyTooltipController.FrameInteraction interaction = controller.snapshotInteraction(liveBhAllowed);
         if (interaction.visibilityAlpha() <= 0.002F) {
            return;
         }
         InfinityStellarisTooltipRenderer.renderPinned(
            event.getGuiGraphics(),
            mc.font,
            postStack,
            controller.renderPostTitle(),
            geom,
            event.getMouseX(),
            event.getMouseY(),
            interaction
         );
         if (controller.isPinned()) {
            controller.markRenderedPinnedThisFrame();
         }
      }
   }

   /**
    * 最前置鼠标按键隔离屏障（先于所有 ScreenEvent 与第三方模组监听器执行）：
    * 同步拦截按下（GLFW_PRESS）与抬起（GLFW_RELEASE），根治点击玻璃面板/黑洞舱时触发背后 JEI 查配方/查用途及原版组件交互。
    */
   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onRawMouseButtonPre(InputEvent.MouseButton.Pre event) {
      if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.screen == null || mc.getOverlay() != null || mc.getWindow() == null || mc.mouseHandler == null) {
         return;
      }
      int winW = Math.max(1, mc.getWindow().getScreenWidth());
      int winH = Math.max(1, mc.getWindow().getScreenHeight());
      double mouseX = mc.mouseHandler.xpos() * (double)mc.getWindow().getGuiScaledWidth() / (double)winW;
      double mouseY = mc.mouseHandler.ypos() * (double)mc.getWindow().getGuiScaledHeight() / (double)winH;
      int button = event.getButton();
      int action = event.getAction();

      if (action == GLFW.GLFW_PRESS) {
         StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
         boolean consumed = StellarisStickyTooltipController.INSTANCE.onMouseButtonPressed(
            mc.screen,
            mouseX,
            mouseY,
            button,
            cfg.tooltipStickyPinEnabled(),
            cfg.tooltipBlackHolePreviewEnabled()
         );
         if (consumed) {
            event.setCanceled(true);
         }
      } else if (action == GLFW.GLFW_RELEASE) {
         boolean consumed = StellarisStickyTooltipController.INSTANCE.onMouseButtonReleased(
            mc.screen,
            mouseX,
            mouseY,
            button
         );
         if (consumed) {
            event.setCanceled(true);
         }
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenMousePressedPre(ScreenEvent.MouseButtonPressed.Pre event) {
      if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
         return;
      }
      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      boolean consumed = StellarisStickyTooltipController.INSTANCE.onMouseButtonPressed(
         event.getScreen(),
         event.getMouseX(),
         event.getMouseY(),
         event.getButton(),
         cfg.tooltipStickyPinEnabled(),
         cfg.tooltipBlackHolePreviewEnabled()
      );
      if (consumed) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenMouseReleasedPre(ScreenEvent.MouseButtonReleased.Pre event) {
      if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
         return;
      }
      boolean consumed = StellarisStickyTooltipController.INSTANCE.onMouseButtonReleased(
         event.getScreen(),
         event.getMouseX(),
         event.getMouseY(),
         event.getButton()
      );
      if (consumed) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenMouseDraggedPre(ScreenEvent.MouseDragged.Pre event) {
      if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
         return;
      }
      boolean consumed = StellarisStickyTooltipController.INSTANCE.onMouseDragged(
         event.getScreen(),
         event.getMouseX(),
         event.getMouseY(),
         event.getMouseButton()
      );
      if (consumed) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenMouseScrolledPre(ScreenEvent.MouseScrolled.Pre event) {
      if (!ModConfig.CLIENT.clientTooltips.enableInfinityStellarisRenderer.getValue()) {
         return;
      }
      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      boolean consumed = StellarisStickyTooltipController.INSTANCE.onMouseScrolled(
         event.getScreen(),
         event.getMouseX(),
         event.getMouseY(),
         event.getScrollDelta(),
         cfg.tooltipStickyPinEnabled()
      );
      if (consumed) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenKeyPressedPre(ScreenEvent.KeyPressed.Pre event) {
      if (StellarisStickyTooltipController.INSTANCE.onKeyPressed(event.getKeyCode())) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onScreenKeyReleasedPre(ScreenEvent.KeyReleased.Pre event) {
      if (StellarisStickyTooltipController.INSTANCE.onKeyReleased(event.getKeyCode())) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onScreenClosing(ScreenEvent.Closing event) {
      StellarisStickyTooltipController.INSTANCE.reset();
   }
}
