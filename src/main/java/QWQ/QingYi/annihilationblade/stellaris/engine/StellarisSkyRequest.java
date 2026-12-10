package QWQ.QingYi.annihilationblade.stellaris.engine;

import QWQ.QingYi.annihilationblade.stellaris.fx.CelestialNebulaDomePass;
import QWQ.QingYi.annihilationblade.stellaris.fx.cutscene.StellarisCloudHolePass;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 星穹引擎 v4.1 统一帧级天空与体积云洞请求聚合器（Step 7.1）。
 * <p>
 * 将 SE 3 伽马霆爆（最多 {@value CelestialNebulaDomePass#MAX_RIFTS} 座局部天顶星海裂口）与
 * SA 真空衰变·坍缩（全天 360° 立体星海穹顶 + 球壳 3 八度 Beer-Powder 体积云洞）汇流至单帧唯一管线，
 * 彻底杜绝跨技能重复绘制天空或彼此覆盖，并确保全部天空奇观在 {@code Stage 3 HEAVY_MRT} 黑洞前完成渲染以供爱因斯坦环借景。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisSkyRequest {
   private final List<CelestialNebulaDomePass.RiftDesc> rifts = new ArrayList<>(CelestialNebulaDomePass.MAX_RIFTS);
   @Nullable private CelestialNebulaDomePass.FullDomeDesc fullDome;
   private double fullDomeScore = -1.0;
   @Nullable private StellarisCloudHolePass.CloudHoleDesc cloudHole;
   private double cloudHoleScore = -1.0;

   public void reset() {
      this.rifts.clear();
      this.fullDome = null;
      this.fullDomeScore = -1.0;
      this.cloudHole = null;
      this.cloudHoleScore = -1.0;
   }

   /** 注册一座 SE 3 局部苍穹裂口（按优先级最多保留 2 座）。 */
   public void addRift(@Nullable CelestialNebulaDomePass.RiftDesc rift) {
      if (rift == null || rift.alpha() <= 0.002F || rift.openProgress() <= 0.002F || rift.targetRadius() <= 1.0F) {
         return;
      }
      if (this.rifts.size() < CelestialNebulaDomePass.MAX_RIFTS) {
         this.rifts.add(rift);
      }
   }

   /** 提交一座全天 360° 立体星海穹顶请求；同帧多 SA 并发时自动择优保留对相机最显著的主穹顶。 */
   public void submitFullDome(@Nullable CelestialNebulaDomePass.FullDomeDesc dome, Vec3 cameraPos, boolean cancelling) {
      if (dome == null || dome.strength() <= 0.002F) {
         return;
      }
      double dist = Math.max(8.0, dome.center().distanceTo(cameraPos));
      double score = dome.strength() * (cancelling ? 0.35 : 1.0) * (120.0 / (40.0 + dist));
      if (this.fullDome == null || score > this.fullDomeScore) {
         this.fullDome = dome;
         this.fullDomeScore = score;
      }
   }

   /** 提交一座球壳 Beer-Powder 体积云洞请求；同帧多 SA 并发时择优保留对相机最显著的主云洞。 */
   public void submitCloudHole(@Nullable StellarisCloudHolePass.CloudHoleDesc hole, Vec3 cameraPos, boolean cancelling) {
      if (hole == null || hole.alpha() <= 0.002F || hole.openProgress() <= 0.001F) {
         return;
      }
      double dist = Math.max(8.0, hole.center().distanceTo(cameraPos));
      double score = hole.alpha() * (cancelling ? 0.35 : 1.0) * (120.0 / (40.0 + dist));
      if (this.cloudHole == null || score > this.cloudHoleScore) {
         this.cloudHole = hole;
         this.cloudHoleScore = score;
      }
   }

   public List<CelestialNebulaDomePass.RiftDesc> rifts() {
      return this.rifts;
   }

   @Nullable
   public CelestialNebulaDomePass.FullDomeDesc fullDome() {
      return this.fullDome;
   }

   @Nullable
   public StellarisCloudHolePass.CloudHoleDesc cloudHole() {
      return this.cloudHole;
   }

   public boolean hasDomeWork() {
      return !this.rifts.isEmpty() || this.fullDome != null;
   }

   public boolean hasCloudHoleWork() {
      return this.cloudHole != null;
   }

   public boolean hasAnyWork() {
      return this.hasDomeWork() || this.hasCloudHoleWork();
   }
}
