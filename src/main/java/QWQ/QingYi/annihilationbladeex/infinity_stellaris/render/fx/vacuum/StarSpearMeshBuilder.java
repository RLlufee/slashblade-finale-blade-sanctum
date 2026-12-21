package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx.vacuum;

import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineShaders;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * SA「真空衰变·坍缩」七星星幕齐射 ZSWJ 三层分桶动态 3D 星矢合批构筑与渲染器。
 * <p>
 * 单帧将全部活跃星矢合并构筑至最多 3 枚动态 VBO（零每帧临时集合分配）：
 * <ul>
 *   <li><b>Bucket 0（{@code warpVbo} → {@code Stage 2b WARP}）</b>：沿任意 3D 倾斜矛轴编排的切向热浪空气鞘（{@code UV0.y = along}）；</li>
 *   <li><b>Bucket 1（{@code bodyVbo} → 写共享 D24）</b>：严格外法线 CCW 的不透光暗核晶矛 + 八面体晶锋箭头 + 切地暗影环托底，
 *       自动执行 {@code projectedRadiusPx} 远距最小角宽补偿（80 格远观依然锋利不断丝）；</li>
 *   <li><b>Bucket 2（{@code hdrVbo} → 读共享 D24 {@code GL_LEQUAL} 真自遮挡）</b>：轴心白热柱 + 双反向 3D 螺旋能量带 +
 *       八面晶锋棱光 + 3 圈贴地 6 波长虹彩冲击激波环 + 预发射瞄准引导针与天顶聚能环。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class StarSpearMeshBuilder {
   private static final int ROLE_SHAFT = 0;
   private static final int ROLE_CRYSTAL_HEAD = 1;
   private static final int ROLE_HELIX = 2;
   private static final int ROLE_SHOCK_RING = 3;
   private static final int ROLE_TELEGRAPH_NEEDLE = 4;
   private static final int ROLE_SKY_HALO = 5;

   private static final int SHAFT_SEGS = 14;
   private static final int WARP_SEGS = 12;
   private static final int RING_SEGS = 32;
   private static final int HELIX_STEPS = 22;

   /** 单发星矢当前帧动画描述符（零堆分配可复用）。 */
   static final class SpearSnapshot {
      Vec3 launchWorld = Vec3.ZERO;
      Vec3 impactWorld = Vec3.ZERO;
      float seed01;
      float visualScale = 1.0F;
      /** 相对精确贯地时刻的偏移（tick）：[-6..-2.5] 瞄准, [-2.5..0] 轰坠, [0..5.5] 驻留, [5.5..13] 抽丝熄灭。 */
      float relTick;
      float globalAlpha;
      boolean active;

      // 派生动画量（每帧原地刷新）
      float telegraphAlpha;
      float plungeFrac;     // 0=天顶起点, 1=贯地锚点
      float shaftRadius;
      float pinchProg;      // 0..1 抽丝进度
      float shaftAlpha;
      float energyEnv;
      float shockAge01;     // 0..1 贴地冲击波展开进度（<=0 表示尚未命中）
   }

   @Nullable private VertexBuffer warpVbo;
   @Nullable private VertexBuffer bodyVbo;
   @Nullable private VertexBuffer hdrVbo;
   private int warpVerts;
   private int bodyVerts;
   private int hdrVerts;
   private int builtFrameSeq = -1;

   // 零 GC 临时向量工作区
   private final Vector3f tmpLaunch = new Vector3f();
   private final Vector3f tmpImpact = new Vector3f();
   private final Vector3f tmpAxisUp = new Vector3f(); // 从落点指向天顶（along: 0→1）
   private final Vector3f tmpRight = new Vector3f();
   private final Vector3f tmpFwd = new Vector3f();
   private final Vector3f tmpHead = new Vector3f();
   private final Vector3f tmpTail = new Vector3f();
   private final Vector3f tmpP00 = new Vector3f();
   private final Vector3f tmpP10 = new Vector3f();
   private final Vector3f tmpP11 = new Vector3f();
   private final Vector3f tmpP01 = new Vector3f();
   private final Vector3f tmpN0 = new Vector3f();
   private final Vector3f tmpN1 = new Vector3f();
   private final Vector3f tmpCamDir = new Vector3f();
   private final Vector3f tmpSide = new Vector3f();

   /** 计算单发星矢在当前 {@code relTick} 下的 4 阶段精确动画状态。 */
   static boolean evaluateSnapshot(SpearSnapshot s) {
      float dt = s.relTick;
      if (s.globalAlpha <= 0.004F || dt < -6.2F || dt > 13.5F) {
         s.active = false;
         return false;
      }
      s.active = true;

      // 1. 瞄准预热期 [-6.0, -1.6]
      float teleIn = smoothstep(-6.0F, -4.6F, dt);
      float teleOut = 1.0F - smoothstep(-2.4F, -1.2F, dt);
      s.telegraphAlpha = teleIn * teleOut * s.globalAlpha;

      // 2. 相对论轰坠 [-2.5, 0.0]（三次方加速直插地面）
      if (dt < -2.5F) {
         s.plungeFrac = 0.0F;
         s.shaftAlpha = 0.0F;
         s.shaftRadius = 0.0F;
         s.pinchProg = 0.0F;
         s.energyEnv = 0.55F * teleIn;
         s.shockAge01 = -1.0F;
         return s.telegraphAlpha > 0.004F;
      }

      float plungeRaw = Mth.clamp((dt + 2.5F) / 2.5F, 0.0F, 1.0F);
      s.plungeFrac = plungeRaw * plungeRaw * plungeRaw;

      // 3. 贯地爆发与 5% 白热发丝抽离 [5.2, 13.2]
      float pinch = (dt > 5.2F) ? Mth.clamp((dt - 5.2F) / 8.0F, 0.0F, 1.0F) : 0.0F;
      s.pinchProg = pinch;
      float impactOvershoot = (dt >= 0.0F && dt < 2.6F)
         ? (1.0F + 0.22F * (float)Math.sin(Mth.clamp(dt / 2.6F, 0.0F, 1.0F) * Math.PI))
         : 1.0F;
      float pinchScale = Mth.lerp(smoothstep(0.0F, 0.90F, pinch), 1.0F, 0.055F);
      // 精调：收细星矢半径（1.02m → 0.62m），杜绝高 HDR 下糊成白色光棒并保住暗核与螺旋带锐度
      float baseR = 0.62F * Mth.clamp(s.visualScale, 0.65F, 1.55F);
      s.shaftRadius = baseR * impactOvershoot * pinchScale;

      float shaftIn = smoothstep(-2.5F, -1.85F, dt);
      float shaftOut = 1.0F - smoothstep(0.84F, 1.0F, pinch);
      s.shaftAlpha = shaftIn * shaftOut * s.globalAlpha;

      float impactFlash = (dt >= 0.0F) ? (float)Math.exp(-dt * 0.65F) : 0.0F;
      float pinchSpike = (float)Math.sin(smoothstep(0.05F, 0.85F, pinch) * Math.PI);
      s.energyEnv = Mth.clamp(0.78F + 0.48F * impactFlash + 0.42F * pinchSpike, 0.0F, 1.65F);

      s.shockAge01 = (dt >= 0.0F && dt <= 11.5F) ? Mth.clamp(dt / 11.5F, 0.0F, 1.0F) : -1.0F;
      return (s.shaftAlpha > 0.004F || s.telegraphAlpha > 0.004F || s.shockAge01 >= 0.0F);
   }

   /** 每渲染帧按需一次性重建 3 桶 VBO（在 body / hdr / warp 间同帧共享零重复构建）。 */
   void ensureBuiltForFrame(int frameSeq, FxFrame frame, List<SpearSnapshot> spears) {
      if (this.builtFrameSeq == frameSeq) {
         return;
      }
      this.builtFrameSeq = frameSeq;
      this.warpVerts = 0;
      this.bodyVerts = 0;
      this.hdrVerts = 0;

      boolean anyActive = false;
      for (int i = 0; i < spears.size(); i++) {
         if (spears.get(i).active) {
            anyActive = true;
            break;
         }
      }
      if (!anyActive) {
         return;
      }

      // 1. 构建 Bucket 0: warpVbo
      this.warpVerts = this.buildBucketWarp(frame, spears);
      // 2. 构建 Bucket 1: bodyVbo
      this.bodyVerts = this.buildBucketBody(frame, spears);
      // 3. 构建 Bucket 2: hdrVbo
      this.hdrVerts = this.buildBucketHdr(frame, spears);
   }

   private void prepareBasis(FxFrame frame, SpearSnapshot s) {
      this.tmpLaunch.set(
         (float)(s.launchWorld.x - frame.camera.x),
         (float)(s.launchWorld.y - frame.camera.y),
         (float)(s.launchWorld.z - frame.camera.z)
      );
      this.tmpImpact.set(
         (float)(s.impactWorld.x - frame.camera.x),
         (float)(s.impactWorld.y - frame.camera.y),
         (float)(s.impactWorld.z - frame.camera.z)
      );
      this.tmpAxisUp.set(this.tmpLaunch).sub(this.tmpImpact);
      float len = this.tmpAxisUp.length();
      if (len < 1.0E-4F) {
         this.tmpAxisUp.set(0.0F, 1.0F, 0.0F);
      } else {
         this.tmpAxisUp.div(len);
      }
      // 严格右手正交基：right × fwd = axisUp
      if (Math.abs(this.tmpAxisUp.y) < 0.94F) {
         this.tmpRight.set(0.0F, 1.0F, 0.0F).cross(this.tmpAxisUp).normalize();
      } else {
         this.tmpRight.set(1.0F, 0.0F, 0.0F).cross(this.tmpAxisUp).normalize();
      }
      this.tmpFwd.set(this.tmpAxisUp).cross(this.tmpRight).normalize();
   }

   /** 计算相机距离与远距最小角宽补偿（projectedRadiusPx 面积能量守恒）。 */
   private float computeCompensatedRadius(Vector3f midRel, float physR, float[] outAreaComp) {
      float camDist = Math.max(1.5F, midRel.length());
      float minAngularR = camDist * 0.0044F;
      float drawnR = Math.max(physR, minAngularR);
      outAreaComp[0] = Mth.clamp(physR / Math.max(drawnR, 1.0E-4F), 0.28F, 1.0F);
      return drawnR;
   }

   private int buildBucketWarp(FxFrame frame, List<SpearSnapshot> spears) {
      BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int verts = 0;
      float[] compScratch = new float[1];

      for (int i = 0; i < spears.size(); i++) {
         SpearSnapshot s = spears.get(i);
         if (!s.active || s.shaftAlpha <= 0.015F || s.shaftRadius <= 0.03F) {
            continue;
         }
         this.prepareBasis(frame, s);
         // 矛头沿轨道自 launch → impact 推进，贯地后沿反轴下探 1.5m 零悬空
         float stepDown = (s.plungeFrac >= 0.99F) ? 1.55F : 0.0F;
         this.tmpHead.set(this.tmpLaunch).lerp(this.tmpImpact, s.plungeFrac).fma(-stepDown, this.tmpAxisUp);
         // 尾部仅微幅收缩并平滑收尖羽化，防止半空平切截断
         float tailDrop = smoothstep(0.45F, 1.0F, s.pinchProg) * 0.14F;
         this.tmpTail.set(this.tmpLaunch).lerp(this.tmpImpact, tailDrop);

         Vector3f mid = new Vector3f(this.tmpHead).lerp(this.tmpTail, 0.5F);
         float warpR = this.computeCompensatedRadius(mid, s.shaftRadius * 2.20F, compScratch);
         verts += this.emitCylinder(
            b, this.tmpHead, this.tmpTail, warpR, warpR * 1.12F, WARP_SEGS,
            Math.min(1.0F, s.energyEnv), compScratch[0], s.seed01, s.shaftAlpha,
            ROLE_SHAFT, s.pinchProg, 0
         );
      }

      MeshData rendered = b.build();
      if (rendered == null || verts == 0) {
         if (rendered != null) {
            rendered.close();
         }
         return 0;
      }
      if (this.warpVbo == null) {
         this.warpVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      this.warpVbo.bind();
      this.warpVbo.upload(rendered);
      VertexBuffer.unbind();
      return verts;
   }

   private int buildBucketBody(FxFrame frame, List<SpearSnapshot> spears) {
      BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int verts = 0;
      float[] compScratch = new float[1];

      for (int i = 0; i < spears.size(); i++) {
         SpearSnapshot s = spears.get(i);
         if (!s.active) {
            continue;
         }
         this.prepareBasis(frame, s);

         if (s.shaftAlpha > 0.01F && s.shaftRadius > 0.02F) {
            float stepDown = (s.plungeFrac >= 0.99F) ? 1.65F : 0.0F;
            this.tmpHead.set(this.tmpLaunch).lerp(this.tmpImpact, s.plungeFrac).fma(-stepDown, this.tmpAxisUp);
            float tailDrop = smoothstep(0.45F, 1.0F, s.pinchProg) * 0.14F;
            this.tmpTail.set(this.tmpLaunch).lerp(this.tmpImpact, tailDrop);

            Vector3f mid = new Vector3f(this.tmpHead).lerp(this.tmpTail, 0.5F);
            float drawnR = this.computeCompensatedRadius(mid, s.shaftRadius, compScratch);
            float topR = drawnR * Mth.lerp(s.pinchProg, 0.86F, 0.42F);
            verts += this.emitCylinder(
               b, this.tmpHead, this.tmpTail, drawnR * 0.96F, topR, SHAFT_SEGS,
               Math.min(1.0F, s.energyEnv), compScratch[0], s.seed01, s.shaftAlpha,
               ROLE_SHAFT, s.pinchProg, 0
            );

            // 轰坠中与刚贯地阶段（pinch < 0.45）在矛头前端构筑锋利八面体晶锋箭头
            float headAlpha = s.shaftAlpha * (1.0F - smoothstep(0.15F, 0.55F, s.pinchProg));
            if (headAlpha > 0.02F) {
               Vector3f crystalTip = new Vector3f(this.tmpLaunch).lerp(this.tmpImpact, s.plungeFrac);
               verts += this.emitCrystalSpearhead(
                  b, crystalTip, drawnR * 2.15F, Math.max(2.6F, drawnR * 7.8F),
                  Math.min(1.0F, s.energyEnv), compScratch[0], s.seed01, headAlpha
               );
            }
         }

         // 切地冲击波暗影托底环（对齐 16m 服务端打击半径）
         if (s.shockAge01 >= 0.0F && s.shockAge01 < 0.92F) {
            float shockEnv = (1.0F - smoothstep(0.55F, 0.95F, s.shockAge01)) * s.globalAlpha;
            if (shockEnv > 0.02F) {
               float rOuter = 2.4F + easeOutCubic(s.shockAge01) * (13.4F * s.visualScale);
               verts += this.emitGroundRing(
                  b, this.tmpImpact.x, this.tmpImpact.y + 0.14F, this.tmpImpact.z,
                  Math.max(0.55F, rOuter - 1.85F), rOuter,
                  1.0F, 1.0F, s.seed01, shockEnv, ROLE_SHOCK_RING, s.shockAge01, 0
               );
            }
         }
      }

      MeshData rendered = b.build();
      if (rendered == null || verts == 0) {
         if (rendered != null) {
            rendered.close();
         }
         return 0;
      }
      if (this.bodyVbo == null) {
         this.bodyVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      this.bodyVbo.bind();
      this.bodyVbo.upload(rendered);
      VertexBuffer.unbind();
      return verts;
   }

   private int buildBucketHdr(FxFrame frame, List<SpearSnapshot> spears) {
      BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      int verts = 0;
      float[] compScratch = new float[1];

      for (int i = 0; i < spears.size(); i++) {
         SpearSnapshot s = spears.get(i);
         if (!s.active) {
            continue;
         }
         this.prepareBasis(frame, s);

         // 1. 瞄准预热期：高空瞄准引导针丝 + 天顶聚能环
         if (s.telegraphAlpha > 0.01F) {
            float needleHalfW = Math.max(0.085F, this.tmpLaunch.length() * 0.0022F);
            verts += this.emitBillboardRibbon(
               b, this.tmpImpact, this.tmpLaunch, needleHalfW,
               0.95F, 1.0F, s.seed01, s.telegraphAlpha, ROLE_TELEGRAPH_NEEDLE, 0.0F, 0
            );
            float chargeProg = Mth.clamp((s.relTick + 6.0F) / 3.6F, 0.0F, 1.0F);
            float haloR = Mth.lerp(chargeProg, 5.2F, 1.65F) * s.visualScale;
            verts += this.emitOrientedRing(
               b, this.tmpLaunch, Math.max(0.35F, haloR - 0.55F), haloR,
               1.0F, 1.0F, s.seed01, s.telegraphAlpha, ROLE_SKY_HALO, chargeProg, 0
            );
         }

         // 2. 实心星矢 HDR 轴心柱 + 八面晶锋 + 双反向 3D 螺旋能量带
         if (s.shaftAlpha > 0.01F && s.shaftRadius > 0.02F) {
            float stepDown = (s.plungeFrac >= 0.99F) ? 1.65F : 0.0F;
            this.tmpHead.set(this.tmpLaunch).lerp(this.tmpImpact, s.plungeFrac).fma(-stepDown, this.tmpAxisUp);
            float tailDrop = smoothstep(0.45F, 1.0F, s.pinchProg) * 0.14F;
            this.tmpTail.set(this.tmpLaunch).lerp(this.tmpImpact, tailDrop);

            Vector3f mid = new Vector3f(this.tmpHead).lerp(this.tmpTail, 0.5F);
            float drawnR = this.computeCompensatedRadius(mid, s.shaftRadius, compScratch);
            float topR = drawnR * Mth.lerp(s.pinchProg, 0.86F, 0.42F);
            // 略微外扩 +0.006m 贴合共享 D24，杜绝斜角 Z-fighting
            verts += this.emitCylinder(
               b, this.tmpHead, this.tmpTail, drawnR * 0.96F + 0.006F, topR + 0.006F, SHAFT_SEGS,
               Math.min(1.0F, s.energyEnv), compScratch[0], s.seed01, s.shaftAlpha,
               ROLE_SHAFT, s.pinchProg, 0
            );

            float headAlpha = s.shaftAlpha * (1.0F - smoothstep(0.15F, 0.55F, s.pinchProg));
            if (headAlpha > 0.02F) {
               Vector3f crystalTip = new Vector3f(this.tmpLaunch).lerp(this.tmpImpact, s.plungeFrac);
               verts += this.emitCrystalSpearhead(
                  b, crystalTip, drawnR * 2.20F, Math.max(2.65F, drawnR * 7.9F),
                  Math.min(1.0F, s.energyEnv), compScratch[0], s.seed01, headAlpha
               );
            }

            // 2 道绕矛反向螺旋 3D 能量带（经共享 D24 自动被不透光矛体真前后遮挡！）
            float helixAlpha = s.shaftAlpha * (1.0F - smoothstep(0.30F, 0.85F, s.pinchProg));
            if (helixAlpha > 0.02F) {
               for (int strand = 0; strand < 2; strand++) {
                  verts += this.emitHelicalRibbon(
                     b, this.tmpHead, this.tmpTail, drawnR * (1.75F + strand * 0.42F),
                     Math.max(0.16F, drawnR * 0.44F), frame.time, strand,
                     Math.min(1.0F, s.energyEnv), compScratch[0], s.seed01, helixAlpha
                  );
               }
            }
         }

         // 3. 贯地 3 圈 6 波长薄膜虹彩冲击激波环
         if (s.shockAge01 >= 0.0F && s.shockAge01 < 0.99F) {
            for (int rIdx = 0; rIdx < 3; rIdx++) {
               float localT = (s.shockAge01 - rIdx * 0.11F) / Math.max(0.25F, 1.0F - rIdx * 0.11F);
               if (localT <= 0.0F || localT >= 1.0F) {
                  continue;
               }
               float rFade = smoothstep(0.0F, 0.08F, localT) * (1.0F - smoothstep(0.45F, 1.0F, localT)) * s.globalAlpha;
               if (rFade <= 0.015F) {
                  continue;
               }
               float maxR = (11.2F + rIdx * 3.8F) * s.visualScale;
               float curR = 1.6F + easeOutCubic(localT) * maxR;
               float bandW = (1.45F + 0.65F * localT) * (1.0F - rIdx * 0.16F);
               float yLift = 0.16F + rIdx * 0.14F + localT * 0.35F;
               verts += this.emitGroundRing(
                  b, this.tmpImpact.x, this.tmpImpact.y + yLift, this.tmpImpact.z,
                  Math.max(0.25F, curR - bandW), curR,
                  1.0F, 1.0F, s.seed01, rFade, ROLE_SHOCK_RING, localT, rIdx
               );
            }
         }
      }

      MeshData rendered = b.build();
      if (rendered == null || verts == 0) {
         if (rendered != null) {
            rendered.close();
         }
         return 0;
      }
      if (this.hdrVbo == null) {
         this.hdrVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      this.hdrVbo.bind();
      this.hdrVbo.upload(rendered);
      VertexBuffer.unbind();
      return verts;
   }

   /** 绘制 Bucket 0（切向热浪空气畸变）至 {@code warpMask RGBA16F}。 */
   boolean renderWarp(FxFrame frame, EnginePipeline.RenderContext ctx, float globalScale) {
      if (this.warpVerts <= 0 || this.warpVbo == null || !EngineShaders.starSpearWarpReady()) {
         return false;
      }
      ShaderInstance shader = EngineShaders.starSpearWarp;
      if (shader == null) {
         return false;
      }
      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableCull();
      GL11.glCullFace(GL11.GL_BACK);
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
      FxPipeline.syncBlendCache();

      bindCommonUniforms(shader, frame, ctx);
      shader.safeGetUniform("WarpParams").set(globalScale, 1.05F, 0.0F, 0.0F);
      shader.apply();
      EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());

      this.warpVbo.bind();
      this.warpVbo.draw();
      VertexBuffer.unbind();
      shader.clear();
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      RenderSystem.disableCull();
      return true;
   }

   /** 绘制 Bucket 1（不透光暗核晶矛，写共享 D24）至 {@code body}。 */
   boolean renderBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (this.bodyVerts <= 0 || this.bodyVbo == null || !EngineShaders.starSpearReady()) {
         return false;
      }
      ShaderInstance shader = EngineShaders.starSpearBody;
      if (shader == null) {
         return false;
      }
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         GL11.glDepthFunc(GL11.GL_LESS);
         RenderSystem.depthMask(true);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.enableCull();
      GL11.glCullFace(GL11.GL_BACK);
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(
         GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
         GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA
      );
      FxPipeline.syncBlendCache();

      bindCommonUniforms(shader, frame, ctx);
      shader.safeGetUniform("SpearParams").set(0.0F, 1.0F, StellarisPhaseState.bladePhase(), 0.0F);
      shader.apply();
      EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());

      this.bodyVbo.bind();
      this.bodyVbo.draw();
      VertexBuffer.unbind();
      shader.clear();
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      RenderSystem.depthMask(false);
      RenderSystem.disableDepthTest();
      RenderSystem.disableCull();
      return true;
   }

   /** 绘制 Bucket 2（轴心白热 + 晶锋 + 螺旋带 + 6 波长切地激波环，读共享 D24 真自遮挡）至 {@code hdrGeo}。 */
   boolean renderHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      if (this.hdrVerts <= 0 || this.hdrVbo == null || !EngineShaders.starSpearReady()) {
         return false;
      }
      ShaderInstance shader = EngineShaders.starSpearHdr;
      if (shader == null) {
         return false;
      }
      if (ctx.hasGeoDepth()) {
         RenderSystem.enableDepthTest();
         GL11.glDepthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(false);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
      FxPipeline.syncBlendCache();

      bindCommonUniforms(shader, frame, ctx);
      shader.safeGetUniform("SpearParams").set(1.0F, 1.15F, StellarisPhaseState.bladePhase(), 0.0F);
      shader.apply();
      EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());

      this.hdrVbo.bind();
      this.hdrVbo.draw();
      VertexBuffer.unbind();
      shader.clear();
      GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      GL11.glDepthFunc(GL11.GL_LESS);
      RenderSystem.disableDepthTest();
      return true;
   }

   private static void bindCommonUniforms(ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx) {
      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, ctx.reliefMetaTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      float fx = (float)(frame.camera.x - Math.floor(frame.camera.x / 64.0) * 64.0);
      float fy = (float)(frame.camera.y - Math.floor(frame.camera.y / 64.0) * 64.0);
      float fz = (float)(frame.camera.z - Math.floor(frame.camera.z / 64.0) * 64.0);
      shader.safeGetUniform("CameraFrac").set(fx, fy, fz, 0.0F);
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
   }

   void destroy() {
      if (!RenderSystem.isOnRenderThread()) {
         return;
      }
      if (this.warpVbo != null) {
         this.warpVbo.close();
         this.warpVbo = null;
      }
      if (this.bodyVbo != null) {
         this.bodyVbo.close();
         this.bodyVbo = null;
      }
      if (this.hdrVbo != null) {
         this.hdrVbo.close();
         this.hdrVbo = null;
      }
      this.warpVerts = 0;
      this.bodyVerts = 0;
      this.hdrVerts = 0;
   }

   // ─────────────────────────── 几何图元生成（严格外法线 CCW） ───────────────────────────

   private int emitCylinder(
      BufferBuilder b,
      Vector3f bot, Vector3f top,
      float rBot, float rTop,
      int segs,
      float energy, float comp, float seed, float alpha,
      int role, float pinch, int subIdx
   ) {
      int pinchPack = pack01(pinch);
      int verts = 0;
      for (int i = 0; i < segs; i++) {
         float u0 = i / (float)segs;
         float u1 = (i + 1) / (float)segs;
         float a0 = u0 * Mth.TWO_PI;
         float a1 = u1 * Mth.TWO_PI;
         float c0 = Mth.cos(a0);
         float s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1);
         float s1 = Mth.sin(a1);

         this.tmpN0.set(this.tmpRight).mul(c0).fma(s0, this.tmpFwd);
         this.tmpN1.set(this.tmpRight).mul(c1).fma(s1, this.tmpFwd);

         this.tmpP00.set(bot).fma(rBot, this.tmpN0);
         this.tmpP10.set(bot).fma(rBot, this.tmpN1);
         this.tmpP11.set(top).fma(rTop, this.tmpN1);
         this.tmpP01.set(top).fma(rTop, this.tmpN0);

         int fBot = pack01(1.0F);
         int fTop = pack01(0.02F); // 天顶发端平滑羽化归零，杜绝半空平切断柱
         putV(b, this.tmpP00, energy, comp, seed, alpha, u0, 0.0F, role, pinchPack, fBot, subIdx, this.tmpN0);
         putV(b, this.tmpP10, energy, comp, seed, alpha, u1, 0.0F, role, pinchPack, fBot, subIdx, this.tmpN1);
         putV(b, this.tmpP11, energy, comp, seed, alpha, u1, 1.0F, role, pinchPack, fTop, subIdx, this.tmpN1);

         putV(b, this.tmpP00, energy, comp, seed, alpha, u0, 0.0F, role, pinchPack, fBot, subIdx, this.tmpN0);
         putV(b, this.tmpP11, energy, comp, seed, alpha, u1, 1.0F, role, pinchPack, fTop, subIdx, this.tmpN1);
         putV(b, this.tmpP01, energy, comp, seed, alpha, u0, 1.0F, role, pinchPack, fTop, subIdx, this.tmpN0);
         verts += 6;
      }
      return verts;
   }

   /** 沿矛轴前端构筑 4 棱八面体晶锋箭头（下尖锥 + 上倒锥，严格外法线 CCW）。 */
   private int emitCrystalSpearhead(
      BufferBuilder b,
      Vector3f tipPos,
      float midRadius,
      float totalLen,
      float energy, float comp, float seed, float alpha
   ) {
      Vector3f tip = new Vector3f(tipPos).fma(-totalLen * 0.25F, this.tmpAxisUp);
      Vector3f midCenter = new Vector3f(tipPos).fma(totalLen * 0.32F, this.tmpAxisUp);
      Vector3f backTip = new Vector3f(tipPos).fma(totalLen * 0.88F, this.tmpAxisUp);
      int fFull = pack01(1.0F);
      int verts = 0;

      for (int i = 0; i < 4; i++) {
         float a0 = i * Mth.HALF_PI + 0.35F;
         float a1 = (i + 1) * Mth.HALF_PI + 0.35F;
         this.tmpN0.set(this.tmpRight).mul(Mth.cos(a0)).fma(Mth.sin(a0), this.tmpFwd);
         this.tmpN1.set(this.tmpRight).mul(Mth.cos(a1)).fma(Mth.sin(a1), this.tmpFwd);
         this.tmpP00.set(midCenter).fma(midRadius, this.tmpN0);
         this.tmpP10.set(midCenter).fma(midRadius, this.tmpN1);

         Vector3f faceNBot = new Vector3f(this.tmpP10).sub(tip).cross(new Vector3f(this.tmpP00).sub(tip)).normalize();
         // 下尖锥（从尖端向上展开：tip → p10 → p00 外法线向外）
         putV(b, tip, energy, comp, seed, alpha, 0.5F, 0.0F, ROLE_CRYSTAL_HEAD, 0, fFull, i, faceNBot);
         putV(b, this.tmpP10, energy, comp, seed, alpha, 1.0F, 0.45F, ROLE_CRYSTAL_HEAD, 0, fFull, i, faceNBot);
         putV(b, this.tmpP00, energy, comp, seed, alpha, 0.0F, 0.45F, ROLE_CRYSTAL_HEAD, 0, fFull, i, faceNBot);

         // 上倒锥（p00 → p10 → backTip 外法线向外）
         Vector3f faceNTop = new Vector3f(this.tmpP10).sub(this.tmpP00).cross(new Vector3f(backTip).sub(this.tmpP00)).normalize();
         putV(b, this.tmpP00, energy, comp, seed, alpha, 0.0F, 0.45F, ROLE_CRYSTAL_HEAD, 0, fFull, i, faceNTop);
         putV(b, this.tmpP10, energy, comp, seed, alpha, 1.0F, 0.45F, ROLE_CRYSTAL_HEAD, 0, fFull, i, faceNTop);
         putV(b, backTip, energy, comp, seed, alpha, 0.5F, 1.0F, ROLE_CRYSTAL_HEAD, 0, fFull, i, faceNTop);
         verts += 6;
      }
      return verts;
   }

   /** 沿矛轴反向螺旋缠绕的面向相机 3D 能量丝带。 */
   private int emitHelicalRibbon(
      BufferBuilder b,
      Vector3f bot, Vector3f top,
      float helixR, float halfW,
      float timeSec, int strand,
      float energy, float comp, float seed, float alpha
   ) {
      float dirSign = (strand == 0) ? 1.0F : -1.0F;
      float turns = 3.2F + strand * 0.8F;
      float phase0 = seed * Mth.TWO_PI + strand * Mth.PI + timeSec * (5.2F * dirSign);
      int verts = 0;

      Vector3f prevL = new Vector3f();
      Vector3f prevR = new Vector3f();
      Vector3f curL = new Vector3f();
      Vector3f curR = new Vector3f();
      Vector3f curC = new Vector3f();
      Vector3f tang = new Vector3f();

      for (int step = 0; step <= HELIX_STEPS; step++) {
         float t = step / (float)HELIX_STEPS;
         float ang = phase0 + t * turns * Mth.TWO_PI * dirSign;
         float rLocal = helixR * (0.65F + 0.55F * Mth.sin(t * Mth.PI));
         float c = Mth.cos(ang);
         float s = Mth.sin(ang);

         curC.set(bot).lerp(top, t)
            .fma(c * rLocal, this.tmpRight)
            .fma(s * rLocal, this.tmpFwd);
         tang.set(this.tmpAxisUp).mul(1.0F)
            .fma(-s * dirSign * 0.65F, this.tmpRight)
            .fma(c * dirSign * 0.65F, this.tmpFwd).normalize();

         this.tmpCamDir.set(-curC.x, -curC.y, -curC.z);
         if (this.tmpCamDir.lengthSquared() > 1.0E-5F) {
            this.tmpCamDir.normalize();
         } else {
            this.tmpCamDir.set(0.0F, 0.0F, 1.0F);
         }
         this.tmpSide.set(tang).cross(this.tmpCamDir);
         if (this.tmpSide.lengthSquared() < 1.0E-5F) {
            this.tmpSide.set(this.tmpRight);
         } else {
            this.tmpSide.normalize();
         }

         float taper = Mth.sin(t * Mth.PI);
         float hw = halfW * (0.30F + 0.70F * taper);
         curL.set(curC).fma(-hw, this.tmpSide);
         curR.set(curC).fma(hw, this.tmpSide);

         if (step > 0) {
            float tPrev = (step - 1) / (float)HELIX_STEPS;
            int fPrev = pack01(Mth.sin(tPrev * Mth.PI));
            int fCur = pack01(taper);
            putV(b, prevL, energy, comp, seed, alpha, 0.0F, tPrev, ROLE_HELIX, 0, fPrev, strand, this.tmpCamDir);
            putV(b, prevR, energy, comp, seed, alpha, 1.0F, tPrev, ROLE_HELIX, 0, fPrev, strand, this.tmpCamDir);
            putV(b, curR, energy, comp, seed, alpha, 1.0F, t, ROLE_HELIX, 0, fCur, strand, this.tmpCamDir);

            putV(b, prevL, energy, comp, seed, alpha, 0.0F, tPrev, ROLE_HELIX, 0, fPrev, strand, this.tmpCamDir);
            putV(b, curR, energy, comp, seed, alpha, 1.0F, t, ROLE_HELIX, 0, fCur, strand, this.tmpCamDir);
            putV(b, curL, energy, comp, seed, alpha, 0.0F, t, ROLE_HELIX, 0, fCur, strand, this.tmpCamDir);
            verts += 6;
         }
         prevL.set(curL);
         prevR.set(curR);
      }
      return verts;
   }

   /** 面向相机的单段瞄准引导针丝。 */
   private int emitBillboardRibbon(
      BufferBuilder b,
      Vector3f start, Vector3f end,
      float halfW,
      float energy, float comp, float seed, float alpha,
      int role, float pinch, int subIdx
   ) {
      Vector3f mid = new Vector3f(start).lerp(end, 0.5F);
      this.tmpCamDir.set(-mid.x, -mid.y, -mid.z);
      if (this.tmpCamDir.lengthSquared() > 1.0E-5F) {
         this.tmpCamDir.normalize();
      } else {
         this.tmpCamDir.set(0.0F, 0.0F, 1.0F);
      }
      this.tmpSide.set(this.tmpAxisUp).cross(this.tmpCamDir);
      if (this.tmpSide.lengthSquared() < 1.0E-5F) {
         this.tmpSide.set(this.tmpRight);
      } else {
         this.tmpSide.normalize();
      }
      this.tmpP00.set(start).fma(-halfW, this.tmpSide);
      this.tmpP10.set(start).fma(halfW, this.tmpSide);
      this.tmpP11.set(end).fma(halfW, this.tmpSide);
      this.tmpP01.set(end).fma(-halfW, this.tmpSide);
      int fFull = pack01(1.0F);
      int pPack = pack01(pinch);
      putV(b, this.tmpP00, energy, comp, seed, alpha, 0.0F, 0.0F, role, pPack, fFull, subIdx, this.tmpCamDir);
      putV(b, this.tmpP10, energy, comp, seed, alpha, 1.0F, 0.0F, role, pPack, fFull, subIdx, this.tmpCamDir);
      putV(b, this.tmpP11, energy, comp, seed, alpha, 1.0F, 1.0F, role, pPack, fFull, subIdx, this.tmpCamDir);

      putV(b, this.tmpP00, energy, comp, seed, alpha, 0.0F, 0.0F, role, pPack, fFull, subIdx, this.tmpCamDir);
      putV(b, this.tmpP11, energy, comp, seed, alpha, 1.0F, 1.0F, role, pPack, fFull, subIdx, this.tmpCamDir);
      putV(b, this.tmpP01, energy, comp, seed, alpha, 0.0F, 1.0F, role, pPack, fFull, subIdx, this.tmpCamDir);
      return 6;
   }

   /** 贴地水平圆环（严格 +Y CCW）。 */
   private int emitGroundRing(
      BufferBuilder b,
      float cx, float cy, float cz,
      float rIn, float rOut,
      float energy, float comp, float seed, float alpha,
      int role, float progress, int subIdx
   ) {
      int pPack = pack01(progress);
      int fFull = pack01(1.0F);
      this.tmpN0.set(0.0F, 1.0F, 0.0F);
      int verts = 0;
      for (int i = 0; i < RING_SEGS; i++) {
         float u0 = i / (float)RING_SEGS;
         float u1 = (i + 1) / (float)RING_SEGS;
         float a0 = u0 * Mth.TWO_PI;
         float a1 = u1 * Mth.TWO_PI;
         float c0 = Mth.cos(a0);
         float s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1);
         float s1 = Mth.sin(a1);

         this.tmpP00.set(cx + c0 * rIn, cy, cz + s0 * rIn);
         this.tmpP10.set(cx + c0 * rOut, cy, cz + s0 * rOut);
         this.tmpP11.set(cx + c1 * rOut, cy, cz + s1 * rOut);
         this.tmpP01.set(cx + c1 * rIn, cy, cz + s1 * rIn);

         // +Y 向上 CCW：p00 → p01 → p11 / p00 → p11 → p10
         putV(b, this.tmpP00, energy, comp, seed, alpha, u0, 0.0F, role, pPack, fFull, subIdx, this.tmpN0);
         putV(b, this.tmpP01, energy, comp, seed, alpha, u1, 0.0F, role, pPack, fFull, subIdx, this.tmpN0);
         putV(b, this.tmpP11, energy, comp, seed, alpha, u1, 1.0F, role, pPack, fFull, subIdx, this.tmpN0);

         putV(b, this.tmpP00, energy, comp, seed, alpha, u0, 0.0F, role, pPack, fFull, subIdx, this.tmpN0);
         putV(b, this.tmpP11, energy, comp, seed, alpha, u1, 1.0F, role, pPack, fFull, subIdx, this.tmpN0);
         putV(b, this.tmpP10, energy, comp, seed, alpha, u0, 1.0F, role, pPack, fFull, subIdx, this.tmpN0);
         verts += 6;
      }
      return verts;
   }

   /** 垂直于矛轴的天顶星座发射聚能环。 */
   private int emitOrientedRing(
      BufferBuilder b,
      Vector3f center,
      float rIn, float rOut,
      float energy, float comp, float seed, float alpha,
      int role, float progress, int subIdx
   ) {
      int pPack = pack01(progress);
      int fFull = pack01(1.0F);
      int verts = 0;
      for (int i = 0; i < RING_SEGS; i++) {
         float u0 = i / (float)RING_SEGS;
         float u1 = (i + 1) / (float)RING_SEGS;
         float a0 = u0 * Mth.TWO_PI;
         float a1 = u1 * Mth.TWO_PI;
         this.tmpN0.set(this.tmpRight).mul(Mth.cos(a0)).fma(Mth.sin(a0), this.tmpFwd);
         this.tmpN1.set(this.tmpRight).mul(Mth.cos(a1)).fma(Mth.sin(a1), this.tmpFwd);

         this.tmpP00.set(center).fma(rIn, this.tmpN0);
         this.tmpP10.set(center).fma(rOut, this.tmpN0);
         this.tmpP11.set(center).fma(rOut, this.tmpN1);
         this.tmpP01.set(center).fma(rIn, this.tmpN1);

         putV(b, this.tmpP00, energy, comp, seed, alpha, u0, 0.0F, role, pPack, fFull, subIdx, this.tmpAxisUp);
         putV(b, this.tmpP10, energy, comp, seed, alpha, u0, 1.0F, role, pPack, fFull, subIdx, this.tmpAxisUp);
         putV(b, this.tmpP11, energy, comp, seed, alpha, u1, 1.0F, role, pPack, fFull, subIdx, this.tmpAxisUp);

         putV(b, this.tmpP00, energy, comp, seed, alpha, u0, 0.0F, role, pPack, fFull, subIdx, this.tmpAxisUp);
         putV(b, this.tmpP11, energy, comp, seed, alpha, u1, 1.0F, role, pPack, fFull, subIdx, this.tmpAxisUp);
         putV(b, this.tmpP01, energy, comp, seed, alpha, u1, 0.0F, role, pPack, fFull, subIdx, this.tmpAxisUp);
         verts += 6;
      }
      return verts;
   }

   private static void putV(
      BufferBuilder b,
      Vector3f p,
      float r, float g, float bl, float a,
      float u, float v,
      int uv1x, int uv1y,
      int uv2x, int uv2y,
      Vector3f n
   ) {
      b.addVertex(p.x, p.y, p.z)
         .setColor(Mth.clamp(r, 0.0F, 1.0F), Mth.clamp(g, 0.0F, 1.0F), Mth.clamp(bl, 0.0F, 1.0F), Mth.clamp(a, 0.0F, 1.0F))
         .setUv(u, v)
         .setUv1(uv1x, uv1y)
         .setUv2(uv2x, uv2y)
         .setNormal(n.x, n.y, n.z);
   }

   private static int pack01(float value) {
      return Mth.clamp(Math.round(value * 30000.0F), 0, 30000);
   }

   private static float smoothstep(float edge0, float edge1, float x) {
      if (edge1 <= edge0) {
         return x >= edge1 ? 1.0F : 0.0F;
      }
      float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   private static float easeOutCubic(float t) {
      float u = 1.0F - Mth.clamp(t, 0.0F, 1.0F);
      return 1.0F - u * u * u;
   }
}
