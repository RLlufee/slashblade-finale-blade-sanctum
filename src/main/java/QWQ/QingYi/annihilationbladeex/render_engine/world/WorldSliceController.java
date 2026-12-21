package QWQ.QingYi.annihilationbladeex.render_engine.world;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.FxCompat;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;
import org.joml.Vector3f;

/**
 * 通用渲染引擎非破坏真实世界 3D 空间切片双轨调度中心（落地，服务断空 / 神威 / SA）。
 * <p>
 * <ul>
 *   <li><b>Track A（原版几何轨 · {@link #isGeometryTrackActive}）</b>：在非 Embeddium、非光影包且画质为
 *       {@code ULTIMATE / CINEMATIC} 时，经由 {@code TerminusWorldSliceMixin} 在 {@code LevelRenderer#renderChunkLayer}
 *       热切换为 {@code ab_world_slice_chunk}，按 1~2 道真实 3D 空间切面将视野内真实建筑、树木与地形非破坏剖分为
 *       2~4 个刚体板块（含 16³ 区块 8 角点 AABB 快速剔除），执行真实 3D 刚体错位滑移、微倾浮空与像素级手术刀裁剪；</li>
 *   <li><b>Track B（高精度 R32F 深度轨）</b>：检测到 Embeddium / Rubidium / Sodium / Iris 光影包 / 低配时自动零缝退让，
 *       由 Stage 4 双输出 {@code ab_dankong_world_slice} 基于高精度世界坐标重建完成同构 3D 多板块错位与立体星渊断壁；</li>
 *   <li><b>脚下安全锚区保护</b>：自动识别相机/施法者脚下所在刚体板块并锁定其位移为 0，确保脚踏实地零眩晕，
 *       仅令前方交战建筑与地形板块轰然滑开悬浮。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class WorldSliceController {
   public static final int MAX_PLANES = 2;
   public static final int MAX_SECTORS = 4;
   private static final float CHUNK_CULL_MARGIN = 1.85F;

   public enum ActiveTrack {
      NONE,
      GEOMETRY_MIXIN,
      DEPTH_RECONSTRUCT
   }

   @Nullable private static volatile ShaderInstance chunkSliceShader;
   @Nullable private static volatile ShaderInstance chunkBlueprintShader;
   private static boolean chunkModChecked;
   private static boolean chunkModPresent;

   // 单 Pass 原版区块蓝图覆写状态（Track A；Embeddium/光影下自动由 Stage 4 Track B 接管）
   private static boolean bpFrameActive;
   private static boolean bpAllowGeometry;
   private static double bpCenterX, bpCenterY, bpCenterZ;
   private static float bpOuterR, bpVoidR, bpFrontR, bpRestoreR, bpWeight, bpPhase, bpTimeSec;

   // 本帧聚合的真实 3D 世界空间切割状态（世界绝对坐标，绘制时转为相机相对坐标）
   private static boolean frameActive;
   private static boolean allowGeometryTrack;
   private static int planeCount;
   private static int sectorCount;
   private static double anchorX, anchorY, anchorZ;
   private static float effectRadius = 38.0F;
   private static float sliceProgress;
   private static float edgeGlow;
   private static float blueprintMix;
   private static float timeSec;

   // 最多 2 道世界空间切割平面：dot(worldPos - anchor, n) = d
   private static final float[] planeNx = new float[MAX_PLANES];
   private static final float[] planeNy = new float[MAX_PLANES];
   private static final float[] planeNz = new float[MAX_PLANES];
   private static final float[] planeD = new float[MAX_PLANES];

   // 最多 4 个刚体板块各自的 3D 位移、绕锚点旋转轴角（弧度）与半空间符号
   private static final float[] sectorDispX = new float[MAX_SECTORS];
   private static final float[] sectorDispY = new float[MAX_SECTORS];
   private static final float[] sectorDispZ = new float[MAX_SECTORS];
   private static final float[] sectorTiltRad = new float[MAX_SECTORS];
   private static final float[] sectorRotAx = new float[MAX_SECTORS];
   private static final float[] sectorRotAy = new float[MAX_SECTORS];
   private static final float[] sectorRotAz = new float[MAX_SECTORS];

   // 当前渲染帧缓存的相机相对锚点（由 Mixin 在 renderChunkLayer 入口更新）
   private static float relAnchorX, relAnchorY, relAnchorZ;
   private static ActiveTrack lastTrack = ActiveTrack.NONE;
   private static long lastActiveNano;

   private WorldSliceController() {
   }

   /** 由着色器注册中心注入 {@code ab_world_slice_chunk}。 */
   public static void bindChunkShader(@Nullable ShaderInstance shader) {
      chunkSliceShader = shader;
   }

   /** 由着色器注册中心注入 {@code ab_void_world_chunk}（原版单 Pass 蓝图覆写）。 */
   public static void bindBlueprintChunkShader(@Nullable ShaderInstance shader) {
      chunkBlueprintShader = shader;
   }

   @Nullable
   public static ShaderInstance chunkShader() {
      return chunkSliceShader;
   }

   /** 检测是否存在接管原版区块渲染循环的优化模组（Embeddium / Rubidium / Sodium / Xenon / Magnesium / Nvidium / OptiFine）。 */
   public static boolean isThirdPartyChunkRendererPresent() {
      if (!chunkModChecked) {
         chunkModChecked = true;
         ModList mods = ModList.get();
         ClassLoader cl = WorldSliceController.class.getClassLoader();
         chunkModPresent = mods.isLoaded("embeddium")
            || mods.isLoaded("rubidium")
            || mods.isLoaded("sodium")
            || mods.isLoaded("xenon")
            || mods.isLoaded("magnesium")
            || mods.isLoaded("chlorine")
            || mods.isLoaded("nvidium")
            || mods.isLoaded("vulkanmod")
            || mods.isLoaded("optifine")
            || (cl != null && (
               cl.getResource("net/caffeinemc/mods/sodium/client/SodiumClientMod.class") != null
                  || cl.getResource("net/caffeinemc/mods/sodium/mixin/core/render/world/WorldRendererMixin.class") != null
                  || cl.getResource("me/jellysquid/mods/sodium/mixin/core/render/world/WorldRendererMixin.class") != null
                  || cl.getResource("net/optifine/Config.class") != null
            ));
         if (chunkModPresent) {
            AnnihilationBladeEX.LOGGER.info("[Terminus B2] Third-party chunk renderer detected; World Slice will automatically use Track B (3D Depth Reconstruct).");
         }
      }
      return chunkModPresent;
   }

   /**
    * 仅支持原版四大标准区块层（固体 / 镂空 / Mip镂空 / 半透明）。
    */
   public static boolean isSupportedChunkLayer(RenderType layer) {
      return layer == RenderType.solid()
         || layer == RenderType.cutoutMipped()
         || layer == RenderType.cutout()
         || layer == RenderType.translucent();
   }

   /** 对应原版区块层的 Alpha 裁剪阈值（保证与原版树叶/草丛/玻璃像素级一致）。 */
   public static float alphaCutoffForLayer(RenderType layer) {
      if (layer == RenderType.cutoutMipped()) {
         return 0.5F;
      }
      if (layer == RenderType.cutout()) {
         return 0.1F;
      }
      return 0.0F;
   }

   /**
    * 提交当前活跃的 3D 世界空间切片状态（每帧由活跃特效如 {@code TerminusDankongFx} 在渲染前更新）。
    * 自动锁定相机脚下所在板块为安全锚区（位移归零防眩晕）。
    */
   public static void submitWorldSlice(
      Vec3 anchorWorld,
      Vec3 cameraPos,
      Vector3f p0Normal,
      Vector3f p0SlideDir,
      float p0DistOffset,
      @Nullable Vector3f p1Normal,
      @Nullable Vector3f p1SlideDir,
      float p1DistOffset,
      float slideProgress01,
      float slideMeters,
      float tiltDegrees,
      float radiusMeters,
      float glowStrength,
      float blueprintWeight,
      float elapsedSec,
      boolean configAllowGeometry
   ) {
      float prog = Mth.clamp(slideProgress01, 0.0F, 1.0F);
      if (prog <= 0.002F && glowStrength <= 0.005F) {
         return;
      }
      // 同一帧多请求取滑移幅度最大者主导
      if (frameActive && prog < sliceProgress * 0.95F) {
         return;
      }

      Vector3f n0 = new Vector3f(p0Normal);
      if (n0.lengthSquared() < 1.0E-5F) {
         n0.set(0.38F, 0.86F, 0.34F);
      }
      n0.normalize();
      Vector3f t0 = new Vector3f(p0SlideDir);
      // 令滑移方向严格位于切平面内（平行切面错位，切口极度锋利且不穿插挤压）
      t0.fma(-t0.dot(n0), n0);
      if (t0.lengthSquared() < 1.0E-5F) {
         t0.set(-n0.z, 0.0F, n0.x);
         if (t0.lengthSquared() < 1.0E-5F) {
            t0.set(1.0F, 0.0F, 0.0F);
         }
      }
      t0.normalize();

      boolean dual = p1Normal != null && p1Normal.lengthSquared() > 1.0E-4F;
      Vector3f n1 = new Vector3f();
      Vector3f t1 = new Vector3f();
      if (dual) {
         n1.set(p1Normal).normalize();
         // 确保两切面夹角足够大，避免几乎平行产生超薄退化片
         if (Math.abs(n0.dot(n1)) > 0.88F) {
            dual = false;
         } else {
            if (p1SlideDir != null && p1SlideDir.lengthSquared() > 1.0E-4F) {
               t1.set(p1SlideDir);
            } else {
               t1.set(n0).cross(n1);
            }
            t1.fma(-t1.dot(n1), n1);
            if (t1.lengthSquared() < 1.0E-5F) {
               t1.set(0.0F, 1.0F, 0.0F).fma(-n1.y, n1);
            }
            t1.normalize();
         }
      }

      frameActive = true;
      allowGeometryTrack = configAllowGeometry;
      lastActiveNano = System.nanoTime();
      anchorX = anchorWorld.x;
      anchorY = anchorWorld.y;
      anchorZ = anchorWorld.z;
      effectRadius = Mth.clamp(radiusMeters, 14.0F, 96.0F);
      sliceProgress = prog;
      edgeGlow = Mth.clamp(glowStrength, 0.0F, 3.0F);
      blueprintMix = Mth.clamp(blueprintWeight, 0.0F, 1.0F);
      timeSec = elapsedSec;

      planeCount = dual ? 2 : 1;
      sectorCount = dual ? 4 : 2;

      planeNx[0] = n0.x; planeNy[0] = n0.y; planeNz[0] = n0.z; planeD[0] = p0DistOffset;
      if (dual) {
         planeNx[1] = n1.x; planeNy[1] = n1.y; planeNz[1] = n1.z; planeD[1] = p1DistOffset;
      } else {
         planeNx[1] = 0.0F; planeNy[1] = 1.0F; planeNz[1] = 0.0F; planeD[1] = 0.0F;
      }

      // 判定相机脚下所处板块，将其锁定为安全参考系，其余板块相对它大幅错位滑移与失重微倾！
      float camRelX = (float)(cameraPos.x - anchorX);
      float camRelY = (float)(cameraPos.y - 1.5 - anchorY);
      float camRelZ = (float)(cameraPos.z - anchorZ);
      int camBit0 = (camRelX * planeNx[0] + camRelY * planeNy[0] + camRelZ * planeNz[0] - planeD[0]) >= 0.0F ? 1 : 0;
      int camBit1 = dual && ((camRelX * planeNx[1] + camRelY * planeNy[1] + camRelZ * planeNz[1] - planeD[1]) >= 0.0F) ? 1 : 0;
      int camSector = camBit0 | (camBit1 << 1);

      float maxSlide = Mth.clamp(slideMeters, 0.0F, 2.85F) * prog;
      float maxTiltRad = (float)Math.toRadians(Mth.clamp(tiltDegrees, 0.0F, 8.5F)) * prog;

      // 先计算每板块的原始位移，再减去相机脚下板块的位移，实现“脚踏实地、世界错开”的零眩晕电影构图
      float[] rawDx = new float[MAX_SECTORS];
      float[] rawDy = new float[MAX_SECTORS];
      float[] rawDz = new float[MAX_SECTORS];
      for (int s = 0; s < sectorCount; s++) {
         float s0 = ((s & 1) != 0) ? 1.0F : -1.0F;
         float s1 = dual ? (((s & 2) != 0) ? 1.0F : -1.0F) : 0.0F;
         // 沿主切面切向大幅错位 + 极微法向开缝（让切缝透出深渊星海）+ 上板块微浮空
         float dx = t0.x * (s0 * maxSlide * 0.62F) + n0.x * (s0 * maxSlide * 0.14F);
         float dy = t0.y * (s0 * maxSlide * 0.62F) + n0.y * (s0 * maxSlide * 0.14F) + (s0 > 0.0F ? maxSlide * 0.12F : 0.0F);
         float dz = t0.z * (s0 * maxSlide * 0.62F) + n0.z * (s0 * maxSlide * 0.14F);
         if (dual) {
            dx += t1.x * (s1 * maxSlide * 0.42F) + n1.x * (s1 * maxSlide * 0.10F);
            dy += t1.y * (s1 * maxSlide * 0.42F) + n1.y * (s1 * maxSlide * 0.10F) + (s1 > 0.0F ? maxSlide * 0.08F : 0.0F);
            dz += t1.z * (s1 * maxSlide * 0.42F) + n1.z * (s1 * maxSlide * 0.10F);
         }
         rawDx[s] = dx;
         rawDy[s] = dy;
         rawDz[s] = dz;
      }

      float baseDx = rawDx[camSector];
      float baseDy = rawDy[camSector];
      float baseDz = rawDz[camSector];
      Vector3f tiltAxis0 = new Vector3f(t0).cross(n0);
      if (tiltAxis0.lengthSquared() < 1.0E-5F) {
         tiltAxis0.set(0.0F, 0.0F, 1.0F);
      } else {
         tiltAxis0.normalize();
      }

      for (int s = 0; s < sectorCount; s++) {
         sectorDispX[s] = rawDx[s] - baseDx;
         sectorDispY[s] = rawDy[s] - baseDy;
         sectorDispZ[s] = rawDz[s] - baseDz;
         if (s == camSector) {
            sectorTiltRad[s] = 0.0F;
            sectorRotAx[s] = 0.0F; sectorRotAy[s] = 1.0F; sectorRotAz[s] = 0.0F;
         } else {
            float sign = ((s & 1) != 0 ? 1.0F : -1.0F) * (dual && (s & 2) != 0 ? -0.75F : 1.0F);
            sectorTiltRad[s] = maxTiltRad * sign;
            sectorRotAx[s] = tiltAxis0.x;
            sectorRotAy[s] = tiltAxis0.y;
            sectorRotAz[s] = tiltAxis0.z;
         }
      }
   }

   /** 每渲染帧 {@code AFTER_SKY} 入口重置当帧提交标志，确保紧随其后的区块层与后处理 100% 同步到当前 {@code partialTicks}。 */
   public static void beginWorldFrame() {
      frameActive = false;
      sliceProgress = 0.0F;
      edgeGlow = 0.0F;
      blueprintMix = 0.0F;
      planeCount = 0;
      sectorCount = 0;
      bpFrameActive = false;
      bpWeight = 0.0F;
      lastTrack = ActiveTrack.NONE;
   }

   /** 每渲染帧结束时清理单帧活跃态，确保绝不残留扭曲地形。 */
   public static void endWorldFrame() {
      if (frameActive && (System.nanoTime() - lastActiveNano) > 120_000_000L) {
         clear();
      }
   }

   /** 立即清除所有世界空间切片状态（切维、登出、调试清理调用）。 */
   public static void clear() {
      frameActive = false;
      sliceProgress = 0.0F;
      edgeGlow = 0.0F;
      blueprintMix = 0.0F;
      planeCount = 0;
      sectorCount = 0;
      bpFrameActive = false;
      bpWeight = 0.0F;
      lastTrack = ActiveTrack.NONE;
   }

   /** 提交本帧单 Pass 蓝图覆写球域（由 {@code TerminusVoidDominionFx#prepareWorldSlice} 调用）。 */
   public static void submitWorldBlueprint(
      Vec3 centerWorld,
      float outerR,
      float voidR,
      float frontR,
      float restoreR,
      float weight,
      float phase,
      float timeSecValue,
      boolean allowGeometry
   ) {
      if (centerWorld == null || outerR <= 0.1F || weight <= 0.005F) {
         return;
      }
      if (bpFrameActive && weight < bpWeight * 0.95F) {
         return;
      }
      bpFrameActive = true;
      bpAllowGeometry = allowGeometry;
      bpCenterX = centerWorld.x;
      bpCenterY = centerWorld.y;
      bpCenterZ = centerWorld.z;
      bpOuterR = outerR;
      bpVoidR = Math.max(0.0F, voidR);
      bpFrontR = Math.max(0.0F, frontR);
      bpRestoreR = Math.max(0.0F, restoreR);
      bpWeight = Mth.clamp(weight, 0.0F, 1.0F);
      bpPhase = phase;
      bpTimeSec = timeSecValue;
      lastActiveNano = System.nanoTime();
   }

   /** 裁决本帧是否启用 Track A 单 Pass 蓝图区块覆写（Embeddium / 光影 / 低配下返回 {@code false} 交由 Track B）。 */
   public static boolean isBlueprintTrackActive() {
      if (!bpFrameActive || !bpAllowGeometry || bpWeight <= 0.005F || chunkBlueprintShader == null) {
         return false;
      }
      if (isGeometryTrackActive()) {
         return false;
      }
      ModConfig.StellarisQualityPreset preset = EnginePipeline.INSTANCE.quality().effectiveSpec().preset();
      if (preset != ModConfig.StellarisQualityPreset.ULTIMATE && preset != ModConfig.StellarisQualityPreset.CINEMATIC) {
         return false;
      }
      return !FxCompat.shaderPackActive() && !FxCompat.shadowPass() && !isThirdPartyChunkRendererPresent();
   }

   /** 配置 {@code ab_void_world_chunk} 全套自定义 Uniform（单 Pass，零额外 Draw Call）。 */
   @Nullable
   public static ShaderInstance prepareBlueprintChunkShader(RenderType layer, double camX, double camY, double camZ) {
      ShaderInstance shader = chunkBlueprintShader;
      if (shader == null) {
         return null;
      }
      float camModX = (float)(camX - 16.0 * Math.floor(camX / 16.0));
      float camModY = (float)(camY - 16.0 * Math.floor(camY / 16.0));
      float camModZ = (float)(camZ - 16.0 * Math.floor(camZ / 16.0));
      setVec4(shader, "VoidDome", (float)(bpCenterX - camX), (float)(bpCenterY - camY), (float)(bpCenterZ - camZ), bpOuterR);
      setVec4(shader, "VoidWave", bpVoidR, bpFrontR, bpRestoreR, bpWeight);
      setVec4(shader, "VoidOrigin", camModX, camModY, camModZ, bpPhase);
      setVec4(shader, "VoidMeta", alphaCutoffForLayer(layer), layer == RenderType.translucent() ? 1.0F : 0.0F, bpTimeSec, 0.0F);
      return shader;
   }

   /**
    * 裁决本帧是否启用 Track A（真实区块几何 Mixin 切片）。
    * 严格避让光影包、阴影 Pass、Embeddium/Sodium 与低配画质。
    */
   public static boolean isGeometryTrackActive() {
      if (!frameActive || !allowGeometryTrack || sliceProgress <= 0.004F || chunkSliceShader == null || sectorCount <= 1) {
         if (frameActive && sliceProgress > 0.004F) {
            lastTrack = ActiveTrack.DEPTH_RECONSTRUCT;
         }
         return false;
      }
      ModConfig.StellarisQualityPreset preset = EnginePipeline.INSTANCE.quality().effectiveSpec().preset();
      if (preset != ModConfig.StellarisQualityPreset.ULTIMATE && preset != ModConfig.StellarisQualityPreset.CINEMATIC) {
         lastTrack = ActiveTrack.DEPTH_RECONSTRUCT;
         return false;
      }
      if (FxCompat.shaderPackActive() || FxCompat.shadowPass() || isThirdPartyChunkRendererPresent()) {
         lastTrack = ActiveTrack.DEPTH_RECONSTRUCT;
         return false;
      }
      lastTrack = ActiveTrack.GEOMETRY_MIXIN;
      return true;
   }

   public static boolean isActive() {
      return frameActive && (sliceProgress > 0.002F || edgeGlow > 0.005F);
   }

   public static ActiveTrack lastTrack() {
      return lastTrack;
   }

   public static int sectorCount() {
      return sectorCount;
   }

   public static int planeCount() {
      return planeCount;
   }

   public static float sliceProgress() {
      return sliceProgress;
   }

   public static float edgeGlow() {
      return edgeGlow;
   }

   public static float blueprintMix() {
      return blueprintMix;
   }

   public static float effectRadius() {
      return effectRadius;
   }

   public static double anchorX() { return anchorX; }
   public static double anchorY() { return anchorY; }
   public static double anchorZ() { return anchorZ; }

   public static float planeNx(int i) { return planeNx[i]; }
   public static float planeNy(int i) { return planeNy[i]; }
   public static float planeNz(int i) { return planeNz[i]; }
   public static float planeD(int i) { return planeD[i]; }

   public static float sectorDispX(int s) { return sectorDispX[s]; }
   public static float sectorDispY(int s) { return sectorDispY[s]; }
   public static float sectorDispZ(int s) { return sectorDispZ[s]; }

   /**
    * 在 {@code LevelRenderer#renderChunkLayer} 进入指定板块 Pass 时配置 {@code ab_world_slice_chunk} 全部自定义 Uniform。
    */
   @Nullable
   public static ShaderInstance prepareChunkShaderForSector(
      RenderType layer, double camX, double camY, double camZ, int sectorIndex
   ) {
      ShaderInstance shader = chunkSliceShader;
      if (shader == null || sectorIndex < 0 || sectorIndex >= sectorCount) {
         return null;
      }
      relAnchorX = (float)(anchorX - camX);
      relAnchorY = (float)(anchorY - camY);
      relAnchorZ = (float)(anchorZ - camZ);

      float sign0 = ((sectorIndex & 1) != 0) ? 1.0F : -1.0F;
      float sign1 = (planeCount >= 2) ? (((sectorIndex & 2) != 0) ? 1.0F : -1.0F) : 0.0F;

      setVec4(shader, "SliceAnchorRad", relAnchorX, relAnchorY, relAnchorZ, effectRadius);
      setVec4(shader, "SlicePlane0", planeNx[0], planeNy[0], planeNz[0], planeD[0]);
      setVec4(shader, "SlicePlane1", planeNx[1], planeNy[1], planeNz[1], planeD[1]);
      setVec4(shader, "SliceSectorDisp", sectorDispX[sectorIndex], sectorDispY[sectorIndex], sectorDispZ[sectorIndex], sectorTiltRad[sectorIndex]);
      setVec4(shader, "SliceSectorAxis", sectorRotAx[sectorIndex], sectorRotAy[sectorIndex], sectorRotAz[sectorIndex], sign0);
      setVec4(shader, "SlicePassMeta", sign1, alphaCutoffForLayer(layer), edgeGlow, blueprintMix);
      setVec4(shader, "SliceTimeMeta", timeSec, sliceProgress, (float)planeCount, 0.0F);
      return shader;
   }

   /**
    * 16×16×16 区块 8 角点快速半空间包围盒剔除：
    * 若整块区块完全处于当前 {@code sectorIndex} 裁剪外侧，则直接跳过 {@code VertexBuffer.draw}
    * 使多板块渲染总 GPU 顶点开销保持在 ~1.08× 极低水平。
    */
   public static boolean shouldDrawChunkForSector(float chunkRelX, float chunkRelY, float chunkRelZ, int sectorIndex) {
      if (sectorIndex < 0 || sectorIndex >= sectorCount) {
         return false;
      }
      // 区块中心相对切割锚点的坐标（16³ 区块中心 = origin + (8, 8, 8)）
      float cx = chunkRelX + 8.0F - relAnchorX;
      float cy = chunkRelY + 8.0F - relAnchorY;
      float cz = chunkRelZ + 8.0F - relAnchorZ;

      float sign0 = ((sectorIndex & 1) != 0) ? 1.0F : -1.0F;
      float d0 = cx * planeNx[0] + cy * planeNy[0] + cz * planeNz[0] - planeD[0];
      float r0 = 8.0F * (Math.abs(planeNx[0]) + Math.abs(planeNy[0]) + Math.abs(planeNz[0])) + CHUNK_CULL_MARGIN;
      if (d0 * sign0 < -r0) {
         return false;
      }

      if (planeCount >= 2) {
         float sign1 = ((sectorIndex & 2) != 0) ? 1.0F : -1.0F;
         float d1 = cx * planeNx[1] + cy * planeNy[1] + cz * planeNz[1] - planeD[1];
         float r1 = 8.0F * (Math.abs(planeNx[1]) + Math.abs(planeNy[1]) + Math.abs(planeNz[1])) + CHUNK_CULL_MARGIN;
         if (d1 * sign1 < -r1) {
            return false;
         }
      }
      return true;
   }

   private static void setVec4(ShaderInstance shader, String name, float x, float y, float z, float w) {
      var u = shader.getUniform(name);
      if (u != null) {
         u.set(x, y, z, w);
      }
   }
}
