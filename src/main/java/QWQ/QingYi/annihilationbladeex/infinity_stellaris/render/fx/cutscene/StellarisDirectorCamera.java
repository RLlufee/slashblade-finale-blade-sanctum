package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.cutscene;

import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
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

import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.presence.StellarisPresenceController;
/**
 * 星穹引擎真 3D 实景电影导演相机引擎（配合 {@code StellarisCameraMixin} / {@code StellarisMouseLockMixin} / {@code StellarisPlayerPoseMixin}）。
 * <p>
 * 负责驱动双栖过场的实景真 3D 机位：
 * <ul>
 *   <li><b>Shot 0（剑主降世低机位特写）</b>：强制第三人称 {@code detached = true}，近景环绕施法者本尊皮肤、手中无尽星空与瞬间全显的三轴浑天仪×六翼；</li>
 *   <li><b>Shot 1a（高空斜俯全景硬切）</b>：硬切高空摇臂广角，俯瞰真实 Minecraft 山川入夜、薄膜真空泡横扫与七星点火；</li>
 *   <li><b>Shot 1b（沿中心光柱垂直冲云升维）</b>：急剧仰拍沿引流光柱冲向 Beer-Powder 云洞，无缝交接外太空光追；</li>
 *   <li><b>Reentry（喷流俯冲平滑归还眼位）</b>：过场尾段自高空极速滑落并零跳变归零回玩家第一人称真实视角；</li>
 *   <li>全机位内置 8 角视锥截面防穿墙碰撞检测与客户端有效视距边界钳位，低矮洞穴与下界基岩顶绝不穿模露底。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisDirectorCamera {
   public static final StellarisDirectorCamera INSTANCE = new StellarisDirectorCamera();

   /** 真 3D 实景导演机位阶段枚举。 */
   public enum Stage {
      INACTIVE("OFF"),
      SHOT0_CLOSEUP("3D-CLOSEUP"),
      SHOT1A_OVERLOOK("3D-OVERLOOK"),
      SHOT1B_ASCENT("3D-ASCENT"),
      REENTRY_RETURN("3D-RETURN");

      public final String tag;

      Stage(String tag) {
         this.tag = tag;
      }
   }

   /** 每帧计算出的已防穿墙 3D 实景相机位姿。 */
   public record Pose(
      Vec3 position,
      float yawDeg,
      float pitchDeg,
      float rollDeg,
      float fovDeg,
      boolean detached
   ) {
   }

   private static final double COLLISION_HALF_EXTENT = 0.24;
   private static final double COLLISION_PULLBACK = 0.30;

   private volatile boolean active;
   private volatile Stage stage = Stage.INACTIVE;
   private volatile float stageProgress;
   private volatile float casterPoseWeight;
   private volatile float stageFxAlpha;
   private volatile int targetCasterId = -1;
   private volatile float currentRollDeg;
   private volatile float currentFovDeg = 70.0F;
   private volatile boolean overrideFov;
   private volatile boolean lockMouse;

   private Vec3 domainCenter = Vec3.ZERO;
   private Vec3 lockedCasterFeet = Vec3.ZERO;
   private float lockedBodyYawDeg;
   private float zoneRadius = 64.0F;
   private float ceilingClearance = 128.0F;
   private float cloudBaseRelY = 64.0F;
   private boolean enclosedSpace;
   private long seed;
   private boolean presenceSnapRequested;

   private StellarisDirectorCamera() {
   }

   /** 绑定一次双栖实战/调试过场的真 3D 实景导演上下文。 */
   public void beginSession(
      int casterId,
      Vec3 domainCenter,
      float zoneRadius,
      float ceilingClearance,
      float cloudBaseRelY,
      boolean enclosedSpace,
      long seed
   ) {
      Minecraft mc = Minecraft.getInstance();
      this.targetCasterId = casterId;
      this.domainCenter = domainCenter != null ? domainCenter : Vec3.ZERO;
      this.zoneRadius = Mth.clamp(zoneRadius, 16.0F, 96.0F);
      this.ceilingClearance = Math.max(5.5F, ceilingClearance);
      this.cloudBaseRelY = Math.max(24.0F, cloudBaseRelY);
      this.enclosedSpace = enclosedSpace;
      this.seed = seed;

      Entity caster = resolveCaster(mc.level, casterId);
      if (caster != null) {
         this.lockedCasterFeet = caster.position();
         this.lockedBodyYawDeg = (caster instanceof LivingEntity le) ? le.yBodyRot : caster.getYRot();
      } else if (mc.player != null) {
         this.lockedCasterFeet = mc.player.position();
         this.lockedBodyYawDeg = mc.player.yBodyRot;
      } else {
         this.lockedCasterFeet = this.domainCenter;
         this.lockedBodyYawDeg = 0.0F;
      }

      this.active = true;
      this.stage = Stage.SHOT0_CLOSEUP;
      this.stageProgress = 0.0F;
      this.casterPoseWeight = 1.0F;
      this.stageFxAlpha = 1.0F;
      this.currentRollDeg = 0.0F;
      this.currentFovDeg = 46.0F;
      this.overrideFov = true;
      this.lockMouse = true;
      this.presenceSnapRequested = true;
   }

   /** 由 {@link StellarisCutsceneController} 每帧按当前过场拍点推进导演机位状态。 */
   public void updateState(Stage newStage, float progress01, float poseWeight, float fxAlpha, boolean lockMouseLook) {
      if (newStage == Stage.INACTIVE) {
         this.deactivate();
         return;
      }
      boolean newlyActivated = !this.active;
      this.active = true;
      this.stage = newStage;
      this.stageProgress = Mth.clamp(progress01, 0.0F, 1.0F);
      this.casterPoseWeight = Mth.clamp(poseWeight, 0.0F, 1.0F);
      this.stageFxAlpha = Mth.clamp(fxAlpha, 0.0F, 1.0F);
      this.lockMouse = lockMouseLook;
      this.overrideFov = true;
      if (newlyActivated && newStage == Stage.SHOT0_CLOSEUP) {
         this.presenceSnapRequested = true;
      }
   }

   /** 立即释放导演相机，零延迟归还玩家自由操控。 */
   public void deactivate() {
      this.active = false;
      this.stage = Stage.INACTIVE;
      this.stageProgress = 0.0F;
      this.casterPoseWeight = 0.0F;
      this.stageFxAlpha = 0.0F;
      this.currentRollDeg = 0.0F;
      this.overrideFov = false;
      this.lockMouse = false;
      this.presenceSnapRequested = false;
   }

   public boolean isActive() {
      return this.active && this.stage != Stage.INACTIVE;
   }

   public boolean isDetachedActive() {
      return this.isActive();
   }

   public boolean shouldLockMouseLook() {
      return this.isActive() && this.lockMouse;
   }

   public Stage stage() {
      return this.stage;
   }

   public float stageProgress() {
      return this.stageProgress;
   }

   public float stageFxAlpha() {
      return this.stageFxAlpha;
   }

   public int targetCasterId() {
      return this.targetCasterId;
   }

   public Vec3 domainCenter() {
      return this.domainCenter;
   }

   public float lockedBodyYawDeg() {
      return this.lockedBodyYawDeg;
   }

   public boolean enclosedSpace() {
      return this.enclosedSpace;
   }

   public float ceilingClearance() {
      return this.ceilingClearance;
   }

   public float cloudBaseRelY() {
      return this.cloudBaseRelY;
   }

   public long seed() {
      return this.seed;
   }

   /** 供 {@link StellarisPresenceController} 消费一次性背翼瞬间全显请求。 */
   public boolean consumePresenceSnapRequest() {
      if (this.presenceSnapRequested) {
         this.presenceSnapRequested = false;
         return true;
      }
      return false;
   }

   /** 供 {@code StellarisPlayerPoseMixin} 判定当前实体是否处于施法本尊特写状态。 */
   public boolean isShowingCasterCloseUp(@Nullable Entity entity) {
      return this.isActive()
         && this.casterPoseWeight > 0.01F
         && entity != null
         && entity.getId() == this.targetCasterId;
   }

   public float casterPoseWeight() {
      return this.casterPoseWeight;
   }

   public float currentRollDeg() {
      return this.isActive() ? this.currentRollDeg : 0.0F;
   }

   /** 供 {@code FxCameraShake#onComputeFov} 解析当前帧电影绝对视野角。 */
   public double resolveMovieFov(double vanillaFov) {
      if (!this.isActive() || !this.overrideFov) {
         return vanillaFov;
      }
      if (this.stage == Stage.REENTRY_RETURN) {
         float t = smoothstep(0.0F, 1.0F, this.stageProgress);
         return Mth.lerp(t, this.currentFovDeg, (float)vanillaFov);
      }
      return this.currentFovDeg;
   }

   /**
    * 供 {@code StellarisCameraMixin} 在 {@code Camera#setup} 尾部调用：
    * 解析当帧 3D 世界导演机位，经过 8 角视锥防穿墙与有效视距边界钳位后返回安全位姿。
    */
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
      ClientLevel clientLevel = mc.level;
      Entity caster = resolveCaster(clientLevel, this.targetCasterId);
      if (caster == null) {
         caster = cameraEntity != null ? cameraEntity : mc.player;
      }

      Vec3 casterFeet = this.lockedCasterFeet;
      float bodyYawDeg = this.lockedBodyYawDeg;
      if (caster != null && !caster.isRemoved()) {
         casterFeet = new Vec3(
            Mth.lerp(partialTick, caster.xo, caster.getX()),
            Mth.lerp(partialTick, caster.yo, caster.getY()),
            Mth.lerp(partialTick, caster.zo, caster.getZ())
         );
         if (caster instanceof LivingEntity le) {
            bodyYawDeg = Mth.rotLerp(partialTick, le.yBodyRotO, le.yBodyRot);
         } else {
            bodyYawDeg = Mth.rotLerp(partialTick, caster.yRotO, caster.getYRot());
         }
      }

      double maxReach = Math.max(40.0, mc.options.getEffectiveRenderDistance() * 16.0 - 24.0);
      float p = this.stageProgress;
      Vec3 desiredPos;
      Vec3 lookTarget;
      Vec3 collisionAnchor;
      float rollDeg;
      float fovDeg;

      switch (this.stage) {
         case SHOT0_CLOSEUP -> {
            // 剑主降世低机位环绕特写：正面斜侧同时收入皮肤、无尽星空刀体与背后三轴浑天仪×六翼
            float ease = smoothstep(0.0F, 1.0F, p);
            float bodyRad = (float)Math.toRadians(bodyYawDeg);
            Vec3 forward = new Vec3(-Math.sin(bodyRad), 0.0, Math.cos(bodyRad));
            Vec3 right = new Vec3(-forward.z, 0.0, forward.x);

            float orbitDeg = Mth.lerp(ease, 30.0F, -14.0F);
            float orbitRad = (float)Math.toRadians(orbitDeg);
            double dist = Mth.lerp(ease, 3.05, 2.42);
            if (this.enclosedSpace) {
               dist = Math.min(dist, Math.max(1.85, this.ceilingClearance * 0.45));
            }
            double camY = Mth.lerp(ease, 1.15, 1.56);
            Vec3 radialDir = forward.scale(Math.cos(orbitRad)).add(right.scale(Math.sin(orbitRad)));
            desiredPos = casterFeet.add(radialDir.scale(dist)).add(0.0, camY, 0.0);
            collisionAnchor = casterFeet.add(0.0, 1.38, 0.0);
            // 视线随浑天仪脱体升空缓缓抬升
            lookTarget = casterFeet.add(0.0, Mth.lerp(ease, 1.36, 1.92), 0.0);
            rollDeg = Mth.lerp(ease, -2.4F, 2.0F);
            fovDeg = Mth.lerp(ease, 48.0F, 40.0F);
         }
         case SHOT1A_OVERLOOK -> {
            // 硬切高空斜俯全景机位：俯瞰 64m 量子星图、薄膜真空泡横扫与七星点火
            float ease = smoothstep(0.0F, 1.0F, p);
            float yawBaseRad = (float)Math.toRadians(this.lockedBodyYawDeg) + 0.55F;
            float sweepAng = yawBaseRad + Mth.lerp(ease, -0.18F, 0.20F);
            double horiz = this.enclosedSpace
               ? Math.min(20.0, Math.max(7.5, this.ceilingClearance * 0.95))
               : Math.min(maxReach * 0.65, Mth.lerp(ease, 31.0, 38.0));
            double elevY = this.enclosedSpace
               ? Math.min(Math.max(4.0, this.ceilingClearance - 1.6), Math.max(4.5, this.ceilingClearance * 0.72))
               : Mth.lerp(ease, 25.0, 35.0);
            desiredPos = this.domainCenter.add(Math.cos(sweepAng) * horiz, elevY, Math.sin(sweepAng) * horiz);
            desiredPos = clampWithinReach(casterFeet, desiredPos, maxReach);
            collisionAnchor = this.domainCenter.add(0.0, Math.min(4.5, Math.max(2.0, this.ceilingClearance * 0.35)), 0.0);
            lookTarget = this.domainCenter.add(0.0, Mth.lerp(ease, 3.5, 9.5), 0.0);
            rollDeg = Mth.lerp(ease, -2.6F, 1.2F);
            fovDeg = Mth.lerp(ease, 78.0F, 74.0F);
         }
         case SHOT1B_ASCENT -> {
            // 沿中心引流光柱垂直极速破云冲霄（仰拍直刺银边云洞！）
            float accel = (float)Math.pow(p, 1.72);
            float spinAng = (float)Math.toRadians(this.lockedBodyYawDeg) + p * 0.85F;
            double startH = this.enclosedSpace ? Math.min(4.5, this.ceilingClearance * 0.32) : 11.0;
            double endH = this.enclosedSpace
               ? Math.max(startH + 1.5, this.ceilingClearance - 1.5)
               : Math.min(this.cloudBaseRelY + 14.0, Math.min(maxReach * 0.88, 78.0));
            double curH = Mth.lerp(accel, startH, endH);
            double colOffsetR = Mth.lerp(p, 6.2, 2.8);
            desiredPos = this.domainCenter.add(Math.cos(spinAng) * colOffsetR, curH, Math.sin(spinAng) * colOffsetR);
            desiredPos = clampWithinReach(casterFeet, desiredPos, maxReach);
            collisionAnchor = this.domainCenter.add(0.0, Math.min(curH, 4.0), 0.0);
            // 镜头急剧仰头直冲云洞核心
            double lookUpDelta = Mth.lerp(smoothstep(0.0F, 0.85F, p), 18.0, 56.0);
            lookTarget = this.domainCenter.add(0.0, curH + lookUpDelta, 0.0);
            rollDeg = Mth.lerp(smoothstep(0.0F, 1.0F, p), 0.0F, -14.5F);
            fovDeg = Mth.lerp(accel, 74.0F, 92.0F);
         }
         case REENTRY_RETURN -> {
            // 452~460t：随外太空 S3 喷流俯冲平滑落回玩家真实眼位（0 跳变归还自由视角！）
            float t = smoothstep(0.0F, 1.0F, p);
            float easeOut = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
            float yawRad = (float)Math.toRadians(vanillaYawDeg);
            Vec3 backDir = new Vec3(Math.sin(yawRad), 0.0, -Math.cos(yawRad));
            double startUp = this.enclosedSpace ? Math.min(6.0, Math.max(2.0, this.ceilingClearance * 0.42)) : 12.5;
            double startBack = this.enclosedSpace ? 4.2 : 8.5;
            Vec3 startPos = vanillaEyePos.add(backDir.scale(startBack)).add(0.0, startUp, 0.0);
            desiredPos = startPos.lerp(vanillaEyePos, easeOut);
            collisionAnchor = vanillaEyePos;

            Vec3 safePos = resolveEightCornerCollision(level, collisionAnchor, desiredPos);
            // 朝向由俯视爆心平滑对齐玩家真实第一人称朝向
            Vec3 toDomain = this.domainCenter.add(0.0, 14.0, 0.0).subtract(safePos);
            float startYaw = toDomain.lengthSqr() > 1.0E-4 ? computeYawDeg(toDomain) : vanillaYawDeg;
            float startPitch = toDomain.lengthSqr() > 1.0E-4 ? computePitchDeg(toDomain) : vanillaPitchDeg;
            float finalYaw = Mth.rotLerp(easeOut, startYaw, vanillaYawDeg);
            float finalPitch = Mth.lerp(easeOut, startPitch, vanillaPitchDeg);
            this.currentRollDeg = Mth.lerp(easeOut, -8.5F, 0.0F);
            this.currentFovDeg = 82.0F;
            return new Pose(safePos, finalYaw, finalPitch, this.currentRollDeg, this.currentFovDeg, easeOut < 0.92F);
         }
         default -> {
            return null;
         }
      }

      Vec3 safePos = resolveEightCornerCollision(level, collisionAnchor, desiredPos);
      Vec3 viewVec = lookTarget.subtract(safePos);
      if (viewVec.lengthSqr() < 1.0E-5) {
         viewVec = new Vec3(0.0, 0.0, 1.0);
      }
      float yaw = computeYawDeg(viewVec);
      float pitch = computePitchDeg(viewVec);
      this.currentRollDeg = rollDeg;
      this.currentFovDeg = fovDeg;
      return new Pose(safePos, yaw, pitch, rollDeg, fovDeg, true);
   }

   /** 8 角近平面截面碰撞检测防穿墙（100% 原创实现，杜绝低矮山洞/树木穿模）。 */
   private static Vec3 resolveEightCornerCollision(@Nullable BlockGetter level, Vec3 anchor, Vec3 desired) {
      if (level == null) {
         return desired;
      }
      Vec3 delta = desired.subtract(anchor);
      double dist = delta.length();
      if (dist < 0.25) {
         return desired;
      }
      Vec3 dir = delta.scale(1.0 / dist);
      Vec3 upRef = Math.abs(dir.y) > 0.94 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0);
      Vec3 side = dir.cross(upRef).normalize();
      Vec3 orthoUp = side.cross(dir).normalize();

      double bestDist = dist;
      // 中心主射线 + 8 偏移角截面射线（4 正交角 + 4 对角）
      for (int i = -1; i <= 1; i++) {
         for (int j = -1; j <= 1; j++) {
            Vec3 off = side.scale(i * COLLISION_HALF_EXTENT).add(orthoUp.scale(j * COLLISION_HALF_EXTENT));
            Vec3 from = anchor.add(off);
            Vec3 to = desired.add(off);
            BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.BLOCK) {
               double hitDist = hit.getLocation().distanceTo(from);
               if (hitDist < bestDist) {
                  bestDist = hitDist;
               }
            }
         }
      }
      if (bestDist < dist) {
         double safeDist = Math.max(0.45, bestDist - COLLISION_PULLBACK);
         return anchor.add(dir.scale(safeDist));
      }
      return desired;
   }

   private static Vec3 clampWithinReach(Vec3 origin, Vec3 target, double maxReach) {
      double dx = target.x - origin.x;
      double dz = target.z - origin.z;
      double horiz = Math.hypot(dx, dz);
      if (horiz > maxReach && horiz > 1.0E-4) {
         double scale = maxReach / horiz;
         return new Vec3(origin.x + dx * scale, target.y, origin.z + dz * scale);
      }
      return target;
   }

   @Nullable
   private static Entity resolveCaster(@Nullable ClientLevel level, int casterId) {
      if (level == null || casterId < 0) {
         return null;
      }
      Entity e = level.getEntity(casterId);
      return (e != null && !e.isRemoved()) ? e : null;
   }

   private static float computeYawDeg(Vec3 look) {
      return (float)(Math.toDegrees(Math.atan2(-look.x, look.z)));
   }

   private static float computePitchDeg(Vec3 look) {
      double horiz = Math.hypot(look.x, look.z);
      return (float)(-Math.toDegrees(Math.atan2(look.y, Math.max(1.0E-5, horiz))));
   }

   private static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
