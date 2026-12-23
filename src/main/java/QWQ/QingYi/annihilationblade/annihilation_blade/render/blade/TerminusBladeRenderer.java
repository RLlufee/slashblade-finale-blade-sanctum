package QWQ.QingYi.annihilationblade.annihilation_blade.render.blade;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.annihilation_blade.item.AnnihilationBladeItemSupport;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusRenderModule;
import QWQ.QingYi.annihilationblade.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render.client.core.FxManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.HandPostPass;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationblade.render_engine.gl.HandCompat;
import QWQ.QingYi.annihilationblade.render_engine.gl.SlashBladeRenderCompat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Locale;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject;
import mods.flammpfeil.slashblade.client.renderer.util.BladeRenderState;
import mods.flammpfeil.slashblade.event.client.RenderOverrideEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * 湮灭之刃刀体外观 {@link RenderOverrideEvent} 监听器（三态相变 + 第一人称真 HDR Bloom 联动）。
 * <p>
 * <ul>
 *   <li>严格 {@code ThreadLocal<Boolean>} 防重入并对称复位 SlashBlade 静态态，绝不影响其余四把命名刀与第三方拔刀剑；</li>
 *   <li>精准匹配 {@code annihilation_blade.obj} 实测刀尖 {@code (-291.7, -5.0, 0.0)} 与刀根 {@code (-42.5, 2.0, 0.0)} 供虚空居合刀光消费；</li>
 *   <li>第一人称无光影走 {@link HandPostPass}（{@code rendererKey = "terminus"}）享受独立 4 级真 HDR Bloom + 冷冰青/洋红水平微星芒；
 *       光影包或手动关闭手部 Bloom 时自动平滑退让至极克制冷锐刃边壳。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
@EventBusSubscriber(modid = Annihilationblade.MODID, value = Dist.CLIENT)
public final class TerminusBladeRenderer {
   /** 实时刀尖/刀根采样回调接口（由 Phase 虚空居合刀光管理器注册，零循环依赖）。 */
   @FunctionalInterface
   @OnlyIn(Dist.CLIENT)
   public interface BladeEdgeSink {
      void accept(int stackKey, Vec3 tipWorld, Vec3 baseWorld, Vec3 momentumPos, boolean isFirstPerson);
   }

   private static final ThreadLocal<Boolean> REENTRY_GUARD = ThreadLocal.withInitial(() -> Boolean.FALSE);
   private static final Matrix4f INV_VIEW_SCRATCH = new Matrix4f();
   private static final Vector4f TIP_SCRATCH = new Vector4f();
   private static final Vector4f BASE_SCRATCH = new Vector4f();

   @Nullable
   private static volatile BladeEdgeSink edgeSink;

   private TerminusBladeRenderer() {
   }

   public static void setBladeEdgeSink(@Nullable BladeEdgeSink sink) {
      edgeSink = sink;
   }

   @SubscribeEvent
   public static void onRenderOverride(RenderOverrideEvent event) {
      if (REENTRY_GUARD.get()) {
         return;
      }
      if (!AnnihilationBladeItemSupport.isAnnihilationBlade(event.getStack())) {
         return;
      }
      if (!EngineConfigSnapshot.current().rendererEnabled()
         || !TerminusConfigSnapshot.current().bladeParallaxEnabled()
         || !TerminusShaders.bladeReady()) {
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

      TerminusBladeRenderTypes.BladeVariant variant = resolveVariant(lower, isGui, isFirstPerson);
      if (variant == null) {
         return;
      }

      // Iris/Oculus 光影包 GBuffer 阶段会对所有非 ExtendedShader 的自定义 ShaderInstance 锁死 Color/Depth Mask 使其彻底隐形：
      // - 未走延迟重绘的第一人称手部（如用户关闭延迟手部）直接放行原版渲染，避免隐形或 FOV 错位；
      // - 3D 世界刀体（掉落物 / 刀挂台 / 第三人称）若星穹引擎活跃且队列未满，则转入 AFTER_LEVEL 线性延迟本体 + HDR 通道；
      //   若引擎未激活（如关闭 withShaderPack / FALLBACK / 熔断）则平滑退回原版光影渲染，绝不隐形！
      if (shaderOverrideActive) {
         if (isFirstPerson || !EnginePipeline.INSTANCE.active() || !TerminusBladeRenderQueue.canEnqueue()) {
            return;
         }
      }

      REENTRY_GUARD.set(true);
      try {
         PoseStack poseStack = event.getPoseStack();
         Matrix4f currentPose = poseStack.last().pose();
         int packedLight = resolveBladeLight(currentPose, isGui, variant.shaderMode == 1);

         boolean isBladeBody = "blade".equals(lower) || "blade_damaged".equals(lower);
         boolean isBladePiece = isBladeBody || "blade_fragment".equals(lower) || "handle".equals(lower);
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
               loc -> TerminusBladeRenderTypes.bladeVoid(loc, variant),
               enableGlint
            );
         }

         // 2. 实时捕捉 3D 刀身精确刀尖/刀根世界坐标喂给三阶段空间玻璃撕裂刀光管理器（稳定槽位键防 NBT 同步重置断流）
         if (!isGui && isBladeBody) {
            int stackKey = resolveStableStackKey(event.getStack(), isFirstPerson);
            captureBladeTipForTrail(stackKey, currentPose, isFirstPerson);
         }

         if (isFirstPerson) {
            boolean allowHandBloom = HandPostPass.INSTANCE.isCapturing() && TerminusBladeRenderTypes.effectiveHandBloomEnabled();
            if (allowHandBloom) {
               boolean skipLuminous = isLuminous && TerminusBladeRenderTypes.effectiveGuardMode() == ModConfig.FirstPersonGuardRingMode.HIDDEN;
               if ((isBladeBody || isLuminous || isSheath) && !skipLuminous) {
                  HandPostPass.INSTANCE.enqueueHandMesh(
                     TerminusRenderModule.HAND_RENDERER_KEY,
                     currentPose,
                     activeProj,
                     model,
                     target,
                     texture,
                     variant.shaderMode,
                     TerminusPhaseState.swingMomentum()
                  );
               }
            } else if (isBladeBody && TerminusShaders.bladeShellReady()) {
               TerminusBladeShellCache.ShellMesh fallbackRim = TerminusBladeShellCache.INSTANCE.getOrBuild3DShell(model, target, 0.92F);
               if (!fallbackRim.empty()) {
                  RenderType rimRt = TerminusBladeRenderTypes.bladeShell(texture, TerminusBladeRenderTypes.ShellVariant.FIRST_PERSON_FALLBACK);
                  fallbackRim.emitTo(event.getBuffer().getBuffer(rimRt), poseStack, 140, 232, 255, 138);
               }
            }
         } else if (!isGui) {
            if (isBladePiece || isLuminous || isSheath || isItem) {
               boolean includeShell = isBladeBody && TerminusShaders.bladeShellReady();
               TerminusBladeRenderQueue.enqueue(
                  currentPose, activeProj, model, target, texture,
                  variant.shaderMode,
                  TerminusPhaseState.swingMomentum(),
                  includeShell,
                  0.88F,
                  shaderOverrideActive,
                  packedLight
               );
            }
         }
      } finally {
         REENTRY_GUARD.set(false);
         SlashBladeRenderCompat.resetBladeStaticState();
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

   @Nullable
   private static TerminusBladeRenderTypes.BladeVariant resolveVariant(String lowerTarget, boolean isGui, boolean isFirstPerson) {
      if (isGui) {
         if ("item_blade_luminous".equals(lowerTarget) || "item_bladens_luminous1".equals(lowerTarget)) {
            return TerminusBladeRenderTypes.BladeVariant.GUI_ITEM;
         }
         return lowerTarget.startsWith("item_") ? TerminusBladeRenderTypes.BladeVariant.GUI_ITEM : null;
      }
      if ("blade".equals(lowerTarget) || "blade_damaged".equals(lowerTarget) || "blade_fragment".equals(lowerTarget) || "handle".equals(lowerTarget)) {
         return isFirstPerson
            ? TerminusBladeRenderTypes.BladeVariant.FIRST_PERSON_BLADE
            : TerminusBladeRenderTypes.BladeVariant.WORLD_BLADE;
      }
      if ("blade_luminous".equals(lowerTarget)) {
         return isFirstPerson
            ? TerminusBladeRenderTypes.BladeVariant.FIRST_PERSON_LUMINOUS
            : TerminusBladeRenderTypes.BladeVariant.WORLD_LUMINOUS;
      }
      if ("sheath".equals(lowerTarget)) {
         return isFirstPerson
            ? TerminusBladeRenderTypes.BladeVariant.FIRST_PERSON_SHEATH
            : TerminusBladeRenderTypes.BladeVariant.WORLD_SHEATH;
      }
      if (lowerTarget.startsWith("item_")) {
         return TerminusBladeRenderTypes.BladeVariant.WORLD_ITEM;
      }
      return null;
   }

   /**
    * 为刀光轨迹分配跨 NBT 同步稳定的追踪键：避免 SlashBlade 连斩期间服务端同步 {@code lastActionTime/comboSeq}
    * 重建 {@link ItemStack} 实例导致 {@code System.identityHashCode} 跳变、把连续刀光拦腰斩断。
    */
   private static int resolveStableStackKey(ItemStack stack, boolean isFirstPerson) {
      Minecraft mc = Minecraft.getInstance();
      if (isFirstPerson) {
         if (mc.player != null && stack == mc.player.getOffhandItem()) {
            return 0x3C3C0002;
         }
         return 0x3C3C0001;
      }
      if (mc.level != null) {
         for (Player p : mc.level.players()) {
            if (p == null) {
               continue;
            }
            if (stack == p.getMainHandItem()) {
               return (p.getId() << 3) | 1;
            }
            if (stack == p.getOffhandItem()) {
               return (p.getId() << 3) | 2;
            }
            if (stack == p.getInventory().getItem(0)) {
               return (p.getId() << 3) | 3;
            }
         }
      }
      return System.identityHashCode(stack) | 0x40000000;
   }

   private static void captureBladeTipForTrail(int stackKey, Matrix4f poseInView, boolean isFirstPerson) {
      BladeEdgeSink sink = edgeSink;
      if (sink == null) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc.level == null || mc.isPaused()) {
         return;
      }
      // 实测 annihilation_blade.obj 刀尖 (-291.7, -5.0, 0.0) 与刀根 (-42.5, 2.0, 0.0)
      TIP_SCRATCH.set(-291.7F, -5.0F, 0.0F, 1.0F).mul(poseInView);
      BASE_SCRATCH.set(-42.5F, 2.0F, 0.0F, 1.0F).mul(poseInView);

      if (isFirstPerson) {
         Matrix4f worldProj = FxManager.capturedProjection();
         float worldTanHalf = (Math.abs(worldProj.m11()) > 0.1F) ? (1.0F / Math.abs(worldProj.m11())) : 0.7002F;
         float handTanHalf = 0.7002F;
         float fovRatio = Math.max(0.65F, Math.min(1.65F, worldTanHalf / handTanHalf));

         TIP_SCRATCH.x *= 1.60F * fovRatio;
         TIP_SCRATCH.y *= 1.60F * fovRatio;
         TIP_SCRATCH.z = TIP_SCRATCH.z * 1.66F - 0.60F;
         BASE_SCRATCH.x *= 1.50F * fovRatio;
         BASE_SCRATCH.y *= 1.50F * fovRatio;
         BASE_SCRATCH.z = BASE_SCRATCH.z * 1.54F - 0.48F;
      }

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
      Vec3 momentumPos = isFirstPerson ? tipViewLocal : tipWorld.subtract(baseWorld);
      sink.accept(stackKey, tipWorld, baseWorld, momentumPos, isFirstPerson);
   }
}
