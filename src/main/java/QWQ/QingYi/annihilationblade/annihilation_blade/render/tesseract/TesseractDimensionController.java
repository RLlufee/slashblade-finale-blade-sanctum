package QWQ.QingYi.annihilationblade.annihilation_blade.render.tesseract;

import QWQ.QingYi.annihilationblade.annihilation_blade.dimension.TesseractDimension;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.spatial_fracture.TerminusSpatialAudioDirector;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.audio.DimensionAcousticDirector;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 四维超立方体维度客户端生命周期控制器（Step T5.5）。
 * <p>
 * 负责：
 * <ul>
 *   <li>当玩家处于 {@code annihilationblade:tesseract_4d} 真维度时，自动向 {@link EngineManager}
 *       维持常驻 {@link TesseractSpaceFx} 渲染特效，并在离开维度时平滑退场清理；</li>
 *   <li>维度内联动空灵 B6 空间混响与低频空间余韵环境声，离开时立即干净归还声场；</li>
 *   <li>支持 {@code /terminus debug test tesseract [on|blueprint|off]} 在任意世界一键离线预览四维空间。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TesseractDimensionController {
   public static final TesseractDimensionController INSTANCE = new TesseractDimensionController();

   @Nullable private TesseractSpaceFx activeFx;
   private boolean inTesseractLastTick;
   private boolean dronePlaying;

   private TesseractDimensionController() {
   }

   public void tick(@Nullable ClientLevel level, boolean paused) {
      if (level == null) {
         clear();
         return;
      }

      boolean inDim = TesseractDimension.isTesseract(level);
      if (inDim) {
         if (!this.inTesseractLastTick) {
            this.inTesseractLastTick = true;
         }
         if (this.activeFx == null || this.activeFx.finished() || this.activeFx.isDebugPreviewMode()) {
            if (this.activeFx != null && !this.activeFx.finished()) {
               this.activeFx.beginCancelFade(8);
            }
            TesseractSpaceFx created = new TesseractSpaceFx(
               false, false, TesseractDimension.SPAWN_POS, TesseractDimension.RETURN_RIFT_POS
            );
            this.activeFx = created;
            EngineManager.add(created);
         }
         if (!paused) {
            DimensionAcousticDirector.requestDimensionField(0.32F, 0.78F, 0.04F);
            if (!this.dronePlaying) {
               this.dronePlaying = true;
               TerminusSpatialAudioDirector.startAftermathDrone(0.68F);
            }
         }
      } else {
         if (this.inTesseractLastTick) {
            this.inTesseractLastTick = false;
            if (this.activeFx != null && !this.activeFx.isDebugPreviewMode()) {
               this.activeFx.beginCancelFade(12);
               this.activeFx = null;
            }
            stopDroneIfNeeded();
         }
      }
   }

   /** 开启或关闭客户端调试预览模式（可在主世界原地试看四维超立方体空间与蓝图态）。 */
   public void startDebugPreview(Vec3 playerPos, Vec3 lookDir, boolean blueprint) {
      stopDebugPreview();
      Vec3 horiz = new Vec3(lookDir.x, 0.0, lookDir.z);
      if (horiz.lengthSqr() < 1.0E-4) {
         horiz = new Vec3(0.0, 0.0, -1.0);
      } else {
         horiz = horiz.normalize();
      }
      Vec3 riftPos = playerPos.add(horiz.scale(8.5)).add(0.0, 1.0, 0.0);
      TesseractSpaceFx preview = new TesseractSpaceFx(true, blueprint, playerPos, riftPos);
      this.activeFx = preview;
      EngineManager.add(preview);
   }

   public void stopDebugPreview() {
      if (this.activeFx != null && this.activeFx.isDebugPreviewMode()) {
         this.activeFx.beginCancelFade(12);
         this.activeFx = null;
      }
   }

   public boolean isActive() {
      return this.activeFx != null && !this.activeFx.finished();
   }

   void onEffectRemoved(TesseractSpaceFx fx) {
      if (this.activeFx == fx) {
         this.activeFx = null;
         stopDroneIfNeeded();
      }
   }

   public void clear() {
      this.activeFx = null;
      this.inTesseractLastTick = false;
      stopDroneIfNeeded();
   }

   private void stopDroneIfNeeded() {
      if (this.dronePlaying) {
         this.dronePlaying = false;
         TerminusSpatialAudioDirector.stopAftermathDrone();
      }
   }
}
