package QWQ.QingYi.annihilationblade.stellaris.fx;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisShadowProxy;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * 精密双轨三轴浑天仪 × 立体多翎极星神翼 × 物理双面蓝宝石星晶 三通道动态 VBO 构网器（Step 3.5）。
 * <p>
 * 按硬件 24-bit 深度自遮挡与物理光学材质将全屏可见玩家合批拆分至三份紧凑动态 VBO：
 * <ol>
 *   <li><b>{@code solidVbo}（不透明立体金属骨架，写 D24 深度 + 背面剔除）</b>：
 *       64×8 外赤道宽环 + 逆旋赤经细轨 + 8 组连桥桁架 + 4 象限凸起锚座 + 56×8 黄道星文环 + 48×6 子午环
 *       + 中心双正交高速陀螺细环 + 肩胛星枢机械底座与 6 条翼根连臂 + 6 组立体有厚度金属翼框/主翼梁/斜撑肋 + 6 道翼尖自旋微环；</li>
 *   <li><b>{@code glassVbo}（偏振星窗与 18 枚错层悬浮副星羽，读 D24 深度、双面可见）</b>：
 *       6 片 12×4 高精细分弧面观测星窗 + 18 枚带级联鞭梢柔韧摆动的切面剑翎副星羽；</li>
 *   <li><b>{@code crystalVbo}（22 枚凸包蓝宝石棱镜星晶，支持物理双面分离：先 {@code GL_FRONT} 内壁 TIR → 再 {@code GL_BACK} 外壁折射与棱线）</b>：
 *       中心深空透镜核 + 内环 3 颗轨道星珠 + 6 枚翼尖 12 面蓝宝石主星晶 + 12 颗公转伴生碎钻星晶。</li>
 * </ol>
 * 所有实体与凸包三角形均执行<b>自动外法线 CCW 绕序校准</b>，确保左右镜像翅膀与任意旋转环面在硬件面剔除下 100% 零翻面！
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisPresenceMeshBuilder {
   private static final int OUTER_RING_SEGS = 64;
   private static final int OUTER_RING_SIDES = 8;
   private static final int MID_RING_SEGS = 56;
   private static final int MID_RING_SIDES = 8;
   private static final int INNER_RING_SEGS = 48;
   private static final int INNER_RING_SIDES = 6;

   private static final int WING_SPAN_SEGS = 12;
   private static final int WING_CHORD_SEGS = 4;
   private static final int SUB_FEATHERS_PER_WING = 3;

   // 3 对主翼基础几何参数（上主翼 / 中观测翼 / 下稳定翼）
   private static final float[] TIER_SPAN = new float[]{2.06F, 1.58F, 1.12F};
   private static final float[] TIER_CHORD = new float[]{0.48F, 0.37F, 0.28F};
   private static final float[] TIER_ROOT_Y = new float[]{1.48F, 1.25F, 1.01F};
   private static final float[] TIER_ROOT_OUT = new float[]{0.23F, 0.21F, 0.18F};
   private static final float[] TIER_BASE_ELEV = new float[]{0.54F, 0.08F, -0.40F};
   private static final float[] TIER_BASE_SWEEP = new float[]{0.26F, 0.40F, 0.54F};
   private static final float[] WING_SEEDS = new float[]{0.11F, 0.27F, 0.43F, 0.59F, 0.74F, 0.89F};

   private final BufferBuilder solidBuilder = new BufferBuilder(1 << 20);
   private final BufferBuilder glassBuilder = new BufferBuilder(1 << 19);
   private final BufferBuilder crystalBuilder = new BufferBuilder(1 << 18);

   @Nullable private VertexBuffer solidVbo;
   @Nullable private VertexBuffer glassVbo;
   @Nullable private VertexBuffer crystalVbo;
   private boolean building;
   private int solidVerts;
   private int glassVerts;
   private int crystalVerts;

   // 复用零 GC 临时向量
   private final Matrix3f ringRot = new Matrix3f();
   private final Matrix3f subRot = new Matrix3f();
   private final Vector3f tmpA = new Vector3f();
   private final Vector3f tmpB = new Vector3f();
   private final Vector3f tmpC = new Vector3f();
   private final Vector3f tmpD = new Vector3f();
   private final Vector3f tmpN = new Vector3f();
   private final Vector3f tmpP0 = new Vector3f();
   private final Vector3f tmpP1 = new Vector3f();
   private final Vector3f tmpP2 = new Vector3f();
   private final Vector3f tmpT = new Vector3f();
   private final Vector3f tmpU = new Vector3f();
   private final Vector3f tmpV = new Vector3f();

   // 单片观测翼网格顶点暂存（13 × 5 = 65 点，复用零 GC）
   private final float[] gridWx = new float[(WING_SPAN_SEGS + 1) * (WING_CHORD_SEGS + 1)];
   private final float[] gridWy = new float[(WING_SPAN_SEGS + 1) * (WING_CHORD_SEGS + 1)];
   private final float[] gridWz = new float[(WING_SPAN_SEGS + 1) * (WING_CHORD_SEGS + 1)];
   private final float[] gridNx = new float[(WING_SPAN_SEGS + 1) * (WING_CHORD_SEGS + 1)];
   private final float[] gridNy = new float[(WING_SPAN_SEGS + 1) * (WING_CHORD_SEGS + 1)];
   private final float[] gridNz = new float[(WING_SPAN_SEGS + 1) * (WING_CHORD_SEGS + 1)];
   private final float[] gridLx = new float[(WING_SPAN_SEGS + 1) * (WING_CHORD_SEGS + 1)];
   private final float[] gridLy = new float[(WING_SPAN_SEGS + 1) * (WING_CHORD_SEGS + 1)];
   private final float[] gridLz = new float[(WING_SPAN_SEGS + 1) * (WING_CHORD_SEGS + 1)];

   public void beginFrame() {
      if (this.building) {
         discardQuiet(this.solidBuilder);
         discardQuiet(this.glassBuilder);
         discardQuiet(this.crystalBuilder);
         this.building = false;
      }
      this.solidBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.glassBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.crystalBuilder.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
      this.building = true;
      this.solidVerts = 0;
      this.glassVerts = 0;
      this.crystalVerts = 0;
   }

   public void appendPresence(
      FxFrame frame,
      Vec3 anchorFeetWorld,
      float bodyYawDeg,
      StellarisPresencePhysics phys,
      float alphaScale,
      @Nullable StellarisShadowProxy.PlayerSlot shadowSlot,
      @Nullable Vec3[] outWingTipsWorld
   ) {
      if (!this.building) {
         return;
      }
      float deploy = Mth.clamp(phys.deploySpring.value, 0.0F, 1.0F);
      float alpha = Mth.clamp(phys.effectiveAlpha() * alphaScale, 0.0F, 1.0F);
      if (alpha <= 0.004F || deploy <= 0.01F) {
         return;
      }

      float combat = Mth.clamp(phys.combatSpring.value, 0.0F, 1.0F);
      int combatPacked = packUnit16(combat);

      // 躯干局部正交基：left (+X), up (+Y), back (+Z 朝向背后)
      float yawRad = bodyYawDeg * Mth.DEG_TO_RAD;
      float fwdX = -Mth.sin(yawRad);
      float fwdZ = Mth.cos(yawRad);
      float backX = -fwdX;
      float backZ = -fwdZ;
      float leftX = Mth.cos(yawRad);
      float leftZ = Mth.sin(yawRad);

      double baseRelX = anchorFeetWorld.x - frame.camera.x;
      double baseRelY = anchorFeetWorld.y - frame.camera.y;
      double baseRelZ = anchorFeetWorld.z - frame.camera.z;

      float armCenterUp = 1.33F + Mth.sin(phys.simTime() * 1.7F) * 0.032F;
      float armCenterBack = 0.44F + (1.0F - deploy) * 0.14F;

      // 1. 精密双轨三轴星穹浑天仪 + 中心双正交陀螺星核 + 肩胛星枢机械底座
      this.buildPrecisionArmillary(
         baseRelX, baseRelY, baseRelZ,
         leftX, leftZ, backX, backZ,
         armCenterUp, armCenterBack,
         deploy, alpha, combat, combatPacked, phys, shadowSlot
      );

      // 2. 六组立体多翎极星观测翼（真 3D 厚度金属外框 + 12×4 星窗 + 18 枚悬浮切面副星羽 + 6 组翼尖蓝宝石星晶总成）
      for (int tier = 0; tier < 3; tier++) {
         float spread = Mth.clamp(phys.tierSpread[tier].value, 0.12F, 1.25F);
         float sweep = Mth.clamp(phys.tierSweep[tier].value, 0.05F, 1.0F);
         float lift = Mth.clamp(phys.tierLift[tier].value, -0.55F, 0.65F);
         float whip = Mth.clamp(phys.tierWhip[tier].value, -0.65F, 0.65F);

         for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
            float sideSign = (sideIdx == 0) ? 1.0F : -1.0F;
            int wingIdx = tier * 2 + sideIdx;

            this.buildWingAssembly(
               anchorFeetWorld,
               baseRelX, baseRelY, baseRelZ,
               leftX, leftZ, backX, backZ,
               armCenterUp, armCenterBack,
               tier, wingIdx, sideSign,
               deploy, alpha, combat, combatPacked,
               spread, sweep, lift, whip,
               phys.simTime(), shadowSlot, outWingTipsWorld
            );
         }
      }
   }

   // ═════════════════════════════════════════════════════════════════════════════════════════════
   // 1. 精密双轨三轴星穹浑天仪 + 8 组连桥桁架 + 4 象限锚座 + 中心双正交陀螺星核 + 肩胛星枢底座
   // ═════════════════════════════════════════════════════════════════════════════════════════════
   private void buildPrecisionArmillary(
      double baseRelX, double baseRelY, double baseRelZ,
      float leftX, float leftZ, float backX, float backZ,
      float centerUp, float centerBack,
      float deploy, float alpha, float combat, int combatPacked,
      StellarisPresencePhysics phys,
      @Nullable StellarisShadowProxy.PlayerSlot shadowSlot
   ) {
      float expand = 1.0F + combat * 0.09F;
      float[] radii = new float[]{0.69F * deploy * expand, 0.505F * deploy * expand, 0.355F * deploy * expand};
      float[] tubeHalfW = new float[]{0.036F * deploy, 0.031F * deploy, 0.022F * deploy};
      float[] tubeThick = new float[]{0.015F * deploy, 0.013F * deploy, 0.010F * deploy};
      int[] segCounts = new int[]{OUTER_RING_SEGS, MID_RING_SEGS, INNER_RING_SEGS};
      int[] sideCounts = new int[]{OUTER_RING_SIDES, MID_RING_SIDES, INNER_RING_SIDES};
      float[] tiltX = new float[]{0.22F + phys.precessPitch.value, -0.54F + phys.precessPitch.value * 1.25F, 0.88F - phys.precessPitch.value};
      float[] tiltY = new float[]{0.14F + phys.precessRoll.value, 0.68F + phys.precessRoll.value * 1.15F, -0.62F + phys.precessRoll.value};
      float[] metalTint = new float[]{0.18F, 0.56F, 0.88F};

      for (int r = 0; r < 3; r++) {
         float radius = radii[r];
         if (radius < 0.02F) {
            continue;
         }
         float hw = tubeHalfW[r];
         float th = tubeThick[r];
         float spin = phys.ringAngle[r];

         this.ringRot.identity().rotateX(tiltX[r]).rotateY(tiltY[r]).rotateZ(spin);
         int uv1x = 0 | (r << 4);
         int uv1y = packUnit16(r * 0.31F + 0.13F);
         int uv2x = packUnit16(Mth.clamp(radius, 0.0F, 1.0F));
         float ringEnergy = 1.10F + 0.42F * combat + (r == 2 ? 0.28F : 0.0F);

         // 主宽倒角棱面环
         this.emitTorusRing(
            this.solidBuilder, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ,
            centerUp, centerBack, this.ringRot, radius, hw, th, segCounts[r], sideCounts[r],
            alpha, ringEnergy, r * 0.5F, metalTint[r], uv1x, uv1y, uv2x, combatPacked, true
         );

         // 外环专属精密天文构造：内悬逆旋赤经细轨 + 8 组径向连桥桁架 + 4 象限凸起游标锚座
         if (r == 0) {
            float subR = radius - hw * 2.25F;
            this.subRot.identity().rotateX(tiltX[0]).rotateY(tiltY[0]).rotateZ(-spin * 1.45F);
            int subUv1x = 3 | (0 << 4);
            this.emitTorusRing(
               this.solidBuilder, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ,
               centerUp, centerBack, this.subRot, subR, 0.0095F * deploy, 0.0085F * deploy, 56, 6,
               alpha, 1.25F + combat * 0.5F, 0.85F, 0.92F, subUv1x, uv1y, uv2x, combatPacked, true
            );

            // 8 组径向星铜连桥桁架（连接外主环与内赤经细轨）
            for (int k = 0; k < 8; k++) {
               float ang = (k / 8.0F) * Mth.TWO_PI;
               float ca = Mth.cos(ang);
               float sa = Mth.sin(ang);
               this.ringPointRel(this.ringRot, ca, sa, subR + 0.004F * deploy, 0.0F, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpA);
               this.ringPointRel(this.ringRot, ca, sa, radius - hw * 0.85F, 0.0F, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpB);
               float strutR = ((k & 1) == 0 ? 0.011F : 0.0075F) * deploy;
               this.emitPrismSegment(
                  this.tmpA.x, this.tmpA.y, this.tmpA.z,
                  this.tmpB.x, this.tmpB.y, this.tmpB.z,
                  strutR, strutR, 4,
                  alpha, 1.15F + combat * 0.45F, 0.6F, 0.85F,
                  subUv1x, uv1y, uv2x, combatPacked
               );
            }

            // 4 象限凸起游标星象卡座（沿外主环外缘立起 4 枚锋利星铜指针卡座）
            for (int c = 0; c < 4; c++) {
               float ang = (c / 4.0F) * Mth.TWO_PI;
               float ca = Mth.cos(ang);
               float sa = Mth.sin(ang);
               this.ringPointRel(this.ringRot, ca, sa, radius + hw * 0.72F, 0.0F, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpA);
               this.ringPointRel(this.ringRot, ca, sa, radius + hw * 2.55F, 0.0F, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpB);
               this.emitPrismSegment(
                  this.tmpA.x, this.tmpA.y, this.tmpA.z,
                  this.tmpB.x, this.tmpB.y, this.tmpB.z,
                  0.018F * deploy, 0.004F * deploy, 4,
                  alpha, 1.45F + combat * 0.65F, 1.0F, 0.95F,
                  subUv1x, uv1y, uv2x, combatPacked
               );
            }
         }

         // 内环专属：3 颗沿内环公转的高亮 8 面体观测微星珠
         if (r == 2) {
            for (int m = 0; m < 3; m++) {
               float orbAng = phys.simTime() * 1.95F + m * (Mth.TWO_PI / 3.0F);
               this.ringPointRel(this.ringRot, Mth.cos(orbAng), Mth.sin(orbAng), radius + hw * 1.55F, 0.0F, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpA);
               this.buildOctaCrystal(
                  this.tmpA.x, this.tmpA.y, this.tmpA.z,
                  0.036F * deploy, 0.062F * deploy,
                  phys.simTime() * 2.4F + m, 0.3F,
                  alpha, 1.35F + combat * 0.80F,
                  m + 8, 0.21F * m + 0.09F, combatPacked
               );
            }
         }

         // 阴影代理录制（外环与中环各 16 段轻量化剪影）
         if (shadowSlot != null && r < 2) {
            int shadowSegs = 16;
            for (int s = 0; s < shadowSegs; s++) {
               float sa0 = ((float)s / shadowSegs) * Mth.TWO_PI;
               float sa1 = ((float)(s + 1) / shadowSegs) * Mth.TWO_PI;
               this.ringPointBodyLocal(this.ringRot, Mth.cos(sa0), Mth.sin(sa0), radius - hw, 0.0F, centerUp, centerBack, this.tmpA);
               this.ringPointBodyLocal(this.ringRot, Mth.cos(sa1), Mth.sin(sa1), radius - hw, 0.0F, centerUp, centerBack, this.tmpB);
               this.ringPointBodyLocal(this.ringRot, Mth.cos(sa1), Mth.sin(sa1), radius + hw, 0.0F, centerUp, centerBack, this.tmpC);
               this.ringPointBodyLocal(this.ringRot, Mth.cos(sa0), Mth.sin(sa0), radius + hw, 0.0F, centerUp, centerBack, this.tmpD);
               StellarisShadowProxy.INSTANCE.addQuadBodyLocal(
                  shadowSlot,
                  this.tmpA.x, this.tmpA.y, this.tmpA.z,
                  this.tmpB.x, this.tmpB.y, this.tmpB.z,
                  this.tmpC.x, this.tmpC.y, this.tmpC.z,
                  this.tmpD.x, this.tmpD.y, this.tmpD.z
               );
            }
         }
      }

      // 中心星象枢纽：双正交微型高速陀螺细环 + 12 面深空蓝宝石核心
      double coreRelX = baseRelX + centerBack * backX;
      double coreRelY = baseRelY + centerUp;
      double coreRelZ = baseRelZ + centerBack * backZ;
      int gyroUv1x = 3 | (7 << 4);
      int gyroSeed = packUnit16(0.47F);

      this.subRot.identity().rotateX(phys.simTime() * 1.9F + 0.4F).rotateY(phys.simTime() * 1.3F);
      this.emitTorusRing(
         this.solidBuilder, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ,
         centerUp, centerBack, this.subRot, 0.165F * deploy, 0.009F * deploy, 0.007F * deploy, 28, 4,
         alpha, 1.35F + combat * 0.6F, 0.9F, 0.85F, gyroUv1x, gyroSeed, packUnit16(0.5F), combatPacked, true
      );
      this.subRot.identity().rotateY(-phys.simTime() * 2.3F).rotateZ(phys.simTime() * 1.7F + 1.1F);
      this.emitTorusRing(
         this.solidBuilder, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ,
         centerUp, centerBack, this.subRot, 0.128F * deploy, 0.008F * deploy, 0.006F * deploy, 24, 4,
         alpha, 1.45F + combat * 0.65F, 1.0F, 0.95F, gyroUv1x, gyroSeed, packUnit16(0.5F), combatPacked, true
      );

      this.buildHexBiPyramidCrystal(
         coreRelX, coreRelY, coreRelZ,
         0.082F * deploy, 0.155F * deploy,
         phys.simTime() * 1.25F, 0.30F,
         alpha, 1.42F + combat * 0.88F,
         7, 0.05F, combatPacked
      );

      // 肩胛星枢机械底座（连接背部躯干、浑天仪轴心与 6 组翼根）
      float hubUp = 1.26F;
      float hubBack = 0.28F;
      double hubX = baseRelX + hubBack * backX;
      double hubY = baseRelY + hubUp;
      double hubZ = baseRelZ + hubBack * backZ;
      this.emitPrismSegment(
         (float)hubX, (float)(hubY - 0.16F * deploy), (float)hubZ,
         (float)hubX, (float)(hubY + 0.18F * deploy), (float)hubZ,
         0.042F * deploy, 0.026F * deploy, 6,
         alpha, 1.05F + combat * 0.45F, 0.35F, 0.30F,
         gyroUv1x, gyroSeed, packUnit16(0.35F), combatPacked
      );
      // 星枢向浑天仪中心伸出的承力轴
      this.emitPrismSegment(
         (float)hubX, (float)(hubY + 0.05F * deploy), (float)hubZ,
         (float)coreRelX, (float)coreRelY, (float)coreRelZ,
         0.022F * deploy, 0.014F * deploy, 6,
         alpha, 1.15F + combat * 0.45F, 0.55F, 0.65F,
         gyroUv1x, gyroSeed, packUnit16(0.45F), combatPacked
      );
   }

   // ═════════════════════════════════════════════════════════════════════════════════════════════
   // 2. 单组立体多翎极星观测翼（真 3D 厚度金属外框 + 12×4 星窗 + 3 枚悬浮切面副星羽 + 翼尖星晶总成）
   // ═════════════════════════════════════════════════════════════════════════════════════════════
   private void buildWingAssembly(
      Vec3 anchorFeetWorld,
      double baseRelX, double baseRelY, double baseRelZ,
      float leftX, float leftZ, float backX, float backZ,
      float armCenterUp, float armCenterBack,
      int tier, int wingIdx, float sideSign,
      float deploy, float alpha, float combat, int combatPacked,
      float spread, float sweep, float lift, float whip,
      float simTime,
      @Nullable StellarisShadowProxy.PlayerSlot shadowSlot,
      @Nullable Vec3[] outWingTipsWorld
   ) {
      float span = TIER_SPAN[tier] * deploy * (0.68F + 0.44F * spread);
      float baseChord = TIER_CHORD[tier] * deploy;
      float rootUp = TIER_ROOT_Y[tier];
      float rootOut = TIER_ROOT_OUT[tier] * sideSign;
      float rootBack = 0.35F + tier * 0.055F;

      float elevAngle = TIER_BASE_ELEV[tier] + lift * (0.65F - tier * 0.10F);
      float sweepAngle = TIER_BASE_SWEEP[tier] + sweep * 0.85F + sideSign * whip * 0.32F;

      float cosE = Mth.cos(elevAngle);
      float sinE = Mth.sin(elevAngle);
      float cosS = Mth.cos(sweepAngle);
      float sinS = Mth.sin(sweepAngle);

      float spanL = sideSign * cosE * cosS;
      float spanU = sinE;
      float spanB = cosE * sinS;

      float chordL = -sideSign * sinE * cosS * 0.55F;
      float chordU = cosE;
      float chordB = -sinE * sinS * 0.55F;
      float invCL = 1.0F / Math.max(1.0E-4F, (float)Math.sqrt(chordL * chordL + chordU * chordU + chordB * chordB));
      chordL *= invCL;
      chordU *= invCL;
      chordB *= invCL;

      float surfL = (spanU * chordB - spanB * chordU) * sideSign;
      float surfU = (spanB * chordL - spanL * chordB) * sideSign;
      float surfB = (spanL * chordU - spanU * chordL) * sideSign;
      float invSL = 1.0F / Math.max(1.0E-4F, (float)Math.sqrt(surfL * surfL + surfU * surfU + surfB * surfB));
      surfL *= invSL;
      surfU *= invSL;
      surfB *= invSL;

      int cols = WING_CHORD_SEGS + 1;
      for (int i = 0; i <= WING_SPAN_SEGS; i++) {
         float u = (float)i / (float)WING_SPAN_SEGS;
         float chordEnv = (float)Math.pow(Math.sin(Math.PI * Math.pow(u, 0.70)), 0.80);
         float localChord = baseChord * Math.max(0.055F, chordEnv);
         float archBack = u * u * (0.30F + 0.24F * sweep) * span + u * u * sideSign * whip * 0.36F;
         float archUp = Mth.sin(u * Mth.PI * 0.85F) * 0.17F * span - u * u * (tier == 2 ? 0.19F : 0.04F) * span;
         float wingTwist = u * (0.34F + 0.22F * sweep) * sideSign;
         float cosTw = Mth.cos(wingTwist);
         float sinTw = Mth.sin(wingTwist);

         float spineL = rootOut + spanL * (u * span);
         float spineU = rootUp + spanU * (u * span) + archUp;
         float spineB = rootBack + spanB * (u * span) + archBack;

         for (int j = 0; j <= WING_CHORD_SEGS; j++) {
            float v = (float)j / (float)WING_CHORD_SEGS; // 0=后缘, 1=前缘
            float centered = (v - 0.44F);
            float camber = (float)Math.sin(v * Math.PI) * 0.052F * localChord * 2.4F;

            float tcL = chordL * cosTw + surfL * sinTw;
            float tcU = chordU * cosTw + surfU * sinTw;
            float tcB = chordB * cosTw + surfB * sinTw;

            float tsL = -chordL * sinTw + surfL * cosTw;
            float tsU = -chordU * sinTw + surfU * cosTw;
            float tsB = -chordB * sinTw + surfB * cosTw;

            float lx = spineL + tcL * (centered * localChord) + tsL * camber;
            float ly = spineU + tcU * (centered * localChord) + tsU * camber;
            float lz = spineB + tcB * (centered * localChord) + tsB * camber;

            int idx = i * cols + j;
            this.gridLx[idx] = lx;
            this.gridLy[idx] = ly;
            this.gridLz[idx] = lz;

            this.gridWx[idx] = (float)(baseRelX + lx * leftX + lz * backX);
            this.gridWy[idx] = (float)(baseRelY + ly);
            this.gridWz[idx] = (float)(baseRelZ + lx * leftZ + lz * backZ);

            float tiltN = (v - 0.5F) * 0.36F;
            float nl = tsL + tcL * tiltN;
            float nu = tsU + tcU * tiltN;
            float nb = tsB + tcB * tiltN;
            float wnx = nl * leftX + nb * backX;
            float wny = nu;
            float wnz = nl * leftZ + nb * backZ;
            float invN = 1.0F / Math.max(1.0E-5F, (float)Math.sqrt(wnx * wnx + wny * wny + wnz * wnz));
            this.gridNx[idx] = wnx * invN;
            this.gridNy[idx] = wny * invN;
            this.gridNz[idx] = wnz * invN;
         }
      }

      int uv1ySeed = packUnit16(WING_SEEDS[wingIdx]);
      int frameUv1x = 3 | (wingIdx << 4);
      int paneUv1x = 1 | (wingIdx << 4);
      int plumeUv1x = 4 | (wingIdx << 4);
      float wingEnergy = (tier == 0 ? 1.24F : (tier == 1 ? 1.08F : 0.94F)) + combat * 0.48F;

      // 2A. 立体金属外框、前缘主翼梁、后缘细框、翼根肩胛连臂与 2 道斜撑横肋（进 solidVbo 写硬件 D24 深度！）
      double hubX = baseRelX + 0.28F * backX;
      double hubY = baseRelY + 1.26F;
      double hubZ = baseRelZ + 0.28F * backZ;
      int rootMidIdx = WING_CHORD_SEGS / 2;
      this.emitPrismSegment(
         (float)hubX, (float)hubY, (float)hubZ,
         this.gridWx[rootMidIdx], this.gridWy[rootMidIdx], this.gridWz[rootMidIdx],
         0.017F * deploy, 0.022F * deploy, 5,
         alpha, wingEnergy, 0.15F, 0.32F,
         frameUv1x, uv1ySeed, packUnit16(0.1F), combatPacked
      );

      float leadBaseR = (tier == 0 ? 0.025F : (tier == 1 ? 0.020F : 0.016F)) * deploy;
      float trailBaseR = leadBaseR * 0.48F;
      float midBaseR = leadBaseR * 0.42F;

      for (int i = 0; i < WING_SPAN_SEGS; i++) {
         float u0 = (float)i / (float)WING_SPAN_SEGS;
         float u1 = (float)(i + 1) / (float)WING_SPAN_SEGS;
         float taper0 = 1.0F - u0 * 0.62F;
         float taper1 = 1.0F - u1 * 0.62F;
         int uv2x = packUnit16(u0);

         // 前缘主翼梁（j = WING_CHORD_SEGS）
         int lead0 = i * cols + WING_CHORD_SEGS;
         int lead1 = (i + 1) * cols + WING_CHORD_SEGS;
         this.emitPrismSegment(
            this.gridWx[lead0], this.gridWy[lead0], this.gridWz[lead0],
            this.gridWx[lead1], this.gridWy[lead1], this.gridWz[lead1],
            leadBaseR * taper0, leadBaseR * taper1, 6,
            alpha, wingEnergy * 1.12F, u1, 0.24F,
            frameUv1x, uv1ySeed, uv2x, combatPacked
         );

         // 后缘冷银细框（j = 0）
         int trail0 = i * cols;
         int trail1 = (i + 1) * cols;
         this.emitPrismSegment(
            this.gridWx[trail0], this.gridWy[trail0], this.gridWz[trail0],
            this.gridWx[trail1], this.gridWy[trail1], this.gridWz[trail1],
            trailBaseR * taper0, trailBaseR * taper1, 4,
            alpha, wingEnergy * 0.96F, u1, 0.45F,
            frameUv1x, uv1ySeed, uv2x, combatPacked
         );

         // 中央翼脊细骨（j = 2）
         int mid0 = i * cols + 2;
         int mid1 = (i + 1) * cols + 2;
         this.emitPrismSegment(
            this.gridWx[mid0], this.gridWy[mid0], this.gridWz[mid0],
            this.gridWx[mid1], this.gridWy[mid1], this.gridWz[mid1],
            midBaseR * taper0, midBaseR * taper1, 4,
            alpha, wingEnergy * 1.05F, u1, 0.62F,
            frameUv1x, uv1ySeed, uv2x, combatPacked
         );
      }

      // 2 道斜撑横肋（连接前缘与后缘，建立航空桁架立体结构感）
      int[] ribStops = new int[]{4, 8};
      for (int ribI : ribStops) {
         int pTrail = ribI * cols;
         int pLead = Math.min(WING_SPAN_SEGS, ribI + 1) * cols + WING_CHORD_SEGS;
         float ribR = trailBaseR * 0.72F;
         this.emitPrismSegment(
            this.gridWx[pTrail], this.gridWy[pTrail], this.gridWz[pTrail],
            this.gridWx[pLead], this.gridWy[pLead], this.gridWz[pLead],
            ribR, ribR, 4,
            alpha, wingEnergy * 1.05F, ribI / (float)WING_SPAN_SEGS, 0.72F,
            frameUv1x, uv1ySeed, packUnit16(0.5F), combatPacked
         );
      }

      // 2B. 12×4 高精细分偏振观测星窗（进 glassVbo，读 D24 深度不写深度，双面可见）
      for (int i = 0; i < WING_SPAN_SEGS; i++) {
         float u0 = (float)i / (float)WING_SPAN_SEGS;
         float u1 = (float)(i + 1) / (float)WING_SPAN_SEGS;
         float tipBoost = Mth.clamp(u1 * 1.15F, 0.0F, 1.0F);
         int uv2x = packUnit16(u0);

         for (int j = 0; j < WING_CHORD_SEGS; j++) {
            float v0 = (float)j / (float)WING_CHORD_SEGS;
            float v1 = (float)(j + 1) / (float)WING_CHORD_SEGS;

            int i00 = i * cols + j;
            int i10 = (i + 1) * cols + j;
            int i11 = (i + 1) * cols + (j + 1);
            int i01 = i * cols + (j + 1);

            this.emitGlassTri(
               this.gridWx[i00], this.gridWy[i00], this.gridWz[i00], u0, v0, this.gridNx[i00], this.gridNy[i00], this.gridNz[i00],
               this.gridWx[i10], this.gridWy[i10], this.gridWz[i10], u1, v0, this.gridNx[i10], this.gridNy[i10], this.gridNz[i10],
               this.gridWx[i11], this.gridWy[i11], this.gridWz[i11], u1, v1, this.gridNx[i11], this.gridNy[i11], this.gridNz[i11],
               alpha, wingEnergy, u0, tipBoost, paneUv1x, uv1ySeed, uv2x, combatPacked
            );
            this.emitGlassTri(
               this.gridWx[i00], this.gridWy[i00], this.gridWz[i00], u0, v0, this.gridNx[i00], this.gridNy[i00], this.gridNz[i00],
               this.gridWx[i11], this.gridWy[i11], this.gridWz[i11], u1, v1, this.gridNx[i11], this.gridNy[i11], this.gridNz[i11],
               this.gridWx[i01], this.gridWy[i01], this.gridWz[i01], u0, v1, this.gridNx[i01], this.gridNy[i01], this.gridNz[i01],
               alpha, wingEnergy, u0, tipBoost, paneUv1x, uv1ySeed, uv2x, combatPacked
            );
         }

         // 阴影代理录制（每 2 段 1 Quad，每翼 6 Quads）
         if (shadowSlot != null && (i % 2 == 0 || i == WING_SPAN_SEGS - 1)) {
            int nextI = Math.min(WING_SPAN_SEGS, i + 2);
            int p00 = i * cols;
            int p10 = nextI * cols;
            int p11 = nextI * cols + WING_CHORD_SEGS;
            int p01 = i * cols + WING_CHORD_SEGS;
            StellarisShadowProxy.INSTANCE.addQuadBodyLocal(
               shadowSlot,
               this.gridLx[p00], this.gridLy[p00], this.gridLz[p00],
               this.gridLx[p10], this.gridLy[p10], this.gridLz[p10],
               this.gridLx[p11], this.gridLy[p11], this.gridLz[p11],
               this.gridLx[p01], this.gridLy[p01], this.gridLz[p01]
            );
         }
      }

      // 2C. 3 枚错层悬浮切面副星晶翎羽（沿主翼后缘悬空展开，带级联延迟柔韧摆动，每侧 9 枚、共 18 枚！）
      int[] anchorStops = new int[]{3, 6, 9};
      float[] plumeLenRatios = new float[]{0.34F, 0.44F, 0.36F};
      float[] plumeWidRatios = new float[]{0.24F, 0.28F, 0.22F};
      for (int f = 0; f < SUB_FEATHERS_PER_WING; f++) {
         int aIdx = anchorStops[f] * cols; // 后缘 j=0 处锚点
         float pLen = span * plumeLenRatios[f] * (0.85F + 0.22F * spread);
         float pHalfW = baseChord * plumeWidRatios[f];
         float featherPhase = simTime * 2.4F - f * 0.72F + wingIdx * 1.05F;
         float flutter = Mth.sin(featherPhase) * 0.055F + sideSign * whip * (0.14F + f * 0.06F);

         // 副星羽方向：自后缘斜向外后下方优雅展开（带轻微级联张角）
         float fanFactor = 0.22F + f * 0.14F + spread * 0.16F;
         float dirL = spanL * (0.72F + 0.12F * f) - chordL * fanFactor;
         float dirU = spanU * (0.72F + 0.12F * f) - chordU * (fanFactor * 0.92F) - 0.18F;
         float dirB = spanB * (0.72F + 0.12F * f) - chordB * fanFactor + 0.16F + flutter;
         float invDL = 1.0F / Math.max(1.0E-4F, (float)Math.sqrt(dirL * dirL + dirU * dirU + dirB * dirB));
         dirL *= invDL;
         dirU *= invDL;
         dirB *= invDL;

         // 副星羽宽度横向正交轴
         float latL = (dirU * surfB - dirB * surfU) * sideSign;
         float latU = (dirB * surfL - dirL * surfB) * sideSign;
         float latB = (dirL * surfU - dirU * surfL) * sideSign;
         float invLat = 1.0F / Math.max(1.0E-4F, (float)Math.sqrt(latL * latL + latU * latU + latB * latB));
         latL *= invLat;
         latU *= invLat;
         latB *= invLat;

         // 悬空微距（离主翼后缘 0.075m）
         float gap = 0.075F * deploy;
         float rL = this.gridLx[aIdx] + dirL * gap;
         float rU = this.gridLy[aIdx] + dirU * gap;
         float rB = this.gridLz[aIdx] + dirB * gap;

         // 副星羽根部微型金属悬浮卡扣（进 solidVbo）
         float rWx = (float)(baseRelX + rL * leftX + rB * backX);
         float rWy = (float)(baseRelY + rU);
         float rWz = (float)(baseRelZ + rL * leftZ + rB * backZ);
         float claspLen = pLen * 0.18F;
         float cWx = (float)(baseRelX + (rL + dirL * claspLen) * leftX + (rB + dirB * claspLen) * backX);
         float cWy = (float)(baseRelY + (rU + dirU * claspLen));
         float cWz = (float)(baseRelZ + (rL + dirL * claspLen) * leftZ + (rB + dirB * claspLen) * backZ);
         this.emitPrismSegment(
            rWx, rWy, rWz, cWx, cWy, cWz,
            0.008F * deploy, 0.012F * deploy, 4,
            alpha, wingEnergy, 0.5F, 0.78F,
            frameUv1x, uv1ySeed, packUnit16(0.3F * f), combatPacked
         );

         // 4 段弯曲剑翎副星羽网格（进 glassVbo，vPartType=4）
         int plumeSeed = packUnit16((WING_SEEDS[wingIdx] + f * 0.29F) % 1.0F);
         int pSegs = 4;
         float prevL0x = 0, prevL0y = 0, prevL0z = 0;
         float prevR0x = 0, prevR0y = 0, prevR0z = 0;
         float pnx = surfL * leftX + surfB * backX;
         float pny = surfU;
         float pnz = surfL * leftZ + surfB * backZ;
         float invPn = 1.0F / Math.max(1.0E-5F, (float)Math.sqrt(pnx * pnx + pny * pny + pnz * pnz));
         pnx *= invPn;
         pny *= invPn;
         pnz *= invPn;

         for (int s = 0; s <= pSegs; s++) {
            float pu = (float)s / (float)pSegs;
            float archS = pu * pu * 0.085F * pLen;
            float cL = rL + dirL * (pu * pLen) + surfL * archS;
            float cU = rU + dirU * (pu * pLen) + surfU * archS;
            float cB = rB + dirB * (pu * pLen) + surfB * archS;

            float lx0 = (float)(baseRelX + (cL - latL * pHalfW) * leftX + (cB - latB * pHalfW) * backX);
            float ly0 = (float)(baseRelY + (cU - latU * pHalfW));
            float lz0 = (float)(baseRelZ + (cL - latL * pHalfW) * leftZ + (cB - latB * pHalfW) * backZ);

            float rx0 = (float)(baseRelX + (cL + latL * pHalfW) * leftX + (cB + latB * pHalfW) * backX);
            float ry0 = (float)(baseRelY + (cU + latU * pHalfW));
            float rz0 = (float)(baseRelZ + (cL + latL * pHalfW) * leftZ + (cB + latB * pHalfW) * backZ);

            if (s > 0) {
               float u0 = (float)(s - 1) / (float)pSegs;
               this.emitGlassTri(
                  prevL0x, prevL0y, prevL0z, u0, 0.0F, pnx, pny, pnz,
                  lx0, ly0, lz0, pu, 0.0F, pnx, pny, pnz,
                  rx0, ry0, rz0, pu, 1.0F, pnx, pny, pnz,
                  alpha, wingEnergy * 0.96F, pu, 0.8F, plumeUv1x, plumeSeed, packUnit16(pu), combatPacked
               );
               this.emitGlassTri(
                  prevL0x, prevL0y, prevL0z, u0, 0.0F, pnx, pny, pnz,
                  rx0, ry0, rz0, pu, 1.0F, pnx, pny, pnz,
                  prevR0x, prevR0y, prevR0z, u0, 1.0F, pnx, pny, pnz,
                  alpha, wingEnergy * 0.96F, pu, 0.8F, plumeUv1x, plumeSeed, packUnit16(pu), combatPacked
               );
            }
            prevL0x = lx0; prevL0y = ly0; prevL0z = lz0;
            prevR0x = rx0; prevR0y = ry0; prevR0z = rz0;
         }

         // 上主翼的副星羽写入简化影子 Quad，光影地影呈现出分层羽翎剪影！
         if (shadowSlot != null && tier == 0) {
            float endL = rL + dirL * pLen;
            float endU = rU + dirU * pLen;
            float endB = rB + dirB * pLen;
            float hw = pHalfW * 0.72F;
            StellarisShadowProxy.INSTANCE.addQuadBodyLocal(
               shadowSlot,
               rL - latL * hw * 0.4F, rU - latU * hw * 0.4F, rB - latB * hw * 0.4F,
               endL - latL * hw * 0.15F, endU - latU * hw * 0.15F, endB - latB * hw * 0.15F,
               endL + latL * hw * 0.15F, endU + latU * hw * 0.15F, endB + latB * hw * 0.15F,
               rL + latL * hw * 0.4F, rU + latU * hw * 0.4F, rB + latB * hw * 0.4F
            );
         }
      }

      // 2D. 翼尖蓝宝石星晶总成：12 面蓝宝石主星晶 + 倾斜自旋微型金属环 + 2 颗公转伴生碎钻星晶
      int tipMidIdx = WING_SPAN_SEGS * cols + (WING_CHORD_SEGS / 2);
      float bob = Mth.sin(simTime * 2.8F + wingIdx * 1.15F) * 0.045F;
      float tipLocalL = this.gridLx[tipMidIdx] + spanL * (0.21F * deploy);
      float tipLocalU = this.gridLy[tipMidIdx] + spanU * (0.21F * deploy) + bob;
      float tipLocalB = this.gridLz[tipMidIdx] + spanB * (0.21F * deploy);

      double cRelX = baseRelX + tipLocalL * leftX + tipLocalB * backX;
      double cRelY = baseRelY + tipLocalU;
      double cRelZ = baseRelZ + tipLocalL * leftZ + tipLocalB * backZ;

      if (outWingTipsWorld != null && wingIdx < outWingTipsWorld.length) {
         outWingTipsWorld[wingIdx] = new Vec3(
            anchorFeetWorld.x + tipLocalL * leftX + tipLocalB * backX,
            anchorFeetWorld.y + tipLocalU,
            anchorFeetWorld.z + tipLocalL * leftZ + tipLocalB * backZ
         );
      }

      float crystalRadius = (tier == 0 ? 0.102F : (tier == 1 ? 0.084F : 0.068F)) * deploy;
      float crystalHalfH = crystalRadius * 2.35F;
      this.buildHexBiPyramidCrystal(
         cRelX, cRelY, cRelZ,
         crystalRadius, crystalHalfH,
         simTime * (1.35F + tier * 0.35F) * sideSign + wingIdx,
         0.42F * sideSign,
         alpha, 1.35F + combat * 0.90F,
         wingIdx, WING_SEEDS[wingIdx], combatPacked
      );

      // 环绕主星晶的倾斜自旋微型金属星环（进 solidVbo）
      this.subRot.identity()
         .rotateZ(0.55F * sideSign)
         .rotateX(0.72F + Mth.sin(simTime * 1.4F + wingIdx) * 0.25F)
         .rotateY(simTime * 2.2F * sideSign + wingIdx);
      this.emitTorusRingAtWorld(
         this.solidBuilder, cRelX, cRelY, cRelZ, this.subRot,
         crystalRadius * 1.85F, 0.0085F * deploy, 0.0065F * deploy, 22, 4,
         alpha, 1.35F + combat * 0.65F, 0.95F, 0.92F,
         frameUv1x, uv1ySeed, packUnit16(0.95F), combatPacked
      );

      // 2 颗沿相反相位绕主星晶公转的微型 8 面伴生碎钻（进 crystalVbo）
      float satOrbitR = crystalRadius * 2.15F;
      for (int s = 0; s < 2; s++) {
         float satA = simTime * (2.6F + tier * 0.4F) * sideSign + s * Mth.PI + wingIdx;
         this.tmpP0.set(Mth.cos(satA) * satOrbitR, Mth.sin(satA) * satOrbitR * 0.42F, Mth.sin(satA) * satOrbitR);
         this.subRot.transform(this.tmpP0);
         this.buildOctaCrystal(
            cRelX + this.tmpP0.x, cRelY + this.tmpP0.y, cRelZ + this.tmpP0.z,
            crystalRadius * 0.36F, crystalRadius * 0.74F,
            -satA * 1.6F, 0.35F,
            alpha, 1.30F + combat * 0.80F,
            wingIdx, (WING_SEEDS[wingIdx] + 0.37F * (s + 1)) % 1.0F, combatPacked
         );
      }
   }

   // ═════════════════════════════════════════════════════════════════════════════════════════════
   // 几何基础构建原语（全部内置外法线自动 CCW 绕序校准，硬件背面剔除 100% 零翻面！）
   // ═════════════════════════════════════════════════════════════════════════════════════════════

   private void emitTorusRing(
      BufferBuilder buf,
      double baseRelX, double baseRelY, double baseRelZ,
      float leftX, float leftZ, float backX, float backZ,
      float centerUp, float centerBack,
      Matrix3f rot,
      float radius, float hw, float th, int segs, int sides,
      float alpha, float energy, float auxB, float auxA,
      int uv1x, int uv1y, int uv2x, int uv2y,
      boolean outwardCheck
   ) {
      for (int seg = 0; seg < segs; seg++) {
         float u0 = (float)seg / (float)segs;
         float u1 = (float)(seg + 1) / (float)segs;
         float a0 = u0 * Mth.TWO_PI;
         float a1 = u1 * Mth.TWO_PI;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

         for (int side = 0; side < sides; side++) {
            float v0 = (float)side / (float)sides;
            float v1 = (float)(side + 1) / (float)sides;
            float phi0 = v0 * Mth.TWO_PI;
            float phi1 = v1 * Mth.TWO_PI;

            float radOff0 = Mth.cos(phi0) * hw;
            float zOff0 = Mth.sin(phi0) * th;
            float radOff1 = Mth.cos(phi1) * hw;
            float zOff1 = Mth.sin(phi1) * th;

            this.ringPointRel(rot, c0, s0, radius + radOff0, zOff0, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpA);
            this.ringPointRel(rot, c1, s1, radius + radOff0, zOff0, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpB);
            this.ringPointRel(rot, c1, s1, radius + radOff1, zOff1, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpC);
            this.ringPointRel(rot, c0, s0, radius + radOff1, zOff1, centerUp, centerBack, baseRelX, baseRelY, baseRelZ, leftX, leftZ, backX, backZ, this.tmpD);

            float midPhi = 0.5F * (phi0 + phi1);
            float nRad = Mth.cos(midPhi);
            float nZ = Mth.sin(midPhi);
            float nC = Mth.cos(0.5F * (a0 + a1));
            float nS = Mth.sin(0.5F * (a0 + a1));
            this.tmpN.set(nC * nRad, nS * nRad, nZ);
            rot.transform(this.tmpN);
            float wnx = this.tmpN.x * leftX + this.tmpN.z * backX;
            float wny = this.tmpN.y;
            float wnz = this.tmpN.x * leftZ + this.tmpN.z * backZ;
            float invN = 1.0F / Math.max(1.0E-5F, (float)Math.sqrt(wnx * wnx + wny * wny + wnz * wnz));
            wnx *= invN; wny *= invN; wnz *= invN;

            this.emitSolidTriOutward(
               buf,
               this.tmpA.x, this.tmpA.y, this.tmpA.z, u0, v0,
               this.tmpB.x, this.tmpB.y, this.tmpB.z, u1, v0,
               this.tmpC.x, this.tmpC.y, this.tmpC.z, u1, v1,
               alpha, energy, auxB, auxA, wnx, wny, wnz, uv1x, uv1y, uv2x, uv2y
            );
            this.emitSolidTriOutward(
               buf,
               this.tmpA.x, this.tmpA.y, this.tmpA.z, u0, v0,
               this.tmpC.x, this.tmpC.y, this.tmpC.z, u1, v1,
               this.tmpD.x, this.tmpD.y, this.tmpD.z, u0, v1,
               alpha, energy, auxB, auxA, wnx, wny, wnz, uv1x, uv1y, uv2x, uv2y
            );
         }
      }
   }

   private void emitTorusRingAtWorld(
      BufferBuilder buf,
      double cx, double cy, double cz,
      Matrix3f rot,
      float radius, float hw, float th, int segs, int sides,
      float alpha, float energy, float auxB, float auxA,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      for (int seg = 0; seg < segs; seg++) {
         float u0 = (float)seg / (float)segs;
         float u1 = (float)(seg + 1) / (float)segs;
         float a0 = u0 * Mth.TWO_PI;
         float a1 = u1 * Mth.TWO_PI;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

         for (int side = 0; side < sides; side++) {
            float v0 = (float)side / (float)sides;
            float v1 = (float)(side + 1) / (float)sides;
            float phi0 = v0 * Mth.TWO_PI;
            float phi1 = v1 * Mth.TWO_PI;

            float radOff0 = Mth.cos(phi0) * hw;
            float zOff0 = Mth.sin(phi0) * th;
            float radOff1 = Mth.cos(phi1) * hw;
            float zOff1 = Mth.sin(phi1) * th;

            this.tmpA.set(c0 * (radius + radOff0), s0 * (radius + radOff0), zOff0); rot.transform(this.tmpA);
            this.tmpB.set(c1 * (radius + radOff0), s1 * (radius + radOff0), zOff0); rot.transform(this.tmpB);
            this.tmpC.set(c1 * (radius + radOff1), s1 * (radius + radOff1), zOff1); rot.transform(this.tmpC);
            this.tmpD.set(c0 * (radius + radOff1), s0 * (radius + radOff1), zOff1); rot.transform(this.tmpD);

            float midPhi = 0.5F * (phi0 + phi1);
            this.tmpN.set(Mth.cos(0.5F * (a0 + a1)) * Mth.cos(midPhi), Mth.sin(0.5F * (a0 + a1)) * Mth.cos(midPhi), Mth.sin(midPhi));
            rot.transform(this.tmpN);
            float invN = 1.0F / Math.max(1.0E-5F, this.tmpN.length());
            this.tmpN.mul(invN);

            this.emitSolidTriOutward(
               buf,
               (float)(cx + this.tmpA.x), (float)(cy + this.tmpA.y), (float)(cz + this.tmpA.z), u0, v0,
               (float)(cx + this.tmpB.x), (float)(cy + this.tmpB.y), (float)(cz + this.tmpB.z), u1, v0,
               (float)(cx + this.tmpC.x), (float)(cy + this.tmpC.y), (float)(cz + this.tmpC.z), u1, v1,
               alpha, energy, auxB, auxA, this.tmpN.x, this.tmpN.y, this.tmpN.z, uv1x, uv1y, uv2x, uv2y
            );
            this.emitSolidTriOutward(
               buf,
               (float)(cx + this.tmpA.x), (float)(cy + this.tmpA.y), (float)(cz + this.tmpA.z), u0, v0,
               (float)(cx + this.tmpC.x), (float)(cy + this.tmpC.y), (float)(cz + this.tmpC.z), u1, v1,
               (float)(cx + this.tmpD.x), (float)(cy + this.tmpD.y), (float)(cz + this.tmpD.z), u0, v1,
               alpha, energy, auxB, auxA, this.tmpN.x, this.tmpN.y, this.tmpN.z, uv1x, uv1y, uv2x, uv2y
            );
         }
      }
   }

   /** 构建一段真实 3D 截面棱柱管梁（用于立体金属翼框、主翼梁、斜撑肋、连桥桁架、肩胛星枢底座），全自动朝外 CCW 绕序。 */
   private void emitPrismSegment(
      float x0, float y0, float z0,
      float x1, float y1, float z1,
      float r0, float r1, int sides,
      float alpha, float energy, float spanT, float style,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      this.tmpT.set(x1 - x0, y1 - y0, z1 - z0);
      float len = this.tmpT.length();
      if (len < 1.0E-4F || Math.max(r0, r1) < 1.0E-4F) {
         return;
      }
      this.tmpT.mul(1.0F / len);
      if (Math.abs(this.tmpT.y) < 0.90F) {
         this.tmpU.set(0.0F, 1.0F, 0.0F).cross(this.tmpT).normalize();
      } else {
         this.tmpU.set(1.0F, 0.0F, 0.0F).cross(this.tmpT).normalize();
      }
      this.tmpT.cross(this.tmpU, this.tmpV).normalize();

      for (int s = 0; s < sides; s++) {
         float v0 = (float)s / (float)sides;
         float v1 = (float)(s + 1) / (float)sides;
         float a0 = v0 * Mth.TWO_PI;
         float a1 = v1 * Mth.TWO_PI;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

         float n0x = this.tmpU.x * c0 + this.tmpV.x * s0;
         float n0y = this.tmpU.y * c0 + this.tmpV.y * s0;
         float n0z = this.tmpU.z * c0 + this.tmpV.z * s0;
         float n1x = this.tmpU.x * c1 + this.tmpV.x * s1;
         float n1y = this.tmpU.y * c1 + this.tmpV.y * s1;
         float n1z = this.tmpU.z * c1 + this.tmpV.z * s1;

         float fnx = n0x + n1x, fny = n0y + n1y, fnz = n0z + n1z;
         float invF = 1.0F / Math.max(1.0E-5F, (float)Math.sqrt(fnx * fnx + fny * fny + fnz * fnz));
         fnx *= invF; fny *= invF; fnz *= invF;

         float ax = x0 + n0x * r0, ay = y0 + n0y * r0, az = z0 + n0z * r0;
         float bx = x1 + n0x * r1, by = y1 + n0y * r1, bz = z1 + n0z * r1;
         float cx = x1 + n1x * r1, cy = y1 + n1y * r1, cz = z1 + n1z * r1;
         float dx = x0 + n1x * r0, dy = y0 + n1y * r0, dz = z0 + n1z * r0;

         this.emitSolidTriOutward(
            this.solidBuilder,
            ax, ay, az, 0.0F, v0,
            bx, by, bz, 1.0F, v0,
            cx, cy, cz, 1.0F, v1,
            alpha, energy, spanT, style, fnx, fny, fnz, uv1x, uv1y, uv2x, uv2y
         );
         this.emitSolidTriOutward(
            this.solidBuilder,
            ax, ay, az, 0.0F, v0,
            cx, cy, cz, 1.0F, v1,
            dx, dy, dz, 0.0F, v1,
            alpha, energy, spanT, style, fnx, fny, fnz, uv1x, uv1y, uv2x, uv2y
         );
      }
   }

   /** 构建 12 面修长六方双锥凸包蓝宝石棱镜星晶（进 crystalVbo，严格朝外法线 + CCW 绕序 + 精确重心坐标）。 */
   private void buildHexBiPyramidCrystal(
      double cx, double cy, double cz,
      float radius, float halfHeight,
      float spinRad, float tiltRad,
      float alpha, float energy,
      int wingIdx, float seed01, int combatPacked
   ) {
      if (radius <= 0.004F) {
         return;
      }
      this.ringRot.identity().rotateZ(tiltRad).rotateY(spinRad).rotateX(0.28F);
      this.emitBiPyramidCrystal(cx, cy, cz, radius, halfHeight, 6, true, alpha, energy, wingIdx, seed01, combatPacked);
   }

   /** 构建 8 面体精密小星珠/伴生碎钻星晶（进 crystalVbo）。 */
   private void buildOctaCrystal(
      double cx, double cy, double cz,
      float radius, float halfHeight,
      float spinRad, float tiltRad,
      float alpha, float energy,
      int wingIdx, float seed01, int combatPacked
   ) {
      if (radius <= 0.003F) {
         return;
      }
      this.ringRot.identity().rotateZ(tiltRad).rotateY(spinRad).rotateX(0.36F);
      this.emitBiPyramidCrystal(cx, cy, cz, radius, halfHeight, 4, false, alpha, energy, wingIdx, seed01, combatPacked);
   }

   private void emitBiPyramidCrystal(
      double cx, double cy, double cz,
      float radius, float halfHeight, int sides, boolean asymmetricEquator,
      float alpha, float energy,
      int wingIdx, float seed01, int combatPacked
   ) {
      int uv1x = 2 | ((wingIdx & 15) << 4);
      int uv1y = packUnit16(seed01);
      int uv2x = packUnit16(alpha);
      float packedEnergyA = Mth.clamp(energy / 3.0F, 0.05F, 1.0F);

      this.tmpP0.set(0.0F, halfHeight, 0.0F);
      this.ringRot.transform(this.tmpP0);
      float topX = (float)(cx + this.tmpP0.x);
      float topY = (float)(cy + this.tmpP0.y);
      float topZ = (float)(cz + this.tmpP0.z);

      this.tmpP0.set(0.0F, -halfHeight, 0.0F);
      this.ringRot.transform(this.tmpP0);
      float botX = (float)(cx + this.tmpP0.x);
      float botY = (float)(cy + this.tmpP0.y);
      float botZ = (float)(cz + this.tmpP0.z);

      for (int s = 0; s < sides; s++) {
         float a0 = ((float)s / sides) * Mth.TWO_PI;
         float a1 = ((float)(s + 1) / sides) * Mth.TWO_PI;
         float r0 = asymmetricEquator ? (radius * ((s & 1) == 0 ? 1.10F : 0.88F)) : radius;
         float r1 = asymmetricEquator ? (radius * (((s + 1) & 1) == 0 ? 1.10F : 0.88F)) : radius;
         float yOff0 = asymmetricEquator ? (halfHeight * ((s & 1) == 0 ? 0.10F : -0.06F)) : 0.0F;
         float yOff1 = asymmetricEquator ? (halfHeight * (((s + 1) & 1) == 0 ? 0.10F : -0.06F)) : 0.0F;

         this.tmpP1.set(Mth.cos(a0) * r0, yOff0, Mth.sin(a0) * r0);
         this.ringRot.transform(this.tmpP1);
         float e0x = (float)(cx + this.tmpP1.x);
         float e0y = (float)(cy + this.tmpP1.y);
         float e0z = (float)(cz + this.tmpP1.z);

         this.tmpP2.set(Mth.cos(a1) * r1, yOff1, Mth.sin(a1) * r1);
         this.ringRot.transform(this.tmpP2);
         float e1x = (float)(cx + this.tmpP2.x);
         float e1y = (float)(cy + this.tmpP2.y);
         float e1z = (float)(cz + this.tmpP2.z);

         float u0 = (float)s / sides;
         float u1 = (float)(s + 1) / sides;

         this.emitBaryFacetOutward(
            (float)cx, (float)cy, (float)cz,
            topX, topY, topZ, 0.5F * (u0 + u1), 1.0F,
            e0x, e0y, e0z, u0, 0.5F,
            e1x, e1y, e1z, u1, 0.5F,
            packedEnergyA, uv1x, uv1y, uv2x, combatPacked
         );
         this.emitBaryFacetOutward(
            (float)cx, (float)cy, (float)cz,
            botX, botY, botZ, 0.5F * (u0 + u1), 0.0F,
            e1x, e1y, e1z, u1, 0.5F,
            e0x, e0y, e0z, u0, 0.5F,
            packedEnergyA, uv1x, uv1y, uv2x, combatPacked
         );
      }
   }

   /** 凸包晶体切面提交：按面心相对晶核中心自动校准绝对朝外法线与逆时针 CCW 绕序！ */
   private void emitBaryFacetOutward(
      float cx, float cy, float cz,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float energyA, int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      float ax = x1 - x0, ay = y1 - y0, az = z1 - z0;
      float bx = x2 - x0, by = y2 - y0, bz = z2 - z0;
      float nx = ay * bz - az * by;
      float ny = az * bx - ax * bz;
      float nz = ax * by - ay * bx;

      float midX = (x0 + x1 + x2) * (1.0F / 3.0F) - cx;
      float midY = (y0 + y1 + y2) * (1.0F / 3.0F) - cy;
      float midZ = (z0 + z1 + z2) * (1.0F / 3.0F) - cz;
      boolean flip = (nx * midX + ny * midY + nz * midZ) < 0.0F;
      if (flip) {
         nx = -nx; ny = -ny; nz = -nz;
      }
      float inv = 1.0F / Math.max(1.0E-6F, (float)Math.sqrt(nx * nx + ny * ny + nz * nz));
      nx *= inv; ny *= inv; nz *= inv;

      if (!flip) {
         this.crystalBuilder.vertex(x0, y0, z0).color(1.0F, 0.0F, 0.0F, energyA).uv(u0, v0).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
         this.crystalBuilder.vertex(x1, y1, z1).color(0.0F, 1.0F, 0.0F, energyA).uv(u1, v1).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
         this.crystalBuilder.vertex(x2, y2, z2).color(0.0F, 0.0F, 1.0F, energyA).uv(u2, v2).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
      } else {
         this.crystalBuilder.vertex(x0, y0, z0).color(1.0F, 0.0F, 0.0F, energyA).uv(u0, v0).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
         this.crystalBuilder.vertex(x2, y2, z2).color(0.0F, 0.0F, 1.0F, energyA).uv(u2, v2).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
         this.crystalBuilder.vertex(x1, y1, z1).color(0.0F, 1.0F, 0.0F, energyA).uv(u1, v1).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
      }
      this.crystalVerts += 3;
   }

   /** 实体金属三角形提交：自动比对期望朝外法线校准 CCW 绕序，硬件背面剔除 100% 零翻面。 */
   private void emitSolidTriOutward(
      BufferBuilder buf,
      float x0, float y0, float z0, float u0, float v0,
      float x1, float y1, float z1, float u1, float v1,
      float x2, float y2, float z2, float u2, float v2,
      float r, float g, float b, float a,
      float nx, float ny, float nz,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      float ax = x1 - x0, ay = y1 - y0, az = z1 - z0;
      float bx = x2 - x0, by = y2 - y0, bz = z2 - z0;
      float gnx = ay * bz - az * by;
      float gny = az * bx - ax * bz;
      float gnz = ax * by - ay * bx;
      boolean flip = (gnx * nx + gny * ny + gnz * nz) < 0.0F;

      float cr = Mth.clamp(r, 0.0F, 1.0F);
      float cg = Mth.clamp(g * 0.5F, 0.0F, 1.0F);
      float cb = Mth.clamp(b, 0.0F, 1.0F);
      float ca = Mth.clamp(a, 0.0F, 1.0F);

      if (!flip) {
         buf.vertex(x0, y0, z0).color(cr, cg, cb, ca).uv(u0, v0).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
         buf.vertex(x1, y1, z1).color(cr, cg, cb, ca).uv(u1, v1).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
         buf.vertex(x2, y2, z2).color(cr, cg, cb, ca).uv(u2, v2).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
      } else {
         buf.vertex(x0, y0, z0).color(cr, cg, cb, ca).uv(u0, v0).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
         buf.vertex(x2, y2, z2).color(cr, cg, cb, ca).uv(u2, v2).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
         buf.vertex(x1, y1, z1).color(cr, cg, cb, ca).uv(u1, v1).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx, ny, nz).endVertex();
      }
      this.solidVerts += 3;
   }

   private void emitGlassTri(
      float x0, float y0, float z0, float u0, float v0, float nx0, float ny0, float nz0,
      float x1, float y1, float z1, float u1, float v1, float nx1, float ny1, float nz1,
      float x2, float y2, float z2, float u2, float v2, float nx2, float ny2, float nz2,
      float r, float g, float b, float a,
      int uv1x, int uv1y, int uv2x, int uv2y
   ) {
      float cr = Mth.clamp(r, 0.0F, 1.0F);
      float cg = Mth.clamp(g * 0.5F, 0.0F, 1.0F);
      float cb = Mth.clamp(b, 0.0F, 1.0F);
      float ca = Mth.clamp(a, 0.0F, 1.0F);
      this.glassBuilder.vertex(x0, y0, z0).color(cr, cg, cb, ca).uv(u0, v0).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx0, ny0, nz0).endVertex();
      this.glassBuilder.vertex(x1, y1, z1).color(cr, cg, cb, ca).uv(u1, v1).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx1, ny1, nz1).endVertex();
      this.glassBuilder.vertex(x2, y2, z2).color(cr, cg, cb, ca).uv(u2, v2).overlayCoords(uv1x, uv1y).uv2(uv2x, uv2y).normal(nx2, ny2, nz2).endVertex();
      this.glassVerts += 3;
   }

   private void ringPointBodyLocal(Matrix3f rot, float cosA, float sinA, float r, float z, float centerUp, float centerBack, Vector3f out) {
      out.set(cosA * r, sinA * r, z);
      rot.transform(out);
      out.y += centerUp;
      out.z += centerBack;
   }

   private void ringPointRel(
      Matrix3f rot, float cosA, float sinA, float r, float z, float centerUp, float centerBack,
      double baseRelX, double baseRelY, double baseRelZ,
      float leftX, float leftZ, float backX, float backZ,
      Vector3f outRel
   ) {
      outRel.set(cosA * r, sinA * r, z);
      rot.transform(outRel);
      float lx = outRel.x;
      float ly = outRel.y + centerUp;
      float lz = outRel.z + centerBack;
      outRel.set(
         (float)(baseRelX + lx * leftX + lz * backX),
         (float)(baseRelY + ly),
         (float)(baseRelZ + lx * leftZ + lz * backZ)
      );
   }

   /** 结束构网并单次上传三份紧凑动态 VBO。 */
   public boolean uploadFrame() {
      if (!this.building) {
         return false;
      }
      this.building = false;
      boolean any = false;
      this.solidVbo = uploadOne(this.solidBuilder, this.solidVbo, this.solidVerts);
      if (this.solidVerts > 0 && this.solidVbo != null) {
         any = true;
      }
      this.glassVbo = uploadOne(this.glassBuilder, this.glassVbo, this.glassVerts);
      if (this.glassVerts > 0 && this.glassVbo != null) {
         any = true;
      }
      this.crystalVbo = uploadOne(this.crystalBuilder, this.crystalVbo, this.crystalVerts);
      if (this.crystalVerts > 0 && this.crystalVbo != null) {
         any = true;
      }
      return any;
   }

   @Nullable
   private static VertexBuffer uploadOne(BufferBuilder builder, @Nullable VertexBuffer vbo, int verts) {
      BufferBuilder.RenderedBuffer rb = builder.endOrDiscardIfEmpty();
      if (rb == null || verts <= 0) {
         if (rb != null) {
            rb.release();
         }
         return vbo;
      }
      if (vbo == null) {
         vbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
      }
      vbo.bind();
      vbo.upload(rb);
      VertexBuffer.unbind();
      return vbo;
   }

   @Nullable
   public VertexBuffer solidVbo() {
      return this.solidVerts > 0 ? this.solidVbo : null;
   }

   @Nullable
   public VertexBuffer glassVbo() {
      return this.glassVerts > 0 ? this.glassVbo : null;
   }

   @Nullable
   public VertexBuffer crystalVbo() {
      return this.crystalVerts > 0 ? this.crystalVbo : null;
   }

   public int totalVertexCount() {
      return this.solidVerts + this.glassVerts + this.crystalVerts;
   }

   public void destroy() {
      if (this.building) {
         discardQuiet(this.solidBuilder);
         discardQuiet(this.glassBuilder);
         discardQuiet(this.crystalBuilder);
         this.building = false;
      }
      if (RenderSystem.isOnRenderThread()) {
         if (this.solidVbo != null) {
            this.solidVbo.close();
            this.solidVbo = null;
         }
         if (this.glassVbo != null) {
            this.glassVbo.close();
            this.glassVbo = null;
         }
         if (this.crystalVbo != null) {
            this.crystalVbo.close();
            this.crystalVbo = null;
         }
      }
      this.solidVerts = 0;
      this.glassVerts = 0;
      this.crystalVerts = 0;
   }

   private static void discardQuiet(BufferBuilder builder) {
      if (builder.building()) {
         BufferBuilder.RenderedBuffer stray = builder.endOrDiscardIfEmpty();
         if (stray != null) {
            stray.release();
         }
      }
   }

   private static int packUnit16(float value01) {
      return Mth.clamp(Math.round(value01 * 30000.0F), 0, 30000);
   }
}
