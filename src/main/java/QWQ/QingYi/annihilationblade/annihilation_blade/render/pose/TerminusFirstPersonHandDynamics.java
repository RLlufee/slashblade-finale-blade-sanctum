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
   private float slashRollPos;
   private float slashRollVel;
   private float sheatheSnapPos;
   private float sheatheSnapVel;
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
      this.slashRecoilVel = Math.max(this.slashRecoilVel, Mth.clamp(strength, 0.1F, 1.0F) * 5.8F);
   }

   /** 供断空瞬闪连斩注入带方向的爆裂劈砍手腕压刃与强力回弹，消除第一人称挥空轻飘感。 */
   public void kickDankongSlash(float dirSign, float strength) {
      float s = Mth.clamp(strength, 0.2F, 1.25F);
      float sign = (dirSign >= 0.0F) ? 1.0F : -1.0F;
      this.slashRecoilVel = Math.max(this.slashRecoilVel, 9.6F * s);
      this.slashRollVel += sign * 11.5F * s;
   }

   /** 供断空纳刀合鞘齐斩爆点注入干脆的“压柄锁刃”顿挫冲击。 */
   public void kickSheatheSnap(float strength) {
      float s = Mth.clamp(strength, 0.25F, 1.25F);
      this.sheatheSnapVel = Math.max(this.sheatheSnapVel, 10.5F * s);
      this.slashRecoilVel = Math.max(this.slashRecoilVel, 7.2F * s);
   }

   /** 供 SE 2 裂界·神威临界拧断注入短促的“空间回弹震手”微反馈。 */
   public void kickWorldRiftSnap(float spinSign, float strength) {
      float s = Mth.clamp(strength, 0.2F, 1.15F);
      float sign = (spinSign >= 0.0F) ? 1.0F : -1.0F;
      this.slashRecoilVel = Math.max(this.slashRecoilVel, 6.4F * s);
      this.slashRollVel += sign * 7.8F * s;
   }

   /** 供 SE 6 虚无权域展开压界注入沉稳的“压腕沉刀”动势。 */
   public void kickDomainCast(float strength) {
      float s = Mth.clamp(strength, 0.2F, 1.2F);
      this.chargeSinkVel = Math.max(this.chargeSinkVel, 5.2F * s);
      this.sheatheSnapVel = Math.max(this.sheatheSnapVel, 6.0F * s);
   }

   /** 供 SE 6 虚无权域 CRT 归零瞬间注入极克制的清脆锁柄顿挫。 */
   public void kickDomainSnap(float strength) {
      float s = Mth.clamp(strength, 0.2F, 1.1F);
      this.sheatheSnapVel = Math.max(this.sheatheSnapVel, 8.8F * s);
      this.slashRecoilVel = Math.max(this.slashRecoilVel, 5.4F * s);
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

      // 4. 斩击收劲强回弹 + 断空斜劈压腕 + 纳刀合鞘顿挫锁刃
      float recoilX = -sideSign * this.slashRollPos * 0.048F;
      float recoilY = -this.sheatheSnapPos * 0.046F - Math.abs(this.slashRollPos) * 0.018F;
      float recoilZ = this.slashRecoilPos * 0.062F + this.sheatheSnapPos * 0.032F;
      float recoilPitch = this.slashRecoilPos * 9.2F - this.sheatheSnapPos * 12.5F;
      float recoilRoll = sideSign * this.slashRollPos * 14.5F;

      poseStack.pushPose();
      poseStack.translate(drawX + chargeX + tremorX + recoilX, hoverY + drawY + chargeY + tremorY + recoilY, drawZ + chargeZ + recoilZ);
      poseStack.mulPose(Axis.XP.rotationDegrees(drawPitch + chargePitch + recoilPitch));
      poseStack.mulPose(Axis.YP.rotationDegrees(chargeYaw - sideSign * this.slashRollPos * 7.5F));
      poseStack.mulPose(Axis.ZP.rotationDegrees(hoverRoll + drawRoll + recoilRoll));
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

      // 斩击回弹：略欠阻尼 (zeta=0.72) 赋予斩入后弹出的金属韧性感
      float aRec = 20.0F * 20.0F * (0.0F - this.slashRecoilPos) - 2.0F * 0.72F * 20.0F * this.slashRecoilVel;
      this.slashRecoilVel += aRec * dt;
      this.slashRecoilPos = Mth.clamp(this.slashRecoilPos + this.slashRecoilVel * dt, -0.22F, 1.25F);
      if (Math.abs(this.slashRecoilPos) < 0.001F && Math.abs(this.slashRecoilVel) < 0.005F) {
         this.slashRecoilPos = 0.0F;
         this.slashRecoilVel = 0.0F;
      }

      // 断空斜劈手腕侧压回弹
      float aRoll = 22.0F * 22.0F * (0.0F - this.slashRollPos) - 2.0F * 0.74F * 22.0F * this.slashRollVel;
      this.slashRollVel += aRoll * dt;
      this.slashRollPos = Mth.clamp(this.slashRollPos + this.slashRollVel * dt, -1.25F, 1.25F);
      if (Math.abs(this.slashRollPos) < 0.001F && Math.abs(this.slashRollVel) < 0.005F) {
         this.slashRollPos = 0.0F;
         this.slashRollVel = 0.0F;
      }

      // 纳刀合鞘锁刃顿挫弹簧
      float aSnap = 24.0F * 24.0F * (0.0F - this.sheatheSnapPos) - 2.0F * 0.68F * 24.0F * this.sheatheSnapVel;
      this.sheatheSnapVel += aSnap * dt;
      this.sheatheSnapPos = Mth.clamp(this.sheatheSnapPos + this.sheatheSnapVel * dt, -0.20F, 1.15F);
      if (Math.abs(this.sheatheSnapPos) < 0.001F && Math.abs(this.sheatheSnapVel) < 0.005F) {
         this.sheatheSnapPos = 0.0F;
         this.sheatheSnapVel = 0.0F;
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
      this.slashRollPos = 0.0F;
      this.slashRollVel = 0.0F;
      this.sheatheSnapPos = 0.0F;
      this.sheatheSnapVel = 0.0F;
      this.lastNs = 0L;
   }
}
