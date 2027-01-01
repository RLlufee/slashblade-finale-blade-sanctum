package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonHeadMesh;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import com.mojang.blaze3d.vertex.BufferBuilder;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 魔龙夜陨一态封印淬血大尺度背后法相构建器（不含暖金）。
 * <p>
 * 开阔空地释放 4.5m 级镇狱囚龙巨构：1.52m 28 节粗重带棘玄黑寒铁镇狱大环、12 点钟 2.35 倍
 * 衔链咆哮 V4 魔龙巨首、1.65 倍环心菱形龙瞳锁扣、6 柄 1.75~2.15m 悬浮镇魔黑曜巨剑碑及铆锁寒铁链、
 * 4 条内牵细链、2 条环底断链、半透明冷紫镇狱光轮、6 道十字双面封条与常驻冷紫雷锁结界弧。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallPresenceForm1Builder {
   private static final float TAU = (float)(Math.PI * 2.0D);
   private static final int RIBBON_POINTS = 7;
   private static final int MAIN_LOOP_COUNT = 28;
   private static final int SWORD_COUNT = 6;

   // 上两条链在肩胛后缘与躯干相接，下两条链在龙瞳锁扣两侧固定。
   private static final int[] TETHER_LINKS = {11, 12, 9, 9};
   private static final int[] TETHER_LINKS_LOD = {7, 8, 6, 6};
   private static final int[] DANGLE_LINKS = {5, 6};
   private static final int[] TETHER_INDEX = {17, 25, 11, 3};
   private static final float[] TETHER_TX = new float[]{-0.194F, 0.194F, -0.092F, 0.094F};
   private static final float[] TETHER_TY = new float[]{-0.113F, -0.109F, -0.088F, -0.084F};
   private static final float[] TETHER_TZ = new float[]{-0.108F, -0.108F, 0.0F, 0.0F};
   private static final float[] TETHER_SAG = new float[]{0.008F, 0.008F, 0.005F, 0.005F};
   private static final float[] TETHER_SGN = new float[]{-1.0F, 1.0F, -1.0F, 1.0F};

   private static final float[] DANGLE_LEN = new float[]{0.68F, 0.90F};
   private static final float[] DANGLE_PHASE = new float[]{0.0F, 2.1F};
   private static final float[] DANGLE_SGN = new float[]{-1.0F, 1.0F};

   // 6 柄悬浮镇魔黑曜巨剑碑方位参数（左上、右上、左中、右中、左下、右下，0 弧度为 3 点钟 +X）
   private static final float[] SWORD_RING_ANG = {2.46F, 0.68F, 2.98F, 0.16F, 3.50F, 5.92F};
   private static final float[] SWORD_ROT_Z = {0.82F, -0.82F, 1.38F, -1.38F, 1.88F, -1.88F};
   private static final float[] SWORD_LEN = {2.12F, 2.12F, 1.92F, 1.92F, 1.72F, 1.72F};
   private static final float[] SWORD_WID = {1.58F, 1.58F, 1.44F, 1.44F, 1.34F, 1.34F};
   private static final int[] SWORD_RING_INDEX = {17, 25, 14, 0, 12, 2};

   private float struggleAge;
   private float struggleWeight;
   private final NightfallSealEye eye = new NightfallSealEye();
   private final NightfallPresencePrimitives primitives = new NightfallPresencePrimitives();
   private final NightfallPresenceSovereignParts sovereignParts = new NightfallPresenceSovereignParts();

   private final Matrix4f basisMat = new Matrix4f();
   private final Matrix4f shoulderMat = new Matrix4f();
   private final Matrix4f haloCenterMat = new Matrix4f();
   private final Matrix4f backRingMat = new Matrix4f();
   private final Matrix4f lockMat = new Matrix4f();
   private final Matrix4f swordMat = new Matrix4f();
   private final Matrix4f workMat = new Matrix4f();
   private final Matrix4f rotMat = new Matrix4f();
   private final Matrix4f shackleMat = new Matrix4f();

   private final Vector3f[] loopPts = new Vector3f[MAIN_LOOP_COUNT];
   private final float[] loopAngs = new float[MAIN_LOOP_COUNT];
   private final Vector3f[] curveSamples = new Vector3f[10];
   private final Vector3f[] curvePts = new Vector3f[20];
   private final float[] curveCum = new float[10];
   private final Vector3f[] ribbonPts = new Vector3f[RIBBON_POINTS];
   private final Vector3f[] ribbonHalfW = new Vector3f[RIBBON_POINTS];
   private final Vector3f[] cachedSwordTips = new Vector3f[SWORD_COUNT];

   private final Vector3f ringCenter = new Vector3f();
   private final Vector3f loopUp = new Vector3f();
   private final Vector3f vTan = new Vector3f();
   private final Vector3f vNorm = new Vector3f();
   private final Vector3f vBinorm = new Vector3f();
   private final Vector3f vRad = new Vector3f();
   private final Vector3f vOutB = new Vector3f();
   private final Vector3f vOutN = new Vector3f();
   private final Vector3f vAxN = new Vector3f();
   private final Vector3f vAxB = new Vector3f();
   private final Vector3f vPrevN = new Vector3f();
   private final Vector3f vPos = new Vector3f();
   private final Vector3f weld = new Vector3f();
   private final Vector3f vRingPt = new Vector3f();
   private final Vector3f vTargetPt = new Vector3f();
   private final Vector3f vHeadMouth = new Vector3f();

   public NightfallPresenceForm1Builder() {
      for (int i = 0; i < this.loopPts.length; i++) {
         this.loopPts[i] = new Vector3f();
      }
      for (int i = 0; i < this.curveSamples.length; i++) {
         this.curveSamples[i] = new Vector3f();
      }
      for (int i = 0; i < this.curvePts.length; i++) {
         this.curvePts[i] = new Vector3f();
      }
      for (int i = 0; i < RIBBON_POINTS; i++) {
         this.ribbonPts[i] = new Vector3f();
         this.ribbonHalfW[i] = new Vector3f();
      }
      for (int i = 0; i < SWORD_COUNT; i++) {
         this.cachedSwordTips[i] = new Vector3f();
      }
   }

   /**
    * 向立体雕塑缓冲追加该玩家的一态背后大尺度镇狱法相，并同步写入顶部 V4 魔龙巨首渲染槽位。
    */
   public int appendForm1Back(
      BufferBuilder solidBb,
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      float alphaScale,
      @Nullable NightfallPresenceSpecs.HeadRenderSlot outHeadSlot
   ) {
      NightfallPresencePhysics p = entry.physics;
      float w0 = p.sealedFormWeight();
      float eff = p.effectiveAlpha() * alphaScale;
      float totalAlpha = eff * w0;
      if (w0 <= 0.02F || totalAlpha <= 0.015F) {
         p.setStrugglePulse(0.0F);
         return 0;
      }

      float cl = p.clearance();
      float t = p.periodicTimeSec();
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float alert = smoothUnit(combat * 2.5F);
      float sprint = p.sprintSpring.value;
      float hover = p.hoverSpring.value;
      float mount = p.mountFactor();
      float mountScale = 1.0F - 0.14F * mount;
      int seedByte = (entry.entityId * 37 + 11) & 0xFF;
      int pulseByte = NightfallPresencePrimitives.toByte(combat);
      float hurt = p.hurtFlash();

      float clock = (p.cycleSec(33.6D) + seedByte * 0.113F) % 33.6F;
      this.struggleAge = clock - (clock < 19.4F ? 5.0F : 19.4F);
      this.struggleWeight = (1.0F - alert) * (1.0F - smoothUnit(sprint)) * w0;
      float pull = this.struggleWeight * envelope(this.struggleAge, 0.27F, 0.51F);
      float arrest = this.struggleWeight * envelope(this.struggleAge - 0.83F, 0.10F, 0.54F);
      float strugglePulse = Math.max(pull, arrest);
      p.setStrugglePulse(strugglePulse);
      float recoil = Mth.sin(this.struggleAge * 16.0F) * pull;
      float breath = Mth.sin(t * 1.76F + seedByte * 0.014F);
      float focus = Math.max(alert, Math.max(arrest, hurt));

      // 一→二破封崩锁热链与炸飞驱动（常规一态均为 0，不含暖金）
      float chainHeat = 0.0F;
      float burstP = 0.0F;
      if (p.isAscensionActive()
         && p.ascensionFromForm() == NightfallPresenceSpecs.FORM_SEALED
         && p.ascensionToForm() == NightfallPresenceSpecs.FORM_AWAKENED) {
         float rp = p.ascensionProgress();
         chainHeat = Mth.clamp(rp * 4.2F, 0.0F, 1.0F);
         burstP = Mth.clamp((rp - 0.16F) / 0.64F, 0.0F, 1.0F);
      }
      int heatByte = NightfallPresencePrimitives.toByte(chainHeat);
      int linkMat = (chainHeat > 0.35F) ? NightfallPresencePrimitives.MAT_HOT_CHAIN : NightfallPresencePrimitives.MAT_COLD_IRON;

      // 1. 构建脊背正交基与上提后的巨型镇狱渊环中心矩阵
      p.basis.writeCameraRelativeMatrix(frame.camera, this.basisMat);
      float ringScale = ringScaleOf(cl, w0, mountScale);
      float ringRadius = 1.52F * ringScale;
      this.computeHaloMatrices(p, ringScale, t, combat, alert, sprint, pull, recoil, breath);

      int verts = 0;
      boolean simplified = entry.simplifiedLod;

      // 2. 背后 1.52m 28 节粗重带棘寒铁镇狱大环
      int loopCount = MAIN_LOOP_COUNT;
      float loopLinkScale = 2.0F * ringRadius * Mth.sin(Mth.PI / loopCount) / 0.777F;
      float tailScale = ringScale;
      float mountLenScale = 1.0F - 0.35F * mount;
      float feetY = (float)(p.basis.feetY - frame.camera.y);
      float raise = 0.0F;
      for (int i = 0; i < 2; i++) {
         this.dangleSeat(p.basis, i, ringRadius, loopLinkScale, tailScale);
         float reach = DANGLE_LEN[i] * tailScale * mountLenScale;
         raise = Math.max(raise, feetY + reach + 0.08F * tailScale - this.vRingPt.y);
      }
      if (raise > 0.0F) {
         float lift = raise < 0.04F ? raise * raise / 0.08F : raise - 0.02F;
         this.haloCenterMat.m31(this.haloCenterMat.m31() + lift);
         this.backRingMat.m31(this.backRingMat.m31() + lift);
      }
      verts += emitClosedSpikedRing(
         solidBb, this.backRingMat, ringRadius, loopCount, loopLinkScale,
         false, linkMat, totalAlpha, heatByte, seedByte, pulseByte, burstP
      );

      // 3. 顶部 12 点钟：2.35 倍巨型 V4 雕塑魔龙首（直抵 ~4.35m 高空，双腮衔住大环顶链）
      this.haloCenterMat.transformPosition(0.0F, ringRadius, -0.04F, this.vHeadMouth);
      if (outHeadSlot != null && NightfallDragonHeadMesh.INSTANCE.isAvailable()) {
         float headSc = 0.50F * ringScale * Math.max(0.05F, 1.0F - burstP * 0.68F);
         float headBurstY = burstP * burstP * 0.90F;
         float headNod = Mth.lerp(alert, 0.21F + breath * 0.024F - 0.14F * pull + 0.05F * arrest,
            0.29F + Mth.sin(t * 9.0F) * 0.045F * combat);
         outHeadSlot.skullMat.set(this.haloCenterMat)
            .translate(0.0F, ringRadius - 0.04F * ringScale + headBurstY, -0.04F * ringScale)
            .rotateY(Mth.PI + 0.095F * recoil)
            .rotateX(headNod)
            .scale(headSc, headSc, headSc)
            .translate(0.0F, -0.06F, -0.42F);

         float jawPitch = Mth.lerp(alert, 0.022F + 0.024F * breath + 0.095F * pull,
            0.064F + 0.042F * Mth.sin(t * 3.8F));
         NightfallDragonHeadMesh.INSTANCE.computeJawMatrix(outHeadSlot.skullMat, jawPitch, outHeadSlot.jawMat);
         outHeadSlot.active = true;
         outHeadSlot.formState01 = 0.0F;
         outHeadSlot.goldMask01 = 0.0F;
         outHeadSlot.alpha = totalAlpha;
         outHeadSlot.f5Vis = p.f5NearFadeVis();
         outHeadSlot.pulseByte = NightfallPresencePrimitives.toByte(Math.max(combat, Math.max(pull, hurt)));
         outHeadSlot.seedByte = seedByte;
         outHeadSlot.skullMat.transformPosition(0.0F, -0.10F, 0.48F, this.vHeadMouth);

         // 后枕黑曜领甲与脊棘封口
         this.workMat.set(outHeadSlot.skullMat);
         verts += this.primitives.emitBox(
            solidBb, this.workMat, 0.0F, 0.24F, -0.084F, 0.30F, 0.22F, 0.184F,
            NightfallPresencePrimitives.MAT_OBSIDIAN, 24, 0,
            NightfallPresencePrimitives.toByte(totalAlpha), heatByte, seedByte, pulseByte, 175
         );
         this.workMat.set(outHeadSlot.skullMat).translate(0.0F, 0.34F, -0.20F).rotateX(-0.55F);
         verts += this.primitives.emitBeveledBlade(
            solidBb, this.workMat, 0.13F, 0.62F, 0.09F,
            NightfallPresencePrimitives.MAT_COLD_IRON, 0.40F, 0.0F, totalAlpha,
            heatByte, (seedByte + 53) & 0xFF, pulseByte
         );
      }

      if (!simplified && totalAlpha > 0.10F) {
         NightfallPresenceVfxBridge.recordForm1Anchor(
            entry.entityId,
            this.ringCenter.x, this.ringCenter.y, this.ringCenter.z,
            ringRadius,
            this.vHeadMouth.x, this.vHeadMouth.y, this.vHeadMouth.z,
            strugglePulse, frame.camera
         );
      }

      // 4. 环底 6 点钟 3 枚镇底黑曜巨棘
      for (int i = 0; i < 3; i++) {
         int index = loopCount / 4 + 1 - i;
         float angle = (i - 1) * TAU / loopCount;
         boolean raised = (index & 1) == 1;
         float seat = ringRadius + loopLinkScale * (raised ? 0.398F : 0.051F);
         float depth = raised ? 0.0F : -0.357F * loopLinkScale;
         float spikeLen = (i == 1 ? 0.38F : 0.30F) * ringScale * Math.max(0.05F, 1.0F - burstP * 0.70F);
         float halfW = (i == 1 ? 0.075F : 0.058F) * ringScale;
         this.workMat.set(this.haloCenterMat)
            .rotateZ(angle).translate(0.0F, -seat, depth).rotateZ(Mth.PI - angle * 0.36F);
         verts += this.primitives.emitBeveledBlade(
            solidBb, this.workMat, halfW, spikeLen, halfW * 0.74F,
            NightfallPresencePrimitives.MAT_COLD_IRON, i == 1 ? 0.62F : 0.46F, 0.0F, totalAlpha,
            heatByte, (seedByte + i * 17) & 0xFF, pulseByte
         );
      }

      // 5. 6 柄悬浮镇魔黑曜巨剑碑（左右各 3 柄，1.72~2.12m）及其铆锁主环的寒铁链（不含暖金）
      float swordScale = swordScaleOf(cl, w0, mountScale) * Math.max(0.05F, 1.0F - burstP * 0.65F);
      for (int i = 0; i < SWORD_COUNT; i++) {
         this.computeSwordMatrix(i, ringRadius, swordScale, t, pull, burstP);
         verts += this.sovereignParts.emitSealObeliskSword(
            solidBb, this.swordMat, totalAlpha, heatByte, (seedByte + 131 + i * 23) & 0xFF, pulseByte, simplified
         );

         int ringIdx = SWORD_RING_INDEX[i];
         float ringAng = this.loopAngs[ringIdx];
         float seatR = ringRadius + loopLinkScale * 0.34F;
         this.backRingMat.transformPosition(Mth.cos(ringAng) * seatR, 0.0F, Mth.sin(ringAng) * seatR, this.weld);
         this.swordMat.transformPosition(0.0F, 0.06F, 0.0F, this.vTargetPt);
         this.vRingPt.set(this.weld);
         int segs = 3;
         for (int s = 0; s <= segs; s++) {
            float u = s / (float)segs;
            float vibSide = Mth.sin(t * 24.0F + i * 1.7F) * 0.012F * Math.max(combat, strugglePulse) * Mth.sin(u * Mth.PI);
            this.curveSamples[s].set(
               Mth.lerp(u, this.vRingPt.x, this.vTargetPt.x) + p.basis.left.x * vibSide,
               Mth.lerp(u, this.vRingPt.y, this.vTargetPt.y) + p.basis.left.y * vibSide,
               Mth.lerp(u, this.vRingPt.z, this.vTargetPt.z) + p.basis.left.z * vibSide
            );
         }
         verts += emitHeavyChainCurve(
            solidBb, p.basis, segs + 1, simplified ? 2 : 3, false, false, linkMat,
            totalAlpha, heatByte, (seedByte + 173 + i * 29) & 0xFF, pulseByte, burstP,
            ((i & 1) == 0) ? -1.0F : 1.0F, 0.45F
         );

         if (!simplified && totalAlpha > 0.10F) {
            this.swordMat.transformPosition(0.0F, 1.00F, 0.0F, this.vTargetPt);
            NightfallPresenceVfxBridge.recordForm1SwordTip(
               entry.entityId, i, this.vTargetPt.x, this.vTargetPt.y, this.vTargetPt.z, frame.camera
            );
         }
      }

      // 6. 环心 1.65 倍菱形龙瞳锁扣（位于巨环下半，与顶巨龙首之间保留宽阔 F5 视线窗）
      float lockSc = (0.95F + 0.70F * cl) * w0 * mountScale * Math.max(0.05F, 1.0F - burstP * 0.72F);
      float coreFloatY = Mth.sin(t * 1.76F + seedByte * 0.014F - 0.65F) * 0.018F + 0.012F * arrest;
      this.lockMat.set(this.haloCenterMat)
         .translate(0.0F, -0.32F * ringScale + coreFloatY, -0.022F * arrest)
         .scale(lockSc, lockSc, lockSc);

      float cycle = (p.cycleSec(23.7D) + (seedByte & 15) * 0.37F) % 23.7F;
      float closed = blink(cycle - 3.00F) + blink(cycle - 10.44F) + blink(cycle - 15.67F)
         + blink(cycle - 21.32F) + 0.76F * blink(cycle - 21.81F);
      float opening = 1.0F - closed * (1.0F - focus);
      float gaze = (1.0F - focus) * 0.008F;
      float gazeX = gaze * (Mth.sin(t * 0.74F + seedByte) + 0.25F * Mth.sin(t * 2.18F));
      float gazeY = gaze * 0.59F * Mth.sin(t * 1.12F + seedByte);
      verts += this.eye.emit(solidBb, this.lockMat, simplified, totalAlpha, heatByte, seedByte,
         NightfallPresencePrimitives.toByte(Math.max(combat, Math.max(arrest, hurt))),
         opening, focus, gazeX, gazeY, breath, hurt);

      // 7. 内部 4 条紧绷牵引细链（上 2 条铆锁肩胛骨后沿，下 2 条环内吊锁核心）
      float chest = Mth.clamp(p.chestArmorSpring.value, 0.0F, 1.0F) * NightfallPresenceSpecs.CHESTPLATE_BACK_OFFSET;
      this.shoulderMat.set(this.basisMat)
         .translate(-0.28F * p.lagSideSpring.value, 0.0F, chest - 0.30F * p.lagFwdSpring.value);
      float shoulderX = this.shoulderMat.m30();
      float shoulderY = this.shoulderMat.m31() - 0.25F * p.lagUpSpring.value;
      float shoulderZ = this.shoulderMat.m32();
      this.shoulderMat.rotateLocalY(0.32F * p.yawLagSpring.value * (1.0F - p.elytraSpring.value))
         .setTranslation(shoulderX, shoulderY, shoulderZ)
         .translate(0.0F, -0.036F * p.crouchSpring.value - 0.40F * chest, -chest);

      int alphaByte = NightfallPresencePrimitives.toByte(totalAlpha);
      for (int i = 0; i < 2; i++) {
         this.workMat.set(this.shoulderMat)
            .translate(TETHER_TX[i], TETHER_TY[i], TETHER_TZ[i] - 0.008F)
            .rotateZ(Mth.HALF_PI * 0.5F);
         verts += this.primitives.emitBox(
            solidBb, this.workMat, 0.0F, 0.0F, 0.0F, 0.034F * w0, 0.034F * w0, 0.020F * w0,
            NightfallPresencePrimitives.MAT_COLD_IRON, 26, 0, alphaByte, heatByte, seedByte, pulseByte, 215
         );
         verts += this.primitives.emitBox(
            solidBb, this.workMat, 0.0F, 0.0F, -0.020F * w0, 0.013F * w0, 0.013F * w0, 0.006F * w0,
            NightfallPresencePrimitives.MAT_VOID_BLOOD_CRYSTAL, 200, 0, alphaByte, heatByte, seedByte, pulseByte, 235
         );
      }

      int[] tetherLinks = simplified ? TETHER_LINKS_LOD : TETHER_LINKS;
      int tetherSegs = 9;
      int tetherHeatByte = NightfallPresencePrimitives.toByte(Math.min(1.0F, chainHeat * 1.15F));
      for (int i = 0; i < 4; i++) {
         float ang = this.loopAngs[TETHER_INDEX[i]];
         float seatR = ringRadius - loopLinkScale * 0.365F;
         this.backRingMat.transformPosition(Mth.cos(ang) * seatR, 0.0F, Mth.sin(ang) * seatR, this.weld);
         Matrix4f targetFrame = (i < 2) ? this.shoulderMat : this.lockMat;
         targetFrame.transformPosition(TETHER_TX[i], TETHER_TY[i], TETHER_TZ[i], this.vTargetPt);

         float socket = i < 2
            ? 0.35F * loopLinkScale + 0.55F * this.vTargetPt.distance(this.weld) / tetherLinks[i]
            : (simplified ? 0.452F : 0.392F) * loopLinkScale;
         this.vRingPt.set(this.vTargetPt).sub(this.weld);
         if (i < 2) {
            this.vRingPt.fma(0.72F, this.ringCenter.sub(this.weld, this.vRad));
         }
         normalizeSafe(this.vRingPt, 0.0F, -1.0F, 0.0F);
         this.vRingPt.mul(socket).add(this.weld);
         float travel = i < 2 ? 0.30F : 0.62F;
         float tautVib = alert * Mth.sin(t * 28.0F + ang * 3.0F) * 0.006F * combat;
         float tension = Math.max(alert, this.wave(travel));
         for (int s = 0; s <= tetherSegs; s++) {
            float u = s / (float)tetherSegs;
            float arc = Mth.sin(u * Mth.PI);
            float side = (tautVib + this.wave(travel + u * 0.22F) * 0.014F * TETHER_SGN[i]) * arc;
            float sag = TETHER_SAG[i] * (1.0F - 0.83F * tension) * arc;
            this.curveSamples[s].set(
               Mth.lerp(u, this.vRingPt.x, this.vTargetPt.x) + p.basis.left.x * side,
               Mth.lerp(u, this.vRingPt.y, this.vTargetPt.y) + p.basis.left.y * side - sag,
               Mth.lerp(u, this.vRingPt.z, this.vTargetPt.z) + p.basis.left.z * side
            );
            if (i < 2) {
               float bend = u * u * (1.0F - u);
               this.curveSamples[s].fma(-0.49F * bend, p.basis.forward).fma(-0.30F * bend, p.basis.up);
            }
         }
         verts += emitHeavyChainCurve(
            solidBb, p.basis, tetherSegs + 1, tetherLinks[i], false, false, linkMat,
            totalAlpha, tetherHeatByte, (seedByte + i * 29) & 0xFF, pulseByte, burstP, TETHER_SGN[i], travel
         );
      }

      // 8. 环底 2 条长短错落单口斜斩松弛断链
      int dangleSegs = simplified ? 5 : 7;
      float glideBlend = Mth.clamp(Math.max(p.elytraSpring.value, p.swimSpring.value), 0.0F, 1.0F);
      float dragAmt = Mth.lerp(Math.max(sprint, glideBlend), Mth.lerp(hover, 0.08F, 0.30F), 0.56F);
      float phase = p.chainPhase();
      float amp = Mth.lerp(sprint, Mth.lerp(combat, 0.024F, 0.052F), 0.084F);

      for (int i = 0; i < 2; i++) {
         float len = DANGLE_LEN[i] * tailScale * mountLenScale;
         float dropY = Mth.lerp(Math.max(sprint, glideBlend), -len, -len * 0.68F);
         this.dangleSeat(p.basis, i, ringRadius, loopLinkScale, tailScale);

         for (int s = 0; s <= dangleSegs; s++) {
            float u = s / (float)dangleSegs;
            float u2 = u * u;
            float swX = Mth.sin(phase - u * 2.6F + DANGLE_PHASE[i]) * amp * u2;
            float swZ = Mth.cos(phase * 0.85F - u * 2.2F + DANGLE_PHASE[i]) * amp * 0.60F * u2;
            float response = this.wave(0.75F + 0.18F * u) * 0.036F * u;
            float lx = (DANGLE_SGN[i] * (0.040F * u + response) + swX) * tailScale;
            float ly = dropY * u;
            float lz = (-dragAmt * u * (0.31F + 0.69F * u) + swZ) * tailScale;
            this.curveSamples[s].set(
               this.vRingPt.x + p.basis.left.x * lx + p.basis.up.x * ly + p.basis.forward.x * lz,
               this.vRingPt.y + p.basis.left.y * lx + p.basis.up.y * ly + p.basis.forward.y * lz,
               this.vRingPt.z + p.basis.left.z * lx + p.basis.up.z * ly + p.basis.forward.z * lz
            );
         }
         float stepLen = len / dangleSegs;
         for (int k = dangleSegs; k > 0; k--) {
            Vector3f direction = this.curveSamples[k].sub(this.curveSamples[k - 1]);
            normalizeSafe(direction, 0.0F, -1.0F, 0.0F);
         }
         for (int k = 1; k <= dangleSegs; k++) {
            this.curveSamples[k].mul(stepLen).add(this.curveSamples[k - 1]);
         }
         verts += emitHeavyChainCurve(
            solidBb, p.basis, dangleSegs + 1, DANGLE_LINKS[i], false, true, linkMat,
            totalAlpha, heatByte, (seedByte + 83 + i * 37) & 0xFF, pulseByte, burstP, DANGLE_SGN[i], 0.75F
         );
      }

      return verts;
   }

   /**
    * 向半透明神性层缓冲追加一态碎裂冷紫镇狱巨轮、6 道十字双面封条与常驻冷紫雷锁结界弧（form=0，不含暖金）。
    */
   public int appendForm1Sacred(
      BufferBuilder sacredBb,
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      float alphaScale
   ) {
      NightfallPresencePhysics p = entry.physics;
      float w0 = p.sealedFormWeight();
      float totalAlpha = p.effectiveAlpha() * alphaScale * w0;
      if (w0 <= 0.02F || totalAlpha <= 0.015F) {
         return 0;
      }

      float cl = p.clearance();
      float t = p.periodicTimeSec();
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float alert = smoothUnit(combat * 2.5F);
      float sprint = p.sprintSpring.value;
      float mountScale = 1.0F - 0.14F * p.mountFactor();
      int seedByte = (entry.entityId * 37 + 11) & 0xFF;
      float breath = Mth.sin(t * 1.76F + seedByte * 0.014F);
      float pull = p.strugglePulse();

      p.basis.writeCameraRelativeMatrix(frame.camera, this.basisMat);
      float ringScale = ringScaleOf(cl, w0, mountScale);
      float ringRadius = 1.52F * ringScale;
      this.computeHaloMatrices(p, ringScale, t, combat, alert, sprint, pull, 0.0F, breath);

      int verts = 0;

      // 1. 镇狱大渊环后方 1.74m 碎裂冷紫镇狱光轮（中心 r < 0.61 透空避让玩家后背与准星）
      this.workMat.set(this.haloCenterMat).translate(0.0F, 0.0F, -0.07F);
      verts += this.sovereignParts.emitSacredHaloDisc(
         sacredBb, this.workMat, 1.74F * ringScale, 0,
         NightfallPresencePrimitives.toByte(0.42F + 0.54F * Math.max(combat, pull)),
         totalAlpha * 0.88F
      );

      // 2. 6 柄巨剑碑的冷紫封条与常驻冷紫雷锁结界弧（form=0，不含暖金）
      if (!entry.simplifiedLod) {
         float swordScale = swordScaleOf(cl, w0, mountScale);
         float drag = Mth.lerp(Mth.clamp(Math.max(sprint, p.elytraSpring.value), 0.0F, 1.0F), 0.16F, 0.72F);
         int accent = NightfallPresencePrimitives.toByte(0.36F + 0.56F * Math.max(pull, combat));
         for (int i = 0; i < SWORD_COUNT; i++) {
            this.computeSwordMatrix(i, ringRadius, swordScale, t, pull, 0.0F);
            this.swordMat.transformPosition(0.0F, 0.96F, 0.0F, this.cachedSwordTips[i]);

            // 每柄巨剑碑垂落一道十字双面冷紫镇狱封条
            float ang = SWORD_RING_ANG[i];
            float sx = Mth.cos(ang) * (ringRadius + 0.28F * swordScale);
            float sy = Mth.sin(ang) * (ringRadius + 0.28F * swordScale);
            float dirSign = ((i & 1) == 0) ? -1.0F : 1.0F;
            for (int k = 0; k < RIBBON_POINTS; k++) {
               float u = k / (float)(RIBBON_POINTS - 1);
               float flutter = Mth.sin(t * 3.2F - u * 4.6F + i * 1.4F) * (0.085F + 0.065F * pull);
               float lx = sx + dirSign * (0.28F * u + flutter) * swordScale;
               float ly = sy - (1.28F * u) * swordScale;
               float lz = -0.09F - (0.36F + drag * 0.62F) * u * swordScale + flutter * 0.5F;
               this.haloCenterMat.transformPosition(lx, ly, lz, this.ribbonPts[k]);
               float hw = (0.105F * (1.0F - 0.32F * u)) * swordScale;
               this.haloCenterMat.transformDirection(dirSign * hw * 0.45F, hw, 0.0F, this.ribbonHalfW[k]);
            }
            verts += this.sovereignParts.emitSacredRibbonStrip(
               sacredBb, this.ribbonPts, this.ribbonHalfW, RIBBON_POINTS,
               0, accent, totalAlpha * 0.56F
            );
         }

         // 常驻冷紫雷锁结界弧：龙首双侧向左右上剑尖劈射 + 同侧上中下巨剑链式跃雷
         float arcW = (0.13F + 0.05F * Math.max(combat, pull)) * ringScale;
         float arcJit = (0.20F + 0.12F * Math.max(combat, pull)) * ringScale;
         float arcAlpha = totalAlpha * (0.84F + 0.16F * Math.max(combat, pull));
         this.haloCenterMat.transformPosition(0.0F, ringRadius + 0.32F * ringScale, 0.0F, this.vRingPt);
         verts += this.sovereignParts.emitSacredLightningArc(
            sacredBb, this.vRingPt, this.cachedSwordTips[0], arcW * 1.10F, arcJit, t, 17, 6, 0, accent, arcAlpha
         );
         verts += this.sovereignParts.emitSacredLightningArc(
            sacredBb, this.vRingPt, this.cachedSwordTips[1], arcW * 1.10F, arcJit, t, 31, 6, 0, accent, arcAlpha
         );
         for (int s = 0; s < 2; s++) {
            verts += this.sovereignParts.emitSacredLightningArc(
               sacredBb, this.cachedSwordTips[s], this.cachedSwordTips[2 + s],
               arcW, arcJit * 0.85F, t, 53 + s * 19, 5, 0, accent, arcAlpha * 0.90F
            );
            verts += this.sovereignParts.emitSacredLightningArc(
               sacredBb, this.cachedSwordTips[2 + s], this.cachedSwordTips[4 + s],
               arcW * 0.92F, arcJit * 0.85F, t, 79 + s * 23, 5, 0, accent, arcAlpha * 0.86F
            );
         }
      }
      return verts;
   }

   /**
    * Iris/Oculus 光影包下向 {@link ShadowProxy} 写入一态巨型镇狱环、顶巨龙首、龙瞳与 6 巨剑碑剪影（20 Quads）。
    */
   public void recordShadowProxy(NightfallPresenceController.TrackedEntry entry) {
      NightfallPresencePhysics p = entry.physics;
      float w0 = p.sealedFormWeight();
      float glideFade = 1.0F - Mth.clamp(Math.max(p.swimSpring.value, p.elytraSpring.value) * 0.85F, 0.0F, 0.85F);
      float vis = p.deployAlpha() * p.poseVisSpring.value * w0 * glideFade;
      if (vis <= 0.06F) {
         return;
      }
      ShadowProxy.PlayerSlot slot = ShadowProxy.INSTANCE.acquireForRecord(entry.entityId);
      if (slot == null) {
         return;
      }

      float cl = p.clearance();
      float mountScale = 1.0F - 0.14F * p.mountFactor();
      float ringScale = ringScaleOf(cl, w0, mountScale);
      float ringR = 1.52F * ringScale;
      float centerUp = NightfallPresenceSpecs.BASE_TORSO_UP + 0.96F * ringScale
         + p.crouchSpring.value * NightfallPresenceSpecs.CROUCH_DROP_UP;
      float centerBack = Mth.lerp(p.sprintSpring.value, 0.90F, 1.04F) * ringScale;
      float band = 0.17F * ringScale;
      int segs = 12;
      for (int i = 0; i < segs; i++) {
         float a0 = (i / (float)segs) * TAU;
         float a1 = ((i + 0.85F) / (float)segs) * TAU;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
         ShadowProxy.INSTANCE.addQuadBodyLocal(
            slot,
            c0 * (ringR - band), centerUp + s0 * (ringR - band), centerBack,
            c0 * (ringR + band), centerUp + s0 * (ringR + band), centerBack,
            c1 * (ringR + band), centerUp + s1 * (ringR + band), centerBack,
            c1 * (ringR - band), centerUp + s1 * (ringR - band), centerBack
         );
      }

      // 顶部 2.35 倍巨龙首与环心锁扣（2 Quads）
      float headUp = centerUp + ringR + 0.08F * ringScale;
      float headW = 0.48F * ringScale;
      float headH = 0.42F * ringScale;
      ShadowProxy.INSTANCE.addQuadBodyLocal(
         slot,
         -headW, headUp - headH, centerBack,
         headW, headUp - headH, centerBack,
         headW, headUp + headH, centerBack + 0.25F * ringScale,
         -headW, headUp + headH, centerBack + 0.25F * ringScale
      );
      ShadowProxy.INSTANCE.addQuadBodyLocal(
         slot,
         -0.22F * ringScale, centerUp - 0.50F * ringScale, centerBack,
         0.22F * ringScale, centerUp - 0.50F * ringScale, centerBack,
         0.22F * ringScale, centerUp - 0.06F * ringScale, centerBack,
         -0.22F * ringScale, centerUp - 0.06F * ringScale, centerBack
      );

      // 6 柄镇魔黑曜巨剑碑（6 Quads）
      float swordScale = swordScaleOf(cl, w0, mountScale);
      for (int i = 0; i < SWORD_COUNT; i++) {
         float ang = SWORD_RING_ANG[i];
         float x0 = Mth.cos(ang) * (ringR + 0.28F * swordScale);
         float y0 = centerUp + Mth.sin(ang) * (ringR + 0.28F * swordScale);
         float rotZ = SWORD_ROT_Z[i];
         float len = SWORD_LEN[i] * swordScale;
         float x1 = x0 - Mth.sin(rotZ) * len;
         float y1 = y0 + Mth.cos(rotZ) * len;
         float hw = 0.105F * swordScale;
         ShadowProxy.INSTANCE.addQuadBodyLocal(
            slot,
            x0 - hw, y0, centerBack + 0.08F,
            x0 + hw, y0, centerBack + 0.08F,
            x1 + hw * 0.4F, y1, centerBack + 0.18F,
            x1 - hw * 0.4F, y1, centerBack + 0.18F
         );
      }
   }

   // 深收拢缩放曲线：开阔空地 cl=1.0 释放 4.5m+ 巨构，3 格矿洞 cl=0.42 收拢至 ~2.45m 以内。
   private static float ringScaleOf(float cl, float w0, float mountScale) {
      return (0.14F + 0.86F * cl * cl) * w0 * mountScale;
   }

   private static float swordScaleOf(float cl, float w0, float mountScale) {
      return (0.08F + 0.92F * cl * cl) * w0 * mountScale;
   }

   private void computeHaloMatrices(
      NightfallPresencePhysics p, float ringScale, float t, float combat,
      float alert, float sprint, float pull, float recoil, float breath
   ) {
      float vib = alert * Mth.sin(t * 22.0F) * 0.008F * combat + 0.018F * recoil;
      float breatheTiltX = Mth.sin(t * 1.35F) * 0.026F;
      float breatheTiltY = Mth.cos(t * 1.15F) * 0.032F;
      float yawLagRad = Mth.clamp(p.yawLagSpring.value * 0.008F, -0.22F, 0.22F);
      float backZ = -0.44F - Mth.lerp(sprint, 0.48F, 0.60F) * ringScale + Mth.clamp(p.lagFwdSpring.value, -0.26F, 0.03F);
      float turn = p.yawLagSpring.value;
      backZ -= 0.72F * turn * turn + 0.54F * p.lagSideSpring.value * p.lagSideSpring.value
         + 0.065F * p.crouchSpring.value + 0.035F;
      float sideLag = Mth.clamp(p.lagSideSpring.value * 0.34F, -0.14F, 0.14F);
      float upLag = Mth.clamp(p.lagUpSpring.value * 0.26F, -0.12F, 0.12F);

      this.haloCenterMat.set(this.basisMat)
         .translate(sideLag, 0.96F * ringScale + vib + breath * 0.022F + upLag, backZ - 0.042F * pull)
         .rotateY(0.12F + breatheTiltY + yawLagRad)
         .rotateX(Mth.lerp(sprint, -0.09F, -0.12F) + breatheTiltX)
         .rotateZ(-0.04F + recoil * 0.028F);
      this.backRingMat.set(this.haloCenterMat).rotateX(Mth.HALF_PI);
   }

   private void computeSwordMatrix(
      int index, float ringRadius, float swordScale, float t, float pull, float burstP
   ) {
      float ang = SWORD_RING_ANG[index];
      float orbitDist = ringRadius + (0.28F + burstP * 0.70F) * swordScale;
      float floatY = Mth.sin(t * 2.0F + index * 1.15F) * 0.045F * swordScale;
      float rattle = Mth.sin(t * 19.0F + index * 2.1F) * 0.038F * pull;
      float x = Mth.cos(ang) * orbitDist;
      float y = Mth.sin(ang) * orbitDist + floatY;
      float z = -0.08F * swordScale - burstP * 0.35F;
      this.swordMat.set(this.haloCenterMat)
         .translate(x, y, z)
         .rotateZ(SWORD_ROT_Z[index] + rattle)
         .rotateY(((index & 1) == 0) ? -0.16F : 0.16F)
         .scale(SWORD_WID[index] * swordScale, SWORD_LEN[index] * swordScale, SWORD_WID[index] * swordScale);
   }

   private void dangleSeat(NightfallPresenceSpecs.BackBasis basis, int index, float radius, float pitch, float scale) {
      // 28 节主环的 k=10 和 k=4 均为平卧偶数节，挂耳焊在朝向背后的链肩上。
      float a = (index == 0 ? 10 : 4) * (TAU / MAIN_LOOP_COUNT);
      this.backRingMat.transformPosition(Mth.cos(a) * radius, -0.368F * pitch, Mth.sin(a) * radius, this.weld);
      this.vRingPt.set(this.weld).fma(-0.080F * scale, basis.up).fma(0.034F * scale, basis.back);
   }

   private int emitClosedSpikedRing(
      BufferBuilder bb,
      Matrix4f loopMat,
      float radius,
      int count,
      float linkScale,
      boolean includeShoulders,
      int matId,
      float alpha01,
      int heatByte,
      int seedByte,
      int pulseByte,
      float burstP
   ) {
      int n = Math.min(this.loopPts.length, (count & 1) == 0 ? count : count + 1);
      for (int i = 0; i < n; i++) {
         float a = (i / (float)n) * TAU;
         this.loopAngs[i] = a;
         loopMat.transformPosition(Mth.cos(a) * radius, 0.0F, Mth.sin(a) * radius, this.loopPts[i]);
      }
      loopMat.transformPosition(0.0F, 0.0F, 0.0F, this.ringCenter);
      this.loopUp.set(loopMat.m10(), loopMat.m11(), loopMat.m12());
      normalizeSafe(this.loopUp, 0.0F, 0.0F, -1.0F);

      int verts = 0;
      for (int k = 0; k < n; k++) {
         if (Mth.sin(this.loopAngs[k]) < -0.988F) {
            continue;
         }
         Vector3f pPrev = this.loopPts[(k - 1 + n) % n];
         Vector3f pNext = this.loopPts[(k + 1) % n];
         this.vTan.set(pNext).sub(pPrev);
         normalizeSafe(this.vTan, 1.0F, 0.0F, 0.0F);

         float dotU = this.loopUp.dot(this.vTan);
         this.vNorm.set(this.loopUp).fma(-dotU, this.vTan);
         normalizeSafe(this.vNorm, 0.0F, 1.0F, 0.0F);

         this.vRad.set(this.loopPts[k]).sub(this.ringCenter);
         normalizeSafe(this.vRad, 0.0F, 1.0F, 0.0F);

         this.vBinorm.set(this.vTan).cross(this.vNorm);
         float bSign = (this.vBinorm.dot(this.vRad) >= 0.0F) ? 1.0F : -1.0F;
         this.vOutB.set(this.vBinorm).mul(bSign);
         this.vOutN.set(this.vNorm).mul(bSign);

         boolean useAlt = ((k & 1) == 1);
         if (useAlt) {
            this.vAxN.set(this.vOutB);
            this.vAxB.set(this.vOutN).negate();
         } else {
            this.vAxN.set(this.vOutN);
            this.vAxB.set(this.vOutB);
         }

         this.vPos.set(this.loopPts[k]);
         float sc = linkScale;
         if (burstP > 0.001F) {
            float bp = burstP * burstP;
            float kick = 1.25F + (k & 3) * 0.35F;
            this.vPos.add(
               this.vRad.x * bp * kick,
               this.vRad.y * bp * kick + bp * 0.35F - bp * bp * 0.70F,
               this.vRad.z * bp * kick
            );
            sc *= Math.max(0.05F, 1.0F - burstP * 0.72F);
            setFrameMat(this.workMat, this.vPos, this.vTan, this.vAxN, this.vAxB, sc);
            this.rotMat.identity().rotateX(burstP * (4.5F + k * 0.6F));
            this.workMat.mul(this.rotMat);
         } else {
            setFrameMat(this.workMat, this.vPos, this.vTan, this.vAxN, this.vAxB, sc);
         }

         float fromCrown = Math.abs(k - 0.75F * n);
         float delay = 0.14F + 1.22F * Math.min(fromCrown, n - fromCrown) / n;
         boolean spike = useAlt && Math.abs(k - n / 4) > 1;
         verts += this.primitives.emitSquareChainLink(
            bb, this.workMat, includeShoulders, true, spike, -0.36F * Mth.cos(this.loopAngs[k]),
            matId, 0.0F, alpha01, heatByte, (seedByte + k * 13) & 0xFF, linkPulse(pulseByte, delay)
         );
      }
      return verts;
   }

   private int emitHeavyChainCurve(
      BufferBuilder bb,
      NightfallPresenceSpecs.BackBasis basis,
      int sampleCount,
      int count,
      boolean includeShoulders,
      boolean brokenEnd,
      int matId,
      float alpha01,
      int heatByte,
      int seedByte,
      int pulseByte,
      float burstP,
      float burstSign,
      float travel
   ) {
      if (sampleCount < 2) {
         return 0;
      }
      this.curveCum[0] = 0.0F;
      for (int i = 1; i < sampleCount; i++) {
         this.curveCum[i] = this.curveCum[i - 1] + this.curveSamples[i].distance(this.curveSamples[i - 1]);
      }
      float totalLen = this.curveCum[sampleCount - 1];
      if (totalLen < 0.05F) {
         return 0;
      }
      float linkScale = totalLen / (count * (brokenEnd ? 0.760F : 0.782F));

      for (int k = 0; k < count; k++) {
         float targetS = ((k + 0.5F) / count) * totalLen;
         int seg = 0;
         while (seg < sampleCount - 2 && this.curveCum[seg + 1] < targetS) {
            seg++;
         }
         float d = Math.max(1.0E-4F, this.curveCum[seg + 1] - this.curveCum[seg]);
         float f = Mth.clamp((targetS - this.curveCum[seg]) / d, 0.0F, 1.0F);
         this.curveSamples[seg].lerp(this.curveSamples[seg + 1], f, this.curvePts[k]);
      }

      if (brokenEnd) {
         this.vPrevN.set(basis.left).mul(0.925F).fma(burstSign * 0.38F, basis.back);
      } else {
         this.vPrevN.set(basis.back);
      }
      int verts = 0;
      for (int k = 0; k < count; k++) {
         Vector3f pPrev = this.curvePts[Math.max(0, k - 1)];
         Vector3f pNext = this.curvePts[Math.min(count - 1, k + 1)];
         this.vTan.set(pNext).sub(pPrev);
         normalizeSafe(this.vTan, 0.0F, -1.0F, 0.0F);

         float dotP = this.vPrevN.dot(this.vTan);
         this.vNorm.set(this.vPrevN).fma(-dotP, this.vTan);
         float nLen2 = this.vNorm.lengthSquared();
         if (nLen2 < 1.0E-4F) {
            if (Math.abs(this.vTan.y) < 0.85F) {
               this.vNorm.set(this.vTan.z, 0.0F, -this.vTan.x);
            } else {
               this.vNorm.set(0.0F, this.vTan.z, -this.vTan.y);
            }
         }
         normalizeSafe(this.vNorm, 1.0F, 0.0F, 0.0F);
         this.vPrevN.set(this.vNorm);
         this.vBinorm.set(this.vTan).cross(this.vNorm);
         normalizeSafe(this.vBinorm, 0.0F, 0.0F, 1.0F);

         boolean useAlt = ((k & 1) == 1);
         if (brokenEnd && count % 2 == 0) {
            useAlt = !useAlt;
         }
         if (useAlt) {
            this.vAxN.set(this.vBinorm);
            this.vAxB.set(this.vNorm).negate();
         } else {
            this.vAxN.set(this.vNorm);
            this.vAxB.set(this.vBinorm);
         }

         this.vPos.set(this.curvePts[k]);
         float sc = linkScale;
         if (burstP > 0.001F) {
            float bp = burstP * burstP;
            float spread = 0.85F + (k & 3) * 0.34F;
            float bx = burstSign * bp * spread;
            float by = bp * (0.55F - k * 0.05F) - bp * bp * 0.75F;
            float bz = -bp * (0.65F + (k % 3) * 0.30F);
            this.vPos.fma(bx, basis.left).fma(by, basis.up).fma(bz, basis.forward);
            sc *= Math.max(0.05F, 1.0F - burstP * 0.72F);
            setFrameMat(this.workMat, this.vPos, this.vTan, this.vAxN, this.vAxB, sc);
            this.rotMat.identity().rotateX(burstP * (4.2F + k * 0.9F));
            this.workMat.mul(this.rotMat);
         } else {
            setFrameMat(this.workMat, this.vPos, this.vTan, this.vAxN, this.vAxB, sc);
         }

         if (brokenEnd) {
            this.workMat.scale(1.0F, 1.10F, 0.89F);
         } else {
            this.workMat.scale(1.0F, 1.056F, 0.91F);
         }
         int linkPulse = linkPulse(pulseByte, travel + 0.22F * (k + 0.5F) / count);
         if (k == 0) {
            this.shackleMat.set(this.workMat);
            float reach = this.vPos.set(this.curvePts[0]).sub(this.weld).dot(this.vTan) / linkScale;
            float lateral = this.vPos.dot(this.vAxN) / linkScale / (brokenEnd ? 1.10F : 1.056F);
            float axial = this.vPos.dot(this.vAxB) / linkScale / (brokenEnd ? 0.89F : 0.91F);
            verts += this.primitives.emitClevis(bb, this.shackleMat, reach, lateral, axial, matId, alpha01, heatByte, seedByte, linkPulse);
         }
         boolean isBrokenTail = brokenEnd && (k == count - 1);
         if (isBrokenTail) {
            verts += this.primitives.emitBrokenChainTip(
               bb, this.workMat, matId, 0.0F, alpha01, heatByte, (seedByte + k * 19) & 0xFF, linkPulse
            );
         } else if (!includeShoulders) {
            verts += this.primitives.emitMiniChainLink(
               bb, this.workMat, matId, alpha01, heatByte, (seedByte + k * 19) & 0xFF, linkPulse
            );
         } else {
            verts += this.primitives.emitSquareChainLink(
               bb, this.workMat, true, false, false, 0.0F, matId, 0.0F, alpha01,
               heatByte, (seedByte + k * 19) & 0xFF, linkPulse
            );
         }
      }
      return verts;
   }

   private static void setFrameMat(
      Matrix4f out, Vector3f pos, Vector3f axX, Vector3f axY, Vector3f axZ, float scale
   ) {
      out.set(
         axX.x * scale, axX.y * scale, axX.z * scale, 0.0F,
         axY.x * scale, axY.y * scale, axY.z * scale, 0.0F,
         axZ.x * scale, axZ.y * scale, axZ.z * scale, 0.0F,
         pos.x, pos.y, pos.z, 1.0F
      );
   }

   private int linkPulse(int pulse, float delay) {
      return Math.max(Math.round(0.62F * pulse), NightfallPresencePrimitives.toByte(wave(delay)));
   }

   private float wave(float delay) {
      return this.struggleWeight * envelope(this.struggleAge - delay, 0.10F, 0.22F);
   }

   private static float envelope(float age, float rise, float fall) {
      if (age <= 0.0F || age >= rise + fall) {
         return 0.0F;
      }
      return smoothUnit(age < rise ? age / rise : (rise + fall - age) / fall);
   }

   private static float blink(float elapsed) {
      return smoothUnit(elapsed / 0.095F) * (1.0F - smoothUnit((elapsed - 0.118F) / 0.19F));
   }

   private static float smoothUnit(float value) {
      float u = Mth.clamp(value, 0.0F, 1.0F);
      return u * u * (3.0F - 2.0F * u);
   }

   private static void normalizeSafe(Vector3f v, float fx, float fy, float fz) {
      float l2 = v.lengthSquared();
      if (l2 > 1.0E-8F) {
         v.mul(1.0F / Mth.sqrt(l2));
      } else {
         v.set(fx, fy, fz);
      }
   }
}
