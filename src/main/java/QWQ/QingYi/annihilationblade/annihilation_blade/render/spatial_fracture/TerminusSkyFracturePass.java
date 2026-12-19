package QWQ.QingYi.annihilationblade.annihilation_blade.render.spatial_fracture;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.render_engine.EnginePass;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.CloudSuppression;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 SA 专属实景天空奇观：「天空碎裂镜穹（Shattered Sky Mirror Dome）」Stage 2e SKY 通道构建器。
 * <p>
 * 彻底区别于无尽星空“积云洞 + 宇宙星云”：把天空像巨型玻璃穹顶一样击碎为多边形镜面碎块，
 * 破口深处透出原画冷蓝崩解星渊与 4D 超立方体线框，并在强碎裂期通过 {@link CloudSuppression#requestSkySuppress}
 * 屏蔽原版白昼太阳与方云，余韵尾声平滑释放回归晴空。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusSkyFracturePass {
   private TerminusSkyFracturePass() {
   }

   @Nullable
   public static EnginePass buildPass(
      FxFrame frame,
      Vec3 fractureCenter,
      float intensity,
      float openAmount,
      float healProgress,
      float blastFlash,
      float blueprintMix,
      float seed01,
      float density
   ) {
      float safeInt = Mth.clamp(intensity, 0.0F, 1.0F);
      if (safeInt <= 0.005F || !TerminusShaders.spatialSkyReady()) {
         return null;
      }

      // 强碎镜破界期压制原版太阳与云层防穿帮；余韵愈合后期（intensity < 0.45）只压云不压天
      if (safeInt > 0.48F && openAmount > 0.25F) {
         CloudSuppression.requestSkySuppress(4);
      } else {
         CloudSuppression.requestSuppress(4);
      }

      // 裂口天顶方向指向爆心上方高空
      Vec3 zenithPoint = fractureCenter.add(0.0, 56.0, 0.0);
      Vector3f anchorDir = frame.rel(zenithPoint);
      if (anchorDir.lengthSquared() < 1.0E-4F) {
         anchorDir.set(0.0F, 1.0F, 0.0F);
      } else {
         anchorDir.normalize();
      }
      // 限制最低仰角避免裂口沉到地平线下
      if (anchorDir.y < 0.32F) {
         anchorDir.y = 0.32F;
         anchorDir.normalize();
      }

      final float ax = anchorDir.x;
      final float ay = anchorDir.y;
      final float az = anchorDir.z;
      final float fOpen = Mth.clamp(openAmount, 0.0F, 1.0F);
      final float fHeal = Mth.clamp(healProgress, 0.0F, 1.0F);
      final float fFlash = Mth.clamp(blastFlash, 0.0F, 1.0F);
      final float fBp = Mth.clamp(blueprintMix, 0.0F, 1.0F);
      final float fDensity = Mth.clamp(density, 0.0F, 1.0F);

      return new EnginePass(
         EnginePass.Kind.SKY,
         () -> TerminusShaders.saSkyFracture,
         shader -> {
            shader.safeGetUniform("SkyAnchor").set(ax, ay, az, safeInt);
            shader.safeGetUniform("SkyState").set(fOpen, fHeal, fFlash, fBp);
            shader.safeGetUniform("SkyMeta").set(1.0F, seed01, fDensity, 0.0F);
         },
         null,
         null
      );
   }
}
