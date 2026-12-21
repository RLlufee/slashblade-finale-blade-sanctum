package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineClock;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gui.EngineGuiBridge;

/**
 * 圣物级 GUI 星海光环 & 4/8 芒钻石星辉渲染器（MC 26.1.2 {@link EngineGuiBridge} 轨道 B 离屏零拆批适配版）。
 * <p>
 * 每帧每槽位类型仅烘焙一次离屏 {@code TextureTarget}，经原生 {@code BlitRenderState} 提交至 {@code GuiRenderState}，
 * 零额外 {@code RenderPass} 拆批，天然继承 26.1.2 物品槽位升层（Underlay &lt; 刀图标 &lt; Overlay &lt; 数量/耐久条）与 {@code scissorStack}。
 */
public final class StellarisGuiHaloRenderer {
    private static final String KEY_UNDERLAY = "stellaris_halo_underlay";
    private static final String KEY_OVERLAY = "stellaris_halo_overlay";
    private static final int TEX_UNDERLAY_SIZE = 96;
    private static final int TEX_OVERLAY_SIZE = 72;

    private StellarisGuiHaloRenderer() {
    }

    public static boolean shouldRender() {
        EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
        return cfg.rendererEnabled() && cfg.guiRelicHaloEnabled() && EngineShaders.guiHaloReady();
    }

    /** 在刀图标之前提交 24×24 圣物级羽化星海背衬。 */
    public static void renderUnderlay(GuiGraphicsExtractor guiGraphics, int x, int y, int guiOffset) {
        if (!shouldRender()) {
            return;
        }
        EngineShaderProgram shader = EngineShaders.guiHalo;
        if (shader == null || shader.isClosed()) {
            return;
        }
        float time = EngineClock.renderTimeSeconds();
        float phase = StellarisPhaseState.bladePhase();
        float pulse = StellarisPhaseState.relicPulseEnergy();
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
                    shader.safeGetUniform("HaloParams").set(0.0F, phase, pulse, 1.0F);
                    ctx.unitQuadVbo().bind();
                    ctx.unitQuadVbo().drawWithShader(ctx.modelView(), ctx.projection(), shader);
                }
        );
    }

    /** 在刀图标之后提交 18×18 4/8 芒钻石星辉与对角扫光（位于数量/耐久条之下）。 */
    public static void renderOverlay(GuiGraphicsExtractor guiGraphics, int x, int y, int guiOffset) {
        if (!shouldRender()) {
            return;
        }
        EngineShaderProgram shader = EngineShaders.guiHaloOverlay;
        if (shader == null || shader.isClosed()) {
            return;
        }
        float time = EngineClock.renderTimeSeconds();
        float phase = StellarisPhaseState.bladePhase();
        float pulse = StellarisPhaseState.relicPulseEnergy();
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
                    shader.safeGetUniform("HaloParams").set(1.0F, phase, pulse, 1.0F);
                    ctx.unitQuadVbo().bind();
                    ctx.unitQuadVbo().drawWithShader(ctx.modelView(), ctx.projection(), shader);
                }
        );
    }

    public static void destroy() {
        // 离屏 TextureTarget 生命周期由 EngineGuiBridge 统一管理
    }
}
