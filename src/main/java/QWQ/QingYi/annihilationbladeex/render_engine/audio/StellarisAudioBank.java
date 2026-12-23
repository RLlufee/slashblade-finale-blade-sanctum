package QWQ.QingYi.annihilationbladeex.render_engine.audio;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.registry.ModSounds;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * 无尽星空外部 {@code .ogg} 音频音库与过场分幕槽位注册表。
 * <p>
 * 统一管理 {@code assets/annihilationbladeex/sounds/stellaris/*.ogg} 下的 9 组基础资产与
 * 8 组过场分幕资产（含三幕事件驱动配乐分轨与 5 组过场动作音效；缺失时静默返回 {@code null}，
 * 由上层按需回退，放入或替换文件并执行 {@code F3+T} 资源重载后立即生效）。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisAudioBank {
   private record SlotSpec(
      DeferredHolder<SoundEvent, SoundEvent> carrierEvent,
      boolean cutsceneSlot,
      boolean loopingByDefault,
      boolean staticOneShot
   ) {
   }

   private static final Map<String, SlotSpec> REGISTRY;
   private static final int TOTAL_CORE_SLOTS;
   private static final int TOTAL_CUTSCENE_SLOTS;
   private static final Map<String, OggAudioLoader.AudioClip> CLIPS = new ConcurrentHashMap<>();
   private static final Set<String> MISSING = ConcurrentHashMap.newKeySet();
   private static final AtomicBoolean PRELOAD_STARTED = new AtomicBoolean(false);

   private static volatile boolean preloadReady;
   private static volatile int readyCoreCount;
   private static volatile int readyCutsceneCount;

   static {
      Map<String, SlotSpec> m = new LinkedHashMap<>(24);
      // 1. 9 组基础星穹音频
      m.put("vacuum_inhale", new SlotSpec(ModSounds.STELLARIS_VACUUM_INHALE, false, false, false));
      m.put("gravitic_boom", new SlotSpec(ModSounds.STELLARIS_GRAVITIC_BOOM, false, false, false));
      m.put("aftermath_drone", new SlotSpec(ModSounds.STELLARIS_AFTERMATH_DRONE, false, true, false));
      m.put("horizon_seal", new SlotSpec(ModSounds.STELLARIS_HORIZON_SEAL, false, false, false));
      m.put("cutscene_score", new SlotSpec(ModSounds.STELLARIS_CUTSCENE_SCORE, false, false, false));
      m.put("cutscene_warp", new SlotSpec(ModSounds.STELLARIS_CUTSCENE_WARP, false, false, false));
      m.put("cutscene_breach", new SlotSpec(ModSounds.STELLARIS_CUTSCENE_BREACH, false, false, false));
      m.put("blackhole_enter", new SlotSpec(ModSounds.STELLARIS_BLACKHOLE_ENTER, false, false, false));
      m.put("blackhole_interior_drone", new SlotSpec(ModSounds.STELLARIS_BLACKHOLE_INTERIOR_DRONE, false, true, false));

      // 2. 8 组过场分幕资产（独立配乐分轨 + 声景铺底 + 动作音效；landmark_pulse 走静态缓冲避免占用流式槽位）
      m.put("cutscene_decay_score", new SlotSpec(ModSounds.STELLARIS_CUTSCENE_DECAY_SCORE, true, false, false));
      m.put("cutscene_climax_score", new SlotSpec(ModSounds.STELLARIS_CUTSCENE_CLIMAX_SCORE, true, false, false));
      m.put("cutscene_bed", new SlotSpec(ModSounds.STELLARIS_CUTSCENE_BED, true, true, false));
      m.put("cutscene_ascent_break", new SlotSpec(ModSounds.STELLARIS_CUTSCENE_ASCENT_BREAK, true, false, false));
      m.put("cutscene_landmark_pulse", new SlotSpec(ModSounds.STELLARIS_CUTSCENE_LANDMARK_PULSE, true, false, true));
      m.put("cutscene_decay_alert", new SlotSpec(ModSounds.STELLARIS_CUTSCENE_DECAY_ALERT, true, false, false));
      m.put("cutscene_crunch_riser", new SlotSpec(ModSounds.STELLARIS_CUTSCENE_CRUNCH_RISER, true, false, false));
      m.put("cutscene_jet_flyby", new SlotSpec(ModSounds.STELLARIS_CUTSCENE_JET_FLYBY, true, false, false));

      int core = 0;
      int cutscene = 0;
      for (SlotSpec spec : m.values()) {
         if (spec.cutsceneSlot()) {
            cutscene++;
         } else {
            core++;
         }
      }
      TOTAL_CORE_SLOTS = core;
      TOTAL_CUTSCENE_SLOTS = cutscene;
      REGISTRY = Collections.unmodifiableMap(m);
   }

   private StellarisAudioBank() {
   }

   public static Set<String> allCueNames() {
      return REGISTRY.keySet();
   }

   public static boolean isKnownCue(String cueName) {
      return cueName != null && REGISTRY.containsKey(cueName);
   }

   public static boolean isReservedSlot(String cueName) {
      SlotSpec spec = REGISTRY.get(cueName);
      return spec != null && spec.cutsceneSlot();
   }

   public static boolean isLoopingByDefault(String cueName) {
      SlotSpec spec = REGISTRY.get(cueName);
      return spec != null && spec.loopingByDefault();
   }

   /** 后台守护线程预解码已存在的星穹槽位 .ogg；缺失槽位静默跳过。 */
   public static void ensurePreloadedAsync() {
      if (preloadReady || !PRELOAD_STARTED.compareAndSet(false, true)) {
         return;
      }
      Thread worker = new Thread(() -> {
         int coreOk = 0;
         int slotOk = 0;
         for (Map.Entry<String, SlotSpec> entry : REGISTRY.entrySet()) {
            String cue = entry.getKey();
            SlotSpec spec = entry.getValue();
            if (loadDirect(cue) != null) {
               if (spec.cutsceneSlot()) {
                  slotOk++;
               } else {
                  coreOk++;
               }
            }
         }
         readyCoreCount = coreOk;
         readyCutsceneCount = slotOk;
         preloadReady = true;
         AnnihilationBladeEX.LOGGER.info(
            "[Stellaris Audio] Preloaded {}/{} core + {}/{} cutscene slots.",
            coreOk, TOTAL_CORE_SLOTS, slotOk, TOTAL_CUTSCENE_SLOTS
         );
      }, "Stellaris-Slot-Loader");
      worker.setDaemon(true);
      worker.setPriority(Thread.NORM_PRIORITY - 1);
      worker.start();
   }

   public static void onResourceReload() {
      CLIPS.clear();
      MISSING.clear();
      readyCoreCount = 0;
      readyCutsceneCount = 0;
      preloadReady = false;
      PRELOAD_STARTED.set(false);
      ensurePreloadedAsync();
   }

   public static boolean hasClip(String cueName) {
      return resolveClip(cueName) != null;
   }

   /** 返回已加载音频的实际时长（秒）；槽位未填充时返回 0。 */
   public static double clipDurationSeconds(String cueName) {
      OggAudioLoader.AudioClip clip = resolveClip(cueName);
      return clip != null ? clip.durationSeconds() : 0.0;
   }

   public static String statusTag() {
      if (!preloadReady) {
         return PRELOAD_STARTED.get() ? "LOADING" : "LAZY";
      }
      return "CORE=" + readyCoreCount + "/" + TOTAL_CORE_SLOTS
         + ",SLOT=" + readyCutsceneCount + "/" + TOTAL_CUTSCENE_SLOTS;
   }

   /**
    * 无距离衰减播放指定星穹槽位音频；静态单发槽位直通 OpenAL 静态缓冲池，其余走可控内存流。
    */
   @Nullable
   public static AudioEngine.Handle playHeadless(
      String cueName,
      float gain,
      float pitch,
      boolean looping,
      float initialEnvelope
   ) {
      ensurePreloadedAsync();
      SlotSpec spec = REGISTRY.get(cueName);
      if (spec == null || !spec.carrierEvent().isBound()) {
         return null;
      }
      OggAudioLoader.AudioClip clip = resolveClip(cueName);
      if (clip == null) {
         return null;
      }
      if (spec.staticOneShot() && !looping) {
         return AudioEngine.playStaticSoundHeadless(spec.carrierEvent().get(), gain * initialEnvelope, pitch);
      }
      return AudioEngine.playExternalClipHeadless(
         spec.carrierEvent().get(), clip, gain, pitch, looping, initialEnvelope
      );
   }

   @Nullable
   public static AudioEngine.Handle playHeadless(String cueName, float gain, float pitch, boolean looping) {
      return playHeadless(cueName, gain, pitch, looping, 1.0F);
   }

   @Nullable
   private static OggAudioLoader.AudioClip resolveClip(String cueName) {
      if (cueName == null || !REGISTRY.containsKey(cueName)) {
         return null;
      }
      OggAudioLoader.AudioClip cached = CLIPS.get(cueName);
      if (cached != null) {
         return cached;
      }
      if (MISSING.contains(cueName)) {
         return null;
      }
      return loadDirect(cueName);
   }

   @Nullable
   private static OggAudioLoader.AudioClip loadDirect(String cueName) {
      OggAudioLoader.AudioClip existing = CLIPS.get(cueName);
      if (existing != null) {
         return existing;
      }
      ResourceLocation loc = ResourceLocation.fromNamespaceAndPath(
         AnnihilationBladeEX.MODID, "sounds/stellaris/" + cueName + ".ogg"
      );
      OggAudioLoader.AudioClip loaded = OggAudioLoader.loadResource(loc);
      if (loaded != null) {
         CLIPS.put(cueName, loaded);
         MISSING.remove(cueName);
         return loaded;
      }
      MISSING.add(cueName);
      return null;
   }
}
