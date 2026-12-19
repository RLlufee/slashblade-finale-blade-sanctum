package QWQ.QingYi.annihilationblade.annihilation_blade.render.spatial_fracture;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.NamedGuiOverlay;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * 湮灭之刃 3.0 SA 电影导演过场极简终端 HUD 与 Act III 中央「现实格式化高危告警」横幅（Step T5）。
 * <p>
 * <ul>
 *   <li>过场期 100% 隐藏原版血条/准星/快捷栏/Boss 条，画幅保持绝对纯净；</li>
 *   <li>常规时空遥测与尺标收敛于 2.39:1 上下纯黑边（带高缩放防撞字保护）；</li>
 *   <li>Act II 尾段 → Act III 扫面前（212~242t）于画幅正中渲染 <b>纯黑半透绒底 × 瓷白主字 × 极克制暗猩红警戒线</b>
 *       高危横幅，伴随临界蓄能进度条，在 240t 纯白剃刀降维扫描爆发瞬间干脆撤离！</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class TerminusCutsceneHudHandler {
   private TerminusCutsceneHudHandler() {
   }

   @SubscribeEvent(priority = EventPriority.HIGH)
   public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
      if (!TerminusCutsceneController.INSTANCE.shouldSuppressHud()) {
         return;
      }
      NamedGuiOverlay overlay = event.getOverlay();
      ResourceLocation id = overlay.id();
      if (id.equals(VanillaGuiOverlay.CROSSHAIR.id())
         || id.equals(VanillaGuiOverlay.HOTBAR.id())
         || id.equals(VanillaGuiOverlay.PLAYER_HEALTH.id())
         || id.equals(VanillaGuiOverlay.ARMOR_LEVEL.id())
         || id.equals(VanillaGuiOverlay.FOOD_LEVEL.id())
         || id.equals(VanillaGuiOverlay.AIR_LEVEL.id())
         || id.equals(VanillaGuiOverlay.MOUNT_HEALTH.id())
         || id.equals(VanillaGuiOverlay.JUMP_BAR.id())
         || id.equals(VanillaGuiOverlay.EXPERIENCE_BAR.id())
         || id.equals(VanillaGuiOverlay.ITEM_NAME.id())
         || id.equals(VanillaGuiOverlay.POTION_ICONS.id())
         || id.equals(VanillaGuiOverlay.BOSS_EVENT_PROGRESS.id())
         || id.equals(VanillaGuiOverlay.VIGNETTE.id())
         || id.equals(VanillaGuiOverlay.PORTAL.id())) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onRenderGuiPost(RenderGuiEvent.Post event) {
      TerminusCutsceneController.FrameSnapshot snap = TerminusCutsceneController.INSTANCE.latestSnapshot();
      if (snap == null || !snap.active()) {
         return;
      }
      float vis = Math.max(snap.opacity(), snap.letterboxAmount());
      if (vis <= 0.10F) {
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

      GuiGraphics g = event.getGuiGraphics();
      Font font = mc.font;
      int sw = event.getWindow().getGuiScaledWidth();
      int sh = event.getWindow().getGuiScaledHeight();
      int barH = TerminusCutscenePass.computeLetterboxPixelHeight(sw, sh, snap.letterboxAmount());

      int alphaByte = Math.round(Mth.clamp(vis, 0.0F, 1.0F) * 218.0F);
      if (alphaByte < 8) {
         return;
      }

      // 1. 右下黑边：ESC 跳过提示
      Component skipHint = Component.translatable("hud.annihilationblade.terminus.cutscene.skip_hint");
      int hintW = font.width(skipHint);
      int hintX = sw - hintW - 14;
      int hintY = barH >= 14 ? (sh - barH / 2 - 4) : (sh - 16);
      boolean mono = snap.cinemaPost().anamorphicMonochrome();
      int hintRgb = mono ? 0xE6EEF8 : 0x8CE6FF;
      g.drawString(font, skipHint, hintX, hintY, (alphaByte << 24) | hintRgb, false);

      if (!EngineConfigSnapshot.current().saCastBannerEnabled()) {
         return;
      }

      float alertA = Mth.clamp(snap.alertAlpha(), 0.0F, 1.0F);
      float pulse = 0.5F + 0.5F * Mth.sin(snap.timeSec() * 14.0F);

      // 2. 上下 2.39:1 纯黑边精密终端遥测
      if (barH >= 14) {
         int teleY = Math.max(4, barH / 2 - 4);
         float remSec = Math.max(0.0F, (1.0F - snap.totalProgress()) * snap.totalDurationSec());
         String clock = String.format(Locale.ROOT, "T+%05.2fs  |  RECKONING T-%05.2fs", snap.timeSec(), remSec);
         int clockW = font.width(clock);
         int clockRgb = alertA > 0.12F ? lerpRgb(0xB8DCFF, 0xD82A3B, alertA) : (mono ? 0xF5FAFF : 0xB8DCFF);
         g.drawString(font, clock, sw - clockW - 14, teleY, (alphaByte << 24) | clockRgb, false);

         String leftTele = buildTopTelemetry(snap, sw - 42 - clockW, font);
         int teleRgb = alertA > 0.12F ? lerpRgb(0x32E6FF, lerpRgb(0xB41D2B, 0xE63042, pulse), alertA) : (mono ? 0xF5FAFF : 0x32E6FF);
         g.drawString(font, leftTele, 14, teleY, (alphaByte << 24) | teleRgb, false);

         String botScale = buildBottomTelemetry(snap, sw - 42 - hintW, font);
         int botY = sh - barH / 2 - 4;
         int botRgb = alertA > 0.12F ? lerpRgb(0x88B8E8, 0xC83442, alertA) : (mono ? 0xB8CBE8 : 0x88B8E8);
         g.drawString(font, botScale, 14, botY, (Math.round(vis * 176.0F) << 24) | botRgb, false);
      }

      // 3. 2.39:1 有效画幅内部：四角极细冷银/暗猩红取景括弧（冲击帧期间隐退保纯作画帧）
      float impHide = 1.0F - Mth.clamp(snap.cinemaPost().impactStrength() * 2.5F, 0.0F, 1.0F);
      float innerA = vis * impHide * snap.opacity();
      if (innerA > 0.08F && sh - barH * 2 > 68) {
         int topY = barH + 10;
         int botY = sh - barH - 10;
         int brRgb = alertA > 0.05F ? lerpRgb(0x6CE4FF, lerpRgb(0xA81A28, 0xDC2A3C, pulse), alertA) : (mono ? 0xD8E4F4 : 0x6CE4FF);
         int cLine = (Math.round(innerA * (96.0F + 82.0F * alertA)) << 24) | brRgb;
         drawCornerBracket(g, 12, topY, 12, 1, 1, cLine);
         drawCornerBracket(g, sw - 12, topY, 12, -1, 1, cLine);
         drawCornerBracket(g, 12, botY, 12, 1, -1, cLine);
         drawCornerBracket(g, sw - 12, botY, 12, -1, -1, cLine);

         // 4. Act II 尾段 → Act III 扫面前：中央「现实格式化致命告警」（纯黑绒底 × 瓷白主字 × 极克制暗猩红警戒线）
         if (alertA > 0.02F) {
            renderRealityFormatWarning(g, font, snap, sw, sh, barH, innerA * alertA, pulse);
         }
      }
   }

   private static void renderRealityFormatWarning(
      GuiGraphics g,
      Font font,
      TerminusCutsceneController.FrameSnapshot snap,
      int sw,
      int sh,
      int barH,
      float alpha,
      float pulse
   ) {
      float a = Mth.clamp(alpha, 0.0F, 1.0F);
      if (a < 0.03F) {
         return;
      }
      int activeTop = barH + 8;
      int activeBot = sh - barH - 8;
      int activeH = activeBot - activeTop;
      if (activeH < 56) {
         return;
      }

      float wipe = 1.0F - (1.0F - a) * (1.0F - a) * (1.0F - a);
      int maxPanelW = Mth.clamp(Math.round(sw * 0.72F), 220, 448);
      int panelW = Math.max(64, Math.round(maxPanelW * (0.28F + 0.72F * wipe)));
      int cx = sw / 2;
      int cy = activeTop + activeH / 2;

      Component kicker = Component.translatable("hud.annihilationblade.terminus.sa_alert.kicker");
      Component title = Component.translatable("hud.annihilationblade.terminus.sa_alert.title");
      Component subtitle = Component.translatable("hud.annihilationblade.terminus.sa_alert.subtitle");

      int rawTitleW = Math.max(1, font.width(title));
      float titleScale = 1.40F;
      float maxTitleW = Math.max(120.0F, maxPanelW - 36.0F);
      if (rawTitleW * titleScale > maxTitleW) {
         titleScale = Mth.clamp(maxTitleW / rawTitleW, 1.0F, 1.40F);
      }
      if (activeH < 96) {
         titleScale = Math.min(titleScale, 1.12F);
      }
      int titleH = Math.round(9.0F * titleScale);
      int panelH = Math.min(activeH - 8, 10 + 11 + 5 + titleH + 8 + 12 + 12 + 10);

      int x0 = cx - panelW / 2;
      int x1 = cx + panelW / 2;
      int y0 = cy - panelH / 2;
      int y1 = y0 + panelH;

      // 1. 2px 丝滑羽化纯黑半透绒底 + 上下 1px 极克制暗猩红警戒线 (#C82233)
      int fadeW = Math.max(24, Math.round(panelW * 0.24F));
      int coreX0 = x0 + fadeW;
      int coreX1 = x1 - fadeW;
      int coreBgA = Math.round(a * 218.0F);
      int coreLineA = Math.round(a * (198.0F + 48.0F * pulse));
      int crimsonRgb = lerpRgb(0xA61B2A, 0xDF2B3E, pulse);

      if (coreX1 > coreX0) {
         g.fill(coreX0, y0, coreX1, y1, (coreBgA << 24) | 0x030306);
         g.fill(coreX0, y0, coreX1, y0 + 1, (coreLineA << 24) | crimsonRgb);
         g.fill(coreX0, y1 - 1, coreX1, y1, (coreLineA << 24) | crimsonRgb);
      }
      for (int dx = 0; dx < fadeW; dx += 2) {
         int seg = Math.min(2, fadeW - dx);
         float t = (dx + seg * 0.5F) / Math.max(1.0F, (float)fadeW);
         float bgFade = t * t * (3.0F - 2.0F * t);
         int bgA = Math.round(coreBgA * bgFade);
         int lnA = Math.round(coreLineA * Mth.clamp(t / 0.72F, 0.0F, 1.0F));
         if (bgA > 2) {
            int argb = (bgA << 24) | 0x030306;
            g.fill(x0 + dx, y0, x0 + dx + seg, y1, argb);
            g.fill(x1 - dx - seg, y0, x1 - dx, y1, argb);
         }
         if (lnA > 4) {
            int argb = (lnA << 24) | crimsonRgb;
            g.fill(x0 + dx, y0, x0 + dx + seg, y0 + 1, argb);
            g.fill(x0 + dx, y1 - 1, x0 + dx + seg, y1, argb);
            g.fill(x1 - dx - seg, y0, x1 - dx, y0 + 1, argb);
            g.fill(x1 - dx - seg, y1 - 1, x1 - dx, y1, argb);
         }
      }

      // 2. 四角暗猩红警戒括弧
      int frameHalfW = Math.max(40, Math.round(panelW * 0.42F));
      int cFrame = (coreLineA << 24) | crimsonRgb;
      drawCornerBracket(g, cx - frameHalfW, y0 + 4, 8, 1, 1, cFrame);
      drawCornerBracket(g, cx + frameHalfW, y0 + 4, 8, -1, 1, cFrame);
      drawCornerBracket(g, cx - frameHalfW, y1 - 5, 8, 1, -1, cFrame);
      drawCornerBracket(g, cx + frameHalfW, y1 - 5, 8, -1, -1, cFrame);

      // 3. 眉标（暗猩红） + 居中锐利瓷白主标题 + 苍银副文
      int curY = y0 + 9;
      int textA = Math.round(a * 245.0F);
      int kickW = font.width(kicker);
      g.drawString(font, kicker, cx - kickW / 2, curY, (textA << 24) | lerpRgb(0xC82233, 0xF04456, pulse), false);
      curY += 13;

      PoseStack ps = g.pose();
      ps.pushPose();
      ps.translate(cx, curY, 0.0F);
      ps.scale(titleScale, titleScale, 1.0F);
      g.drawString(font, title, -rawTitleW / 2, 0, (textA << 24) | 0xF5FAFF, false);
      ps.popPose();
      curY += titleH + 6;

      // 细暗红分隔线
      int sepHalf = Math.max(30, Math.round(panelW * 0.30F));
      g.fill(cx - sepHalf, curY, cx + sepHalf, curY + 1, (Math.round(a * 135.0F) << 24) | crimsonRgb);
      curY += 5;

      int subW = font.width(subtitle);
      g.drawString(font, subtitle, cx - subW / 2, curY, (Math.round(a * 218.0F) << 24) | 0xB8CBE8, false);
      curY += 13;

      // 4. 底部由中心向两侧蓄满的暗猩红临界倒计时条（撞满瞬间纯白扫描撕裂横幅！）
      int barFullHalf = Math.max(40, Math.round(panelW * 0.36F));
      int fillHalf = Math.round(barFullHalf * Mth.clamp(snap.alertProgress(), 0.0F, 1.0F));
      g.fill(cx - barFullHalf, curY, cx + barFullHalf, curY + 2, (Math.round(a * 64.0F) << 24) | 0x4A1219);
      if (fillHalf > 0) {
         g.fill(cx - fillHalf, curY, cx + fillHalf, curY + 2, (textA << 24) | crimsonRgb);
      }
   }

   private static String buildTopTelemetry(TerminusCutsceneController.FrameSnapshot snap, int maxW, Font font) {
      String full = switch (snap.actPhase()) {
         case PROLOGUE_CANNON -> "TERMINUS // DUAL CANNON BREACH · TOPOLOGY LOCK";
         case ACT1_MIRROR_CANYON -> "SPATIAL INTEGRITY: 04.2% // FRACTURE CASCADE";
         case ACT2_SHATTERED_CORE -> "CAUSALITY LOCK: ENGAGED // 4D HYPER-CORE";
         case ACT3_BLUEPRINT_FORMAT -> "REALITY FORMAT // REDACTION IN PROGRESS [0x00]";
         case ACT4_CRT_ZERO -> "SINGULARITY ZERO // SIGNAL TERMINATED";
         case ACT5_SUPERNOVA_RETURN -> "SHATTERED NOVA // REALITY REENTRY";
      };
      if (font.width(full) <= maxW) {
         return full;
      }
      return snap.actPhase().tag;
   }

   private static String buildBottomTelemetry(TerminusCutsceneController.FrameSnapshot snap, int maxW, Font font) {
      String full = switch (snap.actPhase()) {
         case ACT3_BLUEPRINT_FORMAT -> "GRID: CAD-16M // CHROMA: 0.000 // [REDACTED]";
         case ACT4_CRT_ZERO -> "ACOUSTIC FLOOR: -INF dB // IAIDO 4-BEAT";
         default -> "METRIC: NON-EUCLIDEAN // RIFT INDEX: 0xAB30";
      };
      if (font.width(full) <= maxW) {
         return full;
      }
      return "RIFT // 0xAB30";
   }

   private static void drawCornerBracket(GuiGraphics g, int x, int y, int arm, int dx, int dy, int argb) {
      int hx0 = dx > 0 ? x : x - arm;
      int hx1 = dx > 0 ? x + arm : x + 1;
      int vy0 = dy > 0 ? y : y - arm;
      int vy1 = dy > 0 ? y + arm : y + 1;
      g.fill(hx0, y, hx1, y + 1, argb);
      g.fill(x, vy0, x + 1, vy1, argb);
   }

   private static int lerpRgb(int a, int b, float t) {
      float k = Mth.clamp(t, 0.0F, 1.0F);
      int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
      int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
      int r = Math.round(Mth.lerp(k, ar, br));
      int g = Math.round(Mth.lerp(k, ag, bg));
      int bl = Math.round(Mth.lerp(k, ab, bb));
      return (r << 16) | (g << 8) | bl;
   }
}
