package QWQ.QingYi.annihilationblade.render_engine.target;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
/**
 * 立体体积星海光幕 2 附件浮点 MRT 目标（Step 3.7 · OpenGL 3.2 Core 全兼容）。
 * <p>
 * 全附件统一使用 {@code (GL_ONE, GL_ONE)} 加法累加（完全规避 GL 4.0 {@code glBlendFunci} 依赖），
 * 支持任意多层星海光幕无序重叠且遵循物理比尔-朗伯吸光定律：
 * <ul>
 *   <li>{@code Attachment 0 (RGBA16F, LINEAR)}：{@code outEmit} —— {@code RGB} = 体积星云线性 HDR 自发光累加，{@code A} = 累计物理光学吸收深度 {@code sumTau}；</li>
 *   <li>{@code Attachment 1 (RGBA16F, NEAREST)}：{@code outMeta} —— {@code R} = 加权入射距离 {@code sum(tNear * w)}，{@code G} = 权重和 {@code sum(w)}，{@code B} = 加权相变系数 {@code sum(phase * w)}，{@code A} = 断面棱辉权重。</li>
 * </ul>
 * Resolve 阶段按 {@code 1 - exp(-sumTau)} 还原极夜深靛吸光托底至 {@code body}，按 {@code tNear = R / max(G, 1e-4)}
 * 执行斜坡自适应 2×2 双边升采样（1.0× 直接 {@code texelFetch} 短路），并经保色相软膝盖将体积星云写回 {@code hdrGeo}。
 */
@OnlyIn(Dist.CLIENT)
public final class VeilTarget {
   private static final int[] DRAW_BUFFERS = new int[]{
      GL30.GL_COLOR_ATTACHMENT0,
      GL30.GL_COLOR_ATTACHMENT1
   };
   private static final float[] CLEAR_ZERO = new float[]{0.0F, 0.0F, 0.0F, 0.0F};

   private int fbo;
   private int allocWidth;
   private int allocHeight;
   private int activeWidth;
   private int activeHeight;
   private int emitTex;
   private int metaTex;

   public boolean ensureAllocated(int maxWidth, int maxHeight) {
      maxWidth = Math.max(1, maxWidth);
      maxHeight = Math.max(1, maxHeight);
      if (this.fbo != 0 && this.allocWidth == maxWidth && this.allocHeight == maxHeight) {
         return false;
      }
      RenderSystem.assertOnRenderThread();
      this.destroy();

      int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
      int prevDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
      int prevRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
      int prevPbo = GlGuard.unbindPixelUnpackBuffer();
      try {
         this.allocWidth = maxWidth;
         this.allocHeight = maxHeight;
         this.activeWidth = maxWidth;
         this.activeHeight = maxHeight;

         this.emitTex = GlStateManager._genTexture();
         GlStateManager._bindTexture(this.emitTex);
         GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, maxWidth, maxHeight, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer)null);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

         this.metaTex = GlStateManager._genTexture();
         GlStateManager._bindTexture(this.metaTex);
         GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, maxWidth, maxHeight, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer)null);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);

         this.fbo = GlStateManager.glGenFramebuffers();
         GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.fbo);
         GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, this.emitTex, 0);
         GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT1, GL11.GL_TEXTURE_2D, this.metaTex, 0);
         GL20.glDrawBuffers(DRAW_BUFFERS);

         int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
         if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("Incomplete VeilTarget framebuffer: 0x" + Integer.toHexString(status));
         }
         GL30.glClearBufferfv(GL30.GL_COLOR, 0, CLEAR_ZERO);
         GL30.glClearBufferfv(GL30.GL_COLOR, 1, CLEAR_ZERO);
         return true;
      } catch (Throwable throwable) {
         this.destroy();
         throw throwable;
      } finally {
         GlGuard.restorePixelUnpackBuffer(prevPbo);
         GlStateManager._bindTexture(prevTex);
         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDraw);
         GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevRead);
      }
   }

   public void bindAndClearActive(int targetW, int targetH) {
      this.activeWidth = Math.max(1, Math.min(this.allocWidth, targetW));
      this.activeHeight = Math.max(1, Math.min(this.allocHeight, targetH));
      GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.fbo);
      GL20.glDrawBuffers(DRAW_BUFFERS);

      int clearW = Math.min(this.allocWidth, this.activeWidth + 2);
      int clearH = Math.min(this.allocHeight, this.activeHeight + 2);
      boolean partial = clearW < this.allocWidth || clearH < this.allocHeight;
      if (partial) {
         GL11.glEnable(GL11.GL_SCISSOR_TEST);
         GL11.glScissor(0, 0, clearW, clearH);
      }
      GL30.glClearBufferfv(GL30.GL_COLOR, 0, CLEAR_ZERO);
      GL30.glClearBufferfv(GL30.GL_COLOR, 1, CLEAR_ZERO);
      if (partial) {
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
      }
      GlStateManager._viewport(0, 0, this.activeWidth, this.activeHeight);
   }

   public int emitTexture() {
      return this.emitTex;
   }

   public int metaTexture() {
      return this.metaTex;
   }

   public int width() {
      return Math.max(1, this.activeWidth);
   }

   public int height() {
      return Math.max(1, this.activeHeight);
   }

   public float uvMaxX() {
      return this.allocWidth <= 0 ? 1.0F : (float)this.activeWidth / (float)this.allocWidth;
   }

   public float uvMaxY() {
      return this.allocHeight <= 0 ? 1.0F : (float)this.activeHeight / (float)this.allocHeight;
   }

   public boolean ready() {
      return this.fbo != 0;
   }

   public void destroy() {
      if (this.fbo != 0) {
         RenderSystem.assertOnRenderThread();
         GL30.glDeleteFramebuffers(this.fbo);
         this.fbo = 0;
      }
      if (this.emitTex != 0) {
         RenderSystem.assertOnRenderThread();
         GlStateManager._deleteTexture(this.emitTex);
         this.emitTex = 0;
      }
      if (this.metaTex != 0) {
         RenderSystem.assertOnRenderThread();
         GlStateManager._deleteTexture(this.metaTex);
         this.metaTex = 0;
      }
      this.allocWidth = 0;
      this.allocHeight = 0;
      this.activeWidth = 0;
      this.activeHeight = 0;
   }
}
