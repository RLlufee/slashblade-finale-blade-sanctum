package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxGeometry;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.optics.OpticsState;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL13;

/**
 * 永夜引擎 D3 径向气浪冲击环与全引擎 Stage 2b 热浪空气折射管理器。
 * <p>
 * <ul>
 *   <li>维护最多 12 道并发砸地径向冲击波，分别向 Body 层提交暗曜焦尘裙、向 HDR 层提交窄前锋紫金冲击环；</li>
 *   <li>统一向 Stage 2b {@code warpMask}（{@code nf_heat_warp}）合批提交三类空气折射几何：
 *       砸地冲击波气浪环（mode 0）、活跃熔岩坑口上升热浪罩（mode 1）与 D1 龙息/爆发态拍翼热浪壳（mode 2）；</li>
 *   <li>向 {@link OpticsState} 聚合克制的紫金变形水平星芒请求（不改动 FOV）。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallImpactWaves {
   public static final NightfallImpactWaves INSTANCE = new NightfallImpactWaves();

   public static final int MAX_WAVES = 12;
   private static final int MAX_DRAGON_WARPS = 16;
   private static final int RING_SEGMENTS = 32;
   private static final int DOME_SEGMENTS = 18;

   private static final class WaveSlot {
      boolean active;
      Vec3 center = Vec3.ZERO;
      float maxRadius;
      float formState01;
      float intensity;
      int age;
      int maxAge;
      int seedByte;

      float progress(float partialTick) {
         return Mth.clamp((this.age + partialTick) / (float)Math.max(1, this.maxAge), 0.0F, 1.0F);
      }
   }

   private static final class DragonHeatSlot {
      double wx;
      double wy;
      double wz;
      float radius;
      float strength;
      int seedByte;
   }

   private final WaveSlot[] waves = new WaveSlot[MAX_WAVES];
   private final DragonHeatSlot[] dragonWarps = new DragonHeatSlot[MAX_DRAGON_WARPS];
   private int dragonWarpCount;
   private int seedSeq;

   private final BufferBuilder warpBuffer = new BufferBuilder(131072);
   @Nullable private VertexBuffer warpVbo;
   private final Vector3f tmpRel = new Vector3f();
   private final Vector3f tmpU = new Vector3f();
   private final Vector3f tmpV = new Vector3f();
   private final Vector3f tmpBase = new Vector3f();
   private final Vector3f tmpTop = new Vector3f();

   private NightfallImpactWaves() {
      for (int i = 0; i < MAX_WAVES; i++) {
         this.waves[i] = new WaveSlot();
      }
      for (int i = 0; i < MAX_DRAGON_WARPS; i++) {
         this.dragonWarps[i] = new DragonHeatSlot();
      }
   }

   public int activeWaveCount() {
      int n = 0;
      for (WaveSlot w : this.waves) {
         if (w.active) {
            n++;
         }
      }
      return n;
   }

   public boolean hasActiveWork() {
      return this.activeWaveCount() > 0 || !NightfallCraterParallaxPass.INSTANCE.isEmpty() || this.dragonWarpCount > 0;
   }

   public void clear() {
      for (WaveSlot w : this.waves) {
         w.active = false;
      }
      this.dragonWarpCount = 0;
      this.releaseVbo();
   }

   public void releaseVbo() {
      if (this.warpVbo != null) {
         this.warpVbo.close();
         this.warpVbo = null;
      }
   }

   /** 注册一道 D3 砸地瞬态径向气浪冲击波（满额时覆盖最老波次）。 */
   public void spawnImpactWave(Vec3 center, float radius, float formState01, int durationTicks, float intensity) {
      if (center == null || radius <= 0.4F || durationTicks <= 0) {
         return;
      }
      WaveSlot target = null;
      float oldestProgress = -1.0F;
      for (WaveSlot w : this.waves) {
         if (!w.active) {
            target = w;
            break;
         }
         float p = w.progress(0.0F);
         if (p > oldestProgress) {
            oldestProgress = p;
            target = w;
         }
      }
      if (target == null) {
         return;
      }
      target.active = true;
      target.center = center;
      target.maxRadius = Mth.clamp(radius * 1.48F, 2.2F, 34.0F);
      target.formState01 = Mth.clamp(formState01, 0.0F, 1.0F);
      target.intensity = Mth.clamp(intensity, 0.25F, 1.5F);
      target.age = 0;
      target.maxAge = Mth.clamp(durationTicks, 12, 36);
      target.seedByte = (++this.seedSeq * 73) & 255;
   }

   /** 登记本帧 D1 龙息口核或爆发态拍翼热浪壳（每帧渲染完毕后清空）。 */
   public void submitDragonHeatWarp(double wx, double wy, double wz, float radius, float strength, int seedByte) {
      if (this.dragonWarpCount >= MAX_DRAGON_WARPS || radius <= 0.05F || strength <= 0.02F) {
         return;
      }
      DragonHeatSlot s = this.dragonWarps[this.dragonWarpCount++];
      s.wx = wx;
      s.wy = wy;
      s.wz = wz;
      s.radius = Mth.clamp(radius, 0.15F, 3.2F);
      s.strength = Mth.clamp(strength, 0.05F, 1.2F);
      s.seedByte = seedByte & 255;
   }

   public void tick() {
      for (WaveSlot w : this.waves) {
         if (!w.active) {
            continue;
         }
         w.age++;
         if (w.age >= w.maxAge) {
            w.active = false;
         }
      }
   }

   /** Stage 2a Body 层：在冲击波前绘制低矮深黑曜焦尘阴影裙，增强地面反差。 */
   public void renderBody(FxGeometry body, FxFrame frame) {
      int active = this.activeWaveCount();
      if (active <= 0) {
         return;
      }
      float pt = frame.partialTick;
      body.begin(FxGeometry.Style.RING, 1.0F, 0.45F, 0.80F, 0.28F, 0.0F, 0.0F);
      for (WaveSlot w : this.waves) {
         if (!w.active) {
            continue;
         }
         float p = w.progress(pt);
         float ease = 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
         float curR = w.maxRadius * (0.14F + 0.86F * ease);
         float alpha = (1.0F - p) * (1.0F - p) * 0.68F * w.intensity;
         if (alpha <= 0.01F) {
            continue;
         }
         this.tmpRel.set(
            (float)(w.center.x - frame.camera.x),
            (float)(w.center.y + 0.14D - frame.camera.y),
            (float)(w.center.z - frame.camera.z)
         );
         this.tmpU.set(curR, 0.0F, 0.0F);
         this.tmpV.set(0.0F, 0.0F, curR);
         body.quad(this.tmpRel, this.tmpU, this.tmpV, 0.006F, 0.003F, 0.014F, alpha);
      }
      body.end();
   }

   /** Stage 2a HDR 层：绘制砸地瞬间紫金撕裂激波窄前锋与低空扩张气浪冲击锥。 */
   public void renderGeometry(FxGeometry hdr, FxFrame frame) {
      int active = this.activeWaveCount();
      if (active <= 0) {
         return;
      }
      float pt = frame.partialTick;
      // 1. 贴地紫金激波细前锋（窄线宽，深王室紫为主、爆点初瞬带古铜金）
      hdr.begin(FxGeometry.Style.RING, 2.20F, 0.35F, 0.92F, 0.022F, 0.0F, 0.0F);
      for (WaveSlot w : this.waves) {
         if (!w.active) {
            continue;
         }
         float p = w.progress(pt);
         float ease = 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
         float curR = w.maxRadius * (0.16F + 0.84F * ease);
         float alpha = Mth.clamp((1.0F - p) * (1.0F - p) * 0.86F * w.intensity, 0.0F, 1.0F);
         if (alpha <= 0.01F) {
            continue;
         }
         int rgb = NightfallAtmosphereEmitter.pickAccentRgb(w.formState01, p < 0.16F, 0.25F);
         float r = ((rgb >> 16) & 0xFF) / 255.0F;
         float g = ((rgb >> 8) & 0xFF) / 255.0F;
         float b = (rgb & 0xFF) / 255.0F;
         this.tmpRel.set(
            (float)(w.center.x - frame.camera.x),
            (float)(w.center.y + 0.18D - frame.camera.y),
            (float)(w.center.z - frame.camera.z)
         );
         this.tmpU.set(curR, 0.0F, 0.0F);
         this.tmpV.set(0.0F, 0.0F, curR);
         hdr.quad(this.tmpRel, this.tmpU, this.tmpV, r, g, b, alpha);
      }
      hdr.end();

      // 2. 低空扩张喇叭形气浪冲击锥（增强立体空间冲击纵深）
      for (WaveSlot w : this.waves) {
         if (!w.active) {
            continue;
         }
         float p = w.progress(pt);
         if (p > 0.72F) {
            continue;
         }
         float ease = 1.0F - (1.0F - p) * (1.0F - p);
         float baseR = w.maxRadius * (0.18F + 0.62F * ease);
         float topR = baseR * 1.24F;
         float height = 0.55F + 1.15F * (1.0F - p * 0.5F);
         float alpha = (1.0F - p / 0.72F);
         alpha = alpha * alpha * 0.62F * w.intensity;
         int rgb = NightfallAtmosphereEmitter.pickAccentRgb(w.formState01, false, 0.24F);
         float r = ((rgb >> 16) & 0xFF) / 255.0F;
         float g = ((rgb >> 8) & 0xFF) / 255.0F;
         float b = (rgb & 0xFF) / 255.0F;

         this.tmpBase.set(
            (float)(w.center.x - frame.camera.x),
            (float)(w.center.y + 0.08D - frame.camera.y),
            (float)(w.center.z - frame.camera.z)
         );
         this.tmpTop.set(this.tmpBase.x, this.tmpBase.y + height, this.tmpBase.z);
         hdr.begin(FxGeometry.Style.SHOCK_CONE, 2.2F, 0.45F, p, 3.2F, 0.65F, 0.24F);
         hdr.cylinder(this.tmpBase, this.tmpTop, baseR, topR, 28, p * 0.8F, r, g, b, alpha);
         hdr.end();
      }
   }

   /** Stage 2b WARP 通道：合批绘制冲击波气浪环（mode 0）、活跃陨坑上升热浪罩（mode 1）及 D1 热浪壳（mode 2）。 */
   public boolean renderWarpMask(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = NightfallShaders.heatWarp;
      if (shader == null || !this.hasActiveWork()) {
         this.dragonWarpCount = 0;
         return false;
      }

      float pt = frame.partialTick;
      int verts = 0;
      this.warpBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      try {
         // Mode 0: 活跃 D3 砸地径向气浪折射环
         for (WaveSlot w : this.waves) {
            if (!w.active) {
               continue;
            }
            float p = w.progress(pt);
            float ease = 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
            float outerR = w.maxRadius * (0.20F + 0.82F * ease);
            float innerR = Math.max(0.25F, outerR * (0.58F + 0.16F * p));
            float hTop = 0.72F + 0.88F * (1.0F - p * 0.45F);
            float alpha = (1.0F - p) * (1.0F - p) * w.intensity;
            if (alpha <= 0.015F) {
               continue;
            }
            float cx = (float)(w.center.x - frame.camera.x);
            float cy = (float)(w.center.y + 0.16D - frame.camera.y);
            float cz = (float)(w.center.z - frame.camera.z);
            verts += emitWarpRingBand(this.warpBuffer, cx, cy, cz, innerR, outerR, hTop, alpha, 1.0F, 0, w.seedByte, p);
         }

         // Mode 1: 活跃熔岩坑口持续上升热浪罩
         final int[] craterVerts = new int[]{0};
         NightfallCraterParallaxPass.INSTANCE.forEachActiveCrater(pt, (center, radius, heat01, form01, seed) -> {
            if (heat01 <= 0.10F) {
               return;
            }
            float cx = (float)(center.x - frame.camera.x);
            float cy = (float)(center.y + 0.05D - frame.camera.y);
            float cz = (float)(center.z - frame.camera.z);
            if (cx * cx + cy * cy + cz * cz > 96.0F * 96.0F) {
               return;
            }
            float rBase = Math.max(0.9F, radius * 0.88F);
            float hTop = Math.min(3.6F, 1.15F + radius * 0.24F);
            int seedByte = ((int)(seed * 255.0F)) & 255;
            craterVerts[0] += emitCraterHeatCylinder(this.warpBuffer, cx, cy, cz, rBase, hTop, heat01 * 0.78F, seedByte);
         });
         verts += craterVerts[0];

         // Mode 2: 当帧登记的 D1 龙息口核与爆发态拍翼热浪壳（面向相机的羽化软盘）
         for (int i = 0; i < this.dragonWarpCount; i++) {
            DragonHeatSlot s = this.dragonWarps[i];
            float cx = (float)(s.wx - frame.camera.x);
            float cy = (float)(s.wy - frame.camera.y);
            float cz = (float)(s.wz - frame.camera.z);
            verts += emitBillboardHeatQuad(this.warpBuffer, frame, cx, cy, cz, s.radius, s.strength, s.seedByte);
         }
      } finally {
         this.dragonWarpCount = 0;
         BufferBuilder.RenderedBuffer rendered = this.warpBuffer.endOrDiscardIfEmpty();
         if (rendered != null && verts > 0) {
            if (this.warpVbo == null) {
               this.warpVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            }
            this.warpVbo.bind();
            this.warpVbo.upload(rendered);
            VertexBuffer.unbind();
         } else if (rendered != null) {
            rendered.release();
            return false;
         } else {
            return false;
         }
      }

      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("WarpMeta").set(1.0F, ctx.noise3dTex() > 0 ? 1.0F : 0.0F, 0.0F, 0.0F);
      shader.setSampler("Sampler0", ctx.depthTex());

      this.warpVbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         this.warpVbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
      return true;
   }

   /** 汇总活跃冲击波、高热陨坑与 D1 龙躯/龙翼的克制紫金变形水平星芒请求（不触碰 FOV）。 */
   public void contributeOptics(
      FxFrame frame,
      OpticsState optics,
      boolean dragonActive,
      float dragonForm01,
      boolean dragonSurge
   ) {
      if (optics == null) {
         return;
      }
      float pt = frame.partialTick;
      float bestStrength = 0.0F;
      float bestThreshold = 2.40F;
      float chosenForm = dragonForm01;

      if (dragonActive) {
         bestStrength = dragonSurge ? 0.34F : 0.20F;
         bestThreshold = dragonSurge ? 2.15F : 2.38F;
      }

      for (WaveSlot w : this.waves) {
         if (!w.active) {
            continue;
         }
         float p = w.progress(pt);
         float waveEnv = (1.0F - p) * (1.0F - p) * w.intensity;
         float s = 0.56F * waveEnv;
         if (s > bestStrength) {
            bestStrength = s;
            bestThreshold = 2.05F;
            chosenForm = w.formState01;
         }
      }

      final float[] craterBest = new float[]{bestStrength, bestThreshold, chosenForm};
      NightfallCraterParallaxPass.INSTANCE.forEachActiveCrater(pt, (center, radius, heat01, form01, seed) -> {
         float s = 0.24F * heat01;
         if (s > craterBest[0]) {
            craterBest[0] = s;
            craterBest[1] = 2.32F;
            craterBest[2] = form01;
         }
      });

      if (craterBest[0] > 0.04F) {
         int tintRgb;
         if (craterBest[2] < 0.28F) {
            tintRgb = 0xB84EFF;
         } else if (craterBest[2] < 0.72F) {
            tintRgb = 0xF5B548;
         } else {
            tintRgb = 0xCC70FF;
         }
         optics.addAnamorphicStreak(craterBest[0], craterBest[1], tintRgb);
      }
   }

   private static int emitWarpRingBand(
      BufferBuilder b,
      float cx, float cy, float cz,
      float innerR, float outerR, float height,
      float alpha, float strength, int mode, int seedByte, float progress
   ) {
      int rByte = Mth.clamp(Math.round(strength * 255.0F), 0, 255);
      int gByte = 220;
      int bByte = 255;
      int aByte = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
      int pByte = Mth.clamp(Math.round(progress * 255.0F), 0, 255);
      int verts = 0;

      for (int i = 0; i < RING_SEGMENTS; i++) {
         float u0 = (float)i / (float)RING_SEGMENTS;
         float u1 = (float)(i + 1) / (float)RING_SEGMENTS;
         float a0 = u0 * 6.2831853F;
         float a1 = u1 * 6.2831853F;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

         // 立体斜倾波环：内环贴地，外环略微上扬形成弧面冲击带
         float x00 = cx + c0 * innerR, y00 = cy, z00 = cz + s0 * innerR;
         float x10 = cx + c1 * innerR, y10 = cy, z10 = cz + s1 * innerR;
         float x11 = cx + c1 * outerR, y11 = cy + height, z11 = cz + s1 * outerR;
         float x01 = cx + c0 * outerR, y01 = cy + height, z01 = cz + s0 * outerR;

         putWarpVert(b, x00, y00, z00, rByte, gByte, bByte, aByte, u0, 0.0F, mode, seedByte, pByte, c0, 0.3F, s0);
         putWarpVert(b, x10, y10, z10, rByte, gByte, bByte, aByte, u1, 0.0F, mode, seedByte, pByte, c1, 0.3F, s1);
         putWarpVert(b, x11, y11, z11, rByte, gByte, bByte, aByte, u1, 1.0F, mode, seedByte, pByte, c1, 0.3F, s1);

         putWarpVert(b, x00, y00, z00, rByte, gByte, bByte, aByte, u0, 0.0F, mode, seedByte, pByte, c0, 0.3F, s0);
         putWarpVert(b, x11, y11, z11, rByte, gByte, bByte, aByte, u1, 1.0F, mode, seedByte, pByte, c1, 0.3F, s1);
         putWarpVert(b, x01, y01, z01, rByte, gByte, bByte, aByte, u0, 1.0F, mode, seedByte, pByte, c0, 0.3F, s0);
         verts += 6;
      }
      return verts;
   }

   private static int emitCraterHeatCylinder(
      BufferBuilder b,
      float cx, float cy, float cz,
      float radius, float height, float alpha, int seedByte
   ) {
      int aByte = Mth.clamp(Math.round(alpha * 255.0F), 0, 255);
      int verts = 0;
      float topR = radius * 0.82F;
      for (int i = 0; i < DOME_SEGMENTS; i++) {
         float u0 = (float)i / (float)DOME_SEGMENTS;
         float u1 = (float)(i + 1) / (float)DOME_SEGMENTS;
         float a0 = u0 * 6.2831853F;
         float a1 = u1 * 6.2831853F;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

         float x00 = cx + c0 * radius, y00 = cy, z00 = cz + s0 * radius;
         float x10 = cx + c1 * radius, y10 = cy, z10 = cz + s1 * radius;
         float x11 = cx + c1 * topR, y11 = cy + height, z11 = cz + s1 * topR;
         float x01 = cx + c0 * topR, y01 = cy + height, z01 = cz + s0 * topR;

         putWarpVert(b, x00, y00, z00, 220, 200, 255, aByte, u0, 0.0F, 1, seedByte, 128, c0, 0.2F, s0);
         putWarpVert(b, x10, y10, z10, 220, 200, 255, aByte, u1, 0.0F, 1, seedByte, 128, c1, 0.2F, s1);
         putWarpVert(b, x11, y11, z11, 220, 200, 255, aByte, u1, 1.0F, 1, seedByte, 128, c1, 0.2F, s1);

         putWarpVert(b, x00, y00, z00, 220, 200, 255, aByte, u0, 0.0F, 1, seedByte, 128, c0, 0.2F, s0);
         putWarpVert(b, x11, y11, z11, 220, 200, 255, aByte, u1, 1.0F, 1, seedByte, 128, c1, 0.2F, s1);
         putWarpVert(b, x01, y01, z01, 220, 200, 255, aByte, u0, 1.0F, 1, seedByte, 128, c0, 0.2F, s0);
         verts += 6;
      }
      return verts;
   }

   private static int emitBillboardHeatQuad(
      BufferBuilder b, FxFrame frame,
      float cx, float cy, float cz,
      float halfSize, float strength, int seedByte
   ) {
      float lx = frame.left.x * halfSize;
      float ly = frame.left.y * halfSize;
      float lz = frame.left.z * halfSize;
      float ux = frame.up.x * halfSize;
      float uy = frame.up.y * halfSize;
      float uz = frame.up.z * halfSize;

      int rByte = Mth.clamp(Math.round(strength * 255.0F), 0, 255);
      int aByte = Mth.clamp(Math.round(strength * 220.0F), 0, 255);

      float x0 = cx - lx - ux, y0 = cy - ly - uy, z0 = cz - lz - uz;
      float x1 = cx + lx - ux, y1 = cy + ly - uy, z1 = cz + lz - uz;
      float x2 = cx + lx + ux, y2 = cy + ly + uy, z2 = cz + lz + uz;
      float x3 = cx - lx + ux, y3 = cy - ly + uy, z3 = cz - lz + uz;

      putWarpVert(b, x0, y0, z0, rByte, 210, 255, aByte, 0.0F, 0.0F, 2, seedByte, 128, 0.0F, 1.0F, 0.0F);
      putWarpVert(b, x1, y1, z1, rByte, 210, 255, aByte, 1.0F, 0.0F, 2, seedByte, 128, 0.0F, 1.0F, 0.0F);
      putWarpVert(b, x2, y2, z2, rByte, 210, 255, aByte, 1.0F, 1.0F, 2, seedByte, 128, 0.0F, 1.0F, 0.0F);

      putWarpVert(b, x0, y0, z0, rByte, 210, 255, aByte, 0.0F, 0.0F, 2, seedByte, 128, 0.0F, 1.0F, 0.0F);
      putWarpVert(b, x2, y2, z2, rByte, 210, 255, aByte, 1.0F, 1.0F, 2, seedByte, 128, 0.0F, 1.0F, 0.0F);
      putWarpVert(b, x3, y3, z3, rByte, 210, 255, aByte, 0.0F, 1.0F, 2, seedByte, 128, 0.0F, 1.0F, 0.0F);
      return 6;
   }

   private static void putWarpVert(
      BufferBuilder b,
      float x, float y, float z,
      int r, int g, int bl, int a,
      float u, float v,
      int mode, int seedByte, int progressByte,
      float nx, float ny, float nz
   ) {
      b.vertex(x, y, z).color(r, g, bl, a).uv(u, v).overlayCoords(mode, seedByte).uv2(progressByte, 255).normal(nx, ny, nz).endVertex();
   }
}
