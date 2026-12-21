package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.echo;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.CausalityCollapsePattern;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.TerminusEchoPattern;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.causal.TerminusCausalPoseHistory;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.causal.TerminusEntitySliceRenderer;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.causality.TerminusCausalityFx;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.causality.TerminusCausalityRiftRegistry;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.portal.TerminusSpatialPortalRenderer;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.pose.TerminusFirstPersonHandDynamics;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.visual.AnnihilationFxEvents;
import QWQ.QingYi.annihilationbladeex.render.FxTypes;
import QWQ.QingYi.annihilationbladeex.render.network.FxEventPacket;
import QWQ.QingYi.annihilationbladeex.render_engine.CameraShakeImpulse;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEffect;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEventPacket;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineHookRegistry;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineManager;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.audio.DimensionAcousticDirector;
import QWQ.QingYi.annihilationbladeex.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.MeshPlaneSlicer;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.RibbonParticles;
import com.mojang.blaze3d.vertex.PoseStack;
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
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
 * 湮灭之刃 SE 4「归墟回响·因果反噬」旗舰渲染调度器（电影级完全体）。
 * <p>
 * 100% 冷靛原画美学（0% 暖金）× 蓝图态纯黑瓷白 CAD × 零原版粒子：
 * <ul>
 *   <li>三层纵深薄膜干涉六芒偏折镜 + 弹性护翼 + 弹幕吞噬冲击环 + 12 碎镜片 GPU 晶尾；</li>
 *   <li>立体因果锁链 + 4 座空间折跃星环 + 双股 3D 螺旋丝带 + 跨 SE 裂痕因果光网；</li>
 *   <li>敌后真 3D 空间断面门 + 攻击者过去残影电丝/崩散 + 玩家持刀冷靛虚影与 3 帧穿斩叠影；</li>
 *   <li>三段式 3D 活体剖分与真实网格表面逐寸 GPU 五形态粒子化消散（260~320 枚）；</li>
 *   <li>完整 3 拍 12fps {@code ECHO_COUNTER} 冲击帧 + 保高光黑丝绒压暗 + 变形星芒 + 体积耶稣光 + 手部震颤 + Mixin 因果微颤。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusEchoV3Fx extends EngineEffect {
   private static final double SLICE_RANGE = 48.0;
   private static final double RIFT_LINK_RADIUS = 14.0;
   private static final Int2LongOpenHashMap STASIS_UNTIL_MS = new Int2LongOpenHashMap();

   public static final EngineHookRegistry.EntityStasisHook STASIS_HOOK = new EngineHookRegistry.EntityStasisHook() {
      @Override
      public String hookId() {
         return "terminus_echo_stasis";
      }

      @Override
      public boolean tryPushStasis(Entity entity, int renderFrameSeq, PoseStack poseStack) {
         if (entity == null || STASIS_UNTIL_MS.isEmpty()) {
            return false;
         }
         long until = STASIS_UNTIL_MS.getOrDefault(entity.getId(), Long.MIN_VALUE);
         long now = System.currentTimeMillis();
         if (until < now) {
            STASIS_UNTIL_MS.remove(entity.getId());
            return false;
         }
         float t = (now % 10000L) * 0.001F;
         float jx = Mth.sin(t * 95.0F + entity.getId() * 1.7F) * 0.026F;
         float jz = Mth.cos(t * 113.0F + entity.getId() * 2.3F) * 0.026F;
         poseStack.pushPose();
         poseStack.translate(jx, 0.0F, jz);
         return true;
      }
   };

   public static void clearStasis() {
      STASIS_UNTIL_MS.clear();
   }

   private final TerminusEchoNode node;
   private final RandomSource random;
   private final TerminusEchoMeshBuilder meshBuilder = new TerminusEchoMeshBuilder();
   private final TerminusEchoGhostRenderer ghostRenderer = new TerminusEchoGhostRenderer();
   private final TerminusEntitySliceRenderer sliceRenderer = new TerminusEntitySliceRenderer();
   private final TerminusSpatialPortalRenderer portalRenderer = new TerminusSpatialPortalRenderer();

   private int lastBuiltFrame = Integer.MIN_VALUE;
   private boolean deflectAudioPlayed;
   private boolean lockAudioPlayed;
   private boolean executeAudioPlayed;
   private boolean debugAutoExecute;
   private boolean debugForceBlueprint;

   public enum DebugMode {
      DEFLECT,
      COUNTER,
      PROJECTILE,
      LINKAGE,
      BLUEPRINT
   }

   public static TerminusEchoV3Fx createDebugShowcase(ClientLevel level, LocalPlayer player, DebugMode mode) {
      Vec3 look = TerminusEchoPattern.safeNormalize(player.getLookAngle(), new Vec3(0.0, 0.0, 1.0));
      Vec3 defenderCenter = player.position().add(0.0, player.getBbHeight() * 0.56, 0.0);
      Vec3 mirrorCenter = TerminusEchoPattern.resolveMirrorCenter(defenderCenter, look);
      Vec3 targetCenter = mirrorCenter.add(look.scale(6.2));
      boolean proj = mode == DebugMode.PROJECTILE;
      int kind = mode == DebugMode.DEFLECT ? AnnihilationFxEvents.ECHO_DEFLECT_ONLY : AnnihilationFxEvents.ECHO_START;
      int[] ids = new int[0];
      LivingEntity nearest = null;
      double bestD2 = 18.0 * 18.0;
      for (Entity e : level.entitiesForRendering()) {
         if (e instanceof LivingEntity living && e != player && living.isAlive()) {
            double d2 = living.position().distanceToSqr(targetCenter);
            if (d2 < bestD2) {
               bestD2 = d2;
               nearest = living;
            }
         }
      }
      if (nearest != null && mode != DebugMode.DEFLECT) {
         ids = new int[]{nearest.getId()};
         targetCenter = nearest.position().add(0.0, nearest.getBbHeight() * 0.56, 0.0);
      }
      Vec3 delta = mode == DebugMode.DEFLECT ? look : targetCenter.subtract(mirrorCenter);
      EngineEventPacket pkt = new FxEventPacket(
         FxTypes.TERMINUS_ECHO_V3,
         mirrorCenter,
         delta,
         12.0F,
         nearest != null ? Math.max(0.8F, nearest.getBbHeight()) : 1.85F,
         AnnihilationFxEvents.packEcho(kind, proj, 1.0),
         level.getGameTime() ^ 0x4543484FL,
         player.getId(),
         ids
      );
      TerminusEchoV3Fx fx = new TerminusEchoV3Fx(level, pkt);
      fx.debugAutoExecute = (mode != DebugMode.DEFLECT);
      fx.debugForceBlueprint = (mode == DebugMode.BLUEPRINT);
      if (mode == DebugMode.LINKAGE && fx.node.linkedRifts.isEmpty()) {
         Vec3 side = TerminusEchoNode.buildPlaneBasis(look)[0];
         fx.node.linkedRifts.add(new TerminusCausalityRiftRegistry.ActiveRiftSnapshot(
            targetCenter.add(side.scale(3.4)).add(0.0, 0.8, 0.0),
            new Vector3f(0.0F, 1.0F, 0.0F), new Vector3f(0.0F, 0.0F, 1.0F), new Vector3f(1.0F, 0.0F, 0.0F),
            2.4F, 1.0F, 0.3F
         ));
         fx.node.linkedRifts.add(new TerminusCausalityRiftRegistry.ActiveRiftSnapshot(
            targetCenter.subtract(side.scale(3.2)).add(0.0, 1.1, 0.0),
            new Vector3f(0.0F, 1.0F, 0.0F), new Vector3f(0.0F, 0.0F, 1.0F), new Vector3f(1.0F, 0.0F, 0.0F),
            2.2F, 1.0F, 0.3F
         ));
         fx.node.riftsQueried = true;
      }
      return fx;
   }

   public TerminusEchoV3Fx(ClientLevel level, EngineEventPacket packet) {
      super(TerminusEchoPattern.TOTAL_LIFETIME + 6);
      this.random = RandomSource.create(packet.seed() ^ 0x7E4C1B2AL);
      int kind = AnnihilationFxEvents.echoKind(packet.intParam());
      boolean proj = AnnihilationFxEvents.echoIsProjectile(packet.intParam());
      float vScale = AnnihilationFxEvents.echoVisualScale(packet.intParam());
      boolean deflectOnly = kind == AnnihilationFxEvents.ECHO_DEFLECT_ONLY;

      Vec3 mirrorPos = packet.origin();
      Vec3 dir = packet.direction();
      Vec3 norm;
      Vec3 tgtPos;
      if (kind == AnnihilationFxEvents.ECHO_EXECUTE) {
         norm = TerminusEchoPattern.safeNormalize(dir.scale(-1.0), new Vec3(0.0, 0.0, 1.0));
         tgtPos = packet.origin();
      } else if (deflectOnly) {
         this.lifetime = TerminusEchoPattern.DEFLECT_ONLY_LIFETIME + 4;
         norm = TerminusEchoPattern.safeNormalize(dir, new Vec3(0.0, 0.0, 1.0));
         tgtPos = mirrorPos.add(norm.scale(2.0));
      } else {
         tgtPos = dir.lengthSqr() > 1.0E-4 ? mirrorPos.add(dir) : mirrorPos.add(0.0, 0.0, 4.0);
         norm = TerminusEchoPattern.safeNormalize(dir, new Vec3(0.0, 0.0, 1.0));
      }

      this.node = new TerminusEchoNode(
         packet.casterId(), packet.seed(), vScale, proj, deflectOnly,
         kind != AnnihilationFxEvents.ECHO_EXECUTE, mirrorPos, norm, tgtPos
      );
      int[] ids = packet.entityIds();
      if (ids.length > 0) {
         this.node.targetEntityId = ids[0];
      }
      if (kind == AnnihilationFxEvents.ECHO_EXECUTE) {
         this.node.targetWidth = Math.max(0.6F, packet.radius());
         this.node.targetHeight = Math.max(0.8F, packet.scale());
         this.applyExecution(level, packet, this.age);
      } else if (!deflectOnly) {
         this.node.targetHeight = Math.max(0.8F, packet.scale());
         this.syncTrackedTarget(level);
         this.updateGhostPlacement();
      }
   }

   @Override
   public Vec3 focus() {
      return this.node.executed ? this.node.execCenter : this.node.mirrorCenter;
   }

   @Override
   public void onSustainedUpdate(ClientLevel level, EngineEventPacket packet) {
      int kind = AnnihilationFxEvents.echoKind(packet.intParam());
      if (kind == AnnihilationFxEvents.ECHO_EXECUTE && !this.node.executed) {
         this.applyExecution(level, packet, this.age);
      }
   }

   @Override
   public void onSustainedStop() {
      if (!this.node.executed && this.node.abortedAt < 0) {
         this.node.abortedAt = this.age;
         this.lifetime = Math.min(this.lifetime, this.age + TerminusEchoPattern.ABORT_FADE_TICKS);
      }
   }

   @Override
   public void tick(ClientLevel level) {
      if (level == null) {
         return;
      }
      float distFactor = computeDistFactor(this.node.mirrorCenter);
      if (!this.deflectAudioPlayed) {
         this.deflectAudioPlayed = true;
         DimensionAcousticDirector.triggerEchoDeflect(this.node.mirrorCenter, distFactor, this.node.projectileIntercepted);
         if (this.isLocalCaster()) {
            TerminusFirstPersonHandDynamics.INSTANCE.kickSlashRecoil(this.node.projectileIntercepted ? 0.55F : 0.35F);
         }
         if (distFactor > 0.10F) {
            CameraShakeImpulse.INSTANCE.trigger(
               "terminus_echo_deflect",
               CameraShakeImpulse.Style.PULSE,
               (this.node.projectileIntercepted ? 0.72F : 0.48F) * distFactor,
               0.18F,
               36.0F,
               0.92F
            );
         }
      }

      if (!this.node.deflectOnly && !this.node.executed && this.node.abortedAt < 0) {
         this.syncTrackedTarget(level);
         this.updateGhostPlacement();

         if (this.age >= TerminusEchoPattern.TRACE_START_TICK && !this.node.riftsQueried) {
            this.node.riftsQueried = true;
            if (TerminusConfigSnapshot.current().comboResonanceEnabled()) {
               TerminusCausalityRiftRegistry.queryNearby(
                  this.node.targetCenter, RIFT_LINK_RADIUS, TerminusEchoNode.MAX_LINKED_RIFTS, this.node.linkedRifts
               );
            }
         }
         if (this.age >= TerminusEchoPattern.GHOST_APPEAR_TICK && !this.node.attackerPastTried) {
            this.captureAttackerPastGhost(level);
         }
         if (this.age >= TerminusEchoPattern.LOCK_TICK) {
            if (!this.lockAudioPlayed) {
               this.lockAudioPlayed = true;
               DimensionAcousticDirector.triggerEchoTraceLock(this.node.targetCenter, computeDistFactor(this.node.targetCenter));
            }
            if (this.node.targetEntityId >= 0) {
               STASIS_UNTIL_MS.put(this.node.targetEntityId, System.currentTimeMillis() + 180L);
            }
         }
         if (this.debugAutoExecute && this.age >= TerminusEchoPattern.EXECUTE_TICK) {
            Vec3 slashDir = TerminusEchoPattern.safeNormalize(this.node.targetCenter.subtract(this.node.mirrorCenter), this.node.mirrorNormal);
            int[] ids = this.node.targetEntityId >= 0 ? new int[]{this.node.targetEntityId} : new int[0];
            this.applyExecution(level, new FxEventPacket(
               FxTypes.TERMINUS_ECHO_V3, this.node.targetCenter, slashDir,
               this.node.targetWidth, this.node.targetHeight,
               AnnihilationFxEvents.packEcho(AnnihilationFxEvents.ECHO_EXECUTE, this.node.projectileIntercepted, this.node.scale),
               this.node.seed, this.node.casterId, ids
            ), this.age);
         }
      }

      if (this.node.executed) {
         float dt = this.age - this.node.executeAge;
         if (this.node.targetSplitMesh != null && this.node.targetEntityId >= 0 && dt >= 0.0F && dt <= 26.0F) {
            TerminusEntitySliceRenderer.markEntitySuppressed(this.node.targetEntityId, EngineManager.renderFrameSeq() + 2);
         }
         // 空地调试沙盒同步联动：斩杀 10t 后在死亡原位生成一道真实 3D 因果坍缩时空裂痕演示完整连招
         if (this.debugAutoExecute && !this.node.postKillRiftSpawned && dt >= 10.0F) {
            this.node.postKillRiftSpawned = true;
            this.spawnDebugPostKillRift(level);
         }
         // 斩杀后持续感应新生成的时空裂痕（含服务端下发的真实反杀裂缝），将残余冷靛粒子虹吸旋入 4D 深渊！
         if (dt >= 9.0F && dt <= 24.0F && (this.age & 1) == 0) {
            this.node.linkedRifts.clear();
            if (TerminusConfigSnapshot.current().comboResonanceEnabled()) {
               TerminusCausalityRiftRegistry.queryNearby(
                  this.node.execCenter, RIFT_LINK_RADIUS, TerminusEchoNode.MAX_LINKED_RIFTS, this.node.linkedRifts
               );
            }
         }
      }

      super.tick(level);
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      if (particles == null || this.node.abortedAt >= 0) {
         return;
      }
      boolean bp = this.resolveBlueprintMix() > 0.5F;
      TerminusEchoParticleDirector.emitTickParticles(this.node, (float)this.age, bp, this.random, particles);
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      if (ribbons == null || this.node.abortedAt >= 0) {
         return;
      }
      boolean bp = this.resolveBlueprintMix() > 0.5F;
      TerminusEchoParticleDirector.collectFrameRibbons(frame, this.node, this.age(frame.partialTick), bp, ribbons);
   }

   @Override
   public void onRemoved() {
      if (this.node.targetEntityId >= 0) {
         STASIS_UNTIL_MS.remove(this.node.targetEntityId);
      }
      this.meshBuilder.destroy();
      this.ghostRenderer.destroy();
      this.sliceRenderer.destroy();
      this.portalRenderer.destroy();
      super.onRemoved();
   }

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      float ageF = this.age(frame.partialTick);
      boolean bp = this.resolveBlueprintMix() > 0.5F;
      int streakRgb = bp ? 0xF5FAFF : 0x32E6FF;
      int godRayRgb = bp ? 0xE6F2FF : 0x5CEEFF;

      // 1. 偏折镜初展体积光脉冲（0..6t）
      if (this.node.hasMirror && ageF < 6.0F) {
         float mEnv = (1.0F - ageF / 6.0F) * computeDistFactor(this.node.mirrorCenter);
         if (mEnv > 0.05F) {
            optics.addGodRaySource(frame, this.node.mirrorCenter, (this.node.projectileIntercepted ? 0.85F : 0.52F) * mEnv, 0.94F, godRayRgb);
            optics.addAnamorphicStreak(0.45F * mEnv, 1.35F, streakRgb);
         }
      }

      // 2. 因果反斩高潮光学（完整 3 拍 12fps 冲击帧 + 保高光黑丝绒压暗 + 变形星芒 + 体积耶稣光 + 色散）
      if (this.node.executed) {
         float dt = ageF - this.node.executeAge;
         float dist = computeDistFactor(this.node.execCenter);
         if (dt >= 0.0F && dt < 14.0F && dist > 0.08F) {
            // 完整 3 拍 12fps 冲击帧（修复此前只闪 1 帧的 Bug：每帧连续传入递增 elapsedSeconds！）
            if (dt < 5.0F) {
               float impFade = 1.0F - Mth.clamp((dt - 3.2F) / 1.8F, 0.0F, 1.0F);
               optics.requestImpactFrame(ImpactFrameSequencer.Preset.ECHO_COUNTER, dt * 0.05F, 0.92F * dist * impFade);
            }
            // 保高光黑丝绒压暗帷幕：令白昼下也能凸显极夜冷靛刀锋与雪白爆心
            float veilIn = Mth.clamp(dt / 0.8F, 0.0F, 1.0F);
            float veilOut = 1.0F - Mth.clamp((dt - 4.5F) / 7.5F, 0.0F, 1.0F);
            optics.addSelectiveDarkVeil(0.56F * dist * veilIn * veilOut);
            // 宽银幕水平变形星芒 & 爆心体积射线 & 瞬时色散
            float flashEnv = (float)Math.exp(-dt * 0.34F);
            optics.addAnamorphicStreak(1.25F * dist * flashEnv, 1.05F, streakRgb);
            optics.addGodRaySource(frame, this.node.execCenter, 1.05F * dist * flashEnv, 0.955F, godRayRgb);
            if (dt < 4.5F) {
               optics.addAberration(0.65F * dist * (1.0F - dt / 4.5F));
            }
         }
      }
   }

   @Nullable
   @Override
   public WorldCapture.Request worldCaptureRequest(FxFrame frame, EngineQuality.Spec quality) {
      if (quality == null || quality.captureFaceSize() <= 0) {
         return null;
      }
      Vec3 anchor = this.node.hasMirror ? this.node.mirrorCenter : this.node.execCenter;
      if (anchor.distanceToSqr(frame.camera) > 42.0 * 42.0) {
         return null;
      }
      return WorldCapture.Request.ambientMirror(anchor, 5.0F);
   }

   @Override
   public boolean hasCustomGeometry() {
      return TerminusShaders.echoReady();
   }

   @Override
   public boolean hasWarpGeometry() {
      return TerminusShaders.echoWarpReady() || TerminusShaders.dankongPortalReady();
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      boolean drew = false;
      if (this.portalRenderer.drawBody(frame, ctx)) drew = true;
      if (this.meshBuilder.drawBody(frame, ctx)) drew = true;
      if (this.ghostRenderer.drawBody(frame, ctx)) drew = true;
      if (this.sliceRenderer.drawBody(frame, ctx)) drew = true;
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      boolean drew = false;
      if (this.portalRenderer.drawHdr(frame, ctx)) drew = true;
      if (this.meshBuilder.drawHdr(frame, ctx)) drew = true;
      if (this.ghostRenderer.drawHdr(frame, ctx)) drew = true;
      if (this.sliceRenderer.drawHdr(frame, ctx)) drew = true;
      return drew;
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      boolean drew = false;
      if (this.portalRenderer.drawWarp(frame, ctx)) drew = true;
      if (this.meshBuilder.drawWarp(frame, ctx)) drew = true;
      return drew;
   }

   private void ensureFrameBuilt(FxFrame frame) {
      int frameSeq = EngineManager.renderFrameSeq();
      if (this.lastBuiltFrame == frameSeq) {
         return;
      }
      this.lastBuiltFrame = frameSeq;

      this.portalRenderer.beginFrame();
      this.meshBuilder.beginFrame();
      this.ghostRenderer.beginFrame();
      this.sliceRenderer.beginFrame();

      float ageF = this.age(frame.partialTick);
      float masterAlpha = this.resolveMasterAlpha(ageF);
      float phase = TerminusPhaseState.liberationPhase();
      float bp = this.resolveBlueprintMix();

      // 1. 敌后 真 3D 空间断面门（t = 5.5 .. executeAge + 7t，玩家冷靛虚影破门而出！）
      if (!this.node.deflectOnly && ageF >= TerminusEchoPattern.GHOST_APPEAR_TICK - 0.5F && TerminusShaders.dankongPortalReady()) {
         float slitEnd = this.node.executed ? this.node.executeAge + 7.5F : TerminusEchoPattern.EXECUTE_TICK + 4.0F;
         if (ageF < slitEnd) {
            float inOpen = Mth.clamp((ageF - (TerminusEchoPattern.GHOST_APPEAR_TICK - 0.5F)) / 2.0F, 0.0F, 1.0F);
            float outClose = 1.0F - Mth.clamp((ageF - (slitEnd - 4.0F)) / 4.0F, 0.0F, 1.0F);
            float open = inOpen * outClose;
            if (open > 0.015F) {
               Vec3 portalCenter = this.node.ghostStartFeet.add(0.0, this.node.ghostHeight * 0.56, 0.0);
               Vec3 pNorm = TerminusEchoPattern.safeNormalize(this.node.targetCenter.subtract(portalCenter), this.node.mirrorNormal);
               Vec3 portalBehind = portalCenter.subtract(pNorm.scale(0.42));
               // 穿斩前将 pulse 压至 0.03（禁用外圈独立浮空白线框 Part 2），仅在破门穿斩 3.2t 瞬间激发紧密空间剪切脉冲！
               float pulse = this.node.executed
                  ? Math.max(0.0F, 0.78F * (1.0F - Mth.clamp((ageF - this.node.executeAge) / 3.2F, 0.0F, 1.0F)))
                  : 0.03F;
               this.portalRenderer.addPortal(
                  frame, portalBehind,
                  new Vector3f((float)pNorm.x, (float)pNorm.y, (float)pNorm.z),
                  new Vector3f(0.0F, 1.0F, 0.0F),
                  0.56F * this.node.scale, 1.38F * this.node.scale,
                  open, pulse, (int)(Math.abs(this.node.seed) & 7L),
                  this.node.linkedRifts.isEmpty() ? 0.18F : 0.65F, bp, masterAlpha * outClose
               );
            }
         }
      }
      this.portalRenderer.uploadFrame();

      // 2. 三层偏折镜 + 因果主锁链/折跃星环/测绘锁印 + 太刀/星芒/动态扫掠刀弧
      this.meshBuilder.emitMirror(frame, this.node, ageF, phase, bp, masterAlpha);
      this.meshBuilder.emitChainsAndSeal(frame, this.node, ageF, phase, bp, masterAlpha);
      this.meshBuilder.emitBladeAndCounterSlash(frame, this.node, ageF, phase, bp, masterAlpha);

      // 3. 攻击者过去残影（t = 6 .. executeAge + 2.8t，穿斩后同步崩散化为冷紫晶屑）
      if (this.node.attackerPastMesh != null && this.node.attackerPastFeet != null
            && ageF >= TerminusEchoPattern.GHOST_APPEAR_TICK && ageF <= this.node.executeAge + 3.2F) {
         float fadeIn = Mth.clamp((ageF - TerminusEchoPattern.GHOST_APPEAR_TICK) / 2.0F, 0.0F, 1.0F);
         float erode = this.node.executed ? Mth.clamp((ageF - this.node.executeAge) / 3.0F, 0.0F, 1.0F) : 0.0F;
         float pAlpha = masterAlpha * fadeIn * (1.0F - erode) * 0.88F;
         this.ghostRenderer.addGhostMesh(frame, this.node.attackerPastMesh, this.node.attackerPastFeet, 0, phase, 0.75F, bp, erode, pAlpha);
      }

      // 4. 玩家冷靛居合虚影（含穿斩瞬间 3 帧延迟错落叠影！）
      if (!this.node.deflectOnly && ageF >= TerminusEchoPattern.GHOST_APPEAR_TICK) {
         if (!this.node.playerGhostTried) {
            this.capturePlayerGhostPose(Minecraft.getInstance().level);
         }
         float inA = Mth.clamp((ageF - TerminusEchoPattern.GHOST_APPEAR_TICK) / 2.2F, 0.0F, 1.0F);
         float erode = this.node.executed
            ? Mth.clamp((ageF - (this.node.executeAge + 6.0F)) / 14.0F, 0.0F, 1.0F)
            : 0.0F;
         float gAlpha = masterAlpha * inA * (1.0F - erode * 0.88F);
         if (this.node.executed && this.node.playerFinishMesh != null) {
            float post = ageF - this.node.executeAge;
            float dash = 1.0F - (float)Math.pow(1.0F - Mth.clamp(post / 2.2F, 0.0F, 1.0F), 3.0);
            Vec3 pos = this.node.ghostStartFeet.lerp(this.node.ghostEndFeet, dash);
            this.ghostRenderer.addGhostMesh(frame, this.node.playerFinishMesh, pos, 1, phase, 1.0F, bp, erode, gAlpha);

            // 穿斩瞬间 3 帧延迟错落残影叠影
            if (post >= 0.0F && post < 5.2F && this.node.playerReadyMesh != null) {
               float trailEnv = (1.0F - post / 5.2F) * 0.62F * masterAlpha;
               for (int i = 1; i <= 3; i++) {
                  float backT = Math.max(0.0F, post - i * 0.62F);
                  float k = 1.0F - (float)Math.pow(1.0F - Mth.clamp(backT / 2.2F, 0.0F, 1.0F), 3.0);
                  Vec3 tPos = this.node.ghostStartFeet.lerp(this.node.ghostEndFeet, k);
                  this.ghostRenderer.addGhostMesh(frame, this.node.playerReadyMesh, tPos, 0, phase, 0.85F, bp, 0.0F, trailEnv * (1.0F - i * 0.22F));
               }
            }
         } else if (this.node.playerReadyMesh != null) {
            this.ghostRenderer.addGhostMesh(frame, this.node.playerReadyMesh, this.node.ghostStartFeet, 1, phase, 0.55F, bp, 0.0F, gAlpha);
         }
      }

      // 5. 三段式 3D 活体平面剖分（0..2.4t 居合定格留缝 -> 2.4..9.5t 错位弹开 -> 5.5..24.5t 逐寸粒子化烧蚀）
      if (this.node.executed && this.node.targetSplitMesh != null && this.node.targetFeetPos != null) {
         float dt = ageF - this.node.executeAge;
         if (dt >= 0.0F && dt <= 25.0F) {
            float seamCharge = 1.0F - Mth.clamp((dt - 2.0F) / 5.0F, 0.0F, 1.0F);
            float splitP = dt < 2.2F ? 0.0F : Mth.clamp((dt - 2.2F) / 7.5F, 0.0F, 1.0F);
            float dissolveP = Mth.clamp((dt - 5.0F) / 18.5F, 0.0F, 1.0F);
            float linkage = this.node.linkedRifts.isEmpty() ? 0.35F : 0.85F;
            this.sliceRenderer.addSlicedTarget(
               frame, this.node.targetSplitMesh, this.node.targetSkinTex,
               this.node.targetFeetPos, this.node.sliceSlideDir,
               seamCharge, splitP, dissolveP, linkage, bp, masterAlpha * (1.0F - dissolveP)
            );
            this.sliceRenderer.uploadFrame();
         }
      }
   }

   private float resolveBlueprintMix() {
      boolean forced = this.debugForceBlueprint || TerminusPhaseState.debugPhaseMode() == TerminusPhaseState.DebugPhaseMode.BLUEPRINT;
      return QWQ.QingYi.annihilationbladeex.annihilation_blade.render.void_dominion.TerminusBlueprintField.sampleForEffect(this.focus(), forced);
   }

   private float resolveMasterAlpha(float ageF) {
      if (this.node.abortedAt >= 0) {
         float f = 1.0F - Mth.clamp((ageF - this.node.abortedAt) / TerminusEchoPattern.ABORT_FADE_TICKS, 0.0F, 1.0F);
         return f * f;
      }
      return 1.0F;
   }

   private void applyExecution(@Nullable ClientLevel level, EngineEventPacket packet, float ageF) {
      this.node.executed = true;
      this.node.executeAge = ageF;
      this.node.execCenter = packet.origin();
      this.node.targetCenter = packet.origin();
      this.node.slashDir = TerminusEchoPattern.safeNormalize(packet.direction(), new Vec3(0.0, 0.0, 1.0));
      Vec3[] basis = TerminusEchoNode.buildPlaneBasis(this.node.slashDir);
      this.node.slashNormal = basis[1].scale(0.80).add(basis[0].scale(0.60)).normalize();
      Vec3 side = TerminusEchoPattern.safeNormalize(this.node.slashDir.cross(this.node.slashNormal), new Vec3(1.0, 0.0, 0.0));
      this.node.slashAltDir = this.node.slashDir.scale(0.72).add(side.scale(0.69)).normalize();

      this.node.slashLength = Math.max(3.4F, Math.max(this.node.targetWidth, this.node.targetHeight) * 2.35F);
      double halfL = this.node.slashLength * 0.68;
      this.node.slashA = this.node.execCenter.subtract(this.node.slashDir.scale(halfL));
      this.node.slashB = this.node.execCenter.add(this.node.slashDir.scale(halfL));
      this.node.slashAltA = this.node.execCenter.subtract(this.node.slashAltDir.scale(halfL * 0.85));
      this.node.slashAltB = this.node.execCenter.add(this.node.slashAltDir.scale(halfL * 0.85));

      Vec3 gChest = TerminusEchoPattern.resolveGhostChest(this.node.execCenter, this.node.slashDir.scale(-1.0), this.node.targetWidth, this.node.seed);
      this.node.ghostStartFeet = gChest.subtract(0.0, this.node.ghostHeight * 0.56, 0.0);
      this.node.ghostEndFeet = this.node.execCenter.add(this.node.slashDir.scale(2.4)).subtract(0.0, this.node.ghostHeight * 0.56, 0.0);

      if (this.node.targetEntityId >= 0) {
         STASIS_UNTIL_MS.remove(this.node.targetEntityId);
      }

      if (!this.node.sliceAttempted && level != null) {
         this.node.sliceAttempted = true;
         Entity target = this.node.targetEntityId >= 0 ? level.getEntity(this.node.targetEntityId) : null;
         EntityMeshCapture.CapturedMesh mesh = null;
         Vec3 feetPos = null;
         if (target instanceof LivingEntity living
               && this.node.execCenter.distanceToSqr(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()) < SLICE_RANGE * SLICE_RANGE) {
            mesh = EntityMeshCapture.captureLiving(living, this.node.seed);
            feetPos = living.position();
         } else if (this.debugAutoExecute) {
            // 空地沙盒无实心生物时，生成真实立体代理靶体供完整测试「一刀两断 -> 逐寸 GPU 粒子化消散」
            mesh = EntityMeshCapture.captureOrProxy(null, this.node.targetWidth, this.node.targetHeight, this.node.seed);
            feetPos = this.node.execCenter.subtract(0.0, this.node.targetHeight * 0.52, 0.0);
         }
         if (mesh != null && mesh.triCount > 0 && feetPos != null) {
            this.node.targetSkinTex = mesh.textureLocation;
            this.node.targetSplitMesh = MeshPlaneSlicer.sliceThroughCentroid(
               mesh, (float)this.node.slashNormal.x, (float)this.node.slashNormal.y, (float)this.node.slashNormal.z
            );
            this.node.targetFeetPos = feetPos;
            this.node.sliceSlideDir = new Vector3f((float)side.x, 0.28F, (float)side.z).normalize();
            if (this.node.targetEntityId >= 0) {
               TerminusEntitySliceRenderer.markEntitySuppressed(this.node.targetEntityId, EngineManager.renderFrameSeq() + 26);
            }
         }
      }

      if (!this.executeAudioPlayed) {
         this.executeAudioPlayed = true;
         float dist = computeDistFactor(this.node.execCenter);
         boolean multi = !this.node.linkedRifts.isEmpty();
         DimensionAcousticDirector.triggerEchoCounterSlash(this.node.execCenter, dist, multi);
         if (this.isLocalCaster()) {
            TerminusFirstPersonHandDynamics.INSTANCE.kickSheatheSnap(multi ? 0.95F : 0.72F);
         }
         if (dist > 0.08F) {
            CameraShakeImpulse.INSTANCE.trigger(
               "terminus_echo_slash",
               CameraShakeImpulse.Style.CRISP_EXPLOSION,
               (multi ? 2.85F : 2.15F) * dist,
               0.48F,
               48.0F,
               3.00F
            );
         }
      }
   }

   private void spawnDebugPostKillRift(ClientLevel level) {
      Vec3 origin = this.node.execCenter;
      int[] packedXZ = new int[]{CausalityCollapsePattern.packXZ(origin, origin)};
      int[] packedYMeta = new int[]{CausalityCollapsePattern.packYMeta(origin, origin, Math.max(1.2F, this.node.targetHeight), 0)};
      EngineEventPacket riftPkt = new FxEventPacket(
         FxTypes.TERMINUS_CAUSALITY_COLLAPSE,
         origin,
         this.node.slashDir,
         12.0F,
         this.node.scale,
         AnnihilationFxEvents.packCausality(AnnihilationFxEvents.CAUSALITY_MODE_LINKED_SINGLE, 68),
         this.node.seed ^ 0x52494654L,
         this.node.casterId,
         packedXZ,
         packedYMeta
      );
      TerminusCausalityFx.acceptPacket(level, riftPkt);
   }

   private boolean isLocalCaster() {
      LocalPlayer local = Minecraft.getInstance().player;
      return local != null && local.getId() == this.node.casterId;
   }

   private void syncTrackedTarget(@Nullable ClientLevel level) {
      if (level == null || this.node.targetEntityId < 0) {
         return;
      }
      Entity e = level.getEntity(this.node.targetEntityId);
      if (e instanceof LivingEntity living && living.isAlive()) {
         this.node.targetWidth = Math.max(0.6F, living.getBbWidth());
         this.node.targetHeight = Math.max(0.8F, living.getBbHeight());
         this.node.targetCenter = living.position().add(0.0, this.node.targetHeight * 0.56, 0.0);
      }
   }

   private void updateGhostPlacement() {
      Vec3 traceDir = TerminusEchoPattern.safeNormalize(this.node.targetCenter.subtract(this.node.mirrorCenter), this.node.mirrorNormal);
      Vec3 gChest = TerminusEchoPattern.resolveGhostChest(this.node.targetCenter, traceDir, this.node.targetWidth, this.node.seed);
      this.node.ghostStartFeet = gChest.subtract(0.0, this.node.ghostHeight * 0.56, 0.0);
      this.node.ghostEndFeet = this.node.targetCenter.add(traceDir.scale(2.4)).subtract(0.0, this.node.ghostHeight * 0.56, 0.0);
   }

   private void captureAttackerPastGhost(@Nullable ClientLevel level) {
      this.node.attackerPastTried = true;
      if (level == null) {
         return;
      }
      Entity e = this.node.targetEntityId >= 0 ? level.getEntity(this.node.targetEntityId) : null;
      if (e instanceof LivingEntity living) {
         TerminusCausalPoseHistory.PoseSnapshot past = TerminusCausalPoseHistory.INSTANCE.sample(this.node.targetEntityId, 10);
         Vec3 pastFeet = past != null ? past.feetPos() : living.position().subtract(this.node.mirrorNormal.scale(0.65));
         if (pastFeet.distanceToSqr(living.position()) < 0.08) {
            pastFeet = living.position().subtract(this.node.mirrorNormal.scale(0.75));
         }
         EntityMeshCapture.CapturedMesh mesh = EntityMeshCapture.captureLiving(living, this.node.seed ^ 0x50415354L, true);
         if (mesh != null && mesh.triCount > 0) {
            this.node.attackerPastMesh = mesh;
            this.node.attackerPastFeet = pastFeet;
         }
      } else if (this.debugAutoExecute) {
         EntityMeshCapture.CapturedMesh proxy = EntityMeshCapture.captureOrProxy(null, this.node.targetWidth, this.node.targetHeight, this.node.seed ^ 0x50415354L, true);
         if (proxy != null && proxy.triCount > 0) {
            this.node.attackerPastMesh = proxy;
            this.node.attackerPastFeet = this.node.targetCenter.subtract(0.0, this.node.targetHeight * 0.52, 0.0).subtract(this.node.mirrorNormal.scale(0.85));
         }
      }
   }

   private void capturePlayerGhostPose(@Nullable ClientLevel level) {
      this.node.playerGhostTried = true;
      if (level == null) {
         return;
      }
      Entity caster = level.getEntity(this.node.casterId);
      if (!(caster instanceof AbstractClientPlayer player)) {
         return;
      }
      this.node.ghostHeight = Math.max(1.45F, player.getBbHeight());
      Vec3 look = TerminusEchoPattern.safeNormalize(this.node.targetCenter.subtract(this.node.ghostStartFeet), new Vec3(0.0, 0.0, 1.0));
      float yaw = (float)(Math.atan2(-look.x, look.z) * (180.0 / Math.PI));
      this.node.playerReadyMesh = EntityMeshCapture.capturePlayerIaidoPose(
         player, yaw, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, false, 0.35F, 0.0F, this.node.seed ^ 0x52454144L
      );
      this.node.playerFinishMesh = EntityMeshCapture.capturePlayerIaidoPose(
         player, yaw, 0.0F, 0.0F, 0.25F, 0.4F, 0.85F, false, 0.55F, 1.35F, this.node.seed ^ 0x46494E49L
      );
   }

   private static float computeDistFactor(Vec3 pos) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
         return 0.0F;
      }
      double d = mc.gameRenderer.getMainCamera().getPosition().distanceTo(pos);
      return Mth.clamp(1.0F - (float)(d / 56.0), 0.0F, 1.0F);
   }
}
