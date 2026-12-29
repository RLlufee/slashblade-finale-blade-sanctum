package QWQ.QingYi.annihilationblade.render_engine.ui.sdf;

import QWQ.QingYi.annihilationblade.render_engine.gl.GlGuard;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import javax.annotation.Nullable;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/**
 * 基于 OpenGL 3.2 Core {@code GL_R8} 纹理的 4 页动态 SDF 字形图集与帧号 LRU 缓存。
 * <p>
 * 规格：
 * <ul>
 *   <li>最多 4 页 {@code 1024 x 1024} {@code GL_R8}（显存峰值 4 MiB），每页按 16x16 切分为 256 个 {@code 64 x 64} 槽位，总容量 1,024 活跃字形；</li>
 *   <li>单槽上传先清零 64x64 复用缓冲再于 (1,1) 偏移处写入位图，消除 LRU 槽位复用残影与跨槽采样渗边；</li>
 *   <li>所有纹理创建与上传操作仅在 OpenGL 渲染线程执行，并由 {@link GlGuard#saveAndResetUnpackState(int)} 隔离像素解包状态。</li>
 * </ul>
 */
public final class SdfGlyphAtlas {
   public static final int ATLAS_SIZE = 1024;
   public static final int SLOT_SIZE = 64;
   public static final int SLOTS_PER_ROW = ATLAS_SIZE / SLOT_SIZE;
   public static final int SLOTS_PER_PAGE = SLOTS_PER_ROW * SLOTS_PER_ROW;
   public static final int MAX_PAGES = 4;
   public static final int MAX_SLOTS = SLOTS_PER_PAGE * MAX_PAGES;
   private static final int SLOT_MARGIN = 1;

   /** 已驻留 GPU 图集的字形定位与排版信息。 */
   public static final class AtlasEntry {
      public final int codePoint;
      public final int pageIndex;
      public final int slotIndex;
      public final float u0;
      public final float v0;
      public final float u1;
      public final float v1;
      public final float xOffsetNorm;
      public final float yOffsetNorm;
      public final float widthNorm;
      public final float heightNorm;
      public final float advanceNorm;
      public long lastUsedFrame;

      AtlasEntry(
         int codePoint,
         int pageIndex,
         int slotIndex,
         float u0,
         float v0,
         float u1,
         float v1,
         float xOffsetNorm,
         float yOffsetNorm,
         float widthNorm,
         float heightNorm,
         float advanceNorm,
         long frameSeq
      ) {
         this.codePoint = codePoint;
         this.pageIndex = pageIndex;
         this.slotIndex = slotIndex;
         this.u0 = u0;
         this.v0 = v0;
         this.u1 = u1;
         this.v1 = v1;
         this.xOffsetNorm = xOffsetNorm;
         this.yOffsetNorm = yOffsetNorm;
         this.widthNorm = widthNorm;
         this.heightNorm = heightNorm;
         this.advanceNorm = advanceNorm;
         this.lastUsedFrame = frameSeq;
      }
   }

   private final int[] pageTexIds = new int[MAX_PAGES];
   private final AtlasEntry[] slots = new AtlasEntry[MAX_SLOTS];
   private final Map<Integer, AtlasEntry> byCodePoint = new HashMap<>(512);
   private final ByteBuffer slotUploadBuf = ByteBuffer.allocateDirect(SLOT_SIZE * SLOT_SIZE).order(ByteOrder.nativeOrder());
   private final byte[] zeroSlotRow = new byte[SLOT_SIZE * SLOT_SIZE];

   private int allocatedPages;
   private int usedSlotCount;
   private long evictionCount;

   /** 查询已上传的字形条目，命中时刷新其最近使用帧号。 */
   @Nullable
   public AtlasEntry lookup(int codePoint, long frameSeq) {
      AtlasEntry entry = this.byCodePoint.get(codePoint);
      if (entry != null) {
         entry.lastUsedFrame = frameSeq;
      }
      return entry;
   }

   /** 返回指定页索引对应的 OpenGL 纹理句柄；尚未分配时返回 0。 */
   public int pageTextureId(int pageIndex) {
      if (pageIndex < 0 || pageIndex >= MAX_PAGES) {
         return 0;
      }
      return this.pageTexIds[pageIndex];
   }

   public int allocatedPageCount() {
      return this.allocatedPages;
   }

   public int usedSlotCount() {
      return this.usedSlotCount;
   }

   public long evictionCount() {
      return this.evictionCount;
   }

   /**
    * 将后台烘焙完成的字形上传至 GPU 图集（必须在渲染线程调用）。
    * 若图集 4 页全部占满且同帧已被全部使用导致无可淘汰槽位，返回 {@code null}。
    */
   @Nullable
   public AtlasEntry upload(SdfFontFace.BakedGlyph glyph, long frameSeq) {
      if (glyph == null || glyph.emptyBitmap() || glyph.bitmap() == null || glyph.width() <= 0 || glyph.height() <= 0) {
         return null;
      }
      AtlasEntry existing = this.byCodePoint.get(glyph.codePoint());
      if (existing != null) {
         existing.lastUsedFrame = frameSeq;
         return existing;
      }

      int globalSlot = this.acquireSlot(frameSeq);
      if (globalSlot < 0) {
         return null;
      }

      int pageIdx = globalSlot / SLOTS_PER_PAGE;
      int localSlot = globalSlot % SLOTS_PER_PAGE;
      int texId = this.ensurePageTexture(pageIdx);
      if (texId <= 0) {
         return null;
      }

      int slotCol = localSlot % SLOTS_PER_ROW;
      int slotRow = localSlot / SLOTS_PER_ROW;
      int slotX = slotCol * SLOT_SIZE;
      int slotY = slotRow * SLOT_SIZE;

      int bw = Math.min(glyph.width(), SLOT_SIZE - SLOT_MARGIN * 2);
      int bh = Math.min(glyph.height(), SLOT_SIZE - SLOT_MARGIN * 2);
      byte[] src = glyph.bitmap();

      // 整槽清零再写入有效位图，防止 LRU 复用旧槽位时遗留像素串色
      this.slotUploadBuf.clear();
      this.slotUploadBuf.put(this.zeroSlotRow);
      for (int row = 0; row < bh; row++) {
         int dstPos = (SLOT_MARGIN + row) * SLOT_SIZE + SLOT_MARGIN;
         this.slotUploadBuf.position(dstPos);
         this.slotUploadBuf.put(src, row * glyph.width(), bw);
      }
      this.slotUploadBuf.position(0);
      this.slotUploadBuf.limit(SLOT_SIZE * SLOT_SIZE);

      int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
      GL13.glActiveTexture(GL13.GL_TEXTURE0);
      int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
      try (GlGuard.UnpackStateGuard ignored = GlGuard.saveAndResetUnpackState(1)) {
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
         GL11.glTexSubImage2D(
            GL11.GL_TEXTURE_2D, 0,
            slotX, slotY, SLOT_SIZE, SLOT_SIZE,
            GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, this.slotUploadBuf
         );
      } finally {
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
         GL13.glActiveTexture(prevActive);
      }

      float invAtlas = 1.0F / (float)ATLAS_SIZE;
      float u0 = (slotX + SLOT_MARGIN) * invAtlas;
      float v0 = (slotY + SLOT_MARGIN) * invAtlas;
      float u1 = (slotX + SLOT_MARGIN + bw) * invAtlas;
      float v1 = (slotY + SLOT_MARGIN + bh) * invAtlas;

      AtlasEntry old = this.slots[globalSlot];
      if (old != null) {
         this.byCodePoint.remove(old.codePoint);
         this.evictionCount++;
      } else {
         this.usedSlotCount++;
      }

      AtlasEntry entry = new AtlasEntry(
         glyph.codePoint(),
         pageIdx,
         localSlot,
         u0, v0, u1, v1,
         glyph.xOffsetNorm(),
         glyph.yOffsetNorm(),
         glyph.widthNorm(),
         glyph.heightNorm(),
         glyph.advanceNorm(),
         frameSeq
      );
      this.slots[globalSlot] = entry;
      this.byCodePoint.put(glyph.codePoint(), entry);
      return entry;
   }

   /** 释放全部 GPU 纹理与缓存索引（必须在渲染线程调用）。 */
   public void destroyGpu() {
      for (int i = 0; i < MAX_PAGES; i++) {
         int texId = this.pageTexIds[i];
         if (texId > 0) {
            GL11.glDeleteTextures(texId);
            this.pageTexIds[i] = 0;
         }
      }
      for (int i = 0; i < MAX_SLOTS; i++) {
         this.slots[i] = null;
      }
      this.byCodePoint.clear();
      this.allocatedPages = 0;
      this.usedSlotCount = 0;
   }

   private int acquireSlot(long frameSeq) {
      // 优先使用已分配页内的空闲槽位
      int allocatedSlotCap = this.allocatedPages * SLOTS_PER_PAGE;
      for (int i = 0; i < allocatedSlotCap; i++) {
         if (this.slots[i] == null) {
            return i;
         }
      }
      // 仍有未分配页时，延迟扩展新页
      if (this.allocatedPages < MAX_PAGES) {
         int newSlot = this.allocatedPages * SLOTS_PER_PAGE;
         this.allocatedPages++;
         return newSlot;
      }
      // 4 页已满，按帧号 LRU 淘汰最久未使用的槽位（跳过当前帧已引用的槽位）
      int lruSlot = -1;
      long oldestFrame = Long.MAX_VALUE;
      for (int i = 0; i < MAX_SLOTS; i++) {
         AtlasEntry e = this.slots[i];
         if (e == null) {
            return i;
         }
         if (e.lastUsedFrame < frameSeq && e.lastUsedFrame < oldestFrame) {
            oldestFrame = e.lastUsedFrame;
            lruSlot = i;
         }
      }
      return lruSlot;
   }

   private int ensurePageTexture(int pageIdx) {
      if (this.pageTexIds[pageIdx] > 0) {
         return this.pageTexIds[pageIdx];
      }
      ByteBuffer emptyPage = ByteBuffer.allocateDirect(ATLAS_SIZE * ATLAS_SIZE).order(ByteOrder.nativeOrder());
      int prevActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
      GL13.glActiveTexture(GL13.GL_TEXTURE0);
      int prevTex = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
      int texId = GL11.glGenTextures();
      try (GlGuard.UnpackStateGuard ignored = GlGuard.saveAndResetUnpackState(1)) {
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, texId);
         GL11.glTexImage2D(
            GL11.GL_TEXTURE_2D, 0, GL30.GL_R8,
            ATLAS_SIZE, ATLAS_SIZE, 0,
            GL11.GL_RED, GL11.GL_UNSIGNED_BYTE, emptyPage
         );
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
         GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
      } finally {
         GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex);
         GL13.glActiveTexture(prevActive);
      }
      this.pageTexIds[pageIdx] = texId;
      return texId;
   }
}
