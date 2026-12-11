package QWQ.QingYi.annihilationblade.render_engine;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 统一帧级天空与体积云洞请求聚合器。
 * <p>
 * 将多技能提交的局部天顶裂口与全天立体天穹 / 体积云洞请求汇流至单帧唯一管线，
 * 避免跨技能重复绘制天空或彼此覆盖。
 */
@OnlyIn(Dist.CLIENT)
public final class SkyRequest {
   public static final int MAX_RIFTS = 2;

   public interface RiftEntry {
      float alpha();
      float openProgress();
      float targetRadius();
   }

   public interface FullDomeEntry {
      float strength();
      float nightBlend();
      Vec3 center();
   }

   public interface CloudHoleEntry {
      float alpha();
      float openProgress();
      Vec3 center();
   }

   private final List<RiftEntry> rifts = new ArrayList<>(MAX_RIFTS);
   @Nullable private FullDomeEntry fullDome;
   private double fullDomeScore = -1.0;
   @Nullable private CloudHoleEntry cloudHole;
   private double cloudHoleScore = -1.0;

   public void reset() {
      this.rifts.clear();
      this.fullDome = null;
      this.fullDomeScore = -1.0;
      this.cloudHole = null;
      this.cloudHoleScore = -1.0;
   }

   public void addRift(@Nullable RiftEntry rift) {
      if (rift == null || rift.alpha() <= 0.002F || rift.openProgress() <= 0.002F || rift.targetRadius() <= 1.0F) {
         return;
      }
      if (this.rifts.size() < MAX_RIFTS) {
         this.rifts.add(rift);
      }
   }

   public void submitFullDome(@Nullable FullDomeEntry dome, Vec3 cameraPos, boolean cancelling) {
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

   public void submitCloudHole(@Nullable CloudHoleEntry hole, Vec3 cameraPos, boolean cancelling) {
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

   public List<RiftEntry> rifts() {
      return this.rifts;
   }

   @Nullable
   public FullDomeEntry fullDome() {
      return this.fullDome;
   }

   @Nullable
   public CloudHoleEntry cloudHole() {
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
