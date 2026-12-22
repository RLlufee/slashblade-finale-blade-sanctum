package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.world_rift;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.WorldRiftPattern;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.causal.TerminusEntitySliceRenderer;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.pose.TerminusCameraDynamics;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.pose.TerminusFirstPersonHandDynamics;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.visual.AnnihilationFxEvents;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEffect;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEventPacket;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineManager;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePass;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.FxMath;
import QWQ.QingYi.annihilationbladeex.render_engine.RippleRequest;
import QWQ.QingYi.annihilationbladeex.render_engine.TemporalRequest;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.DimensionAcousticDirector;
import QWQ.QingYi.annihilationbladeex.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.MeshPlaneSlicer;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.RibbonParticles;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 SE 2「裂界·因果伤痕（神威）」破界重铸主控制器（{@code FxTypes.TERMINUS_WORLD_RIFT = 30}）。
 * <p>
 * 全面落实冷靛深渊压底 × 空间冰青/裂界品红双锋切伦科夫撕裂边风格（0% 暖金，虚无权域内自动切纯黑瓷白 CAD），
 * 完整支持双模式协同演进：
 * <ul>
 *   <li><b>独立单链模式（断空关闭时）</b>：命中即静默原版实体，实时在真 3D 空间将真实皮肤网格沿对数螺旋拧成麻花、
 *       在体表撕开 Voronoi 玻璃张力裂纹，同步触发 真 3D 非欧奇点与 360° 实景扭曲及地面截交灼环；
 *       抵达 {@code SNAP_TICK=14t} 爆裂为 3D Voronoi 空间碎块被共享 D24 漆黑视界真实吞没，并射出双股折跃裂弧猎杀下一目标；</li>
 *   <li><b>断空两幕式联动模式（断空齐斩合缝后间隔 11t 爆发）</b>：通过 {@link TerminusDankongRiftBridge} 无损认领断空刚劈开的
 *       {@link MeshPlaneSlicer.SplitMesh} 两半残骸与战场冰青斩痕，奇点在两半深渊断缝中绽放将两截残骸反向拧成双股螺旋并碎解吞噬，
 *       同时把冰青斩痕升级为多奇点共鸣引力导轨与潮汐桥。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusWorldRiftFx extends EngineEffect {
   public enum DebugMode { SINGLE, CHAIN, LINKAGE, BLUEPRINT, HANDOFF }

   private static final int MAX_CAPTURED_MESHES = 36;
   private static final int LIGHTWEIGHT_MESH_THRESHOLD = 20;
   private static final double EFFECT_RANGE = 52.0;

   private final float radius;
   private final float scale;
   private final int casterId;
   private final RandomSource random;
   private final boolean debugForceBlueprint;

   // 专属 GPU 批处理子系统（析构时 100% 释放 VBO）
   private final TerminusWorldRiftMeshBuilder meshBuilder = new TerminusWorldRiftMeshBuilder();
   private final TerminusTwistedEntityRenderer entityRenderer = new TerminusTwistedEntityRenderer();
   private final TerminusWorldRiftRendererHelper sceneHelper = new TerminusWorldRiftRendererHelper();

   private final Map<Integer, TerminusWorldRiftNode> nodesById = new LinkedHashMap<>(32);
   private final List<TerminusWorldRiftNode> nodes = new ArrayList<>(32);
   private final List<HopBridge> hops = new ArrayList<>(12);
   private final List<TerminusDankongRiftBridge.CutRail> inheritedRails = new ArrayList<>(16);

   // 每帧复用的临时排序与采样缓冲（零 GC）
   private final List<TerminusWorldRiftRendererHelper.VortexSample> frameVortices = new ArrayList<>(16);
   private final List<TerminusWorldRiftRendererHelper.BridgeSample> frameBridges = new ArrayList<>(12);

   private Vec3 focusPoint;
   private boolean linkageMode;
   private boolean unleashed;
   private int capturedMeshCount;
   private int lastImpactSnapTick = -100;
   private int lastBuiltFrameSeq = -1;
   private boolean geometryBuiltThisFrame;

   // 调试沙盒自演剧本状态
   private boolean debugShowcase;
   private DebugMode debugMode = DebugMode.SINGLE;
   private final List<Vec3> debugWaypoints = new ArrayList<>(6);
   private int debugChainStep;

   public TerminusWorldRiftFx(ClientLevel level, EngineEventPacket packet) {
      super(WorldRiftPattern.NODE_LIFETIME + 16);
      this.focusPoint = packet.origin();
      this.radius = Math.max(2.0F, packet.radius());
      this.scale = Mth.clamp(packet.scale(), 0.45F, 2.8F);
      this.casterId = packet.casterId();
      this.random = RandomSource.create(packet.seed() ^ 0x51A7F3C9L);
      this.debugForceBlueprint = false;
      this.applyPacket(level, packet, true);
   }

   /** 专供 {@code /terminus debug test world_rift [single|chain|linkage|blueprint|handoff]} 构造全能自演剧本。 */
   private TerminusWorldRiftFx(ClientLevel level, LocalPlayer player, DebugMode mode) {
      super(96);
      this.scale = 1.08F;
      this.radius = 12.0F;
      this.casterId = player.getId();
      this.random = RandomSource.create(level.getGameTime() ^ 0x71F0A3C5L);
      this.debugForceBlueprint = (mode == DebugMode.BLUEPRINT);
      this.debugShowcase = true;
      this.debugMode = mode;

      Vec3 look = player.getLookAngle();
      Vec3 horiz = new Vec3(look.x, 0.0, look.z);
      horiz = horiz.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : horiz.normalize();
      Vec3 right = new Vec3(-horiz.z, 0.0, horiz.x);
      Vec3 frontCenter = player.position().add(horiz.scale(6.2)).add(0.0, 1.15, 0.0);
      this.focusPoint = frontCenter;

      List<LivingEntity> nearby = level.getEntitiesOfClass(
         LivingEntity.class, new AABB(frontCenter, frontCenter).inflate(14.0),
         e -> e.isAlive() && e.getId() != player.getId()
      );

      if (mode == DebugMode.LINKAGE) {
         this.linkageMode = true;
         this.unleashed = true;
         int count = 4;
         Vec3[] centers = new Vec3[count];
         for (int i = 0; i < count; i++) {
            LivingEntity mob = i < nearby.size() ? nearby.get(i) : null;
            Vec3 c = mob != null
               ? WorldRiftPattern.vortexCenter(mob)
               : player.position().add(horiz.scale(5.5 + (i / 2) * 3.4)).add(right.scale(((i & 1) == 0 ? -2.4 : 2.4))).add(0.0, 1.15, 0.0);
            centers[i] = c;
            float w = mob != null ? Math.max(0.55F, mob.getBbWidth()) : 0.85F;
            float h = mob != null ? Math.max(0.95F, mob.getBbHeight()) : 1.95F;
            Vec3 feet = mob != null ? mob.position() : c.add(0.0, -h * 0.56, 0.0);
            EntityMeshCapture.CapturedMesh raw = EntityMeshCapture.captureOrProxy(mob, w, h, this.random.nextLong(), false);
            Vector3f sNorm = new Vector3f(((i & 1) == 0 ? 0.34F : -0.34F), 0.88F, 0.32F).normalize();
            Vector3f sDir = new Vector3f(sNorm).cross((float)horiz.x, 0.0F, (float)horiz.z);
            if (sDir.lengthSquared() < 1.0E-4F) sDir.set(1.0F, 0.0F, 0.0F); else sDir.normalize();
            MeshPlaneSlicer.SplitMesh split = MeshPlaneSlicer.sliceThroughCentroid(raw, sNorm.x, sNorm.y, sNorm.z);

            TerminusWorldRiftNode node = TerminusWorldRiftNode.create(
               mob != null ? mob.getId() : (-10 - i), feet, c, w, h, horiz, true, i, i * 2, i * 2 + WorldRiftPattern.LINKAGE_SNAP_OFFSET,
               raw, split, raw.textureLocation, sNorm, sDir, 0.92F, this.random
            );
            node.snapped = true;
            this.registerNode(node);
            if (i > 0) {
               this.inheritedRails.add(new TerminusDankongRiftBridge.CutRail(centers[i - 1], c, centers[i - 1].lerp(c, 0.5), System.nanoTime()));
            }
         }
         this.inheritedRails.add(new TerminusDankongRiftBridge.CutRail(centers[0], centers[count - 1], frontCenter, System.nanoTime()));
         this.ensureLifeFor(WorldRiftPattern.LINKAGE_NODE_LIFETIME + 12);
      } else if (mode == DebugMode.CHAIN) {
         this.linkageMode = false;
         this.unleashed = true;
         for (int i = 0; i < 3; i++) {
            Vec3 wp = i < nearby.size()
               ? WorldRiftPattern.vortexCenter(nearby.get(i))
               : player.position().add(horiz.scale(5.2 + i * 2.8)).add(right.scale((i - 1) * 2.6)).add(0.0, 1.15, 0.0);
            this.debugWaypoints.add(wp);
         }
         LivingEntity firstMob = nearby.isEmpty() ? null : nearby.get(0);
         TerminusWorldRiftNode n0 = this.createLiveNode(level, firstMob != null ? firstMob.getId() : -1, this.debugWaypoints.get(0), horiz, false, 0, 0, WorldRiftPattern.SNAP_TICK);
         this.registerNode(n0);
         this.debugChainStep = 1;
         this.ensureLifeFor(WorldRiftPattern.HOP_TICK * 3 + WorldRiftPattern.NODE_LIFETIME + 8);
      } else {
         this.linkageMode = false;
         this.unleashed = true;
         LivingEntity mob = nearby.isEmpty() ? null : nearby.get(0);
         Vec3 c = mob != null ? WorldRiftPattern.vortexCenter(mob) : frontCenter;
         TerminusWorldRiftNode node = this.createLiveNode(level, mob != null ? mob.getId() : -1, c, horiz, false, 0, 0, WorldRiftPattern.SNAP_TICK);
         node.causalityHandoff = (mode == DebugMode.HANDOFF);
         this.registerNode(node);
         this.ensureLifeFor(WorldRiftPattern.NODE_LIFETIME + 6);
      }
   }

   public static TerminusWorldRiftFx createDebugShowcase(ClientLevel level, LocalPlayer player, DebugMode mode) {
      return new TerminusWorldRiftFx(level, player, mode);
   }

   @Override
   protected void onSustainedStart(int duration) {
      this.lifetime = Math.max(this.lifetime, duration + WorldRiftPattern.NODE_LIFETIME);
   }

   @Override
   public void onSustainedUpdate(ClientLevel level, EngineEventPacket event) {
      this.applyPacket(level, event, false);
   }

   @Override
   public void onSustainedStop() {
      if (this.linkageMode && !this.unleashed) {
         // 断空异常中止且尚未引爆神威第二幕，静默销毁不残留
         this.lifetime = Math.min(this.lifetime, this.age + 1);
         return;
      }
      int maxEnd = this.age + 2;
      for (TerminusWorldRiftNode node : this.nodes) {
         if (node.startAge >= 0) {
            maxEnd = Math.max(maxEnd, node.endAge());
         }
      }
      for (HopBridge hop : this.hops) {
         maxEnd = Math.max(maxEnd, hop.startAge + hop.duration + 2);
      }
      this.lifetime = Math.max(this.age + 1, maxEnd);
   }

   private void applyPacket(ClientLevel level, EngineEventPacket packet, boolean initial) {
      int kind = AnnihilationFxEvents.worldRiftKind(packet.intParam());
      int hopIndex = AnnihilationFxEvents.worldRiftHop(packet.intParam());
      boolean causalityHandoff = AnnihilationFxEvents.worldRiftCausalityHandoff(packet.intParam());
      int[] ids = packet.entityIds();
      int[] ticks = packet.targetTicks();

      switch (kind) {
         case AnnihilationFxEvents.RIFT_SINGLE_START -> {
            this.linkageMode = false;
            this.unleashed = true;
            this.focusPoint = packet.origin();
            int entityId = ids.length > 0 ? ids[0] : -1;
            int snapOffset = ticks.length > 0 && ticks[0] > 0 ? ticks[0] : WorldRiftPattern.SNAP_TICK;
            TerminusWorldRiftNode node = this.createLiveNode(level, entityId, packet.origin(), Vec3.ZERO, false, hopIndex, this.age, this.age + snapOffset);
            node.causalityHandoff = causalityHandoff;
            this.registerNode(node);
            this.ensureLifeFor(node.endAge());
         }
         case AnnihilationFxEvents.RIFT_SINGLE_SNAP -> {
            this.linkageMode = false;
            this.unleashed = true;
            this.focusPoint = packet.origin();
            int entityId = ids.length > 0 ? ids[0] : -1;
            TerminusWorldRiftNode node = entityId >= 0 ? this.nodesById.get(entityId) : (this.nodes.isEmpty() ? null : this.nodes.get(this.nodes.size() - 1));
            if (node == null && initial) {
               node = this.createLiveNode(level, entityId, packet.origin(), Vec3.ZERO, false, hopIndex, Math.max(0, this.age - WorldRiftPattern.SNAP_TICK), this.age);
               this.registerNode(node);
            }
            if (node != null) {
               node.causalityHandoff |= causalityHandoff;
               this.refreshEntityPose(level, node, true);
               node.center = packet.origin();
               node.foot = packet.origin().subtract(0.0, node.height * 0.56, 0.0);
               if (!node.snapped) {
                  node.snapped = true;
                  node.snapAge = node.snapAge >= 0 ? Math.min(node.snapAge, this.age) : this.age;
                  this.onNodeSnapTrigger(node);
               }
               this.ensureLifeFor(node.endAge());
            }
         }
         case AnnihilationFxEvents.RIFT_SINGLE_HOP -> {
            this.linkageMode = false;
            this.unleashed = true;
            this.focusPoint = packet.origin();
            Vec3 from = packet.direction().lengthSqr() > 1.0E-4 ? packet.direction() : this.focusPoint;
            int entityId = ids.length > 0 ? ids[0] : -1;
            int snapOffset = ticks.length > 0 && ticks[0] > 0 ? ticks[0] : WorldRiftPattern.SNAP_TICK;
            Vec3 hopDir = packet.origin().subtract(from);
            TerminusWorldRiftNode node = this.createLiveNode(level, entityId, packet.origin(), hopDir, false, hopIndex, this.age, this.age + snapOffset);
            node.causalityHandoff = causalityHandoff;
            this.registerNode(node);
            if (from.distanceToSqr(packet.origin()) > 0.25) {
               HopBridge bridge = new HopBridge(from, packet.origin(), this.age, 10, this.random.nextLong());
               this.hops.add(bridge);
               this.ensureLifeFor(bridge.startAge + bridge.duration + 2);
            }
            this.ensureLifeFor(node.endAge());
         }
         case AnnihilationFxEvents.RIFT_LINK_PREPARE -> {
            this.linkageMode = true;
            this.focusPoint = packet.origin();
            this.extendLife(140);
            if (ids.length > 0) {
               int entityId = ids[0];
               if (!this.nodesById.containsKey(entityId)) {
                  TerminusWorldRiftNode node = this.createLiveNode(level, entityId, packet.origin(), packet.direction(), true, hopIndex, -1, -1);
                  this.registerNode(node);
               }
            }
         }
         case AnnihilationFxEvents.RIFT_LINK_UNLEASH -> {
            this.linkageMode = true;
            this.unleashed = true;
            this.focusPoint = packet.origin();
            // 拉取断空第一幕遗留的冰青斩痕作为第二幕多奇点引力导轨（受跨 SE 联动共振开关控制）
            this.inheritedRails.clear();
            if (TerminusConfigSnapshot.current().comboResonanceEnabled()) {
               TerminusDankongRiftBridge.collectNearbyCutRails(this.focusPoint, Math.max(24.0, this.radius + 16.0), this.inheritedRails);
            }

            int maxEnd = this.age + WorldRiftPattern.LINKAGE_NODE_LIFETIME + 4;
            for (int i = 0; i < ids.length; i++) {
               int id = ids[i];
               int stagger = i < ticks.length ? Mth.clamp(ticks[i], 0, WorldRiftPattern.LINKAGE_STAGGER_MAX) : 0;
               // 优先从无损移交总线认领断空刚劈好的双半 SplitMesh（零双尸体重叠！）
               TerminusDankongRiftBridge.HandoffCorpse handoff = TerminusDankongRiftBridge.claimCorpse(id);
               TerminusWorldRiftNode node = this.nodesById.get(id);
               if (handoff != null) {
                  if (node == null) {
                     node = TerminusWorldRiftNode.create(
                        id, handoff.feetPos(), handoff.centerPos(), Math.max(0.55F, handoff.bodyRadius()), Math.max(1.2F, handoff.bodyRadius() * 2.0F),
                        packet.direction(), true, i, this.age + stagger, this.age + stagger + WorldRiftPattern.LINKAGE_SNAP_OFFSET,
                        null, handoff.splitMesh(), handoff.skinTexture(), handoff.slashNormal(), handoff.slideDir(), handoff.splitProgress(), this.random
                     );
                     this.registerNode(node);
                  } else {
                     node.attachDankongSplit(handoff);
                     node.startAge = this.age + stagger;
                     node.snapAge = node.startAge + WorldRiftPattern.LINKAGE_SNAP_OFFSET;
                  }
               } else {
                  TerminusDankongRiftBridge.markClaimed(id);
                  if (node == null) {
                     Entity fallback = level.getEntity(id);
                     if (fallback != null) {
                        node = this.createLiveNode(level, id, WorldRiftPattern.vortexCenter(fallback), packet.direction(), true, i, -1, -1);
                        this.registerNode(node);
                     }
                  }
                  if (node != null && node.startAge < 0) {
                     node.startAge = this.age + stagger;
                     node.snapAge = node.startAge + WorldRiftPattern.LINKAGE_SNAP_OFFSET;
                  }
               }
               if (node != null) {
                  node.snapped = true;
                  node.causalityHandoff |= causalityHandoff;
                  maxEnd = Math.max(maxEnd, node.endAge());
               }
            }
            for (TerminusWorldRiftNode node : this.nodes) {
               if (node.startAge < 0) {
                  TerminusDankongRiftBridge.HandoffCorpse handoff = TerminusDankongRiftBridge.claimCorpse(node.entityId);
                  if (handoff != null) {
                     node.attachDankongSplit(handoff);
                  } else {
                     TerminusDankongRiftBridge.markClaimed(node.entityId);
                  }
                  node.startAge = this.age;
                  node.snapAge = this.age + WorldRiftPattern.LINKAGE_SNAP_OFFSET;
                  node.snapped = true;
                  node.causalityHandoff |= causalityHandoff;
                  maxEnd = Math.max(maxEnd, node.endAge());
               }
            }
            if (!this.nodes.isEmpty()) {
               DimensionAcousticDirector.triggerWorldRiftTwist(this.focusPoint, this.distanceFactorToCamera(this.focusPoint), 0.72F, true);
            }
            this.ensureLifeFor(maxEnd);
         }
         default -> {
         }
      }
   }

   private void registerNode(TerminusWorldRiftNode node) {
      this.nodes.add(node);
      if (node.entityId >= 0) {
         this.nodesById.put(node.entityId, node);
      }
   }

   private TerminusWorldRiftNode createLiveNode(
      ClientLevel level, int entityId, Vec3 fallbackCenter, Vec3 hintDir,
      boolean linkage, int index, int startAge, int snapAge
   ) {
      Entity entity = entityId >= 0 ? level.getEntity(entityId) : null;
      float width = 0.85F;
      float height = 1.85F;
      Vec3 center = fallbackCenter;
      Vec3 foot = fallbackCenter.subtract(0.0, height * 0.56, 0.0);
      EntityMeshCapture.CapturedMesh captured = null;
      if (entity != null) {
         width = Math.max(0.50F, entity.getBbWidth());
         height = Math.max(0.80F, entity.getBbHeight());
         foot = entity.position();
         center = WorldRiftPattern.vortexCenter(foot, height);
         if (entity instanceof LivingEntity living && this.capturedMeshCount < MAX_CAPTURED_MESHES) {
            boolean lightweight = this.capturedMeshCount >= LIGHTWEIGHT_MESH_THRESHOLD;
            captured = EntityMeshCapture.captureOrProxy(living, width, height, this.random.nextLong(), lightweight);
            this.capturedMeshCount++;
         }
      } else if (this.debugShowcase) {
         captured = EntityMeshCapture.captureOrProxy(null, width, height, this.random.nextLong(), false);
      }
      return TerminusWorldRiftNode.create(entityId, foot, center, width, height, hintDir, linkage, index, startAge, snapAge,
         captured, null, captured != null ? captured.textureLocation : null, null, null, 0.0F, this.random);
   }

   private void ensureLifeFor(int targetAge) {
      this.lifetime = Math.max(this.lifetime, targetAge + 3);
   }

   private void onNodeSnapTrigger(TerminusWorldRiftNode node) {
      if (node.snapFeedbackFired) {
         return;
      }
      node.snapFeedbackFired = true;
      this.lastImpactSnapTick = this.age;
      float distAttn = this.distanceFactorToCamera(node.center);
      DimensionAcousticDirector.triggerWorldRiftSnap(node.center, distAttn, node.linkageMode);
      TerminusWorldRiftRendererHelper.triggerSnapShake(distAttn, node.linkageMode);
      if (this.isLocalCaster() && distAttn > 0.15F) {
         TerminusCameraDynamics.INSTANCE.kickWorldRiftSnap(node.spinSign, node.linkageMode ? 0.92F : 0.72F);
         TerminusFirstPersonHandDynamics.INSTANCE.kickWorldRiftSnap(node.spinSign, node.linkageMode ? 0.95F : 0.75F);
      }
   }

   @Override public Vec3 focus() { return this.focusPoint; }
   @Override public double cullDistance() { return Math.max(192.0, this.radius + 148.0); }
   @Override public boolean hasCustomGeometry() { return TerminusShaders.worldRiftReady(); }

   /**
    * 明确不发起 42m 低清 WorldCapture 请求：
    * SE 2 裂界采用全连续实时屏幕引力透镜 + 喉部极夜星渊暗腔过渡，100% 根绝低清区块狗牙锯齿与白昼蓝灰半圆贴片，
    * 同时将 GL_TEXTURE15 槽位用于只读绑定 Stage 2a 本体前景遮罩（BodyMaskTex）。
    */
   @Nullable
   @Override
   public WorldCapture.Request worldCaptureRequest(FxFrame frame, EngineQuality.Spec quality) {
      return null;
   }

   @Override
   public void tick(ClientLevel level) {
      // 调试自演模式推进单链与拧断节拍
      if (this.debugShowcase) {
         this.tickDebugShowcase(level);
      }

      float maxTension = 0.0F;
      Vec3 strongestPos = this.focusPoint;
      boolean anySnapThisTick = false;
      boolean anySealShakeThisTick = false;

      for (int i = 0; i < this.nodes.size(); i++) {
         TerminusWorldRiftNode node = this.nodes.get(i);
         if (node.startAge < 0) {
            continue;
         }
         int local = this.age - node.startAge;
         if (local < 0 || this.age > node.endAge()) {
            continue;
         }

         if (!node.linkageMode && !node.snapped && local <= WorldRiftPattern.SNAP_TICK) {
            // 每 3 tick 轻量更新一次活体位置/姿态，保证扭曲紧贴生物本体且不掉帧
            boolean recapture = (local % 3 == 0) || (local == WorldRiftPattern.SNAP_TICK - 1);
            this.refreshEntityPose(level, node, recapture);
            float t = WorldRiftPattern.liveTwistProgress(local);
            if (t > maxTension) {
               maxTension = t;
               strongestPos = node.center;
            }
         }

         if (local == 0 && !node.openCueFired) {
            node.openCueFired = true;
            if (!node.linkageMode) {
               DimensionAcousticDirector.triggerWorldRiftTwist(node.center, this.distanceFactorToCamera(node.center), 0.25F, true);
            }
         }

         if (node.linkageMode && this.age == node.snapAge && !node.snapFeedbackFired && !anySnapThisTick) {
            anySnapThisTick = true;
            this.onNodeSnapTrigger(node);
         }

         int sealTick = node.linkageMode ? WorldRiftPattern.LINKAGE_SUCK_END : WorldRiftPattern.SEAL_START_TICK;
         if (local == sealTick && !node.implodeCueFired) {
            node.implodeCueFired = true;
            float sealDistAttn = this.distanceFactorToCamera(node.center);
            DimensionAcousticDirector.triggerWorldRiftImplode(node.center, sealDistAttn, node.linkageMode);
            if (!node.causalityHandoff && !anySealShakeThisTick) {
               anySealShakeThisTick = true;
               TerminusWorldRiftRendererHelper.triggerSealShake(sealDistAttn, node.linkageMode);
            }
         }
      }

      if (maxTension > 0.05F) {
         DimensionAcousticDirector.triggerWorldRiftTwist(strongestPos, this.distanceFactorToCamera(strongestPos), maxTension, false);
      }
   }

   private void tickDebugShowcase(ClientLevel level) {
      for (int i = 0; i < this.nodes.size(); i++) {
         TerminusWorldRiftNode n = this.nodes.get(i);
         if (!n.linkageMode && !n.snapped && this.age >= n.snapAge) {
            n.snapped = true;
            this.onNodeSnapTrigger(n);
         }
      }
      if (this.debugMode == DebugMode.CHAIN && this.debugChainStep < this.debugWaypoints.size()) {
         TerminusWorldRiftNode last = this.nodes.get(this.nodes.size() - 1);
         if (this.age >= last.startAge + WorldRiftPattern.HOP_TICK) {
            Vec3 from = last.center;
            Vec3 to = this.debugWaypoints.get(this.debugChainStep);
            TerminusWorldRiftNode next = this.createLiveNode(level, -100 - this.debugChainStep, to, to.subtract(from), false, this.debugChainStep, this.age, this.age + WorldRiftPattern.SNAP_TICK);
            this.registerNode(next);
            this.hops.add(new HopBridge(from, to, this.age, 10, this.random.nextLong()));
            this.debugChainStep++;
            this.focusPoint = to;
         }
      }
   }

   private void refreshEntityPose(ClientLevel level, TerminusWorldRiftNode node, boolean recaptureMesh) {
      if (node.entityId < 0) {
         return;
      }
      Entity entity = level.getEntity(node.entityId);
      if (entity == null || !entity.isAlive()) {
         return;
      }
      node.foot = entity.position();
      node.width = Math.max(0.50F, entity.getBbWidth());
      node.height = Math.max(0.80F, entity.getBbHeight());
      node.center = WorldRiftPattern.vortexCenter(node.foot, node.height);
      if (recaptureMesh && entity instanceof LivingEntity living && (node.capturedMesh != null || this.capturedMeshCount < MAX_CAPTURED_MESHES)) {
         boolean lightweight = this.capturedMeshCount >= LIGHTWEIGHT_MESH_THRESHOLD;
         EntityMeshCapture.CapturedMesh fresh = EntityMeshCapture.captureOrProxy(living, node.width, node.height, this.random.nextLong(), lightweight);
         if (node.capturedMesh == null) {
            this.capturedMeshCount++;
         }
         node.capturedMesh = fresh;
      }
   }

   /** 每客户端 tick 发射 TBO 五形态空间螺旋粒子（VELOCITY_STREAK 吸入流束 + DIAMOND_CRYSTAL 碎晶）。 */
   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      boolean bp = this.resolveBlueprintMix() > 0.5F;
      int colCyan = bp ? 0xF5FAFF : 0x32E6FF;
      int colIndigo = bp ? 0xB8CBE8 : 0x5C2EE8;
      int colMag = bp ? 0xF5FAFF : 0xE83CD8;
      int colSilver = bp ? 0xF5FAFF : 0xC8E2FF;

      int emittedNodes = 0;
      for (int i = 0; i < this.nodes.size() && emittedNodes < 10; i++) {
         TerminusWorldRiftNode n = this.nodes.get(i);
         if (n.isVisibleAt(this.age)) {
            emittedNodes++;
            n.emitParticlesForTick(particles, this.random, this.age, this.scale, colCyan, colIndigo, colMag, colSilver);
         }
      }
   }

   /** Stage 4.5：向 GPU 实例化 3D 丝带池提交单链跃迁电弧与断空×神威多奇点共鸣引流丝带。 */
   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      float ageF = this.age(frame.partialTick);
      float cancelFade = this.cancelAlpha(frame.partialTick);
      boolean bp = this.resolveBlueprintMix() > 0.5F;
      int colCyan = bp ? 0xF5FAFF : 0x32E6FF;
      int colMag = bp ? 0xB8CBE8 : 0xE83CD8;

      for (int i = 0; i < this.hops.size(); i++) {
         HopBridge hop = this.hops.get(i);
         float t = (ageF - hop.startAge) / hop.duration;
         if (t < 0.0F || t > 1.0F) {
            continue;
         }
         float alpha = (1.0F - t * t) * cancelFade;
         Vec3 mid = WorldRiftPattern.hopArcPoint(hop.from, hop.to, 0.5, hop.seed);
         Vec3 offset = mid.subtract(hop.from.lerp(hop.to, 0.5));
         ribbons.addCurvedRibbon(frame, hop.from, hop.to, offset, 12, 0.020F * this.scale,
            colCyan, 2.2F, alpha * 0.85F, RibbonParticles.Style.CELESTIAL_SIPHON, (hop.seed & 0xFF) / 255.0F);
         ribbons.addCurvedRibbon(frame, hop.from, hop.to, offset.scale(0.68), 12, 0.012F * this.scale,
            colMag, 2.0F, alpha * 0.45F, RibbonParticles.Style.LIGHTNING_FILAMENT, ((hop.seed >>> 8) & 0xFF) / 255.0F);
      }

      if (this.linkageMode && !this.frameBridges.isEmpty()) {
         for (int i = 0; i < this.frameBridges.size(); i++) {
            TerminusWorldRiftRendererHelper.BridgeSample b = this.frameBridges.get(i);
            ribbons.addCurvedRibbon(frame, b.start(), b.end(), new Vec3(0.0, 0.45 * this.scale, 0.0), 10,
               0.028F * this.scale, (i & 1) == 0 ? colCyan : colMag, 2.6F, b.strength() * cancelFade * 0.85F,
               RibbonParticles.Style.CELESTIAL_SIPHON, b.phase());
         }
      }
   }

   @Override
   public void tickFallback(ClientLevel level) {
      for (int i = 0; i < this.nodes.size(); i++) {
         TerminusWorldRiftNode n = this.nodes.get(i);
         if (!n.isVisibleAt(this.age)) {
            continue;
         }
         if ((this.age - n.startAge) % 2 == 0) {
            double r = 1.4 * this.scale;
            for (int k = 0; k < 4; k++) {
               double ang = this.age * 0.7 + k * Math.PI * 0.5;
               double px = n.center.x + Math.cos(ang) * r;
               double pz = n.center.z + Math.sin(ang) * r;
               level.addParticle(ParticleTypes.PORTAL, px, n.center.y, pz, (n.center.x - px) * 0.25, 0.0, (n.center.z - pz) * 0.25);
            }
         }
      }
   }

   private void ensureFrameGeometryBuilt(FxFrame frame) {
      int frameSeq = EngineManager.renderFrameSeq();
      if (this.lastBuiltFrameSeq == frameSeq && this.geometryBuiltThisFrame) {
         return;
      }
      this.lastBuiltFrameSeq = frameSeq;
      this.geometryBuiltThisFrame = true;

      float ageF = this.age(frame.partialTick);
      float cancelFade = this.cancelAlpha(frame.partialTick);
      float bp = this.resolveBlueprintMix();

      this.meshBuilder.beginFrame();
      this.entityRenderer.beginFrame();
      this.frameVortices.clear();
      this.frameBridges.clear();

      for (int i = 0; i < this.nodes.size(); i++) {
         TerminusWorldRiftNode n = this.nodes.get(i);
         if (!n.isVisibleAt(ageF)) {
            continue;
         }
         float local = ageF - n.startAge;
         float open = n.openFactor(ageF);
         float env = n.vortexEnvelope(ageF) * cancelFade;
         if (env <= 0.005F) {
            continue;
         }

         float sinceSnap = n.sinceSnap(ageF);
         float suckDur = n.suckDuration();
         float twistTension = n.linkageMode ? Mth.clamp(local / Math.max(1.0F, WorldRiftPattern.LINKAGE_SNAP_OFFSET), 0.0F, 1.0F)
            : WorldRiftPattern.liveTwistProgress(local);
         float preSnapTension = sinceSnap < 0.0F ? WorldRiftPattern.preSnapTension(local, n.linkageMode) : 0.0F;
         float shatterProg = sinceSnap >= 0.0F ? Mth.clamp(sinceSnap / Math.max(1.0F, suckDur), 0.0F, 1.0F) : 0.0F;
         float implodeProg = sinceSnap >= 0.0F ? WorldRiftPattern.implodeProgress(sinceSnap, suckDur) : 0.0F;
         float explodeEnv = sinceSnap >= 0.0F ? WorldRiftPattern.voronoiExplodeEnvelope(sinceSnap, suckDur) : 0.0F;
         float snapPulse = (sinceSnap >= 0.0F && sinceSnap < 5.2F) ? (1.0F - sinceSnap / 5.2F) * (1.0F - sinceSnap / 5.2F) : 0.0F;
         float rebound = WorldRiftPattern.sealReboundPulse(local, n.linkageMode, n.causalityHandoff);
         float handoffStretch = (n.causalityHandoff && sinceSnap > suckDur * 0.65F)
            ? Mth.clamp((sinceSnap - suckDur * 0.65F) / Math.max(2.0F, suckDur * 0.45F), 0.0F, 1.0F)
            : 0.0F;

         float holeR = n.blackHoleRadius(ageF, this.scale);
         float outerR = n.effectRadius(this.scale) * (0.45F + 0.55F * open);
         float magMix = Mth.clamp(0.18F + 0.28F * preSnapTension + 0.36F * snapPulse + (n.linkageMode ? 0.12F : 0.0F), 0.0F, 0.85F);
         float nf = nearCameraFade(frame, n.center, 0.72F, 1.65F);

         // 1. 隐边纯黑事件视界 D24 硬件吞噬核（严格收在 Binet 阴影半径 0.72x 内：物理吞没残骸且绝不涂黑前盘！）
         if (holeR > 0.025F && nf > 0.01F) {
            this.meshBuilder.addEventHorizonSphere(
               frame, n.center, n.axisN, n.axisU, n.axisV, holeR * 0.72F,
               frame.time, n.spinSign, snapPulse, handoffStretch, magMix, bp, env * nf, n.seedByte
            );
         }

         // 2. 2 条极纤薄深渊水墨卷吸丝带（蓄压期低调轻抱活体腰腹，不与主角抢戏）
         float spinPhase = n.spinSign * (local * 0.44F + (sinceSnap > 0.0F ? sinceSnap * 0.72F : 0.0F));
         this.meshBuilder.addSpiralArms(
            frame, n.center, n.axisN, n.axisU, n.axisV,
            outerR * (0.58F - 0.30F * implodeProg), Math.max(0.06F, holeR * 0.92F),
            spinPhase, n.spinSign, open, implodeProg, snapPulse, magMix, bp, env * (0.18F + 0.62F * nf), n.seedByte
         );

         // 3. 8 枚极锐黑曜空间碎镜：蓄压期 0 杂物完全隐藏，仅在临界裂界斩断（sinceSnap >= 0）瞬间迸出并加速旋入纯黑视界！
         if (sinceSnap >= 0.0F) {
            float shardIn = FxMath.easeOutCubic(FxMath.window(sinceSnap, 0.0F, 1.6F));
            float shardOut = 1.0F - FxMath.window(sinceSnap, suckDur * 0.48F, suckDur + 1.5F);
            float shardEnv = shardIn * shardOut;
            if (shardEnv > 0.01F) {
               float baseOrbitR = Math.max(n.width * 1.15F, 1.02F) * this.scale;
               float shrink = Mth.lerp(implodeProg, 1.08F, 0.22F);
               float rA = baseOrbitR * shrink;
               float rB = baseOrbitR * shrink * 0.66F;
               this.meshBuilder.addShearRings(
                  frame, n.center, n.axisN, n.axisU, n.axisV, rA, rB,
                  local * 0.38F * n.spinSign + shatterProg * 3.0F * n.spinSign, snapPulse, magMix, bp, shardEnv * env * nf, n.seedByte
               );
            }
         }

         // 4. 临界裂界斩断「线破圆」空间断口完全交由 Stage 4 像素级锐利纺锤断缝独占呈现（绝不叠加视角错位的 3D 交叉重影线！）

         // 5. 活体真 3D 螺旋扭曲 & Voronoi 晶胞碎解吞噬实体（每帧静默原版防重影！）
         boolean entityAliveInVortex = sinceSnap < suckDur;
         if (entityAliveInVortex) {
            if (n.entityId >= 0) {
               TerminusEntitySliceRenderer.markEntitySuppressed(n.entityId, frameSeq);
            }
            float entAlpha = (1.0F - FxMath.window(sinceSnap, suckDur * 0.76F, suckDur)) * cancelFade * nf;
            if (n.splitMesh != null && n.slashNormal != null && n.slideDir != null) {
               this.entityRenderer.addDankongSplitCorpse(
                  frame, n.splitMesh, n.splitSkin, n.foot, n.center,
                  n.slashNormal, n.slideDir, n.initialSplitProg, n.axisN, n.spinSign,
                  twistTension, shatterProg, explodeEnv, implodeProg, bp, entAlpha
               );
            } else if (n.capturedMesh != null) {
               this.entityRenderer.addTwistedMesh(
                  frame, n.capturedMesh, n.foot, n.center,
                  n.axisN, n.axisU, n.axisV, n.spinSign,
                  twistTension, shatterProg, explodeEnv, implodeProg, bp, entAlpha
               );
            }
         }

         // 6. 登记 Stage 4 真·Binet RK4 弦月日蚀 × 线破圆空间裂界采样描述符
         float twistRad = n.spinSign * (1.75F * twistTension + 3.20F * shatterProg + 1.05F * snapPulse);
         float suckStrength = Mth.clamp(0.42F * open + 0.54F * twistTension + 0.34F * shatterProg, 0.0F, 1.20F);
         this.frameVortices.add(new TerminusWorldRiftRendererHelper.VortexSample(
            n.center, (float)n.center.distanceToSqr(frame.camera),
            outerR * 1.22F, n.axisN, twistRad, suckStrength, holeR,
            env, snapPulse, n.spinSign, preSnapTension, rebound, handoffStretch
         ));
      }

      // 7. 单链空间跃迁折跃弧
      for (int i = 0; i < this.hops.size(); i++) {
         HopBridge hop = this.hops.get(i);
         float t = (ageF - hop.startAge) / hop.duration;
         if (t >= 0.0F && t <= 1.0F) {
            float drawProg = Mth.clamp(t / 0.38F, 0.0F, 1.0F);
            float alpha = (1.0F - FxMath.window(t, 0.35F, 1.0F)) * cancelFade;
            this.meshBuilder.addHopArc(frame, hop.from, hop.to, hop.seed, drawProg, alpha, this.scale, bp);
         }
      }

      // 8. 断空 × 神威联动多奇点共鸣引力导轨与邻近潮汐桥
      this.frameVortices.sort(Comparator.comparingDouble(TerminusWorldRiftRendererHelper.VortexSample::camDistSqr));
      if (this.linkageMode && !this.frameVortices.isEmpty()) {
         this.buildLinkageResonanceRails(frame, bp, cancelFade);
      }

      this.meshBuilder.uploadFrame();
      this.entityRenderer.uploadFrame();
   }

   private void buildLinkageResonanceRails(FxFrame frame, float bp, float cancelFade) {
      int added = 0;
      float globalEnv = this.frameVortices.get(0).intensity();
      // 优先把断空遗留的冰青斩痕化为发光引力导轨
      for (int i = 0; i < this.inheritedRails.size() && added < TerminusWorldRiftRendererHelper.MAX_BRIDGES; i++) {
         TerminusDankongRiftBridge.CutRail rail = this.inheritedRails.get(i);
         float alpha = globalEnv * cancelFade * 0.85F;
         if (alpha > 0.02F) {
            this.meshBuilder.addResonanceRail(frame, rail.start(), rail.end(), 0.25F * this.scale, 0.036F * this.scale,
               1.0F, 0.42F, bp, alpha, (i * 43) & 0xFF);
            this.frameBridges.add(new TerminusWorldRiftRendererHelper.BridgeSample(rail.start(), rail.end(), alpha, (i * 0.19F) % 1.0F));
            added++;
         }
      }
      // 相邻神威奇点间拉出双向收束潮汐引力桥
      int vCount = Math.min(6, this.frameVortices.size());
      for (int i = 0; i + 1 < vCount && added < TerminusWorldRiftRendererHelper.MAX_BRIDGES; i++) {
         TerminusWorldRiftRendererHelper.VortexSample a = this.frameVortices.get(i);
         TerminusWorldRiftRendererHelper.VortexSample b = this.frameVortices.get(i + 1);
         if (a.worldCenter().distanceToSqr(b.worldCenter()) <= 28.0 * 28.0) {
            float alpha = Math.min(a.intensity(), b.intensity()) * cancelFade * 0.90F;
            if (alpha > 0.02F) {
               this.meshBuilder.addResonanceRail(frame, a.worldCenter(), b.worldCenter(), 0.55F * this.scale, 0.044F * this.scale,
                  1.1F, 0.65F, bp, alpha, (i * 61 + 17) & 0xFF);
               this.frameBridges.add(new TerminusWorldRiftRendererHelper.BridgeSample(a.worldCenter(), b.worldCenter(), alpha, ((i + 1) * 0.27F) % 1.0F));
               added++;
            }
         }
      }
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameGeometryBuilt(frame);
      boolean drew = false;
      // 严格深度顺序：1. 事件视界球+厚壁箍环写 D24 -> 2. 扭曲实体与 Voronoi 碎块写 D24（自动被视界真实吞没！）-> 3. 立体旋臂/跃迁弧/导轨读 D24 前后穿插
      if (this.meshBuilder.drawOpaqueBody(frame, ctx)) drew = true;
      if (this.entityRenderer.drawBody(frame, ctx)) drew = true;
      if (this.meshBuilder.drawTranslucentBody(frame, ctx)) drew = true;
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameGeometryBuilt(frame);
      boolean drew = false;
      if (this.meshBuilder.drawHdr(frame, ctx)) drew = true;
      if (this.entityRenderer.drawHdr(frame, ctx)) drew = true;
      return drew;
   }

   @Override
   public void collectPasses(FxFrame frame, EngineQuality.Spec quality, List<EnginePass> out) {
      this.ensureFrameGeometryBuilt(frame);
      if (this.frameVortices.isEmpty() && this.frameBridges.isEmpty()) {
         return;
      }
      EnginePass pass = this.sceneHelper.buildVortexScenePass(
         frame, quality, this.frameVortices, this.frameBridges,
         this.resolveBlueprintMix(), this.cancelAlpha(frame.partialTick)
      );
      if (pass != null) {
         out.add(pass);
      }
   }

   /** Stage 4b：明确留空 —— 高动态空间扭曲场景禁用历史帧重投影，保持 4K 锐利干脆、零模糊残影。 */
   @Override
   public void collectTemporalRequests(FxFrame frame, EngineQuality.Spec quality, TemporalRequest out) {
      // 故意留空：杜绝空间大扭曲区产生帧间糊影
   }

   /**
    * 明确不提交 Stage 4c 2D 屏幕 Verlet 波场：
    * 屏幕空间 2D 波场在玩家转头/走位时会产生贴屏滑行与视口边界竖条截断；
    * 所有裂界引力激波改由 {@code ab_world_rift_vortex.fsh} 内 100% 锁定 3D 世界坐标的球壳射线求交承担。
    */
   @Override
   public void collectRippleRequests(FxFrame frame, EngineQuality.Spec quality, RippleRequest out) {
      // 故意留空：彻底根除贴屏音波环
   }

   private void samplePeakSignals(float ageF, float[] outFive) {
      float maxTwist = 0.0F, maxPreSnap = 0.0F, maxSnap = 0.0F, maxRebound = 0.0F, bestDist = 0.0F;
      for (int i = 0; i < this.nodes.size(); i++) {
         TerminusWorldRiftNode n = this.nodes.get(i);
         if (!n.isVisibleAt(ageF)) continue;
         bestDist = Math.max(bestDist, this.distanceFactorToCamera(n.center));
         float local = ageF - n.startAge;
         float sinceSnap = n.sinceSnap(ageF);
         if (sinceSnap < 0.0F) {
            maxTwist = Math.max(maxTwist, WorldRiftPattern.liveTwistProgress(local));
            maxPreSnap = Math.max(maxPreSnap, WorldRiftPattern.preSnapTension(local, n.linkageMode));
         } else if (sinceSnap < 5.2F) {
            float k = 1.0F - sinceSnap / 5.2F;
            maxSnap = Math.max(maxSnap, k * k);
         }
         maxRebound = Math.max(maxRebound, WorldRiftPattern.sealReboundPulse(local, n.linkageMode, n.causalityHandoff));
      }
      outFive[0] = maxTwist; outFive[1] = maxPreSnap; outFive[2] = maxSnap; outFive[3] = maxRebound; outFive[4] = bestDist;
   }

   private final float[] signalScratch = new float[5];

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      float ageF = this.age(frame.partialTick);
      this.samplePeakSignals(ageF, this.signalScratch);
      float snapSec = (this.lastImpactSnapTick >= 0) ? ((ageF - this.lastImpactSnapTick) * 0.05F) : -1.0F;
      TerminusWorldRiftRendererHelper.applyOptics(
         optics, this.signalScratch[0], this.signalScratch[1], this.signalScratch[2], this.signalScratch[3], snapSec, this.lastImpactSnapTick >= 0,
         this.isLocalCaster(), this.signalScratch[4], this.cancelAlpha(frame.partialTick), this.resolveBlueprintMix()
      );
   }

   @Override
   public float shake(FxFrame frame) {
      this.samplePeakSignals(this.age(frame.partialTick), this.signalScratch);
      return TerminusWorldRiftRendererHelper.computeShake(
         this.signalScratch[0], this.signalScratch[2], this.signalScratch[3], this.signalScratch[4], this.cancelAlpha(frame.partialTick)
      );
   }

   @Override
   public void onRemoved() {
      for (int i = 0; i < this.nodes.size(); i++) {
         if (this.nodes.get(i).entityId >= 0) {
            TerminusEntitySliceRenderer.unmarkEntity(this.nodes.get(i).entityId);
         }
      }
      this.meshBuilder.destroy();
      this.entityRenderer.destroy();
   }

   private float resolveBlueprintMix() {
      boolean forced = this.debugForceBlueprint || TerminusPhaseState.debugPhaseMode() == TerminusPhaseState.DebugPhaseMode.BLUEPRINT;
      return QWQ.QingYi.annihilationbladeex.annihilation_blade.render.void_dominion.TerminusBlueprintField.sampleForEffect(this.focus(), forced);
   }

   private boolean isLocalCaster() {
      LocalPlayer local = Minecraft.getInstance().player;
      return local != null && local.getId() == this.casterId;
   }

   private float distanceFactorToCamera(Vec3 pos) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
         return 1.0F;
      }
      double dist = mc.gameRenderer.getMainCamera().getPosition().distanceTo(pos);
      return dist >= EFFECT_RANGE ? 0.0F : Mth.clamp((float)(1.0 - dist / EFFECT_RANGE), 0.0F, 1.0F);
   }

   private static float nearCameraFade(FxFrame frame, Vec3 pos, float nearMin, float nearMax) {
      float d = (float)pos.distanceTo(frame.camera);
      return Mth.clamp((d - nearMin) / Math.max(0.05F, nearMax - nearMin), 0.0F, 1.0F);
   }

   // ───────────────────────────── 内部数据结构 ─────────────────────────────

   private record HopBridge(Vec3 from, Vec3 to, int startAge, int duration, long seed) {
   }
}
