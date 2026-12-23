package QWQ.QingYi.annihilationblade.render_engine.audio;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import com.mojang.blaze3d.audio.OggAudioStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Optional;
import javax.annotation.Nullable;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 星穹引擎外部 {@code .ogg} 听觉资产加载器（完全取代旧程序化 PCM 波形合成器）。
 * <p>
 * 通过原版 {@link net.minecraft.server.packs.resources.ResourceManager} 与 {@link OggAudioStream}
 * 异步解码 {@code assets/annihilationblade/sounds/stellaris/*.ogg}，天然支持资源包覆盖与 {@code F3+T} 热重载，
 * 缺文件或格式损坏时返回 {@code null} 由调度器安全退回原版音效而不崩溃。
 */
@OnlyIn(Dist.CLIENT)
public final class OggAudioLoader {
   private OggAudioLoader() {
   }

   /** 不可变已解码外部 .ogg 音频缓冲，供 {@link MemoryAudioStream} 切片送入 OpenAL。 */
   public record AudioClip(byte[] pcmBytes, AudioFormat format) {
      /** 返回解码后音频的实际时长（秒）。 */
      public double durationSeconds() {
         int frameSize = Math.max(2, this.format.getFrameSize());
         double sampleRate = Math.max(8000.0, this.format.getSampleRate());
         return (this.pcmBytes.length / (double)frameSize) / sampleRate;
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
         try (InputStream in = resOpt.get().open(); OggAudioStream ogg = new OggAudioStream(in)) {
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
         Annihilationblade.LOGGER.warn("[Terminus Audio] Failed to decode external .ogg {}: {}", loc, error.toString());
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
         Annihilationblade.MODID, "sounds/stellaris/" + fileName + ".ogg"
      );
      try {
         Optional<Resource> resOpt = mc.getResourceManager().getResource(loc);
         if (resOpt.isEmpty()) {
            Annihilationblade.LOGGER.warn("[Stellaris Audio] Missing external audio asset: {}", loc);
            return null;
         }
         try (InputStream in = resOpt.get().open(); OggAudioStream ogg = new OggAudioStream(in)) {
            AudioFormat format = ogg.getFormat();
            ByteBuffer decoded = ogg.readAll();
            int len = decoded.remaining();
            if (len < 64) {
               Annihilationblade.LOGGER.warn("[Stellaris Audio] Decoded .ogg too short ({} bytes): {}", len, loc);
               return null;
            }
            byte[] bytes = new byte[len];
            decoded.get(bytes);
            return new AudioClip(bytes, format);
         }
      } catch (Throwable error) {
         Annihilationblade.LOGGER.warn("[Stellaris Audio] Failed to decode external .ogg {}: {}", loc, error.toString());
         return null;
      }
   }
}
