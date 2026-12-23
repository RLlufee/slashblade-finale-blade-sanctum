package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Locale;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import mods.flammpfeil.slashblade.client.renderer.special.state.BladeItemRenderState;
import mods.flammpfeil.slashblade.event.client.RenderOverrideEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.StellarisSlashTrailManager;
import qwq.qingyi.annihilationblade.client.render.BladeItemRenderStateAccess;
import qwq.qingyi.annihilationblade.config.ModConfig;
import qwq.qingyi.annihilationblade.render_engine.EngineFrameCoordinator;
import qwq.qingyi.annihilationblade.render_engine.EngineHookRegistry;
import qwq.qingyi.annihilationblade.render_engine.HandPostPass;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.FxCompat;
import qwq.qingyi.annihilationblade.render_engine.gl.HandCompat;

/**
 * 无尽星空刀体渲染 {@link RenderOverrideEvent} 监听器（MC 26.1.2 SlashBlade-Refabricated 适配版）。
 * <p>
 * <ul>
 *   <li>通过 {@link BladeItemRenderStateAccess} 精准识别无尽星空（{@code KIND_STELLARIS}）并携带原始栈身份哈希；</li>
 *   <li>GUI 物品槽直通原版清晰 2D 图标提交（由 {@link StellarisGuiHaloRenderer} 走引擎 GUI Track B 叠加圣物光环）；</li>
 *   <li>第一人称与 3D 世界实体阶段取消原版平坦管线提交，统一入队 {@link StellarisBladeDirectQueue}
 *       执行 6~8 层 64³ Noise3D 体积星云封腔 + 四分频护手环直绘，并同步推送 {@link HandPostPass} /
 *       {@link StellarisBladeRenderQueue}（真 HDR Bloom）与 {@link StellarisSlashTrailManager}（三阶段星海刀光）。</li>
 * </ul>
 */
public final class StellarisBladeRenderer {
    private static final ThreadLocal<Boolean> REENTRY_GUARD = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final Matrix4f VIEW_MODEL_SCRATCH = new Matrix4f();
    private static final Matrix4f INV_VIEW_SCRATCH = new Matrix4f();
    private static final Vector4f TIP_SCRATCH = new Vector4f();
    private static final Vector4f BASE_SCRATCH = new Vector4f();
    private static boolean registered;

    private StellarisBladeRenderer() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        EngineHookRegistry.registerDirectBladeFlush(StellarisBladeDirectQueue.INSTANCE);
        RenderOverrideEvent.CALLBACK.register(StellarisBladeRenderer::onRenderOverride);
    }

    private static void onRenderOverride(RenderOverrideEvent event) {
        if (REENTRY_GUARD.get() || event == null || event.isCanceled()) {
            return;
        }
        BladeItemRenderState renderState = event.getRenderState();
        if (!(renderState instanceof BladeItemRenderStateAccess access)
                || access.abex$getBladeKind() != BladeItemRenderStateAccess.KIND_STELLARIS) {
            return;
        }
        EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
        if (!cfg.bladeCosmicParallax() || !EngineGlBackend.isOpenGlActive() || !EngineShaders.bladeCosmicReady()) {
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
            // GUI 槽位直通原版 16x16 高清晰图标提交，由 StellarisGuiHaloRenderer 叠加前后层圣物星环
            return;
        }

        StellarisBladeRenderTypes.BladeVariant variant = resolveVariant(lower, isFirstPerson);
        if (variant == null) {
            return;
        }

        REENTRY_GUARD.set(true);
        try {
            PoseStack poseStack = event.getPoseStack();
            Matrix4f currentPose = poseStack.last().pose();
            // MC 26.1.2 中无论第一人称还是 3D 世界实体，RenderSystem.getModelViewStack() 均已压入 viewMatrix
            VIEW_MODEL_SCRATCH.set(RenderSystem.getModelViewStack()).mul(currentPose);
            float momentum = StellarisBladeRenderTypes.swingMomentum();

            // 1. 取消原版平坦管线绘制，将刀身/护手/刀鞘排入原生着色器直绘队列
            event.setCanceled(true);
            if (isFirstPerson) {
                StellarisBladeDirectQueue.INSTANCE.enqueueFirstPerson(
                        VIEW_MODEL_SCRATCH,
                        HandCompat.currentHandProjection,
                        model,
                        target,
                        texture,
                        variant,
                        momentum
                );
            } else {
                StellarisBladeDirectQueue.INSTANCE.enqueueWorld(
                        VIEW_MODEL_SCRATCH,
                        model,
                        target,
                        texture,
                        variant,
                        momentum
                );
            }

            // 2. 实时捕捉 3D 刀身精确刀尖与刀根世界坐标喂给三阶段星海刀光管理器
            boolean isBladeBody = "blade".equals(lower) || "blade_damaged".equals(lower);
            boolean isLuminous = "blade_luminous".equals(lower);
            boolean isSheath = "sheath".equals(lower);
            boolean isItem = lower.startsWith("item_");
            if (isBladeBody) {
                int stackHash = access.abex$getStackIdentityHash();
                if (stackHash == 0) {
                    stackHash = System.identityHashCode(renderState);
                }
                int stackKey = stackHash ^ (isFirstPerson ? 0x5A5A5A5A : 0);
                captureBladeTipForTrail(stackKey, VIEW_MODEL_SCRATCH, isFirstPerson);
            }

            // 3. 第一人称独立真 HDR Bloom 队列 / 光影退让锐边壳 与 3D 世界 HDR 队列分流
            if (isFirstPerson) {
                if (HandPostPass.INSTANCE.isCapturing()) {
                    boolean skipLuminous = isLuminous
                            && cfg.firstPersonGuardRingMode() == ModConfig.FirstPersonGuardRingMode.HIDDEN;
                    if ((isBladeBody || isLuminous || isSheath) && !skipLuminous) {
                        // HandPostPass#enqueueHandMesh 内部会乘以 RenderSystem.getModelViewStack()，传入 currentPose 即可
                        HandPostPass.INSTANCE.enqueueHandMesh(
                                currentPose,
                                HandCompat.currentHandProjection,
                                model,
                                target,
                                texture,
                                variant.shaderMode,
                                momentum
                        );
                    }
                } else if (isBladeBody && EngineShaders.bladeShellReady()) {
                    StellarisBladeDirectQueue.INSTANCE.enqueueFirstPersonFallbackShell(
                            VIEW_MODEL_SCRATCH,
                            HandCompat.currentHandProjection,
                            model,
                            target,
                            texture,
                            1.02F,
                            momentum
                    );
                }
            } else if (isBladeBody || isLuminous || isSheath || isItem) {
                boolean includeShell = isBladeBody && EngineShaders.bladeShellReady();
                StellarisBladeRenderQueue.enqueue(
                        VIEW_MODEL_SCRATCH,
                        model,
                        target,
                        texture,
                        variant.shaderMode,
                        momentum,
                        includeShell,
                        0.95F
                );
            }
        } finally {
            REENTRY_GUARD.set(false);
            StellarisSlashBladeCompat.resetBladeStaticState();
        }
    }

    private static StellarisBladeRenderTypes.BladeVariant resolveVariant(String lowerTarget, boolean isFirstPerson) {
        if ("blade".equals(lowerTarget) || "blade_damaged".equals(lowerTarget) || "blade_fragment".equals(lowerTarget)) {
            return isFirstPerson
                    ? StellarisBladeRenderTypes.BladeVariant.FIRST_PERSON_BLADE
                    : StellarisBladeRenderTypes.BladeVariant.WORLD_BLADE;
        }
        if ("blade_luminous".equals(lowerTarget)) {
            return isFirstPerson
                    ? StellarisBladeRenderTypes.BladeVariant.FIRST_PERSON_LUMINOUS
                    : StellarisBladeRenderTypes.BladeVariant.WORLD_LUMINOUS;
        }
        if ("sheath".equals(lowerTarget)) {
            return isFirstPerson
                    ? StellarisBladeRenderTypes.BladeVariant.FIRST_PERSON_SHEATH
                    : StellarisBladeRenderTypes.BladeVariant.WORLD_SHEATH;
        }
        if (lowerTarget.startsWith("item_")) {
            return StellarisBladeRenderTypes.BladeVariant.WORLD_ITEM;
        }
        return null;
    }

    /** 将 OBJ 局部刀尖与刀根经世界视图矩阵逆变换（并对第一人称手部投影 FOV 比例校正）推送给刀光管理器。 */
    private static void captureBladeTipForTrail(int stackKey, Matrix4f poseInView, boolean isFirstPerson) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused()) {
            return;
        }
        TIP_SCRATCH.set(-293.7F, 2.0F, -2.5F, 1.0F).mul(poseInView);
        BASE_SCRATCH.set(-95.0F, 2.0F, -2.5F, 1.0F).mul(poseInView);

        if (isFirstPerson) {
            Matrix4f worldProj = EngineFrameCoordinator.capturedProjection();
            float worldTanHalf = (Math.abs(worldProj.m11()) > 0.1F) ? (1.0F / Math.abs(worldProj.m11())) : 0.7002F;
            Matrix4f handProj = HandCompat.currentHandProjection;
            float handTanHalf = (Math.abs(handProj.m11()) > 0.1F) ? (1.0F / Math.abs(handProj.m11())) : 0.7002F;
            float fovRatio = Math.max(0.65F, Math.min(1.65F, worldTanHalf / handTanHalf));

            TIP_SCRATCH.x *= 1.62F * fovRatio;
            TIP_SCRATCH.y *= 1.62F * fovRatio;
            TIP_SCRATCH.z = TIP_SCRATCH.z * 1.68F - 0.62F;
            BASE_SCRATCH.x *= 1.52F * fovRatio;
            BASE_SCRATCH.y *= 1.52F * fovRatio;
            BASE_SCRATCH.z = BASE_SCRATCH.z * 1.56F - 0.50F;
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

        StellarisSlashTrailManager.INSTANCE.recordBladeEdgeSample(stackKey, tipWorld, baseWorld, momentumPos, isFirstPerson);
    }
}
