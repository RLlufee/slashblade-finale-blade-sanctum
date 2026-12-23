package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.ui;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLCapabilities;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;

/**
 * 掌中观测终端手绘艺术贴图高质量 GPU 纹理管理器（MC 26.1.2 {@link NativeImage#getPixel} ARGB 解包 + 硬件 Mipmap 适配版）。
 */
public final class StellarisTooltipArtTextures {
    public static final Identifier STAR_MAP_FORK_ID = Identifier.fromNamespaceAndPath(
            "annihilationbladeex", "textures/gui/infinity_stellaris_star_map_fork.png"
    );
    public static final Identifier BLACK_HOLE_ART_ID = Identifier.fromNamespaceAndPath(
            "annihilationbladeex", "textures/gui/infinity_stellaris_black_hole.png"
    );

    public static final StellarisTooltipArtTextures INSTANCE = new StellarisTooltipArtTextures();

    private record DecodedImage(int width, int height, byte[] rgbaBottomUp) {
    }

    private record DecodedBundle(@Nullable DecodedImage starMap, @Nullable DecodedImage blackHole) {
    }

    private int starMapTex;
    private int starMapW;
    private int starMapH;

    private int blackHoleTex;
    private int blackHoleW;
    private int blackHoleH;

    private float appliedAnisotropy = 1.0F;
    private long generation;
    private volatile long uploadedGeneration = -1L;
    @Nullable private volatile DecodedBundle pendingBundle;
    private volatile long pendingGeneration = -1L;
    @Nullable private CompletableFuture<Void> decodeTask;
    private boolean attemptedFallbackLoad;

    private StellarisTooltipArtTextures() {
    }

    public synchronized void onResourceReload(@Nullable ResourceProvider provider) {
        this.generation++;
        final long targetGen = this.generation;
        this.pendingBundle = null;
        this.pendingGeneration = -1L;
        this.attemptedFallbackLoad = false;

        ResourceProvider effective = provider;
        if (effective == null) {
            Minecraft mc = Minecraft.getInstance();
            effective = mc != null ? mc.getResourceManager() : null;
        }
        if (effective == null) {
            return;
        }

        byte[] starBytes = readBytesQuietly(effective, STAR_MAP_FORK_ID);
        byte[] bhBytes = readBytesQuietly(effective, BLACK_HOLE_ART_ID);
        if (starBytes == null && bhBytes == null) {
            return;
        }

        this.decodeTask = CompletableFuture.runAsync(() -> {
            DecodedImage star = decodePngBottomUp(starBytes, "star_map_fork");
            DecodedImage bh = decodePngBottomUp(bhBytes, "black_hole_art");
            synchronized (StellarisTooltipArtTextures.this) {
                if (targetGen == this.generation) {
                    this.pendingBundle = new DecodedBundle(star, bh);
                    this.pendingGeneration = targetGen;
                }
            }
        });
    }

    public void ensureUploadedNonBlocking() {
        RenderSystem.assertOnRenderThread();
        if (this.uploadedGeneration == this.generation && (this.starMapTex != 0 || this.blackHoleTex != 0)) {
            return;
        }

        DecodedBundle bundle;
        long targetGen;
        synchronized (this) {
            if (this.pendingBundle == null && this.decodeTask == null && !this.attemptedFallbackLoad) {
                this.attemptedFallbackLoad = true;
                Minecraft mc = Minecraft.getInstance();
                if (mc != null && mc.getResourceManager() != null) {
                    this.onResourceReload(mc.getResourceManager());
                }
            }
            bundle = this.pendingBundle;
            targetGen = this.pendingGeneration;
            if (bundle == null || targetGen != this.generation) {
                return;
            }
            this.pendingBundle = null;
        }

        this.uploadBundleOnRenderThread(bundle, targetGen);
    }

    private void uploadBundleOnRenderThread(DecodedBundle bundle, long targetGen) {
        int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        EngineGlState.activeTextureUnit(0);
        int prev2d = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try (GlGuard.UnpackStateGuard ignored = GlGuard.saveAndResetUnpackState(4)) {
            this.deleteTexturesOnly();
            this.appliedAnisotropy = queryMaxAnisotropy();

            if (bundle.starMap() != null) {
                this.starMapTex = uploadTexture2DWithMipmap(bundle.starMap(), this.appliedAnisotropy);
                this.starMapW = bundle.starMap().width();
                this.starMapH = bundle.starMap().height();
            }
            if (bundle.blackHole() != null) {
                this.blackHoleTex = uploadTexture2DWithMipmap(bundle.blackHole(), this.appliedAnisotropy);
                this.blackHoleW = bundle.blackHole().width();
                this.blackHoleH = bundle.blackHole().height();
            }
            this.uploadedGeneration = targetGen;
            AnnihilationBladeex.LOGGER.info(
                    "[Stellaris UI] Uploaded mipmapped tooltip art textures (starMap={}x{}, blackHole={}x{}, aniso={}x).",
                    this.starMapW, this.starMapH, this.blackHoleW, this.blackHoleH, String.format(Locale.ROOT, "%.1f", this.appliedAnisotropy)
            );
        } catch (Throwable throwable) {
            AnnihilationBladeex.LOGGER.error("[Stellaris UI] Failed to upload tooltip art textures.", throwable);
            this.deleteTexturesOnly();
        } finally {
            EngineGlState.bindTexture2D(0, prev2d);
            GlGuard.syncActiveTexture(prevActive);
        }
    }

    public boolean starMapReady() {
        return this.starMapTex != 0 && this.starMapW > 0 && this.starMapH > 0;
    }

    public boolean blackHoleArtReady() {
        return this.blackHoleTex != 0 && this.blackHoleW > 0 && this.blackHoleH > 0;
    }

    public int starMapForkTexture() {
        return this.starMapTex;
    }

    public int starMapWidth() {
        return Math.max(1, this.starMapW);
    }

    public int blackHoleArtTexture() {
        return this.blackHoleTex;
    }

    public int blackHoleArtHeight() {
        return Math.max(1, this.blackHoleH);
    }

    public float blackHoleArtAspect() {
        if (this.blackHoleW <= 0 || this.blackHoleH <= 0) {
            return 1280.0F / 853.0F;
        }
        return (float) this.blackHoleW / (float) this.blackHoleH;
    }

    public String statusSummary() {
        return (this.starMapReady() ? "Star=OK" : "Star=WAIT") + "/" + (this.blackHoleArtReady() ? "BHArt=OK" : "BHArt=WAIT");
    }

    public void destroy() {
        synchronized (this) {
            this.generation++;
            this.pendingBundle = null;
            this.pendingGeneration = -1L;
            this.decodeTask = null;
            this.attemptedFallbackLoad = false;
        }
        this.uploadedGeneration = -1L;
        if (RenderSystem.isOnRenderThread()) {
            this.deleteTexturesOnly();
        }
    }

    private void deleteTexturesOnly() {
        if (this.starMapTex != 0) {
            GL11.glDeleteTextures(this.starMapTex);
            this.starMapTex = 0;
        }
        if (this.blackHoleTex != 0) {
            GL11.glDeleteTextures(this.blackHoleTex);
            this.blackHoleTex = 0;
        }
        this.starMapW = 0;
        this.starMapH = 0;
        this.blackHoleW = 0;
        this.blackHoleH = 0;
    }

    @Nullable
    private static byte[] readBytesQuietly(ResourceProvider provider, Identifier id) {
        try {
            Optional<Resource> opt = provider.getResource(id);
            if (opt.isEmpty()) {
                AnnihilationBladeex.LOGGER.warn("[Stellaris UI] Tooltip art resource missing: {}", id);
                return null;
            }
            try (InputStream in = opt.get().open()) {
                return in.readAllBytes();
            }
        } catch (Throwable throwable) {
            AnnihilationBladeex.LOGGER.warn("[Stellaris UI] Failed reading tooltip art resource {}: {}", id, throwable.toString());
            return null;
        }
    }

    @Nullable
    private static DecodedImage decodePngBottomUp(@Nullable byte[] rawBytes, String tag) {
        if (rawBytes == null || rawBytes.length == 0) {
            return null;
        }
        try (NativeImage img = NativeImage.read(new ByteArrayInputStream(rawBytes))) {
            int w = img.getWidth();
            int h = img.getHeight();
            if (w <= 0 || h <= 0) {
                return null;
            }
            byte[] rgba = new byte[w * h * 4];
            int dst = 0;
            // MC 26.1.2 NativeImage#getPixel 返回 ARGB（0xAARRGGBB），需按 R, G, B, A 顺序展开并底行优先重排
            for (int glY = 0; glY < h; glY++) {
                int srcY = h - 1 - glY;
                for (int x = 0; x < w; x++) {
                    int argb = img.getPixel(x, srcY);
                    rgba[dst++] = (byte) ((argb >>> 16) & 0xFF);
                    rgba[dst++] = (byte) ((argb >>> 8) & 0xFF);
                    rgba[dst++] = (byte) (argb & 0xFF);
                    rgba[dst++] = (byte) ((argb >>> 24) & 0xFF);
                }
            }
            return new DecodedImage(w, h, rgba);
        } catch (Throwable throwable) {
            AnnihilationBladeex.LOGGER.error("[Stellaris UI] Failed decoding tooltip art PNG ({}): {}", tag, throwable.toString());
            return null;
        }
    }

    private static int uploadTexture2DWithMipmap(DecodedImage image, float aniso) {
        ByteBuffer buf = BufferUtils.createByteBuffer(image.rgbaBottomUp().length);
        buf.put(image.rgbaBottomUp()).flip();

        int tex = GL11.glGenTextures();
        EngineGlState.bindTexture2D(0, tex);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);
        GL11.glTexImage2D(
                GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
                image.width(), image.height(), 0,
                GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf
        );
        GL30.glGenerateMipmap(GL11.GL_TEXTURE_2D);
        if (aniso > 1.0F) {
            GL11.glTexParameterf(GL11.GL_TEXTURE_2D, EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT, aniso);
        }
        return tex;
    }

    private static float queryMaxAnisotropy() {
        GLCapabilities caps = GL.getCapabilities();
        if (caps.GL_EXT_texture_filter_anisotropic || caps.GL_ARB_texture_filter_anisotropic || caps.OpenGL46) {
            float maxAniso = GL11.glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT);
            if (Float.isFinite(maxAniso) && maxAniso > 1.0F) {
                return Math.min(8.0F, maxAniso);
            }
        }
        return 1.0F;
    }
}
