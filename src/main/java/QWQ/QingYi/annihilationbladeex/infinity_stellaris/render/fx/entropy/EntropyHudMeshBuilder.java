package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.entropy;

import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render.network.FxEventPacket;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineEffect;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.EngineManager;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationbladeex.render_engine.particles.RibbonParticles;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import it.unimi.dsi.fastutil.ints.Int2ObjectLinkedOpenHashMap;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * SE 1「熵增蚀解」陀螺收缩环与开尔文科学计数法全息标尺动态合批网格渲染器（自 {@link EntropyStackFx} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class EntropyHudMeshBuilder {
   private EntropyHudMeshBuilder() {
   }

   static boolean renderCustomBody(EntropyStackFx self, FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = EngineShaders.entropyHudBody;
      if (shader == null || self.targets.isEmpty()) {
         return false;
      }
      ensureFrameBuilt(self, frame, ctx);
      if (self.sharedVbo == null || self.uploadedVerts <= 0) {
         return false;
      }

      // 读共享 D24 深度但不写 D24（确保实体星晶/浑天仪可正确遮挡后方全息，同时半透柔晕绝不自遮挡）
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

      bindHudUniforms(shader, frame, ctx, false);
      self.sharedVbo.bind();
      shader.apply();
      try {
         self.sharedVbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   static boolean renderCustomHdr(EntropyStackFx self, FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = EngineShaders.entropyHudHdr;
      if (shader == null || self.targets.isEmpty()) {
         return false;
      }
      ensureFrameBuilt(self, frame, ctx);
      if (self.sharedVbo == null || self.uploadedVerts <= 0) {
         return false;
      }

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

      bindHudUniforms(shader, frame, ctx, true);
      self.sharedVbo.bind();
      shader.apply();
      try {
         self.sharedVbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   private static void bindHudUniforms(
      ShaderInstance shader,
      FxFrame frame,
      EnginePipeline.RenderContext ctx,
      boolean hdrPass
   ) {
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("HudParams").set(hdrPass ? 1.0F : 0.0F, 1.0F, hdrPass ? 0.00022F : 0.0F, 0.0F);
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);
   }

   private static void ensureFrameBuilt(EntropyStackFx self, FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (self.builtFrameId == ctx.frameCounter()) {
         return;
      }
      self.builtFrameId = ctx.frameCounter();
      self.abortIfBuilding();
      self.builder = new BufferBuilder(self.byteBuffer, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      self.building = true;

      float pt = frame.partialTick;
      Vector3f camRight = new Vector3f(frame.left).negate();
      Vector3f camUp = new Vector3f(frame.up);
      Vector3f panelNormal = new Vector3f(camRight).cross(camUp);
      if (panelNormal.lengthSquared() > 1.0E-6F) {
         panelNormal.normalize();
      } else {
         panelNormal.set(0.0F, 0.0F, 1.0F);
      }

      for (EntropyStackFx.TargetEntry e : self.targets.values()) {
         float fadeIn = e.zeroLocked ? 1.0F : Mth.clamp((e.ageTicks + pt) / 4.0F, 0.0F, 1.0F);
         float fadeOut;
         float lockScaleMod = 1.0F;
         float tremorAmp = 0.0F;
         if (e.zeroLocked) {
            float lt = e.zeroLockTicks + pt;
            if (lt <= EntropyStackFx.ZERO_LOCK_HOLD_TICKS) {
               float holdP = Mth.clamp(lt / (float)EntropyStackFx.ZERO_LOCK_HOLD_TICKS, 0.0F, 1.0F);
               // 0~6t 急速收紧陀螺环至 0.72× 并伴高频低温微颤
               lockScaleMod = Mth.lerp(holdP * holdP, 1.0F, 0.72F);
               tremorAmp = 0.024F * holdP;
               fadeOut = 1.0F;
            } else {
               float shatterP = Mth.clamp((lt - EntropyStackFx.ZERO_LOCK_HOLD_TICKS) / (float)Math.max(1, EntropyStackFx.ZERO_LOCK_TOTAL_TICKS - EntropyStackFx.ZERO_LOCK_HOLD_TICKS), 0.0F, 1.0F);
               // 6~8t 与心脏爆裂同步向外炸开碎散消退
               lockScaleMod = Mth.lerp(shatterP, 0.74F, 1.42F);
               fadeOut = 1.0F - shatterP;
            }
         } else {
            fadeOut = e.fadingOut ? (1.0F - Mth.clamp((e.fadeTicks + pt) / (float)EntropyStackFx.FADE_OUT_TICKS, 0.0F, 1.0F)) : 1.0F;
         }
         float alpha = fadeIn * fadeOut * fadeOut;
         if (alpha <= 0.004F) {
            continue;
         }

         double fx = Mth.lerp(pt, e.prevFeetPos.x, e.feetPos.x);
         double fy = Mth.lerp(pt, e.prevFeetPos.y, e.feetPos.y);
         double fz = Mth.lerp(pt, e.prevFeetPos.z, e.feetPos.z);

         float tremorX = tremorAmp > 0.0F ? (float)Math.sin(frame.time * 135.0F + e.seed01 * 17.0F) * tremorAmp : 0.0F;
         float tremorY = tremorAmp > 0.0F ? (float)Math.cos(frame.time * 162.0F + e.seed01 * 29.0F) * tremorAmp * 0.65F : 0.0F;
         float tremorZ = tremorAmp > 0.0F ? (float)Math.sin(frame.time * 148.0F + e.seed01 * 43.0F) * tremorAmp : 0.0F;

         float relX = (float)(fx - frame.camera.x) + tremorX;
         float relY = (float)(fy - frame.camera.y) + tremorY;
         float relZ = (float)(fz - frame.camera.z) + tremorZ;

         float bodyRadius = Math.max(0.42F, e.width * 0.62F);
         float centerY = relY + e.height * 0.54F;
         float camDist = (float)Math.sqrt(relX * relX + centerY * centerY + relZ * relZ);
         if (camDist > 135.0F) {
            continue;
         }

         float ratio = e.zeroLocked ? 1.0F : e.ratio();
         float hitPulse = Mth.lerp(pt, e.prevHitPulse, e.hitPulse);
         boolean zeroLocked = e.zeroLocked || e.marks >= e.maxMarks;
         float isCrit = (zeroLocked || e.marks >= Math.max(1, e.maxMarks - 1)) ? 1.0F : 0.0F;
         float log10K = zeroLocked ? -2.0F : Mth.lerp(pt, e.prevDisplayLog10K, e.displayLog10K);
         float spinA = Mth.lerp(pt, e.prevSpinA, e.spinA);
         float spinB = Mth.lerp(pt, e.prevSpinB, e.spinB);

         // 随熵增收紧陀螺环半径（1.18 → 0.84），满层锁死期再压紧至 0.72×，爆发瞬外弹碎散
         float tighten = (Mth.lerp(ratio, 1.18F, 0.84F) + hitPulse * 0.08F) * lockScaleMod;
         float ringRadiusA = (bodyRadius * 1.48F + 0.30F) * tighten * e.visualScale;
         float ringRadiusB = (bodyRadius * 1.82F + 0.36F) * tighten * e.visualScale;
         float groundRadius = (bodyRadius * 1.38F + 0.22F) * (e.zeroLocked ? lockScaleMod : 1.0F) * e.visualScale;

         int logPacked = packLog10Kelvin(log10K);
         int zeroBit = zeroLocked ? 16 : 0;
         int seedPacked = Mth.clamp(Math.round(e.seed01 * 30000.0F), 0, 30000);
         int marksPacked = (Math.min(63, e.marks) & 63) | ((Math.min(63, e.maxMarks) & 63) << 6);

         // 1. Part 0: 内倾 3D 陀螺仪 72 刻度收缩环（倾角 +26° + 随 seed 定向偏航）
         float yawA = e.seed01 * Mth.TWO_PI + frame.time * 0.14F * (1.0F - 0.65F * ratio);
         emitTiltedPlaneQuad(self, 
            relX, centerY, relZ,
            ringRadiusA, ringRadiusA,
            0.46F, yawA,
            ratio, hitPulse, isCrit, alpha,
            0 | zeroBit, logPacked, packAngle(spinA), seedPacked
         );

         // 2. Part 1: 外倾反旋 3D 轨道游标环（倾角 -24° + 正交偏航）
         float yawB = yawA + 1.5707964F;
         emitTiltedPlaneQuad(self, 
            relX, centerY, relZ,
            ringRadiusB, ringRadiusB,
            -0.42F, yawB,
            ratio, hitPulse, isCrit, alpha * 0.92F,
            1 | zeroBit, logPacked, packAngle(spinB), seedPacked
         );

         // 3. Part 3: 脚底低温测距微环（贴地 +0.06m 零穿模）
         emitHorizontalQuad(self, 
            relX, relY + 0.06F, relZ,
            groundRadius,
            ratio, hitPulse, isCrit, alpha * 0.88F,
            3 | zeroBit, logPacked, packAngle(spinA * 0.5F), seedPacked
         );

         // 4. Part 2: 面向相机斜切六边形科学计数法开尔文读数面板（稳锚目标上肩外侧，绝不遮挡面部剪影）
         float distScale = Mth.clamp(0.36F + camDist * 0.022F, 0.36F, 1.32F) * e.visualScale;
         float panelHalfH = 0.28F * distScale;
         float panelHalfW = panelHalfH * 2.50F;
         float sideOffset = bodyRadius * 1.15F + panelHalfW * 0.72F + 0.12F;
         float upOffset = e.height * 0.80F + panelHalfH * 0.25F;

         float px = relX + camRight.x * sideOffset + camUp.x * upOffset;
         float py = relY + upOffset + camRight.y * sideOffset;
         float pz = relZ + camRight.z * sideOffset + camUp.z * upOffset;

         emitOrientedQuad(self, 
            px, py, pz,
            camRight.x * panelHalfW, camRight.y * panelHalfW, camRight.z * panelHalfW,
            camUp.x * panelHalfH, camUp.y * panelHalfH, camUp.z * panelHalfH,
            panelNormal.x, panelNormal.y, panelNormal.z,
            ratio, hitPulse, isCrit, alpha,
            2 | zeroBit, logPacked, packAngle(spinA), marksPacked
         );
      }

      self.building = false;
      MeshData rendered = self.builder != null ? self.builder.build() : null;
      self.builder = null;
      if (rendered == null) {
         self.uploadedVerts = 0;
         return;
      }
      int count = rendered.drawState().vertexCount();
      if (count <= 0) {
         rendered.close();
         self.uploadedVerts = 0;
         return;
      }
      if (self.sharedVbo == null) {
         self.sharedVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      self.sharedVbo.bind();
      // VertexBuffer#upload 内部自带 release，禁止外部再次 release
      self.sharedVbo.upload(rendered);
      VertexBuffer.unbind();
      self.uploadedVerts = count;
   }

   private static void emitTiltedPlaneQuad(EntropyStackFx self, 
      float cx, float cy, float cz,
      float halfW, float halfH,
      float tiltRad, float yawRad,
      float r, float g, float b, float a,
      int uv1u, int uv1v, int uv2u, int uv2v
   ) {
      float cyaw = (float)Math.cos(yawRad);
      float syaw = (float)Math.sin(yawRad);
      float ct = (float)Math.cos(tiltRad);
      float st = (float)Math.sin(tiltRad);

      // 局部基底：U 沿水平偏航轴，V 绕 U 倾斜 tiltRad，N 与 U/V 正交
      float ux = cyaw, uy = 0.0F, uz = syaw;
      float vx = -syaw * ct, vy = st, vz = cyaw * ct;
      float nx = syaw * st, ny = ct, nz = -cyaw * st;

      emitOrientedQuad(self, 
         cx, cy, cz,
         ux * halfW, uy * halfW, uz * halfW,
         vx * halfH, vy * halfH, vz * halfH,
         nx, ny, nz,
         r, g, b, a,
         uv1u, uv1v, uv2u, uv2v
      );
   }

   private static void emitHorizontalQuad(EntropyStackFx self, 
      float cx, float cy, float cz,
      float halfR,
      float r, float g, float b, float a,
      int uv1u, int uv1v, int uv2u, int uv2v
   ) {
      emitOrientedQuad(self, 
         cx, cy, cz,
         halfR, 0.0F, 0.0F,
         0.0F, 0.0F, halfR,
         0.0F, 1.0F, 0.0F,
         r, g, b, a,
         uv1u, uv1v, uv2u, uv2v
      );
   }

   private static void emitOrientedQuad(EntropyStackFx self, 
      float cx, float cy, float cz,
      float rx, float ry, float rz,
      float ux, float uy, float uz,
      float nx, float ny, float nz,
      float r, float g, float b, float a,
      int uv1u, int uv1v, int uv2u, int uv2v
   ) {
      float x0 = cx - rx - ux, y0 = cy - ry - uy, z0 = cz - rz - uz;
      float x1 = cx + rx - ux, y1 = cy + ry - uy, z1 = cz + rz - uz;
      float x2 = cx + rx + ux, y2 = cy + ry + uy, z2 = cz + rz + uz;
      float x3 = cx - rx + ux, y3 = cy - ry + uy, z3 = cz - rz + uz;

      putVert(self, x0, y0, z0, r, g, b, a, 0.0F, 0.0F, uv1u, uv1v, uv2u, uv2v, nx, ny, nz);
      putVert(self, x1, y1, z1, r, g, b, a, 1.0F, 0.0F, uv1u, uv1v, uv2u, uv2v, nx, ny, nz);
      putVert(self, x2, y2, z2, r, g, b, a, 1.0F, 1.0F, uv1u, uv1v, uv2u, uv2v, nx, ny, nz);

      putVert(self, x0, y0, z0, r, g, b, a, 0.0F, 0.0F, uv1u, uv1v, uv2u, uv2v, nx, ny, nz);
      putVert(self, x2, y2, z2, r, g, b, a, 1.0F, 1.0F, uv1u, uv1v, uv2u, uv2v, nx, ny, nz);
      putVert(self, x3, y3, z3, r, g, b, a, 0.0F, 1.0F, uv1u, uv1v, uv2u, uv2v, nx, ny, nz);
   }

   private static void putVert(EntropyStackFx self, 
      float x, float y, float z,
      float r, float g, float b, float a,
      float u, float v,
      int uv1u, int uv1v, int uv2u, int uv2v,
      float nx, float ny, float nz
   ) {
      self.builder
         .addVertex(x, y, z)
         .setColor(r, g, b, Mth.clamp(a, 0.0F, 1.0F))
         .setUv(u, v)
         .setUv1(uv1u, uv1v)
         .setUv2(uv2u, uv2v)
         .setNormal(nx, ny, nz);
   }

   private static int packLog10Kelvin(float log10K) {
      float norm = Mth.clamp((log10K + 2.0F) * 0.1F, 0.0F, 1.0F);
      return Mth.clamp(Math.round(norm * 30000.0F), 0, 30000);
   }

   private static int packAngle(float rad) {
      float turns = rad / Mth.TWO_PI;
      float frac = turns - (float)Math.floor(turns);
      return Mth.clamp(Math.round(frac * 30000.0F), 0, 30000);
   }
}
