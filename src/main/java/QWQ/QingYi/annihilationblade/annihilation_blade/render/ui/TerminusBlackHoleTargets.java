package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import QWQ.QingYi.annihilationblade.render_engine.target.FxTarget;
import QWQ.QingYi.annihilationblade.render_engine.target.SceneTarget;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃电影级零测地线黑洞 Tooltip 专用线性 HDR（RGBA16F）MRT 离屏目标池。
 * <p>
 * 严格遵循零活动 FBO 自采样与单遍双输出 MRT 架构：
 * <ul>
 *   <li>{@code screenCopy}（RGBA8）：原生 1:1 硬件 {@code glBlitFramebuffer} 拷屏快照，仅在最终全分辨率合成时以零偏色方式融合背景；</li>
 *   <li>{@code hdrDual}（双附件 RGBA16F MRT）：单次 RK4 光线追踪同步写出 {@code Attachment 0}（Z1 背层纯黑洞/星海/外环后半）
 *       与 {@code Attachment 1}（Z3 前层吸积盘前半弧/外环前半圈），直接省去 50% 光追算力；</li>
 *   <li>{@code bloomHalfA/B}、{@code bloomQuarterA/B}、{@code bloomEighthA/B}（RGBA16F）：三尺度电影级紧致核晕 + 中距泛光 + 宽柔大气 Halation 乒乓缓冲；</li>
 *   <li>{@code flareQuarterA/B}（RGBA16F）：双遍水平变形电影星芒（Anamorphic Lens Flare）乒乓缓冲。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusBlackHoleTargets {
   public final FxTarget screenCopy = new FxTarget(FxTarget.Format.RGBA8);
   public final SceneTarget hdrDual = new SceneTarget();
   public final FxTarget bloomHalfA = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget bloomHalfB = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget bloomQuarterA = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget bloomQuarterB = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget bloomEighthA = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget bloomEighthB = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget flareQuarterA = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget flareQuarterB = new FxTarget(FxTarget.Format.RGBA16F);

   private int screenW;
   private int screenH;
   private int hdrW;
   private int hdrH;

   /** 确保屏幕拷贝与完整 HDR MRT / Bloom / 星芒目标池匹配当前窗口与渲染缩放倍率。 */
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

      if (!this.hdrDual.ready() || this.hdrW != targetHdrW || this.hdrH != targetHdrH) {
         this.hdrW = targetHdrW;
         this.hdrH = targetHdrH;
         int halfW = Math.max(32, (targetHdrW + 1) / 2);
         int halfH = Math.max(32, (targetHdrH + 1) / 2);
         int qW = Math.max(16, (halfW + 1) / 2);
         int qH = Math.max(16, (halfH + 1) / 2);
         int eW = Math.max(8, (qW + 1) / 2);
         int eH = Math.max(8, (qH + 1) / 2);

         this.hdrDual.ensure(targetHdrW, targetHdrH);
         this.bloomHalfA.ensure(halfW, halfH);
         this.bloomHalfB.ensure(halfW, halfH);
         this.bloomQuarterA.ensure(qW, qH);
         this.bloomQuarterB.ensure(qW, qH);
         this.bloomEighthA.ensure(eW, eH);
         this.bloomEighthB.ensure(eW, eH);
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
      if (!this.hdrDual.ready()) {
         return "idle";
      }
      return "mrt=" + this.hdrW + "x" + this.hdrH + "(fb=" + this.screenW + "x" + this.screenH + ")";
   }

   public void destroyAll() {
      this.screenCopy.destroy();
      this.hdrDual.destroy();
      this.bloomHalfA.destroy();
      this.bloomHalfB.destroy();
      this.bloomQuarterA.destroy();
      this.bloomQuarterB.destroy();
      this.bloomEighthA.destroy();
      this.bloomEighthB.destroy();
      this.flareQuarterA.destroy();
      this.flareQuarterB.destroy();
      this.screenW = 0;
      this.screenH = 0;
      this.hdrW = 0;
      this.hdrH = 0;
   }
}
