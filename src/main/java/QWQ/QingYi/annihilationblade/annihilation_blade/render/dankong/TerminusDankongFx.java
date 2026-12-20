package QWQ.QingYi.annihilationblade.annihilation_blade.render.dankong;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.causal.TerminusCausalPoseHistory;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.causal.TerminusEntitySliceRenderer;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.portal.TerminusSpatialPortalRenderer;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.pose.TerminusCameraDynamics;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.pose.TerminusFirstPersonHandDynamics;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.pose.TerminusPoseController;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.world_rift.TerminusDankongRiftBridge;
import QWQ.QingYi.annihilationblade.annihilation_blade.visual.AnnihilationFxEvents;
import QWQ.QingYi.annihilationblade.render_engine.EngineEffect;
import QWQ.QingYi.annihilationblade.render_engine.EngineEventPacket;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePass;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.RippleRequest;
import QWQ.QingYi.annihilationblade.render_engine.audio.DimensionAcousticDirector;
import QWQ.QingYi.annihilationblade.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationblade.render_engine.mesh.MeshPlaneSlicer;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.world.WorldSliceController;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 SE 1「断空·瞬狱终闪」破界重铸主控制器（Step T3 · {@code FxTypes.TERMINUS_DANKONG = 29}）。
 * <p>
 * 全面统筹五大破界能力，呈现纯冷靛原画美学（0% 暖金）与极致居合仪式感：
 * <ul>
 *   <li><b>B1 真 3D 空间断面门</b>：起点宏伟主门 + 关键落点穿刺副门（写入共享 D24、独立歪斜实景折射 + 星渊镜廊）；</li>
 *   <li><b>B2 双轨真实世界 3D 空间切片</b>：纳刀合鞘瞬间原版走真区块几何 Mixin 切割，Embeddium/光影自动走高精度深度 3D 重建切片；</li>
 *   <li><b>B3 因果骨骼历史居合残影</b>：基于真实 36 tick 历史姿态烘焙立体冷靛线框残影与手中 3D 湮灭之刃，胸口连出棱柱因果斩线；</li>
 *   <li><b>A3 极致居合实体剖分节拍</b>：瞬闪期实体冷峻定格留 2px 冰青切缝微颤，纳刀 0ms 死寂后与真实世界切片同步一分为二露出深渊星海断面；</li>
 *   <li><b>B5 + B6 姿态运镜与硬件 OpenAL EFX 声场</b>：居合姿态、纳刀微停顿、0ms 死寂低通闷响与 2.5s 耳鸣回升，并自动感应蓝图球壳与神威联动。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusDankongFx extends EngineEffect {
   public enum DebugMode { MULTI, SINGLE, WORLD_SLICE, BLUEPRINT, LINKAGE }

   private static final int MAX_PORTALS = 6;
   private static final int MAX_GHOSTS = 14;
   private static final int MAX_SLICED_TARGETS = 128;
   private static final int LIGHTWEIGHT_SLICE_THRESHOLD = 36;
   private static final int MAX_LINES = 256;
   private static final int MAX_RIPPLES = 32;
   private static final double EFFECT_RANGE = 56.0;

   private final Vec3 originChest;
   private final Vec3 originFeet;
   private final Vector3f initialLook;
   private final Vector3f horizLook;
   private final float scale;
   private final int casterId;
   private final boolean worldRiftLinkage;
   private final RandomSource random;
   private final boolean debugForceBlueprint;

   // 专属 GPU 批处理渲染器（本实例析构时 100% 释放 VBO）
   private final TerminusSpatialPortalRenderer portalRenderer = new TerminusSpatialPortalRenderer();
   private final TerminusDankongMeshBuilder geoBuilder = new TerminusDankongMeshBuilder();
   private final TerminusEntitySliceRenderer entitySliceRenderer = new TerminusEntitySliceRenderer();

   private final List<PortalEntry> portals = new ArrayList<>(8);
   private final List<GhostEntry> ghosts = new ArrayList<>(16);
   private final List<SlashLine> lines = new ArrayList<>(96);
   private final List<StrikeRipple> strikeRipples = new ArrayList<>(24);
   private final List<DeathMark> marks = new ArrayList<>(48);
   private final List<SlicedTarget> slicedTargets = new ArrayList<>(64);
   private final Set<Integer> slicedEntityIds = new HashSet<>(64);
   private final Map<Integer, EntityMeshCapture.CapturedMesh> preCapturedMeshes = new HashMap<>();
   private final List<StrikeBurst> pendingCrystalBursts = new ArrayList<>();

   private Vec3 lastAnchorChest;
   private Vec3 sliceWorldAnchor;
   private final Vector3f mainPlaneNormal = new Vector3f(0.32F, 0.88F, 0.34F).normalize();
   private final Vector3f mainSlideDir = new Vector3f(0.88F, -0.35F, 0.32F).normalize();
   @Nullable private Vector3f subPlaneNormal;
   @Nullable private Vector3f subSlideDir;

   private int stopAtTick = -1;
   private int lastStrikeTick = -100;
   private boolean sheatheSilenceFired;
   private boolean sheatheDetonateFired;
   private boolean ripplePulseEmitted;
   private boolean cutRailsPublished;
   private boolean debugShowcase;
   private int debugScriptStep;
   private int debugMaxSteps;
   private final List<Vec3> debugTargets = new ArrayList<>();

   private boolean bodyBuiltThisFrame;
   private int lastBuiltFrameSeq = -1;

   public TerminusDankongFx(ClientLevel level, EngineEventPacket packet) {
      super(50);
      this.scale = Mth.clamp(packet.scale(), 0.45F, 2.5F);
      this.casterId = packet.casterId();
      this.random = RandomSource.create(packet.seed());
      this.debugForceBlueprint = false;

      int kind = packet.intParam() & 0xF;
      this.worldRiftLinkage = (packet.intParam() & AnnihilationFxEvents.DANKONG_FLAG_RIFT_LINKAGE) != 0;
      boolean isOpen = kind == AnnihilationFxEvents.DANKONG_OPEN;

      this.originChest = isOpen ? packet.origin() : packet.origin().subtract(packet.direction());
      this.originFeet = this.originChest.add(0.0, -0.92, 0.0);
      Vec3 look = packet.direction().lengthSqr() > 1.0E-4 ? packet.direction().normalize() : new Vec3(0.0, 0.0, 1.0);
      this.initialLook = new Vector3f((float)look.x, (float)look.y, (float)look.z).normalize();
      this.horizLook = TerminusDankongPattern.horizontalForward(this.initialLook);
      this.lastAnchorChest = this.originChest;
      this.sliceWorldAnchor = this.originChest.add(look.scale(6.5));

      this.computeDefaultWorldSlicePlanes(this.initialLook);

      if (isOpen) {
         this.initOriginOpen(level, packet.entityIds());
      } else {
         this.onStrikeReceived(level, packet);
      }
   }

   /** 专供 {@code /terminus debug test dankong} 启动完整电影级四幕自演剧本的构造函数。 */
   private TerminusDankongFx(ClientLevel level, LocalPlayer player, DebugMode mode) {
      super(72);
      this.scale = 1.05F;
      this.casterId = player.getId();
      this.random = RandomSource.create(level.getGameTime() ^ 0x5EED1234L);
      this.worldRiftLinkage = (mode == DebugMode.LINKAGE);
      this.debugForceBlueprint = (mode == DebugMode.BLUEPRINT);
      this.debugShowcase = true;

      Vec3 look = player.getLookAngle();
      Vec3 horiz = new Vec3(look.x, 0.0, look.z);
      if (horiz.lengthSqr() < 1.0E-4) {
         horiz = new Vec3(0.0, 0.0, 1.0);
      } else {
         horiz = horiz.normalize();
      }
      Vec3 right = new Vec3(-horiz.z, 0.0, horiz.x);
      this.originFeet = player.position();
      this.originChest = this.originFeet.add(0.0, player.getBbHeight() * 0.55, 0.0);
      this.initialLook = new Vector3f((float)horiz.x, 0.08F, (float)horiz.z).normalize();
      this.horizLook = TerminusDankongPattern.horizontalForward(this.initialLook);
      this.lastAnchorChest = this.originChest;
      this.sliceWorldAnchor = this.originChest.add(horiz.scale(7.5));
      this.computeDefaultWorldSlicePlanes(this.initialLook);

      // 优先拾取视野前方真实生物，无生物则在前方 5~11m 自动布置 1~5 个高精演示靶位
      int targetCount = (mode == DebugMode.SINGLE) ? 1 : (mode == DebugMode.WORLD_SLICE ? 2 : 5);
      List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, new AABB(this.sliceWorldAnchor, this.sliceWorldAnchor).inflate(14.0), e -> e.isAlive() && e.getId() != player.getId());
      int[] ids = new int[Math.min(targetCount, nearby.size())];
      for (int i = 0; i < ids.length; i++) {
         ids[i] = nearby.get(i).getId();
         this.debugTargets.add(nearby.get(i).position().add(0.0, nearby.get(i).getBbHeight() * 0.5, 0.0));
      }
      for (int idx = this.debugTargets.size(); idx < targetCount; idx++) {
         double side = ((idx & 1) == 0 ? 1.0 : -1.0) * (1.2 + idx * 0.85);
         this.debugTargets.add(this.originFeet.add(horiz.scale(5.2 + idx * 1.9)).add(right.scale(side)).add(0.0, 0.95 + (idx % 3) * 0.32, 0.0));
      }
      this.debugMaxSteps = this.debugTargets.size();
      this.initOriginOpen(level, ids);
   }

   public static TerminusDankongFx createDebugShowcase(ClientLevel level, LocalPlayer player, DebugMode mode) {
      return new TerminusDankongFx(level, player, mode);
   }

   private void computeDefaultWorldSlicePlanes(Vector3f forward) {
      this.mainPlaneNormal.set(TerminusDankongPattern.buildSlashPlaneNormal(forward, 0.52F));
      Vector3f right = new Vector3f(forward).cross(0.0F, 1.0F, 0.0F);
      if (right.lengthSquared() < 1.0E-4F) {
         right.set(1.0F, 0.0F, 0.0F);
      } else {
         right.normalize();
      }
      this.mainSlideDir.set(right).fma(-right.dot(this.mainPlaneNormal), this.mainPlaneNormal).normalize();
   }

   private void initOriginOpen(ClientLevel level, int[] targetIds) {
      // 1. 起点背后 1.65m 展开宏伟 B1 空间断面门（严格置于玩家身后，归位纳刀时绝不遮挡正前方视野！）
      Vec3 portalPos = this.originChest.add(-this.horizLook.x * 1.65, 0.18, -this.horizLook.z * 1.65);
      Vector3f tiltUp = new Vector3f(-this.horizLook.z * 0.23F, 0.97F, this.horizLook.x * 0.23F).normalize();
      this.portals.add(new PortalEntry(portalPos, new Vector3f(this.horizLook), tiltUp, 1.15F * this.scale, 2.15F * this.scale, 0, true, 0.0F));

      // 2. 在起点留下一尊回溯 4 tick 真实骨骼的起手居合因果残影（B3）
      Entity caster = level.getEntity(this.casterId);
      float yaw = yawOf(this.horizLook);
      EntityMeshCapture.CapturedMesh openGhostMesh = TerminusCausalPoseHistory.INSTANCE.bakePlayerIaidoGhost(
         caster, 4, yaw, 0.0F, 0.92F, -0.55F, this.random.nextLong()
      );
      if (openGhostMesh != null) {
         this.ghosts.add(new GhostEntry(this.originFeet, this.originChest, yaw, openGhostMesh, 0, 0.0F));
      }

      // 3. 锁定目标挂载 3D 死兆星 + 旋转凝滞锁环，并立即预抓拍真实皮肤网格（超 36 只自动切换轻量真皮保流畅）
      float maxDist = 1.0F;
      boolean lightweightPre = targetIds.length > LIGHTWEIGHT_SLICE_THRESHOLD;
      for (int id : targetIds) {
         Entity entity = level.getEntity(id);
         if (entity != null) {
            Vec3 c = entity.position().add(0.0, entity.getBbHeight() * 0.52, 0.0);
            float d = (float)c.distanceTo(this.originChest);
            maxDist = Math.max(maxDist, d);
            this.marks.add(new DeathMark(id, c, d, Math.max(0.55F, entity.getBbWidth() * 0.85F)));
            if (entity instanceof LivingEntity le && !this.preCapturedMeshes.containsKey(id)) {
               this.preCapturedMeshes.put(id, EntityMeshCapture.captureOrProxy(
                  le, Math.max(0.45F, le.getBbWidth()), Math.max(0.65F, le.getBbHeight()), this.random.nextLong(), lightweightPre
               ));
            }
         }
      }
      for (DeathMark mark : this.marks) {
         mark.delayTicks = 0.6F + (mark.distance / maxDist) * 4.5F;
      }

      // 4. B5 专属居合姿态与镜头微推 + B6 空间金属混响与破门切音
      if (this.isLocalCaster()) {
         TerminusPoseController.INSTANCE.triggerSkillPose(TerminusPoseController.ActionPose.DANKONG_FLASH, 1.4F);
         TerminusCameraDynamics.INSTANCE.kickSlashTilt(1.0F, 0.85F);
         TerminusFirstPersonHandDynamics.INSTANCE.kickDankongSlash(1.0F, 0.88F);
      }
      DimensionAcousticDirector.triggerDankongFlash(this.originChest, this.distanceFactorToCamera(), 0);
   }

   @Override
   protected void onSustainedStart(int duration) {
      this.lifetime = Math.max(this.lifetime, duration + TerminusDankongPattern.SHEATHE_EPILOGUE_TICKS + 12);
   }

   @Override
   public void onSustainedUpdate(ClientLevel level, EngineEventPacket event) {
      if ((event.intParam() & 0xF) == AnnihilationFxEvents.DANKONG_STRIKE && this.stopAtTick < 0) {
         this.onStrikeReceived(level, event);
      }
   }

   @Override
   public void onSustainedStop() {
      this.beginSheathe();
   }

   private void onStrikeReceived(ClientLevel level, EngineEventPacket packet) {
      Vec3 toChest = packet.origin();
      Vec3 fromChest = toChest.subtract(packet.direction());
      int strikeIndex = (packet.intParam() >>> 4) & 0xFF;
      int[] ids = packet.entityIds();
      int[] packedOffsets = packet.targetTicks();
      int targetId = (ids.length > 0) ? ids[0] : -1;
      Entity targetEnt = targetId >= 0 ? level.getEntity(targetId) : null;
      LivingEntity livingTarget = targetEnt instanceof LivingEntity le ? le : null;

      Vec3 targetFeet;
      Vec3 targetCenter;
      if (livingTarget != null) {
         targetFeet = livingTarget.position();
         targetCenter = targetFeet.add(0.0, livingTarget.getBbHeight() * 0.52, 0.0);
      } else if (packedOffsets.length > 0 && AnnihilationFxEvents.hasDankongTargetOffset(packedOffsets[0])) {
         targetFeet = AnnihilationFxEvents.unpackDankongTargetFeet(packedOffsets[0], toChest);
         targetCenter = targetFeet.add(0.0, Math.max(0.85, packet.radius() * 0.52), 0.0);
      } else {
         targetCenter = toChest.add(packet.direction().lengthSqr() > 1.0E-4 ? packet.direction().normalize().scale(1.6) : new Vec3(0.0, 0.0, 1.6));
         targetFeet = targetCenter.add(0.0, -Math.max(0.85, packet.radius() * 0.5), 0.0);
      }

      Vector3f travelDir = this.registerStrikeVisuals(level, fromChest, toChest, targetFeet, targetCenter, livingTarget, targetId, packet.radius(), strikeIndex);

      // 沿途顺斩收编的额外未锁定目标（ids[1..N]）：
      // 1) 为每一只沿途目标独立构造贴身 3D 斩痕 + 专属斜切面 + 必劈两半切片 + 切口冰晶；
      // 2) 若客户端追踪边界导致 level.getEntity 返回 null，仍从 packedOffsets 解码精确 3D 世界坐标生成切片，100% 杜绝凭空消失！
      for (int i = 1; i < ids.length; i++) {
         int exId = ids[i];
         Entity extraEnt = level.getEntity(exId);
         LivingEntity extra = extraEnt instanceof LivingEntity le ? le : null;
         Vec3 exFeet, exCenter;
         float exW = 0.72F, exH = Math.max(1.2F, packet.radius());
         if (extra != null) {
            exFeet = extra.position();
            exH = Math.max(0.45F, extra.getBbHeight());
            exW = Math.max(0.40F, extra.getBbWidth());
            exCenter = exFeet.add(0.0, exH * 0.52, 0.0);
         } else if (i < packedOffsets.length && AnnihilationFxEvents.hasDankongTargetOffset(packedOffsets[i])) {
            exFeet = AnnihilationFxEvents.unpackDankongTargetFeet(packedOffsets[i], toChest);
            exCenter = exFeet.add(0.0, exH * 0.52, 0.0);
         } else {
            exCenter = fromChest.lerp(toChest, (double)i / (ids.length + 1));
            exFeet = exCenter.add(0.0, -exH * 0.52, 0.0);
         }
         float exRoll = (((strikeIndex + i) & 1) == 0 ? 1.0F : -1.0F) * (0.40F + ((strikeIndex + i) % 3) * 0.14F);
         Vector3f exNormal = TerminusDankongPattern.buildSlashPlaneNormal(travelDir, exRoll);
         Vector3f exTangent = TerminusDankongPattern.buildSlashTangent(exNormal, travelDir);
         Vec3[] exCut = TerminusDankongPattern.buildEntityCutSegment(exCenter, exTangent, exW, exH, this.scale);
         Vec3[] exSubs = TerminusDankongPattern.buildCrossSubCutSegments(exCenter, exNormal, exTangent, exW, exH, this.scale, strikeIndex + i);
         this.addEntitySlashLines(exCut, exSubs, exCenter, strikeIndex + i, 0.092F * this.scale);
         this.enqueueSlicedTarget(extra, exId, exFeet, exCenter, exCut[0], exCut[1], exSubs[0], exSubs[1], exW, exH, exNormal, exTangent, strikeIndex + i * 0.15F);
         this.pendingCrystalBursts.add(new StrikeBurst(exCenter, exNormal, exTangent));
         this.marks.removeIf(m -> m.entityId == exId);
      }
   }

   /** 为单个目标登记 1 道厚重主斜斩 + 2 道延迟交叉短斩（贴在生物身上，绝不往屏幕中央乱划）。 */
   private void addEntitySlashLines(Vec3[] mainCut, Vec3[] subCuts, Vec3 anchor, int index, float halfWidth) {
      if (this.lines.size() < MAX_LINES) {
         this.lines.add(new SlashLine(mainCut[0], mainCut[1], halfWidth, this.age, index, true, false, anchor));
      }
      for (int k = 0; k < 2 && this.lines.size() < MAX_LINES; k++) {
         this.lines.add(new SlashLine(subCuts[k * 2], subCuts[k * 2 + 1], halfWidth * 0.74F, this.age + 0.75F * (k + 1), index, true, true, anchor));
      }
   }

   private Vector3f registerStrikeVisuals(
      ClientLevel level, Vec3 fromChest, Vec3 toChest, Vec3 targetFeet, Vec3 targetCenter,
      @Nullable LivingEntity livingTarget, int fallbackEntityId, float fallbackHeight, int strikeIndex
   ) {
      // 1. 瞬闪通道纤锐因果丝线（起点 -> 落点，收细并配合近相机淡出绝不糊脸）
      Vec3 travel = toChest.subtract(fromChest);
      Vector3f travelDir = travel.lengthSqr() > 1.0E-4
         ? new Vector3f((float)travel.x, (float)travel.y, (float)travel.z).normalize()
         : new Vector3f(this.horizLook);
      if (this.lines.size() < MAX_LINES) {
         this.lines.add(new SlashLine(fromChest, toChest, 0.048F * this.scale, this.age, strikeIndex, false, false, fromChest.lerp(toChest, 0.5)));
      }

      // 2. 紧贴目标躯干的厚重楔形主斜斩 + 2 道交叉短斩 + 垂直闪现方向的双圈爆裂空间涟漪
      float bodyW = livingTarget != null ? Math.max(0.40F, livingTarget.getBbWidth()) : 0.75F;
      float bodyH = livingTarget != null ? Math.max(0.45F, livingTarget.getBbHeight()) : Math.max(1.2F, fallbackHeight);
      float rollAngle = ((strikeIndex & 1) == 0 ? 1.0F : -1.0F) * (0.44F + (strikeIndex % 3) * 0.14F);
      Vector3f slashNormal = TerminusDankongPattern.buildSlashPlaneNormal(travelDir, rollAngle);
      Vector3f slashTangent = TerminusDankongPattern.buildSlashTangent(slashNormal, travelDir);
      Vec3[] cutSeg = TerminusDankongPattern.buildEntityCutSegment(targetCenter, slashTangent, bodyW, bodyH, this.scale);
      Vec3[] subSegs = TerminusDankongPattern.buildCrossSubCutSegments(targetCenter, slashNormal, slashTangent, bodyW, bodyH, this.scale, strikeIndex);
      this.addEntitySlashLines(cutSeg, subSegs, targetCenter, strikeIndex, 0.105F * this.scale);
      if (this.strikeRipples.size() < MAX_RIPPLES) {
         this.strikeRipples.add(new StrikeRipple(targetCenter, new Vector3f(travelDir), Math.max(0.45F, bodyH * 0.55F), this.age));
      }

      // 3. 中途穿刺副门：严格过滤原点回位后的正前方视线走廊，绝不生成在玩家脸前堵死视野！
      if (this.portals.size() < MAX_PORTALS && (strikeIndex == 0 || (strikeIndex & 1) == 1)) {
         Vec3 midPortalPos = fromChest.lerp(toChest, 0.72);
         if (!TerminusDankongPattern.isPortalObstructingReturnView(midPortalPos, this.originChest, this.horizLook)) {
            Vector3f portalUp = new Vector3f(slashNormal).cross(travelDir).normalize();
            if (Math.abs(portalUp.y) < 0.25F) {
               portalUp.set(0.0F, 1.0F, 0.0F);
            }
            this.portals.add(new PortalEntry(
               midPortalPos, new Vector3f(travelDir), portalUp,
               0.72F * this.scale, 1.42F * this.scale, strikeIndex + 1, false, this.age
            ));
         }
      }

      // 4. 在出发点烘焙 B3 因果骨骼居合残影（含真实历史步态 + 交替左右居合斩姿）
      if (this.ghosts.size() < MAX_GHOSTS) {
         Entity caster = level.getEntity(this.casterId);
         float yaw = yawOf(travelDir);
         float swingRad = ((strikeIndex & 1) == 0 ? 0.65F : -0.68F);
         EntityMeshCapture.CapturedMesh ghostMesh = TerminusCausalPoseHistory.INSTANCE.bakePlayerIaidoGhost(
            caster, Math.min(16, 2 + strikeIndex * 2), yaw, 0.0F, 0.96F, swingRad, this.random.nextLong()
         );
         if (ghostMesh != null) {
            this.ghosts.add(new GhostEntry(fromChest.add(0.0, -0.92, 0.0), fromChest, yaw, ghostMesh, strikeIndex + 1, this.age));
         }
      }

      // 5. A3 极致居合实体预剖分 + 瞬闪双侧冰晶爆发（按网格真实质心 100% 一分为二）
      int resolvedId = livingTarget != null ? livingTarget.getId() : fallbackEntityId;
      this.enqueueSlicedTarget(livingTarget, resolvedId, targetFeet, targetCenter, cutSeg[0], cutSeg[1], subSegs[0], subSegs[1], bodyW, bodyH, slashNormal, slashTangent, strikeIndex);
      this.pendingCrystalBursts.add(new StrikeBurst(targetCenter, new Vector3f(slashNormal), new Vector3f(slashTangent)));
      this.lastStrikeTick = this.age;

      // 更新 B2 真实世界空间切片主/副切面（贴合实际战场与主斩向，多目标自动升级双交叉 4 板块！）
      if (strikeIndex == 0) {
         this.sliceWorldAnchor = targetCenter;
         this.mainPlaneNormal.set(slashNormal);
         this.mainSlideDir.set(slashTangent);
      } else if (strikeIndex == 1 && this.subPlaneNormal == null) {
         Vector3f n2 = TerminusDankongPattern.buildSlashPlaneNormal(travelDir, -0.58F);
         if (Math.abs(n2.dot(this.mainPlaneNormal)) < 0.85F) {
            this.subPlaneNormal = n2;
            this.subSlideDir = new Vector3f(n2).cross(this.mainPlaneNormal).normalize();
         }
         // 多目标时取战区重心作为世界切片锚点
         this.sliceWorldAnchor = this.sliceWorldAnchor.lerp(targetCenter, 0.35);
      }

      // 移除该目标的死兆星标记（已命中转入切缝定格）
      if (resolvedId >= 0) {
         this.marks.removeIf(m -> m.entityId == resolvedId);
      }

      this.lastAnchorChest = toChest;
      if (this.isLocalCaster()) {
         float dirSgn = (strikeIndex & 1) == 0 ? 1.0F : -1.0F;
         TerminusPoseController.INSTANCE.triggerSkillPose(TerminusPoseController.ActionPose.DANKONG_FLASH, 0.55F);
         TerminusCameraDynamics.INSTANCE.kickSlashTilt(dirSgn, 0.92F);
         TerminusFirstPersonHandDynamics.INSTANCE.kickDankongSlash(dirSgn, 1.05F);
      }
      DimensionAcousticDirector.triggerDankongFlash(targetCenter, this.distanceFactorToCamera(), strikeIndex + 1);
      return travelDir;
   }

   private void enqueueSlicedTarget(
      @Nullable LivingEntity livingTarget, int entityId, Vec3 targetFeet, Vec3 targetCenter,
      Vec3 cutA, Vec3 cutB, Vec3 subCutA, Vec3 subCutB, float fallbackWidth, float fallbackHeight,
      Vector3f slashNormal, Vector3f slashTangent, float strikeOrder
   ) {
      if (entityId >= 0 && !this.slicedEntityIds.add(entityId)) return;
      int cap = Math.min(MAX_SLICED_TARGETS, TerminusDankongPattern.maxSlicedTargets(EnginePipeline.INSTANCE.quality().effectiveSpec()));
      if (this.slicedTargets.size() >= cap) {
         // 极端超限（>96/128 只怪）时优先淘汰距起点最远的旧目标，绝不隐藏眼前目标令其凭空消失！
         int farthestIdx = -1;
         double farthestDist = -1.0;
         for (int i = 0; i < this.slicedTargets.size(); i++) {
            double d = this.slicedTargets.get(i).centerPos.distanceToSqr(this.originChest);
            if (d > farthestDist) { farthestDist = d; farthestIdx = i; }
         }
         if (farthestIdx < 0 || targetCenter.distanceToSqr(this.originChest) >= farthestDist) {
            if (entityId >= 0) this.slicedEntityIds.remove(entityId);
            return;
         }
         SlicedTarget evicted = this.slicedTargets.remove(farthestIdx);
         if (evicted.entityId >= 0) {
            TerminusEntitySliceRenderer.unmarkEntity(evicted.entityId);
            this.slicedEntityIds.remove(evicted.entityId);
         }
      }
      float h = livingTarget != null ? Math.max(0.35F, livingTarget.getBbHeight()) : Math.max(1.2F, fallbackHeight);
      float w = livingTarget != null ? Math.max(0.35F, livingTarget.getBbWidth()) : Math.max(0.45F, fallbackWidth);
      boolean lightweight = this.slicedTargets.size() >= LIGHTWEIGHT_SLICE_THRESHOLD;
      EntityMeshCapture.CapturedMesh raw = entityId >= 0 ? this.preCapturedMeshes.remove(entityId) : null;
      if (raw == null) raw = EntityMeshCapture.captureOrProxy(livingTarget, w, h, this.random.nextLong(), lightweight);
      MeshPlaneSlicer.SplitMesh split = MeshPlaneSlicer.sliceThroughCentroid(raw, slashNormal.x, slashNormal.y, slashNormal.z);
      this.slicedTargets.add(new SlicedTarget(
         entityId, targetFeet, targetCenter, cutA, cutB, subCutA, subCutB, Math.max(0.42F, Math.max(w * 0.72F, h * 0.42F)),
         split, raw.textureLocation, new Vector3f(slashNormal), new Vector3f(slashTangent), Math.min(2.6F, strikeOrder * 0.22F), this.age
      ));
   }

   private void beginSheathe() {
      if (this.stopAtTick >= 0) return;
      this.stopAtTick = this.age;
      this.lifetime = this.age + TerminusDankongPattern.SHEATHE_EPILOGUE_TICKS;
      Minecraft mc = Minecraft.getInstance();
      if (this.isLocalCaster() && mc.player != null) {
         TerminusPhaseState.triggerSheathe(mc.player);
         TerminusPoseController.INSTANCE.triggerSkillPose(TerminusPoseController.ActionPose.SHEATHE, 0.65F);
      }
   }

   private float sheatheElapsed(float partialTick) { return this.stopAtTick < 0 ? -1.0F : ((this.age - this.stopAtTick) + partialTick); }
   private float resolveBlueprintMix() { return QWQ.QingYi.annihilationblade.annihilation_blade.render.void_dominion.TerminusBlueprintField.sampleForEffect(this.focus(), this.debugForceBlueprint || TerminusPhaseState.debugPhaseMode() == TerminusPhaseState.DebugPhaseMode.BLUEPRINT); }
   private boolean isLocalCaster() { LocalPlayer local = Minecraft.getInstance().player; return local != null && local.getId() == this.casterId; }
   private float distanceFactorToCamera() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) return 1.0F;
      double dist = mc.gameRenderer.getMainCamera().getPosition().distanceTo(this.sliceWorldAnchor);
      return dist >= EFFECT_RANGE ? 0.0F : Mth.clamp((float)(1.0 - dist / EFFECT_RANGE), 0.0F, 1.0F);
   }

   @Override public Vec3 focus() { return this.sliceWorldAnchor; }
   @Override public double cullDistance() { return 128.0; }

   @Override
   public void tick(ClientLevel level) {
      if (this.debugShowcase && this.stopAtTick < 0 && this.age >= 4 && (this.age - 4) % 4 == 0) {
         if (this.debugScriptStep < this.debugMaxSteps) {
            Vec3 tc = this.debugTargets.get(this.debugScriptStep);
            Vec3 from = this.lastAnchorChest, approach = tc.subtract(from);
            Vec3 dir = approach.lengthSqr() > 1.0E-4 ? approach.normalize() : new Vec3(this.horizLook.x, 0.0, this.horizLook.z);
            Vec3 to = tc.subtract(dir.scale(1.25));
            LivingEntity found = level.getEntitiesOfClass(LivingEntity.class, new AABB(tc, tc).inflate(1.2),
               e -> e.isAlive() && e.getId() != this.casterId).stream().findFirst().orElse(null);
            this.registerStrikeVisuals(level, from, to,
               found != null ? found.position() : tc.add(0.0, -0.95, 0.0),
               found != null ? found.position().add(0.0, found.getBbHeight() * 0.52, 0.0) : tc,
               found, found != null ? found.getId() : -1, 1.85F, this.debugScriptStep++);
         } else {
            this.beginSheathe();
         }
      }
      for (DeathMark mark : this.marks) {
         Entity ent = level.getEntity(mark.entityId);
         if (ent != null && ent.isAlive()) {
            mark.worldPos = ent.position().add(0.0, ent.getBbHeight() * 0.52, 0.0);
         }
      }
      float distGain = this.distanceFactorToCamera();
      if (this.stopAtTick < 0) {
         DimensionAcousticDirector.requestDimensionField(0.18F * distGain, 0.42F * distGain, 0.0F);
      } else {
         float st = this.age - this.stopAtTick;
         if (!this.sheatheSilenceFired && st >= 0.0F) {
            this.sheatheSilenceFired = true;
            DimensionAcousticDirector.triggerSheatheSilence(5, distGain);
         }
         if (st >= 0.0F && st < TerminusDankongPattern.SHEATHE_FREEZE_END) {
            DimensionAcousticDirector.requestDimensionField(0.92F * distGain, 0.68F * distGain, 0.16F * distGain);
         }
         if (!this.sheatheDetonateFired && st >= TerminusDankongPattern.SHEATHE_FREEZE_END) {
            this.sheatheDetonateFired = true;
            DimensionAcousticDirector.triggerSheatheDetonation(this.sliceWorldAnchor, distGain);
            if (this.isLocalCaster()) {
               TerminusCameraDynamics.INSTANCE.kickSlashTilt(1.0F, 1.25F);
               TerminusFirstPersonHandDynamics.INSTANCE.kickSheatheSnap(1.18F);
            }
         }
      }
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      float st = this.stopAtTick < 0 ? -1.0F : (this.age - this.stopAtTick);
      boolean bp = this.resolveBlueprintMix() > 0.5F;
      if (st >= 0.5F && st < TerminusDankongPattern.SHEATHE_FREEZE_END) {
         particles.requestMotionScale(0.05F);
         return;
      }
      int colCyan = bp ? 0xF5FAFF : 0x32E6FF;
      int colSilver = bp ? 0xB8CBE8 : 0xC8E2FF;
      int colIndigo = bp ? 0x8EA4C4 : 0x5C2EE8;
      int colMag = (bp || !this.worldRiftLinkage) ? colCyan : 0xE83CD8;

      if (!this.pendingCrystalBursts.isEmpty()) {
         int perBurst = this.pendingCrystalBursts.size() > 6 ? 12 : 22;
         for (int b = 0; b < this.pendingCrystalBursts.size(); b++) {
            StrikeBurst burst = this.pendingCrystalBursts.get(b);
            TerminusDankongPattern.emitCutCrystalBurst(particles, this.random, burst.center, burst.normal, burst.tangent,
               perBurst, 0.42F, 0.92F, colCyan, colSilver, colMag);
         }
         this.pendingCrystalBursts.clear();
      }
      if (st < 0.0F && !this.lines.isEmpty()) {
         SlashLine latest = this.lines.get(this.lines.size() - 1);
         for (int i = 0; i < 6; i++) {
            Vec3 p = latest.start.lerp(latest.end, this.random.nextDouble());
            particles.spawn(p.x, p.y, p.z, (this.random.nextFloat() - 0.5F) * 0.28F, (this.random.nextFloat() - 0.4F) * 0.24F,
               (this.random.nextFloat() - 0.5F) * 0.28F, p.x, p.y, p.z, 0.0F, 1.0F, 0.0F, 0.02F, 0.044F, 3.2F,
               (i & 1) == 0 ? colCyan : colSilver, 2.8F, 14, GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.DIAMOND_CRYSTAL);
         }
      }
      if (st >= TerminusDankongPattern.SHEATHE_FREEZE_END && st < TerminusDankongPattern.SHEATHE_FREEZE_END + 1.2F) {
         TerminusDankongPattern.emitSheatheAnchorBurst(particles, this.random, this.sliceWorldAnchor,
            this.mainSlideDir, this.mainPlaneNormal, this.scale, colCyan, colSilver, colIndigo, colMag);
         int perTarget = this.slicedTargets.size() > 36 ? 12 : (this.slicedTargets.size() > 16 ? 18 : 26);
         for (SlicedTarget target : this.slicedTargets) {
            TerminusDankongPattern.emitCutCrystalBurst(particles, this.random, target.centerPos, target.slashNormal, target.slideDir,
               perTarget, 0.52F, 1.15F, colCyan, colSilver, colMag);
         }
      }
   }

   @Override
   public void tickFallback(ClientLevel level) {
      if (this.age % 2 == 0) {
         level.addParticle(ParticleTypes.END_ROD, this.sliceWorldAnchor.x, this.sliceWorldAnchor.y, this.sliceWorldAnchor.z, 0.0, 0.06, 0.0);
      }
   }

   /** 于 {@code AFTER_SKY}（区块绘制前）同步提交能力 B2 真实世界 3D 空间切片状态（零帧延迟！）。 */
   @Override
   public void prepareWorldSlice(Vec3 cameraPos, float partialTicks) {
      float st = this.sheatheElapsed(partialTicks);
      if (st < 0.0F) return;
      float slideProg = TerminusDankongPattern.worldSliceProgress(st);
      float glow = TerminusDankongPattern.worldEdgeGlow(st);
      if (slideProg <= 0.002F && glow <= 0.005F) return;
      TerminusConfigSnapshot cfg = TerminusConfigSnapshot.current();
      WorldSliceController.submitWorldSlice(
         this.sliceWorldAnchor, cameraPos, this.mainPlaneNormal, this.mainSlideDir, 0.0F,
         this.subPlaneNormal, this.subSlideDir, 0.0F, slideProg, 1.28F * this.scale, 4.0F,
         38.0F * Math.max(0.85F, Math.min(1.4F, this.scale)), glow, this.resolveBlueprintMix(),
         (this.age + partialTicks) * 0.05F, cfg.worldSpatialSliceEnabled()
      );
   }

   @Nullable @Override
   public WorldCapture.Request worldCaptureRequest(FxFrame frame, EngineQuality.Spec quality) {
      return (!TerminusConfigSnapshot.current().multiPortalRefractionEnabled() || this.portals.isEmpty())
         ? null : WorldCapture.Request.ambientMirror(this.originChest, 42.0F);
   }

   @Override public boolean hasCustomGeometry() { return TerminusShaders.dankongReady(); }
   @Override public boolean hasWarpGeometry() { return TerminusShaders.dankongPortalReady() && !this.portals.isEmpty(); }

   private void ensureFrameGeometryBuilt(FxFrame frame) {
      int frameSeq = EngineManager.renderFrameSeq();
      if (this.lastBuiltFrameSeq == frameSeq && this.bodyBuiltThisFrame) {
         return;
      }
      this.lastBuiltFrameSeq = frameSeq;

      float ageF = this.age(frame.partialTick);
      float st = this.sheatheElapsed(frame.partialTick);
      float cancelFade = this.cancelAlpha(frame.partialTick);
      float bp = this.resolveBlueprintMix();
      float freezeW = TerminusDankongPattern.freezeWeight(st);
      float detFlash = TerminusDankongPattern.detonateFlash(st);
      float baseMag = this.worldRiftLinkage ? 0.58F : (detFlash * 0.42F);

      // 1. 构建 B1 空间断面门动态 VBO（主门位于玩家背后 1.65m；中途副门在纳刀前迅速闭合不挡战场）
      this.portalRenderer.beginFrame();
      for (PortalEntry p : this.portals) {
         float open;
         float alpha = cancelFade;
         if (p.isOrigin) {
            open = TerminusDankongPattern.originPortalOpen(ageF, st);
         } else {
            float localAge = Math.max(0.0F, ageF - p.bornTick);
            float intro = TerminusDankongPattern.smoothstep(0.0F, 1.8F, localAge);
            float outro = st < 0.0F ? 1.0F : (1.0F - TerminusDankongPattern.smoothstep(0.0F, 5.2F, st));
            open = intro * (0.45F + 0.55F * outro);
            alpha *= outro;
         }
         if (open > 0.015F && alpha > 0.01F) {
            float pulse = (p.isOrigin ? 0.45F : 0.65F) + freezeW * 0.95F + detFlash * 1.45F;
            this.portalRenderer.addPortal(
               frame, p.center, p.normal, p.up,
               p.halfWidth, p.halfHeight, open, pulse, p.seedIndex,
               Math.min(1.0F, baseMag + detFlash * 0.35F), bp, alpha
            );
         }
      }
      this.portalRenderer.uploadFrame();

      // 2. 构建 B3 因果骨骼居合残影 + 贴身立体棱柱斩线 + 死兆星 + 贴地空间波环（全链路带近相机防糊脸衰减）
      this.geoBuilder.beginFrame();
      int ghostCount = this.ghosts.size();
      for (int i = 0; i < ghostCount; i++) {
         GhostEntry g = this.ghosts.get(i);
         float orderRatio = ghostCount <= 1 ? 0.0F : (float)i / (ghostCount - 1);
         float dissolve = TerminusDankongPattern.ghostDissolveProgress(st, orderRatio);
         float intro = TerminusDankongPattern.smoothstep(0.0F, 1.5F, Math.max(0.0F, ageF - g.bornTick));
         float nearFade = TerminusDankongPattern.nearCameraFade(frame, g.chestPos, 1.05F, 2.35F);
         float alpha = cancelFade * intro * (1.0F - dissolve) * nearFade;
         if (alpha > 0.008F) {
            float gEnergy = 0.58F + freezeW * 1.35F + detFlash * 1.05F;
            this.geoBuilder.addCausalGhost(
               frame, g.mesh, g.feetPos, g.bodyYaw, gEnergy, dissolve,
               orderRatio, baseMag, bp, alpha
            );
            // 残影胸口连向下一尊残影的纤细因果连线
            if (i + 1 < ghostCount) {
               GhostEntry next = this.ghosts.get(i + 1);
               float linkFade = Math.min(nearFade, TerminusDankongPattern.nearCameraFade(frame, next.chestPos, 1.05F, 2.35F));
               if (linkFade > 0.02F) {
                  this.geoBuilder.addPrismSlashLine(
                     frame, g.chestPos, next.chestPos,
                     (0.022F + 0.022F * freezeW) * this.scale,
                     0.58F + freezeW * 1.15F, orderRatio, baseMag, bp, alpha * linkFade * 0.72F
                  );
               }
            }
         }
      }

      // 瞬闪路径丝线、贴身主/交叉斩痕 & 纳刀死寂拍疾速延展的极细空间切丝（复刻旧版 longLine 蓄势仪式感且绝不糊脸！）
      int lineCount = this.lines.size();
      float longWireExt = (st >= 0.0F && st < TerminusDankongPattern.SLICE_REJOIN_END)
         ? TerminusDankongPattern.smoothstep(0.0F, 2.0F, st) : 0.0F;
      float longWireAlpha = (st >= 0.0F && st < TerminusDankongPattern.SLICE_REJOIN_END)
         ? ((st < TerminusDankongPattern.SHEATHE_FREEZE_END ? 0.85F : (1.0F - TerminusDankongPattern.smoothstep(TerminusDankongPattern.SHEATHE_FREEZE_END, TerminusDankongPattern.SLICE_REJOIN_END, st))) * cancelFade)
         : 0.0F;
      for (int i = 0; i < lineCount; i++) {
         SlashLine line = this.lines.get(i);
         float localAge = ageF - line.bornTick;
         if (localAge < 0.0F) continue;
         float drawProg = TerminusDankongPattern.smoothstep(0.0F, line.isSubCut ? 0.75F : 1.0F, localAge);
         float outro = st < 0.0F ? 1.0F : (1.0F - TerminusDankongPattern.smoothstep(7.5F + (i % 5) * 0.7F, 15.5F + (i % 5) * 0.7F, st));
         float nearFade = line.isTargetCut
            ? (0.65F + 0.35F * TerminusDankongPattern.nearCameraFade(frame, line.anchor, 0.55F, 1.45F))
            : TerminusDankongPattern.nearCameraFade(frame, line.anchor, 1.05F, 2.35F);
         float alpha = cancelFade * outro * nearFade;
         if (alpha > 0.008F && drawProg > 0.01F) {
            Vec3 mid = line.start.lerp(line.end, 0.5);
            Vec3 halfSpan = line.end.subtract(mid).scale(drawProg);
            float width = line.halfWidth * TerminusDankongPattern.slashWidthMultiplier(localAge, freezeW, detFlash, outro, line.isTargetCut);
            float freshFlare = (line.isTargetCut && localAge < 2.8F) ? (1.0F - localAge / 2.8F) * 1.15F : 0.0F;
            float lEnergy = (line.isTargetCut ? 1.35F : 0.78F) + freshFlare + freezeW * 1.35F + detFlash * 1.85F;
            this.geoBuilder.addPrismSlashLine(frame, mid.subtract(halfSpan), mid.add(halfSpan), width, lEnergy, (i % 8) / 8.0F, baseMag, bp, alpha);
            // 纳刀死寂拍：每道主生物斩痕沿真实刀向拉出凌厉 2.2cm 空间切丝，连缀整片战场蓄势待斩！
            if (line.isTargetCut && !line.isSubCut && longWireExt > 0.01F && longWireAlpha > 0.01F) {
               Vec3 dir = line.end.subtract(line.start);
               double dLen = dir.length();
               if (dLen > 1.0E-4) {
                  Vec3 uDir = dir.scale(1.0 / dLen);
                  double reach = dLen * 0.5 + 24.0 * longWireExt * this.scale;
                  float wireW = Math.max(0.022F * this.scale, (float)line.anchor.distanceTo(frame.camera) * 0.0028F) * (1.0F + detFlash * 0.75F);
                  this.geoBuilder.addPrismSlashLine(frame, line.anchor.subtract(uDir.scale(reach)), line.anchor.add(uDir.scale(reach)),
                     wireW, 1.85F + freezeW * 1.05F + detFlash * 1.35F, (i % 8) / 8.0F, baseMag, bp, longWireAlpha * nearFade * 0.88F);
               }
            }
         }
      }

      // 瞬闪命中瞬间：生物切口垂直于闪现方向的冰青/电紫双圈爆裂空间涟漪
      for (int i = 0; i < this.strikeRipples.size(); i++) {
         StrikeRipple rip = this.strikeRipples.get(i);
         float nearFade = 0.58F + 0.42F * TerminusDankongPattern.nearCameraFade(frame, rip.center, 0.65F, 1.65F);
         if (nearFade <= 0.01F) continue;
         for (int layer = 0; layer < 2; layer++) {
            float dur = layer == 0 ? 5.8F : 5.2F;
            float rt = ageF - rip.bornTick - layer * 0.75F;
            if (rt >= 0.0F && rt < dur) {
               float k = rt / dur, inv = 1.0F - k;
               float r = (rip.baseRadius * (0.62F - 0.10F * layer) + (2.55F - 0.50F * layer) * (1.0F - inv * inv * inv)) * this.scale;
               this.geoBuilder.addPlaneRing(frame, rip.center, rip.normal, r, ((0.095F - 0.022F * layer) * inv + 0.018F) * this.scale,
                  (1.85F - 0.35F * layer) * (1.0F - k * 0.45F), Math.min(1.0F, baseMag + layer * 0.50F), bp, inv * inv * cancelFade * nearFade * (layer == 0 ? 0.92F : 0.72F));
            }
         }
      }

      // 未斩中前的 3D 死兆星立体菱形准星 + 腰际旋转因果凝滞锁环（呼应索敌禁 AI 时停效果）
      if (st < 0.0F) {
         Vector3f lockNormal = new Vector3f(0.08F, 0.99F, 0.06F).normalize();
         for (DeathMark mark : this.marks) {
            float mAge = ageF - mark.delayTicks;
            if (mAge > 0.0F) {
               float pop = TerminusDankongPattern.smoothstep(0.0F, 2.5F, mAge);
               float rad = mark.radius * (1.45F - 0.45F * pop);
               this.geoBuilder.addDeathStarMark(frame, mark.worldPos, rad, frame.time * 2.1F + mark.entityId * 0.7F, 0.85F, baseMag, bp, cancelFade * pop * 0.92F);
               this.geoBuilder.addPlaneRing(frame, mark.worldPos.add(0.0, -0.18, 0.0), lockNormal,
                  mark.radius * (1.28F - 0.20F * pop), 0.045F * this.scale, 1.15F, baseMag, bp, cancelFade * pop * 0.78F);
            }
         }
      }

      // 纳刀齐斩：脚下贴地爆裂扩散空间冲击环（已彻底移除正前方遮挡视野的垂直巨柱！）
      if (st >= TerminusDankongPattern.SHEATHE_FREEZE_END - 0.3F) {
         float shockAge = st - TerminusDankongPattern.SHEATHE_FREEZE_END;
         if (shockAge >= 0.0F && shockAge < 15.0F) {
            float p = Mth.clamp(shockAge / 12.0F, 0.0F, 1.0F), inv = 1.0F - p;
            float ringR = (1.4F + 16.5F * (1.0F - inv * inv * inv)) * this.scale;
            this.geoBuilder.addSheatheShockRing(frame, this.originFeet.add(0.0, 0.08, 0.0), ringR,
               (0.32F + 0.62F * inv) * this.scale, 2.20F * (1.0F - p * 0.55F), baseMag + detFlash * 0.45F, bp, inv * inv * cancelFade * 0.94F);
         }
      }
      // 纳刀齐斩瞬间对每个被劈开目标切口绽放锐利立体斩裂冲击环 + 修长一闪十字剑芒（瞬闪 & 齐斩双爆点！）
      for (SlicedTarget target : this.slicedTargets) {
         float hitAge = ageF - target.bornTick;
         if (hitAge >= 0.0F && hitAge < 2.2F) {
            float hk = 1.0F - hitAge / 2.2F;
            this.geoBuilder.addCutImpactBurst(frame, target.centerPos, target.slideDir, target.slashNormal,
               (0.95F + target.bodyRadius * 0.88F) * (0.55F + 0.45F * hk) * this.scale,
               (0.088F * hk + 0.024F) * this.scale, 1.85F * hk, baseMag, bp, hk * hk * cancelFade);
         }
         float splitAge = st - (TerminusDankongPattern.SHEATHE_FREEZE_END + target.staggerTicks);
         if (splitAge >= 0.0F && splitAge < 8.0F) {
            float sp = splitAge / 8.0F, inv = 1.0F - sp;
            float r = (target.bodyRadius * 0.62F + target.bodyRadius * 2.15F * (1.0F - inv * inv * inv)) * this.scale;
            this.geoBuilder.addPlaneRing(frame, target.centerPos, target.slashNormal, r,
               (0.105F * inv + 0.022F) * this.scale, 1.85F * (1.0F - sp * 0.45F),
               Math.min(1.0F, baseMag + 0.42F), bp, inv * inv * cancelFade * 0.90F);
            if (splitAge < 2.8F) {
               float sk = 1.0F - splitAge / 2.8F;
               this.geoBuilder.addCutImpactBurst(frame, target.centerPos, target.slideDir, target.slashNormal,
                  (1.18F + target.bodyRadius * 1.02F) * (0.48F + 0.52F * sk) * this.scale,
                  (0.105F * sk + 0.028F) * this.scale, 2.05F * sk, Math.min(1.0F, baseMag + 0.40F), bp, sk * sk * cancelFade);
            }
         }
      }
      this.geoBuilder.uploadFrame();

      // 3. 构建 A3 极致居合 3D 实体刚体单平面剖分 VBO（联动模式下双幕交接：保留两半完整至 21.5t 静待神威无损接管，零双尸体重叠！）
      if (this.worldRiftLinkage && !this.cutRailsPublished && st >= TerminusDankongPattern.SHEATHE_FREEZE_END && TerminusConfigSnapshot.current().comboResonanceEnabled()) {
         this.cutRailsPublished = true;
         for (int i = 0; i < this.lines.size(); i++) {
            SlashLine l = this.lines.get(i);
            if (l.isTargetCut && !l.isSubCut) TerminusDankongRiftBridge.publishCutRail(l.start, l.end, l.anchor);
         }
      }
      this.entitySliceRenderer.beginFrame();
      for (SlicedTarget target : this.slicedTargets) {
         if (this.worldRiftLinkage && target.entityId >= 0 && TerminusDankongRiftBridge.isClaimedByRift(target.entityId)) continue;
         float splitProg = TerminusDankongPattern.entitySplitProgress(st, target.staggerTicks);
         float dissolveProg = this.worldRiftLinkage
            ? (st < 21.5F ? 0.0F : Mth.clamp((st - 21.5F) / 9.5F, 0.0F, 1.0F))
            : TerminusDankongPattern.entityDissolveProgress(st, target.staggerTicks);
         if (this.worldRiftLinkage && st >= TerminusDankongPattern.SHEATHE_FREEZE_END && target.entityId >= 0) {
            TerminusDankongRiftBridge.publishCorpse(target.entityId, target.feetPos, target.centerPos, target.bodyRadius,
               target.splitMesh, target.skinTexture, target.slashNormal, target.slideDir, splitProg);
         }
         float alpha = cancelFade * (1.0F - dissolveProg * dissolveProg);
         if (alpha > 0.006F) {
            if (target.entityId >= 0) TerminusEntitySliceRenderer.markEntitySuppressed(target.entityId, frameSeq);
            float hitAge = Math.max(0.0F, ageF - target.bornTick);
            float hitPulse = (st < 0.0F) ? Math.max(0.0F, 1.0F - hitAge / 3.4F) : 0.0F;
            float seamCharge = 0.65F + freezeW * 1.25F + detFlash * 1.35F + hitPulse * 1.65F + (this.worldRiftLinkage && st >= 10.0F ? 0.45F : 0.0F);
            this.entitySliceRenderer.addSlicedTarget(frame, target.splitMesh, target.skinTexture, target.feetPos, target.slideDir,
               seamCharge, splitProg, dissolveProg, Math.min(1.0F, baseMag + (splitProg > 0.05F ? detFlash * 0.35F : 0.0F)), bp, alpha);
         }
      }
      this.entitySliceRenderer.uploadFrame();

      this.bodyBuiltThisFrame = true;
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameGeometryBuilt(frame);
      boolean drew = false;
      // 顺序写入共享 D24 深度：空间断面门 -> 3D 剖分实体 -> 因果骨骼残影与斩线暗槽
      if (this.portalRenderer.drawBody(frame, ctx)) drew = true;
      if (this.entitySliceRenderer.drawBody(frame, ctx)) drew = true;
      if (this.geoBuilder.drawBody(frame, ctx)) drew = true;
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameGeometryBuilt(frame);
      boolean drew = false;
      if (this.portalRenderer.drawHdr(frame, ctx)) drew = true;
      if (this.entitySliceRenderer.drawHdr(frame, ctx)) drew = true;
      if (this.geoBuilder.drawHdr(frame, ctx)) drew = true;
      return drew;
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameGeometryBuilt(frame);
      return this.portalRenderer.drawWarp(frame, ctx);
   }

   /** 提交 Stage 4 双输出（outColor + outEmit）B2 双轨真实世界切片 + 第一人称强视口斜切撕裂。 */
   @Override
   public void collectPasses(FxFrame frame, EngineQuality.Spec quality, List<EnginePass> out) {
      if (!TerminusShaders.dankongWorldSliceReady()) {
         return;
      }
      float ageF = this.age(frame.partialTick);
      float st = this.sheatheElapsed(frame.partialTick);
      float slideProg = TerminusDankongPattern.worldSliceProgress(st);
      float freezeW = TerminusDankongPattern.freezeWeight(st);
      float glow = TerminusDankongPattern.worldEdgeGlow(st);
      float detFlash = TerminusDankongPattern.detonateFlash(st);
      float cancelFade = this.cancelAlpha(frame.partialTick);

      // 收集最多 8 条源自真实生物切口的切屏线：
      //   1) 瞬闪期（st < 0）：严格在视野内生物身上施以有限带宽局部错位（mode=0），绝不向屏幕中心乱划假线；
      //   2) 纳刀死寂拍（0 <= st < 4.5）：视野内所有生物切口切换无限模式（mode=1, slip=0），亮起 1.5px 手术刀预报锋线；
      //   3) 纳刀齐斩（st >= 4.5）：最多 8 条源自真实生物的无限切线同时把全屏画面多面推开错位（SLIP_MAX=0.028 + 深渊星海裂隙 + 磁吸合缝）！
      List<float[]> scrCuts = new ArrayList<>(TerminusDankongPattern.MAX_SCREEN_SLICES);
      if (st < 0.0F) {
         for (int i = this.lines.size() - 1; i >= 0 && scrCuts.size() < 4; i--) {
            SlashLine line = this.lines.get(i);
            if (!line.isTargetCut || line.isSubCut) continue;
            float dt = ageF - line.bornTick;
            if (dt >= 0.0F && dt < 4.0F) {
               float[] proj = TerminusDankongPattern.projectEntityScreenCut(frame, line.start, line.end, line.anchor);
               if (proj != null) {
                  float k = 1.0F - dt / 4.0F, inf = proj[4], sgn = ((line.index & 1) == 0 ? 1.0F : -1.0F);
                  scrCuts.add(new float[]{proj[0], proj[1], proj[2], proj[3], TerminusDankongPattern.LOCAL_SLIP * k * inf * sgn, 0.0056F, 0.0F, 0.92F * k * inf});
               }
            }
         }
      } else if (st < TerminusDankongPattern.SLICE_REJOIN_END + 1.5F) {
         this.collectSheatheMultiScreenCuts(frame, st, slideProg, detFlash, scrCuts);
      }

      if (scrCuts.isEmpty() && slideProg <= 0.002F && freezeW <= 0.005F && glow <= 0.005F && detFlash <= 0.005F) {
         return;
      }
      out.add(TerminusDankongPattern.createWorldSlicePass(
         frame, this.sliceWorldAnchor, this.mainPlaneNormal, this.subPlaneNormal, this.scale,
         slideProg, freezeW, glow, detFlash, this.worldRiftLinkage ? 0.55F : (detFlash * 0.38F),
         this.resolveBlueprintMix(), this.distanceFactorToCamera(), cancelFade, (st >= 0.0F ? 1.0F : 0.65F) * cancelFade, scrCuts
      ));
   }

   private void collectSheatheMultiScreenCuts(FxFrame frame, float st, float slideProg, float detFlash, List<float[]> out) {
      boolean inFreeze = st < TerminusDankongPattern.SHEATHE_FREEZE_END;
      float slipMag = inFreeze ? 0.0F : (TerminusDankongPattern.SLIP_MAX * slideProg);
      float edgeW = inFreeze ? 0.0024F : (0.0032F + slipMag * 0.22F);
      float seamAmp = inFreeze ? (0.76F * TerminusDankongPattern.smoothstep(0.0F, 1.4F, st))
         : ((1.18F + 0.52F * detFlash) * (1.0F - TerminusDankongPattern.smoothstep(TerminusDankongPattern.SLICE_HOLD_END, TerminusDankongPattern.SLICE_REJOIN_END + 1.5F, st)));
      List<float[]> cands = new ArrayList<>(Math.min(24, this.slicedTargets.size() + 2));
      for (int i = 0; i < this.slicedTargets.size(); i++) {
         SlicedTarget t = this.slicedTargets.get(i);
         float[] p = TerminusDankongPattern.projectEntityScreenCut(frame, t.cutA, t.cutB, t.centerPos);
         if (p != null) {
            float inf = p[4], sgn = ((i & 1) == 0 ? 1.0F : -1.0F);
            cands.add(new float[]{p[0], p[1], p[2], p[3], slipMag * inf * sgn, edgeW, 1.0F, seamAmp * inf, p[5]});
         }
      }
      if (cands.size() <= 2) {
         for (int i = 0; i < this.slicedTargets.size() && cands.size() < 4; i++) {
            SlicedTarget t = this.slicedTargets.get(i);
            float[] sp = TerminusDankongPattern.projectEntityScreenCut(frame, t.subCutA, t.subCutB, t.centerPos);
            if (sp != null) {
               float inf = sp[4], sgn = ((i & 1) == 0 ? -1.0F : 1.0F);
               cands.add(new float[]{sp[0], sp[1], sp[2], sp[3], slipMag * 0.78F * inf * sgn, edgeW * 0.88F, 1.0F, seamAmp * 0.82F * inf, sp[5] * 0.85F});
            }
         }
      }
      if (cands.isEmpty() && !inFreeze) {
         Vec3 pA = this.sliceWorldAnchor.add(-this.mainSlideDir.x * 4.0, -this.mainSlideDir.y * 4.0, -this.mainSlideDir.z * 4.0);
         Vec3 pB = this.sliceWorldAnchor.add(this.mainSlideDir.x * 4.0, this.mainSlideDir.y * 4.0, this.mainSlideDir.z * 4.0);
         float[] fb = TerminusDankongPattern.projectEntityScreenCut(frame, pA, pB, this.sliceWorldAnchor);
         if (fb != null) cands.add(new float[]{fb[0], fb[1], fb[2], fb[3], slipMag, edgeW, 1.0F, seamAmp, fb[5]});
      }
      TerminusDankongPattern.selectDiverseScreenCuts(cands, out, TerminusDankongPattern.MAX_SCREEN_SLICES);
   }

   /** 纳刀齐斩瞬间向 Stage 4c GPU 2D Verlet 物理空间波场注入爆裂环形涟漪脉冲。 */
   @Override
   public void collectRippleRequests(FxFrame frame, EngineQuality.Spec quality, RippleRequest out) {
      float st = this.sheatheElapsed(frame.partialTick);
      float distAttn = this.distanceFactorToCamera();
      if (st < TerminusDankongPattern.SHEATHE_FREEZE_END || distAttn <= 0.05F) return;
      if (!this.ripplePulseEmitted) {
         this.ripplePulseEmitted = true;
         out.addImpulse(this.sliceWorldAnchor, 0.115F, 2.15F * distAttn, 0.22F);
         if (this.originChest.distanceToSqr(this.sliceWorldAnchor) > 9.0) {
            out.addImpulse(this.originChest, 0.082F, 1.48F * distAttn, 0.50F);
         }
      }
      float dt = st - TerminusDankongPattern.SHEATHE_FREEZE_END;
      if (dt >= 0.0F && dt < 14.0F) {
         float p = dt / 14.0F;
         out.addAnalyticRing(this.sliceWorldAnchor, 1.8F + 18.5F * p, 1.15F * (1.0F - p) * distAttn, p);
      }
   }

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      TerminusDankongPattern.applyOptics(
         optics, this.sheatheElapsed(frame.partialTick), this.age(frame.partialTick), this.lastStrikeTick,
         this.isLocalCaster(), this.distanceFactorToCamera(), this.cancelAlpha(frame.partialTick), this.resolveBlueprintMix()
      );
   }

   @Override
   public float shake(FxFrame frame) {
      return TerminusDankongPattern.computeShake(
         this.sheatheElapsed(frame.partialTick), this.age(frame.partialTick), this.lastStrikeTick,
         this.distanceFactorToCamera(), this.cancelAlpha(frame.partialTick)
      );
   }

   @Override
   public void onRemoved() {
      for (SlicedTarget target : this.slicedTargets) {
         if (target.entityId >= 0) TerminusEntitySliceRenderer.unmarkEntity(target.entityId);
      }
      this.slicedEntityIds.clear();
      this.preCapturedMeshes.clear();
      this.portalRenderer.destroy();
      this.geoBuilder.destroy();
      this.entitySliceRenderer.destroy();
   }

   private static float yawOf(Vector3f dir) { return (float)(Mth.atan2(-dir.x, dir.z) * (180.0 / Math.PI)); }
   private record PortalEntry(Vec3 center, Vector3f normal, Vector3f up, float halfWidth, float halfHeight, int seedIndex, boolean isOrigin, float bornTick) {}
   private record GhostEntry(Vec3 feetPos, Vec3 chestPos, float bodyYaw, EntityMeshCapture.CapturedMesh mesh, int index, float bornTick) {}
   private record SlashLine(Vec3 start, Vec3 end, float halfWidth, float bornTick, int index, boolean isTargetCut, boolean isSubCut, Vec3 anchor) {}
   private record StrikeRipple(Vec3 center, Vector3f normal, float baseRadius, float bornTick) {}
   private record StrikeBurst(Vec3 center, Vector3f normal, Vector3f tangent) {}

   private static final class DeathMark {
      final int entityId; Vec3 worldPos; final float distance, radius; float delayTicks;
      DeathMark(int entityId, Vec3 worldPos, float distance, float radius) { this.entityId = entityId; this.worldPos = worldPos; this.distance = distance; this.radius = radius; }
   }

   private record SlicedTarget(
      int entityId, Vec3 feetPos, Vec3 centerPos, Vec3 cutA, Vec3 cutB, Vec3 subCutA, Vec3 subCutB, float bodyRadius,
      MeshPlaneSlicer.SplitMesh splitMesh, @Nullable ResourceLocation skinTexture,
      Vector3f slashNormal, Vector3f slideDir, float staggerTicks, float bornTick
   ) {}
}
