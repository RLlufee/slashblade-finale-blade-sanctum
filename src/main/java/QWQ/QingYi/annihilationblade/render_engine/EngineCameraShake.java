package QWQ.QingYi.annihilationblade.render_engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * 渲染引擎统一的客户端镜头震动与视野冲击出口。
 * <p>
 * 汇总引擎自身、旧版特效管线以及其他外部注册来源的偏转角度，
 * 统一乘以倍率并截断上限，并与电影导演相机协同。
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class EngineCameraShake {
   /** 震动来源：把本帧的偏转角度（度）累加到 out = {yaw, pitch, roll}。 */
   @FunctionalInterface
   public interface Source {
      void contribute(float partialTick, float[] out);
   }

   private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();
   @Nullable
   private static volatile Supplier<Float> legacyFovKickSupplier;

   private EngineCameraShake() {
   }

   public static void addSource(Source source) {
      if (source != null && !SOURCES.contains(source)) {
         SOURCES.add(source);
      }
   }

   public static void setLegacyFovKickSupplier(@Nullable Supplier<Float> supplier) {
      legacyFovKickSupplier = supplier;
   }

   @SubscribeEvent
   public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player == null || minecraft.isPaused()) {
         return;
      }
      boolean directorActive = EngineCutsceneBridge.isCameraActive();
      if (directorActive) {
         event.setRoll(event.getRoll() + EngineCutsceneBridge.currentRollDeg());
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

   @SubscribeEvent
   public static void onComputeFov(ViewportEvent.ComputeFov event) {
      Minecraft minecraft = Minecraft.getInstance();
      if (minecraft.player == null || minecraft.isPaused()) {
         return;
      }
      if (EngineCutsceneBridge.isCameraActive() && event.usedConfiguredFov()) {
         event.setFOV(EngineCutsceneBridge.resolveMovieFov(event.getFOV()));
         return;
      }
      float screenScale = (float)Math.max(0.0, Math.min(1.0, minecraft.options.screenEffectScale().get()));
      Supplier<Float> legacySupplier = legacyFovKickSupplier;
      float legacyKick = legacySupplier != null ? legacySupplier.get() : 0.0F;
      float stellarisKick = EngineManager.fovKick() * screenScale;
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
