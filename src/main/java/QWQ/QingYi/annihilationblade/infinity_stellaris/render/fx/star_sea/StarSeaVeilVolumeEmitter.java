package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.star_sea;

import java.util.List;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 立体体积星海光幕 3D 放样棱柱壳与新月翼桥×面向相机星海彗尾发射器（Step 9.4 实机拓扑终版）。
 * <p>
 * <ul>
 *   <li><b>抛物新月翼桥（零平切直顶、零台阶硬切）</b>：通过零增量 {@code UV2.x} 低 8 bit 传入 {@code archDepth}，
 *       使多剑相干翼桥远缘在两剑之间的谷底自然回弯成柔美发光新月星海弧湾，双翼梢紧贴剑轨顺滑前伸，彻底消灭平头梯形与水平锯齿边；</li>
 *   <li><b>面向相机立体彗尾无缝接力（零断空、零斑马扭结）</b>：当两剑远端发散超过 {@code bridgeLimit} 时，
 *       各剑独立星海彗尾自翼桥中段（{@code ~48% bridgeEnd}）即开始淡入重衔接力，宽度轴按 {@code cross(tangent, toCam)}
 *       始终柔顺面向观察者，在任意视角下都呈现饱满深邃的繁星彗羽而非扁黑斑马条，且共享中剑仅发射一条居中对称彗尾；</li>
 *   <li><b>共享中剑零裂缝 & 幻影剑零直白铁丝</b>：中剑锁定规范单轨法线 + {@code <= 1.6cm} 微搭接彻底封死竖缝；
 *       近战连斩保留曲线星流边（{@code style=0.16}），幻影剑齐射仅绘游走星尘微彗星（{@code style=0.05}）。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class StarSeaVeilVolumeEmitter {
   private StarSeaVeilVolumeEmitter() {
   }

   static void appendVeilPanel(
      StarSeaVeilMeshBuilder mb,
      Vec3 cameraPos,
      List<Vec3> railAWorld,
      List<Vec3> railBWorld,
      int uSegsRequested,
      float halfThickness,
      float archHeight,
      float lifeFade,
      float energyScale,
      float collapseWave,
      float revealFront,
      float dissolveFront,
      float ageCycle,
      boolean hasStarKnot,
      boolean seamA,
      boolean seamB,
      boolean drawRailASkel,
      boolean drawRailBSkel,
      float splitSpanStart,
      float splitSpanHard,
      int modeId,
      float panelSeed,
      boolean drawVolume,
      boolean drawSkeleton
   ) {
      if (!mb.building || railAWorld.size() < 2 || railBWorld.size() < 2 || lifeFade <= 0.003F) {
         return;
      }
      int uSegs = Math.max(6, Math.min(StarSeaVeilMeshBuilder.MAX_U, uSegsRequested));
      if (!StarSeaVeilMeshBuilder.resampleCurve(railAWorld, cameraPos, uSegs, mb.denseA, mb.denseArcA, mb.resampA)) {
         return;
      }
      if (!StarSeaVeilMeshBuilder.resampleCurve(railBWorld, cameraPos, uSegs, mb.denseB, mb.denseArcB, mb.resampB)) {
         return;
      }

      // 1. 逐截面测算真实局部跨距 spanAt[iu]，定位相干星海翼桥的优雅收束界限 bridgeEnd
      float spanSum = 0.0F;
      float maxSpan = 0.0F;
      float bridgeLimit = Math.max(4.2F, splitSpanHard);
      int bridgeEnd = -1;
      for (int i = 0; i <= uSegs; i++) {
         float d = mb.resampA[i].distance(mb.resampB[i]);
         mb.spanAt[i] = d;
         spanSum += d;
         if (d > maxSpan) {
            maxSpan = d;
         }
         if (bridgeEnd < 0 && i >= 3 && d > bridgeLimit) {
            bridgeEnd = i;
         }
      }
      float avgSpan = spanSum / (float)(uSegs + 1);
      if (avgSpan < 0.08F) {
         return;
      }

      // 全局中腹鼓包方向（双轨边界零位移，仅用于中腹 sin(πu)sin(πv) 柔美星穹隆起）
      int mid = uSegs / 2;
      mb.resampA[uSegs].sub(mb.resampA[0], mb.tmpDu);
      mb.resampB[mid].sub(mb.resampA[mid], mb.tmpDv);
      mb.tmpDu.cross(mb.tmpDv, mb.tmpArchDir);
      float archLen = mb.tmpArchDir.length();
      if (archLen > 1.0E-4F) {
         mb.tmpArchDir.div(archLen);
         if (mb.tmpArchDir.y < 0.0F) {
            mb.tmpArchDir.negate();
         }
         mb.tmpArchDir.y += 0.45F;
         mb.tmpArchDir.normalize();
      } else {
         mb.tmpArchDir.set(0.0F, 1.0F, 0.0F);
      }

      boolean isSummonedSword = (modeId == 1);

      // 2. 全分辨率外缘流光：近战连斩/展示拱桥保留柔美丝绸边（style=0.16）；幻影剑齐射仅绘游走星尘微彗星（style=0.05，零直白铁丝！）
      if (drawSkeleton) {
         float skelStyle = isSummonedSword ? 0.05F : 0.16F;
         float railHalfW = (modeId == 0) ? 0.088F : (isSummonedSword ? 0.165F : 0.145F);
         int skelSegs = (isSummonedSword && bridgeEnd >= 3 && bridgeEnd < uSegs) ? bridgeEnd : uSegs;
         if (drawRailASkel && !seamA) {
            buildTuckedSilkSpine(mb.resampA, mb.resampB, skelSegs, 0.12F, panelSeed, mb.tmpArchDir, mb.forkRailA);
            mb.appendCameraFilament(mb.forkRailA, skelSegs, railHalfW, lifeFade, skelStyle, energyScale, panelSeed, revealFront, dissolveFront);
         }
         if (drawRailBSkel && !seamB) {
            float seedB = StarSeaVeilMeshBuilder.fract01(panelSeed + 0.37F);
            buildTuckedSilkSpine(mb.resampB, mb.resampA, skelSegs, 0.12F, seedB, mb.tmpArchDir, mb.forkRailB);
            mb.appendCameraFilament(mb.forkRailB, skelSegs, railHalfW, lifeFade, skelStyle, energyScale, seedB, revealFront, dissolveFront);
         }
         if (revealFront > 0.02F && revealFront < 1.06F) {
            float uHead = StarSeaVeilMeshBuilder.clamp01(revealFront);
            float fIdx = uHead * uSegs;
            int idx0 = Math.min(uSegs - 1, (int)Math.floor(fIdx));
            float frac = fIdx - idx0;
            mb.resampA[idx0].lerp(mb.resampA[idx0 + 1], frac, mb.tmpV0);
            mb.resampB[idx0].lerp(mb.resampB[idx0 + 1], frac, mb.tmpV1);
            mb.tmpV0.lerp(mb.tmpV1, 0.5F, mb.tmpV2);
            if (Math.abs(archHeight) > 0.005F) {
               mb.tmpV2.fma(archHeight * 0.42F * (float)Math.sin(Math.PI * uHead), mb.tmpArchDir);
            }
            float shuttleAmp = lifeFade * (1.0F - Math.max(0.0F, (revealFront - 0.90F) / 0.16F));
            if (shuttleAmp > 0.02F) {
               StarSeaVeilSwordMeshEmitter.appendCameraCrossFlareRel(mb, mb.tmpV2, (modeId == 0) ? 0.44F : 0.70F, shuttleAmp, 1.30F, panelSeed);
            }
         }
      }

      if (!drawVolume) {
         return;
      }

      // 幻影剑翼桥自动赋予优雅抛物新月弧湾深度（彻底告别平直横顶！近战连斩/展示拱桥/独立单剑保持 archDepth=0）
      float bridgeArchDepth = isSummonedSword
         ? 0.54F * StarSeaVeilMeshBuilder.smoothstep01(1.8F, 5.2F, maxSpan)
         : 0.0F;

      // 3. 统一无断阶拓扑分流：全程未超 bridgeLimit -> 一体无缝新月星海翼；远端超宽 -> 新月翼桥 + 面向相机星海彗尾无缝接力
      if (!isSummonedSword || bridgeEnd < 0 || bridgeEnd >= uSegs - 2) {
         emitLoftedVeilRange(
            mb, mb.resampA, mb.resampB,
            0, uSegs,
            halfThickness, archHeight, lifeFade, energyScale, collapseWave,
            revealFront, dissolveFront, ageCycle,
            hasStarKnot, seamA, seamB, bridgeArchDepth, modeId, panelSeed
         );
         return;
      }

      // 3a. 近中段相干新月星海翼桥 [0 .. bridgeEnd]（局部 u ∈ [0, 1]，谷底深弧回弯、双翼梢贴剑前伸，绝对零平顶硬切！）
      float uBridgeGlobalEnd = bridgeEnd / (float)uSegs;
      float bridgeReveal = remapReveal(revealFront, 0.0F, uBridgeGlobalEnd);
      if (bridgeReveal > 0.01F) {
         emitLoftedVeilRange(
            mb, mb.resampA, mb.resampB,
            0, bridgeEnd,
            halfThickness, archHeight, lifeFade, energyScale, collapseWave,
            bridgeReveal, dissolveFront, ageCycle,
            hasStarKnot, seamA, seamB, Math.max(0.46F, bridgeArchDepth), modeId, panelSeed
         );
      }

      // 3b. 远端面向相机立体星海彗尾 [tailStart .. uSegs]：外侧彗尾根部顺滑内收衔接翼桥实体边缘（彻底零断空！），
      //     随后自然过渡至剑轨中心，形成翼桥无缝延展为三条修长星海彗河的连贯流线！
      int tailStart = Math.max(0, Math.round(bridgeEnd * 0.42F));
      float uTailGlobalStart = tailStart / (float)uSegs;
      float tailReveal = remapReveal(revealFront, uTailGlobalStart, 1.0F);
      if (tailReveal <= 0.01F || (uSegs - tailStart) < 2) {
         return;
      }

      float cometMaxHalfW = Math.min(1.42F, Math.max(0.92F, bridgeLimit * 0.155F));
      float tailHalfThick = Math.max(0.28F, halfThickness * 0.88F);

      // A 轨面向相机彗尾（若 seamA=true 则左邻面板已在共享中剑发射居中彗尾，避免叠厚）
      if (!seamA) {
         buildBillboardCometRails(mb.resampA, mb.resampB, tailStart, bridgeEnd, uSegs, cometMaxHalfW, false, mb.tmpArchDir, mb.tmpDu, mb.tmpDv, mb.tmpOutN, mb.forkRailA, mb.forkRailB);
         emitLoftedVeilRange(
            mb, mb.forkRailA, mb.forkRailB,
            tailStart, uSegs,
            tailHalfThick, 0.04F, lifeFade, energyScale * 1.12F, collapseWave,
            tailReveal, dissolveFront, ageCycle,
            false, false, false, 0.0F, modeId, panelSeed
         );
      }

      // B 轨面向相机彗尾（共享中剑居中对称直出；外侧剑从翼桥实体边缘平滑弯出零断隙！）
      buildBillboardCometRails(mb.resampB, mb.resampA, tailStart, bridgeEnd, uSegs, cometMaxHalfW, seamB, mb.tmpArchDir, mb.tmpDu, mb.tmpDv, mb.tmpOutN, mb.forkRailA, mb.forkRailB);
      emitLoftedVeilRange(
         mb, mb.forkRailA, mb.forkRailB,
         tailStart, uSegs,
         tailHalfThick, 0.04F, lifeFade, energyScale * 1.12F, collapseWave,
         tailReveal, dissolveFront, ageCycle,
         false, false, false, 0.0F, modeId, StarSeaVeilMeshBuilder.fract01(panelSeed + 0.19F)
      );
   }

   /** 将全局 [0..1] 织幕推进前沿映射至子区间 [u0..u1] 的局部 [0..1.25] 空间。 */
   private static float remapReveal(float globalReveal, float u0, float u1) {
      if (globalReveal >= 1.18F) {
         return 1.25F;
      }
      float span = Math.max(0.05F, u1 - u0);
      return Math.max(0.0F, Math.min(1.25F, (globalReveal - u0) / span));
   }

   /**
    * 沿单柄幻影剑的相机相对轨迹构造<b>始终面向相机</b>的立体星海彗尾双轨：
    * 外侧尾根部在翼桥重叠区内平滑内扣至翼桥实体内部（消除因外沿羽化造成的左右翅断空），
    * 宽轴按 {@code cross(tangent, toCam)} 连续锁定，杜绝侧视翻转。
    */
   private static void buildBillboardCometRails(
      Vector3f[] ownRail,
      Vector3f[] otherRail,
      int iStart,
      int bridgeEnd,
      int iEnd,
      float maxHalfWidth,
      boolean centeredOnSeam,
      Vector3f upFallback,
      Vector3f tmpTan,
      Vector3f tmpSide,
      Vector3f prevSide,
      Vector3f[] outA,
      Vector3f[] outB
   ) {
      int segSpan = Math.max(1, iEnd - iStart);
      float bridgeFrac = (bridgeEnd - iStart) / (float)segSpan;
      // 先在 outA 中暂存平滑过渡后的彗尾中心线（外侧尾在重叠区向翼桥内侧柔和靠拢 16%，出桥后平滑回正至剑轨）
      for (int i = iStart; i <= iEnd; i++) {
         float ft = (i - iStart) / (float)segSpan;
         float tuckT = centeredOnSeam
            ? 0.0F
            : 0.17F * (1.0F - StarSeaVeilMeshBuilder.smoothstep01(0.0F, Math.min(0.85F, bridgeFrac * 1.35F), ft));
         outA[i].set(ownRail[i]).lerp(otherRail[i], tuckT);
      }
      // 拷贝中心线到 outB 作为只读参考，避免切线受写回污染
      for (int i = iStart; i <= iEnd; i++) {
         outB[i].set(outA[i]);
      }

      boolean hasPrev = false;
      for (int i = iStart; i <= iEnd; i++) {
         int p = Math.max(iStart, i - 1);
         int n = Math.min(iEnd, i + 1);
         outB[n].sub(outB[p], tmpTan);
         tmpSide.set(-outB[i].x, -outB[i].y, -outB[i].z);
         tmpTan.cross(tmpSide, tmpSide);
         if (tmpSide.lengthSquared() <= 1.0E-8F) {
            tmpTan.cross(upFallback, tmpSide);
         }
         StarSeaVeilMeshBuilder.normalizeSafe(tmpSide, upFallback);
         if (hasPrev && tmpSide.dot(prevSide) < 0.0F) {
            tmpSide.negate();
         }
         prevSide.set(tmpSide);
         hasPrev = true;

         float ft = (i - iStart) / (float)segSpan;
         // 交界区饱满宽润无缝吃进翼桥，出桥后如星河彗尾修长收尖至 0.16m
         float swell = StarSeaVeilMeshBuilder.smoothstep01(0.0F, 0.22F, ft);
         float taper = (float)Math.pow(1.0F - ft, 0.88);
         float hw = Math.max(0.16F, maxHalfWidth * (0.55F + 0.45F * swell) * (0.14F + 0.86F * taper));
         float cx = outB[i].x, cy = outB[i].y, cz = outB[i].z;
         outA[i].set(cx, cy, cz).fma(-hw, tmpSide);
         outB[i].set(cx, cy, cz).fma(hw, tmpSide);
      }
   }

   /** 将外缘骨架轻微内收至星海轻纱内部并附加微小有机波浪，告别僵直游离白线。 */
   private static void buildTuckedSilkSpine(
      Vector3f[] ownRail,
      Vector3f[] otherRail,
      int uSegs,
      float tuckRatio,
      float seed,
      Vector3f upHint,
      Vector3f[] outSpine
   ) {
      for (int i = 0; i <= uSegs; i++) {
         float u = i / (float)uSegs;
         float midEnv = (float)Math.sin(Math.PI * u);
         float wave = 0.036F * midEnv * (float)Math.sin(u * 10.5F + seed * 6.2831853F);
         float t = Math.min(0.18F, tuckRatio * (0.55F + 0.45F * midEnv));
         outSpine[i].set(ownRail[i]).lerp(otherRail[i], t).fma(wave, upHint);
      }
   }

   /** 仅依据共享单轨切线与世界 +Y 计算规范法线，确保左右两片光幕在共享中剑处比特级重合零裂缝。 */
   private static void computeCanonicalRailNormal(Vector3f[] rail, int uPrev, int uNext, Vector3f outN, Vector3f tmpTan, Vector3f tmpSide) {
      rail[uNext].sub(rail[uPrev], tmpTan);
      if (tmpTan.lengthSquared() <= 1.0E-8F) {
         outN.set(0.0F, 1.0F, 0.0F);
         return;
      }
      tmpTan.normalize();
      if (Math.abs(tmpTan.y) < 0.92F) {
         tmpSide.set(tmpTan.z, 0.0F, -tmpTan.x);
      } else {
         tmpSide.set(0.0F, -tmpTan.z, tmpTan.y);
      }
      if (tmpSide.lengthSquared() <= 1.0E-8F) {
         outN.set(0.0F, 1.0F, 0.0F);
         return;
      }
      tmpSide.normalize();
      tmpSide.cross(tmpTan, outN);
      if (outN.lengthSquared() <= 1.0E-8F) {
         outN.set(0.0F, 1.0F, 0.0F);
         return;
      }
      outN.normalize();
      if (outN.y < 0.0F) {
         outN.negate();
      }
   }

   /** 沿指定截面区间 [iStart .. iEnd] 放样封闭 3D 体积棱柱壳（始终归一化局部 u ∈ [0, 1]，archDepth 打包进 UV2.x 低 8 bit）。 */
   private static void emitLoftedVeilRange(
      StarSeaVeilMeshBuilder mb,
      Vector3f[] railA,
      Vector3f[] railB,
      int iStart,
      int iEnd,
      float halfThickness,
      float archHeight,
      float lifeFade,
      float energyScale,
      float collapseWave,
      float revealFront,
      float dissolveFront,
      float ageCycle,
      boolean hasStarKnot,
      boolean seamA,
      boolean seamB,
      float archDepth,
      int modeId,
      float panelSeed
   ) {
      int vSegs = StarSeaVeilMeshBuilder.V_SEGS;
      int segCount = iEnd - iStart;
      if (segCount < 1) {
         return;
      }
      int neededVerts = (segCount * vSegs * 2 + (segCount * 2 + vSegs * 2)) * 6;
      if (mb.volVerts + neededVerts > StarSeaVeilMeshBuilder.MAX_VOL_VERTS) {
         return;
      }

      float spanSum = 0.0F;
      for (int iu = iStart; iu <= iEnd; iu++) {
         spanSum += railA[iu].distance(railB[iu]);
      }
      float localAvgSpan = spanSum / (float)(segCount + 1);
      if (localAvgSpan < 0.06F) {
         return;
      }

      // 1. 构建中心放样曲面 S(uLocal, v)：中腹轻柔星穹张力鼓包；共享缝 1.6cm 微搭接彻底封死竖缝
      float crownArch = archHeight * 0.42F;
      for (int iu = iStart; iu <= iEnd; iu++) {
         float u = (iu - iStart) / (float)segCount;
         float uSin = (float)Math.sin(Math.PI * u);
         mb.tmpDv.set(railB[iu]).sub(railA[iu]);
         float spanHere = mb.tmpDv.length();
         if (spanHere > 1.0E-4F) {
            mb.tmpDv.div(spanHere);
         } else {
            mb.tmpDv.set(1.0F, 0.0F, 0.0F);
         }
         for (int iv = 0; iv <= vSegs; iv++) {
            float v = iv / (float)vSegs;
            float vSin = (float)Math.sin(Math.PI * v);
            railA[iu].lerp(railB[iu], v, mb.surfCenter[iu][iv]);
            if (Math.abs(crownArch) > 0.002F) {
               mb.surfCenter[iu][iv].fma(crownArch * uSin * vSin, mb.tmpArchDir);
            }
            float seamLap = Math.min(0.016F, spanHere * 0.005F);
            if (seamA && iv == 0 && spanHere > 0.20F) {
               mb.surfCenter[iu][iv].fma(-seamLap, mb.tmpDv);
            } else if (seamB && iv == vSegs && spanHere > 0.20F) {
               mb.surfCenter[iu][iv].fma(seamLap, mb.tmpDv);
            }
         }
      }

      // 2. 平滑连续曲面法线 N(uLocal, v)（共享中剑锁定规范单轨法线，左右两片 100% 严丝合缝）
      for (int iu = iStart; iu <= iEnd; iu++) {
         int uPrev = Math.max(iStart, iu - 1);
         int uNext = Math.min(iEnd, iu + 1);
         for (int iv = 0; iv <= vSegs; iv++) {
            int vPrev = Math.max(0, iv - 1);
            int vNext = Math.min(vSegs, iv + 1);
            mb.surfCenter[uNext][iv].sub(mb.surfCenter[uPrev][iv], mb.tmpDu);
            mb.surfCenter[iu][vNext].sub(mb.surfCenter[iu][vPrev], mb.tmpDv);
            mb.tmpDu.cross(mb.tmpDv, mb.surfNormal[iu][iv]);
            float l2 = mb.surfNormal[iu][iv].lengthSquared();
            if (l2 > 1.0E-8F) {
               mb.surfNormal[iu][iv].mul(1.0F / (float)Math.sqrt(l2));
            } else if (iu > iStart) {
               mb.surfNormal[iu][iv].set(mb.surfNormal[iu - 1][iv]);
            } else if (iv > 0) {
               mb.surfNormal[iu][iv].set(mb.surfNormal[iu][iv - 1]);
            } else {
               mb.surfNormal[iu][iv].set(mb.tmpArchDir);
            }
            if (iv > 0 && mb.surfNormal[iu][iv].dot(mb.surfNormal[iu][iv - 1]) < 0.0F) {
               mb.surfNormal[iu][iv].negate();
            } else if (iv == 0 && iu > iStart && mb.surfNormal[iu][0].dot(mb.surfNormal[iu - 1][0]) < 0.0F) {
               mb.surfNormal[iu][0].negate();
            }
         }
         if (seamA) {
            computeCanonicalRailNormal(railA, uPrev, uNext, mb.tmpOutN, mb.tmpDu, mb.tmpDv);
            if (mb.tmpOutN.dot(mb.surfNormal[iu][1]) < 0.0F) {
               mb.tmpOutN.negate();
            }
            mb.surfNormal[iu][0].set(mb.tmpOutN);
         }
         if (seamB) {
            computeCanonicalRailNormal(railB, uPrev, uNext, mb.tmpOutN, mb.tmpDu, mb.tmpDv);
            if (mb.tmpOutN.dot(mb.surfNormal[iu][vSegs - 1]) < 0.0F) {
               mb.tmpOutN.negate();
            }
            mb.surfNormal[iu][vSegs].set(mb.tmpOutN);
         }
      }

      for (int iu = iStart; iu <= iEnd; iu++) {
         for (int iv = 0; iv <= vSegs; iv++) {
            mb.surfNormalTmp[iu][iv].set(mb.surfNormal[iu][iv]);
         }
      }
      for (int iu = iStart + 1; iu < iEnd; iu++) {
         for (int iv = 0; iv <= vSegs; iv++) {
            if ((seamA && iv == 0) || (seamB && iv == vSegs)) {
               continue;
            }
            Vector3f n = mb.surfNormal[iu][iv];
            n.set(mb.surfNormalTmp[iu][iv]).mul(0.50F)
               .fma(0.25F, mb.surfNormalTmp[iu - 1][iv])
               .fma(0.25F, mb.surfNormalTmp[iu + 1][iv]);
            StarSeaVeilMeshBuilder.normalizeSafe(n, mb.surfNormalTmp[iu][iv]);
         }
      }

      // 3. 沿 ±h(uLocal, v) 挤出刀锋流线扁透镜 3D 体积壳并投影屏幕裁切包围盒
      float safeHalfThick = Math.max(0.08F, Math.min(1.60F, halfThickness));
      float maxChord = Math.min(9.5F, Math.max(safeHalfThick * 4.2F, Math.min(localAvgSpan * 0.85F, safeHalfThick * 6.0F)));
      int projStride = Math.max(1, segCount / 3);
      for (int iu = iStart; iu <= iEnd; iu++) {
         float u = (iu - iStart) / (float)segCount;
         float uThickEnv = 0.03F + 0.97F * (float)Math.pow(Math.sin(Math.PI * u), 0.76);
         boolean sampleScreen = (iu == iStart || iu == iEnd || ((iu - iStart) % projStride == 0));
         for (int iv = 0; iv <= vSegs; iv++) {
            float v = iv / (float)vSegs;
            float seamLift = (seamA && iv == 0) || (seamB && iv == vSegs) ? 0.72F : 0.0F;
            float vThickEnv = Math.max(seamLift, 0.025F + 0.975F * (float)Math.pow(Math.sin(Math.PI * v), 0.82));
            float h = safeHalfThick * uThickEnv * vThickEnv;
            Vector3f c = mb.surfCenter[iu][iv];
            Vector3f n = mb.surfNormal[iu][iv];
            mb.surfTop[iu][iv].set(c).fma(h, n);
            mb.surfBot[iu][iv].set(c).fma(-h, n);
            if (sampleScreen && (iv == 0 || iv == vSegs || iv == vSegs / 2)) {
               mb.accumulateScreenPoint(mb.surfTop[iu][iv]);
               mb.accumulateScreenPoint(mb.surfBot[iu][iv]);
            }
         }
      }

      // 零增量 15-bit 位打包：UV1.x bit13/14 = seamA/seamB；UV2.x 低 8 bit = 抛物新月翼湾深度 archDepth (0..1)
      int uv1x = (modeId & 15)
         | (StarSeaVeilMeshBuilder.encode8(panelSeed) << 4)
         | (hasStarKnot ? (1 << 12) : 0)
         | (seamA ? (1 << 13) : 0)
         | (seamB ? (1 << 14) : 0);
      int uv1y = StarSeaVeilMeshBuilder.encode8(safeHalfThick / 1.80F) | (StarSeaVeilMeshBuilder.encode7(revealFront / 1.25F) << 8);
      int uv2x = StarSeaVeilMeshBuilder.encode8(archDepth) | (StarSeaVeilMeshBuilder.encode7(dissolveFront) << 8);
      int uv2y = StarSeaVeilMeshBuilder.encode8(maxChord / 12.0F) | (StarSeaVeilMeshBuilder.encode7(ageCycle) << 8);
      float cr = StarSeaVeilMeshBuilder.clamp01(lifeFade);
      float cg = StarSeaVeilMeshBuilder.clamp01(energyScale * 0.5F);
      float cb = StarSeaVeilMeshBuilder.clamp01(collapseWave);

      // 4a. 顶面 (+N) 与底面 (-N)：局部 u 严格跨越 [0.0 .. 1.0]，双端自然羽化零直切！
      for (int iu = iStart; iu < iEnd; iu++) {
         float u0 = (iu - iStart) / (float)segCount;
         float u1 = (iu + 1 - iStart) / (float)segCount;
         for (int iv = 0; iv < vSegs; iv++) {
            float v0 = iv / (float)vSegs;
            float v1 = (iv + 1) / (float)vSegs;

            mb.tmpOutN.set(mb.surfNormal[iu][iv]).add(mb.surfNormal[iu + 1][iv])
               .add(mb.surfNormal[iu + 1][iv + 1]).add(mb.surfNormal[iu][iv + 1]);
            StarSeaVeilMeshBuilder.normalizeSafe(mb.tmpOutN, mb.surfNormal[iu][iv]);
            mb.emitOrientedQuad(
               mb.volBuilder,
               mb.surfTop[iu][iv], mb.surfTop[iu + 1][iv], mb.surfTop[iu + 1][iv + 1], mb.surfTop[iu][iv + 1],
               u0, v0, u1, v0, u1, v1, u0, v1,
               mb.tmpOutN, cr, cg, cb, 0.0F, uv1x, uv1y, uv2x, uv2y
            );

            mb.tmpOutN.negate();
            mb.emitOrientedQuad(
               mb.volBuilder,
               mb.surfBot[iu][iv], mb.surfBot[iu][iv + 1], mb.surfBot[iu + 1][iv + 1], mb.surfBot[iu + 1][iv],
               u0, v0, u0, v1, u1, v1, u1, v0,
               mb.tmpOutN, cr, cg, cb, 0.0F, uv1x, uv1y, uv2x, uv2y
            );
            mb.volVerts += 12;
         }
      }

      // 4b. 侧断面 v = 0 与 v = 1
      for (int iu = iStart; iu < iEnd; iu++) {
         float u0 = (iu - iStart) / (float)segCount;
         float u1 = (iu + 1 - iStart) / (float)segCount;

         mb.surfCenter[iu][0].sub(mb.surfCenter[iu][1], mb.tmpOutN);
         StarSeaVeilMeshBuilder.normalizeSafe(mb.tmpOutN, mb.tmpArchDir);
         mb.emitOrientedQuad(
            mb.volBuilder,
            mb.surfBot[iu][0], mb.surfBot[iu + 1][0], mb.surfTop[iu + 1][0], mb.surfTop[iu][0],
            u0, 0.0F, u1, 0.0F, u1, 0.0F, u0, 0.0F,
            mb.tmpOutN, cr, cg, cb, 1.0F, uv1x, uv1y, uv2x, uv2y
         );

         mb.surfCenter[iu][vSegs].sub(mb.surfCenter[iu][vSegs - 1], mb.tmpOutN);
         StarSeaVeilMeshBuilder.normalizeSafe(mb.tmpOutN, mb.tmpArchDir);
         mb.emitOrientedQuad(
            mb.volBuilder,
            mb.surfTop[iu][vSegs], mb.surfTop[iu + 1][vSegs], mb.surfBot[iu + 1][vSegs], mb.surfBot[iu][vSegs],
            u0, 1.0F, u1, 1.0F, u1, 1.0F, u0, 1.0F,
            mb.tmpOutN, cr, cg, cb, 1.0F, uv1x, uv1y, uv2x, uv2y
         );
         mb.volVerts += 12;
      }

      // 4c. 首尾封闭端面 uLocal = 0 与 uLocal = 1
      for (int iv = 0; iv < vSegs; iv++) {
         float v0 = iv / (float)vSegs;
         float v1 = (iv + 1) / (float)vSegs;

         mb.surfCenter[iStart][iv].sub(mb.surfCenter[iStart + 1][iv], mb.tmpOutN);
         StarSeaVeilMeshBuilder.normalizeSafe(mb.tmpOutN, mb.tmpArchDir);
         mb.emitOrientedQuad(
            mb.volBuilder,
            mb.surfTop[iStart][iv], mb.surfTop[iStart][iv + 1], mb.surfBot[iStart][iv + 1], mb.surfBot[iStart][iv],
            0.0F, v0, 0.0F, v1, 0.0F, v1, 0.0F, v0,
            mb.tmpOutN, cr, cg, cb, 1.0F, uv1x, uv1y, uv2x, uv2y
         );

         mb.surfCenter[iEnd][iv].sub(mb.surfCenter[iEnd - 1][iv], mb.tmpOutN);
         StarSeaVeilMeshBuilder.normalizeSafe(mb.tmpOutN, mb.tmpArchDir);
         mb.emitOrientedQuad(
            mb.volBuilder,
            mb.surfBot[iEnd][iv], mb.surfBot[iEnd][iv + 1], mb.surfTop[iEnd][iv + 1], mb.surfTop[iEnd][iv],
            1.0F, v0, 1.0F, v1, 1.0F, v1, 1.0F, v0,
            mb.tmpOutN, cr, cg, cb, 1.0F, uv1x, uv1y, uv2x, uv2y
         );
         mb.volVerts += 12;
      }
   }
}
