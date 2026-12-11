package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.cutscene;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * SA「真空衰变·坍缩」极简天文遥测幕标与余韵注脚 HUD（Step 7.5）。
 * <p>
 * <ul>
 *   <li><b>A1 开场幕标（2.5s = 50t）</b>：屏幕上方 16.5% 居中展开 6 段渐细天文标尺线 + 宽字距冷青副标 + 炽星白主标题，
 *       不遮挡准星亦不压住天顶黑洞，192 格内所有玩家同步感知终极剑技降临；</li>
 *   <li><b>L1 余韵注脚（3.0s = 60t）</b>：终幕爆裂后于快捷栏上方悄然浮现极细星图线与余辉冷却遥测注脚，强化悠长余韵；</li>
 *   <li>严格服从 {@code stellaris_sa_cast_banner_enabled} 配置开关、原版 {@code screenEffectScale} 及 F1 隐藏 HUD，并在渲染后彻底还原 GL 渲染态。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class StellarisCastBanner {
   private static final double GLOBAL_VISIBLE_RANGE = 192.0;
   private static final int OPENING_DURATION_TICKS = 50;
   private static final int FOOTNOTE_DURATION_TICKS = 60;

   private static int openingAgeTicks = -1;
   private static int footnoteAgeTicks = -1;

   private StellarisCastBanner() {
   }

   /** 触发 A1 开场天文幕标（仅当配置开启且本地玩家距离施法中心 <= 192 格时生效）。 */
   public static void triggerOpening(Vec3 worldOrigin) {
      if (!canShowFor(worldOrigin)) {
         return;
      }
      openingAgeTicks = 0;
   }

   /** 触发 L1 爆后余韵遥测注脚（仅当配置开启且本地玩家距离爆心 <= 192 格时生效）。 */
   public static void triggerAftermathFootnote(Vec3 worldOrigin) {
      if (!canShowFor(worldOrigin)) {
         return;
      }
      footnoteAgeTicks = 0;
   }

   /** 每客户端 tick 推进幕标时钟（暂停时不推进）。 */
   public static void tick(boolean paused) {
      if (paused) {
         return;
      }
      if (openingAgeTicks >= 0) {
         openingAgeTicks++;
         if (openingAgeTicks > OPENING_DURATION_TICKS) {
            openingAgeTicks = -1;
         }
      }
      if (footnoteAgeTicks >= 0) {
         footnoteAgeTicks++;
         if (footnoteAgeTicks > FOOTNOTE_DURATION_TICKS) {
            footnoteAgeTicks = -1;
         }
      }
   }

   /** 立即清空所有幕标状态（切维度、登出、/stellaris debug clear 调用）。 */
   public static void clear() {
      openingAgeTicks = -1;
      footnoteAgeTicks = -1;
   }

   public static boolean isActive() {
      return openingAgeTicks >= 0 || footnoteAgeTicks >= 0;
   }

   private static boolean canShowFor(Vec3 worldOrigin) {
      if (!EngineConfigSnapshot.current().saCastBannerEnabled()) {
         return false;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null || worldOrigin == null) {
         return false;
      }
      return mc.player.position().distanceToSqr(worldOrigin) <= GLOBAL_VISIBLE_RANGE * GLOBAL_VISIBLE_RANGE;
   }

   @SubscribeEvent
   public static void onRenderGui(RenderGuiOverlayEvent.Post event) {
      if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) {
         return;
      }
      if (!isActive() || !EngineConfigSnapshot.current().saCastBannerEnabled() || StellarisCutsceneController.INSTANCE.shouldSuppressHud()) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.options.hideGui) {
         return;
      }
      float screenScale = (float)Mth.clamp(mc.options.screenEffectScale().get(), 0.0, 1.0);
      if (screenScale <= 0.02F) {
         return;
      }
      float alphaMult = Mth.lerp(screenScale, 0.35F, 1.0F);
      float partialTick = mc.isPaused() ? 0.0F : event.getPartialTick();
      GuiGraphics g = event.getGuiGraphics();
      Font font = mc.font;
      int sw = event.getWindow().getGuiScaledWidth();
      int sh = event.getWindow().getGuiScaledHeight();

      RenderSystem.enableBlend();
      RenderSystem.defaultBlendFunc();
      RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
      try {
         if (openingAgeTicks >= 0) {
            renderOpeningBanner(g, font, sw, sh, openingAgeTicks + partialTick, alphaMult);
         }
         if (footnoteAgeTicks >= 0) {
            renderAftermathFootnote(g, font, sw, sh, footnoteAgeTicks + partialTick, alphaMult);
         }
      } finally {
         RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
         RenderSystem.disableBlend();
      }
   }

   private static void renderOpeningBanner(GuiGraphics g, Font font, int sw, int sh, float age, float alphaMult) {
      if (age < 0.0F || age > OPENING_DURATION_TICKS) {
         return;
      }
      float fadeIn = smoothstep(0.0F, 8.5F, age);
      float fadeOut = 1.0F - smoothstep(37.0F, (float)OPENING_DURATION_TICKS, age);
      float alpha = fadeIn * fadeOut * alphaMult;
      if (alpha <= 0.02F) {
         return;
      }
      float expand = 1.0F - (float)Math.pow(1.0F - smoothstep(0.0F, 11.0F, age), 2.6);
      float driftY = (1.0F - fadeIn) * 4.5F - (1.0F - fadeOut) * 5.0F;

      String title = Component.translatable("banner.annihilationblade.vacuum_collapse.title").getString();
      String subtitle = Component.translatable("banner.annihilationblade.vacuum_collapse.subtitle").getString();

      float titleScale = 1.38F;
      float subScale = 0.72F;
      int titleW = Math.round(font.width(title) * titleScale);
      int subW = Math.round(font.width(subtitle) * subScale);
      int halfRule = Math.max(82, Math.round(Math.max(titleW, subW) * 0.64F + 26.0F));
      int curHalfRule = Math.max(8, Math.round(halfRule * expand));

      int cx = sw / 2;
      int cy = Math.round(sh * 0.165F + driftY);

      // 1. 极淡极夜深蓝水平呼吸衬底带（6 段对称渐隐，无生硬方框感）
      drawHorizontalTaperedBand(g, cx, cy - 11, cy + 16, curHalfRule + 24, 0x040E22, alpha * 0.44F);

      // 2. 上下 6 段渐细天文标尺线（中心切伦科夫冰青 #1DF5FF → 外缘皇家蓝 #1E6BFF）+ 星金微菱点
      drawTaperedRuleLine(g, cx, cy - 11, curHalfRule, alpha * 0.90F);
      drawTaperedRuleLine(g, cx, cy + 15, curHalfRule, alpha * 0.75F);
      if (expand > 0.35F) {
         int goldCol = argb(alpha * 0.85F, 0xF4C86A);
         int tickX = Math.max(12, Math.round(curHalfRule * 0.76F));
         g.fill(cx - tickX - 1, cy - 12, cx - tickX + 1, cy - 9, goldCol);
         g.fill(cx + tickX - 1, cy - 12, cx + tickX + 1, cy - 9, goldCol);
         // 顶中极小菱形星标
         g.fill(cx - 1, cy - 13, cx + 2, cy - 10, argb(alpha * 0.95F, 0xF2FAFF));
      }

      // 3. 顶部宽字距冷青遥测副标
      g.pose().pushPose();
      g.pose().translate(cx, cy - 7.5F, 0.0F);
      g.pose().scale(subScale, subScale, 1.0F);
      int subRawW = font.width(subtitle);
      drawAlphaString(g, font, subtitle, -subRawW / 2, 0, alpha * 0.86F, 0x7CEBFF);
      g.pose().popPose();

      // 4. 炽星白主标题 + 柔和深蓝光晕重影
      g.pose().pushPose();
      g.pose().translate(cx, cy + 1.0F, 0.0F);
      g.pose().scale(titleScale, titleScale, 1.0F);
      int titleRawW = font.width(title);
      int tx = -titleRawW / 2;
      drawAlphaString(g, font, title, tx - 1, 0, alpha * 0.42F, 0x1E6BFF);
      drawAlphaString(g, font, title, tx + 1, 0, alpha * 0.42F, 0x1E6BFF);
      drawAlphaString(g, font, title, tx, 1, alpha * 0.55F, 0x081838);
      drawAlphaString(g, font, title, tx, 0, alpha, 0xF2FAFF);
      g.pose().popPose();
   }

   private static void renderAftermathFootnote(GuiGraphics g, Font font, int sw, int sh, float age, float alphaMult) {
      if (age < 0.0F || age > FOOTNOTE_DURATION_TICKS) {
         return;
      }
      float fadeIn = smoothstep(0.0F, 14.0F, age);
      float fadeOut = 1.0F - smoothstep(42.0F, (float)FOOTNOTE_DURATION_TICKS, age);
      float alpha = fadeIn * fadeOut * alphaMult * 0.88F;
      if (alpha <= 0.02F) {
         return;
      }

      String text = Component.translatable("banner.annihilationblade.vacuum_collapse.aftermath").getString();
      float scale = 0.82F;
      int scaledW = Math.round(font.width(text) * scale);
      int halfRule = Math.max(54, Math.round(scaledW * 0.58F + 14.0F));
      int cx = sw / 2;
      int cy = sh - 56;

      drawTaperedRuleLine(g, cx, cy - 3, halfRule, alpha * 0.62F);

      g.pose().pushPose();
      g.pose().translate(cx, cy, 0.0F);
      g.pose().scale(scale, scale, 1.0F);
      int rawW = font.width(text);
      drawAlphaString(g, font, text, -rawW / 2, 1, alpha * 0.55F, 0x050E24);
      drawAlphaString(g, font, text, -rawW / 2, 0, alpha, 0xB8E6FF);
      g.pose().popPose();
   }

   private static void drawTaperedRuleLine(GuiGraphics g, int cx, int y, int halfLen, float alpha) {
      final int segs = 6;
      for (int s = 0; s < segs; s++) {
         float f0 = s / (float)segs;
         float f1 = (s + 1) / (float)segs;
         float mid = 0.5F * (f0 + f1);
         float segA = alpha * (1.0F - mid * 0.86F);
         if (segA <= 0.015F) {
            continue;
         }
         int rgb = (s <= 1) ? 0x1DF5FF : ((s <= 3) ? 0x2692FF : 0x1E52CC);
         int col = argb(segA, rgb);
         int x0 = Math.round(halfLen * f0);
         int x1 = Math.max(x0 + 1, Math.round(halfLen * f1));
         g.fill(cx + x0, y, cx + x1, y + 1, col);
         g.fill(cx - x1, y, cx - x0, y + 1, col);
      }
   }

   private static void drawHorizontalTaperedBand(GuiGraphics g, int cx, int y0, int y1, int halfW, int rgb, float maxAlpha) {
      final int segs = 6;
      for (int s = 0; s < segs; s++) {
         float f0 = s / (float)segs;
         float f1 = (s + 1) / (float)segs;
         float mid = 0.5F * (f0 + f1);
         float a = maxAlpha * (1.0F - mid * mid);
         if (a <= 0.015F) {
            continue;
         }
         int col = argb(a, rgb);
         int x0 = Math.round(halfW * f0);
         int x1 = Math.max(x0 + 1, Math.round(halfW * f1));
         g.fill(cx + x0, y0, cx + x1, y1, col);
         g.fill(cx - x1, y0, cx - x0, y1, col);
      }
   }

   /** 规避原版 Font.adjustColor 在 alpha < 4 时强行改写为 0xFF 导致的淡入/淡出末帧闪白。 */
   private static void drawAlphaString(GuiGraphics g, Font font, String text, int x, int y, float alpha01, int rgb) {
      int a = Mth.clamp(Math.round(alpha01 * 255.0F), 0, 255);
      if (a < 5) {
         return;
      }
      g.drawString(font, text, x, y, (a << 24) | (rgb & 0x00FFFFFF), false);
   }

   private static int argb(float alpha01, int rgb) {
      int a = Mth.clamp(Math.round(alpha01 * 255.0F), 0, 255);
      return (a << 24) | (rgb & 0x00FFFFFF);
   }

   private static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
