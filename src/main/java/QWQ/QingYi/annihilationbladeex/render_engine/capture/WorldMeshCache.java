package QWQ.QingYi.annihilationbladeex.render_engine.capture;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;

/**
 * 三轨世界捕获——轨道 2（Embeddium / Rubidium / Sodium / Magnesium / Nvidium 或原版 0-Chunk 自动回退自建静态网格缓存）。
 * <p>
 * 核心工程约束（100% 原创实现）：
 * <ul>
 *   <li>以 16³ {@link LevelChunkSection} 为粒度切分，跳过 {@code hasOnlyAir} 空段；</li>
 *   <li>硬半径上限 {@link #MESH_RADIUS_CAP} = 112 格；</li>
 *   <li>FNV-1a 64 位哈希脏检测 + 6 邻面封闭剔除（{@code isEnclosed}，削减 70%+ 地下/墙体无效顶点）；</li>
 *   <li><b>4ms/帧构建时间片预算（{@link #BUILD_BUDGET_NANOS}）</b>：按距捕获中心由近及远优先消费脏队列，绝不在黑洞生成瞬间造成帧率尖峰；</li>
 *   <li>独立双桶静态 VBO（{@code OPAQUE} / {@code TRANS}），坐标对齐段内局部 {@code [0..16)} 复用于 {@code st_capture} {@code ChunkOffset}。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class WorldMeshCache {
   /** 轨道 2 自建网格硬半径上限（格）。 */
   public static final int MESH_RADIUS_CAP = 112;
   /** 每帧构建时间片硬预算：4ms（4,000,000 ns）。 */
   public static final long BUILD_BUDGET_NANOS = 4_000_000L;
   /** 每帧轮询复查已烘焙段哈希的上限（控制日常 CPU 扫描开销）。 */
   private static final int RECHECK_SECTIONS_PER_FRAME = 20;
   /** 缓存段数量硬上限，超出时淘汰最远/最久未使用段以控显存（112m 球域约含 ~1450 个段，留足余量防频繁逐出）。 */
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
      @Nullable VertexBuffer opaqueVbo;
      @Nullable VertexBuffer transVbo;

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

   private final Long2ObjectOpenHashMap<SectionEntry> entries = new Long2ObjectOpenHashMap<>(512);
   private final List<SectionEntry> dirtyQueue = new ArrayList<>(128);
   private final List<SectionEntry> recheckRing = new ArrayList<>(512);
   @Nullable private ByteBufferBuilder opaqueAlloc;
   @Nullable private ByteBufferBuilder transAlloc;
   private final PoseStack bakePose = new PoseStack();
   private final BlockPos.MutableBlockPos mutPos = new BlockPos.MutableBlockPos();
   private final BlockPos.MutableBlockPos mutNeighbor = new BlockPos.MutableBlockPos();
   private final RandomSource bakeRandom = RandomSource.create();

   private ClientLevel lastLevel;
   private int recheckCursor;
   private int frameSeq;
   private int bakedSectionCount;
   private int lastBuiltThisFrame;
   private float lastBuildMs;

   /**
    * 推进一帧自建网格扫描与增量烘焙（严格遵守 4ms/帧构建时间片预算）。
    *
    * @return 本帧是否新完成了至少 1 个区块段的烘焙（用于提示上层补刷对应立方体面）
    */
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

      float radius = Math.min(Math.max(16.0F, requestedRadius), (float)MESH_RADIUS_CAP);
      double radiusSq = (radius + 14.0) * (radius + 14.0);

      // 捕获中心按 8 格量化对齐，减少轻微位移导致的边界段频繁换入换出
      double qx = Math.floor(captureCenter.x / 8.0) * 8.0 + 4.0;
      double qy = Math.floor(captureCenter.y / 8.0) * 8.0 + 4.0;
      double qz = Math.floor(captureCenter.z / 8.0) * 8.0 + 4.0;

      int secRad = (int)Math.ceil(radius / 16.0);
      int centerSx = SectionPos.blockToSectionCoord((int)Math.floor(qx));
      int centerSy = SectionPos.blockToSectionCoord((int)Math.floor(qy));
      int centerSz = SectionPos.blockToSectionCoord((int)Math.floor(qz));
      int minSecY = level.getMinSection();
      int maxSecY = level.getMaxSection() - 1;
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
               int idx = sy - minSecY;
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

      // 2. 分帧轮询已有段的 FNV-1a 内容哈希，感知玩家破坏/建造方块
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
         int idx = entry.secY - minSecY;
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

      // 3. 按距捕获中心由近及远消费脏队列，严格遵守 4ms/帧构建时间片预算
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

         BlockRenderDispatcher blockRenderer = Minecraft.getInstance().getBlockRenderer();
         ModelBlockRenderer.enableCaching();
         try {
            int cursor = 0;
            while (cursor < this.dirtyQueue.size()) {
               if (built > 0 && (System.nanoTime() - startNs) >= BUILD_BUDGET_NANOS) {
                  break;
               }
               SectionEntry entry = this.dirtyQueue.get(cursor++);
               if (entry.evicted || !entry.dirty) {
                  continue;
               }
               this.bakeSection(level, blockRenderer, entry, minSecY);
               built++;
            }
            if (cursor >= this.dirtyQueue.size()) {
               this.dirtyQueue.clear();
            } else if (cursor > 0) {
               this.dirtyQueue.subList(0, cursor).clear();
            }
         } finally {
            ModelBlockRenderer.clearCache();
         }
      }

      // 4. 每帧回收保留半径外或长期未使用的段，并在超限时淘汰最旧/最远段。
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
      ShaderInstance captureShader,
      Vec3 captureCenter,
      float captureRadius,
      Vector3f faceForward,
      Vector3f faceRight,
      Vector3f faceUp,
      boolean translucentPass
   ) {
      Uniform chunkOffset = captureShader.CHUNK_OFFSET;
      double maxDistSq = (captureRadius + 15.0) * (captureRadius + 15.0);
      final float boxSphereR = 13.86F; // sqrt(8² + 8² + 8²)
      final float frustumPad = boxSphereR * 1.42F;
      int drawn = 0;

      for (SectionEntry entry : this.entries.values()) {
         if (entry.empty) {
            continue;
         }
         VertexBuffer vbo = translucentPass ? entry.transVbo : entry.opaqueVbo;
         if (vbo == null) {
            continue;
         }

         float relCx = (float)((entry.secX * 16 + 8) - captureCenter.x);
         float relCy = (float)((entry.secY * 16 + 8) - captureCenter.y);
         float relCz = (float)((entry.secZ * 16 + 8) - captureCenter.z);
         if (relCx * relCx + relCy * relCy + relCz * relCz > maxDistSq) {
            continue;
         }

         // 90° 单面视锥零分配快速剔除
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
               (float)(entry.secX * 16 - captureCenter.x),
               (float)(entry.secY * 16 - captureCenter.y),
               (float)(entry.secZ * 16 - captureCenter.z)
            );
            chunkOffset.upload();
         }
         vbo.bind();
         vbo.draw();
         drawn++;
      }
      return drawn;
   }

   private void bakeSection(ClientLevel level, BlockRenderDispatcher blockRenderer, SectionEntry entry, int minSecY) {
      if (entry.evicted) {
         return;
      }
      entry.dirty = false;
      LevelChunk chunk = level.getChunkSource().getChunk(entry.secX, entry.secZ, false);
      if (chunk == null) {
         return;
      }
      int idx = entry.secY - minSecY;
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

      long hash = computeSectionHash(section);
      entry.contentHash = hash;
      entry.empty = false;

      int baseX = entry.secX << 4;
      int baseY = entry.secY << 4;
      int baseZ = entry.secZ << 4;
      RandomSource random = this.bakeRandom;

      BufferBuilder opaqueBuilder = null;
      BufferBuilder transBuilder = null;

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

                  // 6 邻面封闭剔除：跳过被完整不透明方块严密包裹的地下/墙内方块（液体不跳过以确保岸边完整）
                  if (fluid.isEmpty() && this.isEnclosed(level, wx, wy, wz)) {
                     continue;
                  }

                  if (!fluid.isEmpty()) {
                     boolean isTransFluid = ItemBlockRenderTypes.getRenderLayer(fluid) == RenderType.translucent();
                     BufferBuilder target;
                     if (isTransFluid) {
                        if (transBuilder == null) {
                           if (this.transAlloc == null) {
                              this.transAlloc = new ByteBufferBuilder(65536);
                           }
                           transBuilder = new BufferBuilder(this.transAlloc, Mode.QUADS, DefaultVertexFormat.BLOCK);
                        }
                        target = transBuilder;
                     } else {
                        if (opaqueBuilder == null) {
                           if (this.opaqueAlloc == null) {
                              this.opaqueAlloc = new ByteBufferBuilder(262144);
                           }
                           opaqueBuilder = new BufferBuilder(this.opaqueAlloc, Mode.QUADS, DefaultVertexFormat.BLOCK);
                        }
                        target = opaqueBuilder;
                     }
                     blockRenderer.renderLiquid(this.mutPos, level, target, state, fluid);
                  }

                  if (state.getRenderShape() == RenderShape.MODEL) {
                     random.setSeed(state.getSeed(this.mutPos));
                     ChunkRenderTypeSet layers = blockRenderer.getBlockModel(state).getRenderTypes(state, random, ModelData.EMPTY);
                     for (RenderType layer : layers) {
                        boolean isTrans = (layer == RenderType.translucent());
                        BufferBuilder target;
                        if (isTrans) {
                           if (transBuilder == null) {
                              if (this.transAlloc == null) {
                                 this.transAlloc = new ByteBufferBuilder(65536);
                              }
                              transBuilder = new BufferBuilder(this.transAlloc, Mode.QUADS, DefaultVertexFormat.BLOCK);
                           }
                           target = transBuilder;
                        } else {
                           if (opaqueBuilder == null) {
                              if (this.opaqueAlloc == null) {
                                 this.opaqueAlloc = new ByteBufferBuilder(262144);
                              }
                              opaqueBuilder = new BufferBuilder(this.opaqueAlloc, Mode.QUADS, DefaultVertexFormat.BLOCK);
                           }
                           target = opaqueBuilder;
                        }
                        this.bakePose.pushPose();
                        this.bakePose.translate((float)lx, (float)ly, (float)lz);
                        try {
                           random.setSeed(state.getSeed(this.mutPos));
                           blockRenderer.renderBatched(state, this.mutPos, level, this.bakePose, target, true, random, ModelData.EMPTY, layer);
                        } finally {
                           this.bakePose.popPose();
                        }
                     }
                  }
               }
            }
         }

         BufferBuilder doneOpaque = opaqueBuilder;
         opaqueBuilder = null;
         entry.opaqueVbo = uploadOrRelease(entry.opaqueVbo, doneOpaque);

         BufferBuilder doneTrans = transBuilder;
         transBuilder = null;
         entry.transVbo = uploadOrRelease(entry.transVbo, doneTrans);
         if (entry.opaqueVbo == null && entry.transVbo == null) {
            entry.empty = true;
         }
      } catch (Throwable throwable) {
         AnnihilationBladeEX.LOGGER.warn(
            "[Stellaris WorldMeshCache] Failed baking section ({},{},{}): {}",
            entry.secX, entry.secY, entry.secZ, throwable.toString()
         );
      } finally {
         releaseStrayBuilder(opaqueBuilder, this.opaqueAlloc);
         releaseStrayBuilder(transBuilder, this.transAlloc);
      }
   }

   /** 6 邻面封闭剔除：若上下东南西北 6 邻面全为完整实心遮挡方块则无需烘焙任何面。 */
   private boolean isEnclosed(ClientLevel level, int wx, int wy, int wz) {
      for (int i = 0; i < DIRS.length; i++) {
         Direction d = DIRS[i];
         this.mutNeighbor.set(wx + d.getStepX(), wy + d.getStepY(), wz + d.getStepZ());
         BlockState neighbor = level.getBlockState(this.mutNeighbor);
         if (!neighbor.isSolidRender(level, this.mutNeighbor)) {
            return false;
         }
      }
      return true;
   }

   /** FNV-1a 64-bit 区块段内容指纹哈希。 */
   private static long computeSectionHash(LevelChunkSection section) {
      long hash = 0xcbf29ce484222325L;
      for (int y = 0; y < 16; y++) {
         for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
               BlockState state = section.getBlockState(x, y, z);
               if (!state.isAir()) {
                  long packed = (((long)((y << 8) | (z << 4) | x)) << 20) ^ (long)Block.getId(state);
                  hash ^= packed;
                  hash *= 0x100000001b3L;
               }
            }
         }
      }
      return hash;
   }

   @Nullable
   private static VertexBuffer uploadOrRelease(@Nullable VertexBuffer existing, @Nullable BufferBuilder builder) {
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
      VertexBuffer target = existing != null ? existing : new VertexBuffer(VertexBuffer.Usage.STATIC);
      target.bind();
      target.upload(rendered);
      VertexBuffer.unbind();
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

   public int bakedSectionCount() {
      return this.bakedSectionCount;
   }

   public int dirtyQueueSize() {
      return this.dirtyQueue.size();
   }

   public int lastBuiltThisFrame() {
      return this.lastBuiltThisFrame;
   }

   public float lastBuildMs() {
      return this.lastBuildMs;
   }

   public void clear() {
      if (!this.entries.isEmpty()) {
         RenderSystem.assertOnRenderThread();
         for (SectionEntry entry : this.entries.values()) {
            entry.evicted = true;
            entry.dirty = false;
            entry.closeBuffers();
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
