package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.blade;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.render.client.core.FxManager;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.capture.ProceduralAssets;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineConfigSnapshot;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.HandCompat;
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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL33;

/**
 * 湮灭之刃刀体外观 {@link RenderType} 预缓存表与状态守卫。
 * <p>
 * 对称维护 {@code GL_TEXTURE12} 的 64³ {@code Noise3D} 绑定、第一人称 {@code MAIN_TARGET} 防 Fabulous 劫持、
 * CPU 连续角速度积分 {@code BladeSpin} 防长局相位抖动，以及调试覆写开关（护手护眼模式 / 手部真 Bloom）。
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusBladeRenderTypes extends RenderStateShard {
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
      FIRST_PERSON_FALLBACK(2, true);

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
   private static float lastSpinClockSec = Float.NaN;
   private static float ringPhaseOuter;
   private static float ringPhaseCounter;
   private static float bladePulsePhase;
   private static float sheathSweepPhase;
   private static float shellWavePhase;

   @Nullable private static volatile ModConfig.FirstPersonGuardRingMode debugGuardModeOverride;
   @Nullable private static volatile Boolean debugHandBloomOverride;

   private static final RenderStateShard.ShaderStateShard BLADE_VOID_SHADER =
      new RenderStateShard.ShaderStateShard(() -> TerminusShaders.bladeVoid);
   private static final RenderStateShard.ShaderStateShard BLADE_LUMINOUS_SHADER =
      new RenderStateShard.ShaderStateShard(() -> TerminusShaders.bladeLuminous);
   private static final RenderStateShard.ShaderStateShard BLADE_SHELL_SHADER =
      new RenderStateShard.ShaderStateShard(() -> TerminusShaders.bladeShell);

   private static final RenderStateShard.TransparencyStateShard ADDITIVE_GLOW_TRANSPARENCY =
      new RenderStateShard.TransparencyStateShard(
         "terminus_blade_additive",
         () -> {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(SourceFactor.SRC_ALPHA, DestFactor.ONE, SourceFactor.ONE, DestFactor.ZERO);
         },
         () -> {
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
         }
      );

   private TerminusBladeRenderTypes(String name, Runnable setup, Runnable clear) {
      super(name, setup, clear);
   }

   public static void setDebugGuardModeOverride(@Nullable ModConfig.FirstPersonGuardRingMode mode) {
      debugGuardModeOverride = mode;
   }

   public static ModConfig.FirstPersonGuardRingMode effectiveGuardMode() {
      ModConfig.FirstPersonGuardRingMode ov = debugGuardModeOverride;
      return ov != null ? ov : TerminusConfigSnapshot.current().firstPersonGuardMode();
   }

   public static void setDebugHandBloomOverride(@Nullable Boolean enabled) {
      debugHandBloomOverride = enabled;
   }

   public static boolean effectiveHandBloomEnabled() {
      Boolean ov = debugHandBloomOverride;
      return ov != null ? ov : EngineConfigSnapshot.current().firstPersonHandHdrBloom();
   }

   public static RenderType bladeVoid(ResourceLocation texture, BladeVariant variant) {
      return BLADE_CACHE.computeIfAbsent(new BladeKey(texture, variant), TerminusBladeRenderTypes::createBladeType);
   }

   public static RenderType bladeShell(ResourceLocation texture, ShellVariant variant) {
      return SHELL_CACHE.computeIfAbsent(new ShellKey(texture, variant), TerminusBladeRenderTypes::createShellType);
   }

   public static void clearCaches() {
      BLADE_CACHE.clear();
      SHELL_CACHE.clear();
      resetContinuousPhases();
   }

   public static void resetContinuousPhases() {
      lastSpinClockSec = Float.NaN;
   }

   public static boolean allowFirstPersonDepthSlice() {
      return !FxCompat.shaderPackActive() || HandCompat.renderingLateHand;
   }

   private static float wrapTau(float rad) {
      float m = rad % TAU;
      return m < 0.0F ? (m + TAU) : m;
   }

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
      if (dt <= 0.0F || dt > 0.25F) {
         return;
      }
      float clampedDt = Math.min(dt, 0.05F);
      float m = Math.max(0.0F, Math.min(1.0F, momentum));
      float s = Math.max(0.0F, Math.min(1.0F, sheathPulse));
      ringPhaseOuter = wrapTau(ringPhaseOuter + clampedDt * (0.34F + m * 0.95F));
      ringPhaseCounter = wrapTau(ringPhaseCounter + clampedDt * (0.58F + m * 1.45F));
      bladePulsePhase = wrapTau(bladePulsePhase + clampedDt * (1.65F + m * 4.80F));
      sheathSweepPhase = wrapTau(sheathSweepPhase + clampedDt * (1.80F + s * 2.80F));
      shellWavePhase = wrapTau(shellWavePhase + clampedDt * (1.85F + m * 4.20F));
   }

   private static RenderType createBladeType(BladeKey key) {
      BladeVariant v = key.variant;
      RenderStateShard.TexturingStateShard uniformBridge = new RenderStateShard.TexturingStateShard(
         "terminus_blade_uniforms_" + v.name().toLowerCase(),
         () -> {
            savedTex3 = RenderSystem.getShaderTexture(3);
            savedTex4 = RenderSystem.getShaderTexture(4);
            ShaderInstance targetShader = v.additiveLuminous ? TerminusShaders.bladeLuminous : TerminusShaders.bladeVoid;
            applyBladeUniforms(targetShader, v.shaderMode, v.gui, false, v.firstPersonDepthSlice, TerminusPhaseState.swingMomentum());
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

      RenderStateShard.OutputStateShard outputTarget = (v.gui || v.firstPersonDepthSlice) ? MAIN_TARGET : ITEM_ENTITY_TARGET;
      RenderType.CompositeState.CompositeStateBuilder builder = RenderType.CompositeState.builder()
         .setShaderState(v.additiveLuminous ? BLADE_LUMINOUS_SHADER : BLADE_VOID_SHADER)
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

      // 加法发光层满足交换律，关闭无意义的 CPU 逐帧排序（避免 348 对共面双面频繁重排）
      return RenderType.create(
         "terminus_blade_void_" + v.name().toLowerCase() + "_" + key.texture,
         DefaultVertexFormat.NEW_ENTITY,
         VertexFormat.Mode.TRIANGLES,
         512,
         !v.additiveLuminous,
         false,
         builder.createCompositeState(!v.additiveLuminous)
      );
   }

   private static RenderType createShellType(ShellKey key) {
      ShellVariant v = key.variant;
      RenderStateShard.TexturingStateShard uniformBridge = new RenderStateShard.TexturingStateShard(
         "terminus_blade_shell_uniforms_" + v.name().toLowerCase(),
         () -> {
            applyShellUniforms(TerminusShaders.bladeShell, v.shellMode, false, TerminusPhaseState.swingMomentum());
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
         .setTextureState(new RenderStateShard.TextureStateShard(key.texture, true, false))
         .setTexturingState(uniformBridge)
         .setTransparencyState(ADDITIVE_GLOW_TRANSPARENCY)
         .setCullState(NO_CULL)
         .setWriteMaskState(COLOR_WRITE)
         .setOutputState(outputTarget)
         .createCompositeState(false);

      return RenderType.create(
         "terminus_blade_shell_" + v.name().toLowerCase() + "_" + key.texture,
         DefaultVertexFormat.NEW_ENTITY,
         VertexFormat.Mode.TRIANGLES,
         512,
         false,
         true,
         state
      );
   }

   /** 上传刀体三态相变、蓝图抹除态、连续积分相位与程序化纹理。 */
   public static void applyBladeUniforms(
      @Nullable ShaderInstance shader,
      int shaderMode,
      boolean isGui,
      boolean hdrPass,
      boolean isFirstPerson,
      float swingMomentum
   ) {
      applyBladeUniforms(shader, shaderMode, isGui, hdrPass ? 1 : 0, isFirstPerson, swingMomentum, LightTexture.FULL_BRIGHT, false);
   }

   /**
    * 上传刀体三态相变、蓝图抹除态、连续积分相位、程序化纹理与可选延迟本体世界光照。
    *
    * @param passMode {@code 0}=常规主 Pass, {@code 1}=HDR 泛光 Pass, {@code 2}=光影延迟本体线性 Pass
    */
   public static void applyBladeUniforms(
      @Nullable ShaderInstance shader,
      int shaderMode,
      boolean isGui,
      int passMode,
      boolean isFirstPerson,
      float swingMomentum,
      int packedLight,
      boolean useCustomLight
   ) {
      if (shader == null) {
         return;
      }
      boolean externalSamplers = (passMode != 0);
      EngineQuality.Spec spec = EnginePipeline.INSTANCE.quality().effectiveSpec();
      int pomSteps;
      if (isGui) {
         pomSteps = 8;
      } else {
         pomSteps = switch (spec.preset()) {
            case ULTIMATE -> 28;
            case CINEMATIC -> 24;
            case BALANCED -> 14;
            case FALLBACK -> 8;
         };
      }
      float timeSec = EngineClock.renderTimeSeconds();
      float liberation = TerminusPhaseState.liberationPhase();
      float blueprint = TerminusPhaseState.blueprintPhase();
      float drawOrSheath = (shaderMode == 2) ? TerminusPhaseState.sheathPulse() : TerminusPhaseState.drawWavePos();
      float sealFlash = TerminusPhaseState.sheatheSealFlash();
      boolean guardHideInFp = effectiveGuardMode() == ModConfig.FirstPersonGuardRingMode.HIDDEN;

      advanceContinuousSpinPhases(timeSec, swingMomentum, TerminusPhaseState.sheathPulse());

      boolean hasLut = ProceduralAssets.INSTANCE.ensureUploaded();
      boolean hasNoise3D = hasLut && ProceduralAssets.INSTANCE.noise3dTexture() != 0;
      if (!externalSamplers && hasLut) {
         int bbTex = ProceduralAssets.INSTANCE.blackbodyLutTexture();
         int bnTex = ProceduralAssets.INSTANCE.blueNoiseTexture();
         RenderSystem.setShaderTexture(3, bbTex);
         RenderSystem.setShaderTexture(4, bnTex);
         shader.setSampler("Sampler3", bbTex);
         shader.setSampler("Sampler4", bnTex);
      }

      if (isGui) {
         GUI_ROT_SCRATCH.identity().rotateY(timeSec * 0.22F).rotateX(0.32F);
         shader.safeGetUniform("InvViewRot").set(GUI_ROT_SCRATCH);
      } else {
         Matrix4f view = FxManager.capturedView();
         if (Math.abs(view.determinant()) > 1.0E-5F) {
            INV_VIEW_ROT_SCRATCH.set(view).m30(0.0F).m31(0.0F).m32(0.0F).transpose();
         } else {
            INV_VIEW_ROT_SCRATCH.identity();
         }
         shader.safeGetUniform("InvViewRot").set(INV_VIEW_ROT_SCRATCH);
      }

      shader.safeGetUniform("StTime").set(timeSec);
      shader.safeGetUniform("BladeConfig").set(
         (float)shaderMode, (float)pomSteps, isGui ? 1.0F : 0.0F, (float)passMode
      );
      shader.safeGetUniform("BladeMeta").set(
         1.05F, Math.max(0.0F, Math.min(1.0F, swingMomentum)), hasLut ? 1.0F : 0.0F, isFirstPerson ? 1.0F : 0.0F
      );
      shader.safeGetUniform("BladePhase").set(
         liberation, drawOrSheath, guardHideInFp ? 1.0F : 0.0F, hasNoise3D ? 1.0F : 0.0F
      );
      shader.safeGetUniform("BladeSpin").set(
         ringPhaseOuter, ringPhaseCounter, bladePulsePhase, sheathSweepPhase
      );
      shader.safeGetUniform("BladeBlueprint").set(
         blueprint, 0.0F, sealFlash, 0.0F
      );
      float lmU = (LightTexture.block(packedLight) + 0.5F) / 16.0F;
      float lmV = (LightTexture.sky(packedLight) + 0.5F) / 16.0F;
      shader.safeGetUniform("BladeLight").set(lmU, lmV, useCustomLight ? 1.0F : 0.0F, 0.0F);
   }

   public static void applyShellUniforms(
      @Nullable ShaderInstance shader, int shellMode, boolean hdrPass, float swingMomentum
   ) {
      applyShellUniforms(shader, shellMode, hdrPass, swingMomentum, false);
   }

   public static void applyShellUniforms(
      @Nullable ShaderInstance shader, int shellMode, boolean hdrPass, float swingMomentum, boolean worldExactDepth
   ) {
      if (shader == null) {
         return;
      }
      float timeSec = EngineClock.renderTimeSeconds();
      advanceContinuousSpinPhases(timeSec, swingMomentum, TerminusPhaseState.sheathPulse());
      shader.safeGetUniform("StTime").set(timeSec);
      shader.safeGetUniform("ShellParams").set(
         1.02F, Math.max(0.0F, Math.min(1.0F, swingMomentum)), (float)shellMode, hdrPass ? 1.0F : 0.0F
      );
      shader.safeGetUniform("BladePhase").set(
         TerminusPhaseState.liberationPhase(), TerminusPhaseState.blueprintPhase(), 0.0F, 0.0F
      );
      shader.safeGetUniform("BladeSpin").set(shellWavePhase, worldExactDepth ? 1.0F : 0.0F, 0.0F, 0.0F);
   }

   private static void bindNoise3DStateSafe() {
      noise3dBoundInState = false;
      if (!ProceduralAssets.INSTANCE.ensureUploaded()) {
         return;
      }
      int noiseTex = ProceduralAssets.INSTANCE.noise3dTexture();
      if (noiseTex <= 0) {
         return;
      }
      GL13.glActiveTexture(GL13.GL_TEXTURE0 + GlGuard.NOISE3D_UNIT);
      savedNoise3dTex = GL11.glGetInteger(GL12.GL_TEXTURE_BINDING_3D);
      savedNoise3dSampler = GL11.glGetInteger(GL33.GL_SAMPLER_BINDING);
      GL33.glBindSampler(GlGuard.NOISE3D_UNIT, 0);
      GL11.glBindTexture(GL12.GL_TEXTURE_3D, noiseTex);
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      noise3dBoundInState = true;
   }

   private static void restoreNoise3DStateSafe() {
      if (!noise3dBoundInState) {
         return;
      }
      noise3dBoundInState = false;
      GL13.glActiveTexture(GL13.GL_TEXTURE0 + GlGuard.NOISE3D_UNIT);
      GL11.glBindTexture(GL12.GL_TEXTURE_3D, savedNoise3dTex);
      GL33.glBindSampler(GlGuard.NOISE3D_UNIT, savedNoise3dSampler);
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
   }
}
