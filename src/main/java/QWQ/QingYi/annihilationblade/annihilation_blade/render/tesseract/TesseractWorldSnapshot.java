package QWQ.QingYi.annihilationblade.annihilation_blade.render.tesseract;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.dimension.TesseractDimension;
import QWQ.QingYi.annihilationblade.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.platform.GlStateManager;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

/**
 * 跨维度持久化真实 MC 世界 360° 时间切片快照（Step T5.5）。
 * <p>
 * 在主世界/下界/末地等非四维维度中，每当 {@link WorldCapture} 的 3×2 {@code RGBA16F} 立方图集就绪时，
 * 以极低开销（单次 {@code glBlitFramebuffer}，约每 16 帧刷新一次）将当前真实世界全景冻结拷贝至本类的独立纹理中。
 * 玩家跨维进入 {@code annihilationblade:tesseract_4d} 后，该快照纹理不受切维清理影响，直接绑定至
 * {@code ab_tesseract_4d.fsh} 的 {@code WorldSnapshotTex}，在四维超立方体时间窗中投射出“进入前真实世界与破碎战场”的无限拉丝时间切片！
 */
@OnlyIn(Dist.CLIENT)
public final class TesseractWorldSnapshot {
   public static final TesseractWorldSnapshot INSTANCE = new TesseractWorldSnapshot();

   private static final int COPY_INTERVAL_FRAMES = 16;

   private int snapshotTex;
   private int readFbo;
   private int writeFbo;
   private int snapshotFaceSize;
   private int snapshotW;
   private int snapshotH;
   private boolean valid;
   private int frameCounter;
   private int lastCopyFrame = -999;

   private TesseractWorldSnapshot() {
   }

   /**
    * 在渲染线程调用：若当前位于非四维世界且 {@link WorldCapture} 已就绪，周期性刷新冻结快照。
    * 处于四维空间内部时绝对冻结，绝不覆写进入前拍下的真实世界记忆！
    */
   public void maybeCaptureFromWorldCapture() {
      ClientLevel level = Minecraft.getInstance().level;
      if (level == null || TesseractDimension.isTesseract(level)) {
         return;
      }
      this.frameCounter++;
      if (this.valid && (this.frameCounter - this.lastCopyFrame) < COPY_INTERVAL_FRAMES) {
         return;
      }
      WorldCapture wc = WorldCapture.INSTANCE;
      if (!wc.ready() || wc.atlasTexture() == 0 || wc.faceSize() < 32 || wc.completedFaceCount() < 4) {
         return;
      }
      copyFromAtlas(wc.atlasTexture(), wc.faceSize());
   }

   private void copyFromAtlas(int srcAtlasTex, int faceSize) {
      int w = faceSize * 3;
      int h = faceSize * 2;
      int prevReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
      int prevDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
      int prevTex2D = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
      try {
         ensureTarget(w, h, faceSize);
         GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, this.readFbo);
         GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, srcAtlasTex, 0);

         GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.writeFbo);
         GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, this.snapshotTex, 0);

         GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);

         // 解绑源纹理防悬空引用
         GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, 0, 0);
         this.valid = true;
         this.lastCopyFrame = this.frameCounter;
      } catch (Throwable t) {
         Annihilationblade.LOGGER.warn("[Tesseract4D] Failed to snapshot WorldCapture atlas; will use procedural memory echo.", t);
      } finally {
         GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevReadFbo);
         GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDrawFbo);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex2D);
      }
   }

   private void ensureTarget(int w, int h, int faceSize) {
      if (this.snapshotTex != 0 && this.snapshotW == w && this.snapshotH == h) {
         return;
      }
      if (this.snapshotTex != 0) {
         GlStateManager._deleteTexture(this.snapshotTex);
         this.snapshotTex = 0;
      }
      int prevPbo = GlGuard.unbindPixelUnpackBuffer();
      try {
         this.snapshotTex = GlStateManager._genTexture();
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.snapshotTex);
         GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, w, h, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer)null);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
      } finally {
         GlGuard.restorePixelUnpackBuffer(prevPbo);
      }
      if (this.readFbo == 0) {
         this.readFbo = GL30.glGenFramebuffers();
      }
      if (this.writeFbo == 0) {
         this.writeFbo = GL30.glGenFramebuffers();
      }
      this.snapshotW = w;
      this.snapshotH = h;
      this.snapshotFaceSize = faceSize;
   }

   public boolean isValid() {
      return this.valid && this.snapshotTex != 0;
   }

   public int textureId() {
      return this.snapshotTex;
   }

   public float faceSize() {
      return Math.max(32.0F, (float)this.snapshotFaceSize);
   }

   /** 登出或销毁 GPU 资源时释放。注意：切维时不调用，确保进入四维空间后依然保留原世界时间切片！ */
   public void destroy() {
      if (this.readFbo != 0) {
         GL30.glDeleteFramebuffers(this.readFbo);
         this.readFbo = 0;
      }
      if (this.writeFbo != 0) {
         GL30.glDeleteFramebuffers(this.writeFbo);
         this.writeFbo = 0;
      }
      if (this.snapshotTex != 0) {
         GlStateManager._deleteTexture(this.snapshotTex);
         this.snapshotTex = 0;
      }
      this.snapshotW = 0;
      this.snapshotH = 0;
      this.snapshotFaceSize = 0;
      this.valid = false;
      this.lastCopyFrame = -999;
   }
}
