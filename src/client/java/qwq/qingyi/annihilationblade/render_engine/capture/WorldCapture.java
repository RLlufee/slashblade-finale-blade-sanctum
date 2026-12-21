package qwq.qingyi.annihilationblade.render_engine.capture;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.nio.ByteBuffer;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.EngineFrameCoordinator;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineQuality;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.gl.RenderFence;

/**
 * 星穹引擎自适应世界捕获系统（26.1.2 Track 2 {@link WorldMeshCache} + Track 3 Fallback-SSR 统一适配版）。
 * <p>
 * 将黑洞周遭 360° 真实世界地形与附近实体渲染至 3×2 {@code RGBA16F} 立方体图集（配共享 D24 深度 RBO）：
 * <ul>
 *   <li>MC 26.1.2 原版区块与 Sodium 0.9.1 均采用 Blaze3D 私有 GPU 区块池，本类统一走 Track 2（16³ 增量网格缓存 +
 *       {@link EntityCaptureBatch} 动态实体分桶）；</li>
 *   <li>光照图直接经 {@code EngineGlBackend.glTextureId(mc.gameRenderer.levelLightmap())} 提取，天空背景色取自
 *       {@link EngineFrameCoordinator#capturedSkyColorRgb()}；</li>
 *   <li>半透明阶段严格遵守距离保护铁律：{@code glBlendFuncSeparate(SRC_ALPHA, ONE_MINUS_SRC_ALPHA, ZERO, ONE)}。</li>
 * </ul>
 */
public final class WorldCapture {
    public static final WorldCapture INSTANCE = new WorldCapture();
    public static final float FAR_DISTANCE = 60000.0F;
    private static final int IDLE_RELEASE_TICKS = 200;

    public enum Track {
        VANILLA_VBO("Vanilla-VBO"),
        MESH_CACHE("MeshCache-16^3"),
        FALLBACK_SSR("Fallback-SSR");

        public final String label;

        Track(String label) {
            this.label = label;
        }
    }

    public record Request(Vec3 center, float captureRadius, boolean allowEntities, boolean ambientMirror) {
        public Request(Vec3 center, float captureRadius, boolean allowEntities) {
            this(center, captureRadius, allowEntities, false);
        }

        public static Request ambientMirror(Vec3 center, float captureRadius) {
            return new Request(center, captureRadius, false, true);
        }
    }

    private static final Vector3f[] FACE_FWD = new Vector3f[]{
            new Vector3f(1.0F, 0.0F, 0.0F),
            new Vector3f(-1.0F, 0.0F, 0.0F),
            new Vector3f(0.0F, 1.0F, 0.0F),
            new Vector3f(0.0F, -1.0F, 0.0F),
            new Vector3f(0.0F, 0.0F, 1.0F),
            new Vector3f(0.0F, 0.0F, -1.0F)
    };
    private static final Vector3f[] FACE_RIGHT = new Vector3f[]{
            new Vector3f(0.0F, 0.0F, 1.0F),
            new Vector3f(0.0F, 0.0F, -1.0F),
            new Vector3f(1.0F, 0.0F, 0.0F),
            new Vector3f(1.0F, 0.0F, 0.0F),
            new Vector3f(-1.0F, 0.0F, 0.0F),
            new Vector3f(1.0F, 0.0F, 0.0F)
    };
    private static final Vector3f[] FACE_UP = new Vector3f[]{
            new Vector3f(0.0F, 1.0F, 0.0F),
            new Vector3f(0.0F, 1.0F, 0.0F),
            new Vector3f(0.0F, 0.0F, 1.0F),
            new Vector3f(0.0F, 0.0F, -1.0F),
            new Vector3f(0.0F, 1.0F, 0.0F),
            new Vector3f(0.0F, 1.0F, 0.0F)
    };
    private static final int[] TILE_COL = new int[]{0, 1, 2, 0, 1, 2};
    private static final int[] TILE_ROW = new int[]{0, 0, 0, 1, 1, 1};
    private static final Matrix4f[] FACE_VIEWS = new Matrix4f[6];

    static {
        for (int i = 0; i < 6; i++) {
            FACE_VIEWS[i] = new Matrix4f().setLookAt(
                    0.0F, 0.0F, 0.0F,
                    FACE_FWD[i].x, FACE_FWD[i].y, FACE_FWD[i].z,
                    FACE_UP[i].x, FACE_UP[i].y, FACE_UP[i].z
            );
        }
    }

    private final WorldMeshCache meshCache = new WorldMeshCache();
    private final EntityCaptureBatch entityBatch = new EntityCaptureBatch();
    private final Matrix4f faceProj = new Matrix4f();
    private final float[] clearColor = new float[]{0.02F, 0.04F, 0.09F, FAR_DISTANCE};

    private int fbo;
    private int atlasTex;
    private int depthRbo;
    private int faceSize;

    private Track activeTrack = Track.FALLBACK_SSR;
    private boolean degraded;

    private Vec3 captureCenter = Vec3.ZERO;
    private float captureRadius = 80.0F;
    private boolean lastRequestAmbientMirror;
    private int doneMask;
    private int nextFaceCursor;
    private int facesUpdatedThisFrame;
    private int idleTicks;
    private boolean validThisFrame;
    private int frameCounter;
    private final int[] lastUpdatedFrame = new int[6];

    private WorldCapture() {
    }

    public void tickIdle() {
        if (this.fbo == 0 && this.meshCache.bakedSectionCount() == 0) {
            return;
        }
        if (!this.validThisFrame) {
            this.idleTicks++;
            if (this.idleTicks >= IDLE_RELEASE_TICKS) {
                this.destroy();
            }
        } else {
            this.idleTicks = 0;
        }
        this.validThisFrame = false;
    }

    public void keepAlive() {
        this.idleTicks = 0;
        if (this.atlasTex != 0 && this.doneMask != 0) {
            this.validThisFrame = true;
        }
    }

    /** 更新本帧 3×2 世界捕获图集（Track 2 MeshCache + EntityCaptureBatch）。 */
    public boolean update(FxFrame frame, Request request, EngineQuality.Spec spec) {
        this.facesUpdatedThisFrame = 0;
        this.validThisFrame = false;

        EngineConfigSnapshot snap = EngineConfigSnapshot.current();
        if (request == null || this.degraded || !EngineGlBackend.isOpenGlActive()
                || !snap.worldCaptureEnabled() || spec.captureFaceSize() <= 0 || EngineShaders.capture == null) {
            this.activeTrack = Track.FALLBACK_SSR;
            return false;
        }

        this.frameCounter++;
        boolean ambient = request.ambientMirror();
        int targetFace = ambient ? Math.min(spec.captureFaceSize(), 256) : spec.captureFaceSize();
        float maxAllowedRad = ambient ? Math.min(48.0F, (float) spec.captureRadius()) : (float) spec.captureRadius();
        float targetRadius = Math.min(Math.max(20.0F, request.captureRadius()), maxAllowedRad);
        Vec3 reqCenter = request.center();

        this.activeTrack = Track.MESH_CACHE;

        try (RenderFence ignoredFence = RenderFence.enterWithProjection("world_capture")) {
            boolean resized = this.ensureAtlas(targetFace);
            boolean modeSwitched = (ambient != this.lastRequestAmbientMirror);
            this.lastRequestAmbientMirror = ambient;
            double movedSq = reqCenter.distanceToSqr(this.captureCenter);
            if (resized || this.doneMask == 0 || modeSwitched || (!ambient && movedSq > 4.0) || (ambient && movedSq > 144.0)) {
                this.captureCenter = reqCenter;
                this.doneMask = 0;
                Arrays.fill(this.lastUpdatedFrame, 0);
            } else if (ambient && movedSq > 2.25) {
                this.captureCenter = reqCenter;
            }
            this.captureRadius = targetRadius;

            boolean newlyBaked = this.meshCache.update(frame.level, this.captureCenter, this.captureRadius);

            int facesToRender = (this.doneMask != 0x3F) ? 6 : (ambient ? 1 : Math.max(1, spec.captureFacesPerFrame()));
            if (!ambient && newlyBaked && facesToRender < 2) {
                facesToRender = 2;
            }

            // 从本帧 SkyRenderState.skyColor 解码线性天空底色（Alpha 始终严格为 60000.0）
            int skyRgb = EngineFrameCoordinator.capturedSkyColorRgb();
            this.clearColor[0] = srgbToLinear(((skyRgb >>> 16) & 0xFF) / 255.0F);
            this.clearColor[1] = srgbToLinear(((skyRgb >>> 8) & 0xFF) / 255.0F);
            this.clearColor[2] = srgbToLinear((skyRgb & 0xFF) / 255.0F);
            this.clearColor[3] = FAR_DISTANCE;

            Minecraft mc = Minecraft.getInstance();
            int blockAtlasId = EngineGlBackend.glTextureId(TextureAtlas.LOCATION_BLOCKS);
            int lightTexId = EngineGlBackend.glTextureId(mc.gameRenderer.levelLightmap());
            if (blockAtlasId <= 0 || lightTexId <= 0) {
                this.activeTrack = Track.FALLBACK_SSR;
                return false;
            }

            try {
                boolean hasEntities = false;
                if (request.allowEntities() && spec.captureEntities()) {
                    hasEntities = this.entityBatch.captureNearby(frame.level, this.captureCenter, frame.partialTick);
                }

                this.faceProj.setPerspective((float) (Math.PI * 0.5), 1.0F, 0.25F, Math.max(64.0F, this.captureRadius + 32.0F));

                EngineGlState.bindFramebuffer(GL30.GL_FRAMEBUFFER, this.fbo);
                GlGuard.syncBlendCache();

                int facesMask = this.pickFacesToUpdate(frame, facesToRender);
                for (int f = 0; f < 6; f++) {
                    if ((facesMask & (1 << f)) == 0) {
                        continue;
                    }
                    this.renderSingleFace(f, blockAtlasId, lightTexId, hasEntities);
                    this.doneMask |= (1 << f);
                    this.lastUpdatedFrame[f] = this.frameCounter;
                    this.facesUpdatedThisFrame++;
                }
            } finally {
                GL11.glDisable(GL11.GL_SCISSOR_TEST);
            }

            this.validThisFrame = this.atlasTex != 0 && this.doneMask != 0;
            this.idleTicks = 0;
            return this.validThisFrame;
        } catch (Throwable throwable) {
            this.degraded = true;
            this.activeTrack = Track.FALLBACK_SSR;
            this.validThisFrame = false;
            AnnihilationBladeex.LOGGER.error(
                    "[Stellaris WorldCapture] World capture degraded safely to Track 3 (Fallback-SSR) until reload.",
                    throwable
            );
            return false;
        }
    }

    private int pickFacesToUpdate(FxFrame frame, int count) {
        if (this.doneMask != 0x3F && count >= 6) {
            return 0x3F;
        }
        int mask = 0;
        int picked = 0;
        for (int f = 0; f < 6 && picked < count; f++) {
            if ((this.doneMask & (1 << f)) == 0) {
                mask |= (1 << f);
                picked++;
            }
        }
        if (picked < count) {
            Vector3f viewDir = frame != null ? frame.rel(this.captureCenter) : new Vector3f(0.0F, 0.0F, 1.0F);
            float lenSq = viewDir.lengthSquared();
            if (lenSq > 1.0E-4F) {
                viewDir.mul(1.0F / (float) Math.sqrt(lenSq));
            } else {
                viewDir.set(0.0F, 0.0F, 1.0F);
            }
            int scanStart = Math.floorMod(this.nextFaceCursor, 6);
            while (picked < count) {
                int bestFace = -1;
                float bestScore = -1.0E9F;
                for (int k = 0; k < 6; k++) {
                    int face = (scanStart + k) % 6;
                    if ((mask & (1 << face)) != 0) {
                        continue;
                    }
                    int age = Math.max(0, this.frameCounter - this.lastUpdatedFrame[face]);
                    float alignBias = Math.max(0.0F, FACE_FWD[face].dot(viewDir)) * 2.5F;
                    float score = age + alignBias;
                    if (score > bestScore) {
                        bestScore = score;
                        bestFace = face;
                    }
                }
                if (bestFace < 0) {
                    break;
                }
                mask |= (1 << bestFace);
                this.nextFaceCursor = (bestFace + 1) % 6;
                scanStart = this.nextFaceCursor;
                picked++;
            }
        }
        return mask;
    }

    private void renderSingleFace(int faceIdx, int blockAtlasId, int lightTexId, boolean hasEntities) {
        EngineShaderProgram shader = EngineShaders.capture;
        if (shader == null) {
            return;
        }
        int tileX = TILE_COL[faceIdx] * this.faceSize;
        int tileY = TILE_ROW[faceIdx] * this.faceSize;

        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(tileX, tileY, this.faceSize, this.faceSize);
        EngineGlState.viewport(tileX, tileY, this.faceSize, this.faceSize);

        GL11.glDepthMask(true);
        GL30.glClearBufferfv(GL11.GL_COLOR, 0, this.clearColor);
        GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);

        Matrix4f viewMat = FACE_VIEWS[faceIdx];
        Vector3f fwd = FACE_FWD[faceIdx];
        Vector3f right = FACE_RIGHT[faceIdx];
        Vector3f up = FACE_UP[faceIdx];

        // 1. 不透明阶段
        EngineGlState.enableDepthTest();
        EngineGlState.depthMask(true);
        EngineGlState.depthFunc(GL11.GL_LEQUAL);
        EngineGlState.enableCull();
        EngineGlState.disableBlend();

        shader.setSampler("Sampler0", blockAtlasId);
        shader.setSampler("Sampler1", lightTexId);
        if (shader.MODEL_VIEW_MATRIX != null) {
            shader.MODEL_VIEW_MATRIX.set(viewMat);
        }
        if (shader.PROJECTION_MATRIX != null) {
            shader.PROJECTION_MATRIX.set(this.faceProj);
        }

        shader.safeGetUniform("CaptureParams").set(0.10F, 0.0F, 1.0F, 0.0F);
        shader.apply();
        try {
            this.meshCache.renderFace(shader, this.captureCenter, this.captureRadius, fwd, right, up, false);
        } finally {
            shader.clear();
            EngineVertexBuffer.unbind();
        }

        // 1b. 动态实体
        if (hasEntities) {
            this.entityBatch.drawToCurrentFace(shader, lightTexId, viewMat, this.faceProj);
        }

        // 2. 半透明阶段（距离保护铁律：仅混合 RGB，保留 Alpha 线性命中距离）
        EngineGlState.enableDepthTest();
        EngineGlState.depthMask(false);
        EngineGlState.disableCull();
        EngineGlState.enableBlend();
        EngineGlState.blendEquation(GL14.GL_FUNC_ADD);
        EngineGlState.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);

        shader.setSampler("Sampler0", blockAtlasId);
        shader.setSampler("Sampler1", lightTexId);
        if (shader.MODEL_VIEW_MATRIX != null) {
            shader.MODEL_VIEW_MATRIX.set(viewMat);
        }
        if (shader.PROJECTION_MATRIX != null) {
            shader.PROJECTION_MATRIX.set(this.faceProj);
        }

        shader.safeGetUniform("CaptureParams").set(0.004F, 1.0F, 1.0F, 0.0F);
        shader.apply();
        try {
            this.meshCache.renderFace(shader, this.captureCenter, this.captureRadius, fwd, right, up, true);
        } finally {
            shader.clear();
            EngineVertexBuffer.unbind();
        }

        EngineGlState.depthMask(true);
        EngineGlState.disableBlend();
        EngineGlState.enableCull();
    }

    private boolean ensureAtlas(int targetFaceSize) {
        targetFaceSize = Math.max(128, Math.min(512, targetFaceSize));
        if (this.fbo != 0 && this.atlasTex != 0 && this.faceSize == targetFaceSize) {
            return false;
        }
        RenderSystem.assertOnRenderThread();
        this.destroyAtlasOnly();

        int atlasW = targetFaceSize * 3;
        int atlasH = targetFaceSize * 2;
        int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int prevDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int prevRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int prevRbo = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
        int prevPbo = GlGuard.unbindPixelUnpackBuffer();

        try {
            int tex = GlStateManager._genTexture();
            GlStateManager._bindTexture(tex);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, atlasW, atlasH, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (ByteBuffer) null);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL14.GL_TEXTURE_COMPARE_MODE, GL11.GL_NONE);

            int rbo = GL30.glGenRenderbuffers();
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, rbo);
            GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL14.GL_DEPTH_COMPONENT24, atlasW, atlasH);

            int newFbo = GlStateManager.glGenFramebuffers();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, newFbo);
            GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, tex, 0);
            GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, rbo);

            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                throw new IllegalStateException("Incomplete WorldCapture FBO: 0x" + Integer.toHexString(status));
            }
            GL30.glClearBufferfv(GL11.GL_COLOR, 0, this.clearColor);
            GL11.glClear(GL11.GL_DEPTH_BUFFER_BIT);

            this.atlasTex = tex;
            this.depthRbo = rbo;
            this.fbo = newFbo;
            this.faceSize = targetFaceSize;
            return true;
        } catch (Throwable throwable) {
            this.destroyAtlasOnly();
            throw throwable;
        } finally {
            GlGuard.restorePixelUnpackBuffer(prevPbo);
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, prevRbo);
            GlStateManager._bindTexture(prevTex);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDraw);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prevRead);
        }
    }

    private static float srgbToLinear(float c) {
        c = Math.max(0.0F, Math.min(1.0F, c));
        return c <= 0.04045F ? c / 12.92F : (float) Math.pow((c + 0.055) / 1.055, 2.4);
    }

    public void resetDiagnostics() {
        this.degraded = false;
        this.doneMask = 0;
        Arrays.fill(this.lastUpdatedFrame, 0);
    }

    public boolean ready() { return this.validThisFrame && this.atlasTex != 0 && this.doneMask != 0; }
    public int atlasTexture() { return this.atlasTex; }
    public int faceSize() { return this.faceSize; }
    public Vec3 captureCenter() { return this.captureCenter; }
    public float captureRadius() { return this.captureRadius; }
    public Track activeTrack() { return this.activeTrack; }
    public int facesUpdatedThisFrame() { return this.facesUpdatedThisFrame; }
    public int completedFaceCount() { return Integer.bitCount(this.doneMask & 0x3F); }
    public WorldMeshCache meshCache() { return this.meshCache; }
    public EntityCaptureBatch entityBatch() { return this.entityBatch; }

    private void destroyAtlasOnly() {
        if (this.fbo != 0) {
            GL30.glDeleteFramebuffers(this.fbo);
            this.fbo = 0;
        }
        if (this.atlasTex != 0) {
            GlStateManager._deleteTexture(this.atlasTex);
            this.atlasTex = 0;
        }
        if (this.depthRbo != 0) {
            GL30.glDeleteRenderbuffers(this.depthRbo);
            this.depthRbo = 0;
        }
        this.faceSize = 0;
        this.doneMask = 0;
        Arrays.fill(this.lastUpdatedFrame, 0);
    }

    public void destroy() {
        if (RenderSystem.isOnRenderThread()) {
            this.destroyAtlasOnly();
            this.meshCache.clear();
            this.entityBatch.destroy();
        }
        this.validThisFrame = false;
        this.facesUpdatedThisFrame = 0;
        this.idleTicks = 0;
    }
}
