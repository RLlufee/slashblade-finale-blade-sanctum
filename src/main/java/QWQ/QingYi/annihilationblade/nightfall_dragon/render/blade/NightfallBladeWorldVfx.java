package QWQ.QingYi.annihilationblade.nightfall_dragon.render.blade;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.NightfallShaders;
import QWQ.QingYi.annihilationblade.render_engine.gl.EngineClock;
import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 魔龙夜陨 3D 立体环绕特效群与掉落物双龙光阵/焰柱渲染器。
 * <p>
 * 在第一人称手持（汇流 {@code HandPostPass} 4 级 Bloom）与 3D 世界（第三人称手持/刀挂台/掉落物，汇流 Stage 2a 6 级 Bloom）中，
 * 单批次合批绘制绕刃螺旋雷弧、3D 悬浮 8 芒棱光星闪、翻滚空间碎晶，以及掉落物底部水平旋转双龙古阵与升腾流焰光柱。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallBladeWorldVfx {
   private static final int LIGHTNING_SEGS = 14;
   private static final int STAR_COUNT = 10;
   private static final int SHARD_COUNT = 12;

   private static final BufferBuilder BUILDER = new BufferBuilder(16384);
   @Nullable private static VertexBuffer dynamicVbo;
   private static final Matrix4f INV_MV = new Matrix4f();
   private static final Vector3f CAM_RIGHT = new Vector3f();
   private static final Vector3f CAM_UP = new Vector3f();
   private static final Vector3f POS_A = new Vector3f();
   private static final Vector3f POS_B = new Vector3f();
   private static final Vector3f SIDE = new Vector3f();
   private static final Vector3f VIEW_POS = new Vector3f();
   private static final Vector3f UP_AXIS = new Vector3f();
   private static final Vector3f RIGHT_AXIS = new Vector3f();
   private static final Vector3f FWD_AXIS = new Vector3f();

   private NightfallBladeWorldVfx() {
   }

   public static boolean renderAroundBlade(
      Matrix4f viewSpaceModel,
      Matrix4f projection,
      int depthTex,
      float formProgress,
      float swingMomentum,
      float pulseEnergy,
      int depthMode,
      boolean firstPersonDepthSlice
   ) {
      return renderAroundBlade(
         viewSpaceModel, projection, depthTex,
         formProgress, swingMomentum, pulseEnergy, depthMode, firstPersonDepthSlice, 1.0F
      );
   }

   /**
    * 为单把 3D 持刀或刀挂台绘制绕刃螺旋雷弧、8 芒棱光星闪与翻滚碎晶（写入当前绑定的 HDR FBO，锁定 Alpha）。
    *
    * @param depthMode   {@code 1}=第一人称紧深度裁剪, {@code 2}=3D 世界线性深度裁剪
    * @param energyScale 按视距衰减后的整体亮度系数
    */
   public static boolean renderAroundBlade(
      Matrix4f viewSpaceModel,
      Matrix4f projection,
      int depthTex,
      float formProgress,
      float swingMomentum,
      float pulseEnergy,
      int depthMode,
      boolean firstPersonDepthSlice,
      float energyScale
   ) {
      ShaderInstance shader = NightfallShaders.bladeWorldVfx;
      if (shader == null || viewSpaceModel == null || projection == null) {
         return false;
      }

      float now = EngineClock.renderTimeSeconds();
      // 从 viewSpaceModel 逆矩阵提取相机右/上方向在刀体 OBJ 局部空间中的单位向量，供 3D 公告板星闪与碎晶精确朝向相机
      INV_MV.set(viewSpaceModel);
      if (Math.abs(INV_MV.determinant()) < 1.0E-14F) {
         return false;
      }
      INV_MV.invert();
      CAM_RIGHT.set(INV_MV.m00(), INV_MV.m01(), INV_MV.m02());
      CAM_UP.set(INV_MV.m10(), INV_MV.m11(), INV_MV.m12());
      if (CAM_RIGHT.lengthSquared() < 1.0E-12F || CAM_UP.lengthSquared() < 1.0E-12F) {
         return false;
      }
      CAM_RIGHT.normalize();
      CAM_UP.normalize();

      BUILDER.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);

      // 1. 双股绕刃螺旋分叉龙雷电弧（沿 OBJ X in [-278, -56] 螺旋盘绕）
      float energyBoost = 1.0F + swingMomentum * 0.48F + pulseEnergy * 0.42F;
      emitHelixLightning(BUILDER, now, 0.19F, 13.5F, 5.2F, 1.0F, 0.85F * energyBoost, 0.88F);
      emitHelixLightning(BUILDER, now, 0.71F, 17.0F, 4.4F, -1.0F, 0.72F * energyBoost, 0.78F);

      // 2. 10 枚 3D 悬浮 8 芒棱光星闪（沿柄首、护手龙晶至刀尖螺旋流转）
      for (int i = 0; i < STAR_COUNT; i++) {
         float frac = (float)i / (float)(STAR_COUNT - 1);
         float seed = 0.07F + frac * 0.86F;
         float x = -282.0F + frac * 318.0F + (float)Math.sin(now * 2.6F + i * 2.1F) * 14.0F;
         float ang = now * (1.65F + 0.45F * (i % 3)) * ((i & 1) == 0 ? 1.0F : -1.0F) + i * 1.97F;
         float rad = (15.0F + 14.0F * ((i * 37 % 10) / 9.0F)) * (1.0F + swingMomentum * 0.25F);
         float y = 2.0F + (float)Math.cos(ang) * rad;
         float z = (float)Math.sin(ang) * rad * 0.85F;
         float sz = (10.5F + 8.0F * ((i * 17 % 7) / 6.0F)) * (0.90F + 0.22F * formProgress);
         emitBillboardQuad(BUILDER, x, y, z, sz, 0.36F, seed, 0.82F * energyBoost, 0.86F);
      }

      // 3. 12 枚 3D 绕刃高速翻滚流泻的修长能量裂片
      float shardScale = 0.72F + 0.42F * formProgress + 0.28F * swingMomentum;
      for (int i = 0; i < SHARD_COUNT; i++) {
         float frac = (float)i / (float)SHARD_COUNT;
         float seed = 0.11F + frac * 0.82F;
         float drift = (frac + now * (0.46F + 0.24F * swingMomentum)) % 1.0F;
         float x = 25.0F - drift * 312.0F;
         float ang = now * (2.45F + 0.62F * (i % 4)) * ((i & 1) == 0 ? -1.0F : 1.0F) + i * 2.41F;
         float rad = (14.0F + 13.0F * ((i * 29 % 11) / 10.0F)) * (0.92F + 0.28F * formProgress + 0.24F * swingMomentum);
         float y = 3.0F + (float)Math.cos(ang) * rad;
         float z = (float)Math.sin(ang) * rad * 0.86F;
         float sz = (3.4F + 2.8F * ((i * 13 % 5) / 4.0F)) * shardScale;
         float fadeEnds = smoothEdge(drift, 0.08F, 0.92F);
         emitBillboardQuad(BUILDER, x, y, z, sz, 0.62F, seed, 0.86F * energyBoost, 0.84F * fadeEnds);
      }

      return flushDynamicBatch(
         shader, viewSpaceModel, projection, depthTex, formProgress, swingMomentum, depthMode, firstPersonDepthSlice, energyScale
      );
   }

   /**
    * 为地面掉落物魔龙刀绘制世界竖直对齐的水平双龙古阵（半径 1.18m）与升腾 2.45m 流焰光柱。
    */
   public static boolean renderDroppedItemAura(
      Matrix4f itemViewSpaceModel,
      Matrix4f worldViewMatrix,
      Matrix4f projection,
      int sceneDepthTex,
      float formProgress,
      float energyScale
   ) {
      ShaderInstance shader = NightfallShaders.bladeWorldVfx;
      if (shader == null || itemViewSpaceModel == null || worldViewMatrix == null || projection == null) {
         return false;
      }

      // 提取掉落物在视图空间中的中心原点，并用 worldViewMatrix 列向量重构世界竖直轴 (+Y_world) 与水平正交基
      VIEW_POS.set(itemViewSpaceModel.m30(), itemViewSpaceModel.m31(), itemViewSpaceModel.m32());
      RIGHT_AXIS.set(worldViewMatrix.m00(), worldViewMatrix.m01(), worldViewMatrix.m02()).normalize();
      UP_AXIS.set(worldViewMatrix.m10(), worldViewMatrix.m11(), worldViewMatrix.m12()).normalize();
      FWD_AXIS.set(worldViewMatrix.m20(), worldViewMatrix.m21(), worldViewMatrix.m22()).normalize();

      // 光阵悬浮于掉落物下方 0.22m 贴近地面
      float cx = VIEW_POS.x - UP_AXIS.x * 0.22F;
      float cy = VIEW_POS.y - UP_AXIS.y * 0.22F;
      float cz = VIEW_POS.z - UP_AXIS.z * 0.22F;
      float ringR = 1.18F;

      BUILDER.begin(VertexFormat.Mode.TRIANGLES, DefaultVertexFormat.POSITION_COLOR_TEX);

      // 1. 底部水平旋转双龙古阵 (mode=0.88, aux=0.20)
      putQuad3d(
         BUILDER,
         cx - RIGHT_AXIS.x * ringR - FWD_AXIS.x * ringR, cy - RIGHT_AXIS.y * ringR - FWD_AXIS.y * ringR, cz - RIGHT_AXIS.z * ringR - FWD_AXIS.z * ringR, 0.0F, 0.0F,
         cx + RIGHT_AXIS.x * ringR - FWD_AXIS.x * ringR, cy + RIGHT_AXIS.y * ringR - FWD_AXIS.y * ringR, cz + RIGHT_AXIS.z * ringR - FWD_AXIS.z * ringR, 1.0F, 0.0F,
         cx + RIGHT_AXIS.x * ringR + FWD_AXIS.x * ringR, cy + RIGHT_AXIS.y * ringR + FWD_AXIS.y * ringR, cz + RIGHT_AXIS.z * ringR + FWD_AXIS.z * ringR, 1.0F, 1.0F,
         cx - RIGHT_AXIS.x * ringR + FWD_AXIS.x * ringR, cy - RIGHT_AXIS.y * ringR + FWD_AXIS.y * ringR, cz - RIGHT_AXIS.z * ringR + FWD_AXIS.z * ringR, 0.0F, 1.0F,
         0.88F, 0.20F, 1.05F, 0.92F
      );

      // 2. 4 片交叉竖直升腾流焰光柱 (高 2.45m, 宽 0.92m, mode=0.88, aux=0.75)
      float pillarH = 2.45F;
      float halfW = 0.46F;
      for (int p = 0; p < 4; p++) {
         double a = p * (Math.PI * 0.25);
         float ca = (float)Math.cos(a);
         float sa = (float)Math.sin(a);
         float wx = (RIGHT_AXIS.x * ca + FWD_AXIS.x * sa) * halfW;
         float wy = (RIGHT_AXIS.y * ca + FWD_AXIS.y * sa) * halfW;
         float wz = (RIGHT_AXIS.z * ca + FWD_AXIS.z * sa) * halfW;
         float topX = cx + UP_AXIS.x * pillarH;
         float topY = cy + UP_AXIS.y * pillarH;
         float topZ = cz + UP_AXIS.z * pillarH;
         putQuad3d(
            BUILDER,
            cx - wx,   cy - wy,   cz - wz,   0.0F, 0.0F,
            cx + wx,   cy + wy,   cz + wz,   1.0F, 0.0F,
            topX + wx, topY + wy, topZ + wz, 1.0F, 1.0F,
            topX - wx, topY - wy, topZ - wz, 0.0F, 1.0F,
            0.88F, 0.65F + p * 0.08F, 0.78F, 0.76F
         );
      }

      // 视图空间坐标已构建完毕，直接以单位 ModelView 提交
      Matrix4f identityMv = INV_MV.identity();
      return flushDynamicBatch(shader, identityMv, projection, sceneDepthTex, formProgress, 0.25F, 2, false, energyScale);
   }

   private static void emitHelixLightning(
      BufferBuilder bb,
      float now,
      float seed,
      float radius,
      float halfWidth,
      float spinSign,
      float power,
      float alpha
   ) {
      float x0 = -278.0F;
      float x1 = -56.0F;
      for (int i = 0; i < LIGHTNING_SEGS; i++) {
         float u0 = (float)i / (float)LIGHTNING_SEGS;
         float u1 = (float)(i + 1) / (float)LIGHTNING_SEGS;
         sampleHelixPoint(u0, x0, x1, radius, spinSign, now, seed, POS_A);
         sampleHelixPoint(u1, x0, x1, radius, spinSign, now, seed, POS_B);

         // 沿视图视线正交展开条带，保证任意观察角度皆可见雷弧厚度
         SIDE.set(CAM_UP).mul(halfWidth);
         putQuad3d(
            bb,
            POS_A.x - SIDE.x, POS_A.y - SIDE.y, POS_A.z - SIDE.z, u0, 0.0F,
            POS_A.x + SIDE.x, POS_A.y + SIDE.y, POS_A.z + SIDE.z, u0, 1.0F,
            POS_B.x + SIDE.x, POS_B.y + SIDE.y, POS_B.z + SIDE.z, u1, 1.0F,
            POS_B.x - SIDE.x, POS_B.y - SIDE.y, POS_B.z - SIDE.z, u1, 0.0F,
            0.12F, seed, power, alpha
         );
      }
   }

   private static void sampleHelixPoint(float u, float x0, float x1, float radius, float spinSign, float now, float seed, Vector3f out) {
      float x = x0 + (x1 - x0) * u;
      float taper = (float)Math.sin(u * Math.PI);
      float ang = u * 11.5F * spinSign + now * 5.4F * spinSign + seed * 6.28318F;
      float r = radius * (0.45F + 0.65F * taper);
      out.set(x, 2.0F + (float)Math.cos(ang) * r, (float)Math.sin(ang) * r * 0.88F);
   }

   private static void emitBillboardQuad(
      BufferBuilder bb,
      float cx, float cy, float cz,
      float radius,
      float mode, float aux, float power, float alpha
   ) {
      float rx = CAM_RIGHT.x * radius;
      float ry = CAM_RIGHT.y * radius;
      float rz = CAM_RIGHT.z * radius;
      float ux = CAM_UP.x * radius;
      float uy = CAM_UP.y * radius;
      float uz = CAM_UP.z * radius;

      putQuad3d(
         bb,
         cx - rx - ux, cy - ry - uy, cz - rz - uz, 0.0F, 0.0F,
         cx + rx - ux, cy + ry - uy, cz + rz - uz, 1.0F, 0.0F,
         cx + rx + ux, cy + ry + uy, cz + rz + uz, 1.0F, 1.0F,
         cx - rx + ux, cy - ry + uy, cz - rz + uz, 0.0F, 1.0F,
         mode, aux, power, alpha
      );
   }

   private static boolean flushDynamicBatch(
      ShaderInstance shader,
      Matrix4f mv,
      Matrix4f proj,
      int depthTex,
      float formProgress,
      float momentum,
      int depthMode,
      boolean firstPersonDepthSlice,
      float energyScale
   ) {
      BufferBuilder.RenderedBuffer rendered = BUILDER.endOrDiscardIfEmpty();
      if (rendered == null) {
         return false;
      }
      if (dynamicVbo == null) {
         dynamicVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      dynamicVbo.bind();
      dynamicVbo.upload(rendered);

      int flameTex = NightfallShaders.vfxInkFlameTexId();
      int boltTex = NightfallShaders.vfxLightningTexId();
      int ringTex = NightfallShaders.vfxRuneRingTexId();
      int safeDepth = depthTex > 0 ? depthTex : flameTex;

      shader.setSampler("Sampler0", flameTex > 0 ? flameTex : safeDepth);
      shader.setSampler("Sampler1", boltTex > 0 ? boltTex : safeDepth);
      shader.setSampler("Sampler2", ringTex > 0 ? ringTex : safeDepth);
      shader.setSampler("Sampler3", safeDepth);
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(mv);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(proj);
      }
      shader.safeGetUniform("StTime").set(EngineClock.renderTimeSeconds());
      shader.safeGetUniform("VfxParams").set(formProgress, Math.max(0.05F, energyScale), momentum, (float)depthMode);

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(
         GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE,
         GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE
      );
      RenderSystem.colorMask(true, true, true, false);
      if (firstPersonDepthSlice) {
         GL11.glDepthRange(0.0, 0.05);
      }
      shader.apply();
      try {
         dynamicVbo.draw();
         return true;
      } finally {
         shader.clear();
         VertexBuffer.unbind();
         if (firstPersonDepthSlice) {
            GL11.glDepthRange(0.0, 1.0);
         }
         RenderSystem.colorMask(true, true, true, true);
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
      }
   }

   private static float smoothEdge(float t, float low, float high) {
      float a = Math.max(0.0F, Math.min(1.0F, t / Math.max(low, 1.0E-4F)));
      float b = Math.max(0.0F, Math.min(1.0F, (1.0F - t) / Math.max(1.0F - high, 1.0E-4F)));
      return Math.min(a, b);
   }

   private static void putQuad3d(
      BufferBuilder bb,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float x3, float y3, float z3, float u3, float v3,
      float r, float g, float b, float a
   ) {
      bb.vertex(x0, y0, z0).color(r, g, b, a).uv(u0, v0).endVertex();
      bb.vertex(x1, y1, z1).color(r, g, b, a).uv(u1, v1).endVertex();
      bb.vertex(x2, y2, z2).color(r, g, b, a).uv(u2, v2).endVertex();

      bb.vertex(x0, y0, z0).color(r, g, b, a).uv(u0, v0).endVertex();
      bb.vertex(x2, y2, z2).color(r, g, b, a).uv(u2, v2).endVertex();
      bb.vertex(x3, y3, z3).color(r, g, b, a).uv(u3, v3).endVertex();
   }

   public static void destroyGpu() {
      VertexBuffer vbo = dynamicVbo;
      dynamicVbo = null;
      if (vbo == null) {
         return;
      }
      if (RenderSystem.isOnRenderThread()) {
         vbo.close();
      } else {
         RenderSystem.recordRenderCall(vbo::close);
      }
   }
}
