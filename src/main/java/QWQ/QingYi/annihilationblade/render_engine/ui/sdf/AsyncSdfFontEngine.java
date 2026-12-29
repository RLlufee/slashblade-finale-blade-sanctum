package QWQ.QingYi.annihilationblade.render_engine.ui.sdf;

import QWQ.QingYi.annihilationblade.Annihilationblade;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import javax.annotation.Nullable;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Style;

/**
 * 通用异步 {@code STBTruetype} R8 SDF 字体引擎。
 * <p>
 * <ul>
 *   <li>后台守护线程异步执行字形 SDF 光栅化，渲染线程每帧按 {@code <= 1.5ms} 预算增量上传至 {@link SdfGlyphAtlas}；</li>
 *   <li>未收录码点、非默认字体 {@link Style} 或尚在后台烘焙中的字形均返回回退状态，由渲染器透明交回原版 {@link Font} 绘制；</li>
 *   <li>提供中西文混合宽度测量、避头标点自动断行与字偶距计算。</li>
 * </ul>
 */
public final class AsyncSdfFontEngine {
   public static final String TERMINUS_DUSK_KAI_PATH = "/assets/annihilationblade/fonts/terminus_dusk_kai.ttf";
   /** 每帧渲染线程上传字形的最大时间预算（1.5 ms）。 */
   public static final long FRAME_UPLOAD_BUDGET_NS = 1_500_000L;
   private static final int MAX_UPLOADS_PER_FRAME = 24;
   private static final String LINE_START_FORBIDDEN = "，。、；：！？）》」】』”’·.,;:!?)]}";
   private static final String PREWARM_CHARS =
      " !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~"
      + "·「」【】『』（）《》—…▶►›▲←→，。、；：！？"
      + "魔龙夜陨一二三态封印淬血觉醒金缮龙魂复苏终焉神陨灭世当前奥义本命龙权贯穿攻击杀敌耀魂精炼"
      + "切换形态详录收起返回主碑权能附魔回路生效专属极限级锋利横扫之刃力量多重射击无限经验修补抢夺耐久摔落保护"
      + "泣血龙蛊刑链牵魂龙首须佐噬夜突进龙铠五爪破土灭杀龙衔蚀日双龙逆鳞炸甲神躯永夜龙域龙威"
      + "血狱铸骨暗锁囚渊无声藏恨初燃破契铠甲披星护君临天倾星陨为祭诸神俯首听吟";

   private static final AtomicInteger WORKER_SEQ = new AtomicInteger(1);
   private static volatile AsyncSdfFontEngine terminusDuskKaiInstance;

   public enum GlyphStatus {
      READY,
      WHITESPACE,
      PENDING,
      MISSING
   }

   public record GlyphLookup(GlyphStatus status, @Nullable SdfGlyphAtlas.AtlasEntry entry, float advanceNorm) {
      public static final GlyphLookup MISSING_RESULT = new GlyphLookup(GlyphStatus.MISSING, null, 0.0F);
   }

   private final String classpathPath;
   private final SdfGlyphAtlas atlas = new SdfGlyphAtlas();
   private final ConcurrentLinkedQueue<SdfFontFace.BakedGlyph> uploadQueue = new ConcurrentLinkedQueue<>();
   private final Set<Integer> inFlight = ConcurrentHashMap.newKeySet();
   private final ConcurrentHashMap<Integer, Float> whitespaceAdvances = new ConcurrentHashMap<>();
   private final Set<Integer> missingCodePoints = ConcurrentHashMap.newKeySet();
   private final ExecutorService worker;

   @Nullable private volatile SdfFontFace face;
   private volatile boolean loadAttempted;
   private volatile boolean prewarmQueued;
   private long currentFrameSeq = 1L;
   private int lastFrameUploadCount;
   private long lastFrameUploadNs;

   public AsyncSdfFontEngine(String classpathPath) {
      this.classpathPath = classpathPath;
      this.worker = Executors.newSingleThreadExecutor(r -> {
         Thread t = new Thread(r, "AnnihilationBlade-SDF-" + WORKER_SEQ.getAndIncrement());
         t.setDaemon(true);
         t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
         return t;
      });
   }

   /** 返回全局共享的「终焉暮楷」异步 SDF 字体引擎单例。 */
   public static AsyncSdfFontEngine terminusDuskKai() {
      AsyncSdfFontEngine inst = terminusDuskKaiInstance;
      if (inst == null) {
         synchronized (AsyncSdfFontEngine.class) {
            inst = terminusDuskKaiInstance;
            if (inst == null) {
               inst = new AsyncSdfFontEngine(TERMINUS_DUSK_KAI_PATH);
               terminusDuskKaiInstance = inst;
            }
         }
      }
      return inst;
   }

   /** 在后台异步加载字体并预热高频 ASCII 与 UI 核心汉字，不阻塞主线程。 */
   public void startBackgroundPrewarm() {
      if (this.prewarmQueued) {
         return;
      }
      this.prewarmQueued = true;
      this.worker.execute(() -> {
         SdfFontFace loaded = this.ensureFaceLoadedSync();
         if (loaded == null) {
            return;
         }
         int len = PREWARM_CHARS.length();
         for (int i = 0; i < len; ) {
            int cp = PREWARM_CHARS.codePointAt(i);
            i += Character.charCount(cp);
            if (!this.inFlight.add(cp)) {
               continue;
            }
            this.bakeAndEnqueueOnWorker(loaded, cp);
         }
      });
   }

   /** 判断字库是否已加载完成且可用。 */
   public boolean isFontReady() {
      SdfFontFace f = this.face;
      return f != null && !f.isClosed();
   }

   /** 同步确保字体已加载（仅供离线工具或首次按需加载调用）。 */
   @Nullable
   public SdfFontFace ensureFaceLoadedSync() {
      SdfFontFace current = this.face;
      if (current != null && !current.isClosed()) {
         return current;
      }
      synchronized (this) {
         if (this.face != null && !this.face.isClosed()) {
            return this.face;
         }
         if (this.loadAttempted) {
            return null;
         }
         this.loadAttempted = true;
         try {
            this.face = SdfFontFace.loadFromClasspath(this.classpathPath);
            return this.face;
         } catch (IOException | RuntimeException ex) {
            Annihilationblade.LOGGER.error("[SDF Font] Failed to load {}: {}", this.classpathPath, ex.toString());
            return null;
         }
      }
   }

   /**
    * 渲染线程每帧入口：推进帧号并按 {@link #FRAME_UPLOAD_BUDGET_NS} 预算将已烘焙字形增量上传至 GPU 图集。
    */
   public void beginFrame() {
      this.currentFrameSeq++;
      this.lastFrameUploadCount = 0;
      this.lastFrameUploadNs = 0L;
      if (!this.isFontReady()) {
         if (!this.prewarmQueued) {
            this.startBackgroundPrewarm();
         }
         return;
      }

      long startNs = System.nanoTime();
      int uploaded = 0;
      while (uploaded < MAX_UPLOADS_PER_FRAME) {
         SdfFontFace.BakedGlyph glyph = this.uploadQueue.poll();
         if (glyph == null) {
            break;
         }
         if (glyph.emptyBitmap()) {
            this.whitespaceAdvances.put(glyph.codePoint(), glyph.advanceNorm());
         } else {
            this.atlas.upload(glyph, this.currentFrameSeq);
            uploaded++;
         }
         this.inFlight.remove(glyph.codePoint());
         if (System.nanoTime() - startNs >= FRAME_UPLOAD_BUDGET_NS) {
            break;
         }
      }
      this.lastFrameUploadCount = uploaded;
      this.lastFrameUploadNs = System.nanoTime() - startNs;
   }

   /**
    * 供离线渲染/单元测试使用的同步排空入口：将指定字符串的所有码点同步烘焙并上传到图集。
    */
   public void warmSyncOnRenderThread(String text) {
      SdfFontFace f = this.ensureFaceLoadedSync();
      if (f == null || text == null || text.isEmpty()) {
         return;
      }
      this.currentFrameSeq++;
      for (int i = 0; i < text.length(); ) {
         int cp = text.codePointAt(i);
         i += Character.charCount(cp);
         if (this.atlas.lookup(cp, this.currentFrameSeq) != null || this.whitespaceAdvances.containsKey(cp)) {
            continue;
         }
         SdfFontFace.BakedGlyph baked = f.bakeGlyph(cp);
         if (baked == null) {
            this.missingCodePoints.add(cp);
         } else if (baked.emptyBitmap()) {
            this.whitespaceAdvances.put(cp, baked.advanceNorm());
         } else {
            this.atlas.upload(baked, this.currentFrameSeq);
         }
      }
   }

   /** 查询单个码点在当前帧的状态；若尚未驻留 GPU 且字库支持，则提交后台异步烘焙并返回 PENDING。 */
   public GlyphLookup lookupOrRequest(int codePoint) {
      SdfFontFace f = this.face;
      if (f == null || f.isClosed() || codePoint < 0 || Character.isISOControl(codePoint)) {
         return GlyphLookup.MISSING_RESULT;
      }
      if (this.missingCodePoints.contains(codePoint)) {
         return GlyphLookup.MISSING_RESULT;
      }
      SdfGlyphAtlas.AtlasEntry entry = this.atlas.lookup(codePoint, this.currentFrameSeq);
      if (entry != null) {
         return new GlyphLookup(GlyphStatus.READY, entry, entry.advanceNorm);
      }
      Float wsAdv = this.whitespaceAdvances.get(codePoint);
      if (wsAdv != null) {
         return new GlyphLookup(GlyphStatus.WHITESPACE, null, wsAdv);
      }
      if (!f.hasGlyph(codePoint)) {
         this.missingCodePoints.add(codePoint);
         return GlyphLookup.MISSING_RESULT;
      }
      float adv = f.measureAdvanceNorm(codePoint);
      if (this.inFlight.add(codePoint)) {
         this.worker.execute(() -> this.bakeAndEnqueueOnWorker(f, codePoint));
      }
      return new GlyphLookup(GlyphStatus.PENDING, null, adv);
   }

   /** 检测样式是否使用默认 Minecraft 字体；自定义字体（如第三方图标字库）需透明回退原版 Font。 */
   public static boolean isDefaultFontStyle(@Nullable Style style) {
      return style == null || Style.DEFAULT_FONT.equals(style.getFont());
   }

   public float ascentNorm() {
      SdfFontFace f = this.face;
      return f != null ? f.ascentNorm() : 0.85F;
   }

   public float descentNorm() {
      SdfFontFace f = this.face;
      return f != null ? f.descentNorm() : -0.18F;
   }

   public float lineHeightNorm() {
      SdfFontFace f = this.face;
      return f != null ? f.lineHeightNorm() : 1.15F;
   }

   public float measureKernPx(int leftCp, int rightCp, float fontSizePx) {
      SdfFontFace f = this.face;
      if (f == null || f.isClosed()) {
         return 0.0F;
      }
      return f.measureKernNorm(leftCp, rightCp) * fontSizePx;
   }

   public int atlasPageTextureId(int pageIndex) {
      return this.atlas.pageTextureId(pageIndex);
   }

   /** 测量纯文本在指定字号与字距下的逻辑像素宽度，缺字按原版 Font 等比回退估算。 */
   public float measureWidth(String text, float fontSizePx, float letterSpacingPx, @Nullable Font fallbackFont) {
      if (text == null || text.isEmpty()) {
         return 0.0F;
      }
      SdfFontFace f = this.face;
      float total = 0.0F;
      int prevCp = -1;
      boolean prevWasSdf = false;
      int count = 0;
      for (int i = 0; i < text.length(); ) {
         int cp = text.codePointAt(i);
         int charCount = Character.charCount(cp);
         i += charCount;
         if (count > 0) {
            total += letterSpacingPx;
         }
         boolean hasSdf = f != null && !f.isClosed() && !Character.isISOControl(cp) && f.hasGlyph(cp);
         if (hasSdf) {
            if (prevWasSdf && prevCp > 0) {
               total += f.measureKernNorm(prevCp, cp) * fontSizePx;
            }
            total += f.measureAdvanceNorm(cp) * fontSizePx;
            prevWasSdf = true;
         } else {
            total += measureFallbackCharWidth(cp, fontSizePx, fallbackFont);
            prevWasSdf = false;
         }
         prevCp = cp;
         count++;
      }
      return total;
   }

   /**
    * 中西文混合自动断词换行：CJK 字符可按字折行并尊重避头标点，连续 ASCII 单词优先在空格处换行。
    */
   public List<String> wrapText(
      String text,
      float maxWidthPx,
      float fontSizePx,
      float letterSpacingPx,
      @Nullable Font fallbackFont
   ) {
      List<String> lines = new ArrayList<>();
      if (text == null || text.isEmpty()) {
         return lines;
      }
      if (maxWidthPx <= fontSizePx) {
         lines.add(text);
         return lines;
      }
      String[] paragraphs = text.split("\n", -1);
      for (String para : paragraphs) {
         if (para.isEmpty()) {
            lines.add("");
            continue;
         }
         wrapParagraph(para, maxWidthPx, fontSizePx, letterSpacingPx, fallbackFont, lines);
      }
      return lines;
   }

   private void wrapParagraph(
      String para,
      float maxWidthPx,
      float fontSizePx,
      float letterSpacingPx,
      @Nullable Font fallbackFont,
      List<String> outLines
   ) {
      StringBuilder line = new StringBuilder();
      int i = 0;
      int len = para.length();
      while (i < len) {
         int tokenStart = i;
         int firstCp = para.codePointAt(i);
         int tokenEnd;
         if (isWordChar(firstCp)) {
            tokenEnd = i + Character.charCount(firstCp);
            while (tokenEnd < len && isWordChar(para.codePointAt(tokenEnd))) {
               tokenEnd += Character.charCount(para.codePointAt(tokenEnd));
            }
         } else {
            tokenEnd = i + Character.charCount(firstCp);
         }

         String token = para.substring(tokenStart, tokenEnd);
         if (line.length() == 0) {
            if (this.measureWidth(token, fontSizePx, letterSpacingPx, fallbackFont) <= maxWidthPx) {
               line.append(token);
            } else {
               // 单个超长英文单词强制按字符拆行
               splitOverlongToken(token, maxWidthPx, fontSizePx, letterSpacingPx, fallbackFont, line, outLines);
            }
         } else {
            String candidate = line.toString() + token;
            if (this.measureWidth(candidate, fontSizePx, letterSpacingPx, fallbackFont) <= maxWidthPx) {
               line.append(token);
            } else if (token.length() == 1 && LINE_START_FORBIDDEN.indexOf(token.charAt(0)) >= 0) {
               // 避头标点尽量挂在当前行末，避免孤立出现在下一行首
               line.append(token);
               outLines.add(line.toString());
               line.setLength(0);
            } else {
               outLines.add(trimTrailingAsciiSpace(line.toString()));
               line.setLength(0);
               if (!" ".equals(token)) {
                  if (this.measureWidth(token, fontSizePx, letterSpacingPx, fallbackFont) <= maxWidthPx) {
                     line.append(token);
                  } else {
                     splitOverlongToken(token, maxWidthPx, fontSizePx, letterSpacingPx, fallbackFont, line, outLines);
                  }
               }
            }
         }
         i = tokenEnd;
      }
      if (line.length() > 0) {
         outLines.add(trimTrailingAsciiSpace(line.toString()));
      }
   }

   private void splitOverlongToken(
      String token,
      float maxWidthPx,
      float fontSizePx,
      float letterSpacingPx,
      @Nullable Font fallbackFont,
      StringBuilder line,
      List<String> outLines
   ) {
      for (int k = 0; k < token.length(); ) {
         int cp = token.codePointAt(k);
         int cc = Character.charCount(cp);
         String ch = token.substring(k, k + cc);
         k += cc;
         if (line.length() > 0
            && this.measureWidth(line.toString() + ch, fontSizePx, letterSpacingPx, fallbackFont) > maxWidthPx) {
            outLines.add(line.toString());
            line.setLength(0);
         }
         line.append(ch);
      }
   }

   private static boolean isWordChar(int cp) {
      return (cp >= 'A' && cp <= 'Z')
         || (cp >= 'a' && cp <= 'z')
         || (cp >= '0' && cp <= '9')
         || cp == '_' || cp == '-' || cp == '+' || cp == '.' || cp == '%';
   }

   private static String trimTrailingAsciiSpace(String s) {
      int end = s.length();
      while (end > 0 && s.charAt(end - 1) == ' ') {
         end--;
      }
      return end == s.length() ? s : s.substring(0, end);
   }

   public static float measureFallbackCharWidth(int codePoint, float fontSizePx, @Nullable Font fallbackFont) {
      float scale = fontSizePx / 9.0F;
      if (fallbackFont != null) {
         return fallbackFont.width(new String(Character.toChars(codePoint))) * scale;
      }
      return codePoint < 128 ? fontSizePx * 0.52F : fontSizePx * 0.96F;
   }

   /** 释放全部 GPU 图集资源并清空待上传队列（资源重载或退出世界时调用）。 */
   public void destroyGpu() {
      this.uploadQueue.clear();
      this.inFlight.clear();
      this.prewarmQueued = false;
      Runnable task = this.atlas::destroyGpu;
      if (RenderSystem.isOnRenderThread()) {
         task.run();
      } else {
         RenderSystem.recordRenderCall(task::run);
      }
   }

   /** 释放字体原生资源、图集纹理与工作线程（仅在进程退出或离线工具结束时调用）。 */
   public void shutdown() {
      this.worker.shutdownNow();
      SdfFontFace f = this.face;
      this.face = null;
      if (f != null) {
         f.close();
      }
      this.atlas.destroyGpu();
   }

   public String diagnosticSummary() {
      return "ready=" + this.isFontReady()
         + ",pages=" + this.atlas.allocatedPageCount() + "/" + SdfGlyphAtlas.MAX_PAGES
         + ",slots=" + this.atlas.usedSlotCount() + "/" + SdfGlyphAtlas.MAX_SLOTS
         + ",evict=" + this.atlas.evictionCount()
         + ",queue=" + this.uploadQueue.size()
         + ",lastUp=" + this.lastFrameUploadCount
         + "(" + String.format("%.2fms", this.lastFrameUploadNs / 1_000_000.0) + ")";
   }

   private void bakeAndEnqueueOnWorker(SdfFontFace targetFace, int codePoint) {
      try {
         SdfFontFace.BakedGlyph baked = targetFace.bakeGlyph(codePoint);
         if (baked == null) {
            this.missingCodePoints.add(codePoint);
            this.inFlight.remove(codePoint);
            return;
         }
         this.uploadQueue.offer(baked);
      } catch (RuntimeException ex) {
         this.inFlight.remove(codePoint);
         Annihilationblade.LOGGER.warn("[SDF Font] Failed to bake codepoint U+{}: {}", Integer.toHexString(codePoint), ex.toString());
      }
   }
}
