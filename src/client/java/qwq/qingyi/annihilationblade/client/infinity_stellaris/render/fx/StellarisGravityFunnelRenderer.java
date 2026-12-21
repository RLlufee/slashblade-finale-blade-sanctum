package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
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
 * 星穹引擎可复用真 3D {@code 64×64} 爱因斯坦橡胶膜重力漏斗渲染器（主镜头核心）。
 */
public final class StellarisGravityFunnelRenderer {
    public static final int GRID_RES = 64;

    public record FunnelDesc(
            Vec3 groundCenterWorld,
            float funnelRadius,
            float sinkDepth,
            float neckRadius,
            float strainNorm,
            float subProgress,
            float alpha,
            float seed01,
            float pinchBoost,
            float[] terrainGrid16
    ) {
    }

    @Nullable private static EngineVertexBuffer staticGridVbo;

    private StellarisGravityFunnelRenderer() {
    }

    @Nullable
    public static EngineVertexBuffer ensureStaticGridVbo() {
        if (staticGridVbo != null && !staticGridVbo.isInvalid()) {
            return staticGridVbo;
        }
        try (ByteBufferBuilder bbb = new ByteBufferBuilder(524288)) {
            BufferBuilder b = new BufferBuilder(bbb, Mode.TRIANGLES, DefaultVertexFormat.POSITION);
            float inv = 2.0F / (float) GRID_RES;
            for (int iz = 0; iz < GRID_RES; iz++) {
                float z0 = -1.0F + iz * inv;
                float z1 = z0 + inv;
                for (int ix = 0; ix < GRID_RES; ix++) {
                    float x0 = -1.0F + ix * inv;
                    float x1 = x0 + inv;
                    b.addVertex(x0, 0.0F, z0);
                    b.addVertex(x0, 0.0F, z1);
                    b.addVertex(x1, 0.0F, z1);

                    b.addVertex(x0, 0.0F, z0);
                    b.addVertex(x1, 0.0F, z1);
                    b.addVertex(x1, 0.0F, z0);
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
            staticGridVbo = vbo;
            return staticGridVbo;
        }
    }

    public static void destroy() {
        if (staticGridVbo != null && RenderSystem.isOnRenderThread()) {
            staticGridVbo.close();
            staticGridVbo = null;
        }
    }

    public static void sampleTerrainGrid4x4(@Nullable ClientLevel level, Vec3 center, float radius, float[] out16) {
        if (out16 == null || out16.length < 16) {
            return;
        }
        if (level == null || center == null) {
            Arrays.fill(out16, 0.0F);
            return;
        }
        double r = Math.max(1.0, radius);
        int baseY = Mth.floor(center.y);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int iz = 0; iz < 4; iz++) {
            double nz = -1.0 + (2.0 * iz) / 3.0;
            double wz = center.z + nz * r;
            int bz = Mth.floor(wz);
            for (int ix = 0; ix < 4; ix++) {
                double nx = -1.0 + (2.0 * ix) / 3.0;
                double wx = center.x + nx * r;
                int bx = Mth.floor(wx);
                double sampledY = findLocalSurfaceY(level, cursor, bx, baseY, bz, center.y);
                float dh = Mth.clamp((float) (sampledY - center.y), -2.6F, 2.2F);
                out16[iz * 4 + ix] = dh;
            }
        }
    }

    private static double findLocalSurfaceY(ClientLevel level, BlockPos.MutableBlockPos cursor, int bx, int baseY, int bz, double refY) {
        cursor.set(bx, baseY + 3, bz);
        for (int step = 0; step < 9; step++) {
            if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) {
                cursor.move(0, 1, 0);
                boolean airAbove = level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty();
                cursor.move(0, -1, 0);
                if (airAbove) {
                    return cursor.getY() + 1.0;
                }
            }
            cursor.move(0, -1, 0);
        }
        int hm = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        if (Math.abs(hm - refY) <= 4.0) {
            return hm;
        }
        return refY;
    }

    public static int renderFunnels(
            FxFrame frame,
            EnginePipeline.RenderContext ctx,
            List<FunnelDesc> funnels,
            boolean bodyPass
    ) {
        if (funnels == null || funnels.isEmpty() || ctx.quality().curvatureDetailTier() <= 0) {
            return 0;
        }
        EngineShaderProgram shader = bodyPass ? EngineShaders.curvatureFunnelBody : EngineShaders.curvatureFunnelHdr;
        if (shader == null || shader.isClosed()) {
            return 0;
        }
        EngineVertexBuffer vbo = ensureStaticGridVbo();
        if (vbo == null || vbo.isInvalid()) {
            return 0;
        }

        boolean useGeoDepth = ctx.hasGeoDepth();
        if (useGeoDepth) {
            EngineGlState.enableDepthTest();
            if (bodyPass) {
                EngineGlState.depthFunc(GL11.GL_LESS);
                EngineGlState.depthMask(true);
            } else {
                EngineGlState.depthFunc(GL11.GL_LEQUAL);
                EngineGlState.depthMask(false);
            }
        } else {
            EngineGlState.disableDepthTest();
            EngineGlState.depthMask(false);
        }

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
        shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), 0.0F, 0.0F, 0.0F);

        int drawn = 0;
        vbo.bind();
        try {
            for (int i = 0; i < funnels.size(); i++) {
                FunnelDesc f = funnels.get(i);
                if (f == null || f.alpha() <= 0.003F || f.funnelRadius() <= 0.25F) {
                    continue;
                }
                Vec3 boxCenter = f.groundCenterWorld().subtract(0.0, f.sinkDepth() * 0.45, 0.0);
                EnginePass.ScreenRect rect = EnginePass.projectAabbRect(
                        frame, boxCenter, f.funnelRadius() * 1.12F, f.sinkDepth() * 0.65F + 2.5F, f.funnelRadius() * 1.12F
                );
                if (rect != null && rect.empty()) {
                    continue;
                }

                Vector3f cRel = frame.rel(f.groundCenterWorld());
                shader.safeGetUniform("FunnelOrigin").set(cRel.x, cRel.y, cRel.z, f.funnelRadius());
                shader.safeGetUniform("FunnelShape").set(f.sinkDepth(), f.neckRadius(), f.strainNorm(), f.subProgress());
                shader.safeGetUniform("FunnelStyle").set(bodyPass ? 0.0F : 1.0F, f.alpha(), f.seed01(), f.pinchBoost());

                float[] g = f.terrainGrid16();
                if (g != null && g.length >= 16) {
                    shader.safeGetUniform("TerrainRow0").set(g[0], g[1], g[2], g[3]);
                    shader.safeGetUniform("TerrainRow1").set(g[4], g[5], g[6], g[7]);
                    shader.safeGetUniform("TerrainRow2").set(g[8], g[9], g[10], g[11]);
                    shader.safeGetUniform("TerrainRow3").set(g[12], g[13], g[14], g[15]);
                } else {
                    shader.safeGetUniform("TerrainRow0").set(0.0F, 0.0F, 0.0F, 0.0F);
                    shader.safeGetUniform("TerrainRow1").set(0.0F, 0.0F, 0.0F, 0.0F);
                    shader.safeGetUniform("TerrainRow2").set(0.0F, 0.0F, 0.0F, 0.0F);
                    shader.safeGetUniform("TerrainRow3").set(0.0F, 0.0F, 0.0F, 0.0F);
                }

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
