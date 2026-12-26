package QWQ.QingYi.annihilationblade.nightfall_dragon.render;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

/**
 * 永夜引擎（Nightfall Engine）着色器注册表。
 * <p>
 * 统一管理 {@code shaders/core/nightfall/} 下的 {@code nf_*} 着色器程序生命周期，
 * 后续按 Step N1 ~ N5 逐步接入刀体、Tooltip、常驻奇观、SE/SA 与永夜龙渊着色器。
 */
@EventBusSubscriber(modid = Annihilationblade.MODID, bus = Bus.MOD, value = Dist.CLIENT)
public final class NightfallShaders {
   private static volatile boolean initialized;
   private static volatile int loadedShaderCount;

   private NightfallShaders() {
   }

   @SubscribeEvent
   public static void onRegisterShaders(RegisterShadersEvent event) {
      loadedShaderCount = 0;
      initialized = true;
      NightfallRenderModule.INSTANCE.onNightfallShadersReloaded();
   }

   public static boolean isInitialized() {
      return initialized;
   }

   public static int loadedShaderCount() {
      return loadedShaderCount;
   }
}
