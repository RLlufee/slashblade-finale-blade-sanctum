package qwq.qingyi.annihilationblade.client.annihilation_blade.render.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import java.nio.FloatBuffer;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.system.MemoryStack;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;

/**
 * 交互式黑洞碎镜 Tooltip · 26.1.2 轻量化 2D GUI {@code POSITION_COLOR} 原生 OpenGL 渲染助手与按键修饰符轮询工具。
 * <p>
 * 提供 2D 彩色顶点原生渲染与 GLFW 键盘修饰键轮询能力：
 * <ul>
 *   <li>内联编译极简 GLSL 150 Core Profile 着色器（{@code attrib 0 = Position, attrib 1 = Color}），
 *       零额外资源文件，与 {@link EngineVertexBuffer} 和 {@code DefaultVertexFormat.POSITION_COLOR} 100% 兼容；</li>
 *   <li>通过 {@link EngineGuiBridge.GuiPassContext} 的 GUI 逻辑尺寸构造正交投影矩阵，支持零偏移震屏平移与
 *       标准 Alpha / Additive 混合提交，退出时严格恢复 GL 状态。</li>
 * </ul>
 */
public final class TerminusGuiColorPass {
    private static final String VERT_SRC = """
            #version 150
            in vec3 Position;
            in vec4 Color;
            uniform mat4 ModelViewMat;
            uniform mat4 ProjMat;
            out vec4 vertexColor;
            void main() {
                gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
                vertexColor = Color;
            }
            """;

    private static final String FRAG_SRC = """
            #version 150
            in vec4 vertexColor;
            out vec4 fragColor;
            void main() {
                if (vertexColor.a <= 0.001) {
                    discard;
                }
                fragColor = vertexColor;
            }
            """;

    private static final Matrix4f PROJ_SCRATCH = new Matrix4f();
    private static final Matrix4f MV_SCRATCH = new Matrix4f();

    private static int programId;
    private static int uModelViewLoc = -1;
    private static int uProjLoc = -1;
    private static boolean compileFailed;
    @Nullable private static EngineVertexBuffer scratchVbo;

    private TerminusGuiColorPass() {
    }

    /** 实时轮询 Shift 键是否按下（兼容 MC 26.1.2 GLFW 原生窗口句柄，绝不卡键）。 */
    public static boolean isShiftDown() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) {
            return false;
        }
        long handle = mc.getWindow().handle();
        return GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
    }

    /** 实时轮询 Alt 键是否按下（兼容 MC 26.1.2 GLFW 原生窗口句柄）。 */
    public static boolean isAltDown() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) {
            return false;
        }
        long handle = mc.getWindow().handle();
        return GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_LEFT_ALT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(handle, GLFW.GLFW_KEY_RIGHT_ALT) == GLFW.GLFW_PRESS;
    }

    /** 构造与 MC 2D GUI 逻辑坐标（左上角为原点，+Y 向下）1:1 对齐的正交投影矩阵。 */
    public static Matrix4f guiOrtho(int guiWidth, int guiHeight, Matrix4f out) {
        return out.setOrtho(0.0F, Math.max(1.0F, guiWidth), Math.max(1.0F, guiHeight), 0.0F, -3000.0F, 3000.0F);
    }

    /** 以指定混合模式立即绘制 2D GUI {@code POSITION_COLOR} 网格（内部无条件释放 {@code mesh}）。 */
    public static void drawMesh(
            EngineGuiBridge.GuiPassContext ctx,
            @Nullable MeshData mesh,
            float poseTx,
            float poseTy,
            boolean additive
    ) {
        if (mesh == null) {
            return;
        }
        if (ctx == null || !EngineGlBackend.isOpenGlActive() || !ensureProgram()) {
            mesh.close();
            return;
        }
        int savedDrawFbo = EngineGlBackend.resolveTargetFbo(ctx.mainTarget());
        if (savedDrawFbo <= 0) {
            mesh.close();
            return;
        }

        GlGuard guard = GlGuard.capture();
        boolean uploaded = false;
        try {
            GlGuard.syncBlendCache();
            if (scratchVbo == null || scratchVbo.isInvalid()) {
                scratchVbo = new EngineVertexBuffer();
            }
            scratchVbo.bind();
            scratchVbo.upload(mesh);
            uploaded = true;

            EngineGlBackend.bindTargetWrite(ctx.mainTarget(), true);
            EngineGlState.disableScissor();
            EngineGlState.disableDepthTest();
            EngineGlState.depthMask(false);
            EngineGlState.disableCull();
            EngineGlState.enableBlend();
            if (additive) {
                EngineGlState.blendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            } else {
                EngineGlState.blendFuncSeparate(
                        GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                        GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA
                );
            }

            guiOrtho(ctx.guiWidth(), ctx.guiHeight(), PROJ_SCRATCH);
            MV_SCRATCH.translation(poseTx, poseTy, 0.0F);

            EngineGlState.useProgram(programId);
            uploadMatrices(MV_SCRATCH, PROJ_SCRATCH);
            scratchVbo.draw();
            EngineGlState.useProgram(0);
            EngineVertexBuffer.unbind();
        } catch (Throwable throwable) {
            AnnihilationBladeex.LOGGER.error("[Terminus UI] Failed to draw 2D POSITION_COLOR pass.", throwable);
        } finally {
            if (!uploaded) {
                mesh.close();
            }
            guard.restore();
            GlGuard.syncBlendCache();
        }
    }

    /** 释放内联着色器程序与复用 VBO（资源销毁/关闭时调用）。 */
    public static void release() {
        int prog = programId;
        EngineVertexBuffer vbo = scratchVbo;
        programId = 0;
        uModelViewLoc = -1;
        uProjLoc = -1;
        compileFailed = false;
        scratchVbo = null;
        if (prog == 0 && vbo == null) {
            return;
        }
        Runnable cleanup = () -> {
            if (prog != 0) {
                GL20.glDeleteProgram(prog);
            }
            if (vbo != null) {
                vbo.close();
            }
        };
        if (RenderSystem.isOnRenderThread()) {
            cleanup.run();
        } else {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.execute(cleanup);
            }
        }
    }

    private static boolean ensureProgram() {
        if (programId > 0) {
            return true;
        }
        if (compileFailed) {
            return false;
        }
        int vs = 0;
        int fs = 0;
        int prog = 0;
        try {
            vs = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
            GL20.glShaderSource(vs, VERT_SRC);
            GL20.glCompileShader(vs);
            if (GL20.glGetShaderi(vs, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
                throw new IllegalStateException("VS compile failed: " + GL20.glGetShaderInfoLog(vs));
            }
            fs = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
            GL20.glShaderSource(fs, FRAG_SRC);
            GL20.glCompileShader(fs);
            if (GL20.glGetShaderi(fs, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
                throw new IllegalStateException("FS compile failed: " + GL20.glGetShaderInfoLog(fs));
            }
            prog = GL20.glCreateProgram();
            GL20.glAttachShader(prog, vs);
            GL20.glAttachShader(prog, fs);
            // 严格按 DefaultVertexFormat.POSITION_COLOR 属性槽位绑定（0=Position, 1=Color）
            GL20.glBindAttribLocation(prog, 0, "Position");
            GL20.glBindAttribLocation(prog, 1, "Color");
            GL20.glLinkProgram(prog);
            if (GL20.glGetProgrami(prog, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
                throw new IllegalStateException("Link failed: " + GL20.glGetProgramInfoLog(prog));
            }
            programId = prog;
            uModelViewLoc = GL20.glGetUniformLocation(prog, "ModelViewMat");
            uProjLoc = GL20.glGetUniformLocation(prog, "ProjMat");
            prog = 0;
            return true;
        } catch (Throwable throwable) {
            compileFailed = true;
            AnnihilationBladeex.LOGGER.error("[Terminus UI] Failed to compile inline POSITION_COLOR shader.", throwable);
            if (prog != 0) {
                GL20.glDeleteProgram(prog);
            }
            return false;
        } finally {
            if (vs != 0) {
                GL20.glDeleteShader(vs);
            }
            if (fs != 0) {
                GL20.glDeleteShader(fs);
            }
        }
    }

    private static void uploadMatrices(Matrix4fc mv, Matrix4fc proj) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            FloatBuffer buf = stack.mallocFloat(16);
            if (uModelViewLoc >= 0) {
                mv.get(buf);
                GL20.glUniformMatrix4fv(uModelViewLoc, false, buf);
            }
            if (uProjLoc >= 0) {
                proj.get(buf);
                GL20.glUniformMatrix4fv(uProjLoc, false, buf);
            }
        }
    }
}
