package QWQ.QingYi.annihilationblade.render_engine.gl;

import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 共享世界深度纹理与深度拷贝着色器访问接口。
 * <p>
 * 由主帧协调器或旧版管线在客户端初始化时注册，使 {@code render_engine} 无需直接依赖 {@code FxPipeline} / {@code FxShaders}。
 */
@OnlyIn(Dist.CLIENT)
public interface SharedDepthProvider {
   /** 确保并返回本帧已捕获的 R32F 共享场景深度纹理 ID；不可用时返回 0。 */
   int ensureSharedDepthTexture();

   /** 返回用于把硬件 D24/D32F 深度拷贝到 R32F 的全屏着色器；未就绪时返回 {@code null}。 */
   @Nullable
   ShaderInstance depthCopyShader();
}
