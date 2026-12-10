package QWQ.QingYi.annihilationblade.stellaris.fx.star_sea;

import QWQ.QingYi.annihilationblade.infinity_stellaris.item.InfinityStellarisItemSupport;
import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.blade.StellarisPhaseState;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisClock;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisQuality;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisParticles;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import javax.annotation.Nullable;
import mods.flammpfeil.slashblade.entity.EntityAbstractSummonedSword;
import mods.flammpfeil.slashblade.entity.EntityBlisteringSwords;
import mods.flammpfeil.slashblade.entity.EntityDrive;
import mods.flammpfeil.slashblade.entity.EntityHeavyRainSwords;
import mods.flammpfeil.slashblade.entity.EntitySpiralSwords;
import mods.flammpfeil.slashblade.entity.EntityStormSwords;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;

/**
 * 立体体积星海光幕粒子发射、演示生成、帧级构网合批与世界重打光提交器（Step 9.2 自 {@link StarSeaVeilManager} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class StarSeaVeilRenderSupport {
   // 零 GC 复用单剑独立尾羽与长剑溢出段切片缓冲
   private static final List<Vec3> SCRATCH_SPINE = new ArrayList<>(32);
   private static final List<Vec3> SCRATCH_RAIL_A = new ArrayList<>(32);
   private static final List<Vec3> SCRATCH_RAIL_B = new ArrayList<>(32);

   private StarSeaVeilRenderSupport() {
   }

   /** 沿活跃星海光幕曲面与星渊幻影剑抛洒全分辨率 TBO 四角星芒雨与星钻微屑。 */
   static void emitVeilParticles(StarSeaVeilManager mgr, StellarisParticles particles) {
      if (mgr.panels.isEmpty() && mgr.trackedSwords.isEmpty() && mgr.showcaseSwords.isEmpty()) {
         return;
      }
      float now = StellarisClock.renderTimeSeconds();
      float phase = StellarisPhaseState.bladePhase();
      mgr.particleTickCursor++;

      for (int i = 0; i < mgr.panels.size(); i++) {
         StarSeaVeilData.VeilPanel p = mgr.panels.get(i);
         if (!p.emitStars || p.railA.size() < 2 || p.railB.size() < 2) {
            continue;
         }
         float fade = p.lifeFade(now);
         if (fade <= 0.08F) {
            continue;
         }
         float revFront = p.revealFront(now);
         float disFront = p.dissolveFront(now);

         // Step 3.8 诞生织梭前锋（0~0.35s）：沿 u ≈ revealFront 向心汇聚炽亮星丝与星核
         if (revFront < 1.04F) {
            float uHead = Mth.clamp(revFront, 0.02F, 0.99F);
            Vec3 headA = StarSeaVeilData.samplePolyline(p.railA, uHead);
            Vec3 headB = StarSeaVeilData.samplePolyline(p.railB, uHead);
            double lift = p.archHeight * Math.sin(Math.PI * uHead) * 0.82;
            for (int s = 0; s < 4; s++) {
               float hs = StarSeaVeilData.hashFloat(mgr.particleTickCursor * 31 + i * 19 + s * 13);
               float hs2 = StarSeaVeilData.hashFloat(mgr.particleTickCursor * 47 + i * 23 + s * 7 + 3);
               Vec3 dst = headA.lerp(headB, hs).add(0.0, lift, 0.0);
               Vec3 jitter = new Vec3((hs2 - 0.5) * 1.1, (hs - 0.5) * 0.9, (hs - hs2) * 1.1);
               Vec3 spawnPos = dst.add(jitter);
               Vec3 pullVel = dst.subtract(spawnPos).scale(0.16);
               particles.spawn(
                  spawnPos.x, spawnPos.y, spawnPos.z,
                  (float)pullVel.x, (float)pullVel.y, (float)pullVel.z,
                  dst.x, dst.y, dst.z,
                  0.0F, 1.0F, 0.0F, 0.08F,
                  (s == 0) ? 0.068F : 0.044F, 0.08F,
                  (s == 0) ? 0xF2FDFF : StarSeaVeilData.pickPhaseStarColor(phase, hs),
                  (s == 0) ? 5.6F : 3.6F,
                  10 + s * 2,
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  (s & 1) == 0 ? StellarisParticles.Shape.VELOCITY_STREAK : StellarisParticles.Shape.STAR_CORE
               );
            }
         }

         // Step 3.8 消散烧蚀期：沿 Curl 旋度场抛洒星金/电紫余烬星尘
         if (disFront > 0.03F && disFront < 0.96F) {
            for (int d = 0; d < 3; d++) {
               float hd1 = StarSeaVeilData.hashFloat(mgr.particleTickCursor * 59 + i * 29 + d * 11);
               float hd2 = StarSeaVeilData.hashFloat(mgr.particleTickCursor * 71 + i * 37 + d * 17 + 5);
               float uSample = Mth.clamp(1.0F - disFront * 0.85F + (hd1 - 0.5F) * 0.45F, 0.04F, 0.96F);
               Vec3 pa = StarSeaVeilData.samplePolyline(p.railA, uSample);
               Vec3 pb = StarSeaVeilData.samplePolyline(p.railB, uSample);
               double lift = p.archHeight * Math.sin(Math.PI * uSample) * Math.sin(Math.PI * hd2) * 0.82;
               Vec3 pos = pa.lerp(pb, hd2).add(0.0, lift, 0.0);
               float curlAng = (hd1 * 6.2831853F) + now * 1.8F;
               // Step 9.4 净化：纯深空星金与切伦科夫冰青烧蚀余烬（0% 粉紫绯红）
               int emberCol = ((d + i) & 1) == 0 ? (phase > 0.5F ? 0xFFE69A : 0xFFD47E) : (phase > 0.5F ? 0x7AF8FF : 0x3CEBFF);
               particles.spawn(
                  pos.x, pos.y, pos.z,
                  (float)Math.cos(curlAng) * 0.036F, 0.014F + hd2 * 0.028F, (float)Math.sin(curlAng) * 0.036F,
                  pos.x, pos.y, pos.z,
                  0.0F, 1.0F, 0.0F, 0.06F,
                  0.038F + hd1 * 0.026F, 0.06F, emberCol, 4.2F * fade,
                  20 + (int)(hd2 * 16.0F),
                  StellarisParticles.Operator.ZERO_G_DRIFT,
                  (d == 0) ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE
               );
            }
         }

         int count = (p.mode == StarSeaVeilManager.VeilMode.SLASH_COMBO) ? 2 : 3;
         for (int k = 0; k < count; k++) {
            float h1 = StarSeaVeilData.hashFloat(mgr.particleTickCursor * 17 + i * 31 + k * 7);
            float h2 = StarSeaVeilData.hashFloat(mgr.particleTickCursor * 29 + i * 13 + k * 19 + 5);
            float h3 = StarSeaVeilData.hashFloat(mgr.particleTickCursor * 43 + i * 23 + k * 11 + 9);
            float uLim = Math.min(1.0F, Math.max(0.08F, revFront));
            float uPick = h1 * uLim;
            Vec3 ptA = StarSeaVeilData.samplePolyline(p.railA, uPick);
            Vec3 ptB = StarSeaVeilData.samplePolyline(p.railB, uPick);
            // 当两轨在远端分叉为双彗尾时，粒子自动贴靠左右彗羽本身，杜绝漂浮在空旷蓝天上的孤立白点
            float vSample = h2;
            if (ptA.distanceTo(ptB) > p.splitSpanHard * 0.92F) {
               vSample = (h2 < 0.5F) ? (h2 * 0.24F) : (1.0F - (1.0F - h2) * 0.24F);
            }
            Vec3 pos = ptA.lerp(ptB, vSample);
            double archLift = p.archHeight * Math.sin(Math.PI * uPick) * Math.sin(Math.PI * vSample) * 0.42;
            pos = pos.add((h3 - 0.5) * 0.35, archLift + (h2 - 0.5) * 0.25, (h1 - 0.5) * 0.35);

            boolean isCrystal = ((mgr.particleTickCursor + k + i) % 5) == 0;
            boolean isBokeh = !isCrystal && ((mgr.particleTickCursor + k + i) % 9) == 0;
            StellarisParticles.Shape shape = isCrystal
               ? StellarisParticles.Shape.DIAMOND_CRYSTAL
               : (isBokeh ? StellarisParticles.Shape.HEX_BOKEH : StellarisParticles.Shape.STAR_CORE);

            int rgb = StarSeaVeilData.pickPhaseStarColor(phase, h3);
            float radius = isBokeh ? (0.055F + 0.030F * h2) : (isCrystal ? (0.032F + 0.022F * h1) : (0.044F + 0.038F * h2));
            float emit = isBokeh ? 1.55F : (3.2F + 2.4F * h1);

            particles.spawn(
               pos.x, pos.y, pos.z,
               (h1 - 0.5F) * 0.018F, -0.008F - h2 * 0.014F, (h3 - 0.5F) * 0.018F,
               pos.x, pos.y, pos.z,
               0.0F, 1.0F, 0.0F, 0.05F,
               radius, 0.05F, rgb, emit * fade * (1.0F - disFront * 0.65F),
               22 + (int)(h1 * 20.0F),
               StellarisParticles.Operator.ZERO_G_DRIFT,
               shape
            );
         }
      }

      // 飞行态幻影剑尾流细闪星屑
      for (StarSeaVeilData.TrackedSword tr : mgr.trackedSwords.values()) {
         if (!tr.aliveInWorld || !tr.launched || tr.sealed) {
            continue;
         }
         int rgb = StarSeaVeilData.pickPhaseStarColor(phase, StarSeaVeilData.hashFloat(mgr.particleTickCursor + tr.entityId));
         particles.spawn(
            tr.renderPos.x, tr.renderPos.y, tr.renderPos.z,
            0.0F, 0.01F, 0.0F,
            tr.renderPos.x, tr.renderPos.y, tr.renderPos.z,
            0.0F, 1.0F, 0.0F, 0.05F,
            0.040F, 0.12F, rgb, 2.8F, 12,
            StellarisParticles.Operator.ZERO_G_DRIFT,
            StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }

   /** FALLBACK 降级档轻量化客户端星尘兜底。 */
   static void tickFallback(StarSeaVeilManager mgr, ClientLevel level) {
      if (mgr.panels.isEmpty()) {
         return;
      }
      for (int i = 0; i < mgr.panels.size(); i++) {
         StarSeaVeilData.VeilPanel p = mgr.panels.get(i);
         if (p.railA.size() >= 2 && p.railB.size() >= 2) {
            Vec3 c = p.approxCenter();
            level.addParticle(ParticleTypes.END_ROD, c.x, c.y, c.z, 0.0, 0.01, 0.0);
         }
      }
   }

   /**
    * 供 {@code /stellaris debug test veil} 调用：在玩家前方一键生成多形态立体星海光幕综合验收场
    * （含横跨空中的巨幅可穿行弯曲银河拱桥、双交叉连斩立体星海绸带、以及 4 柄 3D 星渊蓝宝石棱晶幻影剑）。
    */
   static void spawnShowcaseVeil(StarSeaVeilManager mgr, Vec3 feetPos, Vec3 lookDir) {
      float now = StellarisClock.renderTimeSeconds();
      Vec3 horiz = new Vec3(lookDir.x, 0.0, lookDir.z);
      if (horiz.lengthSqr() < 1.0E-4) {
         horiz = new Vec3(0.0, 0.0, 1.0);
      } else {
         horiz = horiz.normalize();
      }
      Vec3 right = horiz.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
      Vec3 up = new Vec3(0.0, 1.0, 0.0);

      // 1. 巨幅弯曲立体星海银河拱桥（新月流线首尾优雅收拢探地，中段宽阔厚实 4.2m × 1.6m，正面仰观与内部穿行皆震撼）
      Vec3 anchor = feetPos.add(horiz.scale(5.8)).add(up.scale(0.35));
      List<Vec3> archRailA = new ArrayList<>(12);
      List<Vec3> archRailB = new ArrayList<>(12);
      for (int i = 0; i <= 10; i++) {
         float t = i / 10.0F;
         float sinT = (float)Math.sin(Math.PI * t);
         float widthEnv = 0.28F + 0.72F * (float)Math.pow(sinT, 0.55);
         float x = (t - 0.5F) * 14.8F;
         float y = sinT * 5.6F + 0.10F;
         float zCurve = (float)Math.cos(Math.PI * t) * 1.45F;
         // 前沿轨略微高昂，后沿轨向纵深舒展，使拱桥正面完整向玩家敞开广袤银河面而非暴露侧壁
         archRailA.add(anchor.add(right.scale(x)).add(up.scale(y + 0.45F * widthEnv)).add(horiz.scale(zCurve - 1.55F * widthEnv)));
         archRailB.add(anchor.add(right.scale(x * 0.96F)).add(up.scale(y * 0.76F - 0.35F * widthEnv)).add(horiz.scale(zCurve + 2.35F * widthEnv)));
      }
      StarSeaVeilData.VeilPanel showcaseArch = new StarSeaVeilData.VeilPanel(
         mgr.nextPanelId++, StarSeaVeilManager.VeilMode.SHOWCASE, archRailA, archRailB, null, null, false,
         now, 16.0F, 0.72F, 0.45F, 1.04F, mgr.nextSeed(), true, true
      );
      showcaseArch.splitSpanStart = 9.0F;
      showcaseArch.splitSpanHard = 16.0F;
      mgr.addPanelWithCap(showcaseArch, now);

      // 1b. Step 9.4 专项演示：三剑扇形齐射动态混合星海翼幕（复现扇形连发：近中段无缝连片零裂缝 → 远端自然分叉成 3 条星海彗尾）
      Vec3 fanOrigin = feetPos.add(horiz.scale(2.2)).add(up.scale(3.6));
      List<Vec3> fanLeft = new ArrayList<>(10);
      List<Vec3> fanMid = new ArrayList<>(10);
      List<Vec3> fanRight = new ArrayList<>(10);
      for (int i = 0; i <= 9; i++) {
         float t = i / 9.0F;
         double forwardDist = t * 18.5;
         double spread = 0.42 + t * 5.6;
         double liftY = Math.sin(Math.PI * t) * 1.35 + t * 1.1;
         fanLeft.add(fanOrigin.add(horiz.scale(forwardDist)).add(right.scale(-spread)).add(up.scale(liftY)));
         fanMid.add(fanOrigin.add(horiz.scale(forwardDist * 1.03)).add(up.scale(liftY + 0.35 * Math.sin(Math.PI * t))));
         fanRight.add(fanOrigin.add(horiz.scale(forwardDist)).add(right.scale(spread)).add(up.scale(liftY)));
      }
      StarSeaVeilData.VeilPanel fanPanelL = new StarSeaVeilData.VeilPanel(
         mgr.nextPanelId++, StarSeaVeilManager.VeilMode.SUMMONED_SWORD, fanLeft, new ArrayList<>(fanMid), null, null, false,
         now, 16.0F, 0.46F, 0.42F, 1.02F, mgr.nextSeed(), true, true
      );
      fanPanelL.seamB = true;
      fanPanelL.splitSpanStart = 3.6F;
      fanPanelL.splitSpanHard = 7.6F;
      StarSeaVeilData.VeilPanel fanPanelR = new StarSeaVeilData.VeilPanel(
         mgr.nextPanelId++, StarSeaVeilManager.VeilMode.SUMMONED_SWORD, fanMid, fanRight, null, null, false,
         now, 16.0F, 0.46F, 0.42F, 1.02F, mgr.nextSeed(), true, true
      );
      fanPanelR.seamA = true;
      fanPanelR.drawRailASkeleton = false;
      fanPanelR.splitSpanStart = 3.6F;
      fanPanelR.splitSpanHard = 7.6F;
      mgr.addPanelWithCap(fanPanelL, now);
      mgr.addPanelWithCap(fanPanelR, now);

      // 2. 低空斜切近战连斩立体星海绸带（宽幅舒展新月弧幕，零交叉自扭结，便于验证地表软融合、3D 断面与连斩星结）
      Vec3 lowCenter = feetPos.add(horiz.scale(3.4)).add(up.scale(1.15));
      List<Vec3> slashA = new ArrayList<>(10);
      List<Vec3> slashB = new ArrayList<>(10);
      for (int i = 0; i <= 8; i++) {
         float t = i / 8.0F;
         float sinT = (float)Math.sin(Math.PI * t);
         float ang = -1.18F + 2.36F * t;
         double ca = Math.cos(ang);
         double sa = Math.sin(ang);
         slashA.add(lowCenter.add(right.scale(sa * 3.15)).add(horiz.scale(ca * 2.05)).add(up.scale(-0.35 + t * 1.10)));
         slashB.add(lowCenter.add(right.scale(sa * 3.55)).add(horiz.scale(ca * 2.55 + 0.45 * sinT)).add(up.scale(0.68 + t * 0.95 + 0.42 * sinT)));
      }
      StarSeaVeilData.VeilPanel lowPanel = new StarSeaVeilData.VeilPanel(
         mgr.nextPanelId++, StarSeaVeilManager.VeilMode.SLASH_COMBO, slashA, slashB, null, null, false,
         now, 16.0F, 0.28F, 0.28F, 1.00F, mgr.nextSeed(), true, true
      );
      lowPanel.hasStarKnot = true;
      lowPanel.splitSpanStart = 7.5F;
      lowPanel.splitSpanHard = 14.0F;
      mgr.addPanelWithCap(lowPanel, now);
      // 展示场连斩接缝处常驻脉冲「星结」
      mgr.spawnStarKnot(StarSeaVeilData.samplePolyline(slashA, 0.50F), now, 16.0F, 0.85F, true);

      // 3. 4 柄 3D 星渊蓝宝石棱晶幻影剑沿拱桥前沿悬列 + 2 处循环电离命中冲击环展示
      float baseYaw = (float)(Math.atan2(horiz.x, horiz.z) * (180.0 / Math.PI));
      for (int k = 0; k < 4; k++) {
         float side = (k - 1.5F) * 1.45F;
         Vec3 sp = feetPos.add(horiz.scale(4.2 + Math.abs(side) * 0.35)).add(right.scale(side)).add(up.scale(1.95 + (k % 2) * 0.55));
         float swYaw = baseYaw + side * 8.0F;
         float swPitch = -12.0F + k * 7.0F;
         mgr.showcaseSwords.add(new StarSeaVeilData.ShowcaseSword(
            sp, swYaw, swPitch, k * 35.0F, mgr.nextSeed(), now, 16.0F, true
         ));
         if (k == 1 || k == 2) {
            double yr = Math.toRadians(swYaw);
            double xr = Math.toRadians(swPitch);
            Vec3 swDir = new Vec3(Math.sin(yr) * Math.cos(xr), Math.sin(xr), Math.cos(yr) * Math.cos(xr));
            mgr.spawnImpactRing(sp.add(swDir.scale(1.35)), swDir, now, 16.0F, 1.45F, true);
         }
      }
      mgr.ensureEffectAlive();
   }

   // ─────────────────────────── 5. 每帧向 StarSeaVeilMeshBuilder 合批构网 ───────────────────────────

   static boolean buildFrameMesh(StarSeaVeilManager mgr, FxFrame frame, StarSeaVeilMeshBuilder builder, StellarisQuality.Spec spec) {
      if (!mgr.hasActiveVisuals()) {
         return false;
      }
      float now = StellarisClock.renderTimeSeconds();
      StellarisConfigSnapshot cfg = StellarisConfigSnapshot.current();
      boolean allowVol = cfg.starSeaVeilEnabled() && spec.veilSteps() > 0;
      boolean allowSword = cfg.replaceVanillaSummonedSword();

      builder.beginFrame(frame.viewProjection);
      boolean any = false;

      // 每帧重置各剑截断溢出标记，由 syncLiveRails 按当前两剑真实弧长重新测定
      for (StarSeaVeilData.TrackedSword tr : mgr.trackedSwords.values()) {
         tr.hasOverflowTail = false;
      }

      // 1. 构筑全部活跃立体星海光幕（支持共享轨无缝焊接 + 远端超宽自动分叉为独立尾羽）
      for (int i = 0; i < mgr.panels.size(); i++) {
         StarSeaVeilData.VeilPanel panel = mgr.panels.get(i);
         if (panel.expired(now)) {
            continue;
         }
         panel.syncLiveRails();
         if (panel.railA.size() < 2 || panel.railB.size() < 2) {
            continue;
         }
         float fade = panel.lifeFade(now);
         if (fade <= 0.003F) {
            continue;
         }
         double dist = panel.approxCenter().distanceTo(frame.camera);
         if (dist > 160.0) {
            continue;
         }
         int segs = StarSeaVeilMeshBuilder.chooseVeilSegments(dist);
         builder.appendVeilPanel(
            frame.camera,
            panel.railA,
            panel.railB,
            segs,
            panel.halfThickness,
            panel.archHeight,
            fade,
            panel.energyScale,
            panel.collapseProgress(now),
            panel.revealFront(now),
            panel.dissolveFront(now),
            panel.ageNormalized(now),
            panel.hasStarKnot,
            panel.seamA,
            panel.seamB,
            panel.drawRailASkeleton,
            panel.drawRailBSkeleton,
            panel.splitSpanStart,
            panel.splitSpanHard,
            panel.mode.id,
            panel.seed,
            allowVol,
            true
         );
         any = true;
      }

      // 2. 构筑全族无尽星空星渊棱晶幻影剑 + 未配对单剑/长剑溢出段独立立体星海尾羽
      for (StarSeaVeilData.TrackedSword tr : mgr.trackedSwords.values()) {
         if (tr.aliveInWorld && allowSword) {
            if (tr.renderPos.distanceTo(frame.camera) <= 130.0) {
               builder.appendCosmicPrismSword(
                  frame.camera,
                  tr.renderPos,
                  tr.yRot, tr.xRot, tr.roll,
                  tr.hasHitEntity, tr.hitEntityYRot, tr.offsetYaw,
                  tr.stateValue(),
                  1.0F,
                  1.08F,
                  tr.seed,
                  frame.time
               );
               any = true;
            }
         }
         // 未配对成幕的飞行单剑（或大发散角孤剑）升级为修长立体星海尾羽；长剑超出桥接段部分同样自然接续为星海尾羽
         boolean emitSolo = tr.launched && !tr.pairedIntoVeil && tr.trail.size() >= 2;
         boolean emitOverflow = tr.launched && tr.pairedIntoVeil && tr.hasOverflowTail && tr.trail.size() >= 2;
         if (emitSolo || emitOverflow) {
            float trailAge = tr.sealed && tr.sealedSec >= 0.0F ? (now - tr.sealedSec) : 0.0F;
            float trailFade = tr.sealed ? Math.max(0.0F, 1.0F - trailAge / 1.55F) : 1.0F;
            if (trailFade > 0.015F && tr.renderPos.distanceTo(frame.camera) <= 145.0) {
               boolean okSpine;
               if (emitOverflow) {
                  okSpine = StarSeaVeilData.slicePolylineFromLength(tr.trail, tr.overflowStartDist, SCRATCH_SPINE);
               } else {
                  SCRATCH_SPINE.clear();
                  SCRATCH_SPINE.addAll(tr.trail);
                  okSpine = SCRATCH_SPINE.size() >= 2;
               }
               if (okSpine && allowVol && StarSeaVeilData.buildStandaloneRibbonRails(SCRATCH_SPINE, frame.camera, 1.08F, SCRATCH_RAIL_A, SCRATCH_RAIL_B)) {
                  float fadeCurve = trailFade * trailFade;
                  float dis = tr.sealed ? Mth.clamp(trailAge / 1.55F, 0.0F, 1.0F) : 0.0F;
                  builder.appendVeilPanel(
                     frame.camera,
                     SCRATCH_RAIL_A,
                     SCRATCH_RAIL_B,
                     14,
                     0.28F,
                     0.04F,
                     fadeCurve,
                     1.10F,
                     0.0F,
                     1.25F,
                     dis,
                     dis,
                     false,
                     false,
                     false,
                     false,
                     false,
                     6.0F,
                     12.0F,
                     StarSeaVeilManager.VeilMode.SUMMONED_SWORD.id,
                     tr.seed,
                     true,
                     false
                  );
                  any = true;
               }
            }
         }
      }

      // 3. 展示场星渊棱晶幻影剑
      for (int i = 0; i < mgr.showcaseSwords.size(); i++) {
         StarSeaVeilData.ShowcaseSword sw = mgr.showcaseSwords.get(i);
         float a = sw.alpha(now);
         if (a <= 0.005F) {
            continue;
         }
         builder.appendCosmicPrismSword(
            frame.camera,
            sw.pos,
            sw.yRot, sw.xRot, sw.roll + frame.time * 28.0F,
            false, 0.0F, 0.0F,
            sw.flyingStyle ? 0.5F : 0.0F,
            a, 1.12F, sw.seed, frame.time
         );
         any = true;
      }

      // 4. 模式 A 连斩接缝「星结」全分辨率十字星芒
      for (int i = 0; i < mgr.starKnots.size(); i++) {
         StarSeaVeilData.StarKnot knot = mgr.starKnots.get(i);
         float str = knot.strength(now);
         if (str <= 0.01F || knot.pos.distanceTo(frame.camera) > 130.0) {
            continue;
         }
         builder.appendStarKnotFlare(frame.camera, knot.pos, knot.radius * (0.78F + 0.32F * str), str, 1.35F, knot.seed);
         any = true;
      }

      // 5. 模式 B 幻影剑命中 3D 电离冲击环
      for (int i = 0; i < mgr.impactRings.size(); i++) {
         StarSeaVeilData.ImpactRing ring = mgr.impactRings.get(i);
         float prog = ring.progress(now);
         if (prog < 0.0F || ring.pos.distanceTo(frame.camera) > 130.0) {
            continue;
         }
         builder.appendImpactShockRing(frame.camera, ring.pos, ring.axisDir, prog, ring.maxRadius, 1.25F, ring.seed);
         any = true;
      }

      return any && builder.uploadFrame();
   }

   // ─────────────────────────── 5b. Stage 4 世界重打光光源采集 & 变形星芒光学贡献（Step 3.8） ───────────────────────────

   /** 采集本帧最多 8 组星海光幕/织梭头/星结世界重打光锚点（零 GC 复用缓冲，供 {@code st_star_sea_veil_relight} 上传）。 */
   static int prepareRelightUniforms(StarSeaVeilManager mgr, FxFrame frame) {
      float now = StellarisClock.renderTimeSeconds();
      float phase = StellarisPhaseState.bladePhase();
      int count = 0;

      // Step 9.4 净化：纯深空切伦科夫冰青 × 皇家深蓝 ↔ 高能炽青 × 星金白（0% 粉紫绯红）
      float cyanR = Mth.lerp(phase, 0.04F, 0.24F);
      float cyanG = Mth.lerp(phase, 0.72F, 0.94F);
      float cyanB = 1.00F;
      float royalR = Mth.lerp(phase, 0.08F, 0.62F);
      float royalG = Mth.lerp(phase, 0.30F, 0.78F);
      float royalB = Mth.lerp(phase, 1.00F, 0.94F);

      for (int i = 0; i < mgr.panels.size() && count < StarSeaVeilManager.MAX_RELIGHT_LIGHTS; i++) {
         StarSeaVeilData.VeilPanel p = mgr.panels.get(i);
         if (p.expired(now) || p.railA.size() < 2 || p.railB.size() < 2) {
            continue;
         }
         float fade = p.lifeFade(now) * (1.0F - p.dissolveFront(now) * 0.78F);
         if (fade <= 0.05F) {
            continue;
         }
         Vec3 apex = p.apexWorldPos();
         if (apex.distanceTo(frame.camera) > 76.0) {
            continue;
         }
         Vector3f rel = frame.rel(apex);
         float rad = (p.mode == StarSeaVeilManager.VeilMode.SLASH_COMBO) ? 9.0F : (12.5F + Math.min(5.0F, p.halfThickness * 4.5F));
         float inten = ((p.mode == StarSeaVeilManager.VeilMode.SLASH_COMBO) ? 0.78F : 1.10F) * fade * p.energyScale;
         boolean altTint = ((p.id & 1) == 1);
         putRelightSlot(mgr, count++, rel.x, rel.y, rel.z, rad, altTint ? royalR : cyanR, altTint ? royalG : cyanG, altTint ? royalB : cyanB, inten);

         // 诞生织梭前锋额外投射一道高亮游走光斑
         float rev = p.revealFront(now);
         if (rev < 1.05F && count < StarSeaVeilManager.MAX_RELIGHT_LIGHTS) {
            Vector3f sRel = frame.rel(p.shuttleWorldPos(now));
            putRelightSlot(mgr, count++, sRel.x, sRel.y, sRel.z, 8.8F, 0.55F + 0.35F * cyanR, 0.92F, 1.00F, 1.15F * fade);
         }
      }

      for (int i = 0; i < mgr.starKnots.size() && count < StarSeaVeilManager.MAX_RELIGHT_LIGHTS; i++) {
         StarSeaVeilData.StarKnot knot = mgr.starKnots.get(i);
         float str = knot.strength(now);
         if (str <= 0.05F || knot.pos.distanceTo(frame.camera) > 72.0) {
            continue;
         }
         Vector3f rel = frame.rel(knot.pos);
         putRelightSlot(mgr, count++, rel.x, rel.y, rel.z, 7.2F, 0.96F, 0.84F, 0.52F, 1.00F * str);
      }

      for (int i = 0; i < mgr.impactRings.size() && count < StarSeaVeilManager.MAX_RELIGHT_LIGHTS; i++) {
         StarSeaVeilData.ImpactRing ring = mgr.impactRings.get(i);
         float prog = ring.progress(now);
         if (prog < 0.0F || ring.pos.distanceTo(frame.camera) > 72.0) {
            continue;
         }
         Vector3f rel = frame.rel(ring.pos);
         float amp = (1.0F - prog) * (1.0F - prog);
         putRelightSlot(mgr, count++, rel.x, rel.y, rel.z, 6.5F, cyanR, cyanG, cyanB, 1.05F * amp);
      }

      mgr.lastRelightCount = count;
      return count;
   }

   private static void putRelightSlot(StarSeaVeilManager mgr, int idx, float x, float y, float z, float rad, float r, float g, float b, float inten) {
      int o = idx * 4;
      mgr.relightPosRad[o] = x;
      mgr.relightPosRad[o + 1] = y;
      mgr.relightPosRad[o + 2] = z;
      mgr.relightPosRad[o + 3] = rad;
      mgr.relightColInt[o] = r;
      mgr.relightColInt[o + 1] = g;
      mgr.relightColInt[o + 2] = b;
      mgr.relightColInt[o + 3] = inten;
   }


   static void burstSwordShatterParticles(StarSeaVeilManager mgr, Vec3 pos, StellarisParticles particles) {
      float phase = StellarisPhaseState.bladePhase();
      for (int k = 0; k < 8; k++) {
         float h1 = StarSeaVeilData.hashFloat(k * 37 + mgr.particleTickCursor * 13);
         float h2 = StarSeaVeilData.hashFloat(k * 53 + mgr.particleTickCursor * 19 + 3);
         float ang = h1 * 6.2831853F;
         float spd = 0.045F + h2 * 0.095F;
         int rgb = StarSeaVeilData.pickPhaseStarColor(phase, h2);
         particles.spawn(
            pos.x, pos.y, pos.z,
            (float)Math.cos(ang) * spd, (h1 - 0.35F) * 0.08F, (float)Math.sin(ang) * spd,
            pos.x, pos.y, pos.z,
            0.0F, 1.0F, 0.0F, 0.08F,
            0.036F + h2 * 0.025F, 0.10F, rgb, 3.0F,
            16 + (k & 7) * 2,
            StellarisParticles.Operator.ZERO_G_DRIFT,
            (k & 1) == 0 ? StellarisParticles.Shape.DIAMOND_CRYSTAL : StellarisParticles.Shape.STAR_CORE
         );
      }
   }

   static void burstCollapseCrystals(StarSeaVeilManager mgr, StarSeaVeilData.VeilPanel panel, StellarisParticles particles) {
      if (panel.railA.size() < 2 || panel.railB.size() < 2) {
         return;
      }
      float phase = StellarisPhaseState.bladePhase();
      for (int k = 0; k < 28; k++) {
         float u = StarSeaVeilData.hashFloat(k * 23 + panel.id * 7);
         float v = StarSeaVeilData.hashFloat(k * 41 + panel.id * 11 + 5);
         Vec3 pos = StarSeaVeilData.samplePolyline(panel.railA, u).lerp(StarSeaVeilData.samplePolyline(panel.railB, u), v);
         float ang = (u + v) * 6.2831853F;
         int rgb = StarSeaVeilData.pickPhaseStarColor(phase, u);
         particles.spawn(
            pos.x, pos.y, pos.z,
            (float)Math.cos(ang) * 0.09F, (v - 0.45F) * 0.11F, (float)Math.sin(ang) * 0.09F,
            pos.x, pos.y, pos.z,
            0.0F, 1.0F, 0.0F, 0.10F,
            0.042F + v * 0.028F, 0.14F, rgb, 3.4F,
            24 + (k % 12),
            StellarisParticles.Operator.ZERO_G_DRIFT,
            (k % 3 == 0) ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }


   static void burstStarKnotSparks(StarSeaVeilManager mgr, Vec3 pos, StellarisParticles particles) {
      float phase = StellarisPhaseState.bladePhase();
      for (int k = 0; k < 12; k++) {
         float h1 = StarSeaVeilData.hashFloat(k * 41 + mgr.particleTickCursor * 17 + 7);
         float h2 = StarSeaVeilData.hashFloat(k * 67 + mgr.particleTickCursor * 23 + 11);
         float ang = h1 * 6.2831853F;
         float spd = 0.07F + h2 * 0.14F;
         int rgb = (k < 4) ? 0xF5FEFF : ((k < 8) ? 0xFFD684 : StarSeaVeilData.pickPhaseStarColor(phase, h2));
         particles.spawn(
            pos.x, pos.y, pos.z,
            (float)Math.cos(ang) * spd, (h2 - 0.42F) * 0.12F, (float)Math.sin(ang) * spd,
            pos.x, pos.y, pos.z,
            0.0F, 1.0F, 0.0F, 0.08F,
            0.042F + h1 * 0.030F, 0.10F, rgb, 4.8F,
            14 + (k & 7) * 2,
            StellarisParticles.Operator.ZERO_G_DRIFT,
            (k % 3 == 0) ? StellarisParticles.Shape.STAR_CORE : StellarisParticles.Shape.DIAMOND_CRYSTAL
         );
      }
   }
}
