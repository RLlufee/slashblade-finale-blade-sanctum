package QWQ.QingYi.annihilationblade.render_engine;

import javax.annotation.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 引擎级过场导演与镜头/输入状态桥接层。
 * <p>
 * 供客户端 Mixin（相机、鼠标锁、ESC 跳过、第一人称手部隐藏、施法 Pose）与管线各 Stage 查询当前活跃过场状态，
 * 避免 Mixin 与管线直接耦合具体武器包。
 */
@OnlyIn(Dist.CLIENT)
public final class EngineCutsceneBridge {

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
   }

   @Nullable
   private static volatile DirectorDelegate delegate;

   private EngineCutsceneBridge() {
   }

   public static void registerDirectorDelegate(@Nullable DirectorDelegate d) {
      delegate = d;
   }

   public static boolean isCameraActive() {
      DirectorDelegate d = delegate;
      return d != null && d.isCameraActive();
   }

   @Nullable
   public static CameraPose computeCameraPose(
      BlockGetter level, Entity entity, Vec3 vanillaPos, float vanillaYaw, float vanillaPitch, float partialTick
   ) {
      DirectorDelegate d = delegate;
      return d != null ? d.computeCameraPose(level, entity, vanillaPos, vanillaYaw, vanillaPitch, partialTick) : null;
   }

   public static float currentRollDeg() {
      DirectorDelegate d = delegate;
      return d != null ? d.currentRollDeg() : 0.0F;
   }

   public static double resolveMovieFov(double currentFov) {
      DirectorDelegate d = delegate;
      return d != null ? d.resolveMovieFov(currentFov) : currentFov;
   }

   public static boolean shouldLockMouseLook() {
      DirectorDelegate d = delegate;
      return d != null && d.shouldLockMouseLook();
   }

   public static boolean shouldHideFirstPersonHand() {
      DirectorDelegate d = delegate;
      return d != null && d.shouldHideFirstPersonHand();
   }

   public static boolean tryConsumeEscSkip() {
      DirectorDelegate d = delegate;
      return d != null && d.tryConsumeEscSkip();
   }

   public static float casterPoseWeight() {
      DirectorDelegate d = delegate;
      return d != null ? d.casterPoseWeight() : 0.0F;
   }

   public static boolean isShowingCasterCloseUp(LivingEntity entity) {
      DirectorDelegate d = delegate;
      return d != null && d.isShowingCasterCloseUp(entity);
   }
}
