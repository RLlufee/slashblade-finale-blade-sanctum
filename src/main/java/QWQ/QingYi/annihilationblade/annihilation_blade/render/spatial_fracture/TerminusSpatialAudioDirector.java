package QWQ.QingYi.annihilationblade.annihilation_blade.render.spatial_fracture;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render_engine.audio.AudioEngine;
import QWQ.QingYi.annihilationblade.render_engine.audio.AudioSilencer;
import QWQ.QingYi.annihilationblade.render_engine.audio.DimensionAcousticDirector;
import QWQ.QingYi.annihilationblade.render_engine.audio.OggAudioLoader;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃 3.0 SA「空间破碎·万象裂隙」专属维度声学导演（Step T5 · 能力 B6）。
 * <p>
 * <ul>
 *   <li>优先热探测 {@code assets/annihilationblade/sounds/terminus/spatial_*.ogg}（Step T6 放入母带即可零代码生效），
 *       未放置外部素材时走高层次 EFX 空间滤镜 + 原版多轨精准卡点复合声景；</li>
 *   <li>过场期间同步接管 {@link AudioSilencer} 与 OpenAL EFX 低通/金属混响，并在 Act IV 死寂与实景 518~524t 死寂拍执行
 *       0ms 无爆音绝对静默呼吸拍；</li>
 *   <li>支持 {@code ESC} 跳过 40ms 丝滑无爆音淡出全部 SA 音轨。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusSpatialAudioDirector {
   private static final Map<String, OggAudioLoader.AudioClip> OGG_CACHE = new ConcurrentHashMap<>();
   private static final Map<String, Boolean> OGG_MISSING = new ConcurrentHashMap<>();

   @Nullable private static AudioEngine.Handle scoreHandle;
   @Nullable private static AudioEngine.Handle aftermathHandle;

   private TerminusSpatialAudioDirector() {
   }

   public static void onResourceReload() {
      stopAllImmediate();
      OGG_CACHE.clear();
      OGG_MISSING.clear();
   }

   /** ESC 跳过或异常终止时，40ms 丝滑无爆音淡出过场与余韵音轨。 */
   public static void fadeOutCutsceneAudio() {
      if (scoreHandle != null) {
         scoreHandle.fadeOutAndStop(0.045F);
         scoreHandle = null;
      }
   }

   public static void stopAftermathDrone() {
      if (aftermathHandle != null) {
         aftermathHandle.fadeOutAndStop(0.35F);
         aftermathHandle = null;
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
   }

   /** Prologue 0t / 12t 双环黑曜主炮展开。 */
   public static void playRingOpen(Vec3 pos, boolean secondRing, float att) {
      if (att <= 0.04F) {
         return;
      }
      DimensionAcousticDirector.requestDimensionField(0.24F * att, 0.42F * att, 0.0F);
      playCue("spatial_canon_charge", pos, att,
         SoundEvents.AMETHYST_BLOCK_CHIME, secondRing ? 1.55F : 1.35F, secondRing ? 1.06F : 0.66F,
         SoundEvents.RESPAWN_ANCHOR_CHARGE, 1.05F, secondRing ? 1.24F : 0.82F);
   }

   /** Prologue 36t 临界吸气顿挫（低通闷响压境）。 */
   public static void playChargeCompress(Vec3 pos, float att) {
      if (att <= 0.04F) {
         return;
      }
      DimensionAcousticDirector.requestDimensionField(0.82F * att, 0.64F * att, 0.14F * att);
      playFallback(pos, att, SoundEvents.CROSSBOW_LOADING_END, 1.45F, 1.48F, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.55F, 1.82F);
   }

   /** Prologue 40t 暗芯主光束爆射。 */
   public static void playBeamFire(Vec3 pos, float att) {
      if (att <= 0.04F) {
         return;
      }
      DimensionAcousticDirector.requestDimensionField(0.35F * att, 0.58F * att, 0.05F * att);
      playFallback(pos, att, SoundEvents.WARDEN_SONIC_BOOM, 1.85F, 0.68F, SoundEvents.TRIDENT_THUNDER, 1.45F, 1.52F);
   }

   /** Prologue 46t 碎屏破界撞击（启动过场多轨主配乐）。 */
   public static void playScreenBreakAndStartScore(Vec3 pos, float att, boolean startScore) {
      if (att > 0.04F) {
         playFallback(pos, att, SoundEvents.GLASS_BREAK, 2.2F, 0.62F, SoundEvents.END_PORTAL_SPAWN, 1.85F, 1.32F);
      }
      if (startScore && EngineConfigSnapshot.current().audioSilencingEnabled()) {
         OggAudioLoader.AudioClip clip = loadOptionalOgg("spatial_cutscene_score");
         if (clip != null) {
            if (scoreHandle != null) {
               scoreHandle.fadeOutAndStop(0.05F);
            }
            scoreHandle = AudioEngine.playExternalClip(clip, 0.90F, false);
         }
      }
   }

   /** 过场各幕卡点提示音（无外部主配乐时保证每幕切换、蓝图扫描、CRT 归零与 4 连居合均有刀锋般清晰的听觉冲击！）。 */
   public static void playCutsceneActCue(int cueKind) {
      if (scoreHandle != null && !scoreHandle.isStopped()) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         return;
      }
      Vec3 p = mc.player.position();
      switch (cueKind) {
         case 1 -> playFallback(p, 0.92F, SoundEvents.BEACON_ACTIVATE, 1.15F, 0.52F, SoundEvents.AMETHYST_BLOCK_RESONATE, 1.10F, 0.86F); // Act II 碎星核揭幕
         case 2 -> playFallback(p, 0.95F, SoundEvents.BEACON_POWER_SELECT, 1.20F, 1.85F, SoundEvents.UI_BUTTON_CLICK.value(), 0.72F, 0.65F); // Act III 高危告警
         case 3 -> playFallback(p, 1.00F, SoundEvents.TRIDENT_RIPTIDE_1, 1.35F, 0.54F, SoundEvents.CONDUIT_ACTIVATE, 1.15F, 1.56F); // Act III 蓝图剃刀扫描
         case 4 -> {
            // Act IV CRT 关机归零 + 绝对死寂呼吸拍
            AudioSilencer.requestSilence(10);
            DimensionAcousticDirector.requestDimensionField(0.96F, 0.20F, 0.24F);
            playFallback(p, 0.92F, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), 1.10F, 1.66F, SoundEvents.AMETHYST_BLOCK_CHIME, 0.82F, 1.95F);
         }
         case 5 -> playFallback(p, 0.96F, SoundEvents.PLAYER_ATTACK_SWEEP, 1.35F, 1.32F, SoundEvents.GLASS_BREAK, 1.15F, 1.48F); // Act IV 居合单拍
         case 6 -> playFallback(p, 1.00F, SoundEvents.WARDEN_SONIC_BOOM, 1.75F, 0.44F, SoundEvents.GLASS_BREAK, 1.65F, 0.58F); // Act V 破屏揭幕
         case 7 -> {
            // Act V 尾段：4D 拓扑超立方体迎面轰砸眉心·神识归体巨震（低频音爆重锤 + 锚定撞击 + 清脆碎晶炸裂）
            DimensionAcousticDirector.requestDimensionField(0.45F, 0.65F, 0.04F);
            playFallback(p, 1.00F, SoundEvents.WARDEN_SONIC_BOOM, 2.10F, 0.52F, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, 1.45F, 0.72F);
            playFallback(p, 0.95F, SoundEvents.GLASS_BREAK, 1.95F, 0.76F, SoundEvents.TRIDENT_HIT_GROUND, 1.55F, 0.62F);
         }
         case 8 -> playFallback(p, 0.96F, SoundEvents.PLAYER_ATTACK_SWEEP, 1.45F, 1.18F, SoundEvents.GLASS_BREAK, 1.55F, 0.88F); // Act I 尾段十字斩碎镜群拨幕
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

   /** 实景 524t 终极碎星超新星清算音速拍轰鸣 + 金属空间余韵。 */
   public static void playSupernovaBoom(Vec3 pos, float att) {
      if (att <= 0.04F) {
         return;
      }
      DimensionAcousticDirector.requestDimensionField(0.62F * att, 0.72F * att, 0.08F * att);
      OggAudioLoader.AudioClip clip = loadOptionalOgg("spatial_supernova_boom");
      if (clip != null) {
         AudioEngine.playExternalClip(clip, 0.95F * att, false);
         return;
      }
      playFallback(pos, att, SoundEvents.WARDEN_SONIC_BOOM, 2.25F, 0.36F, SoundEvents.GENERIC_EXPLODE, 1.95F, 0.54F);
      playFallback(pos, att * 0.88F, SoundEvents.GLASS_BREAK, 2.15F, 0.44F, SoundEvents.LIGHTNING_BOLT_THUNDER, 1.85F, 0.72F);
   }

   /** 30s 独立余韵环境氛围与尾声拉链缝合晶钟。 */
   public static void startAftermathDrone(float att) {
      if (att <= 0.05F) {
         return;
      }
      OggAudioLoader.AudioClip clip = loadOptionalOgg("spatial_aftermath_drone");
      if (clip != null && (aftermathHandle == null || aftermathHandle.isStopped())) {
         aftermathHandle = AudioEngine.playExternalClip(clip, 0.45F * att, true);
      }
   }

   public static void playAftermathSealChime(Vec3 pos, float att) {
      stopAftermathDrone();
      if (att <= 0.04F) {
         return;
      }
      playFallback(pos, att, SoundEvents.AMETHYST_BLOCK_CHIME, 1.25F, 1.38F, SoundEvents.BEACON_DEACTIVATE, 0.78F, 1.55F);
   }

   private static void playCue(
      String oggName, Vec3 pos, float att,
      SoundEvent primary, float pVol, float pPitch,
      @Nullable SoundEvent layer, float lVol, float lPitch
   ) {
      OggAudioLoader.AudioClip clip = loadOptionalOgg(oggName);
      if (clip != null) {
         AudioEngine.playExternalClip(clip, Mth.clamp(att, 0.0F, 1.0F), false);
         return;
      }
      playFallback(pos, att, primary, pVol, pPitch, layer, lVol, lPitch);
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

   @Nullable
   private static OggAudioLoader.AudioClip loadOptionalOgg(String cueName) {
      OggAudioLoader.AudioClip cached = OGG_CACHE.get(cueName);
      if (cached != null) {
         return cached;
      }
      if (Boolean.TRUE.equals(OGG_MISSING.get(cueName))) {
         return null;
      }
      Minecraft mc = Minecraft.getInstance();
      ResourceLocation loc = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "sounds/terminus/" + cueName + ".ogg");
      if (mc.getResourceManager().getResource(loc).isEmpty()) {
         OGG_MISSING.put(cueName, Boolean.TRUE);
         return null;
      }
      try {
         OggAudioLoader.AudioClip loaded = OggAudioLoader.loadResource(loc);
         if (loaded != null) {
            OGG_CACHE.put(cueName, loaded);
            return loaded;
         }
      } catch (Throwable ignored) {
      }
      OGG_MISSING.put(cueName, Boolean.TRUE);
      return null;
   }
}
