package QWQ.QingYi.annihilationblade.stellaris.ui;

import java.util.Locale;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 掌中观测终端 Step 8.5 活体交互编排器：
 * <ul>
 *   <li><b>零 GC 命中框表</b>：每帧注册 5 权能、5 刀体记录、全部动态 SE/SA 法则芯片、全部附魔行与圆形黑洞观测舱，
 *       供悬停微高亮、底部动态检视读数条（Readout Bar）与左键点击法则演示精准路由；</li>
 *   <li><b>5+1「宇宙法则」多拍时间轴状态机</b>：输出统一 {@link ShowcaseState} 同步驱动
 *       Pass -2（全屏剧场/流星）、Pass -1（外域大浑天仪）、Pass 2（32 步卡冈图雅微缩黑洞）与 Pass 3（液态玻璃本体）；</li>
 *   <li><b>纯视觉落星观测彩蛋</b>：黑洞捕获流星时触发「耀魂」格星金共鸣流光与底栏观测计数，100% 只读绝不触碰真实 NBT。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class StellarisTooltipShowcaseController {
   public static final StellarisTooltipShowcaseController INSTANCE = new StellarisTooltipShowcaseController();

   private static final int MAX_HIT_ENTRIES = 64;
   private static final float CAST_DEBOUNCE_SEC = 0.16F;
   private static final float READOUT_FADE_OUT_SEC = 0.085F;
   private static final float READOUT_FADE_IN_SEC = 0.145F;
   private static final float READOUT_COLOR_LERP_RATE = 14.0F;
   private static final float SHIMMER_DURATION_SEC = 0.56F;

   // Step 7.5 纯深空蓝青金白色板（0% 粉紫）
   private static final int RGB_CYAN = 0x1DF5FF;
   private static final int RGB_STAR_WHITE = 0xEFFBFF;
   private static final int RGB_ROYAL_BLUE = 0x2E7BFF;
   private static final int RGB_ICE_AZURE = 0x62E8FF;
   private static final int RGB_ASTRO_GOLD = 0xFFB84D;

   public enum HitKind {
      AUTHORITY,
      STAT,
      LAW,
      ENCHANT,
      POD
   }

   /** 5+1 宇宙法则微缩演示类型（整数 code 直接上传至四趟 GPU 着色器的 LawMeta.x）。 */
   public enum LawType {
      NONE(0, 0.0F, "", RGB_CYAN),
      CURVATURE_RUPTURE(1, 1.85F, "curvature_rupture", RGB_ROYAL_BLUE),
      COSMIC_STRING_CUT(2, 1.65F, "cosmic_string_cut", RGB_STAR_WHITE),
      ENTROPY_DISSOLUTION(3, 2.10F, "entropy_dissolution", RGB_CYAN),
      GAMMA_THUNDERBURST(4, 1.95F, "gamma_thunderburst", RGB_ASTRO_GOLD),
      VACUUM_DECAY_COLLAPSE(5, 2.60F, "vacuum_decay_collapse", RGB_ASTRO_GOLD),
      GENERIC_RESONANCE(6, 1.20F, "generic", RGB_ICE_AZURE);

      public final int shaderCode;
      public final float durationSec;
      public final String keySlug;
      public final int accentRgb;

      LawType(int shaderCode, float durationSec, String keySlug, int accentRgb) {
         this.shaderCode = shaderCode;
         this.durationSec = durationSec;
         this.keySlug = keySlug;
         this.accentRgb = accentRgb;
      }

      /** 按原始注册表 ID 精准识别 5 大原生宇宙法则，其余外部移植 SE/SA 自动落入通用共鸣彩蛋。 */
      public static LawType fromEffectId(@Nullable ResourceLocation id) {
         if (id == null) {
            return GENERIC_RESONANCE;
         }
         return switch (id.getPath()) {
            case "curvature_rupture" -> CURVATURE_RUPTURE;
            case "cosmic_string_cut" -> COSMIC_STRING_CUT;
            case "entropy_dissolution" -> ENTROPY_DISSOLUTION;
            case "gamma_thunderburst" -> GAMMA_THUNDERBURST;
            case "vacuum_decay_collapse" -> VACUUM_DECAY_COLLAPSE;
            default -> GENERIC_RESONANCE;
         };
      }
   }

   /** 供控制器在法则演出中段关键节拍（弦断/冰碎/伽马贯地/真空重绘）联动水波、流星与星盘物理的回调接口。 */
   public interface StageCallback {
      void pushRipple(float guiX, float guiY, float strength);

      void addStarImpulse(float impulse);

      void addArmillaryImpulse(float velImpulse);

      void triggerPinFlash(float strength);

      void spawnCryoShards(float originGuiX, float originGuiY);

      void spawnGammaVolley(float originGuiX, float originGuiY);

      void spawnVacuumInfall();

      void spawnResonanceMeteor();
   }

   /** 预分配 0-GC 命中区条目（支持矩形芯片/行与圆形黑洞观测舱）。 */
   public static final class HitEntry {
      HitKind kind = HitKind.AUTHORITY;
      boolean circle;
      float x;
      float y;
      float w;
      float h;
      String id = "";
      String label = "";
      int accentRgb = RGB_CYAN;
      @Nullable String noteKey;
      @Nullable ResourceLocation effectId;
      boolean slashArt;

      void setRect(
         float x, float y, float w, float h,
         HitKind kind, String id, String label, int accentRgb,
         @Nullable String noteKey, @Nullable ResourceLocation effectId, boolean slashArt
      ) {
         this.circle = false;
         this.x = x;
         this.y = y;
         this.w = w;
         this.h = h;
         this.kind = kind;
         this.id = id;
         this.label = label;
         this.accentRgb = accentRgb;
         this.noteKey = noteKey;
         this.effectId = effectId;
         this.slashArt = slashArt;
      }

      void setCircle(float cx, float cy, float radius, String id, String label, int accentRgb) {
         this.circle = true;
         this.x = cx;
         this.y = cy;
         this.w = radius;
         this.h = radius;
         this.kind = HitKind.POD;
         this.id = id;
         this.label = label;
         this.accentRgb = accentRgb;
         this.noteKey = null;
         this.effectId = null;
         this.slashArt = false;
      }

      boolean contains(float mx, float my) {
         if (this.circle) {
            float dx = mx - this.x;
            float dy = my - this.y;
            return dx * dx + dy * dy <= this.w * this.w;
         }
         return mx >= this.x && mx <= this.x + this.w && my >= this.y && my <= this.y + this.h;
      }

      public float centerX() {
         return this.circle ? this.x : (this.x + this.w * 0.5F);
      }

      public float centerY() {
         return this.circle ? this.y : (this.y + this.h * 0.5F);
      }

      public HitKind kind() {
         return this.kind;
      }

      public String id() {
         return this.id;
      }

      public String label() {
         return this.label;
      }

      public int accentRgb() {
         return this.accentRgb;
      }

      @Nullable
      public String noteKey() {
         return this.noteKey;
      }

      @Nullable
      public ResourceLocation effectId() {
         return this.effectId;
      }

      public boolean slashArt() {
         return this.slashArt;
      }
   }

   /** 供四趟 GPU 着色器与渲染器消费的不可变帧级法则演示快照。 */
   public record ShowcaseState(
      int lawType,
      float lawProgress,
      float lawIntensity,
      float lawSeed,
      float originGuiX,
      float originGuiY,
      float dirX,
      float dirY,
      float panelShakeX,
      float panelShakeY,
      float bhAccretionSurge,
      float bhJetBoost,
      float bhFrostTint,
      float gravityBoost,
      float armPinch,
      float frostLock,
      float hexFreezeFactor,
      float soulCaptureGlow
   ) {
      public static final ShowcaseState IDLE = new ShowcaseState(
         0, 0.0F, 0.0F, 0.0F,
         0.0F, 0.0F, 0.7071F, 0.7071F,
         0.0F, 0.0F,
         0.0F, 0.0F, 0.0F,
         1.0F, 0.0F, 0.0F, 0.0F,
         0.0F
      );
   }

   /** 底部悬浮动态检视读数条（Readout Bar）的单帧文本与视觉元数据。 */
   public record ReadoutInfo(
      String plainText,
      int accentRgb,
      float progress01,
      boolean castingLaw,
      float textAlpha01,
      float textSlidePx,
      float shimmerProgress01,
      int shimmerAccentRgb,
      float marqueeAgeSec
   ) {
   }

   private final HitEntry[] hitPool = new HitEntry[MAX_HIT_ENTRIES];
   private int hitCount;

   // 当前悬停项缓存
   private String hoveredId = "";
   @Nullable private HitKind hoveredKind;
   private String hoveredLabel = "";
   private int hoveredAccentRgb = RGB_CYAN;
   @Nullable private String hoveredNoteKey;
   @Nullable private ResourceLocation hoveredEffectId;
   private boolean hoveredSlashArt;

   // 当前活跃法则演出时间轴
   private LawType activeLaw = LawType.NONE;
   private String activeLawLabel = "";
   private float lawAgeSec;
   private float lawDurationSec;
   private float lawOriginGuiX;
   private float lawOriginGuiY;
   private float lawDirX = 0.78F;
   private float lawDirY = 0.625F;
   private float lawSeed;
   private float castCooldownSec;
   private boolean stage1Fired;
   private boolean stage2Fired;
   private int castSequence = 1;

   // 落星捕获纯视觉微光（绝对不修改 NBT）
   private float soulCaptureGlow;

   // 底部动态检视读数条独立平滑淡入度（0=隐藏, 1=锁定展开）
   private float readoutReveal;

   // Readout 内容交叉淡入淡出、语义色渐变、长文本跑马灯与点击彩蛋扫光状态
   private String activeReadoutKey = "";
   private String displayedReadoutText = "";
   private int visualAccentRgb = RGB_CYAN;
   private float readoutTextAlpha = 1.0F;
   private boolean readoutFadingOut;
   private float readoutFadeDir = 1.0F;
   private float readoutMarqueeAgeSec;
   private float pendingReadoutDt;
   private float shimmerAgeSec = -1.0F;
   private int shimmerAccentRgb = RGB_CYAN;

   // 调试循环直演计时
   private float debugReloopTimer;
   private LawType lastDebugLaw = LawType.NONE;

   private StellarisTooltipShowcaseController() {
      for (int i = 0; i < MAX_HIT_ENTRIES; i++) {
         this.hitPool[i] = new HitEntry();
      }
   }

   /** 全量清空命中表、法则演示与观测计数（切屏/解锁/关闭容器时调用）。 */
   public void reset() {
      this.hitCount = 0;
      this.clearHover();
      this.activeLaw = LawType.NONE;
      this.activeLawLabel = "";
      this.lawAgeSec = 0.0F;
      this.lawDurationSec = 0.0F;
      this.castCooldownSec = 0.0F;
      this.stage1Fired = false;
      this.stage2Fired = false;
      this.soulCaptureGlow = 0.0F;
      this.readoutReveal = 0.0F;
      this.resetReadoutTransitionState();
      this.debugReloopTimer = 0.0F;
      this.lastDebugLaw = LawType.NONE;
   }

   private void resetReadoutTransitionState() {
      this.activeReadoutKey = "";
      this.displayedReadoutText = "";
      this.visualAccentRgb = RGB_CYAN;
      this.readoutTextAlpha = 1.0F;
      this.readoutFadingOut = false;
      this.readoutFadeDir = 1.0F;
      this.readoutMarqueeAgeSec = 0.0F;
      this.pendingReadoutDt = 0.0F;
      this.shimmerAgeSec = -1.0F;
      this.shimmerAccentRgb = RGB_CYAN;
   }

   /** 解除锁定时仅温和清空悬停与读数展开，允许正在收尾的法则动画随淡出残影自然消散。 */
   public void onUnpinned() {
      this.hitCount = 0;
      this.clearHover();
   }

   private void clearHover() {
      this.hoveredId = "";
      this.hoveredKind = null;
      this.hoveredLabel = "";
      this.hoveredAccentRgb = RGB_CYAN;
      this.hoveredNoteKey = null;
      this.hoveredEffectId = null;
      this.hoveredSlashArt = false;
   }

   /** 在渲染锁定态面板文字之前清空本帧命中框表。 */
   public void beginHitRegistration() {
      this.hitCount = 0;
   }

   public void registerRectHit(
      float x, float y, float w, float h,
      HitKind kind, String id, String label, int accentRgb,
      @Nullable String noteKey, @Nullable ResourceLocation effectId, boolean slashArt
   ) {
      if (this.hitCount >= MAX_HIT_ENTRIES || w <= 0.5F || h <= 0.5F) {
         return;
      }
      this.hitPool[this.hitCount++].setRect(x, y, w, h, kind, id, label, accentRgb, noteKey, effectId, slashArt);
   }

   public void registerPodHit(float cx, float cy, float radius) {
      if (this.hitCount >= MAX_HIT_ENTRIES || radius <= 2.0F) {
         return;
      }
      this.hitPool[this.hitCount++].setCircle(cx, cy, radius, "pod:blackhole", "Black Hole", RGB_ASTRO_GOLD);
   }

   @Nullable
   public HitEntry hitTest(float mouseX, float mouseY) {
      for (int i = this.hitCount - 1; i >= 0; i--) {
         HitEntry entry = this.hitPool[i];
         if (entry.contains(mouseX, mouseY)) {
            return entry;
         }
      }
      return null;
   }

   /** 锁定态每帧更新悬停项与冰晶微触音效（节流由音频引擎保证 >=75ms）。 */
   public void updateHover(boolean pinned, float mouseX, float mouseY) {
      if (!pinned) {
         this.clearHover();
         return;
      }
      HitEntry hit = this.hitTest(mouseX, mouseY);
      String nextId = hit != null ? hit.id : "";
      if (!Objects.equals(nextId, this.hoveredId)) {
         this.hoveredId = nextId;
         if (hit != null) {
            this.hoveredKind = hit.kind;
            this.hoveredLabel = hit.label;
            this.hoveredAccentRgb = hit.accentRgb;
            this.hoveredNoteKey = hit.noteKey;
            this.hoveredEffectId = hit.effectId;
            this.hoveredSlashArt = hit.slashArt;
         } else {
            this.clearHover();
         }
      }
   }

   public boolean isHovered(String id) {
      return !this.hoveredId.isEmpty() && this.hoveredId.equals(id);
   }

   public boolean isLawActive(LawType type) {
      return this.activeLaw == type && type != LawType.NONE;
   }

   public boolean isEffectActive(@Nullable ResourceLocation id) {
      if (this.activeLaw == LawType.NONE || id == null) {
         return false;
      }
      return LawType.fromEffectId(id) == this.activeLaw;
   }

   public float readoutReveal() {
      return this.readoutReveal;
   }

   public LawType activeLaw() {
      return this.activeLaw;
   }

   public String statusTag() {
      if (this.activeLaw == LawType.NONE) {
         return "IDLE";
      }
      float pct = this.lawDurationSec > 0.01F ? (this.lawAgeSec / this.lawDurationSec) * 100.0F : 0.0F;
      return String.format(Locale.ROOT, "%s(%.0f%%)", this.activeLaw.name(), Mth.clamp(pct, 0.0F, 100.0F));
   }

   /**
    * 锁定态左键点击路由：若命中「宇宙法则」芯片且法则演出开关开启，启动专属 4-Pass GPU 微缩演出；
    * 若命中其他词条，返回 {@code false} 交由控制器释放五声音阶液态水波。
    */
   public boolean tryHandleLawClick(
      float mouseX,
      float mouseY,
      StellarisStickyTooltipController.PinnedGeometry geom,
      boolean lawShowcaseEnabled,
      StageCallback cb
   ) {
      if (!lawShowcaseEnabled) {
         return false;
      }
      HitEntry hit = this.hitTest(mouseX, mouseY);
      if (hit == null || hit.kind != HitKind.LAW) {
         return false;
      }
      if (this.castCooldownSec > 0.0F) {
         return true;
      }
      LawType law = LawType.fromEffectId(hit.effectId);
      this.startLawShowcase(law, hit.label, hit.centerX(), hit.centerY(), geom, cb);
      return true;
   }

   /** 供常规左键点中法则或 `/stellaris debug test tooltip law_*` 启动一次完整的四趟法则演出。 */
   public void startLawShowcase(
      LawType law,
      String displayLabel,
      float originGuiX,
      float originGuiY,
      StellarisStickyTooltipController.PinnedGeometry geom,
      StageCallback cb
   ) {
      if (law == LawType.NONE) {
         return;
      }
      this.activeLaw = law;
      this.activeLawLabel = displayLabel != null ? displayLabel : "";
      this.lawAgeSec = 0.0F;
      this.lawDurationSec = law.durationSec;
      this.castCooldownSec = CAST_DEBOUNCE_SEC;
      this.stage1Fired = false;
      this.stage2Fired = false;
      this.castSequence++;
      this.lawSeed = ((this.castSequence * 0.61803399F) % 1.0F);
      this.shimmerAgeSec = 0.0F;
      this.shimmerAccentRgb = law.accentRgb;

      // 真空衰变·坍缩的原点锁定在黑洞观测舱中心（无观测舱时落回面板中心），使其 6 波长重绘波从黑洞舱穿过液颈横扫整块面板
      if (law == LawType.VACUUM_DECAY_COLLAPSE && geom.blackHoleEnabled()) {
         this.lawOriginGuiX = geom.podCenterX();
         this.lawOriginGuiY = geom.podCenterY();
      } else {
         this.lawOriginGuiX = originGuiX;
         this.lawOriginGuiY = originGuiY;
      }

      // 在 GL Y-up 坐标系下计算法则特征方向向量
      switch (law) {
         case COSMIC_STRING_CUT -> {
            // 斜贯全屏的居合斩线角度：每次连点轻微错开角度，保持凌厉对角张力（22°..42° 或 138°..158°）
            boolean flip = (this.castSequence & 1) == 0;
            float deg = flip ? (142.0F + (this.lawSeed - 0.5F) * 18.0F) : (30.0F + (this.lawSeed - 0.5F) * 18.0F);
            float rad = deg * Mth.DEG_TO_RAD;
            this.lawDirX = Mth.cos(rad);
            this.lawDirY = Mth.sin(rad);
         }
         case GAMMA_THUNDERBURST -> {
            // 指向右上天顶轨道炮炮口（GL Y-up：+X 右，+Y 上）
            float dx = 0.76F;
            float dy = 0.65F;
            float inv = 1.0F / Mth.sqrt(dx * dx + dy * dy);
            this.lawDirX = dx * inv;
            this.lawDirY = dy * inv;
         }
         case VACUUM_DECAY_COLLAPSE -> {
            float dx = (geom.mainX() + geom.mainW() * 0.5F) - this.lawOriginGuiX;
            float dy = -((geom.mainY() + geom.mainH() * 0.5F) - this.lawOriginGuiY);
            float len = Mth.sqrt(dx * dx + dy * dy);
            if (len > 1.0F) {
               this.lawDirX = dx / len;
               this.lawDirY = dy / len;
            } else {
               this.lawDirX = -1.0F;
               this.lawDirY = 0.0F;
            }
         }
         default -> {
            this.lawDirX = 0.7071F;
            this.lawDirY = 0.7071F;
         }
      }

      // 第 0 拍：立即触发起手波纹与力学响应
      switch (law) {
         case CURVATURE_RUPTURE -> {
            cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.98F);
            cb.addStarImpulse(1.15F);
         }
         case COSMIC_STRING_CUT -> {
            cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.58F);
         }
         case ENTROPY_DISSOLUTION -> {
            cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.74F);
         }
         case GAMMA_THUNDERBURST -> {
            cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.56F);
         }
         case VACUUM_DECAY_COLLAPSE -> {
            cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.84F);
            cb.spawnVacuumInfall();
         }
         case GENERIC_RESONANCE -> {
            cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.90F);
            cb.addStarImpulse(1.80F);
            cb.spawnResonanceMeteor();
         }
         default -> {
         }
      }
   }

   /** 黑洞观测舱捕获流星时的纯视觉共鸣回调（严禁修改武器真实 NBT 战绩）。 */
   public void onMeteorCaptured() {
      this.soulCaptureGlow = 1.0F;
   }

   /** 每渲染帧推进法则演出时间轴、中段节拍回调、落星余晖与底栏平滑展开度。 */
   public void tick(float dt, boolean pinnedNow, @Nullable StellarisStickyTooltipController.PinnedGeometry geom, StageCallback cb) {
      if (dt <= 0.0F) {
         return;
      }

      if (this.castCooldownSec > 0.0F) {
         this.castCooldownSec = Math.max(0.0F, this.castCooldownSec - dt);
      }

      float targetReadout = pinnedNow ? 1.0F : 0.0F;
      float rate = pinnedNow ? 9.5F : 15.0F;
      this.readoutReveal += (targetReadout - this.readoutReveal) * (1.0F - (float)Math.exp(-dt * rate));
      if (Math.abs(targetReadout - this.readoutReveal) < 0.002F) {
         this.readoutReveal = targetReadout;
      }

      if (this.shimmerAgeSec >= 0.0F) {
         this.shimmerAgeSec += dt;
         if (this.shimmerAgeSec >= SHIMMER_DURATION_SEC) {
            this.shimmerAgeSec = -1.0F;
         }
      }

      if (!pinnedNow && this.readoutReveal <= 0.005F) {
         this.resetReadoutTransitionState();
      } else {
         this.pendingReadoutDt = Math.min(0.08F, this.pendingReadoutDt + dt);
      }

      if (this.soulCaptureGlow > 0.001F) {
         this.soulCaptureGlow *= (float)Math.exp(-dt * 2.6F);
         if (this.soulCaptureGlow < 0.002F) {
            this.soulCaptureGlow = 0.0F;
         }
      }

      if (this.activeLaw == LawType.NONE) {
         return;
      }

      this.lawAgeSec += dt;

      // 分招精准触发中段关键节拍（严格一次性，帧率无关）
      switch (this.activeLaw) {
         case CURVATURE_RUPTURE -> {
            if (!this.stage1Fired && this.lawAgeSec >= 0.28F) {
               this.stage1Fired = true;
               cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.76F);
            }
            if (!this.stage2Fired && this.lawAgeSec >= 0.56F) {
               this.stage2Fired = true;
               cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.54F);
            }
         }
         case COSMIC_STRING_CUT -> {
            // 0.38s 居合崩断瞬间：释放两道沿斩线张开的高能锐利水波并推动星盘与浑天仪回震
            if (!this.stage1Fired && this.lawAgeSec >= 0.38F) {
               this.stage1Fired = true;
               float offsetX = this.lawDirX * 36.0F;
               float offsetY = -this.lawDirY * 36.0F; // GL Y-up 转 GUI Y-down
               cb.pushRipple(this.lawOriginGuiX + offsetX, this.lawOriginGuiY + offsetY, 0.96F);
               cb.pushRipple(this.lawOriginGuiX - offsetX, this.lawOriginGuiY - offsetY, 0.86F);
               cb.addStarImpulse(1.65F);
               cb.addArmillaryImpulse(1.75F);
            }
         }
         case ENTROPY_DISSOLUTION -> {
            // 0.55s 寒霜碎裂瞬间：解除时间冻结，爆裂 3 颗极寒冰白细流星、两道碎裂波与 +3.6 rad/s 反转爆旋
            if (!this.stage1Fired && this.lawAgeSec >= 0.55F) {
               this.stage1Fired = true;
               cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.96F);
               if (geom != null) {
                  cb.pushRipple(geom.mainX() + geom.mainW() * 0.5F, geom.mainY() + geom.mainH() * 0.5F, 0.78F);
               }
               cb.addStarImpulse(3.60F);
               cb.addArmillaryImpulse(2.10F);
               cb.spawnCryoShards(this.lawOriginGuiX, this.lawOriginGuiY);
            }
         }
         case GAMMA_THUNDERBURST -> {
            // 0.24s 轨道炮贯地瞬间：6 颗金白伽马流星齐射 + 右上倒角与芯片双金波 + 浑天仪震荡
            if (!this.stage1Fired && this.lawAgeSec >= 0.24F) {
               this.stage1Fired = true;
               cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.98F);
               if (geom != null) {
                  cb.pushRipple(geom.mainX() + geom.mainW() - 22.0F, geom.mainY() + 18.0F, 0.86F);
               }
               cb.addStarImpulse(1.45F);
               cb.addArmillaryImpulse(2.25F);
               cb.triggerPinFlash(0.72F);
               cb.spawnGammaVolley(this.lawOriginGuiX, this.lawOriginGuiY);
            }
         }
         case VACUUM_DECAY_COLLAPSE -> {
            // 0.58s 伪真空相变现实重绘爆发：浑天仪轰然外扩过冲 + 3 连深水波自黑洞舱穿液颈扫过主面板！
            if (!this.stage1Fired && this.lawAgeSec >= 0.58F) {
               this.stage1Fired = true;
               cb.addArmillaryImpulse(5.20F);
               cb.triggerPinFlash(1.0F);
               cb.addStarImpulse(2.40F);
               cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 1.0F);
               if (geom != null) {
                  float midX = (this.lawOriginGuiX + geom.mainX() + geom.mainW() * 0.5F) * 0.5F;
                  float midY = (this.lawOriginGuiY + geom.mainY() + geom.mainH() * 0.5F) * 0.5F;
                  cb.pushRipple(midX, midY, 0.88F);
               }
            }
            if (!this.stage2Fired && this.lawAgeSec >= 0.74F && geom != null) {
               this.stage2Fired = true;
               cb.pushRipple(geom.mainX() + geom.mainW() * 0.5F, geom.mainY() + geom.mainH() * 0.5F, 0.82F);
            }
         }
         case GENERIC_RESONANCE -> {
            if (!this.stage1Fired && this.lawAgeSec >= 0.26F) {
               this.stage1Fired = true;
               cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.56F);
            }
         }
         default -> {
         }
      }

      if (this.lawAgeSec >= this.lawDurationSec) {
         this.activeLaw = LawType.NONE;
         this.activeLawLabel = "";
         this.lawAgeSec = 0.0F;
         this.lawDurationSec = 0.0F;
      }
   }

   /** 供 `/stellaris debug test tooltip law_*` 调试预览循环自动演播对应宇宙法则。 */
   public void tickDebugLawLoop(
      float dt,
      LawType desiredLaw,
      StellarisStickyTooltipController.PinnedGeometry geom,
      StageCallback cb
   ) {
      if (desiredLaw == LawType.NONE) {
         this.lastDebugLaw = LawType.NONE;
         this.debugReloopTimer = 0.0F;
         return;
      }
      if (this.lastDebugLaw != desiredLaw) {
         this.lastDebugLaw = desiredLaw;
         this.debugReloopTimer = 0.0F;
         this.activeLaw = LawType.NONE;
      }
      if (this.activeLaw == LawType.NONE) {
         this.debugReloopTimer -= dt;
         if (this.debugReloopTimer <= 0.0F) {
            float ox = geom.mainX() + geom.mainW() * 0.36F;
            float oy = geom.mainY() + 144.0F;
            if (desiredLaw == LawType.COSMIC_STRING_CUT) {
               ox = geom.mainX() + geom.mainW() * 0.52F;
            } else if (desiredLaw == LawType.ENTROPY_DISSOLUTION) {
               ox = geom.mainX() + geom.mainW() * 0.78F;
            } else if (desiredLaw == LawType.GAMMA_THUNDERBURST) {
               ox = geom.mainX() + geom.mainW() * 0.28F;
               oy = geom.mainY() + 158.0F;
            }
            this.startLawShowcase(desiredLaw, Component.translatable(lawTitleKey(desiredLaw)).getString(), ox, oy, geom, cb);
            this.debugReloopTimer = 0.72F;
         }
      }
   }

   /** 根据当前法则演播进度计算平滑的 GPU 参数、黑洞响应、引力倍率、星盘收缩与微颤偏移。 */
   public ShowcaseState snapshotState() {
      if (this.activeLaw == LawType.NONE || this.lawDurationSec <= 0.01F) {
         if (this.soulCaptureGlow <= 0.002F) {
            return ShowcaseState.IDLE;
         }
         return new ShowcaseState(
            0, 0.0F, 0.0F, 0.0F,
            0.0F, 0.0F, 0.7071F, 0.7071F,
            0.0F, 0.0F,
            0.0F, 0.0F, 0.0F,
            1.0F, 0.0F, 0.0F, 0.0F,
            this.soulCaptureGlow
         );
      }

      float t = this.lawAgeSec;
      float dur = this.lawDurationSec;
      float p = Mth.clamp(t / dur, 0.0F, 1.0F);
      float intensity = smoothstep(0.0F, 0.05F, p) * (1.0F - smoothstep(0.84F, 1.0F, p));

      float shakeX = 0.0F;
      float shakeY = 0.0F;
      float bhSurge = 0.0F;
      float bhJet = 0.0F;
      float bhFrost = 0.0F;
      float gravBoost = 1.0F;
      float armPinch = 0.0F;
      float frostLock = 0.0F;
      float hexFreeze = 0.0F;

      switch (this.activeLaw) {
         case CURVATURE_RUPTURE -> {
            bhSurge = 0.35F * intensity * (0.65F + 0.35F * Mth.sin(t * 7.5F));
            armPinch = 0.018F * Mth.sin(p * Mth.TWO_PI * 1.5F) * intensity;
         }
         case COSMIC_STRING_CUT -> {
            float snapPulse = (float)Math.exp(-Math.pow((t - 0.38F) / 0.14F, 2.0));
            bhSurge = 0.42F * snapPulse;
         }
         case ENTROPY_DISSOLUTION -> {
            // 0~0.55s 迅速制动冻结，0.55s 碎裂解除锁止，寒霜色温缓缓退去
            float freezeIn = smoothstep(0.0F, 0.14F, t);
            float unfreeze = 1.0F - smoothstep(0.54F, 0.62F, t);
            frostLock = freezeIn * unfreeze;
            hexFreeze = frostLock * 0.94F;
            bhFrost = smoothstep(0.05F, 0.35F, t) * (1.0F - smoothstep(1.35F, 2.05F, t));
         }
         case GAMMA_THUNDERBURST -> {
            // 0.24s 爆发双极相对论伽马喷流（jetBoost 达 1.80 → 2.8× 总喷流光强！）
            float blast = smoothstep(0.20F, 0.28F, t) * (1.0F - smoothstep(0.75F, 1.85F, t));
            bhJet = 1.80F * blast;
            bhSurge = 0.72F * blast;
         }
         case VACUUM_DECAY_COLLAPSE -> {
            // 0~0.42s 蓄力向心收缩 -6% + 3.2× 超强黑洞引力 + 0.06~0.41s 阻尼微颤 (±1.3 GUI px)
            float inhale = smoothstep(0.0F, 0.12F, t) * (1.0F - smoothstep(0.42F, 0.58F, t));
            armPinch = -0.062F * inhale;
            gravBoost = 1.0F + 2.20F * smoothstep(0.0F, 0.10F, t) * (1.0F - smoothstep(0.60F, 0.90F, t));

            if (t >= 0.06F && t <= 0.41F) {
               float uSh = (t - 0.06F) / 0.35F;
               float amp = 1.30F * smoothstep(0.0F, 0.16F, uSh) * (1.0F - smoothstep(0.45F, 1.0F, uSh));
               shakeX = Mth.sin(t * 78.0F + this.lawSeed * 6.28F) * amp;
               shakeY = Mth.cos(t * 94.0F + 1.3F) * amp * 0.78F;
            }

            // 0.42~1.85s 类星体吸积与双极喷流过载（经着色器 AgX 压肩保深空色度不洗白）
            float quasar = smoothstep(0.40F, 0.62F, t) * (1.0F - smoothstep(1.45F, 2.50F, t));
            bhSurge = 1.40F * quasar;
            bhJet = 1.45F * quasar;
         }
         case GENERIC_RESONANCE -> {
            bhSurge = 0.22F * intensity;
         }
         default -> {
         }
      }

      return new ShowcaseState(
         this.activeLaw.shaderCode,
         p,
         intensity,
         this.lawSeed,
         this.lawOriginGuiX,
         this.lawOriginGuiY,
         this.lawDirX,
         this.lawDirY,
         shakeX,
         shakeY,
         bhSurge,
         bhJet,
         bhFrost,
         gravBoost,
         armPinch,
         frostLock,
         hexFreeze,
         this.soulCaptureGlow
      );
   }

   /** 按优先级解析底部悬浮动态检视读数条（Readout Bar）的单帧文本与过渡动效元数据。 */
   public ReadoutInfo resolveReadout(float podZoom, boolean preferArt, boolean liveBhAllowed) {
      String zoomStr = String.format(Locale.ROOT, "%.2fx", podZoom);

      String targetKey;
      Component targetComp;
      int targetAccentRgb;
      float progress01 = -1.0F;
      boolean castingLaw = false;

      // 优先级 1：正在演播宇宙法则微缩奇观
      if (this.activeLaw != LawType.NONE && this.lawDurationSec > 0.01F) {
         progress01 = Mth.clamp(this.lawAgeSec / this.lawDurationSec, 0.0F, 1.0F);
         castingLaw = true;
         String lawName = this.activeLawLabel.isEmpty()
            ? Component.translatable(lawTitleKey(this.activeLaw)).getString()
            : this.activeLawLabel;
         Component sub = Component.translatable("item.annihilationblade.infinity_stellaris.tooltip.readout.cast." + this.activeLaw.keySlug);
         targetKey = "CAST:" + this.activeLaw.name() + ":" + this.castSequence;
         targetComp = Component.translatable(
            "item.annihilationblade.infinity_stellaris.tooltip.readout.casting",
            lawName,
            sub
         );
         targetAccentRgb = this.activeLaw.accentRgb;
      } else if (this.hoveredKind != null) {
         // 优先级 2：当前光标悬停在锁定面板的具体词条或黑洞观测舱上
         switch (this.hoveredKind) {
            case POD -> {
               boolean artNow = !liveBhAllowed || preferArt;
               Component modeComp = Component.translatable(
                  artNow
                     ? "item.annihilationblade.infinity_stellaris.tooltip.readout.pod_mode.art"
                     : "item.annihilationblade.infinity_stellaris.tooltip.readout.pod_mode.live"
               );
               targetKey = "POD:" + (artNow ? "ART" : "LIVE");
               targetComp = Component.translatable(
                  "item.annihilationblade.infinity_stellaris.tooltip.readout.pod",
                  modeComp,
                  zoomStr
               );
               targetAccentRgb = RGB_ASTRO_GOLD;
            }
            case LAW -> {
               targetKey = "LAW:" + this.hoveredId;
               targetComp = this.hoveredNoteKey != null
                  ? Component.translatable(this.hoveredNoteKey)
                  : Component.translatable("item.annihilationblade.infinity_stellaris.tooltip.readout.law_external", this.hoveredLabel);
               targetAccentRgb = this.hoveredAccentRgb;
            }
            case ENCHANT -> {
               targetKey = "ENCHANT:" + this.hoveredId;
               targetComp = this.hoveredNoteKey != null
                  ? Component.translatable(this.hoveredNoteKey)
                  : Component.translatable("item.annihilationblade.infinity_stellaris.tooltip.readout.enchant_external", this.hoveredLabel);
               targetAccentRgb = this.hoveredNoteKey != null ? this.hoveredAccentRgb : RGB_ICE_AZURE;
            }
            case AUTHORITY, STAT -> {
               if (this.hoveredNoteKey != null) {
                  targetKey = "NOTE:" + this.hoveredId;
                  targetComp = Component.translatable(this.hoveredNoteKey);
                  targetAccentRgb = this.hoveredAccentRgb;
               } else {
                  targetKey = "DEFAULT";
                  targetComp = Component.translatable("item.annihilationblade.infinity_stellaris.tooltip.readout.default", zoomStr);
                  targetAccentRgb = RGB_CYAN;
               }
            }
            default -> {
               targetKey = "DEFAULT";
               targetComp = Component.translatable("item.annihilationblade.infinity_stellaris.tooltip.readout.default", zoomStr);
               targetAccentRgb = RGB_CYAN;
            }
         }
      } else {
         // 优先级 3：锁定态默认观测状态
         targetKey = "DEFAULT";
         targetComp = Component.translatable(
            "item.annihilationblade.infinity_stellaris.tooltip.readout.default",
            zoomStr
         );
         targetAccentRgb = RGB_CYAN;
      }

      String targetPlain = ChatFormatting.stripFormatting(targetComp.getString());
      if (targetPlain == null) {
         targetPlain = "";
      }

      float dt = this.pendingReadoutDt;
      this.pendingReadoutDt = 0.0F;

      if (this.activeReadoutKey.isEmpty()) {
         this.activeReadoutKey = targetKey;
         this.displayedReadoutText = targetPlain;
         this.visualAccentRgb = targetAccentRgb;
         this.readoutTextAlpha = 1.0F;
         this.readoutFadingOut = false;
         this.readoutMarqueeAgeSec = 0.0F;
      } else {
         if (!Objects.equals(targetKey, this.activeReadoutKey)) {
            this.readoutFadingOut = true;
            this.readoutFadeDir = "DEFAULT".equals(targetKey) ? -1.0F : 1.0F;
         } else {
            if (this.readoutFadingOut) {
               this.readoutFadingOut = false;
            }
            this.displayedReadoutText = targetPlain;
         }

         if (dt > 0.0F) {
            float colorBlend = 1.0F - (float)Math.exp(-dt * READOUT_COLOR_LERP_RATE);
            this.visualAccentRgb = lerpRgb(this.visualAccentRgb, targetAccentRgb, colorBlend);

            if (this.readoutFadingOut) {
               this.readoutTextAlpha = Math.max(0.0F, this.readoutTextAlpha - dt / READOUT_FADE_OUT_SEC);
               if (this.readoutTextAlpha <= 0.001F) {
                  this.activeReadoutKey = targetKey;
                  this.displayedReadoutText = targetPlain;
                  this.readoutTextAlpha = 0.0F;
                  this.readoutFadingOut = false;
                  this.readoutMarqueeAgeSec = 0.0F;
               }
            } else if (this.readoutTextAlpha < 1.0F) {
               this.readoutTextAlpha = Math.min(1.0F, this.readoutTextAlpha + dt / READOUT_FADE_IN_SEC);
            }

            if (!this.readoutFadingOut && this.readoutTextAlpha > 0.25F) {
               this.readoutMarqueeAgeSec += dt;
            }
         }
      }

      float a = Mth.clamp(this.readoutTextAlpha, 0.0F, 1.0F);
      float easedAlpha = a * a * (3.0F - 2.0F * a);
      float textSlidePx = this.readoutFadingOut
         ? -1.5F * (1.0F - easedAlpha) * this.readoutFadeDir
         : 1.8F * (1.0F - easedAlpha) * this.readoutFadeDir;
      float shimmerProgress = this.shimmerAgeSec >= 0.0F
         ? Mth.clamp(this.shimmerAgeSec / SHIMMER_DURATION_SEC, 0.0F, 1.0F)
         : -1.0F;

      return new ReadoutInfo(
         this.displayedReadoutText,
         this.visualAccentRgb,
         progress01,
         castingLaw,
         easedAlpha,
         textSlidePx,
         shimmerProgress,
         this.shimmerAccentRgb,
         this.readoutMarqueeAgeSec
      );
   }

   private static int lerpRgb(int from, int to, float blend) {
      float t = Mth.clamp(blend, 0.0F, 1.0F);
      int r = Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
      int g = Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
      int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
      return r << 16 | g << 8 | b;
   }

   /** 为 5 大原生宇宙法则返回对应的四语言短注键（外部 SE/SA 返回 {@code null} 以触发自动兜底模板）。 */
   @Nullable
   public static String noteKeyForLaw(@Nullable ResourceLocation id) {
      if (id == null) {
         return null;
      }
      return switch (id.getPath()) {
         case "curvature_rupture" -> "item.annihilationblade.infinity_stellaris.tooltip.note.law.curvature_rupture";
         case "cosmic_string_cut" -> "item.annihilationblade.infinity_stellaris.tooltip.note.law.cosmic_string_cut";
         case "entropy_dissolution" -> "item.annihilationblade.infinity_stellaris.tooltip.note.law.entropy_dissolution";
         case "gamma_thunderburst" -> "item.annihilationblade.infinity_stellaris.tooltip.note.law.gamma_thunderburst";
         case "vacuum_decay_collapse" -> "item.annihilationblade.infinity_stellaris.tooltip.note.law.vacuum_decay_collapse";
         default -> null;
      };
   }

   /** 为无尽星空 15 条原生附魔返回对应的四语言诗意回路短注键（外部附魔返回 {@code null} 自动兜底）。 */
   @Nullable
   public static String noteKeyForEnchantment(@Nullable String registryId) {
      if (registryId == null) {
         return null;
      }
      return switch (registryId) {
         case "minecraft:sharpness" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.sharpness";
         case "minecraft:smite" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.smite";
         case "minecraft:bane_of_arthropods" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.bane_of_arthropods";
         case "minecraft:knockback" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.knockback";
         case "minecraft:looting" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.looting";
         case "minecraft:sweeping" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.sweeping";
         case "minecraft:power" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.power";
         case "minecraft:punch" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.punch";
         case "minecraft:infinity" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.infinity";
         case "minecraft:quick_charge" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.quick_charge";
         case "minecraft:multishot" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.multishot";
         case "minecraft:piercing" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.piercing";
         case "minecraft:unbreaking" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.unbreaking";
         case "minecraft:mending" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.mending";
         case "minecraft:thorns" -> "item.annihilationblade.infinity_stellaris.tooltip.note.enchant.thorns";
         default -> null;
      };
   }

   private static String lawTitleKey(LawType law) {
      return switch (law) {
         case CURVATURE_RUPTURE -> "se.annihilationblade.curvature_rupture";
         case COSMIC_STRING_CUT -> "se.annihilationblade.cosmic_string_cut";
         case ENTROPY_DISSOLUTION -> "se.annihilationblade.entropy_dissolution";
         case GAMMA_THUNDERBURST -> "se.annihilationblade.gamma_thunderburst";
         case VACUUM_DECAY_COLLAPSE -> "slash_art.annihilationblade.vacuum_decay_collapse";
         default -> "item.annihilationblade.infinity_stellaris";
      };
   }

   private static float smoothstep(float e0, float e1, float x) {
      float t = Mth.clamp((x - e0) / Math.max(e1 - e0, 1.0E-5F), 0.0F, 1.0F);
      return t * t * (3.0F - 2.0F * t);
   }
}
