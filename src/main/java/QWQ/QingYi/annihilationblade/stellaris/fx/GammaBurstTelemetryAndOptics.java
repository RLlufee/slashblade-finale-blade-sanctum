package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.debug.StellarisDiagnosticProfiler;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisCloudSuppression;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisReliefArray;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.optics.ImpactFrameSequencer;
import QWQ.QingYi.annihilationblade.stellaris.optics.StellarisOpticsState;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.pattern.GammaBurstPattern;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * SE 3「伽马霆爆」浮雕聚焦阵列、天空裂口、地表遥测合批与光学/震屏贡献器（Step 9.2 自 {@link GammaBurstFx} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class GammaBurstTelemetryAndOptics {
   private GammaBurstTelemetryAndOptics() {
   }

   static void collectReliefArrays(GammaBurstFx fx, FxFrame frame, StellarisQuality.Spec quality, List<StellarisReliefArray> out) {
      float t = fx.age(frame.partialTick);
      float warn = fx.spec.warningTicks();
      float beamEnd = warn + fx.spec.beamTicks();
      float total = fx.spec.totalTicks();
      float cancel = fx.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F) {
         return;
      }
      // 若处于平滑淡出期且当前已有满额活跃轨道炮，主动让出 3D 浮雕槽位给新发射批次
      if (fx.isCancelling() && GammaBurstFx.countNonCancellingActive() >= GammaBurstFx.MAX_CONCURRENT) {
         return;
      }

      float warnProg = GammaBurstFx.clamp01(t / Math.max(1.0F, warn));
      float surge = GammaBurstFx.smoothstep(0.68F, 1.0F, warnProg);
      float afterProg = t > beamEnd ? GammaBurstFx.clamp01((t - beamEnd) / Math.max(1.0F, total - beamEnd)) : 0.0F;
      float fadeOut = 1.0F - GammaBurstFx.smoothstep(0.18F, 0.92F, afterProg);
      float opacity = GammaBurstFx.smoothstep(0.0F, 0.14F, warnProg) * fadeOut * cancel;
      if (opacity <= 0.003F) {
         return;
      }

      float phase = StellarisPhaseState.bladePhase();
      Vec3 g = fx.spec.groundPos();
      int layers = fx.layout.arrayLayerCount();

      // 连续速度积分相位：预警期随倒计时逐渐提速，贯地期全速运转，余韵期缓慢降速停摆
      float spinClock = frame.time * (0.95F + 0.75F * warnProg) + fx.seed01 * 6.28318F;

      for (int layer = 0; layer < layers; layer++) {
         // 3 层自上而下依次错峰点燃：顶层 0.00 → 中层 0.14 → 底层 0.28，极富天基武器逐级解锁仪式感
         float layerDelay = layer * 0.14F;
         float reveal = GammaBurstFx.clamp01((warnProg - layerDelay) / Math.max(0.22F, 0.68F - layerDelay));
         if (reveal <= 0.005F) {
            continue;
         }

         // 底层聚焦环临近发射时向落点轻微垂降蓄能（1.6m × ceilingScale）
         float dropOffset = (layer == layers - 1)
            ? (GammaBurstFx.smoothstep(0.60F, 1.0F, warnProg) * (1.0F - afterProg) * 1.55F * fx.layout.ceilingScale())
            : 0.0F;
         Vec3 center = new Vec3(g.x, g.y + fx.layout.arrayRelY()[layer] - dropOffset, g.z);

         // 反旋排布：层 0 正旋、层 1 逆旋、层 2 高速正旋；内星阵永远与外环反旋
         float dir = (layer % 2 == 0) ? 1.0F : -1.0F;
         float speedMult = 1.0F + layer * 0.42F;
         float outerSpin = spinClock * dir * speedMult;
         float innerSpin = -spinClock * dir * (speedMult * 1.55F);

         // 三层渐进色温：顶层切伦科夫冰青 → 中层天文星金校准 → 底层冰青→星金→白热（同步响应 BladePhase）
         int rgb;
         if (layer == 0) {
            rgb = GammaBurstFx.lerpRgb(GammaBurstFx.COL_CYAN, GammaBurstFx.COL_VIOLET, phase * 0.55F);
         } else if (layer == 1) {
            rgb = GammaBurstFx.lerpRgb(GammaBurstFx.COL_GOLD, 0xFF9442, phase * 0.45F);
         } else {
            int baseLow = GammaBurstFx.lerpRgb(GammaBurstFx.COL_CYAN, GammaBurstFx.COL_GOLD, GammaBurstFx.smoothstep(0.35F, 0.85F, warnProg));
            rgb = GammaBurstFx.lerpRgb(baseLow, GammaBurstFx.COL_WHITE, surge * 0.65F);
         }

         float intensity = (1.15F + 0.55F * surge + (t >= warn && t < beamEnd ? 0.55F : 0.0F))
            * (1.0F - afterProg * 0.45F);

         // 轻微动态倾角（< 3.5°）让仰视时 3D 物理圆管的金属受光层次更立体
         float tiltAmt = 0.045F * (layer == 1 ? -1.0F : 1.0F);
         Vector3f normal = new Vector3f(
            (float)Math.cos(fx.seed01 * 6.28 + layer * 2.1) * tiltAmt,
            1.0F,
            (float)Math.sin(fx.seed01 * 6.28 + layer * 2.1) * tiltAmt
         ).normalize();

         out.add(new StellarisReliefArray(
            center,
            normal,
            fx.layout.arrayRadius()[layer],
            outerSpin,
            innerSpin,
            fx.layout.arrayTubeScale()[layer],
            reveal,
            intensity,
            rgb,
            StellarisReliefArray.VARIANT_ORBITAL_FOCUS,
            opacity
         ));
      }
   }


   static void collectSkyRequests(GammaBurstFx self, FxFrame frame, StellarisQuality.Spec quality, QWQ.QingYi.annihilationblade.stellaris.engine.StellarisSkyRequest out) {
      int frameSeq = StellarisManager.renderFrameSeq();
      if (GammaBurstFx.lastSkySubmitFrame == frameSeq) {
         return;
      }
      GammaBurstFx.lastSkySubmitFrame = frameSeq;
      GammaBurstFx.FRAME_SCRATCH.clear();
      StellarisManager.collectActive(GammaBurstFx.class, GammaBurstFx.FRAME_SCRATCH);
      GammaBurstFx.FRAME_SCRATCH.sort((a, b) -> Boolean.compare(a.isCancelling(), b.isCancelling()));
      GammaBurstFx.lastActiveCount = GammaBurstFx.FRAME_SCRATCH.size();
      for (GammaBurstFx fx : GammaBurstFx.FRAME_SCRATCH) {
         if (!fx.spec.skyOpen()) {
            continue;
         }
         CelestialNebulaDomePass.RiftDesc rift = buildRiftDesc(fx, frame);
         if (rift != null) {
            out.addRift(rift);
         }
      }
      GammaBurstFx.FRAME_SCRATCH.clear();
   }


   static void collectPasses(GammaBurstFx fx, FxFrame frame, StellarisQuality.Spec quality, List<StellarisPass> out) {
      int frameSeq = StellarisManager.renderFrameSeq();

      // 同帧去重：由首个活跃 GammaBurstFx 一次性合批提交 Stage 4 SCENE 地表 3×3 轴吸附精密遥测
      if (GammaBurstFx.lastTeleSubmitFrame != frameSeq && StellarisShaders.gammaTelemetryReady()) {
         GammaBurstFx.lastTeleSubmitFrame = frameSeq;
         GammaBurstFx.FRAME_SCRATCH.clear();
         StellarisManager.collectActive(GammaBurstFx.class, GammaBurstFx.FRAME_SCRATCH);
         GammaBurstFx.FRAME_SCRATCH.sort((a, b) -> Boolean.compare(a.isCancelling(), b.isCancelling()));
         GammaBurstFx.lastActiveCount = GammaBurstFx.FRAME_SCRATCH.size();
         StellarisPass telePass = buildBatchedTelemetryPass(frame, GammaBurstFx.FRAME_SCRATCH);
         if (telePass != null) {
            out.add(telePass);
         }
      }
      GammaBurstFx.FRAME_SCRATCH.clear();
      GammaBurstFx.RIFT_SCRATCH.clear();
   }

   @Nullable
   private static CelestialNebulaDomePass.RiftDesc buildRiftDesc(GammaBurstFx fx, FxFrame frame) {
      float t = fx.age(frame.partialTick);
      float warn = fx.spec.warningTicks();
      float beamEnd = warn + fx.spec.beamTicks();
      float total = fx.spec.totalTicks();
      float cancel = fx.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F) {
         return null;
      }

      // 0~10t 骤然撕开满半径，贯地期维持炽烈满开，30~50t 缓缓缝合闭合
      float openProg;
      float fadeClosure = 0.0F;
      float alpha;
      if (t < warn) {
         openProg = GammaBurstFx.clamp01(t / Math.max(3.0F, warn * 0.78F));
         alpha = GammaBurstFx.smoothstep(0.0F, 0.12F, openProg) * cancel;
      } else if (t < beamEnd) {
         openProg = 1.0F;
         alpha = cancel;
      } else {
         fadeClosure = GammaBurstFx.clamp01((t - beamEnd) / Math.max(1.0F, total - beamEnd));
         openProg = Math.max(0.08F, 1.0F - GammaBurstFx.smoothstep(0.10F, 0.96F, fadeClosure) * 0.92F);
         alpha = (1.0F - GammaBurstFx.smoothstep(0.45F, 1.0F, fadeClosure)) * cancel;
      }
      if (alpha <= 0.002F) {
         return null;
      }

      float warnProg = GammaBurstFx.clamp01(t / Math.max(1.0F, warn));
      float surge = (t < warn)
         ? GammaBurstFx.smoothstep(0.60F, 1.0F, warnProg)
         : (t < beamEnd ? (0.85F - 0.25F * GammaBurstFx.clamp01((t - warn) / Math.max(1.0F, fx.spec.beamTicks()))) : (1.0F - fadeClosure) * 0.35F);

      Vec3 g = fx.spec.groundPos();
      // 确保哪怕玩家低空悬浮，天顶星海裂口也稳悬于合理天穹高度
      double riftY = Math.max(g.y + fx.layout.skyRiftRelY(), frame.camera.y + 34.0);
      Vec3 skyCenter = new Vec3(g.x, riftY, g.z);
      return new CelestialNebulaDomePass.RiftDesc(
         skyCenter,
         fx.layout.skyRiftRadius(),
         openProg,
         surge,
         alpha,
         fx.seed01,
         26.0F,
         118.0F,
         fadeClosure
      );
   }

   @Nullable
   private static StellarisPass buildBatchedTelemetryPass(FxFrame frame, List<GammaBurstFx> list) {
      Arrays.fill(GammaBurstFx.TELE_POS_RAD, 0.0F);
      Arrays.fill(GammaBurstFx.TELE_PHASE, 0.0F);
      Arrays.fill(GammaBurstFx.TELE_READOUT, 0.0F);
      Arrays.fill(GammaBurstFx.TELE_FACING, 0.0F);
      Arrays.fill(GammaBurstFx.TELE_BEAM, 0.0F);
      Arrays.fill(GammaBurstFx.TELE_CRATER, 0.0F);

      int count = 0;
      int activeBeams = 0;
      for (int i = 0; i < list.size() && count < GammaBurstFx.MAX_CONCURRENT; i++) {
         GammaBurstFx fx = list.get(i);
         float t = fx.age(frame.partialTick);
         float warn = fx.spec.warningTicks();
         float beamEnd = warn + fx.spec.beamTicks();
         float total = fx.spec.totalTicks();
         float cancel = fx.cancelAlpha(frame.partialTick);
         if (cancel <= 0.002F) {
            continue;
         }

         float warnProg = GammaBurstFx.clamp01(t / Math.max(1.0F, warn));
         float beamActive = (t >= warn && t < beamEnd) ? 1.0F : 0.0F;
         float afterFade = t >= beamEnd ? GammaBurstFx.clamp01((t - beamEnd) / Math.max(1.0F, total - beamEnd)) : 0.0F;
         // 维持总 Alpha 直至余韵末段，让非 Voronoi 黑体冷却熔裂纹完整走完冰青→电紫→暗绯红熄灭曲线
         float alpha = GammaBurstFx.smoothstep(0.0F, 0.10F, warnProg) * (1.0F - GammaBurstFx.smoothstep(0.84F, 1.0F, afterFade)) * cancel;
         if (alpha <= 0.002F) {
            continue;
         }

         // 实时倒计时（秒）与相对轨道炮输出功率（12.40 → 99.99）
         float remainTicks = Math.max(0.0F, warn - t);
         float countdownSec = remainTicks * 0.05F;
         float powerPct = (t < warn)
            ? (12.40F + 87.59F * (warnProg * warnProg))
            : (t < beamEnd ? 99.99F : Math.max(0.0F, 99.99F * (1.0F - afterFade * 1.15F)));

         // 命中前 3 tick（9~12t，或慢赏模式最后 25%）提前点亮 stWorldRelight 地表焦散预照亮环！
         float prelightStart = fx.spec.showcaseSlow() ? (warn * 0.72F) : Math.max(0.0F, warn - 3.5F);
         float prelight;
         if (t < warn) {
            prelight = GammaBurstFx.smoothstep(prelightStart, warn, t);
         } else if (t < beamEnd) {
            prelight = 1.25F;
         } else {
            prelight = (1.0F - afterFade) * 0.65F;
         }

         float critPulse = (t < warn)
            ? GammaBurstFx.smoothstep(prelightStart, warn, t)
            : (t < beamEnd ? 0.90F : 0.0F);

         Vec3 g = fx.spec.groundPos();
         Vector3f rel = frame.rel(g);
         double camDist = g.distanceTo(frame.camera);
         GammaBeamMeshBuilder.BeamState bs = GammaBeamMeshBuilder.evaluateState(
            fx.spec, fx.layout, fx.stepDownDepth, t, frame.time, fx.seed01, cancel, camDist
         );
         if (bs.active()) {
            activeBeams++;
         }

         // 计算从落点指向相机的水平单位前向向量，令七段数码管永远正面朝向玩家
         double dx = frame.camera.x - g.x;
         double dz = frame.camera.z - g.z;
         double len = Math.hypot(dx, dz);
         float fwdX = len > 1.0E-4 ? (float)(dx / len) : 0.0F;
         float fwdZ = len > 1.0E-4 ? (float)(dz / len) : 1.0F;

         int o = count * 4;
         GammaBurstFx.TELE_POS_RAD[o]     = rel.x;
         GammaBurstFx.TELE_POS_RAD[o + 1] = rel.y;
         GammaBurstFx.TELE_POS_RAD[o + 2] = rel.z;
         GammaBurstFx.TELE_POS_RAD[o + 3] = fx.spec.radius() * Math.max(0.55F, Math.min(1.65F, fx.spec.visualScale()));

         GammaBurstFx.TELE_PHASE[o]     = warnProg;
         GammaBurstFx.TELE_PHASE[o + 1] = beamActive;
         GammaBurstFx.TELE_PHASE[o + 2] = afterFade;
         GammaBurstFx.TELE_PHASE[o + 3] = alpha;

         GammaBurstFx.TELE_READOUT[o]     = countdownSec;
         GammaBurstFx.TELE_READOUT[o + 1] = powerPct;
         GammaBurstFx.TELE_READOUT[o + 2] = prelight;
         GammaBurstFx.TELE_READOUT[o + 3] = fx.seed01;

         GammaBurstFx.TELE_FACING[o]     = fwdX;
         GammaBurstFx.TELE_FACING[o + 1] = fwdZ;
         GammaBurstFx.TELE_FACING[o + 2] = critPulse;
         GammaBurstFx.TELE_FACING[o + 3] = Math.max(10.0F, fx.spec.radius() * 2.2F);

         GammaBurstFx.TELE_BEAM[o]     = bs.active() ? bs.beamEnv() : 0.0F;
         GammaBurstFx.TELE_BEAM[o + 1] = bs.active() ? bs.topRelY() : fx.layout.beamTopRelY();
         GammaBurstFx.TELE_BEAM[o + 2] = bs.active() ? bs.coreRadius() : 2.0F;
         GammaBurstFx.TELE_BEAM[o + 3] = bs.active() ? bs.dimStrength() : 0.0F;

         // Step 5.4：非 Voronoi 黑体冷却熔裂纹参数（与星渊炮坑开口同源对齐）
         float crackReveal = (t >= warn) ? GammaBurstFx.smoothstep(0.0F, 3.6F, t - warn) : 0.0F;
         float coolingProg = (t >= beamEnd) ? GammaBurstFx.clamp01((t - beamEnd) / Math.max(1.0F, total - beamEnd)) : 0.0F;
         float craterOpenScale = (t >= warn)
            ? GammaBurstFx.smoothstep(0.0F, 2.8F, t - warn) * (1.0F - GammaBurstFx.smoothstep(0.58F, 0.98F, coolingProg))
            : 0.0F;
         float mouthNorm = 0.56F * Math.max(0.65F, fx.layout.ceilingScale()) * craterOpenScale;
         float crackAlpha = (t >= warn - 0.1F)
            ? GammaBurstFx.smoothstep(-0.1F, 1.4F, t - warn) * (1.0F - GammaBurstFx.smoothstep(0.84F, 1.0F, coolingProg)) * cancel
            : 0.0F;
         GammaBurstFx.TELE_CRATER[o]     = crackReveal;
         GammaBurstFx.TELE_CRATER[o + 1] = coolingProg;
         GammaBurstFx.TELE_CRATER[o + 2] = mouthNorm;
         GammaBurstFx.TELE_CRATER[o + 3] = crackAlpha;
         count++;
      }

      GammaBurstFx.lastBatchedTeleCount = count;
      GammaBurstFx.lastActiveBeamCount = activeBeams;
      if (count <= 0) {
         return null;
      }

      final int finalCount = count;
      final float phase = StellarisPhaseState.bladePhase();
      final float[] posCopy = Arrays.copyOf(GammaBurstFx.TELE_POS_RAD, GammaBurstFx.TELE_POS_RAD.length);
      final float[] phaseCopy = Arrays.copyOf(GammaBurstFx.TELE_PHASE, GammaBurstFx.TELE_PHASE.length);
      final float[] readCopy = Arrays.copyOf(GammaBurstFx.TELE_READOUT, GammaBurstFx.TELE_READOUT.length);
      final float[] faceCopy = Arrays.copyOf(GammaBurstFx.TELE_FACING, GammaBurstFx.TELE_FACING.length);
      final float[] beamCopy = Arrays.copyOf(GammaBurstFx.TELE_BEAM, GammaBurstFx.TELE_BEAM.length);
      final float[] craterCopy = Arrays.copyOf(GammaBurstFx.TELE_CRATER, GammaBurstFx.TELE_CRATER.length);

      return StellarisPass.scene(
         () -> StellarisShaders.gammaTelemetry,
         shader -> shader.safeGetUniform("TeleMeta").set((float)finalCount, phase, 0.0F, 0.0F),
         programId -> {
            StellarisPipeline.uploadVec4Array(programId, "StrikePosRad", posCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikePhase", phaseCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikeReadout", readCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikeFacing", faceCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikeBeam", beamCopy);
            StellarisPipeline.uploadVec4Array(programId, "StrikeCrater", craterCopy);
         }
      );
   }


   static void contributeOptics(GammaBurstFx fx, FxFrame frame, StellarisOpticsState optics) {
      float t = fx.age(frame.partialTick);
      float warn = fx.spec.warningTicks();
      float beamEnd = warn + fx.spec.beamTicks();
      float cancel = fx.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F) {
         return;
      }

      float warnProg = GammaBurstFx.clamp01(t / Math.max(1.0F, warn));
      float dropStart = fx.spec.showcaseSlow() ? (warn * 0.72F) : Math.max(2.0F, warn - 3.4F);
      Vec3 g = fx.spec.groundPos();
      double dist = g.distanceTo(frame.camera);
      float distAtten = GammaBurstFx.clamp01(1.0F - (float)(dist / 104.0));
      GammaBeamMeshBuilder.BeamState bs = GammaBeamMeshBuilder.evaluateState(
         fx.spec, fx.layout, fx.stepDownDepth, t, frame.time, fx.seed01, cancel, dist
      );

      // 1. 预警尾声先导离弦 → 阵列炮口微星芒与体积光
      if (t >= dropStart && t < warn) {
         float surge = GammaBurstFx.smoothstep(dropStart, warn, t);
         Vec3 muzzle = new Vec3(g.x, g.y + fx.layout.arrayRelY()[fx.layout.arrayLayerCount() - 1], g.z);
         optics.addGodRaySource(frame, muzzle, 0.72F * surge * cancel, 0.962F, GammaBurstFx.COL_CYAN);
         optics.addAnamorphicStreak(0.68F * surge * cancel, 2.15F, GammaBurstFx.COL_CYAN);
      }

      // 2. Step 5.2 + 5.4 贯地终幕光学：GAMMA_IMPACT 冲击帧（D3 合规）+ 10-tap 落点锚定径向模糊 + Hold-Frame + 超宽星芒 + 双点耶稣光 + 自动曝光
      float sinceIgn = t - warn;
      Vec3 impactOrigin = new Vec3(g.x, g.y + 1.6, g.z);
      if (sinceIgn >= 0.0F && sinceIgn < 7.2F && distAtten > 0.01F) {
         Vector3f relImp = frame.rel(impactOrigin);
         float relLen = Math.max(1.0E-4F, relImp.length());
         Vector4f viewImp = frame.view.transform(new Vector4f(relImp.x, relImp.y, relImp.z, 1.0F));
         float viewCos = -viewImp.z / relLen;
         float viewFront = GammaBurstFx.smoothstep(-0.15F, 0.35F, viewCos);
         float screenScale = (float)Math.max(0.0, Math.min(1.0, Minecraft.getInstance().options.screenEffectScale().get()));

         // 2a. GAMMA_IMPACT 2~4 帧冲击帧（0.28s，52 格内且非纯背向时触发，严守 D3 SAFE/FULL 分档）
         float impactDistAtten = GammaBurstFx.clamp01(1.0F - (float)(dist / 52.0));
         if (sinceIgn < 5.6F && impactDistAtten > 0.02F && viewFront > 0.05F) {
            float impactEnv = (1.0F - GammaBurstFx.smoothstep(3.8F, 5.6F, sinceIgn)) * impactDistAtten * viewFront * cancel;
            optics.requestImpactFrame(ImpactFrameSequencer.Preset.GAMMA_IMPACT, sinceIgn * 0.05F, 0.95F * impactEnv);
         }

         // 2b. 锚定落点投影的 10-tap 径向缩放模糊 + 非对称色差脉冲 + FOV 冲压回弹（全部尊重 screenEffectScale）
         if (sinceIgn < 6.0F && screenScale > 0.01F) {
            float zDecay = 1.0F - GammaBurstFx.clamp01(sinceIgn / 6.0F);
            float zCurve = zDecay * zDecay;
            optics.addZoomBlur(frame, impactOrigin, 0.74F * zCurve * distAtten * screenScale * cancel);
            optics.addAberration(0.85F * zCurve * distAtten * screenScale * cancel);
         }
         if (sinceIgn < 1.5F) {
            float punch = (float)Math.sin(GammaBurstFx.clamp01(sinceIgn / 1.5F) * Math.PI);
            optics.addFovKick(-0.058F * punch * distAtten * cancel);
         } else {
            float recoil = (1.0F - GammaBurstFx.clamp01((sinceIgn - 1.5F) / 5.7F));
            optics.addFovKick(0.036F * recoil * recoil * distAtten * cancel);
         }

         // 2c. 极短冷青白爆闪 + 主柱满展瞬间（0.85t）轻度 Hold-Frame 视网膜残像（受 flashBlindnessEnabled 约束）
         if (sinceIgn < 3.2F && viewFront > 0.05F) {
            float fDecay = 1.0F - GammaBurstFx.clamp01(sinceIgn / 3.2F);
            optics.addFlash(GammaBurstFx.COL_WHITE, 0.36F * fDecay * fDecay * distAtten * viewFront * cancel);
         }
         if (!fx.holdFrameTriggered && sinceIgn >= 0.85F && sinceIgn < 2.5F) {
            fx.holdFrameTriggered = true;
            if (impactDistAtten > 0.05F && viewFront > 0.25F) {
               optics.triggerHoldFrame(0.28F * impactDistAtten * viewFront * cancel, 0.60F, GammaBurstFx.COL_CYAN, "GAMMA_IMPACT");
            }
         }
      }

      if (bs.active() && bs.beamEnv() > 0.01F) {
         float env = bs.beamEnv();
         float ign = bs.ignFlash();
         Vec3 muzzleOrigin = new Vec3(g.x, g.y + fx.layout.arrayRelY()[fx.layout.arrayLayerCount() - 1], g.z);
         optics.addGodRaySource(frame, impactOrigin, (1.20F + 0.62F * ign) * env, 0.968F, GammaBurstFx.COL_CYAN);
         optics.addGodRaySource(frame, muzzleOrigin, (0.85F + 0.38F * ign) * env, 0.964F, GammaBurstFx.COL_VIOLET);
         optics.addAnamorphicStreak((1.02F + 0.68F * ign) * env, 2.25F - 0.38F * ign, GammaBurstFx.COL_CYAN);
         optics.enableAutoExposure(0.38F * env * distAtten, 0.52F, 0.52F, 0.50F);
      }

      // 3. 预警临爆微压暗（贯地期空间压暗已由 Stage 4 st_gamma_telemetry 精细执行并保护天顶裂口，此处仅留轻柔边缘暗角）
      if (distAtten > 0.01F) {
         if (t < warn) {
            float dim = 0.14F * GammaBurstFx.smoothstep(0.45F, 1.0F, warnProg);
            optics.addWorldDimming(dim * distAtten * cancel);
         } else if (bs.active()) {
            optics.addVignette(0x040A1C, 0.24F * bs.beamEnv() * distAtten);
         }
      }
   }

   static float shake(GammaBurstFx fx, FxFrame frame) {
      float t = fx.age(frame.partialTick);
      float warn = fx.spec.warningTicks();
      float beamDur = Math.max(1.0F, fx.spec.beamTicks());
      float beamEnd = warn + beamDur;
      if (t >= warn && t < beamEnd) {
         float sinceIgn = t - warn;
         float dist = (float)fx.spec.groundPos().distanceTo(frame.camera);
         // 12 格内保持满额近身震感，12~64 格平滑衰减
         float distAtten = 1.0F - GammaBurstFx.smoothstep(12.0F, 64.0F, dist);
         if (distAtten <= 1.0E-3F) {
            return 0.0F;
         }
         // 1. 贯地首拍重击（0~5.5t）：快速压出“砸穿地面”的顿挫震感
         float impactEnv = 1.0F - GammaBurstFx.clamp01(sinceIgn / 5.5F);
         float impactBoost = 0.42F * impactEnv * impactEnv;
         // 2. 贯地持续期低频轰鸣 + 3 tick 脉冲节拍（呼应每 3 tick 一次的伤害脉冲，尾声 4t 平滑收束）
         float pulseFrac = (sinceIgn % 3.0F) / 3.0F;
         float pulseBump = (1.0F - pulseFrac) * (1.0F - pulseFrac);
         float tailFade = 1.0F - GammaBurstFx.smoothstep(Math.max(4.0F, beamDur - 4.0F), beamDur, sinceIgn);
         float sustain = (0.36F + 0.11F * pulseBump) * tailFade;
         float total = Math.min(0.84F, sustain + impactBoost);
         return total * distAtten * fx.cancelAlpha(frame.partialTick);
      }
      return 0.0F;
   }

}
