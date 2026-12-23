package QWQ.QingYi.annihilationblade.infinity_stellaris.render.blade;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationblade.render.client.core.FxManager;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.gl.HandCompat;
import QWQ.QingYi.annihilationblade.render_engine.HandPostPass;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.StellarisSlashTrailManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Locale;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import mods.flammpfeil.slashblade.client.renderer.util.BladeRenderState;
import mods.flammpfeil.slashblade.event.client.RenderOverrideEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * 无尽星空刀体渲染{@link RenderOverrideEvent} 监听器（本体 0 Mixin + 第一人称真 HDR Bloom 联动）。
 * <p>
 * <ul>
 *   <li>严格 {@code ThreadLocal<Boolean>} 防重入，并在任何子绘制前后复位 {@code BladeRenderState} / {@code Face} 静态状态；</li>
 *   <li>使用 {@code |ProjMat.m33| >= 0.5F} 精准分流 3D 透视与 2D 正交 GUI，自动跳过 Iris/Oculus Shadow Pass；</li>
 *   <li>第一人称无光影原版下彻底淘汰旧版 {@code 3.10F} 外扩白雾壳，将网格直接送入 {@link HandPostPass} 执行 4 级真局部 Bloom + 微变形星芒；
 *       Iris/Oculus 光影包或关闭手部 Bloom 时自动安全退让至极克制冷锐刃边壳；</li>
 *   <li>按实际世界 FOV 与手部固定 70° FOV 比例校正第一人称刀尖/刀根三维世界采样点，确保实时挥刀三阶段星海刀光与眼见刀锋高度贴合。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class StellarisBladeRenderer {
   private static final ThreadLocal<Boolean> REENTRY_GUARD = ThreadLocal.withInitial(() -> Boolean.FALSE);

   private static final Matrix4f INV_VIEW_SCRATCH = new Matrix4f();
   private static final Vector4f TIP_SCRATCH = new Vector4f();
   private static final Vector4f BASE_SCRATCH = new Vector4f();

   private StellarisBladeRenderer() {
   }

   @SubscribeEvent
   public static void onRenderOverride(RenderOverrideEvent event) {
      if (REENTRY_GUARD.get()) {
         return;
      }
      if (!InfinityStellarisItemSupport.isInfinityStellaris(event.getStack())) {
         return;
      }
      EngineConfigSnapshot cfg = EngineConfigSnapshot.current();
      if (!cfg.bladeCosmicParallax() || !EngineShaders.bladeCosmicReady()) {
         return;
      }
      if (FxCompat.shadowPass()) {
         return;
      }

      String target = event.getTarget();
      if (target == null || target.isEmpty()) {
         return;
      }
      String lower = target.toLowerCase(Locale.ROOT);
      WavefrontObject model = event.getModel();
      ResourceLocation texture = event.getTexture();
      if (model == null || texture == null) {
         return;
      }

      Matrix4f activeProj = RenderSystem.getProjectionMatrix();
      boolean isGui = Math.abs(activeProj.m33()) >= 0.5F;
      boolean irisHandActive = !isGui && !HandCompat.renderingLateHand && FxCompat.isIrisHandRendering();
      boolean isFirstPerson = !isGui && (HandCompat.renderingLateHand || irisHandActive || !FxManager.isInLevelRender());
      boolean shaderOverrideActive = !isGui && !HandCompat.renderingLateHand && FxCompat.isOverridingShaders();

      StellarisBladeRenderTypes.BladeVariant variant = resolveVariant(lower, isGui, isFirstPerson);
      if (variant == null) {
         return;
      }

      // Iris/Oculus 光影包 GBuffer 阶段会锁死非 ExtendedShader 自定义着色器的 Color/Depth Mask：
      // - 未走延迟重绘的第一人称手部直接放行原版光影渲染；
      // - 3D 世界刀体（掉落物 / 刀挂台 / 第三人称）若星穹引擎活跃且队列未满，则转入 AFTER_LEVEL 线性延迟本体 + HDR 通道；
      //   若引擎未激活则平滑退回原版光影渲染，绝不隐形！
      if (shaderOverrideActive) {
         if (isFirstPerson || !EnginePipeline.INSTANCE.active() || !StellarisBladeRenderQueue.canEnqueue()) {
            return;
         }
      }

      REENTRY_GUARD.set(true);
      try {
         PoseStack poseStack = event.getPoseStack();
         Matrix4f currentPose = poseStack.last().pose();
         int packedLight = resolveBladeLight(currentPose, isGui, variant.shaderMode == 1);

         boolean isBladeBody = "blade".equals(lower) || "blade_damaged".equals(lower);
         boolean isBladePiece = isBladeBody || "blade_fragment".equals(lower);
         boolean isLuminous = "blade_luminous".equals(lower);
         boolean isSheath = "sheath".equals(lower);
         boolean isItem = lower.startsWith("item_");

         // 1. 取消原版绘制：光影 GBuffer 阶段跳过必被锁死的无效调用，改为延迟至 AFTER_LEVEL 完整绘制本体 + HDR
         event.setCanceled(true);
         if (!shaderOverrideActive) {
            boolean enableGlint = (variant.shaderMode == 2);
            BladeRenderState.renderOverrided(
               event.getStack(),
               model,
               target,
               texture,
               poseStack,
               event.getBuffer(),
               packedLight,
               loc -> StellarisBladeRenderTypes.bladeCosmic(loc, variant),
               enableGlint
            );
         }

         // 2. 实时捕捉 3D 刀身（blade）的精确刀尖与刀根世界坐标喂给三阶段刀光管理器
         if (!isGui && isBladeBody) {
            int stackKey = System.identityHashCode(event.getStack()) ^ (isFirstPerson ? 0x5A5A5A5A : 0);
            captureBladeTipForTrail(stackKey, currentPose, isFirstPerson);
         }

         // 3. GUI 轮廓协同、第一人称独立真 HDR Bloom 队列与 3D 世界延迟本体/HDR 队列分流
         if (isGui) {
            if (isItem && EngineShaders.bladeShellReady()) {
               StellarisBladeShellCache.ShellMesh greedy2d = StellarisBladeShellCache.INSTANCE.getOrBuild2DGreedyShell(texture);
               if (!greedy2d.empty()) {
                  RenderType shellRt = StellarisBladeRenderTypes.bladeShell(texture, StellarisBladeRenderTypes.ShellVariant.GUI);
                  VertexConsumer vc = event.getBuffer().getBuffer(shellRt);
                  // 降低旧 2D 轮廓壳不透明度以与 st_gui_halo 圣物光环协同配合，不抢轮廓锐度
                  greedy2d.emitTo(vc, poseStack, 175, 240, 255, 110);
               }
            }
         } else if (isFirstPerson) {
            if (HandPostPass.INSTANCE.isCapturing()) {
               // 无光影真 HDR Bloom 路径：不画假雾壳，将高能几何精确入队 HandEmit（护手隐藏模式下跳过护手环）
               boolean skipLuminous = isLuminous && cfg.firstPersonGuardRingMode() == ModConfig.FirstPersonGuardRingMode.HIDDEN;
               if ((isBladeBody || isLuminous || isSheath) && !skipLuminous) {
                  HandPostPass.INSTANCE.enqueueHandMesh(
                     currentPose,
                     activeProj,
                     model,
                     target,
                     texture,
                     variant.shaderMode,
                     StellarisBladeRenderTypes.swingMomentum()
                  );
               }
            } else if (isBladeBody && EngineShaders.bladeShellReady()) {
               // Iris/Oculus 光影包或手动关闭手部真 Bloom 时的安全退让：仅绘单层低饱和克制锐边壳，彻底废弃 3.10F 糊白雾壳
               StellarisBladeShellCache.ShellMesh fallbackRim = StellarisBladeShellCache.INSTANCE.getOrBuild3DShell(model, target, 1.02F);
               if (!fallbackRim.empty()) {
                  RenderType rimRt = StellarisBladeRenderTypes.bladeShell(texture, StellarisBladeRenderTypes.ShellVariant.FIRST_PERSON_HALO);
                  fallbackRim.emitTo(event.getBuffer().getBuffer(rimRt), poseStack, 160, 238, 255, 145);
               }
            }
         } else {
            // 3D 世界（第三人称 / 入鞘 / 掉落物 / 刀架）：光影下走延迟本体 + HDR，原版走 >0.65 高能阈值 HDR 队列
            if (isBladePiece || isLuminous || isSheath || isItem) {
               boolean includeShell = isBladeBody && EngineShaders.bladeShellReady();
               StellarisBladeRenderQueue.enqueue(
                  currentPose, activeProj, model, target, texture,
                  variant.shaderMode,
                  StellarisBladeRenderTypes.swingMomentum(),
                  includeShell,
                  0.95F,
                  shaderOverrideActive,
                  packedLight
               );
            }
         }
      } finally {
         REENTRY_GUARD.set(false);
         StellarisSlashBladeCompat.resetBladeStaticState();
      }
   }

   private static int resolveBladeLight(Matrix4f currentPose, boolean isGui, boolean fullBright) {
      if (isGui || fullBright) {
         return LightTexture.FULL_BRIGHT;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null) {
         return LightTexture.FULL_BRIGHT;
      }
      if (!FxManager.isInLevelRender() && mc.player != null) {
         return LevelRenderer.getLightColor(mc.level, BlockPos.containing(mc.player.getEyePosition()));
      }
      INV_VIEW_SCRATCH.set(FxManager.capturedView());
      if (Math.abs(INV_VIEW_SCRATCH.determinant()) < 1.0E-5F) {
         return LightTexture.FULL_BRIGHT;
      }
      INV_VIEW_SCRATCH.invert();
      TIP_SCRATCH.set(0.0F, 0.0F, 0.0F, 1.0F).mul(currentPose).mul(INV_VIEW_SCRATCH);
      Vec3 cam = FxManager.capturedCameraPos();
      return LevelRenderer.getLightColor(
         mc.level,
         BlockPos.containing(cam.x + TIP_SCRATCH.x, cam.y + TIP_SCRATCH.y, cam.z + TIP_SCRATCH.z)
      );
   }

   private static StellarisBladeRenderTypes.BladeVariant resolveVariant(String lowerTarget, boolean isGui, boolean isFirstPerson) {
      if (isGui) {
         return lowerTarget.startsWith("item_") ? StellarisBladeRenderTypes.BladeVariant.GUI_ITEM : null;
      }
      if ("blade".equals(lowerTarget) || "blade_damaged".equals(lowerTarget) || "blade_fragment".equals(lowerTarget)) {
         return isFirstPerson
            ? StellarisBladeRenderTypes.BladeVariant.FIRST_PERSON_BLADE
            : StellarisBladeRenderTypes.BladeVariant.WORLD_BLADE;
      }
      if ("blade_luminous".equals(lowerTarget)) {
         return isFirstPerson
            ? StellarisBladeRenderTypes.BladeVariant.FIRST_PERSON_LUMINOUS
            : StellarisBladeRenderTypes.BladeVariant.WORLD_LUMINOUS;
      }
      if ("sheath".equals(lowerTarget)) {
         return isFirstPerson
            ? StellarisBladeRenderTypes.BladeVariant.FIRST_PERSON_SHEATH
            : StellarisBladeRenderTypes.BladeVariant.WORLD_SHEATH;
      }
      if (lowerTarget.startsWith("item_")) {
         return StellarisBladeRenderTypes.BladeVariant.WORLD_ITEM;
      }
      return null;
   }

   /** 将 OBJ 局部刀尖与刀根经世界视图矩阵逆变换（并对第一人称手部 70° FOV 比例校正）推送给刀光管理器。 */
   private static void captureBladeTipForTrail(int stackKey, Matrix4f poseInView, boolean isFirstPerson) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.isPaused()) {
         return;
      }
      TIP_SCRATCH.set(-293.7F, 2.0F, -2.5F, 1.0F).mul(poseInView);
      BASE_SCRATCH.set(-95.0F, 2.0F, -2.5F, 1.0F).mul(poseInView);

      if (isFirstPerson) {
         Matrix4f worldProj = FxManager.capturedProjection();
         float worldTanHalf = (Math.abs(worldProj.m11()) > 0.1F) ? (1.0F / Math.abs(worldProj.m11())) : 0.7002F;
         float handTanHalf = 0.7002F; // tan(35°)
         float fovRatio = Math.max(0.65F, Math.min(1.65F, worldTanHalf / handTanHalf));

         TIP_SCRATCH.x *= 1.62F * fovRatio;
         TIP_SCRATCH.y *= 1.62F * fovRatio;
         TIP_SCRATCH.z = TIP_SCRATCH.z * 1.68F - 0.62F;
         BASE_SCRATCH.x *= 1.52F * fovRatio;
         BASE_SCRATCH.y *= 1.52F * fovRatio;
         BASE_SCRATCH.z = BASE_SCRATCH.z * 1.56F - 0.50F;
      }

      // 第一人称在反转 View 矩阵前保留视角/手部局部刀尖坐标（步行、奔跑、转镜头不产生伪动量抖动）
      Vec3 tipViewLocal = new Vec3(TIP_SCRATCH.x, TIP_SCRATCH.y, TIP_SCRATCH.z);

      Matrix4f capturedView = FxManager.capturedView();
      if (Math.abs(capturedView.determinant()) < 1.0E-5F) {
         return;
      }
      capturedView.invert(INV_VIEW_SCRATCH);
      TIP_SCRATCH.mul(INV_VIEW_SCRATCH);
      BASE_SCRATCH.mul(INV_VIEW_SCRATCH);

      Vec3 camPos = FxManager.capturedCameraPos();
      Vec3 tipWorld = new Vec3(camPos.x + TIP_SCRATCH.x, camPos.y + TIP_SCRATCH.y, camPos.z + TIP_SCRATCH.z);
      Vec3 baseWorld = new Vec3(camPos.x + BASE_SCRATCH.x, camPos.y + BASE_SCRATCH.y, camPos.z + BASE_SCRATCH.z);
      // 第三人称使用相对刀根的矢量（仅响应真实挥刀摆动，剥离角色跑动平移）
      Vec3 momentumPos = isFirstPerson ? tipViewLocal : tipWorld.subtract(baseWorld);

      StellarisSlashTrailManager.INSTANCE.recordBladeEdgeSample(stackKey, tipWorld, baseWorld, momentumPos, isFirstPerson);
   }
}
