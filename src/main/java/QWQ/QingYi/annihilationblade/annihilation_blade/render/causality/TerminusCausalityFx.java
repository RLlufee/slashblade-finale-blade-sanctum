package QWQ.QingYi.annihilationblade.annihilation_blade.render.causality;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.CausalityCollapsePattern;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.causal.TerminusEntitySliceRenderer;
import QWQ.QingYi.annihilationblade.annihilation_blade.visual.AnnihilationFxEvents;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.CameraShakeImpulse;
import QWQ.QingYi.annihilationblade.render_engine.EngineEffect;
import QWQ.QingYi.annihilationblade.render_engine.EngineEventPacket;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxMath;
import QWQ.QingYi.annihilationblade.render_engine.audio.DimensionAcousticDirector;
import QWQ.QingYi.annihilationblade.render_engine.capture.WorldCapture;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.mesh.EntityMeshCapture;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 SE 3「因果坍缩·时空裂痕」池化多裂痕真 3D 破界主控制器（Step T3.3 · {@code FxTypes.TERMINUS_CAUSALITY_COLLAPSE = 31}）。
 * <p>
 * 全面替代旧管线 1,701 行巨石类 {@code CausalityCollapseFx}，核心破界升级：
 * <ul>
 *   <li><b>无数量硬顶真 3D 立体异界镜廊 × 冷靛纵瞳因果之眼</b>：告别旧版 16 槽屏幕空间贴片与 2D 绿草大漩涡，
 *       每道裂痕具备真实三维厚度、22 节点暗曜蓝钢锯齿断壁、5 层真三维视差递归镜廊与冷靛纵瞳（0% 暖金），
 *       写入共享 D24 硬件深度，可 360° 绕行观测且与建筑方块真实前后遮挡并燃起 2cm 3D 地形截交切痕；</li>
 *   <li><b>喉心真皮肤 3D 潮汐拉丝吞噬（{@code CAUSALITY_MODE_DEVOUR}）</b>：经 {@link EntityMeshCapture} 保留生物原版皮肤，
 *       沿裂口脊线错位剪断 → 压扁拉丝（Spaghettification）→ 真正潜入共享 D24 深渊镜廊内部被硬件深度吞没（0 红尸）；</li>
 *   <li><b>闭合后 3.0 秒透明空间愈合残疤</b>：合缝闪过封刃细针后，原位残留 3 秒微颤透明玻璃折射伤疤直至平滑愈合；</li>
 *   <li><b>全生态联动</b>：接入 Stage 2b 玻璃折面 {@code warpMask}、B1 {@code WorldCapture} 倒置实景折影、B6 OpenAL EFX 声学、
 *       {@link CameraShakeImpulse} 零 FOV 抽风微震、「虚无权域」纯黑瓷白 CAD 变体，并向 {@link TerminusCausalityRiftRegistry}
 *       发布实时 3D 裂痕快照供 Step T4 归墟回响与幻影审判联动使用。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusCausalityFx extends EngineEffect {
   public enum DebugMode { SINGLE, MULTI, DEVOUR, SCAR, BLUEPRINT, OBLIQUE }

   private static final int MAX_POOLED_SCARS = 96;
   private static final int MAX_POOLED_DEVOURS = 24;
   private static final int MAX_CAPTURED_DEVOUR_MESHES = 18;
   private static final int MAX_RESONANCE_RIBBONS = 4;

   @Nullable private static TerminusCausalityFx activePool;
   @Nullable private static ClientLevel activePoolLevel;

   private final TerminusCausalityMeshBuilder meshBuilder = new TerminusCausalityMeshBuilder();
   private final TerminusCausalityDevourRenderer devourRenderer = new TerminusCausalityDevourRenderer();
   private final List<TerminusCausalityNode> scars = new ArrayList<>(24);
   private final List<TerminusCausalityNode.DevourBurst> devours = new ArrayList<>(8);
   private final List<TerminusCausalityRiftRegistry.ActiveRiftSnapshot> publishedScratch = new ArrayList<>(32);

   private final boolean debugShowcase;
   private final boolean debugForceBlueprint;
   private Vec3 focusPoint;
   private int lastBuiltFrameSeq = -1;
   private boolean anyVisibleThisFrame;
   private int openCueThrottle;
   private int closeCueThrottle;
   private int devourCueThrottle;

   private TerminusCausalityFx(ClientLevel level, EngineEventPacket packet) {
      super(CausalityCollapsePattern.DEFAULT_SCAR_DURATION + TerminusCausalityHelper.RESIDUAL_SCAR_TICKS + 6);
      this.debugShowcase = false;
      this.debugForceBlueprint = false;
      this.focusPoint = packet.origin();
      this.absorbPacket(level, packet);
   }

   /** 专供 {@code /terminus debug test causality [single|multi|devour|scar|blueprint|oblique]} 构造全能实机审片沙盒。 */
   private TerminusCausalityFx(ClientLevel level, LocalPlayer player, DebugMode mode) {
      super(180);
      this.debugShowcase = true;
      this.debugForceBlueprint = (mode == DebugMode.BLUEPRINT);
      Vec3 look = player.getLookAngle();
      Vec3 horiz = new Vec3(look.x, 0.0, look.z);
      if (horiz.lengthSqr() < 1.0E-5) {
         horiz = new Vec3(0.0, 0.0, 1.0);
      } else {
         horiz = horiz.normalize();
      }
      Vec3 right = new Vec3(-horiz.z, 0.0, horiz.x);
      Vec3 base = player.position().add(horiz.scale(4.6)).add(0.0, 1.45, 0.0);
      this.focusPoint = base;
      RandomSource rng = RandomSource.create(level.getGameTime() ^ 0x3C9A5E11L);

      switch (mode) {
         case MULTI -> {
            double[] offsetsX = {-3.2, -1.5, 0.0, 1.6, 3.1};
            double[] offsetsZ = {1.1, 0.2, 0.0, 0.4, 1.3};
            int[] staggers = {0, 3, 6, 9, 12};
            for (int i = 0; i < 5; i++) {
               Vec3 pos = base.add(right.scale(offsetsX[i])).add(horiz.scale(offsetsZ[i]));
               this.scars.add(new TerminusCausalityNode(pos, 2.0F, 1.05F, horiz, i % 2 == 0, staggers[i], 110, rng));
            }
            this.extendLife(190);
         }
         case DEVOUR, BLUEPRINT -> {
            TerminusCausalityNode hero = new TerminusCausalityNode(base, 2.25F, 1.15F, horiz, true, 0, 105, rng);
            this.scars.add(hero);
            LivingEntity nearby = findClosestMob(level, player, base, 14.0);
            Vec3 feet = nearby != null ? nearby.position() : base.add(right.scale(0.85)).subtract(0.0, 0.95, 0.0);
            float w = nearby != null ? Math.max(0.6F, nearby.getBbWidth()) : 0.65F;
            float h = nearby != null ? Math.max(1.0F, nearby.getBbHeight()) : 1.95F;
            EntityMeshCapture.CapturedMesh mesh = EntityMeshCapture.captureOrProxy(nearby, w, h, rng.nextLong(), false);
            TerminusCausalityNode.DevourBurst burst = new TerminusCausalityNode.DevourBurst(
               nearby != null ? nearby.getId() : -1,
               base, feet, feet.add(0.0, h * 0.5, 0.0), w, h, hero.halfHeight, 1.15F,
               new Vector3f(hero.spine), new Vector3f(hero.faceNormal), new Vector3f(hero.across),
               hero.spinSign, hero.seedPhase, hero.seedByte, 18, mesh
            );
            this.devours.add(burst);
            hero.triggerDevourPulse(18);
            this.extendLife(175);
         }
         case SCAR -> {
            TerminusCausalityNode closing = new TerminusCausalityNode(base, 2.15F, 1.10F, horiz, true, -56, 64, rng);
            this.scars.add(closing);
            this.extendLife(85);
         }
         case OBLIQUE -> {
            Vec3 leftPos = base.add(right.scale(-2.0));
            Vec3 rightPos = base.add(right.scale(2.0)).subtract(0.0, 0.68, 0.0); // 下半截切入地面演示 3D 地形截交切痕！
            Vec3 dir45 = horiz.scale(0.707).add(right.scale(0.707)).normalize();
            Vec3 dir72 = horiz.scale(0.31).add(right.scale(-0.95)).normalize();
            this.scars.add(new TerminusCausalityNode(leftPos, 2.25F, 1.12F, dir45, true, 0, 120, rng));
            this.scars.add(new TerminusCausalityNode(rightPos, 2.35F, 1.15F, dir72, false, 4, 120, rng));
            this.extendLife(190);
         }
         default -> {
            // SINGLE：正面悬停 110t 方便玩家 360° 绕行观测 5 层视差镜廊 + 冷靛纵瞳 + 闭合残疤
            this.scars.add(new TerminusCausalityNode(base, 2.25F, 1.15F, horiz, true, 0, 110, rng));
            this.extendLife(180);
         }
      }
   }

   /** 池化分发入口：注册于 {@link QWQ.QingYi.annihilationblade.render_engine.EngineClientDispatcher}。 */
   public static void acceptPacket(ClientLevel level, EngineEventPacket packet) {
      if (level == null || packet == null) {
         return;
      }
      if (activePool != null && activePoolLevel == level && !activePool.finished()) {
         activePool.absorbPacket(level, packet);
         return;
      }
      TerminusCausalityFx created = new TerminusCausalityFx(level, packet);
      activePool = created;
      activePoolLevel = level;
      EngineManager.add(created);
   }

   /** 调试沙盒构造入口（独立于实战池化单例，方便审片与 `/terminus debug clear` 一键清除）。 */
   public static TerminusCausalityFx createDebugShowcase(ClientLevel level, LocalPlayer player, DebugMode mode) {
      return new TerminusCausalityFx(level, player, mode);
   }

   /** 登出、切维度或诊断重置时强制清理静态池引用与活跃裂痕注册表。 */
   public static void clearPool() {
      activePool = null;
      activePoolLevel = null;
      TerminusCausalityRiftRegistry.clear();
   }

   private static @Nullable LivingEntity findClosestMob(ClientLevel level, LocalPlayer player, Vec3 center, double radius) {
      AABB box = new AABB(center, center).inflate(radius);
      LivingEntity best = null;
      double bestD2 = radius * radius;
      for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, ent -> ent != player && ent.isAlive())) {
         double d2 = e.position().distanceToSqr(center);
         if (d2 < bestD2) {
            bestD2 = d2;
            best = e;
         }
      }
      return best;
   }

   // ───────────────────────────── 网络事件吸收（4 模式全覆盖） ─────────────────────────────

   private void absorbPacket(ClientLevel level, EngineEventPacket packet) {
      int mode = AnnihilationFxEvents.causalityMode(packet.intParam());
      if (mode == AnnihilationFxEvents.CAUSALITY_MODE_DEVOUR) {
         this.absorbDevourPacket(level, packet);
         return;
      }

      Vec3 origin = packet.origin();
      Vec3 lookHint = packet.direction();
      if (lookHint.lengthSqr() < 1.0E-6) {
         lookHint = new Vec3(0.0, 0.0, 1.0);
      } else {
         lookHint = lookHint.normalize();
      }
      float visualScale = Mth.clamp(packet.scale(), 0.45F, 2.5F);
      int duration = AnnihilationFxEvents.causalityScarDuration(packet.intParam());
      boolean standalone = (mode == AnnihilationFxEvents.CAUSALITY_MODE_STANDALONE);
      int[] packedXZ = packet.entityIds();
      int[] packedYMeta = packet.targetTicks();
      int count = Math.min(packedXZ.length, packedYMeta.length);
      RandomSource rng = RandomSource.create(packet.seed());

      if (count <= 0) {
         this.addScar(origin, 2.0F, 0, duration, visualScale, lookHint, standalone, rng);
         return;
      }
      for (int i = 0; i < count; i++) {
         Vec3 pos = CausalityCollapsePattern.unpackPos(origin, packedXZ[i], packedYMeta[i]);
         float entityH = CausalityCollapsePattern.unpackHeight(packedYMeta[i]);
         int stagger = CausalityCollapsePattern.unpackStagger(packedYMeta[i]);
         this.addScar(pos, entityH, stagger, duration, visualScale, lookHint, standalone, rng);
      }
      this.focusPoint = CausalityCollapsePattern.unpackPos(origin, packedXZ[0], packedYMeta[0]);
   }

   private void addScar(
      Vec3 pos, float entityHeight, int stagger, int duration, float visualScale,
      Vec3 lookHint, boolean standalone, RandomSource rng
   ) {
      while (this.scars.size() >= MAX_POOLED_SCARS) {
         this.scars.remove(0);
      }
      int startAge = this.age + Math.max(0, stagger);
      TerminusCausalityNode node = new TerminusCausalityNode(
         pos, entityHeight, visualScale, lookHint, standalone, startAge, duration, rng
      );
      this.scars.add(node);
      this.extendLife(Math.max(1, (node.totalEndAge() + 4) - this.age));
   }

   private void absorbDevourPacket(ClientLevel level, EngineEventPacket packet) {
      Vec3 scarCenter = packet.origin();
      Vec3 targetCenter = packet.direction();
      if (targetCenter.lengthSqr() < 1.0E-6 && scarCenter.lengthSqr() > 1.0E-6) {
         targetCenter = scarCenter;
      }
      float visualScale = Mth.clamp(packet.scale(), 0.45F, 2.5F);
      float entityWidth = Mth.clamp(packet.radius(), 0.5F, 4.5F);
      int[] entityIds = packet.entityIds();
      int[] heightDecis = packet.targetTicks();
      int entityId = entityIds.length > 0 ? entityIds[0] : -1;
      float entityHeight = heightDecis.length > 0 ? Mth.clamp(heightDecis[0] * 0.1F, 0.7F, 8.0F) : 1.8F;

      TerminusCausalityNode host = this.findHostScar(scarCenter);
      RandomSource rng = RandomSource.create(packet.seed() ^ 0x3D91A42BL);
      Vector3f spine;
      Vector3f faceNormal;
      Vector3f across;
      float spinSign;
      float scarHalfH;
      float seedPhase;
      int seedByte;
      if (host != null) {
         host.triggerDevourPulse(this.age);
         spine = new Vector3f(host.spine);
         faceNormal = new Vector3f(host.faceNormal);
         across = new Vector3f(host.across);
         spinSign = host.spinSign;
         scarHalfH = host.halfHeight;
         seedPhase = host.seedPhase;
         seedByte = host.seedByte;
      } else {
         float yaw = rng.nextFloat() * FxMath.TAU;
         Vector3f horiz = new Vector3f((float)Math.cos(yaw), 0.0F, (float)Math.sin(yaw));
         Vector3f side = new Vector3f(-horiz.z, 0.0F, horiz.x);
         spine = new Vector3f(0.0F, 1.0F, 0.0F).fma((rng.nextBoolean() ? 0.34F : -0.34F), side).normalize();
         faceNormal = new Vector3f(horiz).fma(-horiz.dot(spine), spine);
         if (faceNormal.lengthSquared() < 1.0E-4F) {
            faceNormal.set(FxMath.perpendicular(spine));
         } else {
            faceNormal.normalize();
         }
         across = new Vector3f(spine).cross(faceNormal).normalize();
         spinSign = rng.nextBoolean() ? 1.0F : -1.0F;
         scarHalfH = Mth.clamp(entityHeight * 0.64F, 1.0F, 1.9F) * visualScale;
         seedPhase = rng.nextFloat() * FxMath.TAU;
         seedByte = rng.nextInt(256);
      }

      Vec3 targetFeet = targetCenter.subtract(0.0, entityHeight * 0.5, 0.0);
      EntityMeshCapture.CapturedMesh captured = null;
      if (this.countCapturedDevourMeshes() < MAX_CAPTURED_DEVOUR_MESHES) {
         LivingEntity living = null;
         if (entityId >= 0 && level != null) {
            Entity raw = level.getEntity(entityId);
            if (raw instanceof LivingEntity liv) {
               living = liv;
               entityHeight = Math.max(0.7F, liv.getBbHeight());
               entityWidth = Math.max(0.5F, liv.getBbWidth());
               targetFeet = liv.position();
               targetCenter = targetFeet.add(0.0, entityHeight * 0.5, 0.0);
            }
         }
         boolean lightweight = this.devours.size() >= 10;
         captured = EntityMeshCapture.captureOrProxy(living, entityWidth, entityHeight, packet.seed(), lightweight);
      }

      while (this.devours.size() >= MAX_POOLED_DEVOURS) {
         this.devours.remove(0);
      }
      TerminusCausalityNode.DevourBurst burst = new TerminusCausalityNode.DevourBurst(
         entityId, scarCenter, targetFeet, targetCenter, entityWidth, entityHeight,
         scarHalfH, visualScale, spine, faceNormal, across, spinSign, seedPhase, seedByte,
         this.age, captured
      );
      this.devours.add(burst);
      this.focusPoint = scarCenter;
      this.extendLife(Math.max(1, CausalityCollapsePattern.DEVOUR_FX_TICKS + 6));

      // 即刻触发 B6 吞噬声学 + 零 Roll 干脆碾碎震屏
      float distAttn = distanceFactorToCamera(scarCenter);
      if (this.devourCueThrottle < 3) {
         this.devourCueThrottle++;
         DimensionAcousticDirector.triggerCausalityDevour(scarCenter, distAttn, seedPhase);
         if (distAttn > 0.08F) {
            CameraShakeImpulse.INSTANCE.trigger(
               "terminus_causality_devour",
               CameraShakeImpulse.Style.CRISP_EXPLOSION,
               1.35F * distAttn,
               0.24F,
               48.0F,
               1.95F
            );
         }
      }
   }

   @Nullable
   private TerminusCausalityNode findHostScar(Vec3 scarCenter) {
      TerminusCausalityNode best = null;
      double bestD2 = 2.8 * 2.8;
      int now = this.ageTicks();
      for (int i = 0; i < this.scars.size(); i++) {
         TerminusCausalityNode scar = this.scars.get(i);
         int local = now - scar.startAge;
         if (local < -2 || local > scar.duration) {
            continue;
         }
         double d2 = scar.center.distanceToSqr(scarCenter);
         if (d2 < bestD2) {
            bestD2 = d2;
            best = scar;
         }
      }
      return best;
   }

   private int countCapturedDevourMeshes() {
      int count = 0;
      for (int i = 0; i < this.devours.size(); i++) {
         if (this.devours.get(i).capturedMesh != null) {
            count++;
         }
      }
      return count;
   }

   // ───────────────────────────── 生命周期、声学与极克制 TBO 粒子 ─────────────────────────────

   @Override
   public Vec3 focus() {
      if (!this.scars.isEmpty() || !this.devours.isEmpty()) {
         Camera cam = Minecraft.getInstance().gameRenderer.getMainCamera();
         if (cam != null) {
            return cam.getPosition();
         }
      }
      return this.focusPoint;
   }

   @Override
   public double cullDistance() {
      return 256.0;
   }

   @Override
   public void tick(ClientLevel level) {
      int now = this.ageTicks();
      this.openCueThrottle = 0;
      this.closeCueThrottle = 0;
      this.devourCueThrottle = 0;

      Iterator<TerminusCausalityNode> scarIt = this.scars.iterator();
      while (scarIt.hasNext()) {
         TerminusCausalityNode scar = scarIt.next();
         if (scar.isExpired(now)) {
            scarIt.remove();
            continue;
         }
         int local = now - scar.startAge;
         if (local < 0) {
            continue;
         }
         if (local == 0 && !scar.openCuePlayed) {
            scar.openCuePlayed = true;
            float distAttn = distanceFactorToCamera(scar.center);
            if (this.openCueThrottle < 3) {
               this.openCueThrottle++;
               DimensionAcousticDirector.triggerCausalityRiftOpen(scar.center, distAttn, scar.seedPhase);
               if (this.openCueThrottle == 1 && distAttn > 0.10F) {
                  CameraShakeImpulse.INSTANCE.trigger(
                     "terminus_causality_open",
                     CameraShakeImpulse.Style.THUD,
                     0.52F * distAttn,
                     0.14F,
                     36.0F,
                     0.85F
                  );
               }
            }
         }
         int closeTick = Math.max(CausalityCollapsePattern.OPEN_TICKS + 4, scar.duration - 4);
         if (local == closeTick && !scar.closeCuePlayed) {
            scar.closeCuePlayed = true;
            if (this.closeCueThrottle < 2) {
               this.closeCueThrottle++;
               DimensionAcousticDirector.triggerCausalityClose(scar.center, distanceFactorToCamera(scar.center), scar.seedPhase);
            }
         }
      }

      Iterator<TerminusCausalityNode.DevourBurst> devIt = this.devours.iterator();
      while (devIt.hasNext()) {
         TerminusCausalityNode.DevourBurst burst = devIt.next();
         if (burst.isExpired(now)) {
            devIt.remove();
            continue;
         }
         int local = now - burst.startAge;
         if (local == 11 && !burst.sealCuePlayed) {
            burst.sealCuePlayed = true;
            if (this.closeCueThrottle < 2) {
               this.closeCueThrottle++;
               DimensionAcousticDirector.triggerCausalityClose(burst.scarCenter, distanceFactorToCamera(burst.scarCenter), burst.seedPhase);
            }
         }
      }

      if (!this.scars.isEmpty()) {
         this.focusPoint = this.scars.get(this.scars.size() - 1).center;
      } else if (!this.devours.isEmpty()) {
         this.focusPoint = this.devours.get(this.devours.size() - 1).scarCenter;
      }
   }

   @Override
   public void emitParticles(ClientLevel level, GpuParticles particles) {
      int now = this.ageTicks();
      boolean bp = this.resolveBlueprintMix() > 0.5F;
      int colCyan = bp ? 0xF5FAFF : 0x32E6FF;
      int colSilver = bp ? 0xB8CBE8 : 0xC8E2FF;
      int colIndigo = bp ? 0x90A8C8 : 0x5C2EE8;
      int colMag = bp ? 0xF5FAFF : 0xE83CD8;

      int openSpawns = 0;
      for (int i = 0; i < this.scars.size(); i++) {
         TerminusCausalityNode scar = this.scars.get(i);
         int local = now - scar.startAge;
         if (local < 0 || local > scar.duration) {
            continue;
         }
         // 1) 初裂 0t：沿断壁外沿迸发 6 枚纤细暗曜/冰青棱晶碎屑（严格在断壁外侧，绝不遮挡镜廊纵瞳！）
         if (local == 0 && openSpawns < 4) {
            openSpawns++;
            for (int k = 0; k < 6; k++) {
               float u = -0.78F + (k / 5.0F) * 1.56F;
               float side = (k % 2 == 0) ? 1.0F : -1.0F;
               float offset = (0.34F + 0.16F * (k % 3)) * scar.visualScale;
               double px = scar.center.x + scar.spine.x * (u * scar.halfHeight) + scar.across.x * (side * offset);
               double py = scar.center.y + scar.spine.y * (u * scar.halfHeight) + scar.across.y * (side * offset);
               double pz = scar.center.z + scar.spine.z * (u * scar.halfHeight) + scar.across.z * (side * offset);
               float vx = scar.across.x * side * 0.11F + scar.faceNormal.x * 0.04F;
               float vy = scar.across.y * side * 0.11F + 0.025F;
               float vz = scar.across.z * side * 0.11F + scar.faceNormal.z * 0.04F;
               particles.spawn(
                  px, py, pz, vx, vy, vz,
                  scar.center.x, scar.center.y, scar.center.z,
                  scar.spine.x, scar.spine.y, scar.spine.z,
                  0.35F, 0.036F * scar.visualScale, 1.35F,
                  (k % 2 == 0) ? colCyan : colSilver, 1.25F, 14,
                  GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.DIAMOND_CRYSTAL
               );
            }
         }
         // 2) 滞留期每 7t 极克制地在外围吸扯 1 枚冷靛/冰青微尘向裂口滑入（提示引力场而不杂乱）
         if (local > 4 && local < scar.duration - 10 && ((local + i * 3) % 7 == 0) && this.scars.size() <= 16) {
            float ang = scar.seedPhase + local * 0.68F * scar.spinSign;
            float r = (1.15F + 0.55F * ((local * 17 + i) % 5) * 0.25F) * scar.visualScale;
            double px = scar.center.x + scar.across.x * Math.cos(ang) * r + scar.faceNormal.x * Math.sin(ang) * r;
            double py = scar.center.y + scar.spine.y * ((((local + i) % 5) - 2) * 0.34F * scar.halfHeight);
            double pz = scar.center.z + scar.across.z * Math.cos(ang) * r + scar.faceNormal.z * Math.sin(ang) * r;
            float dx = (float)(scar.center.x - px) * 0.075F;
            float dy = (float)(scar.center.y - py) * 0.075F;
            float dz = (float)(scar.center.z - pz) * 0.075F;
            particles.spawn(
               px, py, pz, dx, dy, dz,
               scar.center.x, scar.center.y, scar.center.z,
               scar.spine.x, scar.spine.y, scar.spine.z,
               1.15F, 0.024F * scar.visualScale, 1.85F,
               ((local + i) % 3 == 0) ? colCyan : colIndigo, 0.95F, 13,
               GpuParticles.Operator.GRAVITY_PULL, GpuParticles.Shape.VELOCITY_STREAK
            );
         }
      }

      // 3) 吞噬爆发 0t：沿脊线外缘激射 8 枚冷青 + 极克制洋红高速切锋火星
      for (int i = 0; i < this.devours.size(); i++) {
         TerminusCausalityNode.DevourBurst burst = this.devours.get(i);
         int local = now - burst.startAge;
         if (local != 0) {
            continue;
         }
         for (int k = 0; k < 8; k++) {
            float ang = burst.seedPhase + FxMath.TAU * k / 8.0F;
            float r = (0.72F + 0.38F * (k % 3) * 0.5F) * burst.visualScale;
            double px = burst.scarCenter.x + burst.across.x * Math.cos(ang) * r + burst.faceNormal.x * Math.sin(ang) * r;
            double py = burst.scarCenter.y + burst.spine.y * (((k % 4) - 1.5F) * 0.32F * burst.scarHalfH);
            double pz = burst.scarCenter.z + burst.across.z * Math.cos(ang) * r + burst.faceNormal.z * Math.sin(ang) * r;
            float vx = (float)(burst.scarCenter.x - px) * 0.14F;
            float vy = (float)(burst.scarCenter.y - py) * 0.14F;
            float vz = (float)(burst.scarCenter.z - pz) * 0.14F;
            int col = (k % 4 == 0) ? colMag : ((k % 2 == 0) ? colCyan : colSilver);
            particles.spawn(
               px, py, pz, vx, vy, vz,
               burst.scarCenter.x, burst.scarCenter.y, burst.scarCenter.z,
               burst.spine.x, burst.spine.y, burst.spine.z,
               2.2F, 0.032F * burst.visualScale, 2.2F,
               col, 1.45F, 12,
               GpuParticles.Operator.GRAVITY_PULL, GpuParticles.Shape.VELOCITY_STREAK
            );
         }
      }
   }

   @Override
   public void collectRibbons(FxFrame frame, RibbonParticles ribbons) {
      float ageF = this.age(frame.partialTick);
      float cancel = this.cancelAlpha(frame.partialTick);
      if (cancel <= 0.01F) {
         return;
      }
      boolean bp = this.resolveBlueprintMix() > 0.5F;
      int colCyan = bp ? 0xF5FAFF : 0x32E6FF;
      int colSilver = bp ? 0xB8CBE8 : 0xC8E2FF;
      int colIndigo = bp ? 0x90A8C8 : 0x5C2EE8;

      // 1) 吞噬期间：从目标退缩躯壳向裂口喉心拉出 3 缕纤细因果牵引光丝（绝不画塑料大圆圈！）
      for (int i = 0; i < this.devours.size(); i++) {
         TerminusCausalityNode.DevourBurst burst = this.devours.get(i);
         float local = ageF - burst.startAge;
         if (local < 0.0F || local > 11.5F) {
            continue;
         }
         float env = FxMath.envelope(local / 11.5F, 0.12F, 0.42F) * cancel;
         if (env <= 0.02F) {
            continue;
         }
         for (int k = 0; k < 3; k++) {
            float u = (k - 1) * 0.48F;
            Vec3 endAnchor = burst.scarCenter.add(
               burst.spine.x * u * burst.scarHalfH,
               burst.spine.y * u * burst.scarHalfH,
               burst.spine.z * u * burst.scarHalfH
            );
            float spread = (0.55F + 0.30F * k) * burst.visualScale * (1.0F - FxMath.clamp01(local / 11.5F) * 0.72F);
            float side = (k == 1) ? -1.0F : 1.0F;
            Vec3 startPt = burst.targetCenter.add(
               burst.across.x * side * spread,
               burst.spine.y * u * 0.45F * burst.entityHeight,
               burst.across.z * side * spread
            );
            Vec3 ctrl = new Vec3(
               burst.faceNormal.x * side * 0.32 * burst.visualScale,
               burst.faceNormal.y * side * 0.32 * burst.visualScale,
               burst.faceNormal.z * side * 0.32 * burst.visualScale
            );
            ribbons.addCurvedRibbon(
               frame, startPt, endAnchor, ctrl, 8,
               0.014F * burst.visualScale, (k == 1) ? colSilver : colCyan, 1.35F, 0.72F * env,
               RibbonParticles.Style.CELESTIAL_SIPHON, (burst.seedByte / 255.0F) + k * 0.21F
            );
         }
      }

      // 2) 群体多裂痕同场时：在最近邻裂痕对之间绘制极克制的纤细因果共振连丝（最多 4 条，防蛛网杂乱）
      int activeOpenCount = 0;
      for (int i = 0; i < this.scars.size(); i++) {
         if (this.scars.get(i).isActiveOpen(ageF)) {
            activeOpenCount++;
         }
      }
      if (activeOpenCount >= 2) {
         int emitted = 0;
         for (int i = 0; i < this.scars.size() && emitted < MAX_RESONANCE_RIBBONS; i++) {
            TerminusCausalityNode a = this.scars.get(i);
            float la = ageF - a.startAge;
            if (la < 1.0F || la > a.duration - 6.0F) {
               continue;
            }
            TerminusCausalityNode bestPartner = null;
            double bestD2 = 7.5 * 7.5;
            for (int j = i + 1; j < this.scars.size(); j++) {
               TerminusCausalityNode b = this.scars.get(j);
               float lb = ageF - b.startAge;
               if (lb < 1.0F || lb > b.duration - 6.0F) {
                  continue;
               }
               double d2 = a.center.distanceToSqr(b.center);
               if (d2 > 1.2 * 1.2 && d2 < bestD2) {
                  bestD2 = d2;
                  bestPartner = b;
               }
            }
            if (bestPartner != null) {
               float fadeA = FxMath.clamp01(Math.min(la / 5.0F, (a.duration - la) / 10.0F));
               Vec3 ctrl = new Vec3(0.0, 0.35 * Math.sin(ageF * 0.08 + a.seedPhase), 0.0);
               ribbons.addCurvedRibbon(
                  frame, a.center, bestPartner.center, ctrl, 10,
                  0.011F, colIndigo, 0.85F, 0.36F * fadeA * cancel,
                  RibbonParticles.Style.FLOWING_PULSE, a.seedByte / 255.0F
               );
               emitted++;
            }
         }
      }
   }

   @Override
   public void tickFallback(ClientLevel level) {
      int now = this.ageTicks();
      for (int i = 0; i < this.scars.size(); i++) {
         TerminusCausalityNode scar = this.scars.get(i);
         int local = now - scar.startAge;
         if (local < 0 || local > scar.duration || (local != 0 && local % 6 != 0)) {
            continue;
         }
         for (int k = -2; k <= 2; k++) {
            double along = k * 0.38 * scar.halfHeight;
            level.addParticle(
               local == 0 ? ParticleTypes.END_ROD : ParticleTypes.REVERSE_PORTAL,
               scar.center.x + scar.spine.x * along,
               scar.center.y + scar.spine.y * along,
               scar.center.z + scar.spine.z * along,
               0.0, 0.01, 0.0
            );
         }
      }
   }

   // ───────────────────────────── B1 世界捕获 + 真 3D 渲染管线集成 ─────────────────────────────

   @Nullable
   @Override
   public WorldCapture.Request worldCaptureRequest(FxFrame frame, EngineQuality.Spec quality) {
      if (this.scars.isEmpty() || quality == null || quality.captureFaceSize() <= 0) {
         return null;
      }
      float ageF = this.age(frame.partialTick);
      Vec3 closest = null;
      double bestD2 = 42.0 * 42.0;
      for (int i = 0; i < this.scars.size(); i++) {
         TerminusCausalityNode s = this.scars.get(i);
         if (!s.isActiveOpen(ageF)) {
            continue;
         }
         double d2 = s.center.distanceToSqr(frame.camera);
         if (d2 < bestD2) {
            bestD2 = d2;
            closest = s.center;
         }
      }
      return closest != null ? WorldCapture.Request.ambientMirror(closest, 4.0F) : null;
   }

   @Override
   public boolean hasCustomGeometry() {
      return TerminusShaders.causalityReady() && (!this.scars.isEmpty() || !this.devours.isEmpty());
   }

   @Override
   public boolean hasWarpGeometry() {
      return TerminusShaders.causalityWarpReady() && (!this.scars.isEmpty() || !this.devours.isEmpty());
   }

   private void ensureFrameGeometryBuilt(FxFrame frame, EnginePipeline.RenderContext ctx) {
      int frameSeq = ctx.frameCounter();
      if (this.lastBuiltFrameSeq == frameSeq) {
         return;
      }
      this.lastBuiltFrameSeq = frameSeq;
      this.anyVisibleThisFrame = false;

      float ageF = this.age(frame.partialTick);
      float cancel = this.cancelAlpha(frame.partialTick);
      float bpMix = this.resolveBlueprintMix();
      boolean highDetail = (ctx.quality() == null
         || ctx.quality().preset() == ModConfig.StellarisQualityPreset.ULTIMATE
         || ctx.quality().preset() == ModConfig.StellarisQualityPreset.CINEMATIC);

      this.meshBuilder.beginFrame();
      this.devourRenderer.beginFrame();
      this.publishedScratch.clear();

      for (int i = 0; i < this.scars.size(); i++) {
         TerminusCausalityNode scar = this.scars.get(i);
         this.meshBuilder.addRift(frame, scar, ageF, bpMix, cancel, highDetail);
         if (scar.isActiveOpen(ageF)) {
            float local = ageF - scar.startAge;
            float devPulse = scar.devourPulse(ageF);
            float open = TerminusCausalityHelper.crackOpenCurve(local, scar.duration, scar.seedPhase, devPulse);
            if (open > 0.08F) {
               this.publishedScratch.add(new TerminusCausalityRiftRegistry.ActiveRiftSnapshot(
                  scar.center, scar.spine, scar.faceNormal, scar.across, scar.halfHeight, open, devPulse
               ));
            }
         }
      }

      for (int i = 0; i < this.devours.size(); i++) {
         TerminusCausalityNode.DevourBurst burst = this.devours.get(i);
         float local = ageF - burst.startAge;
         if (local < 0.0F || local > CausalityCollapsePattern.DEVOUR_FX_TICKS) {
            continue;
         }
         if (burst.entityId >= 0) {
            TerminusEntitySliceRenderer.markEntitySuppressed(burst.entityId, frameSeq);
         }
         this.meshBuilder.addDevourFlash(frame, burst, local, bpMix, cancel);
         this.devourRenderer.addDevourBurst(frame, burst, local, bpMix, cancel);
      }

      boolean hasRifts = this.meshBuilder.uploadFrame();
      boolean hasDevour = this.devourRenderer.uploadFrame();
      this.anyVisibleThisFrame = hasRifts || hasDevour;

      if (!this.debugShowcase || TerminusCausalityRiftRegistry.activeCount() == 0) {
         TerminusCausalityRiftRegistry.publishFrame(frameSeq, this.publishedScratch);
      }
   }

   @Override
   public boolean renderCustomBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameGeometryBuilt(frame, ctx);
      if (!this.anyVisibleThisFrame) {
         return false;
      }
      // 先绘制深凹镜廊与锯齿厚晶断壁写入共享 D24，再绘制真皮肤被吞噬躯壳（潜入 -fwd 腔室时自然被门洞深度吞没！）
      boolean drewRift = this.meshBuilder.drawBody(frame, ctx);
      boolean drewDevour = this.devourRenderer.drawBody(frame, ctx);
      return drewRift || drewDevour;
   }

   @Override
   public boolean renderCustomHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameGeometryBuilt(frame, ctx);
      if (!this.anyVisibleThisFrame) {
         return false;
      }
      boolean drewRift = this.meshBuilder.drawHdr(frame, ctx);
      boolean drewDevour = this.devourRenderer.drawHdr(frame, ctx);
      return drewRift || drewDevour;
   }

   @Override
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureFrameGeometryBuilt(frame, ctx);
      if (!this.anyVisibleThisFrame || !this.meshBuilder.hasWarpGeometry()) {
         return false;
      }
      return this.meshBuilder.drawWarp(frame, ctx);
   }

   @Override
   public void contributeOptics(FxFrame frame, OpticsState optics) {
      // 严守零 FOV 抽风铁律：仅在初裂与吞噬瞬间施加极克制的冷色差与星芒，滞留期零干扰！
      float ageF = this.age(frame.partialTick);
      float cancel = this.cancelAlpha(frame.partialTick);
      if (cancel <= 0.02F) {
         return;
      }
      float peakOpen = 0.0F;
      for (int i = 0; i < this.scars.size(); i++) {
         TerminusCausalityNode scar = this.scars.get(i);
         float local = ageF - scar.startAge;
         if (local >= 0.0F && local <= 4.5F) {
            float attn = distanceFactorToCamera(scar.center);
            peakOpen = Math.max(peakOpen, TerminusCausalityHelper.openFlashCurve(local) * attn);
         }
      }
      float peakDevour = 0.0F;
      for (int i = 0; i < this.devours.size(); i++) {
         TerminusCausalityNode.DevourBurst burst = this.devours.get(i);
         float local = ageF - burst.startAge;
         if (local >= 0.0F && local <= 5.5F) {
            float attn = distanceFactorToCamera(burst.scarCenter);
            peakDevour = Math.max(peakDevour, FxMath.envelope(local / 5.5F, 0.14F, 0.36F) * attn);
         }
      }
      if (peakOpen > 0.02F || peakDevour > 0.02F) {
         optics.addAberration(Math.min(0.16F, (0.08F * peakOpen + 0.12F * peakDevour) * cancel));
      }
   }

   @Override
   public void onRemoved() {
      if (activePool == this) {
         activePool = null;
         activePoolLevel = null;
      }
      this.meshBuilder.destroy();
      this.devourRenderer.destroy();
      if (activePool == null) {
         TerminusCausalityRiftRegistry.clear();
      }
   }

   private float resolveBlueprintMix() {
      boolean forced = this.debugForceBlueprint || TerminusPhaseState.debugPhaseMode() == TerminusPhaseState.DebugPhaseMode.BLUEPRINT;
      return QWQ.QingYi.annihilationblade.annihilation_blade.render.void_dominion.TerminusBlueprintField.sampleForEffect(this.focus(), forced);
   }

   private static float distanceFactorToCamera(Vec3 pos) {
      Camera cam = Minecraft.getInstance().gameRenderer.getMainCamera();
      if (cam == null) {
         return 1.0F;
      }
      double dist = pos.distanceTo(cam.getPosition());
      return (float)Mth.clamp(1.0 / (1.0 + dist * 0.032), 0.12, 1.0);
   }
}
