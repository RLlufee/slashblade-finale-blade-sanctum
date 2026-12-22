package qwq.qingyi.annihilationblade.client.annihilation_blade.render.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusConfigSnapshot;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.TerminusShaders;
import qwq.qingyi.annihilationblade.client.annihilation_blade.render.blade.TerminusPhaseState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineClock;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;

/**
 * 湮灭之刃圣物级 45° 菱形破碎星核 GUI 光环渲染器（MC 26.1.2 {@link EngineGuiBridge} 轨道 B 离屏零拆批适配版）。
 * <p>
 * 每帧每槽位类型仅烘焙一次离屏 {@code TextureTarget}，经原生 {@code BlitRenderState} 提交至 {@code GuiRenderState}，
 * 零额外 {@code RenderPass} 拆批，天然继承 26.1.2 物品槽位升层（Underlay &lt; 刀图标 &lt; Overlay &lt; 数量/耐久条）与 {@code scissorStack}。
 */
public final class TerminusGuiHaloRenderer {
    private static final String KEY_UNDERLAY = "terminus_halo_underlay";
    private static final String KEY_OVERLAY = "terminus_halo_overlay";
    private static final int TEX_UNDERLAY_SIZE = 96;
    private static final int TEX_OVERLAY_SIZE = 72;

    private TerminusGuiHaloRenderer() {
    }

    public static boolean shouldRender() {
        return EngineConfigSnapshot.current().rendererEnabled()
                && TerminusConfigSnapshot.current().guiRelicHaloEnabled()
                && TerminusShaders.guiHaloReady();
    }

    /** 在刀图标之前提交 24×24 羽化深渊冷靛底衬与双反向 45° 菱形空间折线框。 */
    public static void renderUnderlay(GuiGraphicsExtractor guiGraphics, int x, int y, int guiOffset) {
        if (!shouldRender()) {
            return;
        }
        EngineShaderProgram shader = TerminusShaders.guiHalo;
        if (shader == null || shader.isClosed()) {
            return;
        }
        float time = EngineClock.renderTimeSeconds();
        float liberation = TerminusPhaseState.liberationPhase();
        float pulse = TerminusPhaseState.relicPulseEnergy();
        float blueprint = TerminusPhaseState.blueprintPhase();
        EngineGuiBridge.submitOffscreenShaderQuad(
                guiGraphics,
                KEY_UNDERLAY,
                TEX_UNDERLAY_SIZE,
                TEX_UNDERLAY_SIZE,
                EngineGuiBridge.OffscreenBlendMode.PREMULTIPLIED_ALPHA,
                x - 4,
                y - 4,
                x + 20,
                y + 20,
                ctx -> {
                    shader.safeGetUniform("StTime").set(time);
                    shader.safeGetUniform("HaloParams").set(0.0F, liberation, pulse, blueprint);
                    ctx.unitQuadVbo().bind();
                    ctx.unitQuadVbo().drawWithShader(ctx.modelView(), ctx.projection(), shader);
                }
        );
    }

    /** 在刀图标之后提交 18×18 斜向冰青/恒星白刀锋扫光与四角微芒（位于数量与耐久条之下）。 */
    public static void renderOverlay(GuiGraphicsExtractor guiGraphics, int x, int y, int guiOffset) {
        if (!shouldRender()) {
            return;
        }
        EngineShaderProgram shader = TerminusShaders.guiHaloOverlay;
        if (shader == null || shader.isClosed()) {
            return;
        }
        float time = EngineClock.renderTimeSeconds();
        float liberation = TerminusPhaseState.liberationPhase();
        float pulse = TerminusPhaseState.relicPulseEnergy();
        float blueprint = TerminusPhaseState.blueprintPhase();
        EngineGuiBridge.submitOffscreenShaderQuad(
                guiGraphics,
                KEY_OVERLAY,
                TEX_OVERLAY_SIZE,
                TEX_OVERLAY_SIZE,
                EngineGuiBridge.OffscreenBlendMode.ADDITIVE,
                x - 1,
                y - 1,
                x + 17,
                y + 17,
                ctx -> {
                    shader.safeGetUniform("StTime").set(time);
                    shader.safeGetUniform("HaloParams").set(1.0F, liberation, pulse, blueprint);
                    ctx.unitQuadVbo().bind();
                    ctx.unitQuadVbo().drawWithShader(ctx.modelView(), ctx.projection(), shader);
                }
        );
    }

    public static void destroy() {
        // 离屏 TextureTarget 生命周期由 EngineGuiBridge 统一管理
    }
}
