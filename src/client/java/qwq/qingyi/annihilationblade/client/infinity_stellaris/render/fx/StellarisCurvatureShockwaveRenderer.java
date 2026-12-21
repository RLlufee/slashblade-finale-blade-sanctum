package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisPhaseState;
import qwq.qingyi.annihilationblade.render_engine.EnginePass;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;

/**
 * 星穹引擎可复用真 3D 球形时空压波壳渲染器（供 SE 4 虫洞崩断与 SA 复用）。
 */
public final class StellarisCurvatureShockwaveRenderer {
    private static final int LON_SEGS = 32;
    private static final int LAT_SEGS = 20;

    public static final int MODE_CLASSIC_SHOCKWAVE = 0;
    public static final int MODE_ANNIHILATION_CORE = 1;
    public static final int MODE_LEADING_BLADE = 2;
    public static final int MODE_BLAST_DOME = 3;
    public static final int MODE_WHITEOUT_VEIL = 4;

    public record ShockwaveDesc(
            Vec3 worldCenter,
            float radius,
            float alpha,
            float progress01,
            float seed01,
            float verticalScale,
            int mode,
            float intensityBoost
    ) {
        public ShockwaveDesc(Vec3 worldCenter, float radius, float alpha, float progress01, float seed01) {
            this(worldCenter, radius, alpha, progress01, seed01, 1.0F, MODE_CLASSIC_SHOCKWAVE, 1.0F);
        }
    }

    @Nullable private static EngineVertexBuffer staticSphereVbo;

    private StellarisCurvatureShockwaveRenderer() {
    }

    @Nullable
    public static EngineVertexBuffer ensureStaticSphereVbo() {
        if (staticSphereVbo != null && !staticSphereVbo.isInvalid()) {
            return staticSphereVbo;
        }
        try (ByteBufferBuilder bbb = new ByteBufferBuilder(262144)) {
            BufferBuilder b = new BufferBuilder(bbb, Mode.TRIANGLES, DefaultVertexFormat.ENTITY);

            for (int iy = 0; iy < LAT_SEGS; iy++) {
                float v0 = iy / (float) LAT_SEGS;
                float v1 = (iy + 1) / (float) LAT_SEGS;
                double phi0 = (v0 - 0.5) * Math.PI;
                double phi1 = (v1 - 0.5) * Math.PI;
                float cy0 = (float) Math.cos(phi0);
                float sy0 = (float) Math.sin(phi0);
                float cy1 = (float) Math.cos(phi1);
                float sy1 = (float) Math.sin(phi1);

                for (int ix = 0; ix < LON_SEGS; ix++) {
                    float u0 = ix / (float) LON_SEGS;
                    float u1 = (ix + 1) / (float) LON_SEGS;
                    double t0 = u0 * Math.PI * 2.0;
                    double t1 = u1 * Math.PI * 2.0;
                    float ct0 = (float) Math.cos(t0);
                    float st0 = (float) Math.sin(t0);
                    float ct1 = (float) Math.cos(t1);
                    float st1 = (float) Math.sin(t1);

                    float x00 = cy0 * ct0;
                    float y00 = sy0;
                    float z00 = cy0 * st0;

                    float x10 = cy0 * ct1;
                    float y10 = sy0;
                    float z10 = cy0 * st1;

                    float x11 = cy1 * ct1;
                    float y11 = sy1;
                    float z11 = cy1 * st1;

                    float x01 = cy1 * ct0;
                    float y01 = sy1;
                    float z01 = cy1 * st0;

                    putVert(b, x00, y00, z00, u0, v0);
                    putVert(b, x10, y10, z10, u1, v0);
                    putVert(b, x11, y11, z11, u1, v1);

                    putVert(b, x00, y00, z00, u0, v0);
                    putVert(b, x11, y11, z11, u1, v1);
                    putVert(b, x01, y01, z01, u0, v1);
                }
            }

            MeshData rendered = b.build();
            if (rendered == null) {
                return null;
            }
            EngineVertexBuffer vbo = new EngineVertexBuffer();
            vbo.bind();
            vbo.upload(rendered);
            EngineVertexBuffer.unbind();
            staticSphereVbo = vbo;
            return staticSphereVbo;
        }
    }

    private static void putVert(BufferBuilder b, float nx, float ny, float nz, float u, float v) {
        b.addVertex(nx, ny, nz)
                .setColor(1.0F, 1.0F, 1.0F, 1.0F)
                .setUv(u, v)
                .setUv1(0, 10)
                .setUv2(240, 240)
                .setNormal(nx, ny, nz);
    }

    public static void destroy() {
        if (staticSphereVbo != null && RenderSystem.isOnRenderThread()) {
            staticSphereVbo.close();
            staticSphereVbo = null;
        }
    }

    public static int renderShockwaves(
            FxFrame frame,
            EnginePipeline.RenderContext ctx,
            List<ShockwaveDesc> waves,
            boolean bodyPass
    ) {
        if (waves == null || waves.isEmpty() || ctx.quality().curvatureDetailTier() <= 0) {
            return 0;
        }
        EngineShaderProgram shader = bodyPass ? EngineShaders.curvatureShockwaveBody : EngineShaders.curvatureShockwaveHdr;
        if (shader == null || shader.isClosed()) {
            return 0;
        }
        EngineVertexBuffer vbo = ensureStaticSphereVbo();
        if (vbo == null || vbo.isInvalid()) {
            return 0;
        }

        EngineGlState.disableDepthTest();
        EngineGlState.depthMask(false);
        EngineGlState.disableCull();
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
        shader.setSampler("Sampler0", ctx.depthTex());
        shader.setSampler("Sampler1", ctx.reliefMetaTex());
        shader.setDefaultUniforms(frame.view, frame.projection);
        shader.safeGetUniform("InvProj").set(frame.inverseProjection);
        shader.safeGetUniform("StTime").set(frame.time);
        shader.safeGetUniform("OutSize").set((float) ctx.width(), (float) ctx.height());
        shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
        float bladePhase = StellarisPhaseState.bladePhase();
        shader.safeGetUniform("BladePhase").set(bladePhase, 1.0F, 0.0F, 1.0F);

        int drawn = 0;
        vbo.bind();
        try {
            for (int i = 0; i < waves.size(); i++) {
                ShockwaveDesc w = waves.get(i);
                if (w == null || w.alpha() <= 0.003F || w.radius() <= 0.12F) {
                    continue;
                }
                float vScale = w.verticalScale() > 0.001F ? w.verticalScale() : 1.0F;
                float cullRadius = w.radius() * Math.max(1.12F, vScale * 1.12F);
                EnginePass.ScreenRect rect = EnginePass.projectSphereRect(frame, w.worldCenter(), cullRadius);
                if (rect != null && rect.empty()) {
                    continue;
                }
                Vector3f cRel = frame.rel(w.worldCenter());
                shader.safeGetUniform("WaveOrigin").set(cRel.x, cRel.y, cRel.z, w.radius());
                shader.safeGetUniform("WaveStyle").set(bodyPass ? 0.0F : 1.0F, w.alpha(), w.progress01(), w.seed01());
                shader.safeGetUniform("BladePhase").set(bladePhase, vScale, (float) w.mode(), w.intensityBoost() > 0.001F ? w.intensityBoost() : 1.0F);
                shader.apply();
                EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
                vbo.draw();
                shader.clear();
                drawn++;
            }
        } finally {
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
            EngineVertexBuffer.unbind();
            EngineGlState.depthFunc(GL11.GL_LESS);
            EngineGlState.depthMask(false);
            EngineGlState.disableDepthTest();
        }
        return drawn;
    }
}
