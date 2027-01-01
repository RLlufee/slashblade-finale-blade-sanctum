package QWQ.QingYi.annihilationblade.nightfall_dragon.render.presence;

import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.target.ShadowProxy;
import com.mojang.blaze3d.vertex.BufferBuilder;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 魔龙夜陨三态脚下巨型双龙法阵、镇域黑曜巨碑、高悬升腾八龙珠、神性雷柱与 {@link ShadowProxy} 阴影构建器。
 * <p>
 * 开阔空地释放全尺度神域（一态 2.35m 渊紫封魔巨阵与 4 座 1.15m 寒铁镇狱锚碑，不含暖金；
 * 二态 3.05m 雷霆双龙圣阵、4 座 1.45m 镇域黑曜金缮巨碑与 8 颗高悬两翼的 1.65 倍烈阳琉璃龙珠），
 * 3 格矿洞通过净空深收拢曲线自动压回安全界内。
 */
@OnlyIn(Dist.CLIENT)
public final class NightfallPresenceFloorRenderer {
   private static final float TAU = (float)(Math.PI * 2.0D);
   private static final float[] FORM1_CHUNK_ANGLES = new float[]{0.0F, 1.5707964F, 3.1415927F, 4.712389F};

   private final NightfallPresencePrimitives primitives = new NightfallPresencePrimitives();
   private final NightfallPresenceSovereignParts sovereignParts = new NightfallPresenceSovereignParts();
   private final Matrix4f workMat = new Matrix4f();
   private final Vector3f q0 = new Vector3f();
   private final Vector3f q1 = new Vector3f();
   private final Vector3f q2 = new Vector3f();
   private final Vector3f q3 = new Vector3f();
   private final Vector3f vArcA = new Vector3f();
   private final Vector3f vArcB = new Vector3f();

   /**
    * 向立体雕塑缓冲追加该玩家三态脚下的 3D 黑曜石弧、镇域巨碑、悬浮三爪托架与升腾巨龙珠。
    *
    * @return 写入的顶点数
    */
   public int appendFloorSolids(
      BufferBuilder solidBb,
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      float alphaScale
   ) {
      NightfallPresencePhysics p = entry.physics;
      float f5DiscScale = Mth.lerp(0.42F, 1.0F, p.f5NearFadeVis());
      float eff = p.effectiveAlpha() * alphaScale * f5DiscScale;
      float floorFade = eff * (1.0F - Mth.clamp(p.swimSpring.value * 0.92F, 0.0F, 1.0F))
         * (1.0F - Mth.clamp(p.elytraSpring.value * 0.95F, 0.0F, 1.0F));
      if (floorFade <= 0.015F) {
         return 0;
      }

      Vec3 cam = frame.camera;
      float rx = (float)(p.basis.feetX - cam.x);
      float ry = (float)(p.basis.feetY - cam.y);
      float rz = (float)(p.basis.feetZ - cam.z);
      float cl = p.clearance();
      float t = p.periodicTimeSec();
      float mountScale = 1.0F - 0.22F * p.mountFactor();
      int seedByte = (entry.entityId * 37) & 0xFF;
      int pulseByte = NightfallPresencePrimitives.toByte(p.combatSpring.value);
      int verts = 0;

      // 一态：r=2.30m 镇狱黑曜巨弧 + 4 座 1.15m 寒铁渊血镇狱锚碑（不含暖金）
      float w0 = p.sealedFormWeight();
      if (w0 > 0.02F) {
         float radScale = form1FloorScale(cl, w0, mountScale);
         float floorR = 2.28F * radScale;
         float rot = -t * 0.20F;
         int segs = entry.simplifiedLod ? 4 : 5;
         for (int i = 0; i < FORM1_CHUNK_ANGLES.length; i++) {
            float midAng = rot + FORM1_CHUNK_ANGLES[i];
            float heave = 0.075F + Mth.sin(t * 1.8F + i * 1.57F) * 0.018F;
            this.workMat.identity().translate(rx, ry + heave, rz);
            verts += this.primitives.emitBeveledArc(
               solidBb, this.workMat,
               floorR, 0.135F * radScale, 0.048F * radScale,
               midAng - 0.44F, 0.88F, segs,
               NightfallPresencePrimitives.MAT_OBSIDIAN,
               0.48F, 0.0F, floorFade * w0,
               0, (seedByte + i * 29) & 0xFF, pulseByte
            );

            // 四隅 1.15m 寒铁镇狱锚碑（微外倾立于阵外，内嵌渊血晶核）
            float pylonAng = midAng + 0.7853982F;
            float px = rx + Mth.cos(pylonAng) * (floorR + 0.14F * radScale);
            float pz = rz + Mth.sin(pylonAng) * (floorR + 0.14F * radScale);
            float pylonH = 1.15F * radScale;
            this.workMat.identity()
               .translate(px, ry + 0.08F, pz)
               .rotateY(-pylonAng + Mth.HALF_PI)
               .rotateX(0.22F);
            verts += this.primitives.emitBeveledBlade(
               solidBb, this.workMat, 0.115F * radScale, pylonH, 0.082F * radScale,
               NightfallPresencePrimitives.MAT_COLD_IRON, 0.62F, 0.0F, floorFade * w0,
               0, (seedByte + 101 + i * 17) & 0xFF, pulseByte
            );
            if (!entry.simplifiedLod) {
               this.workMat.translate(0.0F, pylonH * 0.48F, 0.0F);
               verts += this.primitives.emitFacetedCrystal(
                  solidBb, this.workMat, 0.058F * radScale, 0.165F * radScale, 0.058F * radScale,
                  NightfallPresencePrimitives.MAT_VOID_BLOOD_CRYSTAL, 0.94F, 0.0F, floorFade * w0,
                  (seedByte + 149 + i * 19) & 0xFF, pulseByte
               );
            }
         }
      }

      // 二态：r=3.02m 巨型雷域黑曜金缮断弧 + 4 座 1.45m 镇域巨碑 + 8 颗高悬两翼的 1.65x 烈阳琉璃龙珠
      float w1 = p.awakenedFormWeight();
      if (w1 > 0.02F) {
         float radScale = form2FloorScale(cl, w1, mountScale);
         float heightScale = form2OrbHeightScale(cl, w1, mountScale);
         float floorR = 3.00F * radScale;
         float rot = -t * 0.28F;
         int arcSegs = entry.simplifiedLod ? 2 : 3;
         int orbStacks = entry.simplifiedLod ? 5 : 6;
         int orbSlices = entry.simplifiedLod ? 8 : 10;
         float orbScale = (0.44F + 0.56F * cl) * w1 * mountScale;
         float orbRad = NightfallPresencePrimitives.ORB_RADIUS * orbScale;
         float backAngle = p.basis.bodyYawDeg * Mth.DEG_TO_RAD - Mth.HALF_PI;

         for (int i = 0; i < 8; i++) {
            float ang = (i / 8.0F) * TAU + rot;
            float arcY = ry + 0.075F + Mth.sin(t * 2.1F + i * 0.7853982F) * 0.015F * radScale;
            this.workMat.identity().translate(rx, arcY, rz);
            int arcMat = ((i & 1) == 0)
               ? NightfallPresencePrimitives.MAT_OBSIDIAN
               : NightfallPresencePrimitives.MAT_ROYAL_GOLD_ARMOR;
            verts += this.primitives.emitBeveledArc(
               solidBb, this.workMat,
               floorR, 0.135F * radScale, 0.046F * radScale,
               ang - 0.21F, 0.42F, arcSegs,
               arcMat, 0.80F, 0.50F, floorFade * w1,
               0, (seedByte + i * 19) & 0xFF, pulseByte
            );

            // 8 颗烈阳巨龙珠高悬于两翼（y=0.65~3.15m），正前/正背视线走廊贴阵低行不挡面容与准星。
            float orbR = computeForm2OrbRadius(i, radScale);
            float orbRelY = computeForm2OrbHeight(i, ang, backAngle, t, heightScale);
            float ox = rx + Mth.cos(ang) * orbR;
            float oz = rz + Mth.sin(ang) * orbR;
            float seatY = ry + orbRelY;
            this.workMat.identity()
               .translate(ox, seatY, oz)
               .rotateY(-ang + Mth.HALF_PI + t * 0.45F);
            verts += this.primitives.emitDragonOrbHolder(
               solidBb, this.workMat, orbScale, floorFade * w1, (seedByte + i * 23) & 0xFF, pulseByte, entry.simplifiedLod
            );

            float orbCenterY = seatY + NightfallPresencePrimitives.ORB_CENTER * orbScale;
            this.workMat.translate(0.0F, NightfallPresencePrimitives.ORB_CENTER * orbScale, 0.0F);
            verts += this.primitives.emitFacetedOrb(
               solidBb, this.workMat,
               orbRad, orbRad, orbRad, orbStacks, orbSlices,
               NightfallPresencePrimitives.MAT_AMBER_ORB,
               0.98F, 0.50F, floorFade * w1,
               (seedByte + i * 31) & 0xFF, pulseByte
            );

            if (!entry.simplifiedLod && floorFade * w1 > 0.10F) {
               NightfallPresenceVfxBridge.recordForm2Orb(entry.entityId, i, ox, orbCenterY, oz, cam);
            }
         }

         // 4 座外圈浮空微倾镇域黑曜巨碑（深黑曜主体配锻金基座与嵌晶，避免顶部白粉泛光）
         float monumentR = 3.06F * radScale;
         float monumentH = 1.42F * heightScale;
         int alphaByte = NightfallPresencePrimitives.toByte(floorFade * w1);
         for (int i = 0; i < 4; i++) {
            float mAng = backAngle + 0.7853982F + i * Mth.HALF_PI + Mth.sin(t * 0.55F) * 0.06F;
            float mx = rx + Mth.cos(mAng) * monumentR;
            float mz = rz + Mth.sin(mAng) * monumentR;
            float floatY = 0.22F * heightScale + Mth.sin(t * 1.7F + i * 1.57F) * 0.055F * heightScale;
            this.workMat.identity()
               .translate(mx, ry + floatY, mz)
               .rotateY(-mAng + Mth.HALF_PI)
               .rotateX(0.18F);
            // 底部阶梯锻金碑座
            verts += this.primitives.emitBox(
               solidBb, this.workMat, 0.0F, 0.06F * heightScale, 0.0F,
               0.18F * radScale, 0.07F * heightScale, 0.13F * radScale,
               NightfallPresencePrimitives.MAT_ROYAL_GOLD_ARMOR, 96, 128, alphaByte,
               0, (seedByte + 163 + i * 19) & 0xFF, pulseByte, 224
            );
            // 中段黑曜碑身（低自发光 0.42 保留沉稳曜石体块与金缮裂脉）
            verts += this.primitives.emitBeveledBlade(
               solidBb, this.workMat, 0.138F * radScale, monumentH, 0.094F * radScale,
               NightfallPresencePrimitives.MAT_OBSIDIAN, 0.42F, 0.50F, floorFade * w1,
               0, (seedByte + 181 + i * 23) & 0xFF, pulseByte
            );
            // 中腰锻金束环与正面嵌晶
            if (!entry.simplifiedLod) {
               verts += this.primitives.emitBox(
                  solidBb, this.workMat, 0.0F, monumentH * 0.30F, 0.0F,
                  0.165F * radScale, 0.036F * heightScale, 0.118F * radScale,
                  NightfallPresencePrimitives.MAT_ANTIQUE_GOLD, 118, 128, alphaByte,
                  0, (seedByte + 197 + i * 13) & 0xFF, pulseByte, 238
               );
               this.workMat.translate(0.0F, monumentH * 0.45F, 0.0F);
               verts += this.primitives.emitFacetedCrystal(
                  solidBb, this.workMat, 0.074F * radScale, 0.21F * heightScale, 0.098F * radScale,
                  NightfallPresencePrimitives.MAT_DUAL_PRISM_CORE, 0.96F, 0.50F, floorFade * w1,
                  (seedByte + 211 + i * 17) & 0xFF, pulseByte
               );
            }
         }
      }

      // 三态：r=3.45m 6 块微倾深黑曜崩裂地脉石弧 + 6 座断刃黑曜碎碑（矿洞深收拢至 r<=1.22m）
      float w2 = p.finalFormWeight();
      if (w2 > 0.02F) {
         float radScale = form3FloorScale(cl, w2, mountScale);
         float heightScale = form3MonumentHeightScale(cl, w2, mountScale);
         float floorR = 3.42F * radScale;
         float baseRot = -t * 0.14F + 0.26F;
         int segs = entry.simplifiedLod ? 3 : 4;
         int alphaByte = NightfallPresencePrimitives.toByte(floorFade * w2);
         for (int i = 0; i < 6; i++) {
            float ang = baseRot + (i / 6.0F) * TAU;
            float heave = 0.085F * radScale + Mth.sin(t * 1.45F + i * 1.1F) * 0.026F * radScale;
            float tilt = (i % 2 == 0) ? 0.12F : -0.09F;
            this.workMat.identity()
               .translate(rx, ry + heave, rz)
               .rotateX(tilt * Mth.sin(ang))
               .rotateZ(tilt * Mth.cos(ang));
            verts += this.primitives.emitBeveledArc(
               solidBb, this.workMat,
               floorR, 0.185F * radScale, 0.072F * radScale,
               ang - 0.34F, 0.68F, segs,
               NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN,
               0.56F, 1.0F, floorFade * w2,
               0, (seedByte + i * 41) & 0xFF, pulseByte
            );

            // 外圈 6 座微倾断刃黑曜碎碑（错位立于石弧间隙，底座配黑曜束甲与帝紫晶核）
            float mAng = ang + 0.5235988F;
            float mDist = 3.50F * radScale;
            float mx = rx + Mth.cos(mAng) * mDist;
            float mz = rz + Mth.sin(mAng) * mDist;
            float mH = ((i & 1) == 0 ? 1.65F : 1.28F) * heightScale;
            float mFloat = 0.14F * heightScale + Mth.sin(t * 1.65F + i * 1.3F) * 0.055F * heightScale;
            this.workMat.identity()
               .translate(mx, ry + mFloat, mz)
               .rotateY(-mAng + Mth.HALF_PI)
               .rotateX(0.20F);
            verts += this.primitives.emitBox(
               solidBb, this.workMat, 0.0F, 0.06F * heightScale, 0.0F,
               0.19F * radScale, 0.08F * heightScale, 0.14F * radScale,
               NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, 76, 255, alphaByte,
               0, (seedByte + 157 + i * 17) & 0xFF, pulseByte, 212
            );
            verts += this.primitives.emitBeveledBlade(
               solidBb, this.workMat, 0.155F * radScale, mH, 0.105F * radScale,
               NightfallPresencePrimitives.MAT_ECLIPSE_OBSIDIAN, 0.46F, 1.0F, floorFade * w2,
               0, (seedByte + 193 + i * 23) & 0xFF, pulseByte
            );
            if (!entry.simplifiedLod) {
               this.workMat.translate(0.0F, mH * 0.44F, 0.0F);
               verts += this.primitives.emitFacetedCrystal(
                  solidBb, this.workMat, 0.072F * radScale, 0.22F * heightScale, 0.092F * radScale,
                  (i % 3 == 0) ? NightfallPresencePrimitives.MAT_DUAL_PRISM_CORE : NightfallPresencePrimitives.MAT_PURPLE_CRYSTAL,
                  0.94F, 1.0F, floorFade * w2, (seedByte + 221 + i * 19) & 0xFF, pulseByte
               );
            }
         }
      }
      return verts;
   }

   /**
    * 向半透明神性层缓冲追加阵外升腾光柱、龙珠承托灵晕与外圈立体交叉雷电结界弧（{@code POSITION_COLOR_TEX}）。
    */
   public int appendFloorSacred(
      BufferBuilder sacredBb,
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      float alphaScale
   ) {
      NightfallPresencePhysics p = entry.physics;
      float eff = p.effectiveAlpha() * alphaScale;
      float floorFade = eff * (1.0F - Mth.clamp(p.swimSpring.value * 0.92F, 0.0F, 1.0F))
         * (1.0F - Mth.clamp(p.elytraSpring.value * 0.95F, 0.0F, 1.0F));
      if (floorFade <= 0.015F) {
         return 0;
      }

      Vec3 cam = frame.camera;
      float rx = (float)(p.basis.feetX - cam.x);
      float ry = (float)(p.basis.feetY - cam.y);
      float rz = (float)(p.basis.feetZ - cam.z);
      float cl = p.clearance();
      float t = p.periodicTimeSec();
      float mountScale = 1.0F - 0.22F * p.mountFactor();
      float backAngle = p.basis.bodyYawDeg * Mth.DEG_TO_RAD - Mth.HALF_PI;
      int verts = 0;

      // 一态：4 座镇狱锚碑升腾冷紫雷柱 + 碑间地面冷紫雷锁结界弧（form=0，不含暖金）
      float w0 = p.sealedFormWeight();
      if (w0 > 0.02F) {
         float radScale = form1FloorScale(cl, w0, mountScale);
         float floorR = 2.28F * radScale + 0.14F * radScale;
         float rot = -t * 0.20F;
         int stride = entry.simplifiedLod ? 2 : 1;
         for (int i = 0; i < 4; i += stride) {
            float ang = rot + FORM1_CHUNK_ANGLES[i] + 0.7853982F;
            float px = rx + Mth.cos(ang) * floorR;
            float pz = rz + Mth.sin(ang) * floorR;
            verts += this.sovereignParts.emitSacredPillar(
               sacredBb, px, ry + 0.06F, ry + 2.15F * radScale, pz,
               0.24F * radScale, ang, 0, 155, floorFade * w0 * 0.44F
            );
            if (!entry.simplifiedLod) {
               float nextAng = rot + FORM1_CHUNK_ANGLES[(i + 1) & 3] + 0.7853982F;
               this.vArcA.set(px, ry + 0.95F * radScale, pz);
               this.vArcB.set(rx + Mth.cos(nextAng) * floorR, ry + 0.95F * radScale, rz + Mth.sin(nextAng) * floorR);
               verts += this.sovereignParts.emitSacredLightningArc(
                  sacredBb, this.vArcA, this.vArcB,
                  0.11F * radScale, 0.22F * radScale, t, i * 29 + 7, 6, 0, 165, floorFade * w0 * 0.76F
               );
            }
         }
      }

      // 二态：两翼龙珠承托灵光短柱 + 4 座镇域巨碑升腾紫金雷柱 + 龙珠间交叉雷电结界弧
      float w1 = p.awakenedFormWeight();
      if (w1 > 0.02F) {
         float radScale = form2FloorScale(cl, w1, mountScale);
         float heightScale = form2OrbHeightScale(cl, w1, mountScale);
         float rot = -t * 0.28F;
         int stride = entry.simplifiedLod ? 2 : 1;
         for (int i = 0; i < 8; i += stride) {
            float ang = (i / 8.0F) * TAU + rot;
            float corridorMask = frontBackCorridorMask(ang, backAngle);
            float plumeAlpha = floorFade * w1 * 0.44F * (1.0F - corridorMask);
            float orbR = computeForm2OrbRadius(i, radScale);
            float orbRelY = computeForm2OrbHeight(i, ang, backAngle, t, heightScale);
            float ox = rx + Mth.cos(ang) * orbR;
            float oz = rz + Mth.sin(ang) * orbR;
            int accent = ((i & 1) == 0) ? 228 : 88;
            if (plumeAlpha > 0.015F) {
               float yTop = ry + orbRelY + 0.05F;
               float yBottom = Math.max(ry + 0.04F, yTop - 0.95F * heightScale);
               verts += this.sovereignParts.emitSacredPillar(
                  sacredBb, ox, yBottom, yTop, oz,
                  0.22F * radScale, ang, 128, accent, plumeAlpha
               );
            }

            // 相邻两翼升腾龙珠之间架设立体雷电结界弧（正前走廊自动淡出防挡脸）
            if (!entry.simplifiedLod && (i & 1) == 0) {
               int j = (i + 1) & 7;
               float angJ = (j / 8.0F) * TAU + rot;
               float arcMask = 1.0F - Math.max(corridorMask, frontBackCorridorMask(angJ, backAngle));
               if (arcMask > 0.15F) {
                  float orbRJ = computeForm2OrbRadius(j, radScale);
                  float orbYJ = computeForm2OrbHeight(j, angJ, backAngle, t, heightScale);
                  this.vArcA.set(ox, ry + orbRelY + 0.10F, oz);
                  this.vArcB.set(rx + Mth.cos(angJ) * orbRJ, ry + orbYJ + 0.10F, rz + Mth.sin(angJ) * orbRJ);
                  verts += this.sovereignParts.emitSacredLightningArc(
                     sacredBb, this.vArcA, this.vArcB,
                     0.13F * radScale, 0.24F * radScale, t, i * 37 + 13, 6, 128,
                     (i == 0 || i == 4) ? 224 : 78, floorFade * w1 * 0.82F * arcMask
                  );
               }
            }
         }

         // 4 座镇域巨碑顶部升腾雷域结界柱（直冲 y+3.2m）
         float monumentR = 3.06F * radScale;
         for (int i = 0; i < 4; i += stride) {
            float mAng = backAngle + 0.7853982F + i * Mth.HALF_PI + Mth.sin(t * 0.55F) * 0.06F;
            float mx = rx + Mth.cos(mAng) * monumentR;
            float mz = rz + Mth.sin(mAng) * monumentR;
            verts += this.sovereignParts.emitSacredPillar(
               sacredBb, mx, ry + 0.12F, ry + 3.25F * heightScale, mz,
               0.28F * radScale, mAng, 128, (i & 1) == 0 ? 96 : 220, floorFade * w1 * 0.42F
            );
         }
      }

      // 三态：6 座断刃黑曜碎碑地脉紫霄光柱与碑间雷电结界弧（正前走廊淡出防挡面容）
      float w2 = p.finalFormWeight();
      if (w2 > 0.02F) {
         float radScale = form3FloorScale(cl, w2, mountScale);
         float heightScale = form3MonumentHeightScale(cl, w2, mountScale);
         float mDist = 3.50F * radScale;
         float baseRot = -t * 0.14F + 0.26F;
         int stride = entry.simplifiedLod ? 2 : 1;
         for (int i = 0; i < 6; i += stride) {
            float mAng = baseRot + (i / 6.0F) * TAU + 0.5235988F;
            float corridorMask = frontBackCorridorMask(mAng, backAngle);
            float mx = rx + Mth.cos(mAng) * mDist;
            float mz = rz + Mth.sin(mAng) * mDist;
            float pAlpha = floorFade * w2 * 0.44F * (1.0F - corridorMask * 0.75F);
            if (pAlpha > 0.015F) {
               verts += this.sovereignParts.emitSacredPillar(
                  sacredBb, mx, ry + 0.08F, ry + 3.30F * heightScale, mz,
                  0.30F * radScale, mAng, 255, (i % 3 == 0) ? 148 : 54, pAlpha
               );
            }
            if (!entry.simplifiedLod) {
               float nextAng = baseRot + (((i + 1) % 6) / 6.0F) * TAU + 0.5235988F;
               float arcMask = 1.0F - Math.max(corridorMask, frontBackCorridorMask(nextAng, backAngle)) * 0.70F;
               this.vArcA.set(mx, ry + 1.25F * heightScale, mz);
               this.vArcB.set(rx + Mth.cos(nextAng) * mDist, ry + 1.25F * heightScale, rz + Mth.sin(nextAng) * mDist);
               verts += this.sovereignParts.emitSacredLightningArc(
                  sacredBb, this.vArcA, this.vArcB,
                  0.14F * radScale, 0.28F * radScale, t, 211 + i * 29, 6, 255,
                  (i % 3 == 0) ? 156 : 48, floorFade * w2 * 0.80F * arcMask
               );
            }
         }
      }
      return verts;
   }

   /**
    * 向脚下双龙原画法阵缓冲追加当前玩家三态混合贴地盘面（POSITION_COLOR_TEX）。
    */
   public int appendFloorHaloDiscs(
      BufferBuilder discBb,
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      float alphaScale
   ) {
      NightfallPresencePhysics p = entry.physics;
      float f5DiscScale = Mth.lerp(0.42F, 1.0F, p.f5NearFadeVis());
      float eff = p.effectiveAlpha() * alphaScale * f5DiscScale;
      float floorFade = eff * (1.0F - Mth.clamp(p.swimSpring.value * 0.92F, 0.0F, 1.0F))
         * (1.0F - Mth.clamp(p.elytraSpring.value * 0.95F, 0.0F, 1.0F));
      if (floorFade <= 0.01F) {
         return 0;
      }

      Vec3 cam = frame.camera;
      float rx = (float)(p.basis.feetX - cam.x);
      float ry = (float)(p.basis.feetY - cam.y);
      float rz = (float)(p.basis.feetZ - cam.z);
      float cl = p.clearance();
      float mountScale = 1.0F - 0.22F * p.mountFactor();
      float pulse = p.combatSpring.value;
      int verts = 0;

      // 一态盘面（2.35m 渊紫封魔巨阵）
      float w0 = p.sealedFormWeight();
      if (w0 > 0.02F) {
         float rad = 2.35F * form1FloorScale(cl, 1.0F, mountScale);
         verts += emitHorizontalDisc(discBb, rx, ry + 0.032F, rz, rad, 0.0F, 0.0F, pulse, p.floorLight(), floorFade * w0);
      }
      // 二态盘面（3.05m 雷霆双龙巨圣阵，矿洞深收拢至 <=1.35m）
      float w1 = p.awakenedFormWeight();
      if (w1 > 0.02F) {
         float rad = 3.05F * form2FloorScale(cl, 1.0F, mountScale);
         verts += emitHorizontalDisc(discBb, rx, ry + 0.036F, rz, rad, 0.0F, 0.50F, pulse, p.floorLight(), floorFade * w1);
      }
      // 三态黑蚀崩裂神域盘面（r=3.55m，矿洞深收拢至 <=1.25m）
      float w2 = p.finalFormWeight();
      if (w2 > 0.02F) {
         float rad = 3.55F * form3FloorScale(cl, 1.0F, mountScale);
         verts += emitHorizontalDisc(discBb, rx, ry + 0.030F, rz, rad, 0.0F, 1.0F, pulse, p.floorLight(), floorFade * w2);
      }
      return verts;
   }

   /**
    * 向 Stage 1b 贴地动态暗影缓冲追加该玩家的随形态变化地面影。
    */
   public int appendGroundShadowQuad(
      BufferBuilder shadowBb,
      FxFrame frame,
      NightfallPresenceController.TrackedEntry entry,
      float alphaScale
   ) {
      NightfallPresencePhysics p = entry.physics;
      float f5DiscScale = Mth.lerp(0.42F, 1.0F, p.f5NearFadeVis());
      float eff = p.effectiveAlpha() * alphaScale * f5DiscScale;
      float groundVis = eff * (1.0F - Mth.clamp(p.swimSpring.value * 0.95F, 0.0F, 1.0F))
         * (1.0F - Mth.clamp(p.elytraSpring.value * 0.95F, 0.0F, 1.0F));
      if (groundVis <= 0.015F) {
         return 0;
      }

      Vec3 cam = frame.camera;
      float rx = (float)(p.basis.feetX - cam.x);
      float ry = (float)(p.basis.feetY - cam.y) + 0.026F;
      float rz = (float)(p.basis.feetZ - cam.z);

      float form01 = p.continuousForm01();
      float cl = p.clearance();
      float flapMod = 1.0F + p.currentWingFlap() * 0.22F;
      float mountScale = 1.0F - 0.18F * p.mountFactor();
      float t12 = Mth.clamp((form01 - 0.18F) / 0.30F, 0.0F, 1.0F);
      float t23 = Mth.clamp((form01 - 0.56F) / 0.32F, 0.0F, 1.0F);
      float radius = Mth.lerp(t23,
         Mth.lerp(t12, 2.65F * form1FloorScale(cl, 1.0F, 1.0F), 3.60F * form2FloorScale(cl, 1.0F, 1.0F)),
         4.30F * form3FloorScale(cl, 1.0F, 1.0F) * flapMod) * mountScale;

      float yawRad = p.basis.bodyYawDeg * Mth.DEG_TO_RAD;
      float wingExpand = Mth.clamp((0.45F + 0.55F * cl) * flapMod, 0.35F, 1.0F);
      return emitHorizontalDisc(shadowBb, rx, ry, rz, radius, yawRad, form01, p.combatSpring.value, wingExpand, groundVis);
   }

   /**
    * Iris/Oculus 光影包下向 {@link ShadowProxy} 写入不透化阴影代理骨架（每玩家 8 Quads）。
    */
   public void recordShadowProxySkeleton(NightfallPresenceController.TrackedEntry entry) {
      NightfallPresencePhysics p = entry.physics;
      float floorFade = p.deployAlpha() * p.poseVisSpring.value
         * (1.0F - Mth.clamp(p.swimSpring.value * 0.92F, 0.0F, 1.0F))
         * (1.0F - Mth.clamp(p.elytraSpring.value * 0.95F, 0.0F, 1.0F));
      if (floorFade <= 0.06F) {
         return;
      }
      ShadowProxy.PlayerSlot slot = ShadowProxy.INSTANCE.acquireForRecord(entry.entityId);
      if (slot == null) {
         return;
      }

      float cl = p.clearance();
      float form01 = p.continuousForm01();
      float t12 = Mth.clamp((form01 - 0.18F) / 0.30F, 0.0F, 1.0F);
      float t23 = Mth.clamp((form01 - 0.56F) / 0.32F, 0.0F, 1.0F);
      float r = Mth.lerp(t23,
         Mth.lerp(t12, 2.28F * form1FloorScale(cl, 1.0F, 1.0F), 3.00F * form2FloorScale(cl, 1.0F, 1.0F)),
         3.42F * form3FloorScale(cl, 1.0F, 1.0F)) * p.deployAlpha();
      float upFromFeet = 0.08F;
      float band = 0.13F;
      int segs = 8;
      for (int i = 0; i < segs; i++) {
         float a0 = (i / (float)segs) * TAU;
         float a1 = ((i + 0.65F) / (float)segs) * TAU;
         float c0 = Mth.cos(a0);
         float s0 = Mth.sin(a0);
         float c1 = Mth.cos(a1);
         float s1 = Mth.sin(a1);
         ShadowProxy.INSTANCE.addQuadBodyLocal(
            slot,
            c0 * (r - band), upFromFeet, s0 * (r - band),
            c0 * (r + band), upFromFeet, s0 * (r + band),
            c1 * (r + band), upFromFeet, s1 * (r + band),
            c1 * (r - band), upFromFeet, s1 * (r - band)
         );
      }
   }

   private static float form1FloorScale(float cl, float w0, float mountScale) {
      return (0.20F + 0.80F * cl) * w0 * mountScale;
   }

   private static float form2FloorScale(float cl, float w1, float mountScale) {
      // 矿洞态（cl=0.42）下收紧至 ~0.41 倍，使脚阵与 4 座镇域巨碑稳收于 3x3m 通道内。
      return (0.28F + 0.72F * cl * cl) * w1 * mountScale;
   }

   private static float form2OrbHeightScale(float cl, float w1, float mountScale) {
      return (0.22F + 0.78F * cl) * w1 * mountScale;
   }

   private static float form3FloorScale(float cl, float w2, float mountScale) {
      // 开阔空地 cl=1.0 释放 r=3.55m（直径 7.1m）神域，矿洞 cl=0.42 收紧至 r<=1.24m（含外倾碎碑）。
      return (0.175F + 0.825F * cl * cl) * w2 * mountScale;
   }

   private static float form3MonumentHeightScale(float cl, float w2, float mountScale) {
      return (0.21F + 0.79F * cl * cl) * w2 * mountScale;
   }

   private static float computeForm2OrbRadius(int index, float radScale) {
      return (2.68F + 0.24F * (index & 1)) * radScale;
   }

   private static float frontBackCorridorMask(float ang, float backAngle) {
      // 正前方与正背后各约 38 度走廊内返回 1.0，使高悬龙珠在两翼绽放、经面门与后背准星时贴阵低行。
      float axisAlign = Math.abs(Mth.cos(ang - backAngle));
      float u = Mth.clamp((axisAlign - 0.62F) / (0.90F - 0.62F), 0.0F, 1.0F);
      return u * u * (3.0F - 2.0F * u);
   }

   private static float computeForm2OrbHeight(
      int index, float ang, float backAngle, float time, float heightScale
   ) {
      float tier = (index & 3) / 3.0F;
      float bob = Mth.sin(time * 2.1F + index * 0.7853982F) * 0.11F;
      float flankH = 0.70F + 2.35F * tier + bob;
      float corridorH = 0.34F + 0.08F * (index & 1) + bob * 0.30F;
      float corridorMask = frontBackCorridorMask(ang, backAngle);
      return Math.max(0.24F, Mth.lerp(corridorMask, flankH, corridorH) * heightScale);
   }

   private int emitHorizontalDisc(
      BufferBuilder bb,
      float cx, float cy, float cz,
      float radius,
      float yawRad,
      float form01,
      float pulse01,
      float auxFactor,
      float alpha01
   ) {
      float leftX = Mth.cos(yawRad) * radius;
      float leftZ = Mth.sin(yawRad) * radius;
      float fwdX = -Mth.sin(yawRad) * radius;
      float fwdZ = Mth.cos(yawRad) * radius;

      this.q0.set(cx - leftX - fwdX, cy, cz - leftZ - fwdZ);
      this.q1.set(cx + leftX - fwdX, cy, cz + leftZ - fwdZ);
      this.q2.set(cx + leftX + fwdX, cy, cz + leftZ + fwdZ);
      this.q3.set(cx - leftX + fwdX, cy, cz - leftZ + fwdZ);

      int rByte = NightfallPresencePrimitives.toByte(form01);
      int gByte = NightfallPresencePrimitives.toByte(pulse01);
      int bByte = NightfallPresencePrimitives.toByte(auxFactor);
      int aByte = NightfallPresencePrimitives.toByte(alpha01);

      bb.vertex(this.q0.x, this.q0.y, this.q0.z).color(rByte, gByte, bByte, aByte).uv(-1.0F, -1.0F).endVertex();
      bb.vertex(this.q1.x, this.q1.y, this.q1.z).color(rByte, gByte, bByte, aByte).uv(1.0F, -1.0F).endVertex();
      bb.vertex(this.q2.x, this.q2.y, this.q2.z).color(rByte, gByte, bByte, aByte).uv(1.0F, 1.0F).endVertex();

      bb.vertex(this.q0.x, this.q0.y, this.q0.z).color(rByte, gByte, bByte, aByte).uv(-1.0F, -1.0F).endVertex();
      bb.vertex(this.q2.x, this.q2.y, this.q2.z).color(rByte, gByte, bByte, aByte).uv(1.0F, 1.0F).endVertex();
      bb.vertex(this.q3.x, this.q3.y, this.q3.z).color(rByte, gByte, bByte, aByte).uv(-1.0F, 1.0F).endVertex();
      return 6;
   }
}
