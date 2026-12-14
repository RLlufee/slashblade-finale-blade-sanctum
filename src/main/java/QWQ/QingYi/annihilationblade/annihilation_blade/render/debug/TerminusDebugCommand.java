package QWQ.QingYi.annihilationblade.annihilation_blade.render.debug;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.client.TerminusTooltipEvents;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusRenderModule;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusBlueprintInspector;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusCausalField;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusCausalHistory;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusLiquidGlassPass;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusPoemDirector;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusResonanceVfxRenderer;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusShardField;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.ui.TerminusStickyTooltipController;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * 湮灭之刃客户端实机验收与调试沙盒指令（{@code /terminus debug ...}）。
 */
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class TerminusDebugCommand {
   private static final SuggestionProvider<CommandSourceStack> TOOLTIP_MODES = (ctx, builder) -> SharedSuggestionProvider.suggest(
      new String[]{
         "default", "burst", "blueprint", "blueprint_scan", "blueprint_cut_rift", "blueprint_rift_cut",
         "pinned", "orbit", "closeup", "classic", "poem", "dismiss",
         "causal_cut_rift", "causal_rift_cut", "causal_echo",
         "res_fracture", "res_time_phantom", "res_void_zone", "res_echo_chain", "res_harmonic",
         "law_sa", "law_dankong", "law_rift", "law_causality", "law_echo", "law_phantom", "law_void", "off"
      },
      builder
   );

   private TerminusDebugCommand() {
   }

   @SubscribeEvent
   public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
      CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
      dispatcher.register(
         Commands.literal("terminus")
            .then(
               Commands.literal("debug")
                  .then(
                     Commands.literal("status")
                        .executes(ctx -> {
                           ctx.getSource().sendSuccess(
                              () -> Component.literal(
                                 "[Terminus] " + TerminusRenderModule.INSTANCE.statusSummary()
                                    + " | " + TerminusLiquidGlassPass.INSTANCE.statusSummary()
                              ),
                              false
                           );
                           return 1;
                        })
                  )
                  .then(
                     Commands.literal("test")
                        .then(
                           Commands.literal("tooltip")
                              .executes(ctx -> setTooltipMode(ctx.getSource(), "pinned"))
                              .then(
                                 Commands.argument("mode", StringArgumentType.word())
                                    .suggests(TOOLTIP_MODES)
                                    .executes(ctx -> setTooltipMode(ctx.getSource(), StringArgumentType.getString(ctx, "mode")))
                              )
                        )
                  )
                  .then(
                     Commands.literal("reset")
                        .executes(ctx -> {
                           TerminusLiquidGlassPass.INSTANCE.clearDegraded();
                           TerminusLiquidGlassPass.INSTANCE.setDebugPreviewMode(TerminusLiquidGlassPass.DebugPreviewMode.OFF);
                           TerminusShardField.INSTANCE.setDebugPoemLineOverride(-1);
                           TerminusPoemDirector.INSTANCE.setDebugOverride(-1.0F, false);
                           TerminusPoemDirector.INSTANCE.resetSession();
                           TerminusCausalField.INSTANCE.resetSessionImmediate();
                           TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
                           TerminusCausalHistory.INSTANCE.clear();
                           TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
                           TerminusBlueprintInspector.INSTANCE.reset();
                           TerminusTooltipEvents.clearDebugPreviewState();
                           TerminusStickyTooltipController.INSTANCE.setTemporarilyDisabled(false);
                           TerminusRenderModule.INSTANCE.onResetDiagnostics();
                           ctx.getSource().sendSuccess(() -> Component.literal("[Terminus] Debug state & glass circuit reset (" + TerminusShaders.statusSummary() + ")."), false);
                           return 1;
                        })
                  )
            )
      );
   }

   private static int setTooltipMode(CommandSourceStack source, String rawMode) {
      TerminusLiquidGlassPass.DebugPreviewMode mode = switch (rawMode.toLowerCase(Locale.ROOT)) {
         case "default" -> TerminusLiquidGlassPass.DebugPreviewMode.DEFAULT;
         case "burst" -> TerminusLiquidGlassPass.DebugPreviewMode.BURST;
         case "blueprint", "bp" -> TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT;
         case "blueprint_scan", "bp_scan" -> TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_SCAN;
         case "blueprint_cut_rift", "bp_cut_rift" -> TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_CUT_RIFT;
         case "blueprint_rift_cut", "bp_rift_cut" -> TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_RIFT_CUT;
         case "pinned", "on" -> TerminusLiquidGlassPass.DebugPreviewMode.PINNED;
         case "orbit", "gaze" -> TerminusLiquidGlassPass.DebugPreviewMode.ORBIT;
         case "closeup", "zoom" -> TerminusLiquidGlassPass.DebugPreviewMode.CLOSEUP;
         case "classic" -> TerminusLiquidGlassPass.DebugPreviewMode.CLASSIC;
         case "poem" -> TerminusLiquidGlassPass.DebugPreviewMode.POEM;
         case "dismiss" -> TerminusLiquidGlassPass.DebugPreviewMode.DISMISS;
         case "causal_cut_rift" -> TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_CUT_RIFT;
         case "causal_rift_cut" -> TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_RIFT_CUT;
         case "causal_echo" -> TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_ECHO;
         case "res_fracture" -> TerminusLiquidGlassPass.DebugPreviewMode.RES_FRACTURE;
         case "res_time_phantom" -> TerminusLiquidGlassPass.DebugPreviewMode.RES_TIME_PHANTOM;
         case "res_void_zone" -> TerminusLiquidGlassPass.DebugPreviewMode.RES_VOID_ZONE;
         case "res_echo_chain" -> TerminusLiquidGlassPass.DebugPreviewMode.RES_ECHO_CHAIN;
         case "res_harmonic" -> TerminusLiquidGlassPass.DebugPreviewMode.RES_HARMONIC;
         case "law_sa", "sa" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_SA;
         case "law_dankong", "dankong" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_DANKONG;
         case "law_rift", "rift" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_RIFT;
         case "law_causality", "causality" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_CAUSALITY;
         case "law_echo", "echo" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_ECHO;
         case "law_phantom", "phantom" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_PHANTOM;
         case "law_void", "void" -> TerminusLiquidGlassPass.DebugPreviewMode.LAW_VOID;
         default -> TerminusLiquidGlassPass.DebugPreviewMode.OFF;
      };
      TerminusLiquidGlassPass.INSTANCE.setDebugPreviewMode(mode);
      if (mode == TerminusLiquidGlassPass.DebugPreviewMode.OFF) {
         TerminusTooltipEvents.clearDebugPreviewState();
      }
      if (mode != TerminusLiquidGlassPass.DebugPreviewMode.POEM) {
         TerminusShardField.INSTANCE.setDebugPoemLineOverride(-1);
         TerminusPoemDirector.INSTANCE.setDebugOverride(-1.0F, false);
      }
      if (mode != TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_CUT_RIFT
         && mode != TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_RIFT_CUT
         && mode != TerminusLiquidGlassPass.DebugPreviewMode.CAUSAL_ECHO
         && mode != TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_SCAN
         && mode != TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_CUT_RIFT
         && mode != TerminusLiquidGlassPass.DebugPreviewMode.BLUEPRINT_RIFT_CUT
         && mode != TerminusLiquidGlassPass.DebugPreviewMode.RES_FRACTURE
         && mode != TerminusLiquidGlassPass.DebugPreviewMode.RES_TIME_PHANTOM
         && mode != TerminusLiquidGlassPass.DebugPreviewMode.RES_VOID_ZONE
         && mode != TerminusLiquidGlassPass.DebugPreviewMode.RES_ECHO_CHAIN
         && mode != TerminusLiquidGlassPass.DebugPreviewMode.RES_HARMONIC) {
         TerminusCausalField.INSTANCE.resetSessionImmediate();
         TerminusResonanceVfxRenderer.INSTANCE.invalidatePastSnapshot();
         TerminusCausalHistory.INSTANCE.clearDebugEchoPreview();
         TerminusBlueprintInspector.INSTANCE.clearDebugFocusOverride();
      }
      source.sendSuccess(() -> Component.literal("[Terminus] Tooltip preview -> " + mode.name()), false);
      return 1;
   }
}
