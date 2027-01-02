package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.DraconicSpineBuilder;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.DraconicWingMesh;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonVfxOverlay;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import com.mojang.blaze3d.vertex.BufferBuilder;
import javax.annotation.Nullable;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 魔龙夜陨三态终焉神陨「太古黑蚀龙皇」背后法相构建器。
 * <p>
 * 负责协同输出六层三维巨构：腰背六瓣黑蚀龙心与重装黑曜下副翼、高悬 3.24m 真球死黑吞光蚀日、
 * 34 度大倾角 Ø7.4m 三维黑曜引力吸积星环（独立光盘 + 10 块公转碎岩弧）、三维前抱拱穹 5 段锯齿碎裂皇冠与 8 龙珠、
 * 11.2m 3D 扭转穹顶黑曜巨翼（含弯月水墨焰裙），以及 7.40m 外域分层变速巡航「太古小龙皇」。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallPresenceForm3Builder {
   private static final int FULL_DRAGON_SEGS = 36;
   private static final int LOD_DRAGON_SEGS = 16;
   private static final float BASE_ECLIPSE_R = 1.62F;
   private static final float BASE_ECLIPSE_RZ = 1.50F;
   private static final float BASE_CORONA_DISC_R = 3.74F;
   private static final float BASE_ACCRETION_IN_R = 1.88F;
   private static final float BASE_ACCRETION_OUT_R = 3.70F;
   private static final float ACCRETION_PITCH_RAD = 34.0F * Mth.DEG_TO_RAD;
   private static final float ACCRETION_ROLL_RAD = -12.0F * Mth.DEG_TO_RAD;
   // DraconicWingMesh 3D 扭转大尺度翼展系数：4.95m 对应开阔站立全幅 ~10.8m、全姿态 ~11.4m。
   private static final float BASE_WING_HALF_SPAN = 4.95F;

   /** 单次构建输出的三态雕塑、龙躯、双翼、暗焰裙、蚀日球顶点及新增龙首数量（跨帧复用）。 */
   public static final class Form3BuildCounts {
      public int solidVerts;
      public int dragonVerts;
      public int wingBodyVerts;
      public int wingFlameVerts;
      public int eclipseVerts;
      public int headsAdded;

      public void reset() {
         this.solidVerts = 0;
         this.dragonVerts = 0;
         this.wingBodyVerts = 0;
         this.wingFlameVerts = 0;
         this.eclipseVerts = 0;
         this.headsAdded = 0;
      }
   }

   // 太古小龙皇归一化截面半径曲线（7.40m 体量，胸颈饱满、尾段利落收锋）。
   private static final class EmperorProfile implements DraconicSpineBuilder.RadiusProfile {
      private static final float[] RADII = {
         0.148F, 0.180F, 0.194F, 0.170F, 0.142F, 0.130F, 0.136F, 0.112F, 0.086F, 0.064F, 0.044F
      };
      float scale;

      @Override
      public float radiusAt(float u) {
         float t = Mth.clamp(u, 0.0F, 1.0F) * 10.0F;
         int i = Math.min(9, (int)t);
         float s = t - i;
         return this.scale * Mth.lerp(s * s * (3.0F - 2.0F * s), RADII[i], RADII[i + 1]);
      }
   }

   private final EmperorProfile emperorProfile = new EmperorProfile();
   private final DraconicSpineBuilder spineBuilder = new DraconicSpineBuilder();
   private final DraconicWingMesh leftWingMesh = new DraconicWingMesh();
   private final DraconicWingMesh rightWingMesh = new DraconicWingMesh();
   private final DraconicWingMesh miniWingMesh = new DraconicWingMesh();
   private final NightfallMiniEmperorOrbit miniOrbit = new NightfallMiniEmperorOrbit();
   private final NightfallPresencePrimitives primitives = new NightfallPresencePrimitives();
   private final NightfallPresenceSovereignParts sovereignParts = new NightfallPresenceSovereignParts();
   private final NightfallPresenceForm3Parts form3Parts = new NightfallPresenceForm3Parts();

   private final Matrix4f basisMat = new Matrix4f();
   private final Matrix4f crownCenterMat = new Matrix4f();
   private final Matrix4f accretionMat = new Matrix4f();
   private final Matrix4f billboardMat = new Matrix4f();
   private final Matrix4f coreMat = new Matrix4f();
   private final Matrix4f workMat = new Matrix4f();
   private final Matrix4f dragonSpaceMat = new Matrix4f();

   private final Vector3f[] dragonPts = new Vector3f[FULL_DRAGON_SEGS + 1];
   private final Vector3f[] cachedCrownPeaks = new Vector3f[5];
   private final Vector3f[] cachedOrbCenters = new Vector3f[8];

   private final Vector3f tmpPos = new Vector3f();
   private final Vector3f tmpUp = new Vector3f();
   private final Vector3f tmpRight = new Vector3f();
   private final Vector3f tmpBack = new Vector3f();
   private final Vector3f tmpMiniBack = new Vector3f();
   private final Vector3f tmpCamDir = new Vector3f();

   public NightfallPresenceForm3Builder() {
      for (int i = 0; i <= FULL_DRAGON_SEGS; i++) {
         this.dragonPts[i] = new Vector3f();
      }
      for (int i = 0; i < this.cachedCrownPeaks.length; i++) {
         this.cachedCrownPeaks[i] = new Vector3f();
      }
      for (int i = 0; i < this.cachedOrbCenters.length; i++) {
         this.cachedOrbCenters[i] = new Vector3f();
      }
   }

   /**
    * 向立体雕塑、龙躯、双翼实体、暗焰拖裙与蚀日球缓冲追加三态背后法相，并写入小龙皇 V4 龙首槽位。
    */
   public void appendForm3Back(
      BufferBuilder solidBb,
      BufferBuilder dragonBb,
      BufferBuilder wingBodyBb,
      BufferBuilder wingFlameBb,
      BufferBuilder eclipseBb,
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      float alphaScale,
      @Nullable NightfallPresenceSpecs.HeadRenderSlot[] headSlots,
      int headOffset,
      int maxHeadSlots,
      Form3BuildCounts outCounts
   ) {
      outCounts.reset();
      NightfallPresencePhysics p = entry.physics;
      float w2 = p.finalFormWeight();
      float eff = p.effectiveAlpha() * alphaScale;
      float totalAlpha = eff * w2;
      if (w2 <= 0.02F || totalAlpha <= 0.015F) {
         return;
      }

      float cl = p.clearance();
      float t = p.periodicTimeSec();
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float hover = Mth.clamp(p.hoverSpring.value, 0.0F, 1.0F);
      float sprint = Mth.clamp(Math.max(p.sprintSpring.value, Math.max(p.elytraSpring.value, p.swimSpring.value)), 0.0F, 1.0F);
      float mountScale = 1.0F - 0.14F * p.mountFactor();
      int seedByte = (entry.entityId * 59 + 29) & 0xFF;
      int pulseByte = NightfallPresencePrimitives.toByte(combat);
      boolean simplified = entry.simplifiedLod;

      p.basis.writeCameraRelativeMatrix(frame.camera, this.basisMat);
      float upLag = Mth.clamp(p.lagUpSpring.value * 0.24F, -0.10F, 0.10F);
      float fwdLag = Mth.clamp(p.lagFwdSpring.value, -0.26F, 0.03F);
      float yawLagRad = Mth.clamp(p.yawLagSpring.value * 0.008F, -0.20F, 0.20F);

      int sVerts = 0;
      int dVerts = 0;
      int wBodyVerts = 0;
      int wFlameVerts = 0;
      int eVerts = 0;
      int addedHeads = 0;

      // 1. 高悬 3.24m 真球吞光死黑蚀日 + 34 度倾斜 Ø7.4m 吸积碎岩环 + 三维前抱拱穹 5 段碎裂皇冠 + 8 龙珠
      float crownSc = crownScaleOf(cl, w2, mountScale);
      float eclipseR = BASE_ECLIPSE_R * crownSc;
      this.computeCrownCenterMatrix(p, cl, w2, mountScale, t, upLag, fwdLag, yawLagRad);
      this.computeAccretionMatrix(t);

      eVerts += this.form3Parts.emitEclipseSphere(
         eclipseBb, this.crownCenterMat, eclipseR, BASE_ECLIPSE_RZ * crownSc,
         combat, 0.34F, totalAlpha, seedByte, simplified
      );

      sVerts += this.form3Parts.emitAccretionRockArcs(
         solidBb, this.accretionMat, crownSc, t, totalAlpha, seedByte, pulseByte, simplified
      );

      sVerts += this.form3Parts.emitShatteredCrown(
         solidBb, this.crownCenterMat, crownSc, t, totalAlpha, seedByte, pulseByte, simplified, this.cachedCrownPeaks
      );

      if (!simplified && totalAlpha > 0.10F) {
         this.crownCenterMat.transformPosition(0.0F, 0.0F, 0.0F, this.tmpPos);
         NightfallPresenceForm3Vfx.recordForm3Eclipse(
            entry.entityId, this.tmpPos.x, this.tmpPos.y, this.tmpPos.z, eclipseR, crownSc, frame.camera
         );
         NightfallPresenceForm3Vfx.recordForm3CrownPeaks(
            entry.entityId, this.cachedCrownPeaks, this.cachedCrownPeaks.length, frame.camera
         );
         NightfallPresenceForm3Vfx.recordForm3AccretionFrame(
            entry.entityId, this.accretionMat,
            BASE_ACCRETION_IN_R * crownSc, BASE_ACCRETION_OUT_R * crownSc, frame.camera
         );
      }

      // 上半 228 度三维前抱广弧（由左至右 0..7，对应 -24° -> +90° -> +204°）8 枚黑曜三爪托暗金熔核龙珠，下方 132 度敞开避准星
      int orbStacks = simplified ? 5 : 6;
      int orbSlices = simplified ? 8 : 10;
      int chargeMask = p.orbChargeMask();
      float holderScale = 1.04F * crownSc;
      float orbRad = NightfallPresencePrimitives.ORB_RADIUS * holderScale;
      for (int i = 0; i < 8; i++) {
         float u = i / 7.0F;
         // 局部 +X 为玩家左：radAng 从 -24°（+X 左下）扫过 +90°（+Y 正顶）至 +204°（-X 右下），索引 0..7 与碎冕 0..4 同为左到右
         float radAng = (-24.0F + u * 228.0F) * Mth.DEG_TO_RAD;
         float breath = Mth.sin(t * 1.9F - Math.abs(u - 0.5F) * 4.2F) * 0.062F * crownSc;
         float orbitR = 2.70F * crownSc + breath;
         float ox = Mth.cos(radAng) * orbitR;
         float oy = Mth.sin(radAng) * orbitR;
         float hugFrac = 1.0F - Mth.sin(radAng);
         float oz = (-0.06F + 0.72F * hugFrac + Mth.sin(t * 1.4F + i * 0.8F) * 0.042F) * crownSc;
         boolean charged = ((chargeMask >> i) & 1) != 0;

         this.workMat.set(this.crownCenterMat)
            .translate(ox, oy, oz)
            .rotateZ(radAng - Mth.HALF_PI);
         sVerts += this.primitives.emitDragonOrbHolder(
            solidBb, this.workMat, holderScale, totalAlpha, (seedByte + i * 23) & 0xFF, pulseByte, simplified
         );

         this.workMat.translate(0.0F, NightfallPresencePrimitives.ORB_CENTER * holderScale, 0.0F);
         this.workMat.transformPosition(0.0F, 0.0F, 0.0F, this.cachedOrbCenters[i]);
         float orbPulse = 0.94F + 0.07F * Mth.sin(t * 2.8F + i * 0.85F);
         float rScaled = orbRad * orbPulse;
         sVerts += this.primitives.emitFacetedOrb(
            solidBb, this.workMat, rScaled, rScaled, rScaled, orbStacks, orbSlices,
            charged ? NightfallPresencePrimitives.MAT_AMBER_ORB : NightfallPresencePrimitives.MAT_PURPLE_CRYSTAL,
            charged ? 0.92F : 0.62F, 1.0F, totalAlpha, (seedByte + 41 + i * 31) & 0xFF, pulseByte
         );

         if (!simplified && totalAlpha > 0.10F) {
            NightfallPresenceForm3Vfx.recordForm3Orb(
               entry.entityId, i,
               this.cachedOrbCenters[i].x, this.cachedOrbCenters[i].y, this.cachedOrbCenters[i].z,
               frame.camera
            );
         }
      }

      // 2. 腰背六瓣黑蚀龙心 + 重装黑曜下副翼甲羽（位于 F5 准星下方，左右巨翼主骨由此破体生出）
      float cl2 = cl * cl;
      float coreSc = (0.68F + 0.64F * cl) * w2 * mountScale;
      this.coreMat.set(this.basisMat)
         .translate(lateralOffset(p), (-0.06F + 0.18F * cl2) * w2 + Mth.sin(t * 2.0F) * 0.016F + upLag * 0.45F, -0.26F + fwdLag)
         .rotateY(yawLagRad * 0.65F);
      sVerts += this.form3Parts.emitSixPetalEclipseCore(
         solidBb, this.coreMat, coreSc, t, combat, totalAlpha, seedByte, pulseByte
      );
      float subWingScale = (0.14F + 0.86F * cl2) * w2 * mountScale;
      sVerts += this.form3Parts.emitArmoredSubWings(
         solidBb, this.coreMat, subWingScale, t, combat, totalAlpha, seedByte, pulseByte, simplified
      );

      // 3. 13.4m 3D 扭转穹顶六棱黑曜巨翼 + 弯月暗焰拖裙（伸出吸积星环两侧 3m，矿洞 cl=0.42 收拢至 |x|<=1.18m、y<=1.75m）
      float wingHalfSpan = wingHalfSpanOf(cl, w2, mountScale);
      float wingLift = Mth.clamp(hover + 0.44F * cl2 * (1.0F - sprint * 0.55F), 0.0F, 1.0F);
      float flapAmp = Mth.lerp(hover, 0.32F, 0.82F) + combat * 0.20F;
      float energy01 = 0.86F + 0.14F * combat;
      // 与 DraconicWingMesh 约定一致：basisRight = -left，basisUp = up，basisBack = back。
      Vec3 wingRootWorld = new Vec3(
         p.basis.anchorX + p.basis.left.x * lateralOffset(p) + p.basis.forward.x * fwdLag,
         p.basis.anchorY + 0.26F * cl2 + upLag * 0.45F,
         p.basis.anchorZ + p.basis.left.z * lateralOffset(p) + p.basis.forward.z * fwdLag
      );
      DraconicWingMesh.WingSpec leftSpec = new DraconicWingMesh.WingSpec(
         wingRootWorld, p.basis.right, p.basis.up, p.basis.back,
         -1.0F, wingHalfSpan, cl, p.wingFlapPhaseRad(), flapAmp,
         wingLift, sprint, 1.0F, energy01, 0.28F, totalAlpha, seedByte
      );
      DraconicWingMesh.WingSpec rightSpec = new DraconicWingMesh.WingSpec(
         wingRootWorld, p.basis.right, p.basis.up, p.basis.back,
         1.0F, wingHalfSpan, cl, p.wingFlapPhaseRad() - 0.18F, flapAmp,
         wingLift, sprint, 1.0F, energy01, 0.28F, totalAlpha, (seedByte + 67) & 0xFF
      );

      wBodyVerts += this.leftWingMesh.emitWingMesh(wingBodyBb, leftSpec, frame.camera, simplified);
      wBodyVerts += this.rightWingMesh.emitWingMesh(wingBodyBb, rightSpec, frame.camera, simplified);
      if (!simplified) {
         wFlameVerts += this.leftWingMesh.emitWingFlameMesh(wingFlameBb, leftSpec, frame.camera, false);
         wFlameVerts += this.rightWingMesh.emitWingFlameMesh(wingFlameBb, rightSpec, frame.camera, false);
      }
      if (!simplified && totalAlpha > 0.10F) {
         NightfallPresenceForm3Vfx.recordForm3WingPair(
            entry.entityId, this.leftWingMesh, this.rightWingMesh,
            p.leftWingDownImpulse(), p.rightWingDownImpulse(), frame.camera
         );
      }

      // 4. 7.40m 外域分层变速巡航「太古小龙皇」（带双材质微缩黑曜翼，浓郁黑曜帝紫 + 克制古金锋芒）
      int segs = simplified ? LOD_DRAGON_SEGS : FULL_DRAGON_SEGS;
      this.emperorProfile.scale = (0.18F + 0.82F * cl2) * w2 * mountScale;
      float action = combat * combat * (3.0F - 2.0F * combat);
      this.dragonSpaceMat.set(this.basisMat)
         .translate(lateralOffset(p) * 0.55F, upLag * 0.30F, fwdLag * 0.55F)
         .rotateY(yawLagRad * 0.45F);
      this.dragonSpaceMat.transformDirection(0.0F, 1.0F, 0.0F, this.tmpUp).normalize();

      this.miniOrbit.sample(this.dragonPts, segs, t, cl, action, w2 * mountScale, (seedByte & 31) * 0.19F);
      for (int i = 0; i <= segs; i++) {
         this.dragonSpaceMat.transformPosition(this.dragonPts[i]);
      }

      if (this.spineBuilder.computeFramesRelative(this.dragonPts, segs + 1, this.tmpUp, null)) {
         float surge01 = this.miniOrbit.lastSurge01();
         int dSeed = (seedByte + 137) & 0xFF;
         int dPulse = Math.round(112.0F + 90.0F * surge01 + 52.0F * action);
         DraconicSpineBuilder.SpineStyle style = new DraconicSpineBuilder.SpineStyle(
            DraconicSpineBuilder.DEFAULT_SIDES,
            1.28F,
            true,
            true,
            0.96F,
            true,
            0.66F * (0.28F + 0.72F * cl2) * w2 * mountScale,
            false,
            1.0F,
            0.94F + 0.06F * Math.max(surge01, action),
            0.32F,
            totalAlpha,
            dSeed,
            dPulse,
            218
         );

         dVerts += this.spineBuilder.emitOrbitMesh(
            dragonBb, this.emperorProfile, style, t * 1.12F, simplified, p.attackTime(), Math.max(action, surge01 * 0.65F)
         );

         // 第 4 节肩部挂接双材质微缩黑曜小龙翼（悠然慢拍 <-> 疾掠高频猛扇后掠）
         if (this.spineBuilder.frameCount() > 6) {
            int shoulderIdx = Math.min(this.spineBuilder.frameCount() - 2, simplified ? 2 : 4);
            Vector3f shRel = this.spineBuilder.pointAt(shoulderIdx);
            this.tmpMiniBack.set(this.spineBuilder.tangentAt(shoulderIdx)).normalize();
            this.tmpUp.set(this.spineBuilder.normalAt(shoulderIdx)).normalize();
            this.tmpRight.set(this.spineBuilder.binormalAt(shoulderIdx)).normalize();

            Vec3 miniRootWorld = new Vec3(
               frame.camera.x + shRel.x,
               frame.camera.y + shRel.y,
               frame.camera.z + shRel.z
            );
            float miniHalfSpan = (0.10F + 0.90F * cl2) * 0.82F * w2 * mountScale;
            float miniFlapPhase = this.miniOrbit.lastHeadTheta() * 6.5F;
            float miniFlapAmp = 0.28F + 0.68F * surge01 + 0.30F * action;
            float miniSweep = Mth.clamp(0.16F + 0.54F * surge01 + 0.20F * action, 0.0F, 1.0F);
            for (int side = -1; side <= 1; side += 2) {
               DraconicWingMesh.WingSpec miniSpec = new DraconicWingMesh.WingSpec(
                  miniRootWorld, this.tmpRight, this.tmpUp, this.tmpMiniBack,
                  (float)side, miniHalfSpan, cl, miniFlapPhase, miniFlapAmp,
                  Mth.clamp(1.0F - surge01 * 0.35F, 0.45F, 1.0F), miniSweep, 1.0F, 0.92F + 0.08F * surge01, 0.24F,
                  totalAlpha, (dSeed + (side < 0 ? 13 : 29)) & 0xFF
               );
               wBodyVerts += this.miniWingMesh.emitWingMesh(wingBodyBb, miniSpec, frame.camera, true);
            }
         }

         if (!simplified && totalAlpha > 0.12F) {
            if (surge01 > 0.58F || action > 0.45F) {
               float helixAlpha = totalAlpha * Mth.clamp(p.f5NearFadeVis(), 0.20F, 1.0F) * 0.68F;
               NightfallDragonVfxOverlay.INSTANCE.submitPresenceDragonHelices(
                  this.spineBuilder, this.emperorProfile, 1.0F, 0.26F, true, t * 1.15F, helixAlpha
               );
            }
            NightfallPresenceForm3Vfx.recordForm3MiniEmperor(entry.entityId, this.spineBuilder, surge01, frame.camera);
         }

         if (headSlots != null && this.spineBuilder.hasSculptedHead() && (headOffset + addedHeads) < maxHeadSlots) {
            NightfallPresenceSpecs.HeadRenderSlot slot = headSlots[headOffset + addedHeads];
            slot.skullMat.set(this.spineBuilder.headSkullMat());
            slot.jawMat.set(this.spineBuilder.headJawMat());
            slot.active = true;
            slot.formState01 = 1.0F;
            slot.goldMask01 = 0.32F;
            slot.alpha = totalAlpha;
            slot.f5Vis = p.f5NearFadeVis();
            slot.pulseByte = dPulse;
            slot.seedByte = dSeed;
            addedHeads++;
         }
      }

      outCounts.solidVerts = sVerts;
      outCounts.dragonVerts = dVerts;
      outCounts.wingBodyVerts = wBodyVerts;
      outCounts.wingFlameVerts = wFlameVerts;
      outCounts.eclipseVerts = eVerts;
      outCounts.headsAdded = addedHeads;
   }

   /**
    * 向半透明神性层缓冲追加三态蚀日相机朝向外溢日冕光盘（{@code Mode 5}）及碎冕外沿精简秩序紫霄雷弧。
    */
   public int appendForm3Sacred(
      BufferBuilder sacredBb,
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      float alphaScale
   ) {
      NightfallPresencePhysics p = entry.physics;
      float w2 = p.finalFormWeight();
      float totalAlpha = p.effectiveAlpha() * alphaScale * w2;
      if (w2 <= 0.02F || totalAlpha <= 0.015F) {
         return 0;
      }

      float cl = p.clearance();
      float t = p.periodicTimeSec();
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float mountScale = 1.0F - 0.14F * p.mountFactor();
      boolean simplified = entry.simplifiedLod;

      p.basis.writeCameraRelativeMatrix(frame.camera, this.basisMat);
      float upLag = Mth.clamp(p.lagUpSpring.value * 0.24F, -0.10F, 0.10F);
      float fwdLag = Mth.clamp(p.lagFwdSpring.value, -0.26F, 0.03F);
      float yawLagRad = Mth.clamp(p.yawLagSpring.value * 0.008F, -0.20F, 0.20F);

      int verts = 0;

      // 1. 相机朝向（Camera-Facing Billboard）外溢日冕光盘（半径 3.74m * crownSc，1.62/3.74=0.433 咬合火环内沿）
      // 沿球心到相机反方向后推 0.14m * crownSc，确保真球遮住内孔且三维前抱碎冕逆光立于日冕之前。
      float crownSc = crownScaleOf(cl, w2, mountScale);
      this.computeCrownCenterMatrix(p, cl, w2, mountScale, t, upLag, fwdLag, yawLagRad);
      this.computeCameraFacingBillboard(this.crownCenterMat, 0.14F * crownSc, this.billboardMat);
      verts += this.sovereignParts.emitSacredEclipseCoronaDisc(
         sacredBb, this.billboardMat, BASE_CORONA_DISC_R * crownSc,
         NightfallPresencePrimitives.toByte(0.45F + 0.45F * combat),
         totalAlpha * 0.96F
      );

      // 2. 碎裂皇冠 5 枚真实 3D 棘尖之间的精简秩序紫霄雷电弧（沿拱穹外沿有序跃动，不跨球心）
      if (!simplified) {
         float arcW = (0.105F + 0.035F * combat) * crownSc;
         float arcJit = (0.20F + 0.08F * combat) * crownSc;
         float arcAlpha = totalAlpha * (0.72F + 0.16F * combat);
         for (int i = 0; i < 4; i++) {
            verts += this.sovereignParts.emitSacredLightningArc(
               sacredBb, this.cachedCrownPeaks[i], this.cachedCrownPeaks[i + 1],
               arcW, arcJit, t, 31 + i * 19, 6, 255, (i == 1 || i == 2) ? 132 : 42, arcAlpha
            );
         }
      }
      return verts;
   }

   /**
    * 向独立吸积环缓冲写入 34 度大倾角三维黑曜引力吸积星环光盘（{@code Mode 6}，由 {@code NightfallPresenceForm3Pass} 双趟独立调度）。
    */
   public int appendForm3Accretion(
      BufferBuilder accretionBb,
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      float alphaScale
   ) {
      NightfallPresencePhysics p = entry.physics;
      float w2 = p.finalFormWeight();
      float totalAlpha = p.effectiveAlpha() * alphaScale * w2;
      if (w2 <= 0.02F || totalAlpha <= 0.015F) {
         return 0;
      }

      float cl = p.clearance();
      float t = p.periodicTimeSec();
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float mountScale = 1.0F - 0.14F * p.mountFactor();
      float crownSc = crownScaleOf(cl, w2, mountScale);

      p.basis.writeCameraRelativeMatrix(frame.camera, this.basisMat);
      float upLag = Mth.clamp(p.lagUpSpring.value * 0.24F, -0.10F, 0.10F);
      float fwdLag = Mth.clamp(p.lagFwdSpring.value, -0.26F, 0.03F);
      float yawLagRad = Mth.clamp(p.yawLagSpring.value * 0.008F, -0.20F, 0.20F);

      this.computeCrownCenterMatrix(p, cl, w2, mountScale, t, upLag, fwdLag, yawLagRad);
      this.computeAccretionMatrix(t);
      return this.sovereignParts.emitSacredAccretionRingDisc(
         accretionBb, this.accretionMat, BASE_ACCRETION_OUT_R * crownSc,
         NightfallPresencePrimitives.toByte(0.42F + 0.48F * combat),
         totalAlpha * 0.94F
      );
   }

   /**
    * Iris/Oculus 光影包下向 {@link ShadowProxy} 写入三态蚀日、倾斜星环、双巨翼与小龙皇阴影代理（50 Quads，加脚阵共 58 <= 64）。
    */
   public void recordShadowProxy(NightfallPresenceController.TrackedEntry entry) {
      NightfallPresencePhysics p = entry.physics;
      float w2 = p.finalFormWeight();
      float glideFade = 1.0F - Mth.clamp(Math.max(p.swimSpring.value, p.elytraSpring.value) * 0.85F, 0.0F, 0.85F);
      float vis = p.deployAlpha() * p.poseVisSpring.value * w2 * glideFade;
      if (vis <= 0.06F) {
         return;
      }
      ShadowProxy.PlayerSlot slot = ShadowProxy.INSTANCE.acquireForRecord(entry.entityId);
      if (slot == null) {
         return;
      }

      float cl = p.clearance();
      float mountScale = 1.0F - 0.14F * p.mountFactor();
      float crownSc = crownScaleOf(cl, w2, mountScale);
      float baseUp = NightfallPresenceSpecs.BASE_TORSO_UP + p.crouchSpring.value * NightfallPresenceSpecs.CROUCH_DROP_UP;
      float crownUp = baseUp + crownUpOffsetOf(cl, w2, mountScale);
      float crownBack = (0.34F + 1.01F * crownSc);
      float rBall = BASE_ECLIPSE_R * crownSc;

      // 1. 黑蚀日球体简化剪影（10 Quads）
      for (int i = 0; i < 10; i++) {
         float a0 = (i / 10.0F) * Mth.TWO_PI;
         float a1 = ((i + 1.0F) / 10.0F) * Mth.TWO_PI;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
         ShadowProxy.INSTANCE.addQuadBodyLocal(
            slot,
            0.0F, crownUp, crownBack,
            c0 * rBall, crownUp + s0 * rBall, crownBack,
            c1 * rBall, crownUp + s1 * rBall, crownBack,
            0.0F, crownUp, crownBack
         );
      }

      // 2. 34 度倾斜黑曜吸积星环简化剪影（8 Quads）
      float ringIn = 2.95F * crownSc;
      float ringOut = 3.68F * crownSc;
      float cosP = Mth.cos(ACCRETION_PITCH_RAD);
      float sinP = Mth.sin(ACCRETION_PITCH_RAD);
      for (int i = 0; i < 8; i++) {
         float a0 = (i / 8.0F) * Mth.TWO_PI;
         float a1 = ((i + 0.85F) / 8.0F) * Mth.TWO_PI;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
         ShadowProxy.INSTANCE.addQuadBodyLocal(
            slot,
            c0 * ringIn, crownUp - s0 * ringIn * sinP, crownBack - s0 * ringIn * cosP,
            c0 * ringOut, crownUp - s0 * ringOut * sinP, crownBack - s0 * ringOut * cosP,
            c1 * ringOut, crownUp - s1 * ringOut * sinP, crownBack - s1 * ringOut * cosP,
            c1 * ringIn, crownUp - s1 * ringIn * sinP, crownBack - s1 * ringIn * cosP
         );
      }

      // 3. 双侧 11.2m 黑曜巨翼简化剪影（每侧 12 Quads = 24 Quads）
      float halfSpan = wingHalfSpanOf(cl, w2, mountScale);
      float wingBack = 0.32F + (1.0F - cl) * 0.35F;
      for (int s = 0; s < 2; s++) {
         float side = (s == 0) ? 1.0F : -1.0F;
         float sx = side * 0.18F * w2;
         float sy = baseUp;
         float wx = side * halfSpan * 0.56F;
         float wy = baseUp + halfSpan * 0.48F * (0.42F + 0.58F * cl);
         float wz = wingBack + halfSpan * 0.24F;
         ShadowProxy.INSTANCE.addQuadBodyLocal(
            slot, sx, sy - 0.12F, wingBack, sx, sy + 0.12F, wingBack,
            wx, wy + 0.14F, wz, wx, wy - 0.14F, wz
         );
         ShadowProxy.INSTANCE.addQuadBodyLocal(
            slot, sx, sy - 0.10F, wingBack, wx, wy - 0.12F, wz,
            wx * 0.72F, baseUp - 0.25F, wz + 0.10F, sx, baseUp - 0.28F, wingBack
         );
         for (int f = 0; f < 5; f++) {
            float ang0 = (0.35F - f * 0.44F);
            float ang1 = (0.35F - (f + 1) * 0.44F);
            float len0 = halfSpan * (0.58F - f * 0.04F);
            float len1 = halfSpan * (0.54F - f * 0.04F);
            float t0x = wx + side * Mth.cos(ang0) * len0;
            float t0y = wy + Mth.sin(ang0) * len0;
            float t1x = wx + side * Mth.cos(ang1) * len1;
            float t1y = wy + Mth.sin(ang1) * len1;
            float tz = wz + 0.26F + f * 0.08F * cl;
            ShadowProxy.INSTANCE.addQuadBodyLocal(
               slot, wx, wy, wz, t0x, t0y, tz, t1x, t1y, tz, wx, wy, wz
            );
            ShadowProxy.INSTANCE.addQuadBodyLocal(
               slot, wx, wy, wz, t1x, t1y, tz, (t0x + t1x) * 0.5F, (t0y + t1y) * 0.5F - 0.12F, tz, wx, wy, wz
            );
         }
      }

      // 4. 太古小龙皇代理（8 Quads）
      this.basisMat.identity().translate(0.0F, baseUp, 0.0F);
      this.dragonSpaceMat.set(this.basisMat);
      int segs = entry.simplifiedLod ? LOD_DRAGON_SEGS : FULL_DRAGON_SEGS;
      this.miniOrbit.sample(this.dragonPts, segs, p.periodicTimeSec(), cl, p.combatSpring.value, w2 * mountScale, ((entry.entityId * 59 + 29) & 31) * 0.19F);
      for (int i = 0; i <= segs; i++) {
         this.dragonSpaceMat.transformPosition(this.dragonPts[i]);
      }
      float hw = 0.15F * (0.18F + 0.82F * cl * cl) * w2 * mountScale;
      for (int i = 0; i < 8; i++) {
         Vector3f a = this.dragonPts[i * segs / 8];
         Vector3f b = this.dragonPts[(i + 1) * segs / 8];
         ShadowProxy.INSTANCE.addQuadBodyLocal(slot,
            a.x, a.y - hw, -a.z, a.x, a.y + hw, -a.z,
            b.x, b.y + hw, -b.z, b.x, b.y - hw, -b.z);
      }
   }

   private static float lateralOffset(NightfallPresencePhysics p) {
      return -p.lagSideSpring.value * 0.20F;
   }

   // 矿洞深收拢曲线：开阔 cl=1.0 时 crownSc=1.0（真球蚀日圆心 y=4.30m / 碎冕主棘顶高 ~7.44m），cl=0.42 时压低至 maxY<=2.54m。
   private static float crownScaleOf(float cl, float w2, float mountScale) {
      return (0.068F + 0.932F * cl * cl) * w2 * mountScale;
   }

   private static float crownUpOffsetOf(float cl, float w2, float mountScale) {
      return (0.04F + 3.02F * cl * cl) * w2 * mountScale;
   }

   // 巨翼半展参数：cl=1.0 为 4.95m（开阔站立全展 ~13.5m、60° 顶视投影面积增至 2.5 倍），cl=0.42 收拢为 1.03m（含骨刃 |x|<=1.18m、y<=1.75m）。
   private static float wingHalfSpanOf(float cl, float w2, float mountScale) {
      return BASE_WING_HALF_SPAN * (0.038F + 0.962F * cl * cl) * w2 * mountScale;
   }

   private void computeCrownCenterMatrix(
      NightfallPresencePhysics p, float cl, float w2, float mountScale,
      float t, float upLag, float fwdLag, float yawLagRad
   ) {
      float crownSc = crownScaleOf(cl, w2, mountScale);
      float crownY = crownUpOffsetOf(cl, w2, mountScale);
      float breatheY = Mth.sin(t * 1.45F) * 0.036F * crownSc;
      float sprintPitch = Mth.lerp(p.sprintSpring.value, -0.04F, -0.14F);
      this.crownCenterMat.set(this.basisMat)
         .translate(lateralOffset(p), crownY + breatheY + upLag * 0.55F, -0.34F - 1.01F * crownSc + fwdLag)
         .rotateY(yawLagRad * 0.82F)
         .rotateX(sprintPitch + Mth.sin(t * 1.05F) * 0.022F);
   }

   /** 基于蚀日中心计算 34 度大倾角三维引力吸积星环矩阵（局部 XZ 为环面，+Y 为环法向）。 */
   private void computeAccretionMatrix(float t) {
      float wobbleX = Mth.sin(t * 0.42F) * 0.028F;
      float wobbleZ = Mth.cos(t * 0.36F) * 0.024F;
      this.accretionMat.set(this.crownCenterMat)
         .rotateX(ACCRETION_PITCH_RAD + wobbleX)
         .rotateZ(ACCRETION_ROLL_RAD + wobbleZ);
   }

   /**
    * 构造相机朝向正交公告牌矩阵，将局部 XY 平面垂直对准当前视点，并沿视线反方向后推 {@code pushBackMeters}。
    */
   private void computeCameraFacingBillboard(Matrix4f centerMat, float pushBackMeters, Matrix4f outMat) {
      centerMat.transformPosition(0.0F, 0.0F, 0.0F, this.tmpPos);
      this.tmpCamDir.set(-this.tmpPos.x, -this.tmpPos.y, -this.tmpPos.z);
      float len2 = this.tmpCamDir.lengthSquared();
      if (len2 > 1.0E-6F) {
         this.tmpCamDir.mul(1.0F / Mth.sqrt(len2));
      } else {
         this.tmpCamDir.set(0.0F, 0.0F, 1.0F);
      }
      if (Math.abs(this.tmpCamDir.y) < 0.96F) {
         this.tmpUp.set(0.0F, 1.0F, 0.0F);
      } else {
         centerMat.transformDirection(0.0F, 1.0F, 0.0F, this.tmpUp);
         if (this.tmpUp.lengthSquared() < 1.0E-6F) {
            this.tmpUp.set(0.0F, 0.0F, -1.0F);
         }
      }
      this.tmpRight.set(this.tmpUp).cross(this.tmpCamDir);
      float rLen2 = this.tmpRight.lengthSquared();
      if (rLen2 > 1.0E-6F) {
         this.tmpRight.mul(1.0F / Mth.sqrt(rLen2));
      } else {
         this.tmpRight.set(1.0F, 0.0F, 0.0F);
      }
      this.tmpUp.set(this.tmpCamDir).cross(this.tmpRight).normalize();

      float px = this.tmpPos.x - this.tmpCamDir.x * pushBackMeters;
      float py = this.tmpPos.y - this.tmpCamDir.y * pushBackMeters;
      float pz = this.tmpPos.z - this.tmpCamDir.z * pushBackMeters;
      outMat.set(
         this.tmpRight.x, this.tmpRight.y, this.tmpRight.z, 0.0F,
         this.tmpUp.x, this.tmpUp.y, this.tmpUp.z, 0.0F,
         this.tmpCamDir.x, this.tmpCamDir.y, this.tmpCamDir.z, 0.0F,
         px, py, pz, 1.0F
      );
   }
}
