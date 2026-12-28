package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.CameraShakeImpulse;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;

/**
 * D3 纯客户端 TBO 实例化翻块物理池。
 * <p>
 * 委托 {@link NightfallFractureWaveSampler} 执行径向射线地形步进，并在本池内维护分帧波前队列、
 * 三轴随机四元数姿态、解析抛物线瞬弹与错峰随机寿命平滑归位曲线，通过单次
 * {@code glDrawElementsInstanced} 完成绘制而不修改区块方块状态。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallFractureBlocks {
   public static final NightfallFractureBlocks INSTANCE = new NightfallFractureBlocks();

   public static final int HARD_CAPACITY = 2048;
   public static final int MAX_SAMPLES_PER_TICK = 128;
   private static final int FLOATS_PER_INSTANCE = 24;
   private static final float TURN_BACK_TICKS = 6.0F;
   private static final int MAX_PENDING_NODES = 1536;
   private static final int MAX_TERRAIN_PARTICLES_PER_TICK = 28;

   private final NightfallFractureWaveSampler sampler = new NightfallFractureWaveSampler();
   private final Long2IntOpenHashMap posToSlot = new Long2IntOpenHashMap(512);
   private final ArrayDeque<NightfallFractureWaveSampler.PendingNode> pendingWave = new ArrayDeque<>(512);

   private final long[] blockKey = new long[HARD_CAPACITY];
   private final double[] baseX = new double[HARD_CAPACITY];
   private final double[] baseY = new double[HARD_CAPACITY];
   private final double[] baseZ = new double[HARD_CAPACITY];
   private final float[] restOffX = new float[HARD_CAPACITY];
   private final float[] restOffY = new float[HARD_CAPACITY];
   private final float[] restOffZ = new float[HARD_CAPACITY];

   // 预烘焙三轴随机目标四元数（主倾角 * XP * YP * ZP）
   private final float[] rotX = new float[HARD_CAPACITY];
   private final float[] rotY = new float[HARD_CAPACITY];
   private final float[] rotZ = new float[HARD_CAPACITY];
   private final float[] rotW = new float[HARD_CAPACITY];

   // 解析抛物线弹跳参数：bounceY(t) = max(-extender * (t - tPeak)^2 + bounceMax, 0)
   private final float[] bounceMax = new float[HARD_CAPACITY];
   private final float[] bounceExtender = new float[HARD_CAPACITY];
   private final float[] bouncePeakT = new float[HARD_CAPACITY];
   private final boolean[] ballisticChunk = new boolean[HARD_CAPACITY];
   private final float[] ballVx = new float[HARD_CAPACITY];
   private final float[] ballVz = new float[HARD_CAPACITY];

   private final float[] scaleXZ = new float[HARD_CAPACITY];
   private final float[] scaleY = new float[HARD_CAPACITY];
   private final float[] topU0 = new float[HARD_CAPACITY];
   private final float[] topV0 = new float[HARD_CAPACITY];
   private final float[] topU1 = new float[HARD_CAPACITY];
   private final float[] topV1 = new float[HARD_CAPACITY];
   private final float[] sideU0 = new float[HARD_CAPACITY];
   private final float[] sideV0 = new float[HARD_CAPACITY];
   private final float[] sideU1 = new float[HARD_CAPACITY];
   private final float[] sideV1 = new float[HARD_CAPACITY];
   private final float[] tintR = new float[HARD_CAPACITY];
   private final float[] tintG = new float[HARD_CAPACITY];
   private final float[] tintB = new float[HARD_CAPACITY];
   private final float[] tintTopOnly = new float[HARD_CAPACITY];

   private final float[] heat = new float[HARD_CAPACITY];
   private final float[] formState = new float[HARD_CAPACITY];
   private final int[] age = new int[HARD_CAPACITY];
   private final int[] maxAge = new int[HARD_CAPACITY];
   private final BlockState[] cachedState = new BlockState[HARD_CAPACITY];
   private final BlockPos[] cachedPos = new BlockPos[HARD_CAPACITY];

   private final FloatBuffer tboUpload = ByteBuffer.allocateDirect(HARD_CAPACITY * FLOATS_PER_INSTANCE * 4)
      .order(ByteOrder.nativeOrder())
      .asFloatBuffer();
   private final float[] matScratch = new float[16];
   private final Quaternionf tmpQuat = new Quaternionf();
   private final Quaternionf tmpQuatMul = new Quaternionf();
   private final Quaternionf identityQuat = new Quaternionf();
   private final Vector3f tmpAxis = new Vector3f();

   private int count;
   private int samplesThisTick;
   private int terrainParticlesThisTick;
   private int lastUploadedFrame = -1;
   private int lastUploadedCount;

   private NightfallFractureBlocks() {
      this.posToSlot.defaultReturnValue(-1);
   }

   public int activeCount() {
      return this.count;
   }

   public boolean isEmpty() {
      return this.count <= 0 && this.pendingWave.isEmpty();
   }

   public int currentCapacityLimit() {
      ModConfig.StellarisQualityPreset preset = NightfallConfigSnapshot.current().qualityPreset();
      if (preset == ModConfig.StellarisQualityPreset.ULTIMATE) {
         return 2048;
      }
      if (preset == ModConfig.StellarisQualityPreset.CINEMATIC) {
         return 1280;
      }
      if (preset == ModConfig.StellarisQualityPreset.BALANCED) {
         return 640;
      }
      return 256;
   }

   public void clear() {
      this.count = 0;
      this.samplesThisTick = 0;
      this.terrainParticlesThisTick = 0;
      this.posToSlot.clear();
      this.pendingWave.clear();
      this.lastUploadedCount = 0;
   }

   /** 资源包或纹理图集重载时清空方块 UV 缓存，防止引用失效 Sprite。 */
   public void onResourceReload() {
      this.sampler.clearSpriteCache();
      this.clear();
   }

   /** 圆形砸地裂块冲击（外缘径向射线地形步进 + 分帧波前扩散，避免单 tick 采样截断半圆）。 */
   public int spawnCraterBurst(
      ClientLevel level,
      Vec3 rawCenter,
      float radius,
      float liftStrength,
      float formState01,
      int lifetimeTicks,
      boolean addCraterParallax
   ) {
      if (level == null || rawCenter == null || radius <= 0.4F) {
         return 0;
      }
      float r = Mth.clamp(radius, 0.8F, 26.0F);
      Vec3 closestEdge = new Vec3(Math.round(rawCenter.x), Math.floor(rawCenter.y), Math.round(rawCenter.z));
      Vec3 centerOfBlock = new Vec3(Math.floor(rawCenter.x) + 0.5D, Math.floor(rawCenter.y), Math.floor(rawCenter.z) + 0.5D);
      Vec3 center = closestEdge.distanceToSqr(rawCenter) < centerOfBlock.distanceToSqr(rawCenter) ? closestEdge : centerOfBlock;

      BlockPos originGround = this.sampler.findSurfaceBlock(level, Mth.floor(center.x), Mth.floor(center.y), Mth.floor(center.z));
      if (originGround == null) {
         return 0;
      }
      center = new Vec3(center.x, originGround.getY(), center.z);

      if (addCraterParallax) {
         NightfallCraterParallaxPass.INSTANCE.addCrater(
            new Vec3(center.x, originGround.getY() + 1.0D, center.z),
            r * 0.92F,
            Math.min(4.4F, 1.35F + r * 0.30F),
            formState01,
            Math.max(54, lifetimeTicks + 44)
         );
      }

      List<NightfallFractureWaveSampler.PendingNode> nodes = this.sampler.collectCraterNodes(
         level, center, r, liftStrength, formState01, lifetimeTicks, addCraterParallax
      );
      if (nodes.isEmpty()) {
         return 0;
      }
      Vec3 impactPos = new Vec3(center.x, originGround.getY() + 1.05D, center.z);
      NightfallImpactWaves.INSTANCE.spawnImpactWave(
         impactPos, r, formState01, Mth.clamp(Math.round(14.0F + r * 1.4F), 16, 30), Mth.clamp(0.65F + liftStrength * 0.55F, 0.55F, 1.35F)
      );
      NightfallAtmosphereEmitter.INSTANCE.emitCraterImpactBurst(impactPos, r, formState01);
      triggerImpactCameraShake(impactPos, r, liftStrength, false);
      return enqueueOrMaterialize(level, nodes);
   }

   /** 沿冲击方向生成弧形推进的翻块犁沟或浪墙。 */
   public int spawnShockwaveStrip(
      ClientLevel level,
      Vec3 origin,
      Vec3 forwardHoriz,
      float length,
      float halfWidth,
      float liftStrength,
      float formState01,
      int lifetimeTicks,
      float blockScaleXZ
   ) {
      if (level == null || origin == null || length <= 0.5F || halfWidth <= 0.3F) {
         return 0;
      }
      double fLen = Math.hypot(forwardHoriz.x, forwardHoriz.z);
      float fx = fLen > 1.0E-4 ? (float)(forwardHoriz.x / fLen) : 0.0F;
      float fz = fLen > 1.0E-4 ? (float)(forwardHoriz.z / fLen) : 1.0F;

      List<NightfallFractureWaveSampler.PendingNode> nodes = this.sampler.collectStripNodes(
         level, origin, fx, fz, length, halfWidth, liftStrength, formState01, lifetimeTicks, blockScaleXZ
      );
      if (nodes.isEmpty()) {
         return 0;
      }
      Vec3 stripImpactPos = origin.add(fx * 2.4D, 0.95D, fz * 2.4D);
      NightfallImpactWaves.INSTANCE.spawnImpactWave(
         stripImpactPos, Math.min(11.0F, halfWidth * 1.45F), formState01, 24, Mth.clamp(0.75F + liftStrength * 0.45F, 0.65F, 1.35F)
      );
      NightfallAtmosphereEmitter.INSTANCE.emitStripImpactBurst(
         origin, fx, fz, length, halfWidth, formState01
      );
      triggerImpactCameraShake(stripImpactPos, Math.max(halfWidth * 1.4F, 6.0F), liftStrength, true);
      return enqueueOrMaterialize(level, nodes);
   }

   private static void triggerImpactCameraShake(Vec3 impactPos, float radius, float liftStrength, boolean isStrip) {
      Minecraft mc = Minecraft.getInstance();
      if (mc == null || mc.player == null) {
         return;
      }
      double dist = mc.player.position().distanceTo(impactPos);
      float distAtten = Mth.clamp(1.0F - (float)(dist / Math.max(24.0D, radius * 4.5D)), 0.0F, 1.0F);
      if (distAtten <= 0.05F) {
         return;
      }
      float radScale = Mth.clamp(radius / 8.0F, 0.45F, 1.45F);
      float baseDeg = (isStrip ? 2.15F : 1.65F) * radScale * (0.70F + 0.42F * liftStrength);
      float intensity = Mth.clamp(baseDeg * distAtten * distAtten, 0.25F, 3.2F);
      float duration = Mth.clamp((isStrip ? 0.56F : 0.40F) * (0.75F + 0.35F * radScale), 0.22F, 0.72F);
      CameraShakeImpulse.INSTANCE.trigger(
         isStrip ? "nightfall_d3_strip" : "nightfall_d3_impact",
         CameraShakeImpulse.Style.CRISP_EXPLOSION,
         intensity,
         duration,
         44.0F,
         3.6F
      );
   }

   private int enqueueOrMaterialize(ClientLevel level, List<NightfallFractureWaveSampler.PendingNode> nodes) {
      int cap = this.currentCapacityLimit();
      int spawnedNow = 0;
      for (int i = 0; i < nodes.size(); i++) {
         NightfallFractureWaveSampler.PendingNode node = nodes.get(i);
         if (this.samplesThisTick < MAX_SAMPLES_PER_TICK) {
            if (materializeNode(level, node, cap)) {
               spawnedNow++;
            }
         } else if (this.pendingWave.size() < MAX_PENDING_NODES) {
            this.pendingWave.addLast(node);
         }
      }
      return spawnedNow;
   }

   private boolean materializeNode(ClientLevel level, NightfallFractureWaveSampler.PendingNode node, int cap) {
      float h0 = NightfallFractureWaveSampler.hash01(node.x(), node.y(), node.z(), 11);
      float h1 = NightfallFractureWaveSampler.hash01(node.x(), node.y(), node.z(), 29);
      float h2 = NightfallFractureWaveSampler.hash01(node.x(), node.y(), node.z(), 53);
      float h3 = NightfallFractureWaveSampler.hash01(node.x(), node.y(), node.z(), 79);
      float h4 = NightfallFractureWaveSampler.hash01(node.x(), node.y(), node.z(), 107);
      float h5 = NightfallFractureWaveSampler.hash01(node.x(), node.y(), node.z(), 139);

      // 坑心区稀疏保留约 24% 抛射碎岩，留出视野展示下陷 Voronoi 熔岩坑底
      if (node.sparseCore() && h0 > 0.24F) {
         return false;
      }

      BlockPos pos = new BlockPos(node.x(), node.y(), node.z());
      this.samplesThisTick++;
      if (pos.getY() <= level.getMinBuildHeight()) {
         return false;
      }
      BlockState state = level.getBlockState(pos);
      if (state.isAir()) {
         return false;
      }
      if (!state.getFluidState().isEmpty()) {
         NightfallFractureWaveSampler.emitFluidSplash(pos, state);
         return false;
      }
      if (state.hasBlockEntity() || state.getDestroySpeed(level, pos) < 0.0F) {
         return false;
      }
      VoxelShape shape = state.getCollisionShape(level, pos, CollisionContext.empty());
      if (shape.isEmpty()) {
         return false;
      }
      AABB bounds = shape.bounds();
      float height = (float)(bounds.maxY - bounds.minY);
      float footprint = (float)Math.min(bounds.maxX - bounds.minX, bounds.maxZ - bounds.minZ);
      if (height < 0.16F || footprint < 0.45F) {
         return false;
      }
      NightfallFractureWaveSampler.BlockFaceSprites sprites = this.sampler.resolveSprites(state);
      if (sprites == null) {
         return false;
      }

      long key = pos.asLong();
      int existingSlot = this.posToSlot.get(key);
      int slot;
      if (existingSlot >= 0 && existingSlot < this.count) {
         slot = existingSlot;
      } else {
         if (this.count >= cap) {
            slot = findOldestSlot();
            if (slot < 0) {
               return false;
            }
            this.posToSlot.remove(this.blockKey[slot]);
         } else {
            slot = this.count++;
         }
         this.blockKey[slot] = key;
         this.posToSlot.put(key, slot);
      }

      float radialNorm = Mth.clamp(node.distFromCenter() / Math.max(0.5F, node.radiusRef()), 0.0F, 1.0F);
      // 坑唇波峰曲线：内环坑唇（0.42..0.68）炸起最高，向外缘（0.68..1.0）缓落回地面
      float lipPeak = node.sparseCore()
         ? 0.90F
         : (float)Math.sin(Mth.clamp((radialNorm - 0.34F) / 0.66F, 0.0F, 1.0F) * Math.PI);
      float outerTaper = 1.0F - Mth.clamp((radialNorm - 0.62F) / 0.38F, 0.0F, 1.0F);

      // 爆裂外掀主轴：(outZ, 0, -outX) 使靠近坑心的内侧边缘抬起并露出焦裂面，外侧自然扎入地面
      float baseTiltDeg = (4.5F + lipPeak * (28.0F + 10.0F * node.liftStrength())) * (0.30F + 0.70F * outerTaper)
         + (h1 * 12.0F - 6.0F) * (0.35F + 0.65F * outerTaper);
      if (node.sparseCore()) {
         baseTiltDeg += 22.0F + h2 * 24.0F;
      }
      this.tmpAxis.set(node.outZ(), 0.0F, -node.outX());
      if (this.tmpAxis.lengthSquared() < 1.0E-5F) {
         this.tmpAxis.set(1.0F, 0.0F, 0.0F);
      } else {
         this.tmpAxis.normalize();
      }

      // 组合三轴随机旋转：主倾角 * XP(±10°) * YP(±28°) * ZP(±10°)
      this.tmpQuat.fromAxisAngleRad(this.tmpAxis.x, 0.0F, this.tmpAxis.z, baseTiltDeg * Mth.DEG_TO_RAD);
      this.tmpQuatMul.rotationX((h2 * 20.0F - 10.0F) * Mth.DEG_TO_RAD);
      this.tmpQuat.mul(this.tmpQuatMul);
      this.tmpQuatMul.rotationY((h3 * 56.0F - 28.0F) * Mth.DEG_TO_RAD);
      this.tmpQuat.mul(this.tmpQuatMul);
      this.tmpQuatMul.rotationZ((h4 * 20.0F - 10.0F) * Mth.DEG_TO_RAD);
      this.tmpQuat.mul(this.tmpQuatMul);
      this.tmpQuat.normalize();

      // 块体尺寸层次：坑唇形成错落厚重岩板，坑心碎岩高抛飞散，且加厚底根扎入地面避免露底悬空
      float randScale;
      if (node.sparseCore()) {
         randScale = 0.44F + h3 * 0.30F;
      } else if (lipPeak > 0.52F && h0 > 0.58F) {
         randScale = 1.06F + h3 * 0.28F;
      } else {
         randScale = 0.78F + h3 * 0.24F;
      }
      float depthBoost = node.sparseCore() ? 1.05F : (1.28F + lipPeak * 0.34F);
      this.scaleXZ[slot] = Mth.clamp(node.scaleXZ() * randScale, 0.42F, 2.45F);
      this.scaleY[slot] = Mth.clamp(height * depthBoost * Math.min(node.scaleXZ() * randScale, 1.48F), 0.34F, 2.25F);
      float rootSink = node.sparseCore() ? 0.0F : 0.28F * Math.max(0.0F, this.scaleY[slot] - height);

      // 坑唇高拱、外缘缓落回原地表，避免最外圈整块突兀翘出草坪
      float outerDrop = (1.0F - outerTaper) * 0.16F;
      float restY = node.sparseCore()
         ? (0.28F + h5 * 0.38F)
         : (-0.06F - outerDrop - rootSink + lipPeak * (0.62F * (0.74F + 0.48F * node.liftStrength()))
            + (h5 - 0.38F) * 0.24F * (0.24F + 0.76F * outerTaper));
      float pushHoriz = 0.04F + lipPeak * 0.18F + (h0 - 0.5F) * 0.12F;

      // 解析抛物线瞬弹高度与周期（坑心高抛碎岩、坑唇劲弹、外缘微震）
      float bMax = node.sparseCore()
         ? (1.18F + h1 * 1.22F)
         : Mth.clamp(0.16F + lipPeak * (0.64F + node.liftStrength() * 0.52F) + h2 * 0.24F, 0.14F, 1.85F);
      float halfT = Math.max(bMax * 7.6F, 9.5F) * 0.5F;
      float extender = 1.0F / (halfT * halfT);
      float peakT = Mth.sqrt(bMax / extender);

      double cx = pos.getX() + 0.5D;
      double cy = pos.getY() + bounds.minY + height * 0.5D;
      double cz = pos.getZ() + 0.5D;
      this.baseX[slot] = cx;
      this.baseY[slot] = cy;
      this.baseZ[slot] = cz;
      this.restOffX[slot] = node.outX() * pushHoriz;
      this.restOffY[slot] = restY;
      this.restOffZ[slot] = node.outZ() * pushHoriz;

      this.rotX[slot] = this.tmpQuat.x;
      this.rotY[slot] = this.tmpQuat.y;
      this.rotZ[slot] = this.tmpQuat.z;
      this.rotW[slot] = this.tmpQuat.w;

      this.bounceMax[slot] = bMax;
      this.bounceExtender[slot] = extender;
      this.bouncePeakT[slot] = peakT;
      this.ballisticChunk[slot] = node.sparseCore();
      this.ballVx[slot] = node.sparseCore() ? (node.outX() * (0.068F + h4 * 0.088F)) : 0.0F;
      this.ballVz[slot] = node.sparseCore() ? (node.outZ() * (0.068F + h4 * 0.088F)) : 0.0F;

      this.topU0[slot] = sprites.topU0();
      this.topV0[slot] = sprites.topV0();
      this.topU1[slot] = sprites.topU1();
      this.topV1[slot] = sprites.topV1();
      this.sideU0[slot] = sprites.sideU0();
      this.sideV0[slot] = sprites.sideV0();
      this.sideU1[slot] = sprites.sideU1();
      this.sideV1[slot] = sprites.sideV1();

      if (sprites.usesTint()) {
         int rgb = Minecraft.getInstance().getBlockColors().getColor(state, level, pos, 0);
         if (rgb >= 0) {
            this.tintR[slot] = ((rgb >> 16) & 0xFF) / 255.0F;
            this.tintG[slot] = ((rgb >> 8) & 0xFF) / 255.0F;
            this.tintB[slot] = (rgb & 0xFF) / 255.0F;
         } else {
            this.tintR[slot] = this.tintG[slot] = this.tintB[slot] = 1.0F;
         }
         this.tintTopOnly[slot] = sprites.tintTopOnly() ? 1.0F : 0.0F;
      } else {
         this.tintR[slot] = this.tintG[slot] = this.tintB[slot] = 1.0F;
         this.tintTopOnly[slot] = 0.0F;
      }

      this.heat[slot] = Mth.clamp((1.14F - radialNorm * 0.78F) + h4 * 0.14F, 0.16F, 1.0F);
      this.formState[slot] = Mth.clamp(node.formState01(), 0.0F, 1.0F);
      this.age[slot] = 0;
      int jitterLife = Math.round(h5 * Math.min(72.0F, 18.0F + node.radiusRef() * 7.0F));
      this.maxAge[slot] = Math.max(30, node.lifeTicks() + jitterLife);
      this.cachedState[slot] = state;
      this.cachedPos[slot] = pos;

      if (NightfallFractureWaveSampler.canSpawnTerrainCrumb(state)
         && this.terrainParticlesThisTick < MAX_TERRAIN_PARTICLES_PER_TICK
         && h0 < 0.32F) {
         NightfallFractureWaveSampler.spawnTerrainCrumb(
            level, pos, state, cx, pos.getY() + 1.02D, cz, node.outX() * 0.16D, 0.22D + h1 * 0.24D, node.outZ() * 0.16D
         );
         this.terrainParticlesThisTick++;
      }
      return true;
   }

   private int findOldestSlot() {
      int best = -1;
      float bestProgress = -1.0F;
      for (int i = 0; i < this.count; i++) {
         float p = (float)this.age[i] / (float)Math.max(1, this.maxAge[i]);
         if (p > bestProgress) {
            bestProgress = p;
            best = i;
         }
      }
      return best;
   }

   public void tick() {
      this.samplesThisTick = 0;
      this.terrainParticlesThisTick = 0;
      Minecraft mc = Minecraft.getInstance();
      ClientLevel level = mc != null ? mc.level : null;
      int cap = this.currentCapacityLimit();

      if (level != null && !this.pendingWave.isEmpty()) {
         while (!this.pendingWave.isEmpty() && this.samplesThisTick < MAX_SAMPLES_PER_TICK) {
            NightfallFractureWaveSampler.PendingNode next = this.pendingWave.pollFirst();
            if (next != null) {
               materializeNode(level, next, cap);
            }
         }
      } else if (level == null) {
         this.pendingWave.clear();
      }

      while (this.count > cap) {
         this.removeAt(this.count - 1);
      }

      int i = 0;
      while (i < this.count) {
         int nextAge = ++this.age[i];
         int life = this.maxAge[i];
         if (nextAge >= life) {
            this.removeAt(i);
            continue;
         }
         if (this.ballisticChunk[i] && nextAge <= 16 && ((nextAge + i) % 3 == 0)) {
            float dtPeak = nextAge - this.bouncePeakT[i];
            float bounceY = Math.max(0.0F, -this.bounceExtender[i] * dtPeak * dtPeak + this.bounceMax[i]);
            if (bounceY > 0.22F) {
               NightfallAtmosphereEmitter.INSTANCE.emitBlockFlightEmber(
                  this.baseX[i] + this.ballVx[i] * Math.min(nextAge, 14.0F),
                  this.baseY[i] + this.restOffY[i] + bounceY,
                  this.baseZ[i] + this.ballVz[i] * Math.min(nextAge, 14.0F),
                  this.formState[i],
                  this.heat[i]
               );
            }
         }
         if (level != null && life - nextAge == 8 && this.terrainParticlesThisTick < MAX_TERRAIN_PARTICLES_PER_TICK) {
            BlockState st = this.cachedState[i];
            BlockPos bp = this.cachedPos[i];
            if (bp != null && NightfallFractureWaveSampler.canSpawnTerrainCrumb(st)) {
               NightfallFractureWaveSampler.spawnTerrainCrumb(
                  level, bp, st,
                  this.baseX[i], this.baseY[i] + 0.55D, this.baseZ[i],
                  (NightfallFractureWaveSampler.hash01(bp.getX(), nextAge, bp.getZ(), 3) - 0.5D) * 0.16D,
                  0.16D,
                  (NightfallFractureWaveSampler.hash01(bp.getX(), nextAge, bp.getZ(), 7) - 0.5D) * 0.16D
               );
               this.terrainParticlesThisTick++;
            }
         }
         i++;
      }
   }

   private void removeAt(int idx) {
      int last = --this.count;
      long removedKey = this.blockKey[idx];
      this.posToSlot.remove(removedKey);
      if (idx == last) {
         this.cachedState[last] = null;
         this.cachedPos[last] = null;
         return;
      }

      long movedKey = this.blockKey[last];
      this.blockKey[idx] = movedKey;
      this.posToSlot.put(movedKey, idx);

      this.baseX[idx] = this.baseX[last];
      this.baseY[idx] = this.baseY[last];
      this.baseZ[idx] = this.baseZ[last];
      this.restOffX[idx] = this.restOffX[last];
      this.restOffY[idx] = this.restOffY[last];
      this.restOffZ[idx] = this.restOffZ[last];
      this.rotX[idx] = this.rotX[last];
      this.rotY[idx] = this.rotY[last];
      this.rotZ[idx] = this.rotZ[last];
      this.rotW[idx] = this.rotW[last];
      this.bounceMax[idx] = this.bounceMax[last];
      this.bounceExtender[idx] = this.bounceExtender[last];
      this.bouncePeakT[idx] = this.bouncePeakT[last];
      this.ballisticChunk[idx] = this.ballisticChunk[last];
      this.ballVx[idx] = this.ballVx[last];
      this.ballVz[idx] = this.ballVz[last];
      this.scaleXZ[idx] = this.scaleXZ[last];
      this.scaleY[idx] = this.scaleY[last];
      this.topU0[idx] = this.topU0[last];
      this.topV0[idx] = this.topV0[last];
      this.topU1[idx] = this.topU1[last];
      this.topV1[idx] = this.topV1[last];
      this.sideU0[idx] = this.sideU0[last];
      this.sideV0[idx] = this.sideV0[last];
      this.sideU1[idx] = this.sideU1[last];
      this.sideV1[idx] = this.sideV1[last];
      this.tintR[idx] = this.tintR[last];
      this.tintG[idx] = this.tintG[last];
      this.tintB[idx] = this.tintB[last];
      this.tintTopOnly[idx] = this.tintTopOnly[last];
      this.heat[idx] = this.heat[last];
      this.formState[idx] = this.formState[last];
      this.age[idx] = this.age[last];
      this.maxAge[idx] = this.maxAge[last];
      this.cachedState[idx] = this.cachedState[last];
      this.cachedPos[idx] = this.cachedPos[last];
      this.cachedState[last] = null;
      this.cachedPos[last] = null;
   }

   /** 将当前活跃翻块同步上传至 TBO（同帧仅上传一次，供 Body 与 HDR 两阶段共享）。 */
   private int ensureUploaded(FxFrame frame, int frameSeq) {
      if (this.count <= 0) {
         this.lastUploadedCount = 0;
         return 0;
      }
      NightfallTboShaders tbo = NightfallTboShaders.INSTANCE;
      if (!tbo.ensureReady()) {
         return 0;
      }
      if (this.lastUploadedFrame == frameSeq && this.lastUploadedCount > 0) {
         tbo.bindTboOnly();
         return this.lastUploadedCount;
      }

      float pt = frame.partialTick;
      double camX = frame.camera.x;
      double camY = frame.camera.y;
      double camZ = frame.camera.z;
      this.tboUpload.clear();
      int drawn = 0;

      for (int i = 0; i < this.count; i++) {
         float t = this.age[i] + pt;
         float life = Math.max(1.0F, (float)this.maxAge[i]);
         if (t >= life) {
            continue;
         }

         float dtPeak = t - this.bouncePeakT[i];
         float bounceY = Math.max(0.0F, -this.bounceExtender[i] * dtPeak * dtPeak + this.bounceMax[i]);

         float remain = life - t;
         float returnT = Mth.clamp(1.0F - remain / TURN_BACK_TICKS, 0.0F, 1.0F);
         float keep = 1.0F - returnT;

         float popIn = Mth.clamp(t * 0.45F, 0.0F, 1.0F);
         float offX = this.restOffX[i] * popIn * keep + (this.ballisticChunk[i] ? this.ballVx[i] * Math.min(t, 14.0F) * keep : 0.0F);
         float offY = this.restOffY[i] * popIn * keep + bounceY;
         float offZ = this.restOffZ[i] * popIn * keep + (this.ballisticChunk[i] ? this.ballVz[i] * Math.min(t, 14.0F) * keep : 0.0F);

         float rx = (float)(this.baseX[i] + offX - camX);
         float ry = (float)(this.baseY[i] + offY - camY);
         float rz = (float)(this.baseZ[i] + offZ - camZ);
         if (rx * rx + ry * ry + rz * rz > 160.0F * 160.0F) {
            continue;
         }

         this.tmpQuat.set(this.rotX[i], this.rotY[i], this.rotZ[i], this.rotW[i]);
         if (returnT > 0.001F) {
            this.tmpQuat.slerp(this.identityQuat, returnT);
         } else if (popIn < 0.999F) {
            this.identityQuat.slerp(this.tmpQuat, popIn, this.tmpQuat);
         }
         if (this.ballisticChunk[i] && bounceY > 0.01F) {
            this.tmpQuatMul.rotationYXZ(t * 0.18F, t * 0.24F, t * 0.13F);
            this.tmpQuat.mul(this.tmpQuatMul);
         }

         float alpha = remain < 2.0F ? Mth.clamp(remain * 0.5F, 0.0F, 1.0F) : 1.0F;
         if (alpha <= 0.004F) {
            continue;
         }
         float lifeT = t / life;
         float coolHeat = this.heat[i] * (1.0F - Mth.clamp((lifeT - 0.35F) / 0.65F, 0.0F, 1.0F));

         this.tboUpload.put(rx).put(ry).put(rz).put(this.scaleXZ[i]);
         this.tboUpload.put(this.tmpQuat.x).put(this.tmpQuat.y).put(this.tmpQuat.z).put(this.tmpQuat.w);
         this.tboUpload.put(this.topU0[i]).put(this.topV0[i]).put(this.topU1[i]).put(this.topV1[i]);
         this.tboUpload.put(this.sideU0[i]).put(this.sideV0[i]).put(this.sideU1[i]).put(this.sideV1[i]);
         this.tboUpload.put(this.tintR[i]).put(this.tintG[i]).put(this.tintB[i]).put(this.tintTopOnly[i]);
         this.tboUpload.put(this.scaleY[i]).put(coolHeat).put(this.formState[i]).put(alpha);
         drawn++;
      }

      this.lastUploadedFrame = frameSeq;
      this.lastUploadedCount = drawn;
      if (drawn <= 0) {
         return 0;
      }
      this.tboUpload.flip();
      tbo.uploadAndBindTbo(this.tboUpload);
      return drawn;
   }

   /** Body 阶段渲染：单次 DrawCall 写入共享 D24 硬件深度与方块材质本体。 */
   public boolean renderBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      int drawn = this.ensureUploaded(frame, ctx.frameCounter());
      if (drawn <= 0) {
         return false;
      }
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthMask(true);
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.enableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(
         GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
         GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
      );
      this.issueInstancedDraw(frame, ctx, drawn, 0);
      RenderSystem.depthMask(false);
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      return true;
   }

   /** HDR 阶段渲染：单次 DrawCall 绘制底部断口与裂缝的熔岩紫金焦边自发光。 */
   public boolean renderHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      int drawn = this.ensureUploaded(frame, ctx.frameCounter());
      if (drawn <= 0) {
         return false;
      }
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
      } else {
         RenderSystem.disableDepthTest();
      }
      RenderSystem.depthMask(false);
      RenderSystem.enableCull();
      RenderSystem.enableBlend();
      GL14.glBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
      this.issueInstancedDraw(frame, ctx, drawn, 1);
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      return true;
   }

   @SuppressWarnings("deprecation")
   private void issueInstancedDraw(FxFrame frame, EnginePipeline.RenderContext ctx, int instanceCount, int passMode) {
      NightfallTboShaders tbo = NightfallTboShaders.INSTANCE;
      Minecraft mc = Minecraft.getInstance();
      int blockAtlasId = mc.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getId();

      int prevProg = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
      int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
      try {
         GL20.glUseProgram(tbo.program());
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         GlStateManager._bindTexture(blockAtlasId);
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE1);
         GlStateManager._bindTexture(ctx.depthTex());
         tbo.bindTboOnly();

         if (tbo.locBlockAtlas >= 0) GL20.glUniform1i(tbo.locBlockAtlas, 0);
         if (tbo.locDepthTex >= 0) GL20.glUniform1i(tbo.locDepthTex, 1);
         if (tbo.locBlockData >= 0) GL20.glUniform1i(tbo.locBlockData, GlGuard.TBO_UNIT);
         if (tbo.locViewProj >= 0) {
            frame.viewProjection.get(this.matScratch);
            GL20.glUniformMatrix4fv(tbo.locViewProj, false, this.matScratch);
         }
         if (tbo.locViewMat >= 0) {
            frame.view.get(this.matScratch);
            GL20.glUniformMatrix4fv(tbo.locViewMat, false, this.matScratch);
         }
         if (tbo.locInvProj >= 0) {
            frame.inverseProjection.get(this.matScratch);
            GL20.glUniformMatrix4fv(tbo.locInvProj, false, this.matScratch);
         }
         if (tbo.locOutSize >= 0) GL20.glUniform2f(tbo.locOutSize, (float)ctx.width(), (float)ctx.height());
         if (tbo.locStTime >= 0) GL20.glUniform1f(tbo.locStTime, frame.time);
         if (tbo.locPassMode >= 0) GL20.glUniform1i(tbo.locPassMode, passMode);

         GL30.glBindVertexArray(tbo.cubeVao());
         GL31.glDrawElementsInstanced(GL11.GL_TRIANGLES, 36, GL11.GL_UNSIGNED_INT, 0L, instanceCount);
      } finally {
         GL30.glBindVertexArray(prevVao);
         GL20.glUseProgram(prevProg);
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      }
   }
}
