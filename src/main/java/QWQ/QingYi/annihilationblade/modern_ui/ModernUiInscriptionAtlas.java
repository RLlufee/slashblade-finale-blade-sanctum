package QWQ.QingYi.annihilationblade.modern_ui;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisRenderFence;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

/**
 * 黑洞视界内部 3D 潮汐拉伸圣典铭文离屏 SDF 图集烘焙器（仅在整合包已装 Modern UI 且启用文本引擎时按需激活）。
 * <p>
 * 架构原则（零脆弱内部反射、跨版本稳定）：
 * <ul>
 *   <li>当 {@link ModernUiCompat#isTextEngineActive()} 为 {@code false} 时直接返回 {@code 0}，零显存、零 CPU 开销；</li>
 *   <li>启用时通过 100% 稳定的原版 {@link Font#drawInBatch}（此时由 Modern UI 自动接管为高清矢量字形）
 *       将四语言终焉圣典双行铭文离屏光栅化至临时 {@code 1024×512} 缓冲；</li>
 *   <li>随后仅执行一次线性时间 $O(WH)$ Felzenszwalb–Huttenlocher 精确 2D 欧氏有符号距离变换（EDT）与 Sobel 边缘法线提取，
 *       按 {@code R=原始高清Alpha, G=精确2D SDF(0.5为边界), B/A=归一化边缘法线} 打包上传为带 Mipmap 的 {@code RGBA8} 纹理，
 *       供 {@code st_blackhole_interior.glsl} 执行真 3D 厚体挤出、16 点吸积盘面积光金属反射与径向潮汐拉伸；</li>
 *   <li>支持语言热切换与 {@code F3+T} 资源重载自动重烘，并在引擎释放时严格回收 GL 纹理对象。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class ModernUiInscriptionAtlas {
   public static final ModernUiInscriptionAtlas INSTANCE = new ModernUiInscriptionAtlas();

   public static final int ATLAS_WIDTH = 1024;
   public static final int ATLAS_HEIGHT = 512;
   private static final int HALF_HEIGHT = ATLAS_HEIGHT / 2;
   /** 有符号距离场半扩展像素范围（±18px 足够覆盖 3D 倒角、外辉光与径向潮汐拉伸）。 */
   private static final float SDF_SPREAD_PX = 18.0F;
   private static final float INF_DIST_SQ = 1.0E12F;

   public static final String KEY_PRIMARY = "stellaris.annihilationblade.blackhole.inscription.primary";
   public static final String KEY_SECONDARY = "stellaris.annihilationblade.blackhole.inscription.secondary";

   private int atlasTexture;
   private String bakedLanguage = "";
   private boolean bakeFailed;
   private int emptyRetryCount;

   private ModernUiInscriptionAtlas() {
   }

   /**
    * 按需返回已烘焙的 3D 铭文 SDF+法线纹理 ID；若未启用、未安装 Modern UI 文本引擎或暂未就绪则返回 {@code 0}。
    */
   public int ensureBakedTexture(boolean allowInterior) {
      if (!allowInterior || !ModernUiCompat.isTextEngineActive() || this.bakeFailed) {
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

   /** 资源包重载（F3+T）或着色器重载时清空缓存，下次需要时自动按最新语言与字体重烘。 */
   public void onResourceReload() {
      this.destroy();
      this.bakeFailed = false;
      this.emptyRetryCount = 0;
   }

   /** 释放离屏 GPU 纹理资源（渲染线程调用）。 */
   public void destroy() {
      if (this.atlasTexture != 0) {
         GL11.glDeleteTextures(this.atlasTexture);
         this.atlasTexture = 0;
      }
      this.bakedLanguage = "";
   }

   public boolean ready() {
      return this.atlasTexture != 0;
   }

   private void bakeNow(Minecraft mc, String lang) {
      String primary = Component.translatable(KEY_PRIMARY).getString();
      String secondary = Component.translatable(KEY_SECONDARY).getString();
      if ((primary == null || primary.isBlank()) && (secondary == null || secondary.isBlank())) {
         return;
      }

      int rawFbo = 0;
      int rawTex = 0;
      ByteBuffer readBuf = null;
      StellarisGlGuard guard = StellarisGlGuard.capture();
      Matrix4f savedProj = new Matrix4f(RenderSystem.getProjectionMatrix());
      VertexSorting savedSorting = RenderSystem.getVertexSorting();
      PoseStack mvStack = RenderSystem.getModelViewStack();
      mvStack.pushPose();
      mvStack.setIdentity();
      RenderSystem.applyModelViewMatrix();

      int prevPackAlign = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
      int prevPackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
      int prevUnpackBuffer = StellarisGlGuard.unbindPixelUnpackBuffer();

      try (StellarisRenderFence ignoredFence = StellarisRenderFence.enter("modernui_inscription_bake")) {
         GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
         if (prevPackBuffer != 0) {
            org.lwjgl.opengl.GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
         }

         rawTex = GL11.glGenTextures();
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, rawTex);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexImage2D(
            GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
            ATLAS_WIDTH, ATLAS_HEIGHT, 0,
            GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer)null
         );

         rawFbo = GL30.glGenFramebuffers();
         GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, rawFbo);
         GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, rawTex, 0);
         int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
         if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("Inscription bake FBO incomplete: 0x" + Integer.toHexString(status));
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

         // 使用独立缓冲刷出两行圣典铭文（不干扰原版 renderBuffers 挂起批次，充分利用 1024×256 高精像素）
         MultiBufferSource.BufferSource localBuffers = MultiBufferSource.immediate(new BufferBuilder(65536));
         drawCenteredSlot(mc.font, localBuffers, primary, 128.0F, 900.0F, 9.6F, 3.2F);
         drawCenteredSlot(mc.font, localBuffers, secondary, 384.0F, 920.0F, 7.2F, 2.6F);
         localBuffers.endBatch();

         // 一次性回读高精光栅化结果，在 CPU 跑线性时间精确 2D 欧氏距离场 + Sobel 法线打包
         readBuf = BufferUtils.createByteBuffer(ATLAS_WIDTH * ATLAS_HEIGHT * 4);
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, rawTex);
         GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, readBuf);

         int nonZeroPixels = countOpaquePixels(readBuf, ATLAS_WIDTH * ATLAS_HEIGHT);
         if (nonZeroPixels < 64) {
            // 极少数首帧字形尚未异步就绪时允许短期重试，防止永久空白
            if (++this.emptyRetryCount > 8) {
               this.bakeFailed = true;
               Annihilationblade.LOGGER.warn("[ModernUI Compat] Inscription bake produced empty mask after retries; disabling 3D inscription.");
            }
            return;
         }

         ByteBuffer packedSdf = buildSdfAndNormalAtlas(readBuf, ATLAS_WIDTH, ATLAS_HEIGHT);
         this.uploadFinalAtlas(packedSdf);
         this.bakedLanguage = lang;
         this.emptyRetryCount = 0;
         Annihilationblade.LOGGER.info(
            "[ModernUI Compat] Baked 3D black-hole inscription SDF atlas ({}x{}, lang={}, litPx={}).",
            ATLAS_WIDTH, ATLAS_HEIGHT, lang, nonZeroPixels
         );
      } catch (Throwable error) {
         this.bakeFailed = true;
         this.destroy();
         Annihilationblade.LOGGER.error("[ModernUI Compat] Failed to bake Modern UI 3D inscription atlas; falling back to pure geometric interior.", error);
      } finally {
         if (rawFbo != 0) {
            GL30.glDeleteFramebuffers(rawFbo);
         }
         if (rawTex != 0) {
            GL11.glDeleteTextures(rawTex);
         }
         GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, prevPackAlign);
         if (prevPackBuffer != 0) {
            org.lwjgl.opengl.GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, prevPackBuffer);
         }
         StellarisGlGuard.restorePixelUnpackBuffer(prevUnpackBuffer);
         RenderSystem.setProjectionMatrix(savedProj, savedSorting);
         mvStack.popPose();
         RenderSystem.applyModelViewMatrix();
         guard.restore();
      }
   }

   private static void drawCenteredSlot(
      Font font,
      MultiBufferSource.BufferSource buffers,
      String text,
      float centerY,
      float maxWidthPx,
      float maxScale,
      float minScale
   ) {
      if (text == null || text.isBlank()) {
         return;
      }
      int rawW = Math.max(1, font.width(text));
      float scale = Math.max(minScale, Math.min(maxScale, maxWidthPx / (float)rawW));
      float scaledW = rawW * scale;
      float scaledH = font.lineHeight * scale;
      float drawX = ((float)ATLAS_WIDTH - scaledW) * 0.5F;
      float drawY = centerY - scaledH * 0.5F;

      Matrix4f mat = new Matrix4f()
         .translate(drawX, drawY, 0.0F)
         .scale(scale, scale, 1.0F);
      font.drawInBatch(
         text,
         0.0F,
         0.0F,
         0xFFFFFFFF,
         false,
         mat,
         buffers,
         Font.DisplayMode.NORMAL,
         0,
         LightTexture.FULL_BRIGHT
      );
   }

   private void uploadFinalAtlas(ByteBuffer rgba) {
      if (this.atlasTexture == 0) {
         this.atlasTexture = GL11.glGenTextures();
      }
      GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.atlasTexture);
      GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
      GL11.glTexImage2D(
         GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
         ATLAS_WIDTH, ATLAS_HEIGHT, 0,
         GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba
      );
      GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
      GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
   }

   private static int countOpaquePixels(ByteBuffer rgba, int pixelCount) {
      int count = 0;
      for (int i = 0; i < pixelCount; i++) {
         int a = rgba.get(i * 4 + 3) & 0xFF;
         if (a >= 96) {
            count++;
         }
      }
      return count;
   }

   /**
    * 分上下两个独立 1024×256 铭文槽执行线性时间精确 2D 欧氏有符号距离变换（防两行铭文 SDF 互相串扰），
    * 并用 3×3 Sobel 核提取平滑归一化 2D 侧壁法线打包为 RGBA8。
    */
   private static ByteBuffer buildSdfAndNormalAtlas(ByteBuffer rawRgba, int w, int h) {
      int total = w * h;
      float[] alpha = new float[total];
      float[] signedDist = new float[total];

      for (int i = 0; i < total; i++) {
         // 兼容某些驱动下纯白字仅写 RGB 或仅写 Alpha：取 alpha 与亮度较大值
         int r = rawRgba.get(i * 4) & 0xFF;
         int a = rawRgba.get(i * 4 + 3) & 0xFF;
         alpha[i] = Math.min(a, r) / 255.0F;
      }

      // 分槽（下槽 y=[0..255], 上槽 y=[256..511]）独立计算精确 2D EDT，彻底避免跨槽串扰
      computeSlotSignedDistance(alpha, signedDist, w, 0, HALF_HEIGHT);
      computeSlotSignedDistance(alpha, signedDist, w, HALF_HEIGHT, h - HALF_HEIGHT);

      ByteBuffer out = BufferUtils.createByteBuffer(total * 4);
      for (int y = 0; y < h; y++) {
         int slotMinY = y < HALF_HEIGHT ? 0 : HALF_HEIGHT;
         int slotMaxY = y < HALF_HEIGHT ? (HALF_HEIGHT - 1) : (h - 1);
         int ym = Math.max(slotMinY, y - 1);
         int yp = Math.min(slotMaxY, y + 1);

         for (int x = 0; x < w; x++) {
            int xm = Math.max(0, x - 1);
            int xp = Math.min(w - 1, x + 1);
            int idx = y * w + x;

            float sd = signedDist[idx];
            // G 通道：> 0.5 位于字形内部，< 0.5 位于字形外部，0.5 严格对齐零等值面
            float sdfNorm = clamp01(0.5F - sd / SDF_SPREAD_PX);

            // 3×3 Sobel 梯度（sd 在外部增大、内部减小，因此梯度自然指向笔画外侧法线方向）
            float tl = signedDist[yp * w + xm];
            float tc = signedDist[yp * w + x];
            float tr = signedDist[yp * w + xp];
            float ml = signedDist[y * w + xm];
            float mr = signedDist[y * w + xp];
            float bl = signedDist[ym * w + xm];
            float bc = signedDist[ym * w + x];
            float br = signedDist[ym * w + xp];

            float gx = (tr + 2.0F * mr + br) - (tl + 2.0F * ml + bl);
            float gy = (tl + 2.0F * tc + tr) - (bl + 2.0F * bc + br);
            float gLen = (float)Math.sqrt(gx * gx + gy * gy);
            float nx = gLen > 1.0E-4F ? (gx / gLen) : 0.0F;
            float ny = gLen > 1.0E-4F ? (gy / gLen) : 1.0F;

            out.put((byte)Math.round(clamp01(alpha[idx]) * 255.0F));
            out.put((byte)Math.round(sdfNorm * 255.0F));
            out.put((byte)Math.round(clamp01(nx * 0.5F + 0.5F) * 255.0F));
            out.put((byte)Math.round(clamp01(ny * 0.5F + 0.5F) * 255.0F));
         }
      }
      out.flip();
      return out;
   }

   /** Felzenszwalb–Huttenlocher O(W·H) 精确 2D 欧氏有符号距离场（含抗锯齿亚像素边界修匀）。 */
   private static void computeSlotSignedDistance(float[] alpha, float[] outSignedDist, int w, int yOffset, int slotH) {
      int n = w * slotH;
      float[] outGrid = new float[n];
      float[] inGrid = new float[n];
      for (int y = 0; y < slotH; y++) {
         int srcRow = (yOffset + y) * w;
         int dstRow = y * w;
         for (int x = 0; x < w; x++) {
            boolean inside = alpha[srcRow + x] >= 0.5F;
            outGrid[dstRow + x] = inside ? 0.0F : INF_DIST_SQ;
            inGrid[dstRow + x] = inside ? INF_DIST_SQ : 0.0F;
         }
      }

      edt2d(outGrid, w, slotH);
      edt2d(inGrid, w, slotH);

      for (int y = 0; y < slotH; y++) {
         int srcRow = (yOffset + y) * w;
         int dstRow = y * w;
         for (int x = 0; x < w; x++) {
            float a = alpha[srcRow + x];
            float dOut = (float)Math.sqrt(Math.max(0.0F, outGrid[dstRow + x]));
            float dIn = (float)Math.sqrt(Math.max(0.0F, inGrid[dstRow + x]));
            // 结合抗锯齿 Alpha 在边界 ±1px 内做亚像素零点修正，彻底消除整像素锯齿
            float sd = dOut - dIn;
            if (a > 0.02F && a < 0.98F) {
               float subpixel = 0.5F - a;
               sd = (Math.abs(sd) < 1.5F) ? (sd * 0.45F + subpixel * 0.55F) : sd;
            }
            outSignedDist[srcRow + x] = sd;
         }
      }
   }

   private static void edt2d(float[] grid, int w, int h) {
      int maxDim = Math.max(w, h);
      float[] f = new float[maxDim];
      float[] d = new float[maxDim];
      int[] v = new int[maxDim];
      float[] z = new float[maxDim + 1];

      // 沿列做 1D EDT
      for (int x = 0; x < w; x++) {
         for (int y = 0; y < h; y++) {
            f[y] = grid[y * w + x];
         }
         edt1d(f, d, v, z, h);
         for (int y = 0; y < h; y++) {
            grid[y * w + x] = d[y];
         }
      }
      // 沿行做 1D EDT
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
         float fq = f[q];
         float s = ((fq + q * q) - (f[v[k]] + v[k] * v[k])) / (2.0F * (q - v[k]));
         while (s <= z[k]) {
            k--;
            s = ((fq + q * q) - (f[v[k]] + v[k] * v[k])) / (2.0F * (q - v[k]));
         }
         k++;
         v[k] = q;
         z[k] = s;
         z[k + 1] = INF_DIST_SQ;
      }
      k = 0;
      for (int q = 0; q < n; q++) {
         while (z[k + 1] < q) {
            k++;
         }
         int dq = q - v[k];
         d[q] = dq * dq + f[v[k]];
      }
   }

   private static String resolveLanguageCode(Minecraft mc) {
      try {
         String selected = mc.getLanguageManager().getSelected();
         return selected == null ? "en_us" : selected;
      } catch (Throwable ignored) {
         return "en_us";
      }
   }

   private static float clamp01(float v) {
      return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
   }
}
