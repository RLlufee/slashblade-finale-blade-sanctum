package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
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
 * 星穹引擎可复用 {@code octLod} 亚像素能量守恒 3D 体积分形闪电渲染器（供 SE 3 与 SA 直接复用）。
 */
public final class StellarisLightningRenderer {
    public record BoltDesc(
            Vec3 startWorld,
            Vec3 endWorld,
            float baseRadius,
            float swayAmp,
            float boxHalfW,
            int branchCount,
            float seed,
            float leaderProg,
            int rgbTint,
            float hdrGain,
            float alpha,
            @Nullable Vec3 occluderCenterWorld,
            float occluderRadius,
            float occluderBotWorldY,
            float occluderTopWorldY
    ) {
    }

    @Nullable
    private static EngineVertexBuffer unitCubeVbo;

    private StellarisLightningRenderer() {
    }

    public static boolean renderBolts(FxFrame frame, EnginePipeline.RenderContext ctx, List<BoltDesc> bolts) {
        EngineShaderProgram shader = EngineShaders.lightning;
        if (shader == null || shader.isClosed() || bolts == null || bolts.isEmpty()) {
            return false;
        }
        int stepBudget = ctx.quality().lightningSteps();
        if (stepBudget <= 0) {
            return false;
        }
        EngineVertexBuffer vbo = ensureUnitCubeVbo();
        if (vbo == null || vbo.isInvalid()) {
            return false;
        }

        float invFocalPx = 2.0F / Math.max(1.0F, ctx.height() * Math.max(0.2F, Math.abs(frame.projection.m11())));
        float phase = StellarisPhaseState.bladePhase();
        int baseStepBudget = Math.min(stepBudget, 32);
        boolean denseBurst = bolts.size() >= 6;
        Vector3f viewA = new Vector3f();
        Vector3f viewB = new Vector3f();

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
        EngineGlState.blendFunc(GL11.GL_ONE, GL11.GL_ONE);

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
        shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);

        boolean drewAny = false;
        vbo.bind();
        try {
            for (int i = 0; i < bolts.size(); i++) {
                BoltDesc b = bolts.get(i);
                if (b.alpha() <= 0.003F || b.hdrGain() <= 0.003F) {
                    continue;
                }
                Vector3f aRel = frame.rel(b.startWorld());
                Vector3f bRel = frame.rel(b.endWorld());

                frame.view.transformPosition(aRel, viewA);
                frame.view.transformPosition(bRel, viewB);
                float cullMargin = b.boxHalfW() * 1.45F + 1.0F;
                if (viewA.z > cullMargin && viewB.z > cullMargin) {
                    continue;
                }

                int boltSteps = baseStepBudget;
                if (denseBurst) {
                    float abx = bRel.x - aRel.x;
                    float aby = bRel.y - aRel.y;
                    float abz = bRel.z - aRel.z;
                    float abLenSq = Math.max(abx * abx + aby * aby + abz * abz, 1.0e-4F);
                    float proj = Math.max(0.0F, Math.min(1.0F, -(aRel.x * abx + aRel.y * aby + aRel.z * abz) / abLenSq));
                    float cx = aRel.x + abx * proj;
                    float cy = aRel.y + aby * proj;
                    float cz = aRel.z + abz * proj;
                    float distSq = cx * cx + cy * cy + cz * cz;
                    if (distSq < 64.0F) {
                        boltSteps = Math.max(18, Math.round(baseStepBudget * 0.75F));
                    }
                }

                float linR = srgbToLinear(((b.rgbTint() >> 16) & 0xFF) / 255.0F);
                float linG = srgbToLinear(((b.rgbTint() >> 8) & 0xFF) / 255.0F);
                float linB = srgbToLinear((b.rgbTint() & 0xFF) / 255.0F);

                float occX = 0.0F;
                float occZ = 0.0F;
                float occR = 0.0F;
                float occBotY = -1000.0F;
                float occTopY = 1000.0F;
                if (b.occluderCenterWorld() != null && b.occluderRadius() > 0.02F) {
                    Vector3f ocRel = frame.rel(b.occluderCenterWorld());
                    occX = ocRel.x;
                    occZ = ocRel.z;
                    occR = b.occluderRadius();
                    occBotY = (float) (b.occluderBotWorldY() - frame.camera.y);
                    occTopY = (float) (b.occluderTopWorldY() - frame.camera.y);
                }

                shader.safeGetUniform("BoltStart").set(aRel.x, aRel.y, aRel.z, b.baseRadius());
                shader.safeGetUniform("BoltEnd").set(bRel.x, bRel.y, bRel.z, b.swayAmp());
                shader.safeGetUniform("BoltBox").set(b.boxHalfW(), 0.85F, invFocalPx, (float) Math.max(0, Math.min(4, b.branchCount())));
                shader.safeGetUniform("BoltState").set(b.seed(), (float) boltSteps, b.leaderProg(), b.alpha());
                shader.safeGetUniform("BoltColor").set(linR, linG, linB, b.hdrGain());
                shader.safeGetUniform("BeamOccluder").set(occX, occZ, occR, occBotY);
                shader.safeGetUniform("BeamOccluderY").set(occTopY, phase, 0.0F, 0.0F);

                shader.apply();
                vbo.draw();
                drewAny = true;
            }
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
        return drewAny;
    }

    @Nullable
    public static EngineVertexBuffer ensureUnitCubeVbo() {
        if (unitCubeVbo != null && !unitCubeVbo.isInvalid()) {
            return unitCubeVbo;
        }
        try (ByteBufferBuilder bbb = new ByteBufferBuilder(4096)) {
            BufferBuilder bb = new BufferBuilder(bbb, VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION);

            putQuad(bb, -1, -1, 1, 1, -1, 1, 1, 1, 1, -1, 1, 1);
            putQuad(bb, 1, -1, -1, -1, -1, -1, -1, 1, -1, 1, 1, -1);
            putQuad(bb, 1, -1, 1, 1, -1, -1, 1, 1, -1, 1, 1, 1);
            putQuad(bb, -1, -1, -1, -1, -1, 1, -1, 1, 1, -1, 1, -1);
            putQuad(bb, -1, 1, 1, 1, 1, 1, 1, 1, -1, -1, 1, -1);
            putQuad(bb, -1, -1, -1, 1, -1, -1, 1, -1, 1, -1, -1, 1);

            MeshData rendered = bb.build();
            if (rendered == null) {
                return null;
            }
            EngineVertexBuffer vbo = new EngineVertexBuffer();
            vbo.bind();
            vbo.upload(rendered);
            EngineVertexBuffer.unbind();
            unitCubeVbo = vbo;
            return unitCubeVbo;
        }
    }

    private static void putQuad(
            BufferBuilder bb,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3
    ) {
        bb.addVertex(x0, y0, z0);
        bb.addVertex(x1, y1, z1);
        bb.addVertex(x2, y2, z2);

        bb.addVertex(x0, y0, z0);
        bb.addVertex(x2, y2, z2);
        bb.addVertex(x3, y3, z3);
    }

    public static void destroy() {
        if (unitCubeVbo != null) {
            if (RenderSystem.isOnRenderThread()) {
                unitCubeVbo.close();
            }
            unitCubeVbo = null;
        }
    }

    private static float srgbToLinear(float c) {
        if (c <= 0.04045F) {
            return c / 12.92F;
        }
        return (float) Math.pow((c + 0.055) / 1.055, 2.4);
    }
}
