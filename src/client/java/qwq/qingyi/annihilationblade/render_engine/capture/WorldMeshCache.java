package qwq.qingyi.annihilationblade.render_engine.capture;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import qwq.qingyi.annihilationblade.AnnihilationBladeex;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineShaderProgram;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineUniform;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexBuffer;
import qwq.qingyi.annihilationblade.render_engine.gl.EngineVertexFormats;

/**
 * 世界捕获——自建 16³ 静态网格增量缓存（26.1.2 {@link ModelBlockRenderer} + {@link FluidRenderer} 适配版）。
 * <p>
 * <ul>
 *   <li>以 16³ {@link LevelChunkSection} 为粒度切分，跳过 {@code hasOnlyAir} 空段；</li>
 *   <li>硬半径上限 {@link #MESH_RADIUS_CAP} = 112 格，FNV-1a 64 位哈希脏检测 + 6 邻面封闭剔除；</li>
 *   <li>4ms/帧构建时间片预算，按距捕获中心由近及远优先消费脏队列，绝不造成帧率尖峰；</li>
 *   <li>独立双桶静态 {@link EngineVertexBuffer}（{@code OPAQUE} / {@code TRANS}，{@link EngineVertexFormats#CAPTURE_BLOCK}），
 *       坐标对齐段内局部 {@code [0..16)} 复用于 {@code st_capture} {@code ChunkOffset}。</li>
 * </ul>
 */
public final class WorldMeshCache {
    public static final int MESH_RADIUS_CAP = 112;
    public static final long BUILD_BUDGET_NANOS = 4_000_000L;
    private static final int RECHECK_SECTIONS_PER_FRAME = 20;
    private static final int MAX_CACHED_SECTIONS = 2400;

    private static final Direction[] DIRS = Direction.values();

    private static final class SectionEntry {
        final long key;
        final int secX;
        final int secY;
        final int secZ;
        long contentHash;
        boolean dirty = true;
        boolean evicted;
        boolean empty;
        int lastUsedFrame;
        @Nullable EngineVertexBuffer opaqueVbo;
        @Nullable EngineVertexBuffer transVbo;

        SectionEntry(long key, int secX, int secY, int secZ) {
            this.key = key;
            this.secX = secX;
            this.secY = secY;
            this.secZ = secZ;
        }

        void closeBuffers() {
            if (this.opaqueVbo != null) {
                this.opaqueVbo.close();
                this.opaqueVbo = null;
            }
            if (this.transVbo != null) {
                this.transVbo.close();
                this.transVbo = null;
            }
        }
    }

    /** 将流体 {@link VertexConsumer} 顶点安全归整写入 {@link EngineVertexFormats#CAPTURE_BLOCK}。 */
    private static final class FluidCaptureAdapter implements VertexConsumer {
        @Nullable private BufferBuilder dst;
        private boolean hasPending;
        private float x, y, z;
        private int r = 255, g = 255, b = 255, a = 255;
        private float u, v;
        private int lu = 240, lv = 240;
        private float nx, ny = 1.0F, nz;

        void setTarget(@Nullable BufferBuilder dst) {
            this.flushPending();
            this.dst = dst;
        }

        void finish() {
            this.flushPending();
        }

        void reset() {
            this.hasPending = false;
            this.dst = null;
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
    }

    private final Long2ObjectOpenHashMap<SectionEntry> entries = new Long2ObjectOpenHashMap<>(512);
    private final List<SectionEntry> dirtyQueue = new ArrayList<>(128);
    private final List<SectionEntry> recheckRing = new ArrayList<>(512);
    @Nullable private ByteBufferBuilder opaqueAlloc;
    @Nullable private ByteBufferBuilder transAlloc;
    private final BlockPos.MutableBlockPos mutPos = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos mutNeighbor = new BlockPos.MutableBlockPos();
    private final FluidCaptureAdapter fluidOpaqueAdapter = new FluidCaptureAdapter();
    private final FluidCaptureAdapter fluidTransAdapter = new FluidCaptureAdapter();

    private ClientLevel lastLevel;
    private int recheckCursor;
    private int frameSeq;
    private int bakedSectionCount;
    private int lastBuiltThisFrame;
    private float lastBuildMs;

    /** 推进一帧自建网格扫描与增量烘焙（严格遵守 4ms/帧构建时间片预算）。 */
    public boolean update(ClientLevel level, Vec3 captureCenter, float requestedRadius) {
        if (level == null) {
            return false;
        }
        if (level != this.lastLevel) {
            this.clear();
            this.lastLevel = level;
        }
        this.frameSeq++;
        long startNs = System.nanoTime();

        float radius = Math.min(Math.max(16.0F, requestedRadius), (float) MESH_RADIUS_CAP);
        double radiusSq = (radius + 14.0) * (radius + 14.0);

        double qx = Math.floor(captureCenter.x / 8.0) * 8.0 + 4.0;
        double qy = Math.floor(captureCenter.y / 8.0) * 8.0 + 4.0;
        double qz = Math.floor(captureCenter.z / 8.0) * 8.0 + 4.0;

        int secRad = (int) Math.ceil(radius / 16.0);
        int centerSx = SectionPos.blockToSectionCoord((int) Math.floor(qx));
        int centerSy = SectionPos.blockToSectionCoord((int) Math.floor(qy));
        int centerSz = SectionPos.blockToSectionCoord((int) Math.floor(qz));
        int minSecY = level.getMinSectionY();
        int maxSecY = level.getMaxSectionY();
        int minSy = Math.max(minSecY, centerSy - secRad);
        int maxSy = Math.min(maxSecY, centerSy + secRad);

        // 1. 发现捕获半径内新增的有效非空区块段
        for (int sx = centerSx - secRad; sx <= centerSx + secRad; sx++) {
            for (int sz = centerSz - secRad; sz <= centerSz + secRad; sz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(sx, sz, false);
                if (chunk == null) {
                    continue;
                }
                LevelChunkSection[] sections = chunk.getSections();
                for (int sy = minSy; sy <= maxSy; sy++) {
                    double dx = (sx * 16 + 8) - qx;
                    double dy = (sy * 16 + 8) - qy;
                    double dz = (sz * 16 + 8) - qz;
                    if (dx * dx + dy * dy + dz * dz > radiusSq) {
                        continue;
                    }
                    int idx = level.getSectionIndexFromSectionY(sy);
                    if (idx < 0 || idx >= sections.length) {
                        continue;
                    }
                    LevelChunkSection section = sections[idx];
                    long key = SectionPos.asLong(sx, sy, sz);
                    SectionEntry existing = this.entries.get(key);
                    if (section == null || section.hasOnlyAir()) {
                        if (existing != null && !existing.empty) {
                            existing.closeBuffers();
                            existing.empty = true;
                            existing.dirty = false;
                            existing.contentHash = 0L;
                        }
                        continue;
                    }
                    if (existing == null) {
                        SectionEntry created = new SectionEntry(key, sx, sy, sz);
                        created.lastUsedFrame = this.frameSeq;
                        this.entries.put(key, created);
                        this.recheckRing.add(created);
                        this.dirtyQueue.add(created);
                    } else {
                        existing.lastUsedFrame = this.frameSeq;
                        if (existing.empty) {
                            existing.empty = false;
                            existing.dirty = true;
                            this.dirtyQueue.add(existing);
                        }
                    }
                }
            }
        }

        // 2. 分帧轮询已有段的 FNV-1a 内容哈希
        int ringSize = this.recheckRing.size();
        int checks = Math.min(RECHECK_SECTIONS_PER_FRAME, ringSize);
        for (int i = 0; i < checks; i++) {
            if (this.recheckCursor >= ringSize) {
                this.recheckCursor = 0;
            }
            SectionEntry entry = this.recheckRing.get(this.recheckCursor++);
            if (entry.dirty || this.frameSeq - entry.lastUsedFrame > 120) {
                continue;
            }
            LevelChunk chunk = level.getChunkSource().getChunk(entry.secX, entry.secZ, false);
            if (chunk == null) {
                continue;
            }
            int idx = level.getSectionIndexFromSectionY(entry.secY);
            LevelChunkSection[] sections = chunk.getSections();
            if (idx < 0 || idx >= sections.length) {
                continue;
            }
            LevelChunkSection section = sections[idx];
            if (section == null || section.hasOnlyAir()) {
                if (!entry.empty) {
                    entry.closeBuffers();
                    entry.empty = true;
                    entry.contentHash = 0L;
                }
                continue;
            }
            long h = computeSectionHash(section);
            if (h != entry.contentHash) {
                entry.dirty = true;
                this.dirtyQueue.add(entry);
            }
        }

        // 3. 按距捕获中心由近及远消费脏队列（4ms/帧硬预算）
        int built = 0;
        if (!this.dirtyQueue.isEmpty()) {
            final double cx = captureCenter.x;
            final double cy = captureCenter.y;
            final double cz = captureCenter.z;
            this.dirtyQueue.sort(Comparator.comparingDouble(e -> {
                double dx = (e.secX * 16 + 8) - cx;
                double dy = (e.secY * 16 + 8) - cy;
                double dz = (e.secZ * 16 + 8) - cz;
                return dx * dx + dy * dy + dz * dz;
            }));

            Minecraft mc = Minecraft.getInstance();
            BlockStateModelSet blockModels = mc.getModelManager().getBlockStateModelSet();
            ModelBlockRenderer blockRenderer = new ModelBlockRenderer(true, true, mc.getBlockColors());
            FluidRenderer fluidRenderer = new FluidRenderer(mc.getModelManager().getFluidStateModelSet());

            int cursor = 0;
            while (cursor < this.dirtyQueue.size()) {
                if (built > 0 && (System.nanoTime() - startNs) >= BUILD_BUDGET_NANOS) {
                    break;
                }
                SectionEntry entry = this.dirtyQueue.get(cursor++);
                if (entry.evicted || !entry.dirty) {
                    continue;
                }
                this.bakeSection(level, blockModels, blockRenderer, fluidRenderer, entry);
                built++;
            }
            if (cursor >= this.dirtyQueue.size()) {
                this.dirtyQueue.clear();
            } else if (cursor > 0) {
                this.dirtyQueue.subList(0, cursor).clear();
            }
        }

        // 4. 回收保留半径外或长期未使用的段
        this.evictStaleSections(captureCenter, radiusSq * 1.45);

        int validCount = 0;
        for (SectionEntry e : this.entries.values()) {
            if (!e.empty && (e.opaqueVbo != null || e.transVbo != null)) {
                validCount++;
            }
        }
        this.bakedSectionCount = validCount;
        this.lastBuiltThisFrame = built;
        this.lastBuildMs = (System.nanoTime() - startNs) / 1_000_000.0F;
        return built > 0;
    }

    /** 将缓存的静态双桶 VBO 按 90° 单面视锥快速剔除后提交给已 apply 的 {@code st_capture} 着色器。 */
    public int renderFace(
            EngineShaderProgram captureShader,
            Vec3 captureCenter,
            float captureRadius,
            Vector3f faceForward,
            Vector3f faceRight,
            Vector3f faceUp,
            boolean translucentPass
    ) {
        EngineUniform chunkOffset = captureShader.CHUNK_OFFSET;
        double maxDistSq = (captureRadius + 15.0) * (captureRadius + 15.0);
        final float boxSphereR = 13.86F;
        final float frustumPad = boxSphereR * 1.42F;
        int drawn = 0;

        for (SectionEntry entry : this.entries.values()) {
            if (entry.empty) {
                continue;
            }
            EngineVertexBuffer vbo = translucentPass ? entry.transVbo : entry.opaqueVbo;
            if (vbo == null) {
                continue;
            }

            float relCx = (float) ((entry.secX * 16 + 8) - captureCenter.x);
            float relCy = (float) ((entry.secY * 16 + 8) - captureCenter.y);
            float relCz = (float) ((entry.secZ * 16 + 8) - captureCenter.z);
            if (relCx * relCx + relCy * relCy + relCz * relCz > maxDistSq) {
                continue;
            }

            float z = relCx * faceForward.x + relCy * faceForward.y + relCz * faceForward.z;
            if (z < -boxSphereR) {
                continue;
            }
            float x = Math.abs(relCx * faceRight.x + relCy * faceRight.y + relCz * faceRight.z);
            if (x > z + frustumPad) {
                continue;
            }
            float y = Math.abs(relCx * faceUp.x + relCy * faceUp.y + relCz * faceUp.z);
            if (y > z + frustumPad) {
                continue;
            }

            if (chunkOffset != null) {
                chunkOffset.set(
                        (float) (entry.secX * 16 - captureCenter.x),
                        (float) (entry.secY * 16 - captureCenter.y),
                        (float) (entry.secZ * 16 - captureCenter.z)
                );
                chunkOffset.upload();
            }
            vbo.bind();
            vbo.draw();
            drawn++;
        }
        return drawn;
    }

    private void bakeSection(
            ClientLevel level,
            BlockStateModelSet blockModels,
            ModelBlockRenderer blockRenderer,
            FluidRenderer fluidRenderer,
            SectionEntry entry
    ) {
        if (entry.evicted) {
            return;
        }
        entry.dirty = false;
        LevelChunk chunk = level.getChunkSource().getChunk(entry.secX, entry.secZ, false);
        if (chunk == null) {
            return;
        }
        int idx = level.getSectionIndexFromSectionY(entry.secY);
        LevelChunkSection[] sections = chunk.getSections();
        if (idx < 0 || idx >= sections.length) {
            return;
        }
        LevelChunkSection section = sections[idx];
        if (section == null || section.hasOnlyAir()) {
            entry.closeBuffers();
            entry.empty = true;
            entry.contentHash = 0L;
            return;
        }

        entry.contentHash = computeSectionHash(section);
        entry.empty = false;

        int baseX = entry.secX << 4;
        int baseY = entry.secY << 4;
        int baseZ = entry.secZ << 4;

        final BufferBuilder[] builders = new BufferBuilder[2]; // 0=opaque, 1=translucent

        BlockQuadOutput quadOutput = (ox, oy, oz, quad, instance) -> {
            boolean isTrans = quad.materialInfo().layer() == ChunkSectionLayer.TRANSLUCENT;
            BufferBuilder target = getOrCreateBuilder(builders, isTrans);
            Direction dir = quad.direction();
            float nx = dir != null ? dir.getStepX() : 0.0F;
            float ny = dir != null ? dir.getStepY() : 1.0F;
            float nz = dir != null ? dir.getStepZ() : 0.0F;
            int lightEmission = quad.materialInfo().lightEmission();
            for (int v = 0; v < 4; v++) {
                Vector3fc p = quad.position(v);
                long packedUv = quad.packedUV(v);
                int argb = instance.getColor(v);
                int light = lightEmission > 0
                        ? instance.getLightCoordsWithEmission(v, lightEmission)
                        : instance.getLightCoords(v);
                target.addVertex(ox + p.x(), oy + p.y(), oz + p.z())
                        .setColor((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF)
                        .setUv(UVPair.unpackU(packedUv), UVPair.unpackV(packedUv))
                        .setLight(light)
                        .setNormal(nx, ny, nz);
            }
        };

        FluidRenderer.Output fluidOutput = layer -> {
            boolean isTrans = (layer == ChunkSectionLayer.TRANSLUCENT);
            BufferBuilder target = getOrCreateBuilder(builders, isTrans);
            FluidCaptureAdapter adapter = isTrans ? this.fluidTransAdapter : this.fluidOpaqueAdapter;
            adapter.setTarget(target);
            return adapter;
        };

        try {
            for (int ly = 0; ly < 16; ly++) {
                int wy = baseY + ly;
                for (int lz = 0; lz < 16; lz++) {
                    int wz = baseZ + lz;
                    for (int lx = 0; lx < 16; lx++) {
                        BlockState state = section.getBlockState(lx, ly, lz);
                        FluidState fluid = section.getFluidState(lx, ly, lz);
                        if (state.isAir() && fluid.isEmpty()) {
                            continue;
                        }
                        int wx = baseX + lx;
                        this.mutPos.set(wx, wy, wz);

                        if (fluid.isEmpty() && this.isEnclosed(level, wx, wy, wz)) {
                            continue;
                        }

                        if (!fluid.isEmpty()) {
                            fluidRenderer.tesselate(level, this.mutPos, fluidOutput, state, fluid);
                            this.fluidOpaqueAdapter.finish();
                            this.fluidTransAdapter.finish();
                        }

                        if (state.getRenderShape() == RenderShape.MODEL) {
                            BlockStateModel model = blockModels.get(state);
                            if (model != null) {
                                blockRenderer.tesselateBlock(
                                        quadOutput,
                                        (float) lx, (float) ly, (float) lz,
                                        level, this.mutPos, state, model,
                                        state.getSeed(this.mutPos)
                                );
                            }
                        }
                    }
                }
            }

            this.fluidOpaqueAdapter.finish();
            this.fluidTransAdapter.finish();

            BufferBuilder doneOpaque = builders[0];
            builders[0] = null;
            entry.opaqueVbo = uploadOrRelease(entry.opaqueVbo, doneOpaque);

            BufferBuilder doneTrans = builders[1];
            builders[1] = null;
            entry.transVbo = uploadOrRelease(entry.transVbo, doneTrans);
            if (entry.opaqueVbo == null && entry.transVbo == null) {
                entry.empty = true;
            }
        } catch (Throwable throwable) {
            AnnihilationBladeex.LOGGER.warn(
                    "[Stellaris WorldMeshCache] Failed baking section ({},{},{}): {}",
                    entry.secX, entry.secY, entry.secZ, throwable.toString()
            );
        } finally {
            this.fluidOpaqueAdapter.reset();
            this.fluidTransAdapter.reset();
            releaseStrayBuilder(builders[0], this.opaqueAlloc);
            releaseStrayBuilder(builders[1], this.transAlloc);
        }
    }

    private BufferBuilder getOrCreateBuilder(BufferBuilder[] builders, boolean translucent) {
        int slot = translucent ? 1 : 0;
        BufferBuilder b = builders[slot];
        if (b == null) {
            if (translucent) {
                if (this.transAlloc == null) {
                    this.transAlloc = new ByteBufferBuilder(65536);
                }
                b = new BufferBuilder(this.transAlloc, Mode.QUADS, EngineVertexFormats.CAPTURE_BLOCK);
            } else {
                if (this.opaqueAlloc == null) {
                    this.opaqueAlloc = new ByteBufferBuilder(262144);
                }
                b = new BufferBuilder(this.opaqueAlloc, Mode.QUADS, EngineVertexFormats.CAPTURE_BLOCK);
            }
            builders[slot] = b;
        }
        return b;
    }

    private boolean isEnclosed(ClientLevel level, int wx, int wy, int wz) {
        for (int i = 0; i < DIRS.length; i++) {
            Direction d = DIRS[i];
            this.mutNeighbor.set(wx + d.getStepX(), wy + d.getStepY(), wz + d.getStepZ());
            BlockState neighbor = level.getBlockState(this.mutNeighbor);
            if (!neighbor.isSolidRender()) {
                return false;
            }
        }
        return true;
    }

    private static long computeSectionHash(LevelChunkSection section) {
        long hash = 0xcbf29ce484222325L;
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState state = section.getBlockState(x, y, z);
                    if (!state.isAir()) {
                        long packed = (((long) ((y << 8) | (z << 4) | x)) << 20) ^ (long) Block.getId(state);
                        hash ^= packed;
                        hash *= 0x100000001b3L;
                    }
                }
            }
        }
        return hash;
    }

    @Nullable
    private static EngineVertexBuffer uploadOrRelease(@Nullable EngineVertexBuffer existing, @Nullable BufferBuilder builder) {
        if (builder == null) {
            if (existing != null) {
                existing.close();
            }
            return null;
        }
        MeshData rendered = builder.build();
        if (rendered == null) {
            if (existing != null) {
                existing.close();
            }
            return null;
        }
        EngineVertexBuffer target = existing != null ? existing : new EngineVertexBuffer();
        target.bind();
        target.upload(rendered);
        EngineVertexBuffer.unbind();
        return target;
    }

    private static void releaseStrayBuilder(@Nullable BufferBuilder builder, @Nullable ByteBufferBuilder alloc) {
        if (builder != null) {
            try {
                MeshData stray = builder.build();
                if (stray != null) {
                    stray.close();
                }
            } catch (Throwable ignored) {
            }
        }
        if (alloc != null) {
            alloc.discard();
        }
    }

    private void evictStaleSections(Vec3 center, double farSq) {
        boolean removedAny = false;
        ObjectIterator<Long2ObjectMap.Entry<SectionEntry>> it = this.entries.long2ObjectEntrySet().iterator();
        while (it.hasNext()) {
            SectionEntry e = it.next().getValue();
            double dx = (e.secX * 16 + 8) - center.x;
            double dy = (e.secY * 16 + 8) - center.y;
            double dz = (e.secZ * 16 + 8) - center.z;
            if (this.frameSeq - e.lastUsedFrame > 180 || dx * dx + dy * dy + dz * dz > farSq) {
                e.closeBuffers();
                e.evicted = true;
                e.dirty = false;
                it.remove();
                removedAny = true;
            }
        }
        if (this.entries.size() > MAX_CACHED_SECTIONS) {
            List<SectionEntry> overflow = new ArrayList<>(this.entries.values());
            overflow.sort((a, b) -> {
                int cmp = Integer.compare(a.lastUsedFrame, b.lastUsedFrame);
                if (cmp != 0) {
                    return cmp;
                }
                double adx = (a.secX * 16 + 8) - center.x;
                double ady = (a.secY * 16 + 8) - center.y;
                double adz = (a.secZ * 16 + 8) - center.z;
                double bdx = (b.secX * 16 + 8) - center.x;
                double bdy = (b.secY * 16 + 8) - center.y;
                double bdz = (b.secZ * 16 + 8) - center.z;
                return Double.compare(bdx * bdx + bdy * bdy + bdz * bdz, adx * adx + ady * ady + adz * adz);
            });
            int excess = this.entries.size() - MAX_CACHED_SECTIONS;
            for (int i = 0; i < excess && i < overflow.size(); i++) {
                SectionEntry victim = overflow.get(i);
                victim.closeBuffers();
                victim.evicted = true;
                victim.dirty = false;
                this.entries.remove(victim.key);
                removedAny = true;
            }
        }
        if (removedAny) {
            this.dirtyQueue.removeIf(e -> e.evicted);
            this.recheckRing.clear();
            this.recheckRing.addAll(this.entries.values());
            this.recheckCursor = 0;
        }
    }

    public int bakedSectionCount() { return this.bakedSectionCount; }
    public int dirtyQueueSize() { return this.dirtyQueue.size(); }
    public int lastBuiltThisFrame() { return this.lastBuiltThisFrame; }
    public float lastBuildMs() { return this.lastBuildMs; }

    public void clear() {
        if (!this.entries.isEmpty()) {
            if (RenderSystem.isOnRenderThread()) {
                for (SectionEntry entry : this.entries.values()) {
                    entry.evicted = true;
                    entry.dirty = false;
                    entry.closeBuffers();
                }
            }
            this.entries.clear();
        }
        if (this.opaqueAlloc != null) {
            this.opaqueAlloc.close();
            this.opaqueAlloc = null;
        }
        if (this.transAlloc != null) {
            this.transAlloc.close();
            this.transAlloc = null;
        }
        this.dirtyQueue.clear();
        this.recheckRing.clear();
        this.recheckCursor = 0;
        this.bakedSectionCount = 0;
        this.lastBuiltThisFrame = 0;
        this.lastBuildMs = 0.0F;
        this.lastLevel = null;
    }
}
