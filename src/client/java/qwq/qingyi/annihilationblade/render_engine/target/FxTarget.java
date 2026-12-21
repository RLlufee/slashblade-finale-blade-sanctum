package qwq.qingyi.annihilationblade.render_engine.target;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;

/**
 * 不带深度附件的离屏颜色目标，可选 HDR（RGBA16F）或单通道浮点（R32F）格式（26.1.2 纯原生 OpenGL FBO 版）。
 * <p>
 * MC 26.1.2 已将 {@code TextureTarget} 重构为 Blaze3D {@code GpuTexture} 封装且移除了直访 {@code frameBufferId} 与
 * {@code getColorTextureId()}，因此本类直接创建原生 OpenGL FBO + 2D 浮点纹理并经由 {@link EngineGlState} /
 * {@link GlStateManager} 同步四方缓存，保持与 {@link MrtTarget}、{@link SceneTarget} 完全一致的显存与状态隔离语义。
 */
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
    private int fboId;
    private int colorTexId;
    private int width;
    private int height;

    public FxTarget(Format format) {
        this.format = format;
    }

    /** 确保尺寸匹配；返回 true 表示发生了重建。 */
    public boolean ensure(int width, int height) {
        width = Math.max(1, width);
        height = Math.max(1, height);
        if (this.fboId != 0 && this.colorTexId != 0 && this.width == width && this.height == height) {
            return false;
        }
        RenderSystem.assertOnRenderThread();
        this.destroy();

        int previousTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int prevPbo = GlGuard.unbindPixelUnpackBuffer();

        int newTex = 0;
        int newFbo = 0;
        try {
            newTex = GlStateManager._genTexture();
            GlStateManager._bindTexture(newTex);
            GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D,
                    0,
                    this.format.internal,
                    width,
                    height,
                    0,
                    this.format.format,
                    this.format.type,
                    (ByteBuffer) null
            );
            int filter = this.format == Format.R32F ? GL11.GL_NEAREST : GL11.GL_LINEAR;
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL30.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL30.GL_CLAMP_TO_EDGE);
            if (this.format == Format.R32F) {
                GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
            }

            newFbo = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, newFbo);
            GlStateManager._glFramebufferTexture2D(
                    GL30.GL_FRAMEBUFFER,
                    GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D,
                    newTex,
                    0
            );
            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException(
                        "Incomplete FxTarget framebuffer for format " + this.format + ": 0x" + Integer.toHexString(status)
                );
            }

            boolean scissorWasOn = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
            if (scissorWasOn) {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }
            EngineGlState.colorMask(true, true, true, true);
            GL11.glColorMask(true, true, true, true);
            GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
            GL30.glClearBufferfv(GL11.GL_COLOR, 0, CLEAR_ZERO);
            if (scissorWasOn) {
                GL11.glEnable(GL11.GL_SCISSOR_TEST);
            }

            this.colorTexId = newTex;
            this.fboId = newFbo;
            this.width = width;
            this.height = height;
            newTex = 0;
            newFbo = 0;
            return true;
        } catch (Throwable throwable) {
            if (newFbo != 0) {
                GL30.glDeleteFramebuffers(newFbo);
            }
            if (newTex != 0) {
                GlStateManager._deleteTexture(newTex);
            }
            this.destroy();
            throw throwable;
        } finally {
            GlStateManager._bindTexture(previousTex);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
            GlGuard.restorePixelUnpackBuffer(prevPbo);
        }
    }

    public void bindWrite() {
        if (this.fboId == 0) {
            return;
        }
        EngineGlState.bindFramebuffer(GL30.GL_FRAMEBUFFER, this.fboId);
        EngineGlState.viewport(0, 0, this.width, this.height);
    }

    public void clear() {
        if (this.fboId == 0) {
            return;
        }
        // 强制全通道清零 Attachment 0，避免外部残留 colorMask / scissor / drawBuffer 导致清屏静默失效，且绝不触碰外挂共享 D24 深度缓冲
        boolean scissorWasOn = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        if (scissorWasOn) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }
        EngineGlState.bindFramebuffer(GL30.GL_FRAMEBUFFER, this.fboId);
        EngineGlState.viewport(0, 0, this.width, this.height);
        EngineGlState.colorMask(true, true, true, true);
        GL11.glColorMask(true, true, true, true);
        GL11.glDrawBuffer(GL30.GL_COLOR_ATTACHMENT0);
        GL30.glClearBufferfv(GL11.GL_COLOR, 0, CLEAR_ZERO);
        if (scissorWasOn) {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
        }
    }

    public int texture() {
        return this.colorTexId;
    }

    public int framebuffer() {
        return this.fboId;
    }

    public int width() {
        return this.fboId == 0 ? 1 : this.width;
    }

    public int height() {
        return this.fboId == 0 ? 1 : this.height;
    }

    public boolean ready() {
        return this.fboId != 0 && this.colorTexId != 0;
    }

    public void destroy() {
        if (this.fboId != 0 || this.colorTexId != 0) {
            if (RenderSystem.isOnRenderThread()) {
                if (this.fboId != 0) {
                    GL30.glDeleteFramebuffers(this.fboId);
                }
                if (this.colorTexId != 0) {
                    GlStateManager._deleteTexture(this.colorTexId);
                }
            }
            this.fboId = 0;
            this.colorTexId = 0;
            this.width = 0;
            this.height = 0;
        }
    }
}
