package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中终焉 6.0 · 碎镜星群每帧运动学推进与物理后叠加层（0-GC 包内辅助）。
 * <p>
 * 由 {@link TerminusShardField} 持有并委派，集中承载：
 * <ul>
 *   <li>诗句悬停凝滞与前三句短弧顺序排开目标求解；</li>
 *   <li>CORE/LORE/MICRO 星轨运动、Act II/III 炸碎流星轨迹、360° 观星离心散华、互避与屏幕安全边界；</li>
 *   <li>外环蓄力彗星/脉冲多米诺、光标拨动微镜波、7 法则实时冲击、T1.6-D 微镜因果场与 T1.6-F 拓扑板块错位。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
final class TerminusShardMotionUpdater {
   private final float[] causalMicroScratch = new float[4];
   private final float[] partitionScratch = new float[3];

   /**
    * 执行单帧运动学求解、2.5D 物理后步进、诗句短弧融合与 T1.6-F 板块错位。
    *
    * @return 本帧是否处于可交互状态 {@code interactiveReady}（供 3D 压按弹簧求解复用）
    */
   boolean stepKinematicsAndPostPhysics(
      TerminusShardField f,
      float centerX,
      float centerY,
      float dt,
      float timeSec,
      float mouseGuiX,
      float mouseGuiY,
      TerminusStickyTooltipController.FrameInteraction inter,
      TerminusTooltipFeedbackSink sink
   ) {
      float deploy = Mth.clamp(inter.shardDeployProgress(), 0.0F, 1.0F);
      float panelOp = Mth.clamp(inter.panelOpacity(), 0.0F, 1.0F);
      float centrifugal = 1.0F - TerminusShardField.smoothstep(0.0F, 1.0F, panelOp);
      boolean pinned = inter.pinned();
      boolean interactiveReady = deploy > 0.45F && panelOp > 0.35F && !inter.pureGazeActive() && !inter.draggingOrbit();

      // 外环顺时针蓄力彗星头当前角度（与 ab_tooltip_blackhole.fsh 的 headAng = PI - pinProg * TAU 1:1 对应）
      float pinProg = Mth.clamp(inter.pinProgress(), 0.0F, 1.0F);
      float prevPin = f.prevChargeProgress < 0.0F ? pinProg : f.prevChargeProgress;
      f.prevChargeProgress = pinProg;
      float cometAngleGl = (float)Math.PI - pinProg * Mth.TWO_PI;

      // 单击外环双向对撞脉冲波前
      float pulseAge = Mth.clamp(inter.ringPulseAge(), 0.0F, 1.0F);
      float pulseOrig = inter.ringPulseOriginAng();
      boolean pulseRunning = pulseAge > 0.002F && pulseAge < 0.995F;
      float pulseTravel = pulseAge * (float)Math.PI;

      // 悬停核心碎镜与 6 SE 因果联动识别
      TerminusTooltipShowcaseController.ShowcaseState sc = inter.showcase();
      TerminusTooltipShowcaseController.HitEntry hoveredHit = pinned ? sc.hoveredEntry() : null;
      TerminusTooltipShowcaseController.LawType hoveredSeLaw =
         (hoveredHit != null && hoveredHit.kind() == TerminusTooltipShowcaseController.HitKind.SE)
            ? hoveredHit.lawType()
            : TerminusTooltipShowcaseController.LawType.NONE;
      boolean hasAnyCoreHover = hoveredHit != null
         && (hoveredHit.kind() == TerminusTooltipShowcaseController.HitKind.SE
            || hoveredHit.kind() == TerminusTooltipShowcaseController.HitKind.SA
            || hoveredHit.kind() == TerminusTooltipShowcaseController.HitKind.TAG
            || hoveredHit.kind() == TerminusTooltipShowcaseController.HitKind.STAT);

      // 判定中层流动铭文碎镜的「因果凝滞」与前三句诗句联动短弧排开（附 0.42s 阅读滞留宽限）
      int nearestLoreIdx = -1;
      float nearestLoreDistSq = 58.0F * 58.0F;
      boolean cursorOnActivePoemLine = false;
      if (f.debugPoemLineOverride >= 0 && f.debugPoemLineOverride < TerminusPoemDirector.DRIFTING_POEM_LINE_COUNT) {
         if (f.activePoemLine != f.debugPoemLineOverride) {
            f.activePoemLine = f.debugPoemLineOverride;
            f.activePoemAnchorX = centerX;
            f.activePoemAnchorY = centerY - f.lastRadius * 0.92F;
         }
         f.activePoemHoldSec = 0.50F;
         cursorOnActivePoemLine = true;
      } else if (interactiveReady && hoveredHit == null && f.draggedShard == null) {
         // 若当前已有展开的诗句短弧，先检测光标是否仍在该句任意分句的舒适阅读带上，防止横扫读字时突然散开
         if (f.activePoemLine >= 0 && f.activePoemLineCount > 0) {
            float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
            float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (int pi = 0; pi < f.activePoemLineCount; pi++) {
               TerminusShardField.Shard ps = f.activePoemLineShards[pi];
               if (ps == null || !ps.active || ps.swallowPhase != TerminusShardField.SwallowPhase.NORMAL) {
                  continue;
               }
               float hw = ps.boxW * 0.56F + 26.0F;
               float hh = ps.boxH * 0.65F + 24.0F;
               minX = Math.min(minX, ps.curX - hw);
               maxX = Math.max(maxX, ps.curX + hw);
               minY = Math.min(minY, ps.curY - hh);
               maxY = Math.max(maxY, ps.curY + hh);
               if (ps.containsGuiPoint(mouseGuiX, mouseGuiY, 24.0F)) {
                  cursorOnActivePoemLine = true;
               }
            }
            if (!cursorOnActivePoemLine && minX <= maxX
               && mouseGuiX >= minX && mouseGuiX <= maxX
               && mouseGuiY >= minY && mouseGuiY <= maxY) {
               cursorOnActivePoemLine = true;
            }
         }

         for (int i = f.coreCount; i < f.coreCount + f.loreCount; i++) {
            TerminusShardField.Shard s = f.shards[i];
            if (!s.active || s.shardAlpha < 0.15F || s.swallowPhase != TerminusShardField.SwallowPhase.NORMAL) {
               continue;
            }
            float dx = mouseGuiX - s.curX;
            float dy = mouseGuiY - s.curY;
            float d2 = dx * dx + dy * dy;
            boolean insidePad = s.containsGuiPoint(mouseGuiX, mouseGuiY, 12.0F);
            // 正在阅读已展开诗句时，仅在同句分句内找最近焦点，避免底层掠过的附魔词条抢走焦点
            if (cursorOnActivePoemLine && (!s.isPoemVerse() || s.poemLine != f.activePoemLine)) {
               continue;
            }
            if ((insidePad || d2 < nearestLoreDistSq) && d2 < nearestLoreDistSq + (insidePad ? 1200.0F : 0.0F)) {
               nearestLoreDistSq = d2;
               nearestLoreIdx = i;
            }
         }
      }
      f.focusedLoreShard = nearestLoreIdx >= 0 ? f.shards[nearestLoreIdx] : null;

      if (f.debugPoemLineOverride < 0) {
         if (!interactiveReady || hoveredHit != null || f.draggedShard != null) {
            f.activePoemHoldSec = Math.max(0.0F, f.activePoemHoldSec - dt * 2.5F);
            if (f.activePoemHoldSec <= 0.0F) {
               f.activePoemLine = -1;
            }
         } else if (cursorOnActivePoemLine) {
            f.activePoemHoldSec = 0.42F;
         } else if (f.focusedLoreShard != null && f.focusedLoreShard.isPoemVerse()) {
            int hitLine = f.focusedLoreShard.poemLine;
            if (hitLine != f.activePoemLine) {
               f.activePoemLine = hitLine;
               f.activePoemAnchorX = f.focusedLoreShard.curX;
               f.activePoemAnchorY = f.focusedLoreShard.curY;
            }
            f.activePoemHoldSec = 0.42F;
         } else if (f.focusedLoreShard != null && f.focusedLoreShard.isFinalVerse()) {
            f.activePoemLine = -1;
            f.activePoemHoldSec = 0.0F;
         } else {
            f.activePoemHoldSec = Math.max(0.0F, f.activePoemHoldSec - dt);
            if (f.activePoemHoldSec <= 0.0F) {
               f.activePoemLine = -1;
            }
         }
      }

      // 收集当前活跃诗行的全部分句并按 clauseIndex 升序求解阅读短弧坐标
      f.activePoemLineCount = 0;
      if (f.activePoemLine >= 0) {
         for (int i = f.coreCount; i < f.coreCount + f.loreCount; i++) {
            TerminusShardField.Shard s = f.shards[i];
            if (s.active && s.isPoemVerse() && s.poemLine == f.activePoemLine
               && f.activePoemLineCount < f.activePoemLineShards.length) {
               f.activePoemLineShards[f.activePoemLineCount++] = s;
            }
         }
         // 插入排序确保 100% 按 poemClauseIndex 升序（0 -> 1 -> 2）
         for (int a = 1; a < f.activePoemLineCount; a++) {
            TerminusShardField.Shard key = f.activePoemLineShards[a];
            int b = a - 1;
            while (b >= 0 && f.activePoemLineShards[b].poemClauseIndex > key.poemClauseIndex) {
               f.activePoemLineShards[b + 1] = f.activePoemLineShards[b];
               b--;
            }
            f.activePoemLineShards[b + 1] = key;
         }
         if (f.activePoemLineCount > 0) {
            TerminusPoemDirector.solvePoemReadingArc(
               f.activePoemLineShards, f.activePoemLineCount,
               f.activePoemAnchorX, f.activePoemAnchorY,
               centerX, centerY, f.lastRadius,
               f.lastScreenW, f.lastScreenH,
               f.poemArcOutX, f.poemArcOutY
            );
            for (int pi = 0; pi < f.activePoemLineCount; pi++) {
               TerminusShardField.Shard ps = f.activePoemLineShards[pi];
               ps.poemArcTargetX = f.poemArcOutX[pi];
               ps.poemArcTargetY = f.poemArcOutY[pi];
            }
         } else {
            f.activePoemLine = -1;
         }
      }

      float targetPoemPres = (f.activePoemLine >= 0 && f.activePoemLineCount > 0 && interactiveReady) ? 1.0F : 0.0F;
      float poemPresK = 1.0F - (float)Math.exp(-dt * (targetPoemPres > f.activePoemPresence ? 9.5F : 6.2F));
      f.activePoemPresence = Mth.lerp(poemPresK, f.activePoemPresence, targetPoemPres);
      if (Math.abs(f.activePoemPresence - targetPoemPres) < 0.004F) {
         f.activePoemPresence = targetPoemPres;
      }

      boolean finalVerseHovered = interactiveReady && hoveredHit == null && f.draggedShard == null
         && f.finalVerseShard != null && f.finalVerseShard.active
         && f.finalVerseShard.swallowPhase == TerminusShardField.SwallowPhase.NORMAL
         && (f.focusedLoreShard == f.finalVerseShard || f.finalVerseShard.containsGuiPoint(mouseGuiX, mouseGuiY, 10.0F));
      TerminusPoemDirector.INSTANCE.stepAmbient(dt, finalVerseHovered);

      // 3D 视差微移（随光标营造前后夹层纵深差）
      float parX = Mth.clamp((mouseGuiX - centerX) / Math.max(f.lastRadius * 1.4F, 120.0F), -1.0F, 1.0F);
      float parY = Mth.clamp((mouseGuiY - centerY) / Math.max(f.lastRadius * 1.3F, 110.0F), -1.0F, 1.0F);

      int lawCode = sc.isLawActive() ? sc.activeLaw().shaderCode : 0;
      float lawProg = sc.progress();
      float lawInten = sc.intensity();
      float lawOriginX = sc.originGuiX();
      float lawOriginY = sc.originGuiY();
      float lawCutDirX = sc.dirX();
      float lawCutDirY = -sc.dirY();
      float lawCutInv = 1.0F / Math.max(Mth.sqrt(lawCutDirX * lawCutDirX + lawCutDirY * lawCutDirY), 1.0E-4F);
      lawCutDirX *= lawCutInv;
      lawCutDirY *= lawCutInv;

      float dampFast = (float)Math.exp(-dt * 11.0);
      float dampMed = (float)Math.exp(-dt * 7.5);
      float marginX = 12.0F;
      float marginY = 10.0F;

      for (int i = 0; i < f.activeCount; i++) {
         TerminusShardField.Shard s = f.shards[i];
         if (!s.active) {
            continue;
         }

         // 1. 计算目标星轨位置与自然倾角（CORE 平时带 ±3° ~ ±6° 自然碎裂倾角，鼠标靠近/悬停时自动扶正至 0°！）
         float targetOffX;
         float targetOffY;
         float targetRot = s.baseRotRad;
         float targetFocus = 0.0F;
         float targetStraighten = 0.0F;
         boolean isHoveredCore = false;
         boolean isLinkedSe = false;

         if (s.kind == TerminusShardField.ShardKind.CORE) {
            float floatX = Mth.sin(timeSec * 0.85F + s.floatPhase) * s.floatAmp;
            float floatY = Mth.cos(timeSec * 1.08F + s.floatPhase * 1.37F) * (s.floatAmp * 1.15F);
            targetOffX = s.homeOffX + floatX;
            targetOffY = s.homeOffY + floatY;

            // 光标靠近判定（距离核心碎镜扩展包络 26px 内开始平滑扶正，移到碎镜本体上 100% 扶正至 0°！）
            boolean directlyHovered = hoveredHit != null && s.hitId.equals(hoveredHit.id());
            boolean nearCursor = false;
            if (interactiveReady) {
               if (directlyHovered || s.containsGuiPoint(mouseGuiX, mouseGuiY, 10.0F)) {
                  nearCursor = true;
                  targetStraighten = 1.0F;
               } else {
                  float approxX = s.freeMode ? (centerX + s.freeOffX) : (centerX + targetOffX);
                  float approxY = s.freeMode ? (centerY + s.freeOffY) : (centerY + targetOffY);
                  float cdx = Math.abs(mouseGuiX - approxX) - s.boxW * 0.5F;
                  float cdy = Math.abs(mouseGuiY - approxY) - s.boxH * 0.5F;
                  float edgeDist = Mth.sqrt(Math.max(0.0F, cdx) * Math.max(0.0F, cdx) + Math.max(0.0F, cdy) * Math.max(0.0F, cdy));
                  if (edgeDist < 34.0F) {
                     targetStraighten = 1.0F - TerminusShardField.smoothstep(4.0F, 34.0F, edgeDist);
                     nearCursor = targetStraighten > 0.25F;
                  }
               }
            }

            if (directlyHovered) {
               isHoveredCore = true;
               targetFocus = 1.0F;
               targetStraighten = 1.0F;
            } else if (s.role == TerminusShardField.CoreRole.TITLE && interactiveReady && s.containsGuiPoint(mouseGuiX, mouseGuiY, 6.0F)) {
               isHoveredCore = true;
               targetFocus = 0.85F;
               targetStraighten = 1.0F;
            } else if (s.role == TerminusShardField.CoreRole.SE && hoveredSeLaw != TerminusTooltipShowcaseController.LawType.NONE
               && TerminusTooltipShowcaseController.areLawsLinked(hoveredSeLaw, s.lawType)) {
               isLinkedSe = true;
               targetFocus = 0.65F;
               targetStraighten = 0.85F;
            } else if (sc.isLawActive() && s.lawType == sc.activeLaw() && s.lawType != TerminusTooltipShowcaseController.LawType.NONE) {
               targetFocus = 0.90F;
               targetStraighten = 0.90F;
            } else if (nearCursor) {
               targetFocus = Math.max(targetFocus, targetStraighten * 0.35F);
            }

            float strK = 1.0F - (float)Math.exp(-dt * (targetStraighten > s.straightenWeight ? 13.0F : 6.0F));
            s.straightenWeight = Mth.lerp(strK, s.straightenWeight, targetStraighten);
            if (Math.abs(s.straightenWeight - targetStraighten) < 0.004F) {
               s.straightenWeight = targetStraighten;
            }
            float restBreathTilt = s.restTiltRad + Mth.sin(timeSec * 0.70F + s.floatPhase) * 0.012F;
            targetRot = Mth.lerp(TerminusShardField.smoothstep(0.0F, 1.0F, s.straightenWeight), restBreathTilt, 0.0F);
         } else if (s.kind == TerminusShardField.ShardKind.LORE) {
            boolean inActivePoemArc = s.isPoemVerse() && s.poemLine == f.activePoemLine && f.activePoemLine >= 0
               && !s.dragged && !s.reassembling && s.swallowPhase == TerminusShardField.SwallowPhase.NORMAL;
            boolean isFocusedLore = (i == nearestLoreIdx)
               || (s.isFinalVerse() && finalVerseHovered);
            targetFocus = isFocusedLore ? 1.0F : (inActivePoemArc ? 0.88F : 0.0F);

            float targetArcW = inActivePoemArc ? 1.0F : 0.0F;
            float arcK = 1.0F - (float)Math.exp(-dt * (targetArcW > s.poemArcWeight ? 10.5F : 6.8F));
            s.poemArcWeight = Mth.lerp(arcK, s.poemArcWeight, targetArcW);
            if (Math.abs(s.poemArcWeight - targetArcW) < 0.004F) {
               s.poemArcWeight = targetArcW;
            }

            float speedScale = 1.0F - TerminusShardField.smoothstep(0.05F, 0.85F, Math.max(s.focusWeight, s.poemArcWeight));
            s.orbitAngle += s.orbitSpeed * speedScale * dt;
            // 椭圆半轴自适应当前屏幕比例，防出屏裁断
            float maxRx = Math.max(f.lastRadius * 1.10F, Math.min(centerX, f.lastScreenW - centerX) - s.boxW * 0.5F - 18.0F);
            float maxRy = Math.max(f.lastRadius * 0.92F, Math.min(centerY, f.lastScreenH - centerY) - s.boxH * 0.5F - 14.0F);
            float rx = Math.min(s.orbitRadius * 1.12F, maxRx);
            float ry = Math.min(s.orbitRadius * 0.86F, maxRy);
            float bob = Mth.sin(timeSec * 0.92F + s.floatPhase) * (2.6F * speedScale);
            targetOffX = Mth.cos(s.orbitAngle) * rx + bob * 0.45F;
            targetOffY = Mth.sin(s.orbitAngle) * ry + bob;
            float driftRot = s.restTiltRad + Mth.sin(timeSec * 0.55F + s.floatPhase) * 0.055F;
            float straighten = Math.max(s.focusWeight, s.poemArcWeight);
            targetRot = Mth.lerp(TerminusShardField.smoothstep(0.0F, 1.0F, straighten), driftRot, 0.0F);
            s.straightenWeight = straighten;
         } else {
            s.orbitAngle += s.orbitSpeed * dt;
            float rx = s.orbitRadius * (1.16F + 0.12F * Mth.sin(s.floatPhase));
            float ry = s.orbitRadius * (0.86F + 0.10F * Mth.cos(s.floatPhase));
            float spiral = Mth.sin(timeSec * 1.15F + s.floatPhase) * s.floatAmp;
            targetOffX = Mth.cos(s.orbitAngle) * rx + spiral * 0.6F;
            targetOffY = Mth.sin(s.orbitAngle) * ry + Mth.cos(timeSec * 0.95F + s.floatPhase) * s.floatAmp;
            targetRot = s.baseRotRad + timeSec * (s.orbitSpeed * 2.2F);
         }

         float focusK = 1.0F - (float)Math.exp(-dt * (targetFocus > s.focusWeight ? 11.5F : 6.2F));
         s.focusWeight = Mth.lerp(focusK, s.focusWeight, targetFocus);
         if (Math.abs(s.focusWeight - targetFocus) < 0.004F) {
            s.focusWeight = targetFocus;
         }
         s.linkedHighlight = isLinkedSe;

         // 2. Act II & III：混沌炸碎超调大弧流星轨
         float localU = Mth.clamp((deploy - s.deployDelay) / Math.max(0.22F, s.deploySpan), 0.0F, 1.0F);
         float swirledOffX;
         float swirledOffY;
         float burstRotDelta = 0.0F;
         float meteorGlow = 0.0F;
         float settleTextVis = 1.0F;
         s.trailCount = 0;
         s.meteorIntensity = 0.0F;

         if (localU <= 0.001F) {
            swirledOffX = Mth.cos(s.burstDirAng) * s.burstSpawnR;
            swirledOffY = Mth.sin(s.burstDirAng) * s.burstSpawnR;
            settleTextVis = 0.0F;
         } else if (localU >= 0.999F) {
            swirledOffX = targetOffX;
            swirledOffY = targetOffY;
            settleTextVis = 1.0F;
         } else {
            float dirX = Mth.cos(s.burstDirAng);
            float dirY = Mth.sin(s.burstDirAng);
            float p0x = dirX * s.burstSpawnR;
            float p0y = dirY * s.burstSpawnR;
            float p1x = dirX * s.burstApexR;
            float p1y = dirY * s.burstApexR;

            float midX = (p1x + targetOffX) * 0.52F;
            float midY = (p1y + targetOffY) * 0.52F;
            float tangX = -dirY;
            float tangY = dirX;
            float p2x = midX + tangX * s.burstSwingDist;
            float p2y = midY + tangY * s.burstSwingDist;

            float bT = mapBurstTimeCurve(localU);
            swirledOffX = evalCubicBezier(p0x, p1x, p2x, targetOffX, bT);
            swirledOffY = evalCubicBezier(p0y, p1y, p2y, targetOffY, bT);

            float spinRemain = 1.0F - TerminusShardField.smoothstep(0.0F, 0.92F, localU);
            burstRotDelta = spinRemain * spinRemain * s.burstTumbleRad;
            settleTextVis = TerminusShardField.smoothstep(0.60F, 0.93F, localU);

            float trailWin = s.kind == TerminusShardField.ShardKind.MICRO ? 0.165F : 0.140F;
            float prevU = Math.max(0.0F, localU - 0.025F);
            float prevBT = mapBurstTimeCurve(prevU);
            float prevOx = evalCubicBezier(p0x, p1x, p2x, targetOffX, prevBT);
            float prevOy = evalCubicBezier(p0y, p1y, p2y, targetOffY, prevBT);
            float stepDist = Mth.sqrt((swirledOffX - prevOx) * (swirledOffX - prevOx) + (swirledOffY - prevOy) * (swirledOffY - prevOy));
            float speedNorm = Mth.clamp(stepDist / 16.0F, 0.0F, 1.0F);
            float fadeTail = TerminusShardField.smoothstep(0.01F, 0.09F, localU) * (1.0F - TerminusShardField.smoothstep(0.76F, 0.99F, localU));
            meteorGlow = Mth.clamp(speedNorm * 1.15F * fadeTail, 0.0F, 1.0F);
            if (meteorGlow > 0.02F) {
               s.trailCount = TerminusShardField.TRAIL_SAMPLES;
               s.meteorIntensity = meteorGlow;
               for (int k = 0; k < TerminusShardField.TRAIL_SAMPLES; k++) {
                  float frac = (float)k / (TerminusShardField.TRAIL_SAMPLES - 1);
                  float sampleU = Math.max(0.0F, localU - frac * trailWin);
                  float sampleBT = mapBurstTimeCurve(sampleU);
                  s.trailX[k] = evalCubicBezier(p0x, p1x, p2x, targetOffX, sampleBT);
                  s.trailY[k] = evalCubicBezier(p0y, p1y, p2y, targetOffY, sampleBT);
               }
            }
         }

         // 3. 360° 观星离心散华
         float centX = 0.0F;
         float centY = 0.0F;
         float centRot = 0.0F;
         if (centrifugal > 0.002F) {
            float c2 = centrifugal * centrifugal;
            float sLen = Math.max(1.0F, Mth.sqrt(swirledOffX * swirledOffX + swirledOffY * swirledOffY));
            float dirX = swirledOffX / sLen;
            float dirY = swirledOffY / sLen;
            float tangX = -dirY;
            float tangY = dirX;
            float radialKick = (f.lastRadius * 1.45F + s.kaleidoSeed * 90.0F) * c2;
            float tangKick = (f.lastRadius * 0.65F) * c2 * (s.defaultFront ? 1.0F : -1.0F);
            centX = dirX * radialKick + tangX * tangKick;
            centY = dirY * radialKick + tangY * tangKick;
            centRot = c2 * (s.kind == TerminusShardField.ShardKind.CORE ? 0.35F : 1.45F) * (s.kaleidoSeed > 0.5F ? 1.0F : -1.0F);
         }

         // 4. 3D 视差偏移 + LORE/MICRO 对核心文字与 LORE 彼此之间的柔性避让 + 屏幕边界保护
         float depthParallax = s.defaultFront ? 6.5F : -3.2F;
         if (s.kind == TerminusShardField.ShardKind.MICRO) {
            depthParallax *= 1.45F;
         }
         float px = centerX + swirledOffX + centX + parX * depthParallax;
         float py = centerY + swirledOffY + centY + parY * depthParallax;

         float coreOverlapFade = 1.0F;
         if (s.kind != TerminusShardField.ShardKind.CORE && localU > 0.72F && s.focusWeight < 0.25F && centrifugal < 0.15F) {
            // 4a. 避让 CORE 核心主字
            for (int ci = 0; ci < f.coreCount; ci++) {
               TerminusShardField.Shard c = f.shards[ci];
               if (!c.active) {
                  continue;
               }
               float cPadX = (c.boxW * 0.5F) + (s.kind == TerminusShardField.ShardKind.LORE ? (s.boxW * 0.46F + 10.0F) : 10.0F);
               float cPadY = (c.boxH * 0.5F) + (s.kind == TerminusShardField.ShardKind.LORE ? (s.boxH * 0.54F + 8.0F) : 8.0F);
               float odx = px - c.curX;
               float ody = py - c.curY;
               if (Math.abs(odx) < cPadX && Math.abs(ody) < cPadY) {
                  if (s.kind == TerminusShardField.ShardKind.LORE) {
                     float rxDir = px - centerX;
                     float ryDir = py - centerY;
                     float rLen = Math.max(1.0F, Mth.sqrt(rxDir * rxDir + ryDir * ryDir));
                     float pen = Math.min(cPadX - Math.abs(odx), cPadY - Math.abs(ody));
                     px += (rxDir / rLen) * (pen * 0.92F + 7.0F);
                     py += (ryDir / rLen) * (pen * 0.92F + 7.0F);
                     coreOverlapFade = Math.min(coreOverlapFade, 0.56F);
                  } else {
                     coreOverlapFade = Math.min(coreOverlapFade, 0.14F);
                  }
               }
            }
            // 4b. LORE 铭文碎镜互避（根治截图顶部“归墟余响 / 亡灵杀手”叠字！）
            if (s.kind == TerminusShardField.ShardKind.LORE) {
               float targetRepX = 0.0F;
               float targetRepY = 0.0F;
               for (int li = f.coreCount; li < i; li++) {
                  TerminusShardField.Shard other = f.shards[li];
                  if (!other.active) {
                     continue;
                  }
                  float minDx = (s.boxW + other.boxW) * 0.48F + 10.0F;
                  float minDy = (s.boxH + other.boxH) * 0.55F + 8.0F;
                  float ldx = (px + s.loreRepelX) - other.curX;
                  float ldy = (py + s.loreRepelY) - other.curY;
                  float ovX = minDx - Math.abs(ldx);
                  float ovY = minDy - Math.abs(ldy);
                  if (ovX > 0.0F && ovY > 0.0F) {
                     if (ovX < ovY) {
                        targetRepX += (ldx >= 0.0F ? 1.0F : -1.0F) * (ovX + 3.0F);
                     } else {
                        targetRepY += (ldy >= 0.0F ? 1.0F : -1.0F) * (ovY + 3.0F);
                     }
                  }
               }
               float repK = 1.0F - (float)Math.exp(-dt * 8.5F);
               s.loreRepelX = Mth.lerp(repK, s.loreRepelX, Mth.clamp(targetRepX, -42.0F, 42.0F));
               s.loreRepelY = Mth.lerp(repK, s.loreRepelY, Mth.clamp(targetRepY, -36.0F, 36.0F));
               px += s.loreRepelX;
               py += s.loreRepelY;

               // 4c. 屏幕安全软边界（防止右侧“经验修补 / 抢夺”贴边被裁断）
               float halfW = s.boxW * 0.52F + marginX;
               float halfH = s.boxH * 0.58F + marginY;
               px = Mth.clamp(px, halfW, Math.max(halfW, f.lastScreenW - halfW));
               py = Mth.clamp(py, halfH, Math.max(halfH, f.lastScreenH - halfH));
            }
         } else if (s.kind == TerminusShardField.ShardKind.LORE) {
            s.loreRepelX *= dampMed;
            s.loreRepelY *= dampMed;
         }

         // 5. 外环方位角（GL Y-up 约定）→ 彗星点亮 & 单击脉冲多米诺震颤
         float angGl = (float)Math.atan2(-(py - centerY), px - centerX);
         s.polarAngle = angGl;

         float cometBoost = 0.0F;
         if (inter.stickyEnabled() && !pinned) {
            float cwFrac = TerminusShardField.fract((float)Math.PI - angGl, Mth.TWO_PI);
            if (pinProg >= cwFrac && prevPin < cwFrac && pinProg > 0.015F) {
               s.cometFlash = 1.0F;
            }
            float dComet = Math.abs(TerminusShardField.wrapAngleRad(angGl - cometAngleGl));
            cometBoost = (float)Math.exp(-(dComet * dComet) * 14.0) * (pinProg > 0.02F ? 0.85F : 0.0F);
         }
         s.cometFlash *= dampMed;

         if (pulseRunning) {
            float dP1 = Math.abs(TerminusShardField.wrapAngleRad(angGl - (pulseOrig + pulseTravel)));
            float dP2 = Math.abs(TerminusShardField.wrapAngleRad(angGl - (pulseOrig - pulseTravel)));
            float wave = (float)Math.exp(-(dP1 * dP1) * 28.0) + (float)Math.exp(-(dP2 * dP2) * 28.0);
            float env = TerminusShardField.smoothstep(0.0F, 0.08F, pulseAge) * (1.0F - TerminusShardField.smoothstep(0.65F, 1.0F, pulseAge));
            float kick = wave * env;
            if (kick > s.pulseKick) {
               s.pulseKick = Mth.clamp(kick, 0.0F, 1.4F);
            }
         }
         s.pulseKick *= dampFast;

         float pulseOffX = Mth.cos(angGl) * (s.pulseKick * (s.kind == TerminusShardField.ShardKind.MICRO ? 9.5F : 4.2F));
         float pulseOffY = -Mth.sin(angGl) * (s.pulseKick * (s.kind == TerminusShardField.ShardKind.MICRO ? 9.5F : 4.2F));

         // 6. 光标引力拨动微镜星火波
         float targetPushX = 0.0F;
         float targetPushY = 0.0F;
         float targetTiltX = 0.0F;
         float targetTiltY = 0.0F;
         if (interactiveReady && s.kind == TerminusShardField.ShardKind.MICRO) {
            float cdx = px - mouseGuiX;
            float cdy = py - mouseGuiY;
            float cd2 = cdx * cdx + cdy * cdy;
            float maxR = 96.0F;
            if (cd2 > 1.0F && cd2 < maxR * maxR) {
               float cd = Mth.sqrt(cd2);
               float fall = 1.0F - cd / maxR;
               float fall2 = fall * fall;
               float invD = 1.0F / cd;
               targetPushX = (cdx * invD * 0.78F - cdy * invD * 0.45F) * (18.0F * fall2);
               targetPushY = (cdy * invD * 0.78F + cdx * invD * 0.45F) * (18.0F * fall2);
               targetTiltX = cdx * invD * (0.68F * fall);
               targetTiltY = -cdy * invD * (0.68F * fall);
            }
         }
         float pushK = 1.0F - (float)Math.exp(-dt * 9.5);
         s.cursorPushX = Mth.lerp(pushK, s.cursorPushX, targetPushX);
         s.cursorPushY = Mth.lerp(pushK, s.cursorPushY, targetPushY);
         s.cursorTiltX = Mth.lerp(pushK, s.cursorTiltX, targetTiltX);
         s.cursorTiltY = Mth.lerp(pushK, s.cursorTiltY, targetTiltY);

         // 7. 7 种法则点击演出对碎镜群的实时物理冲击
         float lawOffX = 0.0F;
         float lawOffY = 0.0F;
         float lawRot = 0.0F;
         float lawFlash = 0.0F;
         if (lawCode > 0 && lawInten > 0.005F) {
            float env = Mth.sin(lawProg * (float)Math.PI) * lawInten;
            if (lawCode == 1) {
               if (TerminusResonanceField.INSTANCE.partition().active) {
                  // T1.6-F 真实拓扑分区已接管板块刚体错位与重组，避免旧随机爆散叠加破坏几何断口对齐
                  lawFlash = TerminusResonanceField.INSTANCE.partition().seamGlow * 0.45F
                     + TerminusResonanceField.INSTANCE.partition().snapFlash * 0.72F;
               } else {
                  float burst = TerminusShardField.smoothstep(0.28F, 0.44F, lawProg) * (1.0F - TerminusShardField.smoothstep(0.68F, 1.0F, lawProg)) * lawInten;
                  float outDist = (26.0F + s.kaleidoSeed * 34.0F) * burst;
                  lawOffX = Mth.cos(angGl) * outDist;
                  lawOffY = -Mth.sin(angGl) * outDist;
                  lawRot = (s.kaleidoSeed - 0.5F) * 1.4F * burst;
                  lawFlash = burst * 0.85F;
               }
            } else if (lawCode == 2) {
               float split = TerminusShardField.smoothstep(0.14F, 0.34F, lawProg) * (1.0F - TerminusShardField.smoothstep(0.72F, 0.92F, lawProg)) * lawInten;
               float side = ((px - centerX) * lawCutDirY - (py - centerY) * lawCutDirX) >= 0.0F ? 1.0F : -1.0F;
               lawOffX = lawCutDirX * side * 24.0F * split;
               lawOffY = lawCutDirY * side * 24.0F * split;
               lawFlash = (float)Math.exp(-Math.abs(lawProg - 0.76F) * 20.0) * lawInten;
            } else if (lawCode == 3) {
               float dxL = px - lawOriginX;
               float dyL = py - lawOriginY;
               float twist = 0.65F * env / (Mth.sqrt(dxL * dxL + dyL * dyL) / Math.max(f.lastRadius, 80.0F) + 0.55F);
               float ct = Mth.cos(twist);
               float st = Mth.sin(twist);
               float nxL = dxL * ct - dyL * st;
               float nyL = dxL * st + dyL * ct;
               lawOffX = (nxL * (1.0F - 0.18F * env) - dxL);
               lawOffY = (nyL * (1.0F - 0.18F * env) - dyL);
               lawRot = twist * 0.65F;
               lawFlash = env * 0.55F;
            } else if (lawCode == 6 && s.kind == TerminusShardField.ShardKind.MICRO) {
               TerminusResonanceField.PhantomVolley volley = TerminusResonanceField.INSTANCE.phantomVolley();
               if (volley.active && volley.emergedFromTimeWindow) {
                  // T1.6-F 「因果坍缩 × 幻影审判」门扉齐射模式：真正的 48 枚飞刃由 Ψ-0k 裂隙口破门而出，外围微镜仅作高频共振轻颤
                  float gatePulse = TerminusShardField.smoothstep(0.05F, 0.25F, lawProg) * (1.0F - TerminusShardField.smoothstep(0.75F, 1.0F, lawProg)) * lawInten;
                  float portalGuiX = centerX + volley.primaryOriginNormX * f.lastRadius;
                  float portalGuiY = centerY - volley.primaryOriginNormY * f.lastRadius;
                  float toPortalAng = (float)Math.atan2(portalGuiY - py, portalGuiX - px);
                  targetRot = Mth.lerp(gatePulse * 0.55F, targetRot, toPortalAng);
                  lawFlash = gatePulse * 0.52F;
               } else {
                  float aimEnv = TerminusShardField.smoothstep(0.08F, 0.28F, lawProg) * (1.0F - TerminusShardField.smoothstep(0.78F, 1.0F, lawProg)) * lawInten;
                  float strike = TerminusShardField.smoothstep(0.42F, 0.58F, lawProg) * (1.0F - TerminusShardField.smoothstep(0.68F, 0.95F, lawProg)) * lawInten;
                  float toCenterAng = (float)Math.atan2(centerY - py, centerX - px);
                  targetRot = Mth.lerp(aimEnv, targetRot, toCenterAng);
                  lawOffX = Mth.cos(toCenterAng) * (strike * f.lastRadius * 0.55F);
                  lawOffY = Mth.sin(toCenterAng) * (strike * f.lastRadius * 0.55F);
                  lawFlash = (aimEnv * 0.45F + strike * 0.95F);
               }
            } else {
               lawOffX = Mth.cos(angGl) * (env * 8.0F);
               lawOffY = -Mth.sin(angGl) * (env * 8.0F);
               lawFlash = env * 0.50F;
            }
         }

         // 7b. T1.6-D 持久化空间断口与裂界涡眼对外围微镜（MICRO）的实时物理错位与螺旋牵引（纯享观星时严格为 0）
         float causalMicroOffX = 0.0F;
         float causalMicroOffY = 0.0F;
         float causalMicroRot = 0.0F;
         float causalMicroFlash = 0.0F;
         if (s.kind == TerminusShardField.ShardKind.MICRO && localU > 0.78F && TerminusCausalField.INSTANCE.hasAnyVisualFeature()) {
            float causalVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
            if (causalVis > 0.01F) {
               TerminusCausalField.INSTANCE.sampleMicroFieldResponse(
                  px, py, centerX, centerY, f.lastRadius, causalVis, this.causalMicroScratch
               );
               causalMicroOffX = this.causalMicroScratch[0];
               causalMicroOffY = this.causalMicroScratch[1];
               causalMicroRot = this.causalMicroScratch[2];
               causalMicroFlash = this.causalMicroScratch[3];
            }
         }

         s.curX = px + pulseOffX + s.cursorPushX + lawOffX + causalMicroOffX;
         s.curY = py + pulseOffY + s.cursorPushY + lawOffY + causalMicroOffY;
         s.curRotRad = targetRot + burstRotDelta + centRot + lawRot + causalMicroRot;

         if (s.trailCount > 0) {
            float shiftX = s.curX - swirledOffX;
            float shiftY = s.curY - swirledOffY;
            for (int k = 0; k < s.trailCount; k++) {
               s.trailX[k] += shiftX;
               s.trailY[k] += shiftY;
            }
         }

         float birthScale;
         if (s.kind == TerminusShardField.ShardKind.CORE) {
            birthScale = 0.16F + 0.20F * TerminusShardField.smoothstep(0.0F, 0.35F, localU) + 0.64F * TerminusShardField.smoothstep(0.48F, 0.88F, localU);
         } else if (s.kind == TerminusShardField.ShardKind.LORE) {
            birthScale = 0.22F + 0.22F * TerminusShardField.smoothstep(0.0F, 0.35F, localU) + 0.56F * TerminusShardField.smoothstep(0.52F, 0.90F, localU);
         } else {
            birthScale = 0.26F + 0.74F * TerminusShardField.smoothstep(0.0F, 0.22F, localU);
         }
         float focusScale = 1.0F + Math.max(s.focusWeight, s.poemArcWeight) * (s.kind == TerminusShardField.ShardKind.LORE ? (s.poemArcWeight > 0.2F ? 0.11F : 0.15F) : 0.055F);
         s.curScale = birthScale * focusScale * (1.0F - centrifugal * 0.35F);

         // 缓存运动学中段参数，待物理引擎（自由悬浮/刚体碰撞/黑洞吞噬）完成后再统一求 3D 压按弹簧与投影！
         f.hoveredCoreFlags[i] = isHoveredCore;
         f.localUFlags[i] = localU;
         f.burstRotFlags[i] = burstRotDelta;
         f.meteorGlowFlags[i] = meteorGlow;

         float depthDim = (hasAnyCoreHover && s.kind == TerminusShardField.ShardKind.CORE && !isHoveredCore && !isLinkedSe) ? 0.76F : 1.0F;
         // 阅读某句诗句短弧时，非同句 LORE 碎镜柔退让出清爽画布，不干扰主读字体验
         if (f.activePoemPresence > 0.03F && s.kind == TerminusShardField.ShardKind.LORE && s.poemArcWeight < 0.15F && !s.dragged) {
            depthDim *= Mth.lerp(f.activePoemPresence, 1.0F, 0.44F);
         }
         float lockGlow = inter.pinFlash() * 0.75F;
         s.impactFlash *= dampFast;
         float finalVerseBreath = 0.0F;
         if (s.isFinalVerse() && s.swallowPhase == TerminusShardField.SwallowPhase.NORMAL) {
            float pulse = 0.5F + 0.5F * Mth.sin(timeSec * 1.65F + s.floatPhase);
            finalVerseBreath = TerminusPoemDirector.INSTANCE.isFinalVerseMutated()
               ? (0.28F + 0.16F * pulse)
               : (0.10F + 0.10F * pulse);
         }
         float harmonicSeSheen = 0.0F;
         if (s.role == TerminusShardField.CoreRole.SE && s.swallowPhase == TerminusShardField.SwallowPhase.NORMAL) {
            float harmBlend = TerminusResonanceField.INSTANCE.harmonicRevealBlend();
            if (harmBlend > 0.02F) {
               harmonicSeSheen = 0.18F * harmBlend * (0.62F + 0.38F * Mth.sin(timeSec * 2.2F + s.floatPhase));
            }
         }
         s.highlightEnergy = Mth.clamp(
            Math.max(s.focusWeight, s.poemArcWeight * 0.92F) * 0.95F + meteorGlow * 0.92F + s.cometFlash * 0.85F + cometBoost * 0.55F
               + s.pulseKick * 0.78F + lockGlow + lawFlash + causalMicroFlash + s.impactFlash + finalVerseBreath + harmonicSeSheen,
            0.0F, 1.0F
         );

         float chargeVis = 1.0F;
         if (inter.stickyEnabled() && !pinned) {
            float cwFrac = TerminusShardField.fract((float)Math.PI - angGl, Mth.TWO_PI);
            float lit = TerminusShardField.smoothstep(cwFrac - 0.04F, cwFrac + 0.02F, pinProg);
            chargeVis = s.kind == TerminusShardField.ShardKind.CORE ? Mth.lerp(lit, 0.84F, 1.0F)
               : (s.kind == TerminusShardField.ShardKind.LORE ? Mth.lerp(lit, 0.58F, 0.95F) : Mth.lerp(lit, 0.42F, 1.0F));
         }
         float effectiveOverlapFade = s.poemArcWeight > 0.15F ? Mth.lerp(s.poemArcWeight, coreOverlapFade, 1.0F) : coreOverlapFade;
         float baseAlpha = s.kind == TerminusShardField.ShardKind.CORE ? 0.98F
            : (s.kind == TerminusShardField.ShardKind.LORE ? Mth.lerp(Math.max(s.focusWeight, s.poemArcWeight), s.isFinalVerse() ? 0.84F : 0.74F, 1.0F) : (0.52F + 0.36F * s.kaleidoSeed));
         float deployAlpha = TerminusShardField.smoothstep(0.0F, 0.10F, localU);
         s.shardAlpha = Mth.clamp(baseAlpha * deployAlpha * (1.0F - centrifugal * 0.96F) * chargeVis * depthDim * effectiveOverlapFade, 0.0F, 1.0F);
         s.textAlpha = Mth.clamp(s.shardAlpha * settleTextVis, 0.0F, 1.0F);

         s.effectiveFront = (s.kind == TerminusShardField.ShardKind.LORE)
            ? (s.focusWeight > 0.15F || s.poemArcWeight > 0.12F || s.dragged || s.freeMode)
            : (s.defaultFront || s.focusWeight > 0.18F || isHoveredCore || isLinkedSe || s.dragged);
      }

      // 8. 步进 2.5D 自由太空悬浮、拖拽追随、SAT 刚体碰撞、破冰尾波、外环电弧与黑洞事件视界潮汐吞噬！
      TerminusTooltipFeedbackSink safeSink = sink != null ? sink : TerminusTooltipFeedbackSink.NOOP;
      f.physics.stepPostKinematics(f, dt, timeSec, mouseGuiX, mouseGuiY, inter, safeSink);

      // 8b. T1.6-C 前三句短弧顺序排开融合（在物理步进之后执行，既让星轨与自由态分句优雅排开，又绝不篡改玩家自由摆布坐标）
      for (int i = f.coreCount; i < f.coreCount + f.loreCount; i++) {
         TerminusShardField.Shard s = f.shards[i];
         if (!s.active || !s.isPoemVerse()) {
            continue;
         }
         if (s.dragged || s.reassembling || s.swallowPhase != TerminusShardField.SwallowPhase.NORMAL || f.localUFlags[i] < 0.78F) {
            s.poemArcWeight = 0.0F;
            s.poemArcPosInit = false;
            continue;
         }
         if (s.poemArcWeight > 0.003F) {
            if (!s.poemArcPosInit) {
               s.poemArcCurX = s.curX;
               s.poemArcCurY = s.curY;
               s.poemArcPosInit = true;
            }
            float followK = 1.0F - (float)Math.exp(-dt * 12.5);
            s.poemArcCurX = Mth.lerp(followK, s.poemArcCurX, s.poemArcTargetX);
            s.poemArcCurY = Mth.lerp(followK, s.poemArcCurY, s.poemArcTargetY);
            float ease = TerminusShardField.smoothstep(0.0F, 1.0F, s.poemArcWeight);
            s.curX = Mth.lerp(ease, s.curX, s.poemArcCurX);
            s.curY = Mth.lerp(ease, s.curY, s.poemArcCurY);
            s.curRotRad = Mth.lerp(ease, s.curRotRad, 0.0F);
            s.effectiveFront = true;
            s.shardAlpha = Math.max(s.shardAlpha, ease * (1.0F - centrifugal * 0.96F));
            s.textAlpha = Math.max(s.textAlpha, s.shardAlpha);
         } else {
            s.poemArcPosInit = false;
         }
      }

      // 8c. T1.6-F SA「空间破碎」拓扑板块刚体错位同步（在物理步进后作临时渲染偏移，绝不污染 freeOffX/Y，重组归零零残留！）
      if (TerminusResonanceField.INSTANCE.partition().active
         && TerminusResonanceField.INSTANCE.partition().plateSplitMix > 0.002F) {
         float partVis = TerminusCausalVfxRenderer.evalFieldVisibilityAlpha(inter);
         if (partVis > 0.01F) {
            for (int i = 0; i < f.activeCount; i++) {
               TerminusShardField.Shard s = f.shards[i];
               if (!s.active || s.dragged || s.reassembling || s.swallowPhase != TerminusShardField.SwallowPhase.NORMAL || f.localUFlags[i] < 0.78F) {
                  continue;
               }
               TerminusResonanceField.INSTANCE.sampleShardPartitionOffset(
                  s.curX, s.curY, centerX, centerY, f.lastRadius, partVis, this.partitionScratch
               );
               s.curX += this.partitionScratch[0];
               s.curY += this.partitionScratch[1];
               s.curRotRad += this.partitionScratch[2];
            }
         }
      }

      return interactiveReady;
   }

   private static float mapBurstTimeCurve(float u) {
      float x = Mth.clamp(u, 0.0F, 1.0F);
      float inv = 1.0F - x;
      return 1.0F - inv * inv * inv * (1.0F + 0.35F * x);
   }

   private static float evalCubicBezier(float p0, float p1, float p2, float p3, float t) {
      float omt = 1.0F - t;
      float omt2 = omt * omt;
      float t2 = t * t;
      return omt2 * omt * p0 + 3.0F * omt2 * t * p1 + 3.0F * omt * t2 * p2 + t2 * t * p3;
   }
}
