package QWQ.QingYi.annihilationblade.stellaris.fx.gamma_burst;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.render.network.FxEventPacket;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.debug.StellarisDiagnosticProfiler;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisCloudSuppression;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisEffect;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPass;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.engine.target.StellarisReliefArray;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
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
 * SE 3「伽马霆爆」先导校准激光、能量弹、星芒与凝结激波环动态网格构建器（Step 9.2 自 {@link GammaBurstFx} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class GammaBurstPrecursorMesh {
   private GammaBurstPrecursorMesh() {
   }

   static void rebuildPrecursorMesh(GammaBurstFx fx, FxFrame frame) {
      float t = fx.age(frame.partialTick);
      float warn = fx.spec.warningTicks();
      float beamEnd = warn + fx.spec.beamTicks();
      float cancel = fx.cancelAlpha(frame.partialTick);
      if (cancel <= 0.002F || t > beamEnd + 6.0F) {
         fx.precursorVertexCount = 0;
         return;
      }

      BufferBuilder builder = Tesselator.getInstance().getBuilder();
      builder.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int verts = 0;

      Vec3 g = fx.spec.groundPos();
      float warnProg = GammaBurstFx.clamp01(t / Math.max(1.0F, warn));
      float surge = GammaBurstFx.smoothstep(0.62F, 1.0F, warnProg);
      float topArrayY = fx.layout.arrayRelY()[0];
      float botArrayY = fx.layout.arrayRelY()[fx.layout.arrayLayerCount() - 1];

      // ── 1. 天顶极细激光校准标线（0 ~ warningTicks + 1.5t，由高空主阵笔直贯地） ──
      if (t <= warn + 1.5F) {
         float lineAlpha = GammaBurstFx.smoothstep(0.0F, 0.14F, warnProg)
            * (t > warn ? (1.0F - GammaBurstFx.clamp01((t - warn) / 1.5F)) : 1.0F) * cancel;
         if (lineAlpha > 0.004F) {
            Vec3 top = new Vec3(g.x, g.y + topArrayY + 1.2, g.z);
            Vec3 bot = new Vec3(g.x, g.y + 0.05, g.z);
            // 距相机自适应半宽（保证 60 格远看仍不断线）
            float dist = (float)g.distanceTo(frame.camera);
            float halfW = Math.max(0.14F, dist * 0.0052F) * (1.0F + 0.45F * surge);
            verts += emitBillboardRibbon(builder, frame, top, bot, halfW, warnProg, surge, fx.seed01, lineAlpha, 0, 0, 0);
         }
      }

      // ── 2. 9~12t（或慢赏模式最后 25% 预警期）白热先导能量弹 + 阵列中心 8 芒星芒 + 3 层凝结激波环 ──
      float dropStart = fx.spec.showcaseSlow() ? (warn * 0.72F) : Math.max(2.0F, warn - 3.4F);
      float dropDur = Math.max(2.5F, warn - dropStart);
      if (t >= dropStart && t <= warn + 4.5F) {
         float dropT = GammaBurstFx.clamp01((t - dropStart) / dropDur);
         // 阵列中心 8 芒光学星芒（在先导离弦瞬间爆发，持续 ~5t）
         float glintProg = GammaBurstFx.clamp01((t - dropStart) / Math.max(4.0F, dropDur * 1.15F));
         float glintAlpha = (float)Math.sin(glintProg * Math.PI) * cancel;
         if (glintAlpha > 0.005F) {
            Vec3 muzzle = new Vec3(g.x, g.y + botArrayY - 0.8 * fx.layout.ceilingScale(), g.z);
            float glintHalf = (2.6F + 2.4F * (float)Math.sin(glintProg * Math.PI)) * fx.layout.ceilingScale();
            verts += emitCameraBillboardQuad(builder, frame, muzzle, glintHalf, glintProg, 1.0F, fx.seed01, glintAlpha, 2);
         }

         // 白热先导能量弹（二次加速高速轰坠落点）
         if (t <= warn + 1.2F) {
            float accel = dropT * dropT;
            double startY = g.y + botArrayY;
            double endY = g.y + 0.15;
            double headY = startY + (endY - startY) * accel;
            double tailLen = Math.min(Math.max(4.5, (startY - endY) * 0.48), Math.max(2.4, (startY - headY) + 1.8));
            double tailY = Math.min(startY + 1.5, headY + tailLen);
            float boltAlpha = GammaBurstFx.smoothstep(0.0F, 0.12F, dropT) * (t > warn ? (1.0F - GammaBurstFx.clamp01((t - warn) / 1.2F)) : 1.0F) * cancel;
            if (boltAlpha > 0.005F) {
               float boltHalfW = Math.max(0.42F, fx.spec.radius() * 0.14F) * fx.layout.ceilingScale();
               verts += emitBillboardRibbon(
                  builder, frame,
                  new Vec3(g.x, tailY, g.z),
                  new Vec3(g.x, headY, g.z),
                  boltHalfW, dropT, 1.0F, fx.seed01, boltAlpha, 1, 0, 0
               );
            }
         }

         // 3 层圆锥凝结激波环（先导击穿每层高度瞬间撑开消散）
         for (int rIdx = 0; rIdx < 3; rIdx++) {
            float ringRelY = fx.layout.condensationRelY()[rIdx];
            float heightFrac = GammaBurstFx.clamp01(1.0F - ringRelY / Math.max(1.5F, botArrayY));
            float triggerT = dropStart + dropDur * (float)Math.sqrt(heightFrac);
            float ringAge = (t - triggerT) / 4.2F;
            if (ringAge > 0.0F && ringAge < 1.0F) {
               float ringAlpha = (1.0F - GammaBurstFx.smoothstep(0.32F, 1.0F, ringAge)) * GammaBurstFx.smoothstep(0.0F, 0.12F, ringAge) * cancel;
               float baseRad = fx.layout.condensationRadius()[rIdx];
               float innerR = baseRad * (0.28F + 0.56F * ringAge);
               float outerR = innerR + baseRad * (0.48F + 0.35F * ringAge);
               float coneSlope = 0.55F * fx.layout.ceilingScale();
               verts += emitCondensationConeRing(
                  builder, frame,
                  new Vec3(g.x, g.y + ringRelY, g.z),
                  innerR, outerR, coneSlope,
                  ringAge, surge, GammaBurstPattern.hash01(fx.spec.seed(), 700 + rIdx),
                  ringAlpha
               );
            }
         }
      }

      // ── 3. 露天星海裂口垂落的克制伴生细星丝（0 ~ beamEnd，作为节奏铺垫绝不抢主镜头） ──
      if (fx.spec.skyOpen() && fx.filaments.length > 0 && t < beamEnd + 4.0F) {
         float baseFade = (t >= beamEnd) ? (1.0F - GammaBurstFx.clamp01((t - beamEnd) / 4.0F)) : 1.0F;
         float camDist = (float)g.distanceTo(frame.camera);
         float silkHalfW = Math.max(0.11F, camDist * 0.0036F);
         for (int i = 0; i < fx.filaments.length; i++) {
            GammaBurstPattern.SatelliteFilament fil = fx.filaments[i];
            float fReveal = GammaBurstFx.clamp01((warnProg - fil.delay01()) / 0.42F);
            if (fReveal <= 0.01F) {
               continue;
            }
            Vec3 curBot = fil.topWorld().lerp(fil.bottomWorld(), fReveal);
            float fAlpha = GammaBurstFx.smoothstep(0.0F, 0.25F, fReveal) * baseFade * 0.72F * cancel;
            int exA = Math.round(GammaBurstFx.clamp01(fil.phase01()) * 30000.0F);
            int exB = Math.round(GammaBurstFx.clamp01(fil.colorMix()) * 30000.0F);
            verts += emitBillboardRibbon(
               builder, frame,
               fil.topWorld(), curBot,
               silkHalfW, fReveal, surge * 0.45F, fil.phase01(),
               fAlpha, 4, exA, exB
            );
         }
      }

      BufferBuilder.RenderedBuffer rendered = builder.endOrDiscardIfEmpty();
      fx.precursorVertexCount = verts;
      if (rendered == null || verts <= 0) {
         if (rendered != null) {
            rendered.release();
         }
         return;
      }
      if (fx.precursorVbo == null) {
         fx.precursorVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      fx.precursorVbo.bind();
      fx.precursorVbo.upload(rendered);
      VertexBuffer.unbind();
   }

   /** 向 NEW_ENTITY 缓冲提交一条面向相机侧向展开的 3D 条带（6 顶点）。 */
   private static int emitBillboardRibbon(
      BufferBuilder builder,
      FxFrame frame,
      Vec3 startWorld,
      Vec3 endWorld,
      float halfWidth,
      float rCol, float gCol, float bCol, float aCol,
      int partType,
      int uv2x, int uv2y
   ) {
      Vector3f a = frame.rel(startWorld);
      Vector3f b = frame.rel(endWorld);
      Vector3f axis = new Vector3f(b).sub(a);
      if (axis.lengthSquared() < 1.0E-6F) {
         return 0;
      }
      axis.normalize();
      Vector3f mid = new Vector3f(a).add(b).mul(0.5F);
      Vector3f toCam = new Vector3f(-mid.x, -mid.y, -mid.z);
      if (toCam.lengthSquared() < 1.0E-6F) {
         toCam.set(0.0F, 0.0F, 1.0F);
      } else {
         toCam.normalize();
      }
      Vector3f side = new Vector3f(axis).cross(toCam);
      if (side.lengthSquared() < 1.0E-6F) {
         side.set(1.0F, 0.0F, 0.0F);
      } else {
         side.normalize();
      }
      side.mul(halfWidth);

      Vector3f aL = new Vector3f(a).sub(side);
      Vector3f aR = new Vector3f(a).add(side);
      Vector3f bL = new Vector3f(b).sub(side);
      Vector3f bR = new Vector3f(b).add(side);

      putVertex(builder, aL, rCol, gCol, bCol, aCol, 0.0F, 0.0F, partType, uv2x, uv2y, toCam);
      putVertex(builder, aR, rCol, gCol, bCol, aCol, 1.0F, 0.0F, partType, uv2x, uv2y, toCam);
      putVertex(builder, bR, rCol, gCol, bCol, aCol, 1.0F, 1.0F, partType, uv2x, uv2y, toCam);

      putVertex(builder, aL, rCol, gCol, bCol, aCol, 0.0F, 0.0F, partType, uv2x, uv2y, toCam);
      putVertex(builder, bR, rCol, gCol, bCol, aCol, 1.0F, 1.0F, partType, uv2x, uv2y, toCam);
      putVertex(builder, bL, rCol, gCol, bCol, aCol, 0.0F, 1.0F, partType, uv2x, uv2y, toCam);
      return 6;
   }

   /** 提交一张严格垂直于相机的公告板四边形（6 顶点），用于阵列中心 8 芒星芒。 */
   private static int emitCameraBillboardQuad(
      BufferBuilder builder,
      FxFrame frame,
      Vec3 centerWorld,
      float halfSize,
      float rCol, float gCol, float bCol, float aCol,
      int partType
   ) {
      Vector3f c = frame.rel(centerWorld);
      Vector3f camRight = new Vector3f(1.0F, 0.0F, 0.0F);
      Vector3f camUp = new Vector3f(0.0F, 1.0F, 0.0F);
      Vector3f camFwd = new Vector3f(0.0F, 0.0F, 1.0F);
      frame.inverseView.transformDirection(camRight).normalize();
      frame.inverseView.transformDirection(camUp).normalize();
      frame.inverseView.transformDirection(camFwd).normalize();

      Vector3f rx = new Vector3f(camRight).mul(halfSize);
      Vector3f uy = new Vector3f(camUp).mul(halfSize);

      Vector3f p00 = new Vector3f(c).sub(rx).sub(uy);
      Vector3f p10 = new Vector3f(c).add(rx).sub(uy);
      Vector3f p11 = new Vector3f(c).add(rx).add(uy);
      Vector3f p01 = new Vector3f(c).sub(rx).add(uy);

      putVertex(builder, p00, rCol, gCol, bCol, aCol, 0.0F, 0.0F, partType, 0, 0, camFwd);
      putVertex(builder, p10, rCol, gCol, bCol, aCol, 1.0F, 0.0F, partType, 0, 0, camFwd);
      putVertex(builder, p11, rCol, gCol, bCol, aCol, 1.0F, 1.0F, partType, 0, 0, camFwd);

      putVertex(builder, p00, rCol, gCol, bCol, aCol, 0.0F, 0.0F, partType, 0, 0, camFwd);
      putVertex(builder, p11, rCol, gCol, bCol, aCol, 1.0F, 1.0F, partType, 0, 0, camFwd);
      putVertex(builder, p01, rCol, gCol, bCol, aCol, 0.0F, 1.0F, partType, 0, 0, camFwd);
      return 6;
   }

   /** 提交一座 32 段 3D 圆锥凝结激波环（外缘略微上翘呈超音速音爆圆锥裙边）。 */
   private static int emitCondensationConeRing(
      BufferBuilder builder,
      FxFrame frame,
      Vec3 centerWorld,
      float innerR,
      float outerR,
      float outerRiseY,
      float ringAge,
      float surge,
      float seed,
      float alpha
   ) {
      final int segs = 32;
      Vector3f c = frame.rel(centerWorld);
      Vector3f up = new Vector3f(0.0F, 1.0F, 0.0F);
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

         Vector3f i0 = new Vector3f(c.x + c0 * innerR, c.y, c.z + s0 * innerR);
         Vector3f i1 = new Vector3f(c.x + c1 * innerR, c.y, c.z + s1 * innerR);
         Vector3f o0 = new Vector3f(c.x + c0 * outerR, c.y + outerRiseY, c.z + s0 * outerR);
         Vector3f o1 = new Vector3f(c.x + c1 * outerR, c.y + outerRiseY, c.z + s1 * outerR);

         putVertex(builder, i0, ringAge, surge, seed, alpha, u0, 0.0F, 3, 0, 0, up);
         putVertex(builder, o0, ringAge, surge, seed, alpha, u0, 1.0F, 3, 0, 0, up);
         putVertex(builder, o1, ringAge, surge, seed, alpha, u1, 1.0F, 3, 0, 0, up);

         putVertex(builder, i0, ringAge, surge, seed, alpha, u0, 0.0F, 3, 0, 0, up);
         putVertex(builder, o1, ringAge, surge, seed, alpha, u1, 1.0F, 3, 0, 0, up);
         putVertex(builder, i1, ringAge, surge, seed, alpha, u1, 0.0F, 3, 0, 0, up);
         verts += 6;
      }
      return verts;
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
         .color(GammaBurstFx.clamp01(r), GammaBurstFx.clamp01(g), GammaBurstFx.clamp01(b), GammaBurstFx.clamp01(a))
         .uv(u, v)
         .overlayCoords(partType & 15, 0)
         .uv2(Math.max(0, Math.min(30000, uv2x)), Math.max(0, Math.min(30000, uv2y)))
         .normal(normal.x, normal.y, normal.z)
         .endVertex();
   }

}
