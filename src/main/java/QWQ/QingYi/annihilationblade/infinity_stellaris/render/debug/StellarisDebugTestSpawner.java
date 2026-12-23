package QWQ.QingYi.annihilationblade.infinity_stellaris.render.debug;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.render_engine.gl.SkyRenderBudget;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.GpuTimer;
import QWQ.QingYi.annihilationblade.render_engine.HandPostPass;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.capture.ProceduralAssets;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.capture.RuneCache;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import QWQ.QingYi.annihilationblade.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.vacuum.BlackHoleFx;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.CelestialNebulaDomePass;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.cutscene.CinematicSkyPass;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.curvature.CurvatureCollapseFx;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.curvature.CurvatureDomainFx;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.entropy.EntropyHeatDeathFx;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.entropy.EntropyStackFx;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.gamma_burst.GammaBurstFx;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.presence.PresenceFx;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.star_sea.StarSeaVeilManager;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.cutscene.StellarisCloudHolePass;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.cutscene.StellarisCutsceneController;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.StellarisEntityMeshCapture;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.presence.StellarisPresenceController;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.StellarisSlashTrailManager;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.string_cut.StringCutFx;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.vacuum.VacuumAftermathFx;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.vacuum.VacuumCollapseFx;
import QWQ.QingYi.annihilationblade.render_engine.audio.AudioSilencer;
import QWQ.QingYi.annihilationblade.render_engine.audio.AudioEngine;
import QWQ.QingYi.annihilationblade.render_engine.audio.StellarisAudioBank;
import QWQ.QingYi.annihilationblade.render_engine.particles.TboShaders;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.ui.LiquidGlassTooltipPass;
import javax.annotation.Nullable;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/**
 * 星穹引擎 `/stellaris debug test <mode> [subMode]` 全场景沙盒演播派发器（自 {@link StellarisDebugCommand} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class StellarisDebugTestSpawner {
   @Nullable private static AudioEngine.Handle debugAudioHandle;

   private StellarisDebugTestSpawner() {
   }

   static void stopDebugAudio() {
      if (debugAudioHandle != null) {
         debugAudioHandle.fadeOutAndStop(0.08F);
         debugAudioHandle = null;
      }
   }

   static int spawnTest(String modeArg, String subModeArg) {
      Minecraft mc = Minecraft.getInstance();
      Player player = mc.player;
      if (player == null) {
         return 0;
      }
      if ("tooltip".equalsIgnoreCase(modeArg)) {
         String sub = subModeArg != null ? subModeArg.trim().toLowerCase(Locale.ROOT) : "dual";
         LiquidGlassTooltipPass.DebugPreviewMode targetMode = switch (sub) {
            case "off", "stop", "none" -> LiquidGlassTooltipPass.DebugPreviewMode.OFF;
            case "compact", "single" -> LiquidGlassTooltipPass.DebugPreviewMode.COMPACT;
            case "pinned", "pin", "ripple" -> LiquidGlassTooltipPass.DebugPreviewMode.PINNED;
            case "pure", "clean" -> LiquidGlassTooltipPass.DebugPreviewMode.PURE;
            case "art", "hand", "bhart" -> LiquidGlassTooltipPass.DebugPreviewMode.ART;
            case "classic", "legacy", "old" -> LiquidGlassTooltipPass.DebugPreviewMode.CLASSIC;
            case "law_curvature", "curvature" -> LiquidGlassTooltipPass.DebugPreviewMode.LAW_CURVATURE;
            case "law_string", "string" -> LiquidGlassTooltipPass.DebugPreviewMode.LAW_STRING;
            case "law_entropy", "entropy" -> LiquidGlassTooltipPass.DebugPreviewMode.LAW_ENTROPY;
            case "law_gamma", "gamma" -> LiquidGlassTooltipPass.DebugPreviewMode.LAW_GAMMA;
            case "law_vacuum", "vacuum" -> LiquidGlassTooltipPass.DebugPreviewMode.LAW_VACUUM;
            default -> LiquidGlassTooltipPass.DebugPreviewMode.DUAL;
         };
         LiquidGlassTooltipPass.INSTANCE.setDebugPreviewMode(targetMode);
         if (targetMode == LiquidGlassTooltipPass.DebugPreviewMode.OFF) {
            StellarisDebugCommand.sendMsg("§b[Stellaris] §7已关闭掌中观测终端实景悬浮预览。");
         } else {
            StellarisDebugCommand.sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已开启掌中观测终端实景悬浮预览（模式=§f%s§a · %s）；支持 law_curvature/law_string/law_entropy/law_gamma/law_vacuum 循环直演（输入 tooltip off 关闭）！",
               targetMode.name(),
               LiquidGlassTooltipPass.INSTANCE.statusSummary()
            ));
         }
         return 1;
      }
      if ("audio".equalsIgnoreCase(modeArg)) {
         String cue = subModeArg != null ? subModeArg.trim().toLowerCase(Locale.ROOT) : "";
         if (cue.isEmpty() || "status".equals(cue)) {
            StellarisAudioBank.ensurePreloadedAsync();
            EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
            StellarisDebugCommand.sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris Audio] §f%s §7| 过场模式=§e%s §7| 配乐/铺底音量=§a%.0f%%",
               StellarisAudioBank.statusTag(),
               cfg.saCutsceneAudioMode().name(),
               cfg.saCutsceneScoreVolume() * 100.0F
            ));
            StringBuilder slots = new StringBuilder("§7预留槽位：");
            for (String name : StellarisAudioBank.allCueNames()) {
               if (StellarisAudioBank.isReservedSlot(name)) {
                  boolean ok = StellarisAudioBank.hasClip(name);
                  slots.append(ok ? "§a" : "§8").append(name);
                  if (ok) {
                     slots.append(String.format(Locale.ROOT, "(%.1fs)", StellarisAudioBank.clipDurationSeconds(name)));
                  } else {
                     slots.append("(空)");
                  }
                  slots.append(" §7");
               }
            }
            StellarisDebugCommand.sendMsg(slots.toString());
            StellarisDebugCommand.sendMsg("§7用法：/stellaris debug test audio <cueName|stop|status>（放入新 .ogg 后按 F3+T 热重载即可试听）");
            return 1;
         }
         if ("stop".equals(cue)) {
            stopDebugAudio();
            StellarisDebugCommand.sendMsg("§b[Stellaris Audio] §7已停止当前试听音轨。");
            return 1;
         }
         if (!StellarisAudioBank.isKnownCue(cue)) {
            StellarisDebugCommand.sendMsg("§c[Stellaris Audio] 未知槽位名: " + cue + "（请用 Tab 补全或输入 status 查看清单）");
            return 0;
         }
         stopDebugAudio();
         boolean loop = StellarisAudioBank.isLoopingByDefault(cue);
         AudioEngine.Handle h = StellarisAudioBank.playHeadless(cue, 0.90F, 1.0F, loop);
         if (h == null || h.isStopped()) {
            StellarisDebugCommand.sendMsg("§e[Stellaris Audio] 槽位 §f" + cue + ".ogg §e当前未放置素材（路径：assets/annihilationblade/sounds/stellaris/" + cue + ".ogg）。");
            return 0;
         }
         debugAudioHandle = h;
         StellarisDebugCommand.sendMsg(String.format(
            Locale.ROOT,
            "§b[Stellaris Audio] §a正在试听 §f%s.ogg §7(%.2fs%s，输入 audio stop 停止)",
            cue,
            StellarisAudioBank.clipDurationSeconds(cue),
            loop ? ", 循环" : ""
         ));
         return 1;
      }
      if ("cutscene".equalsIgnoreCase(modeArg)) {
         String sub = subModeArg != null ? subModeArg.trim().toLowerCase(Locale.ROOT) : "";
         if ("stop".equals(sub) || "cancel".equals(sub)) {
            if (StellarisCutsceneController.INSTANCE.isActive()) {
               StellarisCutsceneController.INSTANCE.requestSkip();
               StellarisDebugCommand.sendMsg("§b[Stellaris] §a已请求平滑跳过当前导演过场（画面黑丝绒退场 + 音轨平滑淡出）。");
            } else {
               StellarisDebugCommand.sendMsg("§b[Stellaris] §7当前无正在播放的导演过场。");
            }
            return 1;
         }
         if ("live".equals(sub)) {
            if (mc.level == null) {
               return 0;
            }
            double cfgRad = ModConfig.COMMON.infinityStellaris.vacuumDecay.zoneRadius.getValue();
            float rad = (float)Math.max(16.0, Math.min(96.0, cfgRad));
            VacuumCollapseFx fx = VacuumCollapseFx.createShowcase(mc.level, player.position(), rad, player.getId(), VacuumCollapseFx.ShowcaseMode.LIVE, 0, false);
            EngineManager.add(fx);
            StellarisDebugCommand.sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已启动端到端 28.0s 双栖实战联调（0~44t 真 3D 导演特写/俯瞰/冲云 → 44~420t 四幕深空光追[含虫洞与异宇宙真空衰变] + 406t 捕获预热 → 420t 无缝回场齐射与 510t 最终清算 · Env=%s）！",
               fx.environmentKind().tag
            ));
            StellarisDebugCommand.sendMsg("§7提示：过场期间按 ESC 可随时 0ms 归还视角与零爆音跳过；配置 stellaris_sa_cinematic_mode 可切换 EPIC_9S / SPACE_ONLY_9S / OFF。");
            return 1;
         }
         StellarisCutsceneController.EnvVariant env = switch (sub) {
            case "overworld" -> StellarisCutsceneController.EnvVariant.OVERWORLD_OPEN;
            case "cave" -> StellarisCutsceneController.EnvVariant.CAVE_ENCLOSED;
            case "nether" -> StellarisCutsceneController.EnvVariant.NETHER_CAVERN;
            case "end" -> StellarisCutsceneController.EnvVariant.END_VOID;
            default -> null;
         };
         long castSeed = (mc.level != null ? mc.level.getGameTime() : System.nanoTime()) ^ (player.getUUID().getLeastSignificantBits());
         boolean started;
         String label;
         if ("stage".equals(sub)) {
            started = StellarisCutsceneController.INSTANCE.startDebugStage(castSeed);
            label = "Act I/II 真 3D 导演机位×剑主特写×3D 舞台几何独立审片 (3.6s)";
         } else if ("spaceonly".equals(sub)) {
            started = StellarisCutsceneController.INSTANCE.startDebugSpaceOnly(env, castSeed);
            label = "纯深空四幕 23.0s 演练（零 3D 镜头接管）";
         } else if ("s1".equals(sub)) {
            started = StellarisCutsceneController.INSTANCE.startDebugS1(null, castSeed);
            label = "Act II S1 破云七星点燃×星球薄膜假真空相变泡慢赏 (5.4s)";
         } else if ("s2".equals(sub)) {
            started = StellarisCutsceneController.INSTANCE.startDebugS2(null, castSeed);
            label = "Act III S2 五大真实天体巡礼×尾段球形虫洞跃迁慢赏 (14.5s)";
         } else if ("decay".equals(sub) || "sanctum".equals(sub)) {
            started = StellarisCutsceneController.INSTANCE.startDebugDecay(null, castSeed);
            label = "Act IV 异宇宙真空衰变×3D 星系漏斗 AdS 大挤压×吞光死寂慢赏 (12.5s)";
         } else if ("s3".equals(sub)) {
            started = StellarisCutsceneController.INSTANCE.startDebugS3(null, castSeed);
            label = "Act V 卡冈图雅黑洞视界破壳创生×引力波环×喷流破极×掠飞慢赏 (8.5s)";
         } else if ("fast".equals(sub)) {
            started = StellarisCutsceneController.INSTANCE.startDebugFull(false, env, castSeed);
            label = "全五幕双栖实战原速 (23.0s：真 3D 前段 + 四幕深空 + 分幕声景)";
         } else {
            started = StellarisCutsceneController.INSTANCE.startDebugFull(true, env, castSeed);
            label = "全五幕双栖慢赏 (28.0s：真 3D 前段 + 四幕深空 + 分幕声景)";
         }
         if (!started) {
            StellarisDebugCommand.sendMsg("§c[Stellaris] 导演过场启动失败（请用 /stellaris debug status 检查引擎与 S1/S2/Sanctum/S3 着色器状态）。");
            return 0;
         }
         StellarisDebugCommand.sendMsg(String.format(
            Locale.ROOT,
            "§b[Stellaris] §a已启动双栖导演过场（模式=§f%s§a，维度变体=§e%s§a，按 §fESC §a零爆音瞬时跳过，按 F1 可截无字 2.39:1 壁纸）！",
            label,
            StellarisCutsceneController.INSTANCE.envVariant().tag
         ));
         StellarisDebugCommand.sendMsg("§7提示：可用 cutscene full|fast|spaceonly|stage|s1|s2|decay|sanctum|s3|live|overworld|cave|nether|end|stop 逐项审片。");
         return 1;
      }
      if ("vacuum_collapse".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_a1a2".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_a3a4".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_a5a7".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_live".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_aftermath".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_distant".equalsIgnoreCase(modeArg)
         || "vacuum_collapse_stress".equalsIgnoreCase(modeArg)) {
         if (mc.level == null) {
            return 0;
         }
         String resolvedSub = subModeArg != null ? subModeArg.trim().toLowerCase(Locale.ROOT) : "";
         if ("vacuum_collapse_a1a2".equalsIgnoreCase(modeArg)) {
            resolvedSub = "a1a2";
         } else if ("vacuum_collapse_a3a4".equalsIgnoreCase(modeArg)) {
            resolvedSub = "a3a4";
         } else if ("vacuum_collapse_a5a7".equalsIgnoreCase(modeArg)) {
            resolvedSub = "a5a7";
         } else if ("vacuum_collapse_live".equalsIgnoreCase(modeArg)) {
            resolvedSub = "live";
         } else if ("vacuum_collapse_aftermath".equalsIgnoreCase(modeArg)) {
            resolvedSub = "aftermath";
         } else if ("vacuum_collapse_distant".equalsIgnoreCase(modeArg)) {
            resolvedSub = "distant";
         } else if ("vacuum_collapse_stress".equalsIgnoreCase(modeArg)) {
            resolvedSub = "stress";
         }

         if ("cancel".equals(resolvedSub)) {
            int cancelled = VacuumCollapseFx.cancelAllActive();
            if (cancelled > 0) {
               StellarisDebugCommand.sendMsg("§b[Stellaris] §a已触发 §f" + cancelled + " §a座活跃 SA 进入 16t 冻结平滑打断退场（7 路外界音效瞬时还原、绝不生成长余韵、零残留闪爆）！");
            } else {
               StellarisDebugCommand.sendMsg("§b[Stellaris] §7当前无运行中的 SA 实例可供打断测试（如需立即清空余韵请用 /stellaris debug clear）。");
            }
            return 1;
         }

         double cfgRad = ModConfig.COMMON.infinityStellaris.vacuumDecay.zoneRadius.getValue();
         float rad = (float)Math.max(16.0, Math.min(96.0, cfgRad));
         if ("distant".equals(resolvedSub)) {
            Vec3 look = player.getLookAngle();
            Vec3 horiz = new Vec3(look.x, 0.0, look.z);
            if (horiz.lengthSqr() < 1.0E-4) {
               horiz = new Vec3(0.0, 0.0, 1.0);
            } else {
               horiz = horiz.normalize();
            }
            Vec3 farPos = player.position().add(horiz.scale(180.0));
            VacuumCollapseFx fx = VacuumCollapseFx.createShowcase(mc.level, farPos, rad, player.getId(), VacuumCollapseFx.ShowcaseMode.LIVE, 0, true);
            EngineManager.add(fx);
            StellarisDebugCommand.sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已于前方 180m 处生成「远景旁观光声双拍测试场」（半径 %.0fm · 184t 原速 + 30s/75s 余韵 · Env=%s）！",
               rad, fx.environmentKind().tag
            ));
            StellarisDebugCommand.sendMsg("§7远景观察要点：直视前方地平线观察 10~14m 巨型黑洞与 140m 冲天双极喷流、100m 旋涡星系盘；留意 134t 先闪现刺眼蓝白光裂，随后延迟约 1.35s（27t @ 160m/s）音速拍次低频重力轰鸣与耳鸣余韵袭来，结束后天际残留轻盈上升电离气丝与 75s 漂移云洞伤疤！");
            return 1;
         }

         if ("stress".equals(resolvedSub)) {
            Vec3 base = player.position();
            VacuumCollapseFx fx0 = VacuumCollapseFx.createShowcase(mc.level, base, rad, player.getId(), VacuumCollapseFx.ShowcaseMode.SLOW_FULL, 0);
            VacuumCollapseFx fx1 = VacuumCollapseFx.createShowcase(mc.level, base.add(38.0, 0.0, 18.0), rad, player.getId(), VacuumCollapseFx.ShowcaseMode.SLOW_FULL, 72);
            VacuumCollapseFx fx2 = VacuumCollapseFx.createShowcase(mc.level, base.add(-38.0, 0.0, -18.0), rad, player.getId(), VacuumCollapseFx.ShowcaseMode.SLOW_FULL, 204);
            EngineManager.add(fx0);
            EngineManager.add(fx1);
            EngineManager.add(fx2);
            StellarisDebugCommand.sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成「3 座并发 SA 错峰压测场」（半径 %.0fm · Env=%s cl=%.0fm · 同步演播开场/黑洞/倒吸阶段）！",
               rad,
               fx0.environmentKind().tag,
               fx0.ceilingClearance()
            ));
            StellarisDebugCommand.sendMsg("§7并发检查：观察 HUD 中 SkyB 负载≈3.0 自动降载、最近黑洞与 WorldCapture 1:1 锁定无错位、独立余韵并发封顶 2 座且最旧座平滑淡出；可随时执行 /stellaris debug test vacuum_collapse cancel 检验全体 16t 平滑冻结退场！");
            return 1;
         }

         VacuumCollapseFx.ShowcaseMode mode;
         if ("live".equals(resolvedSub)) {
            mode = VacuumCollapseFx.ShowcaseMode.LIVE;
         } else if ("aftermath".equals(resolvedSub)) {
            mode = VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH;
         } else if ("a1a2".equals(resolvedSub)) {
            mode = VacuumCollapseFx.ShowcaseMode.FAST_A1A2;
         } else if ("a3a4".equals(resolvedSub)) {
            mode = VacuumCollapseFx.ShowcaseMode.FAST_A3A4;
         } else if ("a5a7".equals(resolvedSub)) {
            mode = VacuumCollapseFx.ShowcaseMode.FAST_A5A7;
         } else {
            mode = VacuumCollapseFx.ShowcaseMode.SLOW_FULL;
         }
         VacuumCollapseFx fx = VacuumCollapseFx.createShowcase(mc.level, player.position(), rad, player.getId(), mode);
         EngineManager.add(fx);
         String envHint = String.format(Locale.ROOT, "Env=%s cl=%.0fm", fx.environmentKind().tag, fx.ceilingClearance());
         if (mode == VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH) {
            StellarisDebugCommand.sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成「直跳 134t 终幕 → 30s 四级长余韵 & 75s 云洞伤疤」演示场景（半径 %.0fm · %s）！",
               rad, envHint
            ));
            StellarisDebugCommand.sendMsg("§7余韵观察：约 4.3s 演播完死寂→光音双拍终幕→168t 无缝交接 VacuumAftermathFx：细赏底部余韵注脚与深空循环音、拂晓式天空退回/轻盈上升电离气丝/双向星尘/冷黑曜焦痕冷却、30s 三阶段视差深渊陨坑闭合与 8 芒星光晶钟、75s 9步低耗漂移云洞伤疤！");
         } else if (mode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2) {
            StellarisDebugCommand.sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成 SA「夺夜星图 × 清透真空泡/云洞开天」慢放场景（半径 %.0fm · 180t / 9s · %s）！",
               rad, envHint
            ));
            StellarisDebugCommand.sendMsg("§7提示：细赏顶部极简天文幕标、无粉紫纯深空星海穹顶（高空低头零日落漏色）、清爽深空星图大地（无体素描边/无 PCB 杂线）与 12~36t 迅速膨胀清透冰白薄膜真空泡！");
         } else if (mode == VacuumCollapseFx.ShowcaseMode.FAST_A5A7) {
            StellarisDebugCommand.sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成 SA「真空倒吸死寂凝滞 × 光音双拍七重星穹特效 × 168t 独立长余韵交接」慢放场景（半径 %.0fm · 260t / 13s + 30s/75s 余韵 · %s）！",
               rad, envHint
            ));
            StellarisDebugCommand.sendMsg("§7终幕观察：黑洞蓝青再入激波坠地→42 枚黑曜冰晶倒灌 + OGG 倒吸于 545t 硬切→5t 分通道静音 + 粒子 0.05× 空中凝滞→550t 光速拍（韦布 8 芒星核/100m 旋涡星系盘/140m 双极喷流/85m 浑天环/54 晶刃/24 活体 Voronoi/<=8m 低贴地冰雾压波）→音速拍次低频重力轰鸣 + 3s 耳鸣回升→584t 无缝交接 30s 独立长余韵！");
         } else if (mode == VacuumCollapseFx.ShowcaseMode.FAST_A3A4) {
            StellarisDebugCommand.sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成 SA「巨型黑洞外刻度环 + 64m 满域星矢天雷与七星连线」慢放场景（半径 %.0fm · 240t / 12s · %s）！",
               rad, envHint
            ));
            StellarisDebugCommand.sendMsg("§7中幕观察：10~14m 巨型史瓦西黑洞外挂超细中空天文刻度环（不含发白主法阵盘与雾幕）、外推纯冷色双层极光、14 波 1m 级巨型 3D 星矢 + 64m 满域斐波那契蓝噪天雷流星雨 + 90~100t 七星星座激光收敛！");
         } else if (mode == VacuumCollapseFx.ShowcaseMode.SLOW_FULL) {
            StellarisDebugCommand.sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成 SA「真空衰变·坍缩」全流程慢放场景（半径 %.0fm · 19s 主剧 + 30s/75s 独立余韵 · %s）！",
               rad, envHint
            ));
            StellarisDebugCommand.sendMsg("§70~8.5s（前中段）：极简天文幕标、无粉紫星海夺夜、清爽星图大地、清透真空泡、10~14m 巨型黑洞外刻度环、14 波巨型星矢、满域天雷与七星连线。");
            StellarisDebugCommand.sendMsg("§78.5~19.0s（终幕→168t 交接）：倒吸硬切→5t 粒子凝滞死寂→134t 光速/音速双拍七重特效→168t 零跳变交接 30s 主余韵与 75s 漂移云洞伤疤！（可用 vacuum_collapse cancel 测打断不生成余韵）");
         } else {
            StellarisDebugCommand.sendMsg(String.format(
               Locale.ROOT,
               "§b[Stellaris] §a已生成 SA「真空衰变·坍缩」600t 原速实战 + 30s 余韵全景场（半径 %.0fm · 30.0s 实战 + 余韵 · %s）！",
               rad, envHint
            ));
            StellarisDebugCommand.sendMsg("§7提示：全 600t 原速双栖声画同步（0~460t 23.0s 跨宇宙五幕过场 + 460~600t 7.0s 回场高潮与 550t 最终清算 + 584t 独立余韵交接）；可用 /stellaris debug test vacuum_collapse [full|live|aftermath|distant|a1a2|a3a4|a5a7|stress|cancel] 切换专项模式。");
         }
         return 1;
      }
      if ("curvature_collapse".equalsIgnoreCase(modeArg)) {
         if (mc.level == null) {
            return 0;
         }
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         CurvatureCollapseFx.spawnShowcase(mc.level, player.position(), horiz);
         StellarisDebugCommand.sendMsg("§b[Stellaris] §a已于前方 9~16 格生成 SE4「三虫洞重叠防互吞 × 2D Verlet 物理曲率波纹」慢放演示场景！");
         StellarisDebugCommand.sendMsg("§7防互吞二次透镜观察：观察远/中/近 3 座重叠虫洞按由远及近局部回拷乒乓渲染，近虫洞真实二次弯曲远虫洞爱因斯坦环零吞噬；可站于方块柱边检查三重深度零前景鬼影！");
         StellarisDebugCommand.sendMsg("§7崩断压波与物理干涉观察：3 虫洞依次崩断触发光敏安全冲击帧 + 3D 球形切地交线压波壳 + Stage 4c GPU 2D Verlet 三波源叠加干涉波纹与 RGB 柯西色散（转头不粘屏，衰减后自动休眠 0 耗时）！");
         return 1;
      }
      if ("curvature".equalsIgnoreCase(modeArg)) {
         if (mc.level == null) {
            return 0;
         }
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         Vec3 showcaseCenter = player.position().add(horiz.scale(15.0));
         EngineManager.add(CurvatureDomainFx.createDebugShowcase(mc.level, showcaseCenter, horiz, 14.0F));
         StellarisDebugCommand.sendMsg("§b[Stellaris] §a已于前方 15 格生成 SE4「曲率撕裂」全景演示场景（半径 14m · 持续 25s · 5 座 1~4 层完整重力井）！");
         StellarisDebugCommand.sendMsg("§7真 3D 漏斗观察：走近 5 座不同应力井旁俯视 64×64 爱因斯坦橡胶膜下陷曲面（-1.55m→-4.65m）、4×4 地形起伏贴合、共享 D24 前后壁硬件真自遮挡与喉底旋转光子环；隔墙/山坡观察检验双深度零穿墙！");
         StellarisDebugCommand.sendMsg("§7囚笼与双层时膨观察：检验目标胸腹双交叉倾斜自旋 3D 约束环（4 段离散应力弧 + 4 方位锁扣 + 虹吸丝带）、层 A 前导冷青蓝移/滞后多普勒红移 3D 活体量子时间切片，以及层 B Stage 4b 1.5/255 死区局部历史帧时间重投影（走入泡内/站于井旁检验施法者 100% 清澈零拖影）！");
         return 1;
      }
      if ("gamma_burst".equalsIgnoreCase(modeArg)) {
         if (mc.level == null) {
            return 0;
         }
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         Vec3 approxTarget = player.position().add(horiz.scale(14.0));
         double rad = ModConfig.COMMON.infinityStellaris.gammaThunderburst.radius.getValue();
         GammaBurstFx.spawnShowcase(mc.level, approxTarget, rad);
         StellarisDebugCommand.sendMsg("§b[Stellaris] §a已于前方 14 格生成 SE3「伽马霆爆」完整天基轨道炮双幕演示场景！");
         StellarisDebugCommand.sendMsg("§7第 1 幕（慢赏 48t 预警 + 70t 贯地 + 80t 余韵 = 9.9s）：贯地首拍验 GAMMA_IMPACT 冲击帧 / 10-tap 径向模糊 / FOV 冲压；贯地期验白热实心柱、octLod 6 道 3D 体积闪电（近锐远稳/绕柱穿插）与 Far-Face-Only 翻卷电离尘浪（可直步走入）；余韵 4s 请走近炮坑正上方俯视与绕圈——验零方块破坏 3D 视差阶梯黑曜岩壁与无底星海、非 Voronoi 黑体冷却熔裂纹（冰青→电紫→暗绯红）、冷却电路余晖、高空扭曲电离残云柱及维度缝合闭合！");
         StellarisDebugCommand.sendMsg("§7第 2 幕（随后自动续播实战 12t/18t/36t 原速节奏）：检验真实战斗高张力节拍、洞穴/下界/浅水河床适配与余韵自然收尾。");
         return 1;
      }
      if ("string_cut".equalsIgnoreCase(modeArg)) {
         if (mc.level == null) {
            return 0;
         }
         Vec3 eyeOrigin = player.getEyePosition().subtract(0.0, 0.28, 0.0);
         Vec3 look = player.getLookAngle().normalize();
         StringCutFx.spawnShowcase(mc.level, eyeOrigin, look);
         StellarisDebugCommand.sendMsg("§b[Stellaris] §a已生成 SE2「真·物理宇宙弦切」双幕演示场景！");
         StellarisDebugCommand.sendMsg("§7第 1 幕（慢赏 48t = 2.4s，7~36m 纵深 5 组目标）：检验贯穿天地 1.5px 奇点针芯 + 尺度 2 强反色伪真空裂缝、景深比例 Gott 无畸变锥形双像、Kaiser–Stebbins 冷暖断层、尖锐扭结高速反射、3D 地形/实体交点火花；48t 瞬间演播 < O > 拓扑重连 + 光敏安全冲击帧 + 带 Cusp 尖点爆发的解析 3D 闭合弦环 + 四极（+/×）透明引力波涟漪 + 4 瓣刚体滑移碎裂。");
         StellarisDebugCommand.sendMsg("§7第 2 幕（随后自动续播实战 9t = 0.45s +34° 斜斩）：检验真实战斗撕裂空间的高张力节奏。");
         return 1;
      }
      if ("heat_death".equalsIgnoreCase(modeArg)) {
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         Vec3 right = new Vec3(-horiz.z, 0.0, horiz.x);
         Vec3 base = player.position().add(horiz.scale(5.2));
         Vec3 liveFeet = base.add(right.scale(-1.6));
         Vec3 proxyFeet = base.add(right.scale(1.8));

         LivingEntity sampleTarget = null;
         if (mc.level != null) {
            AABB searchBox = player.getBoundingBox().inflate(14.0);
            List<LivingEntity> nearby = mc.level.getEntitiesOfClass(LivingEntity.class, searchBox, e -> e != player && e.isAlive());
            nearby.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
            if (!nearby.isEmpty()) {
               sampleTarget = nearby.get(0);
            }
         }
         LivingEntity captureSource = sampleTarget != null ? sampleTarget : player;
         long seedA = System.nanoTime();
         long seedB = seedA ^ 0x4EA7D3A77F1EL;
         int maxMarks = Math.max(4, ModConfig.COMMON.infinityStellaris.entropyDissolution.entropyMarks.getValue());

         StellarisEntityMeshCapture.CapturedMesh liveMesh = StellarisEntityMeshCapture.captureOrProxy(
            captureSource, captureSource.getBbWidth(), captureSource.getBbHeight(), seedA
         );
         StellarisEntityMeshCapture.CapturedMesh proxyMesh = StellarisEntityMeshCapture.createCrystalProxy(
            0.95F, 2.25F, player.getYRot() + 180.0F, seedB
         );

         EngineManager.add(EntropyHeatDeathFx.createShowcase(liveFeet, liveMesh, -9501, maxMarks, seedA, false));
         EngineManager.add(EntropyHeatDeathFx.createShowcase(proxyFeet, proxyMesh, -9502, maxMarks, seedB, false));
         StellarisDebugCommand.sendMsg(String.format(
            Locale.ROOT,
            "§b[Stellaris] §a已于前方 5.2 格生成 SE1 满层「热寂归零」双泡合批终幕演示场景（左=真实抓拍 %s [%d tris]，右=Boss 晶化代理 [%d tris]）！",
            captureSource.getName().getString(),
            liveMesh.triCount,
            proxyMesh.triCount
         ));
         StellarisDebugCommand.sendMsg("§7提示：0~6t 锁纯白 0.00 K 标尺收紧 + 热寂泡抽色/薄膜折射/地面墙面寒霜焦散；t=6t 心脏 4/8 芒星芒与水平视界薄盘爆发；6~24t 3D Voronoi 晶裂剥离 + 冰骸 Starlink 星座连线。");
         return 1;
      }
      if ("entropy_stack".equalsIgnoreCase(modeArg)) {
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         Vec3 right = new Vec3(-horiz.z, 0.0, horiz.x);
         Vec3 base = player.position().add(horiz.scale(5.5));
         Vec3[] targets = new Vec3[]{
            base.add(right.scale(-2.8)),
            base,
            base.add(right.scale(2.8))
         };
         Vec3 handPos = player.getEyePosition().add(look.normalize().scale(0.85)).subtract(0.0, 0.25, 0.0);
         int maxMarks = Math.max(4, ModConfig.COMMON.infinityStellaris.entropyDissolution.entropyMarks.getValue());
         EntropyStackFx.spawnDebugShowcase(handPos, targets, maxMarks);
         StellarisDebugCommand.sendMsg("§b[Stellaris] §a已于前方 5.5 格生成 SE1「熵增蚀解」三阶全息标尺演示场景（13s 自动阶梯滚字 10^7 K → 10^3 K → 0.00 K + 星河虹吸丝带）！");
         StellarisDebugCommand.sendMsg("§7提示：观察极夜暗核托底环在白昼下的对比度、72刻度陀螺环随熵增收紧骤缓、科学计数法 0.25s 急坠滚字及 BladePhase 变色联动。");
         return 1;
      }
      if ("shatter".equalsIgnoreCase(modeArg)) {
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         Vec3 right = new Vec3(-horiz.z, 0.0, horiz.x);
         Vec3 base = player.position().add(horiz.scale(4.6));
         Vec3 leftFeet = base.add(right.scale(-1.55));
         Vec3 rightFeet = base.add(right.scale(1.55));

         LivingEntity sampleTarget = null;
         if (mc.level != null) {
            AABB searchBox = player.getBoundingBox().inflate(12.0);
            List<LivingEntity> nearby = mc.level.getEntitiesOfClass(LivingEntity.class, searchBox, e -> e != player && e.isAlive());
            nearby.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
            if (!nearby.isEmpty()) {
               sampleTarget = nearby.get(0);
            }
         }
         LivingEntity captureSource = sampleTarget != null ? sampleTarget : player;
         long seed = System.nanoTime();
         StellarisEntityMeshCapture.CapturedMesh liveMesh = StellarisEntityMeshCapture.captureOrProxy(
            captureSource, captureSource.getBbWidth(), captureSource.getBbHeight(), seed
         );
         StellarisEntityMeshCapture.CapturedMesh proxyMesh = StellarisEntityMeshCapture.createCrystalProxy(
            0.95F, 2.25F, player.getYRot() + 180.0F, seed ^ 0x5A17C0DEL
         );
         EngineManager.add(new StellarisShatterShowcaseFx(liveMesh, proxyMesh, leftFeet, rightFeet));
         StellarisDebugCommand.sendMsg(String.format(
            Locale.ROOT,
            "§b[Stellaris] §a已生成独立 3D 活体碎解双模演示场景（左=真实抓拍 %s [%d tris, proxy=%s]，右=Boss 晶化代理 [%d tris]）！",
            captureSource.getName().getString(),
            liveMesh.triCount,
            liveMesh.proxy ? "YES" : "NO",
            proxyMesh.triCount
         ));
         StellarisDebugCommand.sendMsg("§7提示：前 4 秒演示 SE1 FROST_CRACK 3D Voronoi 晶脉冻结晶裂剥离，后 4 秒切换 SE2 STRING_SLICE 双斜切 4 块刚体滑移崩解。");
         return 1;
      }
      if ("blackhole".equalsIgnoreCase(modeArg)) {
         Vec3 eye = player.getEyePosition();
         Vec3 look = player.getLookAngle().normalize();
         Vec3 pos = eye.add(look.scale(14.0)).add(0.0, 2.2, 0.0);
         EngineManager.add(BlackHoleFx.createShowcase(pos));
         StellarisDebugCommand.sendMsg("§b[Stellaris] §a已于前方 14 格生成史瓦西黑洞完整体（含三轨世界捕获 + 3D 浮雕环 + 16k 绕行粒子/丝带）！");
         return 1;
      }
      if ("presence".equalsIgnoreCase(modeArg)) {
         Vec3 look = player.getLookAngle();
         Vec3 horiz = new Vec3(look.x, 0.0, look.z);
         if (horiz.lengthSqr() < 1.0E-4) {
            horiz = new Vec3(0.0, 0.0, 1.0);
         } else {
            horiz = horiz.normalize();
         }
         Vec3 feetPos = player.position().add(horiz.scale(3.8));
         // 让展示体面朝玩家，方便直接绕行 360° 检验三轴浑天仪、6 偏振观测翼、翼尖 TIR 晶核与 4 态切换
         float faceYaw = player.getYRot() + 180.0F;
         EngineManager.add(PresenceFx.createShowcase(feetPos, faceYaw, 260));
         StellarisDebugCommand.sendMsg("§b[Stellaris] §a已于前方 3.8 格生成浑天仪×6偏振观测翼×凸包星晶展示体（13s 内自动轮播 IDLE→SPRINT→HOVER→COMBAT）！");
         return 1;
      }
      if ("slash".equalsIgnoreCase(modeArg)) {
         Vec3 eye = player.getEyePosition();
         Vec3 look = player.getLookAngle().normalize();
         Vec3 pos = eye.add(look.scale(5.2));
         StellarisSlashTrailManager.INSTANCE.spawnShowcaseSlashes(pos, look);
         StellarisDebugCommand.sendMsg("§b[Stellaris] §a已于前方 5.2 格斩出 3 道多仰角双阶段复用星海刀光（检验 16 层星海切片 + 2×2 UV 雅可比切向空间折射）！");
         return 1;
      }
      if ("veil".equalsIgnoreCase(modeArg)) {
         Vec3 look = player.getLookAngle();
         StarSeaVeilManager.INSTANCE.spawnShowcaseVeil(player.position(), look);
         StellarisDebugCommand.sendMsg("§b[Stellaris] §a已于前方生成星海光幕综合演示场景（16s：织梭诞生→旋臂核球银河拱桥→噪声烧蚀 + 连斩星结 + 4 棱晶剑与命中冲击环）！");
         StellarisDebugCommand.sendMsg("§7提示：观察首 0.35s 织梭拉幕、暗尘裂谷 0.92 吸光与背光银边、3 股螺旋丝彗星头、轮廓边缘透镜折射与下方草地/崖壁星海焦散照明。");
         return 1;
      }

      StellarisDebugSandboxEffect.Mode mode;
      try {
         mode = StellarisDebugSandboxEffect.Mode.valueOf(modeArg.toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException ex) {
         StellarisDebugCommand.sendMsg("§c未知测试模式: " + modeArg + "（可用: vacuum_collapse, vacuum_collapse_a3a4, vacuum_collapse_live, curvature_collapse, curvature, gamma_burst, string_cut, heat_death, entropy_stack, shatter, blackhole, presence, slash, veil, optics, relief, scene, bloom, streak, godrays, impact_safe, impact_full, particles, silence, clouds）");
         return 0;
      }

      if (mode == StellarisDebugSandboxEffect.Mode.IMPACT_FULL) {
         StellarisDebugCommand.sendMsg("§e[Stellaris] §7当前冲击帧配置档位: §f" + ModConfig.CLIENT.stellarisEngine.impactFrames.getValue()
            + " §7| 光敏确认: §f" + ModConfig.CLIENT.stellarisEngine.fullImpactWarningAcknowledged.getValue()
            + "§7（需在配置切至 FULL 并勾选确认才解锁极性反转，否则自动安全回落 SAFE）");
      }

      Vec3 eye = player.getEyePosition();
      Vec3 look = player.getLookAngle().normalize();
      Vec3 pos = eye.add(look.scale(10.5));
      EngineManager.add(new StellarisDebugSandboxEffect(mode, pos));
      StellarisDebugCommand.sendMsg("§b[Stellaris] §a已于前方 10.5 格生成调试沙盒：§f" + mode.name());
      return 1;
   }
}
