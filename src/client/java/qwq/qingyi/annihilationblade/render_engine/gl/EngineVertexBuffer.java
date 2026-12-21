package qwq.qingyi.annihilationblade.render_engine.gl;

import com.mojang.blaze3d.opengl.GlConst;
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import java.nio.ByteBuffer;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * 26.1.2 自研 OpenGL VAO / VBO / EBO 桥接类（替代已移除的 {@code com.mojang.blaze3d.vertex.VertexBuffer}）。
 * <p>
 * <ul>
 *   <li>严格遵循 26.1.2 {@code VertexArrayCache$Emulated} 字节码规则配置 VAO 属性：
 *       非归一化整型属性（如 {@code UV1} / {@code UV2}）使用 {@code glVertexAttribIPointer}，其余使用 {@code glVertexAttribPointer}；</li>
 *   <li>对 {@link VertexFormat.Mode#QUADS} 与 {@link VertexFormat.Mode#LINES} 自动维护共享自增长顺序索引缓冲，
 *       并在 {@link MeshData#indexBuffer()} 存在（排序后透明网格）时使用显式 EBO；</li>
 *   <li>{@link #upload(MeshData)} 保证在 {@code finally} 中无条件关闭 {@link MeshData}，杜绝堆外内存泄漏。</li>
 * </ul>
 */
public final class EngineVertexBuffer implements AutoCloseable {
    private static int sharedQuadEbo;
    private static int sharedQuadIndexCapacity;
    private static VertexFormat.IndexType sharedQuadIndexType = VertexFormat.IndexType.SHORT;
    @Nullable private static EngineVertexBuffer immediateScratch;

    private int vaoId;
    private int vboId;
    private int explicitEboId;
    @Nullable private VertexFormat format;
    @Nullable private VertexFormat.Mode mode;
    private int vertexCount;
    private int indexCount;
    private VertexFormat.IndexType indexType = VertexFormat.IndexType.SHORT;
    private boolean usesExplicitIndexBuffer;
    private boolean usesSequentialQuadIndices;
    private int configuredAttribCount;

    public EngineVertexBuffer() {
        RenderSystem.assertOnRenderThread();
        this.vaoId = GlStateManager._glGenVertexArrays();
        this.vboId = GlStateManager._glGenBuffers();
    }

    public boolean isInvalid() {
        return this.vaoId <= 0 || this.vboId <= 0;
    }

    public void bind() {
        if (this.vaoId > 0) {
            GlStateManager._glBindVertexArray(this.vaoId);
        }
    }

    public static void unbind() {
        GlStateManager._glBindVertexArray(0);
    }

    /** 上传 {@link MeshData} 并配置当前 VAO 顶点属性；调用前请先 {@link #bind()}，内部无条件释放 {@code mesh}。 */
    public void upload(MeshData mesh) {
        if (mesh == null) {
            return;
        }
        try {
            if (this.isInvalid()) {
                return;
            }
            MeshData.DrawState drawState = mesh.drawState();
            this.mode = drawState.mode();
            this.vertexCount = drawState.vertexCount();
            this.indexCount = drawState.indexCount();
            this.indexType = drawState.indexType();

            ByteBuffer vb = mesh.vertexBuffer();
            GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, this.vboId);
            GlStateManager._glBufferData(GL15.GL_ARRAY_BUFFER, vb, GL15.GL_DYNAMIC_DRAW);

            VertexFormat newFormat = drawState.format();
            configureVertexAttributes(newFormat);
            this.format = newFormat;

            ByteBuffer ib = mesh.indexBuffer();
            if (ib != null) {
                if (this.explicitEboId <= 0) {
                    this.explicitEboId = GlStateManager._glGenBuffers();
                }
                GlStateManager._glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, this.explicitEboId);
                GlStateManager._glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, ib, GL15.GL_DYNAMIC_DRAW);
                this.usesExplicitIndexBuffer = true;
                this.usesSequentialQuadIndices = false;
            } else if (this.mode == VertexFormat.Mode.QUADS) {
                ensureSharedQuadIndexBuffer(this.indexCount);
                GlStateManager._glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, sharedQuadEbo);
                this.indexType = sharedQuadIndexType;
                this.usesExplicitIndexBuffer = false;
                this.usesSequentialQuadIndices = true;
            } else {
                GlStateManager._glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
                this.usesExplicitIndexBuffer = false;
                this.usesSequentialQuadIndices = false;
            }
        } finally {
            mesh.close();
        }
    }

    private void configureVertexAttributes(VertexFormat fmt) {
        int stride = fmt.getVertexSize();
        List<VertexFormatElement> elements = fmt.getElements();
        int count = elements.size();
        for (int i = 0; i < count; i++) {
            VertexFormatElement elem = elements.get(i);
            GlStateManager._enableVertexAttribArray(i);
            int glType = GlConst.toGl(elem.type());
            long offset = fmt.getOffset(elem);
            if (!elem.normalized() && elem.type() != VertexFormatElement.Type.FLOAT) {
                GlStateManager._vertexAttribIPointer(i, elem.count(), glType, stride, offset);
            } else {
                GlStateManager._vertexAttribPointer(i, elem.count(), glType, elem.normalized(), stride, offset);
            }
        }
        for (int i = count; i < this.configuredAttribCount; i++) {
            GL20.glDisableVertexAttribArray(i);
        }
        this.configuredAttribCount = count;
    }

    /** 使用当前已绑定的着色器与状态执行绘制（调用前须 {@link #bind()} 且已 {@code shader.apply()}）。 */
    public void draw() {
        if (this.isInvalid() || this.mode == null || this.vertexCount <= 0) {
            return;
        }
        int glMode = toGlDrawMode(this.mode);
        if (this.usesExplicitIndexBuffer) {
            GlStateManager._drawElements(glMode, this.indexCount, GlConst.toGl(this.indexType), 0L);
        } else if (this.usesSequentialQuadIndices) {
            ensureSharedQuadIndexBuffer(this.indexCount);
            GlStateManager._glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, sharedQuadEbo);
            GlStateManager._drawElements(glMode, this.indexCount, GlConst.toGl(sharedQuadIndexType), 0L);
        } else {
            GlStateManager._drawArrays(glMode, 0, this.vertexCount);
        }
    }

    /** 便捷提交：同步默认矩阵/采样器、应用着色器、绘制并解绑着色器（兼容 1.21.1 {@code VertexBuffer#drawWithShader}）。 */
    public void drawWithShader(Matrix4fc modelView, Matrix4fc projection, @Nullable EngineShaderProgram shader) {
        if (shader == null || shader.isClosed() || this.isInvalid() || this.vertexCount <= 0) {
            return;
        }
        shader.setDefaultUniforms(modelView, projection);
        shader.apply();
        this.draw();
        shader.clear();
    }

    /**
     * 立即绘制 {@link MeshData}（替代已移除的 {@code BufferUploader.drawWithShader}）。
     * 内部复用单个渲染线程 VBO，并在上传结束时无条件关闭 {@code mesh} 杜绝堆外内存泄漏。
     */
    public static void drawImmediate(
            @Nullable MeshData mesh,
            Matrix4fc modelView,
            Matrix4fc projection,
            @Nullable EngineShaderProgram shader
    ) {
        if (mesh == null) {
            return;
        }
        if (shader == null || shader.isClosed()) {
            mesh.close();
            return;
        }
        if (immediateScratch == null || immediateScratch.isInvalid()) {
            immediateScratch = new EngineVertexBuffer();
        }
        immediateScratch.bind();
        immediateScratch.upload(mesh);
        immediateScratch.drawWithShader(modelView, projection, shader);
        unbind();
    }

    /** 使用当前 {@link RenderSystem#getModelViewStack()} 与 {@link EngineGlState#getProjectionMatrix()} 立即绘制。 */
    public static void drawImmediate(@Nullable MeshData mesh, @Nullable EngineShaderProgram shader) {
        drawImmediate(mesh, RenderSystem.getModelViewStack(), EngineGlState.getProjectionMatrix(), shader);
    }

    private static int toGlDrawMode(VertexFormat.Mode mode) {
        return switch (mode) {
            case LINES, DEBUG_LINES -> GL11.GL_LINES;
            case DEBUG_LINE_STRIP -> GL11.GL_LINE_STRIP;
            case POINTS -> GL11.GL_POINTS;
            case TRIANGLE_STRIP -> GL11.GL_TRIANGLE_STRIP;
            case TRIANGLE_FAN -> GL11.GL_TRIANGLE_FAN;
            case TRIANGLES, QUADS -> GL11.GL_TRIANGLES;
        };
    }

    private static void ensureSharedQuadIndexBuffer(int requiredIndices) {
        if (requiredIndices <= 0) {
            return;
        }
        if (sharedQuadEbo > 0 && requiredIndices <= sharedQuadIndexCapacity) {
            return;
        }
        int quadCount = Math.max(64, (requiredIndices + 5) / 6);
        int capacityQuads = 64;
        while (capacityQuads < quadCount) {
            capacityQuads <<= 1;
        }
        int newIndexCount = capacityQuads * 6;
        int maxVertexIndex = capacityQuads * 4;
        VertexFormat.IndexType newType = maxVertexIndex <= 65535
                ? VertexFormat.IndexType.SHORT
                : VertexFormat.IndexType.INT;

        if (sharedQuadEbo <= 0) {
            sharedQuadEbo = GlStateManager._glGenBuffers();
        }
        ByteBuffer buf = MemoryUtil.memAlloc(newIndexCount * newType.bytes);
        try {
            if (newType == VertexFormat.IndexType.SHORT) {
                for (int q = 0; q < capacityQuads; q++) {
                    int base = q * 4;
                    buf.putShort((short) base);
                    buf.putShort((short) (base + 1));
                    buf.putShort((short) (base + 2));
                    buf.putShort((short) (base + 2));
                    buf.putShort((short) (base + 3));
                    buf.putShort((short) base);
                }
            } else {
                for (int q = 0; q < capacityQuads; q++) {
                    int base = q * 4;
                    buf.putInt(base);
                    buf.putInt(base + 1);
                    buf.putInt(base + 2);
                    buf.putInt(base + 2);
                    buf.putInt(base + 3);
                    buf.putInt(base);
                }
            }
            buf.flip();
            GlStateManager._glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, sharedQuadEbo);
            GlStateManager._glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, buf, GL15.GL_STATIC_DRAW);
            sharedQuadIndexCapacity = newIndexCount;
            sharedQuadIndexType = newType;
        } finally {
            MemoryUtil.memFree(buf);
        }
    }

    @Override
    public void close() {
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }
        if (this.explicitEboId > 0) {
            GlStateManager._glDeleteBuffers(this.explicitEboId);
            this.explicitEboId = 0;
        }
        if (this.vboId > 0) {
            GlStateManager._glDeleteBuffers(this.vboId);
            this.vboId = 0;
        }
        if (this.vaoId > 0) {
            GL30.glDeleteVertexArrays(this.vaoId);
            this.vaoId = 0;
        }
        this.vertexCount = 0;
        this.indexCount = 0;
        this.configuredAttribCount = 0;
    }
}
