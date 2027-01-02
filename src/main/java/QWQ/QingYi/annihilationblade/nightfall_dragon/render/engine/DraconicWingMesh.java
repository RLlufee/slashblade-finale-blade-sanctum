package QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine;

import QWQ.QingYi.annihilationblade.render_engine.gl.FxCompat;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * D1 三段解剖龙翼网格构建器（肩 -> 高扬肘 -> 腕峰 -> 5 根流线指骨与 5 扇弯月曲面暗革翼膜）。
 * <p>
 * 骨骼比例、变截面六棱龙骨、弯勾重甲龙爪、指尖黑曜刃锋与右手系对称弯月翼膜对齐阶段二奇观原型，
 * 支持最高 {@code 1.0 rad} 展向空气阻力相位滞后与 {@code clearance in [0.35, 1.0]} 净空折收。
 */
@OnlyIn(Dist.CLIENT)
public final class DraconicWingMesh {
   public static final int PART_MEMBRANE = 0;
   public static final int PART_BONE_HEX = 1;
   public static final int PART_CLAW_SPUR = 2;
   public static final int PART_TIP_BLADE = 3;
   public static final int PART_WING_FLAME = 4;

   private static final int FINGER_COUNT = 5;
   private static final int MEM_GRID = 8;
   private static final int HEX_SIDES = 6;
   private static final float BASE_HALF_SPAN = 1.70F;
   private static final ResourceLocation FALLBACK_TEX = ResourceLocation.fromNamespaceAndPath("minecraft", "textures/misc/white.png");

   // 5 根辐射状翼指在肩局部空间的基准展开向量与骨半径（x=外展, y=上下, z=前后，负z朝背）
   private static final float[] FINGER_DX = new float[]{0.76F, 0.64F, 0.34F, -0.04F, -0.40F};
   private static final float[] FINGER_DY = new float[]{0.22F, -0.22F, -0.60F, -0.82F, -0.80F};
   private static final float[] FINGER_DZ = new float[]{-0.18F, -0.24F, -0.22F, -0.18F, -0.12F};
   private static final float[] FINGER_THICK = new float[]{0.052F, 0.044F, 0.038F, 0.034F, 0.030F};
   // 大尺度巨翼（w > 1.35）附加的 3D 穹顶展向扭转与 Z 轴扇面梯差，兼顾正面宽展与 60° 俯视阔帆投影
   private static final float[] GRAND_DX_ADD = new float[]{0.16F, 0.12F, 0.08F, 0.02F, 0.00F};
   private static final float[] GRAND_DY_ADD = new float[]{0.10F, 0.10F, 0.12F, 0.12F, 0.10F};
   private static final float[] GRAND_DZ_ADD = new float[]{-0.24F, -0.04F, 0.16F, 0.30F, 0.36F};

   // 变截面六棱龙骨 5 个轴向断面（臂骨两端关节膨大；指骨自腕节向指尖平滑收细）
   private static final float[] BONE_ST_Z = new float[]{0.00F, 0.14F, 0.50F, 0.86F, 1.00F};
   private static final float[] BONE_ST_SX = new float[]{1.24F, 0.88F, 0.78F, 0.86F, 1.18F};
   private static final float[] BONE_ST_SY = new float[]{1.28F, 0.96F, 0.88F, 0.94F, 1.22F};
   private static final float[] FINGER_ST_SX = new float[]{1.16F, 0.82F, 0.62F, 0.44F, 0.24F};
   private static final float[] FINGER_ST_SY = new float[]{1.20F, 0.88F, 0.66F, 0.46F, 0.26F};

   // 弯勾重甲龙爪 5 段截面（原点在关节，沿 +Y 上扬并向 +Z 前弯）
   private static final float[] CLAW_Y = new float[]{0.00F, 0.28F, 0.62F, 0.92F, 1.06F};
   private static final float[] CLAW_Z = new float[]{0.00F, 0.10F, 0.28F, 0.52F, 0.68F};
   private static final float[] CLAW_W = new float[]{0.18F, 0.14F, 0.09F, 0.04F, 0.004F};
   private static final float[] CLAW_D = new float[]{0.20F, 0.16F, 0.10F, 0.045F, 0.004F};

   // 指尖黑曜逆鳞骨刃 5 段截面（原点在指尖，沿 +Y 延伸并向 -Z 轻度反曲）
   private static final float[] BLADE_Y = new float[]{0.00F, 0.16F, 0.46F, 0.78F, 1.00F};
   private static final float[] BLADE_WR = new float[]{0.070F, 0.105F, 0.092F, 0.056F, 0.003F};
   private static final float[] BLADE_WL = new float[]{0.062F, 0.088F, 0.064F, 0.032F, 0.003F};
   private static final float[] BLADE_T = new float[]{0.032F, 0.038F, 0.030F, 0.018F, 0.003F};
   private static final float[] BLADE_Z = new float[]{0.00F, -0.01F, -0.04F, -0.09F, -0.15F};

   /** 单侧龙翼运动与形态描述符。 */
   public record WingSpec(
      Vec3 rootWorldPos,
      Vector3f basisRight,
      Vector3f basisUp,
      Vector3f basisBack,
      float sideSign,
      float halfSpanMeters,
      float clearance01,
      float flapPhaseRad,
      float flapAmplitude,
      float hover01,
      float sprint01,
      float formState01,
      float energy01,
      float goldRatio01,
      float alpha,
      int seedByte
   ) {
   }

   // 复用的变换矩阵与骨架工作缓冲
   private final Matrix4f anchorMat = new Matrix4f();
   private final Matrix4f shoulderMat = new Matrix4f();
   private final Matrix4f workMat = new Matrix4f();
   private final Matrix4f localMat = new Matrix4f();

   private final Vector3f axisX = new Vector3f();
   private final Vector3f axisY = new Vector3f();
   private final Vector3f axisZ = new Vector3f();
   private final Vector3f localElbow = new Vector3f();
   private final Vector3f localWrist = new Vector3f();
   private final Vector3f localWristOff = new Vector3f();
   private final Vector3f localFlank = new Vector3f();
   private final Vector3f[] localFingerVecs = new Vector3f[FINGER_COUNT];
   private final Vector3f[] localFingerTips = new Vector3f[FINGER_COUNT];

   // 相机相对坐标骨架节点（用于回退渲染与外部查询）
   private final Vector3f worldShoulder = new Vector3f();
   private final Vector3f worldElbow = new Vector3f();
   private final Vector3f worldWrist = new Vector3f();
   private final Vector3f[] worldFingerTips = new Vector3f[FINGER_COUNT];
   private final Vector3f worldFlank = new Vector3f();

   // 变截面网格与翼膜网格复用顶点数组
   private final Vector3f[][] boneRings = new Vector3f[BONE_ST_Z.length][HEX_SIDES];
   private final Vector3f[][] clawRings = new Vector3f[CLAW_Y.length][4];
   private final Vector3f[][] bladeRings = new Vector3f[BLADE_Y.length][4];
   private final Vector3f[][] memGrid = new Vector3f[MEM_GRID + 1][MEM_GRID + 1];
   private final Vector3f[][] memNorm = new Vector3f[MEM_GRID + 1][MEM_GRID + 1];
   private final Vector3f[] flameOuter = new Vector3f[MEM_GRID + 1];
   private final Vector3f[] worldScallopMids = new Vector3f[FINGER_COUNT];

   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();
   private final Vector3f tmpC = new Vector3f();
   private final Vector3f tmpD = new Vector3f();
   private final Vector3f tmpU = new Vector3f();
   private final Vector3f tmpV = new Vector3f();
   private final Vector3f tmpW = new Vector3f();
   private final Vector3f tmpN = new Vector3f();

   private float solvedWeight = 1.0F;
   private float solvedSide = 1.0F;
   private float solvedGrandArch01 = 0.0F;
   private int activeMemGrid = MEM_GRID;

   public DraconicWingMesh() {
      for (int f = 0; f < FINGER_COUNT; f++) {
         this.localFingerVecs[f] = new Vector3f();
         this.localFingerTips[f] = new Vector3f();
         this.worldFingerTips[f] = new Vector3f();
         this.worldScallopMids[f] = new Vector3f();
      }
      for (int i = 0; i <= MEM_GRID; i++) {
         this.flameOuter[i] = new Vector3f();
      }
      for (int i = 0; i < BONE_ST_Z.length; i++) {
         for (int k = 0; k < HEX_SIDES; k++) {
            this.boneRings[i][k] = new Vector3f();
         }
      }
      for (int i = 0; i < CLAW_Y.length; i++) {
         for (int k = 0; k < 4; k++) {
            this.clawRings[i][k] = new Vector3f();
         }
      }
      for (int i = 0; i < BLADE_Y.length; i++) {
         for (int k = 0; k < 4; k++) {
            this.bladeRings[i][k] = new Vector3f();
         }
      }
      for (int r = 0; r <= MEM_GRID; r++) {
         for (int c = 0; c <= MEM_GRID; c++) {
            this.memGrid[r][c] = new Vector3f();
            this.memNorm[r][c] = new Vector3f();
         }
      }
   }

   /** 求解单侧龙翼在相机相对空间中的三段骨骼与 5 根指骨节点。 */
   public void solveSkeleton(WingSpec spec, Vec3 cameraPos) {
      float cl = Mth.clamp(spec.clearance01(), 0.35F, 1.0F);
      float w = Math.max(0.18F, spec.halfSpanMeters()) / BASE_HALF_SPAN;
      float anchorW = Math.min(w, 1.10F);
      this.solvedWeight = w;

      float rx = (float)(spec.rootWorldPos().x - cameraPos.x);
      float ry = (float)(spec.rootWorldPos().y - cameraPos.y);
      float rz = (float)(spec.rootWorldPos().z - cameraPos.z);

      // 构造右手正交基底（+Y 朝上，+Z 朝前即 -basisBack，+X = Y × Z），保持行列式为 +1
      this.axisZ.set(spec.basisBack()).negate();
      safeNormalize(this.axisZ, 0.0F, 0.0F, 1.0F);
      this.axisY.set(spec.basisUp());
      safeNormalize(this.axisY, 0.0F, 1.0F, 0.0F);
      this.axisX.set(this.axisY).cross(this.axisZ);
      safeNormalize(this.axisX, 1.0F, 0.0F, 0.0F);
      this.axisY.set(this.axisZ).cross(this.axisX);
      safeNormalize(this.axisY, 0.0F, 1.0F, 0.0F);

      float reqSide = spec.sideSign() >= 0.0F ? 1.0F : -1.0F;
      float s = this.axisX.dot(spec.basisRight()) >= 0.0F ? reqSide : -reqSide;
      this.solvedSide = s;

      this.anchorMat.set(
         this.axisX.x, this.axisX.y, this.axisX.z, 0.0F,
         this.axisY.x, this.axisY.y, this.axisY.z, 0.0F,
         this.axisZ.x, this.axisZ.y, this.axisZ.z, 0.0F,
         rx, ry, rz, 1.0F
      );

      // 根据悬停/疾跑/净空系数求解展幅、后掠与拍动幅度；大尺度巨翼（w>1.35）附加开阔 3D 穹顶拱势与展向扭转
      float grandArch01 = Mth.clamp((w - 1.35F) / 0.85F, 0.0F, 1.0F) * (cl * cl);
      this.solvedGrandArch01 = grandArch01;
      float hover = Mth.clamp(spec.hover01(), 0.0F, 1.0F);
      float sprint = Mth.clamp(spec.sprint01(), 0.0F, 1.0F);
      float spread = Mth.lerp(hover, 0.82F, 0.98F) * Mth.lerp(sprint, 1.0F, 0.72F) * (1.0F + 0.16F * grandArch01);
      float sweepBack = Mth.lerp(hover, 0.26F, 0.16F) + sprint * 0.60F;
      float droop = Mth.lerp(hover, -0.06F, 0.16F) - sprint * 0.16F + 0.14F * grandArch01;
      float amp = Mth.clamp(spec.flapAmplitude(), 0.0F, 1.5F);
      float flap = Mth.sin(spec.flapPhaseRad()) * amp * 0.36F;

      spread *= (0.36F + 0.64F * cl);
      sweepBack += (1.0F - cl) * 0.94F;
      droop -= (1.0F - cl) * 0.56F;
      flap *= (0.35F + 0.65F * cl);

      // 肩关节局部坐标系：大尺度巨翼向两侧大开大合外展并适度后仰倾，使正面与 60° 俯视均呈现宽阔苍穹帆面
      this.shoulderMat.set(this.anchorMat)
         .translate(s * 0.15F * anchorW, -0.02F * anchorW, -0.23F * anchorW)
         .rotateY(s * (-sweepBack + 0.08F * grandArch01))
         .rotateX(0.08F - 0.38F * grandArch01)
         .rotateZ(s * (droop + flap * 0.46F));

      // 上臂（肩 -> 低蓄肘节，构成 M 形龙翼折角）
      this.localElbow.set(
         s * 0.48F * spread * w,
         (0.24F * (0.65F + 0.35F * cl) + 0.12F * grandArch01 + flap * 0.18F) * w,
         (-0.26F - sweepBack * 0.18F) * w
      );

      // 前臂（肘 -> 高耸腕峰）
      this.localWristOff.set(
         s * 0.56F * spread * w,
         (0.50F * cl + 0.22F * grandArch01 - flap * 0.24F) * w,
         (-0.10F - sweepBack * 0.22F - 0.12F * grandArch01) * w
      );
      this.localWrist.set(this.localElbow).add(this.localWristOff);

      // 侧腹收尾锚点（收拢至肩下肋侧）
      this.localFlank.set(s * 0.10F * anchorW, -0.24F * Math.min(w, 1.50F), -0.14F * anchorW);

      // 5 根长短错落辐射指骨（展向相位滞后累计至 1.0 rad，大尺度翼施加宽展前抱扇面）
      for (int f = 0; f < FINGER_COUNT; f++) {
         float lagRad = 0.44F + f * 0.14F;
         float lagFlap = Mth.sin(spec.flapPhaseRad() - lagRad) * amp * 0.24F * cl;
         float vx = s * (FINGER_DX[f] + GRAND_DX_ADD[f] * grandArch01) * spread * w;
         float vy = (FINGER_DY[f] + GRAND_DY_ADD[f] * grandArch01 + lagFlap) * w * (0.76F + 0.24F * cl);
         float vz = (FINGER_DZ[f] + GRAND_DZ_ADD[f] * grandArch01 - sweepBack * 0.18F) * w;
         this.localFingerVecs[f].set(vx, vy, vz);
         this.localFingerTips[f].set(this.localWrist).add(vx, vy, vz);
      }

      // 缓存世界相对节点供光影回退通道与粒子/热浪模块复用
      this.shoulderMat.transformPosition(0.0F, 0.0F, 0.0F, this.worldShoulder);
      this.shoulderMat.transformPosition(this.localElbow, this.worldElbow);
      this.shoulderMat.transformPosition(this.localWrist, this.worldWrist);
      this.shoulderMat.transformPosition(this.localFlank, this.worldFlank);
      for (int f = 0; f < FINGER_COUNT; f++) {
         this.shoulderMat.transformPosition(this.localFingerTips[f], this.worldFingerTips[f]);
      }
      for (int f = 0; f < FINGER_COUNT - 1; f++) {
         this.tmpA.set(this.localFingerTips[f]).add(this.localFingerTips[f + 1]).mul(0.5F);
         this.tmpA.lerp(this.localWrist, 0.28F);
         this.shoulderMat.transformPosition(this.tmpA, this.worldScallopMids[f]);
      }
      this.tmpA.set(this.localFingerTips[FINGER_COUNT - 1]).add(this.localFlank).mul(0.5F);
      this.tmpA.lerp(this.localWrist, 0.24F);
      this.shoulderMat.transformPosition(this.tmpA, this.worldScallopMids[FINGER_COUNT - 1]);
   }

   public int fingerCount() {
      return FINGER_COUNT;
   }

   public Vector3f shoulderRel() {
      return this.worldShoulder;
   }

   public Vector3f elbowRel() {
      return this.worldElbow;
   }

   public Vector3f wristRel() {
      return this.worldWrist;
   }

   public Vector3f flankRel() {
      return this.worldFlank;
   }

   public Vector3f fingerTipRel(int index) {
      return this.worldFingerTips[Mth.clamp(index, 0, FINGER_COUNT - 1)];
   }

   public Vector3f scallopMidRel(int panelIndex) {
      return this.worldScallopMids[Mth.clamp(panelIndex, 0, FINGER_COUNT - 1)];
   }

   /** 输出单侧龙翼几何（默认高细分网格，供 D1 沙盒与近距三态共用）。 */
   public int emitWingMesh(BufferBuilder builder, WingSpec spec, Vec3 cameraPos) {
      return this.emitWingMesh(builder, spec, cameraPos, false);
   }

   /** 输出单侧龙翼几何（变截面六棱龙骨 + 肩/肘/腕弯爪 + 指尖骨刃 + 5 扇弯月曲面暗革翼膜，可选简化细分）。 */
   public int emitWingMesh(BufferBuilder builder, WingSpec spec, Vec3 cameraPos, boolean simplified) {
      if (spec.alpha() <= 0.004F) {
         return 0;
      }
      this.activeMemGrid = simplified ? 4 : MEM_GRID;
      this.solveSkeleton(spec, cameraPos);

      float w = this.solvedWeight;
      float s = this.solvedSide;
      float pulse01 = 0.5F + 0.5F * Mth.sin(spec.flapPhaseRad());
      int verts = 0;

      // 1. 翼肩重甲护棘
      setTrs(this.localMat, s * 0.05F * w, 0.08F * w, -0.04F * w, -0.55F, s * 0.45F, -s * 0.65F, 0.22F * w, 0.28F * w, 0.22F * w);
      this.workMat.set(this.shoulderMat).mul(this.localMat);
      verts += emitWingClawSpur(builder, this.workMat, spec, pulse01);

      // 2. 上臂六棱变截面黑曜龙骨（肩 -> 肘）
      float arm1Len = this.localElbow.length();
      setBasis(this.localMat, 0.0F, 0.0F, 0.0F, this.localElbow.x, this.localElbow.y, this.localElbow.z, 0.086F * w, 0.098F * w, arm1Len);
      this.workMat.set(this.shoulderMat).mul(this.localMat);
      verts += emitDragonBoneSeg(builder, this.workMat, spec, pulse01, false);

      // 3. 肘节护甲倒刺
      setTrs(this.localMat, this.localElbow.x, this.localElbow.y - 0.02F * w, this.localElbow.z - 0.02F * w,
         -0.95F, s * 0.25F, -s * 0.35F, 0.16F * w, 0.22F * w, 0.16F * w);
      this.workMat.set(this.shoulderMat).mul(this.localMat);
      verts += emitWingClawSpur(builder, this.workMat, spec, pulse01);

      // 4. 前臂六棱变截面黑曜龙骨（肘 -> 腕峰）
      float arm2Len = this.localWristOff.length();
      setBasis(this.localMat, this.localElbow.x, this.localElbow.y, this.localElbow.z,
         this.localWristOff.x, this.localWristOff.y, this.localWristOff.z, 0.072F * w, 0.082F * w, arm2Len);
      this.workMat.set(this.shoulderMat).mul(this.localMat);
      verts += emitDragonBoneSeg(builder, this.workMat, spec, pulse01, false);

      // 5. 翼腕高耸前探弯勾巨爪
      setTrs(this.localMat, this.localWrist.x, this.localWrist.y + 0.02F * w, this.localWrist.z + 0.02F * w,
         -0.18F, s * 0.35F, -s * 0.30F, 0.22F * w, 0.36F * w, 0.22F * w);
      this.workMat.set(this.shoulderMat).mul(this.localMat);
      verts += emitWingClawSpur(builder, this.workMat, spec, pulse01);

      // 6. 5 根末段收尖变截面指骨 + 嵌合指尖黑曜骨刃锋尖
      for (int f = 0; f < FINGER_COUNT; f++) {
         Vector3f fVec = this.localFingerVecs[f];
         Vector3f fTip = this.localFingerTips[f];
         float len = fVec.length();
         float thick = FINGER_THICK[f] * w;

         setBasis(this.localMat, this.localWrist.x, this.localWrist.y, this.localWrist.z,
            fVec.x, fVec.y, fVec.z, thick, thick, len);
         this.workMat.set(this.shoulderMat).mul(this.localMat);
         verts += emitDragonBoneSeg(builder, this.workMat, spec, pulse01, true);

         // 指尖骨刃自指骨 94% 处嵌套延出（局部 +Y 绕 X 轴转 90° 对齐指骨方向，截面按刃长比例缩放）
         float bladeLen = (0.30F - f * 0.025F) * w;
         float bladeCross = bladeLen * 0.68F;
         setBasis(this.localMat,
            fTip.x - fVec.x * 0.06F, fTip.y - fVec.y * 0.06F, fTip.z - fVec.z * 0.06F,
            fVec.x, fVec.y, fVec.z, bladeCross, bladeCross, bladeLen);
         this.localMat.rotateX((float)(Math.PI * 0.5));
         this.workMat.set(this.shoulderMat).mul(this.localMat);
         verts += emitTipBlade(builder, this.workMat, spec, pulse01);
      }

      // 7. 4 扇指间曲面弯月暗革翼膜 + 第 5 指至侧腹翼膜 + 前臂内侧连膜（大尺度巨翼增强 3D 弧拱）
      float camberBoost = 1.0F + 0.85F * this.solvedGrandArch01;
      for (int f = 0; f < FINGER_COUNT - 1; f++) {
         verts += emitWingMembranePanel(builder, this.localWrist, this.localFingerTips[f], this.localFingerTips[f + 1], 0.068F * w * camberBoost, 0.31F, spec, f, pulse01);
      }
      verts += emitWingMembranePanel(builder, this.localWrist, this.localFingerTips[FINGER_COUNT - 1], this.localFlank, 0.054F * w * camberBoost, 0.25F, spec, 4, pulse01);
      verts += emitWingMembranePanel(builder, this.localElbow, this.localWrist, this.localFlank, 0.040F * w * camberBoost, 0.14F, spec, 4, pulse01);
      return verts;
   }

   /** 输出单侧龙翼弯月后缘的半透明流动暗焰曳尾裙（{@link #PART_WING_FLAME}）。 */
   public int emitWingFlameMesh(BufferBuilder builder, WingSpec spec, Vec3 cameraPos) {
      return this.emitWingFlameMesh(builder, spec, cameraPos, false);
   }

   /**
    * 输出单侧龙翼弯月后缘的半透明流动暗焰曳尾裙（{@link #PART_WING_FLAME}），可选简化细分。
    * 须在 {@link #emitWingMesh} 写完 D24 深度后以 {@code depthMask(false)} 独立绘制，防止遮挡翼骨或后方几何。
    */
   public int emitWingFlameMesh(BufferBuilder builder, WingSpec spec, Vec3 cameraPos, boolean simplified) {
      if (spec.alpha() <= 0.004F) {
         return 0;
      }
      this.activeMemGrid = simplified ? 4 : MEM_GRID;
      this.solveSkeleton(spec, cameraPos);
      float w = this.solvedWeight;
      float pulse01 = 0.5F + 0.5F * Mth.sin(spec.flapPhaseRad());
      int verts = 0;
      float camberBoost = 1.0F + 0.85F * this.solvedGrandArch01;
      for (int f = 0; f < FINGER_COUNT - 1; f++) {
         verts += emitWingFlameSkirt(builder, this.localWrist, this.localFingerTips[f], this.localFingerTips[f + 1], 0.068F * w * camberBoost, 0.31F, spec, f, pulse01);
      }
      verts += emitWingFlameSkirt(builder, this.localWrist, this.localFingerTips[FINGER_COUNT - 1], this.localFlank, 0.054F * w * camberBoost, 0.25F, spec, 4, pulse01);
      return verts;
   }

   /** Iris/Oculus 光影双轨回退提交（跳过 ShadowPass）。 */
   public void emitVanillaFallback(MultiBufferSource buffers, PoseStack poseStack, WingSpec spec, Vec3 cameraPos) {
      if (spec.alpha() <= 0.004F || FxCompat.shadowPass()) {
         return;
      }
      this.activeMemGrid = MEM_GRID;
      this.solveSkeleton(spec, cameraPos);
      Matrix4f pose = poseStack.last().pose();
      Matrix3f normMat = poseStack.last().normal();

      VertexConsumer mainVc = buffers.getBuffer(RenderType.entityTranslucent(FALLBACK_TEX));
      int alphaByte = Mth.clamp(Math.round(spec.alpha() * 230.0F), 0, 255);
      float w = this.solvedWeight;
      for (int f = 0; f < FINGER_COUNT - 1; f++) {
         buildMembraneSurface(this.localWrist, this.localFingerTips[f], this.localFingerTips[f + 1], 0.062F * w, 0.30F);
         emitVanillaMembraneGrid(mainVc, pose, normMat, alphaByte);
      }
      buildMembraneSurface(this.localWrist, this.localFingerTips[FINGER_COUNT - 1], this.localFlank, 0.050F * w, 0.24F);
      emitVanillaMembraneGrid(mainVc, pose, normMat, alphaByte);
      buildMembraneSurface(this.localElbow, this.localWrist, this.localFlank, 0.038F * w, 0.14F);
      emitVanillaMembraneGrid(mainVc, pose, normMat, alphaByte);

      // 第二轨：翼骨外缘微光条带
      VertexConsumer glowVc = buffers.getBuffer(RenderType.eyes(FALLBACK_TEX));
      boolean hasGold = spec.formState01() >= 0.35F && spec.goldRatio01() > 0.25F;
      int gr = hasGold ? 230 : 176;
      int gg = hasGold ? 156 : 44;
      int gb = hasGold ? 40 : 244;
      int ga = Mth.clamp(Math.round(spec.alpha() * 180.0F), 0, 255);
      float rw = Math.max(0.018F, spec.halfSpanMeters() * 0.016F);
      emitVanillaBoneRibbon(glowVc, pose, normMat, this.worldShoulder, this.worldElbow, spec.basisBack(), rw * 1.4F, gr, gg, gb, ga);
      emitVanillaBoneRibbon(glowVc, pose, normMat, this.worldElbow, this.worldWrist, spec.basisBack(), rw * 1.2F, gr, gg, gb, ga);
      for (int f = 0; f < FINGER_COUNT; f++) {
         emitVanillaBoneRibbon(glowVc, pose, normMat, this.worldWrist, this.worldFingerTips[f], spec.basisBack(), rw * (0.95F - f * 0.11F), gr, gg, gb, ga);
      }
   }

   private void emitVanillaMembraneGrid(VertexConsumer vc, Matrix4f pose, Matrix3f normMat, int alphaByte) {
      for (int r = 0; r < MEM_GRID; r++) {
         for (int c = 0; c < MEM_GRID; c++) {
            emitVanillaQuad(
               vc, pose, normMat,
               this.memGrid[r][c], this.memNorm[r][c],
               this.memGrid[r + 1][c], this.memNorm[r + 1][c],
               this.memGrid[r + 1][c + 1], this.memNorm[r + 1][c + 1],
               this.memGrid[r][c + 1], this.memNorm[r][c + 1],
               18, 12, 34, alphaByte
            );
         }
      }
   }

   /** 输出 5 断面六棱变截面黑曜龙骨（臂骨两端关节膨大、指骨向末梢平滑收尖，仅底棱槽带微弱脉络标记）。 */
   private int emitDragonBoneSeg(BufferBuilder builder, Matrix4f m, WingSpec spec, float pulse01, boolean taperTip) {
      float[] sxArr = taperTip ? FINGER_ST_SX : BONE_ST_SX;
      float[] syArr = taperTip ? FINGER_ST_SY : BONE_ST_SY;
      for (int i = 0; i < BONE_ST_Z.length; i++) {
         float rx = 0.52F * sxArr[i];
         float ry = 0.52F * syArr[i];
         float z = BONE_ST_Z[i];
         m.transformPosition(0.0F, ry * 1.28F, z, this.boneRings[i][0]);
         m.transformPosition(rx, ry * 0.36F, z, this.boneRings[i][1]);
         m.transformPosition(rx * 0.78F, -ry * 0.72F, z, this.boneRings[i][2]);
         m.transformPosition(0.0F, -ry * 1.04F, z, this.boneRings[i][3]);
         m.transformPosition(-rx * 0.78F, -ry * 0.72F, z, this.boneRings[i][4]);
         m.transformPosition(-rx, ry * 0.36F, z, this.boneRings[i][5]);
      }

      int verts = 0;
      for (int i = 0; i < BONE_ST_Z.length - 1; i++) {
         float v0 = BONE_ST_Z[i];
         float v1 = BONE_ST_Z[i + 1];
         for (int k = 0; k < HEX_SIDES; k++) {
            int kn = (k + 1) % HEX_SIDES;
            float aux = (k == 3 && (i == 1 || i == 2)) ? 0.74F : 0.0F;
            float u0 = (float)k / (float)HEX_SIDES;
            float u1 = (float)(k + 1) / (float)HEX_SIDES;
            verts += emitFlatQuad(
               builder,
               this.boneRings[i][k], this.boneRings[i][kn], this.boneRings[i + 1][kn], this.boneRings[i + 1][k],
               u0, v0, u1, v0, u1, v1, u0, v1,
               spec, PART_BONE_HEX, pulse01, aux
            );
         }
      }

      // 两端关节封口
      m.transformPosition(0.0F, 0.0F, 0.0F, this.tmpA);
      m.transformPosition(0.0F, 0.0F, 1.0F, this.tmpB);
      int last = BONE_ST_Z.length - 1;
      for (int k = 0; k < HEX_SIDES; k++) {
         int kn = (k + 1) % HEX_SIDES;
         verts += emitFlatTri(builder, this.tmpA, this.boneRings[0][kn], this.boneRings[0][k],
            0.5F, 0.0F, 1.0F, 0.0F, 0.0F, 0.0F, spec, PART_BONE_HEX, pulse01, 0.0F);
         verts += emitFlatTri(builder, this.tmpB, this.boneRings[last][k], this.boneRings[last][kn],
            0.5F, 1.0F, 0.0F, 1.0F, 1.0F, 1.0F, spec, PART_BONE_HEX, pulse01, 0.0F);
      }

      // 中段背脊斜掠黑曜骨棘
      m.transformPosition(0.0F, 0.52F, 0.28F, this.tmpA);
      m.transformPosition(0.16F, 0.44F, 0.58F, this.tmpB);
      m.transformPosition(-0.16F, 0.44F, 0.58F, this.tmpC);
      m.transformPosition(0.0F, 1.15F, 0.14F, this.tmpD);
      verts += emitFlatTri(builder, this.tmpA, this.tmpB, this.tmpD, 0.0F, 0.0F, 1.0F, 0.0F, 0.5F, 1.0F, spec, PART_BONE_HEX, pulse01, 0.0F);
      verts += emitFlatTri(builder, this.tmpA, this.tmpD, this.tmpC, 0.0F, 0.0F, 0.5F, 1.0F, 1.0F, 0.0F, spec, PART_BONE_HEX, pulse01, 0.0F);
      verts += emitFlatTri(builder, this.tmpB, this.tmpC, this.tmpD, 0.0F, 0.0F, 1.0F, 0.0F, 0.5F, 1.0F, spec, PART_BONE_HEX, pulse01, 0.76F);
      return verts;
   }

   /** 输出精锻弯勾黑曜重甲龙爪（4 段弧形主钩 + 反向腕背副刺）。 */
   private int emitWingClawSpur(BufferBuilder builder, Matrix4f m, WingSpec spec, float pulse01) {
      for (int i = 0; i < CLAW_Y.length; i++) {
         float y = CLAW_Y[i];
         float z = CLAW_Z[i];
         float w = CLAW_W[i];
         float d = CLAW_D[i];
         m.transformPosition(w, y, z, this.clawRings[i][0]);
         m.transformPosition(0.0F, y, z + d, this.clawRings[i][1]);
         m.transformPosition(-w, y, z, this.clawRings[i][2]);
         m.transformPosition(0.0F, y, z - d * 0.85F, this.clawRings[i][3]);
      }

      int verts = 0;
      for (int i = 0; i < CLAW_Y.length - 1; i++) {
         float u0 = (float)i / (float)(CLAW_Y.length - 1);
         float u1 = (float)(i + 1) / (float)(CLAW_Y.length - 1);
         for (int k = 0; k < 4; k++) {
            int kn = (k + 1) % 4;
            float aux = (k == 0 && i >= 2) ? 0.78F : 0.0F;
            verts += emitFlatQuad(
               builder,
               this.clawRings[i][k], this.clawRings[i][kn], this.clawRings[i + 1][kn], this.clawRings[i + 1][k],
               u0, k * 0.25F, u0, (k + 1) * 0.25F, u1, (k + 1) * 0.25F, u1, k * 0.25F,
               spec, PART_CLAW_SPUR, pulse01, aux
            );
         }
      }

      // 反向斜掠腕背副刺
      m.transformPosition(0.14F, 0.14F, -0.08F, this.tmpA);
      m.transformPosition(-0.14F, 0.14F, -0.08F, this.tmpB);
      m.transformPosition(0.0F, 0.56F, -0.44F, this.tmpC);
      m.transformPosition(0.0F, 0.34F, 0.08F, this.tmpD);
      verts += emitFlatTri(builder, this.tmpA, this.tmpB, this.tmpC, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.5F, spec, PART_CLAW_SPUR, pulse01, 0.0F);
      verts += emitFlatTri(builder, this.tmpA, this.tmpC, this.tmpD, 0.0F, 0.0F, 1.0F, 0.5F, 0.35F, 1.0F, spec, PART_CLAW_SPUR, pulse01, 0.0F);
      verts += emitFlatTri(builder, this.tmpB, this.tmpD, this.tmpC, 0.0F, 0.0F, 0.35F, 1.0F, 1.0F, 0.5F, spec, PART_CLAW_SPUR, pulse01, 0.0F);
      return verts;
   }

   /** 输出指尖黑曜逆鳞骨刃（5 段反曲收锋 + 根部双侧卡爪）。 */
   private int emitTipBlade(BufferBuilder builder, Matrix4f m, WingSpec spec, float pulse01) {
      for (int i = 0; i < BLADE_Y.length; i++) {
         float y = BLADE_Y[i];
         float z = BLADE_Z[i];
         m.transformPosition(BLADE_WR[i], y, z, this.bladeRings[i][0]);
         m.transformPosition(0.01F, y, z + BLADE_T[i], this.bladeRings[i][1]);
         m.transformPosition(-BLADE_WL[i], y, z - 0.006F, this.bladeRings[i][2]);
         m.transformPosition(0.01F, y, z - BLADE_T[i] * 0.85F, this.bladeRings[i][3]);
      }

      int verts = 0;
      for (int i = 0; i < BLADE_Y.length - 1; i++) {
         float u0 = BLADE_Y[i];
         float u1 = BLADE_Y[i + 1];
         for (int k = 0; k < 4; k++) {
            int kn = (k + 1) % 4;
            float aux = (k == 0 && i >= 1) ? 0.72F : 0.0F;
            verts += emitFlatQuad(
               builder,
               this.bladeRings[i][k], this.bladeRings[i][kn], this.bladeRings[i + 1][kn], this.bladeRings[i + 1][k],
               u0, k * 0.25F, u0, (k + 1) * 0.25F, u1, (k + 1) * 0.25F, u1, k * 0.25F,
               spec, PART_TIP_BLADE, pulse01, aux
            );
         }
      }
      verts += emitFlatQuad(
         builder,
         this.bladeRings[0][3], this.bladeRings[0][2], this.bladeRings[0][1], this.bladeRings[0][0],
         0.0F, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F, 0.0F,
         spec, PART_TIP_BLADE, pulse01, 0.0F
      );
      return verts;
   }

   /** 构建单扇曲面弯月暗革翼膜顶点与平滑法线（右手系对称凸拱，单一深弯月后缘弧凹）。 */
   private void buildMembraneSurface(Vector3f pRoot, Vector3f pA, Vector3f pB, float camberAmp, float scallopDepth) {
      this.tmpU.set(pA).sub(pRoot);
      this.tmpV.set(pB).sub(pRoot);
      // 根据左右侧交换基底柱向量，使凸拱法线在左右两翼对称朝向后上方外侧
      Vector3f c1;
      Vector3f c2;
      if (this.solvedSide < 0.0F) {
         c1 = this.tmpU;
         c2 = this.tmpV;
      } else {
         c1 = this.tmpV;
         c2 = this.tmpU;
      }
      this.tmpW.set(c1).cross(c2);
      safeNormalize(this.tmpW, 0.0F, 0.0F, -1.0F);
      this.tmpW.mul(camberAmp);

      int grid = this.activeMemGrid;
      for (int i = 0; i <= grid; i++) {
         float sParam = (float)i / (float)grid;
         float sinS = Mth.sin(sParam * (float)Math.PI);
         float scallop = 1.0F - scallopDepth * sinS - (scallopDepth * 0.14F) * Mth.sin(sParam * (float)Math.PI * 3.0F);
         for (int j = 0; j <= grid; j++) {
            float tParam = (float)j / (float)grid;
            float rScale = 1.0F + (scallop - 1.0F) * (tParam * tParam);
            float uW = (1.0F - sParam) * tParam * rScale;
            float vW = sParam * tParam * rScale;
            float camber = sinS * Mth.sin(tParam * (float)Math.PI) * 0.92F;

            float lx = pRoot.x + c1.x * vW + c2.x * uW + this.tmpW.x * camber;
            float ly = pRoot.y + c1.y * vW + c2.y * uW + this.tmpW.y * camber;
            float lz = pRoot.z + c1.z * vW + c2.z * uW + this.tmpW.z * camber;
            this.shoulderMat.transformPosition(lx, ly, lz, this.memGrid[i][j]);
         }
      }

      for (int i = 0; i <= grid; i++) {
         int i0 = Math.max(0, i - 1);
         int i1 = Math.min(grid, i + 1);
         for (int j = 0; j <= grid; j++) {
            int j0 = Math.max(0, j - 1);
            int j1 = Math.min(grid, j + 1);
            this.tmpA.set(this.memGrid[i1][j]).sub(this.memGrid[i0][j]);
            this.tmpB.set(this.memGrid[i][j1]).sub(this.memGrid[i][j0]);
            this.memNorm[i][j].set(this.tmpA).cross(this.tmpB);
            safeNormalize(this.memNorm[i][j], this.axisZ.x, this.axisZ.y, this.axisZ.z);
         }
      }
   }

   private int emitWingMembranePanel(
      BufferBuilder builder, Vector3f pRoot, Vector3f pA, Vector3f pB, float camberAmp, float scallopDepth,
      WingSpec spec, int panelIdx, float pulse01
   ) {
      buildMembraneSurface(pRoot, pA, pB, camberAmp, scallopDepth);
      int grid = this.activeMemGrid;
      float sssWeight = 0.55F + 0.45F * ((panelIdx + 1.0F) / 5.0F);
      int verts = 0;
      for (int i = 0; i < grid; i++) {
         float s0 = (float)i / (float)grid;
         float s1 = (float)(i + 1) / (float)grid;
         for (int j = 0; j < grid; j++) {
            float t0 = (float)j / (float)grid;
            float t1 = (float)(j + 1) / (float)grid;
            emitTri(
               builder,
               this.memGrid[i][j], this.memNorm[i][j], s0, t0,
               this.memGrid[i + 1][j], this.memNorm[i + 1][j], s1, t0,
               this.memGrid[i + 1][j + 1], this.memNorm[i + 1][j + 1], s1, t1,
               spec, PART_MEMBRANE, pulse01, sssWeight
            );
            emitTri(
               builder,
               this.memGrid[i][j], this.memNorm[i][j], s0, t0,
               this.memGrid[i + 1][j + 1], this.memNorm[i + 1][j + 1], s1, t1,
               this.memGrid[i][j + 1], this.memNorm[i][j + 1], s0, t1,
               spec, PART_MEMBRANE, pulse01, sssWeight
            );
            verts += 6;
         }
      }
      return verts;
   }

   private int emitWingFlameSkirt(
      BufferBuilder builder, Vector3f pRoot, Vector3f pA, Vector3f pB, float camberAmp, float scallopDepth,
      WingSpec spec, int panelIdx, float pulse01
   ) {
      buildMembraneSurface(pRoot, pA, pB, camberAmp, scallopDepth);
      int grid = this.activeMemGrid;
      float sssWeight = 0.55F + 0.45F * ((panelIdx + 1.0F) / 5.0F);
      float panelReach = 0.46F + 0.14F * (1.0F - panelIdx / 5.0F);
      float skirtLen = panelReach * this.solvedWeight;
      float wavePhase = spec.flapPhaseRad() * 1.4F + panelIdx * 1.35F;
      for (int i = 0; i <= grid; i++) {
         float sParam = (float)i / (float)grid;
         float env = 0.38F + 0.62F * Mth.sin(sParam * (float)Math.PI);
         float wave = Mth.sin(sParam * 6.283185F + wavePhase) * 0.10F * this.solvedWeight;
         this.tmpA.set(this.memGrid[i][grid]).sub(this.memGrid[i][grid - 1]);
         safeNormalize(this.tmpA, 0.0F, -1.0F, 0.0F);
         this.flameOuter[i].set(this.memGrid[i][grid])
            .fma(skirtLen * env, this.tmpA)
            .fma(-skirtLen * 0.28F * env + wave, this.axisZ);
      }
      int verts = 0;
      for (int i = 0; i < grid; i++) {
         float s0 = (float)i / (float)grid;
         float s1 = (float)(i + 1) / (float)grid;
         emitTri(
            builder,
            this.memGrid[i][grid], this.memNorm[i][grid], s0, 0.0F,
            this.memGrid[i + 1][grid], this.memNorm[i + 1][grid], s1, 0.0F,
            this.flameOuter[i + 1], this.memNorm[i + 1][grid], s1, 1.0F,
            spec, PART_WING_FLAME, pulse01, sssWeight
         );
         emitTri(
            builder,
            this.memGrid[i][grid], this.memNorm[i][grid], s0, 0.0F,
            this.flameOuter[i + 1], this.memNorm[i + 1][grid], s1, 1.0F,
            this.flameOuter[i], this.memNorm[i][grid], s0, 1.0F,
            spec, PART_WING_FLAME, pulse01, sssWeight
         );
         verts += 6;
      }
      return verts;
   }

   private static void setTrs(
      Matrix4f dst, float px, float py, float pz,
      float rx, float ry, float rz, float sx, float sy, float sz
   ) {
      dst.identity().translate(px, py, pz).rotateY(ry).rotateX(rx).rotateZ(rz).scale(sx, sy, sz);
   }

   private void setBasis(
      Matrix4f dst, float px, float py, float pz,
      float fx, float fy, float fz, float sx, float sy, float sz
   ) {
      this.tmpW.set(fx, fy, fz);
      safeNormalize(this.tmpW, 0.0F, 0.0F, 1.0F);
      if (Math.abs(this.tmpW.y) < 0.94F) {
         this.tmpV.set(0.0F, 1.0F, 0.0F);
      } else {
         this.tmpV.set(0.0F, 0.0F, 1.0F);
      }
      this.tmpU.set(this.tmpV).cross(this.tmpW);
      safeNormalize(this.tmpU, 1.0F, 0.0F, 0.0F);
      this.tmpV.set(this.tmpW).cross(this.tmpU);
      safeNormalize(this.tmpV, 0.0F, 1.0F, 0.0F);

      dst.set(
         this.tmpU.x * sx, this.tmpU.y * sx, this.tmpU.z * sx, 0.0F,
         this.tmpV.x * sy, this.tmpV.y * sy, this.tmpV.z * sy, 0.0F,
         this.tmpW.x * sz, this.tmpW.y * sz, this.tmpW.z * sz, 0.0F,
         px, py, pz, 1.0F
      );
   }

   private int emitFlatQuad(
      BufferBuilder b,
      Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
      float u0, float v0, float u1, float v1, float u2, float v2, float u3, float v3,
      WingSpec spec, int partType, float pulse01, float aux01
   ) {
      computeTriNormal(p0, p1, p2, this.tmpN);
      emitTri(b, p0, this.tmpN, u0, v0, p1, this.tmpN, u1, v1, p2, this.tmpN, u2, v2, spec, partType, pulse01, aux01);
      emitTri(b, p0, this.tmpN, u0, v0, p2, this.tmpN, u2, v2, p3, this.tmpN, u3, v3, spec, partType, pulse01, aux01);
      return 6;
   }

   private int emitFlatTri(
      BufferBuilder b,
      Vector3f p0, Vector3f p1, Vector3f p2,
      float u0, float v0, float u1, float v1, float u2, float v2,
      WingSpec spec, int partType, float pulse01, float aux01
   ) {
      computeTriNormal(p0, p1, p2, this.tmpN);
      emitTri(b, p0, this.tmpN, u0, v0, p1, this.tmpN, u1, v1, p2, this.tmpN, u2, v2, spec, partType, pulse01, aux01);
      return 3;
   }

   private static void emitTri(
      BufferBuilder b,
      Vector3f p0, Vector3f n0, float u0, float v0,
      Vector3f p1, Vector3f n1, float u1, float v1,
      Vector3f p2, Vector3f n2, float u2, float v2,
      WingSpec spec, int partType, float pulse01, float aux01
   ) {
      int r = Mth.clamp(Math.round(spec.energy01() * 255.0F), 0, 255);
      int g = Mth.clamp(Math.round(spec.formState01() * 255.0F), 0, 255);
      int bl = Mth.clamp(Math.round(spec.goldRatio01() * 255.0F), 0, 255);
      int a = Mth.clamp(Math.round(spec.alpha() * 255.0F), 0, 255);
      int seed = Mth.clamp(spec.seedByte(), 0, 255);
      int pByte = Mth.clamp(Math.round(pulse01 * 255.0F), 0, 255);
      int auxByte = Mth.clamp(Math.round(aux01 * 255.0F), 0, 255);

      b.vertex(p0.x, p0.y, p0.z).color(r, g, bl, a).uv(u0, v0).overlayCoords(partType, seed).uv2(pByte, auxByte).normal(n0.x, n0.y, n0.z).endVertex();
      b.vertex(p1.x, p1.y, p1.z).color(r, g, bl, a).uv(u1, v1).overlayCoords(partType, seed).uv2(pByte, auxByte).normal(n1.x, n1.y, n1.z).endVertex();
      b.vertex(p2.x, p2.y, p2.z).color(r, g, bl, a).uv(u2, v2).overlayCoords(partType, seed).uv2(pByte, auxByte).normal(n2.x, n2.y, n2.z).endVertex();
   }

   private static void emitVanillaQuad(
      VertexConsumer vc, Matrix4f pose, Matrix3f normMat,
      Vector3f p0, Vector3f n0, Vector3f p1, Vector3f n1, Vector3f p2, Vector3f n2, Vector3f p3, Vector3f n3,
      int r, int g, int b, int a
   ) {
      vc.vertex(pose, p0.x, p0.y, p0.z).color(r, g, b, a).uv(0.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normMat, n0.x, n0.y, n0.z).endVertex();
      vc.vertex(pose, p1.x, p1.y, p1.z).color(r, g, b, a).uv(1.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normMat, n1.x, n1.y, n1.z).endVertex();
      vc.vertex(pose, p2.x, p2.y, p2.z).color(r, g, b, a).uv(1.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normMat, n2.x, n2.y, n2.z).endVertex();
      vc.vertex(pose, p3.x, p3.y, p3.z).color(r, g, b, a).uv(0.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normMat, n3.x, n3.y, n3.z).endVertex();
   }

   private static void emitVanillaBoneRibbon(
      VertexConsumer vc, Matrix4f pose, Matrix3f normMat,
      Vector3f a, Vector3f b, Vector3f sideDir, float halfW,
      int r, int g, int bl, int al
   ) {
      float ox = sideDir.x * halfW, oy = sideDir.y * halfW, oz = sideDir.z * halfW;
      vc.vertex(pose, a.x - ox, a.y - oy, a.z - oz).color(r, g, bl, al).uv(0.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normMat, sideDir.x, sideDir.y, sideDir.z).endVertex();
      vc.vertex(pose, a.x + ox, a.y + oy, a.z + oz).color(r, g, bl, al).uv(1.0F, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normMat, sideDir.x, sideDir.y, sideDir.z).endVertex();
      vc.vertex(pose, b.x + ox, b.y + oy, b.z + oz).color(r, g, bl, al).uv(1.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normMat, sideDir.x, sideDir.y, sideDir.z).endVertex();
      vc.vertex(pose, b.x - ox, b.y - oy, b.z - oz).color(r, g, bl, al).uv(0.0F, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normMat, sideDir.x, sideDir.y, sideDir.z).endVertex();
   }

   private static void computeTriNormal(Vector3f a, Vector3f b, Vector3f c, Vector3f out) {
      float abx = b.x - a.x, aby = b.y - a.y, abz = b.z - a.z;
      float acx = c.x - a.x, acy = c.y - a.y, acz = c.z - a.z;
      out.set(aby * acz - abz * acy, abz * acx - abx * acz, abx * acy - aby * acx);
      safeNormalize(out, 0.0F, 1.0F, 0.0F);
   }

   private static void safeNormalize(Vector3f v, float fx, float fy, float fz) {
      float lenSq = v.lengthSquared();
      if (lenSq > 1.0E-10F) {
         v.mul(1.0F / Mth.sqrt(lenSq));
      } else {
         v.set(fx, fy, fz);
      }
   }
}
