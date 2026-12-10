package QWQ.QingYi.annihilationblade.render.client.pipeline;

import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;

/**
 * 不带深度附件的离屏颜色目标，可选 HDR（RGBA16F）或单通道浮点（R32F）格式。
 * <p>
 * 基于原版 {@link TextureTarget} 创建（保证帧缓冲句柄、清屏、绑定都走原版逻辑），
 * 创建后再把颜色纹理重新分配为浮点格式；帧缓冲附件引用的是纹理名，因此无需重新挂接。
 */
@OnlyIn(Dist.CLIENT)
public final class FxTarget {
   public enum Format {
      RGBA8(GL11.GL_RGBA8, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE),
      RGBA16F(GL30.GL_RGBA16F, GL11.GL_RGBA, GL11.GL_FLOAT),
      RG16F(GL30.GL_RG16F, GL30.GL_RG, GL11.GL_FLOAT),
      R16F(GL30.GL_R16F, GL11.GL_RED, GL11.GL_FLOAT),
      R32F(GL30.GL_R32F, GL11.GL_RED, GL11.GL_FLOAT);

      public final int internal;
      public final int format;
      public final int type;

      Format(int internal, int format, int type) {
         this.internal = internal;
         this.format = format;
         this.type = type;
      }
   }

   private static final float[] CLEAR_ZERO = new float[]{0.0F, 0.0F, 0.0F, 0.0F};

   private final Format format;
   private TextureTarget target;

   public FxTarget(Format format) {
      this.format = format;
   }

   /** 确保尺寸匹配；返回 true 表示发生了重建。 */
   public boolean ensure(int width, int height) {
      width = Math.max(1, width);
      height = Math.max(1, height);
      if (this.target != null && this.target.width == width && this.target.height == height) {
         return false;
      }
      if (this.target == null) {
         this.target = new TextureTarget(width, height, false, Minecraft.ON_OSX);
      } else {
         this.target.resize(width, height, Minecraft.ON_OSX);
      }
      try {
         this.reformat();
      } catch (Throwable throwable) {
         // 帧缓冲重建失败时立刻释放半成品对象并置空，避免下次 ensure 误以为目标已就绪
         this.destroy();
         throw throwable;
      }
      this.target.setClearColor(0.0F, 0.0F, 0.0F, 0.0F);
      this.target.clear(Minecraft.ON_OSX);
      return true;
   }

   private void reformat() {
      int previousTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
      int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
      int prevPbo = StellarisGlGuard.unbindPixelUnpackBuffer();
      try {
         GlStateManager._bindTexture(this.target.getColorTextureId());
         GlStateManager._texImage2D(GL11.GL_TEXTURE_2D, 0, this.format.internal, this.target.width, this.target.height, 0, this.format.format, this.format.type, null);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, this.format == Format.R32F ? GL11.GL_NEAREST : GL11.GL_LINEAR);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, this.format == Format.R32F ? GL11.GL_NEAREST : GL11.GL_LINEAR);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL30.GL_CLAMP_TO_EDGE);
         GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL30.GL_CLAMP_TO_EDGE);
         if (this.format == Format.R32F) {
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
         }
         GlStateManager._bindTexture(previousTex);
         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.target.frameBufferId);
         int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
         GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
         if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            throw new IllegalStateException("Incomplete FxTarget framebuffer for format " + this.format + ": 0x" + Integer.toHexString(status));
         }
      } finally {
         StellarisGlGuard.restorePixelUnpackBuffer(prevPbo);
      }
   }

   public void bindWrite() {
      this.target.bindWrite(true);
   }

   public void clear() {
      if (this.target == null) {
         return;
      }
      // 绕过原版 TextureTarget.clear() 的状态缓存依赖，直接强制全通道清零 Attachment 0，
      // 避免外部残留 colorMask / scissor / drawBuffer 导致清屏静默失效，且绝不触碰外挂共享 D24 深度缓冲
      boolean scissorWasOn = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
      if (scissorWasOn) {
         GL11.glDisable(GL11.GL_SCISSOR_TEST);
      }
      GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, this.target.frameBufferId);
      GlStateManager._viewport(0, 0, this.target.width, this.target.height);
      RenderSystem.colorMask(true, true, true, true);
      GL11.glColorMask(true, true, true, true);
      GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
      GL30.glClearBufferfv(GL11.GL_COLOR, 0, CLEAR_ZERO);
      if (scissorWasOn) {
         GL11.glEnable(GL11.GL_SCISSOR_TEST);
      }
   }

   public int texture() {
      return this.target == null ? 0 : this.target.getColorTextureId();
   }

   public int framebuffer() {
      return this.target == null ? 0 : this.target.frameBufferId;
   }

   public int width() {
      return this.target == null ? 1 : this.target.width;
   }

   public int height() {
      return this.target == null ? 1 : this.target.height;
   }

   public boolean ready() {
      return this.target != null;
   }

   public void destroy() {
      if (this.target != null) {
         RenderSystem.assertOnRenderThread();
         this.target.destroyBuffers();
         this.target = null;
      }
   }
}
