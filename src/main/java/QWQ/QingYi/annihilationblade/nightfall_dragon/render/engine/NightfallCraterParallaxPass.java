package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.EnginePass;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import java.util.Arrays;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * D3 深度重建 3D 视差熔岩坑底管理器。
 * <p>
 * 最多同时维护 8 座活跃陨坑，在 Stage 4 以联合屏幕裁剪框提交单次 {@code nf_crater_parallax} 双输出 Pass，
 * 将翻块区域下方的原地表改写为立体下陷的黑曜焦岩断壁与沸腾紫金熔岩腔。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallCraterParallaxPass {
   public static final NightfallCraterParallaxPass INSTANCE = new NightfallCraterParallaxPass();
   public static final int MAX_CRATERS = 8;

   @FunctionalInterface
   public interface CraterVisitor {
      void accept(Vec3 center, float radius, float heat01, float formState01, float seed);
   }

   private static final class CraterSlot {
      boolean active;
      Vec3 center = Vec3.ZERO;
      float radius;
      float cavityDepth;
      float formState01;
      float seed;
      int age;
      int maxAge;

      float heat(float partialTick) {
         if (!this.active || this.maxAge <= 0) {
            return 0.0F;
         }
         float t = (this.age + partialTick) / (float)this.maxAge;
         if (t >= 1.0F) {
            return 0.0F;
         }
         float fadeIn = Mth.clamp(t * 10.0F, 0.0F, 1.0F);
         float cool = 1.0F - Mth.clamp((t - 0.35F) / 0.65F, 0.0F, 1.0F);
         return fadeIn * cool * cool;
      }
   }

   private final CraterSlot[] slots = new CraterSlot[MAX_CRATERS];
   private final float[] packedPosRad = new float[MAX_CRATERS * 4];
   private final float[] packedState = new float[MAX_CRATERS * 4];
   private int seedSeq;

   private NightfallCraterParallaxPass() {
      for (int i = 0; i < MAX_CRATERS; i++) {
         this.slots[i] = new CraterSlot();
      }
   }

   public int activeCount() {
      int n = 0;
      for (CraterSlot s : this.slots) {
         if (s.active) {
            n++;
         }
      }
      return n;
   }

   public boolean isEmpty() {
      return this.activeCount() == 0;
   }

   public void clear() {
      for (CraterSlot s : this.slots) {
         s.active = false;
      }
   }

   /** 注册一座新的视差熔岩坑底（满额时淘汰余温最低的旧坑）。 */
   public void addCrater(Vec3 center, float radius, float cavityDepth, float formState01, int lifetimeTicks) {
      if (center == null || radius <= 0.4F || lifetimeTicks <= 0) {
         return;
      }
      CraterSlot target = null;
      float minHeat = Float.MAX_VALUE;
      for (CraterSlot s : this.slots) {
         if (!s.active) {
            target = s;
            break;
         }
         // 同一坐标附近重叠砸坑时直接原地刷新并扩容
         if (s.center.distanceToSqr(center) < (double)(radius * radius * 0.25F)) {
            target = s;
            break;
         }
         float h = s.heat(0.0F);
         if (h < minHeat) {
            minHeat = h;
            target = s;
         }
      }
      if (target == null) {
         return;
      }
      target.active = true;
      target.center = center;
      target.radius = Mth.clamp(radius, 0.8F, 48.0F);
      target.cavityDepth = Mth.clamp(cavityDepth, 0.6F, 5.5F);
      target.formState01 = Mth.clamp(formState01, 0.0F, 1.0F);
      target.seed = ((++this.seedSeq * 0.3719F) % 1.0F);
      target.age = 0;
      target.maxAge = Math.max(20, lifetimeTicks);
   }

   public void tick() {
      for (CraterSlot s : this.slots) {
         if (!s.active) {
            continue;
         }
         s.age++;
         if (s.age >= s.maxAge) {
            s.active = false;
         }
      }
   }

   /** 只读遍历全部活跃熔岩陨坑（供热浪折射罩、星芒贡献与持续余烬发射共享）。 */
   public void forEachActiveCrater(float partialTick, CraterVisitor visitor) {
      if (visitor == null) {
         return;
      }
      for (CraterSlot s : this.slots) {
         if (!s.active) {
            continue;
         }
         float heat = s.heat(partialTick);
         if (heat <= 0.004F) {
            continue;
         }
         visitor.accept(s.center, s.radius, heat, s.formState01, s.seed);
      }
   }

   /** 每 tick 驱动全部活跃陨坑持续升腾紫金余烬与暗黑焦烟。 */
   public void emitAmbientParticles(GpuParticles particles) {
      if (particles == null) {
         return;
      }
      for (CraterSlot s : this.slots) {
         if (!s.active) {
            continue;
         }
         float heat = s.heat(0.0F);
         if (heat > 0.06F) {
            NightfallAtmosphereEmitter.INSTANCE.emitCraterAmbient(s.center, s.radius, heat, s.formState01, particles);
         }
      }
   }

   /** 将当前全部活跃且在视锥内的熔岩陨坑合并提交为单次 Stage 4 视差 Pass。 */
   public void collectPasses(FxFrame frame, List<EnginePass> out) {
      if (!NightfallShaders.craterParallaxReady()) {
         return;
      }

      Arrays.fill(this.packedPosRad, 0.0F);
      Arrays.fill(this.packedState, 0.0F);

      int visible = 0;
      boolean fullscreen = false;
      float minU = 1.0F;
      float minV = 1.0F;
      float maxU = 0.0F;
      float maxV = 0.0F;

      for (CraterSlot s : this.slots) {
         if (!s.active || visible >= MAX_CRATERS) {
            continue;
         }
         float heat = s.heat(frame.partialTick);
         if (heat <= 0.004F) {
            continue;
         }
         float boundR = s.radius * 1.42F;
         EnginePass.ScreenRect rect = EnginePass.projectAabbRect(frame, s.center, boundR, 3.0F, boundR);
         if (rect != null && rect.empty()) {
            continue;
         }
         if (rect == null) {
            fullscreen = true;
         } else {
            minU = Math.min(minU, rect.minU());
            minV = Math.min(minV, rect.minV());
            maxU = Math.max(maxU, rect.maxU());
            maxV = Math.max(maxV, rect.maxV());
         }

         Vector3f rel = frame.rel(s.center);
         int o = visible * 4;
         this.packedPosRad[o] = rel.x;
         this.packedPosRad[o + 1] = rel.y;
         this.packedPosRad[o + 2] = rel.z;
         this.packedPosRad[o + 3] = s.radius;

         this.packedState[o] = s.cavityDepth;
         this.packedState[o + 1] = heat;
         this.packedState[o + 2] = s.formState01;
         this.packedState[o + 3] = s.seed;
         visible++;
      }

      if (visible <= 0) {
         return;
      }

      final int count = visible;
      final float[] posArr = this.packedPosRad.clone();
      final float[] stateArr = this.packedState.clone();
      EnginePass.ScreenRect unionRect = fullscreen ? null : EnginePass.ScreenRect.ofClamped(minU, minV, maxU, maxV);
      if (unionRect != null && unionRect.empty()) {
         return;
      }

      final int bodyTex = EnginePipeline.INSTANCE.targets().body.texture();
      final boolean hasBodyMask = bodyTex > 0;
      out.add(EnginePass.sceneScissored(
         () -> NightfallShaders.craterParallax,
         shader -> shader.safeGetUniform("CraterMeta").set((float)count, 1.0F, hasBodyMask ? 1.0F : 0.0F, 1.0F),
         programId -> {
            if (hasBodyMask) {
               EnginePipeline.bindOptional2D(programId, "BodyMaskTex", GlGuard.WORLD_CAPTURE_UNIT, bodyTex);
            }
            EnginePipeline.uploadVec4Array(programId, "CraterPosRad", posArr);
            EnginePipeline.uploadVec4Array(programId, "CraterState", stateArr);
         },
         unionRect
      ));
   }
}
