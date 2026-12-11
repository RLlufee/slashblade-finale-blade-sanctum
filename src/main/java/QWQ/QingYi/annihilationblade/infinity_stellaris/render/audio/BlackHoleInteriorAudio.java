package QWQ.QingYi.annihilationblade.infinity_stellaris.render.audio;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.cutscene.StellarisCutsceneController;
import javax.annotation.Nullable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import QWQ.QingYi.annihilationblade.render_engine.audio.AudioEngine;
import QWQ.QingYi.annihilationblade.render_engine.audio.AudioSilencer;
import QWQ.QingYi.annihilationblade.render_engine.audio.MemoryAudioStream;
/**
 * Step 9.7 D5 黑洞事件视界潜入奇观专属声景控制器（Step 9.8 外部 {@code .ogg} 接入）。
 * <p>
 * 与 {@code st_blackhole.fsh} 中的 {@code rhoInterior = camDist / (0.285 * R)} 与
 * {@code smoothstep(1.14, 0.94, rhoInterior)} 保持 100% 物理同源：
 * <ul>
 *   <li>当相机飞入事件视界（无论是 {@code /stellaris debug test blackhole} 还是实战 SA 巨型黑洞）且处于
 *       {@code CINEMATIC/ULTIMATE} 且开启配置时，瞬间触发 {@code blackhole_enter.ogg} 跨膜深渊重击，
 *       并无缝拉起 18.0s 无缝循环的 {@code blackhole_interior_drone.ogg} 黑曜圣殿深渊氛围音；</li>
 *   <li>同步通过 {@link AudioSilencer#setBlackHoleInteriorMix(float)} 将外界 7 路环境杂音柔缓压低至 16%，
 *       营造被事件视界隔绝于世的沉浸压迫感；</li>
 *   <li>带迟滞阈值与 1.25s 重入冷却，避免在视界边缘徘徊时连发重击；离开视界、暂停、切维或黑洞消散时平滑淡出归零。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class BlackHoleInteriorAudio {
   private static final float ENTER_THRESHOLD = 0.45F;
   private static final float EXIT_THRESHOLD = 0.12F;
   private static final int REENTER_COOLDOWN_TICKS = 25;

   private static float frameMaxMix;
   private static float smoothMix;
   private static boolean insideHorizon;
   private static int enterCooldownTicks;
   @Nullable private static AudioEngine.Handle enterHandle;
   @Nullable private static AudioEngine.Handle droneHandle;

   private BlackHoleInteriorAudio() {
   }

   /** 由黑洞渲染提交点每帧上报相机相对史瓦西半径的视界浸入强度（与 {@code st_blackhole.fsh} 同源）。 */
   public static void reportBlackHoleSample(double camDistCenter, float dynamicRadius, float fadeEnv) {
      if (dynamicRadius <= 0.08F || fadeEnv <= 0.04F) {
         return;
      }
      double rs = dynamicRadius * 0.285;
      float rho = (float)(camDistCenter / Math.max(rs, 1.0E-4));
      if (rho >= 1.14F) {
         return;
      }
      float mix = MemoryAudioStream.smoothstep(1.14F, 0.94F, rho) * Mth.clamp(fadeEnv * 1.4F, 0.0F, 1.0F);
      if (mix > frameMaxMix) {
         frameMaxMix = mix;
      }
   }

   /** 每客户端 tick 推进视界潜入状态机与声景包络。 */
   public static void tick(@Nullable ClientLevel level, boolean paused) {
      float reported = frameMaxMix;
      frameMaxMix = 0.0F;

      if (level == null) {
         clear();
         return;
      }
      if (paused) {
         return;
      }
      if (enterCooldownTicks > 0) {
         enterCooldownTicks--;
      }

      boolean allowed = EngineConfigSnapshot.current().blackHoleInteriorEnabled()
         && !StellarisCutsceneController.INSTANCE.isActive()
         && isInteriorQualityAllowed();
      float targetMix = allowed ? Mth.clamp(reported, 0.0F, 1.0F) : 0.0F;

      if (!insideHorizon && targetMix >= ENTER_THRESHOLD) {
         insideHorizon = true;
         if (enterCooldownTicks <= 0) {
            enterCooldownTicks = REENTER_COOLDOWN_TICKS;
            if (enterHandle != null && !enterHandle.isStopped()) {
               enterHandle.fadeOutAndStop(0.18F);
            }
            enterHandle = AudioEngine.playBlackHoleEnter(0.95F);
         }
         if (droneHandle == null || droneHandle.isStopped()) {
            droneHandle = AudioEngine.startBlackHoleInteriorDrone(0.76F);
         }
      } else if (insideHorizon && targetMix <= EXIT_THRESHOLD) {
         insideHorizon = false;
      }

      float desired = insideHorizon ? Math.max(targetMix, 0.35F) : targetMix;
      float rate = desired > smoothMix ? 0.28F : 0.14F;
      smoothMix += (desired - smoothMix) * rate;
      if (smoothMix < 0.008F && !insideHorizon) {
         smoothMix = 0.0F;
      }

      if (droneHandle != null) {
         if (smoothMix <= 0.008F && !insideHorizon) {
            droneHandle.fadeOutAndStop(0.24F);
            droneHandle = null;
         } else {
            droneHandle.setEnvelope(Mth.clamp(smoothMix, 0.0F, 1.0F));
         }
      }

      AudioSilencer.setBlackHoleInteriorMix(smoothMix);
   }

   public static boolean isInsideHorizon() {
      return insideHorizon;
   }

   public static float currentMix() {
      return smoothMix;
   }

   /** 切维度、登出、/stellaris debug clear 或资源重载时立即清零。 */
   public static void clear() {
      frameMaxMix = 0.0F;
      smoothMix = 0.0F;
      insideHorizon = false;
      enterCooldownTicks = 0;
      if (enterHandle != null) {
         enterHandle.stopNow();
         enterHandle = null;
      }
      if (droneHandle != null) {
         droneHandle.stopNow();
         droneHandle = null;
      }
      AudioSilencer.setBlackHoleInteriorMix(0.0F);
   }

   private static boolean isInteriorQualityAllowed() {
      ModConfig.StellarisQualityPreset preset = EnginePipeline.INSTANCE.quality().effectiveSpec().preset();
      return preset == ModConfig.StellarisQualityPreset.CINEMATIC
         || preset == ModConfig.StellarisQualityPreset.ULTIMATE;
   }
}
