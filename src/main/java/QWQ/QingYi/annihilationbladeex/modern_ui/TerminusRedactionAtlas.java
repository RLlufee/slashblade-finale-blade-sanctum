package QWQ.QingYi.annihilationbladeex.modern_ui;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.ImmediatelyFastCompat;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.RenderFence;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/**
 * 虚无权域 3D 空间删档判决铭文 4 槽离屏 SDF 图集烘焙器（双向兼容 Modern UI）。
 * <p>
 * 与 {@link ModernUiInscriptionAtlas} 完全隔离（零触碰无尽星空黑洞铭文），复用相同的
 * {@link Font#drawInBatch} + 线性时间 Felzenszwalb–Huttenlocher 2D EDT 算法：
 * <ul>
 *   <li>当整合包已安装并启用 Modern UI 现代文本引擎时，懒烘焙 {@code 1024×512}（4 条 {@code 1024×128} 独立槽位）
 *       高清四语言矢量判决铭文 SDF（{@code R=Alpha, G=精确2D SDF(0.5边界)}）；</li>
 *   <li>未安装 Modern UI 或关闭现代文本引擎时直接返回 {@code 0}（零显存、零 CPU 开销），
 *       由 {@code ab_void_glyphs.glsl} 纯矢量 SDF 等宽字形无缝兜底；</li>
 *   <li>支持语言热切换与 {@code F3+T} 资源重载自动重烘，并在资源释放时回收 GL 纹理。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusRedactionAtlas {
   public static final TerminusRedactionAtlas INSTANCE = new TerminusRedactionAtlas();

   public static final int ATLAS_WIDTH = 1024;
   public static final int ATLAS_HEIGHT = 512;
   public static final int SLOT_COUNT = 4;
   private static final int SLOT_HEIGHT = ATLAS_HEIGHT / SLOT_COUNT;
   private static final float SDF_SPREAD_PX = 16.0F;
   private static final float INF_DIST_SQ = 1.0E12F;

   private static final String[] SLOT_KEYS = {
      "terminus.void_dominion.inscription.0",
      "terminus.void_dominion.inscription.1",
      "terminus.void_dominion.inscription.2",
      "terminus.void_dominion.inscription.3"
   };

   private static final String[] FALLBACK_TEXT = {
      "REALITY FORMAT // ACTIVE",
      "[ CAUSAL RECORD :: PURGED ]",
      "VOID DOMINION // NULLIFY",
      "ERR::0x0000 // [REDACTED]"
   };

   private int atlasTexture;
   private String bakedLanguage = "";
   private boolean bakeFailed;
   private int emptyRetryCount;

   private TerminusRedactionAtlas() {
   }

   /** 按需返回 4 槽 SDF 图集纹理 ID；未安装/未启用 Modern UI 或暂未就绪返回 {@code 0}。 */
   public int ensureBakedTexture() {
      if (!ModernUiCompat.isTextEngineActive() || this.bakeFailed) {
         return 0;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.font == null) {
         return 0;
      }
      String lang = resolveLanguageCode(mc);
      if (this.atlasTexture != 0 && lang.equals(this.bakedLanguage)) {
         return this.atlasTexture;
      }
      this.bakeNow(mc, lang);
      return this.atlasTexture;
   }

   public void onResourceReload() {
      this.destroy();
      this.bakeFailed = false;
      this.emptyRetryCount = 0;
   }

   public void destroy() {
      if (this.atlasTexture != 0) {
         GL11.glDeleteTextures(this.atlasTexture);
         this.atlasTexture = 0;
      }
      this.bakedLanguage = "";
   }

   private void bakeNow(Minecraft mc, String lang) {
      String[] lines = new String[SLOT_COUNT];
      for (int i = 0; i < SLOT_COUNT; i++) {
         String resolved = Component.translatable(SLOT_KEYS[i]).getString();
         lines[i] = (resolved == null || resolved.isBlank() || resolved.equals(SLOT_KEYS[i])) ? FALLBACK_TEXT[i] : resolved;
      }

      int rawFbo = 0;
      int rawTex = 0;
      ImmediatelyFastCompat.flushHudBatchingIfActive();
      GlGuard guard = GlGuard.capture();
      Matrix4f savedProj = new Matrix4f(RenderSystem.getProjectionMatrix());
      VertexSorting savedSorting = RenderSystem.getVertexSorting();
      Matrix4fStack mvStack = RenderSystem.getModelViewStack();
      mvStack.pushMatrix();
      mvStack.identity();
      RenderSystem.applyModelViewMatrix();

      int prevPackAlign = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
      int prevPackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
      int prevUnpackBuffer = GlGuard.unbindPixelUnpackBuffer();

      try (RenderFence ignoredFence = RenderFence.enter("terminus_redaction_atlas_bake")) {
         GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
         if (prevPackBuffer != 0) {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
         }

         rawTex = GL11.glGenTextures();
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, rawTex);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, ATLAS_WIDTH, ATLAS_HEIGHT, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer)null);

         rawFbo = GL30.glGenFramebuffers();
         GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, rawFbo);
         GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, rawTex, 0);
         if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("Redaction atlas FBO incomplete");
         }

         GL11.glDisable(GL11.GL_SCISSOR_TEST);
         GL11.glViewport(0, 0, ATLAS_WIDTH, ATLAS_HEIGHT);
         GL11.glClearColor(0.0F, 0.0F, 0.0F, 0.0F);
         GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
         RenderSystem.disableCull();
         RenderSystem.enableBlend();
         RenderSystem.defaultBlendFunc();

         Matrix4f ortho = new Matrix4f().setOrtho(0.0F, (float)ATLAS_WIDTH, (float)ATLAS_HEIGHT, 0.0F, -1000.0F, 1000.0F);
         RenderSystem.setProjectionMatrix(ortho, VertexSorting.ORTHOGRAPHIC_Z);

         try (ByteBufferBuilder localAlloc = new ByteBufferBuilder(65536)) {
            MultiBufferSource.BufferSource localBuffers = MultiBufferSource.immediate(localAlloc);
            for (int i = 0; i < SLOT_COUNT; i++) {
               float centerY = i * SLOT_HEIGHT + SLOT_HEIGHT * 0.5F;
               drawCenteredSlot(mc.font, localBuffers, lines[i], centerY, 960.0F, 8.8F, 3.2F);
            }
            localBuffers.endBatch();
         }

         ByteBuffer readBuf = BufferUtils.createByteBuffer(ATLAS_WIDTH * ATLAS_HEIGHT * 4);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, rawTex);
         GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, readBuf);

         int lit = 0;
         for (int i = 0; i < ATLAS_WIDTH * ATLAS_HEIGHT; i++) {
            if ((readBuf.get(i * 4 + 3) & 0xFF) >= 96) {
               lit++;
            }
         }
         if (lit < 64) {
            if (++this.emptyRetryCount > 8) {
               this.bakeFailed = true;
            }
            return;
         }

         ByteBuffer packed = buildSdfAtlas(readBuf, ATLAS_WIDTH, ATLAS_HEIGHT);
         if (this.atlasTexture == 0) {
            this.atlasTexture = GL11.glGenTextures();
         }
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.atlasTexture);
         GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, ATLAS_WIDTH, ATLAS_HEIGHT, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, packed);
         GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);

         this.bakedLanguage = lang;
         this.emptyRetryCount = 0;
         AnnihilationBladeEX.LOGGER.info("[Terminus Redaction] Baked 4-slot 3D SDF inscription atlas ({}x{}, lang={}, litPx={}).", ATLAS_WIDTH, ATLAS_HEIGHT, lang, lit);
      } catch (Throwable error) {
         this.bakeFailed = true;
         this.destroy();
         AnnihilationBladeEX.LOGGER.warn("[Terminus Redaction] SDF inscription bake failed; falling back to procedural vector glyphs: {}", error.toString());
      } finally {
         if (rawFbo != 0) GL30.glDeleteFramebuffers(rawFbo);
         if (rawTex != 0) GL11.glDeleteTextures(rawTex);
         GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, prevPackAlign);
         if (prevPackBuffer != 0) GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, prevPackBuffer);
         GlGuard.restorePixelUnpackBuffer(prevUnpackBuffer);
         RenderSystem.setProjectionMatrix(savedProj, savedSorting);
         mvStack.popMatrix();
         RenderSystem.applyModelViewMatrix();
         guard.restore();
      }
   }

   private static void drawCenteredSlot(Font font, MultiBufferSource.BufferSource buffers, String text, float centerY, float maxW, float maxScale, float minScale) {
      int rawW = Math.max(1, font.width(text));
      float scale = Math.max(minScale, Math.min(maxScale, maxW / (float)rawW));
      float drawX = ((float)ATLAS_WIDTH - rawW * scale) * 0.5F;
      float drawY = centerY - font.lineHeight * scale * 0.5F;
      Matrix4f mat = new Matrix4f().translate(drawX, drawY, 0.0F).scale(scale, scale, 1.0F);
      font.drawInBatch(text, 0.0F, 0.0F, 0xFFFFFFFF, false, mat, buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
   }

   private static ByteBuffer buildSdfAtlas(ByteBuffer rawRgba, int w, int h) {
      int total = w * h;
      float[] alpha = new float[total];
      float[] sd = new float[total];
      for (int i = 0; i < total; i++) {
         int r = rawRgba.get(i * 4) & 0xFF;
         int a = rawRgba.get(i * 4 + 3) & 0xFF;
         alpha[i] = Math.min(a, r) / 255.0F;
      }
      for (int s = 0; s < SLOT_COUNT; s++) {
         computeSlotSdf(alpha, sd, w, s * SLOT_HEIGHT, SLOT_HEIGHT);
      }
      ByteBuffer out = BufferUtils.createByteBuffer(total * 4);
      for (int i = 0; i < total; i++) {
         float a = clamp01(alpha[i]);
         float sdf = clamp01(0.5F - sd[i] / SDF_SPREAD_PX);
         byte ba = (byte)Math.round(a * 255.0F);
         byte bs = (byte)Math.round(sdf * 255.0F);
         out.put(ba).put(bs).put((byte)128).put((byte)255);
      }
      out.flip();
      return out;
   }

   private static void computeSlotSdf(float[] alpha, float[] outSd, int w, int yOff, int slotH) {
      int n = w * slotH;
      float[] outG = new float[n];
      float[] inG = new float[n];
      for (int y = 0; y < slotH; y++) {
         int sr = (yOff + y) * w;
         int dr = y * w;
         for (int x = 0; x < w; x++) {
            boolean inside = alpha[sr + x] >= 0.5F;
            outG[dr + x] = inside ? 0.0F : INF_DIST_SQ;
            inG[dr + x] = inside ? INF_DIST_SQ : 0.0F;
         }
      }
      edt2d(outG, w, slotH);
      edt2d(inG, w, slotH);
      for (int y = 0; y < slotH; y++) {
         int sr = (yOff + y) * w;
         int dr = y * w;
         for (int x = 0; x < w; x++) {
            float a = alpha[sr + x];
            float d = (float)Math.sqrt(Math.max(0.0F, outG[dr + x])) - (float)Math.sqrt(Math.max(0.0F, inG[dr + x]));
            if (a > 0.02F && a < 0.98F && Math.abs(d) < 1.5F) {
               d = d * 0.45F + (0.5F - a) * 0.55F;
            }
            outSd[sr + x] = d;
         }
      }
   }

   private static void edt2d(float[] grid, int w, int h) {
      int maxDim = Math.max(w, h);
      float[] f = new float[maxDim];
      float[] d = new float[maxDim];
      int[] v = new int[maxDim];
      float[] z = new float[maxDim + 1];
      for (int x = 0; x < w; x++) {
         for (int y = 0; y < h; y++) f[y] = grid[y * w + x];
         edt1d(f, d, v, z, h);
         for (int y = 0; y < h; y++) grid[y * w + x] = d[y];
      }
      for (int y = 0; y < h; y++) {
         int row = y * w;
         System.arraycopy(grid, row, f, 0, w);
         edt1d(f, d, v, z, w);
         System.arraycopy(d, 0, grid, row, w);
      }
   }

   private static void edt1d(float[] f, float[] d, int[] v, float[] z, int n) {
      int k = 0;
      v[0] = 0;
      z[0] = -INF_DIST_SQ;
      z[1] = INF_DIST_SQ;
      for (int q = 1; q < n; q++) {
         float s = ((f[q] + (float)q * q) - (f[v[k]] + (float)v[k] * v[k])) / (2.0F * (q - v[k]));
         while (s <= z[k]) {
            k--;
            s = ((f[q] + (float)q * q) - (f[v[k]] + (float)v[k] * v[k])) / (2.0F * (q - v[k]));
         }
         k++;
         v[k] = q;
         z[k] = s;
         z[k + 1] = INF_DIST_SQ;
      }
      k = 0;
      for (int q = 0; q < n; q++) {
         while (z[k + 1] < q) k++;
         float dq = q - v[k];
         d[q] = dq * dq + f[v[k]];
      }
   }

   private static float clamp01(float v) {
      return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
   }

   private static String resolveLanguageCode(Minecraft mc) {
      try {
         String code = mc.getLanguageManager().getSelected();
         return code != null ? code : "en_us";
      } catch (Throwable ignored) {
         return "en_us";
      }
   }
}
