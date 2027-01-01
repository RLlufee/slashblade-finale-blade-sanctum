package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.EngineManager;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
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
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 永夜引擎粒子、3D 能量丝带与 Body 层暗黑焦烟发射器。
 * <p>
 * 面向 D1 活体龙躯/龙翼与 D3 翻块/熔岩坑底提供可复用视觉氛围（供沙盒、三态奇观及全技能共享）：
 * <ul>
 *   <li>通过通用 {@link GpuParticles} 与 {@link RibbonParticles} 驱动紫金余烬、风压流线、灼热棱晶与龙须/尾迹/翼尖丝带；</li>
 *   <li>内置 128 槽预乘 Alpha 暗黑焦烟池，在 Stage 2a Body 层软深度合批渲染，提供深暗火山烟尘而不产生加法发白。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallAtmosphereEmitter {
   public static final NightfallAtmosphereEmitter INSTANCE = new NightfallAtmosphereEmitter();

   public static final int MAX_DARK_SMOKE = 256;
   private static final int MAX_TRAIL_SLOTS = 24;
   private static final int TRAIL_HISTORY = 20;

   // 128 槽预乘 Alpha 暗黑曜焦烟/魔气池（SoA 布局，避免每帧分配）
   private final double[] smX = new double[MAX_DARK_SMOKE];
   private final double[] smY = new double[MAX_DARK_SMOKE];
   private final double[] smZ = new double[MAX_DARK_SMOKE];
   private final double[] smPrevX = new double[MAX_DARK_SMOKE];
   private final double[] smPrevY = new double[MAX_DARK_SMOKE];
   private final double[] smPrevZ = new double[MAX_DARK_SMOKE];
   private final float[] smVx = new float[MAX_DARK_SMOKE];
   private final float[] smVy = new float[MAX_DARK_SMOKE];
   private final float[] smVz = new float[MAX_DARK_SMOKE];
   private final float[] smSize = new float[MAX_DARK_SMOKE];
   private final float[] smGrow = new float[MAX_DARK_SMOKE];
   private final float[] smRot = new float[MAX_DARK_SMOKE];
   private final float[] smSpin = new float[MAX_DARK_SMOKE];
   private final float[] smR = new float[MAX_DARK_SMOKE];
   private final float[] smG = new float[MAX_DARK_SMOKE];
   private final float[] smB = new float[MAX_DARK_SMOKE];
   private final float[] smAlpha = new float[MAX_DARK_SMOKE];
   private final int[] smAge = new int[MAX_DARK_SMOKE];
   private final int[] smMaxAge = new int[MAX_DARK_SMOKE];
   private int smokeCount;

   // 24 槽 3D 丝带轨迹环形历史（供多龙须、尾尖与多翼指尖按 key 隔离）
   private static final class TrailSlot {
      int key = Integer.MIN_VALUE;
      int lastTouchedTick = -9999;
      int head;
      int filled;
      float driftX;
      float driftY;
      float driftZ;
      final double[] x = new double[TRAIL_HISTORY];
      final double[] y = new double[TRAIL_HISTORY];
      final double[] z = new double[TRAIL_HISTORY];

      void reset(int newKey, int nowTick) {
         this.key = newKey;
         this.lastTouchedTick = nowTick;
         this.head = 0;
         this.filled = 0;
         this.driftX = 0.0F;
         this.driftY = 0.0F;
         this.driftZ = 0.0F;
      }

      void advect() {
         if (this.filled <= 0 || (this.driftX == 0.0F && this.driftY == 0.0F && this.driftZ == 0.0F)) {
            return;
         }
         int oldestIdx = (this.head - this.filled + TRAIL_HISTORY) % TRAIL_HISTORY;
         for (int i = 0; i < this.filled; i++) {
            int idx = (oldestIdx + i) % TRAIL_HISTORY;
            this.x[idx] += this.driftX;
            this.y[idx] += this.driftY;
            this.z[idx] += this.driftZ;
         }
      }

      void push(double wx, double wy, double wz, int nowTick) {
         if (this.filled > 0) {
            int prev = (this.head - 1 + TRAIL_HISTORY) % TRAIL_HISTORY;
            double dx = wx - this.x[prev];
            double dy = wy - this.y[prev];
            double dz = wz - this.z[prev];
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 > 16.0D) {
               this.head = 0;
               this.filled = 0;
            } else if (d2 < 1.0E-5D) {
               this.lastTouchedTick = nowTick;
               return;
            }
         }
         this.x[this.head] = wx;
         this.y[this.head] = wy;
         this.z[this.head] = wz;
         this.head = (this.head + 1) % TRAIL_HISTORY;
         if (this.filled < TRAIL_HISTORY) {
            this.filled++;
         }
         this.lastTouchedTick = nowTick;
      }
   }

   private final TrailSlot[] trails = new TrailSlot[MAX_TRAIL_SLOTS];
   private final BufferBuilder smokeBuffer = new BufferBuilder(65536);
   @Nullable private VertexBuffer smokeVbo;
   private final Vector3f tmpRel = new Vector3f();
   private final Vector3f tmpAxisU = new Vector3f();
   private final Vector3f tmpAxisV = new Vector3f();
   private int tickCounter;
   private int renderedSmokeSeq = -1;
   private float lastSmokeForm = 1.0F;
   private int rngState = 0x5EED1234;

   private NightfallAtmosphereEmitter() {
      for (int i = 0; i < MAX_TRAIL_SLOTS; i++) {
         this.trails[i] = new TrailSlot();
      }
   }

   public int activeDarkSmokeCount() {
      return this.smokeCount;
   }

   public boolean hasActiveDarkSmoke() {
      return this.smokeCount > 0;
   }

   /** 显式同步暗烟着色器形态参数（0.0 时不含暖金滚边）。 */
   public void setLastSmokeForm(float form01) {
      this.lastSmokeForm = Mth.clamp(form01, 0.0F, 1.0F);
   }

   public void clear() {
      this.smokeCount = 0;
      this.renderedSmokeSeq = -1;
      for (TrailSlot slot : this.trails) {
         slot.key = Integer.MIN_VALUE;
         slot.filled = 0;
      }
      if (this.smokeVbo != null) {
         this.smokeVbo.close();
         this.smokeVbo = null;
      }
   }

   /** 每客户端 tick 积分暗黑焦烟运动并清理超时丝带轨迹槽位。 */
   public void tick() {
      this.tickCounter++;
      int i = 0;
      while (i < this.smokeCount) {
         int nextAge = ++this.smAge[i];
         if (nextAge >= this.smMaxAge[i]) {
            this.removeSmokeAt(i);
            continue;
         }
         this.smPrevX[i] = this.smX[i];
         this.smPrevY[i] = this.smY[i];
         this.smPrevZ[i] = this.smZ[i];
         this.smX[i] += this.smVx[i];
         this.smY[i] += this.smVy[i];
         this.smZ[i] += this.smVz[i];
         this.smVx[i] *= 0.92F;
         this.smVz[i] *= 0.92F;
         this.smVy[i] = this.smVy[i] * 0.94F + 0.0045F;
         this.smSize[i] += this.smGrow[i];
         this.smRot[i] += this.smSpin[i];
         i++;
      }

      for (TrailSlot slot : this.trails) {
         if (slot.key != Integer.MIN_VALUE) {
            if (this.tickCounter - slot.lastTouchedTick > 8) {
               slot.key = Integer.MIN_VALUE;
               slot.filled = 0;
            } else {
               slot.advect();
            }
         }
      }
   }

   /** 向 Body 层软深度暗黑焦烟池注入一团深黑曜灰紫烟雾（真实压暗背景，避免加法发白）。 */
   public void spawnDarkSmoke(
      double wx, double wy, double wz,
      float vx, float vy, float vz,
      float initialSize, float growPerTick,
      float peakAlpha, int lifetimeTicks,
      float purpleTint01
   ) {
      if (lifetimeTicks <= 0 || peakAlpha <= 0.01F) {
         return;
      }
      int slot;
      if (this.smokeCount >= MAX_DARK_SMOKE) {
         slot = 0;
         int maxAgeSeen = -1;
         for (int i = 0; i < this.smokeCount; i++) {
            if (this.smAge[i] > maxAgeSeen) {
               maxAgeSeen = this.smAge[i];
               slot = i;
            }
         }
      } else {
         slot = this.smokeCount++;
      }

      this.smX[slot] = this.smPrevX[slot] = wx;
      this.smY[slot] = this.smPrevY[slot] = wy;
      this.smZ[slot] = this.smPrevZ[slot] = wz;
      this.smVx[slot] = vx;
      this.smVy[slot] = vy;
      this.smVz[slot] = vz;
      this.smSize[slot] = Math.max(0.18F, initialSize);
      this.smGrow[slot] = growPerTick;
      this.smRot[slot] = this.nextFloat() * 6.283185F;
      this.smSpin[slot] = (this.nextFloat() - 0.5F) * 0.06F;
      // r=紫调滚边权重, g=由渲染端逐帧写入剩余生命 life01, b=2x2水墨图集与3D噪声随机种子
      float tint = Mth.clamp(purpleTint01, 0.0F, 1.0F);
      this.smR[slot] = tint;
      this.smG[slot] = 1.0F;
      this.smB[slot] = this.nextFloat();
      this.smAlpha[slot] = Mth.clamp(peakAlpha, 0.04F, 0.88F);
      this.smAge[slot] = 0;
      this.smMaxAge[slot] = Math.max(8, lifetimeTicks);
   }

   /** Stage 2a Body 自定义半透明通道：使用 nf_dark_smoke 采样 2x2 水墨烟团图集合批绘制（只读共享 D24）。 */
   public boolean renderDarkSmokeCustom(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = NightfallShaders.darkSmoke;
      int smokeTexId = NightfallShaders.vfxInkSmokeTexId();
      if (this.smokeCount <= 0 || shader == null || smokeTexId <= 0) {
         return false;
      }
      int seq = ctx.frameCounter();
      if (this.renderedSmokeSeq == seq) {
         return false;
      }
      this.renderedSmokeSeq = seq;
      float pt = frame.partialTick;
      double camX = frame.camera.x;
      double camY = frame.camera.y;
      double camZ = frame.camera.z;
      int quads = 0;

      this.smokeBuffer.begin(Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);
      try {
         for (int i = 0; i < this.smokeCount; i++) {
            float t = (this.smAge[i] + pt) / (float)Math.max(1, this.smMaxAge[i]);
            if (t >= 1.0F) {
               continue;
            }
            float fadeIn = Mth.clamp(t * 5.0F, 0.0F, 1.0F);
            float fadeOut = 1.0F - Mth.clamp((t - 0.28F) / 0.72F, 0.0F, 1.0F);
            float a = this.smAlpha[i] * fadeIn * Mth.sqrt(fadeOut);
            if (a <= 0.01F) {
               continue;
            }
            double wx = Mth.lerp(pt, this.smPrevX[i], this.smX[i]);
            double wy = Mth.lerp(pt, this.smPrevY[i], this.smY[i]);
            double wz = Mth.lerp(pt, this.smPrevZ[i], this.smZ[i]);
            this.tmpRel.set((float)(wx - camX), (float)(wy - camY), (float)(wz - camZ));
            if (this.tmpRel.lengthSquared() > 144.0F * 144.0F) {
               continue;
            }
            float radius = this.smSize[i] + this.smGrow[i] * pt;
            float rot = this.smRot[i] + this.smSpin[i] * pt;
            float cos = Mth.cos(rot);
            float sin = Mth.sin(rot);
            this.tmpAxisU.set(frame.left).mul(radius * cos).fma(radius * sin, frame.up);
            this.tmpAxisV.set(frame.up).mul(radius * cos).fma(-radius * sin, frame.left);

            float cx = this.tmpRel.x, cy = this.tmpRel.y, cz = this.tmpRel.z;
            float ux = this.tmpAxisU.x, uy = this.tmpAxisU.y, uz = this.tmpAxisU.z;
            float vx = this.tmpAxisV.x, vy = this.tmpAxisV.y, vz = this.tmpAxisV.z;
            float r = this.smR[i], g = Mth.clamp(1.0F - t, 0.0F, 1.0F), b = this.smB[i];

            float x0 = cx - ux - vx, y0 = cy - uy - vy, z0 = cz - uz - vz;
            float x1 = cx + ux - vx, y1 = cy + uy - vy, z1 = cz + uz - vz;
            float x2 = cx + ux + vx, y2 = cy + uy + vy, z2 = cz + uz + vz;
            float x3 = cx - ux + vx, y3 = cy - uy + vy, z3 = cz - uz + vz;

            this.smokeBuffer.vertex(x0, y0, z0).color(r, g, b, a).uv(-1.0F, -1.0F).endVertex();
            this.smokeBuffer.vertex(x1, y1, z1).color(r, g, b, a).uv(1.0F, -1.0F).endVertex();
            this.smokeBuffer.vertex(x2, y2, z2).color(r, g, b, a).uv(1.0F, 1.0F).endVertex();

            this.smokeBuffer.vertex(x0, y0, z0).color(r, g, b, a).uv(-1.0F, -1.0F).endVertex();
            this.smokeBuffer.vertex(x2, y2, z2).color(r, g, b, a).uv(1.0F, 1.0F).endVertex();
            this.smokeBuffer.vertex(x3, y3, z3).color(r, g, b, a).uv(-1.0F, 1.0F).endVertex();
            quads++;
         }
      } finally {
         BufferBuilder.RenderedBuffer rendered = this.smokeBuffer.endOrDiscardIfEmpty();
         if (rendered != null && quads > 0) {
            if (this.smokeVbo == null) {
               this.smokeVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
            }
            this.smokeVbo.bind();
            this.smokeVbo.upload(rendered);
            VertexBuffer.unbind();
         } else if (rendered != null) {
            rendered.release();
            return false;
         } else {
            return false;
         }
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
      GlGuard.syncBlendCache();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);

      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("SmokeMeta").set(0.72F, ctx.noise3dTex() > 0 ? 1.0F : 0.0F, 1.18F, this.lastSmokeForm);
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", smokeTexId);

      this.smokeVbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         this.smokeVbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
      return true;
   }

   /** 三态调色板：一态不含暖金（0% 金），二态紫底真金，三态紫为主仅热点点缀古金。 */
   public static int pickAccentRgb(float formState01, boolean goldFocus, float rng01) {
      if (formState01 < 0.28F) {
         return rng01 > 0.78F ? 0xC9186A : (rng01 > 0.36F ? 0x9E36FF : 0x7B1CFA);
      }
      if (formState01 < 0.72F) {
         if (goldFocus || rng01 > 0.38F) {
            return rng01 > 0.62F ? 0xFFD866 : 0xFFAE29;
         }
         return rng01 > 0.18F ? 0xB052FF : 0x7B1CFA;
      }
      return (goldFocus && rng01 > 0.35F) ? 0xF5C242 : 0x9632FA;
   }

   /** D1 活体龙躯每 tick 多尺度粒子风暴与水墨翻卷魔气发射。 */
   public void emitDragonSpineAtmosphere(
      DraconicSpineBuilder builder,
      Vec3 anchorCamPos,
      float formState01,
      boolean surge,
      int instanceKey,
      GpuParticles particles
   ) {
      int n = builder.frameCount();
      if (n < 2 || anchorCamPos == null || particles == null) {
         return;
      }
      this.lastSmokeForm = Mth.clamp(formState01, 0.0F, 1.0F);

      // 1. 记录双龙须梢与尾鳍尖至高亮辅助丝带池，并持续从瞳尾/角尖/口核撒出灼热火星
      if (builder.hasHeadAnchors()) {
         Vector3f lw = builder.leftWhiskerTipRel();
         Vector3f rw = builder.rightWhiskerTipRel();
         recordTrailPoint(instanceKey * 16 + 1, anchorCamPos.x + lw.x, anchorCamPos.y + lw.y, anchorCamPos.z + lw.z);
         recordTrailPoint(instanceKey * 16 + 2, anchorCamPos.x + rw.x, anchorCamPos.y + rw.y, anchorCamPos.z + rw.z);

         Vector3f eye = (this.tickCounter & 1) == 0 ? builder.leftEyeRel() : builder.rightEyeRel();
         Vector3f horn = (this.tickCounter & 1) == 0 ? builder.leftHornTipRel() : builder.rightHornTipRel();
         Vector3f mouth = builder.mouthCoreRel();
         Vector3f backDir = builder.tangentAt(0);

         // 眼尾与龙角尖连续流火微尘
         int eyeRgb = pickAccentRgb(formState01, true, 0.92F);
         particles.spawn(
            anchorCamPos.x + eye.x + backDir.x * 0.08D,
            anchorCamPos.y + eye.y + 0.03D,
            anchorCamPos.z + eye.z + backDir.z * 0.08D,
            backDir.x * 0.085F + (this.nextFloat() - 0.5F) * 0.024F,
            backDir.y * 0.055F + 0.028F,
            backDir.z * 0.085F + (this.nextFloat() - 0.5F) * 0.024F,
            anchorCamPos.x + eye.x, anchorCamPos.y + eye.y + 0.6D, anchorCamPos.z + eye.z,
            0.0F, 1.0F, 0.0F,
            0.0F, 0.026F + this.nextFloat() * 0.014F, 0.45F,
            eyeRgb, surge ? 3.8F : 2.9F, 11 + (int)(this.nextFloat() * 7.0F),
            GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.STAR_CORE
         );
         particles.spawn(
            anchorCamPos.x + horn.x + (this.nextFloat() - 0.5F) * 0.06D,
            anchorCamPos.y + horn.y + (this.nextFloat() - 0.5F) * 0.06D,
            anchorCamPos.z + horn.z + (this.nextFloat() - 0.5F) * 0.06D,
            backDir.x * 0.075F + (this.nextFloat() - 0.5F) * 0.045F,
            0.035F + this.nextFloat() * 0.040F,
            backDir.z * 0.075F + (this.nextFloat() - 0.5F) * 0.045F,
            anchorCamPos.x + horn.x, anchorCamPos.y + horn.y + 0.8D, anchorCamPos.z + horn.z,
            0.0F, 1.0F, 0.0F,
            0.0F, 0.034F + this.nextFloat() * 0.020F, 0.35F,
            pickAccentRgb(formState01, true, this.nextFloat()), surge ? 3.9F : 3.0F, 14 + (int)(this.nextFloat() * 10.0F),
            GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.DIAMOND_CRYSTAL
         );

         int mouthEmit = surge ? 3 : 1;
         for (int m = 0; m < mouthEmit; m++) {
            int mouthRgb = pickAccentRgb(formState01, true, this.nextFloat());
            particles.spawn(
               anchorCamPos.x + mouth.x + (this.nextFloat() - 0.5F) * 0.12D,
               anchorCamPos.y + mouth.y - 0.02D + (this.nextFloat() - 0.5F) * 0.08D,
               anchorCamPos.z + mouth.z + (this.nextFloat() - 0.5F) * 0.12D,
               -backDir.x * 0.095F + (this.nextFloat() - 0.5F) * 0.045F,
               0.022F + this.nextFloat() * 0.036F,
               -backDir.z * 0.095F + (this.nextFloat() - 0.5F) * 0.045F,
               anchorCamPos.x + mouth.x, anchorCamPos.y + mouth.y + 0.8D, anchorCamPos.z + mouth.z,
               0.0F, 1.0F, 0.0F,
               0.0F, 0.036F + this.nextFloat() * 0.020F, 0.38F,
               mouthRgb, surge ? 3.7F : 2.8F, 12 + (int)(this.nextFloat() * 9.0F),
               GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.GROUND_EMBER
            );
         }
      }

      Vector3f tailTip = builder.tailTipRel();
      recordTrailPoint(instanceKey * 16 + 3, anchorCamPos.x + tailTip.x, anchorCamPos.y + tailTip.y, anchorCamPos.z + tailTip.z);

      // 2. 沿游动龙躯喷涌多尺度紫金漩涡粒子风暴（棱晶 + 贴地余烬 + 高速风压流线 + 柔和景深灵光）
      int count = surge ? 16 : 10;
      for (int k = 0; k < count; k++) {
         int segIdx = Math.min(n - 1, Math.max(2, (int)(this.nextFloat() * (n - 2)) + 2));
         Vector3f p = builder.pointAt(segIdx);
         Vector3f up = builder.normalAt(segIdx);
         Vector3f right = builder.binormalAt(segIdx);
         Vector3f tang = builder.tangentAt(segIdx);

         float ang = this.nextFloat() * 6.283185F;
         float orbitDist = 0.26F + this.nextFloat() * (surge ? 0.85F : 0.62F);
         double cx = anchorCamPos.x + p.x;
         double cy = anchorCamPos.y + p.y;
         double cz = anchorCamPos.z + p.z;
         double wx = cx + (right.x * Mth.cos(ang) + up.x * Mth.sin(ang)) * orbitDist;
         double wy = cy + (right.y * Mth.cos(ang) + up.y * Mth.sin(ang)) * orbitDist;
         double wz = cz + (right.z * Mth.cos(ang) + up.z * Mth.sin(ang)) * orbitDist;

         float r = this.nextFloat();
         int rgb = pickAccentRgb(formState01, r > 0.60F, r);
         GpuParticles.Shape shape;
         GpuParticles.Operator op = GpuParticles.Operator.ZERO_G_DRIFT;
         float fieldStrength = 0.0F;
         float speedScale;
         float radius;
         float stretch = 0.34F;
         float emit = surge ? 3.5F : 2.6F;

         if (k < (surge ? 4 : 2)) {
            shape = GpuParticles.Shape.VELOCITY_STREAK;
            speedScale = surge ? 0.165F : 0.125F;
            radius = 0.026F + this.nextFloat() * 0.016F;
            stretch = 2.05F;
            emit = surge ? 3.8F : 3.0F;
         } else if (r < 0.44F) {
            shape = GpuParticles.Shape.DIAMOND_CRYSTAL;
            op = GpuParticles.Operator.KEPLER_VORTEX;
            fieldStrength = surge ? 0.11F : 0.08F;
            speedScale = 0.045F;
            radius = 0.028F + this.nextFloat() * 0.024F;
         } else if (r < 0.78F) {
            shape = GpuParticles.Shape.GROUND_EMBER;
            op = GpuParticles.Operator.KEPLER_VORTEX;
            fieldStrength = 0.075F;
            speedScale = 0.052F;
            radius = 0.030F + this.nextFloat() * 0.022F;
         } else {
            shape = GpuParticles.Shape.STAR_CORE;
            speedScale = 0.038F;
            radius = 0.024F + this.nextFloat() * 0.018F;
         }

         particles.spawn(
            wx, wy, wz,
            tang.x * speedScale + (this.nextFloat() - 0.5F) * 0.045F,
            0.028F + this.nextFloat() * 0.048F,
            tang.z * speedScale + (this.nextFloat() - 0.5F) * 0.045F,
            cx, cy, cz, tang.x, tang.y, tang.z,
            fieldStrength, radius, stretch,
            rgb, emit, 16 + (int)(this.nextFloat() * 16.0F),
            op, shape
         );
      }

      // 3. 沿龙颈后方至尾端持续翻涌手绘水墨魔气团（避开龙首正前方以免遮挡五官）
      int smokeN = surge ? 5 : 3;
      for (int s = 0; s < smokeN; s++) {
         int segIdx = Math.min(n - 1, Math.max(4, (int)(this.nextFloat() * (n - 5)) + 4));
         Vector3f p = builder.pointAt(segIdx);
         Vector3f up = builder.normalAt(segIdx);
         Vector3f right = builder.binormalAt(segIdx);
         Vector3f tang = builder.tangentAt(segIdx);
         float sideOff = (this.nextFloat() - 0.5F) * 0.85F;
         float upOff = (this.nextFloat() - 0.35F) * 0.65F;
         double sx = anchorCamPos.x + p.x + right.x * sideOff + up.x * upOff;
         double sy = anchorCamPos.y + p.y + right.y * sideOff + up.y * upOff;
         double sz = anchorCamPos.z + p.z + right.z * sideOff + up.z * upOff;
         spawnDarkSmoke(
            sx, sy, sz,
            tang.x * 0.032F + (this.nextFloat() - 0.5F) * 0.026F,
            0.020F + this.nextFloat() * 0.024F,
            tang.z * 0.032F + (this.nextFloat() - 0.5F) * 0.026F,
            (surge ? 0.56F : 0.44F) + this.nextFloat() * 0.34F,
            0.020F,
            surge ? 0.78F : 0.62F,
            24 + (int)(this.nextFloat() * 14.0F),
            0.78F
         );
      }
   }

   /** D1 活体龙躯每帧提交双龙须细微流光星丝（宽幅水墨长尾迹由 NightfallDragonVfxOverlay 主导）。 */
   public void collectDragonSpineRibbons(FxFrame frame, RibbonParticles ribbons, float formState01, boolean surge, int instanceKey) {
      if (ribbons == null) {
         return;
      }
      int whiskRgb = pickAccentRgb(formState01, true, 0.85F);
      float emitGain = surge ? 2.6F : 1.9F;
      emitTrailRibbon(frame, ribbons, instanceKey * 16 + 1, 0.018F, 0.004F, whiskRgb, emitGain, 0.72F, RibbonParticles.Style.FLOWING_PULSE, 0.17F);
      emitTrailRibbon(frame, ribbons, instanceKey * 16 + 2, 0.018F, 0.004F, whiskRgb, emitGain, 0.72F, RibbonParticles.Style.FLOWING_PULSE, 0.63F);
   }

   /** D1 三段解剖龙翼每 tick 多尺度星火流线与大团下洗水墨黑云发射（块状碎屑交由 NightfallWingStormVfx 贴图碎瓣承接）。 */
   public void emitDragonWingAtmosphere(
      DraconicWingMesh wingMesh,
      Vec3 anchorCamPos,
      float sideSign,
      float flapDownImpulse01,
      float formState01,
      boolean surge,
      int instanceKey,
      GpuParticles particles
   ) {
      if (anchorCamPos == null || particles == null) {
         return;
      }
      this.lastSmokeForm = Mth.clamp(formState01, 0.0F, 1.0F);
      int sideSlotOffset = sideSign < 0.0F ? 0 : 4;
      Vector3f shoulder = wingMesh.shoulderRel();
      Vector3f tip0 = wingMesh.fingerTipRel(0);
      Vector3f tip1 = wingMesh.fingerTipRel(1);
      float outDx = tip0.x - shoulder.x;
      float outDz = tip0.z - shoulder.z;
      float outLen = Mth.sqrt(outDx * outDx + outDz * outDz);
      if (outLen > 1.0E-4F) {
         outDx /= outLen;
         outDz /= outLen;
      } else {
         outDx = sideSign;
         outDz = 0.0F;
      }
      float windSpd = (surge ? 0.14F : 0.09F) * (0.80F + 0.40F * flapDownImpulse01);
      float driftX = outDx * (windSpd * 0.72F);
      float driftY = -windSpd * 0.62F;
      float driftZ = outDz * (windSpd * 0.72F);
      recordTrailPointWithDrift(instanceKey * 16 + 8 + sideSlotOffset, anchorCamPos.x + tip0.x, anchorCamPos.y + tip0.y, anchorCamPos.z + tip0.z, driftX, driftY, driftZ);
      recordTrailPointWithDrift(instanceKey * 16 + 9 + sideSlotOffset, anchorCamPos.x + tip1.x, anchorCamPos.y + tip1.y, anchorCamPos.z + tip1.z, driftX * 0.90F, driftY * 0.92F, driftZ * 0.90F);

      // 细锐高速风压针线 + 灼热星核微尘（规避大块程序方块与贴图暗曜火屑撞型）
      int emitN = (surge ? 10 : 5) + (flapDownImpulse01 > 0.42F ? 4 : 0);
      for (int i = 0; i < emitN; i++) {
         boolean fromScallop = (i & 1) == 1;
         int idx = (this.tickCounter + i) % wingMesh.fingerCount();
         Vector3f rel = fromScallop ? wingMesh.scallopMidRel(idx) : wingMesh.fingerTipRel(idx);
         double wx = anchorCamPos.x + rel.x + (this.nextFloat() - 0.5F) * 0.30D;
         double wy = anchorCamPos.y + rel.y + (this.nextFloat() - 0.5F) * 0.26D;
         double wz = anchorCamPos.z + rel.z + (this.nextFloat() - 0.5F) * 0.30D;

         float r = this.nextFloat();
         int rgb = pickAccentRgb(formState01, fromScallop && r > 0.48F, r);
         boolean streak = (flapDownImpulse01 > 0.45F || surge) && i < 4;
         GpuParticles.Shape shape = streak
            ? GpuParticles.Shape.VELOCITY_STREAK
            : (r > 0.45F ? GpuParticles.Shape.GROUND_EMBER : GpuParticles.Shape.STAR_CORE);
         float vx = outDx * (streak ? 0.14F : 0.05F) + (this.nextFloat() - 0.5F) * 0.085F;
         float vy = streak ? (-0.11F - flapDownImpulse01 * 0.11F) : (0.015F + this.nextFloat() * 0.040F);
         float vz = outDz * (streak ? 0.14F : 0.05F) + (this.nextFloat() - 0.5F) * 0.085F;
         particles.spawn(
            wx, wy, wz, vx, vy, vz,
            wx, wy + 1.0D, wz, 0.0F, 1.0F, 0.0F,
            0.0F, streak ? 0.028F : (0.020F + this.nextFloat() * 0.018F), streak ? 2.15F : 0.32F,
            rgb, surge ? 3.8F : 2.8F, 13 + (int)(this.nextFloat() * 13.0F),
            GpuParticles.Operator.ZERO_G_DRIFT, shape
         );
      }

      // 爆发态翼下大团翻卷浓墨暗云：铺开厚重暗底，衬托亮紫金弯月风弧与空间撕裂口
      int smokeN = surge ? (flapDownImpulse01 > 0.42F ? 5 : 3) : (flapDownImpulse01 > 0.55F ? 2 : 1);
      for (int s = 0; s < smokeN; s++) {
         int idx = (this.tickCounter + s * 2) % wingMesh.fingerCount();
         Vector3f rel = (s == 0) ? wingMesh.wristRel() : wingMesh.scallopMidRel(idx);
         float outSpd = (surge ? 0.085F : 0.042F) + this.nextFloat() * 0.055F;
         spawnDarkSmoke(
            anchorCamPos.x + rel.x + (this.nextFloat() - 0.5F) * 0.42D,
            anchorCamPos.y + rel.y - 0.10D + (this.nextFloat() - 0.5F) * 0.28D,
            anchorCamPos.z + rel.z + (this.nextFloat() - 0.5F) * 0.42D,
            outDx * outSpd + (this.nextFloat() - 0.5F) * 0.040F,
            -0.036F - flapDownImpulse01 * 0.035F + this.nextFloat() * 0.028F,
            outDz * outSpd + (this.nextFloat() - 0.5F) * 0.040F,
            (surge ? 0.62F : 0.42F) + this.nextFloat() * (surge ? 0.48F : 0.26F),
            surge ? 0.028F : 0.018F,
            surge ? 0.84F : 0.56F, 22 + (int)(this.nextFloat() * 14.0F), 0.84F
         );
      }
   }

   /** D1 龙翼每帧提交外侧两根主指尖的拍翼风压辅助丝带。 */
   public void collectDragonWingRibbons(
      FxFrame frame, RibbonParticles ribbons, float sideSign, float flapDownImpulse01, float formState01, boolean surge, int instanceKey
   ) {
      if (ribbons == null) {
         return;
      }
      int sideSlotOffset = sideSign < 0.0F ? 0 : 4;
      float alpha = Mth.clamp(0.42F + flapDownImpulse01 * 0.45F + (surge ? 0.22F : 0.0F), 0.35F, 0.95F);
      int rgb0 = pickAccentRgb(formState01, true, 0.85F);
      int rgb1 = pickAccentRgb(formState01, false, 0.25F);
      float emit = surge ? 3.6F : (2.2F + flapDownImpulse01 * 1.2F);
      emitTrailRibbon(frame, ribbons, instanceKey * 16 + 8 + sideSlotOffset, 0.044F, 0.008F, rgb0, emit, alpha, RibbonParticles.Style.FLOWING_PULSE, 0.29F);
      emitTrailRibbon(frame, ribbons, instanceKey * 16 + 9 + sideSlotOffset, 0.030F, 0.006F, rgb1, emit * 0.88F, alpha * 0.82F, RibbonParticles.Style.SOLID_ENERGY, 0.71F);
   }

   /** D3 砸地瞬态多层爆裂粒子、古龙封印大阵气环、冲天深渊雷柱与贴地水墨焦尘烟圈。 */
   public void emitCraterImpactBurst(Vec3 center, float radius, float formState01) {
      this.lastSmokeForm = Mth.clamp(formState01, 0.0F, 1.0F);
      NightfallDragonVfxOverlay.INSTANCE.emitCraterBurstVfx(center, radius, formState01);

      GpuParticles particles = EngineManager.particles();
      float rClamped = Mth.clamp(radius, 1.5F, 18.0F);
      int emberCount = Mth.clamp((int)(rClamped * 9.5F), 36, 108);
      int streakCount = Mth.clamp((int)(rClamped * 4.2F), 16, 44);
      int smokeCountEmit = Mth.clamp((int)(rClamped * 3.8F), 16, 36);

      // 1. 坑心与坑唇高抛紫金余烬 + 灼热黑曜棱晶碎屑
      for (int i = 0; i < emberCount; i++) {
         float ang = (float)(i * 2.3999632D + center.x * 0.37D);
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         float rOff = rClamped * (0.12F + 0.76F * ((i % 9) / 8.0F));
         double px = center.x + ca * rOff;
         double py = center.y + 0.14D;
         double pz = center.z + sa * rOff;
         float rnd = (i * 0.381966F) % 1.0F;
         int rgb = pickAccentRgb(formState01, i % 3 == 0, rnd);
         boolean crystal = (i % 3 == 0);
         float speedOut = 0.09F + 0.22F * ((i % 5) / 4.0F);
         float speedUp = 0.22F + 0.36F * ((i % 4) / 3.0F);
         particles.spawn(
            px, py, pz,
            ca * speedOut, speedUp, sa * speedOut,
            px, py + 1.0D, pz, 0.0F, 1.0F, 0.0F,
            0.0F, crystal ? (0.11F + (i % 3) * 0.040F) : (0.13F + (i % 3) * 0.048F), 0.44F,
            rgb, (i % 3 == 0) ? 4.0F : 2.9F, 22 + (i % 20),
            GpuParticles.Operator.ZERO_G_DRIFT,
            crystal ? GpuParticles.Shape.DIAMOND_CRYSTAL : GpuParticles.Shape.GROUND_EMBER
         );
      }

      // 2. 低空放射高速气浪火星流线
      for (int i = 0; i < streakCount; i++) {
         float ang = (float)(i * (6.2831853D / streakCount) + this.nextFloat() * 0.25D);
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         double px = center.x + ca * (rClamped * 0.22D);
         double py = center.y + 0.28D;
         double pz = center.z + sa * (rClamped * 0.22D);
         int rgb = pickAccentRgb(formState01, (i & 1) == 0, this.nextFloat());
         float spd = 0.36F + 0.25F * this.nextFloat();
         particles.spawn(
            px, py, pz,
            ca * spd, 0.05F + 0.10F * this.nextFloat(), sa * spd,
            px, py + 1.0D, pz, 0.0F, 1.0F, 0.0F,
            0.0F, 0.105F, 2.45F,
            rgb, 4.1F, 12 + (i % 8),
            GpuParticles.Operator.ZERO_G_DRIFT,
            GpuParticles.Shape.VELOCITY_STREAK
         );
      }

      // 3. 抬升两层浓重水墨焦尘烟浪（坑心冲腾烟柱 + 越过翘起坑唇外卷尘浪，避免被 1m 翻块 D24 埋没）
      int innerSmoke = Mth.clamp((int)(rClamped * 2.6F), 12, 22);
      for (int i = 0; i < innerSmoke; i++) {
         float ang = (float)(i * (6.2831853D / innerSmoke) + this.nextFloat() * 0.35D);
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         float rOff = rClamped * (0.08F + 0.34F * this.nextFloat());
         spawnDarkSmoke(
            center.x + ca * rOff, center.y + 1.05D + this.nextFloat() * 0.85D, center.z + sa * rOff,
            ca * (0.08F + 0.08F * this.nextFloat()), 0.095F + 0.085F * this.nextFloat(), sa * (0.08F + 0.08F * this.nextFloat()),
            0.96F + rClamped * 0.095F, 0.048F,
            0.84F, 30 + (int)(this.nextFloat() * 18.0F), 0.56F
         );
      }
      for (int i = 0; i < smokeCountEmit; i++) {
         float ang = (float)(i * (6.2831853D / smokeCountEmit) + this.nextFloat() * 0.30D);
         float ca = Mth.cos(ang);
         float sa = Mth.sin(ang);
         float rOff = rClamped * (0.66F + 0.38F * this.nextFloat());
         spawnDarkSmoke(
            center.x + ca * rOff, center.y + 0.90D + this.nextFloat() * 0.52D, center.z + sa * rOff,
            ca * (0.14F + 0.10F * this.nextFloat()), 0.055F + 0.065F * this.nextFloat(), sa * (0.14F + 0.10F * this.nextFloat()),
            0.92F + rClamped * 0.090F, 0.046F,
            0.80F, 28 + (int)(this.nextFloat() * 20.0F), 0.52F
         );
      }
   }

   /** D3 方向性翻块浪墙（海啸）爆发：前涌浓墨烟尘浪、高速火星流线与浪墙前锋叠加层。 */
   public void emitStripImpactBurst(Vec3 origin, float fx, float fz, float length, float halfWidth, float formState01) {
      if (origin == null || length <= 0.5F) {
         return;
      }
      this.lastSmokeForm = Mth.clamp(formState01, 0.0F, 1.0F);
      NightfallDragonVfxOverlay.INSTANCE.emitStripBurstVfx(origin, fx, fz, length, halfWidth, formState01);

      GpuParticles particles = EngineManager.particles();
      float rx = -fz;
      float rz = fx;
      for (int i = 0; i < 42; i++) {
         float along = length * (0.08F + 0.80F * this.nextFloat());
         float side = (this.nextFloat() - 0.5F) * 2.0F * halfWidth * 0.90F;
         double px = origin.x + fx * along + rx * side;
         double py = origin.y + 0.85D + this.nextFloat() * 0.75D;
         double pz = origin.z + fz * along + rz * side;
         int rgb = pickAccentRgb(formState01, (i % 3) == 0, this.nextFloat());
         float spd = 0.28F + 0.24F * this.nextFloat();
         particles.spawn(
            px, py, pz,
            fx * spd, 0.12F + 0.18F * this.nextFloat(), fz * spd,
            px, py + 1.0D, pz, 0.0F, 1.0F, 0.0F,
            0.0F, 0.10F, 2.20F,
            rgb, 3.8F, 14 + (i % 10),
            GpuParticles.Operator.ZERO_G_DRIFT,
            GpuParticles.Shape.VELOCITY_STREAK
         );
      }
      for (int i = 0; i < 28; i++) {
         float along = length * (0.10F + 0.78F * this.nextFloat());
         float side = (this.nextFloat() - 0.5F) * 2.0F * halfWidth * 0.95F;
         spawnDarkSmoke(
            origin.x + fx * along + rx * side,
            origin.y + 1.05D + this.nextFloat() * 0.65D,
            origin.z + fz * along + rz * side,
            fx * (0.16F + 0.12F * this.nextFloat()), 0.075F + 0.070F * this.nextFloat(), fz * (0.16F + 0.12F * this.nextFloat()),
            1.15F + this.nextFloat() * 0.55F, 0.048F,
            0.82F, 30 + (int)(this.nextFloat() * 18.0F), 0.54F
         );
      }
   }

   /** D3 陨坑余温期每 tick 持续升腾紫金余烬、贴地裂隙电弧与水墨焦烟。 */
   public void emitCraterAmbient(Vec3 center, float radius, float heat01, float formState01, GpuParticles particles) {
      if (particles == null || heat01 <= 0.06F) {
         return;
      }
      this.lastSmokeForm = Mth.clamp(formState01, 0.0F, 1.0F);
      NightfallDragonVfxOverlay.INSTANCE.emitCraterAmbientVfx(center, radius, heat01, formState01);

      int count = Mth.clamp(Math.round(radius * 0.72F * heat01), 2, 7);
      for (int i = 0; i < count; i++) {
         float ang = this.nextFloat() * 6.283185F;
         float r = radius * 0.86F * Mth.sqrt(this.nextFloat());
         double wx = center.x + Mth.cos(ang) * r;
         double wy = center.y + 0.10D + this.nextFloat() * 0.22D;
         double wz = center.z + Mth.sin(ang) * r;

         float rnd = this.nextFloat();
         int rgb = pickAccentRgb(formState01, rnd > 0.62F, rnd);
         GpuParticles.Shape shape = rnd > 0.78F
            ? GpuParticles.Shape.DIAMOND_CRYSTAL
            : (rnd > 0.58F ? GpuParticles.Shape.STAR_CORE : GpuParticles.Shape.GROUND_EMBER);
         particles.spawn(
            wx, wy, wz,
            (this.nextFloat() - 0.5F) * 0.036F, 0.056F + this.nextFloat() * 0.075F * heat01, (this.nextFloat() - 0.5F) * 0.036F,
            wx, wy + 1.6D, wz, 0.0F, 1.0F, 0.0F,
            0.0F, 0.085F + this.nextFloat() * 0.060F, 0.36F,
            rgb, (2.1F + 2.0F * heat01), 20 + (int)(this.nextFloat() * 20.0F),
            GpuParticles.Operator.ZERO_G_DRIFT, shape
         );
      }

      // 坑口持续翻卷升腾的水墨浓烟柱（抬升至坑唇上方避免被翘起方块遮挡）
      if ((this.tickCounter % 2) == 0 && heat01 > 0.14F) {
         float ang = this.nextFloat() * 6.283185F;
         float r = radius * 0.68F * Mth.sqrt(this.nextFloat());
         spawnDarkSmoke(
            center.x + Mth.cos(ang) * r, center.y + 0.54D + this.nextFloat() * 0.42D, center.z + Mth.sin(ang) * r,
            (this.nextFloat() - 0.5F) * 0.024F, 0.044F + this.nextFloat() * 0.036F, (this.nextFloat() - 0.5F) * 0.024F,
            0.72F + this.nextFloat() * 0.42F, 0.030F,
            0.58F * heat01, 30 + (int)(this.nextFloat() * 18.0F), 0.46F
         );
      }
   }

   /** D3 坑心高抛弹道飞岩飞行中的星火拖尾。 */
   public void emitBlockFlightEmber(double wx, double wy, double wz, float formState01, float heat01) {
      if (heat01 <= 0.15F) {
         return;
      }
      GpuParticles particles = EngineManager.particles();
      int rgb = pickAccentRgb(formState01, this.nextFloat() > 0.62F, this.nextFloat());
      particles.spawn(
         wx, wy, wz,
         (this.nextFloat() - 0.5F) * 0.03F, 0.02F + this.nextFloat() * 0.03F, (this.nextFloat() - 0.5F) * 0.03F,
         wx, wy + 1.0D, wz, 0.0F, 1.0F, 0.0F,
         0.0F, 0.068F, 0.35F,
         rgb, 2.5F * heat01, 10 + (int)(this.nextFloat() * 8.0F),
         GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.GROUND_EMBER
      );
   }

   private void recordTrailPoint(int key, double wx, double wy, double wz) {
      recordTrailPointWithDrift(key, wx, wy, wz, 0.0F, 0.0F, 0.0F);
   }

   private void recordTrailPointWithDrift(int key, double wx, double wy, double wz, float driftX, float driftY, float driftZ) {
      TrailSlot found = null;
      TrailSlot free = null;
      TrailSlot oldest = this.trails[0];
      for (TrailSlot slot : this.trails) {
         if (slot.key == key) {
            found = slot;
            break;
         }
         if (slot.key == Integer.MIN_VALUE && free == null) {
            free = slot;
         }
         if (slot.lastTouchedTick < oldest.lastTouchedTick) {
            oldest = slot;
         }
      }
      if (found == null) {
         found = (free != null) ? free : oldest;
         found.reset(key, this.tickCounter);
      }
      found.driftX = driftX;
      found.driftY = driftY;
      found.driftZ = driftZ;
      found.push(wx, wy, wz, this.tickCounter);
   }

   private void emitTrailRibbon(
      FxFrame frame, RibbonParticles ribbons, int key,
      float headWidth, float tailWidth, int rgb, float hdrEmission, float alpha,
      RibbonParticles.Style style, float seed01
   ) {
      TrailSlot slot = null;
      for (TrailSlot s : this.trails) {
         if (s.key == key) {
            slot = s;
            break;
         }
      }
      if (slot == null || slot.filled < 2) {
         return;
      }
      int n = slot.filled;
      int oldestIdx = (slot.head - n + TRAIL_HISTORY) % TRAIL_HISTORY;
      double camX = frame.camera.x;
      double camY = frame.camera.y;
      double camZ = frame.camera.z;

      for (int i = 0; i < n - 1; i++) {
         int idx0 = (oldestIdx + i) % TRAIL_HISTORY;
         int idx1 = (oldestIdx + i + 1) % TRAIL_HISTORY;
         float u0 = (float)i / (float)(n - 1);
         float u1 = (float)(i + 1) / (float)(n - 1);
         float w0 = Mth.lerp(u0, tailWidth, headWidth);
         float w1 = Mth.lerp(u1, tailWidth, headWidth);
         float a0 = alpha * (u0 * u0);
         float a1 = alpha * (u1 * u1);
         ribbons.addSegmentRel(
            (float)(slot.x[idx0] - camX), (float)(slot.y[idx0] - camY), (float)(slot.z[idx0] - camZ), w0, a0, u0,
            (float)(slot.x[idx1] - camX), (float)(slot.y[idx1] - camY), (float)(slot.z[idx1] - camZ), w1, a1, u1,
            rgb, hdrEmission, style, seed01
         );
      }
   }

   private void removeSmokeAt(int idx) {
      int last = --this.smokeCount;
      if (idx == last) {
         return;
      }
      this.smX[idx] = this.smX[last];
      this.smY[idx] = this.smY[last];
      this.smZ[idx] = this.smZ[last];
      this.smPrevX[idx] = this.smPrevX[last];
      this.smPrevY[idx] = this.smPrevY[last];
      this.smPrevZ[idx] = this.smPrevZ[last];
      this.smVx[idx] = this.smVx[last];
      this.smVy[idx] = this.smVy[last];
      this.smVz[idx] = this.smVz[last];
      this.smSize[idx] = this.smSize[last];
      this.smGrow[idx] = this.smGrow[last];
      this.smRot[idx] = this.smRot[last];
      this.smSpin[idx] = this.smSpin[last];
      this.smR[idx] = this.smR[last];
      this.smG[idx] = this.smG[last];
      this.smB[idx] = this.smB[last];
      this.smAlpha[idx] = this.smAlpha[last];
      this.smAge[idx] = this.smAge[last];
      this.smMaxAge[idx] = this.smMaxAge[last];
   }

   private float nextFloat() {
      int x = this.rngState;
      x ^= x << 13;
      x ^= x >>> 17;
      x ^= x << 5;
      this.rngState = x;
      return (x & 0x7FFFFFFF) / (float)0x7FFFFFFF;
   }
}
