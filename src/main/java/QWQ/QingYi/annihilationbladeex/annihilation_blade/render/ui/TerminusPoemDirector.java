package QWQ.QingYi.annihilationbladeex.annihilation_blade.render.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * 交互式黑洞碎镜 Tooltip · 诗句联动、终章吞噬改字与闭幕落句导演中枢。
 * <p>
 * 职责严格单一且与物理/着色器共享同一数学真源：
 * <ol>
 *   <li><b>四语言结构化诗句资产</b>：以稳定的 {@code (poemLine, clauseIndex, LoreCategory)} 驱动四语言排版，
 *       彻底脱离下标或中文标点硬切，并保留原 {@code item.annihilationbladeex.desc.line1..4} 零改动；</li>
 *   <li><b>前三句短弧顺序排开几何求解</b>：保证从左到右自然阅读顺序、中央黑洞事件视界零遮挡、低分辨率与最长英文文本零截断；</li>
 *   <li><b>终章「执此刃者 → 无需胜利」静默吞噬与蚀刻改字状态机</b>：会话级持久保持（R 重聚/蓝图/观星/切语言均不丢失，关闭会话重置）；</li>
 *   <li><b>E 键 2.95s 五幕电影闭幕时间轴</b>：全吸（0~0.74s）→ 坍缩（0.74~1.30s）→ 停顿与细刃（1.30~1.55s）→
 *       扫刃落句（1.55~2.65s）→ 收锋熄灭（2.65~2.95s）。</li>
 * </ol>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusPoemDirector {
   public static final TerminusPoemDirector INSTANCE = new TerminusPoemDirector();

   /** E 键闭幕五幕总时长（秒）。 */
   public static final float DISMISS_TOTAL_SEC = 2.95F;
   public static final float DISMISS_ABSORB_END_SEC = 0.74F;
   public static final float DISMISS_ABSORB_BURST_SEC = 0.68F;
   public static final float DISMISS_COLLAPSE_END_SEC = 1.30F;
   public static final float DISMISS_PAUSE_END_SEC = 1.55F;
   public static final float DISMISS_QUOTE_END_SEC = 2.65F;

   /** 前三句诗行数量（0, 1, 2）；第 4 句（line=3）为终章孤片。 */
   public static final int DRIFTING_POEM_LINE_COUNT = 3;
   public static final int FINAL_VERSE_LINE_INDEX = 3;

   /** 终章碎镜专用着色器色码（命中 ab_tooltip_shards 暗金因果黑金通道）。 */
   public static final float FINAL_VERSE_TINT_INITIAL = 0.80F;
   public static final float FINAL_VERSE_TINT_MUTATED = 0.85F;

   private static final String[][] DRIFTING_POEM_KEYS = new String[][]{
      {"item.annihilationbladeex.terminus.poem.line1.c1", "item.annihilationbladeex.terminus.poem.line1.c2"},
      {"item.annihilationbladeex.terminus.poem.line2.c1", "item.annihilationbladeex.terminus.poem.line2.c2"},
      {"item.annihilationbladeex.terminus.poem.line3.c1", "item.annihilationbladeex.terminus.poem.line3.c2", "item.annihilationbladeex.terminus.poem.line3.c3"}
   };

   private static final String KEY_FINAL_INITIAL = "item.annihilationbladeex.terminus.poem.line4.initial";
   private static final String KEY_FINAL_MUTATED = "item.annihilationbladeex.terminus.poem.line4.mutated";
   private static final String KEY_WHISPER_INITIAL = "item.annihilationbladeex.terminus.poem.line4.whisper_initial";
   private static final String KEY_WHISPER_MUTATED = "item.annihilationbladeex.terminus.poem.line4.whisper_mutated";
   private static final String KEY_CLOSING_QUOTE = "item.annihilationbladeex.terminus.poem.line4.closing";
   private static final String KEY_CLOSING_PRELUDE = "item.annihilationbladeex.terminus.poem.line4.closing_prelude";

   /** 单条结构化诗句分句定义。 */
   public record PoemClauseEntry(
      int poemLine,
      int clauseIndex,
      int totalClauses,
      boolean finalVerse,
      String initialText,
      String mutatedText
   ) {
      public String textForState(boolean mutated) {
         return (this.finalVerse && mutated) ? this.mutatedText : this.initialText;
      }
   }

   /** E 键闭幕任意时刻的精确视觉参数快照（0-GC 计算接口供控制器、着色器、文字与单元测试共享）。 */
   public record ClosingSnapshot(
      boolean active,
      float timeSec,
      float progressNorm,
      float absorbPhase,
      float ringAlphaScale,
      float blackHoleScale,
      float blackHoleOpacity,
      float darkVeilAlpha,
      float pinpointIntensity,
      float bladeExtent,
      float bladeSweepPos,
      float quoteAlpha,
      float quoteRevealFraction,
      float preludeAlpha,
      float goldEchoWeight,
      float masterAlpha,
      float bladeSwallowPhase
   ) {
      public static final ClosingSnapshot INACTIVE = new ClosingSnapshot(
         false, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F,
         0.0F, 0.0F, 0.0F, -0.2F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F
      );
   }

   // 四语言解析缓存（仅语言变化时重建，常规帧 0 分配）
   private String cachedLang = "";
   private List<PoemClauseEntry> cachedEntries = List.of();
   private String cachedWhisperInitial = "";
   private String cachedWhisperMutated = "";
   private String cachedClosingQuote = "";
   private String cachedClosingPrelude = "";

   // 会话级终章彩蛋状态（R 重聚/蓝图/观星/切语言保持；会话彻底结束或新会话重置）
   private boolean finalVerseMutated;
   private boolean pendingMutationOnEject;
   private float etchSweepProgress;
   private boolean etchSweepActive;
   private float hushEnvelope;
   private float hushTimerSec;
   private float finalWhisperHoverSec;
   private float finalWhisperAlpha;
   private boolean closingUsedMutatedEcho;

   // 调试预览循环覆盖（/terminus debug test tooltip poem|dismiss）
   private float debugEtchOverride = -1.0F;
   private boolean debugMutatedOverride;

   private TerminusPoemDirector() {
   }

   /** 开启全新 Tooltip 会话时复位终章彩蛋状态（保持同会话内 R 重聚/蓝图/观星/切语言不丢态）。 */
   public void resetSession() {
      this.finalVerseMutated = false;
      this.pendingMutationOnEject = false;
      this.etchSweepProgress = 0.0F;
      this.etchSweepActive = false;
      this.hushEnvelope = 0.0F;
      this.hushTimerSec = 0.0F;
      this.finalWhisperHoverSec = 0.0F;
      this.finalWhisperAlpha = 0.0F;
      this.closingUsedMutatedEcho = false;
   }

   /** 清除临时悬停与瞬态视觉余韵，保留本轮会话已经改写的「无需胜利」状态（供 R 重聚 / 观星等复用）。 */
   public void clearTransientVisualsKeepMutation() {
      this.finalWhisperHoverSec = 0.0F;
      this.finalWhisperAlpha = 0.0F;
      this.hushEnvelope = 0.0F;
      this.hushTimerSec = 0.0F;
   }

   public boolean isFinalVerseMutated() {
      return this.debugEtchOverride >= 0.0F ? this.debugMutatedOverride : this.finalVerseMutated;
   }

   public boolean isEtchSweepActive() {
      return this.debugEtchOverride >= 0.0F || this.etchSweepActive;
   }

   public float etchSweepProgress() {
      return this.debugEtchOverride >= 0.0F ? this.debugEtchOverride : this.etchSweepProgress;
   }

   /** 宇宙屏息暗凝包络（0..1，吞噬「执此刃者」时令黑洞短暂沉静屏息）。 */
   public float hushEnvelope() {
      return this.hushEnvelope;
   }

   /** 常规悬停「执此刃者」时身侧星尘补全微影的透明度（0..1）。 */
   public float finalWhisperAlpha() {
      return this.finalWhisperAlpha;
   }

   /** 记录进入 E 闭幕瞬间本轮是否已完成「无需胜利」改字，用于闭幕落句的暗金细刃呼应。 */
   public void snapshotClosingEchoState() {
      this.closingUsedMutatedEcho = this.finalVerseMutated;
   }

   public boolean closingUsedMutatedEcho() {
      return this.closingUsedMutatedEcho;
   }

   /** 设置或清除调试预览覆盖（负值表示关闭覆盖）。 */
   public void setDebugOverride(float etchProgress, boolean mutated) {
      this.debugEtchOverride = etchProgress;
      this.debugMutatedOverride = mutated;
   }

   /** 当「执此刃者 / 无需胜利」碎镜被黑洞视界静默吞噬时调用。 */
   public void onFinalVerseSwallowed() {
      this.pendingMutationOnEject = true;
      this.hushTimerSec = 1.25F;
      this.hushEnvelope = 1.0F;
      this.finalWhisperHoverSec = 0.0F;
      this.finalWhisperAlpha = 0.0F;
   }

   /** 当「执此刃者 / 无需胜利」碎镜自黑洞对侧滑出时启动蚀刻改字扫线。 */
   public void onFinalVerseEjectStarted() {
      if (this.pendingMutationOnEject) {
         this.pendingMutationOnEject = false;
         this.etchSweepActive = true;
         this.etchSweepProgress = 0.0F;
      }
   }

   /**
    * 随对侧滑出归位进度推进蚀刻改字扫线：
    * 扫线横过中点（{@code 0.50}）瞬间将实体刻字改写为「无需胜利」，确保玩家亲眼看见刃光拂过完成改字。
    */
   public void advanceEjectEtchSweep(float ejectNormalizedU, TerminusShardField.Shard finalShard) {
      if (!this.etchSweepActive) {
         return;
      }
      float sweep = smoothstep(0.32F, 0.90F, ejectNormalizedU);
      this.etchSweepProgress = sweep;
      if (sweep >= 0.48F && !this.finalVerseMutated) {
         this.finalVerseMutated = true;
         this.applyCurrentFinalVerseText(finalShard);
      } else if (this.finalVerseMutated) {
         this.applyCurrentFinalVerseText(finalShard);
      }
      if (ejectNormalizedU >= 0.96F) {
         this.etchSweepActive = false;
         this.etchSweepProgress = 0.0F;
      }
   }

   /** 强制完成尚未走完的挂起改字（例如对侧归位中途按 R 重聚或切语言）。 */
   public void finalizePendingMutationIfNeeded() {
      if (this.pendingMutationOnEject || this.etchSweepActive) {
         this.pendingMutationOnEject = false;
         this.etchSweepActive = false;
         this.etchSweepProgress = 0.0F;
         this.finalVerseMutated = true;
      }
   }

   /** 将当前语言与改字状态对应的文本同步写入终章碎镜。 */
   public void applyCurrentFinalVerseText(TerminusShardField.Shard finalShard) {
      if (finalShard == null || !finalShard.isFinalVerse()) {
         return;
      }
      this.ensureLanguageCache();
      for (PoemClauseEntry entry : this.cachedEntries) {
         if (entry.finalVerse()) {
            boolean mutated = this.isFinalVerseMutated();
            finalShard.primaryText = entry.textForState(mutated);
            finalShard.secondaryText = entry.initialText();
            finalShard.tintCode = mutated ? FINAL_VERSE_TINT_MUTATED : FINAL_VERSE_TINT_INITIAL;
            break;
         }
      }
   }

   /** 每帧推进静默屏息包络与常规悬停补全微影。 */
   public void stepAmbient(float dt, boolean finalVerseHoveredAndReady) {
      if (this.hushTimerSec > 0.0F) {
         this.hushTimerSec = Math.max(0.0F, this.hushTimerSec - dt);
         float t = this.hushTimerSec / 1.25F;
         // 快入缓出：吞入瞬间迅速屏息，随后伴随对侧滑出优雅回涌
         this.hushEnvelope = smoothstep(0.0F, 0.72F, t) * (0.35F + 0.65F * t);
      } else {
         this.hushEnvelope = 0.0F;
      }

      if (finalVerseHoveredAndReady) {
         this.finalWhisperHoverSec = Math.min(2.0F, this.finalWhisperHoverSec + dt);
         float target = smoothstep(0.16F, 0.56F, this.finalWhisperHoverSec);
         float k = 1.0F - (float)Math.exp(-dt * 8.5);
         this.finalWhisperAlpha = Mth.lerp(k, this.finalWhisperAlpha, target);
      } else {
         this.finalWhisperHoverSec = 0.0F;
         float k = 1.0F - (float)Math.exp(-dt * 10.5);
         this.finalWhisperAlpha = Mth.lerp(k, this.finalWhisperAlpha, 0.0F);
         if (this.finalWhisperAlpha < 0.004F) {
            this.finalWhisperAlpha = 0.0F;
         }
      }
   }

   /** 获取当前语言的全部结构化诗句分句（含前三句 7 片 + 第 4 句终章 1 片，共 8 片）。 */
   public List<PoemClauseEntry> poemEntries() {
      this.ensureLanguageCache();
      return this.cachedEntries;
   }

   public String currentWhisperText() {
      this.ensureLanguageCache();
      return this.isFinalVerseMutated() ? this.cachedWhisperMutated : this.cachedWhisperInitial;
   }

   public String closingQuoteText() {
      this.ensureLanguageCache();
      return this.cachedClosingQuote;
   }

   public String closingPreludeText() {
      this.ensureLanguageCache();
      return this.cachedClosingPrelude;
   }

   private void ensureLanguageCache() {
      Minecraft mc = Minecraft.getInstance();
      String lang = (mc != null && mc.getLanguageManager() != null)
         ? mc.getLanguageManager().getSelected()
         : "en_us";
      if (Objects.equals(this.cachedLang, lang) && !this.cachedEntries.isEmpty()) {
         return;
      }
      List<PoemClauseEntry> list = new ArrayList<>(8);
      for (int line = 0; line < DRIFTING_POEM_KEYS.length; line++) {
         String[] keys = DRIFTING_POEM_KEYS[line];
         for (int c = 0; c < keys.length; c++) {
            String txt = cleanText(Component.translatable(keys[c]).getString());
            list.add(new PoemClauseEntry(line, c, keys.length, false, txt, txt));
         }
      }
      String initTxt = cleanText(Component.translatable(KEY_FINAL_INITIAL).getString());
      String mutTxt = cleanText(Component.translatable(KEY_FINAL_MUTATED).getString());
      list.add(new PoemClauseEntry(FINAL_VERSE_LINE_INDEX, 0, 1, true, initTxt, mutTxt));

      this.cachedEntries = List.copyOf(list);
      this.cachedWhisperInitial = cleanText(Component.translatable(KEY_WHISPER_INITIAL).getString());
      this.cachedWhisperMutated = cleanText(Component.translatable(KEY_WHISPER_MUTATED).getString());
      this.cachedClosingQuote = cleanText(Component.translatable(KEY_CLOSING_QUOTE).getString());
      this.cachedClosingPrelude = cleanText(Component.translatable(KEY_CLOSING_PRELUDE).getString());
      this.cachedLang = lang;
   }

   private static String cleanText(String raw) {
      if (raw == null || raw.isEmpty()) {
         return "";
      }
      return raw.replaceAll("§[0-9a-fA-Fk-oK-OrR]", "").trim();
   }

   /**
    * 为同句诗句分句（按 {@code poemClauseIndex = 0..count-1} 升序）计算围绕黑洞外缘的优雅短弧排布坐标：
    * <ul>
    *   <li>始终严格保持从左到右（必要时低分辨率自动转从左到右、从上到下的双行浅弧阶梯）阅读顺序；</li>
    *   <li>绝对避开中央黑洞事件视界镂空区，绝不把诗句压在黑心上；</li>
    *   <li>100% 钳位在屏幕安全视口内，确保低分辨率与最长英文诗句零出屏、零重叠。</li>
    * </ul>
    */
   public static void solvePoemReadingArc(
      TerminusShardField.Shard[] lineShards,
      int count,
      float anchorX,
      float anchorY,
      float cx,
      float cy,
      float clusterR,
      float screenW,
      float screenH,
      float[] outX,
      float[] outY
   ) {
      if (count <= 0) {
         return;
      }
      final float padScreenX = 14.0F;
      final float padScreenY = 16.0F;
      final float holeSafeR = clusterR * 0.66F;
      final float focusScale = 1.08F;

      // 1. 选择视觉最舒展且有足够纵向空间的穹顶侧（优先与锚点同侧，避免整句突然跨屏跳到另一边）
      float preferredSignY = (anchorY <= cy + clusterR * 0.12F) ? -1.0F : 1.0F;
      float topSpace = cy - holeSafeR - padScreenY;
      float botSpace = (screenH - padScreenY) - (cy + holeSafeR);
      float signY = preferredSignY;
      if (signY < 0.0F && topSpace < 24.0F && botSpace > topSpace + 12.0F) {
         signY = 1.0F;
      } else if (signY > 0.0F && botSpace < 24.0F && topSpace > botSpace + 12.0F) {
         signY = -1.0F;
      }

      float availSideSpace = signY < 0.0F ? topSpace : botSpace;
      float bandDist = holeSafeR + Mth.clamp(availSideSpace * 0.44F, 18.0F, Math.max(22.0F, clusterR * 0.42F));
      float baseArcY = Mth.clamp(cy + signY * bandDist, padScreenY + 12.0F, Math.max(padScreenY + 12.0F, screenH - padScreenY - 12.0F));

      // 2. 测算各分句排开宽度并决定单行浅弧 vs 低分辨率双行浅弧阶梯
      float[] widths = new float[count];
      float sumW = 0.0F;
      float maxH = 14.0F;
      for (int i = 0; i < count; i++) {
         widths[i] = lineShards[i].boxW * focusScale + 14.0F;
         sumW += widths[i];
         maxH = Math.max(maxH, lineShards[i].boxH * focusScale + 8.0F);
      }

      float gapX = 14.0F;
      float availW = Math.max(120.0F, screenW - padScreenX * 2.0F);
      float totalSingleW = sumW + Math.max(0, count - 1) * gapX;
      if (totalSingleW > availW && count > 1) {
         gapX = Math.max(6.0F, (availW - sumW) / (count - 1));
         totalSingleW = sumW + (count - 1) * gapX;
      }

      if (totalSingleW <= availW || count <= 1) {
         // 常规单行短弧：围绕锚点水平居中，严格从左到右排布，并叠加优雅的环抱黑洞弧度
         float minCenter = padScreenX + totalSingleW * 0.5F;
         float maxCenter = screenW - padScreenX - totalSingleW * 0.5F;
         float rowCenterX = (minCenter <= maxCenter)
            ? Mth.clamp(Mth.lerp(0.55F, cx, anchorX), minCenter, maxCenter)
            : screenW * 0.5F;

         float cursorX = rowCenterX - totalSingleW * 0.5F;
         for (int i = 0; i < count; i++) {
            float sx = cursorX + widths[i] * 0.5F;
            cursorX += widths[i] + gapX;

            // 沿黑洞外缘呈柔和抛物浅弧（靠近中轴微外拱，两侧向赤道轻垂，极具星穹秩序感）
            float relSpan = (count > 1) ? (((float)i / (count - 1)) * 2.0F - 1.0F) : 0.0F;
            float arcCurve = (1.0F - relSpan * relSpan) * 9.0F;
            float sy = baseArcY + signY * arcCurve;

            outX[i] = Mth.clamp(sx, padScreenX + widths[i] * 0.5F, Math.max(padScreenX + widths[i] * 0.5F, screenW - padScreenX - widths[i] * 0.5F));
            outY[i] = Mth.clamp(sy, padScreenY + maxH * 0.5F, Math.max(padScreenY + maxH * 0.5F, screenH - padScreenY - maxH * 0.5F));
         }
      } else {
         // 极窄低分辨率长英文保护：优雅拆为两行错落弧（保持从左到右、从上到下阅读顺序，100% 不裁字不叠字）
         int firstRow = (count == 3) ? 2 : 1;
         float row1W = 0.0F;
         for (int i = 0; i < firstRow; i++) {
            row1W += widths[i];
         }
         row1W += Math.max(0, firstRow - 1) * 8.0F;
         float row2W = 0.0F;
         for (int i = firstRow; i < count; i++) {
            row2W += widths[i];
         }
         row2W += Math.max(0, (count - firstRow) - 1) * 8.0F;

         float rowGapY = maxH + 6.0F;
         float yTop;
         float yBot;
         if (signY < 0.0F) {
            yBot = Mth.clamp(baseArcY, padScreenY + maxH * 1.5F + 6.0F, screenH - padScreenY - maxH * 0.5F);
            yTop = Math.max(padScreenY + maxH * 0.5F, yBot - rowGapY);
         } else {
            yTop = Mth.clamp(baseArcY, padScreenY + maxH * 0.5F, screenH - padScreenY - maxH * 1.5F - 6.0F);
            yBot = Math.min(screenH - padScreenY - maxH * 0.5F, yTop + rowGapY);
         }

         float c1x = Mth.clamp(cx, padScreenX + row1W * 0.5F, Math.max(padScreenX + row1W * 0.5F, screenW - padScreenX - row1W * 0.5F));
         float x1 = c1x - row1W * 0.5F;
         for (int i = 0; i < firstRow; i++) {
            outX[i] = Mth.clamp(x1 + widths[i] * 0.5F, padScreenX + widths[i] * 0.5F, Math.max(padScreenX + widths[i] * 0.5F, screenW - padScreenX - widths[i] * 0.5F));
            outY[i] = yTop;
            x1 += widths[i] + 8.0F;
         }

         float c2x = Mth.clamp(cx, padScreenX + row2W * 0.5F, Math.max(padScreenX + row2W * 0.5F, screenW - padScreenX - row2W * 0.5F));
         float x2 = c2x - row2W * 0.5F;
         for (int i = firstRow; i < count; i++) {
            outX[i] = Mth.clamp(x2 + widths[i] * 0.5F, padScreenX + widths[i] * 0.5F, Math.max(padScreenX + widths[i] * 0.5F, screenW - padScreenX - widths[i] * 0.5F));
            outY[i] = yBot;
            x2 += widths[i] + 8.0F;
         }
      }

      // 3. 最终视界禁区守护：确保每片中心与边缘都绝对不压入黑洞中央视界
      for (int i = 0; i < count; i++) {
         float hw = widths[i] * 0.42F;
         float hh = maxH * 0.46F;
         float nearX = Mth.clamp(cx, outX[i] - hw, outX[i] + hw);
         float nearY = Mth.clamp(cy, outY[i] - hh, outY[i] + hh);
         float dx = nearX - cx;
         float dy = nearY - cy;
         float dist = Mth.sqrt(dx * dx + dy * dy);
         if (dist < holeSafeR) {
            float push = holeSafeR - dist + 4.0F;
            outY[i] = Mth.clamp(outY[i] + signY * push, padScreenY + hh, Math.max(padScreenY + hh, screenH - padScreenY - hh));
         }
      }
   }

   /**
    * 计算 E 键 2.95s 电影五幕闭幕在任意时刻 {@code dismissSec} 的精确状态：
    * <ul>
    *   <li>{@code 0.00 ~ 0.74s}：280+ 碎镜与 360° 外环螺旋没入视界，{@code 0.68s} 爆发收束光环；</li>
    *   <li>{@code 0.74 ~ 1.30s}：黑洞高速旋卷坍缩为白点奇点，黑丝绒暗幕柔润铺开；</li>
    *   <li>{@code 1.30 ~ 1.55s}：静默呼吸停顿，仅留中心白点与向两侧缓缓抽展的冷白太刀细刃寒芒；</li>
    *   <li>{@code 1.55 ~ 2.65s}：细刃寒光横掠，逐字揭幕终焉落句「结局自会俯首。」并从容驻留；</li>
    *   <li>{@code 2.65 ~ 2.95s}：细刃收锋折灭，白点微闪熄灭，暗幕无痕散回原背包画面。</li>
    * </ul>
    */
   public static ClosingSnapshot evaluateClosing(
      float dismissSec,
      float dismissStartScale,
      boolean mutatedEcho
   ) {
      float t = Mth.clamp(dismissSec, 0.0F, DISMISS_TOTAL_SEC);
      float progressNorm = Mth.clamp(t / DISMISS_TOTAL_SEC, 0.0F, 1.0F);
      float absorbPhase = Mth.clamp(t / DISMISS_ABSORB_END_SEC, 0.0F, 1.0F);
      float ringAlphaScale = Mth.clamp(1.0F - t / 0.50F, 0.0F, 1.0F);
      float bladeSwallowPhase = smoothstep(0.0F, 0.30F, t);

      float bhScale;
      if (t < DISMISS_ABSORB_END_SEC) {
         float u = t / DISMISS_ABSORB_END_SEC;
         bhScale = Mth.lerp(Mth.sin(u * (float)Math.PI * 0.5F), dismissStartScale, 1.06F);
      } else if (t < DISMISS_COLLAPSE_END_SEC) {
         float u = Mth.clamp((t - DISMISS_ABSORB_END_SEC) / (DISMISS_COLLAPSE_END_SEC - DISMISS_ABSORB_END_SEC), 0.0F, 1.0F);
         float collapse = u * u * (2.2F - 1.2F * u);
         bhScale = Mth.clamp(Mth.lerp(collapse, 1.06F, 0.022F), 0.020F, 1.06F);
      } else {
         bhScale = 0.020F;
      }

      // 1.22 -> 1.38s 黑洞本体丝滑融隐进黑暗，无缝交棒给 GPU 全分辨率炽白奇点白核与细刃
      float bhOpacity = 1.0F - smoothstep(1.20F, 1.38F, t);

      // 电影级极夜黑丝绒暗幕（0.62 -> 1.32s 平滑拉起至 0.86，2.65 -> 2.95s 无痕退散）
      float veilIn = smoothstep(0.62F, 1.32F, t);
      float veilOut = 1.0F - smoothstep(DISMISS_QUOTE_END_SEC, DISMISS_TOTAL_SEC, t);
      float darkVeilAlpha = veilIn * veilOut * 0.86F;

      // 中心炽白奇点白核（0.76 -> 1.28s 凝聚成白点 -> 停顿与落句期静静呼吸 -> 2.74s 回光微闪 -> 2.95s 熄灭）
      float pinRise = smoothstep(0.76F, 1.28F, t);
      float pinFade = 1.0F - smoothstep(2.82F, 2.945F, t);
      float pinBreath = 0.90F + 0.10F * Mth.sin((t - 1.30F) * 4.2F);
      float pinSnapFlash = (float)Math.exp(-Math.pow((t - 2.78F) / 0.055F, 2.0)) * 0.42F;
      float collapseFlash = (float)Math.exp(-Math.pow((t - 1.26F) / 0.095F, 2.0)) * 0.48F;
      float pinpointIntensity = Mth.clamp((pinRise * pinBreath + collapseFlash + pinSnapFlash) * pinFade, 0.0F, 1.45F);

      // 极锐冷白太刀细刃寒芒（1.33 -> 1.62s 自白点抽展 -> 1.62 -> 2.65s 静立 -> 2.65 -> 2.86s 收锋折断）
      float bladeDraw = smoothstep(1.33F, 1.62F, t);
      // 略带弹性缓出，呈现冷锋出鞘的凌厉停顿感
      float bladeDrawEase = 1.0F - (1.0F - bladeDraw) * (1.0F - bladeDraw) * (1.0F - bladeDraw);
      float bladeRetract = 1.0F - smoothstep(2.65F, 2.86F, t);
      float bladeExtent = Mth.clamp(bladeDrawEase * bladeRetract, 0.0F, 1.0F);

      // 横向寒芒扫锋（1.55 -> 2.02s 从左至右拂过细刃，同步揭幕「结局自会俯首。」）
      float sweepRaw = (t - DISMISS_PAUSE_END_SEC) / 0.47F;
      float bladeSweepPos = Mth.clamp(sweepRaw, -0.25F, 1.35F);

      // 主落句「结局自会俯首。」（1.55 -> 2.02s 随扫刃逐字渐显，2.02 -> 2.65s 完整驻留，2.65 -> 2.88s 淡散）
      float quoteIn = smoothstep(DISMISS_PAUSE_END_SEC, 1.70F, t);
      float quoteOut = 1.0F - smoothstep(DISMISS_QUOTE_END_SEC, 2.88F, t);
      float quoteAlpha = Mth.clamp(quoteIn * quoteOut, 0.0F, 1.0F);
      float quoteRevealFraction = smoothstep(DISMISS_PAUSE_END_SEC, 2.02F, t);

      // 若本轮已完成「执此刃者 → 无需胜利」吞噬改字，追加极克制的暗金前韵与刃脊余辉呼应
      float goldEchoWeight = mutatedEcho ? 1.0F : 0.0F;
      float preludeIn = smoothstep(1.88F, 2.18F, t);
      float preludeOut = 1.0F - smoothstep(DISMISS_QUOTE_END_SEC, 2.84F, t);
      float preludeAlpha = mutatedEcho ? Mth.clamp(preludeIn * preludeOut * 0.62F, 0.0F, 1.0F) : 0.0F;

      // 整体总透明度（2.86 -> 2.95s 平滑归零，确保末帧零频闪、零突变）
      float masterAlpha = 1.0F - smoothstep(2.86F, DISMISS_TOTAL_SEC, t);

      return new ClosingSnapshot(
         true, t, progressNorm, absorbPhase, ringAlphaScale,
         bhScale, bhOpacity, darkVeilAlpha, pinpointIntensity,
         bladeExtent, bladeSweepPos, quoteAlpha, quoteRevealFraction,
         preludeAlpha, goldEchoWeight, masterAlpha, bladeSwallowPhase
      );
   }

   private static float smoothstep(float e0, float e1, float x) {
      float u = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return u * u * (3.0F - 2.0F * u);
   }
}
