package QWQ.QingYi.annihilationblade.nightfall_dragon.render.debug;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallRenderModule;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallEngineSandboxFx;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallFractureBlocks;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * 永夜引擎（Nightfall Engine）客户端调试指令入口（{@code /nightfall debug ...}）。
 * <p>
 * 提供引擎状态诊断、复位以及 D1 活体龙脊/三段龙翼与 D3 TBO 翻块/视差坑底压测沙盒指令。
 */
@OnlyIn(Dist.CLIENT)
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
                  .then(
                     Commands.literal("clear")
                        .executes(ctx -> {
                           NightfallEngineSandboxFx.HOST.clearAll();
                           ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Engine] Cleared all D1/D3 sandbox instances."), false);
                           return 1;
                        })
                  )
                  .then(
                     Commands.literal("test")
                        .then(
                           Commands.literal("spine")
                              .executes(ctx -> runSpineTest(ctx.getSource(), 1.0F))
                              .then(Commands.literal("sealed").executes(ctx -> runSpineTest(ctx.getSource(), 0.0F)))
                              .then(Commands.literal("awakened").executes(ctx -> runSpineTest(ctx.getSource(), 0.5F)))
                              .then(Commands.literal("final").executes(ctx -> runSpineTest(ctx.getSource(), 1.0F)))
                              .then(Commands.literal("clear").executes(ctx -> {
                                 NightfallEngineSandboxFx.HOST.stopSpineDemo();
                                 ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Stopped D1 spine demo."), false);
                                 return 1;
                              }))
                        )
                        .then(
                           Commands.literal("wing")
                              .executes(ctx -> runWingTest(ctx.getSource(), 1.0F, 1.0F))
                              .then(Commands.literal("sealed").executes(ctx -> runWingTest(ctx.getSource(), 0.0F, 1.0F)))
                              .then(Commands.literal("awakened").executes(ctx -> runWingTest(ctx.getSource(), 0.5F, 1.0F)))
                              .then(Commands.literal("final").executes(ctx -> runWingTest(ctx.getSource(), 1.0F, 1.0F)))
                              .then(Commands.literal("cave").executes(ctx -> runWingTest(ctx.getSource(), 1.0F, 0.38F)))
                              .then(Commands.literal("clear").executes(ctx -> {
                                 NightfallEngineSandboxFx.HOST.stopWingDemo();
                                 ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Stopped D1 wing demo."), false);
                                 return 1;
                              }))
                        )
                        .then(
                           Commands.literal("fracture")
                              .executes(ctx -> runFractureTest(ctx.getSource(), "crater"))
                              .then(Commands.literal("small").executes(ctx -> runFractureTest(ctx.getSource(), "small")))
                              .then(Commands.literal("crater").executes(ctx -> runFractureTest(ctx.getSource(), "crater")))
                              .then(Commands.literal("tsunami").executes(ctx -> runFractureTest(ctx.getSource(), "tsunami")))
                              .then(Commands.literal("clear").executes(ctx -> {
                                 NightfallFractureBlocks.INSTANCE.clear();
                                 ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Cleared D3 fracture blocks."), false);
                                 return 1;
                              }))
                        )
                  )
            )
      );
   }

   private static int runSpineTest(CommandSourceStack source, float form) {
      LocalPlayer player = Minecraft.getInstance().player;
      if (player == null) {
         return 0;
      }
      Vec3 look = player.getLookAngle();
      Vec3 horiz = new Vec3(look.x, 0.0, look.z);
      if (horiz.lengthSqr() < 1.0E-4) {
         horiz = new Vec3(0.0, 0.0, 1.0);
      } else {
         horiz = horiz.normalize();
      }
      Vec3 origin = player.position().add(horiz.scale(5.5D));
      NightfallEngineSandboxFx.HOST.startSpineDemo(origin, form);
      source.sendSuccess(() -> Component.literal("[Nightfall Debug] D1 RMF spine demo started (form=" + form + ")."), false);
      return 1;
   }

   private static int runWingTest(CommandSourceStack source, float form, float clearance) {
      LocalPlayer player = Minecraft.getInstance().player;
      if (player == null) {
         return 0;
      }
      Vec3 look = player.getLookAngle();
      Vec3 horiz = new Vec3(look.x, 0.0, look.z);
      if (horiz.lengthSqr() < 1.0E-4) {
         horiz = new Vec3(0.0, 0.0, 1.0);
      } else {
         horiz = horiz.normalize();
      }
      Vec3 origin = player.position().add(horiz.scale(4.5D)).add(0.0, 1.35, 0.0);
      float yawRad = (float)Mth.atan2(-horiz.x, horiz.z);
      NightfallEngineSandboxFx.HOST.startWingDemo(origin, yawRad, form, clearance);
      source.sendSuccess(() -> Component.literal(
         "[Nightfall Debug] D1 wing demo started (form=" + form + ", clearance=" + clearance + ")."
      ), false);
      return 1;
   }

   private static int runFractureTest(CommandSourceStack source, String mode) {
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer player = mc.player;
      ClientLevel level = mc.level;
      if (player == null || level == null) {
         return 0;
      }
      Vec3 look = player.getLookAngle();
      Vec3 horiz = new Vec3(look.x, 0.0, look.z);
      if (horiz.lengthSqr() < 1.0E-4) {
         horiz = new Vec3(0.0, 0.0, 1.0);
      } else {
         horiz = horiz.normalize();
      }
      int spawned;
      if ("small".equals(mode)) {
         Vec3 center = player.position().add(horiz.scale(4.0D));
         spawned = NightfallFractureBlocks.INSTANCE.spawnCraterBurst(level, center, 3.6F, 0.55F, 0.5F, 80, true);
      } else if ("tsunami".equals(mode)) {
         Vec3 start = player.position().add(horiz.scale(2.5D));
         spawned = NightfallFractureBlocks.INSTANCE.spawnShockwaveStrip(level, start, horiz, 22.0F, 6.0F, 0.88F, 1.0F, 110, 1.35F);
         NightfallFractureBlocks.INSTANCE.spawnCraterBurst(level, start.add(horiz.scale(10.0D)), 7.5F, 0.72F, 1.0F, 110, true);
      } else {
         Vec3 center = player.position().add(horiz.scale(6.0D));
         spawned = NightfallFractureBlocks.INSTANCE.spawnCraterBurst(level, center, 8.2F, 0.76F, 1.0F, 110, true);
      }
      NightfallEngineSandboxFx.ensureMountedIfActive();
      int total = NightfallFractureBlocks.INSTANCE.activeCount();
      source.sendSuccess(() -> Component.literal(
         "[Nightfall Debug] D3 fracture '" + mode + "' spawned=" + spawned + " (active=" + total + "/" + NightfallFractureBlocks.INSTANCE.currentCapacityLimit() + ")."
      ), false);
      return 1;
   }
}
