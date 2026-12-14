package QWQ.QingYi.annihilationblade.annihilation_blade.render.phantom;

import QWQ.QingYi.annihilationblade.annihilation_blade.item.AnnihilationBladeItemSupport;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.entity.EntityDrive;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃全族原生幻影剑定向接管与 3D 黑曜紫晶反曲剑体追踪管理器（Step T2.4）。
 * <p>
 * <ul>
 *   <li>明确排除继承自 {@link EntityAbstractSummonedSword} 的剑气实体 {@link EntityDrive}；</li>
 *   <li>维护 {@link #terminusSwordIds} 跨切槽归属记忆，发射后玩家立刻切刀绝不闪回原版粗网格；</li>
 *   <li>自动记录每柄飞剑过去 10 个历史尾迹点供 {@link RibbonParticles} 编织纤细暗核空间裂痕丝带；</li>
 *   <li>支持 {@code /terminus debug test phantom [idle|awakened|blueprint]} 召唤 6 柄 3D 幻影刃编队预览。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusSummonedSwordManager {
   public static final TerminusSummonedSwordManager INSTANCE = new TerminusSummonedSwordManager();
   private static final int TRAIL_NODES = 10;

   static final class TrackedSword {
      final int entityId;
      final float seed;
      final List<Vec3> trail = new ArrayList<>(TRAIL_NODES);
      Vec3 pos = Vec3.ZERO;
      Vec3 dir = new Vec3(0.0, 0.0, 1.0);
      float rollRad;
      float speed;
      float lastSeenSec;
      boolean aliveThisFrame;

      TrackedSword(int entityId) {
         this.entityId = entityId;
         this.seed = ((entityId * 2654435761L) & 0xFFFFL) / 65535.0F;
      }
   }

   static final class ShowcaseSword {
      Vec3 origin;
      Vec3 dir;
      float bornSec;
      float durationSec;
      float rollRad;
      float seed;
      float orbitOffset;
   }

   private final Int2ObjectOpenHashMap<TrackedSword> tracked = new Int2ObjectOpenHashMap<>(32);
   private final IntOpenHashSet terminusSwordIds = new IntOpenHashSet(64);
   private final List<ShowcaseSword> showcase = new ArrayList<>(8);

   @Nullable private TerminusSummonedSwordFx activeEffect;
   private int interceptedCount;
   private int particleCursor;
   private float debugLibOverride = -1.0F;
   private float debugBpOverride = -1.0F;

   private TerminusSummonedSwordManager() {
   }

   /** 判定指定幻影剑是否归属湮灭之刃（排除 {@link EntityDrive}，支持发射后跨切槽连贯记忆）。 */
   public boolean isTerminusOwnedSword(@Nullable EntityAbstractSummonedSword sword) {
      if (sword == null || sword instanceof EntityDrive) {
         return false;
      }
      int id = sword.getId();
      if (this.terminusSwordIds.contains(id)) {
         return true;
      }
      Entity owner = sword.getOwner();
      if (owner == null) {
         owner = sword.getShooter();
      }
      if (owner instanceof LivingEntity living && AnnihilationBladeItemSupport.isHoldingAnnihilationBlade(living)) {
         if (this.terminusSwordIds.size() > 192) {
            this.terminusSwordIds.clear();
         }
         this.terminusSwordIds.add(id);
         return true;
      }
      return false;
   }

   /** 由 {@code SummonedSwordHook} 回调记录本帧精确插值位姿并取消原版渲染。 */
   public void onSummonedSwordRender(EntityAbstractSummonedSword sword, float partialTicks) {
      if (sword == null) {
         return;
      }
      float now = EngineClock.renderTimeSeconds();
      int id = sword.getId();
      TrackedSword tr = this.tracked.get(id);
      if (tr == null) {
         if (this.tracked.size() >= 64) {
            return;
         }
         tr = new TrackedSword(id);
         this.tracked.put(id, tr);
      }

      double px = Mth.lerp(partialTicks, sword.xo, sword.getX());
      double py = Mth.lerp(partialTicks, sword.yo, sword.getY());
      double pz = Mth.lerp(partialTicks, sword.zo, sword.getZ());
      Vec3 pos = new Vec3(px, py, pz);

      Vec3 vel = sword.getDeltaMovement();
      double speed = vel.length();
      Vec3 dir;
      if (speed > 0.04) {
         dir = vel.normalize();
      } else {
         float yawRad = (float)Math.toRadians(Mth.rotLerp(partialTicks, sword.yRotO, sword.getYRot()));
         float pitchRad = (float)Math.toRadians(Mth.lerp(partialTicks, sword.xRotO, sword.getXRot()));
         dir = new Vec3(-Mth.sin(yawRad) * Mth.cos(pitchRad), -Mth.sin(pitchRad), Mth.cos(yawRad) * Mth.cos(pitchRad));
         if (dir.lengthSqr() < 1.0E-5) {
            dir = new Vec3(0.0, 0.0, 1.0);
         } else {
            dir = dir.normalize();
         }
      }

      tr.pos = pos;
      tr.dir = dir;
      tr.rollRad = (float)Math.toRadians(sword.getRoll());
      tr.speed = (float)speed;
      tr.lastSeenSec = now;
      tr.aliveThisFrame = true;

      if (tr.trail.isEmpty() || tr.trail.get(tr.trail.size() - 1).distanceToSqr(pos) > 0.025) {
         if (tr.trail.size() >= TRAIL_NODES) {
            tr.trail.remove(0);
         }
         tr.trail.add(pos);
      }
      this.ensureEffectAlive();
   }

   /** 供 {@code /terminus debug test phantom [idle|awakened|blueprint]} 召唤 6 柄 3D 幻影刃半圆编队预览。 */
   public void spawnDebugShowcaseFormation(Player player, float liberation, float blueprint) {
      this.showcase.clear();
      float now = EngineClock.renderTimeSeconds();
      Vec3 look = player.getLookAngle().normalize();
      Vec3 worldUp = Math.abs(look.y) < 0.94 ? new Vec3(0.0, 1.0, 0.0) : new Vec3(1.0, 0.0, 0.0);
      Vec3 right = look.cross(worldUp).normalize();
      Vec3 up = right.cross(look).normalize();
      Vec3 anchor = player.getEyePosition().add(look.scale(2.9));

      for (int i = 0; i < 6; i++) {
         float ang = (float)Math.toRadians(-68.0 + i * 27.2);
         Vec3 offset = right.scale(Mth.sin(ang) * 1.45).add(up.scale(Mth.cos(ang) * 0.92 - 0.15));
         ShowcaseSword sw = new ShowcaseSword();
         sw.origin = anchor.add(offset);
         sw.dir = look.add(right.scale(-Mth.sin(ang) * 0.18)).add(up.scale(-Mth.cos(ang) * 0.10)).normalize();
         sw.bornSec = now;
         sw.durationSec = 7.0F;
         sw.rollRad = ang * 0.65F;
         sw.seed = (i + 0.27F) / 6.0F;
         sw.orbitOffset = i * 1.05F;
         this.showcase.add(sw);
      }
      this.debugLibOverride = liberation;
      this.debugBpOverride = blueprint;
      this.ensureEffectAlive();
   }

   public void tick(@Nullable ClientLevel level) {
      float now = EngineClock.renderTimeSeconds();
      var it = this.tracked.values().iterator();
      while (it.hasNext()) {
         TrackedSword tr = it.next();
         boolean expired = (now - tr.lastSeenSec) > 0.45F;
         if (!expired && level != null) {
            Entity e = level.getEntity(tr.entityId);
            if (e == null || e.isRemoved()) {
               expired = true;
            }
         }
         if (expired) {
            this.terminusSwordIds.remove(tr.entityId);
            it.remove();
         }
      }

      Iterator<ShowcaseSword> sit = this.showcase.iterator();
      while (sit.hasNext()) {
         ShowcaseSword sw = sit.next();
         if ((now - sw.bornSec) >= sw.durationSec) {
            sit.remove();
         }
      }
      if (this.showcase.isEmpty()) {
         this.debugLibOverride = -1.0F;
         this.debugBpOverride = -1.0F;
      }
   }

   boolean buildFrameMesh(FxFrame frame, TerminusPhantomBladeMeshBuilder builder) {
      float now = EngineClock.renderTimeSeconds();
      builder.beginFrame();
      int count = 0;

      for (TrackedSword tr : this.tracked.values()) {
         if ((now - tr.lastSeenSec) > 0.25F) {
            continue;
         }
         float speedGlow = Mth.clamp(0.55F + tr.speed * 0.65F, 0.45F, 1.50F);
         builder.appendKatana(frame, tr.pos, tr.dir, tr.rollRad, 1.0F, tr.seed, speedGlow, 1.0F);
         count++;
      }

      for (int i = 0; i < this.showcase.size(); i++) {
         ShowcaseSword sw = this.showcase.get(i);
         float age = now - sw.bornSec;
         float remain = sw.durationSec - age;
         float fade = Mth.clamp(Math.min(age * 3.0F, remain * 2.0F), 0.0F, 1.0F);
         float hover = Mth.sin(now * 2.6F + sw.orbitOffset) * 0.08F;
         Vec3 pos = sw.origin.add(0.0, hover, 0.0);
         float spin = sw.rollRad + Mth.sin(now * 1.4F + sw.orbitOffset) * 0.28F;
         builder.appendKatana(frame, pos, sw.dir, spin, 1.15F, sw.seed, 1.15F, fade);
         count++;
      }

      if (count <= 0) {
         builder.discardFrame();
         return false;
      }
      return builder.uploadFrame();
   }

   void submitSwordRibbons(FxFrame frame, RibbonParticles ribbons) {
      float lib = this.effectiveLiberation();
      float bp = this.effectiveBlueprint();
      int rgb = (bp > 0.5F) ? 0xF5FAFF : ((lib > 0.45F) ? 0xF53ED8 : 0x32E6FF);
      float now = EngineClock.renderTimeSeconds();

      for (TrackedSword tr : this.tracked.values()) {
         if ((now - tr.lastSeenSec) > 0.25F || tr.trail.size() < 2) {
            continue;
         }
         int n = tr.trail.size();
         for (int i = 0; i < n - 1; i++) {
            Vec3 p0 = tr.trail.get(i);
            Vec3 p1 = tr.trail.get(i + 1);
            float u0 = (float)i / (float)(n - 1);
            float u1 = (float)(i + 1) / (float)(n - 1);
            ribbons.addSegmentRel(
               (float)(p0.x - frame.camera.x), (float)(p0.y - frame.camera.y), (float)(p0.z - frame.camera.z),
               0.028F * u0, u0 * 0.72F, u0,
               (float)(p1.x - frame.camera.x), (float)(p1.y - frame.camera.y), (float)(p1.z - frame.camera.z),
               0.028F * u1, u1 * 0.72F, u1,
               rgb, 1.45F, RibbonParticles.Style.FLOWING_PULSE, tr.seed
            );
         }
      }
   }

   void emitSwordParticles(GpuParticles particles) {
      if (this.tracked.isEmpty() && this.showcase.isEmpty()) {
         return;
      }
      this.particleCursor++;
      if ((this.particleCursor & 1) != 0) {
         return;
      }
      float bp = this.effectiveBlueprint();
      int colA = (bp > 0.5F) ? 0xF5FAFF : 0x32E6FF;
      int colB = (bp > 0.5F) ? 0xB8CBE8 : 0x5C2EE8;

      for (TrackedSword tr : this.tracked.values()) {
         Vec3 tail = tr.pos.subtract(tr.dir.scale(0.35));
         particles.spawn(
            tail.x, tail.y, tail.z,
            (float)(-tr.dir.x * 0.08), (float)(-tr.dir.y * 0.08 + 0.01), (float)(-tr.dir.z * 0.08),
            tr.pos.x, tr.pos.y, tr.pos.z,
            0.0F, 1.0F, 0.0F, 0.1F,
            0.022F, 0.12F, ((this.particleCursor & 2) == 0) ? colA : colB,
            2.1F, 12, GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   boolean hasActiveSwords() {
      return !this.tracked.isEmpty() || !this.showcase.isEmpty();
   }

   float effectiveLiberation() {
      return this.debugLibOverride >= 0.0F ? this.debugLibOverride : TerminusPhaseState.liberationPhase();
   }

   float effectiveBlueprint() {
      return this.debugBpOverride >= 0.0F ? this.debugBpOverride : TerminusPhaseState.blueprintPhase();
   }

   public void recordVanillaSwordIntercepted() {
      this.interceptedCount++;
   }

   public int interceptedCount() {
      return this.interceptedCount;
   }

   private void ensureEffectAlive() {
      if (this.activeEffect == null || this.activeEffect.finished()) {
         this.activeEffect = new TerminusSummonedSwordFx();
         EngineManager.add(this.activeEffect);
      } else {
         this.activeEffect.extendLife(20);
      }
   }

   public void clear() {
      this.tracked.clear();
      this.terminusSwordIds.clear();
      this.showcase.clear();
      this.activeEffect = null;
      this.debugLibOverride = -1.0F;
      this.debugBpOverride = -1.0F;
   }
}
