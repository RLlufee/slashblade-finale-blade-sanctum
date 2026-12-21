package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.judgement;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.PhantomJudgementPattern;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.causal.TerminusEntitySliceRenderer;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.causality.TerminusCausalityRiftRegistry;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.pose.TerminusFirstPersonHandDynamics;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.visual.AnnihilationFxEvents;
import QWQ.QingYi.annihilationbladeex.render.FxTypes;
import QWQ.QingYi.annihilationbladeex.render.network.FxEventPacket;
import QWQ.QingYi.annihilationbladeex.render_engine.CameraShakeImpulse;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEffect;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEventPacket;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineManager;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePass;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.FxMath;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.DimensionAcousticDirector;
import QWQ.QingYi.annihilationbladeex.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.RibbonParticles;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 SE 5「幻影审判·千刃星流」旗舰渲染调度器。
 * <p>
 * 完整保留原版五幕剧本与 {@link PhantomJudgementPattern} 56t/96t 时间轴，全维升格至 {@code render_engine}：
 * <ul>
 *   <li>三阶层层解离 3D 刃体（反曲太刀 -> 折面晶刃 -> 崩裂针刃）+ 向心 Catmull-Rom 4×~6× 零折角丝带；</li>
 *   <li>3D 斜接黑曜蓝钢立体六芒断阵 + 镰刃收尖星轨断弧 + 超锐凹面 4 芒针尖星（零塑料贴纸、零 8 槽限制）；</li>
 *   <li>EFN 升维版双层混合碎界：Stage 2a 真 3D 折射碎镜穹片 + Stage 4 锯齿晶裂全屏切缝 + {@code 7.5t} 重力翻滚下坠碎玻璃雨；</li>
 *   <li>4~6 块真皮肤多平面 3D 凌迟切片 + 实心深渊断面 + 逐寸 GPU 粒子化消散（零原版粒子）；</li>
 *   <li>100% 原画冷靛色板（0% 暖金）× 蓝图态纯黑瓷白 CAD × SE 5 × SE 3 因果裂痕破门齐射联动；</li>
 *   <li>左键高频连发自适应衰减 + 0 FOV 抽风 + 脉冲震屏 + 手部反冲 + OpenAL EFX 声学导演。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusJudgementFx extends EngineEffect {
   private static final int UNSHEATHE_END = PhantomJudgementPattern.UNSHEATHE_END_TICK;
   private static final int SUB_SPLIT = PhantomJudgementPattern.SUB_SPLIT_TICK;
   private static final int TRACKER_SPLIT = PhantomJudgementPattern.TRACKER_SPLIT_TICK;
   private static final int CAGE_START = PhantomJudgementPattern.CAGE_TICK;
   private static final int COMPRESS_START = PhantomJudgementPattern.COMPRESS_START_TICK;
   private static final int DEFAULT_DETONATE = PhantomJudgementPattern.DETONATE_TICK;
   private static final int EPILOGUE_TICKS = PhantomJudgementPattern.EPILOGUE_TICKS;
   private static final int RECALL_OFFSET = PhantomJudgementPattern.RECALL_START_TICK - PhantomJudgementPattern.DETONATE_TICK;

   public enum DebugMode {
      SINGLE,
      MULTI,
      SHATTER,
      LINKAGE,
      BLUEPRINT
   }

   private final TerminusJudgementNode node;
   private final RandomSource random;
   private final TerminusJudgementMeshBuilder meshBuilder = new TerminusJudgementMeshBuilder();
   private final TerminusJudgementShatterRenderer shatterRenderer = new TerminusJudgementShatterRenderer();
   private final TerminusJudgementSliceRenderer sliceRenderer = new TerminusJudgementSliceRenderer();
   private int lastBuiltFrame = Integer.MIN_VALUE;
   private boolean snapAudioPlayed;

   public static TerminusJudgementFx createDebugShowcase(ClientLevel level, LocalPlayer player, DebugMode mode) {
      Vec3 look = player.getLookAngle().lengthSqr() > 1.0E-5 ? player.getLookAngle().normalize() : new Vec3(0.0, 0.0, 1.0);
      Vec3 center = PhantomJudgementPattern.casterCenter(player.position(), player.getBbHeight());
      List<Integer> nearby = new ArrayList<>();
      int want = (mode == DebugMode.SINGLE || mode == DebugMode.SHATTER) ? 1 : 5;
      for (Entity e : level.entitiesForRendering()) {
         if (e instanceof LivingEntity living && e != player && living.isAlive() && e.position().distanceToSqr(center) < 36.0 * 36.0) {
            nearby.add(e.getId());
            if (nearby.size() >= want) {
               break;
            }
         }
      }
      int[] ids = nearby.stream().mapToInt(Integer::intValue).toArray();
      int packed = 8 | (4 << 5) | (2 << 8) | (128 << 11) | (10 << 19) | (AnnihilationFxEvents.PHANTOM_START << 24);
      EngineEventPacket pkt = new FxEventPacket(
         FxTypes.TERMINUS_PHANTOM_JUDGEMENT, center, look, 40.0F, 1.0F,
         packed, level.getGameTime() ^ 0x4A554447L, player.getId(), ids
      );
      TerminusJudgementFx fx = new TerminusJudgementFx(level, pkt);
      fx.node.debugAutoDetonate = true;
      fx.node.debugForceBlueprint = (mode == DebugMode.BLUEPRINT);

      // 空地无生物时布置虚拟靶点，方便空地一键测试单目标/群怪/联动/碎屏
      if (ids.length == 0) {
         fx.node.targets.clear();
         Vec3[] basis = TerminusJudgementNode.orthoBasis(new Vec3(look.x, 0.0, look.z).lengthSqr() > 1.0E-4 ? new Vec3(look.x, 0.0, look.z) : look);
         if (want == 1) {
            Vec3 p = player.position().add(basis[2].scale(7.2));
            fx.node.targets.add(new TerminusJudgementNode.TargetAnchor(-1, p, 0.85F, 1.9F, 0.8F, 0.2));
         } else {
            double[][] offs = {{0.0, 8.2}, {-3.8, 9.6}, {3.8, 9.4}, {-2.2, 12.8}, {2.4, 12.6}};
            for (int i = 0; i < offs.length; i++) {
               Vec3 p = player.position().add(basis[0].scale(offs[i][0])).add(basis[2].scale(offs[i][1]));
               fx.node.targets.add(new TerminusJudgementNode.TargetAnchor(-1, p, 0.8F, 1.85F, 0.8F + i * 0.9F, i * 1.1));
            }
         }
         fx.node.recomputeFocal();
         fx.node.shards.clear();
         TerminusJudgementSwarm.buildSwarm(fx.node, fx.random);
      }

      if (mode == DebugMode.LINKAGE) {
         fx.node.riftsQueried = true;
         Vec3[] basis = TerminusJudgementNode.orthoBasis(look);
         Vec3 focus = fx.node.focalAnchor;
         fx.node.linkedRifts.add(new TerminusCausalityRiftRegistry.ActiveRiftSnapshot(
            focus.add(basis[0].scale(-4.8)).add(0.0, 2.2, 0.0),
            new Vector3f(0.0F, 1.0F, 0.0F), new Vector3f(1.0F, 0.0F, 0.0F), new Vector3f(0.0F, 0.0F, 1.0F), 2.4F, 1.0F, 0.4F));
         fx.node.linkedRifts.add(new TerminusCausalityRiftRegistry.ActiveRiftSnapshot(
            focus.add(basis[0].scale(4.8)).add(0.0, 2.5, 0.0),
            new Vector3f(0.0F, 1.0F, 0.0F), new Vector3f(-1.0F, 0.0F, 0.0F), new Vector3f(0.0F, 0.0F, 1.0F), 2.4F, 1.0F, 0.4F));
         fx.node.linkedRifts.add(new TerminusCausalityRiftRegistry.ActiveRiftSnapshot(
            focus.add(basis[2].scale(3.6)).add(0.0, 4.2, 0.0),
            new Vector3f(0.0F, 1.0F, 0.0F), new Vector3f(0.0F, -0.5F, -0.86F), new Vector3f(1.0F, 0.0F, 0.0F), 2.1F, 1.0F, 0.4F));
      }

      if (mode == DebugMode.SHATTER) {
         // 直切至收弦临界点（t=50），0.3s 后立即展示引爆与双层 3D 碎镜崩落
         fx.age = 50;
         Vec3 recall = fx.currentRecallAnchor(level, 1.0F);
         while (fx.node.simulatedTicks < 50) {
            TerminusJudgementSwarm.stepSimulation(fx.node, fx.node.simulatedTicks++, recall, fx.random);
         }
      }
      return fx;
   }

   public TerminusJudgementFx(ClientLevel level, EngineEventPacket packet) {
      super(PhantomJudgementPattern.TOTAL_LIFETIME + 2);
      int packed = packet.intParam();
      int masterCount = Mth.clamp(AnnihilationFxEvents.phantomMasterCount(packed), 4, 16);
      int subPer = Mth.clamp(AnnihilationFxEvents.phantomSubPerMaster(packed), 0, 6);
      int trackPer = Mth.clamp(AnnihilationFxEvents.phantomTrackerPerSub(packed), 0, 4);
      int maxTotal = Mth.clamp(AnnihilationFxEvents.phantomMaxTotalShards(packed), 24, 200);
      int stringsPer = Mth.clamp(AnnihilationFxEvents.phantomStringsPerTarget(packed), 4, 16);

      long rngSeed = (packet.seed() >>> 32) ^ 0x517CC1B727220A95L ^ ((long)packet.casterId() << 17);
      this.random = RandomSource.create(rngSeed);
      this.node = new TerminusJudgementNode(
         packet.casterId(), rngSeed, Mth.clamp(packet.scale(), 0.45F, 2.2F), Math.max(8.0F, packet.radius()),
         masterCount, subPer, trackPer, maxTotal, stringsPer,
         packet.origin(), packet.direction(), DEFAULT_DETONATE
      );
      TerminusJudgementNode.Coordinator.register(this);

      this.initTargets(level, packet.entityIds());
      TerminusJudgementSwarm.buildSwarm(this.node, this.random);

      if (AnnihilationFxEvents.phantomKind(packed) == AnnihilationFxEvents.PHANTOM_DETONATE) {
         this.triggerDetonate(level, this.age, packet.entityIds(), false);
      }
   }

   private void initTargets(@Nullable ClientLevel level, int[] ids) {
      if (level != null && ids != null) {
         int n = ids.length;
         for (int i = 0; i < n; i++) {
            Entity e = level.getEntity(ids[i]);
            if (e == null) {
               continue;
            }
            float lockAt = 0.8F + (n <= 1 ? 0.0F : 4.8F * i / (n - 1));
            this.node.targets.add(new TerminusJudgementNode.TargetAnchor(
               e.getId(), e.position(), e.getBbWidth(), e.getBbHeight(), lockAt, this.random.nextDouble() * FxMath.TAU
            ));
         }
      }
      if (this.node.targets.isEmpty()) {
         Vec3 fb = this.node.casterAnchor.add(this.node.initialLook.scale(8.0));
         this.node.targets.add(new TerminusJudgementNode.TargetAnchor(-1, fb.add(0.0, -0.9, 0.0), 0.9F, 1.8F, 1.0F, 0.0));
      }
      this.node.recomputeFocal();
   }

   TerminusJudgementNode node() { return this.node; }
   float currentAge(float pt) { return this.age(pt); }
   float blueprintMix() { return QWQ.QingYi.annihilationbladeex.annihilation_blade.render.void_dominion.TerminusBlueprintField.sampleForEffect(this.focus(), this.node.debugForceBlueprint || TerminusPhaseState.debugPhaseMode() == TerminusPhaseState.DebugPhaseMode.BLUEPRINT); }

   @Override
   public Vec3 focus() { return this.node.focalAnchor; }

   @Override
   public double cullDistance() { return Math.max(200.0, this.node.range * 2.5 + 96.0); }

   @Override
   protected void onSustainedStart(int duration) {
      this.lifetime = Math.max(this.lifetime, PhantomJudgementPattern.TOTAL_LIFETIME + 2);
      if (this.age > 0 && this.node.simulatedTicks < this.age) {
         ClientLevel level = Minecraft.getInstance().level;
         if (level != null) {
            int to = Math.min(this.age, this.node.detonateAt - 1);
            Vec3 recall = this.currentRecallAnchor(level, 1.0F);
            while (this.node.simulatedTicks < to) {
               TerminusJudgementSwarm.stepSimulation(this.node, this.node.simulatedTicks++, recall, this.random);
            }
         }
      }
   }

   @Override
   public void onSustainedUpdate(ClientLevel level, EngineEventPacket packet) {
      if (AnnihilationFxEvents.phantomKind(packet.intParam()) == AnnihilationFxEvents.PHANTOM_DETONATE) {
         this.triggerDetonate(level, this.age, packet.entityIds(), true);
      }
   }

   @Override
   public void onSustainedStop() {
      if (!this.node.detonated && this.node.cancelledAt < 0) {
         this.node.cancelledAt = this.age;
         this.lifetime = Math.min(this.lifetime, this.age + 8);
      }
   }

   @Override
   public void onRemoved() {
      TerminusJudgementNode.Coordinator.unregister(this);
      this.meshBuilder.destroy();
      this.shatterRenderer.destroy();
      this.sliceRenderer.destroy();
      super.onRemoved();
   }

   private void triggerDetonate(@Nullable ClientLevel level, int tickNow, @Nullable int[] finalIds, boolean playAudio) {
      if (this.node.detonated) {
         return;
      }
      this.node.detonated = true;
      this.node.detonateAt = tickNow;
      this.lifetime = tickNow + EPILOGUE_TICKS + 2;
      this.node.screenAttenuation = TerminusJudgementNode.Coordinator.claimDetonateScreenWeight();

      if (level != null && finalIds != null) {
         for (int id : finalIds) {
            Entity e = level.getEntity(id);
            if (e == null) {
               continue;
            }
            TerminusJudgementNode.TargetAnchor match = null;
            for (int i = 0; i < this.node.targets.size(); i++) {
               TerminusJudgementNode.TargetAnchor t = this.node.targets.get(i);
               if (t.entityId == id) {
                  t.updateFromEntity(e);
                  match = t;
                  break;
               }
            }
            if (match == null && this.node.targets.size() < 32) {
               match = new TerminusJudgementNode.TargetAnchor(e.getId(), e.position(), e.getBbWidth(), e.getBbHeight(), 0.0F, this.random.nextDouble() * FxMath.TAU);
               this.node.targets.add(match);
            }
            if (match != null && e instanceof LivingEntity living && match.capturedMesh == null) {
               EntityMeshCapture.CapturedMesh m = EntityMeshCapture.captureLiving(living, this.node.seed ^ id);
               if (m != null && m.triCount > 0) {
                  match.capturedMesh = m;
                  match.skinTex = m.textureLocation;
                  match.capturedFeet = living.position();
               }
            }
         }
      }

      // 构建 4~6 块真皮肤多平面凌迟切片（最多 MAX_SLICED_TARGETS 个目标，静默原版渲染防重影）
      this.node.slicedTargets.clear();
      int frameSeq = EngineManager.renderFrameSeq();
      for (int i = 0; i < this.node.targets.size() && this.node.slicedTargets.size() < TerminusJudgementNode.MAX_SLICED_TARGETS; i++) {
         TerminusJudgementNode.TargetAnchor t = this.node.targets.get(i);
         EntityMeshCapture.CapturedMesh mesh = t.capturedMesh;
         if (mesh == null && this.node.debugAutoDetonate && t.entityId < 0) {
            mesh = EntityMeshCapture.captureOrProxy(null, t.width, t.height, this.node.seed + i * 37L);
            t.capturedFeet = t.feet;
         }
         if (mesh != null && mesh.triCount > 0) {
            this.node.slicedTargets.add(TerminusJudgementSliceRenderer.sliceIntoChunks(mesh, t.capturedFeet, t.skinTex, (float)t.yawOffset, this.random));
            if (t.entityId >= 0) {
               TerminusEntitySliceRenderer.markEntitySuppressed(t.entityId, frameSeq + 26);
            }
         }
      }

      this.node.recomputeFocal();
      Minecraft mc = Minecraft.getInstance();
      Vec3 camPos = (mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null)
         ? mc.gameRenderer.getMainCamera().getPosition() : this.node.casterAnchor;
      TerminusJudgementSwarm.buildDetonationGeometry(this.node, camPos, this.random);
      TerminusJudgementSwarm.launchShardBurst(this.node, tickNow, this.random);

      if (playAudio) {
         float dist = distFactor(this.node.focalAnchor);
         DimensionAcousticDirector.triggerJudgementDetonate(this.node.focalAnchor, dist, this.node.screenAttenuation, this.node.targets.size());
         if (this.isLocalCaster()) {
            TerminusFirstPersonHandDynamics.INSTANCE.kickSheatheSnap(0.72F * this.node.screenAttenuation);
         }
         if (dist > 0.08F) {
            CameraShakeImpulse.INSTANCE.trigger(
               "terminus_judgement_detonate", CameraShakeImpulse.Style.CRISP_EXPLOSION,
               2.45F * dist * (0.45F + 0.55F * this.node.screenAttenuation), 0.44F, 46.0F, 2.85F
            );
         }
      }
   }

   @Override
   public void tick(ClientLevel level) {
      if (level == null) {
         return;
      }
      Entity caster = level.getEntity(this.node.casterId);
      if (caster != null) {
         this.node.casterAnchor = PhantomJudgementPattern.casterCenter(caster.position(), caster.getBbHeight());
         Vec3 look = caster.getLookAngle();
         if (look.lengthSqr() > 1.0E-5) {
            this.node.casterLook = look.normalize();
         }
      }

      int ageNow = this.age;
      if (!this.node.detonated) {
         // 跨 SE 联动：在第一次裂变前查询周边活跃 3D 因果坍缩裂痕（受跨 SE 联动共振开关控制）
         if (ageNow >= SUB_SPLIT - 2 && !this.node.riftsQueried) {
            this.node.riftsQueried = true;
            if (TerminusConfigSnapshot.current().comboResonanceEnabled()) {
               TerminusCausalityRiftRegistry.queryNearby(
                  this.node.focalAnchor, TerminusJudgementNode.RIFT_LINK_RADIUS, 8, this.node.linkedRifts
               );
            }
         }
         boolean preCap = ageNow == COMPRESS_START || ageNow == COMPRESS_START + 4;
         int capCount = 0;
         for (int i = 0; i < this.node.targets.size(); i++) {
            TerminusJudgementNode.TargetAnchor t = this.node.targets.get(i);
            if (t.entityId >= 0) {
               Entity e = level.getEntity(t.entityId);
               if (e != null && e.isAlive()) {
                  t.updateFromEntity(e);
                  if (preCap && capCount < TerminusJudgementNode.MAX_SLICED_TARGETS && e instanceof LivingEntity living) {
                     EntityMeshCapture.CapturedMesh m = EntityMeshCapture.captureLiving(living, this.node.seed ^ t.entityId);
                     if (m != null && m.triCount > 0) {
                        t.capturedMesh = m;
                        t.skinTex = m.textureLocation;
                        t.capturedFeet = living.position();
                     }
                     capCount++;
                  }
               }
            }
         }
         this.node.recomputeFocal();
      } else {
         int post = ageNow - this.node.detonateAt;
         if (post >= 0 && post <= 24) {
            int seq = EngineManager.renderFrameSeq() + 2;
            for (int i = 0; i < this.node.targets.size() && i < TerminusJudgementNode.MAX_SLICED_TARGETS; i++) {
               int eid = this.node.targets.get(i).entityId;
               if (eid >= 0) {
                  TerminusEntitySliceRenderer.markEntitySuppressed(eid, seq);
               }
            }
         }
      }

      if (!this.node.detonated && this.node.cancelledAt < 0 && ageNow >= this.node.detonateAt) {
         this.triggerDetonate(level, ageNow, null, true);
      }

      if (this.node.cancelledAt < 0) {
         this.playTimelineAudio(ageNow);
      }
      TerminusJudgementSwarm.stepSimulation(this.node, ageNow, this.currentRecallAnchor(level, 1.0F), this.random);
      this.node.simulatedTicks = ageNow + 1;
   }

   private void playTimelineAudio(int ageNow) {
      if (ageNow == 0) {
         float d = distFactor(this.node.casterAnchor);
         DimensionAcousticDirector.triggerJudgementUnsheathe(this.node.casterAnchor, d);
         if (this.isLocalCaster()) {
            TerminusFirstPersonHandDynamics.INSTANCE.kickSlashRecoil(0.46F);
         }
         if (d > 0.12F) {
            CameraShakeImpulse.INSTANCE.trigger("terminus_judgement_unsheathe", CameraShakeImpulse.Style.THUD, 0.52F * d, 0.14F, 36.0F, 1.4F);
         }
      } else if (ageNow == UNSHEATHE_END || ageNow == SUB_SPLIT || ageNow == TRACKER_SPLIT) {
         int stage = ageNow == UNSHEATHE_END ? 0 : (ageNow == SUB_SPLIT ? 1 : 2);
         Vec3 mid = this.node.casterAnchor.lerp(this.node.focalAnchor, stage == 0 ? 0.1F : (stage == 1 ? 0.35F : 0.58F));
         float d = distFactor(mid);
         DimensionAcousticDirector.triggerJudgementSplit(mid, d, stage, !this.node.linkedRifts.isEmpty());
         if (this.isLocalCaster() && d > 0.10F) {
            CameraShakeImpulse.INSTANCE.trigger("terminus_judgement_split_" + stage, CameraShakeImpulse.Style.CRISP_EXPLOSION, (stage == 0 ? 0.38F : 0.24F) * d, 0.10F, 42.0F, 1.2F);
         }
      } else if (ageNow == CAGE_START) {
         DimensionAcousticDirector.triggerJudgementCageCompress(this.node.focalAnchor, distFactor(this.node.focalAnchor), 0.25F, true, false);
      } else if (ageNow >= COMPRESS_START && ageNow < this.node.detonateAt && !this.node.detonated) {
         float tension = FxMath.window(ageNow, COMPRESS_START, this.node.detonateAt);
         boolean silenceBeat = ageNow == this.node.detonateAt - 2 && !this.node.inhaleAudioPlayed;
         if (silenceBeat) {
            this.node.inhaleAudioPlayed = true;
         }
         DimensionAcousticDirector.triggerJudgementCageCompress(this.node.focalAnchor, distFactor(this.node.focalAnchor) * this.node.screenAttenuation, tension, ageNow == COMPRESS_START, silenceBeat);
      }
      if (this.node.detonated) {
         int post = ageNow - this.node.detonateAt;
         if (post == 8 && !this.snapAudioPlayed) {
            this.snapAudioPlayed = true;
            float dist = distFactor(this.node.focalAnchor);
            DimensionAcousticDirector.triggerJudgementShatterSnap(this.node.focalAnchor, dist * this.node.screenAttenuation);
            if (dist > 0.08F) {
               CameraShakeImpulse.INSTANCE.trigger(
                  "terminus_judgement_snap", CameraShakeImpulse.Style.THUD,
                  1.15F * dist * (0.45F + 0.55F * this.node.screenAttenuation), 0.22F, 34.0F, 1.85F
               );
            }
         }
         if (post == RECALL_OFFSET) {
            DimensionAcousticDirector.triggerJudgementRecall(this.node.casterAnchor, distFactor(this.node.casterAnchor), false);
         } else if (post == RECALL_OFFSET + 12) {
            DimensionAcousticDirector.triggerJudgementRecall(this.node.casterAnchor, distFactor(this.node.casterAnchor), true);
            if (this.isLocalCaster()) {
               TerminusFirstPersonHandDynamics.INSTANCE.kickSlashRecoil(0.22F);
            }
         }
      }
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      if (particles != null) {
         TerminusJudgementParticleDirector.emitTickParticles(this.node, this.age, this.blueprintMix() > 0.5F, this.random, particles);
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      if (ribbons != null) {
         TerminusJudgementParticleDirector.collectFrameRibbons(frame, this.node, this.age(frame.partialTick), this.blueprintMix() > 0.5F, ribbons);
      }
   }

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      if (this.node.cancelledAt >= 0 && !this.node.detonated) {
         return;
      }
      float ageF = this.age(frame.partialTick);
      float att = this.blastAttenuation(frame) * this.node.screenAttenuation;
      if (att <= 0.02F) {
         return;
      }
      boolean bp = this.blueprintMix() > 0.5F;
      int streakRgb = bp ? 0xF5FAFF : 0x32E6FF;
      int rayRgb = bp ? 0xE6F2FF : 0x5CEEFF;

      // 0 FOV 抽风：仅使用保高光黑丝绒压暗、变形星芒、耶稣光与短促 2 拍 12fps 冲击帧
      if (!this.node.detonated && ageF >= this.node.detonateAt - 4.0F) {
         float pre = FxMath.easeInCubic(FxMath.window(ageF, this.node.detonateAt - 4.0F, this.node.detonateAt));
         optics.addAnamorphicStreak(0.55F * att * pre, 1.15F, bp ? 0xF5FAFF : 0x5C2EE8);
      }
      if (this.node.detonated) {
         float dt = ageF - this.node.detonateAt;
         if (dt >= 0.0F && dt < 3.6F) {
            float fade = 1.0F - Mth.clamp((dt - 2.2F) / 1.4F, 0.0F, 1.0F);
            optics.requestImpactFrame(ImpactFrameSequencer.Preset.PHANTOM_SHATTER, dt * 0.05F, 0.92F * att * fade);
         }
         if (dt >= 0.0F && dt < 14.0F) {
            float env = (float)Math.exp(-dt * 0.30F);
            optics.addAnamorphicStreak(1.52F * att * env, 1.15F, streakRgb);
            optics.addGodRaySource(frame, this.node.focalAnchor, 1.28F * att * env, 0.95F, rayRgb);
         }
         float snap = dt - TerminusJudgementNode.SECOND_WAVE_TICK;
         if (snap >= 0.0F && snap < 5.0F) {
            float sEnv = 1.0F - snap / 5.0F;
            optics.addAnamorphicStreak(1.08F * att * sEnv * sEnv, 1.05F, bp ? 0xF5FAFF : 0xE83CD8);
         }
      }
   }

   @Override
   public void collectPasses(FxFrame frame, EngineQuality.Spec quality, List<EnginePass> out) {
      if (TerminusJudgementNode.Coordinator.tryClaimShatterPass(EngineManager.renderFrameSeq())) {
         TerminusJudgementShatterRenderer.collectCombinedShatterPass(frame, out);
      }
   }

   @Nullable
   @Override
   public WorldCapture.Request worldCaptureRequest(FxFrame frame, EngineQuality.Spec quality) {
      if (!this.node.detonated || quality == null || quality.captureFaceSize() <= 0) {
         return null;
      }
      if (this.node.focalAnchor.distanceToSqr(frame.camera) > 42.0 * 42.0) {
         return null;
      }
      return WorldCapture.Request.ambientMirror(this.node.focalAnchor, 6.0F);
   }

   @Override
   public boolean hasCustomGeometry() {
      return TerminusShaders.judgementReady();
   }

   @Override
   public boolean hasWarpGeometry() {
      return TerminusShaders.judgementWarpReady();
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      boolean drew = false;
      if (this.shatterRenderer.drawBody(frame, ctx)) drew = true;
      if (this.sliceRenderer.drawBody(frame, ctx)) drew = true;
      if (this.meshBuilder.drawBody(frame, ctx)) drew = true;
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      boolean drew = false;
      if (this.shatterRenderer.drawHdr(frame, ctx)) drew = true;
      if (this.sliceRenderer.drawHdr(frame, ctx)) drew = true;
      if (this.meshBuilder.drawHdr(frame, ctx)) drew = true;
      return drew;
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      return this.meshBuilder.drawWarp(frame, ctx);
   }

   private void ensureFrameBuilt(FxFrame frame) {
      int frameSeq = EngineManager.renderFrameSeq();
      if (this.lastBuiltFrame == frameSeq) {
         return;
      }
      this.lastBuiltFrame = frameSeq;
      float ageF = this.age(frame.partialTick);
      float phase = TerminusPhaseState.liberationPhase();
      float bp = this.blueprintMix();
      Vec3 casterPos = this.currentCasterAnchor(frame);
      Vec3 recallPos = this.currentRecallAnchor(frame.level, frame.partialTick);

      this.meshBuilder.beginFrame();
      this.meshBuilder.buildAll(frame, this.node, casterPos, recallPos, ageF, phase, bp);

      this.shatterRenderer.beginFrame();
      this.shatterRenderer.buildGlassPanes(frame, this.node, ageF, bp);

      this.sliceRenderer.beginFrame();
      if (this.node.detonated && !this.node.slicedTargets.isEmpty()) {
         float post = ageF - this.node.detonateAt;
         float linkage = this.node.linkedRifts.isEmpty() ? 0.25F : 0.75F;
         for (int i = 0; i < this.node.slicedTargets.size(); i++) {
            this.sliceRenderer.addMesh(frame, this.node.slicedTargets.get(i), post, this.node.scale, bp, linkage, 1.0F);
         }
         this.sliceRenderer.uploadFrame();
      }
   }

   float blastAttenuation(FxFrame frame) {
      double minDist = frame.camera.distanceTo(this.node.focalAnchor);
      for (int i = 0; i < this.node.targets.size(); i++) {
         minDist = Math.min(minDist, frame.camera.distanceTo(this.node.targets.get(i).center));
      }
      double maxR = Math.max(48.0, this.node.range * 1.45 + 32.0);
      float att = (float)Math.max(0.0, 1.0 - Math.max(0.0, minDist - 6.0) / maxR);
      if (frame.camera.distanceTo(this.node.casterAnchor) < 6.0) {
         att = Math.max(att, 0.62F);
      }
      return att;
   }

   private Vec3 currentCasterAnchor(FxFrame frame) {
      Entity caster = frame.level != null ? frame.level.getEntity(this.node.casterId) : null;
      return caster != null ? PhantomJudgementPattern.casterCenter(caster.getPosition(frame.partialTick), caster.getBbHeight()) : this.node.casterAnchor;
   }

   private Vec3 currentRecallAnchor(@Nullable ClientLevel level, float pt) {
      Entity caster = level != null ? level.getEntity(this.node.casterId) : null;
      if (caster != null) {
         return PhantomJudgementPattern.recallAnchor(caster.getPosition(pt), caster.getBbHeight(), caster.getLookAngle(), this.node.scale);
      }
      return PhantomJudgementPattern.recallAnchor(this.node.casterAnchor.add(0.0, -1.0, 0.0), 1.8F, this.node.casterLook, this.node.scale);
   }

   private boolean isLocalCaster() {
      LocalPlayer local = Minecraft.getInstance().player;
      return local != null && local.getId() == this.node.casterId;
   }

   private static float distFactor(Vec3 pos) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
         return 0.0F;
      }
      return Mth.clamp(1.0F - (float)(mc.gameRenderer.getMainCamera().getPosition().distanceTo(pos) / 56.0), 0.0F, 1.0F);
   }
}
