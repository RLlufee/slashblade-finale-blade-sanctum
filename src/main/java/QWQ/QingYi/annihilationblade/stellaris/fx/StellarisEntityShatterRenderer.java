package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShaders;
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
 * 星穹引擎 3D 活体网格双模碎解动态 VBO 渲染器（Step 4.1 公共底座）。
 * <p>
 * 支持两种电影级物理碎解模式：
 * <ul>
 *   <li>{@link ShatterMode#FROST_CRACK}（SE 1 热寂归零）：0~28% 冻结与自心脏向外蔓延 3D Voronoi 晶脉；
 *       28%~100% 各 Voronoi 晶胞按径向与同源种子错峰剥离、3D 刚体自旋并沿零重力缓慢升华；</li>
 *   <li>{@link ShatterMode#STRING_SLICE}（SE 2 宇宙弦切）：依据 2 道真实 3D 斜切面将活体划分为 4 块刚体残片，
 *       演播「居合炽白切缝停顿 → 沿切面切向刚体错位滑移与微倾 → 外缘逐片熵化崩散」。</li>
 * </ul>
 * 每帧仅构筑并上传一次共享 {@code NEW_ENTITY} VBO，先后提交至 {@code body}（写共享 D24 硬件深度）与 {@code hdrGeo}（读共享 D24 零透穿自遮挡）。
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisEntityShatterRenderer {
   public enum ShatterMode {
      FROST_CRACK(0),
      STRING_SLICE(1);

      public final int id;

      ShatterMode(int id) {
         this.id = id;
      }
   }

   /** 供双斜切模式使用的 2 道真实 3D 切面参数（均为局部实体空间单位法线与相对质心截距）。 */
   public record SlicePlanes(
      float n1x, float n1y, float n1z, float d1,
      float n2x, float n2y, float n2z, float d2,
      boolean hologramOnly
   ) {
      public static SlicePlanes defaultCross(float height, float yawRad) {
         // 默认交叉双斜切面（+34° 与 -28° 错落切过胸腹，形成经典四块刚体斜切轮廓）
         float cy = (float)Math.cos(yawRad);
         float sy = (float)Math.sin(yawRad);
         Vector3f n1 = new Vector3f(0.46F * cy - 0.24F * sy, 0.84F, 0.46F * sy + 0.24F * cy).normalize();
         Vector3f n2 = new Vector3f(-0.52F * cy + 0.22F * sy, 0.80F, -0.52F * sy - 0.22F * cy).normalize();
         return new SlicePlanes(
            n1.x, n1.y, n1.z, height * 0.56F * n1.y,
            n2.x, n2.y, n2.z, height * 0.42F * n2.y,
            false
         );
      }
   }

   private final BufferBuilder builder = new BufferBuilder(262144);
   @Nullable private VertexBuffer vbo;
   private boolean building;
   private int uploadedVerts;

   /** 开启本帧合批构建（可在单帧内连续提交多个活体碎解实例）。 */
   public void beginFrame() {
      this.abortIfBuilding();
      this.builder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
      this.uploadedVerts = 0;
   }

   /** 提交一个 SE 1 {@code FROST_CRACK} 3D Voronoi 冻结晶裂实例。 */
   public void addFrostCrack(
      FxFrame frame,
      StellarisEntityMeshCapture.CapturedMesh mesh,
      Vec3 feetWorldPos,
      float progress,
      float energyScale,
      float overallAlpha
   ) {
      if (!this.building || mesh == null || mesh.triCount <= 0 || overallAlpha <= 0.003F) {
         return;
      }
      float p = Mth.clamp(progress, 0.0F, 1.0F);
      float ox = (float)(feetWorldPos.x - frame.camera.x);
      float oy = (float)(feetWorldPos.y - frame.camera.y);
      float oz = (float)(feetWorldPos.z - frame.camera.z);

      float heartY = mesh.height * 0.55F;
      float maxR = Math.max(0.45F, (float)Math.sqrt(mesh.width * mesh.width * 0.5F + mesh.height * mesh.height * 0.35F));
      int proxyBit = mesh.proxy ? 16 : 0;

      for (int t = 0; t < mesh.triCount; t++) {
         int cBase = t * 3;
         int pBase = t * 9;
         int cid = mesh.cellHash[t];
         float r0 = StellarisEntityMeshCapture.hashU32Float(cid + 3);
         float r1 = StellarisEntityMeshCapture.hashU32Float(cid + 29);
         float r2 = StellarisEntityMeshCapture.hashU32Float(cid + 71);
         float r3 = StellarisEntityMeshCapture.hashU32Float(cid + 149);

         float ccx = mesh.cellCenter[cBase];
         float ccy = mesh.cellCenter[cBase + 1];
         float ccz = mesh.cellCenter[cBase + 2];
         float dx = ccx;
         float dy = ccy - heartY;
         float dz = ccz;
         float radDist = (float)Math.sqrt(dx * dx + dy * dy + dz * dz);
         float radNorm = Mth.clamp(radDist / maxR, 0.0F, 1.25F);

         // 晶脉蔓延进度（0~0.34 从心脏向外覆盖全身）
         float crackWave = Mth.clamp((p * 2.95F) - radNorm * 0.72F - r0 * 0.14F, 0.0F, 1.0F);

         // 错峰剥离窗口（0.25~0.58 起飞，末期加速零重力漂移升华）
         float peelStart = 0.25F + radNorm * 0.20F + r1 * 0.18F;
         float peelT = Mth.clamp((p - peelStart) / Math.max(0.18F, 1.0F - peelStart), 0.0F, 1.0F);
         float peelEase = peelT * peelT * (3.0F - 2.0F * peelT);

         // 晶胞收缩与升华淡出
         float shardAlpha = overallAlpha * (1.0F - smoothstep(0.58F, 1.0F, peelT));
         if (shardAlpha <= 0.004F) {
            continue;
         }
         float shardScale = 1.0F - 0.52F * smoothstep(0.42F, 1.0F, peelT);

         // 剥离前微颤（低温张力）+ 剥离后沿径向/法向炸散与零重力上浮
         float dirLen = Math.max(0.05F, radDist);
         float outX = dx / dirLen;
         float outY = dy / dirLen;
         float outZ = dz / dirLen;
         float nx = mesh.triNorm[cBase];
         float ny = mesh.triNorm[cBase + 1];
         float nz = mesh.triNorm[cBase + 2];

         float tremor = (crackWave > 0.35F && peelT < 0.04F) ? (0.008F * (float)Math.sin(p * 190.0F + r2 * 31.4F)) : 0.0F;
         float burstDist = (0.45F + 0.95F * r2) * (peelEase * 0.65F + peelT * peelT * 0.75F);
         float upDrift = (0.35F + 0.85F * r3) * peelT * (0.45F + 0.55F * peelT);

         float dispX = (outX * 0.70F + nx * 0.30F) * burstDist + nx * tremor;
         float dispY = (outY * 0.55F + ny * 0.25F) * burstDist + upDrift + ny * tremor;
         float dispZ = (outZ * 0.70F + nz * 0.30F) * burstDist + nz * tremor;

         // 围绕晶胞中心的 3D 刚体自旋（罗德里格斯公式）
         float spinAngle = peelT * (2.6F + 4.2F * r0) * ((cid & 1) == 0 ? 1.0F : -1.0F);
         float ax = r1 * 2.0F - 1.0F;
         float ay = r2 * 2.0F - 1.0F;
         float az = r3 * 2.0F - 1.0F;
         float aLen = (float)Math.sqrt(ax * ax + ay * ay + az * az);
         if (aLen < 1.0E-4F) {
            ax = 0.0F;
            ay = 1.0F;
            az = 0.0F;
         } else {
            ax /= aLen;
            ay /= aLen;
            az /= aLen;
         }

         float cosA = (float)Math.cos(spinAngle);
         float sinA = (float)Math.sin(spinAngle);
         float[] rNorm = rotateRodrigues(nx, ny, nz, ax, ay, az, cosA, sinA);

         int seedPacked = Mth.clamp(Math.round(r0 * 30000.0F), 0, 30000);
         int crackPacked = Mth.clamp(Math.round(crackWave * 30000.0F), 0, 30000);
         // UV2.y 在 FROST_CRACK 模式编码剥离进度（用于强化碎裂断口高光与星芒）
         int peelPacked = Mth.clamp(Math.round(Math.min(1.0F, peelT * 1.35F) * 30000.0F), 0, 30000);

         for (int v = 0; v < 3; v++) {
            int vi = pBase + v * 3;
            float lx = (mesh.triPos[vi] - ccx) * shardScale;
            float ly = (mesh.triPos[vi + 1] - ccy) * shardScale;
            float lz = (mesh.triPos[vi + 2] - ccz) * shardScale;
            float[] rv = rotateRodrigues(lx, ly, lz, ax, ay, az, cosA, sinA);

            float wx = ox + ccx + rv[0] + dispX;
            float wy = oy + ccy + rv[1] + dispY;
            float wz = oz + ccz + rv[2] + dispZ;

            float bx = mesh.triBodyCoord[vi];
            float by = mesh.triBodyCoord[vi + 1];
            float bz = mesh.triBodyCoord[vi + 2];
            int bzQuant = Mth.clamp(Math.round((bz * 0.5F + 0.5F) * 255.0F), 0, 255);
            int packedFlags = ShatterMode.FROST_CRACK.id | proxyBit | (bzQuant << 5);

            emitVertex(
               wx, wy, wz,
               v == 0 ? 1.0F : 0.0F,
               v == 1 ? 1.0F : 0.0F,
               v == 2 ? 1.0F : 0.0F,
               shardAlpha * Mth.clamp(energyScale, 0.25F, 1.5F),
               bx * 0.5F + 0.5F,
               by,
               packedFlags,
               seedPacked,
               crackPacked,
               peelPacked,
               rNorm[0], rNorm[1], rNorm[2]
            );
         }
      }
   }

   /** 提交一个 SE 2 {@code STRING_SLICE} 双斜切 4 块刚体滑移崩解实例。 */
   public void addStringSlice(
      FxFrame frame,
      StellarisEntityMeshCapture.CapturedMesh mesh,
      Vec3 feetWorldPos,
      SlicePlanes planes,
      float progress,
      float energyScale,
      float overallAlpha
   ) {
      if (!this.building || mesh == null || mesh.triCount <= 0 || overallAlpha <= 0.003F) {
         return;
      }
      float p = Mth.clamp(progress, 0.0F, 1.0F);
      float ox = (float)(feetWorldPos.x - frame.camera.x);
      float oy = (float)(feetWorldPos.y - frame.camera.y);
      float oz = (float)(feetWorldPos.z - frame.camera.z);

      // 计算两道切面的水平切向滑移基向量
      Vector3f t1 = new Vector3f(planes.n1z(), 0.0F, -planes.n1x());
      if (t1.lengthSquared() < 1.0E-4F) {
         t1.set(1.0F, 0.0F, 0.0F);
      } else {
         t1.normalize();
      }
      Vector3f t2 = new Vector3f(-planes.n2z(), 0.0F, planes.n2x());
      if (t2.lengthSquared() < 1.0E-4F) {
         t2.set(0.0F, 0.0F, 1.0F);
      } else {
         t2.normalize();
      }

      // 阶段 1 (0~0.14): 2t 居合炽白切缝停顿；阶段 2 (0.14~0.56): 刚体错位滑移；阶段 3 (0.56~1.0): 熵化碎散
      float slipT = smoothstep(0.13F, 0.58F, p);
      float shatterT = smoothstep(0.54F, 1.0F, p);
      float holoScale = planes.hologramOnly() ? 0.72F : 1.0F;
      int proxyBit = mesh.proxy ? 16 : 0;

      for (int t = 0; t < mesh.triCount; t++) {
         int cBase = t * 3;
         int pBase = t * 9;
         float cx = mesh.triCenter[cBase];
         float cy = mesh.triCenter[cBase + 1];
         float cz = mesh.triCenter[cBase + 2];

         float dist1 = cx * planes.n1x() + cy * planes.n1y() + cz * planes.n1z() - planes.d1();
         float dist2 = cx * planes.n2x() + cy * planes.n2y() + cz * planes.n2z() - planes.d2();
         int s1 = dist1 >= 0.0F ? 1 : -1;
         int s2 = dist2 >= 0.0F ? 1 : -1;
         int quadrant = (s1 > 0 ? 1 : 0) | (s2 > 0 ? 2 : 0);

         float minCutDist = Math.min(Math.abs(dist1), Math.abs(dist2));
         float seamProx = (float)Math.exp(-minCutDist * 14.0F);

         int cid = mesh.cellHash[t];
         float r0 = StellarisEntityMeshCapture.hashU32Float(cid + 11);
         float r1 = StellarisEntityMeshCapture.hashU32Float(cid + 43);
         float r2 = StellarisEntityMeshCapture.hashU32Float(cid + 97);

         // 4 块刚体沿两切面切向与微法向错位滑移
         float slipAmp = 0.42F * slipT;
         float gapAmp = 0.14F * slipT;
         float chunkDispX = (t1.x * s1 * 0.75F + t2.x * s2 * 0.48F) * slipAmp + (planes.n1x() * s1 + planes.n2x() * s2) * gapAmp;
         float chunkDispY = (0.12F * s1 + 0.08F * s2) * slipAmp + (planes.n1y() * s1 + planes.n2y() * s2) * gapAmp;
         float chunkDispZ = (t1.z * s1 * 0.75F + t2.z * s2 * 0.48F) * slipAmp + (planes.n1z() * s1 + planes.n2z() * s2) * gapAmp;

         // 后半程由切口向外逐片剥离成星钻
         float localPeel = Mth.clamp((shatterT * 1.45F) - (1.0F - seamProx) * 0.32F - r0 * 0.25F, 0.0F, 1.0F);
         float shardAlpha = overallAlpha * holoScale * (1.0F - smoothstep(0.45F, 1.0F, localPeel)) * (1.0F - smoothstep(0.86F, 1.0F, p));
         if (shardAlpha <= 0.004F) {
            continue;
         }

         float ccx = mesh.cellCenter[cBase];
         float ccy = mesh.cellCenter[cBase + 1];
         float ccz = mesh.cellCenter[cBase + 2];
         float nx = mesh.triNorm[cBase];
         float ny = mesh.triNorm[cBase + 1];
         float nz = mesh.triNorm[cBase + 2];

         float burst = localPeel * localPeel * (0.65F + 0.80F * r1);
         float dispX = chunkDispX + (nx * 0.65F + t1.x * s1 * 0.35F) * burst;
         float dispY = chunkDispY + (ny * 0.40F + 0.55F * r2) * burst;
         float dispZ = chunkDispZ + (nz * 0.65F + t1.z * s1 * 0.35F) * burst;

         // 刚体微倾 + 后期碎晶自旋
         float tiltAngle = slipT * 0.16F * (s1 * s2) + localPeel * (3.2F + 2.8F * r0) * s1;
         float ax = planes.n1x() * 0.55F + (r1 - 0.5F);
         float ay = 0.65F + (r2 - 0.5F);
         float az = planes.n1z() * 0.55F + (r0 - 0.5F);
         float aLen = Math.max(1.0E-4F, (float)Math.sqrt(ax * ax + ay * ay + az * az));
         ax /= aLen;
         ay /= aLen;
         az /= aLen;
         float cosA = (float)Math.cos(tiltAngle);
         float sinA = (float)Math.sin(tiltAngle);
         float[] rNorm = rotateRodrigues(nx, ny, nz, ax, ay, az, cosA, sinA);

         float shardScale = 1.0F - 0.55F * smoothstep(0.35F, 1.0F, localPeel);
         int seedPacked = Mth.clamp(Math.round(r0 * 30000.0F), 0, 30000);
         int progPacked = Mth.clamp(Math.round(p * 30000.0F), 0, 30000);
         int seamPacked = Mth.clamp(Math.round(seamProx * 30000.0F), 0, 30000);

         for (int v = 0; v < 3; v++) {
            int vi = pBase + v * 3;
            float lx = (mesh.triPos[vi] - ccx) * shardScale;
            float ly = (mesh.triPos[vi + 1] - ccy) * shardScale;
            float lz = (mesh.triPos[vi + 2] - ccz) * shardScale;
            float[] rv = rotateRodrigues(lx, ly, lz, ax, ay, az, cosA, sinA);

            float wx = ox + ccx + rv[0] + dispX;
            float wy = oy + ccy + rv[1] + dispY;
            float wz = oz + ccz + rv[2] + dispZ;

            float bx = mesh.triBodyCoord[vi];
            float by = mesh.triBodyCoord[vi + 1];
            float bz = mesh.triBodyCoord[vi + 2];
            int bzQuant = Mth.clamp(Math.round((bz * 0.5F + 0.5F) * 255.0F), 0, 255);
            int packedFlags = ShatterMode.STRING_SLICE.id | (quadrant << 2) | proxyBit | (bzQuant << 5);

            emitVertex(
               wx, wy, wz,
               v == 0 ? 1.0F : 0.0F,
               v == 1 ? 1.0F : 0.0F,
               v == 2 ? 1.0F : 0.0F,
               shardAlpha * Mth.clamp(energyScale, 0.25F, 1.5F),
               bx * 0.5F + 0.5F,
               by,
               packedFlags,
               seedPacked,
               progPacked,
               seamPacked,
               rNorm[0], rNorm[1], rNorm[2]
            );
         }
      }
   }

   /** 结束本帧构筑并上传至共享动态 VBO；返回是否存在可绘制几何。 */
   public boolean finishAndUpload() {
      if (!this.building) {
         return false;
      }
      this.building = false;
      BufferBuilder.RenderedBuffer rendered = this.builder.endOrDiscardIfEmpty();
      if (rendered == null) {
         this.uploadedVerts = 0;
         return false;
      }
      int count = rendered.drawState().vertexCount();
      if (count <= 0) {
         rendered.release();
         this.uploadedVerts = 0;
         return false;
      }
      if (this.vbo == null) {
         this.vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      this.vbo.bind();
      // VertexBuffer#upload 内部自带 try/finally release()，严禁外部二次 release() 触发熔断
      this.vbo.upload(rendered);
      VertexBuffer.unbind();
      this.uploadedVerts = count;
      return true;
   }

   public boolean hasUploadedGeometry() {
      return this.vbo != null && this.uploadedVerts > 0;
   }

   /** 绘制至 {@code body} 暗部折射晶壳层（写入共享 D24 硬件深度）。 */
   public boolean drawBody(FxFrame frame, StellarisPipeline.RenderContext ctx, float energyScale) {
      ShaderInstance shader = StellarisShaders.entityShatterBody;
      if (shader == null || !this.hasUploadedGeometry()) {
         return false;
      }
      boolean useGeoDepth = ctx.hasGeoDepth();
      if (useGeoDepth) {
         RenderSystem.enableDepthTest();
         RenderSystem.depthFunc(GL11.GL_LEQUAL);
         RenderSystem.depthMask(true);
      } else {
         RenderSystem.disableDepthTest();
         RenderSystem.depthMask(false);
      }
      // 碎裂薄片双面可见（不剔除背面），同时靠 D24 硬件深度保证前后碎片严格遮挡
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);

      bindUniforms(shader, frame, ctx, false, energyScale);
      this.vbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         this.vbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   /** 绘制至 {@code hdrGeo} 线性 HDR 晶脉/棱线/切缝层（继承共享 D24 深度零透穿自遮挡）。 */
   public boolean drawHdr(FxFrame frame, StellarisPipeline.RenderContext ctx, float energyScale) {
      ShaderInstance shader = StellarisShaders.entityShatterHdr;
      if (shader == null || !this.hasUploadedGeometry()) {
         return false;
      }
      boolean useGeoDepth = ctx.hasGeoDepth();
      if (useGeoDepth) {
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

      bindUniforms(shader, frame, ctx, true, energyScale);
      this.vbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         this.vbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   private static void bindUniforms(
      ShaderInstance shader,
      FxFrame frame,
      StellarisPipeline.RenderContext ctx,
      boolean hdrPass,
      float energyScale
   ) {
      shader.setSampler("Sampler0", ctx.sceneColorTex());
      shader.setSampler("Sampler1", ctx.depthTex());
      shader.setSampler("Sampler2", ctx.blackbodyTex());
      shader.setSampler("Sampler3", ctx.hasRelief() ? ctx.reliefMetaTex() : ctx.depthTex());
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
      shader.safeGetUniform("ShatterParams").set(
         hdrPass ? 1.0F : 0.0F,
         Math.max(0.25F, energyScale),
         hdrPass ? 0.00028F : 0.0F,
         0.0F
      );
      shader.safeGetUniform("BladePhase").set(StellarisPhaseState.bladePhase(), StellarisPhaseState.relicPulseEnergy(), 0.0F, 0.0F);
      float camFx = (float)(frame.camera.x - Math.floor(frame.camera.x / 64.0) * 64.0);
      float camFy = (float)(frame.camera.y - Math.floor(frame.camera.y / 64.0) * 64.0);
      float camFz = (float)(frame.camera.z - Math.floor(frame.camera.z / 64.0) * 64.0);
      shader.safeGetUniform("CameraFrac").set(camFx, camFy, camFz, (float)(ctx.frameCounter() & 4095));
   }

   private void emitVertex(
      float x, float y, float z,
      float r, float g, float b, float a,
      float u, float v,
      int uv1u, int uv1v,
      int uv2u, int uv2v,
      float nx, float ny, float nz
   ) {
      this.builder
         .vertex(x, y, z)
         .color(r, g, b, Mth.clamp(a, 0.0F, 1.0F))
         .uv(u, v)
         .overlayCoords(uv1u, uv1v)
         .uv2(uv2u, uv2v)
         .normal(nx, ny, nz)
         .endVertex();
   }

   private static float[] rotateRodrigues(float vx, float vy, float vz, float kx, float ky, float kz, float cosA, float sinA) {
      float dot = vx * kx + vy * ky + vz * kz;
      float cx = ky * vz - kz * vy;
      float cy = kz * vx - kx * vz;
      float cz = kx * vy - ky * vx;
      float omc = 1.0F - cosA;
      return new float[]{
         vx * cosA + cx * sinA + kx * dot * omc,
         vy * cosA + cy * sinA + ky * dot * omc,
         vz * cosA + cz * sinA + kz * dot * omc
      };
   }

   private static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(1.0E-5F, e1 - e0), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }

   private void abortIfBuilding() {
      if (this.building && this.builder.building()) {
         BufferBuilder.RenderedBuffer stray = this.builder.endOrDiscardIfEmpty();
         if (stray != null) {
            stray.release();
         }
      }
      this.building = false;
   }

   /** 释放 GPU VBO 资源（必须在特效移除或切世界时调用）。 */
   public void close() {
      this.abortIfBuilding();
      if (this.vbo != null && RenderSystem.isOnRenderThread()) {
         this.vbo.close();
         this.vbo = null;
      }
      this.uploadedVerts = 0;
   }
}
