package QWQ.QingYi.annihilationblade.annihilation_blade.render.causality;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.CausalityCollapsePattern;
import QWQ.QingYi.annihilationblade.render_engine.FxMath;
import QWQ.QingYi.annihilationblade.render_engine.mesh.EntityMeshCapture;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 SE 3「因果坍缩·时空裂痕」单道裂痕与喉心吞噬事件状态模型（Step T3.3）。
 * <p>
 * 完整刻画一道真 3D 时空裂痕从「骤裂 → 立体异界镜廊与纵瞳凝视 → 吞噬痉挛过载 → 封刃合缝 → 3.0 秒透明空间愈合残疤」
 * 的全生命周期，以及每道裂痕独有的周缘暗曜破碎棱镜参数。
 */
@OnlyIn(Dist.CLIENT)
final class TerminusCausalityNode {
   static final int SHARDS_PER_RIFT = 6;
   static final int REFRACT_FACETS_PER_RIFT = 6;

   final Vec3 center;
   final float halfHeight;
   final float visualScale;
   final boolean standalone;
   /** 严格满足右手正交关系：{@code across × spine = +faceNormal}。 */
   final Vector3f spine;
   final Vector3f faceNormal;
   final Vector3f across;
   final int startAge;
   final int duration;
   final float seedPhase;
   final int seedByte;
   final float spinSign;

   // 紧贴断壁周缘的 6 枚暗曜立体碎晶微屑参数（低密度、错落不对称）
   final float[] shardAlong = new float[SHARDS_PER_RIFT];
   final float[] shardSide = new float[SHARDS_PER_RIFT];
   final float[] shardOffset = new float[SHARDS_PER_RIFT];
   final float[] shardDepth = new float[SHARDS_PER_RIFT];
   final float[] shardLen = new float[SHARDS_PER_RIFT];
   final float[] shardPitch = new float[SHARDS_PER_RIFT];
   final float[] shardSpeed = new float[SHARDS_PER_RIFT];

   // 紧贴断壁周缘的 6 块倾斜玻璃折射棱面参数（专供 Stage 2b Warp 产生锋利折面错位）
   final float[] facetAlong = new float[REFRACT_FACETS_PER_RIFT];
   final float[] facetSide = new float[REFRACT_FACETS_PER_RIFT];
   final float[] facetWidth = new float[REFRACT_FACETS_PER_RIFT];
   final float[] facetHeight = new float[REFRACT_FACETS_PER_RIFT];
   final float[] facetTilt = new float[REFRACT_FACETS_PER_RIFT];

   int devourPulseStartAge = -1000;
   boolean openCuePlayed;
   boolean closeCuePlayed;

   TerminusCausalityNode(
      Vec3 center,
      float entityHeight,
      float visualScale,
      Vec3 lookHint,
      boolean standalone,
      int startAge,
      int duration,
      RandomSource random
   ) {
      this.center = center;
      this.visualScale = Mth.clamp(visualScale, 0.45F, 2.5F);
      this.standalone = standalone;
      this.startAge = startAge;
      this.duration = Math.max(20, duration);
      this.halfHeight = (standalone
         ? Mth.clamp(entityHeight * 0.62F, 1.05F, 1.85F)
         : Mth.clamp(entityHeight * 0.68F, 0.98F, 2.05F)) * this.visualScale;

      Vec3 dir = (lookHint != null && lookHint.lengthSqr() > 1.0E-6) ? lookHint.normalize() : new Vec3(0.0, 0.0, 1.0);
      // 独立挥刀呈利落斜劈角（±20°~42°）；裂界余威接管呈微倾竖缝（±10°~26°）自然承接神威竖向奇点
      float baseYaw = (float)Math.atan2(dir.z, dir.x) + (random.nextFloat() - 0.5F) * (standalone ? 0.42F : 1.35F);
      float leanMag = standalone ? (0.36F + random.nextFloat() * 0.44F) : (0.18F + random.nextFloat() * 0.28F);
      float leanSign = random.nextBoolean() ? 1.0F : -1.0F;

      Vector3f horiz = new Vector3f((float)Math.cos(baseYaw), 0.0F, (float)Math.sin(baseYaw));
      Vector3f side = new Vector3f(-horiz.z, 0.0F, horiz.x);
      this.spine = new Vector3f(0.0F, 1.0F, 0.0F)
         .fma(leanMag * leanSign, side)
         .fma((random.nextFloat() - 0.5F) * 0.20F, horiz)
         .normalize();

      Vector3f normal = new Vector3f(horiz).fma(-horiz.dot(this.spine), this.spine);
      if (normal.lengthSquared() < 1.0E-4F) {
         normal.set(FxMath.perpendicular(this.spine));
      } else {
         normal.normalize();
      }
      this.faceNormal = normal;
      // 严格右手系：across = spine × faceNormal → across × spine = +faceNormal
      this.across = new Vector3f(this.spine).cross(this.faceNormal).normalize();

      this.seedPhase = random.nextFloat() * FxMath.TAU;
      this.seedByte = random.nextInt(256);
      this.spinSign = random.nextBoolean() ? 1.0F : -1.0F;

      for (int i = 0; i < SHARDS_PER_RIFT; i++) {
         this.shardAlong[i] = -0.64F + (i / (float)(SHARDS_PER_RIFT - 1)) * 1.28F + (random.nextFloat() - 0.5F) * 0.12F;
         this.shardSide[i] = (i % 2 == 0) ? 1.0F : -1.0F;
         float shardLead = (i % 3 == 0) ? 1.18F : 0.74F;
         this.shardOffset[i] = (0.052F + random.nextFloat() * 0.098F) * this.visualScale * shardLead;
         this.shardDepth[i] = (random.nextFloat() - 0.5F) * 0.18F * this.visualScale;
         this.shardLen[i] = (0.10F + random.nextFloat() * 0.10F) * this.visualScale * shardLead;
         this.shardPitch[i] = (random.nextFloat() - 0.5F) * 0.52F;
         this.shardSpeed[i] = (0.04F + random.nextFloat() * 0.05F) * this.spinSign;
      }

      for (int i = 0; i < REFRACT_FACETS_PER_RIFT; i++) {
         this.facetAlong[i] = -0.64F + (i / (float)(REFRACT_FACETS_PER_RIFT - 1)) * 1.28F;
         this.facetSide[i] = (i % 2 == 0) ? 1.0F : -1.0F;
         this.facetWidth[i] = (0.20F + random.nextFloat() * 0.18F) * this.visualScale;
         this.facetHeight[i] = (0.28F + random.nextFloat() * 0.22F) * this.halfHeight;
         this.facetTilt[i] = (random.nextFloat() - 0.5F) * 0.45F;
      }
   }

   void triggerDevourPulse(int poolAge) {
      this.devourPulseStartAge = poolAge;
   }

   float devourPulse(float poolAgeF) {
      if (this.devourPulseStartAge < -100) {
         return 0.0F;
      }
      return TerminusCausalityHelper.devourPulseCurve(poolAgeF - this.devourPulseStartAge);
   }

   /** 包含闭合后 3.0 秒透明愈合残疤在内的完整总寿限。 */
   int totalEndAge() {
      return this.startAge + this.duration + TerminusCausalityHelper.RESIDUAL_SCAR_TICKS;
   }

   boolean isExpired(int poolAge) {
      return poolAge > this.totalEndAge();
   }

   boolean isActiveOpen(float poolAgeF) {
      float local = poolAgeF - this.startAge;
      return local >= 0.0F && local <= this.duration;
   }

   float jagSample(float u) {
      return TerminusCausalityHelper.evalRiftJag(u, this.seedPhase);
   }

   /** 单次喉心空间绞杀吞噬爆发数据体（携带真实皮肤 3D 活体网格快照）。 */
   static final class DevourBurst {
      final int entityId;
      final Vec3 scarCenter;
      final Vec3 targetFeet;
      final Vec3 targetCenter;
      final float entityWidth;
      final float entityHeight;
      final float scarHalfH;
      final float visualScale;
      final Vector3f spine;
      final Vector3f faceNormal;
      final Vector3f across;
      final float spinSign;
      final float seedPhase;
      final int seedByte;
      final int startAge;
      @Nullable final EntityMeshCapture.CapturedMesh capturedMesh;
      boolean sealCuePlayed;

      DevourBurst(
         int entityId,
         Vec3 scarCenter,
         Vec3 targetFeet,
         Vec3 targetCenter,
         float entityWidth,
         float entityHeight,
         float scarHalfH,
         float visualScale,
         Vector3f spine,
         Vector3f faceNormal,
         Vector3f across,
         float spinSign,
         float seedPhase,
         int seedByte,
         int startAge,
         @Nullable EntityMeshCapture.CapturedMesh capturedMesh
      ) {
         this.entityId = entityId;
         this.scarCenter = scarCenter;
         this.targetFeet = targetFeet;
         this.targetCenter = targetCenter;
         this.entityWidth = entityWidth;
         this.entityHeight = entityHeight;
         this.scarHalfH = scarHalfH;
         this.visualScale = visualScale;
         this.spine = spine;
         this.faceNormal = faceNormal;
         this.across = across;
         this.spinSign = spinSign;
         this.seedPhase = seedPhase;
         this.seedByte = seedByte;
         this.startAge = startAge;
         this.capturedMesh = capturedMesh;
      }

      boolean isExpired(int poolAge) {
         return poolAge - this.startAge > CausalityCollapsePattern.DEVOUR_FX_TICKS + 2;
      }
   }
}
