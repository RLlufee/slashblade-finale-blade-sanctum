package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.cutscene;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.NamedGuiOverlay;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * Step 9.6d (V5)：SA《真空衰变·坍缩》终极电影过场极简观测 HUD、中央深红色真空坍缩高危科普警报与地形雾监听器。
 * <p>
 * <ul>
 *   <li>2.39:1 上下纯黑边硬核天文遥测：覆盖虫洞跨宇宙桥接、异宇宙伪真空失稳、光速真真空泡与 AdS 大挤压动态对数尺标；</li>
 *   <li>Act IV 有效画幅彻底净化（零机械锁定框遮挡），并在 4A 尾段 → 4B 破核前于画幅正中叠加极具压迫感的
 *       <b>深红色真空坍缩高危科普警报</b>（暗猩红激光警戒带 + 居中深红大字 + 简明两行科普解读 + 临界蓄能条）；</li>
 *   <li>保留 Act III 五大实拍深空奇观极夜半透光学玻璃科普档案卡与 Act V 卡冈图雅黑洞视界标尺；</li>
 *   <li>12fps 动漫冲击帧与水墨转场瞬间自动隐退画幅内 HUD，保证高反差纯作画帧零干扰爆发。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class StellarisCutsceneHudAndFogHandler {
   private StellarisCutsceneHudAndFogHandler() {
   }

   @SubscribeEvent(priority = EventPriority.HIGH)
   public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
      if (!StellarisCutsceneController.INSTANCE.shouldSuppressHud()) {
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
         || id.equals(VanillaGuiOverlay.SPYGLASS.id())
         || id.equals(VanillaGuiOverlay.HELMET.id())
         || id.equals(VanillaGuiOverlay.FROSTBITE.id())
         || id.equals(VanillaGuiOverlay.PORTAL.id())) {
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onRenderGuiPost(RenderGuiEvent.Post event) {
      StellarisCutsceneController.FrameSnapshot snap = StellarisCutsceneController.INSTANCE.latestSnapshot();
      if (snap == null || !snap.active()) {
         return;
      }
      float visAmount = Math.max(snap.opacity(), snap.letterboxAmount());
      if (visAmount <= 0.12F) {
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

      int barGuiH = StellarisCutsceneController.computeLetterboxPixelHeight(sw, sh, snap.letterboxAmount());
      float textAlpha = Mth.clamp(
         visAmount * StellarisCutsceneChoreographer.smoothstep(0.01F, 0.10F, snap.totalProgress() + 0.04F),
         0.0F, 1.0F
      );
      int alphaByte = Math.round(textAlpha * 218.0F);
      if (alphaByte < 8) {
         return;
      }

      // 1. 右下黑边：ESC 跳过提示
      Component skipHint = Component.translatable("hud.annihilationblade.cutscene.skip_hint");
      int hintW = font.width(skipHint);
      int hintX = sw - hintW - 14;
      int hintY = barGuiH >= 14 ? (sh - barGuiH / 2 - 4) : (sh - 16);
      g.drawString(font, skipHint, hintX, hintY, (alphaByte << 24) | 0xA8DCF8, false);

      if (!EngineConfigSnapshot.current().saCastBannerEnabled()) {
         return;
      }

      StellarisCutsceneController.CinemaPost post = snap.cinemaPost() != null
         ? snap.cinemaPost()
         : StellarisCutsceneController.CinemaPost.DEFAULT;
      float impactHide = 1.0F - StellarisCutsceneChoreographer.smoothstep(0.18F, 0.48F, post.impactStrength());
      float warnAlpha = (snap.actPhase() == StellarisCutsceneController.ActPhase.S3_ARMILLARY_SANCTUM)
         ? Mth.clamp(snap.vacuumWarningAlpha(), 0.0F, 1.0F)
         : 0.0F;
      float warnPulse = 0.5F + 0.5F * Mth.sin(snap.timeSec() * 14.0F);

      // 2. 上/下黑边精密硬核天文遥测（深红警报期上黑边联动暗猩红呼吸警戒色 + 100% 全缩放防撞字保护！）
      if (barGuiH >= 14) {
         int teleAlpha = Math.round(textAlpha * (188.0F + 42.0F * warnAlpha));
         int teleY = Math.max(4, barGuiH / 2 - 4);

         float remSec = Math.max(0.0F, (1.0F - snap.totalProgress()) * Math.max(1.0F, snap.totalDurationSec()));
         String clock = String.format(Locale.ROOT, "T+%05.2fs  |  COLLAPSE T-%05.2fs", snap.timeSec(), remSec);
         int clockW = font.width(clock);
         int clockRgb = warnAlpha > 0.15F
            ? lerpRgb(0x9AD8F5, 0xE83B48, warnAlpha)
            : ((snap.sanctumImplosion() > 0.20F || remSec < 2.2F) ? 0xFFD26A : 0x9AD8F5);
         g.drawString(font, clock, sw - clockW - 14, teleY, (teleAlpha << 24) | clockRgb, false);

         int maxTopLeftW = Math.max(60, sw - 28 - clockW - 14);
         String tele = fitTelemetryWidth(font, buildTopTelemetry(snap, warnAlpha, false), buildTopTelemetry(snap, warnAlpha, true), maxTopLeftW);
         int teleRgb = warnAlpha > 0.15F
            ? lerpRgb(0x7AD8FF, lerpRgb(0xC92A36, 0xF03E4A, warnPulse), warnAlpha)
            : 0x7AD8FF;
         g.drawString(font, tele, 14, teleY, (teleAlpha << 24) | teleRgb, false);

         // 左下黑边：动态宇宙学对数尺标（自动避让右侧 ESC 提示，严防 3x/4x 缩放撞字！）
         int maxBotLeftW = Math.max(60, sw - 28 - hintW - 14);
         String scaleTxt = fitTelemetryWidth(font, buildCosmicScaleLabel(snap, false), buildCosmicScaleLabel(snap, true), maxBotLeftW);
         int botY = sh - barGuiH / 2 - 4;
         int scaleRgb = warnAlpha > 0.15F ? lerpRgb(0x6EC4EA, 0xC83C46, warnAlpha) : 0x6EC4EA;
         g.drawString(font, scaleTxt, 14, botY, (Math.round(textAlpha * 170.0F) << 24) | scaleRgb, false);
      }

      // 3. 2.39:1 有效画幅内部：四角极细光学取景括弧（深红警报期自动转暗猩红脉动，冲击帧期隐退！）
      float innerAlpha = textAlpha * impactHide * snap.opacity();
      if (innerAlpha > 0.08F && sh - barGuiH * 2 > 70) {
         int topY = barGuiH + 10;
         int botY = sh - barGuiH - 10;
         int leftX = 12;
         int rightX = sw - 12;
         int arm = 12;
         int bracketRgb = warnAlpha > 0.05F
            ? lerpRgb(0x74DCFF, lerpRgb(0xB81D28, 0xE52B38, warnPulse), warnAlpha)
            : 0x74DCFF;
         int bracketAlpha = Math.round(innerAlpha * (98.0F + 78.0F * warnAlpha));
         int cLine = (bracketAlpha << 24) | bracketRgb;
         drawCornerBracket(g, leftX, topY, arm, 1, 1, cLine);
         drawCornerBracket(g, rightX, topY, arm, -1, 1, cLine);
         drawCornerBracket(g, leftX, botY, arm, 1, -1, cLine);
         drawCornerBracket(g, rightX, botY, arm, -1, -1, cLine);

         // 4. 真实 3D 空间反投影目标锁定框（仅 Act III 五大奇观与 Act V 黑洞，Act IV 彻底清净零遮挡！）
         List<StellarisCutsceneController.HudTag> tags = snap.hudTags();
         if (tags != null && !tags.isEmpty()) {
            for (int i = 0; i < tags.size(); i++) {
               StellarisCutsceneController.HudTag tag = tags.get(i);
               float a = innerAlpha * tag.alpha();
               if (a < 0.06F) {
                  continue;
               }
               int cx = Math.round(tag.screenU() * sw);
               int cy = Math.round((1.0F - tag.screenV()) * sh);
               if (cy < barGuiH + 18 || cy > sh - barGuiH - 18) {
                  continue;
               }
               int r = Math.max(10, Math.round(tag.boxRadiusPx()));
               int cBox = (Math.round(a * (tag.locked() ? 196.0F : 138.0F)) << 24) | (tag.accentRgb() & 0xFFFFFF);
               int cSub = (Math.round(a * 165.0F) << 24) | 0xCBEFFF;
               int bArm = Math.max(4, r / 3);
               drawCornerBracket(g, cx - r, cy - r, bArm, 1, 1, cBox);
               drawCornerBracket(g, cx + r, cy - r, bArm, -1, 1, cBox);
               drawCornerBracket(g, cx - r, cy + r, bArm, 1, -1, cBox);
               drawCornerBracket(g, cx + r, cy + r, bArm, -1, -1, cBox);
               g.fill(cx - 2, cy, cx + 3, cy + 1, cBox);
               g.fill(cx, cy - 2, cx + 1, cy + 3, cBox);

               boolean placeRight = (cx + r + 115) < sw;
               int lx = placeRight ? (cx + r + 5) : (cx - r - 5 - font.width(tag.title()));
               int ly = cy - 8;
               g.fill(placeRight ? (cx + r) : (cx - r - 4), cy, placeRight ? (cx + r + 4) : (cx - r), cy + 1, cBox);
               g.drawString(font, tag.title(), lx, ly, cBox, false);
               int subX = placeRight ? lx : (cx - r - 5 - font.width(tag.subtitle()));
               g.drawString(font, tag.subtitle(), subX, ly + 10, cSub, false);
            }
         }

         // 5. Act III 深空星云/星系特写中文天文科普档案卡
         if (snap.landmarkDossier() != null) {
            renderLandmarkDossier(g, font, snap.landmarkDossier(), sw, sh, barGuiH, innerAlpha);
         }

         // 6. Act IV 4A 尾段 → 4B 破核前：中央「深红色真空坍缩高危科普警报」（唯一画幅中央硬核科普告警！）
         if (warnAlpha > 0.02F) {
            renderVacuumCollapseWarning(g, font, snap, sw, sh, barGuiH, innerAlpha * warnAlpha, warnPulse);
         }

         // 7. 切幕瞬间的极简电影标题牌闪现（仅在非深红警报期触发，零叠字！）
         if (warnAlpha < 0.15F) {
            renderActTitleCard(g, font, snap, sw, sh, barGuiH, innerAlpha * (1.0F - warnAlpha * 5.0F));
         }
      }
   }

   /**
    * Step V5 核心视觉组件：真空坍缩前于 2.39:1 有效画幅正中渲染「深红色高危宇宙学警报」。
    * <p>
    * 美学与可读性规范：
    * <ul>
    *   <li>绝不做笨重实心红盒子，改用 24 段左右羽化渐隐的极夜暗黑猩红半透激光警戒带（隐约透出后方漆黑量子暗孔与星海）；</li>
    *   <li>上下 1px 暗猩红主线（{@code #B81D28}）由画面正中向两侧高速展开 + 端头深红亮刻 + 四角警戒括弧 + 呼吸告警信号灯；</li>
    *   <li>醒目居中深红主标题（高分辨率下自动 {@code 1.45×} 放大，4x 缩放自动降级防越界）+ 清晰两行科普副文，让任何玩家一秒看懂真空坍缩；</li>
    *   <li>底边附带随 {@code nucleationProg} 由中心向两端蓄满的暗猩红临界进度条，撞满瞬间警报干脆撤离，紧接破核日食钻戒炸裂！</li>
    * </ul>
    */
   private static void renderVacuumCollapseWarning(
      GuiGraphics g,
      Font font,
      StellarisCutsceneController.FrameSnapshot snap,
      int sw,
      int sh,
      int barGuiH,
      float alpha,
      float pulse
   ) {
      float a = Mth.clamp(alpha, 0.0F, 1.0F);
      if (a < 0.03F) {
         return;
      }
      int activeTop = barGuiH + 8;
      int activeBot = sh - barGuiH - 8;
      int activeH = activeBot - activeTop;
      if (activeH < 56) {
         return;
      }

      // 横向中心展开曲线（入场前段高速拉开激光警戒带，极具观测终端紧急告警感）
      float wipe = 1.0F - (1.0F - a) * (1.0F - a) * (1.0F - a);
      int maxPanelW = Mth.clamp(Math.round(sw * 0.72F), 220, 440);
      int panelW = Math.max(60, Math.round(maxPanelW * (0.28F + 0.72F * wipe)));
      int cx = sw / 2;
      int cy = activeTop + activeH / 2;

      Component kickerComp = Component.translatable("hud.annihilationblade.cutscene.warning.kicker");
      Component titleComp = Component.translatable("hud.annihilationblade.cutscene.warning.title");
      Component bodyComp = Component.translatable("hud.annihilationblade.cutscene.warning.body");
      Component metricComp = Component.translatable("hud.annihilationblade.cutscene.warning.metric");

      // 主标题自适应字号倍率：默认 1.45x 极具视觉冲击力；遇小窗口/高 GUI 缩放自动收敛确保单行居中零截断！
      int rawTitleW = Math.max(1, font.width(titleComp));
      float titleScale = 1.45F;
      float maxAllowedTitleW = Math.max(120.0F, (maxPanelW - 36.0F));
      if (rawTitleW * titleScale > maxAllowedTitleW) {
         titleScale = Mth.clamp(maxAllowedTitleW / rawTitleW, 1.0F, 1.45F);
      }
      if (activeH < 96) {
         titleScale = Math.min(titleScale, 1.15F);
      }
      int titleVisualH = Math.round(9.0F * titleScale);

      int bodyMaxW = Math.max(150, maxPanelW - 44);
      List<String> balancedBody = splitBalancedLines(font, bodyComp.getString(), bodyMaxW, activeH < 92 ? 1 : 2);
      int bodyLineCount = balancedBody.size();
      boolean showMetric = activeH >= 104;

      int padTop = activeH < 92 ? 6 : 10;
      int padBot = activeH < 92 ? 7 : 11;
      int panelH = padTop
         + 11                    // 顶眉标
         + 4
         + titleVisualH          // 深红大字主标题
         + 7                     // 渐变深红分隔丝线
         + bodyLineCount * 11    // 居中语义平衡科普副文
         + (showMetric ? 14 : 5) // 底部物理指标 + 临界蓄能条
         + padBot;
      panelH = Math.min(panelH, activeH - 8);

      int x0 = cx - panelW / 2;
      int x1 = cx + panelW / 2;
      int y0 = cy - panelH / 2;
      int y1 = y0 + panelH;

      // 入场微弱高频电磁微震（仅在 alpha 未满时 1px 级别抖动，稳驻后绝对锐利静止易读）
      int jitterX = (a < 0.85F && snap.nucleationProg() < 0.45F)
         ? (int)Math.round(Mth.sin(snap.timeSec() * 110.0F) * (1.0F - a) * 2.0F)
         : 0;

      // 1. 高密 2px 丝滑羽化极夜黑曜猩红绒底（专为 Step 9.6e 斯皮策赤红星海强化高反差，文字刀锋清晰！）
      int fadeW = Math.max(24, Math.round(panelW * 0.24F));
      int coreX0 = x0 + fadeW;
      int coreX1 = x1 - fadeW;
      int coreBgA = Math.round(a * 212.0F);
      int coreLineA = Math.round(a * (204.0F + 48.0F * pulse));
      int lineRgb = lerpRgb(0xB41924, 0xFF3342, pulse);
      if (coreX1 > coreX0) {
         if (coreBgA > 2) {
            g.fill(coreX0, y0, coreX1, y1, (coreBgA << 24) | 0x070205);
         }
         if (coreLineA > 4) {
            int coreLineArgb = (coreLineA << 24) | lineRgb;
            g.fill(coreX0, y0, coreX1, y0 + 1, coreLineArgb);
            g.fill(coreX0, y1 - 1, coreX1, y1, coreLineArgb);
         }
      }
      int step = 2;
      for (int dx = 0; dx < fadeW; dx += step) {
         int wSeg = Math.min(step, fadeW - dx);
         float t = (dx + wSeg * 0.5F) / Math.max(1.0F, (float)fadeW);
         float bgFade = t * t * (3.0F - 2.0F * t);
         float lnFade = StellarisCutsceneChoreographer.smoothstep(0.0F, 0.72F, t);
         int bgA = Math.round(coreBgA * bgFade);
         int lnA = Math.round(coreLineA * lnFade);
         if (bgA > 2) {
            int argb = (bgA << 24) | 0x070205;
            g.fill(x0 + dx, y0, x0 + dx + wSeg, y1, argb);
            g.fill(x1 - dx - wSeg, y0, x1 - dx, y1, argb);
         }
         if (lnA > 4) {
            int argb = (lnA << 24) | lineRgb;
            g.fill(x0 + dx, y0, x0 + dx + wSeg, y0 + 1, argb);
            g.fill(x0 + dx, y1 - 1, x0 + dx + wSeg, y1, argb);
            g.fill(x1 - dx - wSeg, y0, x1 - dx, y0 + 1, argb);
            g.fill(x1 - dx - wSeg, y1 - 1, x1 - dx, y1, argb);
         }
      }

      // 2. 上下边缘微弱暗红内光晕（2px 柔辉，营造精密投影仪深红告警质感）
      int innerGlowA = Math.round(a * (34.0F + 18.0F * pulse));
      int glowX0 = x0 + panelW / 8;
      int glowX1 = x1 - panelW / 8;
      if (glowX1 > glowX0 && innerGlowA > 2) {
         int glowArgb = (innerGlowA << 24) | 0xB81D28;
         g.fill(glowX0, y0 + 1, glowX1, y0 + 3, glowArgb);
         g.fill(glowX0, y1 - 3, glowX1, y1 - 1, glowArgb);
      }

      // 3. 左右核心区锋利暗红警戒切角括弧 + 中央高精度短标刻度
      int frameHalfW = Math.max(40, Math.round(panelW * 0.41F));
      int fx0 = cx - frameHalfW;
      int fx1 = cx + frameHalfW;
      int cornerRgb = lerpRgb(0xB81D28, 0xEE3542, pulse);
      int cornerArgb = (Math.round(a * 228.0F) << 24) | cornerRgb;
      drawCornerBracket(g, fx0, y0, 9, 1, 1, cornerArgb);
      drawCornerBracket(g, fx1, y0, 9, -1, 1, cornerArgb);
      drawCornerBracket(g, fx0, y1 - 1, 9, 1, -1, cornerArgb);
      drawCornerBracket(g, fx1, y1 - 1, 9, -1, -1, cornerArgb);
      // 上下居中冷白芯高反差锚条（在血红星海上如激光标尺般锐利醒目！）
      int notchHalf = Math.min(28, panelW / 9);
      g.fill(cx - notchHalf, y0, cx + notchHalf, y0 + 1, (Math.round(a * 248.0F) << 24) | 0xFFE6EA);
      g.fill(cx - notchHalf, y1 - 1, cx + notchHalf, y1, (Math.round(a * 248.0F) << 24) | 0xFFE6EA);

      // 当横向展开超过 45% 后淡入核心深红文字，确保入场干脆利落绝不挤字
      float textVis = StellarisCutsceneChoreographer.smoothstep(0.28F, 0.72F, a);
      if (textVis <= 0.04F) {
         return;
      }

      int curY = y0 + padTop;

      // 4. 第一行：顶眉标 + 两侧实时闪烁暗猩红告警微灯（0 缺字风险，纯几何微灯！）
      int kickerW = font.width(kickerComp);
      int kickerX = cx - kickerW / 2 + jitterX;
      int kickerRgb = lerpRgb(0xC62C37, 0xEB424E, pulse);
      int kickerArgb = (Math.round(textVis * 222.0F) << 24) | kickerRgb;
      g.drawString(font, kickerComp, kickerX, curY, kickerArgb, false);

      int lampAlpha = Math.round(textVis * (90.0F + 160.0F * pulse));
      int lampArgb = (lampAlpha << 24) | 0xFF3342;
      g.fill(kickerX - 8, curY + 2, kickerX - 5, curY + 5, lampArgb);
      g.fill(kickerX + kickerW + 5, curY + 2, kickerX + kickerW + 8, curY + 5, lampArgb);
      curY += 12;

      // 5. 第二行：居中深红色大号震撼主标题（双层深黑红投影 + 醒目深红主体 #E82634！）
      PoseStack pose = g.pose();
      pose.pushPose();
      pose.translate(cx + jitterX, curY, 0.0F);
      pose.scale(titleScale, titleScale, 1.0F);
      float halfTitle = rawTitleW * 0.5F;
      int shadowArgb = (Math.round(textVis * 226.0F) << 24) | 0x1E0104;
      int titleRgb = lerpRgb(0xE62432, 0xFF3A48, pulse * 0.65F);
      int titleArgb = (Math.round(textVis * 255.0F) << 24) | titleRgb;
      // 锐利 1px 深黑红暗托影，确保哪怕背后正好压过炽亮黄金星河也 100% 刀锋清晰！
      g.drawString(font, titleComp, Math.round(-halfTitle) + 1, 1, shadowArgb, false);
      g.drawString(font, titleComp, Math.round(-halfTitle), 0, titleArgb, false);
      pose.popPose();
      curY += titleVisualH + 4;

      // 6. 极细暗猩红中心渐变分隔丝线
      int sepHalf = Math.min(bodyMaxW / 2, Math.max(40, Math.round(panelW * 0.34F)));
      g.fill(cx - sepHalf, curY, cx + sepHalf, curY + 1, (Math.round(textVis * 118.0F) << 24) | 0xB81D28);
      g.fill(cx - sepHalf / 3, curY, cx + sepHalf / 3, curY + 1, (Math.round(textVis * 188.0F) << 24) | 0xE52B38);
      curY += 5;

      // 7. 第三行：居中语义均衡科普副文（暖象牙粉白 #F5E2E5 高可读性，永不劈断词组、每行严格居中！）
      int bodyArgb = (Math.round(textVis * 242.0F) << 24) | 0xF5E2E5;
      for (int i = 0; i < bodyLineCount; i++) {
         String line = balancedBody.get(i);
         int lw = font.width(line);
         g.drawString(font, line, cx - lw / 2, curY, bodyArgb, true);
         curY += 11;
      }

      // 8. 底部希格斯势垒失稳指标 + 由中心向两端蓄满的暗猩红破核临界进度微条！
      if (showMetric) {
         curY += 2;
         int mw = font.width(metricComp);
         int metricArgb = (Math.round(textVis * 182.0F) << 24) | 0xC97A82;
         g.drawString(font, metricComp, cx - mw / 2, curY, metricArgb, false);
      }

      int barHalfMax = Math.max(48, Math.round(frameHalfW * 0.84F));
      int barY = y1 - 5;
      g.fill(cx - barHalfMax, barY, cx + barHalfMax, barY + 1, (Math.round(textVis * 68.0F) << 24) | 0xB81D28);
      // 进度条精准跟踪量子成核进度（0.08..0.388 → 0..100% 撞满瞬间破核炸裂！）
      float critProg = Mth.clamp(snap.nucleationProg(), 0.08F, 1.0F);
      int fillHalf = Math.max(4, Math.round(barHalfMax * critProg));
      int fillArgb = (Math.round(textVis * 235.0F) << 24) | lerpRgb(0xC41E2B, 0xFF3A48, critProg * 0.65F + pulse * 0.35F);
      g.fill(cx - fillHalf, barY, cx + fillHalf, barY + 2, fillArgb);
   }

   /**
    * 绘制 Act III 深空星云/星系巡礼的极夜半透光学玻璃中文科普档案卡。
    */
   private static void renderLandmarkDossier(
      GuiGraphics g,
      Font font,
      StellarisCutsceneController.LandmarkDossier d,
      int sw,
      int sh,
      int barGuiH,
      float baseAlpha
   ) {
      float a = Mth.clamp(baseAlpha * d.alpha(), 0.0F, 1.0F);
      if (a < 0.05F) {
         return;
      }
      int cardW = Mth.clamp(Math.round(sw * 0.34F), 162, 248);
      int padX = 11;
      int padY = 9;
      int textMaxW = cardW - padX * 2 - 4;

      String idxTag = String.format(Locale.ROOT, "[ 0%d / 0%d ]  ", d.index(), d.total());
      Component metaComp = Component.literal(idxTag).append(Component.translatable(d.metaKey()));
      Component nameComp = Component.translatable(d.nameKey());
      Component descComp = Component.translatable(d.descKey());

      List<FormattedCharSequence> metaLines = font.split(metaComp, textMaxW);
      List<FormattedCharSequence> descLines = font.split(descComp, textMaxW);

      int lineH = 10;
      int cardH = padY + metaLines.size() * 9 + 4 + 12 + 6 + descLines.size() * lineH + 9;
      int activeTop = barGuiH + 14;
      int activeBot = sh - barGuiH - 14;
      if (activeBot - activeTop < cardH + 6) {
         return;
      }

      float slideEase = 1.0F - (1.0F - Mth.clamp(d.alpha(), 0.0F, 1.0F)) * (1.0F - Mth.clamp(d.alpha(), 0.0F, 1.0F));
      int slideOffset = Math.round((1.0F - slideEase) * 16.0F);
      int cardX = d.placeRight()
         ? (sw - cardW - 18 + slideOffset)
         : (18 - slideOffset);
      int cardY = Mth.clamp(
         activeTop + Math.round((activeBot - activeTop - cardH) * 0.62F),
         activeTop, activeBot - cardH
      );

      int accent = d.accentRgb() & 0xFFFFFF;
      int bgAlpha = Math.round(a * 162.0F);
      int borderAlpha = Math.round(a * 128.0F);
      int accentAlpha = Math.round(a * 228.0F);
      int titleAlpha = Math.round(a * 244.0F);
      int bodyAlpha = Math.round(a * 224.0F);

      int bgArgb = (bgAlpha << 24) | 0x040A16;
      int borderArgb = (borderAlpha << 24) | accent;
      int accentArgb = (accentAlpha << 24) | accent;
      int sepArgb = (Math.round(a * 96.0F) << 24) | accent;

      g.fill(cardX, cardY, cardX + cardW, cardY + cardH, bgArgb);
      g.fill(cardX, cardY, cardX + cardW, cardY + 1, borderArgb);
      g.fill(cardX, cardY + cardH - 1, cardX + cardW, cardY + cardH, (Math.round(a * 64.0F) << 24) | accent);
      g.fill(cardX, cardY, cardX + 2, cardY + cardH, accentArgb);
      drawCornerBracket(g, cardX + cardW - 1, cardY, 6, -1, 1, accentArgb);
      drawCornerBracket(g, cardX + cardW - 1, cardY + cardH - 1, 6, -1, -1, borderArgb);

      int anchorPxX = Math.round(d.anchorScreenU() * sw);
      int anchorPxY = Math.round((1.0F - d.anchorScreenV()) * sh);
      int lineArgb = (Math.round(a * 92.0F) << 24) | accent;
      int joinY = cardY + 14;
      if (d.placeRight() && anchorPxX < cardX - 24) {
         int elbowX = Math.max(anchorPxX + 24, cardX - 18);
         g.fill(elbowX, joinY, cardX, joinY + 1, lineArgb);
         int y0 = Math.min(joinY, anchorPxY);
         int y1 = Math.max(joinY, anchorPxY);
         g.fill(elbowX, y0, elbowX + 1, y1 + 1, lineArgb);
         g.fill(anchorPxX + 18, anchorPxY, elbowX + 1, anchorPxY + 1, lineArgb);
      } else if (!d.placeRight() && anchorPxX > cardX + cardW + 24) {
         int elbowX = Math.min(anchorPxX - 24, cardX + cardW + 18);
         g.fill(cardX + cardW, joinY, elbowX + 1, joinY + 1, lineArgb);
         int y0 = Math.min(joinY, anchorPxY);
         int y1 = Math.max(joinY, anchorPxY);
         g.fill(elbowX, y0, elbowX + 1, y1 + 1, lineArgb);
         g.fill(elbowX, anchorPxY, anchorPxX - 18, anchorPxY + 1, lineArgb);
      }

      int tx = cardX + padX + 2;
      int curY = cardY + padY;

      for (FormattedCharSequence line : metaLines) {
         g.drawString(font, line, tx, curY, accentArgb, false);
         curY += 9;
      }
      curY += 3;

      g.drawString(font, nameComp, tx, curY, (titleAlpha << 24) | 0xF6FBFF, true);
      curY += 12;

      g.fill(tx, curY, cardX + cardW - padX, curY + 1, sepArgb);
      curY += 5;

      for (FormattedCharSequence line : descLines) {
         g.drawString(font, line, tx, curY, (bodyAlpha << 24) | 0xD6EEFF, false);
         curY += lineH;
      }

      int barX0 = tx;
      int barW = cardW - padX * 2 - 2;
      int barY = cardY + cardH - 5;
      g.fill(barX0, barY, barX0 + barW, barY + 1, (Math.round(a * 48.0F) << 24) | 0xFFFFFF);
      int fillW = Math.max(1, Math.round(barW * Mth.clamp(d.localProgress(), 0.0F, 1.0F)));
      g.fill(barX0, barY, barX0 + fillW, barY + 1, accentArgb);
   }

   private static void renderActTitleCard(
      GuiGraphics g,
      Font font,
      StellarisCutsceneController.FrameSnapshot snap,
      int sw,
      int sh,
      int barGuiH,
      float baseAlpha
   ) {
      if (baseAlpha <= 0.04F) {
         return;
      }
      float localP = -1.0F;
      String mainKey = null;
      String subText = null;
      int accent = 0xFFCC72;

      if (snap.actPhase() == StellarisCutsceneController.ActPhase.S3_ARMILLARY_SANCTUM && snap.shotId() == 40) {
         float sanLocal = resolveSanctumLocal(snap);
         // 仅在刚穿出虫洞的 4A 初段 [0.00..0.092] 极简快闪，中央深红警报入场前彻底收束零重叠！
         localP = Mth.clamp(sanLocal / 0.092F, 0.0F, 1.0F);
         mainKey = "hud.annihilationblade.cutscene.title.sanctum";
         subText = "UNIVERSE-β // METASTABLE VACUUM";
         accent = 0xFFCC72;
      } else if (snap.actPhase() == StellarisCutsceneController.ActPhase.S4_BLACKHOLE_DIVE && snap.shotId() == 50) {
         float s3Local = (snap.mode() == StellarisCutsceneController.PlayMode.DEBUG_S3_SLOW)
            ? Mth.clamp(snap.spaceProgress(), 0.0F, 1.0F)
            : Mth.clamp((snap.spaceProgress() - (StellarisCutsceneChoreographer.SPACE_SANCTUM_END - 0.0012F))
               / Math.max(1.0F - (StellarisCutsceneChoreographer.SPACE_SANCTUM_END - 0.0012F), 0.01F), 0.0F, 1.0F);
         // 5A 创生爆发期 (0.00..0.30) 保持裸屏震撼，0.30..0.56 威严定格期再浮现标题牌！
         localP = Mth.clamp((s3Local - 0.30F) / 0.26F, 0.0F, 1.0F);
         mainKey = "hud.annihilationblade.cutscene.title.gargantua";
         subText = "SINGULARITY // EVENT HORIZON";
         accent = 0xFFCC72;
      }
      if (mainKey == null || localP <= 0.01F || localP >= 0.99F) {
         return;
      }
      float env = StellarisCutsceneChoreographer.smoothstep(0.0F, 0.14F, localP)
         * (1.0F - StellarisCutsceneChoreographer.smoothstep(0.68F, 1.0F, localP));
      int aByte = Math.round(env * baseAlpha * 230.0F);
      if (aByte < 10) {
         return;
      }
      int jitterX = (localP < 0.12F) ? (int)Math.round(Math.sin(snap.timeSec() * 90.0F) * 2.0) : 0;
      Component titleComp = Component.translatable(mainKey);
      int tx = 22 + jitterX;
      int ty = sh - barGuiH - 36;
      g.fill(tx - 6, ty - 2, tx - 4, ty + 20, (aByte << 24) | accent);
      g.drawString(font, titleComp, tx, ty, (aByte << 24) | 0xF4FAFF, true);
      g.drawString(font, subText, tx, ty + 11, (Math.round(aByte * 0.80F) << 24) | accent, false);
   }

   private static float resolveSanctumLocal(StellarisCutsceneController.FrameSnapshot snap) {
      if (snap.mode() == StellarisCutsceneController.PlayMode.DEBUG_SANCTUM_SLOW) {
         return Mth.clamp(snap.spaceProgress(), 0.0F, 1.0F);
      }
      float start = StellarisCutsceneChoreographer.SPACE_S2_END - 0.004F;
      float span = Math.max(0.01F, StellarisCutsceneChoreographer.SPACE_SANCTUM_END - start);
      return Mth.clamp((snap.spaceProgress() - start) / span, 0.0F, 1.0F);
   }

   private static void drawCornerBracket(GuiGraphics g, int x, int y, int len, int dx, int dy, int argb) {
      int x0 = dx > 0 ? x : (x - len);
      int x1 = dx > 0 ? (x + len) : (x + 1);
      g.fill(x0, y, x1, y + 1, argb);
      int y0 = dy > 0 ? y : (y - len);
      int y1 = dy > 0 ? (y + len) : (y + 1);
      g.fill(x, y0, x + 1, y1, argb);
   }

   private static int lerpRgb(int rgbA, int rgbB, float t) {
      float k = Mth.clamp(t, 0.0F, 1.0F);
      int rA = (rgbA >> 16) & 0xFF, gA = (rgbA >> 8) & 0xFF, bA = rgbA & 0xFF;
      int rB = (rgbB >> 16) & 0xFF, gB = (rgbB >> 8) & 0xFF, bB = rgbB & 0xFF;
      int r = Math.round(Mth.lerp(k, rA, rB));
      int g = Math.round(Mth.lerp(k, gA, gB));
      int b = Math.round(Mth.lerp(k, bA, bB));
      return (r << 16) | (g << 8) | b;
   }

   /**
    * 语义均衡居中折行器：单行放得下则完整一行舒展；若需折两行则优先按靠近中点的中文逗号/顿号或英文逗号/空格断点，
    * 彻底杜绝 3x/4x 高缩放下将“终极奇点”等词组生硬劈成孤字的排版瑕疵。
    */
   private static List<String> splitBalancedLines(Font font, String text, int maxW, int maxLines) {
      if (text == null || text.isEmpty()) {
         return List.of();
      }
      if (maxLines <= 1 || font.width(text) <= maxW) {
         return List.of(font.width(text) <= maxW ? text : font.plainSubstrByWidth(text, maxW));
      }
      int mid = text.length() / 2;
      int bestSplit = -1;
      int bestDist = Integer.MAX_VALUE;
      for (int i = 2; i < text.length() - 2; i++) {
         char ch = text.charAt(i);
         boolean isBreak = (ch == '，' || ch == '、' || ch == ',' || ch == ' ');
         if (isBreak) {
            int splitIdx = (ch == ' ') ? i : (i + 1);
            String left = text.substring(0, splitIdx).trim();
            String right = text.substring(splitIdx).trim();
            if (!left.isEmpty() && !right.isEmpty() && font.width(left) <= maxW && font.width(right) <= maxW) {
               int d = Math.abs(splitIdx - mid);
               if (d < bestDist) {
                  bestDist = d;
                  bestSplit = splitIdx;
               }
            }
         }
      }
      if (bestSplit > 0) {
         return List.of(text.substring(0, bestSplit).trim(), text.substring(bestSplit).trim());
      }
      String first = font.plainSubstrByWidth(text, maxW).trim();
      String rest = text.substring(Math.min(first.length(), text.length())).trim();
      if (rest.isEmpty()) {
         return List.of(first);
      }
      if (font.width(rest) > maxW) {
         rest = font.plainSubstrByWidth(rest, maxW).trim();
      }
      return List.of(first, rest);
   }

   private static String fitTelemetryWidth(Font font, String full, String compact, int maxW) {
      if (font.width(full) <= maxW) {
         return full;
      }
      if (font.width(compact) <= maxW) {
         return compact;
      }
      return font.plainSubstrByWidth(compact, maxW);
   }

   private static String buildTopTelemetry(StellarisCutsceneController.FrameSnapshot snap, float warnAlpha, boolean compact) {
      return switch (snap.actPhase()) {
         case REAL_CLOSEUP -> compact
            ? "STELLARIS-00  >  ACT I"
            : String.format(Locale.ROOT, "UPLINK // STELLARIS-00  >  ACT I MANIFESTATION  |  %s", snap.envVariant().tag);
         case REAL_ASCENT -> compact
            ? "STELLARIS-00  >  ACT II CLOUD-BREAK"
            : String.format(Locale.ROOT, "UPLINK // STELLARIS-00  >  ACT II CLOUD-BREAK  |  %s", snap.envVariant().tag);
         case S1_PLANET_IGNITE -> compact
            ? String.format(Locale.ROOT, "ORBIT %04.0f KM  |  IGNITION", snap.camRadialAltKm())
            : String.format(Locale.ROOT, "UPLINK // STELLARIS-00  >  ORBIT ALT %04.0f KM  |  SEVEN-STAR IGNITION", snap.camRadialAltKm());
         case S2_GALAXY_WARP -> {
            if (snap.wormholeProg() > 0.04F) {
               int pct = Math.round(Mth.clamp(snap.wormholeProg(), 0.0F, 1.0F) * 100.0F);
               yield compact
                  ? String.format(Locale.ROOT, "WORMHOLE TRANSIT  |  THROAT %03d%%", pct)
                  : String.format(Locale.ROOT, "UPLINK // STELLARIS-00  >  WORMHOLE TRANSIT  |  ELLIS THROAT %03d%%  ->  UNIVERSE-β", pct);
            }
            StellarisCutsceneController.LandmarkDossier d = snap.landmarkDossier();
            if (d != null && d.alpha() > 0.25F) {
               yield compact
                  ? String.format(Locale.ROOT, "SURVEY [0%d/0%d]  |  %s", d.index(), d.total(), d.shortCode())
                  : String.format(Locale.ROOT, "UPLINK // STELLARIS-00  >  DEEP-SPACE SURVEY [0%d/0%d]  |  LOCKED: %s", d.index(), d.total(), d.shortCode());
            }
            float b = Mth.clamp(snap.warpBeta(), 0.04F, 0.94F);
            float gamma = (float)(1.0 / Math.sqrt(Math.max(0.05, 1.0 - b * b)));
            yield compact
               ? String.format(Locale.ROOT, "WARP  |  v = %.2fc  γ = %.2f", b, gamma)
               : String.format(Locale.ROOT, "UPLINK // STELLARIS-00  >  RELATIVISTIC LEAP  |  v = %.2fc  γ = %.2f", b, gamma);
         }
         case S3_ARMILLARY_SANCTUM -> {
            int shot = Math.max(0, Math.min(3, snap.shotId() - 40));
            if (warnAlpha > 0.15F || shot == 1) {
               int pct = Math.round(Mth.clamp(snap.nucleationProg(), 0.0F, 1.0F) * 100.0F);
               yield compact
                  ? String.format(Locale.ROOT, "ALERT // HIGGS UNSTABLE  |  %03d%%", pct)
                  : String.format(Locale.ROOT, "ALERT // UNIVERSE-β  >  HIGGS POTENTIAL UNSTABLE  |  TUNNELING %03d%%", pct);
            }
            yield switch (shot) {
               case 0 -> compact
                  ? "UNIVERSE-β  |  CRIMSON SYSTEM"
                  : "UPLINK // STELLARIS-00  >  UNIVERSE-β  |  CRIMSON SYSTEM  |  EXOPLANET & RED STAR";
               case 2 -> {
                  boolean insideVacuum = snap.vacuumBubbleRadius() > snap.sanctumCamRel().length();
                  int pct = Math.round(Mth.clamp(snap.bubbleExpandProg(), 0.0F, 1.0F) * 100.0F);
                  if (insideVacuum) {
                     yield compact
                        ? "METRIC BREACHED  |  INSIDE TRUE VACUUM"
                        : "ALERT // STELLARIS-00  >  METRIC BREACHED  |  INSIDE TRUE VACUUM DOMAIN  |  MATTER DECOHERED";
                  }
                  yield compact
                     ? String.format(Locale.ROOT, "TRUE VACUUM  |  v=1.000c  |  %03d%%", pct)
                     : String.format(Locale.ROOT, "UPLINK // STELLARIS-00  >  TRUE VACUUM FRONT  |  v = 1.000c  |  STELLAR ERASURE %03d%%", pct);
               }
               default -> {
                  float cp = Mth.clamp(snap.bigCrunchProg(), 0.0F, 1.0F);
                  if (cp < 0.18F) {
                     yield compact
                        ? "COSMIC PULLBACK  |  MACRO SCALE"
                        : "UPLINK // STELLARIS-00  >  COSMIC PULLBACK  |  EXITING VACUUM INTERIOR  ->  GALACTIC SCALE";
                  }
                  if (cp >= 0.89F) {
                     yield compact
                        ? "ESCAPE v > c  |  HORIZON LOCK"
                        : "ALERT // STELLARIS-00  >  CRITICAL DENSITY  |  ESCAPE v > c  |  EVENT HORIZON LOCK";
                  }
                  int pct = Math.round(cp * 100.0F);
                  yield compact
                     ? String.format(Locale.ROOT, "AdS BIG CRUNCH  |  IMPLOSION %03d%%", pct)
                     : String.format(Locale.ROOT, "UPLINK // STELLARIS-00  >  AdS BIG CRUNCH  |  UNIVERSE-β GALACTIC IMPLOSION %03d%%", pct);
               }
            };
         }
         case S4_BLACKHOLE_DIVE -> {
            if (snap.shotId() == 50 && snap.bhBirthProg() < 0.72F) {
               int pct = Math.round(Mth.clamp(snap.bhBirthProg(), 0.0F, 1.0F) * 100.0F);
               yield compact
                  ? String.format(Locale.ROOT, "HORIZON GENESIS  |  GW %03d%%", pct)
                  : String.format(Locale.ROOT, "UPLINK // STELLARIS-00  >  SINGULARITY IGNITION  |  RINGDOWN & GW FRONT %03d%%", pct);
            }
            float rRs = Math.max(1.5F, snap.bhCamRel().length() / 0.285F);
            char cam = (char)('A' + Math.max(0, Math.min(2, snap.shotId() - 50)));
            yield compact
               ? String.format(Locale.ROOT, "GARGANTUA CAM 5%c  |  r = %.1f Rs", cam, rRs)
               : String.format(Locale.ROOT, "UPLINK // STELLARIS-00  >  GARGANTUA  |  CAM 5%c  |  r = %.1f Rs", cam, rRs);
         }
      };
   }

   private static String buildCosmicScaleLabel(StellarisCutsceneController.FrameSnapshot snap, boolean compact) {
      return switch (snap.actPhase()) {
         case REAL_CLOSEUP, REAL_ASCENT -> compact ? "SCALE 10^1 M" : "SCALE 10^1 M  [LOCAL DOMAIN]";
         case S1_PLANET_IGNITE -> {
            double p = Math.max(1.0, Math.log10(Math.max(10.0F, snap.camRadialAltKm())));
            yield compact ? String.format(Locale.ROOT, "SCALE 10^%.1f KM", p)
                          : String.format(Locale.ROOT, "SCALE 10^%.1f KM  [PLANETARY ORBIT]", p);
         }
         case S2_GALAXY_WARP -> {
            if (snap.wormholeProg() > 0.04F) {
               yield compact ? "INTER-UNIVERSAL BRIDGE" : "SCALE: INTER-UNIVERSAL BRIDGE  [MORRIS-THORNE METRIC]";
            }
            StellarisCutsceneController.LandmarkDossier d = snap.landmarkDossier();
            if (d != null && d.alpha() > 0.20F) {
               yield d.scaleLabel();
            }
            double ly = 3.8 + 3.8 * Mth.clamp(snap.warpTravelPhase() / 52.0F, 0.0F, 1.0F);
            yield compact ? String.format(Locale.ROOT, "SCALE 10^%.1f LY", ly)
                          : String.format(Locale.ROOT, "SCALE 10^%.1f LY  [INTERGALACTIC TRANSIT]", ly);
         }
         case S3_ARMILLARY_SANCTUM -> {
            int shot = Math.max(0, Math.min(3, snap.shotId() - 40));
            yield switch (shot) {
               case 0 -> compact ? "SCALE 10^8.2 KM [CRIMSON SYS]" : "SCALE 10^8.2 KM  [UNIVERSE-β PLANETARY SYSTEM]";
               case 1 -> compact ? "10^-35 M -> 10^8 KM [BREACH]" : "SCALE 10^-35 M -> 10^8 KM  [FALSE VACUUM BREACH]";
               case 2 -> {
                  boolean insideVacuum = snap.vacuumBubbleRadius() > snap.sanctumCamRel().length();
                  if (insideVacuum) {
                     yield compact ? "TRUE VACUUM [NEW CONSTANTS]" : "DOMAIN: TRUE VACUUM INTERIOR  [NEW PHYSICAL CONSTANTS]";
                  }
                  double km = 6.2 + 2.6 * Mth.clamp(snap.bubbleExpandProg(), 0.0F, 1.0F);
                  yield compact ? String.format(Locale.ROOT, "SCALE 10^%.1f KM [ERASURE]", km)
                                : String.format(Locale.ROOT, "SCALE 10^%.1f KM  [PLANETARY DECOHERENCE FRONT]", km);
               }
               default -> {
                  float cp = Mth.clamp(snap.bigCrunchProg(), 0.0F, 1.0F);
                  if (cp < 0.18F) {
                     double ly = 9.8 * (cp / 0.18F);
                     yield compact ? String.format(Locale.ROOT, "10^%.1f LY [PULLBACK]", ly)
                                   : String.format(Locale.ROOT, "SCALE 10^8 KM -> 10^%.1f LY  [GALACTIC ZOOM-OUT]", ly);
                  }
                  double ly = Math.max(0.0, 9.8 * (1.0 - Mth.clamp((cp - 0.18F) / 0.74F, 0.0F, 1.0F)));
                  yield compact ? String.format(Locale.ROOT, "10^%.1f LY -> 0 [AdS CRUNCH]", ly)
                                : String.format(Locale.ROOT, "SCALE 10^%.1f LY -> 0  [AdS GRAVITATIONAL COLLAPSE]", ly);
               }
            };
         }
         case S4_BLACKHOLE_DIVE -> {
            float r = Math.max(1.5F, snap.bhCamRel().length() / 0.285F);
            yield compact ? String.format(Locale.ROOT, "SCALE %.2f Rs", r)
                          : String.format(Locale.ROOT, "SCALE %.2f Rs  [SCHWARZSCHILD METRIC]", r);
         }
      };
   }

   @SubscribeEvent
   public static void onRenderFog(ViewportEvent.RenderFog event) {
      float fogW = StellarisCutsceneController.INSTANCE.currentFogWeight();
      if (fogW <= 0.01F || event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) {
         return;
      }
      if (event.getCamera().getFluidInCamera() != FogType.NONE) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null) {
         return;
      }
      float loadedRadius = Math.max(48.0F, mc.options.getEffectiveRenderDistance() * 16.0F);
      float yawRad = (float)Math.toRadians(event.getCamera().getYRot());
      float minRaySpan = loadedRadius;
      float[] offsets = new float[]{0.0F, -0.5585F, 0.5585F};
      for (float angOff : offsets) {
         float a = yawRad + angOff;
         float dirFactor = Math.max(Math.abs(Mth.sin(a)), Math.abs(Mth.cos(a)));
         float gridSpan = loadedRadius / Math.max(dirFactor, 0.7071F) * 0.78F;
         if (gridSpan < minRaySpan) {
            minRaySpan = gridSpan;
         }
      }
      float targetFar = Mth.clamp(minRaySpan * 0.84F, 44.0F, Math.max(48.0F, event.getFarPlaneDistance()));
      float blendedFar = Mth.lerp(fogW * 0.82F, event.getFarPlaneDistance(), targetFar);
      float blendedNear = Math.min(event.getNearPlaneDistance(), blendedFar * 0.42F);
      if (blendedFar < event.getFarPlaneDistance() - 0.5F) {
         event.setNearPlaneDistance(blendedNear);
         event.setFarPlaneDistance(blendedFar);
         event.setCanceled(true);
      }
   }

   @SubscribeEvent
   public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
      float fogW = StellarisCutsceneController.INSTANCE.currentFogWeight();
      if (fogW <= 0.01F || event.getCamera().getFluidInCamera() != FogType.NONE) {
         return;
      }
      float tint = fogW * 0.72F;
      event.setRed(Mth.lerp(tint, event.getRed(), 0.022F));
      event.setGreen(Mth.lerp(tint, event.getGreen(), 0.062F));
      event.setBlue(Mth.lerp(tint, event.getBlue(), 0.165F));
   }
}
