package QWQ.QingYi.annihilationblade.annihilation_blade.render.pose;

import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationblade.render_engine.EngineCameraShake;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃低频电影镜头语言控制器（Step T2.3 · 能力 B5）。
 * <p>
 * 与高频震屏彻底解耦：通过临界阻尼弹簧为拔刀、纳刀与居合重斩提供极克制的
 * 顺斩向镜头微倾（{@code ±1.8° ~ ±2.4°}）与呼吸式 FOV 抽拉（{@code -1.8% ~ +2.4%}），
 * 受 {@code customPoseMixinEnabled} 与原版 {@code screenEffectScale} 双重护眼约束。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusCameraDynamics implements EngineCameraShake.CinematicMotionSource, TerminusPhaseState.CeremonyListener {
   public static final TerminusCameraDynamics INSTANCE = new TerminusCameraDynamics();

   private float rollDeg;
   private float rollVel;
   private float fovDelta;
   private float fovVel;
   private long lastNs;

   private TerminusCameraDynamics() {
   }

   @Override
   public void onUnsheathe(LocalPlayer player) {
      if (!TerminusConfigSnapshot.current().customPoseMixinEnabled()) {
         return;
      }
      // 拔刀瞬间干脆微推 FOV（+1.8%）制造空间骤然张开的利落呼吸感
      this.fovVel = Math.max(this.fovVel, 0.24F);
      this.rollVel += 7.5F;
   }

   @Override
   public void onSheathe(LocalPlayer player) {
      if (!TerminusConfigSnapshot.current().customPoseMixinEnabled()) {
         return;
      }
      // 纳刀瞬间极轻微内收 FOV（-1.4%）呼应空间合缝归位
      this.fovVel = Math.min(this.fovVel, -0.18F);
   }

   /** 挥出高速空间撕裂斩弧时按斩击方向施加顺向镜头微倾（dirSign = ±1）与极轻 FOV 抽拉。 */
   public void kickSlashTilt(float dirSign, float strength) {
      if (!TerminusConfigSnapshot.current().customPoseMixinEnabled()) {
         return;
      }
      float s = Mth.clamp(strength, 0.15F, 1.0F);
      float sign = (dirSign >= 0.0F) ? 1.0F : -1.0F;
      this.rollVel += sign * (18.0F * s);
      this.fovVel = Math.max(this.fovVel, 0.16F * s);
   }

   @Override
   public void contribute(float partialTick, float[] outRollAndFov) {
      if (!TerminusConfigSnapshot.current().customPoseMixinEnabled()) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      boolean paused = mc != null && mc.isPaused();
      long now = System.nanoTime();
      float dt = this.lastNs == 0L ? (1.0F / 60.0F) : Mth.clamp((now - this.lastNs) / 1.0E9F, 0.0005F, 0.045F);
      this.lastNs = now;

      if (!paused) {
         // 右键居合蓄力时极轻微内收视野（-2.2%）凝聚前方空间焦点
         float chargeFovTarget = -TerminusPhaseState.chargeRatio() * 0.022F;

         float aRoll = 11.0F * 11.0F * (0.0F - this.rollDeg) - 2.0F * 0.92F * 11.0F * this.rollVel;
         this.rollVel += aRoll * dt;
         this.rollDeg = Mth.clamp(this.rollDeg + this.rollVel * dt, -2.6F, 2.6F);
         if (Math.abs(this.rollDeg) < 0.002F && Math.abs(this.rollVel) < 0.01F) {
            this.rollDeg = 0.0F;
            this.rollVel = 0.0F;
         }

         float aFov = 10.5F * 10.5F * (chargeFovTarget - this.fovDelta) - 2.0F * 0.94F * 10.5F * this.fovVel;
         this.fovVel += aFov * dt;
         this.fovDelta = Mth.clamp(this.fovDelta + this.fovVel * dt, -0.035F, 0.032F);
         if (Math.abs(this.fovDelta - chargeFovTarget) < 1.0E-4F && Math.abs(this.fovVel) < 0.001F) {
            this.fovDelta = chargeFovTarget;
            this.fovVel = 0.0F;
         }
      }

      outRollAndFov[0] += this.rollDeg;
      outRollAndFov[1] += this.fovDelta;
   }

   public void reset() {
      this.rollDeg = 0.0F;
      this.rollVel = 0.0F;
      this.fovDelta = 0.0F;
      this.fovVel = 0.0F;
      this.lastNs = 0L;
   }
}
