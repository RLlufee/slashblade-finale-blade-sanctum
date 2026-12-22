package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.void_dominion;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.VoidDominionPattern;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.pose.TerminusFirstPersonHandDynamics;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.pose.TerminusPoseController;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.visual.AnnihilationFxEvents;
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
import QWQ.QingYi.annihilationbladeex.render_engine.gl.CloudSuppression;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.RibbonParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.world.WorldSliceController;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

import static QWQ.QingYi.annihilationbladeex.annihilation_blade.render.void_dominion.TerminusVoidDominionNode.*;

/**
 * 湮灭之刃 SE 6「虚无权域·万象湮灭」新一代五幕多机位总控特效（{@code FxTypes.TERMINUS_VOID_DOMINION = 34}）。
 * <p>
 * <ul>
 *   <li><b>100% 纯黑 × 瓷白 × 苍银（0% 杂色 / 0% 蓝肥皂泡 / 0% FOV 抽风 / 0% 原版粒子）</b>；</li>
 *   <li><b>双轨现实蓝图覆写</b>：Embeddium/光影下以核心 Stage 4 双输出 {@code ab_void_dominion_scene} 为主轨
 *       （五阶制图色阶、45° 三平面 CAD 排线、Pristine Grid 模 16 零跳格、方案 A 球内密闭深墨幕墙）；
 *       原版高配下自动同步启用 Track A 单 Pass 区块覆写；</li>
 *   <li><b>真 3D ∅ 巨构 × 真物理 CRT 归零 × 14 层实体切片 × 真 {@code [REDACTED]} 封条 × 跨 SE 实时蓝图共振</b>。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusVoidDominionFx extends EngineEffect {
   private static final int RGB_VIGNETTE_INK = 0x020305;
   private static final int RGB_FLASH_WHITE  = 0xF5FAFF;

   private final int ownerId = System.identityHashCode(this);
   private final int casterId;
   private Vec3 center;
   private final float radius;
   private final float scale;
   private final float lift;
   private final Vector3f anchorRight = new Vector3f(1.0F, 0.0F, 0.0F);
   private final Vector3f anchorUp = new Vector3f(0.0F, 1.0F, 0.0F);
   private final Vector3f anchorFwd = new Vector3f(0.0F, 0.0F, 1.0F);
   private final RandomSource random;
   private final DebugMode debugMode;
   private float debugFrozenTick = -1.0F;

   private final Map<Integer, TargetEntry> targets = new LinkedHashMap<>();
   private final Set<Integer> activeIds = new HashSet<>();
   private int nextCatalogIndex = 1;
   private int phase;
   private boolean collapseStarted;
   private boolean audioOpenPlayed;
   private boolean audioCatalogPlayed;
   private boolean audioSweepPlayed;
   private boolean audioCollapsePlayed;
   private boolean audioCrtPlayed;
   private boolean audioRestorePlayed;
   private int lastBuiltFrame = Integer.MIN_VALUE;
   private boolean diagInitLogged;
   private int diagFrameLogs;

   private final TerminusVoidMeshBuilder monolithBuilder = new TerminusVoidMeshBuilder();
   private final TerminusVoidEnvironmentBuilder environmentBuilder;
   private final TerminusVoidEntityRenderer entityRenderer = new TerminusVoidEntityRenderer();
   private final TerminusVoidRedactionRenderer redactionRenderer = new TerminusVoidRedactionRenderer();
   private final float[] stampMat0 = new float[16];
   private final float[] stampMat1 = new float[16];
   private final float[] stampMat2 = new float[16];
   private final float[] stampMat3 = new float[16];

   public TerminusVoidDominionFx(ClientLevel level, EngineEventPacket packet) {
      this(level, packet, DebugMode.NONE);
   }

   private TerminusVoidDominionFx(ClientLevel level, EngineEventPacket packet, DebugMode mode) {
      super(VoidDominionPattern.TOTAL_LIFETIME);
      this.debugMode = mode;
      this.casterId = packet.casterId();
      this.center = packet.origin() != null ? packet.origin() : Vec3.ZERO;
      this.radius = Mth.clamp(packet.radius(), 4.0F, 64.0F);
      this.scale = Mth.clamp(packet.scale(), 0.4F, 3.0F);
      this.lift = (float)VoidDominionPattern.centerLift(this.radius);
      this.random = RandomSource.create(packet.seed() ^ 0x564F4944L);
      this.environmentBuilder = new TerminusVoidEnvironmentBuilder(packet.seed());
      this.phase = AnnihilationFxEvents.voidPhase(packet.intParam());
      this.collapseStarted = this.phase >= AnnihilationFxEvents.VOID_PHASE_COLLAPSE;
      this.initAnchorBasis(packet.direction());
      if (mode == DebugMode.NONE) {
         this.applySnapshot(level, packet, false);
      } else {
         this.setupDebugSandbox(mode);
      }
      AnnihilationBladeEX.LOGGER.info(
         "[VoidDominion Diag] Fx.ctor: id={} mode={} center=({},{},{}) radius={} scale={} lift={} phase={} targets={} active={} look=({}) anchorR=({},{},{}) anchorU=({},{},{}) anchorF=({},{},{})",
         this.ownerId, mode,
         Math.round(this.center.x * 100.0) / 100.0, Math.round(this.center.y * 100.0) / 100.0, Math.round(this.center.z * 100.0) / 100.0,
         this.radius, this.scale, this.lift, this.phase, this.targets.size(), this.activeIds.size(),
         packet.direction(),
         Math.round(this.anchorRight.x * 100.0F) / 100.0F, Math.round(this.anchorRight.y * 100.0F) / 100.0F, Math.round(this.anchorRight.z * 100.0F) / 100.0F,
         Math.round(this.anchorUp.x * 100.0F) / 100.0F, Math.round(this.anchorUp.y * 100.0F) / 100.0F, Math.round(this.anchorUp.z * 100.0F) / 100.0F,
         Math.round(this.anchorFwd.x * 100.0F) / 100.0F, Math.round(this.anchorFwd.y * 100.0F) / 100.0F, Math.round(this.anchorFwd.z * 100.0F) / 100.0F
      );
      this.diagInitLogged = true;
   }

   /** 空地调试沙盒构造方法（供 {@code /terminus debug test void_dominion <mode>} 调用）。 */
   public static TerminusVoidDominionFx createDebug(ClientLevel level, LocalPlayer player, DebugMode mode) {
      Vec3 look = player.getLookAngle();
      Vec3 horiz = new Vec3(look.x, 0.0, look.z);
      if (horiz.lengthSqr() < 1.0E-4) horiz = new Vec3(0.0, 0.0, 1.0);
      horiz = horiz.normalize();
      float rad = (mode == DebugMode.OUTSIDE) ? 14.0F : 24.0F;
      double dist = (mode == DebugMode.OUTSIDE) ? 26.0 : 12.0;
      double lift = VoidDominionPattern.centerLift(rad);
      Vec3 center = player.position().add(horiz.scale(dist)).add(0.0, lift, 0.0);
      FxEventPacket fake = new FxEventPacket(
         34, center, horiz, rad, 1.0F,
         AnnihilationFxEvents.VOID_PHASE_START, level.getRandom().nextLong(), player.getId(), new int[0], new int[0]
      );
      TerminusVoidDominionFx fx = new TerminusVoidDominionFx(level, fake, mode);
      if (mode == DebugMode.CATALOG) { fx.age = 22; fx.debugFrozenTick = 22.0F; fx.lifetime = 180; }
      else if (mode == DebugMode.SWEEP) { fx.age = 44; fx.debugFrozenTick = 44.0F; fx.lifetime = 180; }
      else if (mode == DebugMode.COLLAPSE) { fx.age = 66; fx.debugFrozenTick = 66.0F; fx.lifetime = 180; }
      else if (mode == DebugMode.CRT) { fx.age = 71; fx.debugFrozenTick = -1.0F; fx.lifetime = 160; }
      else if (mode == DebugMode.RESTORE) { fx.age = 88; fx.debugFrozenTick = 88.0F; fx.lifetime = 180; }
      else if (mode == DebugMode.OUTSIDE) { fx.age = 46; fx.debugFrozenTick = 46.0F; fx.lifetime = 180; }
      return fx;
   }

   private void setupDebugSandbox(DebugMode mode) {
      int count = (mode == DebugMode.CROWD) ? 64 : 10;
      double groundY = this.center.y - this.lift;
      RandomSource r = RandomSource.create(0xD0A107L + mode.ordinal() * 997L);
      for (int i = 0; i < count; i++) {
         float ang = FxMath.TAU * i / count + (r.nextFloat() - 0.5F) * 0.22F;
         float dist = (mode == DebugMode.CROWD) ? (3.2F + (i % 8) * 2.2F) : (4.2F + (i % 3) * 3.8F);
         dist = Math.min(dist, this.radius * 0.84F);
         Vec3 foot = new Vec3(this.center.x + Math.cos(ang) * dist, groundY, this.center.z + Math.sin(ang) * dist);
         float w = (i % 4 == 0) ? 1.15F : 0.72F;
         float h = (i % 4 == 0) ? 1.15F : 1.85F;
         int eraseT = VoidDominionPattern.eraseTick(foot.add(0, h * 0.5, 0).distanceTo(this.center), this.radius);
         TargetEntry entry = new TargetEntry(-(i + 1), (i % 99) + 1, foot, w, h, eraseT, r.nextFloat(), true);
         if (i < TIER1_LIMIT) {
            entry.assignMesh(EntityMeshCapture.createCrystalProxy(w, h, ang * Mth.RAD_TO_DEG, i * 31L + 7L));
         }
         this.targets.put(entry.entityId, entry);
         this.activeIds.add(entry.entityId);
      }
      this.reassignTiers();
      this.distributeDarkVoxels(0x71D0A11L);
   }

   private void initAnchorBasis(Vec3 lookDir) {
      Vector3f fwd = new Vector3f();
      if (lookDir != null && lookDir.lengthSqr() > 1.0E-4) {
         // 面向施法者（取水平反方向）并微仰 10° 营造仰视威压感
         fwd.set(-(float)lookDir.x, 0.0F, -(float)lookDir.z);
      }
      if (fwd.lengthSquared() < 1.0E-4F) {
         fwd.set(0.0F, 0.0F, 1.0F);
      }
      fwd.normalize();
      Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
      Vector3f right = new Vector3f(up).cross(fwd).normalize();
      fwd.fma(0.175F, up).normalize();
      up.set(fwd).cross(right).normalize();
      this.anchorRight.set(right);
      this.anchorUp.set(up);
      this.anchorFwd.set(fwd);
   }

   @Override
   protected void onSustainedStart(int duration) {
      this.lifetime = Math.max(VoidDominionPattern.TOTAL_LIFETIME, duration);
   }

   @Override
   public void onSustainedUpdate(ClientLevel level, EngineEventPacket packet) {
      if (packet.origin() != null) {
         this.center = packet.origin();
      }
      int nextPhase = AnnihilationFxEvents.voidPhase(packet.intParam());
      boolean hasErase = AnnihilationFxEvents.voidHasErase(packet.intParam());
      this.applySnapshot(level, packet, hasErase);
      this.phase = Math.max(this.phase, nextPhase);
      this.collapseStarted |= nextPhase >= AnnihilationFxEvents.VOID_PHASE_COLLAPSE;
   }

   @Override
   public void onSustainedStop() {
      if (this.collapseStarted || this.ageTicks() >= VoidDominionPattern.COLLAPSE_TICK) {
         return;
      }
      this.beginCancelFade(10);
   }

   @Override
   public void onRemoved() {
      TerminusBlueprintField.removeDomain(this.ownerId);
      this.environmentBuilder.destroy();
      this.monolithBuilder.destroy();
      this.entityRenderer.destroy();
      this.redactionRenderer.destroy();
   }

   private void applySnapshot(ClientLevel level, EngineEventPacket packet, boolean triggerDepartures) {
      int[] ids = packet.entityIds();
      int[] ticks = packet.targetTicks();
      Set<Integer> next = new HashSet<>();
      if (ids != null) {
         for (int i = 0; i < ids.length && i < MAX_TRACKED_TARGETS; i++) {
            int id = ids[i];
            next.add(id);
            int et = (ticks != null && i < ticks.length) ? ticks[i] : VoidDominionPattern.SWEEP_START_TICK;
            TargetEntry entry = this.targets.get(id);
            if (entry == null) {
               Entity e = level.getEntity(id);
               if (e != null) {
                  float seed01 = EntityMeshCapture.hashU32Float(id ^ (int)packet.seed());
                  entry = new TargetEntry(id, ((this.nextCatalogIndex++ - 1) % 99) + 1, e.position(), e.getBbWidth(), e.getBbHeight(), et, seed01, false);
                  this.targets.put(id, entry);
               }
            } else {
               entry.eraseTick = et;
            }
         }
      }
      if (triggerDepartures) {
         int nowAge = this.ageTicks();
         for (int id : this.activeIds) {
            if (!next.contains(id)) {
               TargetEntry entry = this.targets.get(id);
               if (entry != null && entry.impactAge < 0) {
                  this.triggerTargetErase(level, entry, nowAge);
               }
            }
         }
      }
      this.activeIds.clear();
      this.activeIds.addAll(next);
      this.reassignTiers();
      this.captureMissingMeshes(level);
      this.distributeDarkVoxels(packet.seed() ^ 0x71D0A11L);
   }

   private void reassignTiers() {
      Minecraft mc = Minecraft.getInstance();
      Vec3 ref = (mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null)
         ? mc.gameRenderer.getMainCamera().getPosition() : this.center;
      List<TargetEntry> sorted = new ArrayList<>(this.targets.values());
      sorted.sort(Comparator.comparingDouble(e -> e.center.distanceToSqr(ref)));
      for (int i = 0; i < sorted.size(); i++) {
         sorted.get(i).tier = (i < TIER0_LIMIT) ? 0 : ((i < TIER1_LIMIT) ? 1 : 2);
      }
   }

   private void captureMissingMeshes(ClientLevel level) {
      for (TargetEntry entry : this.targets.values()) {
         if (entry.synthetic || entry.tier > 1 || entry.mesh != null) {
            continue;
         }
         Entity e = level.getEntity(entry.entityId);
         if (e instanceof LivingEntity living) {
            boolean lightweight = (entry.tier >= 1) || (this.targets.size() > 24);
            entry.assignMesh(EntityMeshCapture.captureOrProxy(living, entry.width, entry.height, entry.entityId * 31L, lightweight));
         }
      }
   }

   private void distributeDarkVoxels(long seed) {
      int assigned = 0, pending = 0;
      for (TargetEntry e : this.targets.values()) {
         if (e.tier > 1) continue;
         if (e.darkVoxels.length == 0) pending++;
         else assigned += e.darkVoxels.length;
      }
      if (pending <= 0) return;
      int budget = Math.max(0, MAX_DARK_VOXELS - assigned);
      int per = Math.min(12, budget / pending);
      if (per <= 0) return;
      RandomSource r = RandomSource.create(seed);
      for (TargetEntry e : this.targets.values()) {
         if (e.tier <= 1 && e.darkVoxels.length == 0) {
            e.allocateDarkVoxels(r, per, this.scale);
         }
      }
   }

   private void triggerTargetErase(ClientLevel level, TargetEntry entry, int nowAge) {
      entry.impactAge = nowAge;
      if (!entry.synthetic && entry.tier <= 1) {
         Entity e = level.getEntity(entry.entityId);
         if (e instanceof LivingEntity living) {
            boolean lw = (entry.tier >= 1) || (this.targets.size() > 24);
            entry.assignMesh(EntityMeshCapture.captureOrProxy(living, entry.width, entry.height, entry.entityId * 31L + nowAge, lw));
         }
      }
      if (!entry.soundPlayed) {
         entry.soundPlayed = true;
         int stride = Math.max(1, (this.targets.size() + 7) / 8);
         if (entry.catalogIndex % stride == 0) {
            DimensionAcousticDirector.triggerVoidDominionRedact(entry.center, this.distanceFactor() * 0.85F, entry.seed01);
         }
      }
   }

   // ───────────────────────────── 时间轴曲线 ─────────────────────────────

   private float evalTick(float partialTick) {
      if (this.debugFrozenTick >= 0.0F) {
         return this.debugFrozenTick;
      }
      return this.age(partialTick);
   }

   private float presence(float t, float partialTick) {
      float in = FxMath.easeOutCubic(FxMath.window(t, 0.0F, 2.5F));
      float out = (this.debugFrozenTick >= 0.0F)
         ? 1.0F
         : (1.0F - FxMath.window(t, VoidDominionPattern.TOTAL_LIFETIME - 3.5F, VoidDominionPattern.TOTAL_LIFETIME));
      return in * out * this.cancelAlpha(partialTick);
   }

   private float outerRadius(float t) {
      if (t < VoidDominionPattern.EXPAND_END_TICK) {
         return this.radius * FxMath.easeOutCubic(FxMath.window(t, 0.0F, VoidDominionPattern.EXPAND_END_TICK));
      }
      return this.radius;
   }

   private float activeVoidRadius(float t) {
      if (t < VoidDominionPattern.SWEEP_START_TICK) return 0.0F;
      if (t < VoidDominionPattern.COLLAPSE_TICK) return VoidDominionPattern.frontRadius(t, this.radius);
      if (t < VoidDominionPattern.ZERO_SNAP_TICK - 1.5F) {
         return this.radius * (1.0F - FxMath.easeInCubic(FxMath.window(t, VoidDominionPattern.COLLAPSE_TICK, VoidDominionPattern.ZERO_SNAP_TICK - 1.5F)));
      }
      return 0.0F;
   }

   private float restoreRadius(float t) {
      if (t < VoidDominionPattern.RESTORE_START_TICK) return 0.0F;
      return this.radius * FxMath.easeInOutSine(FxMath.window(t, VoidDominionPattern.RESTORE_START_TICK, VoidDominionPattern.TOTAL_LIFETIME));
   }

   private int phaseIndex(float t) {
      if (t < VoidDominionPattern.EXPAND_END_TICK) return 0;
      if (t < VoidDominionPattern.SWEEP_START_TICK) return 1;
      if (t < VoidDominionPattern.COLLAPSE_TICK) return 2;
      if (t < VoidDominionPattern.RESTORE_START_TICK) return 3;
      return 4;
   }

   private static float monolithDeploy(float t) {
      float x = FxMath.window(t, 0.0F, 5.5F);
      float over = 1.0F + 0.24F * (float)Math.pow(1.0F - x, 2.0) * (float)Math.sin(x * 7.2F);
      return FxMath.easeOutCubic(x) * over;
   }

   private static float crtVSquish(float t) {
      if (t >= 74.6F) return 0.0F;
      return FxMath.easeInCubic(FxMath.window(t, 69.5F, 72.5F)) * (1.0F - FxMath.window(t, 74.0F, 74.6F));
   }

   private static float crtHSquish(float t) {
      if (t >= 74.6F) return 0.0F;
      return FxMath.easeInCubic(FxMath.window(t, 72.5F, 74.0F)) * (1.0F - FxMath.window(t, 74.0F, 74.6F));
   }

   private static float crtSnapFlash(float t) {
      if (t >= 75.4F) return 0.0F;
      return FxMath.envelope(FxMath.window(t, 72.9F, 75.4F), 0.36F, 0.50F);
   }

   // ───────────────────────────── Tick / 姿态 / 声学 / 粒子 ─────────────────────────────

   @Override
   public void tick(ClientLevel level) {
      int curAge = this.ageTicks();
      float t = this.evalTick(0.0F);
      float pres = this.presence(t, 0.0F);

      // 实时上报动态蓝图球壳至跨 SE 注册表
      if (pres > 0.01F) {
         TerminusBlueprintField.reportDomain(
            this.ownerId, this.center, this.outerRadius(t), this.activeVoidRadius(t), this.restoreRadius(t), pres, this.phaseIndex(t)
         );
         CloudSuppression.requestSuppress(4);
      }

      float distF = this.distanceFactor();
      if (distF > 0.04F && this.debugFrozenTick < 0.0F) {
         if (!this.audioOpenPlayed && curAge >= 0 && curAge < 8) {
            this.audioOpenPlayed = true;
            DimensionAcousticDirector.triggerVoidDominionOpen(this.center, distF);
            CameraShakeImpulse.INSTANCE.trigger("void_open", CameraShakeImpulse.Style.THUD, 0.65F * distF, 0.28F, 24.0F, 0.9F);
            if (this.isLocalCaster()) {
               TerminusPoseController.INSTANCE.triggerSkillPose(TerminusPoseController.ActionPose.VOID_DOMINION_CAST, 1.35F);
               TerminusFirstPersonHandDynamics.INSTANCE.kickDomainCast(0.90F);
            }
         }
         if (!this.audioCatalogPlayed && curAge >= VoidDominionPattern.EXPAND_END_TICK) {
            this.audioCatalogPlayed = true;
            DimensionAcousticDirector.triggerVoidDominionCatalog(this.center, distF);
         }
         if (!this.audioSweepPlayed && curAge >= VoidDominionPattern.SWEEP_START_TICK) {
            this.audioSweepPlayed = true;
            DimensionAcousticDirector.triggerVoidDominionSweep(this.center, distF);
            CameraShakeImpulse.INSTANCE.trigger("void_sweep", CameraShakeImpulse.Style.PULSE, 0.48F * distF, 0.22F, 30.0F, 0.75F);
         }
         if (!this.audioCollapsePlayed && curAge >= VoidDominionPattern.COLLAPSE_TICK) {
            this.audioCollapsePlayed = true;
            DimensionAcousticDirector.triggerVoidDominionCollapse(this.center, distF);
            CameraShakeImpulse.INSTANCE.trigger("void_collapse", CameraShakeImpulse.Style.LINEAR_SUSTAIN, 1.45F * distF, 0.62F, 48.0F, 1.9F);
         }
         if (!this.audioCrtPlayed && curAge >= VoidDominionPattern.ZERO_SNAP_TICK) {
            this.audioCrtPlayed = true;
            DimensionAcousticDirector.triggerVoidDominionCrtZero(this.center, distF, true);
            CameraShakeImpulse.INSTANCE.trigger("void_snap", CameraShakeImpulse.Style.THUD, 1.15F * distF, 0.26F, 28.0F, 1.5F);
            if (this.isLocalCaster()) {
               TerminusFirstPersonHandDynamics.INSTANCE.kickDomainSnap(1.0F);
            }
         }
         if (!this.audioRestorePlayed && curAge >= VoidDominionPattern.RESTORE_START_TICK) {
            this.audioRestorePlayed = true;
            DimensionAcousticDirector.triggerVoidDominionRestore(this.center, distF);
         }
      }

      // 持续 维度低通声场（4t 死寂拍期间交给 AudioSilencer）
      if (t < VoidDominionPattern.ZERO_SNAP_TICK && pres > 0.05F) {
         float inside = this.cameraInsideFactor(this.outerRadius(t));
         DimensionAcousticDirector.sustainVoidDominionField(Math.max(inside, distF * 0.35F), pres);
      }

      // 更新存活目标位置 & 推进调试/抵达删档
      int intT = (int)Math.floor(t);
      for (TargetEntry entry : this.targets.values()) {
         if (!entry.synthetic && this.activeIds.contains(entry.entityId)) {
            Entity e = level.getEntity(entry.entityId);
            if (e != null) {
               entry.foot = e.position();
               entry.width = Math.max(0.45F, e.getBbWidth());
               entry.height = Math.max(0.85F, e.getBbHeight());
               entry.center = entry.foot.add(0.0, entry.height * 0.5, 0.0);
               if (intT == VoidDominionPattern.EXPAND_END_TICK && entry.tier == 0 && e instanceof LivingEntity living) {
                  entry.assignMesh(EntityMeshCapture.captureOrProxy(living, entry.width, entry.height, entry.entityId * 31L, this.targets.size() > 24));
               }
            }
         }
         if (entry.impactAge < 0 && entry.eraseTick <= intT && intT <= VoidDominionPattern.COLLAPSE_TICK) {
            this.triggerTargetErase(level, entry, entry.eraseTick);
         }
      }
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      if (this.debugFrozenTick >= 0.0F) {
         return;
      }
      TerminusVoidParticleDirector.emitTick(this.ageTicks(), this.center, this.radius, this.scale, this.targets.values(), this.random, particles);
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      float t = this.evalTick(frame.partialTick);
      TerminusVoidParticleDirector.collectRibbons(frame, this.center, this.radius, this.scale, t, this.presence(t, frame.partialTick), ribbons);
   }

   @Override
   public void prepareWorldSlice(Vec3 cameraPos, float partialTicks) {
      float t = this.evalTick(partialTicks);
      float pres = this.presence(t, partialTicks);
      if (pres <= 0.01F || !TerminusConfigSnapshot.current().blueprintOverrideEnabled()) {
         return;
      }
      float frontR = (t >= VoidDominionPattern.SWEEP_START_TICK && t <= VoidDominionPattern.SWEEP_END_TICK + 1.5F)
         ? VoidDominionPattern.frontRadius(t, this.radius) : 0.0F;
      WorldSliceController.submitWorldBlueprint(
         this.center, this.outerRadius(t), this.activeVoidRadius(t), frontR, this.restoreRadius(t),
         pres, (float)this.phaseIndex(t), t * 0.05F, true
      );
   }

   // ───────────────────────────── 自定义 3D 几何（Stage 2a） ─────────────────────────────

   @Override
   public boolean hasCustomGeometry() {
      return true;
   }

   private void ensureBuilt(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (this.lastBuiltFrame == ctx.frameCounter()) {
         return;
      }
      this.lastBuiltFrame = ctx.frameCounter();
      float t = this.evalTick(frame.partialTick);
      float pres = this.presence(t, frame.partialTick);
      Vector3f centerRel = frame.rel(this.center);

      float vSq = crtVSquish(t);
      float hSq = crtHSquish(t);
      float collapseP = FxMath.window(t, VoidDominionPattern.COLLAPSE_TICK, VoidDominionPattern.ZERO_SNAP_TICK);
      float monoFade = (1.0F - FxMath.window(t, 73.6F, 74.8F)) * pres;
      float glowBoost = 0.25F + 0.45F * FxMath.window(t, VoidDominionPattern.SWEEP_START_TICK, VoidDominionPattern.COLLAPSE_TICK)
         + 0.75F * collapseP;

      float outerR = this.outerRadius(t);
      float voidR = this.activeVoidRadius(t);
      float frontR = (t >= VoidDominionPattern.SWEEP_START_TICK && t <= VoidDominionPattern.SWEEP_END_TICK + 1.5F)
         ? VoidDominionPattern.frontRadius(t, this.radius) : 0.0F;
      float restoreR = this.restoreRadius(t);
      int phaseIdx = this.phaseIndex(t);

      this.environmentBuilder.build(
         frame, this.center, this.radius, outerR, frontR, voidR, restoreR, this.lift, t, pres, vSq, phaseIdx
      );
      this.monolithBuilder.build(
         frame, centerRel, this.anchorRight, this.anchorUp, this.anchorFwd,
         this.scale, t, monoFade, monolithDeploy(t), Mth.clamp(glowBoost, 0.0F, 1.0F), vSq, hSq, collapseP
      );
      this.entityRenderer.build(
         frame, this.center, this.anchorRight, this.anchorUp,
         this.scale, t, pres, this.targets.values(), this.activeIds, EngineManager.renderFrameSeq()
      );
      this.redactionRenderer.build(
         frame, centerRel, this.anchorRight, this.anchorUp, this.anchorFwd,
         this.scale, t, pres, vSq, this.targets.values(), this.activeIds
      );
      if (this.diagInitLogged && this.diagFrameLogs < 4 && (this.diagFrameLogs == 0 || t >= 20.0F && this.diagFrameLogs == 1 || t >= 42.0F && this.diagFrameLogs == 2 || t >= 70.0F && this.diagFrameLogs == 3)) {
         this.diagFrameLogs++;
         float[] cuv = frame.screenUv(this.center);
         AnnihilationBladeEX.LOGGER.info(
            "[VoidDominion Diag] Fx.frame: id={} t={} pres={} deploy={} monoFade={} vSq={} hSq={} centerRel=({},{},{}) dist={} screenUv={} envSolid={} envWire={} monoSolid={} monoDial={} entSolid={} entLine={} redVerts={} shadersReady={} (body={} hdr={})",
            this.ownerId, Math.round(t * 100.0F) / 100.0F, Math.round(pres * 1000.0F) / 1000.0F,
            Math.round(monolithDeploy(t) * 1000.0F) / 1000.0F, Math.round(monoFade * 1000.0F) / 1000.0F,
            Math.round(vSq * 1000.0F) / 1000.0F, Math.round(hSq * 1000.0F) / 1000.0F,
            Math.round(centerRel.x * 100.0F) / 100.0F, Math.round(centerRel.y * 100.0F) / 100.0F, Math.round(centerRel.z * 100.0F) / 100.0F,
            Math.round(centerRel.length() * 100.0F) / 100.0F,
            cuv == null ? "null" : ("(" + Math.round(cuv[0] * 1000.0F) / 1000.0F + "," + Math.round(cuv[1] * 1000.0F) / 1000.0F + ")"),
            this.environmentBuilder.solidVertCount(), this.environmentBuilder.wireVertCount(),
            this.monolithBuilder.solidVertCount(), this.monolithBuilder.dialVertCount(),
            this.entityRenderer.solidVertCount(), this.entityRenderer.lineVertCount(),
            this.redactionRenderer.vertCount(), TerminusShaders.voidDominionReady(),
            TerminusShaders.voidMonolithBody != null, TerminusShaders.voidMonolithHdr != null
         );
      }
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureBuilt(frame, ctx);
      boolean drew = false;
      drew |= this.environmentBuilder.renderBody(frame, ctx);
      drew |= this.monolithBuilder.renderBody(frame, ctx);
      drew |= this.entityRenderer.renderBody(frame, ctx);
      drew |= this.redactionRenderer.renderBody(frame, ctx);
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureBuilt(frame, ctx);
      boolean drew = false;
      drew |= this.environmentBuilder.renderHdr(frame, ctx);
      drew |= this.monolithBuilder.renderHdr(frame, ctx);
      drew |= this.entityRenderer.renderHdr(frame, ctx);
      drew |= this.redactionRenderer.renderHdr(frame, ctx);
      return drew;
   }

   // ───────────────────────────── Stage 4 双输出场景通道（Track B 主轨） ─────────────────────────────

   @Override
   public void collectPasses(FxFrame frame, EngineQuality.Spec quality, List<EnginePass> out) {
      if (!TerminusShaders.voidDominionSceneReady()) {
         return;
      }
      float t = this.evalTick(frame.partialTick);
      float pres = this.presence(t, frame.partialTick);
      if (pres <= 0.002F) {
         return;
      }
      float outerR = this.outerRadius(t);
      float voidR = this.activeVoidRadius(t);
      float frontR = (t >= VoidDominionPattern.SWEEP_START_TICK && t <= VoidDominionPattern.SWEEP_END_TICK + 1.5F)
         ? VoidDominionPattern.frontRadius(t, this.radius) : 0.0F;
      float restoreR = this.restoreRadius(t);
      float phaseF = (float)this.phaseIndex(t);
      float trackA = WorldSliceController.isBlueprintTrackActive() ? 1.0F : 0.0F;
      float pulsePhase = (t >= VoidDominionPattern.EXPAND_END_TICK && t < VoidDominionPattern.SWEEP_START_TICK)
         ? ((t - VoidDominionPattern.EXPAND_END_TICK) / (float)(VoidDominionPattern.SWEEP_START_TICK - VoidDominionPattern.EXPAND_END_TICK))
         : 0.0F;

      // 模 16 相机小数坐标：彻底消除 1m / 2m / 4m / 16m 网格跳格！
      float camModX = (float)(frame.camera.x - 16.0 * Math.floor(frame.camera.x / 16.0));
      float camModY = (float)(frame.camera.y - 16.0 * Math.floor(frame.camera.y / 16.0));
      float camModZ = (float)(frame.camera.z - 16.0 * Math.floor(frame.camera.z / 16.0));

      float[] uvCenter = frame.screenUv(this.center);
      boolean visible = uvCenter != null;
      float cu = visible ? uvCenter[0] : 0.5F;
      float cv = visible ? uvCenter[1] : 0.5F;
      float vSq = crtVSquish(t);
      float hSq = crtHSquish(t);
      float snap = crtSnapFlash(t);
      float collapseP = FxMath.window(t, VoidDominionPattern.COLLAPSE_TICK, VoidDominionPattern.ZERO_SNAP_TICK);

      int stampCount = this.packGroundStamps(frame, t);
      Vector3f cRel = frame.rel(this.center);
      // CRT 压扁/归零瞬间解除球体裁剪框，保证全屏白炽横线与星芒不被裁切
      EnginePass.ScreenRect scissor = (vSq > 0.002F || snap > 0.002F)
         ? null
         : EnginePass.projectSphereRect(frame, this.center, outerR * 1.15F);

      out.add(new EnginePass(
         EnginePass.Kind.SCENE,
         () -> TerminusShaders.voidDominionScene,
         shader -> {
            shader.safeGetUniform("VoidDome").set(cRel.x, cRel.y, cRel.z, outerR);
            shader.safeGetUniform("VoidWave").set(pres, voidR, frontR, 0.58F);
            shader.safeGetUniform("VoidState").set(restoreR, phaseF, this.radius, trackA);
            shader.safeGetUniform("VoidCamMod").set(camModX, camModY, camModZ, pulsePhase);
            shader.safeGetUniform("VoidCrt").set(cu, cv, vSq, hSq);
            shader.safeGetUniform("VoidFx").set(snap, collapseP, visible ? 1.0F : 0.0F, (float)stampCount);
            shader.safeGetUniform("Stamps0").set(this.stampMat0);
            shader.safeGetUniform("Stamps1").set(this.stampMat1);
            shader.safeGetUniform("Stamps2").set(this.stampMat2);
            shader.safeGetUniform("Stamps3").set(this.stampMat3);
         },
         null,
         scissor
      ));
   }

   private int packGroundStamps(FxFrame frame, float t) {
      java.util.Arrays.fill(this.stampMat0, 0.0F);
      java.util.Arrays.fill(this.stampMat1, 0.0F);
      java.util.Arrays.fill(this.stampMat2, 0.0F);
      java.util.Arrays.fill(this.stampMat3, 0.0F);
      int count = 0;
      for (TargetEntry e : this.targets.values()) {
         if (count >= MAX_GROUND_STAMPS) break;
         if (e.impactAge < 0) continue;
         float elapsed = t - e.impactAge;
         if (elapsed < 0.0F || elapsed > 26.0F) continue;
         float fade = (1.0F - FxMath.window(elapsed, 16.0F, 26.0F));
         if (fade <= 0.005F) continue;
         float rad = Mth.clamp(e.width * 0.62F, 0.34F, 1.45F);
         Vector3f r = frame.rel(e.foot);
         float[] dst = (count < 4) ? this.stampMat0 : ((count < 8) ? this.stampMat1 : ((count < 12) ? this.stampMat2 : this.stampMat3));
         int o = (count & 3) * 4;
         dst[o] = r.x;
         dst[o + 1] = r.y;
         dst[o + 2] = r.z;
         dst[o + 3] = (float)Math.floor(rad * 100.0F) + Mth.clamp(fade, 0.0F, 0.995F);
         count++;
      }
      return count;
   }

   // ───────────────────────────── 光学与镜头（0 FOV 抽风，纯黑白无杂色） ─────────────────────────────

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      float t = this.evalTick(frame.partialTick);
      float pres = this.presence(t, frame.partialTick);
      float distF = this.distanceFactor();
      if (pres <= 0.01F || distF <= 0.02F) {
         return;
      }
      float inside = this.cameraInsideFactor(this.outerRadius(t));
      if (inside > 0.01F && t < VoidDominionPattern.RESTORE_START_TICK) {
         optics.addVignette(RGB_VIGNETTE_INK, 0.28F * inside * pres);
      }

      // 坍缩启动 3 拍纯黑白 12fps 冲击帧（SAFE 档自动锁黑底无闪变）
      if (t >= VoidDominionPattern.COLLAPSE_TICK && t < VoidDominionPattern.COLLAPSE_TICK + 5.2F) {
         float elapsedSec = (t - VoidDominionPattern.COLLAPSE_TICK) / 20.0F;
         float env = 1.0F - FxMath.window(t, VoidDominionPattern.COLLAPSE_TICK + 2.8F, VoidDominionPattern.COLLAPSE_TICK + 5.2F);
         optics.requestImpactFrame(ImpactFrameSequencer.Preset.VOID_REDACTION, elapsedSec, 0.85F * env * distF);
      }

      // CRT 归零横贯全屏零色散纯白变形水平星芒（0% 红蓝彩边！低全屏闪白守住纯黑 OLED 反差）
      float snap = crtSnapFlash(t);
      float vSq = crtVSquish(t);
      if (vSq > 0.35F || snap > 0.02F) {
         float streakS = Math.max(snap * 1.75F, FxMath.window(vSq, 0.35F, 1.0F) * 0.95F) * distF;
         optics.addMonochromeAnamorphicStreak(streakS, 1.15F);
      }
      if (snap > 0.20F) {
         optics.addFlash(RGB_FLASH_WHITE, 0.045F * snap * distF);
      }
   }

   @Override
   public Vec3 focus() {
      return this.center;
   }

   @Override
   public double cullDistance() {
      return this.radius + 196.0;
   }

   private boolean isLocalCaster() {
      LocalPlayer p = Minecraft.getInstance().player;
      return p != null && p.getId() == this.casterId;
   }

   private float distanceFactor() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) return 0.0F;
      float d = (float)mc.gameRenderer.getMainCamera().getPosition().distanceTo(this.center);
      return 1.0F - FxMath.window(d, this.radius + 8.0F, this.radius + 52.0F);
   }

   private float cameraInsideFactor(float curOuterR) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) return 0.0F;
      float d = (float)mc.gameRenderer.getMainCamera().getPosition().distanceTo(this.center);
      return 1.0F - FxMath.window(d, curOuterR * 0.88F, curOuterR * 1.04F);
   }
}
