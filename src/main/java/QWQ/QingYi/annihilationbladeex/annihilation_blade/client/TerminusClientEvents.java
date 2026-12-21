package QWQ.QingYi.annihilationbladeex.annihilation_blade.client;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.dimension.TesseractDimension;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusRenderModule;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.tesseract.TesseractDimensionEffects;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.EventBusSubscriber.Bus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;

/**
 * 湮灭之刃客户端生命周期启动与四维超立方体维度视觉规则注册入口。
 * <p>
 * <ul>
 *   <li>在 {@link FMLClientSetupEvent} 将 {@link TerminusRenderModule} 注册到通用渲染引擎 {@code render_engine}；</li>
 *   <li>在 {@link RegisterDimensionSpecialEffectsEvent} 为独立维度 {@code annihilationbladeex:tesseract_4d}
 *       注册 {@link TesseractDimensionEffects}，关闭原版天空云雾并锚定极夜冷靛深空底幕。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = AnnihilationBladeEX.MODID, bus = Bus.MOD, value = Dist.CLIENT)
public final class TerminusClientEvents {
   private TerminusClientEvents() {
   }

   @SubscribeEvent
   public static void onClientSetup(FMLClientSetupEvent event) {
      TerminusRenderModule.register();
   }

   @SubscribeEvent
   public static void onRegisterDimensionSpecialEffects(RegisterDimensionSpecialEffectsEvent event) {
      event.register(TesseractDimension.EFFECTS_ID, new TesseractDimensionEffects());
   }
}
