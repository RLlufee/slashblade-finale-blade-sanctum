package QWQ.QingYi.annihilationblade.annihilation_blade.client;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusRenderModule;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * 湮灭之刃 3.0 客户端生命周期启动入口（Step T0.4）。
 * <p>
 * 负责在 {@link FMLClientSetupEvent} 将 {@link TerminusRenderModule} 注册到通用渲染引擎 {@code render_engine}。
 */
@EventBusSubscriber(modid = Annihilationblade.MODID, bus = Bus.MOD, value = Dist.CLIENT)
public final class TerminusClientEvents {
   private TerminusClientEvents() {
   }

   @SubscribeEvent
   public static void onClientSetup(FMLClientSetupEvent event) {
      TerminusRenderModule.register();
   }
}
