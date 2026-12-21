package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.dankong;

import QWQ.QingYi.annihilationbladeex.annihilation_blade.render.TerminusShaders;
import QWQ.QingYi.annihilationbladeex.render_engine.EnginePipeline;
import QWQ.QingYi.annihilationbladeex.render_engine.FxFrame;
import QWQ.QingYi.annihilationbladeex.render_engine.gl.GlGuard;
import QWQ.QingYi.annihilationbladeex.render_engine.mesh.EntityMeshCapture;
import com.mojang.blaze3d.platform.GlStateManager.DestFactor;
import com.mojang.blaze3d.platform.GlStateManager.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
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
 * 湮灭之刃 SE 1「断空·瞬狱终闪」零 GC 立体几何构网器。
 * <p>
 * 负责将以下五类高辨识 3D 几何单次合批上传至共享动态 VBO，并通过 Body（写共享 D24 深度）→ HDR（读深度真加法）双通道输出：
 * <ol>
 *   <li><b>Part 0 · 因果骨骼居合残影</b>：直接以真实玩家历史姿态网格构筑冷靛暗核 × 棱面线框残影；</li>
 *   <li><b>Part 1 · 立体棱柱瞬闪斩线 & 残影胸口因果连线</b>：双交叉正交星刃棱片，360° 无死角且白昼高反差漆黑暗槽；</li>
 *   <li><b>Part 2 · 3D 立体死兆星菱形准星锚标</b>：旋转双层八角空间锁敌菱框，绝非扁平圆圈；</li>
 *   <li><b>Part 3 · 纳刀收刀垂直空间大斩面 & 贴地空间斩裂冲击环</b>；</li>
 *   <li><b>Part 4 · 残影手中真 3D 湮灭之刃纤锐太刀轮廓</b>。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusDankongMeshBuilder {
   @Nullable private ByteBufferBuilder solidMem;
   @Nullable private ByteBufferBuilder fxMem;
   @Nullable private BufferBuilder solidBuf;
   @Nullable private BufferBuilder fxBuf;
   @Nullable private VertexBuffer solidVbo;
   @Nullable private VertexBuffer fxVbo;
   private boolean building;
   private int solidVerts;
   private int fxVerts;

   public void beginFrame() {
      this.discardFrame();
      if (this.solidMem == null) this.solidMem = new ByteBufferBuilder(262144);
      if (this.fxMem == null) this.fxMem = new ByteBufferBuilder(196608);
      this.solidBuf = new BufferBuilder(this.solidMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.fxBuf = new BufferBuilder(this.fxMem, Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
      this.solidVerts = 0;
      this.fxVerts = 0;
   }

   public void discardFrame() {
      if (this.building) {
         this.building = false;
         releaseQuiet(this.solidBuf);
         releaseQuiet(this.fxBuf);
         this.solidBuf = null;
         this.fxBuf = null;
      }
      this.solidVerts = 0;
      this.fxVerts = 0;
   }

   private static void releaseQuiet(@Nullable BufferBuilder buf) {
      if (buf == null) return;
      try {
         MeshData rb = buf.build();
         if (rb != null) {
            rb.close();
         }
      } catch (Throwable ignored) {
      }
   }

   /** 提交一尊 因果骨骼居合残影（同时附带残影手中 3D 湮灭之刃太刀轮廓）。 */
   public void addCausalGhost(
      FxFrame frame,
      EntityMeshCapture.CapturedMesh mesh,
      Vec3 feetWorldPos,
      float bodyYawDeg,
      float energy,
      float dissolve01,
      float phase01,
      float magentaPulse,
      float blueprintMix,
      float alpha
   ) {
      if (!this.building || mesh == null || mesh.triCount <= 0 || alpha <= 0.004F || dissolve01 >= 0.995F) {
         return;
      }
      float ox = (float)(feetWorldPos.x - frame.camera.x);
      float oy = (float)(feetWorldPos.y - frame.camera.y);
      float oz = (float)(feetWorldPos.z - frame.camera.z);

      int rMag = toByte(magentaPulse);
      int gEng = toByte(energy * 0.4F);
      int bBlue = toByte(blueprintMix);
      int aInt = toByte(alpha);
      int disByte = toByte(dissolve01);
      int phaseByte = toByte(phase01);

      for (int t = 0; t < mesh.triCount; t++) {
         int o9 = t * 9;
         int o3 = t * 3;
         float nx = mesh.triNorm[o3], ny = mesh.triNorm[o3 + 1], nz = mesh.triNorm[o3 + 2];
         // 为每个三角形顶点分配棱边重心高亮权重：边沿两顶点 255、内角 90，勾勒出极精致的棱面线框感
         float x0 = ox + mesh.triPos[o9], y0 = oy + mesh.triPos[o9 + 1], z0 = oz + mesh.triPos[o9 + 2];
         float x1 = ox + mesh.triPos[o9 + 3], y1 = oy + mesh.triPos[o9 + 4], z1 = oz + mesh.triPos[o9 + 5];
         float x2 = ox + mesh.triPos[o9 + 6], y2 = oy + mesh.triPos[o9 + 7], z2 = oz + mesh.triPos[o9 + 8];
         float h0 = Mth.clamp(mesh.triBodyCoord[o9 + 1], 0.0F, 1.0F);
         float h1 = Mth.clamp(mesh.triBodyCoord[o9 + 4], 0.0F, 1.0F);
         float h2 = Mth.clamp(mesh.triBodyCoord[o9 + 7], 0.0F, 1.0F);

         this.solidBuf.addVertex(x0, y0, z0).setColor(rMag, gEng, bBlue, aInt).setUv(0.0F, h0).setUv1(0, disByte).setUv2(phaseByte, 245).setNormal(nx, ny, nz);
         this.solidBuf.addVertex(x1, y1, z1).setColor(rMag, gEng, bBlue, aInt).setUv(1.0F, h1).setUv1(0, disByte).setUv2(phaseByte, 130).setNormal(nx, ny, nz);
         this.solidBuf.addVertex(x2, y2, z2).setColor(rMag, gEng, bBlue, aInt).setUv(0.5F, h2).setUv1(0, disByte).setUv2(phaseByte, 245).setNormal(nx, ny, nz);
         this.solidVerts += 3;
      }

      // 在残影右手居合持刀位构筑纤锐 3D 湮灭之刃反曲太刀剪影（长 1.55m，向后下方收刃或前劈）
      float yawRad = (float)Math.toRadians(bodyYawDeg);
      float sinY = (float)Math.sin(yawRad);
      float cosY = (float)Math.cos(yawRad);
      // 玩家前向 = (-sinY, 0, cosY)，右向 = (-cosY, 0, -sinY)
      float fx = -sinY, fz = cosY;
      float rx = -cosY, rz = -sinY;

      float handX = ox + rx * 0.36F + fx * 0.28F;
      float handY = oy + mesh.height * 0.60F;
      float handZ = oz + rz * 0.36F + fz * 0.28F;

      float bladeLen = 1.52F;
      float tipX = handX + fx * bladeLen * 0.88F - rx * bladeLen * 0.38F;
      float tipY = handY - bladeLen * 0.22F;
      float tipZ = handZ + fz * bladeLen * 0.88F - rz * bladeLen * 0.38F;
      float midX = (handX + tipX) * 0.5F + rx * 0.04F;
      float midY = (handY + tipY) * 0.5F + 0.05F;
      float midZ = (handZ + tipZ) * 0.5F + rz * 0.04F;

      float wSpine = 0.024F;
      float bladeAlpha = alpha * (1.0F - dissolve01 * dissolve01);
      int bA = toByte(bladeAlpha);
      // 刃身两段微弯太刀（背脊 uv.y=0，极锐切锋 uv.y=1）
      emitRibbonQuad(this.solidBuf, handX, handY, handZ, midX, midY, midZ, 0.0F, wSpine, 0.0F, 0.0F, 0.55F, rMag, gEng, bBlue, bA, 4, disByte, phaseByte, 255);
      emitRibbonQuad(this.solidBuf, midX, midY, midZ, tipX, tipY, tipZ, 0.0F, wSpine * 0.65F, 0.0F, 0.55F, 1.0F, rMag, gEng, bBlue, bA, 4, disByte, phaseByte, 255);
      this.solidVerts += 12;
   }

   /**
    * 提交一条中腹饱满、两锋极尖的 3D 楔形立体棱柱空间斩线（3 段式双正交交叉星刃，360° 任意视角皆锋锐厚重，
    * 中腹撑足墨黑空间伤口厚度、两端削尖如刃，既具备强斩杀重量感又彻底告别等宽粗荧光灯管）。
    */
   public void addPrismSlashLine(
      FxFrame frame,
      Vec3 startWorld,
      Vec3 endWorld,
      float halfWidth,
      float energy,
      float phase01,
      float magentaPulse,
      float blueprintMix,
      float alpha
   ) {
      if (!this.building || alpha <= 0.004F || halfWidth <= 0.001F) {
         return;
      }
      float sx = (float)(startWorld.x - frame.camera.x);
      float sy = (float)(startWorld.y - frame.camera.y);
      float sz = (float)(startWorld.z - frame.camera.z);
      float ex = (float)(endWorld.x - frame.camera.x);
      float ey = (float)(endWorld.y - frame.camera.y);
      float ez = (float)(endWorld.z - frame.camera.z);

      float dx = ex - sx, dy = ey - sy, dz = ez - sz;
      float len = (float)Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (len < 0.02F) {
         return;
      }
      float ux = dx / len, uy = dy / len, uz = dz / len;

      // 构造垂直于线段的双正交交叉基向量 (p1, p2)
      float refX = Math.abs(uy) > 0.90F ? 1.0F : 0.0F;
      float refY = Math.abs(uy) > 0.90F ? 0.0F : 1.0F;
      float p1x = -uz * refY, p1y = uz * refX, p1z = ux * refY - uy * refX;
      float p1Len = (float)Math.sqrt(p1x * p1x + p1y * p1y + p1z * p1z);
      if (p1Len < 1.0E-4F) {
         p1x = 1.0F; p1y = 0.0F; p1z = 0.0F;
      } else {
         p1x /= p1Len; p1y /= p1Len; p1z /= p1Len;
      }
      float p2x = uy * p1z - uz * p1y;
      float p2y = uz * p1x - ux * p1z;
      float p2z = ux * p1y - uy * p1x;

      int rMag = toByte(magentaPulse);
      int gEng = toByte(energy * 0.4F);
      int bBlue = toByte(blueprintMix);
      int aInt = toByte(alpha);
      int phaseByte = toByte(phase01);

      // 5 段顺滑刀腹双交叉星刃（0.0 极尖 -> 0.12 -> 0.30 满腹 -> 0.70 满腹 -> 0.88 -> 1.0 极尖），弧线丝滑零折角
      emitTaperedCrossBlade(this.fxBuf, sx, sy, sz, ex, ey, ez, p1x * halfWidth, p1y * halfWidth, p1z * halfWidth, p2x, p2y, p2z, rMag, gEng, bBlue, aInt, 1, 0, phaseByte);
      emitTaperedCrossBlade(this.fxBuf, sx, sy, sz, ex, ey, ez, p2x * halfWidth, p2y * halfWidth, p2z * halfWidth, p1x, p1y, p1z, rMag, gEng, bBlue, aInt, 1, 0, phaseByte);
      this.fxVerts += 60;
   }

   /**
    * 提交一记切口“一闪”十字星核瞬爆锋芒（主芒沿真实刀向高速拉长、副芒沿切面法线短锐炸开，
    * 强力补足瞬闪命中与纳刀齐斩瞬间的近距斩杀视觉冲击锚点，绝不糊满全屏）。
    */
   public void addCutImpactBurst(
      FxFrame frame,
      Vec3 centerWorld,
      Vector3f slashTangent,
      Vector3f slashNormal,
      float mainHalfLen,
      float mainHalfWidth,
      float energy,
      float magentaPulse,
      float blueprintMix,
      float alpha
   ) {
      if (!this.building || alpha <= 0.005F || mainHalfLen <= 0.03F || mainHalfWidth <= 0.004F) {
         return;
      }
      float cx = (float)(centerWorld.x - frame.camera.x);
      float cy = (float)(centerWorld.y - frame.camera.y);
      float cz = (float)(centerWorld.z - frame.camera.z);

      Vector3f tDir = new Vector3f(slashTangent);
      if (tDir.lengthSquared() < 1.0E-5F) tDir.set(1.0F, 0.0F, 0.0F); else tDir.normalize();
      Vector3f nDir = new Vector3f(slashNormal);
      if (nDir.lengthSquared() < 1.0E-5F) nDir.set(0.0F, 1.0F, 0.0F); else nDir.normalize();
      Vector3f viewAxis = new Vector3f(-cx, -cy, -cz);
      if (viewAxis.lengthSquared() < 1.0E-5F) viewAxis.set(0.0F, 0.0F, 1.0F); else viewAxis.normalize();

      // 始终迎向相机的十字星核双芒，保证 360° 视角均可清晰读出斩杀爆点（安全防共线 NaN）
      Vector3f mainSide = new Vector3f(viewAxis).cross(tDir);
      if (mainSide.lengthSquared() < 1.0E-5F) mainSide.set(nDir); else mainSide.normalize();
      Vector3f crossDir = new Vector3f(mainSide);
      Vector3f crossSide = new Vector3f(tDir);

      int rMag = toByte(magentaPulse);
      int gEng = toByte(energy * 0.4F);
      int bBlue = toByte(blueprintMix);
      int aInt = toByte(alpha);

      // 主芒：沿真实刀向极锐拉长（part=5）
      emitStarFlareQuad(
         this.fxBuf, cx, cy, cz,
         tDir.x * mainHalfLen, tDir.y * mainHalfLen, tDir.z * mainHalfLen,
         mainSide.x * mainHalfWidth, mainSide.y * mainHalfWidth, mainSide.z * mainHalfWidth,
         viewAxis.x, viewAxis.y, viewAxis.z, rMag, gEng, bBlue, aInt, 5
      );
      // 副芒：垂直于刀向的短锐十字交叉芒
      float crossLen = mainHalfLen * 0.46F;
      float crossW = mainHalfWidth * 0.72F;
      emitStarFlareQuad(
         this.fxBuf, cx, cy, cz,
         crossDir.x * crossLen, crossDir.y * crossLen, crossDir.z * crossLen,
         crossSide.x * crossW, crossSide.y * crossW, crossSide.z * crossW,
         viewAxis.x, viewAxis.y, viewAxis.z, rMag, gEng, bBlue, aInt, 5
      );
      this.fxVerts += 12;
   }

   /** 提交一枚 3D 立体死兆星双层菱形空间准星锚标（悬于被锁定目标胸口，面向镜头略带 3D 旋倾）。 */
   public void addDeathStarMark(
      FxFrame frame,
      Vec3 centerWorld,
      float radius,
      float spinRad,
      float energy,
      float magentaPulse,
      float blueprintMix,
      float alpha
   ) {
      if (!this.building || alpha <= 0.004F || radius <= 0.02F) {
         return;
      }
      float cx = (float)(centerWorld.x - frame.camera.x);
      float cy = (float)(centerWorld.y - frame.camera.y);
      float cz = (float)(centerWorld.z - frame.camera.z);

      Vector3f right = new Vector3f(frame.left).negate().normalize();
      Vector3f up = new Vector3f(frame.up).normalize();
      Vector3f fwd = new Vector3f(right).cross(up).normalize();

      int rMag = toByte(magentaPulse);
      int gEng = toByte(energy * 0.4F);
      int bBlue = toByte(blueprintMix);
      int aInt = toByte(alpha);

      // 外层 4 边纤锐旋转菱框
      float thickness = Math.max(0.018F, radius * 0.085F);
      emitDiamondRing(this.fxBuf, cx, cy, cz, right, up, fwd, radius, thickness, spinRad, rMag, gEng, bBlue, aInt);
      // 内层反旋 45° 极细星针框
      emitDiamondRing(this.fxBuf, cx, cy, cz, right, up, fwd, radius * 0.56F, thickness * 0.65F, -spinRad * 1.4F + 0.7854F, rMag, gEng, bBlue, aInt);
      this.fxVerts += 48;
   }

   /** 提交纳刀收刀垂直空间大斩面与贴地空间斩裂冲击波环。 */
   public void addSheatheShockRing(
      FxFrame frame,
      Vec3 centerWorld,
      float radius,
      float bandWidth,
      float energy,
      float magentaPulse,
      float blueprintMix,
      float alpha
   ) {
      if (!this.building || alpha <= 0.004F || radius <= 0.05F) {
         return;
      }
      float cx = (float)(centerWorld.x - frame.camera.x);
      float cy = (float)(centerWorld.y - frame.camera.y);
      float cz = (float)(centerWorld.z - frame.camera.z);

      int segs = 36;
      float rIn = Math.max(0.02F, radius - bandWidth * 0.5F);
      float rOut = radius + bandWidth * 0.5F;
      int rMag = toByte(magentaPulse);
      int gEng = toByte(energy * 0.4F);
      int bBlue = toByte(blueprintMix);
      int aInt = toByte(alpha);

      for (int i = 0; i < segs; i++) {
         float a0 = (float)(i * (Math.PI * 2.0) / segs);
         float a1 = (float)(((i + 1) % segs) * (Math.PI * 2.0) / segs);
         float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
         float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
         float u0 = (float)i / segs, u1 = (float)(i + 1) / segs;

         float ix0 = cx + c0 * rIn, iz0 = cz + s0 * rIn;
         float ox0 = cx + c0 * rOut, oz0 = cz + s0 * rOut;
         float ox1 = cx + c1 * rOut, oz1 = cz + s1 * rOut;
         float ix1 = cx + c1 * rIn, iz1 = cz + s1 * rIn;

         this.fxBuf.addVertex(ix0, cy, iz0).setColor(rMag, gEng, bBlue, aInt).setUv(u0, 0.0F).setUv1(3, 0).setUv2(0, 255).setNormal(0.0F, 1.0F, 0.0F);
         this.fxBuf.addVertex(ox0, cy, oz0).setColor(rMag, gEng, bBlue, aInt).setUv(u0, 1.0F).setUv1(3, 0).setUv2(0, 255).setNormal(0.0F, 1.0F, 0.0F);
         this.fxBuf.addVertex(ox1, cy, oz1).setColor(rMag, gEng, bBlue, aInt).setUv(u1, 1.0F).setUv1(3, 0).setUv2(0, 255).setNormal(0.0F, 1.0F, 0.0F);

         this.fxBuf.addVertex(ix0, cy, iz0).setColor(rMag, gEng, bBlue, aInt).setUv(u0, 0.0F).setUv1(3, 0).setUv2(0, 255).setNormal(0.0F, 1.0F, 0.0F);
         this.fxBuf.addVertex(ox1, cy, oz1).setColor(rMag, gEng, bBlue, aInt).setUv(u1, 1.0F).setUv1(3, 0).setUv2(0, 255).setNormal(0.0F, 1.0F, 0.0F);
         this.fxBuf.addVertex(ix1, cy, iz1).setColor(rMag, gEng, bBlue, aInt).setUv(u1, 0.0F).setUv1(3, 0).setUv2(0, 255).setNormal(0.0F, 1.0F, 0.0F);
         this.fxVerts += 6;
      }
   }

   /** 能力 P2/P4：目标腰际旋转因果凝滞锁环 & 斩切切平面发光环（沿任意 3D 法线展开）。 */
   public void addPlaneRing(
      FxFrame frame, Vec3 centerWorld, Vector3f planeNormal,
      float radius, float ringWidth, float energy, float magPulse, float bpMix, float alpha
   ) {
      if (!this.building || alpha <= 0.004F || radius <= 0.04F) {
         return;
      }
      Vector3f n = new Vector3f(planeNormal);
      if (n.lengthSquared() < 1.0E-5F) n.set(0.0F, 1.0F, 0.0F); else n.normalize();
      Vector3f u = new Vector3f(n).cross(Math.abs(n.y) < 0.9F ? 0.0F : 1.0F, Math.abs(n.y) < 0.9F ? 1.0F : 0.0F, 0.0F).normalize();
      Vector3f v = new Vector3f(n).cross(u).normalize();

      float rx = (float)(centerWorld.x - frame.camera.x);
      float ry = (float)(centerWorld.y - frame.camera.y);
      float rz = (float)(centerWorld.z - frame.camera.z);
      float innerR = Math.max(0.02F, radius - ringWidth * 0.5F);
      float outerR = radius + ringWidth * 0.5F;
      int r = toByte(magPulse), g = toByte(energy * 0.4F), b = toByte(bpMix), aInt = toByte(alpha);

      int segs = 24;
      for (int i = 0; i < segs; i++) {
         float a0 = (float)(i * Math.PI * 2.0 / segs);
         float a1 = (float)((i + 1) * Math.PI * 2.0 / segs);
         float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
         float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
         float ox0 = rx + (u.x * c0 + v.x * s0) * outerR, oy0 = ry + (u.y * c0 + v.y * s0) * outerR, oz0 = rz + (u.z * c0 + v.z * s0) * outerR;
         float ox1 = rx + (u.x * c1 + v.x * s1) * outerR, oy1 = ry + (u.y * c1 + v.y * s1) * outerR, oz1 = rz + (u.z * c1 + v.z * s1) * outerR;
         float ix0 = rx + (u.x * c0 + v.x * s0) * innerR, iy0 = ry + (u.y * c0 + v.y * s0) * innerR, iz0 = rz + (u.z * c0 + v.z * s0) * innerR;
         float ix1 = rx + (u.x * c1 + v.x * s1) * innerR, iy1 = ry + (u.y * c1 + v.y * s1) * innerR, iz1 = rz + (u.z * c1 + v.z * s1) * innerR;

         this.fxBuf.addVertex(ix0, iy0, iz0).setColor(r, g, b, aInt).setUv((float)i / segs, 0.0F).setUv1(3, 0).setUv2(0, 200).setNormal(n.x, n.y, n.z);
         this.fxBuf.addVertex(ox0, oy0, oz0).setColor(r, g, b, aInt).setUv((float)i / segs, 1.0F).setUv1(3, 0).setUv2(0, 255).setNormal(n.x, n.y, n.z);
         this.fxBuf.addVertex(ox1, oy1, oz1).setColor(r, g, b, aInt).setUv((float)(i + 1) / segs, 1.0F).setUv1(3, 0).setUv2(0, 255).setNormal(n.x, n.y, n.z);

         this.fxBuf.addVertex(ix0, iy0, iz0).setColor(r, g, b, aInt).setUv((float)i / segs, 0.0F).setUv1(3, 0).setUv2(0, 200).setNormal(n.x, n.y, n.z);
         this.fxBuf.addVertex(ox1, oy1, oz1).setColor(r, g, b, aInt).setUv((float)(i + 1) / segs, 1.0F).setUv1(3, 0).setUv2(0, 255).setNormal(n.x, n.y, n.z);
         this.fxBuf.addVertex(ix1, iy1, iz1).setColor(r, g, b, aInt).setUv((float)(i + 1) / segs, 0.0F).setUv1(3, 0).setUv2(0, 200).setNormal(n.x, n.y, n.z);
         this.fxVerts += 6;
      }
   }

   private static void emitDiamondRing(
      BufferBuilder buf, float cx, float cy, float cz,
      Vector3f right, Vector3f up, Vector3f fwd,
      float rad, float thick, float spin,
      int r, int g, int b, int a
   ) {
      float[] px = new float[4], py = new float[4], pz = new float[4];
      float[] qx = new float[4], qy = new float[4], qz = new float[4];
      float rIn = Math.max(0.01F, rad - thick);
      for (int i = 0; i < 4; i++) {
         float ang = spin + i * 1.5707963F;
         float c = (float)Math.cos(ang), s = (float)Math.sin(ang);
         float dx = right.x * c + up.x * s;
         float dy = right.y * c + up.y * s;
         float dz = right.z * c + up.z * s;
         px[i] = cx + dx * rad; py[i] = cy + dy * rad; pz[i] = cz + dz * rad;
         qx[i] = cx + dx * rIn; qy[i] = cy + dy * rIn; qz[i] = cz + dz * rIn;
      }
      for (int i = 0; i < 4; i++) {
         int j = (i + 1) & 3;
         buf.addVertex(qx[i], qy[i], qz[i]).setColor(r, g, b, a).setUv(0.0F, 0.0F).setUv1(2, 0).setUv2(0, 255).setNormal(fwd.x, fwd.y, fwd.z);
         buf.addVertex(px[i], py[i], pz[i]).setColor(r, g, b, a).setUv(0.0F, 1.0F).setUv1(2, 0).setUv2(0, 255).setNormal(fwd.x, fwd.y, fwd.z);
         buf.addVertex(px[j], py[j], pz[j]).setColor(r, g, b, a).setUv(1.0F, 1.0F).setUv1(2, 0).setUv2(0, 255).setNormal(fwd.x, fwd.y, fwd.z);

         buf.addVertex(qx[i], qy[i], qz[i]).setColor(r, g, b, a).setUv(0.0F, 0.0F).setUv1(2, 0).setUv2(0, 255).setNormal(fwd.x, fwd.y, fwd.z);
         buf.addVertex(px[j], py[j], pz[j]).setColor(r, g, b, a).setUv(1.0F, 1.0F).setUv1(2, 0).setUv2(0, 255).setNormal(fwd.x, fwd.y, fwd.z);
         buf.addVertex(qx[j], qy[j], qz[j]).setColor(r, g, b, a).setUv(1.0F, 0.0F).setUv1(2, 0).setUv2(0, 255).setNormal(fwd.x, fwd.y, fwd.z);
      }
   }

   private static void emitTaperedCrossBlade(
      BufferBuilder buf,
      float sx, float sy, float sz, float ex, float ey, float ez,
      float wx, float wy, float wz,
      float nx, float ny, float nz,
      int r, int g, int b, int a, int part, int disByte, int phaseByte
   ) {
      // 6 个纵剖节点：平滑剑腹曲线（两端削尖至 4%，无折角感）
      float[] ts = {0.0F, 0.12F, 0.30F, 0.70F, 0.88F, 1.0F};
      float[] ws = {0.04F, 0.65F, 1.0F, 1.0F, 0.65F, 0.04F};
      for (int i = 0; i < 5; i++) {
         float t0 = ts[i], t1 = ts[i + 1];
         float w0 = ws[i], w1 = ws[i + 1];
         float p0x = sx + (ex - sx) * t0, p0y = sy + (ey - sy) * t0, p0z = sz + (ez - sz) * t0;
         float p1x = sx + (ex - sx) * t1, p1y = sy + (ey - sy) * t1, p1z = sz + (ez - sz) * t1;
         float w0x = wx * w0, w0y = wy * w0, w0z = wz * w0;
         float w1x = wx * w1, w1y = wy * w1, w1z = wz * w1;

         buf.addVertex(p0x - w0x, p0y - w0y, p0z - w0z).setColor(r, g, b, a).setUv(t0, 0.0F).setUv1(part, disByte).setUv2(phaseByte, 255).setNormal(nx, ny, nz);
         buf.addVertex(p0x + w0x, p0y + w0y, p0z + w0z).setColor(r, g, b, a).setUv(t0, 1.0F).setUv1(part, disByte).setUv2(phaseByte, 255).setNormal(nx, ny, nz);
         buf.addVertex(p1x + w1x, p1y + w1y, p1z + w1z).setColor(r, g, b, a).setUv(t1, 1.0F).setUv1(part, disByte).setUv2(phaseByte, 255).setNormal(nx, ny, nz);

         buf.addVertex(p0x - w0x, p0y - w0y, p0z - w0z).setColor(r, g, b, a).setUv(t0, 0.0F).setUv1(part, disByte).setUv2(phaseByte, 255).setNormal(nx, ny, nz);
         buf.addVertex(p1x + w1x, p1y + w1y, p1z + w1z).setColor(r, g, b, a).setUv(t1, 1.0F).setUv1(part, disByte).setUv2(phaseByte, 255).setNormal(nx, ny, nz);
         buf.addVertex(p1x - w1x, p1y - w1y, p1z - w1z).setColor(r, g, b, a).setUv(t1, 0.0F).setUv1(part, disByte).setUv2(phaseByte, 255).setNormal(nx, ny, nz);
      }
   }

   private static void emitStarFlareQuad(
      BufferBuilder buf,
      float cx, float cy, float cz,
      float ux, float uy, float uz,
      float vx, float vy, float vz,
      float nx, float ny, float nz,
      int r, int g, int b, int a, int part
   ) {
      buf.addVertex(cx - ux - vx, cy - uy - vy, cz - uz - vz).setColor(r, g, b, a).setUv(0.0F, 0.0F).setUv1(part, 0).setUv2(0, 255).setNormal(nx, ny, nz);
      buf.addVertex(cx - ux + vx, cy - uy + vy, cz - uz + vz).setColor(r, g, b, a).setUv(0.0F, 1.0F).setUv1(part, 0).setUv2(0, 255).setNormal(nx, ny, nz);
      buf.addVertex(cx + ux + vx, cy + uy + vy, cz + uz + vz).setColor(r, g, b, a).setUv(1.0F, 1.0F).setUv1(part, 0).setUv2(0, 255).setNormal(nx, ny, nz);

      buf.addVertex(cx - ux - vx, cy - uy - vy, cz - uz - vz).setColor(r, g, b, a).setUv(0.0F, 0.0F).setUv1(part, 0).setUv2(0, 255).setNormal(nx, ny, nz);
      buf.addVertex(cx + ux + vx, cy + uy + vy, cz + uz + vz).setColor(r, g, b, a).setUv(1.0F, 1.0F).setUv1(part, 0).setUv2(0, 255).setNormal(nx, ny, nz);
      buf.addVertex(cx + ux - vx, cy + uy - vy, cz + uz - vz).setColor(r, g, b, a).setUv(1.0F, 0.0F).setUv1(part, 0).setUv2(0, 255).setNormal(nx, ny, nz);
   }

   private static void emitRibbonQuad(
      BufferBuilder buf,
      float sx, float sy, float sz, float ex, float ey, float ez,
      float wx, float wy, float wz, float u0, float u1,
      int r, int g, int b, int a, int part, int disByte, int phaseByte, int aux
   ) {
      buf.addVertex(sx - wx, sy - wy, sz - wz).setColor(r, g, b, a).setUv(u0, 0.0F).setUv1(part, disByte).setUv2(phaseByte, aux).setNormal(0.0F, 1.0F, 0.0F);
      buf.addVertex(sx + wx, sy + wy, sz + wz).setColor(r, g, b, a).setUv(u0, 1.0F).setUv1(part, disByte).setUv2(phaseByte, aux).setNormal(0.0F, 1.0F, 0.0F);
      buf.addVertex(ex + wx, ey + wy, ez + wz).setColor(r, g, b, a).setUv(u1, 1.0F).setUv1(part, disByte).setUv2(phaseByte, aux).setNormal(0.0F, 1.0F, 0.0F);

      buf.addVertex(sx - wx, sy - wy, sz - wz).setColor(r, g, b, a).setUv(u0, 0.0F).setUv1(part, disByte).setUv2(phaseByte, aux).setNormal(0.0F, 1.0F, 0.0F);
      buf.addVertex(ex + wx, ey + wy, ez + wz).setColor(r, g, b, a).setUv(u1, 1.0F).setUv1(part, disByte).setUv2(phaseByte, aux).setNormal(0.0F, 1.0F, 0.0F);
      buf.addVertex(ex - wx, ey - wy, ez - wz).setColor(r, g, b, a).setUv(u1, 0.0F).setUv1(part, disByte).setUv2(phaseByte, aux).setNormal(0.0F, 1.0F, 0.0F);
   }

   public boolean uploadFrame() {
      if (!this.building) {
         return false;
      }
      this.building = false;
      this.solidVbo = uploadOne(this.solidBuf, this.solidVbo);
      this.fxVbo = uploadOne(this.fxBuf, this.fxVbo);
      this.solidBuf = null;
      this.fxBuf = null;
      return this.solidVerts > 0 || this.fxVerts > 0;
   }

   @Nullable
   private static VertexBuffer uploadOne(@Nullable BufferBuilder buf, @Nullable VertexBuffer vbo) {
      if (buf == null) return vbo;
      MeshData rendered = buf.build();
      if (rendered == null) {
         return vbo;
      }
      if (vbo == null) {
         vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      vbo.bind();
      vbo.upload(rendered);
      VertexBuffer.unbind();
      return vbo;
   }

   public boolean drawBody(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.dankongGeoBody;
      if (shader == null || (this.solidVerts <= 0 && this.fxVerts <= 0)) {
         return false;
      }
      RenderSystem.disableCull();
      RenderSystem.enableBlend();
      RenderSystem.blendFuncSeparate(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);

      bindGeoUniforms(shader, frame, ctx);
      boolean drew = false;
      // 1. 因果残影与 3D 刀身写共享 D24 硬件深度实现自遮挡
      if (this.solidVerts > 0 && this.solidVbo != null) {
         if (ctx.hasGeoDepth()) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(true);
         }
         drawVbo(shader, this.solidVbo, ctx);
         drew = true;
      }
      // 2. 斩线暗槽、死兆星与大斩面读共享 D24 不写深度，实现穿门/穿残影真前后遮挡
      if (this.fxVerts > 0 && this.fxVbo != null) {
         if (ctx.hasGeoDepth()) {
            RenderSystem.enableDepthTest();
            RenderSystem.depthFunc(GL11.GL_LEQUAL);
            RenderSystem.depthMask(false);
         }
         drawVbo(shader, this.fxVbo, ctx);
         drew = true;
      }
      RenderSystem.depthMask(false);
      RenderSystem.disableDepthTest();
      return drew;
   }

   public boolean drawHdr(FxFrame frame, EnginePipeline.RenderContext ctx) {
      ShaderInstance shader = TerminusShaders.dankongGeoHdr;
      if (shader == null || (this.solidVerts <= 0 && this.fxVerts <= 0)) {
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

      bindGeoUniforms(shader, frame, ctx);
      boolean drew = false;
      if (this.solidVerts > 0 && this.solidVbo != null) {
         drawVbo(shader, this.solidVbo, ctx);
         drew = true;
      }
      if (this.fxVerts > 0 && this.fxVbo != null) {
         drawVbo(shader, this.fxVbo, ctx);
         drew = true;
      }
      RenderSystem.disableDepthTest();
      return drew;
   }

   private static void bindGeoUniforms(ShaderInstance shader, FxFrame frame, EnginePipeline.RenderContext ctx) {
      shader.safeGetUniform("ModelViewMat").set(frame.view);
      shader.safeGetUniform("ProjMat").set(frame.projection);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("AbTime").set(frame.time);
      shader.safeGetUniform("CamPos").set((float)frame.camera.x, (float)frame.camera.y, (float)frame.camera.z);
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.blueNoiseTex());
   }

   private static void drawVbo(ShaderInstance shader, VertexBuffer vbo, EnginePipeline.RenderContext ctx) {
      vbo.bind();
      shader.apply();
      try {
         EnginePipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         vbo.draw();
      } finally {
         GlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
      }
   }

   private static int toByte(float v) {
      return Math.round(Mth.clamp(v, 0.0F, 1.0F) * 255.0F);
   }

   public void destroy() {
      this.discardFrame();
      if (this.solidVbo != null) {
         this.solidVbo.close();
         this.solidVbo = null;
      }
      if (this.fxVbo != null) {
         this.fxVbo.close();
         this.fxVbo = null;
      }
      if (this.solidMem != null) {
         this.solidMem.close();
         this.solidMem = null;
      }
      if (this.fxMem != null) {
         this.fxMem.close();
         this.fxMem = null;
      }
   }
}
