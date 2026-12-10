package QWQ.QingYi.annihilationblade.render.client.core;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisDirectorCamera;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * 本模组唯一的镜头震动出口。
 * <p>
 * 所有震动来源（专属渲染器特效、魔龙夜陨震屏实体等）只负责累加各自的偏转角度，
 * 由这里统一乘以「镜头震动强度」倍率，再把每个轴截断到「镜头震动上限」以内。
 * 这样多个技能同时释放时也不会叠出失控的晃动。
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class FxCameraShake {
   /** 震动来源：把本帧的偏转角度（度）累加到 out = {yaw, pitch, roll}。 */
   @FunctionalInterface
   public interface Source {
      void contribute(float partialTick, float[] out);
   }

   private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();

   static {
      SOURCES.add(FxManager::contributeShake);
   }

   private FxCameraShake() {
   }

   public static void addSource(Source source) {
      if (!SOURCES.contains(source)) {
         SOURCES.add(source);
      }
   }

   @SubscribeEvent
   public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player == null || minecraft.isPaused()) {
         return;
      }
      boolean directorActive = StellarisDirectorCamera.INSTANCE.isActive();
      if (directorActive) {
         event.setRoll(event.getRoll() + StellarisDirectorCamera.INSTANCE.currentRollDeg());
      }
      float[] offsets = new float[3];
      float partialTick = (float)event.getPartialTick();
      for (Source source : SOURCES) {
         source.contribute(partialTick, offsets);
      }
      if (offsets[0] == 0.0F && offsets[1] == 0.0F && offsets[2] == 0.0F) {
         return;
      }
      ModConfig.ClientRenderer config = ModConfig.CLIENT.clientRenderer;
      float multiplier = (float)(double)config.screenShake.getValue();
      float cap = (float)(double)config.screenShakeMax.getValue();
      float directorDamp = directorActive ? 0.35F : 1.0F;
      event.setYaw(event.getYaw() + clamp(offsets[0] * multiplier * directorDamp, cap));
      event.setPitch(event.getPitch() + clamp(offsets[1] * multiplier * directorDamp, cap));
      event.setRoll(event.getRoll() + clamp(offsets[2] * multiplier * directorDamp, cap));
   }

   /** 视野冲击（FOV 扩张/收缩）与 Step 9.6 电影导演绝对变焦（38° ~ 92°）。 */
   @SubscribeEvent
   public static void onComputeFov(ViewportEvent.ComputeFov event) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player == null || minecraft.isPaused()) {
         return;
      }
      if (StellarisDirectorCamera.INSTANCE.isActive() && event.usedConfiguredFov()) {
         event.setFOV(StellarisDirectorCamera.INSTANCE.resolveMovieFov(event.getFOV()));
         return;
      }
      float screenScale = (float)Math.max(0.0, Math.min(1.0, minecraft.options.screenEffectScale().get()));
      float legacyKick = FxManager.fovKick();
      float stellarisKick = QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager.fovKick() * screenScale;
      float kick = Math.abs(stellarisKick) > Math.abs(legacyKick) ? stellarisKick : legacyKick;
      if (Math.abs(kick) < 1.0E-4F || !event.usedConfiguredFov()) {
         return;
      }
      float multiplier = (float)Math.min(1.0, ModConfig.CLIENT.clientRenderer.screenShake.getValue());
      float clampedKick = Math.max(-0.25F, Math.min(0.25F, kick * multiplier));
      event.setFOV(event.getFOV() * (1.0 + clampedKick));
   }

   private static float clamp(float value, float cap) {
      return Math.max(-cap, Math.min(cap, value));
   }
}
