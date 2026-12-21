package QWQ.QingYi.annihilationbladeex.render_engine.gl;

import QWQ.QingYi.annihilationbladeex.AnnihilationBladeEX;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;

/**
 * ImmediatelyFast（1.6.x+ NeoForge 1.21.1）零硬依赖双向兼容桥接层。
 * <p>
 * 当客户端整合包启用 ImmediatelyFast 的 {@code hud_batching} / {@code screen_batching} 时，
 * 在本引擎切入自建离屏 FBO、执行 {@code glBlitFramebuffer} 或提交原始 GL 绘制前主动冲刷其挂起批处理缓冲，
 * 避免 GUI 圣晕、液态玻璃 / 碎镜黑洞 Tooltip 与 3D 铭文图集烘焙出现黑块或状态污染。
 * 未安装 ImmediatelyFast 时全程零开销静默跳过。
 */
@OnlyIn(Dist.CLIENT)
public final class ImmediatelyFastCompat {
   private static boolean resolved;
   private static boolean available;
   private static MethodHandle isHudBatchingHandle;
   private static MethodHandle tryForceDrawHudBuffersHandle;

   private ImmediatelyFastCompat() {
   }

   private static synchronized void resolve() {
      if (resolved) {
         return;
      }
      resolved = true;
      try {
         if (!ModList.get().isLoaded("immediatelyfast")) {
            return;
         }
         Class<?> cls = Class.forName(
            "net.raphimc.immediatelyfast.feature.batching.BatchingBuffers",
            false,
            ImmediatelyFastCompat.class.getClassLoader()
         );
         MethodHandles.Lookup lookup = MethodHandles.publicLookup();
         isHudBatchingHandle = lookup.findStatic(cls, "isHudBatching", MethodType.methodType(boolean.class));
         tryForceDrawHudBuffersHandle = lookup.findStatic(cls, "tryForceDrawHudBuffers", MethodType.methodType(void.class));
         available = true;
         AnnihilationBladeEX.LOGGER.info("[AnnihilationBladeEX FX] ImmediatelyFast detected; HUD/Screen batching flush bridge armed.");
      } catch (Throwable ignored) {
         available = false;
      }
   }

   public static boolean isAvailable() {
      resolve();
      return available;
   }

   /** 若当前正处于 ImmediatelyFast HUD 批处理态，则立即冲刷挂起批处理缓冲，保护后续自定义 FBO / Shader 绘制。 */
   public static void flushHudBatchingIfActive() {
      resolve();
      if (!available || isHudBatchingHandle == null || tryForceDrawHudBuffersHandle == null) {
         return;
      }
      try {
         boolean active = (boolean) isHudBatchingHandle.invokeExact();
         if (active) {
            tryForceDrawHudBuffersHandle.invokeExact();
         }
      } catch (Throwable ignored) {
      }
   }
}
