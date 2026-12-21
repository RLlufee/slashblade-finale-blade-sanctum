package QWQ.QingYi.annihilationbladeex.render_engine.capture;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLCapabilities;

import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
/**
 * 星穹电影过场真实天文摄影资产异步解码与 GPU 纹理管理器（终极电影级重铸）。
 * <p>
 * 负责后台异步解码 {@code assets/annihilationbladeex/textures/stellaris/cinema/} 下的 NASA/Hubble/JWST
 * 实拍处理纹理，并在渲染线程安全上传（自动生成完整硬件 Mipmap + 8× 各向异性过滤，严格对称保存/恢复
 * OpenGL {@code UNPACK} 与纹理绑定状态，绝不阻塞主线程或污染原版状态机）。
 */
@OnlyIn(Dist.CLIENT)
public final class CinemaTextures {
   public enum Asset {
      MILKY_WAY_PANO("milky_way_pano.jpg", true, false),
      GALAXY_M51("galaxy_m51.jpg", false, false),
      GALAXY_NGC300("galaxy_ngc300.jpg", false, false),
      GALAXY_BARRED("galaxy_barred.jpg", false, false),
      NEBULA_CLIFFS("nebula_cliffs.jpg", false, false),
      NEBULA_PILLAR("nebula_pillar.jpg", false, false),
      NEBULA_HORSEHEAD("nebula_horsehead.jpg", false, false),
      DISK_MHD_DETAIL("disk_mhd_detail.png", true, true),
      TERMINUS_NEBULA_DISK("terminus_nebula_disk.png", true, true),
      TERMINUS_CAUSALITY_NEBULA("terminus_causality_nebula.png", true, true);

      public final String fileName;
      public final boolean repeatU;
      public final boolean repeatV;

      Asset(String fileName, boolean repeatU, boolean repeatV) {
         this.fileName = fileName;
         this.repeatU = repeatU;
         this.repeatV = repeatV;
      }
   }

   private static final String RESOURCE_ROOT = "/assets/annihilationbladeex/textures/stellaris/cinema/";

   public static final CinemaTextures INSTANCE = new CinemaTextures();

   private final Map<Asset, Integer> gpuTextures = new EnumMap<>(Asset.class);
   private final Map<Asset, CompletableFuture<DecodedImage>> decodingTasks = new EnumMap<>(Asset.class);
   private volatile boolean prewarmStarted;

   private record DecodedImage(ByteBuffer rgba, int width, int height) {
   }

   private CinemaTextures() {
   }

   /** 进游戏/重载资源时在后台线程池静默预解码全部天文摄影资产，避免首次放 SA 卡顿。 */
   public synchronized void startBackgroundPreload() {
      if (this.prewarmStarted) {
         return;
      }
      this.prewarmStarted = true;
      for (Asset asset : Asset.values()) {
         this.requestDecodeLocked(asset);
      }
   }

   /** 非阻塞拉取纹理 ID；若尚未解码完成返回 {@code fallbackTex}，一旦完成立即上传至 GPU 并缓存。 */
   public int textureOrFallback(Asset asset, int fallbackTex) {
      Integer existing = this.gpuTextures.get(asset);
      if (existing != null) {
         return existing > 0 ? existing : fallbackTex;
      }
      CompletableFuture<DecodedImage> task;
      synchronized (this) {
         task = this.decodingTasks.get(asset);
         if (task == null) {
            task = this.requestDecodeLocked(asset);
         }
      }
      if (!task.isDone()) {
         return fallbackTex;
      }
      DecodedImage decoded = task.getNow(null);
      int texId = decoded != null ? uploadTexture(decoded, asset) : 0;
      this.gpuTextures.put(asset, texId);
      synchronized (this) {
         this.decodingTasks.remove(asset);
      }
      return texId > 0 ? texId : fallbackTex;
   }

   /** 确保全部天文资产均已同步就绪并上传至 GPU（过场真正播放时兜底调用）。 */
   public void ensureAllUploaded() {
      RenderSystem.assertOnRenderThread();
      this.startBackgroundPreload();
      for (Asset asset : Asset.values()) {
         if (this.gpuTextures.containsKey(asset)) {
            continue;
         }
         CompletableFuture<DecodedImage> task;
         synchronized (this) {
            task = this.decodingTasks.get(asset);
            if (task == null) {
               task = this.requestDecodeLocked(asset);
            }
         }
         DecodedImage decoded = null;
         try {
            decoded = task.join();
         } catch (Throwable throwable) {
            AnnihilationBladeEX.LOGGER.warn("[Stellaris Cinema] Failed to decode {}: {}", asset.fileName, throwable.toString());
         }
         int texId = decoded != null ? uploadTexture(decoded, asset) : 0;
         this.gpuTextures.put(asset, texId);
         synchronized (this) {
            this.decodingTasks.remove(asset);
         }
      }
   }

   /** 资源重载/退出世界时释放所有显存并允许重新加载。 */
   public synchronized void destroyGpu() {
      if (RenderSystem.isOnRenderThread()) {
         for (Integer id : this.gpuTextures.values()) {
            if (id != null && id > 0) {
               GlStateManager._deleteTexture(id);
            }
         }
      }
      this.gpuTextures.clear();
      this.decodingTasks.clear();
      this.prewarmStarted = false;
   }

   private CompletableFuture<DecodedImage> requestDecodeLocked(Asset asset) {
      CompletableFuture<DecodedImage> existing = this.decodingTasks.get(asset);
      if (existing != null) {
         return existing;
      }
      CompletableFuture<DecodedImage> future = CompletableFuture.supplyAsync(() -> decodeImage(asset));
      this.decodingTasks.put(asset, future);
      return future;
   }

   private static DecodedImage decodeImage(Asset asset) {
      String path = RESOURCE_ROOT + asset.fileName;
      try (InputStream stream = CinemaTextures.class.getResourceAsStream(path)) {
         if (stream == null) {
            AnnihilationBladeEX.LOGGER.warn("[Stellaris Cinema] Missing cinema texture resource: {}", path);
            return null;
         }
         BufferedImage image = ImageIO.read(stream);
         if (image == null) {
            AnnihilationBladeEX.LOGGER.warn("[Stellaris Cinema] Unreadable cinema texture resource: {}", path);
            return null;
         }
         int w = image.getWidth();
         int h = image.getHeight();
         ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
         int[] row = new int[w];
         for (int y = 0; y < h; y++) {
            image.getRGB(0, y, w, 1, row, 0, w);
            for (int x = 0; x < w; x++) {
               int argb = row[x];
               buf.put((byte)((argb >> 16) & 0xFF));
               buf.put((byte)((argb >> 8) & 0xFF));
               buf.put((byte)(argb & 0xFF));
               buf.put((byte)((argb >> 24) & 0xFF));
            }
         }
         buf.flip();
         return new DecodedImage(buf, w, h);
      } catch (IOException | RuntimeException exception) {
         AnnihilationBladeEX.LOGGER.error("[Stellaris Cinema] Failed to load {}: {}", path, exception.toString());
         return null;
      }
   }

   private static int uploadTexture(DecodedImage decoded, Asset asset) {
      int prev2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
      try (GlGuard.UnpackStateGuard ignored = GlGuard.saveAndResetUnpackState(4)) {
         int texId = GlStateManager._genTexture();
         GlStateManager._bindTexture(texId);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, asset.repeatU ? GL11.GL_REPEAT : GL12.GL_CLAMP_TO_EDGE);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, asset.repeatV ? GL11.GL_REPEAT : GL12.GL_CLAMP_TO_EDGE);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
         GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, decoded.width, decoded.height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, decoded.rgba);
         GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);

         GLCapabilities caps = GL.getCapabilities();
         if (caps.GL_EXT_texture_filter_anisotropic || caps.GL_ARB_texture_filter_anisotropic || caps.OpenGL46) {
            float maxAniso = GL11.glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT);
            if (Float.isFinite(maxAniso) && maxAniso > 1.0F) {
               GL11.glTexParameterf(GL11.GL_TEXTURE_2D, EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT, Math.min(8.0F, maxAniso));
            }
         }
         return texId;
      } catch (Throwable throwable) {
         AnnihilationBladeEX.LOGGER.error("[Stellaris Cinema] Failed to upload {}: {}", asset.fileName, throwable.toString());
         return 0;
      } finally {
         GlStateManager._bindTexture(prev2d);
      }
   }
}
