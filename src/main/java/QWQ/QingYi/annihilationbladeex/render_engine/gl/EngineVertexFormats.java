package QWQ.QingYi.annihilationbladeex.render_engine.gl;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import javax.annotation.Nullable;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Minecraft 1.21.1 Blaze3D 顶点格式与 {@link MeshData} 公共适配中心。
 * <p>
 * <ul>
 *   <li>还原 1.20.1 的 {@code POSITION_COLOR_TEX}（属性顺序 {@code Position / Color / UV0}），
 *       与全仓既有 GLSL 着色器 JSON 属性声明 100% 对齐，避免大范围修改着色器顶点输入顺序；</li>
 *   <li>统一安全处理 1.21.1 {@link BufferBuilder#build()} 在零顶点时返回 {@code null} 的情况，避免 {@code buildOrThrow()} 误崩。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class EngineVertexFormats {
   /** 等价于 1.20.1 {@code DefaultVertexFormat.POSITION_COLOR_TEX} 的自定义格式（Position -> Color -> UV0）。 */
   public static final VertexFormat POSITION_COLOR_TEX = VertexFormat.builder()
      .add("Position", VertexFormatElement.POSITION)
      .add("Color", VertexFormatElement.COLOR)
      .add("UV0", VertexFormatElement.UV0)
      .build();

   private EngineVertexFormats() {
   }

   /** 安全结束构建并在非空时上传至 {@link VertexBuffer}（内部负责消费释放 {@link MeshData}）。 */
   public static boolean uploadIfNonEmpty(VertexBuffer vbo, @Nullable BufferBuilder builder) {
      if (vbo == null || builder == null) {
         return false;
      }
      MeshData mesh = builder.build();
      if (mesh == null) {
         return false;
      }
      vbo.bind();
      vbo.upload(mesh);
      VertexBuffer.unbind();
      return true;
   }

   /** 安全结束构建并在非空时通过 {@link BufferUploader#drawWithShader} 提交绘制。 */
   public static boolean drawWithShaderIfNonEmpty(@Nullable BufferBuilder builder) {
      if (builder == null) {
         return false;
      }
      MeshData mesh = builder.build();
      if (mesh == null) {
         return false;
      }
      BufferUploader.drawWithShader(mesh);
      return true;
   }
}
