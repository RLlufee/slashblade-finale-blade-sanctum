package QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.systems.RenderSystem;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLCapabilities;

/**
 * 魔龙夜陨刀体 PBR 通道图与 GUI 双龙圣环掩码的后台异步解码与 GPU 纹理缓存。
 * <p>
 * <ul>
 *   <li>全部通道图以非预乘原始 RGBA 字节直接上传，不因低 Alpha 丢弃 RGB 掩码通道；</li>
 *   <li>上传时自动生成硬件 Mipmap 与可选 8x 各向异性过滤，保存并恢复 OpenGL 解包与绑定状态；</li>
 *   <li>资源重载与退出世界时安全释放 GPU 纹理对象。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallBladeTextures {
   public enum Asset {
      BLADE_NHR("/assets/annihilationblade/textures/nightfall/blade/nf_blade_nhr.png", true, true),
      BLADE_EMK("/assets/annihilationblade/textures/nightfall/blade/nf_blade_emk.png", true, true),
      ICON_DRAGON_SEAL("/assets/annihilationblade/textures/nightfall/blade/nf_icon_dragon_seal.png", false, true),
      ICON_SDF("/assets/annihilationblade/textures/nightfall/blade/nf_icon_sdf.png", false, false),
      GUI_DRAGON_HALO("/assets/annihilationblade/textures/nightfall/gui/nf_gui_dragon_halo_mask.png", false, true);

      public final String classpathPath;
      public final boolean anisotropic;
      public final boolean generateMipmap;

      Asset(String classpathPath, boolean anisotropic, boolean generateMipmap) {
         this.classpathPath = classpathPath;
         this.anisotropic = anisotropic;
         this.generateMipmap = generateMipmap;
      }
   }

   public static final NightfallBladeTextures INSTANCE = new NightfallBladeTextures();

   private final Map<Asset, Integer> gpuTextures = new EnumMap<>(Asset.class);
   private final Map<Asset, CompletableFuture<DecodedImage>> decodingTasks = new EnumMap<>(Asset.class);
   private volatile boolean prewarmStarted;

   private record DecodedImage(ByteBuffer rgba, int width, int height) {
   }

   private NightfallBladeTextures() {
   }

   /** 启动后台线程异步预解码全部刀体与 GUI 纹理，避免首次持刀或打开背包卡顿。 */
   public synchronized void startBackgroundPreload() {
      if (this.prewarmStarted) {
         return;
      }
      this.prewarmStarted = true;
      for (Asset asset : Asset.values()) {
         this.requestDecodeLocked(asset);
      }
   }

   /** 非阻塞拉取纹理 ID；尚未完成解码时返回 0，完成后立即于渲染线程上传至 GPU。 */
   public int textureId(Asset asset) {
      CompletableFuture<DecodedImage> task;
      synchronized (this) {
         Integer existing = this.gpuTextures.get(asset);
         if (existing != null) {
            return existing;
         }
         task = this.decodingTasks.get(asset);
         if (task == null) {
            task = this.requestDecodeLocked(asset);
         }
      }
      if (!task.isDone()) {
         return 0;
      }
      DecodedImage decoded = task.isCompletedExceptionally() ? null : task.getNow(null);
      int texId = decoded != null ? uploadTexture(decoded, asset) : 0;
      synchronized (this) {
         if (!this.gpuTextures.containsKey(asset)) {
            this.gpuTextures.put(asset, texId);
         } else if (texId > 0) {
            GL11.glDeleteTextures(texId);
            texId = this.gpuTextures.get(asset);
         }
         this.decodingTasks.remove(asset);
      }
      return texId;
   }

   public int nhrTexId() {
      return this.textureId(Asset.BLADE_NHR);
   }

   public int emkTexId() {
      return this.textureId(Asset.BLADE_EMK);
   }

   public int iconDragonSealTexId() {
      return this.textureId(Asset.ICON_DRAGON_SEAL);
   }

   public int iconSdfTexId() {
      return this.textureId(Asset.ICON_SDF);
   }

   public int guiHaloMaskTexId() {
      return this.textureId(Asset.GUI_DRAGON_HALO);
   }

   public boolean pbrReady() {
      return this.nhrTexId() > 0 && this.emkTexId() > 0;
   }

   public synchronized String statusText() {
      return "nhr=" + (this.gpuTextures.getOrDefault(Asset.BLADE_NHR, 0) > 0 ? "ok" : "wait")
         + ",emk=" + (this.gpuTextures.getOrDefault(Asset.BLADE_EMK, 0) > 0 ? "ok" : "wait");
   }

   /** 资源重载或销毁阶段释放全部 GPU 纹理并允许重新预解码。 */
   public synchronized void destroyGpu() {
      int[] toDelete = new int[this.gpuTextures.size()];
      int idx = 0;
      for (Integer id : this.gpuTextures.values()) {
         if (id != null && id > 0) {
            toDelete[idx++] = id;
         }
      }
      this.gpuTextures.clear();
      this.decodingTasks.clear();
      this.prewarmStarted = false;

      if (idx <= 0) {
         return;
      }
      final int count = idx;
      Runnable deleter = () -> {
         for (int i = 0; i < count; i++) {
            GL11.glDeleteTextures(toDelete[i]);
         }
      };
      if (RenderSystem.isOnRenderThread()) {
         deleter.run();
      } else {
         RenderSystem.recordRenderCall(deleter::run);
      }
   }

   private CompletableFuture<DecodedImage> requestDecodeLocked(Asset asset) {
      return this.decodingTasks.computeIfAbsent(asset, key -> CompletableFuture.supplyAsync(() -> decodeSync(key)));
   }

   private static DecodedImage decodeSync(Asset asset) {
      try (InputStream stream = NightfallBladeTextures.class.getResourceAsStream(asset.classpathPath)) {
         if (stream == null) {
            Annihilationblade.LOGGER.warn("[Nightfall Blade] Missing texture resource: {}", asset.classpathPath);
            return null;
         }
         BufferedImage image = ImageIO.read(stream);
         if (image == null) {
            Annihilationblade.LOGGER.warn("[Nightfall Blade] Failed to decode PNG: {}", asset.classpathPath);
            return null;
         }
         int w = image.getWidth();
         int h = image.getHeight();
         int[] argb = new int[w * h];
         image.getRGB(0, 0, w, h, argb, 0, w);
         ByteBuffer buf = BufferUtils.createByteBuffer(w * h * 4);
         for (int i = 0; i < argb.length; i++) {
            int p = argb[i];
            buf.put((byte)((p >>> 16) & 0xFF));
            buf.put((byte)((p >>> 8) & 0xFF));
            buf.put((byte)(p & 0xFF));
            buf.put((byte)((p >>> 24) & 0xFF));
         }
         buf.flip();
         return new DecodedImage(buf, w, h);
      } catch (IOException | RuntimeException ex) {
         Annihilationblade.LOGGER.warn("[Nightfall Blade] Exception decoding {}: {}", asset.classpathPath, ex.toString());
         return null;
      }
   }

   private static int uploadTexture(DecodedImage decoded, Asset asset) {
      RenderSystem.assertOnRenderThread();
      int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
      GL13.glActiveTexture(GL13.GL_TEXTURE0);
      int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
      int prevAlign = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
      int prevRowLen = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
      int prevSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
      int prevSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
      int prevImgHeight = GL11.glGetInteger(GL12.GL_UNPACK_IMAGE_HEIGHT);
      int prevSkipImages = GL11.glGetInteger(GL12.GL_UNPACK_SKIP_IMAGES);
      int prevSwapBytes = GL11.glGetInteger(GL11.GL_UNPACK_SWAP_BYTES);
      int prevLsbFirst = GL11.glGetInteger(GL11.GL_UNPACK_LSB_FIRST);
      int prevPbo = GlGuard.unbindPixelUnpackBuffer();

      int texId = GL11.glGenTextures();
      try {
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
         GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
         GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
         GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
         GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
         GL11.glPixelStorei(GL12.GL_UNPACK_IMAGE_HEIGHT, 0);
         GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_IMAGES, 0);
         GL11.glPixelStorei(GL11.GL_UNPACK_SWAP_BYTES, 0);
         GL11.glPixelStorei(GL11.GL_UNPACK_LSB_FIRST, 0);

         GL11.glTexImage2D(
            GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
            decoded.width(), decoded.height(), 0,
            GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, decoded.rgba()
         );
         if (asset.generateMipmap) {
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
         } else {
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
         }
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

         if (asset.anisotropic) {
            GLCapabilities caps = GL.getCapabilities();
            if (caps.GL_EXT_texture_filter_anisotropic) {
               float maxAniso = GL11.glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT);
               GL11.glTexParameterf(
                  GL11.GL_TEXTURE_2D,
                  EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT,
                  Math.min(8.0F, Math.max(1.0F, maxAniso))
               );
            }
         }
         return texId;
      } finally {
         GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, prevAlign);
         GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, prevRowLen);
         GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, prevSkipRows);
         GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, prevSkipPixels);
         GL11.glPixelStorei(GL12.GL_UNPACK_IMAGE_HEIGHT, prevImgHeight);
         GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_IMAGES, prevSkipImages);
         GL11.glPixelStorei(GL11.GL_UNPACK_SWAP_BYTES, prevSwapBytes);
         GL11.glPixelStorei(GL11.GL_UNPACK_LSB_FIRST, prevLsbFirst);
         GlGuard.restorePixelUnpackBuffer(prevPbo);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
         GlGuard.syncActiveTexture(prevActive);
      }
   }
}
