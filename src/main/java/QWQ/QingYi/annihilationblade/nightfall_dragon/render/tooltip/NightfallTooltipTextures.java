package QWQ.QingYi.annihilationblade.nightfall_dragon.render.tooltip;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.systems.RenderSystem;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import javax.imageio.ImageIO;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;

/**
 * 魔龙夜陨 Tooltip 3.0 五张 512px 生产贴图的后台异步解码与限频上传纹理池。
 * <p>
 * <ul>
 *   <li>全部 5 张贴图在后台线程异步解码为原始非预乘 RGBA 字节；</li>
 *   <li>渲染线程调用 {@link #pumpUploadsForFrame(long)} 每帧最多上传 1 张纹理至 GPU，避免首次悬停帧率尖刺；</li>
 *   <li>上传全程使用 {@link GlGuard#saveAndResetUnpackState(int)} 隔离 PBO 与解包状态，资源重载或退出时安全释放。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallTooltipTextures {
   public enum Asset {
      BG_MAIN("/assets/annihilationblade/textures/nightfall/tooltip/nf_tooltip_bg_main.png", 512, 688),
      BG_DETAIL("/assets/annihilationblade/textures/nightfall/tooltip/nf_tooltip_bg_detail.png", 512, 688),
      FRAME_MAIN("/assets/annihilationblade/textures/nightfall/tooltip/nf_tooltip_frame_main.png", 512, 730),
      FRAME_DETAIL("/assets/annihilationblade/textures/nightfall/tooltip/nf_tooltip_frame_detail.png", 512, 730),
      DRAGON_HEAD("/assets/annihilationblade/textures/nightfall/tooltip/nf_tooltip_dragon_head.png", 512, 868),
      WING_FOLDED("/assets/annihilationblade/textures/nightfall/tooltip/nf_tooltip_wing_folded.png", 384, 628),
      WING_FOLDED_MASK("/assets/annihilationblade/textures/nightfall/tooltip/nf_tooltip_wing_folded_mask.png", 384, 628),
      WING_SPREAD("/assets/annihilationblade/textures/nightfall/tooltip/nf_tooltip_wing_spread.png", 512, 532),
      WING_SPREAD_MASK("/assets/annihilationblade/textures/nightfall/tooltip/nf_tooltip_wing_spread_mask.png", 512, 532);

      public final String classpathPath;
      public final int expectedWidth;
      public final int expectedHeight;

      Asset(String classpathPath, int expectedWidth, int expectedHeight) {
         this.classpathPath = classpathPath;
         this.expectedWidth = expectedWidth;
         this.expectedHeight = expectedHeight;
      }
   }

   public static final NightfallTooltipTextures INSTANCE = new NightfallTooltipTextures();

   private record DecodedImage(ByteBuffer rgba, int width, int height) {
   }

   private final Map<Asset, Integer> gpuTextures = new EnumMap<>(Asset.class);
   private final Map<Asset, int[]> gpuDims = new EnumMap<>(Asset.class);
   private final Map<Asset, CompletableFuture<DecodedImage>> decodingTasks = new EnumMap<>(Asset.class);
   private volatile boolean preloadStarted;
   private long lastUploadFrameSeq = -1L;

   private NightfallTooltipTextures() {
   }

   /** 启动后台异步预解码，避免首次悬停时才开始读盘解码。 */
   public synchronized void startBackgroundPreload() {
      if (this.preloadStarted) {
         return;
      }
      this.preloadStarted = true;
      for (Asset asset : Asset.values()) {
         this.requestDecodeLocked(asset);
      }
   }

   /**
    * 渲染线程每帧最多上传 2 张已完成后台解码的纹理，优先主碑与魔龙首及双姿态翼，避免首帧尖刺。
    */
   public void pumpUploadsForFrame(long frameSeq) {
      if (!this.preloadStarted) {
         this.startBackgroundPreload();
      }
      if (this.lastUploadFrameSeq == frameSeq) {
         return;
      }
      Asset[] priority = {
         Asset.BG_MAIN, Asset.FRAME_MAIN, Asset.DRAGON_HEAD,
         Asset.WING_FOLDED, Asset.WING_FOLDED_MASK,
         Asset.WING_SPREAD, Asset.WING_SPREAD_MASK,
         Asset.BG_DETAIL, Asset.FRAME_DETAIL
      };
      int uploaded = 0;
      for (Asset asset : priority) {
         CompletableFuture<DecodedImage> task;
         synchronized (this) {
            if (this.gpuTextures.containsKey(asset)) {
               continue;
            }
            task = this.decodingTasks.get(asset);
            if (task == null) {
               task = this.requestDecodeLocked(asset);
            }
         }
         if (!task.isDone()) {
            continue;
         }
         DecodedImage decoded = task.isCompletedExceptionally() ? null : task.getNow(null);
         int texId = decoded != null ? uploadTexture(decoded) : 0;
         synchronized (this) {
            if (!this.gpuTextures.containsKey(asset)) {
               this.gpuTextures.put(asset, texId);
               if (decoded != null && texId > 0) {
                  this.gpuDims.put(asset, new int[]{ decoded.width(), decoded.height() });
               }
            } else if (texId > 0) {
               GL11.glDeleteTextures(texId);
            }
            this.decodingTasks.remove(asset);
         }
         uploaded++;
         if (uploaded >= 2) {
            this.lastUploadFrameSeq = frameSeq;
            return;
         }
      }
      if (uploaded > 0) {
         this.lastUploadFrameSeq = frameSeq;
      }
   }

   /** 非阻塞读取已上传的 GPU 纹理 ID；未就绪时返回 0。 */
   public synchronized int textureId(Asset asset) {
      return this.gpuTextures.getOrDefault(asset, 0);
   }

   public synchronized int textureWidth(Asset asset) {
      int[] dims = this.gpuDims.get(asset);
      return dims != null ? dims[0] : asset.expectedWidth;
   }

   public synchronized int textureHeight(Asset asset) {
      int[] dims = this.gpuDims.get(asset);
      return dims != null ? dims[1] : asset.expectedHeight;
   }

   public boolean mainSteleReady() {
      return this.textureId(Asset.BG_MAIN) > 0 && this.textureId(Asset.FRAME_MAIN) > 0;
   }

   public boolean detailSteleReady() {
      return this.textureId(Asset.BG_DETAIL) > 0 && this.textureId(Asset.FRAME_DETAIL) > 0;
   }

   public boolean dragonHeadReady() {
      return this.textureId(Asset.DRAGON_HEAD) > 0;
   }

   public synchronized String statusText() {
      int ready = 0;
      for (Asset a : Asset.values()) {
         if (this.gpuTextures.getOrDefault(a, 0) > 0) {
            ready++;
         }
      }
      return ready + "/" + Asset.values().length;
   }

   /** 释放全部 GPU 纹理并重置预加载标记。 */
   public synchronized void destroyGpu() {
      int[] toDelete = new int[this.gpuTextures.size()];
      int count = 0;
      for (Integer id : this.gpuTextures.values()) {
         if (id != null && id > 0) {
            toDelete[count++] = id;
         }
      }
      this.gpuTextures.clear();
      this.gpuDims.clear();
      this.decodingTasks.clear();
      this.preloadStarted = false;
      this.lastUploadFrameSeq = -1L;

      if (count <= 0) {
         return;
      }
      final int n = count;
      Runnable deleter = () -> {
         for (int i = 0; i < n; i++) {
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
      try (InputStream stream = NightfallTooltipTextures.class.getResourceAsStream(asset.classpathPath)) {
         if (stream == null) {
            Annihilationblade.LOGGER.warn("[Nightfall Tooltip] Missing texture resource: {}", asset.classpathPath);
            return null;
         }
         BufferedImage image = ImageIO.read(stream);
         if (image == null) {
            Annihilationblade.LOGGER.warn("[Nightfall Tooltip] Failed to decode PNG: {}", asset.classpathPath);
            return null;
         }
         int w = image.getWidth();
         int h = image.getHeight();
         int[] argb = new int[w * h];
         image.getRGB(0, 0, w, h, argb, 0, w);
         ByteBuffer buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
         for (int p : argb) {
            buf.put((byte)((p >>> 16) & 0xFF));
            buf.put((byte)((p >>> 8) & 0xFF));
            buf.put((byte)(p & 0xFF));
            buf.put((byte)((p >>> 24) & 0xFF));
         }
         buf.flip();
         return new DecodedImage(buf, w, h);
      } catch (IOException | RuntimeException ex) {
         Annihilationblade.LOGGER.warn("[Nightfall Tooltip] Exception decoding {}: {}", asset.classpathPath, ex.toString());
         return null;
      }
   }

   private static int uploadTexture(DecodedImage decoded) {
      RenderSystem.assertOnRenderThread();
      int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
      GL13.glActiveTexture(GL13.GL_TEXTURE0);
      int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
      int texId = GL11.glGenTextures();
      try (GlGuard.UnpackStateGuard ignored = GlGuard.saveAndResetUnpackState(1)) {
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
         GL11.glTexImage2D(
            GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
            decoded.width(), decoded.height(), 0,
            GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, decoded.rgba()
         );
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
      } finally {
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
         GL13.glActiveTexture(prevActive);
      }
      return texId;
   }
}
