package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.model.data.ModelData;

/**
 * D3 砸地波前地形射线采样器、方块面图集缓存与碎屑粒子辅助。
 * <p>
 * 负责沿外缘径向射线步进采集地表方块（支持上下 1 格爬坡、撞 2 格高墙或断崖截断），
 * 并按距冲击中心由近及远排序，供 {@link NightfallFractureBlocks} 分帧物化。
 */
@OnlyIn(Dist.CLIENT)
final class NightfallFractureWaveSampler {
   /** 延迟径向波前节点：按距中心由近及远分帧物化，确保大半径冲击圆环连续且受单帧预算约束。 */
   record PendingNode(
      int x, int y, int z,
      float distFromCenter,
      float radiusRef,
      float outX, float outZ,
      float liftStrength,
      float formState01,
      int lifeTicks,
      float scaleXZ,
      boolean sparseCore
   ) {
   }

   /** 缓存的方块顶面与侧面图集 UV 及生物群系着色标志。 */
   record BlockFaceSprites(
      float topU0, float topV0, float topU1, float topV1,
      float sideU0, float sideV0, float sideU1, float sideV1,
      boolean usesTint,
      boolean tintTopOnly
   ) {
   }

   private final IdentityHashMap<BlockState, BlockFaceSprites> spriteCache = new IdentityHashMap<>(256);
   private final RandomSource queryRandom = RandomSource.create(42L);
   private final BlockPos.MutableBlockPos scanPos = new BlockPos.MutableBlockPos();

   void clearSpriteCache() {
      this.spriteCache.clear();
   }

   /** 采集圆形砸地冲击范围内的可达地表节点并按距中心由近及远排序。 */
   List<PendingNode> collectCraterNodes(
      ClientLevel level,
      Vec3 center,
      float radius,
      float liftStrength,
      float formState01,
      int lifeTicks,
      boolean hasCraterParallax
   ) {
      int xFrom = Mth.floor(center.x - radius);
      int xTo = Mth.ceil(center.x + radius);
      int zFrom = Mth.floor(center.z - radius);
      int zTo = Mth.ceil(center.z + radius);
      LongOpenHashSet visited = new LongOpenHashSet(Math.min(1024, (int)(radius * radius * 4.0F)));
      List<PendingNode> nodes = new ArrayList<>(Math.min(1024, (int)(radius * radius * 3.5F)));

      int stride = Math.max(1, (xTo - xFrom) > 36 ? 2 : 1);
      for (int edgeZ = zFrom; edgeZ <= zTo; edgeZ += stride) {
         int xStep = (edgeZ == zFrom || edgeZ == zTo) ? stride : Math.max(1, xTo - xFrom);
         for (int edgeX = xFrom; edgeX <= xTo; edgeX += xStep) {
            traceShockwaveRay(
               level, center, edgeX, edgeZ, radius, liftStrength, formState01, lifeTicks, hasCraterParallax, visited, nodes
            );
         }
      }
      nodes.sort(Comparator.comparingDouble(PendingNode::distFromCenter));
      return nodes;
   }

   /** 采集沿前进方向弧形推进的犁沟/浪墙地表节点并按沿程由近及远排序。 */
   List<PendingNode> collectStripNodes(
      ClientLevel level,
      Vec3 origin,
      float fx, float fz,
      float length,
      float halfWidth,
      float liftStrength,
      float formState01,
      int lifeTicks,
      float blockScaleXZ
   ) {
      float rx = -fz;
      float rz = fx;
      int baseY = Mth.floor(origin.y);
      float step = Math.max(1.0F, blockScaleXZ * 0.92F);
      LongOpenHashSet visited = new LongOpenHashSet(512);
      List<PendingNode> nodes = new ArrayList<>(512);

      for (float along = 0.8F; along <= length; along += step) {
         float alongNorm = along / Math.max(1.0F, length);
         for (float side = -halfWidth; side <= halfWidth; side += step) {
            float sideNorm = Math.abs(side) / Math.max(0.5F, halfWidth);
            float curvedAlong = along - sideNorm * sideNorm * 1.8F;
            if (curvedAlong < 0.4F) {
               continue;
            }
            int wx = Mth.floor(origin.x + fx * curvedAlong + rx * side);
            int wz = Mth.floor(origin.z + fz * curvedAlong + rz * side);
            BlockPos surface = findSurfaceBlock(level, wx, baseY, wz);
            if (surface == null || !visited.add(surface.asLong())) {
               continue;
            }
            float sideSign = side >= 0.0F ? 1.0F : -1.0F;
            float ox = rx * sideSign * 0.86F + fx * 0.51F;
            float oz = rz * sideSign * 0.86F + fz * 0.51F;
            float oLen = Mth.sqrt(ox * ox + oz * oz);
            if (oLen > 1.0E-4F) {
               ox /= oLen;
               oz /= oLen;
            }
            boolean isCenterTrench = sideNorm < 0.34F;
            nodes.add(new PendingNode(
               surface.getX(), surface.getY(), surface.getZ(),
               curvedAlong, Math.max(halfWidth, 3.0F),
               ox, oz,
               liftStrength * (0.85F + 0.30F * (1.0F - alongNorm * 0.4F)),
               formState01,
               lifeTicks,
               blockScaleXZ,
               isCenterTrench
            ));
         }
      }
      nodes.sort(Comparator.comparingDouble(PendingNode::distFromCenter));
      return nodes;
   }

   /** 沿中心到外缘格点的单条射线做地形步进采样。 */
   private void traceShockwaveRay(
      ClientLevel level,
      Vec3 center,
      int edgeX,
      int edgeZ,
      float radius,
      float liftStrength,
      float formState01,
      int lifeTicks,
      boolean hasCraterParallax,
      LongOpenHashSet visited,
      List<PendingNode> outNodes
   ) {
      double dxDir = edgeX - center.x + 0.1D;
      double dzDir = edgeZ - center.z;
      double dirLen = Math.hypot(dxDir, dzDir);
      if (dirLen < 1.0E-5D) {
         return;
      }
      double endX = center.x + (dxDir / dirLen) * radius;
      double endZ = center.z + (dzDir / dirLen) * radius;

      int xMin = Math.min(Mth.floor(center.x), edgeX);
      int xMax = Math.max(Mth.floor(center.x), edgeX);
      int zMin = Math.min(Mth.floor(center.z), edgeZ);
      int zMax = Math.max(Mth.floor(center.z), edgeZ);

      List<long[]> rayCells = new ArrayList<>(Math.max(8, (int)radius + 2));
      for (int gz = zMin; gz <= zMax; gz++) {
         for (int gx = xMin; gx <= xMax; gx++) {
            if (isCellOverlapSegment(gx, gz, center.x, center.z, endX, endZ)) {
               double d2 = (gx + 0.5D - center.x) * (gx + 0.5D - center.x) + (gz + 0.5D - center.z) * (gz + 0.5D - center.z);
               rayCells.add(new long[]{gx, gz, Double.doubleToRawLongBits(d2)});
            }
         }
      }
      rayCells.sort(Comparator.comparingDouble(a -> Double.longBitsToDouble(a[2])));

      int curY = Mth.floor(center.y);
      int minBuildY = level.getMinBuildHeight() + 1;
      for (int i = 0; i < rayCells.size(); i++) {
         int gx = (int)rayCells.get(i)[0];
         int gz = (int)rayCells.get(i)[1];
         this.scanPos.set(gx, curY, gz);
         BlockState bs = level.getBlockState(this.scanPos);

         this.scanPos.set(gx, curY + 1, gz);
         BlockState above = level.getBlockState(this.scanPos);
         if (canTransferShockWave(level, this.scanPos, above)) {
            this.scanPos.set(gx, curY + 2, gz);
            BlockState above2 = level.getBlockState(this.scanPos);
            if (!canTransferShockWave(level, this.scanPos, above2)) {
               curY++;
               bs = above;
            } else {
               break;
            }
         } else {
            this.scanPos.set(gx, curY, gz);
            if (!canTransferShockWave(level, this.scanPos, bs)) {
               if (curY - 1 <= minBuildY) {
                  break;
               }
               this.scanPos.set(gx, curY - 1, gz);
               BlockState below = level.getBlockState(this.scanPos);
               if (canTransferShockWave(level, this.scanPos, below)) {
                  curY--;
                  bs = below;
               } else {
                  break;
               }
            }
         }

         double bx = gx + 0.5D;
         double bz = gz + 0.5D;
         double rx = bx - center.x;
         double rz = bz - center.z;
         float dist = (float)Math.hypot(rx, rz);
         // 按方位角施加不规则破口半径扰动，使外轮廓呈自然锯齿而非圆规正圆
         float ang = (float)Math.atan2(rz, rx);
         float rimJitter = 0.88F + 0.14F * Mth.sin(ang * 5.0F + 0.7F) + 0.08F * Mth.cos(ang * 9.0F - 1.3F);
         float effRadius = radius * rimJitter;
         if (dist > effRadius || dist < 0.35F) {
            continue;
         }
         if (!visited.add(BlockPos.asLong(gx, curY, gz))) {
            continue;
         }

         float outX = (float)(rx / Math.max(dist, 0.01F));
         float outZ = (float)(rz / Math.max(dist, 0.01F));
         float radialNorm = Mth.clamp(dist / Math.max(0.5F, effRadius), 0.0F, 1.0F);
         boolean sparseCore = hasCraterParallax && radialNorm < 0.42F;
         float scale = (radius > 14.0F && dist > 10.0F) ? 1.45F : 1.0F;
         outNodes.add(new PendingNode(
            gx, curY, gz, dist, effRadius, outX, outZ, liftStrength, formState01, lifeTicks, scale, sparseCore
         ));
      }
   }

   @Nullable
   BlockPos findSurfaceBlock(ClientLevel level, int x, int approxY, int z) {
      int minY = level.getMinBuildHeight() + 1;
      for (int dy = 2; dy >= -4; dy--) {
         int y = approxY + dy;
         if (y <= minY) {
            continue;
         }
         this.scanPos.set(x, y, z);
         BlockState st = level.getBlockState(this.scanPos);
         if (!canTransferShockWave(level, this.scanPos, st)) {
            continue;
         }
         this.scanPos.set(x, y + 1, z);
         BlockState above = level.getBlockState(this.scanPos);
         if (canTransferShockWave(level, this.scanPos, above)) {
            continue;
         }
         return new BlockPos(x, y, z);
      }
      return null;
   }

   @Nullable
   BlockFaceSprites resolveSprites(BlockState state) {
      BlockFaceSprites cached = this.spriteCache.get(state);
      if (cached != null) {
         return cached;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.getBlockRenderer() == null) {
         return null;
      }
      BakedModel model = mc.getBlockRenderer().getBlockModel(state);
      TextureAtlasSprite particle = model.getParticleIcon(ModelData.EMPTY);
      TextureAtlasSprite top = findFaceSprite(model, state, Direction.UP, particle);
      TextureAtlasSprite side = findFaceSprite(model, state, Direction.NORTH, particle);
      if (top == null && side == null) {
         return null;
      }
      if (top == null) {
         top = side;
      }
      if (side == null) {
         side = top;
      }

      boolean usesTint = hasTintedQuad(model, state, Direction.UP) || hasTintedQuad(model, state, Direction.NORTH);
      boolean topOnly = state.is(Blocks.GRASS_BLOCK);
      BlockFaceSprites entry = new BlockFaceSprites(
         top.getU0(), top.getV0(), top.getU1(), top.getV1(),
         side.getU0(), side.getV0(), side.getU1(), side.getV1(),
         usesTint, topOnly
      );
      this.spriteCache.put(state, entry);
      return entry;
   }

   @Nullable
   private TextureAtlasSprite findFaceSprite(BakedModel model, BlockState state, Direction dir, @Nullable TextureAtlasSprite fallback) {
      try {
         this.queryRandom.setSeed(42L);
         List<BakedQuad> quads = model.getQuads(state, dir, this.queryRandom, ModelData.EMPTY, null);
         if (!quads.isEmpty() && quads.get(0).getSprite() != null) {
            return quads.get(0).getSprite();
         }
      } catch (Throwable ignored) {
      }
      return fallback;
   }

   private boolean hasTintedQuad(BakedModel model, BlockState state, Direction dir) {
      try {
         this.queryRandom.setSeed(42L);
         List<BakedQuad> quads = model.getQuads(state, dir, this.queryRandom, ModelData.EMPTY, null);
         for (BakedQuad quad : quads) {
            if (quad.isTinted()) {
               return true;
            }
         }
      } catch (Throwable ignored) {
      }
      return false;
   }

   static boolean canTransferShockWave(ClientLevel level, BlockPos pos, BlockState state) {
      if (state.isAir() || !state.getFluidState().isEmpty()) {
         return false;
      }
      return Block.isFaceFull(state.getCollisionShape(level, pos, CollisionContext.empty()), Direction.DOWN);
   }

   static boolean canSpawnTerrainCrumb(@Nullable BlockState state) {
      return state != null && !state.isAir() && state.getRenderShape() == RenderShape.MODEL;
   }

   static float hash01(int x, int y, int z, int salt) {
      int h = x * 374761393 + y * 668265263 + z * 2147483647 ^ (salt * 1274126177);
      h = (h ^ (h >>> 13)) * 1274126177;
      h ^= (h >>> 16);
      return (h & 0x7FFFFFFF) / (float)0x7FFFFFFF;
   }

   static void emitImpactBurstParticles(Vec3 center, float radius, float formState01) {
      GpuParticles particles = EngineManager.particles();
      int countEmit = Mth.clamp((int)(radius * 5.0F), 14, 46);
      boolean hasGold = formState01 >= 0.35F;
      for (int i = 0; i < countEmit; i++) {
         float ang = (float)(i * 2.3999632D + center.x * 0.37D);
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         float rOff = radius * (0.25F + 0.55F * ((i % 7) / 6.0F));
         double px = center.x + ca * rOff;
         double py = center.y + 0.12D;
         double pz = center.z + sa * rOff;
         boolean isGoldSpark = hasGold && (i % 3 == 0);
         int rgb = isGoldSpark ? 0xF0A01A : 0x8F2AE8;
         float speedOut = 0.10F + 0.14F * ((i % 5) / 4.0F);
         float speedUp = 0.22F + 0.24F * ((i % 4) / 3.0F);
         particles.spawn(
            px, py, pz,
            ca * speedOut, speedUp, sa * speedOut,
            px, py + 1.0D, pz, 0.0F, 1.0F, 0.0F,
            0.0F, 0.12F + (i % 3) * 0.04F, 0.40F,
            rgb, isGoldSpark ? 2.4F : 2.0F, 18 + (i % 12),
            GpuParticles.Operator.ZERO_G_DRIFT,
            GpuParticles.Shape.GROUND_EMBER
         );
      }
   }

   static void spawnTerrainCrumb(
      ClientLevel level, BlockPos pos, BlockState state,
      double x, double y, double z, double vx, double vy, double vz
   ) {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.particleEngine == null) {
         return;
      }
      TerrainParticle p = new TerrainParticle(level, x, y, z, 0.0D, 0.0D, 0.0D, state, pos);
      p.setParticleSpeed(vx, vy, vz);
      p.setLifetime(18 + (pos.hashCode() & 31));
      mc.particleEngine.add(p);
   }

   static void emitFluidSplash(BlockPos pos, BlockState state) {
      GpuParticles particles = EngineManager.particles();
      boolean isLava = state.getFluidState().is(FluidTags.LAVA);
      int rgb = isLava ? 0xFF8C24 : 0xA8C8FF;
      float emit = isLava ? 3.0F : 1.1F;
      double x = pos.getX() + 0.5D;
      double y = pos.getY() + 0.9D;
      double z = pos.getZ() + 0.5D;
      for (int i = 0; i < 3; i++) {
         float ang = (float)(i * 2.094 + (pos.getX() * 0.37));
         particles.spawn(
            x, y, z,
            Mth.cos(ang) * 0.14F, 0.24F + i * 0.06F, Mth.sin(ang) * 0.14F,
            x, y + 1.0D, z, 0.0F, 1.0F, 0.0F,
            0.0F, isLava ? 0.16F : 0.24F, 0.35F,
            rgb, emit, 14 + i * 4,
            GpuParticles.Operator.ZERO_G_DRIFT,
            isLava ? GpuParticles.Shape.GROUND_EMBER : GpuParticles.Shape.HEX_BOKEH
         );
      }
   }

   private static boolean isCellOverlapSegment(int gx, int gz, double x0, double z0, double x1, double z1) {
      if (x0 >= gx && x0 <= gx + 1 && z0 >= gz && z0 <= gz + 1) {
         return true;
      }
      if (x1 >= gx && x1 <= gx + 1 && z1 >= gz && z1 <= gz + 1) {
         return true;
      }
      return segmentsCross(gx, gz, gx + 1, gz, x0, z0, x1, z1)
         || segmentsCross(gx, gz, gx, gz + 1, x0, z0, x1, z1)
         || segmentsCross(gx + 1, gz, gx + 1, gz + 1, x0, z0, x1, z1)
         || segmentsCross(gx, gz + 1, gx + 1, gz + 1, x0, z0, x1, z1);
   }

   private static boolean segmentsCross(double x1, double y1, double x2, double y2, double x3, double y3, double x4, double y4) {
      double denom = (x2 - x1) * (y4 - y3) - (x4 - x3) * (y2 - y1);
      if (Math.abs(denom) < 1.0E-9D) {
         return false;
      }
      double u = ((x4 - x3) * (y1 - y3) - (y4 - y3) * (x1 - x3)) / denom;
      double v = ((x2 - x1) * (y1 - y3) - (y2 - y1) * (x1 - x3)) / denom;
      return u > 0.0D && u < 1.0D && v > 0.0D && v < 1.0D;
   }
}
