package QWQ.QingYi.annihilationblade.annihilation_blade.render.presence;

import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import com.mojang.blaze3d.vertex.BufferBuilder;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * 湮灭之刃「断界神明环 · 螺旋错位立体破笼」巨构组装器（Step T2.5 深化神明环意象升级）。
 * <p>
 * 保留宏大圆润的「神明背轮」核心图腾（直径 ~3.3m），彻底根治单平面纸板感与闭合圆笼压迫：
 * <ol>
 *   <li><b>前后螺旋错切双半神环</b>：将整座神明大环沿裂口斜轴硬生生劈为前后错开 {@code 0.48m} 的两半圣穹——
 *       前半冠穹右主环居中景（{@code back = 0.96m}），后半渊翼左承环退至深景（{@code back = 1.44m}，半径微扩 {@code +10cm}），
 *       每半环自带 3D 螺旋弓曲（两端柔雅后展），正俯视与纯侧视均呈现深邃交错的空间星仪纵深；</li>
 *   <li><b>永不倒转的圣冠位势</b>：两半重型神构主环锚定在最佳神明冠穹方位，仅随呼吸/转身做 {@code ±11°} 威严微摆与拔刀螺旋错剪，
 *       底部永远留出 {@code 126°} 超宽开放穹门，绝不再倒扣成脚底牢笼；</li>
 *   <li><b>神明仪轨雕塑深化</b>：冠顶脊峰微隆、{@code 6.8cm} 宽通透镂空双轨、斜向结构肋桥、中央悬浮能丝，
 *       并在镂空槽分度点镶嵌 5 枚双切面立体悬浮「星标菱晶」，随脉冲掠过逐颗燃亮星芒；</li>
 *   <li><b>外稳内旋的永恒法轮动感</b>：取消贴背近裂口杂线，在前后两半神环正中夹层（{@code back = 1.20m}）设置 3 段持续逆旋的
 *       同轴纤锐神构星轨，搭配深景反倾副弧与沿轨飞驰的小碎晶，赋予静中奔涌的宇宙法则张力。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusPresenceHaloBuilder {
   // ── 前半神明环：冠穹右主环（精炼紧致 2.3m 神明轮尺度，中景层护佑肩背与裂口，环外 6 片主碎镜自由舒展！） ──
   static final float FRONT_CENTER_L = -0.02F;
   static final float FRONT_CENTER_U = 1.46F;
   static final float FRONT_CENTER_B = 0.94F;
   static final float FRONT_RX = 1.14F;
   static final float FRONT_RY = 1.06F;
   static final float FRONT_ROT_X = -0.21F; // 微仰迎向第三人称俯拍，俯视不压扁
   static final float FRONT_ROT_Y = -0.05F; // 极轻斜势，杜绝端头前倾怼背
   static final float FRONT_ROT_Z = -0.05F;
   static final float FRONT_ARCH_Z = +0.11F;

   // ── 后半神明环：渊翼左承环（深景层，与前半环错开 +0.42m 纵深与 +8cm 错位张力，底端稳悬腰际绝不拖地！） ──
   static final float REAR_CENTER_L = +0.06F;
   static final float REAR_CENTER_U = 1.46F;
   static final float REAR_CENTER_B = 1.36F;
   static final float REAR_RX = 1.22F;
   static final float REAR_RY = 1.12F;
   static final float REAR_ROT_X = -0.17F;
   static final float REAR_ROT_Y = +0.11F;
   static final float REAR_ROT_Z = -0.04F;
   static final float REAR_ARCH_Z = +0.095F;

   // ── 中夹层持续逆旋同轴神构细星轨（置于两半神环正中 1.15m 夹层，承担永恒流转感且完全不堵裂口） ──
   static final float ASTRO_CENTER_L = +0.02F;
   static final float ASTRO_CENTER_U = 1.44F;
   static final float ASTRO_CENTER_B = 1.15F;
   static final float ASTRO_RX = 0.96F;
   static final float ASTRO_RY = 0.88F;
   static final float ASTRO_ROT_X = -0.18F;
   static final float ASTRO_ROT_Y = +0.03F;
   static final float ASTRO_ROT_Z = -0.04F;

   // ── 深景反倾远景空间副弧（衔接紧致神明环与环外大碎镜群的 1.54m 深景空间过渡弧） ──
   static final float CROSS_CENTER_L = -0.08F;
   static final float CROSS_CENTER_U = 1.56F;
   static final float CROSS_CENTER_B = 1.54F;
   static final float CROSS_RX = 1.38F;
   static final float CROSS_RY = 1.12F;
   static final float CROSS_ROT_X = +0.25F;
   static final float CROSS_ROT_Y = +0.34F;
   static final float CROSS_ROT_Z = +0.34F;

   // 两半螺旋错位神明主弧规格：{startDeg, spanDeg, armorPeakW, armorHalfThick, railHalfW, slotGap, steps, u0, u1, isFrontPrimary}
   private static final float[][] SOVEREIGN_ARCS = new float[][]{
      // 半环 0（前半冠穹右主环）：左上断口 56° → 正头顶尊位 90° → 右肩高穹 → 右下 188° 45° 斩裂断口
      {  56.0F, 132.0F, 0.058F, 0.032F, 0.017F, 0.056F, 34, 0.00F, 0.50F, 1.0F },
      // 半环 1（后半渊翼左承环）：左腰外侧 324° 起锋 → 左肩外侧 0° → 左上高空 50° 断层错切口（底部敞开 136° 绝不拖地！）
      { 324.0F,  86.0F, 0.050F, 0.028F, 0.015F, 0.050F, 24, 0.56F, 0.94F, 0.0F }
   };

   // 镂空槽中央 5 枚神构悬浮「星标菱晶节点」：{halfIdx(0=前,1=后), angDeg, radialLen, tangLen, halfThick, uGlobal, arcIdx}
   private static final float[][] HALO_STAR_NODES = new float[][]{
      { 0,  90.0F, 0.086F, 0.038F, 0.028F, 0.13F, 10 }, // 正头顶尊位「极星圣冠菱晶」（破出双轨，一眼封神！）
      { 0, 136.0F, 0.048F, 0.025F, 0.020F, 0.30F, 11 }, // 右肩外高分度星标
      { 0, 174.0F, 0.042F, 0.022F, 0.018F, 0.44F, 12 }, // 右腰断口前分度星标
      { 1, 356.0F, 0.048F, 0.025F, 0.020F, 0.71F, 13 }, // 左肩外侧深景分度星标
      { 1,  30.0F, 0.044F, 0.023F, 0.018F, 0.86F, 14 }  // 左上断层前分度星标
   };

   // 45° 斩裂断口顺螺旋崩离的 3 块阶梯残块：{halfIdx, baseDeg, spanDeg, radialOutBias, zShift, halfW, halfThick, uGlobal, arcIdx}
   private static final float[][] FRACTURED_BLOCKS = new float[][]{
      { 0, 194.0F, 8.5F, +0.022F, +0.028F, 0.040F, 0.023F, 0.52F, 2 }, // 前半环右下断口第 1 崩块
      { 0, 207.5F, 5.8F, +0.056F, +0.062F, 0.026F, 0.017F, 0.55F, 3 }, // 前半环右下断口第 2 远崩块
      { 1,  51.5F, 7.0F, -0.018F, -0.125F, 0.033F, 0.020F, 0.96F, 4 }  // 左上两半环 0.42m 断层夹缝铆块
   };

   // 外脊顺切线后掠式蓝曜水晶刃翼（各自精确焊合前半环/后半环的 3D 螺旋曲面！）
   // {halfIdx, angDeg, lenOut, baseHalfArcRad, halfThick, sweepTangentDir, seed, shardIdx}
   private static final float[][] CRYSTAL_BLADE_FINS = new float[][]{
      { 0, 148.0F, 0.205F, 0.165F, 0.019F, -1.26F, 0.14F,  8 }, // 前半环右肩旗舰后掠晶刀翼
      { 0, 108.0F, 0.148F, 0.128F, 0.015F, -1.16F, 0.37F,  9 }, // 前半环冠顶偏右流线晶刃翼
      { 1, 356.0F, 0.188F, 0.152F, 0.017F, +1.22F, 0.62F, 10 }, // 后半环左肩外侧承托后掠晶刀翼
      { 1,  26.0F, 0.135F, 0.118F, 0.014F, +1.12F, 0.84F, 11 }  // 后半环左上高空收锋流线晶刀翼
   };

   // 中夹层持续缓慢逆旋的同轴神构细星轨（2 段平衡冷靛流光星弧，彻底告别底部零碎灰线）
   private static final float[][] ASTROLABE_SUB_ARCS = new float[][]{
      {  18.0F, 66.0F, 0.005F, 0.019F, 0.007F, 18, 0.05F, 0.34F },
      { 196.0F, 56.0F, 0.005F, 0.018F, 0.007F, 16, 0.54F, 0.80F }
   };

   // 深景反倾空间副弧（1 段宏大斜掠深景弧，极简干净拉出最终远景纵深）
   private static final float[][] CROSS_SUB_ARCS = new float[][]{
      {  28.0F, 76.0F, 0.006F, 0.020F, 0.008F, 20, 0.10F, 0.46F }
   };

   private final Matrix3f rot = new Matrix3f();
   private final Vector3f tmpV0 = new Vector3f();
   private final Vector3f tmpV1 = new Vector3f();
   private final Vector3f tmpN = new Vector3f();

   /** 统一的 3D 螺旋弓曲偏移：中段昂扬向前、两端柔雅向后退让，彻底告别俯视扁平直线！ */
   static float evalHelicalZ(float frac, float archAmp) {
      float d = 2.0F * frac - 1.0F;
      return archAmp * d * d;
   }

   /** 根据半环索引（0=前半冠穹右环, 1=后半渊翼左环）装配对应的三维空间坐标系。 */
   private void setHalfRotation(int halfIdx, float shearTilt) {
      if (halfIdx == 0) {
         this.rot.identity().rotateX(FRONT_ROT_X).rotateY(FRONT_ROT_Y - shearTilt * 0.04F).rotateZ(FRONT_ROT_Z);
      } else {
         this.rot.identity().rotateX(REAR_ROT_X).rotateY(REAR_ROT_Y + shearTilt * 0.05F).rotateZ(REAR_ROT_Z);
      }
   }

   /** 组装完整的螺旋错位立体神明大断环、悬浮星标菱晶、断层崩离块、外脊蓝曜水晶刃翼与中夹层/深景星轨。 */
   void buildAllRings(
      TerminusPresencePrimitives prims,
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float scale, float alpha, TerminusPresencePhysics phys,
      @Nullable ShadowProxy.PlayerSlot shadowSlot
   ) {
      float tear = phys.unsheatheTearFlash();
      float antic = phys.unsheatheAnticipationStrength();
      float charge = Mth.clamp(phys.chargeSpring.value, 0.0F, 1.0F);
      float combat = Mth.clamp(phys.combatSpring.value, 0.0F, 1.0F);
      float shear = phys.haloShearKick.value;
      // 拔刀暗场顿挫时神明环微内收聚压，撕裂瞬间骤然外张与前后错剪回弹
      float haloScale = scale * (1.0F - 0.042F * antic + 0.072F * tear);
      float shearDepth = (0.06F * charge + 0.16F * shear) * haloScale;

      // ── 1. 两半螺旋错位神明主环（前半 0.96m × 后半 1.44m，锚定冠穹位势永不倒扣！） ──
      for (int s = 0; s < SOVEREIGN_ARCS.length; s++) {
         float[] spec = SOVEREIGN_ARCS[s];
         boolean isFront = spec[9] > 0.5F;
         float cL = isFront ? FRONT_CENTER_L : REAR_CENTER_L;
         float cU = isFront ? FRONT_CENTER_U : REAR_CENTER_U;
         float cB = (isFront ? FRONT_CENTER_B : REAR_CENTER_B) + (isFront ? -shearDepth * 0.35F : +shearDepth);
         float rx = (isFront ? FRONT_RX : REAR_RX) * haloScale;
         float ry = (isFront ? FRONT_RY : REAR_RY) * haloScale;
         float archZ = (isFront ? FRONT_ARCH_Z : REAR_ARCH_Z) * haloScale;
         float sway = phys.mainArcAngle * (isFront ? 1.0F : 0.86F) + (isFront ? +shear * 0.075F : -shear * 0.085F);
         float startRad = (float)Math.toRadians(spec[0]) + sway;
         float spanRad = (float)Math.toRadians(spec[1]);
         float armorW = spec[2] * haloScale;
         float armorT = spec[3] * haloScale;
         float railW = spec[4] * haloScale;
         float slotGap = spec[5] * haloScale * (1.0F + 0.15F * charge + 0.26F * tear);
         int steps = (int)spec[6];

         this.setHalfRotation(s, shear);

         // (a) 外层黑曜蓝钢立体主铠脊（冠顶脊峰加厚 + 3D 螺旋弓曲 + 45° 斩裂断口）
         this.emitOuterArmorSpine(
            prims.orbitCavityBuf, baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            cL, cU, cB, rx, ry, archZ, startRad, spanRad, armorW, armorT, steps, isFront,
            s, 0.96F, spec[7], spec[8], phys.arcPulsePhase, phys.arcIgniteMain, alpha
         );

         // (b) 内侧错层悬浮厚晶能量轨（留出 6.8cm 真实镂空槽 + 微前错纵深）
         float innerShift = armorW + slotGap + railW;
         this.emitInnerCrystalRail(
            prims.orbitCavityBuf, baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            cL, cU, cB, rx - innerShift, ry - innerShift * 0.88F, +0.024F * haloScale, archZ,
            startRad + spanRad * 0.035F, spanRad * 0.925F, railW, armorT * 0.44F, Math.max(18, steps - 6),
            s, 0.96F, spec[7], spec[8], phys.arcPulsePhase, phys.arcIgniteMain + charge * 0.25F, alpha * 0.98F
         );

         // (c) 镂空槽精密斜向结构肋桥
         int bridgeCount = isFront ? 5 : 3;
         for (int b = 0; b < bridgeCount; b++) {
            float bf = (b + 0.55F) / (bridgeCount + 0.15F);
            float bAng = startRad + bf * spanRad;
            float uGlob = Mth.lerp(bf, spec[7], spec[8]);
            float bArchZ = evalHelicalZ(bf, archZ);
            this.emitHollowSlotBridge(
               prims.orbitCavityBuf, baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
               cL, cU, cB, rx, ry, bAng, bArchZ, innerShift - railW * 0.45F, armorW * 0.45F,
               0.024F * haloScale, 0.015F * haloScale, 0.013F * haloScale,
               s, uGlob, phys.arcPulsePhase, phys.arcIgniteMain, alpha
            );
         }

         // (d) 镂空槽中央悬浮流光能量导丝
         float midShift = armorW + slotGap * 0.50F;
         this.emitHollowEnergyWire(
            prims.orbitCavityBuf, baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            cL, cU, cB, rx - midShift, ry - midShift * 0.88F, +0.010F * haloScale, archZ,
            startRad + spanRad * 0.055F, spanRad * 0.89F, 0.0055F * haloScale, Math.max(16, steps - 10),
            s, spec[7], spec[8], phys.arcPulsePhase, phys.arcIgniteMain + 0.25F * charge + 0.65F * tear, alpha * 0.92F
         );
      }

      // ── 2. 镂空槽 5 枚神构悬浮「星标菱晶节点」（深化神明光轮神圣仪轨辨识度！） ──
      for (int n = 0; n < HALO_STAR_NODES.length; n++) {
         float[] sn = HALO_STAR_NODES[n];
         int hIdx = (int)sn[0];
         boolean isFront = hIdx == 0;
         float[] arcSpec = SOVEREIGN_ARCS[hIdx];
         float cL = isFront ? FRONT_CENTER_L : REAR_CENTER_L;
         float cU = isFront ? FRONT_CENTER_U : REAR_CENTER_U;
         float cB = (isFront ? FRONT_CENTER_B : REAR_CENTER_B) + (isFront ? -shearDepth * 0.35F : +shearDepth);
         float rx = (isFront ? FRONT_RX : REAR_RX) * haloScale;
         float ry = (isFront ? FRONT_RY : REAR_RY) * haloScale;
         float archZ = (isFront ? FRONT_ARCH_Z : REAR_ARCH_Z) * haloScale;
         float sway = phys.mainArcAngle * (isFront ? 1.0F : 0.86F) + (isFront ? +shear * 0.075F : -shear * 0.085F);
         float relDeg = sn[1] - arcSpec[0];
         if (relDeg < 0.0F) relDeg += 360.0F;
         float frac = Mth.clamp(relDeg / arcSpec[1], 0.0F, 1.0F);
         float ang = (float)Math.toRadians(sn[1]) + sway;
         float slotGap = arcSpec[5] * haloScale * (1.0F + 0.15F * charge + 0.26F * tear);
         float midShift = arcSpec[2] * haloScale + slotGap * 0.50F;
         float zNode = evalHelicalZ(frac, archZ) + 0.014F * haloScale;

         this.setHalfRotation(hIdx, shear);
         this.emitHaloStarNode(
            prims.orbitCavityBuf, baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            cL, cU, cB, rx - midShift, ry - midShift * 0.88F, zNode, ang,
            sn[2] * haloScale, sn[3] * haloScale, sn[4] * haloScale,
            (int)sn[6], sn[5], phys.arcPulsePhase, phys.arcIgniteMain + 0.30F * charge + 0.70F * tear, alpha
         );
      }

      // ── 3. 45° 断口与前后断层夹缝阶梯崩离残块（各自严密贴合所属半环坐标系！） ──
      float breakOpen = 0.05F * charge + 0.16F * tear;
      for (int k = 0; k < FRACTURED_BLOCKS.length; k++) {
         float[] fb = FRACTURED_BLOCKS[k];
         int hIdx = (int)fb[0];
         boolean isFront = hIdx == 0;
         float cL = isFront ? FRONT_CENTER_L : REAR_CENTER_L;
         float cU = isFront ? FRONT_CENTER_U : REAR_CENTER_U;
         float cB = (isFront ? FRONT_CENTER_B : REAR_CENTER_B) + (isFront ? -shearDepth * 0.35F : +shearDepth);
         float rx = (isFront ? FRONT_RX : REAR_RX) * haloScale;
         float ry = (isFront ? FRONT_RY : REAR_RY) * haloScale;
         float archZ = (isFront ? FRONT_ARCH_Z : REAR_ARCH_Z) * haloScale;
         float sway = phys.mainArcAngle * (isFront ? 1.0F : 0.86F) + (isFront ? +shear * 0.075F : -shear * 0.085F);
         float bAng = (float)Math.toRadians(fb[1]) + sway + (isFront ? breakOpen * 0.42F : -breakOpen * 0.32F);
         float bSpan = (float)Math.toRadians(fb[2]);
         float rOut = (fb[3] + breakOpen * 0.38F) * haloScale;
         float zOff = (fb[4] + evalHelicalZ(1.0F, archZ) + Mth.sin(phys.simTimeSec * 1.4F + k * 2.1F) * 0.012F) * haloScale;

         this.setHalfRotation(hIdx, shear);
         this.emitFracturedArmorBlock(
            prims.orbitCavityBuf, baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            cL, cU, cB, rx + rOut, ry + rOut * 0.86F, zOff,
            bAng, bSpan, fb[5] * haloScale, fb[6] * haloScale,
            (int)fb[8], fb[7], phys.arcPulsePhase, phys.arcIgniteMain + 0.35F * tear, alpha
         );
      }

      // ── 4. 外脊后掠式蓝曜水晶刃翼（各自精确焊合前半环/后半环的 3D 螺旋外沿） ──
      for (int f = 0; f < CRYSTAL_BLADE_FINS.length; f++) {
         float[] fin = CRYSTAL_BLADE_FINS[f];
         int hIdx = (int)fin[0];
         boolean isFront = hIdx == 0;
         float[] arcSpec = SOVEREIGN_ARCS[hIdx];
         float cL = isFront ? FRONT_CENTER_L : REAR_CENTER_L;
         float cU = isFront ? FRONT_CENTER_U : REAR_CENTER_U;
         float cB = (isFront ? FRONT_CENTER_B : REAR_CENTER_B) + (isFront ? -shearDepth * 0.35F : +shearDepth);
         float rx = (isFront ? FRONT_RX : REAR_RX) * haloScale;
         float ry = (isFront ? FRONT_RY : REAR_RY) * haloScale;
         float archZ = (isFront ? FRONT_ARCH_Z : REAR_ARCH_Z) * haloScale;
         float sway = phys.mainArcAngle * (isFront ? 1.0F : 0.86F) + (isFront ? +shear * 0.075F : -shear * 0.085F);
         float relDeg = fin[1] - arcSpec[0];
         if (relDeg < 0.0F) relDeg += 360.0F;
         float frac = Mth.clamp(relDeg / arcSpec[1], 0.0F, 1.0F);
         float fAng = (float)Math.toRadians(fin[1]) + sway;
         float zFin = evalHelicalZ(frac, archZ);

         this.setHalfRotation(hIdx, shear);
         this.emitCrystalBladeFin(
            prims.shardBuf, baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            cL, cU, cB, rx + 0.038F * haloScale, ry + 0.034F * haloScale, zFin,
            fAng, fin[2] * haloScale, fin[3], fin[4] * haloScale, fin[5],
            fin[6], (int)fin[7], Mth.clamp(0.45F + 0.35F * combat + 0.40F * tear, 0.0F, 1.0F),
            1.25F + 0.85F * combat + 1.15F * tear, alpha
         );
         prims.hasShards = true;
      }

      if (shadowSlot != null) {
         this.recordHeroHaloShadow(shadowSlot, haloScale, phys.mainArcAngle, shear, shearDepth);
      }
      prims.hasOrbitCavity = true;

      // ── 5. 中夹层（1.20m）持续逆旋同轴神构细星轨（赋予神环永不停歇的法轮运转感） ──
      this.rot.identity().rotateX(ASTRO_ROT_X).rotateY(ASTRO_ROT_Y).rotateZ(ASTRO_ROT_Z);
      for (int s = 0; s < ASTROLABE_SUB_ARCS.length; s++) {
         float[] seg = ASTROLABE_SUB_ARCS[s];
         prims.emitVariableArcSegment(
            baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            ASTRO_CENTER_L, ASTRO_CENTER_U, ASTRO_CENTER_B,
            this.rot, ASTRO_RX * haloScale, ASTRO_RY * haloScale,
            (float)Math.toRadians(seg[0]) + phys.innerArcAngle, (float)Math.toRadians(seg[1]),
            seg[2] * scale, seg[3] * scale, seg[4] * scale,
            TerminusPresencePrimitives.ARC_PROFILE_TAPERED, (int)seg[5],
            5 + s, 0.58F, seg[6], seg[7], (phys.arcPulsePhase + 0.32F) % 1.0F, phys.arcIgniteInner, alpha * 0.92F
         );
      }

      // ── 6. 深景（1.64m）反倾远景空间副弧（拉开俯视与侧视的最终远景纵深） ──
      this.rot.identity().rotateX(CROSS_ROT_X).rotateY(CROSS_ROT_Y).rotateZ(CROSS_ROT_Z);
      for (int s = 0; s < CROSS_SUB_ARCS.length; s++) {
         float[] seg = CROSS_SUB_ARCS[s];
         prims.emitVariableArcSegment(
            baseX, baseY, baseZ, leftX, leftZ, backX, backZ,
            CROSS_CENTER_L, CROSS_CENTER_U, CROSS_CENTER_B,
            this.rot, CROSS_RX * scale, CROSS_RY * scale,
            (float)Math.toRadians(seg[0]) + phys.crossArcAngle, (float)Math.toRadians(seg[1]),
            seg[2] * scale, seg[3] * scale, seg[4] * scale,
            TerminusPresencePrimitives.ARC_PROFILE_TAPERED, (int)seg[5],
            8 + s, 0.56F, seg[6], seg[7], phys.arcPulsePhaseCross, phys.arcIgniteCross, alpha * 0.86F
         );
      }
   }

   /**
    * 外层黑曜蓝钢立体主铠脊：8 顶点厚壁梯形倒角截面 + 3D 螺旋弓曲 + 冠顶神脊微隆 + 45° 斜切端帽。
    */
   private void emitOuterArmorSpine(
      BufferBuilder buf,
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float cL, float cU, float cB,
      float rx, float ry, float archZ, float startRad, float spanRad,
      float peakW, float peakT, int steps, boolean isFrontPrimary,
      int arcIdx, float tierCode, float uG0, float uG1,
      float pulsePhase, float ignite, float alpha
   ) {
      int uv1x = TerminusPresencePrimitives.PART_ORBIT_ARC | ((arcIdx & 15) << 4);
      int uv2p = TerminusPresencePrimitives.packUnit16(pulsePhase);
      int uv2t = TerminusPresencePrimitives.packUnit16(tierCode);
      float seed = (arcIdx + 0.23F) / 10.0F;
      float energy = 0.72F + ignite * 1.48F;

      float[] pX = new float[8], pY = new float[8], pZ = new float[8];
      float[] cX = new float[8], cY = new float[8], cZ = new float[8];
      float prevU = 0.0F;

      for (int i = 0; i <= steps; i++) {
         float frac = (float)i / (float)steps;
         float widthScale;
         float thickScale;
         float endShear = 0.0F;
         if (isFrontPrimary) {
            // 冠顶尊位（frac ≈ 0.26，对应正头顶 90°）平滑隆起神冠主脊峰，增强神明背轮威仪！
            float crownBoost = (float)Math.exp(-Math.pow((frac - 0.27F) / 0.14F, 2.0));
            if (frac < 0.14F) {
               float u = frac / 0.14F;
               widthScale = 0.18F + 0.64F * (float)Math.pow(u, 0.72);
               thickScale = 0.38F + 0.50F * u;
            } else if (frac < 0.85F) {
               float u = (frac - 0.14F) / 0.71F;
               widthScale = 0.80F + 0.22F * Mth.sin(u * Mth.PI * 0.90F) + 0.18F * crownBoost;
               thickScale = 0.86F + 0.18F * Mth.sin(u * Mth.PI * 0.90F) + 0.16F * crownBoost;
            } else {
               float u = (frac - 0.85F) / 0.15F;
               widthScale = Mth.lerp(u, 0.92F, 0.84F);
               thickScale = Mth.lerp(u, 0.96F, 0.88F);
               endShear = u * 0.075F;
            }
         } else {
            if (frac < 0.17F) {
               float u = frac / 0.17F;
               widthScale = 0.18F + 0.66F * (float)Math.pow(u, 0.75);
               thickScale = 0.38F + 0.52F * u;
            } else if (frac < 0.86F) {
               float u = (frac - 0.17F) / 0.69F;
               widthScale = 0.84F + 0.18F * Mth.sin(u * Mth.PI);
               thickScale = 0.90F + 0.14F * Mth.sin(u * Mth.PI);
            } else {
               float u = (frac - 0.86F) / 0.14F;
               widthScale = Mth.lerp(u, 0.88F, 0.80F);
               thickScale = Mth.lerp(u, 0.92F, 0.82F);
               endShear = u * 0.068F;
            }
         }

         float cw = peakW * widthScale;
         float ct = peakT * thickScale;
         float zArch = evalHelicalZ(frac, archZ);
         float ang = startRad + frac * spanRad;
         float ca = Mth.cos(ang), sa = Mth.sin(ang);
         float ox = ca / rx, oy = sa / ry;
         float ol = Mth.sqrt(ox * ox + oy * oy);
         ox /= ol; oy /= ol;
         float tx = -sa * rx, ty = ca * ry;
         float tl = Math.max(1.0E-4F, Mth.sqrt(tx * tx + ty * ty));
         tx /= tl; ty /= tl;

         float sh = endShear * cw * 11.0F;
         float[] rOff = new float[]{
            +cw * 1.06F, +cw * 0.62F, -cw * 0.20F, -cw * 0.92F,
            -cw * 0.92F, -cw * 0.20F, +cw * 0.62F, +cw * 0.96F
         };
         float[] zOff = new float[]{
            zArch + ct * 0.12F, zArch + ct * 0.96F, zArch + ct * 1.00F, zArch + ct * 0.64F,
            zArch - ct * 0.64F, zArch - ct * 1.00F, zArch - ct * 0.96F, zArch - ct * 0.12F
         };
         float[] tOff = new float[]{
            +sh, +sh * 0.72F, +sh * 0.10F, -sh * 0.55F,
            -sh * 0.55F, +sh * 0.10F, +sh * 0.72F, +sh * 0.95F
         };

         for (int v = 0; v < 8; v++) {
            float lx = ca * rx + ox * rOff[v] + tx * tOff[v];
            float ly = sa * ry + oy * rOff[v] + ty * tOff[v];
            cX[v] = TerminusPresencePrimitives.transformArcPointX(this.rot, lx, ly, zOff[v], cL, cB, baseX, leftX, backX);
            cY[v] = TerminusPresencePrimitives.transformArcPointY(this.rot, lx, ly, zOff[v], cU, baseY);
            cZ[v] = TerminusPresencePrimitives.transformArcPointZ(this.rot, lx, ly, zOff[v], cL, cB, baseZ, leftZ, backZ);
         }

         float uGlob = Mth.lerp(frac, uG0, uG1);
         if (i > 0) {
            float ma = startRad + (frac - 0.5F / steps) * spanRad;
            float mox = Mth.cos(ma) / rx, moy = Mth.sin(ma) / ry;
            float mol = Mth.sqrt(mox * mox + moy * moy);
            mox /= mol; moy /= mol;

            int yp = TerminusPresencePrimitives.packUnit16(prevU);
            int yc = TerminusPresencePrimitives.packUnit16(uGlob);
            float pf = frac - 1.0F / steps;

            float[] vc = new float[]{ 1.00F, 0.80F, 0.38F, 0.08F, 0.08F, 0.38F, 0.80F, 1.00F };
            float[] role = new float[]{ 0.84F, 0.95F, 0.84F, 0.76F, 0.84F, 0.95F, 0.84F, 0.88F };
            float[][] fn = new float[][]{
               { +mox * 0.65F, +moy * 0.65F, +0.76F },
               { +mox * 0.06F, +moy * 0.06F, +0.99F },
               { -mox * 0.42F, -moy * 0.42F, +0.90F },
               { -mox * 1.00F, -moy * 1.00F,  0.00F },
               { -mox * 0.42F, -moy * 0.42F, -0.90F },
               { +mox * 0.06F, +moy * 0.06F, -0.99F },
               { +mox * 0.65F, +moy * 0.65F, -0.76F },
               { +mox * 1.00F, +moy * 1.00F,  0.00F }
            };

            for (int f = 0; f < 8; f++) {
               int nf = (f + 1) & 7;
               TerminusPresencePrimitives.transformWorldNormal(this.rot, fn[f][0], fn[f][1], fn[f][2], leftX, leftZ, backX, backZ, this.tmpN);
               TerminusPresencePrimitives.emitQuadOutward(buf,
                  pX[f], pY[f], pZ[f], pf, vc[f], yp,
                  pX[nf], pY[nf], pZ[nf], pf, vc[nf], yp,
                  cX[nf], cY[nf], cZ[nf], frac, vc[nf], yc,
                  cX[f], cY[f], cZ[f], frac, vc[f], yc,
                  this.tmpN.x, this.tmpN.y, this.tmpN.z,
                  seed, role[f], energy, alpha, uv1x, uv2p, uv2t
               );
            }
         }

         if (i == 0 || i == steps) {
            float sg = (i == 0) ? -1.0F : 1.0F;
            TerminusPresencePrimitives.transformWorldNormal(this.rot, tx * sg, ty * sg, 0.0F, leftX, leftZ, backX, backZ, this.tmpN);
            int yc = TerminusPresencePrimitives.packUnit16(uGlob);
            float uc = (i == 0) ? 0.0F : 1.0F;
            int[][] capTris = new int[][]{{0, 1, 7}, {1, 6, 7}, {1, 2, 6}, {2, 5, 6}, {2, 3, 5}, {3, 4, 5}};
            for (int[] tri : capTris) {
               TerminusPresencePrimitives.emitTriOutwardPerVertexMeta(buf,
                  cX[tri[0]], cY[tri[0]], cZ[tri[0]], uc, 0.94F, yc, uv2p,
                  cX[tri[1]], cY[tri[1]], cZ[tri[1]], uc, 0.94F, yc, uv2p,
                  cX[tri[2]], cY[tri[2]], cZ[tri[2]], uc, 0.94F, yc, uv2p,
                  this.tmpN.x, this.tmpN.y, this.tmpN.z,
                  seed, 0.88F, energy * 1.38F, alpha, uv1x, uv2t
               );
            }
         }

         System.arraycopy(cX, 0, pX, 0, 8);
         System.arraycopy(cY, 0, pY, 0, 8);
         System.arraycopy(cZ, 0, pZ, 0, 8);
         prevU = uGlob;
      }
   }

   /** 内侧错层悬浮厚晶能量轨（严格跟随 3D 螺旋弓曲）。 */
   private void emitInnerCrystalRail(
      BufferBuilder buf,
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float cL, float cU, float cB,
      float rx, float ry, float zShift, float archZ,
      float startRad, float spanRad, float halfW, float halfT, int steps,
      int arcIdx, float tierCode, float uG0, float uG1,
      float pulsePhase, float ignite, float alpha
   ) {
      int uv1x = TerminusPresencePrimitives.PART_ORBIT_ARC | (((arcIdx + 8) & 15) << 4);
      int uv2p = TerminusPresencePrimitives.packUnit16(pulsePhase);
      int uv2t = TerminusPresencePrimitives.packUnit16(tierCode);
      float seed = (arcIdx + 0.61F) / 10.0F;
      float energy = 0.92F + ignite * 1.55F;

      float[] pX = new float[4], pY = new float[4], pZ = new float[4];
      float[] cX = new float[4], cY = new float[4], cZ = new float[4];
      float prevU = 0.0F;

      for (int i = 0; i <= steps; i++) {
         float frac = (float)i / (float)steps;
         float tip = Math.min(Math.min(1.0F, frac / 0.14F), Math.min(1.0F, (1.0F - frac) / 0.12F));
         float cw = halfW * (0.22F + 0.78F * tip);
         float ct = halfT * (0.26F + 0.74F * tip);
         float zBase = zShift + evalHelicalZ(0.035F + frac * 0.925F, archZ);
         float ang = startRad + frac * spanRad;
         float ca = Mth.cos(ang), sa = Mth.sin(ang);
         float ox = ca / rx, oy = sa / ry;
         float ol = Mth.sqrt(ox * ox + oy * oy);
         ox /= ol; oy /= ol;

         float[] rOff = new float[]{ +cw, 0.0F, -cw, 0.0F };
         float[] zOff = new float[]{ zBase, zBase + ct, zBase, zBase - ct };
         for (int v = 0; v < 4; v++) {
            float lx = ca * rx + ox * rOff[v];
            float ly = sa * ry + oy * rOff[v];
            cX[v] = TerminusPresencePrimitives.transformArcPointX(this.rot, lx, ly, zOff[v], cL, cB, baseX, leftX, backX);
            cY[v] = TerminusPresencePrimitives.transformArcPointY(this.rot, lx, ly, zOff[v], cU, baseY);
            cZ[v] = TerminusPresencePrimitives.transformArcPointZ(this.rot, lx, ly, zOff[v], cL, cB, baseZ, leftZ, backZ);
         }

         float uGlob = Mth.lerp(frac, uG0, uG1);
         if (i > 0) {
            float ma = startRad + (frac - 0.5F / steps) * spanRad;
            float mox = Mth.cos(ma) / rx, moy = Mth.sin(ma) / ry;
            float mol = Mth.sqrt(mox * mox + moy * moy);
            mox /= mol; moy /= mol;
            int yp = TerminusPresencePrimitives.packUnit16(prevU);
            int yc = TerminusPresencePrimitives.packUnit16(uGlob);
            float pf = frac - 1.0F / steps;
            float[] vc = new float[]{ 0.96F, 0.55F, 0.14F, 0.55F };
            float[][] fn = new float[][]{
               { +mox * 0.68F, +moy * 0.68F, +0.73F },
               { -mox * 0.68F, -moy * 0.68F, +0.73F },
               { -mox * 0.68F, -moy * 0.68F, -0.73F },
               { +mox * 0.68F, +moy * 0.68F, -0.73F }
            };
            for (int f = 0; f < 4; f++) {
               int nf = (f + 1) & 3;
               TerminusPresencePrimitives.transformWorldNormal(this.rot, fn[f][0], fn[f][1], fn[f][2], leftX, leftZ, backX, backZ, this.tmpN);
               TerminusPresencePrimitives.emitQuadOutward(buf,
                  pX[f], pY[f], pZ[f], pf, vc[f], yp,
                  pX[nf], pY[nf], pZ[nf], pf, vc[nf], yp,
                  cX[nf], cY[nf], cZ[nf], frac, vc[nf], yc,
                  cX[f], cY[f], cZ[f], frac, vc[f], yc,
                  this.tmpN.x, this.tmpN.y, this.tmpN.z,
                  seed, 0.62F, energy, alpha, uv1x, uv2p, uv2t
               );
            }
         }
         System.arraycopy(cX, 0, pX, 0, 4);
         System.arraycopy(cY, 0, pY, 0, 4);
         System.arraycopy(cZ, 0, pZ, 0, 4);
         prevU = uGlob;
      }
   }

   /** 镂空槽精密斜向结构肋桥（带螺旋弓曲 Z 偏移）。 */
   private void emitHollowSlotBridge(
      BufferBuilder buf,
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float cL, float cU, float cB,
      float rx, float ry, float ang, float zArch,
      float innerInset, float outerInset, float zInner, float halfTangW, float halfThick,
      int arcIdx, float uGlob, float pulsePhase, float ignite, float alpha
   ) {
      float ca = Mth.cos(ang), sa = Mth.sin(ang);
      float ox = ca / rx, oy = sa / ry;
      float ol = Mth.sqrt(ox * ox + oy * oy);
      ox /= ol; oy /= ol;
      float tx = -oy, ty = ox;

      float rOutX = ca * rx - ox * outerInset + tx * (halfTangW * 0.9F);
      float rOutY = sa * ry - oy * outerInset + ty * (halfTangW * 0.9F);
      float rInX = ca * rx - ox * innerInset - tx * (halfTangW * 0.9F);
      float rInY = sa * ry - oy * innerInset - ty * (halfTangW * 0.9F);

      float[] lx = new float[]{
         rOutX - tx * halfTangW, rOutX + tx * halfTangW, rInX + tx * halfTangW, rInX - tx * halfTangW,
         rOutX - tx * halfTangW, rOutX + tx * halfTangW, rInX + tx * halfTangW, rInX - tx * halfTangW
      };
      float[] ly = new float[]{
         rOutY - ty * halfTangW, rOutY + ty * halfTangW, rInY + ty * halfTangW, rInY - ty * halfTangW,
         rOutY - ty * halfTangW, rOutY + ty * halfTangW, rInY + ty * halfTangW, rInY - ty * halfTangW
      };
      float[] lz = new float[]{
         zArch + halfThick, zArch + halfThick, zArch + zInner + halfThick * 0.72F, zArch + zInner + halfThick * 0.72F,
         zArch - halfThick, zArch - halfThick, zArch + zInner - halfThick * 0.72F, zArch + zInner - halfThick * 0.72F
      };
      float[] wx = new float[8], wy = new float[8], wz = new float[8];
      for (int v = 0; v < 8; v++) {
         wx[v] = TerminusPresencePrimitives.transformArcPointX(this.rot, lx[v], ly[v], lz[v], cL, cB, baseX, leftX, backX);
         wy[v] = TerminusPresencePrimitives.transformArcPointY(this.rot, lx[v], ly[v], lz[v], cU, baseY);
         wz[v] = TerminusPresencePrimitives.transformArcPointZ(this.rot, lx[v], ly[v], lz[v], cL, cB, baseZ, leftZ, backZ);
      }

      int uv1x = TerminusPresencePrimitives.PART_ORBIT_ARC | ((arcIdx & 15) << 4);
      int yc = TerminusPresencePrimitives.packUnit16(uGlob);
      int uv2p = TerminusPresencePrimitives.packUnit16(pulsePhase);
      int uv2t = TerminusPresencePrimitives.packUnit16(0.92F);
      float energy = 0.85F + ignite * 1.40F;

      int[][] quads = new int[][]{{0, 1, 2, 3}, {7, 6, 5, 4}, {1, 5, 6, 2}, {3, 7, 4, 0}};
      float[][] norms = new float[][]{{0, 0, +1}, {0, 0, -1}, {tx, ty, 0}, {-tx, -ty, 0}};
      for (int q = 0; q < 4; q++) {
         int[] idx = quads[q];
         TerminusPresencePrimitives.transformWorldNormal(this.rot, norms[q][0], norms[q][1], norms[q][2], leftX, leftZ, backX, backZ, this.tmpN);
         TerminusPresencePrimitives.emitQuadOutward(buf,
            wx[idx[0]], wy[idx[0]], wz[idx[0]], 0.5F, 0.92F, yc,
            wx[idx[1]], wy[idx[1]], wz[idx[1]], 0.5F, 0.92F, yc,
            wx[idx[2]], wy[idx[2]], wz[idx[2]], 0.5F, 0.18F, yc,
            wx[idx[3]], wy[idx[3]], wz[idx[3]], 0.5F, 0.18F, yc,
            this.tmpN.x, this.tmpN.y, this.tmpN.z,
            0.47F, 0.42F, energy, alpha, uv1x, uv2p, uv2t
         );
      }
   }

   /** 镂空槽中央悬浮流光细能量导丝（严格跟随 3D 螺旋弓曲）。 */
   private void emitHollowEnergyWire(
      BufferBuilder buf,
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float cL, float cU, float cB,
      float rx, float ry, float zShift, float archZ,
      float startRad, float spanRad, float radius, int steps,
      int arcIdx, float uG0, float uG1, float pulsePhase, float ignite, float alpha
   ) {
      int uv1x = TerminusPresencePrimitives.PART_ORBIT_ARC | (((arcIdx + 12) & 15) << 4);
      int uv2p = TerminusPresencePrimitives.packUnit16(pulsePhase);
      int uv2t = TerminusPresencePrimitives.packUnit16(0.92F);
      float energy = 1.05F + ignite * 1.65F;

      float[] pX = new float[4], pY = new float[4], pZ = new float[4];
      float[] cX = new float[4], cY = new float[4], cZ = new float[4];
      float prevU = 0.0F;
      for (int i = 0; i <= steps; i++) {
         float frac = (float)i / (float)steps;
         float zBase = zShift + evalHelicalZ(0.055F + frac * 0.89F, archZ);
         float ang = startRad + frac * spanRad;
         float ca = Mth.cos(ang), sa = Mth.sin(ang);
         float ox = ca / rx, oy = sa / ry;
         float ol = Mth.sqrt(ox * ox + oy * oy);
         ox /= ol; oy /= ol;
         float[] rOff = new float[]{ +radius, 0, -radius, 0 };
         float[] zOff = new float[]{ zBase, zBase + radius, zBase, zBase - radius };
         for (int v = 0; v < 4; v++) {
            float lx = ca * rx + ox * rOff[v], ly = sa * ry + oy * rOff[v];
            cX[v] = TerminusPresencePrimitives.transformArcPointX(this.rot, lx, ly, zOff[v], cL, cB, baseX, leftX, backX);
            cY[v] = TerminusPresencePrimitives.transformArcPointY(this.rot, lx, ly, zOff[v], cU, baseY);
            cZ[v] = TerminusPresencePrimitives.transformArcPointZ(this.rot, lx, ly, zOff[v], cL, cB, baseZ, leftZ, backZ);
         }
         float uGlob = Mth.lerp(frac, uG0, uG1);
         if (i > 0) {
            int yp = TerminusPresencePrimitives.packUnit16(prevU);
            int yc = TerminusPresencePrimitives.packUnit16(uGlob);
            float pf = frac - 1.0F / steps;
            for (int f = 0; f < 4; f++) {
               int nf = (f + 1) & 3;
               TerminusPresencePrimitives.transformWorldNormal(this.rot, (f == 0 || f == 3) ? ox : -ox, (f == 0 || f == 3) ? oy : -oy, (f < 2) ? 0.7F : -0.7F, leftX, leftZ, backX, backZ, this.tmpN);
               TerminusPresencePrimitives.emitQuadOutward(buf,
                  pX[f], pY[f], pZ[f], pf, 0.92F, yp,
                  pX[nf], pY[nf], pZ[nf], pf, 0.92F, yp,
                  cX[nf], cY[nf], cZ[nf], frac, 0.92F, yc,
                  cX[f], cY[f], cZ[f], frac, 0.92F, yc,
                  this.tmpN.x, this.tmpN.y, this.tmpN.z,
                  0.81F, 0.22F, energy, alpha, uv1x, uv2p, uv2t
               );
            }
         }
         System.arraycopy(cX, 0, pX, 0, 4);
         System.arraycopy(cY, 0, pY, 0, 4);
         System.arraycopy(cZ, 0, pZ, 0, 4);
         prevU = uGlob;
      }
   }

   /**
    * 镂空槽神构悬浮「星标菱晶节点」：立体八面体双色宝石星标（向光四棱面取冰青铂银圣辉 0.88，暗背四棱面取深蓝晶 0.62），
    * 随脉冲扫过逐颗爆出克制圣芒，直观深化「神明光轮」的宗教仪轨威压。
    */
   private void emitHaloStarNode(
      BufferBuilder buf,
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float cL, float cU, float cB,
      float rx, float ry, float zNode, float ang,
      float radLen, float tangLen, float halfThick,
      int arcIdx, float uGlob, float pulsePhase, float ignite, float alpha
   ) {
      float ca = Mth.cos(ang), sa = Mth.sin(ang);
      float ox = ca / rx, oy = sa / ry;
      float ol = Mth.sqrt(ox * ox + oy * oy);
      ox /= ol; oy /= ol;
      float tx = -oy, ty = ox;

      float cx = ca * rx, cy = sa * ry;
      // 6 顶点立体拉长八面星菱：{0=+径向外尖, 1=+切向, 2=-径向内尖, 3=-切向, 4=前棱尖, 5=后棱尖}
      float[] lx = new float[]{
         cx + ox * radLen, cx + tx * tangLen, cx - ox * radLen, cx - tx * tangLen, cx, cx
      };
      float[] ly = new float[]{
         cy + oy * radLen, cy + ty * tangLen, cy - oy * radLen, cy - ty * tangLen, cy, cy
      };
      float[] lz = new float[]{
         zNode, zNode, zNode, zNode, zNode + halfThick, zNode - halfThick
      };
      float[] wx = new float[6], wy = new float[6], wz = new float[6];
      for (int v = 0; v < 6; v++) {
         wx[v] = TerminusPresencePrimitives.transformArcPointX(this.rot, lx[v], ly[v], lz[v], cL, cB, baseX, leftX, backX);
         wy[v] = TerminusPresencePrimitives.transformArcPointY(this.rot, lx[v], ly[v], lz[v], cU, baseY);
         wz[v] = TerminusPresencePrimitives.transformArcPointZ(this.rot, lx[v], ly[v], lz[v], cL, cB, baseZ, leftZ, backZ);
      }

      int uv1x = TerminusPresencePrimitives.PART_ORBIT_ARC | ((arcIdx & 15) << 4);
      int yc = TerminusPresencePrimitives.packUnit16(uGlob);
      int uv2p = TerminusPresencePrimitives.packUnit16(pulsePhase);
      int uv2t = TerminusPresencePrimitives.packUnit16(0.95F);
      float energy = 0.96F + ignite * 1.48F;

      int[][] tris = new int[][]{
         {4, 0, 1}, {4, 1, 2}, {4, 2, 3}, {4, 3, 0},
         {5, 1, 0}, {5, 2, 1}, {5, 3, 2}, {5, 0, 3}
      };
      float[][] norms = new float[][]{
         { +ox * 0.52F + tx * 0.52F, +oy * 0.52F + ty * 0.52F, +0.68F },
         { -ox * 0.52F + tx * 0.52F, -oy * 0.52F + ty * 0.52F, +0.68F },
         { -ox * 0.52F - tx * 0.52F, -oy * 0.52F - ty * 0.52F, +0.68F },
         { +ox * 0.52F - tx * 0.52F, +oy * 0.52F - ty * 0.52F, +0.68F },
         { +ox * 0.52F + tx * 0.52F, +oy * 0.52F + ty * 0.52F, -0.68F },
         { -ox * 0.52F + tx * 0.52F, -oy * 0.52F + ty * 0.52F, -0.68F },
         { -ox * 0.52F - tx * 0.52F, -oy * 0.52F - ty * 0.52F, -0.68F },
         { +ox * 0.52F - tx * 0.52F, +oy * 0.52F - ty * 0.52F, -0.68F }
      };
      for (int f = 0; f < 8; f++) {
         int[] tr = tris[f];
         // 前外两面及背外两面取冰青圣辉（0.88），其余切面取深蓝宝石晶（0.62），明暗切面反差高级锐利！
         float role = (f == 0 || f == 3 || f == 4 || f == 7) ? 0.88F : 0.62F;
         TerminusPresencePrimitives.transformWorldNormal(this.rot, norms[f][0], norms[f][1], norms[f][2], leftX, leftZ, backX, backZ, this.tmpN);
         TerminusPresencePrimitives.emitTriOutwardPerVertexMeta(buf,
            wx[tr[0]], wy[tr[0]], wz[tr[0]], 0.50F, 0.96F, yc, uv2p,
            wx[tr[1]], wy[tr[1]], wz[tr[1]], 0.20F, 0.55F, yc, uv2p,
            wx[tr[2]], wy[tr[2]], wz[tr[2]], 0.80F, 0.55F, yc, uv2p,
            this.tmpN.x, this.tmpN.y, this.tmpN.z,
            0.34F, role, energy, alpha, uv1x, uv2t
         );
      }
   }

   /** 45° 断口顺螺旋崩离的立体阶梯残块（6 顶点封闭厚晶铠块 + 双端 45° 斜切端帽）。 */
   private void emitFracturedArmorBlock(
      BufferBuilder buf,
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float cL, float cU, float cB,
      float rx, float ry, float zShift,
      float startRad, float spanRad, float halfW, float halfT,
      int arcIdx, float uGlob, float pulsePhase, float ignite, float alpha
   ) {
      int uv1x = TerminusPresencePrimitives.PART_ORBIT_ARC | ((arcIdx & 15) << 4);
      int yc = TerminusPresencePrimitives.packUnit16(uGlob);
      int uv2p = TerminusPresencePrimitives.packUnit16(pulsePhase);
      int uv2t = TerminusPresencePrimitives.packUnit16(0.84F);
      float energy = 0.90F + ignite * 1.55F;

      float[] aPts = new float[]{ startRad, startRad + spanRad * 0.5F, startRad + spanRad };
      float[][] vx = new float[3][6], vy = new float[3][6], vz = new float[3][6];
      for (int s = 0; s < 3; s++) {
         float ang = aPts[s];
         float ca = Mth.cos(ang), sa = Mth.sin(ang);
         float ox = ca / rx, oy = sa / ry;
         float ol = Mth.sqrt(ox * ox + oy * oy);
         ox /= ol; oy /= ol;
         float tx = -oy, ty = ox;
         float sh = (s == 0 ? -0.026F : (s == 2 ? +0.032F : 0.0F));
         float wScale = (s == 2) ? 0.72F : 1.0F;
         float cw = halfW * wScale, ct = halfT * (s == 2 ? 0.78F : 1.0F);
         float[] rO = new float[]{ +cw, +cw * 0.62F, -cw * 0.80F, -cw * 0.92F, -cw * 0.80F, +cw * 0.62F };
         float[] zO = new float[]{ zShift, zShift + ct, zShift + ct * 0.78F, zShift, zShift - ct * 0.78F, zShift - ct };
         float[] tO = new float[]{ +sh, +sh * 0.65F, -sh * 0.55F, -sh, -sh * 0.55F, +sh * 0.65F };
         for (int v = 0; v < 6; v++) {
            float lx = ca * rx + ox * rO[v] + tx * tO[v];
            float ly = sa * ry + oy * rO[v] + ty * tO[v];
            vx[s][v] = TerminusPresencePrimitives.transformArcPointX(this.rot, lx, ly, zO[v], cL, cB, baseX, leftX, backX);
            vy[s][v] = TerminusPresencePrimitives.transformArcPointY(this.rot, lx, ly, zO[v], cU, baseY);
            vz[s][v] = TerminusPresencePrimitives.transformArcPointZ(this.rot, lx, ly, zO[v], cL, cB, baseZ, leftZ, backZ);
         }
      }

      float[] vc = new float[]{ 1.00F, 0.82F, 0.22F, 0.04F, 0.22F, 0.82F };
      float[] role = new float[]{ 0.84F, 0.95F, 0.76F, 0.76F, 0.95F, 0.84F };
      for (int s = 0; s < 2; s++) {
         float ma = (aPts[s] + aPts[s + 1]) * 0.5F;
         float mox = Mth.cos(ma) / rx, moy = Mth.sin(ma) / ry;
         float mol = Mth.sqrt(mox * mox + moy * moy);
         mox /= mol; moy /= mol;
         float[][] fn = new float[][]{
            { +mox * 0.66F, +moy * 0.66F, +0.75F }, { 0, 0, +1 }, { -mox * 0.70F, -moy * 0.70F, +0.71F },
            { -mox * 0.70F, -moy * 0.70F, -0.71F }, { 0, 0, -1 }, { +mox * 0.66F, +moy * 0.66F, -0.75F }
         };
         for (int f = 0; f < 6; f++) {
            int nf = (f + 1) % 6;
            TerminusPresencePrimitives.transformWorldNormal(this.rot, fn[f][0], fn[f][1], fn[f][2], leftX, leftZ, backX, backZ, this.tmpN);
            TerminusPresencePrimitives.emitQuadOutward(buf,
               vx[s][f], vy[s][f], vz[s][f], s * 0.5F, vc[f], yc,
               vx[s][nf], vy[s][nf], vz[s][nf], s * 0.5F, vc[nf], yc,
               vx[s + 1][nf], vy[s + 1][nf], vz[s + 1][nf], (s + 1) * 0.5F, vc[nf], yc,
               vx[s + 1][f], vy[s + 1][f], vz[s + 1][f], (s + 1) * 0.5F, vc[f], yc,
               this.tmpN.x, this.tmpN.y, this.tmpN.z,
               0.52F, role[f], energy, alpha, uv1x, uv2p, uv2t
            );
         }
      }
      int[][] capTris = new int[][]{{0, 1, 5}, {1, 2, 5}, {2, 4, 5}, {2, 3, 4}};
      for (int end = 0; end < 2; end++) {
         int si = (end == 0) ? 0 : 2;
         float ang = aPts[si];
         float tx = -Mth.sin(ang) * (end == 0 ? -1.0F : 1.0F), ty = Mth.cos(ang) * (end == 0 ? -1.0F : 1.0F);
         TerminusPresencePrimitives.transformWorldNormal(this.rot, tx, ty, 0.0F, leftX, leftZ, backX, backZ, this.tmpN);
         for (int[] tri : capTris) {
            TerminusPresencePrimitives.emitTriOutwardPerVertexMeta(buf,
               vx[si][tri[0]], vy[si][tri[0]], vz[si][tri[0]], end, 0.96F, yc, uv2p,
               vx[si][tri[1]], vy[si][tri[1]], vz[si][tri[1]], end, 0.96F, yc, uv2p,
               vx[si][tri[2]], vy[si][tri[2]], vz[si][tri[2]], end, 0.96F, yc, uv2p,
               this.tmpN.x, this.tmpN.y, this.tmpN.z,
               0.52F, 0.88F, energy * 1.45F, alpha, uv1x, uv2t
            );
         }
      }
   }

   /** 外脊顺切线后掠式蓝曜水晶刃翼（带 3D 螺旋弓曲 zArch 精确焊合外铠脊）。 */
   private void emitCrystalBladeFin(
      BufferBuilder shardBuf,
      double baseX, double baseY, double baseZ,
      float leftX, float leftZ, float backX, float backZ,
      float cL, float cU, float cB,
      float rx, float ry, float zArch, float ang,
      float lenOut, float baseHalfAng, float halfThick, float sweepBias,
      float seed, int shardIdx, float affinity, float energy, float alpha
   ) {
      float ca = Mth.cos(ang), sa = Mth.sin(ang);
      float ox = ca / rx, oy = sa / ry;
      float ol = Mth.sqrt(ox * ox + oy * oy);
      ox /= ol; oy /= ol;
      float tx = -oy, ty = ox;

      float baseSpan = baseHalfAng * (rx + ry) * 0.48F;
      float dirS = (sweepBias >= 0.0F) ? 1.0F : -1.0F;
      float absSweep = Math.abs(sweepBias);
      float[][] localPts = new float[][]{
         { ca * rx + tx * (baseSpan * 0.96F) - ox * 0.032F, sa * ry + ty * (baseSpan * 0.96F) - oy * 0.032F },
         { ca * rx - tx * (baseSpan * 0.96F) - ox * 0.032F, sa * ry - ty * (baseSpan * 0.96F) - oy * 0.032F },
         { ca * rx + ox * (lenOut * (dirS < 0.0F ? 1.00F : 0.46F)) + tx * (dirS < 0.0F ? (-baseSpan * 0.45F - lenOut * absSweep) : (-baseSpan * 0.48F)),
           sa * ry + oy * (lenOut * (dirS < 0.0F ? 1.00F : 0.46F)) + ty * (dirS < 0.0F ? (-baseSpan * 0.45F - lenOut * absSweep) : (-baseSpan * 0.48F)) },
         { ca * rx + ox * (lenOut * (dirS > 0.0F ? 1.00F : 0.46F)) + tx * (dirS > 0.0F ? (+baseSpan * 0.45F + lenOut * absSweep) : (+baseSpan * 0.48F)),
           sa * ry + oy * (lenOut * (dirS > 0.0F ? 1.00F : 0.46F)) + ty * (dirS > 0.0F ? (+baseSpan * 0.45F + lenOut * absSweep) : (+baseSpan * 0.48F)) }
      };
      float[] uvsU = new float[]{ 0.88F, 0.12F, (dirS < 0.0F ? 0.06F : 0.40F), (dirS > 0.0F ? 0.94F : 0.60F) };
      float[] uvsV = new float[]{ 0.10F, 0.10F, (dirS < 0.0F ? 0.98F : 0.62F), (dirS > 0.0F ? 0.98F : 0.62F) };
      float[] dirRims = new float[]{ 0.34F, 0.34F, (dirS < 0.0F ? 1.00F : 0.72F), (dirS > 0.0F ? 1.00F : 0.72F) };

      float kx = (localPts[0][0] + localPts[1][0] + localPts[2][0] + localPts[3][0]) * 0.25F;
      float ky = (localPts[0][1] + localPts[1][1] + localPts[2][1] + localPts[3][1]) * 0.25F;

      float[] fx = new float[4], fy = new float[4], fz = new float[4];
      float[] bx = new float[4], by = new float[4], bz = new float[4];
      for (int i = 0; i < 4; i++) {
         float rxP = localPts[i][0] - kx, ryP = localPts[i][1] - ky;
         float fLx = kx + rxP * 0.92F, fLy = ky + ryP * 0.92F;
         float bLx = kx + rxP * 0.96F, bLy = ky + ryP * 0.96F;
         // 翼尖顺螺旋势轻微后掠 +0.025m，增强 3D 流动美感
         float tipZ = (i >= 2 ? +0.025F : 0.0F);
         fx[i] = TerminusPresencePrimitives.transformArcPointX(this.rot, fLx, fLy, zArch + tipZ + halfThick, cL, cB, baseX, leftX, backX);
         fy[i] = TerminusPresencePrimitives.transformArcPointY(this.rot, fLx, fLy, zArch + tipZ + halfThick, cU, baseY);
         fz[i] = TerminusPresencePrimitives.transformArcPointZ(this.rot, fLx, fLy, zArch + tipZ + halfThick, cL, cB, baseZ, leftZ, backZ);
         bx[i] = TerminusPresencePrimitives.transformArcPointX(this.rot, bLx, bLy, zArch + tipZ - halfThick, cL, cB, baseX, leftX, backX);
         by[i] = TerminusPresencePrimitives.transformArcPointY(this.rot, bLx, bLy, zArch + tipZ - halfThick, cU, baseY);
         bz[i] = TerminusPresencePrimitives.transformArcPointZ(this.rot, bLx, bLy, zArch + tipZ - halfThick, cL, cB, baseZ, leftZ, backZ);
      }

      float fCx = TerminusPresencePrimitives.transformArcPointX(this.rot, kx, ky, zArch + 0.012F + halfThick * 1.12F, cL, cB, baseX, leftX, backX);
      float fCy = TerminusPresencePrimitives.transformArcPointY(this.rot, kx, ky, zArch + 0.012F + halfThick * 1.12F, cU, baseY);
      float fCz = TerminusPresencePrimitives.transformArcPointZ(this.rot, kx, ky, zArch + 0.012F + halfThick * 1.12F, cL, cB, baseZ, leftZ, backZ);
      float bCx = TerminusPresencePrimitives.transformArcPointX(this.rot, kx, ky, zArch + 0.012F - halfThick * 1.10F, cL, cB, baseX, leftX, backX);
      float bCy = TerminusPresencePrimitives.transformArcPointY(this.rot, kx, ky, zArch + 0.012F - halfThick * 1.10F, cU, baseY);
      float bCz = TerminusPresencePrimitives.transformArcPointZ(this.rot, kx, ky, zArch + 0.012F - halfThick * 1.10F, cL, cB, baseZ, leftZ, backZ);

      TerminusPresencePrimitives.transformWorldNormal(this.rot, 0.0F, 0.0F, +1.0F, leftX, leftZ, backX, backZ, this.tmpN);
      float fNx = this.tmpN.x, fNy = this.tmpN.y, fNz = this.tmpN.z;

      int face1x = TerminusPresencePrimitives.PART_SHARD_FACE | ((shardIdx & 15) << 4);
      int wall1x = TerminusPresencePrimitives.PART_SHARD_WALL | ((shardIdx & 15) << 4);
      int yAff = TerminusPresencePrimitives.packUnit16(affinity);
      int ec = 0, eb = 30000;

      for (int i = 0; i < 4; i++) {
         int j = (i + 1) & 3;
         TerminusPresencePrimitives.emitTriOutwardPerVertexMeta(shardBuf,
            fCx, fCy, fCz, 0.56F, 0.46F, ec, TerminusPresencePrimitives.packUnit16(0.12F),
            fx[i], fy[i], fz[i], uvsU[i], uvsV[i], eb, TerminusPresencePrimitives.packUnit16(dirRims[i]),
            fx[j], fy[j], fz[j], uvsU[j], uvsV[j], eb, TerminusPresencePrimitives.packUnit16(dirRims[j]),
            fNx, fNy, fNz, seed, 0.78F, energy, alpha, face1x, yAff
         );
         TerminusPresencePrimitives.emitTriOutwardPerVertexMeta(shardBuf,
            bCx, bCy, bCz, 0.56F, 0.46F, ec, TerminusPresencePrimitives.packUnit16(0.10F),
            bx[j], by[j], bz[j], uvsU[j], uvsV[j], eb, TerminusPresencePrimitives.packUnit16(dirRims[j] * 0.88F),
            bx[i], by[i], bz[i], uvsU[i], uvsV[i], eb, TerminusPresencePrimitives.packUnit16(dirRims[i] * 0.88F),
            -fNx, -fNy, -fNz, seed, 0.62F, energy * 0.92F, alpha, face1x, yAff
         );

         float ex = localPts[j][0] - localPts[i][0], ey = localPts[j][1] - localPts[i][1];
         float eLen = Math.max(1.0E-4F, Mth.sqrt(ex * ex + ey * ey));
         float outLx = ey / eLen, outLy = -ex / eLen;
         float midLx = 0.5F * (localPts[i][0] + localPts[j][0]) - kx;
         float midLy = 0.5F * (localPts[i][1] + localPts[j][1]) - ky;
         if (outLx * midLx + outLy * midLy < 0.0F) {
            outLx = -outLx;
            outLy = -outLy;
         }
         TerminusPresencePrimitives.transformWorldNormal(this.rot, outLx * 0.85F, outLy * 0.85F, 0.52F, leftX, leftZ, backX, backZ, this.tmpN);
         float wRim = 0.5F * (dirRims[i] + dirRims[j]);
         TerminusPresencePrimitives.emitQuadOutward(shardBuf,
            fx[i], fy[i], fz[i], i * 0.25F, 0.0F, eb,
            bx[i], by[i], bz[i], i * 0.25F, 1.0F, eb,
            bx[j], by[j], bz[j], (i + 1) * 0.25F, 1.0F, eb,
            fx[j], fy[j], fz[j], (i + 1) * 0.25F, 0.0F, eb,
            this.tmpN.x, this.tmpN.y, this.tmpN.z,
            seed, Mth.clamp(wRim * 0.82F, 0.0F, 0.82F), energy, alpha, wall1x, TerminusPresencePrimitives.packUnit16(wRim), yAff
         );
      }
   }

   /** 为前后螺旋错位两半神明环分别录制精准光影阴影。 */
   private void recordHeroHaloShadow(ShadowProxy.PlayerSlot slot, float scale, float mainArcAngle, float shear, float shearDepth) {
      float[][] spans = new float[][]{
         { 0,  58.0F, 102.0F }, { 0, 102.0F, 146.0F }, { 0, 146.0F, 186.0F },
         { 1, 326.0F, 368.0F }, { 1, 368.0F, 408.0F }
      };
      float w = 0.088F * scale;
      for (float[] sp : spans) {
         int hIdx = (int)sp[0];
         boolean isFront = hIdx == 0;
         float cL = isFront ? FRONT_CENTER_L : REAR_CENTER_L;
         float cU = isFront ? FRONT_CENTER_U : REAR_CENTER_U;
         float cB = (isFront ? FRONT_CENTER_B : REAR_CENTER_B) + (isFront ? -shearDepth * 0.35F : +shearDepth);
         float rx = (isFront ? FRONT_RX : REAR_RX) * scale;
         float ry = (isFront ? FRONT_RY : REAR_RY) * scale;
         float sway = mainArcAngle * (isFront ? 1.0F : 0.86F) + (isFront ? +shear * 0.075F : -shear * 0.085F);
         this.setHalfRotation(hIdx, shear);

         float a0 = (float)Math.toRadians(sp[1]) + sway;
         float a1 = (float)Math.toRadians(sp[2]) + sway;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0), c1 = Mth.cos(a1), s1 = Mth.sin(a1);
         this.tmpV0.set(c0 * (rx - w), s0 * (ry - w), 0.0F); this.rot.transform(this.tmpV0);
         float x0 = this.tmpV0.x + cL, y0 = this.tmpV0.y + cU, z0 = this.tmpV0.z + cB;
         this.tmpV0.set(c0 * (rx + w), s0 * (ry + w), 0.0F); this.rot.transform(this.tmpV0);
         float x1 = this.tmpV0.x + cL, y1 = this.tmpV0.y + cU, z1 = this.tmpV0.z + cB;
         this.tmpV1.set(c1 * (rx + w), s1 * (ry + w), 0.0F); this.rot.transform(this.tmpV1);
         float x2 = this.tmpV1.x + cL, y2 = this.tmpV1.y + cU, z2 = this.tmpV1.z + cB;
         this.tmpV1.set(c1 * (rx - w), s1 * (ry - w), 0.0F); this.rot.transform(this.tmpV1);
         float x3 = this.tmpV1.x + cL, y3 = this.tmpV1.y + cU, z3 = this.tmpV1.z + cB;
         ShadowProxy.INSTANCE.addQuadBodyLocal(slot, x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3);
      }
   }
}
