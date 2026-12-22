package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.spatial_fracture;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 湮灭之刃 SA「空间破碎·万象裂隙」真 3D 实景导演机位与三段居合特写姿态控制器。
 * <p>
 * 负责驱动实景破界前导（0 ~ 56t）与破镜回场（444 ~ 456t）：
 * <ul>
 *   <li><b>Shot 0（0~20t 居合压阵低机位特写）</b>：强制第三人称 {@code detached = true}，近景环绕施法者、冷靛湮灭之刃、
 *       背后断界神明环与前方依次张开的第一重黑曜主炮环；</li>
 *   <li><b>Shot 1（20~40t 穿环炮膛纵深俯仰）</b>：切至施法者右肩后侧，穿透双黑曜炮环直视 4 组卡钳咬合与炮口奇点吸气；</li>
 *   <li><b>Shot 2（40~56t 沿暗芯主光束俯冲碎屏）</b>：伴随空间断裂主光束高速俯冲撞向爆心，引爆真 3D 碎屏破界转场；</li>
 *   <li><b>Reentry（444~456t 破镜回场归位）</b>：自爆心上空平滑俯冲零跳变归零回玩家第一人称视角；</li>
 *   <li>内置 8 角近平面防穿墙碰撞检测与专属三段居合骨骼姿态 {@link #applyCloseUpPose}（0 冲突替代无尽星空仰天动作）。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusDirectorCamera {
   public static final TerminusDirectorCamera INSTANCE = new TerminusDirectorCamera();

   public enum Stage {
      INACTIVE("OFF"),
      SHOT0_IAIDO_STANCE("PROLOGUE-IAIDO"),
      SHOT1_CANNON_LOCK("PROLOGUE-CANNON"),
      SHOT2_BEAM_DIVE("PROLOGUE-DIVE"),
      REENTRY_RETURN("REENTRY-RETURN");

      public final String tag;

      Stage(String tag) {
         this.tag = tag;
      }
   }

   public record Pose(Vec3 position, float yawDeg, float pitchDeg, float rollDeg, float fovDeg, boolean detached) {
   }

   private static final double COLLISION_HALF_EXTENT = 0.24;
   private static final double COLLISION_PULLBACK = 0.28;

   private volatile boolean active;
   private volatile Stage stage = Stage.INACTIVE;
   private volatile float stageProgress;
   private volatile float poseWeight;
   private volatile int targetCasterId = -1;
   private volatile float currentRollDeg;
   private volatile float currentFovDeg = 70.0F;
   private volatile boolean overrideFov;
   private volatile boolean lockInput;

   private Vec3 casterAnchor = Vec3.ZERO;
   private Vec3 impactCenter = Vec3.ZERO;
   private Vec3 beamDir = new Vec3(0.0, 0.0, 1.0);
   private float lockedBodyYawDeg;
   private float ceilingClearance = 64.0F;
   private boolean enclosed;

   private TerminusDirectorCamera() {
   }

   public void beginSession(
      int casterId,
      Vec3 casterOrigin,
      Vec3 impactCenter,
      Vec3 beamDir,
      float ceilingClearance,
      boolean enclosed
   ) {
      Minecraft mc = Minecraft.getInstance();
      this.targetCasterId = casterId;
      this.casterAnchor = casterOrigin != null ? casterOrigin : Vec3.ZERO;
      this.impactCenter = impactCenter != null ? impactCenter : this.casterAnchor.add(0.0, 0.0, 16.0);
      this.beamDir = (beamDir != null && beamDir.lengthSqr() > 1.0E-5) ? beamDir.normalize() : new Vec3(0.0, 0.0, 1.0);
      this.ceilingClearance = Math.max(4.5F, ceilingClearance);
      this.enclosed = enclosed;

      Entity caster = resolveCaster(mc.level, casterId);
      if (caster instanceof LivingEntity le) {
         this.lockedBodyYawDeg = le.yBodyRot;
      } else if (caster != null) {
         this.lockedBodyYawDeg = caster.getYRot();
      } else {
         this.lockedBodyYawDeg = computeYawDeg(this.beamDir);
      }

      this.active = true;
      this.stage = Stage.SHOT0_IAIDO_STANCE;
      this.stageProgress = 0.0F;
      this.poseWeight = 1.0F;
      this.currentRollDeg = 0.0F;
      this.currentFovDeg = 52.0F;
      this.overrideFov = true;
      this.lockInput = true;
   }

   public void updateState(Stage newStage, float progress01, float casterPoseWeight, boolean lockUserInput) {
      if (newStage == Stage.INACTIVE) {
         this.deactivate();
         return;
      }
      this.active = true;
      this.stage = newStage;
      this.stageProgress = Mth.clamp(progress01, 0.0F, 1.0F);
      this.poseWeight = Mth.clamp(casterPoseWeight, 0.0F, 1.0F);
      this.lockInput = lockUserInput;
      this.overrideFov = true;
   }

   public void deactivate() {
      this.active = false;
      this.stage = Stage.INACTIVE;
      this.stageProgress = 0.0F;
      this.poseWeight = 0.0F;
      this.currentRollDeg = 0.0F;
      this.overrideFov = false;
      this.lockInput = false;
   }

   public boolean isActive() {
      return this.active && this.stage != Stage.INACTIVE;
   }

   public Stage stage() {
      return this.stage;
   }

   public float stageProgress() {
      return this.stageProgress;
   }

   public boolean shouldLockInput() {
      return this.isActive() && this.lockInput;
   }

   public float casterPoseWeight() {
      return this.poseWeight;
   }

   public float currentRollDeg() {
      return this.isActive() ? this.currentRollDeg : 0.0F;
   }

   public boolean isShowingCasterCloseUp(@Nullable Entity entity) {
      return this.isActive()
         && this.poseWeight > 0.01F
         && entity != null
         && entity.getId() == this.targetCasterId;
   }

   public double resolveMovieFov(double vanillaFov) {
      if (!this.isActive() || !this.overrideFov) {
         return vanillaFov;
      }
      if (this.stage == Stage.REENTRY_RETURN) {
         // [0.00..0.617] 4D 魔方迎面扑来神识极速坠向肉身（FOV 拉大至 96° 强化扑面压迫感）
         // [0.617..1.00] 442.2t 魔方轰然砸入眉心：FOV 瞬间受击内缩压扁至 0.85x 再弹性回弹归位 1.0x！
         float p = this.stageProgress;
         float baseFov = (float)vanillaFov;
         if (p < 0.617F) {
            float approach = Mth.clamp(p / 0.617F, 0.0F, 1.0F);
            float accel = approach * approach;
            return Mth.lerp(accel, Math.max(baseFov, 76.0F), Math.min(108.0F, baseFov + 26.0F));
         }
         float u = Mth.clamp((p - 0.617F) / 0.383F, 0.0F, 1.0F);
         // 阻尼弹簧冲击波：撞击刹那向内猛砸压缩，随后回弹稳稳锁回原版 FOV
         float crunch = (float)(Math.exp(-u * 5.8) * Math.cos(u * 11.5));
         return Mth.clamp(baseFov * (1.0F - 0.16F * crunch), 35.0F, 120.0F);
      }
      return this.currentFovDeg;
   }

   /**
    * 湮灭之刃专属 SA 三段特写骨骼姿态（替代无尽星空仰天动作，不破坏右臂拔刀剑 VMD 握持）：
    * Shot 0 沉肩压势按鞘 → Shot 1 左臂前探引动双环卡钳 → Shot 2 破界前倾直指爆心。
    */
   public boolean applyCloseUpPose(LivingEntity entity, PlayerModel<?> model, float w) {
      if (!this.isShowingCasterCloseUp(entity) || model == null || w <= 0.005F) {
         return false;
      }
      float p = this.stageProgress;
      switch (this.stage) {
         case SHOT0_IAIDO_STANCE -> {
            // 沉肩侧身压阵，冷峻微俯视炮口，左手稳扶腰间刀鞘蓄势
            model.body.xRot = Mth.lerp(w * 0.65F, model.body.xRot, 0.14F);
            model.body.yRot = Mth.lerp(w * 0.72F, model.body.yRot, -0.28F);
            model.head.xRot = Mth.lerp(w * 0.55F, model.head.xRot, 0.08F);
            model.leftArm.xRot = Mth.lerp(w * 0.88F, model.leftArm.xRot, -0.62F);
            model.leftArm.yRot = Mth.lerp(w * 0.88F, model.leftArm.yRot, 0.44F);
            model.leftArm.zRot = Mth.lerp(w * 0.88F, model.leftArm.zRot, 0.18F);
         }
         case SHOT1_CANNON_LOCK -> {
            // 左手平举向前展开引动双环与卡钳合拢，目光如刃直锁炮心
            float lift = smoothstep(0.0F, 0.45F, p);
            model.body.xRot = Mth.lerp(w * 0.55F, model.body.xRot, 0.06F);
            model.body.yRot = Mth.lerp(w * 0.65F, model.body.yRot, -0.18F);
            model.head.xRot = Mth.lerp(w * 0.60F, model.head.xRot, -0.06F);
            model.leftArm.xRot = Mth.lerp(w * 0.90F, model.leftArm.xRot, Mth.lerp(lift, -0.75F, -1.48F));
            model.leftArm.yRot = Mth.lerp(w * 0.90F, model.leftArm.yRot, 0.14F);
            model.leftArm.zRot = Mth.lerp(w * 0.90F, model.leftArm.zRot, -0.18F);
         }
         case SHOT2_BEAM_DIVE -> {
            // 破界斩开：身形大幅前倾，左臂后甩卸力收锋
            model.body.xRot = Mth.lerp(w * 0.75F, model.body.xRot, 0.24F);
            model.body.yRot = Mth.lerp(w * 0.75F, model.body.yRot, -0.34F);
            model.leftArm.xRot = Mth.lerp(w * 0.85F, model.leftArm.xRot, 0.36F);
            model.leftArm.zRot = Mth.lerp(w * 0.85F, model.leftArm.zRot, -0.38F);
         }
         default -> {
            return false;
         }
      }
      model.hat.copyFrom(model.head);
      model.jacket.copyFrom(model.body);
      model.leftSleeve.copyFrom(model.leftArm);
      model.rightSleeve.copyFrom(model.rightArm);
      return true;
   }

   @Nullable
   public Pose computeCameraPose(
      @Nullable BlockGetter level,
      @Nullable Entity cameraEntity,
      Vec3 vanillaEyePos,
      float vanillaYawDeg,
      float vanillaPitchDeg,
      float partialTick
   ) {
      if (!this.isActive()) {
         return null;
      }
      Minecraft mc = Minecraft.getInstance();
      Entity caster = resolveCaster(mc.level, this.targetCasterId);
      if (caster == null) {
         caster = cameraEntity != null ? cameraEntity : mc.player;
      }

      Vec3 casterFeet = this.casterAnchor;
      if (caster != null && !caster.isRemoved()) {
         casterFeet = new Vec3(
            Mth.lerp(partialTick, caster.xo, caster.getX()),
            Mth.lerp(partialTick, caster.yo, caster.getY()),
            Mth.lerp(partialTick, caster.zo, caster.getZ())
         );
      }
      Vec3 casterEye = casterFeet.add(0.0, 1.48, 0.0);
      Vec3 fwd = this.beamDir;
      Vec3 worldUp = Math.abs(fwd.y) > 0.92 ? new Vec3(0.0, 0.0, 1.0) : new Vec3(0.0, 1.0, 0.0);
      Vec3 right = fwd.cross(worldUp).normalize();
      Vec3 up = right.cross(fwd).normalize();

      float p = this.stageProgress;
      Vec3 desiredPos;
      Vec3 lookTarget;
      Vec3 collisionAnchor;
      float rollDeg;
      float fovDeg;

      switch (this.stage) {
         case SHOT0_IAIDO_STANCE -> {
            // 低机位正面斜侧环绕施法者，同框收入本尊、手中冷靛湮灭之刃与背后展开的断界神明环
            float ease = smoothstep(0.0F, 1.0F, p);
            double dist = this.enclosed ? Math.min(2.6, Math.max(1.8, this.ceilingClearance * 0.42)) : Mth.lerp(ease, 3.25, 2.75);
            float orbitRad = (float)Math.toRadians(Mth.lerp(ease, 28.0F, -22.0F));
            Vec3 radial = fwd.scale(Math.cos(orbitRad)).add(right.scale(Math.sin(orbitRad)));
            desiredPos = casterFeet.add(radial.scale(dist)).add(0.0, Mth.lerp(ease, 1.08, 1.48), 0.0);
            collisionAnchor = casterEye;
            lookTarget = casterFeet.add(0.0, 1.38, 0.0).add(fwd.scale(Mth.lerp(ease, 0.25, 1.35)));
            rollDeg = Mth.lerp(ease, -2.2F, 1.6F);
            fovDeg = Mth.lerp(ease, 50.0F, 45.0F);
         }
         case SHOT1_CANNON_LOCK -> {
            // 切至施法者右肩后侧微仰拍，透过第一重主环直视第二重破界炮膛 4 组卡钳合拢与奇点压缩！
            float ease = smoothstep(0.0F, 1.0F, p);
            double backDist = this.enclosed ? 2.4 : Mth.lerp(ease, 3.4, 2.6);
            double sideOff = this.enclosed ? 1.5 : Mth.lerp(ease, 2.1, 1.6);
            double upOff = this.enclosed ? Math.min(1.6, this.ceilingClearance * 0.35) : Mth.lerp(ease, 1.85, 2.15);
            desiredPos = casterEye.subtract(fwd.scale(backDist)).add(right.scale(sideOff)).add(up.scale(upOff * 0.55));
            collisionAnchor = casterEye;
            lookTarget = casterEye.add(fwd.scale(10.5)).lerp(this.impactCenter, 0.35);
            rollDeg = Mth.lerp(ease, 2.4F, -3.2F);
            fovDeg = Mth.lerp(ease, 66.0F, 58.0F);
         }
         case SHOT2_BEAM_DIVE -> {
            // 主光束爆射瞬间，镜头贴着暗芯主光束高速前冲逼近爆心，紧接 46~56t 碎屏破界！
            float accel = (float)Math.pow(p, 1.55);
            Vec3 startPos = casterEye.subtract(fwd.scale(1.8)).add(right.scale(1.5)).add(up.scale(1.1));
            Vec3 nearImpact = this.impactCenter.subtract(fwd.scale(Math.min(4.2, casterEye.distanceTo(this.impactCenter) * 0.25))).add(0.0, 1.2, 0.0);
            desiredPos = startPos.lerp(nearImpact, Mth.clamp(accel * 0.92F, 0.0F, 0.92F));
            collisionAnchor = casterEye.lerp(this.impactCenter, Mth.clamp(accel * 0.65F, 0.0F, 0.65F));
            lookTarget = this.impactCenter.add(0.0, 0.6, 0.0);
            rollDeg = Mth.lerp(accel, -3.0F, -9.5F);
            fovDeg = Mth.lerp(accel, 64.0F, 82.0F);
         }
         case REENTRY_RETURN -> {
            // [0.00..0.617 / 420~442.2t] 神识被高速扑来的 4D 魔方裹挟直贯本体（在魔方锁魂内腔中急速拉近）
            // [0.617..1.00 / 442.2~456t] 轰然砸入第一人称肉身（0 位移锁定 vanillaEyePos + 躯干仰头受击弹性后坐！）
            float impactSplit = 0.617F;
            if (p < impactSplit) {
               float u = Mth.clamp(p / impactSplit, 0.0F, 1.0F);
               // 指数加速砸向本体眼位，在 u=1.0（442.2t 撞击帧）精确命中 vanillaEyePos！
               float slamIn = u * u * (0.35F + 0.65F * u);
               float yawRad = (float)Math.toRadians(vanillaYawDeg);
               Vec3 backDir = new Vec3(Math.sin(yawRad), 0.0, -Math.cos(yawRad));
               double startUp = this.enclosed ? Math.min(3.8, Math.max(1.5, this.ceilingClearance * 0.36)) : 6.8;
               Vec3 startPos = vanillaEyePos.add(backDir.scale(this.enclosed ? 2.6 : 4.8)).add(0.0, startUp, 0.0);
               desiredPos = startPos.lerp(vanillaEyePos, slamIn);
               Vec3 safePos = resolveEightCornerCollision(level, vanillaEyePos, desiredPos);
               Vec3 toCenter = this.impactCenter.add(0.0, 1.6, 0.0).subtract(safePos);
               float startYaw = toCenter.lengthSqr() > 1.0E-4 ? computeYawDeg(toCenter) : vanillaYawDeg;
               float startPitch = toCenter.lengthSqr() > 1.0E-4 ? computePitchDeg(toCenter) : vanillaPitchDeg;
               this.currentRollDeg = Mth.lerp(slamIn, -7.5F, -4.8F);
               this.currentFovDeg = 92.0F;
               return new Pose(
                  safePos,
                  Mth.rotLerp(slamIn, startYaw, vanillaYawDeg),
                  Mth.lerp(slamIn, startPitch, vanillaPitchDeg),
                  this.currentRollDeg,
                  this.currentFovDeg,
                  slamIn < 0.96F
               );
            }

            // 442.2t 砸入本体后：100% 第一人称本体坐标，施加“神识砸进颅腔”的仰头微震与侧倾阻尼回正！
            float u = Mth.clamp((p - impactSplit) / (1.0F - impactSplit), 0.0F, 1.0F);
            float damp = (float)Math.exp(-u * 6.2);
            float pitchJolt = -4.6F * damp * Mth.cos(u * 13.5F);
            float yawJolt = 1.4F * damp * Mth.sin(u * 17.0F);
            this.currentRollDeg = -5.2F * damp * Mth.cos(u * 11.0F);
            this.currentFovDeg = 70.0F;
            return new Pose(
               vanillaEyePos,
               vanillaYawDeg + yawJolt,
               Mth.clamp(vanillaPitchDeg + pitchJolt, -89.5F, 89.5F),
               this.currentRollDeg,
               this.currentFovDeg,
               false
            );
         }
         default -> {
            return null;
         }
      }

      Vec3 safePos = resolveEightCornerCollision(level, collisionAnchor, desiredPos);
      Vec3 viewVec = lookTarget.subtract(safePos);
      if (viewVec.lengthSqr() < 1.0E-5) {
         viewVec = fwd;
      }
      this.currentRollDeg = rollDeg;
      this.currentFovDeg = fovDeg;
      return new Pose(safePos, computeYawDeg(viewVec), computePitchDeg(viewVec), rollDeg, fovDeg, true);
   }

   private static Vec3 resolveEightCornerCollision(@Nullable BlockGetter level, Vec3 anchor, Vec3 desired) {
      if (level == null) {
         return desired;
      }
      Vec3 delta = desired.subtract(anchor);
      double totalDist = delta.length();
      if (totalDist < 0.15) {
         return desired;
      }
      Vec3 dir = delta.scale(1.0 / totalDist);
      Vec3 ref = Math.abs(dir.y) > 0.92 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
      Vec3 u = dir.cross(ref).normalize().scale(COLLISION_HALF_EXTENT);
      Vec3 v = u.cross(dir).normalize().scale(COLLISION_HALF_EXTENT);

      double bestDist = totalDist;
      for (int sx = -1; sx <= 1; sx += 2) {
         for (int sy = -1; sy <= 1; sy += 2) {
            Vec3 off = u.scale(sx).add(v.scale(sy));
            BlockHitResult hit = level.clip(new ClipContext(
               anchor.add(off), desired.add(off), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()
            ));
            if (hit.getType() == HitResult.Type.BLOCK) {
               double hitDist = hit.getLocation().distanceTo(anchor.add(off)) - COLLISION_PULLBACK;
               if (hitDist < bestDist) {
                  bestDist = Math.max(0.35, hitDist);
               }
            }
         }
      }
      return anchor.add(dir.scale(bestDist));
   }

   @Nullable
   private static Entity resolveCaster(@Nullable ClientLevel level, int id) {
      return (level != null && id >= 0) ? level.getEntity(id) : null;
   }

   private static float computeYawDeg(Vec3 v) {
      return (float)(Math.toDegrees(Math.atan2(-v.x, v.z)));
   }

   private static float computePitchDeg(Vec3 v) {
      double h = Math.sqrt(v.x * v.x + v.z * v.z);
      return (float)(-Math.toDegrees(Math.atan2(v.y, Math.max(h, 1.0E-5))));
   }

   private static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
