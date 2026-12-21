package qwq.qingyi.annihilationblade.modern_ui;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gl.ImmediatelyFastCompat;
import qwq.qingyi.annihilationblade.render_engine.gl.RenderFence;

/**
 * 黑洞视界内部 3D 潮汐拉伸圣典铭文离屏 SDF 图集烘焙器（Fabric 26.1.2 Blaze3D 原生离屏版）。
 * <p>
 * 架构原则：
 * <ul>
 *   <li>当 {@link ModernUiCompat#isTextEngineActive()} 为 {@code false} 时直接返回 {@code 0}，零显存、零 CPU 开销；</li>
 *   <li>启用时基于 MC 26.1.2 原生 {@link TextureTarget}（含匹配尺寸深度缓冲）+
 *       {@link RenderSystem#outputColorTextureOverride} / {@link RenderSystem#outputDepthTextureOverride}
 *       + {@link ProjectionMatrixBuffer} 离屏光栅化 {@link Font#drawInBatch}（由 Modern UI 自动接管为高清矢量字形），
 *       避免 26.1.2 {@code RenderType#draw} 覆盖回主屏 FBO；</li>
 *   <li>随后执行线性时间 O(WH) Felzenszwalb–Huttenlocher 精确 2D 欧氏有符号距离变换（EDT）与 Sobel 边缘法线提取，
 *       按 {@code R=原始高清Alpha, G=精确2D SDF(0.5为边界), B/A=归一化边缘法线} 打包上传为带 Mipmap 的 {@code RGBA8} 纹理。</li>
 * </ul>
 */
public final class ModernUiInscriptionAtlas implements EnginePipeline.InscriptionAtlasProvider {
    public static final ModernUiInscriptionAtlas INSTANCE = new ModernUiInscriptionAtlas();

    public static final int ATLAS_WIDTH = 1024;
    public static final int ATLAS_HEIGHT = 512;
    private static final int HALF_HEIGHT = ATLAS_HEIGHT / 2;
    private static final float SDF_SPREAD_PX = 18.0F;
    private static final float INF_DIST_SQ = 1.0E12F;

    public static final String KEY_PRIMARY = "stellaris.annihilationbladeex.blackhole.inscription.primary";
    public static final String KEY_SECONDARY = "stellaris.annihilationbladeex.blackhole.inscription.secondary";

    private int atlasTexture;
    private String bakedLanguage = "";
    private boolean bakeFailed;
    private int emptyRetryCount;

    private ModernUiInscriptionAtlas() {
    }

    @Override
    public int ensureBakedTexture(boolean allowInterior) {
        if (!allowInterior || !ModernUiCompat.isTextEngineActive() || this.bakeFailed || !EngineGlBackend.isOpenGlActive()) {
            return 0;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.font == null) {
            return 0;
        }
        String lang = resolveLanguageCode(mc);
        if (this.atlasTexture != 0 && lang.equals(this.bakedLanguage)) {
            return this.atlasTexture;
        }
        this.bakeNow(mc, lang);
        return this.atlasTexture;
    }

    @Override
    public void onResourceReload() {
        this.destroy();
        this.bakeFailed = false;
        this.emptyRetryCount = 0;
    }

    @Override
    public void destroy() {
        if (this.atlasTexture != 0) {
            if (RenderSystem.isOnRenderThread()) {
                GL11.glDeleteTextures(this.atlasTexture);
            }
            this.atlasTexture = 0;
        }
        this.bakedLanguage = "";
    }

    public boolean ready() {
        return this.atlasTexture != 0;
    }

    private void bakeNow(Minecraft mc, String lang) {
        String primary = Component.translatable(KEY_PRIMARY).getString();
        String secondary = Component.translatable(KEY_SECONDARY).getString();
        if ((primary == null || primary.isBlank()) && (secondary == null || secondary.isBlank())) {
            return;
        }

        ImmediatelyFastCompat.flushHudBatchingIfActive();
        TextureTarget bakeTarget = null;
        try (RenderFence ignoredFence = RenderFence.enter("modernui_inscription_bake")) {
            // 1. 阶段一（纯 Blaze3D）：创建含深度附件的离屏 TextureTarget 并借助 outputTextureOverride 执行 Font 光栅化
            bakeTarget = new TextureTarget("abex_inscription_bake", ATLAS_WIDTH, ATLAS_HEIGHT, true);
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            encoder.clearColorAndDepthTextures(bakeTarget.getColorTexture(), 0, bakeTarget.getDepthTexture(), 1.0);

            Projection orthoProj = new Projection();
            orthoProj.setupOrtho(-1000.0F, 1000.0F, (float) ATLAS_WIDTH, (float) ATLAS_HEIGHT, true);

            try (ProjectionMatrixBuffer projBuffer = new ProjectionMatrixBuffer("abex_inscription_proj")) {
                RenderSystem.backupProjectionMatrix();
                RenderSystem.setProjectionMatrix(projBuffer.getBuffer(orthoProj), ProjectionType.ORTHOGRAPHIC);
                Matrix4fStack mvStack = RenderSystem.getModelViewStack();
                mvStack.pushMatrix();
                mvStack.identity();

                GpuTextureView prevColorOverride = RenderSystem.outputColorTextureOverride;
                GpuTextureView prevDepthOverride = RenderSystem.outputDepthTextureOverride;
                RenderSystem.outputColorTextureOverride = bakeTarget.getColorTextureView();
                RenderSystem.outputDepthTextureOverride = bakeTarget.getDepthTextureView();
                try (ByteBufferBuilder localAlloc = new ByteBufferBuilder(65536)) {
                    MultiBufferSource.BufferSource localBuffers = MultiBufferSource.immediate(localAlloc);
                    drawCenteredSlot(mc.font, localBuffers, primary, 128.0F, 900.0F, 9.6F, 3.2F);
                    drawCenteredSlot(mc.font, localBuffers, secondary, 384.0F, 920.0F, 7.2F, 2.6F);
                    localBuffers.endBatch();
                } finally {
                    RenderSystem.outputColorTextureOverride = prevColorOverride;
                    RenderSystem.outputDepthTextureOverride = prevDepthOverride;
                    mvStack.popMatrix();
                    RenderSystem.restoreProjectionMatrix();
                }
            }

            // 2. 阶段二（GlGuard 隔离的原生 GL 读回 + CPU 精确 2D EDT + Mipmap 上传）
            int rawTex = EngineGlBackend.glTextureId(bakeTarget.getColorTexture());
            if (rawTex <= 0) {
                throw new IllegalStateException("Inscription bake TextureTarget returned invalid GL texture id");
            }

            ByteBuffer readBuf = BufferUtils.createByteBuffer(ATLAS_WIDTH * ATLAS_HEIGHT * 4);
            GlGuard guard = GlGuard.capture();
            int prevPackAlign = GL11.glGetInteger(GL11.GL_PACK_ALIGNMENT);
            int prevPackBuffer = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
            try {
                GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
                if (prevPackBuffer != 0) {
                    GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
                }
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, rawTex);
                GL11.glGetTexImage(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, readBuf);

                int nonZeroPixels = countOpaquePixels(readBuf, ATLAS_WIDTH * ATLAS_HEIGHT);
                if (nonZeroPixels < 64) {
                    if (++this.emptyRetryCount > 8) {
                        this.bakeFailed = true;
                        AnnihilationBladeex.LOGGER.warn(
                                "[ModernUI Compat] Inscription bake produced empty mask after retries; disabling 3D inscription."
                        );
                    }
                    return;
                }

                ByteBuffer packedSdf = buildSdfAndNormalAtlas(readBuf, ATLAS_WIDTH, ATLAS_HEIGHT);
                this.uploadFinalAtlas(packedSdf);
                this.bakedLanguage = lang;
                this.emptyRetryCount = 0;
                AnnihilationBladeex.LOGGER.info(
                        "[ModernUI Compat] Baked 3D black-hole inscription SDF atlas ({}x{}, lang={}, litPx={}).",
                        ATLAS_WIDTH,
                        ATLAS_HEIGHT,
                        lang,
                        nonZeroPixels
                );
            } finally {
                GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, prevPackAlign);
                if (prevPackBuffer != 0) {
                    GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, prevPackBuffer);
                }
                guard.restore();
            }
        } catch (Throwable error) {
            this.bakeFailed = true;
            this.destroy();
            AnnihilationBladeex.LOGGER.error(
                    "[ModernUI Compat] Failed to bake Modern UI 3D inscription atlas; falling back to pure geometric interior.",
                    error
            );
        } finally {
            if (bakeTarget != null) {
                bakeTarget.destroyBuffers();
            }
        }
    }

    private static void drawCenteredSlot(
            Font font,
            MultiBufferSource.BufferSource buffers,
            String text,
            float centerY,
            float maxWidthPx,
            float maxScale,
            float minScale
    ) {
        if (text == null || text.isBlank()) {
            return;
        }
        int rawW = Math.max(1, font.width(text));
        float scale = Math.max(minScale, Math.min(maxScale, maxWidthPx / (float) rawW));
        float scaledW = rawW * scale;
        float scaledH = font.lineHeight * scale;
        float drawX = ((float) ATLAS_WIDTH - scaledW) * 0.5F;
        float drawY = centerY - scaledH * 0.5F;

        Matrix4f mat = new Matrix4f()
                .translate(drawX, drawY, 0.0F)
                .scale(scale, scale, 1.0F);
        font.drawInBatch(
                text,
                0.0F,
                0.0F,
                0xFFFFFFFF,
                false,
                mat,
                buffers,
                Font.DisplayMode.NORMAL,
                0,
                0x00F000F0
        );
    }

    private void uploadFinalAtlas(ByteBuffer rgba) {
        if (this.atlasTexture == 0) {
            this.atlasTexture = GL11.glGenTextures();
        }
        try (GlGuard.UnpackStateGuard ignored = GlGuard.saveAndResetUnpackState(1)) {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.atlasTexture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexImage2D(
                    GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
                    ATLAS_WIDTH, ATLAS_HEIGHT, 0,
                    GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, rgba
            );
            GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        }
    }

    private static int countOpaquePixels(ByteBuffer rgba, int pixelCount) {
        int count = 0;
        for (int i = 0; i < pixelCount; i++) {
            int a = rgba.get(i * 4 + 3) & 0xFF;
            if (a >= 96) {
                count++;
            }
        }
        return count;
    }

    private static ByteBuffer buildSdfAndNormalAtlas(ByteBuffer rawRgba, int w, int h) {
        int total = w * h;
        float[] alpha = new float[total];
        float[] signedDist = new float[total];

        for (int i = 0; i < total; i++) {
            int r = rawRgba.get(i * 4) & 0xFF;
            int a = rawRgba.get(i * 4 + 3) & 0xFF;
            alpha[i] = Math.min(a, r) / 255.0F;
        }

        computeSlotSignedDistance(alpha, signedDist, w, 0, HALF_HEIGHT);
        computeSlotSignedDistance(alpha, signedDist, w, HALF_HEIGHT, h - HALF_HEIGHT);

        ByteBuffer out = BufferUtils.createByteBuffer(total * 4);
        for (int y = 0; y < h; y++) {
            int slotMinY = y < HALF_HEIGHT ? 0 : HALF_HEIGHT;
            int slotMaxY = y < HALF_HEIGHT ? (HALF_HEIGHT - 1) : (h - 1);
            int ym = Math.max(slotMinY, y - 1);
            int yp = Math.min(slotMaxY, y + 1);

            for (int x = 0; x < w; x++) {
                int xm = Math.max(0, x - 1);
                int xp = Math.min(w - 1, x + 1);
                int idx = y * w + x;

                float sd = signedDist[idx];
                float sdfNorm = clamp01(0.5F - sd / SDF_SPREAD_PX);

                float tl = signedDist[yp * w + xm];
                float tc = signedDist[yp * w + x];
                float tr = signedDist[yp * w + xp];
                float ml = signedDist[y * w + xm];
                float mr = signedDist[y * w + xp];
                float bl = signedDist[ym * w + xm];
                float bc = signedDist[ym * w + x];
                float br = signedDist[ym * w + xp];

                float gx = (tr + 2.0F * mr + br) - (tl + 2.0F * ml + bl);
                float gy = (tl + 2.0F * tc + tr) - (bl + 2.0F * bc + br);
                float gLen = (float) Math.sqrt(gx * gx + gy * gy);
                float nx = gLen > 1.0E-4F ? (gx / gLen) : 0.0F;
                float ny = gLen > 1.0E-4F ? (gy / gLen) : 1.0F;

                out.put((byte) Math.round(clamp01(alpha[idx]) * 255.0F));
                out.put((byte) Math.round(sdfNorm * 255.0F));
                out.put((byte) Math.round(clamp01(nx * 0.5F + 0.5F) * 255.0F));
                out.put((byte) Math.round(clamp01(ny * 0.5F + 0.5F) * 255.0F));
            }
        }
        out.flip();
        return out;
    }

    private static void computeSlotSignedDistance(float[] alpha, float[] outSignedDist, int w, int yOffset, int slotH) {
        int n = w * slotH;
        float[] outGrid = new float[n];
        float[] inGrid = new float[n];
        for (int y = 0; y < slotH; y++) {
            int srcRow = (yOffset + y) * w;
            int dstRow = y * w;
            for (int x = 0; x < w; x++) {
                boolean inside = alpha[srcRow + x] >= 0.5F;
                outGrid[dstRow + x] = inside ? 0.0F : INF_DIST_SQ;
                inGrid[dstRow + x] = inside ? INF_DIST_SQ : 0.0F;
            }
        }

        edt2d(outGrid, w, slotH);
        edt2d(inGrid, w, slotH);

        for (int y = 0; y < slotH; y++) {
            int srcRow = (yOffset + y) * w;
            int dstRow = y * w;
            for (int x = 0; x < w; x++) {
                float a = alpha[srcRow + x];
                float dOut = (float) Math.sqrt(Math.max(0.0F, outGrid[dstRow + x]));
                float dIn = (float) Math.sqrt(Math.max(0.0F, inGrid[dstRow + x]));
                float sd = dOut - dIn;
                if (a > 0.02F && a < 0.98F) {
                    float subpixel = 0.5F - a;
                    sd = (Math.abs(sd) < 1.5F) ? (sd * 0.45F + subpixel * 0.55F) : sd;
                }
                outSignedDist[srcRow + x] = sd;
            }
        }
    }

    private static void edt2d(float[] grid, int w, int h) {
        int maxDim = Math.max(w, h);
        float[] f = new float[maxDim];
        float[] d = new float[maxDim];
        int[] v = new int[maxDim];
        float[] z = new float[maxDim + 1];

        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) {
                f[y] = grid[y * w + x];
            }
            edt1d(f, d, v, z, h);
            for (int y = 0; y < h; y++) {
                grid[y * w + x] = d[y];
            }
        }
        for (int y = 0; y < h; y++) {
            int row = y * w;
            System.arraycopy(grid, row, f, 0, w);
            edt1d(f, d, v, z, w);
            System.arraycopy(d, 0, grid, row, w);
        }
    }

    private static void edt1d(float[] f, float[] d, int[] v, float[] z, int n) {
        int k = 0;
        v[0] = 0;
        z[0] = -INF_DIST_SQ;
        z[1] = INF_DIST_SQ;
        for (int q = 1; q < n; q++) {
            float fq = f[q];
            float s = ((fq + q * q) - (f[v[k]] + v[k] * v[k])) / (2.0F * (q - v[k]));
            while (s <= z[k]) {
                k--;
                s = ((fq + q * q) - (f[v[k]] + v[k] * v[k])) / (2.0F * (q - v[k]));
            }
            k++;
            v[k] = q;
            z[k] = s;
            z[k + 1] = INF_DIST_SQ;
        }
        k = 0;
        for (int q = 0; q < n; q++) {
            while (z[k + 1] < q) {
                k++;
            }
            int dq = q - v[k];
            d[q] = dq * dq + f[v[k]];
        }
    }

    private static String resolveLanguageCode(Minecraft mc) {
        try {
            String selected = mc.getLanguageManager().getSelected();
            return selected == null ? "en_us" : selected;
        } catch (Throwable ignored) {
            return "en_us";
        }
    }

    private static float clamp01(float v) {
        return v < 0.0F ? 0.0F : (v > 1.0F ? 1.0F : v);
    }
}
