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
      // 取消频繁视野抽拉（零 FOV 抖动），仅保留极轻拔刀滚转仪式感
      this.rollVel += 4.2F;
   }

   @Override
   public void onSheathe(LocalPlayer player) {
      // 纳刀保持绝对定焦冷静，绝不反复回抽视野
   }

   /** 挥出高速空间撕裂斩弧时按斩击方向施加极克制的顺向镜头微倾（dirSign = ±1），严禁反复抽拉 FOV。 */
   public void kickSlashTilt(float dirSign, float strength) {
      if (!TerminusConfigSnapshot.current().customPoseMixinEnabled()) {
         return;
      }
      float s = Mth.clamp(strength, 0.15F, 1.0F);
      float sign = (dirSign >= 0.0F) ? 1.0F : -1.0F;
      this.rollVel += sign * (12.0F * s);
   }

   /** SE 2 裂界·神威蓄压期保持电影定焦沉稳（零 FOV 抽风、零滚转晃动，反衬世界撕裂威压）。 */
   public void kickWorldRiftPull(float strength) {
      // 故意留空：稳镜头才显空间撕裂的宏大重量感
   }

   /** SE 2 裂界·神威临界裂界瞬间仅施以极克制的微倾点触（绝不抽拉 FOV）。 */
   public void kickWorldRiftSnap(float spinSign, float strength) {
      if (!TerminusConfigSnapshot.current().customPoseMixinEnabled()) {
         return;
      }
      float s = Mth.clamp(strength, 0.10F, 0.85F);
      float sign = (spinSign >= 0.0F) ? 1.0F : -1.0F;
      this.rollVel += sign * (5.2F * s);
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
         float aRoll = 14.5F * 14.5F * (0.0F - this.rollDeg) - 2.0F * 0.90F * 14.5F * this.rollVel;
         this.rollVel += aRoll * dt;
         this.rollDeg = Mth.clamp(this.rollDeg + this.rollVel * dt, -1.65F, 1.65F);
         if (Math.abs(this.rollDeg) < 0.002F && Math.abs(this.rollVel) < 0.01F) {
            this.rollDeg = 0.0F;
            this.rollVel = 0.0F;
         }

         this.fovDelta = 0.0F;
         this.fovVel = 0.0F;
      }

      outRollAndFov[0] += this.rollDeg;
   }

   public void reset() {
      this.rollDeg = 0.0F;
      this.rollVel = 0.0F;
      this.fovDelta = 0.0F;
      this.fovVel = 0.0F;
      this.lastNs = 0L;
   }
}
