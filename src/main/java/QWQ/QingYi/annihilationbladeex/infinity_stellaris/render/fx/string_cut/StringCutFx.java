package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.string_cut;

import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEventPacket;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEffect;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineManager;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePass;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.RippleRequest;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.RibbonParticles;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.pattern.StringCutPattern;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector4f;

import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.StellarisEntityMeshCapture;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.StellarisEntityShatterRenderer;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.StellarisMeshPlaneSlicer;
/**
 * SE 2「宇宙弦切 · 次元裁界（Cosmic String Cut）」跨代重铸客户端总控特效（{@code FxTypes = 22}）。
 * <p>
 * 全面打通四幕戏剧节拍与星穹 v4.5 全管线：
 * <ol>
 *   <li><b>第一幕（连斩织界）</b>：5 道交错 3D 次元星海裂幕随挥刀倾角逐拍破空劈开，叠加目标胸腹 3D 天文游标与 Gott 景深双像；</li>
 *   <li><b>第二幕（贯天主刀 × 临界静默）</b>：主切割平面横贯天地 80m 降临，最后 3t 触发纯冷黑丝绒压暗与吸镜呼吸拍；</li>
 *   <li><b>第三幕（次元裁界定格 0.00~0.34s）</b>：世界沿 6 个 3D 切割平面分裂错位定格，裂口绽放极夜双层无尽星海虚空（0% 粉紫脏反色），
 *       同时地形绕坡蜿蜒燃出 3D 切面交线、大地撕开 8 步真视差星海深沟、非 Boss 生物经精确 3D Sutherland–Hodgman 剖分滑移露出真实贴图与实心星海断面；</li>
 *   <li><b>第四幕（咔哒回弹闭合 × 3D 闭合环 × Verlet 干涉波 × 拉链缝合）</b>：0.34s 空间加速闭合反冲，触发 {@code STRING_SNAP} 冲击帧、
 *       顺斩向阻尼镜头微倾、GPU 2D Verlet 物理空间涟漪、3D 立体 {@code < O >} 闭合弦环与 Cusp 双极光枪，随后地面深沟与天穹银河隙沿长度拉链式缝合。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class StringCutFx extends EngineEffect {
   /** 崩断后完整演出窗口（48t = 2.40s：0.34s 错位定格 + 0.18s 咔哒闭合与冲击波 + 1.88s 3D 地裂/天裂拉链愈合）。 */
   static final int POST_SNAP_TICKS = 48;
   /** 击杀非 Boss 目标 4 瓣实心断面刚体滑移崩解时长（24t = 1.20s）。 */
   static final int SHATTER_KILL_TICKS = 24;
   /** 存活目标「错开定格 → 咔哒合拢」实心断面接管窗（11t = 0.55s，0.48s 即解除原版屏蔽无缝复原）。 */
   static final int SHATTER_LIVE_TICKS = 11;
   /** 选项 A 高频连发重型全屏光学智能节流冷却（秒）：3D 几何/实体切裂/地裂 100% 全额，暗帷幕/冲击帧/镜头倾角自动衰减至 30%。 */
   static final float HEAVY_OPTICS_THROTTLE_SEC = 1.35F;
   /** 视锥近平面安全裁剪深度（m）。 */
   static final float NEAR_CLIP = 0.12F;
   /** 皮肤贴图合批池上限（超出自动回退代理全息批，严控显存与 drawcall）。 */
   static final int MAX_SKIN_BATCHES = 4;

   // ─────────────────────────── Stage 4 零 GC 静态合批工作区（仅在渲染线程读写） ───────────────────────────
   static int lastSubmittedSceneFrameSeq = Integer.MIN_VALUE;
   static int lastBatchedSegCount;
   static int lastBatchedLoopCount;
   static int lastBatchedPlaneCount;
   static float lastHeavyOpticsSec = -100.0F;
   static long newestCastSeed;
   static final List<StringCutFx> BATCH_CASTS = new ArrayList<>(8);

   static final float[] BUF_PLANE_ORIGIN_LEN = new float[StringCutPattern.MAX_SEVER_PLANES * 4];
   static final float[] BUF_PLANE_NORMAL_GAP = new float[StringCutPattern.MAX_SEVER_PLANES * 4];
   static final float[] BUF_PLANE_TANGENT_SLIP = new float[StringCutPattern.MAX_SEVER_PLANES * 4];
   static final float[] BUF_PLANE_SCR_LINE = new float[StringCutPattern.MAX_SEVER_PLANES * 4];
   static final float[] BUF_PLANE_STATE = new float[StringCutPattern.MAX_SEVER_PLANES * 4];

   static final float[] BUF_SEG_A = new float[StringCutPattern.MAX_SCREEN_SEGMENTS * 4];
   static final float[] BUF_SEG_B = new float[StringCutPattern.MAX_SCREEN_SEGMENTS * 4];
   static final float[] BUF_SEG_META = new float[StringCutPattern.MAX_SCREEN_SEGMENTS * 4];

   static final Vec3[] POLY_SCRATCH = new Vec3[5];
   static final Vec3[] RECOIL_LEFT_SCRATCH = new Vec3[3];
   static final Vec3[] RECOIL_RIGHT_SCRATCH = new Vec3[3];
   static final Vector4f TMP_VIEW_A = new Vector4f();
   static final Vector4f TMP_VIEW_B = new Vector4f();
   static final Vector4f TMP_CLIP_A = new Vector4f();
   static final Vector4f TMP_CLIP_B = new Vector4f();

   /** 一次性采样的无破坏 3D 视差星海地裂基准描述符。 */
   static final class GroundScarBase {
      final Vec3 centerWorld;
      final Vec3 axisAlong;
      final Vec3 axisRight;
      final Vec3 axisUp;
      final float halfLength;
      final float baseWidth;
      final float pitDepth;
      final float seed01;
      final boolean isMaster;

      GroundScarBase(
         Vec3 centerWorld,
         Vec3 axisAlong,
         Vec3 axisRight,
         Vec3 axisUp,
         float halfLength,
         float baseWidth,
         float pitDepth,
         float seed01,
         boolean isMaster
      ) {
         this.centerWorld = centerWorld;
         this.axisAlong = axisAlong;
         this.axisRight = axisRight;
         this.axisUp = axisUp;
         this.halfLength = halfLength;
         this.baseWidth = baseWidth;
         this.pitDepth = pitDepth;
         this.seed01 = seed01;
         this.isMaster = isMaster;
      }
   }

   /** 绑定目标运行时状态（含首拍预抓拍真实皮肤贴图、一次性精确 3D 平面剖分结果与权威击杀标记）。 */
   static final class BoundTarget {
      final int entityId;
      final float width;
      final float height;
      final long targetSeed;
      final StringCutPattern.SlicePlaneData slicePlanes;
      @Nullable final StellarisEntityMeshCapture.CapturedMesh capturedMesh;
      @Nullable final StellarisMeshPlaneSlicer.SlicedMesh slicedMesh;
      @Nullable final ResourceLocation skinTexture;
      final boolean isRealTexturedMob;
      final boolean showcaseVirtual;

      Vec3 prevFeet;
      Vec3 currFeet;
      boolean preserveDeath;
      boolean hitConfirmed;
      boolean killed;
      boolean entityDiscarded;

      BoundTarget(
         int entityId,
         Vec3 feetPos,
         float width,
         float height,
         boolean preserveDeath,
         boolean showcaseVirtual,
         long targetSeed,
         StringCutPattern.SlicePlaneData slicePlanes,
         @Nullable StellarisEntityMeshCapture.CapturedMesh capturedMesh
      ) {
         this.entityId = entityId;
         this.prevFeet = feetPos;
         this.currFeet = feetPos;
         this.width = Math.max(0.40F, width);
         this.height = Math.max(0.55F, height);
         this.preserveDeath = preserveDeath;
         this.showcaseVirtual = showcaseVirtual;
         this.targetSeed = targetSeed;
         this.slicePlanes = slicePlanes;
         this.capturedMesh = capturedMesh;
         this.skinTexture = capturedMesh != null ? capturedMesh.textureLocation : null;
         this.isRealTexturedMob = !showcaseVirtual
            && capturedMesh != null
            && !capturedMesh.proxy
            && capturedMesh.textureLocation != null;
         if (capturedMesh != null && capturedMesh.triCount > 0) {
            this.slicedMesh = StellarisMeshPlaneSlicer.slice(capturedMesh, toShatterPlanes(false));
         } else {
            this.slicedMesh = null;
         }
      }

      Vec3 interpFeet(float pt) {
         return new Vec3(
            Mth.lerp(pt, this.prevFeet.x, this.currFeet.x),
            Mth.lerp(pt, this.prevFeet.y, this.currFeet.y),
            Mth.lerp(pt, this.prevFeet.z, this.currFeet.z)
         );
      }

      Vec3 interpCenter(float pt) {
         Vec3 f = this.interpFeet(pt);
         return new Vec3(f.x, f.y + this.height * 0.54, f.z);
      }

      StellarisEntityShatterRenderer.SlicePlanes toShatterPlanes(boolean hologramOnly) {
         return new StellarisEntityShatterRenderer.SlicePlanes(
            this.slicePlanes.n1x(), this.slicePlanes.n1y(), this.slicePlanes.n1z(), this.slicePlanes.d1(),
            this.slicePlanes.n2x(), this.slicePlanes.n2y(), this.slicePlanes.n2z(), this.slicePlanes.d2(),
            hologramOnly
         );
      }
   }

   final long seed;
   final int bindTicks;
   final float rollDeg;
   final float visualScale;
   final float bornSec;
   /** 选项 A 节流系数（1.0 = 完整重型光学冲击，0.30 = 1.35s 内高频连发温和档）。 */
   final float heavyOpticsScale;
   final Vec3 focusPos;
   final StringCutPattern.StringFieldTopology topology;
   final List<BoundTarget> boundTargets;
   final List<Vec3> cachedGroundPierces;
   final List<GroundScarBase> groundScars;
   final boolean showcaseMode;
   final boolean spawnFollowupFastShowcase;
   final Vec3 followupOrigin;
   final Vec3 followupLook;

   // 专属 3D 渲染器资源池（均在 onRemoved 严格关闭）
   final StellarisStringRiftRenderer riftRenderer = new StellarisStringRiftRenderer();
   final StellarisEntityShatterRenderer proxyShatterRenderer = new StellarisEntityShatterRenderer();
   final Map<ResourceLocation, StellarisEntityShatterRenderer> skinShatterPool = new HashMap<>(MAX_SKIN_BATCHES);
   int builtGeoFrameSeq = Integer.MIN_VALUE;
   boolean riftUploadedThisFrame;
   boolean shatterUploadedThisFrame;

   boolean detonateSynced;
   int snapTick;
   float snapSec = -1.0F;
   boolean snapParticlesSpawned;
   boolean closureParticlesSpawned;
   boolean cuspParticlesSpawned;
   boolean verletImpulseInjected;
   boolean audioDuckedThisCast;
   boolean followupTriggered;

   private StringCutFx(
      long seed,
      int bindTicks,
      float rollDeg,
      float visualScale,
      float heavyOpticsScale,
      Vec3 focusPos,
      StringCutPattern.StringFieldTopology topology,
      List<BoundTarget> boundTargets,
      List<Vec3> cachedGroundPierces,
      List<GroundScarBase> groundScars,
      boolean showcaseMode,
      boolean spawnFollowupFastShowcase,
      Vec3 followupOrigin,
      Vec3 followupLook
   ) {
      super(bindTicks + POST_SNAP_TICKS + (spawnFollowupFastShowcase ? 12 : 0));
      this.seed = seed;
      this.bindTicks = Math.max(2, bindTicks);
      this.rollDeg = rollDeg;
      this.snapTick = this.bindTicks;
      this.visualScale = Mth.clamp(visualScale, 0.35F, 2.0F);
      this.heavyOpticsScale = Mth.clamp(heavyOpticsScale, 0.20F, 1.0F);
      this.bornSec = EngineClock.renderTimeSeconds();
      this.focusPos = focusPos;
      this.topology = topology;
      this.boundTargets = boundTargets;
      this.cachedGroundPierces = cachedGroundPierces;
      this.groundScars = groundScars;
      this.showcaseMode = showcaseMode;
      this.spawnFollowupFastShowcase = spawnFollowupFastShowcase;
      this.followupOrigin = followupOrigin;
      this.followupLook = followupLook;
      newestCastSeed = seed;
   }

   // ─────────────────────────── 1. 网络双阶段入口 & 双幕调试沙盒 ───────────────────────────

   public static void handlePacket(ClientLevel level, EngineEventPacket packet) {
      if (level == null || packet == null || !packet.hasFinitePayload()) {
         return;
      }
      int kind = StringCutPattern.unpackPacketKind(packet.intParam());
      if (kind == StringCutPattern.KIND_DETONATE_SYNC) {
         handleDetonateSync(level, packet);
         return;
      }

      int bindTicks = StringCutPattern.unpackBindTicks(packet.intParam());
      float rollDeg = StringCutPattern.unpackRollDeg(packet.intParam());
      boolean shiftExt = StringCutPattern.unpackShiftExtended(packet.intParam());
      float scale = Mth.clamp(packet.scale(), 0.35F, 2.0F);
      Vec3 origin = packet.origin();
      Vec3 lookDir = packet.direction().lengthSqr() > 1.0E-6 ? packet.direction().normalize() : new Vec3(0.0, 0.0, 1.0);

      StringCutPattern.SlashAxisFrame axisFrame = StringCutPattern.buildSlashAxisFrame(origin, lookDir, rollDeg, scale, packet.seed());

      int[] ids = packet.entityIds();
      int[] meta = packet.targetTicks();
      int rawCount = ids == null ? 0 : Math.min(ids.length, 12);
      if (rawCount <= 0) {
         return;
      }

      List<StringCutPattern.TargetAnchorInput> anchorInputs = new ArrayList<>(rawCount);
      List<LivingEntity> resolvedEntities = new ArrayList<>(rawCount);
      List<Vec3> resolvedFeet = new ArrayList<>(rawCount);
      float[] widths = new float[rawCount];
      float[] heights = new float[rawCount];
      boolean[] preserves = new boolean[rawCount];

      Vec3 avgCenter = Vec3.ZERO;
      for (int i = 0; i < rawCount; i++) {
         int eid = ids[i];
         int packed = (meta != null && i < meta.length) ? meta[i] : 0;
         float w = StringCutPattern.unpackTargetWidth(packed);
         float h = StringCutPattern.unpackTargetHeight(packed);
         boolean preserve = StringCutPattern.unpackTargetBindPreserve(packed);
         Entity e = level.getEntity(eid);
         LivingEntity living = (e instanceof LivingEntity l) ? l : null;
         Vec3 feet;
         if (living != null) {
            feet = living.position();
            w = Math.max(0.40F, living.getBbWidth());
            h = Math.max(0.55F, living.getBbHeight());
         } else {
            double fallbackDist = Math.min(packet.radius() * 0.60, 12.0 + i * 2.4);
            double spreadAng = ((i / (double)Math.max(1, rawCount - 1)) - 0.5) * 0.85;
            Vec3 dir = axisFrame.forward().scale(Math.cos(spreadAng)).add(axisFrame.rightAxis().scale(Math.sin(spreadAng))).normalize();
            feet = origin.add(dir.scale(fallbackDist)).subtract(0.0, h * 0.5, 0.0);
         }
         resolvedEntities.add(living);
         resolvedFeet.add(feet);
         widths[i] = w;
         heights[i] = h;
         preserves[i] = preserve;
         Vec3 center = feet.add(0.0, h * 0.54, 0.0);
         avgCenter = avgCenter.add(center);
         anchorInputs.add(new StringCutPattern.TargetAnchorInput(i, center, w, h));
      }
      avgCenter = avgCenter.scale(1.0 / rawCount);

      StringCutPattern.StringFieldTopology topology = StringCutPattern.buildTopology(axisFrame, anchorInputs, packet.seed(), shiftExt);

      // 首拍静默预抓拍 3D 活体网格（含真实皮肤贴图 UV 与纹理路径）并一次性完成精确 3D Sutherland–Hodgman 平面剖分
      List<BoundTarget> boundList = new ArrayList<>(rawCount);
      for (int i = 0; i < rawCount; i++) {
         LivingEntity living = resolvedEntities.get(i);
         long tSeed = packet.seed() ^ ((long)(ids[i] + 1) * 0x9E3779B97F4A7C15L);
         StellarisEntityMeshCapture.CapturedMesh mesh = StellarisEntityMeshCapture.captureOrProxy(
            living, widths[i], heights[i], tSeed
         );
         boundList.add(new BoundTarget(
            ids[i], resolvedFeet.get(i), widths[i], heights[i], preserves[i], false, tSeed,
            topology.slicePlanesByInput()[i], mesh
         ));
      }

      List<Vec3> groundPierces = sampleGroundPierces(level, topology, boundList);
      List<GroundScarBase> groundScars = sampleGroundScars(level, topology, avgCenter, scale);

      // 选项 A：智能节流判定（1.35s 窗口内高频连发仅衰减重型全屏暗帷幕/冲击帧/镜头倾角至 30%，3D 裂幕/地裂/实体切片 100% 满格）
      float nowSec = EngineClock.renderTimeSeconds();
      float heavyScale;
      if (nowSec - lastHeavyOpticsSec >= HEAVY_OPTICS_THROTTLE_SEC) {
         heavyScale = 1.0F;
         lastHeavyOpticsSec = nowSec;
      } else {
         heavyScale = 0.30F;
      }

      StringCutFx fx = new StringCutFx(
         packet.seed(), bindTicks, rollDeg, scale, heavyScale, avgCenter, topology, boundList, groundPierces, groundScars,
         false, false, Vec3.ZERO, Vec3.ZERO
      );
      EngineManager.add(fx);
   }

   static void handleDetonateSync(ClientLevel level, EngineEventPacket packet) {
      List<StringCutFx> active = new ArrayList<>(4);
      EngineManager.collectActive(StringCutFx.class, active);
      for (int i = 0; i < active.size(); i++) {
         StringCutFx fx = active.get(i);
         if (fx.seed == packet.seed()) {
            fx.applyDetonateSync(level, packet.entityIds(), packet.targetTicks());
            return;
         }
      }
   }

   /**
    * 客户端调试沙盒 {@code /stellaris debug test string_cut}：
    * 第 1 幕 28t（1.4s）展示慢镜头 → 自动衔接第 2 幕 20t（1.0s）默认实战节奏 +32° 斜斩，
    * 完整检阅四幕节奏、6 平面 3D 世界劈裂、极夜星海裂腔、无破坏 3D 视差地裂疤痕、3D 闭合弦环、Cusp 双极光枪、
    * Verlet 空间波纹与真实生物贴图实心切片！
    */
   public static void spawnShowcase(ClientLevel level, Vec3 playerEyeOrigin, Vec3 lookDir) {
      spawnShowcaseWave(level, playerEyeOrigin, lookDir, 28, -18.0F, true);
   }

   static void spawnShowcaseWave(
      ClientLevel level,
      Vec3 origin,
      Vec3 lookDir,
      int demoBindTicks,
      float rollDeg,
      boolean scheduleFastFollowup
   ) {
      Vec3 fwd = lookDir.lengthSqr() > 1.0E-6 ? lookDir.normalize() : new Vec3(0.0, 0.0, 1.0);
      Vec3 worldUp = Math.abs(fwd.y) > 0.94 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
      Vec3 right = fwd.cross(worldUp).normalize();
      long seed = System.nanoTime() ^ (demoBindTicks * 0x517CC1B727220A95L);

      StringCutPattern.SlashAxisFrame axisFrame = StringCutPattern.buildSlashAxisFrame(origin, fwd, rollDeg, 1.08F, seed);

      Minecraft mc = Minecraft.getInstance();
      List<LivingEntity> nearby = new ArrayList<>();
      if (mc.player != null) {
         AABB search = mc.player.getBoundingBox().inflate(36.0);
         List<LivingEntity> raw = level.getEntitiesOfClass(LivingEntity.class, search, e -> e != mc.player && e.isAlive());
         raw.sort(Comparator.comparingDouble(e -> {
            Vec3 to = e.position().subtract(origin);
            double d = Math.max(0.5, to.length());
            double align = to.scale(1.0 / d).dot(fwd);
            return align < 0.25 ? (1000.0 + d) : d;
         }));
         for (int i = 0; i < raw.size() && nearby.size() < 4; i++) {
            Vec3 to = raw.get(i).position().subtract(origin);
            if (to.lengthSqr() > 9.0 && to.normalize().dot(fwd) > 0.24) {
               nearby.add(raw.get(i));
            }
         }
      }

      List<StringCutPattern.TargetAnchorInput> inputs = new ArrayList<>(5);
      List<LivingEntity> slotEnts = new ArrayList<>(5);
      List<Vec3> slotFeet = new ArrayList<>(5);
      float[] slotW = new float[5];
      float[] slotH = new float[5];
      boolean[] slotVirtual = new boolean[5];

      int idx = 0;
      for (LivingEntity e : nearby) {
         Vec3 f = e.position();
         float w = Math.max(0.55F, e.getBbWidth());
         float h = Math.max(0.95F, e.getBbHeight());
         slotEnts.add(e);
         slotFeet.add(f);
         slotW[idx] = w;
         slotH[idx] = h;
         slotVirtual[idx] = false;
         inputs.add(new StringCutPattern.TargetAnchorInput(idx, f.add(0.0, h * 0.54, 0.0), w, h));
         idx++;
      }

      double[][] presets = {
         { 7.5, -2.6, -0.3},
         {11.5,  3.0,  0.2},
         {15.5, -0.3,  1.0},
         {21.5,  5.2,  0.4},
         {34.0, -4.0,  1.4}
      };
      for (int p = 0; p < presets.length && idx < 5; p++) {
         double[] pr = presets[p];
         Vec3 feet = origin.add(fwd.scale(pr[0])).add(right.scale(pr[1])).add(0.0, pr[2] - 1.0, 0.0);
         slotEnts.add(null);
         slotFeet.add(feet);
         slotW[idx] = 0.88F;
         slotH[idx] = 1.98F;
         slotVirtual[idx] = true;
         inputs.add(new StringCutPattern.TargetAnchorInput(idx, feet.add(0.0, 1.06, 0.0), 0.88F, 1.98F));
         idx++;
      }

      StringCutPattern.StringFieldTopology topology = StringCutPattern.buildTopology(axisFrame, inputs, seed, true);
      List<BoundTarget> boundList = new ArrayList<>(idx);
      Vec3 avgCenter = Vec3.ZERO;
      for (int i = 0; i < idx; i++) {
         LivingEntity ent = slotEnts.get(i);
         long tSeed = seed ^ ((long)(i + 7) * 0xBF58476D1CE4E5B9L);
         StellarisEntityMeshCapture.CapturedMesh mesh = ent != null
            ? StellarisEntityMeshCapture.captureOrProxy(ent, slotW[i], slotH[i], tSeed)
            : StellarisEntityMeshCapture.createCrystalProxy(slotW[i], slotH[i], (float)(i * 68.0), tSeed);
         BoundTarget bt = new BoundTarget(
            ent != null ? ent.getId() : (-1000 - i),
            slotFeet.get(i),
            slotW[i], slotH[i],
            false, // 沙盒中真实生物走存活 0.48s「实心贴图错位 → 咔哒合拢复原」（绝不 discard），虚拟靶走完整击杀崩解
            slotVirtual[i],
            tSeed,
            topology.slicePlanesByInput()[i],
            mesh
         );
         bt.hitConfirmed = true;
         bt.killed = slotVirtual[i];
         boundList.add(bt);
         avgCenter = avgCenter.add(inputs.get(i).centerPos());
      }
      if (idx > 0) {
         avgCenter = avgCenter.scale(1.0 / idx);
      }

      List<Vec3> groundPierces = sampleGroundPierces(level, topology, boundList);
      List<GroundScarBase> groundScars = sampleGroundScars(level, topology, avgCenter, 1.08F);
      lastHeavyOpticsSec = EngineClock.renderTimeSeconds();
      StringCutFx fx = new StringCutFx(
         seed, demoBindTicks, rollDeg, 1.08F, 1.0F, avgCenter, topology, boundList, groundPierces, groundScars,
         true, scheduleFastFollowup, origin, fwd
      );
      EngineManager.add(fx);
   }

   /** 实例创建时一次性采样各贯穿天地弦下插地表的交点（零每 tick 射线检测开销）。 */
   static List<Vec3> sampleGroundPierces(
      ClientLevel level,
      StringCutPattern.StringFieldTopology topology,
      List<BoundTarget> targets
   ) {
      List<Vec3> result = new ArrayList<>(12);
      Entity clipEntity = Minecraft.getInstance().player;
      if (clipEntity == null) {
         return result;
      }
      List<StringCutPattern.SkyStringSpec> list = topology.strings();
      int cap = Math.min(list.size(), 16);
      for (int i = 0; i < cap; i++) {
         StringCutPattern.SkyStringSpec spec = list.get(i);
         Vec3 anchor = spec.isBoundary() || spec.targetSlot() >= targets.size()
            ? spec.fixedAnchor()
            : targets.get(spec.targetSlot()).currFeet.add(0.0, targets.get(spec.targetSlot()).height * 0.54, 0.0);
         Vec3 start = anchor.add(spec.axisDir().scale(4.0));
         Vec3 end = anchor.subtract(spec.axisDir().scale(spec.downExtend()));
         BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, clipEntity != null ? CollisionContext.of(clipEntity) : CollisionContext.empty()));
         if (hit.getType() == HitResult.Type.BLOCK) {
            result.add(hit.getLocation());
         }
      }
      return result;
   }

   /** 实例创建时沿主/副 3D 切割平面一次性探测地表并构筑至多 4 条无破坏 3D 视差星海地裂斩痕。 */
   static List<GroundScarBase> sampleGroundScars(
      ClientLevel level,
      StringCutPattern.StringFieldTopology topology,
      Vec3 fallbackFocus,
      float visualScale
   ) {
      List<GroundScarBase> scars = new ArrayList<>(StringCutPattern.MAX_GROUND_SCARS);
      Entity clipEntity = Minecraft.getInstance().player;
      if (clipEntity == null) {
         return scars;
      }
      List<StringCutPattern.SeverPlaneSpec> planes = topology.severPlanes();
      int cap = Math.min(planes.size(), StringCutPattern.MAX_GROUND_SCARS);
      Vec3 worldUp = new Vec3(0.0, 1.0, 0.0);

      for (int i = 0; i < cap; i++) {
         StringCutPattern.SeverPlaneSpec plane = planes.get(i);
         Vec3 probeOrigin = plane.origin();
         // 沿竖直方向探测切面下方的真实地形高度
         BlockHitResult centerHit = level.clip(new ClipContext(
            probeOrigin.add(0.0, 6.0, 0.0),
            probeOrigin.subtract(0.0, 18.0, 0.0),
            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, clipEntity != null ? CollisionContext.of(clipEntity) : CollisionContext.empty()
         ));
         if (centerHit.getType() != HitResult.Type.BLOCK) {
            if (i == 0) {
               // 主切面兜底：尝试从焦点下方探地
               centerHit = level.clip(new ClipContext(
                  fallbackFocus.add(0.0, 6.0, 0.0),
                  fallbackFocus.subtract(0.0, 18.0, 0.0),
                  ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, clipEntity != null ? CollisionContext.of(clipEntity) : CollisionContext.empty()
               ));
            }
            if (centerHit.getType() != HitResult.Type.BLOCK) {
               continue;
            }
         }
         Vec3 centerG = centerHit.getLocation();

         // 切面与水平面的交线即为地裂延伸轴（若切面接近水平，改用 slipTangent 水平投影）
         Vec3 horizAlong = plane.planeNormal().cross(worldUp);
         if (horizAlong.lengthSqr() < 0.02) {
            horizAlong = new Vec3(plane.slipTangent().x, 0.0, plane.slipTangent().z);
         }
         if (horizAlong.lengthSqr() < 1.0E-4) {
            horizAlong = new Vec3(1.0, 0.0, 0.0);
         } else {
            horizAlong = horizAlong.normalize();
         }

         // 沿地裂轴正负 ±3.6m 探测坡面高度，使 OBB 自然贴合山坡台阶而不悬空
         Vec3 pPlus = probeGroundPoint(level, clipEntity, centerG.add(horizAlong.scale(3.6)));
         Vec3 pMinus = probeGroundPoint(level, clipEntity, centerG.subtract(horizAlong.scale(3.6)));
         Vec3 axisAlong = horizAlong;
         if (pPlus != null && pMinus != null) {
            Vec3 slopeVec = pPlus.subtract(pMinus);
            if (slopeVec.lengthSqr() > 4.0 && Math.abs(slopeVec.y) < slopeVec.length() * 0.65) {
               axisAlong = slopeVec.normalize();
               centerG = new Vec3(centerG.x, (centerG.y * 0.5 + (pPlus.y + pMinus.y) * 0.25), centerG.z);
            }
         }

         Vec3 axisRight = worldUp.cross(axisAlong);
         if (axisRight.lengthSqr() < 1.0E-4) {
            axisRight = new Vec3(0.0, 0.0, 1.0);
         } else {
            axisRight = axisRight.normalize();
         }
         Vec3 axisUp = axisAlong.cross(axisRight).normalize();
         if (axisUp.y < 0.0) {
            axisUp = axisUp.scale(-1.0);
            axisRight = axisRight.scale(-1.0);
         }

         boolean isMaster = plane.isMaster();
         float halfLen = (isMaster ? 11.4F : (6.8F + 2.4F * plane.seed01())) * visualScale;
         float baseW = (isMaster ? 0.70F : (0.42F + 0.10F * plane.seed01())) * Mth.clamp(visualScale, 0.78F, 1.35F);
         float pitDepth = isMaster ? 4.4F : 2.9F;
         scars.add(new GroundScarBase(centerG, axisAlong, axisRight, axisUp, halfLen, baseW, pitDepth, plane.seed01(), isMaster));
      }
      return scars;
   }

   @Nullable
   private static Vec3 probeGroundPoint(ClientLevel level, Entity clipEntity, Vec3 around) {
      BlockHitResult hit = level.clip(new ClipContext(
         around.add(0.0, 4.5, 0.0),
         around.subtract(0.0, 6.5, 0.0),
         ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, clipEntity != null ? CollisionContext.of(clipEntity) : CollisionContext.empty()
      ));
      return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : null;
   }

   // ─────────────────────────── 2. 调试状态遥测查询 ───────────────────────────

   public static int activeCastCount() {
      List<StringCutFx> active = new ArrayList<>(4);
      EngineManager.collectActive(StringCutFx.class, active);
      return active.size();
   }

   public static int lastBatchedSegmentCount() {
      return lastBatchedSegCount;
   }

   public static int lastBatchedLoopCount() {
      return lastBatchedLoopCount;
   }

   public static int lastBatchedPlaneCount() {
      return lastBatchedPlaneCount;
   }

   public static int activeShatterTargetCount() {
      List<StringCutFx> active = new ArrayList<>(4);
      EngineManager.collectActive(StringCutFx.class, active);
      int sum = 0;
      for (int i = 0; i < active.size(); i++) {
         StringCutFx fx = active.get(i);
         if (fx.isPostSnap() && fx.age - fx.snapTick <= SHATTER_KILL_TICKS) {
            for (int k = 0; k < fx.boundTargets.size(); k++) {
               BoundTarget bt = fx.boundTargets.get(k);
               if (bt.slicedMesh != null && (bt.hitConfirmed || fx.showcaseMode)) {
                  sum++;
               }
            }
         }
      }
      return sum;
   }

   public static int activePrecapturedMeshCount() {
      List<StringCutFx> active = new ArrayList<>(4);
      EngineManager.collectActive(StringCutFx.class, active);
      int sum = 0;
      for (int i = 0; i < active.size(); i++) {
         StringCutFx fx = active.get(i);
         for (int k = 0; k < fx.boundTargets.size(); k++) {
            if (fx.boundTargets.get(k).capturedMesh != null) {
               sum++;
            }
         }
      }
      return sum;
   }

   // ─────────────────────────── 3. 次拍同步、逐 Tick 演化与生命周期 ───────────────────────────

   void applyDetonateSync(ClientLevel level, int[] ids, int[] detMeta) {
      if (this.detonateSynced) {
         return;
      }
      this.detonateSynced = true;
      this.snapTick = this.age;
      this.snapSec = EngineClock.renderTimeSeconds();
      this.lifetime = Math.max(this.lifetime, this.snapTick + POST_SNAP_TICKS);

      if (ids != null && detMeta != null) {
         int count = Math.min(ids.length, detMeta.length);
         for (int i = 0; i < count; i++) {
            int eid = ids[i];
            boolean hit = StringCutPattern.unpackDetonateHit(detMeta[i]);
            boolean killed = StringCutPattern.unpackDetonateKilled(detMeta[i]);
            boolean preserve = StringCutPattern.unpackDetonatePreserve(detMeta[i]);
            for (int k = 0; k < this.boundTargets.size(); k++) {
               BoundTarget bt = this.boundTargets.get(k);
               if (bt.entityId == eid) {
                  bt.hitConfirmed = hit;
                  bt.killed = killed;
                  bt.preserveDeath = preserve;
                  if (killed && !preserve && !bt.showcaseVirtual && !bt.entityDiscarded) {
                     Entity ent = level.getEntity(eid);
                     if (ent instanceof LivingEntity living && !living.isRemoved()) {
                        bt.currFeet = living.position();
                        bt.prevFeet = bt.currFeet;
                        living.discard();
                        bt.entityDiscarded = true;
                     }
                  }
                  break;
               }
            }
         }
      }
   }

   boolean isPostSnap() {
      return this.detonateSynced || this.age >= this.snapTick;
   }

   float postSnapSeconds(float partialTick) {
      if (this.snapSec >= 0.0F) {
         return Math.max(0.0F, EngineClock.renderTimeSeconds() - this.snapSec);
      }
      float t = this.age(partialTick) - this.snapTick;
      return t > 0.0F ? (t * 0.05F) : -1.0F;
   }

   boolean isMasterSlipOwner() {
      return this.seed == newestCastSeed;
   }

   @Override
   public Vec3 focus() {
      return this.focusPos;
   }

   @Override
   public double cullDistance() {
      return 220.0;
   }

   @Override
   public boolean hasSceneModulate() {
      return this.isPostSnap() && !this.groundScars.isEmpty() && EngineShaders.stringModulateReady();
   }

   @Override
   public boolean hasCustomGeometry() {
      return EngineShaders.stringRiftReady()
         || EngineShaders.stringScarReady()
         || (this.isPostSnap() && EngineShaders.shatterReady());
   }

   @Override
   public boolean hasWarpGeometry() {
      return EngineShaders.stringRiftWarpReady() && this.riftUploadedThisFrame && this.riftRenderer.hasGeometry();
   }

   @Override
   public void tick(ClientLevel level) {
      if (!this.isPostSnap()) {
         for (int i = 0; i < this.boundTargets.size(); i++) {
            BoundTarget bt = this.boundTargets.get(i);
            bt.prevFeet = bt.currFeet;
            if (!bt.showcaseVirtual && bt.entityId >= 0) {
               Entity e = level.getEntity(bt.entityId);
               if (e instanceof LivingEntity living && !living.isRemoved() && living.isAlive()) {
                  bt.currFeet = living.position();
               }
            }
         }
      } else {
         for (int i = 0; i < this.boundTargets.size(); i++) {
            BoundTarget bt = this.boundTargets.get(i);
            bt.prevFeet = bt.currFeet;
            // 存活目标在合拢恢复前也保持实时贴合真实位置（防止若被击退产生错位）
            if (!bt.killed && !bt.showcaseVirtual && bt.entityId >= 0) {
               Entity e = level.getEntity(bt.entityId);
               if (e instanceof LivingEntity living && !living.isRemoved() && living.isAlive()) {
                  bt.currFeet = living.position();
               }
            }
         }
         if (this.snapSec < 0.0F) {
            this.snapSec = EngineClock.renderTimeSeconds();
         }
         if (this.showcaseMode) {
            for (int i = 0; i < this.boundTargets.size(); i++) {
               this.boundTargets.get(i).hitConfirmed = true;
            }
         }
      }

      // 沙盒第 1 幕完整演完后自动衔接第 2 幕 20t 默认实战斜斩
      if (this.spawnFollowupFastShowcase && !this.followupTriggered && this.age >= this.snapTick + POST_SNAP_TICKS - 4) {
         this.followupTriggered = true;
         spawnShowcaseWave(level, this.followupOrigin, this.followupLook, StringCutPattern.DEFAULT_BIND_TICKS, 32.0F, false);
      }
   }

   @Override
   public void onRemoved() {
      this.riftRenderer.close();
      this.proxyShatterRenderer.close();
      for (StellarisEntityShatterRenderer r : this.skinShatterPool.values()) {
         r.close();
      }
      this.skinShatterPool.clear();
      for (int i = 0; i < this.boundTargets.size(); i++) {
         StringCutEntitySliceRegistry.unmark(this.boundTargets.get(i).entityId);
      }
   }

   // ─────────────────────────── 4. 数学辅助与通道委托 ───────────────────────────

   static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(1.0E-5F, e1 - e0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   static int blendRgb(int rgbA, int rgbB, float t) {
      float k = Mth.clamp(t, 0.0F, 1.0F);
      int r = Math.round(Mth.lerp(k, (rgbA >> 16) & 0xFF, (rgbB >> 16) & 0xFF));
      int g = Math.round(Mth.lerp(k, (rgbA >> 8) & 0xFF, (rgbB >> 8) & 0xFF));
      int b = Math.round(Mth.lerp(k, rgbA & 0xFF, rgbB & 0xFF));
      return (Mth.clamp(r, 0, 255) << 16) | (Mth.clamp(g, 0, 255) << 8) | Mth.clamp(b, 0, 255);
   }

   int currentAge() { return this.age; }
   int totalLifetime() { return this.lifetime; }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      StringCutPassBuilder.emitParticles(this, level, particles);
   }

   @Override
   public void tickFallback(ClientLevel level) {
      StringCutPassBuilder.tickFallback(this, level);
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      StringCutGeometryBuilder.collectRibbons(this, frame, ribbons);
   }

   @Override
   public boolean renderSceneModulate(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return StringCutGeometryBuilder.renderSceneModulate(this, frame, ctx);
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return StringCutGeometryBuilder.renderCustomBody(this, frame, ctx);
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return StringCutGeometryBuilder.renderCustomHdr(this, frame, ctx);
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      return StringCutGeometryBuilder.renderWarpMask(this, frame, ctx);
   }

   @Override
   public void collectPasses(FxFrame frame, EngineQuality.Spec quality, List<EnginePass> out) {
      StringCutPassBuilder.collectPasses(this, frame, quality, out);
   }

   @Override
   public void collectRippleRequests(FxFrame frame, EngineQuality.Spec quality, RippleRequest out) {
      StringCutPassBuilder.collectRippleRequests(this, frame, quality, out);
   }

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      StringCutPassBuilder.contributeOptics(this, frame, optics);
   }

   @Override
   public float shake(FxFrame frame) {
      return StringCutPassBuilder.shake(this, frame);
   }
}
