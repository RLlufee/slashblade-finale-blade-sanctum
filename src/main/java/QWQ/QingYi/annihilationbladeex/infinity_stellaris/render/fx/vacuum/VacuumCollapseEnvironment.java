package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.vacuum;

import QWQ.QingYi.annihilationbladeex.infinity_stellaris.pattern.SevenStarPattern;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;

import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.StellarisEntityMeshCapture;
/**
 * SA「真空衰变·坍缩」环境探针、活体晶化预抓拍与公共数学辅助（自 {@link VacuumCollapseFx} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class VacuumCollapseEnvironment {
   private VacuumCollapseEnvironment() {
   }

   /** 130t 绝对死寂拍静默预抓拍的活体/晶化代理体记录（零竞态直驱 134t 统一 3D Voronoi 晶化）。 */
   static final class CapturedVictim {
      final int entityId;
      final StellarisEntityMeshCapture.CapturedMesh mesh;
      final Vec3 feetWorld;
      final boolean boss;

      CapturedVictim(int entityId, StellarisEntityMeshCapture.CapturedMesh mesh, Vec3 feetWorld, boolean boss) {
         this.entityId = entityId;
         this.mesh = mesh;
         this.feetWorld = feetWorld;
         this.boss = boss;
      }
   }

   /** 64m 满域斐波那契蓝噪天雷/流星补充节点（构造期一次性贴地，零每帧射线开销）。 */
   static final class AmbientStrike {
      final Vec3 skyPos;
      final Vec3 groundPos;
      final float fireStoryTick;
      final float seed01;
      boolean sparked;

      AmbientStrike(Vec3 skyPos, Vec3 groundPos, float fireStoryTick, float seed01) {
         this.skyPos = skyPos;
         this.groundPos = groundPos;
         this.fireStoryTick = fireStoryTick;
         this.seed01 = seed01;
      }
   }

   static void captureVictimsFromServerSnapshot(VacuumCollapseFx fx, @Nullable ClientLevel level) {
      if (fx.victimsCaptured || fx.precapturedVictimIds.length == 0) {
         return;
      }
      fx.victimsCaptured = true;
      fx.capturedVictims.clear();
      for (int i = 0; i < fx.precapturedVictimIds.length && fx.capturedVictims.size() < SevenStarPattern.MAX_SHATTER_VICTIMS; i++) {
         int eid = fx.precapturedVictimIds[i];
         int packedMeta = (i < fx.precapturedVictimMeta.length) ? fx.precapturedVictimMeta[i] : 0;
         boolean isBoss = SevenStarPattern.unpackVictimIsBoss(packedMeta);
         float fallbackH = SevenStarPattern.unpackVictimHeightMeters(packedMeta);
         LivingEntity living = null;
         Vec3 feetPos = null;
         if (level != null) {
            Entity e = level.getEntity(eid);
            if (e instanceof LivingEntity le && !e.isRemoved()) {
               living = le;
               feetPos = le.position();
            }
         }
         if (feetPos == null) {
            double ang = hash01(fx.seed + eid * 31L, i * 17) * Math.PI * 2.0;
            double rad = 3.5 + hash01(fx.seed + eid * 13L, i * 29) * Math.min(18.0, fx.zoneRadius * 0.36);
            feetPos = fx.groundCenter.add(Math.cos(ang) * rad, 0.2, Math.sin(ang) * rad);
         }
         long vSeed = fx.seed ^ ((long)eid * 0x9E3779B97F4A7C15L) ^ (i * 0xBF58476D1CE4E5B9L);
         StellarisEntityMeshCapture.CapturedMesh mesh = StellarisEntityMeshCapture.captureOrProxy(
            living, Math.max(0.55F, fallbackH * 0.42F), Math.max(0.85F, fallbackH), vSeed
         );
         if (mesh != null && mesh.triCount > 0) {
            fx.capturedVictims.add(new CapturedVictim(eid, mesh, feetPos, isBoss));
         }
      }
      VacuumCollapseFx.lastShatterCount = fx.capturedVictims.size();
   }

   static void captureShowcaseVictims(VacuumCollapseFx fx, @Nullable ClientLevel level) {
      if (fx.victimsCaptured) {
         return;
      }
      fx.victimsCaptured = true;
      fx.capturedVictims.clear();

      if (level != null) {
         double scanR = Math.min(34.0, fx.zoneRadius * 0.65);
         AABB box = AABB.ofSize(fx.groundCenter, scanR * 2.0, 28.0, scanR * 2.0);
         List<LivingEntity> nearby = level.getEntitiesOfClass(
            LivingEntity.class, box,
            e -> e.isAlive() && !e.isRemoved() && e.getId() != fx.casterId && !(e instanceof net.minecraft.world.entity.player.Player)
         );
         nearby.sort(Comparator.comparingDouble(e -> e.position().distanceToSqr(fx.groundCenter)));
         int cap = Math.min(12, nearby.size());
         for (int i = 0; i < cap; i++) {
            LivingEntity le = nearby.get(i);
            long vSeed = fx.seed ^ ((long)le.getId() * 0x9E3779B97F4A7C15L) ^ (i * 197L);
            StellarisEntityMeshCapture.CapturedMesh mesh = StellarisEntityMeshCapture.captureOrProxy(
               le, le.getBbWidth(), le.getBbHeight(), vSeed
            );
            if (mesh != null && mesh.triCount > 0) {
               fx.capturedVictims.add(new CapturedVictim(le.getId(), mesh, le.position(), false));
            }
         }
      }

      if (fx.capturedVictims.isEmpty()) {
         float[] heights = new float[]{1.85F, 2.55F, 1.35F, 2.15F, 1.65F, 2.80F};
         float[] widths = new float[]{0.68F, 1.05F, 0.72F, 0.84F, 0.62F, 1.20F};
         for (int i = 0; i < 6; i++) {
            double ang = (Math.PI * 2.0 * i / 6.0) + fx.seed01 * 1.4;
            double dist = 7.2 + (i % 2) * 4.5;
            Vec3 approx = new Vec3(fx.groundCenter.x + Math.cos(ang) * dist, fx.groundCenter.y, fx.groundCenter.z + Math.sin(ang) * dist);
            Vec3 grounded = probeGroundY(level, approx, 8.0, 12.0).add(0.0, 0.35, 0.0);
            long vSeed = fx.seed + 9100L + i * 313L;
            StellarisEntityMeshCapture.CapturedMesh proxy = StellarisEntityMeshCapture.createCrystalProxy(
               widths[i], heights[i], (float)Math.toDegrees(ang + Math.PI), vSeed
            );
            if (proxy != null && proxy.triCount > 0) {
               fx.capturedVictims.add(new CapturedVictim(-(i + 1), proxy, grounded, false));
            }
         }
      }
      VacuumCollapseFx.lastShatterCount = fx.capturedVictims.size();
   }


   static String actLabelFor(float st) {
      if (st < 12.0F) return "夺夜星图";
      if (st < SevenStarPattern.TICK_GRAVITY_LIFT) return "清透真空泡";
      if (st < SevenStarPattern.TICK_SPACE_ENTRY) return "巨型黑洞诞生";
      if (st < SevenStarPattern.TICK_VOLLEY_START) return "天穹黑洞蓄能";
      if (st < SevenStarPattern.TICK_PLUNGE_START - 6.0F) return "满域星矢天雷";
      if (st < SevenStarPattern.TICK_PLUNGE_START) return "七星连线收敛";
      if (st < SevenStarPattern.TICK_PLUNGE_IMPACT) return "黑洞再入坠地";
      if (st < SevenStarPattern.TICK_IMPLOSION_START) return "1.72x过载倒灌";
      if (st < SevenStarPattern.TICK_SILENCE_START) return "真空倒吸内爆";
      if (st < SevenStarPattern.TICK_FINAL_RECKONING) return "5t死寂凝滞";
      if (st < SevenStarPattern.TICK_AFTERMATH_HANDOFF) return "光声双拍终幕";
      return "余韵无缝交接";
   }

   static float nucleationPulse(float st) {
      if (st < 11.0F || st > 19.0F) {
         return 0.0F;
      }
      float rise = smoothstep(11.4F, 14.0F, st);
      float fall = 1.0F - smoothstep(14.3F, 18.2F, st);
      return rise * fall;
   }


   static void buildOrthoBasis(Vector3f axis, Vector3f outU, Vector3f outV) {
      if (Math.abs(axis.y) < 0.92F) {
         outU.set(0.0F, 1.0F, 0.0F).cross(axis).normalize();
      } else {
         outU.set(1.0F, 0.0F, 0.0F).cross(axis).normalize();
      }
      outV.set(axis).cross(outU).normalize();
   }

   static Vec3 probeGroundY(@Nullable ClientLevel level, Vec3 approx, double upRange, double downRange) {
      if (level == null) {
         return approx;
      }
      double curTopY = Math.min(level.getMaxBuildHeight() - 2.0, approx.y + upRange);
      double botY = Math.max(level.getMinBuildHeight() + 1.0, approx.y - downRange);
      // 逐层跳过树叶碰撞箱，避免森林/樱花树冠被误当成地面
      for (int skip = 0; skip < 14 && curTopY > botY + 0.05; skip++) {
         BlockHitResult hit = level.clip(new ClipContext(
            new Vec3(approx.x, curTopY, approx.z), new Vec3(approx.x, botY, approx.z),
            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()
         ));
         if (hit.getType() != HitResult.Type.BLOCK) {
            return approx;
         }
         BlockPos hitPos = hit.getBlockPos();
         BlockState state = level.getBlockState(hitPos);
         if (!state.is(BlockTags.LEAVES)) {
            return new Vec3(approx.x, hit.getLocation().y, approx.z);
         }
         curTopY = hitPos.getY() - 0.02;
      }
      return approx;
   }

   static double probeCeilingClearanceRobust(@Nullable ClientLevel level, Vec3 ground, float zoneRadius) {
      if (level == null) {
         return 132.0;
      }
      double spread = Math.min(8.0, Math.max(3.5, zoneRadius * 0.25));
      double[] samples = new double[5];
      samples[0] = probeCeilingY(level, ground, 132.0) - ground.y;
      samples[1] = probeCeilingY(level, ground.add(spread, 0.0, 0.0), 132.0) - ground.y;
      samples[2] = probeCeilingY(level, ground.add(-spread, 0.0, 0.0), 132.0) - ground.y;
      samples[3] = probeCeilingY(level, ground.add(0.0, 0.0, spread), 132.0) - ground.y;
      samples[4] = probeCeilingY(level, ground.add(0.0, 0.0, -spread), 132.0) - ground.y;
      Arrays.sort(samples);
      return Math.max(4.0, samples[3]);
   }

   static double probeCeilingY(@Nullable ClientLevel level, Vec3 ground, double maxProbe) {
      if (level == null) {
         return ground.y + maxProbe;
      }
      double curStartY = Math.min(level.getMaxBuildHeight() - 3.0, ground.y + 2.2);
      double endY = Math.min(level.getMaxBuildHeight() - 1.0, ground.y + maxProbe);
      // 向上跳过树叶冠层，避免露天树林被误判为封闭洞穴而压低黑洞
      for (int skip = 0; skip < 14 && endY > curStartY + 1.0; skip++) {
         BlockHitResult hit = level.clip(new ClipContext(
            new Vec3(ground.x, curStartY, ground.z), new Vec3(ground.x, endY, ground.z),
            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()
         ));
         if (hit.getType() != HitResult.Type.BLOCK) {
            return endY;
         }
         BlockPos hitPos = hit.getBlockPos();
         BlockState state = level.getBlockState(hitPos);
         if (!state.is(BlockTags.LEAVES)) {
            return hit.getLocation().y;
         }
         curStartY = hitPos.getY() + 1.02;
      }
      return endY;
   }

   static float positiveMod64(double value) {
      double m = value - Math.floor(value / 64.0) * 64.0;
      return (float)m;
   }

   static float fract(float x) {
      return x - (float)Math.floor(x);
   }

   static float smoothstep(float edge0, float edge1, float x) {
      if (edge1 <= edge0) {
         return x >= edge1 ? 1.0F : 0.0F;
      }
      float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   static float quinticEase(float t) {
      float x = Mth.clamp(t, 0.0F, 1.0F);
      return x * x * x * (x * (x * 6.0F - 15.0F) + 10.0F);
   }

   static float hash01(long seed, int salt) {
      long z = seed + 0x9E3779B97F4A7C15L * (salt + 1L);
      z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
      z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
      z = z ^ (z >>> 31);
      return (float)(((z >>> 11) & 0x1FFFFFFFFFFFFFL) / (double)(1L << 53));
   }

   static int blendRgb(int rgbA, int rgbB, float t) {
      float k = Mth.clamp(t, 0.0F, 1.0F);
      int r = Mth.clamp(Math.round(((rgbA >> 16) & 255) * (1.0F - k) + ((rgbB >> 16) & 255) * k), 0, 255);
      int g = Mth.clamp(Math.round(((rgbA >> 8) & 255) * (1.0F - k) + ((rgbB >> 8) & 255) * k), 0, 255);
      int b = Mth.clamp(Math.round((rgbA & 255) * (1.0F - k) + (rgbB & 255) * k), 0, 255);
      return (r << 16) | (g << 8) | b;
   }
}
