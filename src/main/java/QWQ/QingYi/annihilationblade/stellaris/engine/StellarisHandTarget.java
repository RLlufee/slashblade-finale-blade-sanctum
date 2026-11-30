package QWQ.QingYi.annihilationblade.stellaris.engine;

import QWQ.QingYi.annihilationblade.render.client.pipeline.FxTarget;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 第一人称独立真 HDR 手持刀光与局部 Bloom 离屏目标仓库（Step 3.6）。
 * <p>
 * 严格按需惰性分配：仅当本地玩家在第一人称无光影原版下实际手持「无尽星空」并执行手部 HDR 后处理时才创建显存缓冲，
 * 其他 4 把刀与非手持场景 0 字节显存占用。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisHandTarget {
   /** 第一人称局部手部 Bloom 级数（4 级紧凑锐利泛光，兼顾发丝级星芒层次与极低开销）。 */
   public static final int HAND_BLOOM_LEVELS = 4;

   /** 线性 HDR 手部背板拷贝（杜绝与主帧缓冲产生 FBO 自采样循环）。 */
   public final FxTarget backdrop = new FxTarget(FxTarget.Format.RGBA16F);
   /** 第一人称手部窗口空间深度拷贝（R32F，与 glDepthRange(0.0, 0.05) 严格对齐实现像素级自遮挡）。 */
   public final FxTarget handDepth = new FxTarget(FxTarget.Format.R32F);
   /** 仅包含 >0.65 高能星芒/窄刃脊/拔刀星波/护手星金节点的独立手部自发光缓冲。 */
   public final FxTarget handEmit = new FxTarget(FxTarget.Format.RGBA16F);

   /** 4 级局部手部 Bloom 金字塔。 */
   public final FxTarget[] bloomDown = new FxTarget[HAND_BLOOM_LEVELS];
   public final FxTarget[] bloomUp = new FxTarget[HAND_BLOOM_LEVELS];

   /** 1/4 分辨率第一人称微变形水平星芒乒乓缓冲（仅高能刃脊针尖抽出精致丝芒）。 */
   public final FxTarget streakA = new FxTarget(FxTarget.Format.RGBA16F);
   public final FxTarget streakB = new FxTarget(FxTarget.Format.RGBA16F);

   public StellarisHandTarget() {
      for (int i = 0; i < HAND_BLOOM_LEVELS; i++) {
         this.bloomDown[i] = new FxTarget(FxTarget.Format.RGBA16F);
         this.bloomUp[i] = new FxTarget(FxTarget.Format.RGBA16F);
      }
   }

   public void destroyAll() {
      this.backdrop.destroy();
      this.handDepth.destroy();
      this.handEmit.destroy();
      for (int i = 0; i < HAND_BLOOM_LEVELS; i++) {
         this.bloomDown[i].destroy();
         this.bloomUp[i].destroy();
      }
      this.streakA.destroy();
      this.streakB.destroy();
   }
}
