package qwq.qingyi.annihilationblade.render.client.core;

import qwq.qingyi.annihilationblade.render_engine.EngineCameraShake;

/**
 * 旧版镜头震动兼容出口（已委托至 {@link EngineCameraShake}）。
 */
public final class FxCameraShake {
   /** 震动来源：把本帧的偏转角度（度）累加到 out = {yaw, pitch, roll}。 */
   @FunctionalInterface
   public interface Source {
      void contribute(float partialTick, float[] out);
   }

   private FxCameraShake() {
   }

   public static void addSource(Source source) {
      if (source != null) {
         EngineCameraShake.addSource(source::contribute);
      }
   }
}
