package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade.NightfallBladeStateTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 魔龙夜陨三态常驻奇观动力学引擎。
 * <p>
 * 负责 按 1/120 秒上限分步的弹簧积分、速度 EMA 滤波与瞬移截断、全姿态脊背正交基求解、
 * 低频 5 射线空间净空探测（3 格室内/矿洞自适应收缩）、F5 近距表层透化计算及 Z 键龙蜕状态机。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallPresencePhysics {
   // 核心可见度与形态切换弹簧
   public final NightfallPresenceSpecs.Spring deploySpring = new NightfallPresenceSpecs.Spring(0.0F);
   public final NightfallPresenceSpecs.Spring fpFadeSpring = new NightfallPresenceSpecs.Spring(1.0F);
   public final NightfallPresenceSpecs.Spring poseVisSpring = new NightfallPresenceSpecs.Spring(1.0F);
   public final NightfallPresenceSpecs.Spring clearanceSpring = new NightfallPresenceSpecs.Spring(NightfallPresenceSpecs.CLEARANCE_MAX);

   // 全姿态融合弹簧
   public final NightfallPresenceSpecs.Spring crouchSpring = new NightfallPresenceSpecs.Spring(0.0F);
   public final NightfallPresenceSpecs.Spring swimSpring = new NightfallPresenceSpecs.Spring(0.0F);
   public final NightfallPresenceSpecs.Spring elytraSpring = new NightfallPresenceSpecs.Spring(0.0F);
   public final NightfallPresenceSpecs.Spring mountSpring = new NightfallPresenceSpecs.Spring(0.0F);
   public final NightfallPresenceSpecs.Spring chestArmorSpring = new NightfallPresenceSpecs.Spring(0.0F);

   // 运动与战斗响应弹簧
   public final NightfallPresenceSpecs.Spring sprintSpring = new NightfallPresenceSpecs.Spring(0.0F);
   public final NightfallPresenceSpecs.Spring hoverSpring = new NightfallPresenceSpecs.Spring(0.0F);
   public final NightfallPresenceSpecs.Spring combatSpring = new NightfallPresenceSpecs.Spring(0.0F);
   public final NightfallPresenceSpecs.Spring lagFwdSpring = new NightfallPresenceSpecs.Spring(0.0F);
   public final NightfallPresenceSpecs.Spring lagSideSpring = new NightfallPresenceSpecs.Spring(0.0F);
   public final NightfallPresenceSpecs.Spring lagUpSpring = new NightfallPresenceSpecs.Spring(0.0F);
   public final NightfallPresenceSpecs.Spring yawLagSpring = new NightfallPresenceSpecs.Spring(0.0F);

   // 三态连续混合权重弹簧（0=一态封印，1=二态觉醒，2=三态终焉）
   private final NightfallPresenceSpecs.Spring[] formWeightSprings = new NightfallPresenceSpecs.Spring[]{
      new NightfallPresenceSpecs.Spring(1.0F),
      new NightfallPresenceSpecs.Spring(0.0F),
      new NightfallPresenceSpecs.Spring(0.0F)
   };

   // 当前帧输出的脊背正交基与状态读数
   public final NightfallPresenceSpecs.BackBasis basis = new NightfallPresenceSpecs.BackBasis();
   private final Vector3f tmpToAnchor = new Vector3f();

   // 速度 EMA 与积分时钟
   private double prevX;
   private double prevY;
   private double prevZ;
   private float prevBodyYaw;
   private boolean poseInitialized;
   private boolean lastUpdatedFromRenderFrame;
   private float emaFwdVel;
   private float emaLeftVel;
   private float emaVertVel;
   private float emaYawRateDeg;
   private long lastNs;
   private double simTimeSec;
   private float floorLight = 0.45F;
   private float targetFloorLight = 0.45F;
   private boolean hasFloorLight;
   private float hurtFlash;
   private float strugglePulse;
   private double orbitPhase;
   private double attackTime;
   private double chainPhase;
   private final NightfallPresenceSpecs.Spring diveSpring = new NightfallPresenceSpecs.Spring();

   // 5 射线净空探测缓存
   private float probedClearanceTarget = NightfallPresenceSpecs.CLEARANCE_MAX;
   private int probeTickCooldown;
   private boolean lastForcedCave;
   private final float[] lastRayDistances = new float[]{
      NightfallPresenceSpecs.CLEARANCE_RAY_LENGTH,
      NightfallPresenceSpecs.CLEARANCE_RAY_LENGTH,
      NightfallPresenceSpecs.CLEARANCE_RAY_LENGTH,
      NightfallPresenceSpecs.CLEARANCE_RAY_LENGTH,
      NightfallPresenceSpecs.CLEARANCE_RAY_LENGTH
   };

   // 形态、姿态标签与近距透化状态
   private int targetFormBucket = NightfallPresenceSpecs.FORM_SEALED;
   private boolean formInitialized;
   private float f5NearFadeVis = 1.0F;
   private float wingFlapPhaseRad;
   private float currentWingFlap;
   private float leftWingDownImpulse;
   private float rightWingDownImpulse;
   private int orbChargeMask = 0xFF;
   private String poseTag = "stand";

   // Z 键实景龙蜕状态机
   private boolean ascensionActive;
   private int ascensionFromForm = NightfallPresenceSpecs.FORM_SEALED;
   private int ascensionToForm = NightfallPresenceSpecs.FORM_SEALED;
   private float ascensionAgeSec;
   private float ascensionDurationSec = NightfallPresenceSpecs.ASCENSION_FULL_SEALED_TO_AWAKENED;
   private boolean ascensionFastPace;
   private float fpEdgeSweepAge = -1.0F;
   private float eclipseCooldownRemainSec;

   public void reset() {
      this.deploySpring.snap(0.0F);
      this.fpFadeSpring.snap(1.0F);
      this.poseVisSpring.snap(1.0F);
      this.clearanceSpring.snap(NightfallPresenceSpecs.CLEARANCE_MAX);
      this.crouchSpring.snap(0.0F);
      this.swimSpring.snap(0.0F);
      this.elytraSpring.snap(0.0F);
      this.mountSpring.snap(0.0F);
      this.chestArmorSpring.snap(0.0F);
      this.sprintSpring.snap(0.0F);
      this.hoverSpring.snap(0.0F);
      this.combatSpring.snap(0.0F);
      this.simTimeSec = 0.0F;
      this.floorLight = 0.45F;
      this.targetFloorLight = 0.45F;
      this.hasFloorLight = false;
      this.hurtFlash = 0.0F;
      this.strugglePulse = 0.0F;
      this.orbitPhase = 0.0F;
      this.attackTime = 0.0D;
      this.chainPhase = 0.0F;
      this.diveSpring.snap(0.0F);
      this.lagFwdSpring.snap(0.0F);
      this.lagSideSpring.snap(0.0F);
      this.lagUpSpring.snap(0.0F);
      this.yawLagSpring.snap(0.0F);
      this.formWeightSprings[0].snap(1.0F);
      this.formWeightSprings[1].snap(0.0F);
      this.formWeightSprings[2].snap(0.0F);
      this.poseInitialized = false;
      this.lastUpdatedFromRenderFrame = false;
      this.formInitialized = false;
      this.emaFwdVel = 0.0F;
      this.emaLeftVel = 0.0F;
      this.emaVertVel = 0.0F;
      this.emaYawRateDeg = 0.0F;
      this.lastNs = 0L;
      this.probedClearanceTarget = NightfallPresenceSpecs.CLEARANCE_MAX;
      this.probeTickCooldown = 0;
      this.lastForcedCave = false;
      this.f5NearFadeVis = 1.0F;
      this.leftWingDownImpulse = 0.0F;
      this.rightWingDownImpulse = 0.0F;
      this.orbChargeMask = 0xFF;
      this.ascensionActive = false;
      this.fpEdgeSweepAge = -1.0F;
      this.eclipseCooldownRemainSec = 0.0F;
   }

   /** 触发一次 Z 键破封龙蜕过渡状态，供刀体、常驻奇观与实景演出共享时间轴。 */
   public void triggerAscension(int fromForm, int toForm, boolean fastPace, boolean ritualEnabled) {
      int safeFrom = Mth.clamp(fromForm, NightfallPresenceSpecs.FORM_SEALED, NightfallPresenceSpecs.FORM_FINAL);
      int safeTo = Mth.clamp(toForm, NightfallPresenceSpecs.FORM_SEALED, NightfallPresenceSpecs.FORM_FINAL);
      this.targetFormBucket = safeTo;
      this.formInitialized = true;
      this.fpEdgeSweepAge = 0.0F;
      if (!ritualEnabled || safeFrom == safeTo) {
         this.ascensionActive = false;
         this.snapFormWeights(safeTo);
         return;
      }
      if (this.formWeightSprings[safeFrom].value < 0.5F) {
         this.snapFormWeights(safeFrom);
      }
      this.ascensionFromForm = safeFrom;
      this.ascensionToForm = safeTo;
      this.ascensionFastPace = fastPace;
      this.ascensionAgeSec = 0.0F;
      this.ascensionDurationSec = NightfallPresenceSpecs.resolveAscensionDuration(safeFrom, safeTo, fastPace);
      this.ascensionActive = true;
      this.combatSpring.vel = Math.max(this.combatSpring.vel, 3.6F);
   }

   /** 校验并消耗一次局部日蚀防频闪冷却（仅本地玩家二→三态使用）。 */
   public boolean tryConsumeLocalEclipseCooldown() {
      if (this.eclipseCooldownRemainSec > 0.01F) {
         return false;
      }
      this.eclipseCooldownRemainSec = NightfallPresenceSpecs.ECLIPSE_COOLDOWN_SEC;
      return true;
   }

   /**
    * 低频 5 射线空间净空探测（每 4 tick 执行一次，供客户端 tick 阶段调用）。
    *
    * @param level 客户端世界
    * @param player 目标玩家
    * @param autoFoldEnabled 配置是否启用矿洞/室内自动收翼
    * @param forcedCaveOverride 调试模式是否强制锁定 3 格矿洞净空
    */
   public void probeClearanceTick(
      ClientLevel level, Player player, boolean autoFoldEnabled, boolean forcedCaveOverride
   ) {
      if (forcedCaveOverride) {
         this.lastForcedCave = true;
         this.probedClearanceTarget = NightfallPresenceSpecs.CLEARANCE_CAVE_PREVIEW;
         return;
      }
      if (this.lastForcedCave) {
         this.lastForcedCave = false;
         this.probeTickCooldown = 0;
      }
      if (!autoFoldEnabled || level == null || player == null) {
         this.probedClearanceTarget = NightfallPresenceSpecs.CLEARANCE_MAX;
         return;
      }
      if (this.probeTickCooldown > 0) {
         this.probeTickCooldown--;
         return;
      }
      this.probeTickCooldown = NightfallPresenceSpecs.CLEARANCE_PROBE_INTERVAL_TICKS - 1;

      float yawRad = player.yBodyRot * Mth.DEG_TO_RAD;
      float fwdX = -Mth.sin(yawRad);
      float fwdZ = Mth.cos(yawRad);
      float leftX = Mth.cos(yawRad);
      float leftZ = Mth.sin(yawRad);
      float backX = -fwdX;
      float backZ = -fwdZ;

      // 射线起点按当前碰撞箱高度动态定位，避免 1 格爬行/游泳时起点落入头顶实心方块内部
      double torsoHeight = Mth.clamp(player.getBbHeight() * 0.62D, 0.32D, 1.35D);
      Vec3 start = new Vec3(player.getX(), player.getY() + torsoHeight, player.getZ());

      // 5 条世界空间方向：正上、左外、右外、正后、后上
      float dUp = castRay(level, player, start, 0.0F, 1.0F, 0.0F);
      float dLeft = castRay(level, player, start, leftX * 0.94F + backX * 0.26F, 0.20F, leftZ * 0.94F + backZ * 0.26F);
      float dRight = castRay(level, player, start, -leftX * 0.94F + backX * 0.26F, 0.20F, -leftZ * 0.94F + backZ * 0.26F);
      float dBack = castRay(level, player, start, backX * 0.98F, 0.18F, backZ * 0.98F);
      float dBackUp = castRay(level, player, start, backX * 0.73F, 0.68F, backZ * 0.73F);

      this.lastRayDistances[0] = dUp;
      this.lastRayDistances[1] = dLeft;
      this.lastRayDistances[2] = dRight;
      this.lastRayDistances[3] = dBack;
      this.lastRayDistances[4] = dBackUp;

      // 顶部余量换算为相对脚底的天花板高度，侧向与后向按 5.0m 探测范围映射收拢比。
      float rUp = (dUp >= NightfallPresenceSpecs.CLEARANCE_RAY_LENGTH - 1.0E-3F)
         ? 1.0F
         : Mth.clamp(((float)torsoHeight + dUp - 2.85F) / 2.75F, 0.0F, 1.0F);
      float rLeft = Mth.clamp((dLeft - 1.55F) / 2.65F, 0.0F, 1.0F);
      float rRight = Mth.clamp((dRight - 1.55F) / 2.65F, 0.0F, 1.0F);
      float rBack = Mth.clamp((dBack - 1.35F) / 2.45F, 0.0F, 1.0F);
      float rBackUp = Mth.clamp((dBackUp - 1.50F) / 2.65F, 0.0F, 1.0F);

      float minRatio = Math.min(rUp, Math.min(Math.min(rLeft, rRight), Math.min(rBack, rBackUp)));
      this.probedClearanceTarget = Mth.lerp(minRatio, NightfallPresenceSpecs.CLEARANCE_MIN, NightfallPresenceSpecs.CLEARANCE_MAX);
   }

   private static float castRay(ClientLevel level, Player player, Vec3 start, float dx, float dy, float dz) {
      float len = Mth.sqrt(dx * dx + dy * dy + dz * dz);
      if (len < 1.0E-4F) {
         return NightfallPresenceSpecs.CLEARANCE_RAY_LENGTH;
      }
      float scale = NightfallPresenceSpecs.CLEARANCE_RAY_LENGTH / len;
      Vec3 end = start.add(dx * scale, dy * scale, dz * scale);
      BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
      if (hit.getType() == HitResult.Type.BLOCK) {
         return (float)start.distanceTo(hit.getLocation());
      }
      return NightfallPresenceSpecs.CLEARANCE_RAY_LENGTH;
   }

   /**
    * 推进该玩家的分步动力学模拟、全姿态脊背正交基与 F5 近距衰减（兼容默认开启 F5 判定的调用方）。
    */
   public void updateForPlayer(
      Player player,
      boolean holdingBlade,
      int formBucket,
      boolean hideInFirstPerson,
      float partialTick,
      Vec3 cameraPos,
      Vector3f cameraLook,
      boolean forcedF5Preview,
      float bladeCombatSignal,
      boolean fromRenderFrame
   ) {
      this.updateForPlayer(
         player, holdingBlade, formBucket, hideInFirstPerson, partialTick,
         cameraPos, cameraLook, true, forcedF5Preview, bladeCombatSignal, fromRenderFrame
      );
   }

   /**
    * 推进该玩家的分步动力学模拟、全姿态脊背正交基与 F5 近距衰减。
    *
    * @param allowF5Fade 是否允许触发 F5 背面近距透化与准星保护（仅本地玩家背面第三人称或强制预览开启）
    */
   public void updateForPlayer(
      Player player,
      boolean holdingBlade,
      int formBucket,
      boolean hideInFirstPerson,
      float partialTick,
      Vec3 cameraPos,
      Vector3f cameraLook,
      boolean allowF5Fade,
      boolean forcedF5Preview,
      float bladeCombatSignal,
      boolean fromRenderFrame
   ) {
      float frameDt = this.consumeDt();
      Minecraft mc = Minecraft.getInstance();
      if (mc != null && mc.isPaused()) {
         return;
      }

      int safeForm = Mth.clamp(formBucket, NightfallPresenceSpecs.FORM_SEALED, NightfallPresenceSpecs.FORM_FINAL);
      if (!this.formInitialized) {
         this.targetFormBucket = safeForm;
         this.snapFormWeights(safeForm);
         this.formInitialized = true;
      } else if (!this.ascensionActive) {
         this.targetFormBucket = safeForm;
      }

      double px = Mth.lerp(partialTick, player.xo, player.getX());
      double py = Mth.lerp(partialTick, player.yo, player.getY());
      double pz = Mth.lerp(partialTick, player.zo, player.getZ());
      float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);

      // 从 tick 保底切回渲染帧（或反之）时仅同步位置基准，跳过单次差分以防 partialTick 跳变产生速度尖峰
      boolean sourceSwitched = this.poseInitialized && (this.lastUpdatedFromRenderFrame != fromRenderFrame);
      float rawVx = 0.0F;
      float rawVy = 0.0F;
      float rawVz = 0.0F;
      float rawYawRate = 0.0F;
      boolean teleported = false;
      boolean hasVelocitySample = false;
      if (this.poseInitialized && !sourceSwitched && frameDt > 1.0E-4F) {
         double dx = px - this.prevX;
         double dy = py - this.prevY;
         double dz = pz - this.prevZ;
         double stepDistSq = dx * dx + dy * dy + dz * dz;
         rawVx = (float)(dx / frameDt);
         rawVy = (float)(dy / frameDt);
         rawVz = (float)(dz / frameDt);
         float speedSq = rawVx * rawVx + rawVy * rawVy + rawVz * rawVz;
         if (stepDistSq > NightfallPresenceSpecs.TELEPORT_STEP_DIST_SQ || speedSq > NightfallPresenceSpecs.TELEPORT_SPEED_SQ) {
            teleported = true;
            rawVx = 0.0F;
            rawVy = 0.0F;
            rawVz = 0.0F;
            rawYawRate = 0.0F;
         } else {
            hasVelocitySample = true;
            rawYawRate = Mth.clamp(
               Mth.wrapDegrees(bodyYaw - this.prevBodyYaw) / frameDt,
               -NightfallPresenceSpecs.MAX_YAW_RATE_DEG,
               NightfallPresenceSpecs.MAX_YAW_RATE_DEG
            );
         }
      }
      this.prevX = px;
      this.prevY = py;
      this.prevZ = pz;
      this.prevBodyYaw = bodyYaw;
      this.poseInitialized = true;
      this.lastUpdatedFromRenderFrame = fromRenderFrame;

      float yawRad = bodyYaw * Mth.DEG_TO_RAD;
      float fwdX = -Mth.sin(yawRad);
      float fwdZ = Mth.cos(yawRad);
      float leftX = Mth.cos(yawRad);
      float leftZ = Mth.sin(yawRad);

      float localFwd = rawVx * fwdX + rawVz * fwdZ;
      float localLeft = rawVx * leftX + rawVz * leftZ;
      if (teleported) {
         this.emaFwdVel = 0.0F;
         this.emaLeftVel = 0.0F;
         this.emaVertVel = 0.0F;
         this.emaYawRateDeg = 0.0F;
         this.lagFwdSpring.snap(0.0F);
         this.lagSideSpring.snap(0.0F);
         this.lagUpSpring.snap(0.0F);
         this.yawLagSpring.snap(0.0F);
      } else if (hasVelocitySample) {
         float emaAlpha = 1.0F - (float)Math.exp(-frameDt * 12.0F);
         this.emaFwdVel = Mth.lerp(emaAlpha, this.emaFwdVel, Mth.clamp(localFwd, -36.0F, 36.0F));
         this.emaLeftVel = Mth.lerp(emaAlpha, this.emaLeftVel, Mth.clamp(localLeft, -24.0F, 24.0F));
         this.emaVertVel = Mth.lerp(emaAlpha, this.emaVertVel, Mth.clamp(rawVy, -24.0F, 24.0F));
         this.emaYawRateDeg = Mth.lerp(emaAlpha, this.emaYawRateDeg, rawYawRate);
      }

      boolean sleeping = player.isSleeping();
      boolean elytra = player.isFallFlying();
      float swimAmount = player.getSwimAmount(partialTick);
      boolean crouching = player.isCrouching() && swimAmount < 0.25F && !elytra;
      boolean mounted = player.isPassenger();
      boolean wearingChestArmor = !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
      boolean sprinting = player.isSprinting() || (this.emaFwdVel > 4.6F && !crouching);
      boolean hovering = (!player.onGround() && !player.isInWater() && !mounted)
         || player.getAbilities().flying
         || elytra;

      // 综合玩家挥刀动画、受击反馈与拔刀剑动作信号作为战斗脉冲
      float attackPulse = player.attackAnim > 0.01F ? Mth.sin(player.attackAnim * Mth.PI) : 0.0F;
      float hurtPulse = player.hurtTime > 0 ? Mth.clamp(player.hurtTime / 10.0F, 0.0F, 1.0F) : 0.0F;
      this.hurtFlash = Mth.clamp((player.hurtTime - partialTick) * 0.1F, 0.0F, 1.0F);
      this.hurtFlash *= this.hurtFlash;
      float combatTarget = Mth.clamp(
         Math.max(Math.max(attackPulse, hurtPulse * 0.70F), Mth.clamp(bladeCombatSignal, 0.0F, 1.0F)),
         0.0F,
         1.0F
      );

      this.poseTag = resolvePoseTag(sleeping, elytra, swimAmount, mounted, crouching, hovering, sprinting);

      if (frameDt >= 1.0E-4F) {
         this.stepSimulation(
            frameDt,
            holdingBlade ? 1.0F : 0.0F,
            hideInFirstPerson ? 0.0F : 1.0F,
            sleeping ? 0.0F : 1.0F,
            crouching ? 1.0F : 0.0F,
            Mth.clamp(swimAmount, 0.0F, 1.0F),
            elytra ? 1.0F : 0.0F,
            mounted ? 1.0F : 0.0F,
            wearingChestArmor ? 1.0F : 0.0F,
            sprinting ? 1.0F : 0.0F,
            hovering ? 1.0F : 0.0F,
            combatTarget
         );
      }

      this.solveBackBasis(player, px, py, pz, bodyYaw, partialTick);
      this.evaluateF5NearFade(cameraPos, cameraLook, allowF5Fade, forcedF5Preview);
   }

   private void stepSimulation(
      float frameDt,
      float deployTarget,
      float fpVisTarget,
      float poseVisTarget,
      float crouchTarget,
      float swimTarget,
      float elytraTarget,
      float mountTarget,
      float chestArmorTarget,
      float sprintTarget,
      float hoverTarget,
      float combatTarget
   ) {
      if (!(frameDt > 0.0F) || !Float.isFinite(frameDt)) {
         return;
      }
      // 将本帧时间等分为不超过 1/120 秒的子步，避免非整倍帧率下相邻帧交替走一个和两个整步。
      float maxStep = NightfallPresenceSpecs.FIXED_SUBSTEP;
      float elapsed = Math.min(frameDt, maxStep * NightfallPresenceSpecs.MAX_SUBSTEPS);
      int steps = Math.max(1, (int)Math.ceil((double)elapsed / maxStep));
      float dt = elapsed / steps;
      for (int i = 0; i < steps; i++) {
         this.stepSub(
            dt, deployTarget, fpVisTarget, poseVisTarget,
            crouchTarget, swimTarget, elytraTarget, mountTarget, chestArmorTarget,
            sprintTarget, hoverTarget, combatTarget
         );
      }
   }

   private void stepSub(
      float dt,
      float deployTarget,
      float fpVisTarget,
      float poseVisTarget,
      float crouchTarget,
      float swimTarget,
      float elytraTarget,
      float mountTarget,
      float chestArmorTarget,
      float sprintTarget,
      float hoverTarget,
      float combatTarget
   ) {
      this.simTimeSec += dt;
      this.floorLight += (this.targetFloorLight - this.floorLight) * Math.min(1.0F, dt * 5.2F);
      this.stepOrbit(combatTarget, dt);
      if (this.eclipseCooldownRemainSec > 0.0F) {
         this.eclipseCooldownRemainSec = Math.max(0.0F, this.eclipseCooldownRemainSec - dt);
      }
      if (this.fpEdgeSweepAge >= 0.0F) {
         this.fpEdgeSweepAge += dt;
         if (this.fpEdgeSweepAge >= NightfallPresenceSpecs.FP_EDGE_SWEEP_SEC) {
            this.fpEdgeSweepAge = -1.0F;
         }
      }

      this.deploySpring.step(deployTarget, deployTarget > this.deploySpring.value ? 10.5F : 12.0F, 0.86F, dt);
      this.fpFadeSpring.step(fpVisTarget, 16.0F, 0.94F, dt);
      this.poseVisSpring.step(poseVisTarget, 9.0F, 0.90F, dt);
      this.clearanceSpring.step(this.probedClearanceTarget, 9.5F, 0.88F, dt);

      this.crouchSpring.step(crouchTarget, 14.0F, 0.88F, dt);
      this.swimSpring.step(swimTarget, 11.0F, 0.90F, dt);
      this.elytraSpring.step(elytraTarget, 10.0F, 0.86F, dt);
      this.mountSpring.step(mountTarget, 12.0F, 0.90F, dt);
      this.chestArmorSpring.step(chestArmorTarget, 12.0F, 0.92F, dt);

      this.sprintSpring.step(sprintTarget, 9.0F, 0.84F, dt);
      this.hoverSpring.step(hoverTarget, 7.5F, 0.82F, dt);
      this.combatSpring.step(combatTarget, combatTarget > this.combatSpring.value ? 20.0F : 7.0F, 0.78F, dt);

      // 惯性滞后（压紧前向正限幅避免倒退行走时奇观穿入玩家背甲）
      float lagFwdTarget = Mth.clamp(-this.emaFwdVel * 0.040F, -0.32F, 0.03F);
      float lagSideTarget = Mth.clamp(-this.emaLeftVel * 0.036F - this.emaYawRateDeg * 0.00055F, -0.28F, 0.28F);
      float lagUpTarget = Mth.clamp(-this.emaVertVel * 0.032F, -0.24F, 0.24F);
      float yawLagTarget = Mth.clamp(-this.emaYawRateDeg * 0.0014F, -0.38F, 0.38F);
      this.lagFwdSpring.step(lagFwdTarget, 8.2F, 0.76F, dt);
      this.lagSideSpring.step(lagSideTarget, 8.6F, 0.76F, dt);
      this.lagUpSpring.step(lagUpTarget, 8.0F, 0.78F, dt);
      this.yawLagSpring.step(yawLagTarget, 8.4F, 0.76F, dt);

      // 三态权重与 Z 键龙蜕状态推进
      if (this.ascensionActive) {
         this.ascensionAgeSec += dt;
         float p = Mth.clamp(this.ascensionAgeSec / Math.max(0.12F, this.ascensionDurationSec), 0.0F, 1.0F);
         float crossOut = 1.0F - Mth.clamp((p - 0.12F) / 0.56F, 0.0F, 1.0F);
         float crossIn = Mth.clamp((p - 0.22F) / 0.58F, 0.0F, 1.0F);
         crossOut = crossOut * crossOut * (3.0F - 2.0F * crossOut);
         crossIn = crossIn * crossIn * (3.0F - 2.0F * crossIn);
         for (int i = 0; i < NightfallPresenceSpecs.FORM_COUNT; i++) {
            float target = (i == this.ascensionToForm) ? crossIn : ((i == this.ascensionFromForm) ? crossOut : 0.0F);
            this.formWeightSprings[i].step(target, 18.0F, 0.90F, dt);
         }
         if (p >= 1.0F) {
            this.ascensionActive = false;
            this.targetFormBucket = this.ascensionToForm;
         }
      } else {
         for (int i = 0; i < NightfallPresenceSpecs.FORM_COUNT; i++) {
            float target = (i == this.targetFormBucket) ? 1.0F : 0.0F;
            this.formWeightSprings[i].step(target, 11.0F, 0.88F, dt);
         }
      }

      // 连续拍翼相位积分（用于三态巨翼与第一人称底边风压影同步）
      this.stepChain(dt);
      float flapFreq = Mth.lerp(this.hoverSpring.value, 1.65F, 2.35F)
         + this.sprintSpring.value * 1.40F
         + this.combatSpring.value * 0.95F;
      this.wingFlapPhaseRad += dt * flapFreq;
      if (this.wingFlapPhaseRad > (float)(Math.PI * 200.0)) {
         this.wingFlapPhaseRad -= (float)(Math.PI * 200.0);
      }
      float cl = this.clearance();
      float flapAmp = Mth.lerp(this.hoverSpring.value, 0.10F, 0.30F) * (0.35F + 0.65F * cl);
      this.currentWingFlap = Mth.sin(this.wingFlapPhaseRad) * flapAmp;
      // 下拍阶段（cos < 0）触发双翼风压冲量，供三态弯月墨风与空间爪痕同步拍翼节拍。
      float downRateL = Math.max(0.0F, -Mth.cos(this.wingFlapPhaseRad));
      float downRateR = Math.max(0.0F, -Mth.cos(this.wingFlapPhaseRad - 0.18F));
      float boost = (0.55F + 0.45F * Math.max(this.hoverSpring.value, this.combatSpring.value)) * (0.35F + 0.65F * cl);
      this.leftWingDownImpulse = Mth.clamp(downRateL * downRateL * boost, 0.0F, 1.0F);
      this.rightWingDownImpulse = Mth.clamp(downRateR * downRateR * boost, 0.0F, 1.0F);
   }

   /** 计算当前帧玩家全姿态脊背正交基（站立/潜行/游泳/鞘翅/骑乘/穿重甲）。 */
   private void solveBackBasis(Player player, double px, double py, double pz, float bodyYawDeg, float partialTick) {
      float yawRad = (bodyYawDeg * Mth.DEG_TO_RAD) + this.yawLagSpring.value * 0.32F;
      float fwdX = -Mth.sin(yawRad);
      float fwdZ = Mth.cos(yawRad);
      float leftX = Mth.cos(yawRad);
      float leftZ = Mth.sin(yawRad);

      float crouch = Mth.clamp(this.crouchSpring.value, 0.0F, 1.0F);
      float swim = Mth.clamp(this.swimSpring.value, 0.0F, 1.0F);
      float elytra = Mth.clamp(this.elytraSpring.value, 0.0F, 1.0F);
      float armorBack = Mth.clamp(this.chestArmorSpring.value, 0.0F, 1.0F) * NightfallPresenceSpecs.CHESTPLATE_BACK_OFFSET;

      float pitchRad = Math.max(
         crouch * NightfallPresenceSpecs.CROUCH_PITCH_RAD,
         swim * NightfallPresenceSpecs.SWIM_PITCH_RAD
      );

      float cp = Mth.cos(pitchRad);
      float sp = Mth.sin(pitchRad);

      // 绕 right 轴向前俯倾：up -> cos*up + sin*fwd，fwd -> cos*fwd - sin*up，left 不变，保持 det = +1
      this.basis.left.set(leftX, 0.0F, leftZ).normalize();
      this.basis.up.set(fwdX * sp, cp, fwdZ * sp).normalize();
      this.basis.forward.set(fwdX * cp, -sp, fwdZ * cp).normalize();

      // 鞘翅滑翔融合：沿真实飞行速度切线重构脊背基
      if (elytra > 0.0F) {
         Vec3 velocity = player.getDeltaMovement();
         Vec3 direction = velocity.lengthSqr() > 0.004D ? velocity : player.getViewVector(partialTick);
         this.basis.tiltForGlide(direction, elytra);
      }

      this.basis.right.set(this.basis.left).negate();
      this.basis.back.set(this.basis.forward).negate();
      this.basis.bodyYawDeg = bodyYawDeg;
      this.basis.torsoPitchRad = pitchRad;
      this.basis.feetX = px;
      this.basis.feetY = py;
      this.basis.feetZ = pz;

      // 游泳与鞘翅俯卧取更低高度防重复扣除；骑乘保持脊背贴背，仅通过 mountFactor 调整底链与脚阵
      float proneDrop = Math.min(swim * NightfallPresenceSpecs.SWIM_DROP_UP, elytra * NightfallPresenceSpecs.ELYTRA_DROP_UP);
      float postureDrop = Math.min(crouch * NightfallPresenceSpecs.CROUCH_DROP_UP, proneDrop);
      float baseUp = NightfallPresenceSpecs.BASE_TORSO_UP
         + postureDrop
         + this.lagUpSpring.value * 0.25F;

      double ax = px
         + this.basis.back.x * armorBack
         + this.basis.forward.x * (this.lagFwdSpring.value * 0.30F)
         + this.basis.left.x * (this.lagSideSpring.value * 0.28F);
      double ay = py + baseUp
         + this.basis.back.y * armorBack
         + this.basis.forward.y * (this.lagFwdSpring.value * 0.30F);
      double az = pz
         + this.basis.back.z * armorBack
         + this.basis.forward.z * (this.lagFwdSpring.value * 0.30F)
         + this.basis.left.z * (this.lagSideSpring.value * 0.28F);

      this.basis.anchorX = ax;
      this.basis.anchorY = ay;
      this.basis.anchorZ = az;
   }

   /** 计算本地玩家背面 F5 近距与中心准星锥表层预乘衰减系数（1.0 为不透明，0.18 为最低可见度）。 */
   private void evaluateF5NearFade(
      Vec3 cameraPos, Vector3f cameraLook, boolean allowF5Fade, boolean forcedF5Preview
   ) {
      if (forcedF5Preview) {
         this.f5NearFadeVis = 0.42F;
         return;
      }
      if (!allowF5Fade || cameraPos == null) {
         this.f5NearFadeVis = 1.0F;
         return;
      }
      float dx = (float)(this.basis.anchorX - cameraPos.x);
      float dy = (float)(this.basis.anchorY - cameraPos.y);
      float dz = (float)(this.basis.anchorZ - cameraPos.z);
      float dist = Mth.sqrt(dx * dx + dy * dy + dz * dz);

      float distVis = 1.0F;
      if (dist < NightfallPresenceSpecs.F5_NEAR_FADE_DIST) {
         float t = Mth.clamp((dist - 0.42F) / (NightfallPresenceSpecs.F5_NEAR_FADE_DIST - 0.42F), 0.0F, 1.0F);
         t = t * t * (3.0F - 2.0F * t);
         distVis = Mth.lerp(t, NightfallPresenceSpecs.F5_NEAR_MIN_ALPHA, 1.0F);
      }

      float coneVis = 1.0F;
      if (cameraLook != null && dist > 0.15F && dist < 2.25F) {
         this.tmpToAnchor.set(dx / dist, dy / dist, dz / dist);
         float cosA = this.tmpToAnchor.dot(cameraLook);
         if (cosA > NightfallPresenceSpecs.F5_RETICLE_CONE_COS) {
            float coneT = Mth.clamp((cosA - NightfallPresenceSpecs.F5_RETICLE_CONE_COS) / (1.0F - NightfallPresenceSpecs.F5_RETICLE_CONE_COS), 0.0F, 1.0F);
            float nearBias = 1.0F - Mth.clamp((dist - 0.90F) / 1.35F, 0.0F, 1.0F);
            coneVis = 1.0F - coneT * nearBias * 0.42F;
         }
      }
      this.f5NearFadeVis = Mth.clamp(Math.min(distVis, coneVis), NightfallPresenceSpecs.F5_NEAR_MIN_ALPHA, 1.0F);
   }

   private void snapFormWeights(int formBucket) {
      for (int i = 0; i < NightfallPresenceSpecs.FORM_COUNT; i++) {
         this.formWeightSprings[i].snap(i == formBucket ? 1.0F : 0.0F);
      }
   }

   private float consumeDt() {
      long now = System.nanoTime();
      if (this.lastNs == 0L) {
         this.lastNs = now;
         return NightfallPresenceSpecs.FIXED_SUBSTEP;
      }
      float dt = (float)((now - this.lastNs) * 1.0E-9D);
      this.lastNs = now;
      return Mth.clamp(dt, 0.0F, 0.06F);
   }

   private static String resolvePoseTag(
      boolean sleeping, boolean elytra, float swimAmount, boolean mounted, boolean crouching, boolean hovering, boolean sprinting
   ) {
      if (sleeping) return "sleep";
      if (elytra) return "elytra";
      if (swimAmount > 0.25F) return "swim";
      if (mounted) return "mount";
      if (crouching) return "crouch";
      if (hovering) return "hover";
      if (sprinting) return "sprint";
      return "stand";
   }

   // ─── 只读状态查询接口 ───

   public float deployAlpha() {
      return Mth.clamp(this.deploySpring.value, 0.0F, 1.0F);
   }

   public float effectiveAlpha() {
      return Mth.clamp(this.deploySpring.value * this.fpFadeSpring.value * this.poseVisSpring.value, 0.0F, 1.0F);
   }

   public float clearance() {
      return Mth.clamp(this.clearanceSpring.value, NightfallPresenceSpecs.CLEARANCE_MIN, NightfallPresenceSpecs.CLEARANCE_MAX);
   }

   public float probedClearanceTarget() {
      return this.probedClearanceTarget;
   }

   public float formWeight(int formBucket) {
      if (formBucket < 0 || formBucket >= NightfallPresenceSpecs.FORM_COUNT) {
         return 0.0F;
      }
      return Mth.clamp(this.formWeightSprings[formBucket].value, 0.0F, 1.0F);
   }

   public float sealedFormWeight() {
      return this.formWeight(NightfallPresenceSpecs.FORM_SEALED);
   }

   public float awakenedFormWeight() {
      return this.formWeight(NightfallPresenceSpecs.FORM_AWAKENED);
   }

   public float finalFormWeight() {
      return this.formWeight(NightfallPresenceSpecs.FORM_FINAL);
   }

   public int targetFormBucket() {
      return this.targetFormBucket;
   }

   public float f5NearFadeVis() {
      return this.f5NearFadeVis;
   }

   public boolean needsNearDepthPrePass() {
      return this.f5NearFadeVis < 0.99F;
   }

   private void stepChain(float dt) {
      float rate = Mth.lerp(this.sprintSpring.value, Mth.lerp(this.combatSpring.value, 1.85F, 4.4F), 8.0F);
      this.chainPhase += (double)rate * dt;
      // 两轴角速度比为 20:17，在公共周期末回绕。
      if (this.chainPhase >= 40.0D * Math.PI) {
         this.chainPhase -= 40.0D * Math.PI;
      }
   }

   float chainPhase() {
      return (float)this.chainPhase;
   }

   private void stepOrbit(float combatTarget, float dt) {
      // 战斗信号改变轨道角速度，保留切换瞬间的相位。
      this.diveSpring.step(combatTarget, 8.0F, 0.92F, 2.6F, dt);
      // 加速段的相位增量由战斗权重积分。各部件的频差在 1000π 秒后回到共同相位。
      this.attackTime += dt * (double)this.diveStrength();
      if (this.attackTime >= 1000.0D * Math.PI) {
         this.attackTime -= 1000.0D * Math.PI;
      }
      this.orbitPhase += dt * (1.48D + 1.86D * this.diveStrength());
      if (this.orbitPhase >= 2.0D * Math.PI) {
         this.orbitPhase -= 2.0D * Math.PI;
      }
   }

   float attackTime() {
      return (float)this.attackTime;
   }

   float orbitPhase() {
      return (float)this.orbitPhase;
   }

   float diveStrength() {
      return Mth.clamp(this.diveSpring.value, 0.0F, 1.0F);
   }

   float hurtFlash() {
      return this.hurtFlash;
   }

   void setStrugglePulse(float value) {
      this.strugglePulse = Mth.clamp(value, 0.0F, 1.0F);
   }

   /** 返回一态当前帧的锁链挣扎脉冲强度（0..1）。 */
   public float strugglePulse() {
      return this.strugglePulse;
   }

   public float simTimeSec() {
      return (float)this.simTimeSec;
   }

   /** 周期动画的角速度为 0.002 rad/s 的整数倍，在共同周期内取样以限制三角函数的输入范围。 */
   float periodicTimeSec() {
      return (float)(this.simTimeSec % (1000.0D * Math.PI));
   }

   /** 原版合成光已计入天空暗化和方块光。维度环境光提供亮度下限。 */
   void sampleFloorLight(int raw, float ambient) {
      float light = Mth.clamp(raw / 15.0F, 0.0F, 1.0F);
      float base = Float.isFinite(ambient) ? Mth.clamp(ambient, 0.0F, 1.0F) : 0.0F;
      this.targetFloorLight = Mth.lerp(base, light / (4.0F - 3.0F * light), 1.0F);
      if (!this.hasFloorLight) {
         this.floorLight = this.targetFloorLight;
         this.hasFloorLight = true;
      }
   }

   public float floorLight() {
      return this.floorLight;
   }

   float cycleSec(double duration) {
      return (float)(this.simTimeSec % duration);
   }

   public float wingFlapPhaseRad() {
      return this.wingFlapPhaseRad;
   }

   public float currentWingFlap() {
      return this.currentWingFlap;
   }

   public float leftWingDownImpulse() {
      return this.leftWingDownImpulse;
   }

   public float rightWingDownImpulse() {
      return this.rightWingDownImpulse;
   }

   /** 返回三态上半 228 度 8 龙珠充能掩码（低 8 位对应 0..7 号龙珠，供龙祭联动）。 */
   public int orbChargeMask() {
      return this.orbChargeMask;
   }

   public void setOrbChargeMask(int mask) {
      this.orbChargeMask = mask & 0xFF;
   }

   public String poseTag() {
      return this.poseTag;
   }

   /** 骑乘融合系数（供脚下法阵收缩及环底断链/尾端避让坐骑使用）。 */
   public float mountFactor() {
      return Mth.clamp(this.mountSpring.value, 0.0F, 1.0F);
   }

   public boolean isAscensionActive() {
      return this.ascensionActive;
   }

   public int ascensionFromForm() {
      return this.ascensionFromForm;
   }

   public int ascensionToForm() {
      return this.ascensionToForm;
   }

   public boolean isAscensionFastPace() {
      return this.ascensionFastPace;
   }

   public float ascensionProgress() {
      if (!this.ascensionActive || this.ascensionDurationSec <= 1.0E-4F) {
         return 0.0F;
      }
      return Mth.clamp(this.ascensionAgeSec / this.ascensionDurationSec, 0.0F, 1.0F);
   }

   public float fpEdgeSweepProgress() {
      if (this.fpEdgeSweepAge < 0.0F) {
         return -1.0F;
      }
      return Mth.clamp(this.fpEdgeSweepAge / NightfallPresenceSpecs.FP_EDGE_SWEEP_SEC, 0.0F, 1.0F);
   }

   public float minRayDistance() {
      float m = this.lastRayDistances[0];
      for (int i = 1; i < this.lastRayDistances.length; i++) {
         if (this.lastRayDistances[i] < m) {
            m = this.lastRayDistances[i];
         }
      }
      return m;
   }

   /** 供外部读取玩家综合形态连续值（0.0 一态 / 0.5 二态 / 1.0 三态）。 */
   public float continuousForm01() {
      float w1 = this.awakenedFormWeight();
      float w2 = this.finalFormWeight();
      float sum = this.sealedFormWeight() + w1 + w2;
      if (sum < 1.0E-4F) {
         return NightfallBladeStateTracker.bucketToForm01(this.targetFormBucket);
      }
      return Mth.clamp((w1 * 0.5F + w2) / sum, 0.0F, 1.0F);
   }
}
