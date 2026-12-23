package qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Locale;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import mods.flammpfeil.slashblade.client.renderer.special.state.BladeItemRenderState;
import mods.flammpfeil.slashblade.event.client.RenderOverrideEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusConfigSnapshot;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusRenderModule;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
import qwq.qingyi.annihilationblade.client.render.BladeItemRenderStateAccess;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.render_engine.EngineFrameCoordinator;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;
import qwq.qingyi.annihilationblade.render_engine.HandPostPass;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.FxCompat;
import qwq.qingyi.annihilationblade.render_engine.gl.HandCompat;
import qwq.qingyi.annihilationblade.render_engine.gl.SlashBladeRenderCompat;

/**
 * 湮灭之刃刀体外观 {@link RenderOverrideEvent} 监听器（MC 26.1.2 SlashBlade-Refabricated 适配版）。
 * <p>
 * <ul>
 *   <li>通过 {@link BladeItemRenderStateAccess} 精准识别湮灭之刃（{@code KIND_TERMINUS}）并携带稳定栈哈希；</li>
 *   <li>GUI 物品槽直通原版清晰 2D 图标提交（由 {@code TerminusGuiHaloRenderer} 走引擎 GUI Track B 叠加 45° 圣物菱形光环）；</li>
 *   <li>第一人称与 3D 世界阶段取消原版平坦管线提交，统一入队 {@link TerminusBladeDirectQueue} 执行三态相变冷靛星渊 /
 *       4 子件立体护手 / 蓝图 CAD 着色器直绘，同步捕捉 {@code annihilation_blade.obj} 实测刀尖 {@code (-291.7,-5.0,0.0)} 与刀根
 *       {@code (-42.5,2.0,0.0)} 推送至空间玻璃撕裂刀光管理器，并按光影状态自动切换 {@link HandPostPass} 真 HDR Bloom 或极克制冷锐刃边壳。</li>
 * </ul>
 */
public final class TerminusBladeRenderer {
    /** 实时刀尖/刀根采样回调接口（由虚空居合刀光管理器注册，零循环依赖）。 */
    @FunctionalInterface
    public interface BladeEdgeSink {
        void accept(int stackKey, Vec3 tipWorld, Vec3 baseWorld, Vec3 momentumPos, boolean isFirstPerson);
    }

    private static final ThreadLocal<Boolean> REENTRY_GUARD = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final Matrix4f VIEW_MODEL_SCRATCH = new Matrix4f();
    private static final Matrix4f INV_VIEW_SCRATCH = new Matrix4f();
    private static final Vector4f TIP_SCRATCH = new Vector4f();
    private static final Vector4f BASE_SCRATCH = new Vector4f();

    @Nullable
    private static volatile BladeEdgeSink edgeSink;
    private static boolean registered;

    private TerminusBladeRenderer() {
    }

    public static void setBladeEdgeSink(@Nullable BladeEdgeSink sink) {
        edgeSink = sink;
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        EngineHookRegistry.registerDirectBladeFlush(TerminusBladeDirectQueue.INSTANCE);
        RenderOverrideEvent.CALLBACK.register(TerminusBladeRenderer::onRenderOverride);
    }

    private static void onRenderOverride(RenderOverrideEvent event) {
        if (REENTRY_GUARD.get() || event == null || event.isCanceled()) {
            return;
        }
        BladeItemRenderState renderState = event.getRenderState();
        if (!(renderState instanceof BladeItemRenderStateAccess access)
                || access.abex$getBladeKind() != BladeItemRenderStateAccess.KIND_TERMINUS) {
            return;
        }
        if (!EngineConfigSnapshot.current().rendererEnabled()
                || !TerminusConfigSnapshot.current().bladeParallaxEnabled()
                || !EngineGlBackend.isOpenGlActive()
                || !TerminusShaders.bladeReady()) {
            return;
        }
        if (FxCompat.shadowPass()) {
            return;
        }

        String target = event.getTarget();
        if (target == null || target.isEmpty()) {
            return;
        }
        String lower = target.toLowerCase(Locale.ROOT);
        WavefrontObject model = event.getModel();
        Identifier texture = event.getTexture();
        if (model == null || texture == null) {
            return;
        }

        boolean isFirstPerson = HandCompat.inFirstPersonHandRender || HandCompat.renderingLateHand;
        boolean isWorld = !isFirstPerson && EngineFrameCoordinator.isInLevelRender();
        if (!isFirstPerson && !isWorld) {
            // GUI 物品槽直通原版 16x16 高清晰图标提交，由 TerminusGuiHaloRenderer 叠加圣物菱形光环
            return;
        }

        TerminusBladeRenderTypes.BladeVariant variant = resolveVariant(lower, isFirstPerson);
        if (variant == null) {
            return;
        }

        REENTRY_GUARD.set(true);
        try {
            PoseStack poseStack = event.getPoseStack();
            Matrix4f currentPose = poseStack.last().pose();
            VIEW_MODEL_SCRATCH.set(RenderSystem.getModelViewStack()).mul(currentPose);
            float momentum = TerminusPhaseState.swingMomentum();

            // 1. 取消原版平坦管线绘制，排入湮灭之刃原生着色器直绘队列
            event.setCanceled(true);
            if (isFirstPerson) {
                TerminusBladeDirectQueue.INSTANCE.enqueueFirstPerson(
                        VIEW_MODEL_SCRATCH,
                        HandCompat.currentHandProjection,
                        model,
                        target,
                        texture,
                        variant,
                        momentum
                );
            } else {
                TerminusBladeDirectQueue.INSTANCE.enqueueWorld(
                        VIEW_MODEL_SCRATCH,
                        model,
                        target,
                        texture,
                        variant,
                        momentum
                );
            }

            // 2. 实时捕捉 3D 刀身精确刀尖/刀根世界坐标喂给三阶段空间玻璃撕裂刀光管理器
            boolean isBladeBody = "blade".equals(lower) || "blade_damaged".equals(lower);
            boolean isLuminous = "blade_luminous".equals(lower);
            boolean isSheath = "sheath".equals(lower);
            boolean isItem = lower.startsWith("item_");
            if (isBladeBody) {
                int stackKey = resolveStableStackKey(access, renderState, isFirstPerson);
                captureBladeTipForTrail(stackKey, VIEW_MODEL_SCRATCH, isFirstPerson);
            }

            // 3. 第一人称独立真 HDR Bloom 队列 / 光影退让锐边壳 与 3D 世界 HDR 队列分流
            if (isFirstPerson) {
                boolean allowHandBloom = HandPostPass.INSTANCE.isCapturing()
                        && TerminusBladeRenderTypes.effectiveHandBloomEnabled();
                if (allowHandBloom) {
                    boolean skipLuminous = isLuminous
                            && TerminusBladeRenderTypes.effectiveGuardMode() == ModConfig.FirstPersonGuardRingMode.HIDDEN;
                    if ((isBladeBody || isLuminous || isSheath) && !skipLuminous) {
                        // HandPostPass#enqueueHandMesh 内部会乘以 RenderSystem.getModelViewStack()，传入 currentPose 即可
                        HandPostPass.INSTANCE.enqueueHandMesh(
                                TerminusRenderModule.HAND_RENDERER_KEY,
                                currentPose,
                                HandCompat.currentHandProjection,
                                model,
                                target,
                                texture,
                                variant.shaderMode,
                                momentum
                        );
                    }
                } else if (isBladeBody && TerminusShaders.bladeShellReady()) {
                    TerminusBladeDirectQueue.INSTANCE.enqueueFirstPersonFallbackShell(
                            VIEW_MODEL_SCRATCH,
                            HandCompat.currentHandProjection,
                            model,
                            target,
                            texture,
                            0.92F,
                            momentum
                    );
                }
            } else if (isBladeBody || isLuminous || isSheath || isItem) {
                boolean includeShell = isBladeBody && TerminusShaders.bladeShellReady();
                TerminusBladeRenderQueue.enqueue(
                        VIEW_MODEL_SCRATCH,
                        model,
                        target,
                        texture,
                        variant.shaderMode,
                        momentum,
                        includeShell,
                        0.88F
                );
            }
        } finally {
            REENTRY_GUARD.set(false);
            SlashBladeRenderCompat.resetBladeStaticState();
        }
    }

    @Nullable
    private static TerminusBladeRenderTypes.BladeVariant resolveVariant(String lowerTarget, boolean isFirstPerson) {
        if ("blade".equals(lowerTarget) || "blade_damaged".equals(lowerTarget)
                || "blade_fragment".equals(lowerTarget) || "handle".equals(lowerTarget)) {
            return isFirstPerson
                    ? TerminusBladeRenderTypes.BladeVariant.FIRST_PERSON_BLADE
                    : TerminusBladeRenderTypes.BladeVariant.WORLD_BLADE;
        }
        if ("blade_luminous".equals(lowerTarget)) {
            return isFirstPerson
                    ? TerminusBladeRenderTypes.BladeVariant.FIRST_PERSON_LUMINOUS
                    : TerminusBladeRenderTypes.BladeVariant.WORLD_LUMINOUS;
        }
        if ("sheath".equals(lowerTarget)) {
            return isFirstPerson
                    ? TerminusBladeRenderTypes.BladeVariant.FIRST_PERSON_SHEATH
                    : TerminusBladeRenderTypes.BladeVariant.WORLD_SHEATH;
        }
        if (lowerTarget.startsWith("item_")) {
            return TerminusBladeRenderTypes.BladeVariant.WORLD_ITEM;
        }
        return null;
    }

    private static int resolveStableStackKey(
            BladeItemRenderStateAccess access, BladeItemRenderState renderState, boolean isFirstPerson
    ) {
        if (isFirstPerson) {
            return 0x3C3C0001;
        }
        int stackHash = access.abex$getStackIdentityHash();
        if (stackHash == 0) {
            stackHash = System.identityHashCode(renderState);
        }
        return stackHash | 0x40000000;
    }

    private static void captureBladeTipForTrail(int stackKey, Matrix4f poseInView, boolean isFirstPerson) {
        BladeEdgeSink sink = edgeSink;
        if (sink == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) {
            return;
        }
        // 实测 annihilation_blade.obj 刀尖 (-291.7, -5.0, 0.0) 与刀根 (-42.5, 2.0, 0.0)
        TIP_SCRATCH.set(-291.7F, -5.0F, 0.0F, 1.0F).mul(poseInView);
        BASE_SCRATCH.set(-42.5F, 2.0F, 0.0F, 1.0F).mul(poseInView);

        if (isFirstPerson) {
            Matrix4f worldProj = EngineFrameCoordinator.capturedProjection();
            float worldTanHalf = (Math.abs(worldProj.m11()) > 0.1F) ? (1.0F / Math.abs(worldProj.m11())) : 0.7002F;
            Matrix4f handProj = HandCompat.currentHandProjection;
            float handTanHalf = (Math.abs(handProj.m11()) > 0.1F) ? (1.0F / Math.abs(handProj.m11())) : 0.7002F;
            float fovRatio = Math.max(0.65F, Math.min(1.65F, worldTanHalf / handTanHalf));

            TIP_SCRATCH.x *= 1.60F * fovRatio;
            TIP_SCRATCH.y *= 1.60F * fovRatio;
            TIP_SCRATCH.z = TIP_SCRATCH.z * 1.66F - 0.60F;
            BASE_SCRATCH.x *= 1.50F * fovRatio;
            BASE_SCRATCH.y *= 1.50F * fovRatio;
            BASE_SCRATCH.z = BASE_SCRATCH.z * 1.54F - 0.48F;
        }

        Vec3 tipViewLocal = new Vec3(TIP_SCRATCH.x, TIP_SCRATCH.y, TIP_SCRATCH.z);
        Matrix4f capturedView = EngineFrameCoordinator.capturedView();
        if (Math.abs(capturedView.determinant()) < 1.0E-5F) {
            return;
        }
        capturedView.invert(INV_VIEW_SCRATCH);
        TIP_SCRATCH.mul(INV_VIEW_SCRATCH);
        BASE_SCRATCH.mul(INV_VIEW_SCRATCH);

        Vec3 camPos = EngineFrameCoordinator.capturedCameraPos();
        Vec3 tipWorld = new Vec3(camPos.x + TIP_SCRATCH.x, camPos.y + TIP_SCRATCH.y, camPos.z + TIP_SCRATCH.z);
        Vec3 baseWorld = new Vec3(camPos.x + BASE_SCRATCH.x, camPos.y + BASE_SCRATCH.y, camPos.z + BASE_SCRATCH.z);
        Vec3 momentumPos = isFirstPerson ? tipViewLocal : tipWorld.subtract(baseWorld);
        sink.accept(stackKey, tipWorld, baseWorld, momentumPos, isFirstPerson);
    }
}
