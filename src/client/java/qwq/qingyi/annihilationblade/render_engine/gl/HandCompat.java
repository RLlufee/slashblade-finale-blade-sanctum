package qwq.qingyi.annihilationblade.render_engine.gl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix4f;
import qwq.qingyi.annihilationblade.render_engine.EngineManager;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;

/**
 * 第一人称手部渲染上下文与 Iris / Oculus 延迟重绘兼容桥（MC 26.1.2 适配版）。
 */
public final class HandCompat {
    /** 标记当前是否正在由 {@code StellarisGameRendererMixin} 执行延迟后的第一人称手部重绘。 */
    public static boolean renderingLateHand;
    /** 标记当前是否正处于 {@code ItemInHandRenderer#renderHandsWithItems} 提交流程中（用于精准识别第一人称刀身）。 */
    public static boolean inFirstPersonHandRender;
    /** 当前帧与原版 {@code GameRenderer#hudProjection} 逐位一致的第一人称手部透视投影矩阵（near=0.05, far=100.0）。 */
    public static final Matrix4f currentHandProjection = new Matrix4f().identity();

    private HandCompat() {
    }

    /** 依据 {@link CameraRenderState#hudFov} 与物理窗口宽高精确重建本帧第一人称手部透视投影矩阵。 */
    public static void updateHandProjection(CameraRenderState cameraState, int windowWidth, int windowHeight) {
        float fovDeg = (cameraState != null && cameraState.hudFov > 1.0F) ? cameraState.hudFov : 70.0F;
        float aspect = (float) Math.max(1, windowWidth) / (float) Math.max(1, windowHeight);
        currentHandProjection.setPerspective((float) Math.toRadians(fovDeg), aspect, 0.05F, 100.0F);
    }

    /** 当前帧是否应取消 Iris 提前绘手，改在 {@code AFTER_LEVEL} 之后的 {@code GameRenderer#renderItemInHand} 中重绘。 */
    public static boolean shouldDeferIrisHand() {
        if (renderingLateHand) {
            return false;
        }
        EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
        if (!cfg.irisDeferHandWithShaderPack() || !cfg.rendererEnabled() || !cfg.withShaderPack()) {
            return false;
        }
        if (!FxCompat.isIrisLoaded() || !FxCompat.shaderPackActive() || EnginePipeline.INSTANCE.isFailed()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
            return false;
        }
        return EngineManager.hasWorkToRender(mc.gameRenderer.getMainCamera().position());
    }
}
