package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.spatial_fracture;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.SpatialFracturePattern;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.causal.TerminusEntitySliceRenderer;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.judgement.TerminusJudgementSliceRenderer;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.tesseract.TesseractWorldSnapshot;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.void_dominion.TerminusBlueprintField;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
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
import QWQ.QingYi.annihilationbladeex.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.RibbonParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.world.WorldSliceController;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃终极 SA「空间破碎·万象裂隙」实景 × 过场旗舰调度器。
 * <p>
 * 严格锁步 {@link SpatialFracturePattern} 双端权威 600t（30.00s）时间轴：
 * <ul>
 *   <li><b>0 ~ 56t（Prologue 实景破界）</b>：厚壁 8 角斜切倒角双黑曜蓝钢炮环 + 4 组棱晶卡钳 + 6 道螺旋导轨 + 暗芯主光束；
 *       自动为本机施法者拉起 22.80s 六幕电影过场（{@code EPIC_HYBRID} / {@code SPACE_ONLY}），并全程预热 3×2 真实战场 {@link WorldCapture}；</li>
 *   <li><b>旁观者 & {@code OFF} 纯实景档</b>：完整享受实景双环炮、天空碎裂镜穹、10 道次元之花暗芯巨弧、三次空间潮汐聚敌脉冲与终极爆轰；</li>
 *   <li><b>456 ~ 600t（实景回归高潮与终焉清算）</b>：天空碎裂镜穹 + 双轨多块地形刚体错位（Track A 原版区块 + Track B 8 板块 Voronoi）
 *       + 6 条非共点碎镜切屏（彻底消灭图 5 蜘蛛腿黑棍）+ 520t 3D 活体预抓拍 + 524t 6 块真皮肤凌迟碎解（常规怪零红尸 / Boss 保原版演出）
 *       + 音速延迟爆轰 + 零歪头绵长脆震 + 576t 无缝交接 30s 独立空间余韵；</li>
 *   <li><b>四环境物理探测</b>：自动区分露天主世界 / 地下密闭洞窟 / 下界岩顶洞穴 / 末地虚空岛，自适应调整炮口净空与天空镜穹策略。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusSpatialFractureFx extends EngineEffect {
   public enum EnvProfile {
      OVERWORLD_OPEN,
      CAVE_ENCLOSED,
      NETHER_CAVERN,
      END_VOID
   }

   public enum DebugMode {
      FULL,
      OFF,
      AFTERMATH,
      CAVE,
      NETHER,
      END,
      BLUEPRINT
   }

   private static final List<TerminusSpatialFractureFx> LIVE_INSTANCES = new ArrayList<>(4);

   private final Vec3 impactCenter;
   private final double groundY;
   private final Vec3 ring1Pos;
   private final Vec3 ring2Pos;
   private final Vector3f axisU;
   private final Vector3f axisV;
   private final Vector3f axisN;
   private final float radius;
   private final float visualScale;
   private final int casterId;
   private final long seed;
   private final float seed01;
   private final RandomSource rng;
   private final EnvProfile envProfile;
   private final float ceilingClearance;

   private final TerminusSpatialFractureMeshBuilder meshBuilder = new TerminusSpatialFractureMeshBuilder();
   private final TerminusJudgementSliceRenderer sliceRenderer = new TerminusJudgementSliceRenderer();
   private final List<CapturedVictim> capturedVictims = new ArrayList<>(24);
   private final List<TerminusJudgementSliceRenderer.MultiSliceMesh> slicedVictims = new ArrayList<>(24);
   private final List<Integer> suppressedEntityIds = new ArrayList<>(48);
   private final List<Vec3> remoteShatterPositions = new ArrayList<>(64);

   private boolean debugForceBlueprint;
   private boolean debugForceOffMode;
   private boolean cutsceneLaunched;
   private boolean aftermathSpawned;
   private boolean detonated;
   private int detonateTick = SpatialFracturePattern.DETONATE_TICK;
   private int lastBuiltFrame = Integer.MIN_VALUE;
   private int lastSliceBuiltFrame = Integer.MIN_VALUE;
   private float cachedBpMix;
   private float pulseBoost;
   private int audioCueMask;
   private int delayedBoomTicks = -1;
   private float delayedBoomAtt;

   private static final class CapturedVictim {
      final int entityId;
      final boolean preserveBoss;
      final Vec3 feetPos;
      final EntityMeshCapture.CapturedMesh mesh;
      @Nullable final net.minecraft.resources.ResourceLocation skinTex;
      final float yawOffset;

      CapturedVictim(int entityId, boolean preserveBoss, Vec3 feetPos, EntityMeshCapture.CapturedMesh mesh, float yawOffset) {
         this.entityId = entityId;
         this.preserveBoss = preserveBoss;
         this.feetPos = feetPos;
         this.mesh = mesh;
         this.skinTex = mesh.textureLocation;
         this.yawOffset = yawOffset;
      }
   }

   public TerminusSpatialFractureFx(ClientLevel level, EngineEventPacket packet) {
      this(level, packet, null, false, false);
   }

   private TerminusSpatialFractureFx(
      ClientLevel level,
      EngineEventPacket packet,
      @Nullable EnvProfile envOverride,
      boolean forceOffMode,
      boolean forceBlueprint
   ) {
      super(SpatialFracturePattern.TOTAL_LIFETIME);
      this.impactCenter = packet.origin();
      this.radius = Mth.clamp(packet.radius(), 16.0F, 128.0F);
      this.visualScale = SpatialFracturePattern.unpackVisualScale(packet.intParam(), packet.scale());
      this.casterId = packet.casterId();
      this.seed = packet.seed();
      this.seed01 = (float)((this.seed & 0xFFFFL) / 65535.0);
      this.rng = RandomSource.create(this.seed ^ 0x5350415449414C33L);
      this.debugForceOffMode = forceOffMode;
      this.debugForceBlueprint = forceBlueprint;

      // 探测地面高度与四环境净空
      this.groundY = probeGroundY(level, this.impactCenter);
      float probedCeiling = probeCeilingClearance(level, this.impactCenter);
      this.envProfile = envOverride != null ? envOverride : detectEnvironment(level, this.impactCenter, probedCeiling);
      this.ceilingClearance = switch (this.envProfile) {
         case CAVE_ENCLOSED -> Math.min(probedCeiling, 7.5F);
         case NETHER_CAVERN -> Math.min(probedCeiling, 16.0F);
         case END_VOID -> 64.0F;
         case OVERWORLD_OPEN -> Math.max(probedCeiling, 32.0F);
      };

      // 构造炮口主轴与施法锚点：露天时略微高仰斜射（俯冲打击感极强），密闭洞窟/下界压低仰角严防穿顶
      Vec3 rawLook = packet.direction();
      Vec3 horiz = new Vec3(rawLook.x, 0.0, rawLook.z);
      if (horiz.lengthSqr() < 1.0E-5) {
         horiz = new Vec3(0.0, 0.0, 1.0);
      } else {
         horiz = horiz.normalize();
      }
      Vec3 casterPos = resolveCasterPos(level, this.casterId, this.impactCenter.subtract(horiz.scale(14.0)));
      double elevLift = (this.envProfile == EnvProfile.CAVE_ENCLOSED) ? Math.min(2.6, Math.max(1.2, this.ceilingClearance * 0.35))
         : (this.envProfile == EnvProfile.NETHER_CAVERN ? 4.2 : 6.4);
      Vec3 cannonOrigin = casterPos.add(horiz.scale(3.6 * this.visualScale)).add(0.0, elevLift, 0.0);
      Vec3 toImpact = this.impactCenter.subtract(cannonOrigin);
      if (toImpact.lengthSqr() < 4.0) {
         toImpact = horiz.scale(12.0).add(0.0, -elevLift * 0.6, 0.0);
      }
      Vec3 dir = toImpact.normalize();
      this.ring1Pos = cannonOrigin;
      this.ring2Pos = cannonOrigin.add(dir.scale(3.2 * this.visualScale));

      this.axisN = new Vector3f((float)dir.x, (float)dir.y, (float)dir.z).normalize();
      Vector3f upRef = Math.abs(this.axisN.y) > 0.92F ? new Vector3f(1.0F, 0.0F, 0.0F) : new Vector3f(0.0F, 1.0F, 0.0F);
      this.axisU = new Vector3f(upRef).cross(this.axisN).normalize();
      this.axisV = new Vector3f(this.axisN).cross(this.axisU).normalize();

      LIVE_INSTANCES.removeIf(EngineEffect::finished);
      LIVE_INSTANCES.add(this);

      this.tryLaunchCutsceneIfLocalCaster(casterPos);
   }

   /** 供 {@code /terminus debug test spatial_fracture <mode>} 一键拉起全流程或环境特化预览。 */
   public static TerminusSpatialFractureFx createDebugShowcase(ClientLevel level, LocalPlayer player, DebugMode mode) {
      Vec3 look = player.getLookAngle().lengthSqr() > 1.0E-5 ? player.getLookAngle().normalize() : new Vec3(0.0, 0.0, 1.0);
      Vec3 horiz = new Vec3(look.x, 0.0, look.z);
      if (horiz.lengthSqr() < 1.0E-5) {
         horiz = new Vec3(0.0, 0.0, 1.0);
      } else {
         horiz = horiz.normalize();
      }
      Vec3 targetCenter = player.position().add(horiz.scale(14.0)).add(0.0, 1.0, 0.0);
      long castSeed = level.getGameTime() ^ 0x53413330L;

      if (mode == DebugMode.AFTERMATH) {
         double gY = probeGroundY(level, targetCenter);
         TerminusSpatialAftermathFx.spawn(targetCenter, gY, 64.0F, 1.0F, castSeed, true, false, 30.0F);
         // 返回一个极短壳体用于命令统一回执，真正演出由独立 Aftermath 接管
         EngineEventPacket dummy = new FxEventPacket(
            FxTypes.TERMINUS_SPATIAL_FRACTURE, targetCenter, horiz, 64.0F, 1.0F,
            SpatialFracturePattern.packIntParam(SpatialFracturePattern.KIND_START, 12, 1.0F),
            castSeed, player.getId(), new int[0]
         );
         TerminusSpatialFractureFx stub = new TerminusSpatialFractureFx(level, dummy, EnvProfile.OVERWORLD_OPEN, true, false);
         stub.age = SpatialFracturePattern.TOTAL_LIFETIME - 2;
         stub.aftermathSpawned = true;
         return stub;
      }

      EnvProfile envOverride = switch (mode) {
         case CAVE -> EnvProfile.CAVE_ENCLOSED;
         case NETHER -> EnvProfile.NETHER_CAVERN;
         case END -> EnvProfile.END_VOID;
         default -> null;
      };
      boolean forceOff = (mode == DebugMode.OFF || mode == DebugMode.CAVE || mode == DebugMode.NETHER || mode == DebugMode.END);
      boolean forceBp = (mode == DebugMode.BLUEPRINT);

      EngineEventPacket pkt = new FxEventPacket(
         FxTypes.TERMINUS_SPATIAL_FRACTURE, targetCenter, horiz, 64.0F, 1.0F,
         SpatialFracturePattern.packIntParam(SpatialFracturePattern.KIND_START, 24, 1.0F),
         castSeed, player.getId(), new int[0]
      );
      return new TerminusSpatialFractureFx(level, pkt, envOverride, forceOff, forceBp);
   }

   public static void clearLiveRegistry() {
      LIVE_INSTANCES.clear();
   }

   public static int activeLiveCount() {
      LIVE_INSTANCES.removeIf(EngineEffect::finished);
      return LIVE_INSTANCES.size();
   }

   public boolean alive() {
      return !this.finished();
   }

   public float storyAge(float partialTick) {
      return this.age(partialTick);
   }

   private void tryLaunchCutsceneIfLocalCaster(Vec3 casterPos) {
      if (this.cutsceneLaunched || this.debugForceOffMode || this.age >= SpatialFracturePattern.CUTSCENE_END_TICK) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.player == null || mc.player.getId() != this.casterId) {
         return;
      }
      ModConfig.TerminusSaCinematicMode cfgMode = TerminusConfigSnapshot.current().saCinematicMode();
      if (cfgMode == ModConfig.TerminusSaCinematicMode.OFF) {
         return;
      }
      this.cutsceneLaunched = true;
      Vec3 beamDir = new Vec3(this.axisN.x, this.axisN.y, this.axisN.z);
      boolean enclosed = (this.envProfile == EnvProfile.CAVE_ENCLOSED || this.envProfile == EnvProfile.NETHER_CAVERN);
      TerminusCutsceneController.INSTANCE.startLiveForSa(
         this, cfgMode, this.casterId, casterPos, this.impactCenter, beamDir, this.ceilingClearance, enclosed, this.seed
      );
   }

   @Override
   public void onSustainedUpdate(ClientLevel level, EngineEventPacket packet) {
      int kind = SpatialFracturePattern.unpackKind(packet.intParam());
      switch (kind) {
         case SpatialFracturePattern.KIND_PULSE -> {
            this.pulseBoost = 1.0F;
            float att = this.distanceAttenuation();
            if (!this.isCutsceneCoveringWorld() && att > 0.12F) {
               CameraShakeImpulse.INSTANCE.trigger("terminus_sa_pulse", CameraShakeImpulse.Style.PULSE, 0.95F * att, 0.35F, 36.0F, 1.4F);
            }
         }
         case SpatialFracturePattern.KIND_PRECAPTURE -> this.handlePrecapture(level, packet.entityIds(), packet.targetTicks());
         case SpatialFracturePattern.KIND_DETONATE -> this.handleDetonate(level, packet.entityIds());
         default -> {
         }
      }
   }

   @Override
   public void onSustainedResync(int elapsed, int duration) {
      if (elapsed >= SpatialFracturePattern.BEAM_FIRE_TICK) {
         // 快进越过序幕炮口/碎屏/配乐拍点时屏蔽已过期的音效触发位，避免跳过瞬间补放旧音效
         this.audioCueMask |= 1 | 2 | 4 | 8 | 16;
      }
      if (elapsed >= SpatialFracturePattern.SILENCE_START_TICK) {
         // 避免 ESC 恢复声音后立即重新触发静音，保留 5t 缓冲后在 524t 直接爆发超新星与伤害
         this.audioCueMask |= 32;
      }
   }

   @Override
   public void onSustainedStop() {
      // 若已被服务端在引爆前强行中断（施法者死亡/断线），仅本地平滑淡出并退出过场，不回发跳过请求
      if (!this.detonated && this.age < SpatialFracturePattern.DETONATE_TICK - 2) {
         this.beginCancelFade(14);
         if (TerminusCutsceneController.INSTANCE.isActive()) {
            TerminusCutsceneController.INSTANCE.skipLocally();
         }
      }
   }

   private void handlePrecapture(ClientLevel level, int[] ids, int[] packedMeta) {
      if (ids == null || ids.length == 0) {
         return;
      }
      this.capturedVictims.clear();
      int capLimit = Math.min(ids.length, SpatialFracturePattern.MAX_SHATTER_VICTIMS);
      for (int i = 0; i < capLimit; i++) {
         int eid = ids[i];
         boolean preserveBoss = (packedMeta != null && i < packedMeta.length) && SpatialFracturePattern.unpackVictimIsBoss(packedMeta[i]);
         Entity e = level.getEntity(eid);
         if (e instanceof LivingEntity living && !preserveBoss) {
            EntityMeshCapture.CapturedMesh mesh = EntityMeshCapture.captureLiving(living, this.seed ^ (eid * 31L));
            if (mesh != null && mesh.triCount > 0) {
               this.capturedVictims.add(new CapturedVictim(eid, false, living.position(), mesh, (float)Math.toRadians(living.getYRot())));
            }
         }
      }
   }

   private void handleDetonate(ClientLevel level, int[] executedIds) {
      if (this.detonated) {
         return;
      }
      this.detonated = true;
      this.detonateTick = this.age;
      this.slicedVictims.clear();
      this.suppressedEntityIds.clear();

      int frameSeq = EngineManager.renderFrameSeq();
      for (int i = 0; i < this.capturedVictims.size(); i++) {
         CapturedVictim v = this.capturedVictims.get(i);
         if (v.preserveBoss) {
            continue;
         }
         TerminusJudgementSliceRenderer.MultiSliceMesh sliced = TerminusJudgementSliceRenderer.sliceIntoChunks(
            v.mesh, v.feetPos, v.skinTex, v.yawOffset, this.rng
         );
         this.slicedVictims.add(sliced);
         if (v.entityId >= 0) {
            this.suppressedEntityIds.add(v.entityId);
            TerminusEntitySliceRenderer.markEntitySuppressed(v.entityId, frameSeq + 30);
         }
      }
      // 对未被预抓拍到但同步回报的常规目标同样静默其红色倒地原版尸体，并记录其真实坐标爆发局域空间碎裂粒子！
      this.remoteShatterPositions.clear();
      if (executedIds != null) {
         for (int eid : executedIds) {
            if (eid >= 0) {
               Entity e = level.getEntity(eid);
               if (e != null) {
                  this.remoteShatterPositions.add(e.position().add(0.0, e.getBbHeight() * 0.5, 0.0));
                  if (!this.suppressedEntityIds.contains(eid) && e.getBbHeight() < 3.6F) {
                     this.suppressedEntityIds.add(eid);
                     TerminusEntitySliceRenderer.markEntitySuppressed(eid, frameSeq + 24);
                  }
               }
            }
         }
      }

      // 音速延迟物理爆轰：近距 0t 瞬爆，远距按距离延迟 1~6t 轰至耳膜
      Minecraft mc = Minecraft.getInstance();
      double dist = (mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null)
         ? mc.gameRenderer.getMainCamera().getPosition().distanceTo(this.impactCenter) : 12.0;
      float att = Mth.clamp((float)(1.0 - dist / 110.0), 0.0F, 1.0F);
      this.delayedBoomTicks = Mth.clamp((int)Math.round(dist / 22.0), 0, 6);
      this.delayedBoomAtt = att;
      if (this.delayedBoomTicks == 0) {
         this.fireDetonationAudioAndShake(att);
         this.delayedBoomTicks = -1;
      }
   }

   private void fireDetonationAudioAndShake(float att) {
      TerminusSpatialAudioDirector.playSupernovaBoom(this.impactCenter, att);
      if (att > 0.08F) {
         // 绵长线性脆震 + 0 roll 防晕 + 0 FOV 抽风
         CameraShakeImpulse.INSTANCE.trigger("terminus_sa_detonate",
            CameraShakeImpulse.Style.LINEAR_SUSTAIN, 3.6F * att, 1.85F, 52.0F, 4.8F);
         CameraShakeImpulse.INSTANCE.trigger("terminus_sa_thud",
            CameraShakeImpulse.Style.THUD, 2.2F * att, 0.42F, 24.0F, 2.8F);
      }
   }

   @Override
   public Vec3 focus() {
      return this.impactCenter;
   }

   @Override
   public double cullDistance() {
      return 320.0;
   }

   @Override
   public float skyBudgetWeight() {
      return this.usesShatteredSkyDome() ? 1.0F : 0.0F;
   }

   private boolean usesShatteredSkyDome() {
      return this.envProfile == EnvProfile.OVERWORLD_OPEN || this.envProfile == EnvProfile.END_VOID;
   }

   private boolean isCutsceneCoveringWorld() {
      TerminusCutsceneController.FrameSnapshot snap = TerminusCutsceneController.INSTANCE.latestSnapshot();
      return snap != null && snap.active() && snap.opacity() > 0.94F;
   }

   @Override
   public void tick(ClientLevel level) {
      this.pulseBoost *= 0.88F;
      float att = this.distanceAttenuation();

      // 在 Prologue 尾段至整个 Act I 镜面裂谷期间（48 ~ 146t），零区块重绘开销保活已抓好的 3×2 WorldCapture 图集，
      // 彻底根除 63t 时 tickIdle 清空 validThisFrame 导致 Act I 退化为无快照兜底的问题！
      if (this.age >= 48 && this.age <= 146 && !this.isCancelling()) {
         WorldCapture.INSTANCE.keepAlive();
      }

      // 保持被处决活体在 25t 碎解窗口内 100% 静默（0 红尸闪烁）
      if (this.detonated && !this.suppressedEntityIds.isEmpty()) {
         int post = this.age - this.detonateTick;
         if (post >= 0 && post < 28) {
            int seq = EngineManager.renderFrameSeq();
            for (int i = 0; i < this.suppressedEntityIds.size(); i++) {
               TerminusEntitySliceRenderer.markEntitySuppressed(this.suppressedEntityIds.get(i), seq + 4);
            }
         }
      }

      // 音速延迟爆轰落拍
      if (this.delayedBoomTicks > 0) {
         this.delayedBoomTicks--;
         if (this.delayedBoomTicks == 0) {
            this.fireDetonationAudioAndShake(this.delayedBoomAtt);
            this.delayedBoomTicks = -1;
         }
      }

      // 权威节拍音效与震屏（单人 / 多人旁观 / OFF 档完全同步；本机 SPACE_ONLY 跳过前 2.3s 实景炮口音效并在 46t 零偏差启动主配乐）
      if (!this.isCancelling()) {
         boolean spaceOnlyCaster = TerminusCutsceneController.INSTANCE.isLiveSpaceOnlyFor(this);
         if (this.age == 0 && (this.audioCueMask & 1) == 0) {
            this.audioCueMask |= 1;
            if (spaceOnlyCaster) {
               TerminusSpatialAudioDirector.playSpaceOnlyEntry(this.impactCenter, att);
            } else {
               TerminusSpatialAudioDirector.playRingOpen(this.ring1Pos, false, att);
            }
         }
         if (this.age == SpatialFracturePattern.RING2_OPEN_START && (this.audioCueMask & 2) == 0) {
            this.audioCueMask |= 2;
            if (!spaceOnlyCaster) {
               TerminusSpatialAudioDirector.playRingOpen(this.ring2Pos, true, att);
            }
         }
         if (this.age == SpatialFracturePattern.COMPRESS_START && (this.audioCueMask & 4) == 0) {
            this.audioCueMask |= 4;
            if (!spaceOnlyCaster) {
               TerminusSpatialAudioDirector.playChargeCompress(this.ring2Pos, att);
            }
         }
         if (this.age == SpatialFracturePattern.BEAM_FIRE_TICK && (this.audioCueMask & 8) == 0) {
            this.audioCueMask |= 8;
            if (!spaceOnlyCaster) {
               TerminusSpatialAudioDirector.playBeamFire(this.ring2Pos, att);
               if (att > 0.1F) {
                  CameraShakeImpulse.INSTANCE.trigger("terminus_sa_beam", CameraShakeImpulse.Style.CRISP_EXPLOSION, 1.85F * att, 0.52F, 48.0F, 2.4F);
               }
            }
         }
         if (this.age == SpatialFracturePattern.BEAM_HIT_TICK && (this.audioCueMask & 16) == 0) {
            this.audioCueMask |= 16;
            boolean startScore = this.cutsceneLaunched && TerminusCutsceneController.INSTANCE.isActive();
            if (spaceOnlyCaster) {
               if (startScore) {
                  TerminusSpatialAudioDirector.startCutsceneScoreIfIdle();
               }
            } else {
               TerminusSpatialAudioDirector.playScreenBreakAndStartScore(this.impactCenter, att, startScore);
               if (att > 0.1F) {
                  CameraShakeImpulse.INSTANCE.trigger("terminus_sa_break", CameraShakeImpulse.Style.CRISP_EXPLOSION, 2.35F * att, 0.58F, 52.0F, 3.0F);
               }
            }
         }
         if (this.age == SpatialFracturePattern.SILENCE_START_TICK && (this.audioCueMask & 32) == 0) {
            this.audioCueMask |= 32;
            TerminusSpatialAudioDirector.triggerRealSilenceBeat(att);
         }
         // 离线/调试单机未收到服务端 KIND_DETONATE 包时，524t 自动兜底触发本地引爆演出
         if (this.age == SpatialFracturePattern.DETONATE_TICK && !this.detonated) {
            this.handleDetonate(level, new int[0]);
         }
         // 576t 无缝交接给独立 30~60s 空间余韵
         if (this.age == SpatialFracturePattern.AFTERMATH_HANDOFF_TICK && !this.aftermathSpawned) {
            this.aftermathSpawned = true;
            TerminusSpatialAftermathFx.spawn(
               this.impactCenter, this.groundY, this.radius, this.visualScale,
               this.seed, this.usesShatteredSkyDome(), this.debugForceBlueprint, -1.0F
            );
         }
      }
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      boolean suppressed = this.isCutsceneCoveringWorld();
      this.cachedBpMix = TerminusBlueprintField.sampleForEffect(this.impactCenter, this.debugForceBlueprint);
      TerminusSpatialCannonAndParticles.emitTickParticles(
         particles, this.rng, this.ring1Pos, this.ring2Pos, this.impactCenter,
         this.axisU, this.axisV, this.axisN, this.age, this.radius, this.visualScale, this.cachedBpMix, suppressed
      );
      if (this.detonated && this.age == this.detonateTick) {
         TerminusSpatialCannonAndParticles.emitSupernovaBurst(
            particles, this.rng, this.impactCenter, this.radius, this.visualScale, this.cachedBpMix
         );
         // 为全域 64m 内每一个被清算目标原位引爆一簇高对比空间棱晶碎裂光柱，直观昭示天穹覆盖下的全域抹除！
         boolean bp = this.cachedBpMix > 0.5F;
         for (int i = 0; i < this.remoteShatterPositions.size(); i++) {
            Vec3 vp = this.remoteShatterPositions.get(i);
            for (int k = 0; k < 8; k++) {
               Vector3f d = FxMath.randomUnit(this.rng);
               float spd = 0.22F + this.rng.nextFloat() * 0.55F;
               int col = bp ? TerminusSpatialCannonAndParticles.COL_BP_PAPER
                  : (k % 3 == 0 ? TerminusSpatialCannonAndParticles.COL_SPATIAL_CYAN : TerminusSpatialCannonAndParticles.COL_PLATINUM_SILVER);
               particles.spawn(vp.x, vp.y, vp.z,
                  d.x * spd, Math.abs(d.y) * spd + 0.14F, d.z * spd,
                  this.impactCenter.x, this.impactCenter.y, this.impactCenter.z, 0.0F, 1.0F, 0.0F,
                  0.0F, 0.095F * this.visualScale, k % 2 == 0 ? 3.2F : 0.4F,
                  col, 5.8F, 16 + this.rng.nextInt(14),
                  GpuParticles.Operator.ZERO_G_DRIFT,
                  k % 2 == 0 ? GpuParticles.Shape.VELOCITY_STREAK : GpuParticles.Shape.DIAMOND_CRYSTAL);
            }
         }
      }
      // 被 6 块凌迟的活体表面逐寸晶化粒子消散
      if (this.detonated && !this.slicedVictims.isEmpty()) {
         int post = this.age - this.detonateTick;
         if (post >= 7 && post <= 24) {
            float[] surf = new float[3];
            float p = (post - 7.0F) / 17.0F;
            boolean bp = this.cachedBpMix > 0.5F;
            for (int i = 0; i < this.slicedVictims.size(); i++) {
               TerminusJudgementSliceRenderer.MultiSliceMesh m = this.slicedVictims.get(i);
               for (int k = 0; k < 3; k++) {
                  if (TerminusJudgementSliceRenderer.sampleChunkSurface(m, (float)post, p, this.rng, surf)) {
                     int col = bp ? TerminusSpatialCannonAndParticles.COL_BP_PAPER
                        : (this.rng.nextFloat() < 0.7F ? TerminusSpatialCannonAndParticles.COL_SPATIAL_CYAN : TerminusSpatialCannonAndParticles.COL_PLATINUM_SILVER);
                     particles.spawn(surf[0], surf[1], surf[2],
                        (this.rng.nextFloat() - 0.5F) * 0.14F, 0.06F + this.rng.nextFloat() * 0.12F, (this.rng.nextFloat() - 0.5F) * 0.14F,
                        this.impactCenter.x, this.impactCenter.y, this.impactCenter.z, 0.0F, 1.0F, 0.0F,
                        0.0F, 0.065F, 1.2F, col, 4.4F, 14 + this.rng.nextInt(12),
                        GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.DIAMOND_CRYSTAL);
                  }
               }
            }
         }
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      float t = this.age(frame.partialTick);
      float alpha = this.cancelAlpha(frame.partialTick);
      TerminusSpatialCannonAndParticles.collectTickRibbons(
         frame, ribbons, this.ring1Pos, this.ring2Pos, this.impactCenter,
         this.axisU, this.axisV, t, this.visualScale, this.cachedBpMix, alpha, this.seed01, this.isCutsceneCoveringWorld()
      );
   }

   @Nullable
   @Override
   public WorldCapture.Request worldCaptureRequest(FxFrame frame, EngineQuality.Spec quality) {
      // Prologue 实景期（0~62t）与回场预热期（434~470t）高优先捕获真实战场 3×2 立方图集，并同步刷新持久化快照
      if (this.age <= 62 && WorldCapture.INSTANCE.ready()) {
         TesseractWorldSnapshot.INSTANCE.maybeCaptureFromWorldCapture();
      }
      if ((this.age <= 62 || (this.age >= SpatialFracturePattern.CAPTURE_PREWARM_TICK - 4 && this.age <= 470))
         && !this.isCancelling()) {
         return new WorldCapture.Request(this.impactCenter, Math.min(84.0F, this.radius * 2.2F), true, false);
      }
      return null;
   }

   @Override
   public void prepareWorldSlice(Vec3 cameraPos, float partialTicks) {
      if (this.isCutsceneCoveringWorld() || this.isCancelling()) {
         return;
      }
      float t = this.age(partialTicks);
      if (t < SpatialFracturePattern.COLLAPSE_START_TICK || t > SpatialFracturePattern.DETONATE_TICK + 42.0F) {
         return;
      }
      // Track A：原版/无 Embeddium/无光影且 ULTIMATE/CINEMATIC 时执行双平面 4 板块真实建筑大错位
      float liftIn = FxMath.easeOutCubic(FxMath.window(t, SpatialFracturePattern.COLLAPSE_START_TICK, SpatialFracturePattern.IMPLOSION_START_TICK));
      float blastPeak = FxMath.easeOutCubic(FxMath.window(t, SpatialFracturePattern.DETONATE_TICK, SpatialFracturePattern.DETONATE_TICK + 8.0F));
      float liftOut = 1.0F - FxMath.easeInOutCubic(FxMath.window(t, SpatialFracturePattern.DETONATE_TICK + 14.0F, SpatialFracturePattern.DETONATE_TICK + 42.0F));
      float prog = Mth.clamp((liftIn * 0.65F + blastPeak * 0.35F) * liftOut, 0.0F, 1.0F);
      if (prog <= 0.005F) {
         return;
      }
      float ang = this.seed01 * Mth.TWO_PI;
      Vector3f p0N = new Vector3f(Mth.cos(ang) * 0.42F, 0.88F, Mth.sin(ang) * 0.22F).normalize();
      Vector3f p0S = new Vector3f(-Mth.sin(ang), 0.16F, Mth.cos(ang)).normalize();
      Vector3f p1N = new Vector3f(-Mth.sin(ang) * 0.56F, 0.72F, Mth.cos(ang) * 0.41F).normalize();
      Vector3f p1S = new Vector3f(Mth.cos(ang), 0.24F, Mth.sin(ang)).normalize();
      float bp = TerminusBlueprintField.sampleForEffect(this.impactCenter, this.debugForceBlueprint);
      WorldSliceController.submitWorldSlice(
         this.impactCenter, cameraPos,
         p0N, p0S, 0.65F, p1N, p1S, -0.55F,
         prog, 2.65F, 7.8F, Math.min(96.0F, this.radius * 1.35F),
         1.45F * prog, bp, t / 20.0F,
         TerminusConfigSnapshot.current().worldSpatialSliceEnabled()
      );
   }

   @Override
   public boolean hasCustomGeometry() {
      return TerminusShaders.spatialGeoReady() || !this.slicedVictims.isEmpty();
   }

   @Override
   public boolean hasWarpGeometry() {
      return TerminusShaders.saGeoWarp != null;
   }

   private void ensureFrameBuilt(FxFrame frame) {
      int seq = EngineManager.renderFrameSeq();
      if (this.lastBuiltFrame == seq) {
         return;
      }
      this.lastBuiltFrame = seq;
      float t = this.age(frame.partialTick);
      float alpha = this.cancelAlpha(frame.partialTick);
      this.cachedBpMix = TerminusBlueprintField.sampleForEffect(this.impactCenter, this.debugForceBlueprint);
      TerminusSpatialCannonAndParticles.buildFrameGeometry(
         this.meshBuilder, frame, this.ring1Pos, this.ring2Pos, this.impactCenter,
         this.axisU, this.axisV, this.axisN, t, this.radius, this.visualScale,
         this.cachedBpMix, alpha, this.pulseBoost, this.seed01, this.isCutsceneCoveringWorld()
      );
   }

   private void ensureSlicesBuilt(FxFrame frame) {
      int seq = EngineManager.renderFrameSeq();
      if (this.lastSliceBuiltFrame == seq) {
         return;
      }
      this.lastSliceBuiltFrame = seq;
      this.sliceRenderer.beginFrame();
      if (this.detonated && !this.slicedVictims.isEmpty() && !this.isCutsceneCoveringWorld()) {
         float post = this.age(frame.partialTick) - this.detonateTick;
         if (post >= 0.0F && post < 25.0F) {
            float alpha = this.cancelAlpha(frame.partialTick);
            for (int i = 0; i < this.slicedVictims.size(); i++) {
               this.sliceRenderer.addMesh(frame, this.slicedVictims.get(i), post, this.visualScale, this.cachedBpMix, 0.35F, alpha);
            }
         }
      }
      this.sliceRenderer.uploadFrame();
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      this.ensureSlicesBuilt(frame);
      boolean drew = this.meshBuilder.renderBody(frame, ctx, this.cachedBpMix);
      drew |= this.sliceRenderer.drawBody(frame, ctx);
      return drew;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      this.ensureSlicesBuilt(frame);
      boolean drew = this.meshBuilder.renderHdr(frame, ctx, this.cachedBpMix);
      drew |= this.sliceRenderer.drawHdr(frame, ctx);
      return drew;
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameBuilt(frame);
      return this.meshBuilder.renderWarp(frame, ctx);
   }

   @Override
   public void collectPasses(FxFrame frame, EngineQuality.Spec quality, List<EnginePass> out) {
      if (this.isCutsceneCoveringWorld()) {
         return;
      }
      float t = this.age(frame.partialTick);
      float env = this.cancelAlpha(frame.partialTick);
      if (env <= 0.01F) {
         return;
      }
      float bp = TerminusBlueprintField.sampleForEffect(this.impactCenter, this.debugForceBlueprint);
      this.cachedBpMix = bp;

      // ─── 1. Stage 2e 天空碎裂镜穹（44 ~ 596t，露天主世界 / 末地启用；576t 后优雅淡出交接给独立余韵） ───
      if (this.usesShatteredSkyDome() && t >= 44.0F) {
         float skyIn = FxMath.easeOutCubic(FxMath.window(t, 44.0F, 68.0F));
         float skyOut = 1.0F - FxMath.window(t, SpatialFracturePattern.AFTERMATH_HANDOFF_TICK, SpatialFracturePattern.TOTAL_LIFETIME - 2.0F);
         float openAmt = Mth.clamp(0.45F + 0.55F * FxMath.window(t, 52.0F, 524.0F), 0.0F, 1.0F);
         float blastFlash = (1.0F - FxMath.window(t, SpatialFracturePattern.DETONATE_TICK, SpatialFracturePattern.DETONATE_TICK + 18.0F))
            * FxMath.window(t, SpatialFracturePattern.DETONATE_TICK - 1.0F, SpatialFracturePattern.DETONATE_TICK + 1.0F);
         EnginePass skyPass = TerminusSkyFracturePass.buildPass(
            frame, this.impactCenter, env * skyIn * skyOut, openAmt, 0.0F, blastFlash, bp, this.seed01, 0.72F
         );
         if (skyPass != null) {
            out.add(skyPass);
         }
      }

      // ─── 2. Stage 4 实景多效合一（多块地形刚体浮空 + 非共点碎镜切屏 + 深渊星裂地疤 + 冲击波） ───
      if (TerminusShaders.spatialWorldShatterReady()) {
         // 2a. 4 条透明无黑棍玻璃错位切屏：Prologue 46~56t 破界瞬切 + 524~540t 爆轰干脆闪切（0.65s 即咬合退场，绝不横挡战场视野！）
         float breakShatter = FxMath.easeOutCubic(FxMath.window(t, 46.0F, 50.0F))
            * (1.0F - FxMath.window(t, 52.0F, 59.0F));
         float detShatter = FxMath.easeOutCubic(FxMath.window(t, this.detonateTick, this.detonateTick + 2.5F))
            * (1.0F - FxMath.easeInOutCubic(FxMath.window(t, this.detonateTick + 4.0F, this.detonateTick + 17.0F)));
         float shatterAmt = Mth.clamp(Math.max(breakShatter * 0.78F, detShatter), 0.0F, 1.0F) * env;

         // 2b. 8 板块地形刚体浮空错位（486 ~ 566t）
         float liftIn = FxMath.easeOutCubic(FxMath.window(t, SpatialFracturePattern.COLLAPSE_START_TICK, SpatialFracturePattern.IMPLOSION_START_TICK));
         float liftOut = 1.0F - FxMath.easeInOutCubic(FxMath.window(t, this.detonateTick + 12.0F, this.detonateTick + 42.0F));
         float liftAmt = Mth.clamp(liftIn * liftOut, 0.0F, 1.0F) * env;

         // 2c. 地面无底深渊星裂地疤（48t 起撕开，524t 爆轰达峰，576~598t 平滑交接给独立余韵）
         float scarIn = FxMath.easeOutCubic(FxMath.window(t, 48.0F, 68.0F)) * 0.55F
            + FxMath.easeOutCubic(FxMath.window(t, this.detonateTick, this.detonateTick + 8.0F)) * 0.45F;
         float scarOut = 1.0F - FxMath.window(t, SpatialFracturePattern.AFTERMATH_HANDOFF_TICK, SpatialFracturePattern.TOTAL_LIFETIME - 2.0F);
         float scarAmt = Mth.clamp(scarIn * scarOut, 0.0F, 1.0F) * env;

         // 2d. 实景保高光黑丝绒压暗（压住亮绿草地，烘托深渊与碎镜）
         float darkVeil = Mth.clamp(
            FxMath.window(t, 42.0F, 58.0F) * (1.0F - FxMath.window(t, 560.0F, 594.0F)) * 0.62F
               + FxMath.window(t, SpatialFracturePattern.SILENCE_START_TICK, SpatialFracturePattern.DETONATE_TICK) * 0.32F,
            0.0F, 0.92F
         ) * env;

         // 2e. 终极超新星扩散冲击波
         float shockP = FxMath.window(t, this.detonateTick, this.detonateTick + SpatialFracturePattern.SHOCK_DURATION);
         float shockR = FxMath.easeOutCubic(shockP) * this.radius * 1.45F;
         float shockStr = (shockP > 0.001F && shockP < 0.999F) ? (1.0F - shockP) * (1.0F - shockP) * env : 0.0F;

         if (shatterAmt > 0.004F || liftAmt > 0.004F || scarAmt > 0.004F || darkVeil > 0.004F || shockStr > 0.004F) {
            Vector3f relC = frame.rel(this.impactCenter);
            float relGroundY = (float)(this.groundY - frame.camera.y);
            float trackAActive = WorldSliceController.isGeometryTrackActive() ? 1.0F : 0.0F;
            final float fLift = liftAmt;
            final float fScar = scarAmt;
            final float fShatter = shatterAmt;
            final float fDark = darkVeil;
            final float fShockR = shockR;
            final float fShockS = shockStr;
            out.add(new EnginePass(
               EnginePass.Kind.SCENE,
               () -> TerminusShaders.saWorldShatter,
               shader -> {
                  shader.safeGetUniform("CenterRad").set(relC.x, relC.y, relC.z, this.radius);
                  shader.safeGetUniform("GroundMeta").set(relGroundY, fLift, fScar, 0.0F);
                  shader.safeGetUniform("ShatterMeta").set(fShatter, fDark, bp, 1.0F);
                  shader.safeGetUniform("ShockMeta").set(fShockR, fShockS, trackAActive, this.seed01);
               },
               null,
               null
            ));
         }
      }
   }

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      if (this.isCutsceneCoveringWorld()) {
         return;
      }
      // 严守原画冷靛高能星芒色（0% 暖金，0 FOV 抽风）
      if (this.cachedBpMix > 0.5F) {
         optics.anamorphicMonochrome = true;
         optics.streakTintR = 0.96F;
         optics.streakTintG = 0.98F;
         optics.streakTintB = 1.00F;
      } else {
         optics.streakTintR = 0.22F;
         optics.streakTintG = 0.88F;
         optics.streakTintB = 1.00F;
      }
   }

   @Override
   public void onRemoved() {
      LIVE_INSTANCES.remove(this);
      this.meshBuilder.destroy();
      this.sliceRenderer.destroy();
      for (int i = 0; i < this.suppressedEntityIds.size(); i++) {
         TerminusEntitySliceRenderer.unmarkEntity(this.suppressedEntityIds.get(i));
      }
      this.suppressedEntityIds.clear();
   }

   private float distanceAttenuation() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
         return 0.85F;
      }
      double d = mc.gameRenderer.getMainCamera().getPosition().distanceTo(this.impactCenter);
      return Mth.clamp((float)(1.0 - d / 110.0), 0.0F, 1.0F);
   }

   private static Vec3 resolveCasterPos(ClientLevel level, int casterId, Vec3 fallback) {
      if (casterId >= 0) {
         Entity e = level.getEntity(casterId);
         if (e != null) {
            return e.position();
         }
      }
      return fallback;
   }

   private static double probeGroundY(ClientLevel level, Vec3 pos) {
      BlockPos.MutableBlockPos bp = BlockPos.containing(pos.x, pos.y + 1.0, pos.z).mutable();
      int minY = Math.max(level.getMinBuildHeight(), bp.getY() - 18);
      for (int y = bp.getY(); y >= minY; y--) {
         bp.setY(y);
         BlockState state = level.getBlockState(bp);
         if (!state.isAir() && state.blocksMotion()) {
            return y + 1.0;
         }
      }
      return pos.y - 1.0;
   }

   private static float probeCeilingClearance(ClientLevel level, Vec3 pos) {
      BlockPos.MutableBlockPos bp = BlockPos.containing(pos.x, pos.y + 1.5, pos.z).mutable();
      int maxY = Math.min(level.getMaxBuildHeight() - 1, bp.getY() + 48);
      for (int y = bp.getY(); y <= maxY; y++) {
         bp.setY(y);
         BlockState state = level.getBlockState(bp);
         if (!state.isAir() && state.blocksMotion()) {
            return (float)(y - pos.y);
         }
      }
      return 64.0F;
   }

   private static EnvProfile detectEnvironment(ClientLevel level, Vec3 pos, float ceiling) {
      if (level.dimension() == Level.NETHER || level.dimensionType().hasCeiling()) {
         return EnvProfile.NETHER_CAVERN;
      }
      if (level.dimension() == Level.END) {
         return EnvProfile.END_VOID;
      }
      if (ceiling < 14.0F) {
         return EnvProfile.CAVE_ENCLOSED;
      }
      return EnvProfile.OVERWORLD_OPEN;
   }
}
