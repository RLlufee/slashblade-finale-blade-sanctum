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
   static final int POST_SNAP_TICKS = 28;
   /** 非 Boss 击杀 4 瓣刚体双斜切滑移时长（tick）。 */
   static final int SHATTER_KILL_TICKS = 18;
   /** 存活受击目标全息双斜切残影时长（tick）。 */
   static final int SHATTER_ECHO_TICKS = 11;
   /** 视锥近平面安全裁剪深度（m），杜绝端点越过相机背后产生投影翻转拉伸。 */
   static final float NEAR_CLIP = 0.12F;

   // ─────────────────────────── Stage 4 零 GC 静态合批工作区（仅在渲染线程读写） ───────────────────────────
   static int lastSubmittedSceneFrameSeq = Integer.MIN_VALUE;
   static int lastBatchedSegCount;
   static int lastBatchedLoopCount;
   static final List<StringCutFx> BATCH_CASTS = new ArrayList<>(8);
   static final float[] BUF_SEG_A = new float[StringCutPattern.MAX_SCREEN_SEGMENTS * 4];
   static final float[] BUF_SEG_B = new float[StringCutPattern.MAX_SCREEN_SEGMENTS * 4];
   static final float[] BUF_SEG_META = new float[StringCutPattern.MAX_SCREEN_SEGMENTS * 4];
   static final float[] BUF_LOOP_CENTER_RAD = new float[StringCutPattern.MAX_LOOPS * 4];
   static final float[] BUF_LOOP_BASIS_U = new float[StringCutPattern.MAX_LOOPS * 4];
   static final float[] BUF_LOOP_BASIS_V = new float[StringCutPattern.MAX_LOOPS * 4];
   static final float[] BUF_LOOP_STATE = new float[StringCutPattern.MAX_LOOPS * 4];
   static final Vec3[] POLY_SCRATCH = new Vec3[5];
   static final Vec3[] RECOIL_LEFT_SCRATCH = new Vec3[3];
   static final Vec3[] RECOIL_RIGHT_SCRATCH = new Vec3[3];
   static final Vector4f TMP_VIEW_A = new Vector4f();
   static final Vector4f TMP_VIEW_B = new Vector4f();
   static final Vector4f TMP_CLIP_A = new Vector4f();
   static final Vector4f TMP_CLIP_B = new Vector4f();

   /** 绑定目标运行时状态（含首拍预抓拍 3D 活体网格、实时位姿跟踪与权威击杀标志）。 */
   static final class BoundTarget {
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

   final long seed;
   final int bindTicks;
   final float visualScale;
   final float bornSec;
   final Vec3 focusPos;
   final StringCutPattern.StringFieldTopology topology;
   final List<BoundTarget> boundTargets;
   final List<Vec3> cachedGroundPierces;
   final boolean showcaseMode;
   final boolean spawnFollowupFastShowcase;
   final Vec3 followupOrigin;
   final Vec3 followupLook;

   final StellarisEntityShatterRenderer shatterRenderer = new StellarisEntityShatterRenderer();
   int builtShatterFrameSeq = Integer.MIN_VALUE;
   boolean shatterUploadedThisFrame;

   boolean detonateSynced;
   int snapTick;
   float snapSec = -1.0F;
   boolean snapParticlesSpawned;
   boolean cuspParticlesSpawned;
   boolean followupTriggered;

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

   static void handleDetonateSync(ClientLevel level, FxEventPacket packet) {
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

   void applyDetonateSync(ClientLevel level, int[] ids, int[] detMeta) {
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

   boolean isPostSnap() {
      return this.detonateSynced || this.age >= this.snapTick;
   }

   float postSnapSeconds(float partialTick) {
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
   public void onRemoved() {
      this.shatterRenderer.close();
   }

   // ─────────────────────────── 7. 数学辅助 ───────────────────────────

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
   public void emitParticles(ClientLevel level, StellarisParticles particles) {
      StringCutPassBuilder.emitParticles(this, level, particles);
   }

   @Override
   public void tickFallback(ClientLevel level) {
      StringCutPassBuilder.tickFallback(this, level);
   }

   @Override
   public void collectPasses(FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      StringCutPassBuilder.collectPasses(this, frame, quality, out);
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      return StringCutPassBuilder.renderCustomBody(this, frame, ctx);
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, StellarisPipeline.RenderContext ctx) {
      return StringCutPassBuilder.renderCustomHdr(this, frame, ctx);
   }

   @Override
   public void contributeOptics(FxFrame frame, StellarisOpticsState optics) {
      StringCutPassBuilder.contributeOptics(this, frame, optics);
   }

   @Override
   public float shake(FxFrame frame) {
      return StringCutPassBuilder.shake(this, frame);
   }
}
