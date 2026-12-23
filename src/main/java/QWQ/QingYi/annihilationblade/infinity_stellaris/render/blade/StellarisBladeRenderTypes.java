package QWQ.QingYi.annihilationblade.infinity_stellaris.render.blade;

import QWQ.QingYi.annihilationblade.config.ModConfig;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationblade.render.client.core.FxManager;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.gl.HandCompat;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.capture.ProceduralAssets;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineShaders;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL33;

/**
 * 无尽星空刀体渲染{@link RenderType} 预缓存表（安全 {@code GL_TEXTURE12} 3D 噪声绑定 + Fabulous 兼容）。
 * <p>
 * <ul>
 *   <li>严格落实 3.4 红线 #4：{@code Noise3D = 12} 在着色器链接期静态写入程序态，{@code setupState/clearState} 成对保存/绑定/还原
 *       {@code GL_TEXTURE12} 的 {@code GL_TEXTURE_3D} 与 {@code Sampler12} 并同步 {@code GL_TEXTURE0}，配合 {@code HasNoise3D} 未就绪回退；</li>
 *   <li>所有 {@code FIRST_PERSON_*} 变体改用 {@code MAIN_TARGET}（彻底规避 Fabulous 图形下 {@code ITEM_ENTITY_TARGET} 劫持 FBO）；</li>
 *   <li>统一向刀身、护手、刀鞘与刃壳上传连续动态相变 {@code BladePhase}（双色域相变、拔刀星波/刀鞘共振、护手隐藏开关与 {@code HasNoise3D}）。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisBladeRenderTypes extends RenderStateShard {
   public enum BladeVariant {
      WORLD_BLADE(0, false, false, false),
      WORLD_LUMINOUS(1, false, false, true),
      WORLD_SHEATH(2, false, false, false),
      WORLD_ITEM(3, false, false, false),
      FIRST_PERSON_BLADE(0, false, true, false),
      FIRST_PERSON_LUMINOUS(1, false, true, true),
      FIRST_PERSON_SHEATH(2, false, true, false),
      GUI_ITEM(3, true, false, false);

      final int shaderMode;
      final boolean gui;
      final boolean firstPersonDepthSlice;
      final boolean additiveLuminous;

      BladeVariant(int shaderMode, boolean gui, boolean firstPersonDepthSlice, boolean additiveLuminous) {
         this.shaderMode = shaderMode;
         this.gui = gui;
         this.firstPersonDepthSlice = firstPersonDepthSlice;
         this.additiveLuminous = additiveLuminous;
      }
   }

   public enum ShellVariant {
      WORLD(0, false),
      GUI(1, false),
      FIRST_PERSON(0, true),
      /** 光影包开启或关闭手部真 Bloom 时的第一人称克制锐边退让壳（取代旧版 3.10F 模糊白雾壳）。 */
      FIRST_PERSON_HALO(2, true);

      final int shellMode;
      final boolean firstPersonDepthSlice;

      ShellVariant(int shellMode, boolean firstPersonDepthSlice) {
         this.shellMode = shellMode;
         this.firstPersonDepthSlice = firstPersonDepthSlice;
      }
   }

   private record BladeKey(ResourceLocation texture, BladeVariant variant) {
   }

   private record ShellKey(ResourceLocation texture, ShellVariant variant) {
   }

   private static final Map<BladeKey, RenderType> BLADE_CACHE = new ConcurrentHashMap<>();
   private static final Map<ShellKey, RenderType> SHELL_CACHE = new ConcurrentHashMap<>();
   private static final Matrix4f INV_VIEW_ROT_SCRATCH = new Matrix4f();
   private static final Matrix4f GUI_ROT_SCRATCH = new Matrix4f();

   private static int savedTex3;
   private static int savedTex4;
   private static int savedNoise3dTex;
   private static int savedNoise3dSampler;
   private static boolean noise3dBoundInState;

   private static final float TAU = (float)(Math.PI * 2.0);
   /** 实时挥刀动量（0..1），由 {@link QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.StellarisSlashTrailManager} 写入。 */
   private static volatile float currentSwingMomentum;
   /** CPU 连续速度积分相位状态（∫ω(t)dt mod 2π，杜绝着色器 StTime*(base+momentum*k) 在长局时跳角度闪烁）。 */
   private static float lastSpinClockSec = Float.NaN;
   private static float ringPhaseOuter;
   private static float ringPhaseCounter;
   private static float bladePulsePhase;
   private static float sheathSweepPhase;
   private static float shellWavePhase;

   private static final RenderStateShard.ShaderStateShard BLADE_COSMIC_SHADER =
      new RenderStateShard.ShaderStateShard(() -> EngineShaders.bladeCosmic);

   private static final RenderStateShard.ShaderStateShard BLADE_LUMINOUS_SHADER =
      new RenderStateShard.ShaderStateShard(() -> EngineShaders.bladeLuminous);

   private static final RenderStateShard.ShaderStateShard BLADE_SHELL_SHADER =
      new RenderStateShard.ShaderStateShard(() -> EngineShaders.bladeShell);

   private static final RenderStateShard.TransparencyStateShard ADDITIVE_GLOW_TRANSPARENCY =
      new RenderStateShard.TransparencyStateShard(
         "stellaris_blade_additive",
         () -> {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(SourceFactor.SRC_ALPHA, DestFactor.ONE, SourceFactor.ONE, DestFactor.ZERO);
         },
         () -> {
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
         }
      );

   private StellarisBladeRenderTypes(String name, Runnable setup, Runnable clear) {
      super(name, setup, clear);
   }

   public static void setSwingMomentum(float momentum) {
      currentSwingMomentum = Math.max(0.0F, Math.min(1.0F, momentum));
   }

   public static float swingMomentum() {
      return currentSwingMomentum;
   }

   public static RenderType bladeCosmic(ResourceLocation texture, BladeVariant variant) {
      return BLADE_CACHE.computeIfAbsent(new BladeKey(texture, variant), StellarisBladeRenderTypes::createBladeType);
   }

   public static RenderType bladeShell(ResourceLocation texture, ShellVariant variant) {
      return SHELL_CACHE.computeIfAbsent(new ShellKey(texture, variant), StellarisBladeRenderTypes::createShellType);
   }

   public static void clearCaches() {
      BLADE_CACHE.clear();
      SHELL_CACHE.clear();
      resetContinuousPhases();
   }

   /** 切换世界或重置管线时清零连续积分时钟，防止跨世界时间跳变导致瞬时相位拉扯。 */
   public static void resetContinuousPhases() {
      lastSpinClockSec = Float.NaN;
   }

   private static float wrapTau(float rad) {
      float m = rad % TAU;
      return m < 0.0F ? (m + TAU) : m;
   }

   /** 每渲染帧按暂停冻结世界时钟仅推进一次连续积分角相位，确保同帧主 Pass、HandEmit 与 3D 队列 100% 同步无撕裂。 */
   private static void advanceContinuousSpinPhases(float nowSec, float momentum, float sheathPulse) {
      if (Float.isNaN(lastSpinClockSec)) {
         lastSpinClockSec = nowSec;
         return;
      }
      if (nowSec == lastSpinClockSec) {
         return;
      }
      float dt = nowSec - lastSpinClockSec;
      lastSpinClockSec = nowSec;
      // 72000t 周期回绕或切图跳变直接忽略本步，绝不产生相位突变
      if (dt <= 0.0F || dt > 0.25F) {
         return;
      }
      float clampedDt = Math.min(dt, 0.05F);
      float m = Math.max(0.0F, Math.min(1.0F, momentum));
      float s = Math.max(0.0F, Math.min(1.0F, sheathPulse));
      ringPhaseOuter = wrapTau(ringPhaseOuter + clampedDt * (0.42F + m * 0.95F));
      ringPhaseCounter = wrapTau(ringPhaseCounter + clampedDt * (1.10F + m * 1.85F));
      bladePulsePhase = wrapTau(bladePulsePhase + clampedDt * (3.20F + m * 6.50F));
      sheathSweepPhase = wrapTau(sheathSweepPhase + clampedDt * (2.40F + s * 3.00F));
      shellWavePhase = wrapTau(shellWavePhase + clampedDt * (4.20F + m * 5.20F));
   }

   private static RenderType createBladeType(BladeKey key) {
      BladeVariant v = key.variant;
      RenderStateShard.TexturingStateShard uniformBridge = new RenderStateShard.TexturingStateShard(
         "stellaris_blade_uniforms_" + v.name().toLowerCase(),
         () -> {
            savedTex3 = RenderSystem.getShaderTexture(3);
            savedTex4 = RenderSystem.getShaderTexture(4);
            ShaderInstance targetShader = v.additiveLuminous ? EngineShaders.bladeLuminous : EngineShaders.bladeCosmic;
            applyBladeUniforms(targetShader, v.shaderMode, v.gui, false, v.firstPersonDepthSlice, currentSwingMomentum);
            bindNoise3DStateSafe();
            if (v.firstPersonDepthSlice && allowFirstPersonDepthSlice()) {
               GL11.glDepthRange(0.0, 0.05);
            }
         },
         () -> {
            restoreNoise3DStateSafe();
            RenderSystem.setShaderTexture(3, savedTex3);
            RenderSystem.setShaderTexture(4, savedTex4);
            if (v.firstPersonDepthSlice) {
               GL11.glDepthRange(0.0, 1.0);
            }
         }
      );

      // 第一人称与 GUI 统一走 MAIN_TARGET，杜绝 Fabulous 图形下 ITEM_ENTITY_TARGET 劫持 FBO 或画入不再合成的离屏目标
      RenderStateShard.OutputStateShard outputTarget = (v.gui || v.firstPersonDepthSlice) ? MAIN_TARGET : ITEM_ENTITY_TARGET;

      RenderType.CompositeState.CompositeStateBuilder builder = RenderType.CompositeState.builder()
         .setShaderState(v.additiveLuminous ? BLADE_LUMINOUS_SHADER : BLADE_COSMIC_SHADER)
         .setTextureState(new RenderStateShard.TextureStateShard(key.texture, v.additiveLuminous, true))
         .setTexturingState(uniformBridge)
         .setLightmapState(LIGHTMAP)
         .setOverlayState(OVERLAY)
         .setOutputState(outputTarget);

      if (v.additiveLuminous) {
         builder.setTransparencyState(ADDITIVE_GLOW_TRANSPARENCY)
            .setCullState(NO_CULL)
            .setWriteMaskState(COLOR_WRITE);
      } else {
         builder.setTransparencyState(TRANSLUCENT_TRANSPARENCY)
            .setCullState(CULL)
            .setWriteMaskState(COLOR_DEPTH_WRITE);
      }

      return RenderType.create(
         "stellaris_blade_cosmic_" + v.name().toLowerCase() + "_" + key.texture,
         DefaultVertexFormat.NEW_ENTITY,
         VertexFormat.Mode.TRIANGLES,
         512,
         !v.additiveLuminous,
         v.additiveLuminous,
         builder.createCompositeState(!v.additiveLuminous)
      );
   }

   private static RenderType createShellType(ShellKey key) {
      ShellVariant v = key.variant;
      RenderStateShard.TexturingStateShard uniformBridge = new RenderStateShard.TexturingStateShard(
         "stellaris_shell_uniforms_" + v.name().toLowerCase(),
         () -> {
            applyShellUniforms(EngineShaders.bladeShell, v.shellMode, false, currentSwingMomentum);
            if (v.firstPersonDepthSlice && allowFirstPersonDepthSlice()) {
               GL11.glDepthRange(0.0, 0.05);
            }
         },
         () -> {
            if (v.firstPersonDepthSlice) {
               GL11.glDepthRange(0.0, 1.0);
            }
         }
      );

      RenderStateShard.OutputStateShard outputTarget = (v.shellMode == 1 || v.firstPersonDepthSlice) ? MAIN_TARGET : ITEM_ENTITY_TARGET;
      RenderType.CompositeState state = RenderType.CompositeState.builder()
         .setShaderState(BLADE_SHELL_SHADER)
         .setTextureState(new RenderStateShard.TextureStateShard(key.texture, false, false))
         .setTexturingState(uniformBridge)
         .setTransparencyState(ADDITIVE_GLOW_TRANSPARENCY)
         .setCullState(NO_CULL)
         .setWriteMaskState(COLOR_WRITE)
         .setOutputState(outputTarget)
         .createCompositeState(false);

      return RenderType.create(
         "stellaris_blade_shell_" + v.name().toLowerCase() + "_" + key.texture,
         DefaultVertexFormat.NEW_ENTITY,
         VertexFormat.Mode.TRIANGLES,
         512,
         false,
         true,
         state
      );
   }

   /**
    * 严格执行 3.4 红线 #4：在原版 {@link RenderType} {@code setupState} 中对称保存并绑定 64³ {@code Noise3D}
    * 至 {@code GL_TEXTURE12}（清空外部 Sampler12 污染并同步回 {@code GL_TEXTURE0}）。
    * 即使后台烘焙尚未完成也会绑定有效的 1×1×1 {@code dummyNoise3dTex}，绝不让 OpenGL 采样未完整 3D 纹理。
    */
   private static void bindNoise3DStateSafe() {
      int n3 = ProceduralAssets.INSTANCE.noise3dTexture();
      if (n3 == 0) {
         noise3dBoundInState = false;
         return;
      }
      int unit = GL13.GL_TEXTURE0 + GlGuard.NOISE3D_UNIT;
      GL13.glActiveTexture(unit);
      savedNoise3dTex = GL11.glGetInteger(GL12.GL_TEXTURE_BINDING_3D);
      GL11.glBindTexture(GL12.GL_TEXTURE_3D, n3);
      if (GlGuard.supportsSamplerObjects()) {
         savedNoise3dSampler = GL33.glGetIntegeri(GL33.GL_SAMPLER_BINDING, GlGuard.NOISE3D_UNIT);
         if (savedNoise3dSampler != 0) {
            GL33.glBindSampler(GlGuard.NOISE3D_UNIT, 0);
         }
      } else {
         savedNoise3dSampler = 0;
      }
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      noise3dBoundInState = true;
   }

   private static void restoreNoise3DStateSafe() {
      if (!noise3dBoundInState) {
         return;
      }
      noise3dBoundInState = false;
      int unit = GL13.GL_TEXTURE0 + GlGuard.NOISE3D_UNIT;
      GL13.glActiveTexture(unit);
      GL11.glBindTexture(GL12.GL_TEXTURE_3D, savedNoise3dTex);
      if (GlGuard.supportsSamplerObjects()) {
         GL33.glBindSampler(GlGuard.NOISE3D_UNIT, savedNoise3dSampler);
      }
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
   }

   /** 配置目标刀体着色器（cosmic / luminous / hdr）的全部动态 uniform、黑体/蓝噪声与 BladePhase（兼容旧签名）。 */
   public static void applyBladeUniforms(
      @Nullable ShaderInstance shader,
      int shaderMode,
      boolean isGui,
      boolean hdrPass,
      boolean firstPerson,
      float momentum
   ) {
      applyBladeUniforms(shader, shaderMode, isGui, hdrPass ? 1 : 0, firstPerson, momentum, LightTexture.FULL_BRIGHT, false);
   }

   /**
    * 配置目标刀体着色器（cosmic / luminous / hdr / 光影延迟本体）的全部动态 uniform、黑体/蓝噪声、BladePhase 与世界光照。
    *
    * @param passMode {@code 0}=常规主 Pass, {@code 1}=HDR 高能泛光 Pass, {@code 2}=光影包延迟本体线性 Pass
    */
   public static void applyBladeUniforms(
      @Nullable ShaderInstance shader,
      int shaderMode,
      boolean isGui,
      int passMode,
      boolean firstPerson,
      float momentum,
      int packedLight,
      boolean useCustomLight
   ) {
      if (shader == null) {
         return;
      }
      boolean externalSamplers = (passMode != 0);
      float time = EngineClock.renderTimeSeconds();
      EngineQuality.Spec spec = EnginePipeline.INSTANCE.quality().effectiveSpec();
      float pomSteps;
      if (isGui) {
         pomSteps = 10.0F;
      } else {
         pomSteps = switch (spec.preset()) {
            case ULTIMATE -> 32.0F;
            case CINEMATIC -> 28.0F;
            case BALANCED -> 14.0F;
            case FALLBACK -> 8.0F;
         };
      }

      boolean assetsReady = ProceduralAssets.INSTANCE.tryUploadNonBlocking();
      if (!externalSamplers) {
         if (assetsReady) {
            int bbTex = ProceduralAssets.INSTANCE.blackbodyLutTexture();
            int bnTex = ProceduralAssets.INSTANCE.blueNoiseTexture();
            RenderSystem.setShaderTexture(3, bbTex);
            RenderSystem.setShaderTexture(4, bnTex);
            shader.setSampler("Sampler3", bbTex);
            shader.setSampler("Sampler4", bnTex);
         } else {
            int fallback = RenderSystem.getShaderTexture(0);
            RenderSystem.setShaderTexture(3, fallback);
            RenderSystem.setShaderTexture(4, fallback);
            shader.setSampler("Sampler3", fallback);
            shader.setSampler("Sampler4", fallback);
         }
      }

      if (isGui) {
         GUI_ROT_SCRATCH.identity().rotateY(time * 0.24F).rotateX(0.32F);
         shader.safeGetUniform("InvViewRot").set(GUI_ROT_SCRATCH);
      } else {
         INV_VIEW_ROT_SCRATCH.set(FxManager.capturedView());
         INV_VIEW_ROT_SCRATCH.m30(0.0F).m31(0.0F).m32(0.0F).m03(0.0F).m13(0.0F).m23(0.0F).m33(1.0F).transpose();
         shader.safeGetUniform("InvViewRot").set(INV_VIEW_ROT_SCRATCH);
      }

      float phase = StellarisPhaseState.bladePhase();
      float sheathPulse = StellarisPhaseState.sheathPulse();
      float waveOrSheath = (shaderMode == 2) ? sheathPulse : StellarisPhaseState.drawWavePos();
      boolean hideGuardFp = EngineConfigSnapshot.current().firstPersonGuardRingMode() == ModConfig.FirstPersonGuardRingMode.HIDDEN;
      float clampedMomentum = Math.max(0.0F, Math.min(1.0F, momentum));

      float spinOuter;
      float spinCounter;
      float spinPulse;
      float spinSheath;
      if (isGui) {
         spinOuter = wrapTau(time * 0.42F);
         spinCounter = wrapTau(time * 1.10F);
         spinPulse = wrapTau(time * 3.20F);
         spinSheath = wrapTau(time * 2.40F);
      } else {
         advanceContinuousSpinPhases(time, clampedMomentum, sheathPulse);
         spinOuter = ringPhaseOuter;
         spinCounter = ringPhaseCounter;
         spinPulse = bladePulsePhase;
         spinSheath = sheathSweepPhase;
      }

      shader.safeGetUniform("StTime").set(time);
      shader.safeGetUniform("BladeConfig").set((float)shaderMode, pomSteps, isGui ? 1.0F : 0.0F, (float)passMode);
      shader.safeGetUniform("BladeMeta").set(1.00F, clampedMomentum, assetsReady ? 1.0F : 0.0F, firstPerson ? 1.0F : 0.0F);
      shader.safeGetUniform("BladePhase").set(phase, waveOrSheath, hideGuardFp ? 1.0F : 0.0F, assetsReady ? 1.0F : 0.0F);
      shader.safeGetUniform("BladeSpin").set(spinOuter, spinCounter, spinPulse, spinSheath);
      float lmU = (LightTexture.block(packedLight) + 0.5F) / 16.0F;
      float lmV = (LightTexture.sky(packedLight) + 0.5F) / 16.0F;
      shader.safeGetUniform("BladeLight").set(lmU, lmV, useCustomLight ? 1.0F : 0.0F, 0.0F);
   }

   /** 配置目标刃壳着色器（bladeShell / bladeShellHdr）全部动态 uniform 与动态相变。 */
   public static void applyShellUniforms(@Nullable ShaderInstance shader, int shellMode, boolean hdrPass, float momentum) {
      applyShellUniforms(shader, shellMode, hdrPass, momentum, false);
   }

   /** 配置目标刃壳着色器（bladeShell / bladeShellHdr）全部动态 uniform、动态相变与可选世界精确深度模式。 */
   public static void applyShellUniforms(@Nullable ShaderInstance shader, int shellMode, boolean hdrPass, float momentum, boolean worldExactDepth) {
      if (shader == null) {
         return;
      }
      if (!hdrPass) {
         shader.setSampler("Sampler1", RenderSystem.getShaderTexture(0));
      }
      float time = EngineClock.renderTimeSeconds();
      float clampedMomentum = Math.max(0.0F, Math.min(1.0F, momentum));
      float spinShell;
      if (shellMode == 1) {
         spinShell = wrapTau(time * 4.20F);
      } else {
         advanceContinuousSpinPhases(time, clampedMomentum, StellarisPhaseState.sheathPulse());
         spinShell = shellWavePhase;
      }
      shader.safeGetUniform("StTime").set(time);
      shader.safeGetUniform("ShellParams").set(1.00F, clampedMomentum, (float)shellMode, hdrPass ? 1.0F : 0.0F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), -1.0F, 0.0F, 0.0F);
      shader.safeGetUniform("BladeSpin").set(spinShell, worldExactDepth ? 1.0F : 0.0F, 0.0F, 0.0F);
   }

   public static boolean allowFirstPersonDepthSlice() {
      return !FxCompat.shaderPackActive() || HandCompat.renderingLateHand;
   }
}
