package QWQ.QingYi.annihilationblade.nightfall_dragon.render.debug;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.nightfall_dragon.client.NightfallTooltipEvents;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallRenderModule;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeStateTracker;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallEngineSandboxFx;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallFractureBlocks;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence.NightfallPresenceController;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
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
 * 提供引擎状态诊断、复位以及 D1 活体龙脊/三段龙翼（含三态与爆发态）和 D3 TBO 翻块/视差坑底压测沙盒指令。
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
                           NightfallPresenceController.INSTANCE.clearDebugOverrides();
                           ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Engine] Cleared all D1/D3 sandbox instances and presence debug override."), false);
                           return 1;
                        })
                  )
                  .then(
                     Commands.literal("test")
                        .then(buildBladeBranch())
                        .then(buildTooltipBranch())
                        .then(buildPresenceBranch())
                        .then(buildSpineBranch())
                        .then(buildWingBranch())
                        .then(buildFractureBranch())
                  )
            )
      );
   }

   private static LiteralArgumentBuilder<CommandSourceStack> buildPresenceBranch() {
      return Commands.literal("presence")
         .then(Commands.literal("form1").executes(ctx -> setPresenceForm(ctx.getSource(), 0)))
         .then(Commands.literal("form2").executes(ctx -> setPresenceForm(ctx.getSource(), 1)))
         .then(Commands.literal("form3").executes(ctx -> setPresenceForm(ctx.getSource(), 2)))
         .then(Commands.literal("auto").executes(ctx -> setPresenceForm(ctx.getSource(), -1)))
         .then(Commands.literal("cave").executes(ctx -> {
            boolean enabled = NightfallPresenceController.INSTANCE.toggleDebugCaveOverride();
            ctx.getSource().sendSuccess(() -> Component.literal(
               "[Nightfall Debug] Presence cave override -> " + (enabled ? "ON (clearance=0.42)" : "OFF")
                  + " [active=" + NightfallPresenceController.INSTANCE.debugSummary() + "]."
            ), false);
            return 1;
         }))
         .then(Commands.literal("f5").executes(ctx -> {
            boolean enabled = NightfallPresenceController.INSTANCE.toggleDebugF5Override();
            ctx.getSource().sendSuccess(() -> Component.literal(
               "[Nightfall Debug] Presence F5 near-fade override -> " + (enabled ? "ON (vis=0.42)" : "OFF")
                  + " [active=" + NightfallPresenceController.INSTANCE.debugSummary() + "]."
            ), false);
            return 1;
         }))
         .then(
            Commands.literal("ascend")
               .then(Commands.literal("1to2").executes(ctx -> runPresenceAscend(ctx.getSource(), 0, 1)))
               .then(Commands.literal("2to3").executes(ctx -> runPresenceAscend(ctx.getSource(), 1, 2)))
               .then(Commands.literal("3to1").executes(ctx -> runPresenceAscend(ctx.getSource(), 2, 0)))
         )
         .then(Commands.literal("off").executes(ctx -> {
            NightfallPresenceController.INSTANCE.clearDebugOverrides();
            ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Presence debug overrides cleared (off)."), false);
            return 1;
         }));
   }

   private static int setPresenceForm(CommandSourceStack source, int formBucketOrAuto) {
      NightfallPresenceController.INSTANCE.setDebugFormOverride(formBucketOrAuto);
      String label = formBucketOrAuto < 0 ? "auto" : ("form" + (formBucketOrAuto + 1));
      source.sendSuccess(() -> Component.literal(
         "[Nightfall Debug] Presence form override -> " + label
            + " [active=" + NightfallPresenceController.INSTANCE.debugSummary() + "]."
      ), false);
      return 1;
   }

   private static int runPresenceAscend(CommandSourceStack source, int fromForm, int toForm) {
      boolean ok = NightfallPresenceController.INSTANCE.triggerDebugAscension(fromForm, toForm, false);
      source.sendSuccess(() -> Component.literal(
         ok
            ? ("[Nightfall Debug] Triggered presence ascension " + (fromForm + 1) + " -> " + (toForm + 1) + ".")
            : "[Nightfall Debug] Cannot trigger presence ascension without an active local player."
      ), false);
      return ok ? 1 : 0;
   }

   private static LiteralArgumentBuilder<CommandSourceStack> buildTooltipBranch() {
      return Commands.literal("tooltip")
         .then(Commands.literal("sealed").executes(ctx -> setTooltipDebug(ctx.getSource(), NightfallTooltipEvents.DebugPreviewMode.SEALED)))
         .then(Commands.literal("awakened").executes(ctx -> setTooltipDebug(ctx.getSource(), NightfallTooltipEvents.DebugPreviewMode.AWAKENED)))
         .then(Commands.literal("final").executes(ctx -> setTooltipDebug(ctx.getSource(), NightfallTooltipEvents.DebugPreviewMode.FINAL)))
         .then(Commands.literal("detail").executes(ctx -> setTooltipDebug(ctx.getSource(), NightfallTooltipEvents.DebugPreviewMode.DETAIL)))
         .then(Commands.literal("narrow").executes(ctx -> setTooltipDebug(ctx.getSource(), NightfallTooltipEvents.DebugPreviewMode.NARROW)))
         .then(Commands.literal("break").executes(ctx -> {
            NightfallTooltipEvents.setDebugPreviewMode(NightfallTooltipEvents.DebugPreviewMode.AWAKENED);
            QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip.NightfallTooltipState.INSTANCE.triggerDebugBreakChain();
            ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Triggered tooltip chain-break burst (sealed -> awakened)."), false);
            return 1;
         }))
         .then(Commands.literal("off").executes(ctx -> setTooltipDebug(ctx.getSource(), NightfallTooltipEvents.DebugPreviewMode.OFF)));
   }

   private static int setTooltipDebug(CommandSourceStack source, NightfallTooltipEvents.DebugPreviewMode mode) {
      NightfallTooltipEvents.setDebugPreviewMode(mode);
      if (mode == NightfallTooltipEvents.DebugPreviewMode.OFF) {
         QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip.NightfallTooltipState.INSTANCE.resetAll();
      }
      source.sendSuccess(() -> Component.literal("[Nightfall Debug] Tooltip preview mode -> " + mode.name().toLowerCase() + "."), false);
      return 1;
   }

   private static LiteralArgumentBuilder<CommandSourceStack> buildBladeBranch() {
      return Commands.literal("blade")
         .then(Commands.literal("sealed").executes(ctx -> {
            NightfallBladeStateTracker.INSTANCE.setDebugFormOverride(0);
            ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Blade form override -> sealed (0)."), false);
            return 1;
         }))
         .then(Commands.literal("awakened").executes(ctx -> {
            NightfallBladeStateTracker.INSTANCE.setDebugFormOverride(1);
            ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Blade form override -> awakened (1)."), false);
            return 1;
         }))
         .then(Commands.literal("final").executes(ctx -> {
            NightfallBladeStateTracker.INSTANCE.setDebugFormOverride(2);
            ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Blade form override -> final (2)."), false);
            return 1;
         }))
         .then(Commands.literal("burst").executes(ctx -> {
            NightfallBladeStateTracker.INSTANCE.setDebugFormOverride(-1);
            NightfallBladeStateTracker.INSTANCE.triggerDebugBurst(0, 1, false);
            ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Triggered blade chain burst (sealed -> awakened)."), false);
            return 1;
         }))
         .then(Commands.literal("ascend").executes(ctx -> {
            NightfallBladeStateTracker.INSTANCE.setDebugFormOverride(-1);
            NightfallBladeStateTracker.INSTANCE.triggerDebugBurst(1, 2, false);
            ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Triggered blade spine lift (awakened -> final)."), false);
            return 1;
         }))
         .then(Commands.literal("reseal").executes(ctx -> {
            NightfallBladeStateTracker.INSTANCE.setDebugFormOverride(-1);
            NightfallBladeStateTracker.INSTANCE.triggerDebugBurst(2, 0, false);
            ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Triggered blade reseal (final -> sealed)."), false);
            return 1;
         }))
         .then(Commands.literal("auto").executes(ctx -> {
            NightfallBladeStateTracker.INSTANCE.setDebugFormOverride(-1);
            ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Blade form override cleared (auto)."), false);
            return 1;
         }));
   }

   private static LiteralArgumentBuilder<CommandSourceStack> buildSpineBranch() {
      return Commands.literal("spine")
         .executes(ctx -> runSpineTest(ctx.getSource(), 1.0F, false))
         .then(Commands.literal("surge").executes(ctx -> runSpineTest(ctx.getSource(), 1.0F, true)))
         .then(
            Commands.literal("sealed")
               .executes(ctx -> runSpineTest(ctx.getSource(), 0.0F, false))
               .then(Commands.literal("surge").executes(ctx -> runSpineTest(ctx.getSource(), 0.0F, true)))
         )
         .then(
            Commands.literal("awakened")
               .executes(ctx -> runSpineTest(ctx.getSource(), 0.5F, false))
               .then(Commands.literal("surge").executes(ctx -> runSpineTest(ctx.getSource(), 0.5F, true)))
         )
         .then(
            Commands.literal("final")
               .executes(ctx -> runSpineTest(ctx.getSource(), 1.0F, false))
               .then(Commands.literal("surge").executes(ctx -> runSpineTest(ctx.getSource(), 1.0F, true)))
         )
         .then(Commands.literal("clear").executes(ctx -> {
            NightfallEngineSandboxFx.HOST.stopSpineDemo();
            ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Stopped D1 spine demo."), false);
            return 1;
         }));
   }

   private static LiteralArgumentBuilder<CommandSourceStack> buildWingBranch() {
      return Commands.literal("wing")
         .executes(ctx -> runWingTest(ctx.getSource(), 1.0F, 1.0F, false))
         .then(Commands.literal("surge").executes(ctx -> runWingTest(ctx.getSource(), 1.0F, 1.0F, true)))
         .then(
            Commands.literal("sealed")
               .executes(ctx -> runWingTest(ctx.getSource(), 0.0F, 1.0F, false))
               .then(Commands.literal("surge").executes(ctx -> runWingTest(ctx.getSource(), 0.0F, 1.0F, true)))
         )
         .then(
            Commands.literal("awakened")
               .executes(ctx -> runWingTest(ctx.getSource(), 0.5F, 1.0F, false))
               .then(Commands.literal("surge").executes(ctx -> runWingTest(ctx.getSource(), 0.5F, 1.0F, true)))
         )
         .then(
            Commands.literal("final")
               .executes(ctx -> runWingTest(ctx.getSource(), 1.0F, 1.0F, false))
               .then(Commands.literal("surge").executes(ctx -> runWingTest(ctx.getSource(), 1.0F, 1.0F, true)))
         )
         .then(
            Commands.literal("cave")
               .executes(ctx -> runWingTest(ctx.getSource(), 1.0F, 0.38F, false))
               .then(Commands.literal("surge").executes(ctx -> runWingTest(ctx.getSource(), 1.0F, 0.38F, true)))
         )
         .then(Commands.literal("clear").executes(ctx -> {
            NightfallEngineSandboxFx.HOST.stopWingDemo();
            ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Stopped D1 wing demo."), false);
            return 1;
         }));
   }

   private static LiteralArgumentBuilder<CommandSourceStack> buildFractureBranch() {
      return Commands.literal("fracture")
         .executes(ctx -> runFractureTest(ctx.getSource(), "crater", 1.0F))
         .then(buildFractureMode("small", 0.5F))
         .then(buildFractureMode("crater", 1.0F))
         .then(buildFractureMode("tsunami", 1.0F))
         .then(Commands.literal("clear").executes(ctx -> {
            NightfallFractureBlocks.INSTANCE.clear();
            ctx.getSource().sendSuccess(() -> Component.literal("[Nightfall Debug] Cleared D3 fracture blocks."), false);
            return 1;
         }));
   }

   private static LiteralArgumentBuilder<CommandSourceStack> buildFractureMode(String mode, float defaultForm) {
      return Commands.literal(mode)
         .executes(ctx -> runFractureTest(ctx.getSource(), mode, defaultForm))
         .then(Commands.literal("sealed").executes(ctx -> runFractureTest(ctx.getSource(), mode, 0.0F)))
         .then(Commands.literal("awakened").executes(ctx -> runFractureTest(ctx.getSource(), mode, 0.5F)))
         .then(Commands.literal("final").executes(ctx -> runFractureTest(ctx.getSource(), mode, 1.0F)));
   }

   private static int runSpineTest(CommandSourceStack source, float form, boolean surge) {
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
      NightfallEngineSandboxFx.HOST.startSpineDemo(origin, form, surge);
      source.sendSuccess(() -> Component.literal(
         "[Nightfall Debug] D1 RMF spine demo started (form=" + form + ", surge=" + surge + ")."
      ), false);
      return 1;
   }

   private static int runWingTest(CommandSourceStack source, float form, float clearance, boolean surge) {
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
      NightfallEngineSandboxFx.HOST.startWingDemo(origin, yawRad, form, clearance, surge);
      source.sendSuccess(() -> Component.literal(
         "[Nightfall Debug] D1 wing demo started (form=" + form + ", clearance=" + clearance + ", surge=" + surge + ")."
      ), false);
      return 1;
   }

   private static int runFractureTest(CommandSourceStack source, String mode, float form) {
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
         spawned = NightfallFractureBlocks.INSTANCE.spawnCraterBurst(level, center, 3.6F, 0.55F, form, 80, true);
      } else if ("tsunami".equals(mode)) {
         Vec3 start = player.position().add(horiz.scale(2.5D));
         spawned = NightfallFractureBlocks.INSTANCE.spawnShockwaveStrip(level, start, horiz, 22.0F, 6.0F, 0.88F, form, 110, 1.35F);
         NightfallFractureBlocks.INSTANCE.spawnCraterBurst(level, start.add(horiz.scale(10.0D)), 7.5F, 0.72F, form, 110, true);
      } else {
         Vec3 center = player.position().add(horiz.scale(6.0D));
         spawned = NightfallFractureBlocks.INSTANCE.spawnCraterBurst(level, center, 8.2F, 0.76F, form, 110, true);
      }
      NightfallEngineSandboxFx.ensureMountedIfActive();
      int total = NightfallFractureBlocks.INSTANCE.activeCount();
      source.sendSuccess(() -> Component.literal(
         "[Nightfall Debug] D3 fracture '" + mode + "' (form=" + form + ") spawned=" + spawned + " (active=" + total + "/" + NightfallFractureBlocks.INSTANCE.currentCapacityLimit() + ")."
      ), false);
      return 1;
   }
}
