package qwq.qingyi.annihilationblade.render.client.core;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render.client.pipeline.FxPipeline;
import qwq.qingyi.annihilationblade.render_engine.EngineCameraShake;
import qwq.qingyi.annihilationblade.render_engine.EngineFrameCoordinator;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;

/**
 * 旧版客户端特效实例调度器：持有旧版 {@link FxInstance} 活跃列表与持续句柄。
 * <p>
 * 整帧事件与阶段协调已由 {@link EngineFrameCoordinator} 统一接管，本类仅作为旧版参与者接入。
 */
public final class FxManager {
    private static final int MAX_ACTIVE = 64;
    private static final List<FxInstance> ACTIVE = new ArrayList<>();
    /** tick 遍历期间衍生的新特效暂存队列，避免遍历 ACTIVE 时直接 add 触发 ConcurrentModificationException。 */
    private static final List<FxInstance> PENDING_ADD = new ArrayList<>();
    private static final Int2ObjectOpenHashMap<FxInstance> SUSTAINED = new Int2ObjectOpenHashMap<>();
    private static boolean ticking;
    private static ClientLevel lastLevel;
    private static final FxScreenState SCREEN = new FxScreenState();
    private static float shake;
    private static float fovKick;
    private static boolean registered;

    static {
        ensureRegistered();
    }

    private FxManager() {
    }

    public static void ensureRegistered() {
        if (registered) {
            return;
        }
        registered = true;
        // 触发 FxPipeline 单例初始化，确保 SharedDepthProvider 无论是否有旧特效都已注册到 EnginePipeline
        FxPipeline.INSTANCE.beginFrame();
        EngineCameraShake.addSource(FxManager::contributeShake);
        EngineCameraShake.setLegacyFovKickSupplier(FxManager::fovKick);
        EngineFrameCoordinator.registerLegacyParticipant(new EngineFrameCoordinator.LegacyParticipant() {
            @Override
            public void onClientTick(ClientLevel level, boolean paused) {
                FxManager.onClientTick(level, paused);
            }

            @Override
            public boolean hasRenderableWork(Vec3 cameraPos) {
                return !ACTIVE.isEmpty() && FxPipeline.INSTANCE.active() && hasVisible(cameraPos);
            }

            @Override
            public void beginWorldFrame() {
                FxPipeline.INSTANCE.beginFrame();
            }

            @Override
            public void captureDepthIfNeeded(Vec3 cameraPos, boolean allowWhenLegacyFailed) {
                FxPipeline.INSTANCE.captureDepth(allowWhenLegacyFailed);
            }

            @Override
            public void ensureFallbackDepthIfNeeded(Vec3 cameraPos, boolean allowWhenLegacyFailed) {
                if (!FxPipeline.INSTANCE.isDepthCaptured()) {
                    FxPipeline.INSTANCE.captureDepth(allowWhenLegacyFailed);
                }
            }

            @Override
            public void renderFrame(FxFrame frame) {
                FxManager.renderFrame(frame);
            }

            @Override
            public void endWorldFrame() {
                FxPipeline.INSTANCE.endFrame();
            }

            @Override
            public void onLoggingOut() {
                clear();
                FxPipeline.INSTANCE.release();
            }
        });
    }

    /** 当前是否正处于 3D 世界主场景渲染阶段（委托至 {@link EngineFrameCoordinator}）。 */
    public static boolean isInLevelRender() {
        return EngineFrameCoordinator.isInLevelRender();
    }

    /** 返回本帧最近捕获的世界视图矩阵（委托至 {@link EngineFrameCoordinator}）。 */
    public static Matrix4f capturedView() {
        return EngineFrameCoordinator.capturedView();
    }

    /** 返回本帧最近捕获的世界投影矩阵（委托至 {@link EngineFrameCoordinator}）。 */
    public static Matrix4f capturedProjection() {
        return EngineFrameCoordinator.capturedProjection();
    }

    /** 返回本帧最近捕获的相机世界坐标（委托至 {@link EngineFrameCoordinator}）。 */
    public static Vec3 capturedCameraPos() {
        return EngineFrameCoordinator.capturedCameraPos();
    }

    public static void add(FxInstance instance) {
        if (instance == null) {
            return;
        }
        if (ticking) {
            PENDING_ADD.add(instance);
            return;
        }
        addNow(instance);
    }

    private static void addNow(FxInstance instance) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != lastLevel) {
            lastLevel = level;
            clear();
        }
        while (ACTIVE.size() >= MAX_ACTIVE) {
            int victim = 0;
            for (int i = 0; i < ACTIVE.size(); i++) {
                if (ACTIVE.get(i).handle() < 0) {
                    victim = i;
                    break;
                }
            }
            remove(ACTIVE.remove(victim));
        }
        ACTIVE.add(instance);
        if (instance.handle() >= 0) {
            FxInstance previous = SUSTAINED.put(instance.handle(), instance);
            if (previous != null && previous != instance) {
                ACTIVE.remove(previous);
                previous.onRemoved();
            }
        }
    }

    /** 持续特效：按句柄查找（UPDATE / STOP 使用）。 */
    public static FxInstance sustained(int handle) {
        return SUSTAINED.get(handle);
    }

    private static void remove(FxInstance instance) {
        if (instance.handle() >= 0) {
            SUSTAINED.remove(instance.handle(), instance);
        }
        instance.onRemoved();
    }

    public static void clear() {
        for (FxInstance instance : ACTIVE) {
            instance.onRemoved();
        }
        ACTIVE.clear();
        PENDING_ADD.clear();
        SUSTAINED.clear();
        shake = 0.0F;
        fovKick = 0.0F;
    }

    private static boolean hasVisible(Vec3 cameraPos) {
        for (FxInstance instance : ACTIVE) {
            if (instance.focus().distanceTo(cameraPos) <= instance.cullDistance()) {
                return true;
            }
        }
        return false;
    }

    private static void onClientTick(ClientLevel level, boolean paused) {
        if (level != lastLevel) {
            lastLevel = level;
            if (!ACTIVE.isEmpty()) {
                clear();
            }
        }
        if (level == null || paused || ACTIVE.isEmpty()) {
            return;
        }
        boolean rendererActive = FxPipeline.INSTANCE.active();
        ticking = true;
        try {
            Iterator<FxInstance> iterator = ACTIVE.iterator();
            while (iterator.hasNext()) {
                FxInstance instance = iterator.next();
                try {
                    instance.advance(level, rendererActive);
                } catch (RuntimeException exception) {
                    AnnihilationBladeex.LOGGER.error(
                            "[AnnihilationBlade FX] Effect tick failed, removing {}",
                            instance.getClass().getSimpleName(),
                            exception
                    );
                    iterator.remove();
                    remove(instance);
                    continue;
                }
                if (instance.finished()) {
                    iterator.remove();
                    remove(instance);
                }
            }
        } finally {
            ticking = false;
            if (!PENDING_ADD.isEmpty()) {
                List<FxInstance> spawned = new ArrayList<>(PENDING_ADD);
                PENDING_ADD.clear();
                for (FxInstance child : spawned) {
                    addNow(child);
                }
            }
        }
    }

    private static void renderFrame(FxFrame frame) {
        shake = 0.0F;
        fovKick = 0.0F;
        if (ACTIVE.isEmpty() || !FxPipeline.INSTANCE.active()) {
            return;
        }
        Vec3 cameraPos = frame.camera;
        List<FxInstance> visible = new ArrayList<>();
        SCREEN.reset();
        float strongestShake = 0.0F;
        for (FxInstance instance : ACTIVE) {
            if (instance.isRenderFailed()) {
                continue;
            }
            if (instance.focus().distanceTo(cameraPos) <= instance.cullDistance()) {
                visible.add(instance);
                try {
                    instance.screen(frame, SCREEN);
                    strongestShake = Math.max(strongestShake, instance.shake(frame));
                } catch (RuntimeException ex) {
                    instance.markRenderFailed();
                    AnnihilationBladeex.LOGGER.error(
                            "[AnnihilationBlade FX] Isolated screen/shake failure in {}; keeping pipeline active.",
                            instance.getClass().getSimpleName(),
                            ex
                    );
                }
            }
        }
        shake = strongestShake;
        fovKick = SCREEN.fovKick;
        if (!visible.isEmpty()) {
            FxPipeline.INSTANCE.render(frame, visible, SCREEN);
        }
    }

    /**
     * 本管理器的镜头震动来源（由 {@link EngineCameraShake} 统一乘倍率并截断上限）。
     */
    static void contributeShake(float partialTick, float[] out) {
        float amount = shake * shake;
        if (amount <= 1.0E-4F) {
            return;
        }
        double t = (System.nanoTime() % 100_000_000_000L) / 1.0E9;
        out[0] += (float) (Math.sin(t * 37.0) * 0.6 + Math.sin(t * 61.0) * 0.4) * 2.4F * amount;
        out[1] += (float) (Math.sin(t * 43.0 + 1.3) * 0.6 + Math.sin(t * 71.0) * 0.4) * 2.0F * amount;
        out[2] += (float) Math.sin(t * 29.0 + 0.7) * 2.6F * amount;
    }

    /** 上一帧旧特效管线给出的视野冲击比例。 */
    static float fovKick() {
        return fovKick;
    }
}
