package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 星穹引擎独立 3D 活体网格抓拍与自适应晶格细分工具（公共底座）。
 * <p>
 * 完全独立于湮灭之刃旧 {@code AfterimageCapture}（零耦合、零改动旧刀代码），
 * 供 SE 1 满层 Voronoi {@code FROST_CRACK} 晶化瓦解与 SE 2 双斜切 {@code STRING_SLICE} 刚体滑移统一复用：
 * <ul>
 *   <li>零 GL 状态 CPU 模型采集：完整保存与复原实体动画姿态，并按碰撞箱高度校准特殊缩放生物；</li>
 *   <li>大面自适应晶格细分：对边长大于 {@code 0.28} 格的躯干大面自动拆分为 {@code 2×2 ~ 3×3} 多面体晶块（上限 {@code 2048} 三角形），彻底消除原版大块面碎裂感；</li>
 *   <li>同源 32 位整型哈希 {@link #hashU32(int)}（与 {@code st_common.glsl} 的 {@code stHashU32} 位级一致）绑定体表 3D Voronoi 晶胞中心与随机种子；</li>
 *   <li>非标准生物 / GeckoLib Boss / 网络延迟已销毁实体自动生成高精多面体晶化代理体兜底，杜绝空白隐形。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisEntityMeshCapture {
   /** 单实体原始四边形抓拍上限。 */
   private static final int MAX_RAW_QUADS = 768;
   /** 细分后的三角形硬上限（兼顾极繁碎晶与 60+ FPS 流畅度）。 */
   public static final int MAX_TRIS = 2048;
   /** 触发自适应细分的边长阈值（米）。 */
   private static final float SUBDIV_EDGE_THRESHOLD = 0.28F;
   /** 连续抓拍异常熔断阈值（按 EntityType 隔离）。 */
   private static final int MAX_CONSECUTIVE_FAILURES = 4;

   private static final Map<EntityType<?>, Integer> TYPE_FAILURE_COUNTS = new HashMap<>();

   private StellarisEntityMeshCapture() {
   }

   /** 清除按生物类型记录的抓拍熔断计数（切换世界或重置诊断时调用）。 */
   public static void resetDiagnostics() {
      TYPE_FAILURE_COUNTS.clear();
   }

   /**
    * 与 {@code st_common.glsl} 中 {@code stHashU32} 位级一致的 32 位整数混洗哈希。
    */
   public static int hashU32(int x) {
      x ^= x >>> 16;
      x *= 0x7feb352d;
      x ^= x >>> 15;
      x *= 0x846ca68b;
      x ^= x >>> 16;
      return x;
   }

   /** 将 32 位整型哈希映射至 {@code [0, 1]} 浮点。 */
   public static float hashU32Float(int x) {
      return (hashU32(x) & 0x00FFFFFF) / 16777215.0F;
   }

   /**
    * 抓拍后的纯数组 SoA 3D 活体网格快照（坐标均以实体脚底为原点，单位为世界米）。
    */
   public static final class CapturedMesh {
      public final int triCount;
      /** 每三角形 9 个浮点：v0.xyz, v1.xyz, v2.xyz（相对脚底）。 */
      public final float[] triPos;
      /** 每三角形 6 个浮点：原始生物皮肤 UV0（u0, v0, u1, v1, u2, v2；代理体为体表映射 UV）。 */
      public final float[] triUv;
      /** 原始生物皮肤贴图路径（非标准渲染器或晶化代理体为 null）。 */
      @Nullable public final ResourceLocation textureLocation;
      /** 每三角形 3 个浮点：单位几何外法线。 */
      public final float[] triNorm;
      /** 每三角形 9 个浮点：归一化体表坐标 (bx, by, bz) ∈ [-1,1]×[0,1]×[-1,1]。 */
      public final float[] triBodyCoord;
      /** 每三角形 3 个浮点：三角形局部质心。 */
      public final float[] triCenter;
      /** 每三角形 3 个浮点：所属 3D Voronoi 晶胞中心（使同晶胞子面协同剥离与自旋）。 */
      public final float[] cellCenter;
      /** 每三角形 1 个同源整型晶胞哈希。 */
      public final int[] cellHash;
      /** 每三角形 1 个独立微面哈希。 */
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

   /**
    * 优先抓拍真实活体模型，若生物不可抓拍（非标准渲染器 / GeckoLib / 已被销毁）则无缝回退为等尺寸高精多面体晶化代理体。
    */
   public static CapturedMesh captureOrProxy(@Nullable LivingEntity entity, float fallbackWidth, float fallbackHeight, long seed) {
      float width = entity != null ? Math.max(0.35F, entity.getBbWidth()) : Math.max(0.35F, fallbackWidth);
      float height = entity != null ? Math.max(0.50F, entity.getBbHeight()) : Math.max(0.50F, fallbackHeight);
      float yaw = entity != null ? entity.yBodyRot : (hashU32Float((int)seed) * 360.0F);
      if (entity != null) {
         CapturedMesh live = captureLiving(entity, seed);
         if (live != null && live.triCount > 0) {
            return live;
         }
      }
      return createCrystalProxy(width, height, yaw, seed);
   }

   /**
    * 对使用 {@link LivingEntityRenderer} 的生物执行零 GL 状态 3D 网格抓拍与自适应晶格细分。
    */
   @Nullable
   @SuppressWarnings("unchecked")
   public static CapturedMesh captureLiving(LivingEntity entity, long seed) {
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
         model.renderToBuffer(pose, collector, 0xF000F0, OverlayTexture.NO_OVERLAY);
         collector.flushPending();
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
         return buildSubdividedMesh(rawQuads, rawUvs, quadCount, skinTex, Math.max(0.35F, entity.getBbWidth()), Math.max(0.50F, entity.getBbHeight()), entity.yBodyRot, seed, false);
      } catch (RuntimeException exception) {
         TYPE_FAILURE_COUNTS.merge(entity.getType(), 1, Integer::sum);
         AnnihilationBladeEX.LOGGER.debug("[Stellaris Engine] Entity mesh capture fallback for {}: {}", entity.getType(), exception.toString());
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
    * 为非标准渲染器生物 / 特殊 Boss / 已离场实体构造高精多面体晶化人形/躯干代理网格。
    * 由 8 棱钻石切割主躯干、多面体头部晶核与 4 枚环绕悬浮晶甲组成，确保碎解视觉依然轮廓锐利。
    */
   public static CapturedMesh createCrystalProxy(float width, float height, float bodyYaw, long seed) {
      float w = Math.max(0.35F, width);
      float h = Math.max(0.60F, height);
      float rad = Math.max(0.24F, w * 0.48F);

      TriAccumulator acc = new TriAccumulator(320);
      float yawRad = (float)Math.toRadians(bodyYaw);
      float cosY = (float)Math.cos(yawRad);
      float sinY = (float)Math.sin(yawRad);

      // 1. 主躯干 8 面双锥钻石体（0.08h ~ 0.78h）
      addOctagonalSpindle(acc, 0.0F, h * 0.43F, 0.0F, rad * 0.96F, h * 0.36F, rad * 0.72F, 8, cosY, sinY);
      // 2. 头部晶核（0.76h ~ 1.00h）
      addOctagonalSpindle(acc, 0.0F, h * 0.87F, 0.0F, rad * 0.56F, h * 0.14F, rad * 0.56F, 6, cosY, sinY);
      // 3. 左右肩甲与双侧护翼棱晶（增加剪影层次感）
      addOctagonalSpindle(acc, -rad * 0.92F, h * 0.62F, 0.0F, rad * 0.34F, h * 0.22F, rad * 0.30F, 6, cosY, sinY);
      addOctagonalSpindle(acc, rad * 0.92F, h * 0.62F, 0.0F, rad * 0.34F, h * 0.22F, rad * 0.30F, 6, cosY, sinY);
      // 4. 下肢双晶柱（0.00h ~ 0.38h）
      addOctagonalSpindle(acc, -rad * 0.38F, h * 0.20F, 0.0F, rad * 0.26F, h * 0.20F, rad * 0.26F, 6, cosY, sinY);
      addOctagonalSpindle(acc, rad * 0.38F, h * 0.20F, 0.0F, rad * 0.26F, h * 0.20F, rad * 0.26F, 6, cosY, sinY);

      return finalizeMeshFromTriangles(acc, null, w, h, bodyYaw, seed, true);
   }

   private static void addOctagonalSpindle(
      TriAccumulator acc,
      float cx,
      float cy,
      float cz,
      float rx,
      float ry,
      float rz,
      int sides,
      float cosY,
      float sinY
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

         float ux0 = cx + c0 * rx * ringScale;
         float uz0 = cz + s0 * rz * ringScale;
         float ux1 = cx + c1 * rx * ringScale;
         float uz1 = cz + s1 * rz * ringScale;

         float mx0 = cx + c0 * rx;
         float mz0 = cz + s0 * rz;
         float mx1 = cx + c1 * rx;
         float mz1 = cz + s1 * rz;

         // 顶锥
         addRotTri(acc, cx, topY, cz, ux0, upRingY, uz0, ux1, upRingY, uz1, cosY, sinY);
         // 上腰斜面
         addRotTri(acc, ux0, upRingY, uz0, mx0, cy, mz0, mx1, cy, mz1, cosY, sinY);
         addRotTri(acc, ux0, upRingY, uz0, mx1, cy, mz1, ux1, upRingY, uz1, cosY, sinY);
         // 下腰斜面
         addRotTri(acc, mx0, cy, mz0, ux0, loRingY, uz0, ux1, loRingY, uz1, cosY, sinY);
         addRotTri(acc, mx0, cy, mz0, ux1, loRingY, uz1, mx1, cy, mz1, cosY, sinY);
         // 底锥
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
      float rx0 = x0 * cosY - z0 * sinY;
      float rz0 = x0 * sinY + z0 * cosY;
      float rx1 = x1 * cosY - z1 * sinY;
      float rz1 = x1 * sinY + z1 * cosY;
      float rx2 = x2 * cosY - z2 * sinY;
      float rz2 = x2 * sinY + z2 * cosY;
      acc.addTriangle(rx0, y0, rz0, rx1, y1, rz1, rx2, y2, rz2);
   }

   private static void fitHeightInPlace(float[] quads, float boxHeight) {
      float minY = Float.MAX_VALUE;
      float maxY = -Float.MAX_VALUE;
      for (int i = 1; i < quads.length; i += 3) {
         minY = Math.min(minY, quads[i]);
         maxY = Math.max(maxY, quads[i]);
      }
      float height = maxY - minY;
      if (height < 0.08F || boxHeight < 0.08F) {
         return;
      }
      // 贴齐脚底 Y=0，并在高度偏差超 22% 时按碰撞箱等比校准（兼容史莱姆、巨人与幼体）
      float scale = Math.abs(height - boxHeight) / boxHeight >= 0.22F ? (boxHeight / height) : 1.0F;
      for (int i = 0; i < quads.length; i += 3) {
         quads[i] *= scale;
         quads[i + 1] = (quads[i + 1] - minY) * scale;
         quads[i + 2] *= scale;
      }
   }

   private static CapturedMesh buildSubdividedMesh(
      float[] rawQuads,
      float[] rawUvs,
      int quadCount,
      @Nullable ResourceLocation skinTex,
      float width,
      float height,
      float bodyYaw,
      long seed,
      boolean proxy
   ) {
      // 估算所需三角形容量并在大模型下动态控制细分档位，确保绝不超过 MAX_TRIS
      int maxSubdivPerAxis = quadCount > 320 ? 1 : (quadCount > 140 ? 2 : 3);
      TriAccumulator acc = new TriAccumulator(Math.min(MAX_TRIS, Math.max(64, quadCount * 4)));

      for (int q = 0; q < quadCount && acc.count < MAX_TRIS; q++) {
         int base = q * 12;
         int uvBase = q * 8;
         float x0 = rawQuads[base];
         float y0 = rawQuads[base + 1];
         float z0 = rawQuads[base + 2];
         float x1 = rawQuads[base + 3];
         float y1 = rawQuads[base + 4];
         float z1 = rawQuads[base + 5];
         float x2 = rawQuads[base + 6];
         float y2 = rawQuads[base + 7];
         float z2 = rawQuads[base + 8];
         float x3 = rawQuads[base + 9];
         float y3 = rawQuads[base + 10];
         float z3 = rawQuads[base + 11];

         float tu0 = rawUvs[uvBase];
         float tv0 = rawUvs[uvBase + 1];
         float tu1 = rawUvs[uvBase + 2];
         float tv1 = rawUvs[uvBase + 3];
         float tu2 = rawUvs[uvBase + 4];
         float tv2 = rawUvs[uvBase + 5];
         float tu3 = rawUvs[uvBase + 6];
         float tv3 = rawUvs[uvBase + 7];

         float lenU = Math.max(dist(x0, y0, z0, x1, y1, z1), dist(x3, y3, z3, x2, y2, z2));
         float lenV = Math.max(dist(x0, y0, z0, x3, y3, z3), dist(x1, y1, z1, x2, y2, z2));
         if (lenU < 1.0E-4F || lenV < 1.0E-4F) {
            continue;
         }

         int nx = Math.max(1, Math.min(maxSubdivPerAxis, (int)Math.ceil(lenU / SUBDIV_EDGE_THRESHOLD)));
         int ny = Math.max(1, Math.min(maxSubdivPerAxis, (int)Math.ceil(lenV / SUBDIV_EDGE_THRESHOLD)));
         int remainingSlots = MAX_TRIS - acc.count;
         while (nx * ny * 2 > remainingSlots && (nx > 1 || ny > 1)) {
            if (nx >= ny && nx > 1) {
               nx--;
            } else if (ny > 1) {
               ny--;
            }
         }

         for (int iy = 0; iy < ny; iy++) {
            float v0 = iy / (float)ny;
            float v1 = (iy + 1) / (float)ny;
            for (int ix = 0; ix < nx; ix++) {
               float u0 = ix / (float)nx;
               float u1 = (ix + 1) / (float)nx;

               float ax = bilerp(x0, x1, x3, x2, u0, v0);
               float ay = bilerp(y0, y1, y3, y2, u0, v0);
               float az = bilerp(z0, z1, z3, z2, u0, v0);
               float au = bilerp(tu0, tu1, tu3, tu2, u0, v0);
               float av = bilerp(tv0, tv1, tv3, tv2, u0, v0);

               float bx = bilerp(x0, x1, x3, x2, u1, v0);
               float by = bilerp(y0, y1, y3, y2, u1, v0);
               float bz = bilerp(z0, z1, z3, z2, u1, v0);
               float bu = bilerp(tu0, tu1, tu3, tu2, u1, v0);
               float bv = bilerp(tv0, tv1, tv3, tv2, u1, v0);

               float cx = bilerp(x0, x1, x3, x2, u1, v1);
               float cy = bilerp(y0, y1, y3, y2, u1, v1);
               float cz = bilerp(z0, z1, z3, z2, u1, v1);
               float cu = bilerp(tu0, tu1, tu3, tu2, u1, v1);
               float cv = bilerp(tv0, tv1, tv3, tv2, u1, v1);

               float dx = bilerp(x0, x1, x3, x2, u0, v1);
               float dy = bilerp(y0, y1, y3, y2, u0, v1);
               float dz = bilerp(z0, z1, z3, z2, u0, v1);
               float du = bilerp(tu0, tu1, tu3, tu2, u0, v1);
               float dv = bilerp(tv0, tv1, tv3, tv2, u0, v1);

               // 交替对角线切分形成有机多面体晶体棱面，而非整齐砖格
               if (((ix + iy + q) & 1) == 0) {
                  acc.addTriangleUv(ax, ay, az, au, av, bx, by, bz, bu, bv, cx, cy, cz, cu, cv);
                  acc.addTriangleUv(ax, ay, az, au, av, cx, cy, cz, cu, cv, dx, dy, dz, du, dv);
               } else {
                  acc.addTriangleUv(ax, ay, az, au, av, bx, by, bz, bu, bv, dx, dy, dz, du, dv);
                  acc.addTriangleUv(bx, by, bz, bu, bv, cx, cy, cz, cu, cv, dx, dy, dz, du, dv);
               }
            }
         }
      }

      return finalizeMeshFromTriangles(acc, skinTex, width, height, bodyYaw, seed, proxy);
   }

   private static CapturedMesh finalizeMeshFromTriangles(
      TriAccumulator acc,
      @Nullable ResourceLocation skinTex,
      float fallbackWidth,
      float fallbackHeight,
      float bodyYaw,
      long seed,
      boolean proxy
   ) {
      int triCount = acc.count;
      if (triCount <= 0) {
         return proxy
            ? new CapturedMesh(0, new float[0], new float[0], null, new float[0], new float[0], new float[0], new float[0], new int[0], new int[0], fallbackWidth, fallbackHeight, bodyYaw, true)
            : createCrystalProxy(fallbackWidth, fallbackHeight, bodyYaw, seed);
      }
      float[] triPos = new float[triCount * 9];
      System.arraycopy(acc.pos, 0, triPos, 0, triCount * 9);
      float[] triUv = new float[triCount * 6];
      System.arraycopy(acc.uv, 0, triUv, 0, triCount * 6);

      // 统计真实包围盒用于归一化体表坐标 (bx, by, bz)
      float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
      float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
      float minZ = Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;
      for (int i = 0; i < triPos.length; i += 3) {
         float x = triPos[i];
         float y = triPos[i + 1];
         float z = triPos[i + 2];
         minX = Math.min(minX, x);
         maxX = Math.max(maxX, x);
         minY = Math.min(minY, y);
         maxY = Math.max(maxY, y);
         minZ = Math.min(minZ, z);
         maxZ = Math.max(maxZ, z);
      }

      float midX = (minX + maxX) * 0.5F;
      float midZ = (minZ + maxZ) * 0.5F;
      float halfX = Math.max(0.18F, (maxX - minX) * 0.5F);
      float spanY = Math.max(0.35F, maxY - minY);
      float halfZ = Math.max(0.18F, (maxZ - minZ) * 0.5F);

      float[] triNorm = new float[triCount * 3];
      float[] triBodyCoord = new float[triCount * 9];
      float[] triCenter = new float[triCount * 3];
      float[] cellCenter = new float[triCount * 3];
      int[] cellHash = new int[triCount];
      int[] triHash = new int[triCount];

      int seedInt = hashU32((int)(seed ^ (seed >>> 32)));
      // 体表 3D Voronoi 晶胞网格频率（每具躯体约分裂为 35~80 块有机晶体）
      float cellFreqX = 2.4F;
      float cellFreqY = 4.2F;
      float cellFreqZ = 2.4F;

      for (int t = 0; t < triCount; t++) {
         int pBase = t * 9;
         float x0 = triPos[pBase], y0 = triPos[pBase + 1], z0 = triPos[pBase + 2];
         float x1 = triPos[pBase + 3], y1 = triPos[pBase + 4], z1 = triPos[pBase + 5];
         float x2 = triPos[pBase + 6], y2 = triPos[pBase + 7], z2 = triPos[pBase + 8];

         // 质心
         float cx = (x0 + x1 + x2) * (1.0F / 3.0F);
         float cy = (y0 + y1 + y2) * (1.0F / 3.0F);
         float cz = (z0 + z1 + z2) * (1.0F / 3.0F);
         int cBase = t * 3;
         triCenter[cBase] = cx;
         triCenter[cBase + 1] = cy;
         triCenter[cBase + 2] = cz;

         // 几何法线（退化时回退体心外法线）
         float e1x = x1 - x0, e1y = y1 - y0, e1z = z1 - z0;
         float e2x = x2 - x0, e2y = y2 - y0, e2z = z2 - z0;
         float nx = e1y * e2z - e1z * e2y;
         float ny = e1z * e2x - e1x * e2z;
         float nz = e1x * e2y - e1y * e2x;
         float nLen2 = nx * nx + ny * ny + nz * nz;
         if (nLen2 > 1.0E-10F) {
            float inv = 1.0F / (float)Math.sqrt(nLen2);
            nx *= inv;
            ny *= inv;
            nz *= inv;
         } else {
            float rx = cx - midX;
            float ry = cy - (minY + spanY * 0.5F);
            float rz = cz - midZ;
            float rLen = (float)Math.sqrt(rx * rx + ry * ry + rz * rz);
            if (rLen > 1.0E-5F) {
               nx = rx / rLen;
               ny = ry / rLen;
               nz = rz / rLen;
            } else {
               nx = 0.0F;
               ny = 1.0F;
               nz = 0.0F;
            }
         }
         triNorm[cBase] = nx;
         triNorm[cBase + 1] = ny;
         triNorm[cBase + 2] = nz;

         // 逐顶点归一化体表坐标 (bx, by, bz)
         for (int v = 0; v < 3; v++) {
            int vi = pBase + v * 3;
            triBodyCoord[vi] = Mth.clamp((triPos[vi] - midX) / halfX, -1.0F, 1.0F);
            triBodyCoord[vi + 1] = Mth.clamp((triPos[vi + 1] - minY) / spanY, 0.0F, 1.0F);
            triBodyCoord[vi + 2] = Mth.clamp((triPos[vi + 2] - midZ) / halfZ, -1.0F, 1.0F);
         }

         // 2×2×2 最近邻 3D 抖动 Voronoi 晶胞聚类（将同晶胞内相邻小三角绑定为协同飞散的整块水晶碎片）
         float gx = ((cx - midX) / halfX) * cellFreqX;
         float gy = ((cy - minY) / spanY) * cellFreqY;
         float gz = ((cz - midZ) / halfZ) * cellFreqZ;
         int ixBase = (int)Math.floor(gx - 0.5F);
         int iyBase = (int)Math.floor(gy - 0.5F);
         int izBase = (int)Math.floor(gz - 0.5F);

         float bestD2 = Float.MAX_VALUE;
         int bestCellId = seedInt ^ t;
         float bestBx = 0.0F, bestBy = 0.5F, bestBz = 0.0F;
         for (int dx = 0; dx <= 1; dx++) {
            for (int dy = 0; dy <= 1; dy++) {
               for (int dz = 0; dz <= 1; dz++) {
                  int cxId = ixBase + dx;
                  int cyId = iyBase + dy;
                  int czId = izBase + dz;
                  int cid = hashU32(seedInt ^ (cxId * 73856093) ^ (cyId * 19349663) ^ (czId * 83492791));
                  float jx = cxId + 0.18F + 0.64F * hashU32Float(cid + 17);
                  float jy = cyId + 0.18F + 0.64F * hashU32Float(cid + 59);
                  float jz = czId + 0.18F + 0.64F * hashU32Float(cid + 131);
                  float ddx = gx - jx;
                  float ddy = gy - jy;
                  float ddz = gz - jz;
                  float d2 = ddx * ddx + ddy * ddy + ddz * ddz;
                  if (d2 < bestD2) {
                     bestD2 = d2;
                     bestCellId = cid;
                     bestBx = jx / cellFreqX;
                     bestBy = jy / cellFreqY;
                     bestBz = jz / cellFreqZ;
                  }
               }
            }
         }
         cellHash[t] = bestCellId;
         triHash[t] = hashU32(seedInt ^ (t * 0x9e3779b9));
         cellCenter[cBase] = midX + bestBx * halfX;
         cellCenter[cBase + 1] = minY + bestBy * spanY;
         cellCenter[cBase + 2] = midZ + bestBz * halfZ;
      }

      float finalWidth = Math.max(fallbackWidth, Math.max(maxX - minX, maxZ - minZ));
      float finalHeight = Math.max(fallbackHeight, spanY);
      return new CapturedMesh(triCount, triPos, triUv, skinTex, triNorm, triBodyCoord, triCenter, cellCenter, cellHash, triHash, finalWidth, finalHeight, bodyYaw, proxy);
   }

   private static float dist(float x0, float y0, float z0, float x1, float y1, float z1) {
      float dx = x1 - x0;
      float dy = y1 - y0;
      float dz = z1 - z0;
      return (float)Math.sqrt(dx * dx + dy * dy + dz * dz);
   }

   private static float bilerp(float v00, float v10, float v01, float v11, float u, float v) {
      float top = v00 + (v10 - v00) * u;
      float bot = v01 + (v11 - v01) * u;
      return top + (bot - top) * v;
   }

   private static final class TriAccumulator {
      float[] pos;
      float[] uv;
      int count;

      TriAccumulator(int initialCapacity) {
         int cap = Math.max(16, initialCapacity);
         this.pos = new float[cap * 9];
         this.uv = new float[cap * 6];
      }

      void addTriangle(
         float x0, float y0, float z0,
         float x1, float y1, float z1,
         float x2, float y2, float z2
      ) {
         this.addTriangleUv(x0, y0, z0, 0.0F, 0.0F, x1, y1, z1, 1.0F, 0.0F, x2, y2, z2, 0.5F, 1.0F);
      }

      void addTriangleUv(
         float x0, float y0, float z0, float u0, float v0,
         float x1, float y1, float z1, float u1, float v1,
         float x2, float y2, float z2, float u2, float v2
      ) {
         if (this.count >= MAX_TRIS) {
            return;
         }
         int idx = this.count * 9;
         int uvIdx = this.count * 6;
         if (idx + 9 > this.pos.length) {
            int nextTris = Math.min(MAX_TRIS, Math.max(this.count + 1, (this.pos.length / 9) * 2));
            float[] grown = new float[nextTris * 9];
            System.arraycopy(this.pos, 0, grown, 0, idx);
            this.pos = grown;
            float[] grownUv = new float[nextTris * 6];
            System.arraycopy(this.uv, 0, grownUv, 0, uvIdx);
            this.uv = grownUv;
         }
         this.pos[idx] = x0;
         this.pos[idx + 1] = y0;
         this.pos[idx + 2] = z0;
         this.pos[idx + 3] = x1;
         this.pos[idx + 4] = y1;
         this.pos[idx + 5] = z1;
         this.pos[idx + 6] = x2;
         this.pos[idx + 7] = y2;
         this.pos[idx + 8] = z2;
         this.uv[uvIdx] = u0;
         this.uv[uvIdx + 1] = v0;
         this.uv[uvIdx + 2] = u1;
         this.uv[uvIdx + 3] = v1;
         this.uv[uvIdx + 4] = u2;
         this.uv[uvIdx + 5] = v2;
         this.count++;
      }
   }

   /** 零 GL 状态四边形顶点收集器（适配 1.21.1 无 endVertex 延迟发射规范，同步采集原始生物皮肤 UV0）。 */
   private static final class QuadCollector implements VertexConsumer {
      private final float[] data = new float[MAX_RAW_QUADS * 12];
      private final float[] uvData = new float[MAX_RAW_QUADS * 8];
      private int vertices;
      private boolean hasPending;
      private float px;
      private float py;
      private float pz;
      private float pu;
      private float pv;

      void flushPending() {
         if (this.hasPending) {
            this.push(this.px, this.py, this.pz, this.pu, this.pv);
            this.hasPending = false;
         }
      }

      int quadCount() {
         return this.vertices / 4;
      }

      float[] copyQuads() {
         int len = this.quadCount() * 12;
         float[] out = new float[len];
         System.arraycopy(this.data, 0, out, 0, len);
         return out;
      }

      float[] copyUvs() {
         int len = this.quadCount() * 8;
         float[] out = new float[len];
         System.arraycopy(this.uvData, 0, out, 0, len);
         return out;
      }

      private void push(float x, float y, float z, float u, float v) {
         int idx = this.vertices * 3;
         if (idx + 3 > this.data.length) {
            return;
         }
         this.data[idx] = x;
         this.data[idx + 1] = y;
         this.data[idx + 2] = z;
         int uvIdx = this.vertices * 2;
         this.uvData[uvIdx] = u;
         this.uvData[uvIdx + 1] = v;
         this.vertices++;
      }

      @Override
      public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
         this.flushPending();
         this.push(x, y, z, u, v);
      }

      @Override
      public VertexConsumer addVertex(float x, float y, float z) {
         this.flushPending();
         this.px = x;
         this.py = y;
         this.pz = z;
         this.pu = 0.0F;
         this.pv = 0.0F;
         this.hasPending = true;
         return this;
      }

      @Override
      public VertexConsumer setColor(int r, int g, int b, int a) {
         return this;
      }

      @Override
      public VertexConsumer setUv(float u, float v) {
         this.pu = u;
         this.pv = v;
         return this;
      }

      @Override
      public VertexConsumer setUv1(int u, int v) {
         return this;
      }

      @Override
      public VertexConsumer setUv2(int u, int v) {
         return this;
      }

      @Override
      public VertexConsumer setNormal(float x, float y, float z) {
         return this;
      }
   }
}
