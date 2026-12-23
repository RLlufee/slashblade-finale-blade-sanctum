package qwq.qingyi.annihilationblade.render_engine.gl;

import com.mojang.blaze3d.opengl.GlStateManager;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

/**
 * 26.1.2 OpenGL 状态统一封装中心（替代已从 {@code RenderSystem} 移除的全部底层 GL 状态方法）。
 * <p>
 * 所有 Mojang / Iris / ImmediatelyFast 跟踪的 GL 状态（FBO、Viewport、Program、0..11 纹理绑定、
 * Blend、Depth、Cull、Scissor、ColorMask）全部经由 {@link GlStateManager} 提交，保证四方缓存 100% 同步；
 * 同时严格规避 {@code GlStateManager.TEXTURE_COUNT = 12} 的越界陷阱（12..15 高槽位走原生 {@code GL13/GL11}）。
 */
public final class EngineGlState {
    /** MC 26.1.2 {@code GlStateManager.TEXTURES} 数组硬上限为 12（0..11）。 */
    public static final int MOJANG_TEXTURE_SLOTS = 12;

    private static final int[] TRACKED_SHADER_TEXTURES = new int[GlGuard.TRACKED_TEXTURE_UNITS];
    private static final float[] SHADER_COLOR = new float[]{1.0F, 1.0F, 1.0F, 1.0F};
    private static final Matrix4f PROJECTION_MATRIX = new Matrix4f();
    private static final Matrix4f SAVED_PROJECTION_MATRIX = new Matrix4f();

    private EngineGlState() {
    }

    public static void enableBlend() {
        GlStateManager._enableBlend();
        GL11.glEnable(GL11.GL_BLEND);
    }

    public static void disableBlend() {
        GlStateManager._disableBlend();
        GL11.glDisable(GL11.GL_BLEND);
    }

    public static void defaultBlendFunc() {
        blendFuncSeparate(
                GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ZERO
        );
    }

    public static void blendFunc(int srcFactor, int dstFactor) {
        blendFuncSeparate(srcFactor, dstFactor, srcFactor, dstFactor);
    }

    public static void blendFuncSeparate(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
        GlStateManager._blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
        GL14.glBlendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
    }

    public static void blendEquation(int mode) {
        GL14.glBlendEquation(mode);
    }

    public static void blendEquationSeparate(int modeRgb, int modeAlpha) {
        GL20.glBlendEquationSeparate(modeRgb, modeAlpha);
    }

    public static void enableDepthTest() {
        GlStateManager._enableDepthTest();
        GL11.glEnable(GL11.GL_DEPTH_TEST);
    }

    public static void disableDepthTest() {
        GlStateManager._disableDepthTest();
        GL11.glDisable(GL11.GL_DEPTH_TEST);
    }

    public static void depthFunc(int func) {
        GlStateManager._depthFunc(func);
        GL11.glDepthFunc(func);
    }

    public static void depthMask(boolean write) {
        GlStateManager._depthMask(write);
        GL11.glDepthMask(write);
    }

    public static void enableCull() {
        GlStateManager._enableCull();
        GL11.glEnable(GL11.GL_CULL_FACE);
    }

    public static void disableCull() {
        GlStateManager._disableCull();
        GL11.glDisable(GL11.GL_CULL_FACE);
    }

    /** 按 MC 26.1.2 {@code GlStateManager._colorMask(int)} 位掩码规范（R=1, G=2, B=4, A=8）更新颜色写掩码。 */
    public static void colorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        int mask = (red ? 1 : 0) | (green ? 2 : 0) | (blue ? 4 : 0) | (alpha ? 8 : 0);
        GlStateManager._colorMask(mask);
        GL11.glColorMask(red, green, blue, alpha);
    }

    public static void enableScissor(int x, int y, int width, int height) {
        GlStateManager._enableScissorTest();
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GlStateManager._scissorBox(x, y, width, height);
    }

    public static void disableScissor() {
        GlStateManager._disableScissorTest();
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    public static void viewport(int x, int y, int width, int height) {
        GlStateManager._viewport(x, y, width, height);
    }

    public static void bindFramebuffer(int target, int fboId) {
        GlStateManager._glBindFramebuffer(target, fboId);
        GL30.glBindFramebuffer(target, fboId);
    }

    public static void useProgram(int programId) {
        GlStateManager._glUseProgram(programId);
    }

    public static void clearColor(float r, float g, float b, float a) {
        GL11.glClearColor(r, g, b, a);
    }

    public static void clear(int mask) {
        GlStateManager._clear(mask);
    }

    /** 切换激活纹理单元（0..11 同步 Mojang 缓存并硬件落盘，12..15 走原生 GL13 避免越界）。 */
    public static void activeTextureUnit(int unit) {
        int glUnit = GL13.GL_TEXTURE0 + unit;
        if (unit >= 0 && unit < MOJANG_TEXTURE_SLOTS) {
            GlStateManager._activeTexture(glUnit);
        }
        GL13.glActiveTexture(glUnit);
    }

    /** 绑定 2D 纹理到指定单元（0..11 经 GlStateManager 同步缓存并强制原生落盘，防止高槽位切换后 TEXTURE0 错位）。 */
    public static void bindTexture2D(int unit, int texId) {
        if (unit < 0 || unit >= GlGuard.TRACKED_TEXTURE_UNITS) {
            return;
        }
        int glUnit = GL13.GL_TEXTURE0 + unit;
        if (unit < MOJANG_TEXTURE_SLOTS) {
            GlStateManager._activeTexture(glUnit);
            GL13.glActiveTexture(glUnit);
            GlStateManager._bindTexture(texId);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
        } else {
            GL13.glActiveTexture(glUnit);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
        }
    }

    /** 记录着色器逻辑纹理槽并同步绑定至对应 2D 纹理单元（替代已移除的 {@code RenderSystem.setShaderTexture}）。 */
    public static void setShaderTexture(int unit, int texId) {
        if (unit < 0 || unit >= TRACKED_SHADER_TEXTURES.length) {
            return;
        }
        TRACKED_SHADER_TEXTURES[unit] = texId;
        bindTexture2D(unit, texId);
    }

    /** 支持按 {@link Identifier} 设置着色器逻辑纹理槽。 */
    public static void setShaderTexture(int unit, @Nullable Identifier textureId) {
        setShaderTexture(unit, EngineGlBackend.glTextureId(textureId));
    }

    /** 仅恢复逻辑槽镜像（由 {@link GlGuard#restore()} 调用，避免重复触发 GL 绑定）。 */
    static void restoreTrackedShaderTextureOnly(int unit, int texId) {
        if (unit >= 0 && unit < TRACKED_SHADER_TEXTURES.length) {
            TRACKED_SHADER_TEXTURES[unit] = texId;
        }
    }

    public static int getShaderTexture(int unit) {
        if (unit < 0 || unit >= TRACKED_SHADER_TEXTURES.length) {
            return 0;
        }
        return TRACKED_SHADER_TEXTURES[unit];
    }

    public static void setShaderColor(float r, float g, float b, float a) {
        SHADER_COLOR[0] = r;
        SHADER_COLOR[1] = g;
        SHADER_COLOR[2] = b;
        SHADER_COLOR[3] = a;
    }

    public static float[] getShaderColor() {
        return SHADER_COLOR;
    }

    public static void setProjectionMatrix(Matrix4fc matrix) {
        if (matrix != null) {
            PROJECTION_MATRIX.set(matrix);
        }
    }

    public static Matrix4f getProjectionMatrix() {
        return PROJECTION_MATRIX;
    }

    public static void backupProjectionMatrix() {
        SAVED_PROJECTION_MATRIX.set(PROJECTION_MATRIX);
    }

    public static void restoreProjectionMatrix() {
        PROJECTION_MATRIX.set(SAVED_PROJECTION_MATRIX);
    }

    /** 26.1.2 兼容占位：{@code RenderSystem.getModelViewStack()} 矩阵直接传给着色器 Uniform，无需额外应用。 */
    public static void applyModelViewMatrix() {
    }
}
