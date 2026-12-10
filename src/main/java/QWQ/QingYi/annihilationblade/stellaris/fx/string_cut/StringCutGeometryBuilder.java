package QWQ.QingYi.annihilationblade.stellaris.fx.string_cut;

import QWQ.QingYi.annihilationblade.render.client.core.FxFrame;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisClock;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisConfigSnapshot;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisManager;
import QWQ.QingYi.annihilationblade.stellaris.engine.StellarisPipeline;
import QWQ.QingYi.annihilationblade.stellaris.engine.gl.StellarisShaders;
import QWQ.QingYi.annihilationblade.stellaris.particles.StellarisRibbons;
import QWQ.QingYi.annihilationblade.stellaris.pattern.StringCutPattern;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

import QWQ.QingYi.annihilationblade.stellaris.fx.StellarisEntityShatterRenderer;
/**
 * SE 2「宇宙弦切 2.0 · 次元裁界」3D 几何构筑与多通道渲染器（Step 9.5）。
 * <p>
 * 负责全部真实 3D 世界空间几何绘制：
 * <ul>
 *   <li><b>Stage 1b MODULATE</b>：无破坏 3D 地裂斩痕周边的黑曜暗蚀与冰青×星金引力焦散；</li>
 *   <li><b>Stage 2a 3D 裂幕 × 3D 闭合弦环 × Cusp 双极针刺 × 天文游标</b>（{@link StellarisStringRiftRenderer}）；</li>
 *   <li><b>Stage 2a 真实贴图 3D 实体精确平面切裂与实心无尽星海断面</b>（按皮肤贴图池合批，并通过 {@link StringCutEntitySliceRegistry} 零重影接管原版渲染）；</li>
 *   <li><b>Stage 2a 无破坏 8 步 3D 视差星海地裂斩痕</b>（{@link StellarisStringScarRenderer}）；</li>
 *   <li><b>Stage 2b WARP</b>：零重传复用 3D 裂幕 VBO 写入沿切面切向的空间剪切扭曲；</li>
 *   <li><b>Stage 2c 3D 能量丝带</b>：蓄力张力电弧与地裂拉链缝合尖端的冰青×星白微电弧。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class StringCutGeometryBuilder {
   /** 第三幕错位定格结束 / 第四幕咔哒闭合启动时间戳（秒）。 */
   static final float CLOSURE_START_SEC = 0.34F;
   /** 第四幕咔哒快速合拢完成时间戳（秒）。 */
   static final float CLOSURE_END_SEC = 0.44F;

   private StringCutGeometryBuilder() {
   }

   // ─────────────────────────── 1. Stage 1b MODULATE（地面引力焦散与暗蚀） ───────────────────────────

   static boolean renderSceneModulate(StringCutFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (!fx.isPostSnap() || fx.groundScars.isEmpty() || !StellarisShaders.stringModulateReady()) {
         return false;
      }
      float pt = frame.partialTick;
      float postSec = fx.postSnapSeconds(pt);
      float cancelA = fx.cancelAlpha(pt);
      if (postSec < 0.0F || cancelA <= 0.004F) {
         return false;
      }
      boolean drew = false;
      for (int i = 0; i < fx.groundScars.size(); i++) {
         StellarisStringScarRenderer.ScarDesc desc = buildScarDesc(fx.groundScars.get(i), postSec, cancelA);
         if (desc != null) {
            drew |= StellarisStringScarRenderer.renderModulate(frame, ctx, desc);
         }
      }
      return drew;
   }

   // ─────────────────────────── 2. Stage 2a 自定义几何总入口（Body / HDR / Warp） ───────────────────────────

   static boolean renderCustomBody(StringCutFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ensureFrameGeometryUploaded(fx, frame);
      float pt = frame.partialTick;
      float postSec = fx.postSnapSeconds(pt);
      float cancelA = fx.cancelAlpha(pt);
      boolean drew = false;

      // 1) 无破坏 3D 视差地裂深沟暗底（先于立体裂幕与实体碎块绘制，沉贴于真实地形）
      if (postSec >= 0.0F && !fx.groundScars.isEmpty() && StellarisShaders.stringScarReady()) {
         for (int i = 0; i < fx.groundScars.size(); i++) {
            StellarisStringScarRenderer.ScarDesc desc = buildScarDesc(fx.groundScars.get(i), postSec, cancelA);
            if (desc != null) {
               drew |= StellarisStringScarRenderer.renderScar(frame, ctx, desc, true);
            }
         }
      }

      // 2) 3D 立体次元星海裂幕 + 3D 闭合弦环 + 天文游标（写入共享 D24 深度与极夜黑曜裂腔）
      if (fx.riftUploadedThisFrame && StellarisShaders.stringRiftReady()) {
         drew |= fx.riftRenderer.drawBody(frame, ctx, 1.0F);
      }

      // 3) 真实实体贴图精确切裂 + 实心无尽星海断面（写入共享 D24 深度）
      if (fx.shatterUploadedThisFrame && StellarisShaders.shatterReady()) {
         for (Map.Entry<ResourceLocation, StellarisEntityShatterRenderer> entry : fx.skinShatterPool.entrySet()) {
            if (entry.getValue().hasUploadedGeometry()) {
               drew |= entry.getValue().drawBody(frame, ctx, 1.08F, entry.getKey());
            }
         }
         if (fx.proxyShatterRenderer.hasUploadedGeometry()) {
            drew |= fx.proxyShatterRenderer.drawBody(frame, ctx, 1.05F, null);
         }
      }
      return drew;
   }

   static boolean renderCustomHdr(StringCutFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      ensureFrameGeometryUploaded(fx, frame);
      float pt = frame.partialTick;
      float postSec = fx.postSnapSeconds(pt);
      float cancelA = fx.cancelAlpha(pt);
      boolean drew = false;

      // 1) 无破坏 3D 视差地裂 8 步星海深渊壁与拉链缝合炽白星金熔边
      if (postSec >= 0.0F && !fx.groundScars.isEmpty() && StellarisShaders.stringScarReady()) {
         for (int i = 0; i < fx.groundScars.size(); i++) {
            StellarisStringScarRenderer.ScarDesc desc = buildScarDesc(fx.groundScars.get(i), postSec, cancelA);
            if (desc != null) {
               drew |= StellarisStringScarRenderer.renderScar(frame, ctx, desc, false);
            }
         }
      }

      // 2) 3D 立体次元星海裂腔、冰青×星金切锋、3D < O > 闭合弦环、Cusp 双极准直光枪与天文游标
      if (fx.riftUploadedThisFrame && StellarisShaders.stringRiftReady()) {
         drew |= fx.riftRenderer.drawHdr(frame, ctx, 1.15F);
      }

      // 3) 实心星海断面自发光星群 + 真实皮肤切口冰青×星金熔锋
      if (fx.shatterUploadedThisFrame && StellarisShaders.shatterReady()) {
         for (Map.Entry<ResourceLocation, StellarisEntityShatterRenderer> entry : fx.skinShatterPool.entrySet()) {
            if (entry.getValue().hasUploadedGeometry()) {
               drew |= entry.getValue().drawHdr(frame, ctx, 1.12F, entry.getKey());
            }
         }
         if (fx.proxyShatterRenderer.hasUploadedGeometry()) {
            drew |= fx.proxyShatterRenderer.drawHdr(frame, ctx, 1.10F, null);
         }
      }
      return drew;
   }

   static boolean renderWarpMask(StringCutFx fx, FxFrame frame, StellarisPipeline.RenderContext ctx) {
      if (!fx.riftUploadedThisFrame || !StellarisShaders.stringRiftWarpReady()) {
         return false;
      }
      return fx.riftRenderer.drawWarp(frame, ctx, 1.0F);
   }

   // ─────────────────────────── 3. 每帧统一构筑 VBO（Rift + Entity Shatter） ───────────────────────────

   private static void ensureFrameGeometryUploaded(StringCutFx fx, FxFrame frame) {
      int frameSeq = StellarisManager.renderFrameSeq();
      if (fx.builtGeoFrameSeq == frameSeq) {
         return;
      }
      fx.builtGeoFrameSeq = frameSeq;
      fx.riftUploadedThisFrame = false;
      fx.shatterUploadedThisFrame = false;

      float pt = frame.partialTick;
      float cancelA = fx.cancelAlpha(pt);
      if (cancelA <= 0.004F) {
         releaseEntitySuppressions(fx);
         return;
      }

      float nowSec = StellarisClock.renderTimeSeconds();
      float ageSec = Math.max(0.0F, nowSec - fx.bornSec);
      float postSec = fx.postSnapSeconds(pt);
      boolean postSnap = postSec >= 0.0F;
      float tau01 = Mth.clamp(fx.age(pt) / (float)Math.max(1, fx.bindTicks), 0.0F, 1.0F);
      float bindDurSec = Math.max(0.10F, fx.bindTicks * 0.05F);

      if (StellarisShaders.stringRiftReady()) {
         fx.riftUploadedThisFrame = buildRiftGeometry(fx, frame, pt, ageSec, postSec, postSnap, tau01, bindDurSec, cancelA);
      }
      if (postSnap && StellarisShaders.shatterReady()) {
         fx.shatterUploadedThisFrame = buildEntityShatterGeometry(fx, frame, frameSeq, pt, postSec, cancelA);
      } else {
         releaseEntitySuppressions(fx);
      }
   }

   private static boolean buildRiftGeometry(
      StringCutFx fx,
      FxFrame frame,
      float pt,
      float ageSec,
      float postSec,
      boolean postSnap,
      float tau01,
      float bindDurSec,
      float cancelA
   ) {
      fx.riftRenderer.beginFrame();
      int loopRendered = 0;

      // ── A. 6 个真实 3D 切割平面的立体星海裂幕（与全屏 3D 板块位移 100% 同源时间轴） ──
      List<StringCutPattern.SeverPlaneSpec> planes = fx.topology.severPlanes();
      Vec3[] planePts = new Vec3[3];
      StringCutPassBuilder.PlaneKinematics kin = new StringCutPassBuilder.PlaneKinematics();
      for (int p = 0; p < planes.size(); p++) {
         StringCutPattern.SeverPlaneSpec spec = planes.get(p);
         StringCutPassBuilder.evalPlaneKinematics(spec, tau01, bindDurSec, postSnap, postSec, cancelA, true, kin);
         if (kin.alpha <= 0.004F || kin.riftHalfWidthM <= 0.006F) {
            continue;
         }
         // 3D 裂幕沿 spanAxis 贯穿天地，折中点加极细微达朗贝尔张力微颤
         float spanHalf = spec.halfLength();
         Vec3 o = spec.origin();
         Vec3 span = spec.spanAxis();
         float midVib = postSnap ? 0.0F : ((float)Math.sin(ageSec * 28.0 + spec.seed01() * Mth.TWO_PI) * 0.06F * tau01);
         planePts[0] = o.subtract(span.scale(spanHalf));
         planePts[1] = o.add(spec.planeNormal().scale(midVib));
         planePts[2] = o.add(span.scale(spanHalf));

         fx.riftRenderer.addRiftPolyline(
            frame, planePts, 3, spec.planeNormal(),
            kin.riftHalfWidthM * fx.visualScale,
            kin.riftOpenNorm,
            kin.sweepReach,
            kin.tension,
            kin.flash,
            spec.isMaster() ? 1.25F : 0.92F,
            kin.alpha,
            spec.seed01()
         );
      }

      // ── B. 贯穿目标胸腹的达朗贝尔尖锐扭结长弦（3D 星渊细刃，随目标实时位姿锚定） ──
      if (!postSnap || postSec < 0.44F) {
         float strAlpha = postSnap
            ? (1.0F - StringCutFx.smoothstep(0.14F, 0.44F, postSec)) * cancelA
            : StringCutFx.smoothstep(0.0F, 0.06F, ageSec) * cancelA;
         if (strAlpha > 0.008F) {
            List<StringCutPattern.SkyStringSpec> strings = fx.topology.strings();
            int strCap = Math.min(strings.size(), 10);
            for (int s = 0; s < strCap; s++) {
               StringCutPattern.SkyStringSpec spec = strings.get(s);
               Vec3 anchor = spec.isBoundary() || spec.targetSlot() >= fx.boundTargets.size()
                  ? spec.fixedAnchor()
                  : fx.boundTargets.get(spec.targetSlot()).interpCenter(pt);
               int ptCount = StringCutPattern.buildKinkPolyline(
                  spec, anchor, postSnap ? 1.0F : tau01, ageSec, true, StringCutFx.POLY_SCRATCH
               );
               float wM = (spec.isBoundary() ? 0.085F : 0.105F) * (postSnap ? 1.45F : (0.75F + 0.45F * tau01));
               float openN = postSnap ? 0.55F : (0.12F + 0.20F * tau01);
               float fl = postSnap ? (float)Math.exp(-postSec * 9.0) : 0.0F;
               fx.riftRenderer.addRiftPolyline(
                  frame, StringCutFx.POLY_SCRATCH, ptCount, spec.kinkPerpA(),
                  wM, openN, 1.15F, postSnap ? 1.0F : tau01, fl,
                  spec.isBoundary() ? 0.72F : 0.96F,
                  strAlpha * (spec.isBoundary() ? 0.78F : 0.95F),
                  spec.seed01()
               );
            }
         }
      }

      // ── C. 蓄弦期（第一/二幕）：每个锁定目标胸腹的 3D 精密天文穿刺游标瞄准环 ──
      if (!postSnap) {
         float entry = StringCutFx.smoothstep(0.0F, 0.09F, ageSec);
         int tCap = Math.min(fx.boundTargets.size(), 6);
         for (int i = 0; i < tCap; i++) {
            StringCutFx.BoundTarget bt = fx.boundTargets.get(i);
            Vec3 center = bt.interpCenter(pt);
            StringCutPattern.ReconnectLoopSpec lSpec = fx.topology.loopSpecsByInput()[i];
            // 游标半径随蓄力收紧锁死目标，最后 3t 猛然急缩成炽白锁定点
            float lockShrink = 1.0F - 0.52F * StringCutFx.smoothstep(0.68F, 1.0F, tau01);
            float reticleR = Math.max(0.55F, Math.max(bt.width, bt.height) * 0.62F) * lockShrink;
            float pulse = StringCutFx.smoothstep(0.76F, 1.0F, tau01);
            fx.riftRenderer.addPierceAnchor(
               frame, center, reticleR, tau01, pulse, entry * cancelA, lSpec.seed01()
            );
         }
      }

      // ── D. 崩断后（第三/四幕）：真实 3D 立体 < O > 闭合宇宙弦环 + 双极准直 Cusp 针刺光枪 ──
      if (postSnap && postSec <= 1.55F) {
         int[] sorted = fx.topology.sortedInputIndices();
         int loopCap = Math.min(sorted.length, 6);
         for (int r = 0; r < loopCap; r++) {
            int inputIdx = sorted[r];
            StringCutFx.BoundTarget bt = fx.boundTargets.get(inputIdx);
            if (!bt.hitConfirmed && !fx.showcaseMode) {
               continue;
            }
            StringCutPattern.ReconnectLoopSpec lSpec = fx.topology.loopSpecsByInput()[inputIdx];
            Vec3 center = bt.interpCenter(pt);

            // 0.00~0.08s 瞬间甩开 → 0.08~0.34s 随次元裁界悬浮自旋 → 0.34~1.38s 加速收缩坍缩至 Cusp 湮灭
            float openT = StringCutFx.smoothstep(0.0F, 0.08F, postSec);
            float collapseU = Mth.clamp((postSec - 0.24F) / 1.12F, 0.0F, 1.0F);
            float curR = collapseU >= 0.999F
               ? 0.0F
               : lSpec.initialRadius() * fx.visualScale * Mth.lerp(openT, 0.36F, 1.18F)
                  * (1.0F - (float)Math.pow(collapseU, 1.48));
            float loopAlpha = (curR > 0.04F)
               ? (openT * (1.0F - StringCutFx.smoothstep(0.84F, 1.0F, collapseU)) * cancelA)
               : 0.0F;

            float phi = lSpec.seed01() * Mth.TWO_PI + postSec * 7.8F + collapseU * collapseU * 14.0F;
            // 两拍准直 Cusp 尖点爆发：咔哒闭合初爆（0.40s）+ 弦环湮灭高潮（1.12s）
            float cusp1 = (float)Math.exp(-Math.pow((postSec - 0.40F) / 0.068F, 2.0)) * 0.95F;
            float cusp2 = (float)Math.exp(-Math.pow((postSec - 1.12F) / 0.085F, 2.0)) * 1.00F;
            float cuspFlash = Math.min(1.0F, (cusp1 + cusp2) * cancelA);

            if (loopAlpha > 0.01F || cuspFlash > 0.03F) {
               float drawR = Math.max(curR, cuspFlash > 0.03F ? 0.35F : 0.0F);
               fx.riftRenderer.addReconnectCuspLoop(
                  frame, center, lSpec.basisU(), lSpec.basisV(),
                  drawR, phi, loopAlpha, cuspFlash, lSpec.seed01()
               );
               if (loopAlpha > 0.01F) {
                  loopRendered++;
               }
            }
         }
      }
      StringCutFx.lastBatchedLoopCount = loopRendered;
      return fx.riftRenderer.finishAndUpload();
   }

   // ─────────────────────────── 4. 真实生物贴图 3D 精确平面剖分与原版静默接管 ───────────────────────────

   private static boolean buildEntityShatterGeometry(
      StringCutFx fx,
      FxFrame frame,
      int frameSeq,
      float pt,
      float postSec,
      float cancelA
   ) {
      float postTicks = postSec * 20.0F;
      if (postTicks > StringCutFx.SHATTER_KILL_TICKS + 1.0F) {
         releaseEntitySuppressions(fx);
         return false;
      }

      boolean allowRealSlice = StellarisConfigSnapshot.current().stringCutEntitySliceEnabled();
      boolean anyPoolActive = false;

      fx.proxyShatterRenderer.beginFrame();
      for (StellarisEntityShatterRenderer r : fx.skinShatterPool.values()) {
         r.beginFrame();
      }

      for (int i = 0; i < fx.boundTargets.size(); i++) {
         StringCutFx.BoundTarget bt = fx.boundTargets.get(i);
         if (bt.slicedMesh == null || (!bt.hitConfirmed && !fx.showcaseMode)) {
            StringCutEntitySliceRegistry.unmark(bt.entityId);
            continue;
         }

         boolean isKillTarget = bt.killed && !bt.preserveDeath;
         boolean isLiveRealSlice = !isKillTarget && !bt.preserveDeath && allowRealSlice && bt.isRealTexturedMob;

         if (isKillTarget) {
            // 击杀目标：0~0.08s 猛错开 → 0.08~0.34s 错位定格展示实心星海断面 → 0.34~1.20s 沿外缘星光消融崩散
            float durSec = StringCutFx.SHATTER_KILL_TICKS * 0.05F;
            if (postSec >= durSec) {
               StringCutEntitySliceRegistry.unmark(bt.entityId);
               continue;
            }
            float slipOpen = StringCutFx.smoothstep(0.0F, 0.085F, postSec);
            float extraDrift = StringCutFx.smoothstep(CLOSURE_START_SEC, durSec, postSec) * 0.45F;
            float slipFactor = slipOpen + extraDrift;
            float dissolveProg = StringCutFx.smoothstep(CLOSURE_START_SEC * 0.85F, durSec, postSec);
            float alpha = (1.0F - StringCutFx.smoothstep(durSec * 0.78F, durSec, postSec)) * cancelA;

            boolean useSkin = allowRealSlice && bt.isRealTexturedMob && bt.skinTexture != null;
            StellarisEntityShatterRenderer batch = acquireShatterBatch(fx, useSkin ? bt.skinTexture : null);
            boolean actuallySkin = (batch != fx.proxyShatterRenderer) && useSkin;
            if (!bt.showcaseVirtual) {
               StringCutEntitySliceRegistry.markSuppressed(bt.entityId, frameSeq);
            }
            batch.addPreciseStringSlice(
               frame, bt.slicedMesh, bt.interpFeet(pt),
               bt.toShatterPlanes(false),
               slipFactor, dissolveProg, 1.15F, alpha, actuallySkin
            );
            anyPoolActive = true;
         } else if (isLiveRealSlice) {
            // 存活非 Boss 真实贴图生物：0~0.07s 猛错开 → 0.07~0.34s 定格露实心星海断面 → 0.34~0.48s 咔哒合拢反冲 → 立刻归还原版！
            float snapBackEnd = 0.48F;
            if (postSec >= snapBackEnd) {
               StringCutEntitySliceRegistry.unmark(bt.entityId);
               continue;
            }
            float slipFactor;
            if (postSec < CLOSURE_START_SEC) {
               slipFactor = StringCutFx.smoothstep(0.0F, 0.075F, postSec) * 0.86F;
            } else {
               float closeT = Mth.clamp((postSec - CLOSURE_START_SEC) / (snapBackEnd - CLOSURE_START_SEC), 0.0F, 1.0F);
               // 三次缓入猛然合拢 + 极轻微回弹归零
               float shut = 1.0F - closeT * closeT * closeT;
               slipFactor = 0.86F * shut;
            }
            float alpha = (1.0F - StringCutFx.smoothstep(snapBackEnd - 0.045F, snapBackEnd, postSec)) * cancelA;
            StellarisEntityShatterRenderer batch = acquireShatterBatch(fx, bt.skinTexture);
            boolean actuallySkin = (batch != fx.proxyShatterRenderer);
            if (actuallySkin) {
               StringCutEntitySliceRegistry.markSuppressed(bt.entityId, frameSeq);
               batch.addPreciseStringSlice(
                  frame, bt.slicedMesh, bt.interpFeet(pt),
                  bt.toShatterPlanes(false),
                  slipFactor, 0.0F, 1.12F, alpha, true
               );
            } else {
               // 若贴图池已满，安全退化为叠加全息残影且不屏蔽原版模型
               StringCutEntitySliceRegistry.unmark(bt.entityId);
               fx.proxyShatterRenderer.addPreciseStringSlice(
                  frame, bt.slicedMesh, bt.interpFeet(pt),
                  bt.toShatterPlanes(true),
                  slipFactor, 0.20F, 1.0F, alpha * 0.72F, false
               );
            }
            anyPoolActive = true;
         } else {
            // Boss（preserveDeath）或关闭真实切裂配置：永不隐藏原版模型，仅叠加华丽全息双斜切残影
            StringCutEntitySliceRegistry.unmark(bt.entityId);
            float durSec = StringCutFx.SHATTER_LIVE_TICKS * 0.05F;
            if (postSec < durSec) {
               float prog = Mth.clamp(postSec / durSec, 0.0F, 1.0F);
               float slip = StringCutFx.smoothstep(0.0F, 0.25F, prog) * (1.0F - StringCutFx.smoothstep(0.62F, 1.0F, prog)) * 0.72F;
               float alpha = (1.0F - StringCutFx.smoothstep(0.68F, 1.0F, prog)) * 0.78F * cancelA;
               fx.proxyShatterRenderer.addPreciseStringSlice(
                  frame, bt.slicedMesh, bt.interpFeet(pt),
                  bt.toShatterPlanes(true),
                  slip, prog * 0.55F, 1.05F, alpha, false
               );
               anyPoolActive = true;
            }
         }
      }

      boolean uploaded = false;
      uploaded |= fx.proxyShatterRenderer.finishAndUpload();
      for (StellarisEntityShatterRenderer r : fx.skinShatterPool.values()) {
         uploaded |= r.finishAndUpload();
      }
      return anyPoolActive && uploaded;
   }

   private static StellarisEntityShatterRenderer acquireShatterBatch(StringCutFx fx, ResourceLocation skinTex) {
      if (skinTex == null) {
         return fx.proxyShatterRenderer;
      }
      StellarisEntityShatterRenderer existing = fx.skinShatterPool.get(skinTex);
      if (existing != null) {
         return existing;
      }
      if (fx.skinShatterPool.size() >= StringCutFx.MAX_SKIN_BATCHES) {
         return fx.proxyShatterRenderer;
      }
      StellarisEntityShatterRenderer created = new StellarisEntityShatterRenderer();
      created.beginFrame();
      fx.skinShatterPool.put(skinTex, created);
      return created;
   }

   private static void releaseEntitySuppressions(StringCutFx fx) {
      for (int i = 0; i < fx.boundTargets.size(); i++) {
         StringCutEntitySliceRegistry.unmark(fx.boundTargets.get(i).entityId);
      }
   }

   // ─────────────────────────── 5. 无破坏 3D 视差地裂描述符演化（劈开 → 定格 → 拉链缝合） ───────────────────────────

   private static StellarisStringScarRenderer.ScarDesc buildScarDesc(
      StringCutFx.GroundScarBase base,
      float postSec,
      float cancelA
   ) {
      float lifeSec = base.isMaster ? 2.35F : 1.75F;
      if (postSec < 0.0F || postSec >= lifeSec) {
         return null;
      }
      // 0~0.08s 极速撕裂张开 → 0.08~0.52s 全宽维持 → 0.52~lifeSec 自两端向中心拉链式缝合
      float openRamp = StringCutFx.smoothstep(0.0F, 0.085F, postSec);
      float sutureStart = base.isMaster ? 0.52F : 0.42F;
      float sutureProg = StringCutFx.smoothstep(sutureStart, lifeSec - 0.08F, postSec);
      float tailFade = 1.0F - StringCutFx.smoothstep(lifeSec - 0.24F, lifeSec, postSec);
      float alpha = openRamp * tailFade * cancelA;
      if (alpha <= 0.005F) {
         return null;
      }
      float openScale = openRamp * (1.0F - 0.35F * sutureProg);
      return new StellarisStringScarRenderer.ScarDesc(
         base.centerWorld,
         base.axisAlong,
         base.axisRight,
         base.axisUp,
         base.halfLength,
         base.baseWidth,
         base.baseWidth * 2.45F,
         1.35F,
         2.40F,
         base.pitDepth,
         openScale,
         sutureProg,
         alpha,
         base.seed01
      );
   }

   // ─────────────────────────── 6. Stage 2c GPU 实例化 3D 能量丝带（纯深空冰青×星白×星金） ───────────────────────────

   static void collectRibbons(StringCutFx fx, FxFrame frame, StellarisRibbons ribbons) {
      float pt = frame.partialTick;
      float cancelA = fx.cancelAlpha(pt);
      if (cancelA <= 0.01F) {
         return;
      }
      float postSec = fx.postSnapSeconds(pt);
      boolean postSnap = postSec >= 0.0F;
      int colCyan = 0x2CEEFF;
      int colGold = 0xFFD98A;
      int colWhite = 0xF2FDFF;

      // 1) 蓄弦临界期（tau > 0.45）：目标之间连出极细高频张力电弧丝带，表现宇宙弦网络绷紧共振
      if (!postSnap && fx.boundTargets.size() >= 2) {
         float tau = Mth.clamp(fx.age(pt) / (float)Math.max(1, fx.bindTicks), 0.0F, 1.0F);
         if (tau > 0.42F) {
            float arcAlpha = StringCutFx.smoothstep(0.42F, 0.85F, tau) * 0.72F * cancelA;
            int links = Math.min(fx.boundTargets.size() - 1, 4);
            for (int i = 0; i < links; i++) {
               Vec3 a = fx.boundTargets.get(i).interpCenter(pt);
               Vec3 b = fx.boundTargets.get(i + 1).interpCenter(pt);
               Vec3 ctrl = new Vec3(0.0, 0.55 + 0.35 * Math.sin(frame.time * 14.0 + i * 2.1), 0.0);
               ribbons.addCurvedRibbon(
                  frame, a, b, ctrl, 8, 0.026F + 0.022F * tau,
                  (i & 1) == 0 ? colCyan : colWhite, 3.6F + 2.2F * tau, arcAlpha,
                  StellarisRibbons.Style.LIGHTNING_FILAMENT, (i * 0.23F) % 1.0F
               );
            }
         }
         return;
      }

      // 2) 第四幕余韵（0.48~2.25s）：在地面星海疤痕「拉链缝合尖端」跃动冰青×星金时空愈合电弧！
      if (postSnap && postSec > 0.48F && postSec < 2.28F && !fx.groundScars.isEmpty()) {
         int cap = Math.min(fx.groundScars.size(), 3);
         for (int i = 0; i < cap; i++) {
            StringCutFx.GroundScarBase sc = fx.groundScars.get(i);
            StellarisStringScarRenderer.ScarDesc desc = buildScarDesc(sc, postSec, cancelA);
            if (desc == null || desc.sutureProg() <= 0.03F || desc.sutureProg() >= 0.96F) {
               continue;
            }
            float activeHalf = sc.halfLength * (1.0F - desc.sutureProg());
            Vec3 tipPos = sc.centerWorld.add(sc.axisAlong.scale(activeHalf)).add(sc.axisUp.scale(0.08));
            Vec3 tipNeg = sc.centerWorld.subtract(sc.axisAlong.scale(activeHalf)).add(sc.axisUp.scale(0.08));
            // 两侧缝合口各横跨地裂跃出 1 束紧绷时空缝合弧
            float spanW = sc.baseWidth * 1.15F;
            Vec3 lift = sc.axisUp.scale(0.28 + 0.14 * Math.sin(frame.time * 18.0 + i * 1.7));
            ribbons.addCurvedRibbon(
               frame,
               tipPos.subtract(sc.axisRight.scale(spanW)),
               tipPos.add(sc.axisRight.scale(spanW)),
               lift, 6, 0.034F,
               colCyan, 4.6F, desc.alpha() * 0.88F,
               StellarisRibbons.Style.LIGHTNING_FILAMENT, sc.seed01
            );
            ribbons.addCurvedRibbon(
               frame,
               tipNeg.subtract(sc.axisRight.scale(spanW)),
               tipNeg.add(sc.axisRight.scale(spanW)),
               lift, 6, 0.030F,
               colGold, 4.2F, desc.alpha() * 0.78F,
               StellarisRibbons.Style.LIGHTNING_FILAMENT, (sc.seed01 + 0.37F) % 1.0F
            );
         }
      }
   }
}
