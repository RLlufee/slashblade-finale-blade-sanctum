package qwq.qingyi.annihilationblade.render_engine.gl;

import com.mojang.blaze3d.opengl.GlStateManager;
import java.nio.ByteBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GLCapabilities;

/**
 * 星穹引擎全对称 OpenGL 四方状态一致性隔离守卫（MC 26.1.2 Fabric 完整 16 单元版）。
 * <p>
 * 保证自定义 OpenGL Pass 退出后 **原生 OpenGL、Mojang {@code GlStateManager}、{@code GlCommandEncoder}、
 * Iris 1.11.4 与 ImmediatelyFast 1.15.4** 五者状态 100% 同步：
 * <ul>
 *   <li>0..11 纹理单元经由 {@link GlStateManager#_activeTexture} + {@link GlStateManager#_bindTexture} 同步还原，
 *       12..15 高槽位走原生 {@code GL13/GL11} 彻底避开 {@code GlStateManager.TEXTURE_COUNT = 12} 数组越界；</li>
 *   <li>清空并还原 0..15 全部 {@code GL_SAMPLER_BINDING}（{@code glBindSampler(i, 0)}），防止外部 Sampler Object 污染 {@code R32F} 深度与 {@code NEAREST} 辅助图；</li>
 *   <li>FBO、Viewport、Program、Scissor、Blend、Depth、Cull、ColorMask 全部经 {@link GlStateManager} 还原，
 *       使 Iris {@code MixinGlStateManager_*} 与 ImmediatelyFast {@code avoid_redundant_framebuffer_switching} 零缓存漂移；</li>
 *   <li>还原末尾强制调用 {@link EngineGlBackend#invalidateBlaze3dState()} 置空 {@code GlCommandEncoder#lastPipeline / lastProgram}。</li>
 * </ul>
 */
public final class GlGuard {
    /** 覆盖 OpenGL 3.2 Core 最低保证的 16 个片元纹理单元（0..11 Mojang + 12..15 星穹高槽位）。 */
    public static final int TRACKED_TEXTURE_UNITS = 16;
    /** Modern UI 双向兼容黑洞视界内部 3D 铭文 SDF+法线图集绑定单元 GL_TEXTURE11。 */
    public static final int INSCRIPTION_ATLAS_UNIT = 11;
    /** 3D 体积噪声固定纹理单元 GL_TEXTURE12。 */
    public static final int NOISE3D_UNIT = 12;
    /** Stage 4 SceneEmit 2D 纹理绑定单元 GL_TEXTURE12。 */
    public static final int SCENE_EMIT_UNIT = 12;
    /** TBO 实例化粒子/丝带缓冲纹理固定单元 GL_TEXTURE13。 */
    public static final int TBO_UNIT = 13;
    /** 吸积盘 256² 带 Mipmap 4 通道脊噪声纹理绑定单元 GL_TEXTURE13。 */
    public static final int DISK_NOISE_UNIT = 13;
    /** 3D 浮雕法阵 ReliefColor 或 PrevSceneEmit 2D 纹理绑定单元 GL_TEXTURE13。 */
    public static final int RELIEF_COLOR_UNIT = 13;
    /** 512² 8× 各向异性极星羽翼与浑天仪精密图集绑定单元 GL_TEXTURE13。 */
    public static final int WING_ATLAS_UNIT = 13;
    /** 3D 浮雕法阵 ReliefMeta (RGBA32F) 2D 纹理绑定单元 GL_TEXTURE14。 */
    public static final int RELIEF_META_UNIT = 14;
    /** 三轨世界捕获 3×2 RGBA16F 图集绑定单元 GL_TEXTURE15。 */
    public static final int WORLD_CAPTURE_UNIT = 15;
    /** Heavy MRT Attachment 1 (NEAREST 线性深度 Aux) 绑定单元 GL_TEXTURE15。 */
    public static final int HEAVY_AUX_UNIT = 15;
    /** RGBA16F 屏幕扭曲偏移缓冲 WarpMask 绑定单元 GL_TEXTURE15。 */
    public static final int WARP_MASK_UNIT = 15;

    /**
     * 混合状态同步空钩子：{@link EngineShaderProgram#apply()} 不修改混合状态，保留此入口供调用方统一语义。
     */
    public static void syncBlendCache() {
    }

    private final int drawFbo;
    private final int readFbo;
    private final int[] viewport = new int[4];
    private final double[] depthRange = new double[2];
    private final int program;
    private final int vao;
    private final int arrayBuffer;
    private final int elementArrayBuffer;
    private final int pixelUnpackBuffer;
    private final int unpackAlignment;
    private final int unpackRowLength;
    private final int unpackSkipRows;
    private final int unpackSkipPixels;
    private final int unpackImageHeight;
    private final int unpackSkipImages;
    private final int unpackSwapBytes;
    private final int unpackLsbFirst;
    private final int activeTexture;

    private final boolean blend;
    private final boolean depthTest;
    private final boolean depthClampSupported;
    private final boolean depthClamp;
    private final boolean cull;
    private final boolean scissor;
    private final int[] scissorBox = new int[4];
    private final boolean depthMask;
    private final int depthFunc;
    private final boolean colorMaskR;
    private final boolean colorMaskG;
    private final boolean colorMaskB;
    private final boolean colorMaskA;
    private final int srcRgb;
    private final int dstRgb;
    private final int srcAlpha;
    private final int dstAlpha;
    private final int blendEqRgb;
    private final int blendEqAlpha;

    private final boolean samplerObjectsSupported;
    private final boolean tboSupported;
    private final int[] savedTrackedTextures = new int[TRACKED_TEXTURE_UNITS];
    private final int[] savedGlTextures2D = new int[TRACKED_TEXTURE_UNITS];
    private final int[] savedSamplers = new int[TRACKED_TEXTURE_UNITS];
    private final int savedNoise3dBinding;
    private final int savedTboBinding;

    private GlGuard() {
        GLCapabilities caps = GL.getCapabilities();
        this.samplerObjectsSupported = caps.OpenGL33 || caps.GL_ARB_sampler_objects;
        this.tboSupported = caps.OpenGL31 || caps.GL_ARB_texture_buffer_object;
        this.depthClampSupported = caps.OpenGL32 || caps.GL_ARB_depth_clamp;

        this.drawFbo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        this.readFbo = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, this.viewport);
        GL11.glGetDoublev(GL11.GL_DEPTH_RANGE, this.depthRange);

        this.program = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        this.vao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        this.arrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        this.elementArrayBuffer = GL11.glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING);
        this.pixelUnpackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        this.unpackAlignment = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        this.unpackRowLength = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        this.unpackSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        this.unpackSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        this.unpackImageHeight = GL11.glGetInteger(GL12.GL_UNPACK_IMAGE_HEIGHT);
        this.unpackSkipImages = GL11.glGetInteger(GL12.GL_UNPACK_SKIP_IMAGES);
        this.unpackSwapBytes = GL11.glGetInteger(GL11.GL_UNPACK_SWAP_BYTES);
        this.unpackLsbFirst = GL11.glGetInteger(GL11.GL_UNPACK_LSB_FIRST);
        this.activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);

        this.blend = GL11.glIsEnabled(GL11.GL_BLEND);
        this.depthTest = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        this.depthClamp = this.depthClampSupported && GL11.glIsEnabled(GL32.GL_DEPTH_CLAMP);
        this.cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        this.scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, this.scissorBox);
        this.depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        this.depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        ByteBuffer colorMaskBuf = BufferUtils.createByteBuffer(4);
        GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, colorMaskBuf);
        this.colorMaskR = colorMaskBuf.get(0) != 0;
        this.colorMaskG = colorMaskBuf.get(1) != 0;
        this.colorMaskB = colorMaskBuf.get(2) != 0;
        this.colorMaskA = colorMaskBuf.get(3) != 0;

        this.srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        this.dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        this.srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        this.dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        this.blendEqRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        this.blendEqAlpha = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);

        for (int i = 0; i < TRACKED_TEXTURE_UNITS; i++) {
            this.savedTrackedTextures[i] = EngineGlState.getShaderTexture(i);
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
            this.savedGlTextures2D[i] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            if (this.samplerObjectsSupported) {
                this.savedSamplers[i] = GL33.glGetIntegeri(GL33.GL_SAMPLER_BINDING, i);
                // 清除外部光影/模组遗留的 Sampler Object，保证 NEAREST / CLAMP_TO_EDGE 参数绝对生效
                GL33.glBindSampler(i, 0);
            }
        }

        GL13.glActiveTexture(GL13.GL_TEXTURE0 + NOISE3D_UNIT);
        this.savedNoise3dBinding = GL11.glGetInteger(GL12.GL_TEXTURE_BINDING_3D);

        if (this.tboSupported) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + TBO_UNIT);
            this.savedTboBinding = GL11.glGetInteger(GL31.GL_TEXTURE_BINDING_BUFFER);
        } else {
            this.savedTboBinding = 0;
        }

        // 统一重置至纹理单元 0 并对齐 GlStateManager 内部缓存
        syncActiveTexture(GL13.GL_TEXTURE0);
        // 保障混合方程为标准 FUNC_ADD，且全通道颜色写掩码开启
        GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
        EngineGlState.colorMask(true, true, true, true);
        GL11.glColorMask(true, true, true, true);
        if (this.pixelUnpackBuffer != 0) {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        }
    }

    public static GlGuard capture() {
        return new GlGuard();
    }

    /** 同步原生 OpenGL 与 Mojang GlStateManager 的激活纹理单元（仅 0..11 写入 Mojang 缓存，避免 12 槽越界）。 */
    public static void syncActiveTexture(int glTextureUnit) {
        int unitIndex = glTextureUnit - GL13.GL_TEXTURE0;
        if (unitIndex >= 0 && unitIndex < EngineGlState.MOJANG_TEXTURE_SLOTS) {
            GlStateManager._activeTexture(glTextureUnit);
        }
        GL13.glActiveTexture(glTextureUnit);
    }

    /** 纹理分配/上传前安全解绑残留 PBO，返回旧句柄。 */
    public static int unbindPixelUnpackBuffer() {
        int prev = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        if (prev != 0) {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        }
        return prev;
    }

    /** 纹理上传结束后还原旧 PBO 句柄。 */
    public static void restorePixelUnpackBuffer(int prev) {
        if (prev != 0) {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, prev);
        }
    }

    /** 成对保存当前 {@code GL_UNPACK_ALIGNMENT} 并设置为指定字节对齐（1/2/4/8）。 */
    public static int saveAndSetUnpackAlignment(int alignment) {
        int prev = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        if (prev != alignment) {
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, alignment);
        }
        return prev;
    }

    /** 还原先前保存的 {@code GL_UNPACK_ALIGNMENT} 对齐值。 */
    public static void restoreUnpackAlignment(int prev) {
        if (prev > 0) {
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, prev);
        }
    }

    /** 完整保存并重置全部影响 {@code glTexImage2D} / {@code glTexImage3D} 内存读取的像素解包状态。 */
    public static UnpackStateGuard saveAndResetUnpackState(int alignment) {
        return new UnpackStateGuard(alignment);
    }

    /** 像素解包状态自动守卫：构造时归零全部行距/偏移/PBO 状态并设对齐，关闭时对称还原。 */
    public static final class UnpackStateGuard implements AutoCloseable {
        private final int prevPbo;
        private final int prevAlignment;
        private final int prevRowLength;
        private final int prevSkipRows;
        private final int prevSkipPixels;
        private final int prevImageHeight;
        private final int prevSkipImages;
        private final int prevSwapBytes;
        private final int prevLsbFirst;
        private boolean closed;

        private UnpackStateGuard(int alignment) {
            this.prevPbo = unbindPixelUnpackBuffer();
            this.prevAlignment = saveAndSetUnpackAlignment(alignment);
            this.prevRowLength = saveAndResetPixelStore(GL11.GL_UNPACK_ROW_LENGTH);
            this.prevSkipRows = saveAndResetPixelStore(GL11.GL_UNPACK_SKIP_ROWS);
            this.prevSkipPixels = saveAndResetPixelStore(GL11.GL_UNPACK_SKIP_PIXELS);
            this.prevImageHeight = saveAndResetPixelStore(GL12.GL_UNPACK_IMAGE_HEIGHT);
            this.prevSkipImages = saveAndResetPixelStore(GL12.GL_UNPACK_SKIP_IMAGES);
            this.prevSwapBytes = saveAndResetPixelStore(GL11.GL_UNPACK_SWAP_BYTES);
            this.prevLsbFirst = saveAndResetPixelStore(GL11.GL_UNPACK_LSB_FIRST);
        }

        private static int saveAndResetPixelStore(int pname) {
            int prev = GL11.glGetInteger(pname);
            if (prev != 0) {
                GL11.glPixelStorei(pname, 0);
            }
            return prev;
        }

        @Override
        public void close() {
            if (this.closed) {
                return;
            }
            this.closed = true;
            GL11.glPixelStorei(GL11.GL_UNPACK_LSB_FIRST, this.prevLsbFirst);
            GL11.glPixelStorei(GL11.GL_UNPACK_SWAP_BYTES, this.prevSwapBytes);
            GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_IMAGES, this.prevSkipImages);
            GL11.glPixelStorei(GL12.GL_UNPACK_IMAGE_HEIGHT, this.prevImageHeight);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, this.prevSkipPixels);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, this.prevSkipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, this.prevRowLength);
            restoreUnpackAlignment(this.prevAlignment);
            restorePixelUnpackBuffer(this.prevPbo);
        }
    }

    /** 检测是否支持独立 Sampler Objects（OpenGL 3.3 / ARB_sampler_objects）。 */
    public static boolean supportsSamplerObjects() {
        GLCapabilities caps = GL.getCapabilities();
        return caps.OpenGL33 || caps.GL_ARB_sampler_objects;
    }

    /** 四方一致性还原全部 OpenGL、GlStateManager、Iris、ImmediatelyFast 与 GlCommandEncoder 状态。 */
    public void restore() {
        // 先同步 GlStateManager 缓存，再紧跟原生 GL 强制落盘硬件，彻底杜绝任何原生 GL 调用导致的缓存假命中跳过
        GlStateManager._scissorBox(this.scissorBox[0], this.scissorBox[1], this.scissorBox[2], this.scissorBox[3]);
        if (this.scissor) {
            GlStateManager._enableScissorTest();
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
        } else {
            GlStateManager._disableScissorTest();
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }

        // 先还原高槽位 3D 与 TBO 绑定
        GL13.glActiveTexture(GL13.GL_TEXTURE0 + NOISE3D_UNIT);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, this.savedNoise3dBinding);
        if (this.tboSupported) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + TBO_UNIT);
            GL11.glBindTexture(GL31.GL_TEXTURE_BUFFER, this.savedTboBinding);
        }

        // 12..15 高槽位走原生 GL 避开 GlStateManager.TEXTURES[12] 数组上限
        for (int i = EngineGlState.MOJANG_TEXTURE_SLOTS; i < TRACKED_TEXTURE_UNITS; i++) {
            GL13.glActiveTexture(GL13.GL_TEXTURE0 + i);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.savedGlTextures2D[i]);
            if (this.samplerObjectsSupported) {
                GL33.glBindSampler(i, this.savedSamplers[i]);
            }
            EngineGlState.restoreTrackedShaderTextureOnly(i, this.savedTrackedTextures[i]);
        }

        // 0..11 槽位经 GlStateManager 同步 Mojang 镜像并强制原生落盘：
        // 必须在每个单元都显式执行 GL13.glActiveTexture，防止高槽位循环后硬件停在 TEXTURE15
        // 而 GlStateManager.activeTexture 缓存恰为 0 导致 i=0 时 _activeTexture 被跳过、TEXTURE0 绑定错位。
        for (int i = 0; i < EngineGlState.MOJANG_TEXTURE_SLOTS; i++) {
            int glUnit = GL13.GL_TEXTURE0 + i;
            GlStateManager._activeTexture(glUnit);
            GL13.glActiveTexture(glUnit);
            GlStateManager._bindTexture(this.savedGlTextures2D[i]);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.savedGlTextures2D[i]);
            if (this.samplerObjectsSupported) {
                GL33.glBindSampler(i, this.savedSamplers[i]);
            }
            EngineGlState.restoreTrackedShaderTextureOnly(i, this.savedTrackedTextures[i]);
        }
        syncActiveTexture(this.activeTexture);

        // 还原 VAO / VBO / EBO / PBO / PixelStore / Shader Program
        GlStateManager._glBindVertexArray(this.vao);
        GlStateManager._glBindBuffer(GL15.GL_ARRAY_BUFFER, this.arrayBuffer);
        GlStateManager._glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, this.elementArrayBuffer);
        GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, this.pixelUnpackBuffer);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, this.unpackAlignment);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, this.unpackRowLength);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, this.unpackSkipRows);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, this.unpackSkipPixels);
        GL11.glPixelStorei(GL12.GL_UNPACK_IMAGE_HEIGHT, this.unpackImageHeight);
        GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_IMAGES, this.unpackSkipImages);
        GL11.glPixelStorei(GL11.GL_UNPACK_SWAP_BYTES, this.unpackSwapBytes);
        GL11.glPixelStorei(GL11.GL_UNPACK_LSB_FIRST, this.unpackLsbFirst);
        GlStateManager._glUseProgram(this.program);

        // 经 GlStateManager 同步缓存并原生落盘混合、深度、颜色掩码与剔除，防止原生 GL 修改引发状态泄漏
        GL20.glBlendEquationSeparate(this.blendEqRgb, this.blendEqAlpha);
        GlStateManager._blendFuncSeparate(this.srcRgb, this.dstRgb, this.srcAlpha, this.dstAlpha);
        GL14.glBlendFuncSeparate(this.srcRgb, this.dstRgb, this.srcAlpha, this.dstAlpha);
        if (this.blend) {
            GlStateManager._enableBlend();
            GL11.glEnable(GL11.GL_BLEND);
        } else {
            GlStateManager._disableBlend();
            GL11.glDisable(GL11.GL_BLEND);
        }

        GlStateManager._depthFunc(this.depthFunc);
        GL11.glDepthFunc(this.depthFunc);
        if (this.depthTest) {
            GlStateManager._enableDepthTest();
            GL11.glEnable(GL11.GL_DEPTH_TEST);
        } else {
            GlStateManager._disableDepthTest();
            GL11.glDisable(GL11.GL_DEPTH_TEST);
        }
        GlStateManager._depthMask(this.depthMask);
        GL11.glDepthMask(this.depthMask);
        if (this.depthClampSupported) {
            if (this.depthClamp) {
                GL11.glEnable(GL32.GL_DEPTH_CLAMP);
            } else {
                GL11.glDisable(GL32.GL_DEPTH_CLAMP);
            }
        }
        EngineGlState.colorMask(this.colorMaskR, this.colorMaskG, this.colorMaskB, this.colorMaskA);
        GL11.glColorMask(this.colorMaskR, this.colorMaskG, this.colorMaskB, this.colorMaskA);

        if (this.cull) {
            GlStateManager._enableCull();
            GL11.glEnable(GL11.GL_CULL_FACE);
        } else {
            GlStateManager._disableCull();
            GL11.glDisable(GL11.GL_CULL_FACE);
        }

        // 还原 Read/Draw FBO、视口与深度范围（同步 ImmediatelyFast 与 Iris 视口缓存并强制硬件对齐）
        GL11.glDepthRange(this.depthRange[0], this.depthRange[1]);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.drawFbo);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, this.readFbo);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, this.drawFbo);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, this.readFbo);
        GlStateManager._viewport(this.viewport[0], this.viewport[1], this.viewport[2], this.viewport[3]);

        // 精准失效 Blaze3D GlCommandEncoder 缓存，迫使下一个 GlRenderPass 完整重设管线
        EngineGlBackend.invalidateBlaze3dState();
    }
}
