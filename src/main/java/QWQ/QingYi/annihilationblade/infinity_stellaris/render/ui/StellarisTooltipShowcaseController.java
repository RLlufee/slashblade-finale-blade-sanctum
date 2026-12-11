package QWQ.QingYi.annihilationblade.infinity_stellaris.render.ui;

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

   public static final int MAX_GAMMA_CANNONS = 8;
   public static final int GAMMA_CANNON_STRIDE = 12;

   static final int MAX_HIT_ENTRIES = 64;
   static final float CAST_DEBOUNCE_SEC = 0.16F;
   static final float READOUT_FADE_OUT_SEC = 0.085F;
   static final float READOUT_FADE_IN_SEC = 0.145F;
   static final float READOUT_COLOR_LERP_RATE = 14.0F;
   static final float SHIMMER_DURATION_SEC = 0.56F;

   // Step 7.5 纯深空蓝青金白色板（0% 粉紫）
   static final int RGB_CYAN = 0x1DF5FF;
   static final int RGB_STAR_WHITE = 0xEFFBFF;
   static final int RGB_ROYAL_BLUE = 0x2E7BFF;
   static final int RGB_ICE_AZURE = 0x62E8FF;
   static final int RGB_ASTRO_GOLD = 0xFFB84D;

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
      CURVATURE_RUPTURE(1, 2.35F, "curvature_rupture", RGB_ROYAL_BLUE),
      COSMIC_STRING_CUT(2, 1.95F, "cosmic_string_cut", RGB_STAR_WHITE),
      ENTROPY_DISSOLUTION(3, 2.25F, "entropy_dissolution", RGB_CYAN),
      GAMMA_THUNDERBURST(4, 3.40F, "gamma_thunderburst", RGB_ASTRO_GOLD),
      VACUUM_DECAY_COLLAPSE(5, 2.95F, "vacuum_decay_collapse", RGB_ASTRO_GOLD),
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

      void spawnGammaBeamSparks(float cannonGuiX, float cannonGuiY, float dirGuiX, float dirGuiY, int count, boolean grazeBlackHole);

      void spawnVacuumInfall();

      void spawnVacuumEscape(float originGuiX, float originGuiY);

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

   /** 供六趟 GPU 着色器（Pass -2/-1/2/3/4/5）与渲染器消费的不可变帧级法则演示快照。 */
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
      float bhSpinFreeze,
      float bhCollapsePinch,
      float bhTidalPulse,
      float bhGammaOverdrive,
      float gravityBoost,
      float meteorTimeScale,
      float armPinch,
      float frostLock,
      float hexFreezeFactor,
      float topOverlayIntensity,
      float soulCaptureGlow,
      @Nullable float[] gammaCannonPacked,
      int gammaCannonCount,
      float gammaFocusGuiX,
      float gammaFocusGuiY,
      float gammaImpactAgeSec,
      float gammaImpactStrength,
      float gammaCursorHitFlash
   ) {
      public static final ShowcaseState IDLE = new ShowcaseState(
         0, 0.0F, 0.0F, 0.0F,
         0.0F, 0.0F, 0.7071F, 0.7071F,
         0.0F, 0.0F,
         0.0F, 0.0F, 0.0F,
         0.0F, 0.0F, 0.0F, 0.0F,
         1.0F, 1.0F, 0.0F, 0.0F, 0.0F,
         0.0F,
         0.0F,
         null, 0,
         0.0F, 0.0F, -1.0F, 0.0F, 0.0F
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



   final HitEntry[] hitPool = new HitEntry[MAX_HIT_ENTRIES];
   int hitCount;

   // 伽马霆爆：8 槽 0-GC 星穹龙骸轨道炮阵列、真随机战术布阵与动态交叉爆心/光标受击状态
   final StellarisTooltipGammaArray.GammaCannonSlot[] gammaCannons = new StellarisTooltipGammaArray.GammaCannonSlot[MAX_GAMMA_CANNONS];
   final float[] gammaCannonBuf = new float[MAX_GAMMA_CANNONS * GAMMA_CANNON_STRIDE];
   final float[] gammaWave1Angles = new float[4];
   final float[] gammaWave1Extra = new float[4];
   float gammaRingBaseAng;
   int gammaRingDir = 1;
   int gammaRingStart;
   int gammaSovereignPattern;
   int lastSovereignPattern = -1;
   float gammaSovJitterA;
   float gammaSovJitterB;
   int lawRngState = (int)(System.nanoTime() ^ 0x57E11A9FL);
   float lastLawSeed = -1.0F;
   int gammaWaveMask;
   float gammaLiveMouseX = Float.NaN;
   float gammaLiveMouseY = Float.NaN;
   float gammaStartMouseX = Float.NaN;
   float gammaStartMouseY = Float.NaN;
   boolean gammaUserMovedMouse;
   float gammaFocusGuiX;
   float gammaFocusGuiY;
   float gammaImpactAgeSec = -1.0F;
   float gammaImpactStrength;
   float gammaCursorHitFlash;
   float gammaCursorSparkCooldown;
   float gammaKickShakeX;
   float gammaKickShakeY;
   float gammaKickShakeAge = 1.0F;
   float gammaKickShakeAmp;
   float gammaOverlayPulse;
   boolean gammaOverdriveFired;
   boolean gammaDebugSyntheticCursor;

   // 当前悬停项缓存
   String hoveredId = "";
   @Nullable HitKind hoveredKind;
   String hoveredLabel = "";
   int hoveredAccentRgb = RGB_CYAN;
   @Nullable String hoveredNoteKey;
   @Nullable ResourceLocation hoveredEffectId;
   boolean hoveredSlashArt;

   // 当前活跃法则演出时间轴
   LawType activeLaw = LawType.NONE;
   String activeLawLabel = "";
   float lawAgeSec;
   float lawDurationSec;
   float lawOriginGuiX;
   float lawOriginGuiY;
   float lawDirX = 0.78F;
   float lawDirY = 0.625F;
   float lawSeed;
   float castCooldownSec;
   boolean stage1Fired;
   boolean stage2Fired;
   boolean stage3Fired;
   int castSequence = 1;

   // 落星捕获纯视觉微光（绝对不修改 NBT）
   float soulCaptureGlow;

   // 底部动态检视读数条独立平滑淡入度（0=隐藏, 1=锁定展开）
   float readoutReveal;

   // Readout 内容交叉淡入淡出、语义色渐变、长文本跑马灯与点击彩蛋扫光状态
   String activeReadoutKey = "";
   String displayedReadoutText = "";
   int visualAccentRgb = RGB_CYAN;
   float readoutTextAlpha = 1.0F;
   boolean readoutFadingOut;
   float readoutFadeDir = 1.0F;
   float readoutMarqueeAgeSec;
   float pendingReadoutDt;
   float shimmerAgeSec = -1.0F;
   int shimmerAccentRgb = RGB_CYAN;

   // 调试循环直演计时
   float debugReloopTimer;
   LawType lastDebugLaw = LawType.NONE;

   private StellarisTooltipShowcaseController() {
      for (int i = 0; i < MAX_HIT_ENTRIES; i++) {
         this.hitPool[i] = new HitEntry();
      }
      for (int i = 0; i < MAX_GAMMA_CANNONS; i++) {
         this.gammaCannons[i] = new StellarisTooltipGammaArray.GammaCannonSlot();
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
      this.stage3Fired = false;
      this.soulCaptureGlow = 0.0F;
      this.readoutReveal = 0.0F;
      StellarisTooltipGammaArray.clearGammaArray(this);
      this.resetReadoutTransitionState();
      this.debugReloopTimer = 0.0F;
      this.lastDebugLaw = LawType.NONE;
   }

   void resetReadoutTransitionState() {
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

   void clearHover() {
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
      this.stage3Fired = false;
      this.castSequence++;
      this.lawSeed = this.rollFreshLawSeed();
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
            // 星穹龙骸轨道炮阵列初始化：随机抽取本场追猎方位、环阵偏转/轮向与压轴双龙王阵型
            StellarisTooltipGammaArray.clearGammaArray(this);
            StellarisTooltipGammaArray.rollGammaFormation(this);
            this.gammaFocusGuiX = originGuiX;
            this.gammaFocusGuiY = originGuiY;
            this.gammaStartMouseX = Float.isNaN(this.gammaLiveMouseX) ? originGuiX : this.gammaLiveMouseX;
            this.gammaStartMouseY = Float.isNaN(this.gammaLiveMouseY) ? originGuiY : this.gammaLiveMouseY;
            this.gammaUserMovedMouse = false;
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
            cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.52F);
            cb.addStarImpulse(0.55F);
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

   /** 由粘滞控制器每帧同步当前 GUI 逻辑鼠标坐标，供伽马霆爆 2.0 星穹龙骸炮实时追锁光标。 */
   public void updateLiveCursor(float mouseGuiX, float mouseGuiY, boolean syntheticDebug) {
      this.gammaDebugSyntheticCursor = syntheticDebug;
      if (!Float.isNaN(this.gammaStartMouseX) && this.activeLaw == LawType.GAMMA_THUNDERBURST) {
         float dx = mouseGuiX - this.gammaStartMouseX;
         float dy = mouseGuiY - this.gammaStartMouseY;
         if (dx * dx + dy * dy > 14.0F * 14.0F) {
            this.gammaUserMovedMouse = true;
         }
      }
      this.gammaLiveMouseX = mouseGuiX;
      this.gammaLiveMouseY = mouseGuiY;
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
            // 第一幕 0.46s：三虫洞三角撕裂阵首座主虫洞开启，激发液面与星盘反旋牵引
            if (!this.stage1Fired && this.lawAgeSec >= 0.46F) {
               this.stage1Fired = true;
               cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.88F);
               cb.addStarImpulse(-1.15F);
               cb.triggerPinFlash(0.42F);
            }
            // 第二幕 0.72s：三虫洞全开与右侧黑洞四体引力共振，激发主面板与黑洞双波纹与流星弯折
            if (!this.stage2Fired && this.lawAgeSec >= 0.72F) {
               this.stage2Fired = true;
               if (geom != null) {
                  cb.pushRipple(geom.mainX() + geom.mainW() * 0.5F, geom.mainY() + geom.mainH() * 0.5F, 0.90F);
                  if (geom.blackHoleEnabled()) {
                     cb.pushRipple(geom.podCenterX(), geom.podCenterY(), 0.78F);
                  }
               } else {
                  cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.90F);
               }
               cb.addArmillaryImpulse(-2.10F);
               cb.spawnResonanceMeteor();
            }
            // 第四幕 1.42s：三座虫洞同步满弓崩断！爆发全屏三源四极引力波干涉与浑天仪强弹性外扩
            if (!this.stage3Fired && this.lawAgeSec >= 1.42F) {
               this.stage3Fired = true;
               cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 1.0F);
               if (geom != null) {
                  cb.pushRipple(geom.mainX() + geom.mainW() * 0.5F, geom.mainY() + geom.mainH() * 0.5F, 0.94F);
                  if (geom.blackHoleEnabled()) {
                     cb.pushRipple(geom.podCenterX(), geom.podCenterY(), 0.88F);
                  }
               }
               cb.addArmillaryImpulse(4.20F);
               cb.addStarImpulse(2.65F);
               cb.triggerPinFlash(0.95F);
            }
         }
         case COSMIC_STRING_CUT -> {
            // 第一幕 0.22s：连斩织网中段交错轻波
            if (!this.stage1Fired && this.lawAgeSec >= 0.22F) {
               this.stage1Fired = true;
               if (geom != null) {
                  cb.pushRipple(geom.mainX() + geom.mainW() * 0.5F, geom.mainY() + geom.mainH() * 0.5F, 0.46F);
               } else {
                  cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 0.46F);
               }
            }
            // 第二幕 0.62s：主刀横贯全屏劈开瞬间，沿斩线激发双侧激波并驱动星盘跃动
            if (!this.stage2Fired && this.lawAgeSec >= 0.62F) {
               this.stage2Fired = true;
               float offsetX = this.lawDirX * 38.0F;
               float offsetY = -this.lawDirY * 38.0F; // GL Y-up 转 GUI Y-down
               cb.pushRipple(this.lawOriginGuiX + offsetX, this.lawOriginGuiY + offsetY, 0.96F);
               cb.pushRipple(this.lawOriginGuiX - offsetX, this.lawOriginGuiY - offsetY, 0.88F);
               cb.addStarImpulse(1.55F);
               cb.addArmillaryImpulse(1.75F);
               cb.triggerPinFlash(0.56F);
            }
            // 第三幕 1.355s：咔哒收刀闭合瞬间，释放奇点闭合水波、浑天仪弹震与反向制动脉冲
            if (!this.stage3Fired && this.lawAgeSec >= 1.355F) {
               this.stage3Fired = true;
               float cx = geom != null ? (geom.mainX() + geom.mainW() * 0.5F) : this.lawOriginGuiX;
               float cy = geom != null ? (geom.mainY() + geom.mainH() * 0.5F) : this.lawOriginGuiY;
               cb.pushRipple(cx, cy, 0.92F);
               cb.addArmillaryImpulse(2.25F);
               cb.addStarImpulse(-1.15F);
               cb.triggerPinFlash(0.78F);
            }
         }
         case ENTROPY_DISSOLUTION -> {
            // 第一幕末 0.68s：0.00 K 绝对停拍切入，极微冷锁脉冲
            if (!this.stage1Fired && this.lawAgeSec >= 0.68F) {
               this.stage1Fired = true;
               cb.triggerPinFlash(0.32F);
            }
            // 第三幕 0.84s：全屏 Voronoi 晶面崩碎 + 黑洞冰青复燃闪回 + 5 颗极寒霜钻流星迸射 + +4.2 rad/s 反转爆旋
            if (!this.stage2Fired && this.lawAgeSec >= 0.84F) {
               this.stage2Fired = true;
               cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 1.0F);
               if (geom != null) {
                  cb.pushRipple(geom.mainX() + geom.mainW() * 0.5F, geom.mainY() + geom.mainH() * 0.5F, 0.88F);
                  if (geom.blackHoleEnabled()) {
                     cb.pushRipple(geom.podCenterX(), geom.podCenterY(), 0.78F);
                  }
               }
               cb.addStarImpulse(4.20F);
               cb.addArmillaryImpulse(2.95F);
               cb.triggerPinFlash(0.88F);
               cb.spawnCryoShards(this.lawOriginGuiX, this.lawOriginGuiY);
            }
         }
         case GAMMA_THUNDERBURST -> {
            // 2.0 三幕星穹龙骸轨道炮阵列（3.05s）：4 门追鼠疾射 + 4 门顺时针环阵连射 + 压轴双子龙王重炮交叉合围
            StellarisTooltipGammaArray.tickGammaArray(this, dt, geom, cb);
         }
         case VACUUM_DECAY_COLLAPSE -> {
            // 第二幕 0.62s：进入 0.18s「瞬暗抽光」绝对死寂停拍，严禁额外杂波保持屏息静止
            if (!this.stage1Fired && this.lawAgeSec >= 0.62F) {
               this.stage1Fired = true;
            }
            // 第三幕 0.80s：奇点轰然超新星大爆裂！浑天仪极强外扩过冲 + 3 连深水波自黑洞穿液颈横扫 + 8 颗逃逸星钻齐射！
            if (!this.stage2Fired && this.lawAgeSec >= 0.80F) {
               this.stage2Fired = true;
               cb.addArmillaryImpulse(5.80F);
               cb.triggerPinFlash(1.0F);
               cb.addStarImpulse(3.10F);
               cb.pushRipple(this.lawOriginGuiX, this.lawOriginGuiY, 1.0F);
               if (geom != null) {
                  float midX = (this.lawOriginGuiX + geom.mainX() + geom.mainW() * 0.5F) * 0.5F;
                  float midY = (this.lawOriginGuiY + geom.mainY() + geom.mainH() * 0.5F) * 0.5F;
                  cb.pushRipple(midX, midY, 0.94F);
               }
               cb.spawnVacuumEscape(this.lawOriginGuiX, this.lawOriginGuiY);
            }
            // 第四幕 0.98s：6 波长棱镜现实重绘波跨过主面板中心，补发第二波液面共鸣
            if (!this.stage3Fired && this.lawAgeSec >= 0.98F && geom != null) {
               this.stage3Fired = true;
               cb.pushRipple(geom.mainX() + geom.mainW() * 0.5F, geom.mainY() + geom.mainH() * 0.5F, 0.88F);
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
         StellarisTooltipGammaArray.clearGammaArray(this);
      }
   }

   /** 混入低位纳秒时间熵生成真随机法则种子，并确保连续两次触发之间种子间距 >= 0.22，杜绝相邻重复构图。 */
   float rollFreshLawSeed() {
      long ns = System.nanoTime();
      this.lawRngState ^= (int)(ns ^ (ns >>> 21)) ^ (this.castSequence * 0x9E3779B9);
      float cand = this.nextLawRand01();
      if (this.lastLawSeed >= 0.0F) {
         float diff = Math.abs(cand - this.lastLawSeed);
         float wrapDiff = Math.min(diff, 1.0F - diff);
         if (wrapDiff < 0.22F) {
            cand = StellarisTooltipGammaArray.fract01(cand + 0.38196601F);
         }
      }
      this.lastLawSeed = cand;
      return cand;
   }

   float nextLawRand01() {
      int x = this.lawRngState;
      if (x == 0) {
         x = 0x57E11A9F;
      }
      x ^= x << 13;
      x ^= x >>> 17;
      x ^= x << 5;
      this.lawRngState = x;
      return (x & 0x7FFFFFFF) / (float)0x7FFFFFFF;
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
            this.startLawShowcase(desiredLaw, Component.translatable(StellarisTooltipReadoutResolver.lawTitleKey(desiredLaw)).getString(), ox, oy, geom, cb);
            this.debugReloopTimer = 0.72F;
         }
      }
   }


   public ShowcaseState snapshotState() {
      return StellarisTooltipReadoutResolver.snapshotState(this);
   }

   public ReadoutInfo resolveReadout(float podZoom, boolean preferArt, boolean liveBhAllowed) {
      return StellarisTooltipReadoutResolver.resolveReadout(this, podZoom, preferArt, liveBhAllowed);
   }

   @Nullable
   public static String noteKeyForLaw(@Nullable ResourceLocation id) {
      return StellarisTooltipReadoutResolver.noteKeyForLaw(id);
   }

   @Nullable
   public static String noteKeyForEnchantment(@Nullable String registryId) {
      return StellarisTooltipReadoutResolver.noteKeyForEnchantment(registryId);
   }
}
