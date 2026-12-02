package QWQ.QingYi.annihilationblade.stellaris.engine;

import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 星穹引擎 v3.9 可复用局部历史帧时间重投影请求（Step 6.2 底座，供 SE 4 曲率领域与未来 Step 7 SA A5 复用）。
 * <p>
 * 允许任意特效向 {@code Stage 4b TEMPORAL} 提交最多 {@value #MAX_ZONES} 个 3D 空间时间膨胀球域
 * 与施法者豁免球壳，在严格 {@code 1.5/255} 死区裁断与第一人称保护下渲染清透物理时空残影。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisTemporalRequest {
   public static final int MAX_ZONES = 8;

   public final Vec3[] zoneCenters = new Vec3[MAX_ZONES];
   public final float[] zoneRadii = new float[MAX_ZONES];
   public final float[] zoneStrengths = new float[MAX_ZONES];
   public final float[] zoneStrains = new float[MAX_ZONES];
   public int zoneCount;

   public Vec3 exemptCenter = Vec3.ZERO;
   public float exemptRadius = 0.0F;
   public float decayFactor = 0.78F;
   public float tintMix = 0.32F;

   public void reset() {
      this.zoneCount = 0;
      this.exemptCenter = Vec3.ZERO;
      this.exemptRadius = 0.0F;
      this.decayFactor = 0.78F;
      this.tintMix = 0.32F;
   }

   public void addZone(Vec3 worldCenter, float radius, float strength, float strainNorm) {
      if (worldCenter == null || radius <= 0.1F || strength <= 0.002F || this.zoneCount >= MAX_ZONES) {
         return;
      }
      int i = this.zoneCount++;
      this.zoneCenters[i] = worldCenter;
      this.zoneRadii[i] = radius;
      this.zoneStrengths[i] = Math.max(0.0F, Math.min(1.0F, strength));
      this.zoneStrains[i] = Math.max(0.0F, Math.min(1.0F, strainNorm));
   }

   public void setExemptSphere(Vec3 worldCenter, float radius) {
      if (worldCenter != null && radius > 0.05F) {
         this.exemptCenter = worldCenter;
         this.exemptRadius = radius;
      }
   }

   public boolean hasWork() {
      return this.zoneCount > 0;
   }
}
