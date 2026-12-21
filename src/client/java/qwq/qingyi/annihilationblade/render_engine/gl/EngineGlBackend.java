package qwq.qingyi.annihilationblade.render_engine.gl;

import com.mojang.blaze3d.opengl.GlCommandEncoder;
import com.mojang.blaze3d.opengl.GlDevice;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;

/**
 * MC 26.1.2 Blaze3D OpenGL 后端桥接入口（基于 {@code annihilationbladeex.classtweaker} 零反射直连）。
 * <p>
 * 负责：
 * <ul>
 *   <li>检测当前 {@link GpuDevice} 是否运行于 OpenGL 后端（非 OpenGL 后端安全降级）；</li>
 *   <li>提取单例 {@link GlDevice} 与 {@link GlCommandEncoder}，并在 {@link GlGuard} 退出时精准置空
 *       {@code lastPipeline} / {@code lastProgram} 维持四方状态一致；</li>
 *   <li>统一从 {@link GpuTexture} / {@link GpuTextureView} / {@link AbstractTexture} / {@link RenderTarget}
 *       提取原生 OpenGL 纹理 ID 与托管 FBO ID。</li>
 * </ul>
 */
public final class EngineGlBackend {
    @Nullable private static GpuDevice cachedDevice;
    @Nullable private static GlDevice cachedGlDevice;
    @Nullable private static GlCommandEncoder cachedEncoder;
    private static boolean nonGlWarned;

    private EngineGlBackend() {
    }

    /** 当前是否处于 MC 26.1.2 OpenGL 渲染后端（渲染线程调用，非 GL 后端返回 false 安全退让）。 */
    public static boolean isOpenGlActive() {
        return glCommandEncoder() != null;
    }

    /** 获取当前活跃的底层 {@link GlDevice}；若尚未初始化或非 OpenGL 后端返回 {@code null}。 */
    @Nullable
    public static GlDevice glDevice() {
        refreshCache();
        return cachedGlDevice;
    }

    /** 获取当前活跃的底层单例 {@link GlCommandEncoder}；若尚未初始化或非 OpenGL 后端返回 {@code null}。 */
    @Nullable
    public static GlCommandEncoder glCommandEncoder() {
        refreshCache();
        return cachedEncoder;
    }

    private static void refreshCache() {
        GpuDevice device = RenderSystem.tryGetDevice();
        if (device == null) {
            cachedDevice = null;
            cachedGlDevice = null;
            cachedEncoder = null;
            return;
        }
        if (device == cachedDevice) {
            return;
        }
        cachedDevice = device;
        if (device.backend instanceof GlDevice glDev) {
            CommandEncoder wrapper = device.createCommandEncoder();
            if (wrapper != null && wrapper.backend instanceof GlCommandEncoder glEnc) {
                cachedGlDevice = glDev;
                cachedEncoder = glEnc;
                return;
            }
        }
        cachedGlDevice = null;
        cachedEncoder = null;
        if (!nonGlWarned) {
            nonGlWarned = true;
            AnnihilationBladeex.LOGGER.warn(
                    "[EngineGlBridge] Non-OpenGL Blaze3D backend detected ({}); custom OpenGL passes disabled.",
                    device.getBackendName()
            );
        }
    }

    /**
     * 精准失效 {@link GlCommandEncoder} 的管线与程序缓存，确保自定义 OpenGL Pass 退出后
     * 下一个原版 / Sodium / Iris {@code GlRenderPass} 必然完整重设管线与着色器。
     */
    public static void invalidateBlaze3dState() {
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }
        GlCommandEncoder enc = glCommandEncoder();
        if (enc != null) {
            enc.lastPipeline = null;
            enc.lastProgram = null;
        }
    }

    /** 判断当前硬件/后端是否启用 0..1 深度范围（供 Reverse-Z 判断使用）。 */
    public static boolean isZZeroToOne() {
        GpuDevice device = RenderSystem.tryGetDevice();
        return device != null && device.isZZeroToOne();
    }

    /** 从任意 26.1.2 纹理/目标对象中提取原生 OpenGL 纹理句柄（无效或已关闭返回 0）。 */
    public static int glTextureId(@Nullable Object source) {
        if (source == null) {
            return 0;
        }
        if (source instanceof Integer id) {
            return Math.max(0, id);
        }
        if (source instanceof GlTexture glTex) {
            return glTex.isClosed() ? 0 : glTex.glId();
        }
        if (source instanceof GpuTextureView view) {
            if (view.isClosed()) {
                return 0;
            }
            GpuTexture tex = view.texture();
            return (tex instanceof GlTexture glTex && !glTex.isClosed()) ? glTex.glId() : 0;
        }
        if (source instanceof AbstractTexture absTex) {
            return glTextureId(absTex.getTexture());
        }
        if (source instanceof RenderTarget rt) {
            return glTextureId(rt.getColorTexture());
        }
        if (source instanceof Identifier id) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getTextureManager() != null) {
                return glTextureId(mc.getTextureManager().getTexture(id));
            }
        }
        return 0;
    }

    /** 提取 {@link RenderTarget} 颜色附件的原生 OpenGL 纹理 ID。 */
    public static int colorTextureId(@Nullable RenderTarget rt) {
        return rt == null ? 0 : glTextureId(rt.getColorTexture());
    }

    /** 提取 {@link RenderTarget} 深度附件的原生 OpenGL 纹理 ID。 */
    public static int depthTextureId(@Nullable RenderTarget rt) {
        return rt == null ? 0 : glTextureId(rt.getDepthTexture());
    }

    /**
     * 获取 MC 26.1.2 为指定 {@link RenderTarget} 托管的原生 OpenGL FBO ID（零额外 FBO 分配）。
     * 若目标未就绪或非 OpenGL 后端返回 {@code 0}。
     */
    public static int resolveTargetFbo(@Nullable RenderTarget rt) {
        if (rt == null) {
            return 0;
        }
        GlDevice dev = glDevice();
        if (dev == null) {
            return 0;
        }
        GpuTexture color = rt.getColorTexture();
        if (color instanceof GlTexture glColor && !glColor.isClosed()) {
            GpuTexture depth = rt.useDepth ? rt.getDepthTexture() : null;
            if (depth != null && depth.isClosed()) {
                depth = null;
            }
            return glColor.getFbo(dev.directStateAccess(), depth);
        }
        return 0;
    }

    /** 获取主渲染目标托管 FBO ID。 */
    public static int mainTargetFboId() {
        Minecraft mc = Minecraft.getInstance();
        return mc == null ? 0 : resolveTargetFbo(mc.getMainRenderTarget());
    }

    /** 获取主渲染目标颜色纹理 ID。 */
    public static int mainColorTextureId() {
        Minecraft mc = Minecraft.getInstance();
        return mc == null ? 0 : colorTextureId(mc.getMainRenderTarget());
    }

    /** 获取主渲染目标深度纹理 ID。 */
    public static int mainDepthTextureId() {
        Minecraft mc = Minecraft.getInstance();
        return mc == null ? 0 : depthTextureId(mc.getMainRenderTarget());
    }

    /**
     * 绑定指定 {@link RenderTarget} 托管 FBO 为当前绘制目标（可选同步视口，等价 1.21.1 {@code RenderTarget#bindWrite(boolean)}）。
     */
    public static void bindTargetWrite(@Nullable RenderTarget rt, boolean setViewport) {
        if (rt == null) {
            return;
        }
        int fbo = resolveTargetFbo(rt);
        if (fbo <= 0) {
            return;
        }
        EngineGlState.bindFramebuffer(org.lwjgl.opengl.GL30.GL_FRAMEBUFFER, fbo);
        if (setViewport) {
            EngineGlState.viewport(0, 0, Math.max(1, rt.width), Math.max(1, rt.height));
        }
    }
}
