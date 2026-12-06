package QWQ.QingYi.annihilationblade.stellaris.ui;

import QWQ.QingYi.annihilationblade.render.client.pipeline.FxTarget;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中观测终端物理液态玻璃与微缩黑洞惰性离屏目标池（Step 8.3）。
 * <p>
 * <ul>
 *   <li>严格按需惰性分配：仅当玩家实际悬停「无尽星空」或开启调试预览时才创建本地局部缓冲；</li>
 *   <li>采用 64 像素向上取整分桶策略（并带缩小 >50% 才回收的迟滞阈值），鼠标拖动悬停期间 0 次 FBO 重建；</li>
 *   <li>全部 5 张目标（清晰局部背板 + 1/2 水平/垂直两遍可分离模糊 + 1/4 柔和反射 + 独立微缩黑洞舱）合计显存约 1.4~2.2 MiB，
 *       且严格走独立读写目标杜绝任何活动 FBO 自采样。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisLiquidGlassTarget {
   private static final int BUCKET_STEP = 64;
   private static final int MAX_BUCKET_DIM = 2048;

   /** 与局部视口 1:1 对应的清晰屏幕局部拷贝（通过 glBlitFramebuffer 硬件零着色器拷入）。 */
   public final FxTarget backdropSharp = new FxTarget(FxTarget.Format.RGBA8);
   /** 1/2 分辨率水平可分离高斯模糊目标。 */
   public final FxTarget blurPing = new FxTarget(FxTarget.Format.RGBA8);
   /** 1/2 分辨率垂直可分离高斯模糊目标（最终磨砂背景纹理）。 */
   public final FxTarget blurPong = new FxTarget(FxTarget.Format.RGBA8);
   /** 1/4 分辨率广域柔化环境反射目标（供 Schlick 菲涅尔反射采样）。 */
   public final FxTarget reflectQuarter = new FxTarget(FxTarget.Format.RGBA8);
   /** 固定分辨率实时 32 步 Binet 微缩黑洞独立离屏目标（256² 或 ULTIMATE 320²）。 */
   public final FxTarget blackHolePod = new FxTarget(FxTarget.Format.RGBA8);
   /** 仅在「宇宙弦切」彩蛋激活时惰性分配的全屏空间切裂复制缓冲（用于方案 A 连带背包/JEI 整屏错位）。 */
   public final FxTarget screenSliceCopy = new FxTarget(FxTarget.Format.RGBA8);

   private int bucketW;
   private int bucketH;
   private int podSize;
   private int sliceW;
   private int sliceH;

   /**
    * 按需确保局部捕获与两遍模糊/反射目标容量充足（64px 分桶量化，防止鼠标移动导致每帧重建）。
    */
   public void ensureCaptureTargets(int requiredW, int requiredH) {
      int clampedW = Math.max(64, Math.min(MAX_BUCKET_DIM, requiredW));
      int clampedH = Math.max(64, Math.min(MAX_BUCKET_DIM, requiredH));
      int nextW = alignBucket(clampedW);
      int nextH = alignBucket(clampedH);

      boolean needGrow = !this.backdropSharp.ready() || clampedW > this.bucketW || clampedH > this.bucketH;
      boolean needShrink = this.backdropSharp.ready()
         && (nextW * 2 <= this.bucketW || nextH * 2 <= this.bucketH);

      if (needGrow || needShrink) {
         this.bucketW = nextW;
         this.bucketH = nextH;
         int halfW = Math.max(32, (this.bucketW + 1) / 2);
         int halfH = Math.max(32, (this.bucketH + 1) / 2);
         int quarterW = Math.max(16, (halfW + 1) / 2);
         int quarterH = Math.max(16, (halfH + 1) / 2);

         this.backdropSharp.ensure(this.bucketW, this.bucketH);
         this.blurPing.ensure(halfW, halfH);
         this.blurPong.ensure(halfW, halfH);
         this.reflectQuarter.ensure(quarterW, quarterH);
      }
   }

   /** 按当前质量档确保微缩黑洞离屏舱目标已就绪。 */
   public void ensureBlackHolePod(int size) {
      int clamped = Math.max(128, Math.min(512, size));
      if (!this.blackHolePod.ready() || this.podSize != clamped) {
         this.podSize = clamped;
         this.blackHolePod.ensure(clamped, clamped);
      }
   }

   /** 按需惰性确保全屏切裂复制目标与当前窗口像素分辨率一致。 */
   public void ensureScreenSliceTarget(int fbW, int fbH) {
      int clampedW = Math.max(2, fbW);
      int clampedH = Math.max(2, fbH);
      if (!this.screenSliceCopy.ready() || this.sliceW != clampedW || this.sliceH != clampedH) {
         this.sliceW = clampedW;
         this.sliceH = clampedH;
         this.screenSliceCopy.ensure(clampedW, clampedH);
      }
   }

   public int bucketWidth() {
      return Math.max(1, this.bucketW);
   }

   public int bucketHeight() {
      return Math.max(1, this.bucketH);
   }

   public int blurWidth() {
      return Math.max(1, this.blurPong.width());
   }

   public int blurHeight() {
      return Math.max(1, this.blurPong.height());
   }

   public int reflectWidth() {
      return Math.max(1, this.reflectQuarter.width());
   }

   public int reflectHeight() {
      return Math.max(1, this.reflectQuarter.height());
   }

   public int podSize() {
      return Math.max(1, this.podSize);
   }

   public String bucketSummary() {
      if (!this.backdropSharp.ready()) {
         return "idle";
      }
      return this.bucketW + "x" + this.bucketH + "(pod=" + this.podSize + ")";
   }

   public void destroyAll() {
      this.backdropSharp.destroy();
      this.blurPing.destroy();
      this.blurPong.destroy();
      this.reflectQuarter.destroy();
      this.blackHolePod.destroy();
      this.screenSliceCopy.destroy();
      this.bucketW = 0;
      this.bucketH = 0;
      this.podSize = 0;
      this.sliceW = 0;
      this.sliceH = 0;
   }

   private static int alignBucket(int value) {
      int aligned = ((value + BUCKET_STEP - 1) / BUCKET_STEP) * BUCKET_STEP;
      return Math.max(BUCKET_STEP, Math.min(MAX_BUCKET_DIM, aligned));
   }
}
