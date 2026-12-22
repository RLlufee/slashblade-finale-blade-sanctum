package qwq.qingyi.annihilationblade.render_engine.gl;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;

/**
 * MC 26.1.2 Blaze3D 顶点格式与 {@link MeshData} 公共适配中心。
 * <p>
 * <ul>
 *   <li>{@link #POSITION_COLOR_TEX}：自定义 {@code Position / Color / UV0} 顶点格式，
 *       与全仓 GLSL 着色器属性声明完全对齐；</li>
 *   <li>{@link #CAPTURE_BLOCK}：区块捕获专用 32 字节顶点格式
 *       （{@code Position / Color / UV0 / UV2 / Normal}），精准匹配 {@code st_capture.json}；</li>
 *   <li>{@link #ENTITY}：指向 {@link DefaultVertexFormat#ENTITY}；</li>
 *   <li>提供空安全上传与即时绘制辅助（基于共享即时 {@link EngineVertexBuffer}）。</li>
 * </ul>
 */
public final class EngineVertexFormats {
    /** 自定义 {@code POSITION_COLOR_TEX} 顶点格式（Position -> Color -> UV0）。 */
    public static final VertexFormat POSITION_COLOR_TEX = VertexFormat.builder()
            .add("Position", VertexFormatElement.POSITION)
            .add("Color", VertexFormatElement.COLOR)
            .add("UV0", VertexFormatElement.UV0)
            .build();

    /** 匹配 {@code st_capture.json} 的区块捕获顶点格式（Position -> Color -> UV0 -> UV2 -> Normal + 1B padding = 32B）。 */
    public static final VertexFormat CAPTURE_BLOCK = VertexFormat.builder()
            .add("Position", VertexFormatElement.POSITION)
            .add("Color", VertexFormatElement.COLOR)
            .add("UV0", VertexFormatElement.UV0)
            .add("UV2", VertexFormatElement.UV2)
            .add("Normal", VertexFormatElement.NORMAL)
            .padding(1)
            .build();

    /** 实体标准顶点格式别名（Position -> Color -> UV0 -> UV1 -> UV2 -> Normal）。 */
    public static final VertexFormat ENTITY = DefaultVertexFormat.ENTITY;

    @Nullable
    private static EngineVertexBuffer immediateBuffer;

    private EngineVertexFormats() {
    }

    /** 安全结束构建并在非空时上传至 {@link EngineVertexBuffer}（内部负责消费释放 {@link MeshData}）。 */
    public static boolean uploadIfNonEmpty(@Nullable EngineVertexBuffer vbo, @Nullable BufferBuilder builder) {
        if (vbo == null || builder == null) {
            return false;
        }
        MeshData mesh = builder.build();
        if (mesh == null) {
            return false;
        }
        vbo.bind();
        vbo.upload(mesh);
        EngineVertexBuffer.unbind();
        return true;
    }

    /**
     * 安全结束构建并在非空时通过指定着色器与矩阵立即提交绘制（替代已移除的 {@code BufferUploader.drawWithShader}）。
     */
    public static boolean drawWithShaderIfNonEmpty(
            @Nullable BufferBuilder builder,
            @Nullable EngineShaderProgram shader,
            Matrix4fc modelView,
            Matrix4fc projection
    ) {
        if (builder == null || shader == null || shader.isClosed()) {
            return false;
        }
        MeshData mesh = builder.build();
        if (mesh == null) {
            return false;
        }
        if (immediateBuffer == null || immediateBuffer.isInvalid()) {
            immediateBuffer = new EngineVertexBuffer();
        }
        immediateBuffer.bind();
        immediateBuffer.upload(mesh);
        immediateBuffer.drawWithShader(modelView, projection, shader);
        EngineVertexBuffer.unbind();
        return true;
    }

    /** 渲染资源回收时销毁内部复用的即时绘制 VBO。 */
    public static void destroyImmediateBuffer() {
        if (immediateBuffer != null) {
            immediateBuffer.close();
            immediateBuffer = null;
        }
    }
}
