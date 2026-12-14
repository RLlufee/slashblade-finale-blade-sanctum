package QWQ.QingYi.annihilationblade.annihilation_blade.render.pose;

import QWQ.QingYi.annihilationblade.annihilation_blade.item.AnnihilationBladeItemSupport;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationblade.render_engine.EngineHookRegistry;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineClock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.ModList;

/**
 * 第一人称拔刀出鞘滑移 / 居合压刀蓄劲 / 斩击回弹物理弹簧动力学（Step T2.3 · 能力 B5）。
 * <p>
 * 由 {@link QWQ.QingYi.annihilationblade.mixin.TerminusFirstPersonHandMixin} 通过 {@link EngineHookRegistry.FirstPersonHandHook} 调用；
 * 检测到 {@code firstperson} / {@code epicfight} 等第三方第一人称骨骼模组时自动零侵入让权。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusFirstPersonHandDynamics implements EngineHookRegistry.FirstPersonHandHook, TerminusPhaseState.CeremonyListener {
   public static final TerminusFirstPersonHandDynamics INSTANCE = new TerminusFirstPersonHandDynamics();

   private boolean compatChecked;
   private boolean conflictModPresent;

   // 拔刀滑出阻尼（1 -> 0 清脆推刀归位）与居合蓄力压刀阻尼（0 -> 1）
   private float drawSlidePos;
   private float drawSlideVel;
   private float chargeSinkPos;
   private float chargeSinkVel;
   private float slashRecoilPos;
   private float slashRecoilVel;
   private long lastNs;

   private TerminusFirstPersonHandDynamics() {
   }

   @Override
   public String hookId() {
      return "terminus_fp_hand";
   }

   @Override
   public void onUnsheathe(LocalPlayer player) {
      // 切出瞬间赋予干脆的出鞘滑移位移与清脆过冲刹停速度
      this.drawSlidePos = 1.0F;
      this.drawSlideVel = -1.6F;
   }

   @Override
   public void onSheathe(LocalPlayer player) {
      this.drawSlidePos = 0.0F;
      this.drawSlideVel = 0.0F;
      this.chargeSinkPos = 0.0F;
      this.chargeSinkVel = 0.0F;
   }

   /** 供虚空刀光管理器在高速重斩触发时注入一记极轻脆的手腕收劲回弹。 */
   public void kickSlashRecoil(float strength) {
      this.slashRecoilVel = Math.max(this.slashRecoilVel, Mth.clamp(strength, 0.1F, 1.0F) * 5.2F);
   }

   public boolean isAllowed() {
      if (!TerminusConfigSnapshot.current().customPoseMixinEnabled()) {
         return false;
      }
      if (!this.compatChecked) {
         this.compatChecked = true;
         ModList mods = ModList.get();
         this.conflictModPresent = mods.isLoaded("firstperson") || mods.isLoaded("firstpersonmod") || mods.isLoaded("epicfight");
      }
      return !this.conflictModPresent;
   }

   @Override
   public boolean tryPushPose(
      AbstractClientPlayer player,
      float partialTicks,
      InteractionHand hand,
      float swingProgress,
      ItemStack stack,
      float equipProgress,
      PoseStack poseStack
   ) {
      if (!this.isAllowed() || !AnnihilationBladeItemSupport.isAnnihilationBlade(stack)) {
         return false;
      }

      Minecraft mc = Minecraft.getInstance();
      boolean paused = mc != null && mc.isPaused();
      float dt = consumeDt();
      if (!paused) {
         float chargeTarget = (player.isUsingItem() && AnnihilationBladeItemSupport.isAnnihilationBlade(player.getUseItem()))
            ? Math.max(0.25F, TerminusPhaseState.chargeRatio())
            : 0.0F;
         this.stepSprings(chargeTarget, dt);
      }

      float sideSign = resolveHandSign(player, hand);
      float t = EngineClock.renderTimeSeconds();
      float liberation = TerminusPhaseState.liberationPhase();

      // 1. 极克制的空间微悬浮呼吸（幅度严格控制在 3.5mm 内，清冷克制绝不晃眼）
      float hoverY = Mth.sin(t * 2.1F) * 0.0035F;
      float hoverRoll = Mth.cos(t * 1.45F) * 0.45F;

      // 2. 拔刀出鞘清脆前推滑移 + 细微转刃入位
      float drawX = -sideSign * this.drawSlidePos * 0.085F;
      float drawY = -this.drawSlidePos * 0.055F;
      float drawZ = this.drawSlidePos * 0.115F;
      float drawPitch = -this.drawSlidePos * 14.5F;
      float drawRoll = sideSign * this.drawSlidePos * 10.0F;

      // 3. 居合蓄力压刀收劲 + 满蓄极微空间共鸣微颤（< 2.5mm，防眩晕）
      float chargeX = -sideSign * this.chargeSinkPos * 0.052F;
      float chargeY = -this.chargeSinkPos * 0.068F;
      float chargeZ = this.chargeSinkPos * 0.062F;
      float chargePitch = -this.chargeSinkPos * 11.0F;
      float chargeYaw = sideSign * this.chargeSinkPos * 8.5F;
      float tremorAmp = this.chargeSinkPos * (0.0010F + 0.0014F * liberation);
      float tremorX = Mth.sin(t * 58.0F) * tremorAmp;
      float tremorY = Mth.cos(t * 71.0F) * tremorAmp;

      // 4. 斩击收劲微回弹
      float recoilZ = this.slashRecoilPos * 0.036F;
      float recoilPitch = this.slashRecoilPos * 5.2F;

      poseStack.pushPose();
      poseStack.translate(drawX + chargeX + tremorX, hoverY + drawY + chargeY + tremorY, drawZ + chargeZ + recoilZ);
      poseStack.mulPose(Axis.XP.rotationDegrees(drawPitch + chargePitch + recoilPitch));
      poseStack.mulPose(Axis.YP.rotationDegrees(chargeYaw));
      poseStack.mulPose(Axis.ZP.rotationDegrees(hoverRoll + drawRoll));
      return true;
   }

   private void stepSprings(float chargeTarget, float dt) {
      // 拔刀滑出：微欠阻尼 (zeta=0.76) 带来清脆“出鞘入位”机械顿挫感
      float aDraw = 16.0F * 16.0F * (0.0F - this.drawSlidePos) - 2.0F * 0.76F * 16.0F * this.drawSlideVel;
      this.drawSlideVel += aDraw * dt;
      this.drawSlidePos = Mth.clamp(this.drawSlidePos + this.drawSlideVel * dt, -0.18F, 1.15F);
      if (Math.abs(this.drawSlidePos) < 0.001F && Math.abs(this.drawSlideVel) < 0.005F) {
         this.drawSlidePos = 0.0F;
         this.drawSlideVel = 0.0F;
      }

      // 居合压刀：临界阻尼 (zeta=0.96) 稳重沉肩
      float aCharge = 12.0F * 12.0F * (chargeTarget - this.chargeSinkPos) - 2.0F * 0.96F * 12.0F * this.chargeSinkVel;
      this.chargeSinkVel += aCharge * dt;
      this.chargeSinkPos = Mth.clamp(this.chargeSinkPos + this.chargeSinkVel * dt, 0.0F, 1.05F);

      // 斩击回弹：快速衰减回正
      float aRec = 18.0F * 18.0F * (0.0F - this.slashRecoilPos) - 2.0F * 0.88F * 18.0F * this.slashRecoilVel;
      this.slashRecoilVel += aRec * dt;
      this.slashRecoilPos = Mth.clamp(this.slashRecoilPos + this.slashRecoilVel * dt, -0.15F, 1.0F);
      if (Math.abs(this.slashRecoilPos) < 0.001F && Math.abs(this.slashRecoilVel) < 0.005F) {
         this.slashRecoilPos = 0.0F;
         this.slashRecoilVel = 0.0F;
      }
   }

   private static float resolveHandSign(AbstractClientPlayer player, InteractionHand hand) {
      HumanoidArm arm = (hand == InteractionHand.MAIN_HAND) ? player.getMainArm() : player.getMainArm().getOpposite();
      return (arm == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
   }

   private float consumeDt() {
      long now = System.nanoTime();
      float dt = this.lastNs == 0L ? (1.0F / 60.0F) : Mth.clamp((now - this.lastNs) / 1.0E9F, 0.0005F, 0.045F);
      this.lastNs = now;
      return dt;
   }

   public void reset() {
      this.drawSlidePos = 0.0F;
      this.drawSlideVel = 0.0F;
      this.chargeSinkPos = 0.0F;
      this.chargeSinkVel = 0.0F;
      this.slashRecoilPos = 0.0F;
      this.slashRecoilVel = 0.0F;
      this.lastNs = 0L;
   }
}
