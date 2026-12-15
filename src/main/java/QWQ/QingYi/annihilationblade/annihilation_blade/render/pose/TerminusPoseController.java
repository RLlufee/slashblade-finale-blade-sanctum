package QWQ.QingYi.annihilationblade.annihilation_blade.render.pose;

import QWQ.QingYi.annihilationblade.annihilation_blade.item.AnnihilationBladeItemSupport;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.blade.TerminusPhaseState;
import QWQ.QingYi.annihilationblade.render_engine.EngineCutsceneBridge;
import QWQ.QingYi.annihilationblade.render_engine.EngineHookRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.ModList;

/**
 * 湮灭之刃第三人称专属居合骨骼姿态控制器（Step T2.3 · 能力 B5）。
 * <p>
 * <ul>
 *   <li>接入 {@link EngineHookRegistry.PlayerPoseHook}，覆盖持刀居合待机、拔刀/纳刀瞬态、SA 右键蓄力双势、高频连斩动势，
 *       并预留 {@link ActionPose} 供 Step T3~T5 断空瞬闪、归墟反手偏折、虚无权域抬手压境与 SA 双环起阵直接调用；</li>
 *   <li>自动探测 {@code epicfight} / {@code bettercombat} 动作接管模组并平滑让权；严格同步外层皮肤部件防脱层。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPoseController implements EngineHookRegistry.PlayerPoseHook, TerminusPhaseState.CeremonyListener {
   public static final TerminusPoseController INSTANCE = new TerminusPoseController();

   /** 动作姿态状态枚举（含 Step T2 日常态 + Step T3~T5 技能预留态）。 */
   public enum ActionPose {
      NONE,
      IDLE_IAIDO,
      UNSHEATHE,
      SHEATHE,
      CHARGE_SA,
      COMBO_SLASH,
      DANKONG_FLASH,
      ECHO_GUARD,
      VOID_DOMINION_CAST,
      SA_CANON_CAST
   }

   private boolean compatChecked;
   private boolean externalPoseModPresent;

   private ActionPose forcedPose = ActionPose.NONE;
   private long forcedPoseUntilNs;
   private float unsheathePulse;
   private float sheathePulse;
   private long lastFrameNs;

   private TerminusPoseController() {
   }

   @Override
   public String hookId() {
      return "terminus_iaido_pose";
   }

   /** 供 Step T3~T5 技能系统短时指定专属动作姿态（毫秒级自动回归日常态）。 */
   public void triggerSkillPose(ActionPose pose, float durationSec) {
      if (pose == null || pose == ActionPose.NONE) {
         this.forcedPose = ActionPose.NONE;
         this.forcedPoseUntilNs = 0L;
         return;
      }
      this.forcedPose = pose;
      this.forcedPoseUntilNs = System.nanoTime() + (long)(Math.max(0.1F, durationSec) * 1.0E9F);
   }

   @Override
   public void onUnsheathe(LocalPlayer player) {
      this.unsheathePulse = 1.0F;
      this.sheathePulse = 0.0F;
   }

   @Override
   public void onSheathe(LocalPlayer player) {
      this.sheathePulse = 1.0F;
      this.unsheathePulse = 0.0F;
   }

   public boolean isAllowed() {
      if (!TerminusConfigSnapshot.current().customPoseMixinEnabled()) {
         return false;
      }
      if (!this.compatChecked) {
         this.compatChecked = true;
         ModList mods = ModList.get();
         this.externalPoseModPresent = mods.isLoaded("epicfight") || mods.isLoaded("bettercombat");
      }
      return !this.externalPoseModPresent;
   }

   @Override
   public void applyPose(
      LivingEntity entity,
      PlayerModel<?> model,
      float limbSwing,
      float limbSwingAmount,
      float ageInTicks,
      float netHeadYaw,
      float headPitch
   ) {
      if (entity == null || model == null || !this.isAllowed()) {
         return;
      }
      if (EngineCutsceneBridge.isShowingCasterCloseUp(entity)) {
         return;
      }
      if (!AnnihilationBladeItemSupport.isHoldingAnnihilationBlade(entity)) {
         return;
      }
      if (entity.isSwimming() || entity.isFallFlying() || entity.isPassenger() || entity.isSleeping()) {
         return;
      }

      Minecraft mc = Minecraft.getInstance();
      boolean isLocal = mc.player != null && mc.player.getId() == entity.getId();
      if (isLocal) {
         this.advanceLocalDecay(mc.isPaused());
      }

      float speedBlend = 1.0F - Mth.clamp(limbSwingAmount * 1.35F, 0.0F, 0.78F);
      boolean charging = entity.isUsingItem() && AnnihilationBladeItemSupport.isAnnihilationBlade(entity.getUseItem());
      float chargeRatio = isLocal ? TerminusPhaseState.chargeRatio() : (charging ? 0.85F : 0.0F);
      float momentum = isLocal ? TerminusPhaseState.swingMomentum() : 0.0F;
      float drawPulse = isLocal ? this.unsheathePulse : 0.0F;

      ActionPose activePose = this.resolvePose(isLocal, charging, momentum, drawPulse);
      if (activePose == ActionPose.NONE) {
         return;
      }

      float breath = Mth.sin(ageInTicks * 0.085F) * 0.025F;

      switch (activePose) {
         case CHARGE_SA -> {
            // 居合蓄势压境：躯干微沉微倾、左手稳扶腰间刀鞘、头微低凝视前方奇点（不夺右手 SlashBlade VMD 握柄轴向）
            float w = Mth.clamp(0.45F + chargeRatio * 0.55F, 0.0F, 1.0F);
            model.body.xRot = Mth.lerp(w * 0.55F, model.body.xRot, 0.14F);
            model.body.yRot = Mth.lerp(w * 0.65F, model.body.yRot, -0.24F);
            model.head.xRot = Mth.lerp(w * 0.35F, model.head.xRot, model.head.xRot + 0.06F);
            model.leftArm.xRot = Mth.lerp(w * 0.85F, model.leftArm.xRot, -0.58F + breath);
            model.leftArm.yRot = Mth.lerp(w * 0.85F, model.leftArm.yRot, 0.42F);
            model.leftArm.zRot = Mth.lerp(w * 0.85F, model.leftArm.zRot, 0.18F);
         }
         case UNSHEATHE -> {
            // 拔刀瞬态：左手向后轻推刀鞘、肩线利落侧转
            float w = Mth.clamp(drawPulse, 0.0F, 1.0F);
            model.body.yRot = Mth.lerp(w * 0.55F, model.body.yRot, -0.20F);
            model.leftArm.xRot = Mth.lerp(w * 0.78F, model.leftArm.xRot, -0.34F);
            model.leftArm.yRot = Mth.lerp(w * 0.78F, model.leftArm.yRot, 0.36F);
            model.leftArm.zRot = Mth.lerp(w * 0.78F, model.leftArm.zRot, -0.14F);
         }
         case COMBO_SLASH -> {
            // 高速连斩：肩线随动量微微展开，左手舒展平衡身法
            float w = Mth.clamp(momentum * 0.75F, 0.0F, 0.75F);
            model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, -0.42F);
            model.leftArm.zRot = Mth.lerp(w, model.leftArm.zRot, -0.34F);
         }
         case DANKONG_FLASH -> {
            // 断空瞬狱连闪：低重心前倾突进居合斩势，左臂后甩蓄劲、肩线凌厉切入
            model.body.xRot = Mth.lerp(0.75F, model.body.xRot, 0.26F);
            model.body.yRot = Mth.lerp(0.78F, model.body.yRot, -0.34F);
            model.head.xRot = Mth.lerp(0.45F, model.head.xRot, model.head.xRot + 0.08F);
            model.leftArm.xRot = Mth.lerp(0.86F, model.leftArm.xRot, 0.42F);
            model.leftArm.yRot = Mth.lerp(0.86F, model.leftArm.yRot, -0.22F);
            model.leftArm.zRot = Mth.lerp(0.86F, model.leftArm.zRot, -0.36F);
         }
         case SHEATHE -> {
            // 断空纳刀合鞘：沉肩微侧立身、左手稳按腰间刀鞘口定格处决
            model.body.xRot = Mth.lerp(0.68F, model.body.xRot, 0.08F);
            model.body.yRot = Mth.lerp(0.82F, model.body.yRot, -0.28F);
            model.head.xRot = Mth.lerp(0.42F, model.head.xRot, model.head.xRot + 0.09F);
            model.leftArm.xRot = Mth.lerp(0.90F, model.leftArm.xRot, -0.68F);
            model.leftArm.yRot = Mth.lerp(0.90F, model.leftArm.yRot, 0.48F);
            model.leftArm.zRot = Mth.lerp(0.90F, model.leftArm.zRot, 0.22F);
         }
         case VOID_DOMINION_CAST, SA_CANON_CAST -> {
            // 领域压境 / SA 双环起阵预留姿态：左手舒展抬掌压界
            model.head.xRot = Mth.lerp(0.65F, model.head.xRot, -0.14F);
            model.leftArm.xRot = Mth.lerp(0.82F, model.leftArm.xRot, -1.28F);
            model.leftArm.yRot = Mth.lerp(0.82F, model.leftArm.yRot, 0.18F);
            model.leftArm.zRot = Mth.lerp(0.82F, model.leftArm.zRot, -0.26F);
         }
         case IDLE_IAIDO -> {
            // 常态冷峻居合持刀势：极克制沉肩侧身、左手自然虚按鞘口，跑步时平滑淡出不僵硬
            float w = speedBlend * 0.62F;
            if (w > 0.02F) {
               model.body.yRot = Mth.lerp(w * 0.45F, model.body.yRot, -0.11F);
               model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, -0.28F + breath);
               model.leftArm.yRot = Mth.lerp(w, model.leftArm.yRot, 0.28F);
               model.leftArm.zRot = Mth.lerp(w, model.leftArm.zRot, 0.10F);
            }
         }
         default -> {
            return;
         }
      }

      // 严格同步皮肤外层（袖套/外套/帽檐），杜绝第三人称皮肤分层穿帮
      model.hat.copyFrom(model.head);
      model.jacket.copyFrom(model.body);
      model.leftSleeve.copyFrom(model.leftArm);
      model.rightSleeve.copyFrom(model.rightArm);
   }

   private ActionPose resolvePose(boolean isLocal, boolean charging, float momentum, float drawPulse) {
      if (isLocal && this.forcedPose != ActionPose.NONE) {
         if (System.nanoTime() <= this.forcedPoseUntilNs) {
            return this.forcedPose;
         }
         this.forcedPose = ActionPose.NONE;
      }
      if (charging) {
         return ActionPose.CHARGE_SA;
      }
      if (drawPulse > 0.08F) {
         return ActionPose.UNSHEATHE;
      }
      if (momentum > 0.42F) {
         return ActionPose.COMBO_SLASH;
      }
      return ActionPose.IDLE_IAIDO;
   }

   private void advanceLocalDecay(boolean paused) {
      long now = System.nanoTime();
      float dt = this.lastFrameNs == 0L ? (1.0F / 60.0F) : Mth.clamp((now - this.lastFrameNs) / 1.0E9F, 0.0005F, 0.05F);
      this.lastFrameNs = now;
      if (paused) {
         return;
      }
      if (this.unsheathePulse > 0.0F) {
         this.unsheathePulse = Math.max(0.0F, this.unsheathePulse - dt * 2.8F);
      }
      if (this.sheathePulse > 0.0F) {
         this.sheathePulse = Math.max(0.0F, this.sheathePulse - dt * 3.4F);
      }
   }

   public void reset() {
      this.forcedPose = ActionPose.NONE;
      this.forcedPoseUntilNs = 0L;
      this.unsheathePulse = 0.0F;
      this.sheathePulse = 0.0F;
      this.lastFrameNs = 0L;
   }
}
