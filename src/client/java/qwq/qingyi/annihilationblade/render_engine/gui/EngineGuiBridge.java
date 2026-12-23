package qwq.qingyi.annihilationblade.render_engine.gui;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gl.ImmediatelyFastCompat;

/**
 * MC 26.1.2 Retained-Mode GUI 双轨自定义 OpenGL 渲染桥接中心。
 * <p>
 * 彻底解耦 26.1.2 保留模式 {@link net.minecraft.client.gui.render.GuiRenderer} 与原生 OpenGL 特效渲染：
 * <ol>
 *   <li><b>轨道 A — Stratum 切分实时抓屏折射 Pass</b>：面向液态玻璃 Tooltip、黑洞 6.0 引力透镜 Tooltip 等需要
 *       1:1 实时抓取屏幕已绘制画面（3D 世界 + 背景高斯模糊 + 背包槽位 + 物品 + JEI 侧边栏）并在文字层前后叠加
 *       原生 GL 着色器的场景。普通帧 O(1) 零拆批直通原版；</li>
 *   <li><b>轨道 B — 离屏 {@link TextureTarget} 贴图池 + 原生 {@link BlitRenderState}</b>：面向圣物级 GUI 光环
 *       （Underlay / Overlay）等纯程序化着色器 Quad。每帧每 {@code cacheKey} 仅烘焙一次，直接以原版
 *       {@link RenderPipelines#GUI_TEXTURED_PREMULTIPLIED_ALPHA} 提交至 {@link GuiRenderState}，零额外 RenderPass 拆批，
 *       天然继承 26.1.2 包围盒自动升层（{@code Underlay < 物品 < Overlay < 数量/耐久条}）、{@code scissorStack} 与
 *       {@code BEFORE_BLUR / AFTER_BLUR} 分区。</li>
 * </ol>
 */
public final class EngineGuiBridge {
    /** 轨道 A：挂载在某个 Stratum 之前或之后的原生 OpenGL GUI Pass。 */
    @FunctionalInterface
    public interface GuiGlPass {
        void execute(GuiPassContext context);
    }

    /** 轨道 A 执行上下文（调用时已处于 {@link GlGuard} 保护且已绑定主 FBO 与物理视口）。 */
    public record GuiPassContext(
            RenderTarget mainTarget,
            int fbWidth,
            int fbHeight,
            int guiWidth,
            int guiHeight,
            float guiScale,
            GuiRenderState.TraverseRange range
    ) {
        /**
         * 1:1 实时抓取当前 {@code mainTarget} 中已绘制完成的屏幕颜色内容，返回可直接绑定采样的 OpenGL 2D 纹理 ID。
         * 调用后自动重新绑定回 {@code mainTarget}，失败或非 OpenGL 后端返回 {@code 0}。
         */
        public int captureScreenColorTexture() {
            return EngineGuiBridge.captureMainScreenColor(this.mainTarget);
        }

        /** 获取共享单位四边形 VBO（{@code [-1, 1] x [-1, 1]}，格式 {@code POSITION_TEX}）。 */
        public EngineVertexBuffer unitQuadVbo() {
            return EngineGuiBridge.ensureUnitQuadVbo();
        }
    }

    /** 轨道 B：离屏贴图混合语义（均通过 {@link RenderPipelines#GUI_TEXTURED_PREMULTIPLIED_ALPHA} 零拆批合成至主屏）。 */
    public enum OffscreenBlendMode {
        /** 预乘 Alpha（着色器直接输出预乘 RGBA）。 */
        PREMULTIPLIED_ALPHA,
        /**
         * 数学等价纯 Additive：烘焙时采用 {@code (SRC_ALPHA, ZERO, ZERO, ZERO)} 将 {@code (rgb, a)} 写入为
         * {@code (rgb * a, 0.0)}，屏幕 Blit 时由 {@code (ONE, ONE_MINUS_SRC_ALPHA)} 精确还原 {@code dst + rgb * a}。
         */
        ADDITIVE
    }

    /** 轨道 B 离屏烘焙上下文（调用时已绑定离屏 {@link TextureTarget}、清空透明黑并设好混合模式）。 */
    public record OffscreenQuadContext(
            int width,
            int height,
            EngineVertexBuffer unitQuadVbo,
            Matrix4fc modelView,
            Matrix4fc projection
    ) {
    }

    /** 已绑定到具体 {@code GuiRenderer#draws} 下标的 Stratum Pass 记录。 */
    public static final class BoundStratumPass {
        public final int stratumIndex;
        public final boolean beforeStratum;
        public final GuiGlPass pass;
        public int drawIndex = -1;
        @Nullable
        public GuiRenderState.TraverseRange range;
        public boolean executed;

        private BoundStratumPass(int stratumIndex, boolean beforeStratum, GuiGlPass pass) {
            this.stratumIndex = stratumIndex;
            this.beforeStratum = beforeStratum;
            this.pass = pass;
        }
    }

    private static final class OffscreenSlot {
        final String key;
        TextureTarget target;
        int width;
        int height;
        OffscreenBlendMode blendMode;
        boolean dirtyThisFrame;
        @Nullable
        Consumer<OffscreenQuadContext> bakeAction;

        OffscreenSlot(String key, TextureTarget target, int width, int height, OffscreenBlendMode blendMode) {
            this.key = key;
            this.target = target;
            this.width = width;
            this.height = height;
            this.blendMode = blendMode;
        }
    }

    private static final Matrix4f IDENTITY_MAT = new Matrix4f();
    /** +Y 向下正交投影，确保离屏单位四边形与原生 GUI 屏幕坐标系（含 45° 扫光方向）100% 一致。 */
    private static final Matrix4f OFFSCREEN_GUI_ORTHO = new Matrix4f().setOrtho(-1.0F, 1.0F, 1.0F, -1.0F, -1.0F, 1.0F);

    private static final List<BoundStratumPass> REGISTERED_PASSES = new ArrayList<>(4);
    private static final List<BoundStratumPass> BOUND_BEFORE_BLUR = new ArrayList<>(4);
    private static final List<BoundStratumPass> BOUND_AFTER_BLUR = new ArrayList<>(4);

    private static final Map<String, OffscreenSlot> OFFSCREEN_SLOTS = new LinkedHashMap<>();
    private static final List<OffscreenSlot> DIRTY_SLOTS = new ArrayList<>(8);

    @Nullable
    private static EngineVertexBuffer unitQuadVbo;
    private static int captureFbo;
    private static int captureColorTex;
    private static int captureWidth;
    private static int captureHeight;
    private static boolean stratumErrorLogged;

    private EngineGuiBridge() {
    }

    // ==================== 轨道 A：Stratum 切分实时抓屏 Pass ====================

    /**
     * 向当前 {@link GuiGraphicsExtractor} 所处的最新 Stratum 登记前置与/或后置原生 GL Pass。
     * 调用方应先调用 {@link GuiGraphicsExtractor#nextStratum()} 隔离出独立 Stratum，再调用本方法，随后照常绘制文字与图标。
     */
    public static void registerStratumPasses(
            GuiGraphicsExtractor graphics,
            @Nullable GuiGlPass beforeStratum,
            @Nullable GuiGlPass afterStratum
    ) {
        if (graphics == null || (beforeStratum == null && afterStratum == null)) {
            return;
        }
        if (!EngineGlBackend.isOpenGlActive()) {
            return;
        }
        int stratumIndex = Math.max(0, graphics.guiRenderState.strata.size() - 1);
        if (beforeStratum != null) {
            REGISTERED_PASSES.add(new BoundStratumPass(stratumIndex, true, beforeStratum));
        }
        if (afterStratum != null) {
            REGISTERED_PASSES.add(new BoundStratumPass(stratumIndex, false, afterStratum));
        }
    }

    public static void registerBeforeStratumPass(GuiGraphicsExtractor graphics, GuiGlPass pass) {
        registerStratumPasses(graphics, pass, null);
    }

    public static void registerAfterStratumPass(GuiGraphicsExtractor graphics, GuiGlPass pass) {
        registerStratumPasses(graphics, null, pass);
    }

    /** 本帧是否登记了任何 Stratum 级自定义 GL Pass（99% 普通帧 O(1) 返回 {@code false}）。 */
    public static boolean hasPendingStratumPasses() {
        return !REGISTERED_PASSES.isEmpty();
    }

    /** 供 {@code GuiRendererMixin#prepare} 开头重置本帧绑定表。 */
    public static void beginPrepareFrame() {
        BOUND_BEFORE_BLUR.clear();
        BOUND_AFTER_BLUR.clear();
        for (int i = 0; i < REGISTERED_PASSES.size(); i++) {
            BoundStratumPass entry = REGISTERED_PASSES.get(i);
            entry.drawIndex = -1;
            entry.range = null;
            entry.executed = false;
        }
    }

    public static boolean hasBeforePasses(int stratumIndex) {
        for (int i = 0; i < REGISTERED_PASSES.size(); i++) {
            BoundStratumPass e = REGISTERED_PASSES.get(i);
            if (e.beforeStratum && e.stratumIndex == stratumIndex) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasAfterPasses(int stratumIndex) {
        for (int i = 0; i < REGISTERED_PASSES.size(); i++) {
            BoundStratumPass e = REGISTERED_PASSES.get(i);
            if (!e.beforeStratum && e.stratumIndex == stratumIndex) {
                return true;
            }
        }
        return false;
    }

    /** 在 {@code addElementsToMeshes} 切分并刷出当前批次后，将指定 Stratum 的前置 Pass 绑定至精确 {@code drawIndex}。 */
    public static void bindBeforePasses(int stratumIndex, int drawIndex, GuiRenderState.TraverseRange range) {
        List<BoundStratumPass> targetList = range == GuiRenderState.TraverseRange.BEFORE_BLUR
                ? BOUND_BEFORE_BLUR
                : BOUND_AFTER_BLUR;
        for (int i = 0; i < REGISTERED_PASSES.size(); i++) {
            BoundStratumPass e = REGISTERED_PASSES.get(i);
            if (e.beforeStratum && e.stratumIndex == stratumIndex) {
                e.drawIndex = drawIndex;
                e.range = range;
                targetList.add(e);
            }
        }
    }

    /** 在 {@code addElementsToMeshes} 切分并刷出当前批次后，将指定 Stratum 的后置 Pass 绑定至精确 {@code drawIndex}。 */
    public static void bindAfterPasses(int stratumIndex, int drawIndex, GuiRenderState.TraverseRange range) {
        List<BoundStratumPass> targetList = range == GuiRenderState.TraverseRange.BEFORE_BLUR
                ? BOUND_BEFORE_BLUR
                : BOUND_AFTER_BLUR;
        for (int i = 0; i < REGISTERED_PASSES.size(); i++) {
            BoundStratumPass e = REGISTERED_PASSES.get(i);
            if (!e.beforeStratum && e.stratumIndex == stratumIndex) {
                e.drawIndex = drawIndex;
                e.range = range;
                targetList.add(e);
            }
        }
    }

    public static boolean hasBoundStratumPasses(GuiRenderState.TraverseRange range) {
        return range == GuiRenderState.TraverseRange.BEFORE_BLUR
                ? !BOUND_BEFORE_BLUR.isEmpty()
                : !BOUND_AFTER_BLUR.isEmpty();
    }

    public static List<BoundStratumPass> getBoundPasses(GuiRenderState.TraverseRange range) {
        return range == GuiRenderState.TraverseRange.BEFORE_BLUR ? BOUND_BEFORE_BLUR : BOUND_AFTER_BLUR;
    }

    /** 在两次已关闭的 Blaze3D {@code RenderPass} 之间安全执行单个自定义原生 GL GUI Pass。 */
    public static void executeBoundPass(BoundStratumPass entry, RenderTarget mainTarget) {
        if (entry == null || entry.executed || mainTarget == null || !EngineGlBackend.isOpenGlActive()) {
            return;
        }
        entry.executed = true;
        ImmediatelyFastCompat.flushHudBatchingIfActive();
        GlGuard guard = GlGuard.capture();
        try {
            EngineGlBackend.bindTargetWrite(mainTarget, true);
            EngineGlState.disableScissor();

            Minecraft mc = Minecraft.getInstance();
            Window window = mc != null ? mc.getWindow() : null;
            int fbW = Math.max(1, mainTarget.width);
            int fbH = Math.max(1, mainTarget.height);
            int guiW = window != null ? Math.max(1, window.getGuiScaledWidth()) : fbW;
            int guiH = window != null ? Math.max(1, window.getGuiScaledHeight()) : fbH;
            float guiScale = window != null ? (float) window.getGuiScale() : 1.0F;
            GuiRenderState.TraverseRange range = entry.range != null
                    ? entry.range
                    : GuiRenderState.TraverseRange.AFTER_BLUR;

            entry.pass.execute(new GuiPassContext(mainTarget, fbW, fbH, guiW, guiH, guiScale, range));
        } catch (Throwable throwable) {
            if (!stratumErrorLogged) {
                stratumErrorLogged = true;
                AnnihilationBladeex.LOGGER.error(
                        "[EngineGuiBridge] Custom GUI stratum pass failed (subsequent errors suppressed until reload)",
                        throwable
                );
            }
        } finally {
            guard.restore();
        }
    }

    /** 兜底执行因原版 {@code draws} 为空或 {@code AFTER_BLUR} 无元素提前返回而未触发的挂钩 Pass。 */
    public static void flushUnexecutedPasses(RenderTarget mainTarget) {
        if (REGISTERED_PASSES.isEmpty() || mainTarget == null) {
            return;
        }
        for (int i = 0; i < BOUND_BEFORE_BLUR.size(); i++) {
            BoundStratumPass entry = BOUND_BEFORE_BLUR.get(i);
            if (!entry.executed) {
                executeBoundPass(entry, mainTarget);
            }
        }
        for (int i = 0; i < BOUND_AFTER_BLUR.size(); i++) {
            BoundStratumPass entry = BOUND_AFTER_BLUR.get(i);
            if (!entry.executed) {
                executeBoundPass(entry, mainTarget);
            }
        }
        for (int i = 0; i < REGISTERED_PASSES.size(); i++) {
            BoundStratumPass entry = REGISTERED_PASSES.get(i);
            if (!entry.executed) {
                executeBoundPass(entry, mainTarget);
            }
        }
    }

    /** 每帧 {@code GuiRenderer#render} 退出时无条件清理本帧临时 Pass 队列，防跨帧泄漏。 */
    public static void endFrame() {
        REGISTERED_PASSES.clear();
        BOUND_BEFORE_BLUR.clear();
        BOUND_AFTER_BLUR.clear();
        if (!DIRTY_SLOTS.isEmpty()) {
            for (int i = 0; i < DIRTY_SLOTS.size(); i++) {
                OffscreenSlot slot = DIRTY_SLOTS.get(i);
                slot.dirtyThisFrame = false;
                slot.bakeAction = null;
            }
            DIRTY_SLOTS.clear();
        }
    }

    /** 1:1 {@code glBlitFramebuffer} 抓取当前主渲染目标颜色缓冲至复用抓帧纹理（须在 {@link GlGuard} 内调用）。 */
    public static int captureMainScreenColor(@Nullable RenderTarget mainTarget) {
        if (mainTarget == null || !EngineGlBackend.isOpenGlActive()) {
            return 0;
        }
        int mainFbo = EngineGlBackend.resolveTargetFbo(mainTarget);
        if (mainFbo <= 0) {
            return 0;
        }
        int w = Math.max(1, mainTarget.width);
        int h = Math.max(1, mainTarget.height);
        if (!ensureCaptureTarget(w, h)) {
            return 0;
        }
        EngineGlState.bindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainFbo);
        EngineGlState.bindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, captureFbo);
        GL30.glBlitFramebuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        EngineGlState.bindFramebuffer(GL30.GL_FRAMEBUFFER, mainFbo);
        EngineGlState.viewport(0, 0, w, h);
        return captureColorTex;
    }

    private static boolean ensureCaptureTarget(int w, int h) {
        if (captureFbo > 0 && captureColorTex > 0 && captureWidth == w && captureHeight == h) {
            return true;
        }
        destroyCaptureTarget();
        try (GlGuard.UnpackStateGuard ignored = GlGuard.saveAndResetUnpackState(1)) {
            captureColorTex = GL11.glGenTextures();
            EngineGlState.bindTexture2D(0, captureColorTex);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
                    w, h, 0,
                    GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null
            );

            captureFbo = GL30.glGenFramebuffers();
            EngineGlState.bindFramebuffer(GL30.GL_FRAMEBUFFER, captureFbo);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, captureColorTex, 0);
            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                destroyCaptureTarget();
                return false;
            }
            captureWidth = w;
            captureHeight = h;
            return true;
        }
    }

    private static void destroyCaptureTarget() {
        if (captureFbo > 0) {
            GL30.glDeleteFramebuffers(captureFbo);
            captureFbo = 0;
        }
        if (captureColorTex > 0) {
            GL11.glDeleteTextures(captureColorTex);
            captureColorTex = 0;
        }
        captureWidth = 0;
        captureHeight = 0;
    }

    // ==================== 轨道 B：离屏 TextureTarget 贴图池（圣物光环等） ====================

    /**
     * 提交一个由原生 GL 着色器离屏烘焙并在主屏以零拆批原生 {@link BlitRenderState} 绘制的 GUI 四边形。
     * <p>
     * 同一帧内相同 {@code cacheKey} 仅烘焙一次，多个同款圣物槽位自动共享纹理视图。
     */
    public static void submitOffscreenShaderQuad(
            GuiGraphicsExtractor graphics,
            String cacheKey,
            int texWidth,
            int texHeight,
            OffscreenBlendMode blendMode,
            int x0,
            int y0,
            int x1,
            int y1,
            Consumer<OffscreenQuadContext> bakeAction
    ) {
        if (graphics == null || cacheKey == null || cacheKey.isEmpty() || bakeAction == null) {
            return;
        }
        if (!EngineGlBackend.isOpenGlActive() || x1 <= x0 || y1 <= y0) {
            return;
        }
        int w = Math.max(16, texWidth);
        int h = Math.max(16, texHeight);
        OffscreenSlot slot = getOrCreateOffscreenSlot(cacheKey, w, h, blendMode);
        if (slot == null) {
            return;
        }
        if (!slot.dirtyThisFrame) {
            slot.dirtyThisFrame = true;
            slot.blendMode = blendMode;
            slot.bakeAction = bakeAction;
            DIRTY_SLOTS.add(slot);
        }

        GpuTextureView colorView = slot.target.getColorTextureView();
        if (colorView == null || colorView.isClosed()) {
            return;
        }
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        // BlitRenderState 参数顺序严格为 (x0, y0, x1, y1, u0, u1, v0, v1)；FBO 顶部对应 v=1、底部对应 v=0
        BlitRenderState blit = new BlitRenderState(
                RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA,
                TextureSetup.singleTexture(colorView, sampler),
                new Matrix3x2f(graphics.pose()),
                x0,
                y0,
                x1,
                y1,
                0.0F,
                1.0F,
                1.0F,
                0.0F,
                0xFFFFFFFF,
                graphics.scissorStack.peek()
        );
        graphics.guiRenderState.addGuiElement(blit);
    }

    @Nullable
    private static OffscreenSlot getOrCreateOffscreenSlot(String key, int w, int h, OffscreenBlendMode mode) {
        OffscreenSlot slot = OFFSCREEN_SLOTS.get(key);
        if (slot != null) {
            if (slot.target.getColorTexture() == null || slot.target.getColorTexture().isClosed()) {
                slot.target.destroyBuffers();
                slot.target = new TextureTarget("abex_gui_" + key, w, h, false);
                slot.width = w;
                slot.height = h;
            } else if (slot.width != w || slot.height != h) {
                slot.target.resize(w, h);
                slot.width = w;
                slot.height = h;
            }
            return slot;
        }
        TextureTarget target = new TextureTarget("abex_gui_" + key, w, h, false);
        slot = new OffscreenSlot(key, target, w, h, mode);
        OFFSCREEN_SLOTS.put(key, slot);
        return slot;
    }

    /** 在 {@code GuiRenderer#prepare()} 头部一次性烘焙本帧所有脏掉的离屏 UI 纹理。 */
    public static void bakeDirtyOffscreenTargets() {
        if (DIRTY_SLOTS.isEmpty() || !EngineGlBackend.isOpenGlActive()) {
            return;
        }
        EngineVertexBuffer quad = ensureUnitQuadVbo();
        if (quad.isInvalid()) {
            DIRTY_SLOTS.clear();
            return;
        }
        ImmediatelyFastCompat.flushHudBatchingIfActive();
        GlGuard guard = GlGuard.capture();
        try {
            EngineGlState.disableScissor();
            EngineGlState.disableDepthTest();
            EngineGlState.depthMask(false);
            EngineGlState.disableCull();
            EngineGlState.enableBlend();

            for (int i = 0; i < DIRTY_SLOTS.size(); i++) {
                OffscreenSlot slot = DIRTY_SLOTS.get(i);
                Consumer<OffscreenQuadContext> action = slot.bakeAction;
                slot.dirtyThisFrame = false;
                slot.bakeAction = null;
                if (action == null || slot.target.getColorTexture() == null || slot.target.getColorTexture().isClosed()) {
                    continue;
                }
                EngineGlBackend.bindTargetWrite(slot.target, true);
                EngineGlState.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
                EngineGlState.clear(GL11.GL_COLOR_BUFFER_BIT);
                if (slot.blendMode == OffscreenBlendMode.ADDITIVE) {
                    // 将着色器输出的 (rgb, a) 转为 (rgb * a, 0.0)，配合主屏 PREMULTIPLIED_ALPHA 精确等价纯 Additive
                    EngineGlState.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ZERO, GL11.GL_ZERO);
                } else {
                    EngineGlState.blendFuncSeparate(
                            GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA,
                            GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA
                    );
                }
                try {
                    action.accept(new OffscreenQuadContext(
                            slot.width,
                            slot.height,
                            quad,
                            IDENTITY_MAT,
                            OFFSCREEN_GUI_ORTHO
                    ));
                } catch (Throwable throwable) {
                    if (!stratumErrorLogged) {
                        stratumErrorLogged = true;
                        AnnihilationBladeex.LOGGER.error(
                                "[EngineGuiBridge] Offscreen GUI quad bake failed for key={}",
                                slot.key,
                                throwable
                        );
                    }
                }
            }
        } finally {
            DIRTY_SLOTS.clear();
            guard.restore();
        }
    }

    /** 获取或懒创建共享单位四边形 VBO（{@code [-1, 1] x [-1, 1]}，格式 {@link DefaultVertexFormat#POSITION_TEX}）。 */
    public static EngineVertexBuffer ensureUnitQuadVbo() {
        if (unitQuadVbo != null && !unitQuadVbo.isInvalid()) {
            return unitQuadVbo;
        }
        RenderSystem.assertOnRenderThread();
        EngineVertexBuffer vbo = new EngineVertexBuffer();
        BufferBuilder builder = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_TEX);
        builder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, 0.0F);
        builder.addVertex(1.0F, -1.0F, 0.0F).setUv(1.0F, 0.0F);
        builder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, 1.0F);
        builder.addVertex(-1.0F, -1.0F, 0.0F).setUv(0.0F, 0.0F);
        builder.addVertex(1.0F, 1.0F, 0.0F).setUv(1.0F, 1.0F);
        builder.addVertex(-1.0F, 1.0F, 0.0F).setUv(0.0F, 1.0F);
        MeshData mesh = builder.build();
        if (mesh != null) {
            vbo.bind();
            vbo.upload(mesh);
            EngineVertexBuffer.unbind();
        }
        unitQuadVbo = vbo;
        return vbo;
    }

    /** 资源重载（F3+T）回调：释放复用离屏资源并重置错误节流标记。 */
    public static void onResourceReload() {
        stratumErrorLogged = false;
        destroy();
    }

    /** 释放全部离屏 {@link TextureTarget}、屏幕抓帧 FBO/纹理与单位四边形 VBO。 */
    public static void destroy() {
        endFrame();
        if (!RenderSystem.isOnRenderThread()) {
            return;
        }
        for (OffscreenSlot slot : OFFSCREEN_SLOTS.values()) {
            slot.target.destroyBuffers();
        }
        OFFSCREEN_SLOTS.clear();
        destroyCaptureTarget();
        if (unitQuadVbo != null) {
            unitQuadVbo.close();
            unitQuadVbo = null;
        }
    }

    public static String statusSummary() {
        return "GuiBridge(gl=" + EngineGlBackend.isOpenGlActive() + ", offscreenSlots=" + OFFSCREEN_SLOTS.size() + ")";
    }
}
