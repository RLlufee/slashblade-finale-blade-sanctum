package QWQ.QingYi.annihilationblade.render_engine.gl;

import QWQ.QingYi.annihilationblade.annihilation_blade.client.ClientBladeVision;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 星穹引擎云层抑制与夺夜退让控制器。
 * <p>
 * 原版 {@code LevelRenderer#renderClouds} 会以 {@code depthMask(true)} 写入主深度，
 * 在 SA「真空衰变·坍缩」夺夜 / 云洞期间若不取消，原版方云会戳破 {@code depth >= 0.9999} 的天空夺夜判定。
 * 本类只维护一个极轻量的渲染线程/客户端 tick 续期窗口：平时恒为 {@code false}（零开销），
 * 仅在夺夜、云洞或调试验证期间由客户端续期开启，同时自动通知 {@link ClientBladeVision} 退让持刀永昼。
 */
@OnlyIn(Dist.CLIENT)
public final class CloudSuppression {
   private static volatile int suppressTicks;
   private static volatile int skySuppressTicks;

   private CloudSuppression() {
   }

   /**
    * 在接下来 {@code ticks} 个客户端 tick 内抑制原版云层绘制，并同步退让持刀永昼视界。
    */
   public static void requestSuppress(int ticks) {
      if (ticks <= 0) {
         return;
      }
      if (ticks > suppressTicks) {
         suppressTicks = ticks;
      }
      ClientBladeVision.suppressFullbrightForTicks(ticks + 2);
   }

   /**
    * 在接下来 {@code ticks} 个客户端 tick 内抑制原版天空盒（太阳/月亮/默认白昼蓝天）与云层绘制，
    * 用于 SA「天空碎裂镜穹」与镜面蓝图夹层防原版太阳穿帮（Iris 光影开启时自动安全退让）。
    */
   public static void requestSkySuppress(int ticks) {
      if (ticks <= 0) {
         return;
      }
      requestSuppress(ticks);
      if (ticks > skySuppressTicks) {
         skySuppressTicks = ticks;
      }
   }

   /** 供客户端 Mixin 在 {@code LevelRenderer#renderClouds} 头部调用。 */
   public static boolean shouldSuppressVanillaClouds() {
      return suppressTicks > 0;
   }

   /** 供客户端 Mixin 在 {@code LevelRenderer#renderSky} 头部调用（光影开启时自动退让）。 */
   public static boolean shouldSuppressVanillaSky() {
      return skySuppressTicks > 0 && !FxCompat.shaderPackActive();
   }

   /** 返回当前剩余抑制 tick 数（供调试面板显示）。 */
   public static int remainingTicks() {
      return suppressTicks;
   }

   /** 返回当前剩余原版天空抑制 tick 数。 */
   public static int remainingSkyTicks() {
      return skySuppressTicks;
   }

   /** 每客户端 tick 衰减一次；在切世界/登出时请调用 {@link #clear()}。 */
   public static void tick() {
      int current = suppressTicks;
      if (current > 0) {
         suppressTicks = current - 1;
      }
      int currentSky = skySuppressTicks;
      if (currentSky > 0) {
         skySuppressTicks = currentSky - 1;
      }
   }

   /** 立即清除云层与天空抑制状态。 */
   public static void clear() {
      suppressTicks = 0;
      skySuppressTicks = 0;
   }
}
