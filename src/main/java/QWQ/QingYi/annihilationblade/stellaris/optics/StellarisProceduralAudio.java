package QWQ.QingYi.annihilationblade.stellaris.optics;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 星穹引擎零版权纯内存程序化 PCM 音效调度入口（Step 9.2 架构拆解版）。
 * <p>
 * 波形合成委托给 {@link StellarisPcmSynthesizer}，流式 OpenAL 播放器委托给 {@link StellarisMemoryAudioStream}；
 * 本类仅负责异步预烘焙调度、外部播放 API 与句柄生命周期管理（Step 9.8 将进一步支持替换为外部 {@code .ogg} 资产）。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisProceduralAudio {
   private static final ResourceLocation LOC_VACUUM_INHALE = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "stellaris_vacuum_inhale");
   private static final ResourceLocation LOC_GRAVITIC_BOOM = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "stellaris_gravitic_boom");
   private static final ResourceLocation LOC_AFTERMATH_DRONE = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "stellaris_aftermath_drone");
   private static final ResourceLocation LOC_HORIZON_SEAL = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "stellaris_horizon_seal");
   private static final ResourceLocation LOC_CUTSCENE_SCORE = ResourceLocation.fromNamespaceAndPath(Annihilationblade.MODID, "stellaris_cutscene_score");

   private static final SoundEvent EVT_VACUUM_INHALE = SoundEvent.createVariableRangeEvent(LOC_VACUUM_INHALE);
   private static final SoundEvent EVT_GRAVITIC_BOOM = SoundEvent.createVariableRangeEvent(LOC_GRAVITIC_BOOM);
   private static final SoundEvent EVT_AFTERMATH_DRONE = SoundEvent.createVariableRangeEvent(LOC_AFTERMATH_DRONE);
   private static final SoundEvent EVT_HORIZON_SEAL = SoundEvent.createVariableRangeEvent(LOC_HORIZON_SEAL);
   private static final SoundEvent EVT_CUTSCENE_SCORE = SoundEvent.createVariableRangeEvent(LOC_CUTSCENE_SCORE);

   private static final AtomicBoolean BAKE_STARTED = new AtomicBoolean(false);
   private static volatile boolean bakedReady;
   private static volatile boolean bakeFailed;

   @Nullable private static volatile StellarisPcmSynthesizer.PcmClip clipInhale;
   @Nullable private static volatile StellarisPcmSynthesizer.PcmClip clipBoom;
   @Nullable private static volatile StellarisPcmSynthesizer.PcmClip clipDrone;
   @Nullable private static volatile StellarisPcmSynthesizer.PcmClip clipSeal;
   @Nullable private static volatile StellarisPcmSynthesizer.PcmClip clipCutsceneLive;
   @Nullable private static volatile StellarisPcmSynthesizer.PcmClip clipCutsceneSlow;

   private static final Set<StellarisMemoryAudioStream.ControllableStreamInstance> ACTIVE_STREAMS = ConcurrentHashMap.newKeySet();

   private StellarisProceduralAudio() {
   }

   /** 外部可控的流式音频句柄（用于 A5b 倒吸在 129.0t 精确硬切、以及 L2 深空余韵的平滑渐隐与强停）。 */
   public static final class Handle {
      @Nullable private final StellarisMemoryAudioStream.ControllableStreamInstance instance;

      private Handle(@Nullable StellarisMemoryAudioStream.ControllableStreamInstance instance) {
         this.instance = instance;
      }

      /** 更新循环音的动态包络倍率（0.0..1.0，用于 L2 深空余韵平滑淡入淡出）。 */
      public void setEnvelope(float gain01) {
         if (this.instance != null) {
            this.instance.setEnvelope(gain01);
         }
      }

      /** 立即停止并移出 OpenAL 播放队列（用于 129.0t 呼吸拍死寂硬切或打断取消，0 帧延迟）。 */
      public void stopNow() {
         if (this.instance != null) {
            this.instance.requestHardStop();
            try {
               Minecraft mc = Minecraft.getInstance();
               if (mc != null && mc.getSoundManager() != null) {
                  mc.getSoundManager().stop(this.instance);
               }
            } catch (Throwable ignored) {
            }
         }
      }

      /** Step 8.2：44.1kHz 逐采样平滑余弦淡出并停止（用于按 ESC 跳过导演过场，0 帧延迟响应且零 OpenAL 咔哒爆音）。 */
      public void fadeOutAndStop(float fadeSec) {
         if (this.instance != null) {
            this.instance.requestSmoothFadeOut(fadeSec);
         }
      }

      public boolean isStopped() {
         return this.instance == null || this.instance.isStopped();
      }
   }

   /** 异步预烘焙全部内存 PCM 音频（线程安全且仅执行一次，总堆占用 &lt; 2 MiB）。 */
   public static void ensurePrebakedAsync() {
      if (bakedReady || bakeFailed || !BAKE_STARTED.compareAndSet(false, true)) {
         return;
      }
      Thread worker = new Thread(() -> {
         try {
            clipInhale = StellarisPcmSynthesizer.bakeVacuumInhale();
            clipBoom = StellarisPcmSynthesizer.bakeGraviticBoom();
            clipDrone = StellarisPcmSynthesizer.bakeAftermathDrone();
            clipSeal = StellarisPcmSynthesizer.bakeHorizonSeal();
            clipCutsceneLive = StellarisPcmSynthesizer.bakeCutsceneScore(18.00F, 0.28F);
            clipCutsceneSlow = StellarisPcmSynthesizer.bakeCutsceneScore(23.00F, 0.36F);
            bakedReady = true;
         } catch (Throwable error) {
            bakeFailed = true;
            Annihilationblade.LOGGER.warn("[Stellaris Audio] Procedural PCM prebake failed, falling back to vanilla sounds: {}", error.toString());
         }
      }, "Stellaris-PCM-Baker");
      worker.setDaemon(true);
      worker.setPriority(Thread.NORM_PRIORITY - 1);
      worker.start();
   }

   public static boolean isReady() {
      return bakedReady;
   }

   public static int activeStreamCount() {
      pruneStoppedStreams();
      return ACTIVE_STREAMS.size();
   }

   public static String statusTag() {
      if (bakeFailed) {
         return "FALLBACK";
      }
      if (!bakedReady) {
         return BAKE_STARTED.get() ? "BAKING" : "LAZY";
      }
      return "PCM-OK(" + activeStreamCount() + ")";
   }

   /** 保留包级合成桥接供离线 PCM 波形校验复用。 */
   static float[] synthesizeCutsceneScoreSamples(float activeSec, float tailSec) {
      return StellarisPcmSynthesizer.synthesizeCutsceneScoreSamples(activeSec, tailSec);
   }

   /** 播放 A5b 真空倒吸音（可由返回的 {@link Handle#stopNow()} 在 129.0t 准时截断制造绝对死寂反差）。 */
   public static Handle playVacuumInhale(Vec3 worldPos, float gainScale) {
      ensurePrebakedAsync();
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         return new Handle(null);
      }
      double dist = mc.player.position().distanceTo(worldPos);
      if (dist > 280.0) {
         return new Handle(null);
      }
      float clampedGain = Mth.clamp(gainScale, 0.0F, 1.5F);
      float initialDistGain = StellarisMemoryAudioStream.distanceGain(dist, 64.0, 260.0) * clampedGain;
      if (initialDistGain <= 0.02F) {
         return new Handle(null);
      }
      StellarisPcmSynthesizer.PcmClip clip = clipInhale;
      if (clip == null) {
         mc.level.playLocalSound(worldPos.x, worldPos.y, worldPos.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.72F * initialDistGain, 0.56F, false);
         return new Handle(null);
      }
      return startStream(EVT_VACUUM_INHALE, clip, worldPos, clampedGain * 0.95F, false, 64.0, 260.0);
   }

   /** 播放 A6 音速延迟重力低频轰鸣 + 宇宙星风（突破 16m 原版静音墙，360m 内按物理距离自然衰减一次）。 */
   public static Handle playGraviticBoom(Vec3 worldPos, float gainScale) {
      ensurePrebakedAsync();
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         return new Handle(null);
      }
      double dist = mc.player.position().distanceTo(worldPos);
      if (dist > 380.0) {
         return new Handle(null);
      }
      float clampedGain = Mth.clamp(gainScale, 0.0F, 1.5F);
      float initialDistGain = StellarisMemoryAudioStream.distanceGain(dist, 84.0, 360.0) * clampedGain;
      if (initialDistGain <= 0.02F) {
         return new Handle(null);
      }
      StellarisPcmSynthesizer.PcmClip clip = clipBoom;
      if (clip == null) {
         mc.level.playLocalSound(worldPos.x, worldPos.y, worldPos.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 1.15F * initialDistGain, 0.42F, false);
         return new Handle(null);
      }
      return startStream(EVT_GRAVITIC_BOOM, clip, worldPos, clampedGain * 1.12F, false, 84.0, 360.0);
   }

   /** 启动 L2 深空余韵低频和声循环音（由 {@code VacuumAftermathFx} 每 tick 通过 {@link Handle#setEnvelope} 驱动淡入淡出）。 */
   public static Handle startAftermathDrone(Vec3 worldPos, float baseGain) {
      ensurePrebakedAsync();
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         return new Handle(null);
      }
      double dist = mc.player.position().distanceTo(worldPos);
      if (dist > 320.0) {
         return new Handle(null);
      }
      StellarisPcmSynthesizer.PcmClip clip = clipDrone;
      if (clip == null) {
         return new Handle(null);
      }
      return startStream(EVT_AFTERMATH_DRONE, clip, worldPos, Mth.clamp(baseGain, 0.05F, 1.2F), true, 68.0, 300.0);
   }

   /** 播放 L3 30.0s 陨坑视界闭合时的利底亚星穹晶钟收官和弦。 */
   public static Handle playHorizonSeal(Vec3 worldPos, float gainScale) {
      ensurePrebakedAsync();
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         return new Handle(null);
      }
      double dist = mc.player.position().distanceTo(worldPos);
      if (dist > 280.0) {
         return new Handle(null);
      }
      float clampedGain = Mth.clamp(gainScale, 0.0F, 1.4F);
      float initialDistGain = StellarisMemoryAudioStream.distanceGain(dist, 64.0, 260.0) * clampedGain;
      if (initialDistGain <= 0.02F) {
         return new Handle(null);
      }
      StellarisPcmSynthesizer.PcmClip clip = clipSeal;
      if (clip == null) {
         mc.level.playLocalSound(worldPos.x, worldPos.y, worldPos.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.85F * initialDistGain, 0.92F, false);
         return new Handle(null);
      }
      return startStream(EVT_HORIZON_SEAL, clip, worldPos, clampedGain * 0.92F, false, 64.0, 260.0);
   }

   /** Step 8.2：播放 SA「星海跃迁」导演过场专属内存 PCM 电影交响音轨（纯头中立体感无距离衰减）。 */
   public static Handle playCutsceneScore(boolean slowMotion, float gainScale) {
      ensurePrebakedAsync();
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.player == null) {
         return new Handle(null);
      }
      float clampedGain = Mth.clamp(gainScale, 0.0F, 1.35F);
      if (clampedGain <= 0.01F) {
         return new Handle(null);
      }
      StellarisPcmSynthesizer.PcmClip clip = slowMotion ? clipCutsceneSlow : clipCutsceneLive;
      if (clip == null) {
         try {
            clip = slowMotion
               ? StellarisPcmSynthesizer.bakeCutsceneScore(23.00F, 0.36F)
               : StellarisPcmSynthesizer.bakeCutsceneScore(18.00F, 0.28F);
            if (slowMotion) {
               clipCutsceneSlow = clip;
            } else {
               clipCutsceneLive = clip;
            }
         } catch (Throwable ignored) {
            return new Handle(null);
         }
      }
      return startHeadlessStream(EVT_CUTSCENE_SCORE, clip, clampedGain * 0.96F);
   }

   /** 立即停止所有正在播放的星穹程序化流式音频（切维度、登出、/stellaris debug clear 或新 SA 替换时调用）。 */
   public static void stopAllLoops() {
      Minecraft mc = Minecraft.getInstance();
      Iterator<StellarisMemoryAudioStream.ControllableStreamInstance> it = ACTIVE_STREAMS.iterator();
      while (it.hasNext()) {
         StellarisMemoryAudioStream.ControllableStreamInstance inst = it.next();
         inst.requestHardStop();
         try {
            if (mc.getSoundManager() != null) {
               mc.getSoundManager().stop(inst);
            }
         } catch (Throwable ignored) {
         }
         it.remove();
      }
   }

   private static void pruneStoppedStreams() {
      ACTIVE_STREAMS.removeIf(AbstractTickableSoundInstance::isStopped);
   }

   private static Handle startStream(
      SoundEvent event,
      StellarisPcmSynthesizer.PcmClip clip,
      Vec3 worldPos,
      float baseGain,
      boolean looping,
      double halfDist,
      double maxDist
   ) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.getSoundManager() == null) {
         return new Handle(null);
      }
      pruneStoppedStreams();
      StellarisMemoryAudioStream.ControllableStreamInstance inst = new StellarisMemoryAudioStream.ControllableStreamInstance(
         event, clip, worldPos, baseGain, looping, halfDist, maxDist, false, ACTIVE_STREAMS
      );
      ACTIVE_STREAMS.add(inst);
      try {
         mc.getSoundManager().play(inst);
      } catch (Throwable error) {
         ACTIVE_STREAMS.remove(inst);
         Annihilationblade.LOGGER.warn("[Stellaris Audio] Failed to start procedural stream {}: {}", event.getLocation(), error.toString());
         return new Handle(null);
      }
      return new Handle(inst);
   }

   private static Handle startHeadlessStream(SoundEvent event, StellarisPcmSynthesizer.PcmClip clip, float baseGain) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.getSoundManager() == null) {
         return new Handle(null);
      }
      pruneStoppedStreams();
      Vec3 anchor = mc.player != null ? mc.player.position() : Vec3.ZERO;
      StellarisMemoryAudioStream.ControllableStreamInstance inst = new StellarisMemoryAudioStream.ControllableStreamInstance(
         event, clip, anchor, baseGain, false, 1000.0, 10000.0, true, ACTIVE_STREAMS
      );
      ACTIVE_STREAMS.add(inst);
      try {
         mc.getSoundManager().play(inst);
      } catch (Throwable error) {
         ACTIVE_STREAMS.remove(inst);
         Annihilationblade.LOGGER.warn("[Stellaris Audio] Failed to start cutscene score stream {}: {}", event.getLocation(), error.toString());
         return new Handle(null);
      }
      return new Handle(inst);
   }
}
