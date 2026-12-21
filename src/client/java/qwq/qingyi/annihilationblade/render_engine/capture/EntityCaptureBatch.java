package qwq.qingyi.annihilationblade.render_engine.capture;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL13;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlBackend;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineGlState;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineUniform;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexFormats;
import qwq.qingyi.annihilationblade.render_engine.gl.GlGuard;

/**
 * 世界捕获——轻量动态实体分桶捕获器（26.1.2 {@link LivingEntityRenderState} 零反射适配版）。
 * <p>
 * 直接通过 {@link LivingEntityRenderer#createRenderState()} + {@link LivingEntityRenderer#extractRenderState}
 * 提取实时动画姿态与 {@link LivingEntityRenderer#getTextureLocation} 皮肤贴图，按纹理分桶烘焙为
 * {@link EngineVertexFormats#CAPTURE_BLOCK}，复用于 {@code st_capture} 着色器参与黑洞爱因斯坦环弯曲。
 */
public final class EntityCaptureBatch {
    private static final double MAX_ENTITY_RADIUS = 48.0;
    private static final int MAX_CAPTURED_ENTITIES = 16;
    private static final int MAX_TEXTURE_BUCKETS = 12;

    private final Map<Identifier, Bucket> buckets = new LinkedHashMap<>(16);
    private final List<LivingEntity> scratchEntities = new ArrayList<>(32);
    private final PoseStack entityPose = new PoseStack();
    private int lastCapturedEntities;
    private boolean capturing;

    private static final class Bucket {
        final Identifier texture;
        final BlockFormatAdapter adapter = new BlockFormatAdapter();
        @Nullable ByteBufferBuilder alloc;
        @Nullable BufferBuilder builder;
        @Nullable EngineVertexBuffer vbo;
        boolean readyForDraw;
        boolean usedThisFrame;
        int idleFrames;

        Bucket(Identifier texture) {
            this.texture = texture;
        }

        void beginFrame() {
            this.releaseStray();
            this.adapter.resetState();
            this.usedThisFrame = false;
        }

        VertexConsumer beginAndGet() {
            if (this.builder == null) {
                if (this.alloc == null) {
                    this.alloc = new ByteBufferBuilder(16384);
                }
                this.builder = new BufferBuilder(this.alloc, Mode.QUADS, EngineVertexFormats.CAPTURE_BLOCK);
                this.adapter.setTarget(this.builder);
            }
            this.usedThisFrame = true;
            this.idleFrames = 0;
            return this.adapter;
        }

        boolean bakeToVbo() {
            this.readyForDraw = false;
            this.adapter.finish();
            this.adapter.setTarget(null);
            BufferBuilder current = this.builder;
            this.builder = null;
            if (current == null) {
                return false;
            }
            MeshData mesh = current.build();
            if (mesh == null) {
                if (this.alloc != null) {
                    this.alloc.discard();
                }
                return false;
            }
            if (this.vbo == null || this.vbo.isInvalid()) {
                this.vbo = new EngineVertexBuffer();
            }
            this.vbo.bind();
            this.vbo.upload(mesh);
            EngineVertexBuffer.unbind();
            this.readyForDraw = true;
            return true;
        }

        void releaseStray() {
            this.adapter.resetState();
            this.adapter.setTarget(null);
            BufferBuilder current = this.builder;
            this.builder = null;
            if (current != null) {
                try {
                    MeshData stray = current.build();
                    if (stray != null) {
                        stray.close();
                    }
                } catch (Throwable ignored) {
                }
            }
            if (this.alloc != null) {
                this.alloc.discard();
            }
            this.readyForDraw = false;
        }

        void closeVbo() {
            this.releaseStray();
            if (this.vbo != null) {
                this.vbo.close();
                this.vbo = null;
            }
            if (this.alloc != null) {
                this.alloc.close();
                this.alloc = null;
            }
        }
    }

    private static final class BlockFormatAdapter implements VertexConsumer {
        @Nullable private BufferBuilder dst;
        private boolean hasPending;
        private float x, y, z;
        private int r = 255, g = 255, b = 255, a = 255;
        private float u, v;
        private int lu = 240, lv = 240;
        private float nx, ny = 1.0F, nz;

        void setTarget(@Nullable BufferBuilder dst) {
            this.dst = dst;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.flushPending();
            this.x = x;
            this.y = y;
            this.z = z;
            this.r = 255;
            this.g = 255;
            this.b = 255;
            this.a = 255;
            this.u = 0.0F;
            this.v = 0.0F;
            this.lu = 240;
            this.lv = 240;
            this.nx = 0.0F;
            this.ny = 1.0F;
            this.nz = 0.0F;
            this.hasPending = true;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            this.r = r;
            this.g = g;
            this.b = b;
            this.a = a;
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            this.a = (argb >>> 24) & 0xFF;
            this.r = (argb >>> 16) & 0xFF;
            this.g = (argb >>> 8) & 0xFF;
            this.b = argb & 0xFF;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            this.u = u;
            this.v = v;
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            this.lu = u;
            this.lv = v;
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            this.nx = x;
            this.ny = y;
            this.nz = z;
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }

        void finish() {
            this.flushPending();
        }

        private void flushPending() {
            if (!this.hasPending) {
                return;
            }
            this.hasPending = false;
            if (this.dst != null) {
                this.dst.addVertex(this.x, this.y, this.z)
                        .setColor(this.r, this.g, this.b, this.a)
                        .setUv(this.u, this.v)
                        .setUv2(this.lu, this.lv)
                        .setNormal(this.nx, this.ny, this.nz);
            }
        }

        void resetState() {
            this.hasPending = false;
            this.x = 0.0F;
            this.y = 0.0F;
            this.z = 0.0F;
            this.r = 255;
            this.g = 255;
            this.b = 255;
            this.a = 255;
            this.u = 0.0F;
            this.v = 0.0F;
            this.lu = 240;
            this.lv = 240;
            this.nx = 0.0F;
            this.ny = 1.0F;
            this.nz = 0.0F;
        }
    }

    /** 收集捕获中心附近可见活体实体至按皮肤贴图分桶的 {@link EngineVertexFormats#CAPTURE_BLOCK} 缓冲。 */
    public boolean captureNearby(ClientLevel level, Vec3 captureCenter, float partialTick) {
        if (this.capturing) {
            return false;
        }
        this.beginFrameBuckets();
        this.lastCapturedEntities = 0;
        if (level == null) {
            return this.finishFrameBuckets();
        }

        Minecraft mc = Minecraft.getInstance();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        AABB box = new AABB(
                captureCenter.x - MAX_ENTITY_RADIUS, captureCenter.y - MAX_ENTITY_RADIUS, captureCenter.z - MAX_ENTITY_RADIUS,
                captureCenter.x + MAX_ENTITY_RADIUS, captureCenter.y + MAX_ENTITY_RADIUS, captureCenter.z + MAX_ENTITY_RADIUS
        );

        this.scratchEntities.clear();
        for (Entity e : level.getEntities((Entity) null, box, ent -> ent instanceof LivingEntity && ent.isAlive() && !ent.isInvisible())) {
            this.scratchEntities.add((LivingEntity) e);
        }
        if (this.scratchEntities.isEmpty()) {
            return this.finishFrameBuckets();
        }

        this.scratchEntities.sort(Comparator.comparingDouble(e -> e.distanceToSqr(captureCenter)));
        int limit = Math.min(MAX_CAPTURED_ENTITIES, this.scratchEntities.size());

        this.capturing = true;
        try {
            for (int i = 0; i < limit; i++) {
                LivingEntity entity = this.scratchEntities.get(i);
                double ex = Mth.lerp(partialTick, entity.xOld, entity.getX()) - captureCenter.x;
                double ey = Mth.lerp(partialTick, entity.yOld, entity.getY()) - captureCenter.y;
                double ez = Mth.lerp(partialTick, entity.zOld, entity.getZ()) - captureCenter.z;
                if (ex * ex + ey * ey + ez * ez < 1.5) {
                    continue;
                }
                if (this.captureLivingEntity(dispatcher, entity, ex, ey, ez, partialTick)) {
                    this.lastCapturedEntities++;
                }
            }
        } finally {
            this.capturing = false;
        }

        return this.finishFrameBuckets();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private boolean captureLivingEntity(
            EntityRenderDispatcher dispatcher,
            LivingEntity entity,
            double rx, double ry, double rz,
            float partialTick
    ) {
        EntityRenderer<?, ?> rawRenderer = dispatcher.getRenderer(entity);
        if (!(rawRenderer instanceof LivingEntityRenderer livingRenderer)) {
            return false;
        }
        try {
            LivingEntityRenderState state = (LivingEntityRenderState) livingRenderer.createRenderState();
            livingRenderer.extractRenderState(entity, state, partialTick);
            Identifier tex = livingRenderer.getTextureLocation(state);
            if (tex == null) {
                return false;
            }
            Bucket bucket = this.getOrCreateBucket(tex);
            if (bucket == null) {
                return false;
            }

            EntityModel model = livingRenderer.getModel();
            int packedLight = dispatcher.getPackedLightCoords(entity, partialTick);
            if (packedLight <= 0) {
                packedLight = LightCoordsUtil.FULL_BRIGHT;
            }

            this.entityPose.pushPose();
            try {
                this.entityPose.setIdentity();
                this.entityPose.translate((float) rx, (float) ry, (float) rz);
                float scale = state.scale > 0.0F ? state.scale : 1.0F;
                this.entityPose.mulPose(Axis.YP.rotationDegrees(180.0F - state.bodyRot));
                this.entityPose.scale(-scale, -scale, scale);
                this.entityPose.translate(0.0F, -1.501F, 0.0F);

                model.resetPose();
                model.setupAnim(state);
                VertexConsumer vc = bucket.beginAndGet();
                model.renderToBuffer(this.entityPose, vc, packedLight, OverlayTexture.NO_OVERLAY);
                bucket.adapter.finish();
                return true;
            } finally {
                model.resetPose();
                while (!this.entityPose.isEmpty()) {
                    this.entityPose.popPose();
                }
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Nullable
    private Bucket getOrCreateBucket(Identifier tex) {
        Bucket bucket = this.buckets.get(tex);
        if (bucket != null) {
            return bucket;
        }
        if (this.buckets.size() >= MAX_TEXTURE_BUCKETS) {
            Identifier evictKey = null;
            int maxIdle = -1;
            for (Map.Entry<Identifier, Bucket> entry : this.buckets.entrySet()) {
                Bucket cand = entry.getValue();
                if (!cand.usedThisFrame && cand.idleFrames > maxIdle) {
                    maxIdle = cand.idleFrames;
                    evictKey = entry.getKey();
                }
            }
            if (evictKey == null) {
                return null;
            }
            Bucket evicted = this.buckets.remove(evictKey);
            if (evicted != null) {
                evicted.closeVbo();
            }
        }
        bucket = new Bucket(tex);
        this.buckets.put(tex, bucket);
        return bucket;
    }

    private boolean finishFrameBuckets() {
        boolean anyBaked = false;
        Iterator<Map.Entry<Identifier, Bucket>> it = this.buckets.entrySet().iterator();
        while (it.hasNext()) {
            Bucket b = it.next().getValue();
            if (b.usedThisFrame) {
                if (b.bakeToVbo()) {
                    anyBaked = true;
                }
            } else {
                b.idleFrames++;
                if (b.idleFrames > 60) {
                    b.closeVbo();
                    it.remove();
                }
            }
        }
        return anyBaked;
    }

    /** 将已烘焙的实体贴图桶绘制至当前绑定且开启了 {@code st_capture} 的立方体面。 */
    public void drawToCurrentFace(EngineShaderProgram captureShader, int lightTexId, Matrix4f viewMat, Matrix4f projMat) {
        if (this.buckets.isEmpty()) {
            return;
        }
        EngineGlState.disableCull();
        try {
            captureShader.safeGetUniform("CaptureParams").set(0.08F, 0.0F, 1.0F, 1.0F);
            EngineUniform offset = captureShader.CHUNK_OFFSET;
            if (offset != null) {
                offset.set(0.0F, 0.0F, 0.0F);
            }
            if (captureShader.MODEL_VIEW_MATRIX != null) {
                captureShader.MODEL_VIEW_MATRIX.set(viewMat);
            }
            if (captureShader.PROJECTION_MATRIX != null) {
                captureShader.PROJECTION_MATRIX.set(projMat);
            }
            captureShader.setSampler("Sampler1", lightTexId);

            for (Bucket b : this.buckets.values()) {
                if (!b.readyForDraw || b.vbo == null) {
                    continue;
                }
                int texId = EngineGlBackend.glTextureId(b.texture);
                if (texId <= 0) {
                    continue;
                }
                captureShader.setSampler("Sampler0", texId);
                b.vbo.bind();
                captureShader.apply();
                if (offset != null) {
                    offset.set(0.0F, 0.0F, 0.0F);
                    offset.upload();
                }
                b.vbo.draw();
                captureShader.clear();
                EngineVertexBuffer.unbind();
            }
        } catch (Throwable ignored) {
        } finally {
            EngineGlState.enableCull();
            GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
        }
    }

    private void beginFrameBuckets() {
        for (Bucket b : this.buckets.values()) {
            b.beginFrame();
        }
    }

    public int lastCapturedEntities() {
        return this.lastCapturedEntities;
    }

    public void destroy() {
        if (RenderSystem.isOnRenderThread()) {
            for (Bucket b : this.buckets.values()) {
                b.closeVbo();
            }
        }
        this.buckets.clear();
    }
}
