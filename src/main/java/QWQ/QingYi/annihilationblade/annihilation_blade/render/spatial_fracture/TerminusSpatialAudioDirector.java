package QWQ.QingYi.annihilationblade.annihilation_blade.render.spatial_fracture;

import QWQ.QingYi.annihilationblade.render_engine.audio.AudioEngine;
import QWQ.QingYi.annihilationblade.render_engine.audio.AudioSilencer;
import QWQ.QingYi.annihilationblade.render_engine.audio.DimensionAcousticDirector;
import QWQ.QingYi.annihilationblade.render_engine.audio.TerminusAudioBank;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃 3.0 SA「空间破碎·万象裂隙」与四维超立方体空间专属维度声学导演（Step T5 / Step T6 外部母带版）。
 * <p>
 * <ul>
 *   <li>全链路接入 {@link TerminusAudioBank} 的 16 组 SA + 四维空间精选 {@code .ogg} 母带；</li>
 *   <li>采用「20.8s 立体声五幕主配乐铺底 + 每幕关键电影动作瞬态叠层 + Act IV 0.50s 绝对死寂双保险静音包络」架构；</li>
 *   <li>将 SA 战后 30~60s 余韵（{@code spatial_aftermath_drone}）与四维空间常驻氛围（{@code tesseract_interior_drone}）
 *       拆分为双独立句柄，互不抢占；</li>
 *   <li>支持 {@code ESC} 跳过 45ms 丝滑无爆音淡出，且任意单文件缺失时无痛回退原版复合声景。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusSpatialAudioDirector {
   @Nullable private static AudioEngine.Handle scoreHandle;
   @Nullable private static AudioEngine.Handle aftermathHandle;
   @Nullable private static AudioEngine.Handle tesseractDroneHandle;

   private TerminusSpatialAudioDirector() {
   }

   public static void onResourceReload() {
      stopAllImmediate();
   }

   /** ESC 跳过或过场自然结束时，45ms 丝滑无爆音淡出过场主配乐。 */
   public static void fadeOutCutsceneAudio() {
      if (scoreHandle != null) {
         scoreHandle.fadeOutAndStop(0.045F);
         scoreHandle = null;
      }
   }

   /** Act IV 336~346t 绝对死寂呼吸拍实时压低主配乐包络（配合母带 14.50~15.00s 精确硬切构成双保险）。 */
   public static void setScoreSilenceMask(float silenceMix01) {
      if (scoreHandle != null && !scoreHandle.isStopped()) {
         scoreHandle.setEnvelope(1.0F - Mth.clamp(silenceMix01, 0.0F, 1.0F));
      }
   }

   public static void stopAftermathDrone() {
      if (aftermathHandle != null) {
         aftermathHandle.fadeOutAndStop(0.35F);
         aftermathHandle = null;
      }
   }

   /** 启动 Step T5.5 四维超立方体空间专属 18s 无缝循环高维圣殿氛围音。 */
   public static void startTesseractDrone(float gain) {
      if (gain <= 0.04F) {
         return;
      }
      if (tesseractDroneHandle == null || tesseractDroneHandle.isStopped()) {
         AudioEngine.Handle h = TerminusAudioBank.playHeadless(
            "tesseract_interior_drone", Mth.clamp(gain * 0.56F, 0.08F, 0.72F), 1.0F, true, 0L
         );
         if (h != null) {
            tesseractDroneHandle = h;
         }
      }
   }

   public static void stopTesseractDrone() {
      if (tesseractDroneHandle != null) {
         tesseractDroneHandle.fadeOutAndStop(0.40F);
         tesseractDroneHandle = null;
      }
   }

   public static void stopAllImmediate() {
      if (scoreHandle != null) {
         scoreHandle.stopNow();
         scoreHandle = null;
      }
      if (aftermathHandle != null) {
         aftermathHandle.stopNow();
         aftermathHandle = null;
      }
      if (tesseractDroneHandle != null) {
         tesseractDroneHandle.stopNow();
         tesseractDroneHandle = null;
      }
   }

   /** Prologue 0t / 12t 双环黑曜主炮展开（0t 启主蓄能 Riser，12t 二环落锁清鸣避免双轨重叠）。 */
   public static void playRingOpen(Vec3 pos, boolean secondRing, float att) {
      if (att <= 0.04F) {
         return;
      }
      DimensionAcousticDirector.requestDimensionField(0.24F * att, 0.42F * att, 0.0F);
      if (!secondRing) {
         if (TerminusAudioBank.play3D("spatial_canon_charge", pos, 0.96F * att, 1.0F, 64.0, 220.0, 80L) != null) {
            return;
         }
      } else {
         if (TerminusAudioBank.play3D("echo_trace_lock", pos, 0.78F * att, 0.84F, 64.0, 220.0, 80L) != null) {
            return;
         }
      }
      playFallback(pos, att,
         SoundEvents.AMETHYST_BLOCK_CHIME, secondRing ? 1.55F : 1.35F, secondRing ? 1.06F : 0.66F,
         SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.05F, secondRing ? 1.24F : 0.82F);
   }

   /** Prologue 36t 临界吸气顿挫（低通闷响压境 + 卡钳锁紧）。 */
   public static void playChargeCompress(Vec3 pos, float att) {
      if (att <= 0.04F) {
         return;
      }
      DimensionAcousticDirector.requestDimensionField(0.82F * att, 0.64F * att, 0.14F * att);
      if (TerminusAudioBank.play3D("echo_trace_lock", pos, 0.74F * att, 1.28F, 64.0, 220.0, 60L) != null) {
         return;
      }
      playFallback(pos, att, SoundEvents.CROSSBOW_LOADING_END, 1.45F, 1.48F, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.55F, 1.82F);
   }

   /** Prologue 40t 暗芯主光束爆射。 */
   public static void playBeamFire(Vec3 pos, float att) {
      if (att <= 0.04F) {
         return;
      }
      DimensionAcousticDirector.requestDimensionField(0.35F * att, 0.58F * att, 0.05F * att);
      if (TerminusAudioBank.play3D("spatial_beam_fire", pos, 1.06F * att, 1.0F, 72.0, 260.0, 60L) != null) {
         return;
      }
      playFallback(pos, att, SoundEvents.WARDEN_SONIC_BOOM, 1.85F, 0.68F, SoundEvents.TRIDENT_THUNDER, 1.45F, 1.52F);
   }

   /** SPACE_ONLY 模式 0t 瞬时破界切入异空间音效（替代实景双环炮蓄能，避免音画错位）。 */
   public static void playSpaceOnlyEntry(Vec3 pos, float att) {
      if (att <= 0.04F) {
         return;
      }
      DimensionAcousticDirector.requestDimensionField(0.32F * att, 0.56F * att, 0.02F * att);
      if (TerminusAudioBank.playHeadless("spatial_screen_break", 0.96F * att, 1.04F, false, 60L) != null) {
         return;
      }
      playFallback(pos, att, SoundEvents.GLASS_BREAK, 1.85F, 0.68F, SoundEvents.END_PORTAL_SPAWN, 1.45F, 1.28F);
   }

   /** Prologue 46t 碎屏破界撞击 + 启动 20.80s 立体声五幕过场主配乐（不再受背景静音开关误锁）。 */
   public static void playScreenBreakAndStartScore(Vec3 pos, float att, boolean startScore) {
      if (att > 0.04F) {
         if (TerminusAudioBank.play3D("spatial_screen_break", pos, 1.05F * att, 1.0F, 72.0, 260.0, 60L) == null) {
            playFallback(pos, att, SoundEvents.GLASS_BREAK, 2.2F, 0.62F, SoundEvents.END_PORTAL_SPAWN, 1.85F, 1.32F);
         }
      }
      if (startScore) {
         startCutsceneScoreIfIdle();
      }
   }

   /** 供调试单幕直入或全流程过场确保主配乐启动。 */
   public static void startCutsceneScoreIfIdle() {
      if (scoreHandle != null && !scoreHandle.isStopped()) {
         return;
      }
      AudioEngine.Handle h = TerminusAudioBank.playHeadless("spatial_cutscene_score", 0.86F, 1.0F, false, 0L);
      if (h != null) {
         scoreHandle = h;
      }
   }

   /** Act IV 四拍片切刃断界居合连斩（1~3 拍凌厉递增，第 4 拍重墨巨刃低沉劈界！）。 */
   public static void playCutsceneKatanaBeat(int beatIdx) {
      float pitch = switch (beatIdx) {
         case 0 -> 0.98F;
         case 1 -> 1.06F;
         case 2 -> 1.15F;
         default -> 0.86F;
      };
      float gain = (beatIdx >= 3) ? 1.04F : 0.92F;
      if (TerminusAudioBank.playHeadless("spatial_katana_beat", gain, pitch, false, 20L) != null) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.level != null && mc.player != null) {
         playFallback(mc.player.position(), 0.96F, SoundEvents.PLAYER_ATTACK_SWEEP, 1.35F, 1.32F, SoundEvents.GLASS_BREAK, 1.15F, 1.48F);
      }
   }

   /**
    * 过场各幕关键电影瞬态音轨（与立体声主配乐 {@code spatial_cutscene_score.ogg} 协同叠层，
    * 确保十字斩镜群、高危告警、蓝图剃刀扫描、CRT 关机死寂、黑曜壁崩裂与 4D 魔方轰砸归体毫秒级刀锋咬合！）。
    */
   public static void playCutsceneActCue(int cueKind) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         return;
      }
      boolean hasScore = (scoreHandle != null && !scoreHandle.isStopped());
      Vec3 p = mc.player.position();
      switch (cueKind) {
         case 1 -> {
            // Act II 碎星终焉核揭幕：主配乐 4.6s 已自然切入科幻脉冲，仅无主配乐时补兜底提示音
            if (!hasScore) {
               playFallback(p, 0.92F, SoundEvents.BEACON_ACTIVATE, 1.15F, 0.52F, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.10F, 0.86F);
            }
         }
         case 2 -> {
            // Act III 中央现实格式化高危告警
            if (TerminusAudioBank.playHeadless("spatial_alert_cue", 0.94F, 1.0F, false, 120L) == null) {
               playFallback(p, 0.95F, SoundEvents.BEACON_POWER_SELECT, 1.20F, 1.85F, SoundEvents.UI_BUTTON_CLICK.value(), 0.72F, 0.65F);
            }
         }
         case 3 -> {
            // Act III 纯白剃刀蓝图格式化扫描
            if (TerminusAudioBank.playHeadless("spatial_blueprint_sweep", 0.96F, 1.0F, false, 120L) == null) {
               playFallback(p, 1.00F, SoundEvents.TRIDENT_RIPTIDE_1, 1.35F, 0.54F, SoundEvents.CONDUIT_ACTIVATE, 1.15F, 1.56F);
            }
         }
         case 4 -> {
            // Act IV CRT 显像管关机归零 + 0.50s 绝对死寂呼吸拍
            AudioSilencer.requestSilence(10);
            DimensionAcousticDirector.requestDimensionField(0.96F, 0.20F, 0.24F);
            if (TerminusAudioBank.playHeadless("void_crt_zero", 0.98F, 1.0F, false, 120L) == null) {
               playFallback(p, 0.92F, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), 1.10F, 1.66F, SoundEvents.AMETHYST_BLOCK_CHIME, 0.82F, 1.95F);
            }
         }
         case 5 -> playCutsceneKatanaBeat(0);
         case 6 -> {
            // Act V 多边形黑曜壁崩裂揭幕
            if (TerminusAudioBank.playHeadless("spatial_wall_shatter", 1.00F, 1.0F, false, 120L) == null) {
               playFallback(p, 1.00F, SoundEvents.WARDEN_SONIC_BOOM, 1.75F, 0.44F, SoundEvents.GLASS_BREAK, 1.65F, 0.58F);
            }
         }
         case 7 -> {
            // Act V 442.2t 巨型 4D 拓扑超立方体迎面轰砸眉心·神识归体巨震！
            DimensionAcousticDirector.requestDimensionField(0.45F, 0.65F, 0.04F);
            if (TerminusAudioBank.playHeadless("spatial_soul_slam", 1.08F, 1.0F, false, 120L) == null) {
               playFallback(p, 1.00F, SoundEvents.WARDEN_SONIC_BOOM, 2.10F, 0.52F, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, 1.45F, 0.72F);
               playFallback(p, 0.95F, SoundEvents.GLASS_BREAK, 1.95F, 0.76F, SoundEvents.TRIDENT_HIT_GROUND, 1.55F, 0.62F);
            }
         }
         case 8 -> {
            // Act I 尾段 106t 贯屏十字斩碎 3D 黑曜镜碑群并拨开碎片帷幕
            if (TerminusAudioBank.playHeadless("spatial_mirror_cleave", 0.96F, 1.0F, false, 120L) == null) {
               playFallback(p, 0.96F, SoundEvents.PLAYER_ATTACK_SWEEP, 1.45F, 1.18F, SoundEvents.GLASS_BREAK, 1.55F, 0.88F);
            }
         }
         default -> {
         }
      }
   }

   /** 实景 518~524t 绝对死寂呼吸拍。 */
   public static void triggerRealSilenceBeat(float att) {
      if (att >= 0.28F) {
         AudioSilencer.requestSilence(6);
         DimensionAcousticDirector.requestDimensionField(0.95F * att, 0.25F * att, 0.20F * att);
      }
   }

   /** 实景 524t 终极 64m 碎星超新星清算音速拍轰鸣（360m 远距衰减）+ 金属空间余韵。 */
   public static void playSupernovaBoom(Vec3 pos, float att) {
      if (att <= 0.04F) {
         return;
      }
      DimensionAcousticDirector.requestDimensionField(0.62F * att, 0.72F * att, 0.08F * att);
      if (TerminusAudioBank.play3D("spatial_supernova_boom", pos, 1.18F, 1.0F, 84.0, 360.0, 80L) != null) {
         return;
      }
      playFallback(pos, att, SoundEvents.WARDEN_SONIC_BOOM, 2.25F, 0.36F, SoundEvents.GENERIC_EXPLODE, 1.95F, 0.54F);
      playFallback(pos, att * 0.88F, SoundEvents.GLASS_BREAK, 2.15F, 0.44F, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.85F, 0.72F);
   }

   /** 30~60s 独立实景余韵无缝循环环境氛围。 */
   public static void startAftermathDrone(float att) {
      if (att <= 0.05F) {
         return;
      }
      if (aftermathHandle == null || aftermathHandle.isStopped()) {
         AudioEngine.Handle h = TerminusAudioBank.playHeadless(
            "spatial_aftermath_drone", Mth.clamp(0.46F * att, 0.06F, 0.58F), 1.0F, true, 0L
         );
         if (h != null) {
            aftermathHandle = h;
         }
      }
   }

   /** 余韵尾声 90% 空间伤疤拉链缝合晶钟。 */
   public static void playAftermathSealChime(Vec3 pos, float att) {
      stopAftermathDrone();
      if (att <= 0.04F) {
         return;
      }
      if (TerminusAudioBank.play3D("spatial_aftermath_seal", pos, 0.92F * att, 1.0F, 64.0, 220.0, 100L) != null) {
         return;
      }
      playFallback(pos, att, SoundEvents.AMETHYST_BLOCK_CHIME, 1.25F, 1.38F, SoundEvents.BEACON_DEACTIVATE, 0.78F, 1.55F);
   }

   private static void playFallback(
      Vec3 pos, float att, SoundEvent primary, float pVol, float pPitch,
      @Nullable SoundEvent layer, float lVol, float lPitch
   ) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null) {
         return;
      }
      float gain = Mth.clamp(att, 0.0F, 1.0F);
      Vec3 relay = relayNearCamera(mc, pos);
      mc.level.playLocalSound(relay.x, relay.y, relay.z, primary, SoundSource.PLAYERS, pVol * gain, pPitch, false);
      if (layer != null) {
         mc.level.playLocalSound(relay.x, relay.y, relay.z, layer, SoundSource.PLAYERS, lVol * gain, lPitch, false);
      }
   }

   private static Vec3 relayNearCamera(Minecraft mc, Vec3 worldPos) {
      if (mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
         return worldPos;
      }
      Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
      Vec3 delta = worldPos.subtract(cam);
      double dist = delta.length();
      return (dist > 14.0 && dist <= 96.0) ? cam.add(delta.scale(6.0 / dist)) : worldPos;
   }
}
