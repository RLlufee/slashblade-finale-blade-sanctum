package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisTemporalRequest;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.pattern.CurvaturePattern;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL32;
import org.lwjgl.opengl.GLCapabilities;

/**
 * SE 4「曲率撕裂（Curvature Rupture）」客户端随身领域编排器（Step 6.1 + Step 6.2 完整版）。
 * <p>
 * 完整协同六大渲染层级，实现纯粹广义相对论度规美学（零多余星海薄帘、零前景鬼影、泡内激战 100% 通透）：
 * <ol>
 *   <li><b>Stage 1b {@code MODULATE}（{@code st_curvature_caustic}）</b>：复用全局静态 36 顶点 CCW 单位立方体 VBO，
 *       以 {@code GL_FRONT + GL_DEPTH_CLAMP} + 硬件 {@code GL_DST_COLOR, GL_SRC_ALPHA} 单 Pass 同时输出领域与最多 8 座重力井的物理压暗暗影与旋转引力透镜星芒焦散；</li>
 *   <li><b>Stage 2a {@code GEOMETRY} · 64×64 真 3D 爱因斯坦橡胶膜重力漏斗（{@code st_curvature_funnel_body / hdr}）</b>：
 *       全场景单帧合批，共享 D24 硬件真自遮挡 + 双深度防穿墙，4×4 地形起伏贴合 + 喉底深渊漩涡光子环；</li>
 *   <li><b>Stage 2a {@code GEOMETRY} · 双交叉倾斜自旋 3D 约束环 × 束缚锁扣（{@code st_curvature_cage_body / hdr}）</b>：
 *       同帧单次构筑 VBO 并复用于 body/hdr 共享 D24 自遮挡，4 段离散应力充能弧实时联动，预埋 Step 6.3 虫洞捏缩接口；</li>
 *   <li><b>Stage 2a {@code GEOMETRY} · 层 A 真 3D 活体量子时间相移重影（{@code st_curvature_ghost}）</b>：
 *       复用 {@link StellarisEntityMeshCapture} 懒缓存抓拍底座，渲染前导冷青蓝移与滞后多普勒红移双切片；</li>
 *   <li><b>Stage 2a {@code GEOMETRY} · 赤道 144 刻度游标环 &amp; 4 方位锚桩（{@code st_curvature_ring_body / hdr}）</b>：
 *       全场景单帧合批至共享动态 VBO，带阿库别瑞前蓝后红相位微染；</li>
 *   <li><b>Stage 4 {@code SCENE}（{@code st_curvature_domain}）+ Stage 4b {@code TEMPORAL}（{@code st_temporal_ghost}）</b>：
 *       双输出阿库别瑞泡壁/3×3 体素星盘经纬网/12 棱解析框线，叠加引擎级 {@code 1.5/255} 严苛死区局部历史帧时间重投影残影（100% 施法者与第一人称豁免）。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class CurvatureDomainFx extends StellarisEffect {
   private static final int RING_SEGMENTS = 96;
   private static final int MAX_DOMAINS = CurvaturePattern.MAX_CONCURRENT_DOMAINS;
   private static final int MAX_WELLS = CurvaturePattern.MAX_VISUAL_WELLS;

   // 全局共享单帧合批零 GC 缓冲与遥测计数器
   private static int lastSubmittedFrame = -1;
   private static int lastGeoPrepFrame = -1;
   private static int lastCustomBodyFrame = -1;
   private static int lastCustomHdrFrame = -1;
   private static int lastBatchedDomainCount;
   private static int lastBatchedWellCount;
   private static int lastFunnelCount;
   private static int lastCageCount;
   private static int lastGhostCount;
   private static int lastTemporalZoneCount;
   private static int lastTemporalFrame = -1;
   private static final List<CurvatureDomainFx> FRAME_DOMAINS = new ArrayList<>(4);
   private static final List<CurvatureDomainFx> GEO_DOMAINS = new ArrayList<>(4);
   private static final List<StellarisGravityFunnelRenderer.FunnelDesc> FUNNEL_DESCS = new ArrayList<>(MAX_WELLS);
   private static final List<StellarisCurvatureCageRenderer.CageDesc> CAGE_DESCS = new ArrayList<>(MAX_WELLS);
   private static final List<StellarisCurvatureGhostRenderer.GhostDesc> GHOST_DESCS = new ArrayList<>(MAX_WELLS);
   private static final float[] BUF_DOM_POS_RAD = new float[MAX_DOMAINS * 4];
   private static final float[] BUF_DOM_FORWARD = new float[MAX_DOMAINS * 4];
   private static final float[] BUF_DOM_TIMING = new float[MAX_DOMAINS * 4];
   private static final float[] BUF_DOM_SCREEN = new float[MAX_DOMAINS * 4];
   private static final float[] BUF_WELL_POS_RAD = new float[MAX_WELLS * 4];
   private static final float[] BUF_WELL_STATE = new float[MAX_WELLS * 4];
   private static final float[] BUF_CAUSTIC_POS_RAD = new float[MAX_WELLS * 4];
   private static final float[] BUF_CAUSTIC_STATE = new float[MAX_WELLS * 4];

   /** 共享动态 VBO（按帧合批全部活跃领域的赤道环与锚桩，同帧复用于 body / hdr 两通道）。 */
   private static VertexBuffer sharedRingVbo;
   private static int builtRingBatchFrame = -1;
   private static boolean builtRingBatchHasGeo;
   private static boolean builtRingBatchCamInside;
   private static float builtRingBatchAlpha;

   /** 单个被俘获目标或调试虚拟重力井快照。 */
   private static final class WellSlot {
      int entityId = -1;
      Vec3 worldFeet = Vec3.ZERO;
      float wellRadius = 1.65F;
      float targetWidth = 0.72F;
      float targetHeight = 1.85F;
      int strainMarks;
      float subProgress;
      float pinchProgress;
      boolean collapsingPending;
      float seed01;
      boolean virtualDebug;
      final float[] terrainGrid16 = new float[16];
      Vec3 lastTerrainSamplePos;
      StellarisEntityMeshCapture.CapturedMesh virtualProxyMesh;
   }

   private final int casterId;
   private final long seed;
   private final float seed01;
   private final boolean debugShowcase;

   private Vec3 prevOrigin;
   private Vec3 targetOrigin;
   private Vec3 smoothedForward;
   private Vec3 targetForward;
   private float radius;
   private float visualScale;
   private int burstMarksThreshold;
   private int maxWellsCap;
   private float latchedExpand = 1.0F;

   private final List<WellSlot> wells = new ArrayList<>(CurvaturePattern.MAX_SYNC_TARGETS);
   private final Random particleRng;

   // FALLBACK 档极坐标贴地高度缓存（16 方位）
   private final double[] fallbackRimY = new double[16];
   private Vec3 lastFallbackSampleCenter;

   private CurvatureDomainFx(
      int lifetime,
      int casterId,
      Vec3 origin,
      Vec3 forward,
      float radius,
      float visualScale,
      int burstMarksThreshold,
      int maxWellsCap,
      long seed,
      boolean debugShowcase
   ) {
      super(lifetime);
      this.casterId = casterId;
      this.prevOrigin = origin;
      this.targetOrigin = origin;
      this.smoothedForward = CurvaturePattern.safeHorizontalForward(forward);
      this.targetForward = this.smoothedForward;
      this.radius = Math.max(4.0F, radius);
      this.visualScale = Math.max(0.25F, visualScale);
      this.burstMarksThreshold = Math.max(1, burstMarksThreshold);
      this.maxWellsCap = Math.max(1, Math.min(MAX_WELLS, maxWellsCap));
      this.seed = seed;
      this.seed01 = (float)((seed & 0xFFFFL) / 65535.0);
      this.debugShowcase = debugShowcase;
      this.particleRng = new Random(seed ^ 0x51C0A7B3L);
   }

   public static CurvatureDomainFx fromPacket(ClientLevel level, FxEventPacket packet) {
      int meta = packet.intParam();
      CurvatureDomainFx fx = new CurvatureDomainFx(
         200,
         packet.casterId(),
         packet.origin(),
         packet.direction(),
         packet.radius(),
         packet.scale(),
         CurvaturePattern.unpackBurstMarks(meta),
         CurvaturePattern.unpackMaxWells(meta),
         packet.seed(),
         CurvaturePattern.isDebugShowcase(meta)
      );
      fx.applyTargetsFromPacket(level, packet);
      return fx;
   }

   /**
    * 调试验收场工厂（{@code /stellaris debug test curvature}）：
    * 在玩家前方固定位置生成一座持续 25 秒（500 tick）、半径 14 格、带 5 座不同应力（1/2/3/4/4 层）完整重力井的展示领域：
    * 同时搭载 64×64 真 3D 爱因斯坦漏斗（贴合真实地形起伏）、双交叉倾斜自旋 3D 约束环、层 A 活体/晶化 3D 量子时间重影，
    * 以及层 B Stage 4b 1.5/255 严苛死区局部历史帧时间重投影！
    */
   public static CurvatureDomainFx createDebugShowcase(ClientLevel level, Vec3 center, Vec3 forward, float radius) {
      long s = System.nanoTime() ^ 0x61C00BA7EL;
      CurvatureDomainFx fx = new CurvatureDomainFx(
         500,
         -1,
         center,
         forward,
         Math.max(8.0F, radius),
         1.0F,
         4,
         MAX_WELLS,
         s,
         true
      );
      // 优先挑选附近活体（否则退回本地玩家）用于 0 号主井的真实 3D 活体量子时间重影验收
      Minecraft mc = Minecraft.getInstance();
      LivingEntity liveSample = mc.player;
      if (level != null && mc.player != null) {
         AABB box = mc.player.getBoundingBox().inflate(24.0);
         List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, box, e -> e != mc.player && e.isAlive());
         nearby.sort(Comparator.comparingDouble(e -> e.distanceToSqr(center)));
         if (!nearby.isEmpty()) {
            liveSample = nearby.get(0);
         }
      }

      // 布置 5 处高低错落、覆盖 1~4 层全应力色阶与多样体型的虚拟重力井（自动吸附真实地形高度 + 4×4 地形起伏网格）
      float[][] specs = new float[][]{
         // {distRatio, angleDeg, strainMarks, wellRadius, targetW, targetH}
         {0.26F,  -22.0F, 4.0F, 2.20F, 0.72F, 1.90F},
         {0.50F,   36.0F, 3.0F, 2.00F, 0.88F, 2.25F},
         {0.46F,  135.0F, 2.0F, 1.85F, 0.94F, 1.55F},
         {0.62F, -128.0F, 1.0F, 1.75F, 0.68F, 1.80F},
         {0.34F, -160.0F, 4.0F, 2.05F, 0.78F, 2.10F}
      };
      for (int i = 0; i < specs.length; i++) {
         double dist = fx.radius * specs[i][0];
         double rad = Math.toRadians(specs[i][1]);
         double wx = center.x + Math.cos(rad) * dist;
         double wz = center.z + Math.sin(rad) * dist;
         double wy = sampleGroundY(level, wx, center.y, wz);
         WellSlot slot = new WellSlot();
         slot.entityId = -(9601 + i);
         slot.worldFeet = new Vec3(wx, wy, wz);
         slot.wellRadius = specs[i][3];
         slot.targetWidth = (i == 0 && liveSample != null) ? liveSample.getBbWidth() : specs[i][4];
         slot.targetHeight = (i == 0 && liveSample != null) ? liveSample.getBbHeight() : specs[i][5];
         slot.strainMarks = Math.round(specs[i][2]);
         slot.subProgress = (i * 0.21F) % 1.0F;
         slot.seed01 = ((i + 1) * 0.193F) % 1.0F;
         slot.virtualDebug = true;
         StellarisGravityFunnelRenderer.sampleTerrainGrid4x4(level, slot.worldFeet, slot.wellRadius * 1.55F, slot.terrainGrid16);
         slot.lastTerrainSamplePos = slot.worldFeet;
         long wellSeed = s ^ ((i + 1L) * 0x9E3779B97F4A7C15L);
         if (i == 0 && liveSample != null) {
            slot.virtualProxyMesh = StellarisEntityMeshCapture.captureOrProxy(
               liveSample, slot.targetWidth, slot.targetHeight, wellSeed
            );
         } else {
            float yaw = (float)Math.toDegrees(Math.atan2(center.z - wz, center.x - wx)) - 90.0F;
            slot.virtualProxyMesh = StellarisEntityMeshCapture.createCrystalProxy(
               slot.targetWidth, slot.targetHeight, yaw, wellSeed
            );
         }
         fx.wells.add(slot);
      }
      return fx;
   }

   private static double sampleGroundY(ClientLevel level, double x, double refY, double z) {
      if (level == null) {
         return refY;
      }
      int bx = Mth.floor(x);
      int bz = Mth.floor(z);
      BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(bx, Mth.floor(refY) + 3, bz);
      for (int dy = 0; dy < 14; dy++) {
         if (!level.getBlockState(cursor).getCollisionShape(level, cursor).isEmpty()) {
            return cursor.getY() + 1.0;
         }
         cursor.move(0, -1, 0);
      }
      int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
      if (Math.abs(surface - refY) <= 10.0) {
         return surface;
      }
      return refY;
   }

   public static void resetDiagnostics() {
      lastSubmittedFrame = -1;
      lastGeoPrepFrame = -1;
      lastCustomBodyFrame = -1;
      lastCustomHdrFrame = -1;
      lastTemporalFrame = -1;
      builtRingBatchFrame = -1;
      builtRingBatchHasGeo = false;
      lastBatchedDomainCount = 0;
      lastBatchedWellCount = 0;
      lastFunnelCount = 0;
      lastCageCount = 0;
      lastGhostCount = 0;
      lastTemporalZoneCount = 0;
      FRAME_DOMAINS.clear();
      GEO_DOMAINS.clear();
      FUNNEL_DESCS.clear();
      CAGE_DESCS.clear();
      GHOST_DESCS.clear();
   }

   public static int lastBatchedDomainCount() {
      return lastBatchedDomainCount;
   }

   public static int lastBatchedWellCount() {
      return lastBatchedWellCount;
   }

   public static int lastFunnelCount() {
      return lastFunnelCount;
   }

   public static int lastCageCount() {
      return lastCageCount;
   }

   public static int lastGhostCount() {
      return lastGhostCount;
   }

   public static int lastTemporalZoneCount() {
      return lastTemporalZoneCount;
   }

   public static int activeDomainCount() {
      FRAME_DOMAINS.clear();
      StellarisManager.collectActive(CurvatureDomainFx.class, FRAME_DOMAINS);
      return FRAME_DOMAINS.size();
   }

   public static void destroySharedBuffers() {
      if (sharedRingVbo != null && RenderSystem.isOnRenderThread()) {
         sharedRingVbo.close();
         sharedRingVbo = null;
      }
      builtRingBatchFrame = -1;
      builtRingBatchHasGeo = false;
   }

   @Override
   public void onSustainedUpdate(ClientLevel level, FxEventPacket packet) {
      if (packet == null) {
         return;
      }
      this.targetOrigin = packet.origin();
      this.targetForward = CurvaturePattern.safeHorizontalForward(packet.direction());
      this.radius = Math.max(4.0F, packet.radius());
      this.visualScale = Math.max(0.25F, packet.scale());
      int meta = packet.intParam();
      this.burstMarksThreshold = Math.max(1, CurvaturePattern.unpackBurstMarks(meta));
      this.maxWellsCap = Math.max(1, Math.min(MAX_WELLS, CurvaturePattern.unpackMaxWells(meta)));
      this.applyTargetsFromPacket(level, packet);
   }

   @Override
   public void onSustainedStop() {
      this.latchedExpand = this.rawExpandProgress(0.0F);
      this.beginCancelFade(CurvaturePattern.DEFAULT_FADE_TICKS);
   }

   @Override
   protected float currentVisibilityAlpha(float partialTick) {
      float expand = this.rawExpandProgress(partialTick);
      return Mth.clamp(0.18F + 0.82F * expand, 0.05F, 1.0F);
   }

   private void applyTargetsFromPacket(ClientLevel level, FxEventPacket packet) {
      if (this.debugShowcase) {
         return;
      }
      // 保留已有目标的 4×4 地形起伏缓存，避免服务端 2 tick 心跳每次重扫地形
      Map<Integer, WellSlot> previous = null;
      if (!this.wells.isEmpty()) {
         previous = new HashMap<>(this.wells.size() * 2);
         for (WellSlot existing : this.wells) {
            previous.put(existing.entityId, existing);
         }
      }
      this.wells.clear();
      int[] ids = packet.entityIds();
      int[] ticks = packet.targetTicks();
      if (ids == null || ids.length == 0) {
         return;
      }
      int count = Math.min(CurvaturePattern.MAX_SYNC_TARGETS, ids.length);
      for (int i = 0; i < count; i++) {
         int eid = ids[i];
         int packed = (ticks != null && i < ticks.length) ? ticks[i] : 0;
         WellSlot slot = (previous != null) ? previous.get(eid) : null;
         if (slot == null) {
            slot = new WellSlot();
            slot.entityId = eid;
            slot.seed01 = (float)(((eid * 2654435761L) & 0xFFFFL) / 65535.0);
         }
         slot.strainMarks = CurvaturePattern.unpackStrainMarks(packed);
         slot.subProgress = CurvaturePattern.unpackStrainSubProgress(packed);
         slot.collapsingPending = CurvaturePattern.isCollapsingPending(packed);
         Entity e = level != null ? level.getEntity(eid) : null;
         if (e != null) {
            slot.worldFeet = e.position();
            slot.targetWidth = Math.max(0.45F, e.getBbWidth());
            slot.targetHeight = Math.max(0.70F, e.getBbHeight());
            slot.wellRadius = Mth.clamp(Math.max(1.35F, slot.targetWidth * 1.65F), 1.35F, 3.60F);
         } else if (slot.lastTerrainSamplePos == null) {
            slot.worldFeet = this.targetOrigin;
            slot.wellRadius = 1.65F;
         }
         if (level != null && (slot.lastTerrainSamplePos == null || slot.lastTerrainSamplePos.distanceToSqr(slot.worldFeet) > 0.1225)) {
            StellarisGravityFunnelRenderer.sampleTerrainGrid4x4(level, slot.worldFeet, slot.wellRadius * 1.55F, slot.terrainGrid16);
            slot.lastTerrainSamplePos = slot.worldFeet;
         }
         this.wells.add(slot);
      }
   }

   private float rawExpandProgress(float partialTick) {
      float t = Mth.clamp((this.age + partialTick) / (float)CurvaturePattern.EXPAND_TICKS, 0.0F, 1.0F);
      float inv = 1.0F - t;
      return 1.0F - inv * inv * inv;
   }

   private float effectiveExpandProgress(float partialTick) {
      if (this.isCancelling()) {
         float cp = this.cancelProgress(partialTick);
         return Math.max(0.08F, this.latchedExpand * (1.0F - 0.58F * cp * cp));
      }
      if (this.debugShowcase) {
         // 调试场临近结束最后 14 tick 自动平滑收拢
         int remain = this.lifetime - this.age;
         if (remain <= CurvaturePattern.DEFAULT_FADE_TICKS) {
            float cp = Mth.clamp((CurvaturePattern.DEFAULT_FADE_TICKS - (remain - partialTick)) / (float)CurvaturePattern.DEFAULT_FADE_TICKS, 0.0F, 1.0F);
            return Math.max(0.12F, 1.0F - 0.55F * cp * cp);
         }
      }
      return this.rawExpandProgress(partialTick);
   }

   private float effectiveAlpha(float partialTick) {
      if (this.isCancelling()) {
         return this.cancelAlpha(partialTick);
      }
      float enter = Mth.clamp((this.age + partialTick) / 5.0F, 0.0F, 1.0F);
      if (this.debugShowcase) {
         int remain = this.lifetime - this.age;
         if (remain <= CurvaturePattern.DEFAULT_FADE_TICKS) {
            float leave = Mth.clamp((remain - partialTick) / (float)CurvaturePattern.DEFAULT_FADE_TICKS, 0.0F, 1.0F);
            return enter * leave * leave;
         }
      }
      return enter;
   }

   /** 60~240fps 亚帧级平滑解析领域中心（施法者在本地客户端直接读取真实插值坐标零延迟跟脚）。 */
   private Vec3 resolveCenter(ClientLevel level, float partialTick) {
      if (!this.debugShowcase && this.casterId >= 0 && level != null) {
         Entity caster = level.getEntity(this.casterId);
         if (caster != null && caster.isAlive()) {
            return caster.getPosition(partialTick);
         }
      }
      return this.prevOrigin.lerp(this.targetOrigin, partialTick);
   }

   /** 60~240fps 平滑解析阿库别瑞泡双极前向轴（调试场缓慢 360° 自旋便于全方位审视蓝/红移）。 */
   private Vec3 resolveForward(ClientLevel level, float partialTick) {
      if (this.debugShowcase) {
         double yaw = (this.age + partialTick) * 0.022;
         return new Vec3(Math.cos(yaw), 0.0, Math.sin(yaw));
      }
      return CurvaturePattern.safeHorizontalForward(this.smoothedForward);
   }

   private Vec3 resolveWellFeet(ClientLevel level, WellSlot slot, float partialTick) {
      if (!slot.virtualDebug && slot.entityId >= 0 && level != null) {
         Entity e = level.getEntity(slot.entityId);
         if (e != null && e.isAlive()) {
            return e.getPosition(partialTick);
         }
      }
      return slot.worldFeet;
   }

   @Override
   public Vec3 focus() {
      return this.targetOrigin;
   }

   @Override
   public double cullDistance() {
      return Math.max(220.0, this.radius + 160.0);
   }

   @Override
   public void tick(ClientLevel level) {
      this.prevOrigin = this.targetOrigin;
      if (!this.debugShowcase && this.casterId >= 0 && level != null) {
         Entity caster = level.getEntity(this.casterId);
         if (caster != null && caster.isAlive()) {
            Vec3 pos = caster.position();
            this.targetOrigin = pos;
            Vec3 vel = caster.getDeltaMovement();
            Vec3 desiredFwd = (vel.x * vel.x + vel.z * vel.z > 0.0025) ? vel : caster.getLookAngle();
            this.targetForward = CurvaturePattern.safeHorizontalForward(desiredFwd);
         }
      }
      // 低通平滑阿库别瑞前向向量，防止急甩镜头时蓝/红移跳闪
      Vec3 blended = this.smoothedForward.scale(0.84).add(this.targetForward.scale(0.16));
      this.smoothedForward = CurvaturePattern.safeHorizontalForward(blended);

      if (this.debugShowcase) {
         for (WellSlot slot : this.wells) {
            slot.subProgress = (slot.subProgress + 0.045F) % 1.0F;
            if (level != null && slot.lastTerrainSamplePos == null) {
               StellarisGravityFunnelRenderer.sampleTerrainGrid4x4(level, slot.worldFeet, slot.wellRadius * 1.55F, slot.terrainGrid16);
               slot.lastTerrainSamplePos = slot.worldFeet;
            }
         }
         // Step 6.3：调试场在第 100t / 220t / 340t 自动对满层模拟井演播完整 6t 虫洞捏缩→崩断压波→2D Verlet 波纹
         if (this.age == 100 || this.age == 220 || this.age == 340) {
            boolean first = true;
            for (int i = 0; i < this.wells.size(); i++) {
               WellSlot slot = this.wells.get(i);
               if (slot.strainMarks >= this.burstMarksThreshold) {
                  Vec3 bodyC = slot.worldFeet.add(0.0, slot.targetHeight * 0.54, 0.0);
                  Vec3 pull = this.targetOrigin.add(0.0, 1.0, 0.0).subtract(bodyC);
                  CurvatureCollapseFx.spawnLocal(
                     bodyC,
                     pull,
                     slot.entityId,
                     Math.max(1.55F, slot.wellRadius * 0.92F),
                     CurvaturePattern.COLLAPSE_PINCH_TICKS,
                     first,
                     false,
                     this.seed ^ ((long)this.age * 131L + i * 31L)
                  );
                  first = false;
               }
            }
         }
      } else if (level != null) {
         for (WellSlot slot : this.wells) {
            Entity e = level.getEntity(slot.entityId);
            if (e != null && e.isAlive()) {
               slot.worldFeet = e.position();
               slot.targetWidth = Math.max(0.45F, e.getBbWidth());
               slot.targetHeight = Math.max(0.70F, e.getBbHeight());
               slot.wellRadius = Mth.clamp(Math.max(1.35F, slot.targetWidth * 1.65F), 1.35F, 3.60F);
               if (slot.lastTerrainSamplePos == null || slot.lastTerrainSamplePos.distanceToSqr(slot.worldFeet) > 0.1225) {
                  StellarisGravityFunnelRenderer.sampleTerrainGrid4x4(level, slot.worldFeet, slot.wellRadius * 1.55F, slot.terrainGrid16);
                  slot.lastTerrainSamplePos = slot.worldFeet;
               }
            }
            slot.subProgress = Math.min(1.0F, slot.subProgress + 0.05F);
            if (slot.collapsingPending) {
               slot.pinchProgress = Math.min(1.0F, slot.pinchProgress + (1.0F / CurvaturePattern.COLLAPSE_PINCH_TICKS));
            } else {
               slot.pinchProgress = Math.max(0.0F, slot.pinchProgress - 0.22F);
            }
         }
      }
   }

   @Override
   public void tickFallback(ClientLevel level) {
      if (level == null || this.age % 3 != 0) {
         return;
      }
      Vec3 center = this.targetOrigin;
      float activeR = this.radius * this.effectiveExpandProgress(0.0F);
      if (this.lastFallbackSampleCenter == null || this.lastFallbackSampleCenter.distanceToSqr(center) > 4.0) {
         this.lastFallbackSampleCenter = center;
         for (int i = 0; i < 16; i++) {
            double a = i * (Math.PI * 2.0 / 16.0);
            this.fallbackRimY[i] = sampleGroundY(level, center.x + Math.cos(a) * activeR, center.y, center.z + Math.sin(a) * activeR) + 0.25;
         }
      }
      double spin = this.age * 0.04;
      for (int i = 0; i < 16; i++) {
         double a = spin + i * (Math.PI * 2.0 / 16.0);
         double px = center.x + Math.cos(a) * activeR;
         double pz = center.z + Math.sin(a) * activeR;
         level.addParticle(ParticleTypes.END_ROD, px, this.fallbackRimY[i], pz, 0.0, 0.02, 0.0);
      }
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      if (this.isCancelling()) {
         return;
      }
      Vec3 center = this.targetOrigin;
      Vec3 fwd = this.resolveForward(level, 0.0F);
      float expand = this.effectiveExpandProgress(0.0F);
      float activeR = this.radius * expand;
      float phase = StellarisPhaseState.bladePhase();

      // 沿领域球壁边界释放少量随阿库别瑞前蓝/后红双极着色的星屑微粒（克制不挡眼）
      int rimCount = (this.age < CurvaturePattern.EXPAND_TICKS) ? 6 : 3;
      for (int i = 0; i < rimCount; i++) {
         double a = this.particleRng.nextDouble() * Math.PI * 2.0;
         double elev = (this.particleRng.nextDouble() - 0.15) * 0.65;
         double cosE = Math.cos(elev);
         double dx = Math.cos(a) * cosE;
         double dy = Math.sin(elev);
         double dz = Math.sin(a) * cosE;
         double dipole = dx * fwd.x + dz * fwd.z;
         int rgb = (dipole >= 0.0)
            ? (phase > 0.5F ? 0x62E6FF : 0x1DF5FF)
            : (dipole < -0.35 ? 0xFF3B5C : 0x8F6BFF);
         double px = center.x + dx * activeR;
         double py = center.y + 0.6 + dy * activeR * 0.55;
         double pz = center.z + dz * activeR;
         particles.spawn(
            px, py, pz,
            (float)(-dz * 0.04), 0.015F, (float)(dx * 0.04),
            center.x, center.y + 1.0, center.z,
            0.0F, 1.0F, 0.0F,
            0.22F,
            0.065F + this.particleRng.nextFloat() * 0.04F,
            0.35F,
            rgb,
            1.45F,
            18 + this.particleRng.nextInt(14),
            StellarisParticles.Operator.KEPLER_VORTEX,
            (i == 0) ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }

      // 每个活跃重力井沿 3D 漏斗壁螺旋坠落的星尘瀑布与喉底引力吸卷（Step 6.2 纵深强化）
      int wellEmitCap = Math.min(this.wells.size(), 6);
      for (int i = 0; i < wellEmitCap; i++) {
         WellSlot slot = this.wells.get(i);
         float strainNorm = Mth.clamp(slot.strainMarks / (float)Math.max(1, this.burstMarksThreshold), 0.0F, 1.0F);
         float sinkDepth = Mth.lerp(strainNorm, 1.55F, 4.65F) * Mth.lerp(expand, 0.35F, 1.0F);
         float funnelR = slot.wellRadius * 1.55F;
         Vec3 wf = slot.worldFeet;
         int rgb = strainNorm > 0.72F ? 0xFFD27D : (strainNorm > 0.35F ? 0x9B6BFF : 0x2AE6FF);

         // 1) 沿漏斗外缘向下螺旋坠入喉底的星尘瀑布粒子
         int cascadeCount = (strainNorm > 0.65F) ? 2 : 1;
         for (int c = 0; c < cascadeCount; c++) {
            double a = this.particleRng.nextDouble() * Math.PI * 2.0;
            double rFrac = 0.42 + this.particleRng.nextDouble() * 0.56;
            double r = funnelR * rFrac;
            double yOff = -sinkDepth * Math.pow(1.0 - rFrac, 1.6) * 0.55 + 0.14;
            float cosA = (float)Math.cos(a);
            float sinA = (float)Math.sin(a);
            // 切向螺旋 + 向心坠落初速度
            float spinSpeed = 0.075F + strainNorm * 0.055F;
            particles.spawn(
               wf.x + cosA * r,
               wf.y + yOff,
               wf.z + sinA * r,
               -sinA * spinSpeed - cosA * 0.035F,
               -0.065F - strainNorm * 0.055F,
               cosA * spinSpeed - sinA * 0.035F,
               wf.x, wf.y - sinkDepth * 0.78, wf.z,
               0.0F, 1.0F, 0.0F,
               0.78F + strainNorm * 0.85F,
               0.048F + strainNorm * 0.024F,
               0.92F,
               rgb,
               1.75F + strainNorm * 1.25F,
               14 + this.particleRng.nextInt(10),
               StellarisParticles.Operator.KEPLER_VORTEX,
               (c == 0) ? StellarisParticles.Shape.VELOCITY_STREAK : StellarisParticles.Shape.STAR_CORE
            );
         }

         // 2) 高应力约束环周围零星引力剥离星屑
         if ((this.age + i) % 2 == 0) {
            double a = this.particleRng.nextDouble() * Math.PI * 2.0;
            double r = Math.max(0.74, slot.targetWidth * 0.92 + 0.36);
            double bodyY = wf.y + slot.targetHeight * (0.35 + this.particleRng.nextDouble() * 0.42);
            particles.spawn(
               wf.x + Math.cos(a) * r,
               bodyY,
               wf.z + Math.sin(a) * r,
               (float)(-Math.cos(a) * 0.03), -0.025F, (float)(-Math.sin(a) * 0.03),
               wf.x, wf.y - sinkDepth * 0.45, wf.z,
               0.0F, 1.0F, 0.0F,
               0.55F + strainNorm * 0.65F,
               0.045F + strainNorm * 0.02F,
               0.82F,
               (strainNorm > 0.72F) ? 0xFFE6A8 : 0x5EEBFF,
               1.55F + strainNorm * 0.95F,
               12 + this.particleRng.nextInt(8),
               StellarisParticles.Operator.GRAVITY_PULL,
               StellarisParticles.Shape.DIAMOND_CRYSTAL
            );
         }
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, StellarisRibbons ribbons) {
      float alpha = this.effectiveAlpha(frame.partialTick);
      float expand = this.effectiveExpandProgress(frame.partialTick);
      if (alpha <= 0.02F || expand <= 0.1F) {
         return;
      }
      ClientLevel level = Minecraft.getInstance().level;
      Vec3 center = this.resolveCenter(level, frame.partialTick);
      Vec3 fwd = this.resolveForward(level, frame.partialTick);
      float activeR = this.radius * expand;

      // 1. 2 条沿阿库别瑞赤道反旋滑行的极细度规流丝（赋予领域动态流场张力）
      for (int s = 0; s < 2; s++) {
         double baseAng = frame.time * (s == 0 ? 0.55 : -0.42) + s * Math.PI + this.seed01 * Math.PI * 2.0;
         int steps = 10;
         double arcSpan = 0.68;
         float prevX = 0.0F;
         float prevY = 0.0F;
         float prevZ = 0.0F;
         for (int k = 0; k <= steps; k++) {
            float u = k / (float)steps;
            double a = baseAng + (u - 0.5) * arcSpan;
            double cosA = Math.cos(a);
            double sinA = Math.sin(a);
            double yWave = 1.15 + Math.sin(a * 2.0 + frame.time * 1.1) * 0.42;
            float rx = (float)(center.x + cosA * activeR * 0.992 - frame.camera.x);
            float ry = (float)(center.y + yWave - frame.camera.y);
            float rz = (float)(center.z + sinA * activeR * 0.992 - frame.camera.z);
            if (k > 0) {
               float u0 = (k - 1) / (float)steps;
               float a0 = Mth.sin(u0 * Mth.PI) * alpha * 0.72F;
               float a1 = Mth.sin(u * Mth.PI) * alpha * 0.72F;
               double dipole = cosA * fwd.x + sinA * fwd.z;
               int rgb = dipole >= 0.0 ? 0x2CEEFF : (dipole < -0.35 ? 0xFF4464 : 0x8F6BFF);
               ribbons.addSegmentRel(
                  prevX, prevY, prevZ, 0.042F, a0, u0,
                  rx, ry, rz, 0.042F, a1, u,
                  rgb, 1.55F, StellarisRibbons.Style.FLOWING_PULSE, this.seed01 + s * 0.37F
               );
            }
            prevX = rx;
            prevY = ry;
            prevZ = rz;
         }
      }

      // 2. 每座活跃重力井 2~3 条自倾斜约束环锁扣弧形坠向漏斗喉底的重力虹吸丝带（空中囚笼 ↔ 地下深井空间联动）
      int wellRibCap = Math.min(this.wells.size(), 6);
      for (int i = 0; i < wellRibCap; i++) {
         WellSlot slot = this.wells.get(i);
         Vec3 wf = this.resolveWellFeet(level, slot, frame.partialTick);
         float strainNorm = Mth.clamp(slot.strainMarks / (float)Math.max(1, this.burstMarksThreshold), 0.0F, 1.0F);
         float sinkDepth = Mth.lerp(strainNorm, 1.55F, 4.65F) * Mth.lerp(expand, 0.35F, 1.0F);
         float baseR = Math.max(0.74F, slot.targetWidth * 0.92F + 0.36F) * Mth.lerp(strainNorm, 1.10F, 0.86F);
         double bodyY = wf.y + slot.targetHeight * 0.54;
         int strands = strainNorm >= 0.72F ? 3 : 2;
         int rgb = strainNorm > 0.72F ? 0xFFD27A : (strainNorm > 0.35F ? 0x9E70FF : 0x35EEFF);
         for (int s = 0; s < strands; s++) {
            double ang = frame.time * (0.65 + 0.75 * strainNorm) + slot.seed01 * Math.PI * 2.0 + s * (Math.PI * 2.0 / strands);
            double ca = Math.cos(ang);
            double sa = Math.sin(ang);
            Vec3 start = new Vec3(wf.x + ca * baseR, bodyY + Math.sin(ang + frame.time) * 0.24, wf.z + sa * baseR);
            // 终点收敛至漏斗深处近喉壁，避免穿模出地表
            double endAng = ang + 1.35;
            double endR = Math.max(0.22, slot.wellRadius * 0.24);
            Vec3 end = new Vec3(wf.x + Math.cos(endAng) * endR, wf.y - sinkDepth * 0.68, wf.z + Math.sin(endAng) * endR);
            Vec3 ctrl = new Vec3(
               (-sa * 0.55 + ca * 0.28) * baseR,
               -0.35 - sinkDepth * 0.14,
               (ca * 0.55 + sa * 0.28) * baseR
            );
            ribbons.addCurvedRibbon(
               frame,
               start,
               end,
               ctrl,
               8,
               0.024F + strainNorm * 0.014F,
               rgb,
               1.45F + strainNorm * 0.85F,
               alpha * (0.58F + 0.28F * strainNorm),
               StellarisRibbons.Style.CELESTIAL_SIPHON,
               (slot.seed01 + s * 0.31F) % 1.0F
            );
         }
      }
   }

   // ───────────────────────────── Stage 1b MODULATE：硬件 GL_DST_COLOR, GL_SRC_ALPHA 单 Pass 明暗焦散 ─────────────────────────────

   @Override
   public boolean hasSceneModulate() {
      return StellarisShaders.curvatureCausticReady();
   }

   @Override
   public boolean renderSceneModulate(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ShaderInstance shader = StellarisShaders.curvatureCaustic;
      if (shader == null || ctx.quality().curvatureDetailTier() <= 0) {
         return false;
      }
      float alpha = this.effectiveAlpha(frame.partialTick);
      float expand = this.effectiveExpandProgress(frame.partialTick);
      if (alpha <= 0.002F || expand <= 0.005F) {
         return false;
      }
      VertexBuffer cubeVbo = StellarisLightningRenderer.ensureUnitCubeVbo();
      if (cubeVbo == null) {
         return false;
      }

      ClientLevel level = Minecraft.getInstance().level;
      Vec3 center = this.resolveCenter(level, frame.partialTick);
      float activeR = this.radius * expand;
      StellarisPass.ScreenRect visRect = StellarisPass.projectSphereRect(frame, center, activeR * 1.15F);
      if (visRect != null && visRect.empty()) {
         return false;
      }

      Vector3f centerRel = frame.rel(center);
      int maxWells = Math.min(this.maxWellsCap, ctx.quality().curvatureMaxWells());
      int wellCount = 0;
      Arrays.fill(BUF_CAUSTIC_POS_RAD, 0.0F);
      Arrays.fill(BUF_CAUSTIC_STATE, 0.0F);
      for (int i = 0; i < this.wells.size() && wellCount < maxWells; i++) {
         WellSlot slot = this.wells.get(i);
         Vec3 wf = this.resolveWellFeet(level, slot, frame.partialTick);
         Vector3f wRel = frame.rel(wf);
         float strainNorm = Mth.clamp(slot.strainMarks / (float)Math.max(1, this.burstMarksThreshold), 0.0F, 1.0F);
         int o = wellCount * 4;
         BUF_CAUSTIC_POS_RAD[o]     = wRel.x;
         BUF_CAUSTIC_POS_RAD[o + 1] = wRel.y;
         BUF_CAUSTIC_POS_RAD[o + 2] = wRel.z;
         BUF_CAUSTIC_POS_RAD[o + 3] = slot.wellRadius;

         BUF_CAUSTIC_STATE[o]     = strainNorm;
         BUF_CAUSTIC_STATE[o + 1] = slot.subProgress;
         BUF_CAUSTIC_STATE[o + 2] = 1.0F;
         BUF_CAUSTIC_STATE[o + 3] = slot.seed01;
         wellCount++;
      }

      float camFx = (float)(frame.camera.x - Math.floor(frame.camera.x / 64.0) * 64.0);
      float camFy = (float)(frame.camera.y - Math.floor(frame.camera.y / 64.0) * 64.0);
      float camFz = (float)(frame.camera.z - Math.floor(frame.camera.z / 64.0) * 64.0);

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableCull();
      GL11.glCullFace(GL11.GL_FRONT);
      GLCapabilities caps = GL.getCapabilities();
      boolean depthClampSupported = caps.OpenGL32 || caps.GL_ARB_depth_clamp;
      if (depthClampSupported) {
         GL11.glEnable(GL32.GL_DEPTH_CLAMP);
      }

      RenderSystem.setShaderTexture(0, ctx.depthTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("InvView").set(frame.inverseView);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(ctx.frameCounter() & 4095));
      shader.safeGetUniform("DomainBox").set(centerRel.x, centerRel.y, centerRel.z, this.radius);
      shader.safeGetUniform("DomainExt").set(Math.min(18.0F, this.radius * 0.78F), Math.min(24.0F, this.radius * 0.92F), expand, alpha);
      shader.safeGetUniform("CausticMeta").set(
         (float)wellCount,
         StellarisPhaseState.bladePhase(),
         (float)ctx.quality().curvatureDetailTier(),
         this.seed01
      );

      cubeVbo.bind();
      shader.apply();
      try {
         // 双保险锁死单 Pass 硬件明暗同混方程（out = dst * (srcRGB + srcA)）
         RenderSystem.enableBlend();
         GL14.glBlendFuncSeparate(GL11.GL_DST_COLOR, GL11.GL_SRC_ALPHA, GL11.GL_ZERO, GL11.GL_ONE);
         int programId = shader.getId();
         StellarisPipeline.bindNoise3D(programId, ctx.noise3dTex());
         StellarisPipeline.uploadVec4Array(programId, "WellPosRad", BUF_CAUSTIC_POS_RAD);
         StellarisPipeline.uploadVec4Array(programId, "WellState", BUF_CAUSTIC_STATE);
         cubeVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         if (depthClampSupported) {
            GL11.glDisable(GL32.GL_DEPTH_CLAMP);
         }
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
      }
      return true;
   }

   // ───────────────────────────── Stage 2a GEOMETRY：全场景单帧合批（3D 漏斗 / 双交叉囚笼 / 层 A 量子重影 / 赤道环） ─────────────────────────────

   @Override
   public boolean hasCustomGeometry() {
      return StellarisShaders.curvatureFunnelReady()
         || StellarisShaders.curvatureCageReady()
         || StellarisShaders.curvatureGhostReady()
         || StellarisShaders.curvatureRingReady();
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      int seq = StellarisManager.renderFrameSeq();
      if (lastCustomBodyFrame == seq) {
         return false;
      }
      lastCustomBodyFrame = seq;
      if (ctx.quality().curvatureDetailTier() <= 0) {
         return false;
      }
      prepareCustomBatch(frame, ctx.quality());
      boolean drew = false;
      // ① 64×64 真 3D 爱因斯坦重力漏斗（写共享 D24，实现深邃漏斗壁前后硬件真自遮挡）
      if (!FUNNEL_DESCS.isEmpty() && StellarisShaders.curvatureFunnelReady()) {
         int n = StellarisGravityFunnelRenderer.renderFunnels(frame, ctx, FUNNEL_DESCS, true);
         lastFunnelCount = n;
         drew |= (n > 0);
      } else {
         lastFunnelCount = 0;
      }
      // ② 双交叉倾斜自旋 3D 约束环 × 锁扣（同帧构建单 VBO 并写共享 D24）
      if (!CAGE_DESCS.isEmpty() && StellarisShaders.curvatureCageReady()) {
         int n = StellarisCurvatureCageRenderer.renderCages(frame, ctx, CAGE_DESCS, true);
         lastCageCount = n;
         drew |= (n > 0);
      } else {
         lastCageCount = 0;
      }
      // ③ 领域赤道 144 刻度游标环 & 4 方位锚桩（全场景合批 VBO）
      drew |= renderBatchedRings(frame, ctx, true);
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      int seq = StellarisManager.renderFrameSeq();
      if (lastCustomHdrFrame == seq) {
         return false;
      }
      lastCustomHdrFrame = seq;
      if (ctx.quality().curvatureDetailTier() <= 0) {
         return false;
      }
      prepareCustomBatch(frame, ctx.quality());
      boolean drew = false;
      // ① 64×64 真 3D 重力漏斗 HDR 弯曲时空网格与喉底漩涡（GL_LEQUAL 读共享 D24 自遮挡）
      if (!FUNNEL_DESCS.isEmpty() && StellarisShaders.curvatureFunnelReady()) {
         drew |= (StellarisGravityFunnelRenderer.renderFunnels(frame, ctx, FUNNEL_DESCS, false) > 0);
      }
      // ② 双交叉倾斜自旋 3D 约束环 HDR 充能弧与 6 谱薄膜（复用同帧 VBO，GL_LEQUAL 读共享 D24）
      if (!CAGE_DESCS.isEmpty() && StellarisShaders.curvatureCageReady()) {
         drew |= (StellarisCurvatureCageRenderer.renderCages(frame, ctx, CAGE_DESCS, false) > 0);
      }
      // ③ 层 A · 真 3D 活体/晶化量子时间相移重影（前导冷青蓝移 + 滞后多普勒红移双切片）
      if (!GHOST_DESCS.isEmpty() && StellarisShaders.curvatureGhostReady()) {
         int n = StellarisCurvatureGhostRenderer.renderGhosts(frame, ctx, GHOST_DESCS);
         lastGhostCount = n;
         drew |= (n > 0);
      } else {
         lastGhostCount = 0;
      }
      // ④ 领域赤道 144 刻度游标环 & 4 方位锚桩 HDR
      drew |= renderBatchedRings(frame, ctx, false);
      return drew;
   }

   /** 同帧一次性收集全部活跃曲率领域的重力漏斗、双交叉约束环与层 A 量子重影描述符（零 GC 复用列表）。 */
   private static void prepareCustomBatch(FxFrame frame, StellarisQuality.Spec quality) {
      int seq = StellarisManager.renderFrameSeq();
      if (lastGeoPrepFrame == seq) {
         return;
      }
      lastGeoPrepFrame = seq;
      FUNNEL_DESCS.clear();
      CAGE_DESCS.clear();
      GHOST_DESCS.clear();
      GEO_DOMAINS.clear();

      StellarisManager.collectActive(CurvatureDomainFx.class, GEO_DOMAINS);
      if (GEO_DOMAINS.isEmpty()) {
         return;
      }
      GEO_DOMAINS.sort((a, b) -> {
         int c = Boolean.compare(a.isCancelling(), b.isCancelling());
         if (c != 0) {
            return c;
         }
         return Double.compare(a.targetOrigin.distanceToSqr(frame.camera), b.targetOrigin.distanceToSqr(frame.camera));
      });

      ClientLevel level = Minecraft.getInstance().level;
      long gameTick = level != null ? level.getGameTime() : 0L;
      int globalWellCap = Math.min(MAX_WELLS, quality.curvatureMaxWells());
      int tier = quality.curvatureDetailTier();
      int totalWells = 0;
      int domUsed = 0;

      for (int i = 0; i < GEO_DOMAINS.size() && domUsed < MAX_DOMAINS; i++) {
         CurvatureDomainFx dom = GEO_DOMAINS.get(i);
         float alpha = dom.effectiveAlpha(frame.partialTick);
         float expand = dom.effectiveExpandProgress(frame.partialTick);
         if (alpha <= 0.003F || expand <= 0.04F) {
            continue;
         }
         domUsed++;
         int perDomLimit = Math.min(dom.maxWellsCap, globalWellCap);
         int addedForDom = 0;
         for (int w = 0; w < dom.wells.size() && totalWells < globalWellCap && addedForDom < perDomLimit; w++) {
            WellSlot slot = dom.wells.get(w);
            Vec3 wf = dom.resolveWellFeet(level, slot, frame.partialTick);
            float strainNorm = Mth.clamp(slot.strainMarks / (float)Math.max(1, dom.burstMarksThreshold), 0.0F, 1.0F);
            float expandFactor = Mth.lerp(expand, 0.38F, 1.0F);
            // Step 6.3：实时融合服务端 collapsingPending 与 CurvatureCollapseFx 亚帧级虫洞捏缩进度
            float livePinch = Math.max(
               slot.pinchProgress,
               CurvatureCollapseFx.queryActivePinchProgress(slot.entityId, frame.partialTick)
            );

            // 1) 64×64 真 3D 爱因斯坦橡胶膜重力漏斗
            float funnelRadius = slot.wellRadius * 1.55F * Mth.lerp(expand, 0.50F, 1.0F);
            float sinkDepth = Mth.lerp(strainNorm, 1.55F, 4.65F) * expandFactor;
            float neckRadius = Mth.lerp(strainNorm, 0.54F, 0.32F);
            FUNNEL_DESCS.add(new StellarisGravityFunnelRenderer.FunnelDesc(
               wf,
               funnelRadius,
               sinkDepth,
               neckRadius,
               strainNorm,
               slot.subProgress,
               alpha,
               slot.seed01,
               livePinch,
               slot.terrainGrid16
            ));

            // 2) 双交叉倾斜自旋 3D 约束环 × 锁扣
            Vec3 bodyCenter = wf.add(0.0, slot.targetHeight * 0.54, 0.0);
            float cageRadius = Math.max(0.74F, slot.targetWidth * 0.92F + 0.36F);
            CAGE_DESCS.add(new StellarisCurvatureCageRenderer.CageDesc(
               bodyCenter,
               cageRadius,
               strainNorm,
               slot.subProgress,
               livePinch,
               alpha,
               slot.seed01
            ));

            // 3) 层 A · 3D 活体量子时间相移重影（前导蓝移 + 滞后红移双切片）
            StellarisEntityMeshCapture.CapturedMesh mesh = null;
            if (slot.virtualDebug) {
               mesh = slot.virtualProxyMesh;
            } else {
               Entity e = level != null ? level.getEntity(slot.entityId) : null;
               LivingEntity living = (e instanceof LivingEntity le && le.isAlive()) ? le : null;
               long entitySeed = dom.seed ^ (slot.entityId * 0x9E3779B9L);
               mesh = StellarisCurvatureGhostRenderer.obtainOrCapture(
                  living, slot.entityId, slot.targetWidth, slot.targetHeight, entitySeed, gameTick
               );
            }
            if (mesh != null && mesh.triCount > 0) {
               float ghostAlpha = alpha * (tier >= 2 ? 1.0F : 0.78F);
               GHOST_DESCS.add(new StellarisCurvatureGhostRenderer.GhostDesc(
                  mesh,
                  wf,
                  strainNorm,
                  ghostAlpha,
                  slot.seed01
               ));
            }

            totalWells++;
            addedForDom++;
         }
      }
   }

   private static boolean renderBatchedRings(FxFrame frame, StellarisPipeline.RenderContext ctx, boolean bodyPass) {
      if (ctx.quality().curvatureDetailTier() <= 0) {
         return false;
      }
      ShaderInstance shader = bodyPass ? StellarisShaders.curvatureRingBody : StellarisShaders.curvatureRingHdr;
      if (shader == null) {
         return false;
      }
      int seq = StellarisManager.renderFrameSeq();
      if (builtRingBatchFrame != seq) {
         builtRingBatchFrame = seq;
         builtRingBatchHasGeo = buildRingBatchForFrame(frame);
      }
      if (!builtRingBatchHasGeo || sharedRingVbo == null || builtRingBatchAlpha <= 0.002F) {
         return false;
      }

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      if (bodyPass) {
         RenderSystem.blendFuncSeparate(
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
            GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
         );
      } else {
         RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
      }
      FxPipeline.syncBlendCache();

      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, ctx.reliefMetaTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("RingParams").set(bodyPass ? 0.0F : 1.0F, 1.0F, builtRingBatchCamInside ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), 0.0F, 0.0F, 0.0F);

      sharedRingVbo.bind();
      shader.apply();
      try {
         sharedRingVbo.draw();
      } finally {
         shader.clear();
         VertexBuffer.unbind();
      }
      return true;
   }

   private static boolean buildRingBatchForFrame(FxFrame frame) {
      builtRingBatchAlpha = 0.0F;
      builtRingBatchCamInside = false;
      if (GEO_DOMAINS.isEmpty()) {
         return false;
      }

      ClientLevel level = Minecraft.getInstance().level;
      if (sharedRingVbo == null) {
         sharedRingVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      builder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);

      int emitted = 0;
      for (int d = 0; d < GEO_DOMAINS.size() && emitted < MAX_DOMAINS; d++) {
         CurvatureDomainFx dom = GEO_DOMAINS.get(d);
         float alpha = dom.effectiveAlpha(frame.partialTick);
         float expand = dom.effectiveExpandProgress(frame.partialTick);
         if (alpha <= 0.002F || expand <= 0.08F) {
            continue;
         }
         Vec3 center = dom.resolveCenter(level, frame.partialTick);
         Vec3 fwd = dom.resolveForward(level, frame.partialTick);
         float activeR = dom.radius * expand;
         StellarisPass.ScreenRect visRect = StellarisPass.projectSphereRect(frame, center, activeR * 1.12F);
         if (visRect != null && visRect.empty()) {
            continue;
         }

         Vector3f cRel = frame.rel(center);
         if (cRel.lengthSquared() < (activeR * activeR)) {
            builtRingBatchCamInside = true;
         }
         builtRingBatchAlpha = Math.max(builtRingBatchAlpha, alpha);

         // 1. 赤道悬浮双轨 144 刻度游标环（带微倾外展面，各领域自身 alpha 编码进顶点透明度）
         float ringR = activeR * 0.992F;
         float ringHalfH = Mth.clamp(activeR * 0.028F, 0.26F, 0.62F);
         float eqY = cRel.y + 1.15F;
         float ringA = 0.92F * alpha;
         for (int i = 0; i < RING_SEGMENTS; i++) {
            float u0 = i / (float)RING_SEGMENTS;
            float u1 = (i + 1) / (float)RING_SEGMENTS;
            double a0 = u0 * Math.PI * 2.0;
            double a1 = u1 * Math.PI * 2.0;
            float c0 = (float)Math.cos(a0);
            float s0 = (float)Math.sin(a0);
            float c1 = (float)Math.cos(a1);
            float s1 = (float)Math.sin(a1);

            float dip0 = Mth.clamp((float)(c0 * fwd.x + s0 * fwd.z) * 0.5F + 0.5F, 0.0F, 1.0F);
            float dip1 = Mth.clamp((float)(c1 * fwd.x + s1 * fwd.z) * 0.5F + 0.5F, 0.0F, 1.0F);

            float x0 = cRel.x + c0 * ringR;
            float z0 = cRel.z + s0 * ringR;
            float x1 = cRel.x + c1 * ringR;
            float z1 = cRel.z + s1 * ringR;

            emitQuad(
               builder,
               x0, eqY - ringHalfH, z0, u0, 0.0F, dip0, 0.12F, expand, ringA, c0, 0.15F, s0,
               x1, eqY - ringHalfH, z1, u1, 0.0F, dip1, 0.12F, expand, ringA, c1, 0.15F, s1,
               x1, eqY + ringHalfH, z1, u1, 1.0F, dip1, 0.12F, expand, ringA, c1, 0.15F, s1,
               x0, eqY + ringHalfH, z0, u0, 1.0F, dip0, 0.12F, expand, ringA, c0, 0.15F, s0
            );
         }

         // 2. 4 方位悬浮菱形度规锚桩（绕领域缓慢公转，内置双正交十字面片零薄片死角）
         double anchorSpin = frame.time * 0.045 + dom.seed01 * Math.PI * 2.0;
         float pillarHalfH = Mth.clamp(activeR * 0.125F, 1.35F, 2.75F);
         float pillarHalfW = Mth.clamp(activeR * 0.022F, 0.22F, 0.44F);
         float pillarA = 0.96F * alpha;
         float nodeA = 0.95F * alpha;
         for (int p = 0; p < 4; p++) {
            double a = anchorSpin + p * (Math.PI * 0.5);
            float ca = (float)Math.cos(a);
            float sa = (float)Math.sin(a);
            float dip = Mth.clamp((float)(ca * fwd.x + sa * fwd.z) * 0.5F + 0.5F, 0.0F, 1.0F);
            float hover = (float)Math.sin(frame.time * 1.4 + p * 1.57) * 0.22F;
            float cx = cRel.x + ca * (ringR + 0.18F);
            float cy = eqY + 0.45F + hover;
            float cz = cRel.z + sa * (ringR + 0.18F);

            float tx = -sa * pillarHalfW;
            float tz = ca * pillarHalfW;
            emitQuad(
               builder,
               cx - tx, cy - pillarHalfH, cz - tz, 0.0F, 0.0F, dip, 0.50F, expand, pillarA, ca, 0.0F, sa,
               cx + tx, cy - pillarHalfH, cz + tz, 1.0F, 0.0F, dip, 0.50F, expand, pillarA, ca, 0.0F, sa,
               cx + tx, cy + pillarHalfH, cz + tz, 1.0F, 1.0F, dip, 0.50F, expand, pillarA, ca, 0.0F, sa,
               cx - tx, cy + pillarHalfH, cz - tz, 0.0F, 1.0F, dip, 0.50F, expand, pillarA, ca, 0.0F, sa
            );
            float rx = ca * pillarHalfW;
            float rz = sa * pillarHalfW;
            emitQuad(
               builder,
               cx - rx, cy - pillarHalfH, cz - rz, 0.0F, 0.0F, dip, 0.50F, expand, pillarA, -sa, 0.0F, ca,
               cx + rx, cy - pillarHalfH, cz + rz, 1.0F, 0.0F, dip, 0.50F, expand, pillarA, -sa, 0.0F, ca,
               cx + rx, cy + pillarHalfH, cz + rz, 1.0F, 1.0F, dip, 0.50F, expand, pillarA, -sa, 0.0F, ca,
               cx - rx, cy + pillarHalfH, cz - rz, 0.0F, 1.0F, dip, 0.50F, expand, pillarA, -sa, 0.0F, ca
            );

            // 锚桩顶部高能游标节点公告板（FxFrame.left 为相机左向，故取 -left 作为右向）
            float nodeS = Mth.clamp(activeR * 0.025F, 0.24F, 0.52F);
            Vector3f camL = frame.left;
            Vector3f camU = frame.up;
            float rxN = -camL.x * nodeS;
            float ryN = -camL.y * nodeS;
            float rzN = -camL.z * nodeS;
            float uxN = camU.x * nodeS;
            float uyN = camU.y * nodeS;
            float uzN = camU.z * nodeS;
            float nx = cx;
            float ny = cy + pillarHalfH + 0.28F;
            float nz = cz;
            emitQuad(
               builder,
               nx - rxN - uxN, ny - ryN - uyN, nz - rzN - uzN, 0.0F, 0.0F, dip, 0.85F, expand, nodeA, 0.0F, 1.0F, 0.0F,
               nx + rxN - uxN, ny + ryN - uyN, nz + rzN - uzN, 1.0F, 0.0F, dip, 0.85F, expand, nodeA, 0.0F, 1.0F, 0.0F,
               nx + rxN + uxN, ny + ryN + uyN, nz + rzN + uzN, 1.0F, 1.0F, dip, 0.85F, expand, nodeA, 0.0F, 1.0F, 0.0F,
               nx - rxN + uxN, ny - ryN + uyN, nz - rzN + uzN, 0.0F, 1.0F, dip, 0.85F, expand, nodeA, 0.0F, 1.0F, 0.0F
            );
         }
         emitted++;
      }

      BufferBuilder.RenderedBuffer rendered = builder.endOrDiscardIfEmpty();
      if (rendered == null || emitted <= 0) {
         return false;
      }
      sharedRingVbo.bind();
      sharedRingVbo.upload(rendered);
      VertexBuffer.unbind();
      return true;
   }

   // ───────────────────────────── Stage 4b TEMPORAL：层 B 局部历史帧时间重投影（1.5/255 严苛死区 + 施法者 100% 豁免） ─────────────────────────────

   @Override
   public void collectTemporalRequests(FxFrame frame, StellarisQuality.Spec quality, StellarisTemporalRequest out) {
      if (quality.curvatureDetailTier() <= 0 || !StellarisShaders.temporalGhostReady()) {
         return;
      }
      int seq = StellarisManager.renderFrameSeq();
      if (lastTemporalFrame != seq) {
         lastTemporalFrame = seq;
         lastTemporalZoneCount = 0;
      }
      float alpha = this.effectiveAlpha(frame.partialTick);
      float expand = this.effectiveExpandProgress(frame.partialTick);
      if (alpha <= 0.02F || expand <= 0.1F) {
         return;
      }
      ClientLevel level = Minecraft.getInstance().level;
      int cap = Math.min(this.maxWellsCap, quality.curvatureMaxWells());
      for (int i = 0; i < this.wells.size() && i < cap && out.zoneCount < StellarisTemporalRequest.MAX_ZONES; i++) {
         WellSlot slot = this.wells.get(i);
         Vec3 wf = this.resolveWellFeet(level, slot, frame.partialTick);
         float strainNorm = Mth.clamp(slot.strainMarks / (float)Math.max(1, this.burstMarksThreshold), 0.0F, 1.0F);
         Vec3 bodyCenter = wf.add(0.0, slot.targetHeight * 0.52, 0.0);
         float zoneR = Math.max(2.15F, slot.wellRadius * 1.48F);
         float strength = alpha * (0.58F + 0.34F * strainNorm);
         out.addZone(bodyCenter, zoneR, strength, strainNorm);
      }
      lastTemporalZoneCount = out.zoneCount;

      // 100% 保护施法者（与本地玩家自身）本体原色锐利零拖影、零脏污
      Minecraft mc = Minecraft.getInstance();
      Entity exemptEntity = null;
      if (!this.debugShowcase && this.casterId >= 0 && level != null) {
         exemptEntity = level.getEntity(this.casterId);
      }
      if (exemptEntity == null && mc.player != null) {
         exemptEntity = mc.player;
      }
      if (exemptEntity != null && exemptEntity.isAlive()) {
         Vec3 ePos = exemptEntity.getPosition(frame.partialTick).add(0.0, exemptEntity.getBbHeight() * 0.5, 0.0);
         float exemptR = Math.max(1.30F, exemptEntity.getBbWidth() * 1.45F);
         out.setExemptSphere(ePos, exemptR);
      }
   }

   private static void emitQuad(
      BufferBuilder b,
      float x0, float y0, float z0, float u0, float v0, float r0, float g0, float b0, float a0, float nx0, float ny0, float nz0,
      float x1, float y1, float z1, float u1, float v1, float r1, float g1, float b1, float a1, float nx1, float ny1, float nz1,
      float x2, float y2, float z2, float u2, float v2, float r2, float g2, float b2, float a2, float nx2, float ny2, float nz2,
      float x3, float y3, float z3, float u3, float v3, float r3, float g3, float b3, float a3, float nx3, float ny3, float nz3
   ) {
      putVert(b, x0, y0, z0, u0, v0, r0, g0, b0, a0, nx0, ny0, nz0);
      putVert(b, x1, y1, z1, u1, v1, r1, g1, b1, a1, nx1, ny1, nz1);
      putVert(b, x2, y2, z2, u2, v2, r2, g2, b2, a2, nx2, ny2, nz2);

      putVert(b, x0, y0, z0, u0, v0, r0, g0, b0, a0, nx0, ny0, nz0);
      putVert(b, x2, y2, z2, u2, v2, r2, g2, b2, a2, nx2, ny2, nz2);
      putVert(b, x3, y3, z3, u3, v3, r3, g3, b3, a3, nx3, ny3, nz3);
   }

   private static void putVert(
      BufferBuilder b,
      float x, float y, float z,
      float u, float v,
      float r, float g, float bl, float a,
      float nx, float ny, float nz
   ) {
      b.vertex(x, y, z)
         .color(r, g, bl, a)
         .uv(u, v)
         .overlayCoords(0, 10)
         .uv2(240, 240)
         .normal(nx, ny, nz)
         .endVertex();
   }

   // ───────────────────────────── Stage 4 SCENE：双输出星盘 / 阿库别瑞泡壁 / 12 棱解析框线合批 ─────────────────────────────

   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      if (!StellarisShaders.curvatureDomainReady() || quality.curvatureDetailTier() <= 0) {
         return;
      }
      int seq = StellarisManager.renderFrameSeq();
      if (lastSubmittedFrame == seq) {
         return;
      }
      lastSubmittedFrame = seq;

      FRAME_DOMAINS.clear();
      StellarisManager.collectActive(CurvatureDomainFx.class, FRAME_DOMAINS);
      if (FRAME_DOMAINS.isEmpty()) {
         lastBatchedDomainCount = 0;
         lastBatchedWellCount = 0;
         return;
      }

      // 优先挑选未淡出与离相机最近的最多 2 座领域合批
      FRAME_DOMAINS.sort((a, b) -> {
         int c = Boolean.compare(a.isCancelling(), b.isCancelling());
         if (c != 0) {
            return c;
         }
         return Double.compare(a.targetOrigin.distanceToSqr(frame.camera), b.targetOrigin.distanceToSqr(frame.camera));
      });

      ClientLevel level = Minecraft.getInstance().level;
      Arrays.fill(BUF_DOM_POS_RAD, 0.0F);
      Arrays.fill(BUF_DOM_FORWARD, 0.0F);
      Arrays.fill(BUF_DOM_TIMING, 0.0F);
      Arrays.fill(BUF_DOM_SCREEN, 0.0F);
      Arrays.fill(BUF_WELL_POS_RAD, 0.0F);
      Arrays.fill(BUF_WELL_STATE, 0.0F);

      int domCount = 0;
      int wellCount = 0;
      int wellCap = quality.curvatureMaxWells();
      float aspect = frame.height > 0 ? ((float)frame.width / (float)frame.height) : 1.7778F;
      Vector4f clip = new Vector4f();

      for (int i = 0; i < FRAME_DOMAINS.size() && domCount < MAX_DOMAINS; i++) {
         CurvatureDomainFx dom = FRAME_DOMAINS.get(i);
         float alpha = dom.effectiveAlpha(frame.partialTick);
         float expand = dom.effectiveExpandProgress(frame.partialTick);
         if (alpha <= 0.002F || expand <= 0.005F) {
            continue;
         }
         Vec3 center = dom.resolveCenter(level, frame.partialTick);
         float activeR = dom.radius * expand;
         StellarisPass.ScreenRect rect = StellarisPass.projectSphereRect(frame, center, activeR * 1.45F);
         if (rect != null && rect.empty()) {
            continue;
         }

         Vector3f cRel = frame.rel(center);
         Vec3 fwd = dom.resolveForward(level, frame.partialTick);
         boolean camInside = cRel.lengthSquared() < (activeR * 1.18F) * (activeR * 1.18F);

         float scrU = 0.5F;
         float scrV = 0.5F;
         float scrR = 2.0F;
         if (!camInside) {
            frame.viewProjection.transform(clip.set(cRel.x, cRel.y, cRel.z, 1.0F));
            if (clip.w > 0.05F) {
               scrU = (clip.x / clip.w) * 0.5F + 0.5F;
               scrV = (clip.y / clip.w) * 0.5F + 0.5F;
               float dist = Math.max(0.5F, cRel.length());
               float projScale = Math.abs(frame.projection.m11());
               scrR = Math.min(2.5F, (activeR * 1.55F * projScale) / dist + 0.14F * Math.max(1.0F, aspect));
            } else {
               camInside = true;
            }
         }

         int o = domCount * 4;
         BUF_DOM_POS_RAD[o]     = cRel.x;
         BUF_DOM_POS_RAD[o + 1] = cRel.y;
         BUF_DOM_POS_RAD[o + 2] = cRel.z;
         BUF_DOM_POS_RAD[o + 3] = dom.radius;

         BUF_DOM_FORWARD[o]     = (float)fwd.x;
         BUF_DOM_FORWARD[o + 1] = (float)fwd.y;
         BUF_DOM_FORWARD[o + 2] = (float)fwd.z;
         BUF_DOM_FORWARD[o + 3] = (float)dom.wells.size();

         BUF_DOM_TIMING[o]     = expand;
         BUF_DOM_TIMING[o + 1] = alpha;
         BUF_DOM_TIMING[o + 2] = dom.seed01;
         BUF_DOM_TIMING[o + 3] = Mth.clamp(dom.visualScale, 0.5F, 1.5F);

         BUF_DOM_SCREEN[o]     = scrU;
         BUF_DOM_SCREEN[o + 1] = scrV;
         BUF_DOM_SCREEN[o + 2] = scrR;
         BUF_DOM_SCREEN[o + 3] = camInside ? 1.0F : 0.0F;

         int perDomWellLimit = Math.min(dom.maxWellsCap, wellCap);
         int addedForDom = 0;
         for (int w = 0; w < dom.wells.size() && wellCount < MAX_WELLS && addedForDom < perDomWellLimit; w++) {
            WellSlot slot = dom.wells.get(w);
            Vec3 wf = dom.resolveWellFeet(level, slot, frame.partialTick);
            Vector3f wRel = frame.rel(wf);
            float strainNorm = Mth.clamp(slot.strainMarks / (float)Math.max(1, dom.burstMarksThreshold), 0.0F, 1.0F);
            int wo = wellCount * 4;
            BUF_WELL_POS_RAD[wo]     = wRel.x;
            BUF_WELL_POS_RAD[wo + 1] = wRel.y;
            BUF_WELL_POS_RAD[wo + 2] = wRel.z;
            BUF_WELL_POS_RAD[wo + 3] = slot.wellRadius;

            BUF_WELL_STATE[wo]     = strainNorm;
            BUF_WELL_STATE[wo + 1] = slot.subProgress;
            BUF_WELL_STATE[wo + 2] = 1.0F;
            BUF_WELL_STATE[wo + 3] = (float)domCount;
            wellCount++;
            addedForDom++;
         }
         domCount++;
      }

      lastBatchedDomainCount = domCount;
      lastBatchedWellCount = wellCount;
      if (domCount <= 0) {
         return;
      }

      final int finalDomCount = domCount;
      final int finalWellCount = wellCount;
      final float finalTier = (float)quality.curvatureDetailTier();
      final float finalPhase = StellarisPhaseState.bladePhase();
      final float camFx = (float)(frame.camera.x - Math.floor(frame.camera.x / 64.0) * 64.0);
      final float camFy = (float)(frame.camera.y - Math.floor(frame.camera.y / 64.0) * 64.0);
      final float camFz = (float)(frame.camera.z - Math.floor(frame.camera.z / 64.0) * 64.0);
      final float frameSeq = (float)(StellarisManager.renderFrameSeq() & 4095);

      out.add(StellarisPass.scene(
         () -> StellarisShaders.curvatureDomain,
         shader -> {
            shader.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, frameSeq);
            shader.safeGetUniform("BladePhase").set(finalPhase, 0.0F, 0.0F, 0.0F);
            shader.safeGetUniform("DomainMeta").set((float)finalDomCount, (float)finalWellCount, finalTier, 0.0F);
         },
         programId -> {
            StellarisPipeline.uploadVec4Array(programId, "DomainPosRad", BUF_DOM_POS_RAD);
            StellarisPipeline.uploadVec4Array(programId, "DomainForward", BUF_DOM_FORWARD);
            StellarisPipeline.uploadVec4Array(programId, "DomainTiming", BUF_DOM_TIMING);
            StellarisPipeline.uploadVec4Array(programId, "DomainScreen", BUF_DOM_SCREEN);
            StellarisPipeline.uploadVec4Array(programId, "WellPosRad", BUF_WELL_POS_RAD);
            StellarisPipeline.uploadVec4Array(programId, "WellState", BUF_WELL_STATE);
         }
      ));
   }

   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      float alpha = this.effectiveAlpha(frame.partialTick);
      if (alpha <= 0.02F) {
         return;
      }
      // 领域开启首拍给予极克制冷青变形星芒与轻微动态护眼自动曝光，常态绝不喧宾夺主
      float expandBurst = 1.0F - Mth.clamp((this.age + frame.partialTick) / 14.0F, 0.0F, 1.0F);
      optics.addAnamorphicStreak(0.16F + expandBurst * 0.24F, 2.55F, 0x59E0FF);
      optics.enableAutoExposure(0.35F * alpha, 0.48F, 0.62F, 0.55F);
   }
}
