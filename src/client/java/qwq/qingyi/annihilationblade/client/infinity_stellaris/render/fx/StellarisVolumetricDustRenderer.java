package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLCapabilities;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisPhaseState;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx.gamma_burst.GammaBurstFx;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;

/**
 * 星穹引擎可复用 Far-Face-Only 双通道翻卷电离尘浪渲染器（供 SE 3 与 SA 复用）。
 */
public final class StellarisVolumetricDustRenderer {
    public record DustWaveDesc(
            Vec3 groundCenterWorld,
            float innerRadius,
            float torusRadius,
            float outerRadius,
            float maxHeight,
            float botRelY,
            float expandProg,
            float beamPower,
            float seed01,
            float alpha,
            float solidCoreRadius,
            double coreBotWorldY,
            double coreTopWorldY
    ) {
    }

    public record ResidualPlumeDesc(
            Vec3 groundCenterWorld,
            float baseColumnRadius,
            float swayAmplitude,
            float outerRadius,
            float maxHeight,
            float botRelY,
            float aftermathProg,
            float riftTopGlow,
            float seed01,
            float alpha,
            float solidCoreRadius,
            double coreBotWorldY,
            double coreTopWorldY
    ) {
    }

    private StellarisVolumetricDustRenderer() {
    }

    public static boolean renderDust(
            FxFrame frame,
            EnginePipeline.RenderContext ctx,
            DustWaveDesc desc,
            boolean bodyPass
    ) {
        if (desc == null || desc.alpha() <= 0.003F) {
            return false;
        }
        return renderVolume(
                frame, ctx, bodyPass,
                desc.groundCenterWorld(), desc.outerRadius(),
                desc.innerRadius(), desc.torusRadius(), desc.maxHeight(), desc.botRelY(),
                desc.expandProg(), desc.alpha(), desc.beamPower(), desc.seed01(),
                desc.solidCoreRadius(), desc.coreBotWorldY(), desc.coreTopWorldY(),
                0.0F
        );
    }

    public static boolean renderResidualPlume(
            FxFrame frame,
            EnginePipeline.RenderContext ctx,
            ResidualPlumeDesc desc,
            boolean bodyPass
    ) {
        if (desc == null || desc.alpha() <= 0.003F) {
            return false;
        }
        return renderVolume(
                frame, ctx, bodyPass,
                desc.groundCenterWorld(), desc.outerRadius(),
                desc.baseColumnRadius(), desc.swayAmplitude(), desc.maxHeight(), desc.botRelY(),
                desc.aftermathProg(), desc.alpha(), desc.riftTopGlow(), desc.seed01(),
                desc.solidCoreRadius(), desc.coreBotWorldY(), desc.coreTopWorldY(),
                1.0F
        );
    }

    private static boolean renderVolume(
            FxFrame frame,
            EnginePipeline.RenderContext ctx,
            boolean bodyPass,
            Vec3 groundCenterWorld,
            float outerRadius,
            float extentX,
            float extentY,
            float maxHeight,
            float botRelY,
            float progress,
            float alpha,
            float lightingPower,
            float seed01,
            float solidCoreRadius,
            double coreBotWorldY,
            double coreTopWorldY,
            float shapeMode
    ) {
        EngineShaderProgram shader = bodyPass ? EngineShaders.gammaDustBody : EngineShaders.gammaDustHdr;
        int dustSteps = ctx.quality().dustSteps();
        if (shader == null || shader.isClosed() || dustSteps <= 0) {
            return false;
        }
        EngineVertexBuffer vbo = StellarisLightningRenderer.ensureUnitCubeVbo();
        if (vbo == null || vbo.isInvalid()) {
            return false;
        }

        Vector3f centerRel = frame.rel(groundCenterWorld);

        float halfH = Math.max(0.5F, (maxHeight - botRelY) * 0.5F);
        float boundR = (float) Math.sqrt(2.0 * outerRadius * outerRadius + halfH * halfH) + 0.5F;
        Vector3f boxCenterView = new Vector3f(centerRel.x, centerRel.y + (botRelY + maxHeight) * 0.5F, centerRel.z);
        frame.view.transformPosition(boxCenterView);
        if (boxCenterView.z > boundR) {
            return false;
        }

        int effectiveSteps = dustSteps;
        if (!bodyPass && GammaBurstFx.lastActiveCount >= 2) {
            float horizDistSq = centerRel.x * centerRel.x + centerRel.z * centerRel.z;
            float nearThresh = outerRadius * 1.15F;
            if (horizDistSq < nearThresh * nearThresh) {
                effectiveSteps = Math.max(7, Math.round(dustSteps * 0.78F));
            }
        }

        float coreBotRelY = (float) (coreBotWorldY - frame.camera.y);
        float coreTopRelY = (float) (coreTopWorldY - frame.camera.y);

        EngineGlState.disableDepthTest();
        EngineGlState.depthMask(false);
        EngineGlState.enableCull();
        GL11.glCullFace(GL11.GL_FRONT);
        GLCapabilities caps = GL.getCapabilities();
        boolean depthClampSupported = caps.OpenGL32 || caps.GL_ARB_depth_clamp;
        if (depthClampSupported) {
            GL11.glEnable(GL32.GL_DEPTH_CLAMP);
        }
        EngineGlState.enableBlend();
        if (bodyPass) {
            EngineGlState.blendFuncSeparate(
                    GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA,
                    GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA
            );
        } else {
            EngineGlState.blendFunc(GL11.GL_ONE, GL11.GL_ONE);
        }

        GlGuard.syncBlendCache();
        EngineGlState.setShaderTexture(0, ctx.depthTex());
        EngineGlState.setShaderTexture(1, ctx.reliefMetaTex());
        EngineGlState.setShaderTexture(2, ctx.blueNoiseTex());
        shader.setSampler("Sampler0", ctx.depthTex());
        shader.setSampler("Sampler1", ctx.reliefMetaTex());
        shader.setSampler("Sampler2", ctx.blueNoiseTex());

        shader.setDefaultUniforms(frame.view, frame.projection);
        shader.safeGetUniform("InvProj").set(frame.inverseProjection);
        shader.safeGetUniform("StTime").set(frame.time);
        shader.safeGetUniform("OutSize").set((float) ctx.width(), (float) ctx.height());
        shader.safeGetUniform("CameraFrac").set(
                wrapMod64(frame.camera.x), wrapMod64(frame.camera.y), wrapMod64(frame.camera.z), (float) (ctx.frameCounter() & 4095)
        );
        shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
        shader.safeGetUniform("DustBoxCenter").set(centerRel.x, centerRel.y, centerRel.z, outerRadius);
        shader.safeGetUniform("DustBoxExtents").set(extentX, extentY, maxHeight, botRelY);
        shader.safeGetUniform("DustParams").set(bodyPass ? 0.0F : 1.0F, (float) effectiveSteps, progress, alpha);
        shader.safeGetUniform("DustLighting").set(
                lightingPower, seed01, StellarisPhaseState.bladePhase(), solidCoreRadius
        );
        shader.safeGetUniform("DustBeamSpan").set(coreBotRelY, coreTopRelY, shapeMode, 0.0F);

        vbo.bind();
        shader.apply();
        try {
            EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
            vbo.draw();
        } finally {
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
            shader.clear();
            EngineVertexBuffer.unbind();
            if (depthClampSupported) {
                GL11.glDisable(GL32.GL_DEPTH_CLAMP);
            }
            GL11.glCullFace(GL11.GL_BACK);
            EngineGlState.disableCull();
        }
        return true;
    }

    private static float wrapMod64(double value) {
        return (float) (value - Math.floor(value / 64.0) * 64.0);
    }
}
