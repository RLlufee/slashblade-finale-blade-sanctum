package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.world_rift;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.config.ModConfig;
import QWQ.QingYi.annihilationbladeex.render_engine.CameraShakeImpulse;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePass;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.capture.CinemaTextures;
import QWQ.QingYi.annihilationbladeex.render_engine.capture.ProceduralAssets;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineQuality;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationbladeex.render_engine.optics.OpticsState;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 湮灭之刃 SE 2「裂界·因果伤痕（神威）」Stage 4 非欧奇点 Uniform 打包、前景实体深度遮罩绑定与稳态电影光学助手。
 * <p>
 * <ul>
 *   <li>零 GC 封装最多 8 座真 3D 弦月日蚀奇点（含绷弦预备张力 {@code preSnapTension} 与临界空间断口参数）；</li>
 *   <li>将 Stage 2a 已渲染完毕的 {@code targets.body} 只读绑定至 {@code GL_TEXTURE15 (BodyMaskTex)}，使 Stage 4 光子环与后盘
 *       在前景扭曲活体处真实退让，彻底根除「白圈硬切僵尸脸」；并彻底停用低清 42m {@code WorldCapture} 区块硬切，根除犬牙锯齿与蓝灰月牙；</li>
 *   <li><b>绝对稳态电影定焦原则（0% FOV 抽拉）</b>：靠保高光暗场压制、冷靛水平变形星芒与克制短震营造空间撕裂威压，彻底告别镜头晕眩。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusWorldRiftRendererHelper {
   public static final int MAX_SCENE_VORTICES = 8;
   public static final int MAX_BRIDGES = 6;

   /** 供 Stage 4 非欧奇点着色器消费的单奇点帧快照。 */
   public record VortexSample(
      Vec3 worldCenter,
      float camDistSqr,
      float outerRadius,
      Vector3f axisN,
      float twistRad,
      float suckStrength,
      float holeRadius,
      float intensity,
      float snapPulse,
      float spinSign,
      float preSnapTension,
      float reboundPulse,
      float handoffStretch
   ) {
   }

   /** 供 Stage 4 消费的多奇点引力导轨 / 共振桥。 */
   public record BridgeSample(Vec3 start, Vec3 end, float strength, float phase) {
   }

   // 零 GC 上传缓冲（由单个 TerminusWorldRiftFx 实例持有，每帧覆写）
   private final float[] vortexPosRad = new float[MAX_SCENE_VORTICES * 4];
   private final float[] vortexAxisSpin = new float[MAX_SCENE_VORTICES * 4];
   private final float[] vortexState = new float[MAX_SCENE_VORTICES * 4];
   private final float[] vortexMeta = new float[MAX_SCENE_VORTICES * 4];
   private final float[] bridgeStart = new float[MAX_BRIDGES * 4];
   private final float[] bridgeEnd = new float[MAX_BRIDGES * 4];
   private final Matrix4f viewProjScratch = new Matrix4f();

   public static int maxVorticesForQuality(EngineQuality.Spec spec) {
      if (spec == null || spec.preset() == ModConfig.StellarisQualityPreset.FALLBACK) {
         return 0;
      }
      return switch (spec.preset()) {
         case ULTIMATE -> 8;
         case CINEMATIC -> 6;
         case BALANCED -> 4;
         default -> 0;
      };
   }

   /** 构建 Stage 4 全分辨率双输出（outColor + outEmit）真 3D 弦月日蚀 × 线破圆空间裂界 Pass。 */
   @Nullable
   public EnginePass buildVortexScenePass(
      FxFrame frame,
      EngineQuality.Spec quality,
      List<VortexSample> sortedVortices,
      List<BridgeSample> bridges,
      float blueprintMix,
      float globalIntensity
   ) {
      if (!TerminusShaders.worldRiftVortexReady() || globalIntensity <= 0.004F) {
         return null;
      }
      int maxCap = maxVorticesForQuality(quality);
      if (maxCap <= 0 || (sortedVortices.isEmpty() && bridges.isEmpty())) {
         return null;
      }

      int vCount = Math.min(maxCap, Math.min(MAX_SCENE_VORTICES, sortedVortices.size()));
      int bCount = Math.min(MAX_BRIDGES, bridges.size());
      if (vCount <= 0 && bCount <= 0) {
         return null;
      }

      Arrays.fill(this.vortexPosRad, 0.0F);
      Arrays.fill(this.vortexAxisSpin, 0.0F);
      Arrays.fill(this.vortexState, 0.0F);
      Arrays.fill(this.vortexMeta, 0.0F);
      Arrays.fill(this.bridgeStart, 0.0F);
      Arrays.fill(this.bridgeEnd, 0.0F);

      float minU = 1.0F, minV = 1.0F, maxU = 0.0F, maxV = 0.0F;
      boolean fullScreen = false;

      for (int i = 0; i < vCount; i++) {
         VortexSample s = sortedVortices.get(i);
         int o = i * 4;
         float rx = (float)(s.worldCenter.x - frame.camera.x);
         float ry = (float)(s.worldCenter.y - frame.camera.y);
         float rz = (float)(s.worldCenter.z - frame.camera.z);

         this.vortexPosRad[o] = rx;
         this.vortexPosRad[o + 1] = ry;
         this.vortexPosRad[o + 2] = rz;
         this.vortexPosRad[o + 3] = s.outerRadius;

         this.vortexAxisSpin[o] = s.axisN.x;
         this.vortexAxisSpin[o + 1] = s.axisN.y;
         this.vortexAxisSpin[o + 2] = s.axisN.z;
         this.vortexAxisSpin[o + 3] = s.twistRad;

         this.vortexState[o] = s.suckStrength;
         this.vortexState[o + 1] = s.holeRadius;
         this.vortexState[o + 2] = s.intensity;
         this.vortexState[o + 3] = s.snapPulse;

         this.vortexMeta[o] = s.spinSign;
         this.vortexMeta[o + 1] = s.preSnapTension;
         this.vortexMeta[o + 2] = s.reboundPulse;
         this.vortexMeta[o + 3] = s.handoffStretch;

         // 预留 1.85x 保守裁剪范围以完整覆盖宽银幕空间裂界断口与引力透镜过渡区
         EnginePass.ScreenRect rect = EnginePass.projectSphereRect(frame, s.worldCenter, s.outerRadius * 1.85F);
         if (rect == null) {
            fullScreen = true;
         } else if (!rect.empty()) {
            minU = Math.min(minU, Math.max(0.0F, rect.minU() - 0.05F));
            minV = Math.min(minV, Math.max(0.0F, rect.minV() - 0.05F));
            maxU = Math.max(maxU, Math.min(1.0F, rect.maxU() + 0.05F));
            maxV = Math.max(maxV, Math.min(1.0F, rect.maxV() + 0.05F));
         }
      }

      for (int i = 0; i < bCount; i++) {
         BridgeSample b = bridges.get(i);
         int o = i * 4;
         this.bridgeStart[o] = (float)(b.start.x - frame.camera.x);
         this.bridgeStart[o + 1] = (float)(b.start.y - frame.camera.y);
         this.bridgeStart[o + 2] = (float)(b.start.z - frame.camera.z);
         this.bridgeStart[o + 3] = b.strength;

         this.bridgeEnd[o] = (float)(b.end.x - frame.camera.x);
         this.bridgeEnd[o + 1] = (float)(b.end.y - frame.camera.y);
         this.bridgeEnd[o + 2] = (float)(b.end.z - frame.camera.z);
         this.bridgeEnd[o + 3] = b.phase;
         fullScreen = true;
      }

      EnginePass.ScreenRect scissor = null;
      if (!fullScreen) {
         if (maxU <= minU || maxV <= minV) {
            return null;
         }
         if (!(minU <= 0.015F && minV <= 0.015F && maxU >= 0.985F && maxV >= 0.985F)) {
            scissor = new EnginePass.ScreenRect(minU, minV, maxU, maxV);
         }
      }

      this.viewProjScratch.set(frame.projection).mul(frame.view);
      final Matrix4f vpCopy = new Matrix4f(this.viewProjScratch);

      // 只读绑定 Stage 2a 已渲染完毕的 targets.body，供 Stage 4 识别前景扭曲实体以实现真实前后遮挡（0 FBO 自采样）
      final int bodyTex = EnginePipeline.INSTANCE.targets().body.texture();
      final boolean hasBodyMask = bodyTex > 0;

      // 优先绑定 1024² 哈勃 Curl 星云图集（terminus_nebula_disk.png），未解码完成前无缝回退 256² DiskNoiseTex
      CinemaTextures.INSTANCE.startBackgroundPreload();
      int diskFallback = ProceduralAssets.INSTANCE.ready() ? ProceduralAssets.INSTANCE.diskNoiseTexture() : 0;
      final int nebulaTex = CinemaTextures.INSTANCE.textureOrFallback(CinemaTextures.Asset.TERMINUS_NEBULA_DISK, diskFallback);
      final float nebulaMode = (nebulaTex > 0 && nebulaTex != diskFallback) ? 1.0F : (nebulaTex > 0 ? 0.0F : -1.0F);
      final float primarySteps = switch (quality.preset()) {
         case ULTIMATE -> 54.0F;
         case CINEMATIC -> 46.0F;
         default -> 36.0F;
      };

      final int fVCount = vCount;
      final int fBCount = bCount;
      final float fBp = Mth.clamp(blueprintMix, 0.0F, 1.0F);
      final float fGlobalInt = Mth.clamp(globalIntensity, 0.0F, 1.4F);
      // 极度克制的冷棱镜微色散倍率（彻底根绝白天蓝天绿草劈出黄/橙色带）
      final float caScale = (quality.preset() == ModConfig.StellarisQualityPreset.BALANCED) ? 0.16F : 0.24F;

      return new EnginePass(
         EnginePass.Kind.SCENE,
         () -> TerminusShaders.worldRiftVortex,
         shader -> {
            shader.safeGetUniform("ViewProj").set(vpCopy);
            shader.safeGetUniform("RiftMeta").set((float)fVCount, (float)fBCount, caScale, 1.0F);
            shader.safeGetUniform("CaptureMeta").set(0.0F, hasBodyMask ? 1.0F : 0.0F, fBp, fGlobalInt);
            shader.safeGetUniform("NebulaMeta").set(nebulaMode, primarySteps, 0.0F, 0.0F);
         },
         programId -> {
            if (nebulaTex > 0) {
               EnginePipeline.bindOptional2D(programId, "NebulaDiskTex", GlGuard.RELIEF_META_UNIT, nebulaTex);
            }
            if (hasBodyMask) {
               EnginePipeline.bindOptional2D(programId, "BodyMaskTex", GlGuard.WORLD_CAPTURE_UNIT, bodyTex);
            }
            EnginePipeline.uploadVec4Array(programId, "VortexPosRad", this.vortexPosRad);
            EnginePipeline.uploadVec4Array(programId, "VortexAxisSpin", this.vortexAxisSpin);
            EnginePipeline.uploadVec4Array(programId, "VortexState", this.vortexState);
            EnginePipeline.uploadVec4Array(programId, "VortexMeta", this.vortexMeta);
            EnginePipeline.uploadVec4Array(programId, "BridgeStart", this.bridgeStart);
            EnginePipeline.uploadVec4Array(programId, "BridgeEnd", this.bridgeEnd);
         },
         scissor
      );
   }

   /** 汇总本帧全奇点光学后处理：零 FOV 抽拉，以保高光深暗压场、锐利冷青水平变形星芒与干脆裂界冲击帧营造高级电影震撼。 */
   public static void applyOptics(
      OpticsState optics,
      float maxTwistTension,
      float maxPreSnap,
      float maxSnapPulse,
      float maxRebound,
      float snapImpactElapsedSec,
      boolean snapImpactActive,
      boolean localCaster,
      float distAttn,
      float cancelFade,
      float bpMix
   ) {
      if (distAttn <= 0.02F || cancelFade <= 0.01F) {
         return;
      }
      float weight = distAttn * cancelFade;

      // 水平变形星芒：蓄压期极静谧，临界绷弦至裂界斩断瞬间如利刃拉出冷冰青宽银幕星芒
      float streak = (0.12F * maxTwistTension + 0.42F * maxPreSnap + 1.32F * maxSnapPulse + 0.24F * maxRebound) * weight;
      if (streak > optics.streakStrength) {
         optics.streakStrength = streak;
         optics.streakThreshold = 1.68F;
         if (bpMix > 0.5F) {
            optics.streakTintR = 0.96F; optics.streakTintG = 0.98F; optics.streakTintB = 1.00F;
         } else {
            float m = Mth.clamp(maxSnapPulse * 0.30F, 0.0F, 0.30F);
            optics.streakTintR = Mth.lerp(m, 0.20F, 0.72F);
            optics.streakTintG = Mth.lerp(m, 0.88F, 0.42F);
            optics.streakTintB = Mth.lerp(m, 1.00F, 0.96F);
         }
      }

      // 绷弦预备拍与蓄压期：轻度冷暗角凝聚视线（绝对零 FOV 变动！）
      float darkFocus = Math.max(maxTwistTension * 0.20F, maxPreSnap * 0.36F);
      if (darkFocus > 0.02F) {
         optics.vignette = Math.max(optics.vignette, darkFocus * weight);
         optics.vignetteR = 0.005F; optics.vignetteG = 0.010F; optics.vignetteB = 0.036F;
      }
      // 绷弦最后 0.15s 微压环境光，为下一拍裂界斩断做影调反差蓄势
      if (maxPreSnap > 0.05F) {
         optics.selectiveDarkVeil = Math.max(optics.selectiveDarkVeil, maxPreSnap * 0.26F * weight);
      }

      // 临界裂界斩断脉冲：高对比保高光深暗压场 + 极克制微色差，零 FOV 抽拉、零白屏爆闪
      if (maxSnapPulse > 0.02F) {
         optics.aberration = Math.max(optics.aberration, maxSnapPulse * 0.16F * weight);
         optics.zoomBlur = Math.max(optics.zoomBlur, maxSnapPulse * 0.08F * weight);
         optics.selectiveDarkVeil = Math.max(optics.selectiveDarkVeil, maxSnapPulse * 0.56F * weight);
         optics.bloomMultiplier = Math.max(optics.bloomMultiplier, 1.0F + 0.32F * maxSnapPulse * weight);
         optics.flash = Math.max(optics.flash, 0.045F * maxSnapPulse * maxSnapPulse * weight);
         optics.flashR = 0.52F; optics.flashG = 0.86F; optics.flashB = 1.00F;
      }

      // 临界斩断瞬态极短 0.12s 引力塌缩冲击帧（受 OFF/SAFE/FULL 分级约束）
      if (localCaster && snapImpactActive && snapImpactElapsedSec >= 0.0F && snapImpactElapsedSec < 0.12F) {
         float env = snapImpactElapsedSec < 0.05F ? 0.92F : Mth.clamp((1.0F - (snapImpactElapsedSec - 0.05F) / 0.07F) * 0.92F, 0.0F, 1.0F);
         float strength = env * weight;
         if (strength > optics.impactStrength) {
            optics.impactPreset = ImpactFrameSequencer.Preset.WORLD_RIFT_SNAP;
            optics.impactElapsedSeconds = snapImpactElapsedSec;
            optics.impactStrength = strength;
         }
      }
   }

   /**
    * 触发 SE 2 裂界·神威第 3 拍「临界裂界斩断」绵长近线性震屏（主 yaw/pitch、严格 0 roll 防晕）。
    * <p>
    * 因地制宜融入经典长余震精髓：
    * <ul>
    *   <li>单链模式：首拍扎实砸出空间撕裂重击，随后以近线性缓衰减
    *       {@code (1-p)^1.35} 绵延覆盖残骸吞噬 → 视界塌缩 → 余威散尽全过程，单链连跳间自然衔接成浪；</li>
    *   <li>断空联动模式
    *       层层推升空间共振余威并严控峰值防晕。</li>
    * </ul>
    */
   public static void triggerSnapShake(float distAttn, boolean linkage) {
      if (distAttn <= 0.04F) {
         return;
      }
      float baseDeg = linkage ? 1.90F : 2.75F;
      float durationSec = linkage ? 1.80F : 1.05F;
      float freqHz = linkage ? 54.0F : 52.0F;
      float capDeg = linkage ? 3.35F : 3.20F;
      CameraShakeImpulse.INSTANCE.trigger(
         "terminus_world_rift_snap",
         CameraShakeImpulse.Style.LINEAR_SUSTAIN,
         baseDeg * distAttn,
         durationSec,
         freqHz,
         capDeg
      );
   }

   /**
    * 触发 SE 2 裂界·神威第 4 拍「视界归零收口」低沉合拢重音（pitch 主导、0 roll，约 0.32s），
    * 在主震绵长余威之上补一记短促干脆的视界吸空顿挫。
    */
   public static void triggerSealShake(float distAttn, boolean linkage) {
      if (distAttn <= 0.08F) {
         return;
      }
      float baseDeg = linkage ? 0.80F : 1.00F;
      CameraShakeImpulse.INSTANCE.trigger(
         "terminus_world_rift_seal",
         CameraShakeImpulse.Style.THUD,
         baseDeg * distAttn,
         0.32F,
         28.0F,
         1.20F
      );
   }

   /** SE 2 震屏已全面升格为 {@link CameraShakeImpulse} 零歪头脉冲脆震，旧正弦连续通道恒返回 0 防摇船感。 */
   public static float computeShake(float maxTwistTension, float maxSnapPulse, float maxRebound, float distAttn, float cancelFade) {
      return 0.0F;
   }
}
