package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 魔龙夜陨 V4 雕塑龙首静态 GPU VBO 加载与渲染器。
 * <p>
 * 负责读取 {@code assets/annihilationblade/meshes/nightfall/dragon_head_v4.nfmesh}，
 * 将上颅与独立可动下颌各自上传至静态 {@link VertexBuffer}，每帧仅通过 {@code LocalMat} 与 {@code HeadState}
 * 驱动骨骼姿态、实时下颌张口动画、三态形态切换与 HDR 自发光，减少 CPU 每帧顶点重建开销。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallDragonHeadMesh {
   public static final NightfallDragonHeadMesh INSTANCE = new NightfallDragonHeadMesh();
   public static final int PART_SCULPT_HEAD = 7;

   public static final ResourceLocation MESH_LOCATION = ResourceLocation.fromNamespaceAndPath(
      Annihilationblade.MODID, "meshes/nightfall/dragon_head_v4.nfmesh"
   );

   private static final int MAGIC = ('N' << 24) | ('F' << 16) | ('H' << 8) | '4';
   private static final Matrix4f IDENTITY = new Matrix4f().identity();

   private volatile @Nullable ParsedMesh pendingMesh;
   private volatile boolean loadAttempted;
   private volatile boolean reloadRequested;

   @Nullable private VertexBuffer skullVbo;
   @Nullable private VertexBuffer jawVbo;
   private int skullTriVerts;
   private int jawTriVerts;

   // 局部坐标锚点（与 .nfmesh 同步）
   private final Vector3f jawPivotLocal = new Vector3f(0.0F, -0.26F, 1.00F);
   private final Vector3f headCenterLocal = new Vector3f(0.0F, 0.14F, 0.85F);
   private final Vector3f leftEyeLocal = new Vector3f(0.353F, 0.360F, 1.003F);
   private final Vector3f rightEyeLocal = new Vector3f(-0.353F, 0.360F, 1.003F);
   private final Vector3f mouthCoreLocal = new Vector3f(0.0F, -0.027F, 2.206F);
   private final Vector3f leftHornTipLocal = new Vector3f(1.021F, 1.272F, -1.741F);
   private final Vector3f rightHornTipLocal = new Vector3f(-1.021F, 1.272F, -1.741F);
   private final Vector3f leftWhiskerRootLocal = new Vector3f(0.240F, -0.020F, 1.720F);
   private final Vector3f rightWhiskerRootLocal = new Vector3f(-0.240F, -0.020F, 1.720F);

   private final Vector3f tmpFwd = new Vector3f();
   private final Vector3f tmpOrigin = new Vector3f();
   private final Matrix4f tmpJawRot = new Matrix4f();

   // 动态东方长龙须 10 环复用缓冲（合批进脊椎动态 VBO，随时间飘逸摆动）
   private static final int WHISKER_RINGS = 10;
   private static final int WHISKER_SIDES = 4;
   private final Vector3f[] whiskerPts = new Vector3f[WHISKER_RINGS];
   private final Vector3f[][] whiskerRings = new Vector3f[WHISKER_RINGS][WHISKER_SIDES];
   private final Vector3f tmpTan = new Vector3f();
   private final Vector3f tmpRight = new Vector3f();
   private final Vector3f tmpUp = new Vector3f();
   private final Vector3f tmpNorm = new Vector3f();

   private NightfallDragonHeadMesh() {
      for (int i = 0; i < WHISKER_RINGS; i++) {
         this.whiskerPts[i] = new Vector3f();
         for (int j = 0; j < WHISKER_SIDES; j++) {
            this.whiskerRings[i][j] = new Vector3f();
         }
      }
   }

   /** 资源重载回调：在资源线程预读二进制网格，渲染线程下次绘制时自动重建静态 GPU VBO。 */
   public void onResourceReload(@Nullable ResourceProvider provider) {
      this.reloadRequested = true;
      this.loadAttempted = true;
      if (provider == null) {
         this.pendingMesh = null;
         return;
      }
      Optional<Resource> opt = provider.getResource(MESH_LOCATION);
      if (opt.isEmpty()) {
         this.pendingMesh = null;
         Annihilationblade.LOGGER.warn("[Nightfall Engine] Sculpted dragon head asset missing: {}", MESH_LOCATION);
         return;
      }
      try (InputStream in = opt.get().open()) {
         ParsedMesh parsed = parseBinary(in);
         this.pendingMesh = parsed;
         applyAnchors(parsed);
         Annihilationblade.LOGGER.info(
            "[Nightfall Engine] Loaded V4 dragon head mesh: skullTris={}, jawTris={}",
            parsed.skull.indices.length / 3,
            parsed.jaw.indices.length / 3
         );
      } catch (IOException | RuntimeException ex) {
         this.pendingMesh = null;
         Annihilationblade.LOGGER.error("[Nightfall Engine] Failed to parse V4 dragon head mesh: {}", ex.toString());
      }
   }

   /** 若尚未加载且 Minecraft 资源管理器可用，则延迟读取一次。 */
   private void ensureLoadedFromMcIfNeeded() {
      if (this.loadAttempted) {
         return;
      }
      Minecraft mc = Minecraft.getInstance();
      if (mc != null && mc.getResourceManager() != null) {
         onResourceReload(mc.getResourceManager());
      }
   }

   /** 渲染线程调用：确保静态 GPU VBO 已上传并可用。 */
   public boolean ensureUploaded() {
      ensureLoadedFromMcIfNeeded();
      if (this.reloadRequested) {
         releaseVbos();
         this.reloadRequested = false;
      }
      ParsedMesh pending = this.pendingMesh;
      if (pending != null) {
         this.pendingMesh = null;
         uploadSubmesh(pending.skull, true);
         uploadSubmesh(pending.jaw, false);
      }
      return this.skullVbo != null && this.skullTriVerts > 0;
   }

   /** 是否已解析或上传可用（用于在构建脊椎网格前决定是否跳过旧版程序化龙颅）。 */
   public boolean isAvailable() {
      ensureLoadedFromMcIfNeeded();
      return (this.skullVbo != null && this.skullTriVerts > 0) || this.pendingMesh != null;
   }

   /** 释放静态 GPU VBO（例如登出或重新加载资源时调用）。 */
   public void releaseVbos() {
      if (this.skullVbo != null) {
         this.skullVbo.close();
         this.skullVbo = null;
      }
      if (this.jawVbo != null) {
         this.jawVbo.close();
         this.jawVbo = null;
      }
      this.skullTriVerts = 0;
      this.jawTriVerts = 0;
   }

   public Vector3f leftWhiskerRootLocal() {
      return this.leftWhiskerRootLocal;
   }

   public Vector3f rightWhiskerRootLocal() {
      return this.rightWhiskerRootLocal;
   }

   /**
    * 基于脊椎第 0 节 RMF 标架计算上颅与可动下颌的相机相对变换矩阵，并同步写入实时锚点。
    * 标架约定：{@code binormal} 对应局部 +X（左翼侧），{@code up} 对应局部 +Y，{@code -tangent} 对应局部 +Z（吻尖前向），行列式为 +1。
    */
   public void computeHeadTransforms(
      Vector3f p0,
      Vector3f binormal,
      Vector3f up,
      Vector3f tangent,
      float refRad,
      float jawPhase,
      float action,
      Matrix4f outSkullMat,
      Matrix4f outJawMat,
      @Nullable DraconicSpineBuilder.HeadAnchors anchorsOut
   ) {
      // 按颈部参考半径等比缩放 V4 龙首，下限放宽至 0.08 兼顾 2.3m 游龙与大型龙躯头身比例
      float hs = Math.max(0.08F, refRad * 1.66F);
      this.tmpFwd.set(tangent).negate();
      // 颈口原点向后回嵌 0.30*refRad，使龙颈第 0 节紧密嵌入护颈领甲内部
      this.tmpOrigin.set(p0).fma(-refRad * 0.30F, this.tmpFwd);

      outSkullMat.set(
         binormal.x * hs, binormal.y * hs, binormal.z * hs, 0.0F,
         up.x * hs, up.y * hs, up.z * hs, 0.0F,
         this.tmpFwd.x * hs, this.tmpFwd.y * hs, this.tmpFwd.z * hs, 0.0F,
         this.tmpOrigin.x, this.tmpOrigin.y, this.tmpOrigin.z, 1.0F
      );

      // 实时下颌微张合呼吸动画：V4 几何本身自带咆哮开口，旋转范围收束在 [-2°, +3.8°] 防止口腔扯缝
      float breath = Mth.sin(jawPhase);
      float jawPitchRad = Mth.lerp(action, -0.006F + 0.024F * breath, 0.032F + 0.030F * breath);

      this.tmpJawRot.identity()
         .translate(this.jawPivotLocal.x, this.jawPivotLocal.y, this.jawPivotLocal.z)
         .rotateX(jawPitchRad)
         .translate(-this.jawPivotLocal.x, -this.jawPivotLocal.y, -this.jawPivotLocal.z);
      outSkullMat.mul(this.tmpJawRot, outJawMat);

      if (anchorsOut != null) {
         outSkullMat.transformPosition(this.headCenterLocal, anchorsOut.headCenterRel);
         outSkullMat.transformPosition(this.leftEyeLocal, anchorsOut.leftEyeRel);
         outSkullMat.transformPosition(this.rightEyeLocal, anchorsOut.rightEyeRel);
         outJawMat.transformPosition(this.mouthCoreLocal, anchorsOut.mouthCoreRel);
         outSkullMat.transformPosition(this.leftHornTipLocal, anchorsOut.leftHornTipRel);
         outSkullMat.transformPosition(this.rightHornTipLocal, anchorsOut.rightHornTipRel);
         anchorsOut.valid = true;
      }
   }

   /**
    * 从 V4 雕塑龙首左右吻侧根部发射 10 环平滑 S 曲线动态东方长龙须，并写入须梢实时锚点。
    * 返回提交到动态脊椎缓冲区的顶点数。
    */
   public int emitAnimatedWhiskers(
      BufferBuilder builder,
      Matrix4f skullMat,
      float wavePhase,
      DraconicSpineBuilder.SpineStyle style,
      @Nullable DraconicSpineBuilder.HeadAnchors anchorsOut
   ) {
      int verts = 0;
      float headScale = Mth.sqrt(
         skullMat.m00() * skullMat.m00()
            + skullMat.m01() * skullMat.m01()
            + skullMat.m02() * skullMat.m02()
      );
      float radScale = Mth.clamp(headScale / 0.56F, 0.24F, 1.35F);
      for (int side = -1; side <= 1; side += 2) {
         // V4 局部坐标系中 +X 为左翼侧、-X 为右翼侧
         boolean isLeft = (side > 0);
         Vector3f root = isLeft ? this.leftWhiskerRootLocal : this.rightWhiskerRootLocal;
         float s = isLeft ? 1.0F : -1.0F;
         for (int r = 0; r < WHISKER_RINGS; r++) {
            float t = (float)r / (float)(WHISKER_RINGS - 1);
            float sway = t * t * Mth.sin(wavePhase - t * 4.8F + (isLeft ? 0.0F : 1.35F));
            float lift = t * t * Mth.cos(wavePhase * 0.78F - t * 4.1F + (isLeft ? 0.6F : 2.1F));
            float lx = root.x + s * (1.16F * (float)Math.pow(t, 0.78D) + 0.24F * sway);
            float ly = root.y - 0.22F * Mth.sin(t * (float)Math.PI * 1.35F) + 0.22F * lift;
            float lz = root.z - 2.55F * t;
            skullMat.transformPosition(lx, ly, lz, this.whiskerPts[r]);
         }
         for (int r = 0; r < WHISKER_RINGS; r++) {
            if (r == 0) {
               this.tmpTan.set(this.whiskerPts[1]).sub(this.whiskerPts[0]);
            } else if (r == WHISKER_RINGS - 1) {
               this.tmpTan.set(this.whiskerPts[r]).sub(this.whiskerPts[r - 1]);
            } else {
               this.tmpTan.set(this.whiskerPts[r + 1]).sub(this.whiskerPts[r - 1]);
            }
            DraconicSpineBuilder.safeNormalize(this.tmpTan, 0.0F, 0.0F, -1.0F);
            // 首环沿颅骨上轴定向，后续各环将上一环的上轴投影到新截面。
            if (r == 0) {
               skullMat.transformDirection(0.0F, 1.0F, 0.0F, this.tmpUp);
            }
            this.tmpRight.set(this.tmpTan).cross(this.tmpUp);
            DraconicSpineBuilder.safeNormalize(this.tmpRight, 1.0F, 0.0F, 0.0F);
            this.tmpUp.set(this.tmpRight).cross(this.tmpTan);
            DraconicSpineBuilder.safeNormalize(this.tmpUp, 0.0F, 1.0F, 0.0F);

            float t = (float)r / (float)(WHISKER_RINGS - 1);
            float rad = ((r == WHISKER_RINGS - 1) ? 0.004F : (0.024F * (1.0F - 0.80F * t))) * radScale;
            for (int k = 0; k < WHISKER_SIDES; k++) {
               float ang = (float)(k * Math.PI * 2.0D / WHISKER_SIDES);
               this.whiskerRings[r][k].set(this.whiskerPts[r])
                  .fma(Mth.cos(ang) * rad, this.tmpRight)
                  .fma(Mth.sin(ang) * rad, this.tmpUp);
            }
         }
         for (int r = 0; r < WHISKER_RINGS - 1; r++) {
            float v0 = (float)r / (float)(WHISKER_RINGS - 1);
            float v1 = (float)(r + 1) / (float)(WHISKER_RINGS - 1);
            int rim = Mth.clamp(Math.round(Mth.lerp(0.5F * (v0 + v1), 108.0F, 174.0F)), 0, 255);
            for (int k = 0; k < WHISKER_SIDES; k++) {
               int kn = (k + 1) % WHISKER_SIDES;
               float u0 = (float)k / (float)WHISKER_SIDES;
               float u1 = (float)(k + 1) / (float)WHISKER_SIDES;
               Vector3f a = this.whiskerRings[r][k];
               Vector3f b = this.whiskerRings[r + 1][k];
               Vector3f c = this.whiskerRings[r + 1][kn];
               Vector3f d = this.whiskerRings[r][kn];
               DraconicSpineBuilder.computeTriNormal(a, b, c, this.tmpNorm);
               DraconicSpineBuilder.emitTriStatic(builder, a, this.tmpNorm, u0, v0, b, this.tmpNorm, u0, v1, c, this.tmpNorm, u1, v1, style, DraconicSpineBuilder.PART_EYE_WHISKER, rim);
               DraconicSpineBuilder.computeTriNormal(a, c, d, this.tmpNorm);
               DraconicSpineBuilder.emitTriStatic(builder, a, this.tmpNorm, u0, v0, c, this.tmpNorm, u1, v1, d, this.tmpNorm, u1, v0, style, DraconicSpineBuilder.PART_EYE_WHISKER, rim);
               verts += 6;
            }
         }
         if (anchorsOut != null) {
            if (isLeft) {
               anchorsOut.leftWhiskerTipRel.set(this.whiskerPts[WHISKER_RINGS - 1]);
            } else {
               anchorsOut.rightWhiskerTipRel.set(this.whiskerPts[WHISKER_RINGS - 1]);
            }
         }
      }
      return verts;
   }

   public String statusText() {
      if (this.skullVbo != null && this.skullTriVerts > 0) {
         return "gpu(" + (this.skullTriVerts / 3) + "+" + (this.jawTriVerts / 3) + "tris)";
      }
      return this.pendingMesh != null ? "pending" : "fallback";
   }

   /** 绘制 V4 雕塑龙首不透明实体（Body D24 通道）。 */
   public boolean renderBody(
      Matrix4f skullMat,
      Matrix4f jawMat,
      DraconicSpineBuilder.SpineStyle style,
      FxFrame frame,
      EnginePipeline.RenderContext ctx
   ) {
      if (NightfallShaders.dragonBody == null || style.alpha() <= 0.004F || !ensureUploaded()) {
         return false;
      }
      drawHeadVbos(NightfallShaders.dragonBody, skullMat, jawMat, style, frame, ctx, true, 1.0F, false, true);
      return true;
   }

   /**
    * 供常驻奇观调用：支持常态写入 D24 以及 F5 近距两步 Depth Pre-Pass（Pass A 仅写深度 / Pass B 表层平滑预乘）。
    */
   public boolean renderPresenceBody(
      Matrix4f skullMat,
      Matrix4f jawMat,
      DraconicSpineBuilder.SpineStyle style,
      boolean depthPrePass,
      boolean writeDepth,
      FxFrame frame,
      EnginePipeline.RenderContext ctx
   ) {
      if (NightfallShaders.dragonBody == null || style.alpha() <= 0.004F || !ensureUploaded()) {
         return false;
      }
      drawHeadVbos(NightfallShaders.dragonBody, skullMat, jawMat, style, frame, ctx, true, 1.0F, depthPrePass, writeDepth);
      return true;
   }

   /** 绘制 V4 雕塑龙首线性 HDR 辉光层（龙瞳、眼尾余焰、咽喉暗火与龙角锋芒）。 */
   public boolean renderHdr(
      Matrix4f skullMat,
      Matrix4f jawMat,
      DraconicSpineBuilder.SpineStyle style,
      float hdrGain,
      FxFrame frame,
      EnginePipeline.RenderContext ctx
   ) {
      if (NightfallShaders.dragonHdr == null || style.alpha() <= 0.004F || !ensureUploaded()) {
         return false;
      }
      drawHeadVbos(NightfallShaders.dragonHdr, skullMat, jawMat, style, frame, ctx, false, hdrGain, false, false);
      return true;
   }

   /** 基于给定上颅矩阵与下颌张角，计算 V4 雕塑龙首的可动下颌相机相对矩阵。 */
   public void computeJawMatrix(Matrix4f skullMat, float jawPitchRad, Matrix4f outJawMat) {
      this.tmpJawRot.identity()
         .translate(this.jawPivotLocal.x, this.jawPivotLocal.y, this.jawPivotLocal.z)
         .rotateX(jawPitchRad)
         .translate(-this.jawPivotLocal.x, -this.jawPivotLocal.y, -this.jawPivotLocal.z);
      skullMat.mul(this.tmpJawRot, outJawMat);
   }

   private void drawHeadVbos(
      ShaderInstance shader,
      Matrix4f skullMat,
      Matrix4f jawMat,
      DraconicSpineBuilder.SpineStyle style,
      FxFrame frame,
      EnginePipeline.RenderContext ctx,
      boolean bodyPass,
      float gain,
      boolean depthPrePass,
      boolean writeDepth
   ) {
      if (depthPrePass) {
         RenderSystem.colorMask(false, false, false, false);
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LESS);
         RenderSystem.depthMask(true);
         RenderSystem.enableCull();
         RenderSystem.disableBlend();
      } else {
         RenderSystem.colorMask(true, true, true, true);
         if (ctx.hasGeoDepth()) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(bodyPass && writeDepth);
         } else {
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
         }
         // V4 全部 189 个子网格均为封闭正体积外法线网格，启用背面剔除减少填充开销与内壁重叠
         RenderSystem.enableCull();
         GlGuard.syncBlendCache();
         RenderSystem.enableBlend();
         if (bodyPass) {
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
         } else {
            RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);
         }
      }

      float surge01 = Mth.clamp(style.pulseByte() / 255.0F, 0.0F, 1.0F);
      float seed01 = Mth.clamp(style.seedByte() / 255.0F, 0.0F, 1.0F);
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("DragonMeta").set(style.alpha(), style.formState01(), gain, ctx.noise3dTex() > 0 ? 1.0F : 0.0F);
      shader.safeGetUniform("HeadState").set(surge01, seed01, style.goldMask01(), depthPrePass ? 1.0F : 0.0F);
      shader.setSampler("Sampler0", ctx.depthTex());
      int flameTexId = NightfallShaders.vfxInkFlameTexId();
      if (flameTexId > 0) {
         shader.setSampler("Sampler1", flameTexId);
      }
      int scaleTexId = NightfallShaders.vfxDragonScaleTexId();
      if (scaleTexId > 0) {
         shader.setSampler("Sampler2", scaleTexId);
      }

      try {
         if (this.skullVbo != null && this.skullTriVerts > 0) {
            shader.safeGetUniform("LocalMat").set(skullMat);
            this.skullVbo.bind();
            shader.apply();
            if (depthPrePass) {
               RenderSystem.disableBlend();
            }
            EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
            this.skullVbo.draw();
            shader.clear();
            VertexBuffer.unbind();
         }
         if (this.jawVbo != null && this.jawTriVerts > 0) {
            shader.safeGetUniform("LocalMat").set(jawMat);
            this.jawVbo.bind();
            shader.apply();
            if (depthPrePass) {
               RenderSystem.disableBlend();
            }
            EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
            this.jawVbo.draw();
            shader.clear();
            VertexBuffer.unbind();
         }
      } finally {
         shader.safeGetUniform("LocalMat").set(IDENTITY);
         RenderSystem.colorMask(true, true, true, true);
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         RenderSystem.depthMask(false);
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.disableDepthTest();
         RenderSystem.disableCull();
      }
   }

   private void uploadSubmesh(SubmeshData data, boolean isSkull) {
      int triVerts = data.indices.length;
      if (triVerts <= 0) {
         return;
      }
      BufferBuilder bb = new BufferBuilder(Math.max(65536, triVerts * 40));
      bb.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      float[] floats = data.floats;
      byte[] bytes = data.bytes;
      for (int i = 0; i < triVerts; i++) {
         int vi = data.indices[i];
         int fo = vi * 8;
         int bo = vi * 8;
         int r = bytes[bo] & 0xFF;
         int g = bytes[bo + 1] & 0xFF;
         int b = bytes[bo + 2] & 0xFF;
         int a = bytes[bo + 3] & 0xFF;
         int matClass = bytes[bo + 4] & 0xFF;
         int emissive = bytes[bo + 5] & 0xFF;
         int accent = bytes[bo + 6] & 0xFF;
         bb.vertex(floats[fo], floats[fo + 1], floats[fo + 2])
            .color(r, g, b, a)
            .uv(floats[fo + 6], floats[fo + 7])
            .overlayCoords(PART_SCULPT_HEAD, matClass)
            .uv2(emissive, accent)
            .normal(floats[fo + 3], floats[fo + 4], floats[fo + 5])
            .endVertex();
      }
      BufferBuilder.RenderedBuffer rendered = bb.endOrDiscardIfEmpty();
      if (rendered == null) {
         return;
      }
      VertexBuffer vbo = new VertexBuffer(VertexBuffer.Usage.STATIC);
      vbo.bind();
      vbo.upload(rendered);
      VertexBuffer.unbind();
      if (isSkull) {
         this.skullVbo = vbo;
         this.skullTriVerts = triVerts;
      } else {
         this.jawVbo = vbo;
         this.jawTriVerts = triVerts;
      }
   }

   private void applyAnchors(ParsedMesh mesh) {
      this.jawPivotLocal.set(mesh.anchors[0]);
      this.headCenterLocal.set(mesh.anchors[1]);
      this.leftEyeLocal.set(mesh.anchors[2]);
      this.rightEyeLocal.set(mesh.anchors[3]);
      this.mouthCoreLocal.set(mesh.anchors[4]);
      this.leftHornTipLocal.set(mesh.anchors[5]);
      this.rightHornTipLocal.set(mesh.anchors[6]);
      this.leftWhiskerRootLocal.set(mesh.anchors[7]);
      this.rightWhiskerRootLocal.set(mesh.anchors[8]);
   }

   private static ParsedMesh parseBinary(InputStream raw) throws IOException {
      DataInputStream in = new DataInputStream(new BufferedInputStream(raw, 65536));
      int magic = in.readInt();
      if (magic != MAGIC) {
         throw new IOException("Invalid NFH4 magic: 0x" + Integer.toHexString(magic));
      }
      int version = in.readUnsignedShort();
      in.readUnsignedShort(); // flags
      if (version != 1) {
         throw new IOException("Unsupported NFH4 version: " + version);
      }
      Vector3f[] anchors = new Vector3f[9];
      for (int i = 0; i < 9; i++) {
         anchors[i] = new Vector3f(in.readFloat(), in.readFloat(), in.readFloat());
      }
      int subCount = in.readInt();
      if (subCount != 2) {
         throw new IOException("Expected 2 submeshes (skull, jaw), got " + subCount);
      }
      SubmeshData skull = readSubmesh(in);
      SubmeshData jaw = readSubmesh(in);
      return new ParsedMesh(anchors, skull, jaw);
   }

   private static SubmeshData readSubmesh(DataInputStream in) throws IOException {
      int vCount = in.readInt();
      int iCount = in.readInt();
      if (vCount < 0 || vCount > 250000 || iCount < 0 || iCount > 600000) {
         throw new IOException("Invalid submesh counts: v=" + vCount + ", i=" + iCount);
      }
      float[] floats = new float[vCount * 8];
      byte[] bytes = new byte[vCount * 8];
      for (int i = 0; i < vCount; i++) {
         int fo = i * 8;
         floats[fo] = in.readFloat();
         floats[fo + 1] = in.readFloat();
         floats[fo + 2] = in.readFloat();
         floats[fo + 3] = in.readFloat();
         floats[fo + 4] = in.readFloat();
         floats[fo + 5] = in.readFloat();
         floats[fo + 6] = in.readFloat();
         floats[fo + 7] = in.readFloat();
         in.readFully(bytes, i * 8, 8);
      }
      int[] indices = new int[iCount];
      for (int i = 0; i < iCount; i++) {
         indices[i] = in.readInt();
      }
      return new SubmeshData(floats, bytes, indices);
   }

   private record SubmeshData(float[] floats, byte[] bytes, int[] indices) {
   }

   private record ParsedMesh(Vector3f[] anchors, SubmeshData skull, SubmeshData jaw) {
   }
}
