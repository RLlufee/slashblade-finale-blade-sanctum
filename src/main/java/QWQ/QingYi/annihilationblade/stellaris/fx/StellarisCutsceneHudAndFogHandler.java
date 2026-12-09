package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisConfigSnapshot;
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
 * Step 10.0：SA 终极电影过场动态 3D 反投影战术天文 HUD、四角取景标尺、幕标闪现与地形雾监听器。
 * <p>
 * 借鉴《the-shooting-star-demo》战术天文观测 HUD 美学：
 * <ul>
 *   <li>2.39:1 宽银幕上下纯黑边内嵌 {@code UPLINK // STELLARIS-00}、倒计时 {@code COLLAPSE T-00.00}、对数宇宙尺标与 ESC 跳过提示；</li>
 *   <li>画面内部四角极细取景框线 + 真实 3D 空间反投影目标锁定框（跟随 JWST 星云、M51 螺旋星系、浑天核心、蓝宝石棱镜与卡冈图雅黑洞移动！）；</li>
 *   <li>在 12fps 动漫冲击帧与水墨转场瞬间自动退让画面内 HUD，保证高反差纯作画帧零干扰爆发！</li>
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

      if (!StellarisConfigSnapshot.current().saCastBannerEnabled()) {
         return;
      }

      StellarisCutsceneController.CinemaPost post = snap.cinemaPost() != null
         ? snap.cinemaPost()
         : StellarisCutsceneController.CinemaPost.DEFAULT;
      float impactHide = 1.0F - StellarisCutsceneChoreographer.smoothstep(0.18F, 0.48F, post.impactStrength());

      // 2. 上黑边左/右：UPLINK 战术遥测 + 坍缩倒计时
      if (barGuiH >= 14) {
         int teleAlpha = Math.round(textAlpha * 188.0F);
         int teleY = Math.max(4, barGuiH / 2 - 4);
         String tele = buildTopTelemetry(snap);
         g.drawString(font, tele, 14, teleY, (teleAlpha << 24) | 0x7AD8FF, false);

         float remSec = Math.max(0.0F, (1.0F - snap.totalProgress()) * Math.max(1.0F, snap.totalDurationSec()));
         String clock = String.format(Locale.ROOT, "T+%05.2fs  |  COLLAPSE T-%05.2fs", snap.timeSec(), remSec);
         int clockColor = (snap.sanctumImplosion() > 0.20F || remSec < 2.2F) ? 0xFFD26A : 0x9AD8F5;
         g.drawString(font, clock, sw - font.width(clock) - 14, teleY, (teleAlpha << 24) | clockColor, false);

         // 左下黑边：动态宇宙对数尺标
         String scaleTxt = buildCosmicScaleLabel(snap);
         int botY = sh - barGuiH / 2 - 4;
         g.drawString(font, scaleTxt, 14, botY, (Math.round(textAlpha * 164.0F) << 24) | 0x6EC4EA, false);
      }

      // 3. 2.39:1 有效画幅内部：四角极细光学取景括弧（冲击帧期间自动隐退！）
      float innerAlpha = textAlpha * impactHide * snap.opacity();
      if (innerAlpha > 0.08F && sh - barGuiH * 2 > 80) {
         int topY = barGuiH + 10;
         int botY = sh - barGuiH - 10;
         int leftX = 12;
         int rightX = sw - 12;
         int arm = 12;
         int cLine = (Math.round(innerAlpha * 98.0F) << 24) | 0x74DCFF;
         drawCornerBracket(g, leftX, topY, arm, 1, 1, cLine);
         drawCornerBracket(g, rightX, topY, arm, -1, 1, cLine);
         drawCornerBracket(g, leftX, botY, arm, 1, -1, cLine);
         drawCornerBracket(g, rightX, botY, arm, -1, -1, cLine);

         // 4. 真实 3D 空间反投影目标锁定框（跟随星云、星系、棱镜塔、奇点核心与黑洞丝滑移动！）
         List<StellarisCutsceneController.HudTag> tags = snap.hudTags();
         if (tags != null && !tags.isEmpty()) {
            for (int i = 0; i < tags.size(); i++) {
               StellarisCutsceneController.HudTag tag = tags.get(i);
               float a = innerAlpha * tag.alpha();
               if (a < 0.06F) {
                  continue;
               }
               // OpenGL V=0 在底、V=1 在顶；Minecraft GUI Y=0 在顶、Y=sh 在底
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
               // 中心极细 3px 十字准心
               g.fill(cx - 2, cy, cx + 3, cy + 1, cBox);
               g.fill(cx, cy - 2, cx + 1, cy + 3, cBox);

               // 侧向引出线与微标签（自动避让右侧屏幕边界）
               boolean placeRight = (cx + r + 115) < sw;
               int lx = placeRight ? (cx + r + 5) : (cx - r - 5 - font.width(tag.title()));
               int ly = cy - 8;
               g.fill(placeRight ? (cx + r) : (cx - r - 4), cy, placeRight ? (cx + r + 4) : (cx - r), cy + 1, cBox);
               g.drawString(font, tag.title(), lx, ly, cBox, false);
               int subX = placeRight ? lx : (cx - r - 5 - font.width(tag.subtitle()));
               g.drawString(font, tag.subtitle(), subX, ly + 10, cSub, false);
            }
         }

         // 5. Act III 深空星云/星系特写中文天文科普档案卡（自动避让主角，极细引导线直连 3D 锁定框！）
         if (snap.landmarkDossier() != null) {
            renderLandmarkDossier(g, font, snap.landmarkDossier(), sw, sh, barGuiH, innerAlpha);
         }

         // 6. 切幕瞬间的极简电影标题牌闪现（仅前 0.55s，带 2 帧微震入场感，克制不挡画面！）
         renderActTitleCard(g, font, snap, sw, sh, barGuiH, innerAlpha);
      }
   }

   /**
    * 绘制 Act III 深空星云/星系巡礼的极夜半透光学玻璃中文科普档案卡。
    * <ul>
    *   <li>左/右位置严格与主角星云/星系互补，彻底零遮挡；</li>
    *   <li>结构：眉标站次与真实光年距离 → 星白中文主标题 → 极细分隔线 → 自动换行简体中文科普简注 → 底部驻留进度微线；</li>
    *   <li>外侧由极细 1px 折线直连天体的 3D 实时反投影锚点，兼具天文纪录片质感与战术星图精度。</li>
    * </ul>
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
      // 垂直落于 2.39:1 有效画幅黄金偏下位置，构图稳重透气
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

      // 1. 极夜半透光学玻璃衬底 + 上下极细高光线 + 左侧 2px 强调竖条
      g.fill(cardX, cardY, cardX + cardW, cardY + cardH, bgArgb);
      g.fill(cardX, cardY, cardX + cardW, cardY + 1, borderArgb);
      g.fill(cardX, cardY + cardH - 1, cardX + cardW, cardY + cardH, (Math.round(a * 64.0F) << 24) | accent);
      g.fill(cardX, cardY, cardX + 2, cardY + cardH, accentArgb);
      // 右上/右下极细四角刻度
      drawCornerBracket(g, cardX + cardW - 1, cardY, 6, -1, 1, accentArgb);
      drawCornerBracket(g, cardX + cardW - 1, cardY + cardH - 1, 6, -1, -1, borderArgb);

      // 2. 从卡片内侧引出极细 1px 折线直连天体 3D 实时反投影锚点（空间充裕时显示，防视觉交叉）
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

      // 3. 排版渲染：眉标 → 星白中文主标题 → 细分隔线 → 自动换行简体中文简介 → 底部驻留进度微线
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

      // 底部单站特写驻留进度微条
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
      float localP = -1.0F;
      String mainKey = null;
      String subText = null;
      int accent = 0x7AE8FF;

      if (snap.actPhase() == StellarisCutsceneController.ActPhase.S3_ARMILLARY_SANCTUM && snap.shotId() == 40) {
         localP = Mth.clamp((snap.spaceProgress() - (StellarisCutsceneChoreographer.SPACE_S2_END - 0.004F)) / 0.055F, 0.0F, 1.0F);
         mainKey = "hud.annihilationblade.cutscene.title.sanctum";
         subText = "SECTOR 00 // ARMILLARY SANCTUM";
         accent = 0x7AE8FF;
      } else if (snap.actPhase() == StellarisCutsceneController.ActPhase.S4_BLACKHOLE_DIVE && snap.shotId() == 50) {
         localP = Mth.clamp((snap.spaceProgress() - (StellarisCutsceneChoreographer.SPACE_SANCTUM_END - 0.004F)) / 0.058F, 0.0F, 1.0F);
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

   private static void drawCornerBracket(GuiGraphics g, int x, int y, int len, int dx, int dy, int argb) {
      int x0 = dx > 0 ? x : (x - len);
      int x1 = dx > 0 ? (x + len) : (x + 1);
      g.fill(x0, y, x1, y + 1, argb);
      int y0 = dy > 0 ? y : (y - len);
      int y1 = dy > 0 ? (y + len) : (y + 1);
      g.fill(x, y0, x + 1, y1, argb);
   }

   private static String buildTopTelemetry(StellarisCutsceneController.FrameSnapshot snap) {
      return switch (snap.actPhase()) {
         case REAL_CLOSEUP -> String.format(
            Locale.ROOT, "UPLINK // STELLARIS-00  >  ACT I MANIFESTATION  |  %s",
            snap.envVariant().tag
         );
         case REAL_ASCENT -> String.format(
            Locale.ROOT, "UPLINK // STELLARIS-00  >  ACT II CLOUD-BREAK  |  %s",
            snap.envVariant().tag
         );
         case S1_PLANET_IGNITE -> String.format(
            Locale.ROOT, "UPLINK // STELLARIS-00  >  ORBIT ALT %04.0f KM  |  SEVEN-STAR IGNITION",
            snap.camRadialAltKm()
         );
         case S2_GALAXY_WARP -> {
            StellarisCutsceneController.LandmarkDossier d = snap.landmarkDossier();
            if (d != null && d.alpha() > 0.25F) {
               yield String.format(
                  Locale.ROOT, "UPLINK // STELLARIS-00  >  DEEP-SPACE SURVEY [0%d/0%d]  |  LOCKED: %s",
                  d.index(), d.total(), d.shortCode()
               );
            }
            float b = Mth.clamp(snap.warpBeta(), 0.04F, 0.94F);
            float gamma = (float)(1.0 / Math.sqrt(Math.max(0.05, 1.0 - b * b)));
            yield String.format(
               Locale.ROOT, "UPLINK // STELLARIS-00  >  RELATIVISTIC LEAP  |  v = %.2fc  γ = %.2f",
               b, gamma
            );
         }
         case S3_ARMILLARY_SANCTUM -> String.format(
            Locale.ROOT, "UPLINK // STELLARIS-00  >  ARMILLARY SANCTUM  |  CAM 4%c  |  LOCK %03.0f%%",
            (char)('A' + Math.max(0, Math.min(2, snap.shotId() - 40))),
            snap.sanctumLockProg() * 100.0F
         );
         case S4_BLACKHOLE_DIVE -> {
            float rRs = Math.max(1.5F, snap.bhCamRel().length() / 0.285F);
            yield String.format(
               Locale.ROOT, "UPLINK // STELLARIS-00  >  GARGANTUA  |  CAM 5%c  |  r = %.1f Rs",
               (char)('A' + Math.max(0, Math.min(2, snap.shotId() - 50))),
               rRs
            );
         }
      };
   }

   private static String buildCosmicScaleLabel(StellarisCutsceneController.FrameSnapshot snap) {
      return switch (snap.actPhase()) {
         case REAL_CLOSEUP, REAL_ASCENT -> "SCALE 10^1 M  [LOCAL DOMAIN]";
         case S1_PLANET_IGNITE -> String.format(Locale.ROOT, "SCALE 10^%.1f KM  [PLANETARY ORBIT]",
            Math.max(1.0, Math.log10(Math.max(10.0F, snap.camRadialAltKm()))));
         case S2_GALAXY_WARP -> {
            StellarisCutsceneController.LandmarkDossier d = snap.landmarkDossier();
            if (d != null && d.alpha() > 0.20F) {
               yield d.scaleLabel();
            }
            yield String.format(Locale.ROOT, "SCALE 10^%.1f LY  [INTERGALACTIC TRANSIT]",
               3.8 + 3.8 * Mth.clamp(snap.warpTravelPhase() / 52.0F, 0.0F, 1.0F));
         }
         case S3_ARMILLARY_SANCTUM -> "SCALE 10^5 KM  [MEGASTRUCTURE]";
         case S4_BLACKHOLE_DIVE -> String.format(Locale.ROOT, "SCALE %.2f Rs  [SCHWARZSCHILD METRIC]",
            Math.max(1.5F, snap.bhCamRel().length() / 0.285F));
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
