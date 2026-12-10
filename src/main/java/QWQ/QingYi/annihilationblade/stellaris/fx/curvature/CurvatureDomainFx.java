package QWQ.QingYi.annihilationblade.stellaris.fx.curvature;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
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

import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisEntityMeshCapture;
import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisGravityFunnelRenderer;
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
   static final int RING_SEGMENTS = 96;
   static final int MAX_DOMAINS = CurvaturePattern.MAX_CONCURRENT_DOMAINS;
   static final int MAX_WELLS = CurvaturePattern.MAX_VISUAL_WELLS;

   // 全局共享单帧合批零 GC 缓冲与遥测计数器
   static int lastSubmittedFrame = -1;
   static int lastGeoPrepFrame = -1;
   static int lastCustomBodyFrame = -1;
   static int lastCustomHdrFrame = -1;
   static int lastBatchedDomainCount;
   static int lastBatchedWellCount;
   static int lastFunnelCount;
   static int lastCageCount;
   static int lastGhostCount;
   static int lastTemporalZoneCount;
   static int lastTemporalFrame = -1;
   static final List<CurvatureDomainFx> FRAME_DOMAINS = new ArrayList<>(4);
   static final List<CurvatureDomainFx> GEO_DOMAINS = new ArrayList<>(4);
   static final List<StellarisGravityFunnelRenderer.FunnelDesc> FUNNEL_DESCS = new ArrayList<>(MAX_WELLS);
   static final List<StellarisCurvatureCageRenderer.CageDesc> CAGE_DESCS = new ArrayList<>(MAX_WELLS);
   static final List<StellarisCurvatureGhostRenderer.GhostDesc> GHOST_DESCS = new ArrayList<>(MAX_WELLS);
   static final float[] BUF_DOM_POS_RAD = new float[MAX_DOMAINS * 4];
   static final float[] BUF_DOM_FORWARD = new float[MAX_DOMAINS * 4];
   static final float[] BUF_DOM_TIMING = new float[MAX_DOMAINS * 4];
   static final float[] BUF_DOM_SCREEN = new float[MAX_DOMAINS * 4];
   static final float[] BUF_WELL_POS_RAD = new float[MAX_WELLS * 4];
   static final float[] BUF_WELL_STATE = new float[MAX_WELLS * 4];
   static final float[] BUF_CAUSTIC_POS_RAD = new float[MAX_WELLS * 4];
   static final float[] BUF_CAUSTIC_STATE = new float[MAX_WELLS * 4];

   /** 共享动态 VBO（按帧合批全部活跃领域的赤道环与锚桩，同帧复用于 body / hdr 两通道）。 */
   static VertexBuffer sharedRingVbo;
   static int builtRingBatchFrame = -1;
   static boolean builtRingBatchHasGeo;
   static boolean builtRingBatchCamInside;
   static float builtRingBatchAlpha;

   /** 单个被俘获目标或调试虚拟重力井快照。 */
   static final class WellSlot {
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

   final int casterId;
   final long seed;
   final float seed01;
   final boolean debugShowcase;

   Vec3 prevOrigin;
   Vec3 targetOrigin;
   Vec3 smoothedForward;
   Vec3 targetForward;
   float radius;
   float visualScale;
   int burstMarksThreshold;
   int maxWellsCap;
   float latchedExpand = 1.0F;

   final List<WellSlot> wells = new ArrayList<>(CurvaturePattern.MAX_SYNC_TARGETS);
   final Random particleRng;

   // FALLBACK 档极坐标贴地高度缓存（16 方位）
   final double[] fallbackRimY = new double[16];
   Vec3 lastFallbackSampleCenter;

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

   static double sampleGroundY(ClientLevel level, double x, double refY, double z) {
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

   void applyTargetsFromPacket(ClientLevel level, FxEventPacket packet) {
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

   float rawExpandProgress(float partialTick) {
      float t = Mth.clamp((this.age + partialTick) / (float)CurvaturePattern.EXPAND_TICKS, 0.0F, 1.0F);
      float inv = 1.0F - t;
      return 1.0F - inv * inv * inv;
   }

   float effectiveExpandProgress(float partialTick) {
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

   float effectiveAlpha(float partialTick) {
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
   Vec3 resolveCenter(ClientLevel level, float partialTick) {
      if (!this.debugShowcase && this.casterId >= 0 && level != null) {
         Entity caster = level.getEntity(this.casterId);
         if (caster != null && caster.isAlive()) {
            return caster.getPosition(partialTick);
         }
      }
      return this.prevOrigin.lerp(this.targetOrigin, partialTick);
   }

   /** 60~240fps 平滑解析阿库别瑞泡双极前向轴（调试场缓慢 360° 自旋便于全方位审视蓝/红移）。 */
   Vec3 resolveForward(ClientLevel level, float partialTick) {
      if (this.debugShowcase) {
         double yaw = (this.age + partialTick) * 0.022;
         return new Vec3(Math.cos(yaw), 0.0, Math.sin(yaw));
      }
      return CurvaturePattern.safeHorizontalForward(this.smoothedForward);
   }

   Vec3 resolveWellFeet(ClientLevel level, WellSlot slot, float partialTick) {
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
   public boolean hasCustomGeometry() {
      return StellarisShaders.curvatureFunnelReady()
         || StellarisShaders.curvatureCageReady()
         || StellarisShaders.curvatureGhostReady()
         || StellarisShaders.curvatureRingReady();
   }


   int currentAge() { return this.age; }
   int totalLifetime() { return this.lifetime; }

   @Override
   public boolean renderSceneModulate(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      return CurvatureDomainBatchRenderer.renderSceneModulate(this, frame, ctx);
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      return CurvatureDomainBatchRenderer.renderCustomBody(this, frame, ctx);
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      return CurvatureDomainBatchRenderer.renderCustomHdr(this, frame, ctx);
   }

   @Override
   public void collectTemporalRequests(FxFrame frame, StellarisQuality.Spec quality, StellarisTemporalRequest out) {
      CurvatureDomainBatchRenderer.collectTemporalRequests(this, frame, quality, out);
   }

   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      CurvatureDomainBatchRenderer.collectPasses(this, frame, quality, out);
   }

   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      CurvatureDomainBatchRenderer.contributeOptics(this, frame, optics);
   }
}
