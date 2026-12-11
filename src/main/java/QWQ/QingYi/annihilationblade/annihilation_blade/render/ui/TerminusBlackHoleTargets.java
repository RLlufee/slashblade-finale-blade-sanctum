package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.render_engine.target.FxTarget;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃电影级零测地线黑洞 Tooltip 专用线性 HDR（RGBA16F）离屏目标池。
 * <p>
 * 严格遵循零活动 FBO 自采样与惰性按需分配：
 * <ul>
 *   <li>{@code screenCopy}（RGBA8）：硬件 {@code glBlitFramebuffer} 拷屏快照，供黑洞引力透镜弯曲背后 MC 界面及全屏特技变形读取；</li>
 *   <li>{@code hdrScene}（RGBA16F）：按画质档自适应分辨率（0.65× ~ 1.0×）的线性 HDR 光追主缓冲；</li>
 *   <li>{@code bloomHalfA/B}、{@code bloomQuarterA/B}（RGBA16F）：双尺度可分离高斯多级 Bloom 乒乓缓冲；</li>
 *   <li>{@code flareQuarterA/B}（RGBA16F）：双遍水平变形电影星芒（Anamorphic Lens Flare）乒乓缓冲。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusBlackHoleTargets {
   public final FxTarget screenCopy = new FxTarget(FxTarget.Format.RGBA8);
   public final FxTarget hdrScene = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget bloomHalfA = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget bloomHalfB = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget bloomQuarterA = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget bloomQuarterB = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget flareQuarterA = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget flareQuarterB = new FxTarget(FxTarget.Format.RGBA16F);

   private int screenW;
   private int screenH;
   private int hdrW;
   private int hdrH;

   /** 确保屏幕拷贝与完整 HDR Bloom/星芒目标池匹配当前窗口与渲染缩放倍率。 */
   public void ensure(int fbW, int fbH, float renderScale) {
      int clampedFbW = Math.max(2, fbW);
      int clampedFbH = Math.max(2, fbH);
      int targetHdrW = Math.max(64, Math.min(2560, Math.round(clampedFbW * renderScale)));
      int targetHdrH = Math.max(64, Math.min(1440, Math.round(clampedFbH * renderScale)));

      if (!this.screenCopy.ready() || this.screenW != clampedFbW || this.screenH != clampedFbH) {
         this.screenW = clampedFbW;
         this.screenH = clampedFbH;
         this.screenCopy.ensure(clampedFbW, clampedFbH);
      }

      if (!this.hdrScene.ready() || this.hdrW != targetHdrW || this.hdrH != targetHdrH) {
         this.hdrW = targetHdrW;
         this.hdrH = targetHdrH;
         int halfW = Math.max(32, (targetHdrW + 1) / 2);
         int halfH = Math.max(32, (targetHdrH + 1) / 2);
         int qW = Math.max(16, (halfW + 1) / 2);
         int qH = Math.max(16, (halfH + 1) / 2);

         this.hdrScene.ensure(targetHdrW, targetHdrH);
         this.bloomHalfA.ensure(halfW, halfH);
         this.bloomHalfB.ensure(halfW, halfH);
         this.bloomQuarterA.ensure(qW, qH);
         this.bloomQuarterB.ensure(qW, qH);
         this.flareQuarterA.ensure(qW, qH);
         this.flareQuarterB.ensure(qW, qH);
      }
   }

   public int hdrWidth() {
      return Math.max(1, this.hdrW);
   }

   public int hdrHeight() {
      return Math.max(1, this.hdrH);
   }

   public String summary() {
      if (!this.hdrScene.ready()) {
         return "idle";
      }
      return "hdr=" + this.hdrW + "x" + this.hdrH + "(fb=" + this.screenW + "x" + this.screenH + ")";
   }

   public void destroyAll() {
      this.screenCopy.destroy();
      this.hdrScene.destroy();
      this.bloomHalfA.destroy();
      this.bloomHalfB.destroy();
      this.bloomQuarterA.destroy();
      this.bloomQuarterB.destroy();
      this.flareQuarterA.destroy();
      this.flareQuarterB.destroy();
      this.screenW = 0;
      this.screenH = 0;
      this.hdrW = 0;
      this.hdrH = 0;
   }
}
