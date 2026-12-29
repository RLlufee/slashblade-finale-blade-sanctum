package QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallRenderModule;
import QWQ.QingYi.annihilationblade.render_engine.ui.TooltipPinCoordinator;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 魔龙夜陨 Tooltip 3.0 客户端交互与平滑动画状态机（方案 1A：即时悬停 + 可选轻钉选 + 纯客户端 Z 切态预览）。
 * <p>
 * <ul>
 *   <li>即时悬停即渲染，按住 {@code Shift} 平滑展开右副碑，按 {@code Z} 纯客户端循环预览三态（不修改物品 NBT）；</li>
 *   <li>悬停期按鼠标中键或 {@code Alt} 进入轻钉选锁定态，固定碑体位置供鼠标移入观赏折棱或点击页脚热区；</li>
 *   <li>通过 {@link TooltipPinCoordinator} 与无尽星空/湮灭之刃的钉选状态互斥。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTooltipState {
   public static final NightfallTooltipState INSTANCE = new NightfallTooltipState();

   public enum HitAction {
      CYCLE_FORM,
      TOGGLE_DETAIL,
      CLOSE_DETAIL
   }

   public record HitZone(HitAction action, float x, float y, float w, float h) {
      public boolean contains(double mx, double my) {
         return mx >= this.x && mx <= this.x + this.w && my >= this.y && my <= this.y + this.h;
      }
   }

   /** 切态破链崩断抛物线飞散铁环实例。 */
   public static final class BrokenLink {
      public float x;
      public float y;
      public float vx;
      public float vy;
      public float rot;
      public float vr;
      public float life;
      public float scale;
   }

   /** 双东方盘龙躯干飘升余烬实例（保留前后深度 z 分层绘制）。 */
   public static final class DragonEmber {
      public float x;
      public float y;
      public float vx;
      public float vy;
      public float z;
      public boolean gold;
      public float life;
   }

   private final List<HitZone> hitZones = new ArrayList<>(4);
   private final List<BrokenLink> brokenLinks = new ArrayList<>(64);
   private final List<DragonEmber> dragonEmbers = new ArrayList<>(48);

   @Nullable private Screen activeScreen;
   private ItemStack activeStack = ItemStack.EMPTY;
   private boolean hoveredThisFrame;
   private long lastHoverMs;

   private boolean pinned;
   private boolean pinnedDetailToggle;
   @Nullable private NightfallTooltipLayout.ComputedLayout pinnedLayout;
   private int pinnedGuiW;
   private int pinnedGuiH;

   // 纯客户端形态预览覆写（-1 表示跟随物品实际形态）
   private int previewFormOverride = -1;

   // 连续动画平滑变量
   private float kGold;
   private float fPurple;
   private float wingSpread;
   private float detailAnim;
   private float transitionPulse;
   private float shakeMag;
   private float lightDirX;
   private float lightDirY = 0.25F;
   private float paraX;
   private float paraY;
   private float dragonPhase = 0.24F;
   private float dragonSpeedCur;
   private float haloAngle;
   private float mouseGuiX = -9999.0F;
   private float mouseGuiY = -9999.0F;
   private boolean mouseActive;
   private boolean pendingBreakChainBurst;
   private int emberRngState = 0x51A7F321;

   private long lastTickNanos;
   private long frameSeq;
   private float elapsedSec;

   private NightfallTooltipState() {
   }

   public long frameSeq() {
      return this.frameSeq;
   }

   public float elapsedSec() {
      return this.elapsedSec;
   }

   public float kGold() {
      return this.kGold;
   }

   public float fPurple() {
      return this.fPurple;
   }

   public float detailAnim() {
      return this.detailAnim;
   }

   public float transitionPulse() {
      return this.transitionPulse;
   }

   public float shakeMag() {
      return this.shakeMag;
   }

   public float lightDirX() {
      return this.lightDirX;
   }

   public float lightDirY() {
      return this.lightDirY;
   }

   public float paraX() {
      return this.paraX;
   }

   public float paraY() {
      return this.paraY;
   }

   public float wingSpread() {
      return this.wingSpread;
   }

   public float dragonPhase() {
      return this.dragonPhase;
   }

   public float haloAngle() {
      return this.haloAngle;
   }

   public float mouseGuiX() {
      return this.mouseGuiX;
   }

   public float mouseGuiY() {
      return this.mouseGuiY;
   }

   public boolean isMouseActive() {
      return this.mouseActive;
   }

   public List<BrokenLink> brokenLinks() {
      return this.brokenLinks;
   }

   public List<DragonEmber> dragonEmbers() {
      return this.dragonEmbers;
   }

   public boolean consumePendingBreakChainBurst() {
      if (!this.pendingBreakChainBurst) {
         return false;
      }
      this.pendingBreakChainBurst = false;
      return true;
   }

   public void spawnBrokenLink(float x, float y, float vx, float vy, float rot, float vr, float scale) {
      if (this.brokenLinks.size() >= 64) {
         return;
      }
      BrokenLink lk = new BrokenLink();
      lk.x = x;
      lk.y = y;
      lk.vx = vx;
      lk.vy = vy;
      lk.rot = rot;
      lk.vr = vr;
      lk.life = 1.0F;
      lk.scale = scale;
      this.brokenLinks.add(lk);
   }

   public void spawnDragonEmber(float x, float y, float z, boolean gold, float sc) {
      if (this.dragonEmbers.size() >= 48) {
         return;
      }
      DragonEmber em = new DragonEmber();
      em.x = x + (this.nextRand01() - 0.5F) * 5.0F * sc;
      em.y = y + (this.nextRand01() - 0.5F) * 5.0F * sc;
      em.vx = (this.nextRand01() - 0.5F) * 20.0F * sc;
      em.vy = -(22.0F + this.nextRand01() * 28.0F) * sc;
      em.z = z;
      em.gold = gold;
      em.life = 1.0F;
      this.dragonEmbers.add(em);
   }

   public float nextRand01() {
      int x = this.emberRngState;
      x ^= x << 13;
      x ^= x >>> 17;
      x ^= x << 5;
      this.emberRngState = x;
      return ((x & 0x7FFFFFFF) % 10000) / 10000.0F;
   }

   public boolean isPinned() {
      return this.pinned;
   }

   public int previewFormOverride() {
      return this.previewFormOverride;
   }

   public ItemStack activeStack() {
      return this.activeStack;
   }

   @Nullable
   public NightfallTooltipLayout.ComputedLayout pinnedLayout() {
      return this.pinnedLayout;
   }

   /** 当前是否正在悬停魔龙夜陨或处于轻钉选锁定态（供键盘 Z / Alt 拦截判断）。 */
   public boolean isInteractiveActive(@Nullable Screen screen) {
      if (screen == null || screen != this.activeScreen || this.activeStack.isEmpty()) {
         return false;
      }
      if (this.pinned) {
         return true;
      }
      return System.currentTimeMillis() - this.lastHoverMs <= 160L;
   }

   /** 当 RenderTooltipEvent.Pre 命中魔龙夜陨时调用，刷新活跃栈并推进一帧状态。 */
   public NightfallTooltipLayout.ComputedLayout onHovered(
      @Nullable Screen screen,
      ItemStack stack,
      int guiW,
      int guiH,
      float mouseX,
      float mouseY
   ) {
      if (screen != this.activeScreen) {
         this.unpin();
         this.activeScreen = screen;
         this.previewFormOverride = -1;
      }
      if (!ItemStack.isSameItemSameTags(this.activeStack, stack)) {
         this.activeStack = stack.copy();
         this.previewFormOverride = -1;
      }
      this.hoveredThisFrame = true;
      this.lastHoverMs = System.currentTimeMillis();

      // 若之前由无尽星空或湮灭之刃锁住了其他 Tooltip，切到魔龙时通知对方释放
      if (!this.pinned && TooltipPinCoordinator.INSTANCE.isAnyPinned()) {
         TooltipPinCoordinator.INSTANCE.releaseAll(true);
      }

      boolean detailOpen = this.isDetailOpen();
      this.stepAnimation(this.resolveEffectiveFormId(), detailOpen, guiW, guiH, mouseX, mouseY);
      return NightfallTooltipLayout.compute(guiW, guiH, mouseX, mouseY, this.detailAnim);
   }

   /** 供 ScreenEvent.Render.Post 调用：若处于轻钉选锁定态，推进动画并决定本帧是否顶层重绘。 */
   public boolean tickOnScreenRenderPost(@Nullable Screen screen, int guiW, int guiH, float mouseX, float mouseY) {
      if (screen == null || screen != this.activeScreen) {
         if (this.pinned) {
            this.unpin();
         }
         return false;
      }
      if (!this.pinned) {
         // 非钉选态若连续离开悬停超过 180ms，复位预览形态覆写
         if (!this.hoveredThisFrame && System.currentTimeMillis() - this.lastHoverMs > 180L) {
            this.previewFormOverride = -1;
            this.activeStack = ItemStack.EMPTY;
            this.hitZones.clear();
         }
         this.hoveredThisFrame = false;
         return false;
      }
      // 窗口分辨率或 GUI 缩放改变时自动释放轻钉选，防止旧坐标错位
      if (this.pinnedGuiW != guiW || this.pinnedGuiH != guiH) {
         this.unpin();
         return false;
      }
      // 检查是否被其他武器抢占了钉选归属
      if (!NightfallRenderModule.TOOLTIP_PIN_OWNER_ID.equals(TooltipPinCoordinator.INSTANCE.activeOwnerId())) {
         this.unpin();
         return false;
      }

      this.hoveredThisFrame = false;
      boolean detailOpen = this.isDetailOpen();
      this.stepAnimation(this.resolveEffectiveFormId(), detailOpen, guiW, guiH, mouseX, mouseY);
      if (this.pinnedLayout != null) {
         // 维持钉选主碑位置不变，仅随 detailAnim 展开副碑平滑过渡
         this.pinnedLayout = recomputePinnedDetail(this.pinnedLayout, this.detailAnim);
      }
      return this.pinnedLayout != null && !this.activeStack.isEmpty();
   }

   private boolean debugDetailForce;

   /** 供 /nightfall debug test tooltip 推进居中预览的周期性光照与视差动画。 */
   public void stepDebugPreview(int formId, boolean showDetail, int guiW, int guiH) {
      this.previewFormOverride = formId;
      this.debugDetailForce = showDetail;
      float fakeMouseX = guiW * (0.5F + 0.24F * Mth.sin(this.elapsedSec * 0.85F));
      float fakeMouseY = guiH * (0.5F + 0.16F * Mth.cos(this.elapsedSec * 0.62F));
      this.stepAnimation(formId, showDetail, guiW, guiH, fakeMouseX, fakeMouseY);
   }

   /** 供 /nightfall debug test tooltip break 强制触发一次一态到二态的破链崩飞。 */
   public void triggerDebugBreakChain() {
      this.previewFormOverride = 1;
      this.transitionPulse = 1.0F;
      this.shakeMag = 0.0085F;
      this.dragonPhase = 0.25F;
      this.pendingBreakChainBurst = true;
   }

   /** 是否展开副碑（常规按住 Shift；轻钉选态同时支持点击页脚切换开关；调试态支持强显）。 */
   public boolean isDetailOpen() {
      return Screen.hasShiftDown() || (this.pinned && this.pinnedDetailToggle) || this.debugDetailForce;
   }

   /** 纯客户端循环预览三形态（Z 键或点击页脚热区）。 */
   public void cyclePreviewForm() {
      int cur = this.resolveEffectiveFormId();
      int next = (cur + 1) % 3;
      this.previewFormOverride = next;
      this.transitionPulse = 1.0F;
      boolean breakChain = (cur == 0 && next != 0);
      this.shakeMag = breakChain ? 0.0085F : 0.0045F;
      if (breakChain) {
         this.dragonPhase = 0.25F;
         this.pendingBreakChainBurst = true;
      }
   }

   /** 切换轻钉选锁定态（中键或 Alt 键）。 */
   public boolean togglePin(@Nullable Screen screen, int guiW, int guiH, float mouseX, float mouseY) {
      if (!this.isInteractiveActive(screen)) {
         return false;
      }
      if (this.pinned) {
         this.unpin();
         return true;
      }
      this.pinned = true;
      this.pinnedDetailToggle = Screen.hasShiftDown();
      this.pinnedGuiW = guiW;
      this.pinnedGuiH = guiH;
      this.pinnedLayout = NightfallTooltipLayout.compute(guiW, guiH, mouseX, mouseY, this.detailAnim);
      TooltipPinCoordinator.INSTANCE.claimPin(NightfallRenderModule.TOOLTIP_PIN_OWNER_ID, true);
      return true;
   }

   /** 轻钉选态下处理鼠标点击（命中共碑内热区执行动作，命中石碑内其余区域吞掉防穿透背后容器，点外部立即解锁）。 */
   public boolean onMouseButtonPressed(@Nullable Screen screen, double mx, double my, int button, int guiW, int guiH) {
      if (!this.isInteractiveActive(screen)) {
         return false;
      }
      // 中键切换轻钉选
      if (button == 2) {
         return this.togglePin(screen, guiW, guiH, (float)mx, (float)my);
      }
      if (!this.pinned || this.pinnedLayout == null) {
         return false;
      }
      if (button == 0) {
         for (HitZone hz : this.hitZones) {
            if (hz.contains(mx, my)) {
               if (hz.action == HitAction.CYCLE_FORM) {
                  this.cyclePreviewForm();
               } else if (hz.action == HitAction.TOGGLE_DETAIL) {
                  this.pinnedDetailToggle = !this.pinnedDetailToggle;
               } else if (hz.action == HitAction.CLOSE_DETAIL) {
                  this.pinnedDetailToggle = false;
               }
               return true;
            }
         }
      }
      if (this.pinnedLayout.hitAnyStele(mx, my, this.detailAnim, 10.0F)) {
         return true;
      }
      this.unpin();
      return false;
   }

   /** 轻钉选态下若光标位于石碑上，抑制底层其他物品 Tooltip 防止遮挡阅读。 */
   public boolean shouldSuppressOtherTooltip(@Nullable Screen screen, int mx, int my) {
      if (!this.pinned || screen != this.activeScreen || this.pinnedLayout == null) {
         return false;
      }
      return this.pinnedLayout.hitAnyStele(mx, my, this.detailAnim, 14.0F);
   }

   public void unpin() {
      if (this.pinned) {
         this.pinned = false;
         this.pinnedDetailToggle = false;
         this.pinnedLayout = null;
         TooltipPinCoordinator.INSTANCE.notifyReleased(NightfallRenderModule.TOOLTIP_PIN_OWNER_ID);
      }
   }

   public void resetAll() {
      this.unpin();
      this.activeScreen = null;
      this.activeStack = ItemStack.EMPTY;
      this.previewFormOverride = -1;
      this.debugDetailForce = false;
      this.hoveredThisFrame = false;
      this.mouseActive = false;
      this.pendingBreakChainBurst = false;
      this.hitZones.clear();
      this.brokenLinks.clear();
      this.dragonEmbers.clear();
   }

   public void clearHitZones() {
      this.hitZones.clear();
   }

   public void addHitZone(HitAction action, float x, float y, float w, float h) {
      this.hitZones.add(new HitZone(action, x, y, w, h));
   }

   public int resolveEffectiveFormId() {
      if (this.previewFormOverride >= 0 && this.previewFormOverride <= 2) {
         return this.previewFormOverride;
      }
      if (this.activeStack.isEmpty()) {
         return 0;
      }
      return NightfallTooltipData.formStringToId(
         QWQ.QingYi.annihilationblade.nightfall_dragon.NightfallDragonDefinitions.getForm(this.activeStack)
      );
   }

   private void stepAnimation(int formId, boolean detailOpen, int guiW, int guiH, float mouseX, float mouseY) {
      long now = System.nanoTime();
      float dt = this.lastTickNanos == 0L ? 0.016F : Mth.clamp((now - this.lastTickNanos) / 1_000_000_000.0F, 0.0F, 0.05F);
      this.lastTickNanos = now;
      this.frameSeq++;
      this.elapsedSec += dt;

      float targetGold = formId == 1 ? 1.0F : 0.0F;
      float targetPurple = formId == 2 ? 1.0F : 0.0F;
      float targetWing = formId == 0 ? 0.0F : (formId == 1 ? 0.56F : 1.0F);
      float kBlend = Math.min(1.0F, dt * 5.2F);
      this.kGold += (targetGold - this.kGold) * kBlend;
      this.fPurple += (targetPurple - this.fPurple) * kBlend;
      this.wingSpread += (targetWing - this.wingSpread) * Math.min(1.0F, dt * 4.5F);
      this.detailAnim += ((detailOpen ? 1.0F : 0.0F) - this.detailAnim) * Math.min(1.0F, dt * 9.5F);

      this.haloAngle += dt * (formId == 0 ? 0.16F : 0.25F);
      float targetDragonSpd = formId == 0 ? 0.0F : (formId == 1 ? 0.056F : 0.050F);
      this.dragonSpeedCur += (targetDragonSpd - this.dragonSpeedCur) * Math.min(1.0F, dt * 3.0F);
      this.dragonPhase = (this.dragonPhase + this.dragonSpeedCur * dt) % 1.0F;

      if (this.transitionPulse > 0.0F) {
         this.transitionPulse = Math.max(0.0F, this.transitionPulse - dt * 1.45F);
      }
      if (this.shakeMag > 0.0F) {
         this.shakeMag = Math.max(0.0F, this.shakeMag - dt * 0.022F);
      }

      // 推进崩断铁环抛物线物理与盘龙余烬漂浮粒子
      for (int i = this.brokenLinks.size() - 1; i >= 0; i--) {
         BrokenLink lk = this.brokenLinks.get(i);
         lk.x += lk.vx * dt;
         lk.y += lk.vy * dt;
         lk.vy += 860.0F * lk.scale * dt;
         lk.rot += lk.vr * dt;
         lk.life -= dt * 1.20F;
         if (lk.life <= 0.0F) {
            this.brokenLinks.remove(i);
         }
      }
      for (int i = this.dragonEmbers.size() - 1; i >= 0; i--) {
         DragonEmber em = this.dragonEmbers.get(i);
         em.x += em.vx * dt;
         em.y += em.vy * dt;
         em.life -= dt * 1.15F;
         if (em.life <= 0.0F) {
            this.dragonEmbers.remove(i);
         }
      }

      this.mouseGuiX = mouseX;
      this.mouseGuiY = mouseY;
      this.mouseActive = mouseX >= 0.0F && mouseX <= guiW && mouseY >= 0.0F && mouseY <= guiH;

      float nx = Mth.clamp(mouseX / Math.max(1.0F, (float)guiW), 0.0F, 1.0F);
      float ny = Mth.clamp(mouseY / Math.max(1.0F, (float)guiH), 0.0F, 1.0F);
      float targetLightX = (nx - 0.5F) * 1.9F;
      float targetLightY = (0.5F - ny) * 1.6F;
      float targetParaX = (nx - 0.5F) * 1.0F;
      float targetParaY = (ny - 0.5F) * 0.8F;
      float kMouse = Math.min(1.0F, dt * 6.0F);
      this.lightDirX += (targetLightX - this.lightDirX) * kMouse;
      this.lightDirY += (targetLightY - this.lightDirY) * kMouse;
      this.paraX += (targetParaX - this.paraX) * kMouse;
      this.paraY += (targetParaY - this.paraY) * kMouse;
   }

   private static NightfallTooltipLayout.ComputedLayout recomputePinnedDetail(
      NightfallTooltipLayout.ComputedLayout base,
      float detailAnim
   ) {
      if (base.narrow()) {
         return base;
      }
      float scale = base.scale();
      float steleW = base.main().w();
      float steleH = base.main().h();
      float gap = NightfallTooltipLayout.BASE_GAP * scale;
      float padSide = NightfallTooltipLayout.SAFE_SIDE_BASE * scale;
      float smoothT = Mth.clamp(detailAnim, 0.0F, 1.0F);
      float slideOffset = (1.0F - smoothT) * (18.0F * scale);
      float detX = base.detailOnLeft()
         ? (base.main().x() - gap - steleW + slideOffset)
         : (base.main().x() + steleW + gap - slideOffset);
      detX = Mth.clamp(detX, padSide, Math.max(padSide, base.guiW() - padSide - steleW));
      return new NightfallTooltipLayout.ComputedLayout(
         base.guiW(), base.guiH(), false, base.detailOnLeft(), scale,
         base.main(),
         new NightfallTooltipLayout.SteleRect(detX, base.main().y(), steleW, steleH),
         base.anchorAnchorX(), base.anchorAnchorY()
      );
   }
}
