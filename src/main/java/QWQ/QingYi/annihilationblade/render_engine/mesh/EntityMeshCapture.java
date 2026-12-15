package QWQ.QingYi.annihilationblade.render_engine.mesh;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 通用渲染引擎 3D 实体活体网格抓拍与骨骼快照构筑器（Step T3 公共底座）。
 * <p>
 * 面向多武器与全技能体系提供零 GL 状态的 CPU 级真实模型采样：
 * <ul>
 *   <li>支持抓拍任意 {@link LivingEntity} 当前真实皮肤贴图与动画姿态（大面自适应细分为小晶格，消除大块面破绽）；</li>
 *   <li>支持按外部传入的历史骨骼参数重演 {@link AbstractClientPlayer} 的真实居合/战斗姿态（服务能力 B3 因果历史残影）；</li>
 *   <li>非标准渲染器 / GeckoLib Boss / 网络延迟离场目标自动生成高精多面体晶化代理体兜底，永不隐形空洞。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class EntityMeshCapture {
   private static final int MAX_RAW_QUADS = 768;
   public static final int MAX_TRIS = 2048;
   private static final float SUBDIV_EDGE_THRESHOLD = 0.28F;
   private static final int MAX_CONSECUTIVE_FAILURES = 4;

   private static final Map<EntityType<?>, Integer> TYPE_FAILURE_COUNTS = new HashMap<>();
   private static int playerFailureCount;

   private EntityMeshCapture() {
   }

   /** 清理各生物类型的抓拍失败计数（切世界或重置诊断时调用）。 */
   public static void resetDiagnostics() {
      TYPE_FAILURE_COUNTS.clear();
      playerFailureCount = 0;
   }

   /** 与 GLSL {@code stHashU32} 位级一致的 32 位混洗哈希。 */
   public static int hashU32(int x) {
      x ^= x >>> 16;
      x *= 0x7feb352d;
      x ^= x >>> 15;
      x *= 0x846ca68b;
      x ^= x >>> 16;
      return x;
   }

   public static float hashU32Float(int x) {
      return (hashU32(x) & 0x00FFFFFF) / 16777215.0F;
   }

   /** 抓拍完成后的 SoA 3D 网格快照（坐标以脚底为原点，单位世界米）。 */
   public static final class CapturedMesh {
      public final int triCount;
      /** 每三角形 9 个浮点：v0..v2 相对脚底位置。 */
      public final float[] triPos;
      /** 每三角形 6 个浮点：原始生物皮肤 UV0。 */
      public final float[] triUv;
      @Nullable public final ResourceLocation textureLocation;
      /** 每三角形 3 个浮点：单位几何外法线。 */
      public final float[] triNorm;
      /** 每三角形 9 个浮点：归一化体表坐标 (bx, by, bz) ∈ [-1,1]×[0,1]×[-1,1]。 */
      public final float[] triBodyCoord;
      /** 每三角形 3 个浮点：三角形局部质心。 */
      public final float[] triCenter;
      /** 每三角形 3 个浮点：所属 3D Voronoi 晶胞中心。 */
      public final float[] cellCenter;
      public final int[] cellHash;
      public final int[] triHash;
      public final float width;
      public final float height;
      public final float bodyYaw;
      public final boolean proxy;

      CapturedMesh(
         int triCount,
         float[] triPos,
         float[] triUv,
         @Nullable ResourceLocation textureLocation,
         float[] triNorm,
         float[] triBodyCoord,
         float[] triCenter,
         float[] cellCenter,
         int[] cellHash,
         int[] triHash,
         float width,
         float height,
         float bodyYaw,
         boolean proxy
      ) {
         this.triCount = triCount;
         this.triPos = triPos;
         this.triUv = triUv;
         this.textureLocation = textureLocation;
         this.triNorm = triNorm;
         this.triBodyCoord = triBodyCoord;
         this.triCenter = triCenter;
         this.cellCenter = cellCenter;
         this.cellHash = cellHash;
         this.triHash = triHash;
         this.width = width;
         this.height = height;
         this.bodyYaw = bodyYaw;
         this.proxy = proxy;
      }
   }

   /** 优先抓拍真实活体模型，若不可抓拍则无缝回退为等尺寸高精多面体代理。 */
   public static CapturedMesh captureOrProxy(@Nullable LivingEntity entity, float fallbackWidth, float fallbackHeight, long seed) {
      return captureOrProxy(entity, fallbackWidth, fallbackHeight, seed, false);
   }

   /**
    * 优先抓拍真实活体模型，若不可抓拍则回退为等尺寸晶化代理。
    *
    * @param lightweight 为 true 时跳过大面细分（保留完整真实生物皮肤与原始棱面，供超大群怪同屏 100% 实体剖分使用）
    */
   public static CapturedMesh captureOrProxy(@Nullable LivingEntity entity, float fallbackWidth, float fallbackHeight, long seed, boolean lightweight) {
      float width = entity != null ? Math.max(0.35F, entity.getBbWidth()) : Math.max(0.35F, fallbackWidth);
      float height = entity != null ? Math.max(0.50F, entity.getBbHeight()) : Math.max(0.50F, fallbackHeight);
      float yaw = entity != null ? entity.yBodyRot : (hashU32Float((int)seed) * 360.0F);
      if (entity != null) {
         CapturedMesh live = captureLiving(entity, seed, lightweight);
         if (live != null && live.triCount > 0) {
            return live;
         }
      }
      return createCrystalProxy(width, height, yaw, seed);
   }

   /** 抓拍任意 {@link LivingEntity} 当前姿态与皮肤贴图。 */
   @Nullable
   public static CapturedMesh captureLiving(LivingEntity entity, long seed) {
      return captureLiving(entity, seed, false);
   }

   /** 抓拍任意 {@link LivingEntity} 当前姿态与皮肤贴图（可选跳过细分以支持超大群怪流畅剖分）。 */
   @Nullable
   @SuppressWarnings("unchecked")
   public static CapturedMesh captureLiving(LivingEntity entity, long seed, boolean lightweight) {
      if (entity == null || TYPE_FAILURE_COUNTS.getOrDefault(entity.getType(), 0) >= MAX_CONSECUTIVE_FAILURES) {
         return null;
      }
      EntityRenderer<? super LivingEntity> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
      if (!(renderer instanceof LivingEntityRenderer<?, ?> livingRenderer)) {
         return null;
      }

      EntityModel<LivingEntity> model = (EntityModel<LivingEntity>)livingRenderer.getModel();
      boolean prevYoung = model.young;
      boolean prevRiding = model.riding;
      float prevAttackTime = model.attackTime;
      HumanoidModel<?> humanoid = model instanceof HumanoidModel<?> h ? h : null;
      boolean prevCrouching = humanoid != null && humanoid.crouching;
      HumanoidModel.ArmPose prevRightArm = humanoid != null ? humanoid.rightArmPose : null;
      HumanoidModel.ArmPose prevLeftArm = humanoid != null ? humanoid.leftArmPose : null;

      try {
         PoseStack pose = new PoseStack();
         pose.mulPose(Axis.YP.rotationDegrees(180.0F - entity.yBodyRot));
         pose.scale(-1.0F, -1.0F, 1.0F);
         pose.translate(0.0F, -1.501F, 0.0F);

         float limbPosition = entity.walkAnimation.position();
         float limbSpeed = Math.min(1.0F, entity.walkAnimation.speed());
         model.young = entity.isBaby();
         model.riding = false;
         model.attackTime = entity.getAttackAnim(1.0F);
         if (humanoid != null) {
            humanoid.setAllVisible(true);
            humanoid.crouching = entity.isCrouching();
            humanoid.rightArmPose = HumanoidModel.ArmPose.EMPTY;
            humanoid.leftArmPose = HumanoidModel.ArmPose.EMPTY;
         }

         float headYaw = Mth.wrapDegrees(entity.yHeadRot - entity.yBodyRot);
         model.prepareMobModel(entity, limbPosition, limbSpeed, 1.0F);
         model.setupAnim(entity, limbPosition, limbSpeed, entity.tickCount, headYaw, entity.getXRot());

         QuadCollector collector = new QuadCollector();
         model.renderToBuffer(pose, collector, 0xF000F0, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, 1.0F);
         TYPE_FAILURE_COUNTS.remove(entity.getType());

         int quadCount = collector.quadCount();
         if (quadCount <= 0) {
            return null;
         }
         float[] rawQuads = collector.copyQuads();
         float[] rawUvs = collector.copyUvs();
         ResourceLocation skinTex = null;
         try {
            skinTex = ((EntityRenderer<LivingEntity>)livingRenderer).getTextureLocation(entity);
         } catch (Throwable ignored) {
            skinTex = null;
         }
         fitHeightInPlace(rawQuads, entity.getBbHeight());
         float w = Math.max(0.35F, entity.getBbWidth());
         float h = Math.max(0.50F, entity.getBbHeight());
         if (lightweight) {
            return buildRawTriMesh(rawQuads, rawUvs, quadCount, skinTex, w, h, entity.yBodyRot, seed);
         }
         return buildSubdividedMesh(rawQuads, rawUvs, quadCount, skinTex, w, h, entity.yBodyRot, seed, false);
      } catch (RuntimeException exception) {
         TYPE_FAILURE_COUNTS.merge(entity.getType(), 1, Integer::sum);
         Annihilationblade.LOGGER.debug("[RenderEngine] Entity mesh capture fallback for {}: {}", entity.getType(), exception.toString());
         return null;
      } finally {
         model.young = prevYoung;
         model.riding = prevRiding;
         model.attackTime = prevAttackTime;
         if (humanoid != null) {
            humanoid.crouching = prevCrouching;
            humanoid.rightArmPose = prevRightArm;
            humanoid.leftArmPose = prevLeftArm;
         }
      }
   }

   /**
    * 按指定的历史/居合骨骼参数烘焙玩家 3D 模型（含精确居合挥刀双臂偏移与外层皮肤同步，零污染原版状态）。
    * 供能力 B3 因果历史残影使用，返回原始四边形阵列（每 12 浮点 1 四边形）及附加右手居合朝向基点。
    */
   @Nullable
   public static CapturedMesh capturePlayerIaidoPose(
      AbstractClientPlayer player,
      float bodyYaw,
      float headYawOffset,
      float headPitch,
      float limbPos,
      float limbSpeed,
      float attackTime,
      boolean crouching,
      float iaidoLean,
      float slashSwingRad,
      long seed
   ) {
      if (player == null || playerFailureCount >= MAX_CONSECUTIVE_FAILURES) {
         return null;
      }
      EntityRenderer<? super AbstractClientPlayer> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(player);
      if (!(renderer instanceof PlayerRenderer playerRenderer)) {
         return null;
      }
      PlayerModel<AbstractClientPlayer> model = playerRenderer.getModel();
      boolean prevYoung = model.young;
      boolean prevRiding = model.riding;
      boolean prevCrouching = model.crouching;
      float prevAttackTime = model.attackTime;
      HumanoidModel.ArmPose prevRightArm = model.rightArmPose;
      HumanoidModel.ArmPose prevLeftArm = model.leftArmPose;

      try {
         PoseStack pose = new PoseStack();
         pose.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
         pose.scale(-1.0F, -1.0F, 1.0F);
         pose.scale(0.9375F, 0.9375F, 0.9375F);
         pose.translate(0.0F, -1.501F, 0.0F);

         model.setAllVisible(true);
         model.young = false;
         model.riding = false;
         model.crouching = crouching;
         model.attackTime = Mth.clamp(attackTime, 0.0F, 1.0F);
         model.rightArmPose = HumanoidModel.ArmPose.ITEM;
         model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
         model.prepareMobModel(player, limbPos, limbSpeed, 1.0F);
         model.setupAnim(player, limbPos, limbSpeed, player.tickCount, Mth.clamp(headYawOffset, -65.0F, 65.0F), Mth.clamp(headPitch, -75.0F, 75.0F));

         // 叠加居合瞬闪前倾与挥斩手臂张力（不走 Mixin，直接驱动副本骨骼并同步外层皮肤）
         float lean = Mth.clamp(iaidoLean, 0.0F, 1.0F);
         if (lean > 0.01F) {
            model.body.xRot += 0.24F * lean;
            model.body.yRot += 0.22F * lean;
            model.jacket.copyFrom(model.body);
            model.rightArm.xRot = -1.25F * lean + slashSwingRad;
            model.rightArm.yRot = -0.35F * lean + slashSwingRad * 0.45F;
            model.rightArm.zRot = 0.28F * lean;
            model.rightSleeve.copyFrom(model.rightArm);
            model.leftArm.xRot = -0.72F * lean;
            model.leftArm.yRot = 0.46F * lean;
            model.leftArm.zRot = -0.18F * lean;
            model.leftSleeve.copyFrom(model.leftArm);
         }

         QuadCollector collector = new QuadCollector();
         model.renderToBuffer(pose, collector, 0xF000F0, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, 1.0F);
         playerFailureCount = 0;
         int quadCount = collector.quadCount();
         if (quadCount <= 0) {
            return null;
         }
         float[] rawQuads = collector.copyQuads();
         float[] rawUvs = collector.copyUvs();
         ResourceLocation skinTex = null;
         try {
            skinTex = playerRenderer.getTextureLocation(player);
         } catch (Throwable ignored) {
            skinTex = null;
         }
         fitHeightInPlace(rawQuads, Math.max(1.45F, player.getBbHeight()));
         return buildRawTriMesh(rawQuads, rawUvs, quadCount, skinTex, 0.6F, Math.max(1.45F, player.getBbHeight()), bodyYaw, seed);
      } catch (RuntimeException exception) {
         playerFailureCount++;
         return null;
      } finally {
         model.young = prevYoung;
         model.riding = prevRiding;
         model.crouching = prevCrouching;
         model.attackTime = prevAttackTime;
         model.rightArmPose = prevRightArm;
         model.leftArmPose = prevLeftArm;
      }
   }

   /** 高精多面体晶化人形/躯干代理网格（Boss / 特殊渲染器兜底）。 */
   public static CapturedMesh createCrystalProxy(float width, float height, float bodyYaw, long seed) {
      float w = Math.max(0.35F, width);
      float h = Math.max(0.60F, height);
      float rad = Math.max(0.24F, w * 0.48F);

      TriAccumulator acc = new TriAccumulator(320);
      float yawRad = (float)Math.toRadians(bodyYaw);
      float cosY = (float)Math.cos(yawRad);
      float sinY = (float)Math.sin(yawRad);

      addOctagonalSpindle(acc, 0.0F, h * 0.43F, 0.0F, rad * 0.96F, h * 0.36F, rad * 0.72F, 8, cosY, sinY);
      addOctagonalSpindle(acc, 0.0F, h * 0.87F, 0.0F, rad * 0.56F, h * 0.14F, rad * 0.56F, 6, cosY, sinY);
      addOctagonalSpindle(acc, -rad * 0.92F, h * 0.62F, 0.0F, rad * 0.34F, h * 0.22F, rad * 0.30F, 6, cosY, sinY);
      addOctagonalSpindle(acc, rad * 0.92F, h * 0.62F, 0.0F, rad * 0.34F, h * 0.22F, rad * 0.30F, 6, cosY, sinY);
      addOctagonalSpindle(acc, -rad * 0.38F, h * 0.20F, 0.0F, rad * 0.26F, h * 0.20F, rad * 0.26F, 6, cosY, sinY);
      addOctagonalSpindle(acc, rad * 0.38F, h * 0.20F, 0.0F, rad * 0.26F, h * 0.20F, rad * 0.26F, 6, cosY, sinY);

      return finalizeMeshFromTriangles(acc, null, w, h, bodyYaw, seed, true);
   }

   private static void addOctagonalSpindle(
      TriAccumulator acc, float cx, float cy, float cz, float rx, float ry, float rz, int sides, float cosY, float sinY
   ) {
      float topY = cy + ry;
      float botY = cy - ry;
      float upRingY = cy + ry * 0.36F;
      float loRingY = cy - ry * 0.36F;
      float ringScale = 0.82F;

      for (int i = 0; i < sides; i++) {
         float a0 = (float)(i * (Math.PI * 2.0) / sides);
         float a1 = (float)(((i + 1) % sides) * (Math.PI * 2.0) / sides);
         float c0 = (float)Math.cos(a0);
         float s0 = (float)Math.sin(a0);
         float c1 = (float)Math.cos(a1);
         float s1 = (float)Math.sin(a1);

         float ux0 = cx + c0 * rx * ringScale, uz0 = cz + s0 * rz * ringScale;
         float ux1 = cx + c1 * rx * ringScale, uz1 = cz + s1 * rz * ringScale;
         float mx0 = cx + c0 * rx, mz0 = cz + s0 * rz;
         float mx1 = cx + c1 * rx, mz1 = cz + s1 * rz;

         addRotTri(acc, cx, topY, cz, ux0, upRingY, uz0, ux1, upRingY, uz1, cosY, sinY);
         addRotTri(acc, ux0, upRingY, uz0, mx0, cy, mz0, mx1, cy, mz1, cosY, sinY);
         addRotTri(acc, ux0, upRingY, uz0, mx1, cy, mz1, ux1, upRingY, uz1, cosY, sinY);
         addRotTri(acc, mx0, cy, mz0, ux0, loRingY, uz0, ux1, loRingY, uz1, cosY, sinY);
         addRotTri(acc, mx0, cy, mz0, ux1, loRingY, uz1, mx1, cy, mz1, cosY, sinY);
         addRotTri(acc, cx, botY, cz, ux1, loRingY, uz1, ux0, loRingY, uz0, cosY, sinY);
      }
   }

   private static void addRotTri(
      TriAccumulator acc,
      float x0, float y0, float z0,
      float x1, float y1, float z1,
      float x2, float y2, float z2,
      float cosY, float sinY
   ) {
      acc.addTriangle(
         x0 * cosY - z0 * sinY, y0, x0 * sinY + z0 * cosY,
         x1 * cosY - z1 * sinY, y1, x1 * sinY + z1 * cosY,
         x2 * cosY - z2 * sinY, y2, x2 * sinY + z2 * cosY
      );
   }

   private static void fitHeightInPlace(float[] quads, float boxHeight) {
      float minY = Float.MAX_VALUE;
      float maxY = -Float.MAX_VALUE;
      for (int i = 0; i < quads.length; i += 3) {
         if (!Float.isFinite(quads[i]) || !Float.isFinite(quads[i + 1]) || !Float.isFinite(quads[i + 2])) {
            quads[i] = 0.0F;
            quads[i + 1] = 0.0F;
            quads[i + 2] = 0.0F;
         }
         minY = Math.min(minY, quads[i + 1]);
         maxY = Math.max(maxY, quads[i + 1]);
      }
      if (!Float.isFinite(minY) || !Float.isFinite(maxY)) {
         return;
      }
      float height = maxY - minY;
      if (height < 0.04F || boxHeight < 0.08F) {
         for (int i = 1; i < quads.length; i += 3) {
            quads[i] -= minY;
         }
         return;
      }
      float scale = Math.abs(height - boxHeight) / boxHeight >= 0.22F ? (boxHeight / height) : 1.0F;
      for (int i = 0; i < quads.length; i += 3) {
         quads[i] *= scale;
         quads[i + 1] = (quads[i + 1] - minY) * scale;
         quads[i + 2] *= scale;
      }
   }

   /** 残影用轻量不细分网格：直接保留原模型清爽方正棱面，避免多余内部对角线。 */
   private static CapturedMesh buildRawTriMesh(
      float[] rawQuads, float[] rawUvs, int quadCount, @Nullable ResourceLocation skinTex,
      float width, float height, float bodyYaw, long seed
   ) {
      TriAccumulator acc = new TriAccumulator(Math.min(MAX_TRIS, quadCount * 2));
      for (int q = 0; q < quadCount && acc.count < MAX_TRIS - 1; q++) {
         int o = q * 12;
         int uo = q * 8;
         acc.addTriangleUv(
            rawQuads[o], rawQuads[o + 1], rawQuads[o + 2],
            rawQuads[o + 3], rawQuads[o + 4], rawQuads[o + 5],
            rawQuads[o + 6], rawQuads[o + 7], rawQuads[o + 8],
            rawUvs[uo], rawUvs[uo + 1], rawUvs[uo + 2], rawUvs[uo + 3], rawUvs[uo + 4], rawUvs[uo + 5]
         );
         acc.addTriangleUv(
            rawQuads[o], rawQuads[o + 1], rawQuads[o + 2],
            rawQuads[o + 6], rawQuads[o + 7], rawQuads[o + 8],
            rawQuads[o + 9], rawQuads[o + 10], rawQuads[o + 11],
            rawUvs[uo], rawUvs[uo + 1], rawUvs[uo + 4], rawUvs[uo + 5], rawUvs[uo + 6], rawUvs[uo + 7]
         );
      }
      return finalizeMeshFromTriangles(acc, skinTex, width, height, bodyYaw, seed, false);
   }

   private static CapturedMesh buildSubdividedMesh(
      float[] rawQuads, float[] rawUvs, int quadCount, @Nullable ResourceLocation skinTex,
      float width, float height, float bodyYaw, long seed, boolean proxy
   ) {
      TriAccumulator acc = new TriAccumulator(Math.min(MAX_TRIS, quadCount * 4));
      int maxSubBudget = Math.max(1, MAX_TRIS / Math.max(1, quadCount * 2));
      int maxDiv = maxSubBudget >= 9 ? 3 : (maxSubBudget >= 4 ? 2 : 1);

      for (int q = 0; q < quadCount && acc.count < MAX_TRIS - 2; q++) {
         int o = q * 12;
         int uo = q * 8;
         float x0 = rawQuads[o], y0 = rawQuads[o + 1], z0 = rawQuads[o + 2];
         float x1 = rawQuads[o + 3], y1 = rawQuads[o + 4], z1 = rawQuads[o + 5];
         float x2 = rawQuads[o + 6], y2 = rawQuads[o + 7], z2 = rawQuads[o + 8];
         float x3 = rawQuads[o + 9], y3 = rawQuads[o + 10], z3 = rawQuads[o + 11];
         float u0 = rawUvs[uo], v0 = rawUvs[uo + 1];
         float u1 = rawUvs[uo + 2], v1 = rawUvs[uo + 3];
         float u2 = rawUvs[uo + 4], v2 = rawUvs[uo + 5];
         float u3 = rawUvs[uo + 6], v3 = rawUvs[uo + 7];

         float edgeU = Math.max(dist(x0, y0, z0, x1, y1, z1), dist(x3, y3, z3, x2, y2, z2));
         float edgeV = Math.max(dist(x0, y0, z0, x3, y3, z3), dist(x1, y1, z1, x2, y2, z2));
         int divU = Math.min(maxDiv, Math.max(1, (int)Math.ceil(edgeU / SUBDIV_EDGE_THRESHOLD)));
         int divV = Math.min(maxDiv, Math.max(1, (int)Math.ceil(edgeV / SUBDIV_EDGE_THRESHOLD)));
         if (acc.count + divU * divV * 2 > MAX_TRIS) {
            divU = 1;
            divV = 1;
         }

         for (int iv = 0; iv < divV; iv++) {
            float t0 = (float)iv / divV;
            float t1 = (float)(iv + 1) / divV;
            for (int iu = 0; iu < divU && acc.count < MAX_TRIS - 1; iu++) {
               float s0 = (float)iu / divU;
               float s1 = (float)(iu + 1) / divU;

               float ax = bilerp(x0, x1, x3, x2, s0, t0), ay = bilerp(y0, y1, y3, y2, s0, t0), az = bilerp(z0, z1, z3, z2, s0, t0);
               float bx = bilerp(x0, x1, x3, x2, s1, t0), by = bilerp(y0, y1, y3, y2, s1, t0), bz = bilerp(z0, z1, z3, z2, s1, t0);
               float cx = bilerp(x0, x1, x3, x2, s1, t1), cy = bilerp(y0, y1, y3, y2, s1, t1), cz = bilerp(z0, z1, z3, z2, s1, t1);
               float dx = bilerp(x0, x1, x3, x2, s0, t1), dy = bilerp(y0, y1, y3, y2, s0, t1), dz = bilerp(z0, z1, z3, z2, s0, t1);

               float au = bilerp(u0, u1, u3, u2, s0, t0), av = bilerp(v0, v1, v3, v2, s0, t0);
               float bu = bilerp(u0, u1, u3, u2, s1, t0), bv = bilerp(v0, v1, v3, v2, s1, t0);
               float cu = bilerp(u0, u1, u3, u2, s1, t1), cv = bilerp(v0, v1, v3, v2, s1, t1);
               float du = bilerp(u0, u1, u3, u2, s0, t1), dv = bilerp(v0, v1, v3, v2, s0, t1);

               acc.addTriangleUv(ax, ay, az, bx, by, bz, cx, cy, cz, au, av, bu, bv, cu, cv);
               acc.addTriangleUv(ax, ay, az, cx, cy, cz, dx, dy, dz, au, av, cu, cv, du, dv);
            }
         }
      }
      return finalizeMeshFromTriangles(acc, skinTex, width, height, bodyYaw, seed, proxy);
   }

   private static CapturedMesh finalizeMeshFromTriangles(
      TriAccumulator acc, @Nullable ResourceLocation skinTex, float width, float height, float bodyYaw, long seed, boolean proxy
   ) {
      int n = acc.count;
      float[] pos = Arrays.copyOf(acc.pos, n * 9);
      float[] uv = Arrays.copyOf(acc.uv, n * 6);
      float[] norm = new float[n * 3];
      float[] body = new float[n * 9];
      float[] center = new float[n * 3];
      float[] cellCenter = new float[n * 3];
      int[] cellHash = new int[n];
      int[] triHash = new int[n];

      float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
      float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
      float minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
      for (int i = 0; i < pos.length; i += 3) {
         minX = Math.min(minX, pos[i]); maxX = Math.max(maxX, pos[i]);
         minY = Math.min(minY, pos[i + 1]); maxY = Math.max(maxY, pos[i + 1]);
         minZ = Math.min(minZ, pos[i + 2]); maxZ = Math.max(maxZ, pos[i + 2]);
      }
      float spanX = Math.max(0.18F, (maxX - minX) * 0.5F);
      float spanY = Math.max(0.25F, maxY - minY);
      float spanZ = Math.max(0.18F, (maxZ - minZ) * 0.5F);
      float midX = (minX + maxX) * 0.5F;
      float midZ = (minZ + maxZ) * 0.5F;

      int seedInt = (int)(seed ^ (seed >>> 32));
      float cellScale = Math.max(0.20F, Math.min(0.45F, spanY * 0.18F));
      float invCell = 1.0F / cellScale;

      for (int t = 0; t < n; t++) {
         int p9 = t * 9;
         int p3 = t * 3;
         float x0 = pos[p9], y0 = pos[p9 + 1], z0 = pos[p9 + 2];
         float x1 = pos[p9 + 3], y1 = pos[p9 + 4], z1 = pos[p9 + 5];
         float x2 = pos[p9 + 6], y2 = pos[p9 + 7], z2 = pos[p9 + 8];

         float ux = x1 - x0, uy = y1 - y0, uz = z1 - z0;
         float vx = x2 - x0, vy = y2 - y0, vz = z2 - z0;
         float nx = uy * vz - uz * vy;
         float ny = uz * vx - ux * vz;
         float nz = ux * vy - uy * vx;
         float nLen = (float)Math.sqrt(nx * nx + ny * ny + nz * nz);
         if (nLen > 1.0E-5F) {
            nx /= nLen; ny /= nLen; nz /= nLen;
         } else {
            nx = 0.0F; ny = 1.0F; nz = 0.0F;
         }
         norm[p3] = nx; norm[p3 + 1] = ny; norm[p3 + 2] = nz;

         float cx = (x0 + x1 + x2) * (1.0F / 3.0F);
         float cy = (y0 + y1 + y2) * (1.0F / 3.0F);
         float cz = (z0 + z1 + z2) * (1.0F / 3.0F);
         center[p3] = cx; center[p3 + 1] = cy; center[p3 + 2] = cz;

         for (int v = 0; v < 3; v++) {
            int vo = p9 + v * 3;
            body[vo] = Mth.clamp((pos[vo] - midX) / spanX, -1.0F, 1.0F);
            body[vo + 1] = Mth.clamp((pos[vo + 1] - minY) / spanY, 0.0F, 1.0F);
            body[vo + 2] = Mth.clamp((pos[vo + 2] - midZ) / spanZ, -1.0F, 1.0F);
         }

         int gx = (int)Math.floor(cx * invCell);
         int gy = (int)Math.floor(cy * invCell);
         int gz = (int)Math.floor(cz * invCell);
         cellCenter[p3] = (gx + 0.5F) * cellScale;
         cellCenter[p3 + 1] = (gy + 0.5F) * cellScale;
         cellCenter[p3 + 2] = (gz + 0.5F) * cellScale;
         cellHash[t] = hashU32(gx * 73856093 ^ gy * 19349663 ^ gz * 83492791 ^ seedInt);
         triHash[t] = hashU32(t * 0x9E3779B9 ^ seedInt);
      }

      return new CapturedMesh(n, pos, uv, skinTex, norm, body, center, cellCenter, cellHash, triHash, width, height, bodyYaw, proxy);
   }

   private static float dist(float ax, float ay, float az, float bx, float by, float bz) {
      float dx = bx - ax, dy = by - ay, dz = bz - az;
      return (float)Math.sqrt(dx * dx + dy * dy + dz * dz);
   }

   private static float bilerp(float v00, float v10, float v01, float v11, float s, float t) {
      float a = v00 + (v10 - v00) * s;
      float b = v01 + (v11 - v01) * s;
      return a + (b - a) * t;
   }

   private static final class TriAccumulator {
      float[] pos;
      float[] uv;
      int count;

      TriAccumulator(int initialCap) {
         int cap = Math.max(32, initialCap);
         this.pos = new float[cap * 9];
         this.uv = new float[cap * 6];
      }

      void addTriangle(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2) {
         addTriangleUv(x0, y0, z0, x1, y1, z1, x2, y2, z2, 0.0F, 0.0F, 1.0F, 0.0F, 0.5F, 1.0F);
      }

      void addTriangleUv(
         float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
         float u0, float v0, float u1, float v1, float u2, float v2
      ) {
         if (this.count >= MAX_TRIS) {
            return;
         }
         int cap = this.pos.length / 9;
         if (this.count >= cap) {
            int nextCap = Math.min(MAX_TRIS, cap * 2);
            this.pos = Arrays.copyOf(this.pos, nextCap * 9);
            this.uv = Arrays.copyOf(this.uv, nextCap * 6);
         }
         int o9 = this.count * 9;
         this.pos[o9] = x0; this.pos[o9 + 1] = y0; this.pos[o9 + 2] = z0;
         this.pos[o9 + 3] = x1; this.pos[o9 + 4] = y1; this.pos[o9 + 5] = z1;
         this.pos[o9 + 6] = x2; this.pos[o9 + 7] = y2; this.pos[o9 + 8] = z2;
         int o6 = this.count * 6;
         this.uv[o6] = u0; this.uv[o6 + 1] = v0;
         this.uv[o6 + 2] = u1; this.uv[o6 + 3] = v1;
         this.uv[o6 + 4] = u2; this.uv[o6 + 5] = v2;
         this.count++;
      }
   }

   private static final class QuadCollector implements VertexConsumer {
      private float[] pos = new float[256 * 12];
      private float[] uv = new float[256 * 8];
      private int vertCount;
      private float curX, curY, curZ;
      private float curU, curV;

      int quadCount() {
         return this.vertCount / 4;
      }

      float[] copyQuads() {
         return Arrays.copyOf(this.pos, this.quadCount() * 12);
      }

      float[] copyUvs() {
         return Arrays.copyOf(this.uv, this.quadCount() * 8);
      }

      @Override
      public void vertex(
         float x, float y, float z,
         float r, float g, float b, float a,
         float u, float v, int overlay, int light,
         float nx, float ny, float nz
      ) {
         this.curX = x;
         this.curY = y;
         this.curZ = z;
         this.curU = u;
         this.curV = v;
         this.endVertex();
      }

      @Override
      public VertexConsumer vertex(double x, double y, double z) {
         this.curX = (float)x;
         this.curY = (float)y;
         this.curZ = (float)z;
         return this;
      }

      @Override
      public VertexConsumer color(int r, int g, int b, int a) {
         return this;
      }

      @Override
      public VertexConsumer uv(float u, float v) {
         this.curU = u;
         this.curV = v;
         return this;
      }

      @Override
      public VertexConsumer overlayCoords(int u, int v) {
         return this;
      }

      @Override
      public VertexConsumer uv2(int u, int v) {
         return this;
      }

      @Override
      public VertexConsumer normal(float x, float y, float z) {
         return this;
      }

      @Override
      public void endVertex() {
         if (this.vertCount >= MAX_RAW_QUADS * 4) {
            return;
         }
         int posCap = this.pos.length / 3;
         if (this.vertCount >= posCap) {
            int nextCap = Math.min(MAX_RAW_QUADS * 4, posCap * 2);
            this.pos = Arrays.copyOf(this.pos, nextCap * 3);
            this.uv = Arrays.copyOf(this.uv, nextCap * 2);
         }
         int o3 = this.vertCount * 3;
         this.pos[o3] = this.curX;
         this.pos[o3 + 1] = this.curY;
         this.pos[o3 + 2] = this.curZ;
         int o2 = this.vertCount * 2;
         this.uv[o2] = this.curU;
         this.uv[o2 + 1] = this.curV;
         this.vertCount++;
      }

      @Override
      public void defaultColor(int r, int g, int b, int a) {
      }

      @Override
      public void unsetDefaultColor() {
      }
   }
}
