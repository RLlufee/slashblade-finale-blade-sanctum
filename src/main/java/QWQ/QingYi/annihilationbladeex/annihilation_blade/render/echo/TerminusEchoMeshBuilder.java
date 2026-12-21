package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.echo;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.logic.TerminusEchoPattern;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.causality.TerminusCausalityRiftRegistry;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 湮灭之刃 SE 4「归墟回响·因果反噬」电影级 3D 几何构建与合批渲染器。
 * <p>
 * <ul>
 *   <li>{@code mirrorVbo}：三层纵深神构偏折镜（后景暗曜盾底 / 中层薄膜干涉主镜 / 前景悬浮星仪环 + 6 枚弹性菱晶护翼 + 12 碎镜片）；</li>
 *   <li>{@code chainVbo}：立体四棱因果主锁链 + 4 座空间折跃星环 + 跨 SE 裂痕因果光网 + 三层立体测绘锁印与四向定位光针；</li>
 *   <li>{@code slashVbo}：玩家虚影 3D 棱晶太刀与蓄刃十字星芒 + 动态扫掠 head/tail 巨型交叉曲面暗芯刀弧 + 爆心十字星芒 + 刀弧空气错位 Warp。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusEchoMeshBuilder {
   @Nullable private ByteBufferBuilder mirrorMem;
   @Nullable private ByteBufferBuilder chainMem;
   @Nullable private ByteBufferBuilder slashMem;
   @Nullable private BufferBuilder mirrorBuilder;
   @Nullable private BufferBuilder chainBuilder;
   @Nullable private BufferBuilder slashBuilder;

   @Nullable private VertexBuffer mirrorVbo;
   @Nullable private VertexBuffer chainVbo;
   @Nullable private VertexBuffer slashVbo;

   private int mirrorVerts;
   private int chainVerts;
   private int slashVerts;
   private boolean building;
   private boolean uploaded;

   public void beginFrame() {
      this.discardBuffers();
      if (this.mirrorMem == null) this.mirrorMem = new ByteBufferBuilder(98304);
      if (this.chainMem == null) this.chainMem = new ByteBufferBuilder(98304);
      if (this.slashMem == null) this.slashMem = new ByteBufferBuilder(98304);
      this.mirrorBuilder = new BufferBuilder(this.mirrorMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.chainBuilder = new BufferBuilder(this.chainMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.slashBuilder = new BufferBuilder(this.slashMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.mirrorVerts = 0;
      this.chainVerts = 0;
      this.slashVerts = 0;
      this.building = true;
      this.uploaded = false;
   }

   /** 构建三层纵深神构六芒偏折镜、6 枚弹性菱晶护翼、前/后反旋星仪刻度环与 12 碎镜片。 */
   public void emitMirror(
      FxFrame frame,
      TerminusEchoNode node,
      float ageF,
      float phase,
      float blueprintMix,
      float masterAlpha
   ) {
      if (!this.building || !node.hasMirror || masterAlpha <= 0.004F) {
         return;
      }
      float open01 = Mth.clamp(ageF / 2.0F, 0.0F, 1.0F);
      float openEase = 1.0F - (1.0F - open01) * (1.0F - open01) * (1.0F - open01);
      float shatterT = node.deflectOnly
         ? Mth.clamp((ageF - 6.0F) / 10.0F, 0.0F, 1.0F)
         : Mth.clamp((ageF - TerminusEchoPattern.SHATTER_START_TICK) / 14.0F, 0.0F, 1.0F);
      float mirrorAlpha = masterAlpha * (1.0F - Mth.clamp(shatterT * 1.45F, 0.0F, 1.0F));
      float ripplePulse = node.projectileIntercepted
         ? (float)Math.exp(-Math.max(0.0F, ageF - 0.4F) * 0.24F)
         : (float)Math.exp(-ageF * 0.30F) * 0.65F;

      double cx = node.mirrorCenter.x - frame.camera.x;
      double cy = node.mirrorCenter.y - frame.camera.y;
      double cz = node.mirrorCenter.z - frame.camera.z;

      float radius = (1.12F * node.scale) * (0.28F + 0.72F * openEase) * (1.0F + 0.14F * shatterT);
      float spin = ageF * 0.042F;
      Vec3 rAxis = rotateInPlane(node.mirrorRight, node.mirrorUp, spin);
      Vec3 uAxis = rotateInPlane(node.mirrorRight, node.mirrorUp, spin + (float)(Math.PI * 0.5));
      Vec3 rBack = rotateInPlane(node.mirrorRight, node.mirrorUp, -spin * 1.35F);
      Vec3 uBack = rotateInPlane(node.mirrorRight, node.mirrorUp, -spin * 1.35F + (float)(Math.PI * 0.5));
      int seedByte = (int)(Math.abs(node.seed) & 255L);

      if (mirrorAlpha > 0.01F) {
         // 稍微内收 2.5% 令黑曜斜接棱框实体咬合主镜玻璃倒角边缘（0.00px 漏缝！）
         float frameR = ((radius / 1.18F) / 0.8660254F) * 0.975F;
         float frameW = 0.068F * node.scale;
         float wingKick = ripplePulse * 0.12F * node.scale;

         // 1. 镜后 -0.14m 悬浮 2 段镰刃收尖黑曜断缺星弧（先绘后景，避免半透明遮挡）
         Vec3 backOff = node.mirrorNormal.scale(-0.14 * node.scale);
         float arcR = (frameR + frameW) * 1.10F;
         this.emitCrescentBladeArc(
            this.mirrorBuilder, cx + backOff.x, cy + backOff.y, cz + backOff.z,
            rBack, uBack, node.mirrorNormal,
            arcR, 0.072F * node.scale, 0.25, 2.35, 16,
            2, seedByte, phase, ripplePulse, blueprintMix, mirrorAlpha * 0.90F, 0.95F
         );
         this.emitCrescentBladeArc(
            this.mirrorBuilder, cx + backOff.x, cy + backOff.y, cz + backOff.z,
            rBack, uBack, node.mirrorNormal,
            arcR * 0.93F, 0.056F * node.scale, 3.45, 5.15, 12,
            2, (seedByte + 97) & 255, phase, ripplePulse, blueprintMix, mirrorAlpha * 0.85F, 0.85F
         );
         this.mirrorVerts += (16 + 12) * 6;

         // 2. 中层薄膜干涉冷虹六芒主镜（Part 0，真实六边形外接半径 = radius / (1.18 * 0.8660254)，顶点在 30°+i*60°）
         this.emitBillboardHexQuad(
            this.mirrorBuilder, cx, cy, cz, rAxis, uAxis, node.mirrorNormal,
            radius, 0, seedByte, phase, ripplePulse, blueprintMix, mirrorAlpha, 1.15F, 0.90F
         );
         this.mirrorVerts += 6;

         // 3. 100% 密闭斜接（Mitered）黑曜深蓝钢棱框（径向外扩零角缝，UV.y=0 内晶缝 -> UV.y=1 外锋脊！）
         float outerScale = (frameR + frameW) / Math.max(frameR, 0.01F);
         float backScale = (frameR + frameW * 0.45F) / Math.max(frameR, 0.01F);
         Vec3 backShift = node.mirrorNormal.scale(-frameW * 0.70F);
         for (int i = 0; i < 6; i++) {
            double a0 = Math.PI / 6.0 + i * Math.PI / 3.0;
            double a1 = Math.PI / 6.0 + (i + 1) * Math.PI / 3.0;
            Vec3 p0 = rAxis.scale(Math.cos(a0) * frameR).add(uAxis.scale(Math.sin(a0) * frameR));
            Vec3 p1 = rAxis.scale(Math.cos(a1) * frameR).add(uAxis.scale(Math.sin(a1) * frameR));
            Vec3 q0 = p0.scale(outerScale);
            Vec3 q1 = p1.scale(outerScale);
            Vec3 b0 = p0.scale(backScale).add(backShift);
            Vec3 b1 = p1.scale(backScale).add(backShift);
            Vec3 outDir = p0.add(p1).normalize();
            this.emitMiteredHexFrameBar(
               this.mirrorBuilder,
               cx + p0.x, cy + p0.y, cz + p0.z, cx + p1.x, cy + p1.y, cz + p1.z,
               cx + q0.x, cy + q0.y, cz + q0.z, cx + q1.x, cy + q1.y, cz + q1.z,
               cx + b0.x, cy + b0.y, cz + b0.z, cx + b1.x, cy + b1.y, cz + b1.z,
               node.mirrorNormal, outDir,
               1, seedByte, phase, ripplePulse, blueprintMix, mirrorAlpha * 0.98F, 0.88F
            );
            this.mirrorVerts += 12;

            // 仅在 3 处非对称顶角紧贴斜接棱框布置修长黑曜厚晶护翼
            if (i == 0 || i == 2 || i == 4) {
               Vec3 anchorDir = rAxis.scale(Math.cos(a0)).add(uAxis.scale(Math.sin(a0))).normalize();
               Vec3 tangDir = rotateInPlane(rAxis, uAxis, (float)(a0 + Math.PI * 0.5));
               Vec3 anchorPos = anchorDir.scale(frameR + frameW * 0.75F + wingKick).add(node.mirrorNormal.scale(0.02 * node.scale));
               this.emitCrystalSpike(
                  this.mirrorBuilder,
                  cx + anchorPos.x, cy + anchorPos.y, cz + anchorPos.z,
                  anchorDir.scale(0.21F * node.scale).add(tangDir.scale(0.085F * node.scale)),
                  tangDir.scale(0.044F * node.scale),
                  node.mirrorNormal.scale(0.032F * node.scale),
                  1, (seedByte + i * 23) & 255, phase, ripplePulse, blueprintMix, mirrorAlpha * 0.96F, 0.90F
               );
               this.mirrorVerts += 12;
            }
         }
      }

      // 镜碎阶段：12 枚真 3D 翻转黑曜碎镜片飞散
      if (shatterT > 0.01F) {
         float shardAlpha = masterAlpha * (1.0F - Mth.clamp((shatterT - 0.50F) / 0.50F, 0.0F, 1.0F));
         if (shardAlpha > 0.01F) {
            float flight = shatterT * 19.0F;
            for (int i = 0; i < TerminusEchoNode.MIRROR_SHARD_COUNT; i++) {
               Vec3 worldP = node.resolveShardWorldPos(i, radius, shatterT);
               float rot = node.shardSpin[i] * flight;
               Vec3 sr = rotateInPlane(node.mirrorRight, node.mirrorNormal, rot);
               Vec3 su = rotateInPlane(node.mirrorUp, node.mirrorRight, rot * 0.82F);
               float sz = node.shardSize[i];
               this.emitCrystalSpike(
                  this.mirrorBuilder,
                  worldP.x - frame.camera.x, worldP.y - frame.camera.y, worldP.z - frame.camera.z,
                  sr.scale(sz), su.scale(sz * 0.48F), node.mirrorNormal.scale(sz * 0.28F),
                  1, (seedByte + i * 19) & 255, phase, ripplePulse * 0.35F, blueprintMix, shardAlpha, 0.95F
               );
               this.mirrorVerts += 12;
            }
         }
      }
   }

   /** 构建因果主锁链、4 座空间折跃星环、跨 SE 因果光网与目标脚下三层立体测绘锁印。 */
   public void emitChainsAndSeal(
      FxFrame frame,
      TerminusEchoNode node,
      float ageF,
      float phase,
      float blueprintMix,
      float masterAlpha
   ) {
      if (!this.building || node.deflectOnly || masterAlpha <= 0.004F) {
         return;
      }
      float traceProg = TerminusEchoPattern.traceProgress(ageF);
      float retract = TerminusEchoPattern.traceRetract(ageF);
      if (traceProg <= 0.005F || retract >= 0.995F) {
         return;
      }

      int seedByte = (int)(Math.abs(node.seed) & 255L);
      float chainAlpha = masterAlpha * (1.0F - retract);
      boolean hasLinkage = !node.linkedRifts.isEmpty();
      float linkageFlag = hasLinkage ? 1.0F : 0.0F;

      // 1. 相机朝向无缝斜接锯齿黑曜空间裂丝主轨 + 1 条不对称折角分叉微裂丝（0 十字穿插 Z-fighting，0 塑料管！）
      Vec3 p0 = node.mirrorCenter;
      Vec3 p2 = node.targetCenter;
      Vec3 p1 = TerminusEchoPattern.arcControlPoint(p0, p2, node.seed);
      this.emitBezierChain(
         frame, p0, p1, p2, retract, traceProg, 30, 0.044F * node.scale,
         3, seedByte, phase, linkageFlag, blueprintMix, chainAlpha, 1.18F
      );
      if (traceProg > 0.24F && retract < 0.70F) {
         float bStart = Math.max(retract, 0.14F);
         float bEnd = Math.min(traceProg, 0.78F);
         if (bEnd > bStart + 0.06F) {
            Vec3 bp0 = TerminusEchoPattern.bezierPoint(p0, p1, p2, bStart);
            Vec3 bp2 = TerminusEchoPattern.bezierPoint(p0, p1, p2, bEnd);
            Vec3 bMid = TerminusEchoPattern.bezierPoint(p0, p1, p2, (bStart + bEnd) * 0.5F);
            Vec3 bTang = TerminusEchoPattern.bezierTangent(p0, p1, p2, (bStart + bEnd) * 0.5F);
            Vec3[] bBasis = TerminusEchoNode.buildPlaneBasis(bTang);
            float sgn = ((node.seed & 1L) == 0L) ? 1.0F : -1.0F;
            Vec3 bp1 = bMid.add(bBasis[0].scale(0.32 * sgn * node.scale)).add(bBasis[1].scale(0.18 * node.scale));
            this.emitBezierChain(
               frame, bp0, bp1, bp2, 0.0F, 1.0F, 16, 0.024F * node.scale,
               3, (seedByte + 113) & 255, phase, linkageFlag, blueprintMix, chainAlpha * 0.88F, 1.02F
            );
         }
      }

      // 2. 3 座斜倾透视收束的「镰刃收尖黑曜星轨断片」+ 定向黑曜双翼锁标 + 针尖十字锁星（彻底淘汰呼啦圈与扁括号！）
      float[] ringTs = {0.20F, 0.52F, 0.78F};
      float[] ringBaseR = {0.34F, 0.25F, 0.17F};
      float[] ringThick = {0.074F, 0.060F, 0.048F};
      for (int r = 0; r < ringTs.length; r++) {
         float ringT = ringTs[r];
         if (traceProg < ringT - 0.04F || retract > ringT) {
            continue;
         }
         float passP = Mth.clamp((traceProg - ringT) * 4.5F, 0.0F, 1.0F);
         float ringAlpha = chainAlpha * Mth.clamp((traceProg - (ringT - 0.04F)) * 12.0F, 0.0F, 1.0F);
         Vec3 rp = TerminusEchoPattern.bezierPoint(p0, p1, p2, ringT);
         Vec3 tang = TerminusEchoPattern.bezierTangent(p0, p1, p2, ringT);
         Vec3[] rawBasis = TerminusEchoNode.buildPlaneBasis(tang);
         // 34° 斜倾切角，赋予刀光穿梭般的纵深透视漏斗感，绝不死板垂直套圈！
         float cantSgn = ((r & 1) == 0) ? 1.0F : -1.0F;
         Vec3 tiltedNorm = tang.add(rawBasis[0].scale(0.56 * cantSgn)).add(rawBasis[1].scale(0.28)).normalize();
         Vec3[] basis = TerminusEchoNode.buildPlaneBasis(tiltedNorm);
         float rRad = (ringBaseR[r] + 0.05F * passP) * node.scale;
         float rot = ageF * (0.11F * cantSgn) + r * 1.65F;
         Vec3 rx = rotateInPlane(basis[0], basis[1], rot);
         Vec3 ry = rotateInPlane(basis[0], basis[1], rot + (float)(Math.PI * 0.5));
         double rpx = rp.x - frame.camera.x, rpy = rp.y - frame.camera.y, rpz = rp.z - frame.camera.z;
         // 实心黑曜镰刃主弧（168°，中脊厚黑曜钢体 -> 两端针尖收锋）+ 对侧短镰针（74°）
         this.emitCrescentBladeArc(
            this.chainBuilder, rpx, rpy, rpz,
            rx, ry, tiltedNorm, rRad, ringThick[r] * node.scale, 0.0, 2.94, 16,
            4, (seedByte + r * 31) & 255, phase, linkageFlag, blueprintMix, ringAlpha, 1.15F
         );
         this.emitCrescentBladeArc(
            this.chainBuilder, rpx, rpy, rpz,
            rx, ry, tiltedNorm, rRad * 0.86F, ringThick[r] * 0.64F * node.scale, 3.82, 5.12, 10,
            4, (seedByte + r * 31 + 73) & 255, phase, linkageFlag, blueprintMix, ringAlpha * 0.86F, 1.00F
         );
         this.chainVerts += (16 + 10) * 6;

         // 节点处一对指向目标的黑曜定向棱晶导翼（Part 1）+ 极小针尖十字锁星（Part 7）
         for (int f = -1; f <= 1; f += 2) {
            Vec3 finDir = tang.scale(0.16F * node.scale).add(rawBasis[0].scale(f * 0.045F * node.scale));
            Vec3 finOff = rawBasis[0].scale(f * 0.055F * node.scale).subtract(tang.scale(0.05F * node.scale));
            this.emitCrystalSpike(
               this.mirrorBuilder, rpx + finOff.x, rpy + finOff.y, rpz + finOff.z,
               finDir, rawBasis[1].scale(0.022F * node.scale), rawBasis[0].scale(f * 0.018F * node.scale),
               1, (seedByte + r * 43 + f * 7) & 255, phase, 0.55F, blueprintMix, ringAlpha * 0.94F, 0.95F
            );
            this.mirrorVerts += 12;
         }
         this.emitCrossStar(
            frame, rp, (0.17F - r * 0.025F) * node.scale,
            (seedByte + r * 59) & 255, phase, linkageFlag, blueprintMix, ringAlpha * 0.92F, 1.15F
         );
      }

      // 3. 跨 SE 联动（归墟回响 × 因果坍缩）：贯穿周边活跃时空裂痕的极细因果光网裂丝
      if (hasLinkage) {
         for (int i = 0; i < node.linkedRifts.size(); i++) {
            TerminusCausalityRiftRegistry.ActiveRiftSnapshot rift = node.linkedRifts.get(i);
            Vec3 rCenter = rift.center();
            Vec3 midCtrl = p2.lerp(rCenter, 0.5).add(0.0, 0.65, 0.0);
            this.emitBezierChain(
               frame, rCenter, midCtrl, p2, retract, traceProg, 18, 0.022F * node.scale,
               3, (seedByte + i * 37) & 255, phase, 1.0F, blueprintMix, chainAlpha * 0.96F, 1.25F
            );
         }
      }

      // 4. 目标脚下极暗黑曜镰刃测绘断弧 + 4 枚向心黑曜棱晶卡标（彻底淘汰塑料选中双白圈！）
      if (ageF >= TerminusEchoPattern.LOCK_TICK - 0.5F && ageF <= TerminusEchoPattern.SHATTER_START_TICK + 6.0F) {
         float lockIn = Mth.clamp((ageF - (TerminusEchoPattern.LOCK_TICK - 0.5F)) / 2.0F, 0.0F, 1.0F);
         float lockOut = Mth.clamp((ageF - TerminusEchoPattern.SHATTER_START_TICK) / 6.0F, 0.0F, 1.0F);
         float sealAlpha = masterAlpha * lockIn * (1.0F - lockOut);
         if (sealAlpha > 0.01F) {
            double fx = node.targetCenter.x - frame.camera.x;
            double fy = (node.targetCenter.y - node.targetHeight * 0.48) - frame.camera.y;
            double fz = node.targetCenter.z - frame.camera.z;
            float sealR = Math.max(0.95F, node.targetWidth * 1.08F) * (0.76F + 0.24F * lockIn);
            Vec3 rx1 = rotateInPlane(new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 0.0, 1.0), ageF * 0.06F);
            Vec3 rz1 = rotateInPlane(new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 0.0, 1.0), ageF * 0.06F + (float)(Math.PI * 0.5));
            Vec3 rx2 = rotateInPlane(new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 0.0, 1.0), -ageF * 0.045F);
            Vec3 rz2 = rotateInPlane(new Vec3(1.0, 0.0, 0.0), new Vec3(0.0, 0.0, 1.0), -ageF * 0.045F + (float)(Math.PI * 0.5));

            // 外圈 3 段实心黑曜镰刃断弧 + 内圈 2 段暗弧（实心厚黑曜镰身在草地上切出凌厉剪影！）
            for (int seg = 0; seg < 3; seg++) {
               double s0 = seg * (Math.PI * 2.0 / 3.0) + 0.15;
               this.emitCrescentBladeArc(
                  this.chainBuilder, fx, fy + 0.03, fz, rx1, rz1, new Vec3(0.0, 1.0, 0.0),
                  sealR, 0.095F, s0, s0 + 1.38, 12,
                  4, (seedByte + seg * 29) & 255, phase, linkageFlag, blueprintMix, sealAlpha * 0.96F, 1.05F
               );
               this.chainVerts += 12 * 6;
            }
            for (int seg = 0; seg < 2; seg++) {
               double s0 = seg * Math.PI + 0.42;
               this.emitCrescentBladeArc(
                  this.chainBuilder, fx, fy + 0.08, fz, rx2, rz2, new Vec3(0.0, 1.0, 0.0),
                  sealR * 0.64F, 0.068F, s0, s0 + 1.95, 12,
                  4, (seedByte + seg * 53 + 11) & 255, phase, linkageFlag, blueprintMix, sealAlpha * 0.88F, 0.90F
               );
               this.chainVerts += 12 * 6;
            }

            // 4 枚贴地向心黑曜棱晶卡标（替代粗糙垂直白杆！）
            for (int k = 0; k < 4; k++) {
               double ang = k * Math.PI * 0.5 + ageF * 0.06;
               Vec3 outDir = new Vec3(Math.cos(ang), 0.0, Math.sin(ang));
               Vec3 sideDir = new Vec3(-outDir.z, 0.0, outDir.x);
               double px = fx + outDir.x * (sealR * 1.12);
               double py = fy + 0.06;
               double pz = fz + outDir.z * (sealR * 1.12);
               this.emitCrystalSpike(
                  this.mirrorBuilder, px, py, pz,
                  outDir.scale(-0.20F * node.scale).add(0.0, 0.05 * node.scale, 0.0),
                  sideDir.scale(0.038F * node.scale),
                  new Vec3(0.0, 0.034 * node.scale, 0.0),
                  1, (seedByte + k * 41) & 255, phase, 0.45F, blueprintMix, sealAlpha * 0.94F, 0.95F
               );
               this.mirrorVerts += 12;
            }
         }
      }
   }

   /** 构建蓄刃期 3D 棱晶太刀与十字星芒、动态扫掠巨型交叉曲面刀弧与爆心十字星芒。 */
   public void emitBladeAndCounterSlash(
      FxFrame frame,
      TerminusEchoNode node,
      float ageF,
      float phase,
      float blueprintMix,
      float masterAlpha
   ) {
      if (!this.building || node.deflectOnly || masterAlpha <= 0.004F) {
         return;
      }
      int seedByte = (int)(Math.abs(node.seed) & 255L);
      float linkage = node.linkedRifts.isEmpty() ? 0.0F : 1.0F;

      // 1. 蓄刃期（t = 6 .. 14.5t）：玩家冷靛虚影手持 3D 棱晶太刀 + 刀尖十字收束星芒
      if (ageF >= TerminusEchoPattern.GHOST_APPEAR_TICK && (!node.executed || ageF < node.executeAge + 1.5F)) {
         float bladeIn = Mth.clamp((ageF - TerminusEchoPattern.GHOST_APPEAR_TICK) / 2.2F, 0.0F, 1.0F);
         float bladeA = masterAlpha * bladeIn;
         Vec3 chest = node.ghostStartFeet.add(0.0, node.ghostHeight * 0.56, 0.0);
         Vec3 toTarget = TerminusEchoPattern.safeNormalize(node.targetCenter.subtract(chest), node.slashDir);
         Vec3 side = TerminusEchoNode.buildPlaneBasis(toTarget)[0];
         Vec3 hilt = chest.add(side.scale(0.32)).add(0.0, -0.06, 0.0);
         Vec3 tip = hilt.add(toTarget.scale(1.65 * node.scale)).add(0.0, 0.42 * node.scale, 0.0);
         this.emitSlashBeam(
            frame, hilt, tip, new Vec3(0.0, 1.0, 0.0), 0.042F * node.scale,
            6, seedByte, phase, linkage, blueprintMix, bladeA * 0.95F, 1.20F, 1.0F
         );

         // t = 10.5 .. 14.5t：刀尖收束十字蓄刃冷白星芒
         if (ageF >= TerminusEchoPattern.EXECUTE_TICK - 3.5F) {
            float charge = Mth.clamp((ageF - (TerminusEchoPattern.EXECUTE_TICK - 3.5F)) / 3.5F, 0.0F, 1.0F);
            float starSz = (0.42F + 0.68F * charge) * node.scale;
            this.emitCrossStar(frame, tip, starSz, seedByte, phase, linkage, blueprintMix, charge * masterAlpha, 1.35F);
         }
      }

      if (!node.executed) {
         return;
      }
      float dt = ageF - node.executeAge;
      if (dt < 0.0F || dt > 14.5F) {
         return;
      }

      // 2. 动态扫掠巨型交叉 3D 曲面刀弧（Part 5，带 head -> tail 挥砍动势 + Warp）
      float head1 = 1.0F - (float)Math.pow(1.0F - Mth.clamp(dt / 2.0F, 0.0F, 1.0F), 3.0);
      float tail1 = (float)Math.pow(Mth.clamp((dt - 3.0F) / 10.5F, 0.0F, 1.0F), 2.5) * 0.94F;
      float arcA1 = masterAlpha * (1.0F - Mth.clamp((dt - 5.5F) / 8.5F, 0.0F, 1.0F));
      if (arcA1 > 0.005F && head1 > tail1 + 0.01F) {
         float r1 = Math.max(2.2F, node.slashLength * 0.72F) * (0.78F + 0.28F * head1);
         this.emitCurvedSlashArc(
            frame, node.execCenter, node.slashDir, node.slashNormal,
            r1, 0.78F * node.scale, head1, tail1,
            5, seedByte, phase, linkage, blueprintMix, arcA1, 1.35F
         );
      }

      // 延迟 1.1t 交叉副斩弧
      float dt2 = dt - 1.1F;
      if (dt2 >= 0.0F && dt2 < 12.5F) {
         float head2 = 1.0F - (float)Math.pow(1.0F - Mth.clamp(dt2 / 2.0F, 0.0F, 1.0F), 3.0);
         float tail2 = (float)Math.pow(Mth.clamp((dt2 - 2.6F) / 9.5F, 0.0F, 1.0F), 2.5) * 0.94F;
         float arcA2 = masterAlpha * (1.0F - Mth.clamp((dt2 - 4.8F) / 7.5F, 0.0F, 1.0F)) * 0.90F;
         if (arcA2 > 0.005F && head2 > tail2 + 0.01F) {
            float r2 = Math.max(1.9F, node.slashLength * 0.62F) * (0.76F + 0.26F * head2);
            this.emitCurvedSlashArc(
               frame, node.execCenter, node.slashAltDir, node.slashNormal,
               r2, 0.56F * node.scale, head2, tail2,
               5, (seedByte + 41) & 255, phase, linkage, blueprintMix, arcA2, 1.20F
            );
         }
      }

      // 3. 直线白热一闪 + 爆心十字星芒 + 跨 SE 裂痕破门齐斩丝
      if (dt < 8.0F) {
         float lineHead = 1.0F - (float)Math.pow(1.0F - Mth.clamp(dt / 1.4F, 0.0F, 1.0F), 3.0);
         float flashA = masterAlpha * (1.0F - Mth.clamp((dt - 2.0F) / 6.0F, 0.0F, 1.0F));
         this.emitSlashBeam(
            frame, node.slashA, node.slashB, node.slashNormal, 0.18F * node.scale,
            6, seedByte, phase, linkage, blueprintMix, flashA, 1.35F, lineHead
         );
         this.emitSlashBeam(
            frame, node.slashAltA, node.slashAltB, node.slashNormal, 0.12F * node.scale,
            6, (seedByte + 19) & 255, phase, linkage, blueprintMix, flashA * 0.85F, 1.20F, lineHead
         );

         // 爆心巨大冷白十字闪星
         if (dt < 5.0F) {
            float starEnv = (1.0F - dt / 5.0F);
            float starSz = (1.45F + 0.85F * (1.0F - starEnv)) * node.scale;
            this.emitCrossStar(frame, node.execCenter, starSz, (seedByte + 73) & 255, phase, linkage, blueprintMix, starEnv * masterAlpha, 1.35F);
         }

         for (int i = 0; i < node.linkedRifts.size(); i++) {
            Vec3 rPos = node.linkedRifts.get(i).center();
            Vec3 dir = TerminusEchoPattern.safeNormalize(node.execCenter.subtract(rPos), node.slashDir);
            Vec3 n = TerminusEchoNode.buildPlaneBasis(dir)[1];
            this.emitSlashBeam(
               frame, rPos.subtract(dir.scale(0.6)), node.execCenter.add(dir.scale(1.5)), n, 0.13F * node.scale,
               6, (seedByte + i * 29) & 255, phase, 1.0F, blueprintMix, flashA * 0.96F, 1.35F, lineHead
            );
         }
      }
   }

   private void emitCrossStar(
      FxFrame frame, Vec3 worldPos, float size, int seedByte, float phase, float linkage, float bp, float alpha, float energy
   ) {
      if (alpha <= 0.004F) {
         return;
      }
      Vec3 toCam = TerminusEchoPattern.safeNormalize(frame.camera.subtract(worldPos), new Vec3(0.0, 0.0, 1.0));
      Vec3[] basis = TerminusEchoNode.buildPlaneBasis(toCam);
      double cx = worldPos.x - frame.camera.x;
      double cy = worldPos.y - frame.camera.y;
      double cz = worldPos.z - frame.camera.z;
      this.emitBillboardHexQuad(
         this.slashBuilder, cx, cy, cz, basis[0], basis[1], toCam,
         size, 7, seedByte, phase, linkage, bp, alpha, energy, 1.0F
      );
      this.slashVerts += 6;
   }

   private void emitBezierChain(
      FxFrame frame, Vec3 p0, Vec3 p1, Vec3 p2,
      float tStart, float tEnd, int segs, float halfW,
      int partId, int seedByte, float phase, float linkage, float bp, float alpha, float energy
   ) {
      if (tEnd <= tStart + 0.01F) {
         return;
      }
      int r = Math.round(Mth.clamp(phase, 0.0F, 1.0F) * 255.0F);
      int g = Math.round(Mth.clamp(linkage, 0.0F, 1.0F) * 255.0F);
      int b = Math.round(Mth.clamp(bp, 0.0F, 1.0F) * 255.0F);
      int a = Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F);
      int uv1x = (partId & 15) | ((seedByte & 255) << 4);
      int eByte = Math.round(Mth.clamp(energy / 1.35F, 0.0F, 1.0F) * 255.0F);

      // 相机朝向无缝连续斜接丝带（彻底杜绝十字双面自裁剪折痕与视角压扁！）
      Vec3 prevP = null;
      Vec3 prevSide = null;
      Vec3 prevNorm = null;
      for (int i = 0; i <= segs; i++) {
         float u = i / (float)segs;
         float t = Mth.lerp(u, tStart, tEnd);
         Vec3 curP = TerminusEchoPattern.bezierPoint(p0, p1, p2, t);
         Vec3 tang = TerminusEchoPattern.bezierTangent(p0, p1, p2, t);
         Vec3 toCam = TerminusEchoPattern.safeNormalize(frame.camera.subtract(curP), new Vec3(0.0, 1.0, 0.0));
         Vec3 rawSide = tang.cross(toCam);
         if (rawSide.lengthSqr() < 1.0E-6) {
            rawSide = TerminusEchoNode.buildPlaneBasis(tang)[0];
         } else {
            rawSide = rawSide.normalize();
         }
         // 两端锚点略厚重、中段紧绷纤细的有机宽窄张力
         float wFactor = 0.82F + 0.34F * (float)Math.pow(Math.abs(u * 2.0F - 1.0F), 1.6);
         Vec3 curSide = rawSide.scale(halfW * wFactor);
         if (prevP != null && prevSide != null && prevNorm != null) {
            float u0 = (i - 1) / (float)segs;
            double ax = prevP.x - frame.camera.x, ay = prevP.y - frame.camera.y, az = prevP.z - frame.camera.z;
            double bx = curP.x - frame.camera.x, by = curP.y - frame.camera.y, bz = curP.z - frame.camera.z;
            this.putQuad(this.chainBuilder,
               ax - prevSide.x, ay - prevSide.y, az - prevSide.z,
               ax + prevSide.x, ay + prevSide.y, az + prevSide.z,
               bx + curSide.x,  by + curSide.y,  bz + curSide.z,
               bx - curSide.x,  by - curSide.y,  bz - curSide.z,
               u0, u, toCam, r, g, b, a, uv1x, 16383, eByte, 255);
            this.chainVerts += 6;
         }
         prevP = curP;
         prevSide = curSide;
         prevNorm = toCam;
      }
   }

   private void emitCurvedSlashArc(
      FxFrame frame, Vec3 center, Vec3 dir, Vec3 norm, float radius, float width,
      float sweepHead, float sweepTail,
      int partId, int seedByte, float phase, float linkage, float bp, float alpha, float energy
   ) {
      Vec3 d = TerminusEchoPattern.safeNormalize(dir, new Vec3(0.0, 0.0, 1.0));
      Vec3 n = TerminusEchoPattern.safeNormalize(norm, new Vec3(0.0, 1.0, 0.0));
      Vec3 side = TerminusEchoPattern.safeNormalize(d.cross(n), new Vec3(1.0, 0.0, 0.0));
      int r = Math.round(Mth.clamp(phase, 0.0F, 1.0F) * 255.0F);
      int g = Math.round(Mth.clamp(linkage, 0.0F, 1.0F) * 255.0F);
      int b = Math.round(Mth.clamp(bp, 0.0F, 1.0F) * 255.0F);
      int a = Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F);
      int uv1x = (partId & 15) | ((seedByte & 255) << 4);
      int uv1y = Math.round(Mth.clamp(sweepHead, 0.0F, 1.0F) * 16383.0F);
      int eByte = Math.round(Mth.clamp(energy / 1.35F, 0.0F, 1.0F) * 255.0F);
      int tailByte = Math.round(Mth.clamp(sweepTail, 0.0F, 1.0F) * 255.0F);

      double cx = center.x - frame.camera.x;
      double cy = center.y - frame.camera.y;
      double cz = center.z - frame.camera.z;
      int segs = 28;
      double arcSpan = Math.PI * 0.96;
      for (int i = 0; i < segs; i++) {
         float u0 = i / (float)segs;
         float u1 = (i + 1) / (float)segs;
         double a0 = (u0 - 0.5) * arcSpan;
         double a1 = (u1 - 0.5) * arcSpan;
         Vec3 dir0 = d.scale(Math.cos(a0)).add(side.scale(Math.sin(a0)));
         Vec3 dir1 = d.scale(Math.cos(a1)).add(side.scale(Math.sin(a1)));
         double rIn0 = radius - width * 0.5;
         double rOut0 = radius + width * 0.5;
         this.putQuad(this.slashBuilder,
            cx + dir0.x * rIn0, cy + dir0.y * rIn0, cz + dir0.z * rIn0,
            cx + dir0.x * rOut0, cy + dir0.y * rOut0, cz + dir0.z * rOut0,
            cx + dir1.x * rOut0, cy + dir1.y * rOut0, cz + dir1.z * rOut0,
            cx + dir1.x * rIn0, cy + dir1.y * rIn0, cz + dir1.z * rIn0,
            u0, u1, n, r, g, b, a, uv1x, uv1y, eByte, tailByte);
         this.slashVerts += 6;
      }
   }

   private void emitSlashBeam(
      FxFrame frame, Vec3 start, Vec3 end, Vec3 norm, float halfW,
      int partId, int seedByte, float phase, float linkage, float bp, float alpha, float energy, float headProg
   ) {
      Vec3 dir = TerminusEchoPattern.safeNormalize(end.subtract(start), new Vec3(0.0, 0.0, 1.0));
      Vec3 side = TerminusEchoPattern.safeNormalize(dir.cross(norm), new Vec3(1.0, 0.0, 0.0)).scale(halfW);
      int r = Math.round(Mth.clamp(phase, 0.0F, 1.0F) * 255.0F);
      int g = Math.round(Mth.clamp(linkage, 0.0F, 1.0F) * 255.0F);
      int b = Math.round(Mth.clamp(bp, 0.0F, 1.0F) * 255.0F);
      int a = Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F);
      int uv1x = (partId & 15) | ((seedByte & 255) << 4);
      int uv1y = Math.round(Mth.clamp(headProg, 0.0F, 1.0F) * 16383.0F);
      int eByte = Math.round(Mth.clamp(energy / 1.35F, 0.0F, 1.0F) * 255.0F);

      double ax = start.x - frame.camera.x, ay = start.y - frame.camera.y, az = start.z - frame.camera.z;
      double bx = end.x - frame.camera.x, by = end.y - frame.camera.y, bz = end.z - frame.camera.z;
      this.putQuad(this.slashBuilder,
         ax - side.x, ay - side.y, az - side.z, ax + side.x, ay + side.y, az + side.z,
         bx + side.x, by + side.y, bz + side.z, bx - side.x, by - side.y, bz - side.z,
         0.0F, 1.0F, norm, r, g, b, a, uv1x, uv1y, eByte, 0);
      this.slashVerts += 6;
   }

   private void emitBillboardHexQuad(
      BufferBuilder bb, double cx, double cy, double cz, Vec3 rAxis, Vec3 uAxis, Vec3 norm,
      float radius, int partId, int seedByte, float phase, float ripple, float bp, float alpha, float energy, float rimW
   ) {
      int r = Math.round(Mth.clamp(phase, 0.0F, 1.0F) * 255.0F);
      int g = Math.round(Mth.clamp(ripple, 0.0F, 1.0F) * 255.0F);
      int b = Math.round(Mth.clamp(bp, 0.0F, 1.0F) * 255.0F);
      int a = Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F);
      int uv1x = (partId & 15) | ((seedByte & 255) << 4);
      int eByte = Math.round(Mth.clamp(energy / 1.35F, 0.0F, 1.0F) * 255.0F);
      int rimByte = Math.round(Mth.clamp(rimW, 0.0F, 1.0F) * 255.0F);

      Vec3 rx = rAxis.scale(radius);
      Vec3 uy = uAxis.scale(radius);
      double x0 = cx - rx.x - uy.x, y0 = cy - rx.y - uy.y, z0 = cz - rx.z - uy.z;
      double x1 = cx + rx.x - uy.x, y1 = cy + rx.y - uy.y, z1 = cz + rx.z - uy.z;
      double x2 = cx + rx.x + uy.x, y2 = cy + rx.y + uy.y, z2 = cz + rx.z + uy.z;
      double x3 = cx - rx.x + uy.x, y3 = cy - rx.y + uy.y, z3 = cz - rx.z + uy.z;

      float nx = (float)norm.x, ny = (float)norm.y, nz = (float)norm.z;
      bb.addVertex((float)x0, (float)y0, (float)z0).setColor(r, g, b, a).setUv(-1.0F, -1.0F).setUv1(uv1x, 16383).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
      bb.addVertex((float)x1, (float)y1, (float)z1).setColor(r, g, b, a).setUv( 1.0F, -1.0F).setUv1(uv1x, 16383).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
      bb.addVertex((float)x2, (float)y2, (float)z2).setColor(r, g, b, a).setUv( 1.0F,  1.0F).setUv1(uv1x, 16383).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
      bb.addVertex((float)x0, (float)y0, (float)z0).setColor(r, g, b, a).setUv(-1.0F, -1.0F).setUv1(uv1x, 16383).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
      bb.addVertex((float)x2, (float)y2, (float)z2).setColor(r, g, b, a).setUv( 1.0F,  1.0F).setUv1(uv1x, 16383).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
      bb.addVertex((float)x3, (float)y3, (float)z3).setColor(r, g, b, a).setUv(-1.0F,  1.0F).setUv1(uv1x, 16383).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
   }

   private void emitMiteredHexFrameBar(
      BufferBuilder bb,
      double p0x, double p0y, double p0z, double p1x, double p1y, double p1z,
      double q0x, double q0y, double q0z, double q1x, double q1y, double q1z,
      double b0x, double b0y, double b0z, double b1x, double b1y, double b1z,
      Vec3 frontNorm, Vec3 sideNorm,
      int partId, int seedByte, float phase, float ripple, float bp, float alpha, float energy
   ) {
      int r = Math.round(Mth.clamp(phase, 0.0F, 1.0F) * 255.0F);
      int g = Math.round(Mth.clamp(ripple, 0.0F, 1.0F) * 255.0F);
      int b = Math.round(Mth.clamp(bp, 0.0F, 1.0F) * 255.0F);
      int a = Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F);
      int uv1x = (partId & 15) | ((seedByte & 255) << 4);
      int eByte = Math.round(Mth.clamp(energy / 1.35F, 0.0F, 1.0F) * 255.0F);

      // 前斜切晶面（法线以径向 sideNorm 为主导，令 6 条棱天然形成 2 迎光高冷金属锋 + 4 背光极夜黑曜钢的宝石立体明暗！）
      this.putQuad(bb,
         p0x, p0y, p0z, q0x, q0y, q0z,
         q1x, q1y, q1z, p1x, p1y, p1z,
         0.0F, 1.0F, frontNorm.scale(0.32).add(sideNorm.scale(0.95)).normalize(), r, g, b, a, uv1x, 16383, eByte, 235);
      // 侧后倒角暗壁（赋予 360° 绕行真实厚实金属黑曜体量）
      this.putQuad(bb,
         q0x, q0y, q0z, b0x, b0y, b0z,
         b1x, b1y, b1z, q1x, q1y, q1z,
         0.0F, 1.0F, sideNorm, r, g, b, a, uv1x, 16383, eByte, 160);
   }

   private void emitCrystalSpike(
      BufferBuilder bb, double cx, double cy, double cz, Vec3 tip, Vec3 side, Vec3 depth,
      int partId, int seedByte, float phase, float ripple, float bp, float alpha, float energy
   ) {
      int r = Math.round(Mth.clamp(phase, 0.0F, 1.0F) * 255.0F);
      int g = Math.round(Mth.clamp(ripple, 0.0F, 1.0F) * 255.0F);
      int b = Math.round(Mth.clamp(bp, 0.0F, 1.0F) * 255.0F);
      int a = Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F);
      int uv1x = (partId & 15) | ((seedByte & 255) << 4);
      int eByte = Math.round(Mth.clamp(energy / 1.35F, 0.0F, 1.0F) * 255.0F);

      Vec3 n1 = tip.normalize();
      double tx = cx + tip.x, ty = cy + tip.y, tz = cz + tip.z;
      double bx = cx - tip.x * 0.4, by = cy - tip.y * 0.4, bz = cz - tip.z * 0.4;
      this.putTri(bb, tx, ty, tz, cx + side.x, cy + side.y, cz + side.z, cx + depth.x, cy + depth.y, cz + depth.z, n1, r, g, b, a, uv1x, eByte, 255);
      this.putTri(bb, tx, ty, tz, cx + depth.x, cy + depth.y, cz + depth.z, cx - side.x, cy - side.y, cz - side.z, n1, r, g, b, a, uv1x, eByte, 190);
      this.putTri(bb, bx, by, bz, cx + depth.x, cy + depth.y, cz + depth.z, cx + side.x, cy + side.y, cz + side.z, n1.scale(-1.0), r, g, b, a, uv1x, eByte, 140);
      this.putTri(bb, bx, by, bz, cx - side.x, cy - side.y, cz - side.z, cx + depth.x, cy + depth.y, cz + depth.z, n1.scale(-1.0), r, g, b, a, uv1x, eByte, 120);
   }

   /** 镰刃物理收尖黑曜断缺星弧：中脊厚实黑曜钢体（maxThickness），两端沿 sin(u*π)^0.72 物理收束为针锋！ */
   private void emitCrescentBladeArc(
      BufferBuilder bb, double cx, double cy, double cz, Vec3 rx, Vec3 ry, Vec3 norm,
      float rOuter, float maxThickness, double startRad, double endRad, int segs,
      int partId, int seedByte, float phase, float ripple, float bp, float alpha, float energy
   ) {
      int r = Math.round(Mth.clamp(phase, 0.0F, 1.0F) * 255.0F);
      int g = Math.round(Mth.clamp(ripple, 0.0F, 1.0F) * 255.0F);
      int b = Math.round(Mth.clamp(bp, 0.0F, 1.0F) * 255.0F);
      int a = Math.round(Mth.clamp(alpha, 0.0F, 1.0F) * 255.0F);
      int uv1x = (partId & 15) | ((seedByte & 255) << 4);
      int eByte = Math.round(Mth.clamp(energy / 1.35F, 0.0F, 1.0F) * 255.0F);
      for (int i = 0; i < segs; i++) {
         float u0 = i / (float)segs;
         float u1 = (i + 1) / (float)segs;
         double a0 = startRad + (endRad - startRad) * u0;
         double a1 = startRad + (endRad - startRad) * u1;
         float w0 = maxThickness * (0.07F + 0.93F * (float)Math.pow(Math.max(0.0, Math.sin(u0 * Math.PI)), 0.72));
         float w1 = maxThickness * (0.07F + 0.93F * (float)Math.pow(Math.max(0.0, Math.sin(u1 * Math.PI)), 0.72));
         float rIn0 = Math.max(0.02F, rOuter - w0);
         float rIn1 = Math.max(0.02F, rOuter - w1);
         Vec3 d0 = rx.scale(Math.cos(a0)).add(ry.scale(Math.sin(a0)));
         Vec3 d1 = rx.scale(Math.cos(a1)).add(ry.scale(Math.sin(a1)));
         this.putQuad(bb,
            cx + d0.x * rIn0,   cy + d0.y * rIn0,   cz + d0.z * rIn0,
            cx + d0.x * rOuter, cy + d0.y * rOuter, cz + d0.z * rOuter,
            cx + d1.x * rOuter, cy + d1.y * rOuter, cz + d1.z * rOuter,
            cx + d1.x * rIn1,   cy + d1.y * rIn1,   cz + d1.z * rIn1,
            u0, u1, norm, r, g, b, a, uv1x, 16383, eByte, 230);
      }
   }

   private void putQuad(
      BufferBuilder bb,
      double x0, double y0, double z0, double x1, double y1, double z1,
      double x2, double y2, double z2, double x3, double y3, double z3,
      float u0, float u1, Vec3 norm, int r, int g, int b, int a, int uv1x, int uv1y, int eByte, int rimByte
   ) {
      float nx = (float)norm.x, ny = (float)norm.y, nz = (float)norm.z;
      bb.addVertex((float)x0, (float)y0, (float)z0).setColor(r, g, b, a).setUv(u0, 0.0F).setUv1(uv1x, uv1y).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
      bb.addVertex((float)x1, (float)y1, (float)z1).setColor(r, g, b, a).setUv(u0, 1.0F).setUv1(uv1x, uv1y).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
      bb.addVertex((float)x2, (float)y2, (float)z2).setColor(r, g, b, a).setUv(u1, 1.0F).setUv1(uv1x, uv1y).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
      bb.addVertex((float)x0, (float)y0, (float)z0).setColor(r, g, b, a).setUv(u0, 0.0F).setUv1(uv1x, uv1y).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
      bb.addVertex((float)x2, (float)y2, (float)z2).setColor(r, g, b, a).setUv(u1, 1.0F).setUv1(uv1x, uv1y).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
      bb.addVertex((float)x3, (float)y3, (float)z3).setColor(r, g, b, a).setUv(u1, 0.0F).setUv1(uv1x, uv1y).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
   }

   private void putTri(
      BufferBuilder bb,
      double x0, double y0, double z0, double x1, double y1, double z1, double x2, double y2, double z2,
      Vec3 norm, int r, int g, int b, int a, int uv1x, int eByte, int rimByte
   ) {
      float nx = (float)norm.x, ny = (float)norm.y, nz = (float)norm.z;
      bb.addVertex((float)x0, (float)y0, (float)z0).setColor(r, g, b, a).setUv(0.5F, 1.0F).setUv1(uv1x, 16383).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
      bb.addVertex((float)x1, (float)y1, (float)z1).setColor(r, g, b, a).setUv(0.0F, 0.0F).setUv1(uv1x, 16383).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
      bb.addVertex((float)x2, (float)y2, (float)z2).setColor(r, g, b, a).setUv(1.0F, 0.0F).setUv1(uv1x, 16383).setUv2(eByte, rimByte).setNormal(nx, ny, nz);
   }

   private void ensureUploaded() {
      if (this.uploaded || !this.building) {
         return;
      }
      this.building = false;
      this.mirrorVbo = uploadSingle(this.mirrorBuilder, this.mirrorVbo);
      this.chainVbo = uploadSingle(this.chainBuilder, this.chainVbo);
      this.slashVbo = uploadSingle(this.slashBuilder, this.slashVbo);
      this.mirrorBuilder = null;
      this.chainBuilder = null;
      this.slashBuilder = null;
      this.uploaded = true;
   }

   @Nullable
   private static VertexBuffer uploadSingle(@Nullable BufferBuilder bb, @Nullable VertexBuffer vbo) {
      if (bb == null) return vbo;
      MeshData rendered = bb.build();
      if (rendered == null) {
         return vbo;
      }
      if (vbo == null) {
         vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      vbo.bind();
      vbo.upload(rendered);
      VertexBuffer.unbind();
      return vbo;
   }

   public boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureUploaded();
      boolean drew = false;
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
      try {
         if (this.mirrorVerts > 0 && TerminusShaders.echoMirrorBody != null && this.mirrorVbo != null) {
            drew |= this.drawVbo(this.mirrorVbo, TerminusShaders.echoMirrorBody, frame, ctx, true, true);
         }
         if (this.chainVerts > 0 && TerminusShaders.echoChainBody != null && this.chainVbo != null) {
            drew |= this.drawVbo(this.chainVbo, TerminusShaders.echoChainBody, frame, ctx, false, true);
         }
         if (this.slashVerts > 0 && TerminusShaders.echoSlashBody != null && this.slashVbo != null) {
            drew |= this.drawVbo(this.slashVbo, TerminusShaders.echoSlashBody, frame, ctx, false, true);
         }
      } finally {
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.enableCull();
      }
      return drew;
   }

   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureUploaded();
      boolean drew = false;
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      try {
         if (this.mirrorVerts > 0 && TerminusShaders.echoMirrorHdr != null && this.mirrorVbo != null) {
            drew |= this.drawVbo(this.mirrorVbo, TerminusShaders.echoMirrorHdr, frame, ctx, false, true);
         }
         if (this.chainVerts > 0 && TerminusShaders.echoChainHdr != null && this.chainVbo != null) {
            drew |= this.drawVbo(this.chainVbo, TerminusShaders.echoChainHdr, frame, ctx, false, true);
         }
         if (this.slashVerts > 0 && TerminusShaders.echoSlashHdr != null && this.slashVbo != null) {
            drew |= this.drawVbo(this.slashVbo, TerminusShaders.echoSlashHdr, frame, ctx, false, true);
         }
      } finally {
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.enableCull();
      }
      return drew;
   }

   public boolean drawWarp(FxFrame frame, EnginePipeline.RenderContext ctx) {
      this.ensureUploaded();
      boolean drew = false;
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(SourceFactor.ONE, DestFactor.ONE);
      try {
         if (this.mirrorVerts > 0 && TerminusShaders.echoMirrorWarp != null && this.mirrorVbo != null) {
            drew |= drawWarpSingle(this.mirrorVbo, TerminusShaders.echoMirrorWarp, frame, ctx);
         }
         if (this.slashVerts > 0 && TerminusShaders.echoSlashWarp != null && this.slashVbo != null) {
            drew |= drawWarpSingle(this.slashVbo, TerminusShaders.echoSlashWarp, frame, ctx);
         }
      } finally {
         RenderSystem.enableCull();
      }
      return drew;
   }

   private static boolean drawWarpSingle(VertexBuffer vbo, ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx) {
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      if (shader.getUniform("AbTime") != null) {
         shader.getUniform("AbTime").set(frame.time);
      }
      vbo.bind();
      shader.apply();
      try {
         vbo.draw();
         return true;
      } finally {
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private boolean drawVbo(
      VertexBuffer vbo, ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx,
      boolean bindWorldCapture, boolean bindNoise3d
   ) {
      if (bindWorldCapture) {
         shader.setSampler("Sampler0", ctx.worldCaptureReady() ? ctx.worldCaptureTex() : ctx.blueNoiseTex());
         shader.safeGetUniform("CaptureMeta").set(
            ctx.worldCaptureReady() ? 1.0F : 0.0F,
            ctx.worldCaptureFaceSize(),
            ctx.noise3dTex() != 0 ? 1.0F : 0.0F,
            0.0F
         );
      }
      shader.setSampler("Sampler1", ctx.depthTex());
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      if (shader.getUniform("AbTime") != null) {
         shader.getUniform("AbTime").set(frame.time);
      }
      vbo.bind();
      shader.apply();
      try {
         if (bindNoise3d) {
            EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         }
         vbo.draw();
         return true;
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private void discardBuffers() {
      if (this.building) {
         this.building = false;
         discardSingle(this.mirrorBuilder);
         discardSingle(this.chainBuilder);
         discardSingle(this.slashBuilder);
         this.mirrorBuilder = null;
         this.chainBuilder = null;
         this.slashBuilder = null;
      }
   }

   private static void discardSingle(@Nullable BufferBuilder bb) {
      if (bb == null) return;
      try {
         MeshData rendered = bb.build();
         if (rendered != null) {
            rendered.close();
         }
      } catch (Throwable ignored) {
      }
   }

   public void destroy() {
      this.discardBuffers();
      if (this.mirrorVbo != null) { this.mirrorVbo.close(); this.mirrorVbo = null; }
      if (this.chainVbo != null) { this.chainVbo.close(); this.chainVbo = null; }
      if (this.slashVbo != null) { this.slashVbo.close(); this.slashVbo = null; }
      if (this.mirrorMem != null) { this.mirrorMem.close(); this.mirrorMem = null; }
      if (this.chainMem != null) { this.chainMem.close(); this.chainMem = null; }
      if (this.slashMem != null) { this.slashMem.close(); this.slashMem = null; }
   }

   private static Vec3 rotateInPlane(Vec3 rx, Vec3 ry, float rad) {
      float c = Mth.cos(rad);
      float s = Mth.sin(rad);
      return rx.scale(c).add(ry.scale(s)).normalize();
   }
}
