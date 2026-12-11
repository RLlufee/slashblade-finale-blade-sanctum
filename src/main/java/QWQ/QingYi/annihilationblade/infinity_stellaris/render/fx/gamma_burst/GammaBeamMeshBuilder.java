package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.gamma_burst;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.infinity_stellaris.pattern.GammaBurstPattern;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * SE 3「伽马霆爆」Step 5.2 三层严格分桶动态 3D 网格构筑器（零 GC 复用临时向量，严格外法线 CCW 绕序）：
 * <ul>
 *   <li><b>Bucket 0 ({@code warpVbo})</b>：热浪圆柱管（{@code stepDown} 贴地延展 → 天顶炮口），{@code UV0.y} 编码连续单调 {@code along} 供片元 {@code dFdx/dFdy(along)} 零投影求屏幕切向热浪；</li>
 *   <li><b>Bucket 1 ({@code coreVbo})</b>：不透光实心白热主柱（严格外部 CCW 绕序，支持点火砸落、微压脉动与收尾抽成白热发丝）；</li>
 *   <li><b>Bucket 2 ({@code fxVbo})</b>：合批构建柱周外雾鞘 + 3 条面向相机 3D 螺旋能量带 + 5 层绕柱反旋条码扫描壳 + Y 轴柱面公告板空中毫米级蓝图/动态光谱标尺 + 贯地水平冲击激波环。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class GammaBeamMeshBuilder {
   /** 贯地主柱当前帧动画快照（供三桶 VBO、Stage 4 压暗重打光与光学后效严格同源共享）。 */
   record BeamState(
      boolean active,
      float beamEnv,
      float coreAlpha,
      float radiusFactor,
      float pinchSpike,
      float ignFlash,
      float slamBottomRelY,
      float topRelY,
      float coreRadius,
      float schematicHalfW,
      float schematicUnfold,
      float fluxReadout01,
      float dimStrength
   ) {
      static final BeamState INACTIVE = new BeamState(false, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 2.0F, 0.0F, 0.0F, 0.0F);
   }

   /** 收尾抽成白热发丝并完全熄灭的额外余韵时长（tick）。 */
   static final float PINCH_TAIL_TICKS = 5.0F;

   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();
   private final Vector3f tmpC = new Vector3f();
   private final Vector3f tmpD = new Vector3f();
   private final Vector3f tmpN0 = new Vector3f();
   private final Vector3f tmpN1 = new Vector3f();
   private final Vector3f tmpMid = new Vector3f();
   private final Vector3f tmpAxis = new Vector3f();
   private final Vector3f tmpToCam = new Vector3f();
   private final Vector3f tmpSide = new Vector3f();

   /** 根据当前龄期推算贯地主柱精确动画状态（点火砸落 → 稳态微颤 → 抽丝熄灭）。 */
   static BeamState evaluateState(
      GammaBurstPattern.CastSpec spec,
      GammaBurstPattern.Layout layout,
      float stepDown,
      float t,
      float timeSec,
      float seed01,
      float cancelAlpha,
      double camDistToGround
   ) {
      float warn = spec.warningTicks();
      float beamDur = spec.beamTicks();
      float beamEnd = warn + beamDur;
      if (cancelAlpha <= 0.002F || t < warn || t > beamEnd + PINCH_TAIL_TICKS) {
         return BeamState.INACTIVE;
      }

      float sinceIgn = t - warn;
      float topRelY = Math.max(2.2F, layout.beamTopRelY());

      // 1. 点火瞬间超音速砸落（0.85t 内自天顶贯穿至 stepDown 柱底，并伴随 1.24× 冲击膨胀回稳）
      float slamFrac = clamp01(sinceIgn / 0.85F);
      float slamBottomRelY = topRelY + (-stepDown - topRelY) * (slamFrac * slamFrac);
      float ignOvershoot = 1.0F + 0.24F * (float)Math.sin(clamp01(sinceIgn / 2.2F) * Math.PI);
      float ignFlash = 1.0F - clamp01(sinceIgn / 3.4F);

      // 2. 尾声抽成白热发丝（最后 3.5t 贯地期 + 5.0t 余韵平滑坍缩至 4.2% 发丝半径并瞬时增亮）
      float pinchStart = Math.max(warn + 2.5F, beamEnd - 3.5F);
      float pinchDur = Math.max(3.0F, (beamEnd + PINCH_TAIL_TICKS) - pinchStart);
      float pinchProg = (t > pinchStart) ? clamp01((t - pinchStart) / pinchDur) : 0.0F;

      float microPulse = 1.0F + 0.032F * (float)Math.sin(timeSec * 42.0 + seed01 * 6.28318);
      float baseRadiusFactor = ignOvershoot * microPulse;
      float pinchRadius = 1.0F + (0.042F - 1.0F) * smoothstep(0.0F, 0.88F, pinchProg);
      float radiusFactor = baseRadiusFactor * pinchRadius;

      float pinchSpike = (float)Math.sin(smoothstep(0.04F, 0.84F, pinchProg) * Math.PI);
      float coreAlpha = smoothstep(0.0F, 0.22F, sinceIgn) * (1.0F - smoothstep(0.84F, 1.0F, pinchProg)) * cancelAlpha;
      float beamEnv = smoothstep(0.0F, 0.55F, sinceIgn) * (1.0F - smoothstep(0.45F, 0.96F, pinchProg)) * cancelAlpha;

      float strikeR = spec.radius() * Math.max(0.55F, Math.min(1.65F, spec.visualScale()));
      // 推荐定案比例：实心白热核心半径 = 0.42 × R（默认 R=5.5 → 2.31m 半径 / 4.62m 直径，精准穿出底层 3D 浮雕环孔径）
      float coreRadius = Math.max(0.55F, strikeR * 0.42F * layout.ceilingScale());
      float schematicHalfW = Math.max(1.35F, Math.min(3.15F, strikeR * 0.44F)) * layout.ceilingScale();

      // 空中毫米级蓝图：点火后迅速横向展开，收尾先于白热发丝平稳收拢
      float schematicUnfold = smoothstep(0.35F, 2.6F, sinceIgn) * (1.0F - smoothstep(0.28F, 0.82F, pinchProg));
      float fluxReadout01 = clamp01((1.0F - smoothstep(0.15F, 0.92F, pinchProg)) * (0.94F + 0.06F * (float)Math.sin(timeSec * 19.0 + seed01 * 5.0)));

      // 柱外白昼空间压暗（推荐 ~58% 压暗 → ~42% 环境亮度，随相机距离 110m 柔和衰减至 0）
      float camAtten = clamp01(1.0F - (float)((camDistToGround - 52.0) / 68.0));
      float dimStrength = beamEnv * 0.92F * camAtten;

      return new BeamState(
         coreAlpha > 0.002F,
         beamEnv,
         coreAlpha,
         radiusFactor,
         pinchSpike,
         ignFlash,
         slamBottomRelY,
         topRelY,
         coreRadius,
         schematicHalfW,
         schematicUnfold,
         fluxReadout01,
         dimStrength
      );
   }

   /** 构建 Bucket 0：切向热浪圆柱管（UV0.y 编码连续单调 along，UV2.x 编码底/顶羽化，外部 CCW）。 */
   @Nullable
   BufferBuilder.RenderedBuffer buildWarpTube(
      FxFrame frame,
      Vec3 groundPos,
      BeamState state,
      float stepDown,
      float seed01,
      int[] outVerts
   ) {
      if (!state.active() || state.beamEnv() <= 0.003F) {
         outVerts[0] = 0;
         return null;
      }

      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);

      float warpR = state.coreRadius() * Math.max(0.45F, state.radiusFactor()) * 1.92F;
      int verts = this.emitCylinder(
         builder, frame, groundPos,
         state.slamBottomRelY(), state.topRelY(),
         warpR, warpR * 1.06F,
         32, 18,
         state.beamEnv(), state.pinchSpike(), seed01, state.coreAlpha(),
         0, stepDown, true, 0.0F
      );

      outVerts[0] = verts;
      return builder.endOrDiscardIfEmpty();
   }

   /** 构建 Bucket 1：不透光实心白热主柱（严格外部 CCW 绕序，stepDown 贴地延展，底部轻微收腰衔接）。 */
   @Nullable
   BufferBuilder.RenderedBuffer buildCoreColumn(
      FxFrame frame,
      Vec3 groundPos,
      BeamState state,
      float stepDown,
      float seed01,
      int[] outVerts
   ) {
      if (!state.active() || state.coreAlpha() <= 0.003F) {
         outVerts[0] = 0;
         return null;
      }

      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);

      float rBot = Math.max(0.08F, state.coreRadius() * state.radiusFactor());
      // 柱顶略微收敛衔接高空聚焦阵，柱底于地表处略微膨胀呈冲击压扁张力
      float rTop = rBot * 0.94F;
      int verts = this.emitCylinder(
         builder, frame, groundPos,
         state.slamBottomRelY(), state.topRelY(),
         rBot, rTop,
         40, 20,
         Math.max(state.beamEnv(), 0.35F), state.pinchSpike(), seed01, state.coreAlpha(),
         0, stepDown, false, state.ignFlash()
      );

      outVerts[0] = verts;
      return builder.endOrDiscardIfEmpty();
   }

   /** 构建 Bucket 2：外雾鞘 + 3 条螺旋能量带 + 5 层反旋条码扫描壳 + 空中蓝图与动态光谱标尺 + 冲击激波环。 */
   @Nullable
   BufferBuilder.RenderedBuffer buildFxLayer(
      FxFrame frame,
      GammaBurstPattern.CastSpec spec,
      GammaBurstPattern.Layout layout,
      BeamState state,
      float stepDown,
      float ageTicks,
      float seed01,
      int[] outVerts
   ) {
      if (!state.active() || state.beamEnv() <= 0.003F) {
         outVerts[0] = 0;
         return null;
      }

      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int verts = 0;
      Vec3 g = spec.groundPos();
      float rCore = state.coreRadius() * Math.max(0.28F, state.radiusFactor());

      // ── Part 0：柱周外雾鞘 + 高斯边缘光（stepDown 贴地延展，包裹主柱提供大气尺度感） ──
      float hazeR = state.coreRadius() * Math.max(0.50F, state.radiusFactor()) * 1.95F;
      verts += this.emitCylinder(
         builder, frame, g,
         state.slamBottomRelY(), state.topRelY(),
         hazeR * 1.08F, hazeR * 0.96F,
         32, 12,
         state.beamEnv(), state.ignFlash(), seed01, state.coreAlpha(),
         0, stepDown, true, 0.0F
      );

      // ── Part 1：3 条高速面向相机 3D 螺旋能量带（经共享 D24 绕柱真前后遮挡！） ──
      float spiralTopY = Math.min(state.topRelY(), layout.arrayRelY()[0] + 2.0F);
      float spiralBotY = Math.max(-stepDown * 0.45F, state.slamBottomRelY());
      if (spiralTopY - spiralBotY > 1.2F) {
         float[] orbitMult = {1.30F, 1.50F, 1.72F};
         float[] turns = {2.15F, -1.75F, 2.55F};
         float[] speed = {4.6F, -5.8F, 6.9F};
         float[] halfW = {0.26F, 0.21F, 0.17F};
         int segs = 64;

         for (int s = 0; s < 3; s++) {
            float ribbonMetaX = s / 2.0F; // 0.0=冰青, 0.5=电紫, 1.0=星金
            verts += this.emitSpiralRibbon(
               builder, frame, g,
               spiralTopY, spiralBotY,
               rCore * orbitMult[s],
               turns[s],
               frame.time * speed[s] + seed01 * 6.28318F + s * 2.0944F,
               halfW[s] * layout.ceilingScale(),
               segs,
               state.beamEnv(), state.ignFlash(), seed01, state.coreAlpha(),
               ribbonMetaX
            );
         }
      }

      // ── Part 2：5 层绕柱反旋条码扫描壳（洞穴自动降层，经共享 D24 真绕实心柱旋转！） ──
      float shellCapY = spec.skyOpen()
         ? Math.max(layout.arrayRelY()[layout.arrayLayerCount() - 1] * 0.94F, 10.0F)
         : Math.max(2.0F, state.topRelY() - 0.5F);
      int shellCount = shellCapY >= 14.0F ? 5 : (shellCapY >= 7.5F ? 3 : 2);
      float[] hFrac5 = {0.11F, 0.27F, 0.45F, 0.65F, 0.84F};
      float[] radMult5 = {1.36F, 1.66F, 1.48F, 1.88F, 2.16F};
      float[] bandH5 = {1.35F, 1.15F, 1.55F, 1.20F, 1.45F};
      float[] spinSpd5 = {0.52F, -0.78F, 0.96F, -0.62F, 1.18F};

      for (int k = 0; k < shellCount; k++) {
         int src = (shellCount == 5) ? k : (k * 2);
         float baseY = shellCapY * hFrac5[src] + 0.45F * layout.ceilingScale();
         // 轻微呼吸起伏，避免五层死板静止
         float bob = (float)Math.sin(frame.time * (2.2 + k * 0.55) + seed01 * 6.28 + k * 1.4) * 0.32F * layout.ceilingScale();
         float yCenter = Math.max(0.85F, Math.min(state.topRelY() - 0.6F, baseY + bob));
         float halfH = bandH5[src] * 0.5F * layout.ceilingScale();
         float sRad = rCore * radMult5[src] * (1.0F + 0.08F * state.ignFlash());
         float spinOffset = frame.time * spinSpd5[src] + seed01 * 4.0F + k * 0.73F;
         float dirFlag = spinSpd5[src] >= 0.0F ? 1.0F : 0.0F;

         verts += this.emitBarcodeShell(
            builder, frame, g,
            yCenter - halfH, yCenter + halfH,
            sRad, 36,
            spinOffset,
            state.beamEnv(), state.fluxReadout01(), seed01, state.coreAlpha() * 0.95F,
            k / 5.0F, dirFlag
         );
      }

      // ── Part 3：空中面向相机的毫米级线框光学蓝图（左翼）与动态光谱标尺（右翼） ──
      if (state.schematicUnfold() > 0.01F) {
         float wingY = Math.max(1.85F, Math.min(6.4F, state.topRelY() * 0.34F));
         float halfW = state.schematicHalfW() * (0.25F + 0.75F * state.schematicUnfold());
         float halfH = state.schematicHalfW() * 0.86F;
         float wingOffset = rCore * 1.85F + halfW * 1.08F;

         // 左翼（vMeta.x = 0.0：轨道炮横截面毫米级线框蓝图）
         verts += this.emitCylindricalWingQuad(
            builder, frame, g, wingY, -wingOffset, halfW, halfH,
            state.beamEnv() * state.schematicUnfold(), state.fluxReadout01(), seed01, state.coreAlpha(),
            0.0F
         );
         // 右翼（vMeta.x = 1.0：动态电磁光谱标尺 + 50 格毫米尺 + 实时七段温度/能量读数）
         verts += this.emitCylindricalWingQuad(
            builder, frame, g, wingY, +wingOffset, halfW, halfH,
            state.beamEnv() * state.schematicUnfold(), state.fluxReadout01(), seed01, state.coreAlpha(),
            1.0F
         );
      }

      // ── Part 4：贯地水平星穹冲击激波环（首帧 + 周期脉动贴地扩散） ──
      float sinceIgn = ageTicks - spec.warningTicks();
      float strikeR = spec.radius() * Math.max(0.55F, Math.min(1.65F, spec.visualScale()));
      for (int p = 0; p < 3; p++) {
         float startAt = p * 5.2F;
         float ringAge = (sinceIgn - startAt) / 6.2F;
         if (ringAge > 0.0F && ringAge < 1.0F) {
            float ease = 1.0F - (1.0F - ringAge) * (1.0F - ringAge);
            float innerR = rCore * 0.85F + strikeR * 1.15F * ease;
            float outerR = innerR + strikeR * (0.38F + 0.26F * ringAge);
            float rAlpha = smoothstep(0.0F, 0.12F, ringAge) * (1.0F - smoothstep(0.35F, 1.0F, ringAge)) * state.coreAlpha();
            verts += this.emitGroundShockRing(
               builder, frame, g,
               0.18F + p * 0.06F, innerR, outerR, 0.42F * layout.ceilingScale(),
               state.beamEnv(), state.ignFlash(), GammaBurstPattern.hash01(spec.seed(), 920 + p), rAlpha
            );
         }
      }

      outVerts[0] = verts;
      return builder.endOrDiscardIfEmpty();
   }

   /** 提交标准垂直圆柱网格（严格外部 CCW 绕序：b0 → t0 → b1 与 t0 → t1 → b1）。 */
   private int emitCylinder(
      BufferBuilder builder,
      FxFrame frame,
      Vec3 groundPos,
      float botRelY,
      float topRelY,
      float rBot,
      float rTop,
      int radialSegs,
      int heightSegs,
      float cR, float cG, float cB, float cA,
      int partType,
      float stepDown,
      boolean featherTop,
      float uv2yNorm
   ) {
      float spanY = topRelY - botRelY;
      if (spanY <= 0.05F) {
         return 0;
      }
      Vector3f base = frame.rel(groundPos);
      float denomH = Math.max(topRelY, 4.0F);
      int verts = 0;

      for (int h = 0; h < heightSegs; h++) {
         float f0 = h / (float)heightSegs;
         float f1 = (h + 1) / (float)heightSegs;
         float y0 = botRelY + spanY * f0;
         float y1 = botRelY + spanY * f1;
         float along0 = y0 / denomH;
         float along1 = y1 / denomH;

         // stepDown 底部轻微外张贴地，顶段衔接聚焦阵
         float flare0 = 1.0F + 0.14F * (1.0F - smoothstep(-stepDown * 0.2F, Math.max(2.2F, denomH * 0.12F), y0));
         float flare1 = 1.0F + 0.14F * (1.0F - smoothstep(-stepDown * 0.2F, Math.max(2.2F, denomH * 0.12F), y1));
         float rad0 = (rBot + (rTop - rBot) * f0) * flare0;
         float rad1 = (rBot + (rTop - rBot) * f1) * flare1;

         // 末端羽化：防止浮空岛/悬崖下 stepDown 最底端 0.75m 出现突兀硬截断
         float botFade0 = smoothstep(botRelY, botRelY + Math.min(0.85F, stepDown * 0.35F), y0);
         float botFade1 = smoothstep(botRelY, botRelY + Math.min(0.85F, stepDown * 0.35F), y1);
         float topFade0 = featherTop ? (1.0F - smoothstep(topRelY - Math.min(3.5F, spanY * 0.14F), topRelY, y0)) : 1.0F;
         float topFade1 = featherTop ? (1.0F - smoothstep(topRelY - Math.min(3.5F, spanY * 0.14F), topRelY, y1)) : 1.0F;
         int uv2x0 = Math.round(clamp01(botFade0 * topFade0) * 30000.0F);
         int uv2x1 = Math.round(clamp01(botFade1 * topFade1) * 30000.0F);
         int uv2y = Math.round(clamp01(uv2yNorm) * 30000.0F);

         for (int i = 0; i < radialSegs; i++) {
            float u0 = i / (float)radialSegs;
            float u1 = (i + 1) / (float)radialSegs;
            double a0 = u0 * Math.PI * 2.0;
            double a1 = u1 * Math.PI * 2.0;
            float cos0 = (float)Math.cos(a0);
            float sin0 = (float)Math.sin(a0);
            float cos1 = (float)Math.cos(a1);
            float sin1 = (float)Math.sin(a1);

            this.tmpN0.set(cos0, 0.0F, sin0);
            this.tmpN1.set(cos1, 0.0F, sin1);

            this.tmpA.set(base.x + cos0 * rad0, base.y + y0, base.z + sin0 * rad0); // b0
            this.tmpB.set(base.x + cos1 * rad0, base.y + y0, base.z + sin1 * rad0); // b1
            this.tmpC.set(base.x + cos0 * rad1, base.y + y1, base.z + sin0 * rad1); // t0
            this.tmpD.set(base.x + cos1 * rad1, base.y + y1, base.z + sin1 * rad1); // t1

            // 三角形 1：(b0, t0, b1) → 严格外法线 CCW
            putVertex(builder, this.tmpA, cR, cG, cB, cA, u0, along0, partType, uv2x0, uv2y, this.tmpN0);
            putVertex(builder, this.tmpC, cR, cG, cB, cA, u0, along1, partType, uv2x1, uv2y, this.tmpN0);
            putVertex(builder, this.tmpB, cR, cG, cB, cA, u1, along0, partType, uv2x0, uv2y, this.tmpN1);

            // 三角形 2：(t0, t1, b1) → 严格外法线 CCW
            putVertex(builder, this.tmpC, cR, cG, cB, cA, u0, along1, partType, uv2x1, uv2y, this.tmpN0);
            putVertex(builder, this.tmpD, cR, cG, cB, cA, u1, along1, partType, uv2x1, uv2y, this.tmpN1);
            putVertex(builder, this.tmpB, cR, cG, cB, cA, u1, along0, partType, uv2x0, uv2y, this.tmpN1);
            verts += 6;
         }
      }
      return verts;
   }

   /** 提交一条沿柱面高速旋绕的面向相机 3D 螺旋能量带（绝不因侧视扁平化消失）。 */
   private int emitSpiralRibbon(
      BufferBuilder builder,
      FxFrame frame,
      Vec3 groundPos,
      float topRelY,
      float botRelY,
      float baseOrbitR,
      float turns,
      float phaseAngle,
      float halfWidth,
      int segments,
      float cR, float cG, float cB, float cA,
      float ribbonMetaX
   ) {
      Vector3f base = frame.rel(groundPos);
      int uv2x = Math.round(clamp01(ribbonMetaX) * 30000.0F);
      int verts = 0;

      Vector3f prevL = new Vector3f();
      Vector3f prevR = new Vector3f();
      Vector3f prevN = new Vector3f();
      Vector3f curL = new Vector3f();
      Vector3f curR = new Vector3f();
      Vector3f curN = new Vector3f();

      for (int s = 0; s <= segments; s++) {
         float v = s / (float)segments; // 0=顶 → 1=底
         float y = topRelY + (botRelY - topRelY) * v;
         // 柱底附近外张呈漏斗喷涌态
         float rad = baseOrbitR * (1.0F + 0.34F * (v * v * v));
         double ang = phaseAngle + v * turns * Math.PI * 2.0;
         float cosA = (float)Math.cos(ang);
         float sinA = (float)Math.sin(ang);

         this.tmpMid.set(base.x + cosA * rad, base.y + y, base.z + sinA * rad);

         // 螺旋切向导数（确保任意视角公告板展开稳定不拧麻花）
         float dAng = (float)(turns * Math.PI * 2.0);
         this.tmpAxis.set(-sinA * rad * dAng, botRelY - topRelY, cosA * rad * dAng);
         if (this.tmpAxis.lengthSquared() < 1.0E-6F) {
            this.tmpAxis.set(0.0F, -1.0F, 0.0F);
         } else {
            this.tmpAxis.normalize();
         }

         this.tmpToCam.set(-this.tmpMid.x, -this.tmpMid.y, -this.tmpMid.z);
         if (this.tmpToCam.lengthSquared() < 1.0E-6F) {
            this.tmpToCam.set(0.0F, 0.0F, 1.0F);
         } else {
            this.tmpToCam.normalize();
         }

         this.tmpSide.set(this.tmpAxis).cross(this.tmpToCam);
         if (this.tmpSide.lengthSquared() < 1.0E-6F) {
            this.tmpSide.set(cosA, 0.0F, sinA);
         } else {
            this.tmpSide.normalize();
         }

         // 两端微微收尖，中段饱满
         float wScale = (0.55F + 0.45F * (float)Math.sin(v * Math.PI)) * halfWidth;
         this.tmpSide.mul(wScale);

         curL.set(this.tmpMid).sub(this.tmpSide);
         curR.set(this.tmpMid).add(this.tmpSide);
         curN.set(this.tmpToCam);

         if (s > 0) {
            float vPrev = (s - 1) / (float)segments;
            putVertex(builder, prevL, cR, cG, cB, cA, 0.0F, vPrev, 1, uv2x, 0, prevN);
            putVertex(builder, prevR, cR, cG, cB, cA, 1.0F, vPrev, 1, uv2x, 0, prevN);
            putVertex(builder, curR,  cR, cG, cB, cA, 1.0F, v,     1, uv2x, 0, curN);

            putVertex(builder, prevL, cR, cG, cB, cA, 0.0F, vPrev, 1, uv2x, 0, prevN);
            putVertex(builder, curR,  cR, cG, cB, cA, 1.0F, v,     1, uv2x, 0, curN);
            putVertex(builder, curL,  cR, cG, cB, cA, 0.0F, v,     1, uv2x, 0, curN);
            verts += 6;
         }

         prevL.set(curL);
         prevR.set(curR);
         prevN.set(curN);
      }
      return verts;
   }

   /** 提交一层绕柱旋转的中空全息条码扫描壳（Part 2）。 */
   private int emitBarcodeShell(
      BufferBuilder builder,
      FxFrame frame,
      Vec3 groundPos,
      float yBot,
      float yTop,
      float radius,
      int radialSegs,
      float spinRad,
      float cR, float cG, float cB, float cA,
      float layerNorm,
      float spinDirFlag
   ) {
      Vector3f base = frame.rel(groundPos);
      int uv2x = Math.round(clamp01(layerNorm) * 30000.0F);
      int uv2y = Math.round(clamp01(spinDirFlag) * 30000.0F);
      int verts = 0;

      for (int i = 0; i < radialSegs; i++) {
         float u0 = i / (float)radialSegs;
         float u1 = (i + 1) / (float)radialSegs;
         double a0 = u0 * Math.PI * 2.0 + spinRad;
         double a1 = u1 * Math.PI * 2.0 + spinRad;
         float cos0 = (float)Math.cos(a0);
         float sin0 = (float)Math.sin(a0);
         float cos1 = (float)Math.cos(a1);
         float sin1 = (float)Math.sin(a1);

         this.tmpN0.set(cos0, 0.0F, sin0);
         this.tmpN1.set(cos1, 0.0F, sin1);

         this.tmpA.set(base.x + cos0 * radius, base.y + yBot, base.z + sin0 * radius);
         this.tmpB.set(base.x + cos1 * radius, base.y + yBot, base.z + sin1 * radius);
         this.tmpC.set(base.x + cos0 * radius, base.y + yTop, base.z + sin0 * radius);
         this.tmpD.set(base.x + cos1 * radius, base.y + yTop, base.z + sin1 * radius);

         putVertex(builder, this.tmpA, cR, cG, cB, cA, u0, 0.0F, 2, uv2x, uv2y, this.tmpN0);
         putVertex(builder, this.tmpC, cR, cG, cB, cA, u0, 1.0F, 2, uv2x, uv2y, this.tmpN0);
         putVertex(builder, this.tmpB, cR, cG, cB, cA, u1, 0.0F, 2, uv2x, uv2y, this.tmpN1);

         putVertex(builder, this.tmpC, cR, cG, cB, cA, u0, 1.0F, 2, uv2x, uv2y, this.tmpN0);
         putVertex(builder, this.tmpD, cR, cG, cB, cA, u1, 1.0F, 2, uv2x, uv2y, this.tmpN1);
         putVertex(builder, this.tmpB, cR, cG, cB, cA, u1, 0.0F, 2, uv2x, uv2y, this.tmpN1);
         verts += 6;
      }
      return verts;
   }

   /** 提交面向相机水平方向对齐的 Y 轴柱面公告板翼面（Part 3：左蓝图 / 右光谱标尺，仰视绝不翻倒）。 */
   private int emitCylindricalWingQuad(
      BufferBuilder builder,
      FxFrame frame,
      Vec3 groundPos,
      float centerRelY,
      float signedRightOffset,
      float halfW,
      float halfH,
      float cR, float cG, float cB, float cA,
      float wingSideMeta
   ) {
      Vector3f base = frame.rel(groundPos);
      // 水平从落点指向相机（-base.x, 0, -base.z），保证板面正立面对玩家
      float fx = -base.x;
      float fz = -base.z;
      float fLen = (float)Math.hypot(fx, fz);
      if (fLen < 1.0E-4F) {
         fx = 0.0F;
         fz = 1.0F;
      } else {
         fx /= fLen;
         fz /= fLen;
      }
      // 玩家屏幕右向（worldUp × forward = (0,1,0) × (fx,0,fz) = (fz, 0, -fx)）
      float rx = fz;
      float rz = -fx;

      float cx = base.x + rx * signedRightOffset;
      float cy = base.y + centerRelY;
      float cz = base.z + rz * signedRightOffset;

      this.tmpN0.set(fx, 0.0F, fz);
      this.tmpA.set(cx - rx * halfW, cy - halfH, cz - rz * halfW); // 左下
      this.tmpB.set(cx + rx * halfW, cy - halfH, cz + rz * halfW); // 右下
      this.tmpC.set(cx + rx * halfW, cy + halfH, cz + rz * halfW); // 右上
      this.tmpD.set(cx - rx * halfW, cy + halfH, cz - rz * halfW); // 左上

      int uv2x = Math.round(clamp01(wingSideMeta) * 30000.0F);
      putVertex(builder, this.tmpA, cR, cG, cB, cA, 0.0F, 0.0F, 3, uv2x, 0, this.tmpN0);
      putVertex(builder, this.tmpB, cR, cG, cB, cA, 1.0F, 0.0F, 3, uv2x, 0, this.tmpN0);
      putVertex(builder, this.tmpC, cR, cG, cB, cA, 1.0F, 1.0F, 3, uv2x, 0, this.tmpN0);

      putVertex(builder, this.tmpA, cR, cG, cB, cA, 0.0F, 0.0F, 3, uv2x, 0, this.tmpN0);
      putVertex(builder, this.tmpC, cR, cG, cB, cA, 1.0F, 1.0F, 3, uv2x, 0, this.tmpN0);
      putVertex(builder, this.tmpD, cR, cG, cB, cA, 0.0F, 1.0F, 3, uv2x, 0, this.tmpN0);
      return 6;
   }

   /** 提交贯地底部水平星穹冲击激波环（Part 4）。 */
   private int emitGroundShockRing(
      BufferBuilder builder,
      FxFrame frame,
      Vec3 groundPos,
      float baseRelY,
      float innerR,
      float outerR,
      float outerRiseY,
      float cR, float cG, float cB, float cA
   ) {
      final int segs = 36;
      Vector3f base = frame.rel(groundPos);
      this.tmpN0.set(0.0F, 1.0F, 0.0F);
      int verts = 0;

      for (int i = 0; i < segs; i++) {
         float u0 = i / (float)segs;
         float u1 = (i + 1) / (float)segs;
         double a0 = u0 * Math.PI * 2.0;
         double a1 = u1 * Math.PI * 2.0;
         float c0 = (float)Math.cos(a0);
         float s0 = (float)Math.sin(a0);
         float c1 = (float)Math.cos(a1);
         float s1 = (float)Math.sin(a1);

         this.tmpA.set(base.x + c0 * innerR, base.y + baseRelY, base.z + s0 * innerR);
         this.tmpB.set(base.x + c1 * innerR, base.y + baseRelY, base.z + s1 * innerR);
         this.tmpC.set(base.x + c0 * outerR, base.y + baseRelY + outerRiseY, base.z + s0 * outerR);
         this.tmpD.set(base.x + c1 * outerR, base.y + baseRelY + outerRiseY, base.z + s1 * outerR);

         putVertex(builder, this.tmpA, cR, cG, cB, cA, u0, 0.0F, 4, 0, 0, this.tmpN0);
         putVertex(builder, this.tmpC, cR, cG, cB, cA, u0, 1.0F, 4, 0, 0, this.tmpN0);
         putVertex(builder, this.tmpD, cR, cG, cB, cA, u1, 1.0F, 4, 0, 0, this.tmpN0);

         putVertex(builder, this.tmpA, cR, cG, cB, cA, u0, 0.0F, 4, 0, 0, this.tmpN0);
         putVertex(builder, this.tmpD, cR, cG, cB, cA, u1, 1.0F, 4, 0, 0, this.tmpN0);
         putVertex(builder, this.tmpB, cR, cG, cB, cA, u1, 0.0F, 4, 0, 0, this.tmpN0);
         verts += 6;
      }
      return verts;
   }

   /** 安全将 {@link BufferBuilder.RenderedBuffer} 上传到动态 {@link VertexBuffer}。 */
   static VertexBuffer uploadToDynamicVbo(@Nullable VertexBuffer existing, BufferBuilder.RenderedBuffer rendered) {
      VertexBuffer vbo = existing != null ? existing : new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      vbo.bind();
      vbo.upload(rendered);
      VertexBuffer.unbind();
      return vbo;
   }

   private static void putVertex(
      BufferBuilder builder,
      Vector3f pos,
      float r, float g, float b, float a,
      float u, float v,
      int partType,
      int uv2x, int uv2y,
      Vector3f normal
   ) {
      builder.vertex(pos.x, pos.y, pos.z)
         .color(clamp01(r), clamp01(g), clamp01(b), clamp01(a))
         .uv(u, v)
         .overlayCoords(partType & 15, 0)
         .uv2(Math.max(0, Math.min(30000, uv2x)), Math.max(0, Math.min(30000, uv2y)))
         .normal(normal.x, normal.y, normal.z)
         .endVertex();
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   private static float smoothstep(float edge0, float edge1, float x) {
      if (Math.abs(edge1 - edge0) < 1.0E-5F) {
         return x >= edge1 ? 1.0F : 0.0F;
      }
      float t = clamp01((x - edge0) / (edge1 - edge0));
      return t * t * (3.0F - 2.0F * t);
   }
}
