package QWQ.QingYi.annihilationblade.annihilation_blade.render.spatial_fracture;

import QWQ.QingYi.annihilationblade.annihilation_blade.logic.SpatialFracturePattern;
import QWQ.QingYi.annihilationblade.render_engine.FxFrame;
import QWQ.QingYi.annihilationblade.render_engine.FxMath;
import QWQ.QingYi.annihilationblade.render_engine.particles.GpuParticles;
import QWQ.QingYi.annihilationblade.render_engine.particles.RibbonParticles;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 湮灭之刃 3.0 SA「空间破碎·万象裂隙」实景 3D 机械双环炮 × 次元之花 × 粒子丝带构建导演（Step T5）。
 * <p>
 * 将几何发射与 GPU 粒子/丝带注入从主类 {@link TerminusSpatialFractureFx} 剥离，保证单文件高可读与严格 < 1,000 行红线：
 * <ul>
 *   <li><b>Prologue（0 ~ 82t）</b>：厚壁 8 角斜切倒角双黑曜蓝钢主炮环（3 段非对称断弧 + 45° 机械亮端盖）、
 *       4 组向轴心咬合的 3D 棱晶卡钳、外暗内透吸积通道 + 6 道收锋重墨螺旋导轨、暗曜墨芯主光束与推进加速压环；</li>
 *   <li><b>实景风暴 & 回归坍缩（50 ~ 560t）</b>：绝对漆黑史瓦西奇点核、次元之花 10 道暗芯巨型 3D 刀弧、
 *       18 ~ 24 片实景折射五边形厚晶碎镜片、TBO 物理粒子与 GPU 3D 能量丝带（0 原版粒子）。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusSpatialCannonAndParticles {
   // 100% 原画冷靛高能色板（0% 暖金）
   static final int COL_ABYSS_ROYAL = 0x123EA8;
   static final int COL_INDIGO_VIOLET = 0x5C2EE8;
   static final int COL_SPATIAL_CYAN = 0x32E6FF;
   static final int COL_PLATINUM_SILVER = 0xC8E2FF;
   static final int COL_RIFT_MAGENTA = 0xE83CD8;
   static final int COL_BP_PAPER = 0xF5FAFF;

   private TerminusSpatialCannonAndParticles() {
   }

   /** 构建本帧全部实景 3D 几何（双环炮 + 奇点 + 次元之花 + 悬浮五边形碎镜），严格在相机相对空间运行。 */
   static void buildFrameGeometry(
      TerminusSpatialFractureMeshBuilder mb,
      FxFrame frame,
      Vec3 ring1Pos,
      Vec3 ring2Pos,
      Vec3 impactCenter,
      Vector3f axisU,
      Vector3f axisV,
      Vector3f axisN,
      float t,
      float radius,
      float vScale,
      float bpMix,
      float alpha,
      float pulseBoost,
      float seed01,
      boolean suppressForCutscene
   ) {
      mb.beginBuild();
      if (alpha <= 0.005F || suppressForCutscene) {
         mb.finishAndUpload();
         return;
      }

      Vector3f relR1 = frame.rel(ring1Pos);
      Vector3f relR2 = frame.rel(ring2Pos);
      Vector3f relCenter = frame.rel(impactCenter);
      int baseSeed = Math.round(seed01 * 240.0F) & 0xFF;

      // ─── 1. Prologue 机械双黑曜炮环 + 4 组棱晶卡钳 + 外暗内透吸积轨 + 暗芯空间光束（0 ~ 84t） ───
      if (t < SpatialFracturePattern.GATE_FADE_END + 2.0F) {
         emitCannonAssembly(mb, relR1, relR2, relCenter, axisU, axisV, axisN, t, vScale, bpMix, alpha, baseSeed);
      }

      // ─── 2. 爆心绝对漆黑史瓦西奇点核（46 ~ 526t） ───
      if (t >= SpatialFracturePattern.BEAM_HIT_TICK && t < SpatialFracturePattern.DETONATE_TICK + 3.0F) {
         float sFadeIn = FxMath.easeOutCubic(FxMath.window(t, 46.0F, 64.0F));
         float collapseGrow = FxMath.window(t, SpatialFracturePattern.COLLAPSE_START_TICK, SpatialFracturePattern.IMPLOSION_START_TICK);
         float implosionShrink = FxMath.window(t, SpatialFracturePattern.IMPLOSION_START_TICK, SpatialFracturePattern.SILENCE_START_TICK);
         float silenceHold = FxMath.window(t, SpatialFracturePattern.SILENCE_START_TICK, SpatialFracturePattern.DETONATE_TICK);

         float coreR = (0.78F + 0.55F * collapseGrow + 0.25F * pulseBoost) * vScale;
         coreR *= (1.0F - 0.58F * implosionShrink);
         if (silenceHold > 0.0F) {
            // 518~524t 死寂拍凝缩成高密度黑针
            coreR = Math.max(0.28F * vScale, coreR * (1.0F - 0.35F * silenceHold));
         }
         float postFade = 1.0F - FxMath.window(t, SpatialFracturePattern.DETONATE_TICK, SpatialFracturePattern.DETONATE_TICK + 2.5F);
         float overload = Mth.clamp(0.35F + 0.65F * collapseGrow + pulseBoost * 0.45F, 0.0F, 1.0F);
         mb.emitSingularitySphere(relCenter, coreR * sFadeIn, 12, 18, overload, bpMix, alpha * sFadeIn * postFade, baseSeed + 11);

         // 奇点外围双交叉机械轨道细环（压阵锚点，非 RPG 贴纸）
         float orbitA = alpha * sFadeIn * postFade * (1.0F - implosionShrink * 0.65F);
         if (orbitA > 0.02F) {
            float spinA = t * 0.052F + seed01 * Mth.TWO_PI;
            Vector3f oU = new Vector3f(axisU).mul(Mth.cos(spinA)).fma(Mth.sin(spinA), axisN).normalize();
            Vector3f oV = new Vector3f(axisV).mul(0.86F).fma(0.51F, axisU).normalize();
            Vector3f oN = new Vector3f(oU).cross(oV).normalize();
            oV.set(oN).cross(oU).normalize();
            float oR = coreR * 2.15F + 0.45F * vScale;
            for (int a = 0; a < 3; a++) {
               float st = a * (Mth.TWO_PI / 3.0F) + spinA;
               mb.emitBeveledRingArc(relCenter, oU, oV, oN, oR, 0.14F * vScale, 0.10F * vScale,
                  st, st + 1.48F, 12, overload, bpMix, 0.72F, orbitA * 0.85F, baseSeed + 20 + a);
            }
         }
      }

      // ─── 3. 次元之花 10 道暗曜墨芯 3D 空间巨弧（50 ~ 520t，旁观者/OFF 与回场后实景均有史诗级张力） ───
      if (t >= SpatialFracturePattern.STORM_START_TICK && t < SpatialFracturePattern.SILENCE_START_TICK + 2.0F) {
         emitDimensionFlowerArcs(mb, relCenter, t, radius, vScale, bpMix, alpha, pulseBoost, seed01, baseSeed);
      }

      // ─── 4. 20 片绕爆心悬停翻滚的 3D 实景折射五边形厚晶碎镜片（60 ~ 596t） ───
      if (t >= 60.0F && t < SpatialFracturePattern.TOTAL_LIFETIME - 2.0F) {
         emitOrbitingShards(mb, relCenter, t, radius, vScale, bpMix, alpha, seed01, baseSeed);
      }

      // ─── 5. 引爆后爆心萌芽主空间裂隙（542 ~ 596t，无缝衔接 576t 独立余韵） ───
      if (t >= SpatialFracturePattern.DETONATE_TICK + 18.0F) {
         float riftIn = FxMath.easeOutCubic(FxMath.window(t, 542.0F, 566.0F));
         float riftOut = 1.0F - FxMath.window(t, 578.0F, 598.0F);
         float riftAlpha = alpha * riftIn * riftOut;
         if (riftAlpha > 0.02F) {
            Vector3f portalPos = new Vector3f(relCenter.x, relCenter.y + 0.4F * vScale, relCenter.z);
            mb.emitCenterPortalRift(portalPos, 1.35F * vScale * riftIn, 3.85F * vScale * riftIn, bpMix, riftAlpha, baseSeed + 99);
         }
      }

      mb.finishAndUpload();
   }

   private static void emitCannonAssembly(
      TerminusSpatialFractureMeshBuilder mb,
      Vector3f relR1,
      Vector3f relR2,
      Vector3f relCenter,
      Vector3f axisU,
      Vector3f axisV,
      Vector3f axisN,
      float t,
      float vScale,
      float bpMix,
      float alpha,
      int baseSeed
   ) {
      float gateFade = 1.0F - FxMath.window(t, SpatialFracturePattern.GATE_FADE_START, SpatialFracturePattern.GATE_FADE_END);
      if (gateFade <= 0.005F) {
         return;
      }

      float open1 = FxMath.easeOutBack(FxMath.window(t, SpatialFracturePattern.RING1_OPEN_START, SpatialFracturePattern.RING1_OPEN_END));
      float open2 = FxMath.easeOutBack(FxMath.window(t, SpatialFracturePattern.RING2_OPEN_START, SpatialFracturePattern.RING2_OPEN_END));
      float charge = FxMath.window(t, SpatialFracturePattern.CHARGE_START, SpatialFracturePattern.BEAM_FIRE_TICK);
      float compress = FxMath.window(t, SpatialFracturePattern.COMPRESS_START, SpatialFracturePattern.BEAM_FIRE_TICK);
      float recoil = FxMath.easeOutCubic(FxMath.window(t, SpatialFracturePattern.BEAM_FIRE_TICK, SpatialFracturePattern.BEAM_FIRE_TICK + 6.0F))
         * (1.0F - FxMath.window(t, SpatialFracturePattern.BEAM_FIRE_TICK + 6.0F, SpatialFracturePattern.BEAM_HOLD_END_TICK));

      // 后坐力微退 + 临界蓄能急收
      float r1Radius = (2.85F * open1 * (1.0F - 0.14F * compress) + 0.22F * recoil) * vScale;
      float r2Radius = (1.92F * open2 * (1.0F - 0.18F * compress) + 0.16F * recoil) * vScale;
      Vector3f r1Pos = new Vector3f(relR1).fma(-0.42F * recoil * vScale, axisN);
      Vector3f r2Pos = new Vector3f(relR2).fma(-0.28F * recoil * vScale, axisN);

      float spin1 = t * (0.042F + 0.075F * charge);
      float spin2 = -t * (0.068F + 0.115F * charge);
      float overload = Mth.clamp(charge * 0.72F + compress * 0.28F + recoil * 0.45F, 0.0F, 1.0F);
      float aCannon = alpha * gateFade;

      // 外重主炮环：3 段非对称厚壁黑曜蓝钢断弧（留机械透气断口，45° 亮端盖）
      if (open1 > 0.02F) {
         float[] arcLens1 = { 1.62F, 1.54F, 1.68F };
         float cursor = spin1;
         for (int i = 0; i < 3; i++) {
            mb.emitBeveledRingArc(r1Pos, axisU, axisV, axisN, r1Radius,
               0.42F * vScale, 0.36F * vScale, cursor, cursor + arcLens1[i], 16,
               overload, bpMix, 0.30F + 0.15F * i, aCannon * Mth.clamp(open1, 0.0F, 1.0F), baseSeed + i);
            // 同步外沿精细铂银副轨
            mb.emitBeveledRingArc(r1Pos, axisU, axisV, axisN, r1Radius + 0.46F * vScale,
               0.11F * vScale, 0.14F * vScale, cursor + 0.18F, cursor + arcLens1[i] - 0.18F, 12,
               overload, bpMix, 0.85F, aCannon * Mth.clamp(open1, 0.0F, 1.0F) * 0.82F, baseSeed + 10 + i);
            cursor += Mth.TWO_PI / 3.0F;
         }

         // 4 组修长黑曜磁轨导叶（沿发射轴线向前延伸夹持炮膛，彻底取代旧版粉尖小三角）
         float clampClose = 0.25F + 0.75F * Mth.clamp(charge * 0.65F + compress * 0.35F, 0.0F, 1.0F) - 0.18F * recoil;
         for (int c = 0; c < 4; c++) {
            float ang = spin1 * 0.22F + c * Mth.HALF_PI + 0.39F;
            float cs = Mth.cos(ang), sn = Mth.sin(ang);
            Vector3f radDir = new Vector3f(axisU).mul(cs).fma(sn, axisV).normalize();
            Vector3f inward = new Vector3f(radDir).negate();
            Vector3f tang = new Vector3f(axisU).mul(-sn).fma(cs, axisV).normalize();
            float mountR = r1Radius + (0.36F - 0.26F * clampClose) * vScale;
            Vector3f basePos = new Vector3f(r1Pos).fma(mountR, radDir);
            mb.emitMechanicalClamp(basePos, inward, tang, axisN,
               (1.38F + 0.26F * clampClose) * vScale, 0.34F * vScale, 0.28F * vScale,
               overload, bpMix, aCannon * Mth.clamp(open1, 0.0F, 1.0F), baseSeed + 30 + c);
         }
      }

      // 内重聚能炮膛环：反向高速旋转
      if (open2 > 0.02F) {
         float cursor = spin2;
         for (int i = 0; i < 3; i++) {
            mb.emitBeveledRingArc(r2Pos, axisU, axisV, axisN, r2Radius,
               0.26F * vScale, 0.24F * vScale, cursor, cursor + 1.56F, 14,
               overload, bpMix, 0.78F, aCannon * Mth.clamp(open2, 0.0F, 1.0F), baseSeed + 40 + i);
            cursor += Mth.TWO_PI / 3.0F;
         }

         // 4 道紧绷纤细的准星激光聚束导丝（彻底消除白昼下像灰黑脏烟一样的宽螺旋带！）
         int railPts = 10;
         Vector3f[] pts = new Vector3f[railPts];
         float[] ws = new float[railPts];
         float[] as = new float[railPts];
         for (int r = 0; r < 4; r++) {
            float baseAng = r * Mth.HALF_PI + 0.39F + spin1 * 0.22F;
            for (int k = 0; k < railPts; k++) {
               float u = (float)k / (railPts - 1);
               float ang = baseAng + u * (0.28F + 0.32F * charge);
               float rad = Mth.lerp(u, r1Radius * 0.86F, r2Radius * 0.72F);
               float cs = Mth.cos(ang), sn = Mth.sin(ang);
               pts[k] = new Vector3f(
                  Mth.lerp(u, r1Pos.x, r2Pos.x) + (axisU.x * cs + axisV.x * sn) * rad,
                  Mth.lerp(u, r1Pos.y, r2Pos.y) + (axisU.y * cs + axisV.y * sn) * rad,
                  Mth.lerp(u, r1Pos.z, r2Pos.z) + (axisU.z * cs + axisV.z * sn) * rad
               );
               float taper = Mth.sin(u * Mth.PI);
               ws[k] = (0.018F + 0.024F * taper) * vScale;
               as[k] = aCannon * Mth.clamp(open2, 0.0F, 1.0F) * (0.55F + 0.45F * charge);
            }
            mb.emitCameraRibbon(pts, ws, as, TerminusSpatialFractureMeshBuilder.PART_CONDUIT,
               overload, bpMix, (r & 1) == 0 ? 0.25F : 0.75F, baseSeed + 50 + r, false);
         }

         // 炮口镇压黑洞奇点核（贯穿蓄能至发射全期 24 ~ 68t，压住炮膛白雾，展现纯黑吞光事件视界！）
         if (t >= SpatialFracturePattern.CHARGE_START && t < SpatialFracturePattern.BEAM_HOLD_END_TICK) {
            float preR = (0.28F + 0.52F * charge) * (1.0F - 0.25F * compress) * vScale;
            float preOut = 1.0F - FxMath.window(t, SpatialFracturePattern.BEAM_HOLD_END_TICK - 8.0F, SpatialFracturePattern.BEAM_HOLD_END_TICK);
            mb.emitSingularitySphere(r2Pos, preR, 12, 16, overload, bpMix, aCannon * preOut, baseSeed + 61);
         }
      }

      // 立体锥形聚束暗曜墨芯空间主光束 + 炮口折角喷流激波 + 4 道缠绕撕裂电弧（40 ~ 70t）
      if (t >= SpatialFracturePattern.BEAM_FIRE_TICK && t < SpatialFracturePattern.BEAM_HOLD_END_TICK + 3.0F) {
         float beamExtend = FxMath.easeOutCubic(FxMath.window(t, SpatialFracturePattern.BEAM_FIRE_TICK, SpatialFracturePattern.BEAM_HIT_TICK));
         float beamFade = 1.0F - FxMath.window(t, SpatialFracturePattern.BEAM_HOLD_END_TICK - 10.0F, SpatialFracturePattern.BEAM_HOLD_END_TICK + 2.0F);
         float bAlpha = alpha * beamFade;
         if (bAlpha > 0.01F) {
            Vector3f beamEnd = new Vector3f(
               Mth.lerp(beamExtend, r2Pos.x, relCenter.x),
               Mth.lerp(beamExtend, r2Pos.y, relCenter.y),
               Mth.lerp(beamExtend, r2Pos.z, relCenter.z)
            );
            int segs = 16;
            Vector3f[] bPts = new Vector3f[segs];
            float[] bWs = new float[segs];
            float[] bAs = new float[segs];
            float coreWidth = (0.72F + 0.16F * Mth.sin(t * 2.6F)) * vScale * (0.45F + 0.55F * beamFade);
            for (int k = 0; k < segs; k++) {
               float u = (float)k / (segs - 1);
               bPts[k] = new Vector3f(
                  Mth.lerp(u, r2Pos.x, beamEnd.x),
                  Mth.lerp(u, r2Pos.y, beamEnd.y),
                  Mth.lerp(u, r2Pos.z, beamEnd.z)
               );
               // 炮口处呈猛烈膨胀漏斗激波颈（u < 0.12），中段凝练紧致，命中端微扩撕裂空间！
               float muzzleFlare = (u < 0.14F) ? (1.0F + (1.0F - u / 0.14F) * 0.95F) : 1.0F;
               float impactFlare = (u > 0.86F) ? (1.0F + ((u - 0.86F) / 0.14F) * 0.45F) : 1.0F;
               bWs[k] = coreWidth * muzzleFlare * impactFlare;
               bAs[k] = bAlpha * (u < 0.04F ? (u / 0.04F) : 1.0F);
            }
            mb.emitCameraRibbon(bPts, bWs, bAs, TerminusSpatialFractureMeshBuilder.PART_BEAM,
               1.0F, bpMix, 0.55F, baseSeed + 70, true);

            // 沿主光束高速前掠的 3 道折角撕裂空间电弧（打破死板笔直塑料筒感！）
            int arcSegs = 14;
            Vector3f[] aPts = new Vector3f[arcSegs];
            float[] aWs = new float[arcSegs];
            float[] aAs = new float[arcSegs];
            for (int e = 0; e < 3; e++) {
               float phBase = e * (Mth.TWO_PI / 3.0F) - t * 0.52F;
               for (int k = 0; k < arcSegs; k++) {
                  float u = (float)k / (arcSegs - 1);
                  float jagAng = phBase + u * 8.5F + Mth.sin(u * 19.0F - t * 1.4F + e * 2.1F) * 0.65F;
                  float helR = coreWidth * (0.62F + 0.36F * Mth.sin(u * 13.0F + e * 1.7F)) * Mth.sin(u * Mth.PI);
                  float cs = Mth.cos(jagAng), sn = Mth.sin(jagAng);
                  aPts[k] = new Vector3f(
                     Mth.lerp(u, r2Pos.x, beamEnd.x) + (axisU.x * cs + axisV.x * sn) * helR,
                     Mth.lerp(u, r2Pos.y, beamEnd.y) + (axisU.y * cs + axisV.y * sn) * helR,
                     Mth.lerp(u, r2Pos.z, beamEnd.z) + (axisU.z * cs + axisV.z * sn) * helR
                  );
                  aWs[k] = (0.032F + 0.042F * Mth.sin(u * Mth.PI)) * vScale;
                  aAs[k] = bAlpha * 0.92F;
               }
               mb.emitCameraRibbon(aPts, aWs, aAs, TerminusSpatialFractureMeshBuilder.PART_CONDUIT,
                  1.0F, bpMix, e == 2 ? 0.92F : 0.35F, baseSeed + 85 + e, false);
            }

            // 炮口前方 1 道极薄八边形音爆激波棱环（彻底取消光束中段那 3 个太阳能板小圈！）
            float shockPhase = ((t - SpatialFracturePattern.BEAM_FIRE_TICK) * 0.12F) % 1.0F;
            float su = shockPhase * 0.28F * beamExtend;
            Vector3f ringP = new Vector3f(
               Mth.lerp(su, r2Pos.x, beamEnd.x),
               Mth.lerp(su, r2Pos.y, beamEnd.y),
               Mth.lerp(su, r2Pos.z, beamEnd.z)
            );
            float accR = (1.35F + shockPhase * 1.65F) * vScale;
            float accA = bAlpha * (1.0F - shockPhase) * 0.85F;
            mb.emitBeveledRingArc(ringP, axisU, axisV, axisN, accR, 0.075F * vScale, 0.065F * vScale,
               0.0F, Mth.TWO_PI - 0.02F, 8, 1.0F, bpMix, 0.90F, accA, baseSeed + 76);
         }
      }
   }

   private static void emitDimensionFlowerArcs(
      TerminusSpatialFractureMeshBuilder mb,
      Vector3f relCenter,
      float t,
      float radius,
      float vScale,
      float bpMix,
      float alpha,
      float pulseBoost,
      float seed01,
      int baseSeed
   ) {
      float stormIn = FxMath.easeOutCubic(FxMath.window(t, SpatialFracturePattern.STORM_START_TICK, SpatialFracturePattern.STORM_START_TICK + 16.0F));
      float stormOut = 1.0F - FxMath.window(t, SpatialFracturePattern.IMPLOSION_START_TICK, SpatialFracturePattern.SILENCE_START_TICK);
      float baseA = alpha * stormIn * stormOut;
      if (baseA <= 0.01F) {
         return;
      }

      float collapsePull = FxMath.window(t, SpatialFracturePattern.COLLAPSE_START_TICK, SpatialFracturePattern.IMPLOSION_START_TICK);
      float arcRadBase = Mth.clamp(radius * 0.68F, 8.0F, 46.0F) * (1.0F - 0.45F * collapsePull);

      // 7 道极窄高反差立体交叉双斜面空间裂痕（彻底根除图 2 飘在半空的扁平灰蓝宽弯月纸片！）
      for (int i = 0; i < 7; i++) {
         float period = 20.0F + (i % 4) * 5.5F;
         float cycle = ((t - SpatialFracturePattern.STORM_START_TICK) + i * 8.1F + seed01 * 23.0F) / period;
         int cycleIdx = (int)Math.floor(cycle);
         float localP = cycle - cycleIdx;
         if (localP > 0.64F) {
            continue;
         }
         float p01 = localP / 0.64F;
         float headFrac = FxMath.easeOutCubic(Math.min(1.0F, p01 * 1.55F));
         float tailFrac = FxMath.easeInQuad(Math.max(0.0F, (p01 - 0.12F) / 0.88F));
         if (tailFrac >= headFrac - 0.03F) {
            continue;
         }
         float yaw = (i * 0.897F + cycleIdx * 1.43F + seed01 * Mth.TWO_PI);
         float tilt = 0.34F + 0.62F * (((i * 37 + cycleIdx * 19) & 15) / 15.0F) * ((i & 1) == 0 ? 1.0F : -1.0F);
         Vector3f u = new Vector3f(Mth.cos(yaw), Mth.sin(tilt) * 0.58F, Mth.sin(yaw)).normalize();
         Vector3f ref = new Vector3f(-Mth.sin(yaw), Mth.cos(tilt), Mth.cos(yaw)).normalize();
         Vector3f n = new Vector3f(u).cross(ref).normalize();
         Vector3f v = new Vector3f(n).cross(u).normalize();

         float outerR = arcRadBase * (0.55F + 0.48F * ((i % 3) * 0.45F));
         // 舒展弯月剃刀比例（innerR = 0.895 * outerR）：刀腹有足够深黑裂隙对比度、两端针尖归零，既不扁成宽纸片也不细成灰铁丝
         float innerR = outerR * 0.895F;
         float arcAlpha = baseA * (1.0F - p01 * p01) * (0.78F + 0.22F * pulseBoost);
         float tone = (i % 4 == 0) ? 0.92F : (0.25F + 0.45F * ((i & 1)));
         mb.emitDomainSlashArc(relCenter, u, v, innerR, outerR,
            -1.08F, 1.08F, 18, headFrac, tailFrac,
            0.55F + 0.45F * pulseBoost, bpMix, tone, arcAlpha, baseSeed + 100 + i);
         Vector3f vCross = new Vector3f(v).mul(0.965F).fma(0.26F, n).normalize();
         mb.emitDomainSlashArc(relCenter, u, vCross, innerR, outerR,
            -1.08F, 1.08F, 18, headFrac, tailFrac,
            0.55F + 0.45F * pulseBoost, bpMix, tone, arcAlpha * 0.85F, baseSeed + 110 + i);
      }
   }

   private static void emitOrbitingShards(
      TerminusSpatialFractureMeshBuilder mb,
      Vector3f relCenter,
      float t,
      float radius,
      float vScale,
      float bpMix,
      float alpha,
      float seed01,
      int baseSeed
   ) {
      float inA = FxMath.easeOutCubic(FxMath.window(t, 60.0F, 82.0F));
      float outA = 1.0F - FxMath.window(t, SpatialFracturePattern.AFTERMATH_HANDOFF_TICK, SpatialFracturePattern.TOTAL_LIFETIME - 4.0F);
      float sAlpha = alpha * inA * outA;
      if (sAlpha <= 0.01F) {
         return;
      }

      float postBlast = FxMath.easeOutCubic(FxMath.window(t, SpatialFracturePattern.DETONATE_TICK, SpatialFracturePattern.DETONATE_TICK + 24.0F));
      float implosion = FxMath.window(t, SpatialFracturePattern.IMPLOSION_START_TICK, SpatialFracturePattern.DETONATE_TICK);
      float baseOrbit = Mth.clamp(radius * 0.68F, 7.5F, 48.0F);

      int count = 32;
      for (int i = 0; i < count; i++) {
         float fi = (float)i / count;
         float ang = fi * Mth.TWO_PI * 2.0F + t * (0.011F + 0.010F * (i % 3)) * ((i & 1) == 0 ? 1.0F : -1.0F) + seed01 * Mth.TWO_PI;
         float rDist = baseOrbit * (0.18F + 0.92F * ((i * 29 % 17) / 16.0F));
         rDist *= (1.0F - 0.36F * implosion + 0.42F * postBlast);
         float yOff = ((i % 7) - 1.2F) * 1.45F * vScale + Mth.sin(t * 0.055F + i * 1.1F) * 0.55F + postBlast * 1.8F;
         Vector3f pos = new Vector3f(
            relCenter.x + Mth.cos(ang) * rDist,
            relCenter.y + yOff,
            relCenter.z + Mth.sin(ang) * rDist
         );

         float rotA = t * (0.042F + 0.025F * (i % 4)) + i * 0.77F;
         float rotB = t * 0.028F + i * 1.23F;
         Vector3f u = new Vector3f(Mth.cos(rotA), Mth.sin(rotB) * 0.45F, Mth.sin(rotA)).normalize();
         Vector3f upRef = new Vector3f(-Mth.sin(rotB) * 0.35F, Mth.cos(rotB), Mth.cos(rotA) * 0.35F).normalize();
         Vector3f n = new Vector3f(u).cross(upRef).normalize();
         Vector3f v = new Vector3f(n).cross(u).normalize();

         float sz = (0.55F + 0.85F * ((i * 13 % 11) / 10.0F)) * vScale;
         float elong = 0.65F + 0.65F * ((i % 4) / 3.0F);
         mb.emitFloatingMirrorShard(pos, u, v, sz, elong, bpMix, sAlpha * 0.90F, baseSeed + 140 + i);
      }
   }

   // ───────────────────────────── 纯客户端 TBO 万级物理粒子注入（0 原版粒子！） ─────────────────────────────

   static void emitTickParticles(
      GpuParticles particles,
      RandomSource rng,
      Vec3 ring1Pos,
      Vec3 ring2Pos,
      Vec3 impactCenter,
      Vector3f axisU,
      Vector3f axisV,
      Vector3f axisN,
      int age,
      float radius,
      float vScale,
      float bpMix,
      boolean suppressedByCutscene
   ) {
      if (suppressedByCutscene) {
         return;
      }
      boolean bp = bpMix > 0.5F;

      // 1. Prologue 蓄能内吸星流（0 ~ 40t）
      if (age < SpatialFracturePattern.BEAM_FIRE_TICK) {
         int n = (age >= SpatialFracturePattern.CHARGE_START) ? 14 : 7;
         for (int i = 0; i < n; i++) {
            float ang = rng.nextFloat() * Mth.TWO_PI;
            float dist = (2.8F + rng.nextFloat() * 4.5F) * vScale;
            double px = ring2Pos.x + (axisU.x * Mth.cos(ang) + axisV.x * Mth.sin(ang)) * dist + axisN.x * (rng.nextFloat() - 0.5F) * 2.0F;
            double py = ring2Pos.y + (axisU.y * Mth.cos(ang) + axisV.y * Mth.sin(ang)) * dist + axisN.y * (rng.nextFloat() - 0.5F) * 2.0F;
            double pz = ring2Pos.z + (axisU.z * Mth.cos(ang) + axisV.z * Mth.sin(ang)) * dist + axisN.z * (rng.nextFloat() - 0.5F) * 2.0F;
            int col = bp ? COL_BP_PAPER : (rng.nextFloat() < 0.65F ? COL_SPATIAL_CYAN : COL_INDIGO_VIOLET);
            particles.spawn(px, py, pz, 0.0F, 0.0F, 0.0F,
               ring2Pos.x, ring2Pos.y, ring2Pos.z, axisN.x, axisN.y, axisN.z,
               0.14F, 0.08F * vScale, 2.2F, col, 3.8F, 16 + rng.nextInt(10),
               GpuParticles.Operator.GRAVITY_PULL, GpuParticles.Shape.VELOCITY_STREAK);
         }
      }

      // 2. 光束射出飞溅晶屑（40 ~ 68t）
      if (age >= SpatialFracturePattern.BEAM_FIRE_TICK && age < SpatialFracturePattern.BEAM_HOLD_END_TICK) {
         for (int i = 0; i < 12; i++) {
            float u = rng.nextFloat();
            double px = Mth.lerp(u, ring2Pos.x, impactCenter.x) + (rng.nextFloat() - 0.5F) * 1.4F;
            double py = Mth.lerp(u, ring2Pos.y, impactCenter.y) + (rng.nextFloat() - 0.5F) * 1.4F;
            double pz = Mth.lerp(u, ring2Pos.z, impactCenter.z) + (rng.nextFloat() - 0.5F) * 1.4F;
            int col = bp ? COL_BP_PAPER : (rng.nextFloat() < 0.72F ? COL_SPATIAL_CYAN : COL_PLATINUM_SILVER);
            particles.spawn(px, py, pz,
               axisN.x * 0.48F + (rng.nextFloat() - 0.5F) * 0.22F,
               axisN.y * 0.48F + (rng.nextFloat() - 0.5F) * 0.22F,
               axisN.z * 0.48F + (rng.nextFloat() - 0.5F) * 0.22F,
               impactCenter.x, impactCenter.y, impactCenter.z, 0.0F, 1.0F, 0.0F,
               0.02F, 0.09F * vScale, 3.4F, col, 4.6F, 14 + rng.nextInt(8),
               GpuParticles.Operator.ZERO_G_DRIFT, GpuParticles.Shape.DIAMOND_CRYSTAL);
         }
      }

      // 3. 实景风暴/回场吸积漩涡（52 ~ 518t）
      if (age >= 52 && age < SpatialFracturePattern.SILENCE_START_TICK) {
         boolean imploding = age >= SpatialFracturePattern.IMPLOSION_START_TICK;
         int n = imploding ? 24 : 8;
         float rSpan = Mth.clamp(radius * 0.58F, 5.0F, 22.0F);
         for (int i = 0; i < n; i++) {
            Vector3f dir = FxMath.randomUnit(rng);
            float dist = rSpan * (0.35F + 0.65F * rng.nextFloat());
            int col = bp ? COL_BP_PAPER : pickCosmicColor(rng);
            particles.spawn(
               impactCenter.x + dir.x * dist,
               impactCenter.y + Math.abs(dir.y) * dist * 0.45F + 0.6F,
               impactCenter.z + dir.z * dist,
               0.0F, 0.0F, 0.0F,
               impactCenter.x, impactCenter.y, impactCenter.z, 0.0F, 1.0F, 0.0F,
               imploding ? 0.26F : 0.065F,
               (imploding ? 0.11F : 0.085F) * vScale,
               imploding ? 3.8F : 1.4F,
               col, imploding ? 5.2F : 3.2F, 22 + rng.nextInt(16),
               imploding ? GpuParticles.Operator.GRAVITY_PULL : GpuParticles.Operator.KEPLER_VORTEX,
               imploding ? GpuParticles.Shape.VELOCITY_STREAK : GpuParticles.Shape.DIAMOND_CRYSTAL
            );
         }
      }

      // 4. 518~524t 绝对死寂呼吸拍：凝滞全局星尘制造爆发前窒息张力
      if (age >= SpatialFracturePattern.SILENCE_START_TICK && age < SpatialFracturePattern.DETONATE_TICK) {
         particles.requestMotionScale(0.05F);
      }
   }

   /** 524t 终极实景碎星超新星爆轰瞬间粒子齐爆（星核 + 棱晶碎钻 + 速度流线三层叠加）。 */
   static void emitSupernovaBurst(GpuParticles particles, RandomSource rng, Vec3 center, float radius, float vScale, float bpMix) {
      boolean bp = bpMix > 0.5F;
      // 220 颗高速径向爆碎速度流线 + 棱晶碎钻
      for (int i = 0; i < 220; i++) {
         Vector3f dir = FxMath.randomUnit(rng);
         float spd = (0.55F + rng.nextFloat() * 1.85F) * Mth.clamp(radius / 18.0F, 0.7F, 1.8F);
         int col = bp ? COL_BP_PAPER : pickCosmicColor(rng);
         GpuParticles.Shape shape = (i % 3 == 0) ? GpuParticles.Shape.VELOCITY_STREAK
            : (i % 3 == 1 ? GpuParticles.Shape.DIAMOND_CRYSTAL : GpuParticles.Shape.STAR_CORE);
         particles.spawn(
            center.x + dir.x * 0.45F, center.y + dir.y * 0.45F, center.z + dir.z * 0.45F,
            dir.x * spd, dir.y * spd * 0.68F + 0.12F, dir.z * spd,
            center.x, center.y, center.z, 0.0F, 1.0F, 0.0F,
            0.015F, (0.12F + rng.nextFloat() * 0.16F) * vScale,
            shape == GpuParticles.Shape.VELOCITY_STREAK ? 5.2F : 0.4F,
            col, 7.5F, 26 + rng.nextInt(26),
            GpuParticles.Operator.ZERO_G_DRIFT, shape
         );
      }
   }

   /** 每帧向 GPU 实例化 3D 丝带池注入蓄能虹吸丝与电弧。 */
   static void collectTickRibbons(
      FxFrame frame,
      RibbonParticles ribbons,
      Vec3 ring1Pos,
      Vec3 ring2Pos,
      Vec3 impactCenter,
      Vector3f axisU,
      Vector3f axisV,
      float t,
      float vScale,
      float bpMix,
      float alpha,
      float seed01,
      boolean suppressedByCutscene
   ) {
      if (suppressedByCutscene || alpha <= 0.02F) {
         return;
      }
      boolean bp = bpMix > 0.5F;
      // 1. Prologue 炮膛电磁约束弧丝
      if (t >= 12.0F && t < SpatialFracturePattern.GATE_FADE_END) {
         float fade = (1.0F - FxMath.window(t, SpatialFracturePattern.GATE_FADE_START, SpatialFracturePattern.GATE_FADE_END)) * alpha;
         for (int i = 0; i < 4; i++) {
            float ang = t * 0.11F + i * Mth.HALF_PI + seed01 * Mth.TWO_PI;
            double r1 = 2.6 * vScale;
            double r2 = 1.6 * vScale;
            Vec3 s = ring1Pos.add((axisU.x * Mth.cos(ang) + axisV.x * Mth.sin(ang)) * r1,
               (axisU.y * Mth.cos(ang) + axisV.y * Mth.sin(ang)) * r1,
               (axisU.z * Mth.cos(ang) + axisV.z * Mth.sin(ang)) * r1);
            Vec3 e = ring2Pos.add((axisU.x * Mth.cos(ang + 1.1F) + axisV.x * Mth.sin(ang + 1.1F)) * r2,
               (axisU.y * Mth.cos(ang + 1.1F) + axisV.y * Mth.sin(ang + 1.1F)) * r2,
               (axisU.z * Mth.cos(ang + 1.1F) + axisV.z * Mth.sin(ang + 1.1F)) * r2);
            Vec3 ctrl = new Vec3((axisU.x * Mth.cos(ang + 0.55F)) * 1.4, 0.85, (axisV.z * Mth.sin(ang + 0.55F)) * 1.4);
            int col = bp ? COL_BP_PAPER : ((i & 1) == 0 ? COL_SPATIAL_CYAN : COL_INDIGO_VIOLET);
            ribbons.addCurvedRibbon(frame, s, e, ctrl, 8, 0.065F * vScale, col, 4.2F, fade * 0.82F,
               RibbonParticles.Style.CELESTIAL_SIPHON, (seed01 + i * 0.23F) % 1.0F);
         }
      }

      // 2. 实景坍缩吸积虹吸流线（486 ~ 518t）
      if (t >= SpatialFracturePattern.COLLAPSE_START_TICK && t < SpatialFracturePattern.SILENCE_START_TICK) {
         float pull = FxMath.window(t, SpatialFracturePattern.COLLAPSE_START_TICK, SpatialFracturePattern.SILENCE_START_TICK);
         for (int i = 0; i < 6; i++) {
            float ang = i * (Mth.TWO_PI / 6.0F) + t * 0.065F + seed01 * 6.28F;
            float dist = (11.5F - 6.5F * pull) * vScale;
            Vec3 outer = impactCenter.add(Mth.cos(ang) * dist, 1.5 + (i % 3) * 1.4, Mth.sin(ang) * dist);
            Vec3 ctrl = new Vec3(-Mth.sin(ang) * dist * 0.35, 1.8, Mth.cos(ang) * dist * 0.35);
            int col = bp ? COL_BP_PAPER : (i % 3 == 0 ? COL_RIFT_MAGENTA : COL_SPATIAL_CYAN);
            ribbons.addCurvedRibbon(frame, outer, impactCenter, ctrl, 10, 0.095F * vScale, col, 5.0F, alpha * (0.45F + 0.55F * pull),
               RibbonParticles.Style.FLOWING_PULSE, (seed01 + i * 0.17F) % 1.0F);
         }
      }
   }

   private static int pickCosmicColor(RandomSource rng) {
      float r = rng.nextFloat();
      if (r < 0.44F) return COL_SPATIAL_CYAN;
      if (r < 0.72F) return COL_PLATINUM_SILVER;
      if (r < 0.90F) return COL_INDIGO_VIOLET;
      if (r < 0.96F) return COL_ABYSS_ROYAL;
      return COL_RIFT_MAGENTA;
   }
}
