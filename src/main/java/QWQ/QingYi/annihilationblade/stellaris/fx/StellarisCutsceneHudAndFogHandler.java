package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisConfigSnapshot;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
 * Step 9.6：SA 双栖导演过场专属客户端事件监听器（自 {@link StellarisCutsceneController} 拆出）。
 * <p>
 * 负责原版 HUD 退让、2.39:1 宽银幕黑边 ACT I~V 动态精密天文遥测与 ESC 提示绘制，以及入/回场三射线动态地形雾融合。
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
         visAmount * StellarisCutsceneChoreographer.smoothstep(0.01F, 0.12F, snap.totalProgress() + 0.04F),
         0.0F, 1.0F
      );
      int alphaByte = Math.round(textAlpha * 212.0F);
      if (alphaByte < 8) {
         return;
      }

      Component skipHint = Component.translatable("hud.annihilationblade.cutscene.skip_hint");
      int hintW = font.width(skipHint);
      int hintX = sw - hintW - 14;
      int hintY = barGuiH >= 14 ? (sh - barGuiH / 2 - 4) : (sh - 16);
      g.drawString(font, skipHint, hintX, hintY, (alphaByte << 24) | 0xA8DCF8, false);

      if (barGuiH >= 14 && StellarisConfigSnapshot.current().saCastBannerEnabled()) {
         String tele = switch (snap.actPhase()) {
            case REAL_CLOSEUP -> String.format(
               Locale.ROOT, "ACT I  //  STELLARIS MANIFESTATION  |  %s  |  ARMILLARY SYNC 100%%",
               snap.envVariant().tag
            );
            case REAL_ASCENT -> String.format(
               Locale.ROOT, "ACT II  //  CLOUD-BREAK ASCENT  |  %s  |  VACUUM DOMAIN IGNITE",
               snap.envVariant().tag
            );
            case S1_PLANET_IGNITE -> String.format(
               Locale.ROOT, "ACT II  //  ALT %04.0f KM  |  %s  |  SEVEN-STAR PHASE BUBBLE",
               snap.camRadialAltKm(), snap.envVariant().tag
            );
            case S2_GALAXY_WARP -> {
               float b = Mth.clamp(snap.warpBeta(), 0.05F, 0.94F);
               float gamma = (float)(1.0 / Math.sqrt(Math.max(0.05, 1.0 - b * b)));
               yield String.format(
                  Locale.ROOT, "ACT III  //  β %.2fc  γ %.2f  |  INTERGALACTIC ABERRATION LEAP",
                  b, gamma
               );
            }
            case S3_ARMILLARY_SANCTUM -> String.format(
               Locale.ROOT, "ACT IV  //  ARMILLARY SANCTUM  |  LOCK %03.0f%%  |  SINGULARITY TEAR %.2f",
               snap.sanctumLockProg() * 100.0F, snap.sanctumTearProg()
            );
            case S4_BLACKHOLE_DIVE -> {
               float rRs = Math.max(1.5F, snap.bhCamRel().length() / 0.285F);
               yield String.format(
                  Locale.ROOT, "ACT V  //  r %.1f Rs  |  GARGANTUA PHOTON FLYBY & JET DESCENT",
                  rRs
               );
            }
         };
         int teleAlpha = Math.round(textAlpha * 172.0F);
         if (teleAlpha >= 8) {
            int teleY = Math.max(4, barGuiH / 2 - 4);
            g.drawString(font, tele, 14, teleY, (teleAlpha << 24) | 0x7AD8FF, false);
         }
      }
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
