package QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip;

import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 魔龙夜陨 Tooltip 3.0 双碑统一等比缩放、四向镜像停靠与窄屏单碑翻页布局引擎。
 * <p>
 * <ul>
 *   <li>单碑与双碑共用同一 {@code scale} 缩放系数，保证展开副碑时不产生纵横比变形与文字抖动；</li>
 *   <li>顶部显式预留破框魔龙首上探与顶冠安全边距，四向边界执行钳位，防止小屏裁切；</li>
 *   <li>当 {@code guiW < 580} 时自动切入窄屏单碑翻页模式（按 Shift 切换主碑/副碑）。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTooltipLayout {
   public static final float BASE_STELE_W = 272.0F;
   public static final float BASE_STELE_H = 324.0F;
   public static final float BASE_GAP = 16.0F;
   public static final int NARROW_THRESHOLD_W = 580;

   // 安全边距（以 1.0 缩放基准计）：顶部覆盖破框双角 22px + 顶冠与阴影，左右覆盖包角与外影
   public static final float SAFE_TOP_BASE = 25.0F;
   public static final float SAFE_BOT_BASE = 11.0F;
   public static final float SAFE_SIDE_BASE = 13.0F;

   /** 单座石碑在逻辑 GUI 空间中的包围盒。 */
   public record SteleRect(float x, float y, float w, float h) {
      public boolean contains(double px, double py) {
         return px >= this.x && px <= this.x + this.w && py >= this.y && py <= this.y + this.h;
      }

      public boolean containsWithPad(double px, double py, float pad) {
         return px >= this.x - pad && px <= this.x + this.w + pad
            && py >= this.y - pad && py <= this.y + this.h + pad;
      }
   }

   /** 完整一帧的 Tooltip 布局快照。 */
   public record ComputedLayout(
      int guiW,
      int guiH,
      boolean narrow,
      boolean detailOnLeft,
      float scale,
      SteleRect main,
      SteleRect detail,
      float anchorAnchorX,
      float anchorAnchorY
   ) {
      public boolean hitAnyStele(double mx, double my, float detailAlpha, float pad) {
         if (this.main.containsWithPad(mx, my, pad)) {
            return true;
         }
         return detailAlpha > 0.08F && this.detail.containsWithPad(mx, my, pad);
      }

      /** 跨碑 31 度斜光的公共左上基准点（副碑位于左侧时取副碑左缘，保证掠光自左向右连贯扫过双碑）。 */
      public float shimmerOriginX(float detailAlpha) {
         if (!this.narrow && this.detailOnLeft && detailAlpha > 0.05F) {
            return this.detail.x;
         }
         return this.main.x;
      }

      public float shimmerOriginY() {
         return this.main.y;
      }
   }

   private NightfallTooltipLayout() {
   }

   /**
    * 按当前窗口尺寸、光标位置与副碑展开进度求解主/副双碑布局。
    */
   public static ComputedLayout compute(
      int guiW,
      int guiH,
      float mouseX,
      float mouseY,
      float detailAnim
   ) {
      int safeW = Math.max(240, guiW);
      int safeH = Math.max(200, guiH);
      boolean narrow = safeW < NARROW_THRESHOLD_W;

      float totalBaseW = narrow ? BASE_STELE_W : (BASE_STELE_W * 2.0F + BASE_GAP);
      float availW = Math.max(120.0F, safeW - SAFE_SIDE_BASE * 2.0F);
      float availH = Math.max(120.0F, safeH - (SAFE_TOP_BASE + SAFE_BOT_BASE));

      float scaleX = availW / totalBaseW;
      float scaleY = availH / BASE_STELE_H;
      float scale = Mth.clamp(Math.min(scaleX, scaleY), 0.50F, 1.0F);

      float steleW = BASE_STELE_W * scale;
      float steleH = BASE_STELE_H * scale;
      float gap = BASE_GAP * scale;
      float padSide = SAFE_SIDE_BASE * scale;
      float padTop = SAFE_TOP_BASE * scale;
      float padBot = SAFE_BOT_BASE * scale;

      float minY = padTop;
      float maxY = Math.max(minY, safeH - padBot - steleH);
      float steleY = Mth.clamp(mouseY - steleH * 0.44F, minY, maxY);

      if (narrow) {
         // 窄屏优先避开鼠标一侧，实在装不下则水平居中
         float mainX = mouseX + 12.0F;
         if (mainX + steleW > safeW - padSide) {
            mainX = mouseX - 12.0F - steleW;
         }
         float minX = padSide;
         float maxX = Math.max(minX, safeW - padSide - steleW);
         mainX = Mth.clamp(mainX, minX, maxX);
         SteleRect rect = new SteleRect(mainX, steleY, steleW, steleH);
         return new ComputedLayout(safeW, safeH, true, false, scale, rect, rect, mouseX, mouseY);
      }

      // 宽屏四向镜像停靠：优先在光标右侧展开，右侧放不下则翻至左侧
      boolean preferLeft = (mouseX + 14.0F + steleW) > (safeW - padSide);
      float closedMainX = preferLeft ? (mouseX - 14.0F - steleW) : (mouseX + 14.0F);
      float minMainX = padSide;
      float maxMainX = Math.max(minMainX, safeW - padSide - steleW);
      closedMainX = Mth.clamp(closedMainX, minMainX, maxMainX);

      // 决定副碑展开方向：哪一侧净余空间更大（优先右侧），再按双碑总宽平稳滑移让位
      float spaceRight = safeW - padSide - (closedMainX + steleW);
      float spaceLeft = closedMainX - padSide;
      boolean detailOnLeft = spaceRight < (steleW + gap) && spaceLeft > spaceRight;

      float pairW = steleW * 2.0F + gap;
      float openMainX;
      if (detailOnLeft) {
         float leftMin = padSide + steleW + gap;
         float leftMax = Math.max(leftMin, safeW - padSide - steleW);
         openMainX = Mth.clamp(closedMainX, leftMin, leftMax);
      } else {
         float rightMin = padSide;
         float rightMax = Math.max(rightMin, safeW - padSide - pairW);
         openMainX = Mth.clamp(closedMainX, rightMin, rightMax);
      }

      float smoothT = Mth.clamp(detailAnim, 0.0F, 1.0F);
      float mainX = Mth.lerp(smoothT, closedMainX, openMainX);
      float slideOffset = (1.0F - smoothT) * (18.0F * scale);
      float detailX = detailOnLeft
         ? (mainX - gap - steleW + slideOffset)
         : (mainX + steleW + gap - slideOffset);

      // 防止展开瞬间副碑轻微出界
      detailX = Mth.clamp(detailX, padSide, Math.max(padSide, safeW - padSide - steleW));

      SteleRect mainRect = new SteleRect(mainX, steleY, steleW, steleH);
      SteleRect detailRect = new SteleRect(detailX, steleY, steleW, steleH);
      return new ComputedLayout(safeW, safeH, false, detailOnLeft, scale, mainRect, detailRect, mouseX, mouseY);
   }

   /** 居中调试/离屏审片布局。 */
   public static ComputedLayout computeCentered(int guiW, int guiH, float detailAnim, boolean forceNarrow) {
      int safeW = Math.max(240, guiW);
      int safeH = Math.max(200, guiH);
      boolean narrow = forceNarrow || safeW < NARROW_THRESHOLD_W;

      float totalBaseW = narrow ? BASE_STELE_W : (BASE_STELE_W * 2.0F + BASE_GAP);
      float availW = Math.max(120.0F, safeW - SAFE_SIDE_BASE * 2.0F);
      float availH = Math.max(120.0F, safeH - (SAFE_TOP_BASE + SAFE_BOT_BASE));
      float scale = Mth.clamp(Math.min(availW / totalBaseW, availH / BASE_STELE_H), 0.50F, 1.0F);

      float steleW = BASE_STELE_W * scale;
      float steleH = BASE_STELE_H * scale;
      float gap = BASE_GAP * scale;
      float padTop = SAFE_TOP_BASE * scale;
      float padBot = SAFE_BOT_BASE * scale;
      float steleY = padTop + Math.max(0.0F, (safeH - padTop - padBot - steleH) * 0.5F);

      if (narrow) {
         float mainX = (safeW - steleW) * 0.5F;
         SteleRect r = new SteleRect(mainX, steleY, steleW, steleH);
         return new ComputedLayout(safeW, safeH, true, false, scale, r, r, safeW * 0.5F, safeH * 0.5F);
      }

      float closedX = (safeW - steleW) * 0.5F;
      float openX = (safeW - (steleW * 2.0F + gap)) * 0.5F;
      float t = Mth.clamp(detailAnim, 0.0F, 1.0F);
      float mainX = Mth.lerp(t, closedX, openX);
      float detailX = mainX + steleW + gap;
      return new ComputedLayout(
         safeW, safeH, false, false, scale,
         new SteleRect(mainX, steleY, steleW, steleH),
         new SteleRect(detailX, steleY, steleW, steleH),
         safeW * 0.5F, safeH * 0.5F
      );
   }
}
