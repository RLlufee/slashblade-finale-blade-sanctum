package QWQ.QingYi.annihilationblade.annihilation_blade.render.ui;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/**
 * 湮灭之刃掌中终焉档案终端交互编排器（Step T1 精修版）：
 * <ul>
 *   <li><b>零 GC 64 槽命中框表</b>：覆盖 SA、权能、攻击力、三项刀体记录、全部动态 SE 芯片、附魔与右上角交互微标；</li>
 *   <li><b>6 SE 因果联动图谱</b>：锁定态悬停任意 SE 芯片时高亮显示关联芯片与发光因果连线；</li>
 *   <li><b>1 SA + 6 SE 全屏微缩法则演示状态机</b>（纯视觉 0 UI 音效，只读绝不触碰 NBT）。</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class TerminusTooltipShowcaseController {
   public static final TerminusTooltipShowcaseController INSTANCE = new TerminusTooltipShowcaseController();

   private static final int MAX_HIT_ENTRIES = 64;
   private static final float CAST_DEBOUNCE_SEC = 0.14F;
   private static final float BLADE_RELEASE_DURATION_SEC = 0.18F;

   public static final int RGB_VOID_PURPLE = 0x6E3BFF;
   public static final int RGB_RIFT_MAGENTA = 0xE838C8;
   public static final int RGB_SPACE_CYAN = 0x38E8FF;
   public static final int RGB_STAR_BLUE = 0x2878FF;
   public static final int RGB_PORCELAIN = 0xF5FAFF;

   public enum HitKind {
      SA,
      TAG,
      STAT,
      SE,
      ENCHANT,
      BLUEPRINT_TOGGLE,
      GAZE_TOGGLE
   }

   /** 1 SA + 6 SE 微缩法则演示类型，shaderCode 直接映射至 ab_tooltip_blackhole / ab_tooltip_law_post / ab_tooltip_overlay。 */
   public enum LawType {
      NONE(0, 0.0F, "", RGB_SPACE_CYAN),
      SPATIAL_FRACTURE(1, 2.60F, "spatial_fracture", RGB_RIFT_MAGENTA),
      DANKONG(2, 1.95F, "dankong", RGB_SPACE_CYAN),
      WORLD_RIFT(3, 2.25F, "world_rift", RGB_VOID_PURPLE),
      CAUSALITY_COLLAPSE(4, 2.30F, "causality_collapse", RGB_STAR_BLUE),
      TERMINUS_ECHO(5, 2.15F, "terminus_echo", RGB_SPACE_CYAN),
      PHANTOM_JUDGEMENT(6, 2.35F, "phantom_judgement", RGB_VOID_PURPLE),
      VOID_DOMINION(7, 2.75F, "void_dominion", RGB_PORCELAIN);

      public final int shaderCode;
      public final float durationSec;
      public final String slug;
      public final int accentRgb;

      LawType(int shaderCode, float durationSec, String slug, int accentRgb) {
         this.shaderCode = shaderCode;
         this.durationSec = durationSec;
         this.slug = slug;
         this.accentRgb = accentRgb;
      }

      public static LawType fromId(@Nullable ResourceLocation id) {
         if (id == null) {
            return SPATIAL_FRACTURE;
         }
         return switch (id.getPath()) {
            case "spatial_fracture" -> SPATIAL_FRACTURE;
            case "dankong" -> DANKONG;
            case "world_rift" -> WORLD_RIFT;
            case "causality_collapse" -> CAUSALITY_COLLAPSE;
            case "terminus_echo" -> TERMINUS_ECHO;
            case "phantom_judgement" -> PHANTOM_JUDGEMENT;
            case "void_dominion" -> VOID_DOMINION;
            default -> CAUSALITY_COLLAPSE;
         };
      }
   }

   /** 供控制器在法则演出关键拍点回调星环脉冲与黑洞角动量的接口。 */
   public interface StageCallback {
      void pushRipple(float guiX, float guiY, float strength);

      void addSealImpulse(float velImpulse);

      void triggerPrismPulse(float strength);

      void triggerBlueprintSweep();
   }

   /** 预分配 0-GC 命中区条目（支持精确凸多边形碎镜命中、4 顶点倾斜微晶凸四边形命中与轴对齐矩形命中）。 */
   public static final class HitEntry {
      HitKind kind = HitKind.TAG;
      float x;
      float y;
      float w;
      float h;
      boolean quadMode;
      final float[] quadX = new float[4];
      final float[] quadY = new float[4];
      @Nullable TerminusShardField.Shard shardRef;
      String id = "";
      String label = "";
      int accentRgb = RGB_SPACE_CYAN;
      @Nullable String noteKey;
      @Nullable ResourceLocation effectId;
      LawType lawType = LawType.NONE;

      void setRect(
         float x, float y, float w, float h,
         HitKind kind, String id, String label, int accentRgb,
         @Nullable String noteKey, @Nullable ResourceLocation effectId, LawType lawType
      ) {
         this.x = x;
         this.y = y;
         this.w = w;
         this.h = h;
         this.quadMode = false;
         this.shardRef = null;
         this.kind = kind;
         this.id = id;
         this.label = label;
         this.accentRgb = accentRgb;
         this.noteKey = noteKey;
         this.effectId = effectId;
         this.lawType = lawType;
      }

      void setQuad(
         float[] qx, float[] qy,
         HitKind kind, String id, String label, int accentRgb,
         @Nullable String noteKey, @Nullable ResourceLocation effectId, LawType lawType
      ) {
         float minX = Float.MAX_VALUE;
         float minY = Float.MAX_VALUE;
         float maxX = -Float.MAX_VALUE;
         float maxY = -Float.MAX_VALUE;
         for (int i = 0; i < 4; i++) {
            this.quadX[i] = qx[i];
            this.quadY[i] = qy[i];
            if (qx[i] < minX) minX = qx[i];
            if (qy[i] < minY) minY = qy[i];
            if (qx[i] > maxX) maxX = qx[i];
            if (qy[i] > maxY) maxY = qy[i];
         }
         this.x = minX;
         this.y = minY;
         this.w = Math.max(1.0F, maxX - minX);
         this.h = Math.max(1.0F, maxY - minY);
         this.quadMode = true;
         this.shardRef = null;
         this.kind = kind;
         this.id = id;
         this.label = label;
         this.accentRgb = accentRgb;
         this.noteKey = noteKey;
         this.effectId = effectId;
         this.lawType = lawType;
      }

      void setShard(
         TerminusShardField.Shard shard,
         HitKind kind, String id, String label, int accentRgb,
         @Nullable String noteKey, @Nullable ResourceLocation effectId, LawType lawType
      ) {
         this.shardRef = shard;
         this.quadMode = false;
         this.x = shard.curX - shard.boxW * 0.5F;
         this.y = shard.curY - shard.boxH * 0.5F;
         this.w = shard.boxW;
         this.h = shard.boxH;
         this.kind = kind;
         this.id = id;
         this.label = label;
         this.accentRgb = accentRgb;
         this.noteKey = noteKey;
         this.effectId = effectId;
         this.lawType = lawType;
      }

      boolean contains(float mx, float my, float hitShakeX, float hitShakeY) {
         if (this.shardRef != null) {
            return this.shardRef.containsGuiPoint(mx - hitShakeX, my - hitShakeY, 4.0F);
         }
         if (this.quadMode) {
            return TerminusTooltipProjection.pointInConvexQuad(mx, my, this.quadX, this.quadY, 1.5F);
         }
         return mx >= this.x && mx <= this.x + this.w && my >= this.y && my <= this.y + this.h;
      }

      public float centerX() {
         if (this.shardRef != null) {
            return this.shardRef.curX;
         }
         if (this.quadMode) {
            return 0.25F * (this.quadX[0] + this.quadX[1] + this.quadX[2] + this.quadX[3]);
         }
         return this.x + this.w * 0.5F;
      }

      public float centerY() {
         if (this.shardRef != null) {
            return this.shardRef.curY;
         }
         if (this.quadMode) {
            return 0.25F * (this.quadY[0] + this.quadY[1] + this.quadY[2] + this.quadY[3]);
         }
         return this.y + this.h * 0.5F;
      }

      public boolean isQuadMode() {
         return this.quadMode;
      }

      public float quadCornerX(int idx) {
         return this.quadX[idx & 3];
      }

      public float quadCornerY(int idx) {
         return this.quadY[idx & 3];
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

      public LawType lawType() {
         return this.lawType;
      }

      @Nullable
      public String noteKey() {
         return this.noteKey;
      }
   }

   /** 不可变每帧展示快照，直接传递给 TerminusLiquidGlassPass 与渲染器。 */
   public record ShowcaseState(
      LawType activeLaw,
      float progress,
      float intensity,
      float seed,
      float originGuiX,
      float originGuiY,
      float dirX,
      float dirY,
      @Nullable HitEntry hoveredEntry,
      BladeMotionState bladeMotion
   ) {
      public static final ShowcaseState IDLE = new ShowcaseState(
         LawType.NONE, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.7071F, 0.7071F, null, BladeMotionState.IDLE
      );

      public ShowcaseState(
         LawType activeLaw,
         float progress,
         float intensity,
         float seed,
         float originGuiX,
         float originGuiY,
         float dirX,
         float dirY,
         @Nullable HitEntry hoveredEntry
      ) {
         this(
            activeLaw,
            progress,
            intensity,
            seed,
            originGuiX,
            originGuiY,
            dirX,
            dirY,
            hoveredEntry,
            activeLaw == LawType.DANKONG
               ? new BladeMotionState(true, progress, intensity, dirX, dirY)
               : BladeMotionState.IDLE
         );
      }

      public boolean isLawActive() {
         return this.activeLaw != LawType.NONE && this.intensity > 0.002F;
      }
   }

   /** 独立于全屏法则的断空刀体状态，便于法则停止时完成一小段收势并携带裂界引力弯折角。 */
   public record BladeMotionState(boolean active, float progress, float intensity, float dirX, float dirY, float bendAngleRad) {
      public static final BladeMotionState IDLE = new BladeMotionState(false, 0.0F, 0.0F, 0.7071F, 0.7071F, 0.0F);

      public BladeMotionState(boolean active, float progress, float intensity, float dirX, float dirY) {
         this(active, progress, intensity, dirX, dirY, 0.0F);
      }
   }

   private final HitEntry[] hitPool = new HitEntry[MAX_HIT_ENTRIES];
   private int hitCount;
   private float hitShakeX;
   private float hitShakeY;

   private LawType activeLaw = LawType.NONE;
   private float lawElapsed;
   private float lawSeed = 1.0F;
   private float originGuiX;
   private float originGuiY;
   private float dirX = 0.7071F;
   private float dirY = 0.7071F;
   private float bendAngleRad;
   private boolean beatTriggered;
   private float lastCastClock = -10.0F;
   private float clockSec;
   private float bladeReleaseElapsedSec = BLADE_RELEASE_DURATION_SEC;
   private float bladeReleaseStartProgress;
   private float bladeReleaseStartIntensity;
   private float bladeReleaseDirX = 0.7071F;
   private float bladeReleaseDirY = 0.7071F;
   private float bladeReleaseBendAngleRad;
   @Nullable
   private HitEntry hoveredEntry;

   private TerminusTooltipShowcaseController() {
      for (int i = 0; i < MAX_HIT_ENTRIES; i++) {
         this.hitPool[i] = new HitEntry();
      }
   }

   public void beginHitCollection() {
      this.beginHitCollection(0.0F, 0.0F);
   }

   /** 开启本帧命中区收集并同步当前帧微震屏偏移，确保碎镜、倾斜微晶按钮与实际视觉 0.00px 同位。 */
   public void beginHitCollection(float shakeX, float shakeY) {
      this.hitCount = 0;
      this.hitShakeX = shakeX;
      this.hitShakeY = shakeY;
   }

   public void registerRect(
      float x, float y, float w, float h,
      HitKind kind, String id, String label, int accentRgb,
      @Nullable String noteKey, @Nullable ResourceLocation effectId, LawType lawType
   ) {
      if (this.hitCount >= MAX_HIT_ENTRIES) {
         return;
      }
      this.hitPool[this.hitCount++].setRect(x, y, w, h, kind, id, label, accentRgb, noteKey, effectId, lawType);
   }

   /** 注册与 3D 悬浮投影完全同位的 4 顶点凸四边形命中区（用于斜切伴生微晶按钮）。 */
   public void registerQuad(
      float[] qx, float[] qy,
      HitKind kind, String id, String label, int accentRgb,
      @Nullable String noteKey, @Nullable ResourceLocation effectId, LawType lawType
   ) {
      if (this.hitCount >= MAX_HIT_ENTRIES || qx == null || qy == null || qx.length < 4 || qy.length < 4) {
         return;
      }
      this.hitPool[this.hitCount++].setQuad(qx, qy, kind, id, label, accentRgb, noteKey, effectId, lawType);
   }

   /** 返回本帧已注册命中条数（供投影同位验证与调优使用）。 */
   public int registeredHitCount() {
      return this.hitCount;
   }

   public HitEntry registeredHitAt(int index) {
      return this.hitPool[index];
   }

   public void registerShard(
      TerminusShardField.Shard shard,
      HitKind kind, String id, String label, int accentRgb,
      @Nullable String noteKey, @Nullable ResourceLocation effectId, LawType lawType
   ) {
      if (this.hitCount >= MAX_HIT_ENTRIES || shard == null || !shard.active) {
         return;
      }
      this.hitPool[this.hitCount++].setShard(shard, kind, id, label, accentRgb, noteKey, effectId, lawType);
   }

   public void tick(float dtSec, float mouseGuiX, float mouseGuiY, boolean allowHover, @Nullable StageCallback cb) {
      this.clockSec += dtSec;
      this.hoveredEntry = allowHover ? this.hitTest(mouseGuiX, mouseGuiY) : null;

      if (this.activeLaw == LawType.NONE && this.bladeReleaseElapsedSec < BLADE_RELEASE_DURATION_SEC) {
         this.bladeReleaseElapsedSec = Math.min(BLADE_RELEASE_DURATION_SEC, this.bladeReleaseElapsedSec + dtSec);
      }

      if (this.activeLaw != LawType.NONE) {
         this.lawElapsed += dtSec;
         float dur = Math.max(0.4F, this.activeLaw.durationSec);
         float prog = this.lawElapsed / dur;
         if (!this.beatTriggered && prog >= 0.48F && cb != null) {
            this.beatTriggered = true;
            cb.pushRipple(this.originGuiX, this.originGuiY, 1.05F);
            cb.triggerPrismPulse(1.0F);
            cb.addSealImpulse(this.activeLaw == LawType.VOID_DOMINION ? -3.4F : 2.8F);
         }
         if (prog >= 1.0F) {
            this.activeLaw = LawType.NONE;
            this.lawElapsed = 0.0F;
            this.beatTriggered = false;
         }
      }
   }

   @Nullable
   public HitEntry hitTest(float mouseGuiX, float mouseGuiY) {
      for (int i = this.hitCount - 1; i >= 0; i--) {
         if (this.hitPool[i].contains(mouseGuiX, mouseGuiY, this.hitShakeX, this.hitShakeY)) {
            return this.hitPool[i];
         }
      }
      return null;
   }

   /** 触发指定微缩法则演示（用于点击 SA/SE 芯片或调试指令）。 */
   public boolean triggerLaw(LawType law, float originX, float originY, @Nullable StageCallback cb) {
      return this.triggerLaw(law, originX, originY, Float.NaN, Float.NaN, cb);
   }

   /** 以给定屏幕方向触发法则，方向使用像素 X/Y 向右、向上约定。 */
   public boolean triggerLaw(
      LawType law,
      float originX,
      float originY,
      float directionX,
      float directionY,
      @Nullable StageCallback cb
   ) {
      return this.triggerLawWithBend(law, originX, originY, directionX, directionY, 0.0F, cb);
   }

   /** 以给定方向与引力弯折弧度触发法则（用于 T1.6-D「裂界 → 断空」弯折斩击同步驱动三维刀体）。 */
   public boolean triggerLawWithBend(
      LawType law,
      float originX,
      float originY,
      float directionX,
      float directionY,
      float bendRad,
      @Nullable StageCallback cb
   ) {
      if (law == null || law == LawType.NONE) {
         return false;
      }
      if (this.clockSec - this.lastCastClock < CAST_DEBOUNCE_SEC && this.activeLaw == law) {
         return false;
      }
      this.lastCastClock = this.clockSec;
      this.clearBladeRelease();
      this.activeLaw = law;
      this.lawElapsed = 0.0F;
      this.lawSeed = (this.lawSeed * 1.618034F + 0.731F) % 97.0F;
      this.originGuiX = originX;
      this.originGuiY = originY;
      this.bendAngleRad = Float.isFinite(bendRad) ? Mth.clamp(bendRad, -0.52F, 0.52F) : 0.0F;
      float dirLenSq = directionX * directionX + directionY * directionY;
      if (Float.isFinite(dirLenSq) && dirLenSq > 1.0E-4F) {
         float invLen = 1.0F / Mth.sqrt(dirLenSq);
         this.dirX = directionX * invLen;
         this.dirY = directionY * invLen;
      } else {
         float ang = this.lawSeed * 1.13F;
         this.dirX = Mth.cos(ang);
         this.dirY = Mth.sin(ang);
      }
      this.beatTriggered = false;
      if (cb != null) {
         cb.pushRipple(originX, originY, 0.92F);
         cb.addSealImpulse(1.9F);
         cb.triggerPrismPulse(0.75F);
         if (law == LawType.VOID_DOMINION && !TerminusResonanceField.INSTANCE.hasActiveVoidZone()) {
            cb.triggerBlueprintSweep();
         }
      }
      return true;
   }

   public void stopLaw() {
      if (this.activeLaw == LawType.DANKONG) {
         float progress = Mth.clamp(this.lawElapsed / Math.max(0.4F, this.activeLaw.durationSec), 0.0F, 1.0F);
         float intensity = evalLawIntensity(progress);
         if (intensity > 0.002F) {
            this.bladeReleaseStartProgress = progress;
            this.bladeReleaseStartIntensity = intensity;
            this.bladeReleaseDirX = this.dirX;
            this.bladeReleaseDirY = this.dirY;
            this.bladeReleaseBendAngleRad = this.bendAngleRad;
            this.bladeReleaseElapsedSec = 0.0F;
         }
      }
      this.activeLaw = LawType.NONE;
      this.lawElapsed = 0.0F;
      this.bendAngleRad = 0.0F;
      this.beatTriggered = false;
   }

   public void reset() {
      this.activeLaw = LawType.NONE;
      this.lawElapsed = 0.0F;
      this.bendAngleRad = 0.0F;
      this.beatTriggered = false;
      this.clearBladeRelease();
      this.hitCount = 0;
      this.hoveredEntry = null;
   }

   public ShowcaseState snapshot() {
      float progress = 0.0F;
      float intensity = 0.0F;
      if (this.activeLaw != LawType.NONE) {
         progress = Mth.clamp(this.lawElapsed / Math.max(0.4F, this.activeLaw.durationSec), 0.0F, 1.0F);
         intensity = evalLawIntensity(progress);
      }
      BladeMotionState bladeMotion = this.snapshotBladeMotion(progress, intensity);
      return new ShowcaseState(
         this.activeLaw, progress, intensity, this.lawSeed,
         this.originGuiX, this.originGuiY, this.dirX, this.dirY,
         this.hoveredEntry, bladeMotion
      );
   }

   private BladeMotionState snapshotBladeMotion(float progress, float intensity) {
      if (this.activeLaw == LawType.DANKONG) {
         return new BladeMotionState(true, progress, intensity, this.dirX, this.dirY, this.bendAngleRad);
      }
      if (this.bladeReleaseElapsedSec >= BLADE_RELEASE_DURATION_SEC || this.bladeReleaseStartIntensity <= 0.002F) {
         return BladeMotionState.IDLE;
      }
      float release = Mth.clamp(this.bladeReleaseElapsedSec / BLADE_RELEASE_DURATION_SEC, 0.0F, 1.0F);
      float easedRelease = release * release * (3.0F - 2.0F * release);
      float releaseProgress = Mth.lerp(easedRelease, this.bladeReleaseStartProgress, 1.0F);
      float releaseIntensity = this.bladeReleaseStartIntensity * (1.0F - easedRelease);
      return new BladeMotionState(true, releaseProgress, releaseIntensity, this.bladeReleaseDirX, this.bladeReleaseDirY, this.bladeReleaseBendAngleRad);
   }

   private void clearBladeRelease() {
      this.bladeReleaseElapsedSec = BLADE_RELEASE_DURATION_SEC;
      this.bladeReleaseStartProgress = 0.0F;
      this.bladeReleaseStartIntensity = 0.0F;
      this.bladeReleaseDirX = this.dirX;
      this.bladeReleaseDirY = this.dirY;
      this.bladeReleaseBendAngleRad = 0.0F;
   }

   public static float evalLawIntensity(float progress) {
      float fadeIn = Mth.clamp(progress / 0.10F, 0.0F, 1.0F);
      float fadeOut = Mth.clamp((1.0F - progress) / 0.14F, 0.0F, 1.0F);
      return fadeIn * fadeOut;
   }

   /** 查询 6 SE 因果联动图谱：判断两个技能是否存在官方联动共振关系。 */
   public static boolean areLawsLinked(LawType a, LawType b) {
      if (a == LawType.NONE || b == LawType.NONE || a == b) {
         return false;
      }
      if (a == LawType.VOID_DOMINION || b == LawType.VOID_DOMINION) {
         return a != LawType.SPATIAL_FRACTURE && b != LawType.SPATIAL_FRACTURE;
      }
      if ((a == LawType.DANKONG && (b == LawType.WORLD_RIFT || b == LawType.TERMINUS_ECHO))
         || (b == LawType.DANKONG && (a == LawType.WORLD_RIFT || a == LawType.TERMINUS_ECHO))) {
         return true;
      }
      return (a == LawType.CAUSALITY_COLLAPSE && (b == LawType.TERMINUS_ECHO || b == LawType.PHANTOM_JUDGEMENT))
         || (b == LawType.CAUSALITY_COLLAPSE && (a == LawType.TERMINUS_ECHO || a == LawType.PHANTOM_JUDGEMENT));
   }

   /** 收集当前悬停技能对应的全部关联芯片条目。 */
   public List<HitEntry> collectLinkedEntries(@Nullable HitEntry focus) {
      if (focus == null || focus.lawType == LawType.NONE) {
         return List.of();
      }
      List<HitEntry> result = new ArrayList<>(6);
      for (int i = 0; i < this.hitCount; i++) {
         HitEntry candidate = this.hitPool[i];
         if (candidate != focus && candidate.kind == HitKind.SE && areLawsLinked(focus.lawType, candidate.lawType)) {
            result.add(candidate);
         }
      }
      return result;
   }

   /** 生成底部读数微胶囊文案（精简不截断，随悬停区域动态切换）。 */
   public Component resolveReadoutText(boolean pinned, boolean blueprintMode, float pinProgress, boolean ringHovered) {
      if (pinned && ringHovered) {
         return Component.translatable("item.annihilationblade.terminus.tooltip.hint.ring");
      }
      HitEntry hovered = this.hoveredEntry;
      if (pinned && hovered != null) {
         if (hovered.kind == HitKind.SE || hovered.kind == HitKind.SA) {
            String key = hovered.lawType != LawType.NONE
               ? ("item.annihilationblade.terminus.tooltip.law." + hovered.lawType.slug)
               : "item.annihilationblade.terminus.tooltip.law.generic";
            List<HitEntry> linked = this.collectLinkedEntries(hovered);
            if (!linked.isEmpty()) {
               StringBuilder sb = new StringBuilder(Component.translatable("item.annihilationblade.terminus.tooltip.linkage_prefix").getString());
               int shown = Math.min(linked.size(), 3);
               for (int i = 0; i < shown; i++) {
                  if (i > 0) {
                     sb.append(" · ");
                  }
                  sb.append(linked.get(i).label);
               }
               if (linked.size() > shown) {
                  sb.append(" +").append(linked.size() - shown);
               }
               return Component.literal(sb.toString());
            }
            return Component.translatable(key);
         }
         if (hovered.noteKey != null) {
            return Component.translatable(hovered.noteKey);
         }
      }
      if (pinned) {
         return Component.translatable("item.annihilationblade.terminus.tooltip.hint.pinned");
      }
      return Component.translatable("item.annihilationblade.terminus.tooltip.hint.charge");
   }

   public String statusTag() {
      return this.activeLaw == LawType.NONE ? "IDLE" : this.activeLaw.name();
   }
}
