package qwq.qingyi.annihilationblade.render_engine;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.entity.EntitySlashEffect;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.fog.FogData;
import org.joml.Matrix4f;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 通用渲染引擎多武器客户端 Mixin 钩子注册中心。
 * <p>
 * 负责承接跨武器复用的客户端渲染钩子（GUI 圣物光环、原版斩击接管、原版幻影剑接管、
 * 3D 实体原版渲染抑制以及第三人称玩家骨骼姿态叠加），彻底解除通用 Mixin 对单一武器包的硬编码耦合。
 * <p>
 * 性能与扩展原则：
 * <ul>
 *   <li>无活跃钩子时首行 {@code isEmpty} O(1) 零分配短路；</li>
 *   <li>按 {@code hookId} 幂等去重注册，安全支持资源重载与多模块并发注册；</li>
 *   <li>本注册表仅负责聚合跨武器共享挂载点，不限制具体武器为突破视觉上限而新增专属单职责 Mixin。</li>
 * </ul>
 */
public final class EngineHookRegistry {

   /** 物品栏 / 背包 / 容器 / JEI 圣物级 GUI 光环钩子。 */
   public interface GuiItemHaloHook {
      String hookId();

      boolean matches(ItemStack stack);

      void renderUnderlay(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, int guiOffset);

      void renderOverlay(GuiGraphicsExtractor graphics, ItemStack stack, int x, int y, int guiOffset);
   }

   /** 原版拔刀剑 {@link EntitySlashEffect} 实体渲染接管钩子。 */
   public interface SlashEffectHook {
      String hookId();

      /** 返回 {@code true} 表示该刀光实体已由本武器接管并应取消原版平片渲染。 */
      boolean tryIntercept(EntitySlashEffect entity);
   }

   /** 原版拔刀剑全族 {@link EntityAbstractSummonedSword} 实体渲染接管钩子。 */
   public interface SummonedSwordHook {
      String hookId();

      /** 返回 {@code true} 表示该幻影剑实体已由本武器接管并应取消原版粗单色网格渲染。 */
      boolean tryIntercept(EntityAbstractSummonedSword entity, float partialTicks);
   }

   /** 3D 实体原版渲染抑制钩子（用于真实实体平面剖分、活体螺旋绞拧、蓝图分层切片蒸发与因果定格重演）。 */
   public interface EntitySuppressionHook {
      String hookId();

      /** 返回 {@code true} 表示本帧应临时屏蔽该非玩家实体的原版渲染，改由 3D 特效网格接管。 */
      boolean isSuppressed(Entity entity, int renderFrameSeq);
   }

   /** 玩家第三人称骨骼姿态自定义钩子（用于拔刀居合、瞬闪、反手偏折、双环施法与领域压境等专属动作）。 */
   public interface PlayerPoseHook {
      String hookId();

      void applyPose(
         LivingEntity entity,
         PlayerModel model,
         float limbSwing,
         float limbSwingAmount,
         float ageInTicks,
         float netHeadYaw,
         float headPitch
      );
   }

   /** 第一人称手持武器拔刀 / 居合蓄力 / 挥斩回弹姿态钩子。 */
   public interface FirstPersonHandHook {
      String hookId();

      /**
       * 若命中本武器且需要叠加手部变换，实现方须先调用 {@code poseStack.pushPose} 再应用变换并返回 {@code true}；
       * 调用方将在 {@code renderArmWithItem} 退出时严格对称 {@code poseStack.popPose}。
       */
      boolean tryPushPose(
         AbstractClientPlayer player,
         float partialTicks,
         InteractionHand hand,
         float swingProgress,
         ItemStack stack,
         float equipProgress,
         PoseStack poseStack
      );
   }

   /** 因果定格 / 打击停帧实体渲染偏移钩子（归墟回响）。 */
   public interface EntityStasisHook {
      String hookId();

      /**
       * 若命中受因果定格的实体，实现方须先调用 {@code poseStack.pushPose} 再施加微颤/停帧姿态并返回 {@code true}；
       * 调用方将在 {@code EntityRenderDispatcher#render} 退出时严格对称 {@code poseStack.popPose}。
       */
      boolean tryPushStasis(Entity entity, int renderFrameSeq, PoseStack poseStack);
   }

   /** 电影过场雾效与深空天穹雾色覆写钩子（MC 26.1.2 {@link FogData} 适配）。 */
   public interface FogHook {
      String hookId();

      void onSetupFog(FogData fogData, Camera camera, float partialTick);
   }

   /** MC 26.1.2 刀身原生着色器直绘队列钩子（供无尽星空 / 湮灭之刃第一人称与 3D 世界直绘复用）。 */
   public interface DirectBladeFlushHook {
      String hookId();

      void beginWorldFrame();

      void flushFirstPerson(Minecraft mc);

      void flushWorld(Matrix4f view, Matrix4f projection);
   }

   private static final List<GuiItemHaloHook> GUI_HALO_HOOKS = new CopyOnWriteArrayList<>();
   private static final List<SlashEffectHook> SLASH_HOOKS = new CopyOnWriteArrayList<>();
   private static final List<SummonedSwordHook> SWORD_HOOKS = new CopyOnWriteArrayList<>();
   private static final List<EntitySuppressionHook> ENTITY_SUPPRESSION_HOOKS = new CopyOnWriteArrayList<>();
   private static final List<PlayerPoseHook> PLAYER_POSE_HOOKS = new CopyOnWriteArrayList<>();
   private static final List<FirstPersonHandHook> FIRST_PERSON_HAND_HOOKS = new CopyOnWriteArrayList<>();
   private static final List<EntityStasisHook> ENTITY_STASIS_HOOKS = new CopyOnWriteArrayList<>();
   private static final List<FogHook> FOG_HOOKS = new CopyOnWriteArrayList<>();
   private static final List<DirectBladeFlushHook> DIRECT_BLADE_HOOKS = new CopyOnWriteArrayList<>();

   private EngineHookRegistry() {
   }

   public static void registerGuiItemHalo(@Nullable GuiItemHaloHook hook) {
      if (hook == null) {
         return;
      }
      GUI_HALO_HOOKS.removeIf(existing -> existing.hookId().equals(hook.hookId()));
      GUI_HALO_HOOKS.add(hook);
   }

   public static void registerSlashEffect(@Nullable SlashEffectHook hook) {
      if (hook == null) {
         return;
      }
      SLASH_HOOKS.removeIf(existing -> existing.hookId().equals(hook.hookId()));
      SLASH_HOOKS.add(hook);
   }

   public static void registerSummonedSword(@Nullable SummonedSwordHook hook) {
      if (hook == null) {
         return;
      }
      SWORD_HOOKS.removeIf(existing -> existing.hookId().equals(hook.hookId()));
      SWORD_HOOKS.add(hook);
   }

   public static void registerEntitySuppression(@Nullable EntitySuppressionHook hook) {
      if (hook == null) {
         return;
      }
      ENTITY_SUPPRESSION_HOOKS.removeIf(existing -> existing.hookId().equals(hook.hookId()));
      ENTITY_SUPPRESSION_HOOKS.add(hook);
   }

   public static void registerPlayerPose(@Nullable PlayerPoseHook hook) {
      if (hook == null) {
         return;
      }
      PLAYER_POSE_HOOKS.removeIf(existing -> existing.hookId().equals(hook.hookId()));
      PLAYER_POSE_HOOKS.add(hook);
   }

   public static void registerFirstPersonHand(@Nullable FirstPersonHandHook hook) {
      if (hook == null) {
         return;
      }
      FIRST_PERSON_HAND_HOOKS.removeIf(existing -> existing.hookId().equals(hook.hookId()));
      FIRST_PERSON_HAND_HOOKS.add(hook);
   }

   public static void registerEntityStasis(@Nullable EntityStasisHook hook) {
      if (hook == null) {
         return;
      }
      ENTITY_STASIS_HOOKS.removeIf(existing -> existing.hookId().equals(hook.hookId()));
      ENTITY_STASIS_HOOKS.add(hook);
   }

   public static void registerFogHook(@Nullable FogHook hook) {
      if (hook == null) {
         return;
      }
      FOG_HOOKS.removeIf(existing -> existing.hookId().equals(hook.hookId()));
      FOG_HOOKS.add(hook);
   }

   public static void registerDirectBladeFlush(@Nullable DirectBladeFlushHook hook) {
      if (hook == null) {
         return;
      }
      DIRECT_BLADE_HOOKS.removeIf(existing -> existing.hookId().equals(hook.hookId()));
      DIRECT_BLADE_HOOKS.add(hook);
   }

   public static boolean hasPlayerPoseHooks() {
      return !PLAYER_POSE_HOOKS.isEmpty();
   }

   public static boolean hasEntityStasisHooks() {
      return !ENTITY_STASIS_HOOKS.isEmpty();
   }

   public static void applyFogOverrides(@Nullable FogData fogData, Camera camera, float partialTick) {
      if (fogData == null || FOG_HOOKS.isEmpty()) {
         return;
      }
      for (int i = 0; i < FOG_HOOKS.size(); i++) {
         FOG_HOOKS.get(i).onSetupFog(fogData, camera, partialTick);
      }
   }

   public static void beginDirectBladeWorldFrame() {
      if (DIRECT_BLADE_HOOKS.isEmpty()) {
         return;
      }
      for (int i = 0; i < DIRECT_BLADE_HOOKS.size(); i++) {
         DIRECT_BLADE_HOOKS.get(i).beginWorldFrame();
      }
   }

   public static void flushDirectBladeFirstPerson(Minecraft mc) {
      if (DIRECT_BLADE_HOOKS.isEmpty()) {
         return;
      }
      for (int i = 0; i < DIRECT_BLADE_HOOKS.size(); i++) {
         DIRECT_BLADE_HOOKS.get(i).flushFirstPerson(mc);
      }
   }

   public static void flushDirectBladeWorld(Matrix4f view, Matrix4f projection) {
      if (DIRECT_BLADE_HOOKS.isEmpty()) {
         return;
      }
      for (int i = 0; i < DIRECT_BLADE_HOOKS.size(); i++) {
         DIRECT_BLADE_HOOKS.get(i).flushWorld(view, projection);
      }
   }

   public static void renderGuiHaloUnderlay(
      GuiGraphicsExtractor graphics, @Nullable LivingEntity entity, @Nullable Level level, ItemStack stack, int x, int y, int guiOffset
   ) {
      if (stack == null || stack.isEmpty() || GUI_HALO_HOOKS.isEmpty()) {
         return;
      }
      for (int i = 0; i < GUI_HALO_HOOKS.size(); i++) {
         GuiItemHaloHook hook = GUI_HALO_HOOKS.get(i);
         if (hook.matches(stack)) {
            hook.renderUnderlay(graphics, stack, x, y, guiOffset);
            return;
         }
      }
   }

   public static void renderGuiHaloOverlay(
      GuiGraphicsExtractor graphics, @Nullable LivingEntity entity, @Nullable Level level, ItemStack stack, int x, int y, int guiOffset
   ) {
      if (stack == null || stack.isEmpty() || GUI_HALO_HOOKS.isEmpty()) {
         return;
      }
      for (int i = 0; i < GUI_HALO_HOOKS.size(); i++) {
         GuiItemHaloHook hook = GUI_HALO_HOOKS.get(i);
         if (hook.matches(stack)) {
            hook.renderOverlay(graphics, stack, x, y, guiOffset);
            return;
         }
      }
   }

   public static boolean tryInterceptSlashEffect(@Nullable EntitySlashEffect entity) {
      if (entity == null || SLASH_HOOKS.isEmpty()) {
         return false;
      }
      for (int i = 0; i < SLASH_HOOKS.size(); i++) {
         if (SLASH_HOOKS.get(i).tryIntercept(entity)) {
            return true;
         }
      }
      return false;
   }

   public static boolean tryInterceptSummonedSword(@Nullable EntityAbstractSummonedSword entity, float partialTicks) {
      if (entity == null || SWORD_HOOKS.isEmpty()) {
         return false;
      }
      for (int i = 0; i < SWORD_HOOKS.size(); i++) {
         if (SWORD_HOOKS.get(i).tryIntercept(entity, partialTicks)) {
            return true;
         }
      }
      return false;
   }

   public static boolean isEntityRenderSuppressed(@Nullable Entity entity, int renderFrameSeq) {
      if (entity == null || ENTITY_SUPPRESSION_HOOKS.isEmpty()) {
         return false;
      }
      for (int i = 0; i < ENTITY_SUPPRESSION_HOOKS.size(); i++) {
         if (ENTITY_SUPPRESSION_HOOKS.get(i).isSuppressed(entity, renderFrameSeq)) {
            return true;
         }
      }
      return false;
   }

   public static void applyPlayerPoses(
      LivingEntity entity,
      PlayerModel model,
      float limbSwing,
      float limbSwingAmount,
      float ageInTicks,
      float netHeadYaw,
      float headPitch
   ) {
      if (entity == null || model == null || PLAYER_POSE_HOOKS.isEmpty()) {
         return;
      }
      for (int i = 0; i < PLAYER_POSE_HOOKS.size(); i++) {
         PLAYER_POSE_HOOKS.get(i).applyPose(entity, model, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
      }
   }

   public static boolean tryPushFirstPersonHandPose(
      AbstractClientPlayer player,
      float partialTicks,
      InteractionHand hand,
      float swingProgress,
      ItemStack stack,
      float equipProgress,
      PoseStack poseStack
   ) {
      if (player == null || stack == null || stack.isEmpty() || poseStack == null || FIRST_PERSON_HAND_HOOKS.isEmpty()) {
         return false;
      }
      for (int i = 0; i < FIRST_PERSON_HAND_HOOKS.size(); i++) {
         if (FIRST_PERSON_HAND_HOOKS.get(i).tryPushPose(player, partialTicks, hand, swingProgress, stack, equipProgress, poseStack)) {
            return true;
         }
      }
      return false;
   }

   public static boolean tryPushEntityStasis(@Nullable Entity entity, int renderFrameSeq, @Nullable PoseStack poseStack) {
      if (entity == null || poseStack == null || ENTITY_STASIS_HOOKS.isEmpty()) {
         return false;
      }
      for (int i = 0; i < ENTITY_STASIS_HOOKS.size(); i++) {
         if (ENTITY_STASIS_HOOKS.get(i).tryPushStasis(entity, renderFrameSeq, poseStack)) {
            return true;
         }
      }
      return false;
   }

   public static int registeredHookSummaryCount() {
      return GUI_HALO_HOOKS.size()
         + SLASH_HOOKS.size()
         + SWORD_HOOKS.size()
         + ENTITY_SUPPRESSION_HOOKS.size()
         + PLAYER_POSE_HOOKS.size()
         + FIRST_PERSON_HAND_HOOKS.size()
         + ENTITY_STASIS_HOOKS.size()
         + FOG_HOOKS.size()
         + DIRECT_BLADE_HOOKS.size();
   }
}
