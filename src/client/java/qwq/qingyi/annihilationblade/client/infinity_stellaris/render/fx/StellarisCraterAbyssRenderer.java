package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLCapabilities;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisPhaseState;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;

/**
 * 星穹引擎可复用无破坏延迟局部星渊炮坑渲染器（供 SE 3「伽马霆爆」与 SA「真空衰变·坍缩」直接复用）。
 */
public final class StellarisCraterAbyssRenderer {
    /** 无破坏延迟局部星渊炮坑实时描述符。 */
    public record CraterDesc(
            Vec3 groundCenterWorld,
            float outerRadius,
            float craterRadius,
            float pitDepth,
            float topLift,
            float botDepth,
            float openScale,
            float coolingProg,
            float alpha,
            float seed01,
            float sutureGlow,
            float solidCoreRadius,
            double coreBotWorldY,
            double coreTopWorldY,
            boolean terracedWalls,
            boolean avaritiaCosmic
    ) {
        public CraterDesc(
                Vec3 groundCenterWorld,
                float outerRadius,
                float craterRadius,
                float pitDepth,
                float topLift,
                float botDepth,
                float openScale,
                float coolingProg,
                float alpha,
                float seed01,
                float sutureGlow,
                float solidCoreRadius,
                double coreBotWorldY,
                double coreTopWorldY,
                boolean terracedWalls
        ) {
            this(
                    groundCenterWorld, outerRadius, craterRadius, pitDepth, topLift, botDepth,
                    openScale, coolingProg, alpha, seed01, sutureGlow, solidCoreRadius,
                    coreBotWorldY, coreTopWorldY, terracedWalls, false
            );
        }
    }

    private StellarisCraterAbyssRenderer() {
    }

    /** 渲染双通道无破坏延迟星渊炮坑（{@code bodyPass = true} 画吸光暗底与焦黑唇缘，{@code false} 画 3D 视差星渊与黑体熔脉）。 */
    public static boolean renderCrater(
            FxFrame frame,
            EnginePipeline.RenderContext ctx,
            CraterDesc desc,
            boolean bodyPass
    ) {
        if (desc == null || desc.alpha() <= 0.003F || desc.openScale() <= 0.004F) {
            return false;
        }
        int craterSteps = ctx.quality().craterSteps();
        if (craterSteps <= 0) {
            return false;
        }
        EngineShaderProgram shader = bodyPass ? EngineShaders.craterAbyssBody : EngineShaders.craterAbyssHdr;
        if (shader == null || shader.isClosed()) {
            return false;
        }
        EngineVertexBuffer vbo = StellarisLightningRenderer.ensureUnitCubeVbo();
        if (vbo == null || vbo.isInvalid()) {
            return false;
        }

        Vector3f centerRel = frame.rel(desc.groundCenterWorld());
        float coreBotRelY = (float) (desc.coreBotWorldY() - frame.camera.y);
        float coreTopRelY = (float) (desc.coreTopWorldY() - frame.camera.y);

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
        EngineGlState.setShaderTexture(2, ctx.blackbodyTex());
        EngineGlState.setShaderTexture(3, ctx.blueNoiseTex());
        shader.setSampler("Sampler0", ctx.depthTex());
        shader.setSampler("Sampler1", ctx.reliefMetaTex());
        shader.setSampler("Sampler2", ctx.blackbodyTex());
        shader.setSampler("Sampler3", ctx.blueNoiseTex());

        shader.setDefaultUniforms(frame.view, frame.projection);
        shader.safeGetUniform("InvProj").set(frame.inverseProjection);
        shader.safeGetUniform("InvView").set(frame.inverseView);
        shader.safeGetUniform("StTime").set(frame.time);
        shader.safeGetUniform("OutSize").set((float) ctx.width(), (float) ctx.height());
        shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
        shader.safeGetUniform("CraterBox").set(centerRel.x, centerRel.y, centerRel.z, desc.outerRadius());
        shader.safeGetUniform("CraterGeom").set(desc.craterRadius(), desc.pitDepth(), desc.topLift(), desc.botDepth());
        shader.safeGetUniform("CraterState").set(bodyPass ? 0.0F : 1.0F, (float) craterSteps, desc.openScale(), desc.coolingProg());
        shader.safeGetUniform("CraterStyle").set(desc.alpha(), desc.seed01(), StellarisPhaseState.bladePhase(), desc.sutureGlow());
        float wallMode = desc.terracedWalls() ? (desc.avaritiaCosmic() ? 2.0F : 1.0F) : (desc.avaritiaCosmic() ? 0.25F : 0.0F);
        shader.safeGetUniform("CraterOccluder").set(
                desc.solidCoreRadius(),
                coreBotRelY,
                coreTopRelY,
                wallMode
        );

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
}
