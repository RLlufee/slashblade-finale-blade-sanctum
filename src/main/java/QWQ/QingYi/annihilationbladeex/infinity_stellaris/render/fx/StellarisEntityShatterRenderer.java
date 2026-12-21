package QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.fx;

import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.infinity_stellaris.render.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.EngineShaders;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * 星穹引擎 3D 活体网格双模碎解动态 VBO 渲染器（公共底座）。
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
      STRING_SLICE(1),
      STRING_SLICE_CAP(2),
      STRING_SLICE_SKIN(3);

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

   private final ByteBufferBuilder byteBuffer = new ByteBufferBuilder(262144);
   @Nullable private BufferBuilder builder;
   @Nullable private VertexBuffer vbo;
   private boolean building;
   private int uploadedVerts;

   /** 开启本帧合批构建（可在单帧内连续提交多个活体碎解实例）。 */
   public void beginFrame() {
      this.abortIfBuilding();
      this.builder = new BufferBuilder(this.byteBuffer, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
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

         float crackWave = Mth.clamp((p * 2.95F) - radNorm * 0.72F - r0 * 0.14F, 0.0F, 1.0F);
         float peelStart = 0.25F + radNorm * 0.20F + r1 * 0.18F;
         float peelT = Mth.clamp((p - peelStart) / Math.max(0.18F, 1.0F - peelStart), 0.0F, 1.0F);
         float peelEase = peelT * peelT * (3.0F - 2.0F * peelT);

         float shardAlpha = overallAlpha * (1.0F - smoothstep(0.58F, 1.0F, peelT));
         if (shardAlpha <= 0.004F) {
            continue;
         }
         float shardScale = 1.0F - 0.52F * smoothstep(0.42F, 1.0F, peelT);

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

   /** 提交一个 SE 2 {@code STRING_SLICE} 双斜切 4 块刚体滑移崩解实例（自动升级为精确平面剖分 + 实心星海断面）。 */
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
      StellarisMeshPlaneSlicer.SlicedMesh sliced = StellarisMeshPlaneSlicer.slice(mesh, planes);
      float slip = smoothstep(0.08F, 0.48F, Mth.clamp(progress, 0.0F, 1.0F));
      this.addPreciseStringSlice(frame, sliced, feetWorldPos, planes, slip, progress, energyScale, overallAlpha, false);
   }

   /**
    * 终极实心断面精确平面切片提交器：
    * 基于 {@link StellarisMeshPlaneSlicer.SlicedMesh} 输出激光齐整的 4 瓣刚体外壳（Mode 3 真实生物贴图或 Mode 1 星渊全息壳）
    * 与朝向切缝的<b>实心无尽星海横截面（Mode 2 Cap）</b>；支持击杀崩散与存活目标「错开定格 → 咔哒合拢」两种曲线。
    */
   public void addPreciseStringSlice(
      FxFrame frame,
      StellarisMeshPlaneSlicer.SlicedMesh sliced,
      Vec3 feetWorldPos,
      SlicePlanes planes,
      float slipFactor,
      float dissolveProgress,
      float energyScale,
      float overallAlpha,
      boolean useRealSkin
   ) {
      if (!this.building || sliced == null || sliced.shellTriCount <= 0 || overallAlpha <= 0.003F) {
         return;
      }
      float ox = (float)(feetWorldPos.x - frame.camera.x);
      float oy = (float)(feetWorldPos.y - frame.camera.y);
      float oz = (float)(feetWorldPos.z - frame.camera.z);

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

      float p = Mth.clamp(dissolveProgress, 0.0F, 1.0F);
      float slip = Mth.clamp(slipFactor, -0.15F, 1.45F);
      float shatterT = smoothstep(0.52F, 1.0F, p);
      float holoScale = (planes.hologramOnly() && !useRealSkin) ? 0.78F : 1.0F;
      int shellModeId = (useRealSkin && sliced.hasSkinTexture) ? ShatterMode.STRING_SLICE_SKIN.id : ShatterMode.STRING_SLICE.id;
      int progPacked = Mth.clamp(Math.round(p * 30000.0F), 0, 30000);

      // 预计算 4 块刚体的统一大尺度错位向量（保证外壳与实心星海断面 100% 严丝合缝，零撕裂！）
      float[] qDispX = new float[4];
      float[] qDispY = new float[4];
      float[] qDispZ = new float[4];
      float[] qTilt = new float[4];
      for (int q = 0; q < 4; q++) {
         int s1 = ((q & 1) != 0) ? 1 : -1;
         int s2 = ((q & 2) != 0) ? 1 : -1;
         float slipAmp = 0.68F * slip;
         float gapAmp = 0.24F * Math.max(0.0F, slip);
         qDispX[q] = (t1.x * s1 * 0.78F + t2.x * s2 * 0.50F) * slipAmp + (planes.n1x() * s1 + planes.n2x() * s2) * gapAmp;
         qDispY[q] = (0.14F * s1 + 0.10F * s2) * slipAmp + (planes.n1y() * s1 + planes.n2y() * s2) * gapAmp;
         qDispZ[q] = (t1.z * s1 * 0.78F + t2.z * s2 * 0.50F) * slipAmp + (planes.n1z() * s1 + planes.n2z() * s2) * gapAmp;
         qTilt[q] = slip * 0.14F * (s1 * s2);
      }

      // 1. 输出精确 Sutherland-Hodgman 裁剪外壳
      for (int t = 0; t < sliced.shellTriCount; t++) {
         int q = sliced.shellQuad[t] & 3;
         int s1 = ((q & 1) != 0) ? 1 : -1;
         int cid = sliced.shellCellHash[t];
         float r0 = StellarisEntityMeshCapture.hashU32Float(cid + 11);
         float r1 = StellarisEntityMeshCapture.hashU32Float(cid + 43);
         float r2 = StellarisEntityMeshCapture.hashU32Float(cid + 97);
         float seamProx = sliced.shellSeamProx[t];

         float localPeel = Mth.clamp((shatterT * 1.42F) - (1.0F - seamProx) * 0.30F - r0 * 0.24F, 0.0F, 1.0F);
         float shardAlpha = overallAlpha * holoScale * (1.0F - smoothstep(0.48F, 1.0F, localPeel)) * (1.0F - smoothstep(0.88F, 1.0F, p));
         if (shardAlpha <= 0.004F) {
            continue;
         }

         int cBase = t * 3;
         int pBase = t * 9;
         int uvBase = t * 6;
         float nx = sliced.shellNorm[cBase];
         float ny = sliced.shellNorm[cBase + 1];
         float nz = sliced.shellNorm[cBase + 2];

         // 刚体阶段围绕象限质心整体微倾，崩散阶段才切入晶胞局部飞散自旋
         float pivotX = localPeel > 0.01F ? sliced.shellCellCenter[cBase] : sliced.quadCenterX[q];
         float pivotY = localPeel > 0.01F ? sliced.shellCellCenter[cBase + 1] : sliced.quadCenterY[q];
         float pivotZ = localPeel > 0.01F ? sliced.shellCellCenter[cBase + 2] : sliced.quadCenterZ[q];

         float burst = localPeel * localPeel * (0.70F + 0.85F * r1);
         float dispX = qDispX[q] + (nx * 0.65F + t1.x * s1 * 0.35F) * burst;
         float dispY = qDispY[q] + (ny * 0.40F + 0.58F * r2) * burst;
         float dispZ = qDispZ[q] + (nz * 0.65F + t1.z * s1 * 0.35F) * burst;

         float angle = qTilt[q] + localPeel * (3.1F + 2.6F * r0) * s1;
         float ax = planes.n1x() * 0.55F + (r1 - 0.5F) * localPeel;
         float ay = 0.72F + (r2 - 0.5F) * localPeel;
         float az = planes.n1z() * 0.55F + (r0 - 0.5F) * localPeel;
         float aLen = Math.max(1.0E-4F, (float)Math.sqrt(ax * ax + ay * ay + az * az));
         ax /= aLen; ay /= aLen; az /= aLen;
         float cosA = (float)Math.cos(angle);
         float sinA = (float)Math.sin(angle);
         float[] rNorm = rotateRodrigues(nx, ny, nz, ax, ay, az, cosA, sinA);

         float shardScale = 1.0F - 0.54F * smoothstep(0.36F, 1.0F, localPeel);
         int seedPacked = Mth.clamp(Math.round(r0 * 30000.0F), 0, 30000);
         int seamPacked = Mth.clamp(Math.round(seamProx * 30000.0F), 0, 30000);

         for (int v = 0; v < 3; v++) {
            int vi = pBase + v * 3;
            float vxRaw = sliced.shellPos[vi];
            float vyRaw = sliced.shellPos[vi + 1];
            float vzRaw = sliced.shellPos[vi + 2];
            // 逐顶点精确写入线性物理切口距离（1.0=在切面上 0m，0.0=距切面 >= 0.40m），片元端精确指数衰减零大面虚胖！
            float vMinCut = Math.min(
               Math.abs(vxRaw * planes.n1x() + vyRaw * planes.n1y() + vzRaw * planes.n1z() - planes.d1()),
               Math.abs(vxRaw * planes.n2x() + vyRaw * planes.n2y() + vzRaw * planes.n2z() - planes.d2())
            );
            float linearProx = (shellModeId == ShatterMode.STRING_SLICE_SKIN.id)
               ? Mth.clamp(1.0F - vMinCut / 0.40F, 0.0F, 1.0F)
               : (float)Math.exp(-vMinCut * 18.0F);
            int vSeamPacked = Mth.clamp(Math.round(linearProx * 30000.0F), 0, 30000);

            float lx = (vxRaw - pivotX) * shardScale;
            float ly = (vyRaw - pivotY) * shardScale;
            float lz = (vzRaw - pivotZ) * shardScale;
            float[] rv = rotateRodrigues(lx, ly, lz, ax, ay, az, cosA, sinA);

            float wx = ox + pivotX + rv[0] + dispX;
            float wy = oy + pivotY + rv[1] + dispY;
            float wz = oz + pivotZ + rv[2] + dispZ;

            float vu = (shellModeId == ShatterMode.STRING_SLICE_SKIN.id)
               ? sliced.shellUv[uvBase + v * 2]
               : (sliced.shellBody[vi] * 0.5F + 0.5F);
            float vv = (shellModeId == ShatterMode.STRING_SLICE_SKIN.id)
               ? sliced.shellUv[uvBase + v * 2 + 1]
               : sliced.shellBody[vi + 1];
            int bzQuant = Mth.clamp(Math.round((sliced.shellBody[vi + 2] * 0.5F + 0.5F) * 255.0F), 0, 255);
            int packedFlags = shellModeId | (q << 2) | (bzQuant << 5);

            emitVertex(
               wx, wy, wz,
               v == 0 ? 1.0F : 0.0F,
               v == 1 ? 1.0F : 0.0F,
               v == 2 ? 1.0F : 0.0F,
               shardAlpha * Mth.clamp(energyScale, 0.25F, 1.5F),
               vu, vv,
               packedFlags,
               seedPacked,
               progPacked,
               vSeamPacked,
               rNorm[0], rNorm[1], rNorm[2]
            );
         }
      }

      // 2. 输出实心无尽星海横截面封口（Mode 2 STRING_SLICE_CAP，错位 > 0.02 时显现璀璨宇宙内腔！）
      float capOpenVis = smoothstep(0.015F, 0.14F, Math.abs(slip)) * (1.0F - smoothstep(0.56F, 0.90F, p));
      if (capOpenVis > 0.004F && sliced.capTriCount > 0) {
         float capAlpha = overallAlpha * capOpenVis;
         for (int t = 0; t < sliced.capTriCount; t++) {
            int q = sliced.capQuad[t] & 3;
            int cBase = t * 3;
            int pBase = t * 9;
            int uvBase = t * 6;
            float nx = sliced.capNorm[cBase];
            float ny = sliced.capNorm[cBase + 1];
            float nz = sliced.capNorm[cBase + 2];

            float pivotX = sliced.quadCenterX[q];
            float pivotY = sliced.quadCenterY[q];
            float pivotZ = sliced.quadCenterZ[q];

            float angle = qTilt[q];
            float ax = planes.n1x() * 0.55F;
            float ay = 0.72F;
            float az = planes.n1z() * 0.55F;
            float aLen = Math.max(1.0E-4F, (float)Math.sqrt(ax * ax + ay * ay + az * az));
            ax /= aLen; ay /= aLen; az /= aLen;
            float cosA = (float)Math.cos(angle);
            float sinA = (float)Math.sin(angle);
            float[] rNorm = rotateRodrigues(nx, ny, nz, ax, ay, az, cosA, sinA);

            float r0 = StellarisEntityMeshCapture.hashU32Float(sliced.capCellHash[t] + 37);
            int seedPacked = Mth.clamp(Math.round(r0 * 30000.0F), 0, 30000);
            int packedFlags = ShatterMode.STRING_SLICE_CAP.id | (q << 2);

            for (int v = 0; v < 3; v++) {
               int vi = pBase + v * 3;
               float lx = sliced.capPos[vi] - pivotX;
               float ly = sliced.capPos[vi + 1] - pivotY;
               float lz = sliced.capPos[vi + 2] - pivotZ;
               float[] rv = rotateRodrigues(lx, ly, lz, ax, ay, az, cosA, sinA);

               emitVertex(
                  ox + pivotX + rv[0] + qDispX[q],
                  oy + pivotY + rv[1] + qDispY[q],
                  oz + pivotZ + rv[2] + qDispZ[q],
                  v == 0 ? 1.0F : 0.0F,
                  v == 1 ? 1.0F : 0.0F,
                  v == 2 ? 1.0F : 0.0F,
                  capAlpha,
                  sliced.capPlaneUv[uvBase + v * 2],
                  sliced.capPlaneUv[uvBase + v * 2 + 1],
                  packedFlags,
                  seedPacked,
                  progPacked,
                  30000,
                  rNorm[0], rNorm[1], rNorm[2]
               );
            }
         }
      }
   }

   /** 结束本帧构筑并上传至共享动态 VBO；返回是否存在可绘制几何。 */
   public boolean finishAndUpload() {
      if (!this.building) {
         return false;
      }
      this.building = false;
      MeshData mesh = this.builder != null ? this.builder.build() : null;
      this.builder = null;
      if (mesh == null) {
         this.uploadedVerts = 0;
         return false;
      }
      int count = mesh.drawState().vertexCount();
      if (count <= 0) {
         mesh.close();
         this.uploadedVerts = 0;
         return false;
      }
      if (this.vbo == null) {
         this.vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      this.vbo.bind();
      this.vbo.upload(mesh);
      VertexBuffer.unbind();
      this.uploadedVerts = count;
      return true;
   }

   public boolean hasUploadedGeometry() {
      return this.vbo != null && this.uploadedVerts > 0;
   }

   /** 绘制至 {@code body} 暗部折射晶壳层（写入共享 D24 硬件深度）。 */
   public boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx, float energyScale) {
      return this.drawBody(frame, ctx, energyScale, null);
   }

   /** 绘制至 {@code body}（支持绑定真实生物皮肤主贴图驱动 Mode 3 实景切片）。 */
   public boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx, float energyScale, @Nullable ResourceLocation skinTex) {
      ShaderInstance shader = EngineShaders.entityShatterBody;
      if (shader == null || !this.hasUploadedGeometry()) {
         return false;
      }
      int skinGlId = resolveSkinGlId(skinTex);
      boolean hasSkin = skinGlId > 0;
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

      bindUniforms(shader, frame, ctx, false, energyScale, hasSkin);
      this.vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         EnginePipeline.bindOptional2D(shader.getId(), "EntitySkinTex", GlGuard.RELIEF_COLOR_UNIT, hasSkin ? skinGlId : ctx.blueNoiseTex());
         this.vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.depthMask(false);
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   /** 绘制至 {@code hdrGeo} 线性 HDR 晶脉/棱线/切缝层（继承共享 D24 深度零透穿自遮挡）。 */
   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx, float energyScale) {
      return this.drawHdr(frame, ctx, energyScale, null);
   }

   /** 绘制至 {@code hdrGeo}（支持绑定真实生物皮肤主贴图同步透明剔除与星光切口）。 */
   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx, float energyScale, @Nullable ResourceLocation skinTex) {
      ShaderInstance shader = EngineShaders.entityShatterHdr;
      if (shader == null || !this.hasUploadedGeometry()) {
         return false;
      }
      int skinGlId = resolveSkinGlId(skinTex);
      boolean hasSkin = skinGlId > 0;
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

      bindUniforms(shader, frame, ctx, true, energyScale, hasSkin);
      this.vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         EnginePipeline.bindOptional2D(shader.getId(), "EntitySkinTex", GlGuard.RELIEF_COLOR_UNIT, hasSkin ? skinGlId : ctx.blueNoiseTex());
         this.vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         RenderSystem.disableDepthTest();
      }
      return true;
   }

   private static int resolveSkinGlId(@Nullable ResourceLocation skinTex) {
      if (skinTex == null) {
         return 0;
      }
      try {
         AbstractTexture tex = Minecraft.getInstance().getTextureManager().getTexture(skinTex);
         return tex != null ? tex.getId() : 0;
      } catch (Throwable ignored) {
         return 0;
      }
   }

   private static void bindUniforms(
      ShaderInstance shader,
      FxFrame frame,
      EnginePipeline.RenderContext ctx,
      boolean hdrPass,
      float energyScale,
      boolean hasSkin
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
      shader.safeGetUniform("InvView").set(frame.inverseView);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      shader.safeGetUniform("ShatterParams").set(
         hdrPass ? 1.0F : 0.0F,
         Math.max(0.25F, energyScale),
         hdrPass ? 0.00028F : 0.0F,
         hasSkin ? 1.0F : 0.0F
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
         .addVertex(x, y, z)
         .setColor(r, g, b, Mth.clamp(a, 0.0F, 1.0F))
         .setUv(u, v)
         .setUv1(uv1u, uv1v)
         .setUv2(uv2u, uv2v)
         .setNormal(nx, ny, nz);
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
      if (this.builder != null) {
         try {
            MeshData stray = this.builder.build();
            if (stray != null) {
               stray.close();
            }
         } catch (Throwable ignored) {
         }
         this.builder = null;
      }
      this.building = false;
   }

   /** 释放 GPU VBO 与离堆顶点缓冲资源（必须在特效移除或切世界时调用）。 */
   public void close() {
      this.abortIfBuilding();
      if (this.vbo != null && RenderSystem.isOnRenderThread()) {
         this.vbo.close();
         this.vbo = null;
      }
      this.byteBuffer.close();
      this.uploadedVerts = 0;
   }
}
