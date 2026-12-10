package QWQ.QingYi.annihilationblade.stellaris.fx.vacuum;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.render.client.geometry.FxGeometry;
import QWQ.QingYi.annihilationblade.render.client.pipeline.FxPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisGlGuard;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.pattern.SevenStarPattern;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat.Mode;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * SA「真空衰变·坍缩」基础线性几何（Body / HDR）、碎刃晶体与冲天巨柱空间扭曲通道（Step 9.2 自 {@link VacuumCollapseFx} 拆出）。
 */
@OnlyIn(Dist.CLIENT)
final class VacuumCollapseGeometryPass {
   private VacuumCollapseGeometryPass() {
   }

   static void renderBody(VacuumCollapseFx fx, FxGeometry geo, FxFrame frame) {
      if (fx.isCinematicFullySuppressed()) {
         return;
      }
      float st = fx.storyTick(frame.partialTick);
      float gAlpha = fx.globalAlpha(frame.partialTick);
      boolean allowClimax = fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2;
      if (!allowClimax || gAlpha <= 0.005F) {
         return;
      }

      // 1. A5b (116~129t) 42 枚 3D 黑曜冰晶碎刃螺旋吸入奇点（深空暗黑曜本体）
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_SILENCE_START) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / (SevenStarPattern.TICK_SILENCE_START - SevenStarPattern.TICK_PLUNGE_IMPACT), 0.0F, 1.0F);
         float alpha = VacuumCollapseEnvironment.smoothstep(0.0F, 0.14F, p) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.88F, 1.0F, p)) * gAlpha;
         if (alpha > 0.01F) {
            drawInwardCrystalShards(fx, geo, frame, st, p, alpha, true);
         }
      }

      // 2. A6 毁灭级实心冲天巨柱极夜暗核 + 爆心喷发基座暗壳 + 54 枚弹射烧蚀 3D 黑曜冰晶暗体
      if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= SevenStarPattern.TICK_AFTERMATH_HANDOFF) {
         float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
         float jetEnv = fx.climaxJetEnvelope(cAge, gAlpha);
         if (jetEnv > 0.01F) {
            float curH = fx.climaxJetCurrentHeight(cAge);
            float outerR = fx.climaxJetOuterRadius(cAge);
            float collapseP = fx.climaxJetCollapseProgress(cAge);
            float wavePos = Mth.clamp(cAge / 7.5F, 0.0F, 1.0F);
            fx.tmpA.set((float)(fx.groundCenter.x - frame.camera.x), (float)(fx.groundCenter.y - 0.6 - frame.camera.y), (float)(fx.groundCenter.z - frame.camera.z));
            fx.tmpB.set(fx.tmpA.x, fx.tmpA.y + curH + 0.6F, fx.tmpA.z);
            // 启用 stStylePlasmaBeam 的 Annihilation Pillar 模式（FxParams.x = -2.0F），94~96% 实心极夜暗核托底
            geo.begin(FxGeometry.Style.PLASMA_BEAM, 1.0F, 0.6F, -2.0F, -6.2F, collapseP, wavePos);
            geo.cylinder(fx.tmpA, fx.tmpB, outerR * 0.92F, outerR * 1.18F, 20, frame.time * 0.85F, 0.04F, 0.16F, 0.42F, jetEnv * 0.96F);
            geo.end();

            // 爆心底座倒喇叭形等离子喷发暗核（压住地面背景，让柱基沸腾火裙立体厚重）
            float baseH = Math.min(curH * 0.55F, fx.enclosedSpace ? Math.max(4.5F, fx.ceilingClearance * 0.38F) : 22.0F);
            fx.tmpB.set(fx.tmpA.x, fx.tmpA.y + baseH, fx.tmpA.z);
            geo.begin(FxGeometry.Style.SHOCK_CONE, 0.95F, 0.8F, Mth.clamp(cAge / 14.0F, 0.0F, 1.0F), 4.2F, 0.72F, 0.95F);
            geo.cylinder(fx.tmpA, fx.tmpB, outerR * 2.45F, outerR * 1.02F, 24, -frame.time * 0.9F, 0.03F, 0.10F, 0.28F, jetEnv * 0.82F);
            geo.end();
         }

         float shardProg = Mth.clamp(cAge / 30.0F, 0.0F, 1.0F);
         float shardAlpha = VacuumCollapseEnvironment.smoothstep(0.0F, 0.06F, shardProg) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.75F, 1.0F, shardProg)) * gAlpha;
         if (shardAlpha > 0.01F) {
            drawEjectedCrystalShards(fx, geo, frame, shardProg, shardAlpha, true);
         }
      }
   }

   /**
    * 全分辨率线性 HDR 3D 几何奇观层（Step 7.5 核心视觉盛宴）：
    * <ul>
    *   <li>A3~A5a：黑洞吸积盘外围 2 道极细中空天文轨道刻度环（彻底取代笨重发白浮雕盘）；</li>
    *   <li>A4：满域天雷落点锐利冰青激波环；</li>
    *   <li>A5a：黑洞再入大气蓝青燃烧激波锥（REENTRY）+ 天顶等离子轨尾（PLASMA_BEAM）+ 116t 接地马赫激波裙（SHOCK_CONE）；</li>
    *   <li>A5b：42 枚 3D 黑曜冰晶碎刃螺旋倒灌（CRYSTAL_SHARD）；</li>
    *   <li>A6（134~168t）七大极锐宇宙奇观：韦布 8 芒星核（GLOW）、100m 对数旋涡星系盘（DISK）、140m 双极伽马喷流（PLASMA_BEAM）、
    *       85m 三轴正交超细浑天星环（RIBBON torus）、54 枚弹射烧蚀冰晶（CRYSTAL_SHARD）、&lt;=8m 贴地冰雾低矮激波环（SHOCK_CONE + RING）。</li>
    * </ul>
    */
   static void renderGeometry(VacuumCollapseFx fx, FxGeometry geo, FxFrame frame) {
      if (fx.isCinematicFullySuppressed()) {
         return;
      }
      fx.advanceContinuousClocks(frame.partialTick);
      float st = fx.storyTick(frame.partialTick);
      float gAlpha = fx.globalAlpha(frame.partialTick);
      if (gAlpha <= 0.005F) {
         return;
      }
      boolean allowClimax = fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2;

      // ─── 1. A3~A5a：巨型黑洞吸积盘外围 2 道极细中空天文轨道刻度环（零发白盘面，纯正冰青 + <5% 克制星金刻度） ───
      float bhR = fx.currentBlackHoleRadius(st);
      float bhFade = fx.blackHoleFadeEnv(st, gAlpha);
      if (bhR > 0.8F && bhFade > 0.01F && st < SevenStarPattern.TICK_IMPLOSION_START + 2.0F) {
         float ringFade = bhFade * (1.0F - VacuumCollapseEnvironment.smoothstep(SevenStarPattern.TICK_IMPLOSION_START - 2.0F, SevenStarPattern.TICK_IMPLOSION_START + 2.0F, st));
         if (ringFade > 0.01F) {
            Vec3 bhC = fx.currentBlackHoleCenter(st);
            Vector3f bhRel = frame.rel(bhC);
            Vector3f bhAxis = fx.computeBlackHoleAxis(st);
            float outerR1 = bhR * 3.15F;
            float outerR2 = bhR * 3.65F;
            geo.occluder(bhRel, bhR * 0.72F);
            // 内刻度环：极细切伦科夫冰青 72 刻度天文游标环
            geo.begin(FxGeometry.Style.RIBBON, 1.95F * ringFade, 0.5F, 5.5F, 72.0F, 0.06F, 0.42F);
            geo.torus(bhRel, bhAxis, outerR1, Math.max(0.08F, bhR * 0.014F), 64, 5, fx.orbitalSpinRad * 0.35F, 0.14F, 0.88F, 1.00F, ringFade * 0.88F);
            geo.end();
            // 外刻度环：微微斜交 14° 的极细星金×冰白赤经辅助环
            Vector3f tiltedAxis = fx.tmpA.set(bhAxis.x * 0.65F + 0.22F, bhAxis.y, bhAxis.z * 0.65F - 0.18F).normalize();
            geo.begin(FxGeometry.Style.RIBBON, 1.55F * ringFade, 0.5F, 6.2F, 36.0F, -0.04F, 0.28F);
            geo.torus(bhRel, tiltedAxis, outerR2, Math.max(0.06F, bhR * 0.010F), 64, 5, -fx.orbitalSpinRad * 0.24F, 0.95F, 0.80F, 0.44F, ringFade * 0.56F);
            geo.end();
            geo.clearOccluder();
         }
      }

      // ─── 2. A4：满域斐波那契天雷落点锐利冰青激波环 ───
      if (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A5A7 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A1A2 && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH
         && st >= SevenStarPattern.TICK_VOLLEY_START && st <= SevenStarPattern.TICK_VOLLEY_END_EXCLUSIVE + 4.0F) {
         int ambBudget = fx.effectiveAmbientStrikeBudget(StellarisPipeline.INSTANCE.quality().effectiveSpec());
         boolean opened = false;
         for (int i = 0; i < ambBudget; i++) {
            VacuumCollapseEnvironment.AmbientStrike s = fx.ambientStrikes[i];
            float dt = st - s.fireStoryTick;
            if (dt < 0.0F || dt > 7.5F) {
               continue;
            }
            float p = Mth.clamp(dt / 7.5F, 0.0F, 1.0F);
            float a = VacuumCollapseEnvironment.smoothstep(0.0F, 0.12F, p) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.45F, 1.0F, p)) * gAlpha;
            if (a <= 0.02F) {
               continue;
            }
            if (!opened) {
               opened = true;
               geo.begin(FxGeometry.Style.RING, 2.4F, 0.25F, 0.86F, 0.045F, 0.0F, 0.0F);
            }
            float rad = Mth.lerp(1.0F - (1.0F - p) * (1.0F - p), 1.4F, 7.6F);
            Vector3f pRel = frame.rel(s.groundPos.add(0.0, 0.18, 0.0));
            geo.quad(pRel, fx.tmpA.set(rad, 0.0F, 0.0F), fx.tmpB.set(0.0F, 0.0F, rad), 0.16F, 0.90F, 1.00F, a * 0.78F);
         }
         if (opened) {
            geo.end();
         }
      }

      if (!allowClimax) {
         return;
      }

      // ─── 3. A5a (96~116t)：黑洞再入燃烧激波锥（REENTRY）+ 天顶等离子轨尾（PLASMA_BEAM）+ 收紧锁地环 ───
      if (st >= SevenStarPattern.TICK_PLUNGE_START && st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 6.0F) {
         float pPlunge = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_START) / (SevenStarPattern.TICK_PLUNGE_IMPACT - SevenStarPattern.TICK_PLUNGE_START), 0.0F, 1.0F);
         Vec3 bhC = fx.currentBlackHoleCenter(st);
         Vector3f bhRel = frame.rel(bhC);
         if (st < SevenStarPattern.TICK_PLUNGE_IMPACT + 0.5F) {
            float reentryA = VacuumCollapseEnvironment.smoothstep(0.04F, 0.22F, pPlunge) * gAlpha;
            float coneR = Math.max(4.5F, bhR * 1.48F);
            fx.tmpA.set(bhRel.x, bhRel.y - bhR * 0.85F, bhRel.z);
            fx.tmpB.set(bhRel.x, bhRel.y + bhR * 2.15F, bhRel.z);
            geo.begin(FxGeometry.Style.REENTRY, 2.25F * reentryA, 0.8F, 1.35F, 2.0F, 2.6F, pPlunge);
            geo.cylinder(fx.tmpA, fx.tmpB, coneR * 0.45F, coneR * 1.65F, 20, frame.time * 1.4F, 0.14F, 0.72F, 1.00F, reentryA * 0.88F);
            geo.end();

            // 垂直天顶→黑洞离子尾迹光柱
            Vector3f zenRel = frame.rel(fx.zenithSingularity);
            if (zenRel.y > bhRel.y + 2.0F) {
               geo.begin(FxGeometry.Style.PLASMA_BEAM, 1.85F * reentryA, 1.2F, 2.0F, -4.0F, 0.0F, pPlunge);
               geo.cylinder(bhRel, zenRel, Math.max(1.2F, bhR * 0.34F), Math.max(2.6F, bhR * 0.68F), 14, frame.time * 1.1F, 0.14F, 0.86F, 1.00F, reentryA * 0.68F);
               geo.end();
            }

            // 地面向心收紧锁地警示双环（外环切伦科夫冰青刻度 + 内环炽白压迫缩圈）
            float lockR = Mth.lerp(pPlunge * pPlunge, fx.zoneRadius * 0.62F, 4.2F);
            Vector3f gRel = frame.rel(fx.groundCenter.add(0.0, 0.22, 0.0));
            geo.begin(FxGeometry.Style.RING, 2.6F * reentryA, 0.3F, 0.90F, 0.022F, 36.0F, 0.55F);
            geo.quad(gRel, fx.tmpA.set(lockR, 0.0F, 0.0F), fx.tmpB.set(0.0F, 0.0F, lockR), 0.16F, 0.92F, 1.00F, reentryA * 0.88F);
            geo.end();

            float innerLockR = Mth.lerp(pPlunge, fx.zoneRadius * 0.32F, 2.2F);
            geo.begin(FxGeometry.Style.RING, 3.2F * reentryA, 0.3F, 0.92F, 0.028F, 0.0F, 0.0F);
            geo.quad(gRel, fx.tmpA.set(innerLockR, 0.0F, 0.0F), fx.tmpB.set(0.0F, 0.0F, innerLockR), 0.82F, 0.97F, 1.00F, reentryA * 0.85F);
            geo.end();
         }

         // 116t 接地瞬间：重型 3D 马赫冲击波裙（SHOCK_CONE）+ 贴地炽白冲击锋环
         if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st <= SevenStarPattern.TICK_PLUNGE_IMPACT + 8.0F) {
            float mP = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / 8.0F, 0.0F, 1.0F);
            float mEase = 1.0F - (float)Math.pow(1.0F - mP, 2.4);
            float mA = VacuumCollapseEnvironment.smoothstep(0.0F, 0.10F, mP) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.42F, 1.0F, mP)) * gAlpha;
            float skirtR = Mth.lerp(mEase, 4.2F, fx.zoneRadius * 0.68F);
            float skirtH = fx.enclosedSpace ? Math.min(8.5F, Math.max(3.2F, fx.ceilingClearance * 0.48F)) : 9.6F;
            Vector3f gBase = frame.rel(fx.groundCenter.add(0.0, 0.25, 0.0));
            Vector3f gTop = frame.rel(fx.groundCenter.add(0.0, skirtH, 0.0));
            geo.begin(FxGeometry.Style.SHOCK_CONE, 3.4F * mA, 0.8F, mP, 4.0F, 0.68F, 0.95F);
            geo.cylinder(gBase, gTop, skirtR, skirtR * 0.44F, 32, frame.time * 1.1F, 0.22F, 0.92F, 1.00F, mA * 0.95F);
            geo.end();

            geo.begin(FxGeometry.Style.RING, 3.8F * mA, 0.35F, 0.94F, 0.022F, 0.0F, 0.0F);
            geo.quad(gBase, fx.tmpA.set(skirtR * 1.12F, 0.0F, 0.0F), fx.tmpB.set(0.0F, 0.0F, skirtR * 1.12F), 0.86F, 0.98F, 1.00F, mA * 0.92F);
            geo.end();
         }
      }

      // ─── 4. A5b (116~129t)：42 枚 3D 黑曜冰晶碎刃螺旋倒灌（发光青白晶脉边缘） ───
      if (st >= SevenStarPattern.TICK_PLUNGE_IMPACT && st < SevenStarPattern.TICK_SILENCE_START) {
         float p = Mth.clamp((st - SevenStarPattern.TICK_PLUNGE_IMPACT) / (SevenStarPattern.TICK_SILENCE_START - SevenStarPattern.TICK_PLUNGE_IMPACT), 0.0F, 1.0F);
         float alpha = VacuumCollapseEnvironment.smoothstep(0.0F, 0.14F, p) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.88F, 1.0F, p)) * gAlpha;
         if (alpha > 0.01F) {
            drawInwardCrystalShards(fx, geo, frame, st, p, alpha, false);
         }
      }

      // ─── 5. A6：DE 抹除式大爆炸 × 毁灭级五层冲天伽马巨柱 × 星系深渊降临 ───
      if (st >= SevenStarPattern.TICK_FINAL_RECKONING && st <= SevenStarPattern.TICK_AFTERMATH_HANDOFF + 4.0F) {
         float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
         Vector3f coreRel = frame.rel(fx.groundCenter.add(0.0, 3.6, 0.0));

         // 奇观 (1)：超锐韦布望远镜 8 芒针尖衍射爆心星核（伴随初爆耀斑炸裂天地）
         float coreA = VacuumCollapseEnvironment.smoothstep(0.0F, 0.6F, cAge) * (1.0F - VacuumCollapseEnvironment.smoothstep(8.0F, 24.0F, cAge)) * gAlpha;
         if (coreA > 0.008F) {
            float coreSize = Mth.lerp(VacuumCollapseEnvironment.smoothstep(0.0F, 12.0F, cAge), 28.0F, 48.0F) * fx.visualScale;
            geo.begin(FxGeometry.Style.GLOW, 4.8F * coreA, 0.6F, 3.8F, 2.2F, 1.15F, 2.40F);
            geo.billboard(coreRel, coreSize, cAge * 0.014F, 0.82F, 0.98F, 1.00F, coreA);
            geo.end();
         }

         // 奇观 (2)：90~100m 级赤道对数旋涡星系盘（随白炽抹除闪光退潮缓缓显露，168t 与 Aftermath L1 无缝衔接！）
         float galUnfurl = 1.0F - (float)Math.pow(1.0F - VacuumCollapseEnvironment.smoothstep(1.5F, 14.0F, cAge), 2.4);
         float galFade = VacuumCollapseEnvironment.smoothstep(1.8F, 5.5F, cAge) * (fx.aftermathHandedOff ? (1.0F - VacuumCollapseEnvironment.smoothstep(34.0F, 38.0F, cAge)) : (1.0F - VacuumCollapseEnvironment.smoothstep(24.0F, 36.0F, cAge))) * gAlpha;
         if (galFade > 0.008F) {
            float galR = Math.max(46.0F, fx.zoneRadius * 1.52F) * (0.24F + 0.76F * galUnfurl);
            float discY = fx.enclosedSpace ? Math.min(4.2F, fx.ceilingClearance * 0.35F) : 4.2F;
            Vector3f discRel = frame.rel(fx.groundCenter.add(0.0, discY, 0.0));
            fx.tmpA.set(galR, galR * 0.09F, 0.0F);
            fx.tmpB.set(0.0F, -galR * 0.07F, galR);
            float galAlpha = Mth.lerp(VacuumCollapseEnvironment.smoothstep(18.0F, 34.0F, cAge), 0.92F, 0.48F) * galFade;
            geo.begin(FxGeometry.Style.DISK, 2.30F * galFade, 1.4F, 0.08F, 0.48F, fx.seed01, -1.25F);
            geo.quad(discRel, fx.tmpA, fx.tmpB, 0.14F, 0.66F, 1.00F, galAlpha);
            geo.end();
         }

         // 奇观 (3)：Step 7.6 毁灭级五层冲天伽马巨柱（2.6t 瞬刺 195m 苍穹 · 19m 级粗度 · 底座沸腾喷发裙 · 5 道高速升空马赫环 · 贯天穿穹顶爆环）
         float jetEnv = fx.climaxJetEnvelope(cAge, gAlpha);
         if (jetEnv > 0.008F) {
            float curH = fx.climaxJetCurrentHeight(cAge);
            float outerJetR = fx.climaxJetOuterRadius(cAge);
            float innerJetR = outerJetR * 0.56F;
            float sheathJetR = outerJetR * 1.46F;
            float collapseP = fx.climaxJetCollapseProgress(cAge);
            float wavePos = Mth.clamp(cAge / 7.5F, 0.0F, 1.0F);
            float ignBoost = 1.0F + 0.65F * (1.0F - VacuumCollapseEnvironment.smoothstep(0.0F, 5.5F, cAge));
            float pinchBoost = 1.0F + 0.95F * VacuumCollapseEnvironment.smoothstep(20.0F, 31.5F, cAge);

            fx.tmpA.set((float)(fx.groundCenter.x - frame.camera.x), (float)(fx.groundCenter.y - 0.5 - frame.camera.y), (float)(fx.groundCenter.z - frame.camera.z));
            fx.tmpB.set(fx.tmpA.x, fx.tmpA.y + curH + 0.5F, fx.tmpA.z);

            // 3a. 外层高速螺旋电离等离子巨鞘（扩口至天穹，赋予巨柱翻涌的电离边界）
            geo.begin(FxGeometry.Style.PLASMA_BEAM, 2.85F * jetEnv * ignBoost, 1.2F, -1.0F, -4.8F, collapseP, wavePos);
            geo.cylinder(fx.tmpA, fx.tmpB, sheathJetR * 0.88F, sheathJetR * 1.38F, 20, frame.time * 1.35F, 0.14F, 0.82F, 1.00F, jetEnv * 0.84F);
            geo.end();

            // 3b. 主柱实心白热核（Annihilation Pillar 模式：高能切伦科夫冰青包裹 14~20 HDR 绝对星白轴芯）
            geo.begin(FxGeometry.Style.PLASMA_BEAM, 4.65F * jetEnv * ignBoost * pinchBoost, 0.7F, -2.0F, -7.6F, collapseP, wavePos);
            geo.cylinder(fx.tmpA, fx.tmpB, outerJetR * 0.95F, outerJetR * 1.12F, 20, -frame.time * 1.9F, 0.42F, 0.95F, 1.00F, jetEnv);
            geo.end();

            // 3c. 最核心极炽星白奇点脊柱（保证无论远近 320m+ 都能看到刺破苍穹的绝对白热脊线！）
            geo.begin(FxGeometry.Style.PLASMA_BEAM, 6.20F * jetEnv * pinchBoost, 0.4F, -2.0F, -10.5F, collapseP, wavePos);
            geo.cylinder(fx.tmpA, fx.tmpB, innerJetR * 0.85F, innerJetR * 0.96F, 14, frame.time * 2.8F, 0.94F, 0.99F, 1.00F, jetEnv);
            geo.end();

            // 3d. 爆心底座倒喇叭形沸腾等离子喷发裙（焊接巨柱与大地陨坑，消除“光柱直插地面”的生硬感！）
            float baseH = Math.min(curH * 0.55F, fx.enclosedSpace ? Math.max(4.5F, fx.ceilingClearance * 0.40F) : 23.0F);
            float baseFade = jetEnv * (1.0F - VacuumCollapseEnvironment.smoothstep(22.0F, 33.2F, cAge));
            if (baseFade > 0.01F) {
               fx.tmpC.set(fx.tmpA.x, fx.tmpA.y + baseH, fx.tmpA.z);
               geo.begin(FxGeometry.Style.SHOCK_CONE, 3.95F * baseFade * ignBoost, 0.9F, Mth.clamp(cAge / 12.0F, 0.0F, 1.0F), 5.2F, 0.78F, 1.15F);
               geo.cylinder(fx.tmpA, fx.tmpC, outerJetR * 2.75F, outerJetR * 1.06F, 28, frame.time * 1.4F, 0.24F, 0.92F, 1.00F, baseFade * 0.95F);
               geo.end();

               // 爆心底座二次炽白熔融喷口环
               fx.tmpD.set(fx.tmpA.x, fx.tmpA.y + 0.35F, fx.tmpA.z);
               float meltR = outerJetR * (2.95F + 0.45F * Mth.sin(frame.time * 14.0F));
               geo.begin(FxGeometry.Style.RING, 4.4F * baseFade * ignBoost, 0.4F, 0.78F, 0.085F, 0.0F, 0.0F);
               geo.quad(fx.tmpD, fx.tmpE.set(meltR, 0.0F, 0.0F), fx.tmpF.set(0.0F, 0.0F, meltR), 0.80F, 0.97F, 1.00F, baseFade * 0.94F);
               geo.end();
            }

            // 3e. 5 道沿柱身超音速呼啸升空的马赫爆震星环（从爆心不断炸出直冲云霄，赋予光束惊人的上冲速度与力量感！）
            if (cAge <= 26.0F) {
               for (int k = 0; k < 5; k++) {
                  float launchT = k * 3.4F;
                  float localAge = cAge - launchT;
                  if (localAge < 0.0F || localAge > 11.5F) {
                     continue;
                  }
                  float mp = Mth.clamp(localAge / 11.5F, 0.0F, 1.0F);
                  float mEase = 1.0F - (float)Math.pow(1.0F - mp, 1.85);
                  float mA = VacuumCollapseEnvironment.smoothstep(0.0F, 0.10F, mp) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.55F, 1.0F, mp)) * jetEnv;
                  if (mA <= 0.015F) {
                     continue;
                  }
                  float ringY = Math.min(curH * 0.94F, 2.2F + mEase * Math.min(curH * 0.92F, 138.0F));
                  float ringR = outerJetR * (1.25F + mEase * 2.15F);
                  float tubeR = Math.max(0.28F, outerJetR * 0.14F * (1.0F - mp * 0.45F));
                  fx.tmpC.set(fx.tmpA.x, fx.tmpA.y + ringY, fx.tmpA.z);
                  fx.tmpD.set(0.0F, 1.0F, 0.0F);

                  geo.begin(FxGeometry.Style.RIBBON, 4.2F * mA, 0.4F, 3.2F, 0.0F, 0.0F, 0.68F);
                  geo.torus(fx.tmpC, fx.tmpD, ringR, tubeR, 36, 5, frame.time * (k % 2 == 0 ? 1.8F : -1.8F),
                     (k % 2 == 0) ? 0.82F : 0.18F, 0.96F, 1.00F, mA * 0.96F);
                  geo.end();

                  geo.begin(FxGeometry.Style.RING, 3.6F * mA, 0.35F, 0.88F, 0.036F, 0.0F, 0.0F);
                  geo.quad(fx.tmpC, fx.tmpE.set(ringR * 1.48F, 0.0F, 0.0F), fx.tmpF.set(0.0F, 0.0F, ringR * 1.48F),
                     0.34F, 0.94F, 1.00F, mA * 0.86F);
                  geo.end();
               }
            }

            // 3f. 贯天穿穹顶爆环（Sky-Pierce Impact Halo：光柱直刺天穹/云洞瞬间在高空炸开直径百米的苍穹冲击环！）
            if (cAge >= 1.4F && cAge <= 26.0F) {
               float skyAge = cAge - 1.4F;
               float sp = Mth.clamp(skyAge / 24.6F, 0.0F, 1.0F);
               float sEase = 1.0F - (float)Math.pow(1.0F - sp, 2.6);
               float sA = VacuumCollapseEnvironment.smoothstep(0.0F, 0.06F, sp) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.45F, 1.0F, sp)) * gAlpha;
               if (sA > 0.01F) {
                  float pierceH = fx.enclosedSpace
                     ? Math.max(4.0F, fx.ceilingClearance - 1.1F)
                     : Math.min(curH * 0.92F, Math.max(66.0F, (float)(fx.zenithSingularity.y - fx.groundCenter.y) + 22.0F));
                  float haloR1 = Mth.lerp(sEase, outerJetR * 1.5F, fx.enclosedSpace ? Math.min(28.0F, fx.zoneRadius * 0.65F) : Math.max(48.0F, fx.zoneRadius * 0.98F));
                  float haloR2 = haloR1 * 0.68F;
                  fx.tmpC.set(fx.tmpA.x, fx.tmpA.y + pierceH, fx.tmpA.z);

                  geo.begin(FxGeometry.Style.RING, 4.4F * sA, 0.8F, 0.91F, 0.030F, 0.0F, 0.0F);
                  geo.quad(fx.tmpC, fx.tmpE.set(haloR1, 0.0F, 0.0F), fx.tmpF.set(0.0F, 0.0F, haloR1), 0.24F, 0.92F, 1.00F, sA * 0.92F);
                  geo.end();

                  geo.begin(FxGeometry.Style.RING, 3.8F * sA, 0.8F, 0.86F, 0.042F, 48.0F, 0.45F);
                  geo.quad(fx.tmpC, fx.tmpE.set(haloR2, 0.0F, 0.0F), fx.tmpF.set(0.0F, 0.0F, haloR2), 0.88F, 0.98F, 1.00F, sA * 0.86F);
                  geo.end();

                  if (!fx.enclosedSpace) {
                     fx.tmpD.set(fx.tmpC.x, fx.tmpC.y - 14.0F, fx.tmpC.z);
                     geo.begin(FxGeometry.Style.SHOCK_CONE, 2.8F * sA, 1.4F, sp, 3.2F, 0.65F, 0.80F);
                     geo.cylinder(fx.tmpC, fx.tmpD, haloR1 * 0.86F, outerJetR * 1.55F, 32, -frame.time * 0.7F, 0.16F, 0.86F, 1.00F, sA * 0.76F);
                     geo.end();
                  }
               }
            }
         }

         // 奇观 (4)：80~90m 三轴正交超细浑天星环（Style.RIBBON torus，0.22m 纤细钢丝光环，恢弘却零遮挡）
         float armEnv = VacuumCollapseEnvironment.smoothstep(0.0F, 2.4F, cAge) * (1.0F - VacuumCollapseEnvironment.smoothstep(18.0F, 34.0F, cAge)) * gAlpha;
         if (armEnv > 0.01F && (!fx.enclosedSpace || fx.ceilingClearance >= 18.0F)) {
            float armExpand = 1.0F - (float)Math.pow(1.0F - VacuumCollapseEnvironment.smoothstep(0.0F, 12.0F, cAge), 2.5);
            float maxArmR = fx.enclosedSpace
               ? Math.min(28.0F, fx.ceilingClearance * 0.48F)
               : Mth.clamp(fx.zoneRadius * 0.68F, 34.0F, 45.0F);
            float r1 = maxArmR * (0.20F + 0.80F * armExpand);
            float r2 = r1 * 0.86F;
            float r3 = r1 * 0.72F;
            float tubeR = Math.max(0.14F, r1 * 0.0062F);
            Vector3f armCenter = frame.rel(fx.groundCenter.add(0.0, fx.enclosedSpace ? (fx.ceilingClearance * 0.45) : Math.min(26.0, maxArmR * 0.56), 0.0));
            float spin = frame.time * 0.52F;

            // 环 1：切伦科夫冰青主经圈
            geo.begin(FxGeometry.Style.RIBBON, 2.35F * armEnv, 0.5F, 5.2F, 72.0F, 0.14F, 0.45F);
            geo.torus(armCenter, fx.tmpA.set(0.32F, 0.91F, 0.25F).normalize(), r1, tubeR, 72, 5, spin, 0.14F, 0.92F, 1.00F, armEnv * 0.92F);
            geo.end();
            // 环 2：正交皇家深蓝副经圈
            geo.begin(FxGeometry.Style.RIBBON, 2.15F * armEnv, 0.5F, 5.6F, 48.0F, -0.18F, 0.38F);
            geo.torus(armCenter, fx.tmpA.set(-0.88F, 0.34F, 0.33F).normalize(), r2, tubeR * 0.88F, 72, 5, -spin * 1.25F, 0.18F, 0.52F, 1.00F, armEnv * 0.86F);
            geo.end();
            // 环 3：克制天文星金细游标环
            geo.begin(FxGeometry.Style.RIBBON, 1.85F * armEnv, 0.5F, 6.4F, 36.0F, 0.22F, 0.30F);
            geo.torus(armCenter, fx.tmpA.set(0.24F, -0.28F, 0.93F).normalize(), r3, tubeR * 0.72F, 64, 5, spin * 1.55F, 0.96F, 0.80F, 0.44F, armEnv * 0.62F);
            geo.end();
         }

         // 奇观 (5)：54 枚弹射烧蚀 3D 黑曜冰晶碎刃（发光青白晶脉与尾烧蚀）
         float shardProg = Mth.clamp(cAge / 30.0F, 0.0F, 1.0F);
         float shardAlpha = VacuumCollapseEnvironment.smoothstep(0.0F, 0.06F, shardProg) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.75F, 1.0F, shardProg)) * gAlpha;
         if (shardAlpha > 0.01F) {
            drawEjectedCrystalShards(fx, geo, frame, shardProg, shardAlpha, false);
         }

         // 奇观 (6)：双波次高速贴地高压冲击锋环（配合 DE 多层 3D 扁球波穹横扫整片 1.48× 战场！）
         if (cAge <= 26.0F) {
            for (int waveIdx = 0; waveIdx < 2; waveIdx++) {
               float wStart = waveIdx * 3.2F;
               float wAge = cAge - wStart;
               if (wAge < 0.0F || wAge > 22.0F) {
                  continue;
               }
               float wP = Mth.clamp(wAge / 22.0F, 0.0F, 1.0F);
               float wEase = 1.0F - (float)Math.pow(1.0F - wP, 2.5);
               float wAlpha = VacuumCollapseEnvironment.smoothstep(0.0F, 0.06F, wP) * (1.0F - VacuumCollapseEnvironment.smoothstep(0.52F, 1.0F, wP)) * gAlpha;
               if (wAlpha <= 0.01F) {
                  continue;
               }
               float wR = Mth.lerp(wEase, 5.0F, fx.zoneRadius * (waveIdx == 0 ? 1.46F : 1.18F));
               float wallH = fx.enclosedSpace
                  ? Math.min(8.5F, Math.max(2.8F, fx.ceilingClearance * 0.45F))
                  : (4.8F + 7.2F * wEase);
               Vector3f gBot = frame.rel(fx.groundCenter.add(0.0, 0.22, 0.0));
               Vector3f gTop = frame.rel(fx.groundCenter.add(0.0, wallH, 0.0));
               geo.begin(FxGeometry.Style.SHOCK_CONE, (waveIdx == 0 ? 3.2F : 2.5F) * wAlpha, 1.1F, wP, 3.6F, 0.65F, 0.82F);
               geo.cylinder(gBot, gTop, wR, Math.max(2.5F, wR * 0.80F), 44, frame.time * (waveIdx == 0 ? 0.55F : -0.45F),
                  (waveIdx == 0) ? 0.30F : 0.14F, 0.92F, 1.00F, wAlpha * 0.82F);
               geo.end();

               geo.begin(FxGeometry.Style.RING, (waveIdx == 0 ? 4.2F : 3.4F) * wAlpha, 0.35F, 0.94F, 0.020F, 0.0F, 0.0F);
               geo.quad(gBot, fx.tmpA.set(wR, 0.0F, 0.0F), fx.tmpB.set(0.0F, 0.0F, wR), 0.86F, 0.98F, 1.00F, wAlpha * 0.96F);
               geo.end();
            }
         }
      }
   }

   /** A5b 42 枚 3D 黑曜冰晶碎刃螺旋向心倒灌。 */
   private static void drawInwardCrystalShards(VacuumCollapseFx fx, FxGeometry geo, FxFrame frame, float st, float prog, float alpha, boolean bodyPass) {
      Vec3 bhC = fx.currentBlackHoleCenter(st);
      float overload = VacuumCollapseEnvironment.smoothstep(0.45F, 1.0F, prog);
      geo.begin(FxGeometry.Style.CRYSTAL_SHARD, bodyPass ? 0.95F : 2.65F, 0.4F, 2.2F, 2.6F, overload, 0.0F);
      for (int i = 0; i < VacuumCollapseFx.INWARD_SHARD_COUNT; i++) {
         float s0 = VacuumCollapseEnvironment.hash01(fx.seed + 8100L, i * 11);
         float s1 = VacuumCollapseEnvironment.hash01(fx.seed + 8300L, i * 17);
         float s2 = VacuumCollapseEnvironment.hash01(fx.seed + 8500L, i * 23);
         float localP = Mth.clamp((prog * 1.28F) - s0 * 0.28F, 0.0F, 1.0F);
         if (localP <= 0.01F || localP >= 0.99F) {
            continue;
         }
         float ease = localP * localP;
         double startR = Math.min(fx.zoneRadius * 0.78, 18.0 + s1 * 34.0);
         double r = Mth.lerp(ease, startR, 1.2);
         double ang = s0 * Math.PI * 2.0 + localP * (4.2 + s2 * 2.6);
         double hOff = Mth.lerp(ease, (s2 - 0.15) * (fx.enclosedSpace ? Math.min(12.0, fx.ceilingClearance * 0.45) : 24.0), 0.0);

         double wx = bhC.x + Math.cos(ang) * r;
         double wy = Math.max(fx.groundCenter.y + 0.8, bhC.y + hOff);
         double wz = bhC.z + Math.sin(ang) * r;
         fx.tmpA.set((float)(wx - frame.camera.x), (float)(wy - frame.camera.y), (float)(wz - frame.camera.z));
         // 刃尖沿螺旋切线+向心方向直指奇点
         fx.tmpB.set((float)(bhC.x - wx - Math.sin(ang) * r * 0.45), (float)(bhC.y - wy), (float)(bhC.z - wz + Math.cos(ang) * r * 0.45)).normalize();
         VacuumCollapseEnvironment.buildOrthoBasis(fx.tmpB, fx.tmpC, fx.tmpD);
         float scale = (0.75F + 0.95F * s1) * (1.0F - ease * 0.65F);
         float cr = bodyPass ? 0.05F : ((i % 4 == 0) ? 0.88F : 0.14F);
         float cg = bodyPass ? 0.16F : ((i % 4 == 0) ? 0.96F : 0.86F);
         float cb = bodyPass ? 0.42F : 1.00F;
         geo.bladeShard(fx.tmpA, fx.tmpB, fx.tmpC, fx.tmpD, 2.2F * scale, 1.1F * scale, 0.34F * scale, 0.18F * scale, cr, cg, cb, alpha);
      }
      geo.end();
   }

   /** A6 54 枚 3D 黑曜冰晶碎刃高速弹射并在飞行中烧蚀瓦解。 */
   private static void drawEjectedCrystalShards(VacuumCollapseFx fx, FxGeometry geo, FxFrame frame, float prog, float alpha, boolean bodyPass) {
      Vec3 core = fx.groundCenter.add(0.0, 3.0, 0.0);
      float dissolve = VacuumCollapseEnvironment.smoothstep(0.45F, 1.0F, prog);
      geo.begin(FxGeometry.Style.CRYSTAL_SHARD, bodyPass ? 0.95F : 2.95F, 0.4F, 2.0F, 3.4F, 1.0F - prog * 0.65F, dissolve);
      for (int i = 0; i < VacuumCollapseFx.EJECT_SHARD_COUNT; i++) {
         float s0 = VacuumCollapseEnvironment.hash01(fx.seed + 9100L, i * 13);
         float s1 = VacuumCollapseEnvironment.hash01(fx.seed + 9300L, i * 19);
         float s2 = VacuumCollapseEnvironment.hash01(fx.seed + 9500L, i * 29);
         double az = s0 * Math.PI * 2.0;
         double el = 0.12 + s1 * 0.92;
         double dirX = Math.cos(el) * Math.cos(az);
         double dirY = Math.sin(el);
         double dirZ = Math.cos(el) * Math.sin(az);
         double speed = (22.0 + s2 * 44.0) * Math.min(1.35, fx.zoneRadius / 48.0);
         double t = prog * 1.45;
         double dragDist = speed * (1.0 - Math.exp(-t * 1.65)) / 1.65;
         double wx = core.x + dirX * dragDist;
         double wy = Math.max(fx.groundCenter.y + 0.5, core.y + dirY * dragDist - 5.2 * t * t);
         double wz = core.z + dirZ * dragDist;
         if (fx.enclosedSpace) {
            wy = Math.min(wy, fx.groundCenter.y + fx.ceilingClearance - 0.8);
         }
         fx.tmpA.set((float)(wx - frame.camera.x), (float)(wy - frame.camera.y), (float)(wz - frame.camera.z));
         fx.tmpB.set((float)dirX, (float)(dirY - 0.35 * t), (float)dirZ).normalize();
         VacuumCollapseEnvironment.buildOrthoBasis(fx.tmpB, fx.tmpC, fx.tmpD);
         // 弹射自旋滚转
         float roll = prog * (6.0F + s0 * 8.0F) + i;
         float crRoll = Mth.cos(roll);
         float srRoll = Mth.sin(roll);
         fx.tmpE.set(fx.tmpC).mul(crRoll).fma(srRoll, fx.tmpD);
         fx.tmpF.set(fx.tmpD).mul(crRoll).fma(-srRoll, fx.tmpC);
         float scale = (0.85F + 1.15F * s2) * (1.0F - dissolve * 0.45F);
         float cr = bodyPass ? 0.05F : ((i % 5 == 0) ? 0.94F : ((i % 14 == 0) ? 0.96F : 0.14F));
         float cg = bodyPass ? 0.15F : ((i % 5 == 0) ? 0.98F : ((i % 14 == 0) ? 0.82F : 0.88F));
         float cb = bodyPass ? 0.42F : ((i % 14 == 0) ? 0.46F : 1.00F);
         geo.bladeShard(fx.tmpA, fx.tmpB, fx.tmpE, fx.tmpF, 2.5F * scale, 1.2F * scale, 0.38F * scale, 0.20F * scale, cr, cg, cb, alpha);
      }
      geo.end();
   }


   static boolean renderWarpMask(VacuumCollapseFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (fx.isCinematicFullySuppressed() || fx.showcaseMode == VacuumCollapseFx.ShowcaseMode.FAST_A1A2) {
         return false;
      }
      boolean drew = false;
      if (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A5A7
         && fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_AFTERMATH
         && StellarisShaders.starSpearWarpReady()) {
         fx.syncSpearsAndBuild(frame);
         if (fx.spearBuilder.renderWarp(frame, ctx, 0.92F)) {
            drew = true;
         }
      }
      // Step 7.6：A6 134~167.8t 毁灭级冲天巨柱切向热浪空气畸变与棱镜色散鞘
      if (fx.showcaseMode != VacuumCollapseFx.ShowcaseMode.FAST_A3A4 && StellarisShaders.gammaBeamWarpReady()) {
         if (renderClimaxBeamWarp(fx, frame, ctx)) {
            drew = true;
         }
      }
      return drew;
   }

   /** 构建并绘制 A6 毁灭冲天巨柱外围热浪空气扭曲鞘（零新着色器，直接复用 st_gamma_beam_warp）。 */
   private static boolean renderClimaxBeamWarp(VacuumCollapseFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      float st = fx.storyTick(frame.partialTick);
      float gAlpha = fx.globalAlpha(frame.partialTick);
      if (st < SevenStarPattern.TICK_FINAL_RECKONING || st > SevenStarPattern.TICK_AFTERMATH_HANDOFF || gAlpha <= 0.01F) {
         return false;
      }
      float cAge = st - SevenStarPattern.TICK_FINAL_RECKONING;
      float jetEnv = fx.climaxJetEnvelope(cAge, gAlpha);
      if (jetEnv <= 0.01F) {
         return false;
      }
      ShaderInstance shader = StellarisShaders.gammaBeamWarp;
      if (shader == null) {
         return false;
      }

      int seq = StellarisManager.renderFrameSeq();
      if (fx.climaxWarpBuiltSeq != seq) {
         fx.climaxWarpBuiltSeq = seq;
         fx.climaxWarpVertexCount = 0;
         float curH = fx.climaxJetCurrentHeight(cAge);
         float outerR = fx.climaxJetOuterRadius(cAge);
         float warpR = outerR * 1.85F;
         fx.climaxWarpOuterRadius = warpR;
         if (curH > 1.0F && warpR > 0.25F) {
            int segs = 20;
            float baseX = (float)(fx.groundCenter.x - frame.camera.x);
            float baseY = (float)(fx.groundCenter.y - 0.5 - frame.camera.y);
            float baseZ = (float)(fx.groundCenter.z - frame.camera.z);
            float topY = baseY + curH + 0.5F;
            float topR = warpR * 1.32F;
            float pinch = fx.climaxJetCollapseProgress(cAge);

            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(Mode.TRIANGLES, DefaultVertexFormat.NEW_ENTITY);
            for (int i = 0; i < segs; i++) {
               float u0 = i / (float)segs;
               float u1 = (i + 1) / (float)segs;
               float a0 = u0 * Mth.TWO_PI;
               float a1 = u1 * Mth.TWO_PI;
               float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
               float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

               // 严格外法线逆时针 CCW 绕序（(top0-base0) × (base1-base0) 指向柱外），确保外部 GL_BACK 剔除正常显示
               putWarpVert(b, baseX + c0 * warpR, baseY, baseZ + s0 * warpR, c0, 0.0F, s0, u0, 0.0F, jetEnv, pinch, fx.seed01, 1.0F);
               putWarpVert(b, baseX + c0 * topR, topY, baseZ + s0 * topR, c0, 0.0F, s0, u0, 1.0F, jetEnv, pinch, fx.seed01, 0.85F);
               putWarpVert(b, baseX + c1 * topR, topY, baseZ + s1 * topR, c1, 0.0F, s1, u1, 1.0F, jetEnv, pinch, fx.seed01, 0.85F);

               putWarpVert(b, baseX + c0 * warpR, baseY, baseZ + s0 * warpR, c0, 0.0F, s0, u0, 0.0F, jetEnv, pinch, fx.seed01, 1.0F);
               putWarpVert(b, baseX + c1 * topR, topY, baseZ + s1 * topR, c1, 0.0F, s1, u1, 1.0F, jetEnv, pinch, fx.seed01, 0.85F);
               putWarpVert(b, baseX + c1 * warpR, baseY, baseZ + s1 * warpR, c1, 0.0F, s1, u1, 0.0F, jetEnv, pinch, fx.seed01, 1.0F);
            }
            BufferBuilder.RenderedBuffer rendered = b.endOrDiscardIfEmpty();
            if (rendered != null) {
               if (fx.climaxWarpVbo == null) {
                  fx.climaxWarpVbo = new VertexBuffer(VertexBuffer.Usage.DYNAMIC);
               }
               fx.climaxWarpVbo.bind();
               fx.climaxWarpVbo.upload(rendered);
               VertexBuffer.unbind();
               fx.climaxWarpVertexCount = segs * 6;
            }
         }
      }

      if (fx.climaxWarpVbo == null || fx.climaxWarpVertexCount <= 0) {
         return false;
      }
      double horizDist = Math.hypot(frame.camera.x - fx.groundCenter.x, frame.camera.z - fx.groundCenter.z);
      boolean insideWarp = horizDist <= fx.climaxWarpOuterRadius + 0.5;

      RenderSystem.disableDepthTest();
      RenderSystem.depthMask(false);
      RenderSystem.enableCull();
      GL11.glCullFace(insideWarp ? GL11.GL_FRONT : GL11.GL_BACK);
      RenderSystem.enableBlend();
      RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
      FxPipeline.syncBlendCache();

      RenderSystem.setShaderTexture(0, ctx.depthTex());
      RenderSystem.setShaderTexture(1, ctx.reliefMetaTex());
      shader.setSampler("Sampler0", ctx.depthTex());
      shader.setSampler("Sampler1", ctx.reliefMetaTex());
      if (shader.MODEL_VIEW_MATRIX != null) {
         shader.MODEL_VIEW_MATRIX.set(frame.view);
      }
      if (shader.PROJECTION_MATRIX != null) {
         shader.PROJECTION_MATRIX.set(frame.projection);
      }
      shader.safeGetUniform("InvProj").set(frame.inverseProjection);
      shader.safeGetUniform("StTime").set(frame.time);
      shader.safeGetUniform("OutSize").set((float)ctx.width(), (float)ctx.height());
      shader.safeGetUniform("CameraFrac").set(
         VacuumCollapseEnvironment.positiveMod64(frame.camera.x), VacuumCollapseEnvironment.positiveMod64(frame.camera.y), VacuumCollapseEnvironment.positiveMod64(frame.camera.z), (float)(ctx.frameCounter() & 4095)
      );
      shader.safeGetUniform("ReliefParams").set(ctx.reliefUvMaxX(), ctx.reliefUvMaxY(), ctx.hasRelief() ? 1.0F : 0.0F, 0.0F);
      float burstHeat = 1.25F + 0.55F * (1.0F - VacuumCollapseEnvironment.smoothstep(0.0F, 10.0F, cAge));
      shader.safeGetUniform("WarpParams").set(1.0F, burstHeat, 0.0F, 0.0F);

      fx.climaxWarpVbo.bind();
      shader.apply();
      try {
         StellarisPipeline.bindNoise3D(shader.getId(), ctx.noise3dTex());
         fx.climaxWarpVbo.draw();
      } finally {
         StellarisGlGuard.syncActiveTexture(GL13.GL_TEXTURE0);
         shader.clear();
         VertexBuffer.unbind();
         GL11.glCullFace(GL11.GL_BACK);
         RenderSystem.disableCull();
      }
      return true;
   }

   private static void putWarpVert(
      BufferBuilder b, float x, float y, float z, float nx, float ny, float nz,
      float u, float along, float env, float pinch, float seed, float edgeFade
   ) {
      int packedFade = Mth.clamp(Math.round(edgeFade * 30000.0F), 0, 30000);
      b.vertex(x, y, z)
         .color(env, pinch, seed, 1.0F)
         .uv(u, along)
         .overlayCoords(0, 10)
         .uv2(packedFade, 240)
         .normal(nx, ny, nz)
         .endVertex();
   }

}
