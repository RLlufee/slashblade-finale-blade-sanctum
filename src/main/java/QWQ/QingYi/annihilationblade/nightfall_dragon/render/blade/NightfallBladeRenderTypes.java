package QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render.client.core.FxManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.capture.ProceduralAssets;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.gl.HandCompat;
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
 * 魔龙夜陨刀体 {@link RenderType} 分态预缓存表与 OpenGL 状态守卫。
 * <p>
 * 按 {@code (texture, variant, formBucket)} 三元键隔离批次，配合动态态定点冲刷避免同形态多把刀
 * 互相覆盖瞬态过渡参数；对称维护 {@code Sampler3(NHR)}、{@code Sampler4(EMK)} 与 {@code GL_TEXTURE12(Noise3D)} 绑定。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallBladeRenderTypes extends RenderStateShard {
   public enum BladeVariant {
      WORLD_BLADE(0, false, false, true),
      WORLD_SHEATH(2, false, false, true),
      WORLD_ITEM(3, false, false, true),
      FIRST_PERSON_BLADE(0, false, true, true),
      FIRST_PERSON_SHEATH(2, false, true, true),
      GUI_ITEM(3, true, false, false),
      GUI_BLADE(0, true, false, true),
      GUI_SHEATH(2, true, false, true);

      final int shaderMode;
      final boolean gui;
      final boolean firstPersonDepthSlice;
      final boolean cull;

      BladeVariant(int shaderMode, boolean gui, boolean firstPersonDepthSlice, boolean cull) {
         this.shaderMode = shaderMode;
         this.gui = gui;
         this.firstPersonDepthSlice = firstPersonDepthSlice;
         this.cull = cull;
      }
   }

   private record BladeKey(ResourceLocation texture, BladeVariant variant, int formBucket) {
   }

   private record AuraKey(int formBucket, boolean gui, int variantCode) {
   }

   private static final class BucketDynamic {
      float formProgress;
      float pulseEnergy;
      float swingMomentum;
      float spineLiftNorm;
      float chainHeat01;
      boolean initialized;
   }

   private static final Map<BladeKey, RenderType> BLADE_CACHE = new ConcurrentHashMap<>();
   private static final Map<AuraKey, RenderType> ITEM_AURA_CACHE = new ConcurrentHashMap<>();
   private static final BucketDynamic[][] BUCKET_DYNAMICS = new BucketDynamic[BladeVariant.values().length][3];
   static {
      for (int v = 0; v < BUCKET_DYNAMICS.length; v++) {
         for (int b = 0; b < 3; b++) {
            BUCKET_DYNAMICS[v][b] = new BucketDynamic();
         }
      }
      resetBucketDynamics();
   }

   private static final Matrix4f INV_VIEW_ROT_SCRATCH = new Matrix4f();
   private static final Matrix4f GUI_ROT_SCRATCH = new Matrix4f();

   private static int savedTex3;
   private static int savedTex4;
   private static int savedTex5;
   private static int savedAuraTex0;
   private static int savedAuraTex1;
   private static int savedAuraTex2;
   private static int savedAuraTex3;
   private static int savedAuraTex4;
   private static int savedNoise3dTex;
   private static int savedNoise3dSampler;
   private static boolean noise3dBoundInState;

   private static final RenderStateShard.ShaderStateShard BLADE_PBR_SHADER =
      new RenderStateShard.ShaderStateShard(() -> NightfallShaders.bladePbr);
   private static final RenderStateShard.ShaderStateShard ITEM_AURA_SHADER =
      new RenderStateShard.ShaderStateShard(() -> NightfallShaders.itemAura);
   private static final RenderStateShard.TransparencyStateShard PREMULTIPLIED_AURA_TRANSPARENCY =
      new RenderStateShard.TransparencyStateShard(
         "nightfall_premultiplied_aura",
         () -> {
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
         },
         () -> {
            RenderSystem.disableBlend();
            RenderSystem.defaultBlendFunc();
         }
      );

   private NightfallBladeRenderTypes(String name, Runnable setup, Runnable clear) {
      super(name, setup, clear);
   }

   public static void clearCaches() {
      BLADE_CACHE.clear();
      ITEM_AURA_CACHE.clear();
      resetBucketDynamics();
   }

   private static void resetBucketDynamics() {
      for (int v = 0; v < BUCKET_DYNAMICS.length; v++) {
         for (int b = 0; b < 3; b++) {
            BUCKET_DYNAMICS[v][b].formProgress = NightfallBladeStateTracker.bucketToForm01(b);
            BUCKET_DYNAMICS[v][b].pulseEnergy = 0.0F;
            BUCKET_DYNAMICS[v][b].swingMomentum = 0.0F;
            BUCKET_DYNAMICS[v][b].spineLiftNorm = 0.0F;
            BUCKET_DYNAMICS[v][b].chainHeat01 = 0.0F;
            BUCKET_DYNAMICS[v][b].initialized = false;
         }
      }
   }

   public static boolean allowFirstPersonDepthSlice() {
      return !FxCompat.shaderPackActive() || HandCompat.renderingLateHand;
   }

   /** 判断当前状态是否偏离静态默认桶参数（存在过渡、崩链、脉冲、挥刀或抬鳞）。 */
   public static boolean isDynamicState(int formBucket, NightfallBladeStateTracker.RenderState state) {
      float defForm = NightfallBladeStateTracker.bucketToForm01(Math.max(0, Math.min(2, formBucket)));
      return Math.abs(state.formProgress - defForm) > 0.005F
         || state.pulseEnergy > 0.005F
         || state.swingMomentum > 0.005F
         || state.spineLiftNorm > 0.005F
         || state.chainHeat01 > 0.005F;
   }

   /** 判断写入当前动态参数是否会与同变体同形态桶前序未提交批次产生参数冲突。 */
   public static boolean wouldConflictWithBucket(BladeVariant variant, int formBucket, NightfallBladeStateTracker.RenderState state) {
      int b = Math.max(0, Math.min(2, formBucket));
      BucketDynamic d = BUCKET_DYNAMICS[variant.ordinal()][b];
      if (!d.initialized) {
         return false;
      }
      return Math.abs(d.formProgress - state.formProgress) > 0.005F
         || Math.abs(d.pulseEnergy - state.pulseEnergy) > 0.01F
         || Math.abs(d.swingMomentum - state.swingMomentum) > 0.02F
         || Math.abs(d.spineLiftNorm - state.spineLiftNorm) > 0.01F
         || Math.abs(d.chainHeat01 - state.chainHeat01) > 0.01F;
   }

   /** 记录指定变体与形态桶在常规 passMode=0 中的最新动态动画参数（供同批次渲染消费）。 */
   public static void updateBucketDynamic(BladeVariant variant, int formBucket, NightfallBladeStateTracker.RenderState state) {
      int b = Math.max(0, Math.min(2, formBucket));
      BucketDynamic d = BUCKET_DYNAMICS[variant.ordinal()][b];
      d.formProgress = state.formProgress;
      d.pulseEnergy = state.pulseEnergy;
      d.swingMomentum = state.swingMomentum;
      d.spineLiftNorm = state.spineLiftNorm;
      d.chainHeat01 = state.chainHeat01;
      d.initialized = true;
   }

   public static RenderType bladePbr(ResourceLocation texture, BladeVariant variant, int formBucket) {
      int b = Math.max(0, Math.min(2, formBucket));
      return BLADE_CACHE.computeIfAbsent(new BladeKey(texture, variant, b), NightfallBladeRenderTypes::createBladeType);
   }

   /** 获取物品图标贴身龙炎、轮廓 SDF 与雷弧特效 {@link RenderType}（按形态桶、上下文与图标变体缓存）。 */
   public static RenderType itemAura(int formBucket, boolean isGui, int variantCode) {
      int b = Math.max(0, Math.min(2, formBucket));
      int v = Math.max(0, Math.min(2, variantCode));
      return ITEM_AURA_CACHE.computeIfAbsent(new AuraKey(b, isGui, v), NightfallBladeRenderTypes::createItemAuraType);
   }

   private static RenderType createItemAuraType(AuraKey key) {
      int bucket = key.formBucket;
      boolean isGui = key.gui;
      int variantCode = key.variantCode;
      RenderStateShard.TexturingStateShard auraBridge = new RenderStateShard.TexturingStateShard(
         "nightfall_item_aura_uniforms_" + (isGui ? "gui" : "world") + "_f" + bucket + "_v" + variantCode,
         () -> {
            savedAuraTex0 = RenderSystem.getShaderTexture(0);
            savedAuraTex1 = RenderSystem.getShaderTexture(1);
            savedAuraTex2 = RenderSystem.getShaderTexture(2);
            savedAuraTex3 = RenderSystem.getShaderTexture(3);
            savedAuraTex4 = RenderSystem.getShaderTexture(4);
            ShaderInstance shader = NightfallShaders.itemAura;
            if (shader != null) {
               int flameTex = NightfallShaders.vfxInkFlameTexId();
               int boltTex = NightfallShaders.vfxLightningTexId();
               int ringTex = NightfallShaders.vfxRuneRingTexId();
               int riftTex = NightfallShaders.vfxVoidClawRiftTexId();
               int sdfTex = NightfallBladeTextures.INSTANCE.iconSdfTexId();
               if (flameTex > 0) {
                  RenderSystem.setShaderTexture(0, flameTex);
                  shader.setSampler("Sampler0", flameTex);
               }
               if (boltTex > 0) {
                  RenderSystem.setShaderTexture(1, boltTex);
                  shader.setSampler("Sampler1", boltTex);
               }
               if (ringTex > 0) {
                  RenderSystem.setShaderTexture(2, ringTex);
                  shader.setSampler("Sampler2", ringTex);
               }
               if (riftTex > 0) {
                  RenderSystem.setShaderTexture(3, riftTex);
                  shader.setSampler("Sampler3", riftTex);
               }
               if (sdfTex > 0) {
                  RenderSystem.setShaderTexture(4, sdfTex);
                  shader.setSampler("Sampler4", sdfTex);
               } else if (flameTex > 0) {
                  RenderSystem.setShaderTexture(4, flameTex);
                  shader.setSampler("Sampler4", flameTex);
               }
               boolean hasNoise = ProceduralAssets.INSTANCE.ensureUploaded() && ProceduralAssets.INSTANCE.noise3dTexture() > 0;
               shader.safeGetUniform("StTime").set(EngineClock.renderTimeSeconds());
               shader.safeGetUniform("AuraPhase").set(
                  NightfallBladeStateTracker.bucketToForm01(bucket),
                  isGui ? 1.0F : 0.0F,
                  1.0F,
                  hasNoise ? 1.0F : 0.0F
               );
               shader.safeGetUniform("AuraSdf").set(
                  sdfTex > 0 ? 1.0F : 0.0F,
                  (float)variantCode,
                  1.0F,
                  1.0F
               );
            }
            bindNoise3DStateSafe();
         },
         () -> {
            restoreNoise3DStateSafe();
            RenderSystem.setShaderTexture(0, savedAuraTex0);
            RenderSystem.setShaderTexture(1, savedAuraTex1);
            RenderSystem.setShaderTexture(2, savedAuraTex2);
            RenderSystem.setShaderTexture(3, savedAuraTex3);
            RenderSystem.setShaderTexture(4, savedAuraTex4);
         }
      );

      RenderType.CompositeState state = RenderType.CompositeState.builder()
         .setShaderState(ITEM_AURA_SHADER)
         .setTexturingState(auraBridge)
         .setTransparencyState(PREMULTIPLIED_AURA_TRANSPARENCY)
         .setCullState(NO_CULL)
         .setWriteMaskState(COLOR_WRITE)
         .setOutputState(isGui ? MAIN_TARGET : ITEM_ENTITY_TARGET)
         .createCompositeState(false);

      return RenderType.create(
         "nightfall_item_aura_" + (isGui ? "gui" : "world") + "_f" + bucket + "_v" + variantCode,
         DefaultVertexFormat.POSITION_COLOR_TEX,
         VertexFormat.Mode.TRIANGLES,
         256,
         false,
         false,
         state
      );
   }

   private static RenderType createBladeType(BladeKey key) {
      BladeVariant v = key.variant;
      int bucket = key.formBucket;
      RenderStateShard.TexturingStateShard uniformBridge = new RenderStateShard.TexturingStateShard(
         "nightfall_blade_uniforms_" + v.name().toLowerCase() + "_f" + bucket,
         () -> {
            savedTex3 = RenderSystem.getShaderTexture(3);
            savedTex4 = RenderSystem.getShaderTexture(4);
            savedTex5 = RenderSystem.getShaderTexture(5);
            BucketDynamic dyn = BUCKET_DYNAMICS[v.ordinal()][bucket];
            float formVal = v.gui ? NightfallBladeStateTracker.bucketToForm01(bucket) : dyn.formProgress;
            float pulseVal = v.gui ? 0.0F : dyn.pulseEnergy;
            float momVal = v.gui ? 0.0F : dyn.swingMomentum;
            float liftNorm = v.gui ? 0.0F : dyn.spineLiftNorm;
            float chainHeat = v.gui ? 0.0F : dyn.chainHeat01;
            applyBladeUniforms(
               NightfallShaders.bladePbr,
               v.shaderMode,
               v.gui,
               0,
               v.firstPersonDepthSlice,
               formVal,
               pulseVal,
               momVal,
               liftNorm,
               null,
               0.0F,
               chainHeat,
               false,
               LightTexture.FULL_BRIGHT,
               false,
               false
            );
            bindNoise3DStateSafe();
            if (v.firstPersonDepthSlice && allowFirstPersonDepthSlice()) {
               GL11.glDepthRange(0.0, 0.05);
            }
         },
         () -> {
            restoreNoise3DStateSafe();
            RenderSystem.setShaderTexture(3, savedTex3);
            RenderSystem.setShaderTexture(4, savedTex4);
            RenderSystem.setShaderTexture(5, savedTex5);
            if (v.firstPersonDepthSlice) {
               GL11.glDepthRange(0.0, 1.0);
            }
         }
      );

      RenderStateShard.OutputStateShard outputTarget = (v.gui || v.firstPersonDepthSlice) ? MAIN_TARGET : ITEM_ENTITY_TARGET;
      RenderType.CompositeState state = RenderType.CompositeState.builder()
         .setShaderState(BLADE_PBR_SHADER)
         .setTextureState(new RenderStateShard.TextureStateShard(key.texture, false, true))
         .setTexturingState(uniformBridge)
         .setLightmapState(LIGHTMAP)
         .setOverlayState(OVERLAY)
         .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
         .setCullState(v.cull ? CULL : NO_CULL)
         .setWriteMaskState(COLOR_DEPTH_WRITE)
         .setOutputState(outputTarget)
         .createCompositeState(true);

      return RenderType.create(
         "nightfall_blade_pbr_" + v.name().toLowerCase() + "_f" + bucket + "_" + key.texture,
         DefaultVertexFormat.NEW_ENTITY,
         VertexFormat.Mode.TRIANGLES,
         512,
         true,
         false,
         state
      );
   }

   /**
    * 统一上传魔龙夜陨刀体三态 PBR / HDR 着色器 uniform 与采样器。
    *
    * @param passMode {@code 0}=常规实体/GUI, {@code 1}=HandPostPass/hdrGeo 线性 HDR, {@code 2}=Iris 延迟线性本体
    */
   public static void applyBladeUniforms(
      @Nullable ShaderInstance shader,
      int shaderMode,
      boolean isGui,
      int passMode,
      boolean isFirstPerson,
      float formProgress,
      float pulseEnergy,
      float swingMomentum,
      float spineLiftNorm,
      @Nullable float[] spineLifts,
      float chainBurst01,
      float chainHeat01,
      boolean gpuAnimEnable,
      int packedLight,
      boolean useCustomLight,
      boolean worldExactDepth
   ) {
      if (shader == null) {
         return;
      }
      EngineQuality.Spec spec = EnginePipeline.INSTANCE.quality().effectiveSpec();
      float pomSteps = isGui ? 0.0F : (spec.preset() == fallbackPreset() ? 0.0F : 3.0F);
      float timeSec = EngineClock.renderTimeSeconds();

      int nhrTex = NightfallBladeTextures.INSTANCE.nhrTexId();
      int emkTex = NightfallBladeTextures.INSTANCE.emkTexId();
      int sealTex = NightfallBladeTextures.INSTANCE.iconDragonSealTexId();
      boolean hasPbr = nhrTex > 0 && emkTex > 0;
      if (passMode == 0 && hasPbr) {
         RenderSystem.setShaderTexture(3, nhrTex);
         RenderSystem.setShaderTexture(4, emkTex);
         shader.setSampler("Sampler3", nhrTex);
         shader.setSampler("Sampler4", emkTex);
      }
      if (passMode == 0 && sealTex > 0) {
         RenderSystem.setShaderTexture(5, sealTex);
         shader.setSampler("Sampler5", sealTex);
      }

      boolean hasNoise3D = ProceduralAssets.INSTANCE.ensureUploaded() && ProceduralAssets.INSTANCE.noise3dTexture() > 0;

      if (passMode != 1 && passMode != 3) {
         if (isGui) {
            GUI_ROT_SCRATCH.identity().rotateY(timeSec * 0.68F).rotateX(0.28F);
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
      }

      shader.safeGetUniform("StTime").set(timeSec);
      shader.safeGetUniform("BladeConfig").set((float)shaderMode, pomSteps, isGui ? 1.0F : 0.0F, (float)passMode);
      shader.safeGetUniform("BladeMeta").set(
         1.0F,
         Math.max(0.0F, Math.min(1.0F, swingMomentum)),
         hasPbr ? 1.0F : 0.0F,
         isFirstPerson ? 1.0F : 0.0F
      );
      shader.safeGetUniform("BladePhase").set(
         Math.max(0.0F, Math.min(1.0F, formProgress)),
         Math.max(0.0F, Math.min(1.0F, pulseEnergy)),
         Math.max(0.0F, Math.min(1.0F, spineLiftNorm)),
         hasNoise3D ? 1.0F : 0.0F
      );
      float lmU = (LightTexture.block(packedLight) + 0.5F) / 16.0F;
      float lmV = (LightTexture.sky(packedLight) + 0.5F) / 16.0F;
      // passMode=1/3(HDR/剪影掩码) 将 BladeLight.w 用作世界共享深度开关；passMode=0/2(PBR) 传递图标封印龙首纹理就绪状态
      float lightAux = (passMode == 1 || passMode == 3) ? (worldExactDepth ? 1.0F : 0.0F) : (sealTex > 0 ? 1.0F : 0.0F);
      shader.safeGetUniform("BladeLight").set(lmU, lmV, useCustomLight ? 1.0F : 0.0F, lightAux);

      if (spineLifts != null && spineLifts.length >= NightfallBladeAnchors.SPINE_COUNT) {
         shader.safeGetUniform("SpineLiftA").set(spineLifts[0], spineLifts[1], spineLifts[2], spineLifts[3]);
         shader.safeGetUniform("SpineLiftB").set(spineLifts[4], spineLifts[5], spineLifts[6], spineLifts[7]);
         shader.safeGetUniform("SpineLiftC").set(spineLifts[8], chainBurst01, chainHeat01, gpuAnimEnable ? 1.0F : 0.0F);
      } else {
         shader.safeGetUniform("SpineLiftA").set(0.0F, 0.0F, 0.0F, 0.0F);
         shader.safeGetUniform("SpineLiftB").set(0.0F, 0.0F, 0.0F, 0.0F);
         shader.safeGetUniform("SpineLiftC").set(0.0F, chainBurst01, chainHeat01, gpuAnimEnable ? 1.0F : 0.0F);
      }
   }

   private static QWQ.QingYi.annihilationblade.config.ModConfig.StellarisQualityPreset fallbackPreset() {
      return QWQ.QingYi.annihilationblade.config.ModConfig.StellarisQualityPreset.FALLBACK;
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
      if (GlGuard.supportsSamplerObjects()) {
         savedNoise3dSampler = GL11.glGetInteger(GL33.GL_SAMPLER_BINDING);
         GL33.glBindSampler(GlGuard.NOISE3D_UNIT, 0);
      }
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
      if (GlGuard.supportsSamplerObjects()) {
         GL33.glBindSampler(GlGuard.NOISE3D_UNIT, savedNoise3dSampler);
      }
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
   }
}
