package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisClock;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.pattern.StringCutPattern;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * SE 2「真·物理宇宙弦切（Cosmic String Cut）」完整体客户端特效（Step 4.3 + Step 4.4 合并定案 · {@code FxTypes = 22}）。
 * <p>
 * 彻底舍弃奇幻发光刀弧与两侧模式 C 光幕，将 100% 视觉纯度倾注于真实天体物理宇宙弦奇观：
 * <ol>
 *   <li><b>贯穿天地极细宇宙弦 + 达朗贝尔尖锐扭结</b>：每个目标胸腹由 2 条按挥刀 {@code roll} 共振的 3D 交叉贯穿天地长弦穿刺
 *       （单挑自动在左右远侧补 2 条倾斜通天边界弦），携 2~3 个高速反弹的尖锐三角折角，折点间绷直如钢丝；</li>
 *   <li><b>全分辨率 Stage 4 双输出 {@code st_string_cut} Pass</b>：单次合批最多 48 条裁剪折线段与 8 枚解析 3D 闭合弦环，
 *       实现景深比例 Gott 无畸变锥形双像、Kaiser–Stebbins 弦两侧冷暖阶跃、尺度 2 强感知负片伪真空裂缝 + 1.5px 纯白奇点芯、
 *       以及全分辨率深度自动捕捉的 3D 地形/实体贯穿交点刺芒；</li>
 *   <li><b>拓扑重连（Intercommutation）与闭合宇宙弦环</b>：到达 {@code bindTicks} 时双弦于交点切断重连为高速弹开的 {@code <  O  >} 分支，
 *       爆发法向空间剪切错位回弹、世界锁定刻面斩痕与 D3 {@code STRING_SNAP} 冲击帧；交点甩出立体扭曲、带精确 {@code C⁰} Cusp 折叠尖点与
 *       准直尖点爆发针芒的闭合宇宙弦环，并向外扩散真·广义相对论四极（{@code + / ×}）纯透明引力波空间折射涟漪；</li>
 *   <li><b>3D 活体双斜切 4 瓣刚体滑移碎裂（{@code STRING_SLICE}）</b>：首拍静默预抓拍目标 3D 活体网格防第 9t 处决竞态，
 *       崩断瞬间沿刚才两道宇宙弦 100% 同源的真实 3D 切面分裂为 4 块刚体，演播「2t 居合炽白/负片切缝停顿 → 错位滑移 → 外缘崩散为切伦科夫星钻」。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class StringCutFx extends StellarisEffect {
   /** 崩断后完整收尾窗口：包含拓扑重连弹开（9t）、闭合环坍缩与强四极引力波（26t）以及 4 瓣刚体滑移碎裂（18t）。 */
   private static final int POST_SNAP_TICKS = 28;
   /** 非 Boss 击杀 4 瓣刚体双斜切滑移时长（tick）。 */
   private static final int SHATTER_KILL_TICKS = 18;
   /** 存活受击目标全息双斜切残影时长（tick）。 */
   private static final int SHATTER_ECHO_TICKS = 11;
   /** 视锥近平面安全裁剪深度（m），杜绝端点越过相机背后产生投影翻转拉伸。 */
   private static final float NEAR_CLIP = 0.12F;

   // ─────────────────────────── Stage 4 零 GC 静态合批工作区（仅在渲染线程读写） ───────────────────────────
   private static int lastSubmittedSceneFrameSeq = Integer.MIN_VALUE;
   private static int lastBatchedSegCount;
   private static int lastBatchedLoopCount;
   private static final List<StringCutFx> BATCH_CASTS = new ArrayList<>(8);
   private static final float[] BUF_SEG_A = new float[StringCutPattern.MAX_SCREEN_SEGMENTS * 4];
   private static final float[] BUF_SEG_B = new float[StringCutPattern.MAX_SCREEN_SEGMENTS * 4];
   private static final float[] BUF_SEG_META = new float[StringCutPattern.MAX_SCREEN_SEGMENTS * 4];
   private static final float[] BUF_LOOP_CENTER_RAD = new float[StringCutPattern.MAX_LOOPS * 4];
   private static final float[] BUF_LOOP_BASIS_U = new float[StringCutPattern.MAX_LOOPS * 4];
   private static final float[] BUF_LOOP_BASIS_V = new float[StringCutPattern.MAX_LOOPS * 4];
   private static final float[] BUF_LOOP_STATE = new float[StringCutPattern.MAX_LOOPS * 4];
   private static final Vec3[] POLY_SCRATCH = new Vec3[5];
   private static final Vec3[] RECOIL_LEFT_SCRATCH = new Vec3[3];
   private static final Vec3[] RECOIL_RIGHT_SCRATCH = new Vec3[3];
   private static final Vector4f TMP_VIEW_A = new Vector4f();
   private static final Vector4f TMP_VIEW_B = new Vector4f();
   private static final Vector4f TMP_CLIP_A = new Vector4f();
   private static final Vector4f TMP_CLIP_B = new Vector4f();

   /** 绑定目标运行时状态（含首拍预抓拍 3D 活体网格、实时位姿跟踪与权威击杀标志）。 */
   private static final class BoundTarget {
      final int entityId;
      final float width;
      final float height;
      final long targetSeed;
      final StringCutPattern.SlicePlaneData slicePlanes;
      @Nullable final StellarisEntityMeshCapture.CapturedMesh capturedMesh;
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

   private final long seed;
   private final int bindTicks;
   private final float visualScale;
   private final float bornSec;
   private final Vec3 focusPos;
   private final StringCutPattern.StringFieldTopology topology;
   private final List<BoundTarget> boundTargets;
   private final List<Vec3> cachedGroundPierces;
   private final boolean showcaseMode;
   private final boolean spawnFollowupFastShowcase;
   private final Vec3 followupOrigin;
   private final Vec3 followupLook;

   private final StellarisEntityShatterRenderer shatterRenderer = new StellarisEntityShatterRenderer();
   private int builtShatterFrameSeq = Integer.MIN_VALUE;
   private boolean shatterUploadedThisFrame;

   private boolean detonateSynced;
   private int snapTick;
   private float snapSec = -1.0F;
   private boolean snapParticlesSpawned;
   private boolean cuspParticlesSpawned;
   private boolean followupTriggered;

   private StringCutFx(
      long seed,
      int bindTicks,
      float visualScale,
      Vec3 focusPos,
      StringCutPattern.StringFieldTopology topology,
      List<BoundTarget> boundTargets,
      List<Vec3> cachedGroundPierces,
      boolean showcaseMode,
      boolean spawnFollowupFastShowcase,
      Vec3 followupOrigin,
      Vec3 followupLook
   ) {
      super(bindTicks + POST_SNAP_TICKS + (spawnFollowupFastShowcase ? 10 : 0));
      this.seed = seed;
      this.bindTicks = Math.max(2, bindTicks);
      this.snapTick = this.bindTicks;
      this.visualScale = Mth.clamp(visualScale, 0.35F, 2.0F);
      this.bornSec = StellarisClock.renderTimeSeconds();
      this.focusPos = focusPos;
      this.topology = topology;
      this.boundTargets = boundTargets;
      this.cachedGroundPierces = cachedGroundPierces;
      this.showcaseMode = showcaseMode;
      this.spawnFollowupFastShowcase = spawnFollowupFastShowcase;
      this.followupOrigin = followupOrigin;
      this.followupLook = followupLook;
   }

   // ─────────────────────────── 1. 网络双阶段入口 & 物理奇观双幕实机验收沙盒 ───────────────────────────

   public static void handlePacket(ClientLevel level, FxEventPacket packet) {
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

      // 首拍静默预抓拍 3D 活体网格（此时目标正被服务端 EntitySuspensionManager 稳固冻结，彻底消除第 9t discard 竞态！）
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
      StringCutFx fx = new StringCutFx(
         packet.seed(), bindTicks, scale, avgCenter, topology, boundList, groundPierces,
         false, false, Vec3.ZERO, Vec3.ZERO
      );
      StellarisManager.add(fx);
   }

   private static void handleDetonateSync(ClientLevel level, FxEventPacket packet) {
      List<StringCutFx> active = new ArrayList<>(4);
      StellarisManager.collectActive(StringCutFx.class, active);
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
    * 第 1 幕慢赏（48t = 2.4s，5 组纵深错落目标覆盖 7~36m），完整检验贯穿天地宇宙弦、尺度 2 强反色裂缝、
    * 景深比例无畸变双像、Kaiser–Stebbins 断层、尖锐扭结、3D 地形穿刺火花、拓扑重连甩环、Cusp 爆发、
    * 四极引力波涟漪与 4 瓣刚体滑移碎裂；随后自动续播第 2 幕实战快节奏（9t = 0.45s，+34° 斜斩）！
    */
   public static void spawnShowcase(ClientLevel level, Vec3 playerEyeOrigin, Vec3 lookDir) {
      spawnShowcaseWave(level, playerEyeOrigin, lookDir, 48, -14.0F, true);
   }

   private static void spawnShowcaseWave(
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

      StringCutPattern.SlashAxisFrame axisFrame = StringCutPattern.buildSlashAxisFrame(origin, fwd, rollDeg, 1.05F, seed);

      // 优先锁定前方 36 格内真实存活生物（最多 4 只），缺省补齐立体纵深代理靶与 3D 活体网格示范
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
            if (to.lengthSqr() > 12.0 && to.normalize().dot(fwd) > 0.28) {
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

      // 纵深错落布阵（近 7.5m / 中 11.5m / 15.5m / 22m / 远 36m），直观对比不同景深下的无畸变双像视差
      double[][] presets = {
         { 7.8, -2.8, -0.4},
         {11.5,  3.2,  0.3},
         {15.5, -0.4,  1.2},
         {22.0,  5.6,  0.5},
         {36.0, -4.2,  1.6}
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
            ent != null, // 沙盒不隐藏真实活生物，仅对虚拟示范靶演播完整不透明 4 瓣碎裂、真实生物叠半透斩裂残影
            slotVirtual[i],
            tSeed,
            topology.slicePlanesByInput()[i],
            mesh
         );
         bt.hitConfirmed = true;
         bt.killed = true;
         boundList.add(bt);
         avgCenter = avgCenter.add(inputs.get(i).centerPos());
      }
      if (idx > 0) {
         avgCenter = avgCenter.scale(1.0 / idx);
      }

      List<Vec3> groundPierces = sampleGroundPierces(level, topology, boundList);
      StringCutFx fx = new StringCutFx(
         seed, demoBindTicks, 1.05F, avgCenter, topology, boundList, groundPierces,
         true, scheduleFastFollowup, origin, fwd
      );
      StellarisManager.add(fx);
   }

   /** 实例创建时一次性采样各贯穿天地弦下插地表的交点（零每 tick 射线检测开销，供 TBO 切伦科夫火花使用）。 */
   private static List<Vec3> sampleGroundPierces(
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
         BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, clipEntity));
         if (hit.getType() == HitResult.Type.BLOCK) {
            result.add(hit.getLocation());
         }
      }
      return result;
   }

   // ─────────────────────────── 2. 调试状态遥测查询 ───────────────────────────

   public static int activeCastCount() {
      List<StringCutFx> active = new ArrayList<>(4);
      StellarisManager.collectActive(StringCutFx.class, active);
      return active.size();
   }

   public static int lastBatchedSegmentCount() {
      return lastBatchedSegCount;
   }

   public static int lastBatchedLoopCount() {
      return lastBatchedLoopCount;
   }

   public static int activeShatterTargetCount() {
      List<StringCutFx> active = new ArrayList<>(4);
      StellarisManager.collectActive(StringCutFx.class, active);
      int sum = 0;
      for (int i = 0; i < active.size(); i++) {
         StringCutFx fx = active.get(i);
         if (fx.isPostSnap() && fx.age - fx.snapTick <= SHATTER_KILL_TICKS) {
            for (int k = 0; k < fx.boundTargets.size(); k++) {
               BoundTarget bt = fx.boundTargets.get(k);
               if (bt.capturedMesh != null && (bt.hitConfirmed || fx.showcaseMode)) {
                  sum++;
               }
            }
         }
      }
      return sum;
   }

   public static int activePrecapturedMeshCount() {
      List<StringCutFx> active = new ArrayList<>(4);
      StellarisManager.collectActive(StringCutFx.class, active);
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

   // ─────────────────────────── 3. 次拍同步、逐 Tick 演化与物理切伦科夫火花 ───────────────────────────

   private void applyDetonateSync(ClientLevel level, int[] ids, int[] detMeta) {
      if (this.detonateSynced) {
         return;
      }
      this.detonateSynced = true;
      this.snapTick = this.age;
      this.snapSec = StellarisClock.renderTimeSeconds();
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
                  // 击杀非 Boss 目标时立刻静默移除客户端实体，杜绝服务端延迟 1t discard 前的红尸侧翻闪烁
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

   private boolean isPostSnap() {
      return this.detonateSynced || this.age >= this.snapTick;
   }

   private float postSnapSeconds(float partialTick) {
      if (this.snapSec >= 0.0F) {
         return Math.max(0.0F, StellarisClock.renderTimeSeconds() - this.snapSec);
      }
      float t = this.age(partialTick) - this.snapTick;
      return t > 0.0F ? (t * 0.05F) : -1.0F;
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
   public boolean hasCustomGeometry() {
      if (!this.isPostSnap()) {
         return false;
      }
      int post = this.age - this.snapTick;
      return post >= 0 && post <= SHATTER_KILL_TICKS + 1;
   }

   @Override
   public void tick(ClientLevel level) {
      // 跟踪仍存活实体的实时位姿（崩断并开始 4 瓣碎裂后锁定斩断瞬间的空间坐标）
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
         }
         if (this.snapSec < 0.0F) {
            this.snapSec = StellarisClock.renderTimeSeconds();
         }
         // 客户端沙盒或极弱网丢包兜底：到达崩断拍自动将全部目标置为已确认
         if (this.showcaseMode) {
            for (int i = 0; i < this.boundTargets.size(); i++) {
               this.boundTargets.get(i).hitConfirmed = true;
            }
         }
      }

      // 沙盒第 1 幕 4 瓣碎裂与引力波演完后自动衔接第 2 幕 9t 实战斜斩快节奏演示
      if (this.spawnFollowupFastShowcase && !this.followupTriggered && this.age >= this.snapTick + POST_SNAP_TICKS - 2) {
         this.followupTriggered = true;
         spawnShowcaseWave(level, this.followupOrigin, this.followupLook, StringCutPattern.DEFAULT_BIND_TICKS, 34.0F, false);
      }
   }

   @Override
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      float phase = StellarisPhaseState.bladePhase();
      int colCherenkov = blendRgb(0x1CF2FF, 0xA858FF, phase * 0.42F);
      int colUv = blendRgb(0x8838FF, 0xFF2882, phase * 0.50F);
      int colWhite = 0xF5FEFF;
      int seedInt = (int)(this.seed ^ (this.seed >>> 32));

      // 1. 蓄弦期：克制且锋利的蓝白切伦科夫高频火花，仅从目标胸腹穿刺点与地表贯穿交点零星迸射
      if (!this.isPostSnap()) {
         float tau = Mth.clamp(this.age / (float)Math.max(1, this.bindTicks), 0.0F, 1.0F);
         // 目标穿刺点火花（每目标每 tick 仅 1 枚尖锐电光针，绝不糊屏）
         int tCap = Math.min(this.boundTargets.size(), 6);
         for (int i = 0; i < tCap; i++) {
            if (((this.age + i) & 1) != 0 && tau < 0.72F) {
               continue;
            }
            BoundTarget bt = this.boundTargets.get(i);
            Vec3 c = bt.interpCenter(1.0F);
            float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + this.age * 131 + i * 271);
            float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + this.age * 223 + i * 389);
            float h2 = StellarisEntityMeshCapture.hashU32Float(seedInt + this.age * 353 + i * 521);
            float az = h0 * Mth.TWO_PI;
            float vy = (h1 - 0.35F) * 0.24F;
            float spd = 0.14F + 0.18F * h2 + 0.10F * tau;
            particles.spawn(
               c.x + (h0 - 0.5) * 0.18, c.y + (h1 - 0.5) * 0.24, c.z + (h2 - 0.5) * 0.18,
               (float)Math.cos(az) * spd, vy, (float)Math.sin(az) * spd,
               c.x, c.y, c.z,
               0.0F, 1.0F, 0.0F,
               0.04F,
               0.022F + 0.018F * h2,
               0.92F,
               (h0 > 0.45F) ? colWhite : colCherenkov,
               (h0 > 0.45F) ? 5.6F : 3.2F,
               4 + (int)(h1 * 4.0F),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               StellarisParticles.Shape.VELOCITY_STREAK
            );
         }

         // 地表 3D 贯穿交点向上飞溅的零星切伦科夫火花
         int gCap = Math.min(this.cachedGroundPierces.size(), 8);
         for (int g = 0; g < gCap; g++) {
            if ((this.age + g) % 3 != 0) {
               continue;
            }
            Vec3 gp = this.cachedGroundPierces.get(g);
            float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + this.age * 197 + g * 613);
            float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + this.age * 317 + g * 829);
            float az = h0 * Mth.TWO_PI;
            particles.spawn(
               gp.x, gp.y + 0.06, gp.z,
               (float)Math.cos(az) * (0.08F + 0.12F * h1),
               0.14F + 0.18F * h0,
               (float)Math.sin(az) * (0.08F + 0.12F * h1),
               gp.x, gp.y, gp.z,
               0.0F, 1.0F, 0.0F,
               0.05F,
               0.020F + 0.015F * h1,
               0.88F,
               colCherenkov,
               4.2F,
               5 + (int)(h0 * 4.0F),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               StellarisParticles.Shape.VELOCITY_STREAK
            );
         }
         return;
      }

      // 2. t = snapTick：拓扑重连瞬间沿双切面爆发冷锐蓝白/紫外星钻与切伦科夫飞针
      if (!this.snapParticlesSpawned) {
         this.snapParticlesSpawned = true;
         StellarisQuality.Spec spec = StellarisPipeline.INSTANCE.quality().effectiveSpec();
         int totalBudget = switch (spec.preset()) {
            case ULTIMATE -> 140;
            case CINEMATIC -> 108;
            case BALANCED -> 72;
            case FALLBACK -> 28;
         };
         int targetsCount = Math.max(1, this.boundTargets.size());
         int perTarget = Mth.clamp(totalBudget / targetsCount, 12, 34);

         for (int t = 0; t < this.boundTargets.size(); t++) {
            BoundTarget bt = this.boundTargets.get(t);
            if (!bt.hitConfirmed && !this.showcaseMode) {
               continue;
            }
            Vec3 c = bt.interpCenter(1.0F);
            StringCutPattern.SlicePlaneData sp = bt.slicePlanes;
            Vec3 n1 = new Vec3(sp.n1x(), sp.n1y(), sp.n1z()).normalize();
            Vec3 n2 = new Vec3(sp.n2x(), sp.n2y(), sp.n2z()).normalize();
            Vec3[] b1 = new Vec3[2];
            Vec3[] b2 = new Vec3[2];
            StringCutPattern.buildStringOrthoBasis(n1, b1);
            StringCutPattern.buildStringOrthoBasis(n2, b2);

            for (int k = 0; k < perTarget; k++) {
               float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + t * 997 + k * 197 + 31);
               float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + t * 997 + k * 419 + 73);
               float h2 = StellarisEntityMeshCapture.hashU32Float(seedInt + t * 997 + k * 733 + 119);
               boolean planeOne = (k & 1) == 0;
               Vec3 uAxis = planeOne ? b1[0] : b2[0];
               Vec3 vAxis = planeOne ? b1[1] : b2[1];
               double ang = h0 * Math.PI * 2.0;
               Vec3 slashDir = uAxis.scale(Math.cos(ang)).add(vAxis.scale(Math.sin(ang))).normalize();

               float speed = (0.14F + 0.30F * h1) * this.visualScale;
               int rgb = (k % 5 == 0) ? colWhite : ((k % 3 == 0) ? colUv : colCherenkov);
               float emit = (k % 5 == 0) ? 7.2F : ((k % 3 == 0) ? 3.8F : 4.8F);
               StellarisParticles.Shape shape = (k % 6 == 0)
                  ? StellarisParticles.Shape.STAR_CORE
                  : ((k % 3 == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.VELOCITY_STREAK);

               particles.spawn(
                  c.x + slashDir.x * 0.22 * h2,
                  c.y + slashDir.y * 0.22 * h2,
                  c.z + slashDir.z * 0.22 * h2,
                  (float)(slashDir.x * speed),
                  (float)(slashDir.y * speed + 0.03F * h2),
                  (float)(slashDir.z * speed),
                  c.x, c.y, c.z,
                  0.0F, 1.0F, 0.0F,
                  0.06F,
                  shape == StellarisParticles.Shape.STAR_CORE ? (0.042F + 0.032F * h2) : (0.026F + 0.022F * h2),
                  0.92F,
                  rgb,
                  emit,
                  9 + (int)(h2 * 10.0F),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  shape
               );
            }
         }
      }

      // 3. t = snapTick + 17：闭合宇宙弦环坍缩至 Cusp 湮灭瞬间（0.86s），各环心迸发一束极精悍高频白青闪星
      if (!this.cuspParticlesSpawned && this.age >= this.snapTick + 17) {
         this.cuspParticlesSpawned = true;
         int cap = Math.min(this.boundTargets.size(), StringCutPattern.MAX_LOOPS);
         for (int t = 0; t < cap; t++) {
            BoundTarget bt = this.boundTargets.get(t);
            if (!bt.hitConfirmed && !this.showcaseMode) {
               continue;
            }
            Vec3 c = bt.interpCenter(1.0F);
            for (int k = 0; k < 8; k++) {
               float h0 = StellarisEntityMeshCapture.hashU32Float(seedInt + t * 577 + k * 251 + 911);
               float h1 = StellarisEntityMeshCapture.hashU32Float(seedInt + t * 577 + k * 467 + 1231);
               float az = h0 * Mth.TWO_PI;
               float elev = (h1 - 0.5F) * 1.4F;
               float ce = (float)Math.cos(elev);
               float spd = 0.24F + 0.22F * h1;
               particles.spawn(
                  c.x, c.y, c.z,
                  (float)Math.cos(az) * ce * spd,
                  (float)Math.sin(elev) * spd,
                  (float)Math.sin(az) * ce * spd,
                  c.x, c.y, c.z,
                  0.0F, 1.0F, 0.0F,
                  0.04F,
                  k < 2 ? 0.052F : 0.024F,
                  0.94F,
                  k < 3 ? colWhite : colCherenkov,
                  k < 3 ? 8.2F : 4.4F,
                  6 + (int)(h0 * 6.0F),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  k < 2 ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.VELOCITY_STREAK
               );
            }
         }
      }
   }

   @Override
   public void tickFallback(ClientLevel level) {
      if (this.age % 2 != 0) {
         return;
      }
      for (int i = 0; i < Math.min(this.boundTargets.size(), 6); i++) {
         Vec3 c = this.boundTargets.get(i).interpCenter(1.0F);
         level.addParticle(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 0.0, 0.14, 0.0);
         if (this.isPostSnap() && this.age == this.snapTick) {
            level.addParticle(ParticleTypes.END_ROD, c.x, c.y, c.z, 0.0, 0.08, 0.0);
         }
      }
   }

   // ─────────────────────────── 4. Stage 4 全分辨率双输出 st_string_cut 合批 Pass ───────────────────────────

   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      if (!StellarisShaders.cosmicStringReady()) {
         return;
      }
      int frameSeq = StellarisManager.renderFrameSeq();
      if (lastSubmittedSceneFrameSeq == frameSeq) {
         return;
      }
      lastSubmittedSceneFrameSeq = frameSeq;

      BATCH_CASTS.clear();
      StellarisManager.collectActive(StringCutFx.class, BATCH_CASTS);
      if (BATCH_CASTS.isEmpty()) {
         lastBatchedSegCount = 0;
         lastBatchedLoopCount = 0;
         return;
      }

      Vec3 cam = frame.camera;
      if (BATCH_CASTS.size() > 1) {
         BATCH_CASTS.sort(Comparator.comparingDouble(fx -> fx.focusPos.distanceToSqr(cam)));
      }

      float pt = frame.partialTick;
      float nowSec = StellarisClock.renderTimeSeconds();
      float screenW = Math.max(1.0F, (float)frame.width);
      float screenH = Math.max(1.0F, (float)frame.height);
      float aspect = screenW / screenH;
      float projFy = Math.max(0.35F, Math.abs(frame.projection.m11()));

      // 统计全部活跃通天弦总数，动态决定是否启用 4 段高精双扭结模式（<=12 弦用 4 段，>12 弦用 3 段保上限）
      int totalPreSnapStrings = 0;
      for (int c = 0; c < BATCH_CASTS.size(); c++) {
         StringCutFx fx = BATCH_CASTS.get(c);
         if (!fx.isPostSnap()) {
            totalPreSnapStrings += fx.topology.strings().size();
         }
      }
      boolean highDetailKinks = totalPreSnapStrings <= 12;

      int segCount = 0;
      int loopCount = 0;
      float globalMinU = 1.0F;
      float globalMinV = 1.0F;
      float globalMaxU = 0.0F;
      float globalMaxV = 0.0F;
      float maxSnapShear = 0.0F;
      float[] boundsBox = new float[]{1.0F, 1.0F, 0.0F, 0.0F};

      for (int c = 0; c < BATCH_CASTS.size(); c++) {
         StringCutFx fx = BATCH_CASTS.get(c);
         float cancelA = fx.cancelAlpha(pt);
         if (cancelA <= 0.004F) {
            continue;
         }

         float ageSec = Math.max(0.0F, nowSec - fx.bornSec);
         float postSnapSec = fx.postSnapSeconds(pt);
         boolean postSnap = postSnapSec >= 0.0F;
         float tau01 = Mth.clamp(fx.age(pt) / (float)Math.max(1, fx.bindTicks), 0.0F, 1.0F);
         // 瞬间裂空入场包络（0~0.045s 干脆利落，绝不拖泥带水）
         float entryEnv = smoothstep(0.0F, 0.045F, ageSec);

         if (!postSnap) {
            // ── 蓄弦阶段：贯穿天地达朗贝尔尖锐扭结折线 ──
            float alpha = entryEnv * cancelA;
            List<StringCutPattern.SkyStringSpec> list = fx.topology.strings();
            for (int s = 0; s < list.size() && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; s++) {
               StringCutPattern.SkyStringSpec spec = list.get(s);
               Vec3 anchor = spec.isBoundary() || spec.targetSlot() >= fx.boundTargets.size()
                  ? spec.fixedAnchor()
                  : fx.boundTargets.get(spec.targetSlot()).interpCenter(pt);
               int ptCount = StringCutPattern.buildKinkPolyline(spec, anchor, tau01, ageSec, highDetailKinks, POLY_SCRATCH);
               int kind = spec.isBoundary() ? StringCutPattern.SEG_KIND_BOUNDARY : StringCutPattern.SEG_KIND_PRIMARY;
               float packedMetaW = kind + Mth.clamp(spec.seed01(), 0.001F, 0.999F);
               for (int p = 0; p + 1 < ptCount && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; p++) {
                  if (appendClippedSegment(
                     frame, POLY_SCRATCH[p], POLY_SCRATCH[p + 1],
                     spec.deficitPx(), alpha, tau01, 0.0F, spec.ksDirSign(), packedMetaW,
                     screenW, screenH, segCount, boundsBox
                  )) {
                     segCount++;
                  }
               }
            }

            // ── 蓄弦期同步悬浮 1~2 枚立体扭曲「闭合宇宙弦环（Cosmic String Loop）」+ 持续微四极引力波，第一眼即同现两种基础构型！ ──
            int[] sortedPre = fx.topology.sortedInputIndices();
            int preLoopLimit = Math.min(sortedPre.length, 2);
            for (int r = 0; r < preLoopLimit && loopCount < StringCutPattern.MAX_LOOPS; r++) {
               int inputIdx = sortedPre[r];
               BoundTarget bt = fx.boundTargets.get(inputIdx);
               StringCutPattern.ReconnectLoopSpec lSpec = fx.topology.loopSpecsByInput()[inputIdx];
               // 悬浮在目标斜上方 +1.5~2.4m 半空，清晰叠在树冠与天空前且不挡生物本体双像
               float lift = (1.55F + 0.85F * lSpec.seed01()) * fx.visualScale;
               Vec3 hoverCenter = bt.interpCenter(pt).add(0.0, lift, 0.0);
               Vector3f rel = frame.rel(hoverCenter);

               float baseR = lSpec.initialRadius() * (0.76F + 0.14F * (float)Math.sin(ageSec * 7.2 + lSpec.seed01() * Mth.TWO_PI));
               float phi = lSpec.seed01() * Mth.TWO_PI + ageSec * (6.2F + 4.8F * tau01);
               // 周期性温和 Cusp 尖点微闪与循环外扩的透明四极引力波涟漪
               float cuspPulse = (float)Math.pow(0.5 + 0.5 * Math.cos(phi * 1.45), 14.0) * (0.35F + 0.45F * tau01) * alpha;
               float gwCycle = (ageSec * 1.15F + lSpec.seed01()) % 1.0F;
               float gwR = Mth.lerp(gwCycle, baseR * 0.75F, lSpec.maxGwRadius() * 0.68F);
               float gwStr = (float)Math.sin(Math.PI * gwCycle) * (0.48F + 0.28F * tau01) * alpha;

               float boundR = Math.max(baseR * 1.75F, gwR * 1.24F) + 0.55F;
               if (!expandBoundsForSphere(frame, rel, boundR, aspect, projFy, boundsBox)) {
                  continue;
               }
               int base = loopCount * 4;
               BUF_LOOP_CENTER_RAD[base] = rel.x;
               BUF_LOOP_CENTER_RAD[base + 1] = rel.y;
               BUF_LOOP_CENTER_RAD[base + 2] = rel.z;
               BUF_LOOP_CENTER_RAD[base + 3] = baseR;

               BUF_LOOP_BASIS_U[base] = (float)lSpec.basisU().x;
               BUF_LOOP_BASIS_U[base + 1] = (float)lSpec.basisU().y;
               BUF_LOOP_BASIS_U[base + 2] = (float)lSpec.basisU().z;
               BUF_LOOP_BASIS_U[base + 3] = gwR;

               BUF_LOOP_BASIS_V[base] = (float)lSpec.basisV().x;
               BUF_LOOP_BASIS_V[base + 1] = (float)lSpec.basisV().y;
               BUF_LOOP_BASIS_V[base + 2] = (float)lSpec.basisV().z;
               BUF_LOOP_BASIS_V[base + 3] = phi;

               BUF_LOOP_STATE[base] = alpha * 0.94F;
               BUF_LOOP_STATE[base + 1] = cuspPulse;
               BUF_LOOP_STATE[base + 2] = gwStr;
               BUF_LOOP_STATE[base + 3] = lSpec.seed01();
               loopCount++;
            }
         } else {
            // ── 崩断后阶段：< O > 拓扑重连左右弹开分支 + 解析 3D 闭合宇宙弦环 + 四极引力波涟漪 ──
            float snapFlash = (float)Math.exp(-postSnapSec * 9.2) * cancelA;
            maxSnapShear = Math.max(maxSnapShear, snapFlash);

            // 1) 重连弹开分支（0 ~ 0.42s 高速向两侧崩裂撤离）
            float recoilAlpha = (1.0F - smoothstep(0.14F, 0.44F, postSnapSec)) * cancelA;
            if (recoilAlpha > 0.005F && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS) {
               List<StringCutPattern.SkyStringSpec> list = fx.topology.strings();
               // 成对遍历各目标的 (branch 0, branch 1) 执行真实拓扑交叉拼接 <  O  >
               int pairCount = fx.boundTargets.size();
               for (int t = 0; t < pairCount && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; t++) {
                  int idx0 = t * 2;
                  int idx1 = t * 2 + 1;
                  if (idx1 >= list.size()) {
                     break;
                  }
                  StringCutPattern.SkyStringSpec s0 = list.get(idx0);
                  StringCutPattern.SkyStringSpec s1 = list.get(idx1);
                  if (s0.isBoundary() || s1.isBoundary()) {
                     continue;
                  }
                  StringCutPattern.ReconnectLoopSpec lSpec = fx.topology.loopSpecsByInput()[s0.targetSlot()];
                  Vec3 center = fx.boundTargets.get(s0.targetSlot()).interpCenter(pt);
                  StringCutPattern.buildIntercommutationBranches(s0, s1, lSpec, center, postSnapSec, RECOIL_LEFT_SCRATCH, RECOIL_RIGHT_SCRATCH);

                  float packedL = StringCutPattern.SEG_KIND_PRIMARY + Mth.clamp(s0.seed01(), 0.001F, 0.999F);
                  float packedR = StringCutPattern.SEG_KIND_PRIMARY + Mth.clamp(s1.seed01(), 0.001F, 0.999F);
                  for (int p = 0; p < 2 && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; p++) {
                     if (appendClippedSegment(
                        frame, RECOIL_LEFT_SCRATCH[p], RECOIL_LEFT_SCRATCH[p + 1],
                        s0.deficitPx() * (0.75F + 0.55F * snapFlash), recoilAlpha, 1.0F, snapFlash, s0.ksDirSign(), packedL,
                        screenW, screenH, segCount, boundsBox
                     )) {
                        segCount++;
                     }
                  }
                  for (int p = 0; p < 2 && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; p++) {
                     if (appendClippedSegment(
                        frame, RECOIL_RIGHT_SCRATCH[p], RECOIL_RIGHT_SCRATCH[p + 1],
                        s1.deficitPx() * (0.75F + 0.55F * snapFlash), recoilAlpha, 1.0F, snapFlash, s1.ksDirSign(), packedR,
                        screenW, screenH, segCount, boundsBox
                     )) {
                        segCount++;
                     }
                  }
               }

               // 单挑远侧边界弦同样柔和弹散淡出
               for (int s = 0; s < list.size() && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; s++) {
                  StringCutPattern.SkyStringSpec spec = list.get(s);
                  if (!spec.isBoundary()) {
                     continue;
                  }
                  int ptCount = StringCutPattern.buildKinkPolyline(spec, spec.fixedAnchor(), 1.0F, ageSec + postSnapSec * 2.5F, false, POLY_SCRATCH);
                  float packedB = StringCutPattern.SEG_KIND_BOUNDARY + Mth.clamp(spec.seed01(), 0.001F, 0.999F);
                  for (int p = 0; p + 1 < ptCount && segCount < StringCutPattern.MAX_SCREEN_SEGMENTS; p++) {
                     if (appendClippedSegment(
                        frame, POLY_SCRATCH[p], POLY_SCRATCH[p + 1],
                        spec.deficitPx(), recoilAlpha * 0.85F, 1.0F, snapFlash * 0.65F, spec.ksDirSign(), packedB,
                        screenW, screenH, segCount, boundsBox
                     )) {
                        segCount++;
                     }
                  }
               }
            }

            // 2) 解析 3D 闭合宇宙弦环（0 ~ 0.96s 剧烈扭曲坍缩 + 2 拍强 Cusp 尖点针芒）+ 强四极透明引力波（0 ~ 1.28s 扩散）
            if (postSnapSec <= 1.32F && loopCount < StringCutPattern.MAX_LOOPS) {
               int[] sorted = fx.topology.sortedInputIndices();
               for (int r = 0; r < sorted.length && loopCount < StringCutPattern.MAX_LOOPS; r++) {
                  int inputIdx = sorted[r];
                  BoundTarget bt = fx.boundTargets.get(inputIdx);
                  if (!bt.hitConfirmed && !fx.showcaseMode) {
                     continue;
                  }
                  StringCutPattern.ReconnectLoopSpec lSpec = fx.topology.loopSpecsByInput()[inputIdx];
                  Vec3 center = bt.interpCenter(pt);
                  Vector3f rel = frame.rel(center);

                  // 环半径演化：0~0.06s 瞬间甩开 → 0.06~0.94s 剧烈加速收缩归零（足够清晰可见、不被瞬间吞没）
                  float openT = smoothstep(0.0F, 0.060F, postSnapSec);
                  float collapseU = Mth.clamp((postSnapSec - 0.05F) / 0.88F, 0.0F, 1.0F);
                  float curLoopR = collapseU >= 0.999F
                     ? 0.0F
                     : lSpec.initialRadius() * Mth.lerp(openT, 0.42F, 1.0F) * (1.0F - (float)Math.pow(collapseU, 1.42));
                  float loopAlpha = (curLoopR > 0.03F)
                     ? (openT * (1.0F - smoothstep(0.86F, 1.0F, collapseU)) * cancelA)
                     : 0.0F;

                  // 相对论振荡相位随收缩急剧加速
                  float phi = lSpec.seed01() * Mth.TWO_PI + postSnapSec * 8.2F + collapseU * collapseU * 15.0F;

                  // 两拍准直 Cusp 尖点爆发：甩环初生尖点（0.12s）+ 坍缩湮灭高潮尖点（0.86s）
                  float cusp1 = (float)Math.exp(-Math.pow((postSnapSec - 0.12F) / 0.060F, 2.0)) * 0.90F;
                  float cusp2 = (float)Math.exp(-Math.pow((postSnapSec - 0.86F) / 0.075F, 2.0)) * 1.00F;
                  float cuspFlash = Math.min(1.0F, (cusp1 + cusp2) * cancelA);

                  // 四极（+ / ×）纯透明引力波：0 ~ 1.26s 持续向外传播，让草地与树木清晰拉伸压缩
                  float gwProg = Mth.clamp(postSnapSec / 1.26F, 0.0F, 1.0F);
                  float gwR = Mth.lerp((float)Math.pow(gwProg, 0.76), 0.55F, lSpec.maxGwRadius());
                  float gwStrength = smoothstep(0.0F, 0.06F, gwProg)
                     * (1.0F - smoothstep(0.48F, 1.0F, gwProg))
                     * cancelA;

                  if (loopAlpha <= 0.004F && cuspFlash <= 0.004F && gwStrength <= 0.004F) {
                     continue;
                  }

                  float boundR = Math.max(curLoopR * 1.75F, gwR * 1.24F) + 0.60F;
                  if (!expandBoundsForSphere(frame, rel, boundR, aspect, projFy, boundsBox)) {
                     continue;
                  }

                  int base = loopCount * 4;
                  BUF_LOOP_CENTER_RAD[base] = rel.x;
                  BUF_LOOP_CENTER_RAD[base + 1] = rel.y;
                  BUF_LOOP_CENTER_RAD[base + 2] = rel.z;
                  BUF_LOOP_CENTER_RAD[base + 3] = Math.max(curLoopR, cuspFlash > 0.02F ? 0.18F : 0.0F);

                  BUF_LOOP_BASIS_U[base] = (float)lSpec.basisU().x;
                  BUF_LOOP_BASIS_U[base + 1] = (float)lSpec.basisU().y;
                  BUF_LOOP_BASIS_U[base + 2] = (float)lSpec.basisU().z;
                  BUF_LOOP_BASIS_U[base + 3] = gwR;

                  BUF_LOOP_BASIS_V[base] = (float)lSpec.basisV().x;
                  BUF_LOOP_BASIS_V[base + 1] = (float)lSpec.basisV().y;
                  BUF_LOOP_BASIS_V[base + 2] = (float)lSpec.basisV().z;
                  BUF_LOOP_BASIS_V[base + 3] = phi;

                  BUF_LOOP_STATE[base] = loopAlpha;
                  BUF_LOOP_STATE[base + 1] = cuspFlash;
                  BUF_LOOP_STATE[base + 2] = gwStrength;
                  BUF_LOOP_STATE[base + 3] = lSpec.seed01();
                  loopCount++;
               }
            }
         }
      }

      lastBatchedSegCount = segCount;
      lastBatchedLoopCount = loopCount;
      if (segCount <= 0 && loopCount <= 0) {
         return;
      }

      globalMinU = Mth.clamp(boundsBox[0], 0.0F, 1.0F);
      globalMinV = Mth.clamp(boundsBox[1], 0.0F, 1.0F);
      globalMaxU = Mth.clamp(boundsBox[2], 0.0F, 1.0F);
      globalMaxV = Mth.clamp(boundsBox[3], 0.0F, 1.0F);
      if (globalMaxU <= globalMinU + 1.0E-4F || globalMaxV <= globalMinV + 1.0E-4F) {
         return;
      }

      final int finalSegs = segCount;
      final int finalLoops = loopCount;
      final float qualityTier = (float)quality.preset().ordinal();
      final float finalSnapShear = maxSnapShear;
      final float bMinU = globalMinU;
      final float bMinV = globalMinV;
      final float bMaxU = globalMaxU;
      final float bMaxV = globalMaxV;
      final float camFx = (float)(cam.x - Math.floor(cam.x / 64.0) * 64.0);
      final float camFy = (float)(cam.y - Math.floor(cam.y / 64.0) * 64.0);
      final float camFz = (float)(cam.z - Math.floor(cam.z / 64.0) * 64.0);
      final float phase = StellarisPhaseState.bladePhase();
      final float relic = StellarisPhaseState.relicPulseEnergy();

      out.add(StellarisPass.scene(
         () -> StellarisShaders.stringCut,
         shader -> {
            shader.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(frameSeq & 4095));
            shader.safeGetUniform("BladePhase").set(phase, relic, 0.0F, 0.0F);
            shader.safeGetUniform("StringMeta").set((float)finalSegs, (float)finalLoops, qualityTier, finalSnapShear);
            shader.safeGetUniform("ScreenBounds").set(bMinU, bMinV, bMaxU, bMaxV);
         },
         programId -> {
            StellarisPipeline.uploadVec4Array(programId, "SegA", BUF_SEG_A);
            StellarisPipeline.uploadVec4Array(programId, "SegB", BUF_SEG_B);
            StellarisPipeline.uploadVec4Array(programId, "SegMeta", BUF_SEG_META);
            StellarisPipeline.uploadVec4Array(programId, "LoopCenterRad", BUF_LOOP_CENTER_RAD);
            StellarisPipeline.uploadVec4Array(programId, "LoopBasisU", BUF_LOOP_BASIS_U);
            StellarisPipeline.uploadVec4Array(programId, "LoopBasisV", BUF_LOOP_BASIS_V);
            StellarisPipeline.uploadVec4Array(programId, "LoopState", BUF_LOOP_STATE);
         }
      ));
   }

   /**
    * 对单条 3D 线段执行严格视图空间近平面裁剪（{@code -viewZ >= 0.12m}）、透视投影与屏幕 AABB 剔除，
    * 并写入 {@code SegA / SegB / SegMeta} 缓冲区（{@code z} 存 {@code 1 / -viewZ} 保证百格长弦零深度漂移）。
    */
   private static boolean appendClippedSegment(
      FxFrame frame,
      Vec3 worldA,
      Vec3 worldB,
      float deficitPx,
      float alpha,
      float tension,
      float snapFlash,
      float ksDirSign,
      float packedMetaW,
      float screenW,
      float screenH,
      int slot,
      float[] boundsBox
   ) {
      float ax = (float)(worldA.x - frame.camera.x);
      float ay = (float)(worldA.y - frame.camera.y);
      float az = (float)(worldA.z - frame.camera.z);
      float bx = (float)(worldB.x - frame.camera.x);
      float by = (float)(worldB.y - frame.camera.y);
      float bz = (float)(worldB.z - frame.camera.z);

      frame.view.transform(TMP_VIEW_A.set(ax, ay, az, 1.0F));
      frame.view.transform(TMP_VIEW_B.set(bx, by, bz, 1.0F));
      float vzA = -TMP_VIEW_A.z;
      float vzB = -TMP_VIEW_B.z;

      if (vzA < NEAR_CLIP && vzB < NEAR_CLIP) {
         return false;
      }
      if (vzA < NEAR_CLIP) {
         float t = (NEAR_CLIP - vzA) / Math.max(1.0E-5F, vzB - vzA);
         ax = Mth.lerp(t, ax, bx);
         ay = Mth.lerp(t, ay, by);
         az = Mth.lerp(t, az, bz);
         vzA = NEAR_CLIP;
      } else if (vzB < NEAR_CLIP) {
         float t = (NEAR_CLIP - vzB) / Math.max(1.0E-5F, vzA - vzB);
         bx = Mth.lerp(t, bx, ax);
         by = Mth.lerp(t, by, ay);
         bz = Mth.lerp(t, bz, az);
         vzB = NEAR_CLIP;
      }

      frame.viewProjection.transform(TMP_CLIP_A.set(ax, ay, az, 1.0F));
      frame.viewProjection.transform(TMP_CLIP_B.set(bx, by, bz, 1.0F));
      if (TMP_CLIP_A.w <= 1.0E-4F || TMP_CLIP_B.w <= 1.0E-4F) {
         return false;
      }

      float uA = (TMP_CLIP_A.x / TMP_CLIP_A.w) * 0.5F + 0.5F;
      float vA = (TMP_CLIP_A.y / TMP_CLIP_A.w) * 0.5F + 0.5F;
      float uB = (TMP_CLIP_B.x / TMP_CLIP_B.w) * 0.5F + 0.5F;
      float vB = (TMP_CLIP_B.y / TMP_CLIP_B.w) * 0.5F + 0.5F;
      if (!Float.isFinite(uA) || !Float.isFinite(vA) || !Float.isFinite(uB) || !Float.isFinite(vB)) {
         return false;
      }

      float padU = (deficitPx * 1.55F + 24.0F) / screenW;
      float padV = (deficitPx * 1.55F + 24.0F) / screenH;
      float minU = Math.min(uA, uB) - padU;
      float maxU = Math.max(uA, uB) + padU;
      float minV = Math.min(vA, vB) - padV;
      float maxV = Math.max(vA, vB) + padV;
      if (maxU < 0.0F || minU > 1.0F || maxV < 0.0F || minV > 1.0F) {
         return false;
      }

      int base = slot * 4;
      BUF_SEG_A[base] = uA;
      BUF_SEG_A[base + 1] = vA;
      BUF_SEG_A[base + 2] = 1.0F / Math.max(NEAR_CLIP, vzA);
      BUF_SEG_A[base + 3] = deficitPx;

      BUF_SEG_B[base] = uB;
      BUF_SEG_B[base + 1] = vB;
      BUF_SEG_B[base + 2] = 1.0F / Math.max(NEAR_CLIP, vzB);
      BUF_SEG_B[base + 3] = alpha;

      BUF_SEG_META[base] = tension;
      BUF_SEG_META[base + 1] = snapFlash;
      BUF_SEG_META[base + 2] = ksDirSign;
      BUF_SEG_META[base + 3] = packedMetaW;

      boundsBox[0] = Math.min(boundsBox[0], Math.max(0.0F, minU));
      boundsBox[1] = Math.min(boundsBox[1], Math.max(0.0F, minV));
      boundsBox[2] = Math.max(boundsBox[2], Math.min(1.0F, maxU));
      boundsBox[3] = Math.max(boundsBox[3], Math.min(1.0F, maxV));
      return true;
   }

   /** 为 3D 闭合弦环与四极引力波球面扩张总屏幕包围盒（相机处于波前球内时安全全屏覆盖）。 */
   private static boolean expandBoundsForSphere(
      FxFrame frame,
      Vector3f rel,
      float boundR,
      float aspect,
      float projFy,
      float[] boundsBox
   ) {
      float dist = rel.length();
      if (dist <= boundR * 1.25F) {
         boundsBox[0] = 0.0F;
         boundsBox[1] = 0.0F;
         boundsBox[2] = 1.0F;
         boundsBox[3] = 1.0F;
         return true;
      }
      frame.viewProjection.transform(TMP_CLIP_A.set(rel.x, rel.y, rel.z, 1.0F));
      if (TMP_CLIP_A.w <= 0.05F) {
         return false;
      }
      float su = (TMP_CLIP_A.x / TMP_CLIP_A.w) * 0.5F + 0.5F;
      float sv = (TMP_CLIP_A.y / TMP_CLIP_A.w) * 0.5F + 0.5F;
      float radV = Math.min(1.5F, (boundR / Math.max(0.25F, TMP_CLIP_A.w)) * projFy * 0.62F + 0.04F);
      float radU = radV / Math.max(0.25F, aspect);
      if (su + radU < 0.0F || su - radU > 1.0F || sv + radV < 0.0F || sv - radV > 1.0F) {
         return false;
      }
      boundsBox[0] = Math.min(boundsBox[0], Math.max(0.0F, su - radU));
      boundsBox[1] = Math.min(boundsBox[1], Math.max(0.0F, sv - radV));
      boundsBox[2] = Math.max(boundsBox[2], Math.min(1.0F, su + radU));
      boundsBox[3] = Math.max(boundsBox[3], Math.min(1.0F, sv + radV));
      return true;
   }

   // ─────────────────────────── 5. 崩断后 3D 活体 STRING_SLICE 四瓣刚体滑移碎裂 ───────────────────────────

   private void ensureShatterUploaded(FxFrame frame) {
      int frameSeq = StellarisManager.renderFrameSeq();
      if (this.builtShatterFrameSeq == frameSeq) {
         return;
      }
      this.builtShatterFrameSeq = frameSeq;
      this.shatterUploadedThisFrame = false;
      if (!this.isPostSnap() || !StellarisShaders.shatterReady()) {
         return;
      }

      float pt = frame.partialTick;
      float postTicks = Math.max(0.0F, this.age(pt) - this.snapTick);
      float cancelA = this.cancelAlpha(pt);
      if (postTicks > SHATTER_KILL_TICKS + 0.5F || cancelA <= 0.004F) {
         return;
      }

      this.shatterRenderer.beginFrame();
      boolean anyAdded = false;
      for (int i = 0; i < this.boundTargets.size(); i++) {
         BoundTarget bt = this.boundTargets.get(i);
         if (bt.capturedMesh == null) {
            continue;
         }
         if (!bt.hitConfirmed && !this.showcaseMode) {
            continue;
         }
         boolean fullKillShatter = (bt.killed && !bt.preserveDeath) || bt.showcaseVirtual;
         int dur = fullKillShatter ? SHATTER_KILL_TICKS : SHATTER_ECHO_TICKS;
         if (postTicks > dur) {
            continue;
         }
         float progress = Mth.clamp(postTicks / (float)dur, 0.0F, 1.0F);
         boolean holoOnly = !fullKillShatter;
         float alpha = (fullKillShatter ? 1.0F : (bt.killed ? 0.78F : 0.62F)) * cancelA;
         float eScale = fullKillShatter ? 1.18F : 0.92F;
         this.shatterRenderer.addStringSlice(
            frame,
            bt.capturedMesh,
            bt.interpFeet(pt),
            bt.toShatterPlanes(holoOnly),
            progress,
            eScale,
            alpha
         );
         anyAdded = true;
      }
      this.shatterUploadedThisFrame = anyAdded && this.shatterRenderer.finishAndUpload();
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      this.ensureShatterUploaded(frame);
      if (!this.shatterUploadedThisFrame) {
         return false;
      }
      return this.shatterRenderer.drawBody(frame, ctx, 1.15F);
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      this.ensureShatterUploaded(frame);
      if (!this.shatterUploadedThisFrame) {
         return false;
      }
      return this.shatterRenderer.drawHdr(frame, ctx, 1.15F);
   }

   // ─────────────────────────── 6. 光学与 D3 STRING_SNAP 冲击帧贡献 ───────────────────────────

   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      float postSec = this.postSnapSeconds(frame.partialTick);
      if (postSec < 0.0F || postSec > 1.05F) {
         return;
      }
      float dist = (float)frame.camera.distanceTo(this.focusPos);
      float distAtten = 1.0F - smoothstep(22.0F, 80.0F, dist);
      float cancelA = this.cancelAlpha(frame.partialTick);
      if (distAtten <= 0.01F || cancelA <= 0.01F) {
         return;
      }

      float snapEnv = (float)Math.exp(-postSec * 8.5) * distAtten * cancelA;
      float cuspEnv = (float)Math.exp(-Math.pow((postSec - 0.86F) / 0.080F, 2.0)) * distAtten * cancelA;
      float peakEnv = Math.max(snapEnv, cuspEnv * 0.78F);

      // 不再在白昼蓝天铺全屏半调网点（改为 st_string_cut 局部法向剪切错位 + 世界锁刻面斩痕 + 干脆光学色散与微收束）
      if (peakEnv > 0.02F) {
         float phase = StellarisPhaseState.bladePhase();
         int streakRgb = blendRgb(0xB8F6FF, 0xE8AEFF, phase * 0.45F);
         // 高阈值（2.35）确保仅奇点白芯与 Cusp 尖点爆发唤起冷冽变形星芒
         optics.addAnamorphicStreak(0.68F * peakEnv, 2.35F, streakRgb);
         optics.addAberration(0.22F * snapEnv);
         float[] focusUv = frame.screenUv(this.focusPos);
         if (focusUv != null) {
            optics.addZoomBlur(0.055F * snapEnv, focusUv);
         }
         optics.addVignette(0x040A1E, 0.10F * snapEnv);
         optics.enableAutoExposure(0.32F * peakEnv, 0.66F, 0.54F, 0.45F);
      }
   }

   @Override
   public float shake(FxFrame frame) {
      float postSec = this.postSnapSeconds(frame.partialTick);
      if (postSec < 0.0F || postSec > 0.30F) {
         return 0.0F;
      }
      float dist = (float)frame.camera.distanceTo(this.focusPos);
      float atten = 1.0F - smoothstep(14.0F, 56.0F, dist);
      return (float)Math.exp(-postSec * 12.0) * 0.24F * atten * this.cancelAlpha(frame.partialTick);
   }

   @Override
   public void onRemoved() {
      this.shatterRenderer.close();
   }

   // ─────────────────────────── 7. 数学辅助 ───────────────────────────

   private static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(1.0E-5F, e1 - e0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   private static int blendRgb(int rgbA, int rgbB, float t) {
      float k = Mth.clamp(t, 0.0F, 1.0F);
      int r = Math.round(Mth.lerp(k, (rgbA >> 16) & 0xFF, (rgbB >> 16) & 0xFF));
      int g = Math.round(Mth.lerp(k, (rgbA >> 8) & 0xFF, (rgbB >> 8) & 0xFF));
      int b = Math.round(Mth.lerp(k, rgbA & 0xFF, rgbB & 0xFF));
      return (Mth.clamp(r, 0, 255) << 16) | (Mth.clamp(g, 0, 255) << 8) | Mth.clamp(b, 0, 255);
   }
}
