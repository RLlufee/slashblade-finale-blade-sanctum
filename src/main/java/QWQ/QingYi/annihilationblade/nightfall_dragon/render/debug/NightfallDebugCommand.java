package QWQ.QingYi.annihilationblade.nightfall_dragon.render.debug;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallRenderModule;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * 永夜引擎（Nightfall Engine）客户端调试指令入口（{@code /nightfall debug ...}）。
 * <p>
 * 当前提供 {@code status} 与 {@code reset} 基础诊断子命令，后续按 Step N1 ~ N5 扩展各视觉与过场测试指令。
 */
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class NightfallDebugCommand {
   private NightfallDebugCommand() {
   }

   @SubscribeEvent
   public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
      CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
      dispatcher.register(
         Commands.literal("nightfall")
            .then(
               Commands.literal("debug")
                  .then(
                     Commands.literal("status")
                        .executes(ctx -> {
                           Minecraft mc = Minecraft.getInstance();
                           String summary = NightfallRenderModule.INSTANCE.statusSummary(mc.player);
                           ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Engine] " + summary), false);
                           return 1;
                        })
                  )
                  .then(
                     Commands.literal("reset")
                        .executes(ctx -> {
                           NightfallRenderModule.INSTANCE.onResetDiagnostics();
                           ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Engine] Diagnostics reset."), false);
                           return 1;
                        })
                  )
            )
      );
   }
}
