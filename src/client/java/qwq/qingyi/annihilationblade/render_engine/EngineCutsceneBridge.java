package qwq.qingyi.annihilationblade.render_engine;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import javax.annotation.Nullable;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;

/**
 * 引擎级多武器过场导演与镜头/输入状态桥接层。
 * <p>
 * 支持无尽星空、湮灭之刃及未来更多武器同时注册各自 {@link DirectorDelegate}；
 * 按最新激活顺序动态仲裁当前活跃导演，当一把刀启动新过场时可平滑通知旧导演退场，
 * 确保相机、鼠标锁、ESC 跳过、第一人称手部隐藏与施法 Pose 互不冲突。
 */
public final class EngineCutsceneBridge {
   public static final String DEFAULT_DIRECTOR_ID = "stellaris";

   public interface CinemaPostSpec {
      float rayThreshold();
      float ray0U();
      float ray0V();
      float ray0Strength();
      float ray0Decay();
      float ray0R();
      float ray0G();
      float ray0B();
      float ray0Reach();
      float ray1U();
      float ray1V();
      float ray1Strength();
      float ray1Decay();
      float ray1R();
      float ray1G();
      float ray1B();
      float ray1Reach();
      float bloomWeight();
      float streakWeight();
      float filmGrain();
      float exposure();
      float lensGhostWeight();
      float vignetteWeight();
      float desaturate();
      float punchyContrast();
      float centerU();
      float centerV();
      float impactStrength();
      int impactMode();
      float impactInkProgress();
      float impactAccentR();
      float impactAccentG();
      float impactAccentB();
      float impactTear();

      /** 是否启用零色散纯白变形水平星芒（专用于蓝图格式化与 CRT 归零阶段）。 */
      default boolean anamorphicMonochrome() {
         return false;
      }

      CinemaPostSpec DEFAULT = new CinemaPostSpec() {
         @Override public float rayThreshold() { return 0.90F; }
         @Override public float ray0U() { return 0.5F; }
         @Override public float ray0V() { return 0.5F; }
         @Override public float ray0Strength() { return 0.0F; }
         @Override public float ray0Decay() { return 0.95F; }
         @Override public float ray0R() { return 0.65F; }
         @Override public float ray0G() { return 0.85F; }
         @Override public float ray0B() { return 1.0F; }
         @Override public float ray0Reach() { return 0.55F; }
         @Override public float ray1U() { return 0.5F; }
         @Override public float ray1V() { return 0.5F; }
         @Override public float ray1Strength() { return 0.0F; }
         @Override public float ray1Decay() { return 0.95F; }
         @Override public float ray1R() { return 0.65F; }
         @Override public float ray1G() { return 0.85F; }
         @Override public float ray1B() { return 1.0F; }
         @Override public float ray1Reach() { return 0.55F; }
         @Override public float bloomWeight() { return 1.0F; }
         @Override public float streakWeight() { return 1.0F; }
         @Override public float filmGrain() { return 0.015F; }
         @Override public float exposure() { return 1.0F; }
         @Override public float lensGhostWeight() { return 0.12F; }
         @Override public float vignetteWeight() { return 0.16F; }
         @Override public float desaturate() { return 0.0F; }
         @Override public float punchyContrast() { return 1.04F; }
         @Override public float centerU() { return 0.5F; }
         @Override public float centerV() { return 0.5F; }
         @Override public float impactStrength() { return 0.0F; }
         @Override public int impactMode() { return 0; }
         @Override public float impactInkProgress() { return 0.0F; }
         @Override public float impactAccentR() { return 0.52F; }
         @Override public float impactAccentG() { return 0.84F; }
         @Override public float impactAccentB() { return 1.0F; }
         @Override public float impactTear() { return 0.0F; }
      };
   }

   public interface CutsceneSnapshot {
      boolean active();
      float opacity();
      float letterboxAmount();
      float timeSec();
      float handoffFlash();
      float totalProgress();
      @Nullable CinemaPostSpec cinemaPost();
   }

   public record CameraPose(Vec3 position, float yawDeg, float pitchDeg, float rollDeg, boolean detached) {
   }

   public interface DirectorDelegate {
      boolean isCameraActive();
      @Nullable CameraPose computeCameraPose(
         BlockGetter level, Entity entity, Vec3 vanillaPos, float vanillaYaw, float vanillaPitch, float partialTick
      );
      float currentRollDeg();
      double resolveMovieFov(double currentFov);
      boolean shouldLockMouseLook();
      boolean shouldHideFirstPersonHand();
      boolean tryConsumeEscSkip();
      float casterPoseWeight();
      boolean isShowingCasterCloseUp(LivingEntity entity);

      /** 导演机位或过场期间是否同步锁定玩家 WASD/跳跃移动输入（默认跟随鼠标锁）。 */
      default boolean shouldLockMovementInput() {
         return this.shouldLockMouseLook();
      }

      /**
       * 允许当前活跃导演为特写中的施法者覆写专属骨骼姿态（如湮灭之刃居合压阵/横刃指敌）；
       * 返回 {@code true} 表示已接管并完成外层皮肤同步，返回 {@code false} 则回退引擎默认仰天姿态。
       */
      default boolean applyCloseUpPose(LivingEntity entity, PlayerModel model, float weight) {
         return false;
      }

      /** 返回该导演是否处于任意活跃态（含全屏过场、实景机位或隐藏夹层导演态）。 */
      default boolean isAnyDirectorStateActive() {
         return this.isCameraActive() || this.shouldHideFirstPersonHand() || this.shouldLockMouseLook();
      }

      /** 当另一把武器的导演过场启动抢占时回调，用于触发平滑淡出退场。 */
      default void onPreempted() {
      }
   }

   private static final class RegisteredDirector {
      final String id;
      final DirectorDelegate delegate;
      volatile long activatedSeq;

      RegisteredDirector(String id, DirectorDelegate delegate) {
         this.id = id;
         this.delegate = delegate;
      }
   }

   private static final List<RegisteredDirector> DIRECTORS = new CopyOnWriteArrayList<>();
   private static final AtomicLong ACTIVATION_SEQ = new AtomicLong(1L);

   private EngineCutsceneBridge() {
   }

   /** 兼容单参数注册入口（默认归属 {@link #DEFAULT_DIRECTOR_ID}）。 */
   public static void registerDirectorDelegate(@Nullable DirectorDelegate d) {
      registerDirectorDelegate(DEFAULT_DIRECTOR_ID, d);
   }

   /** 按唯一 {@code directorId} 注册或替换过场导演代理，支持多把核心命名刀并存。 */
   public static void registerDirectorDelegate(String directorId, @Nullable DirectorDelegate d) {
      if (directorId == null || directorId.isEmpty()) {
         return;
      }
      DIRECTORS.removeIf(entry -> entry.id.equals(directorId));
      if (d != null) {
         DIRECTORS.add(new RegisteredDirector(directorId, d));
      }
   }

   /**
    * 当某武器的新导演过场启动时主动声明激活，刷新抢占序号并平滑通知其他仍活跃的旧导演退场。
    * 返回本次分配的单调激活序号，可用于 {@link RenderModule.CutsceneCapability#cutsceneActivationOrder}。
    */
   public static long notifyDirectorActivated(String directorId) {
      long seq = ACTIVATION_SEQ.incrementAndGet();
      for (int i = 0; i < DIRECTORS.size(); i++) {
         RegisteredDirector entry = DIRECTORS.get(i);
         if (entry.id.equals(directorId)) {
            entry.activatedSeq = seq;
         } else if (entry.delegate.isAnyDirectorStateActive()) {
            entry.delegate.onPreempted();
         }
      }
      return seq;
   }

   public static long activationOrder(String directorId) {
      for (int i = 0; i < DIRECTORS.size(); i++) {
         RegisteredDirector entry = DIRECTORS.get(i);
         if (entry.id.equals(directorId)) {
            return entry.activatedSeq;
         }
      }
      return 0L;
   }

   @Nullable
   private static DirectorDelegate pickCameraDirector() {
      RegisteredDirector best = null;
      for (int i = 0; i < DIRECTORS.size(); i++) {
         RegisteredDirector entry = DIRECTORS.get(i);
         if (!entry.delegate.isCameraActive()) {
            continue;
         }
         if (best == null || entry.activatedSeq >= best.activatedSeq) {
            best = entry;
         }
      }
      return best != null ? best.delegate : null;
   }

   @Nullable
   private static DirectorDelegate pickAnyActiveDirector() {
      RegisteredDirector best = null;
      for (int i = 0; i < DIRECTORS.size(); i++) {
         RegisteredDirector entry = DIRECTORS.get(i);
         if (!entry.delegate.isAnyDirectorStateActive()) {
            continue;
         }
         if (best == null || entry.activatedSeq >= best.activatedSeq) {
            best = entry;
         }
      }
      return best != null ? best.delegate : null;
   }

   public static boolean isCameraActive() {
      return pickCameraDirector() != null;
   }

   /** 当前是否存在任意处于活跃态的电影过场导演（供 HUD 守卫与跨系统查询使用）。 */
   public static boolean isAnyCutsceneActive() {
      return pickAnyActiveDirector() != null;
   }

   @Nullable
   public static CameraPose computeCameraPose(
      BlockGetter level, Entity entity, Vec3 vanillaPos, float vanillaYaw, float vanillaPitch, float partialTick
   ) {
      DirectorDelegate d = pickCameraDirector();
      return d != null ? d.computeCameraPose(level, entity, vanillaPos, vanillaYaw, vanillaPitch, partialTick) : null;
   }

   public static float currentRollDeg() {
      DirectorDelegate d = pickCameraDirector();
      return d != null ? d.currentRollDeg() : 0.0F;
   }

   public static double resolveMovieFov(double currentFov) {
      DirectorDelegate d = pickCameraDirector();
      return d != null ? d.resolveMovieFov(currentFov) : currentFov;
   }

   public static boolean shouldLockMouseLook() {
      for (int i = 0; i < DIRECTORS.size(); i++) {
         if (DIRECTORS.get(i).delegate.shouldLockMouseLook()) {
            return true;
         }
      }
      return false;
   }

   public static boolean shouldLockMovementInput() {
      for (int i = 0; i < DIRECTORS.size(); i++) {
         if (DIRECTORS.get(i).delegate.shouldLockMovementInput()) {
            return true;
         }
      }
      return false;
   }

   public static boolean applyCloseUpPose(LivingEntity entity, PlayerModel model, float weight) {
      RegisteredDirector best = null;
      for (int i = 0; i < DIRECTORS.size(); i++) {
         RegisteredDirector entry = DIRECTORS.get(i);
         if (entry.delegate.isShowingCasterCloseUp(entity)) {
            if (best == null || entry.activatedSeq >= best.activatedSeq) {
               best = entry;
            }
         }
      }
      return best != null && best.delegate.applyCloseUpPose(entity, model, weight);
   }

   public static boolean shouldHideFirstPersonHand() {
      for (int i = 0; i < DIRECTORS.size(); i++) {
         if (DIRECTORS.get(i).delegate.shouldHideFirstPersonHand()) {
            return true;
         }
      }
      return false;
   }

   public static boolean tryConsumeEscSkip() {
      DirectorDelegate active = pickAnyActiveDirector();
      if (active != null && active.tryConsumeEscSkip()) {
         return true;
      }
      for (int i = 0; i < DIRECTORS.size(); i++) {
         DirectorDelegate d = DIRECTORS.get(i).delegate;
         if (d != active && d.tryConsumeEscSkip()) {
            return true;
         }
      }
      return false;
   }

   public static float casterPoseWeight() {
      DirectorDelegate d = pickCameraDirector();
      if (d != null) {
         return d.casterPoseWeight();
      }
      float maxWeight = 0.0F;
      for (int i = 0; i < DIRECTORS.size(); i++) {
         maxWeight = Math.max(maxWeight, DIRECTORS.get(i).delegate.casterPoseWeight());
      }
      return maxWeight;
   }

   public static boolean isShowingCasterCloseUp(LivingEntity entity) {
      for (int i = 0; i < DIRECTORS.size(); i++) {
         if (DIRECTORS.get(i).delegate.isShowingCasterCloseUp(entity)) {
            return true;
         }
      }
      return false;
   }
}
