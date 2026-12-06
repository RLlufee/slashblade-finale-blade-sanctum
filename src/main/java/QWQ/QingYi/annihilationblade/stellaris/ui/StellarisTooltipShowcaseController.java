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

   public static final int MAX_GAMMA_CANNONS = 8;
   public static final int GAMMA_CANNON_STRIDE = 12;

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

   /** 伽马霆爆 2.0 预分配 0-GC 星穹龙骸轨道炮槽位（驱动滑入急停、追鼠锁敌、张颚蓄力、脉动爆射与后坐力弹飞）。 */
   private static final class GammaCannonSlot {
      boolean active;
      int tier; // 0 = 追猎/环阵星穹龙骸炮, 1 = 压轴双子星穹龙王重炮
      boolean trackMouse;
      boolean locked;
      boolean fired;
      float age;
      float enterDur;
      float fireTime;
      float lockLeadSec;
      float beamDur;
      float totalLife;
      float startX;
      float startY;
      float anchorX;
      float anchorY;
      float posX;
      float posY;
      float targetX;
      float targetY;
      float angleGuiRad;
      float baseScale;
      float seed;
      float recoilVel0;
      float recoilAccel;
      float targetBiasX;
      float targetBiasY;

      void clear() {
         this.active = false;
         this.locked = false;
         this.fired = false;
         this.age = 0.0F;
      }

      void spawn(
         int tier,
         boolean trackMouse,
         float startX,
         float startY,
         float anchorX,
         float anchorY,
         float initTargetX,
         float initTargetY,
         float targetBiasX,
         float targetBiasY,
         float enterDur,
         float fireTime,
         float lockLeadSec,
         float beamDur,
         float totalLife,
         float baseScale,
         float seed,
         float recoilVel0,
         float recoilAccel
      ) {
         this.active = true;
         this.tier = tier;
         this.trackMouse = trackMouse;
         this.locked = false;
         this.fired = false;
         this.age = 0.0F;
         this.enterDur = enterDur;
         this.fireTime = fireTime;
         this.lockLeadSec = lockLeadSec;
         this.beamDur = beamDur;
         this.totalLife = totalLife;
         this.startX = startX;
         this.startY = startY;
         this.anchorX = anchorX;
         this.anchorY = anchorY;
         this.posX = startX;
         this.posY = startY;
         this.targetX = initTargetX + targetBiasX;
         this.targetY = initTargetY + targetBiasY;
         this.targetBiasX = targetBiasX;
         this.targetBiasY = targetBiasY;
         this.baseScale = baseScale;
         this.seed = seed;
         this.recoilVel0 = recoilVel0;
         this.recoilAccel = recoilAccel;
         // 入场初始朝向略偏，滑入过程顺势旋停锁敌更具动感
         float aim = (float)Math.atan2(this.targetY - anchorY, this.targetX - anchorX);
         this.angleGuiRad = aim + ((seed > 0.5F) ? 0.55F : -0.55F);
      }
   }

   private final HitEntry[] hitPool = new HitEntry[MAX_HIT_ENTRIES];
   private int hitCount;

   // 伽马霆爆：8 槽 0-GC 星穹龙骸轨道炮阵列、真随机战术布阵与动态交叉爆心/光标受击状态
   private final GammaCannonSlot[] gammaCannons = new GammaCannonSlot[MAX_GAMMA_CANNONS];
   private final float[] gammaCannonBuf = new float[MAX_GAMMA_CANNONS * GAMMA_CANNON_STRIDE];
   private final float[] gammaWave1Angles = new float[4];
   private final float[] gammaWave1Extra = new float[4];
   private float gammaRingBaseAng;
   private int gammaRingDir = 1;
   private int gammaRingStart;
   private int gammaSovereignPattern;
   private int lastSovereignPattern = -1;
   private float gammaSovJitterA;
   private float gammaSovJitterB;
   private int lawRngState = (int)(System.nanoTime() ^ 0x57E11A9FL);
   private float lastLawSeed = -1.0F;
   private int gammaWaveMask;
   private float gammaLiveMouseX = Float.NaN;
   private float gammaLiveMouseY = Float.NaN;
   private float gammaStartMouseX = Float.NaN;
   private float gammaStartMouseY = Float.NaN;
   private boolean gammaUserMovedMouse;
   private float gammaFocusGuiX;
   private float gammaFocusGuiY;
   private float gammaImpactAgeSec = -1.0F;
   private float gammaImpactStrength;
   private float gammaCursorHitFlash;
   private float gammaCursorSparkCooldown;
   private float gammaKickShakeX;
   private float gammaKickShakeY;
   private float gammaKickShakeAge = 1.0F;
   private float gammaKickShakeAmp;
   private float gammaOverlayPulse;
   private boolean gammaOverdriveFired;
   private boolean gammaDebugSyntheticCursor;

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
   private boolean stage3Fired;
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
      for (int i = 0; i < MAX_GAMMA_CANNONS; i++) {
         this.gammaCannons[i] = new GammaCannonSlot();
      }
   }

   private void clearGammaArray() {
      for (int i = 0; i < MAX_GAMMA_CANNONS; i++) {
         this.gammaCannons[i].clear();
      }
      for (int i = 0; i < this.gammaCannonBuf.length; i++) {
         this.gammaCannonBuf[i] = 0.0F;
      }
      this.gammaWaveMask = 0;
      this.gammaImpactAgeSec = -1.0F;
      this.gammaImpactStrength = 0.0F;
      this.gammaCursorHitFlash = 0.0F;
      this.gammaCursorSparkCooldown = 0.0F;
      this.gammaKickShakeX = 0.0F;
      this.gammaKickShakeY = 0.0F;
      this.gammaKickShakeAge = 1.0F;
      this.gammaKickShakeAmp = 0.0F;
      this.gammaOverlayPulse = 0.0F;
      this.gammaOverdriveFired = false;
      this.gammaUserMovedMouse = false;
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
      this.clearGammaArray();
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
            this.clearGammaArray();
            this.rollGammaFormation();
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
            this.tickGammaArray(dt, geom, cb);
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
         this.clearGammaArray();
      }
   }

   /**
    * 伽马霆爆 2.0 核心物理导演引擎（0-GC）：
    * <ul>
    *   <li>第一幕（0.00~1.48s）：4 门追猎星穹龙骸炮错峰滑入，实时转头追踪玩家鼠标并在发射前 0.09s 瞬锁弹道（可挪鼠标躲避或引导！）；</li>
    *   <li>第二幕前段（1.36~2.18s）：4 门外域环阵卫炮顺时针多米诺轮射交织斜向星阵光网；</li>
    *   <li>第二幕压轴（1.68~2.98s）：双翼 1.52× 巨型「星穹龙王重炮」同步降临紧盯光标，2.02s 锁死并于 2.12s 同步轰出跨屏交叉主柱，
    *       交点激发相长干涉白热星芒、双环冲击波、12 裂熔融焦痕与高压电弧，随后双炮受强后坐力向两侧弹飞退场。</li>
    * </ul>
    */
   private void tickGammaArray(float dt, @Nullable StellarisStickyTooltipController.PinnedGeometry geom, StageCallback cb) {
      float t = this.lawAgeSec;
      if (this.gammaImpactAgeSec >= 0.0F) {
         this.gammaImpactAgeSec += dt;
      }
      if (this.gammaCursorHitFlash > 0.001F) {
         this.gammaCursorHitFlash *= (float)Math.exp(-dt * 7.2F);
         if (this.gammaCursorHitFlash < 0.002F) {
            this.gammaCursorHitFlash = 0.0F;
         }
      }
      if (this.gammaCursorSparkCooldown > 0.0F) {
         this.gammaCursorSparkCooldown = Math.max(0.0F, this.gammaCursorSparkCooldown - dt);
      }
      if (this.gammaKickShakeAge < 0.25F) {
         this.gammaKickShakeAge += dt;
      }
      if (this.gammaOverlayPulse > 0.001F) {
         this.gammaOverlayPulse *= (float)Math.exp(-dt * 9.5F);
         if (this.gammaOverlayPulse < 0.002F) {
            this.gammaOverlayPulse = 0.0F;
         }
      }

      // 确定本帧实时追踪目标（支持玩家真实光标实时引导，以及无人值守调试态的平滑 8 字巡游光标）
      float sw = geom != null ? Math.max(320.0F, geom.screenW()) : 640.0F;
      float sh = geom != null ? Math.max(200.0F, geom.screenH()) : 360.0F;
      float panelCx = geom != null ? (geom.mainX() + geom.mainW() * 0.5F) : (sw * 0.5F);
      float panelCy = geom != null ? (geom.mainY() + geom.mainH() * 0.5F) : (sh * 0.5F);
      float aimCursorX = Float.isNaN(this.gammaLiveMouseX) ? this.lawOriginGuiX : this.gammaLiveMouseX;
      float aimCursorY = Float.isNaN(this.gammaLiveMouseY) ? this.lawOriginGuiY : this.gammaLiveMouseY;
      if (this.gammaDebugSyntheticCursor && !this.gammaUserMovedMouse && geom != null) {
         // 调试循环模式：构造自然优雅的 8 字巡游虚光标，直观演示追鼠旋转与交错集火
         float phase = t * 2.15F + this.lawSeed * Mth.TWO_PI;
         aimCursorX = panelCx + Mth.sin(phase) * Math.min(geom.mainW() * 0.58F, sw * 0.26F);
         aimCursorY = panelCy + Mth.sin(phase * 2.0F) * Math.min(geom.mainH() * 0.36F, sh * 0.20F);
      }

      // ── 分拍精准生成各幕星穹龙骸炮（使用位掩码确保每门严格只生成一次） ──
      // 第一幕：4 门追鼠星穹龙骸炮（Slots 0..3，按本场洗牌后的随机外域方位依次突袭）
      float[] wave1Times = new float[]{0.00F, 0.27F, 0.54F, 0.81F};
      for (int i = 0; i < 4; i++) {
         int bit = 1 << i;
         if ((this.gammaWaveMask & bit) == 0 && t >= wave1Times[i]) {
            this.gammaWaveMask |= bit;
            float biasScale = this.gammaUserMovedMouse ? 0.0F : 1.0F;
            float angB = this.gammaWave1Angles[i] + 1.15F;
            float bx = Mth.cos(angB) * 24.0F * biasScale;
            float by = Mth.sin(angB) * 18.0F * biasScale;
            this.spawnGammaCannonSlot(
               i, 0, true, i, geom,
               aimCursorX, aimCursorY,
               bx, by,
               0.16F, 0.34F, 0.09F, 0.36F, 1.00F,
               0.94F, fract01(this.lawSeed + i * 0.237F + this.gammaWave1Angles[i] * 0.11F),
               62.0F, 520.0F
            );
         }
      }

      // 第二幕前段：4 门环阵星穹卫炮（Slots 4..7，随机整体偏转角 + 随机顺/逆时针多米诺连射，2.03s 前干脆净场！）
      float[] wave2Times = new float[]{1.22F, 1.29F, 1.36F, 1.43F};
      for (int i = 0; i < 4; i++) {
         int bit = 1 << (4 + i);
         if ((this.gammaWaveMask & bit) == 0 && t >= wave2Times[i]) {
            this.gammaWaveMask |= bit;
            float ringTargetX = Mth.lerp(0.55F, panelCx, aimCursorX);
            float ringTargetY = Mth.lerp(0.55F, panelCy, aimCursorY);
            float ringAng = this.resolveRingCannonAngle(i);
            // 沿环阵切线方向给微小交错偏置，形成凌厉斜交星阵而非挤死中心
            float tangX = -Mth.sin(ringAng) * 28.0F * this.gammaRingDir;
            float tangY = Mth.cos(ringAng) * 22.0F * this.gammaRingDir;
            this.spawnGammaCannonSlot(
               4 + i, 0, false, 4 + i, geom,
               ringTargetX, ringTargetY,
               tangX, tangY,
               0.13F, 0.29F, 0.08F, 0.28F, 0.60F,
               0.84F, fract01(this.lawSeed + 0.41F + i * 0.193F),
               62.0F, 560.0F
            );
         }
      }

      // 第二幕压轴：双子巨兽级「星穹龙王重炮」（1.72× 巨幅压迫，绝不裁边，t=1.66s 同步降临 → 1.98~2.14s 0.16s 凝时抽光停拍 →
      // 2.14~2.50s 原地硬抗高频狂轰 + 2.38s 二次过载暴涨 → 2.50s 恐怖反冲高速掀飞 + 2.92s 白热抽丝断灭）
      if ((this.gammaWaveMask & (1 << 8)) == 0 && t >= 1.66F) {
         this.gammaWaveMask |= (1 << 8);
         float fTargetX = Mth.clamp(aimCursorX, sw * 0.28F, sw * 0.70F);
         float fTargetY = Mth.clamp(aimCursorY, sh * 0.30F, sh * 0.70F);
         // 龙王一号重炮
         this.spawnGammaCannonSlot(
            0, 1, true, 8, geom,
            fTargetX, fTargetY, 0.0F, 0.0F,
            0.22F, 0.48F, 0.16F, 0.78F, 1.44F,
            1.72F, fract01(this.lawSeed + 0.17F),
            135.0F, 980.0F
         );
         // 龙王二号重炮
         this.spawnGammaCannonSlot(
            1, 1, true, 9, geom,
            fTargetX, fTargetY, 0.0F, 0.0F,
            0.22F, 0.48F, 0.16F, 0.78F, 1.44F,
            1.72F, fract01(this.lawSeed + 0.73F),
            135.0F, 980.0F
         );
         if (geom != null) {
            cb.pushRipple(geom.mainX() + geom.mainW() * 0.5F, geom.mainY() + geom.mainH() * 0.5F, 0.62F);
         }
         cb.addArmillaryImpulse(-2.10F);
      }

      // ── 逐槽物理积分：滑入急停 → 追鼠旋转 → 临射瞬锁 → 张颚回缩 → 爆射后坐弹飞 → 光标受击判定 ──
      boolean finaleFiredNow = false;
      for (int i = 0; i < MAX_GAMMA_CANNONS; i++) {
         GammaCannonSlot c = this.gammaCannons[i];
         if (!c.active) {
            continue;
         }
         c.age += dt;
         if (c.age >= c.totalLife) {
            c.clear();
            continue;
         }

         float lockTime = Math.max(0.05F, c.fireTime - c.lockLeadSec);
         if (!c.locked) {
            if (c.trackMouse) {
               float tx = (c.tier == 1)
                  ? Mth.clamp(aimCursorX, sw * 0.24F, sw * 0.76F)
                  : aimCursorX;
               float ty = (c.tier == 1)
                  ? Mth.clamp(aimCursorY, sh * 0.26F, sh * 0.74F)
                  : aimCursorY;
               c.targetX = tx + c.targetBiasX;
               c.targetY = ty + c.targetBiasY;
            }
            float dx = c.targetX - c.anchorX;
            float dy = c.targetY - c.anchorY;
            // 防光标贴脸奇异点抖动：目标太近时沿原方向顺延
            float distSq = dx * dx + dy * dy;
            if (distSq > 36.0F * 36.0F) {
               float desiredAng = (float)Math.atan2(dy, dx);
               float dAng = wrapAngleRad(desiredAng - c.angleGuiRad);
               float turnRate = (c.age < c.enterDur) ? 20.0F : 16.5F;
               c.angleGuiRad = wrapAngleRad(c.angleGuiRad + dAng * (1.0F - (float)Math.exp(-dt * turnRate)));
            }
            if (c.age >= lockTime) {
               c.locked = true;
               // 临射瞬锁：把最后追踪的精确朝向锁死，留给玩家 0.09~0.10s 反应挪走光标的黄金躲避窗！
               if (distSq > 36.0F * 36.0F) {
                  c.angleGuiRad = (float)Math.atan2(dy, dx);
               }
               if (c.tier == 1) {
                  this.gammaFocusGuiX = c.targetX;
                  this.gammaFocusGuiY = c.targetY;
               }
            }
         }

         float dirX = Mth.cos(c.angleGuiRad);
         float dirY = Mth.sin(c.angleGuiRad);

         // 位置动力学：切线弧滑入过冲 → 蓄力逆轴回缩（龙王含高压锁定微颤） →
         // 小炮直接二次加速后坐弹飞；终极龙王改为「首震猛挫 → 0.36s 原地硬抗狂轰剧震 → 过载后恐怖反冲掀飞」！
         float perpX = -dirY;
         float perpY = dirX;
         if (c.age < c.enterDur) {
            float u = Mth.clamp(c.age / Math.max(c.enterDur, 0.01F), 0.0F, 1.0F);
            float ease = easeOutBack(u);
            float arcSin = Mth.sin(u * Mth.PI) * (1.0F - u);
            float sideX = -(c.anchorY - c.startY) * 0.14F * ((c.seed > 0.5F) ? 1.0F : -1.0F);
            float sideY = (c.anchorX - c.startX) * 0.14F * ((c.seed > 0.5F) ? 1.0F : -1.0F);
            c.posX = Mth.lerp(ease, c.startX, c.anchorX) + sideX * arcSin;
            c.posY = Mth.lerp(ease, c.startY, c.anchorY) + sideY * arcSin;
         } else if (c.age < c.fireTime) {
            float cu = Mth.clamp((c.age - c.enterDur) / Math.max(c.fireTime - c.enterDur, 0.01F), 0.0F, 1.0F);
            float pullBack = (c.tier == 1 ? 11.5F : 7.5F) * smoothstep(0.0F, 1.0F, cu);
            float lockTremor = (c.tier == 1 && c.locked)
               ? (1.15F * Mth.sin(c.age * 110.0F + c.seed * 19.0F) * smoothstep(c.fireTime - c.lockLeadSec, c.fireTime, c.age))
               : 0.0F;
            c.posX = c.anchorX - dirX * pullBack + perpX * lockTremor;
            c.posY = c.anchorY - dirY * pullBack + perpY * lockTremor;
         } else {
            float ft = c.age - c.fireTime;
            if (c.tier == 1) {
               // 终极龙王两段式狂轰动力学：前 0.048s 猛挫 16px → 0.048~0.36s 硬抗高频颤抖原地倾泻 → 0.36s 后爆发掀飞！
               float kickSnap = 16.0F * smoothstep(0.0F, 0.048F, ft);
               float braceCreep = 7.0F * smoothstep(0.048F, 0.36F, ft);
               float launchT = Math.max(0.0F, ft - 0.36F);
               float launchDist = c.recoilVel0 * launchT + 0.5F * c.recoilAccel * launchT * launchT;
               float recoilDist = 11.5F + kickSnap + braceCreep + launchDist;

               float jitterEnv = smoothstep(0.0F, 0.022F, ft) * (1.0F - smoothstep(0.32F, 0.44F, ft));
               float jPerp = (Mth.sin(ft * 96.0F + c.seed * 23.0F) * 0.65F + Mth.cos(ft * 157.0F - c.seed * 11.0F) * 0.35F) * 3.1F * jitterEnv;
               float jAxial = Mth.sin(ft * 124.0F + c.seed * 7.0F) * 2.1F * jitterEnv;

               float px = c.anchorX - dirX * (recoilDist + jAxial) + perpX * jPerp;
               float py = c.anchorY - dirY * (recoilDist + jAxial) + perpY * jPerp;
               if (ft < 0.36F) {
                  // 原地硬抗狂轰期严格保持在安全框内，确保 1.72× 双巨兽龙首与三重星穹法环 100% 完整入镜！
                  px = Mth.clamp(px, 70.0F, sw - 70.0F);
                  py = Mth.clamp(py, 58.0F, sh - 58.0F);
               }
               c.posX = px;
               c.posY = py;
            } else {
               float recoilDist = 7.5F + c.recoilVel0 * ft + 0.5F * c.recoilAccel * ft * ft;
               c.posX = c.anchorX - dirX * recoilDist;
               c.posY = c.anchorY - dirY * recoilDist;
            }
         }

         // 开火瞬间一次性触发多 Pass 力学与流星联动
         if (!c.fired && c.age >= c.fireTime) {
            c.fired = true;
            this.gammaFocusGuiX = c.targetX;
            this.gammaFocusGuiY = c.targetY;
            this.gammaImpactAgeSec = 0.0F;
            this.gammaImpactStrength = (c.tier == 1) ? 1.0F : 0.62F;
            this.lawOriginGuiX = c.targetX;
            this.lawOriginGuiY = c.targetY;
            this.lawDirX = dirX;
            this.lawDirY = -dirY; // GUI Y-down → GL Y-up

            cb.pushRipple(c.targetX, c.targetY, c.tier == 1 ? 1.0F : 0.72F);
            if (c.tier == 1) {
               finaleFiredNow = true;
               cb.spawnGammaBeamSparks(c.posX, c.posY, dirX, dirY, 3, true);
            } else {
               this.triggerGammaKickShake(-dirX, -dirY, 1.35F);
               cb.addStarImpulse(0.75F);
               cb.addArmillaryImpulse(1.25F);
               cb.triggerPinFlash(0.45F);
               cb.spawnGammaBeamSparks(c.posX, c.posY, dirX, dirY, 2, false);
               this.gammaOverlayPulse = Math.max(this.gammaOverlayPulse, 0.58F);
            }
         }

         // 光束活跃期间：检测是否扫中玩家当前鼠标光标（纯视觉切伦科夫-星金护盾偏转彩蛋！）
         if (c.fired && !Float.isNaN(this.gammaLiveMouseX)) {
            float bt = c.age - c.fireTime;
            if (bt >= 0.015F && bt <= c.beamDur * 0.85F) {
               float relMx = this.gammaLiveMouseX - c.posX;
               float relMy = this.gammaLiveMouseY - c.posY;
               float along = relMx * dirX + relMy * dirY;
               float across = Math.abs(-relMx * dirY + relMy * dirX);
               float hitHalfW = (c.tier == 1 ? 17.5F : 11.5F) * c.baseScale;
               if (along > 14.0F * c.baseScale && across <= hitHalfW) {
                  this.gammaCursorHitFlash = 1.0F;
                  if (this.gammaCursorSparkCooldown <= 0.0F) {
                     this.gammaCursorSparkCooldown = 0.18F;
                     cb.pushRipple(this.gammaLiveMouseX, this.gammaLiveMouseY, 0.44F);
                  }
               }
            }
         }
      }

      // 双龙王同步开火的聚合重击反馈（两炮同一帧触发，合并避免震动和爆发重复叠加）
      if (finaleFiredNow) {
         this.triggerGammaKickShake(0.0F, 1.0F, 2.65F);
         cb.addStarImpulse(3.20F);
         cb.addArmillaryImpulse(4.85F);
         cb.triggerPinFlash(1.0F);
         cb.spawnGammaVolley(this.gammaFocusGuiX, this.gammaFocusGuiY);
         if (geom != null && geom.blackHoleEnabled()) {
            cb.pushRipple(geom.podCenterX(), geom.podCenterY(), 0.98F);
         }
         this.gammaOverlayPulse = 1.0F;
      }

      // 二次过载临界暴涨（点火后 +0.24s，t ≈ 2.38s）：交叉奇点二次跃迁冲击波 + 面板二次顿挫 + 黑洞共鸣！
      if (!this.gammaOverdriveFired && this.gammaImpactAgeSec >= 0.24F && this.gammaImpactStrength > 0.85F) {
         this.gammaOverdriveFired = true;
         this.triggerGammaKickShake(0.60F, -0.80F, 1.95F);
         cb.addStarImpulse(2.05F);
         cb.addArmillaryImpulse(2.90F);
         cb.triggerPinFlash(0.90F);
         cb.pushRipple(this.gammaFocusGuiX, this.gammaFocusGuiY, 0.96F);
         if (geom != null && geom.blackHoleEnabled()) {
            cb.pushRipple(geom.podCenterX(), geom.podCenterY(), 0.78F);
         }
         for (int i = 0; i < 2; i++) {
            GammaCannonSlot sc = this.gammaCannons[i];
            if (sc.active && sc.tier == 1) {
               cb.spawnGammaBeamSparks(sc.posX, sc.posY, Mth.cos(sc.angleGuiRad), Mth.sin(sc.angleGuiRad), 2, i == 0);
            }
         }
         this.gammaOverlayPulse = 1.0F;
      }
   }

   private void triggerGammaKickShake(float dirX, float dirY, float amp) {
      float len = Mth.sqrt(dirX * dirX + dirY * dirY);
      if (len > 0.01F) {
         this.gammaKickShakeX = dirX / len;
         this.gammaKickShakeY = dirY / len;
      } else {
         this.gammaKickShakeX = 0.7071F;
         this.gammaKickShakeY = 0.7071F;
      }
      this.gammaKickShakeAmp = amp;
      this.gammaKickShakeAge = 0.0F;
   }

   /**
    * 混入低位纳秒时间熵生成真随机法则种子，并确保连续两次触发之间种子间距 >= 0.22，杜绝相邻重复构图。
    */
   private float rollFreshLawSeed() {
      long ns = System.nanoTime();
      this.lawRngState ^= (int)(ns ^ (ns >>> 21)) ^ (this.castSequence * 0x9E3779B9);
      float cand = this.nextLawRand01();
      if (this.lastLawSeed >= 0.0F) {
         float diff = Math.abs(cand - this.lastLawSeed);
         float wrapDiff = Math.min(diff, 1.0F - diff);
         if (wrapDiff < 0.22F) {
            cand = fract01(cand + 0.38196601F);
         }
      }
      this.lastLawSeed = cand;
      return cand;
   }

   private float nextLawRand01() {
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

   /** 为本场伽马霆爆一次性随机编排追猎 4 炮极角（含洗牌）、环阵旋转与轮向、以及 4 套压轴双龙王阵型（防连重）。 */
   private void rollGammaFormation() {
      float baseA = this.nextLawRand01() * Mth.TWO_PI;
      for (int i = 0; i < 4; i++) {
         this.gammaWave1Angles[i] = wrapAngleRad(baseA + i * (Mth.HALF_PI) + (this.nextLawRand01() - 0.5F) * 0.56F);
         this.gammaWave1Extra[i] = 8.0F + this.nextLawRand01() * 28.0F;
      }
      // Fisher-Yates 打乱 4 门追猎炮出场顺序
      for (int i = 3; i > 0; i--) {
         int j = Math.min(i, (int)(this.nextLawRand01() * (i + 1)));
         float tmpA = this.gammaWave1Angles[i];
         this.gammaWave1Angles[i] = this.gammaWave1Angles[j];
         this.gammaWave1Angles[j] = tmpA;
         float tmpE = this.gammaWave1Extra[i];
         this.gammaWave1Extra[i] = this.gammaWave1Extra[j];
         this.gammaWave1Extra[j] = tmpE;
      }

      this.gammaRingBaseAng = this.nextLawRand01() * Mth.HALF_PI;
      this.gammaRingDir = (this.nextLawRand01() < 0.5F) ? 1 : -1;
      this.gammaRingStart = Math.min(3, (int)(this.nextLawRand01() * 4.0F));

      int pat = Math.min(3, (int)(this.nextLawRand01() * 4.0F));
      if (pat == this.lastSovereignPattern) {
         pat = (pat + 1 + Math.min(2, (int)(this.nextLawRand01() * 3.0F))) & 3;
      }
      this.gammaSovereignPattern = pat;
      this.lastSovereignPattern = pat;
      this.gammaSovJitterA = this.nextLawRand01();
      this.gammaSovJitterB = this.nextLawRand01();
   }

   private float resolveRingCannonAngle(int idx) {
      int stepIdx = (this.gammaRingStart + idx * this.gammaRingDir + 8) & 3;
      return wrapAngleRad(this.gammaRingBaseAng + stepIdx * Mth.HALF_PI);
   }

   /**
    * 沿指定极角将炮位投射至主面板外扩安全环带（100% 避让中心正文、智能切向绕避黑洞观测舱、永不裁出屏幕）。
    */
   private void projectSafeOuterOrbit(
      float angleRad,
      float extraOutGuiPx,
      float padX,
      float padY,
      float marginX,
      float marginY,
      float baseScale,
      @Nullable StellarisStickyTooltipController.PinnedGeometry g,
      float[] outXy
   ) {
      float sw = g != null ? Math.max(320.0F, g.screenW()) : 640.0F;
      float sh = g != null ? Math.max(200.0F, g.screenH()) : 360.0F;
      float mainX = g != null ? g.mainX() : sw * 0.25F;
      float mainY = g != null ? g.mainY() : sh * 0.16F;
      float mainW = g != null ? g.mainW() : sw * 0.50F;
      float mainH = g != null ? g.mainH() : sh * 0.68F;
      float panelCx = mainX + mainW * 0.5F;
      float panelCy = mainY + mainH * 0.5F;

      float ux = Mth.cos(angleRad);
      float uy = Mth.sin(angleRad);
      float safeHw = mainW * 0.5F + padX;
      float safeHh = mainH * 0.5F + padY;
      float tx = Math.abs(ux) > 1.0e-4F ? (safeHw / Math.abs(ux)) : 1.0e6F;
      float ty = Math.abs(uy) > 1.0e-4F ? (safeHh / Math.abs(uy)) : 1.0e6F;
      float tHit = Math.min(tx, ty) + extraOutGuiPx;

      float ax = panelCx + ux * tHit;
      float ay = panelCy + uy * tHit;
      this.applyBlackHoleAndBoundsGuard(ax, ay, marginX, marginY, baseScale, g, outXy);
   }

   /** 统一的黑洞观测舱切向净空避让 + 屏幕安全边距钳位（防止靠右边缘时被硬推回黑洞脸上）。 */
   private void applyBlackHoleAndBoundsGuard(
      float ax,
      float ay,
      float marginX,
      float marginY,
      float baseScale,
      @Nullable StellarisStickyTooltipController.PinnedGeometry g,
      float[] outXy
   ) {
      float sw = g != null ? Math.max(320.0F, g.screenW()) : 640.0F;
      float sh = g != null ? Math.max(200.0F, g.screenH()) : 360.0F;
      ax = Mth.clamp(ax, marginX, sw - marginX);
      ay = Mth.clamp(ay, marginY, sh - marginY);

      if (g != null && g.blackHoleEnabled()) {
         float bhR = g.dualBodyPod() ? g.podOuterRadius() : g.podInnerRadius();
         float minClear = bhR + 30.0F * baseScale;
         float bdx = ax - g.podCenterX();
         float bdy = ay - g.podCenterY();
         float bd = Mth.sqrt(bdx * bdx + bdy * bdy);
         if (bd < minClear) {
            // 若靠右侧边缘且处于黑洞上下方，优先向较空旷的下方或左上方切向绕开，避免被屏幕右边框挤回黑洞
            float dirX;
            float dirY;
            if (bd < 2.0F) {
               dirX = 0.25F;
               dirY = 0.968F;
            } else {
               dirX = bdx / bd;
               dirY = bdy / bd;
            }
            float candX = g.podCenterX() + dirX * minClear;
            float candY = g.podCenterY() + dirY * minClear;
            if (candX > sw - marginX - 2.0F || candX < marginX + 2.0F || candY < marginY + 2.0F) {
               // 沿黑洞外沿绕至黑洞下方空旷星域
               float downSign = (g.podCenterY() < sh * 0.55F) ? 1.0F : -1.0F;
               float sideBias = (g.podCenterX() > sw * 0.55F) ? -0.34F : 0.34F;
               float nLen = Mth.sqrt(sideBias * sideBias + 1.0F);
               candX = g.podCenterX() + (sideBias / nLen) * minClear;
               candY = g.podCenterY() + (downSign / nLen) * minClear;
            }
            ax = Mth.clamp(candX, marginX, sw - marginX);
            ay = Mth.clamp(candY, marginY, sh - marginY);
         }
      }
      outXy[0] = ax;
      outXy[1] = ay;
   }

   private final float[] tempAnchorXy = new float[2];

   /**
    * 在主面板与黑洞观测舱之外的安全星域部署单门星穹龙骸炮，确保：
    * 1) 每次触发方位鲜活多变；2) 绝不裁出屏幕四边；3) 绝不压住主面板中心正文；4) 绝不盖住卡冈图雅黑洞观测舱。
    */
   private void spawnGammaCannonSlot(
      int slotIdx,
      int tier,
      boolean trackMouse,
      int formationId,
      @Nullable StellarisStickyTooltipController.PinnedGeometry g,
      float targetX,
      float targetY,
      float biasX,
      float biasY,
      float enterDur,
      float fireTime,
      float lockLeadSec,
      float beamDur,
      float totalLife,
      float baseScale,
      float seed,
      float recoilVel0,
      float recoilAccel
   ) {
      float sw = g != null ? Math.max(320.0F, g.screenW()) : 640.0F;
      float sh = g != null ? Math.max(200.0F, g.screenH()) : 360.0F;
      float mainX = g != null ? g.mainX() : sw * 0.25F;
      float mainY = g != null ? g.mainY() : sh * 0.16F;
      float mainW = g != null ? g.mainW() : sw * 0.50F;
      float mainH = g != null ? g.mainH() : sh * 0.68F;
      float panelCx = mainX + mainW * 0.5F;
      float panelCy = mainY + mainH * 0.5F;

      float marginX = (tier == 1 ? 82.0F : 40.0F);
      float marginY = (tier == 1 ? 66.0F : 40.0F);

      if (formationId >= 0 && formationId < 4) {
         // 第一幕追猎 4 炮：外域连续极角随机部署（每发均位于面板安全环带外，方位与出场次序每次洗牌）
         this.projectSafeOuterOrbit(
            this.gammaWave1Angles[formationId],
            this.gammaWave1Extra[formationId],
            32.0F, 24.0F, marginX, marginY, baseScale, g, this.tempAnchorXy
         );
      } else if (formationId >= 4 && formationId < 8) {
         // 第二幕环阵 4 炮：整阵旋转偏角 + 正/反轮射方向随机
         float ringAng = this.resolveRingCannonAngle(formationId - 4);
         this.projectSafeOuterOrbit(
            ringAng, 14.0F, 28.0F, 22.0F, marginX, marginY, baseScale, g, this.tempAnchorXy
         );
      } else {
         // 第三幕压轴双子星穹龙王重炮：4 套天然 75°~105° 相邻象限大交叉阵型动态轮抽（全避开右侧黑洞，绝无对角浅角粘连！）
         boolean isFirst = (formationId == 8);
         float ja = this.gammaSovJitterA;
         float jb = this.gammaSovJitterB;
         float rawX;
         float rawY;
         float topRightSafeX = (g != null && g.blackHoleEnabled() && g.podOnRight())
            ? Mth.clamp(sw * (0.56F + jb * 0.05F), mainX + mainW * 0.54F, sw - marginX)
            : Math.min(sw - marginX, sw * (0.80F + jb * 0.05F));
         switch (this.gammaSovereignPattern) {
            case 0 -> { // 阵型 0：双渊仰射大交叉（左下深渊 × 右下星域 → ~95° 黄金仰射 X 交叉）
               if (isFirst) {
                  rawX = Math.max(marginX, sw * (0.135F + ja * 0.04F));
                  rawY = Mth.clamp(sh * (0.76F + ja * 0.06F), sh * 0.72F, sh - marginY);
               } else {
                  rawX = Math.min(sw - marginX, sw * (0.825F + jb * 0.04F));
                  rawY = Mth.clamp(sh * (0.76F + jb * 0.06F), sh * 0.72F, sh - marginY);
               }
            }
            case 1 -> { // 阵型 1：左翼天地巨剪（左上天穹 × 左下深渊 → ~96° 横扫右侧巨剪 X 交叉）
               if (isFirst) {
                  rawX = Math.max(marginX, sw * (0.135F + ja * 0.04F));
                  rawY = Mth.clamp(sh * (0.19F + ja * 0.05F), marginY, sh * 0.25F);
               } else {
                  rawX = Math.max(marginX, sw * (0.135F + jb * 0.04F));
                  rawY = Mth.clamp(sh * (0.77F + jb * 0.05F), sh * 0.74F, sh - marginY);
               }
            }
            case 2 -> { // 阵型 2：双天穹 V 字俯冲核爆（顶左天穹 × 顶右净空天穹 → ~80° V 字轰地大交叉）
               if (isFirst) {
                  rawX = Math.max(marginX, sw * (0.14F + ja * 0.05F));
                  rawY = Mth.clamp(sh * (0.18F + ja * 0.05F), marginY, sh * 0.25F);
               } else {
                  rawX = topRightSafeX;
                  rawY = marginY;
               }
            }
            default -> { // 阵型 3：右翼天穹反剪（顶右净空天穹 × 右下星域 → ~88° 反向钳形 X 交叉，完整包绕黑洞观测舱！）
               if (isFirst) {
                  rawX = topRightSafeX;
                  rawY = marginY;
               } else {
                  rawX = Math.min(sw - marginX, sw * (0.835F + jb * 0.04F));
                  rawY = Mth.clamp(sh * (0.75F + jb * 0.06F), sh * 0.72F, sh - marginY);
               }
            }
         }
         this.applyBlackHoleAndBoundsGuard(rawX, rawY, marginX, marginY, baseScale, g, this.tempAnchorXy);
         // 严格正交择优护栏：若两门龙王相对瞄准点夹角偏离 90° 过多（|cos| > 0.62），自动从 4 个安全外域角点中择优锁定最接近 90° 的黄金 X 交叉！
         if (!isFirst && this.gammaCannons[0].active) {
            float v0x = targetX - this.gammaCannons[0].anchorX;
            float v0y = targetY - this.gammaCannons[0].anchorY;
            float v1x = targetX - this.tempAnchorXy[0];
            float v1y = targetY - this.tempAnchorXy[1];
            float l0 = Mth.sqrt(v0x * v0x + v0y * v0y);
            float l1 = Mth.sqrt(v1x * v1x + v1y * v1y);
            float curAbsCos = (l0 > 20.0F && l1 > 20.0F) ? Math.abs((v0x * v1x + v0y * v1y) / (l0 * l1)) : 0.0F;
            if (curAbsCos > 0.62F) {
               float[] candXs = new float[]{marginX + 2.0F, marginX + 2.0F, sw - marginX - 2.0F, topRightSafeX};
               float[] candYs = new float[]{marginY + 2.0F, sh - marginY - 2.0F, sh - marginY - 2.0F, marginY + 2.0F};
               float bestScore = curAbsCos;
               float bestX = this.tempAnchorXy[0];
               float bestY = this.tempAnchorXy[1];
               float[] probe = new float[2];
               for (int k = 0; k < 4; k++) {
                  this.applyBlackHoleAndBoundsGuard(candXs[k], candYs[k], marginX, marginY, baseScale, g, probe);
                  float d0x = probe[0] - this.gammaCannons[0].anchorX;
                  float d0y = probe[1] - this.gammaCannons[0].anchorY;
                  if (d0x * d0x + d0y * d0y < 140.0F * 140.0F) {
                     continue;
                  }
                  float px = targetX - probe[0];
                  float py = targetY - probe[1];
                  float pl = Mth.sqrt(px * px + py * py);
                  if (pl > 20.0F) {
                     float sc = Math.abs((v0x * px + v0y * py) / (l0 * pl));
                     if (sc < bestScore) {
                        bestScore = sc;
                        bestX = probe[0];
                        bestY = probe[1];
                     }
                  }
               }
               this.tempAnchorXy[0] = bestX;
               this.tempAnchorXy[1] = bestY;
            }
         }
      }

      float ax = this.tempAnchorXy[0];
      float ay = this.tempAnchorXy[1];

      // 入场起点：自面板中心经锚点向外延伸 108~135 GUI px，形成利落凌厉的场外飞入动势
      float outX = ax - panelCx;
      float outY = ay - panelCy;
      float outLen = Math.max(1.0F, Mth.sqrt(outX * outX + outY * outY));
      float startX = ax + (outX / outLen) * (tier == 1 ? 135.0F : 108.0F);
      float startY = ay + (outY / outLen) * (tier == 1 ? 135.0F : 108.0F);

      this.gammaCannons[slotIdx].spawn(
         tier, trackMouse,
         startX, startY, ax, ay,
         targetX, targetY, biasX, biasY,
         enterDur, fireTime, lockLeadSec, beamDur, totalLife,
         baseScale, seed, recoilVel0, recoilAccel
      );
   }

   /** 将当前全部活跃星穹龙骸炮实时打包至 0-GC 扁平缓冲（每槽 12 float），返回活跃炮数量。 */
   private int packGammaCannons() {
      int out = 0;
      for (int i = 0; i < MAX_GAMMA_CANNONS; i++) {
         GammaCannonSlot c = this.gammaCannons[i];
         if (!c.active) {
            continue;
         }
         float age = c.age;
         // 1. 炮体显隐（入场 0.06s 快显，退场末段 0.24s 柔隐）
         float alpha = smoothstep(0.0F, 0.065F, age) * (1.0F - smoothstep(c.totalLife - 0.24F, c.totalLife, age));
         if (alpha <= 0.004F) {
            continue;
         }

         // 2. 龙颚张开度（蓄力期迅速张开至最大，开火期保持全张震颤，抽丝后略微收合）
         float jawOpen;
         if (age < c.fireTime) {
            float uJaw = smoothstep(c.enterDur * 0.55F, c.fireTime, age);
            jawOpen = uJaw * uJaw * (3.0F - 2.0F * uJaw);
         } else {
            float ft = age - c.fireTime;
            float closeU = smoothstep(c.beamDur * 0.72F, c.beamDur + 0.16F, ft);
            float fireQuiver = 0.08F * Mth.sin(ft * 62.0F) * (1.0F - closeU);
            jawOpen = Mth.clamp(1.0F - closeU * 0.42F + fireQuiver, 0.0F, 1.12F);
         }

         // 3. 蓄力与瞄准锁死度（0..1，临射锁定窗跃升至 0.85..1.0，开火后瞬间归零切入光束态）
         float charge01;
         if (age < c.fireTime) {
            float cu = Mth.clamp(age / Math.max(c.fireTime, 0.01F), 0.0F, 1.0F);
            charge01 = c.locked ? (0.86F + 0.14F * smoothstep(c.fireTime - c.lockLeadSec, c.fireTime, age)) : (cu * 0.82F);
         } else {
            charge01 = Math.max(0.0F, 1.0F - (age - c.fireTime) / 0.045F);
         }

         // 4. 呼吸脉动粗光束包络（小炮利落疾射；终极龙王含 1.58× 首爆瞬胀 + 0.24s 二次过载暴涨 + 白热抽丝断灭）
         float beamWidthScale = 0.0F;
         float beamIntensity = 0.0F;
         float beamReach01 = 0.0F;
         if (age >= c.fireTime - 0.008F) {
            float bt = age - c.fireTime;
            if (bt <= c.beamDur + 0.04F) {
               beamReach01 = smoothstep(-0.006F, 0.018F, bt);
               float surge = (float)Math.exp(-Math.pow(Math.max(bt, 0.0F) / (c.tier == 1 ? 0.056F : 0.048F), 2.0));
               float surge2 = (c.tier == 1)
                  ? ((float)Math.exp(-Math.pow((bt - 0.24F) / 0.056F, 2.0)) * 0.36F)
                  : 0.0F;
               float pinchU = smoothstep(c.beamDur * (c.tier == 1 ? 0.56F : 0.56F), c.beamDur, bt);
               float pulseAmp = (c.tier == 1) ? 0.16F : 0.13F;
               float pulseFreq = (c.tier == 1) ? 64.0F : 56.0F;
               float pulse = 1.0F + pulseAmp * Mth.sin(bt * pulseFreq + c.seed * 6.28F) * (1.0F - pinchU);
               float peakMul = (c.tier == 1) ? 0.58F : 0.36F;
               beamWidthScale = Math.max(0.06F, (pulse + peakMul * surge + surge2) * (1.0F - 0.93F * (float)Math.pow(pinchU, 0.85)));
               beamIntensity = smoothstep(-0.006F, 0.012F, bt) * (1.0F - smoothstep(c.beamDur - 0.040F, c.beamDur + 0.025F, bt));
            }
         }

         float dirGlX = Mth.cos(c.angleGuiRad);
         float dirGlY = -Mth.sin(c.angleGuiRad); // GUI Y-down → GL Y-up

         int base = out * GAMMA_CANNON_STRIDE;
         this.gammaCannonBuf[base]      = c.posX;
         this.gammaCannonBuf[base + 1]  = c.posY;
         this.gammaCannonBuf[base + 2]  = dirGlX;
         this.gammaCannonBuf[base + 3]  = dirGlY;
         this.gammaCannonBuf[base + 4]  = c.baseScale;
         this.gammaCannonBuf[base + 5]  = jawOpen;
         this.gammaCannonBuf[base + 6]  = charge01;
         this.gammaCannonBuf[base + 7]  = alpha;
         this.gammaCannonBuf[base + 8]  = beamWidthScale;
         this.gammaCannonBuf[base + 9]  = beamIntensity;
         this.gammaCannonBuf[base + 10] = beamReach01;
         this.gammaCannonBuf[base + 11] = (float)c.tier + Mth.clamp(c.seed, 0.01F, 0.95F);
         out++;
      }
      return out;
   }

   private static float wrapAngleRad(float a) {
      while (a > Mth.PI) {
         a -= Mth.TWO_PI;
      }
      while (a < -Mth.PI) {
         a += Mth.TWO_PI;
      }
      return a;
   }

   private static float easeOutBack(float x) {
      float c1 = 1.45F;
      float c3 = c1 + 1.0F;
      float xm = x - 1.0F;
      return 1.0F + c3 * xm * xm * xm + c1 * xm * xm;
   }

   private static float fract01(float v) {
      return v - (float)Math.floor(v);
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

   /** 根据当前法则演播进度计算平滑的 GPU 参数、黑洞深度响应、流星时间流速、星盘收缩、顶层瞬时叠加与微颤偏移。 */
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
            0.0F, 0.0F, 0.0F, 0.0F,
            1.0F, 1.0F, 0.0F, 0.0F, 0.0F,
            0.0F,
            this.soulCaptureGlow,
            null, 0,
            0.0F, 0.0F, -1.0F, 0.0F, 0.0F
         );
      }

      float t = this.lawAgeSec;
      float dur = this.lawDurationSec;
      float p = Mth.clamp(t / dur, 0.0F, 1.0F);
      float intensity = smoothstep(0.0F, 0.045F, p) * (1.0F - smoothstep(0.86F, 1.0F, p));

      float shakeX = 0.0F;
      float shakeY = 0.0F;
      float bhSurge = 0.0F;
      float bhJet = 0.0F;
      float bhFrost = 0.0F;
      float bhSpinFreeze = 0.0F;
      float bhCollapsePinch = 0.0F;
      float bhTidalPulse = 0.0F;
      float bhGammaOverdrive = 0.0F;
      float gravBoost = 1.0F;
      float meteorTimeScale = 1.0F;
      float armPinch = 0.0F;
      float frostLock = 0.0F;
      float hexFreeze = 0.0F;
      float topOverlay = 0.0F;

      switch (this.activeLaw) {
         case CURVATURE_RUPTURE -> {
            // 2.0 四幕(2.35s)：0~0.50s 网格波涌 → 0.46~1.12s 三虫洞连开四体共振 → 1.12~1.42s 三奇点满弓捏缩 → 1.42~2.35s 三点齐爆全屏多源干涉
            float squeeze = smoothstep(1.04F, 1.40F, t) * (1.0F - smoothstep(1.415F, 1.48F, t));
            float snapKick = (float)Math.exp(-Math.pow((t - 1.44F) / 0.085F, 2.0));
            armPinch = -0.056F * squeeze + 0.044F * snapKick + 0.024F * Mth.sin(p * Mth.TWO_PI * 2.5F) * intensity * (1.0F - squeeze);
            bhSurge = (0.48F * intensity * (0.65F + 0.35F * Mth.sin(t * 7.8F))) + 0.82F * snapKick;
            bhTidalPulse = Mth.clamp(0.55F * smoothstep(0.18F, 0.72F, t) * (1.0F - smoothstep(1.52F, 2.15F, t)) + 0.96F * snapKick, 0.0F, 1.0F);
            gravBoost = 1.0F + 1.25F * smoothstep(0.20F, 1.15F, t) * (1.0F - smoothstep(1.44F, 1.95F, t));

            // 1.41~1.54s 三虫洞同步崩断短促物理顿挫，其余阶段 0px 保字锐
            if (t >= 1.41F && t <= 1.54F) {
               float uS = (t - 1.41F) / 0.13F;
               float amp = 1.85F * (1.0F - uS) * (1.0F - uS);
               shakeX = Mth.sin(uS * Mth.PI * 3.5F + this.lawSeed * 6.28F) * amp;
               shakeY = Mth.cos(uS * Mth.PI * 3.0F) * amp * 0.82F;
            }
            // Pass 5 仅在 1.40~1.64s 三点齐爆黄金 0.24s 点亮三处崩断刀锋星芒与边缘回闪
            if (t >= 1.40F && t <= 1.64F) {
               topOverlay = smoothstep(1.40F, 1.43F, t) * (1.0F - smoothstep(1.50F, 1.64F, t));
            }
         }
         case COSMIC_STRING_CUT -> {
            // 保持已实机验收定型的 1.95s 三幕宇宙弦切曲线 100% 不动
            float preSqueeze = smoothstep(0.42F, 0.58F, t) * (1.0F - smoothstep(0.60F, 0.65F, t));
            float masterKick = (float)Math.exp(-Math.pow((t - 0.645F) / 0.065F, 2.0));
            float snapKick = (float)Math.exp(-Math.pow((t - 1.375F) / 0.065F, 2.0));
            armPinch = -0.024F * preSqueeze + 0.028F * masterKick + 0.024F * snapKick;
            bhSurge = 0.45F * masterKick + 0.38F * snapKick;

            if (t >= 0.615F && t <= 0.74F) {
               float uJ = (t - 0.615F) / 0.125F;
               float amp = 1.65F * (1.0F - uJ) * (1.0F - uJ);
               float osc = Mth.sin(uJ * Mth.PI * 3.5F);
               shakeX = this.lawDirX * amp * osc;
               shakeY = -this.lawDirY * amp * osc;
            } else if (t >= 1.345F && t <= 1.445F) {
               float uC = (t - 1.345F) / 0.10F;
               float amp = 1.35F * (1.0F - uC) * (1.0F - uC);
               float osc = Mth.cos(uC * Mth.PI * 3.0F);
               shakeX = -this.lawDirX * amp * osc;
               shakeY = this.lawDirY * amp * osc;
            }
         }
         case ENTROPY_DISSOLUTION -> {
            // 第一幕(0~0.68s) 0.00 K 绝对冰封与黑洞减速熄光 → 第二幕(0.68~0.84s)绝对停拍 → 第三幕(0.84~2.25s)全屏 Voronoi 崩碎 + 黑洞冰青复燃闪回
            float freezeIn = smoothstep(0.0F, 0.18F, t);
            float unfreeze = 1.0F - smoothstep(0.83F, 0.90F, t);
            frostLock = freezeIn * unfreeze;
            hexFreeze = frostLock * 0.96F;
            bhSpinFreeze = smoothstep(0.06F, 0.42F, t) * (1.0F - smoothstep(0.83F, 0.92F, t));
            bhFrost = smoothstep(0.05F, 0.36F, t) * (1.0F - smoothstep(1.38F, 2.15F, t));
            // 0.84s 碎裂瞬间触发黑洞冰青→炽星白复燃脉冲！
            float relightSpike = (float)Math.exp(-Math.pow((t - 0.875F) / 0.095F, 2.0));
            bhTidalPulse = relightSpike;
            bhSurge = 0.95F * relightSpike;
            armPinch = -0.022F * smoothstep(0.55F, 0.82F, t) * unfreeze + 0.030F * relightSpike;
            // 流星群在热寂冰封期骤降至 0.09× 近乎悬停，0.84s 碎裂瞬间解冻释放！
            meteorTimeScale = 1.0F - 0.91F * smoothstep(0.08F, 0.32F, t) * unfreeze;

            if (t >= 0.835F && t <= 0.965F) {
               float uE = (t - 0.835F) / 0.13F;
               float amp = 1.85F * (1.0F - uE) * (1.0F - uE);
               shakeX = Mth.sin(uE * Mth.PI * 4.0F + 0.6F) * amp;
               shakeY = Mth.cos(uE * Mth.PI * 3.5F) * amp * 0.85F;
            }
            // Pass 5 在 0.66~1.02s 停拍与爆碎窗口点亮四角冰棱与瞬间水平星芒针线（严格挖空正文）
            if (t >= 0.66F && t <= 1.04F) {
               topOverlay = smoothstep(0.66F, 0.72F, t) * (1.0F - smoothstep(0.90F, 1.04F, t));
            }
         }
         case GAMMA_THUNDERBURST -> {
            // 星穹龙骸轨道炮阵列(3.40s)：追鼠连射 → 环阵净场 → 1.98~2.14s 0.16s 凝时抽光停拍 →
            // 2.14s 双巨兽龙王原地狂轰 + 2.38s 二次过载暴涨 + 黑洞 2.0× 极轴爆发！
            float wave1Pulse = smoothstep(0.30F, 0.40F, t) * (1.0F - smoothstep(1.30F, 1.56F, t)) * 0.45F;
            float finaleAim = smoothstep(1.66F, 2.10F, t) * (1.0F - smoothstep(2.125F, 2.18F, t));
            float freezeHold = smoothstep(1.96F, 2.00F, t) * (1.0F - smoothstep(2.125F, 2.155F, t));
            float finaleBlast = smoothstep(2.12F, 2.17F, t) * (1.0F - smoothstep(2.86F, 3.32F, t));
            float finaleKick1 = (float)Math.exp(-Math.pow((t - 2.165F) / 0.095F, 2.0));
            float finaleKick2 = (float)Math.exp(-Math.pow((t - 2.405F) / 0.080F, 2.0)) * 0.78F;

            // 1.98~2.14s 凝时抽光停拍：流星骤降至 0.08× 悬停，六芒星与黑洞自旋冻结并向心蓄压，2.14s 爆射瞬间轰然释放！
            meteorTimeScale = 1.0F - 0.92F * freezeHold + 0.48F * finaleKick1;
            hexFreeze = freezeHold * 0.94F;
            bhSpinFreeze = freezeHold * 0.88F;
            bhCollapsePinch = smoothstep(1.74F, 2.10F, t) * (1.0F - smoothstep(2.13F, 2.19F, t)) * 0.78F;

            bhJet = Mth.clamp(0.75F * wave1Pulse + 2.00F * finaleBlast * (1.0F - freezeHold * 0.65F), 0.0F, 2.00F);
            bhSurge = Mth.clamp(0.42F * wave1Pulse + 1.18F * finaleBlast + 0.55F * finaleKick1 + 0.40F * finaleKick2, 0.0F, 1.50F);
            bhGammaOverdrive = Mth.clamp(0.38F * wave1Pulse + 0.58F * finaleAim + 1.00F * finaleBlast, 0.0F, 1.00F);
            bhTidalPulse = Mth.clamp(finaleKick1 + finaleKick2 * 0.72F, 0.0F, 1.0F);
            armPinch = -0.068F * finaleAim + 0.056F * finaleKick1 + 0.036F * finaleKick2;

            // 每波炮击瞬间施加极短促定向顿挫微颤（0.09~0.155s 后严格归 0px，保证面板文字 100% 锐利）
            float kickDur = (this.gammaKickShakeAmp > 1.8F) ? 0.155F : 0.088F;
            if (this.gammaKickShakeAge < kickDur && this.gammaKickShakeAmp > 0.01F) {
               float uK = this.gammaKickShakeAge / kickDur;
               float amp = this.gammaKickShakeAmp * (1.0F - uK) * (1.0F - uK);
               float osc = Mth.sin(uK * Mth.PI * 4.2F);
               shakeX = this.gammaKickShakeX * amp * osc;
               shakeY = this.gammaKickShakeY * amp * osc;
            }

            // Pass 5 精准覆盖「1.97~2.14s 凝时黑丝绒收光边帷」+「2.14s 首爆 & 2.38s 二次过载跨屏宽银幕星芒」
            float finaleOverlay = (t >= 1.96F && t <= 2.74F)
               ? (smoothstep(1.96F, 2.00F, t) * (1.0F - smoothstep(2.54F, 2.74F, t)))
               : 0.0F;
            topOverlay = Mth.clamp(Math.max(finaleOverlay, this.gammaOverlayPulse * 0.74F), 0.0F, 1.0F);
         }
         case VACUUM_DECAY_COLLAPSE -> {
            // 第一幕(0~0.62s)向心引力吞噬 → 第二幕(0.62~0.80s) 0.18s「瞬暗抽光」绝对死寂停拍 → 第三幕(0.80~1.45s)超新星抹除爆发 → 第四幕(0.86~2.95s)6 波长棱镜重绘波
            float inhale = smoothstep(0.0F, 0.16F, t) * (1.0F - smoothstep(0.76F, 0.82F, t));
            float deadSilence = smoothstep(0.60F, 0.635F, t) * (1.0F - smoothstep(0.785F, 0.815F, t));
            float boomKick = (float)Math.exp(-Math.pow((t - 0.83F) / 0.09F, 2.0));

            armPinch = -0.075F * inhale + 0.055F * boomKick;
            gravBoost = 1.0F + 2.60F * smoothstep(0.0F, 0.12F, t) * (1.0F - smoothstep(0.60F, 0.78F, t));
            // 0.62~0.80s 死寂停拍将流星与黑洞瞬间定格，0.80s 爆发瞬间轰然提速！
            meteorTimeScale = 1.0F - 0.94F * deadSilence + 0.55F * boomKick;
            hexFreeze = deadSilence * 0.96F;
            bhSpinFreeze = deadSilence * 0.94F;
            bhCollapsePinch = smoothstep(0.24F, 0.64F, t) * (1.0F - smoothstep(0.795F, 0.845F, t));

            // 第一幕引力吸气微颤(0.08~0.54s，进入 0.62s 死寂停拍前严格归 0!) + 0.80s 超新星爆发瞬震(0.795~0.945s)
            if (t >= 0.08F && t <= 0.54F) {
               float uSh = (t - 0.08F) / 0.46F;
               float amp = 1.40F * smoothstep(0.0F, 0.18F, uSh) * (1.0F - smoothstep(0.65F, 1.0F, uSh));
               shakeX = Mth.sin(t * 78.0F + this.lawSeed * 6.28F) * amp;
               shakeY = Mth.cos(t * 94.0F + 1.3F) * amp * 0.78F;
            } else if (t >= 0.795F && t <= 0.945F) {
               float uB = (t - 0.795F) / 0.15F;
               float amp = 2.25F * (1.0F - uB) * (1.0F - uB);
               shakeX = Mth.sin(uB * Mth.PI * 4.5F + 0.4F) * amp;
               shakeY = Mth.cos(uB * Mth.PI * 4.0F) * amp * 0.82F;
            }

            // 0.80~2.30s 类星体吸积与 3.0× 双极喷流过载（死寂停拍期主动压低吸积留白给针尖奇点！）
            float quasar = smoothstep(0.79F, 0.86F, t) * (1.0F - smoothstep(1.65F, 2.75F, t));
            bhSurge = 1.50F * quasar + 0.35F * smoothstep(0.10F, 0.52F, t) * (1.0F - deadSilence);
            bhJet = 2.00F * quasar;
            bhTidalPulse = boomKick;

            // Pass 5 在 0.61~1.00s 精准覆盖「0.18s 瞬暗抽光边帷 + 0.80s 超新星宽银幕水平耀斑」
            if (t >= 0.605F && t <= 1.02F) {
               topOverlay = smoothstep(0.605F, 0.635F, t) * (1.0F - smoothstep(0.90F, 1.02F, t));
            }
         }
         case GENERIC_RESONANCE -> {
            bhSurge = 0.22F * intensity;
         }
         default -> {
         }
      }

      int activeGammaCount = (this.activeLaw == LawType.GAMMA_THUNDERBURST) ? this.packGammaCannons() : 0;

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
         bhSpinFreeze,
         bhCollapsePinch,
         bhTidalPulse,
         bhGammaOverdrive,
         gravBoost,
         meteorTimeScale,
         armPinch,
         frostLock,
         hexFreeze,
         topOverlay,
         this.soulCaptureGlow,
         activeGammaCount > 0 ? this.gammaCannonBuf : null,
         activeGammaCount,
         this.gammaFocusGuiX,
         this.gammaFocusGuiY,
         this.gammaImpactAgeSec,
         this.gammaImpactStrength,
         this.gammaCursorHitFlash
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
