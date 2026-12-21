package qwq.qingyi.annihilationblade.client.infinity_stellaris.render.fx;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import qwq.qingyi.annihilationblade.client.infinity_stellaris.render.blade.StellarisPhaseState;
import qwq.qingyi.annihilationblade.render_engine.EngineEffect;
import qwq.qingyi.annihilationblade.render_engine.EnginePipeline;
import qwq.qingyi.annihilationblade.render_engine.FxFrame;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaders;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;
import qwq.qingyi.annihilationblade.render_engine.optics.OpticsState;
import qwq.qingyi.annihilationblade.render_engine.particles.GpuParticles;

/**
 * 三阶段零重建复用网格刀光特效承载器（body 暗核 + hdrGeo 双脊 + warpMask 雅可比折射）。
 */
public final class StellarisSlashTrailFx extends EngineEffect {
    private final StellarisArcMeshBuilder meshBuilder = new StellarisArcMeshBuilder();
    private boolean meshBuiltThisFrame;
    private int lastBuiltFrame = -1;

    public StellarisSlashTrailFx() {
        super(40);
    }

    @Override
    public Vec3 focus() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null ? mc.player.position() : Vec3.ZERO;
    }

    @Override
    public double cullDistance() {
        return 180.0;
    }

    @Override
    public void tick(ClientLevel level) {
        if (StellarisSlashTrailManager.INSTANCE.hasActiveArcs()) {
            this.extendLife(16);
        }
    }

    @Override
    public void emitParticles(ClientLevel level, GpuParticles particles) {
        StellarisSlashTrailManager.INSTANCE.emitSlashParticles(particles);
    }

    @Override
    public void contributeOptics(FxFrame frame, OpticsState optics) {
        float microStreak = StellarisSlashTrailManager.INSTANCE.currentMicroStreakStrength();
        if (microStreak > 0.01F) {
            float phase = StellarisPhaseState.bladePhase();
            int r = Math.round(0x5C * (1.0F - phase) + 0xE8 * phase);
            int g = Math.round(0xEE * (1.0F - phase) + 0x5C * phase);
            int b = 0xFF;
            optics.addAnamorphicStreak(microStreak, 1.55F, (r << 16) | (g << 8) | b);
        }
    }

    @Override
    public boolean hasCustomGeometry() {
        return StellarisSlashTrailManager.INSTANCE.hasActiveArcs() && EngineShaders.warpReady();
    }

    @Override
    public boolean hasWarpGeometry() {
        return StellarisSlashTrailManager.INSTANCE.hasActiveArcs() && EngineShaders.warpReady();
    }

    @Override
    public boolean isVisuallyIdle() {
        return !StellarisSlashTrailManager.INSTANCE.hasActiveArcs();
    }

    private EngineVertexBuffer ensureFrameVbo(FxFrame frame, EnginePipeline.RenderContext ctx) {
        if (this.lastBuiltFrame != ctx.frameCounter()) {
            this.lastBuiltFrame = ctx.frameCounter();
            this.meshBuiltThisFrame = StellarisSlashTrailManager.INSTANCE.buildFrameMesh(frame, this.meshBuilder);
        }
        return this.meshBuiltThisFrame ? this.meshBuilder.uploadedVbo() : null;
    }

    @Override
    public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
        return this.drawArcStage(frame, ctx, EngineShaders.warpArcBody, 0.0F, true);
    }

    @Override
    public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
        return this.drawArcStage(frame, ctx, EngineShaders.warpArc, 1.0F, false);
    }

    @Override
    public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
        return this.drawArcStage(frame, ctx, EngineShaders.warpArc, 2.0F, false);
    }

    private boolean drawArcStage(FxFrame frame, EnginePipeline.RenderContext ctx, EngineShaderProgram shader, float stageMode, boolean premulBody) {
        if (shader == null || shader.isClosed()) {
            return false;
        }
        EngineVertexBuffer vbo = this.ensureFrameVbo(frame, ctx);
        if (vbo == null || vbo.isInvalid()) {
            return false;
        }

        EngineGlState.disableDepthTest();
        EngineGlState.depthMask(false);
        EngineGlState.disableCull();
        EngineGlState.enableBlend();
        if (premulBody) {
            EngineGlState.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        } else {
            EngineGlState.blendFunc(GL11.GL_ONE, GL11.GL_ONE);
        }

        shader.setSampler("Sampler0", ctx.depthTex());
        shader.setSampler("Sampler1", ctx.blackbodyTex());
        shader.setSampler("Sampler2", ctx.blueNoiseTex());
        shader.setSampler("Sampler3", ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
        shader.setDefaultUniforms(frame.view, frame.projection);
        shader.safeGetUniform("StTime").set(frame.time);
        shader.safeGetUniform("OutSize").set((float) ctx.width(), (float) ctx.height());
        shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
        shader.safeGetUniform("ArcParams").set(stageMode, 1.08F, 1.00F, 0.65F);
        shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);

        vbo.bind();
        shader.apply();
        try {
            EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
            vbo.draw();
        } finally {
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
            shader.clear();
            EngineVertexBuffer.unbind();
        }
        return true;
    }

    public int lastUploadedVertices() {
        return this.meshBuilder.uploadedVertexCount();
    }

    @Override
    public void onRemoved() {
        this.meshBuilder.destroy();
    }
}
