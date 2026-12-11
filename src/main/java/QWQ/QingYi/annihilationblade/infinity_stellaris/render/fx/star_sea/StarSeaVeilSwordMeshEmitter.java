package QWQ.QingYi.annihilationblade.infinity_stellaris.render.fx.star_sea;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 立体星海光幕棱晶幻影剑、十字星结与穿刺扩散激波环几何发射器（Step 9.2 自 {@link StarSeaVeilMeshBuilder} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class StarSeaVeilSwordMeshEmitter {
   private StarSeaVeilSwordMeshEmitter() {
   }

   /** 模式 A 连斩接缝处的全分辨率十字「星结」闪光（style=0.90，针尖核心免膝盖直穿 Bloom 与星芒）。 */
   static void appendStarKnotFlare(StarSeaVeilMeshBuilder mb, 
      Vec3 cameraPos,
      Vec3 worldPos,
      float radius,
      float strength,
      float energyScale,
      float seed
   ) {
      if (!mb.building || strength <= 0.005F || radius <= 0.02F) {
         return;
      }
      mb.tmpV2.set(
         (float)(worldPos.x - cameraPos.x),
         (float)(worldPos.y - cameraPos.y),
         (float)(worldPos.z - cameraPos.z)
      );
      appendCameraCrossFlareRel(mb, mb.tmpV2, radius, strength, energyScale, seed);
   }

   /** 在相对相机坐标处追加面向相机的双交叉十字星芒片（供连斩星结与织梭星头复用）。 */
   static void appendCameraCrossFlareRel(StarSeaVeilMeshBuilder mb, Vector3f centerRel, float radius, float strength, float energyScale, float seed) {
      if (mb.skelVerts + 12 > StarSeaVeilMeshBuilder.MAX_SKEL_VERTS) {
         return;
      }
      mb.tmpToCam.set(-centerRel.x, -centerRel.y, -centerRel.z);
      float len2 = mb.tmpToCam.lengthSquared();
      if (len2 < 1.0E-6F) {
         return;
      }
      float dist = (float)Math.sqrt(len2);
      mb.tmpToCam.div(dist);
      Vector3f worldUp = Math.abs(mb.tmpToCam.y) > 0.92F ? mb.tmpE1.set(1.0F, 0.0F, 0.0F) : mb.tmpE1.set(0.0F, 1.0F, 0.0F);
      worldUp.cross(mb.tmpToCam, mb.tmpRight);
      StarSeaVeilMeshBuilder.normalizeSafe(mb.tmpRight, mb.tmpE1.set(1.0F, 0.0F, 0.0F));
      mb.tmpToCam.cross(mb.tmpRight, mb.tmpUp);
      StarSeaVeilMeshBuilder.normalizeSafe(mb.tmpUp, mb.tmpE2.set(0.0F, 1.0F, 0.0F));

      float r = Math.max(radius, dist * 0.012F);
      float cr = StarSeaVeilMeshBuilder.clamp01(strength);
      float cg = 0.90F; // Style D：高对比十字星结 / 织梭核
      float cb = StarSeaVeilMeshBuilder.clamp01(energyScale * 0.5F);
      float ca = StarSeaVeilMeshBuilder.clamp01(seed);

      // 主十字星芒片（正交面）
      mb.tmpP0.set(centerRel).fma(-r, mb.tmpRight).fma(-r, mb.tmpUp);
      mb.tmpP1.set(centerRel).fma( r, mb.tmpRight).fma(-r, mb.tmpUp);
      mb.tmpP2.set(centerRel).fma( r, mb.tmpRight).fma( r, mb.tmpUp);
      mb.tmpP3.set(centerRel).fma(-r, mb.tmpRight).fma( r, mb.tmpUp);
      mb.putSkelQuad(mb.tmpP0, mb.tmpP1, mb.tmpP2, mb.tmpP3, cr, cg, cb, ca);

      // 45° 对角伴生副星芒片（半径 0.72x，构成 8 芒钻石闪辉）
      float r2 = r * 0.72F * 0.70710677F;
      mb.tmpE1.set(mb.tmpRight).add(mb.tmpUp);
      mb.tmpE2.set(mb.tmpUp).sub(mb.tmpRight);
      mb.tmpP0.set(centerRel).fma(-r2, mb.tmpE1).fma(-r2, mb.tmpE2);
      mb.tmpP1.set(centerRel).fma( r2, mb.tmpE1).fma(-r2, mb.tmpE2);
      mb.tmpP2.set(centerRel).fma( r2, mb.tmpE1).fma( r2, mb.tmpE2);
      mb.tmpP3.set(centerRel).fma(-r2, mb.tmpE1).fma( r2, mb.tmpE2);
      mb.putSkelQuad(mb.tmpP0, mb.tmpP1, mb.tmpP2, mb.tmpP3, cr * 0.72F, cg, cb, StarSeaVeilMeshBuilder.fract01(seed + 0.5F));
   }

   /** 模式 B 幻影剑命中实体/方块瞬间的 3D 扩张电离冲击环（style=0.70，严格垂直于剑体飞行轴展开）。 */
   static void appendImpactShockRing(StarSeaVeilMeshBuilder mb, 
      Vec3 cameraPos,
      Vec3 worldPos,
      Vec3 axisDir,
      float progress01,
      float maxRadius,
      float energyScale,
      float seed
   ) {
      int segs = 20;
      if (!mb.building || progress01 < 0.0F || progress01 > 1.0F || mb.skelVerts + segs * 6 > StarSeaVeilMeshBuilder.MAX_SKEL_VERTS) {
         return;
      }
      mb.tmpBase.set(
         (float)(worldPos.x - cameraPos.x),
         (float)(worldPos.y - cameraPos.y),
         (float)(worldPos.z - cameraPos.z)
      );
      mb.tmpFwd.set((float)axisDir.x, (float)axisDir.y, (float)axisDir.z);
      StarSeaVeilMeshBuilder.normalizeSafe(mb.tmpFwd, mb.tmpE1.set(0.0F, 1.0F, 0.0F));
      Vector3f refUp = Math.abs(mb.tmpFwd.y) > 0.92F ? mb.tmpE1.set(1.0F, 0.0F, 0.0F) : mb.tmpE1.set(0.0F, 1.0F, 0.0F);
      refUp.cross(mb.tmpFwd, mb.tmpRight);
      StarSeaVeilMeshBuilder.normalizeSafe(mb.tmpRight, mb.tmpE1.set(1.0F, 0.0F, 0.0F));
      mb.tmpFwd.cross(mb.tmpRight, mb.tmpUp);
      StarSeaVeilMeshBuilder.normalizeSafe(mb.tmpUp, mb.tmpE2.set(0.0F, 1.0F, 0.0F));

      // 爆发式快速扩径（ease-out cubic），随后边缘收细并平滑衰减
      float ease = 1.0F - (1.0F - progress01) * (1.0F - progress01) * (1.0F - progress01);
      float outerR = 0.22F + (maxRadius - 0.22F) * ease;
      float bandW = Math.max(0.08F, (0.32F - 0.20F * ease) * maxRadius * 0.55F);
      float innerR = Math.max(0.03F, outerR - bandW);
      float fade = (1.0F - progress01) * (1.0F - progress01 * 0.45F);

      float cr = StarSeaVeilMeshBuilder.clamp01(fade);
      float cg = 0.70F; // Style C：命中双层电离冲击环
      float cb = StarSeaVeilMeshBuilder.clamp01(energyScale * 0.5F);
      float ca = StarSeaVeilMeshBuilder.clamp01(seed);

      for (int i = 0; i < segs; i++) {
         float u0 = i / (float)segs;
         float u1 = (i + 1) / (float)segs;
         float a0 = u0 * 6.2831853F;
         float a1 = u1 * 6.2831853F;
         float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
         float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);

         mb.tmpP0.set(mb.tmpBase).fma(innerR * c0, mb.tmpRight).fma(innerR * s0, mb.tmpUp);
         mb.tmpP1.set(mb.tmpBase).fma(outerR * c0, mb.tmpRight).fma(outerR * s0, mb.tmpUp);
         mb.tmpP2.set(mb.tmpBase).fma(outerR * c1, mb.tmpRight).fma(outerR * s1, mb.tmpUp);
         mb.tmpP3.set(mb.tmpBase).fma(innerR * c1, mb.tmpRight).fma(innerR * s1, mb.tmpUp);

         mb.putSkelVert(mb.tmpP0, cr, cg, cb, ca, u0, 0.0F);
         mb.putSkelVert(mb.tmpP1, cr, cg, cb, ca, u0, 1.0F);
         mb.putSkelVert(mb.tmpP2, cr, cg, cb, ca, u1, 1.0F);
         mb.putSkelVert(mb.tmpP0, cr, cg, cb, ca, u0, 0.0F);
         mb.putSkelVert(mb.tmpP2, cr, cg, cb, ca, u1, 1.0F);
         mb.putSkelVert(mb.tmpP3, cr, cg, cb, ca, u1, 0.0F);
      }
      mb.skelVerts += segs * 6;
   }

   /**
    * 构筑一柄 3D 星渊蓝宝石棱晶幻影剑（8 面钻石切割剑身 + 天文星金双叉立体护手 + 旋转微星环 + 剑芯星核）
    * 并在飞行态同步于 {@code skeletonVbo} 附加破空光锥与细长星轨尾针。
    * <p>
    * 姿态四元数严格对齐 SlashBlade {@code SummonedSwordRenderer}（局部 {@code +Z} 指向剑尖飞行方向）。
    */
   static void appendCosmicPrismSword(StarSeaVeilMeshBuilder mb, 
      Vec3 cameraPos,
      Vec3 worldPos,
      float yRotDeg,
      float xRotDeg,
      float rollDeg,
      boolean hasHitEntity,
      float hitEntityYRotDeg,
      float offsetYawDeg,
      float stateVal,
      float alpha,
      float energyScale,
      float seed,
      float timeSec
   ) {
      if (!mb.building || alpha <= 0.005F) {
         return;
      }
      // 估需顶点数：剑身 20 三角 + 护手双叉 16 三角 + 微环 24 三角 + 星核 8 三角 ≈ 204 顶点
      if (mb.swordVerts + 240 > StarSeaVeilMeshBuilder.MAX_SWORD_VERTS) {
         return;
      }

      // 精确复刻 SummonedSwordRenderer 旋转顺序（使 +Z 严格指向飞行/穿刺方向）
      float deg = (float)(Math.PI / 180.0);
      mb.tmpQuat.identity();
      if (hasHitEntity) {
         mb.tmpQuat.rotateY(-(hitEntityYRotDeg - 90.0F) * deg);
         mb.tmpQuat.rotateY(-offsetYawDeg * deg);
      } else {
         mb.tmpQuat.rotateY((yRotDeg - 90.0F) * deg);
      }
      mb.tmpQuat.rotateZ(xRotDeg * deg);
      mb.tmpQuat.rotateX(rollDeg * deg);
      mb.tmpQuat.rotateY(90.0F * deg);

      mb.tmpRight.set(1.0F, 0.0F, 0.0F).rotate(mb.tmpQuat);
      mb.tmpUp.set(0.0F, 1.0F, 0.0F).rotate(mb.tmpQuat);
      mb.tmpFwd.set(0.0F, 0.0F, 1.0F).rotate(mb.tmpQuat);

      mb.tmpBase.set(
         (float)(worldPos.x - cameraPos.x),
         (float)(worldPos.y - cameraPos.y),
         (float)(worldPos.z - cameraPos.z)
      );
      if (hasHitEntity) {
         // 对齐原版 scale=0.0075 * translate(0, 0, -100) = -0.75m 嵌入退距
         mb.tmpBase.fma(-0.75F, mb.tmpFwd);
      }

      int seedEnc = StarSeaVeilMeshBuilder.encode01(seed);
      int stateEnc = StarSeaVeilMeshBuilder.encode01(stateVal);
      int engEnc = StarSeaVeilMeshBuilder.encode01(energyScale * 0.5F);
      float a = StarSeaVeilMeshBuilder.clamp01(alpha);

      // ── 1. 8 面钻石切割星渊蓝宝石棱晶剑身（局部 Z: 剑格 +0.02 → 中脊 +0.58 → 剑尖 +1.28；剑尾 -0.34） ──
      float zPommel = -0.34F;
      float zGuard  =  0.02F;
      float zMid    =  0.56F;
      float zTip    =  1.28F;

      // 截面宽度 (right) 与脊厚 (up)
      float wGuard = 0.072F, hGuard = 0.030F;
      float wMid   = 0.088F, hMid   = 0.036F;

      Vector3f pTip    = swordLocal(mb, 0.0F, 0.0F, zTip, new Vector3f());
      Vector3f pPommel = swordLocal(mb, 0.0F, 0.0F, zPommel, new Vector3f());

      Vector3f gR = swordLocal(mb, wGuard,  0.0F,   zGuard, new Vector3f());
      Vector3f gL = swordLocal(mb, -wGuard,  0.0F,   zGuard, new Vector3f());
      Vector3f gU = swordLocal(mb, 0.0F,    hGuard, zGuard, new Vector3f());
      Vector3f gD = swordLocal(mb, 0.0F,   -hGuard, zGuard, new Vector3f());

      Vector3f mR = swordLocal(mb, wMid,  0.0F, zMid, new Vector3f());
      Vector3f mL = swordLocal(mb, -wMid,  0.0F, zMid, new Vector3f());
      Vector3f mU = swordLocal(mb, 0.0F,  hMid, zMid, new Vector3f());
      Vector3f mD = swordLocal(mb, 0.0F, -hMid, zMid, new Vector3f());

      Vector3f bladeCenter = swordLocal(mb, 0.0F, 0.0F, 0.48F, new Vector3f());

      // 前段剑尖四面尖锥（mid → tip）
      emitSwordFacet(mb, mR, mU, pTip, bladeCenter, 0.52F, 0.25F, 0.52F, 0.50F, 1.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, mU, mL, pTip, bladeCenter, 0.52F, 0.50F, 0.52F, 0.75F, 1.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, mL, mD, pTip, bladeCenter, 0.52F, 0.75F, 0.52F, 1.00F, 1.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, mD, mR, pTip, bladeCenter, 0.52F, 0.00F, 0.52F, 0.25F, 1.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);

      // 中段四棱柱切面（guard → mid）
      emitSwordQuadFacet(mb, gR, gU, mU, mR, bladeCenter, 0.16F, 0.52F, 0.0F, 0.25F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordQuadFacet(mb, gU, gL, mL, mU, bladeCenter, 0.16F, 0.52F, 0.25F, 0.50F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordQuadFacet(mb, gL, gD, mD, mL, bladeCenter, 0.16F, 0.52F, 0.50F, 0.75F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordQuadFacet(mb, gD, gR, mR, mD, bladeCenter, 0.16F, 0.52F, 0.75F, 1.00F, a, 0, seedEnc, stateEnc, engEnc);

      // 剑尾菱锥（guard → pommel）
      Vector3f hiltCenter = swordLocal(mb, 0.0F, 0.0F, -0.14F, new Vector3f());
      emitSwordFacet(mb, gU, gR, pPommel, hiltCenter, 0.16F, 0.25F, 0.16F, 0.00F, 0.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, gL, gU, pPommel, hiltCenter, 0.16F, 0.50F, 0.16F, 0.25F, 0.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, gD, gL, pPommel, hiltCenter, 0.16F, 0.75F, 0.16F, 0.50F, 0.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, gR, gD, pPommel, hiltCenter, 0.16F, 1.00F, 0.16F, 0.75F, 0.0F, 0.5F, a, 0, seedEnc, stateEnc, engEnc);

      // ── 2. 天文星金双叉立体护手（左右翼角前掠） ──
      Vector3f guardCenter = swordLocal(mb, 0.0F, 0.0F, zGuard, new Vector3f());
      for (int side = -1; side <= 1; side += 2) {
         float sx = side;
         Vector3f rootF = swordLocal(mb, sx * 0.045F, 0.0F, zGuard + 0.055F, new Vector3f());
         Vector3f rootB = swordLocal(mb, sx * 0.045F, 0.0F, zGuard - 0.045F, new Vector3f());
         Vector3f rootU = swordLocal(mb, sx * 0.045F, 0.036F, zGuard + 0.005F, new Vector3f());
         Vector3f rootD = swordLocal(mb, sx * 0.045F, -0.036F, zGuard + 0.005F, new Vector3f());
         Vector3f wingTip = swordLocal(mb, sx * 0.265F, 0.0F, zGuard + 0.135F, new Vector3f());
         emitSwordFacet(mb, rootF, rootU, wingTip, guardCenter, 0.2F, 0.2F, 0.3F, 0.8F, 0.9F, 0.5F, a, 1, seedEnc, stateEnc, engEnc);
         emitSwordFacet(mb, rootU, rootB, wingTip, guardCenter, 0.2F, 0.2F, 0.3F, 0.8F, 0.9F, 0.5F, a, 1, seedEnc, stateEnc, engEnc);
         emitSwordFacet(mb, rootB, rootD, wingTip, guardCenter, 0.2F, 0.2F, 0.3F, 0.8F, 0.9F, 0.5F, a, 1, seedEnc, stateEnc, engEnc);
         emitSwordFacet(mb, rootD, rootF, wingTip, guardCenter, 0.2F, 0.2F, 0.3F, 0.8F, 0.9F, 0.5F, a, 1, seedEnc, stateEnc, engEnc);
      }

      // ── 3. 剑格旋转天文星金微星环（12 段双面薄星环，恒速旋转叠加状态偏移防发射相位跳变） ──
      int ringSegs = 12;
      float ringSpin = timeSec * 3.2F + stateVal * 1.15F + seed * 6.2831853F;
      float rIn = 0.155F;
      float rOut = 0.195F;
      float zRing = zGuard - 0.025F;
      for (int i = 0; i < ringSegs; i++) {
         float a0 = ringSpin + (i / (float)ringSegs) * 6.2831853F;
         float a1 = ringSpin + ((i + 1) / (float)ringSegs) * 6.2831853F;
         float c0 = (float)Math.cos(a0), s0 = (float)Math.sin(a0);
         float c1 = (float)Math.cos(a1), s1 = (float)Math.sin(a1);
         swordLocal(mb, c0 * rIn, s0 * rIn, zRing, mb.tmpV0);
         swordLocal(mb, c0 * rOut, s0 * rOut, zRing, mb.tmpV1);
         swordLocal(mb, c1 * rOut, s1 * rOut, zRing, mb.tmpV2);
         swordLocal(mb, c1 * rIn, s1 * rIn, zRing, mb.tmpV3);
         float u0 = i / (float)ringSegs;
         float u1 = (i + 1) / (float)ringSegs;
         mb.emitOrientedQuad(
            mb.swordBuilder,
            mb.tmpV0, mb.tmpV1, mb.tmpV2, mb.tmpV3,
            u0, 0.0F, u0, 1.0F, u1, 1.0F, u1, 0.0F,
            mb.tmpFwd, 0.5F, 0.5F, 0.5F, a, 1, seedEnc, stateEnc, engEnc
         );
         mb.tmpOutN.set(mb.tmpFwd).negate();
         mb.emitOrientedQuad(
            mb.swordBuilder,
            mb.tmpV0, mb.tmpV3, mb.tmpV2, mb.tmpV1,
            u0, 0.0F, u1, 0.0F, u1, 1.0F, u0, 1.0F,
            mb.tmpOutN, 0.5F, 0.5F, 0.5F, a, 1, seedEnc, stateEnc, engEnc
         );
         mb.swordVerts += 12;
      }

      // ── 4. 剑格炽白星核（八面菱钻） ──
      float coreR = 0.056F;
      Vector3f cF = swordLocal(mb, 0.0F, 0.0F, zGuard + coreR * 1.4F, new Vector3f());
      Vector3f cB = swordLocal(mb, 0.0F, 0.0F, zGuard - coreR * 1.4F, new Vector3f());
      Vector3f cR = swordLocal(mb, coreR, 0.0F, zGuard, new Vector3f());
      Vector3f cL = swordLocal(mb, -coreR, 0.0F, zGuard, new Vector3f());
      Vector3f cU = swordLocal(mb, 0.0F, coreR, zGuard, new Vector3f());
      Vector3f cD = swordLocal(mb, 0.0F, -coreR, zGuard, new Vector3f());
      emitSwordFacet(mb, cR, cU, cF, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 1.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, cU, cL, cF, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 1.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, cL, cD, cF, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 1.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, cD, cR, cF, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 1.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, cU, cR, cB, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 0.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, cL, cU, cB, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 0.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, cD, cL, cB, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 0.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);
      emitSwordFacet(mb, cR, cD, cB, guardCenter, 0.5F, 0.5F, 0.5F, 0.5F, 0.0F, 0.5F, a, 2, seedEnc, stateEnc, engEnc);

      // ── 5. 飞行态破空锥光与剑尖尾针（全分辨率 skeletonVbo, style = 0.85） ──
      if (stateVal > 0.25F && stateVal < 0.78F && mb.skelVerts + 36 <= StarSeaVeilMeshBuilder.MAX_SKEL_VERTS) {
         // 破空十字光翼（沿剑身两侧交叉两片，任意视角都能看到锐利破空激波锥）
         float coneBack = -0.78F;
         float coneFront = 1.48F;
         float coneHalfW = 0.24F;
         float cr = a;
         float cg = 0.50F; // Style B：幻影剑破空光锥
         float cb = StarSeaVeilMeshBuilder.clamp01(energyScale * 0.62F);
         float ca = StarSeaVeilMeshBuilder.clamp01(seed);

         // 平面 1（沿 right）
         swordLocal(mb, -coneHalfW, 0.0F, coneBack, mb.tmpV0);
         swordLocal(mb, coneHalfW, 0.0F, coneBack, mb.tmpV1);
         swordLocal(mb, coneHalfW * 0.28F, 0.0F, coneFront, mb.tmpV2);
         swordLocal(mb, -coneHalfW * 0.28F, 0.0F, coneFront, mb.tmpV3);
         mb.putSkelQuad(mb.tmpV0, mb.tmpV1, mb.tmpV2, mb.tmpV3, cr, cg, cb, ca);

         // 平面 2（沿 up）
         swordLocal(mb, 0.0F, -coneHalfW, coneBack, mb.tmpV0);
         swordLocal(mb, 0.0F,  coneHalfW, coneBack, mb.tmpV1);
         swordLocal(mb, 0.0F,  coneHalfW * 0.28F, coneFront, mb.tmpV2);
         swordLocal(mb, 0.0F, -coneHalfW * 0.28F, coneFront, mb.tmpV3);
         mb.putSkelQuad(mb.tmpV0, mb.tmpV1, mb.tmpV2, mb.tmpV3, cr, cg, cb, ca);
      }
   }

   private static Vector3f swordLocal(StarSeaVeilMeshBuilder mb, float lx, float ly, float lz, Vector3f out) {
      return out.set(mb.tmpBase)
         .fma(lx, mb.tmpRight)
         .fma(ly, mb.tmpUp)
         .fma(lz, mb.tmpFwd);
   }

   private static void emitSwordFacet(StarSeaVeilMeshBuilder mb, 
      Vector3f a, Vector3f b, Vector3f c, Vector3f interiorCenter,
      float uA, float vA, float uB, float vB, float uC, float vC,
      float alpha, int partType, int seedEnc, int stateEnc, int engEnc
   ) {
      // 计算几何中心朝外方向向量，确保严格朝外 CCW
      mb.tmpOutN.set(a).add(b).add(c).mul(1.0F / 3.0F).sub(interiorCenter);
      mb.tmpE1.set(b).sub(a);
      mb.tmpE2.set(c).sub(a);
      mb.tmpE1.cross(mb.tmpE2, mb.tmpCross);
      boolean flip = mb.tmpCross.dot(mb.tmpOutN) < 0.0F;
      if (flip) {
         mb.tmpCross.negate();
      }
      StarSeaVeilMeshBuilder.normalizeSafe(mb.tmpCross, mb.tmpOutN);

      if (!flip) {
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, a, 1.0F, 0.0F, 0.0F, alpha, uA, vA, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, b, 0.0F, 1.0F, 0.0F, alpha, uB, vB, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, c, 0.0F, 0.0F, 1.0F, alpha, uC, vC, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
      } else {
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, a, 1.0F, 0.0F, 0.0F, alpha, uA, vA, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, c, 0.0F, 0.0F, 1.0F, alpha, uC, vC, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, b, 0.0F, 1.0F, 0.0F, alpha, uB, vB, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
      }
      mb.swordVerts += 3;
   }

   private static void emitSwordQuadFacet(StarSeaVeilMeshBuilder mb, 
      Vector3f a, Vector3f b, Vector3f c, Vector3f d, Vector3f interiorCenter,
      float u0, float u1, float v0, float v1,
      float alpha, int partType, int seedEnc, int stateEnc, int engEnc
   ) {
      // 四边形拆为双三角，设置对角边重心权重 = 1.0 避免内部对角线被画成硬棱线，仅保留外侧 4 条宝石刀锋棱线！
      mb.tmpOutN.set(a).add(b).add(c).add(d).mul(0.25F).sub(interiorCenter);
      mb.tmpE1.set(b).sub(a);
      mb.tmpE2.set(c).sub(a);
      mb.tmpE1.cross(mb.tmpE2, mb.tmpCross);
      boolean flip = mb.tmpCross.dot(mb.tmpOutN) < 0.0F;
      if (flip) {
         mb.tmpCross.negate();
      }
      StarSeaVeilMeshBuilder.normalizeSafe(mb.tmpCross, mb.tmpOutN);

      if (!flip) {
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, a, 1.0F, 0.0F, 0.9F, alpha, u0, v0, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, b, 0.0F, 1.0F, 0.0F, alpha, u0, v1, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, c, 0.9F, 0.0F, 1.0F, alpha, u1, v1, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);

         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, a, 1.0F, 0.0F, 0.9F, alpha, u0, v0, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, c, 0.9F, 0.0F, 1.0F, alpha, u1, v1, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, d, 0.0F, 1.0F, 0.0F, alpha, u1, v0, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
      } else {
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, a, 1.0F, 0.0F, 0.9F, alpha, u0, v0, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, c, 0.9F, 0.0F, 1.0F, alpha, u1, v1, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, b, 0.0F, 1.0F, 0.0F, alpha, u0, v1, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);

         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, a, 1.0F, 0.0F, 0.9F, alpha, u0, v0, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, d, 0.0F, 1.0F, 0.0F, alpha, u1, v0, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
         StarSeaVeilMeshBuilder.putEntityVert(mb.swordBuilder, c, 0.9F, 0.0F, 1.0F, alpha, u1, v1, partType, seedEnc, stateEnc, engEnc, mb.tmpCross);
      }
      mb.swordVerts += 6;
   }

}
