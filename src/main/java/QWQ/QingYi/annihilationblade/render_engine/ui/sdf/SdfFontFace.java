package QWQ.QingYi.annihilationblade.render_engine.ui.sdf;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import javax.annotation.Nullable;
import org.lwjgl.stb.STBTTFontinfo;
import org.lwjgl.stb.STBTruetype;

/**
 * 基于 LWJGL {@link STBTruetype} 的单字体文件封装与线程安全 SDF 字形光栅化器。
 * <p>
 * 生命周期约束：
 * <ul>
 *   <li>实例通过强引用字段持有整个字体直接缓冲直至 {@link #close()}，避免 {@link STBTTFontinfo} 内部原生指针悬挂；</li>
 *   <li>调用 {@link STBTruetype#stbtt_FreeSDF(ByteBuffer)} 前必须先执行 {@link ByteBuffer#rewind()}，避免偏移指针破坏原生堆；</li>
 *   <li>全部度量以 1.0 像素字高归一化，供任意目标字号按比例缩放。</li>
 * </ul>
 */
public final class SdfFontFace implements AutoCloseable {
   /** 单字槽位最大可写边长（64 像素槽位四周预留 1 像素防串色留白）。 */
   public static final int MAX_GLYPH_BITMAP_DIM = 62;
   /** 基准烘焙像素字高（配合 8 像素外展带可在 62x62 内容纳绝大多数中西文字形）。 */
   public static final float BASE_BAKE_PIXEL_HEIGHT = 42.0F;
   /** SDF 四周扩散边距（像素），为粗细补偿、描边与投影提供完整距离梯度。 */
   public static final int SDF_PADDING = 8;
   /** 轮廓边缘字节值（对应归一化阈值 180 / 255）。 */
   public static final int SDF_ONEDGE_INT = 180;
   /** 轮廓边缘归一化浮点值，与片元着色器 SdfMetrics.x 对齐。 */
   public static final float SDF_ONEDGE_NORM = SDF_ONEDGE_INT / 255.0F;
   /** 每像素距离对应的字节变化率（外展 8px 恰好从 180 线性衰减至 0）。 */
   public static final float SDF_PIXEL_DIST_SCALE = SDF_ONEDGE_INT / (float)SDF_PADDING;

   /** 单个已烘焙字形的不可变结果（可安全跨线程传递至渲染线程上传）。 */
   public record BakedGlyph(
      int codePoint,
      int glyphIndex,
      @Nullable byte[] bitmap,
      int width,
      int height,
      float xOffsetNorm,
      float yOffsetNorm,
      float widthNorm,
      float heightNorm,
      float advanceNorm,
      boolean emptyBitmap
   ) {
   }

   private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();
   // 强引用持有整块 TTF 字体直接字节缓冲，供 STBTTFontinfo 内部原生指针安全访问
   private final ByteBuffer fontData;
   private final STBTTFontinfo fontInfo;
   private final float unitScale;
   private final float ascentNorm;
   private final float descentNorm;
   private final float lineGapNorm;
   private final float lineHeightNorm;
   private final ConcurrentHashMap<Integer, Integer> glyphIndexCache = new ConcurrentHashMap<>(512);
   private final ConcurrentHashMap<Integer, Float> advanceNormCache = new ConcurrentHashMap<>(512);
   private final ConcurrentHashMap<Long, Float> asciiKernCache = new ConcurrentHashMap<>(128);
   private volatile boolean closed;

   private SdfFontFace(ByteBuffer fontData, STBTTFontinfo fontInfo) {
      this.fontData = fontData;
      this.fontInfo = fontInfo;
      this.unitScale = STBTruetype.stbtt_ScaleForPixelHeight(fontInfo, 1.0F);
      int[] asc = new int[1];
      int[] desc = new int[1];
      int[] gap = new int[1];
      STBTruetype.stbtt_GetFontVMetrics(fontInfo, asc, desc, gap);
      this.ascentNorm = asc[0] * this.unitScale;
      this.descentNorm = desc[0] * this.unitScale;
      this.lineGapNorm = gap[0] * this.unitScale;
      float rawHeight = (asc[0] - desc[0] + gap[0]) * this.unitScale;
      this.lineHeightNorm = rawHeight > 0.1F ? rawHeight : 1.15F;
   }

   /** 从 classpath 资源路径加载 TTF 字体文件。 */
   public static SdfFontFace loadFromClasspath(String classpathPath) throws IOException {
      try (InputStream stream = SdfFontFace.class.getResourceAsStream(classpathPath)) {
         if (stream == null) {
            throw new IOException("Font resource not found: " + classpathPath);
         }
         return loadFromStream(stream);
      }
   }

   /** 从输入流读取全部 TTF 字节并初始化字体。 */
   public static SdfFontFace loadFromStream(InputStream stream) throws IOException {
      ByteArrayOutputStream out = new ByteArrayOutputStream(65536);
      byte[] chunk = new byte[16384];
      int read;
      while ((read = stream.read(chunk)) != -1) {
         out.write(chunk, 0, read);
      }
      return loadFromBytes(out.toByteArray());
   }

   /** 从字节数组初始化字体。 */
   public static SdfFontFace loadFromBytes(byte[] bytes) throws IOException {
      if (bytes == null || bytes.length < 16) {
         throw new IOException("Invalid TTF font payload");
      }
      ByteBuffer direct = ByteBuffer.allocateDirect(bytes.length).order(ByteOrder.nativeOrder());
      direct.put(bytes);
      direct.flip();
      STBTTFontinfo info = STBTTFontinfo.create();
      if (!STBTruetype.stbtt_InitFont(info, direct)) {
         throw new IOException("STBTruetype failed to initialize font");
      }
      return new SdfFontFace(direct, info);
   }

   public boolean isClosed() {
      return this.closed;
   }

   /** 基线以上高度（相对 1.0 字高的归一化比例）。 */
   public float ascentNorm() {
      return this.ascentNorm;
   }

   /** 基线以下深度（通常为负值，相对 1.0 字高的归一化比例）。 */
   public float descentNorm() {
      return this.descentNorm;
   }

   /** 行间距（相对 1.0 字高的归一化比例）。 */
   public float lineGapNorm() {
      return this.lineGapNorm;
   }

   /** 单行总高度（ascent - descent + lineGap，归一化比例）。 */
   public float lineHeightNorm() {
      return this.lineHeightNorm;
   }

   /** 返回码点在字体中的字形索引；返回 0 表示字库未收录该码点（带无锁缓存）。 */
   public int findGlyphIndex(int codePoint) {
      if (this.closed || codePoint < 0) {
         return 0;
      }
      Integer cached = this.glyphIndexCache.get(codePoint);
      if (cached != null) {
         return cached;
      }
      this.rwLock.readLock().lock();
      try {
         if (this.closed) {
            return 0;
         }
         int idx = STBTruetype.stbtt_FindGlyphIndex(this.fontInfo, codePoint);
         this.glyphIndexCache.put(codePoint, idx);
         return idx;
      } finally {
         this.rwLock.readLock().unlock();
      }
   }

   /** 查询该码点是否存在于字库中。 */
   public boolean hasGlyph(int codePoint) {
      return this.findGlyphIndex(codePoint) != 0;
   }

   /** 查询单码点归一化水平步进宽度（相对 1.0 字高，带无锁缓存）。 */
   public float measureAdvanceNorm(int codePoint) {
      if (this.closed || codePoint < 0) {
         return 0.0F;
      }
      Float cached = this.advanceNormCache.get(codePoint);
      if (cached != null) {
         return cached;
      }
      int glyphIndex = this.findGlyphIndex(codePoint);
      if (glyphIndex == 0) {
         this.advanceNormCache.put(codePoint, 0.0F);
         return 0.0F;
      }
      this.rwLock.readLock().lock();
      try {
         if (this.closed) {
            return 0.0F;
         }
         int[] adv = new int[1];
         int[] lsb = new int[1];
         STBTruetype.stbtt_GetGlyphHMetrics(this.fontInfo, glyphIndex, adv, lsb);
         float val = adv[0] * this.unitScale;
         this.advanceNormCache.put(codePoint, val);
         return val;
      } finally {
         this.rwLock.readLock().unlock();
      }
   }

   /** 查询相邻两个码点间的归一化字偶距调整量（仅对拉丁 ASCII 对查询并缓存，规避 CJK 热路径 JNI 开销）。 */
   public float measureKernNorm(int leftCodePoint, int rightCodePoint) {
      if (this.closed || leftCodePoint <= 0 || rightCodePoint <= 0 || leftCodePoint >= 128 || rightCodePoint >= 128) {
         return 0.0F;
      }
      long pairKey = (((long)leftCodePoint) << 16) | (rightCodePoint & 0xFFFFL);
      Float cached = this.asciiKernCache.get(pairKey);
      if (cached != null) {
         return cached;
      }
      int g1 = this.findGlyphIndex(leftCodePoint);
      int g2 = this.findGlyphIndex(rightCodePoint);
      if (g1 == 0 || g2 == 0) {
         this.asciiKernCache.put(pairKey, 0.0F);
         return 0.0F;
      }
      this.rwLock.readLock().lock();
      try {
         if (this.closed) {
            return 0.0F;
         }
         float val = STBTruetype.stbtt_GetGlyphKernAdvance(this.fontInfo, g1, g2) * this.unitScale;
         this.asciiKernCache.put(pairKey, val);
         return val;
      } finally {
         this.rwLock.readLock().unlock();
      }
   }

   /**
    * 在当前线程同步光栅化单个码点的 R8 SDF 位图；可在后台工作线程安全调用。
    * 若字库不含该码点或字体已关闭，返回 {@code null}。
    */
   @Nullable
   public BakedGlyph bakeGlyph(int codePoint) {
      if (this.closed || codePoint < 0) {
         return null;
      }
      this.rwLock.readLock().lock();
      try {
         if (this.closed) {
            return null;
         }
         int glyphIndex = STBTruetype.stbtt_FindGlyphIndex(this.fontInfo, codePoint);
         if (glyphIndex == 0) {
            return null;
         }

         int[] adv = new int[1];
         int[] lsb = new int[1];
         STBTruetype.stbtt_GetGlyphHMetrics(this.fontInfo, glyphIndex, adv, lsb);
         float advanceNorm = adv[0] * this.unitScale;

         float bakePixelHeight = BASE_BAKE_PIXEL_HEIGHT;
         int[] wArr = new int[1];
         int[] hArr = new int[1];
         int[] xoffArr = new int[1];
         int[] yoffArr = new int[1];

         ByteBuffer sdfBuf = null;
         try {
            float scale = STBTruetype.stbtt_ScaleForPixelHeight(this.fontInfo, bakePixelHeight);
            sdfBuf = STBTruetype.stbtt_GetGlyphSDF(
               this.fontInfo, scale, glyphIndex, SDF_PADDING,
               (byte)SDF_ONEDGE_INT, SDF_PIXEL_DIST_SCALE,
               wArr, hArr, xoffArr, yoffArr
            );

            // 空白字符（如空格、全角空格）没有轮廓位图，保留其合法 advance 而不占图集槽位
            if (sdfBuf == null || wArr[0] <= 0 || hArr[0] <= 0) {
               return new BakedGlyph(
                  codePoint, glyphIndex, null, 0, 0,
                  0.0F, 0.0F, 0.0F, 0.0F, advanceNorm, true
               );
            }

            // 过宽或过高字符超出 62x62 槽位有效区时，按比例降采样重烘以保留完整字形与边距
            int maxDim = Math.max(wArr[0], hArr[0]);
            if (maxDim > MAX_GLYPH_BITMAP_DIM) {
               sdfBuf.rewind();
               STBTruetype.stbtt_FreeSDF(sdfBuf);
               sdfBuf = null;

               float usableContent = Math.max(8.0F, MAX_GLYPH_BITMAP_DIM - SDF_PADDING * 2.0F);
               float rawContent = Math.max(1.0F, maxDim - SDF_PADDING * 2.0F);
               float ratio = Math.min(0.95F, usableContent / rawContent);
               bakePixelHeight = Math.max(14.0F, BASE_BAKE_PIXEL_HEIGHT * ratio);
               scale = STBTruetype.stbtt_ScaleForPixelHeight(this.fontInfo, bakePixelHeight);

               sdfBuf = STBTruetype.stbtt_GetGlyphSDF(
                  this.fontInfo, scale, glyphIndex, SDF_PADDING,
                  (byte)SDF_ONEDGE_INT, SDF_PIXEL_DIST_SCALE,
                  wArr, hArr, xoffArr, yoffArr
               );
               if (sdfBuf == null || wArr[0] <= 0 || hArr[0] <= 0) {
                  return new BakedGlyph(
                     codePoint, glyphIndex, null, 0, 0,
                     0.0F, 0.0F, 0.0F, 0.0F, advanceNorm, true
                  );
               }
            }

            int bw = wArr[0];
            int bh = hArr[0];
            int copyW = Math.min(bw, MAX_GLYPH_BITMAP_DIM);
            int copyH = Math.min(bh, MAX_GLYPH_BITMAP_DIM);
            byte[] pixels = new byte[copyW * copyH];
            if (copyW == bw && copyH == bh) {
               sdfBuf.rewind();
               sdfBuf.get(pixels);
            } else {
               for (int row = 0; row < copyH; row++) {
                  sdfBuf.position(row * bw);
                  sdfBuf.get(pixels, row * copyW, copyW);
               }
            }

            float invBakeH = 1.0F / bakePixelHeight;
            return new BakedGlyph(
               codePoint,
               glyphIndex,
               pixels,
               copyW,
               copyH,
               xoffArr[0] * invBakeH,
               yoffArr[0] * invBakeH,
               copyW * invBakeH,
               copyH * invBakeH,
               advanceNorm,
               false
            );
         } finally {
            if (sdfBuf != null) {
               // 归零缓冲游标后再释放，保证传入原生堆释放函数的地址与分配首址一致
               sdfBuf.rewind();
               STBTruetype.stbtt_FreeSDF(sdfBuf);
            }
         }
      } finally {
         this.rwLock.readLock().unlock();
      }
   }

   @Override
   public void close() {
      this.rwLock.writeLock().lock();
      try {
         this.closed = true;
         // 维持 fontData 与 fontInfo 的引用一致性，由 GC 在锁保护之后统一回收直接缓冲
         this.fontData.rewind();
      } finally {
         this.rwLock.writeLock().unlock();
      }
   }
}
