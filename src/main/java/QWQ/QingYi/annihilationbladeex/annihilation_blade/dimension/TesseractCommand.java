package QWQ.QingYi.annihilationbladeex.annihilation_blade.dimension;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * 湮灭之刃四维超立方体维度服务端快捷指令（{@code /tesseract [enter|return|info]}）。
 * <p>
 * <ul>
 *   <li>{@code /tesseract enter}：将执行玩家送入 {@code annihilationbladeex:tesseract_4d} 四维超立方体空间；</li>
 *   <li>{@code /tesseract return}：从四维空间安全归返至进入前记录的原世界坐标（所有维度内玩家无权限门槛均可使用，杜绝卡困）；</li>
 *   <li>{@code /tesseract info}：查看当前所在维度与持久化返程锚点。</li>
 * </ul>
 */
@EventBusSubscriber(modid = AnnihilationBladeEX.MODID)
public final class TesseractCommand {
   private TesseractCommand() {
   }

   @SubscribeEvent
   public static void onRegisterCommands(RegisterCommandsEvent event) {
      CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
      dispatcher.register(
         Commands.literal("tesseract")
            .then(
               Commands.literal("enter")
                  .requires(src -> src.hasPermission(2))
                  .executes(ctx -> {
                     ServerPlayer player = ctx.getSource().getPlayerOrException();
                     if (TesseractDimension.isTesseract(player.level())) {
                        ctx.getSource().sendSuccess(() -> Component.translatable("message.annihilationbladeex.tesseract.already_in"), false);
                        return 1;
                     }
                     return TesseractPortalManager.enterTesseract(player) ? 1 : 0;
                  })
            )
            .then(
               Commands.literal("return")
                  .executes(ctx -> {
                     ServerPlayer player = ctx.getSource().getPlayerOrException();
                     if (!TesseractDimension.isTesseract(player.level())) {
                        ctx.getSource().sendSuccess(() -> Component.translatable("message.annihilationbladeex.tesseract.not_in"), false);
                        return 0;
                     }
                     return TesseractPortalManager.returnFromTesseract(player) ? 1 : 0;
                  })
            )
            .then(
               Commands.literal("info")
                  .executes(ctx -> {
                     ServerPlayer player = ctx.getSource().getPlayerOrException();
                     String dim = player.level().dimension().location().toString();
                     String anchor = TesseractPortalManager.describeReturnAnchor(player);
                     ctx.getSource().sendSuccess(
                        () -> Component.literal("[Tesseract 4D] dim=" + dim + " | returnAnchor=" + anchor),
                        false
                     );
                     return 1;
                  })
            )
      );
   }
}
