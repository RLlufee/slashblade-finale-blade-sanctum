package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.DraconicSpineBuilder;
import QWQ.QingYi.annihilationblade.nightfall_dragon.render.engine.NightfallDragonVfxOverlay;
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
 * 魔龙夜陨二态觉醒复苏大尺度背后神域构建器。
 * <p>
 * 开阔空地释放 5.5~6.5m 级神君法相：背心悬浮黑曜帝金菱框龙印核、头顶上方三重浮空帝王雷霆天轮
 * （含 30 度斜倾星轨副环与双层立式神光轮）、左右各 6 柄 1.48~2.95m 巨型悬空逆鳞神剑羽阵、
 * 巨轮与巨剑间常驻立体交叉雷电结界弧，以及在全身正交基中独立盘升的双 6.60m 太古紫金巨龙；
 * 3 格矿洞内随净空系数自动深收拢至安全界内。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallPresenceForm2Builder {
   private static final int FULL_DRAGON_SEGS = 42;
   private static final int LOD_DRAGON_SEGS = 18;
   private static final int RIBBON_POINTS = 8;

   // 左右各 6 柄巨型悬空逆鳞神剑参数（0..3 上翼 1.62~2.95m 平行飞羽巨剑，4..5 下翼抬掠巨尾翎）
   private static final float[] BLADE_ROOT_X = {1.36F, 1.54F, 1.60F, 1.48F, 1.24F, 0.96F};
   private static final float[] BLADE_ROOT_Y = {2.12F, 1.66F, 1.16F, 0.68F, 0.14F, -0.18F};
   private static final float[] BLADE_ROOT_Z = {-1.02F, -1.08F, -1.14F, -1.18F, -1.10F, -1.04F};
   // 绕局部 Z 轴负旋角（弧度），下翼倾角 <= 1.82 rad 以免下刃戳入圣阵地面
   private static final float[] BLADE_TILT_RAD = {0.74F, 0.89F, 1.04F, 1.18F, 1.58F, 1.82F};
   private static final float[] BLADE_LEN = {2.95F, 2.48F, 2.02F, 1.62F, 1.85F, 1.48F};
   private static final float[] BLADE_WID = {1.92F, 1.78F, 1.62F, 1.46F, 1.50F, 1.34F};

   /** 单次构建输出的雕塑顶点、龙躯顶点及新增龙首槽数量（跨帧复用）。 */
   public static final class BuildCounts {
      public int solidVerts;
      public int dragonVerts;
      public int headsAdded;

      public void reset() {
         this.solidVerts = 0;
         this.dragonVerts = 0;
         this.headsAdded = 0;
      }
   }

   // 沿归一化体长分段缓动龙躯半径，按 6.60m 巨龙等比加粗至 ~1.75 倍。
   private static final class OrbitProfile implements DraconicSpineBuilder.RadiusProfile {
      private static final float[] RADII = {
         0.158F, 0.192F, 0.208F, 0.182F, 0.150F, 0.136F, 0.144F, 0.119F, 0.091F, 0.068F, 0.049F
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

   private final OrbitProfile profile = new OrbitProfile();
   private final DraconicSpineBuilder spineBuilder = new DraconicSpineBuilder();
   private final NightfallAwakenedCore core = new NightfallAwakenedCore();
   private final NightfallDragonOrbit orbit = new NightfallDragonOrbit();
   private final NightfallPresenceSovereignParts sovereignParts = new NightfallPresenceSovereignParts();

   private final Matrix4f basisMat = new Matrix4f();
   private final Matrix4f coreMat = new Matrix4f();
   private final Matrix4f haloMat = new Matrix4f();
   private final Matrix4f wingFrameMat = new Matrix4f();
   private final Matrix4f bladeMat = new Matrix4f();
   private final Matrix4f dragonSpaceMat = new Matrix4f();

   private final Vector3f[] dragonPts = new Vector3f[FULL_DRAGON_SEGS + 1];
   private final Vector3f[] ribbonPts = new Vector3f[RIBBON_POINTS];
   private final Vector3f[] ribbonHalfW = new Vector3f[RIBBON_POINTS];
   private final Vector3f[] cachedBladeTips = new Vector3f[12];
   private final Vector3f tmpPos = new Vector3f();
   private final Vector3f tmpUp = new Vector3f();
   private final Vector3f tmpArcA = new Vector3f();
   private final Vector3f tmpArcB = new Vector3f();

   public NightfallPresenceForm2Builder() {
      for (int i = 0; i <= FULL_DRAGON_SEGS; i++) {
         this.dragonPts[i] = new Vector3f();
      }
      for (int i = 0; i < RIBBON_POINTS; i++) {
         this.ribbonPts[i] = new Vector3f();
         this.ribbonHalfW[i] = new Vector3f();
      }
      for (int i = 0; i < this.cachedBladeTips.length; i++) {
         this.cachedBladeTips[i] = new Vector3f();
      }
   }

   /**
    * 向立体雕塑缓冲与 D1 龙躯缓冲追加该玩家的二态背后神域，并写入外轨双巨龙 V4 雕塑龙首槽位。
    */
   public void appendForm2Back(
      BufferBuilder solidBb,
      BufferBuilder dragonBb,
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      float alphaScale,
      @Nullable NightfallPresenceSpecs.HeadRenderSlot[] headSlots,
      int headOffset,
      int maxHeadSlots,
      BuildCounts outCounts
   ) {
      outCounts.reset();
      NightfallPresencePhysics p = entry.physics;
      float w1 = p.awakenedFormWeight();
      float eff = p.effectiveAlpha() * alphaScale;
      float totalAlpha = eff * w1;
      if (w1 <= 0.02F || totalAlpha <= 0.015F) {
         return;
      }

      float cl = p.clearance();
      float t = p.periodicTimeSec();
      float combat = Mth.clamp(p.combatSpring.value, 0.0F, 1.0F);
      float mountScale = 1.0F - 0.14F * p.mountFactor();
      int seedByte = (entry.entityId * 43 + 19) & 0xFF;
      int pulseByte = NightfallPresencePrimitives.toByte(combat);
      boolean simplified = entry.simplifiedLod;

      p.basis.writeCameraRelativeMatrix(frame.camera, this.basisMat);
      float upLag = Mth.clamp(p.lagUpSpring.value * 0.24F, -0.10F, 0.10F);
      float fwdLag = Mth.clamp(p.lagFwdSpring.value, -0.26F, 0.03F);
      float yawLagRad = Mth.clamp(p.yawLagSpring.value * 0.008F, -0.20F, 0.20F);

      int sVerts = 0;

      // 1. 背心下锚点：1.55x 悬浮黑曜帝金菱框龙印核（稳居巨型天轮底环正下方，与巨轮错开）
      float coreScale = (0.72F + 0.83F * cl) * w1 * mountScale;
      this.coreMat.set(this.basisMat)
         .translate(lateralOffset(p), -0.18F + Mth.sin(t * 2.1F) * 0.018F + upLag * 0.45F, -0.58F + fwdLag)
         .rotateY(yawLagRad * 0.65F);
      sVerts += this.core.append(solidBb, this.coreMat, coreScale, t, combat, totalAlpha, seedByte);

      // 2. 头后高空：三重浮空帝王雷霆天轮（主外轮 r=1.65m、内符轮 r=1.24m、斜倾副环 r=1.92m，龙冕冲至 5.1m+）
      float haloScale = haloScaleOf(cl, w1, mountScale);
      float outerR = 1.65F * haloScale;
      float innerR = 1.24F * haloScale;
      this.computeHaloMatrix(p, haloScale, t, upLag, fwdLag, yawLagRad);
      sVerts += this.sovereignParts.emitDualImperialHalo(
         solidBb, this.haloMat, outerR, innerR,
         t * 0.18F, -t * 0.28F, haloScale, totalAlpha, seedByte, pulseByte, simplified
      );

      if (!simplified && totalAlpha > 0.10F) {
         this.haloMat.transformPosition(0.0F, 0.0F, 0.0F, this.tmpPos);
         NightfallPresenceVfxBridge.recordForm2Halo(
            entry.entityId, this.tmpPos.x, this.tmpPos.y, this.tmpPos.z, outerR, haloScale, frame.camera
         );
      }

      // 3. 左右各 6 柄 1.48~2.95m 巨型悬空逆鳞神剑羽阵（全展宽 ~6.4m、顶高 ~5.2m）
      float wingScale = wingScaleOf(cl, w1, mountScale);
      float combatExpand = 1.0F + 0.10F * combat;
      float combatVib = Mth.sin(t * 26.0F) * 0.016F * combat * combat;
      for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
         float side = (sideIdx == 0) ? 1.0F : -1.0F;
         this.computeWingFrame(p, sideIdx, wingScale, fwdLag, upLag, yawLagRad);
         for (int i = 0; i < 6; i++) {
            this.computeBladeMatrix(i, side, wingScale, combatExpand, t, combat, combatVib);
            sVerts += this.sovereignParts.emitSovereignBlade(
               solidBb, this.bladeMat, side, i, totalAlpha,
               (seedByte + sideIdx * 53 + i * 19) & 0xFF, pulseByte, simplified
            );
            if (!simplified && totalAlpha > 0.10F) {
               this.bladeMat.transformPosition(0.084F, 1.00F, -0.080F * side, this.tmpPos);
               NightfallPresenceVfxBridge.recordForm2BladeTip(
                  entry.entityId, sideIdx * 6 + i, this.tmpPos.x, this.tmpPos.y, this.tmpPos.z, frame.camera
               );
            }
         }
      }

      // 4. 独立全身双螺旋盘天太古紫金双巨龙（6.60m 长、1.75x 体径，矿洞深收拢压回 r <= 1.32m）
      int dVerts = 0;
      int addedHeads = 0;
      int segs = simplified ? LOD_DRAGON_SEGS : FULL_DRAGON_SEGS;
      float radialScale = dragonRadialScale(cl, w1, mountScale);
      float heightScale = dragonHeightScale(cl, w1, mountScale);
      float lengthScale = dragonLengthScale(cl, w1, mountScale);
      this.profile.scale = (0.34F + 0.66F * cl) * w1 * mountScale;
      float action = combat * combat * (3.0F - 2.0F * combat);
      boolean submitHelix = !simplified && totalAlpha > 0.12F;

      this.computeDragonSpaceMatrix(p, fwdLag, upLag, yawLagRad);
      this.dragonSpaceMat.transformDirection(0.0F, 1.0F, 0.0F, this.tmpUp).normalize();

      for (int d = 0; d < 2; d++) {
         this.sampleDragon(p, d, segs, radialScale, heightScale, lengthScale);
         if (!this.spineBuilder.computeFramesRelative(this.dragonPts, segs + 1, this.tmpUp, null)) {
            continue;
         }

         float dForm = (d == 0) ? 0.0F : 0.50F;
         float dGold = (d == 0) ? 0.0F : 0.98F;
         int dSeed = (seedByte + d * 97) & 0xFF;
         int dPulse = Math.round(124.0F + 130.0F * action);
         DraconicSpineBuilder.SpineStyle style = new DraconicSpineBuilder.SpineStyle(
            DraconicSpineBuilder.DEFAULT_SIDES,
            1.28F,
            true,
            true,
            0.96F,
            true,
            0.68F * lengthScale,
            false,
            dForm,
            0.96F + 0.04F * action,
            dGold,
            totalAlpha,
            dSeed,
            dPulse,
            220
         );

         dVerts += this.spineBuilder.emitOrbitMesh(
            dragonBb, this.profile, style, t + d * 0.83F, simplified, p.attackTime(), action
         );

         if (submitHelix) {
            float helixAlpha = totalAlpha * Mth.clamp(p.f5NearFadeVis(), 0.22F, 1.0F);
            NightfallDragonVfxOverlay.INSTANCE.submitPresenceDragonHelices(
               this.spineBuilder, this.profile, 0.50F, dGold, action > 0.35F, t + d * 1.17F, helixAlpha
            );
            NightfallPresenceVfxBridge.recordDragonAnchors(entry.entityId, d, this.spineBuilder, frame.camera);
         }

         if (headSlots != null && this.spineBuilder.hasSculptedHead() && (headOffset + addedHeads) < maxHeadSlots) {
            NightfallPresenceSpecs.HeadRenderSlot slot = headSlots[headOffset + addedHeads];
            slot.skullMat.set(this.spineBuilder.headSkullMat());
            slot.jawMat.set(this.spineBuilder.headJawMat());
            slot.active = true;
            slot.formState01 = dForm;
            slot.goldMask01 = dGold;
            slot.alpha = totalAlpha;
            slot.f5Vis = p.f5NearFadeVis();
            slot.pulseByte = dPulse;
            slot.seedByte = dSeed;
            addedHeads++;
         }
      }

      outCounts.solidVerts = sVerts;
      outCounts.dragonVerts = dVerts;
      outCounts.headsAdded = addedHeads;
   }

   /**
    * 向半透明神性层缓冲追加双层巨型立式神光轮、十二巨剑灵光羽幕、长空古篆神带与常驻交叉雷电结界弧。
    */
   public int appendForm2Sacred(
      BufferBuilder sacredBb,
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      float alphaScale
   ) {
      NightfallPresencePhysics p = entry.physics;
      float w1 = p.awakenedFormWeight();
      float totalAlpha = p.effectiveAlpha() * alphaScale * w1;
      if (w1 <= 0.02F || totalAlpha <= 0.015F) {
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

      // 1. 双层巨型立式神光轮（主光轮 r=1.92m + 外圈星芒大光轮 r=2.25m，均保留中心大空洞避准星）
      float haloScale = haloScaleOf(cl, w1, mountScale);
      this.computeHaloMatrix(p, haloScale, t, upLag, fwdLag, yawLagRad);
      this.haloMat.translate(0.0F, 0.0F, -0.06F);
      verts += this.sovereignParts.emitSacredHaloDisc(
         sacredBb, this.haloMat, 1.92F * haloScale, 128, 176, totalAlpha * 0.90F
      );
      if (!simplified) {
         this.haloMat.translate(0.0F, 0.0F, -0.06F);
         verts += this.sovereignParts.emitSacredHaloDisc(
            sacredBb, this.haloMat, 2.25F * haloScale, 128, 224, totalAlpha * 0.56F
         );
         this.haloMat.translate(0.0F, 0.0F, 0.12F);
      } else {
         this.haloMat.translate(0.0F, 0.0F, 0.06F);
      }

      // 2. 十二巨型神剑灵光羽幕（同步缓存剑尖坐标供常驻交叉雷电结界弧使用）
      float wingScale = wingScaleOf(cl, w1, mountScale);
      float combatExpand = 1.0F + 0.10F * combat;
      float combatVib = Mth.sin(t * 26.0F) * 0.016F * combat * combat;
      int bladeStep = simplified ? 2 : 1;
      for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
         float side = (sideIdx == 0) ? 1.0F : -1.0F;
         this.computeWingFrame(p, sideIdx, wingScale, fwdLag, upLag, yawLagRad);
         for (int i = 0; i < 6; i += bladeStep) {
            this.computeBladeMatrix(i, side, wingScale, combatExpand, t, combat, combatVib);
            int accent = ((i & 1) == 0) ? 226 : 72;
            verts += this.sovereignParts.emitSacredWingVeil(
               sacredBb, this.bladeMat, 0.185F, 0.14F, 1.16F, -0.036F * side,
               128, accent, totalAlpha * (i < 4 ? 0.76F : 0.58F)
            );
            this.bladeMat.transformPosition(0.084F, 0.96F, -0.080F * side, this.cachedBladeTips[sideIdx * 6 + i]);
         }
      }

      // 3. 常驻立体交叉紫金雷电结界弧（vSacredMode = 4，贯穿主龙冕、巨天轮与 12 巨剑神翼）
      if (!simplified) {
         float arcW = (0.14F + 0.05F * combat) * haloScale;
         float arcJit = (0.22F + 0.10F * combat) * haloScale;
         float outerR = 1.65F * haloScale;
         float arcAlpha = totalAlpha * (0.86F + 0.14F * combat);

         // 龙冕顶锋 -> 左右最上巨剑锋尖（撑起 6m 宽天穹雷幕）
         this.haloMat.transformPosition(0.0F, outerR + 0.85F * haloScale, 0.0F, this.tmpArcA);
         verts += this.sovereignParts.emitSacredLightningArc(
            sacredBb, this.tmpArcA, this.cachedBladeTips[0], arcW * 1.15F, arcJit, t, 11, 7, 128, 72, arcAlpha
         );
         verts += this.sovereignParts.emitSacredLightningArc(
            sacredBb, this.tmpArcA, this.cachedBladeTips[6], arcW * 1.15F, arcJit, t, 23, 7, 128, 228, arcAlpha
         );

         // 左右侧翼：主剑尖链式跃雷 + 巨轮外缘向中下巨剑劈射分叉雷弧
         for (int s = 0; s < 2; s++) {
            int base = s * 6;
            int sideAccent = (s == 0) ? 74 : 226;
            int altAccent = (s == 0) ? 216 : 86;
            verts += this.sovereignParts.emitSacredLightningArc(
               sacredBb, this.cachedBladeTips[base], this.cachedBladeTips[base + 2],
               arcW, arcJit * 0.85F, t, 41 + s * 17, 6, 128, sideAccent, arcAlpha * 0.92F
            );
            verts += this.sovereignParts.emitSacredLightningArc(
               sacredBb, this.cachedBladeTips[base + 1], this.cachedBladeTips[base + 4],
               arcW * 0.95F, arcJit * 0.90F, t, 67 + s * 19, 6, 128, altAccent, arcAlpha * 0.88F
            );
            float haloSign = (s == 0) ? 1.0F : -1.0F;
            this.haloMat.transformPosition(haloSign * outerR, 0.25F * haloScale, 0.0F, this.tmpArcB);
            verts += this.sovereignParts.emitSacredLightningArc(
               sacredBb, this.tmpArcB, this.cachedBladeTips[base + 3],
               arcW * 0.90F, arcJit * 0.80F, t, 97 + s * 23, 5, 128, sideAccent, arcAlpha * 0.85F
            );
         }

         // 4. 左右 2 道 3.8m 宽幅十字双面悬空古篆神带（位于背后外域 z <= -1.05m，不绕胸前）
         float drag = Mth.lerp(Mth.clamp(Math.max(p.sprintSpring.value, p.elytraSpring.value), 0.0F, 1.0F),
            0.22F + 0.16F * p.hoverSpring.value, 0.80F);
         for (int sideIdx = 0; sideIdx < 2; sideIdx++) {
            float side = (sideIdx == 0) ? 1.0F : -1.0F;
            for (int k = 0; k < RIBBON_POINTS; k++) {
               float u = k / (float)(RIBBON_POINTS - 1);
               float wave = Mth.sin(t * 2.5F - u * 4.4F + sideIdx * 1.9F);
               float lx = side * (1.55F + 1.25F * Mth.sin(u * Mth.PI * 0.82F) + 0.18F * wave) * wingScale;
               float ly = (1.65F - 2.35F * u + 0.14F * Mth.cos(t * 2.0F - u * 3.5F)) * haloScale;
               float lz = (-1.12F - 0.65F * u * (0.45F + drag) + 0.12F * wave * u) * wingScale + fwdLag;
               this.basisMat.transformPosition(lx, ly, lz, this.ribbonPts[k]);
               float hw = (0.14F + 0.07F * Mth.sin(u * Mth.PI)) * wingScale;
               this.basisMat.transformDirection(0.0F, hw, 0.0F, this.ribbonHalfW[k]);
            }
            verts += this.sovereignParts.emitSacredRibbonStrip(
               sacredBb, this.ribbonPts, this.ribbonHalfW, RIBBON_POINTS,
               128, sideIdx == 0 ? 86 : 222, totalAlpha * 0.64F
            );
         }
      }
      return verts;
   }

   /**
    * Iris/Oculus 光影包下向 {@link ShadowProxy} 写入二态巨型天轮、十二巨剑与双巨龙阴影代理（36 Quads）。
    */
   public void recordShadowProxy(NightfallPresenceController.TrackedEntry entry) {
      NightfallPresencePhysics p = entry.physics;
      float w1 = p.awakenedFormWeight();
      float glideFade = 1.0F - Mth.clamp(Math.max(p.swimSpring.value, p.elytraSpring.value) * 0.85F, 0.0F, 0.85F);
      float vis = p.deployAlpha() * p.poseVisSpring.value * w1 * glideFade;
      if (vis <= 0.06F) {
         return;
      }
      ShadowProxy.PlayerSlot slot = ShadowProxy.INSTANCE.acquireForRecord(entry.entityId);
      if (slot == null) {
         return;
      }

      float cl = p.clearance();
      float mountScale = 1.0F - 0.14F * p.mountFactor();
      float haloScale = haloScaleOf(cl, w1, mountScale);
      float wingScale = wingScaleOf(cl, w1, mountScale);
      float baseUp = NightfallPresenceSpecs.BASE_TORSO_UP + p.crouchSpring.value * NightfallPresenceSpecs.CROUCH_DROP_UP;
      float backBase = Mth.lerp(p.sprintSpring.value, 1.02F, 1.18F) * haloScale;

      // 1. 巨型帝王天轮简化阴影圈（12 Quads）
      float haloUp = baseUp + 1.24F * haloScale;
      float ringR = 1.65F * haloScale;
      float band = 0.11F * haloScale;
      for (int i = 0; i < 12; i++) {
         float a0 = (i / 12.0F) * Mth.TWO_PI;
         float a1 = ((i + 0.80F) / 12.0F) * Mth.TWO_PI;
         float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
         ShadowProxy.INSTANCE.addQuadBodyLocal(
            slot,
            c0 * (ringR - band), haloUp + s0 * (ringR - band), backBase,
            c0 * (ringR + band), haloUp + s0 * (ringR + band), backBase,
            c1 * (ringR + band), haloUp + s1 * (ringR + band), backBase,
            c1 * (ringR - band), haloUp + s1 * (ringR - band), backBase
         );
      }

      // 2. 左右 12 柄巨型悬空神剑简化代理（12 Quads）
      for (int s = 0; s < 2; s++) {
         float side = (s == 0) ? 1.0F : -1.0F;
         for (int i = 0; i < 6; i++) {
            float x0 = side * BLADE_ROOT_X[i] * wingScale;
            float y0 = baseUp + BLADE_ROOT_Y[i] * wingScale;
            float ang = BLADE_TILT_RAD[i];
            float len = BLADE_LEN[i] * wingScale;
            float x1 = x0 + side * Mth.sin(ang) * len;
            float y1 = y0 + Mth.cos(ang) * len;
            float hw = 0.085F * BLADE_WID[i] * wingScale;
            ShadowProxy.INSTANCE.addQuadBodyLocal(
               slot,
               x0, y0 - hw, backBase + 0.08F,
               x0, y0 + hw, backBase + 0.08F,
               x1, y1 + hw * 0.35F, backBase + 0.22F,
               x1, y1 - hw * 0.35F, backBase + 0.22F
            );
         }
      }

      // 3. 独立双巨龙代理（每龙 6 段 = 12 Quads，投影坐标背向为 +Z）
      this.basisMat.identity().translate(0.0F, baseUp, 0.0F);
      this.dragonSpaceMat.set(this.basisMat);
      int segs = entry.simplifiedLod ? LOD_DRAGON_SEGS : FULL_DRAGON_SEGS;
      float radialScale = dragonRadialScale(cl, w1, mountScale);
      float heightScale = dragonHeightScale(cl, w1, mountScale);
      float lengthScale = dragonLengthScale(cl, w1, mountScale);
      float hw = 0.16F * wingScale;
      for (int d = 0; d < 2; d++) {
         this.sampleDragon(p, d, segs, radialScale, heightScale, lengthScale);
         for (int i = 0; i < 6; i++) {
            Vector3f a = this.dragonPts[i * segs / 6];
            Vector3f b = this.dragonPts[(i + 1) * segs / 6];
            ShadowProxy.INSTANCE.addQuadBodyLocal(slot,
               a.x, a.y - hw, -a.z, a.x, a.y + hw, -a.z,
               b.x, b.y + hw, -b.z, b.x, b.y - hw, -b.z);
         }
      }
   }

   private static float lateralOffset(NightfallPresencePhysics p) {
      return -p.lagSideSpring.value * 0.20F;
   }

   // 深收拢缩放曲线：开阔空地 cl=1.0 返回 1.0，3 格矿洞 cl=0.42 收拢至 ~0.34~0.42 以防穿顶插墙。
   private static float haloScaleOf(float cl, float w1, float mountScale) {
      return (0.04F + 0.96F * cl * cl) * w1 * mountScale;
   }

   private static float wingScaleOf(float cl, float w1, float mountScale) {
      return (0.06F + 0.94F * cl * cl) * w1 * mountScale;
   }

   private static float dragonRadialScale(float cl, float w1, float mountScale) {
      return (0.08F + 0.92F * cl * cl) * w1 * mountScale;
   }

   private static float dragonHeightScale(float cl, float w1, float mountScale) {
      return (0.10F + 0.90F * cl * cl) * w1 * mountScale;
   }

   private static float dragonLengthScale(float cl, float w1, float mountScale) {
      return (0.18F + 0.82F * cl * cl) * w1 * mountScale;
   }

   private void computeHaloMatrix(
      NightfallPresencePhysics p, float haloScale, float t, float upLag, float fwdLag, float yawLagRad
   ) {
      float breatheY = Mth.sin(t * 1.55F) * 0.032F * haloScale;
      float sprintPitch = Mth.lerp(p.sprintSpring.value, -0.05F, -0.14F);
      this.haloMat.set(this.basisMat)
         .translate(lateralOffset(p), 1.24F * haloScale + breatheY + upLag * 0.55F, -0.45F - 0.60F * haloScale + fwdLag)
         .rotateY(yawLagRad * 0.85F)
         .rotateX(sprintPitch + Mth.sin(t * 1.10F) * 0.025F);
   }

   private void computeWingFrame(
      NightfallPresencePhysics p, int sideIdx, float wingScale, float fwdLag, float upLag, float yawLagRad
   ) {
      float side = (sideIdx == 0) ? 1.0F : -1.0F;
      float glide = Math.max(p.elytraSpring.value, p.swimSpring.value);
      float fold = Mth.lerp(Mth.clamp(Math.max(p.sprintSpring.value, glide), 0.0F, 1.0F),
         -0.06F * p.hoverSpring.value, 0.44F) + (1.0F - p.clearance()) * 0.45F;
      float armorRoom = 0.045F * p.chestArmorSpring.value + 0.030F * p.crouchSpring.value;

      this.wingFrameMat.set(this.basisMat)
         .translate(lateralOffset(p) + side * armorRoom, upLag * 0.45F, fwdLag - fold * 0.14F)
         .rotateY(side * (0.12F + fold * 0.42F) + yawLagRad * 0.72F)
         .rotateX(0.04F + fold * 0.14F);
      if (side < 0.0F) {
         // 使用纯刚体 Y 轴 180 度镜像（行列式 +1），确保左右巨剑法线与受光对称。
         this.wingFrameMat.rotateY(Mth.PI);
      }
   }

   private void computeBladeMatrix(
      int index, float side, float wingScale, float combatExpand, float t, float combat, float combatVib
   ) {
      float wave = Mth.sin(t * 2.05F - index * 0.56F);
      float floatY = wave * 0.055F * wingScale;
      float rx = BLADE_ROOT_X[index] * wingScale * combatExpand;
      float ry = BLADE_ROOT_Y[index] * wingScale + floatY;
      float rz = side * (-0.42F + (BLADE_ROOT_Z[index] + 0.42F) * wingScale);
      float tiltZ = -(BLADE_TILT_RAD[index] + wave * 0.028F - combat * 0.08F + combatVib);
      float yawIn = side * (0.10F + index * 0.025F - combat * 0.18F);

      this.bladeMat.set(this.wingFrameMat)
         .translate(rx, ry, rz)
         .rotateY(yawIn)
         .rotateX(side * (0.06F + index * 0.02F))
         .rotateZ(tiltZ)
         .scale(BLADE_WID[index] * wingScale, BLADE_LEN[index] * wingScale * combatExpand, BLADE_WID[index] * wingScale);
   }

   private void computeDragonSpaceMatrix(
      NightfallPresencePhysics p, float fwdLag, float upLag, float yawLagRad
   ) {
      this.dragonSpaceMat.set(this.basisMat)
         .translate(lateralOffset(p) * 0.65F, upLag * 0.35F, fwdLag * 0.60F)
         .rotateY(yawLagRad * 0.55F);
   }

   private void sampleDragon(
      NightfallPresencePhysics p, int d, int segs, float radialScale, float heightScale, float lengthScale
   ) {
      this.orbit.sample(this.dragonPts, segs, p.orbitPhase(), d, p.diveStrength(), radialScale, heightScale, lengthScale);
      for (int i = 0; i <= segs; i++) {
         this.dragonSpaceMat.transformPosition(this.dragonPts[i]);
      }
   }
}
