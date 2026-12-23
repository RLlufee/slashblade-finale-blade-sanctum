package QWQ.QingYi.annihilationbladeex.render_engine.audio;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Optional;
import javax.annotation.Nullable;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 外部 {@code .ogg} 听觉资产加载器（基于 {@link JOrbisAudioStream} 异步解码）。
 * <p>
 * 通过原版 {@code ResourceManager} 异步解码 {@code assets/annihilationbladeex/sounds/} 下的外部 {@code .ogg} 资产，
 * 天然支持资源包覆盖与 {@code F3+T} 热重载；缺文件或损坏时返回 {@code null} 由调度器无痛降级。
 */
@OnlyIn(Dist.CLIENT)
public final class OggAudioLoader {
   private OggAudioLoader() {
   }

   /** 不可变已解码外部 .ogg 音频缓冲（播放时经 {@link MemoryAudioStream} 切片送入 OpenAL）。 */
   public record AudioClip(byte[] pcmBytes, AudioFormat format) {
      /** 返回当前解码缓冲的实际时长（秒）。 */
      public double durationSeconds() {
         if (this.pcmBytes == null || this.pcmBytes.length == 0 || this.format == null) {
            return 0.0;
         }
         double frameSize = Math.max(2, this.format.getFrameSize());
         double sampleRate = Math.max(8000.0, this.format.getSampleRate());
         return (this.pcmBytes.length / frameSize) / sampleRate;
      }
   }

   /** 自当前生效资源包解码指定资源路径的外部 {@code .ogg} 资产；缺失时静默返回 {@code null}。 */
   @Nullable
   public static AudioClip loadResource(ResourceLocation loc) {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getResourceManager() == null || loc == null) {
         return null;
      }
      try {
         Optional<Resource> resOpt = mc.getResourceManager().getResource(loc);
         if (resOpt.isEmpty()) {
            return null;
         }
         try (InputStream in = resOpt.get().open(); JOrbisAudioStream ogg = new JOrbisAudioStream(in)) {
            AudioFormat format = ogg.getFormat();
            ByteBuffer decoded = ogg.readAll();
            int len = decoded.remaining();
            if (len < 64) {
               return null;
            }
            byte[] bytes = new byte[len];
            decoded.get(bytes);
            return new AudioClip(bytes, format);
         }
      } catch (Throwable error) {
         AnnihilationBladeEX.LOGGER.warn("[Terminus Audio] Failed to decode external .ogg {}: {}", loc, error.toString());
         return null;
      }
   }

   /** 自当前生效资源包解码指定 {@code sounds/stellaris/<fileName>.ogg} 资产；缺失或失败返回 {@code null}。 */
   @Nullable
   static AudioClip loadOgg(String fileName) {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getResourceManager() == null) {
         return null;
      }
      ResourceLocation loc = ResourceLocation.fromNamespaceAndPath(
         AnnihilationBladeEX.MODID, "sounds/stellaris/" + fileName + ".ogg"
      );
      try {
         Optional<Resource> resOpt = mc.getResourceManager().getResource(loc);
         if (resOpt.isEmpty()) {
            AnnihilationBladeEX.LOGGER.warn("[Stellaris Audio] Missing external audio asset: {}", loc);
            return null;
         }
         try (InputStream in = resOpt.get().open(); JOrbisAudioStream ogg = new JOrbisAudioStream(in)) {
            AudioFormat format = ogg.getFormat();
            ByteBuffer decoded = ogg.readAll();
            int len = decoded.remaining();
            if (len < 64) {
               AnnihilationBladeEX.LOGGER.warn("[Stellaris Audio] Decoded .ogg too short ({} bytes): {}", len, loc);
               return null;
            }
            byte[] bytes = new byte[len];
            decoded.get(bytes);
            return new AudioClip(bytes, format);
         }
      } catch (Throwable error) {
         AnnihilationBladeEX.LOGGER.warn("[Stellaris Audio] Failed to decode external .ogg {}: {}", loc, error.toString());
         return null;
      }
   }
}
