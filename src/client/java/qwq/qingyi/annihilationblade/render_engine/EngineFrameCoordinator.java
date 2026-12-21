package qwq.qingyi.annihilationblade.render_engine;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelTerrainRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.FxCompat;
import qwq.qingyi.annihilationblade.render_engine.world.WorldSliceController;

/**
 * 客户端统一帧阶段协调器（26.1.2 Fabric {@link LevelRenderEvents} FrameGraph 适配版）。
 * <p>
 * 挂载顺序与原版 FrameGraph 一一对齐：
 * <ul>
 *   <li>{@link LevelRenderEvents#END_EXTRACTION}：缓存本帧 {@code ClientLevel} / {@code Camera} / {@code partialTick}；</li>
 *   <li>{@link LevelRenderEvents#START_MAIN}：从 {@link CameraRenderState} 提取 {@code viewRotationMatrix} 与
 *       {@code projectionMatrix}，从 {@code skyRenderState.skyColor} 缓存线性天空色并开启帧会话；</li>
 *   <li>{@link LevelRenderEvents#BEFORE_TRANSLUCENT_TERRAIN}（等价 1.21.1 {@code AFTER_BLOCK_ENTITIES}）：
 *       冲刷实体批次、抢抓不透明共享 R32F 深度并执行前透明星穹钩子；</li>
 *   <li>{@link LevelRenderEvents#END_MAIN}（等价 {@code AFTER_WEATHER} + {@code AFTER_LEVEL}）：
 *       兜底深度捕获并顺序驱动旧特效管线与星穹主帧图管线。</li>
 * </ul>
 */
public final class EngineFrameCoordinator {
    /** 旧版特效管线参与者契约：使协调器无需反向依赖 {@code render.client.*} 具体类。 */
    public interface LegacyParticipant {
        void onClientTick(ClientLevel level, boolean paused);

        boolean hasRenderableWork(Vec3 cameraPos);

        void beginWorldFrame();

        void captureDepthIfNeeded(Vec3 cameraPos, boolean allowWhenLegacyFailed);

        void ensureFallbackDepthIfNeeded(Vec3 cameraPos, boolean allowWhenLegacyFailed);

        void renderFrame(FxFrame frame);

        void endWorldFrame();

        void onLoggingOut();
    }

    private static final Matrix4f VIEW = new Matrix4f();
    private static final Matrix4f PROJECTION = new Matrix4f();
    private static Vec3 lastCameraPos = Vec3.ZERO;
    private static int lastSkyColorRgb = 0x78A7FF;
    private static float lastPartialTick;
    @Nullable private static Camera lastCamera;
    @Nullable private static ClientLevel lastExtractedLevel;
    private static boolean matricesCaptured;
    private static boolean inLevelRender;
    private static boolean eventsRegistered;
    @Nullable
    private static volatile LegacyParticipant legacyParticipant;

    private EngineFrameCoordinator() {
    }

    /** 在客户端初始化阶段注册 Fabric 客户端 Tick、世界渲染 FrameGraph 与断连事件。 */
    public static void register() {
        if (eventsRegistered) {
            return;
        }
        eventsRegistered = true;

        ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
            ClientLevel level = minecraft.level;
            boolean paused = minecraft.isPaused();
            EngineManager.onClientTick(level, paused);
            LegacyParticipant legacy = legacyParticipant;
            if (legacy != null) {
                legacy.onClientTick(level, paused);
            }
        });

        LevelRenderEvents.END_EXTRACTION.register(EngineFrameCoordinator::onEndExtraction);
        LevelRenderEvents.START_MAIN.register(EngineFrameCoordinator::onStartMain);
        LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(EngineFrameCoordinator::onBeforeTranslucentTerrain);
        LevelRenderEvents.END_MAIN.register(EngineFrameCoordinator::onEndMain);

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            LegacyParticipant legacy = legacyParticipant;
            if (legacy != null) {
                legacy.onLoggingOut();
            }
            EngineManager.onLoggingOut();
            lastCamera = null;
            lastExtractedLevel = null;
            matricesCaptured = false;
            inLevelRender = false;
        });
    }

    public static void registerLegacyParticipant(@Nullable LegacyParticipant participant) {
        legacyParticipant = participant;
    }

    /** 当前是否正处于 3D 世界主场景渲染阶段。 */
    public static boolean isInLevelRender() {
        return inLevelRender;
    }

    /** 返回本帧最近捕获的世界视图矩阵（只读引用，调用方切勿原地修改）。 */
    public static Matrix4f capturedView() {
        return VIEW;
    }

    /** 返回本帧最近捕获的世界投影矩阵（只读引用，调用方切勿原地修改）。 */
    public static Matrix4f capturedProjection() {
        return PROJECTION;
    }

    /** 返回本帧最近捕获的相机世界坐标。 */
    public static Vec3 capturedCameraPos() {
        return lastCameraPos;
    }

    /** 返回本帧自 {@code SkyRenderState#skyColor} 捕获的 sRGB 整型天空色（供 {@code WorldCapture} 清空未命中背景）。 */
    public static int capturedSkyColorRgb() {
        return lastSkyColorRgb;
    }

    private static void onEndExtraction(LevelExtractionContext context) {
        lastExtractedLevel = context.level();
        lastCamera = context.camera();
        lastPartialTick = context.deltaTracker().getGameTimeDeltaPartialTick(false);
        LevelRenderState state = context.levelState();
        if (state != null && state.skyRenderState != null) {
            lastSkyColorRgb = state.skyRenderState.skyColor;
        }
    }

    private static void onStartMain(LevelTerrainRenderContext context) {
        if (FxCompat.shadowPass()) {
            return;
        }
        LevelRenderState state = context.levelState();
        if (state == null || state.cameraRenderState == null) {
            return;
        }
        CameraRenderState camState = state.cameraRenderState;
        if (camState.viewRotationMatrix != null) {
            VIEW.set(camState.viewRotationMatrix);
        }
        if (camState.projectionMatrix != null) {
            PROJECTION.set(camState.projectionMatrix);
        }
        if (camState.pos != null) {
            lastCameraPos = camState.pos;
        } else if (lastCamera != null) {
            lastCameraPos = lastCamera.position();
        }
        if (state.skyRenderState != null) {
            lastSkyColorRgb = state.skyRenderState.skyColor;
        }

        matricesCaptured = true;
        inLevelRender = true;
        WorldSliceController.beginWorldFrame();
        EngineHookRegistry.beginDirectBladeWorldFrame();
        EngineManager.prepareWorldSlice(lastCameraPos, lastPartialTick);
        for (RenderModule module : EngineManager.modules()) {
            module.onBeginWorldFrame();
        }
        LegacyParticipant legacy = legacyParticipant;
        if (legacy != null) {
            legacy.beginWorldFrame();
        }
    }

    private static void onBeforeTranslucentTerrain(LevelRenderContext context) {
        if (!matricesCaptured || FxCompat.shadowPass() || FxCompat.shaderPackActive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Camera camera = lastCamera != null ? lastCamera : mc.gameRenderer.getMainCamera();
        Vec3 camPos = camera != null ? camera.position() : lastCameraPos;
        LegacyParticipant legacy = legacyParticipant;
        boolean needStellarisDepth = EngineManager.hasWorkToRender(camPos);
        boolean needLegacyDepth = legacy != null && legacy.hasRenderableWork(camPos);
        if (!needLegacyDepth && !needStellarisDepth) {
            return;
        }

        try {
            if (context.bufferSource() != null) {
                context.bufferSource().endBatch();
            }
            EngineGlBackend.bindTargetWrite(mc.getMainRenderTarget(), false);
            EngineHookRegistry.flushDirectBladeWorld(VIEW, PROJECTION);
        } catch (Throwable ignored) {
        }

        if (legacy != null) {
            legacy.captureDepthIfNeeded(camPos, needStellarisDepth);
        }
        if (needStellarisDepth) {
            ClientLevel level = lastExtractedLevel != null ? lastExtractedLevel : mc.level;
            if (level != null && camera != null) {
                float time = ((level.getGameTime() % 72000L) + lastPartialTick) / 20.0F;
                FxFrame earlyFrame = new FxFrame(
                        level,
                        camPos,
                        lastPartialTick,
                        time,
                        VIEW,
                        PROJECTION,
                        new Vector3f(camera.leftVector()),
                        new Vector3f(camera.upVector()),
                        mc.getMainRenderTarget().width,
                        mc.getMainRenderTarget().height
                );
                EngineManager.renderPreTranslucent(earlyFrame);
            }
        }
    }

    private static void onEndMain(LevelRenderContext context) {
        LegacyParticipant legacy = legacyParticipant;
        try {
            if (!matricesCaptured || FxCompat.shadowPass()) {
                return;
            }
            // 兜底刷新开启光影包或跳过 BEFORE_TRANSLUCENT_TERRAIN 时的 3D 世界直绘刀身
            EngineHookRegistry.flushDirectBladeWorld(VIEW, PROJECTION);
            Minecraft mc = Minecraft.getInstance();
            Camera camera = lastCamera != null ? lastCamera : mc.gameRenderer.getMainCamera();
            if (camera == null) {
                return;
            }
            Vec3 camPos = camera.position();
            boolean needStellaris = EngineManager.hasWorkToRender(camPos);
            boolean needLegacy = legacy != null && legacy.hasRenderableWork(camPos);
            if ((needLegacy || needStellaris) && !FxCompat.shaderPackActive() && legacy != null) {
                legacy.ensureFallbackDepthIfNeeded(camPos, needStellaris);
            }
            renderFrame(camera, lastPartialTick, legacy, needLegacy, needStellaris);
        } finally {
            matricesCaptured = false;
            inLevelRender = false;
            WorldSliceController.endWorldFrame();
            if (legacy != null) {
                legacy.endWorldFrame();
            }
        }
    }

    private static void renderFrame(
            Camera camera,
            float partialTick,
            @Nullable LegacyParticipant legacy,
            boolean runLegacy,
            boolean runStellaris
    ) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = lastExtractedLevel != null ? lastExtractedLevel : minecraft.level;
        if (level == null) {
            return;
        }
        if (!runLegacy && !runStellaris) {
            EngineManager.markIdleFrame();
            EnginePipeline.INSTANCE.tickWarmupIfIdle();
            return;
        }

        Vec3 cameraPos = camera.position();
        float time = ((level.getGameTime() % 72000L) + partialTick) / 20.0F;
        FxFrame frame = new FxFrame(
                level,
                cameraPos,
                partialTick,
                time,
                VIEW,
                PROJECTION,
                new Vector3f(camera.leftVector()),
                new Vector3f(camera.upVector()),
                minecraft.getMainRenderTarget().width,
                minecraft.getMainRenderTarget().height
        );

        if (runLegacy && legacy != null) {
            legacy.renderFrame(frame);
        }
        if (runStellaris) {
            EngineManager.renderFrame(frame);
        } else {
            EngineManager.markIdleFrame();
        }
    }
}
