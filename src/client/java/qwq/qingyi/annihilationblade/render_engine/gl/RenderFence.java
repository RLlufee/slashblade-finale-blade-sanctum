package qwq.qingyi.annihilationblade.render_engine.gl;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.Tesselator;
import java.lang.reflect.Field;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;

/**
 * 星穹引擎轻量级渲染异常围栏（26.1.2 Fabric 适配版）。
 * <p>
 * 包裹单个子 Pass（世界捕获、3D 浮雕法阵、几何层、重型 MRT、场景改写、TBO 粒子/丝带），确保异常或早退时：
 * <ol>
 *   <li>清理 {@link Tesselator} 未释放批次（并兼容冲刷旧版 ImmediatelyFast HUD 批处理）；</li>
 *   <li>将泄漏的 {@link RenderSystem#getModelViewStack()} 安全弹回进入前精确栈深并恢复栈顶矩阵；</li>
 *   <li>恢复 {@link EngineGlState} 投影矩阵（若启用）、解绑 {@link EngineVertexBuffer}、经 {@link GlStateManager} 还原 Scissor / FBO / Viewport，并失效 Blaze3D 编码器缓存。</li>
 * </ol>
 */
public final class RenderFence implements AutoCloseable {
    private static final int MAX_UNWIND_POPS = 64;
    private static Field cachedStackCurrField;
    private static boolean stackCurrLookedUp;

    private final String stageName;
    private final boolean backupProjection;
    private final int savedStackDepth;
    private final Matrix4f savedModelPose;
    private final Matrix4f savedProjection;
    private final int savedDrawFbo;
    private final int savedReadFbo;
    private final int[] savedViewport = new int[4];
    private final int[] savedScissorBox = new int[4];
    private final boolean savedScissor;
    private boolean closed;

    private RenderFence(String stageName, boolean backupProjection) {
        this.stageName = stageName;
        this.backupProjection = backupProjection;

        Matrix4fStack mv = RenderSystem.getModelViewStack();
        this.savedStackDepth = queryStackDepth(mv);
        this.savedModelPose = new Matrix4f(mv);

        this.savedProjection = backupProjection ? new Matrix4f(EngineGlState.getProjectionMatrix()) : null;
        this.savedDrawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        this.savedReadFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, this.savedViewport);
        GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, this.savedScissorBox);
        this.savedScissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
    }

    /** 开启不备份投影矩阵的子阶段异常围栏（适用于 FBO/全屏 Pass）。 */
    public static RenderFence enter(String stageName) {
        return new RenderFence(stageName, false);
    }

    /** 开启含投影矩阵备份的子阶段异常围栏（适用于世界捕获或修改投影矩阵的 3D Pass）。 */
    public static RenderFence enterWithProjection(String stageName) {
        return new RenderFence(stageName, true);
    }

    /** 清理全局 Tesselator 挂起批次，并按需冲刷旧版 ImmediatelyFast HUD 批处理缓冲。 */
    public static void flushStrayTesselator() {
        ImmediatelyFastCompat.flushHudBatchingIfActive();
        Tesselator.getInstance().clear();
    }

    @Override
    public void close() {
        if (this.closed) {
            return;
        }
        this.closed = true;

        try {
            Tesselator.getInstance().clear();
        } catch (Throwable ignored) {
        }

        try {
            Matrix4fStack mv = RenderSystem.getModelViewStack();
            int curDepth = queryStackDepth(mv);
            int pops = 0;
            if (this.savedStackDepth >= 0 && curDepth > this.savedStackDepth) {
                int toPop = Math.min(MAX_UNWIND_POPS, curDepth - this.savedStackDepth);
                while (pops < toPop) {
                    mv.popMatrix();
                    pops++;
                }
            }
            if (pops > 0) {
                AnnihilationBladeex.LOGGER.warn(
                        "[Stellaris Fence] Unwound {} leaked ModelViewStack matrix frame(s) after stage '{}'.",
                        pops, this.stageName
                );
            }
            mv.set(this.savedModelPose);
        } catch (Throwable ignored) {
        }

        if (this.backupProjection && this.savedProjection != null) {
            try {
                EngineGlState.setProjectionMatrix(this.savedProjection);
            } catch (Throwable ignored) {
            }
        }

        try {
            EngineVertexBuffer.unbind();
        } catch (Throwable ignored) {
        }

        GlStateManager._scissorBox(this.savedScissorBox[0], this.savedScissorBox[1], this.savedScissorBox[2], this.savedScissorBox[3]);
        if (this.savedScissor) {
            GlStateManager._enableScissorTest();
        } else {
            GlStateManager._disableScissorTest();
        }
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.savedDrawFbo);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, this.savedReadFbo);
        GlStateManager._viewport(this.savedViewport[0], this.savedViewport[1], this.savedViewport[2], this.savedViewport[3]);
        EngineGlBackend.invalidateBlaze3dState();
    }

    private static int queryStackDepth(Matrix4fStack stack) {
        if (!stackCurrLookedUp) {
            stackCurrLookedUp = true;
            try {
                Field f = Matrix4fStack.class.getDeclaredField("curr");
                f.setAccessible(true);
                cachedStackCurrField = f;
            } catch (Throwable ignored) {
            }
        }
        if (cachedStackCurrField != null) {
            try {
                return cachedStackCurrField.getInt(stack);
            } catch (Throwable ignored) {
            }
        }
        return -1;
    }
}
